package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** TODO 119: the shelter's AI, its hacking, the year and the caved way in ({@link ShelterAi}; Lore `12-PROLOGUE` §4). */
class ShelterAiTest {
    static final ShelterAi.Floor REGISTER = ShelterAi.FLOORS.get(0), STORES = ShelterAi.FLOORS.get(1), COMMANDER = ShelterAi.FLOORS.get(2), DOOR = ShelterAi.FLOORS.get(3);

    @BeforeEach @AfterEach
    void fresh() {
        ShelterAi.st = new ShelterAi.State();
        ShelterAi.file = null;
        ShelterYear.st = new ShelterYear.State();
        ShelterYear.file = null;
    }

    private static Production shelter() {
        Production pr = DiggingTest.shelter();
        pr.rubble = Production.DIG.way;
        return pr;
    }

    private static String wrong(ShelterAi.Floor f) {
        ShelterAi.Board b = ShelterAi.st.boards.get(f.key());
        return b.words.stream().filter(w -> !w.equals(b.password) && !b.guesses.contains(w)).findFirst().orElseThrow();
    }

    /** A whole session lost: what the last word brought. */
    private static String lose(ShelterAi.Floor f, double skill, boolean second, double now) {
        assertNull(ShelterAi.enter(f, skill, now, new Random(5)));
        String r = "";
        while (ShelterAi.st.boards.containsKey(f.key())) r = ShelterAi.guess(f, wrong(f), "x", second, now);
        return r;
    }

    // ------------------------------------------------------------------ the check
    @Test
    void aFloorIsSureAtItsNeedAndTheDeeperOnesWait() {
        assertEquals(List.of(25, 50, 75, 100), ShelterAi.FLOORS.stream().map(ShelterAi.Floor::need).toList(), "Fallout 3's terminal tiers");
        assertTrue(ShelterAi.enter(DOOR, 200, 0, new Random(1)).startsWith("! The register comes first"));
        for (ShelterAi.Floor f : ShelterAi.FLOORS) {
            assertSame(f, ShelterAi.next());
            assertEquals("", ShelterAi.enter(f, f.need(), 0, new Random(1)), f.name() + ": sure at the need, no guessing");
        }
        assertNull(ShelterAi.next());
        assertTrue(ShelterAi.enter(DOOR, 200, 0, new Random(1)).startsWith("!"), "open already");
    }

    @Test
    void belowTheNeedACarefulGuesserGetsInAsOftenAsHisSkillOverTheNeed() {   // 11-29: *"players should have chance to try if they need to"*
        for (ShelterAi.Floor f : ShelterAi.FLOORS) for (int d = 1; d <= 9; d++) {
            Random rnd = new Random(100L * f.need() + d);
            int won = 0, n = 4000;
            for (int i = 0; i < n; i++) if (ShelterAi.play(f, f.need() * d / 10.0, rnd)) won++;
            assertEquals(d / 10.0, won / (double) n, 0.05, f.name() + " at " + d * 10 + " % of its need");
        }
    }

    @Test
    void theBoardsAreWhatTheTableSays() {
        for (ShelterAi.Floor f : ShelterAi.FLOORS) for (int d = 1; d <= 9; d++) {
            int[] t = ShelterAi.TABLE.get(f.letters())[d - 1];
            ShelterAi.Board b = ShelterAi.board(f, f.need() * d / 10.0, new Random(d));
            assertEquals(t[0], b.tries);
            assertEquals(t[1], b.words.stream().distinct().count());
            assertTrue(b.words.contains(b.password) && b.words.stream().allMatch(w -> w.length() == f.letters()));
            assertTrue(t[1] <= 20, "a page a player can read");
        }
        assertEquals(1, ShelterAi.tenth(DOOR, 0), "never without a chance");
        assertEquals(9, ShelterAi.tenth(DOOR, 99), "never sure under the need");
    }

