package cz.lollywood.falloutak;

import java.util.List;
import java.util.Random;
import java.util.StringJoiner;

/**
 * TODO 269, 45, 46: WHAT A GENE DOES beyond the sheet's numbers (Lore `03b-GENES.md` §1-§2, `tables/genes.md`).
 *
 * <p>Found 12-29: 33 of the 241 genes were only text, and others carried half of theirs, so a therapy, a template, a herd's gene or
 * *You Are What You Eat* handed the body nothing. Every one of them now carries a generic key in {@code genes.json}
 * (the Lore's {@code fallout_part3_json.py} {@code WORKS}), and this class is where those keys are read; each law is called from the
 * one place that owns it (a crit from {@link Battle}, a meal from {@link Meals}, the poison from {@link Poison}), never here.
 *
 * <p>Two of the interactions of TODO 45 need no code: a Cold gene's {@code heat_sooner} and a Heat gene's {@code heat_later} are
 * summed, so the heat gene cancels the cold one's drawback; the ORGAN and Look genes stack as they are. The rest are in
 * {@link #heatShift}, {@link #painIgnored} and {@link Character#hourly}.
 *
 * <p>Every number is the gene's own text; where a text said only "a roll" or "slower", the reading is [mine, EXAMPLE] and stands in
 * the gene's own line in {@code genes.json}, so the sheet shows the player exactly what the code does.
 */
public final class Genes {
    private Genes() { }

    /** A stage of a survival bar is a fifth of it (the five stages), so a gene that moves a stage moves the bar by this share. */
    static final double STAGE = 0.2;

    /** The hours in bed a clot wants, and its chance a day after them (the genes *Superclotting* and *Mäntyranta*) [mine, EXAMPLE]. */
    static final double BED_HOURS = 168, CLOT_PCT = 2, CLOT_DAYS = 7;
    /** The sick gut's yearly roll (*Non-secretor*) and its month (`04b` is the GM's: this is the gene's own, no disease) [mine, EXAMPLE]. */
    static final double GUT_YEAR_PCT = 2, GUT_MONTH = 720;
    /** The heat's muscle breakdown (*Sickle trait*): from this stage, at work, an Endurance roll or 1d6 HP an hour. */
    static final int HEAT_STAGE = 3;

    // ------------------------------------------------------------------ the frame: who is crippled and who is not
    /**
     * A crit cripples a limb unless the frame holds (03b §1: *"a limb crippled at x1.5 the damage"* as a share of the crits that do
     * not cripple: {@code limb_tough} 1.5 → a third, 2 → half, 2.5 → three in five), and a light frame's {@code limb_weak} cripples
     * where a normal body would not. {@code d100} a roll of the caller's. True = the limb is crippled.
     */
    static boolean cripples(Character c, boolean crit, int d100) {
        if (c == null) return crit;
        double tough = best(c, "limb_tough"), weak = best(c, "limb_weak");
        if (crit && tough > 1) return d100 > Math.round(100 * (1 - 1 / tough));
        if (!crit && weak > 0) return d100 <= Math.round(100 * weak);
        return crit;
    }

    /** A light frame (*{@code limb_weak}*): a crit on an arm or a leg that did not cripple it does after all. */
    static boolean weakFrame(Character c, boolean crit, Rules.Part part, int d100) {
        if (c == null || !crit || part == null) return false;
        boolean limb = part == Rules.Part.LEFT_ARM || part == Rules.Part.RIGHT_ARM || part == Rules.Part.LEFT_LEG || part == Rules.Part.RIGHT_LEG;
        return limb && best(c, "limb_weak") > 0 && d100 <= Math.round(100 * best(c, "limb_weak"));
    }

    /** What the frame's genes say on the sheet's hit line, or "". */
    static String crippleText(Character c) {
        double tough = best(c, "limb_tough"), weak = best(c, "limb_weak");
        if (tough > 1) return "a crit cripples a limb " + Math.round(100 * (1 - 1 / tough)) + " % less often";
        return weak > 0 ? "a crit on a limb cripples it " + Math.round(100 * weak) + " % more often" : "";
    }

    // ------------------------------------------------------------------ the heart (the Cancer slot's genes)
    /** Cancer's yearly roll × this ({@code cancer}: *Elephant p53* 0.25, *Mole-rat* 0.1, *Rad shield* 0.5). */
    static double cancer(Character c) { return factor(c, "cancer"); }

    /** A gut infection's chance × this ({@code gut}: a gut the germs find harder to settle in). */
    static double gut(Character c) { return factor(c, "gut"); }

    /** A blow's or a shock's heart stop × this ({@code heart}): clean arteries hold where another heart gives out. */
    static boolean heartHolds(Character c, Random rnd) {
        double f = factor(c, "heart");
        return f < 1 && rnd.nextDouble() >= f;
    }

    // ------------------------------------------------------------------ the bars' stages
    /** The heat bar's shift in stages: {@code heat_later} (sweat, tolerance) less {@code heat_sooner} (fur, fat, the husk's dry skin). */
    static double heatShift(Character c) { return c.other("heat_later") - c.other("heat_sooner"); }

