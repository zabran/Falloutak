package cz.lollywood.falloutak;

import java.util.Map;
import java.util.Random;
import java.util.StringJoiner;

/**
 * Eating and drinking (Marek 11-24, verbatim: *""should players eat and drink from their packs, using a food or water item?" - yes. Also,
 * inside base, we should already have system for water and food usage, so just go based on that."*).
 * <p>
 * Every tier feeds and quenches alike; the tiers differ by harm (`04` §3.9, RULED): Tier I both harms, Tier II one, Tier III clean,
 * Tier IV clean with a bonus. A portion of food is a light meal (8 points: a resting day's 24 = three light meals, `04` §3.3), a litre
 * of water 25 (§3.2); Survival's bonus × (1 + Survival / 100) strengthens both, never the rads (RULED). Plain water counts in full to
 * Advanced Dehydration, a quarter at Critical, a tenth at Deadly (§3.2, RULED). The rolls are `04b` §5's (RULED): spoiled food 10 % a
 * meal, raw meat 3 % (food poisoning), home-preserved food 0.1 % (botulism); the water table's germs a roll a day for 2 l (a river
 * below a town 10 %, a spring 3 %), then the disease by its shares. Out of the base a character eats and drinks from his pack (the
 * Actions menu); in the base the base's daily lot feeds him ({@link Production} draws it for everyone and {@link #baseDay} gives him
 * his share of its harm).
 */
final class Meals {
    private Meals() {}

    static final double PORTION = 8, LITRE = 25;
    /** `04k` round 2 (RULED 11-28): cooked meat's worth beside the potatoes' water and vitamin C in Food II R1 (New Vegas's steaks
     *  Strength +1): a meat meal Strength +1 for 2 hours [the hours EXAMPLE]. */
    static final String MEAT_MEAL = "Cooked meat";
    static final double MEAT_HOURS = 2;
    /** The two-headed deer's meat (`09d` §1): Food I R2, the delicacy. */
    static final String VENISON = "Two-headed venison";

    /** A food's own boost when eaten from the pack: an attribute +1 for {@link #MEAT_HOURS} hours, the same slot not stacking. */
    record Boost(String id, String what, int attr) {}

    /**
     * The foods whose worth in their row is a boost (the TTR's condition 1): cooked meat Strength (RULED 11-28); the venison Perception,
     * its two heads' watch (Marek 12-03: *"all food in T1R2 needs to be worth just as much. And it should bring some other
     * advantage."*; the attribute and the hours [mine, EXAMPLE]). Every Food I R2 name must be here (a test holds it). In the base the
     * day's lot is eaten by its row, without a boost (cooked meat's too).
     */
    static final Map<String, Boost> BOOSTS = Map.of(
            MEAT_MEAL, new Boost("food:meat", "A meat meal: Strength +1", Rules.S),
            "Field beans", new Boost("food:beans", "A bean meal: Endurance +1", Rules.E),   // TODO 96: slow to digest [m]; the row's worth as the meat's
            VENISON, new Boost("food:venison", "A delicacy: Perception +1", Rules.P));
    /** A7, TODO 8 (RULED 11-28: *"I would add some temporary attribute boost for them, like with the meat"*, *"The effect may be based
     *  on the meal."*): the proper hot meal (Food III R3) HP +5, the cold bar -10 % of its max, and its dish's attribute +1 for
     *  {@link #HOT_HOURS} h (one hot meal's boost at a time) [the dishes' attributes mine, EXAMPLE; an unnamed portion Endurance]. */
    static final double HOT_HP = 5, HOT_WARM = 0.10, HOT_HOURS = 4;
    static final Map<String, Boost> DISHES = Map.of(
            "Bramboračka", new Boost("food:hot", "A hot meal: Endurance +1", Rules.E),
            "Vepřo knedlo zelo", new Boost("food:hot", "A hot meal: Strength +1", Rules.S),
            "Bramboráky", new Boost("food:hot", "A hot meal: Agility +1", Rules.A),
            "Field ration", new Boost("food:hot", "A hot meal: Perception +1", Rules.P));
    /** A7, TODO 9 (RULED 11-28: *"it keeps indefinitely, the bonuses sound OK ... T4 should be better"*, EXAMPLE numbers): the 2040s
     *  rations (Food IV) feed x1.5, healing x1.5 and Endurance +1 for 8 h; R2 also rads -20 a portion; R3 also AP +1 and Pain felt -10
     *  for 4 h. */
    static final double RATION_FOOD = 1.5, RATION_HEAL = 0.5, RATION_HOURS = 8, RATION_RADS = 20, COMBAT_HOURS = 4;
    /** A7, TODO 3 (RULED 11-28: *"Basic is right"*): a portion's water in litres = its row's staple's own water less its salt's thirst
     *  (0.03 l a gram), by tier and rarity (`_tools/fallout_food_numbers.py --items` [R: the food tables]; the staples mine): I raw
     *  meat; II field potatoes, leached potatoes, the tins; III potatoes, jerky (the kept row), the hot meal, rice (the stores); IV the
     *  ration bar, the rad-binding ration, the ration bar. The watery foods count as partly dried: their row's (TODO 1). */
    static final double[][] FOOD_WATER = {{}, {0, 0.30, 0.30}, {0, 0.62, 0.64, 0.03}, {0, 0.62, 0.02, 0.075, 0.02}, {0, -0.03, 0.024, -0.03}};

