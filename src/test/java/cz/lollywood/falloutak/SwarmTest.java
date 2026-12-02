package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 77, the hornet swarms (RULED 12-02: *"yes for the hornet swarms idea (smaller hornets)"*; `09d` §1): the Asian hornets' nests on the
 * world map; met, a SWARM: no figure but a cloud that drifts onto the nearest and stings everyone inside (the venom; an allergic one in
 * danger); nothing to shoot, no blast harms it; smoke and fire drive it off (the smoke pot thrown from the belt, a fire bottle's flames).
 */
class SwarmTest extends MockGame {

    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); }

    private UUID swarm(PlayerMock a) {
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("creature:swarms"), "fight", 1), true));
        Travel.sceneTerrain = "field";
        String r = Travel.battleMap(plugin, a, Arena.Mode.AMBUSH);
        assertFalse(r.startsWith("!"), r);
        Location here = a.getLocation();
        for (int x = -4; x <= 4; x++) for (int z = -20; z <= 20; z++) for (int y = 0; y <= 5; y++)
            world.getBlockAt(here.getBlockX() + x, here.getBlockY() + y, here.getBlockZ() + z).setType(Material.AIR);
        return plugin.battle.state(a).fight.targets.keySet().iterator().next();
    }

    private void put(PlayerMock a, UUID u, double dz, double dy) {
        Location at = a.getLocation().clone().add(0, dy, dz);
        server.getEntity(u).teleport(at);
    }

    private void enemies(Battle.Fight f) { for (int i = 0; i < 200 && f.enemyPhase && !f.over; i++) server.getScheduler().performTicks(20); }

    private String theirTurn(PlayerMock a) {
        said(a);
        plugin.battle.endTurnFor(a);
        enemies(plugin.battle.state(a).fight);
        return said(a);
    }

    @Test
    void itsStatblockIsACloudNotAFigure() {
        Arena.Foe f = Arena.FOES.get("swarms");
        assertNotNull(f);
        assertEquals(2.5, f.swarm(), 1e-9);
        assertTrue(f.venom() && f.drone().flying());
        Battle.Target t = Arena.target(f, "Hornet swarm", new java.util.Random(1));
        assertEquals(2.5, t.swarm, 1e-9);
        assertEquals(0, Arena.target(Arena.FOES.get("hornets"), "Giant hornet", new java.util.Random(1)).swarm, 1e-9, "the giant hornet is a figure");
        WorldMap.Kind k = Travel.map.kinds.get("creature:swarms");
        assertNotNull(k, "the world map's nests");
        assertEquals(0, k.night(), 1e-9, "by day only");
        assertEquals(0, k.season()[0], 1e-9, "dead in the winter");
    }

    @Test
    void itDriftsOntoHimAndStingsEveryoneInside() {
        PlayerMock a = player();
        Character c = plugin.character(a);
        UUID u = swarm(a);
        assertTrue(((LivingEntity) server.getEntity(u)).isInvisible(), "its figure unseen: the cloud is drawn");
        put(a, u, 6, Drones.HOVER);
        int hp = c.hp;
        Location stood = a.getLocation().clone();
        String heard = theirTurn(a);
        assertTrue(heard.contains("Hornet swarm engulfs you: 3 stings"), heard);
        assertTrue(c.hp < hp, heard);
        assertFalse(heard.contains("knocked back"), "a cloud does not push: " + heard);
        assertTrue(heard.contains("The venom"), heard);
        Location l = server.getEntity(u).getLocation();
        assertEquals(0, l.toVector().setY(0).distance(stood.toVector().setY(0)), 1e-6, "onto him");
        plugin.battle.stop(a);
    }

    @Test
    void anAllergicOneTakesThreeTimesTheVenom() {
        PlayerMock a = player();
        Character c = plugin.character(a);
        c.setGenes(List.of("Broad HLA"));
        c.applyTemplate(Data.CUSTOM);   // the genes live in the custom body (as CreaturesTest's allergic one)
        assertTrue(c.allergic());
        UUID u = swarm(a);
        put(a, u, 1, 1);
        String heard = theirTurn(a);
        assertTrue(heard.contains("YOU ARE ALLERGIC: 3 times the venom"), heard);
        plugin.battle.stop(a);
    }

    @Test
    void nothingToShootAndNoBlastHarmsIt() {
        PlayerMock a = player();
        UUID u = swarm(a);
        Battle.State s = plugin.battle.state(a);
        Battle.Target t = s.targets.get(u);
        int hp = t.hp;
        Location at = server.getEntity(u).getLocation();
        StringBuilder log = new StringBuilder();
        plugin.battle.explode(a, s, plugin.character(a), at, (LivingEntity) server.getEntity(u), 0, log, 20, 35);
        assertEquals(hp, t.hp, "a frag's burst: nothing to tear");
        assertFalse(t.escaped || t.dead);
        plugin.battle.stop(a);
    }

    @Test
    void aFireBottlesFlamesDriveItOff() {
        PlayerMock a = player();
        UUID u = swarm(a);
        Battle.State s = plugin.battle.state(a);
        Battle.Target t = s.targets.get(u);
        Location at = server.getEntity(u).getLocation().clone().add(0, 0, 3.5);   // beside its cloud, not on it
        StringBuilder log = new StringBuilder();
        plugin.battle.explode(a, s, plugin.character(a), at, null, 0, log, Combat.FIRE_BOTTLE_MIN, Combat.FIRE_BOTTLE_MAX, "Fire", false);
        assertTrue(t.escaped, log.toString());
        assertTrue(log.toString().contains("The fire drives the Hornet swarm off: it is gone."), log.toString());
        assertTrue(server.getEntity(u) == null || server.getEntity(u).isDead());
        plugin.battle.stop(a);
    }

    @Test
    void smokeRoundItDrivesItOffOnItsTurn() {
        PlayerMock a = player();
        UUID u = swarm(a);
        put(a, u, 8, Drones.HOVER);
        plugin.zones.ball(server.getEntity(u).getLocation().clone().add(0, 0, 4), 2, "smoke", 1, 5, "a test's smoke");   // its edge within reach
        Battle.Fight f = plugin.battle.state(a).fight;
        String heard = theirTurn(a);
        assertTrue(heard.contains("The smoke drives the Hornet swarm off: it is gone."), heard);
        assertTrue(f.targets.get(u).escaped);
        assertTrue(f.over, "nothing left to fight");
    }

    @Test
    void theSmokePotIsABeltItemThrownIntoACloudOfSmoke() {
        PlayerMock a = player();
        ItemStack pots = Items.made(Production.design("Grenades", Battle.SMOKE_POT), 2, 100);
        assertNotNull(pots, "the design exists (Grenades I R1)");
        assertEquals("smokepot", Battle.beltKind(pots));
        a.getInventory().setItem(12, pots);
        UUID u = swarm(a);
        Battle.State s = plugin.battle.state(a);
        assertEquals(2, s.quick.get("smokepot"));
        int slot = -1;
        for (int i = Battle.BELT_FIRST; i <= Battle.BELT_LAST; i++) if ("smokepot".equals(plugin.battle.id(a.getInventory().getItem(i)))) slot = i;
        assertTrue(slot >= 0, "on the belt");
        Location l = a.getLocation().clone().add(0, 120, 0);   // clear air, as the fire bottle's test
        l.setYaw(0);
        l.setPitch(0);
        a.teleport(l);
        server.getEntity(u).teleport(l.clone().add(0, 1.4, 3));   // at his eyes: aimed at, as a figure would be
        s.ap = s.apAtAnchor = 20;
        s.lastLeft = 0;
        s.lastRight = 0;
        plugin.battle.d100 = () -> 2;
        a.getInventory().setHeldItemSlot(slot);
        int zones = plugin.zones.list.size();
        server.getPluginManager().callEvent(new PlayerInteractEvent(a, Action.RIGHT_CLICK_AIR, a.getInventory().getItemInMainHand(), null, BlockFace.SELF, EquipmentSlot.HAND));
        String heard = said(a);
        assertEquals(16, s.ap, "4 AP: " + heard);
        assertEquals(1, s.quick.get("smokepot"));
        assertEquals(zones + 1, plugin.zones.list.size(), "a cloud where it landed");
        assertEquals("smoke", plugin.zones.list.get(plugin.zones.list.size() - 1).gas);
        assertTrue(heard.contains("Threw the smoke pot") && heard.contains("The smoke drives the Hornet swarm off"), heard);
        assertTrue(s.targets.get(u).escaped);
    }
}
