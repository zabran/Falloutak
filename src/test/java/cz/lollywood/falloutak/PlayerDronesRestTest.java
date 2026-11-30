package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.LivingEntity;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.Arrays;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 28's rest (RULED 11-30, `05d-MACHINES` §2): a flat battery takes a cell from the pack (outside a fight a right click on the drone
 * in hand; in a fight its controller beside it, 2 AP); the thinking drone plays its own turn, its shots the party's; the party's
 * spotters (the kite, a recon of his) make the enemies they see glow for the party.
 */
class PlayerDronesRestTest extends MockGame {

    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); }

    private static Production.Design design(String name) {
        Production.Design d = Production.design("Drones", name);
        assertNotNull(d, name);
        return d;
    }

    private static ItemStack cell(int tier) { return Items.make(Items.thingId("Power", tier, 1, tier == 3 ? "Nickel-iron cell" : "Fusion microcell"), 1); }

    private static int cells(PlayerMock p, int tier) {
        return Arrays.stream(p.getInventory().getContents()).filter(it -> it != null && PlayerDrones.isCell(Items.id(it), tier)).mapToInt(ItemStack::getAmount).sum();
    }

    /** A battle map with two raiders (the party first), the drone on his belt (hotbar key 3), the rest in his pack. */
    private Battle.State fight(PlayerMock p, ItemStack drone, ItemStack... gear) {
        p.getInventory().setItem(2, drone);
        for (ItemStack g : gear) p.getInventory().addItem(g);
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("raiders:pond"), "fight", 2), true));
        Travel.sceneTerrain = "road";
        String r = Travel.battleMap(plugin, p, Arena.Mode.AMBUSH);
        assertTrue(r.startsWith("AMBUSH"), r);
        return plugin.battle.state(p);
    }

    private UUID up(Battle.State s) { assertEquals(1, s.launched.size(), "one drone up"); return s.launched.keySet().iterator().next(); }

    private LivingEntity body(UUID u) { return (LivingEntity) server.getEntity(u); }

    /** An enemy raider of the fight. */
    private UUID enemy(Battle.State s) {
        for (UUID u : s.fight.dummies) if (!s.fight.targets.get(u).ally && s.fight.targets.get(u).owner == null) return u;
        throw new AssertionError("no enemy");
    }

    /** The other figure {@code d} blocks before the watcher, the air between them cleared, the two facing each other. */
    private void before(LivingEntity watcher, LivingEntity other, int d) {
        Location w = watcher.getLocation();
        Vector fwd = w.getDirection().setY(0);
        if (fwd.lengthSquared() < 1e-9) fwd = new Vector(0, 0, 1);
        fwd.normalize();
        Location at = w.clone().add(fwd.clone().multiply(d));
        for (int k = -1; k <= d + 1; k++) for (int y = -4; y <= 4; y++) for (int x = -1; x <= 1; x++) {
            Location c = w.clone().add(fwd.clone().multiply(k)).add(x, y, 0);
            world.getBlockAt(c).setType(Material.AIR);
        }
        Location ground = at.clone();
        ground.setY(Math.floor(w.getY()) - Drones.HOVER);
        world.getBlockAt(ground.clone().add(0, -1, 0)).setType(Material.STONE);
        ground.setDirection(fwd.clone().multiply(-1));
        other.teleport(ground);
        Location face = w.clone();
        face.setDirection(fwd);
        watcher.teleport(face);
    }

    @Test
    void outsideTheFightACellFromThePackFillsAFlatBattery() {
        PlayerMock p = player();
        Production.Design recon = design("Recon quadcopter");
        p.getInventory().setItem(0, Items.drone(recon, 100, 0));
        assertTrue(PlayerDrones.recharge(p, 0).contains("no Power III cell"), "none in the pack");
        p.getInventory().addItem(cell(4));
        assertTrue(PlayerDrones.recharge(p, 0).contains("no Power III cell"), "a fusion cell is not its battery");
        p.getInventory().addItem(cell(3));
        String m = PlayerDrones.recharge(p, 0);
        assertTrue(m.contains("swapped into your Recon quadcopter"), m);
        assertEquals(30, Items.charge(p.getInventory().getItem(0), recon.drone), 1e-9, "full");
        assertEquals(0, cells(p, 3), "the cell used");
        assertEquals(1, cells(p, 4), "the other kept");
        assertTrue(PlayerDrones.recharge(p, 0).contains("is full"));
        Production.Design fusion = design("Fusion recon drone");
        p.getInventory().setItem(8, Items.drone(fusion, 100, 10));
        assertTrue(PlayerDrones.recharge(p, 8).contains("Power IV cell from your pack"), "a fusion cell from a Power IV");
        assertEquals(fusion.drone.minutes, Items.charge(p.getInventory().getItem(8), fusion.drone), 1e-9);
        assertEquals(0, cells(p, 4));
        assertTrue(PlayerDrones.carryText(recon).contains("swaps in a Power III cell"), "its description says how");
    }

    @Test
    void inAFightHisFlatDroneBesideHimTakesACellForTwoAp() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        Battle.State s = fight(p, Items.made(design("Recon quadcopter"), 1, 100), cell(3), cell(2));
        int reserve = s.reserve.getOrDefault("Power", 0);
        assertEquals(2 * Battle.CELL_UNITS, reserve, "both cells counted for the energy weapons");
        plugin.battle.useBelt(p, s, c, 2);   // up
        UUID u = up(s);
        Battle.Target t = s.fight.targets.get(u);
        t.charge = PlayerDrones.ROUND_MIN;
        plugin.battle.drones.roundOver(s.fight);
        assertTrue(t.stopped, "flat: down");
        body(u).teleport(p.getLocation().clone().add(10, 0, 0));
        assertTrue(plugin.battle.useBelt(p, s, c, 2).contains("go within"), "too far to swap");
        body(u).teleport(p.getLocation().clone().add(1, 0, 0));
        int ap = s.ap;
        String m = plugin.battle.useBelt(p, s, c, 2);
        assertTrue(m.contains("swapped into your Recon quadcopter"), m);
        assertEquals(ap - PlayerDrones.SWAP_AP, s.ap, "2 AP");
        assertFalse(t.stopped, "up again");
        assertEquals(30, t.charge, 1e-9, "full");
        assertEquals(reserve - Battle.CELL_UNITS, s.reserve.get("Power"), "that cell is no energy weapon's any more");
        t.charge = PlayerDrones.ROUND_MIN;
        plugin.battle.drones.roundOver(s.fight);
        body(u).teleport(p.getLocation().clone().add(1, 0, 0));
        assertTrue(plugin.battle.useBelt(p, s, c, 2).contains("no Power III cell left"), "the Power II is no battery for it");
        plugin.battle.stop(p);
        assertEquals(0, cells(p, 3), "the swapped cell gone from his gear");
        assertEquals(1, cells(p, 2), "the other kept");
    }

    @Test
    void theHunterPlaysItsOwnTurnAndItsHitsAreTheParty() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        c.hp = 1000;
        Production.Design ball = Production.design("5.56x45 rounds", "5.56 ball");
        Battle.State s = fight(p, Items.made(design("Autonomous hunter drone"), 1, 100), Items.made(ball, 60, 100));
        UUID u = up(s);   // it came along with the company
        Battle.Target t = s.fight.targets.get(u);
        assertTrue(t.skill >= Arena.FOES.get("drone-hunter").skill(), "its own aim (80), or his Pilot when better");
        assertTrue(t.ammo > 0, "its carbine loaded with his rounds");
        assertTrue(PlayerDrones.ownTurn(s.fight, t), "a thinking drone: its own turn");
        UUID eu = enemy(s);
        Battle.Target o = s.fight.targets.get(eu);
        o.hp = 1000;
        before(body(u), body(eu), 6);
        o.touched = false;
        o.byParty = false;
        plugin.battle.d100 = () -> 2;
        said(p);
        plugin.battle.endTurnFor(p);
        for (int i = 0; i < 200 && s.fight.enemyPhase && !s.fight.over; i++) server.getScheduler().performTicks(20);
        server.getScheduler().performTicks(400);
        String heard = said(p);
        assertTrue(heard.contains(t.name + " fires"), heard);
        assertTrue(o.hp < 1000, heard);
        assertTrue(o.touched && o.byParty, "its hits are the party's: its kill XP the party's");
        plugin.battle.stop(p);
    }

    /** Split from the test above (0.157.0): after the round the raiders may have given up, or their crits (every roll 2) cost him
     *  his AP, so he flies it in his first turn, with his full AP. */
    @Test
    void theHunterFlownByHimHasNoTurnOfItsOwn() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        Battle.State s = fight(p, Items.made(design("Autonomous hunter drone"), 1, 100));
        Battle.Target t = s.fight.targets.get(up(s));
        assertTrue(PlayerDrones.ownTurn(s.fight, t), "a thinking drone: its own turn");
        plugin.battle.useBelt(p, s, c, 2);   // he flies it himself this round
        assertNotNull(s.flight);
        assertFalse(PlayerDrones.ownTurn(s.fight, t), "flown by him this round: no turn of its own");
        plugin.battle.stop(p);
    }

    @Test
    void theWheeledRobotCarriesAKnockedOutComradeOffTheMap() {   // OPEN 54: *"agreed with the idea"*
        PlayerMock p = player(), q = player(2.5, 0.5, false);
        Character c = plugin.character(p);
        Battle.State s = fight(p, Items.made(design("Wheeled combat robot"), 1, 100));
        assertSame(s.fight, plugin.battle.fightOf(q), "one fight for the party");
        UUID u = up(s);   // it came along with the company
        Battle.Target t = s.fight.targets.get(u);
        assertTrue(PlayerDrones.carrier(t));
        plugin.battle.useBelt(p, s, c, 2);   // he drives it
        assertNotNull(s.flight);
        assertEquals("droneload", plugin.battle.id(p.getInventory().getItem(1)));
        q.teleport(body(u).getLocation().clone().add(1, 0, 0));
        int ap = s.ap;
        plugin.battle.drones.click(p, s, c, "droneload", true, false);
        assertTrue(t.carried.isEmpty(), "awake: not loaded");
        assertEquals(ap, s.ap);
        plugin.character(q).survival.put(Rules.Stat.OXYGEN, 0.0);   // knocked out
        assertTrue(plugin.character(q).unconscious());
        said(p);
        plugin.battle.drones.click(p, s, c, "droneload", true, false);
        assertEquals(java.util.List.of(q.getUniqueId()), t.carried, said(p));
        assertEquals(ap - PlayerDrones.LOAD_AP, s.ap, "2 AP of the robot's");
        Location edge = new Location(world, s.fight.field.getMinX() + 1, body(u).getLocation().getY(), body(u).getLocation().getZ());
        assertNull(plugin.battle.drones.beyond(p, s, edge), "with the wounded it may go off the map");
        said(p);
        plugin.battle.drones.follow(p, s, edge);
        assertTrue(said(p).contains("drives off the map with " + q.getName()));
        assertTrue(s.fight.fled.contains(q.getUniqueId()), "he got away");
        assertTrue(t.escaped && !t.dead, "so did the robot");
        assertNull(s.flight, "back in his body");
        server.getScheduler().performTicks(2);
        assertFalse(plugin.battle.inBattle(q), "off the battle map");
        assertTrue(t.carried.isEmpty());
        plugin.battle.stop(p);
        assertEquals(1, Arrays.stream(p.getInventory().getContents()).filter(it -> it != null && String.valueOf(Items.id(it)).contains("Wheeled combat robot"))
                .mapToInt(ItemStack::getAmount).sum(), "the robot back in his gear");
    }

    @Test
    void spottingGivesABonusToHitFromRange() {   // Marek 11-30: *"it should also give bonus to hit from range"*
        assertEquals(Combat.SPOTTED, Combat.spotTerm(true, 5));
        assertEquals(0, Combat.spotTerm(true, 2), "point-blank: nothing");
        assertEquals(0, Combat.spotTerm(false, 30));
        Combat.Shot sh = new Combat.Shot();
        sh.skill = 40;
        sh.blocks = 10;
        sh.perception = 6;
        sh.range = 30;
        sh.lightLevel = 15;
        int plain = Combat.toHit(sh).chance();
        sh.spotted = true;
        assertEquals(plain + Combat.SPOTTED, Combat.toHit(sh).chance(), "+10 at a spotted one");
        Combat.Shot blow = new Combat.Shot();
        blow.melee = true;
        blow.skill = 40;
        blow.blocks = 3;
        blow.lightLevel = 15;
        int unspotted = Combat.toHit(blow).chance();
        blow.spotted = true;
        assertEquals(unspotted, Combat.toHit(blow).chance(), "a blow: no spotting");
        PlayerMock p = player();
        Production.Design ball = Production.design("5.56x45 rounds", "5.56 ball");
        Battle.State s = fight(p, Items.made(design("Autonomous hunter drone"), 1, 100), Items.made(ball, 60, 100));
        UUID u = up(s), eu = enemy(s);
        Battle.Target t = s.fight.targets.get(u), o = s.fight.targets.get(eu);
        Battle.Mode m = t.gun.modes.get(0);
        assertFalse(plugin.battle.raiders.aimAt(s.fight, body(u), t, body(eu), o, m).spotted);
        s.fight.spotted.add(eu);
        assertTrue(plugin.battle.raiders.aimAt(s.fight, body(u), t, body(eu), o, m).spotted, "the party's drone at a spotted one");
        plugin.battle.stop(p);
    }

    @Test
    void theTrackedRobotsMortarFiresHisOwnBombs() {   // OPEN 55: *"just add the ammunition, it should be assembled just like the others."*
        PlayerMock p = player();
        Character c = plugin.character(p);
        Production.Design he = Production.design(PlayerDrones.BOMBS, "60 mm HE bomb");
        assertNotNull(he, "the bombs: a calibre of their own");
        assertEquals(3, he.tier, "today's factory bomb at Tier III");
        assertNotNull(Production.design(PlayerDrones.BOMBS, "60 mm scrap bomb"), "THE GATE's Tier I");
        assertTrue(Battle.ROUNDS.contains(PlayerDrones.BOMBS), "assembled and carried as rounds");
        Battle.State s = fight(p, Items.made(design("Tracked combat robot"), 1, 100), Items.made(he, 4, 100));
        UUID u = up(s);   // it came along with the company
        Battle.Target t = s.fight.targets.get(u);
        assertEquals(4, t.mortar, "his 4 bombs (it holds 6)");
        assertEquals(0, (int) s.reserve.getOrDefault(he.key(), 0), "all of them in its mortar");
        plugin.battle.useBelt(p, s, c, 2);   // he drives it
        assertEquals("dronemortar", plugin.battle.id(p.getInventory().getItem(1)));
        plugin.battle.drones.click(p, s, c, "dronemortar", false, true);
        assertEquals(4, t.mortar, "no spotter sees anyone: nothing fired");
        UUID eu = enemy(s);
        Battle.Target o = s.fight.targets.get(eu);
        o.hp = 1000;
        Location to = body(u).getLocation().clone().add(15, 0, 0);
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) for (int y = 0; y <= 3; y++)   // the road map's cover there would take the blast
            world.getBlockAt(to.getBlockX() + x, to.getBlockY() + y, to.getBlockZ() + z).setType(org.bukkit.Material.AIR);
        body(eu).teleport(to);
        s.fight.spotted.add(eu);   // the party's kite sees him
        plugin.battle.d100 = () -> 2;
        int ap = s.ap;
        said(p);
        plugin.battle.drones.click(p, s, c, "dronemortar", false, true);
        String heard = said(p);
        assertTrue(heard.contains(t.name + " fires its mortar at " + o.name) && heard.contains("spotted +" + Combat.SPOTTED) && heard.contains("HIT"), heard);
        assertEquals(ap - Raiders.MORTAR_AP, s.ap, "6 AP of the robot's");
        assertEquals(3, t.mortar);
        assertTrue(o.hp < 1000 && o.byParty, "the blast on him, the party's doing");
        assertEquals(1, (int) s.used.getOrDefault(he.key(), 0), "one of his bombs spent");
        plugin.battle.stop(p);
        assertEquals(3, Arrays.stream(p.getInventory().getContents()).filter(it -> it != null && he.key().equals(Items.made(Items.id(it)) == null ? null : Items.made(Items.id(it)).key()))
                .mapToInt(ItemStack::getAmount).sum(), "three bombs back in his gear");
    }

    @Test
    void theKiteMakesTheEnemiesItSeesGlowForTheParty() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        Battle.State s = fight(p, Items.made(design("Spotter kite"), 1, 100));
        plugin.battle.useBelt(p, s, c, 2);
        UUID k = up(s), eu = enemy(s);
        Battle.Target kite = s.fight.targets.get(k);
        before(body(k), body(eu), 8);
        assertTrue(plugin.battle.perceives(kite, body(k), body(eu)), "the kite sees him");
        said(p);
        Jammer.sweep(plugin.battle, s.fight);
        assertTrue(s.fight.spotted.contains(eu), "spotted");
        assertTrue(said(p).contains("Your spotters see"));
        assertTrue(body(eu).isGlowing(), "he glows for the party");
        kite.stopped = true;   // down: it spots for nobody
        Jammer.sweep(plugin.battle, s.fight);
        assertFalse(s.fight.spotted.contains(eu));
        assertFalse(body(eu).isGlowing());
        kite.stopped = false;
        Jammer.sweep(plugin.battle, s.fight);
        assertTrue(s.fight.spotted.contains(eu), "up again");
        for (Battle.Target o : s.fight.targets.values()) if (!o.ally) o.dead = true;
        assertTrue(plugin.battle.checkOver(p, s, c));
        assertTrue(s.fight.spotted.isEmpty(), "the fight over: the glow off");
        assertFalse(body(eu).isGlowing());
        plugin.battle.stop(p);
    }
}