    static double foodWater(int tier, int rarity) {
        if (tier < 1 || tier > 4) return 0;
        double[] r = FOOD_WATER[tier];
        return rarity >= 1 && rarity < r.length ? r[rarity] : r.length > 1 ? r[1] : 0;
    }

    /** 04b §5 (RULED), % a meal: spoiled food, raw meat or fish (food poisoning), home-preserved food (botulism). */
    static final double SPOILED = 10, RAW = 3, KEPT_BOTULISM = 0.1;
    /** 04b §5's water table (RULED), the germs' roll a day for 2 l: Tier I as a river below a town, Tier II as a spring. */
    static final double GERMS_T1 = 10, GERMS_T2 = 3;
    /** Rads: Tier I water +18 a litre (New Vegas's dirty water); Tier I and II food +3 a portion (04 §3.9). Tier II's rads (the 158th:
     *  *"The T2 should have a lot less"*) as bad as its spring's 3 % roll at the rate below (3 x 1.7 = 5): the water settled with clay
     *  and decanted before it is boiled or chlorinated (Kearny, NWSS ch. 8: settling takes most fallout particles, under 2 % of their
     *  radioactivity dissolves; boiling alone takes none) [inf]. */
    static final double RADS_WATER = 18, RADS_WATER_T2 = 5, RADS_FOOD = 3;
    /** The water's diseases on a failed germs' roll (04b §5: the river's shares; cholera only in an outbreak, the GM's). */
    static final Object[][] WATER_T1 = {{"Food poisoning", 60.0}, {"Dysentery", 20.0}, {"Hepatitis A", 8.0}, {"Typhoid", 7.0}};
    /** A spring's two [the shares mine]. */
    static final Object[][] WATER_T2 = {{"Food poisoning", 75.0}, {"Dysentery", 25.0}};
    /** A sewer's or a latrine's (the faecal diseases heavier) [the shares mine]. */
    static final Object[][] WATER_SEWER = {{"Food poisoning", 45.0}, {"Dysentery", 30.0}, {"Typhoid", 13.0}, {"Hepatitis A", 12.0}};
    /** A pond's or a flooded cellar's: the rats' leptospirosis (04b) [the shares mine]. */
    static final Object[][] WATER_CELLAR = {{"Food poisoning", 50.0}, {"Leptospirosis", 30.0}, {"Dysentery", 20.0}};

    /** A water's harms: the germs' roll (% a day for 2 l), rads a litre, the diseases on a failed roll. */
    record Source(double germs, double rads, Object[][] mix) {}

    /**
     * The water sources as names of the water rows, each with its own harms, for the water carried (04b §4, RULED 11-28 to me: in the
     * base a row is one item and the player picks the name he takes out). A row's names form a vector with no name better in every
     * harm than another (THE TTR's condition 1: each taken for the harm its drinker bears best), and each Water I name about as bad
     * as Dirty water by 1 % a day = 1.7 rads a litre [mine], each Water II name as bad as Filtered water; hotter water (the first black rain, a reactor's pond) is no drinking
     * water: the GM's rads as a hazard [the numbers EXAMPLE].
     */
    static final Map<String, Source> SOURCES = new java.util.LinkedHashMap<>();
    static {
        SOURCES.put("Dirty water", new Source(GERMS_T1, RADS_WATER, WATER_T1));        // a river below a town
        SOURCES.put("Sewer water", new Source(25, 0, WATER_SEWER));                    // a sewer or a latrine
        SOURCES.put("Cellar water", new Source(8, 20, WATER_CELLAR));                  // a pond or a flooded cellar, the fallout washed in
        SOURCES.put("Black rain water", new Source(2, 36, WATER_T2));                  // the autumn's black rain, caught
        SOURCES.put("Crater-lake water", new Source(1, 40, WATER_T2));                 // a crater's lake
        SOURCES.put("Boiled water", new Source(0, RADS_WATER_T2, WATER_T2));           // settled, decanted, boiled: the germs gone, a little of the rads stays
        SOURCES.put("Chlorinated water", new Source(0, RADS_WATER_T2, WATER_T2));
        SOURCES.put("River water", new Source(2, 2, WATER_T2));                        // a river above any settlement (Marek: T2)
        SOURCES.put("Filtered water", new Source(GERMS_T2, 0, WATER_T2));              // the rads gone, a spring's roll stays
    }

