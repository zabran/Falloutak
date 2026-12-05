package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The quest system's errands (Marek 12-04 (11): *"some quest system, with notes for players (in what has happened and what they can
 * logically do) + the game (or manualy GM through menu) reacting to resolving parts in the quest"*; *"some way for them to give the
 * medicine/vaccines ... and add how to track these things"*): given by the GM, in the party's journal; a check, a delivery in person
 * counted part by part, a fight won, a place reached; the GM's call for the rest, his lines in the journal, a stage taken back; done,
 * the giver's reputation.
 */
class QuestJournalTest extends MockGame {

    @AfterEach
    void clean() {
        Quests.defs.clear(); Quests.foes.clear(); Quests.kept.clear(); Quests.file = null; Quests.defsFile = null;
        plugin.gang.gates.clear(); plugin.gang.people.clear(); plugin.gang.worlds.clear(); Travel.scene.clear(); Travel.feuds.clear();
    }

    /** The made-up errand (the real ones only in the server's private quests.json); its place in the test world. */
    Quests.Def withErrand() throws Exception {
        Path dir = Files.createTempDirectory("errands");
        try (var in = QuestJournalTest.class.getResourceAsStream("/gang-errands-test.json")) { Files.copy(in, dir.resolve("quests.json")); }
        Quests.load(dir);
        Quests.Def d = Quests.defs.get("test-errand");
        d.stages.get(3).ways.get(0).world = world.getName();
        return d;
    }

    private void medicine(PlayerMock a, int n) { Items.give(a, Items.storeId("Medicine", 2, 1, "Bandage"), n); }

    @Test
    void theGmGivesItAndItIsInTheJournalWithWhatHappenedAndWhatToDo() throws Exception {
        withErrand();
        PlayerMock g = player();
        PlayerMock a = player(0.5, 0.5, false);
        Menus.gm(g);
        Ui.Page hq = click("Hidden quests (0 found)");
        assertTrue(hq.text().contains("The leaking pipe (a test): 4 stages"), hq.text());
        assertTrue(hq.text().contains("+20"), "its reward shown to the GM");
        click("Give 'The leaking pipe (a test)' to " + a.getName());
        assertEquals(1, Quests.kept.size());
        assertTrue(Quests.errands(Gang.KEY).isEmpty(), "one at a time on the server");
        Ui.Btn qb = Quests.buttons(plugin, a).stream().filter(b -> b.label().startsWith("Quest: ")).findFirst().orElseThrow();
        assertEquals("Quest: The leaking pipe (a test) (The leak)", qb.label());
        Quests.page(plugin, a, Quests.kept.get(0));
        Ui.Page j = page();
        assertTrue(j.text().contains("What has happened:"), j.text());
        assertTrue(j.text().contains("asked you: The leaking pipe (a test)."), j.text());
        assertTrue(j.text().contains("What you can do now (The leak): A pipe leaks somewhere in their cellars."), j.text());
        assertNotNull(j.button("Look for the leak (Engineering 40)"));
        assertNull(j.button("GM: this stage done"), "not for a player");
    }

    @Test
    void aCheckThenDeliveriesInPersonCountedThenAFightWonThenThePlaceThenTheirReputation() throws Exception {
        Quests.Def d = withErrand();
        PlayerMock a = player();
        Character c = plugin.character(a);
        Quests.Kept k = Quests.take(a, c, d);
        int ei = Rules.skillIndex("Engineering");
        c.points[ei] += 300;
        long xp0 = c.xp;
        assertEquals("You found the leak.", Quests.attempt(k, d.stages.get(0).ways.get(0), c));
        assertTrue(k.log.get(k.log.size() - 1).endsWith("You found the leak."), "what has happened");
        // 12-05 (2): by how hard (the quest's level 3) and how complex (size 1): 2.5 % of level 3's step (1 299) = 32.5, to 30
        assertEquals(xp0 + 30, c.xp, "the stage's XP (12-05: every step has its XP)");
        Quests.Way meds = d.stages.get(1).ways.get(0);
        medicine(a, 1);
        assertTrue(Quests.give(a, k, meds).startsWith("! hand it over to"), "in person only");
        plugin.gang.worlds.add(world.getName());
        plugin.gang.gates.add(new Gang.Spot(a.getLocation().getBlockX() + 5, a.getLocation().getBlockY(), a.getLocation().getBlockZ(), 2));
        assertEquals("You hand over 1 Medicine (any): 1 of 3 delivered.", Quests.give(a, k, meds), "a part: the count kept");
        assertEquals(1, Quests.deliveredOf(k, meds));
        assertTrue(Quests.give(a, k, meds).startsWith("! you carry no Medicine (any) (1 of 3 delivered)"));
        medicine(a, 5);
        assertEquals("Their hands are bound.", Quests.give(a, k, meds), "the rest: the stage done");
        assertEquals(3, Quests.countGiven(a, meds), "only what was still owed taken");
        Quests.onFight(List.of(a), List.of("creature:rats-test"), false);
        assertEquals(2, k.stage, "a fight lost: nothing");
        Quests.onFight(List.of(a), List.of("raiders:d1"), true);
        assertEquals(2, k.stage, "another kind: nothing");
        Quests.onFight(List.of(a), List.of("creature:rats-test"), true);
        assertEquals(3, k.stage, "the fight won");
        Quests.second(a);
        assertEquals(3, k.stage, "not there yet");
        a.teleport(new Location(world, 20.5, 4, 0.5));
        assertEquals(0, Reputation.of(Gang.KEY));
        Quests.second(a);
        assertEquals(4, k.stage, "the place reached");
        assertEquals(20, Reputation.of(Gang.KEY), "done: the giver's reputation");
        // the bandages size 2 at level 3 (65), the rats their own level 4 size 2 (5 % of 2 000 = 100), the valve its fixed 20 (a stage
        // with no size), the end size 2 at level 3 (10 % of 1 299 = 130)
        assertEquals(xp0 + 30 + 65 + 100 + 20 + 130, c.xp, "each stage's XP and the quest's own at its end");
        assertTrue(Reputation.ledger.stream().anyMatch(x -> x.why().equals("the quest 'The leaking pipe (a test)' done")));
        assertTrue(k.log.get(k.log.size() - 1).endsWith("think better of you."), k.log.toString());
        assertTrue(said(a).contains("Quest 'The leaking pipe (a test)': The valve is shut. They nod to you now."), "the party told");
        Quests.page(plugin, a, k);
        assertTrue(page().text().contains("They nod to you now. (what follows is the GM's)"), page().text());
    }

