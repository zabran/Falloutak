package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.block.BlockFace;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 27, EMP (`05b-ARMOUR` §2, RULED 11-18: it hits as Isolation through the chest, switches powered sets and implants off until
 * mended by Engineering, no HP); the source the weapons round's pulse grenade (Tier IV R3), EMP 100-150 as Fallout 1 and 2's.
 */
class EmpTest extends MockGame {

    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); }

    private static Character.Effect implant(String name) {
        return new Character.Effect(name, "implant", "implant:" + name, true, new int[7], new LinkedHashMap<>(), 0, null, 100);
    }

    @Test
    void theNumbers() {
        assertEquals(69, Emp.passes(125, 10, 0.4), "(power − DT) × (1 − DR)");
        assertEquals(0, Emp.passes(100, 150, 0), "kept out");
        assertEquals(3, Emp.tier("Cyber Eyes · Tier III"));
        assertEquals(4, Emp.tier("Neural Link · Tier IV"));
        assertEquals(1, Emp.tier("Fingertip Magnet"));
        assertEquals(75, Emp.need(3), "25 a tier");
        assertEquals(100, Emp.MIN);
        assertEquals(150, Emp.MAX, "Fallout 1 and 2's Pulse grenade");
    }

    @Test
    void poweredImplantsGoOffThePassiveStayEngineeringMendsThem() {
        Character c = AirTest.human();
        int p0 = c.attrs(false)[Rules.P];
        assertNull(c.fit(Data.IMPLANTS.get("Cyber Eyes"), 4, null));
        c.effects.add(implant("Subdermal Plating · Tier III"));
        c.effects.add(implant("Artificial Heart · Tier III"));
        int p1 = c.attrs(false)[Rules.P];
        assertEquals(p0 + 4, p1, "the test is not empty: Cyber Eyes IV give P +4");
        String r = Emp.hit(c, 120);
        assertTrue(r.contains("Cyber Eyes"), r);
        assertEquals(p0, c.attrs(false)[Rules.P], "the eyes are off");
        assertTrue(c.implants().stream().anyMatch(e -> e.name().startsWith("Subdermal Plating")), "a plate has nothing to switch off");
        assertTrue(c.implants().stream().anyMatch(e -> e.name().startsWith("Artificial Heart")), "the heart hardened: 120 < " + Emp.HARDENED);
        assertTrue(Emp.anyOff(c));
        assertTrue(Emp.line(c).contains("Cyber Eyes"));
        assertTrue(Emp.mend(c, 99, TryTest.at(100, 1)).startsWith("!"), "Tier IV needs Engineering 100: under it a roll");
        assertEquals(p0, c.attrs(false)[Rules.P]);
        String m = Emp.mend(c, 100, PoisonTest.fail());
        assertFalse(m.startsWith("!"), m);
        assertEquals(p1, c.attrs(false)[Rules.P], "mended: the eyes work again");
        assertFalse(Emp.anyOff(c));
    }

    @Test
    void aPowerArmourStopsAndACooledSuitNoLongerCools() {
        Character c = AirTest.human();
        int s0 = c.attrs(false)[Rules.S];
        c.setArmour(ArmourTest.set("Power Armor", 100, "Head", "Chest", "Legs", "Feet"), false, false);
        c.paHours = Character.PA_SELF_HOURS;
        assertEquals(s0 + 3, c.attrs(false)[Rules.S], "running: Strength +3");
        int dt = c.dtAt(Rules.Part.TORSO, "Isolation");
        double dr = c.drAt(Rules.Part.TORSO, "Isolation");
        assertTrue(Emp.passes(Emp.MIN, dt, dr) > 0, "the test is not empty: the pulse gets through its Isolation (DT " + dt + ", DR " + dr + ")");
        String r = Emp.hit(c, Emp.MIN);
        assertTrue(r.contains("dead weight"), r);
        assertEquals(s0, c.attrs(false)[Rules.S], "dead weight");
        assertTrue(Emp.hit(c, Emp.MAX).contains("nothing powered"), "already off");
        int need = Emp.need(Data.ARMOUR.get("Power Armor").tier());
        assertTrue(Emp.mend(c, need - 1, TryTest.at(100, 1)).startsWith("!"));
        assertFalse(Emp.mend(c, need, PoisonTest.fail()).startsWith("!"));
        assertEquals(s0 + 3, c.attrs(false)[Rules.S], "mended: it runs again");
        Data.Armour cool = Data.ARMOUR.values().stream().filter(a -> a.cooled() && !a.powerArmour()).findFirst().orElseThrow();
        Character k = AirTest.human();
        k.setArmour(ArmourTest.set(cool.name(), 100, cool.pieces().toArray(new String[0])), false, false);
        assertTrue(k.cooled(), cool.name());
        int kdt = k.dtAt(Rules.Part.TORSO, "Isolation");
        double kdr = k.drAt(Rules.Part.TORSO, "Isolation");
        assertTrue(Emp.passes(Emp.MAX, kdt, kdr) > 0, "the test is not empty");
        Emp.hit(k, Emp.MAX);
        assertFalse(k.cooled(), "the " + cool.name() + " no longer cools");
    }

    @Test
    void thePulseGrenadeIsOnTheBeltAndItsBurstReachesWhoIsNear() {
        PlayerMock a = player();
        ItemStack gren = Items.made(Production.design("Grenades", Battle.EMP_GRENADE), 2, 100);
        assertNotNull(gren, "the design exists (Grenades IV R3)");
        assertEquals(4, Production.design("Grenades", Battle.EMP_GRENADE).tier);
        assertEquals(3, Production.design("Grenades", Battle.EMP_GRENADE).rarity);
        a.getInventory().setItem(12, gren);
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("raiders:pond"), "fight", 1), true));
        Travel.sceneTerrain = "field";
        assertFalse(Travel.battleMap(plugin, a, Arena.Mode.AMBUSH).startsWith("!"));
        Battle.State s = plugin.battle.state(a);
        assertEquals(2, s.quick.get("empgren"));
        int slot = Battle.BELT_HOME.get("empgren");
        assertEquals("empgren", plugin.battle.id(a.getInventory().getItem(slot)), "on the belt");
        Character c = plugin.character(a);
        assertNull(c.fit(Data.IMPLANTS.get("Neural Link"), 2, null));
        // clear air round him: the battle map's cover is random (its seed the plugin's own), and a block beside him once stopped the
        // burst a block away (found 12-04: one run in three of 0.196.0's suite)
        Location me = a.getLocation();
        for (int x = -2; x <= 3; x++) for (int z = -2; z <= 2; z++) for (int y = 0; y <= 2; y++)
            world.getBlockAt(me.getBlockX() + x, me.getBlockY() + y, me.getBlockZ() + z).setType(org.bukkit.Material.AIR);
        StringBuilder far = new StringBuilder();
        plugin.battle.emp(a, s, c, a.getLocation().clone().add(10, 0, 0), far);
        assertFalse(Emp.anyOff(c), "ten blocks off: the blast does not reach him: " + far);
        StringBuilder log = new StringBuilder();
        plugin.battle.emp(a, s, c, a.getLocation().clone().add(1, 0, 0), log);
        assertTrue(Emp.anyOff(c), log.toString());
        assertTrue(log.toString().contains("Neural Link"), log.toString());
        // thrown for real at a raider three blocks ahead in clear air (MockBukkit has no block ray trace for a player): 4 AP, one fewer
        Location l = a.getLocation().clone().add(0, 120, 0);
        l.setYaw(0);
        l.setPitch(0);
        a.teleport(l);
        org.bukkit.entity.Entity r = server.getEntity(s.fight.dummies.get(0));
        r.teleport(l.clone().add(0, 0, 3));
        s.ap = s.apAtAnchor = 20;
        s.lastLeft = 0;
        s.lastRight = 0;
        plugin.battle.d100 = () -> 2;   // a hit, never a critical failure (a real roll fumbled ~1 throw in 30: all his AP gone)
        a.getInventory().setHeldItemSlot(slot);
        server.getPluginManager().callEvent(new PlayerInteractEvent(a, Action.RIGHT_CLICK_AIR, a.getInventory().getItemInMainHand(), null, BlockFace.SELF, EquipmentSlot.HAND));
        assertEquals(16, s.ap, "the throw's 4 AP: " + said(a));
        assertEquals(1, s.quick.get("empgren"));
        plugin.battle.stop(a);
        int left = 0;
        for (Map.Entry<String, Integer> e : Items.carried(a).entrySet()) {
            Production.Design d = Items.made(e.getKey());
            if (d != null && d.name.equals(Battle.EMP_GRENADE)) left += e.getValue();
        }
        assertEquals(1, left, "the thrown one is gone from his gear");
    }

    /** The best dice for a check below its need: every nextInt(n) gives 0 (a d100 of 1). */
    private static Random best() { return new Random() { @Override public int nextInt(int bound) { return 0; } }; }

    @Test
    void theHardenedHeartGoesOffOnlyAtItsHardeningAndThePumpStops() {
        // TODO 39 (RULED 11-29: *"hardened, but still possible to switch off with enough EMP damage"*)
        Character c = AirTest.human();
        assertNull(c.fit(Data.IMPLANTS.get("Artificial Heart"), 3, null));
        assertTrue(c.hasPump(), "the test is not empty: a pump in his chest");
        assertEquals(0, c.dtAt(Rules.Part.TORSO, "Isolation"), "a bare chest");
        String r = Emp.hit(c, Emp.HARDENED - 1, best());
        assertTrue(c.hasPump(), "one short of the hardening: it pumps on: " + r);
        assertFalse(c.inArrest());
        r = Emp.hit(c, Emp.HARDENED, best());
        assertTrue(r.contains("Artificial Heart (hardened"), r);
        assertTrue(c.inArrest(), "the pump stopped: clinical death");
        assertNotNull(c.arrestBlock());
        assertTrue(c.arrestBlock().contains("restart it first (Engineering 75)"), c.arrestBlock());
        // the restart: Engineering 75 for Tier III; below it a roll (the worst dice fail), at it sure
        String no = Emp.restart(c, 40, CriticalChecksTest.worst());
        assertTrue(no.startsWith("!") && no.contains("a roll at 53"), no);
        assertTrue(c.inArrest());
        String ok = Emp.restart(c, 75, CriticalChecksTest.worst());
        assertTrue(ok.contains("sure (no roll)") && ok.contains("pumps again"), ok);
        assertFalse(c.inArrest());
        assertTrue(c.hasPump());
        // the Defibrillator: hardened the same; switched off it gives no shock
        Character d = AirTest.human();
        assertNull(d.fit(Data.IMPLANTS.get("Defibrillator"), 3, null));
        assertEquals(2, d.other("defib_shocks"), 1e-9);
        Emp.hit(d, Emp.MAX, best());
        assertEquals(0, d.other("defib_shocks"), 1e-9, "off: no shock");
    }

    @Test
    void electricalDamageActsAsAnEmpFromAStrongCurrent() {
        // TODO 40 (RULED 11-29: *"the electrical damage should act as EMP"*): what passed the Isolation, from the strong current (10) on
        Character c = AirTest.human();
        assertNull(c.fit(Data.IMPLANTS.get("Cyber Eyes"), 4, null));
        c.electricHazard(Emp.POWER_OFF - 1, best());
        assertFalse(Emp.anyOff(c), "a weak current: the eyes stay on");
        String r = c.electricHazard(Emp.POWER_OFF, best());
        assertTrue(Emp.anyOff(c), r);
        assertTrue(r.contains("the current as an EMP") && r.contains("Cyber Eyes"), r);
    }

    @Test
    void aShockThatPassesTheArmourSwitchesPoweredThingsOffInAFight() {
        PlayerMock a = player();
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("raiders:pond"), "fight", 1), true));
        Travel.sceneTerrain = "field";
        assertFalse(Travel.battleMap(plugin, a, Arena.Mode.AMBUSH).startsWith("!"));
        Battle.State s = plugin.battle.state(a);
        Character c = plugin.character(a);
        assertNull(c.fit(Data.IMPLANTS.get("Neural Link"), 2, null));
        assertEquals("", plugin.battle.shockPlayer(a, s, c, 0, false));
        String weak = plugin.battle.shockPlayer(a, s, c, Emp.POWER_OFF - 1, false);
        assertFalse(Emp.anyOff(c), weak);
        String strong = plugin.battle.shockPlayer(a, s, c, 32, false);
        assertTrue(Emp.anyOff(c), strong);
        assertTrue(strong.contains("The current as an EMP (32)") && strong.contains("Neural Link"), strong);
        plugin.battle.stop(a);
    }

    @Test
    void thePulsePistolIsFallout2sElectricalPistol() {
        // TODO 35 (RULED 11-29: *"pulse pistol - electrical damage"*): the YK32's numbers, Tier IV R3
        Battle.Weapon w = Battle.GEAR.get("Pulse pistol");
        assertNotNull(w);
        assertEquals("Electrical", w.damageType);
        assertEquals(32, w.minDmg);
        assertEquals(46, w.maxDmg);
        assertTrue(w.pierce, "Fallout 2's Weapon Penetrate");
        assertEquals(15, w.range);
        assertEquals(Battle.CELL_UNITS / w.draw, w.magazine, "one cell's shots (TODO 81: the energy by the output; Fallout 2's 5)");
        assertEquals(6, w.magazine);
        assertEquals(4, w.modes.get(0).ap());
        assertEquals("Power", w.ammoKind);
        Production.Design d = Production.design("Energy weapons", "Pulse pistol");
        assertNotNull(d);
        assertEquals(4, d.tier);
        assertEquals(3, d.rarity);
        assertTrue(w.minDmg >= Emp.POWER_OFF, "every hit that gets through a bare chest switches powered things off");
    }
}