    /** The cold bar's: {@code cold_later} less {@code cold_sooner}. */
    static double coldShift(Character c) { return c.other("cold_later") - c.other("cold_sooner"); }

    /** The Pain the body ignores on top of its Survival ({@code pain_ignored}, *Warrior* 10); nothing more with a Pain gene of T III+ (TODO 45). */
    static double painIgnored(Character c) { return c.painGain() <= 0.25 + 1e-9 ? 0 : c.other("pain_ignored"); }

    // ------------------------------------------------------------------ the hour (what no other clock owns)
    /**
     * One game hour of the genes: the days in bed and their clot, the heat's muscle breakdown at work, the sick gut's year. The news,
     * or null (called from {@link Hud#hour}).
     */
    static String hour(Character c, Random rnd) {
        if (c.dead) return null;
        StringJoiner j = new StringJoiner("; ");
        boolean abed = c.sleeping || c.brokenLegs > 0 || c.inArrest();
        c.bedHours = abed ? c.bedHours + 1 : 0;
        if (abed && c.other("clot") > 0 && c.bedHours >= BED_HOURS && Math.round(c.bedHours) % 24 == 0
                && 100 * rnd.nextDouble() < CLOT_PCT && !Feats.escapes(c)) {   // 04d §4: Lucky Escape against it
            c.add(new Character.Effect("A clot", "gene", "gene:clot", false, new int[]{0, 0, -2, 0, 0, 0, 0},
                    new java.util.LinkedHashMap<>(), CLOT_DAYS * 24, null, 100));
            j.add("thick blood after " + Math.round(c.bedHours / 24) + " days in bed: a clot, breathless, E −2 for a week");
        }
        if (c.other("heat_muscle") > 0 && !c.sleeping && (c.working || c.walking || c.fighting)
                && Rules.level(c.stageNow(Rules.Stat.HYPERTHERMIA)) >= HEAT_STAGE) {
            int d = 1 + rnd.nextInt(10), need = c.attrs(false)[Rules.E];
            if (d > need) {
                int hp = 1 + rnd.nextInt(6);
                c.hp -= hp;
                j.add("the heat breaks the muscle down (d10 " + d + " over Endurance " + need + "): HP −" + hp);
            }
        }
        if (c.other("gut_ill") > 0 && Math.round(c.clock) > 0 && Math.round(c.clock) % (long) Diseases.YEAR == 0
                && 100 * rnd.nextDouble() < GUT_YEAR_PCT * c.other("gut_ill") / 2 && !Feats.escapes(c)) {   // 04d §4: Lucky Escape against it
            c.add(new Character.Effect("A sick gut", "gene", "gene:gut", false, new int[]{0, 0, -1, 0, 0, 0, 0},
                    new java.util.LinkedHashMap<>(java.util.Map.of("food_need", 0.25)), GUT_MONTH, null, 100));
            j.add("the gut turns on itself: a month of E −1 and food × 1.25");
        }
        return j.length() == 0 ? null : j.toString();
    }

    // ------------------------------------------------------------------ food, drink and chems
    /** Tier I-II food's and Tier I water's rads × this (*Healthy liver* {@code food_harm}). */
    static double foodHarm(Character c) { return 1 - Math.min(0.9, c.other("food_harm")); }

    /** A bad meal's or a bad litre's roll × this (*Scavenger* {@code food_germs}). */
    static double foodGerms(Character c) { return 1 - Math.min(0.9, c.other("food_germs")); }

    /** A nose or a tongue puts a bad portion aside before it is eaten ({@code taste}, *Keen nose* and *Supertaster*): true = no harm at all. */
    static boolean tasted(Character c, Random rnd) {
        double k = c.other("taste");
        return k > 0 && rnd.nextDouble() < k;
    }

    /** Fresh milk feeds half and costs water (*Milk-intolerant* {@code milk}); 0 = it feeds as it should. */
    static double milkWater(Character c) { return c.other("milk") > 0 ? 10 : 0; }

    /**
     * A chem stage's hours × this: {@code chem_hours} (a liver that breaks it down fast) on its effect, {@code after_hours} (a racing
     * metabolism, a body that sheds an addiction) on the crash, the withdrawal and the dependence; {@code drink_harm} on a drink's own.
     */
    static double chemHours(Character c, int stage, String chem) {
        double k = stage == 0 ? c.other("chem_hours") : c.other("after_hours");
        if (stage > 0 && (Feats.SPIRITS.contains(chem) || "Beer".equals(chem))) k -= c.other("drink_harm");
        return Math.max(0.1, 1 + k);
    }

    /** This chem × this: {@code power:<chem>} +1 = twice as strong, −1 = nothing at all (the chem-response genes). */
    static double power(Character c, String chem) { return Math.max(0, 1 + c.other("power:" + chem)); }

    /** Its hours × this ({@code hours:<chem>}: a slow breakdown keeps it working). */
    static double hours(Character c, String chem) { return Math.max(0.1, 1 + c.other("hours:" + chem)); }

    /** Its addiction chance × this ({@code addiction:<chem>}, on top of the generic {@code addiction}). */
    static double addiction(Character c, String chem) { return Math.max(0, 1 + c.other("addiction:" + chem)); }

