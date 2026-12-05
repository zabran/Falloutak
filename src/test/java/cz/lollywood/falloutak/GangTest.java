package cz.lollywood.falloutak;

import com.google.gson.JsonParser;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Entity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The cellar gang under Jihlava (Marek 12-04: *"the cellar gang - add them"*; 12-04 (11): *"Dialogs should not be scripted (except the
 * generic ones)"*, *"Trust - that is just reputation."*): at their gates, by the gang's reputation: an enemy, they attack at sight;
 * friendly, or let in for the day by the GM, he passes; else they stop him: a guard shouts the generic line once, a page to talk (the
 * GM plays them), turn back or force your way (a fight and a feud); their figures stand where a player is near.
 */
class GangTest extends MockGame {

    @AfterEach
    void clean() { Arena.current = null; Travel.feuds.clear(); plugin.gang.clear(); plugin.gang.gates.clear(); plugin.gang.people.clear();
        plugin.gang.worlds.clear(); plugin.gang.letIn.clear(); plugin.gang.stopped.clear(); plugin.gang.shouted.clear(); }

    /** A gate 2 blocks north of the player at his level with its 2 guards, the test world the gang's; the space round him open. */
    private Gang.Spot gateBy(PlayerMock a) {
        Location l = a.getLocation();
        for (int x = -6; x <= 6; x++) for (int z = -10; z <= 6; z++) for (int y = 0; y <= 3; y++)
            world.getBlockAt(l.getBlockX() + x, l.getBlockY() + y, l.getBlockZ() + z).setType(Material.AIR);
        Gang.Spot g = new Gang.Spot(l.getBlockX(), l.getBlockY(), l.getBlockZ() - 2, 2);
        plugin.gang.gates.add(g);
        plugin.gang.worlds.add(world.getName());
        return g;
    }

    @Test
    void theGeneratorsFileGivesTheGatesThePeopleAndTheWorld() {
        String json = "{\"gang_worlds\": [\"jihlava2_ruin\"], \"gang\": {\"posts\": [{\"x\": 10, \"y\": -5, \"z\": 20, \"guards\": 2}],"
                + " \"people\": [{\"x\": 12, \"y\": -5, \"z\": 22}, {\"x\": 13, \"y\": -6, \"z\": 25}], \"beds\": 66, \"barricades\": 10}}";
        List<Gang.Spot> g = new ArrayList<>(), p = new ArrayList<>();
        Set<String> w = new HashSet<>();
        Gang.parse(JsonParser.parseString(json).getAsJsonObject(), g, p, w);
        assertEquals(List.of(new Gang.Spot(10, -5, 20, 2)), g);
        assertEquals(List.of(new Gang.Spot(12, -5, 22, 0), new Gang.Spot(13, -6, 25, 0)), p);
        assertEquals(Set.of("jihlava2_ruin"), w, "the ruin only: on day D there is no gang yet");
    }

    @Test
    void whatAGateDoesByTheGangsReputation() {
        assertEquals(Gang.Meet.ATTACK, Gang.meet(Reputation.Band.ENEMY, 5, 5), "an enemy: they attack, let in or not");
        assertEquals(Gang.Meet.PASS, Gang.meet(Reputation.Band.FRIENDLY, null, 5), "friendly: the gates open");
        assertEquals(Gang.Meet.PASS, Gang.meet(Reputation.Band.ALLY, null, 5));
        assertEquals(Gang.Meet.PASS, Gang.meet(Reputation.Band.NEUTRAL, 5, 5), "let in today by the GM");
        assertEquals(Gang.Meet.BAR, Gang.meet(Reputation.Band.NEUTRAL, 4, 5), "let in yesterday: not today");
        assertEquals(Gang.Meet.BAR, Gang.meet(Reputation.Band.HOSTILE, null, 5));
        assertTrue(Gang.near(new Gang.Spot(0, -5, 0, 2), 3.5, -5, 0.5));
        assertFalse(Gang.near(new Gang.Spot(0, -5, 0, 2), 5, -5, 0.5));
        assertFalse(Gang.near(new Gang.Spot(0, -5, 0, 2), 0.5, -1, 0.5), "the level above");
        assertEquals(Gang.KEY, Gang.kind().key());
        assertSame(Arena.foe(Gang.KEY), Arena.FOES.get("raider"), "the raider's statblock and kit");
    }

