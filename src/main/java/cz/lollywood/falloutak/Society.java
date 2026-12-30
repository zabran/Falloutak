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

    /** The 180th: the dated lines standing at {@code now} keep {@code keep} of their value (a leader gone); how many there were. */
    static int soften(List<Line> lines, double now, double keep) {
        int n = 0;
        for (Line l : lines) if (!l.live() && l.until > now) { l.value *= keep; n++; }
        return n;
    }

    /** A share as a signed whole percent: +12 %, −3 %, 0 %. */
    static String signPct(double share) { long v = Math.round(share * 100); return (v > 0 ? "+" : v < 0 ? "−" : "") + Math.abs(v) + " %"; }

    /** A government whose rule rides on the leader's person (06b §5): a strongman's, a prince's. */
    static boolean personal(String government) { return government.equals("strongman") || government.equals("prince"); }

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
        return output(g.mood) * dues(loyalty(g, now)) * g.lawPace * g.helpPace * Shifts.work(g) * Venereal.work(g);   // TODO 73: a deep sleep debt slows it
    }

    // ------------------------------------------------------------------ the live thoughts of the players' base
    /**
     * Today's state of the base the live thoughts read: the meals' tier (0 none) and the share short, the best beds' tier (0 none) and
     * the floor a head against the crowding's, below ground, a building without power, the days unwashed, the recreation's value (0
     * none), the days since the prologue began (−1 none), the base's buildings.
     */
    record State(double foodTier, double foodShort, int bedTier, double floorShare, boolean below, boolean dark, double unwashed,
                 int recreation, double daysIn, int buildings, double laundry, double villa) {
        State(double foodTier, double foodShort, int bedTier, double floorShare, boolean below, boolean dark, double unwashed, int recreation, double daysIn, int buildings) {
            this(foodTier, foodShort, bedTier, floorShare, below, dark, unwashed, recreation, daysIn, buildings, 0, 0);
        }
    }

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
        // the mood run (Lore `07e` §1h, the 138th: the laundry *"should also affect mood"*): clean clothes +2, a family's own house +4,
        // each for the share of the base it serves
        live(l, "clothes", "clean clothes", Math.round(2 * clamp(s.laundry, 0, 1) * 10) / 10.0);
        live(l, "villa", "a family's own house", Math.round(4 * clamp(s.villa, 0, 1) * 10) / 10.0);
        // the recreation line is the day's ({@link Shifts#day}, the 182nd): its leisure's hours by the best building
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
        LAWS.put(Flesh.LAW, List.of(Flesh.BURIED, Flesh.EATEN));                                     // the 212th ({@link Flesh})
        LAWS.put("brothel", List.of("free", "licensed", "banned"));                                  // the 186th ({@link Venereal})
        LAWS.put("disease", List.of("voluntary", "duty to be treated", "duty and tracing"));
        LAWS.putAll(Joining.LAWS);                                                                    // the 232nd: leaving, newcomers, slavery
    }

    /** The shift law's choices (06b §6). */
    static final List<Integer> SHIFTS = List.of(6, 8, 10, 12, 14);

    /** A law with a number, set on a slider: its least, its most, its step, its default, its unit. */
    record Scale(int least, int most, int step, int standard, String unit) { }

    /**
     * The laws on the children (the 197th: *"lets make it a law when children start working and when they start/end school"*, *"some other
     * law slider in place for how much are kids forced (how many hours do they need to learn)"*): what they do is {@link Children}'s.
     */
    static final java.util.Map<String, Scale> SCALES = new java.util.LinkedHashMap<>();
    static {
        SCALES.put("school from", new Scale(4, 12, 1, 6, "years"));
        SCALES.put("school until", new Scale(6, 18, 1, 15, "years"));
        SCALES.put("lessons", new Scale(0, 50, 2, 24, "h a week"));
        SCALES.put("work from", new Scale(6, 18, 1, 15, "years"));
    }

    /** A law's number: what was set, else its default. */
    static int number(Population pop, String law) {
        Scale s = SCALES.get(law);
        try { return (int) clamp(Integer.parseInt(pop.laws.getOrDefault(law, "" + s.standard())), s.least(), s.most()); } catch (NumberFormatException e) { return s.standard(); }
    }

    static void number(Population pop, String law, double value) {
        Scale s = SCALES.get(law);
        pop.laws.put(law, "" + (int) clamp(Math.round(value), s.least(), s.most()));
    }

    /** The interests a group may hold (06b §3), from what its people are and do ({@link Wants}). */
    static final List<String> INTERESTS = List.of("hours", "food", "safety", "research", "families", "faith", "trade");

    static String law(Population pop, String law) {
        if (!Raids.of().isEmpty() && Joining.LAWS.containsKey(law)) return Joining.law(Raids.of(), law);   // the 265th: the people's we live in
        return pop.laws.getOrDefault(law, LAWS.get(law).get(0));
    }

    // ------------------------------------------------------------------ a law takes its time (06b §6; the 253rd, Marek 12-30: *"modeling the political process of preparing and changing laws ... but with being able to set all laws on creating a faction"*)
    /** Each law changes at most once in {@value #LAW_DAYS} days ({@link #ORDERS} at any time); a faction just founded sets them all as it likes for its first {@value #FOUNDING} hours. */
    static final int LAW_DAYS = 30, FOUNDING = 24;
    /** The children's law, four numbers set together. */
    static final String CHILDREN = "children";
    /** THE ORDERS OF THE DAY (Marek 12-30: *"make them into 2 categories - the rations and some other that concerns daily function should be possible to change any time, the others just once 30 days"*): how much is eaten
     *  and who eats first, whether the gate stands open and to whom [which ones besides the rations: mine]; the shifts were free always. */
    static final List<String> ORDERS = List.of("rations", "food", "territory", Joining.COMING);

    /** The laws as their page lists them: the orders of the day first. */
    static List<java.util.Map.Entry<String, List<String>>> ordersFirst() {
        List<java.util.Map.Entry<String, List<String>>> l = new ArrayList<>(LAWS.entrySet());
        l.sort(java.util.Comparator.comparingInt(e -> ORDERS.contains(e.getKey()) ? ORDERS.indexOf(e.getKey()) : ORDERS.size()));
        return l;
    }

    /** Somebody of ours leads for the first time: from now it is their faction, its laws all open. */
    static void found(Population pop) { if (pop.founded < 0) pop.founded = pop.worldHours; }

    /** Its first day; one that has no law yet begins with its first. */
    static boolean founding(Population pop) { return pop.founded < 0 ? pop.laws.isEmpty() : pop.worldHours < pop.founded + FOUNDING; }

    /** The days until this law may change again; 0 now. */
    static int lawWait(Population pop, String law) {
        Double at = pop.lawHours.get(law);
        return at == null || ORDERS.contains(law) || founding(pop) ? 0 : (int) Math.max(0, Math.ceil((at + LAW_DAYS * 24.0 - pop.worldHours) / 24));
    }

    /** May it change now: "" yes, else why not. A change is written down by {@link #enacted}. */
    static String lawShut(Population pop, String law) {
        if (!Raids.of().isEmpty() && Joining.LAWS.containsKey(law)) return "the law on " + law + " is " + Diplomacy.name(Raids.of()) + "'s: your groups live among them";
        int d = lawWait(pop, law);
        return d <= 0 ? "" : "the law on " + law + " was changed lately: a new one is ready in " + d + (d == 1 ? " day" : " days");
    }

    static void enacted(Population pop, String law) {
        if (pop.founded < 0 && pop.laws.isEmpty()) found(pop);
        pop.lawHours.put(law, pop.worldHours);
    }

    /** A law changed by whoever rules; the same option again is no change. What it says, or "! why not". */
    static String enact(Population pop, String law, String option) {
        if (law(pop, law).equals(option)) return "The law on " + law + " says so already.";
        String no = lawShut(pop, law);
        if (!no.isEmpty()) return "! " + no;
        enacted(pop, law);
        pop.laws.put(law, option);
        return (ORDERS.contains(law) ? "The order on " : "The law on ") + law + ": " + option + ".";
    }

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
            int n = pop.grown(g.name);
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
    /** The government's line on a group of these interests and this clout (06b §5); a world group's too (221). */
    static double governmentLine(Population pop, String interest, double clout) {
        return switch (pop.government) {
            case "appointed" -> pop.appointerGone ? -30 : -10;
            case "assembly" -> 10;
            case "council" -> clout < 0.04 ? -10 : 0;
            case "theocracy" -> has(interest, "faith") ? 15 : -20;
            case "cyberocracy" -> -10;
            default -> 0;
        };
    }

    /** The laws for or against a group of these interests (06b §6; a comma list: a world group of a faith faction holds the faith too, the
     *  181st); {@code seated} one of it in office, {@code short_} the food short. */
    static double lawsFavour(Population pop, String group, String interest, boolean seated, boolean short_) {
        double fav = 0;
        String food = law(pop, "food");
        boolean first = food.equals("workers first") && has(interest, "hours") || food.equals("fighters first") && has(interest, "safety")
                || food.equals("children first") && has(interest, "families") || food.equals("leaders first") && seated;
        if (!food.equals("equal")) fav += (first ? 5 : -5) * (short_ ? 2 : 1);
        if (!law(pop, "rations").equals("full") && (has(interest, "food") || has(interest, "families"))) fav -= 10;
        switch (law(pop, "pay")) {
            case "common store" -> fav += has(interest, "families") ? 10 : has(interest, "hours") ? -10 : 0;
            default -> { }
        }
        String rights = law(pop, "rights");
        if (!rights.equals("none")) fav += Math.min(20, 10 * rights.split(",").length);
        String justice = law(pop, "justice");
        if (justice.equals("death") || justice.equals("prison")) fav += has(interest, "safety") ? 5 : -5;
        switch (law(pop, "service")) {
            case "all able" -> fav += has(interest, "safety") ? 5 : has(interest, "hours") ? -5 : 0;
            case "volunteers" -> fav += has(interest, "safety") ? -5 : 0;
            default -> { }
        }
        switch (law(pop, "faith")) {
            case "one faith" -> fav += has(interest, "faith") ? 10 : -10;
            case "banned" -> fav += has(interest, "faith") ? -20 : 0;
            default -> { }
        }
        Population.Group own = pop.group(group);   // the 186th's two laws [the values mine]: the families for them, the faith for a ban
        boolean fond = own != null && Shifts.leaning(own, "brothel") == 2;
        switch (law(pop, "brothel")) {
            case "licensed" -> fav += has(interest, "families") ? 5 : 0;
            case "banned" -> fav += (has(interest, "faith") ? 10 : has(interest, "families") ? 5 : 0) - (fond ? 10 : 0);
            default -> { }
        }
        if (!law(pop, "disease").equals("voluntary")) fav += (has(interest, "families") ? 5 : 0) - (fond && law(pop, "disease").equals("duty and tracing") ? 5 : 0);
        if (law(pop, Flesh.LAW).equals(Flesh.EATEN)) fav += has(interest, "faith") ? Flesh.FAITH : Flesh.LOYALTY;   // the 212th
        if (law(pop, "trade").equals("the faction only") && has(interest, "trade")) fav -= 10;
        fav += Children.favour(pop, interest);   // the 197th: the laws on the children
        fav += Joining.favour(pop, interest);    // the 232nd: leaving, newcomers, slavery
        int shift = pop.shift(group);
        if (has(interest, "hours")) fav += shift <= 8 ? 10 : shift >= 12 ? -10 : 0;
        return fav;
    }

    /** Does this comma list of interests hold {@code one}? */
    static boolean has(String interests, String one) {
        for (String s : interests.split(",")) if (s.trim().equals(one)) return true;
        return false;
    }

    static void politics(Population pop, Population.Group g, double leaderLeadership, double clout, boolean seated, String interest, boolean short_) {
        List<Line> l = g.loyaltyLines;
        live(l, "leader", "the leader's Leadership", pop.leader.isEmpty() ? 0 : leaderLeadership / 10);
        double gov = governmentLine(pop, interest, clout);
        live(l, "government", "the " + pop.government + (pop.government.equals("appointed") && pop.appointerGone ? " (its appointer gone)" : ""), gov);
        live(l, "office", seated ? "one of us in office" : "powerful, no office", seated ? 15 : clout >= 0.2 ? -40 : 0);
        double fav = lawsFavour(pop, g.name, interest, seated, short_);
        if (fav < 0 && Feats.grey.getAsBoolean()) fav /= 2;   // the 214th, Grey Eminence
        live(l, "laws", "the laws" + (interest.isEmpty() ? "" : " for or against its " + interest.replace(",", ", ")), fav);
        g.moodLines.removeIf(x -> x.live() && x.key.equals("shift"));   // the 182nd: the day's leisure and sleep carry a long shift now
        String r = law(pop, "rations");
        live(g.moodLines, "rations", r + " rations", r.equals("reduced") ? -6 : r.equals("hunger") ? -12 : 0);
        g.lawPace = law(pop, "pay").equals("common store") && has(interest, "hours") ? 0.9 : 1;   // Plymouth's equal shares [R]
    }


    // ------------------------------------------------------------------ stage 4: the ladder (06b §7)
    /** A plot (06b §7): its goal, its groups, the countdown's end (−1 not running) and the ultimatum's (−1 none yet). */
    static final class Plot {
        String id = "", goal = "leader";
        List<String> groups = new ArrayList<>();
        double countdown = -1, ultimatum = -1;
        /** Stage 4b (06b §8, back a plot): a backer's committed fighters as a share of the clout, and who backs it. */
        double backing;
        String backer = "";
        /** The 168th: the coup waits for its battle (*"if players can be there, it should be battle"*), its result set by the GM. */
        boolean coupPending;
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
        double s = p.backing;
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
        boolean ok = rnd.nextDouble() < p || Feats.breaks(Feats.hand);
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
        double mild = Capers.iron(pop.leader) ? 0.5 : 1;   // the 236th: Little Putin leads by force, and pays half for it
        add(g.loyaltyLines, "", why, -20 * mild, 365, now);
        for (Population.Group o : pop.groups)
            if (o.faction.isEmpty()) add(o.loyaltyLines, "", "the leader's force (" + why + ")", (personal(pop.government) ? -5 : -10) * mild, 365, now);
    }

    /** Break a strike with a group of guards at +20 or more (06b §7); null when done, else why not. */
    static String breakStrike(Population pop, Population.Group g, Population.Group guards, double now) {
        if (guards == null || guards == g) return "no other group to send";
        int least = Capers.iron(pop.leader) ? 0 : 20;
        if (loyalty(guards, now) < least) return guards.name + " will not (loyalty " + Math.round(loyalty(guards, now)) + ", needs " + (least == 0 ? "0" : "+" + least) + ")";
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

    /** The ultimatum accepted: its goal happens (CK3: the leader pays: every group −5 for 60 days [mine]); a strongman or a prince who
     *  steps down leaves his passing lines softened (the 180th, {@link Abroad#leaderGone}). */
    static List<String> accept(Population pop, Plot p, String newLeader, String newGovernment, double now) { return accept(pop, p, newLeader, newGovernment, now, false); }

    private static List<String> accept(Population pop, Plot p, String newLeader, String newGovernment, double now, boolean coup) {
        List<String> out = new ArrayList<>();
        if (!coup && p.goal.equals("leader") && personal(pop.government)) out.add(Abroad.leaderGone(Diplomacy.US, pop, now));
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
        return coup(pop, p, clout, newLeader, newGovernment, now, rnd, dead, null);
    }

    /** As above; {@code battle} the result of the coup's battle the GM played (168th), null = the roll. */
    static List<String> coup(Population pop, Plot p, java.util.Map<String, Double> clout, String newLeader, String newGovernment, double now, Random rnd,
                             java.util.function.BiConsumer<String, Integer> dead, Boolean battle) {
        p.coupPending = false;
        double mine = clout(p, clout), loyal = 0;
        for (Population.Group o : pop.groups) if (o.faction.isEmpty() && !p.groups.contains(o.name) && loyalty(o, now) >= 20) loyal += clout.getOrDefault(o.name, 0.0);
        double win = mine + loyal <= 0 ? 0.5 : mine / (mine + loyal);
        boolean won = battle != null ? battle : rnd.nextDouble() < win;
        List<String> out = new ArrayList<>();
        out.add("! COUP: " + String.join(", ", p.groups) + (p.backer.isEmpty() ? "" : " backed by " + p.backer) + " rise ("
                + (battle != null ? "the battle" : Math.round(win * 100) + " % to win") + "): " + (won ? "they WIN" : "they are crushed"));
        for (Population.Group o : pop.groups) {
            if (!o.faction.isEmpty() || o.heads <= 0) continue;
            boolean fought = p.groups.contains(o.name) || loyalty(o, now) >= 20;
            if (fought) { int n = Math.max(0, (int) Math.round(o.heads * 0.1)); if (n > 0) dead.accept(o.name, n); }
        }
        if (won) { out.add(Abroad.leaderGone(Diplomacy.US, pop, now)); out.addAll(accept(pop, p, newLeader, newGovernment, now, true)); }   // the 180th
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

    // ------------------------------------------------------------------ stage 4b: schemes, spycraft (06b §8; RULED 164th, 165th)
    /**
     * A scheme (06b §8; the 164th: *"Spycraft would use Sneak + Rhetorics. Ploting murder ..., internal faction changes, coup,
     * rebelion etc."*): its kind; its schemer (a name) and his side ("" ours, else a faction's key); its target (a person, a group, a
     * plot's id, a building's id, a store row "Type|tier|rarity"; none to uncover); against whom ("" ours, else a faction's key); its
     * agents (no cap, the 165th); an agent placed inside (needed against another faction); the fighters it commits (back a plot); the
     * schemer's spycraft and the defence's (−1: from his sheet; our Spymaster's or Guard Captain's); its start; found out.
     */
    static final class Scheme {
        String id = "", kind = "incite", schemer = "", side = "", target = "", against = "";
        /** The 171st (*"Stage Coup and Generic Scheme (for when players want to do something else) with adjustable difficulty and
         *  severity"*): a scheme of one's own's aim in words; its severity ("" by its kind, {@link #severity}). */
        String goal = "", severity = "";
        int agents, fighters;
        boolean placed, discovered;
        double skill = -1, defence = -1, started;
        /** What the schemer brought at its start besides his spycraft: a bribe ({@link Bribe}), an evening's music among them ({@link Music}). */
        double slip;
        /** Its fighters' level (back a plot; the 170th: *"why lvl 1?"*): −1 = the schemer's group's, set when it succeeds. */
        double level = -1;
    }

    static final List<String> SCHEMES = List.of("murder", "incite", "sway", "back", "sabotage", "steal", "uncover", "coup", "own");

    /** How grave a scheme is (the 171st): what its discovery costs the schemer's side, its standing with the wronged faction −10, −30,
     *  −60 (CK3's exposed scheme: a malus from the target, jail, a rival [G, community]; the numbers mine, EXAMPLE); a minor one found
     *  among us is a rebuke, the others an arrest at hand. */
    static final List<String> SEVERITIES = List.of("minor", "serious", "grave");

    static String severity(Scheme s) {
        if (SEVERITIES.contains(s.severity)) return s.severity;
        return s.kind.equals("coup") ? "grave" : "serious";
    }

    /** What its discovery costs (a standing's points). */
    static double loss(Scheme s) {
        return switch (severity(s)) { case "minor" -> 10; case "grave" -> 60; default -> FOUND_LOSS; };
    }

    /** The difficulties a scheme of one's own may take (the 171st), as the defence it schemes against [mine, EXAMPLE]: −1 = the side's
     *  own defence (our Spymaster's or Guard Captain's, another faction's 55). */
    static final java.util.Map<String, Double> DIFFICULTIES = new java.util.LinkedHashMap<>();
    static {
        DIFFICULTIES.put("as the defence", -1.0);
        DIFFICULTIES.put("easy", 25.0);
        DIFFICULTIES.put("average", 55.0);
        DIFFICULTIES.put("hard", 100.0);
        DIFFICULTIES.put("very hard", 150.0);
    }

    /** 06b §8: the schemer's spycraft ÷ 10 % at most 30 %, 10 % an agent, the defender's ÷ 10 % off, at most 90 % (CK3, Civ VI [G]);
     *  found: 5 % + 1 % an agent + (the defender's − the schemer's) ÷ 20 % [m]; incite and sway ±20 for 3 months (Imperator, Civ VI [G]);
     *  found out −30 (a serious one, {@link #loss}); another faction's defence unknown 55 [EXAMPLE: the 170th's 40 on the old half-and-half
     *  spycraft, + the new shape's 15]; a hand carries 5 units [EXAMPLE]; sabotage wrecks the building
     *  (Civ VI's spy pillages the district [G]: condition 0, its crew repairs it); a stolen technology is a find of 30 % (`08` §2: a
     *  schematic, a lab's records), at most 50 % with the others (the 170th: *"steeling some expensive things or technology recipe"*). */
    static final double SCHEMER_MAX = 0.30, AN_AGENT = 0.10, SUCCESS_MAX = 0.90, FOUND = 0.05, FOUND_AGENT = 0.01,
            SWAY = 20, SWAY_DAYS = 90, FOUND_LOSS = 30, FOREIGN_DEFENCE = 55, STOLEN_FIND = 30, FIND_MAX = 50;
    static final int A_HAND = 5;
    /** A stolen technology's target: this prefix and the research card's id. */
    static final String TECH = "tech:";

    static String schemeText(String kind) {
        return switch (kind) {
            case "murder" -> "a person killed (a leader: the succession by the government)";
            case "incite" -> "a group's loyalty −20 for 3 months";
            case "sway" -> "a group's loyalty +20 for 3 months (another faction's schemer: its standing with them)";
            case "back" -> "the schemer's fighters count in a plot's clout (a backed coup)";
            case "sabotage" -> "a building wrecked (its condition 0: its crew repairs it)";
            case "steal" -> "a store's units (5 a hand: the schemer and each agent), its valuables, or a technology's records (a find of 30 %)";
            case "coup" -> "a group rises at once against the leader (a coup: the battle with the players there, else the roll)";
            case "own" -> "what the schemer names, at the difficulty and severity set: the GM plays it out";
            default -> "the schemes against his side found out";
        };
    }

    /** A week's success: spycraft ÷ 10 % (at most 30 %) + 10 % an agent − the defender's ÷ 10 %, at most 90 % (06b §8). */
    static double success(double schemer, int agents, double defender) {
        return clamp(Math.min(SCHEMER_MAX, schemer / 1000) + AN_AGENT * agents - defender / 1000, 0, SUCCESS_MAX);
    }

    /** A week's discovery, a roll of its own: 5 % + 1 % an agent + (the defender's − the schemer's spycraft) ÷ 20 % (06b §8). */
    static double discovery(double schemer, int agents, double defender) {
        return clamp(FOUND + FOUND_AGENT * agents + (defender - schemer) / 2000, 0, 1);
    }

    /** Its agents come from the groups at −20 or less to the leader: our own people's scheme against our own rule; else from the loyal (+20). */
    static boolean hostileAgents(Scheme s) {
        return s.side.isEmpty() && s.against.isEmpty() && !s.kind.equals("sway") && !s.kind.equals("uncover");
    }

    /** How many are willing to be its agents (06b §8): each from a group at ≤ −20 to the target or ≥ +20 to the schemer; another
     *  faction's schemer brings his own (the GM's count). */
    static int willing(Population pop, Scheme s, double now) {
        if (!s.side.isEmpty()) return Integer.MAX_VALUE;
        boolean hostile = hostileAgents(s);
        int n = 0;
        for (Population.Group g : pop.groups) {
            if (!g.faction.isEmpty()) continue;
            double l = loyalty(g, now);
            if (hostile ? l <= -20 : l >= 20) n += pop.members(g.name);
        }
        return n;
    }

    /** Starts a scheme: null when started, else why not. */
    static String start(Population pop, Scheme s, double now) {
        if (!SCHEMES.contains(s.kind)) return "no such scheme: " + s.kind;
        if (s.schemer == null || s.schemer.isBlank()) return "no schemer";
        if (s.kind.equals("own") && (s.goal == null || s.goal.isBlank())) return "a scheme of your own needs its aim in words";
        if ((s.target == null || s.target.isBlank()) && !s.kind.equals("uncover") && !s.kind.equals("own")) return "no target";
        if (!s.severity.isEmpty() && !SEVERITIES.contains(s.severity)) return "no such severity: " + s.severity;
        if (s.kind.equals("coup") && s.against.isEmpty()) {   // the 171st, HOI4's coup [G]: it needs those who will rise
            Population.Group g = pop.group(s.target);
            if (g == null || !g.faction.isEmpty()) return "a coup needs a group of ours to rise";
            if (g.plot.isEmpty() && loyalty(g, now) > -20) return g.name + " will not rise: a coup needs a group at −20 or less, or in a plot (incite it first)";
        }
        if (s.agents < 0 || s.fighters < 0) return "no negative counts";
        if (!s.side.equals(s.against) && !s.placed && !s.kind.equals("uncover"))
            return "against another faction it needs one agent placed inside (a trader, a defector, a captive turned)";
        int w = willing(pop, s, now);
        if (s.agents > w) return "only " + w + " willing to be agents (" + (hostileAgents(s) ? "the groups at −20 or less to the leader" : "the groups at +20 or more") + ")";
        if (s.kind.equals("back") && s.against.isEmpty() && pop.plots.stream().noneMatch(q -> q.id.equals(s.target))) return "no such plot";
        if (s.kind.equals("back") && s.fighters <= 0) return "backing a plot commits fighters";
        int k = pop.schemes.size() + 1;
        while (true) { String id = "scheme" + k + "-" + s.kind; if (pop.schemes.stream().noneMatch(q -> q.id.equals(id))) { s.id = id; break; } k++; }
        s.started = now;
        pop.schemes.add(s);
        return null;
    }

    /** A week's rolls of a scheme: its chances and what came of them. */
    record Roll(Scheme scheme, double chance, boolean done, double findChance, boolean found) { }

    /**
     * The week's rolls of every scheme (06b §8): success and discovery, each its own roll; a found scheme stays found. {@code spycraft}
     * a name's (Sneak + Rhetorics) ÷ 2; {@code ourDefence} the best of our Spymaster and Guard Captain.
     */
    static java.util.function.Function<String, Character> named = n -> null;   // a player's character by his name (FalloutakPlugin)

    /** TODO 269: how much better our own people read a face ({@code true_faces}, %), set by the plugin before the week's roll. */
    static double insight = 0;

    static List<Roll> roll(Population pop, Random rnd, java.util.function.ToDoubleFunction<String> spycraft, double ourDefence) {
        List<Roll> out = new ArrayList<>();
        for (Scheme s : new ArrayList<>(pop.schemes)) {
            double me = s.skill >= 0 ? s.skill : spycraft.applyAsDouble(s.schemer) + s.slip;
            double def = s.defence >= 0 ? s.defence : s.against.isEmpty() ? ourDefence : FOREIGN_DEFENCE;
            double p = success(me, s.agents, def), q = discovery(me, s.agents, def);
            if (s.against.isEmpty() && insight > 0) q = Math.min(1, q * (1 + insight / 100));   // TODO 269: a scheme against us is seen in the face
            Character who = s.side.isEmpty() ? named.apply(s.schemer) : null;   // the 212th: the luck of a player's character
            boolean done = rnd.nextDouble() < p || Feats.breaks(who);
            boolean found = !s.discovered && rnd.nextDouble() < q && !Feats.escapes(who);
            if (s.against.isEmpty() && who == null && !s.discovered && Feats.grey.getAsBoolean()) { found = true; done = false; }   // the 214th, Grey Eminence: known a week before it can succeed
            if (found) s.discovered = true;
            out.add(new Roll(s, p, done, q, found));
        }
        return out;
    }

    /** The 171st: a staged coup succeeds: its group's plot (one for a new leader, if it has none) rises NOW, past the countdown and the
     *  ultimatum (HOI4's coup [G]: agents prepare it, then it strikes); null when its group is gone. The caller plays the coup
     *  ({@code coupOrBattle}). */
    static Plot stageCoup(Population pop, Scheme s) {
        pop.schemes.remove(s);
        Population.Group g = pop.group(s.target);
        if (g == null) return null;
        join(pop, g, "leader");
        Plot p = plotOf(pop, g);
        if (p != null && p.backer.isEmpty() && !s.side.isEmpty()) p.backer = s.side;
        return p;
    }

    /** Who a scheme's victims blame: the schemer once found, else whispers. */
    static String who(Scheme s) { return s.discovered ? s.schemer + (s.side.isEmpty() ? "" : " (" + s.side + ")") : "agents' whispers"; }

    /** Our faction's raw power (06b §4 without the seats): to weigh a backer's fighters, and our strength among the factions (06c). */
    static double power(Population pop, java.util.function.Predicate<Population.Group> armed) {
        double sum = 0;
        for (Population.Group g : pop.groups) {
            if (!g.faction.isEmpty()) continue;
            int n = pop.grown(g.name);
            if (n > 0) sum += n * Math.sqrt(Math.max(1, Population.level(g.xp, n))) * (armed.test(g) ? 2 : 1);
        }
        return sum;
    }

    /**
     * A scheme's success on the society's own state (06b §8): incite, sway, back a plot, uncover; it leaves the list. A murder, a
     * sabotage, a theft and anything against another faction are the caller's (the world's parts). {@code ourPower}: {@link #power}.
     */
    static List<String> succeed(Population pop, Scheme s, double ourPower, double now) {
        List<String> out = new ArrayList<>();
        pop.schemes.remove(s);
        Population.Group g = pop.group(s.target);
        switch (s.kind) {
            case "incite" -> {
                if (g == null) { out.add("the scheme's group is gone"); break; }
                add(g.loyaltyLines, "", "incited by " + who(s), -SWAY, SWAY_DAYS, now);
                out.add(g.name + " is incited against its leader (−" + Math.round(SWAY) + " for 3 months)");
            }
            case "sway" -> {
                if (g == null) { out.add("the scheme's group is gone"); break; }
                if (s.side.isEmpty() || s.side.equals(g.faction)) {
                    add(g.loyaltyLines, "", "won over by " + who(s), SWAY, SWAY_DAYS, now);
                    out.add(g.name + " is won over (+" + Math.round(SWAY) + " loyalty for 3 months)");
                } else {   // another faction's schemer: the group's standing with them (06c's group-faction layer)
                    add(g.toward.computeIfAbsent(s.side, x -> new ArrayList<>()), "", "swayed by " + s.side + "'s agents", SWAY, SWAY_DAYS, now);
                    out.add(g.name + " warms to " + s.side + " (+" + Math.round(SWAY) + " for 3 months)");
                }
            }
            case "back" -> {
                Plot p = null;
                for (Plot q : pop.plots) if (q.id.equals(s.target)) p = q;
                if (p == null) { out.add("the plot it backed is gone"); break; }
                double f = 2.0 * s.fighters * Math.sqrt(Math.max(1, s.level));   // armed, × √level as a group's clout (§4)
                p.backing += f / Math.max(1e-9, f + ourPower);
                p.backer = s.side.isEmpty() ? s.schemer : s.side;
                out.add("! The plot for " + p.goal + " is backed by " + p.backer + "'s " + s.fighters + " fighters (+" + Math.round(f / (f + ourPower) * 100) + " % of the clout)");
                if (!s.side.isEmpty()) out.addAll(Diplomacy.deed(s.side, Diplomacy.US, Diplomacy.BACKED, "backed a plot in our base"));   // 06c §5
            }
            case "uncover" -> {
                int n = 0;
                for (Scheme o : pop.schemes) if (o.against.equals(s.side) && !o.side.equals(s.side) && !o.discovered) { o.discovered = true; n++; out.add("! UNCOVERED: " + describe(o)); }
                if (n == 0) out.add("No scheme found against " + (s.side.isEmpty() ? "us" : s.side));
            }
            default -> { }
        }
        return out;
    }

    /** A scheme in a line: who, what, against whom. */
    static String describe(Scheme s) {
        return s.schemer + (s.side.isEmpty() ? "" : " (" + s.side + ")") + " schemes " + (s.kind.equals("own") ? "\u201c" + s.goal + "\u201d" : s.kind)
                + (s.target.isEmpty() ? "" : " against " + s.target) + (s.against.isEmpty() ? "" : " in " + s.against) + " with " + s.agents + " agents"
                + (severity(s).equals("serious") ? "" : " (" + severity(s) + ")");
    }

    /** Our people arrest a found scheme's schemer or agents: it ends; force on his group (§7) when he is one of ours. */
    static List<String> arrestSchemer(Population pop, Scheme s, String schemersGroup, double now) {
        pop.schemes.remove(s);
        Population.Group g = schemersGroup == null ? null : pop.group(schemersGroup);
        if (g != null && g.faction.isEmpty()) force(pop, g, "its schemer arrested", now);
        return List.of("The scheme (" + s.kind + ") broken: " + s.schemer + (g == null ? "'s agents taken" : " arrested"));
    }

    /** Who takes over when the leader dies (06b §5): a strongman's strongest group's man, the command's next in rank (the Guard
     *  Captain), a theocracy's bishop; "" when a vote, the appointer or the heir names him (the GM). */
    static String successor(Population pop, String strongestMan) {
        return switch (pop.government) {
            case "strongman", "prince" -> strongestMan == null ? "" : strongestMan;
            case "command" -> pop.offices.getOrDefault("Guard Captain", "");
            case "theocracy" -> pop.offices.getOrDefault("Bishop", "");
            default -> "";
        };
    }

    /**
     * The 170th (*"we should have a system for other factions ... resolving every existing faction in game would be tedious"*): who
     * takes over by the government (06b §5's "how the leader changes"), always someone when there is anyone: the appointer's pick and a
     * cyberocracy's the best office holder by Leadership; a council's the strongest seated group's best holder; an assembly's the
     * largest group's best; a strongman's the strongest group's; a monarchy's heir his own group's best; a theocracy's its Bishop, else
     * the best Rhetorics; a chiefdom's the best of ANOTHER group; the command's the Guard Captain, else the strongest armed group's; a
     * company's the strongest group's best Economy; households none [the picks mine, by the table]. {@code skill} a name's skill,
     * {@code groupOf} a name's group, {@code people} every candidate, {@code clout} the groups' shares, {@code oldGroup} the dead
     * leader's group.
     */
    static String autoSuccessor(Population pop, List<String> people, java.util.Map<String, Double> clout, String oldGroup,
                                java.util.function.ToDoubleBiFunction<String, String> skill, java.util.function.Function<String, String> groupOf,
                                java.util.function.Predicate<String> armedGroup) {
        java.util.function.BiFunction<java.util.function.Predicate<String>, String, String> best = (who, sk) -> {
            String b = "";
            double top = -1;
            for (String n : people) if (who.test(n)) { double v = skill.applyAsDouble(n, sk); if (v > top) { top = v; b = n; } }
            return b;
        };
        String strongest = clout.entrySet().stream().max(java.util.Map.Entry.comparingByValue()).map(java.util.Map.Entry::getKey).orElse("");
        java.util.Set<String> holders = new java.util.HashSet<>();
        for (String h : pop.offices.values()) holders.add(h.toLowerCase(Locale.ROOT));
        java.util.function.Predicate<String> holder = n -> holders.contains(n.toLowerCase(Locale.ROOT));
        String r = switch (pop.government) {
            case "appointed", "cyberocracy" -> best.apply(holder, "Leadership");
            case "council" -> {
                String seated = "";
                double top = -1;
                for (String h : pop.offices.values()) { double c = clout.getOrDefault(groupOf.apply(h), 0.0); if (c > top) { top = c; seated = groupOf.apply(h); } }
                String g = seated;
                yield best.apply(n -> holder.test(n) && g.equalsIgnoreCase(groupOf.apply(n)), "Leadership");
            }
            case "assembly" -> {
                String largest = "";
                int top = -1;
                for (Population.Group g : pop.groups) if (g.faction.isEmpty() && pop.members(g.name) > top) { top = pop.members(g.name); largest = g.name; }
                String g = largest;
                yield best.apply(n -> g.equalsIgnoreCase(groupOf.apply(n)), "Leadership");
            }
            case "monarchy" -> best.apply(n -> oldGroup != null && oldGroup.equalsIgnoreCase(groupOf.apply(n)), "Leadership");
            case "theocracy" -> pop.offices.containsKey("Bishop") ? pop.offices.get("Bishop") : best.apply(n -> true, "Rhetorics");
            case "chiefdom" -> best.apply(n -> oldGroup == null || !oldGroup.equalsIgnoreCase(groupOf.apply(n)), "Leadership");
            case "command" -> {
                if (pop.offices.containsKey("Guard Captain")) yield pop.offices.get("Guard Captain");
                String armed = "";
                double top = -1;
                for (var e : clout.entrySet()) if (armedGroup.test(e.getKey()) && e.getValue() > top) { top = e.getValue(); armed = e.getKey(); }
                String g = armed;
                yield best.apply(n -> g.equalsIgnoreCase(groupOf.apply(n)), "Leadership");
            }
            case "company" -> best.apply(n -> strongest.equalsIgnoreCase(groupOf.apply(n)), "Economy");
            case "households" -> "";
            default -> best.apply(n -> strongest.equalsIgnoreCase(groupOf.apply(n)), "Leadership");   // strongman, prince
        };
        if (r.isEmpty() && !pop.government.equals("households")) r = best.apply(n -> true, "Leadership");   // anyone rather than nobody
        return r;
    }

    /** The leader died (a murder, 06b §8): the successor (06b §5); a monarchy's every succession −10 for 3 months [the days mine]. */
    static List<String> leaderDied(Population pop, String successor, double now) { return leaderDied(pop, successor, now, ""); }

    /** As above; {@code suggestion}: the rule's pick for the GM when he names one himself (our faction, the 170th). */
    static List<String> leaderDied(Population pop, String successor, double now, String suggestion) {
        String old = pop.leader;
        pop.leader = successor == null ? "" : successor;
        pop.offices.values().removeIf(h -> h.equalsIgnoreCase(old));
        if (pop.government.equals("monarchy"))
            for (Population.Group g : pop.groups) if (g.faction.isEmpty()) add(g.loyaltyLines, "", "a succession", -10, 90, now);
        String how = switch (pop.government) {
            case "appointed", "cyberocracy" -> "its appointer names one";
            case "council" -> "the council votes";
            case "assembly" -> "an election";
            case "monarchy" -> "the heir";
            case "chiefdom" -> "the heads elect a chief from another group";
            case "company" -> "the owners vote";
            case "households" -> "nobody: each family alone";
            default -> "the GM names one";
        };
        return List.of("! The leader " + old + " is dead: " + (pop.leader.isEmpty() ? how + " (set him on the faction's page"
                + (suggestion == null || suggestion.isEmpty() ? "" : "; the rule would pick " + suggestion) + ")" : "the new leader is " + pop.leader));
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
