package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.Material;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.block.BlockMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockbukkit.mockbukkit.world.Coordinate;
import org.mockbukkit.mockbukkit.world.WorldMock;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The plugin on a mock server (MockBukkit 4.116.3) with every page recorded instead of shown (Ui.recorder): a test opens a menu,
 * reads its lines and clicks its buttons as a player would (Marek 11-18: the logic tested outside, only the UX and UI in the game).
 */
@org.junit.jupiter.api.extension.ExtendWith(MockGame.Loud.class)
abstract class MockGame {
    /** What MockBukkit has not built is no reason to skip a test in silence (it did: two fights of 0.328.0 never ran): it fails, and the test or the code learns to do without. */
    static final class Loud implements org.junit.jupiter.api.extension.TestExecutionExceptionHandler {
        @Override public void handleTestExecutionException(org.junit.jupiter.api.extension.ExtensionContext x, Throwable t) throws Throwable {
            if (t instanceof org.mockbukkit.mockbukkit.exception.UnimplementedOperationException) throw new AssertionError("MockBukkit cannot do this, so the test never ran: " + t.getStackTrace()[0], t);
            throw t;
        }
    }

    /** MockBukkit leaves Block.isPassable unimplemented: a flat world (stone below y 4, air above) whose blocks answer it. */
    static final class FlatWorld extends WorldMock {
        final Map<Long, BlockMock> blocks = new HashMap<>();
        FlatWorld() { super(Material.STONE, 4); }

        @Override public BlockMock getBlockAt(int x, int y, int z) {
            long k = (((long) x & 0x3FFFFFF) << 38) | (((long) z & 0x3FFFFFF) << 12) | ((long) y & 0xFFF);
            return blocks.computeIfAbsent(k, q -> new BlockMock(y < 4 ? Material.STONE : Material.AIR, new Location(this, x, y, z)) {
                @Override public boolean isPassable() { return !getType().isSolid(); }   // grass, crops, ferns: walked through, as in the game
            });
        }
        @Override public BlockMock getBlockAt(Location l) { return getBlockAt(l.getBlockX(), l.getBlockY(), l.getBlockZ()); }
        @Override public BlockMock getBlockAt(Coordinate c) { return getBlockAt(c.x, c.y, c.z); }

        /** Blocks: steps of 0.05 along the ray to the first block that is not passable (the ground, or a wall a test puts up). */
        @Override public org.bukkit.util.RayTraceResult rayTraceBlocks(Location start, org.bukkit.util.Vector dir, double max,
                org.bukkit.FluidCollisionMode fluids, boolean ignorePassable) {
            org.bukkit.util.Vector d = dir.clone().normalize(), at = start.toVector();
            org.bukkit.block.BlockFace face = org.bukkit.block.BlockFace.UP;
            for (double t = 0; t <= max; t += 0.05) {
                org.bukkit.util.Vector q = at.clone().add(d.clone().multiply(t));
                BlockMock b = getBlockAt(q.getBlockX(), q.getBlockY(), q.getBlockZ());
                if (!b.isPassable()) return new org.bukkit.util.RayTraceResult(q, b, face);
            }
            return null;
        }
        @Override public org.bukkit.util.RayTraceResult rayTraceBlocks(Location start, org.bukkit.util.Vector dir, double max,
                org.bukkit.FluidCollisionMode fluids) { return rayTraceBlocks(start, dir, max, fluids, true); }
        @Override public org.bukkit.util.RayTraceResult rayTraceBlocks(Location start, org.bukkit.util.Vector dir, double max) {
            return rayTraceBlocks(start, dir, max, org.bukkit.FluidCollisionMode.NEVER, true);
        }

