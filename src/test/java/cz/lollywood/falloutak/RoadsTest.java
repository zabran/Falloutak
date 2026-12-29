package cz.lollywood.falloutak;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** What the roads bring (TODO 115, the 241st): the prices with the whole road in them, the hubs, the D1 shut and open. */
class RoadsTest extends MockGame {
    static final String FILE = "{\"kinds\":[\"Metal\",\"Salt\",\"Food\"],\"prices\":{\"shut\":{\"Here\":[-0.5,-0.8,null],\"There\":[1,-0.2,0.3]},\"open\":{\"Here\":[0.4,-0.6,null],\"There\":[1,-0.2,0.3]}},"
            + "\"hubs\":{\"shut\":{\"There\":200},\"open\":{\"There\":200,\"Here\":150}}}";

    @BeforeEach
    void read() { Roads.clear(); Diplomacy.st = new Diplomacy.State(); Diplomacy.file = null; Roads.read(JsonParser.parseString(FILE).getAsJsonObject()); Barter.HUBS.clear(); }

    @AfterEach
    void none() { Roads.clear(); Barter.HUBS.clear(); Diplomacy.st = new Diplomacy.State(); }

    @Test
    void theD1ChangesTheMarketsAndTheHubs() {
        assertFalse(Roads.open(), "shut until somebody opens it");
        assertEquals(-0.5, Roads.plenty("Here", "Metal"), 1e-6);
        assertNull(Roads.plenty("Here", "Food"), "nothing reaches it: the land's own answer stands");
        assertNull(Roads.plenty("Nowhere", "Metal"));
        assertEquals(Talks.TRADERS, Caravans.economyAt("Here"));
        assertEquals(200, Caravans.economyAt("There"));
        assertTrue(Roads.set(true).contains("OPEN"));
        assertEquals(0.4, Roads.plenty("Here", "Metal"), 1e-6);
        assertEquals(150, Caravans.economyAt("Here"), "a hub by the trade that passes now");
        assertTrue(Roads.set(true).contains("already"));
        Roads.set(false);
        assertEquals(-0.5, Roads.plenty("Here", "Metal"), 1e-6);
    }

    @Test
    void theRoadsOwnTollOpensIt() {
        Diplomacy.st.tolls.put(Roads.D1, 0.0);   // as Affairs.effects puts a way's toll
        assertTrue(Roads.open());
        assertEquals(1.0, Diplomacy.tollShare("raiders:region"), "the name of the road is nobody's toll");
    }

    @Test
    void theGmsStepDoneOpensItToo() {
        Quests.Def d = new Quests.Def();
        Quests.Stage s = new Quests.Stage();
        s.id = "opened";
        Quests.Way w = new Quests.Way();
        w.toll.put(Roads.D1, 0.0);
        w.toll.put("raiders:region", 0.5);
        s.ways.add(w);
        d.stages.add(s);
        Quests.Kept k = new Quests.Kept();
        Affairs.pass(k, d, s, null, "the GM");
        assertTrue(Roads.open());
        assertEquals(1.0, Diplomacy.tollShare("raiders:region"), "a deal's own toll only by its deal");
    }

    @Test
    void theRoadsPriceStandsForTheLandButNotForWhoMakesIt() {
        Map<String, Double> land = new HashMap<>(Map.of("urban", 0.1, "wrecks", 0.1, "field", 0.5, "clean", 1.0));
        double before = Barter.plenty("Metal", land);
        assertEquals(-0.8, before, 1e-6);
        land.put(Roads.ROAD + "Metal", 1.0);
        assertEquals(1.0, Barter.plenty("Metal", land), 1e-6, "it comes cheap from elsewhere");
        assertEquals(-0.8, Barter.local("Metal", land), 1e-6);
        assertFalse(Barter.produced(land).contains("Metal"), "nobody makes it here all the same");
        assertEquals(0.0, Barter.plenty("Food", land), 1e-6, "a kind the roads say nothing of keeps the land's");
        assertEquals(-0.7, Barter.plenty("Salt", Map.of(Roads.ROAD + "Salt", -0.7)), 1e-6);
    }

    @Test
    void theGmsOwnHubWins() {
        Barter.HUBS.put("There", 100);
        Barter.HUBS.put("Elsewhere", 150);
        assertEquals(Map.of("There", 100, "Elsewhere", 150), new HashMap<>(Barter.hubs()));
        Roads.clear();
        assertSame(Barter.HUBS, Barter.hubs(), "without the file only his");
    }

    /** The private file as the server gets it: every price a price, the hubs' Economy the 20th's, Jihlava a hub only once the D1 is open. */
    @Test
    @EnabledIfEnvironmentVariable(named = "FALLOUTAK_ROADS", matches = ".+")
    void theServersOwn() throws Exception {
        Roads.clear();
        Roads.read(JsonParser.parseString(Files.readString(Path.of(System.getenv("FALLOUTAK_ROADS")))).getAsJsonObject());
        assertTrue(Roads.SHUT.size() > 1500 && Roads.OPEN.size() >= Roads.SHUT.size());
        for (var m : List.of(Roads.SHUT, Roads.OPEN)) for (float[] f : m.values()) for (float v : f) assertTrue(Float.isNaN(v) || v >= -1 && v <= 1);
        for (var h : List.of(Roads.HUBS_SHUT, Roads.HUBS_OPEN)) for (int v : h.values()) assertTrue(v == 150 || v == 200);
        assertFalse(Roads.HUBS_SHUT.containsKey("Jihlava"));
        assertTrue(Roads.HUBS_OPEN.containsKey("Jihlava"));
        for (String k : Roads.KINDS) assertTrue(k.equals("Salt") || Production.TYPES.get(k) != null || k.equals("Rounds"), k);
    }
}
