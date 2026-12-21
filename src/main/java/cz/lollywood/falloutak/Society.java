package cz.lollywood.falloutak;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * THE SOCIETY, STAGE 2 (`06b-SOCIETY` §0, §2, §3; TODO 118; Marek's 32nd: RimWorld's kind of mood for EVERY GROUP, *"no for players"*;
 * the 164th: *"mood and loyalty should have some notable effects, so that they cannot be just ignored"*). Every group has two sums of
 * lines, each with its reason, value and days (as the reputation's, `06` §6): its **mood** (how its people live: 50 + the live and
 * dated thoughts, the bar moving to it at most +12 up and −8 down a day, RimWorld's hourly caps read as a day) and its **loyalty** to its
 * faction's leader (−100 … +100 on the reputation's bands: its lines + (mood − 50) ÷ 2). Their effects: a group's work × the mood's
 * factor (+0.4 % a point above 50, −1 % below: the record's +12 % at 80, Stellaris's shape) × its dues (all its work reaches the common
 * store at ≥ +20, half from −19, none at ≤ −20); a weekly roll for breaks below 35 / 20 / 5 (a day's work lost, a brawl the GM rules,
 * a week idle; then +40 for 3 days) and for an inspiration at 50 and more. The numbers from RimWorld [G], the chances [mine, EXAMPLE].
 * Pure Java: the tests run it.
 */
final class Society {
    private Society() {}

    /** A line of a sum: its key (one line a key), the reason shown, the value, and the world hour it ends ({@code -1} live). */
    static final class Line {
        String key = "", reason = "";
        double value;
        double until = -1;

        Line() {}

        Line(String key, String reason, double value, double until) { this.key = key; this.reason = reason; this.value = value; this.until = until; }

        boolean live() { return until < 0; }
    }

    static final double BASE = 50, UP_A_DAY = 12, DOWN_A_DAY = 8, HOURS_A_DAY = 24;

    /** The sum of the lines standing at {@code now}: the live and the dated not yet ended. */
    static double sum(List<Line> lines, double now) {
        double s = 0;
        for (Line l : lines) if (l.live() || l.until > now) s += l.value;
        return s;
    }

    /** The dated lines ended by {@code now} leave. */
    static void expire(List<Line> lines, double now) { lines.removeIf(l -> !l.live() && l.until <= now); }

    /** A live line by its key: set, or gone at 0. */
    static void live(List<Line> lines, String key, String reason, double value) {
        lines.removeIf(l -> l.live() && l.key.equals(key));
        if (Math.abs(value) > 1e-9) lines.add(new Line(key, reason, value, -1));
    }

    /** A dated line for {@code days}: a new one of the same key replaces the old (no stacking) unless the key is "". */
    static void add(List<Line> lines, String key, String reason, double value, double days, double now) {
        if (!key.isEmpty()) lines.removeIf(l -> !l.live() && l.key.equals(key));
        lines.add(new Line(key, reason, value, now + days * HOURS_A_DAY));
    }

    // ------------------------------------------------------------------ mood
    /** Where the mood heads: 50 + its lines. */
    static double target(Population.Group g, double now) { return clamp(BASE + sum(g.moodLines, now), 0, 100); }

    /** The bar moves to the target, at most +12 up and −8 down a day (RimWorld's caps an hour, as our day). */
    static double step(double bar, double target, double days) {
        if (target > bar) return Math.min(target, bar + UP_A_DAY * days);
        return Math.max(target, bar - DOWN_A_DAY * days);
    }

    /** The mood's factor on a group's work: × (1 + 0.004 × (mood − 50)) above 50, × (1 + 0.01 × (mood − 50)) below (06b §2). */
    static double output(double mood) {
        double m = clamp(mood, 0, 100);
        return m >= BASE ? 1 + 0.004 * (m - BASE) : 1 + 0.01 * (m - BASE);
    }

    // ------------------------------------------------------------------ loyalty
    /** A group's loyalty: its lines + (mood − 50) ÷ 2, on −100 … +100. */
    static double loyalty(Population.Group g, double now) { return clamp(sum(g.loyaltyLines, now) + (g.mood - BASE) / 2, -100, 100); }