    /**
     * RULED 12-08 (3) (*"herbal and tannin teas - these seems simple, so do them."*; TODO 4's rule: tea is water, a litre gives its
     * chem's dose): a brew = a water name that is a chem's (the folk teas, Water II R2), brewed in boiling water; null = no brew.
     */
    /** A7, TODO 4 (RULED 11-28: *"rare water with chem dose"*): a drink's chem when it is not its own name's (the folk teas' and ersatz
     *  coffee's are): coffee, tea and Kofola a Caffeine dose a litre, beer an Alcohol one. */
    static final Map<String, String> DRINK_CHEM = Map.of("Coffee", "Caffeine", "Tea", "Caffeine", "Kofola", "Caffeine", "Beer", "Alcohol");
    static Data.Chem brew(String name) {
        return name == null || name.isEmpty() ? null : Data.CHEMS.get(DRINK_CHEM.getOrDefault(name, name));
    }

    /** A7, TODO 10 (RULED 11-28: *"slightly faster healing for the mineral water T3 and T4"*, EXAMPLE numbers): mineral water (Water
     *  III R3) healing x1.1 for a day a litre and half a dose of rehydration salts; the 2040s electrolyte water (Water IV) x1.2 and the
     *  salts in full. */
    static final String MINERAL = "Mineral water";
    static final double MINERAL_HEAL = 0.1, ELECTROLYTE_HEAL = 0.2, MINERAL_HOURS = 24, ORS_RUNS = -0.5, ORS_HOURS = 6;

    /** A litre's minerals: healing x(1 + heal) for {@link #MINERAL_HOURS}, and {@code ors} doses of the salts; null = none. */
    static double[] minerals(int tier, String name) {
        if (tier >= 4) return new double[]{ELECTROLYTE_HEAL, 1};
        return tier == 3 && MINERAL.equals(name) ? new double[]{MINERAL_HEAL, 0.5} : null;
    }

    static String mineralText(double[] m) {
        return "healing x" + Txt.f(1 + m[0]) + " for " + Txt.f(MINERAL_HOURS) + " h, " + (m[1] >= 1 ? "a dose" : "half a dose")
                + " of rehydration salts (the runs' water loss " + Txt.f(-ORS_RUNS * m[1] * 100) + " % less for " + Txt.f(ORS_HOURS) + " h)";
    }

    /** A litre's harms by its name, or by its tier (I Dirty water, II filtered unless boiled; a brew boiled); null = clean. */
    static Source source(int tier, String name) {
        Source s = name == null ? null : SOURCES.get(name);
        if (s != null) return s;
        if (tier <= 2 && brew(name) != null) return SOURCES.get("Boiled water");
        return switch (tier) {
            case 1 -> SOURCES.get("Dirty water");
            case 2 -> SOURCES.get(boiled(name) ? "Boiled water" : "Filtered water");
            default -> null;
        };
    }

    /** The same, with what a man on the plate adds (the 212th). */
    static String foodText(int tier, int rarity, String name) { return harmText("Food", tier, rarity, name) + Flesh.text(name); }

    /** The tier a named food or water is MADE at (the catalogue's), so a stale portion is known by its name; 0 if unknown. */
    static int homeTier(String type, String name) {
        Production.ItemType ty = Production.TYPES.get(type);
        if (ty == null || name == null || name.isEmpty()) return 0;
        for (Production.Named n : ty.items) if (n.name.equals(name)) return n.tier;
        return 0;
    }

    /** Can he drink: a synthetic body drinks nothing; a disease's stage may keep water down (04b: an IV only). Null = yes. */
    static String cannotDrink(Character c) {
        if (c.dead) return "dead";
        if ("power".equals(c.tpl().needs())) return "a synthetic body drinks nothing";
        if (c.other("no_drink") > 0) return "cannot keep water down (a disease's stage): only an IV gets water in";
        return null;
    }

    /** Can he eat: a synthetic body's food is its power (a charging point). Null = yes. */
    static String cannotEat(Character c) {
        if (c.dead) return "dead";
        if ("power".equals(c.tpl().needs())) return "a synthetic body eats nothing: its food is its power (a charging point)";
        if (Bodies.bloodOnly(c)) return "your body takes only blood";
        return null;
    }

