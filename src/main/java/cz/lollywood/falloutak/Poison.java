package cz.lollywood.falloutak;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.StringJoiner;

/**
 * POISON (part 4, `_notes/Fallout/04d-POISON-RADIATION.md` §1, RULED rounds 1-8, 11-14..11-16; found unbuilt at the notes' rebuild on
 * 11-28, BUILT 0.117.0, TODO 24; the numbers are the survival sim's, `_tools/fallout_survival_sim.py` §4, tested there).
 * <ul>
 *   <li><b>Only the attack's roll adds</b> ({@link #bite}): a venomous hit through DT that fails the roll against the poison resistance
 *   gives {@value #PER_DAMAGE} poison a point of damage; Lucky Escape makes it a dry bite.</li>
 *   <li><b>Where it lands</b>: a limb bite sits in the limb (its DEPOT) and reaches the bar through the lymph; the torso, the head and the
 *   groin go straight into the bar (the groin's lymph runs into the trunk and no band goes round it, round 8); under the team's Wild
 *   Wasteland setting a man's groin is a small depot that can be cut away (round 8).</li>
 *   <li><b>The hourly roll only takes away</b> ({@link #hour}): its chance = the poison resistance (+{@value #TEND} for {@value #TEND_HOURS} hours when tended); a success cures 1 + the resistance (%) / {@value #CURE_DIV} (Double Healing × 2) and halves that hour's drain;
 *   breathing kept up makes the halving certain at Deadly and Fatal; a drip puts back what he sweats and vomits; the drain grows with Dehydration; Critical to Fatal sweat and vomit.</li>
 *   <li><b>What holds a depot</b> ({@link #treat}): a pressure bandage kept still or a constriction band (a check; failed: too tight =
 *   a tourniquet, too loose = 1/4); a tourniquet, full or loosened 10 minutes an hour, with its ischemia clock (reperfusion from 2 hours,
 *   crippled from 4, the limb lost from 6 by the medic's Medicine; a drip before it comes off, the limb kept cold).</li>
 *   <li><b>What takes it out</b>: antivenom into a muscle ({@value #AV_IM_HOURS} hours, no kit, no check; it guards {@value #AV_GUARD_DAYS} days against the next bite) or by IV (all of it at
 *   once, a Medicine check and the IV's Saline), varespladib by mouth (half of it over {@value #VARES_HOURS} hours, taken within {@value #VARES_WINDOW}), wide excision by the medic's Medicine and the time
 *   since the bite, cut and bleed (worthless), plasma exchange (a pre-war hospital: the GM's), amputation. The antivenoms and varespladib act on VENOM only
 *   ({@link Character#venom}: the bar's venom share; aconite, strychnine and the gases are no venom).</li>
 *   <li><b>Every way to help is its own</b> (Marek 12-31, the 273rd: *"each works differently and realistically"*): each that lasts is an effect with its hours in its own slot, so none needs a stored value.</li>
 * </ul>
 * [EXAMPLE, mine: the checks' difficulties, where a creature's strike lands, the band's failure by a coin, the crippled limb's 3 weeks,
 * the surgical cuts' infection roll at a gunshot's 15 %.]
 */
final class Poison {
    private Poison() {}

    static final double PER_DAMAGE = 3;
    /** The depot to the bar an hour: moving, a pressure bandage kept still or a constriction band, applied too loose, a tourniquet
     *  loosened 10 minutes an hour (a full one: none). */
    static final double FLOW = 0.5, HELD = 1.0 / 8, TOO_LOOSE = 0.25, TQ_LOOSE = 1.0 / 12;
    static final double CURE_DIV = 20, TEND = 0.25, TEND_HOURS = 6;
    /** Water sweated and vomited an hour by the stage (round 5). */
    static final Map<String, Double> SWEAT = Map.of("Critical Poisoning", 1.0, "Deadly Poisoning", 1.5, "Fatal Poisoning", 2.0);
    /** The poison's drain × by the Dehydration stage: none, Minor, Advanced, Critical, Deadly (round 5). */
    static final double[] DRY = {1, 1, 1.25, 1.5, 2};
    /** The tourniquet (round 7): HP an ischemia hour past 2 when it comes off (half on a drip), crippled from 4 hours, the
     *  limb lost from 6 at 2 in 3 × (1 − ½ × min(1, Medicine / 100)) × (1 − ½ if kept under 15 °C, then the ischemia at half). */
    static final double REPERFUSION = 2, LOSS_6H = 2.0 / 3, COLD_C = 15;
    static final int REPERFUSE_H = 2, CRIPPLE_H = 4, LOSE_H = 6, CRIPPLED_DAYS = 21;
    /** Antivenom into a muscle: over 12 hours, a guard of 14 days; varespladib: half over 12 hours (the sim's 1/24 an hour), only within 5
     *  hours of the bite; plasma exchange: a tenth of the bar an hour, a session of 6 hours (about half of it). */
    static final double AV_IM_HOURS = 12, AV_GUARD_DAYS = 14, VARES_HOURS = 12, VARES_WINDOW = 5, PLASMA = 0.10, PLASMA_HOURS = 6;
    /** The checks (no roll: a comparison, as the plugin's other first aid) [EXAMPLE]: the bandage or the band and tending by Survival or
     *  Medicine (the splint's 20), an IV and breathing kept up by Medicine (the Trauma pack's 40; a bag squeezed 30). */
    static final int BAND_NEED = 20, TEND_NEED = 20, IV_NEED = 40, BREATH_NEED = 30;
    /** THE HELP THAT LASTS, each an effect in its own slot: tended; breathing kept up (by hand, or {@link Meds#OXYGEN_HOURS} hours on a cylinder: the opioids' {@link Character#breathingStage} too); a drip;
     *  antivenom in a muscle; varespladib; plasma exchange; a limb kept cold (+ the limb). */
    static final String TENDED = "treatment:tended", BREATH = "treatment:breath", DRIP = "treatment:drip", MUSCLE = "treatment:antivenom", PILL = "treatment:varespladib", EXCHANGE = "treatment:plasma",
            CHILLED = "treatment:cold:";
    static final double DRIP_HOURS = 6, CHILLED_HOURS = 24;
    /** On his waiting list: the antivenom's guard, the hours since the last bite (counted down from {@link #VARES_WINDOW}). */
    static final String GUARD = "antivenom guard", BITTEN = "bitten";

