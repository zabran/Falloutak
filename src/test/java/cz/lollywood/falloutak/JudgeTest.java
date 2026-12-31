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
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 291 (RULED 12-31, the 275th and 276th): every foe goes for the danger first and leaves the downed and the harmless; one that thinks also whom it can hardly hit or hurt.
 */
class JudgeTest extends MockGame {

    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); }

    /** The two of the party before one foe: {@code a} 6 blocks from it, {@code b} 12 blocks, on bare ground, both facing it. */
    private PlayerMock a, b;
    private Battle.Fight f;
    private UUID u;
    private Battle.Target t;
    private LivingEntity le;

    private void meet(String kind) {
        a = player();
        b = player(2.5, 0.5, false);
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get(kind), "fight", 1), true));
        Travel.sceneTerrain = "road";
        String r = Travel.battleMap(plugin, a, Arena.Mode.AMBUSH);
        assertTrue(r.startsWith("AMBUSH"), r);
        f = plugin.battle.fightOf(a);
        u = f.dummies.stream().filter(x -> f.targets.get(x).operator == null).findFirst().orElseThrow();
        t = f.targets.get(u);
        le = (LivingEntity) server.getEntity(u);
        Location c = new Location(world, f.field.getCenterX(), a.getLocation().getY(), f.field.getCenterZ()).toBlockLocation().add(0.5, 0, 0.5);
        for (int x = -16; x <= 16; x++) for (int z = -16; z <= 16; z++) for (int y = 0; y <= 6; y++)
            world.getBlockAt(c.getBlockX() + x, c.getBlockY() + y, c.getBlockZ() + z).setType(Material.AIR);
        le.teleport(at(c, 0, 0, a));
        a.teleport(at(c, 6, 0, null));
        b.teleport(at(c, 0, 12, null));
        le.teleport(at(c, 0, 0, a));
        for (PlayerMock p : List.of(a, b)) plugin.battle.state(p).faceYaw = yaw(p.getLocation(), le.getLocation());
        if (kind.startsWith("raiders")) { t.melee = false; t.gun = Battle.GEAR.get("9mm pistol"); t.ammo = 10; }   // whatever kit the draw gave him
        t.beam = 0;
        t.a[Rules.P] = 10;
        t.gunHealth = t.gun == null ? 1 : t.gun.maxHealth;
        assertEquals(a, prey(), "the nearest, both worth it");
    }

    private Location at(Location c, double x, double z, PlayerMock look) {
        Location l = c.clone().add(x, 0, z);
        l.setYaw(look == null ? 0 : -45);
        return l;
    }

    private static float yaw(Location from, Location to) { return (float) Math.toDegrees(Math.atan2(-(to.getX() - from.getX()), to.getZ() - from.getZ())); }

    private Object prey() { return plugin.battle.raiders.prey(f, u, plugin.battle.players(f)); }

    private void shield(PlayerMock p, String name) {
        Battle.State s = plugin.battle.state(p);
        s.shield = name;
        s.shieldHealth = Data.SHIELDS.get(name).health();
        p.getInventory().setItemInMainHand(null);
    }

    @Test
    void theOrder() {
        int[] best = {Judge.rank(false, true, true, true), Judge.rank(false, true, false, true), Judge.rank(false, false, true, true), Judge.rank(false, false, false, true),
                Judge.rank(true, true, true, true), Judge.rank(true, true, false, true)};
        for (int i = 1; i < best.length; i++) assertTrue(best[i] > best[i - 1], "worth and at hand, worth going to, poor at hand, poor, harmless: " + i);
        assertTrue(Judge.rank(false, false, true, false) < Judge.rank(false, true, false, false), "one who cannot get to the better takes whom he can attack");
        assertTrue(Judge.hurts(20, 5) && !Judge.hurts(20, 4.9) && !Judge.hurts(2, 0.9), "a quarter of the hit, and a point at least");
        assertEquals(10, Judge.HIT, "Fallout 2's min_to_hit: the median packet's, its raider's");
    }

    @Test
    void aShieldHisGunDoesNotPierceSendsHimToAnother() {
        meet("raiders:pond");
        t.gun = Battle.GEAR.get("9mm pistol");
        shield(a, "Workshop steel shield");
        double wear = plugin.battle.state(a).shieldHealth;
        assertEquals(b, prey(), "the steel stops his 9 mm: he takes the man without one");
        assertEquals(wear, plugin.battle.state(a).shieldHealth, "looking wears nothing");
        plugin.battle.state(a).faceYaw += 180;
        assertEquals(a, prey(), "his back turned, the shield covers nothing");
        plugin.battle.state(a).faceYaw += 180;
        t.gun = Battle.GEAR.values().stream().filter(w -> w.skill.equals("Guns") && w.blastMax == 0 && w.minDmg >= 25 && w.range >= 20).findFirst().orElseThrow();
        t.gunHealth = t.gun.maxHealth;
        t.a[Rules.S] = 10;
        assertEquals(a, prey(), "a heavy rifle goes through it: the nearest again");
        t.gun = Battle.GEAR.get("9mm pistol");
        shield(b, "Workshop steel shield");
        assertEquals(a, prey(), "both behind steel: the nearest, as ever");
        plugin.battle.stop(a);
    }

    @Test
    void oneHeCanHardlyHitIsNotWorthTheRound() {
        meet("raiders:pond");
        t.skill = 30;
        Battle.State s = plugin.battle.state(a);
        int before = plugin.battle.raiders.chanceNow(a, s, plugin.character(a), le, t, t.gun.modes.get(0));
        assertTrue(before >= Judge.HIT, "bare, he would hit him " + before);
        for (int k = 1; k <= 3; k++) {   // three posts between them: their line passes, his aim does not
            Battle.Target post = new Battle.Target("post " + k);
            LivingEntity e = (LivingEntity) world.spawnEntity(le.getLocation().add(k * 1.5, 0, 0), org.bukkit.entity.EntityType.ZOMBIE);
            f.targets.put(e.getUniqueId(), post);
        }
        int now = plugin.battle.raiders.chanceNow(a, s, plugin.character(a), le, t, t.gun.modes.get(0));
        if (now < Judge.HIT) assertEquals(b, prey(), "at " + now + " % he shoots at the other");
        else { t.skill -= now; assertTrue(plugin.battle.raiders.chanceNow(a, s, plugin.character(a), le, t, t.gun.modes.get(0)) < Judge.HIT); }
        plugin.battle.stop(a);
    }

    @Test
    void aManWithNoTurnIsLeftWhileAnotherStands() {
        meet("raiders:pond");
        plugin.character(a).survival.put(Rules.Stat.OXYGEN, 0.0);
        assertTrue(plugin.character(a).unconscious());
        assertEquals(b, prey(), "he goes for the one still standing");
        plugin.character(b).survival.put(Rules.Stat.OXYGEN, 0.0);
        assertEquals(a, prey(), "nobody else: the nearest");
        plugin.character(a).survival.put(Rules.Stat.OXYGEN, 50.0);
        plugin.character(b).survival.put(Rules.Stat.OXYGEN, 50.0);
        assertEquals(a, prey());
        Battle.State s = plugin.battle.state(a);   // knocked out: his next turn gone, on the ground
        s.lostTurns = 1;
        s.legs.clear();
        s.legs.add(new Battle.Leg(2, a.getLocation().toBlockLocation()));
        assertEquals(b, prey(), "and not for one knocked out");
        plugin.battle.stop(a);
    }

    @Test
    void aDroneThatOnlyLooksIsLeftAloneAnArmedOneIsNot() {
        meet("raiders:pond");
        Battle.Target kite = Arena.target(Arena.FOES.get("drone-kite"), "kite", new Random(1));
        kite.group = 99;
        kite.ally = true;
        LivingEntity ke = (LivingEntity) world.spawnEntity(le.getLocation().add(2, 0, 2), org.bukkit.entity.EntityType.ZOMBIE);
        f.targets.put(ke.getUniqueId(), kite);
        f.dummies.add(ke.getUniqueId());
        assertTrue(Judge.looker(kite));
        assertEquals(a, prey(), "the kite is nearer, and carries nothing");
        kite.bombs = 1;
        assertFalse(Judge.looker(kite));
        assertEquals(ke.getUniqueId(), prey(), "a grenade under it: the nearest");
        assertFalse(Judge.looker(Arena.target(Arena.FOES.get("drone-fpv"), "fpv", new Random(1))), "the FPV dives");
        assertFalse(Judge.looker(Arena.target(Arena.FOES.get("raider"), "raider", new Random(1))));
        for (String dull : List.of("raider-melee", "patrol", "turret")) assertTrue(Judge.wits(Arena.target(Arena.FOES.get(dull), dull, new Random(1))), dull + " thinks");
        plugin.battle.stop(a);
    }

    @Test
    void anAnimalGoesForTheNearestDangerWhateverHeHolds() {
        meet("creature:boar");
        assertFalse(Judge.wits(t));
        shield(a, "Composite shield");
        assertEquals(a, prey());
        plugin.character(a).survival.put(Rules.Stat.OXYGEN, 0.0);
        assertEquals(b, prey(), "but not for one lying there, while another is up");
        plugin.battle.stop(a);
    }

    @Test
    void oneWithNoWayToTheBetterTakesWhomHeCan() {
        meet("raiders:pond");
        t.gun = Battle.GEAR.get("9mm pistol");
        shield(a, "Workshop steel shield");
        Location bl = b.getLocation();   // b behind a wall: heard, not in his line
        for (int x = -3; x <= 3; x++) for (int y = 0; y <= 4; y++) world.getBlockAt(bl.getBlockX() + x, bl.getBlockY() + y, bl.getBlockZ() - 2).setType(Material.STONE);
        assertEquals(b, prey(), "he walks to the better");
        t.noWay = f.round;
        assertEquals(a, prey(), "no way there: he shoots at the shield");
        f.round += Judge.NO_WAY;
        assertEquals(b, prey(), "and tries again later");
        plugin.battle.stop(a);
    }
}