    /** Its band (the reputation's, `06` §6): loyal ≥ +50, content ≥ +20, restive above −20, disloyal above −50, hostile. */
    static String band(double loyalty) {
        if (loyalty >= 50) return "loyal";
        if (loyalty >= 20) return "content";
        if (loyalty > -20) return "restive";
        if (loyalty > -50) return "disloyal";
        return "hostile";
    }

    /** Its dues: the share of its work that reaches the common store (06b §3): all at ≥ +20, half above −20, none at ≤ −20. */
    static double dues(double loyalty) { return loyalty >= 20 ? 1 : loyalty > -20 ? 0.5 : 0; }

    /** A group's pace at work: 0 in a break, else the mood's factor × its dues. */
    static double pace(Population.Group g, double now) {
        if (g == null) return 1;
        if (now < g.idleUntil || g.striking) return 0;
        return output(g.mood) * dues(loyalty(g, now)) * g.lawPace;
    }

    // ------------------------------------------------------------------ the live thoughts of the players' base
    /**
     * Today's state of the base the live thoughts read: the meals' tier (0 none) and the share short, the best beds' tier (0 none) and
     * the floor a head against the crowding's, below ground, a building without power, the days unwashed, the recreation's value (0
     * none), the days since the prologue began (−1 none), the base's buildings.
     */
    record State(double foodTier, double foodShort, int bedTier, double floorShare, boolean below, boolean dark, double unwashed,
                 int recreation, double daysIn, int buildings) { }

    /** The thoughts the base's state gives every group of it (06b §2; RimWorld's values [G], the mapping [mine]). */
    static void liveMood(Population.Group g, State s) {
        List<Line> l = g.moodLines;
        live(l, "food", s.foodTier >= 3 - 1e-9 ? "fine meals (Food III)" : s.foodTier >= 2 - 1e-9 ? "poor meals (Food II)" : "raw or no meals",
                s.foodTier <= 0 ? 0 : s.foodTier >= 3 - 1e-9 ? 5 : s.foodTier >= 2 - 1e-9 ? -4 : -7);
        live(l, "hunger", s.foodShort >= 0.5 ? "starving" : "hungry", s.foodShort >= 0.5 ? -12 : s.foodShort > 0.1 ? -6 : 0);
        live(l, "beds", "the beds (Tier " + Rules.roman(Math.max(1, s.bedTier)) + ")", switch (s.bedTier) { case 0 -> -7; case 1 -> -7; case 2 -> -3; case 3 -> 0; default -> 4; });
        live(l, "space", s.floorShare < 0.5 ? "confined" : "cramped", s.floorShare < 0.5 ? -10 : s.floorShare < 1 ? -5 : 0);
        live(l, "below", "under ground", s.below ? -7 : 0);
        live(l, "dark", "no power: darkness", s.dark ? -5 : 0);
        live(l, "wash", s.unwashed > 3 ? "unwashed" : "washed", s.unwashed > 3 ? -3 : s.unwashed <= 1 ? 3 : 0);
        live(l, "recreation", s.recreation <= 0 ? "no recreation" : "recreation", s.recreation <= 0 ? -10 : s.recreation);
        live(l, "hope", s.daysIn < 8 ? "initial hope" : "hope", s.daysIn < 0 ? 0 : s.daysIn < 8 ? 10 : s.daysIn < 16 ? 5 : 0);
        live(l, "expectations", "low expectations", expectations(s.buildings));
    }

    /** RimWorld's expectations by the colony's wealth (+30 … 0), here by the base's buildings [the steps mine, EXAMPLE]. */
    static int expectations(int buildings) {
        if (buildings <= 12) return 30;
        if (buildings <= 20) return 24;
        if (buildings <= 30) return 18;
        if (buildings <= 45) return 12;
        if (buildings <= 65) return 6;
        return 0;
    }

    /** The mood spreads (Barsade [R]): another group below 35 sharing the base −3, one at 65 or more +4. */
    static void spread(Population.Group g, List<Population.Group> others) {
        boolean low = false, high = false;
        for (Population.Group o : others) {
            if (o == g) continue;
            if (o.mood < 35) low = true;
            if (o.mood >= 65) high = true;
        }
        live(g.moodLines, "spread-low", "another group's despair", low ? -3 : 0);
        live(g.moodLines, "spread-high", "another group's cheer", high ? 4 : 0);
    }

