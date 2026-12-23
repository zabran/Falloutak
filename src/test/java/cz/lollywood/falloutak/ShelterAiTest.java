package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static cz.lollywood.falloutak.ShelterAi.sys;
import static org.junit.jupiter.api.Assertions.*;

/** TODO 119: the shelter's AI, its systems, the year and the caved way in ({@link ShelterAi}; Lore `12-PROLOGUE` §4; the 191st). */
class ShelterAiTest {
    static final ShelterAi.Sys STATION = sys("station"), WATER = sys("water"), REACTOR = sys("reactor"), DOOR = sys("door"), CORE = sys("core");
    final Random rnd = new Random(7);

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

    /** Looked over already. */
    private ShelterAi.Case known(ShelterAi.Sys s) { ShelterAi.Case c = ShelterAi.at(s, rnd); c.known = true; return c; }

    // ------------------------------------------------------------------ the systems
    @Test
    void eachSystemIsItsOwnHardwareAndSoftwareAtItsTiersNeed() {
        assertEquals(6, ShelterAi.SYSTEMS.size());
        assertEquals(6, ShelterAi.SYSTEMS.stream().map(ShelterAi.Sys::software).distinct().count());
        assertEquals(Machines.need(3), STATION.need());
        assertEquals(Machines.need(4), REACTOR.need());
        assertEquals(100, CORE.need());
        for (ShelterAi.Sys s : ShelterAi.SYSTEMS) {
            assertTrue(s.digits() > 0 || s.memory(), s.name() + ": a way in for those who cannot write");
            if (!s.room().isEmpty()) assertTrue(Production.SHELTER.stream().anyMatch(r -> r.kind.equals(s.room())), s.room());
        }
    }

    @Test
    void theAiHoldsMachinesNotPeopleNorWhatTheyCarry() {   // the 191st: *"If food stores are locked and we cannot unlock them, everybody dies"*
        Production pr = shelter();
        Base base = DiggingTest.stocked(Production.RECIPES.get(Production.DIG_ID), 1);
        Production.Building dig = pr.startAt("Base", Production.RECIPES.get(Production.DIG_ID), 1, 1, DiggingTest.crew());
        assertNotNull(dig, pr.refused);
        pr.advance(1, 1, base, DiggingTest.crew(), 0);
        assertTrue(dig.job.inputsTaken, "the store is theirs from the first day");
        for (ShelterAi.Sys s : ShelterAi.SYSTEMS) assertFalse((s.holds() + s.opens()).matches("(?i).*(food|store|leader|command).*"), s.name());
    }

    @Test
    void whoeverHasTheAiHasAllItIsWiredTo() {
        ShelterAi.unlock(WATER);
        assertEquals(1, ShelterAi.st.open.size());
        ShelterAi.unlock(CORE);
        assertEquals(6, ShelterAi.st.open.size());
    }

    // ------------------------------------------------------------------ looking it over
    @Test
    void itIsLookedOverFirst() {
        assertTrue(ShelterAi.type(DOOR, "123456", 200, 1, false, rnd).startsWith("! look it over"));
        assertTrue(ShelterAi.measure(DOOR, "a", 200, true, 1, rnd).startsWith("! look it over"));
        assertTrue(ShelterAi.find(DOOR, "a", 200, 1, rnd).startsWith("! look it over"));
        assertTrue(ShelterAi.write(DOOR, "a", 200, false, 1, rnd).startsWith("! look it over"));
        String r = ShelterAi.look(DOOR, "a", 40, 1, rnd);   // 60 − 20: sure
        assertTrue(r.contains("Vrátný 1.0") && r.contains("a code of 6 digits") && r.contains("Its memory can be reached") && r.contains("may have a hack"), r);
        assertEquals(ShelterAi.ONCE, ShelterAi.look(REACTOR, "a", 200, 1, rnd));
        assertTrue(ShelterAi.look(REACTOR, "b", 200, 1, rnd).contains("sealed"));
        int won = 0;
        for (int i = 0; i < 4000; i++) { ShelterAi.st = new ShelterAi.State(); ShelterAi.look(DOOR, "a", 20, 1, rnd); if (ShelterAi.at(DOOR, rnd).known) won++; }
        assertEquals(0.5, won / 4000.0, 0.03, "below the need a roll at score ÷ need (11-29)");
    }