    static boolean on(Character c, String slot) { return c.inSlot(slot) != null; }

    /** The hours it still lasts; 0 = not on him. */
    static double hoursOf(Character c, String slot) { Character.Effect e = c.inSlot(slot); return e == null ? 0 : e.hoursLeft(); }

    static void put(Character c, String name, String slot, double hours) { c.add(new Character.Effect(name, "treatment", slot, false, new int[7], new LinkedHashMap<>(), hours, null, 100)); }

    static void end(Character c, String slot) { c.effects.removeIf(e -> e.slot().equals(slot)); }

    /** Somebody keeps his breath going for {@code hours}. */
    static void breathe(Character c, double hours) { put(c, "Breathing kept up", BREATH, hours); }

    /** Bottled oxygen washes the carbon monoxide out of the blood (03c §7). */
    static void oxygen(Character c) { end(c, Character.CO); }

    /** The hours since the last bite (99: over {@link #VARES_WINDOW}, or none). */
    static double sinceBite(Character c) { return c.holds(BITTEN) ? VARES_WINDOW - c.left(BITTEN) : 99; }
    /** A surgical cut's infection roll (excision, amputation) [EXAMPLE: a deep wound, the gunshot's 15 %]; cut and bleed: a dirty wound. */
    static final String SURGICAL = "gunshot";
    static final List<String> LIMBS = List.of("left_arm", "right_arm", "left_leg", "right_leg");
    static final String GROIN = "groin";
    /** The holds a limb's depot can have. */
    static final List<String> HOLDS = List.of("bandage", "band", "loose", "tq", "tq-loose");

    // ------------------------------------------------------------------ the state
    static double bar(Character c) { return c.survival.getOrDefault(Rules.Stat.POISON, 0.0); }

    static double depot(Character c) { double s = 0; for (double v : c.depots.values()) s += v; return s; }

    /** Poisoned: the bar, a depot, or a limb still under a tourniquet. */
    static boolean poisoned(Character c) { return bar(c) > 1e-9 || depot(c) > 1e-9 || !c.holds.isEmpty(); }

    /** The poison resistance as a fraction, 0..1. */
    static double resistance(Character c) { return Math.max(0, Math.min(1, c.resistances()[2] / 100)); }

    static String where(String part) { return part.replace('_', ' '); }

    // ------------------------------------------------------------------ a grain a month (TODO 24, RULED round 5)
    /** The perk's venom is the one venomous creature's there is; a grain a month, 0.05 of resistance each up to 0.5; a grain is a weak bite of 4 damage [the last mine, EXAMPLE]. */
    static final String PROOF = "Mithridates", VENOM = "Radmie venom", OF = "Radmie";
    static final double PROOF_STEP = 0.05, PROOF_MOST = 0.5, MONTH = 720, GRAIN = 4 * PER_DAMAGE;

    static double proof(Character c, String from) { return from != null && from.startsWith(OF) ? c.venomProof : 0; }

    /** He takes a grain of the venom on purpose: the resistance grows, and his body answers for it as for a weak bite. */
    static String grain(org.bukkit.entity.Player p, Character c, Random rnd) {
        double wait = c.left("grain");
        if (wait > 0) return "! the next grain in " + (int) Math.ceil(wait / 24) + " days: one a month";
        if (c.venomProof >= PROOF_MOST - 1e-9) return "! you are as proof against it as anybody gets";
        if (Battle.removeIds(p, id -> { String[] t = Items.thing(id); return t != null && t[3].equals(VENOM); }, 1) < 1) return "! no " + VENOM + " in your pack (a Radmie's glands, or a Workshop's)";
        double res = Math.min(0.99, resistance(c) + c.venomProof);
        int d = 1 + rnd.nextInt(100);
        c.hold("grain", MONTH);
        c.venomProof = Math.min(PROOF_MOST, c.venomProof + PROOF_STEP);
        boolean held = d <= Math.round(100 * res);
        if (!held) addBar(c, GRAIN, true);
        return "A grain of the venom: " + (held ? "your body holds it" : "it burns, +" + Txt.f(GRAIN) + " poison") + " (d100 " + d + " of " + Math.round(100 * res) + "). Your resistance to it is +" + Math.round(100 * c.venomProof) + " % now.";
    }

    /** Adds to the bar (up to its maximum); {@code venomous}: it counts as venom. */
    static void addBar(Character c, double v, boolean venomous) {
        double before = bar(c), after = Math.min(c.max(Rules.Stat.POISON), before + v);
        c.survival.put(Rules.Stat.POISON, after);
        if (venomous) c.venom = Math.min(after, c.venom + (after - before));
    }

