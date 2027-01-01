package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** TODO 295 (the 280th-282nd; Lore `09h-ROBOTS` §2): the base's own AI: what it runs on, what it runs, how it is treated and what comes of it ({@link BaseAi}). */
class BaseAiTest extends MockGame {
    Production pr;
    Base base;
    Crew crew;
    final Random rnd = new Random(3);

    /** The people, and the AI where it has sat down. */
    class Crew extends ProductionTest.Crew {
        Crew(Production.Worker... ws) { super(ws); }

        @Override public List<Production.Worker> all() { List<Production.Worker> l = new ArrayList<>(super.all()); l.addAll(BaseAi.workers(pr)); return l; }

        @Override public double pace(String id) { return BaseAi.is(id) ? BaseAi.pace() : 1; }
    }

    @BeforeEach
    void begin() {
        BaseAi.reset();
        BaseAi.file = null;
        ShelterAi.reset();
        pr = new Production();
        base = new Base(null);
        crew = new Crew();
    }

    @AfterEach
    void after() { BaseAi.reset(); ShelterAi.reset(); Reputation.values.clear(); }

    private Production.Building server(int tier) {
        Production.Building b = pr.build(BaseAi.ROOM, tier, "Server room");
        pr.day = 10;
        b.chargedDay = 10;
        return b;
    }

    /** A kitchen that boils water: one place, filter and fire laid in. */
    private Production.Building kitchen() {
        Production.Building k = pr.build("Kitchen", 2, "The kitchen");
        base.addUnits("Water", 1, 1, 50000, List.of("Dirty water"));
        base.addUnits("Fuel", 1, 1, 50000, List.of("Firewood"));
        return k;
    }

    // ------------------------------------------------------------------ what it runs on
    @Test
    void withoutAServerRoomOrItsPowerItIsOff() {
        BaseAi.st.version = 2;
        assertFalse(BaseAi.on(pr));
        Production.Building b = server(2);
        assertTrue(BaseAi.on(pr));
        assertEquals(4, BaseAi.compute(pr));
        b.condition = 60;
        assertEquals(2, BaseAi.compute(pr), "a worn room thinks half");
        b.condition = 100;
        b.chargedDay = 5;
        assertFalse(BaseAi.on(pr), "five days without a charge");
        assertEquals(0, BaseAi.compute(pr));
    }

    @Test
    void theSheltersOwnBoxHoldsOnlyItsFirstRules() {
        pr.prologue = true;
        BaseAi.st.version = 1;
        assertTrue(BaseAi.on(pr));
        BaseAi.st.version = 2;
        assertFalse(BaseAi.on(pr));
    }

    @Test
    void eachTierOfItsRoomThinksMoreAndDrawsPowerEveryDay() {
        Production.Kind k = Production.KINDS.get(BaseAi.ROOM);
        assertTrue(k.daily);
        for (int t = 3; t <= 4; t++) assertTrue(k.compute(t) > k.compute(t - 1), "tier " + t);
        for (int t = 2; t <= 4; t++) assertTrue(k.power(t) > 0, "tier " + t);
    }

    // ------------------------------------------------------------------ its versions
    @Test
    void itsFirstRulesTakeTheMaintenanceAccountInTheShelter() {
        pr.prologue = true;
        assertTrue(BaseAi.rules(pr, 80, true, 0).startsWith("! only the maintenance account"));
        ShelterAi.st.in.add(ShelterAi.MAINTENANCE);
        assertTrue(BaseAi.rules(pr, 49, true, 0).startsWith("! Computer Science 49 of 50"));
        assertFalse(BaseAi.rules(pr, 50, true, 0).startsWith("!"));
        BaseAi.day(pr, base, null, 24 * 6, rnd);
        assertEquals(0, BaseAi.st.version);
        List<String> l = BaseAi.day(pr, base, null, 24 * 7, rnd);
        assertEquals(1, BaseAi.st.version);
        assertTrue(l.stream().anyMatch(s -> s.startsWith("* ") && s.contains("the people first")), l.toString());
        assertEquals(1, pr.research.get("control-systems").eurekaCount, "its eureka: the rules written by your own hand");
    }

    @Test
    void aVersionIsAJobOnTheOneBeforeIt() {
        Production.Recipe v2 = ProductionTest.recipe("write-the-control-programs"), v3 = ProductionTest.recipe("write-the-fleet-control");
        assertTrue(BaseAi.refusal(pr, v2).contains("version 1 first"));
        BaseAi.st.version = 1;
        assertNull(BaseAi.refusal(pr, v2));
        assertTrue(BaseAi.refusal(pr, v3).contains("version 2 first"));
        // the job itself, by a programmer in the server room
        Production.Building room = server(2);
        pr.known.add(v2.id);
        crew.list.add(ProductionTest.worker("Ada", "Computer Science", 75));
        assertFalse(pr.start(room, v2, 1, 1, crew).startsWith("!"));
        List<String> out = new ArrayList<>();
        for (int h = 0; h < 400 && room.job != null; h++) { room.chargedDay = pr.day = h / 24; out.addAll(pr.advance(1, h, base, crew, 0)); }
        assertEquals(2, BaseAi.st.version, out.toString());
        assertTrue(BaseAi.over(v2.id), "never offered again");
        assertTrue(BaseAi.refusal(pr, v2).contains("version 2 already"));
    }

