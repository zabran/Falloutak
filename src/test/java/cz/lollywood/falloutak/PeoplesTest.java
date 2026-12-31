package cz.lollywood.falloutak;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** What each people wants, lacks, carries and likes (TODO 115, the 241st). */
class PeoplesTest extends MockGame {
    static final String POND = "raiders:pond", FILE = "{\"raiders:pond\":{\"name\":\"the Pond raiders\",\"want\":\"the ponds of There\",\"shown\":\"whose There is\",\"sells\":[\"Food\"],\"lacks\":[\"Salt\",\"Textile\"],"
            + "\"likes\":[\"horn\"],\"dislikes\":[\"glow\"],\"gun\":60,\"bow\":20,\"melee\":20,\"money\":0.5},\"community:telc\":{\"want\":\"no tribute\",\"lacks\":[\"Rounds\"]}}";

    @BeforeEach
    void read() {
        Peoples.ALL.clear(); Roads.clear();
        Diplomacy.st = new Diplomacy.State(); Diplomacy.file = null; Diplomacy.clock = () -> 100;
        Peoples.read(JsonParser.parseString(FILE).getAsJsonObject());
        Diplomacy.st.heads.put(POND, 800.0);
    }

    @AfterEach
    void none() { Travel.map = null; Travel.file = null; Barter.LANDS.clear(); Peoples.ALL.clear(); Roads.clear(); Diplomacy.st = new Diplomacy.State(); Diplomacy.clock = () -> Reputation.clock.getAsInt(); }

    @Test
    void whatTheyLackMovesTheirClockOnceAWeek() {
        double step = Peoples.step(POND);
        assertEquals(80 * Talks.keepDay(), step, 1e-6, "a tenth of 800 people's keep for a day");
        assertEquals("", Peoples.brought(POND, "Metal", step * 5), "they do not lack it");
        assertEquals("", Peoples.brought(POND, "Salt", step * 0.6));
        int rep = Reputation.of(POND);
        String s = Peoples.brought(POND, "Textile", step * 0.6);
        assertTrue(s.contains("a step toward"), s);
        assertEquals(1, Peoples.clock(POND).at);
        assertEquals(rep + Peoples.THANKS, Reputation.of(POND));
        assertEquals("", Peoples.brought(POND, "Salt", step * 9), "one a week, however much");
        assertEquals(1, Peoples.clock(POND).at);
        Diplomacy.clock = () -> 107;
        assertTrue(Peoples.brought(POND, "Salt", 1).contains("a step toward"), "what was over last week counts now");
        assertEquals(2, Peoples.clock(POND).at);
    }

    @Test
    void reachedOnceAndThanked() {
        Peoples.clock(POND).at = Peoples.STEPS - 1;
        Peoples.clock(POND).ours = 5;
        int rep = Reputation.of(POND);
        String s = Peoples.move(POND, 1);
        assertTrue(s.contains("WITHIN THEIR REACH: the ponds of There"), s);
        assertEquals(rep + Peoples.HELPED, Reputation.of(POND), "who helped a third of the way");
        assertEquals("", Peoples.move(POND, 1), "told once");
        assertEquals("", Peoples.brought(POND, "Salt", 1e9), "they have what they wanted");
        Peoples.clock("community:telc").at = Peoples.STEPS - 1;
        rep = Reputation.of("community:telc");
        Peoples.move("community:telc", 1);
        assertEquals(rep, Reputation.of("community:telc"), "nobody is thanked who did not help");
    }

    @Test
    void theMonthMovesThemByTheirMarket() {
        Diplomacy.st.seats.put(POND, "There");
        Roads.read(JsonParser.parseString("{\"kinds\":[\"Salt\",\"Textile\"],\"prices\":{\"shut\":{\"There\":[-0.9,-0.7]},\"open\":{\"There\":[0.9,0.1]}},\"hubs\":{\"shut\":{},\"open\":{}}}").getAsJsonObject());
        assertEquals(-0.8, Peoples.market(POND), 1e-6);
        Peoples.clock(POND).at = 6;
        Random never = new Random() { @Override public double nextDouble() { return 0.9; } }, always = new Random() { @Override public double nextDouble() { return 0; } };
        Peoples.month(never);
        assertEquals(5, Peoples.clock(POND).at, "nothing they lack comes to them");
        Roads.set(true);
        Peoples.month(always);
        assertEquals(7, Peoples.clock(POND).at, "by itself, and what they lack comes cheap");
        Peoples.clock(POND).lost = true;
        Peoples.month(always);
        assertEquals(7, Peoples.clock(POND).at);
        assertEquals(2, Peoples.clock("community:telc").at, "a people whose market nobody knows only by itself");
    }

