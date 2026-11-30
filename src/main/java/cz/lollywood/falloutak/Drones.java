package cz.lollywood.falloutak;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * TODO 28 (RULED rounds 2-4 and 11-29, `05d-MACHINES` §2): the drones in the fight. Marek 11-25: *"they should be controllable
 * characters with the mentioned dron weapons. They are technically (fast) flying robots - some could be AI controlled."*; 11-29: *"they
 * can be controlled by AI, in which case the controller is not needed and hence they can play in their own turn."* The accepted table's
 * six kinds are battle-map statblocks (`data/arena-foes.json`, "drone"): machines, each its own turn. Their turn is the enemies' turn
 * ({@code Raiders}); this class holds the pure parts: the statblock's drone part, the hover height and the straight flight.
 */
final class Drones {
    private Drones() {}

    /** A flyer's height over the ground under it [mine, EXAMPLE]: above a man's reach and his cover, low enough to see under trees. */
    static final double HOVER = 3;
    /** How far a recon drone keeps from the one it watches [mine, EXAMPLE]: inside its sight (Perception 10), out of a thrown net. */
    static final double STANDOFF = 10;
    /** A mortar's reach on a battle map [mine, EXAMPLE]: a 60 mm mortar reaches far past any map. */
    static final int MORTAR_RANGE = 60;
    /** A bomber drops from straight above: within this many blocks of him, measured flat [mine]. */
    static final double OVERHEAD = 1.0;

    /**
     * A drone's own part of its statblock: it flies (at {@link #HOVER}) or drives; the blocks it moves a turn (the table's); it dives
     * into its target and bursts (the FPV); the grenades it drops (the bomber); it spots for its side (the recon); its mortar's damage
     * and rounds (the tracked); the to-hit taken off a shot at someone behind it (the wheeled one's cover).
     */
    record Spec(boolean flying, int move, boolean dive, int bombs, boolean spotter, int[] mortar, int cover) {
        static Spec of(JsonObject o) {
            JsonArray m = o.has("mortar") ? o.getAsJsonArray("mortar") : null;
            return new Spec(o.has("flying") && o.get("flying").getAsBoolean(), o.has("move") ? o.get("move").getAsInt() : 0,
                    o.has("dive") && o.get("dive").getAsBoolean(), o.has("bombs") ? o.get("bombs").getAsInt() : 0,
                    o.has("spotter") && o.get("spotter").getAsBoolean(),
                    m == null ? null : new int[]{m.get(0).getAsInt(), m.get(1).getAsInt(), m.get(2).getAsInt()},
                    o.has("cover") ? o.get("cover").getAsInt() : 0);
        }
    }

    /**
     * A flight in a straight line from {@code from} toward {@code to}: a point each block of the way (the last one {@code to} itself when it
     * is within {@code move}), stopping before the first point that is not {@code free} (a block in the way: it does not fly through
     * walls) and after {@code move} blocks.
     */
    static List<Vector> flight(Vector from, Vector to, double move, Predicate<Vector> free) {
        List<Vector> out = new ArrayList<>();
        Vector d = to.clone().subtract(from);
        double len = d.length();
        if (len < 1e-9 || move <= 0) return out;
        d.multiply(1 / len);
        double go = Math.min(len, move);
        for (double k = 1; k <= Math.ceil(go - 1e-9); k++) {
            Vector v = from.clone().add(d.clone().multiply(Math.min(k, go)));
            if (!free.test(v)) break;
            out.add(v);
        }
        return out;
    }

    /** Where a flyer goes to be over a point: the point's ground height plus {@link #HOVER}. */
    static Vector over(Vector ground) { return ground.clone().add(new Vector(0, HOVER, 0)); }

    /** Straight above him, near enough to drop on him ({@link #OVERHEAD}, measured flat). */
    static boolean overhead(Vector drone, Vector him) { return Math.hypot(drone.getX() - him.getX(), drone.getZ() - him.getZ()) <= OVERHEAD + 1e-9; }
}
