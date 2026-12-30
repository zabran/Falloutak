package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import static org.junit.jupiter.api.Assertions.*;

/** TODO 117 (the 27th: *"climbing - this is a gap"*; its form agreed 12-30): {@link Climbing}. */
class ClimbingTest extends MockGame {
    /** He stands at 8, 4, 8 and looks south at a wall so many blocks high. */
    private PlayerMock at(int height, Material m) {
        PlayerMock p = player();
        for (int y = 4; y < 60; y++) for (int z = 8; z < 12; z++) world.getBlockAt(8, y, z).setType(Material.AIR);
        for (int y = 0; y < height; y++) world.getBlockAt(8, 4 + y, 9).setType(m);
        p.teleport(new Location(world, 8.5, 4, 8.5, 0, 0));
        return p;
    }

    private Character athlete(PlayerMock p, int to) {
        Character c = plugin.character(p);
        c.brokenLegs = 0;
        c.points[Rules.skillIndex("Athletics")] += (int) Math.round(to - c.skill("Athletics"));
        while (Math.round(c.skill("Athletics")) > to) c.points[Rules.skillIndex("Athletics")]--;
        while (Math.round(c.skill("Athletics")) < to) c.points[Rules.skillIndex("Athletics")]++;
        return c;
    }

    @Test
    void aWallAFenceAndWhatIsNone() {
        PlayerMock p = at(3, Material.STONE);
        Climbing.Wall w = Climbing.wall(p);
        assertEquals(3, w.height());
        assertFalse(w.over());
        assertEquals(new Location(world, 8, 7, 9), w.to().toBlockLocation().setRotation(0, 0), "onto it");
        assertEquals(60, w.need());
        assertEquals(12, w.ap());
        world.getBlockAt(8, 7, 8).setType(Material.STONE);
        assertNull(Climbing.wall(p), "a ceiling over his head");
        assertNull(Climbing.wall(at(1, Material.STONE)), "a step is jumped");
        assertNull(Climbing.wall(at(0, Material.STONE)));
        w = Climbing.wall(at(40, Material.STONE));      // the 257th: "it should be possible to climb higher than 8/10 blocks, why restrict it?"
        assertEquals(40, w.height());
        assertEquals(800, w.need(), "his Athletics is all that holds him back");
        w = Climbing.wall(at(2, Material.OAK_FENCE));
        assertTrue(w.over());
        assertEquals(new Location(world, 8, 4, 10), w.to().toBlockLocation().setRotation(0, 0), "over it and down again");
        p = at(3, Material.STONE);
        p.setRotation(180, 0);
        assertNull(Climbing.wall(p), "only what is before him");
    }

    @Test
    void sureAtTheNeedBelowItARollThatMayThrowHimDown() {
        PlayerMock p = at(3, Material.STONE);
        Character c = athlete(p, 60);
        assertTrue(Climbing.up(p, c, Climbing.wall(p), PoisonTest.fail()).startsWith("Up"));
        assertEquals(7, p.getLocation().getBlockY());
        p = at(3, Material.STONE);
        c = athlete(p, 30);
        assertEquals("Athletics 30 of 60: a roll at 50 %", Climbing.odds(c, 60));
        assertTrue(Climbing.up(p, c, Climbing.wall(p), TryTest.at(51, 70)).startsWith("! your hands slip"));
        assertEquals(4, p.getLocation().getBlockY());
        String r = Climbing.up(p, c, Climbing.wall(p), TryTest.at(51, 71));
        assertTrue(r.startsWith("! you fall from the top"), r);
        assertTrue(r.contains("6 blocks"), "three blocks, headlong: " + r);
        c.brokenLegs = 1;
        assertEquals("not on that leg", Climbing.cannot(c));
    }

    /** The 257th: *"you could also restrict the rope by the throw distance (can be increased by strength and Athletics)"*. */
    @Test
    void aRopeGoesAsHighAsHeThrowsIt() {
        PlayerMock p = at(30, Material.STONE);
        Character c = athlete(p, 50);
        int arm = c.armStrength(c.attrs(false)[Rules.S], false);
        assertEquals(3 * arm + 10, Climbing.cast(c), "a throw's 3 blocks a point of Strength, one for 5 of Athletics");
        assertEquals(Climbing.cast(c) / 2, Climbing.high(c), "up half as high as far");
        p.getInventory().addItem(Items.make(Climbing.ROPE, 1));
        assertEquals(Climbing.Rope.NONE, Climbing.wall(p).rope(), "thirty blocks: nobody throws it there");
        assertEquals(600, Climbing.wall(p).need());
        at(Climbing.high(c), Material.STONE);
        assertEquals(Climbing.Rope.OWN, Climbing.wall(p).rope());
        at(Climbing.high(c) + 1, Material.STONE);
        assertEquals(Climbing.Rope.NONE, Climbing.wall(p).rope());
        int was = Climbing.high(c);
        athlete(p, 100);
        assertEquals(was + 5, Climbing.high(c));
    }

