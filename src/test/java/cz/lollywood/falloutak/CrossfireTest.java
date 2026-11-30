package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 86 (found 0.142.0): the dangers' guns at each other by the rules of their guns at the players (09d round 3: *"dangers should
 * also attack each other"*): the burst picked at a to-hit of 50 % or more and fired as Fallout 2's spray (a player on its lines takes
 * his rounds), a missed single shot flying on (TODO 87), a rocket bursting on the other with no player fired at, held when it would
 * catch its shooter, a fusion gun's heat (TODO 81), the gun seen to (a jam beyond the shooter: his knife). None of it is the party's doing.
 */
class CrossfireTest extends MockGame {
    /** The battle demo's two raiders as two sides: the shooter at {@code (sx, sz)}, the other at {@code (ox, oz)} from the player. */
    private Entity[] sides(PlayerMock p, double sx, double sz, double ox, double oz) {
        p.performCommand("sheet battle");
        server.getScheduler().performTicks(2);
        Battle.State s = plugin.battle.state(p);
        List<UUID> ids = new ArrayList<>(s.targets.keySet());
        assertEquals(2, ids.size());
        Entity shooter = server.getEntity(ids.get(0)), other = server.getEntity(ids.get(1));
        Location me = p.getLocation();
        Location a = me.clone().add(sx, 0, sz), b = me.clone().add(ox, 0, oz);
        a.setDirection(b.toVector().subtract(a.toVector()));
        shooter.teleport(a);
        other.teleport(b);
        Battle.Target t = s.targets.get(shooter.getUniqueId()), o = s.targets.get(other.getUniqueId());
        o.group = t.group + 1;   // another side
        o.touched = false;
        o.byParty = false;
        t.gunHealth = t.gun.maxHealth;   // a gun in full condition does not jam
        t.jammed = false;
        return new Entity[]{shooter, other};
    }

    private Battle.Target target(PlayerMock p, Entity e) { return plugin.battle.state(p).targets.get(e.getUniqueId()); }

    private void arm(Battle.Target t, String gun) {
        t.gun = Battle.GEAR.get(gun);
        assertNotNull(t.gun, gun);
        t.ammo = t.gun.magazine;
        t.gunHealth = t.gun.maxHealth;
        t.melee = false;
    }

    private static Battle.Mode burstOf(Battle.Weapon w) { return w.modes.stream().filter(m -> m.ammo() > 1).findFirst().orElseThrow(); }

    /** Runs what the shooter's turn queued. */
    private void drain(Battle.Fight f) { for (int i = 0; i < 300 && !f.pending.isEmpty(); i++) f.pending.poll().run(); }

    @Test
    void aBurstAtAnotherDangerIsTheSpray() {
        PlayerMock p = player();
        Entity[] e = sides(p, 3, 0, 3, 6);   // both 3 blocks to his side: he is on none of the lines
        Battle.Fight f = plugin.battle.fightOf(p);
        Battle.Target t = target(p, e[0]), o = target(p, e[1]);
        arm(t, "9mm SMG");
        Battle.Mode burst = burstOf(t.gun);
        int ho = o.hp, ammo = t.ammo;
        plugin.battle.d100 = () -> 2;   // every roll hits
        said(p);
        plugin.battle.raiders.fireAt(f, p, (LivingEntity) e[0], t, (LivingEntity) e[1], o, burst);
        String heard = said(p);
        int want = Combat.spray(burst.ammo(), false, new int[][]{{0}, {}, {}}, new int[]{100}, () -> 1)[0];
        assertTrue(heard.contains(t.name + " fires a burst of " + burst.ammo() + " at " + o.name), heard);
        assertTrue(heard.contains(want + " of the " + burst.ammo() + " round(s) hit " + o.name), "F2's spray on a lone target (" + want + "): " + heard);
        assertTrue(o.hp < ho, heard);
        assertEquals(ammo - burst.ammo(), t.ammo, "the burst's rounds spent");
        assertFalse(o.touched || o.byParty, "not the party's doing");
    }

