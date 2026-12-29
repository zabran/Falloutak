package cz.lollywood.falloutak;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.nio.file.Files;
import java.nio.file.Path;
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
    void none() { Peoples.ALL.clear(); Roads.clear(); Diplomacy.st = new Diplomacy.State(); Diplomacy.clock = () -> Reputation.clock.getAsInt(); }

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
        assertTrue(s.contains("THEY HAVE IT: the ponds of There"), s);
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
