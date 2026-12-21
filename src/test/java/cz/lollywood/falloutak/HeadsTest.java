package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 65, THE GROUP AS ONE ROW (`06` §7, RULED 11-29: *"groups are thre exactly so that every member can be resolved with one row"*):
 * a group's unnamed heads, their ids as workers, the activities, a head leaving the count, the old save's rows folded once.
 */
class HeadsTest {
    private static Population pop(int heads) {
        Population p = new Population();
        p.groupOrNew("Diggers").heads = heads;
        return p;
    }

    /** The lists a renamer moves ids in: a building's crew and a crew out. */
    private static java.util.function.BiConsumer<String, String> renamer(List<List<String>> lists) {
        return (old, neu) -> {
            for (List<String> l : lists)
                for (int i = l.size() - 1; i >= 0; i--) if (l.get(i).equals(old)) { if (neu.isEmpty()) l.remove(i); else l.set(i, neu); }
        };
    }

    @Test
    void aGroupsPeopleAreItsRowsAndItsCount() {
        Population p = pop(12);
        Population.Person named = new Population.Person();
        named.name = "Ota"; named.group = "Diggers";
        p.people.add(named);
        assertEquals(13, p.members("Diggers"), "12 in the count + one row of his own");
        assertEquals(13, p.total());
        assertEquals(1, p.membersOf("Diggers").size(), "membersOf: the rows only");
    }

    @Test
    void theHeadsIdsRoundTrip() {
        String id = Population.headId("Pond folk", 7);
        assertTrue(Population.isHead(id));
        assertEquals("Pond folk", Population.headGroup(id));
        assertEquals(7, Population.headIndex(id));
        assertFalse(Population.isHead("person:Ota"));
        assertFalse(Population.isHead("Ota"));
        assertEquals("one of Pond folk (#7)", Population.label(id));
    }

    @Test
    void theIdleAreTheCountLessTheBusyAndThoseInUse() {
        Population p = pop(10);
        p.group("Diggers").doing.put("Guarding", 3);
        Set<String> taken = new HashSet<>(List.of(Population.headId("Diggers", 1), Population.headId("Diggers", 2)));
        List<String> idle = p.idleHeads("Diggers", taken);
        assertEquals(5, idle.size(), "10 - 3 guarding - 2 at a building");
        assertFalse(idle.contains(Population.headId("Diggers", 1)));
        assertEquals(Population.headId("Diggers", 3), idle.get(0), "the lowest free ids");
        p.group("Diggers").doing.put("Guarding", 50);
        assertTrue(p.idleHeads("Diggers", taken).isEmpty(), "never below none");
        assertEquals(10, p.group("Diggers").busy(), "busy at most the count");
    }

    @Test
    void aHeadLeavingGivesHisIdToTheLast() {
        Population p = pop(4);
        List<String> crew = new ArrayList<>(List.of(Population.headId("Diggers", 2), Population.headId("Diggers", 4)));
        List<String> out = new ArrayList<>();
        assertTrue(p.removeHead(Population.headId("Diggers", 2), renamer(List.of(crew, out))));
        assertEquals(3, p.group("Diggers").heads);
        assertEquals(List.of(Population.headId("Diggers", 2)), crew, "#2 gone, #4 (the last) took his id");
        assertFalse(p.removeHead(Population.headId("Diggers", 9), renamer(List.of(crew, out))), "no such head");
        assertFalse(p.removeHead("person:Ota", renamer(List.of(crew, out))));
    }

    @Test
    void manyDeadLeaveHighestFirstSoTheLivingKeepAnId() {
        // a fight's dead: #1 and #2 of 3 die; the third, alive, ends as #1 in the crew
        Population p = pop(3);
        List<String> crew = new ArrayList<>(List.of(Population.headId("Diggers", 3)));   // #1 and #2 already off the crew list
        var r = renamer(List.of(crew));
        p.removeHead(Population.headId("Diggers", 2), r);
        p.removeHead(Population.headId("Diggers", 1), r);
        assertEquals(1, p.group("Diggers").heads);
        assertEquals(List.of(Population.headId("Diggers", 1)), crew);
    }