    @Test
    void someShowGunsTheyHaveNoRoundsFor() {
        double[] k = Peoples.kit(POND, 0.55);
        assertArrayEquals(new double[]{0.275, 0.325, 0.2}, k, 1e-9);
        assertNull(Peoples.kit("raiders:d1", 0.55), "nobody's row: as before");
        assertNull(Peoples.kit("community:telc", 0.55));
        Random r = new Random(4);
        int[] n = new int[4];
        for (int i = 0; i < 20000; i++) switch (Arena.kitFor(POND, 2, r).key()) { case "raider" -> n[0]++; case Peoples.SHOW -> n[1]++; case "raider-bow" -> n[2]++; default -> n[3]++; }
        assertEquals(0.275, n[0] / 20000.0, 0.01); assertEquals(0.325, n[1] / 20000.0, 0.01); assertEquals(0.2, n[2] / 20000.0, 0.01); assertEquals(0.2, n[3] / 20000.0, 0.01);
        assertEquals(0.15 * 0.5, Peoples.kit(POND, Arena.gunShare(POND, 9))[0], 1e-9, "the rounds run out, the guns stay");
        Arena.Foe show = Arena.FOES.get(Peoples.SHOW), real = Arena.FOES.get("raider");
        assertEquals(real.name(), show.name(), "nobody can tell by the name");
        assertEquals(real.mob(), show.mob());
        assertFalse(show.gun());
        Battle.Target t = Arena.target(show, "x", new Random(1));
        assertTrue(t.melee && t.attack.contains("empty gun"));
        double shown = 0, meant = 0;
        for (int i = 0; i < 200; i++) { shown += Arena.target(show, "x", new Random(i), new Random(i)).xp; meant += Arena.target(real, "x", new Random(i), new Random(i)).xp; }   // in the same clothes
        assertTrue(shown < meant, "less to fear, less to learn: " + shown + " " + meant);
    }

    /** Who speaks: his Rhetorics, no name of his own, no gifts; what was spent is noted. */
    private static Peoples.Speaker speaker(double rhetorics, List<String> spent) {
        return new Peoples.Speaker() {
            public double rhetorics() { return rhetorics; }
            public int envoy(String f) { return 0; }
            public int brings(String f) { return 0; }
            public int word(String f) { spent.add(f); return 0; }
            public String name() { return "Tom"; }
        };
    }

    private static Peoples.Ask ask(String f, String key) { return Peoples.asks(f).stream().filter(x -> x.key().startsWith(key)).findFirst().orElse(null); }