    /** A death among the faction: −3 for 6 days on every group, −10 for 20 on his own (RimWorld's colonist and friend [G]). */
    static void death(Population pop, String group, double now) {
        for (Population.Group g : pop.groups) {
            if (!g.faction.isEmpty()) continue;
            boolean his = g.name.equalsIgnoreCase(group);
            add(g.moodLines, "", his ? "one of us died" : "a death in the base", his ? -10 : -3, his ? 20 : 6, now);
        }
    }

    // ------------------------------------------------------------------ the day and the week
    /** Breaks' weekly chances below 35 / 20 / 5 and their idle days [mine, EXAMPLE]. */
    static final double MINOR = 1 / 3.0, MAJOR = 0.5;

    /**
     * A day passes for a group: its dated lines end, the bar moves, a break's catharsis comes after it; on a new week its roll (a break
     * or an inspiration). Returns what the GM and the players should hear.
     */
    static List<String> day(Population.Group g, double now, boolean newWeek, Random rnd) {
        List<String> out = new ArrayList<>();
        expire(g.moodLines, now);
        expire(g.loyaltyLines, now);
        if (g.catharsisDue && now >= g.idleUntil) {
            add(g.moodLines, "catharsis", "after the break", 40, 3, now);
            g.catharsisDue = false;
        }
        g.mood = step(g.mood, target(g, now), 1);
        if (!newWeek || now < g.idleUntil) return out;
        double m = g.mood;
        if (m < 5) {
            g.idleUntil = now + 7 * HOURS_A_DAY;
            g.catharsisDue = true;
            out.add(g.name + " gave up: a week idle (mood " + Math.round(m) + ")");
        } else if (m < 20 && rnd.nextDouble() < MAJOR) {
            g.idleUntil = now + HOURS_A_DAY;
            g.catharsisDue = true;
            out.add(g.name + " broke down: a brawl or a wrecked thing (the GM's), a day's work lost (mood " + Math.round(m) + ")");
        } else if (m < 35 && rnd.nextDouble() < MINOR) {
            g.idleUntil = now + HOURS_A_DAY;
            g.catharsisDue = true;
            out.add(g.name + " sulks: a day's work lost (mood " + Math.round(m) + ")");
        } else if (m >= 50 && rnd.nextDouble() < (m - 50) / 100) {
            out.add(g.name + " is inspired: the next craft one rarity up, or a room's repair doubled (the GM's, event #47; mood " + Math.round(m) + ")");
        }
        return out;
    }


    // ------------------------------------------------------------------ stage 3: clout, offices, governments, laws (06b §4-§6)
    /** The governments (06b §5; RULED 164th-166th) [the lines mine, from the games]. */
    static final List<String> GOVERNMENTS = List.of("appointed", "council", "assembly", "strongman", "prince", "monarchy", "theocracy",
            "chiefdom", "command", "cyberocracy", "company", "households");

    /** The offices and their skills (RULED 164th, 166th; the skills mine). */
    static final java.util.Map<String, String> OFFICES = new java.util.LinkedHashMap<>();
    static {
        OFFICES.put("Quartermaster", "Economy");
        OFFICES.put("Guard Captain", "Leadership");
        OFFICES.put("Foreman", "Engineering");
        OFFICES.put("Doctor", "Medicine");
        OFFICES.put("Speaker", "Rhetorics");
        OFFICES.put("Main Researcher", "Computer Science");
        OFFICES.put("Spymaster", "Sneak");
        OFFICES.put("Bishop", "Rhetorics");
        OFFICES.put("AI Steward", "Computer Science");
    }

