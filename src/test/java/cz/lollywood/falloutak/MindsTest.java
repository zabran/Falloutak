package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** TODO 77, the 231st: the thinking robots, at home with their communities and with the traders' caravans, never alone ({@link Minds}). */
class MindsTest extends MockGame {

    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); Minds.dice = new Random(); Talks.wares.clear(); }

    private static WorldMap.Kind kind(String key, String peace) { return new WorldMap.Kind(key, key, 1, 1, 0, new double[]{1, 1, 1, 1}, peace, 6, 0, 30, 6); }

    private static Travel.Met met(String key, String type) { return new Travel.Met(new WorldMap.Encounter(kind(key, type), type, 6), true); }

    @Test
    void someTradersBringOneNobodyElseDoesByChance() {
        Random r = new Random(5);
        int[] n = new int[4];
        for (int i = 0; i < 8000; i++) n[Minds.drawn(met("traders", "trade").e, r).ordinal()]++;
        assertEquals(8000 * (1 - Minds.SHARE), n[0], 150);
        for (int k = 1; k < 4; k++) assertEquals(8000 * Minds.SHARE / 3, n[k], 70, Minds.Part.values()[k].name());
        for (String k : new String[]{"raiders:pond", "bands", "patrol:count", "creature:boar"}) assertEquals(Minds.Part.NONE, Minds.drawn(met(k, "talk").e, WorldMapTest.fixed(0)), k);
        assertFalse(Travel.map.kinds.keySet().stream().anyMatch(k -> k.contains("mind") || k.startsWith("robot:humanoid-light")), "none goes the roads alone");
    }

    @Test
    void atHomeOneOfThePatrolIsOne() {
        for (String k : Minds.HOMES.keySet()) { assertTrue(Minds.figure(k, 0)); assertFalse(Minds.figure(k, 1), "one of them"); }
        assertFalse(Minds.figure("patrol:count", 0));
        assertFalse(Minds.figure("traders", 0));
        Travel.Met m = met("traders", "trade");
        m.mind = Minds.Part.GUARD;
        Travel.scene.add(m);
        assertTrue(Minds.figure("traders", 0));
        PlayerMock p = player();
        Travel.scene.clear();
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(kind("patrol:vir", "talk"), "fight", 4), true));
        Travel.sceneTerrain = "field";
        assertFalse(Travel.battleMap(plugin, p, Arena.Mode.AMBUSH).startsWith("!"));
        var ts = plugin.battle.state(p).fight.targets.values();
        assertTrue(ts.size() >= 4, "four of them, perhaps a drone too");
        assertEquals(1, ts.stream().filter(t -> t.name.equals(Minds.NAME) && t.machine && !t.net).count(), "its own mind, on nobody's net");
        plugin.battle.stop(p);
    }

    @Test
    void thePorterCarriesMoreAndTheTraderKnowsThePrices() {
        Travel.Met plain = met("traders", "trade"), porter = met("traders", "trade"), trader = met("traders", "trade");
        porter.mind = Minds.Part.PORTER;
        trader.mind = Minds.Part.TRADER;
        double few = 0, many = 0;
        for (int i = 0; i < 40; i++) {
            Talks.stock(plain, new Random(i)); few += Talks.wares.values().stream().mapToInt(x -> x).sum();
            Talks.stock(porter, new Random(i)); many += Talks.wares.values().stream().mapToInt(x -> x).sum();
        }
        assertTrue(many > few * 1.2, few + " -> " + many);
        Talks.stock(trader, new Random(3));
        assertEquals(Barter.SLACK_MIN, Talks.slack, 1e-9, "little to haggle");
        String cell = Production.TYPES.get("Power").items.stream().filter(n -> n.tier == 3).map(n -> Items.storeId("Power", n.tier, n.rarity, n.name)).findFirst().orElseThrow();
        assertEquals(Minds.POWER, Minds.wants(trader, cell), 1e-9, "power is its food");
        assertEquals(1, Minds.wants(porter, cell), 1e-9);
        assertEquals(1, Minds.wants(trader, Items.storeId("Food", 1, 1, "Raw meat")), 1e-9);
        assertEquals(1, Minds.wants(null, cell), 1e-9);
    }

    @Test
    void aWordWithIt() {
        PlayerMock p = player();
        Travel.Met m = met("traders", "trade");
        Travel.scene.add(m);
        Travel.menu(plugin, p);
        assertFalse(page().labels().contains("A word with their robot"));
        assertFalse(Travel.sceneText().contains("robot"));
        m.mind = Minds.Part.TRADER;
        assertTrue(Travel.sceneText().contains("the one who trades is a thinking robot"));
        Travel.menu(plugin, p);
        said(p);
        click("A word with their robot");
        assertTrue(said(p).contains("Between the towns I go with people"));
        for (String k : Minds.HOMES.keySet()) assertFalse(Minds.says(met(k, "talk")).isEmpty());
        assertEquals(Minds.REGULATORS, Minds.says(met(Minds.UNION, "talk")));
        assertEquals("", Minds.says(met("patrol:count", "talk")));
    }
}
