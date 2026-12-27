package cz.lollywood.falloutak;

/**
 * Seeing and hearing in a fight (TODO 26, RULED 11-14 as Fallout 2's {@code isWithinPerception}, {@code combat_ai.cc}; RULED 11-28:
 * *"skill checks should not be rolls in Falloťák. So we need to change it in a way that it is harder to pass sneak check the more
 * visible/heard you are."* · light and facing for everyone: *"yes, sneaking should just increase the odds."* · *"I would like for 300
 * sneak to be able to do quite crazy things, but still not be completely invisible."*). Pure Java: the tests run it.
 * <ul>
 *   <li><b>his sight range</b> for a watcher = Perception × {@value #SEE} (F2) × where he stands in the watcher's view × the light at
 *   his spot (Jagged Alliance 2's two tables, {@code OppList.cc} {@code gbLookDistance}, {@code gbLightSighting}: behind the watcher
 *   none) × his size from that side (the root of the army's seen area, {@link Rules#exposure}: a detection range goes with the target's
 *   size, Johnson's criteria, 1958); seen within it with no block on the line between their eyes; a blinded watcher sees nothing;</li>
 *   <li><b>his hearing range</b> = Perception × {@value #HEAR} (F2, in a fight, through walls) × his posture's noise (JA2's
 *   {@code MovementNoise}: crouched one ninth quieter, crawling two); a gunshot is heard within Perception × 2 whatever he does;</li>
 *   <li><b>sneaking</b> (a mode he turns on, free) only shortens both: to two thirds with no skill (F2's failing Sneak), then half
 *   again every {@value #HALVING} points of Sneak, never to nothing (Sneak 100 ≈ F2's working Sneak, a quarter; 300 = 1/24: a block
 *   from a watcher of Perception 5 in full daylight, straight ahead); a sneaker who has neither moved nor attacked since his turn
 *   began makes no sound. No roll: he is perceived when he is within the range, i.e. his Sneak is under {@link #need}.</li>
 * </ul>
 * F2's "half the sight range" for {@code OBJECT_TRANS_GLASS} is the Stealth Boy's cloak ({@code item.cc} {@code stealthBoyTurnOn}), not
 * glass (the 11-14 table misread it): no such item here. [the halving, the still sneaker's silence and the gunshot mine, EXAMPLE]
 */
final class Senses {
    private Senses() { }

    /** The ranges: × Perception, blocks (one block = one of F2's hexes, one of JA2's tiles). */
    static final int SEE = 5, HEAR = 2;
    /** Sneaking halves the ranges again every this many points of Sneak. */
    static final double HALVING = 75;
    /** JA2's sight by where the other stands in the watcher's view, by the octant: straight, 45°, the side, behind-side, behind. */
    static final double[] FACING = {1, 0.857, 0.571, 0, 0};
    /** JA2's {@code gbLightSighting} (human): the sight range in % by its shade, 0 brightest, 3 daylight, 12 night, 15 darkest. */
    static final int[] LIGHT = {80, 86, 93, 100, 94, 88, 82, 76, 70, 64, 58, 51, 43, 30, 17, 9};
    /** JA2's movement noise against its maximum 9: standing, crouched (−1), prone crawling (−2). */
    static final double[] NOISE = {1, 8.0 / 9, 7.0 / 9};
    /** His sound since his turn began: none, a walk or a quiet attack, a gunshot, a shot through a suppressor. */
    static final int SILENT = 0, MOVED = 1, LOUD = 2, MUFFLED = 3;
    /** A suppressed shot is heard at a third of a gunshot's range (`05c` §5, the muzzle devices) [the third mine, EXAMPLE]. */
    static final double MUFFLED_REACH = 1.0 / 3;
    /** The 114th (Marek 12-18: *"They should be far from the gun"*): a gunshot is heard within its gun's own reach in blocks, JA2's
     *  {@code ubAttackVolume} in tiles (a pistol 60, an SMG 75, a rifle or a shotgun 80, a machine gun 82: `data/weapons.json`'s
     *  {@code heard}), the hearer's Perception − 5 added (JA2's {@code DecideHearing}, +0 to +5) [the Perception term mine]; this one
     *  when the gun is not known (JA2's quietest). */
    static final double GUNSHOT = 60;

    /** JA2's facing share for the other's bearing from the watcher's facing (degrees, 0 = straight ahead). */
    static double facing(double phi) { return FACING[(int) Math.min(4, Math.round(Math.abs(Rules.octant(phi)) / 45))]; }

    /** JA2's light share at a spot of Minecraft light 0-15: full light = JA2's daylight (shade 3), none = its darkest (15). */
    static double light(int mcLight) {
        int l = Math.max(0, Math.min(15, mcLight));
        return LIGHT[(int) Math.round(3 + (15 - l) * 0.8)] / 100.0;
    }

    /** A posture's size from a side against standing: the root of the army's seen area (Johnson's criteria). */
    static double size(int stance, double phiFromHim) { return Math.sqrt(Rules.exposure(stance, phiFromHim)); }

