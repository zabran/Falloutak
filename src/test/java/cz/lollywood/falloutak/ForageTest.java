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
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 94, the forage action (`09d` §1, RULED 12-02: *"hens, rats, pigeons and fish - agreed."*): hours where the party stands, each
 * forager's Survival against each catch's need hour by hour (a check, no roll), rats and pigeons in ruins, hens and eggs in villages, fish
 * by water (the world map's river16 / village16), the catch dressed as raw food, the rats' bites, the march's roll while it stands.
 */
class ForageTest extends MockGame {

    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.weather = "clear"; Travel.weatherSet = true; }

    @AfterEach
    void noMap() {
        Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); Travel.weatherSet = false;
        Travel.weather = "clear";
    }

    static int count(PlayerMock p, String name) {
        int n = 0;
        for (ItemStack it : p.getInventory().getContents()) { String id = Items.id(it); if (id != null && id.equals(Items.thingId("Food", 1, 1, name))) n += it.getAmount(); }
        return n;
    }

    private static int idx(String key) {
        for (int k = 0; k < Forage.CATCHES.size(); k++) if (Forage.CATCHES.get(k).key().equals(key)) return k;
        throw new AssertionError(key);
    }

    @Test
    void theMapKnowsItsWaterItsVillagesAndItsRuins() {
        WorldMap m = Travel.map;
        assertEquals(0.5, m.river(13, 20), 1e-9, "the fixture's stream down column 20");
        assertEquals(1.0, m.river(22, 10), 1e-9, "its pond");
        assertEquals(0, m.river(13, 22), 1e-9);
        assertEquals(0.5, m.village(2, 2), 1e-9, "the village on Westtown's edge");
        assertEquals(1.0, m.urban(2, 2), 1e-9, "Westtown's town");
        assertEquals(0, m.urban(13, 30), 1e-9, "the forest");
        double[] roadside = Forage.ground(m, 13, 20), westtown = Forage.ground(m, 3, 3);
        assertEquals(1, roadside[idx("fish")], 1e-9, "a stream near: full ground for fish");
        assertEquals(0, roadside[idx("small")], 1e-9);
        assertEquals(0, roadside[idx("hens")], 1e-9);
        assertEquals(1, westtown[idx("small")], 1e-9, "ruins for the rats");
        assertEquals(1, westtown[idx("hens")], 1e-9, "a village for the hens");
        assertEquals(westtown[idx("hens")], westtown[idx("eggs")], 1e-9, "the eggs where the hens are");
        assertEquals(0, westtown[idx("fish")], 1e-9);
        double edge = Forage.ground(m, 13, 22)[idx("fish")];
        assertEquals(0, edge, 1e-9, "two sectors off the stream: none");
        assertTrue(Forage.ground(m, 13, 21)[idx("fish")] > 0, "one off: the bank within reach");
    }

    @Test
    void anOlderExportHasNoFishNoHensAndItsRuinsByTheTerrain() throws Exception {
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
        assertEquals(0, old.urban(13, 20), 1e-9);
    }

    @Test
    void theCheckIsAComparisonRaisedByTheNightAndTheWeather() {
        double[] g = Forage.ground(Travel.map, 3, 3);
        int small = idx("small");
        int need = Forage.CATCHES.get(small).need();
        Forage.Expect below = Forage.expect(need - 1, g, 1, 12, 4, "clear");
        assertEquals(0, below.count()[small], 1e-9, "one short of the need: none, no roll");
        Forage.Expect at = Forage.expect(need, g, 1, 12, 4, "clear");
        assertEquals(4 * Forage.CATCHES.get(small).perHour(), at.count()[small], 1e-9, "at the need: the full rate, every hour");
        assertEquals(need, at.hardest(), "the XP's difficulty: the hardest need passed");
        Forage.Expect night = Forage.expect(need, g, 1, 0, 4, "clear");
        assertEquals(0, night.count()[small], 1e-9, "at night the same skill finds nothing (the light +20)");
        assertEquals(0, night.hardest());
        assertEquals(need + 20, Forage.expect(need + 20, g, 1, 0, 1, "clear").hardest());
        assertEquals(Forage.CATCHES.get(idx("hens")).need() + 20 + 20, Forage.expect(100, g, 1, 0, 1, "fog").hardest(),
                "the night and the fog over the hardest catch here, the hens");
        assertEquals(40, Forage.conditions(0, "fog"), "the night 20 and the fog 20");
        assertEquals(0, Forage.conditions(12, "clear"));
        Forage.Expect dusk = Forage.expect(need + 10, g, 1, 17, 2, "clear");   // 17:30 day, 18:30 dusk (+10)
        assertEquals(2 * Forage.CATCHES.get(small).perHour(), dusk.count()[small], 1e-9, "the hour into dusk passes at need + 10");
    }

    @Test
    void theSeasonsAndTheGround() {
        double[] g = Forage.ground(Travel.map, 3, 3);
        int eggs = idx("eggs");
        double spring = Forage.expect(100, g, 1, 12, 4, "clear").count()[eggs], winter = Forage.expect(100, g, 0, 12, 4, "clear").count()[eggs];
        assertTrue(spring > 0);
        assertEquals(0.2, winter / spring, 1e-9, "the hens lay little in winter");
        double[] w = Forage.ground(Travel.map, 13, 20);
        int fish = idx("fish");
        assertEquals(0.3, Forage.expect(100, w, 0, 12, 4, "clear").count()[fish] / Forage.expect(100, w, 2, 12, 4, "clear").count()[fish], 1e-9,
                "the ice on the ponds");
        double[] half = w.clone();
        half[fish] = 0.5;
        assertEquals(0.5, Forage.expect(100, half, 2, 12, 4, "clear").count()[fish] / Forage.expect(100, w, 2, 12, 4, "clear").count()[fish], 1e-9,
                "the rate by the ground");
        assertEquals(0, Forage.expect(100, Forage.ground(Travel.map, 13, 30), 2, 12, 8, "clear").hardest(), "deep forest: nothing of these, no XP");
    }

    @Test
    void theCatchIsDressedAsRawFoodByTheButchersShare() {
        int[] n = new int[Forage.CATCHES.size()];
        n[idx("hens")] = 10;
        n[idx("fish")] = 4;
        n[idx("eggs")] = 3;
        int[] best = Forage.portions(n, 100, false);
        assertEquals(20, best[0], "10 hens of 1 kg, 2 portions a kg, all of the meat at Survival 100");
        assertEquals(3, best[1], "the eggs as they were gathered");
        assertEquals(6, best[2], "4 fish of 0.75 kg of flesh, 2 portions a kg");
        int[] poor = Forage.portions(n, 0, false);
        assertEquals(10, poor[0], "half of the meat at Survival 0 (the field butcher's share)");
        assertEquals(3, poor[1], "the eggs do not need a butcher");
        assertEquals(40, Forage.portions(n, 100, true)[0], "the Hunter: double meat from creatures");
        int[] rats = new int[Forage.CATCHES.size()];
        rats[idx("small")] = 20;
        assertEquals(6, Forage.portions(rats, 100, false)[0], "20 rats and pigeons of 0.15 kg = 6 portions, a unit of the base's Livestock I butchered (3) twice");
        Production.ItemType food = Production.TYPES.get("Food");
        assertNotNull(food);
        for (String item : Forage.ITEMS)
            assertTrue(food.items.stream().anyMatch(x -> x.name.equals(item) && x.tier == 1 && x.rarity == 1), item + ": a name of Food I R1 (the TTR: a raw portion)");
        for (String item : new String[]{"Raw fish", "Eggs"}) {
            assertEquals(Meals.harmText("Food", 1, 1, "Raw meat"), Meals.harmText("Food", 1, 1, item), item + ": raw as the meat is");
            assertTrue(Meals.harmText("Food", 1, 1, item).contains("food poisoning " + Meals.RAW), Meals.harmText("Food", 1, 1, item));
        }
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
    void theRatsBite() {
        assertEquals(0, Forage.rats(0, new Random(1)));
        assertEquals(10, Forage.rats(10, WorldMapTest.fixed(0.0)), "every one a rat");
        assertEquals(0, Forage.rats(10, WorldMapTest.fixed(0.9)), "every one a pigeon");
        assertEquals(0.02, Forage.biteChance(1), 1e-9);
        assertEquals(Forage.BITE_MAX, Forage.biteChance(100), 1e-9, "at most 30 % a forage");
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
        assertTrue(f.text().contains("rats and pigeons") && f.text().contains("feral hens") && f.text().contains("no rivers and ponds near"), f.text());
        assertNotNull(f.button("Forage 8 hours"), f.labels().toString());
        click("Forage 8 hours");
        assertEquals(8, c.now() - t0, 1e-6, "8 hours passed");
        assertTrue(c.outside);
        assertTrue(count(p, "Raw meat") > 0, "rats, pigeons and hens dressed");
        assertEquals(0, count(p, "Raw fish"), "no water at Westtown");
        assertTrue(c.xp > xp0, "the check's XP");
        assertTrue(Travel.scene.isEmpty());
    }

    @Test
    void fishByTheStream() {
        Travel.here("Roadside");
        Travel.map.kinds.clear();
        PlayerMock p = player();
        plugin.character(p).points[Rules.skillIndex("Survival")] += 200;
        int fish = 0;
        for (int k = 0; k < 4 && fish == 0; k++) { Forage.forage(plugin, p, 8, new Random(40 + k)); fish = count(p, "Raw fish"); }
        assertTrue(fish > 0, "carp and pike by the stream (8 hours: 4 fish expected each time)");
        assertEquals(0, count(p, "Eggs"), "no village by the road");
    }

    @Test
    void somethingMayComeUponThemAndEndTheForage() {
        Travel.here("Westtown");
        PlayerMock p = player();
        Character c = plugin.character(p);
        double t0 = c.now();
        int[] cell = Travel.cell(Travel.pi, Travel.pj);
        assertTrue(WorldMap.total(Travel.map.table(cell[0], cell[1], Travel.season, true)) > 0, "Westtown's dogs and its Radmie: a hazard");
        String r = Forage.forage(plugin, p, 8, WorldMapTest.fixed(0.0));   // the roll always meets, in the first hour
        assertTrue(r.contains("After 1 h something came upon you"), r);
        assertFalse(Travel.scene.isEmpty(), "the scene waits on the Travel menu");
        assertEquals(1, c.now() - t0, 1e-6, "only the hour before it came");
        assertTrue(Forage.forage(plugin, p, 4, new Random(1)).startsWith("! an encounter waits"));
        Travel.scene.clear();
        assertTrue(Forage.forage(plugin, p, 0, new Random(1)).startsWith("!"));
        assertTrue(Forage.forage(plugin, p, 13, new Random(1)).startsWith("!"));
    }

    @Test
    void theStayRollsAsTheMarch() {
        Travel.here("Westtown");
        Travel.Walk quiet;
        WorldMap.Kind dogs = Travel.map.kinds.get("creature:dogs");
        assertNotNull(dogs);
        Travel.Walk met = Travel.stay(8, 12, WorldMapTest.fixed(0.0));
        assertFalse(met.encs().isEmpty());
        assertEquals(1, met.hours(), 1e-9, "the first hour");
        Travel.map.kinds.clear();
        quiet = Travel.stay(8, 12, WorldMapTest.fixed(0.0));
        assertTrue(quiet.encs().isEmpty());
        assertEquals(8, quiet.hours(), 1e-9);
        assertEquals("done", quiet.why());
    }
}