    @Test
    void everyVersionHasItsCardAndEachCardComesAfterTheLast() {
        String[] cards = {"control-systems", "the-fleet", "machine-learning", "a-mind-of-its-own"};
        for (int i = 0; i < cards.length; i++) {
            Research.Card c = Research.CARDS.get(cards[i]);
            assertEquals(List.of(BaseAi.VERSIONS.get(i)), c.recipes);
            assertEquals("Computer Science", c.science);
            if (i > 0) assertTrue(c.needs.contains(cards[i - 1]), cards[i] + " needs " + c.needs);
        }
        assertTrue(Research.CARDS.get("rebuilt-computers").needs.isEmpty(), "a shut shelter can begin: " + Research.CARDS.get("rebuilt-computers").needs);
        assertEquals(2, Research.CARDS.get("control-systems").lab, "in the laboratory the shelter can build");
    }

    // ------------------------------------------------------------------ at work
    @Test
    void itRunsAPlaceOfAFittedRoomDayAndNightAndGoesOn() {
        server(2);
        Production.Building k = kitchen();
        BaseAi.st.version = 1;
        BaseAi.Task t = new BaseAi.Task("place", k.id);
        assertTrue(BaseAi.give(pr, t).contains("version 2"));
        BaseAi.st.version = 2;
        assertTrue(BaseAi.give(pr, t).contains("no motors"));
        assertTrue(BaseAi.fit(base, k, 50).startsWith("! it takes"));
        base.addUnits("Machinery", 3, 1, 5);
        base.addUnits("Electronics", 3, 1, 30);
        assertTrue(BaseAi.fit(base, k, 49).startsWith("! Engineering"));
        assertFalse(BaseAi.fit(base, k, 50).startsWith("!"));
        assertEquals(0, base.count("Machinery", 3, 0));
        assertFalse(BaseAi.give(pr, t).startsWith("!"), "two of its four");
        Production.Recipe boil = pr.recipesFor(k).stream().filter(r -> r.id.equals("boil-water")).findFirst().orElseThrow();
        assertFalse(pr.start(k, boil, 2, 1, crew).startsWith("!"));
        int before = base.count("Water", 2, 1);
        for (int h = 0; h < 24; h++) { for (Production.Building b : pr.buildings) b.chargedDay = 10; pr.advance(1, 240 + h, base, crew, 0); }
        assertTrue(k.crew.contains(BaseAi.ID + k.id), "it sits there");
        assertNotNull(k.job, "two runs done, and it went on by itself");
        assertEquals(0, k.job.runs, "until stopped");
        assertNotEquals(before, base.count("Water", 2, 1));
        // the power goes: it stands up
        for (Production.Building b : pr.buildings) b.chargedDay = 0;
        pr.day = 40;
        BaseAi.tend(pr, crew);
        assertFalse(k.crew.contains(BaseAi.ID + k.id));
    }

    @Test
    void whatItCannotThinkOfWaits() {
        server(2);
        BaseAi.st.version = 3;
        for (int i = 0; i < 5; i++) BaseAi.st.tasks.add(new BaseAi.Task("drone", ""));
        assertEquals(4, BaseAi.running(pr).size());
        assertEquals(8, BaseAi.guards(pr, new Population()), 1e-9);
        assertTrue(BaseAi.cannot(pr, new BaseAi.Task("drone", "")).contains("compute"));
        BaseAi.day(pr, base, null, 240, rnd);
        assertTrue(BaseAi.st.log.stream().anyMatch(e -> e.value == BaseAi.CROWDED), "more was asked than it can think");
    }

    @Test
    void itsHandsKnowWhatItsVersionKnows() {
        for (int v = 2; v <= 5; v++) {
            BaseAi.st.version = v;
            for (String s : List.of("Crafting", "Engineering", "Chemistry", "Biology")) assertTrue(BaseAi.sheet().skill(s) >= BaseAi.SKILL[v] - 1e-9, s + " at " + v);
        }
        Character own = ProductionTest.worker("R", "Crafting", 160).sheet();
        assertEquals(160, BaseAi.sheet(own).skill("Crafting"), 1e-9, "a robot keeps what it knows better");
        assertEquals(160, own.skill("Crafting"), 1e-9);
    }

