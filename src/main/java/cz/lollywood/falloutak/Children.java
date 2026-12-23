package cz.lollywood.falloutak;

import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Consumer;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.form;
import static cz.lollywood.falloutak.Menus.say;

/**
 * TODO 191, THE CHILDREN ROUND (Lore `06` §7.1b; Marek 12-19, the 138th: *"school/nursery could be used as a place where to put children"*, the
 * 144th: *"the school or nursery - children round"*). RULED: the children are a part of a group's count, they eat and do no work
 * (`06` §7.1); teaching is *"just about gaining XP"*, a lesson hour 1 + the teacher's Leadership ÷ 25 (`06` §4). Mine, EXAMPLE:
 * <ul>
 *   <li><b>a row each</b> ({@link Child}: born, what it has learnt), in the group's heads and at "children" among its doings; nobody is
 *   added: a birth (an event), who comes with new people, the GM's count;</li>
 *   <li><b>at {@link #GROWN}</b> it works as everybody does (Czech school and labour law [R]) and what it learnt joins the group's pool. The
 *   group's level is its grown people's: a child does not lower it, an untaught newcomer does, a little;</li>
 *   <li><b>the school</b>: a Nursery from Tier II teaches those of {@link #PUPIL} and more it holds, {@link #LESSONS} lesson hours a week (the
 *   OECD's compulsory 804 and 922 a year in primary and lower secondary [R]), a Tier III a quarter more: with a good teacher (Leadership
 *   50) as much as a grown-up at work;</li>
 *   <li>a child eats {@link #EATS} of a grown-up's portion (FAO/WHO/UNU 2001's equations at a child's mean weight [inf]).</li>
 * </ul>
 */
final class Children {
    private Children() {}

    /** The ages (years) from which they are taught, and work. */
    static final int PUPIL = 6, GROWN = 15;
    static final double YEAR = 365 * 24;
    /** The lesson hours a week the year round: ~780-920 h a school year [R] over 52 weeks. */
    static final double LESSONS = 16;
    /** A Tier III school's books and computer. */
    static final double BOOKS = 1.25;
    /** Its food beside a grown-up's; a family's children among ten. */
    static final double EATS = 0.65;
    static final int FAMILY = 3;

    static final class Child {
        /** The world's hour it was born (below 0: before day D). */
        double born;
        /** What it has learnt, till it joins the pool. */
        double xp;

        Child() {}

        Child(double born) { this.born = born; }

        double age(double now) { return (now - born) / YEAR; }
    }

    /** So many children of these ages join the group's count. */
    static void add(Population.Group g, int n, double age, double now) {
        for (int i = 0; i < n; i++) g.young.add(new Child(now - age * YEAR));
        g.heads += Math.max(0, n);
        g.doing.merge("children", Math.max(0, n), Integer::sum);
        g.doing.values().removeIf(v -> v <= 0);
    }

    /** A family's children among a new group's people: {@link #FAMILY} of them, 3 to 13 years old (nobody added). */
    static void among(Population.Group g, double now, Random rnd) {
        int n = Math.min(FAMILY, g.heads - 1);
        for (int i = 0; i < n; i++) g.young.add(new Child(now - (3 + 11 * rnd.nextDouble()) * YEAR));
        if (n > 0) g.doing.put("children", n);
    }

    /** The rows follow the count: a birth by an older save is a newborn, a dead child's row goes (the youngest [m]). */
    static void sync(Population.Group g, double now) {
        int n = Math.max(0, g.doing.getOrDefault("children", 0));
        while (g.young.size() < n) g.young.add(new Child(now));
        g.young.sort(Comparator.comparingDouble(c -> c.born));
        while (g.young.size() > n) g.young.remove(g.young.size() - 1);
    }

    /** The lesson XP a week for each pupil, the older first: the best school's seats before the next one's; its little ones are only minded. */
    static double[] lessons(Production pr, Map<String, Production.Worker> hands, int pupils) {
        double[] xp = new double[pupils];
        List<Production.Building> schools = new ArrayList<>();
        for (Production.Building b : pr.buildings) { Production.Kind k = b.kind(); if (k != null && k.children_per_crew > 0 && b.tier >= 2 && b.condition > 0 && !b.crew.isEmpty()) schools.add(b); }
        schools.sort(Comparator.comparingDouble((Production.Building b) -> -week(b, hands)));
        int at = 0;
        for (Production.Building b : schools) {
            double w = week(b, hands);
            for (int seats = (int) Math.floor(b.kind().children_per_crew * b.crew.size()); seats > 0 && at < pupils; seats--) xp[at++] = w;
        }
        return xp;
    }

