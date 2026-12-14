package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Marek 12-14, 35th: *"market cap == trip length. If it does not, it is a bug."*; *"if every town has about the same market size and
 * they only pay for sales, they should make about same profit in every town"*. A kind the land lacks is wanted as the people use it:
 * a caravan every T weeks sells the T weeks' need at the land's price before the price moves; a flood is eaten at a week's volume a week.
 */
class MarketWantTest extends MockGame {

    @BeforeEach
    void map() { Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); plugin.barter.store.markets.clear(); }

    @AfterEach
    void noMap() { Travel.map = null; Travel.file = null; Travel.season = 3; plugin.barter.store.markets.clear(); }

    static double weekOfNeed(String town, String kind) { return Barter.size(town, kind) * Barter.EAT; }

    @Test
    void aTownNobodySuppliedWantsASeasonOfWhatItsLandLacks() {
        assertEquals(1, Barter.lack("Roadside", "Salt"), 1e-9, "no salt-works on the map: it lacks salt wholly");
        assertEquals(Barter.WANT_WEEKS * Barter.EAT, plugin.barter.want("Roadside", "Salt"), 1e-9, "a season's need");
        String plain = Barter.KINDS.stream().filter(k -> Barter.lack("Roadside", k) == 0).findFirst().orElseThrow();
        assertEquals(0, plugin.barter.want("Roadside", plain), 1e-9, plain + ": the land makes enough, no want");
        assertEquals(0, plugin.barter.dev("Roadside", "Salt"), 1e-9, "the want is not a price: a lacking land's price is its plenty term's");
    }

    @Test
    void aSaleFillsTheWantAtTheLandsPriceBeforeThePriceMoves() {
        double want = plugin.barter.want("Roadside", "Salt");
        int first = Caravans.unit(plugin.barter, "Roadside", "Chemicals", 1, 2, false, 100, 0);
        assertEquals(first, Caravans.unit(plugin.barter, "Roadside", "Chemicals", 1, 2, false, 100, want - 0.01), "within the want: the same price");
        assertTrue(Caravans.unit(plugin.barter, "Roadside", "Chemicals", 1, 2, false, 100, want + 0.5) < first, "past it: cheaper");
        plugin.barter.move("Roadside", "Salt", want * Barter.size("Roadside", "Salt"));
        assertEquals(0, plugin.barter.want("Roadside", "Salt"), 1e-6, "filled");
        assertEquals(0, plugin.barter.dev("Roadside", "Salt"), 1e-6, "and the price where it was");
        plugin.barter.move("Roadside", "Salt", 0.5 * Barter.size("Roadside", "Salt"));
        assertEquals(0.5, plugin.barter.dev("Roadside", "Salt"), 1e-6, "then it floods");
    }

    @Test
    void theMarketCapIsTheTripsLength() {
        plugin.barter.move("Roadside", "Salt", plugin.barter.want("Roadside", "Salt") * Barter.size("Roadside", "Salt"));   // a caravan filled it
        double[] st = plugin.barter.store.markets.get("Roadside").get("Salt");
        st[1] -= 4;   // four weeks without
        assertEquals(4 * Barter.EAT, plugin.barter.want("Roadside", "Salt"), 1e-6, "a trip of four weeks finds four weeks' need");
        assertEquals(4 * Barter.size("Roadside", "Salt") / Barter.MARKET_WEEKS, plugin.barter.want("Roadside", "Salt") * Barter.size("Roadside", "Salt"), 1e-6,
                "in worth: four weeks of what its people buy");
        st[1] -= 40;
        assertEquals(Barter.WANT_WEEKS * Barter.EAT, plugin.barter.want("Roadside", "Salt"), 1e-6, "past a season they make do");
        double a = weekOfNeed("Roadside", "Salt") / Barter.people("Roadside"), b = weekOfNeed("Westtown", "Salt") / Barter.people("Westtown");
        assertEquals(a, b, 1e-9, "every town by its people");
    }

    @Test
    void aFloodIsEatenAndTheWantWaitsForIt() {
        plugin.barter.move("Roadside", "Salt", (plugin.barter.want("Roadside", "Salt") + 0.8) * Barter.size("Roadside", "Salt"));
        double[] st = plugin.barter.store.markets.get("Roadside").get("Salt");
        st[1] -= 0.8 / Barter.EAT / 2;
        assertEquals(0.4, plugin.barter.dev("Roadside", "Salt"), 1e-6, "half the flood eaten");
        assertEquals(0, plugin.barter.want("Roadside", "Salt"), 1e-9, "no want while they eat the flood");
        st[1] -= 0.8 / Barter.EAT / 2 + 1;
        assertEquals(0, plugin.barter.dev("Roadside", "Salt"), 1e-9);
        assertEquals(Barter.EAT, plugin.barter.want("Roadside", "Salt"), 1e-6, "then a week's want a week");
        plugin.barter.move("Roadside", "Salt", -0.6 * Barter.size("Roadside", "Salt"));
        assertEquals(-0.6, plugin.barter.dev("Roadside", "Salt"), 1e-6, "bought from them: drained");
        assertEquals(Barter.EAT, plugin.barter.want("Roadside", "Salt"), 1e-6, "the want unchanged");
        assertEquals(1, Barter.daysBack(0.3));
        assertEquals(0.0, Barter.devIn(0.8, 1), 1e-9, "a week later: eaten");
    }
}
