package cz.lollywood.falloutak;

import java.util.List;
import java.util.Map;

/**
 * DISGUISES (the 170th: *"we also need the mechanism where people can pretend they are from that faction and have bonus from wearing
 * their clothes/armor. Spoke has achievements that give him bonus with it."*; Lore `06b` §8b).
 * <p>
 * WHOSE pieces (the 171st: *"factions have a few faction-specific pieces of armor (and rest have these marks). These should pass as the
 * disguise automatically. There should be no need to set it up"*): a piece is a faction's when it bears its MARK (its people's trim,
 * {@link WorldMap.Look#mark}, kept on every piece a search takes from them) or is one of its OWN sets ({@link WorldMap.Look#own}). A
 * character passes as the faction whose piece is on his chest, with its share of his four slots; nothing to set up.
 * <p>
 * THE CHECK (the 171st: *"We generally do not use rolls, we use checks, unless the skill is too low."*; 02 §3: sure at the need, below
 * it a roll at score ÷ need): his score = his spycraft ({@link Rules#SPYCRAFT}) + 50 × his outfit's share against a watcher's need =
 * 20 × his Perception (an average watcher 100) + 60 where everyone knows everyone (a faction of 150 or fewer) + 20 for another species
 * + 50 suspicious (caught within a week) (the 171st: *"agreed all 3"*). The d20 SRD's Disguise against Spot at 5 % a point [G] (minor
 * details only +5, another race −2, friends +6; once caught, more suspicious), doubled into a skill's scale so the old opposed roll's
 * zero is the need; New Vegas's faction armour [G]; the trap's spot formula's shape (10 × Perception against half a skill, 05d).
 * Pure Java: the tests run it.
 */
final class Disguise {
    private Disguise() {}

    static final double A_POINT = 20, KNOWN = 60, OTHER_SPECIES = 20, SUSPICIOUS = 50, OUTFIT = 50, COAT = 15, PRIEST = 15, AVERAGE_PE = 5, TRUE_FACES = 50;
    static final int SUSPICIOUS_DAYS = 7, SMALL = 150;
    /** What he passes as: one of them, or a part (Spoke's *Passes for a Priest*: a priest, a doctor, an official). */
    static final List<String> ROLES = List.of("one of them", "a priest", "a doctor", "an official");

    /** The kinds' looks of the loaded world map (none without one). */
    static Map<String, WorldMap.Look> looks() { return Travel.map == null ? Map.of() : Travel.map.looks; }

    /** Whose a piece is: the faction whose mark it bears, else whose own set it is; "" nobody's. */
    static String factionOf(Character.Worn w, Map<String, WorldMap.Look> looks) {
        if (w == null) return "";
        if (!w.mark().isEmpty()) for (var e : looks.entrySet()) if (w.mark().equals(e.getValue().mark())) return e.getKey();
        for (var e : looks.entrySet()) if (e.getValue().own().contains(w.set())) return e.getKey();
        return "";
    }

    /** The faction he passes as: his chest piece's (without theirs on his chest he cannot pass at all); "" none. */
    static String faction(Character c, Map<String, WorldMap.Look> looks) {
        return c == null ? "" : factionOf(c.armour.get("Chest"), looks);
    }

    static String faction(Character c) { return faction(c, looks()); }

    /** His outfit's share: his slots holding that faction's pieces, of the four; 0 unless his chest is theirs. */
    static double outfit(Character c, Map<String, WorldMap.Look> looks) {
        String f = faction(c, looks);
        if (f.isEmpty()) return 0;
        int n = 0;
        for (String s : Character.ARMOUR_SLOTS) if (f.equals(factionOf(c.armour.get(s), looks))) n++;
        return n / (double) Character.ARMOUR_SLOTS.size();
    }

    static double outfit(Character c) { return outfit(c, looks()); }

    /** His spycraft for a disguise ({@link Rules#SPYCRAFT}), + 15 by *The Lieutenant's Coat* (both skills +15) and + 7.5 by *Passes
     *  for a Priest* (Rhetorics +15) in a part, each unless he switched it on already (then his skills hold it). */
    static double spycraft(Character c) {
        double s = Rules.spycraft(c.skill("Sneak"), c.skill("Rhetorics"));
        Achievements.Fx coat = fx(c, "The Lieutenant's Coat"), priest = fx(c, "Passes for a Priest");
        if (coat != null && !Achievements.isOn(c, coat)) s += COAT;
        if (priest != null && !c.disguiseRole.isEmpty() && !c.disguiseRole.equals(ROLES.get(0)) && !Achievements.isOn(c, priest)) s += PRIEST / 2;
        return s + Music.bonus(c);
    }

    private static Achievements.Fx fx(Character c, String name) {
        for (Achievements.Fx f : Achievements.of(c)) if (f.name().equals(name)) return f;
        return null;
    }

    /** His score: spycraft + 50 × his outfit's share. */
    static double score(double spycraft, double outfit) { return spycraft + OUTFIT * outfit; }

    /** A watcher's need: 20 × his Perception + 60 known + 20 another species + 50 suspicious. */
    static double need(double perception, boolean known, boolean otherSpecies, boolean suspicious) {
        return need(perception, known, otherSpecies, suspicious, false);
    }

    /** With true faces (`GMd-BODIES`: +25 % to see through disguises, on the check's doubled scale +50). */
    static double need(double perception, boolean known, boolean otherSpecies, boolean suspicious, boolean trueFaces) {
        return A_POINT * perception + (known ? KNOWN : 0) + (otherSpecies ? OTHER_SPECIES : 0) + (suspicious ? SUSPICIOUS : 0) + (trueFaces ? TRUE_FACES : 0);
    }

    /** The disguise holding against that watcher (%): at or above the need 100 (a check, no roll), below it score ÷ need; 0 without
     *  their piece on his chest. */
    static double holds(double score, double need, double outfit) {
        return outfit <= 0 ? 0 : Rules.criticalChance(score, need);
    }

    /** It holds against an average watcher (Perception 5) of the faction he passes as, today (%). */
    static double chance(Character c, int day, boolean known) {
        double o = outfit(c);
        return holds(score(spycraft(c), o), need(AVERAGE_PE, known, false, suspicious(c, faction(c), day)), o);
    }

    /** The spycraft he needs to pass an average watcher surely, today. */
    static double needed(Character c, int day, boolean known) {
        return Math.max(0, need(AVERAGE_PE, known, false, suspicious(c, faction(c), day)) - OUTFIT * outfit(c));
    }

    static boolean suspicious(Character c, String faction, int day) { return c.seenThrough.getOrDefault(faction, Integer.MIN_VALUE) >= day; }

    /** Seen through: they are suspicious of him a week (the d20 SRD: once a disguise is known, they are more suspicious). */
    static void caught(Character c, String faction, int day) { c.seenThrough.put(faction, day + SUSPICIOUS_DAYS); }
}
