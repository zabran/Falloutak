package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/** TODO 119: the shelter's network and its accounts, the year and the caved way in ({@link ShelterAi}; Lore `12-PROLOGUE` §4; the 191st, 192nd). */
class ShelterAiTest {
    static final String AUDITOR = "auditor", COMMUNICATION = "communication", LEADERSHIP = "leadership", MAINTENANCE = "maintenance";
    final Random rnd = new Random(7);

    @BeforeEach @AfterEach
    void fresh() {
        ShelterAi.st = new ShelterAi.State();
        ShelterAi.file = null;
        ShelterAi.doors.clear();
        ShelterYear.st = new ShelterYear.State();
        ShelterYear.file = null;
    }

    /** The shelter on day D: its doors locked, its stairwell caved in. */
    private static Production shelter() {
        Production pr = DiggingTest.shelter();
        pr.rubble = Production.DIG.way;
        pr.lockDoors(true);
        return pr;
    }

    private static Set<String> locked(Production pr) { return pr.spaces.stream().filter(s -> !s.locked.isEmpty()).map(s -> s.id).collect(Collectors.toSet()); }

    // ------------------------------------------------------------------ the accounts
    @Test
    void theFirstTryOfTheVeryFirstDay() {
        assertEquals(0, ShelterAi.tried(AUDITOR, 0), "nobody has tried yet");
        ShelterAi.password(AUDITOR, rnd);
        assertFalse(ShelterAi.login(AUDITOR, "nonsense", 0, false, 0, rnd).isEmpty());
        assertEquals(1, ShelterAi.tried(AUDITOR, 0));
        assertEquals(0, ShelterAi.tried(AUDITOR, 1), "a new day");
    }

    @Test
    void fiveAccountsInTheOrderOfTheirRights() {   // the 192nd, his list
        assertEquals(List.of("test", AUDITOR, COMMUNICATION, LEADERSHIP, MAINTENANCE), ShelterAi.ACCOUNTS.stream().map(ShelterAi.Account::key).toList());
        assertTrue(ShelterAi.in("test"), "no password");
        for (String a : List.of(AUDITOR, COMMUNICATION, LEADERSHIP, MAINTENANCE)) assertFalse(ShelterAi.in(a));
        Production pr = shelter();
        assertEquals(List.of(), ShelterAi.opens(pr, "test"));
        assertEquals(List.of(), ShelterAi.opens(pr, AUDITOR), "a read-only account");
        assertEquals(Set.of("parts", "storeroom"), ShelterAi.opens(pr, COMMUNICATION).stream().map(s -> s.id).collect(Collectors.toSet()), "some of the doors");
        assertEquals(locked(pr), ShelterAi.opens(pr, LEADERSHIP).stream().map(s -> s.id).collect(Collectors.toSet()), "all of them");
    }

    @Test
    void onDayDOnlyWhatNobodyLivesOnIsLocked() {   // the 191st: *"If food stores are locked and we cannot unlock them, everybody dies"*
        Production pr = shelter();
        assertEquals(Set.of("parts", "storeroom", "guard", "lab", "grow"), locked(pr));
        for (Production.Building b : pr.buildings) assertTrue(pr.space(b.space).locked.isEmpty(), b.name + " stands behind a locked door");
        assertTrue(pr.spacesFor("Common room", 1, 0).stream().allMatch(s -> s.locked.isEmpty()));
        assertTrue(pr.spaceRefusal("Common room", 1, pr.space("lab"), 0).contains("is locked"));
        Production.Recipe dig = Production.RECIPES.get(Production.DIG_ID);
        assertNull(pr.startAt("Base", dig, 1, 1, DiggingTest.crew(), "lab", ""));
        assertEquals("! The unfinished laboratory is locked", pr.refused);
        double free = pr.freeFloor();
        pr.lockDoors(false);
        assertEquals(free + 64 + 80 + 80 + 231, pr.freeFloor(), 1e-9, "their floor");
    }