    /** The laws and their options, the first the default (RULED 164th: shifts, food, territory, trade, pay, group rights, others). */
    static final java.util.Map<String, List<String>> LAWS = new java.util.LinkedHashMap<>();
    static {
        LAWS.put("food", List.of("equal", "workers first", "fighters first", "children first", "leaders first"));
        LAWS.put("rations", List.of("full", "reduced", "hunger"));
        LAWS.put("pay", List.of("shares", "common store", "wages"));
        LAWS.put("rights", List.of("none", "a vote", "arms", "own stores", "own trade", "leave"));
        LAWS.put("territory", List.of("open", "tolls", "closed"));
        LAWS.put("trade", List.of("free", "licensed", "the faction only"));
        LAWS.put("justice", List.of("fines", "work", "prison", "exile", "death"));
        LAWS.put("service", List.of("volunteers", "one in ten", "all able"));
        LAWS.put("faith", List.of("free", "one faith", "banned"));
    }

    /** The shift law's choices (06b §6). */
    static final List<Integer> SHIFTS = List.of(6, 8, 10, 12, 14);

    /** The interests a group may hold (06b §3), the first what most of its people do decides [mine]. */
    static final List<String> INTERESTS = List.of("hours", "food", "safety", "research", "families", "faith", "trade");

    static String law(Population pop, String law) { return pop.laws.getOrDefault(law, LAWS.get(law).get(0)); }

    /** The rations' share of a full day's food (06b §6): reduced × 0.8, hunger × 0.5. */
    static double rations(Population pop) { return switch (law(pop, "rations")) { case "reduced" -> 0.8; case "hunger" -> 0.5; default -> 1; }; }

    /**
     * Each group's clout (06b §4): its people × √level (RULED 164th, 211), × 2 while armed, + 5 % of the faction's a seat held; the sum
     * 100 %. {@code armed}: its guards or its rows' weapons; {@code seats}: the offices each group holds.
     */
    static java.util.Map<String, Double> clout(Population pop, java.util.function.Predicate<Population.Group> armed, java.util.Map<String, Integer> seats) {
        java.util.Map<String, Double> raw = new java.util.LinkedHashMap<>();
        double sum = 0;
        for (Population.Group g : pop.groups) {
            if (!g.faction.isEmpty()) continue;
            int n = pop.members(g.name);
            if (n <= 0) continue;
            double r = n * Math.sqrt(Math.max(1, Population.level(g.xp, n))) * (armed.test(g) ? 2 : 1);
            raw.put(g.name, r);
            sum += r;
        }
        double base = sum;
        for (var e : raw.entrySet()) e.setValue(e.getValue() + 0.05 * base * seats.getOrDefault(e.getKey(), 0));
        double total = 0;
        for (double v : raw.values()) total += v;
        java.util.Map<String, Double> out = new java.util.LinkedHashMap<>();
        for (var e : raw.entrySet()) out.put(e.getKey(), total <= 0 ? 0 : e.getValue() / total);
        return out;
    }

