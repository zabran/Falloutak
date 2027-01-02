package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.LivingEntity;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;
import java.util.UUID;
import java.util.function.IntSupplier;

import static org.junit.jupiter.api.Assertions.*;

/** The 286th (2027-01-02): two weapons at once, a two-handed one in one hand ({@link Battle#BOTH}). */
class TwoHandsTest extends MockGame {
    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); Travel.season = 1; }

    private Battle.State fight(PlayerMock p) {
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("raiders:pond"), "fight", 1), true));
        Travel.sceneTerrain = "field";
        String r = Travel.battleMap(plugin, p, Arena.Mode.AMBUSH);
        assertFalse(r.startsWith("!"), r);
        Battle.State s = plugin.battle.state(p);
        s.ap = s.apAtAnchor = 40;
        s.enemyTurn = false;
        Location at = p.getLocation();
        for (int x = -14; x <= 14; x++) for (int z = -14; z <= 14; z++) {
            world.getBlockAt(at.getBlockX() + x, at.getBlockY() - 1, at.getBlockZ() + z).setType(Material.STONE);
            for (int k = 0; k < 5; k++) world.getBlockAt(at.getBlockX() + x, at.getBlockY() + k, at.getBlockZ() + z).setType(Material.AIR);
        }
        for (UUID u : s.fight.dummies) server.getEntity(u).teleport(at.clone().add(60, 0, 60));
        Location l = p.getLocation(); l.setYaw(0); l.setPitch(4); p.teleport(l);
        return s;
    }

    private Battle.Target before(PlayerMock p, Battle.State s, double dz) {
        UUID u = s.fight.dummies.get(0);
        LivingEntity e = (LivingEntity) server.getEntity(u);
        Location l = p.getLocation().clone().add(0, 0, dz);
        l.setYaw(180); l.setPitch(0);
        e.teleport(l);
        Battle.Target t = s.fight.targets.get(u);
        t.hp = t.hpMax = 500;   // he outlives them
        return t;
    }

    private static IntSupplier dice(int... r) { int[] k = {0}; return () -> r[k[0]++ % r.length]; }

    private static ItemStack made(String category, String name, int n, double cond) {
        Production.Design d = Production.design(category, name);
        assertNotNull(d, category + "|" + name);
        return Items.made(d, n, cond);
    }

    private int choose(PlayerMock p, Battle.State s, Battle.Weapon w, String mode) {
        List<Battle.Mode> ms = plugin.battle.modes(s, w, p.getLocation().toBlockLocation());
        for (int i = 0; i < ms.size(); i++) if (ms.get(i).name().equals(mode)) { s.mode.put(w.kept, i); return i; }
        return fail(mode + " is not among " + ms.stream().map(Battle.Mode::name).toList());
    }

    private boolean has(PlayerMock p, Battle.State s, Battle.Weapon w, String mode) { return plugin.battle.modes(s, w, p.getLocation().toBlockLocation()).stream().anyMatch(m -> m.name().startsWith(mode)); }

    private void click(PlayerMock p, Battle.State s) {
        s.lastLeft = 0;
        server.getPluginManager().callEvent(new org.bukkit.event.player.PlayerInteractEvent(p, org.bukkit.event.block.Action.LEFT_CLICK_AIR, p.getInventory().getItemInMainHand(), null,
                org.bukkit.block.BlockFace.SELF, org.bukkit.inventory.EquipmentSlot.HAND));
    }

    @Test
    void twoPistolsOfOneDesignAreTwoAndFireTogether() {
        PlayerMock p = player();
        var inv = p.getInventory();
        inv.clear();
        inv.setItem(0, made("Pistols", "9mm pistol", 1, 90));
        inv.setItem(1, made("Pistols", "9mm pistol", 1, 80));
        inv.setItem(20, made("9x19 rounds", "9x19 ball", 60, 100));
        Battle.State s = fight(p);
        Battle.Weapon r = s.hands[0], l = s.hands[1];
        assertSame(Battle.GEAR.get("9mm pistol"), r);
        assertNotSame(r, l);
        assertEquals(r.name, l.name);
        assertSame(l, plugin.battle.carried(p).stream().filter(w -> w.tag.equals(l.tag)).findFirst().orElseThrow(), "the second is a weapon like any other");
        assertEquals(0.9, plugin.battle.cond(s, r), 1e-9);
        assertEquals(0.8, plugin.battle.cond(s, l), 1e-9, "each its own condition");
        Battle.Target t = before(p, s, 6);
        choose(p, s, r, Battle.BOTH);
        plugin.battle.show(p, s, plugin.character(p), null);
        assertTrue(s.lastBarText.contains("Both hands") && s.lastBarText.indexOf(" %") != s.lastBarText.lastIndexOf(" %"), "each its chance: " + s.lastBarText);
        int ap = s.ap, mag = s.ammo.get(r.tag);
        plugin.battle.d100 = dice(1, 90);
        said(p);
        click(p, s);
        String log = said(p);
        assertEquals(ap - r.modes.get(0).ap(), s.ap, "both for the price of the slower one\n" + log);
        assertEquals(mag - 1, s.ammo.get(r.tag));
        assertEquals(mag - 1, s.ammo.get(l.tag));
        assertEquals(2, log.split("Fired at ", -1).length - 1, log);
        assertEquals(2, log.split("−20 two weapons at once", -1).length - 1, log);
        assertTrue(t.hp < 500, log);
        assertFalse(s.dual);
        // what each of them went through is its own
        s.jammed.add(l.kept);
        assertFalse(s.jammed.contains(r.kept));
        click(p, s);
        assertEquals(mag - 1, s.ammo.get(r.tag), "the jam is seen to first, nothing fires");
        s.jammed.clear(); s.stuck.add(l.kept);
        said(p);
        click(p, s);
        log = said(p);
        assertEquals(1, log.split("Fired at ", -1).length - 1, log);
        assertFalse(log.contains("two weapons at once"), "one alone fires as one alone: " + log);
        s.stuck.clear();
        s.health.put(l.kept, 0.3 * l.maxHealth);
        plugin.battle.stop(p);
        assertTrue(Items.madeCondition(inv.getItem(0)) > 85, "" + Items.madeCondition(inv.getItem(0)));
        assertEquals(30, Items.madeCondition(inv.getItem(1)), 1, "after the fight each has its own wear");
    }

    @Test
    void theShorterOneIsUsedOnlyWithinItsReach() {
        PlayerMock p = player();
        var inv = p.getInventory();
        inv.clear();
        inv.setItem(0, made("Knives", "Combat knife", 1, 100));
        inv.setItem(1, made("Pistols", "9mm pistol", 1, 100));
        inv.setItem(20, made("9x19 rounds", "9x19 ball", 60, 100));
        Battle.State s = fight(p);
        Battle.Weapon knife = s.hands[0], gun = s.hands[1];
        before(p, s, 8);
        choose(p, s, knife, Battle.BOTH);
        plugin.battle.d100 = dice(1, 90);
        int ap = s.ap;
        said(p);
        click(p, s);
        String log = said(p);
        assertTrue(log.contains("Fired at ") && !log.contains("Struck at ") && !log.contains("two weapons at once"), "the knife in the right hand stays still: " + log);
        assertEquals(ap - gun.modes.get(0).ap(), s.ap);
        before(p, s, 1.3);
        ap = s.ap;
        plugin.battle.d100 = dice(1, 90);
        click(p, s);
        log = said(p);
        assertTrue(log.contains("Struck at ") && log.contains("Fired at ") && log.contains("with the Combat knife"), log);
        assertEquals(ap - Math.max(gun.modes.get(0).ap(), knife.modes.get(0).ap()), s.ap);
        // not enough for the slower one: nothing is done
        s.ap = s.apAtAnchor = gun.modes.get(0).ap() - 1;
        click(p, s);
        assertEquals(gun.modes.get(0).ap() - 1, s.ap);
        assertEquals("", said(p));
        plugin.battle.stop(p);
    }

    @Test
    void aLongWeaponInOneHandAsksForTwiceTheStrength() {
        PlayerMock p = player();
        var inv = p.getInventory();
        inv.clear();
        inv.setItem(0, made("Rifles", "7.62 assault rifle", 1, 100));
        inv.setItem(1, made("Swords", "Machete", 1, 100));
        inv.setItem(20, made("7.62x39 rounds", Production.DESIGNS.values().stream().filter(d -> d.category.equals("7.62x39 rounds")).findFirst().orElseThrow().name, 60, 100));
        Character c = plugin.character(p);
        Battle.State s = fight(p);
        Battle.Weapon ak = s.hands[0];
        assertEquals(4, ak.minStrength);
        assertEquals(4, Battle.strengthFor(c, ak, false));
        assertEquals(8, Battle.strengthFor(c, ak, true));
        assertFalse(Battle.single(s, c, ak), "alone in both hands");
        before(p, s, 1.3);
        choose(p, s, ak, Battle.BOTH);
        c.base[Rules.S] = 6;
        int str = c.attrs(false)[Rules.S];
        plugin.battle.d100 = dice(1, 90);
        said(p);
        click(p, s);
        String log = said(p);
        assertTrue(log.contains("−" + 20 * (8 - str) + " Strength"), str + ": " + log);
        assertTrue(log.contains("Struck at "), log);
        // alone again: no penalty
        s.mode.put(ak.kept, 0);
        click(p, s);
        assertFalse(said(p).contains(" Strength"));
        // the other arm gone: one hand does better than half of two
        c.fitLimb("left_arm", "missing");
        c.base[Rules.S] = 10;
        assertTrue(Battle.single(s, c, ak), "a strong man with one arm holds it in that one");
        c.base[Rules.S] = 4;
        assertFalse(Battle.single(s, c, ak), "a weak one rests it on what is left");
        plugin.battle.stop(p);
    }

    @Test
    void whatNeedsBothHandsNeverGoesIntoOne() {
        for (String n : List.of("Self bow", "Compound bow", "Net", "Lasso", "Pump shotgun", "Hunting rifle")) assertTrue(Battle.GEAR.get(n).needsBoth && !Battle.oneHanded(Battle.GEAR.get(n)), n);
        for (String n : List.of("Crossbow", "Double-barrel shotgun", "9mm SMG", "Two-handed sword", "Steel spear", "9mm pistol", "Laser rifle")) assertTrue(Battle.oneHanded(Battle.GEAR.get(n)), n);
        assertFalse(Battle.oneHanded(Battle.GEAR.get("Fists")), "a bare fist is no weapon in the other hand");
        PlayerMock p = player();
        var inv = p.getInventory();
        inv.clear();
        inv.setItem(0, made("Pistols", "9mm pistol", 1, 100));
        inv.setItem(1, made("Bows", "Self bow", 1, 100));
        inv.setItem(20, made("9x19 rounds", "9x19 ball", 60, 100));
        Battle.State s = fight(p);
        assertFalse(has(p, s, s.hands[0], Battle.BOTH));
        assertFalse(has(p, s, s.hands[1], Battle.BOTH));
        plugin.battle.stop(p);
    }

    @Test
    void behindAShieldTheLongWeaponGoesIntoOneHand() {
        PlayerMock p = player();
        var inv = p.getInventory();
        inv.clear();
        inv.setItem(0, made("Spears", "Steel spear", 1, 100));
        Production.Design sd = Production.DESIGNS.values().stream().filter(d -> d.category.equals("Shields") && !Data.SHIELDS.get(d.name).stands()).findFirst().orElseThrow();
        inv.setItem(20, Items.made(sd, 1, 100));
        Battle.State s = fight(p);
        Character c = plugin.character(p);
        c.base[Rules.S] = 9;
        Battle.Weapon spear = s.hands[0];
        assertEquals(sd.name, s.shield);
        Location front = p.getLocation().clone().add(0, 0, 5);
        s.faceYaw = 0;
        StringBuilder log = new StringBuilder();
        assertEquals(20, plugin.battle.shieldTake(p, s, c, front, 20, 0, false, log), 1e-9, "both hands on the spear: the shield hangs");
        choose(p, s, spear, Battle.ONE);
        int ap = s.ap;
        click(p, s);
        assertTrue(s.oneHand);
        assertEquals(ap, s.ap, "a change of grip is free, as a change of hands");
        assertTrue(Battle.single(s, c, spear));
        assertTrue(plugin.battle.shieldTake(p, s, c, front, 20, 0, false, log) < 20, "now it covers him");
        assertTrue(has(p, s, spear, Battle.TWO) && !has(p, s, spear, Battle.ONE));
        choose(p, s, spear, Battle.TWO);
        click(p, s);
        assertFalse(s.oneHand);
        plugin.battle.stop(p);
    }

    /** Until 0.394.0 "Steady" pushed the chosen mode one back after a step: an aimed shot became a plain one. */
    @Test
    void aStepKeepsTheChosenMode() {
        PlayerMock p = player();
        var inv = p.getInventory();
        inv.clear();
        inv.setItem(0, made("Pistols", "9mm pistol", 1, 100));
        inv.setItem(20, made("9x19 rounds", "9x19 ball", 60, 100));
        Battle.State s = fight(p);
        Battle.Weapon w = s.hands[0];
        choose(p, s, w, "Aimed");
        plugin.battle.show(p, s, plugin.character(p), null);
        assertTrue(s.lastBarText.contains(": Aimed"), s.lastBarText);
        p.teleport(p.getLocation().add(1, 0, 0));
        plugin.battle.show(p, s, plugin.character(p), null);
        assertTrue(s.lastBarText.contains(": Aimed"), s.lastBarText);
        p.teleport(p.getLocation().add(-1, 0, 0));
        plugin.battle.show(p, s, plugin.character(p), null);
        assertTrue(s.lastBarText.contains(": Aimed"), s.lastBarText);
        s.mode.put(w.kept, 0);
        p.teleport(p.getLocation().add(1, 0, 0));
        plugin.battle.show(p, s, plugin.character(p), null);
        assertTrue(s.lastBarText.contains(": Steady"), "the plain shot: steadying is offered first, as ever " + s.lastBarText);
        plugin.battle.stop(p);
    }
}