    /** The 256th (*"please, add it as a tool for climbing"*): a rope of his own, or let down by one of the party. */
    @Test
    void aRopeIsAQuarterOfTheWork() {
        PlayerMock p = at(8, Material.STONE);
        Character c = athlete(p, 40);
        assertEquals(160, Climbing.wall(p).need());
        p.getInventory().addItem(Items.make(Climbing.ROPE, 1));
        Climbing.Wall w = Climbing.wall(p);
        assertEquals(Climbing.Rope.OWN, w.rope());
        assertEquals(40, w.need());
        assertEquals(Climbing.HOOK_AP + 16, w.ap(), "thrown, then as fast as a ladder");
        assertTrue(Climbing.up(p, c, w, PoisonTest.fail()).startsWith("Up by the rope"));
        assertEquals(12, p.getLocation().getBlockY());
        assertTrue(Items.has(p, Climbing.ROPE), "it comes along");
        for (int y = 4; y < 14; y++) world.getBlockAt(8, y, 10).setType(Material.AIR);   // on the top of it, a drop to the south
        p.teleport(new Location(world, 8.5, 12, 9.5, 0, 0));
        w = Climbing.wall(p);
        assertTrue(w.down());
        assertEquals(8, w.height());
        PlayerMock q = at(9, Material.STONE);   // at the foot of a higher one, without a rope of his own; the first stands on top of it
        p.teleport(new Location(world, 8.5, 13, 9.5));
        w = Climbing.wall(q);
        assertEquals(Climbing.Rope.LET_DOWN, w.rope());
        assertEquals(18, w.ap(), "nothing to throw");
        plugin.character(p).dead = true;
        assertEquals(Climbing.Rope.NONE, Climbing.wall(q).rope());
        plugin.character(p).dead = false;
        p.getInventory().clear();
        assertEquals(180, Climbing.wall(q).need(), "with bare hands");
        assertEquals(1.1, Items.kg(Climbing.ROPE), 1e-9);
    }

    @Test
    void downADropAndTheFallOfWhoCannot() {
        PlayerMock p = at(0, Material.STONE);
        for (int y = 4; y < 10; y++) world.getBlockAt(8, y, 8).setType(y < 9 ? Material.STONE : Material.AIR);
        p.teleport(new Location(world, 8.5, 9, 8.5, 0, 0));
        Character c = athlete(p, 10);
        Climbing.Wall w = Climbing.wall(p);
        assertTrue(w.down());
        assertEquals(100, w.need(), "down with bare hands: as hard as up");
        p.getInventory().addItem(Items.make(Climbing.ROPE, 1));
        w = Climbing.wall(p);
        assertEquals(25, w.need(), "5 blocks");
        assertTrue(Climbing.up(p, c, w, TryTest.at(41, 64)).startsWith("! you hang over the edge"));
        assertEquals(9, p.getLocation().getBlockY());
        assertTrue(Climbing.up(p, c, w, TryTest.at(41, 65)).contains("on your back"));
        assertEquals(4, p.getLocation().getBlockY());
        world.getBlockAt(8, 4, 9).setType(Material.LAVA);
        p.teleport(new Location(world, 8.5, 9, 8.5, 0, 0));
        assertNull(Climbing.wall(p), "not into that");
    }

    @Test
    void aGeneHelpsAndClingingFeetNeedNoCheck() {
        PlayerMock p = at(5, Material.STONE);
        Character c = athlete(p, 0);
        c.add(new Character.Effect("spines", "gene", "gene:x", false, new int[7], new java.util.LinkedHashMap<>(java.util.Map.of("climb", 40.0)), 0, null, 100));
        assertEquals(c.skill("Athletics") + 40, Climbing.hand(c), 1e-9);
        c.add(new Character.Effect("feet", "gene", "gene:y", false, new int[7], new java.util.LinkedHashMap<>(java.util.Map.of("wall_climb", 1.0)), 0, null, 100));
        assertEquals("Up: 5 blocks.", Climbing.up(p, c, Climbing.wall(p), PoisonTest.fail()));
    }

    /** 4 AP a block, over as many turns as it takes; up a ladder 2 a block; beside them the walk's 0.5, 1 and 1.5. */
    @Test
    void itsPlaceAmongTheSteps() {
        assertTrue(Climbing.WALL_AP > Climbing.LADDER_AP && Climbing.LADDER_AP > Rules.STEP_AP[2], "slower than crawling");
        PlayerMock p = at(3, Material.STONE);
        Block b = world.getBlockAt(8, 4, 8);
        b.setType(Material.LADDER);
        assertEquals(2, Climbing.rungs(new Location(world, 8, 4, 8), new Location(world, 8, 5, 8)));
        assertEquals(0, Climbing.rungs(new Location(world, 8, 5, 8), new Location(world, 8, 4, 8)), "down costs nothing");
        b.setType(Material.AIR);
        assertEquals(0, Climbing.rungs(new Location(world, 8, 4, 8), new Location(world, 8, 5, 8)), "a jump, a stair");
        Character c = athlete(p, 60);
        assertTrue(plugin.battle.roundsOn(p, c) != null);
        Battle.State s = plugin.battle.state(p);
        s.ap = s.apAtAnchor = 10;
        assertTrue(Climbing.fight(plugin, p).startsWith("You climb: 2 AP more"));
        assertEquals(0, s.ap);
        assertEquals(4, p.getLocation().getBlockY(), "not up yet");
        s.ap = s.apAtAnchor = 10;
        assertTrue(Climbing.fight(plugin, p).startsWith("Up"));
        assertEquals(8, s.ap);
        assertEquals(7, p.getLocation().getBlockY());
        assertNull(s.climb);
    }
}