    /**
     * TODO 269: poison of a named kind ("nerve" the farms' and the army's, "mouth" what is swallowed, "venom" a bite): the genes let
     * through only their share of it ({@link Genes#poisonShare}). Returns what they did, for the log ("" = nothing).
     */
    static String addOfKind(Character c, double v, String kind) {
        double share = Genes.poisonShare(c, kind);
        if (share > 0) addBar(c, v * share, "venom".equals(kind));
        return Genes.poisonText(c, kind);
    }

    /** Takes {@code v} of venom out of the bar (an antidote's work). */
    static void takeVenom(Character c, double v) {
        double t = Math.min(Math.max(0, v), c.venom);
        c.venom -= t;
        c.survival.put(Rules.Stat.POISON, Math.max(0, bar(c) - t));
    }

    /** Takes {@code v} of any poison out of the bar, its venom share alike. */
    static void takeAny(Character c, double v) {
        double b = bar(c), t = Math.min(Math.max(0, v), b);
        if (b <= 0) return;
        c.venom = Math.max(0, c.venom * (1 - t / b));
        c.survival.put(Rules.Stat.POISON, b - t);
    }

    // ------------------------------------------------------------------ the bite
    /**
     * Where a creature's unaimed strike lands for its venom [EXAMPLE, by the silhouette's area in {@link Rules#part}'s model, 32 rows of
     * Minecraft's body: the legs and the arms 27 % each, the torso 25 %, the groin 2 %, the head 19 %]. The strike's damage and crit still
     * use the torso's numbers (part 5 decides the creatures' hit places: OPEN).
     */
    /** The part an aimed hit's {@link Rules.Part} is for the venom. */
    static String part(Rules.Part p) {
        return switch (p) {
            case EYES, HEAD -> "head";
            case TORSO -> "torso";
            case GROIN -> GROIN;
            case LEFT_ARM -> "left_arm";
            case RIGHT_ARM -> "right_arm";
            case LEFT_LEG, LEFT_FOOT -> "left_leg";
            case RIGHT_LEG, RIGHT_FOOT -> "right_leg";
        };
    }

    /** The limb holds a depot (a limb, or a man's groin under Wild Wasteland) and is still there. */
    static boolean holdsDepot(Character c, String part) {
        if (part.equals(GROIN)) return Travel.wildWasteland && !c.female && c.inSlot("injury:groin") == null;
        return LIMBS.contains(part) && c.inSlot("limb:" + part) == null;
    }

    /**
     * A venomous hit's damage through DT at this part ("left_leg" ..., "torso", "head", "groin"): the roll against the poison resistance,
     * Lucky Escape (a dry bite: in life about a fifth of pit viper bites), the antivenom's guard; then {@value #PER_DAMAGE} poison a point of
     * damage into the limb's depot or the bar. Returns the log (with a leading space), "" when nothing.
     */
    static String bite(Character c, String part, int dmg, Random rnd) { return bite(c, part, dmg, rnd, null); }

    /** As above, the venom of this creature ({@code from}: its name): the Issti antibody adds against its chosen kind (GMd-BODIES §8). */
    static String bite(Character c, String part, int dmg, Random rnd, String from) {
        if (dmg <= 0 || c.dead) return "";
        String head = " The venom (" + where(part) + "): ";
        double res = Math.min(0.99, resistance(c) + Evolution.antibody(c, from) + proof(c, from));
        int d = 1 + rnd.nextInt(100);
        if (d <= Math.round(100 * res)) return head + "resisted (d100 " + d + " ≤ the poison resistance " + Math.round(100 * res) + " %).";
        Character.Luck lk = c.luck(rnd);
        if (lk.ok()) return head + "a DRY BITE (Lucky Escape, d100 " + lk.roll() + " ≤ " + lk.chance() + " %): the wound without the venom.";
        if (c.holds(GUARD)) {
            c.tries.remove(GUARD);
            return head + "the antivenom still in the muscle takes it (its guard is used up).";
        }
        double p = PER_DAMAGE * dmg;
        c.hold(BITTEN, VARES_WINDOW);
        if (holdsDepot(c, part)) {
            c.depots.merge(part, p, Double::sum);
            return head + "+" + Txt.f(p) + " into the " + where(part) + " (" + Txt.f(c.depots.get(part)) + " there; it reaches the body "
                    + "through the lymph: keep still with a pressure bandage, or a band)";
        }
        addBar(c, p, true);
        return head + "+" + Txt.f(p) + " Poison (now " + Math.round(bar(c)) + " of " + Math.round(c.max(Rules.Stat.POISON)) + "): straight into the body";
    }

    // ------------------------------------------------------------------ the hour
    /** This hour's drain × on the Poisoning stage's HP (read by {@link Character#stageHour}): the Dehydration's, halved by a cure. */
    static double drain(Character c) {
        double f = DRY[Rules.fallingLevel(c.fraction(Rules.Stat.WATER))];
        return c.poisonHalved ? f / 2 : f;
    }

    /** The hour's cure on a success: 1 + the resistance (%) / 20. */
    static double cure(double res) { return 1 + 100 * res / CURE_DIV; }

