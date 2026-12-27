package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;

import java.util.Locale;
import java.util.Set;

/**
 * TODO 77, THE ACID SLUG (Marek 11-22: *"yes, great idea, we will use it"*; its form the 231st, question 244): a slug the size of a horse, in the damp
 * and hot forests and cellars. It hardly hurts anybody and anybody walks away from it; its SLIME eats leather and rubber: the piece its
 * rasp touches (a statblock's {@code slime}, % of its condition a touch, armour or not), and the boots of whoever steps on its trail
 * ({@value #TREAD} % a block; bare feet {@value #BARE} HP). Metal, fabric and plates do not mind it. Its slime is an acid for the
 * laboratory (its statblock's part). The numbers [mine, EXAMPLE].
 */
final class Slime {
    static final double TREAD = 5;
    static final int BARE = 1;
    static final Material TRAIL = Material.RESIN_CLUMP;

    /** The sets of leather and rubber (whole); of every other suit the boots, unless they are steel. */
    static final Set<String> EATEN = Set.of("Leather Jacket", "Combat Leather Jacket", "Leather Armor", "Leather Armor Mk II", "Raider Armor", "Vandal Armor", "Hide armour",
            "Welding leathers", "Motocross pants", "Work boots", "Rubber boots", "Hiking boots", "Safety boots", "Motocross boots", "Army boots", "Gas mask", "Hazard suit");
    static final Set<String> STEEL_SHOD = Set.of("Power Armor", "Hardened Power Armor", "Advanced Power Armor", "Advanced Power Armor Mk II", "Forged plate harness");

    private Slime() {}

    static boolean eats(Character.Worn w) { return w != null && (EATEN.contains(w.set()) || w.slot().equals("Feet") && !STEEL_SHOD.contains(w.set())); }

    /** The slime on a worn piece: so many % of its condition gone; "" when nothing there minds it. */
    static String on(Character c, Character.Worn w, double pct) {
        if (!eats(w) || w.condition() <= 0 || pct <= 0) return "";
        double now = Math.max(0, w.condition() - pct);
        c.armour.put(w.slot(), w.at(now));
        return " The slime eats your " + w.set() + " (" + w.slot().toLowerCase(Locale.ROOT) + "): " + Math.round(w.condition()) + " → " + Math.round(now) + " %.";
    }

    /** Its rasp touched this part of him. */
    static String touch(Character c, Rules.Part part, double pct) { return on(c, c.armourAt(part), pct); }

    /** It crept over this block: its trail stays there for the fight (a clump on the arena's ground, the harm where it is). */
    static void creep(Battle.Fight f, Location l) {
        Block b = l.getBlock();
        f.slime.add(key(b.getX(), b.getY(), b.getZ()));
        if (l.getWorld() != null && Arena.WORLD.equals(l.getWorld().getName()) && b.getType() == Material.AIR && b.getRelative(BlockFace.DOWN).getType().isSolid())
            Battle.cosmetic(() -> {
                if (TRAIL.createBlockData() instanceof org.bukkit.block.data.MultipleFacing m) { m.setFace(BlockFace.DOWN, true); b.setBlockData(m, false); }
            });
        else Battle.cosmetic(() -> l.getWorld().spawnParticle(Particle.ITEM_SLIME, l, 6, 0.3, 0.05, 0.3, 0));
    }

    /** He steps where it crept: his boots, else his bare feet; "" when there is no slime or he does not mind it. */
    static String tread(Battle.Fight f, Character c, Block to) {
        if (f == null || c.dead || !f.slime.contains(key(to.getX(), to.getY(), to.getZ()))) return "";
        Character.Worn boots = c.armour.get("Feet");
        if (boots != null) return on(c, boots, TREAD).trim();
        if (c.hp <= BARE) return "";   // nobody dies of it
        c.hp -= BARE;
        return "The slug's slime burns your bare feet: " + BARE + " HP.";
    }

    static long key(int x, int y, int z) { return ((long) x & 0x3FFFFFF) << 38 | ((long) z & 0x3FFFFFF) << 12 | (long) y & 0xFFF; }
}