    // ------------------------------------------------------------------ the passwords
    @Test
    void thePasswordsAreRealOnesAndNeverChange() {
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 200; i++) {
            ShelterAi.st = new ShelterAi.State();
            for (String a : List.of(AUDITOR, COMMUNICATION, LEADERSHIP)) {
                String pw = ShelterAi.password(a, rnd);
                assertTrue(pw.length() >= 12 && pw.matches(".*[A-Z].*") && pw.matches(".*[^A-Za-z0-9].*"), a + " " + pw);
                assertEquals(pw, ShelterAi.password(a, new Random(i)), "the same ever after");
                assertTrue(seen.add(pw) || a.equals(LEADERSHIP), "drawn anew each game");
            }
        }
        assertEquals("", ShelterAi.password("test", rnd));
        assertEquals("", ShelterAi.password(MAINTENANCE, rnd), "a key");
    }

    @Test
    void withComputerScience50OneSeesWhichCharactersWereRight() {
        ShelterAi.password(AUDITOR, rnd);
        ShelterAi.st.passwords.put(AUDITOR, "Baryk!Klara2018");
        assertEquals("Wrong password.", ShelterAi.login(AUDITOR, "Baryk?Klara2017", 49, false, 1, rnd));
        assertEquals("Wrong password. Baryk?Klara2017 → Baryk_Klara201_ (as long as the right one)", ShelterAi.login(AUDITOR, "Baryk?Klara2017", 50, false, 1, rnd));
        assertEquals("Wrong password. baryk → _aryk (the right one is longer)", ShelterAi.login(AUDITOR, "baryk", 50, false, 1, rnd), "big and small letters matter");
        assertTrue(ShelterAi.right("Baryk!Klara2018", "Baryk!Klara2018!").endsWith("(the right one is shorter)"));
        assertEquals(3, ShelterAi.st.tries.get(AUDITOR).size(), "what was typed stays");
    }

    @Test
    void anAccountTakesFiveWrongOnesADay() {
        for (int i = 0; i < ShelterAi.TRIES; i++) assertTrue(ShelterAi.login(LEADERSHIP, "x" + i, 0, false, 1, rnd).startsWith("Wrong"));
        assertTrue(ShelterAi.login(LEADERSHIP, "y", 0, false, 1, rnd).startsWith("! the account takes no more"));
        assertTrue(ShelterAi.login(LEADERSHIP, "y", 0, true, 1, rnd).startsWith("Wrong"), "Power User: twice as many");
        assertTrue(ShelterAi.login(AUDITOR, "y", 0, false, 1, rnd).startsWith("Wrong"), "each account its own");
        assertEquals("", ShelterAi.login(LEADERSHIP, ShelterAi.password(LEADERSHIP, rnd), 0, false, 2, rnd), "the next day");
        assertTrue(ShelterAi.in(LEADERSHIP));
    }

    @Test
    void theAuditorsIsWrittenDownTheDutyOfficersLockedAway() {
        assertEquals("", ShelterAi.search("a", ShelterAi.SEARCH, 1, rnd));
        assertTrue(ShelterAi.has(AUDITOR));
        assertEquals(ShelterAi.ONCE, ShelterAi.cabinet("a", 200, false, 1, rnd));
        assertEquals("", ShelterAi.cabinet("b", ShelterAi.PICK, false, 1, rnd), "a cylinder lock, Sneak 75 (09e §2)");
        assertTrue(ShelterAi.has(COMMUNICATION));
        ShelterAi.st = new ShelterAi.State();
        assertEquals("", ShelterAi.cabinet("b", ShelterAi.FORCE, true, 1, rnd), "or forced, Crafting 50");
        int won = 0;
        for (int i = 0; i < 4000; i++) { ShelterAi.st = new ShelterAi.State(); if (ShelterAi.search("a", 20, 1, rnd).isEmpty()) won++; }
        assertEquals(0.5, won / 4000.0, 0.03, "below the need a roll at score ÷ need (11-29)");
        ShelterAi.st = new ShelterAi.State();
        ShelterYear.st.codes = true;
        assertTrue(ShelterAi.has(AUDITOR), "event #46: the manuals' last page");
        assertFalse(ShelterAi.has(COMMUNICATION));
    }

    @Test
    void theLeadershipsIsOnlyHintedAtAndTheHintsAreEnough() {
        for (int g = 0; g < 100; g++) {
            ShelterAi.st = new ShelterAi.State();
            String pw = ShelterAi.password(LEADERSHIP, rnd);
            List<String> m = ShelterAi.mail();
            assertTrue(m.stream().noneMatch(x -> x.contains(pw)), "never the password itself");
            // what a reader makes of it: the dog, the daughter, her age at the opening; a sign somewhere
            String dog = m.get(0).replaceAll(".*vet: (\\w+) is due.*", "$1"), girl = m.get(2).replaceAll(".*sister: (\\w+) gave.*", "$1");
            int year = ShelterAi.OPENED - Integer.parseInt(m.get(2).replaceAll(".*opening\\. (\\d+) years old.*", "$1"));
            int tried = 0;
            boolean in = false;
            for (char c : ShelterAi.SIGNS.toCharArray()) for (String t : List.of(dog + c + girl + year, dog + girl + c + year, dog + girl + year + c)) if (!in) { tried++; in = t.equals(pw); }
            assertTrue(in, pw);
            assertTrue(tried <= 27, "at most six days of blind trying");
        }
    }

    // ------------------------------------------------------------------ the maintenance account
    @Test
    void theMaintenanceAccountIsHackedAndUnblocked() {
        assertTrue(ShelterAi.login(MAINTENANCE, "x", 200, false, 1, rnd).startsWith("! it asks for a key"));
        assertTrue(ShelterAi.maintenance().startsWith("! the account is blocked"));
        ShelterAi.st.unblocked = true;
        assertTrue(ShelterAi.maintenance().startsWith("! it asks for a key"));
        assertTrue(ShelterAi.measure("a", 200, true, 1).startsWith("! look the machine over"));
        assertTrue(ShelterAi.write("a", 200, false, 1).startsWith("! look the machine over"));
        assertTrue(ShelterAi.older("a", 200, 1, rnd).startsWith("! look the machine over"));
        assertEquals("", ShelterAi.look("a", ShelterAi.LOOK, 1, rnd));
        assertTrue(ShelterAi.machine().contains("version 2.1") && ShelterAi.machine().contains("2.0"));
        for (int day = 2; day <= 5; day++) assertTrue(ShelterAi.measure("a", 60, true, day).contains((day - 1) * 20 + " %"));
        assertEquals("", ShelterAi.measure("b", 60, true, 5), "two people, a day less");
        assertTrue(ShelterAi.hacked());
        assertEquals("", ShelterAi.maintenance());
        assertTrue(ShelterAi.in(MAINTENANCE));
    }

    @Test
    void theHackIsForOneVersion() {
        ShelterAi.st.known = true;
        assertTrue(ShelterAi.write("a", 99, false, 1).startsWith("! it takes Computer Science 100"), "a plain gate, as production's (11-29)");
        assertTrue(ShelterAi.write("a", 100, false, 1).contains("10 % done"));
        assertEquals("", ShelterAi.older("b", ShelterAi.SEARCH, 1, rnd));
        assertTrue(ShelterAi.write("c", 60, false, 1).contains("30 % done"), "somebody's for 2.0 to start from");
        assertTrue(ShelterAi.write("c", 60, true, 2).contains("70 % done"), "Power User: half the time");
        assertEquals("", ShelterAi.write("c", 120, false, 3));
        assertTrue(ShelterAi.measure("d", 29, true, 3).startsWith("! you have the key"));
        ShelterAi.st.written = 0;
        assertTrue(ShelterAi.measure("d", 29, true, 3).startsWith("! it takes at least Engineering 30"));
        assertTrue(ShelterAi.measure("d", 60, false, 3).contains("the workshop's instruments"));
    }

    // ------------------------------------------------------------------ what follows
    @Test
    void theRadioIsOperatedByTheCommunicationAccount() {
        Production pr = shelter();
        Production.Building set = pr.buildings.stream().filter(b -> b.kind.equals("Radio station")).findFirst().orElseThrow();
        assertEquals(0, set.condition, "it stands broken on day D");
        set.condition = 100;
        assertEquals(0, pr.radioKm());
        assertEquals(0, ShelterYear.weight(world(pr), ShelterYear.event(39), 100), "no voice without it");
        ShelterAi.st.in.add(COMMUNICATION);
        assertTrue(pr.radioKm() > 0);
        assertTrue(ShelterYear.weight(world(pr), ShelterYear.event(39), 100) > 0);
        ShelterAi.reset();
        pr.prologue = false;
        assertTrue(pr.radioKm() > 0, "outside the prologue the set is only a set");
    }

    private static ShelterYearTest.Shelter world(Production pr) {
        ShelterYearTest.Shelter w = new ShelterYearTest.Shelter();
        w.pr.prologue = pr.prologue;
        for (Production.Building b : w.pr.buildings) if (b.kind.equals("Radio station")) b.condition = 100;
        return w;
    }

    @Test
    void onlyTheMaintenanceAccountServicesTheReactorAndTheAir() {
        ShelterYearTest.Shelter w = new ShelterYearTest.Shelter();
        ShelterYear.Event air = ShelterYear.event(3), water = ShelterYear.event(2);
        double k = ShelterYear.weight(w, air, 100), need = ShelterYear.need(air);
        ShelterAi.st.in.addAll(List.of(AUDITOR, COMMUNICATION, LEADERSHIP));
        assertEquals(need, ShelterYear.need(air), "never the critical systems");
        ShelterAi.st.in.add(MAINTENANCE);
        assertEquals(k / 2, ShelterYear.weight(w, air, 100), 1e-9);
        assertEquals(need - 10, ShelterYear.need(air), 1e-9);
        assertEquals(water.need, ShelterYear.need(water), "the water has no computer of its own");
        assertEquals(0, ShelterYear.need(ShelterYear.event(52)), "an event without a check has none");
    }

    @Test
    void theYearRunsOutAndUntilThenItOnlySpooksThem() {
        Production pr = shelter();
        for (long d = 1; d <= ShelterAi.YEAR; d++) assertTrue(ShelterAi.day(pr, d).isEmpty(), "the door is shut: it says nothing");
        ShelterAi.st.bolts = true;
        int said = 0;
        for (long d = 1; d <= ShelterAi.YEAR; d++) for (String s : ShelterAi.day(pr, d)) { said++; assertTrue(s.startsWith("* ŘÁD over the speakers: "), s); }
        assertEquals(52, said, "once a week");
        ShelterAi.st.quiet = true;
        assertTrue(ShelterAi.day(pr, 7).isEmpty(), "the speakers are off");
        ShelterAi.reset();
        assertEquals(1, ShelterAi.day(pr, ShelterAi.YEAR + 1).size());
        assertTrue(ShelterAi.st.bolts, "the regulation lets go of the outer door by itself");
        assertTrue(ShelterAi.day(pr, ShelterAi.YEAR + 2).isEmpty(), "told once");
        for (long d = 1; d < 400; d += 7) assertFalse(ShelterAi.warning(d).matches("(?i).*(camera|measured|meter).*"), "it has no eyes outside (the EMP, the rock)");
    }

    @Test
    void moreThanHalfOfThePlayersOpenIt() {
        assertEquals(List.of(1, 1, 2, 2, 3, 3), java.util.stream.IntStream.rangeClosed(0, 5).map(ShelterAi::needed).boxed().toList());
    }

    @Test
    void theBuildsOwnDoorsStayShut() {
        Production pr = shelter();
        ShelterAi.doors("{\"worlds\": [\"w\", \"w2\"], \"doors\": [{\"space\": \"parts\", \"at\": [[1, 2, 3], [1, 3, 3]]}, {\"space\": \"way\", \"at\": [[9, 9, 9]]}]}");
        assertEquals(6, ShelterAi.doors.size());
        assertTrue(ShelterAi.shut(pr, "w2", 1, 3, 3).contains("The spare parts room"));
        assertNull(ShelterAi.shut(pr, "w", 1, 2, 4));
        assertNull(ShelterAi.shut(pr, "elsewhere", 1, 2, 3));
        assertTrue(ShelterAi.shut(pr, "w", 9, 9, 9).contains("bolts"));
        ShelterAi.st.bolts = true;
        assertNull(ShelterAi.shut(pr, "w", 9, 9, 9));
        pr.space("parts").locked = "";
        assertNull(ShelterAi.shut(pr, "w", 1, 2, 3));
        pr.lockDoors(true);
        pr.prologue = false;
        assertNull(ShelterAi.shut(pr, "w", 1, 2, 3));
    }

    // ------------------------------------------------------------------ the way in
    @Test
    void theWayInIsSixRunsOfDiggingAndEndsWithTheRubble() {
        Production pr = shelter();
        Production.Recipe r = Production.RECIPES.get(Production.WAY_ID);
        assertEquals(72, pr.rubble);
        assertEquals(72, r.hours, "12 m3 at 4 work-hours, half as long again with no props (the 281st)");
        assertTrue(pr.siteRecipes("Base").contains(r));
        Base base = DiggingTest.stocked(r, 6);
        ProductionTest.Crew wf = DiggingTest.crew();
        assertNull(pr.startAt("Base", r, 0, 1, wf), "the rubble lies behind the outer door");
        assertTrue(pr.refused.contains("its bolts are shut"), pr.refused);
        ShelterAi.st.bolts = true;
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
        ShelterAi.st.bolts = true;
        Production.Building site = w.pr.startAt("Base", Production.RECIPES.get(Production.WAY_ID), 1, 1, DiggingTest.crew());
        site.job.work = 30;
        assertFalse(w.pr.caveIn().isEmpty());
        assertEquals(0, site.job.work);
    }

    @Test
    void whatKeepsThemIn() {
        Production pr = shelter();
        assertEquals(2, ShelterAi.bars(pr).size());
        ShelterAi.st.bolts = true;
        assertTrue(ShelterAi.bars(pr).get(0).startsWith("72 m3 of rubble") && ShelterAi.bars(pr).get(0).contains("6 runs"));
        pr.rubble = 0;
        assertTrue(ShelterAi.bars(pr).isEmpty());
    }
}