    /**
     * One game hour of poison: the antidotes at work, each depot's share into the bar by its hold, the tourniquet's clock, the hourly roll
     * (it only takes away), the sweat and the vomiting. Runs after the hour's bars, before the stages' HP ({@link Character#stageHour}).
     * Returns the news, or null.
     */
    static String hour(Character c, Random rnd) {
        c.poisonHalved = false;
        if (c.dead || c.inArrest()) return null;
        StringJoiner news = new StringJoiner("; ");
        double im = hoursOf(c, MUSCLE);
        if (im > 0) {   // into a muscle: the dose over 12 hours (the sim: a 1/h of what is there, h counting down)
            double k = 1 / Math.max(1, im);
            takeVenom(c, c.venom * k);
            c.depots.replaceAll((l, v) -> v * (1 - k));
        }
        if (on(c, PILL)) {
            double k = 0.5 / VARES_HOURS;
            takeVenom(c, c.venom * k);
            c.depots.replaceAll((l, v) -> v * (1 - k));
        }
        if (on(c, EXCHANGE)) takeAny(c, bar(c) * PLASMA);
        boolean still = c.activity().equals("rest");
        for (String l : new ArrayList<>(c.depots.keySet())) {
            String h = c.holds.getOrDefault(l, "");
            double flow = switch (h) {
                case "tq" -> 0;
                case "tq-loose" -> TQ_LOOSE;
                case "band" -> HELD;
                case "bandage" -> still ? HELD : FLOW;   // a pressure bandage works kept still; moving pumps the lymph
                case "loose" -> TOO_LOOSE;
                default -> FLOW;
            };
            double v = c.depots.get(l), moved = v * flow;
            if (v - moved < 0.05) moved = v;
            addBar(c, moved, true);
            if (v - moved <= 1e-9) c.depots.remove(l); else c.depots.put(l, v - moved);
        }
        for (Map.Entry<String, String> e : c.holds.entrySet()) {   // the tourniquet's clock: 1 an hour, loosened ½, a cold limb ½
            if (!e.getValue().startsWith("tq")) continue;
            double add = (e.getValue().equals("tq") ? 1 : 0.5) * (cold(c, e.getKey()) ? 0.5 : 1);
            double was = c.ischemia.getOrDefault(e.getKey(), 0.0), is = was + add;
            c.ischemia.put(e.getKey(), is);
            for (int mark : new int[]{REPERFUSE_H, CRIPPLE_H, LOSE_H})
                if (was < mark && is >= mark)
                    news.add("the tourniquet on the " + where(e.getKey()) + ": " + Txt.f(is) + " ischemia hours" + switch (mark) {
                        case REPERFUSE_H -> " (from now a reperfusion when it comes off)";
                        case CRIPPLE_H -> " (from now the limb is crippled for weeks)";
                        default -> " (from now the limb is lost in about 2 of 3)";
                    });
        }
        double b = bar(c);
        if (b > 1e-9) {
            double res = resistance(c), chance = Math.min(1, res + (on(c, TENDED) ? TEND : 0));
            int d = 1 + rnd.nextInt(100);
            if (d <= Math.round(100 * chance)) {
                double cure = cure(res);
                Character.Luck lk = c.luck(rnd);
                if (lk.ok()) cure *= 2;   // Double Healing on the hour's cure (04d §4)
                if (c.inSlot(Character.CO) != null) cure /= 2;   // 03b §3c: CO, till bottled oxygen washes it out
                takeAny(c, cure);
                c.poisonHalved = true;
                if (lk.ok()) news.add("Double Healing on the poison's cure");
            }
        }
        String st = Rules.stage(Rules.Stat.POISON, bar(c), c.max(Rules.Stat.POISON));
        if (st != null && (st.equals("Deadly Poisoning") || st.equals("Fatal Poisoning")) && on(c, BREATH)) c.poisonHalved = true;
        double sweat = st == null ? 0 : SWEAT.getOrDefault(st, 0.0);
        if (sweat > 0 && !on(c, DRIP) && !"power".equals(c.tpl().needs()))   // a drip puts it back as fast [mine]
            c.survival.put(Rules.Stat.WATER, Math.max(0, c.survival.getOrDefault(Rules.Stat.WATER, 0.0) - sweat));
        if (bar(c) <= 1e-9) c.venom = 0;
        return news.length() == 0 ? null : news.toString();
    }

    /** The limb is kept cold: packed so (the act), or the air under 15 °C. */
    static boolean cold(Character c, String limb) {
        double air = c.airTemp();
        return on(c, CHILLED + limb) || !Double.isNaN(air) && air < COLD_C;
    }

    // ------------------------------------------------------------------ the acts
    /** The acts: on a limb, on the body, the GM's. */
    static final List<String> ON_LIMB = List.of("bandage", "band", "tq", "tq-loose", "off", "cool", "cut", "excise", "amputate");
    static final List<String> ON_BODY = List.of("tend", "breathing", "oxygen", "fluids", "antivenom-im", "antivenom-iv", "varespladib", "plasma", "cutaway");

