package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;
import java.util.Random;

import static cz.lollywood.falloutak.Diplomacy.US;
import static org.junit.jupiter.api.Assertions.*;

/** The 232nd: who joins us and who leaves, the laws on leaving, newcomers and slavery ({@link Joining}). */
class JoiningTest extends MockGame {
    static final String V = "community:villages", R = "raiders:pond", P = "community:pirates";
    static final Random ZERO = new Random() { @Override public double nextDouble() { return 0; } }, ONE = new Random() { @Override public double nextDouble() { return 0.9999; } };
    final int[] day = {0};
    Population pop;

    @BeforeEach
    void setUp() {
        Diplomacy.st = new Diplomacy.State();
        Diplomacy.clock = () -> day[0];
        Diplomacy.us = () -> 100;
        Reputation.values.clear(); Reputation.pairs.clear(); Reputation.ledger.clear();
        for (String f : new String[]{V, R, P}) {
            Diplomacy.FactionSystem s = new Diplomacy.FactionSystem();
            s.government = f.equals(R) ? "strongman" : "assembly";
            s.jobs.put("dependants", 30.0); s.jobs.put("fighters", 10.0); s.jobs.put("farmers", 40.0); s.jobs.put("unskilled", 20.0);
            Diplomacy.st.systems.put(f, s);
            Diplomacy.st.heads.put(f, 200.0);
        }
        pop = plugin.roster.pop;
        pop.groups.clear(); pop.gate.clear(); pop.laws.clear(); pop.people.clear();
        pop.government = "assembly";
        Joining.spare = () -> 5;
        Joining.door = () -> false;
        Joining.dice = new Random(4);
    }

    @AfterEach
    void after() { Joining.door = () -> false; Joining.dice = new Random(); Travel.map = null; Travel.scene.clear(); }

    private String shown() { return page().text(); }

    private static Joining.One one(String job, double liking) { return new Joining.One(job, liking, job.equals(Joining.ROBOT)); }

    @Test
    void theLawsAreEverybodysAndARaidersAreTheHardOnes() {
        assertEquals("free", Joining.law(V, Joining.LEAVING));
        assertEquals("forbidden", Joining.law(V, Joining.SLAVERY));
        assertEquals("forbidden", Joining.law(R, Joining.LEAVING), "raiders often forbid leaving");
        assertEquals("permitted", Joining.law(R, Joining.SLAVERY));
        Diplomacy.st.systems.get(R).laws.put(Joining.LEAVING, "free");
        assertEquals("free", Joining.law(R, Joining.LEAVING), "its own law over its kind's");
        assertEquals("chosen", Joining.law(US, Joining.COMING));
        pop.laws.put(Joining.COMING, "closed");
        assertEquals("closed", Joining.law(US, Joining.COMING));
        for (var e : Joining.LAWS.entrySet()) { assertEquals(e.getValue(), Society.LAWS.get(e.getKey())); for (String s : e.getValue()) assertFalse(Joining.hint(e.getKey(), s).isEmpty(), e.getKey() + " " + s); }
    }

    @Test
    void heMustLikeUsBearOurRuleAndBeLetIn() {
        assertNull(Joining.cannot(pop, V, one("farmers", 20)));
        assertTrue(Joining.cannot(pop, V, one("farmers", 19)).contains("does not like you"));
        pop.laws.put(Joining.COMING, "closed");
        assertTrue(Joining.cannot(pop, V, one("farmers", 90)).contains("takes nobody in"));
        pop.laws.clear();
        pop.government = "theocracy";   // −20 to who does not hold the faith
        assertTrue(Joining.cannot(pop, V, one("farmers", 90)).contains("would not live under your theocracy"));
        Diplomacy.st.systems.get(V).laws.put("faith", "one faith");
        assertNull(Joining.cannot(pop, V, one("farmers", 90)), "the faithful would");
    }

