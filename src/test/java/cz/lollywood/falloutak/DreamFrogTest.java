package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.potion.PotionEffectType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 77, the Pirates' escapees: the dream frog (RULED 12-04 (1): *"it evaporates and thus work around the frog without touch"*;
 * *"make the frog hard to get"*; *"the fear effect should also work as MC confusion and switch left and right"*; *"continue while the
 * frog is in inventory"*).
 */
class DreamFrogTest extends MockGame {

    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); }

    @Test
    void aFrogInAClouds() {
        Arena.Foe f = Arena.FOES.get("dreamfrog");
        assertEquals(4, f.fumes(), 1e-9);
        assertEquals(100, f.runAway(), "it hops away");
        assertEquals(0, Arena.FOES.get("copperfox").fumes(), 1e-9);
        assertNotNull(Travel.map.kinds.get(Dream.KIND), "the sim's row reaches the export");
    }

    @Test
    void theDreamIsTheEchosFearForAnHour() {
        Character c = plugin.character(player());
        double s0 = c.skill("Survival"), m0 = c.skill("Medicine");
        assertTrue(Dream.breathe(c));
        assertTrue(Dream.dreaming(c));
        assertEquals(s0 + Dream.FEAR, c.skill("Survival"), 1e-9, "−10 to every check");
        assertEquals(m0 + Dream.FEAR, c.skill("Medicine"), 1e-9);
        assertTrue(Dream.breathe(c));
        assertEquals(s0 + Dream.FEAR, c.skill("Survival"), 1e-9, "one slot: never stacked");
        Hud.pass(c, 61);
        assertFalse(Dream.dreaming(c), "an hour after the last breath");
        assertEquals(s0, c.skill("Survival"), 1e-9);
        c.holdingBreath = true;
        assertFalse(Dream.breathe(c), "a held breath keeps the fumes out");
        assertFalse(Dream.dreaming(c));
        c.holdingBreath = false;
        c.wearing.add("Small gas mask");
        c.maskFilters.add("gas");
        assertFalse(Dream.breathe(c), "a gas mask with a gas filter too");
        c.maskFilters.clear();
        assertTrue(Dream.breathe(c), "a mask without its filter does not");
    }

    @Test
    void leftAndRightSwapped() {
        Location from = new Location(world, 0.5, 5, 0.5, 0, 0);   // facing south: his right hand is west
        Location m = Dream.mirror(from, new Location(world, -0.5, 5, 0.5, 0, 0));
        assertEquals(1.5, m.getX(), 1e-9, "a step to his right goes to his left");
        assertEquals(0.5, m.getZ(), 1e-9);
        m = Dream.mirror(from, new Location(world, 0.5, 5, 1.5, 0, 0));
        assertEquals(0.5, m.getX(), 1e-9, "forward stays");
        assertEquals(1.5, m.getZ(), 1e-9);
        Location east = new Location(world, 0.5, 5, 0.5, -90, 0);   // facing east: his right hand is south
        m = Dream.mirror(east, new Location(world, 0.5, 5, 1.5, -90, 0));
        assertEquals(-0.5, m.getZ(), 1e-9);
        assertEquals(0.5, m.getX(), 1e-9);
    }

    @Test
    void theStepGoesTheOtherWay() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        // MockBukkit's simulated move ignores a changed destination (Paper honours it): the listener is called with the event
        Location from = new Location(world, 0.5, 5, 0.5, 0, 0);
        p.teleport(from);
        Dream.breathe(c);
        org.bukkit.event.player.PlayerMoveEvent e = new org.bukkit.event.player.PlayerMoveEvent(p, from, new Location(world, -0.5, 5, 0.5, 0, 0));
        plugin.dream.onMove(e);
        assertFalse(e.isCancelled());
        assertEquals(1.5, e.getTo().getX(), 1e-9, "he pressed right and went left");
        world.getBlockAt(1, 5, 0).setType(org.bukkit.Material.STONE);
        e = new org.bukkit.event.player.PlayerMoveEvent(p, from, new Location(world, -0.5, 5, 0.5, 0, 0));
        plugin.dream.onMove(e);
        assertTrue(e.isCancelled(), "a wall on his left: he stays");
        world.getBlockAt(1, 5, 0).setType(org.bukkit.Material.AIR);
        c.effects.removeIf(x -> x.slot().equals(Dream.SLOT));
        e = new org.bukkit.event.player.PlayerMoveEvent(p, from, new Location(world, -0.5, 5, 0.5, 0, 0));
        plugin.dream.onMove(e);
        assertEquals(-0.5, e.getTo().getX(), 1e-9, "awake, a step goes where he meant");
    }

    @Test
    void aCarriedFrogKeepsHimDreaming() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        plugin.dream.second(p, c, Items.carried(p));
        assertFalse(Dream.dreaming(c));
        Items.give(p, Dream.FROG, 1);
        assertEquals("Dream frog (alive)", Items.title(Dream.FROG));
        plugin.dream.second(p, c, Items.carried(p));
        assertTrue(Dream.dreaming(c), "its fumes go on in the pack");
        assertTrue(p.hasPotionEffect(PotionEffectType.NAUSEA), "Minecraft's confusion");
        c.effects.removeIf(e -> e.slot().equals(Dream.SLOT));
        c.holdingBreath = true;
        plugin.dream.second(p, c, Items.carried(p));
        assertFalse(Dream.dreaming(c));
    }

    @Test
    void itsFumesReachHimInAFight() {
        PlayerMock a = player();
        Character c = plugin.character(a);
        Travel.scene.clear();
        Travel.Met m = new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get(Dream.KIND), "sight", 2), true);
        m.hunt = true;
        Travel.scene.add(m);
        Travel.sceneTerrain = "field";
        String r = Travel.battleMap(plugin, a, Arena.Mode.HUNT);
        assertFalse(r.startsWith("!"), r);
        Battle.Fight f = plugin.battle.state(a).fight;
        Map.Entry<UUID, Battle.Target> frog = f.targets.entrySet().stream().filter(e -> e.getValue().fumes > 0).findFirst().orElseThrow();
        org.bukkit.entity.Entity en = org.bukkit.Bukkit.getEntity(frog.getKey());
        assertNotNull(en);
        a.teleport(en.getLocation().clone().add(20, 0, 0));
        plugin.dream.second(a, c, Items.carried(a));
        assertFalse(Dream.dreaming(c), "20 blocks off: out of its fumes");
        a.teleport(en.getLocation().clone().add(3, 0, 0));
        plugin.dream.second(a, c, Items.carried(a));
        assertTrue(Dream.dreaming(c), "3 blocks off, without touching it");
        c.effects.removeIf(e -> e.slot().equals(Dream.SLOT));
        frog.getValue().dead = true;
        plugin.dream.second(a, c, Items.carried(a));
        assertFalse(Dream.dreaming(c), "a dead frog's sweat no longer rises");
        plugin.battle.stop(a);
    }

    @Test
    void hardToGetInItsFumes() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        int k = Rules.skillIndex("Survival");
        while (Math.round(c.skill("Survival")) < Dream.CATCH_NEED + 5) c.points[k]++;
        while (Math.round(c.skill("Survival")) > Dream.CATCH_NEED + 9) c.points[k]--;
        long s = Math.round(c.skill("Survival"));
        assertTrue(s >= Dream.CATCH_NEED && s + Dream.FEAR < Dream.CATCH_NEED, "enough alone, not in the fumes: " + s);
        Travel.Met m = new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get(Dream.KIND), "sight", 3), true);
        Travel.scene.add(m);
        String r = Dream.katch(plugin, p, m);
        assertTrue(r.contains((s + Math.round(Dream.FEAR)) + " < " + Dream.CATCH_NEED), "in the fumes −10: " + r);
        assertFalse(Travel.scene.contains(m), "they slipped into the water");
        assertEquals(0, Items.carried(p).getOrDefault(Dream.FROG, 0));
        c.effects.removeIf(e -> e.slot().equals(Dream.SLOT));
        c.holdingBreath = true;
        Travel.scene.add(m);
        r = Dream.katch(plugin, p, m);
        assertTrue(r.contains(s + " ≥ " + Dream.CATCH_NEED) && r.contains("mask"), "held breath, the same Survival is enough: " + r);
        assertEquals(1, Items.carried(p).get(Dream.FROG));
    }
}
