package cz.lollywood.falloutak;

import com.google.gson.JsonParser;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Entity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The cellar gang under Jihlava (Marek 12-04: *"the cellar gang - add them, we should also think about how they work."*; 12-04 (11):
 * *"they will want to know what they can use them for"*): at their gates the guards
 * ask what you are good for: talk (a Rhetorics check), offer food or medicine, ask what they need (their errands), turn back, or force
 * your way (a fight where you stand and a feud); let in for the day; trusted once an errand of theirs is done or on the GM's word; a
 * feud, they attack at sight; their figures stand where a player is near.
 */
class GangTest extends MockGame {

    @AfterEach
    void clean() { Arena.current = null; Travel.feuds.clear(); plugin.gang.clear(); plugin.gang.gates.clear(); plugin.gang.people.clear();
        plugin.gang.worlds.clear(); plugin.gang.letIn.clear(); plugin.gang.talkFailed.clear(); plugin.gang.stopped.clear();
        Gang.friends.clear(); Gang.stateFile = null;
        Quests.defs.clear(); Quests.foes.clear(); Quests.kept.clear(); Quests.file = null; Quests.defsFile = null; }

    /** The made-up errand of the gang's (the real ones only in the server's private quests.json). */
    static Path withErrand() throws Exception {
        Path dir = Files.createTempDirectory("errands");
        try (var in = GangTest.class.getResourceAsStream("/gang-errands-test.json")) { Files.copy(in, dir.resolve("quests.json")); }
        Quests.load(dir);
        return dir;
    }