    /** What a portion or a litre does, for the menu's line. */
    static String harmText(String type, int tier, int rarity, String name) {
        int home = homeTier(type, name);
        if (type.equals("Water")) {
            Source w = tier <= 2 ? source(tier, name) : null;
            if (w == null) {
                StringJoiner t = new StringJoiner("; ");
                t.add("clean");
                Data.Chem ch = brew(name);
                if (ch != null) t.add("a litre = a dose of " + ch.name());
                double[] m = minerals(tier, name);
                if (m != null) t.add(mineralText(m));
                return t.toString();
            }
            if (brew(name) != null) return "+" + Txt.f(w.rads()) + " rads a litre (brewed: the germs gone); a litre = a dose of " + brew(name).name();
            if (w.germs() <= 0) return "+" + Txt.f(w.rads()) + " rads a litre (" + (name != null && name.startsWith("Chlorinated") ? "chlorinated" : "boiled") + ": the germs gone)";
            return (w.rads() > 0 ? "+" + Txt.f(w.rads()) + " rads a litre and the germs' roll (" : "the germs' roll (") + Txt.f(w.germs()) + " % a day)"
                    + (w.rads() > 0 ? "" : ", no rads") + (w.mix() == WATER_CELLAR ? ", leptospirosis among them" : "");
        }
        return switch (tier) {
            case 1 -> "+3 rads and food poisoning " + (raw(home) ? RAW : SPOILED) + " %";
            case 2 -> home >= 3 ? "stale: food poisoning " + SPOILED + " %, no rads" : "+3 rads" + (name != null && BOOSTS.containsKey(name) ? "; " + BOOSTS.get(name).what() + " for " + Txt.f(MEAT_HOURS) + " h" : "");
            case 3 -> rarity == 3 ? "clean, a hot meal: HP +" + Txt.f(HOT_HP) + ", warms, " + DISHES.getOrDefault(name, DISHES.get("Bramboračka")).what().replace("A hot meal: ", "") + " for " + Txt.f(HOT_HOURS) + " h"
                    : rarity >= 2 ? "clean, home-preserved: botulism " + KEPT_BOTULISM + " %" : "clean";
            default -> "clean, keeps indefinitely: Food x" + Txt.f(RATION_FOOD) + ", healing x" + Txt.f(1 + RATION_HEAL) + " and Endurance +1 for "
                    + Txt.f(RATION_HOURS) + " h" + (rarity == 2 ? ", rads -" + Txt.f(RATION_RADS) : rarity >= 3 ? ", AP +1 and Pain felt -10 for " + Txt.f(COMBAT_HOURS) + " h" : "");
        };
    }

    private static boolean raw(int home) { return home == 1; }
    private static boolean boiled(String name) { return name != null && (name.startsWith("Boiled") || name.startsWith("Chlorinated")); }

    /** He eats one portion from his pack. */
    static String eat(Character c, int tier, int rarity, String name, Random rnd) { return eat(c, tier, rarity, name, rnd, true); }

