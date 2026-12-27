package cz.lollywood.falloutak;

import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * TODO 77, THE MUSHROOM CLOUD (Marek 11-22: *"great idea, why not"*; its form the 231st, question 244): beds of big puffballs in the forests where
 * the fallout lay (light ground and worse, more on the worse). Whoever comes beside one, whoever shoots it, a blast near it: it BURSTS,
 * and its spores hang {@value #REACH} blocks round for {@value #ROUNDS} rounds. Breathed, they are the dream frog's fumes ({@link Dream}): the
 * fear, left and right swapped; a mask with a gas filter or a held breath keeps them out. An animal or a man of theirs caught in the
 * burst runs. Picked whole and dried on a forage they are a dose of Dream ({@code Forage}: Survival {@value #DRY_NEED}), and the mushroom
 * pickers sell it near their hills ({@link #forSale}). The numbers [mine, EXAMPLE].
 */
final class Spores {
    static final Material PUFF = Material.MUSHROOM_STEM;
    static final int REACH = 3, ROUNDS = 5, DRY_NEED = 60;
    /** A forager's doses an hour where the whole ground is their kind; the share of the pickers' meetings with a dose to sell. */
    static final double DRY_HOUR = 0.08, SALE = 0.4;
    static final List<String> PICKERS = List.of("Javořice", "Křemešník");

    private Spores() {}

    /** A burst's cloud: where, and the last round it hangs there. */
    record Cloud(Location at, int until) {}

    // ------------------------------------------------------------------ the battle map
    /** The beds on a built forest map, their own draw (nothing else moves); none where somebody will stand, nor beside it. */
    static void grow(World w, Arena.Layout lay, long seed, int ground) {
        if (ground < 1 || !lay.terrain().equals("forest")) return;
        Random r = new Random(seed ^ 0x5B0BE5L);
        Set<Long> stand = new java.util.HashSet<>();
        for (List<Arena.Spot> l : List.of(lay.cover(), lay.open(), lay.far(), lay.ring()))
            for (Arena.Spot s : l) for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) stand.add(Slime.key(s.x() + a, 0, s.z() + b));
        int beds = (int) Math.round(lay.size() * lay.size() / (64.0 * 64) * ground * 1.5);
        for (int n = 0; n < beds; n++) {
            int x = lay.x0() + 4 + r.nextInt(lay.size() - 8), z = lay.z0() + 4 + r.nextInt(lay.size() - 8);
            for (int k = 2 + r.nextInt(3); k > 0; k--) {
                int bx = x + r.nextInt(5) - 2, bz = z + r.nextInt(5) - 2;
                Block b = w.getBlockAt(bx, Arena.Y, bz);
                if (stand.contains(Slime.key(bx, 0, bz)) || b.getType() != Material.AIR || !w.getBlockAt(bx, Arena.Y - 1, bz).getType().isSolid()) continue;
                b.setType(PUFF, false);
            }
        }
    }

    /** The puffballs beside this place (a block to any side, at the feet or the head). */
    static List<Block> beside(Block at) {
        List<Block> l = new ArrayList<>();
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) for (int y = 0; y <= 1; y++) { Block b = at.getRelative(x, y, z); if (b.getType() == PUFF) l.add(b); }
        return l;
    }

    /** Somebody came beside them: they burst. */
    static void step(Battle b, Battle.Fight f, Block at, String who) {
        if (f == null || f.over || f.field == null) return;
        List<Block> l = beside(at);
        if (!l.isEmpty()) burst(b, f, l, who + " brushes a puffball: it bursts");
    }

    /** A blast within its radius of them. */
    static void blast(Battle b, Battle.Fight f, Location boom, int radius) {
        if (f == null || f.over || f.field == null) return;
        List<Block> l = new ArrayList<>();
        int r = radius + 1;
        for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) for (int y = -1; y <= 2; y++) { Block k = boom.getBlock().getRelative(x, y, z); if (k.getType() == PUFF) l.add(k); }
        if (!l.isEmpty()) burst(b, f, l, "The blast tears the puffballs open");
    }

    /** Burst: gone, the cloud over the place, and whoever of theirs breathes there runs. */
    static void burst(Battle b, Battle.Fight f, List<Block> puffs, String how) {
        int ran = 0;
        for (Block k : puffs) {
            k.setType(Material.AIR, false);
            Location at = k.getLocation().add(0.5, 0.5, 0.5);
            f.spores.add(new Cloud(at, f.round + ROUNDS));
            Sfx.at(at, "gas.release");
            ran += frighten(f, at);
        }
        b.tell(f, how + ": its spores hang " + REACH + " blocks round for " + ROUNDS + " rounds. Hold your breath or keep out" + (ran > 0 ? "; " + ran + " of " + f.them.replace("the ", "") + " run from what is not there." : "."), NamedTextColor.LIGHT_PURPLE);
    }

    /** Every living figure of theirs in reach that breathes: the fear. */
    static int frighten(Battle.Fight f, Location at) {
        int n = 0;
        for (Map.Entry<UUID, Battle.Target> t : f.targets.entrySet()) {
            Battle.Target x = t.getValue();
            Entity e = org.bukkit.Bukkit.getEntity(t.getKey());
            if (x.ally || x.dead || x.machine || x.flees || x.escaped || x.slime > 0 || !(e instanceof LivingEntity) || e.getWorld() != at.getWorld() || e.getLocation().distance(at) > REACH) continue;
            x.flees = true;
            n++;
        }
        return n;
    }

    /** Spores hang where he stands now. */
    static boolean near(Battle.Fight f, Location l) {
        for (Cloud c : f.spores) if (c.until() >= f.round && c.at().getWorld() == l.getWorld() && c.at().distance(l) <= REACH + 0.5) return true;
        return false;
    }

    /** Each second: the clouds to see. */
    static void draw(Battle.Fight f) {
        f.spores.removeIf(c -> c.until() < f.round);
        for (Cloud c : f.spores) Battle.cosmetic(() -> c.at().getWorld().spawnParticle(Particle.WHITE_ASH, c.at(), 60, REACH * 0.6, 1, REACH * 0.6, 0));
    }

    /** The puffball in his crosshair, null when there is none: what a shot at nobody hits. */
    static Block aimed(Player p, double range) {
        org.bukkit.util.RayTraceResult r = Battle.orElse(() -> p.rayTraceBlocks(range, org.bukkit.FluidCollisionMode.NEVER), () -> null);
        return r != null && r.getHitBlock() != null && r.getHitBlock().getType() == PUFF ? r.getHitBlock() : null;
    }

    // ------------------------------------------------------------------ the world map
    /** How much of the land round a sector is their forest: the hot ground's share of it. */
    static double land(WorldMap m, int i, int j) {
        return Math.min(1, Forage.LAND_K * m.around(i, j, (a, b) -> m.inside(a, b) && m.groundAt(a, b) >= 1 ? m.hab("forest", a, b) : 0));
    }

    /** The party stands within a pickers' seat's reach. */
    static boolean pickersNear(WorldMap m, double i, double j) {
        if (m == null || Double.isNaN(i)) return false;
        for (String s : PICKERS) { WorldMap.Place q = m.place(s); if (q != null && m.km(i, j, q.i() + 0.5, q.j() + 0.5) <= Barter.SOURCE_KM) return true; }
        return false;
    }

    /** What the traders near the pickers' hills have of it: a dose or two of Dream now and then. */
    static int forSale(WorldMap m, double i, double j, Random rnd) { return pickersNear(m, i, j) && rnd.nextDouble() < SALE ? 1 + rnd.nextInt(2) : 0; }
}
