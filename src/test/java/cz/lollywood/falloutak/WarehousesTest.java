package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Marek 12-14, 37th: *"Warehouse - yes. It can also be a middle point for restock you caravans and work as local shop selling your goods
 * (+50 Economy bonus). Also, you can buy the land from local authorities, if they are able to have actual laws working."*; 36th: *"make
 * caravan from that place"*.
 */
class WarehousesTest extends MockGame {

    Population pop;

    @BeforeEach
    void setUp() throws Exception {
        Arena.use = world;
        Travel.use(WorldMapTest.fixture());
        Travel.map.kinds.clear();   // a quiet land
        Travel.weather = "clear";
        Travel.weatherSet = true;
        Travel.season = 3;
        Caravans.routes.clear(); Caravans.trips.clear(); Caravans.deals.clear(); Caravans.file = null; Warehouses.list.clear();
        plugin.barter.store.markets.clear();
        pop = plugin.roster.pop;
        pop.people.clear();
        pop.groups.clear();
        Population.Group g = new Population.Group();
        g.name = "Traders";
        pop.groups.add(g);
        for (int k = 1; k <= 4; k++) {
            Population.Person p = new Population.Person();
            p.name = "Trader" + k; p.group = "Traders"; p.activity = "Idling"; p.hp = 30; p.hpMax = 30;
            pop.people.add(p);
        }
        Character sb = Character.sample("Traders");
        sb.name = "Traders";
        sb.unspentSkillPoints = 0;
        sb.points[Rules.skillIndex("Economy")] += 100;
        plugin.store.saveNpc("Traders", sb);
    }

    @AfterEach
    void clean() {
        Arena.use = null; Travel.map = null; Travel.file = null; Travel.weatherSet = false;
        Caravans.routes.clear(); Caravans.trips.clear(); Caravans.deals.clear(); Warehouses.list.clear();
    }

    static Caravans.Deal leader() { Caravans.Deal d = new Caravans.Deal(); d.economy = 100; return d; }

    @Test
    void rentedOnTheLeadersDealOrTheLandBoughtWhereALawHolds() {
        assertTrue(Warehouses.rent("Roadside").startsWith("! the leader of Roadside rents only"), "no deal: no rent");
        Caravans.deals.put("Roadside", leader());
        assertTrue(Warehouses.rent("Roadside").startsWith("A warehouse at Roadside"));
        Warehouses.Warehouse w = Warehouses.at("Roadside");
        assertTrue(Warehouses.buy("Roadside", x -> true).startsWith("! no power's law holds"), "no power's post near: only the leader's word");
        Travel.map.bases.add(new WorldMap.Src("patrol:count", "patrol", "count", "patrol", 13, 21, 8, 0, 8, 10, false, false));
        assertEquals("count", Warehouses.lawAt("Roadside"));
        assertTrue(Warehouses.buy("Roadside", x -> false).startsWith("! the land costs"));
        int[] paid = new int[1];
        assertTrue(Warehouses.buy("Roadside", x -> { paid[0] = x; return true; }).contains("is yours"));
        assertEquals(Warehouses.LAND_WEEKS * Warehouses.RENT, paid[0]);
        assertTrue(w.owned);
    }

    @Test
    void theRentFromItsPurseAndShutWhenBehind() {
        Caravans.deals.put("Roadside", leader());
        Warehouses.rent("Roadside");
        Warehouses.Warehouse w = Warehouses.at("Roadside");
        w.purse = 2 * Warehouses.RENT;
        w.paidTo -= 3;   // three weeks due
        Warehouses.tick(plugin, 1);
        assertEquals(0, w.purse, "two weeks paid from its purse");
        assertFalse(w.shut, "one week behind");
        w.paidTo -= 3;
        assertTrue(Warehouses.tick(plugin, 1).get(0).contains("shut your warehouse"), Warehouses.BEHIND + " weeks behind: shut");
        assertTrue(w.shut);
        w.purse = 10 * Warehouses.RENT;
        Warehouses.tick(plugin, 1);
        assertFalse(w.shut, "paid: open again");
    }