    /**
     * The political lines of a group, recomputed each day (06b §3, §5, §6; the values mine from the games): the leader, the government,
     * an office or none, the laws for or against its interest, its shift; and the laws' pace (the common store).
     */
    static void politics(Population pop, Population.Group g, double leaderLeadership, double clout, boolean seated, String interest, boolean short_) {
        List<Line> l = g.loyaltyLines;
        live(l, "leader", "the leader's Leadership", pop.leader.isEmpty() ? 0 : leaderLeadership / 10);
        double gov = switch (pop.government) {
            case "appointed" -> pop.appointerGone ? -30 : -10;
            case "assembly" -> 10;
            case "council" -> clout < 0.04 ? -10 : 0;
            case "theocracy" -> interest.equals("faith") ? 15 : -20;
            case "cyberocracy" -> -10;
            default -> 0;
        };
        live(l, "government", "the " + pop.government + (pop.government.equals("appointed") && pop.appointerGone ? " (its appointer gone)" : ""), gov);
        live(l, "office", seated ? "one of us in office" : "powerful, no office", seated ? 15 : clout >= 0.2 ? -40 : 0);
        double fav = 0;
        String food = law(pop, "food");
        boolean first = food.equals("workers first") && interest.equals("hours") || food.equals("fighters first") && interest.equals("safety")
                || food.equals("children first") && interest.equals("families") || food.equals("leaders first") && seated;
        if (!food.equals("equal")) fav += (first ? 5 : -5) * (short_ ? 2 : 1);
        if (!law(pop, "rations").equals("full") && (interest.equals("food") || interest.equals("families"))) fav -= 10;
        switch (law(pop, "pay")) {
            case "common store" -> fav += interest.equals("families") ? 10 : interest.equals("hours") ? -10 : 0;
            default -> { }
        }
        String rights = law(pop, "rights");
        if (!rights.equals("none")) fav += Math.min(20, 10 * rights.split(",").length);
        String justice = law(pop, "justice");
        if (justice.equals("death") || justice.equals("prison")) fav += interest.equals("safety") ? 5 : -5;
        switch (law(pop, "service")) {
            case "all able" -> fav += interest.equals("safety") ? 5 : interest.equals("hours") ? -5 : 0;
            case "volunteers" -> fav += interest.equals("safety") ? -5 : 0;
            default -> { }
        }
        switch (law(pop, "faith")) {
            case "one faith" -> fav += interest.equals("faith") ? 10 : -10;
            case "banned" -> fav += interest.equals("faith") ? -20 : 0;
            default -> { }
        }
        if (law(pop, "trade").equals("the faction only") && interest.equals("trade")) fav -= 10;
        int shift = pop.shift(g.name);
        if (interest.equals("hours")) fav += shift <= 8 ? 10 : shift >= 12 ? -10 : 0;
        live(l, "laws", "the laws for or against its " + interest, fav);
        live(g.moodLines, "shift", "a " + shift + "-hour day", -1.5 * (shift - 8));   // 8 h 0; each 2 h −3 (06b §2)
        String r = law(pop, "rations");
        live(g.moodLines, "rations", r + " rations", r.equals("reduced") ? -6 : r.equals("hunger") ? -12 : 0);
        g.lawPace = law(pop, "pay").equals("common store") && interest.equals("hours") ? 0.9 : 1;   // Plymouth's equal shares [R]
    }


    // ------------------------------------------------------------------ stage 4: the ladder (06b §7)
    /** A plot (06b §7): its goal, its groups, the countdown's end (−1 not running) and the ultimatum's (−1 none yet). */
    static final class Plot {
        String id = "", goal = "leader";
        List<String> groups = new ArrayList<>();
        double countdown = -1, ultimatum = -1;
    }

    /** The plots' goals: a new leader, the plotters' demand, a new government (06b §7; leaving waits for the door, `06c` §5). */
    static final List<String> GOALS = List.of("leader", "demand", "government");

    /** The weekly ladder's chances [mine, EXAMPLE]: a restive group demands, a disloyal one strikes half the weeks and joins a plot. */
    static final double STRIKE = 0.5, JOIN = 0.5, STRIKE_END = 0.08, JUMP = 30, THIRD = 1 / 3.0;

    /** What a demand asks by the interest (06b §3) [mine]. */
    static String demandOf(String interest) {
        return switch (interest) {
            case "food" -> "better food"; case "safety" -> "more guards and arms"; case "research" -> "the lab's tools";
            case "families" -> "the children fed first"; case "faith" -> "a place to pray"; case "trade" -> "free trade";
            default -> "shorter shifts";
        };
    }

    /** The plot a group is in, or null. */
    static Plot plotOf(Population pop, Population.Group g) {
        for (Plot p : pop.plots) if (p.id.equals(g.plot)) return p;
        return null;
    }

    /** The plot of this goal, made if none. */
    static Plot plotFor(Population pop, String goal) {
        for (Plot p : pop.plots) if (p.goal.equals(goal)) return p;
        Plot p = new Plot();
        p.id = "plot" + (pop.plots.size() + 1) + "-" + goal;
        p.goal = goal;
        pop.plots.add(p);
        return p;
    }

    static void join(Population pop, Population.Group g, String goal) {
        if (!g.plot.isEmpty()) return;
        Plot p = plotFor(pop, goal);
        if (!p.groups.contains(g.name)) p.groups.add(g.name);
        g.plot = p.id;
    }

    /** A plot's clout: its groups' shares. */
    static double clout(Plot p, java.util.Map<String, Double> clout) {
        double s = 0;
        for (String n : p.groups) s += clout.getOrDefault(n, 0.0);
        return s;
    }