    @Test
    void theGmsCallHisLinesAStageBackAndAQuestGivenUpOfferedAgain() throws Exception {
        Quests.Def d = withErrand();
        PlayerMock g = player();
        Character c = plugin.character(g);
        Quests.Kept k = Quests.take(g, c, d);
        Quests.page(plugin, g, k);
        click("GM: this stage done");
        assertEquals(1, k.stage);
        click("GM: a stage back");
        assertEquals(0, k.stage);
        assertTrue(k.log.get(k.log.size() - 1).contains("the GM took back: The leak"));
        click("GM: a line in their journal");
        click("Write it", "t", "A woman with a lamp showed you the way.");
        assertTrue(k.log.get(k.log.size() - 1).endsWith("A woman with a lamp showed you the way."), "his words in their journal");
        assertEquals("! an empty line", Quests.note(k, " "));
        assertTrue(Quests.label(d, d.stages.get(3).ways.get(1)).contains("a hunt for them"));
        assertFalse(Quests.BUILT.contains("hunt"), "the GM's call");
        assertFalse(Quests.resolves(d.stages.get(3).ways.get(1)));
        assertTrue(Quests.resolves(d.stages.get(2).ways.get(0)), "a fight with its foe: the game");
        Quests.Way bare = new Quests.Way();
        bare.kind = "fight";
        assertFalse(Quests.resolves(bare), "a fight with no foe named: the GM's call");
        assertFalse(Quests.label(d, bare).contains("done when it is won"));
        bare.kind = "visit";
        assertFalse(Quests.resolves(bare), "a visit with no place: the GM's call");
        assertEquals("You give up The leaking pipe (a test).", Quests.letGo(k));
        assertEquals(1, Quests.errands(Gang.KEY).size(), "free to give again");
    }

    @Test
    void aGenericSkillCheckAnyTimeTheGmSetsItThePlayerAsksForIt() throws Exception {
        Quests.Def d = withErrand();
        PlayerMock g = player();
        PlayerMock a = player(0.5, 0.5, false);
        Character c = plugin.character(a);
        Quests.Kept k = Quests.take(a, c, d);
        int ei = Rules.skillIndex("Engineering");
        while (c.skill("Engineering") >= 50) c.points[ei] -= 10;
        Quests.page(plugin, g, k);
        click("GM: a skill check");
        click("Check it", "who", a.getName(), "skill", "Engineering", "need", 50f, "what", "pry the grate open");
        assertTrue(k.log.get(k.log.size() - 1).endsWith("it did not."), k.log.toString());
        assertEquals(0, k.stage, "off the quest's ways: its stage stays");
        long xp0 = c.xp;
        c.points[ei] += 300;
        Quests.page(plugin, g, k);
        click("GM: a skill check");
        click("Check it", "who", a.getName(), "skill", "Engineering", "need", 50f, "what", "pry the grate open");
        assertTrue(k.log.get(k.log.size() - 1).contains("tried pry the grate open (Engineering "), k.log.toString());
        assertTrue(k.log.get(k.log.size() - 1).endsWith("it worked."));
        assertEquals(xp0 + Rules.checkXp(50, false), c.xp, "passed: the check's XP");
        assertEquals("! what is tried?", Quests.genericCheck(k, a, c, "Engineering", 50, " "));
        Quests.page(plugin, a, k);
        click("Try something else (a skill check)");
        click("Ask the GM", "skill", "Sneak", "what", "slip past the guards");
        assertTrue(said(a).contains("The GM decides how hard it is."));
    }

    @Test
    void theStateWithItsDeliveriesIsSaved() throws Exception {
        Quests.Def d = withErrand();
        Path state = Files.createTempDirectory("qstate");
        Quests.file = state.resolve("quest-state.json");
        PlayerMock a = player();
        Quests.Kept k = Quests.take(a, plugin.character(a), d);
        k.stage = 1;
        k.delivered.put("1:0", 2);
        Quests.save();
        Quests.kept.clear();
        Path keepDefs = Quests.defsFile;
        Quests.load(state);
        Quests.defsFile = keepDefs;
        Quests.loadDefs();
        assertEquals(1, Quests.kept.size());
        assertEquals(2, Quests.deliveredOf(Quests.kept.get(0), Quests.defs.get("test-errand").stages.get(1).ways.get(0)));
    }
}
