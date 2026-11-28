package cz.lollywood.falloutak;

import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Function;

/**
 * The medic's doses in a fight (TODO 15, `04j` §7h, RULED 11-28, Marek: *"yes, all of them seem fine. Add them. It would be best if the
 * medic could switch the dart content on spot from the drug, so that it can be still used on melee without shooting."*): the ranged
 * helps. No dart of its own: a medic's dart is a Plain dart filled on the spot with one dose of a drug he carries (an assembly by the
 * TTR's condition 2, as the sleep darts), so the same dose goes in by hand within reach or by dart at range. Pure Java: the tests run it.
 * <ul>
 *   <li><b>the injectors</b> (Stimpak, Super Stimpak, Hypo): {@link Meds#inject}, the held HP as by hand;</li>
 *   <li><b>Naloxone</b>: the breathing stage ends (an ally's opioids; the double dose's on an enemy, taken alive);</li>
 *   <li><b>Antidote</b> (the chem) and <b>Antivenom</b> (into a muscle): the poison as the injected dose;</li>
 *   <li><b>Atropine</b>: the nerve-agent and pesticide rescue, the medic's Medicine 50 sets the dose (an overdose kills);</li>
 *   <li><b>Adrenaline</b>: a dying man held at 1 HP for {@value #ADRENALINE_ROUNDS} rounds, then where he was [mine, ASKED and RULED].</li>
 * </ul>
 * [the AP, the reach and the rounds mine, EXAMPLE]
 */
final class MedDarts {
    private MedDarts() { }

    /** What a medic gives another in a fight, in the buttons' order. */
    static final List<String> DRUGS = List.of("Stimpak", "Super Stimpak", "Hypo", "Naloxone", "Antidote", "Antivenom", "Atropine", "Adrenaline");
    /** By hand: Fallout 2's use of an item, as on the belt. */
    static final int HAND_AP = Battle.BELT_AP;
    /** By hand within this many blocks (the fists' reach). */
    static final double HAND_REACH = 2;
    static final int ADRENALINE_ROUNDS = 3;
    /** The plain dart a dose is loaded into (a design's key: its category and name). */
    static final String PLAIN = "Darts|Plain darts";

    /** Is this item id a dose of this drug? (the Stimpak and the adrenaline are gear, naloxone and the antidote chems, the rest Medicine rows) */
    static boolean isDose(String id, String drug) {
        if (id == null) return false;
        return switch (drug) {
            case "Stimpak", "Adrenaline" -> id.equals("gear:" + drug);
            case "Naloxone", "Antidote" -> id.equals("chem:" + drug);
            default -> drug.equals(Meds.name(id));
        };
    }

    /** Why this dose cannot go into him now, or null: dead, the heart stopped (a revival by hand first), the medic's skill for atropine. */
    static String refuse(Character t, String drug, double medicine) {
        if (t.dead) return "dead";
        if (t.inArrest()) return "clinical death: the heart must be started first (a revival, by hand)";
        if (drug.equals("Atropine") && !Rules.check(medicine, Meds.ATROPINE_NEED))
            return "atropine needs Medicine " + Meds.ATROPINE_NEED + " to dose (an overdose kills): yours " + Math.round(medicine);
        if (drug.equals("Adrenaline") && t.hp > 0) return "he is not dying: adrenaline holds a man under 0 HP";
        if (drug.equals("Adrenaline") && t.holding) return "his HP are held already";
        if (drug.equals("Adrenaline") && t.has("Medical Marvel")) return "Medical Marvel: nobody can stabilise him while he is dying";
        return null;
    }

    /** The dose in him: the news (the caller took the dose). */
    static String give(Character t, String drug, double medicine, Random rnd) {
        return switch (drug) {
            case "Stimpak", "Super Stimpak", "Hypo" -> Meds.inject(t, drug, rnd);
            case "Naloxone", "Antidote" -> {
                Data.Chem ch = Data.CHEMS.get(drug);
                yield ch == null ? "! no " + drug + " in the data" : drug + ": " + t.dose(ch, rnd);
            }
            case "Antivenom" -> Meds.useSelf(t, "Antivenom", rnd);
            case "Atropine" -> Meds.atropine(medicine, t);
            case "Adrenaline" -> adrenaline(t);
            default -> "! " + drug + " is no medic's dose";
        };
    }

    /** Adrenaline into a dying man: held at 1 HP for {@value #ADRENALINE_ROUNDS} rounds (the hits then come off the hold first). */
    static String adrenaline(Character t) {
        if (t.hp > 0 || t.holding || t.dead || t.inArrest()) return "! adrenaline holds only a dying man (HP 0 or under)";
        int before = t.hp;
        t.holdRounds(1 - t.hp, ADRENALINE_ROUNDS);
        return "adrenaline: HP " + before + " → " + t.hp + " held for " + ADRENALINE_ROUNDS + " rounds, out of dying; then where he was";
    }

    /** Naloxone into an enemy the double dose left not breathing: he breathes again and sleeps on (taken alive). The news, or "! why not". */
    static String naloxone(Battle.Target t) {
        if (t.dead) return "! dead";
        if (t.breathStopAt < 0) return "! " + t.name + " breathes: no naloxone needed";
        t.breathStopAt = -1;
        return "naloxone into " + t.name + ": " + (t.melee ? "it" : "he") + " breathes again and sleeps on";
    }

    /** Where a dart lands, by the parts' shares (any scale) and a roll in [0, 1). */
    static Rules.Part pick(Map<Rules.Part, Double> shares, double roll) {
        double all = 0;
        for (double v : shares.values()) all += Math.max(0, v);
        double acc = 0;
        Rules.Part last = Rules.Part.TORSO;
        for (Map.Entry<Rules.Part, Double> e : shares.entrySet()) {
            if (e.getValue() <= 0) continue;
            acc += e.getValue() / all;
            last = e.getKey();
            if (roll < acc) return e.getKey();
        }
        return last;
    }

    /** A dart's dose gets in when its blow beats what is worn where it lands (the poison darts' rule: only through the armour). */
    static boolean through(int raw, int dt) { return raw > dt; }

    /** The share of the body a dart of this highest blow gets into (the parts where it beats the DT worn), by the parts' shares. */
    static double throughShare(Map<Rules.Part, Double> shares, Function<Rules.Part, Integer> dt, int maxRaw) {
        double in = 0, all = 0;
        for (Map.Entry<Rules.Part, Double> e : shares.entrySet()) {
            all += e.getValue();
            if (through(maxRaw, dt.apply(e.getKey()))) in += e.getValue();
        }
        return all <= 0 ? 0 : in / all;
    }
}
