package cz.lollywood.falloutak;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Function;

/**
 * Captives (TODO 14, RULED 11-28, Marek: *"needs to be guarded, fed and healed. Can be nogotiated to join. Can be ransomed or sold as
 * slave. Can be used as slave worker (but still needs to be guarded). Can be harvested for organs or blood."*; the guard's skills,
 * 11-28 evening: *"survival for watch, leadership to use them correctly, with max of 100% (still lower than Leadership bring members
 * to)"*). A captive is one of the base's people ({@link Population.Person#captive}), outside any group: he eats and drinks as the
 * others. Pure Java: the tests run it. [the numbers EXAMPLE]
 * <ul>
 *   <li><b>the watch:</b> a group member on guard duty ({@link #GUARDING}) holds 1 + Survival / 25 captives (his group's statblock);
 *   each week the captives beyond what the guards hold each roll to escape: his Sneak against the best guard's Survival, an
 *   opposed roll, Sneak / (Sneak + Survival); with no guard at all he walks out;</li>
 *   <li><b>joining:</b> after a week taken, unharmed and fed (no day the base's people went short), a character talks him round:
 *   Rhetorics of at least 50 + 10 x his loyalty to his own side (the group round adds how well off he was there, his rank and the two
 *   sides' ideals); a try a week;</li>
 *   <li><b>a slave</b> works in the base as its people do, still guarded, at 25 % + the best guard's Leadership / 4 % of his own skill,
 *   at most 100 %;</li>
 *   <li><b>blood:</b> a bag (a quarter of his Blood) a week, and it harms him (his week starts again); <b>organs</b> for the grafts:
 *   he dies; <b>ransom or sale</b>: the GM's until the trade part; <b>set free</b>.</li>
 * </ul>
 */
final class Captives {
    private Captives() { }

    static final double WEEK = 168;
    /** The activity of a group member on guard duty over the captives. */
    static final String GUARDING = "Guarding";

    /** His loyalty to his own side by what he was (the recruiting difficulty 50 + 10 x this) [EXAMPLE]: a raider's band holds little,
     *  a patrol's discipline more, a caravan's pay between; the African League's fighter as a guard (12-08 (1)). */
    static final Map<String, Integer> LOYALTY = Map.of("raider", 1, Peoples.SHOW, 1, "raider-bow", 1, "raider-melee", 1, "patrol", 3, "trader", 2, "league", 3);

    /** A guard holds 1 + Survival / 25 captives. */
    static int holds(double survival) { return 1 + (int) Math.floor(Math.max(0, survival) / 25); }

    /** An unguarded captive's chance to escape in a week: his Sneak against the guard's Survival (Sneak / (Sneak + Survival)). */
    static double escape(double sneak, double survival) {
        double s = Math.max(0, sneak), v = Math.max(0, survival);
        return s + v <= 0 ? 0.5 : s / (s + v);
    }

    /** A slave's share of his own skill: 25 % + Leadership / 4 %, at most 100 %. */
    static double slaveShare(double leadership) { return Math.min(1, 0.25 + Math.max(0, leadership) / 400); }

    /** Talking him into joining: Rhetorics of at least this. */
    static int recruitNeed(int loyalty) { return 50 + 10 * Math.max(0, loyalty); }

    /** The watch over the captives: the guards on duty, how many they hold, the best Survival (the escape) and Leadership (the work). */
    record Watch(int guards, int holds, double survival, double leadership) {
        /** Dead Evidence: harder to get past them. */
        Watch harder(double by) { return by == 0 ? this : new Watch(guards, holds, survival + by, leadership); }
    }

    static boolean guarding(Population.Person p) {
        return !p.captive && p.activity != null && p.activity.trim().equalsIgnoreCase(GUARDING) && !p.group.isBlank();
    }

    /** TODO 65: the watch of the rows guarding and of every group's heads set to guard ({@link Population.Group#doing}). */
    static Watch watch(Population pop, Function<String, Character> statblock) {
        Watch w = watch(pop.people, statblock);
        int g = w.guards(), h = w.holds();
        double sv = w.survival(), ld = w.leadership();
        for (Population.Group gr : pop.groups) {
            int n = 0;
            for (var e : gr.doing.entrySet()) if (Population.guardActivity(e.getKey())) n += Math.max(0, e.getValue());
            n = Math.min(n, gr.heads);
            if (n <= 0) continue;
            Character sb = statblock.apply(gr.name);
            double s = sb == null ? 0 : sb.skill("Survival"), l = sb == null ? 0 : sb.skill("Leadership");
            g += n;
            h += n * holds(s);
            sv = Math.max(sv, s);
            ld = Math.max(ld, l);
        }
        return new Watch(g, h, sv, ld);
    }

    static Watch watch(List<Population.Person> people, Function<String, Character> statblock) {
        int g = 0, h = 0;
        double sv = 0, ld = 0;
        for (Population.Person p : people) {
            if (!guarding(p)) continue;
            Character sb = statblock.apply(p.group);
            double s = sb == null ? 0 : sb.skill("Survival"), l = sb == null ? 0 : sb.skill("Leadership");
            g++;
            h += holds(s);
            sv = Math.max(sv, s);
            ld = Math.max(ld, l);
        }
        return new Watch(g, h, sv, ld);
    }

    static List<Population.Person> of(Population pop) {
        List<Population.Person> l = new ArrayList<>();
        for (Population.Person p : pop.people) if (p.captive) l.add(p);
        return l;
    }