    /** The 270th: "I would say no, not alone, but are much easier to persuade." */
    @Test
    void aWantReachedChangesNothingAloneButThePeopleIsEasierToPersuade() throws Exception {
        Travel.use(WorldMapTest.fixture());
        Travel.map.places.add(new WorldMap.Place("There", 3, 3, "town", "", 900));
        Barter.LANDS.clear();
        String telc = "community:telc", count = "patrol:count";
        Diplomacy.st.seats.put(POND, "There");
        Peoples.read(JsonParser.parseString("{\"raiders:pond\":{\"want\":\"ponds\",\"then\":{\"plenty\":{\"Salt\":0.6},\"subject\":[\"community:telc\",\"vassal\"],\"peace\":1,\"gm\":\"the dam\"}},"
                + "\"community:telc\":{\"want\":\"no tribute\",\"then\":{\"free\":1,\"treaty\":[[\"patrol:count\",\"defensive\"]],\"rep\":[[\"patrol:count\",30]]}}}").getAsJsonObject());
        double salt = Barter.plenty("Salt", Barter.landOf("There")), bare = Diplomacy.acceptance(Diplomacy.US, POND, "trade", false);
        assertEquals(0, Peoples.eased(POND));
        List<String> spent = new java.util.ArrayList<>();
        assertTrue(Peoples.persuade(POND, ask(POND, "market"), speaker(1000, spent)).startsWith("!"), "nothing to sell before they have it");
        Peoples.clock(POND).at = Peoples.STEPS - 1;
        String s = Peoples.move(POND, 1);
        assertTrue(s.contains("WITHIN THEIR REACH: ponds") && s.contains("easier to persuade"), s);
        assertEquals(salt, Barter.plenty("Salt", Barter.landOf("There")), 1e-9, "nothing alone");
        assertNull(Diplomacy.subject(telc));
        assertFalse(Peoples.calm(POND));
        assertEquals(Raids.Will.ASK, Raids.will(POND));
        assertEquals(bare + Peoples.EASED, Diplomacy.acceptance(Diplomacy.US, POND, "trade", false), 1e-9, "every proposal of ours");
        assertEquals(Diplomacy.acceptance(count, POND, "trade", false), Diplomacy.acceptance(count, POND, "trade", false), 1e-9);
        assertEquals(List.of("sell more salt at There", Diplomacy.name(telc) + " bow to " + Diplomacy.name(POND) + " as its vassal", "rob nobody on the road any more"), Peoples.asks(POND).stream().map(Peoples.Ask::text).toList());
        assertTrue(Peoples.then(POND).endsWith("yours: the dam"));
        // the sum: a fifth of the Rhetorics halved, what they give up
        double p0 = Peoples.sum(POND, "", 0, 0, 0, 0, false);
        assertEquals(p0 + 10, Peoples.sum(POND, "", 0, 100, 0, 0, false), 1e-9);
        assertEquals(p0 - Realm.GIVE, Peoples.sum(POND, "", Realm.GIVE, 0, 0, 0, false), 1e-9);
        // refused: nothing done, nothing spent
        Diplomacy.set(Diplomacy.US, POND, -60, "t");
        assertTrue(Peoples.persuade(POND, ask(POND, "peace"), speaker(0, spent)).contains("will not"));
        assertTrue(spent.isEmpty() && !Peoples.calm(POND));
        Diplomacy.set(Diplomacy.US, POND, 60, "t");
        assertFalse(Peoples.persuade(POND, ask(POND, "peace"), speaker(100, spent)).startsWith("!"));
        assertEquals(List.of(POND), spent, "his gifts are gone with the word");
        assertTrue(Peoples.calm(POND));
        assertEquals(Raids.Will.STAY, Raids.will(POND), "no raid, no tribute");
        assertEquals(0, Diplomacy.tollShare(POND), 1e-9, "and no toll");
        assertNull(ask(POND, "peace"), "once");
        Peoples.persuade(POND, ask(POND, "market"), speaker(100, spent));
        assertEquals(Math.min(1, salt + 0.6), Barter.plenty("Salt", Barter.landOf("There")), 1e-9);
        // the third is asked too: Telč to bow, the GM's word; then out of its hands, hard for one whose want is not reached
        Peoples.does(POND, ask(POND, "subject"), "the GM's word");
        assertEquals(POND, Diplomacy.subject(telc).overlord);
        Diplomacy.set(Diplomacy.US, telc, 100, "t");
        int over = Reputation.raw(POND), theirs = Diplomacy.raw(POND, telc);
        assertTrue(Peoples.persuade(telc, ask(telc, "free"), speaker(200, spent)).contains("is free of"));
        assertNull(Diplomacy.subject(telc));
        assertEquals(over - Peoples.UNBOUND, Reputation.raw(POND), "their old lord holds it against us");
        assertEquals(theirs - Peoples.UNBOUND, Diplomacy.raw(POND, telc));
        Diplomacy.set(Diplomacy.US, count, -100, "t");
        assertTrue(Peoples.persuade(telc, ask(telc, "treaty"), speaker(200, spent)).startsWith(Diplomacy.name(count) + " will not"), "both must agree");
        Diplomacy.set(Diplomacy.US, count, 100, "t");
        Peoples.persuade(telc, ask(telc, "treaty"), speaker(200, spent));
        assertNotNull(Diplomacy.treaty(count, telc, "defensive"));
        int rep = Diplomacy.raw(telc, count);
        Peoples.persuade(telc, ask(telc, "rep"), speaker(200, spent));
        assertEquals(Math.min(100, rep + 30), Diplomacy.raw(telc, count));
        assertEquals(List.of(), Peoples.asks(telc));
        assertEquals("", Peoples.then(count), "nobody's row");
        com.google.gson.Gson g = new com.google.gson.GsonBuilder().serializeSpecialFloatingPointValues().create();
        Diplomacy.State again = g.fromJson(g.toJson(Diplomacy.st), Diplomacy.State.class);
        assertTrue(again.calm.contains(POND) && again.plenty.get("There").get("Salt") == 0.6 && again.clocks.get(POND).did.contains("peace"), "saved");
        Peoples.clock(POND).lost = true;
        assertEquals(0, Peoples.eased(POND), "lost for good");
    }

