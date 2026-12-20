package cz.lollywood.falloutak;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.io.InputStreamReader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 94, the forage action (`09d` §4, RULED 12-02: *"hens, rats, pigeons and fish - agreed."*; *"forage should also for for plants,
 * herbs etc. + scavanging"*; *"survival should decrease the chance of bites and similar bad effects"*): hours where the party stands at
 * hunting, gathering or scavenging, each forager's skill against each find's need hour by hour (a check, no roll), the hour shared among
 * what he can find, the land's luck, the mishaps lowered by Survival, a sector's stock that runs out, the march's roll while it stands.
 */
class ForageTest extends MockGame {

    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.weather = "clear"; Travel.weatherSet = true; }

    @AfterEach
    void noMap() {
        Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); Travel.weatherSet = false;
        Travel.weather = "clear"; Travel.searched.clear(); Travel.foraged.clear(); Travel.safe.clear();
    }

    static int count(PlayerMock p, String type, int tier, int rarity, String name) {
        int n = 0;
        String want = Items.storeId(type, tier, rarity, name);
        for (ItemStack it : p.getInventory().getContents()) { String id = Items.id(it); if (id != null && id.equals(want)) n += it.getAmount(); }
        return n;
    }

    static int food(PlayerMock p, String name) { return count(p, "Food", 1, 1, name); }

    private static int idx(String key) { return Forage.idx(key); }

    /** A ground with only these finds on it, each full. */
    private static double[] only(String... keys) {
        double[] g = new double[Forage.CATCHES.size()];
        for (String k : keys) g[idx(k)] = 1;
        return g;
    }

    private static Forage.Expect at(double skill, double[] g, String activity, int season, double hour, int hours, String weather) {
        return Forage.expect(s -> skill, g, activity, season, hour, hours, weather, 1);
    }

    @Test
    void theMapKnowsItsWaterItsVillagesItsRuinsItsFieldsAndItsForest() {
        WorldMap m = Travel.map;
        assertEquals(0.5, m.river(13, 20), 1e-9, "the fixture's stream down column 20");
        assertEquals(1.0, m.river(22, 10), 1e-9, "its pond");
        assertEquals(0.5, m.village(2, 2), 1e-9, "the village on Westtown's edge");
        assertEquals(1.0, m.urban(2, 2), 1e-9, "Westtown's town");
        assertEquals(1.0, m.hab("forest", 20, 35), 1e-9, "Deep Wood");
        assertEquals(1.0, m.hab("road", 13, 5), 1e-9);
        double[] roadside = Forage.ground(m, 13, 20), westtown = Forage.ground(m, 3, 3), wood = Forage.ground(m, 20, 35);
        assertEquals(1, roadside[idx("fish")], 1e-9, "a stream near: full ground for fish");
        assertEquals(1, roadside[idx("wrecks")], 1e-9, "the road's cars");
        assertEquals(0, roadside[idx("small")], 1e-9);
        assertEquals(1, westtown[idx("small")], 1e-9, "ruins for the rats");
        assertEquals(1, westtown[idx("junk")], 1e-9, "ruins to scavenge");
        assertEquals(1, westtown[idx("hens")], 1e-9, "a village for the hens");
        assertEquals(0, westtown[idx("fish")], 1e-9);
        assertEquals(1, wood[idx("mushrooms")], 1e-9, "the forest's mushrooms");
        assertEquals(0, wood[idx("greens")], 1e-9, "no field in the deep wood");
        assertEquals(1, wood[idx("herbs")], 1e-9, "herbs in the wild, field or forest");
        assertEquals(0, wood[idx("junk")], 1e-9);
        assertEquals(0, Forage.ground(m, 13, 22)[idx("fish")], 1e-9, "two sectors off the stream: none");
        assertTrue(Forage.ground(m, 13, 21)[idx("fish")] > 0, "one off: the bank within reach");
    }

    @Test
    void anOlderExportHasNoFishNoHensAndItsLandByTheTerrain() throws Exception {
        JsonObject o;
        try (var in = WorldMapTest.class.getResourceAsStream("/worldmap-test.json")) {
            o = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
        o.remove("river16"); o.remove("village16"); o.remove("tick");
        WorldMap old = WorldMap.read(new StringReader(o.toString()));
        assertNull(old.river16);
        assertEquals(0, old.river(13, 20), 1e-9);
        assertEquals(0, old.village(2, 2), 1e-9);
        assertEquals(1, old.urban(2, 2), 1e-9, "the town's terrain");
        assertEquals(1, old.hab("forest", 20, 30), 1e-9, "the forest's terrain");
        assertEquals(0, old.hab("industry", 20, 30), 1e-9);
    }

    @Test
    void theCheckIsAComparisonRaisedByTheNightAndTheWeather() {
        int small = idx("small");
        double[] g = only("small");
        int need = Forage.CATCHES.get(small).need();
        assertEquals(0, at(need - 1, g, "hunt", 1, 12, 4, "clear").count()[small], 1e-9, "one short of the need: none, no roll");
        Forage.Expect ok = at(need, g, "hunt", 1, 12, 4, "clear");
        assertEquals(4 * Forage.CATCHES.get(small).perHour(), ok.count()[small], 1e-9, "at the need: the full rate, every hour");
        assertEquals(need, ok.hardest(), "the XP's difficulty: the hardest need passed");
        assertEquals(0, at(need, g, "hunt", 1, 0, 4, "clear").count()[small], 1e-9, "at night the same skill finds nothing (the light +20)");
        assertEquals(need + 20, at(need + 20, g, "hunt", 1, 0, 1, "clear").hardest());
        assertEquals(40, Forage.conditions(0, "fog"), "the night 20 and the fog 20");
        assertEquals(need + 40, at(100, g, "hunt", 1, 0, 1, "fog").hardest());
        assertEquals(2 * Forage.CATCHES.get(small).perHour(), at(need + 10, g, "hunt", 1, 17, 2, "clear").count()[small], 1e-9,
                "17:30 by day, 18:30 at dusk (+10): both passed at need + 10");
        assertEquals(0, at(100, g, "gather", 1, 12, 4, "clear").hardest(), "rats are not gathered: each activity its own finds");
        int seeds = idx("seeds");
        Forage.Expect bySkill = Forage.expect(s -> s.equals("Biology") ? 15 : 0, only("seeds"), "gather", 3, 12, 2, "clear", 1);
        assertTrue(bySkill.count()[seeds] > 0, "the seeds by Biology, as the base's Gather wild seeds");
    }

    @Test
    void theHourIsSharedAmongWhatHeCanFind() {
        int small = idx("small"), fish = idx("fish"), hens = idx("hens");
        double[] g = only("small", "fish");
        Forage.Expect both = at(100, g, "hunt", 2, 12, 4, "clear");
        assertEquals(4 * Forage.CATCHES.get(small).perHour() / 2, both.count()[small], 1e-9, "half his hours on the rats");
        assertEquals(4 * Forage.CATCHES.get(fish).perHour() / 2, both.count()[fish], 1e-9, "half on the fish");
        double[] g3 = only("small", "hens");
        Forage.Expect rats = at(Forage.CATCHES.get(small).need(), g3, "hunt", 2, 12, 4, "clear");
        assertEquals(0, rats.count()[hens], 1e-9, "the hens beyond him");
        assertEquals(4 * Forage.CATCHES.get(small).perHour(), rats.count()[small], 1e-9, "so all his hours go to what he can catch");
        double[] half = only("fish");
        half[fish] = 0.5;
        assertEquals(0.5 * 4 * Forage.CATCHES.get(fish).perHour(), at(100, half, "hunt", 2, 12, 4, "clear").count()[fish], 1e-9, "the rate by the ground");
    }

    @Test
    void theSeasons() {
        int eggs = idx("eggs"), fish = idx("fish"), mush = idx("mushrooms");
        assertEquals(0.2, at(100, only("eggs"), "hunt", 0, 12, 4, "clear").count()[eggs] / at(100, only("eggs"), "hunt", 1, 12, 4, "clear").count()[eggs],
                1e-9, "the hens lay little in winter");
        assertEquals(0.3, at(100, only("fish"), "hunt", 0, 12, 4, "clear").count()[fish] / at(100, only("fish"), "hunt", 2, 12, 4, "clear").count()[fish],
                1e-9, "the ice on the ponds");
        Forage.Expect winter = at(100, only("mushrooms", "herbs"), "gather", 0, 12, 4, "clear");
        assertEquals(0, winter.count()[mush], 1e-9, "no mushrooms in winter");
        assertEquals(4 * Forage.CATCHES.get(idx("herbs")).perHour() * 0.1, winter.count()[idx("herbs")], 1e-9,
                "and they take none of the hours: all on the herbs (a tenth of them in winter)");
    }

    @Test
    void theAnimalsAreDressedAsRawFoodTheRestComeAsTheyAre() {
        int[] n = new int[Forage.CATCHES.size()];
        n[idx("hens")] = 10;
        n[idx("fish")] = 4;
        n[idx("eggs")] = 3;
        n[idx("herbs")] = 5;
        n[idx("junk")] = 2;
        n[idx("aconite")] = 1;
        Map<String, Integer> best = Forage.items(n, 100, false);
        assertEquals(20, best.get(Items.storeId("Food", 1, 1, "Raw meat")), "10 hens of 1 kg, 2 portions a kg, all of it at Survival 100");
        assertEquals(6, best.get(Items.storeId("Food", 1, 1, "Raw fish")), "4 fish of 0.75 kg of flesh");
        assertEquals(3, best.get(Items.storeId("Food", 1, 1, "Eggs")));
        assertEquals(5, best.get(Items.storeId("Medicine", 1, 1, "Herbs")));
        assertEquals(2, best.get(Items.storeId("Salvage", 1, 1, "Junk")));
        assertEquals(1, best.get(Items.storeId("Chemicals", 1, 2, "Aconite")), "the aconite: found only, as RULED");
        assertEquals(10, Forage.items(n, 0, false).get(Items.storeId("Food", 1, 1, "Raw meat")), "half of the meat at Survival 0");
        assertEquals(5, Forage.items(n, 0, false).get(Items.storeId("Medicine", 1, 1, "Herbs")), "herbs need no butcher");
        assertEquals(40, Forage.items(n, 100, true).get(Items.storeId("Food", 1, 1, "Raw meat")), "the Hunter: double meat from creatures");
        Production.ItemType food = Production.TYPES.get("Food");
        for (String item : new String[]{"Raw meat", "Eggs", "Raw fish", "Wild mushrooms", "Wild greens"}) {
            assertTrue(food.items.stream().anyMatch(x -> x.name.equals(item) && x.tier == 1 && x.rarity == 1), item + ": Food I R1 (the TTR: a raw portion)");
            assertEquals(Meals.harmText("Food", 1, 1, "Raw meat"), Meals.harmText("Food", 1, 1, item), item + ": raw as the meat is");
        }
        for (Forage.Catch c : Forage.CATCHES) {
            Production.ItemType t = Production.TYPES.get(c.type());
            assertNotNull(t, c.type());
            assertTrue(t.items.stream().anyMatch(x -> x.name.equals(c.item()) && x.tier == c.tier() && x.rarity == c.rarity()),
                    c.key() + ": " + c.item() + " is a name of " + c.type() + " " + c.tier() + " R" + c.rarity());
        }
    }

    @Test
    void survivalLowersTheMishaps() {
        assertEquals(1, Forage.harm(0), 1e-9);
        assertEquals(0.5, Forage.harm(75), 1e-9);
        assertEquals(0.1, Forage.harm(150), 1e-9, "never below a tenth");
        assertTrue(Forage.harm(40) < Forage.harm(20));
        double[] ruins = Forage.ground(Travel.map, 3, 3);
        PlayerMock a = player(), b = player();
        Character low = plugin.character(a), high = plugin.character(b);
        low.points[Rules.skillIndex("Survival")] += (int) Math.round(15 - low.skill("Survival"));
        high.points[Rules.skillIndex("Survival")] += 400;
        assertTrue(low.skill("Survival") >= Forage.CATCHES.get(idx("junk")).need() && low.skill("Survival") < 30, "low " + low.skill("Survival"));
        assertTrue(high.skill("Survival") >= 135, "high " + high.skill("Survival"));
        // the same luck (0.05) for both: 8 hours' cut chance 24 %; × 0.9 for the low one, × 0.1 for the high one
        Forage.Haul l = Forage.haul(low, ruins, "scavenge", 1, 12, 8, "clear", 1, WorldMapTest.fixed(0.05), true);
        Forage.Haul h = Forage.haul(high, ruins, "scavenge", 1, 12, 8, "clear", 1, WorldMapTest.fixed(0.05), true);
        assertTrue(l.hardest() > 0 && h.hardest() > 0, "both scavenged");
        assertFalse(l.harms().isEmpty(), "the unskilled one cut himself");
        assertTrue(h.harms().isEmpty(), "the skilled one did not: " + h.harms());
        assertEquals(0.02, Forage.biteChance(1), 1e-9);
        assertEquals(Forage.BITE_MAX, Forage.biteChance(100), 1e-9, "at most 30 % a forage");
        assertEquals(10, Forage.rats(10, WorldMapTest.fixed(0.0)), "every one a rat");
        assertEquals(0, Forage.rats(10, WorldMapTest.fixed(0.9)), "every one a pigeon");
    }

    @Test
    void theLandsLuckIsAPoissonDrawOnWhatHeCouldExpect() {
        Random r = new Random(3);
        assertEquals(0, Forage.draw(0, r));
        double s = 0;
        for (int k = 0; k < 4000; k++) s += Forage.draw(2.5, r);
        assertEquals(2.5, s / 4000, 0.1);
        double big = 0;
        for (int k = 0; k < 400; k++) big += Forage.draw(80, r);
        assertEquals(80, big / 400, 2);
    }

    @Test
    void foragingFromTheMenuFeedsThePartyAndPassesItsHours() {
        Travel.here("Westtown");
        Travel.map.kinds.clear();   // a quiet land: nothing meets the party (the encounter roll has nothing to draw)
        PlayerMock p = player();
        Character c = plugin.character(p);
        c.points[Rules.skillIndex("Survival")] += 200;   // every check passed, night or day
        double t0 = c.now();
        long xp0 = c.xp;
        Menus.actions(p);
        click("Travel (the world map)");
        Ui.Page f = click("Forage here");
        assertTrue(f.text().contains("Hunt and fish (the land here: 100 % left, renewing):") && f.text().contains("Gather plants (the land here: 100 % left, renewing):")
                && f.text().contains("Scavenge (the stock here: 100 % left):"), f.text());
        assertTrue(f.text().contains("rats and pigeons") && f.text().contains("none near: carp and pike"), f.text());
        assertNotNull(f.button("Scavenge: 4 h"), f.labels().toString());
        click("Hunt and fish: 8 h");
        assertEquals(8, c.now() - t0, 1e-6, "8 hours passed");
        assertTrue(c.outside);
        assertTrue(food(p, "Raw meat") > 0, "rats, pigeons and hens dressed");
        assertEquals(0, food(p, "Raw fish"), "no water at Westtown");
        assertTrue(c.xp > xp0, "the check's XP");
        assertTrue(Travel.scene.isEmpty());
    }

    @Test
    void scavengingThinsTheSectorsStock() {
        Travel.here("Westtown");
        Travel.map.kinds.clear();
        PlayerMock p = player();
        plugin.character(p).points[Rules.skillIndex("Survival")] += 200;
        int[] cell = Travel.cell(Travel.pi, Travel.pj);
        int sector = cell[0] * Travel.map.w + cell[1];
        assertEquals(1, Forage.stock(sector), 1e-9);
        int junk = 0;
        for (int k = 0; k < 3 && junk == 0; k++) { Forage.forage(plugin, p, "scavenge", 8, new Random(70 + k)); junk = count(p, "Salvage", 1, 1, "Junk"); }
        assertTrue(junk > 0, "junk from Westtown's ruins");
        double left = Forage.stock(sector);
        assertTrue(left < 1 && left > 0, "searched: " + left);
        double[] g = Forage.ground(Travel.map, cell[0], cell[1]);
        assertEquals(left, Forage.expect(s -> 100, g, "scavenge", 1, 12, 1, "clear", left).count()[idx("junk")]
                / Forage.expect(s -> 100, g, "scavenge", 1, 12, 1, "clear", 1).count()[idx("junk")], 1e-9, "the finds thin with the stock");
        assertEquals(1, Forage.stock(sector + 1), 1e-9, "the next sector untouched");
    }

    @Test
    void theStockIsSavedWithTheJourney() throws Exception {
        Path dir = Files.createTempDirectory("forage");
        try (var in = WorldMapTest.class.getResourceAsStream("/worldmap-test.json")) { Files.copy(in, dir.resolve("worldmap.json")); }
        Travel.load(dir);
        Travel.searched.put(123, 12.5);
        Travel.foraged.put("hunt:5", 3.25);
        Travel.renewDay = 4;
        Travel.safe.add(new Travel.Safe(3, 3, 20));
        Travel.save();
        Travel.searched.clear();
        Travel.load(dir);
        assertEquals(12.5, Travel.searched.get(123), 1e-9);
        assertEquals(3.25, Travel.foraged.get("hunt:5"), 1e-9);
        assertEquals(4, Travel.renewDay);
        assertEquals(java.util.List.of(new Travel.Safe(3, 3, 20)), Travel.safe);
    }

    @Test
    void aJourneySavedOnAnotherBoxIsMovedOntoThisMap() throws Exception {   // `09j`: the district's journey onto the region's map
        Path dir = Files.createTempDirectory("journey");
        try (var in = WorldMapTest.class.getResourceAsStream("/worldmap-test.json")) { Files.copy(in, dir.resolve("worldmap.json")); }
        Travel.load(dir);
        WorldMap m = Travel.map;
        // a journey saved on a smaller map: its box 10 sectors east and 5 south of this one's corner, 20 sectors wide
        JsonObject o = new JsonObject();
        o.addProperty("bx0", m.bx0 + 10); o.addProperty("by0", m.by0 + 5); o.addProperty("w", 20);
        o.addProperty("i", 3.5); o.addProperty("j", 4.5); o.addProperty("season", 2); o.addProperty("marched", 0.0); o.addProperty("marchDay", 7);
        JsonObject s = new JsonObject(); s.addProperty(String.valueOf(2 * 20 + 7), 6.0); o.add("searched", s);         // its sector (2, 7)
        JsonObject f = new JsonObject(); f.addProperty("hunt:" + (4 * 20 + 1), 2.5); o.add("foraged", f);             // its (4, 1)
        o.add("safe", JsonParser.parseString("[[1, 2, 30]]"));
        o.add("nests", JsonParser.parseString("[[0, 19, 40]]"));
        Files.writeString(dir.resolve("travel.json"), o.toString());
        Travel.load(dir);
        assertEquals(8.5, Travel.pi, 1e-9, "the party moved with its box");
        assertEquals(14.5, Travel.pj, 1e-9);
        assertEquals(Map.of(7 * m.w + 17, 6.0), Travel.searched, "the searched sector moved");
        assertEquals(Map.of("hunt:" + (9 * m.w + 11), 2.5), Travel.foraged, "the hunted one too");
        assertEquals(java.util.List.of(new Travel.Safe(6, 12, 30)), Travel.safe);
        assertEquals(java.util.List.of(new Travel.NestsGone(5, 29, 40)), Travel.nestsGone);
        Travel.save();   // saved again it keeps this map's box: nothing moves at the next load
        Travel.load(dir);
        assertEquals(8.5, Travel.pi, 1e-9);
        assertEquals(Map.of(7 * m.w + 17, 6.0), Travel.searched);
        // one saved before journeys kept a box was the district's: off this made-up map, the party starts again at its first place
        o.remove("bx0"); o.remove("by0"); o.remove("w");
        Files.writeString(dir.resolve("travel.json"), o.toString());
        Travel.load(dir);
        assertEquals(m.places.get(0).i() + 0.5, Travel.pi, 1e-9, "the start");
        assertTrue(Travel.searched.isEmpty() && Travel.foraged.isEmpty() && Travel.safe.isEmpty() && Travel.nestsGone.isEmpty(), "nothing of it here");
    }

    @Test
    void mushroomsInTheWood() {
        Travel.here("Deep Wood");
        Travel.map.kinds.clear();
        Travel.season = 3;
        PlayerMock p = player();
        plugin.character(p).points[Rules.skillIndex("Survival")] += 200;
        int got = 0;
        for (int k = 0; k < 4 && got == 0; k++) { Forage.forage(plugin, p, "gather", 12, new Random(90 + k)); got = food(p, "Wild mushrooms"); }
        assertTrue(got > 0, "the autumn's mushrooms");
        assertEquals(0, food(p, "Raw meat"), "gathering hunts nothing");
    }

    @Test
    void fishByTheStream() {
        Travel.here("Roadside");
        Travel.map.kinds.clear();
        PlayerMock p = player();
        plugin.character(p).points[Rules.skillIndex("Survival")] += 200;
        int fish = 0;
        for (int k = 0; k < 4 && fish == 0; k++) { Forage.forage(plugin, p, "hunt", 8, new Random(40 + k)); fish = food(p, "Raw fish"); }
        assertTrue(fish > 0, "carp and pike by the stream");
        assertEquals(0, food(p, "Eggs"), "no village by the road");
    }

    @Test
    void somethingMayComeUponThemAndEndTheForage() {
        Travel.here("Westtown");
        PlayerMock p = player();
        Character c = plugin.character(p);
        double t0 = c.now();
        int[] cell = Travel.cell(Travel.pi, Travel.pj);
        assertTrue(WorldMap.total(Travel.map.table(cell[0], cell[1], Travel.season, true)) > 0, "Westtown's dogs and its Radmie: a hazard");
        String r = Forage.forage(plugin, p, "hunt", 8, WorldMapTest.fixed(0.0));   // the roll always meets, in the first hour
        assertTrue(r.contains("After 1 h something came upon you"), r);
        assertFalse(Travel.scene.isEmpty(), "the scene waits on the Travel menu");
        assertEquals(1, c.now() - t0, 1e-6, "only the hour before it came");
        assertTrue(Forage.forage(plugin, p, "hunt", 4, new Random(1)).startsWith("! an encounter waits"));
        Travel.scene.clear();
        assertTrue(Forage.forage(plugin, p, "hunt", 0, new Random(1)).startsWith("!"));
        assertTrue(Forage.forage(plugin, p, "hunt", 13, new Random(1)).startsWith("!"));
        assertTrue(Forage.forage(plugin, p, "fly", 4, new Random(1)).startsWith("!"));
    }

    @Test
    void theStayRollsAsTheMarch() {
        Travel.here("Westtown");
        Travel.Walk met = Travel.stay(8, 12, WorldMapTest.fixed(0.0));
        assertFalse(met.encs().isEmpty());
        assertEquals(1, met.hours(), 1e-9, "the first hour");
        Travel.map.kinds.clear();
        Travel.Walk quiet = Travel.stay(8, 12, WorldMapTest.fixed(0.0));
        assertTrue(quiet.encs().isEmpty());
        assertEquals(8, quiet.hours(), 1e-9);
        assertEquals("done", quiet.why());
    }

    @Test
    void theLandDepletesAndRenewsTheScavengingIsFinite() {
        Travel.here("Westtown");
        Travel.map.kinds.clear();
        PlayerMock p = player();
        Character c = plugin.character(p);
        c.points[Rules.skillIndex("Survival")] += 200;
        int[] cell = Travel.cell(Travel.pi, Travel.pj);
        int sector = cell[0] * Travel.map.w + cell[1];
        assertEquals(1, Forage.forageStock("hunt", sector), 1e-9);
        Forage.forage(plugin, p, "hunt", 8, new Random(5));
        assertEquals(8, Travel.foraged.get("hunt:" + sector), 1e-9, "eight forager-hours of hunting");
        double hunted = Forage.forageStock("hunt", sector);
        assertEquals(Math.exp(-8 / Forage.FORAGE_H), hunted, 1e-9);
        assertEquals(1, Forage.forageStock("gather", sector), 1e-9, "the plants untouched by the hunt");
        double[] g = Forage.ground(Travel.map, cell[0], cell[1]);
        assertEquals(hunted, Forage.expect(s -> 100, g, "hunt", 1, 12, 1, "clear", hunted).count()[idx("small")]
                / Forage.expect(s -> 100, g, "hunt", 1, 12, 1, "clear", 1).count()[idx("small")], 1e-9, "fewer finds on the land hunted");
        Forage.forage(plugin, p, "scavenge", 4, new Random(6));
        double searched = Travel.searched.get(sector);
        int day = Travel.renewDay;
        Travel.renew(day + 10);
        assertEquals(8 * Math.pow(Travel.RENEW, 10), Travel.foraged.get("hunt:" + sector), 1e-9, "ten days' renewal");
        assertEquals(searched, Travel.searched.get(sector), 1e-9, "the scavenged stock never comes back");
        Travel.renew(day + 200);
        assertNull(Travel.foraged.get("hunt:" + sector), "renewed in full");
    }
    /** 72nd (Marek 12-16: Forage's wrecks at placeholder rates): kilos by the find-cost model, a big find only for a party that can move it. */
    @Test
    void aBigFindNeedsThePeopleToMoveItHome() {
        double[] roads = only("oldcars", "cars", "ecars");
        Forage.Expect alone = Forage.expect(s -> 100, roads, "scavenge", 1, 12, 1, "clear", 1, 1);
        assertEquals(0, alone.count()[idx("cars")], 1e-9, "one forager cannot push a car home");
        Forage.Expect five = Forage.expect(s -> 100, roads, "scavenge", 1, 12, 1, "clear", 1, 5);
        assertEquals(0, five.count()[idx("cars")], 1e-9, "five cannot either: a car needs six");
        Forage.Expect six = Forage.expect(s -> 100, roads, "scavenge", 1, 12, 1, "clear", 1, 6);
        assertEquals(0, six.count()[idx("ecars")], 1e-9, "an electric car needs eight");
        assertTrue(six.count()[idx("cars")] > 0 && six.count()[idx("oldcars")] > 0, "six push today's and old cars home");
        Forage.Expect eight = Forage.expect(s -> 100, roads, "scavenge", 1, 12, 1, "clear", 1, 8);
        double cars = eight.count()[idx("oldcars")] + eight.count()[idx("cars")] + eight.count()[idx("ecars")];
        assertEquals(0.05 * 326.5 + 0.25 * 350.0 + 0.70 * 327.3, cars, 1e-6, "the hour among the ages by what stands, each at its kilos");
        double[] ruins = only("junk", "whitegoods", "smartgoods");
        Forage.Expect two = Forage.expect(s -> 100, ruins, "scavenge", 1, 12, 1, "clear", 1, 2);
        assertEquals(0, two.count()[idx("whitegoods")] + two.count()[idx("smartgoods")], 1e-9, "an appliance needs three to carry");
        assertEquals(4.0, two.count()[idx("junk")], 1e-9, "junk picked at the waste pickers' 4 kg an hour, the hour its own");
        Forage.Expect three = Forage.expect(s -> 100, ruins, "scavenge", 1, 12, 1, "clear", 1, 3);
        assertEquals(4.0 / 2, three.count()[idx("junk")], 1e-9, "the hour shared between junk and the appliances (one kind)");
        assertEquals(63.5 / Production.nameKg("Salvage", "Smart appliances") / 2 * 0.9, three.count()[idx("smartgoods")], 1e-6,
                "the appliances' half hour, nine in ten of them the 2040s', in their own unit (129: lighter by its cost a kilo)");
    }
}
