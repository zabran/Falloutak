package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 42 (found 0.139.0): an enemy fires its gun's burst by Fallout 2's spray and its rocket bursts where it lands. The spray is
 * Fallout 2's whole (`_compute_spray` with `_shoot_along_path`, RULED 11-14 "F2's"): the rounds at the target, the centre's misses on
 * through him, the side lines, everyone met on them; the first roll only decides the crit and the critical failure. When an enemy
 * bursts: Fallout 2's AI packet "be_careful" (a to-hit of 50 % or more). A rocket he would catch himself or his own in: held (F2's
 * `_combat_safety_invalidate_weapon`, the radius less his Intelligence under 5).
 */
class BurstAndRocketTest extends MockGame {

    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); }

    private static java.util.function.IntSupplier dice(Integer... rolls) {
        Deque<Integer> q = new ArrayDeque<>(List.of(rolls));
        return () -> { assertFalse(q.isEmpty(), "a die more than the rule rolls"); return q.poll(); };
    }

    @Test
    void theSprayIsFallout2sWhole() {
        // 10 rounds, every roll hits: 1 at him (half the centre third), the centre's other 2 fly on through him, the sides' 7 meet nobody
        assertArrayEquals(new int[]{3}, Combat.spray(10, false, new int[][]{{0}, {}, {}}, new int[]{60}, () -> 1));
        // the first roll fails, yet the centre's 3 rounds fly on along the line and hit him (F2: it gates only the crit and the critical failure)
        assertArrayEquals(new int[]{3}, Combat.spray(10, false, new int[][]{{0}, {}, {}}, new int[]{60}, dice(100, 1, 1, 1)));
        // one standing in front of him on the centre line takes the line's rounds first
        assertArrayEquals(new int[]{1, 2}, Combat.spray(10, false, new int[][]{{1, 0}, {}, {}}, new int[]{60, 60}, () -> 1));
        // the crit's +20 is for the rounds at him only, not for the line's: 65 hits at 60 + 20, then 65 misses the line at 60
        assertArrayEquals(new int[]{1}, Combat.spray(10, true, new int[][]{{0}, {}, {}}, new int[]{60}, dice(65, 65)));
        assertArrayEquals(new int[]{0}, Combat.spray(10, false, new int[][]{{0}, {}, {}}, new int[]{60}, dice(65, 65)));
        // 3 rounds: 1 at him, none more in the centre, 1 on each side line
        assertArrayEquals(new int[]{1, 1, 1}, Combat.spray(3, false, new int[][]{{0}, {1}, {2}}, new int[]{60, 60, 60}, () -> 1));
        // a line goes on past a body whose roll failed
        assertArrayEquals(new int[]{1, 0, 1}, Combat.spray(3, false, new int[][]{{0}, {1, 2}, {}}, new int[]{60, 60, 60}, dice(1, 100, 1)));
    }

    @Test
    void theKillXpsBurstIsWhatTheSprayPutsOnALoneTarget() {
        assertEquals(1, Combat.burstAtTarget(3), "the raider's pistol: 1 round, as a single shot");
        assertEquals(3, Combat.burstAtTarget(10));
        for (int r = 1; r <= 20; r++)
            assertEquals(Combat.burstAtTarget(r), Combat.spray(r, false, new int[][]{{0}, {}, {}}, new int[]{100}, () -> 1)[0], "a burst of " + r);
    }

    @Test
    void theLinesStopAfterSixOthers() {
        // 20 rounds: centre 6 (3 at him), left 6, right 8; the 3 at him miss; on the right line each of 8 bystanders takes one round
        // and lets the next pass (a hit, then a miss): F2 stops at 6 others hit, so the 7th and 8th take none though 2 rounds are left
        Integer[] rolls = {100, 100, 100, 1, 100, 1, 100, 1, 100, 1, 100, 1, 100, 1, 100};
        int[] chance = new int[9];
        java.util.Arrays.fill(chance, 60);
        int[] h = Combat.spray(20, false, new int[][]{{}, {}, {1, 2, 3, 4, 5, 6, 7, 8}}, chance, dice(rolls));
        assertArrayEquals(new int[]{0, 1, 1, 1, 1, 1, 1, 0, 0}, h);
    }

    @Test
    void theEnemyBurstsWhenSureAndMindsItsOwnBlast() {
        assertTrue(Raiders.burstPicked(50), "be_careful: 50 % or more");
        assertFalse(Raiders.burstPicked(49));
        Battle.Mode smg = Raiders.burstMode(Battle.GEAR.get("9mm SMG"));
        assertNotNull(smg);
        assertEquals(10, smg.ammo());
        assertNull(Raiders.burstMode(Battle.SMG), "a pistol has none of its own: fast fire comes from his Guns (the 209th)");
        assertNull(Raiders.burstMode(Battle.GEAR.get("Recurve bow")), "a bow has no burst");
        assertNull(Raiders.burstMode(Battle.GEAR.get("Rocket launcher")));
        assertEquals(2, Raiders.mindedRadius(2, 5));
        assertEquals(1, Raiders.mindedRadius(2, 4), "the hover robot's Intelligence 4");
        assertEquals(0, Raiders.mindedRadius(2, 1), "the turret's 1: it does not mind its blast");
        assertFalse(Raiders.rocketSafe(1, 1.0, List.of()), "himself within the radius (F2's <=)");
        assertTrue(Raiders.rocketSafe(1, 1.5, List.of()));
        assertFalse(Raiders.rocketSafe(2, 5, List.of(1.5)), "one of his own closer than the radius");
        assertTrue(Raiders.rocketSafe(2, 5, List.of(2.0)), "a friend AT the radius is spared (F2's <)");
    }

    @Test
    void theLinesMeetWhoeverStandsOnThem() {
        Location eye = new Location(world, 0.5, 5.62, 0.5);
        LivingEntity target = (LivingEntity) world.spawnEntity(new Location(world, 0.5, 4, 6.5), EntityType.ZOMBIE);
        LivingEntity front = (LivingEntity) world.spawnEntity(new Location(world, 0.5, 4, 3.5), EntityType.ZOMBIE);
        LivingEntity behind = (LivingEntity) world.spawnEntity(new Location(world, 0.5, 4, 9.5), EntityType.ZOMBIE);
        LivingEntity aside = (LivingEntity) world.spawnEntity(new Location(world, 4.5, 4, 3.5), EntityType.ZOMBIE);
        Battle.SprayLines sl = Battle.sprayLines(eye, target, 25, null, x -> true);
        assertSame(target, sl.bodies().get(0));
        int[] centre = sl.lines()[0];
        assertEquals(3, centre.length, "the one in front, him, the one behind");
        assertSame(front, sl.bodies().get(centre[0]));
        assertSame(target, sl.bodies().get(centre[1]));
        assertSame(behind, sl.bodies().get(centre[2]));
        assertFalse(sl.bodies().contains(aside), "4 blocks off every line");
        Battle.SprayLines none = Battle.sprayLines(eye, target, 25, null, x -> x == target);
        assertArrayEquals(new int[]{0}, none.lines()[0], "those not of the fight are not met");
    }

    private void enemies(Battle.Fight f) { for (int i = 0; i < 200 && f.enemyPhase && !f.over; i++) server.getScheduler().performTicks(20); }

    private Battle.Target lone(PlayerMock a, String foe, double dz) {
        String key = "robot:" + foe + "@test";
        Travel.map.kinds.put(key, new WorldMap.Kind(key, "the test robot [made up]", 1, 1, 1.0, new double[]{1, 1, 1, 1}, "sight", 1, 1, 46, 1));
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get(key), "fight", 1), true));
        Travel.sceneTerrain = "field";
        String r = Travel.battleMap(plugin, a, Arena.Mode.AMBUSH);
        assertFalse(r.startsWith("!"), r);
        Battle.Fight g = plugin.battle.state(a).fight;
        UUID u = g.targets.keySet().iterator().next();
        Location here = a.getLocation();   // the field's own cover cleared between them: a clear line, nowhere it must step out of
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= (int) Math.ceil(dz) + 2; z++) for (int y = 0; y <= 2; y++)
            world.getBlockAt(here.getBlockX() + x, here.getBlockY() + y, here.getBlockZ() + z).setType(org.bukkit.Material.AIR);
        Location at = a.getLocation().clone().add(0, 0, dz);
        at.setDirection(a.getLocation().toVector().subtract(at.toVector()));
        Entity e = server.getEntity(u);
        e.teleport(at);
        return g.targets.get(u);
    }

    @Test
    void aSecurityRobotFiresItsBurstAtYou() {
        PlayerMock a = player();
        Character c = plugin.character(a);
        Battle.Target guard = lone(a, "security-robot", 4);
        guard.gunHealth = guard.gun.maxHealth;   // a gun in full condition does not jam
        int hp = c.hp;
        plugin.battle.d100 = () -> 2;   // every roll hits, none is a crit
        said(a);
        plugin.battle.endTurnFor(a);
        enemies(plugin.battle.state(a).fight);
        server.getScheduler().performTicks(400);
        String heard = said(a);
        assertTrue(heard.contains("fires a burst of 10 at you"), heard);
        assertTrue(heard.contains("3 of the 10 round(s) hit you"), "1 at you, the centre's 2 on through you: " + heard);
        assertTrue(c.hp < hp, heard);
        assertTrue(guard.ammo <= guard.gun.magazine - 10, "the burst's 10 rounds spent: " + guard.ammo);
        plugin.battle.stop(a);
    }

    @Test
    void aHoverRobotsRocketBurstsOnYou() {
        PlayerMock a = player();
        Character c = plugin.character(a);
        Battle.Target hover = lone(a, "hover-robot", 6);
        int hp = c.hp;
        plugin.battle.d100 = () -> 2;
        said(a);
        plugin.battle.endTurnFor(a);
        enemies(plugin.battle.state(a).fight);
        server.getScheduler().performTicks(400);
        String heard = said(a);
        assertTrue(heard.contains("fires a rocket at you") && heard.contains("it bursts on you"), heard);
        assertTrue(heard.contains("To hit") && heard.contains("Rockets 60"), "its own skill named: " + heard);
        assertFalse(heard.contains("Strength"), "its own weapon has no Strength minimum (OPEN 41; its S 3, the launcher's 6): " + heard);
        assertTrue(c.hp < hp, "the blast (35-100) on him: " + heard);
        assertEquals(0, hover.ammo, "its one rocket spent");
        plugin.battle.stop(a);
    }

    @Test
    void aHoverRobotHoldsItsRocketWhenYouStandRightBesideIt() {
        PlayerMock a = player();
        Character c = plugin.character(a);
        Battle.Target hover = lone(a, "hover-robot", 1);   // its Intelligence 4 minds 1 block of the 2-block blast
        int hp = c.hp;
        said(a);
        plugin.battle.endTurnFor(a);
        enemies(plugin.battle.state(a).fight);
        server.getScheduler().performTicks(400);
        String heard = said(a);
        assertTrue(heard.contains("holds his fire") && heard.contains("it would burst on him"), heard);
        assertFalse(heard.contains("fires a rocket at you"), heard);
        assertEquals(1, hover.ammo, "the rocket still in the tube");
        assertEquals(hp, c.hp);
        plugin.battle.stop(a);
    }
}
