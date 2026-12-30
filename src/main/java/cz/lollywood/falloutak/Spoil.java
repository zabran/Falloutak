package cz.lollywood.falloutak;

import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;

/**
 * Spoiling food (`07` §19, RULED 11-24; Marek, verbatim: *"Should food go fresh → stale (one tier down) → spoiled (Tier I) - yes. With
 * T2 staying T2 for quite long and preservation slowling the spoiling. "Should a share of each stored pile go off every day (1 / how long
 * it keeps), with no date on each portion?" - depending on preservation, without it yes. It is nice simplification. Do these places and
 * times fit? - yes. Should food the players carry spoil too? - if they go for longer, then yes, definitely. ... yes, it increases the
 * rarity of the food. Also, I would count food in cold and preserved in cool as not spoiling."*).
 * <p>
 * The store keeps ROWS (a tier and a rarity), not named items, so the pace is a row's: each day a share of every Food row, its count /
 * its keeping days (a carry for the parts), steps one tier down (to rarity 1: stale food is no longer kept); Tier I rots away. Nothing
 * spoils in a cold store. The days [the table RULED; by tier mine]: Tier IV (proper meals) 2 warm / 4 cool, Tier III (fresh clean
 * food) 21 / 180, Tier II ×3 of that (*"T2 staying T2 for quite long"*), Tier I (raw or spoiled) rots away in 3 / 12.
 * <p>
 * Round 2 (Marek 11-24, verbatim: *"For T2 food that is irradiated version of T3, lets say that radiation keeps bacteries out (yes,
 * oversimplified, but we need the complexity in bounds)."* · *"should not most of preserved food be T3? Preserving most T2 food seems
 * quite useless"* · *"Tins spoil when they shouldn't - higher rarity would resolve it."*): **kept food is Tier III R2** (the keeping
 * recipes take clean food): never in a cool store, 180 days warm; **Tier II R2 is only the step between** of `09d` (it spoils as
 * Tier II); **rarity 3 is sealed** (the pre-war tins, Food II R3): it never spoils.
 * <p>
 * **The rooms hold so much** (the 142nd, Marek 12-19, verbatim: *"Yes, build the cold and cool capacity + granary as the cool
 * capacity."*): each place keeps its kg of food ({@link #room}); the food fills the coldest first, the best first ({@link #order}),
 * and what finds no room lies warm. A row may lie in several places: its day's share is each part over its place's days. The
 * 143rd's three levels: cool 5 °C (the days above), cold 0 °C (x {@link #COLD_X}), frozen −5 °C (nothing spoils: 11-24's cold).
 */
final class Spoil {
    private Spoil() {}

    static final double SLOW_T2 = 3, ROT_T1 = 3, KEPT = 180;
    /** The 143rd: cold (0 °C) keeps 2.25x as long as cool (5 °C): the square-root spoilage model of chilled food, its relative rate
     *  ((T + 10) / 10)^2 with the psychrotrophs' Tmin of -10 °C (FAO, Huss 1995, Eq. 6.c and Table 6.2: 6 days at 0 °C = 2.7 at 5 °C) [R]. */
    static final double COLD_X = 2.25;
    /** The 143rd (Marek 12-19, verbatim: *"lets make there 3 levels: cool (5°), cold (0°), frozen (-5°). Only freezer (may be part of
     *  kitchen III) is frozen."*): the places' levels, the coldest first; what finds no room lies "warm". */
    static final List<String> LEVELS = List.of("frozen", "cold", "cool");

    static String celsius(String level) { return switch (level) { case "frozen" -> "-5 °C"; case "cold" -> "0 °C"; case "cool" -> "5 °C"; default -> "warm"; }; }