    @Test
    void theNeedIsHisLifeThereAgainstHereHisLikingHisTradeAndTheirLaw() {
        double n = Joining.need(pop, V, one("farmers", 20), false), here = Joining.here(pop, Joining.interest(V, "farmers"));
        assertEquals(50 + (0 - here) / 2, n, 1e-9);
        assertEquals(n - 15, Joining.need(pop, V, one("farmers", 50), false), 1e-9);
        Society.add(Abroad.loyaltyLines(V, "farmers"), "", "a good year", 30, 90, Abroad.now());
        assertEquals(n + 15, Joining.need(pop, V, one("farmers", 20), false), 1e-9, "he has it good there");
        Diplomacy.st.systems.get(V).laws.put(Joining.LEAVING, "by leave");
        assertEquals(n + 25, Joining.need(pop, V, one("farmers", 20), false), 1e-9);
        assertEquals(n + 15, Joining.need(pop, V, one("farmers", 20), true), 1e-9, "his letter of leave in his hand");
        Diplomacy.st.systems.get(V).laws.put(Joining.LEAVING, "forbidden");
        assertEquals(n + 35, Joining.need(pop, V, one("farmers", 20), false), 1e-9);
        assertEquals(Joining.SKILLED, Joining.need(pop, P, one("healers", 20), false) - Joining.need(pop, P, one("teachers", 20), false) + Joining.SKILLED, 1e-9, "two trades alike");
    }

    @Test
    void talkedRoundHeIsAHeadOfAGroupOfTheirsWithHisWorksXp() {
        assertTrue(Joining.persuade(pop, V, one("farmers", 30), 10, false, ONE).get(0).contains("stays with his own"));
        List<String> r = Joining.persuade(pop, V, one("farmers", 30), 200, false, ONE);
        assertTrue(r.get(0).startsWith("! One of"), r.toString());
        Population.Group g = pop.groups.get(0);
        assertEquals(1, g.heads);
        assertTrue(g.name.startsWith("From "));
        assertEquals(Diplomacy.workedXp(V), g.xp, 1e-9);
        assertEquals(199, Diplomacy.heads(V), 1e-9);
        assertEquals(0, Reputation.raw(V), "free to leave: nobody minds one");
    }

    @Test
    void everyHeadCostsWhereItIsForbiddenAndAnExodusEverywhere() {
        Joining.left(R, 1, false, false);
        assertEquals(-3, Reputation.raw(R));
        Joining.left(R, 1, true, false);
        assertEquals(-8, Reputation.raw(R), "a trained hand dearer");
        Diplomacy.st.systems.get(V).laws.put(Joining.LEAVING, "by leave");
        Joining.left(V, 1, false, false);
        assertEquals(-2, Reputation.raw(V));
        Joining.left(V, 1, false, true);
        assertEquals(-2, Reputation.raw(V), "with the letter nothing");
        for (int i = 0; i < 9; i++) Joining.left(P, 1, false, false);
        assertEquals(0, Reputation.raw(P), "nine of 200 are no exodus");
        Joining.left(P, 1, false, false);
        assertEquals(-10, Reputation.raw(P), "the tenth is a twentieth of them");
        day[0] = 400;
        for (int i = 0; i < 9; i++) Joining.left(P, 1, false, false);
        assertEquals(-10, Reputation.raw(P), "a year later the count starts again");
        Joining.left(P, 150, false, false);
        assertEquals(-70, Reputation.raw(P), "never more than 60 in one deed");
    }

    @Test
    void moreComeToAPlaceTheyLikeAndFewerWhereTheirLawHoldsThem() {
        assertEquals(0.011, Joining.wish(20, 0, "free"), 1e-9, "Gallup's planners");
        assertEquals(0.022, Joining.wish(40, 0, "free"), 1e-9);
        assertEquals(0.022, Joining.wish(20, 20, "free"), 1e-9);
        assertEquals(0.14, Joining.wish(100, 60, "free"), 1e-9, "never more than would move at all");
        assertEquals(0.0055, Joining.wish(20, 0, "by leave"), 1e-9);
        assertEquals(0.00275, Joining.wish(20, 0, "forbidden"), 1e-9);
    }