    /** ... and what the player sees and presses: their page, the sum on the button, the thing done and gone from it. */
    @Test
    void thePageHasAButtonForWhatTheyCanBePersuadedTo() throws Exception {
        Travel.use(WorldMapTest.fixture());
        Peoples.read(JsonParser.parseString("{\"raiders:pond\":{\"want\":\"ponds\",\"then\":{\"peace\":1}}}").getAsJsonObject());
        PlayerMock p = player();
        p.setOp(true);
        DiplomacyMenus.faction(p, POND);
        assertFalse(page().labels().stream().anyMatch(l -> l.startsWith("Persuade them")), "nobody knows yet what they want: " + page().labels());
        Peoples.clock(POND).told = true;
        DiplomacyMenus.faction(p, POND);
        String hard = page().labels().stream().filter(l -> l.startsWith("Persuade them: rob nobody on the road any more (")).findFirst().orElseThrow();
        Peoples.clock(POND).at = Peoples.STEPS;
        Peoples.clock(POND).reached = true;
        DiplomacyMenus.faction(p, POND);
        String easy = page().labels().stream().filter(l -> l.startsWith("Persuade them: rob nobody")).findFirst().orElseThrow();
        java.util.function.ToIntFunction<String> sum = l -> Integer.parseInt(l.replaceAll(".*\\(([+-]?\\d+)\\)$", "$1"));
        assertEquals(sum.applyAsInt(hard) + Peoples.EASED, sum.applyAsInt(easy), 1);
        assertTrue(page().text().contains("much easier to persuade: +25"), page().text());
        Diplomacy.set(Diplomacy.US, POND, 100, "t");
        DiplomacyMenus.faction(p, POND);
        click(page().labels().stream().filter(l -> l.startsWith("Persuade them: rob nobody")).findFirst().orElseThrow());
        assertTrue(Peoples.calm(POND));
        assertFalse(page().labels().stream().anyMatch(l -> l.startsWith("Persuade them")), "done: gone from the page");
    }

    /** ... and the raiders', out of their group's own list (with the one fight sim). */
    @Test
    void aRaiderHoldsWhatHisGroupHas() {
        String pond = "raiders:pond";
        assertSame(Arena.FOES.get("raider"), Arena.foe(pond), "no row: the raiders' common pistol");
        Peoples.load(java.nio.file.Path.of("nowhere"));
        Peoples.read(JsonParser.parseString("{\"raiders:pond\":{\"gun\":60,\"bow\":25,\"melee\":15,\"money\":0.5,\"arms\":{\"gun\":[\"Hunting rifle\",\"Pipe rifle\"],\"bow\":[\"Recurve bow\"],\"melee\":[\"Metal spear\"]}}}").getAsJsonObject());
        assertFalse(Peoples.armed(pond), "no guards of a town");
        Random r = new Random(7);
        java.util.Map<String, Integer> n = new java.util.TreeMap<>();
        for (int i = 0; i < 8000; i++) {
            Arena.Foe f = Arena.kitFor(pond, 2, r);
            assertTrue(Loot.PEOPLE.contains(f.key()), f.key());
            n.merge(f.weapons().isEmpty() ? "shown" : String.join("/", f.weapons()), 1, Integer::sum);
        }
        double loaded = Arena.gunShare(pond, 2) * 0.5;
        assertEquals(loaded, n.get("Hunting rifle/Pipe rifle") / 8000.0, 0.02, "rounds by their money");
        assertEquals(0.6 - loaded, n.get("shown") / 8000.0, 0.02, "the rest of the guns are for show");
        assertEquals(0.25, n.get("Recurve bow") / 8000.0, 0.02);
        assertEquals(0.15, n.get("Metal spear") / 8000.0, 0.02);
        Battle.Target t = Arena.target(Peoples.raider(pond, "gun"), "x", new Random(2));
        assertTrue(java.util.Set.of("Hunting rifle", "Pipe rifle").contains(t.gun.name) && t.foe.equals("raider"));
        assertTrue(t.gunHealth < 0.61 * t.gun.maxHealth, "used, as every raider's");
        assertEquals(12, t.reserve, "and as few rounds");
        assertTrue(Arena.reach(java.util.List.of(), java.util.List.of(new Arena.Group(new WorldMap.Kind(pond, "x", 1, 1, 1, null, "talk", 1, 1, 1, 5), 3, false))) >= Battle.GEAR.get("Hunting rifle").range, "the field as long as their rifle");
    }