    /** The keeping days of a Food row in a place ("warm", "cool", "cold", "frozen"); −1 = it does not spoil there. Frozen keeps the
     *  11-24 ruling's cold: nothing spoils; kept food never spoils below warm; the sealed never; A7 (TODO 8-9, RULED 11-28): the hot
     *  meal (Food III R3) 2 days warm, 4 cool, the 2040s rations (Food IV) never. */
    static double days(int tier, int rarity, String place) {
        if (place.equals("frozen") || tier >= 4) return -1;   // frozen; A7: the rations keep indefinitely
        if (tier == 3 && rarity == 3) {   // A7, TODO 8: the hot meal
            double d = place.equals("warm") ? 2 : 4;
            return place.equals("cold") ? d * COLD_X : d;
        }
        if (rarity >= 3) return -1;   // sealed (the pre-war tins; the 144th: the shelter's stores, Food III R4)
        boolean warm = place.equals("warm");
        if (kept(tier, rarity)) return warm ? KEPT : -1;
        double d = switch (tier) {
            case 3, 2 -> warm ? 21 : 180;
            default -> (warm ? 1 : 4) * ROT_T1;
        };
        if (tier == 2) d *= SLOW_T2;
        return place.equals("cold") ? d * COLD_X : d;
    }

    /** Kept food (round 2): clean food made to keep, Tier III and up at rarity 2. */
    static boolean kept(int tier, int rarity) { return tier == 3 && rarity == 2; }

    /**
     * The 142nd-143rd: the kg of food the base keeps at each level today, in {@link #LEVELS}' order {frozen, cold, cool}: each
     * standing place its own ({@link Production.Kind#keepsKg}: a freezer frozen; a kitchen from III its reach-in freezer, its
     * walk-in cooler and its food store; an ice house cold; the shelter's food store, a granary, a root cellar cool), a level of
     * {@code keeps_power} only on a day it had its power.
     */
    static double[] room(Production pr) {
        double[] r = new double[LEVELS.size()];
        for (Production.Building b : pr.buildings) {
            Production.Kind k = b.kind();
            if (k == null || b.condition <= 0) continue;
            for (int i = 0; i < LEVELS.size(); i++) {
                String l = LEVELS.get(i);
                double kg = k.keepsKg(l, b.tier);
                if (kg <= 0 || k.keeps_power.contains(l) && b.chargedDay != pr.day) continue;
                r[i] += kg * Math.max(1, b.units);
            }
        }
        return r;
    }

    /** The order the rooms take the food [mine]: the highest tier first; in a tier the fresh by rarity, then the kept (it never
     *  spoils below warm); the sealed take no room. */
    static List<Base.Pool> order(Base base) {
        List<Base.Pool> rows = new ArrayList<>();
        for (Base.Pool p : base.pools.values()) if (p.type.equals("Food") && p.count > 0 && p.rarity < 3) rows.add(p);
        rows.sort(Comparator.comparingInt((Base.Pool p) -> -p.tier).thenComparing(p -> kept(p.tier, p.rarity))
                .thenComparingInt(p -> -p.rarity));
        return rows;
    }

    /** Where each Food row lies today, its key to the units {frozen, cold, cool, warm}: the rooms fill the coldest first, in
     *  {@link #order}; the rest lies warm. {@code fill} (4 long) gets the kg laid at each. */
    static Map<String, double[]> lay(Production pr, Base base, double[] fill) {
        double[] left = room(pr);
        int n = LEVELS.size();
        Map<String, double[]> at = new LinkedHashMap<>();
        for (Base.Pool p : order(base)) {
            double kg = Items.unitKg("Food", p.tier, p.rarity), rest = p.count;   // A2: a row's portion
            double[] u = new double[n + 1];
            for (int i = 0; i < n; i++) {
                u[i] = Math.min(rest, left[i] / kg);
                left[i] -= u[i] * kg;
                rest -= u[i];
            }
            u[n] = rest;
            at.put(p.key(), u);
            if (fill != null) for (int i = 0; i <= n; i++) fill[i] += u[i] * kg;
        }
        return at;
    }

    /** "336 kg", "1.6 t". */
    static String kg(double v) { return v < 999.5 ? Math.round(v) + " kg" : Txt.f(Math.round(v / 100.0) / 10.0) + " t"; }

    /** "200 of 336 kg", "0.9 of 1.6 t": the laid kg in the room's own unit. */
    static String of(double fill, double room) {
        return room < 999.5 ? Math.round(fill) + " of " + Math.round(room) + " kg"
                : Txt.f(Math.round(fill / 100.0) / 10.0) + " of " + Txt.f(Math.round(room / 100.0) / 10.0) + " t";
    }

    /** The store's food today, for the GM: "frozen 336 of 336 kg, cool 1.6 of 213.6 t, 2 t warm". */
    static String where(Production pr, Base base) {
        double[] fill = new double[LEVELS.size() + 1];
        lay(pr, base, fill);
        return where(room(pr), fill);
    }

