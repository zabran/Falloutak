package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** TODO 120: the shelter year's events ({@link ShelterYear}; Lore `12-PROLOGUE` §5, the list ACCEPTED 32nd). */
class ShelterYearTest {
    /** The shelter with two groups and a store; its statblocks and characters the test's. */
    static final class Shelter implements ShelterYear.World {
        final Production pr = new Production();
        final Population pop = new Population();
        final Base base = new Base(null);
        final Map<String, Character> blocks = new HashMap<>();
        final List<Character> here = new ArrayList<>();
        final List<String> secrets = new ArrayList<>();
        boolean winter, holiday, digging;

        Shelter() {
            pr.shelter();
            pop.groupOrNew("Staff").heads = 40;
            pop.groupOrNew("Families").heads = 60;
            pr.people = 100;
            base.addUnits("Food", 3, 1, 200000);
            base.addUnits("Water", 3, 1, 10000);
            base.addUnits("Medicine", 3, 1, 100);
            for (String t : List.of("Wood", "Metal", "Chemicals", "Fuel", "Electronics")) base.addUnits(t, 1, 1, 500);
            base.addUnits("Metal", 2, 1, 50);
            base.addUnits("Chemicals", 2, 1, 50);
            base.addUnits("Medicine", 2, 1, 50);
            base.addUnits("Gear and tools", 2, 1, 10);
        }

        @Override public Production production() { return pr; }
        @Override public Population pop() { return pop; }
        @Override public Base base() { return base; }
        @Override public Character statblock(String group) { return blocks.get(group); }
        @Override public List<Character> here() { return here; }
        @Override public void die(String id) { pop.removeHead(id, (a, b) -> { }); }
        @Override public boolean winter() { return winter; }
        @Override public boolean holiday() { return holiday; }
        @Override public boolean digging() { return digging; }
        @Override public void secret(String s) { secrets.add(s); }
    }

    private static Character skilled(int points) { Character c = new Character(); java.util.Arrays.fill(c.points, points); return c; }

    private static ShelterYear.Open open(int n) { return ShelterYear.st.open.stream().filter(o -> o.n == n).findFirst().orElse(null); }

    @BeforeEach @AfterEach
    void fresh() { ShelterYear.st = new ShelterYear.State(); ShelterYear.file = null; }

    @Test
    void theDeckIsTheAcceptedFiftyAndEveryOpRuns() {
        assertEquals(50, ShelterYear.DECK.size());
        Set<Integer> dropped = Set.of(30, 31, 42);   // the 31st: the door events out
        for (ShelterYear.Event e : ShelterYear.DECK) {
            assertFalse(dropped.contains(e.n));
            assertTrue(e.skill.isEmpty() || Rules.skillIndex(e.skill) >= 0, e.name + ": " + e.skill);
            assertTrue(e.room.isEmpty() || e.room.equals("random") || Production.KINDS.containsKey(e.room), e.name + ": " + e.room);
            for (String c : e.cost) { String[] a = c.split(" "); assertTrue(Production.TYPES.containsKey(c.substring(0, c.length() - a[a.length - 1].length() - a[a.length - 2].length() - 2)), e.name + ": " + c); }
            Shelter w = new Shelter();
            w.here.add(new Character());
            ShelterYear.start(w, e, 100, new Random(e.n));
            for (List<String> ops : List.of(e.later, e.good)) ShelterYear.apply(w, ops, "", new Random(e.n));   // an unknown op throws
        }
    }

    @Test
    void theGraceKeepsTheFirstFortnightAndTheHardOnesUntilTheNinetiethDay() {
        Shelter w = new Shelter();
        for (ShelterYear.Event e : ShelterYear.DECK) {
            assertEquals(0, ShelterYear.weight(w, e, 14), e.name);
            if (e.tier.equals("M") && !e.when.equals("contact")) assertEquals(0, ShelterYear.weight(w, e, 44), e.name);
            if (e.tier.equals("H")) assertEquals(0, ShelterYear.weight(w, e, 89), e.name);
        }
        assertTrue(ShelterYear.weight(w, ShelterYear.event(4), 15) > 0);
        assertTrue(ShelterYear.weight(w, ShelterYear.event(27), 90) > 0);
        assertEquals(0, ShelterYear.weight(w, ShelterYear.event(11), 200), "nobody digs");
        w.digging = true;
        assertEquals(3, ShelterYear.weight(w, ShelterYear.event(11), 200), 1e-9);
        assertEquals(0, ShelterYear.weight(w, ShelterYear.event(40), 200), "food for the year");
    }

