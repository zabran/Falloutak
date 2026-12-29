package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The Union's state (the 242nd): how it changes the map. */
class UnionTest extends MockGame {
    WorldMap m;

    @BeforeEach
    void map() {
        Diplomacy.st = new Diplomacy.State();
        Diplomacy.clock = () -> 100;
        m = WorldMapTest.fixture();
        m.coarse.keySet().removeIf(Tolls::union);
        float[] a = new float[m.coarseW * m.coarseH];
        for (int i = 0; i < m.coarseH; i++) a[i * m.coarseW] = 0.1f;   // its patrols walk the west
        m.coarse.put("patrol:union", a);
        Travel.use(m);
        Tolls.forget();
    }

    @AfterEach
    void noMap() { Travel.map = null; Travel.tick = null; Travel.cleared.clear(); Diplomacy.st = new Diplomacy.State(); Tolls.forget(); }

    double east() { return Tolls.km(m, 5, (m.coarseW - 1) * m.coarseCell); }

    @Test
    void itsOrderSpreadsByTheMonthAndAsItIsBuilt() {
        double was = east();
        assertTrue(was > 5);
        assertEquals(0, Union.km());
        assertTrue(Union.found("federation").contains("10 km a month"));
        assertEquals(was, east(), 1e-9, "not on the first day");
        Diplomacy.clock = () -> 115;
        assertEquals(5, Union.km(), 1e-9);
        assertEquals(was - 5, east(), 1e-6);
        Diplomacy.clock = () -> 1000;
        assertEquals(0, east(), 1e-9, "never less than the Union's own land");
        assertTrue(Union.KM.get("central") > Union.KM.get("federation") && Union.KM.get("federation") > Union.KM.get("loose"));
        assertTrue(Union.found("empire").startsWith("!"));
        Union.found("");
        assertEquals(was, east(), 1e-9);
    }

    /** 12-29, a bots' round: with a government in the saved world the plugin did not start again (it asked for the day before anybody was loaded). */
    @Test
    void theServerStartsAgainWithTheUnionGoverned() throws Exception {
        java.nio.file.Path dir = plugin.getDataFolder().toPath(), map = dir.resolve("worldmap.json"), state = dir.resolve("diplomacy.json");
        boolean had = java.nio.file.Files.exists(map);
        java.nio.file.Files.createDirectories(dir);
        try (var in = UnionTest.class.getResourceAsStream("/worldmap-test.json")) { if (!had) java.nio.file.Files.copy(in, map); }
        Diplomacy.State s = new Diplomacy.State();
        s.union = "central";
        s.unionDay = -500;
        s.seeded = true;
        java.nio.file.Files.writeString(state, new com.google.gson.Gson().toJson(s));
        try {
            server.getPluginManager().disablePlugin(plugin);
            java.nio.file.Files.writeString(state, new com.google.gson.Gson().toJson(s));
            plugin.roster = null;   // a new start knows nothing of the last one
            server.getPluginManager().enablePlugin(plugin);
            assertTrue(plugin.isEnabled());
            assertEquals("central", Diplomacy.st.union);
            assertNotNull(Travel.map);
            assertTrue(Union.km() > 0);
        } finally {
            java.nio.file.Files.deleteIfExists(state);
            if (!had) java.nio.file.Files.deleteIfExists(map);
        }
    }

    @Test
    void itsPocketsStandCloser() {
        int was = Diplomacy.raw("patrol:union", "army:union-alps");
        Union.found("loose");
        assertEquals(Math.min(100, was + 15), Diplomacy.raw("patrol:union", "army:union-alps"));
    }

    @Test
    void itsPatrolsClearTheCampsItsOrderReachesAndLeaveTheSeats() {
        long camps = m.bases.stream().filter(b -> b.type.equals("raiders") && !b.kind.equals("seat") && !b.cleared).count(), seats = m.bases.stream().filter(b -> b.type.equals("raiders") && b.kind.equals("seat") && !b.cleared).count();
        assertTrue(camps > 0);
        assertEquals(List.of(), Union.clear(m), "no government, nothing new");
        Union.found("central");
        Diplomacy.clock = () -> 1000;
        assertTrue(Union.clear(m).get(0).contains("cleared"));
        assertEquals(0, m.bases.stream().filter(b -> b.type.equals("raiders") && !b.kind.equals("seat") && !b.cleared).count());
        assertEquals(seats, m.bases.stream().filter(b -> b.type.equals("raiders") && b.kind.equals("seat") && !b.cleared).count());
        for (var e : m.coarse.entrySet()) if (WorldMap.raiderKind(e.getKey())) for (float v : e.getValue()) assertEquals(0, v);
        assertEquals(List.of(), Union.clear(m), "once");
    }
}