    @Test
    void aWrongWordTellsItsLettersAndLeavingKeepsTheSession() {
        assertEquals(3, ShelterAi.likeness("STOCK", "STORE"));
        assertNull(ShelterAi.enter(REGISTER, 20, 0, new Random(3)));   // 80 %: four tries
        ShelterAi.Board b = ShelterAi.st.boards.get("register");
        String w = wrong(REGISTER), r = ShelterAi.guess(REGISTER, w, "x", false, 0);
        assertEquals(w + ": " + ShelterAi.likeness(w, b.password) + " of 5 letters right, 3 tries left", r);
        assertTrue(ShelterAi.guess(REGISTER, w, "x", false, 0).startsWith("!"), "once a word");
        assertNull(ShelterAi.enter(REGISTER, 5, 0, new Random(9)), "he comes back, or another sits down");
        assertSame(b, ShelterAi.st.boards.get("register"), "New Vegas's way out: none here");
        assertEquals(3, b.tries);
        assertEquals("", ShelterAi.guess(REGISTER, b.password, "x", false, 0));
        assertTrue(ShelterAi.st.open.contains("register") && ShelterAi.st.boards.isEmpty());
    }

    @Test
    void aLostSessionLocksItForOneThreeThenSevenDaysNeverForGood() {
        double now = 0;
        for (int days : new int[]{1, 3, 7, 7}) {
            assertTrue(lose(REGISTER, 10, false, now).contains("locks for"));
            assertEquals(24 * days, ShelterAi.wait(REGISTER, now), 1e-9);
            assertTrue(ShelterAi.enter(REGISTER, 10, now + 24 * days - 1, new Random(1)).startsWith("! the terminal is locked"));
            now += 24 * days;
        }
        lose(REGISTER, 10, false, now);
        assertEquals("", ShelterAi.enter(REGISTER, 25, now, new Random(1)), "whoever reaches the need gets in anyway");
    }

    @Test
    void powerUserHasASecondSessionAndHalfTheLock() {   // the perk: *"takes half the time; a failed one may be retried once"*
        assertTrue(lose(REGISTER, 10, true, 0).contains("start again"));
        assertEquals(0, ShelterAi.wait(REGISTER, 0));
        lose(REGISTER, 10, true, 0);
        assertEquals(12, ShelterAi.wait(REGISTER, 0), 1e-9);
    }

    @Test
    void theOperatorsCodeOpensTheOperatorsFloorsOnly() {   // event #46
        for (ShelterAi.Floor f : ShelterAi.FLOORS) assertFalse(ShelterAi.coded(f));
        ShelterYear.st.codes = true;
        assertTrue(ShelterAi.coded(REGISTER) && ShelterAi.coded(STORES));
        assertFalse(ShelterAi.coded(COMMANDER) || ShelterAi.coded(DOOR));
    }

    // ------------------------------------------------------------------ what it holds
    @Test
    void theLockedStoreGivesNothingToBuildWithButTheMealsAndTheInfirmaryGoOn() {
        Production pr = shelter();
        Production.Recipe dig = Production.RECIPES.get(Production.DIG_ID);
        assertNotNull(ShelterAi.refuses(pr, dig));
        assertNotNull(ShelterAi.shut(pr));
        int served = 0;
        for (Production.Recipe r : Production.RECIPES.values()) {
            boolean goes = r.inputs.isEmpty() || r.building.equals("Kitchen") || r.building.equals("Infirmary");   // 31st: the food is people's
            assertEquals(goes, ShelterAi.refuses(pr, r) == null, r.name);
            if (goes) served++;
        }
        assertTrue(served > 10);
        ShelterAi.unlock(STORES);
        assertNull(ShelterAi.refuses(pr, dig));
        assertNull(ShelterAi.shut(pr));
        ShelterAi.reset();
        pr.prologue = false;
        assertNull(ShelterAi.refuses(pr, dig), "only in the prologue");
        assertNull(ShelterAi.shut(pr));
    }