    /** ... and the patrols' own arms. */
    @Test
    void aPeoplesGuardsHoldTheirOwnArms() {
        String count = "patrol:count";
        assertEquals("patrol", Arena.kitFor(count, 2, new Random(1)).key());
        assertTrue(Arena.kitFor(count, 2, new Random(1)).weapons().isEmpty(), "no row: the towns' guard");
        Peoples.load(java.nio.file.Path.of("nowhere"));
        Peoples.read(JsonParser.parseString("{\"patrol:count\":{\"gun\":60,\"bow\":10,\"melee\":30,\"arms\":{\"gun\":[\"7.62 assault rifle\"],\"bow\":[\"Crossbow\"],\"melee\":[\"Metal spear\"]}}}").getAsJsonObject());
        assertTrue(Peoples.armed(count));
        Random r = new Random(5);
        java.util.Map<String, Integer> n = new java.util.TreeMap<>();
        for (int i = 0; i < 10000; i++) { Arena.Foe f = Arena.kitFor(count, 2, r); assertEquals("patrol", f.key(), "a person like the others"); n.merge(f.weapons().get(0), 1, Integer::sum); }
        assertEquals(0.6, n.get("7.62 assault rifle") / 10000.0, 0.02);
        assertEquals(0.1, n.get("Crossbow") / 10000.0, 0.02);
        assertEquals(0.3, n.get("Metal spear") / 10000.0, 0.02);
        Battle.Target spear = Arena.target(Peoples.guard(count, "melee"), "x", new Random(1)), gun = Arena.target(Arena.foe(count), "x", new Random(1));
        assertTrue(spear.melee);
        assertEquals("7.62 assault rifle", gun.gun.name, "who hires out has a gun");
        assertTrue(Caravans.soldier(count) > 1.3, "a rifleman is worth more than a raider with a pistol: " + Caravans.soldier(count));
        double mean = Peoples.xp(count, new Random(1));
        assertTrue(mean > 0 && mean < gun.xp * 1.6);
    }

    @Test
    void whoKnowsGunsSeesTheBluff() {
        assertEquals("They show 5 guns.", Peoples.shows(POND, 8, 2, 40));
        assertTrue(Peoples.shows(POND, 8, 2, 60).contains("3 of them empty"), Peoples.shows(POND, 8, 2, 60));
        assertEquals("", Peoples.shows("creature:wolves", 8, 2, 60));
        Character c = Character.sample("Tom");
        c.points[Rules.skillIndex("Guns")] += 100;
        assertEquals(Peoples.BLUFF, Peoples.bluff(c, POND));
        assertEquals(0, Peoples.bluff(c, "raiders:d1"));
    }

    @Test
    void theyLikeOrDislikeHisLooks() {
        Character c = Character.sample("Tom");
        assertEquals(0, Peoples.taste(c, POND));
        Peoples.People p = Peoples.of(POND);
        assertEquals(1, Peoples.looks(p, "Fashion: horn buds"));
        assertEquals(-1, Peoples.looks(p, "Fashion: glow"));
        assertEquals(0, Peoples.looks(p, "Fashion: fangs"));
        p.dislikes.add("horn");
        assertEquals(0, Peoples.looks(p, "Fashion: horn buds"), "some do, some do not");
    }

    @Test
    void whatTheyWantIsTheirFriendsToKnow() {
        String l = Peoples.lines(null, POND).toString();
        assertTrue(l.contains("They lack: Salt, Textile") && l.contains("they tell their friends"), l);
        Reputation.change(POND, 40, "a test", "the test");
        assertTrue(Peoples.lines(null, POND).toString().contains("They want: the ponds of There (0 of 12)"));
    }

    /** The private file as the server gets it: a row for every people, each sells other things than it lacks, the raiders as a whole with as many loaded guns as before. */
    @Test
    @EnabledIfEnvironmentVariable(named = "FALLOUTAK_PEOPLES", matches = ".+")
    void theServersOwn() throws Exception {
        Peoples.ALL.clear();
        Peoples.read(JsonParser.parseString(Files.readString(Path.of(System.getenv("FALLOUTAK_PEOPLES")))).getAsJsonObject());
        assertTrue(Peoples.ALL.size() >= 57);
        for (var e : Peoples.ALL.entrySet()) {
            Peoples.People p = e.getValue();
            assertFalse(p.want.isEmpty(), e.getKey());
            for (String k : p.lacks) { assertFalse(p.sells.contains(k), e.getKey() + " " + k); assertTrue(k.equals("Salt") || k.equals("Rounds") || Production.TYPES.get(k) != null, k); }
            if (p.gun >= 0) assertEquals(100, p.gun + p.bow + p.melee, 1e-6, e.getKey());
            for (String g : p.likes) assertTrue(Data.GENES.values().stream().anyMatch(x -> x.slot().equals("Look") && x.name().contains(g)), g);
            for (String g : p.dislikes) assertTrue(Data.GENES.values().stream().anyMatch(x -> x.slot().equals("Look") && x.name().contains(g)), g);
        }
    }
}
