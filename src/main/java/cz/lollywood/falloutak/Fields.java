package cz.lollywood.falloutak;

import cz.lollywood.falloutak.Production.Building;
import cz.lollywood.falloutak.Production.Recipe;
import cz.lollywood.falloutak.Production.Ttr;
import cz.lollywood.falloutak.Production.Worker;
import cz.lollywood.falloutak.Production.Workforce;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;

/**
 * THE FIELDS AS ONE LAND (Lore `07b` §5; the 198th, RULED 12-23: *"228 - Yes. And I would make bigger fields, or maybe show them as a
 * group of building with some parameters so that there is less management with it (so that people do not need to click them each
 * separately)."* · *"The last crop should be specified in the field menu. Also, we should probably later open some field rotation for
 * micromanaging it."*).
 * <ul>
 * <li><b>The land</b> is counted in plots of {@value #PLOT} m2 ({@link Building#units}); a crop's hours, seed and harvest are a plot's. It
 * lies in parts: a part is a {@link Building} of kind Field with one crop and one memory of what grew on it. The plan splits a part when
 * a crop needs less, and joins the free parts that remember the same ({@link #merge}).</li>
 * <li><b>The seasons</b>: a crop outside is sown only in its season ({@link Recipe#sow}) and only while it can still ripen before the
 * winter; {@link #HARVEST} of its work is the harvest, done once it is ripe; what still stands on the first day of winter is lost, of a
 * ripe crop the share its crew has not brought in ({@link #lifted}). A grow room knows no seasons.</li>
 * <li><b>The year's plan</b> ({@link Production#fieldPlan}): how many plots of each crop; every spring the base sows it by itself, each crop
 * on the part whose soil gives it most ({@link #best}), clover into the stubble if they want it ({@link #clover}).</li>
 * <li><b>The hands</b> ({@link Production#fieldHands}): up to so many free people are called to the fields while there is work, moved from
 * part to part, and free again when there is none ({@link #hands}).</li>
 * <li><b>A part's own rotation</b> ({@link Building#turn}): the crops of up to {@value #TURNS} years in the players' own order; the plan
 * leaves it alone.</li>
 * <li><b>The bees</b> gather on rape, clover and beans ({@link #nectar}): the honey grows with them.</li>
 * </ul>
 */
final class Fields {
    private Fields() {}

    static final String KIND = "Field", PREPARE = "prepare-a-field", CLOVER = "clover-after-the-harvest", FALLOW = "";
    static final int PLOT = 100, TURNS = 4;
    /** The share of a crop's work that is its harvest: lifting, carrying, threshing, pressing [mine: no source split a hand-worked field]. */
    static final double HARVEST = 0.4;
    /** The honey in kg a plot's flowers add to the flow a colony gathers: rape and clover ~100 kg a ha, field beans half [memory], half of
     *  it brought home (a crop's honey potential is well above what is taken [X]). */
    static final Map<String, Double> NECTAR = Map.of("rape", 0.5, "clover", 0.5, "beans", 0.25);
    /** The flow the giant bees' colony gathers in a full year, kg (the catalogue's *Take honey*: 122 kg eaten = its {@code eats} 0.821). */
    static final double FLOW = 148;

    // ------------------------------------------------------------------ the land
    static boolean is(Building b) { return b != null && KIND.equals(b.kind); }

    static List<Building> parts(Production p) {
        List<Building> l = new ArrayList<>();
        for (Building b : p.buildings) if (is(b)) l.add(b);
        return l;
    }

    /** How many times a recipe's run this building does at once: a field's plots, else one. */
    static int plots(Building b) { return is(b) ? Math.max(1, b.units) : 1; }

    static int total(Production p) { int n = 0; for (Building b : parts(p)) n += plots(b); return n; }

    /** "Field", "Field 2" ...: the first name free. */
    static String freeName(Production p) {
        for (int i = 1; ; i++) {
            String n = i == 1 ? KIND : KIND + " " + i;
            if (p.buildings.stream().noneMatch(b -> b.name.equals(n))) return n;
        }
    }

    /** {@code n} plots of a part become a part of their own, with the same memory. */
    static Building split(Production p, Building b, int n) {
        Building nb = p.build(KIND, b.tier, freeName(p));
        nb.units = Math.max(1, Math.min(n, plots(b) - 1));
        double share = nb.units / (double) plots(b);
        b.units = plots(b) - nb.units;
        nb.space = b.space;
        nb.grew = new ArrayList<>(b.grew);
        nb.seedGen = b.seedGen;
        nb.condition = b.condition;
        nb.bore = b.bore;
        nb.upkeepWeek = b.upkeepWeek;
        nb.careWeek = b.careWeek;
        nb.upkeepDone = b.upkeepDone * share;
        b.upkeepDone *= 1 - share;
        return nb;
    }

