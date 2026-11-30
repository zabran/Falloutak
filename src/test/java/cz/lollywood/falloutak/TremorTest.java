package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 77, the Krtek (`09d` §1, round 7: it *"hunts by the ground's trembling (heavy steps, a cart, an engine draw it; a sneaking party
 * passes)"*): blind, it feels whoever moved within Perception × 4 blocks, further for a heavy tread, nearer for a crawl or a sneak; it
 * still hears as anyone; nothing from a flyer [the range and treads EXAMPLE].
 */
class TremorTest extends MockGame {

    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); }

    private static Senses.Seen seen(int sound, Double sneak) { return Senses.Seen.of(4, 0, 15, 0, 0, sound, sneak); }

    @Test
    void itFeelsTheStepsNotTheStillAndAHeavyTreadFurther() {
        int p = 4;   // the Krtek's Perception
        double walk = Senses.tremor(p, Senses.MOVED, 0, 0, false);
        assertEquals(16, walk, 1e-9, "P × 4");
        assertTrue(Senses.feels(p, 15, seen(Senses.MOVED, null), walk), "a walker 15 blocks off");
        assertFalse(Senses.feels(p, 17, seen(Senses.MOVED, null), walk), "beyond the trembling");
        double still = Senses.tremor(p, Senses.SILENT, 0, 0, false);
        assertEquals(0, still, 1e-9);
        assertFalse(Senses.feels(p, 12, seen(Senses.SILENT, null), still), "one who has not moved: only heard, within 8");
        assertTrue(Senses.feels(p, 7, seen(Senses.SILENT, null), still), "within its hearing as anyone's");
        assertFalse(Senses.perceives(p, true, 12, false, seen(Senses.SILENT, null)), "it never sees: blind");
        double heavy = Senses.tremor(p, Senses.MOVED, 0, 2, false), sup = Senses.tremor(p, Senses.MOVED, 0, 3, false);
        assertEquals(24, heavy, 1e-9, "heavy armour × 1.5");
        assertEquals(32, sup, 1e-9, "super-heavy (a power armour) × 2");
        assertTrue(Senses.feels(p, 20, seen(Senses.MOVED, null), heavy) && !Senses.feels(p, 20, seen(Senses.MOVED, null), walk), "the heavy step draws it from 20");
        assertTrue(Senses.tremor(p, Senses.MOVED, 2, 0, false) < walk, "a crawl is quieter");
        assertEquals(0, Senses.tremor(p, Senses.LOUD, 0, 3, true), 1e-9, "a flyer: no trembling");
        assertEquals(3, Senses.treadOf(6500), "the Trhač");
        assertEquals(0, Senses.treadOf(70), "a man");
    }

    @Test
    void aSneakingPartyPasses() {
        int p = 4;
        double walk = Senses.tremor(p, Senses.MOVED, 0, 0, false);
        assertTrue(Senses.feels(p, 8, seen(Senses.MOVED, null), walk), "walking past at 8 blocks: felt");
        assertTrue(Senses.feels(p, 8, seen(Senses.MOVED, 0.0), walk), "sneaking with no skill: two thirds of 16, still felt at 8");
        assertFalse(Senses.feels(p, 8, seen(Senses.MOVED, 75.0), walk), "Sneak 75: a quarter-ish, it passes");
        double heavy = Senses.tremor(p, Senses.MOVED, 0, 3, false);
        assertTrue(Senses.feels(p, 8, seen(Senses.MOVED, 75.0), heavy), "but not in a power armour's tread");
    }

    @Test
    void onTheBattleMapTheKrtekFeelsHimOnlyOnceHeMoves() {
        PlayerMock a = player();
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("creature:krtek"), "fight", 1), true));
        Travel.sceneTerrain = "road";
        String r = Travel.battleMap(plugin, a, Arena.Mode.AMBUSH);
        assertTrue(r.startsWith("AMBUSH"), r);
        Battle.State s = plugin.battle.state(a);
        UUID u = s.targets.keySet().iterator().next();
        Battle.Target k = s.targets.get(u);
        assertTrue(k.tremor, "the Krtek's statblock: senses tremor");
        assertFalse(Arena.target(Arena.FOES.get("boar"), "boar", new Random(1)).tremor, "a boar sees");
        LivingEntity ke = (LivingEntity) server.getEntity(u);
        Location here = a.getLocation(), there = here.clone().add(0, 0, 12);
        for (int x = -3; x <= 3; x++) for (int z = -1; z <= 13; z++) for (int y = 0; y <= 3; y++)   // the road map's cover out of the lane
            world.getBlockAt(here.getBlockX() + x, here.getBlockY() + y, here.getBlockZ() + z).setType(org.bukkit.Material.AIR);
        there.setDirection(here.toVector().subtract(there.toVector()));   // facing him, in daylight
        ke.teleport(there);
        s.turnFrom = a.getLocation().toBlockLocation();
        s.attacked = false; s.loud = false; s.sneaking = false;
        assertFalse(plugin.battle.perceives(k, ke, a), "he stands still 12 blocks off: beyond its hearing, and it does not see him");
        a.teleport(here.clone().add(2, 0, 0));   // he walks two blocks
        assertTrue(plugin.battle.perceives(k, ke, a), "his steps: felt within 16");
        Battle.Target boar = Arena.target(Arena.FOES.get("boar"), "boar", new Random(1));
        s.turnFrom = a.getLocation().toBlockLocation();
        assertTrue(Battle.clearLine(ke.getEyeLocation(), a.getEyeLocation()), "the lane is clear");
        assertTrue(plugin.battle.perceives(boar, ke, a), "the control: an animal with eyes sees him standing in the open");
        Battle.Target blindKrtek = Arena.target(Arena.FOES.get("krtek"), "krtek", new Random(1));
        assertFalse(plugin.battle.perceives(blindKrtek, ke, a), "the Krtek in the same spot does not: it never sees");
        plugin.battle.stop(a);
    }
}
