package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The 288th (2027-01-02): the tutorial of the fight and of preparing for it ({@link FightSchool}). */
class FightSchoolTest extends MockGame {
    @AfterEach
    void over() { FightSchool.RUNS.clear(); }

    private PlayerMock pupil() {
        PlayerMock p = player();
        Location at = p.getLocation();
        for (int x = -14; x <= 14; x++) for (int z = -14; z <= 14; z++) {
            world.getBlockAt(at.getBlockX() + x, at.getBlockY() - 1, at.getBlockZ() + z).setType(Material.STONE);
            for (int k = 0; k < 5; k++) world.getBlockAt(at.getBlockX() + x, at.getBlockY() + k, at.getBlockZ() + z).setType(Material.AIR);
        }
        return p;
    }

    private static ItemStack made(String category, String name, int n, double cond) { return Items.made(Production.design(category, name), n, cond); }

    private static FightSchool.Check check(List<FightSchool.Check> l, String what) { return l.stream().filter(x -> x.what().startsWith(what)).findFirst().orElseThrow(() -> new AssertionError(what + " in " + l)); }

    @Test
    void thePracticeGoesOnOnlyWhenTheThingIsDone() {
        PlayerMock p = pupil();
        p.getInventory().setItem(4, made("Knives", "Combat knife", 1, 70));
        said(p);
        assertTrue(FightSchool.start(p).startsWith("The practice"));
        FightSchool.Run r = FightSchool.RUNS.get(p.getUniqueId());
        Battle.State s = plugin.battle.state(p);
        assertTrue(said(p).contains("Practice 1 of " + FightSchool.STEPS.size()));
        FightSchool.look(p);
        assertEquals(0, r.step, "nothing done: nothing learnt");
        Runnable shot = () -> s.ammo.merge(Battle.SMG.tag, -1, Integer::sum);
        shot.run(); FightSchool.look(p);
        assertEquals(1, r.step);
        shot.run(); FightSchool.look(p);
        assertEquals(1, r.step, "a shot, but not an aimed one");
        List<Battle.Mode> ms = plugin.battle.modes(s, Battle.SMG, p.getLocation().toBlockLocation());
        for (int i = 0; i < ms.size(); i++) if (ms.get(i).name().equals("Aimed")) s.mode.put(Battle.SMG.kept, i);
        FightSchool.look(p);
        shot.run(); FightSchool.look(p);
        assertEquals(2, r.step);
        Location home = p.getLocation().clone();
        p.teleport(home.clone().add(2, 0, 0)); FightSchool.look(p);
        assertEquals(2, r.step, "there, not yet back");
        p.teleport(home); FightSchool.look(p);
        assertEquals(3, r.step);
        s.legs.add(new Battle.Leg(1, home.toBlockLocation())); FightSchool.look(p);
        assertEquals(4, r.step);
        p.getInventory().setHeldItemSlot(1); FightSchool.look(p);
        assertEquals(5, r.step);
        LeftHand.swap(plugin.battle, p, s); FightSchool.look(p);
        assertSame(Battle.KNIFE, s.left);
        assertEquals(6, r.step);
        Menus.fightActions(p); FightSchool.look(p);
        assertEquals(7, r.step);
        s.enemyTurn = true; FightSchool.look(p);
        assertTrue(FightSchool.RUNS.isEmpty(), "the end");
        assertTrue(said(p).contains("That is a fight"));
        FightSchool.menu(p);
        plugin.battle.stop(p);
        assertEquals("Combat knife", Items.made(Items.id(p.getInventory().getItem(4))).name, "his own things back");
    }

    @Test
    void aFightThatEndsEndsTheLesson() {
        PlayerMock p = pupil();
        FightSchool.start(p);
        assertFalse(FightSchool.start(p).isEmpty());
        assertTrue(FightSchool.start(p).startsWith("!"), "not twice");
        plugin.battle.stop(p);
        assertTrue(FightSchool.RUNS.isEmpty());
    }

    @Test
    void theCheckNamesWhatIsMissing() {
        PlayerMock p = pupil();
        Character c = plugin.character(p);
        var inv = p.getInventory();
        inv.clear();
        List<FightSchool.Check> l = FightSchool.checks(p, c);
        assertFalse(check(l, "Right hand").ok());
        assertFalse(check(l, "Belt").ok());
        assertFalse(check(l, "If you are hit").ok());
        inv.setItem(0, made("Pistols", "9mm pistol", 1, 90));
        assertTrue(check(FightSchool.checks(p, c), "Right hand").how().contains("NO ROUNDS"));
        inv.setItem(20, made("9x19 rounds", "9x19 ball", 30, 100));
        FightSchool.Check gun = check(FightSchool.checks(p, c), "Right hand");
        assertTrue(gun.ok() && gun.how().contains("30 rounds"), gun.how());
        inv.setItem(0, made("Pistols", "9mm pistol", 1, 30));
        assertTrue(check(FightSchool.checks(p, c), "Right hand").how().contains("repair it"));
        // a long gun too heavy for him
        c.base[Rules.S] = 2;
        inv.setItem(0, made("Rifles", "7.62 assault rifle", 1, 100));
        assertTrue(check(FightSchool.checks(p, c), "Right hand").how().contains("asks for Strength 4"));
        c.base[Rules.S] = 5;
        inv.setItemInOffHand(made("Knives", "Combat knife", 1, 100));
        assertTrue(check(FightSchool.checks(p, c), "Left hand").how().startsWith("Combat knife"));
        inv.setItem(2, Items.make("gear:Stimpak", 2));
        l = FightSchool.checks(p, c);
        assertTrue(check(l, "Belt").ok());
        assertTrue(check(l, "If you are hit").how().startsWith("2 Stimpak"));
        FightSchool.ready(p);
        FightSchool.menu(p);
    }
}