    @Test
    void theMonthBringsPeopleToTheGateAndTheLeaderAnswers() {
        Diplomacy.sign(US, V, "trade", "");   // they hear of our life
        Reputation.values.put(V, 40);
        assertTrue(Joining.month(ZERO).isEmpty(), "the door is shut");
        Joining.door = () -> true;
        List<String> out = Joining.month(ZERO);
        assertFalse(pop.gate.isEmpty(), out.toString());
        assertTrue(pop.gate.stream().allMatch(g -> g.faction.equals(V) && g.n >= 1), "only who hears of us");
        assertTrue(pop.gate.stream().noneMatch(g -> g.job.equals("dependants")));
        Joining.Guest g = pop.gate.get(0);
        int waiting = pop.gate.size();
        Joining.answer(pop, g, "in", false);
        assertEquals(waiting - 1, pop.gate.size());
        assertEquals(g.n, pop.groups.get(0).heads);
        Joining.answer(pop, pop.gate.get(0), "away", false);
        day[0] += 31;
        pop.laws.put(Joining.COMING, "closed");
        assertTrue(Joining.month(ZERO).stream().allMatch(s -> s.contains("went away") || s.contains("left us")), "a closed law lets nobody ask");
        assertTrue(pop.gate.isEmpty());
        pop.laws.put(Joining.COMING, "open");
        int had = pop.groups.get(0).heads;
        Joining.month(ZERO);
        assertTrue(pop.gate.stream().allMatch(x -> x.job.equals(Joining.SLAVE)), "in at once");
        assertTrue(pop.groups.get(0).heads > had);
    }

    @Test
    void ourOwnGoByTheSameRule() {
        Diplomacy.sign(US, V, "trade", "");
        Joining.door = () -> true;
        pop.laws.put(Joining.COMING, "closed");
        Population.Group g = pop.groupOrNew("Farmers");
        g.heads = 50;
        Joining.month(ZERO);
        assertEquals(49, g.heads, "the unluckiest month");
        Joining.month(ONE);
        assertEquals(49, g.heads);
        for (String f : new String[]{V, R, P}) Diplomacy.st.systems.get(f).laws.put(Joining.COMING, "closed");
        Joining.month(ZERO);
        assertEquals(49, g.heads, "nowhere to go");
    }

    @Test
    void aSlaveIsGoodsBoughtRunOrFreed() {
        assertEquals(20, Joining.slaves(R), 1e-9, "half of its unskilled");
        assertEquals(0, Joining.slaves(V), 1e-9);
        assertEquals(150 * Talks.wageDay(), Joining.price());
        Joining.freed(R, 3, "freed by us");
        assertEquals(-15, Reputation.raw(R));
        assertEquals(3, Reputation.raw(V), "who forbids it hears of it gladly");
        Joining.freed(R, 100, "freed by us");
        assertEquals(-65, Reputation.raw(R), "50 at the most in one deed");
        assertTrue(Abroad.standing(V, "unskilled", US) > Abroad.standing(V, "farmers", US), "the unskilled everywhere");
        Joining.Guest g = new Joining.Guest();
        g.faction = R; g.job = Joining.SLAVE; g.how = "run"; g.n = 2;
        pop.gate.add(g);
        int was = Reputation.raw(R);
        Joining.answer(pop, g, "in", true);
        assertEquals(was, Reputation.raw(R), "their price paid: nobody was robbed");
        assertEquals(2, pop.group("The freed").heads);
        assertTrue(Joining.answer(pop, g, "in", true).get(0).startsWith("!"), "once only");
    }

    @Test
    void theSlavesRunOnlyToALandThatFreesThem() {
        Diplomacy.sign(US, R, "trade", "");
        Reputation.values.put(R, -10);
        Joining.door = () -> true;
        Joining.month(ZERO);
        assertTrue(pop.gate.stream().anyMatch(g -> g.job.equals(Joining.SLAVE) && g.how.equals("run")));
        pop.gate.clear();
        pop.laws.put(Joining.SLAVERY, "permitted");
        Joining.month(ZERO);
        assertTrue(pop.gate.stream().noneMatch(g -> g.job.equals(Joining.SLAVE)));
        assertEquals(0, Joining.opposed(US, R));
        assertEquals(Joining.OPPOSED, Joining.opposed(US, V));
        pop.laws.put(Joining.SLAVERY, "outside trade only");
        assertEquals(0, Joining.opposed(US, V));
    }

    @Test
    void theLawTakesTheSlavesOffWork() {
        Population.Person c = Captives.take(pop, "Karel", "raider", null, 20, 20, "", 0);
        c.slave = true;
        Joining.oldSaves(pop);
        assertEquals("permitted", Society.law(pop, Joining.SLAVERY), "a game from before the law keeps what it did");
        assertEquals("", Joining.changed(pop));
        pop.laws.put(Joining.SLAVERY, "outside trade only");
        assertTrue(Joining.changed(pop).startsWith("1 slave is"));
        assertFalse(c.slave);
        assertTrue(c.captive);
    }