    /** What of a part's memory still counts: its last crop, how many seasons running, whether a legume fed it, its seed's generations. */
    static String memory(Building b) {
        String last = last(b);
        return last + "|" + Production.soil(b.grew, last.isEmpty() ? "grain" : last) + "|" + Production.soil(b.grew, "\n") + "|" + b.seedGen + "|" + b.bore + "|" + b.space + "|" + b.tier;
    }

    /** The last crop that grew on it, clover after the harvest aside; "" nothing yet. */
    static String last(Building b) {
        for (int i = b.grew.size() - 1; i >= 0; i--) if (!b.grew.get(i).equals(Production.CATCH)) return b.grew.get(i);
        return "";
    }

    /** How many seasons running it bore its last crop. */
    static int row(Building b) {
        String last = last(b);
        int n = 0;
        for (int i = b.grew.size() - 1; i >= 0; i--) {
            if (b.grew.get(i).equals(Production.CATCH)) continue;
            if (!b.grew.get(i).equals(last)) break;
            n++;
        }
        return n;
    }

    /** The free parts that remember the same become one again. */
    static void merge(Production p) {
        Map<String, Building> by = new HashMap<>();
        for (Building b : parts(p)) {
            if (b.job != null || !b.turn.isEmpty() || !b.crew.isEmpty()) continue;
            Building a = by.putIfAbsent(memory(b), b);
            if (a == null) continue;
            int n = plots(a) + plots(b);
            a.condition = (a.condition * plots(a) + b.condition * plots(b)) / n;
            a.upkeepDone += b.upkeepDone;
            a.units = n;
            p.buildings.remove(b);
        }
    }

    /** An older save's field stood on 1 000 m2 and sowed 100 of them: it gets its other nine plots, beside a crop that is growing. */
    static void upgrade(Production p) {
        if (p.plotted) return;
        p.plotted = true;
        int piece = Production.piece(KIND);
        for (Building b : parts(p)) {
            if (plots(b) >= piece) continue;
            b.units = piece;
            if (b.job != null) split(p, b, piece - 1).upkeepDone = 0;
        }
    }

    // ------------------------------------------------------------------ the seasons
    /** Does this crop grow under the open sky here (in a grow room the lamps know no season). */
    static boolean outdoors(Building b, Recipe r) { return is(b) && r != null && !r.sow.isEmpty(); }

    static String seasons(List<Integer> l) {
        StringJoiner j = new StringJoiner(" or ");
        for (int s : l) j.add(WorldMap.SEASONS[s]);
        return j.toString();
    }

    /** Why this crop is not sown on this day, or null. */
    static String waits(Recipe r, long day) {
        if (r.sow.isEmpty()) return null;
        if (!r.sow.contains(Math.floorMod(Travel.season, 4))) return "it is sown in " + seasons(r.sow);
        int left = Calendar.toWinter(day);
        return left < r.days ? "too late this year: it grows " + Txt.f(r.days) + " days and the winter is " + left + " away" : null;
    }

    /** The share of a crop in the barn when the winter comes: of an unripe one nothing, of a ripe one what its crew has done. */
    static double lifted(double work, double need, boolean ripe) { return !ripe ? 0 : need <= 0 ? 1 : Math.max(0, Math.min(1, work / need)); }

    // ------------------------------------------------------------------ the plan
    /** The store's units one plot of this crop takes, by input (its tools and extras aside). */
    private static List<Ttr> seedOf(Recipe r) {
        List<Ttr> l = new ArrayList<>();
        for (Ttr i : r.inputs) if (!i.tool && !i.extra) l.add(i);
        return l;
    }

    private static boolean same(Ttr a, Ttr b) { return a.type.equals(b.type) && a.tier == b.tier && (a.rarity == b.rarity || a.rarity == 0 || b.rarity == 0); }

    /** What the parts already sown but not yet planted will take of an input. */
    private static int promised(Production p, Ttr i) {
        int n = 0;
        for (Building b : parts(p)) {
            if (b.job == null || b.job.inputsTaken) continue;
            Recipe r = Production.recipe(b.job.recipe);
            if (r != null) for (Ttr t : seedOf(r)) if (same(t, i)) n += t.count * plots(b);
        }
        return n;
    }

