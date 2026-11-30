package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.block.BlockFace;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 81 (RULED round 8 and 11-30, `09f-TRANSPORT` §3): the energy weapons' fusion cells. Marek: *"The 10 shots per cell was average.
 * I think the bigger guns could have "magazines" for cells to use more of them at once and the energy use should be about equal to the
 * output"*; the heat and +1 rad every 10 shots *"for shots in a single fight. Outside, they cool down."*
 */
class CellsTest extends MockGame {
    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); plugin.battle.d100 = () -> new java.util.Random().nextInt(100) + 1; }

    @Test
    void theHeatRisesAShotFallsTwoAnIdleRoundAndAtSixItMustCool() {
        Combat.Heat h = new Combat.Heat();
        h.fired(3, 1);
        assertFalse(h.mustCool(1));
        h.fired(3, 2);
        assertEquals(6, h.at(2));
        assertTrue(h.mustCool(2), "at 6 it must cool");
        assertTrue(h.mustCool(3), "round 3: it fired in round 2, nothing idle yet: 6");
        assertEquals(4, h.at(4), "round 4: round 3 was idle, 2 off");
        assertTrue(h.mustCool(4), "4 is not under 3");
        assertEquals(2, h.at(5));
        assertFalse(h.mustCool(5), "under 3: it fires again");
        Combat.Heat g = new Combat.Heat();
        g.fired(2, 1);
        g.fired(2, 1);
        assertEquals(4, g.at(1), "two shots in one round: +2");
        assertEquals(0, g.at(9), "it cools to nothing, never below");
        assertEquals(0, Combat.fusionRads(0, 9));
        assertEquals(1, Combat.fusionRads(9, 1), "the 10th shot of the fight");
        assertEquals(2, Combat.fusionRads(0, 25));
        assertEquals(1, Combat.fusionRads(15, 10));
    }

    @Test
    void aCellHoldsTenShotsOfTheAverageGunAndTheBiggerGunsHoldSeveral() {
        List<Battle.Weapon> guns = new ArrayList<>();
        for (Battle.Weapon w : Battle.weapons()) if (Battle.fusion(w)) guns.add(w);
        assertTrue(guns.size() >= 10, "the energy guns: " + guns.size());
        double mean = 0;
        for (Battle.Weapon w : guns) {
            assertTrue(w.draw > 0, w.name + " draws from its cell");
            assertEquals(0, w.magazine % (Battle.CELL_UNITS / w.draw), w.name + ": its magazine is whole cells");
            mean += w.draw;
        }
        assertEquals(100, mean / guns.size(), 3, "the average gun: 10 shots a cell");
        Battle.Weapon spark = Battle.GEAR.get("Spark gun"), pp = Battle.GEAR.get("Plasma pistol"), pr = Battle.GEAR.get("Plasma rifle");
        assertEquals(100, pp.draw, "the plasma pistol (25 a shot) is the average gun");
        assertTrue(spark.draw < pp.draw && pp.draw < pr.draw, "the energy a shot follows the output");
        assertEquals(10, Battle.CELL_UNITS / pp.draw);
        assertEquals(5, Battle.CELL_UNITS / pr.draw, "a better gun needs more of a cell a shot");
        assertEquals(2, pr.magazine / (Battle.CELL_UNITS / pr.draw), "the plasma rifle holds two cells");
        Battle.Weapon gr = Battle.GEAR.get("Gauss rifle");
        assertEquals(3, gr.magazine / (Battle.CELL_UNITS / gr.draw), "the Gauss rifle three");
        assertEquals(1, pp.magazine / (Battle.CELL_UNITS / pp.draw), "a pistol one");
    }

    @Test
    void aReloadDrawsTheGunsShareOfTheCells() {
        Battle.Weapon lr = Battle.GEAR.get("Laser rifle");
        Battle.State st = new Battle.State();
        st.own = true;
        st.reserve.put("Power", 2 * Battle.CELL_UNITS + 500);
        assertEquals(2500 / lr.draw, Battle.spareOf(st, lr), "the shots he carries");
        assertTrue(Battle.reload(st, lr));
        assertEquals(lr.magazine, Battle.ammoOf(st, lr));
        assertEquals(2500 - lr.magazine * lr.draw, st.reserve.get("Power"));
        Battle.Weapon spark = Battle.GEAR.get("Spark gun");
        assertTrue(Battle.spareOf(st, spark) > Battle.spareOf(st, lr), "the same charge, more shots of a weaker gun");
    }

    @Test
    void anEnemysHotLaserHoldsItsFire() {
        PlayerMock a = player();
        Character c = plugin.character(a);
        String key = "robot:security-robot-laser@test";
        Travel.map.kinds.put(key, new WorldMap.Kind(key, "the test robot [made up]", 1, 1, 1.0, new double[]{1, 1, 1, 1}, "sight", 1, 1, 49, 1));
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get(key), "fight", 1), true));
        Travel.sceneTerrain = "field";
        String r = Travel.battleMap(plugin, a, Arena.Mode.AMBUSH);
        assertFalse(r.startsWith("!"), r);
        Battle.Fight f = plugin.battle.state(a).fight;
        java.util.UUID u = f.targets.keySet().iterator().next();
        Location here = a.getLocation();   // the field's own cover cleared between them
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 6; z++) for (int y = 0; y <= 2; y++)
            world.getBlockAt(here.getBlockX() + x, here.getBlockY() + y, here.getBlockZ() + z).setType(org.bukkit.Material.AIR);
        Location at = a.getLocation().clone().add(0, 0, 4);
        at.setDirection(a.getLocation().toVector().subtract(at.toVector()));
        server.getEntity(u).teleport(at);
        Battle.Target t = f.targets.get(u);
        assertTrue(Battle.fusion(t.gun), "its gun: " + t.gun.name);
        t.heat.fired(Combat.Heat.HOT, f.round + 1);   // it fired 6 in the round to come: still hot then
        int hp = c.hp, ammo = t.ammo;
        said(a);
        plugin.battle.endTurnFor(a);
        for (int i = 0; i < 200 && f.enemyPhase && !f.over; i++) server.getScheduler().performTicks(20);
        String heard = said(a);
        assertTrue(heard.contains("holds its fire: the " + t.gun.name + " must cool"), heard);
        assertEquals(ammo, t.ammo, "no shot");
        assertEquals(hp, c.hp, heard);
        plugin.battle.stop(a);
    }

    /** A click with the hotbar slot in hand (the double-click guard reset first). */
    private void use(PlayerMock p, int slot) {
        Battle.State s = plugin.battle.state(p);
        if (s != null) { s.lastLeft = 0; s.lastRight = 0; }
        p.getInventory().setHeldItemSlot(slot);
        server.getPluginManager().callEvent(new PlayerInteractEvent(p, Action.LEFT_CLICK_AIR, p.getInventory().getItemInMainHand(), null,
                BlockFace.SELF, EquipmentSlot.HAND));
    }

    /** His eyes on the chest of the nearest enemy still in the fight. */
    private void aim(PlayerMock p, Battle.State s) {
        Location best = null;
        for (java.util.Map.Entry<java.util.UUID, Battle.Target> e : s.targets.entrySet()) {
            if (e.getValue().outOfIt()) continue;
            org.bukkit.entity.Entity en = server.getEntity(e.getKey());
            if (en == null) continue;
            Location l = en.getLocation().add(0, 1.0, 0);
            if (best == null || l.distanceSquared(p.getLocation()) < best.distanceSquared(p.getLocation())) best = l;
        }
        assertNotNull(best, "an enemy to aim at");
        Location me = p.getLocation();
        me.setDirection(best.toVector().subtract(p.getEyeLocation().toVector()));
        p.teleport(me);
    }

    @Test
    void aLaserRifleHeatsMustCoolAndItsTenthShotGivesARad() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        p.getInventory().addItem(Items.made(Production.design("Energy weapons", "Laser rifle"), 1, 100));
        p.getInventory().addItem(Items.make(Items.thingId("Power", 4, 1, "Fusion microcell"), 3));
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("raiders:pond"), "fight", 2), true));
        Travel.sceneTerrain = "road";
        String r = Travel.battleMap(plugin, p, Arena.Mode.AMBUSH);
        assertTrue(r.startsWith("AMBUSH"), r);
        Battle.State s = plugin.battle.state(p);
        Battle.Weapon lr = Battle.GEAR.get("Laser rifle");
        assertEquals(lr.magazine, Battle.ammoOf(s, lr), "loaded from his cells");
        Location here = p.getLocation();   // the field's own cover cleared, one raider 4 blocks ahead, the other far off
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 6; z++) for (int y = 0; y <= 2; y++)
            world.getBlockAt(here.getBlockX() + x, here.getBlockY() + y, here.getBlockZ() + z).setType(org.bukkit.Material.AIR);
        List<java.util.UUID> ids = new ArrayList<>(s.targets.keySet());
        Location ahead = here.clone().add(0, 0, 4);
        ahead.setDirection(here.toVector().subtract(ahead.toVector()));
        server.getEntity(ids.get(0)).teleport(ahead);
        for (int k = 1; k < ids.size(); k++) server.getEntity(ids.get(k)).teleport(here.clone().add(30, 0, 0));
        plugin.battle.d100 = () -> 100;   // every shot misses (a 100 always does): nobody dies, the shots go on
        double rads = c.survival.getOrDefault(Rules.Stat.RADS, 0.0);
        said(p);
        for (int i = 0; i < 6; i++) { s.ap = 99; aim(p, s); use(p, 0); }
        String six = said(p);
        assertTrue(six.contains("Heat 6 of 6: IT MUST COOL"), six);
        int ammo = Battle.ammoOf(s, lr);
        s.ap = 99;
        aim(p, s);
        use(p, 0);
        assertEquals(ammo, Battle.ammoOf(s, lr), "it must cool: no shot");
        assertEquals(99, s.ap, "and no AP paid");
        s.fight.round += 3;   // two idle rounds: 6 - 4 = 2, under 3
        for (int i = 0; i < 4; i++) { s.ap = 99; aim(p, s); use(p, 0); }
        String ten = said(p);
        assertTrue(ten.contains("+1 rad from the cell's neutrons"), ten);
        assertEquals(rads + 1, c.survival.getOrDefault(Rules.Stat.RADS, 0.0), 1e-9, "the 10th shot of the fight: +1 rad");
        assertEquals(10, s.fusionShots);
        assertEquals(10 * lr.draw, s.used.getOrDefault("Power", 0), "what he used: ten shots' draw");
        plugin.battle.stop(p);
    }
}
