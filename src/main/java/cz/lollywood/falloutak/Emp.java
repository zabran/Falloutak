package cz.lollywood.falloutak;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * EMP (TODO 27, `05b-ARMOUR` §2, RULED 11-18: Isolation): an EMP hits as Isolation, its power − the chest's Isolation DT, × (1 −
 * Isolation DR), and reaches inside; whatever is left switches the powered sets he wears off (a power armour = dead weight, a cooled
 * suit no longer cools) and his powered implants, until mended by Engineering; no HP. The source: the Pulse grenade (weapons round 2,
 * RULED: *"pulse (EMP) grenade and pistol against robots and drones"*, Tier IV R3), EMP 100-150 as Fallout 1 and 2's. Pure Java.
 * [which implants are passive, the heart's shielding and the mending's 25 a tier mine, EXAMPLE]
 */
final class Emp {
    private Emp() { }

    /** Fallout 1 and 2's Pulse grenade (pid 27): EMP 100-150. */
    static final int MIN = 100, MAX = 150;
    /** The implants with nothing powered in them: plates, weaves, lacing, studs, a magnet, a coloured iris. */
    static final Set<String> PASSIVE = Set.of("Subdermal Plating", "Dermal Weave", "Bone Lacing", "Subdermal Studs", "Fingertip Magnet", "Iris Implant");
    /** The hardened medical implants (TODO 39, RULED 11-29: *"They should be hardened, but still possible to switch off with enough EMP damage."*). */
    static final Set<String> SHIELDED = Set.of("Artificial Heart", "Defibrillator");
    /** What switches a powered thing off: the strong current of 03b §3c (an EMP's or an Electrical hit's, through the armour; RULED 11-29: *"only from 10 that gets through - yes"*). */
    static final int POWER_OFF = Rules.ELECTRIC_HAZARD;
    /** What switches a hardened one off: the pulse grenade's middle on a bare chest [EXAMPLE]. */
    static final int HARDENED = 125;
    /** The Engineering a mend needs: 25 a tier (the refit's own steps, 05b §9.5) [EXAMPLE]. */
    static final int MEND_PER_TIER = 25;

    /** What gets through: max(0, power − DT) × (1 − DR), rounded. */
    static int passes(int power, int dt, double dr) { return (int) Math.round(Math.max(0, power - dt) * (1 - dr)); }

    static String base(String effectName) { return effectName.replaceAll(" · Tier.*", ""); }

    /** An implant an EMP of {@code left} (through the armour) switches off: a powered one at {@link #POWER_OFF}, a hardened one at {@link #HARDENED}. */
    static boolean off(Character.Effect e, int left) {
        String b = base(e.name());
        return !PASSIVE.contains(b) && left >= (SHIELDED.contains(b) ? HARDENED : POWER_OFF);
    }

    /** The tier in an effect's name ("… · Tier III"), 1 if none. */
    static int tier(String name) {
        int i = name.indexOf(" · Tier ");
        if (i < 0) return 1;
        String r = name.substring(i + 8).trim().split(" ")[0];
        return switch (r) { case "IV" -> 4; case "III" -> 3; case "II" -> 2; default -> 1; };
    }

    // ------------------------------------------------------------------ robots (TODO 28)
    /** What switches a robot's hit part off (RULED 11-29: *"they should not be shocked and instead have EMP effect in the hit part -
     *  just like implants"*): the strong current's {@link #POWER_OFF}, as on an implant. */
    static final int ROBOT_PART = POWER_OFF;
    /** What stops its CPU and power (*"With the most critical systems (CPU, power) hardened a bit to not be taken out easily"*) [EXAMPLE]. */
    static final int ROBOT_CORE = 40;