    /** The plots of this crop the store can still seed; {@code short_} (may be null) gets what it lacks first. */
    static int afford(Production p, Base base, Recipe r, String[] short_) {
        int can = Integer.MAX_VALUE;
        for (Ttr i : seedOf(r)) {
            int have = base.count(i.type, i.tier, i.rarity > 0 ? i.rarity : 0) - promised(p, i);
            int n = i.count <= 0 ? Integer.MAX_VALUE : Math.max(0, have) / i.count;
            if (n < can) {
                can = n;
                if (short_ != null) short_[0] = i.count + " " + (i.items == null || i.items.isEmpty() ? i.type + " " + Rules.roman(i.tier) : String.join(" or ", i.items)) + " a plot";
            }
        }
        return can;
    }

    /** The seed the coming spring's plan and rotations take, never sown as clover before. */
    static int seedKept(Production p, Ttr seed) {
        int n = 0;
        for (Map.Entry<String, Integer> e : p.fieldPlan.entrySet()) {
            Recipe r = Production.recipe(e.getKey());
            if (r != null) for (Ttr t : seedOf(r)) if (same(t, seed)) n += t.count * e.getValue();
        }
        for (Building b : parts(p)) {
            Recipe r = b.turn.isEmpty() ? null : Production.recipe(b.turn.get(Math.floorMod(b.turnAt, b.turn.size())));
            if (r != null) for (Ttr t : seedOf(r)) if (same(t, seed)) n += t.count * plots(b);
        }
        return n;
    }

    private static boolean free(Production p, Building b, Recipe r) {
        return b.job == null && b.turn.isEmpty() && b.condition > 0 && Production.fits(b, r) && p.groundRefusal(b, r) == null;
    }

    /**
     * The free part that gives this crop most: its soil's factor; between equals the one where the crop has stood least, and a legume never
     * takes the ground another legume has just fed while there is other ground.
     */
    static Building best(Production p, Recipe r) {
        Building best = null;
        double bv = 0;
        for (Building b : parts(p)) {
            if (!free(p, b, r)) continue;
            double v = worth(b, r);
            if (best == null || v > bv + 1e-9) { best = b; bv = v; }
        }
        return best;
    }

    private static double worth(Building b, Recipe r) {
        boolean legume = Production.LEGUMES.contains(r.crop), fed = Production.soil(b.grew, "\n") > 1;
        return Production.soil(b.grew, r.crop) - (r.crop.equals(last(b)) ? 0.01 * Math.min(4, row(b)) : 0) - (legume && fed ? 0.05 : 0);
    }

    /** This part bears this crop now, one year; its crew comes with the hands ({@link #hands}) or by the players. */
    static void sow(Building b, Recipe r) {
        Production.Job j = new Production.Job();
        j.recipe = r.id;
        j.runs = 1;
        j.planned = true;
        b.job = j;
    }

    /** The crops a field bears of those the base knows, the season's main ones (clover follows them). */
    static List<Recipe> crops(Production p) {
        List<Recipe> l = new ArrayList<>();
        for (Recipe r : Production.RECIPES.values()) if (KIND.equals(r.building) && !r.sow.isEmpty() && !CLOVER.equals(r.id) && p.known(r)) l.add(r);
        return l;
    }

    /** A morning in the fields: a new year's count, the rotations' and the plan's sowing, the clover in the stubble. */
    static void day(Production p, Base base, List<String> out) {
        if (parts(p).isEmpty()) return;
        int s = Math.floorMod(Travel.season, 4);
        if (s == 0 && !p.fieldWinter) {
            p.fieldYear++;
            p.fieldSown.clear();
            p.fieldSaid.clear();
            p.tilled.clear();
            for (Building b : parts(p)) {
                b.bore = false;
                if (b.job == null || !b.job.planned || b.job.inputsTaken) continue;
                Recipe r = Production.recipe(b.job.recipe);
                out.add(b.name + ": nobody sowed its " + (r == null ? "crop" : name(r)) + " this year");
                b.job = null;
                if (!b.turn.isEmpty()) b.turnAt--;
            }
        }
        if (s != 0 && p.fieldWinter) {
            p.bloom.clear();   // the bees' honey counts the flowers of its own year
            String sky = skyText(p);
            if (!sky.isEmpty()) out.add(sky);
        }
        p.fieldWinter = s == 0;
        merge(p);
        if (s == 0) return;
        for (Building b : parts(p)) turn(p, b, base, out);
        List<Map.Entry<String, Integer>> plan = new ArrayList<>(p.fieldPlan.entrySet());   // the legumes last: they need no fed ground
        plan.sort(Comparator.comparing(e -> { Recipe r = Production.recipe(e.getKey()); return r != null && Production.LEGUMES.contains(r.crop); }));
        for (Map.Entry<String, Integer> e : plan) planned(p, e.getKey(), e.getValue(), base, out);
        if (p.fieldClover) clover(p, base, out);
    }