    /** The goal a group plots for [mine]: the armed a new leader, the restless poor a new government, else their demand. */
    static String goalOf(Population.Group g, String interest, boolean armed) {
        return armed ? "leader" : interest.equals("families") ? "government" : "demand";
    }

    /**
     * The week's ladder (06b §7) for the faction's groups: a demand, a strike, a plot, the jump; a plot at a third of the clout starts its
     * countdown (4 weeks, a week after a jump); its end the ultimatum. {@code interest} and {@code armed} by group. Returns the news.
     */
    static List<String> ladder(Population pop, List<Population.Group> ours, java.util.Map<String, Double> clout,
                               java.util.function.Function<Population.Group, String> interest, java.util.function.Predicate<Population.Group> armed,
                               double now, Random rnd) {
        List<String> out = new ArrayList<>();
        java.util.Set<String> jumped = new java.util.HashSet<>();
        for (Population.Group g : ours) {
            double l = loyalty(g, now), drop = Double.isNaN(g.lastLoyalty) ? 0 : g.lastLoyalty - l;
            boolean jump = drop >= JUMP;
            g.lastLoyalty = l;
            String in = interest.apply(g);
            if (jump || l <= -50 || l <= -20 && rnd.nextDouble() < JOIN) {
                if (g.plot.isEmpty()) {   // it joins the strongest plot there is, else starts one for its own goal (CK's factions)
                    Plot best = null;
                    for (Plot q : pop.plots) if (best == null || clout(q, clout) > clout(best, clout)) best = q;
                    join(pop, g, best != null ? best.goal : goalOf(g, in, armed.test(g)));
                    out.add(g.name + " plots for " + plotOf(pop, g).goal + (jump ? " (its loyalty fell " + Math.round(drop) + " in a week)" : ""));
                }
                if (jump) jumped.add(g.plot);
            }
            if (l <= -20 && !g.striking && (l <= -50 || rnd.nextDouble() < STRIKE)) { g.striking = true; out.add(g.name + " strikes: its people stop work"); }
            else if (l > -20 && l < 20 && g.demand.isEmpty() && !g.striking) {
                g.demand = demandOf(in);
                g.demandUntil = now + 7 * HOURS_A_DAY;
                out.add(g.name + " demands " + g.demand + " within 7 days");
            }
            if (l > -20 && !jump && !g.plot.isEmpty()) {   // won back: it leaves its plot
                Plot p = plotOf(pop, g);
                if (p != null) p.groups.remove(g.name);
                g.plot = "";
                out.add(g.name + " leaves the plot");
            }
        }
        pop.plots.removeIf(p -> p.groups.isEmpty());
        for (Plot p : pop.plots) {   // a plot wants what its strongest group wants
            Population.Group lead = null;
            for (String n : p.groups) { Population.Group x = pop.group(n); if (x != null && (lead == null || clout.getOrDefault(n, 0.0) > clout.getOrDefault(lead.name, 0.0))) lead = x; }
            if (lead != null) p.goal = goalOf(lead, interest.apply(lead), armed.test(lead));
        }
        for (Plot p : pop.plots) {
            if (p.countdown < 0 && clout(p, clout) >= THIRD) {
                p.countdown = now + (jumped.contains(p.id) ? 7 : 28) * HOURS_A_DAY;
                out.add("! The plot for " + p.goal + " (" + String.join(", ", p.groups) + ") holds " + Math.round(clout(p, clout) * 100)
                        + " % of the clout: its ultimatum in " + (jumped.contains(p.id) ? "a week" : "4 weeks"));
            }
        }
        return out;
    }

    /** A day of the ladder: a demand's end (ignored −10 for 30 days), a strike ending on its own (8 % a day, back with nothing −10), a countdown's end (the ultimatum). */
    static List<String> ladderDay(Population pop, Population.Group g, double now, Random rnd) {
        List<String> out = new ArrayList<>();
        if (!g.demand.isEmpty() && now >= g.demandUntil) {
            add(g.loyaltyLines, "demand", "its demand ignored", -10, 30, now);
            out.add(g.name + "'s demand (" + g.demand + ") went unanswered");
            g.demand = "";
        }
        if (g.striking && rnd.nextDouble() < STRIKE_END) {
            g.striking = false;
            add(g.loyaltyLines, "strike", "its strike gave nothing", -10, 30, now);
            out.add(g.name + " goes back to work with nothing (its strike broke)");
        }
        return out;
    }