    /** What a week in this school teaches a pupil: its best carer's lesson, by its tier. */
    static double week(Production.Building b, Map<String, Production.Worker> hands) {
        double lead = 0;
        for (String id : b.crew) { Production.Worker w = hands.get(id); if (w != null) lead = Math.max(lead, w.skill("Leadership")); }
        return b.tier < 2 || b.crew.isEmpty() ? 0 : LESSONS * Rules.lessonXp(lead) * (b.tier >= 3 ? BOOKS : 1);
    }

    /** A day: they learn, and who is {@link #GROWN} works from now on. */
    static List<String> day(FalloutakPlugin pl, List<Population.Group> ours, double now) {
        List<String> out = new ArrayList<>();
        List<Child> pupils = new ArrayList<>();
        for (Population.Group g : ours) {
            sync(g, now);
            int n = 0;
            for (Child c : new ArrayList<>(g.young)) if (c.age(now) >= GROWN) { g.young.remove(c); g.xp += c.xp; n++; }
            if (n > 0) {
                g.doing.merge("children", -n, Integer::sum);
                g.doing.values().removeIf(v -> v <= 0);
                String up = pl.roster.levelUp(g);
                out.add("* " + (n == 1 ? "A child" : n + " children") + " of " + g.name + (n == 1 ? " is " : " are ") + GROWN + " and work" + (n == 1 ? "s" : "") + " with the others from today." + (up.isEmpty() ? "" : " " + up));
            }
            for (Child c : g.young) if (c.age(now) >= PUPIL) pupils.add(c);
        }
        if (pupils.isEmpty() || pl.production == null) return out;
        Map<String, Production.Worker> hands = new HashMap<>();
        for (Production.Worker w : pl.workforce().all()) hands.put(w.id(), w);
        pupils.sort(Comparator.comparingDouble(c -> c.born));
        double[] xp = lessons(pl.production, hands, pupils.size());
        for (int i = 0; i < xp.length; i++) pupils.get(i).xp += xp[i] / 7;
        return out;
    }

    /** The group's page: "3 children, 4 to 12 years old; the next works in 2.6 years; what they have learnt: 120 XP". */
    static String line(Population.Group g, double now) {
        if (g.young.isEmpty()) return "";
        double old = 0, small = 99, xp = 0;
        for (Child c : g.young) { old = Math.max(old, c.age(now)); small = Math.min(small, c.age(now)); xp += c.xp; }
        int n = g.young.size();
        return n + (n == 1 ? " child, " + years(old) : " children, " + (int) small + " to " + years(old)) + " old; " + (n == 1 ? "works" : "the next works") + " in " + Txt.f(Math.round(10 * Math.max(0, GROWN - old)) / 10.0)
                + " years; learnt so far: " + Math.round(xp) + " XP, the group's when they are " + GROWN;
    }

    private static String years(double age) { return (int) age + ((int) age == 1 ? " year" : " years"); }

    /** The GM: children who came, or one who left. */
    static void gmButton(FalloutakPlugin pl, Population.Group g, List<Ui.Btn> b, Consumer<Player> back) {
        b.add(btn("GM: its children (" + g.young.size() + ")", "who came with new people, by their age; or take the youngest away", x -> Menus.ask(x, "The children of " + g.name, "They eat and do no work until they are " + GROWN + ".",
                List.of(Ui.In.numberRange("n", net.kyori.adventure.text.Component.text("More (below 0: fewer)"), -10, 20).step(1f).initial(1f).width(300).build(),
                        Ui.In.numberRange("a", net.kyori.adventure.text.Component.text("Years old"), 0, GROWN - 1).step(1f).initial(8f).width(300).build()),
                form("Set", "", (v, y) -> {
                    int n = Math.round(v.getFloat("n"));
                    double now = pl.roster.pop.worldHours;
                    if (n > 0) add(g, n, v.getFloat("a"), now);
                    else if (n < 0) {
                        int k = Math.min(-n, g.young.size());
                        g.heads -= k;
                        g.doing.merge("children", -k, Integer::sum);
                        g.doing.values().removeIf(q -> q <= 0);
                        sync(g, now);
                    }
                    pl.roster.save();
                    say(y, g.name + ": " + g.young.size() + " children.");
                    back.accept(y);
                }), back)));
    }
}
