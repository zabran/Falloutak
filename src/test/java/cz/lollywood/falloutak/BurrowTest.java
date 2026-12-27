package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.LivingEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 77, the Krtek's digging (`09d` §1, RULED round 7: *"an ambush from below; its tunnels drop roads into sinkholes, its molehills the
 * size of sheds, claws through concrete, it digs up what was buried"*): under the ground to its prey and up from below, what a blast does
 * to it there, how it listens when nobody moves; the roads its dens drop and their mending; the heaps of a den cleared; a cart and an
 * engine felt through the ground.
 */
class BurrowTest extends MockGame {

    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() {
        Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear();
        Travel.safe.clear(); Travel.clearing = null; Travel.clearFight = null;
    }

    private Battle.Fight fight;

    /** A Krtek {@code z} blocks south of him on open ground, his turn first. */
    private UUID krtek(PlayerMock a, Arena.Mode mode, double z) {
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("creature:krtek"), "fight", 1), mode != Arena.Mode.AMBUSHED));
        Travel.sceneTerrain = "field";
        String r = Travel.battleMap(plugin, a, mode);
        assertFalse(r.startsWith("!"), r);
        fight = plugin.battle.state(a).fight;
        UUID u = fight.targets.keySet().iterator().next();
        if (z > 0) {
            Location here = a.getLocation();
            for (int x = -4; x <= 4; x++) for (int dz = -4; dz <= 30; dz++) for (int y = 0; y <= 4; y++)
                world.getBlockAt(here.getBlockX() + x, here.getBlockY() + y, here.getBlockZ() + dz).setType(Material.AIR);
            for (int x = -4; x <= 4; x++) for (int dz = -4; dz <= 30; dz++) world.getBlockAt(here.getBlockX() + x, here.getBlockY() - 1, here.getBlockZ() + dz).setType(Material.GRASS_BLOCK);
            server.getEntity(u).teleport(here.clone().add(0, 0, z));
        }
        plugin.battle.d100 = () -> 30;   // a plain hit, no crit
        return u;
    }

    private void enemies() { for (int i = 0; i < 200 && fight.enemyPhase && !fight.over; i++) server.getScheduler().performTicks(20); }

    private String turn(PlayerMock a, boolean moves) {
        said(a);
        Battle.State s = plugin.battle.state(a);
        s.attacked = false; s.loud = false; s.sneaking = false;
        s.turnFrom = moves ? a.getLocation().toBlockLocation().add(3, 0, 0) : a.getLocation().toBlockLocation();
        plugin.battle.endTurnFor(a);
        enemies();
        return said(a);
    }

    @Test
    void itsStatblockDigsAndItsClawsStopAtMetal() {
        assertTrue(Arena.FOES.get("krtek").digs() && Arena.FOES.get("krtek-old").digs());
        assertFalse(Arena.FOES.get("boar").digs() || Arena.FOES.get("dogs").digs());
        for (Material m : List.of(Material.GRASS_BLOCK, Material.STONE, Material.GRAY_CONCRETE, Material.COBBLESTONE)) assertTrue(Burrow.digs(m), m + ": claws through concrete");
        for (Material m : List.of(Material.IRON_BLOCK, Material.WATER, Material.BEDROCK, Material.AIR)) assertFalse(Burrow.digs(m), m.name());
    }

    @Test
    void itsWayRunsUnderAWallAndStopsAtMetal() {
        Location from = new Location(world, 0.5, 4, 0.5), to = new Location(world, 0.5, 4, 12.5);
        for (int x = -3; x <= 3; x++) for (int y = 4; y <= 8; y++) world.getBlockAt(x, y, 5).setType(Material.STONE);
        List<Location> w = Burrow.way(from, to, 7, Set.of());
        assertEquals(7, w.size(), "seven blocks, the wall at the fifth no obstacle");
        assertEquals(7, w.get(6).getBlockZ());
        assertEquals(4, Burrow.way(from, to, 5, Set.of()).size(), "it cannot come up inside the wall: it waits before it");
        world.getBlockAt(0, 3, 3).setType(Material.IRON_BLOCK);
        assertEquals(2, Burrow.way(from, to, 7, Set.of()).size(), "steel plates in the ground stop it");
    }

    @Test
    void itDivesOutOfReachRunsUnseenAndComesUpUnderHim() {
        PlayerMock a = player();
        UUID u = krtek(a, Arena.Mode.AMBUSH, 12);
        Battle.Target t = fight.targets.get(u);
        LivingEntity k = (LivingEntity) server.getEntity(u);
        int hp = plugin.character(a).hpMax();
        String one = turn(a, true);
        assertTrue(one.contains("digs itself in"), one);
        assertTrue(t.under, "it waits under the ground");
        assertTrue(k.isInvisible());
        assertEquals(12 - 5, k.getLocation().getZ() - a.getLocation().getZ(), 1.01, "7 AP: 2 to dive, 5 blocks");
        assertTrue(Battle.unaimable(t, false).contains("under the ground"), "nothing to shoot at");
        double before = plugin.character(a).hp;
        String two = turn(a, true);   // 7 AP, 7 blocks off: it gets to him, no AP left for the blow
        String three = t.under ? turn(a, true) : "";
        assertTrue((two + three).contains("comes up from below"), two + three);
        assertFalse(t.under);
        assertFalse(k.isInvisible());
        assertNull(Battle.unaimable(t, false), "up till its next turn: now he can shoot");
        assertTrue((two + three).contains("leg") || (two + three).contains("foot") || (two + three).contains("feet"), "from below it reaches the legs: " + two + three);
        assertTrue((two + three).contains("The ground goes from under you"), two + three);
        assertTrue(plugin.character(a).hp < before || hp == 0, "the claws went in");
        plugin.battle.stop(a);
    }

    @Test
    void nearItWalksAndBitesAsAnyBeast() {
        Battle.Target t = Arena.target(Arena.FOES.get("krtek"), "krtek", new Random(1));
        t.ap = Rules.ap(t.a);
        assertEquals(7, t.ap);
        assertFalse(Burrow.dives(t, t.reach + 1 + 2), "two blocks' walk and the blow: 7 AP");
        assertTrue(Burrow.dives(t, t.reach + 1 + 2.5));
        t.flees = true;
        assertFalse(Burrow.dives(t, 20), "frightened it runs over the ground, no time to dig in");
        t.flees = false;
        t.legCrippled = true;
        assertFalse(Burrow.dives(t, 20), "a crippled paw digs no more");
    }

    @Test
    void whoStandsStillIsNotFeltAndItComesUpToListen() {
        PlayerMock a = player();
        UUID u = krtek(a, Arena.Mode.AMBUSH, 14);
        Battle.Target t = fight.targets.get(u);
        turn(a, true);
        assertTrue(t.under);
        server.getEntity(u).teleport(a.getLocation().clone().add(0, 0, 14));   // out of its hearing
        String one = turn(a, false);
        assertTrue(one.contains("feels nobody move"), one);
        assertTrue(t.under);
        String two = turn(a, false);
        assertTrue(two.contains("comes up to listen"), two);
        assertFalse(t.under);
        assertFalse(((LivingEntity) server.getEntity(u)).isInvisible());
        plugin.battle.stop(a);
    }

    @Test
    void aBlastReachesItThroughTheSoilAtHalfAndBringsItUpStunned() {
        PlayerMock a = player();
        UUID u = krtek(a, Arena.Mode.AMBUSH, 12);
        Battle.Target t = fight.targets.get(u);
        LivingEntity k = (LivingEntity) server.getEntity(u);
        t.under = true;
        int hp = t.hp;
        StringBuilder log = new StringBuilder();
        plugin.battle.explode(a, plugin.battle.state(a), plugin.character(a), k.getLocation(), null, 0, log, 30, 30);
        int soil = hp - t.hp;
        assertTrue(log.toString().contains("shakes it out of the ground"), log.toString());
        assertFalse(t.under);
        assertEquals(Burrow.STUN_AP, t.apLoss);
        t.hp = hp;
        plugin.battle.explode(a, plugin.battle.state(a), plugin.character(a), k.getLocation(), null, 0, new StringBuilder(), 30, 30);
        int open = hp - t.hp;
        assertTrue(soil > 0 && soil < open, soil + " through the soil, " + open + " in the open");
        plugin.battle.stop(a);
    }

    @Test
    void itsAmbushStartsUnderTheirFeet() {
        PlayerMock a = player();
        UUID u = krtek(a, Arena.Mode.AMBUSHED, 0);
        String said = said(a);
        enemies();
        said += said(a);
        assertTrue(said.contains("comes up from below"), "its first turn is the blow: " + said);
        assertFalse(fight.targets.get(u).under);
        plugin.battle.stop(a);
    }

    @Test
    void itsDensDropTheRoadsAndADriveFillsTheHole() {
        WorldMap m = Travel.map;
        int[] road = null;
        for (int i = 5; i < m.h - 5 && road == null; i++) for (int j = 5; j < m.w - 5; j++) if (Vehicles.ground(m, i, j).equals("road") && !Vehicles.blocked(m, i, j)) { road = new int[]{i, j}; break; }
        assertNotNull(road);
        assertEquals(0, Burrow.week(m, new Random(1)).size(), "no Krtek near, no hole");
        WorldMap.Src den = new WorldMap.Src("creature:krtek", "krtek", "", "creature", road[0], road[1], 0, 1, 1, 0, false, true);
        m.lairs.add(den);
        int holes = 0, weeks = 26 * 60;
        Random rnd = new Random(7);
        for (int w = 0; w < weeks; w++) for (int[] h : Burrow.week(m, rnd)) {
            holes++;
            assertTrue(m.km(den.i, den.j, h[0], h[1]) <= Burrow.RANGE_KM + 1, "within its range");
            String g = Vehicles.ground(m, h[0], h[1]);
            assertTrue(g.equals("road") || g.equals("lane"), g);
        }
        assertEquals(60, holes, 25, "a stretch in half a year");
        assertTrue(Vehicles.sunk.size() < 12, "the locals fill one in a year: " + Vehicles.sunk.size() + " open");
        den.animals = 0;
        for (int w = 0; w < 1000; w++) assertEquals(0, Burrow.week(m, rnd).size(), "its den emptied");
        // a hole on the way: eight hours' work shared by two, once; then the road is open again
        Vehicles.sunk.clear();
        Vehicles.sunk.add(road[0] * m.w + road[1]);
        assertTrue(Vehicles.blocked(m, road[0], road[1]));
        assertEquals(Burrow.FILL_H, Burrow.work(m, road[0], road[1]));
        Production.Building car = car();
        Vehicles.Ride r = new Vehicles.Ride(List.of(car), true, 1, 0, "");
        Travel.Walk one = Travel.drive(r, 2, road[0] + 0.5, road[1] - 0.5, road[0] + 0.5, road[1] + 0.5, 1, 9, 0, false, false, WorldMapTest.fixed(0.999999));
        assertEquals(1, Vehicles.lastFilled);
        assertEquals(0, Vehicles.lastCleared);
        assertTrue(one.hours() >= Burrow.FILL_H / 2 && one.hours() < Burrow.FILL_H / 2 + 1, one.hours() + " h");
        assertFalse(Vehicles.blocked(m, road[0], road[1]), "filled");
    }

    private Production.Building car() {
        Production.Building b = new Production.Building();
        b.id = "b77"; b.kind = "Car"; b.name = "Car"; b.tier = 2; b.condition = 100; b.fuel = 1000;
        return b;
    }

    @Test
    void theHolesAreSavedAndHeardOf() throws Exception {
        java.nio.file.Path f = java.nio.file.Files.createTempFile("travel", ".json");
        Travel.file = f;
        Vehicles.sunk.add(5 * Travel.map.w + 6);
        Travel.save();
        assertTrue(java.nio.file.Files.readString(f).contains("\"sunk\""));
        String far = Burrow.news(Travel.map, List.of(new int[]{5, 6}), 5, 6, 0.1), near = Burrow.news(Travel.map, List.of(new int[]{5, 6}), 5, 6, 15);
        assertEquals("", Burrow.news(Travel.map, List.of(), 5, 6, 15));
        assertEquals("", far, "half a sector off is out of a hundred metres");
        assertTrue(near.contains("a stretch of road fell in near here"), near);
        java.nio.file.Files.deleteIfExists(f);
    }

    @Test
    void theHeapsOfItsClearedDenGiveWhatItDugUp() {
        assertEquals(1, Burrow.hoard(List.of("krtek", "dogs"), new Random(3)).size());
        assertEquals(3, Burrow.hoard(List.of("krtek-old"), new Random(3)).size());
        assertEquals(0, Burrow.hoard(List.of("boar"), new Random(3)).size());
        PlayerMock p = player();
        assertTrue(Burrow.search(plugin, p).startsWith("!"), "no heaps here");
        Burrow.cleared(List.of("krtek"), new Random(3));
        assertTrue(Burrow.open());
        String id = Burrow.heap.get(0);
        String r = Burrow.search(plugin, p);
        assertTrue(r.contains(Items.title(id)), r);
        boolean has = false;
        for (org.bukkit.inventory.ItemStack it : p.getInventory().getContents()) if (id.equals(Items.id(it))) has = true;
        assertTrue(has, "in his pack: " + id);
        assertFalse(Burrow.open(), "searched once");
    }

    @Test
    void aCartAndAnEngineAreFeltFurtherAnEngineEvenAtRest() {
        int p = 4;
        assertEquals(0, Senses.vehicle(p, false, false), 1e-9, "a cart at rest");
        assertEquals(32, Senses.vehicle(p, false, true), 1e-9, "a cart on the move as the heaviest tread");
        assertEquals(48, Senses.vehicle(p, true, false), 1e-9, "an engine running: half as far again");
        assertEquals(48, Senses.vehicle(p, true, true), 1e-9);
        assertTrue(Senses.vehicle(p, true, true) > Senses.tremor(p, Senses.MOVED, 0, 3, false));
    }
}