    /** The countdowns ended today: the plot's ultimatum to the leader (3 days to answer, then refused). */
    static List<String> ultimatums(Population pop, double now) {
        List<String> out = new ArrayList<>();
        for (Plot p : pop.plots) if (p.countdown >= 0 && now >= p.countdown && p.ultimatum < 0) {
            p.ultimatum = now + 3 * HOURS_A_DAY;
            out.add("! ULTIMATUM: " + String.join(", ", p.groups) + " demand " + goalText(p) + ": accept or refuse within 3 days (The faction)");
        }
        return out;
    }

    static String goalText(Plot p) { return switch (p.goal) { case "leader" -> "a new leader"; case "government" -> "a new government"; default -> "their demands met"; }; }

    // ------------------------------------------------------------------ the answers
    static List<String> grant(Population.Group g, double now) {
        add(g.loyaltyLines, "demand", "its demand granted", 10, 30, now);
        String d = g.demand;
        g.demand = "";
        return List.of(g.name + "'s demand granted: " + d);
    }

    static List<String> promise(Population.Group g, double now) {
        add(g.loyaltyLines, "promise", "a promise made", 10, 60, now);
        g.demand = "";
        return List.of(g.name + " was promised it (keep it: +10 for 60 days, break it: −20 for 120)");
    }

    static void keep(Population.Group g, double clout, boolean kept, double now) {
        g.loyaltyLines.removeIf(l -> l.key.equals("promise"));
        if (kept) add(g.loyaltyLines, "promise", "a promise kept", 10, 60, now);
        else add(g.loyaltyLines, "promise", "a promise broken", clout >= 0.2 ? -30 : -20, 120, now);
    }

    static List<String> refuse(Population.Group g, double now) {
        add(g.loyaltyLines, "demand", "its demand refused", -10, 30, now);
        g.demand = "";
        return List.of(g.name + "'s demand refused");
    }

    /** The Speaker talks a demand down: Rhetorics against its difficulty (50 + |loyalty| [EXAMPLE]), a roll below the need (TODO 61-62). */
    static List<String> talkDown(Population.Group g, double rhetorics, double now, Random rnd) {
        double need = 50 + Math.abs(loyalty(g, now)), p = Math.min(1, rhetorics / need);
        boolean ok = rnd.nextDouble() < p;
        if (ok) g.demand = "";
        else add(g.loyaltyLines, "talk", "talked at, not heard", -5, 14, now);
        return List.of(ok ? g.name + " is talked round (" + Math.round(p * 100) + " %)" : g.name + " will not be talked round (" + Math.round(p * 100) + " %)");
    }

    static List<String> concede(Population.Group g, double now) {
        g.striking = false;
        add(g.loyaltyLines, "strike", "its strike won", 10, 30, now);
        g.demand = "";
        return List.of(g.name + " won its strike and goes back to work");
    }

    /** Force (06b §3, §7): on the group −20 for a year, on every group of the faction −10 (a strongman −5). */
    static void force(Population pop, Population.Group g, String why, double now) {
        add(g.loyaltyLines, "", why, -20, 365, now);
        for (Population.Group o : pop.groups)
            if (o.faction.isEmpty()) add(o.loyaltyLines, "", "the leader's force (" + why + ")", pop.government.equals("strongman") || pop.government.equals("prince") ? -5 : -10, 365, now);
    }

    /** Break a strike with a group of guards at +20 or more (06b §7); null when done, else why not. */
    static String breakStrike(Population pop, Population.Group g, Population.Group guards, double now) {
        if (guards == null || guards == g) return "no other group to send";
        if (loyalty(guards, now) < 20) return guards.name + " will not (loyalty " + Math.round(loyalty(guards, now)) + ", needs +20)";
        g.striking = false;
        force(pop, g, "its strike broken", now);
        return null;
    }