    /** One portion; {@code water}: its water into his bar now (the pack), or not (the base counts the day's against its litres). */
    static String eat(Character c, int tier, int rarity, String name, Random rnd, boolean water) {
        String no = cannotEat(c);
        if (no != null) return "! " + no;
        double surv = 1 + c.skill("Survival") / 100;
        double got = PORTION * surv * (tier >= 4 ? RATION_FOOD : 1) * BeastGifts.fed(c, name);   // TODO 272: what grew feeds a meat eater by half
        bump(c, Rules.Stat.FOOD, got);
        c.bloodMeal = false;   // TODO 51: blood again after it
        StringJoiner j = new StringJoiner("; ");
        double wg = water ? foodWater(tier, rarity) * LITRE * surv : 0;   // A7, TODO 3: its own water less its salt's thirst
        if (wg != 0) bump(c, Rules.Stat.WATER, wg);
        j.add("Ate " + (name.isEmpty() ? "Food " + Rules.roman(tier) : name) + ": Food +" + Math.round(got)
                + (Math.abs(wg) >= 0.5 ? ", Water " + (wg > 0 ? "+" : "") + Math.round(wg) : ""));
        int home = homeTier("Food", name);
        boolean named = home > 0;
        if (!named) home = tier;
        // TODO 269: fresh milk feeds half and costs water to a body that cannot take it
        if (Genes.milkWater(c) > 0 && name != null && name.toLowerCase(java.util.Locale.ROOT).endsWith("milk")) {
            bump(c, Rules.Stat.FOOD, -got / 2);
            bump(c, Rules.Stat.WATER, -Genes.milkWater(c));
            j.add("the milk does not agree with you: half of it feeds, and " + Math.round(Genes.milkWater(c)) + " water goes with it");
        }
        Boost bo = BOOSTS.get(name);
        if (bo != null) {   // the TTR's condition 1 (Marek 11-28: "Should cooked meat get Strength +1 for 2 hours - yes"; 12-03 the venison)
            int[] special = new int[7];
            special[bo.attr()] = 1;
            c.add(new Character.Effect(bo.what(), "food", bo.id(), false, special, new java.util.LinkedHashMap<>(), MEAT_HOURS, null, 100));
            j.add(bo.what().substring(bo.what().indexOf(": ") + 2) + " for " + Txt.f(MEAT_HOURS) + " h");
        }
        Flesh.eaten(c, name, j, rnd);   // the 212th
        if (Capers.rule("meal") && c.hp > 0 && c.hp < c.hpMax()) { int was = c.hp; c.hp = Math.min(c.hpMax(), c.hp + Capers.MEAL_HP); j.add("HP +" + (c.hp - was)); }   // Rules First
        if (tier == 3 && rarity == 3) hotMeal(c, name, j);
        if (tier >= 4) ration(c, rarity, j);
        switch (tier) {
            case 1 -> { rads(c, RADS_FOOD, j); roll(c, "Food poisoning", named && raw(home) ? RAW : SPOILED, j, rnd); }
            case 2 -> { if (home >= 3) roll(c, "Food poisoning", SPOILED, j, rnd); else rads(c, RADS_FOOD, j); }
            case 3 -> { if (rarity >= 2) roll(c, "Botulism", KEPT_BOTULISM, j, rnd); }
            default -> { }
        }
        return j.toString();
    }

    /** A7, TODO 8: a hot meal's HP, warmth and its dish's boost. */
    static void hotMeal(Character c, String name, StringJoiner j) {
        int hp0 = c.hp;
        c.hp = Math.max(c.hp, Math.min(c.hpMax(), c.hp + (int) HOT_HP));
        double cold = c.survival.getOrDefault(Rules.Stat.HYPOTHERMIA, 0.0);
        if (cold > 0) c.survival.put(Rules.Stat.HYPOTHERMIA, Math.max(0, cold - HOT_WARM * c.max(Rules.Stat.HYPOTHERMIA)));
        Boost bo = DISHES.getOrDefault(name, DISHES.get("Bramboračka"));
        int[] special = new int[7];
        special[bo.attr()] = 1;
        c.add(new Character.Effect(bo.what(), "food", bo.id(), false, special, new java.util.LinkedHashMap<>(), HOT_HOURS, null, 100));
        j.add("a hot meal: HP +" + (c.hp - hp0) + ", warmer, " + bo.what().substring(bo.what().indexOf(": ") + 2) + " for " + Txt.f(HOT_HOURS) + " h");
    }

    /** A7, TODO 9: a 2040s ration's healing and Endurance, the rad-binding's rads, the combat ration's AP and Pain. */
    static void ration(Character c, int rarity, StringJoiner j) {
        int[] special = new int[7];
        special[Rules.E] = 1;
        c.add(new Character.Effect("A 2040s ration", "food", "food:ration", false, special,
                new java.util.LinkedHashMap<>(Map.of("heal_factor", RATION_HEAL)), RATION_HOURS, null, 100));
        j.add("a 2040s ration: healing x" + Txt.f(1 + RATION_HEAL) + " and Endurance +1 for " + Txt.f(RATION_HOURS) + " h");
        if (rarity == 2) {
            double r = c.survival.getOrDefault(Rules.Stat.RADS, 0.0);
            c.survival.put(Rules.Stat.RADS, Math.max(0, r - RATION_RADS));
            j.add("rads -" + Txt.f(Math.min(r, RATION_RADS)) + " (bound)");
        }
        if (rarity >= 3) {
            c.add(new Character.Effect("A combat ration", "food", "food:combat", false, new int[7],
                    new java.util.LinkedHashMap<>(Map.of("ap", 1.0, "pain_felt", -10.0)), COMBAT_HOURS, null, 100));
            j.add("AP +1, Pain felt -10 for " + Txt.f(COMBAT_HOURS) + " h");
        }
    }

    /** 04 §3 (RULED): by mouth at most 1.25 l an hour (the UK MoD's ceiling): a litre every 48 game minutes. */
    static final double DRINK_GAP = 1 / 1.25;

    /** The game hours until the next litre may be drunk (0 = now). */
    static double drinkWait(Character c) { return Math.max(0, DRINK_GAP - (c.now() - c.lastDrinkAt)); }