    static String actText(String act) {
        return switch (act) {
            case "bandage" -> "a pressure bandage and a splint, kept still: the depot 1/8 an hour (a Survival or Medicine " + BAND_NEED + " check; failed: too tight = a tourniquet, too loose 1/4)";
            case "band" -> "a constriction band (a strap, not a tourniquet): 1/8 an hour even on the move (the same check)";
            case "tq" -> "a full tourniquet: the depot stops; the ischemia 1 h an hour (reperfusion from 2, crippled from 4, the limb lost from 6)";
            case "tq-loose" -> "loosen the tourniquet 10 minutes an hour: the depot 1/12 an hour, the ischemia at half";
            case "off" -> "take the hold off (a tourniquet's reperfusion, the limb's fate by the ischemia)";
            case "cool" -> "keep the limb cold, under 15 °C (snow, cold water): its ischemia at half, the loss halved";
            case "cut" -> "cut and bleed (worthless: venom moves in the tissue and the lymph): 5 % of the depot, 10 % of the Blood, a dirty wound";
            case "excise" -> "cut the bitten flesh out: in the first hour min(50 %, 15 % + Medicine / 400) of the depot, half that in the second";
            case "amputate" -> "the limb off: its depot gone; HP −5, a quarter of the Blood, Pain 60 (none under anaesthesia)";
            case "tend" -> "look after him: Survival or Medicine " + TEND_NEED + " (under it a roll): the poison resistance +0.25 for 6 hours";
            case "breathing" -> "breathing kept up (a bag squeezed, Medicine " + BREATH_NEED + ", under it a roll): 6 hours by hand, 10 on an oxygen cylinder if you carry one; at Deadly and Fatal every hour halves the drain";
            case "oxygen" -> "a mask and bottled oxygen, no check: the carbon monoxide out of the blood, so the poison cures at full speed again";
            case "fluids" -> "a drip (Saline, Medicine " + IV_NEED + ", under it a roll), 6 hours: what he sweats and vomits is put back, and a tourniquet that comes off does half the harm";
            case "antivenom-im" -> "antivenom into a muscle: the venom out over 12 hours, no kit, no check; a guard of 2 weeks against the next bite";
            case "antivenom-iv" -> "antivenom by IV (Saline, Medicine " + IV_NEED + ", under it a roll; beside the vein it works as in a muscle): all the venom out within the hour";
            case "varespladib" -> "varespladib by mouth within 5 hours of the bite: half the venom (the body and the limb) over 12 hours";
            case "plasma" -> "plasma exchange (a pre-war hospital's machine: the GM's), 6 hours: a tenth of the Poison an hour, any poison";
            case "cutaway" -> "Wild Wasteland: the bitten male parts cut away like a finger, the depot whole; a quarter of the Blood, Pain 80";
            default -> act;
        };
    }

    /** The acts that make sense on this body now (the menu's). */
    static List<String> acts(Character c) {
        List<String> l = new ArrayList<>();
        for (String limb : c.depots.keySet()) if (LIMBS.contains(limb)) for (String a : ON_LIMB) l.add(a + " " + limb);
        for (String limb : c.holds.keySet()) if (!c.depots.containsKey(limb)) for (String a : List.of("off", "cool", "amputate")) l.add(a + " " + limb);
        if (bar(c) > 1e-9) { l.add("tend"); l.add("breathing"); l.add("plasma"); }
        if (on(c, Character.CO)) l.add("oxygen");
        if (c.venom > 1e-9 || depot(c) > 1e-9) { l.add("antivenom-im"); l.add("antivenom-iv"); l.add("varespladib"); }
        if (SWEAT.containsKey(String.valueOf(Rules.stage(Rules.Stat.POISON, bar(c), c.max(Rules.Stat.POISON)))) || c.holds.values().stream().anyMatch(h -> h.startsWith("tq"))) l.add("fluids");
        if (c.depots.containsKey(GROIN)) l.add("cutaway");
        return l;
    }