    /** The spring's word on the year (279; `01` §3: *the first good harvest is a story beat*): what the sky lets the fields give, "" by the GM's own number or in a usual year. */
    static String skyText(Production p) {
        if (p.harvestSet != null || !Calendar.on()) return "";
        int y = p.harvestYear(false);
        double h = Weather.harvest(y), last = Weather.harvest(y - 1);
        if (h >= 100) return last >= 100 ? "" : "The spring of " + y + ": the sky is as it was before the war. A whole harvest at last.";
        return "The spring of " + y + ": " + (h >= 1.5 * last ? "the haze is thinning, the sun has its warmth again. The first good harvest since the war: about "
                : h < 50 ? "a grey sky, a weak sun. The fields will give about " : "the sky is a little clearer than last year. The fields will give about ") + Math.round(h) + " % of a normal harvest.";
    }

    /** A part's own rotation: its next crop once a year. */
    private static void turn(Production p, Building b, Base base, List<String> out) {
        if (b.turn.isEmpty() || b.job != null || b.turnYear == p.fieldYear) return;
        String id = b.turn.get(Math.floorMod(b.turnAt, b.turn.size()));
        Recipe r = Production.recipe(id);
        if (r == null || !p.known(r)) {   // fallow, or a crop nobody knows any more
            b.turnAt++;
            b.turnYear = p.fieldYear;
            return;
        }
        if (waits(r, p.day) != null) return;
        String[] lack = {""};
        String no = b.condition <= 0 ? "it is broken" : p.groundRefusal(b, r) != null ? p.groundRefusal(b, r) : afford(p, base, r, lack) < plots(b) ? "it needs " + lack[0] : null;
        if (no != null) { once(p, b.id, b.name + ": its rotation's " + name(r) + " waits: " + no, out); return; }
        sow(b, r);
        b.turnAt++;
        b.turnYear = p.fieldYear;
        out.add(b.name + ": its rotation sows " + name(r) + " on " + plotsText(plots(b)));
    }

    private static void planned(Production p, String id, int plots, Base base, List<String> out) {
        Recipe r = Production.recipe(id);
        if (r == null || !p.known(r) || waits(r, p.day) != null) return;
        int left = plots - p.fieldSown.getOrDefault(id, 0);
        if (left <= 0) return;
        String[] lack = {""};
        int can = afford(p, base, r, lack), n = 0;
        while (left > 0 && can > 0) {
            Building b = best(p, r);
            if (b == null) break;
            int take = Math.min(plots(b), Math.min(left, can));
            if (take < plots(b)) b = split(p, b, take);
            sow(b, r);
            left -= take;
            can -= take;
            n += take;
        }
        if (n > 0) {
            p.fieldSown.merge(id, n, Integer::sum);
            out.add("The fields' plan: " + name(r) + " on " + plotsText(n));
        }
        if (left > 0) once(p, id + (can <= 0 ? "|seed" : "|land"), "The fields' plan: " + plotsText(left) + " of " + name(r) + " wait: " + (can <= 0 ? "they need " + lack[0] : "no free ground for them"), out);
    }

    /** Clover into the stubble of what was harvested this year, with the seed the spring will not need. */
    private static void clover(Production p, Base base, List<String> out) {
        Recipe r = Production.recipe(CLOVER);
        if (r == null || waits(r, p.day) != null) return;
        Ttr seed = seedOf(r).get(0);
        int spare = (base.count(seed.type, seed.tier, 0) - promised(p, seed) - seedKept(p, seed)) / Math.max(1, seed.count), n = 0;
        for (Building b : parts(p)) {
            if (spare <= 0) break;
            if (!b.bore || b.job != null || !b.turn.isEmpty() || Production.LEGUMES.contains(b.grew.isEmpty() ? "" : b.grew.get(b.grew.size() - 1)) || !Production.fits(b, r)) continue;
            if (plots(b) > spare) b = split(p, b, spare);
            sow(b, r);
            spare -= plots(b);
            n += plots(b);
        }
        if (n > 0) out.add("Clover into the stubble of " + plotsText(n));
    }