        /** Entities only (the flat world has no walls above the ground): Bukkit's own bounding-box maths. */
        @Override public org.bukkit.util.RayTraceResult rayTrace(Location start, org.bukkit.util.Vector dir, double max,
                org.bukkit.FluidCollisionMode fluids, boolean passable, double size, java.util.function.Predicate<? super org.bukkit.entity.Entity> filter) {
            org.bukkit.util.RayTraceResult best = null;
            double bestD = Double.MAX_VALUE;
            for (org.bukkit.entity.Entity e : getEntities()) {
                if (filter != null && !filter.test(e)) continue;
                org.bukkit.util.BoundingBox box;
                try { box = e.getBoundingBox(); }
                catch (org.mockbukkit.mockbukkit.exception.UnimplementedOperationException x) {   // a mob MockBukkit has no size for (the copper golem): a man's box
                    Location l = e.getLocation();
                    box = new org.bukkit.util.BoundingBox(l.getX() - 0.3, l.getY(), l.getZ() - 0.3, l.getX() + 0.3, l.getY() + 1.8, l.getZ() + 0.3);
                }
                org.bukkit.util.RayTraceResult r = box.clone().expand(size).rayTrace(start.toVector(), dir, max);
                if (r == null) continue;
                double d = r.getHitPosition().distanceSquared(start.toVector());
                if (d < bestD) { bestD = d; best = new org.bukkit.util.RayTraceResult(r.getHitPosition(), e, r.getHitBlockFace()); }
            }
            return best;
        }
    }

    ServerMock server;
    FalloutakPlugin plugin;
    FlatWorld world;
    /** Every page shown, in order. */
    final List<Ui.Page> pages = new ArrayList<>();

    @BeforeEach
    void up() {
        server = MockBukkit.mock();
        world = new FlatWorld();
        server.addWorld(world);
        plugin = MockBukkit.load(FalloutakPlugin.class);
        Weather.seed = 1;   // the server draws one by chance: a test has always the same weather
        Log.away = Log.home = Runnable::run;      // the game reads the log off its own thread
        Ui.recorder = pages::add;
        Calendar.origin = null;         // question 228: no date unless a test sets one, the season where it was
        Travel.season = 3;
        Tolls.dice = WorldMapTest.fixed(0.5);   // the 242nd: a toll of the middle whim, an hour a head
        Tolls.forget();
        Try.dice = TryTest.at(100, 1);  // 61: a try below its need fails, unless a test asks (TryTest)
        Appraisal.base = 0;             // 0.261.0: honest traders, unless a test sets it (AppraisalTest)
        WildGenes.alike = true;         // the 249th: every animal its kind's mean, unless a test asks (BeastGiftsTest)
        plugin.base.pools.clear();      // the data folder may outlive a test
        plugin.base.unlocked.clear();
        plugin.base.locked.clear();     // RULED 12-07 (3)
        plugin.base.chests.clear();
        plugin.base.save();
        Reputation.values.clear();      // TODO 53: static, and its file in the data folder too
        Reputation.ledger.clear();
        Reputation.save();
        Gang.firstMet = Gang.nextVisit = Integer.MIN_VALUE;   // 12-05: the monthly visit's days, static and saved too
        Gang.saveState();
    }

    @AfterEach
    void down() {
        Ui.recorder = null;
        Calendar.origin = null;
        Rails.mended.clear();           // TODO 82: the railway as nobody mended it
        Rails.lines = null;
        Vehicles.cleared.clear();
        Vehicles.sunk.clear();          // TODO 77: the Krtek's holes
        Overgrowth.clear();
        Burrow.heap.clear();
        Travel.season = 3;
        Sfx.recorder = null;
        Sfx.f2Loaded.clear();
        MockBukkit.unmock();
    }

    PlayerMock player() { return player(0.5, 0.5, true); }

    PlayerMock player(double x, double z, boolean op) {
        PlayerMock p = server.addPlayer();
        p.setOp(op);
        p.teleport(new Location(world, x, 4, z));
        return p;
    }

    /** The page shown last. */
    Ui.Page page() {
        assertFalse(pages.isEmpty(), "no page was shown");
        return pages.get(pages.size() - 1);
    }

    /** Clicks a button on the last page and returns the page that follows. */
    Ui.Page click(String label, Object... answers) {
        int n = pages.size();
        page().click(label, answers);
        assertTrue(pages.size() > n, "\"" + label + "\" opened no page");
        return page();
    }

    /** Clicks a button that may close the menu (no page follows). */
    void clickAndClose(String label, Object... answers) { page().click(label, answers); }

    /** What the player was told in the chat (and the queue emptied). */
    static String said(PlayerMock p) {
        StringBuilder sb = new StringBuilder();
        String s;
        while ((s = p.nextMessage()) != null) sb.append(s).append("\n");
        return sb.toString();
    }
}