    @Test
    void preventionHalvesAndWinterDoubles() {
        Shelter w = new Shelter();
        ShelterYear.Event pump = ShelterYear.event(1), rats = ShelterYear.event(13), cold = ShelterYear.event(20);
        assertEquals(1.5, ShelterYear.weight(w, pump, 100), 1e-9, "the reactor kept at 80 %+");
        ShelterYear.room(w, "Reactor").condition = 60;
        assertEquals(3, ShelterYear.weight(w, pump, 100), 1e-9);
        assertEquals(4, ShelterYear.weight(w, rats, 100), 1e-9);
        w.pop.group("Staff").doing.put("Cleaning", 2);
        assertEquals(2, ShelterYear.weight(w, rats, 100), 1e-9, "a cleaning crew");
        ShelterYear.st.cat = true;
        assertEquals(1, ShelterYear.weight(w, rats, 100), 1e-9, "and the cat");
        ShelterYear.st.contact = 90;   // somebody came in
        assertEquals(5, ShelterYear.weight(w, cold, 100), 1e-9);
        w.winter = true;
        assertEquals(10, ShelterYear.weight(w, cold, 100), 1e-9);
        ShelterYear.st.last.put(20, 80L);
        assertEquals(0, ShelterYear.weight(w, cold, 100), "it rests 30 days");
        assertEquals(10, ShelterYear.weight(w, cold, 110), 1e-9);
    }

    @Test
    void aPlayerMeetsAnEventByHisSkillAndAHardOneTeachesOnce() {
        Shelter w = new Shelter();
        ShelterYear.st.day = 100;
        ShelterYear.start(w, ShelterYear.event(11), 100, new Random(3));   // the cave-in: Engineering 60, 50 Wood I
        ShelterYear.Open o = open(11);
        assertNotNull(o);
        Character green = skilled(0);
        assertTrue(ShelterYear.meet(w, o, green, "p", TryTest.at(100, 1)).get(0).startsWith("! It did not work"), "under 60 a roll");
        assertTrue(ShelterYear.meet(w, o, green, "p", TryTest.at(1)).get(0).startsWith("! it was just tried"), "tomorrow again");
        assertNotNull(open(11), "still open");
        w.base.addUnits("Wood", 1, 1, 50);   // what the failed try used
        Character c = skilled(100);
        double was = c.skill("Engineering");
        assertTrue(ShelterYear.meet(w, o, c, "p", new Random(1)).get(0).endsWith("met."));
        assertEquals(450, w.base.count("Wood", 1, 1), "the props");
        assertEquals(was + 1, c.skill("Engineering"), 1e-9);
        assertNull(open(11));
        ShelterYear.start(w, ShelterYear.event(11), 140, new Random(3));
        ShelterYear.meet(w, open(11), c, "p", new Random(1));
        assertEquals(was + 1, c.skill("Engineering"), 1e-9, "once a kind of event");
        assertEquals(60 + 200, ShelterYear.xp(ShelterYear.event(11)));
        assertEquals(40 + 50, ShelterYear.xp(ShelterYear.event(4)));
        w.base.takeUnits("Wood", 1, 1, 400);
        ShelterYear.start(w, ShelterYear.event(11), 180, new Random(3));
        assertTrue(ShelterYear.meet(w, open(11), c, "p", new Random(1)).get(0).contains("lacks"), "no wood, no props");
    }

