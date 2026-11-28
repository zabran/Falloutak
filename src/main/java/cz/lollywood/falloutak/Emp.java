package cz.lollywood.falloutak;

import java.util.ArrayList;
import java.util.List;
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
    /** Medical implants taken as hardened (a pump or a defibrillator switched off would stop the heart) [mine: OPEN 12]. */
    static final Set<String> SHIELDED = Set.of("Artificial Heart", "Defibrillator");
    /** The Engineering a mend needs: 25 a tier (the refit's own steps, 05b §9.5) [EXAMPLE]. */
    static final int MEND_PER_TIER = 25;

    /** What gets through: max(0, power − DT) × (1 − DR), rounded. */
    static int passes(int power, int dt, double dr) { return (int) Math.round(Math.max(0, power - dt) * (1 - dr)); }

    static String base(String effectName) { return effectName.replaceAll(" · Tier.*", ""); }

    /** An implant an EMP switches off. */
    static boolean powered(Character.Effect e) { String b = base(e.name()); return !PASSIVE.contains(b) && !SHIELDED.contains(b); }

    /** The tier in an effect's name ("… · Tier III"), 1 if none. */
    static int tier(String name) {
        int i = name.indexOf(" · Tier ");
        if (i < 0) return 1;
        String r = name.substring(i + 8).trim().split(" ")[0];
        return switch (r) { case "IV" -> 4; case "III" -> 3; case "II" -> 2; default -> 1; };
    }

    /** The EMP on a character: the news. */
    static String hit(Character c, int power) {
        int dt = c.dtAt(Rules.Part.TORSO, "Isolation");
        double dr = c.drAt(Rules.Part.TORSO, "Isolation");
        int left = passes(power, dt, dr);
        String head = "EMP " + power + " − Isolation DT " + dt + ", × (1 − DR " + Math.round(dr * 100) + " %) = " + left;
        if (left <= 0) return head + ": kept out";
        List<String> off = new ArrayList<>();
        for (Data.Armour a : c.poweredSets()) { c.armourOff.add(a.name()); off.add("the " + a.name() + (a.powerArmour() ? " (dead weight)" : " (no cooling)")); }
        for (Character.Effect e : new ArrayList<>(c.implants())) {
            if (!powered(e)) continue;
            c.effects.remove(e);
            c.implantsOff.add(e);
            off.add(base(e.name()));
        }
        return head + (off.isEmpty() ? ": nothing powered on him" : ": OFF until mended (Engineering): " + String.join(", ", off));
    }

    static boolean anyOff(Character c) { return !c.armourOff.isEmpty() || !c.implantsOff.isEmpty(); }

    /** The Engineering mending this needs. */
    static int need(int tier) { return MEND_PER_TIER * Math.max(1, tier); }

    /** Mends what the EMP switched off that his Engineering reaches (a check, no roll): the news, "! …" if nothing. */
    static String mend(Character c, double engineering) {
        List<String> done = new ArrayList<>(), not = new ArrayList<>();
        for (String set : new ArrayList<>(c.armourOff)) {
            Data.Armour a = Data.ARMOUR.get(set);
            int n = need(a == null ? 4 : a.tier());
            if (engineering >= n) { c.armourOff.remove(set); done.add("the " + set); } else not.add("the " + set + " (Engineering " + n + ")");
        }
        for (Character.Effect e : new ArrayList<>(c.implantsOff)) {
            int n = need(tier(e.name()));
            if (engineering >= n) { c.implantsOff.remove(e); c.effects.add(e); done.add(base(e.name())); } else not.add(base(e.name()) + " (Engineering " + n + ")");
        }
        if (done.isEmpty()) return "! your Engineering " + Math.round(engineering) + " mends none of it: " + String.join(", ", not);
        return "Mended (an hour, Engineering " + Math.round(engineering) + "): " + String.join(", ", done) + (not.isEmpty() ? "" : "; still off: " + String.join(", ", not));
    }

    /** The sidebar's line, or null. */
    static String line(Character c) {
        if (!anyOff(c)) return null;
        List<String> l = new ArrayList<>(c.armourOff);
        for (Character.Effect e : c.implantsOff) l.add(base(e.name()));
        return "EMP: off until mended: " + String.join(", ", l);
    }
}