    @Test
    void fewerHeadsTakeFromTheActivities() {
        Population p = pop(3);
        p.group("Diggers").doing.put("Guarding", 3);
        p.removeHead(Population.headId("Diggers", 3), (a, b) -> { });
        assertEquals(2, p.group("Diggers").doing.get("Guarding"));
        p.removeHead(Population.headId("Diggers", 1), (a, b) -> { });
        p.removeHead(Population.headId("Diggers", 1), (a, b) -> { });
        assertTrue(p.group("Diggers").doing.isEmpty(), "an emptied activity leaves the map");
    }

    @Test
    void theOldSaveFoldsThePlainRowsOnceAndKeepsTheNamed() {
        Population p = new Population();
        p.groupOrNew("Diggers");
        String[][] rows = {{"Ann", "Idling", ""}, {"Bob", "production", ""}, {"Cyril", "Guarding", ""}, {"Dana", "Idling", "Knife"}};
        for (String[] r : rows) {
            Population.Person x = new Population.Person();
            x.name = r[0]; x.group = "Diggers"; x.activity = r[1]; x.weapon1 = r[2]; x.hp = 20; x.hpMax = 20;
            p.people.add(x);
        }
        Population.Person hurt = new Population.Person();
        hurt.name = "Eva"; hurt.group = "Diggers"; hurt.hp = 5; hurt.hpMax = 20;
        p.people.add(hurt);
        Population.Person cap = new Population.Person();
        cap.name = "Fero"; cap.captive = true;
        p.people.add(cap);
        List<String> buildingCrew = new ArrayList<>(List.of("person:Bob"));
        List<String> crewOut = new ArrayList<>();
        Map<String, String> moved = new LinkedHashMap<>();
        int n = p.foldHeads((old, neu) -> { moved.put(old, neu); renamer(List.of(buildingCrew, crewOut)).accept(old, neu); });
        assertEquals(3, n, "Ann, Bob, Cyril: nothing of their own");
        assertEquals(3, p.group("Diggers").heads);
        assertEquals(1, p.version);
        assertNotNull(p.person("Dana"), "his own knife: a row of his own");
        assertNotNull(p.person("Eva"), "wounded: followed");
        assertNotNull(p.person("Fero"), "a captive is no group's");
        assertEquals(List.of(Population.headId("Diggers", 2)), buildingCrew, "Bob's crew place moved to his head");
        assertEquals(1, p.group("Diggers").doing.get("Guarding"), "Cyril still guards");
        assertEquals(6, p.total(), "3 heads + Dana, Eva, Fero: nobody lost");
    }

    @Test
    void theCountWorksIntoThePool() {
        // 06 §2.1: 1 XP a member-hour of work; the heads at a building and those guarding, never the idle
        Population p = pop(10);
        p.group("Diggers").doing.put("Guarding", 2);
        p.group("Diggers").doing.put("Children", 3);
        Map<String, Double> got = p.work(8, Map.of("Diggers", 4));
        assertEquals(0, Population.workXp("Children"), "the children and the old eat, no work");
        double perHour = 4 * Population.workXp("production") + 2 * Population.workXp("Guarding");
        assertEquals(perHour * 8 * 8 / 24, got.get("Diggers"), 1e-9, "an 8-hour shift: the hours worked (TODO 73)");
        assertEquals(perHour * 8 * 8 / 24, p.group("Diggers").xp, 1e-9);
        assertTrue(pop(5).work(8, Map.of()).isEmpty(), "idle heads earn nothing");
    }

    @Test
    void theGuardingCountJoinsTheCaptivesWatch() {
        Population p = pop(10);
        p.group("Diggers").doing.put("Guarding", 4);
        Population.Person g = new Population.Person();
        g.name = "Ota"; g.group = "Diggers"; g.activity = Captives.GUARDING;
        p.people.add(g);
        Captives.Watch w = Captives.watch(p, x -> null);
        assertEquals(5, w.guards(), "a row and 4 of the count");
        assertEquals(1, Captives.watch(p.people, x -> null).guards(), "the rows alone as before");
    }

    @Test
    void theCrewsPickRowsThenHeads() {
        Population p = pop(3);
        Population.Person r = new Population.Person();
        r.name = "Ota"; r.group = "Diggers"; r.activity = "Idling";
        p.people.add(r);
        List<String> ids = Crews.idleIds(p, "Diggers", Set.of(Population.headId("Diggers", 1)));
        assertEquals(List.of("Ota", Population.headId("Diggers", 2), Population.headId("Diggers", 3)), ids);
    }
}
