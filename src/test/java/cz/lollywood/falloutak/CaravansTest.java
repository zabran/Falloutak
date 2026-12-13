package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 113, the trade routes (Marek 12-13, 27th: logistics, the agreement, the profit at the time of arrival, the measure, timing and
 * rate; 28th: *"since the caravan passes through other places, it can sell and buy at more than one place"*, without vehicles first, the
 * ambush settled from the guards' strength).
 */
class CaravansTest extends MockGame {

    Population pop;

    @BeforeEach
    void setUp() throws Exception {
        Arena.use = world;
        Travel.use(WorldMapTest.fixture());
        Travel.weather = "clear";
        Travel.weatherSet = true;
        Caravans.routes.clear(); Caravans.trips.clear(); Caravans.file = null;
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
    void noCaravans() {
        Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.weatherSet = false; Travel.safe.clear();
        Caravans.routes.clear(); Caravans.trips.clear(); Caravans.file = null;
    }

    static int[] tr(String type) {
        Production.Named best = null;
        for (Production.Named n : Production.TYPES.get(type).items) if (best == null || n.tier < best.tier || n.tier == best.tier && n.rarity < best.rarity) best = n;
        return new int[]{best.tier, best.rarity};
    }

    @Test
    void aCaravanSellsWhereItIsDearAndBuysWhatIsCheap() {
        Travel.map.kinds.clear();   // a quiet land
        int[] f = tr("Food"), w = tr("Wood");
        plugin.base.addUnits("Food", f[0], f[1], 20);
        int food0 = plugin.base.count("Food", f[0], f[1]), wood0 = plugin.base.count("Wood", w[0], w[1]);
        String r = Caravans.create(plugin, "The salt road", "Traders", List.of("Roadside"), 3, 0, 1);
        assertTrue(r.startsWith("The route The salt road: Westtown - Roadside - home"), r);
        Caravans.Route rt = Caravans.route("The salt road");
        rt.purse = 500;
        assertTrue(Caravans.order(rt, "Roadside", "Food", f[0], f[1], true, 10, 1).startsWith("Order: sell 10"));
        assertTrue(Caravans.order(rt, "Roadside", "Wood", w[0], w[1], false, 5, 1000).startsWith("Order: buy 5"));
        assertTrue(Caravans.order(rt, "Deep Wood", "Wood", 1, 1, false, 5, 10).startsWith("!"), "not on the route");
        List<String> out = Caravans.advance(plugin, 1, new Random(1));
        assertTrue(out.get(0).startsWith("The salt road sets out for Roadside"), out.toString());
        assertEquals(food0 - 10, plugin.base.count("Food", f[0], f[1]), "the goods to sell taken from the store");
        assertEquals("caravan", pop.person("Trader1").activity);
        out = Caravans.advance(plugin, 48, new Random(1));
        assertTrue(out.stream().anyMatch(x -> x.startsWith("The salt road is home: ")), out.toString());
        assertTrue(Caravans.trips.isEmpty());
        assertEquals("Idling", pop.person("Trader1").activity, "idle again");
        assertEquals(wood0 + 5, plugin.base.count("Wood", w[0], w[1]), "the wood bought, into the store");
        assertEquals(food0 - 10, plugin.base.count("Food", f[0], f[1]), "all ten sold");
        assertTrue(plugin.barter.dev("Roadside", "Food") > 0 && plugin.barter.dev("Roadside", "Wood") < 0, "the town's market moved");
        String led = rt.ledger.get(0);
        assertTrue(led.contains("sold 10 x") && led.contains("bought 5 x"), led);
        assertNotEquals(500, rt.purse, "the purse changed by the trade");
    }

    @Test
    void theyCarryWhatTheyCanAndKeepToYourPrices() {
        Travel.map.kinds.clear();
        int[] f = tr("Food");
        plugin.base.addUnits("Food", f[0], f[1], 200);
        Caravans.create(plugin, "Short", "Traders", List.of("Roadside"), 1, 0, 1);
        Caravans.Route rt = Caravans.route("Short");
        double each = Items.unitKg("Food", f[0]);
        Caravans.order(rt, "Roadside", "Food", f[0], f[1], true, 200, 100000);   // a price nobody pays
        Caravans.advance(plugin, 1, new Random(1));
        Caravans.Trip t = Caravans.tripOf(rt);
        assertEquals((int) Math.floor(Caravans.PERSON_KG / each), t.cargo.get("Food|" + f[0] + "|" + f[1]), "one person carries 25 kg");
        int before = plugin.base.count("Food", f[0], f[1]);
        Caravans.advance(plugin, 48, new Random(1));
        assertTrue(rt.ledger.get(0).contains("nothing at its prices"), rt.ledger.get(0));
        assertEquals(before + (int) Math.floor(Caravans.PERSON_KG / each), plugin.base.count("Food", f[0], f[1]), "unsold, back into the store");
    }

    @Test
    void aWeakCaravanIsOverrunAndTurnsHome() {
        Caravans.create(plugin, "Risky", "Traders", List.of("Deep Wood"), 4, 0, 1);
        Caravans.Route rt = Caravans.route("Risky");
        rt.purse = 400;
        Travel.map.kinds.clear();
        Caravans.advance(plugin, 1, new Random(1));
        Caravans.Trip t = Caravans.tripOf(rt);
        t.cargo.put("Food|1|1", 10);
        WorldMap.Kind dogs = WorldMapTest.fixture().kinds.get("creature:dogs");
        double mine = 0;
        for (String n : t.members) mine += Crews.harm(plugin.roster.statblock("Traders"), pop.person(n));
        int many = (int) Math.ceil(3 * mine / Crews.harm(new WorldMap.Encounter(dogs, "fight", 1), new Random(1)));
        Caravans.fallenOn(plugin, t, new WorldMap.Encounter(dogs, "fight", many), WorldMapTest.fixed(0.99));
        assertTrue(t.log.get(t.log.size() - 1).contains("overrun"), t.log.toString());
        assertEquals(5, t.cargo.get("Food|1|1"), "half the goods lost");
        assertEquals(200, t.purse, "half the purse");
        assertEquals(List.of(Crews.home().name()), t.path.subList(t.leg, t.path.size()), "it turns home");
    }
}
