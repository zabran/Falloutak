package cz.lollywood.falloutak;

import java.util.List;
import java.util.Set;

/**
 * TODO 73's rest (RULED 11-30: *"more hours more food and the sleep lost faster"*; the 179th: *"when there is little food, it works
 * better to work less and eat less"*; the 180th: *"lets go for that"*): what a group's working day (the shift law, `06b` §6) costs its
 * people's bodies. Pure Java: the tests run it.
 * <ul>
 *   <li><b>the day</b> (the 182nd: *"a simple model of day activities ... for whole group instead of per person"*; Lore `06f`): the
 *   shift, the way to it, the upkeep, the leisure and the sleep fill 24 h. The upkeep ({@link #EAT} and the rest, the 183rd-184th's
 *   corrections of the American Time Use Survey): meals, washing, cooking, cleaning, laundry and the children's care, less what the base's
 *   services take ({@link Services}). <b>Only the leisure and the sleep give way</b>: the free time short of the night's need (8 h) and
 *   the leisure wanted (4 h × how social) comes 12 minutes an hour from the sleep (Ikeda et al. 2018, 3 867 day workers [R]; a UK cohort
 *   up to 14 [R]), the rest from the leisure, until 0.5 h of leisure is left [m]; then all from the sleep (offshore past ~16.7 h a day
 *   under 6 h: Parkes 2015 [R]). A debt is repaid from the spare time, 2 h a night at most [m];</li>
 *   <li><b>the leisure's mood</b> (the mood run, Lore `07e` §1h; the 185th's brothel): its hours × the best mood room's worth for the
 *   group (none 0.5, a common room 1, a pub, chapel, casino or brothel 1.5-1.75 by its leanings [m]) against the leisure wanted, the line
 *   from −10 (none of it) to the room's value (+5 … +10 at Tier II, each tier ±1), each for the share of the base it serves;</li>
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

    static final double NEED = Rules.SLEEP_NEED, SLOPE = 0.2, CATCH = 2, POINT = 1.53, PORTION = 8, NORMAL = 8;
    /** The upkeep's hours (the 183rd corrected the Survey's): meals eaten in a rush, 5 + 2 × 15 minutes (Marek's; the Survey's longer
     *  meals, 1.09 h, are leisure); cooking one's own two meals without a kitchen, 0.5-1 h each (Marek's), the base's kitchen all of it;
     *  washing 0.7; cleaning 0.3 at a home's space a head, less when crowded; laundry 0.15 (the Survey's other chores dropped, the 184th:
     *  mending is the armour's repair, the paperwork work, the finances communal); the children's care 0.44 a head with a nursery and school (the
     *  Survey's average), 2.3 without (its adults in households with children under 6, 2025; primary care only, so a floor) [R], × the group's kids. */
    static final double EAT = 0.6, WASH = 0.7, COOK = 1.5, CLEAN = 0.3, LAUNDRY = 0.15, CARE = 0.44, CARE_HOME = 2.3,
            WANT = 4.0, LEISURE_MIN = 0.5, NO_RUNNING = 1.5, NO_FUN = 0.5, HOME_M2 = 30, VARIETY = 2;
    /** The 183rd's leanings and their defaults: Czechia's few believers (faith 0), the rest average; drugs none. */
    static final java.util.Map<String, Integer> LEANINGS = new java.util.LinkedHashMap<>();
    static {
        LEANINGS.put("faith", 0); LEANINGS.put("social", 1); LEANINGS.put("kids", 1); LEANINGS.put("gambling", 1); LEANINGS.put("drink", 1); LEANINGS.put("drugs", 0);
        LEANINGS.put("brothel", 1);   // the 185th: the group's taste for the brothel [the default mine]
    }

    /** The mood run's kinds (Lore `07e` §1h; the 185th: *"add brothel into the list of mood buildings"*). */
    static final Set<String> MOOD_KINDS = Set.of("Common room", "Chapel", "Pub", "Casino", "Brothel");

    /** A mood room of the base: its kind, the tier it counts at, the share of the base's people it serves (0-1). */
    record Room(String kind, int tier, double share) { }

    /** Rooms at Tier II serving everyone (the tests' and the menus' shorthand). */
    static List<Room> rooms(String... kinds) {
        List<Room> l = new java.util.ArrayList<>();
        for (String k : kinds) l.add(new Room(k, 2, 1));
        return l;
    }

    static int leaning(Population.Group g, String k) {
        if (g != null && k.equals("kids") && !g.young.isEmpty())   // TODO 191: the children it has; as many as in Czechia 1, twice 2
            return g.young.size() / (double) Math.max(1, g.heads - g.young.size()) < 1.5 * CHILDREN ? 1 : 2;
        Integer v = g == null ? null : g.leanings.get(k);
        return Math.max(0, Math.min(2, v != null ? v : LEANINGS.getOrDefault(k, 1)));
    }

    /** What shortens a group's day (the 182nd): a working kitchen; the share of its people a laundry and a nursery serve; running water;
     *  the way to work and back (h; 0 in our base, its people live in it); the floor a head (m², 0 unknown = a home's); the mood rooms
     *  standing; the pubs pour today. */
    record Services(boolean kitchen, double laundry, boolean runningWater, double nursery, double travel, double m2, List<Room> rooms, boolean drink) {
        static final Services BASE = new Services(true, 1, true, 0, 0, 0, List.of(), false);
    }

    /** Children a member of a group with children (kids 1): Czechia's 15.5 % aged 0-14 at the end of 2024 (ČSÚ [X]) over the rest; kids
     *  2 twice, 0 none. */
    static final double CHILDREN = 0.155 / 0.845;

    /** The base's children: a group's own counted ("children" among its doings) or its members × {@link #CHILDREN} × its kids. */
    static double children(Population pop, List<Population.Group> groups) {
        double c = 0;
        for (Population.Group g : groups) {
            int counted = g.doing.getOrDefault("children", 0);
            c += counted > 0 ? counted : pop.members(g.name) * CHILDREN * leaning(g, "kids");
        }
        return c;
    }

    /** The day's upkeep for this group: meals, washing, cooking, cleaning, laundry and its children's care less what the services take. */
    static double upkeep(Services s, Population.Group g) {
        double space = s.m2() <= 0 ? 1 : Society.clamp(s.m2() / HOME_M2, 0.25, 1), nursery = Society.clamp(s.nursery(), 0, 1);
        return EAT + WASH * (s.runningWater() ? 1 : NO_RUNNING) + (s.kitchen() ? 0 : COOK) + CLEAN * space + LAUNDRY * (1 - Society.clamp(s.laundry(), 0, 1))
                + leaning(g, "kids") * (CARE * nursery + CARE_HOME * (1 - nursery));
    }

    static double upkeep(Services s) { return upkeep(s, null); }

    /** The leisure this group wants: 4 h (the Survey's leisure, civic, calls, other and its longer meals), × 0.5 / 1 / 1.5 by how social. */
    static double want(Population.Group g) { return WANT * (0.5 + 0.5 * leaning(g, "social")); }

    /** The free time after the shift, the way and the upkeep. */
    static double free(double shift, Services s, Population.Group g) { return Math.max(0, 24 - Math.max(0, shift) - s.travel() - upkeep(s, g)); }

    /** Tonight's sleep after this shift with {@code debt} owed, in this base, for this group. */
    static double night(double shift, double debt, Services s, Population.Group g) {
        double w = want(g), f = free(shift, s, g), p = NEED + w;
        if (f >= p) return NEED + Math.min(Math.min(Math.max(0, debt), CATCH), f - p);   // spare time repays a debt
        double d = p - f, sleep = NEED - SLOPE * d;
        if (w - (1 - SLOPE) * d < LEISURE_MIN) sleep = f - LEISURE_MIN;
        return Math.max(0, sleep);
    }

    static double night(double shift, double debt, Services s) { return night(shift, debt, s, null); }

    /** Today's leisure after this shift and its night. */
    static double leisure(double shift, double debt, Services s, Population.Group g) { return Math.max(0, free(shift, s, g) - night(shift, debt, s, g)); }

    static double leisure(double shift, double debt, Services s) { return leisure(shift, debt, s, null); }

    /** A mood room at Tier II for this group: {an hour's worth, its value}, null of no use to it (the 183rd: an atheist in a chapel, a
     *  teetotaller at a dry pub's bar, one who never gambles; the 185th: a group that shuns the brothel) [m]. */
    static double[] room(String kind, Population.Group g, boolean drink) {
        return switch (kind) {
            case "Common room" -> new double[]{1, 5};
            case "Pub" -> !drink || leaning(g, "drink") == 0 ? new double[]{1, 5} : strong(g, "drink");
            case "Chapel" -> leaning(g, "faith") == 0 ? null : leaning(g, "faith") == 2 ? new double[]{1.5, 8} : new double[]{1, 5};
            case "Casino" -> leaning(g, "gambling") == 0 ? null : strong(g, "gambling");
            case "Brothel" -> leaning(g, "brothel") == 0 ? null : strong(g, "brothel");
            default -> null;
        };
    }

    private static double[] strong(Population.Group g, String k) { return leaning(g, k) == 2 ? new double[]{1.75, 10} : new double[]{1.5, 8}; }

    /** The same at its tier: each tier from II ±1 to its value (a chapel's priest a tier up, a room short of its power a tier down). */
    static double[] room(Room r, Population.Group g, boolean drink) {
        double[] v = room(r.kind(), g, drink);
        return v == null ? null : new double[]{v[0], v[1] + (r.tier() - 2)};
    }

    /** This group's recreation ({worth, value}): each room's for the share it serves (the rest of the people with none: an hour worth
     *  0.5, no value), the best of them, each other kind of use to it +2 for its share (variety, RimWorld's [G]); none: {0.5, 0}. */
    static double[] recreation(Services s, Population.Group g) {
        double[] best = {NO_FUN, 0};
        double variety = 0, bestShare = 0;
        java.util.Map<String, double[]> byKind = new java.util.LinkedHashMap<>();   // a kind's best room for this group
        for (Room rm : s.rooms()) {
            double[] r = room(rm, g, s.drink());
            double sh = Society.clamp(rm.share(), 0, 1);
            if (r == null || sh <= 0) continue;
            double[] e = {NO_FUN + (r[0] - NO_FUN) * sh, r[1] * sh, sh};
            byKind.merge(rm.kind(), e, (a, b) -> b[1] > a[1] ? b : a);
        }
        for (double[] e : byKind.values()) { variety += VARIETY * e[2]; if (e[1] > best[1]) { best = new double[]{e[0], e[1]}; bestShare = e[2]; } }
        return byKind.size() <= 1 ? best : new double[]{best[0], best[1] + variety - VARIETY * bestShare};
    }

    /** The leisure's mood line (the 182nd: *"Relaxation can be more effective with entertaiment"*): −10 with none of it, the group's
     *  best building's value with all it wants. */
    static double recreationLine(double leisure, Services s, Population.Group g) {
        double[] r = recreation(s, g);
        double got = Math.min(1, Math.max(0, leisure) * r[0] / want(g));
        return -10 + (r[1] + 10) * got;
    }
    static final double LIGHT = 1.2, HARD = 2.8, LEISURE = 1.4 / POINT, SLEEP = 1.0 / POINT;
    /** The buildings whose work is hard labour (04 §3: non-mechanized farm work, carrying water or wood) [the split mine]. */
    static final Set<String> HARD_WORK = Set.of("Field", "Pens", "Mill", "Well", "Kiln");
    /** The debt's stages as shares of the Sleep bar (04 §3's table, the average person's 100). */
    static final double[] AT = {0.09, 0.31, 0.52, 0.71};
    static final List<String> STAGES = List.of("Minor", "Advanced", "Critical", "Deadly");
    /** Each stage's mood line and its work's factor [EXAMPLE]. */
    static final double[] MOOD = {-3, -6, -10, -15}, WORK = {1, 1, 0.75, 0.5};

    /** Tonight's sleep in a base with a kitchen and running water, nothing else (the shift picker's figure). */
    static double night(double shift, double debt) { return night(shift, debt, Services.BASE); }

    /** The debt after a day of this shift. */
    static double debtAfter(double debt, double shift, Services s) { return Math.max(0, debt + NEED - night(shift, debt, s)); }

    /** An hour's food at a building's work: hard labour or the base's light work. */
    static double rate(Production.Building b) { return b != null && (b.site || HARD_WORK.contains(b.kind)) ? HARD : LIGHT; }

    /** The day's food points beyond the 8-hour day's 24 for a worker of this shift at this rate (an hour's points). */
    static double points(double shift, double rate) {
        double work = shift - NORMAL, sleep = night(shift, 0) - night(NORMAL, 0), other = -(work + sleep);   // against the 8-hour day's own night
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

    /** A day in a base with a kitchen and running water, nothing else. */
    static String day(Population.Group g, double shift, double bar) { return day(g, shift, bar, Services.BASE); }

    /**
     * A day passes for a group on its shift in this base: its leisure's mood line ("recreation"), the debt moves, its stage's line
     * ("sleep"); what the GM hears when the stage changes. {@code bar} its Sleep bar (50 + 10 × its statblock's Endurance; 100 unknown).
     */
    static String day(Population.Group g, double shift, double bar, Services sv) {
        int was = stage(g.sleepDebt, g.sleepBar);
        g.sleepBar = bar;
        g.leisure = leisure(shift, g.sleepDebt, sv, g);
        Society.live(g.moodLines, "recreation", (recreation(sv, g)[1] <= 0 ? "leisure, nothing to do" : "leisure") + " (" + Txt.f(Math.round(g.leisure * 10) / 10.0) + " h)",
                Math.round(recreationLine(g.leisure, sv, g) * 10) / 10.0);
        g.sleepDebt = Math.max(0, g.sleepDebt + NEED - night(shift, g.sleepDebt, sv, g));
        int s = stage(g.sleepDebt, bar);
        Society.live(g.moodLines, "sleep", s == 0 ? "" : STAGES.get(s - 1) + " sleep debt (" + Math.round(g.sleepDebt) + " h)", s == 0 ? 0 : MOOD[s - 1]);
        if (s == was) return null;
        return g.name + (s == 0 ? " has slept off its debt" : (s > was ? " is short of sleep: " : " sleeps better: ") + STAGES.get(s - 1) + " (" + Math.round(g.sleepDebt)
                + " h owed after " + Txt.f(night(shift, 0, sv, g)) + " h nights" + (WORK[s - 1] < 1 ? "; its work × " + Txt.f(WORK[s - 1]) : "") + ")");
    }
}