    /**
     * An act on a poisoned body ({@code limb} for the limb acts, else ignored). {@code survival} and {@code medicine}: the carer's skills
     * (the better counts where either does; NaN = the GM's word: every check passes); {@code anaesthetic}: an amputation without Pain.
     * Returns what happened, or "! why not".
     */
    static String treat(Character c, String act, String limb, double survival, double medicine, boolean anaesthetic, Random rnd) {
        boolean gm = Double.isNaN(medicine);
        double either = gm ? 999 : Math.max(Double.isNaN(survival) ? 0 : survival, medicine), med = gm ? 100 : medicine;
        if (ON_LIMB.contains(act)) {
            if (limb == null || !LIMBS.contains(limb)) return "! " + act + " needs a limb: " + String.join(", ", LIMBS);
            if (c.inSlot("limb:" + limb) != null) return "! the " + where(limb) + " is not his own";
        }
        switch (act) {
            case "bandage", "band" -> {
                if (!c.depots.containsKey(limb)) return "! no venom in the " + where(limb);
                Try.Roll roll = Try.at(null, either, BAND_NEED, rnd);
                if (roll.ok()) {
                    c.holds.put(limb, act);
                    return "the " + where(limb) + ": " + (act.equals("band") ? "a constriction band, right" : "a pressure bandage, right (keep him still)")
                            + ": the venom 1/8 an hour";
                }
                boolean tight = rnd.nextBoolean();
                c.holds.put(limb, tight ? "tq" : "loose");
                return "the " + where(limb) + ": the " + (act.equals("band") ? "band" : "bandage") + " is WRONG" + roll.text("Survival or Medicine") + ": " + (tight ? "too tight, it is a tourniquet (the ischemia clock runs)" : "too loose, the venom 1/4 an hour");
            }
            case "tq" -> {
                c.holds.put(limb, "tq");
                return "the " + where(limb) + ": a full tourniquet; the venom stops there, the ischemia clock runs ("
                        + Txt.f(c.ischemia.getOrDefault(limb, 0.0)) + " h so far)";
            }
            case "tq-loose" -> {
                if (!c.holds.getOrDefault(limb, "").startsWith("tq")) return "! no tourniquet on the " + where(limb);
                c.holds.put(limb, "tq-loose");
                return "the " + where(limb) + ": the tourniquet loosened 10 minutes every hour (the venom 1/12 an hour, the ischemia at half)";
            }
            case "cool" -> {
                if (on(c, CHILLED + limb)) { end(c, CHILLED + limb); return "the " + where(limb) + ": no longer kept cold"; }
                put(c, Hud.cap(where(limb)) + " kept cold", CHILLED + limb, CHILLED_HOURS);
                return "the " + where(limb) + ": kept cold, under 15 °C (its ischemia at half)";
            }
            case "off" -> { return off(c, limb, med, rnd); }
            case "cut" -> {
                double v = c.depots.getOrDefault(limb, 0.0);
                if (v <= 0) return "! no venom in the " + where(limb);
                c.depots.put(limb, v * 0.95);
                bump(c, Rules.Stat.BLOOD, -0.10 * c.max(Rules.Stat.BLOOD));
                Wounds.open(c, "dirty", false);
                return "the " + where(limb) + " cut and bled: 5 % of its venom out (" + Txt.f(0.05 * v) + "), 10 % of the Blood; a dirty wound (open for its first hour: irrigate it)";
            }
            case "excise" -> {
                double v = c.depots.getOrDefault(limb, 0.0);
                if (v <= 0) return "! no venom in the " + where(limb);
                double since = sinceBite(c);
                double share = Math.min(0.5, 0.15 + med / 400) * (since <= 1 ? 1 : since <= 2 ? 0.5 : 0);
                c.depots.put(limb, v * (1 - share));
                double blood = Math.max(3, 15 - med / 10), hp = Math.max(1, 5 - med / 40);
                bump(c, Rules.Stat.BLOOD, -blood / 100 * c.max(Rules.Stat.BLOOD));
                c.hp -= (int) Math.round(hp);
                c.survival.put(Rules.Stat.PAIN, c.survival.getOrDefault(Rules.Stat.PAIN, 0.0) + 40);
                Wounds.open(c, SURGICAL, true);
                return "the bite in the " + where(limb) + " cut out (Medicine " + Math.round(med) + ", " + (since > VARES_WINDOW ? "over 5" : Txt.f(since)) + " h after the bite): "
                        + Math.round(100 * share) + " % of its venom (" + Txt.f(v * share) + ")" + (share <= 0 ? ", too late: nothing" : "")
                        + "; Blood −" + Txt.f(blood) + " %, HP −" + Math.round(hp) + ", Pain +40, an infection roll";
            }
            case "amputate" -> {
                double v = c.depots.getOrDefault(limb, 0.0);
                String r = loseLimb(c, limb, anaesthetic, rnd);
                return "the " + where(limb) + " amputated" + (v > 0 ? ", its venom with it (" + Txt.f(v) + ")" : "") + ": " + r;
            }
            case "tend" -> {
                String no = Try.again(c, "tend");
                if (!no.isEmpty()) return no;
                Try.Roll roll = Try.at(null, either, TEND_NEED, rnd);
                if (!roll.ok()) { Try.wait(c, "tend", 1); return "! tended badly" + roll.text("Survival or Medicine") + ": it helps nothing; again in an hour"; }
                put(c, "Tended (poison)", TENDED, TEND_HOURS);
                return "tended: the poison resistance +0.25 for " + Math.round(TEND_HOURS) + " hours (the hourly roll " + Math.round(100 * Math.min(1, resistance(c) + TEND)) + " %)";
            }
            case "breathing" -> {
                String no = Try.again(c, "breathing");
                if (!no.isEmpty()) return no;
                Try.Roll roll = Try.at(null, med, BREATH_NEED, rnd);
                if (!roll.ok()) { Try.wait(c, "breathing", 1.0 / 60); return "! the air does not go in" + roll.text("Medicine") + (roll.fumble() ? ": a rib cracks, " + Try.pain(c, roll) : "") + "; one try a game minute"; }
                breathe(c, Menus.BREATH_HELP_HOURS);
                return "breathing kept up (someone at the bag all the time): at Deadly and Fatal Poisoning each hour's drain halved";
            }
            case "oxygen" -> { oxygen(c); return "a mask and bottled oxygen: the carbon monoxide is out of the blood"; }
            case "fluids" -> {
                String no = Try.again(c, "fluids");
                if (!no.isEmpty()) return no;
                Try.Roll roll = Try.at(null, med, IV_NEED, rnd);
                if (!roll.ok()) { Try.wait(c, "fluids", 1.0 / 12); return "! the needle misses" + roll.text("Medicine") + (roll.fumble() ? ": " + Try.vein(c, roll) : "") + "; again in 5 minutes"; }
                put(c, "On a drip", DRIP, DRIP_HOURS);
                return "a drip running for " + Math.round(DRIP_HOURS) + " hours: what he sweats and vomits is put back; a tourniquet off now has its reperfusion halved";
            }
            case "antivenom-im" -> { return "antivenom into a muscle: " + muscle(c); }
            case "antivenom-iv" -> {
                Try.Roll roll = Try.at(null, med, IV_NEED, rnd);
                if (!roll.ok()) return "antivenom beside the vein" + roll.text("Medicine") + ", it works as in a muscle: " + muscle(c) + (roll.fumble() ? "; " + Try.vein(c, roll) : "");
                double v = c.venom, dp = depot(c);
                takeVenom(c, v);
                c.depots.clear();
                return "antivenom by IV: the venom gone within the hour (" + Txt.f(v) + " from the body, " + Txt.f(dp) + " from the limbs); Poison now " + Math.round(bar(c));
            }
            case "varespladib" -> {
                double since = sinceBite(c);
                if (since > VARES_WINDOW) return "varespladib taken over 5 hours after the bite: too late, nothing";
                put(c, "Varespladib", PILL, VARES_HOURS);
                return "varespladib by mouth (" + Txt.f(since) + " h after the bite): half the venom out over 12 hours";
            }
            case "plasma" -> {
                put(c, "On plasma exchange", EXCHANGE, PLASMA_HOURS);
                return "plasma exchange running for " + Math.round(PLASMA_HOURS) + " hours (a pre-war hospital's machine): a tenth of the Poison an hour, any kind";
            }
            case "cutaway" -> {
                if (!c.depots.containsKey(GROIN)) return "! no venom in the groin's depot (Wild Wasteland, a man's groin)";
                double v = c.depots.remove(GROIN);
                bump(c, Rules.Stat.BLOOD, -0.25 * c.max(Rules.Stat.BLOOD));
                c.survival.put(Rules.Stat.PAIN, c.survival.getOrDefault(Rules.Stat.PAIN, 0.0) + 80);
                Wounds.open(c, SURGICAL, true);
                c.add(new Character.Effect("Unmanned (Wild Wasteland)", "injury", "injury:groin", true, new int[7], new LinkedHashMap<>(), 0, null, 100));
                return "WILD WASTELAND: the bitten male parts cut away, the venom with them (" + Txt.f(v) + "); a quarter of the Blood, Pain +80, a wound-infection roll; for good";
            }
            default -> { return "! no such act: " + String.join(", ", ON_LIMB) + " <limb>, " + String.join(", ", ON_BODY); }
        }
    }

