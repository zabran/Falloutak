package cz.lollywood.falloutak;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * `09d` round 3 (Marek 11-23): *"the weekly tick inside the plugin ... please continue with that."* The plugin's {@link Tick} against the
 * simulation's own numbers (`fallout_danger_sim.py --fixture` writes the made-up map's food step) and against the simulation's own checks
 * (`--test`: the raiders follow the record, the creatures hold, clearing lasts, held ground stays clear).
 */
class TickTest {

    private static WorldMap map() { return WorldMapTest.fixture(); }

    private static JsonObject ref() {
        try (var in = TickTest.class.getResourceAsStream("/worldmap-test-tick-ref.json")) {
            assertNotNull(in);
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (java.io.IOException e) { throw new RuntimeException(e); }
    }

    @Test
    void theFoodStepIsTheSimulations() {
        WorldMap m = map();
        assertNotNull(m.tick, "the fixture carries the tick's data");
        Tick t = new Tick(m, new Random(1));
        JsonObject r = ref();
        assertEquals(r.get("years").getAsDouble(), t.years(), 1e-12);
        double people = 0;
        for (int p = 0; p < m.tick.pop.length; p++) people += t.people(p);
        assertEquals(r.get("people").getAsDouble(), people, 1e-6);
        Tick.Supply sp = t.supply();
        assertEquals(r.get("need").getAsDouble(), t.need, 1e-9 * r.get("need").getAsDouble());
        JsonArray got = r.getAsJsonArray("got");
        for (int k = 0; k < got.size(); k++) assertEquals(got.get(k).getAsDouble(), sp.got()[k], 1e-9 * Math.max(1, got.get(k).getAsDouble()), "base " + k);
        t.feed(sp.got());
        JsonArray f1 = r.getAsJsonArray("fighters1");
        for (int k = 0; k < f1.size(); k++) assertEquals(f1.get(k).getAsDouble(), m.bases.get(k).fighters, 1e-9 * f1.get(k).getAsDouble(), "base " + k + " after the feed");
    }

    @Test
    void theRaidersFollowTheRecordAndTheCreaturesHold() {
        WorldMap m = map();
        Tick t = new Tick(m, new Random(3));
        double r0 = t.raiders();
        Map<String, Integer> lairs0 = new HashMap<>(t.startCount);
        for (int w = 0; w < 5 * 52; w++) {
            t.step();
            double want = r0 * t.record(t.years()) / t.record(m.tick.startYear) * t.clearedShare;
            assertTrue(t.raiders() <= want * 1.0001 && t.raiders() >= want * 0.7, "week " + t.week + ": " + t.raiders() + " vs the record's " + want);
        }
        for (Map.Entry<String, Double> e : t.startAnimals.entrySet()) {
            double now = 0;
            int n = 0;
            for (WorldMap.Src l : m.lairs) if (!l.boss && l.kind.equals(e.getKey())) { now += l.animals; n++; }
            assertTrue(now / e.getValue() > 0.2 && now / e.getValue() < 2.5, e.getKey() + ": " + now + " of " + e.getValue());
            assertTrue(n <= (int) (lairs0.get(e.getKey()) * 1.6) + 1, e.getKey() + " lairs " + n);
        }
        for (WorldMap.Src l : m.lairs) if (l.boss) assertEquals(l.type.equals("robot") ? 2.0 : 4.0, l.animals, 1e-9, l.key + ": a boss lair (the tigers, the test plant's robots) does not breed");
        assertTrue(t.summary().contains("week 260"), t.summary());
    }

    @Test
    void aClearingLastsAndHeldGroundStaysClear() {
        WorldMap m = map();
        Tick t = new Tick(m, new Random(5));
        double before = t.raiders();
        double[] c = t.clear(13.5, 10.5, 3);   // the Pond raiders' seat
        assertEquals(1, (int) c[0]);
        assertTrue(t.clearedShare < 0.5, "the seat held most of the region's raiders: " + t.clearedShare);
        t.step();
        for (WorldMap.Src b : m.bases) assertFalse(b.cleared, "a cleared base is gone at the next week");
        double want = before * t.record(t.years()) / t.record(m.tick.startYear) * t.clearedShare;
        assertTrue(t.raiders() <= want * 1.0001, "the clearing lasts: " + t.raiders() + " vs " + want);
        // hold everything: nothing moves or splits any more
        WorldMap m2 = map();
        Tick h = new Tick(m2, new Random(6));
        assertEquals(m2.w * m2.h, h.hold(15, 20, 100));
        Map<WorldMap.Src, int[]> at = new HashMap<>();
        for (WorldMap.Src b : m2.bases) at.put(b, new int[]{b.i, b.j});
        for (int w = 0; w < 52; w++) h.step();
        for (WorldMap.Src b : m2.bases) {
            int[] was = at.get(b);
            assertNotNull(was, "no new camp on held ground");
            assertArrayEquals(was, new int[]{b.i, b.j}, "nothing moves on held ground");
        }
    }

    @Test
    void theStateIsSavedAndLoaded() throws Exception {
        WorldMap m = map();
        Tick t = new Tick(m, new Random(8));
        for (int w = 0; w < 30; w++) t.step();
        t.hold(3, 3, 2);
        Path f = Files.createTempFile("worldmap-state", ".json");
        t.save(f);
        WorldMap m2 = map();
        Tick t2 = Tick.load(m2, f, new Random(9));
        assertEquals(30, t2.week);
        assertEquals(t.need, t2.need, 1e-12);
        assertEquals(m.bases.size(), m2.bases.size());
        for (int k = 0; k < m.bases.size(); k++) {
            assertEquals(m.bases.get(k).i, m2.bases.get(k).i);
            assertEquals(m.bases.get(k).fighters, m2.bases.get(k).fighters, 1e-9);
        }
        assertEquals(m.lairs.size(), m2.lairs.size());
        assertTrue(t2.held[3 * m2.w + 3]);
        // a save from before a newer map's robots (TODO 28): the map's fixed lairs come back, once
        WorldMap old = map();
        old.lairs.removeIf(l -> l.type.equals("robot"));
        Tick t3 = new Tick(old, new Random(8));
        Path g = Files.createTempFile("worldmap-state-old", ".json");
        t3.save(g);
        WorldMap m3 = map();
        Tick.load(m3, g, new Random(9));
        assertEquals(1, m3.lairs.stream().filter(l -> l.key.equals("robot:lifter-robot@testplant")).count(), "the robots' lair added to the old save");
        WorldMap m4 = map();
        Tick.load(m4, f, new Random(9));
        assertEquals(m.lairs.size(), m4.lairs.size(), "a save that has it: not twice");
        Files.deleteIfExists(f);
        Files.deleteIfExists(g);
    }

    @Test
    void theGamesWeeksRunTheTick() {
        Travel.use(map());
        try {
            assertNotNull(Travel.tick);
            assertEquals("", Travel.catchUp(10), "the first call only sets the day");
            assertEquals("", Travel.catchUp(16));
            assertEquals(0, Travel.tick.week);
            String r = Travel.catchUp(24);
            assertEquals(2, Travel.tick.week, r);
            assertTrue(r.startsWith("2 week(s)"), r);
            Travel.here("Roadside");
            assertTrue(Travel.hold(2).contains("held"));
            assertTrue(Travel.clear(30).contains("raider bases"));
        } finally { Travel.map = null; Travel.tick = null; }
    }

    @Test
    void aNewerMapsNewKindJoinsAnOldSave() throws Exception {
        // TODO 77: the server ticks since r25, r26 brings the copper fox: its lairs come from the map, the save keeps its own
        String kind = map().lairs.stream().filter(l -> !l.boss).findFirst().orElseThrow().kind;
        long mapCount = map().lairs.stream().filter(l -> !l.boss && l.kind.equals(kind)).count();
        WorldMap old = map();
        old.lairs.removeIf(l -> !l.boss && l.kind.equals(kind));
        long others = old.lairs.stream().filter(l -> !l.boss).count();
        assertTrue(others > 0, "other kinds to keep");
        Tick t = new Tick(old, new Random(8));
        assertFalse(t.startAnimals.containsKey(kind));
        Path f = Files.createTempFile("worldmap-state-before", ".json");
        t.save(f);
        WorldMap m = map();
        Tick t2 = Tick.load(m, f, new Random(9));
        assertEquals(mapCount, m.lairs.stream().filter(l -> !l.boss && l.kind.equals(kind)).count(), "the new kind's lairs from the map");
        assertEquals(others, m.lairs.stream().filter(l -> !l.boss && !l.kind.equals(kind)).count(), "the save's own kept");
        assertTrue(t2.startAnimals.containsKey(kind), "its start counted");
        t2.save(f);
        WorldMap m2 = map();
        Tick.load(m2, f, new Random(9));
        assertEquals(mapCount, m2.lairs.stream().filter(l -> !l.boss && l.kind.equals(kind)).count(), "a save that knows it: not twice");
        Files.deleteIfExists(f);
    }

    /** The fixture as a map bigger than its district: the district's box its west half (rows 0-29, columns 0-19). */
    static WorldMap withDistrict() {
        try (var in = TickTest.class.getResourceAsStream("/worldmap-test.json")) {
            JsonObject o = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            JsonArray box = new JsonArray();
            for (int v : new int[]{0, 30, 0, 20}) box.add(v);
            o.add("traderBox", box);
            return WorldMap.read(new java.io.StringReader(o.toString()));
        } catch (java.io.IOException e) { throw new RuntimeException(e); }
    }

    @Test
    void theNeedIsTheRaidersApartInTheDistrictAndTheRegion() throws Exception {
        // `09j` H (12-05): every armed base claims its share of the villagers, a town's patrol too, but the need is the RAIDERS' food over
        // their fighters at the start, apart in the district's box and in the region round it: each economy's raiders start balanced
        WorldMap m = withDistrict();
        WorldMap.Src patrol = new WorldMap.Src("patrol:test", "seat", "test", "patrol", 3, 4, 300, 0, 6, 8, false, false);
        m.bases.add(patrol);   // a town's patrol on Westtown, in the district
        Tick t = new Tick(m, new Random(1));
        Tick.Supply sp = t.supply();
        double[] g = new double[2], f = new double[2], all = new double[2];
        for (int k = 0; k < m.bases.size(); k++) {
            WorldMap.Src b = m.bases.get(k);
            if (sp.fig()[k] > 0) { all[0] += sp.got()[k]; all[1] += sp.fig()[k]; }
            if (!b.type.equals("raiders")) continue;
            int e = t.inRegion(b) ? 1 : 0;
            g[e] += sp.got()[k]; f[e] += sp.fig()[k];
        }
        assertTrue(f[0] > 0 && f[1] > 0, "raiders in both: the Pond seat and the band in the district, the Pond camp (column 30) round it");
        assertTrue(sp.got()[m.bases.indexOf(patrol)] > 0, "the patrol takes its share of Westtown");
        assertEquals(1, g[0] / (f[0] * t.need), 1e-12, "the district's raiders start balanced");
        assertEquals(1, g[1] / (f[1] * t.needRegion), 1e-12, "the region's too");
        assertTrue(Math.abs(t.need / t.needRegion - 1) > 0.05, "two economies, two needs: " + t.need + " and " + t.needRegion);
        assertTrue(Math.abs(all[0] / all[1] / t.need - 1) > 0.05, "the patrol's food is not in the need: " + all[0] / all[1] + " against " + t.need);
        // a map of the district alone: one economy
        Tick one = new Tick(map(), new Random(1));
        one.supply();
        assertEquals(one.need, one.needRegion, 0);
        // saved and loaded: kept; a save from before (its need counted the patrols) sets it again at its next week
        Path file = Files.createTempFile("worldmap-state-need", ".json");
        t.save(file);
        WorldMap m2 = withDistrict();
        Tick t2 = Tick.load(m2, file, new Random(2));
        assertEquals(t.need, t2.need, 0);
        assertEquals(t.needRegion, t2.needRegion, 0);
        assertEquals(t.raiders0Region, t2.raiders0Region, 0);
        JsonObject o = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        o.remove("needOf"); o.remove("needRegion"); o.addProperty("need", 123.0);
        o.remove("raiders0Region"); o.remove("clearedShareRegion"); o.addProperty("raiders0", t.raiders0 + t.raiders0Region);   // one total
        Files.writeString(file, o.toString());
        Tick t3 = Tick.load(withDistrict(), file, new Random(2));
        assertTrue(Double.isNaN(t3.need) && Double.isNaN(t3.needRegion), "the old need dropped");
        t3.supply();
        assertEquals(t.need, t3.need, 1e-9 * t.need, "set again: the same bases, the same need");
        assertEquals(t.needRegion, t3.needRegion, 1e-9 * t.needRegion);
        assertEquals(t.raiders0, t3.raiders0, 1e-9 * t.raiders0, "the old total split by where the raiders stand");
        assertEquals(t.raiders0Region, t3.raiders0Region, 1e-9 * t.raiders0Region);
        Files.deleteIfExists(file);
    }

    @Test
    void eachEconomyFollowsTheRecordOnItsOwn() {
        // `09j` H (12-05): one total for the district and the region drained the district into the region (its bases fed more unevenly
        // lose more net: a hungry one starves 2.5 x as fast as a fed one grows); each economy is scaled to the record apart
        WorldMap m = withDistrict();
        Tick t = new Tick(m, new Random(4));
        double d0 = t.raiders(0), r0 = t.raiders(1);
        assertTrue(d0 > 0 && r0 > 0, "raiders in both");
        assertEquals(t.raiders(), d0 + r0, 1e-9);
        for (int w = 0; w < 52; w++) {
            t.step();
            double ratio = t.record(t.years()) / t.record(m.tick.startYear);
            assertEquals(d0 * ratio, t.raiders(0), 1e-9 * d0, "week " + t.week + ": the district's raiders, the record's");
            assertEquals(r0 * ratio, t.raiders(1), 1e-9 * r0, "week " + t.week + ": the region's");
        }
        // clearing the region's camp comes off the region alone, for good
        WorldMap.Src camp = m.bases.stream().filter(b -> b.type.equals("raiders") && t.inRegion(b)).findFirst().orElseThrow();
        double dBefore = t.raiders(0);
        t.clear(camp.i + 0.5, camp.j + 0.5, 0.3);
        assertEquals(1.0, t.clearedShare, 0, "the district untouched");
        assertTrue(t.clearedShareRegion < 1, "the region's share: " + t.clearedShareRegion);
        assertEquals(dBefore, t.raiders(0), 1e-9 * dBefore);
    }

    @Test
    void theRegionsCommunitiesFollowTheirOwnCourse() {
        // `09j` I1 (12-06): a region community's living, its patrol and the coarse patrols follow its own course in the region model from 2
        // to 15 years, the shape between them the district's curve's (the fixture: the last 20 places made up at 0.3 and 1.5)
        WorldMap m = map();
        Tick t = new Tick(m, new Random(1));
        for (JsonElement e : ref().getAsJsonArray("course")) {   // the simulation's own numbers
            JsonArray a = e.getAsJsonArray();
            assertEquals(a.get(2).getAsDouble(), t.course(a.get(0).getAsDouble(), a.get(1).getAsDouble()), 1e-12, a.toString());
        }
        assertEquals(1, t.course(0.3, 2.0), 1e-12, "its own at 2 years");
        assertEquals(0.3, t.course(0.3, 15.0), 1e-12, "and at 15");
        int own = 0;
        for (int p = 0; p < m.tick.pop.length; p++) {
            if (m.tick.r15[p] < 0) { assertEquals(m.tick.pop[p] * t.aliveShare(), t.people(p), 1e-9, "the district's curve"); continue; }
            own++;
            t.week = 26;    // 2 years after day D
            double at2 = t.people(p);
            t.week = 702;   // 15
            assertEquals(at2 * m.tick.r15[p], t.people(p), 1e-9 * at2, "place " + p + ": its own share at 15 years");
            t.week = 0;
        }
        assertEquals(20, own);
        // a growing town's patrol (its living 1.5 x at 15 years) grows with it, week by week
        WorldMap.Src patrol = new WorldMap.Src("patrol:test", "seat", "test", "patrol", 3, 4, 60, 0, 6, 8, false, false);
        patrol.r15 = 1.5;
        m.bases.add(patrol);
        Tick g = new Tick(m, new Random(2));
        for (int w = 0; w < 52; w++) {
            g.step();
            assertEquals(60 * g.course(1.5, g.years()) / g.course(1.5, m.tick.startYear), patrol.fighters, 1e-9, "week " + g.week);
        }
        assertTrue(patrol.fighters > 65, "a year on it has grown: " + patrol.fighters);
        // the coarse patrols (the fixture's south-middle cell: 0.002 at the start, 0.0005 at 15 years) on the same course
        g.week = 0; g.scaleCoarse();
        assertEquals(0.002, m.density(24, 24).get("patrol:count"), 1e-8, "the start");
        g.week = 702; g.scaleCoarse();
        assertEquals(0.0005, m.density(24, 24).get("patrol:count"), 1e-8, "15 years");
        g.week = 182; g.scaleCoarse();   // 5 years: between them, as the course's shape is
        double s = (g.course(0, 5.0)) / g.course(0, m.tick.startYear);
        assertEquals(0.0005 + 0.0015 * s, m.density(24, 24).get("patrol:count"), 1e-8);
    }

    @Test
    void theTickPlacesNothingOutsideTheDetail() {   // `09j` G: there the coarse layer has them; a camp, band or new lair would count twice
        // the fixture's south-middle cell (rows 20-29, columns 20-29) lies outside the detail
        WorldMap f = map();
        assertNotNull(f.tick.detail, "the fixture marks its detail");
        int outside = 0;
        for (int i = 0; i < f.h; i++) for (int j = 0; j < f.w; j++)
            if (!f.tick.detailAt(i * f.w + j)) { outside++; assertTrue(i >= 20 && j >= 20 && j < 30, "outside at " + i + ", " + j); }
        assertEquals(100, outside, "the whole cell, nothing else");
        Tick t0 = new Tick(f, new Random(1));
        assertEquals(0, t0.bandable(25, 27), "no band's ground in the cell's forest");
        assertTrue(t0.bandable(15, 27) > 0.5, "the same forest north of it is a band's");
        // an overfull boar lair at the cell's north edge founds new lairs in the forest round it (5 km), never inside the cell
        int[] inCell = new int[2], founded = new int[2];
        for (int run = 0; run < 2; run++) {
            WorldMap m = map();
            if (run == 1) m.tick.detail = null;   // the control: a map without a coarse layer founds there
            Tick t = new Tick(m, new Random(12));
            WorldMap.Src boar = m.lairs.stream().filter(l -> l.kind.equals("boar")).findFirst().orElseThrow();
            boar.i = 19; boar.j = 25; boar.animals = 6 * 80;
            t.startCount.put("boar", 1000); t.startAnimals.put("boar", 1e6);   // no cap on the lairs, no density deaths: every founding kept
            int before = m.lairs.size();
            t.creatures();
            founded[run] = m.lairs.size() - before;
            for (WorldMap.Src l : m.lairs) if (l.i >= 20 && l.i < 30 && l.j >= 20 && l.j < 30) inCell[run]++;
        }
        assertTrue(founded[0] > 20, "lairs founded: " + founded[0]);
        assertEquals(0, inCell[0], "none outside the detail");
        assertTrue(inCell[1] > 5, "the control founds there: " + inCell[1]);
    }

    @Test
    void noLairIsFoundedWhereAPowersPatrolsWouldHuntItDown() {
        // TODO 140 (77th: "their core is completely safe"; 78th: "due to the patrols, the bases should get iradicated, if they get too
        // close to roads or human habitats"): a made-up core (rows 20-29, columns 20-29) and 1 km of ground watched north of it
        int[] near = new int[2], founded = new int[2];
        double reach = 0;
        for (int run = 0; run < 2; run++) {
            WorldMap m = map();
            m.tick.detail = null;
            if (run == 0) {
                m.tick.watched = new byte[m.w * m.h];
                java.util.Arrays.fill(m.tick.watched, (byte) 255);
                for (int i = 0; i < 30; i++) for (int j = 20; j < 30; j++)
                    m.tick.watched[i * m.w + j] = (byte) (i >= 20 ? 0 : i >= 18 ? 2 : 255);   // the core, then 1 km of its edge
            }
            Tick t = new Tick(m, new Random(12));
            WorldMap.Src boar = m.lairs.stream().filter(l -> l.kind.equals("boar")).findFirst().orElseThrow();
            boar.i = 16; boar.j = 25; boar.animals = 6 * 80;
            reach = boar.reach;
            t.startCount.put("boar", 1000); t.startAnimals.put("boar", 1e6);   // every founding kept
            int before = m.lairs.size();
            t.creatures();
            founded[run] = m.lairs.size() - before;
            for (WorldMap.Src l : m.lairs) if (l.i >= 18 && l.i < 30 && l.j >= 20 && l.j < 30) near[run]++;
        }
        assertTrue(reach >= 1, "a boar's home range reaches the watched edge: " + reach);
        assertTrue(founded[0] > 10, "lairs founded: " + founded[0]);
        assertEquals(0, near[0], "none in the core or within its home range of it");
        assertTrue(near[1] > 5, "the control founds there: " + near[1]);
    }

    @Test
    void theCoarseLayerHasNoDangerOnWatchedGround() {
        // TODO 140 (77th: "their core is completely safe"): the fixture's coarse cell (rows 20-29, columns 20-29) watched whole
        WorldMap m = map();
        Map<String, Double> before = m.density(25, 25), north = m.density(15, 25);
        assertTrue(before.keySet().stream().anyMatch(k -> !WorldMap.peaceful(k) && (k.startsWith("creature") || k.equals("bands"))), before.toString());
        m.tick.watched = new byte[m.w * m.h];
        java.util.Arrays.fill(m.tick.watched, (byte) 255);
        for (int i = 20; i < 30; i++) for (int j = 20; j < 30; j++) m.tick.watched[i * m.w + j] = 0;
        Map<String, Double> after = m.density(25, 25);
        assertTrue(after.keySet().stream().allMatch(k -> WorldMap.peaceful(k) || !(k.startsWith("creature:boar") || k.equals("bands"))), after.toString());
        for (Map.Entry<String, Double> e : before.entrySet())
            if (WorldMap.peaceful(e.getKey())) assertEquals(e.getValue(), after.get(e.getKey()), "the patrols stay: " + e.getKey());
        assertEquals(north, m.density(15, 25), "unwatched ground as before");
    }

    @Test
    void aSaveOfASmallerBoxIsMovedOntoABiggerMap() throws Exception {   // `09j` stage E: the district's save onto the region's map
        WorldMap m = map();
        Tick t = new Tick(m, new Random(8));
        for (int w = 0; w < 10; w++) t.step();
        t.hold(12, 20, 1);
        Path f = Files.createTempFile("worldmap-state-box", ".json");
        t.save(f);
        // the same save as if it had been made on a smaller map: rows 5-19 and columns 10-29 of this one
        int by = 5, bx = 10, h = 15, w = 20;
        java.util.function.BiPredicate<Integer, Integer> in = (i, j) -> i >= by && i < by + h && j >= bx && j < bx + w;
        JsonObject o = JsonParser.parseString(Files.readString(f)).getAsJsonObject();
        o.addProperty("bx0", bx); o.addProperty("by0", by); o.addProperty("w", w); o.addProperty("h", h);
        for (String key : java.util.List.of("bases", "lairs")) {
            JsonArray kept = new JsonArray();
            for (com.google.gson.JsonElement e : o.getAsJsonArray(key)) {
                JsonObject s = e.getAsJsonObject();
                int i = s.get("i").getAsInt(), j = s.get("j").getAsInt();
                if (in.test(i, j)) { s.addProperty("i", i - by); s.addProperty("j", j - bx); kept.add(s); }
            }
            o.add(key, kept);
        }
        byte[] heldAll = java.util.Base64.getDecoder().decode(o.get("held").getAsString()), ownAll = java.util.Base64.getDecoder().decode(o.get("own").getAsString());
        byte[] hb = new byte[w * h], ob = new byte[w * h];
        for (int i = 0; i < h; i++) for (int j = 0; j < w; j++) { hb[i * w + j] = heldAll[(i + by) * m.w + j + bx]; ob[i * w + j] = ownAll[(i + by) * m.w + j + bx]; }
        o.addProperty("held", java.util.Base64.getEncoder().encodeToString(hb));
        o.addProperty("own", java.util.Base64.getEncoder().encodeToString(ob));
        Files.writeString(f, o.toString());
        int keptBases = o.getAsJsonArray("bases").size(), keptLairs = o.getAsJsonArray("lairs").size();
        assertTrue(keptBases > 0 && keptLairs > 0, "something inside the smaller box");
        // what the map's own start has outside that box
        WorldMap fresh = map();
        double outRaiders = 0;
        int outBases = 0, outLairs = 0;
        Map<String, Double> outAnimals = new HashMap<>();
        for (WorldMap.Src b : fresh.bases) if (!in.test(b.i, b.j)) { outBases++; if (b.type.equals("raiders")) outRaiders += b.fighters; }
        for (WorldMap.Src l : fresh.lairs) if (!in.test(l.i, l.j)) { outLairs++; if (!l.boss) outAnimals.merge(l.kind, l.animals, Double::sum); }
        assertTrue(outBases > 0 && outLairs > 0, "something outside it");
        WorldMap m2 = map();
        Tick t2 = Tick.load(m2, f, new Random(9));
        assertEquals(10, t2.week);
        assertEquals(keptBases + outBases, m2.bases.size(), "the save's bases and the map's outside its old box");
        assertEquals(keptLairs + outLairs, m2.lairs.size(), "the same for the lairs (the fixed ones outside by the map)");
        for (WorldMap.Src b : m.bases)
            if (in.test(b.i, b.j))
                assertTrue(m2.bases.stream().anyMatch(x -> x.i == b.i && x.j == b.j && Math.abs(x.fighters - b.fighters) < 1e-9), "a saved base back where it was");
        assertEquals(t.raiders0 + outRaiders, t2.raiders0, 1e-9, "the record's start counts the map's raiders outside");
        for (Map.Entry<String, Double> e : t.startAnimals.entrySet())
            assertEquals(e.getValue() + outAnimals.getOrDefault(e.getKey(), 0.0), t2.startAnimals.get(e.getKey()), 1e-9, e.getKey());
        assertTrue(t2.held[12 * m2.w + 20], "held ground moved with it");
        assertFalse(t2.held[0], "nothing else held");
        t2.save(f);
        WorldMap m3 = map();
        Tick.load(m3, f, new Random(9));
        assertEquals(m2.bases.size(), m3.bases.size(), "saved on this map's box, it is not moved again");
        assertEquals(m2.lairs.size(), m3.lairs.size());
        Files.deleteIfExists(f);
    }

    /** TODO 268: the riders' camp winters at its first stop, goes its round once a year, a stop after another, and is home by winter; it neither starves, splits nor joins; its round is saved with it. */
    @Test
    void aRidersCampGoesItsRoundOnceAYear() throws Exception {
        assertEquals(0, Tick.stop(0, 21));
        assertEquals(0, Tick.stop(17, 21));
        assertEquals(1, Tick.stop(18, 21));
        assertEquals(0, Tick.stop(50, 21));
        int last = 0;
        for (int wk = 18; wk < 50; wk++) { int k = Tick.stop(wk, 21); assertTrue(k == last || k == last + 1, "a stop at a time: " + wk); last = k; }
        assertTrue(last >= 19, "round before the winter: " + last);
        WorldMap m = map();
        WorldMap.Src r = new WorldMap.Src("raiders:riders", "camp", "riders", "raiders", 1, 1, 35, 0, 11, 15, true, false);
        r.round = new int[]{1, 1, 3, 4, 6, 8, 9, 3, 1, 1};
        m.bases.add(r);
        Tick t = new Tick(m, new Random(2));
        java.util.Set<String> lay = new java.util.LinkedHashSet<>();
        for (int w = 0; w < 104; w++) {
            t.step();
            WorldMap.Src now = m.bases.stream().filter(b -> b.group.equals("riders")).findFirst().orElseThrow();
            assertSame(r, now);
            assertEquals(1, m.bases.stream().filter(b -> b.group.equals("riders")).count(), "never two of it");
            assertEquals(35, now.fighters, 1e-9);
            lay.add(now.i + "," + now.j);
            if (w % 52 < 18) assertEquals("1,1", now.i + "," + now.j, "the winter at home, week " + w);
        }
        assertEquals(java.util.List.of("1,1", "3,4", "6,8", "9,3"), java.util.List.copyOf(lay));
        for (int x = 0; x < m.w * m.h; x++) t.held[x] = true;
        for (int w = 0; w < 30; w++) t.step();
        assertEquals("1,1", r.i + "," + r.j, "held ground they do not lie on");
        for (int x = 0; x < m.w * m.h; x++) t.held[x] = false;
        r.fighters = 20;
        t.step();
        assertEquals(21, r.fighters, 1e-9, "one a week it finds again");
        assertArrayEquals(r.round, r.copy().round);
        com.google.gson.JsonObject o = new com.google.gson.JsonObject();
        com.google.gson.JsonArray a = new com.google.gson.JsonArray();
        for (int x : r.round) a.add(x);
        o.add("round", a);
        assertArrayEquals(r.round, WorldMap.stops(o));
        r.cleared = true;
        t.step();
        assertTrue(m.bases.stream().noneMatch(b -> b.group.equals("riders")), "cleared, it is gone for good");
    }

    /** The 248th (*"check if they do not change our simulations too much"*): nobody else's numbers change by them; a world saved before them takes them from its map, and one they were cleared from never gets them back. */
    @Test
    void theRidersTakeNobodysPlaceAndReachAnOlderSave() throws Exception {
        java.util.function.Supplier<WorldMap> with = () -> {
            WorldMap m = map();
            WorldMap.Src r = new WorldMap.Src("raiders:riders", "camp", "riders", "raiders", 1, 1, 35, 0, 11, 15, true, false);
            r.round = new int[]{1, 1, 3, 4, 6, 8, 9, 3, 1, 1};
            m.bases.add(r);
            return m;
        };
        Tick without = new Tick(map(), new Random(5)), t = new Tick(with.get(), new Random(5));
        for (int e = 0; e < 2; e++) assertEquals(without.raiders(e), t.raiders(e), 1e-9, "economy " + e);
        for (int w = 0; w < 3 * 52; w++) {
            t.step(); without.step();
            double ratio = t.record(t.years()) / t.record(t.d.startYear);
            assertTrue(t.raiders(0) <= t.raiders0 * ratio * 1.0001, "week " + t.week + ": the record is the others' alone");
        }
        assertEquals(35, t.raiders() - t.raiders(0) - t.raiders(1), 1e-9, "they are on top");
        Path file = Files.createTempFile("tick", ".json");
        try {
            without.save(file);
            JsonObject o = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            o.remove("rounds");
            Files.writeString(file, o.toString());
            assertEquals(1, Tick.load(with.get(), file, new Random(1)).m.bases.stream().filter(b -> b.round != null).count(), "an older save takes the map's");
            t.clear(b -> b.round != null);
            assertEquals(1, t.clearedShare, 1e-12, "a cleared camp of theirs is off nobody's share");
            t.step(); t.save(file);
            assertEquals(0, Tick.load(with.get(), file, new Random(1)).m.bases.stream().filter(b -> b.round != null).count(), "cleared, they stay gone");
        } finally { Files.deleteIfExists(file); }
    }

    /** They neither back off nor give up, however few they are; anybody else in their place would. */
    @Test
    void theRelentlessAreNoGroupToWeigh() {
        Battle.Fight f = new Battle.Fight();
        Battle.Target a = Arena.target(Arena.FOES.get("raider"), "one", new Random(1)), b = Arena.target(Arena.FOES.get("raider"), "two", new Random(1));
        a.group = 1; b.group = 2; b.relentless = true;
        f.targets.put(java.util.UUID.randomUUID(), a);
        f.targets.put(java.util.UUID.randomUUID(), b);
        assertEquals(java.util.List.of(java.util.List.of(a)), Morale.sapientGroups(f));
        b.runAway = 0; b.hp = 1;
        assertNull(Raiders.morale(b), "nor does he run when hurt");
    }
}