    private static void once(Production p, String key, String text, List<String> out) { if (p.fieldSaid.add(key)) out.add(text); }

    static String plotsText(int n) { return n == 1 ? "1 plot" : n + " plots"; }

    /** "potatoes" out of "Field potatoes", else the way's own name. */
    static String name(Recipe r) { return r.name.startsWith("Field ") ? r.name.substring(6) : r.name.substring(0, 1).toLowerCase(java.util.Locale.ROOT) + r.name.substring(1); }

    // ------------------------------------------------------------------ the hands
    /** Is there work on this part now: the sowing, the tending until the harvest's share is left, the harvest; its upkeep. */
    static boolean work(Production p, Building b, Base base) {
        if (p.upkeep(b) > 0 && b.upkeepDone < p.upkeep(b) - 1e-9 && p.upkeepTool(b, base) > 0) return true;
        Recipe r = b.job == null ? null : Production.recipe(b.job.recipe);
        if (r == null || b.condition <= 0) return b.condition <= 0 && p.upkeepTool(b, base) > 0;
        if (!b.job.inputsTaken) return waits(r, p.day) == null && afford1(p, base, b, r);
        double all = Production.need(b, r, List.of());
        return b.job.work < (ripe(b, r, p.clock) ? all : all * (outdoors(b, r) ? 1 - HARVEST : 1)) - 1e-6;
    }

    private static boolean afford1(Production p, Base base, Building b, Recipe r) {
        for (Ttr i : seedOf(r)) if (base.count(i.type, i.tier, i.rarity > 0 ? i.rarity : 0) < i.count * plots(b)) return false;
        return true;
    }

    /** Its days are over (this hour's end counted). */
    static boolean ripe(Building b, Recipe r, double t) { return b.job != null && b.job.startedAt >= 0 && t + 1 >= b.job.startedAt + r.days * 24 - 1e-9; }

    /**
     * The hour's call: the fields' people go where there is work (the ripe parts first, then the sowing, then the tending), as many as each
     * part has places for; once a day the free people best at Biology fill the number up to {@link Production#fieldHands}; with no work
     * left they are free. 0 hands: every part keeps the crew the players gave it.
     */
    static void hands(Production p, Base base, Workforce wf, Map<String, Worker> byId) {
        if (p.fieldHands <= 0) return;
        List<Building> parts = parts(p), busy = new ArrayList<>();
        Set<String> pool = new LinkedHashSet<>();
        for (Building b : parts) {
            for (String id : b.crew) if (byId.containsKey(id)) pool.add(id);
            if (work(p, b, base)) busy.add(b);
        }
        if (busy.isEmpty()) { for (Building b : parts) p.release(b, wf); return; }
        busy.sort(Comparator.comparingInt((Building b) -> {
            Recipe r = b.job == null ? null : Production.recipe(b.job.recipe);
            return r == null ? 3 : !b.job.inputsTaken ? 1 : ripe(b, r, p.clock) ? 0 : 2;
        }));
        if (pool.size() < p.fieldHands && p.handsDay != p.day) {
            p.handsDay = p.day;
            double least = 1000;
            for (Building b : busy) { Recipe r = b.job == null ? null : Production.recipe(b.job.recipe); least = Math.min(least, r == null ? 0 : r.min); }
            List<Worker> c = new ArrayList<>();
            for (Worker w : byId.values()) if (!pool.contains(w.id()) && w.skill("Biology") >= least && p.busyAt(w.id()) == null) c.add(w);
            c.sort(Comparator.comparingDouble((Worker w) -> -w.skill("Biology")).thenComparing(Worker::label));
            for (Worker w : c) { if (pool.size() >= p.fieldHands) break; pool.add(w.id()); }
        }
        Set<String> was = new LinkedHashSet<>();
        for (Building b : parts) { was.addAll(b.crew); b.crew.clear(); }
        int left = p.fieldHands;
        Set<String> placed = new LinkedHashSet<>();
        for (Building b : busy) {
            Recipe r = b.job == null ? null : Production.recipe(b.job.recipe);
            double room = b.slots();
            for (String id : pool) {
                if (left <= 0 || room < 1e-9) break;
                if (placed.contains(id)) continue;
                Worker w = byId.get(id);
                double h = Production.presence(wf.hours(id));
                if (h > room + 1e-9 || r != null && w.skill(r.skill) < r.min) continue;
                b.crew.add(id);
                placed.add(id);
                room -= h;
                left--;
            }
        }
        for (String id : placed) if (!was.contains(id)) wf.assign(id, "production");
        for (String id : was) if (!placed.contains(id)) wf.assign(id, "");
    }

