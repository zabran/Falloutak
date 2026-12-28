package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** The big communities within ten days (TODO 246): read from the server's private start, a running world takes them in ({@link Diplomacy#further}, {@link Diplomacy#newcomers}). All of them made up here. */
class FurtherTest extends MockGame {
    private Path dir;
    private static final String OLD = "\"systems\": {\"raiders:d1\": {\"government\": \"chiefdom\", \"offices\": [], \"laws\": {}, \"jobs\": {\"fighters\": 40, \"farmers\": 60}}}, \"reputations\": [[\"community:brewers\", \"raiders:d1\", 30]]";
    private static final String NEW = "\"communities\": [[\"community:mill\", \"the Mill people\"]], \"seats\": {\"community:mill\": \"Roadside\"}, \"sources\": [[\"Roadside\", \"the Mill people\", [\"Textile\"]]], "
            + "\"systems\": {\"raiders:d1\": {\"government\": \"council\", \"offices\": [], \"laws\": {}, \"jobs\": {\"fighters\": 1}}, \"community:mill\": {\"government\": \"assembly\", \"offices\": [\"Speaker\"], \"laws\": {\"trade\": \"free\"}, \"jobs\": {\"farmers\": 50, \"crafters\": 50}}}, "
            + "\"reputations\": [[\"community:brewers\", \"raiders:d1\", -90], [\"community:mill\", \"raiders:d1\", -40]], \"treaties\": [[\"trade\", \"community:mill\", \"community:brewers\"]], "
            + "\"subjects\": [[\"community:mill\", \"patrol:count\", \"vassal\", 0.1]], \"radios\": [\"community:mill\"], \"heads\": {\"community:mill\": 500}, \"loyal\": [[\"community:mill\", \"crafters\", \"start\", -20, \"they do not like it\"]]";

    @BeforeEach
    void map() throws Exception { Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); dir = Files.createTempDirectory("further"); Reputation.values.clear(); Reputation.pairs.clear(); }

    @AfterEach
    void none() throws Exception { Files.writeString(dir.resolve(Diplomacy.START), "{}"); Diplomacy.load(Files.createTempDirectory("none")); Travel.map = null; Travel.file = null; Reputation.values.clear(); Reputation.pairs.clear(); }

    private void start(String json) throws Exception { Files.writeString(dir.resolve(Diplomacy.START), "{" + json + "}"); Diplomacy.load(dir); }

    @Test
    void aRunningWorldTakesInWhoIsNewAndKeepsWhatHappened() throws Exception {
        start(OLD);
        assertEquals(30, Reputation.pair("community:brewers", "raiders:d1"));
        assertFalse(Diplomacy.st.systems.containsKey("community:mill"));
        start(NEW);
        assertEquals("the Mill people", Reputation.name("community:mill"));
        assertTrue(Reputation.factions().stream().anyMatch(f -> f.key().equals("community:mill")));
        assertEquals("assembly", Diplomacy.st.systems.get("community:mill").government);
        assertEquals("chiefdom", Diplomacy.st.systems.get("raiders:d1").government, "who was there stays as he is");
        assertEquals(30, Reputation.pair("community:brewers", "raiders:d1"), "what happened between the old ones stays");
        assertEquals(-40, Reputation.pair("community:mill", "raiders:d1"));
        assertTrue(Diplomacy.has("community:mill", "community:brewers", "trade"));
        assertTrue(Diplomacy.radio("community:mill"));
        assertTrue(Diplomacy.groups("community:mill").size() >= 2, "its groups: " + Diplomacy.groups("community:mill"));
        int lines = Reputation.ledger.size();
        start(NEW.replace("[\"community:mill\", \"raiders:d1\", -40]", "[\"community:mill\", \"raiders:d1\", 70], [\"community:telc\", \"raiders:d1\", 15]"));
        assertEquals(-40, Reputation.pair("community:mill", "raiders:d1"), "a number that is there stays");
        assertEquals(15, Reputation.pair("community:telc", "raiders:d1"), "a stance nobody had yet comes in");
        lines++;
        Diplomacy.load(dir);
        assertEquals(lines, Reputation.ledger.size(), "the second start of the server adds nothing");
    }

    @Test
    void itSitsInItsTownAndItsMarketHasItsGoods() throws Exception {
        start(OLD);
        double[] at = null;
        assertEquals("community:villages", Music.faction("Roadside"), "nobody's town yet");
        assertNull(Barter.sourceNear("Roadside", "Textile"));
        start(NEW);
        at = Diplomacy.seat("community:mill");
        WorldMap.Place q = Travel.map.place("Roadside");
        assertArrayEquals(new double[]{q.i() + 0.5, q.j() + 0.5}, at, 1e-9);
        assertEquals("community:mill", Music.faction("Roadside"));
        assertEquals("the Mill people", Barter.sourceNear("Roadside", "Textile").who());
        assertTrue(Barter.landAt(Travel.map, q.i(), q.j()).getOrDefault(Barter.SRC + "Textile", 0.0) > 0.9);
    }
}
