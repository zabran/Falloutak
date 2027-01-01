package cz.lollywood.falloutak;

import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The 283rd (2027-01-01): the shelter's side quests ({@link Quests.Def#when}), on a made-up one (the real ones are the server's alone): everybody's, begun by the shelter's year; the groups' feelings, the
 * store, a room, a job of the base's, a second way out, the shelter's line; the old drift's map and its rats.
 */
class ShelterQuestsTest extends MockGame {
    static final String WELL = """
            {"foes": [], "quests": [
             {"key": "well", "name": "The well", "level": 1, "when": "dug", "starts": "Something drips.",
              "stages": [
               {"id": "hole", "side": "Below", "name": "The hole", "text": "{group} found it.", "done": "{group} went down first.", "size": 0.5, "ways": [
                 {"kind": "deal", "button": "Go quietly", "text": "ask {group}", "passes": ["+quiet"], "mood": {"his": 10, "others": -5}, "brings": {"Medicine|2|Antiseptic": 6}}]},
               {"id": "rats", "side": "Below", "after": ["hole"], "name": "What lives there", "text": "Teeth.", "done": "Quiet now.", "size": 1, "ways": [
                 {"kind": "fight", "foe": "creature:rats", "den": "drift", "count": 3, "button": "Go in", "text": "all of you"}]},
               {"id": "on", "side": "Below", "after": ["hole"], "name": "Farther", "text": "It goes on.", "done": "Air.", "size": 1, "ways": [
                 {"kind": "work", "recipe": "drive-a-drift", "count": 2, "button": "Dig on", "text": "a job of the base's", "room": {"name": "The well room", "m2": 25}, "out": "down the well and up the hill"}]}],
              "end": {"text": "That was the well.", "size": 0.5}},
             {"key": "voices", "name": "The voices", "level": 1, "when": "account:communication", "starts": "Somebody types.",
              "stages": [
               {"id": "hello", "side": "The line", "name": "Hello", "text": "They wait.", "done": "They answer.", "size": 0.5, "ways": [
                 {"kind": "deal", "line": true, "with": "community:villages", "button": "Answer", "text": "a word", "rep": {"community:villages": 10}}]}],
              "end": {"text": "You know each other.", "size": 0.5}}]}
            """;
    PlayerMock a, b;

    @BeforeEach
    void dayD() throws Exception {
        clear();
        Path dir = Files.createTempDirectory("shelter-quests");
        Files.writeString(dir.resolve("quests.json"), WELL);
        Quests.load(dir);
        Reputation.values.clear();
        assertTrue(Prologue.start(plugin, true).startsWith("The prologue starts"));
        a = hero("Hero1", "G1", 0.5);
        b = hero("Hero2", "G2", 400.5);   // at the other end of the shelter: everybody's all the same
    }

    private PlayerMock hero(String name, String group, double x) {
        PlayerMock p = player(x, 0.5, false);
        Character c = plugin.character(p);
        c.name = name;
        c.created = true;
        c.group = "";
        assertEquals("", ShelterPeople.found(plugin, c, group, "Human", List.of("Guns", "Crafting", "Survival"), 0, 0));
        return p;
    }

    @AfterEach
    void clear() {
        Quests.defs.clear(); Quests.foes.clear(); Quests.kept.clear(); Quests.file = null; Quests.defsFile = null;
        Production p = plugin.production;
        p.prologue = false; p.buildings.clear(); p.spaces.clear(); p.shelterStocked = false; p.save();
        plugin.base.pools.clear();
        Population q = plugin.roster.pop;
        q.groups.clear(); q.people.clear(); q.laws.clear(); q.offices.clear(); q.plots.clear(); q.leader = ""; q.worldHours = 0;
        plugin.roster.save();
        ShelterAi.reset(); ShelterStory.reset(); ShelterPeople.reset();
        Arena.use = null; Arena.current = null;
    }

    private static Quests.Kept kept(String key) { return Quests.kept.stream().filter(k -> k.quest.equals(key)).findFirst().orElse(null); }

