package cz.lollywood.falloutak;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * WHAT A STRANGER PAYS ON THE ROAD AND ON A MARKET (Marek 12-29, the 242nd: *"The toll should be reasonable in Union lands, but completely random and unreasonable the most out of it."*; 12-14, the 32nd, on the towns' tax:
 * *"in the safer parts where business is booming"* a small one with leave to trade, *"In they wilder parts, local bosses will not expect merchant to live long and will rather squeeze him dry. So different based on the location."*).
 * <ul>
 * <li><b>In the Union's lands</b> (wherever its patrols go) by the book: a flat toll a head (the 29th: *"flat tax per person etc. would work better for most communities"*), {@link #flat}: about a hundredth of what a load of food is worth, and a stamp that holds for the day; a town's tax {@value #TAX_FAIR}. Its pass holds with every patrol there.</li>
 * <li><b>Outside</b> whatever comes into their heads: one time in six nothing, else anything between a crumb and a top that grows from {@value #EDGE} of all he carries at the Union's edge to {@value #WILD} five days' walk from it; each
 * people anew, once a day, nobody honours another's stamp. A town's tax is its boss's whim of the week, up to {@value #TAX_EDGE} .. {@value #TAX_WILD}. A leader's deal and a pass are what a merchant can do about it.</li>
 * <li><b>Raiders</b> are the wild wherever they stand; friends (reputation {@value Reputation#FRIENDLY}) ask the fair toll (the 29th: *"reasonable flat tolls if you have good reputation with them"*).</li>
 * </ul>
 * Every number mine, EXAMPLE. The yardstick: the Rhine's many small lords took two thirds of a cargo's worth between Bingen and Koblenz, 60 km; an orderly toll was 0.3 to 2 %.
 */
final class Tolls {
    private Tolls() {}

    static final double LOW = 0.002, EDGE = 0.05, WILD = 0.5, FAR_KM = 100, WAVED = 1.0 / 6, TAX_FAIR = 0.02, TAX_LOW = 0.05, TAX_EDGE = 0.10, TAX_WILD = 0.30;
    /** The party on foot: this many hours' work a head, the least and the most. */
    static final double FEW = 0.1, MANY = 10;

    /** The tests fix it. */
    static Random dice = new Random();

    static final List<String> WHY = List.of("a toll on hats", "for walking on the left side of the road", "for walking on the right side of the road", "a tax on wheels, whether you have any or not",
            "for mending the bridge (there is no bridge)", "for the colour of your bags", "a toll on noise", "a toll on silence, it frightened them", "because it is a holiday here", "a fine for the last caravan, which got away",
            "for a stamp; the stamp is lost, the price is not", "for protection from the people who ask for protection money", "for the view", "a head tax, counted twice to be sure", "for using up the road",
            "a toll on shadows, by length", "for the new roof of the toll house", "for being early", "for being late", "a birthday present for the boss");

    // ------------------------------------------------------------------ whose land
    private static WorldMap of;
    private static float[] kms;

    /** Km from the Union's nearest land (0 = in it), NaN on a map that does not know it (no coarse layer). */
    static double km(WorldMap m, double i, double j) {
        if (m == null || m.coarseCell <= 0 || !m.inside((int) i, (int) j)) return Double.NaN;
        if (of != m) { kms = far(m); of = m; }
        return kms == null ? Double.NaN : Math.max(0, kms[(int) i / m.coarseCell * m.coarseW + (int) j / m.coarseCell] - Union.km());
    }

    static boolean union(String kind) { return kind.equals("patrol:union") || kind.startsWith("army:union"); }

    private static float[] far(WorldMap m) {
        boolean[] in = new boolean[m.coarseW * m.coarseH];
        boolean any = false;
        for (Map.Entry<String, float[]> e : m.coarse.entrySet())
            if (union(e.getKey())) for (int c = 0; c < in.length; c++) if (e.getValue()[c] > 0) { in[c] = true; any = true; }
        if (!any) return null;
        List<int[]> edge = new ArrayList<>();
        for (int i = 0; i < m.coarseH; i++) for (int j = 0; j < m.coarseW; j++) {
            if (!in[i * m.coarseW + j]) continue;
            if (i == 0 || j == 0 || i == m.coarseH - 1 || j == m.coarseW - 1 || !in[(i - 1) * m.coarseW + j] || !in[(i + 1) * m.coarseW + j] || !in[i * m.coarseW + j - 1] || !in[i * m.coarseW + j + 1]) edge.add(new int[]{i, j});
        }
        double cell = m.km(0, 0, 0, m.coarseCell);
        float[] f = new float[in.length];
        for (int i = 0; i < m.coarseH; i++) for (int j = 0; j < m.coarseW; j++) {
            if (in[i * m.coarseW + j]) continue;
            long d = Long.MAX_VALUE;
            for (int[] e : edge) { long a = e[0] - i, b = e[1] - j; d = Math.min(d, a * a + b * b); }
            f[i * m.coarseW + j] = (float) (cell * Math.sqrt(d));
        }
        return f;
    }

    // ------------------------------------------------------------------ the toll
    /** The book's toll: a person a fiftieth of a day's keep, an animal (it bears four times as much) four times that. */
    static int flat(int people, int animals) { return (int) Math.ceil((people + 4.0 * animals) * Talks.keepDay() / 50 - 1e-9); }

    /** The most a patrol may ask there, a share of all he carries. */
    static double top(double km) { return km <= 0 ? 0 : grow(EDGE, WILD, km); }

    private static double grow(double edge, double far, double km) { return edge * Math.pow(far / edge, Double.isNaN(km) ? 1 : Math.min(1, km / FAR_KM)); }

    /** What this one wants: a share of all he carries. */
    static double share(double km, Random r) { return whim(top(km), r); }

    static double whim(double top, Random r) { return r.nextDouble() < WAVED ? 0 : LOW * Math.pow(top / LOW, r.nextDouble()); }

    /** Raiders who could take it all: anything up to {@value #WILD}. */
    static double robbed(Random r) { return WILD * r.nextDouble(); }

    /** The party on foot, hours' work a head. */
    static double hours(Random r) { return r.nextDouble() < WAVED ? 0 : FEW * Math.pow(MANY / FEW, r.nextDouble()); }

    static String why(Random r) { return WHY.get(r.nextInt(WHY.size())); }

    /** The mean of a whim as what is left after many ({@code -ln(1 - share)}): the prices' model reads it. */
    static double meanLog(double top) {
        double s = 0;
        for (int k = 0; k < 200; k++) s -= Math.log(1 - LOW * Math.pow(top / LOW, (k + 0.5) / 200));
        return (1 - WAVED) * s / 200;
    }

    // ------------------------------------------------------------------ the town's tax
    /** What a stranger pays on this town's market this week. */
    static double tax(String town) {
        WorldMap.Place q = Travel.map == null ? null : Travel.map.place(town);
        double km = q == null ? Double.NaN : km(Travel.map, q.i(), q.j());
        if (Double.isNaN(km)) return Caravans.OUTSIDER_TAX;
        if (km <= 0) return TAX_FAIR;
        double top = grow(TAX_EDGE, TAX_WILD, km), u = new Random(town.hashCode() * 31L + Math.floorDiv(Diplomacy.day(), 7)).nextDouble();
        return Math.round(100 * (TAX_LOW + (top - TAX_LOW) * u)) / 100.0;
    }

    static String pct(double share) { return share <= 0 ? "nothing" : share < 0.01 ? "under 1 %" : Math.round(100 * share) + " %"; }

    /** Whose rules hold here, for the scout and the travel page: "" unknown. */
    static String law(double km) {
        return Double.isNaN(km) ? "" : km <= 0 ? "the Union's land: a flat toll by the book, a stamp for the day" : "nobody's law: whatever they think of, up to " + pct(top(km)) + " of all you carry, each time";
    }

    static void forget() { of = null; kms = null; }
}