    /** Arrest a plot's ringleaders: its countdown starts over (4 weeks), force on its groups. */
    static List<String> arrest(Population pop, Plot p, double now) {
        p.countdown = -1;
        p.ultimatum = -1;
        for (String n : p.groups) { Population.Group g = pop.group(n); if (g != null) force(pop, g, "its ringleaders arrested", now); }
        return List.of("The plot's ringleaders arrested: it starts over");
    }

    /** The ultimatum accepted: its goal happens (CK3: the leader pays: every group −5 for 60 days [mine]). */
    static List<String> accept(Population pop, Plot p, String newLeader, String newGovernment, double now) {
        List<String> out = new ArrayList<>();
        switch (p.goal) {
            case "leader" -> { pop.leader = newLeader == null ? "" : newLeader; out.add("The leader steps down: " + (pop.leader.isEmpty() ? "nobody yet (the GM names one)" : pop.leader)); }
            case "government" -> { pop.government = newGovernment; out.add("The government becomes the " + newGovernment); }
            default -> out.add("The plotters' demands are met");
        }
        for (String n : p.groups) {
            Population.Group g = pop.group(n);
            if (g == null) continue;
            add(g.loyaltyLines, "plot", "the plot won", 20, 60, now);
            g.plot = "";
            g.striking = false;
            g.demand = "";
        }
        for (Population.Group o : pop.groups) if (o.faction.isEmpty() && !p.groups.contains(o.name)) add(o.loyaltyLines, "", "the leader gave way", -5, 60, now);
        pop.plots.remove(p);
        return out;
    }

    /**
     * The ultimatum refused: A COUP (06b §7): the plot wins with its clout ÷ (its + the loyal groups' at +20) [the record: 227 of 457
     * succeeded], else it is crushed (force on its groups). A tenth of each side's heads fall [EXAMPLE]; {@code dead} gets (group, how many).
     */
    static List<String> coup(Population pop, Plot p, java.util.Map<String, Double> clout, String newLeader, String newGovernment, double now, Random rnd,
                             java.util.function.BiConsumer<String, Integer> dead) {
        double mine = clout(p, clout), loyal = 0;
        for (Population.Group o : pop.groups) if (o.faction.isEmpty() && !p.groups.contains(o.name) && loyalty(o, now) >= 20) loyal += clout.getOrDefault(o.name, 0.0);
        double win = mine + loyal <= 0 ? 0.5 : mine / (mine + loyal);
        boolean won = rnd.nextDouble() < win;
        List<String> out = new ArrayList<>();
        out.add("! COUP: " + String.join(", ", p.groups) + " rise (" + Math.round(win * 100) + " % to win): " + (won ? "they WIN" : "they are crushed"));
        for (Population.Group o : pop.groups) {
            if (!o.faction.isEmpty() || o.heads <= 0) continue;
            boolean fought = p.groups.contains(o.name) || loyalty(o, now) >= 20;
            if (fought) { int n = Math.max(0, (int) Math.round(o.heads * 0.1)); if (n > 0) dead.accept(o.name, n); }
        }
        if (won) out.addAll(accept(pop, p, newLeader, newGovernment, now));
        else {
            for (String n : p.groups) {
                Population.Group g = pop.group(n);
                if (g == null) continue;
                force(pop, g, "its coup crushed", now);
                g.plot = "";
                g.striking = false;
            }
            pop.plots.remove(p);
        }
        return out;
    }

    /** One line a sum for a page: its value and its lines, the biggest first. */
    static String describe(List<Line> lines, double now) {
        List<Line> l = new ArrayList<>();
        for (Line x : lines) if (x.live() || x.until > now) l.add(x);
        l.sort((a, b) -> Double.compare(Math.abs(b.value), Math.abs(a.value)));
        StringBuilder sb = new StringBuilder();
        for (Line x : l) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(x.reason).append(' ').append(x.value > 0 ? "+" : "").append(Txt.f(Math.round(x.value * 10) / 10.0));
            if (!x.live()) sb.append(" (").append(Math.max(1, Math.round((x.until - now) / HOURS_A_DAY))).append(" d)");
        }
        return sb.toString();
    }

    static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }

    static String pct(double f) { return String.format(Locale.ROOT, "%+d %%", Math.round((f - 1) * 100)); }
}