    @Test
    void theYearBeginsThemAndTheyAreEverybodys() {
        Prologue.menu(plugin, a);
        assertTrue(Quests.kept.isEmpty(), "nothing dug, no account: nothing begins");
        Production.Space s = plugin.production.addSpace("dug1", "New room", 10, false, true);
        assertTrue(s.dug);
        said(b);
        Prologue.menu(plugin, a);
        assertTrue(page().labels().contains("Side quest: The well"), page().labels().toString());
        assertEquals(1, Quests.kept.size(), "the voices wait for the line");
        assertTrue(said(b).contains("A side quest, \"The well\" (the shelter's page): Something drips."), "the far end hears it too");
        assertTrue(ShelterStory.st.entries.stream().anyMatch(e -> e.text.equals("Something drips.")), "and the shelter's journal has it");
        Prologue.menu(plugin, b);
        click("Side quest: The well");
        assertFalse(page().labels().contains("Give it up"), "nobody gives up what is everybody's");
        Prologue.menu(plugin, a);
        assertEquals(1, Quests.kept.size(), "once");
        // a new prologue begins them anew
        plugin.production.prologue = false;
        Prologue.start(plugin, true);
        assertTrue(Quests.kept.isEmpty());
    }

    @Test
    void aWayMovesTheGroupsAndFillsTheStore() {
        plugin.production.addSpace("dug1", "New room", 10, false, true);
        Quests.shelter(plugin);
        Quests.Kept k = kept("well");
        assertTrue(List.of("G1", "G2").contains(k.group), k.group);
        long xa = plugin.character(a).xp, xb = plugin.character(b).xp;
        Prologue.menu(plugin, b);
        click("Side quest: The well");
        assertTrue(page().text().contains(k.group + " found it."), page().text());
        int had = plugin.base.count("Medicine", 2, 1);
        click("Go quietly");
        assertEquals(had + 6, plugin.base.count("Medicine", 2, 1));
        for (Population.Group g : ShelterPeople.groups(plugin))
            assertEquals(g.name.equals(k.group) ? 10 : -5, g.players.stream().filter(l -> l.reason.equals("The well")).mapToDouble(l -> l.value).sum(), 1e-9, g.name);
        assertTrue(k.log.stream().anyMatch(l -> l.contains(k.group + " went down first.")), k.log.toString());
        assertTrue(plugin.character(a).xp > xa && plugin.character(b).xp > xb, "everybody learns by it");
        assertEquals(List.of("rats", "on"), Quests.open(k, Quests.def(k)).stream().map(s -> s.id).toList());
    }

    @Test
    void aJobOfTheBasesOpensASecondWayOut() {
        Production p = plugin.production;
        assertFalse(p.siteRecipes("Base").stream().anyMatch(r -> r.id.equals(Production.DRIFT_ID)), "nobody knows of a drift");
        p.addSpace("dug1", "New room", 10, false, true);
        Quests.shelter(plugin);
        Quests.Kept k = kept("well");
        Quests.Def d = Quests.def(k);
        Affairs.deal(k, d.stages.get(0), d.stages.get(0).ways.get(0), plugin.character(a));
        assertTrue(p.siteRecipes("Base").stream().anyMatch(r -> r.id.equals(Production.DRIFT_ID)), "now they do");
        assertEquals("1 of 2", Quests.ran(Production.DRIFT_ID));
        assertTrue(Quests.progress(k, d.stages.get(2).ways.get(0)).contains("(1 of 2 runs: Production, Work anywhere in the base, Drive a drift)"));
        assertEquals(2, ShelterAi.bars(p).size(), "the bolts and the rubble");
        double m2 = p.freeFloor();
        assertEquals("Air.", Quests.ran(Production.DRIFT_ID));
        assertFalse(Quests.asked(Production.DRIFT_ID));
        assertEquals(m2 + 25, p.freeFloor(), 1e-9);
        assertTrue(!ShelterAi.st.tunnel.isEmpty() && ShelterAi.bars(p).isEmpty(), "neither the bolts nor the rubble stand in it");
        assertEquals(1, ShelterStory.ready(plugin).size(), "but nobody of theirs leads");
        plugin.roster.pop.leader = "Hero1";
        ShelterAi.agree(plugin, a, true);
        assertTrue(p.prologue);
        ShelterAi.agree(plugin, b, true);
        assertFalse(p.prologue, "the players' word, as by the door");
        assertTrue(ShelterStory.st.entries.stream().anyMatch(e -> e.text.endsWith(": down the well and up the hill.")), "the journal says which way");
    }