    static String drinkWaitText(Character c) {
        return "the stomach takes at most 1.25 l an hour: the next litre in " + Math.max(1, Math.round(drinkWait(c) * 60)) + " min";
    }

    /** He drinks a litre from his pack. */
    static String drink(Character c, int tier, String name, Random rnd) {
        String no = cannotDrink(c);
        if (no != null) return "! " + no;
        if (drinkWait(c) > 1e-9) return "! " + drinkWaitText(c);
        c.lastDrinkAt = c.now();
        double got = LITRE * (1 + c.skill("Survival") / 100) * plainWaterShare(c);
        bump(c, Rules.Stat.WATER, got);
        StringJoiner j = new StringJoiner("; ");
        j.add("Drank a litre of " + (name.isEmpty() ? "Water " + Rules.roman(tier) : name) + ": Water +" + Math.round(got)
                + (plainWaterShare(c) < 1 ? " (too dry for plain water to count in full: rehydration salts or an IV)" : ""));
        Source w = tier <= 2 ? source(tier, name) : null;   // 04b §4: the name's own harms (0.124.0)
        if (w != null) {
            if (w.rads() > 0) rads(c, w.rads(), j);
            if (w.germs() > 0) germs(c, w.germs(), 1, w.mix(), j, rnd);
        }
        Data.Chem ch = brew(name);   // 12-08 (3): a brew's litre is its chem's dose
        if (ch != null) j.add(c.dose(ch, rnd));
        double[] m = minerals(tier, name);
        if (m != null) {   // A7, TODO 10: the faster healing, and the salts (the runs' water loss)
            c.add(new Character.Effect(tier >= 4 ? "Electrolyte water" : MINERAL, "food", "water:minerals", false, new int[7],
                    new java.util.LinkedHashMap<>(Map.of("heal_factor", m[0])), MINERAL_HOURS, null, 100));
            c.add(new Character.Effect("Minerals: rehydration", "food", "water:ors", false, new int[7],
                    new java.util.LinkedHashMap<>(Map.of("runs", ORS_RUNS * m[1])), ORS_HOURS, null, 100));
            j.add(mineralText(m));
        }
        return j.toString();
    }

    /** 04 §3.2 (RULED): plain water counts in full to Advanced Dehydration, a quarter at Critical, a tenth at Deadly. */
    static double plainWaterShare(Character c) {
        int lv = Diseases.level(Rules.stage(Rules.Stat.WATER, c.survival.getOrDefault(Rules.Stat.WATER, c.max(Rules.Stat.WATER)), c.max(Rules.Stat.WATER)));
        return plain(lv);
    }

    /** The same by the Dehydration stage's level (0 fine .. 4 Deadly): the animals' that come along too ({@link Company}). */
    static double plain(int level) { return level >= 4 ? 0.1 : level == 3 ? 0.25 : 1; }

