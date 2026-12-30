package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The 255th: a vote by the shelter's own system, what comes of a failure, steps that appear and steps with a term. A made-up well. */
class ElectionTest extends MockGame {
    static final String WELL = """
            {"quests": [{"key": "well", "level": 1, "name": "The well", "starts": "Water.", "stages": [
              {"id": "dig", "side": "The well", "name": "Dig", "size": 1, "text": "t", "done": "Water.", "ways": [
                {"kind": "deal", "skill": "Crafting", "need": 50, "button": "Dig", "text": "x", "fail": {"passes": ["+fell"], "says": "It fell in.", "rep": {"raiders:pond": -5}, "speech": [{"who": "The well", "says": "Ouch."}]}}]},
              {"id": "man", "side": "The well", "only": "+fell", "within": 3, "name": "A man in it", "size": 1, "text": "He shouts.", "done": "He is out.", "late": {"passes": ["+dead"], "says": "He shouts no more."}, "ways": [
                {"kind": "deal", "button": "Pull him out", "text": "x"}]},
              {"id": "vote", "side": "The village", "after": ["dig"], "name": "Whose well", "size": 1, "text": "t", "done": "Settled.", "ways": [
                {"kind": "deal", "button": "Stand", "text": "x", "passes": ["+won"], "vote": {"voters": {"east": 300, "west": 200, "north": 100}, "as": {"east": "raiders:pond"},
                  "rivals": [{"name": "Old Jan", "talk": 40, "likes": {"west": 30}}, {"name": "The smith", "talk": 30, "likes": {"north": 40}}]},
                  "fail": {"closes": true, "passes": ["+lost"], "says": "Not you."}}]}],
             "end": {"size": 1, "text": "e"}}]}""";

    private Speech.Later was;

    @BeforeEach
    void setUp() throws Exception {
        was = Speech.later;
        Speech.later = (t, r) -> r.run();
        Path dir = Files.createTempDirectory("well");
        Files.writeString(dir.resolve("quests.json"), WELL);
        Quests.load(dir);
        Diplomacy.st = new Diplomacy.State();
    }

    @AfterEach
    void after() { Speech.later = was; Quests.defs.clear(); Quests.kept.clear(); Quests.file = null; Quests.defsFile = null; }

    private Character with(PlayerMock p, String skill, int to) {
        Character c = plugin.character(p);
        int i = Rules.skillIndex(skill);
        c.points[i] = 0;
        c.points[i] = (int) Math.round(to - c.skill(skill));
        while (Math.round(c.skill(skill)) > to) c.points[i]--;
        while (Math.round(c.skill(skill)) < to) c.points[i]++;
        return c;
    }

    @Test
    void aFailureHasItsOwnConsequenceAndAStepThatWaitsComesTooLate() {
        PlayerMock p = player();
        Character c = with(p, "Crafting", 10);
        Quests.Def d = Quests.defs.get("well");
        assertEquals(List.of(), Affairs.errors(d));
        Quests.Kept k = Quests.take(p, c, d);
        assertEquals(List.of("dig"), Quests.open(k, d).stream().map(s -> s.id).toList(), "nobody has fallen in");
        int rep = Reputation.of("raiders:pond");
        Quests.page(plugin, p, k);
        click("Dig");
        assertTrue(page().text().contains("“Ouch.”"), "what went wrong is heard: " + page().text());
        assertEquals(rep - 5, Reputation.of("raiders:pond"));
        assertEquals(List.of("dig", "man"), Quests.open(k, d).stream().map(s -> s.id).toList(), "a new step");
        assertEquals(3, Affairs.daysLeft(k, d.stages.get(1)));
        c.clock += 48;
        Affairs.day();
        assertEquals(1, Affairs.daysLeft(k, d.stages.get(1)));
        assertFalse(k.passed.containsKey("+dead"));
        c.clock += 24;
        Affairs.day();
        assertTrue(k.passed.containsKey("+dead") && k.passed.get("man").equals("too late"), String.valueOf(k.passed));
        assertTrue(k.log.toString().contains("He shouts no more.") && !k.log.toString().contains("He is out."), "never the good end as well: " + k.log);
        d.stages.get(1).late = null;
        assertTrue(Affairs.errors(d).toString().contains("a term and what comes after it"));
    }

    @Test
    void thePeoplesVoteAsTheShelterDid() {
        PlayerMock p = player();
        Character c = with(p, "Rhetorics", 45);
        Quests.Def d = Quests.defs.get("well");
        Quests.Way w = d.stages.get(2).ways.get(0);
        Reputation.values.put("raiders:pond", 0);
        List<String> out = new ArrayList<>();
        assertEquals(c.name + " 300, Old Jan 200, The smith 100", Election.poll(w.vote, c), "each people as one, for whom it finds the better");
        assertEquals("Old Jan", Election.winner(w.vote, with(p, "Rhetorics", 20), out), "nobody knows him: east goes to Old Jan");
        out.clear();
        c = with(p, "Rhetorics", 45);
        assertEquals(c.name, Election.winner(w.vote, c, out), "300 of 600 is no majority: again between the two strongest");
        assertEquals(2, out.size());
        Reputation.values.put("raiders:pond", -30);
        assertEquals("Old Jan", Election.winner(w.vote, c, new ArrayList<>()), "they hate you: 45 less 30");
        Quests.Kept k = Quests.take(p, c, d);
        k.passed.put("dig", "x");
        assertTrue(Affairs.deal(k, d.stages.get(2), w, c).startsWith("! The votes: Old Jan 500"));
        assertTrue(k.passed.containsKey("+lost") && !k.passed.containsKey("+won"));
        assertTrue(k.log.toString().contains("Not you.") && !k.log.toString().contains("Settled."), k.log.toString());
        w.fail = null;
        assertTrue(Affairs.errors(d).toString().contains("a vote wants somebody else"));
    }
}
