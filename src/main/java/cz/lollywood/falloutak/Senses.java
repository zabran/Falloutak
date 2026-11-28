package cz.lollywood.falloutak;

/**
 * Seeing and hearing in a fight (TODO 26, RULED 11-14 as Fallout 2's {@code isWithinPerception}, {@code combat_ai.cc}; the Sneak check
 * without a roll, Marek 11-28: *"skill checks should not be rolls in Falloťák. So we need to change it in a way that it is harder to pass
 * sneak check the more visible/heard you are."*). Pure Java: the tests run it.
 * <ul>
 *   <li><b>not sneaking</b> (F2): seen up to Perception × {@value #SEE} blocks by a watcher who faces him (F2's {@code _can_see}: the
 *   front three of the six hex directions, within 90° of where he faces) with no block on the line between their eyes, a blinded
 *   watcher none; heard up to Perception × {@value #HEAR} blocks all round, through walls;</li>
 *   <li><b>sneaking</b> (a mode he turns on, free): for each watcher and each sense his Sneak against how deep he is inside the range
 *   that sense has for him, 100 × (1 − distance / range), no roll; that range shrinks the less visible or audible he is:
 *   <b>sight</b> Perception × 5 × where he stands in the watcher's view × the light at his spot (Jagged Alliance 2's two tables,
 *   {@code OppList.cc} {@code gbLookDistance}, {@code gbLightSighting}) × his size from that side (the root of the army's seen area,
 *   {@link Rules#exposure}: a detection range goes with the target's size, Johnson's criteria, 1958); <b>hearing</b> none while he has
 *   neither moved nor attacked since his turn began, Perception × 2 × his posture's noise when he walked or attacked quietly (JA2's
 *   {@code MovementNoise}: crouched one ninth quieter, crawling two), and a gunshot is heard within Perception × 2 whatever his Sneak;
 *   F2's two cuts on each range: within a quarter of it always perceived (a block less over Sneak 120), beyond two thirds never.</li>
 * </ul>
 * F2's "half the sight range" for {@code OBJECT_TRANS_GLASS} is the Stealth Boy's cloak ({@code item.cc} {@code stealthBoyTurnOn}), not
 * glass (the 11-14 table misread it): no such item here. [the hearing's still sneaker and the gunshot mine, EXAMPLE]
 */
final class Senses {
    private Senses() { }

    /** The ranges: × Perception, blocks (one block = one of F2's hexes, one of JA2's tiles). */
    static final int SEE = 5, HEAR = 2;
    /** JA2's sight by where the other stands in the watcher's view, by the octant: straight, 45°, the side, behind-side, behind. */
    static final double[] FACING = {1, 0.857, 0.571, 0, 0};
    /** JA2's {@code gbLightSighting} (human): the sight range in % by its shade, 0 brightest, 3 daylight, 12 night, 15 darkest. */
    static final int[] LIGHT = {80, 86, 93, 100, 94, 88, 82, 76, 70, 64, 58, 51, 43, 30, 17, 9};
    /** JA2's movement noise against its maximum 9: standing, crouched (−1), prone crawling (−2). */
    static final double[] NOISE = {1, 8.0 / 9, 7.0 / 9};
    /** A sneaker's sound since his turn began: none, a walk or a quiet attack, a gunshot. */
    static final int SILENT = 0, MOVED = 1, LOUD = 2;

    /** F2's {@code _can_see}: the other is within 90° of where the watcher faces. */
    static boolean inFront(float watcherYaw, double wx, double wz, double ox, double oz) {
        return Math.abs(Rules.bearing(watcherYaw, wx, wz, ox, oz)) <= 90 + 1e-9;
    }

    /** JA2's facing share for the other's bearing from the watcher's facing (degrees, 0 = straight ahead). */
    static double facing(double phi) { return FACING[(int) Math.min(4, Math.round(Math.abs(Rules.octant(phi)) / 45))]; }

    /** JA2's light share at a spot of Minecraft light 0-15: full light = JA2's daylight (shade 3), none = its darkest (15). */
    static double light(int mcLight) {
        int l = Math.max(0, Math.min(15, mcLight));
        return LIGHT[(int) Math.round(3 + (15 - l) * 0.8)] / 100.0;
    }

    /** A posture's size from a side against standing: the root of the army's seen area (Johnson's criteria). */
    static double size(int stance, double phiFromHim) { return Math.sqrt(Rules.exposure(stance, phiFromHim)); }

    /**
     * A sneaker as one watcher meets him: his Sneak, his sight range for that watcher (Perception × 5 × the facing × the light × the
     * size) and his hearing range (0 silent; Perception × 2 × the posture's noise; {@code loud} = a gunshot: no check).
     */
    record Sneaker(double sneak, double sight, double hear, boolean loud) {
        static Sneaker of(int perception, double sneak, double phiFromWatcher, int mcLight, int stance, double phiFromHim, int sound) {
            double sight = perception * SEE * facing(phiFromWatcher) * light(mcLight) * size(stance, phiFromHim);
            double hear = sound == SILENT ? 0 : perception * HEAR * NOISE[Math.max(0, Math.min(2, stance))];
            return new Sneaker(sneak, sight, hear, sound == LOUD);
        }
    }

    /** One sense's check on a sneaker: within F2's best cut always, beyond its worst never, between when his Sneak falls short. */
    static boolean within(double d, double range, double sneak) {
        if (range <= 0) return false;
        double best = range / 4 - (sneak > 120 ? 1 : 0), worst = range * 2 / 3;
        if (d <= best + 1e-9) return true;
        if (d > worst + 1e-9) return false;
        return sneak < need(d, range);
    }

    /** The Sneak that passes the check at {@code d} blocks inside a range: 100 × (1 − d / range). */
    static double need(double d, double range) { return 100 * (1 - d / range); }

    /**
     * F2's {@code isWithinPerception}, with the sneak check: {@code s} = the sneaker as this watcher meets him, null when he does not
     * sneak. {@code front} and {@code clear}: the other in the watcher's front half, the line between their eyes free.
     */
    static boolean perceives(int perception, boolean blind, double d, boolean front, boolean clear, Sneaker s) {
        boolean canSee = !blind && front && clear;
        if (s == null) return canSee && d <= perception * SEE + 1e-9 || d <= perception * HEAR + 1e-9;
        if (canSee && within(d, s.sight(), s.sneak())) return true;
        if (s.loud()) return d <= perception * HEAR + 1e-9;
        return within(d, s.hear(), s.sneak());
    }
}