    /**
     * A day in the base for a character (Marek 11-24, verbatim: *"technically, we should simulate how each person eats in there, because
     * Survival adds bonus to how much people gain from food. And other genes etc. also change that."*): what he lost in 24 hours by
     * his own body (the template's and the genes' factors, the effects: {@link Character#hourly}) plus what his bar lacks, in portions
     * and litres of HIS size (× (1 + Survival / 100); plain water's share when he is very dry), taken from the base's store one by one
     * in the base's order (the filtration's spare clean water first), each with its own harm; the parts carried to the next day. If
     * the store runs out, the bar loses what the day's hold gave him and falls from then on ({@code baseShortFood}).
     */
    static String baseDay(Character c, Production pr, Base base, Random rnd) {
        if (c.dead) return null;
        StringJoiner j = new StringJoiner("; ");
        double rads0 = c.survival.getOrDefault(Rules.Stat.RADS, 0.0);
        double surv = 1 + c.skill("Survival") / 100;
        int[] ateTier = new int[5], drankTier = new int[5];
        int vitaminC = 0;   // the 144th: the portions with vitamin C (Tier III-IV, not the shelter's sealed stores, Food III R4)
        double foodLitres = 0;   // A7, TODO 3: the day's portions' water, drunk the less
        if (cannotEat(c) == null) {
            double gain = PORTION * surv, need = dayNeed(c, Rules.Stat.FOOD) / gain;
            double lack = Math.max(0, c.max(Rules.Stat.FOOD) - c.survival.getOrDefault(Rules.Stat.FOOD, c.max(Rules.Stat.FOOD))) / gain;
            double owed = need + c.mealCarry;
            int n = (int) Math.floor(owed + 1e-9), extra = (int) Math.floor(lack + 1e-9);
            c.mealCarry = owed - n;
            c.baseShortFood = false;
            for (int k = 0; k < n + extra; k++) {
                int[] tr = pr.takeMeal(base, pr.vitDue && vitaminC == 0);
                if (tr == null) {
                    int missed = Math.min(n, n + extra - k);   // the day's own portions not had: the hold gave them, take them back
                    bump(c, Rules.Stat.FOOD, -missed * gain);
                    c.baseShortFood = true;
                    j.add("the store had no food for " + (n + extra - k) + " of your " + (n + extra) + " portions (short)");
                    break;
                }
                ateTier[tr[0]]++;
                if (Vitamins.holds(tr[0], tr[1])) vitaminC++;
                foodLitres += foodWater(tr[0], tr[1]);
                String r = eat(c, tr[0], tr[1], "", rnd, false);
                if (r.contains("CAUGHT")) j.add(r.substring(r.indexOf("; ") + 2));
            }
        }
        if (Bodies.bloodOnly(c)) { String h = Bodies.homeDay(c, pr); if (h != null) j.add(h); }   // TODO 51
        String noDrink = cannotDrink(c);
        if (noDrink == null) {
            double gain = LITRE * surv * plainWaterShare(c), need = dayNeed(c, Rules.Stat.WATER) / Math.max(1e-9, LITRE * surv);
            double lack = Math.max(0, c.max(Rules.Stat.WATER) - c.survival.getOrDefault(Rules.Stat.WATER, c.max(Rules.Stat.WATER))) / Math.max(1e-9, gain);
            double owed = Math.max(0, need + c.drinkCarry - foodLitres);
            int n = (int) Math.floor(owed + 1e-9), extra = (int) Math.ceil(lack - 1e-9);
            c.drinkCarry = owed - n;
            c.baseShortWater = false;
            for (int k = 0; k < n + extra; k++) {
                int t = pr.takeDrink(base);
                if (t == 0) {
                    int missed = Math.min(n, n + extra - k);
                    bump(c, Rules.Stat.WATER, -missed * LITRE * surv);
                    c.baseShortWater = true;
                    j.add("the base had no water for " + (n + extra - k) + " of your " + (n + extra) + " l (short)");
                    break;
                }
                drankTier[t]++;
                String r = drink(c, t, "", rnd);
                if (r.contains("CAUGHT")) j.add(r.substring(r.indexOf("; ") + 2));
            }
        } else if (!noDrink.startsWith("a synthetic")) j.add("cannot drink: " + noDrink);
        StringJoiner what = new StringJoiner(", ");
        for (int t = 4; t >= 1; t--) if (ateTier[t] > 0) what.add(ateTier[t] + " Food " + Rules.roman(t));
        for (int t = 4; t >= 1; t--) if (drankTier[t] > 0) what.add(drankTier[t] + " l of Tier " + Rules.roman(t));
        // 04b §3c (the shelter only, RULED round 10): a portion of Tier III or IV food = a vitamin C day; the 144th: not the shelter's
        // sealed stores (Food III R4: rice, flour, dried beans, grain, tins), round 9's stores having none
        if (pr.prologue || c.scurvy > 0) {   // TODO 2: vitamin C only in the shelter prologue; or his own tablet, the kitchen's sprouts, its tablet
            String sc = Conditions.scurvyDay(c, !pr.prologue || vitaminC > 0 || c.now() - c.vitaminAt <= 24 || pr.vit.sprouting(base) || pr.vitDue && pr.vit.give(1) > 0, rnd);
            if (sc != null) j.add(sc);
        }
        double rads = c.survival.getOrDefault(Rules.Stat.RADS, 0.0) - rads0;
        if (rads > 1e-9) what.add("+" + Diseases.f(rads) + " rads");
        if (what.length() > 0) j.add("you ate and drank " + what);
        return j.length() == 0 ? null : "The base's day: " + j;
    }

    /** What his body loses in 24 hours as it is now (his template, genes, effects, the sweat), never less than 0. */
    static double dayNeed(Character c, Rules.Stat st) {
        boolean bf = c.baseFood, bw = c.baseWater;
        c.baseFood = c.baseWater = false;
        try { return Math.max(0, -c.hourly(st) * 24); } finally { c.baseFood = bf; c.baseWater = bw; }
    }

    /** The base's people by their species: the average food and water factor of their templates (a synthetic body 0 and 0). */
    static void npcFactors(Production pr, java.util.List<Population.Person> people) { npcFactors(pr, people, g -> 0); }