    /** His own sheet: a human with his side's attributes and no points, his skills from them alone (his Sneak, his work). */
    static Character sheet(Population.Person p) {
        Character c = new Character();
        c.applyTemplate(p.species == null || p.species.isBlank() ? "Human" : p.species);
        for (int i = 0; i < 7; i++) c.base[i] = c.tpl().fixedAttr(i) ? 0 : (p.a != null && p.a.length == 7 ? p.a[i] : 5);
        c.name = p.name;
        return c;
    }

    /** Takes one in: a captive among the base's people (a free name). */
    static Population.Person take(Population pop, String name, String from, int[] a, int hp, int hpMax, String blood, double now) {
        Population.Person p = new Population.Person();
        String n = name == null || name.isBlank() ? "Captive" : name;
        for (int k = 2; pop.person(n) != null; k++) n = name + " (" + k + ")";
        p.name = n;
        p.captive = true;
        p.from = from == null ? "" : from;
        p.loyalty = LOYALTY.getOrDefault(p.from, 2);
        p.a = a == null || a.length != 7 ? new int[]{5, 5, 5, 5, 5, 5, 5} : a.clone();
        p.hpMax = Math.max(1, hpMax);
        p.hp = Math.max(1, Math.min(p.hpMax, hp));
        p.blood = blood == null ? "" : blood;
        p.since = now;
        p.activity = "Bound";
        p.state = "captive";
        pop.people.add(p);
        return p;
    }

    /**
     * Why he cannot yet be talked to, or null: a week since he was taken or harmed, every day of it fed ({@code shortDay} = the last
     * day the base's people went short), a week since the last try.
     */
    static String notYet(Population.Person p, double now, long shortDay) {
        if (p.spared && p.lastTalk < p.since) return null;   // the 214th, Snatcher: he could have been killed and was not
        if (now - p.since < WEEK) return "a week taken and unharmed first (" + Math.round(WEEK - (now - p.since)) + " h more)";
        if ((shortDay + 1) * 24.0 > p.since) return "he went hungry this week: a whole week fed first (the base's people went short on day " + shortDay + ")";
        if (now - p.lastTalk < WEEK) return "a week since the last try (" + Math.round(WEEK - (now - p.lastTalk)) + " h more)";
        return null;
    }

    /** A try at talking him round (below the need a roll, {@link Try}): ok = he joins. A failed try waits a week. */
    static Try.Roll talk(Population.Person p, double rhetorics, double now) {
        p.lastTalk = now;
        return Try.at(null, rhetorics, recruitNeed(p.loyalty));
    }

    /** He joins a group: one of its people from now on. */
    static void join(Population.Person p, String group) {
        p.captive = false;
        p.slave = false;
        p.group = group;
        p.activity = "Idling";
        p.state = "";
    }

    /** His blood drawn: a bag; it harms him (his week starts again). Null when done, else why not. */
    static String bleed(Population.Person p, double now) {
        if (now - p.bledAt < WEEK) return "his blood was taken " + Math.round(now - p.bledAt) + " h ago: a week between bags (a quarter of his Blood)";
        p.bledAt = now;
        p.since = now;
        return null;
    }

    /**
     * The week's escapes: the captives beyond what the guards hold (the last taken first: the newest are the least watched [mine]) each
     * roll, his Sneak against the best guard's Survival. Returns the ones who got away (already out of the base's people).
     */
    static List<Population.Person> week(Population pop, Watch w, Random rnd) { return week(pop, w, rnd, i -> 1); }

    /**
     * The same with the base's holding cells (the 138th: *"a holding cell - yes, add that option. At least T1-3."*): the captives the
     * guards do not hold go into the cells first, the best cell first; in a cell his roll is x its factor ({@code cell} of his place
     * among them, 1 beyond the cells), and with no guard at all he must still break out of it (the factor alone) [the order mine].
     */
    static List<Population.Person> week(Population pop, Watch w, Random rnd, java.util.function.IntToDoubleFunction cell) {
        List<Population.Person> caps = of(pop);
        List<Population.Person> out = new ArrayList<>();
        int free = caps.size() - w.holds();
        if (free <= 0) return out;
        caps.sort((x, y) -> Double.compare(y.since, x.since));
        for (int i = 0; i < free; i++) {
            Population.Person p = caps.get(i);
            double sneak = sheet(p).skill("Sneak");
            double chance = (w.guards() == 0 ? 1 : escape(sneak, w.survival())) * cell.applyAsDouble(i);
            if (rnd.nextDouble() < chance) out.add(p);
        }
        pop.people.removeAll(out);
        return out;
    }

    /** Every week begun between two moments of the world's clock (hours): the weekly escape rolls. */
    static int weeksCrossed(double before, double after) {
        return (int) Math.max(0, Math.floor(after / WEEK) - Math.floor(before / WEEK));
    }

    static String describe(Population.Person p, double now) {
        return p.name + (p.from.isBlank() ? "" : " (" + p.from + ")") + (p.slave ? " · a slave at work" : " · bound") + " · HP " + p.hp + "/" + p.hpMax
                + " · taken " + Math.round((now - p.since) / 24) + " days ago" + (p.blood.isBlank() ? "" : " · blood " + p.blood)
                + " · loyalty " + p.loyalty + " (Rhetorics " + recruitNeed(p.loyalty) + " to talk him round)";
    }

}
