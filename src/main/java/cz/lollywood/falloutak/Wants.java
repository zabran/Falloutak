package cz.lollywood.falloutak;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * WHAT A GROUP WANTS (Lore `06b` §3; Marek 12-23, the 197th: *"Once any group has 30% children, they will gain the "the children fed first"
 * modifier/want. The other of these mentality modifiers should work the same way."*). A want is never picked: it comes from what a group's
 * people are and do, each want by the same rule. From {@link #GAINS} of its people on the group has it, under {@link #KEEPS} it is
 * forgotten (between the two it stays as it was, or a day's shuffle of the crews would turn it over [mine]). Who counts for which:
 * <ul>
 *   <li><b>the children fed first</b>: its children (counted, or Czechia's share × its kids);</li>
 *   <li><b>more guards and arms</b>: who stands guard; <b>better food</b>: who works in the fields, the pens and the kitchen, or hunts and
 *   gathers; <b>the lab's tools</b>: the laboratories and the library; <b>free trade</b>: the caravans and the scavengers; <b>shorter
 *   shifts</b>: who works anywhere else;</li>
 *   <li>who has no work yet wants what most of the group's three trades are for ({@link #TRADES}; a tie: the first): a group is somebody
 *   before anyone gives it a job;</li>
 *   <li><b>a place to pray</b>: a strong faith (the 183rd's leaning, 30 % believers and more).</li>
 * </ul>
 * The children and the believers are counted among all of its people, the work among its grown ones. A group may have several wants; what it
 * demands and is promised is the first not yet {@link #met}: the children, the faith, then the work most of them do.
 */
final class Wants {
    private Wants() {}

    static final double GAINS = 0.30, KEEPS = 0.20;   // the 30 % RULED by the 197th

    /** A trade's want [mine]; Leadership and Sneak have none. */
    static final Map<String, String> TRADES = Map.ofEntries(Map.entry("Guns", "safety"), Map.entry("Survival", "food"), Map.entry("Biology", "food"),
            Map.entry("Computer Science", "research"), Map.entry("Chemistry", "research"), Map.entry("Medicine", "research"),
            Map.entry("Economy", "trade"), Map.entry("Rhetorics", "trade"), Map.entry("Pilot", "trade"), Map.entry("Gambling", "trade"),
            Map.entry("Crafting", "hours"), Map.entry("Engineering", "hours"), Map.entry("Athletics", "hours"));
    static final Set<String> FOOD = Set.of("Kitchen", "Grow room", "Field", "Pens", "Mill", "Coop", "Gene pens", "Apiary", "Root cellar", "Ice house", "Freezer", "Granary", "Food store"),
            RESEARCH = Set.of("Laboratory", "Biochem lab", "Library"), SAFETY = Set.of("Watchtower", "Holding cell", "Lights and alarms");

    static String ofBuilding(String kind) { return FOOD.contains(kind) ? "food" : RESEARCH.contains(kind) ? "research" : SAFETY.contains(kind) ? "safety" : "hours"; }

    static String ofCrew(String activity) { String a = activity.toLowerCase(Locale.ROOT); return a.startsWith("scav") ? "trade" : "food"; }

    /** What most of these trades are for, a tie the first's; "" for none. */
    static String ofTrades(java.util.Collection<String> trades) {
        Map<String, Integer> n = new LinkedHashMap<>();
        for (String t : trades) { String w = TRADES.get(t); if (w != null) n.merge(w, 1, Integer::sum); }
        String best = "";
        for (var e : n.entrySet()) if (best.isEmpty() || e.getValue() > n.get(best)) best = e.getKey();
        return best;
    }

    /** The group of a worker's id: a head's, a named row's; "" for a character. */
    private static String group(FalloutakPlugin pl, String id) {
        if (Population.isHead(id)) return Population.headGroup(id);
        Population.Person p = id.startsWith("person:") ? pl.roster.pop.person(id.substring(7)) : null;
        return p == null ? "" : p.group;
    }

    /** Each want's share of the group's people (0-1), those with no work yet by their trades. */
    static Map<String, Double> shares(FalloutakPlugin pl, Population.Group g) { return shares(pl, g, true); }

    private static Map<String, Double> shares(FalloutakPlugin pl, Population.Group g, boolean trades) {
        Population pop = pl.roster.pop;
        Map<String, Double> n = new LinkedHashMap<>();
        int all = pop.members(g.name);
        if (all <= 0) return n;
        int grown = Math.max(1, pop.grown(g.name));
        int counted = Math.max(g.young.size(), g.doing.getOrDefault("children", 0)), busy = counted;
        for (var e : g.doing.entrySet()) {
            boolean guard = Population.guardActivity(e.getKey());
            if (guard) n.merge("safety", (double) e.getValue(), Double::sum);
            if (guard || Set.of("old", "the old", "elderly", "dependants").contains(e.getKey().toLowerCase(Locale.ROOT))) busy += e.getValue();
        }
        for (Population.Person p : pop.membersOf(g.name)) if (Population.guardActivity(p.activity)) { n.merge("safety", 1.0, Double::sum); busy++; }
        if (pl.production != null) for (Production.Building b : pl.production.buildings) for (String id : b.crew) if (group(pl, id).equalsIgnoreCase(g.name)) { n.merge(ofBuilding(b.kind == null ? "" : b.kind), 1.0, Double::sum); busy++; }
        for (Crews.Crew c : Crews.crews) for (String id : c.members) if (group(pl, id).equalsIgnoreCase(g.name)) { n.merge(ofCrew(c.activity), 1.0, Double::sum); busy++; }
        for (Caravans.Trip t : Caravans.trips) for (String id : t.members) if (group(pl, id).equalsIgnoreCase(g.name)) { n.merge("trade", 1.0, Double::sum); busy++; }
        Character sb = pl.roster.statblock(g.name);
        String trade = sb == null ? "" : ofTrades(sb.tags);
        if (trades && !trade.isEmpty() && busy < all) n.merge(trade, (double) (all - busy), Double::sum);
        n.replaceAll((k, v) -> v / grown);
        n.put("families", counted > 0 ? counted / (double) all : 0.155 * Shifts.leaning(g, "kids"));   // not counted: Czechia's 15.5 % × 0 / 1 / 2
        if (g.leaning("faith") == 2) n.put("faith", GAINS);   // strong: 30 % and more of them believe
        return n;
    }

    /** The day's look: what the group has begun to want and what it has forgotten; the first look is no news. */
    static List<String> look(FalloutakPlugin pl, Population.Group g) {
        List<String> out = new ArrayList<>();
        Map<String, Double> n = shares(pl, g);
        boolean first = g.wants == null;
        List<String> had = first ? List.of() : g.wants, now = new ArrayList<>();
        for (String w : Society.INTERESTS) if (n.getOrDefault(w, 0.0) >= (had.contains(w) ? KEEPS : GAINS) - 1e-9) now.add(w);
        now.sort((a, b) -> Double.compare(rank(b, n), rank(a, n)));
        if (!first) {
            for (String w : now) if (!had.contains(w)) out.add("* " + g.name + " want " + Society.demandOf(w) + " from now on: " + because(pl, g, w) + ".");
            for (String w : had) if (!now.contains(w)) out.add("* " + g.name + " no longer ask for " + Society.demandOf(w) + ".");
        }
        g.wants = now;
        return out;
    }

    static List<String> day(FalloutakPlugin pl, List<Population.Group> ours) {
        List<String> out = new ArrayList<>();
        for (Population.Group g : ours) out.addAll(look(pl, g));
        return out;
    }

    /** Its wants, the strongest first; the GM's word stands alone. */
    static List<String> of(FalloutakPlugin pl, Population.Group g) {
        if (g.interest != null && !g.interest.isBlank()) return List.of(g.interest);
        if (g.wants == null) look(pl, g);
        return g.wants;
    }

    /** What they are goes before what they do. */
    private static double rank(String w, Map<String, Double> n) { return (w.equals("families") ? 20 : w.equals("faith") ? 10 : 0) + n.getOrDefault(w, 0.0); }

    /** It has it already: nobody demands a law that stands or a chapel that is built. */
    static boolean met(FalloutakPlugin pl, String want) {
        Population pop = pl.roster.pop;
        return switch (want) {
            case "families" -> Society.law(pop, "food").equals("children first");
            case "trade" -> Society.law(pop, "trade").equals("free");
            case "faith" -> pl.production != null && pl.production.buildings.stream().anyMatch(b -> "Chapel".equals(b.kind) && b.condition > 0);
            default -> false;
        };
    }

    /** What it demands and is promised: the first want it does not have yet, "" when nothing (then shorter shifts, {@link Society#demandOf}). */
    static String first(FalloutakPlugin pl, Population.Group g) { for (String w : of(pl, g)) if (!met(pl, w)) return w; return ""; }

    /** The group's page: "the children fed first (30 % are children), better food (...)". */
    static String text(FalloutakPlugin pl, Population.Group g) {
        StringBuilder s = new StringBuilder();
        for (String w : of(pl, g)) s.append(s.length() == 0 ? "" : ", ").append(Society.demandOf(w)).append(" (").append(because(pl, g, w)).append(met(pl, w) ? ": done)" : ")");
        return s.length() == 0 ? "nothing" : s.toString();
    }

    /** Where a want comes from: "30 % are children", "40 % stand guard", "their trades". */
    private static String because(FalloutakPlugin pl, Population.Group g, String want) {
        double n = shares(pl, g, false).getOrDefault(want, 0.0);
        if (!want.equals("families") && !want.equals("faith") && n < KEEPS - 1e-9) return "their trades";
        return Math.round(100 * n) + " % " + switch (want) {
            case "families" -> "are children"; case "faith" -> "or more believe"; case "safety" -> "stand guard"; case "food" -> "work for the food";
            case "research" -> "work in the lab"; case "trade" -> "trade and scavenge"; default -> "do the other work";
        };
    }
}
