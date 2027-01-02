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

/** The 286th and 287th (2027-01-02): two weapons at once, a two-handed one in one hand ({@link Battle#BOTH}), the left hand's slot and the foes' choice ({@link LeftHand}). */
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
        inv.setItemInOffHand(made("Pistols", "9mm pistol", 1, 80));
        inv.setItem(20, made("9x19 rounds", "9x19 ball", 60, 100));
        Battle.State s = fight(p);
        Battle.Weapon r = plugin.battle.heldWeapon(p), l = s.left;
        assertSame(Battle.GEAR.get("9mm pistol"), l);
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
        assertEquals(30, Items.madeCondition(inv.getItemInOffHand()), 1, "after the fight each has its own wear");
    }

    @Test
    void theShorterOneIsUsedOnlyWithinItsReach() {
        PlayerMock p = player();
        var inv = p.getInventory();
        inv.clear();
        inv.setItem(0, made("Knives", "Combat knife", 1, 100));
        inv.setItemInOffHand(made("Pistols", "9mm pistol", 1, 100));
        inv.setItem(20, made("9x19 rounds", "9x19 ball", 60, 100));
        Battle.State s = fight(p);
        Battle.Weapon knife = plugin.battle.heldWeapon(p), gun = s.left;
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
        inv.setItemInOffHand(made("Swords", "Machete", 1, 100));
        inv.setItem(20, made("7.62x39 rounds", Production.DESIGNS.values().stream().filter(d -> d.category.equals("7.62x39 rounds")).findFirst().orElseThrow().name, 60, 100));
        Character c = plugin.character(p);
        Battle.State s = fight(p);
        Battle.Weapon ak = plugin.battle.heldWeapon(p);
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
        Battle.Weapon gun = Battle.GEAR.get("9mm pistol"), bow = Battle.GEAR.get("Self bow");
        inv.setHeldItemSlot(1);
        assertSame(bow, plugin.battle.heldWeapon(p));
        assertTrue(LeftHand.swap(plugin.battle, p, s).startsWith("! the Self bow needs both hands"));
        assertNull(s.left);
        inv.setHeldItemSlot(0);
        assertFalse(LeftHand.swap(plugin.battle, p, s).startsWith("!"));
        assertSame(gun, s.left);
        assertSame(bow, plugin.battle.heldWeapon(p), "the right hand takes the next weapon");
        assertFalse(has(p, s, bow, Battle.BOTH));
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
        Battle.Weapon spear = plugin.battle.heldWeapon(p);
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
        Battle.Weapon w = plugin.battle.heldWeapon(p);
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

    // ------------------------------------------------------------------ the left hand's slot (the 287th)
    private static ItemStack shield() {
        Production.Design sd = Production.DESIGNS.values().stream().filter(d -> d.category.equals("Shields") && !Data.SHIELDS.get(d.name).stands()).findFirst().orElseThrow();
        return Items.made(sd, 1, 100);
    }

    private void f(PlayerMock p) { server.getPluginManager().callEvent(new org.bukkit.event.player.PlayerSwapHandItemsEvent(p, p.getInventory().getItemInMainHand(), p.getInventory().getItemInOffHand())); }

    @Test
    void theLeftHandHoldsAShieldOrAWeaponNeverBoth() {
        PlayerMock p = player();
        var inv = p.getInventory();
        inv.clear();
        inv.setItem(0, made("Pistols", "9mm pistol", 1, 100));
        inv.setItem(1, made("Knives", "Combat knife", 1, 100));
        inv.setItem(21, shield());
        inv.setItem(20, made("9x19 rounds", "9x19 ball", 60, 100));
        Battle.State s = fight(p);
        Battle.Weapon gun = plugin.battle.heldWeapon(p);
        assertTrue(Battle.shieldUp(s), "nothing put in the left hand: the shield of the pack is up");
        assertEquals(Material.SHIELD, inv.getItemInOffHand().getType(), "and it is seen there");
        assertFalse(has(p, s, gun, Battle.BOTH));
        f(p);
        assertEquals("Combat knife", plugin.battle.heldWeapon(p).name, "with the shield up F changes the right hand's weapon, as ever");
        assertNull(s.left);
        int ap = s.ap;
        assertTrue(LeftHand.strap(plugin.battle, p, s, plugin.character(p)).contains("on your back"));
        assertEquals(ap - 4, s.ap);
        assertFalse(Battle.shieldUp(s));
        assertTrue(inv.getItemInOffHand().getType().isAir());
        Location front = p.getLocation().clone().add(0, 0, 5);
        s.faceYaw = 0;
        assertEquals(20, plugin.battle.shieldTake(p, s, plugin.character(p), front, 20, 0, false, new StringBuilder()), 1e-9, "a shield on the back stops nothing from the front");
        f(p);
        assertEquals("Combat knife", s.left.name);
        assertSame(gun, plugin.battle.heldWeapon(p));
        assertTrue(has(p, s, gun, Battle.BOTH));
        assertEquals(java.util.Set.of("Combat knife", "9mm pistol", "Fists"), plugin.battle.carried(p).stream().map(w -> w.name).collect(java.util.stream.Collectors.toSet()), "nothing lost");
        f(p);
        assertEquals("9mm pistol", s.left.name, "F again: changed over");
        assertEquals("Combat knife", plugin.battle.heldWeapon(p).name);
        assertEquals(ap - 4, s.ap, "changing hands is free");
        // the shield up again: the second weapon makes room
        assertTrue(LeftHand.strap(plugin.battle, p, s, plugin.character(p)).contains("back on your belt"));
        assertNull(s.left);
        assertTrue(Battle.shieldUp(s));
        assertFalse(has(p, s, plugin.battle.heldWeapon(p), Battle.BOTH));
        assertEquals(3, plugin.battle.carried(p).size(), "the pistol, the knife, the fists");
        s.shieldHealth /= 2;
        plugin.battle.stop(p);
        assertEquals(50, Items.madeCondition(inv.getItem(21)), 1, "the shield back in its place, as worn as it is");
        assertTrue(inv.getItemInOffHand().getType().isAir());
    }

    @Test
    void whatLiesInTheSlotBeforeTheFightDecides() {
        PlayerMock p = player();
        var inv = p.getInventory();
        inv.clear();
        inv.setItem(0, made("Pistols", "9mm pistol", 1, 100));
        inv.setItem(1, made("Pistols", "9mm pistol", 1, 70));
        inv.setItem(21, shield());
        inv.setItem(20, made("9x19 rounds", "9x19 ball", 60, 100));
        // by the page's buttons
        assertEquals("9mm pistol in your left hand.", LeftHand.move(p, 1).replaceFirst("^.*?(9mm pistol in)", "$1"));
        assertEquals(70, Items.madeCondition(inv.getItemInOffHand()), 1);
        assertNull(inv.getItem(1));
        LeftHand.page(p);
        Battle.State s = fight(p);
        assertEquals("9mm pistol", s.left.name);
        assertFalse(Battle.shieldUp(s), "never two weapons and a shield");
        assertTrue(s.slung);
        assertTrue(has(p, s, plugin.battle.heldWeapon(p), Battle.BOTH));
        // nothing is dragged in or out of it in the pack
        plugin.battle.stop(p);
        assertEquals(70, Items.madeCondition(inv.getItemInOffHand()), 1, "where he put it");
        // the shield there, the pistols at the belt
        assertTrue(LeftHand.move(p, 21).endsWith("in your left hand."));
        assertEquals("9mm pistol", Items.made(Items.id(inv.getItem(21))).name, "what was there takes its place");
        s = fight(p);
        assertTrue(Battle.shieldUp(s));
        assertNull(s.left);
        assertFalse(has(p, s, plugin.battle.heldWeapon(p), Battle.BOTH));
        plugin.battle.stop(p);
        assertEquals("Your left hand is free.", LeftHand.clear(p));
        assertTrue(inv.getItemInOffHand().getType().isAir());
        assertTrue(LeftHand.clear(p).startsWith("!"));
        // throwing knives: half of them
        Production.Design knives = Production.DESIGNS.values().stream().filter(d -> Battle.GEAR.containsKey(d.name) && Battle.GEAR.get(d.name).thrown && Battle.oneHanded(Battle.GEAR.get(d.name))
                && Battle.GEAR.get(d.name).throwsName.isEmpty()).findFirst().orElseThrow();
        inv.clear();
        inv.setItem(0, Items.made(knives, 5, 100));
        LeftHand.move(p, 0);
        assertEquals(2, inv.getItemInOffHand().getAmount());
        assertEquals(3, inv.getItem(0).getAmount());
        s = fight(p);
        assertEquals(2, Battle.ammoOf(s, s.left));
        assertEquals(3, Battle.ammoOf(s, plugin.battle.heldWeapon(p)));
        assertTrue(has(p, s, plugin.battle.heldWeapon(p), Battle.BOTH));
        plugin.battle.stop(p);
    }

    /** The 288th: *"there should be option to drop a weapon or shield on ground for free"*. */
    @Test
    void whatHeHoldsIsDroppedForNothing() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        var inv = p.getInventory();
        inv.clear();
        inv.setItem(0, made("Pistols", "9mm pistol", 1, 80));
        inv.setItem(21, shield());
        inv.setItem(20, made("9x19 rounds", "9x19 ball", 60, 100));
        Battle.State s = fight(p);
        Battle.Weapon gun = plugin.battle.heldWeapon(p);
        int ap = s.ap;
        assertTrue(LeftHand.drop(plugin.battle, p, s, c, true).startsWith("You drop the "));
        assertFalse(Battle.shieldUp(s));
        assertEquals(ap, s.ap, "free");
        assertTrue(LeftHand.strap(plugin.battle, p, s, c).startsWith("! your "), "it lies on the ground");
        assertTrue(LeftHand.drop(plugin.battle, p, s, c, false).contains("9mm pistol"));
        assertEquals("Fists", plugin.battle.heldWeapon(p).name);
        assertEquals(ap, s.ap);
        assertTrue(LeftHand.drop(plugin.battle, p, s, c, false).startsWith("!"), "nobody drops his fists");
        assertEquals(2, plugin.battle.reachable(p, s).size());
        // taken up again: 2 AP each, as they were
        for (Battle.Landed l : List.copyOf(s.landed)) assertTrue(plugin.battle.pickUp(p, c, l).startsWith("Picked the "));
        assertEquals(ap - 4, s.ap);
        assertSame(gun, plugin.battle.heldWeapon(p));
        assertTrue(Battle.shieldUp(s));
        assertEquals(0.8, plugin.battle.cond(s, gun), 1e-9);
        assertTrue(s.landed.isEmpty());
        // whoever leaves the field without it has lost it
        LeftHand.drop(plugin.battle, p, s, c, false);
        LeftHand.drop(plugin.battle, p, s, c, true);
        s.fight.fled.add(p.getUniqueId());
        plugin.battle.stop(p);
        assertNull(inv.getItem(0));
        assertNull(inv.getItem(21));
        assertEquals(60, inv.getItem(20).getAmount(), "the rounds are in his pack");
    }

    /** The pack's view is not played by MockBukkit: the rule itself. */
    @Test
    void theSlotIsNotDraggedInAFight() {
        assertTrue(LeftHand.dragged(LeftHand.SLOT, true, org.bukkit.event.inventory.ClickType.LEFT));
        assertFalse(LeftHand.dragged(LeftHand.SLOT, false, org.bukkit.event.inventory.ClickType.LEFT), "another inventory's forty-first place");
        assertFalse(LeftHand.dragged(3, true, org.bukkit.event.inventory.ClickType.LEFT));
        assertTrue(LeftHand.dragged(3, true, org.bukkit.event.inventory.ClickType.SWAP_OFFHAND), "F over an item in the pack");
    }

    // ------------------------------------------------------------------ the foes (300)
    @Test
    void aFoeUsesBothHandsOnlyWhenTheyDoMore() {
        // two like pistols at 5 AP of 8: one shot, or one with each: from 40 in a hundred up the pair does more
        assertFalse(LeftHand.pays(8, 5, 400, 5, 40, 10, 5, 40, 10));
        assertTrue(LeftHand.pays(8, 5, 450, 5, 45, 10, 5, 45, 10));
        // a machine pistol's three rounds at him for a little more: the burst
        assertFalse(LeftHand.pays(8, 6, 3 * 450, 5, 45, 10, 5, 45, 10));
        // the other one weak, or hardly through his armour: not worth it
        assertFalse(LeftHand.pays(8, 5, 600, 5, 60, 10, 3, 60, 2));
        // a slow second weapon costs him his second blow
        assertFalse(LeftHand.pays(6, 3, 560, 3, 70, 8, 5, 70, 8));
        assertFalse(LeftHand.pays(4, 5, 900, 5, 90, 10, 5, 90, 10), "no AP for it");
    }

    private Object[] raider(PlayerMock p, Battle.State s, double dz) {
        Battle.Target t = before(p, s, dz);
        t.foe = "raider";
        t.machine = false; t.melee = false; t.gun = Battle.SIDEARM; t.gunHealth = t.gun.maxHealth; t.ammo = t.gun.magazine; t.reserve = 20; t.skill = 110; t.ap = 8; t.second = null; t.both = -1;
        t.a[Rules.I] = 4;   // he never calls his shots
        return new Object[]{t, server.getEntity(s.fight.dummies.get(0))};
    }

    @Test
    void aGunmanAtArmsLengthUsesHisKnifeToo() {
        PlayerMock p = player();
        p.getInventory().clear();
        Battle.State s = fight(p);
        Object[] r = raider(p, s, 1.2);
        Battle.Target t = (Battle.Target) r[0];
        Character c = plugin.character(p);
        plugin.battle.d100 = dice(90);   // both miss: a hit could throw him back out of the knife's reach
        said(p);
        plugin.battle.raiders.volley(p, s, c, (LivingEntity) r[1], t, 0);
        String log = said(p);
        assertTrue(log.contains("fires at you") && log.contains("his other hand"), log);
        assertEquals(2, log.split("−20 two weapons at once", -1).length - 1, log);
        assertEquals(4, t.ap, log);
        assertEquals(-1, t.both);
        assertFalse(t.melee, "the gun is his first weapon as before");
        assertSame(Battle.SIDEARM, t.gun);
        // farther off he has only the gun
        r = raider(p, s, 6);
        said(p);
        plugin.battle.d100 = dice(1, 90);
        plugin.battle.raiders.volley(p, s, c, (LivingEntity) r[1], t, 0);
        log = said(p);
        assertTrue(log.contains("fires a") && !log.contains("knife") && !log.contains("two weapons"), log);
        plugin.battle.stop(p);
    }

    @Test
    void aSecondPistolFiresItsOwnRoundsAndIsFoundOnHim() {
        PlayerMock p = player();
        p.getInventory().clear();
        Battle.State s = fight(p);
        Object[] r = raider(p, s, 6);
        Battle.Target t = (Battle.Target) r[0];
        t.second = Battle.SIDEARM; t.secondCond = 0.9; t.secondAmmo = 1;
        int mag = t.ammo;
        plugin.battle.d100 = dice(90);
        said(p);
        plugin.battle.raiders.volley(p, s, plugin.character(p), (LivingEntity) r[1], t, 0);
        String log = said(p);
        assertEquals(2, log.split("fires at you", -1).length - 1, log);
        assertEquals(mag - 1, t.ammo);
        assertEquals(0, t.secondAmmo);
        assertTrue(t.secondOut, "emptied: he goes on with one");
        assertTrue(t.secondCond < 0.9);
        t.ap = 8;
        said(p);
        plugin.battle.raiders.volley(p, s, plugin.character(p), (LivingEntity) r[1], t, 0);
        log = said(p);
        assertTrue(log.contains("fires a") && !log.contains("two weapons at once"), log);
        Loot.Body body = new Loot.Body(t, new java.util.Random(1));
        assertEquals("9mm pistol", body.second);
        assertEquals(100 * t.secondCond, body.secondCond, 1e-9);
        // a bad shot keeps to one (from 40 % on both do more: 35 and crouched is 42)
        t.secondOut = false; t.secondAmmo = 9; t.skill = 25; t.ap = 8;
        said(p);
        plugin.battle.raiders.volley(p, s, plugin.character(p), (LivingEntity) r[1], t, 0);
        assertFalse(said(p).contains("two weapons at once"));
        plugin.battle.stop(p);
    }

    @Test
    void oneInSoManyCarriesASecondWeaponOfHisKind() {
        java.util.Random rnd = new java.util.Random(7);
        int blades = 0, guns = 0, n = 3000;
        Arena.Foe brawler = Arena.FOES.get("raider-melee"), gunman = Arena.FOES.get("raider");
        for (int i = 0; i < n; i++) {
            Battle.Target t = Arena.target(brawler, "x", rnd, 60);
            if (t.second != null) { blades++; assertTrue(t.second.melee() && !t.second.twoHanded, t.second.name); assertFalse(Battle.GEAR.get(t.weaponName).twoHanded, t.weaponName); }
            Battle.Target g = Arena.target(gunman, "y", rnd, 60);
            if (g.second != null) { guns++; assertSame(Battle.SIDEARM, g.second); }
        }
        assertEquals(1.0 / LeftHand.SECOND_GUN, guns / (double) n, 0.03);
        assertTrue(blades > n / 12 && blades < n / 3, "" + blades);
    }

    @Test
    void aBrawlersTwoBlades() {
        PlayerMock p = player();
        p.getInventory().clear();
        Battle.State s = fight(p);
        Object[] r = raider(p, s, 1.2);
        Battle.Target t = (Battle.Target) r[0];
        t.foe = "raider-melee";
        t.weaponName = "Machete";
        Battle.Weapon m = Battle.GEAR.get("Machete");
        t.melee = true; t.minDmg = m.minDmg; t.maxDmg = m.maxDmg; t.reach = 1; t.attackAp = m.modes.get(0).ap(); t.attack = "machete";
        t.second = Battle.GEAR.get("Hatchet"); t.secondCond = 0.5;
        t.ap = Math.max(t.attackAp, t.second.modes.get(0).ap());
        plugin.battle.d100 = dice(90);
        java.util.ArrayDeque<Runnable> q = new java.util.ArrayDeque<>();
        Battle.Weapon two = LeftHand.second(t, 0, true, null, 0, () -> 0, () -> 80, 0, 0);
        assertSame(t.second, two);
        LeftHand.queue(t, q, two, () -> plugin.battle.raiders.bite(p, s, plugin.character(p), (LivingEntity) r[1], t), () -> plugin.battle.raiders.bite(p, s, plugin.character(p), (LivingEntity) r[1], t));
        assertEquals(1, q.size());
        assertEquals(0, t.ap);
        said(p);
        q.remove().run();
        String log = said(p);
        assertTrue(log.contains("(machete, both hands") && log.contains("(hatchet, his other hand)"), log);
        assertEquals("machete", t.attack);
        assertEquals(m.maxDmg, t.maxDmg);
        plugin.battle.stop(p);
    }
}