    /** A dose into a muscle: at work over 12 hours, its guard for two weeks. */
    private static String muscle(Character c) {
        put(c, "Antivenom in the muscle", MUSCLE, AV_IM_HOURS);
        c.hold(GUARD, AV_GUARD_DAYS * 24);
        return "the venom out over 12 hours (now " + Txt.f(c.venom) + " in the body, " + Txt.f(depot(c)) + " in the limbs); it guards against the next bite for 2 weeks";
    }

    /**
     * A hold comes off a limb: a band or a bandage simply; a tourniquet by its ischemia hours: from 6 the limb is lost at 2 in 3 × (1 − ½ ×
     * min(1, Medicine / 100)) × (½ if kept cold) (Lucky Escape against it); from 4 it is crippled for 3 weeks; from 2 the reperfusion costs
     * 2 HP an ischemia hour past 2 (half on a drip). The venom still in it flows again.
     */
    static String off(Character c, String limb, double medicine, Random rnd) {
        String h = c.holds.remove(limb);
        if (h == null) return "! nothing holds the " + where(limb);
        double is = c.ischemia.getOrDefault(limb, 0.0);
        boolean coldLimb = cold(c, limb);
        end(c, CHILLED + limb);
        if (!h.startsWith("tq") || is < REPERFUSE_H) {
            c.ischemia.remove(limb);
            return "the " + where(limb) + ": the " + (h.startsWith("tq") ? "tourniquet" : "hold") + " off (" + Txt.f(is) + " ischemia hours: no harm)";
        }
        c.ischemia.remove(limb);
        if (is >= LOSE_H) {
            double p = LOSS_6H * (1 - 0.5 * Math.min(1, medicine / 100)) * (coldLimb ? 0.5 : 1);
            int d = 1 + rnd.nextInt(100);
            if (d <= Math.round(100 * p)) {
                Character.Luck lk = c.luck(rnd);
                if (!lk.ok()) {
                    double v = c.depots.getOrDefault(limb, 0.0);
                    return "the " + where(limb) + ": the tourniquet off after " + Txt.f(is) + " ischemia hours: the limb is DEAD (d100 " + d + " ≤ "
                            + Math.round(100 * p) + " %); it must come off" + (v > 0 ? " with its venom (" + Txt.f(v) + ")" : "") + ": " + loseLimb(c, limb, false, rnd);
                }
                return "the " + where(limb) + ": the tourniquet off after " + Txt.f(is) + " ischemia hours: LUCKY ESCAPE (d100 " + lk.roll() + " ≤ "
                        + lk.chance() + " %), the limb lives; " + reperfuse(c, limb, is);
            }
        }
        return "the " + where(limb) + ": the tourniquet off after " + Txt.f(is) + " ischemia hours; " + reperfuse(c, limb, is);
    }

    /** The blood back into a limb after a tourniquet: the reperfusion's HP, crippled from 4 hours. */
    static String reperfuse(Character c, String limb, double is) {
        double loss = REPERFUSION * (is - REPERFUSE_H) * (on(c, DRIP) ? 0.5 : 1);
        boolean iv = on(c, DRIP);
        String r = "the reperfusion: HP −" + Math.round(loss) + (iv ? " (halved by the drip)" : "") + c.drain((int) Math.round(loss));
        if (is >= CRIPPLE_H) {
            boolean leg = limb.endsWith("leg");
            Map<String, Double> o = new LinkedHashMap<>();
            if (leg) { o.put("tq_leg", 1.0); c.brokenLegs = Math.min(2, c.brokenLegs + 1); }
            int[] mods = new int[7];
            if (!leg) mods[Rules.A] = -1;
            c.add(new Character.Effect("Crippled " + where(limb) + " (a tourniquet)", "injury", "injury:tq:" + limb, false, mods, o, CRIPPLED_DAYS * 24, null, 100));
            r += "; the " + where(limb) + " crippled for 3 weeks (" + (leg ? "walks as a broken leg" : "Agility −1") + ")";
        }
        return r + (c.depots.containsKey(limb) ? "; its venom flows again" : "");
    }