    /**
     * What passed a robot's Isolation switches the hit part's system off (TODO 28, `05d-MACHINES`, RULED 11-29): the head and the eyes
     * = its sensors (blind), the right arm = its gun (a robot with none: its melee), the left arm = its melee, a leg = what moves it;
     * the torso and the groin = its CPU and power, only from {@link #ROBOT_CORE}: it stops, out of the fight, whole. The parts it
     * switched off (none: empty).
     */
    static List<String> robotOff(Battle.Target t, Rules.Part part, int left) {
        List<String> off = new ArrayList<>();
        if (!t.machine || t.dead || t.stopped || left < ROBOT_PART) return off;
        switch (part) {
            case EYES, HEAD -> { if (!t.blind) { t.blind = true; off.add("its sensors (blind)"); } }
            case RIGHT_ARM -> {
                if (t.shooter && !t.gunOff) {
                    t.gunOff = true;
                    off.add("its gun (the " + t.gun.name + ")" + (t.meleeOff || t.maxDmg <= 0 ? "" : ": it fights on with its " + t.attack));
                } else if (!t.shooter && !t.meleeOff) { t.meleeOff = true; off.add("its " + t.attack); }
            }
            case LEFT_ARM -> { if (!t.meleeOff && t.maxDmg > 0) { t.meleeOff = true; off.add("its " + t.attack); } }
            case LEFT_LEG, RIGHT_LEG, LEFT_FOOT, RIGHT_FOOT -> { if (!t.legsOff && !t.fixed) { t.legsOff = true; off.add(t.flying() ? "its rotors" : "what moves it (it cannot move)"); } }
            default -> { if (left >= ROBOT_CORE) { t.stopped = true; off.add("its CPU and power: IT STOPS (out of the fight, whole)"); } }
        }
        if (t.drone != null && t.drone.flying() && !t.dead && (t.legsOff || t.stopped)) {   // TODO 28 [mine]: what keeps a flyer up is off
            t.dead = true;
            t.hp = 0;
            off.add("IT FALLS AND SMASHES");
        }
        return off;
    }

    /** An Electrical hit on a robot (it acts as an EMP, RULED 11-29, *"not removing HP twice for robots, but disabling in the same
     *  way"*): the hit part's system; the news ("" when nothing went off). */
    static String robotHit(Battle.Target t, Rules.Part part, int left) {
        List<String> off = robotOff(t, part, left);
        return off.isEmpty() ? "" : " The current (" + left + " through its Isolation) switches off " + String.join(", ", off) + ".";
    }

    /** What an EMP of {@code power} leaves through a robot's Isolation (its DR may be negative: no clothes, bare circuits). */
    static int robotLeft(Battle.Target t, int power) { return passes(power, t.isoDt, t.isoDr); }

    /**
     * The pulse grenade's burst on a robot (RULED 11-29: *"a pulse grenade's burst reaches every part"*): what passed its Isolation
     * takes that many HP (the caller's) and every part's system at once. The news.
     */
    static String robotPulse(Battle.Target t, int power) {
        int left = robotLeft(t, power);
        String head = "EMP " + power + " − its Isolation DT " + t.isoDt + ", × (1 − DR " + Math.round(t.isoDr * 100) + " %) = " + left + " HP";
        List<String> off = new ArrayList<>();
        for (Rules.Part p : new Rules.Part[]{Rules.Part.HEAD, Rules.Part.RIGHT_ARM, Rules.Part.LEFT_ARM, Rules.Part.LEFT_LEG, Rules.Part.TORSO})
            off.addAll(robotOff(t, p, left));
        return head + (off.isEmpty() ? "" : "; OFF: " + String.join(", ", off));
    }

    /** The EMP on a character: the news. */
    static String hit(Character c, int power) { return hit(c, power, new Random()); }

    static String hit(Character c, int power, Random rnd) {
        int dt = c.dtAt(Rules.Part.TORSO, "Isolation");
        double dr = c.drAt(Rules.Part.TORSO, "Isolation");
        int left = passes(power, dt, dr);
        String head = "EMP " + power + " − Isolation DT " + dt + ", × (1 − DR " + Math.round(dr * 100) + " %) = " + left;
        if (left < POWER_OFF) return head + ": kept out" + (left > 0 ? " (under " + POWER_OFF + ")" : "");
        String r = surge(c, left, rnd);
        return head + (r.isEmpty() ? ": nothing powered on him" : r);
    }

    /**
     * What got through switches things off (TODO 27; TODO 40, RULED 11-29: *"the electrical damage should act as EMP"*: an Electrical
     * hit's or hazard's current that passed its armour too): at {@link #POWER_OFF} the powered sets and implants, at {@link #HARDENED}
     * the hardened ones as well; the Artificial Heart's pump then stops (clinical death until it is restarted), the Defibrillator
     * gives no shock. The news, "" when nothing went off.
     */
    static String surge(Character c, int left, Random rnd) {
        if (left < POWER_OFF) return "";
        List<String> off = new ArrayList<>();
        for (Data.Armour a : c.poweredSets()) { c.armourOff.add(a.name()); off.add("the " + a.name() + (a.powerArmour() ? " (dead weight)" : " (no cooling)")); }
        boolean pump = false;
        for (Character.Effect e : new ArrayList<>(c.implants())) {
            if (!off(e, left)) continue;
            out(c, e);
            String b = base(e.name());
            off.add(b + (SHIELDED.contains(b) ? " (hardened, but " + left + " ≥ " + HARDENED + ")" : ""));
            if (e.other().getOrDefault("pump", 0.0) > 0) pump = true;
        }
        if (off.isEmpty()) return "";
        String r = ": OFF until mended (Engineering): " + String.join(", ", off);
        if (pump) r += "; " + c.stopHeart("the Artificial Heart switched off (an EMP)", false, rnd);
        return r;
    }

