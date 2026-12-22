package cz.lollywood.falloutak;

import java.util.List;

/**
 * DISGUISES (the 170th: *"we also need the mechanism where people can pretend they are from that faction and have bonus from wearing
 * their clothes/armor. Spoke has achievements that give him bonus with it."*; Lore `06b` §8b). A character in a faction's clothes passes
 * as one of them: each observer who checks sees through it on d100 ≤ his eyes (10 × Perception, an average 50) + 30 where everyone
 * knows everyone (a faction of 150 or fewer) + 10 for another species + 25 suspicious (caught within a week) − the disguised's spycraft
 * ((Sneak + Rhetorics) ÷ 2) ÷ 2 − 25 × his outfit's share, at least 5 %; without their clothes on his chest he cannot pass at all.
 * The d20 SRD's Disguise read at 5 % a point [G] (opposed by Spot; minor details only +5, another race −2, friends or associates +6;
 * a check on meeting and each hour after; once caught, more suspicious); New Vegas's faction armour (the rank and file fooled, its
 * "sniffers" not [G, community reports]); the trap's spot formula's shape (10 × Perception against half a skill, 05d); the floor mine.
 * Pure Java: the tests run it.
 */
final class Disguise {
    private Disguise() {}

    static final double EYES = 50, KNOWN = 30, OTHER_SPECIES = 10, SUSPICIOUS = 25, OUTFIT = 25, FLOOR = 5, COAT = 15, PRIEST = 15;
    static final int SUSPICIOUS_DAYS = 7, SMALL = 150;
    /** What he passes as: one of them, or a part (Spoke's *Passes for a Priest*: a priest, a doctor, an official). */
    static final List<String> ROLES = List.of("one of them", "a priest", "a doctor", "an official");

    /** His outfit's share: the pieces he declared theirs among those he wears (of the four slots); 0 unless his chest is theirs. */
    static double outfit(Character c) {
        if (c == null || c.disguise.isEmpty() || !c.disguiseSlots.contains("Chest") || !c.armour.containsKey("Chest")) return 0;
        int n = 0;
        for (String s : Character.ARMOUR_SLOTS) if (c.disguiseSlots.contains(s) && c.armour.containsKey(s)) n++;
        return n / (double) Character.ARMOUR_SLOTS.size();
    }

    /** His spycraft for a disguise: (Sneak + Rhetorics) ÷ 2, + 15 by *The Lieutenant's Coat* (both +15) and + 7.5 by *Passes for a
     *  Priest* (Rhetorics +15) as a part, each unless he switched it on already (then his skills hold it). */
    static double spycraft(Character c) {
        double s = (c.skill("Sneak") + c.skill("Rhetorics")) / 2;
        Achievements.Fx coat = fx(c, "The Lieutenant's Coat"), priest = fx(c, "Passes for a Priest");
        if (coat != null && !Achievements.isOn(c, coat)) s += COAT;
        if (priest != null && !c.disguiseRole.isEmpty() && !c.disguiseRole.equals(ROLES.get(0)) && !Achievements.isOn(c, priest)) s += PRIEST / 2;
        return s;
    }

    private static Achievements.Fx fx(Character c, String name) {
        for (Achievements.Fx f : Achievements.of(c)) if (f.name().equals(name)) return f;
        return null;
    }

    /** One observer's chance to see through it (0 … 1). */
    static double seenThrough(double eyes, double spycraft, double outfit, boolean known, boolean otherSpecies, boolean suspicious) {
        if (outfit <= 0) return 1;
        double p = eyes + (known ? KNOWN : 0) + (otherSpecies ? OTHER_SPECIES : 0) + (suspicious ? SUSPICIOUS : 0) - spycraft / 2 - OUTFIT * outfit;
        return Math.max(FLOOR, Math.min(100, p)) / 100;
    }

    /** His chance against an average observer of the faction he passes as, today. */
    static double chance(Character c, int day, boolean known) {
        return seenThrough(EYES, spycraft(c), outfit(c), known, false, suspicious(c, c.disguise, day));
    }

    static boolean suspicious(Character c, String faction, int day) { return c.seenThrough.getOrDefault(faction, Integer.MIN_VALUE) >= day; }

    /** Seen through: they are suspicious of him a week (the d20 SRD: once a disguise is known, they are more suspicious). */
    static void caught(Character c, String faction, int day) { c.seenThrough.put(faction, day + SUSPICIOUS_DAYS); }
}