    // ------------------------------------------------------------------ the plough
    /**
     * TODO 82 (`09f` §1): what a field's work is worth behind the base's implements, 1 by hand: the best first (a tractor, then a plough
     * behind two horses), each for as many plots a year as it can serve, with its horses free and its fuel in the store; the rest by hand.
     * {@code ask} only tells, takes nothing.
     */
    static double tilth(Production p, Base base, int plots, boolean ask, List<String> out) {
        List<Building> l = new ArrayList<>();
        for (Building b : p.buildings) if (b.kind() != null && b.kind().till != null && Vehicles.home(b) && b.condition > 0) l.add(b);
        l.sort(Comparator.comparingDouble(b -> b.kind().till.work));
        int left = plots;
        double sum = 0;
        for (Building b : l) {
            Production.Till t = b.kind().till;
            if (left <= 0) break;
            if (t.draught > Vehicles.free(p, base, t.beast, Training.Task.DRAW)) continue;
            int n = Math.min(left, t.plots - (ask ? 0 : p.tilled.getOrDefault(b.id, 0)));
            if (t.fuel > 0) n = Math.min(n, (int) Math.floor((base == null ? 0 : base.count("Fuel", 3, 0)) / t.fuel + 1e-9));
            if (n <= 0) continue;
            if (!ask) {
                p.tilled.merge(b.id, n, Integer::sum);
                if (t.fuel > 0) base.takeUnits("Fuel", 3, 0, (int) Math.ceil(n * t.fuel - 1e-9));
                b.ranHours += n * 0.1;
                if (out != null) out.add(b.name + " works " + plotsText(n) + ": their work × " + Txt.f(t.work));
            }
            sum += n * t.work;
            left -= n;
        }
        return plots <= 0 ? 1 : (sum + left) / plots;
    }

    // ------------------------------------------------------------------ the bees' pasture
    /** What the fields' flowers of this year add to a colony's flow (1 = none): the plots in bloom over the colony's own full year. */
    static double nectar(Production p) {
        double kg = 0;
        for (Map.Entry<String, Integer> e : p.bloom.entrySet()) kg += NECTAR.getOrDefault(e.getKey(), 0.0) * e.getValue();
        return 1 + Math.min(FLOW, kg) / FLOW;   // a colony gathers no more than its flow again [mine]
    }

    // ------------------------------------------------------------------ what a page says
    /** The portions of people's food in a crop's results ({@link Production#expect}); on hot ground it is Tier I. */
    static double food(Map<String, Double> made) {
        double n = 0;
        for (Map.Entry<String, Double> e : made.entrySet()) { String[] k = e.getKey().split("\\|", -1); if (k[0].equals("Food") && (Integer.parseInt(k[1]) > 1 || k[2].isEmpty())) n += e.getValue(); }
        return n;
    }

    private static void add(Map<String, Double> to, Map<String, Double> made, double n) { made.forEach((k, v) -> to.merge(k, v * n, Double::sum)); }

    /** "2 430 portions of food, 47 Rapeseed oil": the seed set aside left out. */
    static String madeText(Map<String, Double> made) {
        StringJoiner j = new StringJoiner(", ");
        long food = Math.round(food(made));
        if (food > 0) j.add(Txt.f(food) + (food == 1 ? " portion" : " portions"));
        for (Map.Entry<String, Double> e : made.entrySet()) {
            String[] k = e.getKey().split("\\|", -1);
            if (k[0].equals("Seeds") || k[0].equals("Food") && (Integer.parseInt(k[1]) > 1 || k[2].isEmpty()) || Math.round(e.getValue()) <= 0) continue;
            j.add(Txt.f(Math.round(e.getValue())) + " " + (k[2].isEmpty() ? k[0] + " " + Rules.roman(Integer.parseInt(k[1])) : k[2]));
        }
        return j.length() == 0 ? "nothing" : j.toString();
    }

    /** What this crop gives on all the plots of a part as its soil and the base's bees are now (the 199th). */
    static Map<String, Double> expected(Production p, Base base, Building b, Recipe r) {
        Map<String, Double> m = new LinkedHashMap<>();
        add(m, p.expect(b, r, p.bees(base)), plots(b));
        if (b.job != null && b.job.eaten > 0 && r.id.equals(b.job.recipe)) m.replaceAll((k, v) -> k.startsWith("Seeds|") ? v : v * (1 - b.job.eaten));   // TODO 77: what the slugs left
        return m;
    }