    // ------------------------------------------------------------------ the code
    @Test
    void theCodeNeverChangesAndEveryAnswerStays() {
        ShelterAi.Case c = known(WATER);
        String code = c.code;
        assertTrue(code.matches("\\d{4}"));
        String wrong = code.equals("0000") ? "1111" : "0000";
        for (int day = 1; day <= 3; day++) {
            for (int i = 0; i < ShelterAi.TRIES; i++) assertTrue(ShelterAi.type(WATER, wrong, 10, day, false, rnd).startsWith(wrong + ": "));
            assertTrue(ShelterAi.type(WATER, code, 10, day, false, rnd).startsWith("! it takes no more"), "five a day");
        }
        assertEquals(15, c.tries.size());
        assertEquals(code, ShelterAi.at(WATER, new Random(99)).code, "the same on every day");
        for (int i = 0; i < 2 * ShelterAi.TRIES; i++) assertFalse(ShelterAi.type(WATER, wrong, 10, 4, true, rnd).startsWith("!"), "Power User: twice as many");
        assertTrue(ShelterAi.type(WATER, "12a4", 10, 5, false, rnd).startsWith("! 4 digits"));
        assertEquals("", ShelterAi.type(WATER, " " + code + " ", 10, 5, false, rnd));
        assertTrue(ShelterAi.open(WATER));
    }

    @Test
    void aBetterSkillReadsMoreOutOfAnAnswer() {
        assertEquals("1 right", ShelterAi.answer("4711", "4170", 0.4));
        assertEquals("1 right, 2 more belong elsewhere", ShelterAi.answer("4711", "4170", 0.5));
        assertEquals("right: 4 _ _ _, 2 more belong elsewhere", ShelterAi.answer("4711", "4170", 1));
        assertEquals("0 right, 0 more belong elsewhere", ShelterAi.answer("4711", "9999", 0.7));
        assertEquals("2 right, 0 more belong elsewhere", ShelterAi.answer("4711", "1111", 0.7), "a digit counts once a place");
    }

    /** A guesser who always types a code that fits every answer so far: the tries it takes him. */
    private int tries(double share) {
        List<String> left = new ArrayList<>();
        for (int i = 0; i < 10000; i++) left.add(String.format("%04d", i));
        String code = left.get(rnd.nextInt(left.size()));
        for (int t = 1; ; t++) {
            String g = left.get(rnd.nextInt(left.size()));
            if (g.equals(code)) return t;
            String a = ShelterAi.answer(code, g, share);
            left.removeIf(x -> !ShelterAi.answer(x, g, share).equals(a));
        }
    }

    @Test
    void theAnswersLeadToTheCodeInADayOrThree() {
        for (double share : new double[]{0.3, 0.6, 1}) {
            double sum = 0;
            for (int i = 0; i < 60; i++) sum += tries(share);
            double mean = sum / 60;
            assertTrue(share < 0.5 ? mean > 8 && mean < 12.5 : mean > 4.5 && mean < 7.5, share + ": " + mean);
        }
    }

    // ------------------------------------------------------------------ the other ways
    @Test
    void measuringReadsAsManyDigitsAsTheEngineeringReaches() {
        ShelterAi.Case c = known(DOOR);
        assertTrue(ShelterAi.measure(DOOR, "a", 30, false, 1, rnd).contains("the workshop's instruments"));
        String r = ShelterAi.measure(DOOR, "a", 30, true, 1, rnd);   // half of 60: three of six
        assertEquals(c.code.substring(0, 3) + "___", c.read);
        assertTrue(r.startsWith("Read out of its memory: " + c.code.charAt(0) + " "), r);
        assertTrue(ShelterAi.measure(DOOR, "b", 30, true, 1, rnd).startsWith("! nothing more"), "no better than what is known");
        assertEquals(ShelterAi.ONCE, ShelterAi.measure(DOOR, "a", 50, true, 1, rnd));
        ShelterAi.measure(DOOR, "b", 50, true, 1, rnd);
        assertEquals(c.code.substring(0, 5) + "_", c.read);
        assertEquals("", ShelterAi.measure(DOOR, "a", 60, true, 2, rnd));
        assertTrue(ShelterAi.open(DOOR));
        known(REACTOR);
        assertTrue(ShelterAi.measure(REACTOR, "c", 200, true, 1, rnd).startsWith("! its memory is sealed"));
    }

    @Test
    void aHackIsForOneVersionFoundOrWritten() {
        known(STATION);
        known(REACTOR);
        assertEquals("! nobody has one for Jiskra 7.4", ShelterAi.find(REACTOR, "a", 200, 1, rnd));
        assertEquals("", ShelterAi.find(STATION, "a", ShelterAi.SEARCH, 1, rnd));
        assertTrue(ShelterAi.open(STATION));
        assertTrue(ShelterAi.write(REACTOR, "b", 59, false, 1, rnd).startsWith("! writing one needs"), "a plain gate, as production's (11-29)");
        for (int day = 1; day < REACTOR.days(); day++) assertTrue(ShelterAi.write(REACTOR, "b", 60, false, day, rnd).contains(day + " of 10 days"), "a day's work a day");
        assertEquals(ShelterAi.ONCE, ShelterAi.write(REACTOR, "b", 60, false, 9, rnd));
        assertEquals("", ShelterAi.write(REACTOR, "c", 60, false, 9, rnd), "two people, two days' work");
        assertTrue(ShelterAi.open(REACTOR));
        known(CORE);
        ShelterAi.write(CORE, "d", 200, true, 1, rnd);
        assertEquals(4, ShelterAi.at(CORE, rnd).written, 1e-9, "twice the need, half the time");
    }