    /** A drink's flush (*Flusher*): an hour of C −1 with it, or "". */
    static String flush(Character c, Data.Chem ch) {
        if (c.other("flush") <= 0 || !Feats.SPIRITS.contains(ch.name()) && !ch.name().equals("Beer")) return "";
        c.add(new Character.Effect("Red face", "gene", "gene:flush", false, new int[]{0, 0, 0, -1, 0, 0, 0},
                new java.util.LinkedHashMap<>(), 1, null, 100));
        c.cues.add("chem");
        return " The face goes red at once: C −1 for the hour.";
    }

    /** A drug that the blood cannot bear (*G6PD-deficient* {@code sulfa}): the Blood it costs, or 0. */
    static double bloodCost(Character c, String drug) {
        double k = c.other("sulfa");
        return k > 0 && drug.equals("Sulfa") ? k * c.max(Rules.Stat.BLOOD) : 0;
    }

    // ------------------------------------------------------------------ the poison's sources
    /**
     * A poison's share that reaches the body by WHERE it came from (`04d`): {@code venom_nerve} (the paralysing kind does nothing),
     * {@code field_poison} (the farms' and the army's nerve poisons halved), {@code mouth_poison} (what is swallowed halved).
     * {@code source}: "nerve", "mouth", "venom" or "".
     */
    static double poisonShare(Character c, String source) {
        if (c == null || source == null || source.isEmpty()) return 1;
        if (source.equals("nerve")) {
            if (c.other("venom_nerve") > 0) return 0;
            return 1 - Math.min(0.9, c.other("field_poison"));
        }
        if (source.equals("mouth")) return 1 - Math.min(0.9, c.other("mouth_poison"));
        return 1;
    }

    /** The genes that take away a kind of poison, for the log: "" when none. */
    static String poisonText(Character c, String source) {
        double s = poisonShare(c, source);
        return s >= 1 ? "" : s <= 0 ? " Your nerves do not take it at all." : " Half of it never reaches you (" + Math.round(100 * (1 - s)) + " %).";
    }

    // ------------------------------------------------------------------ the senses
    /** Survival on a trail +this ({@code track}: a nose, a hunter's senses). */
    static double track(Character c) { return c == null ? 0 : c.other("track"); }

    /** Within so many blocks a heartbeat is heard through anything ({@code heartbeat}); 0 = none. */
    static double heartbeat(Character c) { return c == null ? 0 : c.other("heartbeat"); }

    /** Spotting a trap or an ambush +this ({@code spot}; {@code spot_f} only in a woman's eyes). */
    static double spot(Character c) { return c == null ? 0 : c.other("spot") + (c.female ? c.other("spot_f") : 0); }

    /** Taking a trap apart +this ({@code wires}: red and green are one colour to it). */
    static double wires(Character c) { return c == null ? 0 : c.other("wires"); }

    /** A scheme against us is found +this % more often ({@code true_faces}). */
    static double trueFaces(List<Character> cs) {
        double b = 0;
        for (Character c : cs) if (c != null && !c.dead) b = Math.max(b, c.other("true_faces"));
        return b;
    }

    /** A threat in a deal +this ({@code threaten}: horns and red skin). */
    static int threaten(Character c) { return c == null ? 0 : (int) Math.round(c.other("threaten")); }

    /** Nothing of his smell on the wind ({@code no_scent}): a beast that hunts by its nose notices him at half. */
    static boolean noScent(Character c) { return c != null && c.other("no_scent") > 0; }

    /** A spark in the forearm ({@code spark}): a match or a fuse lights in the wet. */
    static boolean spark(Character c) { return c != null && c.other("spark") > 0; }

    /** The free tags a gene gives beyond the three (*Watchers' arts* {@code free_tag}). */
    static int freeTags(Character c) { return c == null ? 0 : (int) Math.round(c.other("free_tag")); }

    /** Nerves that grow into what is fitted ({@code nerves}, TODO 46): an implant a tier better, a limb 10 % more, a graft twice as fast. */
    static boolean nerves(Character c) { return c != null && c.other("nerves") > 0; }

    /**
     * A factor key: the BEST of what the body carries, never a sum (two genes that both hold cancer off do not multiply: one gene a
     * slot, but a second slot's gene may carry the same key). 1 when nothing carries it.
     */
    private static double factor(Character c, String key) {
        if (c == null) return 1;
        double f = 1;
        for (Data.Gene g : c.tpl().genes()) {
            double v = g.other().getOrDefault(key, 1.0);
            if (v > 0 && v < f) f = v;
        }
        for (Character.Effect e : c.effects) {
            double v = e.other(key);
            if (v > 0 && v < f) f = v;
        }
        return f;
    }

    /** A key where the strongest counts, never a sum (a laced skeleton under dense bones: the better of the two). */
    static double best(Character c, String key) {
        if (c == null) return 0;
        double m = 0;
        for (Data.Gene g : c.tpl().genes()) m = Math.max(m, g.other().getOrDefault(key, 0.0));
        for (Character.Effect e : c.effects) m = Math.max(m, e.other(key));
        return m;
    }
}