    @Test
    void unmetTheCrewTriesTheDayAfterElseItsWorseEndComesAgain() {
        Shelter w = new Shelter();
        ShelterYear.start(w, ShelterYear.event(13), 100, new Random(3));   // rats: Survival 40, a week
        int food = w.base.count("Food", 3, 1);
        assertEquals(199000, food, "half a per cent");
        for (int d = 101; d <= 107; d++) ShelterYear.day(w, d, new Random(5) { @Override public double nextDouble() { return 0.99; } });
        assertTrue(w.base.count("Food", 3, 1) < food, "a week on, more");
        assertNotNull(open(13));
        w.blocks.put("Staff", skilled(100));
        List<String> l = ShelterYear.day(w, 108, new Random(5) { @Override public double nextDouble() { return 0.99; } });
        assertNull(open(13), "the staff's traps");
        assertTrue(l.stream().anyMatch(s -> s.contains("Staff met it")), l.toString());
    }

    @Test
    void aHeartAttackKillsOnceAndAColdBurnsOut() {   // the first simulated year emptied the shelter by one heart attack
        Shelter w = new Shelter();
        Random quiet = new Random(5) { @Override public double nextDouble() { return 0.99; } };
        ShelterYear.start(w, ShelterYear.event(27), 100, quiet);
        ShelterYear.start(w, ShelterYear.event(20), 100, quiet);
        for (int d = 101; d < 130; d++) ShelterYear.day(w, d, quiet);
        assertEquals(99, w.pop.total());
        assertTrue(ShelterYear.st.open.isEmpty());
    }

    @Test
    void theIllLeaveTheirWorkAndComeBack() {
        Shelter w = new Shelter();
        Production.Building kitchen = ShelterYear.room(w, "Kitchen");
        for (int i = 1; i <= 40; i++) kitchen.crew.add(Population.headId("Staff", i));   // every one of the staff at work
        w.pop.group("Families").heads = 0;
        ShelterYear.st.day = 50;
        ShelterYear.apply(w, List.of("sick 3 5"), "", new Random(1));
        assertEquals(3, w.pop.group("Staff").doing.get("sick"));
        assertEquals(37, kitchen.crew.size(), "out of the kitchen's crew");
        ShelterYear.day(w, 55, new Random(1) { @Override public double nextDouble() { return 0.99; } });
        assertNull(w.pop.group("Staff").doing.get("sick"), "well again");
    }

    @Test
    void aBirthADeathTheDarkAndARepairThatHolds() {
        Shelter w = new Shelter();
        ShelterYear.apply(w, List.of("birth"), "", new Random(1));
        assertEquals(101, w.pop.total());
        ShelterYear.apply(w, List.of("die"), "", new Random(1));
        assertEquals(100, w.pop.total());
        assertTrue(w.pop.group("Staff").moodLines.stream().anyMatch(l -> l.reason.contains("death") || l.reason.contains("died")));
        Production.Building r = ShelterYear.room(w, "Workshop");
        assertEquals(1, Production.efficiency(r), 1e-9);
        ShelterYear.st.day = 40;
        ShelterYear.apply(w, List.of("dark", "hold"), r.id, new Random(1));
        assertEquals(0.5, Production.efficiency(r), 1e-9);
        assertEquals(0.5, ShelterYear.wear(r), 1e-9);
        ShelterYear.day(w, 71, new Random(1) { @Override public double nextDouble() { return 0.99; } });
        assertEquals(1, ShelterYear.wear(r), 1e-9, "a month");
    }

    @Test
    void theProloguesEndLeavesNobodySickAndNoRoomDark() {
        Shelter w = new Shelter();
        ShelterYear.st.day = 50;
        Production.Building r = ShelterYear.room(w, "Workshop");
        ShelterYear.apply(w, List.of("dark", "sick 4 30", "codes"), r.id, new Random(1));
        ShelterYear.start(w, ShelterYear.event(13), 50, new Random(1));
        ShelterYear.reset(w);
        assertEquals(1, Production.efficiency(r), 1e-9);
        assertTrue(w.pop.groups.stream().noneMatch(g -> g.doing.containsKey("sick")));
        assertTrue(ShelterYear.st.open.isEmpty() && ShelterYear.st.off.isEmpty());
        assertTrue(ShelterYear.st.codes, "the found codes stay found");
    }