    /** The limb is lost (the amputation of 03b): its depot, hold and clock gone; HP −5, a quarter of the Blood, Pain 60 unless under
     *  anaesthesia, an infection roll. */
    static String loseLimb(Character c, String limb, boolean anaesthetic, Random rnd) {
        c.depots.remove(limb);
        c.holds.remove(limb);
        c.ischemia.remove(limb);
        end(c, CHILLED + limb);
        c.fitLimb(limb, "missing");
        c.hp -= 5;
        bump(c, Rules.Stat.BLOOD, -0.25 * c.max(Rules.Stat.BLOOD));
        double felt = 60 * (anaesthetic ? Genes.anaesthetic(c) : 1);
        if (felt > 0) c.survival.put(Rules.Stat.PAIN, c.survival.getOrDefault(Rules.Stat.PAIN, 0.0) + felt);
        Wounds.open(c, SURGICAL, true);
        return "HP −5, a quarter of the Blood" + (felt > 0 ? ", Pain +" + Math.round(felt) : "") + ", an infection roll; the " + where(limb) + " is missing (a prosthesis later)";
    }

    private static void bump(Character c, Rules.Stat st, double v) {
        c.survival.put(st, Math.max(0, Math.min(c.max(st), c.survival.getOrDefault(st, c.max(st)) + v)));
    }

    // ------------------------------------------------------------------ the sheet and /sheet poison
    /** The poison in this body for the sheet and the GM. */
    static String show(Character c) {
        StringJoiner j = new StringJoiner("\n");
        double b = bar(c);
        if (b > 1e-9) j.add("Poison " + Txt.f(Math.round(b * 10) / 10.0) + " of " + Math.round(c.max(Rules.Stat.POISON)) + (c.venom > 1e-9 ? " (venom " + Txt.f(Math.round(c.venom * 10) / 10.0) + ")" : "")
                + "; the hourly roll " + Math.round(100 * Math.min(1, resistance(c) + (on(c, TENDED) ? TEND : 0))) + " %, a success cures " + Txt.f(cure(resistance(c))));
        for (String l : LIMBS) {
            double v = c.depots.getOrDefault(l, 0.0);
            String h = c.holds.get(l);
            if (v <= 1e-9 && h == null) continue;
            j.add("The " + where(l) + ": " + (v > 1e-9 ? Txt.f(Math.round(v * 10) / 10.0) + " venom" : "no venom") + (h == null ? ", nothing holds it (1/2 an hour)" : ", " + holdText(h))
                    + (c.ischemia.containsKey(l) ? ", " + Txt.f(c.ischemia.get(l)) + " ischemia hours" : "") + (cold(c, l) ? ", kept cold" : ""));
        }
        if (c.depots.containsKey(GROIN)) j.add("The groin (Wild Wasteland): " + Txt.f(c.depots.get(GROIN)) + " venom, nothing can hold it");
        List<String> help = new ArrayList<>();
        for (String slot : List.of(MUSCLE, PILL, EXCHANGE, BREATH, TENDED, DRIP)) if (on(c, slot)) help.add(c.inSlot(slot).name() + " (" + Diseases.time(hoursOf(c, slot)) + ")");
        if (c.holds(GUARD)) help.add("the antivenom's guard (" + Diseases.time(c.left(GUARD)) + ")");
        if (!help.isEmpty()) j.add(String.join(", ", help));
        return j.length() == 0 ? "No poison." : j.toString();
    }

    static String holdText(String h) {
        return switch (h) {
            case "bandage" -> "a pressure bandage (1/8 an hour kept still)";
            case "band" -> "a constriction band (1/8 an hour)";
            case "loose" -> "a band too loose (1/4 an hour)";
            case "tq" -> "a full tourniquet (none)";
            case "tq-loose" -> "a tourniquet loosened 10 minutes an hour (1/12)";
            default -> h;
        };
    }

    /** /sheet poison [bite &lt;part&gt; &lt;damage&gt; | &lt;act&gt; [limb] | clear] (the GM's: every check passes). */
    static String command(Character c, String[] a, Random rnd) {
        String usage = "! /sheet poison [bite <part> <damage> | add <poison> [venom|nerve|mouth] | <act> [limb] | clear]; parts: " + String.join(", ", LIMBS)
                + ", torso, head, groin; acts: " + String.join(", ", ON_LIMB) + " <limb>, " + String.join(", ", ON_BODY);
        if (a.length < 2) return show(c);
        String what = a[1].toLowerCase(Locale.ROOT);
        switch (what) {
            case "bite" -> {
                if (a.length < 4) return usage;
                String part = a[2].toLowerCase(Locale.ROOT);
                if (!LIMBS.contains(part) && !List.of("torso", "head", GROIN).contains(part)) return usage;
                return ("A bite: " + bite(c, part, Integer.parseInt(a[3]), rnd).trim());
            }
            case "add" -> {
                if (a.length < 3) return usage;
                String kind = a.length > 3 ? a[3].toLowerCase(Locale.ROOT) : "";
                String by = addOfKind(c, Double.parseDouble(a[2]), kind);   // TODO 269: nerve, mouth or venom
                return (by.isEmpty() ? "" : by.trim() + " ") + show(c);
            }
            case "clear" -> {
                c.survival.put(Rules.Stat.POISON, 0.0);
                c.venom = 0; c.depots.clear(); c.holds.clear(); c.ischemia.clear();
                for (String slot : List.of(MUSCLE, PILL, EXCHANGE, BREATH, TENDED, DRIP)) end(c, slot);
                for (String l : LIMBS) end(c, CHILLED + l);
                return "No poison (the GM).";
            }
            default -> {
                String limb = a.length > 2 ? a[2].toLowerCase(Locale.ROOT) : null;
                return treat(c, what, limb, Double.NaN, Double.NaN, false, rnd);
            }
        }
    }
}