    /** This one goes off until mended. */
    static Character.Effect out(Character c, Character.Effect e) { c.effects.remove(e); c.implantsOff.add(e); return e; }

    /** The pump an EMP stopped, or null. */
    static Character.Effect pumpOff(Character c) {
        for (Character.Effect e : c.implantsOff) if (e.other().getOrDefault("pump", 0.0) > 0) return e;
        return null;
    }

    /**
     * Restarting a stopped Artificial Heart (TODO 39): Engineering against the mend's need ({@link #need}, 25 a tier), a critical
     * action ({@link Rules#criticalChance}: below the need a roll); it beats again at once, the revival's brain price for the minutes.
     * The news, "! …" when it failed.
     */
    static String restart(Character t, double engineering, Random rnd) {
        Character.Effect e = pumpOff(t);
        if (e == null || !t.inArrest()) return "! no stopped pump";
        int n = need(tier(e.name()));
        double ch = Rules.criticalChance(engineering, n);
        boolean sure = Rules.sure(ch);
        int d = sure ? 0 : 1 + rnd.nextInt(100);
        String head = "The " + base(e.name()) + " restarted by Engineering " + Math.round(engineering) + " against " + n + (sure ? ", sure (no roll)" : ": a roll at "
                + Math.round(ch) + " %, rolled " + d);
        if (!sure && !Feats.passes(t, d, ch)) return "! " + head + ": it does not start; one try a game minute";
        t.implantsOff.remove(e);
        t.effects.add(e);
        return head + ": it pumps again" + t.reviveWithPrice() + ".";
    }

    static boolean anyOff(Character c) { return !c.armourOff.isEmpty() || !c.implantsOff.isEmpty(); }

    /** The Engineering mending this needs. */
    static int need(int tier) { return MEND_PER_TIER * Math.max(1, tier); }

    /** Mends what the EMP switched off, an hour: what his Engineering reaches for sure, the rest each a roll ({@link Try}); the news, "! …" if nothing. */
    static String mend(Character c, double engineering, Random rnd) {
        List<String> done = new ArrayList<>(), not = new ArrayList<>();
        for (String set : new ArrayList<>(c.armourOff)) {
            Data.Armour a = Data.ARMOUR.get(set);
            int n = need(a == null ? 4 : a.tier());
            Try.Roll r = Try.at(c, engineering, n, rnd);
            if (r.ok()) { c.armourOff.remove(set); done.add("the " + set); } else not.add("the " + set + r.text("Engineering"));
        }
        for (Character.Effect e : new ArrayList<>(c.implantsOff)) {
            if (c.implantsStarved.contains(e.name())) { not.add(base(e.name()) + " (no power: feed it)"); continue; }   // TODO 52: {@link Flaws}
            int n = need(tier(e.name()));
            Try.Roll r = Try.at(c, engineering, n, rnd);
            if (r.ok()) { c.implantsOff.remove(e); c.effects.add(e); done.add(base(e.name())); } else not.add(base(e.name()) + r.text("Engineering"));
        }
        if (done.isEmpty()) return "! an hour, and none of it works: " + String.join(", ", not);
        return "Mended (an hour, Engineering " + Math.round(engineering) + "): " + String.join(", ", done) + (not.isEmpty() ? "" : "; still off: " + String.join(", ", not));
    }

    /** The sidebar's line, or null. */
    static String line(Character c) {
        if (!anyOff(c)) return null;
        List<String> l = new ArrayList<>(c.armourOff);
        for (Character.Effect e : c.implantsOff) l.add(base(e.name()) + (c.implantsStarved.contains(e.name()) ? " (no power)" : ""));
        return "EMP: off until mended: " + String.join(", ", l);
    }
}
