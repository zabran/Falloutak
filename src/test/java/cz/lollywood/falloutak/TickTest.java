package cz.lollywood.falloutak;

import com.google.gson.JsonArray;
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
}