    private void medicine(PlayerMock a, int n) { Items.give(a, Items.storeId("Medicine", 2, 1, "Bandage"), n); }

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
        assertEquals(Gang.Meet.ATTACK, Gang.meet(true, false, 5, 5), "a feud: they attack");
        assertEquals(Gang.Meet.ATTACK, Gang.meet(true, true, 5, 5), "a feud: even the trusted");
        assertEquals(Gang.Meet.PASS, Gang.meet(false, false, 5, 5), "let in today");
        assertEquals(Gang.Meet.BAR, Gang.meet(false, false, 4, 5), "let in yesterday: not today");
        assertEquals(Gang.Meet.BAR, Gang.meet(false, false, null, 5));
        assertEquals(Gang.Meet.PASS, Gang.meet(false, true, null, 5), "trusted: their gates open");
        assertFalse(Gang.talks(Gang.TALK_NEED - 1));
        assertTrue(Gang.talks(Gang.TALK_NEED), "a check: a comparison, no roll");
        assertTrue(Gang.near(new Gang.Spot(0, -5, 0, 2), 3.5, -5, 0.5));
        assertFalse(Gang.near(new Gang.Spot(0, -5, 0, 2), 5, -5, 0.5));
        assertFalse(Gang.near(new Gang.Spot(0, -5, 0, 2), 0.5, -1, 0.5), "the level above");
        assertEquals(Gang.KEY, Gang.kind().key());
        assertSame(Arena.foe(Gang.KEY), Arena.FOES.get("raider"), "the raider's statblock and kit");
    }

    @Test
    void theGuardsAskWhatHeIsGoodForAndFoodOrMedicineLetsHimInForTheDay() {
        PlayerMock a = player();
        Character c = plugin.character(a);
        gateBy(a);
        plugin.gang.second(a, c, false);
        Ui.Page pg = page();
        assertEquals("The cellar gang's gate", pg.title());
        assertTrue(pg.text().contains("Who are you, and what are you good for?"), pg.text());
        for (String b : List.of("Talk your way in", "Offer them food (2 portions)", "Offer them medicine (1)", "Ask what they need", "Turn back",
                "! Force your way"))
            assertTrue(pg.buttons().stream().anyMatch(x -> x.label().equals(b)), b);
        assertTrue(pg.buttons().stream().noneMatch(x -> x.label().contains("toll")), "no toll: they want to know what he is good for");
        clickAndClose("Offer them food (2 portions)");
        assertTrue(said(a).contains("2 portions of food needed: you carry 0"));
        food(a, 3);
        clickAndClose("Offer them food (2 portions)");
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
        assertTrue(plugin.gang.offer(a, c, "Medicine", Gang.MEDICINE).startsWith("! 1 medicine needed: you carry 0"));
        medicine(a, 1);
        assertTrue(plugin.gang.offer(a, c, "Medicine", Gang.MEDICINE).startsWith("You hand over 1 medicine"));
        assertEquals(c.day(), plugin.gang.letIn.get(a.getUniqueId()), "medicine: in for the day too");
    }

    @Test
    void askingWhatTheyNeedGivesTheirErrandAndDoneTheyTrustHim() throws Exception {
        withErrand();
        Path folder = Files.createTempDirectory("gang");
        Gang.loadState(folder);
        PlayerMock a = player();
        Character c = plugin.character(a);
        gateBy(a);
        plugin.gang.second(a, c, false);
        Ui.Page needs = click("Ask what they need");
        assertTrue(needs.text().contains("The leaking pipe (a test): A pipe leaks somewhere in their cellars."), needs.text());
        Ui.Page er = click("Take it: The leaking pipe (a test)");
        assertEquals(1, Quests.kept.size());
        assertTrue(Quests.errands(Gang.KEY).isEmpty(), "one taker at a time");
        assertTrue(er.text().contains("The leak: A pipe leaks"), er.text());
        assertNull(er.button("Feed it Raw fish (1)"), "an errand: no care");
        Quests.Kept k = Quests.kept.get(0);
        Quests.Def d = Quests.def(k);
        assertTrue(Quests.errand(d));
        assertTrue(Quests.buttons(plugin, a).stream().anyMatch(b -> b.label().equals("The leaking pipe (a test) (The leak)")), "his Actions menu");
        int ei = Rules.skillIndex("Engineering");
        while (c.skill("Engineering") >= 40) c.points[ei] -= 10;
        assertTrue(Quests.attempt(k, d.stages.get(0).ways.get(0), c).startsWith("! Engineering 40 needed"));
        c.points[ei] += 300;
        assertEquals("You found the leak.", Quests.attempt(k, d.stages.get(0).ways.get(0), c));
        Quests.Way meds = d.stages.get(1).ways.get(0);
        medicine(a, 1);
        assertEquals("! 2 of Medicine needed: you carry 1", Quests.give(a, k, meds));
        assertEquals(1, k.stage, "nothing taken");
        medicine(a, 2);
        food(a, 1);
        assertEquals("Their hands are bound.", Quests.give(a, k, meds));
        assertEquals(1, Quests.countGiven(a, meds), "two of the three taken");
        assertFalse(Gang.trusted(a.getUniqueId()), "not yet: the errand is not done");
        assertEquals("They eat tonight.", Quests.give(a, k, d.stages.get(2).ways.get(0)), "by name");
        assertEquals(3, k.stage);
        assertTrue(Gang.trusted(a.getUniqueId()), "done: they trust him");
        assertTrue(Files.readString(folder.resolve(Gang.STATE)).contains(a.getUniqueId().toString()), "saved");
        Gang.friends.clear();
        Gang.loadState(folder);
        assertTrue(Gang.trusted(a.getUniqueId()), "read back");
        int n = pages.size();
        plugin.gang.stopped.clear();
        plugin.gang.second(a, c, false);
        assertEquals(n, pages.size(), "trusted: no gate");
        assertTrue(Quests.errands(Gang.KEY).isEmpty(), "done: not offered again");
    }

    @Test
    void anErrandGivenUpIsOfferedAgainAndAGmStageForWhatIsNotBuilt() throws Exception {
        withErrand();
        Gang.loadState(Files.createTempDirectory("gang"));
        PlayerMock a = player();
        Character c = plugin.character(a);
        Quests.Kept k = Quests.take(a, c, Quests.errands(Gang.KEY).get(0));
        assertEquals("You give up The leaking pipe (a test).", Quests.letGo(k));
        assertEquals(1, Quests.errands(Gang.KEY).size(), "free to take again");
        Quests.Kept k2 = Quests.take(a, c, Quests.errands(Gang.KEY).get(0));
        Quests.Def d = Quests.def(k2);
        assertTrue(Quests.label(d, d.stages.get(2).ways.get(1)).contains("a hunt for them"));
        assertFalse(Quests.BUILT.contains("hunt"), "the GM's call");
        for (int i = 0; i < 3; i++) Quests.stageDone(k2, d, "the GM");
        assertTrue(Gang.trusted(a.getUniqueId()), "done by the GM's hand: trusted all the same");
    }

    @Test
    void theGmTrustsOrNotAndEndsOrStartsTheFeud() throws Exception {
        Gang.loadState(Files.createTempDirectory("gang"));
        PlayerMock g = player();
        PlayerMock a = server.addPlayer("Alois");
        g.setOp(true);
        Menus.gm(g);
        Ui.Page gp = click("The cellar gang");
        assertTrue(gp.text().contains("They trust: nobody"), gp.text());
        Ui.Page t = click("Trust Alois");
        assertTrue(Gang.trusted(a.getUniqueId()));
        assertTrue(t.text().contains("They trust: Alois"), t.text());
        click("No longer trust Alois");
        assertFalse(Gang.trusted(a.getUniqueId()));
        click("! Start a feud");
        assertTrue(Travel.feuds.contains(Gang.KEY));
        click("End the feud");
        assertFalse(Travel.feuds.contains(Gang.KEY));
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