    @Test
    void aThinkingRobotNeedsPowerAndALawThatDoesNotOwnIt() {
        Joining.One r = one(Joining.ROBOT, 40);
        assertNull(Joining.cannot(pop, V, r));
        Joining.spare = () -> 0.5;
        assertTrue(Joining.cannot(pop, V, r).contains("no power"));
        Joining.spare = () -> 3;
        pop.laws.put(Joining.SLAVERY, "permitted");
        assertTrue(Joining.cannot(pop, V, r).contains("goods"));
        pop.laws.clear();
        assertTrue(Joining.persuade(pop, V, r, 200, false, ONE).get(0).startsWith("! One of"));
        Population.Person p = pop.people.get(0);
        assertFalse(p.machine);
        assertEquals("Android", p.species, "the Android's mind");
        assertEquals(Minds.BODY, p.from, "in its own body");
        assertTrue(Joining.robots("patrol:vir") >= 0);
        assertEquals(0, Joining.robots(V), 1e-9);
    }

    @Test
    void whomOneMeetsIsTheSameUntilAskedAndScattersRoundTheirNumber() {
        Reputation.values.put(V, 10);
        List<Joining.One> a = Joining.met(V, 200, 0, 77), b = Joining.met(V, 200, 0, 77);
        assertEquals(a, b);
        double[] mid = a.stream().mapToDouble(o -> Abroad.standing(V, o.job(), US)).sorted().toArray();   // TODO 53: half their people's number, half their trade's
        assertTrue(a.get(0).liking() <= mid[199] + 25 && a.get(0).liking() > mid[0] + 20, "" + a.get(0));
        assertTrue(a.get(199).liking() >= mid[0] - 25);
        assertTrue(a.stream().noneMatch(o -> o.job().equals("dependants")));
        assertEquals(200 * 40 / 70.0, a.stream().filter(o -> o.job().equals("farmers")).count(), 25);
        assertEquals(5, Joining.met(V, 1, 5, 3).get(0).liking() - Joining.met(V, 1, 0, 3).get(0).liking(), 1e-9, "a name of his own");
    }

    @Test
    void theLawKeepsAGroupThatWouldDefect() {
        Population.Group g = pop.groupOrNew("Farmers");
        g.heads = 5;
        Reputation.values.put(V, 90);
        for (String f : new String[]{"free", "by leave"}) {
            pop.laws.put(Joining.LEAVING, f);
            g.defectTo = ""; g.defectAt = -1;
            List<Diplomacy.Leaning> todo = new java.util.ArrayList<>();
            Diplomacy.defection(pop, List.of(g), 0, todo);
            Diplomacy.defection(pop, List.of(g), 24 * 60, todo);
            assertEquals(f.equals("free") ? Diplomacy.End.DEFECT : Diplomacy.End.LOBBY, todo.get(0).end(), f);
        }
    }

    @Test
    void thePagesOnTheRoadAndAtTheGate() {
        PlayerMock p = player();
        Reputation.values.put(R, 60);
        Travel.use(WorldMapTest.fixture());
        Travel.here("Roadside");
        WorldMap.Kind k = new WorldMap.Kind(R, "the Pond raiders", 1, 1, 0, new double[]{1, 1, 1, 1}, "talk", 6, 0, 30, 6);
        Travel.Met m = new Travel.Met(new WorldMap.Encounter(k, "talk", 6), true);
        Travel.scene.add(m);
        Travel.menu(plugin, p);
        click("Ask whether one of them would join you");
        assertTrue(shown().contains("leaving forbidden"), shown());
        plugin.character(p).points[Rules.skillIndex("Rhetorics")] += 250;
        click("Talk him into coming with you");
        assertTrue(m.asked);
        assertEquals(1, pop.groups.stream().filter(g -> g.name.startsWith("From")).count());
        assertTrue(Reputation.raw(R) < 60, "their law forbids it");
        Joining.Guest g = new Joining.Guest();
        g.faction = R; g.job = Joining.SLAVE; g.how = "camp"; g.n = 3;
        pop.gate.add(g);
        p.setOp(true);
        Joining.gate(plugin, p);
        click("3 of");
        assertTrue(shown().contains("your law does not permit it"));
        click("Take them in");
        assertEquals(3, pop.group("The freed").heads);
    }
}
