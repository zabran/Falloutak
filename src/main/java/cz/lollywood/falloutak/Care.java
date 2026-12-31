package cz.lollywood.falloutak;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * THE WAYS TO HELP, condition by condition (`04e-CARE.md`, RULED the 274th, 2026-12-31; the poison's own are {@link Poison}, the wounds'
 * {@link Wounds}, the diseases' {@link Diseases}). Marek, the 273rd: *"for every medical issues, we thought of multiple possible ways
 * that doctor (or even unskilled person) can try to help and each works differently and realistically"*; the 274th on the conditions
 * that had none: *"I agree with all your ideas."*
 * <ul>
 *   <li><b>Everything that lasts is an EFFECT in its own slot</b> (its hours on the sheet): no new stored value ({@code StoredValuesTest}).</li>
 *   <li><b>What the place gives is free</b> (the 274th): a blanket is any Textile or spare piece and is not spent; a drink is hot by any
 *   heat source, a drip warm or cool by one; shade is the sunlight; wet cloths and a bath take water; sticks and rags are found where he
 *   lies; a feeding tube and an ear patch cost nothing.</li>
 *   <li><b>Three ways to each condition</b> where there are three: what anyone can do, what a medic can do, what a thing does.</li>
 * </ul>
 * [the numbers mine, EXAMPLE]
 */
final class Care {
    private Care() {}

    /** The checks [EXAMPLE, as the plugin's other first aid]: the simple hands 20, the ear and the tube 20, a drip 40, the frozen part 30, the taper 30. */
    static final int SET_NEED = 20, TUBE_NEED = 20, EAR_NEED = 20, DRIP_NEED = 40, TRIM_NEED = 30, TAPER_NEED = 30, BIND_NEED = 40;
    /** The slots. */
    static final String WRAP = "treatment:wrap", HUDDLE = "treatment:huddle", WARM = "treatment:warm", SHADE = "treatment:shade",
            WET = "treatment:wet", FAN = "treatment:fan", COOL = "treatment:cool", CHILL = "treatment:chill", ROUGH = "treatment:rough",
            CAST = "treatment:cast", CRUTCH = "treatment:crutch", NURSED = "treatment:nursed", HELD_UP = "treatment:held-up",
            WATCHED = "treatment:watched", TAPER = "treatment:taper", FROST = "treatment:frost-window";
    /** What each lasts, hours. */
    static final double WRAP_H = 6, HUDDLE_H = 2, WARM_H = 6, SHADE_H = 6, WET_H = 4, FAN_H = 2, CHILL_H = 1, COOL_H = 6,
            NURSE_H = 24, HELD_H = 24, WATCH_H = 24, TAPER_H = 24, FROST_H = 1, MERCURY_FADE = 90 * 24, MERCURY_BOUND = 14 * 24;
    /** How much each takes off: the gains halved; the points an hour; a hot drink and a cold bath at once. */
    static final double HALF = -0.5, HUDDLE_OFF = 2, WARM_OFF = 3, WET_OFF = 2, FAN_OFF = 1, COOL_OFF = 3, DRINK = 15, BATH = 20, CHILL_ON = 1;
    /** A rough splint knits half again as slowly, a cast a third faster (the splint's own 6 weeks: {@link Character#SPLINT_HOURS}). */
    static final double ROUGH_SLOW = 0.5, CAST_FAST = -1.0 / 3;

    /** What the place and his pack give the carer (the menu reads the world, the rules never do). */
    record Place(boolean heat, boolean water, boolean wrap, boolean sticks, boolean sun) {
        static final Place NONE = new Place(false, false, false, false, false);
    }

    // ------------------------------------------------------------------ what each condition is, in the bars' own words
    /** The bar has a stage of its own now (Minor and worse). */
    static boolean has(Character c, Rules.Stat st) { return Rules.stage(st, c.survival.getOrDefault(st, 0.0), c.max(st)) != null; }

    /** Critical, Deadly or Fatal of this bar. */
    static boolean grave(Character c, Rules.Stat st) {
        String s = Rules.stage(st, c.survival.getOrDefault(st, 0.0), c.max(st));
        return s != null && (s.startsWith("Critical") || s.startsWith("Deadly") || s.startsWith("Fatal"));
    }

    /** He cannot drink or eat by himself: asleep, unconscious or in clinical death. */
    static boolean cannotSwallow(Character c) { return c.sleeping || c.unconscious() || c.inArrest(); }

    static boolean frozen(Character c) { return c.inSlot(FROST) != null; }

    static boolean earHurt(Character c) { return c.burstEars() > 0 || c.lastingEarLoss; }

    static Character.Effect tremor(Character c) { return c.inSlot("disease:mercury"); }

    /** The acts that make sense on this body here (the menu's; a limb act carries its limb). */
    static List<String> acts(Character c, Place at) {
        List<String> l = new ArrayList<>();
        if (c.dead) return l;
        if (has(c, Rules.Stat.HYPOTHERMIA)) {
            if (at.wrap() && c.inSlot(WRAP) == null) l.add("wrap");
            if (c.inSlot(HUDDLE) == null) l.add("huddle");
            if (at.heat() && at.water() && !cannotSwallow(c)) l.add("hot drink");
            if (c.inSlot(WARM) == null) l.add("warm drip");
        }
        if (has(c, Rules.Stat.HYPERTHERMIA)) {
            if (at.sun() && c.inSlot(SHADE) == null) l.add("shade");
            if (at.water() && c.inSlot(WET) == null) l.add("wet cloths");
            if (c.inSlot(FAN) == null) l.add("fan him");
            if (at.water()) l.add("cold bath");
            if (c.inSlot(COOL) == null) l.add("cool drip");
        }
        if (frozen(c)) {
            if (at.heat() && at.water()) l.add("thaw");
            l.add("trim the dead part");
        }
        if (c.brokenLegs > c.splints.size() && at.sticks()) l.add("sticks and rags");
        if (c.brokenLegs > 0) {
            if (c.inSlot(CRUTCH) == null) l.add("a crutch");
            if (c.inSlot(ROUGH) != null) l.add("set the bone");
            if (c.inSlot(CAST) == null) l.add("a cast");
        }
        if (has(c, Rules.Stat.RADS)) {
            if (c.inSlot(NURSED) == null) l.add("nurse him");
            if (grave(c, Rules.Stat.RADS) && c.inSlot(HELD_UP) == null) l.add("hold him up");
        }
        if (!c.addictions.isEmpty()) {
            if (c.inSlot(WATCHED) == null) l.add("watch him");
            if (c.inSlot(TAPER) == null) l.add("a taper");
        }
        if (cannotSwallow(c)) {
            if (at.water()) l.add("wet his lips");
            l.add("a feeding tube");
            l.add("a drip");
        }
        if (earHurt(c)) l.add("an ear patch");
        if (c.riotSore() && at.water()) l.add("rinse his eyes");
        if (tremor(c) != null && tremor(c).hoursLeft() > MERCURY_BOUND) l.add("bind the tremor");
        return l;
    }

    static String actText(String act) {
        return switch (act) {
            case "wrap" -> "dry clothes and a blanket (any textile or a spare piece, not spent): the cold he takes halved for " + h(WRAP_H);
            case "huddle" -> "lie beside him: the cold falls " + (int) HUDDLE_OFF + " an hour for " + h(HUDDLE_H) + "; YOU take the cold instead";
            case "hot drink" -> "a hot drink by the fire (awake only): Hypothermia −" + (int) DRINK + " and a drink of water";
            case "warm drip" -> "a warmed drip (Medicine " + DRIP_NEED + ", under it a roll; free by a heat source, else a Saline): the cold falls " + (int) WARM_OFF + " an hour for " + h(WARM_H) + ", awake or not";
            case "shade" -> "out of the sun: the heat he takes halved for " + h(SHADE_H);
            case "wet cloths" -> "wet cloths (water): the heat falls " + (int) WET_OFF + " an hour for " + h(WET_H);
            case "fan him" -> "fan him, costs nothing: the heat falls " + (int) FAN_OFF + " an hour for " + h(FAN_H);
            case "cold bath" -> "into cold water: Hyperthermia −" + (int) BATH + " at once; he chills for an hour after";
            case "cool drip" -> "a cool drip (Medicine " + DRIP_NEED + ", under it a roll; free by water): the heat falls " + (int) COOL_OFF + " an hour for " + h(COOL_H);
            case "thaw" -> "thaw the frozen parts in warm water, in the first hour: Pain +40, half the harm stays; a medic's hands (Medicine " + TRIM_NEED + ") make it a quarter";
            case "trim the dead part" -> "take the dead part off (Medicine " + TRIM_NEED + ", under it a roll): what the frost would still cost is gone; Pain +30, HP −2";
            case "sticks and rags" -> "a splint of sticks and rags, found where he lies: the leg knits, but half again as slowly";
            case "a crutch" -> "cut him a crutch, costs nothing: he walks as with one broken leg fewer";
            case "set the bone" -> "set the bone (Medicine " + SET_NEED + ", under it a roll): the leg knits at its own speed again";
            case "a cast" -> "a cast (Medicine " + SET_NEED + ", a unit of Chemicals and a dressing): the leg knits a third faster";
            case "nurse him" -> "nurse him for an hour: the healing rate +1 for a day (it does nothing against the rads themselves)";
            case "hold him up" -> "hold him up (Medicine " + DRIP_NEED + ", a blood bag and a course of antibiotics): at Critical radiation and worse the HP he loses an hour is halved for a day";
            case "watch him" -> "sit with him a day: he takes no dose behind your back";
            case "a taper" -> "a taper (Medicine " + TAPER_NEED + ", a dose of what he is hooked on): the withdrawal bites at a third for a day";
            case "wet his lips" -> "wet his lips (water): Water +" + Math.round(Meals.LITRE / 10) + ", as often as you like";
            case "a feeding tube" -> "a tube of straw or woven grass (Medicine " + TUBE_NEED + ", under it a roll): a portion of food into him";
            case "a drip" -> "a drip (Medicine " + DRIP_NEED + ", under it a roll; free by water, else a Saline): Water +" + Math.round(Meals.LITRE) + " into one who cannot drink";
            case "an ear patch" -> "a patch of paper over the ear, costs nothing: it heals in half the time; a medic (Medicine " + EAR_NEED + ") also saves the hearing for good";
            case "rinse his eyes" -> "rinse his eyes with a litre: the gas in them is out at once";
            case "bind the tremor" -> "a binding drug (Medicine " + BIND_NEED + ", a Medicine III dose): the tremor goes in two weeks instead of three months";
            default -> act;
        };
    }

    static String h(double hours) { return Math.round(hours) + (hours >= 2 ? " hours" : " hour"); }

    private static Character.Effect fx(String name, String slot, Map<String, Double> other, double hours) {
        return new Character.Effect(name, "treatment", slot, false, new int[7], new LinkedHashMap<>(other), hours, null, 100);
    }

    private static void bump(Character c, Rules.Stat st, double v) {
        c.survival.put(st, Math.max(0, Math.min(c.max(st), c.survival.getOrDefault(st, 0.0) + v)));
    }

    /**
     * One act on {@code t} by a carer of these skills (NaN = the GM's word: every check passes); {@code by} = whoever helps (a huddle
     * costs him the cold), null where nobody else is needed. Returns what happened, or "! why not".
     */
    static String treat(Character t, String act, double survival, double medicine, Character by, Place at, Random rnd) {
        boolean gm = Double.isNaN(medicine);
        double med = gm ? 100 : medicine, either = gm ? 999 : Math.max(Double.isNaN(survival) ? 0 : survival, medicine);
        switch (act) {
            case "wrap" -> {
                if (!at.wrap()) return "! nothing to wrap him in (any textile, or a spare piece of armour)";
                t.add(fx("Dry and wrapped", WRAP, Map.of("cold_gain", HALF), WRAP_H));
                return "wrapped in what you had: the cold he takes is halved for " + h(WRAP_H);
            }
            case "huddle" -> {
                if (by == null || by == t) return "! somebody else must lie beside him";
                t.add(fx("Somebody lies beside him", HUDDLE, Map.of("cold_off", HUDDLE_OFF), HUDDLE_H));
                by.add(fx("Lying beside the frozen one", HUDDLE, Map.of("cold_per_hour", CHILL_ON), HUDDLE_H));
                return "you lie beside him: his cold falls " + (int) HUDDLE_OFF + " an hour for " + h(HUDDLE_H) + ", and you take the cold instead";
            }
            case "hot drink" -> {
                if (!at.heat() || !at.water()) return "! a hot drink takes water and a fire";
                if (cannotSwallow(t)) return "! he cannot drink: a warmed drip instead";
                bump(t, Rules.Stat.HYPOTHERMIA, -DRINK);
                bump(t, Rules.Stat.WATER, Meals.LITRE);
                return "a hot drink by the fire: Hypothermia −" + (int) DRINK + ", and a litre in him";
            }
            case "warm drip", "cool drip", "a drip" -> {
                boolean warm = act.equals("warm drip"), cool = act.equals("cool drip");
                String no = Try.again(t, "drip");
                if (!no.isEmpty()) return no;
                Try.Roll roll = Try.at(null, med, DRIP_NEED, rnd);
                if (!roll.ok()) { Try.wait(t, "drip", 1.0 / 12); return "! the needle misses" + roll.text("Medicine") + (roll.fumble() ? ": " + Try.vein(t, roll) : "") + "; again in 5 minutes"; }
                if (warm) { t.add(fx("A warmed drip", WARM, Map.of("cold_off", WARM_OFF), WARM_H)); return "a warmed drip runs: his cold falls " + (int) WARM_OFF + " an hour for " + h(WARM_H); }
                if (cool) { t.add(fx("A cool drip", COOL, Map.of("heat_off", COOL_OFF), COOL_H)); return "a cool drip runs: his heat falls " + (int) COOL_OFF + " an hour for " + h(COOL_H); }
                bump(t, Rules.Stat.WATER, Meals.LITRE);
                return "a drip into one who cannot drink: Water +" + Math.round(Meals.LITRE);
            }
            case "shade" -> {
                if (!at.sun()) return "! he is out of the sun already";
                t.add(fx("In the shade", SHADE, Map.of("heat_gain", HALF), SHADE_H));
                return "carried into the shade: the heat he takes is halved for " + h(SHADE_H);
            }
            case "wet cloths" -> {
                if (!at.water()) return "! no water for the cloths";
                t.add(fx("Wet cloths", WET, Map.of("heat_off", WET_OFF), WET_H));
                return "wet cloths on him: the heat falls " + (int) WET_OFF + " an hour for " + h(WET_H);
            }
            case "fan him" -> {
                t.add(fx("Fanned", FAN, Map.of("heat_off", FAN_OFF), FAN_H));
                return "you fan him: the heat falls " + (int) FAN_OFF + " an hour for " + h(FAN_H);
            }
            case "cold bath" -> {
                if (!at.water()) return "! no water to put him in";
                bump(t, Rules.Stat.HYPERTHERMIA, -BATH);
                t.add(fx("Chilled by the bath", CHILL, Map.of("cold_per_hour", CHILL_ON), CHILL_H));
                return "into the cold water: Hyperthermia −" + (int) BATH + "; he chills for an hour after";
            }
            case "thaw" -> {
                if (!frozen(t)) return "! nothing is freshly frozen (the first hour only)";
                if (!at.heat() || !at.water()) return "! thawing takes warm water";
                double share = med >= TRIM_NEED ? 0.75 : 0.5;
                String r = lighten(t, share);
                t.survival.put(Rules.Stat.PAIN, Math.min(100, t.survival.getOrDefault(Rules.Stat.PAIN, 0.0) + 40));
                return "thawed in warm water" + (med >= TRIM_NEED ? " under a medic's hands" : "") + ": Pain +40; " + r;
            }
            case "trim the dead part" -> {
                if (!frozen(t)) return "! nothing is freshly frozen (the first hour only)";
                String no = Try.again(t, "trim");
                if (!no.isEmpty()) return no;
                Try.Roll roll = Try.at(null, med, TRIM_NEED, rnd);
                if (!roll.ok()) { Try.wait(t, "trim", 1); return "! the knife does more harm than good" + roll.text("Medicine") + ": " + Try.pain(t, roll) + "; again in an hour"; }
                String r = lighten(t, 1);
                t.survival.put(Rules.Stat.PAIN, Math.min(100, t.survival.getOrDefault(Rules.Stat.PAIN, 0.0) + 30));
                t.hp = Math.max(1, t.hp - 2);
                return "the dead part off (Medicine " + Math.round(med) + "): Pain +30, HP −2; " + r;
            }
            case "sticks and rags" -> {
                if (t.brokenLegs <= t.splints.size()) return "! every broken leg is held already";
                if (!at.sticks()) return "! nothing to cut a splint from";
                String r = t.splint();
                if (r.startsWith("!")) return r;
                t.add(fx("A rough splint", ROUGH, Map.of("bones_slow", ROUGH_SLOW), Character.SPLINT_HOURS * 3));
                return r + "; sticks and rags, so it knits half again as slowly (set the bone to mend that)";
            }
            case "a crutch" -> {
                if (t.brokenLegs <= 0) return "! no broken leg";
                t.add(fx("A crutch", CRUTCH, Map.of("crutch", 1.0), Character.SPLINT_HOURS * 3));
                return "a crutch cut for him: he walks as with one broken leg fewer";
            }
            case "set the bone" -> {
                if (t.inSlot(ROUGH) == null) return "! the bone lies as it should already";
                String no = Try.again(t, "set");
                if (!no.isEmpty()) return no;
                Try.Roll roll = Try.at(null, either, SET_NEED, rnd);
                if (!roll.ok()) { Try.wait(t, "set", 1); return "! the bone slips" + roll.text("Survival or Medicine") + ": " + Try.pain(t, roll) + "; again in an hour"; }
                t.effects.removeIf(e -> e.slot().equals(ROUGH));
                return "the bone set (Medicine " + Math.round(either) + "): the leg knits at its own speed again";
            }
            case "a cast" -> {
                if (t.brokenLegs <= 0) return "! no broken leg";
                String no = Try.again(t, "cast");
                if (!no.isEmpty()) return no;
                Try.Roll roll = Try.at(null, either, SET_NEED, rnd);
                if (!roll.ok()) { Try.wait(t, "cast", 1); return "! the cast sets crooked and is wasted" + roll.text("Survival or Medicine") + "; again in an hour"; }
                t.effects.removeIf(e -> e.slot().equals(ROUGH));
                t.add(fx("A cast", CAST, Map.of("bones_slow", CAST_FAST), Character.SPLINT_HOURS * 3));
                return "a cast round the leg (Medicine " + Math.round(either) + "): it knits a third faster";
            }
            case "nurse him" -> {
                String no = Try.again(t, "nurse");
                if (!no.isEmpty()) return no;
                Try.wait(t, "nurse", 1);
                t.add(fx("Nursed", NURSED, Map.of("healing_rate", 1.0), NURSE_H));
                return "an hour at his side: the healing rate +1 for a day (the rads themselves do not care)";
            }
            case "hold him up" -> {
                if (!grave(t, Rules.Stat.RADS)) return "! he is not that far gone (Critical radiation and worse)";
                Try.Roll roll = Try.at(null, med, DRIP_NEED, rnd);
                if (!roll.ok()) return "! it does not hold him" + roll.text("Medicine") + (roll.fumble() ? ": " + Try.vein(t, roll) : "");
                t.add(fx("Held up (blood and antibiotics)", HELD_UP, Map.of("rad_half", 1.0), HELD_H));
                return "blood and a course into him: at Critical radiation and worse he loses half the HP an hour for a day";
            }
            case "watch him" -> {
                if (t.addictions.isEmpty()) return "! he is hooked on nothing";
                t.add(fx("Watched", WATCHED, Map.of("watched", 1.0), WATCH_H));
                return "you sit with him: for a day he takes no dose behind your back";
            }
            case "a taper" -> {
                if (t.addictions.isEmpty()) return "! he is hooked on nothing";
                Try.Roll roll = Try.at(null, med, TAPER_NEED, rnd);
                if (!roll.ok()) return "! the dose is wrong and the day is wasted" + roll.text("Medicine");
                t.add(fx("On a taper", TAPER, Map.of("withdrawal_soft", 1.0), TAPER_H));
                return "a taper, smaller doses by the day: the withdrawal bites at a third for a day";
            }
            case "wet his lips" -> {
                if (!at.water()) return "! no water";
                bump(t, Rules.Stat.WATER, Meals.LITRE / 10);
                return "his lips wetted: Water +" + Math.round(Meals.LITRE / 10);
            }
            case "a feeding tube" -> {
                String no = Try.again(t, "tube");
                if (!no.isEmpty()) return no;
                Try.Roll roll = Try.at(null, med, TUBE_NEED, rnd);
                if (!roll.ok()) { Try.wait(t, "tube", 1.0 / 12); return "! it goes the wrong way" + roll.text("Medicine") + (roll.fumble() ? ": he chokes, Pain +10" : "") + "; again in 5 minutes"; }
                bump(t, Rules.Stat.FOOD, Meals.PORTION);
                return "a tube of straw: a portion of food into one who cannot eat (Food +" + Math.round(Meals.PORTION) + ")";
            }
            case "an ear patch" -> {
                if (!earHurt(t)) return "! his ears are whole";
                List<String> said = new ArrayList<>();
                for (int k = 0; k < t.eardrumHealsAt.length; k++)
                    if (t.eardrumHealsAt[k] > t.now()) { t.eardrumHealsAt[k] = t.now() + (t.eardrumHealsAt[k] - t.now()) / 2; said.add("one ear heals in half the time"); }
                if (med >= EAR_NEED && t.lastingEarLoss) { t.lastingEarLoss = false; said.add("the hearing is saved for good (Medicine " + Math.round(med) + ")"); }
                return said.isEmpty() ? "! nothing a patch can do now" : "a patch over the ear: " + String.join(", ", said);
            }
            case "rinse his eyes" -> {
                if (!t.riotSore()) return "! nothing in his eyes";
                if (!at.water()) return "! no water to rinse with";
                t.tries.remove(Character.RIOT);
                return "a litre over his eyes: the gas is out of them at once";
            }
            case "bind the tremor" -> {
                Character.Effect e = tremor(t);
                if (e == null) return "! no tremor";
                Try.Roll roll = Try.at(null, med, BIND_NEED, rnd);
                if (!roll.ok()) return "! the dose does nothing" + roll.text("Medicine");
                t.add(e.withHours(MERCURY_BOUND));
                return "a binding drug: the tremor goes in two weeks";
            }
            default -> { return "! no such act: " + String.join(", ", acts(t, Place.NONE)); }
        }
    }

    /** The frost's scar made lighter by {@code share} (1 = gone): its HP Max comes back. */
    private static String lighten(Character t, double share) {
        Character.Effect scar = null;
        for (Character.Effect e : t.effects) if (e.name().equals(Character.FROSTBITE) && e.source().equals("scar")) scar = e;
        if (scar == null) { t.effects.removeIf(e -> e.slot().equals(FROST)); return "nothing of the frost is left to save"; }
        double was = scar.other().getOrDefault("hp_max", 0.0), now = was * (1 - share);
        t.effects.remove(scar);
        if (Math.abs(now) >= 0.5) {
            Map<String, Double> o = new LinkedHashMap<>(scar.other());
            o.put("hp_max", (double) Math.round(now));
            t.effects.add(new Character.Effect(Character.FROSTBITE, "scar", "", true, scar.mods().clone(), o, 0, null, 100));
        }
        t.effects.removeIf(e -> e.slot().equals(FROST));
        if (t.hp > t.hpMax()) t.hp = t.hpMax();
        return Math.abs(now) < 0.5 ? "the frost leaves no mark at all" : "the frost's mark is HP Max −" + (int) Math.abs(now) + " instead of −" + (int) Math.abs(was);
    }

    /** What is being done for him now, and what ails him (the page's head). */
    static String show(Character c) {
        List<String> l = new ArrayList<>();
        if (has(c, Rules.Stat.HYPOTHERMIA)) l.add(Rules.stage(Rules.Stat.HYPOTHERMIA, c.survival.getOrDefault(Rules.Stat.HYPOTHERMIA, 0.0), c.max(Rules.Stat.HYPOTHERMIA)));
        if (has(c, Rules.Stat.HYPERTHERMIA)) l.add(Rules.stage(Rules.Stat.HYPERTHERMIA, c.survival.getOrDefault(Rules.Stat.HYPERTHERMIA, 0.0), c.max(Rules.Stat.HYPERTHERMIA)));
        if (has(c, Rules.Stat.RADS)) l.add(Rules.stage(Rules.Stat.RADS, c.survival.getOrDefault(Rules.Stat.RADS, 0.0), c.max(Rules.Stat.RADS)));
        if (frozen(c)) l.add("freshly frozen (this hour only)");
        if (c.brokenLegs > 0) l.add(c.brokenLegs + (c.brokenLegs == 1 ? " broken leg" : " broken legs") + (c.splints.size() >= c.brokenLegs ? ", held" : ", nothing holds it"));
        if (!c.addictions.isEmpty()) l.add("hooked on " + String.join(", ", c.addictions));
        if (cannotSwallow(c)) l.add("he cannot eat or drink by himself");
        if (earHurt(c)) l.add(c.burstEars() > 0 ? "an ear is burst" : "the hearing is going");
        if (c.riotSore()) l.add("gas in his eyes");
        if (tremor(c) != null) l.add("a tremor");
        List<String> on = new ArrayList<>();
        for (String slot : List.of(WRAP, HUDDLE, WARM, SHADE, WET, FAN, COOL, CHILL, ROUGH, CAST, CRUTCH, NURSED, HELD_UP, WATCHED, TAPER))
            if (c.inSlot(slot) != null) on.add(c.inSlot(slot).name() + " (" + Diseases.time(c.inSlot(slot).hoursLeft()) + ")");
        if (!on.isEmpty()) l.add("being done: " + String.join(", ", on));
        return l.isEmpty() ? "Nothing of that kind ails him." : String.join("; ", l);
    }

    /** Watched (the 274th): he takes no dose of what he is hooked on by himself; from a medic's hand it still goes in. */
    static String watched(Character c, String chem) {
        return c != null && c.other("watched") > 0 && c.addictions.contains(chem) ? "! somebody sits with you: no dose of " + chem + " behind their back" : null;
    }

    /** The window a freshly frozen body can still be thawed in (set where the frost bites). */
    static void froze(Character c) { c.add(fx("Freshly frozen (thaw him)", FROST, Map.of(), FROST_H)); }

    /** The mercury tremor fades by itself once he is out of the vapour (the 274th); null = nothing to say. */
    static String mercuryHour(Character c) {
        Character.Effect e = tremor(c);
        Rules.Gas g = c.gasHere();
        if (e == null || e.hoursLeft() < Character.UNTIL_TREATED / 10) return null;
        if (g != null && g.name().equals("mercury vapour")) return null;
        c.add(e.withHours(MERCURY_FADE));
        return "out of the vapour: the tremor will fade in three months";
    }
}
