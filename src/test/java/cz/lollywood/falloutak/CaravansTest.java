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
        Travel.map.coarse.keySet().removeIf(Tolls::union);   // nobody's law anywhere, and nobody knows it: the flat outsider's tax (its place: TollsTest)
        Tolls.forget();
        Travel.weather = "clear";
        Travel.weatherSet = true;
        Caravans.routes.clear(); Caravans.trips.clear(); Caravans.deals.clear(); Caravans.file = null;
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
        Caravans.routes.clear(); Caravans.trips.clear(); Caravans.deals.clear(); Caravans.file = null;
    }

    @Test
    void theTownsTaxAndTheLeadersDeal() {
        assertEquals(0, Caravans.tax("Westtown"), 1e-9, "the base's own town");
        assertEquals(Caravans.OUTSIDER_TAX, Caravans.tax("Roadside"), 1e-9, "an outsider");
        Character c = Character.sample("Speaker");
        assertTrue(Caravans.deal(plugin, c, "Roadside").startsWith("! the leader of Roadside will not bind himself"), "Rhetorics and Economy 75");
        c.points[Rules.skillIndex("Rhetorics")] += 100;
        assertTrue(Caravans.deal(plugin, c, "Roadside").startsWith("! the leader of Roadside will not bind himself"), "29th: it needs both");
        Character r = Character.sample("Reckoner");
        r.points[Rules.skillIndex("Economy")] += 100;
        assertTrue(Caravans.deal(plugin, List.of(c, r), "Roadside").startsWith("The leader of Roadside agrees"), "29th: each can be with a different person");
        assertEquals(Caravans.AGREED_TAX, Caravans.tax("Roadside"), 1e-9);
        assertTrue(Caravans.deal(plugin, c, null).startsWith("! no town"), "in person");
    }

    @Test
    void aPatrolTakesTheRoadsTollFromThePurseElseInGoods() {
        Caravans.Trip t = new Caravans.Trip();
        t.members.addAll(List.of("a", "b", "c"));
        t.animals = 2;
        int toll = Tolls.flat(3, 2), food = Talks.value("Food", 1, 1);
        assertEquals(Math.ceil(11 * Talks.keepDay() / 50.0), toll, "the book's: a fiftieth of a day's keep a person, an animal as four");
        t.purse = toll + 10;
        assertTrue(Caravans.toll(t, "The Union's patrol", toll, "").contains(String.valueOf(toll)));
        assertEquals(10, t.purse);
        int taken = (int) Math.ceil((toll - 10) / (double) food);
        t.cargo.put("Food|1|1", taken + 20);   // enough goods for the rest, whatever a portion is worth
        Caravans.toll(t, "The Union's patrol", toll, "");
        assertEquals(0, t.purse);
        assertEquals(20, t.cargo.get("Food|1|1"), "the rest in goods at their worth");
        assertEquals(toll + 10 + taken * food, t.tolls);
    }

    static WorldMap.Kind kind(String key, String name) { return new WorldMap.Kind(key, name, 1, 1, 0, new double[]{1, 1, 1, 1}, "talk", 5, 1, 10, 0); }

    @Test
    void customsTakeAShareAndRaidersAFlatTollFromFriends() {
        Travel.today = 3;
        Caravans.Trip t = new Caravans.Trip();
        t.members.addAll(List.of("a", "b"));
        t.cargo.put("Food|1|1", 100);
        int flat = Tolls.flat(2, 0), customs = (int) Math.ceil(100 * Talks.value("Food", 1, 1) * 0.02 - 1e-9);
        t.purse = 100 * flat;
        assertEquals(customs, Caravans.customs(t.cargo), "2 % of the goods' worth");
        String s = Caravans.peaceful(t, new WorldMap.Encounter(kind("army:union-base", "The Union's army"), "talk", 5));
        int purse = 100 * flat - customs;
        assertTrue(s.contains("customs") && t.purse == purse, s);
        s = Caravans.peaceful(t, new WorldMap.Encounter(kind("army:union-front", "The Union's front"), "talk", 5));
        assertEquals(purse -= flat, t.purse, "a front's army charges the carriers by the book: " + s);
        s = Caravans.peaceful(t, new WorldMap.Encounter(kind("army:union-front", "The Union's front"), "talk", 5));
        assertTrue(s.contains("today's stamp") && t.purse == purse, s);
        Travel.today = 4;
        Caravans.peaceful(t, new WorldMap.Encounter(kind("patrol:union", "The Union's patrol"), "talk", 5));
        assertEquals(purse -= flat, t.purse, "a new day, a new stamp");
        WorldMap.Kind pond = kind("raiders:pond", "Pond raiders");
        s = Caravans.raiders(t, pond, 9, 1);
        assertEquals(75, t.cargo.get("Food|1|1"), "strangers more than twice as strong: anything up to half, here the middle: " + s);
        s = Caravans.raiders(t, pond, 1.5, 1);
        int whim = (int) Math.ceil(Tolls.whim(Tolls.WILD, WorldMapTest.fixed(0.5)) * (75 * Talks.value("Food", 1, 1) + purse) - 1e-9);
        purse -= whim;
        assertTrue(s.contains(Tolls.why(WorldMapTest.fixed(0.5))) && t.purse == purse && t.cargo.get("Food|1|1") == 75, "31st, 242nd: up to twice as strong, a toll by whim: " + s);
        s = Caravans.raiders(t, pond, 1, 2);
        assertTrue(s.contains("let it pass") && t.purse == purse, "31st: a caravan stronger than they are passes: " + s);
        Reputation.values.put("raiders:pond", Reputation.FRIENDLY);
        try {
            s = Caravans.raiders(t, pond, 9, 1);
            assertTrue(s.contains("(friends)") && t.purse == purse - flat && t.cargo.get("Food|1|1") == 75, "29th: friends never more than a flat toll: " + s);
        } finally { Reputation.values.remove("raiders:pond"); }
        assertNull(Caravans.peaceful(t, new WorldMap.Encounter(kind("traders", "Traders"), "trade", 3)));
    }

    @Test
    void hiredHandsAndAPowersEscortArePaidFromThePurse() {
        Travel.map.kinds.keySet().removeIf(k -> !k.startsWith("patrol:"));   // a quiet land, its patrols kept for the escort
        Caravans.create(plugin, "Guarded", "Traders", List.of("Roadside"), 2, 0, 1);
        Caravans.Route rt = Caravans.route("Guarded");
        rt.hands = 2;
        assertTrue(Caravans.escort(rt, Travel.map.kinds.get("patrol:union").name(), 3).startsWith("3 of "));
        int days = Caravans.days(rt), due = Caravans.wages(rt, 2, 3, days);   // 50th: at the wage where it sets out; 121 (b): the escort's by the soldier, the season and the haggle
        assertEquals(days * (2 * Caravans.handDay(rt.from) + 3 * Caravans.escortDay(rt)), due);
        rt.purse = due + 7;
        assertTrue(Caravans.who(rt).contains("2 hired hands") && Caravans.who(rt).contains("as escort"), Caravans.who(rt));
        Caravans.advance(plugin, 1, new Random(1));
        Caravans.Trip t = Caravans.tripOf(rt);
        assertEquals(2, t.hired);
        assertEquals(3, t.soldiers);
        assertEquals(7, t.purse, "the wages paid when it sets out");
        assertEquals(4, Caravans.carriers(t), "two of the group and two hired carry");
        assertTrue(Caravans.escortHarm(t, new Random(1)) > 0, "the escort fights");
        t.purse = 10_000;
        assertTrue(Caravans.peaceful(t, new WorldMap.Encounter(kind("army:union-base", "The Union's army"), "talk", 5)).contains("own power's escort"));
        assertEquals(10_000, t.purse, "its own power's customs let it pass");
        Caravans.peaceful(t, new WorldMap.Encounter(kind("patrol:count", "The count's men"), "talk", 5));
        assertEquals(10_000 - Math.ceil(Tolls.whim(Tolls.WILD, WorldMapTest.fixed(0.5)) * (10_000 + Caravans.worth(t.cargo)) - 1e-9), t.purse, 1e-9, "another's patrol takes what it likes");
        Caravans.trips.clear();
        rt.purse = Caravans.wages(rt, 1, 0, days);
        assertTrue(Caravans.setOut(plugin, rt).contains("the purse paid no more"));
        Caravans.Trip lean = Caravans.tripOf(rt);
        assertEquals(1, lean.hired);
        assertEquals(0, lean.soldiers, "a thin purse: one hand, no escort");
        assertTrue(Caravans.escort(rt, "none", 0).startsWith("No escort"));
    }

    /** 121 (b), the 32nd: *"every escort may ask different wage based on his skills, equipment, how the mercenery market is saturated, how well the trder negotiates"*. */
    @Test
    void anEscortAsksByItsSoldiersTheSeasonTheCrowdAndTheHaggle() {
        Caravans.create(plugin, "Guarded", "Traders", List.of("Roadside"), 2, 0, 1);
        Caravans.Route rt = Caravans.route("Guarded");
        String power = Travel.map.kinds.get("patrol:union").name();
        int season = Travel.season;
        try {
            Travel.season = 1;
            Caravans.escort(rt, power, 3, Talks.TRADERS);
            double keep = Caravans.escortDay(rt.from), s = Caravans.soldier(rt.escort);
            assertEquals(1, Caravans.haggle(rt), 1e-9, "a trader's Economy: his price");
            assertEquals(Math.round(keep * Caravans.kept(s) * Caravans.demand(rt)), Caravans.escortDay(rt));
            assertEquals(1, Caravans.soldier("raider"), 0.3, "a common raider is the measure");
            assertEquals(1, Caravans.kept(1), 1e-9);
            assertTrue(Caravans.kept(12) > 3 && Caravans.kept(12) < 4, "a machine twelve times as strong: three or four keeps");
            int spring = Caravans.escortDay(rt);
            Travel.season = 3;
            assertTrue(Caravans.escortDay(rt) > spring, "autumn: everybody wants guards");
            Travel.season = 1;
            Caravans.escort(rt, power, 20, Talks.TRADERS);
            assertTrue(Caravans.escortDay(rt) > spring, "twenty of them: they run short");
            Caravans.escort(rt, power, 3, 200);
            assertEquals(0.5, Caravans.haggle(rt), 1e-9, "at most half off");
            Caravans.escort(rt, power, 3, 10);
            assertTrue(Caravans.haggle(rt) > 1 && Caravans.haggle(rt) <= 2);
            Travel.season = 0;
            Caravans.escort(rt, power, 1, 300);
            assertTrue(Caravans.escortDay(rt) >= Math.round(Caravans.WEAR * keep), "never for less than what he uses up");
        } finally { Travel.season = season; }
    }

    @Test
    void theyBuyTheirKeepOnTheWay() {   // 35th: "The minimum keep is not charged yet - charge it."
        Travel.map.kinds.clear();   // a quiet land
        Travel.season = 3;
        Caravans.create(plugin, "Fed", "Traders", List.of("Roadside"), 2, 3, 1);
        Caravans.Route rt = Caravans.route("Fed");
        rt.purse = 50 * Talks.keepDay();
        assertTrue(Caravans.who(rt).contains("their keep ~"), Caravans.who(rt));
        assertEquals(Caravans.days(rt) * 2 * 4 * Talks.value("Food", 3, 1), Caravans.keepOf(2, 3, Caravans.days(rt)), "37th: 4 portions of clean Food III a head a day; the animals graze in autumn");
        Travel.season = 0;
        assertEquals(Caravans.days(rt) * (2 * 4 * Talks.value("Food", 3, 1) + 3 * Caravans.FODDER), Caravans.keepOf(2, 3, Caravans.days(rt)), "hay in winter");
        Travel.season = 3;
        Caravans.advance(plugin, 1, new Random(1));
        Caravans.Trip t = Caravans.tripOf(rt);
        t.legHours = 1000;   // the test map is small: a long road
        int purse = t.purse;
        Caravans.advance(plugin, 24, new Random(1));
        assertEquals(1, t.fed, "a day on the road, a day's keep");
        assertTrue(t.keep >= 2 * 4 * 20 && t.purse == purse - t.keep, "8 clean portions bought where they are: " + t.keep);
        assertTrue(plugin.barter.dev(Caravans.nearestTown(Caravans.at(t)[0] + 0.5, Caravans.at(t)[1] + 0.5).name(), "Food") < 0, "their buying drains that market");
        t.cargo.put("Food|1|1", 5);
        t.cargo.put("Food|3|1", 5);
        int kept = t.keep;
        Caravans.advance(plugin, 24, new Random(1));
        assertEquals(0, t.cargo.get("Food|3|1"), "the clean food they carry first");
        assertEquals(5, t.cargo.get("Food|1|1"), "37th: the hot food left, they will not eat it if they can help it");
        assertTrue(t.keep - kept < kept, "then only 3 portions bought: " + (t.keep - kept) + " vs a day of 8: " + kept);
        t.purse = 0;
        t.cargo.put("Food|2|1", 2);
        int day = (int) Math.ceil(Caravans.need(plugin, t)[0] - 1e-9);   // 8 portions, less by the group's Survival
        Caravans.advance(plugin, 24, new Random(1));
        assertEquals(Math.max(0, 7 - day), t.cargo.get("Food|1|1") + t.cargo.get("Food|2|1"), "no money: the hot food rather than starve");
        assertEquals(Math.min(7, day), t.hot);
        t.cargo.clear();
        Caravans.advance(plugin, 24, new Random(1));
        assertTrue(t.hungry >= day, "then hungry: " + t.hungry);
        double human = Caravans.need(plugin, t)[0];
        pop.person(t.members.get(0)).species = "Ghoul";
        assertTrue(Caravans.need(plugin, t)[1] > 0 && Caravans.need(plugin, t)[0] < human, "a ghoul eats the hot food");
        assertTrue(Caravans.ghoul(pop.person(t.members.get(0))));
        assertTrue(t.log.stream().anyMatch(x -> x.contains("go hungry")), t.log.toString());
        // TODO 241 (the 217th): hungry by the survival system's Food bar, one for them all
        assertTrue(t.owed > 0 && Caravans.foodShare(plugin, t) < 1 && Caravans.stage(plugin, t) == null, "a day without: no stage yet");
        double strong = Caravans.strength(plugin, t, new Random(1));
        double fed = t.owed;
        t.owed = 0;
        assertEquals(strong, Caravans.strength(plugin, t, new Random(1)), 1e-9);
        Character sb = plugin.roster.statblock(t.group);
        double all = t.members.size() * sb.max(Rules.Stat.FOOD) / (Meals.PORTION * (1 + sb.skill("Survival") / 100));
        t.owed = 0.7 * all;
        assertEquals(0.3, Caravans.foodShare(plugin, t), 1e-9);
        assertEquals("Critical Starvation", Caravans.stage(plugin, t));
        double full = sb.survival.getOrDefault(Rules.Stat.FOOD, sb.max(Rules.Stat.FOOD));
        assertTrue(Caravans.strength(plugin, t, new Random(1)) < strong, "Strength -3, Perception -1");
        assertEquals(full, sb.survival.getOrDefault(Rules.Stat.FOOD, sb.max(Rules.Stat.FOOD)), 1e-9, "the group's own sheet is not touched");
        t.owed = fed;
        t.cargo.put("Food|3|1", 500);
        Caravans.advance(plugin, 24, new Random(1));
        assertEquals(0, t.owed, 1e-9, "fed again, the lack made good with the day");
        t.cargo.clear();
        t.owed = all - 1;
        int people = pop.people.size(), of = t.members.size();
        Caravans.advance(plugin, 24, new Random(1));
        assertNull(Caravans.tripOf(rt), "Food 0: nobody comes back");
        assertEquals(people - of, pop.people.size());
        assertTrue(rt.ledger.get(0).contains("starved"));
    }

    @Test
    void partOfTheWayByRiver() {   // 35th: "You use river to travel part of the way in very cheap, simple (and also safe ...) way."
        Travel.map.places.add(new WorldMap.Place("Linz", 10, 5));
        Travel.map.places.add(new WorldMap.Place("Krems an der Donau", 10, 35));
        assertEquals("the Danube", Caravans.river("Linz", "Krems an der Donau"));
        assertNull(Caravans.river("Linz", "Roadside"), "not both on a river: the road");
        assertEquals(Caravans.DOWN_KM, Caravans.legKmDay("Linz", "Krems an der Donau"), 1e-9, "downstream");
        assertEquals(Caravans.UP_KM, Caravans.legKmDay("Krems an der Donau", "Linz"), 1e-9, "upstream, towed");
        assertEquals(Caravans.DAY_KM, Caravans.legKmDay("Linz", "Roadside"), 1e-9);
        Caravans.create(plugin, "Down", "Traders", List.of("Linz", "Krems an der Donau"), 2, 2, 1);
        Caravans.Route rt = Caravans.route("Down");
        rt.purse = 2 * Caravans.BARGE_DAY;   // two barge-days: the leg is under one (12-16: by the keep, no fixed sum)
        Caravans.advance(plugin, 1, new Random(1));
        Caravans.Trip t = Caravans.tripOf(rt);
        for (int h = 0; h < 2000 && t.leg < 1 && Caravans.tripOf(rt) != null; h++) Caravans.advance(plugin, 1, new Random(1));
        assertEquals(1, t.leg, "past Linz");
        assertTrue(t.boat && t.log.stream().anyMatch(x -> x.startsWith("by water down the Danube from Linz to Krems an der Donau: 1 barge")), t.log.toString());
        double km = Travel.map.km(t.fi, t.fj, t.ti, t.tj);
        assertEquals(24 * km / Caravans.DOWN_KM, t.legHours, 1e-6, "40 km a day");
        assertEquals((int) Math.ceil(Caravans.BARGE_DAY * km / Caravans.DOWN_KM - 1e-9), t.fares, "a barge a day");
        t.hazard = 0; t.window = 0;
        Caravans.danger(plugin, t, 8, new Random(1));
        assertEquals(0, t.window, 1e-9, "nobody met on the water");
        Caravans.trips.clear();
        rt.purse = 0;
        Caravans.setOut(plugin, rt);
        Caravans.Trip poor = Caravans.tripOf(rt);
        for (int h = 0; h < 2000 && poor.leg < 1 && Caravans.tripOf(rt) != null; h++) Caravans.advance(plugin, 1, new Random(1));
        assertFalse(poor.boat, "no money for the barges: they walk");
        assertTrue(poor.log.stream().anyMatch(x -> x.contains("they walk along the Danube")), poor.log.toString());
    }

    @Test
    void theLeadersPeopleGoButTheGainIsHis() {
        Travel.map.kinds.clear();
        Caravans.create(plugin, "His", "Traders", List.of("Roadside"), 3, 0, 1);
        Caravans.Route rt = Caravans.route("His");
        rt.leader = "Roadside";
        assertTrue(Caravans.setOut(plugin, rt).contains("no deal with the leader of Roadside"), "his deal first");
        assertFalse(rt.active);
        Caravans.deals.put("Roadside", new Caravans.Deal());
        rt.active = true;
        rt.purse = 100;
        assertTrue(Caravans.setOut(plugin, rt).contains("the leader of Roadside's 3 people"));
        Caravans.Trip t = Caravans.tripOf(rt);
        assertTrue(t.members.isEmpty() && t.hired == 3, "none of yours goes");
        assertEquals("Idling", pop.person("Trader1").activity);
        t.purse = 160;   // sold well
        t.leg = t.path.size() - 1;
        String home = Caravans.home(plugin, t);
        assertTrue(home.contains("the leader of Roadside kept the gain"), home);
        assertEquals(100, rt.purse, "what went out comes back, the gain is his");
    }

    @Test
    void tradingPastTheLeaderIsUntaxedUntilHeNotices() {
        Travel.map.kinds.clear();
        Caravans.create(plugin, "Past", "Traders", List.of("Roadside"), 3, 0, 1);
        Caravans.Route rt = Caravans.route("Past");
        WorldMap.Place q = Travel.map.place("Roadside");
        List<String> made = Barter.produced(Forage.grounds(Travel.map, q.i(), q.j()));
        org.junit.jupiter.api.Assumptions.assumeFalse(made.isEmpty(), "Roadside produces nothing in the fixture");
        String type = made.get(0);
        int[] tr = tr(type);
        Caravans.order(rt, "Roadside", type, tr[0], tr[1], false, 3, 1000);
        assertTrue(Caravans.direct("Roadside").startsWith("Your routes buy Roadside"));
        Caravans.Trip t = new Caravans.Trip();
        t.route = rt.id; t.group = "Traders"; t.members.addAll(List.of("Trader1", "Trader2", "Trader3")); t.purse = 1000;
        String r = Caravans.trade(plugin, t, "Roadside", WorldMapTest.fixed(0.99));
        assertTrue(r.contains("from the producer") && !r.contains("tax"), r);
        assertTrue(Caravans.deals.get("Roadside").evaded > 0, "the tax he missed is counted");
        int purse = t.purse;
        r = Caravans.trade(plugin, t, "Roadside", WorldMapTest.fixed(0.0));
        Caravans.Deal d = Caravans.deals.get("Roadside");
        assertEquals("cut", d.kind, r);
        assertTrue(r.contains("its leader noticed and took the"), r);
        assertFalse(d.closed, "paid what he wanted");
        assertEquals(Caravans.OUTSIDER_TAX, Caravans.tax("Roadside"), 1e-9, "his cut from now on");
        d.closed = true; d.demand = 5000;
        assertTrue(Caravans.trade(plugin, t, "Roadside", WorldMapTest.fixed(0.99)).contains("closed to the route, its leader wants"), "a thin purse: closed");
        d.closed = false; d.demand = 0;
        Character c = Character.sample("Speaker");
        c.points[Rules.skillIndex("Economy")] += 100;
        c.points[Rules.skillIndex("Rhetorics")] += 100;
        assertTrue(Caravans.deal(plugin, c, "Roadside").startsWith("The leader of Roadside agrees"));
        assertEquals(Caravans.OUTSIDER_TAX, Caravans.tax("Roadside"), 1e-9, "a deal after cheating him: no better than an outsider");
    }

    @Test
    void scoutingTheRoadBySurvivalAndEconomy() {
        Caravans.create(plugin, "Scouted", "Traders", List.of("Roadside"), 3, 1, 1);
        Caravans.Route rt = Caravans.route("Scouted");
        List<String> l = Caravans.scout(plugin, rt);
        assertTrue(l.stream().anyMatch(x -> x.startsWith("Westtown - Roadside (") && x.contains("patrols who take a toll (up to 50 %")), l.toString());
        assertTrue(l.stream().anyMatch(x -> x.startsWith("at Roadside: an outsider's tax, 10 % this week")), l.toString());
        assertEquals("quiet", Caravans.dangerWord(0.01));
        assertEquals("deadly", Caravans.dangerWord(1));
    }

    /** 92nd (Marek 12-17: *"Every caravan was from the beginning in T3 food"*): the food the caravans carry, Food III R1. */
    static final int[] CLEAN_FOOD = {3, 1};

    static int[] tr(String type) {
        Production.Named best = null;
        for (Production.Named n : Production.TYPES.get(type).items) if (best == null || n.tier < best.tier || n.tier == best.tier && n.rarity < best.rarity) best = n;
        return new int[]{best.tier, best.rarity};
    }

    @Test
    void aCaravanSellsWhereItIsDearAndBuysWhatIsCheap() {
        Travel.map.kinds.clear();   // a quiet land
        int[] f = CLEAN_FOOD, w = tr("Wood");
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

    /** One trip to Roadside selling 10 Food I at any price; returns what it got. */
    int sellTen(String name) {
        Travel.map.kinds.clear();
        int[] f = CLEAN_FOOD;
        plugin.base.addUnits("Food", f[0], f[1], 20);
        Caravans.create(plugin, name, "Traders", List.of("Roadside"), 2, 0, 1);
        Caravans.Route rt = Caravans.route(name);
        Caravans.order(rt, "Roadside", "Food", f[0], f[1], true, 10, 1);
        return rt == null ? 0 : run(rt);
    }

    int run(Caravans.Route rt) {
        plugin.barter.store.markets.clear();
        Caravans.advance(plugin, 1, new Random(1));
        Caravans.Trip t = Caravans.tripOf(rt);
        int[] income = {0};
        for (int h = 0; h < 24 * 20 && Caravans.tripOf(rt) != null; h++) { income[0] = Caravans.tripOf(rt).income; Caravans.advance(plugin, 1, new Random(h)); }
        return income[0];
    }

    @Test
    void theDealsPreparedPricesAndAStall() {
        int plain = sellTen("Plain");
        Caravans.routes.clear();
        Caravans.Deal d = new Caravans.Deal();
        d.economy = 160;
        Caravans.deals.put("Roadside", d);
        int agreed = sellTen("Agreed");
        assertTrue(agreed > plain, "31st: the deal's prices, the negotiator's Economy and no starter's 50: " + agreed + " against " + plain);
        Caravans.deals.clear();
        Caravans.routes.clear();
        Travel.map.kinds.clear();
        int[] f = CLEAN_FOOD;
        plugin.base.addUnits("Food", f[0], f[1], 20);
        Caravans.create(plugin, "Stall", "Traders", List.of("Roadside"), 2, 0, 1);
        Caravans.Route rt = Caravans.route("Stall");
        Caravans.order(rt, "Roadside", "Food", f[0], f[1], true, 10, 1);
        int road = Caravans.days(rt);
        assertTrue(Caravans.stall(rt, "Roadside", 2).startsWith("A stall at Roadside for 2 days"));
        assertEquals(road + 2, Caravans.days(rt), "the stall's days are paid as the road's");
        int stall = run(rt);
        assertTrue(stall > plain, "31st: at a stall the customers pay for starting it: " + stall + " against " + plain);
        assertTrue(rt.ledger.get(0).contains("Roadside's stall"), rt.ledger.get(0));
        assertTrue(Caravans.stall(rt, "Deep Wood", 2).startsWith("!"));
    }

    @Test
    void theLeadersDealReachesHisTownsProducersAtHisRate() {   // 36th's circle [mine]: sell to his market and buy from its works at one stop
        Travel.map.kinds.clear();
        Travel.map.places.add(new WorldMap.Place("Bad Ischl", 13, 21));   // salt-works by Roadside
        Caravans.Deal d = new Caravans.Deal();
        d.economy = 100;
        Caravans.deals.put("Roadside", d);
        Caravans.create(plugin, "Works", "Traders", List.of("Roadside"), 2, 2, 1);
        Caravans.Route rt = Caravans.route("Works");
        rt.purse = 5000;
        Caravans.order(rt, "Roadside", "Chemicals", 1, 2, false, 20, 100000);   // 93: salt at its work's worth
        Caravans.advance(plugin, 1, new Random(1));
        Caravans.Trip t = Caravans.tripOf(rt);
        for (int h = 0; h < 500 && t.leg < 1 && Caravans.tripOf(rt) != null; h++) Caravans.advance(plugin, 1, new Random(1));
        assertTrue(t.log.stream().anyMatch(x -> x.contains("Chemicals I R2 from the producer")), t.log.toString());
        assertTrue(t.taxes > 0, "at the leader's rate");
        assertEquals(0, d.evaded, "nothing past him");
    }

    @Test
    void aProducerAlwaysSellsHisTierIII() {   // 38th: *"farms should always be willing to sell. No reason not to."*
        Travel.map.kinds.clear();
        String town = "Roadside", kind = "Food";   // its fields: a farm, and no hub
        assertTrue(Barter.produced(Barter.landOf(town)).contains(kind) && !Barter.HUBS.containsKey(town));
        Production.Named top = null;
        for (Production.Named n : Production.TYPES.get(kind).items) if (n.tier == 3 && (top == null || n.rarity < top.rarity)) top = n;
        assertNotNull(top, "a Food III in the catalogue");
        Caravans.create(plugin, "Cold", "Traders", List.of(town), 2, 2, 1);
        Caravans.Route rt = Caravans.route("Cold");
        int each = 2 * Talks.value(kind, 3, top.rarity);   // twice its worth (12-16: by the prices, no fixed sum)
        rt.purse = 3 * each;
        Caravans.order(rt, town, kind, 3, top.rarity, false, 2, each);   // two, at up to twice its worth each
        Caravans.advance(plugin, 1, new Random(1));
        Caravans.Trip t = Caravans.tripOf(rt);
        assertNotNull(t, rt.ledger.toString());
        for (int h = 0; h < 500 && t.leg < 1 && Caravans.tripOf(rt) != null; h++) Caravans.advance(plugin, 1, new Random(1));
        assertTrue(t.log.stream().noneMatch(x -> x.contains("tier III only")), t.log.toString());
        String name = kind + " III";
        assertTrue(t.log.stream().anyMatch(x -> x.contains("bought") && x.contains(name) && !x.contains("from the producer")),
                "no deal: his Tier III at the market's price, the producer's price only with a deal (37th): " + t.log);
    }

    @Test
    void aStallTurnsOverATenthOfTheTownsMarketADay() {
        Travel.map.kinds.clear();
        int[] f = CLEAN_FOOD;
        plugin.base.addUnits("Food", f[0], f[1], 400);
        Caravans.create(plugin, "Small", "Traders", List.of("Roadside"), 4, 0, 1);
        Caravans.Route rt = Caravans.route("Small");
        Caravans.order(rt, "Roadside", "Food", f[0], f[1], true, 200, 1);
        Caravans.stall(rt, "Roadside", 2);
        double before = Barter.MARKET_SCALE;
        Barter.MARKET_SCALE = 0.08;   // a small town: 500 people x 25 a head x 0.08 = a Food market of 1000, a stall's day 100
        try {
            assertEquals(1000 * Barter.unitScale("Food"), Barter.size("Roadside", "Food"), 1e-6);
            run(rt);
            int each = (int) Math.floor(Caravans.STALL_DAY * Barter.size("Roadside", "Food") / Talks.value("Food", f[0], f[1]));
            assertEquals(2 * each, soldOf(rt.ledger.get(0)), "two days, a tenth of the town's market each: " + rt.ledger.get(0));
        } finally { Barter.MARKET_SCALE = before; }
    }

    static int soldOf(String ledger) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("sold (\\d+) x").matcher(ledger);
        int n = 0;
        while (m.find()) n += Integer.parseInt(m.group(1));
        return n;
    }

    @Test
    void theyCarryWhatTheyCanAndKeepToYourPrices() {
        Travel.map.kinds.clear();
        int[] f = CLEAN_FOOD;
        plugin.base.addUnits("Food", f[0], f[1], 1000);
        Caravans.create(plugin, "Short", "Traders", List.of("Roadside"), 1, 0, 1);
        Caravans.Route rt = Caravans.route("Short");
        double each = Items.unitKg("Food", f[0]);
        Caravans.order(rt, "Roadside", "Food", f[0], f[1], true, 1000, 100000);   // a price nobody pays
        Caravans.advance(plugin, 1, new Random(1));
        Caravans.Trip t = Caravans.tripOf(rt);
        int can = (int) Math.floor(Kit.room(plugin, "Traders", null, 1) / each);
        assertEquals(can, t.cargo.get("Food|" + f[0] + "|" + f[1]), "one person carries his own limit (286)");
        int before = plugin.base.count("Food", f[0], f[1]);
        Caravans.advance(plugin, 48, new Random(1));
        assertTrue(rt.ledger.get(0).contains("nothing at its prices"), rt.ledger.get(0));
        assertEquals(before + can, plugin.base.count("Food", f[0], f[1]), "unsold, back into the store");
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
    /** 0.269.0, Marek 12-14 (33rd): a power's patrols toll at every meeting; its local leader may give an important route a pass for a share. */
    @Test
    void aPowersPassForAnImportantRoute() {
        assertEquals("count", Caravans.powerOf("patrol:count"));
        assertEquals("union", Caravans.powerOf("patrol:union"));
        assertEquals("union", Caravans.powerOf("army:union-base"));
        Caravans.create(plugin, "Salt road", "Traders", List.of("Roadside"), 2, 0, 1);
        Caravans.Route r = Caravans.route("Salt road");
        String power = "count";
        Travel.here("Roadside");
        assertNull(Caravans.postHere(), "no post near");
        assertFalse(Caravans.powersOn(r).contains(power));
        Travel.map.bases.add(new WorldMap.Src("patrol:count", "patrol", power, "patrol", 13, 21, 8, 0, 8, 10, false, false));
        assertEquals(power, Caravans.postHere(), "met in person at its post");
        assertTrue(Caravans.powersOn(r).contains(power), "its patrols walk the route's way");
        Character c = Character.sample("Speaker");
        assertTrue(Caravans.pass(plugin, List.of(c), r, power).contains("sees nothing"), "a route that brings nothing lacking");
        Caravans.order(r, "Roadside", "Chemicals", 1, 2, true, 10, 1);   // salt where the land has none
        assertNotNull(Caravans.important(r));
        assertTrue(Caravans.pass(plugin, List.of(c), r, power).contains("will not change"), "Rhetorics and Economy 75");
        c.points[Rules.skillIndex("Rhetorics")] += 100;
        c.points[Rules.skillIndex("Economy")] += 100;
        assertTrue(Caravans.pass(plugin, List.of(c), r, power).contains("gives Salt road a pass"));
        assertEquals(Caravans.PASS_SHARE, r.passes.get(power), 1e-9);
        assertTrue(Caravans.pass(plugin, List.of(c), r, power).startsWith("! Salt road has a pass"), "once");
        Caravans.Trip t = new Caravans.Trip();
        t.route = r.id; t.group = "Traders";
        t.members.addAll(List.of("a", "b"));
        t.purse = 500;
        String s = Caravans.peaceful(t, new WorldMap.Encounter(kind("patrol:" + power, "Its patrol"), "talk", 5));
        assertTrue(s.contains("on its pass") && t.purse == 500, "its patrols let the route by: " + s);
        String other = power.equals("count") ? "trebon" : "count";
        Caravans.peaceful(t, new WorldMap.Encounter(kind("patrol:" + other, "Another's patrol"), "talk", 5));
        assertTrue(t.purse < 500, "another power's patrol still takes its toll");
        int tolls = t.tolls;
        t.cargo.put("Chemicals|1|2", 10);
        Caravans.trade(plugin, t, "Roadside", new java.util.Random(1));
        int share = t.tolls - tolls;
        assertTrue(t.income > 0 && share > 0, "sold, and the power's share taken: " + t.income + " / " + share);
        assertEquals(t.income * Caravans.PASS_SHARE / (1 - Caravans.OUTSIDER_TAX - Caravans.PASS_SHARE), share, 1.5, "3 % of the sales");
    }

    @Test
    void theWageFollowsTheTownsFood() {
        // 50th: a famine works for Food II's keep, a rich land wants more; no town (or no market yet) = the region's flat wage
        String town = "Wagetown";
        int season = Travel.season;
        Travel.season = 2;                                                             // summer: the food's season adds nothing
        plugin.barter.store.markets.clear();
        try {
            assertEquals(Talks.keepDay(), Talks.keepDay(town));
            assertEquals(Talks.wageDay(), Talks.wageDay(town));
            plugin.barter.store.markets.computeIfAbsent(town, k -> new java.util.LinkedHashMap<>()).put("Food", new double[]{-1, Barter.week(), 0});
            assertTrue(Talks.foodPlenty(town) <= Talks.FAMINE);                       // drained: famine
            assertEquals(Math.round(Caravans.KEEP_FOOD * Talks.value("Food", 2, 1) + Caravans.KEEP_WATER * Talks.value("Water", 3, 1)), Talks.keepDay(town));
            assertTrue(Talks.wageDay(town) < Talks.wageDay());
            plugin.barter.store.markets.get(town).put("Food", new double[]{1, Barter.week(), 0});
            assertEquals(0.30, Talks.premium(town), 1e-9);                             // a point of plenty: 15 % more
            assertTrue(Talks.wageDay(town) > Talks.wageDay());
            assertTrue(Caravans.handDay(town) > Caravans.HAND_DAY);
            assertEquals(3 * (2 * Caravans.handDay(null) + Caravans.escortDay((String) null)), Caravans.wages(2, 1, 3));
        } finally {
            plugin.barter.store.markets.clear();
            Travel.season = season;
        }
    }
}
