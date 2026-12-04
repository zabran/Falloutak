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
 * The cellar gang under Jihlava (Marek 12-04: *"the cellar gang - add them, we should also think about how they work."*; `01b` §3): at
 * their gates the guards bar the way: talk (a Rhetorics check), pay the toll, turn back, or force your way (a fight where you stand and a
 * feud); let in for the day; a feud, they attack at sight; their figures stand where a player is near.
 */
class GangTest extends MockGame {

    @AfterEach
    void clean() { Arena.current = null; Travel.feuds.clear(); plugin.gang.clear(); plugin.gang.gates.clear(); plugin.gang.people.clear();
        plugin.gang.worlds.clear(); plugin.gang.letIn.clear(); plugin.gang.talkFailed.clear(); plugin.gang.stopped.clear(); }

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

    private void food(PlayerMock a, int n) { Items.give(a, Items.storeId("Food", 1, 1, "Raw meat"), n); }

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
    void whatAGateDoesAndTheTalk() {
        assertEquals(Gang.Meet.ATTACK, Gang.meet(true, 5, 5), "a feud: they attack");
        assertEquals(Gang.Meet.PASS, Gang.meet(false, 5, 5), "let in today");
        assertEquals(Gang.Meet.BAR, Gang.meet(false, 4, 5), "let in yesterday: not today");
        assertEquals(Gang.Meet.BAR, Gang.meet(false, null, 5));
        assertFalse(Gang.talks(Gang.TALK_NEED - 1));
        assertTrue(Gang.talks(Gang.TALK_NEED), "a check: a comparison, no roll");
        assertTrue(Gang.near(new Gang.Spot(0, -5, 0, 2), 3.5, -5, 0.5));
        assertFalse(Gang.near(new Gang.Spot(0, -5, 0, 2), 5, -5, 0.5));
        assertFalse(Gang.near(new Gang.Spot(0, -5, 0, 2), 0.5, -1, 0.5), "the level above");
        assertEquals(Gang.KEY, Gang.kind().key());
        assertSame(Arena.foe(Gang.KEY), Arena.FOES.get("raider"), "the raider's statblock and kit");
    }

    @Test
    void theGuardsBarTheWayAndTheTollLetsHimInForTheDay() {
        PlayerMock a = player();
        Character c = plugin.character(a);
        gateBy(a);
        plugin.gang.second(a, c, false);
        Ui.Page pg = page();
        assertEquals("The cellar gang's gate", pg.title());
        for (String b : List.of("Talk your way in", "Pay the toll (2 portions of food)", "Turn back", "! Force your way"))
            assertTrue(pg.buttons().stream().anyMatch(x -> x.label().equals(b)), b);
        clickAndClose("Pay the toll (2 portions of food)");
        assertTrue(said(a).contains("the toll is 2 portions of food: you carry 0"));
        food(a, 3);
        clickAndClose("Pay the toll (2 portions of food)");
        assertTrue(said(a).contains("You hand over 2 portions of food"));
        int left = 0;
        for (var it : a.getInventory().getContents()) if (it != null && Items.thing(Items.id(it)) != null) left += it.getAmount();
        assertEquals(1, left, "two taken");
        int n = pages.size();
        plugin.gang.stopped.clear();
        plugin.gang.second(a, c, false);
        assertEquals(n, pages.size(), "let in: no page");
        c.dayStart += 24;
        plugin.gang.second(a, c, false);
        assertEquals(n + 1, pages.size(), "the next day: the gate again");
    }

    @Test
    void rhetoricsTalksThemRoundOrTheyWillNotHearMoreToday() {
        PlayerMock a = player();
        Character c = plugin.character(a);
        gateBy(a);
        c.points[Rules.skillIndex("Rhetorics")] += (int) Math.round(Gang.TALK_NEED - 10 - c.skill("Rhetorics"));
        assertTrue(plugin.gang.talk(a, c).startsWith("! your Rhetorics"));
        assertTrue(plugin.gang.talk(a, c).contains("will not hear more"), "not again today");
        plugin.gang.second(a, c, false);
        assertFalse(page().buttons().stream().anyMatch(x -> x.label().equals("Talk your way in")), "no talk button after it failed");
        c.dayStart += 24;
        c.points[Rules.skillIndex("Rhetorics")] += 30;
        assertTrue(plugin.gang.talk(a, c).contains("You are let in for the day"));
        assertEquals(c.day(), plugin.gang.letIn.get(a.getUniqueId()));
    }

    @Test
    void forcingTheWayIsAFightWithTheGuardsAndAFeudAfterWhichTheyAttackAtSight() {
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
        assertTrue(Travel.feuds.contains(Gang.KEY), "a feud with the gang");
        plugin.battle.stop(a);
        Arena.current = null;
        plugin.gang.stopped.clear();
        plugin.gang.letIn.put(a.getUniqueId(), c.day());
        plugin.gang.second(a, c, false);
        Battle.State s2 = plugin.battle.state(a);
        assertNotNull(s2, "a feud: they fall on him even let in");
        assertTrue(s2.fight.enemiesFirst, "at sight: they act first");
        plugin.battle.stop(a);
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