    /** "soil 90 %, bees +18 %", "" when neither changes anything. */
    static String why(Production p, Base base, Building b, Recipe r) {
        StringJoiner j = new StringJoiner(", ");
        double soil = Production.soil(b.grew, r.crop);
        if (soil != 1) j.add("soil " + Math.round(100 * soil) + " %");
        if (Production.potatoField(r) && b.seedGen > 0) j.add("old seed " + Math.round(100 * Production.seedFactor(b.seedGen)) + " %");
        if (r.insects > 0) j.add(p.bees(base) ? "bees +" + Math.round(100 * r.insects) + " %" : "no bees: they would add " + Math.round(100 * r.insects) + " %");
        return j.toString();
    }

    /** What each crop would give if this part were sown with it now, the most food first (the same crop's other ways, on potash or skimmed ground, left out). */
    static String expectText(Production p, Base base, Building b) {
        List<Recipe> l = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (Recipe r : crops(p)) if (p.groundRefusal(b, r) == null && seen.add(r.crop.isEmpty() ? r.id : r.crop)) l.add(r);
        l.sort(Comparator.comparingDouble(r -> -food(expected(p, base, b, r))));
        StringJoiner j = new StringJoiner("; ");
        for (Recipe r : l) { String why = why(p, base, b, r); j.add(name(r) + " " + madeText(expected(p, base, b, r)) + (why.isEmpty() ? "" : " (" + why + ")")); }
        return j.toString();
    }

    /** What the crop that grows on this part is expected to give, "" when nothing does. */
    static String growingText(Production p, Base base, Building b) {
        Recipe r = b.job == null ? null : Production.recipe(b.job.recipe);
        if (r == null) return "";
        String why = why(p, base, b, r);
        if (b.job.eaten >= 0.005) why += (why.isEmpty() ? "" : ", ") + "the slugs −" + Math.round(100 * b.job.eaten) + " %";   // TODO 77
        return madeText(expected(p, base, b, r)) + (why.isEmpty() ? "" : " (" + why + ")");
    }

    /** A year of the plan: what it makes on the ground each crop would get ({@link #best}'s order), the hours of work, what the soil and the bees make
     *  of the food against fresh ground without bees, and the plots that found no ground. */
    record Year(Map<String, Double> made, double hours, double food, double soil, double bees, int left) {}

    /** The plan laid on the parts the plan may use, whatever grows there now. */
    static Year plan(Production p, Base base) {
        Map<Building, Integer> free = new LinkedHashMap<>();
        for (Building b : parts(p)) if (b.turn.isEmpty() && b.condition > 0) free.put(b, plots(b));
        List<Map.Entry<String, Integer>> plan = new ArrayList<>(p.fieldPlan.entrySet());
        plan.sort(Comparator.comparing(e -> { Recipe r = Production.recipe(e.getKey()); return r != null && Production.LEGUMES.contains(r.crop); }));
        Map<String, Double> made = new LinkedHashMap<>(), bare = new LinkedHashMap<>(), wild = new LinkedHashMap<>();
        Building fresh = new Building();
        fresh.kind = KIND;
        boolean bees = p.bees(base);
        double hours = 0;
        int sown = 0, lacking = 0;
        for (Map.Entry<String, Integer> e : plan) {
            Recipe r = Production.recipe(e.getKey());
            if (r == null) continue;
            int left = e.getValue();
            hours += r.hours * left;
            sown += left;
            while (left > 0) {
                Building on = null;
                double bv = 0;
                for (Building b : free.keySet()) {
                    if (free.get(b) <= 0 || !Production.fits(b, r) || p.groundRefusal(b, r) != null) continue;
                    double v = worth(b, r);
                    if (on == null || v > bv + 1e-9) { on = b; bv = v; }
                }
                if (on == null) break;
                int n = Math.min(left, free.get(on));
                add(made, p.expect(on, r, bees), n);
                add(wild, p.expect(on, r, false), n);
                add(bare, p.expect(fresh, r, false), n);
                free.merge(on, -n, Integer::sum);
                left -= n;
            }
            lacking += left;
        }
        if (p.fieldClover) {
            Recipe r = Production.recipe(CLOVER);
            int spare = r == null ? 0 : Math.max(0, base == null ? 0 : (base.count(seedOf(r).get(0).type, seedOf(r).get(0).tier, 0) - seedKept(p, seedOf(r).get(0))) / Math.max(1, seedOf(r).get(0).count));
            int stubble = 0;
            for (Map.Entry<String, Integer> e : plan) { Recipe x = Production.recipe(e.getKey()); if (x != null && !Production.LEGUMES.contains(x.crop)) stubble += e.getValue(); }
            int n = Math.min(stubble, spare);
            if (n > 0) { add(made, p.expect(fresh, r, bees), n); hours += r.hours * n; }
        }
        double b0 = food(bare), w0 = food(wild), m0 = food(made);
        return new Year(made, hours * tilth(p, base, sown, true, null), m0, w0 - b0, m0 - w0, lacking);
    }

