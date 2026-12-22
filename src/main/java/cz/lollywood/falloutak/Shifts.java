package cz.lollywood.falloutak;

import java.util.List;
import java.util.Set;

/**
 * TODO 73's rest (RULED 11-30: *"more hours more food and the sleep lost faster"*; the 179th: *"when there is little food, it works
 * better to work less and eat less"*; the 180th: *"lets go for that"*): what a group's working day (the shift law, `06b` §6) costs its
 * people's bodies. Pure Java: the tests run it.
 * <ul>
 *   <li><b>the night</b> (the 181st: *"this counts eating, travel and other neccessities in the free time"*): a longer day takes most of
 *   its hours from the leisure, 12 minutes an hour from the sleep (Ikeda et al. 2018, 3 867 day workers: 6.7 h asleep with 14 h off
 *   work, 5.9 h with 10 [R]; a UK cohort up to 14 minutes an hour [R]), until the waking time off is down to 1.5 h (meals, washing:
 *   the base's people live where they work and the kitchen feeds them; offshore workers past 33 h of overtime a week, ~16.7 h a day,
 *   slept under 6 h: Parkes 2015, 551 workers [R]; Marek's own 16-hour days, ~1 h); 10 h 7.6, 12 h 7.2, 14 h 6.8, 16 h 6.4.
 *   On a day of 8 h or less a debt is repaid, at most 2 h a night [m];</li>
 *   <li><b>the food</b>: the hours away from the 8-hour day at 04 §3's rates an hour (FAO/WHO/UNU 2001's PARs ÷ 1.53, the resting
 *   day's 24 points): the base's light work 1.2, hard labour 2.8 (fields, pens, the mill, the well, the kiln, a building site), the
 *   leisure a longer day takes 1.4 ÷ 1.53, sleep 1 ÷ 1.53. The 8-hour day stays 3 portions (04 §3.3); a 14-hour day in the fields
 *   costs about half again, in the workshop a twelfth; a 6-hour day in the fields saves a sixth;</li>
 *   <li><b>the sleep debt</b> (04 §3, Van Dongen 2003): each night short of the need adds to it, each hour beyond repays one; its stages
 *   where the survival model's average person reaches them (04 §3's table: Minor at ~9 h of debt, Advanced 31, Critical 52, Deadly 71,
 *   as shares of his Sleep bar's 100); each stage a mood line, from Critical the work too [EXAMPLE].</li>
 * </ul>
 */
final class Shifts {
    private Shifts() {}

    static final double NEED = Rules.SLEEP_NEED, SLOPE = 0.2, FLOOR = 1.5, CATCH = 2, POINT = 1.53, PORTION = 8, NORMAL = 8;
    static final double LIGHT = 1.2, HARD = 2.8, LEISURE = 1.4 / POINT, SLEEP = 1.0 / POINT;
    /** The buildings whose work is hard labour (04 §3: non-mechanized farm work, carrying water or wood) [the split mine]. */
    static final Set<String> HARD_WORK = Set.of("Field", "Pens", "Mill", "Well", "Kiln");
    /** The debt's stages as shares of the Sleep bar (04 §3's table, the average person's 100). */
    static final double[] AT = {0.09, 0.31, 0.52, 0.71};
    static final List<String> STAGES = List.of("Minor", "Advanced", "Critical", "Deadly");
    /** Each stage's mood line and its work's factor [EXAMPLE]. */
    static final double[] MOOD = {-3, -6, -10, -15}, WORK = {1, 1, 0.75, 0.5};

    /** Tonight's sleep after a shift of {@code shift} hours with {@code debt} hours owed. */
    static double night(double shift, double debt) {
        double s = Math.max(0, shift);
        double want = s <= NORMAL ? NEED + Math.min(Math.max(0, debt), CATCH) : NEED - SLOPE * (s - NORMAL);
        return Math.max(0, Math.min(24 - s - FLOOR, want));
    }

    /** The debt after a day of this shift. */
    static double debtAfter(double debt, double shift) { return Math.max(0, debt + NEED - night(shift, debt)); }

    /** An hour's food at a building's work: hard labour or the base's light work. */
    static double rate(Production.Building b) { return b != null && (b.site || HARD_WORK.contains(b.kind)) ? HARD : LIGHT; }

    /** The day's food points beyond the 8-hour day's 24 for a worker of this shift at this rate (an hour's points). */
    static double points(double shift, double rate) {
        double work = shift - NORMAL, sleep = night(shift, 0) - NEED, other = -(work + sleep);
        return work * rate + sleep * SLEEP + other * LEISURE;
    }

    /** The same in portions (8 points a portion). */
    static double portions(double shift, double rate) { return points(shift, rate) / PORTION; }

    /** The debt's stage, 0 none, 1 Minor … 4 Deadly, for a Sleep bar of {@code bar} (an average person 100; 0 or less unknown: 100). */
    static int stage(double debt, double bar) {
        double f = debt / (bar > 0 ? bar : 100);
        int s = 0;
        for (int i = 0; i < AT.length; i++) if (f >= AT[i]) s = i + 1;
        return s;
    }

    /** A group's work in its debt's stage. */
    static double work(Population.Group g) { return g == null ? 1 : WORK[Math.max(0, stage(g.sleepDebt, g.sleepBar) - 1)]; }

    /**
     * A day passes for a group on its shift: the debt moves, its stage's mood line is set (a live line, "sleep"); what the GM hears when
     * the stage changes. {@code bar} its Sleep bar (50 + 10 × its statblock's Endurance; 100 unknown).
     */
    static String day(Population.Group g, double shift, double bar) {
        int was = stage(g.sleepDebt, g.sleepBar);
        g.sleepBar = bar;
        g.sleepDebt = debtAfter(g.sleepDebt, shift);
        int s = stage(g.sleepDebt, bar);
        Society.live(g.moodLines, "sleep", s == 0 ? "" : STAGES.get(s - 1) + " sleep debt (" + Math.round(g.sleepDebt) + " h)", s == 0 ? 0 : MOOD[s - 1]);
        if (s == was) return null;
        return g.name + (s == 0 ? " has slept off its debt" : (s > was ? " is short of sleep: " : " sleeps better: ") + STAGES.get(s - 1) + " (" + Math.round(g.sleepDebt)
                + " h owed after " + Txt.f(night(shift, 0)) + " h nights" + (WORK[s - 1] < 1 ? "; its work × " + Txt.f(WORK[s - 1]) : "") + ")");
    }
}