    @Test
    void theYearRunsOutAndUntilThenItOnlySpooksThem() {
        Production pr = shelter();
        Population pop = new Population();
        double mood = pop.groupOrNew("Staff").mood;
        for (long d = 1; d <= ShelterAi.YEAR; d++) assertTrue(ShelterAi.day(pr, pop, d).isEmpty(), "the door is its own: it says nothing");
        ShelterAi.st.open.add("door");
        int said = 0;
        for (long d = 1; d <= ShelterAi.YEAR; d++) for (String s : ShelterAi.day(pr, pop, d)) { said++; assertTrue(s.startsWith("* ŘÁD over the speakers: "), s); }
        assertEquals(52, said, "once a week");
        assertEquals(mood, pop.group("Staff").mood, "nothing follows from it");
        assertTrue(pop.group("Staff").moodLines.isEmpty());
        ShelterAi.reset();
        assertFalse(pop.appointerGone);
        assertEquals(1, ShelterAi.day(pr, pop, ShelterAi.YEAR + 1).size());
        assertNull(ShelterAi.next(), "every floor is released");
        assertTrue(pop.appointerGone, "`06b` §5: the appointer gone");
        assertTrue(ShelterAi.day(pr, pop, ShelterAi.YEAR + 2).isEmpty(), "told once");
    }

    @Test
    void moreThanHalfOfThePlayersOpenIt() {
        assertEquals(List.of(1, 1, 2, 2, 3, 3), java.util.stream.IntStream.rangeClosed(0, 5).map(ShelterAi::needed).boxed().toList());
    }

    // ------------------------------------------------------------------ the way in
    @Test
    void theWayInIsSixRunsOfDiggingAndEndsWithTheRubble() {
        Production pr = shelter();
        Production.Recipe r = Production.RECIPES.get(Production.WAY_ID);
        assertEquals(72, pr.rubble);
        assertEquals(48, r.hours, "12 m3 at 4 work-hours");
        assertTrue(pr.siteRecipes("Base").contains(r));
        Base base = DiggingTest.stocked(r, 6);
        ProductionTest.Crew wf = DiggingTest.crew();
        Production.Building site = pr.startAt("Base", r, 0, 1, wf);   // until stopped
        assertNotNull(site, pr.refused);
        assertTrue(pr.digging(), "a cave-in may come (#11)");
        for (int i = 1; i <= 6; i++) {
            List<String> out = DiggingTest.finish(pr, site, base, wf, i * 100);
            assertEquals(72 - 12 * i, pr.rubble, 1e-9, out.toString());
            assertEquals(2400L * i, base.count("Stone and glass", 1, 1));
        }
        assertFalse(pr.buildings.contains(site), "it ends by itself");
        assertFalse(pr.siteRecipes("Base").contains(r));
        assertNull(pr.startAt("Base", r, 1, 1, wf));
        assertEquals("! the way in is clear", pr.refused);
    }

    @Test
    void aTremorBringsMoreOfItDownAndACaveInLosesTheRun() {
        ShelterYearTest.Shelter w = new ShelterYearTest.Shelter();
        assertTrue(ShelterYear.event(8).hit.contains("rubble 12"), "event #8, the tremor");
        ShelterYear.apply(w, List.of("rubble 12"), "", new Random(1));
        assertEquals(-1, w.pr.rubble, "nothing outside the prologue");
        w.pr.prologue = true;
        w.pr.rubble = 0;
        assertTrue(ShelterYear.apply(w, List.of("rubble 12"), "", new Random(1)).contains("12 m3 more rubble"));
        assertEquals(12, w.pr.rubble);
        Production.Building site = w.pr.startAt("Base", Production.RECIPES.get(Production.WAY_ID), 1, 1, DiggingTest.crew());
        site.job.work = 30;
        assertFalse(w.pr.caveIn().isEmpty());
        assertEquals(0, site.job.work);
    }

    @Test
    void whatKeepsTheDoorShut() {
        Production pr = shelter();
        assertEquals(2, ShelterAi.bars(pr).size());
        ShelterAi.st.open.add("door");
        assertTrue(ShelterAi.bars(pr).get(0).startsWith("72 m3 of rubble") && ShelterAi.bars(pr).get(0).contains("6 runs"));
        pr.rubble = 0;
        assertTrue(ShelterAi.bars(pr).isEmpty());
    }
}