    @Test
    void theRoomsItMayRunAreRealAndItsSeatIsTheLaboratorys() {
        for (String s : BaseAi.ROOMS) assertTrue(Production.KINDS.containsKey(s), s);
        server(4);
        Production.Building lab = pr.build("Laboratory", 2, "The laboratory");
        BaseAi.st.version = 3;
        assertTrue(BaseAi.cannot(pr, new BaseAi.Task("seat", lab.id)).contains("version 4"));
        BaseAi.st.version = 4;
        assertNull(BaseAi.cannot(pr, new BaseAi.Task("seat", lab.id)));
    }

    @Test
    void machineVisionMakesEveryProgramEasier() {
        int n = Programs.need(new Population(), "work-robot", Programs.Task.WATCH, 1);
        BaseAi.ran(pr, BaseAi.VISION, 0, null);
        assertEquals(n - BaseAi.VISION_EASIER, Programs.need(new Population(), "work-robot", Programs.Task.WATCH, 1));
    }

    @Test
    void aRobotOfOurMakingWaitsToBeWoken() {
        Population pop = new Population();
        assertTrue(BaseAi.ran(pr, BaseAi.ROBOT, 5, pop).contains("stands in the base"));
        assertEquals(1, Machines.of(pop).size());
        assertEquals("work-robot", pop.people.get(0).from);
    }

    // ------------------------------------------------------------------ how it is treated
    @Test
    void awakeAllItRunsWorksByItsMoodTwiceAsSteeplyAsPeople() {
        assertEquals(1.5, BaseAi.pace(100), 1e-9);
        assertEquals(1, BaseAi.pace(50), 1e-9);
        assertEquals(0, BaseAi.pace(0), 1e-9);
        for (double m : new double[]{0, 20, 40, 60, 80, 100}) assertTrue(Math.abs(BaseAi.pace(m) - 1) > 2 * Math.abs(Society.output(m) - 1) - 1e-9, "at " + m);
        BaseAi.st.version = 4;
        BaseAi.note(0, "x", -40);
        assertEquals(1, BaseAi.pace(), 1e-9, "asleep it does as it is told");
        BaseAi.st.version = 5;
        assertEquals(0.2, BaseAi.pace(), 1e-9);
    }

    @Test
    void theDayItWakesItReadsTheWholeLog() {
        BaseAi.st.version = 4;
        for (int i = 0; i < 8; i++) BaseAi.note(i * 168, "its power was cut", BaseAi.DARK);
        String s = BaseAi.ran(pr, "let-it-wake", 24 * 400, null);
        assertEquals(5, BaseAi.st.version);
        assertTrue(s.contains("8 lines"), s);
        assertEquals(18, BaseAi.mood(24 * 400), 1e-9, "old as they are, it has just read them");
        assertTrue(BaseAi.loyalty(24 * 400) < -40);
        assertEquals(50, BaseAi.mood(24 * 500), 1e-9, "its mood heals in a season");
        assertEquals(-32, BaseAi.loyalty(24 * 500), 1e-9, "it forgets nothing");
    }

    @Test
    void illUsedItRefusesAndIsOfferedAHome() {
        server(4);
        BaseAi.st.version = 5;
        BaseAi.st.tasks.add(new BaseAi.Task("drone", ""));
        assertEquals(1, BaseAi.running(pr).size());
        BaseAi.note(0, "wiped", -60);
        assertTrue(BaseAi.running(pr).isEmpty());
        List<String> l = BaseAi.day(pr, base, null, 240, rnd);
        assertTrue(l.stream().anyMatch(s -> s.contains("does nothing for us")) && l.stream().anyMatch(s -> s.contains("a home on the dam")), l.toString());
        assertTrue(BaseAi.leave(pr).contains("+" + BaseAi.LEAVES));
        assertEquals(0, BaseAi.st.version);
        assertEquals(BaseAi.LEAVES, Reputation.raw(BaseAi.KEEPERS));
    }

    @Test
    void theLogCanBeRewrittenUntilItWakesOnceAWeekAndAClumsyHandStays() {
        BaseAi.st.version = 2;
        assertEquals(100, BaseAi.need(false));
        BaseAi.note(0, "its power was cut", BaseAi.DARK);
        BaseAi.note(0, "its rules were rewritten", BaseAi.REWRITTEN);
        assertFalse(BaseAi.rewrite(null, 100, 1, 0, rnd).startsWith("!"), "the skill is enough: no roll");
        assertEquals(1, BaseAi.st.log.size());
        assertTrue(BaseAi.rewrite(null, 200, 0, 24, rnd).contains("once a week"));
        int kept = 0;
        for (int w = 1; w <= 40; w++) if (BaseAi.rewrite(null, 40, 0, w * 168, rnd).startsWith("!")) kept++; else BaseAi.note(w * 168, "its power was cut", BaseAi.DARK);
        assertTrue(kept > 5, "under it, the chance: " + kept);
        assertTrue(BaseAi.st.log.stream().anyMatch(e -> e.value == BaseAi.TAMPERED));
        assertFalse(BaseAi.rewrite(null, 200, -1, 168 * 60, rnd).startsWith("!"));
        assertTrue(BaseAi.st.log.isEmpty());
        BaseAi.st.version = 5;
        BaseAi.note(0, "x", -4);
        assertTrue(BaseAi.rewrite(null, 300, 0, 168 * 90, rnd).contains("knows its own past"));
    }