    @Test
    void theSheltersLine() {
        ShelterAi.st.in.add(ShelterAi.COMMUNICATION);
        Quests.shelter(plugin);
        Quests.Kept k = kept("voices");
        Quests.Stage s = Quests.def(k).stages.get(0);
        ShelterAi.st.in.remove(ShelterAi.COMMUNICATION);
        assertTrue(Affairs.deal(k, s, s.ways.get(0), plugin.character(a)).startsWith("! over the shelter's line"));
        ShelterAi.st.in.add(ShelterAi.COMMUNICATION);
        assertEquals("They answer.", Affairs.deal(k, s, s.ways.get(0), plugin.character(a)));
        assertEquals(10, Reputation.of("community:villages"));
        // the next step named, and no empty "What now" while it only comes with the days
        assertEquals("What now: Hello.", Quests.now(List.of(s)));
        assertEquals("", Quests.now(List.of()));
        // outside the cable is of no use: in person, or by radio
        plugin.production.prologue = false;
        assertTrue(Affairs.wants(plugin.character(a), s.ways.get(0)).startsWith("with "));
    }

    private static cz.lollywood.falloutak.Path.World walk(World w) {
        return new cz.lollywood.falloutak.Path.World() {
            private boolean open(Block b) { return b.getType() == Material.AIR; }
            public boolean canStand(int x, int y, int z) { Block b = w.getBlockAt(x, y, z); return open(b) && open(b.getRelative(0, 1, 0)) && b.getRelative(0, -1, 0).getType().isSolid(); }
            public boolean free(int x, int y, int z) { return open(w.getBlockAt(x, y, z)); }
        };
    }

    @Test
    void theOldDriftIsWalkedFromEndToEnd() {
        for (long seed : new long[]{1, 2, 77}) {
            Arena.Layout l = Drift.build(world, seed);
            assertTrue(l.cover().size() >= 6, "room for a party: " + l.cover().size());
            assertTrue(l.far().size() >= 8 && l.ring().size() >= 6, "and for them: " + l.far().size() + ", " + l.ring().size());
            Arena.Spot from = l.cover().get(0);
            for (List<Arena.Spot> theirs : List.of(l.far(), l.ring())) for (Arena.Spot t : theirs)
                assertNotNull(cz.lollywood.falloutak.Path.find(walk(world), new cz.lollywood.falloutak.Path.P(from.x(), from.y(), from.z()), (x, y, z) -> x == t.x() && z == t.z(), 400), "no way to " + t);
            assertNotNull(cz.lollywood.falloutak.Path.find(walk(world), new cz.lollywood.falloutak.Path.P(from.x(), from.y(), from.z()), (x, y, z) -> z >= Drift.Z0 + Drift.SIZE - 1, 400), "the hole behind them");
        }
    }

    @Test
    void theRatsAreTheFirstFight() {
        Arena.use = world;
        plugin.production.addSpace("dug1", "New room", 10, false, true);
        Quests.shelter(plugin);
        Quests.Kept k = kept("well");
        Quests.Def d = Quests.def(k);
        Affairs.deal(k, d.stages.get(0), d.stages.get(0).ways.get(0), plugin.character(a));
        Arena.Foe rat = Arena.FOES.get("rats");
        assertTrue(rat.hp() >= 2 && rat.hp() <= 6 && rat.maxDmg() <= 2, "a rat is a rat: HP " + rat.hp());
        Prologue.menu(plugin, a);
        click("Side quest: The well");
        clickAndClose("Go in");
        Battle.Fight f = Arena.current;
        assertNotNull(f);
        assertEquals(Drift.LEAST, f.targets.size(), "one of them alone: " + Drift.LEAST);
        assertTrue(f.ambush, "they went quietly: nobody has heard them");
        assertTrue(plugin.battle.inBattle(a) && !plugin.battle.inBattle(b), "who stands near comes along");
        for (Battle.Target t : f.targets.values()) t.hp = 0;
        Quests.onFight(List.of(a), List.of("creature:rats"), true);
        assertTrue(k.passed.containsKey("rats"), k.passed.toString());
        plugin.battle.stop(a);
    }

    @Test
    void whoWasLoudIsMetInThePassage() {
        Arena.use = world;
        plugin.production.addSpace("dug1", "New room", 10, false, true);
        Quests.shelter(plugin);
        Quests.Kept k = kept("well");
        k.passed.put("hole", "loudly");
        Quests.Way w = Quests.def(k).stages.get(1).ways.get(0);
        assertTrue(Drift.enter(plugin, a, k, w).startsWith("AMBUSHED"));
        assertTrue(Arena.current.enemiesFirst);
        plugin.battle.stop(a);
    }

