package cz.lollywood.falloutak;

import cz.lollywood.falloutak.Production.Building;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.util.BoundingBox;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** The 202nd, Marek 12-24: *"if they get to the edge of the map, the chase cannot continue unless the map is bigger."* · *"it must be possible to drive 1 block up/down"*
 *  ({@link Chase}, {@link Wheels#climb}; Lore `09f` §1) */
class ChaseTest extends MockGame {
    private Production pr;

    @BeforeEach
    void map() {
        Arena.use = world;
        Travel.use(WorldMapTest.fixture());
        Travel.here("Roadside");
        pr = plugin.production;
        pr.buildings.clear();
        plugin.base.pools.clear();
    }

    @AfterEach
    void noMap() {
        Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear();
        pr.buildings.clear(); pr.save(); plugin.base.pools.clear(); plugin.base.save();
    }

    private void skill(PlayerMock p, double to) { Character c = plugin.character(p); c.points[Rules.skillIndex("Pilot")] += (int) Math.round(to - c.skill("Pilot")); }

    private static UUID find(Battle.Fight f, java.util.function.Predicate<Battle.Target> w) { return f.targets.entrySet().stream().filter(e -> w.test(e.getValue())).findFirst().orElseThrow().getKey(); }

    /** A fight with raiders who came by car on this ground; he sits at the wheel of his own in the middle. */
    private Battle.Fight fight(PlayerMock p, String terrain) {
        Building mine = pr.build("Car", 2, "Car");
        mine.with = Vehicles.PARTY;
        mine.fuel = 30;
        String kind = Travel.map.kinds.keySet().stream().filter(k -> k.startsWith("raiders:")).findFirst().orElseThrow();
        Travel.Met m = new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get(kind), "fight", 3), true);
        m.motor = "Car";
        Travel.scene.add(m);
        Travel.sceneTerrain = terrain;
        String r = Travel.battleMap(plugin, p, Arena.Mode.AMBUSH);
        assertTrue(r.startsWith("AMBUSH"), r);
        Battle.Fight f = plugin.battle.fightOf(p);
        Battle.Target theirs = f.targets.get(find(f, t -> t.prize != null));   // theirs whole and quick, whatever they came with
        theirs.prize.condition = 100;
        theirs.a[Rules.A] = 10;
        UUID on = find(f, t -> t.wheels == mine);
        server.getEntity(on).teleport(mid(f, p, 0));
        p.teleport(mid(f, p, 1));
        assertTrue(plugin.battle.wheels.board(p, on).startsWith("You drive it"));
        return f;
    }

    private Location mid(Battle.Fight f, PlayerMock p, double dx) { return new Location(world, f.field.getCenterX() + dx, Arena.Y, f.field.getCenterZ()); }

    private void clear(Battle.Fight f) {
        for (int x = (int) f.field.getMinX(); x < f.field.getMaxX(); x++) for (int z = (int) f.field.getCenterZ() - 3; z <= f.field.getCenterZ() + 3; z++) {
            world.getBlockAt(x, Arena.Y - 1, z).setType(Material.STONE);
            for (int k = 0; k < 8; k++) world.getBlockAt(x, Arena.Y + k, z).setType(Material.AIR);
        }
    }

    /** So far along x, as the server tells it: where it puts him, or null when it does not let him. */
    private Location step(PlayerMock p, double dx) {
        Location from = p.getLocation().clone();
        PlayerMoveEvent e = new PlayerMoveEvent(p, from, from.clone().add(dx, 0, 0));
        plugin.battle.onMove(e);
        if (e.isCancelled() || !plugin.battle.inBattle(p)) return null;
        p.teleport(e.getTo());
        return e.getTo();
    }

    @Test
    void itClimbsAndDescendsABlockAtATimeByItself() {
        PlayerMock p = server.addPlayer("Driver");
        skill(p, 50);
        Battle.Fight f = fight(p, "field");
        clear(f);
        int x0 = (int) Math.floor(f.field.getCenterX()), z = (int) Math.floor(f.field.getCenterZ()), y = Arena.Y;
        // up a block at x0 + 3, another at x0 + 5, down one at x0 + 7, a wall of two at x0 + 10
        for (int x = x0 + 3; x < x0 + 20; x++) for (int dz = -3; dz <= 3; dz++) {
            int h = x < x0 + 5 ? 1 : x < x0 + 7 ? 2 : x < x0 + 10 ? 1 : 3;
            for (int k = 0; k < h; k++) world.getBlockAt(x, y + k, z + dz).setType(Material.STONE);
        }
        Battle.State s = plugin.battle.state(p);
        LivingEntity car = (LivingEntity) server.getEntity(s.seat.on);
        double seat = p.getLocation().getY() - car.getLocation().getY();
        p.teleport(new Location(world, x0 + 0.5, y + seat, z + 0.5));
        car.teleport(new Location(world, x0 + 0.5, y, z + 0.5));
        plugin.battle.anchor(p, s);
        // half a block at a time: before the slope he is lifted over it, on it he sits as before
        for (int k = 0; k < 18; k++) {
            assertNotNull(step(p, 0.5), "step " + k);
            int x = p.getLocation().getBlockX();
            int h = x < x0 + 3 ? 0 : x < x0 + 5 ? 1 : x < x0 + 7 ? 2 : 1;
            assertEquals(y + h, car.getLocation().getY(), 1e-9, "the car on the ground at " + (x - x0));
            assertTrue(world.getBlockAt(p.getLocation()).isPassable() && p.getLocation().getY() >= y + h, "never in the slope");
            double dx = p.getLocation().getX() - x0;
            if (dx == 2.5 || dx == 4.5) assertEquals(y + h + 1 + seat, p.getLocation().getY(), 1e-9, "lifted before he would run into it");
        }
        assertEquals(y + 1 + seat, p.getLocation().getY(), 1e-9, "at his seat again");
        assertEquals(x0 + 9, p.getLocation().getBlockX());
        assertNull(step(p, 1), "two blocks up is a wall");
        assertEquals(x0 + 9, car.getLocation().getBlockX());
        // from the top down again, and a drop of two is none
        assertNotNull(step(p, -1));
        for (int dz = -3; dz <= 3; dz++) world.getBlockAt(x0 + 7, y, z + dz).setType(Material.AIR);
        for (int dz = -3; dz <= 3; dz++) world.getBlockAt(x0 + 7, y - 1, z + dz).setType(Material.AIR);
        for (int dz = -3; dz <= 3; dz++) world.getBlockAt(x0 + 7, y - 2, z + dz).setType(Material.STONE);
        assertNull(step(p, -1), "a hole two deep");
        // off it: his feet on the ground
        s.ap = 8;
        plugin.battle.wheels.leave(p);
        Location feet = p.getLocation();
        assertTrue(Arena.standing(world, feet.getBlockX(), feet.getBlockY(), feet.getBlockZ()), "on the ground beside it");
    }

    @Test
    void theChaseGoesOnOverNewLand() {
        PlayerMock p = server.addPlayer("Driver");
        skill(p, 30);
        Battle.Fight f = fight(p, "road");
        UUID u = find(f, t -> t.prize != null);
        Battle.Target t = f.targets.get(u);
        BoundingBox was = f.field.clone();
        assertEquals(128, was.getWidthX());
        clear(f);
        int foot = 0;
        for (UUID x : f.dummies) if (f.targets.get(x).wheels == null && f.targets.get(x).prize == null) { server.getEntity(x).teleport(new Location(world, was.getMinX() + 4 + foot++, Arena.Y, was.getCenterZ() + 2)); }
        assertTrue(foot > 0);
        Battle.State s = plugin.battle.state(p);
        LivingEntity car = (LivingEntity) server.getEntity(s.seat.on);
        double seat = p.getLocation().getY() - car.getLocation().getY();
        Location near = new Location(world, was.getMaxX() - 4.5, Arena.Y, was.getCenterZ() + 0.5);
        car.teleport(near);
        p.teleport(near.clone().add(0, seat, 0));
        server.getEntity(u).teleport(near.clone().add(-12, 0, 0));
        s.ap = 8;
        plugin.battle.anchor(p, s);
        assertTrue(world.getBlockAt((int) was.getMaxX() + Arena.MARGIN - 1, Arena.Y, (int) was.getCenterZ()).getType() == Material.BARRIER, "the first map's wall");
        for (int k = 0; k < 3; k++) assertNotNull(step(p, 1), "block " + k);
        assertTrue(plugin.battle.inBattle(p) && f.fled.isEmpty(), "with it on his tail he does not get away, he drives on");
        assertEquals(List.of(was.getMinX(), was.getMaxX() + 128, was.getMinZ(), was.getMaxZ()), List.of(f.field.getMinX(), f.field.getMaxX(), f.field.getMinZ(), f.field.getMaxZ()));
        for (Battle.Target x : f.targets.values()) assertTrue(x.field == null || x.field == f.field, "one field for all");
        // the wall between is gone, the ground lies there, the road runs on
        for (int x = (int) was.getMaxX(); x < was.getMaxX() + 128; x++) {
            assertTrue(world.getBlockAt(x, Arena.Y - 1, (int) was.getCenterZ()).getType().isSolid());
            assertNotEquals(Material.BARRIER, world.getBlockAt(x, Arena.Y, (int) was.getCenterZ()).getType());
        }
        int road = 0;
        for (int z = (int) was.getMinZ(); z < was.getMaxZ(); z++) if (road(was.getMaxX() - 20, z) && road(was.getMaxX() + 60, z)) road++;
        assertTrue(road >= 4, "the same road: " + road);
        assertEquals(Material.BARRIER, world.getBlockAt((int) was.getMaxX() + 128 + Arena.MARGIN - 1, Arena.Y, (int) was.getCenterZ()).getType(), "the new wall");
        long gone = f.targets.values().stream().filter(x -> x.wheels == null && x.prize == null && x.escaped).count();
        assertEquals(foot, gone, "who ran after them on foot is left behind");
        assertFalse(t.escaped);
        // at the next edge, forty blocks ahead of it: away
        clear(f);
        Location far = new Location(world, f.field.getMaxX() - 3.5, Arena.Y, was.getCenterZ() + 0.5);
        car.teleport(far);
        p.teleport(far.clone().add(0, seat, 0));
        s.ap = 8;
        plugin.battle.anchor(p, s);
        step(p, 1);
        step(p, 1);
        assertTrue(f.fled.contains(p.getUniqueId()));
    }

    /** The road runs in this row: most of nine blocks along it are paved (12 % are potholes: one column alone failed one run in twenty). */
    private boolean road(double x, int z) { int n = 0; for (int k = 0; k < 9; k++) if (paved(x + k, z)) n++; return n >= 5; }

    private boolean paved(double x, int z) { return List.of(Material.GRAY_CONCRETE, Material.BLACK_CONCRETE, Material.WHITE_CONCRETE).contains(world.getBlockAt((int) x, Arena.Y - 1, z).getType()); }

    @Test
    void theLandBehindDropsOffAndNobodyInTheFightIsLeftOutside() {
        PlayerMock p = server.addPlayer("Driver");
        skill(p, 30);
        Battle.Fight f = fight(p, "field");
        UUID u = find(f, t -> t.prize != null);
        BoundingBox was = f.field.clone();
        LivingEntity car = (LivingEntity) server.getEntity(plugin.battle.state(p).seat.on), theirs = (LivingEntity) server.getEntity(u);
        // three edges on, all of it to the south, then one to the west
        for (int k = 1; k <= 3; k++) {
            Location edge = new Location(world, was.getCenterX(), Arena.Y, f.field.getMaxZ() - 1.5);
            car.teleport(edge); p.teleport(edge); theirs.teleport(edge.clone().add(0, 0, -10));
            assertTrue(Chase.on(plugin.battle, f, edge));
            assertEquals(was.getMaxZ() + 128 * k, f.field.getMaxZ());
            assertTrue(f.field.getWidthZ() <= 256 && f.field.getWidthX() == 128, "two stretches at a time");
        }
        Location west = new Location(world, f.field.getMinX() + 1, Arena.Y, f.field.getMaxZ() - 60);
        car.teleport(west); p.teleport(west); theirs.teleport(west.clone().add(10, 0, 0));
        assertTrue(Chase.on(plugin.battle, f, west));
        assertEquals(256, f.field.getWidthX());
        assertEquals(128, f.field.getWidthZ());
        for (Location l : List.of(p.getLocation(), theirs.getLocation())) assertTrue(l.getX() > f.field.getMinX() && l.getX() < f.field.getMaxX() && l.getZ() > f.field.getMinZ() && l.getZ() < f.field.getMaxZ());
        assertEquals(5, f.land.stretches.size());
        assertFalse(Chase.on(plugin.battle, f, new Location(world, f.field.getCenterX(), Arena.Y, f.field.getCenterZ())), "not at an edge");
        f.land = null;
        assertFalse(Chase.on(plugin.battle, f, west), "a fight where they stood has no land of its own");
    }

    @Test
    void aUniqueMapReachesToItsOwnEndThereTheBetterDriverWins() {
        Chase.Land l = new Chase.Land(world, "town", 1, 100, 100, 128, 400, false);
        BoundingBox f = new BoundingBox(100, 60, 100, 228, 90, 228), g = Chase.wider(l, f, new int[]{1, 0});
        assertEquals(List.of(100.0, 356.0, 100.0, 228.0), List.of(g.getMinX(), g.getMaxX(), g.getMinZ(), g.getMaxZ()));
        g = Chase.wider(l, g, new int[]{1, -1});
        assertEquals(List.of(100.0, 400.0, 0.0, 228.0), List.of(g.getMinX(), g.getMaxX(), g.getMinZ(), g.getMaxZ()), "not past its end");
        assertNull(Chase.wider(l, g, new int[]{1, 0}));
        assertNull(Chase.wider(l, g, new int[]{0, -1}));
        assertNotNull(Chase.wider(new Chase.Land(world, "town", 1, 100, 100, 128, 0, false), g, new int[]{0, -1}), "a prepared site knows no end");
        // the real thing: at the end of the map
        PlayerMock p = server.addPlayer("Driver");
        skill(p, 30);
        Battle.Fight fi = fight(p, "field");
        UUID u = find(fi, t -> t.prize != null);
        Battle.State s = plugin.battle.state(p);
        Location edge = new Location(world, fi.field.getMaxX() - 1.5, Arena.Y, fi.field.getCenterZ());
        server.getEntity(s.seat.on).teleport(edge);
        p.teleport(edge);
        server.getEntity(u).teleport(edge.clone().add(-10, 0, 0));
        fi.land = null;
        String no = Chase.atEdge(plugin.battle, p, s, edge);
        assertTrue(no != null && no.contains("heads you off at the end of the map"), no);
        skill(p, 60);
        assertNull(Chase.atEdge(plugin.battle, p, s, edge), "the better driver gets away");
    }

    @Test
    void theBorderIsASquareAtTheNearerSide() {
        BoundingBox f = new BoundingBox(0, 0, 0, 256, 10, 128);
        assertArrayEquals(new double[]{128, 128, 256}, Chase.square(f, 30, 20), 1e-9, "its north side on the field's");
        assertArrayEquals(new double[]{128, 0, 256}, Chase.square(f, 30, 100), 1e-9, "its south side on the field's");
        assertArrayEquals(new double[]{64, 64, 128}, Chase.square(new BoundingBox(0, 0, 0, 128, 10, 128), 100, 100), 1e-9);
        assertArrayEquals(new int[]{1, -1}, Chase.way(f, new Location(world, 254, 0, 1)));
        assertArrayEquals(new int[]{0, 0}, Chase.way(f, new Location(world, 250, 0, 60)));
    }
}