    /** A year of a plan: {portions of food, hours of work} on the ground, with the bees and behind the implements the base has. */
    static double[] year(Production p, Base base) { Year y = plan(p, base); return new double[]{y.food(), y.hours()}; }

    /** The plan's year in words: what it makes, whom it feeds, what of it the soil and the bees do. */
    static String yearText(Production p, Base base) {
        Year y = plan(p, base);
        if (y.hours() <= 0) return "";
        StringJoiner j = new StringJoiner(", ");
        if (Math.round(y.soil()) != 0) j.add("the soil " + (y.soil() > 0 ? "+" : "−") + Txt.f(Math.abs(Math.round(y.soil()))));
        if (Math.round(y.bees()) != 0) j.add("your bees +" + Txt.f(Math.round(y.bees())));
        return madeText(y.made()) + (y.food() > 0 ? ": food for " + Txt.f(Math.round(y.food() / (3 * 365) * 10) / 10.0) + " people (you are " + p.people + ")" : "")
                + (j.length() == 0 ? "" : "; of the portions " + j + " against fresh ground without bees") + (y.left() > 0 ? ". " + plotsText(y.left()) + " find no ground" : "");
    }

    /** The hands a plan asks for: its harvest in two months of 8-hour days, or the whole of it in seven [mine]. */
    static int handsFor(double hours) { return (int) Math.ceil(Math.max(hours * HARVEST / (60 * 8), hours / (210 * 8))); }

    /** A part's state in a line: its plots, its last crop, what grows on it now. */
    static String line(Production p, Building b) {
        Recipe r = b.job == null ? null : Production.recipe(b.job.recipe);
        String last = last(b), now;
        if (r == null) now = b.turn.isEmpty() ? "free" : "free, its own rotation next: " + turnText(b);
        else if (!b.job.inputsTaken) now = name(r) + " to be sown" + (b.job.waiting.isEmpty() ? "" : " (" + b.job.waiting + ")");
        else {
            boolean ripe = ripe(b, r, p.clock);
            now = name(r) + ", " + (ripe ? "RIPE, the harvest" : "ripe " + (Calendar.on() ? "on " : "") + Calendar.dayText((long) Math.ceil(b.job.startedAt / 24 + r.days), p.day)) + ", the work "
                    + Math.round(100 * Math.min(1, b.job.work / Math.max(0.01, Production.need(b, r, List.of())))) + " %, " + b.crew.size() + (b.crew.size() == 1 ? " hand" : " hands");
        }
        int row = row(b);
        return b.name + ", " + plotsText(plots(b)) + ". Last crop: " + (last.isEmpty() ? "none yet" : last + (row > 1 ? " (" + row + " years running)" : "")
                + (Production.CATCH.equals(b.grew.get(b.grew.size() - 1)) ? ", then clover" : "")) + ". Now: " + now + ".";
    }

    /** The next crop of a part's own rotation. */
    static String turnText(Building b) {
        Recipe r = b.turn.isEmpty() ? null : Production.recipe(b.turn.get(Math.floorMod(b.turnAt, b.turn.size())));
        return b.turn.isEmpty() ? "none" : r == null ? "fallow" : name(r);
    }

    static String planText(Production p) {
        StringJoiner j = new StringJoiner(", ");
        for (Map.Entry<String, Integer> e : p.fieldPlan.entrySet()) { Recipe r = Production.recipe(e.getKey()); if (r != null) j.add(e.getValue() + " " + name(r)); }
        return j.length() == 0 ? "" : j + (p.fieldClover ? ", clover after the harvest" : "");
    }

    /** The land by crop, for a line: crop to plots. */
    static Map<String, Integer> growing(Production p) {
        Map<String, Integer> m = new LinkedHashMap<>();
        for (Building b : parts(p)) { Recipe r = b.job == null ? null : Production.recipe(b.job.recipe); m.merge(r == null ? "free" : name(r), plots(b), Integer::sum); }
        return m;
    }
}