    /** The supermarket's cigarettes, spirits and chocolate: a unit a head, once a month, the society's rule for a gift (`06b` §3). */
    @Test
    void aGroupIsTreatedOutOfTheStore() {
        Population.Group g = plugin.roster.pop.group("G1");
        int n = plugin.roster.pop.members("G1");
        ShelterPeople.group(plugin, a, "G1");
        assertFalse(page().labels().contains("Bring them a drink and a smoke"), "nothing to bring");
        plugin.base.addUnits("Chems", 1, 1, 25, List.of("Alcohol", "Nicotine"));
        plugin.base.addUnits("Food", 3, 2, 25, List.of("Chocolate"));
        ShelterPeople.group(plugin, a, "G1");
        click("Bring them a drink and a smoke");
        assertEquals(25 - n, plugin.base.count("Chems", 1, 1));
        assertEquals(10, g.players.stream().filter(l -> l.key.equals(Treats.KEY)).mapToDouble(l -> l.value).sum(), 1e-9);
        assertFalse(page().labels().stream().anyMatch(l -> l.startsWith("Bring them")), "once a month");
        plugin.roster.pop.worldHours += 24 * 30 + 1;
        // once one of theirs leads it is the group's loyalty, on its own page
        plugin.roster.pop.leader = "Hero1";
        Menus.group(a, "G1");
        click("Bring them something sweet");
        assertEquals(10, g.loyaltyLines.stream().filter(l -> l.key.equals(Treats.KEY)).mapToDouble(l -> l.value).sum(), 1e-9);
        assertEquals(25 - n, plugin.base.count("Food", 3, 2));
    }

    /** The server's own (never in this repository): each is played to its end, whichever way is taken at each step; every page opens on the way. */
    @Test
    void theServersOwnArePlayedToTheirEnds() throws Exception {
        String f = System.getenv("FALLOUTAK_QUESTS");
        org.junit.jupiter.api.Assumptions.assumeTrue(f != null && Files.exists(Path.of(f)));
        Path dir = Files.createTempDirectory("own");
        Files.writeString(dir.resolve("quests.json"), Files.readString(Path.of(f)));
        Quests.load(dir);
        List<String> ours = Quests.defs.values().stream().filter(Quests::shared).map(d -> d.key).toList();
        assertEquals(3, ours.size(), ours.toString());
        Character c = plugin.character(a);
        for (String s : List.of("Engineering", "Survival", "Sneak", "Leadership", "Rhetorics", "Economy", "Medicine")) c.points[Rules.skillIndex(s)] += 120;
        plugin.production.addSpace("dug1", "New room", 10, false, true);
        ShelterAi.st.in.addAll(List.of(ShelterAi.AUDITOR, ShelterAi.COMMUNICATION));
        for (int take = 0; take < 3; take++) {
            Quests.kept.clear();
            ShelterAi.st.tunnel = "";
            Quests.shelter(plugin);
            assertEquals(3, Quests.kept.size());
            for (Quests.Kept k : List.copyOf(Quests.kept)) {
                Quests.Def d = Quests.def(k);
                assertEquals(List.of(), Affairs.errors(d));
                assertFalse(new com.google.gson.Gson().toJson(d).contains("{group}"), d.key);
                for (int n = 0; n < 40 && !Quests.over(k, d); n++) {
                    Quests.page(plugin, a, k);
                    assertFalse(page().text().isBlank());
                    List<Quests.Stage> open = Quests.open(k, d);
                    if (open.isEmpty()) { k.since -= 30; continue; }   // somebody's message is still on its way
                    Quests.Stage s = open.get(0);
                    Quests.Way w = s.ways.get(take % s.ways.size());
                    String r;
                    if (w.kind.equals("fight")) { Quests.onFight(List.of(a), List.of(w.foe), true); r = ""; }
                    else if (w.kind.equals("work")) { r = ""; for (int i = 0; i < w.count; i++) r = Quests.ran(w.recipe); }
                    else if (!w.at.isEmpty()) r = Quests.stageDone(k, d, s, w, "there in person");
                    else r = Affairs.deal(k, s, w, c);
                    assertFalse(r.startsWith("!"), d.key + "/" + s.id + ": " + r);
                    assertTrue(Affairs.passed(k, s.id), d.key + "/" + s.id);
                }
                assertTrue(Quests.over(k, d), d.key + " by the way " + take + ": " + k.passed);
                Quests.page(plugin, a, k);
                if (d.stages.stream().anyMatch(s -> s.ways.stream().anyMatch(w -> w.kind.equals("work")))) assertEquals(take % 2 == 0, !ShelterAi.st.tunnel.isEmpty(), "dug on, or left");
            }
        }
        assertEquals(1, Diplomacy.st.favours.values().stream().mapToInt(x -> x).sum(), "the bargain of the second time");
        Diplomacy.st.favours.clear();
    }
}