    @Test
    void aStrangerHearsTheGenericShoutOnceAndThePageIsNotScripted() {
        PlayerMock a = player();
        Character c = plugin.character(a);
        gateBy(a);
        plugin.gang.second(a, c, false);
        Ui.Page pg = page();
        assertEquals("The cellar gang's gate", pg.title());
        assertTrue(pg.text().contains(Gang.SHOUT), pg.text());
        assertTrue(said(a).contains("<Cellar gang guard> " + Gang.SHOUT), "a guard says it: they talk");
        assertEquals(List.of("Talk with them", "Turn back", "! Force your way"), pg.buttons().stream().map(Ui.Btn::label).toList(),
                "no scripted talk: the GM plays them");
        clickAndClose("Talk with them");
        assertTrue(said(a).contains("The guards wait for what you have to say."));
        plugin.gang.stopped.clear();
        int n = pages.size();
        plugin.gang.second(a, c, false);
        assertEquals(n + 1, pages.size(), "stopped again");
        assertTrue(page().text().contains("bar the passage"), page().text());
        assertFalse(page().text().contains(Gang.SHOUT), "the shout once");
    }

    @Test
    void friendlyTheyLetHimPassAndTheGmLetsAStrangerInForTheDay() {
        PlayerMock g = player();
        PlayerMock a = player(0.5, 0.5, false);
        Character c = plugin.character(a);
        gateBy(a);
        int n = pages.size();
        Reputation.change(Gang.KEY, 20, "a test: they like the players", "the test");
        plugin.gang.second(a, c, false);
        assertEquals(n, pages.size(), "friendly: no page");
        Reputation.change(Gang.KEY, -20, "a test: neutral again", "the test");
        plugin.gang.gmPage(g);
        click("Let in for the day: " + a.getName());
        assertEquals(c.day(), plugin.gang.letIn.get(a.getUniqueId()));
        n = pages.size();
        plugin.gang.second(a, c, false);
        assertEquals(n, pages.size(), "let in today: no page");
        plugin.gang.gmPage(g);
        click("Stop " + a.getName());
        assertNull(plugin.gang.letIn.get(a.getUniqueId()));
    }

    @Test
    void forcingTheWayIsAFightAndAFeudAfterWhichTheyAttackAtSight() {
        PlayerMock a = player();
        Character c = plugin.character(a);
        gateBy(a);
        plugin.gang.second(a, c, false);
        Location stood = a.getLocation().clone();
        clickAndClose("! Force your way");
        Battle.State s = plugin.battle.state(a);
        assertNotNull(s, "a fight");
        assertEquals(2, s.fight.targets.size(), "the gate's 2 guards");
        assertEquals(stood.getBlockX(), a.getLocation().getBlockX(), "where he stands");
        assertEquals(Reputation.Band.ENEMY, Reputation.bandOf(Gang.KEY), "a feud: an enemy");
        assertTrue(Travel.feuds.contains(Gang.KEY), "shot on sight on the world map too");
        assertTrue(Reputation.ledger.stream().anyMatch(d -> d.faction().equals(Gang.KEY) && d.why().equals("forced their gate")), "its line in the ledger");
        plugin.battle.stop(a);
        Arena.current = null;
        plugin.gang.stopped.clear();
        plugin.gang.letIn.put(a.getUniqueId(), c.day());
        plugin.gang.second(a, c, false);
        Battle.State s2 = plugin.battle.state(a);
        assertNotNull(s2, "an enemy: they fall on him even let in");
        assertTrue(s2.fight.enemiesFirst, "at sight: they act first");
        plugin.battle.stop(a);
    }

    @Test
    void theGmsPageStartsAndEndsTheFeudAndOpensTheirLedger() {
        PlayerMock g = player();
        Menus.gm(g);
        Ui.Page gp = click("The cellar gang");
        assertTrue(gp.text().contains("Their reputation: 0, neutral"), gp.text());
        click("! Start a feud");
        assertEquals(Reputation.ENEMY, Reputation.of(Gang.KEY));
        Ui.Page ended = click("End the feud");
        assertEquals(Reputation.ENEMY + 1, Reputation.of(Gang.KEY), "hostile: no longer shot on sight");
        assertFalse(Travel.feuds.contains(Gang.KEY));
        assertTrue(ended.text().contains("hostile"), ended.text());
        Ui.Page led = click("Their reputation and ledger");
        assertTrue(led.text().contains("the feud ended"), led.text());
    }

