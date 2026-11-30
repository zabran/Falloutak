package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 87 (RULED 11-30: *"The missed shot - yes."*): a missed single shot flies on along its line, Fallout 2's `_check_ranged_miss`:
 * each body met, the missed target skipped, is struck on a d100 of at most a third of the shooter's to-hit at it (5 a dead one); the
 * first struck takes it, unaimed, no crit. The player's shots and the enemies' alike.
 */
class StrayShotTest extends MockGame {
    /** Every roll 100 (every attack misses, never a critical failure) but the missed shot's flight's, 1 (it strikes the first it meets). */
    static int strayOnly() {
        for (StackTraceElement f : Thread.currentThread().getStackTrace()) if (f.getMethodName().equals("strayHit")) return 1;
        return 100;
    }

    private static java.util.function.IntSupplier rolls(int... r) {
        int[] i = {0};
        return () -> r[i[0]++];
    }

    @Test
    void theFirstOnTheLineItsRollAllowsTakesIt() {
        int[] line = {2, 0, 1, 3};   // one in front of the target, the target, two behind him
        int[] chance = {90, 59, 90, 90};
        boolean[] alive = new boolean[4];
        int[] used = {0};
        int[] r = {31, 19};
        assertEquals(1, Combat.strayHit(line, 0, chance, alive, () -> r[used[0]++]), "90 / 3 = 30: 31 misses the one in front; 59 / 3 = 19: 19 strikes");
        assertEquals(2, used[0], "the target is never rolled for, nor anyone past the one struck");
        assertEquals(3, Combat.strayHit(line, 0, chance, alive, rolls(31, 20, 30)), "20 misses the 19; the last one's 30 holds");
        assertEquals(-1, Combat.strayHit(line, 0, chance, alive, rolls(31, 20, 31)), "nobody struck: on into the ground");
        boolean[] dead = {false, true, false, false};
        assertEquals(1, Combat.strayHit(line, 0, chance, dead, rolls(31, 5)), "a dead body: 5");
        assertEquals(3, Combat.strayHit(line, 0, chance, dead, rolls(31, 6, 30)), "6 misses the dead one");
        assertEquals(-1, Combat.strayHit(new int[]{0}, 0, new int[]{90}, new boolean[1], () -> 1), "the target alone on the line");
    }

    /** A click with the hotbar slot in hand (the demo's guard against a double click reset first). */
    private void use(PlayerMock p, int slot) {
        Battle.State s = plugin.battle.state(p);
        if (s != null) { s.lastLeft = 0; s.lastRight = 0; }
        p.getInventory().setHeldItemSlot(slot);
        server.getPluginManager().callEvent(new PlayerInteractEvent(p, Action.LEFT_CLICK_AIR, p.getInventory().getItemInMainHand(), null,
                BlockFace.SELF, EquipmentSlot.HAND));
    }

    /** The battle demo with its two raiders: the first 3 blocks south of him, the second {@code dz} from him; he aims at the first's chest. */
    private Entity[] demo(PlayerMock p, double dz) {
        p.performCommand("sheet battle");
        server.getScheduler().performTicks(2);
        Battle.State s = plugin.battle.state(p);
        List<UUID> ids = new ArrayList<>(s.targets.keySet());
        assertEquals(2, ids.size());
        Entity near = server.getEntity(ids.get(0)), other = server.getEntity(ids.get(1));
        Location me = p.getLocation();
        Location n = me.clone().add(0, 0, 3);
        n.setDirection(me.toVector().subtract(n.toVector()));
        near.teleport(n);
        other.teleport(me.clone().add(0, 0, dz));
        Location look = me.clone();
        look.setDirection(near.getLocation().add(0, 1.0, 0).toVector().subtract(p.getEyeLocation().toVector()));
        p.teleport(look);
        return new Entity[]{near, other};
    }

    @Test
    void yourMissedShotFliesOnIntoTheRaiderBehindHim() {
        PlayerMock p = player();
        Entity[] e = demo(p, 5);
        Battle.State s = plugin.battle.state(p);
        Battle.Target aimed = s.targets.get(e[0].getUniqueId()), behind = s.targets.get(e[1].getUniqueId());
        int ha = aimed.hp, hb = behind.hp;
        plugin.battle.d100 = StrayShotTest::strayOnly;
        said(p);
        use(p, 0);   // the SMG's single shot
        String shot = said(p);
        assertTrue(shot.contains("MISS.") && shot.contains("The missed shot flies on.") && shot.contains("It catches " + behind.name), shot);
        assertEquals(ha, aimed.hp, "the one aimed at is missed: " + shot);
        assertTrue(behind.hp < hb, "the one behind him takes it: " + shot);
        assertTrue(behind.byParty, "your shot: the party's doing");
    }

    @Test
    void aDeadBodyOnTheLineStopsIt() {
        PlayerMock p = player();
        Entity[] e = demo(p, 5);
        Battle.State s = plugin.battle.state(p);
        Battle.Target behind = s.targets.get(e[1].getUniqueId());
        behind.dead = true;
        int hb = behind.hp;
        plugin.battle.d100 = StrayShotTest::strayOnly;
        said(p);
        use(p, 0);
        String shot = said(p);
        assertTrue(shot.contains("It buries itself in " + behind.name + "'s body."), shot);
        assertEquals(hb, behind.hp, "a body only stops it");
    }

    @Test
    void aRaidersMissedShotFliesOnThroughYouIntoHisOwnMan() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        Entity[] e = demo(p, -2);   // his man 2 blocks behind you
        Battle.State s = plugin.battle.state(p);
        Battle.Target shooter = s.targets.get(e[0].getUniqueId()), own = s.targets.get(e[1].getUniqueId());
        shooter.gunHealth = shooter.gun.maxHealth;   // a gun in full condition does not jam
        shooter.jammed = false;
        int hp = c.hp, ho = own.hp;
        own.touched = false;
        own.byParty = false;
        plugin.battle.d100 = StrayShotTest::strayOnly;
        said(p);
        plugin.battle.raiders.shoot(p, s, c, (LivingEntity) e[0], shooter, shooter.gun.modes.get(0));
        String heard = said(p);
        assertTrue(heard.contains("MISS.") && heard.contains("The missed shot flies on.") && heard.contains("It catches " + own.name), heard);
        assertEquals(hp, c.hp, "you are missed: " + heard);
        assertTrue(own.hp < ho, "his own man behind you takes it: " + heard);
        assertFalse(own.byParty || own.touched, "not the party's doing");
    }

    @Test
    void aBurstsMissIsTheSprayNotAStrayShot() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        Entity[] e = demo(p, -2);
        Battle.State s = plugin.battle.state(p);
        Battle.Target shooter = s.targets.get(e[0].getUniqueId());
        shooter.gun = Battle.GEAR.get("9mm SMG");
        shooter.ammo = shooter.gun.magazine;
        Battle.Mode burst = shooter.gun.modes.stream().filter(m -> m.ammo() > 1).findFirst().orElseThrow();
        shooter.gunHealth = shooter.gun.maxHealth;
        shooter.jammed = false;
        plugin.battle.d100 = StrayShotTest::strayOnly;
        said(p);
        plugin.battle.raiders.shoot(p, s, c, (LivingEntity) e[0], shooter, burst);
        String heard = said(p);
        assertTrue(heard.contains("fires a burst of") && heard.contains("the burst misses you."), heard);
        assertFalse(heard.contains("The missed shot flies on."), "a burst's misses are its spray's own: " + heard);
    }
}
