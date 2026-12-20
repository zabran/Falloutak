package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 0.268.0, Marek 12-13 (32nd, on salt and the communities' goods missing from the land's plenty): *"this is exactly the most basic
 * premise we work with from the start and why we have made several rounds just about salt (and also advantages of several of
 * communities). Yes, if it is missing, it is a bug and please fix it."* Salt lacks where its works are far and abounds at them; a
 * community's kinds abound round its seat; a caravan's salt row is priced as salt.
 */
class GoodsSourcesTest extends MockGame {

    @BeforeEach
    void map() { Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() { Travel.map = null; Travel.file = null; Travel.season = 3; Caravans.deals.clear(); plugin.barter.store.markets.clear(); }

    static final String SALT_ID = Items.storeId("Chemicals", 1, 2, "Salt");

    @Test
    void saltIsItsOwnKindInTheMarkets() {
        assertEquals("Salt", Barter.kindOf("Chemicals", 1, 2), "salt's row");
        assertEquals("Chemicals", Barter.kindOf("Chemicals", 1, 1));
        assertEquals("Chemicals", Barter.kindOf("Chemicals", 2, 2));
        assertEquals("Salt", Barter.typeOf(SALT_ID));
        assertEquals("Chemicals", Barter.typeOf(Items.storeId("Chemicals", 1, 1, "Lye")));
        assertTrue(Barter.KINDS.contains("Salt"), "market research speaks of it");
        assertEquals(1.8, Barter.PER_HEAD.get("Salt"), 1e-9, "a head's ~9 kg a year, all bought");
        assertEquals(java.util.List.of(SALT_ID), Barter.goods("Salt"), "the salt-works sell salt");
    }

    @Test
    void saltLacksFarFromItsWorksAndAboundsAtThem() {
        assertEquals(1, Barter.saltTerm(0), 1e-9);
        assertEquals(0, Barter.saltTerm(Barter.SALT_REACH / 2), 1e-9);
        assertEquals(-1, Barter.saltTerm(Barter.SALT_REACH), 1e-9);
        assertEquals(-1, Barter.saltTerm(240), 1e-9, "Jihlava, ~240 km from Bad Ischl");
        assertEquals(0.3, Barter.saltTerm(70), 1e-9, "Linz, ~70 km");
        Map<String, Double> none = Barter.landAt(Travel.map, 13, 20);
        assertEquals(-1, Barter.plenty("Salt", none), 1e-9, "no works on the map: none of its own");
        assertTrue(Barter.research(50, none).get(0).contains("Salt"), Barter.research(50, none).toString());
        assertFalse(Barter.produced(none).contains("Salt"));
        Travel.map.places.add(new WorldMap.Place("Bad Ischl", 13, 21));
        Map<String, Double> works = Barter.landAt(Travel.map, 13, 20);
        assertTrue(Barter.plenty("Salt", works) > 0.99, "at the works: " + Barter.plenty("Salt", works));
        assertTrue(Barter.produced(works).contains("Salt"));
        assertEquals("the salt-works", Barter.producerName("Roadside", "Salt"));
        assertEquals(0, Barter.plenty("Salt", null), 1e-9, "unknown land: middling");
    }

    @Test
    void aCaravanPaysForSaltWhereItLacksAndGetsItCheapAtItsWorks() {
        int far = Caravans.unit(plugin.barter, "Roadside", "Chemicals", 1, 2, true, 100, 0);
        int lye = Caravans.unit(plugin.barter, "Roadside", "Chemicals", 1, 1, true, 100, 0);
        Travel.map.places.add(new WorldMap.Place("Bad Ischl", 13, 21));
        int near = Caravans.unit(plugin.barter, "Roadside", "Chemicals", 1, 2, true, 100, 0);
        assertTrue(far > near, "dearer far from the works: " + far + " vs " + near);
        assertTrue(far > Talks.value("Chemicals", 1, 2), "salt lacking: dearer than its worth (93: by the work): " + far + " vs " + Talks.value("Chemicals", 1, 2) + ", the R1 " + lye);
        int sellFar = Caravans.unit(plugin.barter, "Westtown", "Chemicals", 1, 2, false, 100, 0);
        Travel.map.places.removeIf(q -> q.name().equals("Bad Ischl"));
        assertTrue(Caravans.unit(plugin.barter, "Westtown", "Chemicals", 1, 2, false, 100, 0) > sellFar, "it sells for more where none is near");
        Caravans.Order o = new Caravans.Order();
        o.type = "Chemicals"; o.tier = 1; o.rarity = 2;
        assertEquals("Salt", o.kind());
    }

    /** 77th (Marek 12-16, on the plugin's market selling a holder's kind at x0.5 at its seat): *"yes, oligopoly exception"*. */
    @Test
    void theFewNeverSellTheirOligopolyCheaperForTheirPlenty() {
        assertTrue(Talks.oligopoly("Machinery", 3, 1), "Machinery III: the few holders' (75th)");
        assertFalse(Talks.oligopoly("Machinery", 1, 1), "Machinery I: anyone's");
        assertFalse(Talks.oligopoly("Food", 3, 1), "what people need to survive: none");
        assertEquals(0, Barter.asking(true, 0.8), 1e-9, "their plenty: never cheaper");
        assertEquals(-0.5, Barter.asking(true, -0.5), 1e-9, "a lack: dearer still");
        assertEquals(0.8, Barter.asking(false, 0.8), 1e-9, "anyone's goods: as the plenty says");
        assertTrue(Barter.plenty("Machinery", Barter.landAt(Travel.map, 13, 20)) >= 0, "the fixture's land: no lack of machinery");
        int m3 = Caravans.unit(plugin.barter, "Roadside", "Machinery", 3, 1, true, 100, 0);
        int m1 = Caravans.unit(plugin.barter, "Roadside", "Machinery", 1, 1, true, 100, 0);
        Travel.map.places.add(new WorldMap.Place("Žďár nad Sázavou", 13, 21));   // Žďár's ironworks: machinery abounds at the seat
        try {
            assertTrue(Barter.plenty("Machinery", Barter.landAt(Travel.map, 13, 20)) > 0.9, "at the ironworks' seat");
            assertTrue(Caravans.unit(plugin.barter, "Roadside", "Machinery", 1, 1, true, 100, 0) < m1, "Machinery I cheaper where it abounds");
            assertEquals(m3, Caravans.unit(plugin.barter, "Roadside", "Machinery", 3, 1, true, 100, 0), "Machinery III at the holders' price");
        } finally {
            Travel.map.places.removeIf(q -> q.name().equals("Žďár nad Sázavou"));
        }
    }

    @Test
    void foodIsPoorOnHotGround() {
        assertArrayEquals(new double[]{1, 0.52, 0.22, 0}, Barter.CLEAN, 1e-9, "the run of record's villagers alive by their ground, against clean's");
        Map<String, Double> land = new java.util.HashMap<>(Map.of("field", 1.0, "village", 0.5));
        assertEquals(1, Barter.plenty("Food", land), 1e-9, "clean fields: plenty");
        land.put("clean", 0.22);
        assertEquals(2 * 0.22 - 1, Barter.plenty("Food", land), 1e-9, "medium ground: food is poor");
        assertEquals(Barter.plenty("Food", land), Barter.plenty("Seeds", land), 1e-9);
        assertEquals(Barter.plenty("Wood", Map.of("forest", 1.0)), Barter.plenty("Wood", Map.of("forest", 1.0, "clean", 0.0)), 1e-9, "only the food kinds");
        double c = Barter.clean(Travel.map, 13, 20);
        assertTrue(c >= 0 && c <= 1);
        assertEquals(c, Barter.landAt(Travel.map, 13, 20).get("clean"), 1e-9);
        int hot = 0;
        for (int i = 0; i < Travel.map.h; i++) for (int j = 0; j < Travel.map.w; j++) if (Travel.map.groundAt(i, j) >= 2) hot++;
        assertTrue(hot > 0, "the fixture has hot ground");
        assertTrue(Barter.clean(Travel.map, 25, 35) < Barter.clean(Travel.map, 3, 3) || Travel.map.groundAt(3, 3) >= 2, "less clean where it is hot");
    }

    @Test
    void aCommunityMakesItsKindsAbundantRoundItsSeat() {
        Map<String, Double> before = Barter.landAt(Travel.map, 13, 20);
        double med = Barter.plenty("Medicine", before);
        assertFalse(Barter.produced(before).contains("Medicine"));
        Travel.map.places.add(new WorldMap.Place("Javořice", 13, 22, "site", ""));   // the pickers' wood, a site as on the GM's map (no town: the towns' ranks stay)
        Map<String, Double> after = Barter.landAt(Travel.map, 13, 20);
        assertTrue(Barter.plenty("Medicine", after) > med + 0.9, "the pickers' crude penicillin: " + Barter.plenty("Medicine", after) + " vs " + med);
        assertTrue(Barter.produced(after).contains("Medicine"));
        assertTrue(Barter.producer("Roadside", "Medicine").startsWith("the mushroom pickers"), Barter.producer("Roadside", "Medicine"));
        assertEquals("the mushroom pickers", Barter.producerName("Roadside", "Medicine"));
        double far = Barter.sources(Travel.map, 13, 22 + Barter.SOURCE_KM / Travel.map.ex).getOrDefault(Barter.SRC + "Medicine", 0.0);
        assertEquals(0, far, 0.05, "nothing at its reach");
        assertEquals(Barter.plenty("Metal", before), Barter.plenty("Metal", after), 1e-9, "only its own kinds");
        assertTrue(Barter.producer("Roadside", "Wood").contains(" of Roadside"), "the land's own producers keep their place");
    }
}