    /** How far one is perceived by a sense of this range: all of it, or a sneaker's share of it ({@code sneak} = his Sneak, null = not sneaking). */
    static double reach(double range, Double sneak) {
        return sneak == null ? range : range * 2.0 / 3 * Math.pow(2, -Math.max(0, sneak) / HALVING);
    }

    /** The Sneak that keeps him unperceived at {@code d} blocks inside a sense's range: 75 × log2(2 × range / (3 × d)); none beyond two thirds. */
    static double need(double d, double range) {
        if (range <= 0) return 0;
        if (d <= 1e-9) return Double.POSITIVE_INFINITY;
        return Math.max(0, HALVING * Math.log(2 * range / (3 * d)) / Math.log(2));
    }

    /** What a watcher meets in him: his sight and hearing ranges for that watcher, how far his gunshot carries in blocks (its gun's
     *  reach, {@link #GUNSHOT} unknown, a third through a suppressor, 0 none), his Sneak (null = not sneaking). */
    record Seen(double sight, double hear, double loud, Double sneak) {
        static Seen of(int perception, double phiFromWatcher, int mcLight, int stance, double phiFromHim, int sound, Double sneak) {
            return of(perception, phiFromWatcher, mcLight, stance, phiFromHim, sound, sneak, GUNSHOT);
        }

        /** The same with the shot's own reach (blocks, a suppressor's third already in it for LOUD; MUFFLED takes a third of it). */
        static Seen of(int perception, double phiFromWatcher, int mcLight, int stance, double phiFromHim, int sound, Double sneak, double reach) {
            int st = Math.max(0, Math.min(2, stance));
            double sight = perception * SEE * facing(phiFromWatcher) * light(mcLight) * size(st, phiFromHim);
            double hear = sneak != null && sound == SILENT ? 0 : perception * HEAR * NOISE[st];
            return new Seen(sight, hear, sound == LOUD ? reach : sound == MUFFLED ? reach * MUFFLED_REACH : 0, sneak);
        }
    }

    /**
     * THE GROUND'S TREMBLING (TODO 77, `09d` §1, round 7: the Krtek *"hunts by the ground's trembling (heavy steps, a cart, an engine
     * draw it; a sneaking party passes)"*; real moles sense the ground's vibration): a blind digger's third sense instead of sight, its
     * range Perception × {@value #TREMOR}, × the walker's posture ({@link #NOISE}) × his tread ({@link #TREAD}); nothing from one who
     * has not moved since his turn began, nor from a flyer; sneaking shortens it as it does the hearing ({@link #reach}) [the range,
     * the treads mine, EXAMPLE].
     */
    static final int TREMOR = 4;
    /** The tread by the armour's class (light, medium, heavy, super-heavy: `05b` §2), or a figure's by its mass ({@link #treadOf}). */
    static final double[] TREAD = {1, 1.25, 1.5, 2};

    /** A figure's tread class by its mass: a man's 0, from 150 kg 2 (a lifter, a big Krtek), from 500 kg 3 (the Trhač, a tracked robot). */
    static int treadOf(double massKg) { return massKg >= 500 ? 3 : massKg >= 150 ? 2 : 0; }

    /**
     * TODO 77 (*"a cart, an engine draw it"*): whoever rides trembles as what carries him, once it has moved: a cart or a beast as the
     * heaviest tread, a motor half as far again and even while it stands (its engine runs) [mine, EXAMPLE].
     */
    static final double ENGINE = 1.5;
    static double vehicle(int perception, boolean motor, boolean moved) {
        return motor || moved ? perception * TREMOR * TREAD[3] * (motor ? ENGINE : 1) : 0;
    }

    /** The trembling a walker makes for a watcher of this Perception (0: none). */
    static double tremor(int perception, int sound, int stance, int tread, boolean flying) {
        if (flying || sound == SILENT) return 0;
        return perception * TREMOR * NOISE[Math.max(0, Math.min(2, stance))] * TREAD[Math.max(0, Math.min(3, tread))];
    }

    /** A tremor-sensing watcher (no sight): heard as anyone, or felt within his trembling's reach. */
    static boolean feels(int perception, double d, Seen s, double tremor) {
        if (perceives(perception, true, d, false, s)) return true;
        return tremor > 0 && d <= reach(tremor, s.sneak()) + 1e-9;
    }

    /** The 114th: a shot of this reach (blocks) is heard at d by a hearer of this Perception (JA2's volume less the distance). */
    static boolean hearsShot(int perception, double d, double reach) { return reach > 0 && d <= reach + (perception - 5) + 1e-9; }

    /** F2's {@code isWithinPerception} on our ranges: seen (not blind, the line clear, within his sight reach) or heard. */
    static boolean perceives(int perception, boolean blind, double d, boolean clear, Seen s) {
        if (!blind && clear && s.sight() > 0 && d <= reach(s.sight(), s.sneak()) + 1e-9) return true;
        if (hearsShot(perception, d, s.loud())) return true;
        return s.hear() > 0 && d <= reach(s.hear(), s.sneak()) + 1e-9;
    }
}
