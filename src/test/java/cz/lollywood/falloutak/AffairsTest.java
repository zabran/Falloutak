package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;

import static cz.lollywood.falloutak.Diplomacy.US;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** The 239th: a hidden quest of several sides at once ({@link Affairs}), on a made-up one (the real ones are the server's alone). */
class AffairsTest extends MockGame {
    static final String V = "community:villages", R = "raiders:pond";
    /** A bridge two peoples quarrel over: the raiders first, the villages beside them; who was not asked breaks it later. */
    static final String BRIDGE = """
            {"foes": [], "quests": [{"key": "bridge", "name": "The bridge", "level": 2, "starts": "Nobody crosses.", "reward": {"community:villages": 10},
             "stages": [
              {"id": "why", "side": "The raiders", "name": "Why", "text": "They will not say.", "done": "They are afraid.", "size": 1, "ways": [
                {"kind": "deal", "dear": "raiders:pond", "button": "{name} tells you", "text": "somebody fond of you"},
                {"kind": "deal", "with": "raiders:pond", "skill": "Rhetorics", "need": 60, "button": "Ask them", "text": "till they talk"},
                {"kind": "deal", "taken": "raiders:pond", "button": "By force", "text": "their seats", "passes": ["yes"]}]},
              {"id": "yes", "side": "The raiders", "after": ["why"], "name": "Their word", "text": "Bring it.", "done": "They nod.", "size": 1, "ways": [
                {"kind": "deal", "with": "raiders:pond", "standing": {"raiders:pond": 20}, "button": "Your word", "text": "they know you", "rep": {"raiders:pond": 5}, "toll": {"raiders:pond": 0.25},
                 "pairs": [{"a": "raiders:pond", "b": "community:villages", "by": 30}], "owes": "a barrel of beer"}]},
              {"id": "friends", "side": "The villages", "until": "open", "name": "The villages asked", "text": "Ask them first.", "done": "They will help.", "size": 1, "ways": [
                {"kind": "check", "skill": "Economy", "need": 40, "button": "Show them the sum"}]},
              {"id": "open", "side": "The bridge", "after": ["yes"], "name": "The bridge mended", "text": "Planks.", "done": "It holds.", "size": 1, "ways": [
                {"kind": "deliver", "with": "community:villages", "give": "Planks", "count": 2, "button": "Bring planks"}]},
              {"id": "broken", "side": "The villages", "after": ["open"], "skip": ["friends"], "name": "Somebody saws it", "text": "Who?", "done": "It was they.", "size": 1, "ways": [
                {"kind": "deal", "skill": "Survival", "need": 50, "button": "Follow the sawdust", "text": "it leads home"}]}],
             "end": {"text": "People cross.", "size": 1, "pairs": [{"a": "raiders:pond", "b": "community:villages", "by": 10}]}}]}
            """;

    private final java.util.Set<String> pools = new java.util.HashSet<>(WildGenes.POOLS.keySet());   // a quest's own beasts leave with the test

    @BeforeEach
    void setUp() throws Exception {
        Diplomacy.st = new Diplomacy.State();
        Diplomacy.clock = () -> 10;
        Reputation.values.clear(); Reputation.pairs.clear(); Reputation.ledger.clear();
        Travel.use(WorldMapTest.fixture());
        Travel.here("Roadside");
        load(BRIDGE);
    }

    @AfterEach
    void after() { WildGenes.POOLS.keySet().retainAll(pools); Quests.defs.clear(); Quests.foes.clear(); Quests.kept.clear(); Quests.file = null; Quests.defsFile = null; Travel.map = null; Travel.scene.clear(); }

    private static void load(String json) throws Exception {
        Path dir = Files.createTempDirectory("affair");
        Files.writeString(dir.resolve("quests.json"), json);
        Quests.load(dir);
    }

    private Quests.Kept take(PlayerMock p) { return Quests.take(p, plugin.character(p), Quests.defs.get("bridge")); }

    private static void meet(String f) {
        Travel.scene.clear();
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(new WorldMap.Kind(f, "they", 1, 1, 0, new double[]{1, 1, 1, 1}, "talk", 6, 0, 30, 6), "talk", 6), true));
    }

    private static List<String> open(Quests.Kept k) { return Quests.open(k, Quests.def(k)).stream().map(s -> s.id).toList(); }

    @Test
    void severalSidesStandOpenAndEachWantsItsOwn() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        c.points[Rules.skillIndex("Rhetorics")] = 0;
        c.points[Rules.skillIndex("Economy")] = 0;
        Quests.Kept k = take(p);
        assertEquals(List.of("why", "friends"), open(k));
        Quests.page(plugin, p, k);
        String t = page().text();
        assertTrue(t.contains("The raiders:") && t.contains("The villages:") && t.contains("The bridge: later."), t);
        assertTrue(t.contains("nobody among them is fond of you") && t.contains("or by radio") && t.contains("their seats still stand") | t.contains("nobody knows where their seats are"), "each with its reason: " + t);
        meet(R);
        Quests.page(plugin, p, k);
        click("Ask them");
        assertTrue(page().text().contains("you tried: again in 7 days"), "below the need a roll, and it failed: " + page().text());
        k.tried.clear();
        c.points[Rules.skillIndex("Rhetorics")] += 200;
        Quests.page(plugin, p, k);
        click("Ask them");
        assertEquals(List.of("yes", "friends"), open(k));
        assertTrue(page().text().contains("they must think better of you") || page().text().contains("must think better of you (+0 of +20)"), page().text());
        Reputation.values.put(R, 30);
        Quests.page(plugin, p, k);
        click("Your word");
        assertEquals(35, Reputation.raw(R));
        assertEquals(30, Diplomacy.raw(R, V), "what they think of each other");
        assertEquals(0.25, Diplomacy.tollShare(R));
        assertEquals(List.of("a barrel of beer"), k.owed);
        assertTrue(page().text().contains("Promised: a barrel of beer") && page().text().contains("The raiders: settled."), page().text());
    }

    @Test
    void whoWasAskedBeforeDoesNotBreakItLater() {
        for (boolean asked : new boolean[]{true, false}) {
            Quests.kept.clear();
            PlayerMock p = player();
            Character c = plugin.character(p);
            c.points[Rules.skillIndex("Economy")] += 200;
            Quests.Kept k = take(p);
            Quests.Def d = Quests.def(k);
            if (asked) { Quests.page(plugin, p, k); click("Show them the sum"); assertTrue(k.passed.containsKey("friends")); }
            Quests.stageDone(k, d, d.stages.get(0), null, "test");
            Quests.stageDone(k, d, d.stages.get(1), null, "test");
            meet(V);
            Items.give(p, Items.storeId("Wood", 2, 1, "Planks"), 2);
            Quests.page(plugin, p, k);
            click("Bring planks");
            assertTrue(k.passed.containsKey("open"), said(p));
            assertEquals(asked, Quests.over(k, d));
            assertEquals(asked ? List.of() : List.of("broken"), open(k), "the one not asked breaks it; and it is too late to ask");
            if (!asked) {
                c.points[Rules.skillIndex("Survival")] += 200;
                Quests.page(plugin, p, k);
                click("Follow the sawdust");
                assertTrue(Quests.over(k, d));
            }
            assertTrue(page().text().contains("People cross."), page().text());
            assertEquals(10, Reputation.raw(V), "the end's reward once");
            Reputation.values.clear();
        }
    }

    @Test
    void byForceSettlesTheWholeSide() {
        PlayerMock p = player();
        Quests.Kept k = take(p);
        Quests.Def d = Quests.def(k);
        Quests.Way w = d.stages.get(0).ways.get(2);
        List<WorldMap.Src> seats = Travel.map.bases.stream().filter(s -> !s.lair && R.equals(s.type + ":" + s.group) && s.kind.equals("seat")).toList();
        if (seats.isEmpty()) { WorldMap.Src s = new WorldMap.Src("x", "seat", "pond", "raiders", 3, 3, 20, 0, 6, 8, false, false); Travel.map.bases.add(s); seats = List.of(s); }
        assertTrue(Affairs.wants(plugin.character(p), w).contains("their seats still stand (" + seats.size() + " of " + seats.size() + ")"));
        for (WorldMap.Src s : seats) s.cleared = true;
        assertEquals("", Affairs.wants(plugin.character(p), w));
        Quests.page(plugin, p, k);
        click("By force");
        assertEquals(List.of("friends", "open"), open(k));
    }

    @Test
    void somebodyFondOfHimAndTheRadioHelp() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        Quests.Kept k = take(p);
        Quests.Stage s = Quests.def(k).stages.get(0);
        Diplomacy.ourRadio = () -> true;
        assertFalse(Affairs.with(R));
        Diplomacy.st.radios.add(R);
        assertTrue(Affairs.with(R), "their radio and ours");
        Diplomacy.ourRadio = () -> false;
        assertFalse(Affairs.with(R));
        Dears.Dear d = Dears.make(c, R, "", "fighters", false, new Random(3));
        d.liking = Dears.FOND - 1;
        assertFalse(Affairs.wants(c, s.ways.get(0)).isEmpty());
        d.liking = Dears.FOND;
        Quests.page(plugin, p, k);
        click(d.name + " tells you");
        assertTrue(k.passed.containsKey("why"));
    }

    @Test
    void theGmPassesTakesBackAndSeesAPromiseKept() {
        PlayerMock p = player();
        p.setOp(true);
        Quests.Kept k = take(p);
        Quests.page(plugin, p, k);
        click("GM: passed: Why");
        assertTrue(k.passed.containsKey("why"));
        click("GM: a step back");
        click("Why");
        assertFalse(k.passed.containsKey("why"));
        k.owed.add("a barrel of beer");
        Quests.page(plugin, p, k);
        click("GM: a promise kept");
        click("a barrel of beer");
        assertTrue(k.owed.isEmpty() && page().text().contains("You kept your word: a barrel of beer"));
        Quests.gmPage(plugin, p);
        click(p.getName() + ": the journal");
        assertTrue(page().text().contains("What has happened:"));
    }

    @Test
    void whatWasAgreedOnTheTollHolds() {
        PlayerMock p = player();
        int full = Talks.toll(p);
        assertEquals(full, Talks.toll(p, R));
        Diplomacy.st.tolls.put(R, 0.25);
        assertEquals(Math.round(full * 0.25), Talks.toll(p, R));
        Diplomacy.st.tolls.put(R, 0.0);
        meet(R);
        Talks.talkMenu(plugin, p, Travel.scene.get(0));
        assertTrue(page().text().contains("no toll on this road any more"), page().text());
        clickAndClose("Walk on");
        assertTrue(Travel.scene.isEmpty());
    }

    @Test
    void aTownIsItsOwnPeoplesBeforeAnybodysPatrol() {
        WorldMap.Place q = Travel.map.places.get(0);
        String law = q.name();
        Travel.map.bases.add(new WorldMap.Src("u", "patrol", "union", "patrol", q.i(), q.j(), 50, 0, 6, 20, false, false));
        assertEquals("union", Warehouses.lawAt(law));
        assertEquals("union", Joining.whose(law), "a patrol holds it");
        Diplomacy.st.seats.put("community:own", law);
        assertEquals("community:own", Joining.whose(law));
    }

    @Test
    void theStateIsKeptAndTheDefinitionHoldsTogether() {
        PlayerMock p = player();
        Quests.Kept k = take(p);
        Quests.stageDone(k, Quests.def(k), Quests.def(k).stages.get(0), null, "test");
        Quests.load(Quests.file.getParent());
        assertTrue(Quests.kept.get(0).passed.containsKey("why"));
        Quests.Def d = Quests.defs.get("bridge");
        assertEquals(List.of(), Affairs.errors(d));
        d.stages.get(1).after.set(0, "nobody");
        assertTrue(Affairs.errors(d).toString().contains("no step nobody"));
        d.stages.get(1).after.set(0, "open");
        assertTrue(Affairs.errors(d).toString().contains("stuck"));
    }

    /** 255: envoys on their way, what they ask and bring; whom one serves is counted. */
    static final String CALL = """
            {"foes": [], "quests": [{"key": "call", "name": "The call", "level": 2, "call": "an-achievement", "starts": "You called.",
             "stages": [
              {"id": "one", "side": "The first", "wait": 1, "name": "One", "text": "He is here.", "done": "Gone.", "size": 1, "ways": [
                {"kind": "deal", "pays": {"Machinery|2": 3}, "button": "Pay him", "text": "out of the store", "hands": {"from": "raiders:pond", "job": "fighters", "n": 5}, "passes": ["+serves:raiders:pond"]},
                {"kind": "deal", "button": "No", "text": "he goes"}]},
              {"id": "two", "side": "The second", "wait": 3, "name": "Two", "text": "He is here.", "done": "Gone.", "size": 1, "ways": [
                {"kind": "deal", "law": "rights:a vote", "button": "Our law", "text": "read it", "chest": ["Food|1|3"], "steps": {"raiders:pond": 2}, "passes": ["+serves:community:villages", "+voice"]},
                {"kind": "deal", "button": "No", "text": "he goes"}]},
              {"id": "door", "side": "At the door", "after": ["one", "two"], "name": "Notes", "text": "They ask.", "done": "Settled.", "size": 1, "ways": [
                {"kind": "deal", "most": 1, "button": "Nothing to compare", "text": "one or none"},
                {"kind": "deal", "least": 2, "button": "Let them find out", "text": "both", "served": -20}]}],
             "end": {"text": "Over.", "size": 1}}]}
            """;

    @Test
    void envoysComeOnTheirDaysAskAndBring() throws Exception {
        load(CALL);
        PlayerMock p = player();
        Character c = plugin.character(p);
        Quests.called(p, c, "something else");
        assertTrue(Quests.kept.isEmpty());
        Quests.called(p, c, "an-achievement");
        Quests.called(p, c, "an-achievement");
        assertEquals(1, Quests.kept.size(), "once");
        Quests.Kept k = Quests.kept.get(0);
        Quests.Def d = Quests.def(k);
        assertEquals(List.of(), Affairs.errors(d));
        assertTrue(Affairs.open(k, d).isEmpty(), "nobody is here yet");
        Affairs.page(plugin, p, k);
        c.clock += 24;
        assertEquals(List.of("one"), Affairs.open(k, d).stream().map(s -> s.id).toList());
        assertEquals(2, Affairs.wait(k, d.stages.get(1)));
        Quests.Stage one = d.stages.get(0), two = d.stages.get(1), door = d.stages.get(2);
        plugin.base.takeUnits("Machinery", 2, 0, plugin.base.count("Machinery", 2, 0));
        assertTrue(Affairs.deal(k, one, one.ways.get(0), c).contains("we have 0"));
        plugin.base.addUnits("Machinery", 2, 1, 4);
        Affairs.page(plugin, p, k);
        int heads = plugin.roster.pop.groups.stream().mapToInt(g -> g.heads).sum();
        assertFalse(Affairs.deal(k, one, one.ways.get(0), c).startsWith("!"));
        assertEquals(1, plugin.base.count("Machinery", 2, 0), "paid out of the store");
        assertEquals(heads + 5, plugin.roster.pop.groups.stream().mapToInt(g -> g.heads).sum(), "his five stay with us");
        assertTrue(Affairs.deal(k, two, two.ways.get(0), c).startsWith("!"), "he is still on his way");
        c.clock += 48;
        assertTrue(Affairs.deal(k, two, two.ways.get(0), c).contains("our law first"));
        plugin.roster.pop.laws.put("rights", "a vote");
        int at = Peoples.clock(R).at;
        assertFalse(Affairs.deal(k, two, two.ways.get(0), c).startsWith("!"));
        assertEquals(at + 2, Peoples.clock(R).at, "nearer to what they want");
        plugin.roster.pop.laws.remove("rights");
        assertEquals(List.of(R, V), Affairs.served(k));
        assertTrue(Affairs.wants(k, c, door.ways.get(0)).contains("you serve 2"));
        int was = Reputation.of(R), v = Reputation.of(V);
        assertFalse(Affairs.deal(k, door, door.ways.get(1), c).startsWith("!"));
        assertEquals(was - 20, Reputation.of(R));
        assertEquals(v - 20, Reputation.of(V));
        assertTrue(Affairs.over(k, d));
        d.stages.get(1).ways.get(0).law = "rights:a parade";
        assertTrue(Affairs.errors(d).toString().contains("no such law"));
    }

    @Test
    void theVoiceTellsWhatOneMoreWantsOnceAMonth() throws Exception {
        load(CALL);
        PlayerMock p = player();
        Quests.Kept k = Quests.take(p, plugin.character(p), Quests.defs.get("call"));
        Peoples.People w = new Peoples.People();
        w.name = "the Pond raiders"; w.want = "a bigger pond";
        Peoples.ALL.put(R, w);
        try {
            int n = k.log.size();
            Affairs.month(new Random(1));
            assertEquals(n, k.log.size(), "nobody took the voice in");
            k.passed.put(Affairs.VOICE, "x");
            assertFalse(Peoples.known(null, R));
            Affairs.month(new Random(1));
            assertTrue(k.log.get(k.log.size() - 1).contains("a bigger pond"));
            assertTrue(Peoples.known(null, R));
            Affairs.month(new Random(1));
            assertEquals(n + 1, k.log.size(), "it has nothing more to tell");
        } finally { Peoples.ALL.remove(R); }
    }

    /** The server's own file, where there is one (`FALLOUTAK_QUESTS`): every affair in it can be played to its end by each side's ways. */
    /** The 247th: a way may ask how another quest ended, by a mark it left or did not leave. */
    @Test
    void aWayAsksHowAnotherQuestEnded() throws Exception {
        load("""
            {"quests": [
              {"key": "beast", "level": 1, "name": "The beast", "starts": "A roar.", "stages": [
                {"id": "it", "side": "It", "name": "It", "size": 1, "text": "t", "done": "d", "ways": [
                  {"kind": "deal", "button": "Heal it", "text": "x", "passes": ["+healed"]}, {"kind": "deal", "button": "Leave it", "text": "x", "passes": ["+left"]}]}], "end": {"size": 1, "text": "e"}},
              {"key": "town", "level": 1, "name": "The town", "starts": "A town.", "stages": [
                {"id": "gate", "side": "It", "name": "Gate", "size": 1, "text": "t", "done": "d", "ways": [
                  {"kind": "deal", "quest": "beast:-left", "button": "Open", "text": "x"}, {"kind": "deal", "quest": "beast:+healed", "button": "Wide", "text": "x"}, {"kind": "deal", "quest": "beast", "button": "Any", "text": "x"}]}], "end": {"size": 1, "text": "e"}}]}""");
        PlayerMock p = player();
        Character c = plugin.character(p);
        Quests.Def town = Quests.defs.get("town");
        assertEquals(List.of(), Affairs.errors(town));
        List<Quests.Way> w = town.stages.get(0).ways;
        Quests.Kept b = Quests.take(p, c, Quests.defs.get("beast"));
        for (Quests.Way x : w) assertTrue(Affairs.wants(c, x).startsWith("not before \"The beast\" is done"), "not over yet");
        Quests.Stage it = Quests.def(b).stages.get(0);
        Affairs.deal(b, it, it.ways.get(1), c);
        assertTrue(Quests.over(b, Quests.def(b)));
        assertTrue(Affairs.wants(c, w.get(0)).endsWith("and ended another way"), "it was left where it is");
        assertTrue(Affairs.wants(c, w.get(1)).endsWith("and ended another way"));
        assertEquals("", Affairs.wants(c, w.get(2)));
        Quests.kept.clear();
        b = Quests.take(p, c, Quests.defs.get("beast"));
        Affairs.deal(b, it, it.ways.get(0), c);
        for (Quests.Way x : w) assertEquals("", Affairs.wants(c, x));
        w.get(0).quest = "beast:-lost";
        assertTrue(Affairs.errors(town).get(0).contains("leaves the mark -lost"), String.valueOf(Affairs.errors(town)));
    }

    @Test
    void theServersOwnHoldTogether() throws Exception {
        String f = System.getenv("FALLOUTAK_QUESTS");
        assumeTrue(f != null && Files.exists(Path.of(f)));
        load(Files.readString(Path.of(f)));
        int n = 0;
        for (Quests.Def d : Quests.defs.values()) if (Affairs.is(d)) {
            n++;
            assertEquals(List.of(), Affairs.errors(d));
            for (Quests.Stage s : d.stages) for (Quests.Way w : s.ways) {
                if (!w.skill.isEmpty()) assertTrue(Rules.skillIndex(w.skill) >= 0, s.id + ": " + w.skill);
                assertTrue(w.kind.equals("care") || !Affairs.label(Character.sample("X"), w).isBlank(), s.id);   // a care has no button: its days are counted
            }
        }
        assertTrue(n > 0);
    }
}
