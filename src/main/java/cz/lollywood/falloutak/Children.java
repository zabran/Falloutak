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
 *   <li><b>the laws</b> (the 197th, {@link Society#SCALES}): school from and until which age, how many lesson hours a week, work from which age.
 *   It leaves the rows once it is {@link #BODY}, its school is over and it may work: a grown-up as everybody, what it learnt joins the pool.
 *   The group's level is its grown people's: a child does not lower it, an untaught newcomer does, a little;</li>
 *   <li><b>the school</b>: a Nursery I only minds them, a Tier II teaches (the ruled lesson, 1 + its best carer's Leadership ÷ 25 an hour), a
 *   Tier III a quarter more. {@link #learnt}: the hours count in full to 26, half to 39, no more past them: PISA 2022's best systems give 24-27
 *   a week, those over 39 score worse [X, OECD]. Under {@link #SMALL} they have two thirds of the law's hours; before 6 a lesson is worth
 *   half (who starts to read at five is ahead of who starts at seven only till eleven: Suggate 2012 [X]);</li>
 *   <li><b>their work</b>: the hours of the group's shift the lessons leave, an hour of theirs worth {@link #hand} of a grown-up's (Lee and Kramer
 *   2008's table after Kramer's Maya villagers, by direct count of what an hour brings [R]), a help on top of the group's own ({@link #help}); they
 *   learn at it as anybody does, 1 XP an hour;</li>
 *   <li>a child eats {@link #EATS} of a grown-up's portion (FAO/WHO/UNU 2001's equations at a child's mean weight [inf]).</li>
 * </ul>
 */
final class Children {
    private Children() {}

    /** The age (years) of a grown body: the earliest it counts as one of the grown people. */
    static final int BODY = 15;
    static final double YEAR = 365 * 24;
    /** Under this age they have two thirds of the law's hours (Czech first classes have ~20 lessons a week, ninth ~31 [memory]). */
    static final int SMALL = 10, EARLY = 6;
    static final double SMALLS = 2 / 3.0, EARLYS = 0.5;
    /** The lesson hours a week that count in full, and those that count half. */
    static final double FULL = 26, HALF = 39;
    /** A Tier III school's books and computer. */
    static final double BOOKS = 1.25;
    /** Its food beside a grown-up's; Czechia's children among ten people (15.5 %), the most a new group may have. */
    static final double EATS = 0.65;
    static final int AMONG_TEN = 2, MOST_OF_TEN = 5;

    static final class Child {
        /** The world's hour it was born (below 0: before day D). */
        double born;
        /** What it has learnt, till it joins the pool. */
        double xp;
        /** Its lesson hours a week today: 0 without a seat in a school. */
        transient double lessons;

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

    /** So many of a new group's people are children, 3 to 13 years old (nobody added). */
    static void among(Population.Group g, int children, double now, Random rnd) {
        int n = Math.max(0, Math.min(Math.min(MOST_OF_TEN, children), g.heads - 1));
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

    // ------------------------------------------------------------------ the laws
    static int law(Population pop, String law) { return Society.number(pop, law); }

    /** The age it counts as a grown-up: a grown body, out of school, allowed to work. */
    static int grownAt(Population pop) { return Math.max(BODY, Math.max(law(pop, "work from"), law(pop, "school until"))); }

    /** The lesson hours a week the law asks of this age. */
    static double hours(Population pop, double age) {
        if (age < law(pop, "school from") || age >= law(pop, "school until")) return 0;
        return law(pop, "lessons") * (age < SMALL ? SMALLS : 1);
    }

    /** So many of these hours stay in the head. */
    static double learnt(double hours) { return Math.min(hours, FULL) + Math.max(0, Math.min(hours, HALF) - FULL) / 2; }

    /** An hour of its work beside an average grown-up's. */
    static double hand(double age) { return age < 4 ? 0 : age < 7 ? 0.48 : age < 10 ? 0.6 : age < 13 ? 0.73 : age < 16 ? 0.88 : 0.93; }

    /**
     * What a group that wants these thinks of the laws on the children [mine]: the families of little ones at work and of a school (the best
     * known, none, or one that takes the whole day), the scientists of a school; without a school the law on it is paper.
     */
    static double favour(Population pop, String wants) {
        int work = law(pop, "work from"), h = law(pop, "lessons"), until = law(pop, "school until");
        double f = 0;
        if (Society.has(wants, "families")) {
            f += work < 10 ? -15 : work < 12 ? -10 : work < BODY ? -5 : work > BODY ? 5 : 0;
            if (pop.schooled) f += h == 0 || until < 12 ? -5 : h > HALF ? -10 : h > 30 || h < 10 ? 0 : 5;
        }
        if (pop.schooled && Society.has(wants, "research")) f += h == 0 || until < 12 ? -5 : h >= 20 && until >= BODY ? 5 : 0;
        return f;
    }

    // ------------------------------------------------------------------ the school and the work
    /** What an hour teaches each pupil, the older first: the best school's seats before the next one's; 0 without a seat. */
    static double[] seats(Production pr, Map<String, Production.Worker> hands, int pupils) {
        double[] xp = new double[pupils];
        List<Production.Building> schools = new ArrayList<>();
        for (Production.Building b : pr.buildings) { Production.Kind k = b.kind(); if (k != null && k.children_per_crew > 0 && b.condition > 0 && lesson(b, hands) > 0) schools.add(b); }
        schools.sort(Comparator.comparingDouble((Production.Building b) -> -lesson(b, hands)));
        int at = 0;
        for (Production.Building b : schools) {
            double w = lesson(b, hands);
            for (int seats = (int) Math.floor(b.kind().children_per_crew * b.crew.size()); seats > 0 && at < pupils; seats--) xp[at++] = w;
        }
        return xp;
    }

    /** What an hour in this school teaches a pupil: its best carer's lesson, by its tier. */
    static double lesson(Production.Building b, Map<String, Production.Worker> hands) {
        double lead = 0;
        for (String id : b.crew) { Production.Worker w = hands.get(id); if (w != null) lead = Math.max(lead, w.skill("Leadership")); }
        return b.tier < 2 || b.crew.isEmpty() ? 0 : Rules.lessonXp(lead) * (b.tier >= 3 ? BOOKS : 1);
    }

    /** A day: they learn and help, and who is grown works from now on. */
    static List<String> day(FalloutakPlugin pl, List<Population.Group> ours, double now) {
        List<String> out = new ArrayList<>();
        Population pop = pl.roster.pop;
        List<Child> pupils = new ArrayList<>();
        int grown = grownAt(pop);
        for (Population.Group g : ours) {
            sync(g, now);
            int n = 0;
            for (Child c : new ArrayList<>(g.young)) if (c.age(now) >= grown) { g.young.remove(c); g.xp += c.xp; n++; }
            if (n > 0) {
                g.doing.merge("children", -n, Integer::sum);
                g.doing.values().removeIf(v -> v <= 0);
                String up = pl.roster.levelUp(g);
                out.add("* " + (n == 1 ? "A child" : n + " children") + " of " + g.name + (n == 1 ? " is " : " are ") + grown + " and work" + (n == 1 ? "s" : "") + " with the others from today." + (up.isEmpty() ? "" : " " + up));
            }
            for (Child c : g.young) { c.lessons = 0; if (hours(pop, c.age(now)) > 0) pupils.add(c); }
        }
        if (pl.production != null) {
            Map<String, Production.Worker> hands = new HashMap<>();
            for (Production.Worker w : pl.workforce().all()) hands.put(w.id(), w);
            pupils.sort(Comparator.comparingDouble(c -> c.born));
            double[] xp = seats(pl.production, hands, pupils.size());
            for (int i = 0; i < xp.length && xp[i] > 0; i++) {
                Child c = pupils.get(i);
                c.lessons = hours(pop, c.age(now));
                c.xp += learnt(c.lessons) * xp[i] * (c.age(now) < EARLY ? EARLYS : 1) / 7;
            }
            pop.schooled = seats(pl.production, hands, 1)[0] > 0;
        }
        for (Population.Group g : ours) g.helpPace = help(pop, g, now);
        return out;
    }

    /** The hours a week it works: the shift's that its lessons leave, from the law's age on. */
    static double works(Population pop, Population.Group g, Child c, double now) {
        return c.age(now) < law(pop, "work from") ? 0 : Math.max(0, 7.0 * pop.shift(g.name) - c.lessons);
    }

    /** The group's work with its children's help: 1, and their hands on top as a share of its grown ones; what they learn at it is theirs. */
    static double help(Population pop, Population.Group g, double now) {
        double sum = 0, week = 7.0 * Math.max(1, pop.shift(g.name));
        for (Child c : g.young) {
            double h = works(pop, g, c, now);
            if (h <= 0) continue;
            sum += hand(c.age(now)) * h / week;
            c.xp += h * Population.workXp("production") / 7;
        }
        return 1 + sum / Math.max(1, pop.grown(g.name));
    }

    /** The group's page: "3 children, 4 to 12 years old, 2 at school, 1 at work; the next is grown in 2.6 years; learnt so far: 120 XP". */
    static String line(Population pop, Population.Group g, double now) {
        if (g.young.isEmpty()) return "";
        double old = 0, small = 99, xp = 0;
        int school = 0, work = 0;
        for (Child c : g.young) {
            old = Math.max(old, c.age(now)); small = Math.min(small, c.age(now)); xp += c.xp;
            if (c.lessons > 0) school++;
            if (works(pop, g, c, now) > 0) work++;
        }
        int n = g.young.size();
        return n + (n == 1 ? " child, " + years(old) : " children, " + (int) small + " to " + years(old)) + " old"
                + (school > 0 ? ", " + school + " at school" : "") + (work > 0 ? ", " + work + " at work (+" + Math.round(100 * (g.helpPace - 1)) + " % on the group's)" : "")
                + "; " + (n == 1 ? "grown" : "the next is grown") + " in " + Txt.f(Math.round(10 * Math.max(0, grownAt(pop) - old)) / 10.0)
                + " years; learnt so far: " + Math.round(xp) + " XP, the group's when they are";
    }

    /** The faction's page: "school from 6 to 15, 24 h a week; work from 15". */
    static String laws(Population pop) {
        int h = law(pop, "lessons"), from = law(pop, "school from"), until = law(pop, "school until");
        return (h == 0 || until <= from ? "no school" : "school from " + from + " to " + until + ", " + h + " h a week (under " + SMALL + " " + Math.round(h * SMALLS) + ")") + "; work from " + law(pop, "work from");
    }

    /** The leader's four sliders. */
    static void lawPage(FalloutakPlugin pl, Player p, Consumer<Player> back) {
        Population pop = pl.roster.pop;
        List<Ui.In> in = new ArrayList<>();
        for (var e : Society.SCALES.entrySet()) {
            Society.Scale s = e.getValue();
            in.add(Ui.In.numberRange(e.getKey().replace(' ', '_'), net.kyori.adventure.text.Component.text(LABELS.get(e.getKey()) + " (" + s.unit() + ")"), s.least(), s.most()).step((float) s.step()).initial(law(pop, e.getKey())).width(300).build());
        }
        Menus.ask(p, "The law on children", "Lessons take a Nursery II (a classroom) or III and a carer for each 11 children. Hours over " + Txt.f(FULL) + " a week teach half as much, over " + Txt.f(HALF)
                        + " nothing more; under " + SMALL + " years they have two thirds of the hours. A child at work helps its group with the hours its lessons leave: at 7 an hour of it is worth 60 % of a grown-up's, at 10 73 %, at 13 88 %. "
                        + "It counts as a grown-up when it is " + BODY + ", out of school and allowed to work. Families are against work before " + BODY + " and against more than " + Txt.f(HALF) + " hours.",
                in, form("Set the law", "", (v, y) -> {
                    String shut = Society.lawShut(pop, Society.CHILDREN), old = laws(pop);
                    if (!shut.isEmpty()) { say(y, "! " + shut); back.accept(y); return; }
                    if (Society.founding(pop)) Society.found(pop);
                    for (String k : Society.SCALES.keySet()) Society.number(pop, k, v.getFloat(k.replace(' ', '_')));
                    if (law(pop, "school until") < law(pop, "school from")) Society.number(pop, "school until", law(pop, "school from"));
                    if (!old.equals(laws(pop))) Society.enacted(pop, Society.CHILDREN);
                    pl.roster.save();
                    say(y, "The law on children: " + laws(pop) + ".");
                    back.accept(y);
                }), back);
    }

    private static final Map<String, String> LABELS = Map.of("school from", "School from", "school until", "School until", "lessons", "Lessons", "work from", "Work from");

    private static String years(double age) { return (int) age + ((int) age == 1 ? " year" : " years"); }

    /** The GM: children who came, or one who left. */
    static void gmButton(FalloutakPlugin pl, Population.Group g, List<Ui.Btn> b, Consumer<Player> back) {
        b.add(btn("GM: its children (" + g.young.size() + ")", "who came with new people, by their age; or take the youngest away", x -> Menus.ask(x, "The children of " + g.name, "They count among its people and eat; school and work by the law on children.",
                List.of(Ui.In.numberRange("n", net.kyori.adventure.text.Component.text("More (below 0: fewer)"), -10, 20).step(1f).initial(1f).width(300).build(),
                        Ui.In.numberRange("a", net.kyori.adventure.text.Component.text("Years old"), 0, 17).step(1f).initial(8f).width(300).build()),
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