    @Test
    void itsBurstCatchesAPlayerOnItsLine() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        c.hp = 500;   // he lives through it, so the fight goes on
        Entity[] e = sides(p, 0, 4, 0, -4);   // he stands between them
        Battle.Fight f = plugin.battle.fightOf(p);
        Battle.Target t = target(p, e[0]), o = target(p, e[1]);
        arm(t, "9mm SMG");
        plugin.battle.d100 = () -> 2;
        said(p);
        plugin.battle.raiders.fireAt(f, p, (LivingEntity) e[0], t, (LivingEntity) e[1], o, burstOf(t.gun));
        String heard = said(p);
        assertTrue(heard.contains(t.name + "'s burst at " + o.name + " catches you:"), "told his own share: " + heard);
        assertTrue(heard.contains("It catches " + p.getName()), heard);
        assertTrue(c.hp < 500, heard);
    }

    @Test
    void itPicksTheBurstWhenSureElseSingleShots() {
        PlayerMock p = player();
        Entity[] e = sides(p, 3, 0, 3, 4);
        Battle.Fight f = plugin.battle.fightOf(p);
        Battle.Target t = target(p, e[0]), o = target(p, e[1]);
        arm(t, "9mm SMG");
        t.a[Rules.A] = 10;   // the AP for a burst
        o.hp = 10_000;       // it stands through every round
        plugin.battle.d100 = () -> 2;
        LivingEntity le = (LivingEntity) e[0], ol = (LivingEntity) e[1];
        Battle.Mode burst = burstOf(t.gun);
        assertTrue(Combat.toHit(plugin.battle.raiders.aimAt(le, t, ol, o, burst)).chance() >= 50, "4 blocks off: sure enough");
        said(p);
        plugin.battle.raiders.cross(f, e[0].getUniqueId(), e[1].getUniqueId(), p);
        drain(f);
        String sure = said(p);
        assertTrue(sure.contains(t.name + " fires a burst of"), "a to-hit of 50 % or more: the burst: " + sure);
        arm(t, "9mm SMG");
        t.blind = true;   // blinded, he is no longer sure
        assertTrue(Combat.toHit(plugin.battle.raiders.aimAt(le, t, ol, o, burst)).chance() < 50, "blind: under 50 %");
        plugin.battle.raiders.cross(f, e[0].getUniqueId(), e[1].getUniqueId(), p);
        drain(f);
        String unsure = said(p);
        assertTrue(unsure.contains(t.name + " fires at " + o.name), "under 50 %: single shots: " + unsure);
        assertFalse(unsure.contains("burst of"), unsure);
    }

    @Test
    void itsMissedSingleShotFliesOnIntoThePlayerBehindTheOther() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        c.hp = 500;
        Entity[] e = sides(p, 0, 8, 0, 4);   // the other between him and the shooter
        Battle.Fight f = plugin.battle.fightOf(p);
        Battle.Target t = target(p, e[0]), o = target(p, e[1]);
        int ho = o.hp;
        plugin.battle.d100 = StrayShotTest::strayOnly;   // every attack misses; the missed shot strikes the first it meets
        said(p);
        plugin.battle.raiders.fireAt(f, p, (LivingEntity) e[0], t, (LivingEntity) e[1], o, t.gun.modes.get(0));
        String heard = said(p);
        assertTrue(heard.contains("miss.") && heard.contains("The missed shot flies on.") && heard.contains("It catches " + p.getName()), heard);
        assertTrue(heard.contains(t.name + "'s missed shot at " + o.name + " hits you:"), heard);
        assertEquals(ho, o.hp, "the one fired at is missed");
        assertTrue(c.hp < 500, heard);
    }

    @Test
    void itsRocketBurstsOnTheOtherWithNoPlayerFiredAt() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        c.hp = 500;
        Entity[] e = sides(p, 0, 8, 0, 1);   // he stands a block from the one fired at: in the blast
        Battle.Fight f = plugin.battle.fightOf(p);
        Battle.Target t = target(p, e[0]), o = target(p, e[1]);
        arm(t, "Rocket launcher");
        o.hp = 10_000;
        int ammo = t.ammo;
        plugin.battle.d100 = () -> 2;
        said(p);
        plugin.battle.raiders.fireAt(f, p, (LivingEntity) e[0], t, (LivingEntity) e[1], o, t.gun.modes.get(0));
        String heard = said(p);
        assertTrue(heard.contains(t.name + " fires a rocket at " + o.name) && heard.contains("it bursts on " + o.name), heard);
        assertTrue(o.hp < 10_000, "the blast on the one it hit: " + heard);
        assertTrue(heard.contains("A grenade's blast:"), "he in it, told his own share: " + heard);
        assertTrue(c.hp < 500, heard);
        assertEquals(ammo - 1, t.ammo);
        assertFalse(o.touched || o.byParty, "not the party's doing");
    }

    @Test
    void itHoldsItsRocketWhenTheOtherStandsBesideIt() {
        PlayerMock p = player();
        Entity[] e = sides(p, 3, 0, 3, 1);   // a block apart: the blast would take the shooter
        Battle.Fight f = plugin.battle.fightOf(p);
        Battle.Target t = target(p, e[0]), o = target(p, e[1]);
        arm(t, "Rocket launcher");
        int ammo = t.ammo, ho = o.hp;
        said(p);
        plugin.battle.raiders.cross(f, e[0].getUniqueId(), e[1].getUniqueId(), p);
        drain(f);
        String heard = said(p);
        assertTrue(heard.contains(t.name + " holds his fire: " + o.name + " is too near for his rocket (it would burst on him)"), heard);
        assertEquals(ammo, t.ammo, "the rocket still in the tube");
        assertEquals(ho, o.hp);
    }

    @Test
    void itsFusionGunHeatsAndMustCool() {
        PlayerMock p = player();
        Entity[] e = sides(p, 3, 0, 3, 5);
        Battle.Fight f = plugin.battle.fightOf(p);
        Battle.Target t = target(p, e[0]), o = target(p, e[1]);
        arm(t, "Laser pistol");
        o.hp = 10_000;
        int cap = Battle.heatCap(t.gun);
        plugin.battle.d100 = () -> 2;
        said(p);
        plugin.battle.raiders.cross(f, e[0].getUniqueId(), e[1].getUniqueId(), p);
        drain(f);
        int fired = t.gun.magazine - t.ammo;
        assertTrue(fired > 0, said(p));
        assertEquals(fired * Battle.drawOf(t.gun), t.heat.at(f.round, cap), "each shot heats it by its draw");
        t.heat.fired(cap, f.round, cap);   // hot through
        int ammo = t.ammo;
        said(p);
        plugin.battle.raiders.cross(f, e[0].getUniqueId(), e[1].getUniqueId(), p);
        drain(f);
        String heard = said(p);
        assertTrue(heard.contains(t.name + " holds his fire at " + o.name + ": the Laser pistol must cool"), heard);
        assertEquals(ammo, t.ammo);
    }

    @Test
    void aJamBeyondHimLeavesHimHisKnifeAgainstAnother() {
        PlayerMock p = player();
        Entity[] e = sides(p, 3, 0, 3, 4);
        Battle.Fight f = plugin.battle.fightOf(p);
        Battle.Target t = target(p, e[0]), o = target(p, e[1]);
        t.jammed = true;
        t.gunHealth = t.gun.maxHealth * 0.1;   // a near wreck, not yet broken: beyond his skill 50 (asserted next)
        assertFalse(Combat.broken(t.gunHealth));
        int need = Combat.jamNeed(t.gunHealth / t.gun.maxHealth);
        assertTrue(Combat.clearJam(t.skill) < need, "beyond him");
        said(p);
        plugin.battle.raiders.cross(f, e[0].getUniqueId(), e[1].getUniqueId(), p);
        drain(f);
        String heard = said(p);
        assertTrue(heard.contains(t.name + " cannot clear his jammed gun") && heard.contains("he draws his knife"), heard);
        assertTrue(t.melee, "he fights on with his knife");
        assertFalse(heard.contains("fires at " + o.name), heard);
    }
}