    /**
     * The same with each person's group's Survival (Marek 11-24, verbatim: *"groups exist mostly for the skills values, so please add
     * it."*): a portion and a litre give him × (1 + Survival / 100), as for a character, so he needs that much less.
     */
    static void npcFactors(Production pr, java.util.List<Population.Person> people, java.util.function.ToDoubleFunction<String> survivalOf) {
        double f = 0, w = 0;
        int n = 0;
        java.util.Map<String, Double> surv = new java.util.HashMap<>();
        for (Population.Person p : people) {
            Data.Template t = Data.TEMPLATES.getOrDefault(p.species, Data.TEMPLATES.get("Human"));
            if (t == null) continue;
            boolean power = "power".equals(t.needs());
            double gain = 1 + Math.max(0, surv.computeIfAbsent(p.group == null ? "" : p.group, g -> g.isEmpty() ? 0 : survivalOf.applyAsDouble(g))) / 100;
            f += power ? 0 : t.foodFactor() / gain;
            w += power ? 0 : t.waterFactor() / gain;
            n++;
        }
        pr.mealFactor = n == 0 ? 1 : f / n;
        pr.drinkFactor = n == 0 ? 1 : w / n;
    }

    /**
     * TODO 65: the same over the rows and every group's heads (a head of his group's statblock's template), less those away on a trip.
     */
    static void npcFactors(Production pr, Population pop, java.util.function.Function<String, Character> statblock,
                           java.util.function.ToDoubleFunction<String> survivalOf, java.util.Set<String> away) {
        java.util.List<Population.Person> all = new java.util.ArrayList<>(pop.people);
        int small = 0;
        for (Population.Group g : pop.groups) {
            int n = g.heads;
            for (int k = 1; k <= g.heads; k++) if (away.contains(Population.headId(g.name, k))) n--;
            if (n <= 0) continue;
            Character sb = statblock.apply(g.name);
            Population.Person like = new Population.Person();
            like.group = g.name;
            like.species = sb == null ? "Human" : sb.tpl().name();
            for (int k = 0; k < n; k++) all.add(like);
            small += Math.min(n, g.young.size());   // TODO 191: a child eats less
        }
        npcFactors(pr, all, survivalOf);
        if (small > 0) pr.mealFactor *= 1 - (1 - Children.EATS) * small / all.size();
    }

    /** The chance of at least one hit in q meals of p % each. */
    static double chance(double pct, double q) { return 100 * (1 - Math.pow(1 - pct / 100, q)); }

    private static void rads(Character c, double rads, StringJoiner j) {
        if (rads <= 0) return;
        // TODO 59; TODO 269: a healthy liver takes a quarter of a poor tier's harm away
        double got = rads * (Feats.is(c, "Lead Belly") ? 0.5 : 1) * Genes.foodHarm(c) * (1 - Math.min(100, c.resistances()[1]) / 100);
        if (got <= 0) return;
        c.survival.put(Rules.Stat.RADS, Math.min(2000, c.survival.getOrDefault(Rules.Stat.RADS, 0.0) + got));
        j.add("+" + Diseases.f(got) + " rads");
    }

    private static void roll(Character c, String disease, double pct, StringJoiner j, Random rnd) {
        if (pct <= 0 || Feats.is(c, "Survivalist")) return;   // TODO 59: he eats anything
        if (Feats.is(c, "Lead Belly")) pct /= 2;
        if (Genes.tasted(c, rnd)) { j.add("you taste what is wrong with it and put it aside"); return; }   // TODO 269: a nose, a tongue
        pct *= Genes.foodGerms(c);   // TODO 269: a gut used to carrion
        String r = Diseases.expose(c, disease, pct, false, false, rnd);
        if (r.contains("CAUGHT")) j.add(r);
    }

    /** The water's germs: a roll a day for 2 l (`pctDay`), then the disease by its shares, its own roll × (1 − resistance). */
    static void germs(Character c, double pctDay, double litres, Object[][] mix, StringJoiner j, Random rnd) {
        if (Genes.tasted(c, rnd)) { j.add("you taste it and spit it out"); return; }   // TODO 269: a nose, a tongue
        if (100 * rnd.nextDouble() >= chance(pctDay, litres / 2) * Genes.foodGerms(c) || Feats.escapes(c)) return;
        double total = 0;
        for (Object[] m : mix) total += (Double) m[1];
        double u = total * rnd.nextDouble();
        for (Object[] m : mix) {
            u -= (Double) m[1];
            if (u < 0) { roll(c, (String) m[0], 100, j, rnd); return; }
        }
    }

    static void bump(Character c, Rules.Stat st, double v) {
        c.survival.put(st, Math.max(0, Math.min(c.max(st), c.survival.getOrDefault(st, c.max(st)) + v)));
    }
}
