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
    private final java.util.Set<String> pools = new java.util.HashSet<>(WildGenes.POOLS.keySet());   // a quest's own beasts leave with the test
    static final String WELL = """
            {"foes": [], "quests": [
             {"key": "well", "name": "The well", "level": 1, "when": "dug", "starts": "Something drips.",
              "stages": [
               {"id": "hole", "side": "Below", "name": "The hole", "text": "{group} found it.", "done": "{group} went down first.", "size": 0.5, "ways": [
                 {"kind": "deal", "button": "Go quietly", "text": "ask {group}", "passes": ["+quiet"], "mood": {"his": 10, "others": -5}, "brings": {"Medicine|2|Antiseptic": 6}}]},
               {"id": "rats", "side": "Below", "after": ["hole"], "name": "What lives there", "text": "Teeth.", "done": "Quiet now.", "size": 1, "ways": [
                 {"kind": "fight", "foe": "creature:rats", "den": "drift", "count": 3, "button": "Go in", "text": "all of you"}]},
               {"id": "on", "side": "Below", "after": ["hole"], "name": "Farther", "text": "It goes on.", "done": "Air.", "size": 1, "ways": [
                 {"kind": "work", "recipe": "drive-a-drift", "count": 2, "button": "Dig on", "text": "a job of the base's", "den": "", "room": {"name": "The well room", "m2": 25}, "out": "down the well and up the hill"}]}],
              "end": {"text": "That was the well.", "size": 0.5}},
             {"key": "counted", "name": "Counted", "level": 1, "when": "day:10", "starts": "One too many.",
              "stages": [
               {"id": "set", "side": "The set", "name": "The set", "text": "Dead.", "done": "It hums.", "size": 0.5, "ways": [
                 {"kind": "works", "building": "Radio station", "button": "Mend it", "text": "as any room"},
                 {"kind": "deal", "marked": "well:+quiet", "button": "Out of spare parts", "text": "enough for it", "building": "Radio station", "mend": 40, "passes": ["+swept"]}]},
               {"id": "rats", "side": "Below", "after": ["set"], "name": "Teeth", "text": "Fat.", "done": "Quiet.", "size": 1, "ways": [
                 {"kind": "fight", "foe": "creature:rats", "den": "drift", "count": 1, "button": "Go in", "text": "all of you"}]},
               {"id": "gap", "side": "Below", "after": ["rats"], "name": "Where from", "text": "Somewhere.", "from": 12, "done": "A gap.", "size": 1, "ways": [
                 {"kind": "walk", "den": "drift", "button": "Walk to its end", "text": "with a lamp", "room": {"name": "The passage", "m2": 30}}]}],
              "end": {"text": "Counted.", "size": 0.5}},
             {"key": "voices", "name": "The voices", "level": 1, "when": "account:communication", "starts": "Somebody types.",
              "stages": [
               {"id": "hello", "side": "The line", "name": "Hello", "text": "They wait.", "done": "They answer.", "size": 0.5, "ways": [
                 {"kind": "deal", "radio": true, "with": "community:villages", "button": "Answer", "text": "a word", "rep": {"community:villages": 10}}]}],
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
        WildGenes.POOLS.keySet().retainAll(pools);
        Quests.defs.clear(); Quests.foes.clear(); Quests.kept.clear(); Quests.file = null; Quests.defsFile = null;
        Production p = plugin.production;
        p.prologue = false; p.buildings.clear(); p.spaces.clear(); p.shelterStocked = false; p.save();
        plugin.base.pools.clear();
        Population q = plugin.roster.pop;
        q.groups.clear(); q.people.clear(); q.laws.clear(); q.offices.clear(); q.plots.clear(); q.leader = ""; q.worldHours = 0;
        plugin.roster.save();
        ShelterAi.reset(); ShelterStory.reset(); ShelterPeople.reset();
        Drift.place = null; Drift.walking.clear();
        Arena.use = null; Arena.current = null;
        FightSchool.RUNS.clear(); Loot.clear();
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
    void theSheltersRadio() {
        ShelterAi.st.in.add(ShelterAi.COMMUNICATION);
        Quests.shelter(plugin);
        Quests.Kept k = kept("voices");
        Quests.Stage s = Quests.def(k).stages.get(0);
        assertTrue(Affairs.deal(k, s, s.ways.get(0), plugin.character(a)).startsWith("! over the radio, and ours does not work"));
        radio().condition = 40;
        ShelterAi.st.in.remove(ShelterAi.COMMUNICATION);
        assertTrue(Affairs.deal(k, s, s.ways.get(0), plugin.character(a)).startsWith("! over the radio: the communication account"));
        ShelterAi.st.in.add(ShelterAi.COMMUNICATION);
        assertEquals("They answer.", Affairs.deal(k, s, s.ways.get(0), plugin.character(a)));
        assertEquals(10, Reputation.of("community:villages"));
        // the next step named, and no empty "What now" while it only comes with the days
        assertEquals("What now: Hello.", Quests.now(List.of(s)));
        assertEquals("", Quests.now(List.of()));
        // outside: in person, or by radio as any other
        plugin.production.prologue = false;
        assertTrue(Affairs.wants(plugin.character(a), s.ways.get(0)).startsWith("with "));
    }

    private Production.Building radio() { return plugin.production.buildings.stream().filter(x -> x.kind.equals("Radio station")).findFirst().orElseThrow(); }

    private Quests.Kept counted() {
        plugin.roster.pop.worldHours = plugin.production.prologueStart + 8 * 24;
        Quests.shelter(plugin);
        assertNull(kept("counted"), "the ninth day");
        plugin.roster.pop.worldHours += 24;
        Quests.shelter(plugin);
        return kept("counted");
    }

    @Test
    void aRoomMendedPassesItsStep() {
        Quests.Kept k = counted();
        assertEquals(0, radio().condition, "the shelter's radio starts dead");
        Quests.works(plugin);
        assertFalse(k.passed.containsKey("set"));
        Quests.Way w = Quests.def(k).stages.get(0).ways.get(1);
        assertTrue(Affairs.past(k, w), "nothing of it while no other quest has left the mark");
        radio().condition = 3;
        Quests.shelter(plugin);
        assertTrue(k.passed.containsKey("set"), "however it was mended");
    }

    @Test
    void aMarkOfAnotherQuestOpensAWayThatMendsTheRoom() {
        Quests.Kept k = counted();
        plugin.production.addSpace("dug1", "New room", 10, false, true);
        Quests.shelter(plugin);
        kept("well").passed.put("+quiet", "quietly");
        Quests.Stage s = Quests.def(k).stages.get(0);
        assertFalse(Affairs.past(k, s.ways.get(1)));
        assertFalse(Quests.marked("+swept"));
        assertEquals("It hums.", Affairs.deal(k, s, s.ways.get(1), plugin.character(a)));
        assertEquals(40, radio().condition);
        assertTrue(Quests.marked("+swept"), "what one quest leaves is everybody's");
    }

    @Test
    void theGapIsSeenByWhoComesNear() {
        Arena.use = world;
        Quests.Kept k = counted();
        k.passed.put("set", "x");
        // in the fight: the mark waits for the fight won
        Quests.Def d = Quests.def(k);
        assertTrue(Drift.enter(plugin, a, k, d.stages.get(1).ways.get(0)).startsWith("AMBUSHED"));
        assertEquals(2, Affairs.wait(k, d.stages.get(2)), "the tenth day: not before the twelfth");
        plugin.roster.pop.worldHours += 48;
        assertEquals(0, Affairs.wait(k, d.stages.get(2)));
        Drift.tick();
        assertFalse(k.passed.containsKey(Drift.MARK), "not from the way in");
        a.teleport(new org.bukkit.Location(world, Drift.X0 + Drift.GAP_X + 0.5, Arena.Y, Drift.Z0 + Drift.GAP_FROM + 2.5));
        Drift.tick();
        assertTrue(k.passed.containsKey(Drift.MARK));
        assertFalse(k.passed.containsKey("gap"), "the rats first");
        Quests.onFight(List.of(a), List.of("creature:rats"), true);
        assertTrue(Quests.over(k, d), "won, and the gap already seen: " + k.passed);
        assertTrue(plugin.production.spaces.stream().anyMatch(s -> s.name.equals("The passage")));
        plugin.battle.stop(a);
    }

    @Test
    void afterTheFightTheyWalkThere() {
        Arena.use = world;
        Quests.Kept k = counted();
        k.passed.put("set", "x");
        k.passed.put("rats", "x");
        plugin.roster.pop.worldHours += 48;
        org.bukkit.Location home = a.getLocation().clone();
        Prologue.menu(plugin, a);
        click("Side quest: Counted");
        clickAndClose("Walk to its end");
        assertTrue(a.getLocation().getX() >= Drift.X0 && !plugin.battle.inBattle(a), "in the drift, and no fight");
        Drift.tick();
        assertFalse(k.passed.containsKey("gap"));
        a.teleport(new org.bukkit.Location(world, Drift.X0 + Drift.GAP_X + 0.5, Arena.Y, Drift.Z0 + Drift.GAP_FROM + 2.5));
        Drift.tick();
        assertEquals(Drift.HOW, k.passed.get("gap"));
        assertEquals(Material.AIR, world.getBlockAt(Drift.X0 + Drift.GAP_X, Arena.Y + 1, Drift.Z0 + Drift.GAP_FROM - 1).getType(), "open to the eye");
        assertEquals(Material.COBBLESTONE_SLAB, world.getBlockAt(Drift.X0 + Drift.GAP_X, Arena.Y + 1, Drift.Z0 + 1).getType(), "and too low for a man");
        a.teleport(new org.bukkit.Location(world, Drift.X0 + 16.5, Arena.Y, Drift.Z0 + Drift.SIZE - 0.5));
        Drift.tick();
        assertTrue(a.getLocation().distance(home) < 0.1 && Drift.walking.isEmpty(), "out by the way in");
    }

    /** The 285th: the passage on the real map: the way in opened, the fight there and nobody sent back from it, the metres dug by the job's runs, the gap walled up, a new prologue as it was. */
    @Test
    void onTheRealMapTheWorldItselfChanges() throws Exception {
        Path dir = Files.createTempDirectory("drift");
        Files.writeString(dir.resolve("drift.json"), """
                {"worlds": ["nowhere", "%s"], "opens": [[100, 70, 100, "bricks"]], "lamps": [[101, 70, 101, "lantern"]], "gap": [100, 71, 80], "field": [90, 70, 40, 60, 80],
                 "party": [[100, 70, 104], [101, 70, 104]], "far": [[100, 70, 90], [102, 70, 90]], "ring": [[100, 70, 98], [102, 70, 98]],
                 "runs": [[[100, 70, 79, "air", "gravel"]], [[100, 70, 78, "air", "stone"]]], "walled": [[100, 71, 80, "bricks", "air"]], "heap": [[102, 70, 82, "air", "cobblestone"]]}""".formatted(world.getName()));
        for (int x = 92; x < 112; x++) for (int z = 72; z < 108; z++) world.getBlockAt(x, 69, z).setType(Material.STONE);
        Drift.load(dir);
        Quests.Kept k = counted();
        k.passed.put("set", "x");
        Drift.shape();
        assertEquals(Material.AIR, world.getBlockAt(100, 70, 100).getType(), "its step stands open: so does the way in");
        assertEquals(Material.LANTERN, world.getBlockAt(101, 70, 101).getType());
        Quests.Def d = Quests.def(k);
        assertTrue(Drift.enter(plugin, a, k, d.stages.get(1).ways.get(0)).startsWith("AMBUSHED"));
        assertEquals(100.5, a.getLocation().getX(), 0.6, "on the real map");
        plugin.battle.stop(a);
        assertEquals(104, a.getLocation().getBlockZ(), "and there he stays");
        assertTrue(Drift.walking.isEmpty(), "he was in this world before");
        a.teleport(new org.bukkit.Location(world, 100.5, 70, 84.5));
        Drift.tick();
        assertTrue(k.passed.containsKey(Drift.MARK), "the gap seen");
        Quests.fresh();
        assertEquals(Material.BRICKS, world.getBlockAt(100, 70, 100).getType(), "a new prologue: bricked up again");
        // the job's runs are metres
        Quests.kept.clear();
        plugin.production.addSpace("dug1", "New room", 10, false, true);
        Quests.shelter(plugin);
        Quests.Kept w = kept("well");
        w.passed.put("hole", "x"); w.passed.put("rats", "x");
        Quests.kept.removeIf(x -> x != w);
        Quests.ran("drive-a-drift");
        assertEquals(Material.AIR, world.getBlockAt(100, 70, 79).getType(), "the first run");
        assertEquals(Material.STONE, world.getBlockAt(100, 70, 78).getType(), "the second still rock");
        Quests.ran("drive-a-drift");
        assertTrue(w.passed.containsKey("on"));
        assertEquals(Material.COBBLESTONE, world.getBlockAt(102, 70, 82).getType(), "the foot of the fall lies as it fell");
        w.passed.put(Drift.CLEARED, "x");
        Drift.shape();
        assertEquals(Material.AIR, world.getBlockAt(102, 70, 82).getType(), "and is cleared by whoever lifts the stones (the 286th)");
        w.passed.put(Drift.WALLED, "x");
        Drift.shape();
        assertEquals(Material.BRICKS, world.getBlockAt(100, 71, 80).getType());
    }

    @Test
    void whatWasToldInTheOpenIsKnownWhenTheDoorOpens() {
        Quests.Kept k = counted();
        Quests.Way w = new Quests.Way();
        w.treaty = new Quests.Pact(); w.treaty.with = "community:villages"; w.treaty.kinds = List.of("trade", "defensive");
        w.book = new Hauls.Book(); w.book.title = "Two pages"; w.book.tier = 2; w.book.kind = Hauls.SKILL; w.book.skill = "Medicine";
        Affairs.bring(k, Quests.def(k), w, "x");
        assertEquals(1, Diplomacy.treaties(Diplomacy.US, "community:villages").size(), "the trade pact; a defensive one wants +20 (06c)");
        Reputation.values.put("community:villages", 20);
        Affairs.bring(k, Quests.def(k), w, "x");
        assertEquals(2, Diplomacy.treaties(Diplomacy.US, "community:villages").size(), "signed once each");
        Hauls.Book b = Hauls.book(plugin.production, "Two pages");
        assertEquals("Medicine", b.skill);
        assertEquals(1, plugin.production.library.stream().filter(x -> x.title.equals("Two pages")).count());
        Diplomacy.st.treaties.clear(); plugin.production.library.remove(b);
        Quests.opened(plugin);
        assertTrue(Raids.st.told.isEmpty(), "they said nothing");
        k.passed.put("+told", "x");
        Quests.opened(plugin);   // nobody hostile in reach of a test's base: nobody hears it
        assertTrue(Raids.st.told.isEmpty());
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
        click("Go in");
        assertTrue(page().text().contains("Before you go in") || page().labels().contains("Go in as you are"), "first what he has with him: " + page().labels());
        assertNull(Arena.current, "nobody is in there yet");
        clickAndClose("Go in as you are");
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

    private static org.bukkit.inventory.ItemStack made(String category, String name, int n) { return Items.made(Production.design(category, name), n, 90); }

    private void round(int n) { Battle.State s = plugin.battle.state(a); s.fight.round = s.round = n; }

    /** The 289th: the shelter's first fight teaches it: what they have with them, one thing at a time in his own turns, what is left to do after it. */
    @Test
    void theFirstFightTeachesFighting() {
        Arena.use = world;
        plugin.production.addSpace("dug1", "New room", 10, false, true);
        Quests.shelter(plugin);
        Quests.Kept k = kept("well");
        Affairs.deal(k, Quests.def(k).stages.get(0), Quests.def(k).stages.get(0).ways.get(0), plugin.character(a));
        Quests.Way w = Quests.def(k).stages.get(1).ways.get(0);
        var inv = a.getInventory();
        inv.clear();
        inv.setItem(1, null);
        FightSchool.before(a, k, w);
        assertTrue(page().labels().containsAll(List.of("Go in as you are", "Assemble items to take out", "Look again")), page().labels().toString());
        assertTrue(page().text().contains("nothing but your fists") && page().text().contains("The store's parts make spears"), page().text());
        inv.setItem(0, made("Spears", "Metal spear", 1));
        inv.setItem(1, made("Knives", "Combat knife", 1));
        inv.setItem(2, Items.make("gear:Stimpak", 2));
        // somebody near him with nothing in his hands comes along, and everybody is told
        PlayerMock c = hero("Hero3", "G3", 3.5);
        c.getInventory().clear();
        said(c);
        click("Look again");
        assertFalse(page().text().contains("nothing but your fists"), page().text());
        assertTrue(page().text().contains("Hero3 comes along: look at the right hand"), page().text());
        assertTrue(said(c).contains("is about to go in"));
        c.teleport(c.getLocation().add(300, 0, 0));
        assertEquals(List.of(a), Travel.party(a), "he stays behind");
        click("Look again");
        said(a);
        clickAndClose("Go in");
        FightSchool.Run r = FightSchool.RUNS.get(a.getUniqueId());
        Battle.State s = plugin.battle.state(a);
        Character me = plugin.character(a);
        assertNotNull(r, "the lesson has begun");
        assertEquals(1, r.step, "his turn: the first blow");
        assertTrue(said(a).contains("Strike: walk up to one of them"), "a spear is no gun");
        FightSchool.look(a);
        assertEquals(1, r.step, "nothing done yet");
        s.attacked = true; FightSchool.look(a);
        assertEquals(2, r.step, "then the end of a turn");
        s.enemyTurn = true; FightSchool.look(a);
        assertEquals(-1, r.step, "theirs: he waits");
        // bitten half dead: the Stimpak before anything else
        me.hp = Math.max(1, me.hpMax() / 3);
        s.enemyTurn = false; s.attacked = false; round(2); FightSchool.look(a);
        assertEquals(0, r.step);
        s.used.merge("stim", 1, Integer::sum); me.hp = me.hpMax(); FightSchool.look(a);
        assertEquals(3, r.step, "where to stand");
        a.teleport(a.getLocation().add(1, 0, 0)); FightSchool.look(a);
        assertEquals(4, r.step, "another way to use it");
        round(4); FightSchool.look(a);
        assertEquals(5, r.step, "two turns without it: the next thing");
        inv.setHeldItemSlot(1); FightSchool.look(a);
        assertEquals(6, r.step);
        Menus.fightActions(a); FightSchool.look(a);
        assertEquals(FightSchool.FIRST.size(), r.step);
        assertTrue(said(a).contains("The rest of this one is yours"));
        // the end: the wounds, the field, the weapon
        for (Battle.Target t : Arena.current.targets.values()) { t.hp = 0; t.dead = true; t.touched = t.byParty = true; }
        assertTrue(plugin.battle.checkOver(a, s, me));
        assertTrue(said(a).contains("(Actions: The field)"), "no Travel page in a shut shelter");
        plugin.battle.stop(a);
        assertTrue(FightSchool.RUNS.isEmpty());
        server.getScheduler().performTicks(40);
        assertTrue(page().text().contains("A fight is over when three things are done"), page().text());
        assertFalse(page().labels().stream().anyMatch(l -> l.startsWith("Wash your wounds")), "no wound");
        // two bites, one litre: one of them is washed out, the other waits for the next
        Wounds.open(me, "bite", false); Wounds.open(me, "bite", false);
        inv.addItem(Items.make("thing:Water|2|1|Boiled water", 1));
        FightSchool.after(a);
        assertTrue(page().text().contains("You have 2 open wounds: up to 40 %"), page().text());
        click("Wash your wounds out (2)");
        assertEquals(1, me.openWounds.stream().filter(x -> x.irrigated).count());
        assertTrue(said(a).contains("a wound washed out with clean water: the infection roll 40 → 15 %"));
        assertTrue(page().text().contains("Nothing to clean them with"), page().text());
        click("The field: " + Drift.LEAST + " bodies");
        assertTrue(page().labels().contains("Leave the field"));
        Menus.actions(a);
        click("The field: " + Drift.LEAST + " bodies");
        Loot.clear();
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

    /** A walled-up room of the base's nobody knows of: no page names it while a side quest keeps it, and the quest opens that one, not a new one beside it. */
    @Test
    void aRoomNobodyKnowsOfIsOpenedByItsQuest() {
        Production p = plugin.production;
        Production.Space s = p.space("reserve");
        assertTrue(s.sealed);
        Works.spaces(a);
        assertTrue(page().labels().contains("Break open: " + s.name), "no quest keeps it: as it was");
        Quests.defs.get("well").hides = "reserve";
        double all = p.spaces.stream().filter(x -> !x.outdoors).mapToDouble(x -> x.floor).sum();
        for (boolean begun : new boolean[]{false, true}) {
            if (begun) { p.addSpace("dug1", "New room", 10, false, true); all += 10; Quests.shelter(plugin); assertNotNull(kept("well")); }
            Works.spaces(a);
            assertTrue(page().labels().stream().noneMatch(l -> l.startsWith("Break open")) && !page().text().contains(s.name), page().text());
            assertTrue(page().text().contains(" of " + Txt.f(all - s.floor) + " m2"), "not even in the sum");
        }
        Quests.Kept k = kept("well");
        Quests.Way w = Quests.def(k).stages.get(0).ways.get(0);
        w.room = new Quests.Room();
        w.room.space = "reserve"; w.room.name = "The uncounted room"; w.room.m2 = 12;
        int n = p.spaces.size();
        double free = p.freeFloor();
        assertFalse(Affairs.deal(k, Quests.def(k).stages.get(0), w, plugin.character(a)).startsWith("!"));
        assertEquals(n, p.spaces.size(), "no second room");
        assertEquals(free + s.floor, p.freeFloor(), 1e-9);
        Works.spaces(a);
        assertTrue(page().text().contains("The uncounted room: 56 m2, 56 m2 free"), page().text());
        // a new prologue: walled up again, and nobody knows of it
        p.prologue = false;
        Prologue.start(plugin, true);
        s = p.space("reserve");
        assertTrue(s.sealed && s.name.equals("The sealed reserve") && Quests.hidden(p, s));
        // the year over and the quest never begun: nobody will ever open it but they themselves
        s.sealed = true;
        Quests.kept.clear();
        assertTrue(Quests.hidden(p, s));
        p.prologue = false;
        assertFalse(Quests.hidden(p, s));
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
        assertEquals(5, ours.size(), ours.toString());
        Character c = plugin.character(a);
        for (String s : List.of("Engineering", "Survival", "Sneak", "Leadership", "Rhetorics", "Economy", "Medicine", "Computer Science")) c.points[Rules.skillIndex(s)] += 120;
        plugin.production.addSpace("dug1", "New room", 10, false, true);
        ShelterAi.st.in.addAll(List.of(ShelterAi.AUDITOR, ShelterAi.COMMUNICATION));
        plugin.roster.pop.worldHours = plugin.production.prologueStart + 40 * 24;
        for (int take = 0; take < 3; take++) {
            Quests.kept.clear();
            ShelterAi.st.tunnel = "";
            radio().condition = 0;
            Quests.shelter(plugin);
            assertEquals(5, Quests.kept.size());
            for (Quests.Kept k : List.copyOf(Quests.kept)) {
                Quests.Def d = Quests.def(k);
                assertEquals(List.of(), Affairs.errors(d));
                assertFalse(new com.google.gson.Gson().toJson(d).contains("{group}"), d.key);
                for (int n = 0; n < 40 && !Quests.over(k, d); n++) {
                    Quests.page(plugin, a, k);
                    assertFalse(page().text().isBlank());
                    List<Quests.Stage> open = Quests.open(k, d);
                    if (open.isEmpty()) { k.since -= 30; plugin.roster.pop.worldHours = plugin.production.prologueStart + 350 * 24; continue; }   // somebody's message is still on its way
                    Quests.Stage s = open.get(0);
                    List<Quests.Way> can = s.ways.stream().filter(x -> !Affairs.past(k, x)).toList();
                    Quests.Way w = can.get(take % can.size());
                    String r;
                    if (w.kind.equals("fight")) { Quests.onFight(List.of(a), List.of(w.foe), true); r = ""; }
                    else if (w.kind.equals("walk")) { Quests.gap(k); r = ""; }
                    else if (w.kind.equals("works")) { radio().condition = 50; Quests.works(plugin); r = ""; }
                    else if (w.kind.equals("work")) { r = ""; for (int i = 0; i < w.count; i++) r = Quests.ran(w.recipe); }
                    else if (!w.at.isEmpty()) r = Quests.stageDone(k, d, s, w, "there in person");
                    else { if (w.radio) radio().condition = Math.max(1, radio().condition); r = Affairs.deal(k, s, w, c); }
                    assertFalse(r.startsWith("!"), d.key + "/" + s.id + ": " + r);
                    assertTrue(Affairs.passed(k, s.id), d.key + "/" + s.id);
                }
                assertTrue(Quests.over(k, d), d.key + " by the way " + take + ": " + k.passed);
                Quests.page(plugin, a, k);
                if (d.stages.stream().anyMatch(s -> s.ways.stream().anyMatch(w -> w.kind.equals("work")))) assertEquals(take % 2 == 0, !ShelterAi.st.tunnel.isEmpty(), "dug on, or left");
            }
        }
        assertEquals(2, Diplomacy.st.favours.values().stream().mapToInt(x -> x).sum(), "the bargain of the second time, with two of them");
        Diplomacy.st.favours.clear();
    }
}