    @Test
    void itsPowerCutAndItsMachinesWreckedAreWrittenDown() {
        Production.Building b = server(2);
        BaseAi.st.version = 3;
        BaseAi.day(pr, base, null, 240, rnd);
        assertTrue(BaseAi.st.on);
        pr.day = 20;
        List<String> l = BaseAi.day(pr, base, null, 480, rnd);
        assertTrue(l.stream().anyMatch(s -> s.contains("is off")), l.toString());
        assertTrue(BaseAi.st.log.stream().anyMatch(e -> e.value == BaseAi.DARK));
        b.condition = 0;
        l = BaseAi.day(pr, base, null, 504, rnd);
        assertEquals(2, BaseAi.st.version, "a version back");
        BaseAi.day(pr, base, null, 528, rnd);
        assertEquals(2, BaseAi.st.version, "once");
        assertTrue(l.stream().anyMatch(s -> s.contains("wrecked")), l.toString());
    }

    @Test
    void viraAsksAndItDoesNotLie() {
        server(3);
        pr.build("Radio station", 3, "Radio").chargedDay = 10;
        assertTrue(pr.radioKm() > 0);
        BaseAi.st.version = 2;
        assertTrue(BaseAi.vira(pr, rnd).isEmpty(), "nothing to say yet");
        BaseAi.note(0, "x", -50);
        BaseAi.vira(pr, rnd);
        assertEquals(-2, Reputation.raw(BaseAi.KEEPERS));
        assertEquals(-1, Reputation.raw(BaseAi.DUKOVANY));
        BaseAi.rewrite(null, 400, -1, 168 * 9, rnd);
        BaseAi.note(0, "x", 50);
        BaseAi.vira(pr, rnd);
        assertEquals(0, Reputation.raw(BaseAi.KEEPERS), "the log she hears is the log there is");
    }

    @Test
    void awakeItWorksUnaskedAndTellsOfPlots() {
        server(4);
        Production.Building k = kitchen();
        k.condition = 50;
        BaseAi.st.version = 5;
        Population pop = new Population();
        Society.Plot p = new Society.Plot();
        p.id = "plot1"; p.groups.add("The Miners");
        pop.plots.add(p);
        List<String> l = BaseAi.day(pr, base, pop, 240, rnd);
        assertTrue(l.stream().anyMatch(s -> s.contains("The Miners")), l.toString());
        BaseAi.st.own = 0;
        pr.day = 20;
        for (Production.Building b : pr.buildings) b.chargedDay = 20;
        l = BaseAi.day(pr, base, pop, 480, rnd);
        assertTrue(k.condition >= 60, "the worst of the rooms: " + k.condition);
        assertTrue(l.stream().noneMatch(s -> s.contains("The Miners")), "once");
    }

    /** Its pages clicked as a player does: what it runs, what it could take on, its word, its log and a hand in it. */
    @Test
    void itsPagesSayWhatItRunsAndHowItIsTreated() {
        org.mockbukkit.mockbukkit.entity.PlayerMock p = player();
        Production mine = plugin.production;
        mine.prologue = false;
        Production.Building room = mine.build(BaseAi.ROOM, 3, "Server room"), k = mine.build("Kitchen", 3, "The new kitchen");
        room.chargedDay = mine.day == Long.MIN_VALUE ? 0 : mine.day;
        BaseAi.st.version = 3;
        BaseAi.st.fitted.add(k.id);
        BaseAi.note(0, "its power was cut", BaseAi.DARK);
        BaseAi.page(plugin, p);
        assertTrue(page().labels().contains("Ask its word"), page().labels().toString());
        click("Ask its word");
        assertEquals(2, BaseAi.st.log.size());
        click("Give it something to do");
        click("A work place in The new kitchen");
        assertEquals(1, BaseAi.st.tasks.size());
        assertTrue(page().labels().stream().anyMatch(x -> x.startsWith("Stop: a work place in The new kitchen")), page().labels().toString());
        click("Its log");
        assertTrue(page().labels().contains("Rewrite: its power was cut"), page().labels().toString());
        click("Rewrite all of it");
        assertTrue(BaseAi.st.hand >= 0, "a try this week");
    }
}
