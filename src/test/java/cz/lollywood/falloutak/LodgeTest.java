package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;
import java.util.Random;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.*;

/** TODO 77, the 231st: the dam beaver's lodge, a small dungeon under a beavers' pond ({@link Lodge}). */
class LodgeTest extends MockGame {

    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); Overgrowth.clear(); }

    private int here() { int[] c = Travel.cell(Travel.pi, Travel.pj); return c[0] * Travel.map.w + c[1]; }

    /** A dam with a lodge under the party: the map's seed is searched for one. */
    private void lodgeHere() throws Exception {
        Overgrowth.dams = new TreeSet<>(List.of(here()));
        var f = WorldMap.class.getDeclaredField("seed");
        f.setAccessible(true);
        for (long s = 0; s < 200 && !Lodge.at(Travel.map, here()); s++) f.setLong(Travel.map, s);
        assertTrue(Lodge.at(Travel.map, here()));
    }

    private static Path.World world(World w, boolean gnaws) {
        return new Path.World() {
            private boolean open(Block b) { return b.getType() == Material.AIR || gnaws && Lodge.gnawable(b.getType()); }
            public boolean canStand(int x, int y, int z) { Block b = w.getBlockAt(x, y, z); return open(b) && open(b.getRelative(0, 1, 0)) && b.getRelative(0, -1, 0).getType().isSolid(); }
            public boolean free(int x, int y, int z) { return open(w.getBlockAt(x, y, z)); }
        };
    }

    @Test
    void everyRoomIsReachedOnFootAndWoodStopsNoBeaver() {
        for (long seed : new long[]{1, 2, 77}) {
            Arena.Layout l = Lodge.build(world, seed);
            assertTrue(l.cover().size() >= 4, "room for a party: " + l.cover().size());
            assertTrue(l.far().size() >= Lodge.MOST, "and for the family: " + l.far().size());
            Arena.Spot from = l.cover().get(0);
            for (int[] r : Lodge.ROOMS) {
                int x = Lodge.X0 + r[0], z = Lodge.Z0 + r[1];
                List<Path.P> way = Path.find(world(world, false), new Path.P(from.x(), from.y(), from.z()), (a, y, b) -> Math.abs(a - x) <= 1 && Math.abs(b - z) <= 1, 400);
                assertNotNull(way, "no way to the room at " + r[0] + " " + r[1]);
            }
            for (int[] w : Lodge.WALLS) assertEquals(Material.MANGROVE_ROOTS, world.getBlockAt(Lodge.X0 + w[0], Arena.Y, Lodge.Z0 + w[1]).getType(), "a wall of branches in a short cut");
            for (Arena.Spot s : l.cover()) assertTrue(l.box().contains(s.x() + 0.5, s.y(), s.z() + 0.5));
        }
        assertTrue(Lodge.gnawable(Material.OAK_PLANKS) && Lodge.gnawable(Material.SPRUCE_DOOR) && Lodge.gnawable(Material.MANGROVE_ROOTS));
        assertFalse(Lodge.gnawable(Material.IRON_DOOR) || Lodge.gnawable(Material.PACKED_MUD) || Lodge.gnawable(Material.STONE) || Lodge.gnawable(Material.COPPER_DOOR));
        Block wall = world.getBlockAt(Lodge.X0 + Lodge.WALLS[0][0], Arena.Y, Lodge.Z0 + Lodge.WALLS[0][1]);
        Lodge.gnaw(world, new Path.P(wall.getX(), wall.getY(), wall.getZ()));
        assertEquals(Material.AIR, wall.getType());
        assertEquals(Material.AIR, wall.getRelative(0, 1, 0).getType(), "head and feet");
    }

    @Test
    void onePondInFourHasOne() {
        WorldMap m = Travel.map;
        Overgrowth.dams = new TreeSet<>();
        for (int k = 0; k < m.w * m.h; k++) Overgrowth.dams.add(k);
        long n = Overgrowth.dams.stream().filter(k -> Lodge.at(m, k)).count();
        assertEquals(m.w * m.h / 4.0, n, m.w * m.h * 0.06);
        Overgrowth.dams.clear();
        assertFalse(Lodge.at(m, here()), "no dam, no lodge");
        for (long s = 0; s < 50; s++) { int f = Lodge.family(s); assertTrue(f >= Lodge.LEAST && f <= Lodge.MOST); }
        Arena.Foe b = Arena.FOES.get("dambeaver");
        assertTrue(b.gnaws() && b.tremor() && b.massKg() == 100 && b.runAway() == 0);
        assertNotNull(Creatures.KINDS.get(b.creature()));
    }

    @Test
    void inFoughtAndTheRoadDryForGood() throws Exception {
        PlayerMock p = player();
        Travel.menu(plugin, p);
        assertFalse(page().labels().contains("Into the beavers' lodge"));
        assertTrue(Lodge.enter(plugin, p).startsWith("!"));
        lodgeHere();
        Travel.menu(plugin, p);
        assertTrue(page().text().contains("a lodge as big as a house"), page().text());
        Location from = p.getLocation();
        clickAndClose("Into the beavers' lodge");
        Battle.State s = plugin.battle.state(p);
        assertNotNull(s, "in the fight");
        assertTrue(p.getLocation().getX() >= Lodge.X0 && p.getLocation().getZ() < 10, "in the pool's room");
        int n = s.fight.targets.size();
        assertTrue(n >= Lodge.LEAST && n <= Lodge.MOST);
        for (Battle.Target t : s.fight.targets.values()) assertTrue(t.gnaws && t.name.startsWith("Dam beaver"), t.name);
        long chests = plugin.chests.store.chests.values().stream().filter(c -> c.x >= Lodge.X0 && c.x < Lodge.X0 + Lodge.SIZE).count();
        assertEquals(2, chests, "a chest in each store");
        int k = here();
        for (Battle.Target t : s.fight.targets.values()) { t.hp = -50; t.dead = true; }
        Lodge.after(k, s.fight);
        assertFalse(Overgrowth.dammed(k), "the pond is gone");
        assertTrue(Lodge.dry.contains(k));
        Overgrowth.week(Travel.map, new Random(1));
        for (int i = 0; i < 300; i++) { Overgrowth.week(Travel.map, new Random(i)); assertFalse(Overgrowth.dams.contains(k), "nobody dams it again"); }
        plugin.battle.stop(p);
        assertEquals(from.getX(), p.getLocation().getX(), 1, "back where he was");
    }

    @Test
    void beatenOffItStays() throws Exception {
        PlayerMock p = player();
        lodgeHere();
        Lodge.enter(plugin, p);
        Battle.Fight f = plugin.battle.state(p).fight;
        int k = here();
        plugin.battle.stop(p);
        Lodge.after(k, f);
        assertTrue(Overgrowth.dammed(k) && !Lodge.dry.contains(k));
    }
}