    @Test
    void theAisOwnKeyIsNotGuessedButCaughtOrWritten() {
        known(CORE);
        assertTrue(ShelterAi.type(CORE, "1", 200, 1, false, rnd).startsWith("! that key"));
        assertTrue(ShelterAi.weak(CORE).contains("a key nobody types by hand"));
        assertEquals("", ShelterAi.measure(CORE, "a", 100, true, 1, rnd));
        assertEquals(6, ShelterAi.st.open.size());
    }

    @Test
    void aCodeMayBeWrittenDownSomewhere() {   // the 191st: *"these could be found somewhere"*
        ShelterAi.Sys first = ShelterAi.notes("a", ShelterAi.SEARCH, 1, rnd), second = ShelterAi.notes("b", ShelterAi.SEARCH, 1, rnd);
        assertNotNull(first);
        assertNotNull(second);
        assertNotSame(first, second);
        assertTrue(first.note() && second.note() && ShelterAi.open(first) && ShelterAi.open(second));
        assertNull(ShelterAi.notes("c", 200, 1, rnd), "nothing else is written down");
        assertFalse(ShelterAi.coded(REACTOR));
        ShelterYear.st.codes = true;   // event #46
        assertTrue(ShelterAi.coded(REACTOR) && ShelterAi.coded(WATER));
        assertFalse(ShelterAi.coded(DOOR) || ShelterAi.coded(CORE) || ShelterAi.coded(STATION), "the machines' only");
    }

    // ------------------------------------------------------------------ what they get
    @Test
    void aControllerOfTheirsShowsTheFaultsEarly() {
        ShelterYearTest.Shelter w = new ShelterYearTest.Shelter();
        ShelterYear.Event e = ShelterYear.event(2);   // the water filters clog
        assertEquals("Water filtration", e.room);
        double k = ShelterYear.weight(w, e, 100), need = ShelterYear.need(e);
        ShelterAi.unlock(WATER);
        assertEquals(k / 2, ShelterYear.weight(w, e, 100), 1e-9);
        assertEquals(need - 10, ShelterYear.need(e), 1e-9);
        ShelterYear.Event air = ShelterYear.event(3);
        assertEquals(air.need, ShelterYear.need(air), "the air's is another controller");
        assertEquals(0, ShelterYear.need(ShelterYear.event(52)), "an event without a check has none");
    }

    @Test
    void theYearRunsOutAndUntilThenItOnlySpooksThem() {
        Production pr = shelter();
        for (long d = 1; d <= ShelterAi.YEAR; d++) assertTrue(ShelterAi.day(pr, d).isEmpty(), "the door is its own: it says nothing");
        ShelterAi.unlock(DOOR);
        int said = 0;
        for (long d = 1; d <= ShelterAi.YEAR; d++) for (String s : ShelterAi.day(pr, d)) { said++; assertTrue(s.startsWith("* ŘÁD over the speakers: "), s); }
        assertEquals(52, said, "once a week");
        ShelterAi.unlock(CORE);
        assertTrue(ShelterAi.day(pr, 7).isEmpty(), "theirs: it stops");
        ShelterAi.reset();
        assertEquals(1, ShelterAi.day(pr, ShelterAi.YEAR + 1).size());
        assertEquals(java.util.Set.of("door"), ShelterAi.st.open, "the year releases the bolts, nothing else");
        assertTrue(ShelterAi.day(pr, ShelterAi.YEAR + 2).isEmpty(), "told once");
        assertTrue(ShelterAi.warning(200).contains("dose") || ShelterAi.warning(200).contains("all-clear"));
        assertTrue(ShelterAi.outside(200).startsWith("The dose is low") && ShelterAi.outside(200).contains("armed"), "the danger is the people (31st)");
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
        ShelterAi.unlock(DOOR);
        assertTrue(ShelterAi.bars(pr).get(0).startsWith("72 m3 of rubble") && ShelterAi.bars(pr).get(0).contains("6 runs"));
        pr.rubble = 0;
        assertTrue(ShelterAi.bars(pr).isEmpty());
    }
}
