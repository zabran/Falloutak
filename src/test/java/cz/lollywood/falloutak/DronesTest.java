package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 28 (RULED rounds 2-4 and 11-29, `05d-MACHINES` §2): the accepted table's six drones as battle-map statblocks, AI-flown, each its
 * own turn: the FPV dives and bursts, the bomber drops its grenades from above, the recon spots for its side, the rifle drone flies to a
 * shot, the wheeled one is cover, the tracked one's mortar fires over the cover at one its side sees; against the flyers a shotgun +20,
 * a net or an EMP on what keeps them up brings them down.
 */
class DronesTest extends MockGame {

    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); }

    private static Battle.Target of(String key) { return Arena.target(Arena.FOES.get(key), key, new Random(1)); }

    @Test
    void theSixDronesAreTheAcceptedTableWithTheirHpByMass() {
        Object[][] table = {{"drone-fpv", 6, 50, 0, true}, {"drone-bomber", 10, 40, 0, true}, {"drone-recon", 4, 50, 0, true},
                {"drone-rifle", 21, 35, 2, true}, {"drone-wheeled", 57, 15, 4, false}, {"drone-tracked", 81, 10, 8, false}};
        for (Object[] row : table) {
            Battle.Target t = of((String) row[0]);
            assertEquals(row[1], t.hpMax, row[0] + ": its HP from its sourced mass (TODO 88)");
            assertEquals(row[2], t.ac, row[0] + ": AC");
            assertEquals(row[3], t.dt, row[0] + ": DT");
            assertEquals(row[4], t.flying(), row[0] + ": flies");
            assertTrue(t.machine && Battle.machine(t), row[0] + " is a machine (no blood, no morale, Electrical × 2)");
            assertTrue(Battle.killXp(t) > 0, row[0] + ": a kill pays");
        }
        assertEquals(3, of("drone-bomber").bombs);
        assertEquals(6, of("drone-tracked").mortar);
        assertTrue(of("drone-fpv").drone.dive() && of("drone-recon").drone.spotter());
        assertEquals(30, of("drone-wheeled").drone.cover());
        assertEquals(List.of(30, 20, 25, 20, 12, 8), List.of(of("drone-fpv").drone.move(), of("drone-bomber").drone.move(),
                of("drone-recon").drone.move(), of("drone-rifle").drone.move(), of("drone-wheeled").drone.move(), of("drone-tracked").drone.move()),
                "the table's moves a turn");
    }

    @Test
    void aFlightGoesStraightAndStopsAtAWallOrItsMove() {
        Vector from = new Vector(0, 7, 0), to = new Vector(10, 7, 0);
        List<Vector> way = Drones.flight(from, to, 4, v -> true);
        assertEquals(4, way.size());
        assertEquals(4, way.get(3).getX(), 1e-9);
        way = Drones.flight(from, to, 30, v -> true);
        assertEquals(10, way.size());
        assertEquals(to, way.get(way.size() - 1), "within its move it gets there");
        way = Drones.flight(from, to, 30, v -> v.getX() < 3);
        assertEquals(2, way.size(), "a wall at 3: it stops before it");
        assertEquals(7 + Drones.HOVER, Drones.over(new Vector(0, 7, 0)).getY(), 1e-9);
        assertTrue(Drones.overhead(new Vector(0.5, 10, 0.5), new Vector(1, 7, 1)));
        assertFalse(Drones.overhead(new Vector(3, 10, 0), new Vector(0, 7, 0)));
    }

    @Test
    void theCountersAgainstThem() {
        Battle.Target fpv = of("drone-fpv"), wheeled = of("drone-wheeled"), raider = of("raider");
        assertEquals(20, Battle.shotgunAtFlyer(fpv, Battle.GEAR.get("Pump shotgun")));
        assertEquals(0, Battle.shotgunAtFlyer(fpv, Battle.GEAR.get("9mm SMG")), "a shotgun only");
        assertEquals(0, Battle.shotgunAtFlyer(wheeled, Battle.GEAR.get("Pump shotgun")), "a flyer only");
        assertEquals(3, Battle.inTheWayOf(wheeled), "behind the wheeled drone: −30");
        assertEquals(1, Battle.inTheWayOf(raider), "one in the way: −10");
        assertEquals(1, Battle.inTheWayOf(null));
        // the net: a flyer's rotors fouled; a wheeled drone only entangled
        fpv.entangled = 2;
        assertTrue(Battle.netDowns(fpv) && fpv.dead);
        wheeled.entangled = 2;
        assertFalse(Battle.netDowns(wheeled) || wheeled.dead);
        // an EMP on what keeps a flyer up drops it; a wheeled one only stops moving
        Battle.Target rifle = of("drone-rifle"), w2 = of("drone-wheeled");
        assertTrue(String.join(", ", Emp.robotOff(rifle, Rules.Part.LEFT_LEG, 15)).contains("IT FALLS AND SMASHES"));
        assertTrue(rifle.dead);
        assertFalse(String.join(", ", Emp.robotOff(w2, Rules.Part.LEFT_LEG, 15)).contains("FALLS"));
        assertTrue(w2.legsOff && !w2.dead);
    }

    private void enemies(Battle.Fight f) { for (int i = 0; i < 200 && f.enemyPhase && !f.over; i++) server.getScheduler().performTicks(20); }

    /** The test lair's drones on the battle map, the field's own cover cleared round the player; returns them in spawn order. */
    private List<UUID> lair(PlayerMock a, String foe, int count) {
        String key = "robot:" + foe + "@test";
        Travel.map.kinds.put(key, new WorldMap.Kind(key, "the test drones [made up]", 1, 1, 1.0, new double[]{1, 1, 1, 1}, "sight", 1, 1, 46, 1));
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get(key), "fight", count), true));
        Travel.sceneTerrain = "field";
        String r = Travel.battleMap(plugin, a, Arena.Mode.AMBUSH);
        assertFalse(r.startsWith("!"), r);
        Location here = a.getLocation();
        for (int x = -3; x <= 3; x++) for (int z = -20; z <= 20; z++) for (int y = 0; y <= 5; y++)
            world.getBlockAt(here.getBlockX() + x, here.getBlockY() + y, here.getBlockZ() + z).setType(Material.AIR);
        return new ArrayList<>(plugin.battle.state(a).fight.targets.keySet());
    }

    @Test
    void aMixedLairFieldsEachOfItsKindsInTurn() {   // TODO 89: several drone kinds as one lair, so the tracked one's mortar has its recon
        String key = "robot:drone-recon+drone-rifle+drone-wheeled+drone-tracked@somewhere";
        List<String> six = new ArrayList<>();
        for (int n = 0; n < 6; n++) six.add(Arena.kitFor(key, 2, new Random(1), n).key());
        assertEquals(List.of("drone-recon", "drone-rifle", "drone-wheeled", "drone-tracked", "drone-recon", "drone-rifle"), six);
        assertEquals("drone-recon", Arena.foe(key).key(), "a mixed lair's first stands for it");
        assertEquals(List.of("security-robot"), Arena.mix("robot:security-robot@somewhere").stream().map(Arena.Foe::key).toList(), "a plain lair: one");
        PlayerMock a = player();
        said(a);
        List<UUID> ids = lair(a, "drone-recon+drone-tracked", 2);
        String intro = said(a);
        assertTrue(intro.contains("2 × Recon drone / Tracked drone"), intro);
        Battle.Fight f = plugin.battle.state(a).fight;
        assertEquals(2, ids.size());
        assertTrue(ids.stream().map(f.targets::get).anyMatch(t -> t.name.startsWith("Recon drone")), "its recon");
        assertTrue(ids.stream().map(f.targets::get).anyMatch(t -> t.name.startsWith("Tracked drone") && t.mortar > 0), "its mortar, in the same fight");
    }

    private void put(PlayerMock a, UUID u, double dz, double dy) {
        Location at = a.getLocation().clone().add(0, dy, dz);
        at.setDirection(a.getLocation().toVector().subtract(at.toVector()).setY(0));
        server.getEntity(u).teleport(at);
    }

    private String turn(PlayerMock a) {
        said(a);
        plugin.battle.endTurnFor(a);
        enemies(plugin.battle.state(a).fight);
        server.getScheduler().performTicks(400);
        return said(a);
    }

    @Test
    void theFpvFliesInAndBurstsOnYou() {
        PlayerMock a = player();
        Character c = plugin.character(a);
        UUID u = lair(a, "drone-fpv", 1).get(0);
        put(a, u, 8, Drones.HOVER);
        Battle.Target fpv = plugin.battle.state(a).fight.targets.get(u);
        int hp = c.hp;
        plugin.battle.d100 = () -> 2;
        String heard = turn(a);
        assertTrue(heard.contains("dives at you") && heard.contains("it bursts on you"), heard);
        assertTrue(fpv.dead, "spent in its own blast");
        assertTrue(c.hp < hp, heard);
        plugin.battle.stop(a);
    }

    @Test
    void theBomberFliesOverYouAndDrops() {
        PlayerMock a = player();
        Character c = plugin.character(a);
        UUID u = lair(a, "drone-bomber", 1).get(0);
        put(a, u, 6, Drones.HOVER);
        Battle.Target bomber = plugin.battle.state(a).fight.targets.get(u);
        int hp = c.hp;
        plugin.battle.d100 = () -> 2;
        String heard = turn(a);
        assertTrue(heard.contains("drops a grenade on you from 3 blocks"), heard);
        assertTrue(bomber.bombs < 3, "one a drop: " + bomber.bombs);
        assertTrue(c.hp < hp, heard);
        assertFalse(bomber.dead, "3 blocks above its own grenade it is out of the blast (measured in 3D)");
        plugin.battle.stop(a);
    }

    @Test
    void theRifleDroneShootsFromTheAir() {
        PlayerMock a = player();
        UUID u = lair(a, "drone-rifle", 1).get(0);
        put(a, u, 8, Drones.HOVER);
        Battle.Target rifle = plugin.battle.state(a).fight.targets.get(u);
        rifle.gunHealth = rifle.gun.maxHealth;
        plugin.character(a).hp = 1000;   // he lives through it: the fight (and its figures) stay for the check
        plugin.battle.d100 = () -> 2;
        String heard = turn(a);
        assertTrue(heard.contains("Rifle drone fires"), heard);
        assertTrue(heard.contains("Guns 60"), "its AI's skill: " + heard);
        assertTrue(server.getEntity(u).getLocation().getY() > a.getLocation().getY() + 2, "it shoots from the air");
        plugin.battle.stop(a);
    }

    @Test
    void theReconSpotsForItsSide() {
        PlayerMock a = player();
        List<UUID> two = lair(a, "drone-recon", 2);
        Battle.Fight f = plugin.battle.state(a).fight;
        UUID near = two.get(0), far = two.get(1);
        put(a, near, 6, 0);
        put(a, far, -30, 0);   // beyond its hearing (Perception 10 × 2 in a fight)
        Battle.Target spotter = f.targets.get(near), other = f.targets.get(far);
        other.drone = null;   // the other one a plain member of its side, turned away from the player
        Location away = server.getEntity(far).getLocation();
        away.setDirection(new Vector(0, 0, -1));
        server.getEntity(far).teleport(away);
        assertFalse(plugin.battle.perceives(other, (LivingEntity) server.getEntity(far), a), "it does not see him itself");
        assertTrue(plugin.battle.perceives(spotter, (LivingEntity) server.getEntity(near), a), "the recon sees him");
        assertTrue(plugin.battle.raiders.spotted(f, other, a, true), "its recon sees him: its side does");
        assertEquals(a, plugin.battle.raiders.pick(f, far, List.of(a)), "so it goes for him");
        spotter.drone = null;
        assertFalse(plugin.battle.raiders.spotted(f, other, a, true), "with no recon, nobody spots for it");
        assertNull(plugin.battle.raiders.pick(f, far, List.of(a)));
        plugin.battle.stop(a);
    }

    @Test
    void theTrackedDronesMortarFiresOverTheCoverAtOneItsReconSees() {
        PlayerMock a = player();
        Character c = plugin.character(a);
        List<UUID> two = lair(a, "drone-tracked", 2);
        Battle.Fight f = plugin.battle.state(a).fight;
        UUID seer = two.get(0), hidden = two.get(1);
        put(a, seer, -6, 0);
        put(a, hidden, 14, 0);
        Location here = a.getLocation();   // a wall between him and the hidden one
        for (int x = -3; x <= 3; x++) for (int y = 0; y <= 4; y++) world.getBlockAt(here.getBlockX() + x, here.getBlockY() + y, here.getBlockZ() + 7).setType(Material.STONE);
        Battle.Target h = f.targets.get(hidden);
        Battle.Target st = f.targets.get(seer);
        st.drone = new Drones.Spec(false, 8, false, 0, true, null, 0);   // the test's spotter: the one that sees him spots for its side
        for (Battle.Target t : f.targets.values()) t.gunHealth = t.gun.maxHealth;
        c.hp = 1000;   // he lives through the seer's own fire, so the hidden one gets its turn
        int rounds = h.mortar, hp = c.hp;
        plugin.battle.d100 = () -> 2;
        String heard = turn(a);
        assertTrue(heard.contains("fires its mortar at you over the cover"), heard);
        int most = Battle.initiative(h) > c.initiative() ? 2 : 1;   // its turns before his next: round 1, and round 2's start when its Initiative leads
        assertTrue(h.mortar < rounds && h.mortar >= rounds - most, "fired at most once a turn of its: " + h.mortar + " of " + rounds);
        assertTrue(c.hp < hp || c.dead, heard);
        plugin.battle.stop(a);
    }
}