    static String where(double[] room, double[] fill) {
        StringJoiner s = new StringJoiner(", ");
        for (int i = 0; i < LEVELS.size(); i++) if (room[i] > 0) s.add(LEVELS.get(i) + " " + of(fill[i], room[i]));
        s.add(kg(fill[LEVELS.size()]) + " warm");
        return s.toString();
    }

    /** A day of the base's store: each Food row's share steps down by where it lies. What spoiled, for the GM, or null. */
    static String store(Production pr, Base base) {
        if (base == null) return null;
        if (pr.spoilCarry == null) pr.spoilCarry = new LinkedHashMap<>();
        double[] fill = new double[LEVELS.size() + 1];
        Map<String, double[]> at = lay(pr, base, fill);
        String w = where(room(pr), fill);
        StringJoiner out = new StringJoiner(", ");
        List<Base.Pool> rows = new ArrayList<>();
        for (Base.Pool p : base.pools.values()) if (p.type.equals("Food") && p.count > 0) rows.add(p);
        for (Base.Pool p : rows) {
            double[] u = at.get(p.key());
            if (u == null) { u = new double[LEVELS.size() + 1]; u[LEVELS.size()] = p.count; }   // the sealed: warm, never spoiling
            double share = 0;
            for (int i = 0; i <= LEVELS.size(); i++) {
                double d = days(p.tier, p.rarity, i < LEVELS.size() ? LEVELS.get(i) : "warm");
                if (i < LEVELS.size() && p.tier == 3 && p.rarity == 1 && Vitamins.keeping(pr)) d = -1;   // TODO 2: day D's potatoes keep their half year whole
                if (d > 0) share += u[i] / d;
            }
            if (share <= 0) continue;
            String key = p.key();
            double total = share + pr.spoilCarry.getOrDefault(key, 0.0);
            int k = Math.min(p.count, (int) Math.floor(total + 1e-9));
            pr.spoilCarry.put(key, total - k);
            if (k <= 0) continue;
            int tier = p.tier, rarity = p.rarity;
            base.takeUnits("Food", tier, rarity, k);
            if (tier > 1) base.addUnits("Food", tier - 1, 1, k);
            out.add(k + " Food " + Rules.roman(tier) + (rarity > 1 ? " R" + rarity : "") + (tier > 1 ? " → " + Rules.roman(tier - 1) : " rotted away"));
        }
        return out.length() == 0 ? null : "Spoiling (" + w + "): " + out;
    }

    /**
     * A day of the food a player carries: the same rule, the day's air (under zero frozen, else warm); a stale portion keeps its name,
     * a Tier I one rots away. The parts carried on the character. What spoiled, or null.
     */
    static String carried(Player p, Character c) {
        if (p == null) return null;
        String place = Production.outsideC() < 0 ? "frozen" : "warm";   // 11-24: none in winter (its "cold" is the 143rd's frozen); TODO 23: by the day's own air
        StringJoiner out = new StringJoiner(", ");
        for (Map.Entry<String, Integer> e : new ArrayList<>(Items.carried(p).entrySet())) {
            String[] th = Items.thing(e.getKey());
            if (th == null || !th[0].equals("Food")) continue;
            int tier = Integer.parseInt(th[1]), rarity = Integer.parseInt(th[2]);
            double d = days(tier, rarity, place);
            if (d <= 0) continue;
            double total = e.getValue() / d + c.spoilCarry.getOrDefault(e.getKey(), 0.0);
            int k = Math.min(e.getValue(), (int) Math.floor(total + 1e-9));
            c.spoilCarry.put(e.getKey(), total - k);
            if (k <= 0) continue;
            int took = 0;
            for (int i = 0; i < k && Items.take(p, e.getKey()); i++) took++;
            if (tier > 1 && took > 0) Items.give(p, Items.thingId("Food", tier - 1, 1, th[3]), took);
            out.add(took + " " + (th[3].isEmpty() ? "Food" : th[3]) + (tier > 1 ? " went " + (tier == 2 ? "bad (Tier I)" : "stale (Tier " + Rules.roman(tier - 1) + ")") : " rotted away"));
        }
        return out.length() == 0 ? null : "Your food: " + out;
    }
}