    @Test
    void aMonthlyVisitNotOnTheFirstDayAlwaysOnItsDayThenEachMonth() throws Exception {
        java.nio.file.Path dir = java.nio.file.Files.createTempDirectory("visit");
        try (var in = GangTest.class.getResourceAsStream("/gang-visit-test.json")) { java.nio.file.Files.copy(in, dir.resolve("quests.json")); }
        Quests.load(dir);
        try {
            PlayerMock a = player(0.5, 0.5, false);
            Character c = plugin.character(a);
            gateBy(a);
            int first = c.day();
            plugin.gang.second(a, c, false);
            assertEquals(first, Gang.firstMet, "met at the gate");
            assertEquals(first + Gang.VISIT_FIRST, Gang.nextVisit, "not on the first day");
            assertTrue(Quests.kept.isEmpty());
            c.dayStart += 24.0 * (Gang.VISIT_FIRST - 1);
            assertFalse(plugin.gang.visit(a, c), "a day before: not yet");
            c.dayStart += 24;
            assertEquals(first + Gang.VISIT_FIRST, c.day());
            assertTrue(plugin.gang.visit(a, c), "its day, a player among them: it comes");
            assertEquals(1, Quests.kept.size(), "its quest given");
            assertEquals("day " + c.day() + ": Someone comes, as every month.", Quests.kept.get(0).log.get(0), "an event, not an ask");
            assertEquals(first + Gang.VISIT_FIRST + Gang.VISIT_EVERY, Gang.nextVisit, "then a month on");
            assertFalse(plugin.gang.visit(a, c), "once a visit");
            Quests.stageDone(Quests.kept.get(0), Quests.defs.get(Gang.VISIT_QUEST), "the GM");
            c.dayStart += 24.0 * Gang.VISIT_EVERY;
            a.teleport(a.getLocation().clone().add(300, 0, 0));
            assertFalse(plugin.gang.visit(a, c), "nobody among them: it waits");
            a.teleport(a.getLocation().clone().add(-300, 0, 0));
            assertTrue(plugin.gang.visit(a, c), "the next month's");
            assertEquals(1, Quests.kept.size(), "last month's, done, gives way to this one");
            assertEquals(0, Quests.kept.get(0).stage);
            Gang.firstMet = Gang.nextVisit = Integer.MIN_VALUE;
            Gang.loadState(Gang.stateFile.getParent());
            assertEquals(first + Gang.VISIT_FIRST + 2 * Gang.VISIT_EVERY, Gang.nextVisit, "saved");
        } finally {
            Quests.defs.clear(); Quests.kept.clear(); Quests.file = null; Quests.defsFile = null;
        }
    }

    @Test
    void notTheGmNotInAFightNotOutsideTheirWorld() {
        PlayerMock a = player();
        Character c = plugin.character(a);
        gateBy(a);
        int n = pages.size();
        a.setGameMode(GameMode.CREATIVE);
        plugin.gang.second(a, c, false);
        a.setGameMode(GameMode.SURVIVAL);
        plugin.gang.second(a, c, true);
        plugin.gang.worlds.clear();
        plugin.gang.second(a, c, false);
        assertEquals(n, pages.size(), "nothing");
    }

    @Test
    void theirFiguresStandWhereAPlayerIsNearAndGoWhenNobodyIs() {
        PlayerMock a = player();
        gateBy(a);
        plugin.gang.people.add(new Gang.Spot(a.getLocation().getBlockX() + 3, a.getLocation().getBlockY(), a.getLocation().getBlockZ(), 0));
        plugin.gang.draw();
        List<Entity> figs = world.getEntities().stream().filter(e -> e.getScoreboardTags().contains(Gang.TAG)).toList();
        assertEquals(3, figs.size(), "2 guards and 1 of their people");
        assertTrue(figs.stream().allMatch(e -> !e.isPersistent()), "never saved");
        a.teleport(a.getLocation().clone().add(200, 0, 0));
        plugin.gang.draw();
        assertEquals(0, world.getEntities().stream().filter(e -> e.getScoreboardTags().contains(Gang.TAG) && !e.isDead()).count(), "gone");
    }
}