    @Test
    void routesStoreAndTakeThereAndRestockCleanFood() {
        Caravans.deals.put("Roadside", leader());
        Warehouses.rent("Roadside");
        Warehouses.Warehouse w = Warehouses.at("Roadside");
        w.purse = 1000;
        w.goods.put("Food|3|1", 100);
        w.goods.put("Metal|1|1", 30);
        int[] f = CaravansTest.tr("Food");
        plugin.base.addUnits("Wood", 1, 1, 20);
        Caravans.create(plugin, "Depot", "Traders", List.of("Roadside", "Deep Wood"), 2, 2, 1);
        Caravans.Route r = Caravans.route("Depot");
        r.purse = 5000;
        assertTrue(Caravans.order(r, "Roadside", "Wood", 1, 1, "store", 20, 1).contains("store 20"));
        assertTrue(Caravans.order(r, "Roadside", "Metal", 1, 1, "take", 10, 1).contains("take 10"));
        assertTrue(Caravans.order(r, "Deep Wood", "Metal", 1, 1, "take", 10, 1).startsWith("! you have no warehouse at Deep Wood"));
        Caravans.advance(plugin, 1, new Random(1));
        Caravans.Trip t = Caravans.tripOf(r);
        assertEquals(20, t.cargo.get("Wood|1|1"), "what it stores is loaded at the base");
        for (int h = 0; h < 2000 && t.leg < 1 && Caravans.tripOf(r) != null; h++) Caravans.advance(plugin, 1, new Random(1));
        assertEquals(20, w.goods.get("Wood|1|1"), "stored");
        assertEquals(10, t.cargo.get("Metal|1|1"), "taken");
        assertEquals(20, w.goods.get("Metal|1|1"));
        assertTrue(t.cargo.getOrDefault("Food|3|1", 0) > 0 && w.goods.get("Food|3|1") < 100, "37th: clean food taken for the road to its next stop");
        assertTrue(t.log.stream().anyMatch(x -> x.contains("clean food for the road")), t.log.toString());
    }

    @Test
    void aRouteSetsOutFromItsWarehouseAndComesBackToIt() {
        Caravans.deals.put("Roadside", leader());
        Warehouses.rent("Roadside");
        Warehouses.Warehouse w = Warehouses.at("Roadside");
        w.goods.put("Metal|1|1", 40);
        Caravans.create(plugin, "From the depot", "Traders", List.of("Deep Wood"), 2, 0, 1);
        Caravans.Route r = Caravans.route("From the depot");
        r.from = "Roadside";
        r.purse = 5000;
        assertEquals("Roadside", Caravans.base(r).name());
        Caravans.order(r, "Deep Wood", "Metal", 1, 1, true, 15, 99999);   // never sold at that price: it comes back
        Caravans.advance(plugin, 1, new Random(1));
        Caravans.Trip t = Caravans.tripOf(r);
        assertEquals(15, t.cargo.get("Metal|1|1"), "loaded from its warehouse, not the base");
        assertEquals(25, w.goods.get("Metal|1|1"));
        assertEquals("Roadside", t.path.get(t.path.size() - 1), "and back to it");
        for (int h = 0; h < 3000 && Caravans.tripOf(r) != null; h++) Caravans.advance(plugin, 1, new Random(1));
        assertEquals(40, w.goods.get("Metal|1|1"), "what was left came back into the warehouse");
    }

    @Test
    void itsShopSellsYourGoodsWithTheCustomersStartingIt() {
        Caravans.deals.put("Roadside", leader());
        Warehouses.rent("Roadside");
        Warehouses.Warehouse w = Warehouses.at("Roadside");
        w.owned = true;
        w.goods.put("Metal|1|1", 500);
        w.purse = Warehouses.KEEPER_DAY;
        w.shop = true;
        double before = Caravans.exact(plugin.barter, "Roadside", "Metal", 1, 1, false, Talks.TRADERS, 0, Caravans.economyAt("Roadside"), -Talks.INITIATOR);
        double shop = Caravans.exact(plugin.barter, "Roadside", "Metal", 1, 1, false, Talks.TRADERS, 0, Caravans.economyAt("Roadside"), Talks.INITIATOR);
        assertTrue(shop > before, "+50: the customers start it");
        Warehouses.tick(plugin, 24);
        int sold = 500 - w.goods.getOrDefault("Metal|1|1", 0);
        assertTrue(sold > 0 && sold * 10 <= Caravans.STALL_DAY * Barter.size("Roadside", "Metal") + 10, "at most a tenth of the town's market a day: " + sold);
        assertTrue(w.purse > 0 && w.takings == w.purse, "the takings into its purse, the keeper paid: " + w.purse);
        w.purse = 0;
        Warehouses.tick(plugin, 24);
        assertFalse(w.shop, "no money for the keeper: shut");
    }
}