    @Test
    void whoCaughtWhatIsTheGmsAlone() {
        Shelter w = new Shelter();
        w.here.add(new Character());
        List<String> l = ShelterYear.start(w, ShelterYear.event(20), 60, new Random(1));
        assertTrue(l.stream().noneMatch(s -> s.contains("Common cold")), l.toString());
        assertTrue(w.secrets.get(0).contains("Common cold"));
    }

    @Test
    void theFeastDaysAreKept() {
        Shelter w = new Shelter();
        w.holiday = true;
        assertTrue(ShelterYear.day(w, 224, new Random(1)).get(0).startsWith("* A holiday"));
        assertTrue(ShelterYear.HOLIDAYS.contains(224), "Christmas Eve, day D in May");
    }

    /** The 31st: *"They should survive inside for at least a year."* A shelter whose crews meet nothing, no player helping, 60 years of it. */
    @Test
    void aCarelessShelterLastsItsYearAndTheEventsComeAboutOnceAMonth() {
        double events = 0, heads = 0, food = 0;
        int runs = 60;
        for (int r = 0; r < runs; r++) {
            fresh();
            Shelter w = new Shelter();
            Random rnd = new Random(r);
            for (int d = 1; d <= 365; d++) {
                int n = 0;
                w.holiday = ShelterYear.HOLIDAYS.contains(d);
                for (String s : ShelterYear.day(w, d, rnd)) if (s.startsWith("* ") && !s.contains(", unmet:")) n++;
                events += n;
            }
            heads += w.pop.total();
            food += w.base.count("Food", 3, 1);
            assertTrue(w.pop.total() > 60, "run " + r + ": " + w.pop.total() + " left of 100");
            assertTrue(ShelterYear.room(w, "Reactor").condition >= 0);
        }
        System.out.printf("YEAR events %.1f, heads left %.1f of 100, food left %.0f of 200000%n", events / runs, heads / runs, food / runs);
        assertEquals(15, events / runs, 3, "a month's one, the feast days beside");
    }

    @Test
    void aColdNeedsSomebodyFromOutsideAndDysenterySomebodyIllWithIt() {   // the 187th
        Shelter w = new Shelter();
        ShelterYear.Event cold = ShelterYear.event(20), flu = ShelterYear.event(21);
        assertTrue(ShelterYear.weight(w, cold, 20) > 0 && ShelterYear.weight(w, flu, 20) > 0, "brought in on day D");
        assertEquals(0, ShelterYear.weight(w, cold, 47), "the shelter is sealed: nobody left to catch it from");
        ShelterYear.st.day = 200;
        ShelterYear.contact();
        assertTrue(ShelterYear.weight(w, cold, 210) > 0 && ShelterYear.weight(w, cold, 246) == 0, "a newcomer's");
        Character c = new Character(), d = new Character();
        w.here.addAll(List.of(c, d));
        ShelterYear.apply(w, List.of("expose Dysentery 100"), "", new Random(1));
        assertTrue(w.secrets.stream().allMatch(s -> s.contains("Food poisoning")), w.secrets.toString());
        Diseases.infect(c, Diseases.ALL.get("Dysentery"), new Random(1));
        w.secrets.clear();
        ShelterYear.apply(w, List.of("expose Dysentery 100"), "", new Random(1));
        assertTrue(w.secrets.stream().allMatch(s -> s.contains("Dysentery")), w.secrets.toString());
    }

    @Test
    void anIllnessAsksTheGroupsResistance() {   // the 187th
        int[] off = new int[2];
        for (int k = 0; k < 2; k++) for (int r = 0; r < 60; r++) {
            fresh();
            Shelter w = new Shelter();
            Character b = new Character();
            b.base[Rules.E] = k == 0 ? 5 : 10;
            for (String g : List.of("Staff", "Families")) w.blocks.put(g, b);
            ShelterYear.apply(w, List.of("catch 10 7"), "", new Random(r));
            off[k] += ShelterYear.st.off.stream().mapToInt(o -> o.heads).sum();
        }
        assertEquals(600, off[0], 30, "an average body: the event's own count");
        assertTrue(off[1] < 0.8 * off[0], off[1] + " of " + off[0]);
    }
}
