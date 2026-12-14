package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Marek 12-14, 35th: *"market cap == trip length. If it does not, it is a bug."*; 36th: *"they must buy enough to last till next
 * merchant arrives"*, *"they do know if they must stock up certain goods in advance"*, *"Most caravans and travel (and battles) will
 * clearly happen in autumn"*. Of a kind its land lacks, a town buys at the land's price what it needs from outside until the next
 * merchant it expects; it uses its stock a week a week; only what is sold past the stock-up floods the market.
 */
class MarketStockTest extends MockGame {

    @BeforeEach
    void map() { Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); Travel.season = 2; plugin.barter.store.markets.clear(); }

    @AfterEach
    void noMap() { Travel.map = null; Travel.file = null; Travel.season = 3; plugin.barter.store.markets.clear(); }

    @Test
    void aTownStocksUpUntilTheNextMerchantItExpects() {
        assertEquals(1, Barter.lack("Roadside", "Salt"), 1e-9, "no salt-works on the map: it lacks salt wholly");
        assertEquals(8, Barter.horizon(1, 2), 1e-9, "summer: the usual interval, twice as long where the land lacks it wholly");
        assertEquals(4, Barter.horizon(0, 2), 1e-9, "by a source: every 4 weeks");
        assertEquals(26, Barter.horizon(1, 3), 1e-9, "autumn: through winter and spring, until the roads walk in May");
        assertEquals(16, Barter.horizon(1, 0), 1e-9);
        assertEquals(8, Barter.horizon(1, 1), 1e-9);
        assertEquals(8 * Barter.EAT, plugin.barter.room("Roadside", "Salt"), 1e-9, "a town nobody supplied holds none: it takes 8 weeks' need");
        Travel.season = 3;
        assertEquals(26 * Barter.EAT, plugin.barter.room("Roadside", "Salt"), 1e-9, "autumn: the year's market");
        String plain = Barter.KINDS.stream().filter(k -> Barter.lack("Roadside", k) == 0).findFirst().orElseThrow();
        assertEquals(0, plugin.barter.room("Roadside", plain), 1e-9, plain + ": the land makes enough, nothing to stock up");
        assertEquals(0, plugin.barter.dev("Roadside", "Salt"), 1e-9, "a lacking land's price is its plenty term's");
    }

    @Test
    void aSaleFillsTheStockUpAtTheLandsPriceThenFloods() {
        double room = plugin.barter.room("Roadside", "Salt");
        int first = Caravans.unit(plugin.barter, "Roadside", "Chemicals", 1, 2, false, 100, 0);
        assertEquals(first, Caravans.unit(plugin.barter, "Roadside", "Chemicals", 1, 2, false, 100, room - 0.01), "within the stock-up: the same price");
        assertTrue(Caravans.unit(plugin.barter, "Roadside", "Chemicals", 1, 2, false, 100, room + 0.5) < first, "past it: cheaper");
        plugin.barter.move("Roadside", "Salt", room * Barter.size("Roadside", "Salt"));
        assertEquals(8, plugin.barter.stock("Roadside", "Salt"), 1e-6, "it holds 8 weeks");
        assertEquals(0, plugin.barter.room("Roadside", "Salt"), 1e-6);
        assertEquals(0, plugin.barter.dev("Roadside", "Salt"), 1e-6, "and the price where it was");
        plugin.barter.move("Roadside", "Salt", 0.5 * Barter.size("Roadside", "Salt"));
        assertEquals(0.5, plugin.barter.dev("Roadside", "Salt"), 1e-6, "then it floods");
    }

    @Test
    void theMarketCapIsTheTripsLength() {
        plugin.barter.move("Roadside", "Salt", plugin.barter.room("Roadside", "Salt") * Barter.size("Roadside", "Salt"));   // stocked up
        double[] st = plugin.barter.store.markets.get("Roadside").get("Salt");
        st[1] -= 3;   // three weeks on
        assertEquals(5, plugin.barter.stock("Roadside", "Salt"), 1e-6, "used a week a week");
        assertEquals(3 * Barter.EAT, plugin.barter.room("Roadside", "Salt"), 1e-6, "a merchant three weeks later sells the three weeks' need");
        Travel.season = 3;
        assertEquals(21 * Barter.EAT, plugin.barter.room("Roadside", "Salt"), 1e-6, "in autumn they top it up for the winter");
        st[1] -= 40;
        assertEquals(0, plugin.barter.stock("Roadside", "Salt"), 1e-9, "used up");
        assertEquals(Barter.size("Roadside", "Salt") / Barter.people("Roadside"), Barter.size("Westtown", "Salt") / Barter.people("Westtown"), 1e-9, "every town by its people");
    }

    @Test
    void aFloodIsEatenBeforeTheStock() {
        plugin.barter.move("Roadside", "Salt", (plugin.barter.room("Roadside", "Salt") + 0.8) * Barter.size("Roadside", "Salt"));
        double[] st = plugin.barter.store.markets.get("Roadside").get("Salt");
        st[1] -= 0.8 / Barter.EAT / 2;
        assertEquals(0.4, plugin.barter.dev("Roadside", "Salt"), 1e-6, "half the flood eaten");
        assertEquals(8, plugin.barter.stock("Roadside", "Salt"), 1e-9, "the stock kept while they eat the flood");
        st[1] -= 0.8 / Barter.EAT / 2 + 1;
        assertEquals(0, plugin.barter.dev("Roadside", "Salt"), 1e-9);
        assertEquals(7, plugin.barter.stock("Roadside", "Salt"), 1e-6, "then a week a week");
        plugin.barter.move("Roadside", "Salt", -0.6 * Barter.size("Roadside", "Salt"));
        assertEquals(-0.6, plugin.barter.dev("Roadside", "Salt"), 1e-6, "bought from them: drained");
        assertEquals(1, Barter.daysBack(0.3));
        assertEquals(0.0, Barter.devIn(0.8, 1), 1e-9, "a week later: eaten");
    }
}
