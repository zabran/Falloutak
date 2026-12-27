package cz.lollywood.falloutak;

import java.util.List;
import java.util.Map;

/**
 * TODO 77, THE SPANISH SLUG (round 7, Marek 11-22: *"accepted"*; its form the 231st, question 244): a farming plague, not a fight. One year in
 * {@value #WET_OF} is wet, drawn until the weather is simulated (TODO 23; the GM may set it): from the spring to the end of summer the
 * slugs eat what grows under the open sky, the tender crops most ({@link #SHARE}: the whole season's, week by week). Guarded, none:
 * <ul>
 *   <li><b>the small stock let onto the fields</b> (runner ducks eat slugs [real]): a head of Livestock II R1 guards {@value #PLOTS_A_HEAD} plots, for nothing;</li>
 *   <li><b>rings of ash</b> (Chemicals I) or <b>beer traps</b> (Water III R2: beer): a switch on the fields' page; so much a plot a week
 *   ({@link #ASH}, {@link #BEER}) from the store for the plots the ducks do not reach.</li>
 * </ul>
 * In such a year they are gathered by the hundred too: meat, for whoever cooks it through ({@code Forage}). The numbers [mine, EXAMPLE].
 */
final class Slugs {
    static final int WET_OF = 3, PLOTS_A_HEAD = 5, WEEKS = 16;
    static final double ASH = 0.1, BEER = 0.15;
    static final String NONE = "", RINGS = "ash", TRAPS = "beer";
    /** What they eat of an unguarded crop in a whole season: seedlings and leaves most, grain and tubers least; a crop not named {@link #OTHER}. */
    static final Map<String, Double> SHARE = Map.of("rape", 0.35, "beans", 0.35, "tobacco", 0.35, "clover", 0.2, "potatoes", 0.15, "flax", 0.15, "grain", 0.1, "hemp", 0.1);
    static final double OTHER = 0.25;

    private Slugs() {}

    /** The year's number: the calendar's, or the fields' own count where there is none. */
    static int year(Production p) { return Calendar.on() ? Calendar.date(p.day < 0 ? Diplomacy.day() : p.day).getYear() : p.fieldYear; }

    /** Drawn for the year, always the same on the same map. */
    static boolean drawn(long seed, int year) { return WorldMap.unit(WorldMap.mix(seed, year, 0x51065L)) < 1.0 / WET_OF; }

    static boolean wet(Production p) {
        int y = year(p);
        if (Math.abs(p.slugYear) == y && y != 0) return p.slugYear > 0;
        return Calendar.on() && Travel.map != null && drawn(Travel.map.seed, y);
    }

    /** They are out now: a wet year's spring and summer. */
    static boolean out(Production p) { int s = Math.floorMod(Travel.season, 4); return (s == 1 || s == 2) && wet(p); }

    static double share(String crop) { return crop == null || crop.isEmpty() ? OTHER : SHARE.getOrDefault(crop, OTHER); }

    /** The plots the small stock keeps clean. */
    static int ducks(Base base) { return base == null ? 0 : base.count("Livestock", 2, 1) * PLOTS_A_HEAD; }

    /** The plots under a crop out of doors now. */
    static int growing(Production p) {
        int n = 0;
        for (Production.Building b : Fields.parts(p)) if (grows(b)) n += Fields.plots(b);
        return n;
    }

    private static boolean grows(Production.Building b) { return b.job != null && b.job.inputsTaken && Fields.outdoors(b, Production.recipe(b.job.recipe)); }

    /** What a week's guard of so many plots takes from the store: at least a unit. */
    static int cost(Production p, int plots) { return plots <= 0 || p.slugGuard.equals(NONE) ? 0 : Math.max(1, (int) Math.ceil(plots * (p.slugGuard.equals(RINGS) ? ASH : BEER) - 1e-9)); }

    static String[] row(String guard) { return guard.equals(RINGS) ? new String[]{"Chemicals", "1", "1"} : new String[]{"Water", "3", "2"}; }

    /** The first morning they are out is said; every week they eat what nobody guards. */
    static void week(Production p, Base base, List<String> out) {
        if (!out(p)) return;
        if (p.slugSaid != year(p)) { p.slugSaid = year(p); out.add("A wet spring: the Spanish slugs are out, thousands of them. " + text(p, base)); }
        int left = growing(p) - ducks(base);
        if (left <= 0) return;
        int need = cost(p, left);
        double guarded = 0;
        if (need > 0) {
            String[] r = row(p.slugGuard);
            int tier = Integer.parseInt(r[1]), rarity = Integer.parseInt(r[2]), got = Math.min(need, base.count(r[0], tier, rarity));
            if (got > 0) base.takeUnits(r[0], tier, rarity, got);   // (it returns the rarity taken, not how many)
            guarded = got / (double) need;
            if (got < need && p.fieldSaid.add("slugs:" + p.day)) out.add("The slugs: the store is short of " + (p.slugGuard.equals(RINGS) ? "ash" : "beer") + " for the fields (" + got + " of " + need + ").");
        }
        double open = left / (double) growing(p) * (1 - guarded);
        if (open <= 0) return;
        for (Production.Building b : Fields.parts(p)) {
            if (!grows(b)) continue;
            double max = share(Production.recipe(b.job.recipe).crop);
            b.job.eaten = Math.min(max, b.job.eaten + max / WEEKS * open);
        }
    }

    /** What the fields' page says of them, "" when they are not out. */
    static String text(Production p, Base base) {
        if (!out(p)) return "";
        int g = growing(p), d = Math.min(g, ducks(base)), left = g - d;
        String s = "They eat the young crops until the autumn. " + (d > 0 ? "Your small stock on the fields keeps " + Fields.plotsText(d) + " clean" : "No small stock to let onto the fields (runner ducks: a head to " + PLOTS_A_HEAD + " plots)");
        if (left > 0) s += "; for the other " + Fields.plotsText(left) + (p.slugGuard.equals(NONE) ? " nobody does anything" : " " + (p.slugGuard.equals(RINGS) ? "rings of ash" : "beer traps") + ", " + cost(p, left) + " a week from the store");
        return s + ".";
    }

    static String guardLabel(Production p) { return "Against the slugs: " + (p.slugGuard.equals(RINGS) ? "rings of ash" : p.slugGuard.equals(TRAPS) ? "beer traps" : "nothing"); }

    static void turn(Production p) { p.slugGuard = p.slugGuard.equals(NONE) ? RINGS : p.slugGuard.equals(RINGS) ? TRAPS : NONE; }

    /** The GM's word on this year. */
    static void set(Production p, boolean wet) { int y = Math.max(1, year(p)); p.slugYear = wet ? y : -y; }
}
