package cz.lollywood.falloutak;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleSupplier;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * THE SOCIETY'S STAGE 5: BETWEEN FACTIONS (Lore `06c-DIPLOMACY`; RULED 164th: *"specify them as well as penality for breaking them"*,
 * the 165th: no just causes; the 170th: *"we should have a system for other factions"*; the 177th: one reputation for every pair, the
 * starting reputations filled, no cap on pacts, the coalition's target its enemy, a defection the other side's to agree, a trade pact's
 * tolls adjustable, agents and radios hear, a subject of ours pays as protection does): the world's factions keep their reputations,
 * treaties, danger, coalitions and subjects, and act on them each month; the GM enters their deeds, the players' are the game's.
 * <ul>
 *   <li><b>reputation</b> (§1): {@link Reputation} holds every pair, the players' and the world's; the danger an observer sees in a faction
 *   is a negative line on its reputation; a coalition's member holds its target an enemy;</li>
 *   <li><b>treaties</b> (§2, {@link #TERMS}): what each gives, how long, what it needs, what breaking it costs with the victim, with
 *   everyone who hears ({@link #hearers}: near, partners, agents placed, radios) and in danger;</li>
 *   <li><b>danger</b> (§3): a deed seen through each observer's {@link #eyes}; growth, the strongest near, fading; fear, boldness; the
 *   {@link Coalition};</li>
 *   <li><b>subjects</b> (§4): tributaries and vassals, their loyalty bands, a rising; a subject of ours pays weekly as protection does;</li>
 *   <li><b>defection and the backed coup</b> (§5): a group of ours leaning to another faction; that faction must have room;</li>
 *   <li><b>proposals and favours</b> (§6): the acceptance sum.</li>
 * </ul>
 * The numbers are the note's (each [G] from the games there, [m] mine); its state: {@value #FILE}; the private start (the world's
 * reputations, treaties, subjects, radios, heads): {@value #START} in the data folder, never in the repository.
 */
final class Diplomacy {
    private Diplomacy() {}

    /** The players' faction (its reputations are {@link Reputation#values}). */
    static final String US = "";
    static final String FILE = "diplomacy.json", START = "diplomacy-start.json";
    /** A day's march (`09` §3.2, RULED: 20 km in the open): the danger's distance, the strongest near, who hears. */
    static final double MARCH_KM = 20;
    static final int DAYS_A_MONTH = 30, FEAR = 25, COALITION = 50, COALITION_ENDS = 25, DEFECT_GAP = 50;
    /** §3's deeds: a place taken 30 × its share of the victim's heads, an attack 5 (10 on one that likes it), a murder known 25, a plot
     *  backed 10 (§5), the strongest within a day's march 5, growing 1 a month for every 10 %, fading 2 a month. */
    static final double TAKEN = 30, ATTACK = 5, ATTACK_FRIEND = 10, MURDER = 25, BACKED = 10, NEAR = 5, GROWTH = 1, FADE = 2, KIN = 1.5;
    /** §4: a subject's loyalty −75 × its strength ÷ the overlord's, −0.25 a point of the overlord's danger, −5 a vassal past 3. */
    static final double LIBERTY = 75, OVERLORD_DANGER = 0.25, PAST_THREE = 5;
    /** §5 [m]: a hostile backer commits a tenth of its fighters; a lean lasts a week; a faction takes in at most a tenth of its heads;
     *  its heads unknown: its fighters × 2.4 (the Airmen's 600 of 250 armed, `06d`). */
    static final double COMMITTED = 0.1, DEFECT_DAYS = 7, ROOM = 0.1, HEADS_A_FIGHTER = 2.4;

    /** A treaty's terms (§2): to sign {@code min} (its reputation with the proposer), {@code days} (−1 until ended), the notice to end it,
     *  what ending it costs; breaking it costs {@code victim} / {@code heard} / {@code danger}; {@code loyalty} the breaker's own groups −10.
     *  No cap on their number (the 177th). */
    record Terms(String key, String text, int min, int days, int notice, int endCost, int victim, int heard, int danger,
                 boolean loyalty, boolean noAttack) { }

    static final Map<String, Terms> TERMS = new LinkedHashMap<>();
    static {
        for (Terms t : List.of(
                new Terms("truce", "no attack (after a fight or a war); 3 months + 1 a 10 % of the war's balance", -100, 90, 0, 0, -50, -25, 25, true, true),
                new Terms("non-aggression", "no attack; until ended at a month's notice", 0, -1, DAYS_A_MONTH, 0, -50, -25, 25, true, true),
                new Terms("trade", "the tolls both ways at the share agreed (none, half, all); seizing its goods breaks it", 0, -1, 0, -10, -30, -10, 10, false, false),
                new Terms("passage", "its people cross the land (the territory law)", 0, -1, 0, -10, -40, -10, 15, false, true),
                new Terms("defensive", "each defends the other when attacked; a refused call −30 and it ends", 20, -1, 0, 0, -50, -25, 25, true, true),
                new Terms("alliance", "defence; an offensive call may be refused at −10", 50, -1, 0, -20, -100, -40, 25, false, true),
                new Terms("peace bond", "a pledge each (a month of the other's food), held by a third or swapped; 6 months", -100, 180, 0, 0, -50, -25, 25, true, true),
                new Terms("hostages", "a named person each, home after 3 months", -100, 90, 0, 0, 0, 0, 0, false, true),
                new Terms("promise", "what it says (stop raiding our caravans, leave this ground); 3 months", -100, 90, 0, 0, -50, -10, 10, false, false)))
            TERMS.put(t.key(), t);
    }

    static final class Treaty {
        String id = "", kind = "", a = "", b = "", note = "";
        int from, until = -1, endsAt = -1;
        /** A trade pact's toll, the share of the toll still paid both ways (the 177th: adjustable; 0 none, 0.5 half, 1 all). */
        double tolls = 0.5;
        /** Or a tax of the goods' worth instead of the tolls (the 178th: *"percental tax instead of tolls"*, as the caravan run's customs
         *  and a power's pass, `11-TRADE` §2): −1 none (the tolls), else 0 … 1. */
        double tax = -1;
    }

    /** §4: a tributary keeps its rule and wars and pays 15 %; a vassal pays 10-25 % (the deal), joins the overlord's wars, none of its own. */
    static final class Subject {
        String subject = "", overlord = "", kind = "tributary", band = "";
        double share = 0.15;
        int since;
        boolean rising;
    }

    /** §3's coalition: its members hold the target an enemy and all join against it (the 177th). */
    static final class Coalition { String target = ""; List<String> members = new ArrayList<>(); int formed; }

    /** A proposal to the players (a world faction's), open until its day. */
    static final class Offer { String id = "", from = "", to = "", kind = ""; int until; double tolls = 0.5, tax = -1; }

    /** Stage 6 (`06d` §4): a faction's system: its government, offices beyond the leader, telling laws, and its people by their jobs (% of
     *  its heads, the jobs table's column {@code jobsFrom}). */
    static final class FactionSystem {
        String government = "", jobsFrom = "";
        List<String> offices = new ArrayList<>();
        Map<String, String> laws = new TreeMap<>();
        Map<String, Double> jobs = new LinkedHashMap<>();
        /** The hours its people work a year: the simulation's (the 179th: *"depends on the simulation, which is already planned ... not
         *  a job for all of them all the time. And when there is little food, it works better to work less and eat less."*); −1 until
         *  then, {@value Diplomacy#HOURS_A_YEAR} [EXAMPLE]. */
        double hours = -1;
    }

    /** One of a world faction's groups, a job's people as one row (RULED 11-29: *"every member can be resolved with one row"*). */
    record WorldGroup(String job, double heads, double level, boolean armed) { }

    /** Stage 6 [m]: the start 1.5 years after day D (the danger sim's START_YEAR); a working person ~2250 hours a year (`tables/jobs.md`),
     *  1 XP an hour as our groups' work (`06` §2.1); the armed jobs. */
    static final double YEARS_BEFORE = 1.5, HOURS_A_YEAR = 2250;
    static final java.util.Set<String> ARMED_JOBS = java.util.Set.of("fighters", "hunters");

    static final class State {
        Map<String, FactionSystem> systems = new TreeMap<>();
        /** Stage 6b ({@link Abroad}): the world's groups' loyalty lines and their standing with others (by "faction|job"), their plots,
         *  the groups leaning to us. */
        Map<String, List<Society.Line>> wloyal = new TreeMap<>();
        Map<String, Map<String, List<Society.Line>>> wtoward = new TreeMap<>();
        List<Abroad.WorldPlot> wplots = new ArrayList<>();
        List<Abroad.Lean> wleans = new ArrayList<>();
        /** The 232nd ({@link Joining}): a faction's people gone to us {day, how many}; the month a town was last asked round. */
        Map<String, List<int[]>> toUs = new TreeMap<>();
        Map<String, Integer> asked = new TreeMap<>();
        Map<String, Double> danger = new TreeMap<>(), levels = new TreeMap<>(), strengths = new TreeMap<>(), lastStrength = new TreeMap<>(),
                heads = new TreeMap<>();
        Map<String, Integer> favours = new TreeMap<>();
        Map<String, String> kin = new TreeMap<>(), seats = new TreeMap<>();
        TreeSet<String> radios = new TreeSet<>(), gone = new TreeSet<>();
        /** How far each people is toward what it wants ({@link Peoples}). */
        Map<String, Peoples.Clock> clocks = new TreeMap<>();
        /** What the peoples were persuaded to: a town's kinds for good more plentiful; the raiders at peace ({@link Peoples#does}). */
        Map<String, Map<String, Double>> plenty = new TreeMap<>();
        TreeSet<String> calm = new TreeSet<>();
        /** What we did to a trade anywhere ({@link Abroad#shadow}): "farmers" → its number. */
        Map<String, Integer> classes = new TreeMap<>();
        /** The road's toll as agreed with them, a share of the usual (0 none; an {@link Affairs}' deal). */
        Map<String, Double> tolls = new TreeMap<>();
        /** Ground that gets better or worse since something was done there (a hidden quest's way: {@link Quests.Clean}). */
        List<Quests.Clean> cleaned = new ArrayList<>();
        /** The Union with a government again ({@link Union}): central, federation, loose, "" none; since when. */
        String union = "";
        int unionDay;
        /** The players' own state and its communities ({@link Realm}, TODO 267); null before there is one. */
        Realm.St realm;
        List<String> bold = new ArrayList<>();
        List<Treaty> treaties = new ArrayList<>();
        List<Subject> subjects = new ArrayList<>();
        List<Coalition> coalitions = new ArrayList<>();
        List<Offer> offers = new ArrayList<>();
        int month = Integer.MIN_VALUE, nextId = 1;
        long paidWeek = Long.MIN_VALUE;
        boolean seeded;
    }

    static State st = new State();
    static Path file;
    /** The plugin's: our strength ({@link Society#power}), today (the world's days), our working radio, our population's schemes. */
    static DoubleSupplier us = () -> 0;
    /** The Leadership of our Guard Captain, the state's marshal ({@link Realm#grows}). */
    static DoubleSupplier marshal = () -> 0;
    static IntSupplier clock = () -> Reputation.clock.getAsInt();
    static BooleanSupplier ourRadio = () -> false;
    static Supplier<List<Society.Scheme>> schemes = List::of;
    /** The players' own groups' loyalty line (the plugin's; the tests' a note). */
    static java.util.function.BiFunction<Integer, String, String> ourLoyalty = (d, why) -> "our groups " + sign(d) + " loyalty (" + why + ")";

    static int day() { return clock.getAsInt(); }

    /** By how many classes the ground here has got better (below 0: worse). */
    static int eased(WorldMap m, int i, int j) {
        int best = 0, worst = 0;
        for (Quests.Clean c : st.cleaned) {
            WorldMap.Place q = m.place(c.place);
            if (q == null || c.days <= 0 || m.km(i + 0.5, j + 0.5, q.i() + 0.5, q.j() + 0.5) > c.km) continue;
            int n = Math.max(0, day() - c.from) / c.days;
            if (c.worse) worst = Math.max(worst, n); else best = Math.max(best, n);
        }
        return best - worst;
    }

    static double tollShare(String f) { return Realm.free(f) ? 0 : st.tolls.getOrDefault(f, 1.0); }

    // ------------------------------------------------------------------ who, how strong, where
    /** The players' faction, then every world faction ({@link Reputation#factions}) not eliminated. */
    static List<String> all() {
        List<String> l = new ArrayList<>();
        l.add(US);
        for (Reputation.Faction f : Reputation.factions()) if (!f.key().isEmpty() && !st.gone.contains(f.key())) l.add(f.key());
        return l;
    }

    static String name(String f) { return f.equals(US) ? "the players' faction" : Reputation.name(f); }

    /** Its fighters on the world map now (the tick's bases of its kind, not cleared or gone). */
    static double fighters(String f) {
        if (Travel.map == null || f.equals(US)) return 0;
        double s = 0;
        for (WorldMap.Src b : Travel.map.bases) if (f.equals(b.key) && !b.cleared && !b.gone) s += b.fighters;
        return s;
    }

    /** Eliminated: the GM's word, or a kind whose every base on the map is cleared or gone. */
    static boolean eliminated(String f) {
        if (f.equals(US)) return false;
        if (st.gone.contains(f)) return true;
        if (Travel.map == null || st.strengths.containsKey(f)) return false;
        boolean had = false;
        for (WorldMap.Src b : Travel.map.bases) if (f.equals(b.key)) { had = true; if (!b.cleared && !b.gone && b.fighters > 0) return false; }
        return had;
    }

    /** Its fighters' level: the GM's, else its fighters' group's (stage 6), else 1. */
    static double level(String f) {
        Double l = st.levels.get(f);
        if (l != null) return l;
        for (WorldGroup g : groups(f)) if (g.job().equals("fighters")) return g.level();
        return 1;
    }

    /** Its heads (§5's room, a subject's payment): the start's or the GM's number, else its fighters ÷ its fighters' share (stage 6), else
     *  its fighters × 2.4; NaN unknown. */
    static double heads(String f) {
        Double h = st.heads.get(f);
        if (h != null) return h;
        double n = fighters(f);
        if (n <= 0) return Double.NaN;
        FactionSystem s = st.systems.get(f);
        double share = s == null ? 0 : s.jobs.getOrDefault("fighters", 0.0);
        return share > 0 ? n * 100 / share : n * HEADS_A_FIGHTER;
    }

    /** XP a working head of f has today: 1 an hour since day D (`06` §2.1's work) at its hours a year (the simulation's, else 2250). */
    static double workedXp(String f) {
        FactionSystem s = st.systems.get(f);
        double h = s != null && s.hours >= 0 ? s.hours : HOURS_A_YEAR;
        return (YEARS_BEFORE + Math.max(0, day()) / 365.0) * h * Rules.workXp(true);
    }

    /** A world faction's groups (stage 6): a row a job, its heads by the job's share of its heads (the fighters the map's live count),
     *  its level by the hours worked since day D (the dependants 1); none without a system or heads. */
    static List<WorldGroup> groups(String f) {
        FactionSystem s = st.systems.get(f);
        if (s == null) return List.of();
        double h = heads(f), live = fighters(f), lvl = Rules.levelExact(workedXp(f));
        if (Double.isNaN(h)) return List.of();
        List<WorldGroup> l = new ArrayList<>();
        for (var e : s.jobs.entrySet()) {
            String job = e.getKey();
            double n = job.equals("fighters") && live > 0 ? live : h * e.getValue() / 100;
            l.add(new WorldGroup(job, n, job.equals("dependants") ? 1 : lvl, ARMED_JOBS.contains(job)));
        }
        return l;
    }

    /** A group its faction holds captive (06d: the Rebels' scientists and inmates, "held ..."): it neither plots nor counts in the
     *  faction's strength or a coup's clout; it leans to whoever wins it (`06c` §5). */
    static boolean held(String job) { return job.startsWith("held "); }

    /** 06d: a faction whose law is a sanctuary (the brewers' "no fighting"): an attack on it, its attacker's danger +25 in every eye. */
    static final double SANCTUARY = 25;

    static boolean sanctuary(String f) { FactionSystem s = st.systems.get(f); return s != null && s.laws.containsKey("sanctuary"); }

    /** Its strength as the society's clout (`06b` §4: heads × √level, × 2 armed): the players' {@link #us}; a world faction the GM's
     *  number, else its groups' (stage 6), else its fighters × 2 × √level; NaN when unknown. */
    static double strength(String f) {
        if (f.equals(US)) return us.getAsDouble() + Realm.strength();   // TODO 267: the state's army beside ours
        Double set = st.strengths.get(f);
        if (set != null) return set;
        List<WorldGroup> gs = groups(f);
        if (!gs.isEmpty()) { double s = 0; for (WorldGroup g : gs) if (!held(g.job())) s += g.heads() * Math.sqrt(Math.max(1, g.level())) * (g.armed() ? 2 : 1); return s; }
        double n = fighters(f);
        return n > 0 ? 2 * n * Math.sqrt(Math.max(1, level(f))) : Double.NaN;
    }

    /** a's strength over o's, lo … hi; 1 when either is unknown [m]. */
    static double ratio(String a, String o, double lo, double hi) {
        double sa = strength(a), so = strength(o);
        if (Double.isNaN(sa) || Double.isNaN(so)) return 1;
        return Society.clamp(sa / Math.max(1e-9, so), lo, hi);
    }

    /** Its seat on the map (sectors): the players' home; a world faction the GM's place, else its strongest base; null unknown. */
    static double[] seat(String f) {
        WorldMap m = Travel.map;
        if (m == null) return null;
        if (f.equals(US)) { WorldMap.Place h = Crews.home(); return h == null ? null : new double[]{h.i() + 0.5, h.j() + 0.5}; }
        String s = st.seats.getOrDefault(f, SEATED.get(f));
        if (s != null) { WorldMap.Place p = m.place(s); if (p != null) return new double[]{p.i() + 0.5, p.j() + 0.5}; }
        WorldMap.Src best = null;
        for (WorldMap.Src b : m.bases) if (f.equals(b.key) && !b.cleared && !b.gone && (best == null || b.fighters > best.fighters)) best = b;
        return best == null ? null : new double[]{best.i + 0.5, best.j + 0.5};
    }

    /** The km between two seats; NaN when either is unknown. */
    static double km(String a, String b) {
        if (a.equals(b)) return 0;
        double[] x = seat(a), y = seat(b);
        return x == null || y == null ? Double.NaN : Travel.map.km(x[0], x[1], y[0], y[1]);
    }

    /** Kin (§3, × 1.5: the same faith or class): the start's or the GM's word, else the raiders are one class; any other none (a patrol
     *  or an army is a power, not a class). */
    static String kinOf(String f) {
        String k = st.kin.get(f);
        if (k != null) return k;
        return f.startsWith("raiders:") || f.equals("bands") ? "raiders" : "";
    }

    static boolean kin(String a, String b) { String k = kinOf(a); return !k.isEmpty() && k.equals(kinOf(b)); }

    /** A working radio: ours by the base's station (the 138th), the others' by the start or the GM. */
    static boolean radio(String f) { return f.equals(US) ? ourRadio.getAsBoolean() : st.radios.contains(f); }

    // ------------------------------------------------------------------ §1 reputation (one for every pair, the 177th)
    /** The stored reputation of a pair, the deeds' sum without the danger ({@link Reputation#raw}, {@link Reputation#pair}). */
    static int raw(String a, String b) {
        if (a.equals(b)) return 100;
        if (a.equals(US)) return Reputation.raw(b);
        if (b.equals(US)) return Reputation.raw(a);
        return Reputation.pair(a, b);
    }

    /** o's reputation with a: the pair's, the danger o sees in a off it (§3), an enemy when o is in a coalition against a. */
    static int view(String o, String a) {
        if (o.equals(a)) return 100;
        if (o.equals(US)) return Reputation.of(a);
        if (a.equals(US)) return Reputation.of(o);
        int v = (int) Math.round(raw(o, a) - seen(a, o));
        return enemyOf(o, a) ? Math.min(v, Reputation.ENEMY) : v;
    }

    /** A deed between two factions moves their reputation, a line in the ledger with its reason. */
    static String relate(String a, String b, int delta, String why, String by) {
        if (delta == 0 || a.equals(b)) return "";
        if (a.equals(US) || b.equals(US)) return Reputation.change(a.equals(US) ? b : a, delta, why, by);
        return Reputation.changePair(a, b, delta, why, by);
    }

    /** The GM sets a world pair's reputation (its start). */
    static String set(String a, String b, int v, String by) { return relate(a, b, v - raw(a, b), "set by the GM", by); }

    /** A group's standing with a faction (§1, 217): its faction's reputation + its own lines (sway, a deed to its class). */
    static double standing(Population.Group g, String faction, double now) {
        return view(g.faction, faction) + Society.sum(g.toward.getOrDefault(faction, List.of()), now);
    }

    // ------------------------------------------------------------------ §2 treaties
    static List<Treaty> treaties(String a, String b) {
        List<Treaty> l = new ArrayList<>();
        for (Treaty t : st.treaties) if ((t.a.equals(a) && t.b.equals(b)) || (t.a.equals(b) && t.b.equals(a))) l.add(t);
        return l;
    }

    static Treaty treaty(String a, String b, String kind) { for (Treaty t : treaties(a, b)) if (t.kind.equals(kind)) return t; return null; }

    /** The one that holds between the two: their own, or, while our groups live in a people ({@link Raids#of}, the 265th), that people's for us. */
    static Treaty holds(String a, String b, String kind) {
        Treaty t = treaty(a, b, kind);
        String of = Raids.of();
        if (t != null || of.isEmpty() || !a.equals(US) && !b.equals(US)) return t;
        String o = a.equals(US) ? b : a;
        return o.equals(of) ? null : treaty(of, o, kind);
    }

    static boolean has(String a, String b, String kind) { return holds(a, b, kind) != null; }

    static String other(Treaty t, String f) { return t.a.equals(f) ? t.b : t.a; }

    static boolean allied(String a, String b) { return has(a, b, "alliance"); }

    /** A toll between the two: a trade pact's share of it (rounded up), else all. */
    static int toll(String a, String b, int due) { return charge(a, b, due, Double.NaN); }

    /** What a toll or a customs between the two comes to: a trade pact's tax of the goods' {@code worth} (the 178th), or its share of the
     *  toll {@code due}; no pact, all of it. A tax with the goods' worth unknown (NaN) charges the toll's share. */
    static int charge(String a, String b, int due, double worth) {
        if (!Raids.of().isEmpty() && (a.equals(US) && b.equals(Raids.of()) || b.equals(US) && a.equals(Raids.of()))) return 0;   // the 265th: its own groups pay it no toll
        Treaty t = holds(a, b, "trade");
        if (t == null) return due;
        if (t.tax >= 0 && !Double.isNaN(worth)) return (int) Math.ceil(worth * Society.clamp(t.tax, 0, 1) - 1e-9);
        return (int) Math.ceil(due * Society.clamp(t.tolls, 0, 1) - 1e-9);
    }

    /** A trade pact's terms in words. */
    static String terms(Treaty t) { return t.tax >= 0 ? "a tax of " + pct(t.tax) + " of the goods' worth" : "tolls " + pct(t.tolls); }

    /** Why the two cannot sign it, or null: the acceptor's reputation with the proposer, one of a kind at a time. */
    static String cannot(String from, String to, String kind) { return cannot(from, to, kind, 0); }

    /** ... {@code envoy}: the proposer's own name with those who rule there ({@link Standing}). */
    static String cannot(String from, String to, String kind, int envoy) {
        Terms k = TERMS.get(kind);
        if (k == null) return "no such treaty";
        if (from.equals(to)) return "not with itself";
        if (!Raids.of().isEmpty() && (from.equals(US) || to.equals(US))) return "our groups live in " + name(Raids.of()) + ": its leader signs for them";
        if (has(from, to, kind)) return "they already have one";
        if (view(to, from) + envoy < k.min()) return name(to) + " needs a reputation of " + sign(k.min()) + " for it (has " + sign(view(to, from) + envoy) + ")";
        return null;
    }

    /** §6: the acceptor's sum for the proposer's treaty (≥ 0 accepts): −20 + its reputation ÷ 2 + 10 × (the proposer's strength ÷ its own
     *  − 1, the ratio 0.1 … 4 [m]) + 20 a favour owed + 10 its interest + 25 when afraid (never in a coalition against it, the 177th). */
    static double acceptance(String from, String to, String kind, boolean useFavours) { return acceptance(from, to, kind, useFavours, 0); }

    static double acceptance(String from, String to, String kind, boolean useFavours, int envoy) { return acceptance(from, to, kind, useFavours, envoy, 0); }

    /** {@code word}: what whoever speaks for the proposer brings besides his name, on the reputation's scale: a bribe ({@link Bribe}), an evening's music there ({@link Music}). */
    static double acceptance(String from, String to, String kind, boolean useFavours, int envoy, int word) {
        boolean fear = afraid(to, from) && !enemyOf(to, from);
        return -20 + (view(to, from) + envoy + word) / 2.0 + 10 * (ratio(from, to, 0.1, 4) - 1) + (useFavours ? 20 * favours(to, from) : 0)
                + (interest(to, from, kind) ? 10 : 0) + (fear ? 25 : 0) + Joining.opposed(from, to) + (from.equals(US) ? Peoples.eased(to) : 0);
    }

    /** Its interest [m]: a trade pact always; a defence, an alliance or no aggression while it fears another faction (≥ 25). */
    static boolean interest(String to, String from, String kind) {
        if (kind.equals("trade")) return true;
        if (!List.of("non-aggression", "defensive", "alliance").contains(kind)) return false;
        for (String f : all()) if (!f.equals(to) && !f.equals(from) && seen(f, to) >= FEAR) return true;
        return false;
    }

    static String propose(String from, String to, String kind, String note, String by) { return propose(from, to, kind, note, by, 0.5, -1); }

    static String propose(String from, String to, String kind, String note, String by, double tolls) { return propose(from, to, kind, note, by, tolls, -1); }

    /** A proposal: to the players an offer for them; otherwise the acceptor's sum decides (a favour spent when only it made the yes). */
    static String propose(String from, String to, String kind, String note, String by, double tolls, double tax) { return propose(from, to, kind, note, by, tolls, tax, 0); }

    static String propose(String from, String to, String kind, String note, String by, double tolls, double tax, int envoy) { return propose(from, to, kind, note, by, tolls, tax, envoy, 0); }

    static String propose(String from, String to, String kind, String note, String by, double tolls, double tax, int envoy, int word) {
        String why = cannot(from, to, kind, envoy);
        if (why != null) return "! " + why;
        if (to.equals(US)) {
            Offer o = new Offer();
            o.id = "o" + st.nextId++; o.from = from; o.to = to; o.kind = kind; o.until = day() + 7; o.tolls = tolls; o.tax = tax;
            st.offers.add(o);
            save();
            Menus.tellGm("diplomacy: " + name(from) + " offers the players a " + kind + " treaty");
            return name(from) + " offers you a " + kind + " treaty (a week to answer, the faction's page)";
        }
        double bare = acceptance(from, to, kind, false, envoy, word), full = acceptance(from, to, kind, true, envoy, word);
        if (full < 0) return name(to) + " refuses the " + kind + " treaty (" + Txt.f(Math.round(full)) + ")";
        if (bare < 0) favour(to, from, -1);
        Treaty s = sign(from, to, kind, note);
        s.tolls = tolls; s.tax = tax;
        save();
        return name(to) + " signs the " + kind + " treaty with " + name(from) + (kind.equals("trade") ? " (" + terms(s) + ")" : "")
                + " (" + Txt.f(Math.round(full)) + (bare < 0 ? ", a favour spent" : "") + ") " + by;
    }

    static Treaty sign(String a, String b, String kind, String note) {
        Treaty t = new Treaty();
        t.id = "t" + st.nextId++; t.kind = kind; t.a = a; t.b = b; t.note = note == null ? "" : note; t.from = day();
        int d = TERMS.get(kind).days();
        t.until = d > 0 ? t.from + d : -1;
        st.treaties.add(t);
        save();
        return t;
    }

    /** §2: a truce after a fight or a war: 3 months + 1 a 10 % of the war's balance (0 … 1). */
    static Treaty truce(String a, String b, double balance) {
        Treaty old = treaty(a, b, "truce");
        if (old != null) st.treaties.remove(old);
        Treaty t = sign(a, b, "truce", "");
        t.until = t.from + DAYS_A_MONTH * (3 + (int) Math.floor(Society.clamp(balance, 0, 1) * 10 + 1e-9));
        save();
        return t;
    }

    /** Ended by one side: at a month's notice for no aggression, else now; what ending it costs (a trade pact −10, an alliance −20). */
    static String end(Treaty t, String by) {
        Terms k = TERMS.get(t.kind);
        String o = other(t, by), out;
        if (k.notice() > 0 && t.endsAt < 0) { t.endsAt = day() + k.notice(); out = name(by) + " gives notice: the " + t.kind + " treaty ends in " + k.notice() + " days"; }
        else { st.treaties.remove(t); out = name(by) + " ends the " + t.kind + " treaty with " + name(o); }
        String r = relate(by, o, k.endCost(), "ended the " + t.kind + " treaty", "the game");
        save();
        return out + (r.isEmpty() ? "" : "; " + r);
    }

    /** Agents of f placed in g (`06e`: a scheme's agents inside): ours in a faction, or a faction's in our base. */
    static boolean agentsIn(String f, String g) {
        for (Society.Scheme s : schemes.get()) if (s.placed && s.agents > 0 && s.side.equals(f) && s.against.equals(g)) return true;
        if (f.equals(US) && Dears.eyes(g)) return true;   // 257: one of theirs in love with one of ours
        return false;
    }

    /**
     * Who hears of a deed between a and b [m; the 177th]: every faction within two days' march of either, with no seat known, a treaty
     * partner of either, or with agents placed in either; then a hearer (or either side) with a working radio tells every faction with one.
     */
    static List<String> hearers(String a, String b) {
        List<String> l = new ArrayList<>();
        for (String f : all()) {
            if (f.equals(a) || f.equals(b)) continue;
            double ka = km(f, a), kb = km(f, b);
            boolean near = Double.isNaN(ka) || Double.isNaN(kb) || ka <= 2 * MARCH_KM || kb <= 2 * MARCH_KM;
            if (near || !treaties(f, a).isEmpty() || !treaties(f, b).isEmpty() || agentsIn(f, a) || agentsIn(f, b)) l.add(f);
        }
        boolean told = radio(a) || radio(b);
        for (String f : l) if (radio(f)) told = true;
        if (told) for (String f : all()) if (!f.equals(a) && !f.equals(b) && !l.contains(f) && radio(f)) l.add(f);
        return l;
    }

    /** A treaty broken (an attack, goods seized, a promise not kept): the victim, everyone who hears, the breaker's danger, its own groups
     *  −10 for a truce's kind ({@link #ourLoyalty}), a pledge lost, a hostage the victim's to judge. */
    static List<String> breakTreaty(Treaty t, String breaker, String why) {
        List<String> out = new ArrayList<>();
        Terms k = TERMS.get(t.kind);
        String v = other(t, breaker);
        st.treaties.remove(t);
        out.add("! " + name(breaker) + " broke the " + t.kind + " treaty with " + name(v) + (why.isEmpty() ? "" : " (" + why + ")"));
        String r = relate(breaker, v, k.victim(), "broke the " + t.kind + " treaty", "the game");
        if (!r.isEmpty()) out.add(r);
        if (k.heard() != 0) {
            List<String> h = hearers(breaker, v);
            for (String x : h) relate(breaker, x, k.heard(), "heard: " + name(breaker) + " broke a " + t.kind + " treaty", "the game");
            out.add(h.size() + " factions heard: " + sign(k.heard()) + " with " + name(breaker));
        }
        if (k.danger() > 0) out.addAll(deed(breaker, v, k.danger(), "broke a " + t.kind + " treaty"));
        if (k.loyalty() && breaker.equals(US)) out.add(ourLoyalty.apply(-10, "we broke a " + t.kind + " treaty"));
        if (t.kind.equals("peace bond")) out.add(name(breaker) + "'s pledge is lost" + (t.note.isEmpty() ? "" : ": " + t.note));
        if (t.kind.equals("hostages")) out.add(name(breaker) + "'s hostage is " + name(v) + "'s to judge" + (t.note.isEmpty() ? "" : ": " + t.note));
        save();
        return out;
    }

    /** A call to arms refused (§2): a defensive call −30 and the pact ends, −10 with everyone who hears; an alliance's offensive call −10. */
    static List<String> refuseCall(Treaty t, String refuser, boolean offensive) {
        List<String> out = new ArrayList<>();
        String o = other(t, refuser);
        if (offensive) { out.add(relate(refuser, o, -10, "refused an offensive call", "the game")); save(); return out; }
        st.treaties.remove(t);
        out.add("! " + name(refuser) + " refused " + name(o) + "'s call: the " + t.kind + " treaty ends");
        out.add(relate(refuser, o, -30, "refused the call to its defence", "the game"));
        for (String h : hearers(refuser, o)) relate(refuser, h, -10, "heard: " + name(refuser) + " refused its ally's call", "the game");
        save();
        return out;
    }

    // ------------------------------------------------------------------ §3 danger
    static String dk(String actor, String observer) { return actor + ">" + observer; }

    static double danger(String actor, String observer) { return st.danger.getOrDefault(dk(actor, observer), 0.0); }

    /** The danger o sees in a: its points, +5 while a is the strongest within a day's march of both. */
    static double seen(String a, String o) {
        if (a.equals(o)) return 0;
        return danger(a, o) + (strongestNear(a, o) ? NEAR : 0);
    }

    /** a is the strongest faction within a day's march of its seat, and o is within it. */
    static boolean strongestNear(String a, String o) {
        double d = km(a, o), sa = strength(a);
        if (Double.isNaN(d) || d > MARCH_KM || Double.isNaN(sa) || sa <= 0) return false;
        for (String f : all()) {
            if (f.equals(a)) continue;
            double k = km(a, f), s = strength(f);
            if (!Double.isNaN(k) && k <= MARCH_KM && !Double.isNaN(s) && s >= sa) return false;
        }
        return true;
    }

    /** §3's eyes of o on a's deed against v (v null: a's own growth): kin × 1.5, × 1 ÷ (1 + km ÷ 20) to the victim (unknown: 20 km),
     *  an ally × 2/3, a vassal × 0.1, × a's strength ÷ o's, 0.1 … 2. */
    static double eyes(String o, String a, String v) {
        double m = 1;
        String to = v == null ? a : v;
        if (!o.equals(to)) {
            if (v != null && kin(o, v)) m *= KIN;
            double d = km(o, to);
            m /= 1 + (Double.isNaN(d) ? MARCH_KM : d) / MARCH_KM;
        }
        if (allied(o, a)) m *= 2 / 3.0;
        if (subjectOf(o, a)) m *= 0.1;
        return m * ratio(a, o, 0.1, 2);
    }

    /** A deed of a's against v: every observer (v too) sees {@code base} × its eyes as danger. */
    static List<String> deed(String a, String v, double base, String why) {
        List<String> out = new ArrayList<>();
        double most = 0; String who = null;
        for (String o : all()) {
            if (o.equals(a)) continue;
            double d = base * eyes(o, a, v);
            if (d < 0.05) continue;
            st.danger.merge(dk(a, o), d, Double::sum);
            if (d > most) { most = d; who = o; }
        }
        out.add(name(a) + "'s danger +" + Txt.f(Math.round(base)) + " (" + why + ")" + (who == null ? "" : ", most in " + name(who) + "'s eyes +" + Txt.f(Math.round(most))));
        save();
        return out;
    }

    /** a attacks v (a fight it starts): +5 (+10 on one that likes it); every treaty between them that forbids it is broken; a coalition
     *  against a whose member is attacked joins whole, as does a coalition against v when a member strikes; the victim's defensive
     *  partners and allies are called (one afraid of a refuses, unless in a coalition against a). */
    static List<String> attack(String a, String v, String why) {
        List<String> out = new ArrayList<>();
        double base = view(v, a) >= Reputation.FRIENDLY ? ATTACK_FRIEND : ATTACK;
        for (Treaty t : treaties(a, v)) if (TERMS.get(t.kind).noAttack()) out.addAll(breakTreaty(t, a, why));
        out.addAll(deed(a, v, base, "attacked " + name(v) + (why.isEmpty() ? "" : ": " + why)));
        if (sanctuary(v)) {   // 06d: everyone's truce ground
            for (String o : all()) if (!o.equals(a)) st.danger.merge(dk(a, o), SANCTUARY, Double::sum);
            out.add("! " + name(a) + " fought at " + name(v) + "'s sanctuary: its danger +" + (int) SANCTUARY + " in every faction's eyes");
        }
        List<String> joined = new ArrayList<>();
        Coalition c = coalitionAgainst(a), d = coalitionAgainst(v);
        if (c != null && c.members.contains(v)) for (String m : c.members) if (!m.equals(v)) { joined.add(m); out.add(name(m) + " joins the coalition's fight against " + name(a)); }
        if (d != null && d.members.contains(a)) for (String m : d.members) if (!m.equals(a)) { joined.add(m); out.add(name(m) + " joins the coalition's fight against " + name(v)); }
        for (Treaty t : new ArrayList<>(st.treaties)) {
            if (!(t.kind.equals("defensive") || t.kind.equals("alliance")) || !(t.a.equals(v) || t.b.equals(v))) continue;
            String p = other(t, v);
            if (p.equals(a) || joined.contains(p)) continue;
            if (p.equals(US)) out.add("! " + name(v) + " calls the players to its defence against " + name(a) + " (the faction's page: answer or refuse, −30)");
            else if (afraid(p, a) && !enemyOf(p, a)) out.addAll(refuseCall(t, p, false));
            else out.add(name(p) + " joins " + name(v) + "'s defence against " + name(a));
        }
        return out;
    }

    /** a takes a place of v's (a camp, a settlement) holding {@code share} of its heads: +30 × share. */
    static List<String> taken(String a, String v, double share, String why) { return deed(a, v, TAKEN * Society.clamp(share, 0, 1), "took " + why); }

    static List<String> murder(String a, String v, String why) { return deed(a, v, MURDER, "a murder known: " + why); }

    /** §3: afraid of a: it sees ≥ 25 danger in a and has less than half a's strength. */
    static boolean afraid(String o, String a) {
        if (o.equals(a) || seen(a, o) < FEAR) return false;
        double sa = strength(a), so = strength(o);
        return !Double.isNaN(sa) && !Double.isNaN(so) && so < sa / 2;
    }

    /** §3: bold against a: it sees ≥ 25 and is at least as strong (likelier to attack it: its leader's choice). */
    static boolean bold(String o, String a) {
        if (o.equals(a) || seen(a, o) < FEAR) return false;
        double sa = strength(a), so = strength(o);
        return !Double.isNaN(sa) && !Double.isNaN(so) && so >= sa;
    }

    static Coalition coalitionAgainst(String a) { for (Coalition c : st.coalitions) if (c.target.equals(a)) return c; return null; }

    /** o is in a coalition against a: it holds a an enemy (the 177th). */
    static boolean enemyOf(String o, String a) { Coalition c = coalitionAgainst(a); return c != null && c.members.contains(o); }

    // ------------------------------------------------------------------ §4 subjects
    static Subject subject(String f) { for (Subject s : st.subjects) if (s.subject.equals(f)) return s; return null; }

    static boolean subjectOf(String o, String a) { Subject s = subject(o); return s != null && s.overlord.equals(a); }

    static int vassals(String over) { int n = 0; for (Subject s : st.subjects) if (s.overlord.equals(over) && s.kind.equals("vassal")) n++; return n; }

    static String makeSubject(String sub, String over, String kind, double share) {
        if (sub.equals(over)) return "! not of itself";
        Subject s = subject(sub);
        if (s == null) { s = new Subject(); st.subjects.add(s); }
        s.subject = sub; s.overlord = over; s.kind = kind; s.since = day(); s.rising = false;
        s.share = kind.equals("tributary") ? 0.15 : Society.clamp(share, 0.10, 0.25);
        s.band = band(loyalty(s));
        save();
        return name(sub) + " is now " + name(over) + "'s " + kind + " (" + Math.round(s.share * 100) + " % of its output)";
    }

    static String free(Subject s, String why) {
        st.subjects.remove(s);
        save();
        return name(s.subject) + " is free of " + name(s.overlord) + " (" + why + ")";
    }

    /** §4: its reputation with the overlord − 75 × its strength ÷ the overlord's − 0.25 a point of the overlord's danger − 5 a vassal past 3. */
    static double loyalty(Subject s) {
        double r = ratio(s.subject, s.overlord, 0, 100);
        return view(s.subject, s.overlord) - LIBERTY * r - OVERLORD_DANGER * seen(s.overlord, s.subject) - PAST_THREE * Math.max(0, vassals(s.overlord) - 3);
    }

    static String band(double l) {
        return l >= 20 ? "pays and fights" : l > -20 ? "pays half, defends only itself" : l > -50 ? "pays nothing, seeks a backer" : "rises for its freedom";
    }

    /** What its band pays of its share: all, half, nothing. */
    static double paying(double l) { return l >= 20 ? 1 : l > -20 ? 0.5 : 0; }

    /** A week of each subject of ours (the 177th: as protection pays, `11-TRADE` §3.5): its share of its produce, 21 Food III a head, by its
     *  band; −1 when its heads are unknown. The Food the plugin puts in the base. */
    static Map<String, Integer> payments() {
        Map<String, Integer> m = new LinkedHashMap<>();
        for (Subject s : st.subjects) {
            if (!s.overlord.equals(US)) continue;
            double h = heads(s.subject);
            m.put(s.subject, Double.isNaN(h) ? -1 : (int) Math.round(h * Tribute.FOOD_HEAD_WEEK * s.share * paying(loyalty(s))));
        }
        return m;
    }

    // ------------------------------------------------------------------ §5 defection, §6 favours
    /** Favours a owes b (§6: a deed for it puts one on its books; one request it would refuse). */
    static int favours(String a, String b) { return st.favours.getOrDefault(a + ">" + b, 0); }

    static void favour(String debtor, String creditor, int n) {
        int v = Math.max(0, favours(debtor, creditor) + n);
        if (v == 0) st.favours.remove(debtor + ">" + creditor); else st.favours.put(debtor + ">" + creditor, v);
        save();
    }

    /** What a lean ends in (§5): DEFECT (the faction takes it in), PLOT (a hostile faction backs its coup), LOBBY (no room: it presses
     *  for the faction's interests and plots unbacked; the 177th). */
    enum End { DEFECT, PLOT, LOBBY }

    record Leaning(String group, String faction, End end) { }

    static boolean hostile(String f) { return Reputation.of(f) <= Reputation.HOSTILE; }

    /** The faction's room for {@code n} people [m]: at most a tenth of its heads; its heads unknown, it takes them. */
    static boolean room(String f, int n) { double h = heads(f); return Double.isNaN(h) || n <= ROOM * h; }

    /** The week's §5 on our groups: a standing with another faction 50 over its loyalty starts a week's lean (told); at its end the group
     *  plots with a hostile faction's backing, defects to a faction with room, or lobbies and plots; a lean that falls under 50 is over. */
    static List<String> defection(Population pop, List<Population.Group> ours, double now, List<Leaning> todo) {
        List<String> out = new ArrayList<>();
        for (Population.Group g : ours) {
            double loyal = Society.loyalty(g, now), best = Double.NEGATIVE_INFINITY;
            String to = "";
            for (String f : all()) {
                if (f.equals(g.faction)) continue;
                double gap = standing(g, f, now) - loyal;
                if (gap > best) { best = gap; to = f; }
            }
            if (best < DEFECT_GAP || to.isEmpty()) {
                if (!g.defectTo.isEmpty()) { out.add(g.name + " no longer leans to " + name(g.defectTo)); g.defectTo = ""; g.defectAt = -1; }
                continue;
            }
            boolean roomy = room(to, pop.members(g.name)), kept = !Society.law(pop, Joining.LEAVING).equals(Joining.FREE), shut = Joining.law(to, Joining.COMING).equals(Joining.CLOSED);
            End end = hostile(to) ? End.PLOT : roomy && !kept && !shut ? End.DEFECT : End.LOBBY;
            if (!g.defectTo.equals(to)) {
                g.defectTo = to; g.defectAt = now + DEFECT_DAYS * 24;
                out.add("! " + g.name + " leans to " + name(to) + " (standing " + Math.round(best + loyal) + ", loyalty " + Math.round(loyal) + "): in a week it "
                        + (end == End.PLOT ? "plots with its backing" : end == End.DEFECT ? "defects to it" : "presses its cause (" + (kept ? "our law keeps it here" : shut ? "they take nobody in" : "they have no room for it") + ")") + " unless won back");
                continue;
            }
            if (now >= g.defectAt) { todo.add(new Leaning(g.name, to, end)); g.defectTo = ""; g.defectAt = -1; }
        }
        return out;
    }

    /** §5: a hostile faction backs the group's plot: a tenth of its fighters at its level, its danger +10 in our eyes. */
    static List<String> backPlot(Population pop, Population.Group g, String f, double ourPower) {
        List<String> out = new ArrayList<>();
        Society.join(pop, g, "leader");
        Society.Plot p = Society.plotOf(pop, g);
        if (p == null) return out;
        double n = Math.max(1, Math.round(fighters(f) * COMMITTED)), force = 2 * n * Math.sqrt(Math.max(1, level(f)));
        p.backing += force / Math.max(1e-9, force + ourPower);
        p.backer = f;
        out.add("! " + g.name + " plots with " + name(f) + "'s backing: " + Math.round(n) + " fighters (+" + Math.round(100 * force / (force + ourPower)) + " % of the clout)");
        out.addAll(deed(f, US, BACKED, "backed a plot in our base"));
        return out;
    }

    /** §5, no room (the 177th): the group lobbies (its demand: closer ties with that faction, a week) and plots for a new leader. */
    static List<String> lobby(Population pop, Population.Group g, String f, double now) {
        g.demand = "closer ties with " + name(f);
        g.demandUntil = now + 7 * Society.HOURS_A_DAY;
        Society.join(pop, g, "leader");
        return List.of("! " + g.name + " cannot go to " + name(f) + " (" + (!Society.law(pop, Joining.LEAVING).equals(Joining.FREE) ? "our law" : Joining.law(f, Joining.COMING).equals(Joining.CLOSED) ? "they take nobody in" : "no room") + "): it demands closer ties with it and plots for a new leader");
    }

    // ------------------------------------------------------------------ the month
    /**
     * Each month crossed (at most 12 at once): the eliminated noted; danger fades (not between enemies) and grows with growth; offers and
     * treaties run out; the bold told; coalitions left, ended and formed; subjects' bands and risings; the world's factions propose.
     */
    static List<String> months(Random rnd) {
        List<String> out = new ArrayList<>();
        int m = Math.floorDiv(day(), DAYS_A_MONTH);
        if (st.month == Integer.MIN_VALUE) { st.month = m; snapshot(); save(); return out; }
        for (int k = 0; k < Math.min(12, m - st.month); k++) out.addAll(month(rnd));
        if (m > st.month) { st.month = m; save(); }
        return out;
    }

    static void snapshot() { st.lastStrength.clear(); for (String f : all()) { double s = strength(f); if (!Double.isNaN(s)) st.lastStrength.put(f, s); } }

    static List<String> month(Random rnd) {
        List<String> out = new ArrayList<>();
        int today = day();
        for (Reputation.Faction f : Reputation.factions())
            if (!st.gone.contains(f.key()) && eliminated(f.key())) { st.gone.add(f.key()); out.add("! " + f.name() + " is no more (every base of it cleared)"); }
        for (var e : new ArrayList<>(st.danger.entrySet())) {   // fading, none between enemies
            String[] k = e.getKey().split(">", 2);
            if (k.length == 2 && raw(k[0], k[1]) <= Reputation.ENEMY) continue;
            double v = e.getValue() - FADE;
            if (v <= 0) st.danger.remove(e.getKey()); else st.danger.put(e.getKey(), v);
        }
        List<String> fs = all();
        for (String a : fs) {                                     // growing fast: +1 a month for every 10 %
            double s = strength(a), s0 = st.lastStrength.getOrDefault(a, Double.NaN);
            if (Double.isNaN(s) || Double.isNaN(s0) || s0 <= 0 || s <= s0) continue;
            int pts = (int) Math.floor((s / s0 - 1) * 10 + 1e-9);
            if (pts <= 0) continue;
            for (String o : fs) if (!o.equals(a)) { double d = pts * GROWTH * eyes(o, a, null); if (d >= 0.05) st.danger.merge(dk(a, o), d, Double::sum); }
            out.add(name(a) + " grew " + Math.round((s / s0 - 1) * 100) + " % this month: danger +" + pts);
        }
        snapshot();
        st.offers.removeIf(o -> o.until < today);
        for (Treaty t : new ArrayList<>(st.treaties)) {
            if (t.endsAt >= 0 && today >= t.endsAt) { st.treaties.remove(t); out.add("The " + t.kind + " treaty of " + name(t.a) + " and " + name(t.b) + " has ended (notice)"); }
            else if (t.until >= 0 && today >= t.until) {
                st.treaties.remove(t);
                out.add("The " + t.kind + " of " + name(t.a) + " and " + name(t.b) + " has run out" + (t.kind.equals("hostages") ? ": the hostages go home" : t.kind.equals("peace bond") ? ": the pledges are returned" : ""));
            }
        }
        for (String a : fs) for (String o : fs) {                // the bold, told once
            String key = dk(a, o);
            boolean b = !o.equals(US) && bold(o, a);
            if (b && !st.bold.contains(key)) { st.bold.add(key); out.add("! " + name(o) + " sees danger in " + name(a) + " (" + Math.round(seen(a, o)) + ") and is as strong: likelier to attack it"); }
            if (!b) st.bold.remove(key);
        }
        out.addAll(coalitions(rnd));
        out.addAll(Abroad.month(rnd));   // stage 6b: the world's groups' plots and coups, the groups leaning to us
        out.addAll(Joining.month(Joining.dice));   // the 232nd: who comes to our gate, who of ours goes
        out.addAll(subjects(rnd));
        out.addAll(Realm.month(marshal.getAsDouble(), rnd));   // TODO 267: the state's communities
        out.addAll(Peoples.month(rnd));
        Affairs.month(rnd);
        out.addAll(Union.clear(Travel.map));
        out.addAll(proposals());
        save();
        return out;
    }

    /**
     * §3's coalition (the 177th): a member leaves when it is eliminated or now likes the target (its reputation ≥ +20 without the
     * coalition); the coalition ends when its target is eliminated, every member's danger is low (under 25) or one member is left. At ≥ 50
     * three or more may join against a faction, together a match for it and its allies; each joins by its weakness (1 − ½ × its strength ÷
     * the target's, [m]); the players are told, never enrolled.
     */
    static List<String> coalitions(Random rnd) {
        List<String> out = new ArrayList<>();
        List<String> alive = all();
        for (Coalition c : new ArrayList<>(st.coalitions)) {
            for (String x : new ArrayList<>(c.members))
                if (!alive.contains(x) || raw(x, c.target) >= Reputation.FRIENDLY) { c.members.remove(x); out.add(name(x) + " leaves the coalition against " + name(c.target)); }
            boolean low = true;
            for (String x : c.members) if (seen(c.target, x) >= COALITION_ENDS) low = false;
            String why = !alive.contains(c.target) ? "its target is no more" : low ? "the danger is low" : c.members.size() <= 1 ? "one member is left" : null;
            if (why != null) {
                st.coalitions.remove(c);
                out.add("The coalition against " + name(c.target) + " has ended (" + why + ")");
                if (c.target.equals(US)) for (String x : c.members) Reputation.syncFeud(x);
            }
        }
        for (String a : alive) {
            if (coalitionAgainst(a) != null) continue;
            double sa = strength(a);
            if (Double.isNaN(sa) || sa <= 0) continue;
            double against = sa;
            for (Treaty t : st.treaties) if (t.kind.equals("alliance") && (t.a.equals(a) || t.b.equals(a))) { double s = strength(other(t, a)); if (!Double.isNaN(s)) against += s; }
            List<String> may = new ArrayList<>();
            for (String o : alive) if (!o.equals(a) && !o.equals(US) && !allied(o, a) && !subjectOf(o, a) && seen(a, o) >= COALITION) may.add(o);
            if (may.size() < 3) continue;
            List<String> join = new ArrayList<>();
            double sum = 0;
            for (String o : may) {
                double so = strength(o), p = Double.isNaN(so) ? 0.5 : 1 - 0.5 * Math.min(1, so / sa);
                if (rnd.nextDouble() < p) { join.add(o); if (!Double.isNaN(so)) sum += so; }
            }
            if (join.size() < 3 || sum < against) continue;
            Coalition c = new Coalition();
            c.target = a; c.members = join; c.formed = day();
            st.coalitions.add(c);
            List<String> names = new ArrayList<>();
            for (String x : join) names.add(name(x));
            out.add("! A COALITION against " + name(a) + ": " + String.join(", ", names) + " (they hold it an enemy; attacked, all join; no separate peace)");
            if (a.equals(US)) for (String x : join) Reputation.syncFeud(x);
            else if (seen(a, US) >= COALITION) out.add("! The players may join the coalition against " + name(a) + " (the GM's word)");
        }
        return out;
    }

    /** §4 each month: a subject's band told on a change; one rising: two world factions by their strengths ([m]: its strength ÷ both),
     *  freed with a truce or crushed; the players' the GM's (a battle). */
    static List<String> subjects(Random rnd) {
        List<String> out = new ArrayList<>();
        for (Subject s : new ArrayList<>(st.subjects)) {
            double l = loyalty(s);
            String b = band(l);
            if (!b.equals(s.band)) { out.add((l <= -20 ? "! " : "") + name(s.subject) + ", " + name(s.overlord) + "'s " + s.kind + ": " + b + " (loyalty " + Math.round(l) + ")"); s.band = b; }
            if (l > -50 || s.rising) continue;
            s.rising = true;
            if (s.subject.equals(US) || s.overlord.equals(US)) { out.add("! " + name(s.subject) + " RISES against " + name(s.overlord) + " for its freedom: the GM's battle"); continue; }
            double ss = strength(s.subject), so = strength(s.overlord);
            double p = Double.isNaN(ss) || Double.isNaN(so) ? 0.5 : ss / Math.max(1e-9, ss + so);
            if (rnd.nextDouble() < p) { out.add("! " + free(s, "it rose and won")); truce(s.subject, s.overlord, 0.5); }
            else { s.rising = false; out.add("! " + name(s.subject) + " rose against " + name(s.overlord) + " and was crushed"); relate(s.subject, s.overlord, -20, "a rising crushed", "the game"); }
        }
        return out;
    }

    /** The world's factions propose [m]: one afraid of the players offers them no aggression; one friendly (≥ +20) a trade pact; two that
     *  fear the same third a defensive pact, two friendly ones a trade pact (each by the acceptor's sum). */
    static List<String> proposals() {
        List<String> out = new ArrayList<>();
        List<String> fs = all();
        for (String f : fs) {
            if (f.equals(US)) continue;
            boolean open = false;
            for (Offer o : st.offers) if (o.from.equals(f)) open = true;
            if (open) continue;
            if (afraid(f, US) && !enemyOf(f, US) && !has(f, US, "non-aggression") && !has(f, US, "alliance") && cannot(f, US, "non-aggression") == null) out.add(propose(f, US, "non-aggression", "", ""));
            else if (view(f, US) >= Reputation.FRIENDLY && cannot(f, US, "trade") == null) out.add(propose(f, US, "trade", "", ""));
        }
        Map<String, TreeSet<String>> fears = new TreeMap<>();   // whom each fears, once (12-29: asked again for every pair, the month took over 5 s with eighty powers)
        for (String o : fs) { TreeSet<String> l = new TreeSet<>(); for (String t : fs) if (!t.equals(o) && seen(t, o) >= FEAR) l.add(t); fears.put(o, l); }
        for (int i = 0; i < fs.size(); i++) for (int j = i + 1; j < fs.size(); j++) {
            String a = fs.get(i), b = fs.get(j);
            if (a.equals(US) || b.equals(US)) continue;
            String kind = null;
            for (String t : fears.get(a)) if (!t.equals(b) && fears.get(b).contains(t)) { kind = "defensive"; break; }
            if (kind == null && view(a, b) >= Reputation.FRIENDLY) kind = "trade";
            if (kind == null || cannot(a, b, kind) != null) continue;
            String r = propose(a, b, kind, "", "");
            if (!r.contains("refuses")) out.add(r);
        }
        return out;
    }

    /** The players answer an offer. */
    static String answer(Offer o, boolean yes, String by) {
        st.offers.remove(o);
        if (!yes) { save(); return "You refused " + name(o.from) + "'s " + o.kind + " treaty"; }
        String why = cannot(o.from, o.to, o.kind);
        if (why != null) { save(); return "! " + why; }
        Treaty s = sign(o.from, o.to, o.kind, "");
        s.tolls = o.tolls; s.tax = o.tax;
        save();
        Menus.tellGm("diplomacy: " + by + " signed " + name(o.from) + "'s " + o.kind + " treaty");
        return "Signed: the " + o.kind + " treaty with " + name(o.from);
    }

    // ------------------------------------------------------------------ the files
    static String sign(double d) { return (d >= 0 ? "+" : "") + Math.round(d); }

    static String pct(double f) { return Math.round(f * 100) + " %"; }

    static void load(Path folder) {
        file = folder.resolve(FILE);
        st = new State();
        try {
            String t = Store.readText(file);
            if (t != null) { State s = new Gson().fromJson(t, State.class); if (s != null) st = s; }
        } catch (Exception e) { st = new State(); }
        further(folder.resolve(START));
        Roads.load(folder);
        Peoples.load(folder);
        if (!st.seeded || st.systems.isEmpty()) seed(folder.resolve(START));
        else { newLaws(folder.resolve(START)); newcomers(folder.resolve(START)); }
    }

    private static JsonObject start(Path p) {
        try { String t = Store.readText(p); return t == null ? new JsonObject() : JsonParser.parseString(t).getAsJsonObject(); } catch (Exception e) { return new JsonObject(); }
    }

    /**
     * THE BIG COMMUNITIES WITHIN TEN DAYS (TODO 246, the 237th): who is there beside the world map's peoples, where each sits and what its town's market has plenty of, read at every start of the
     * server from the private {@value #START}: {"communities": [[key, name]], "seats": {key: town}, "sources": [[town, who, [item types]]]}.
     */
    static void further(Path start) {
        JsonObject o = start(start);
        Reputation.MORE.clear();
        Barter.FURTHER.clear();
        SEATED.clear();
        if (o.has("communities")) for (JsonElement e : o.getAsJsonArray("communities")) Reputation.MORE.add(new Reputation.Faction(e.getAsJsonArray().get(0).getAsString(), e.getAsJsonArray().get(1).getAsString()));
        if (o.has("seats")) for (var e : o.getAsJsonObject("seats").entrySet()) SEATED.put(e.getKey(), e.getValue().getAsString());
        if (o.has("sources")) for (JsonElement e : o.getAsJsonArray("sources")) {
            List<String> kinds = new ArrayList<>();
            for (JsonElement k : e.getAsJsonArray().get(2).getAsJsonArray()) kinds.add(k.getAsString());
            Barter.FURTHER.add(new Barter.Source(e.getAsJsonArray().get(0).getAsString(), e.getAsJsonArray().get(1).getAsString(), kinds));
        }
        Barter.resettle();
    }

    /** Where the start seats them: faction → town. */
    static final Map<String, String> SEATED = new LinkedHashMap<>();

    /** Whose seat a town is, or null. */
    static String seated(String town) {
        for (var e : st.seats.entrySet()) if (e.getValue().equals(town)) return e.getKey();
        for (var e : SEATED.entrySet()) if (e.getValue().equals(town) && !st.seats.containsKey(e.getKey())) return e.getKey();
        return null;
    }

    /** Those of the start that a running world has not heard of yet: each comes in whole, with its groups, stances, treaties and lord; what the others did meanwhile stays. */
    static void newcomers(Path start) {
        JsonObject o = start(start);
        if (!o.has("systems")) return;
        java.util.Set<String> fresh = new java.util.LinkedHashSet<>(o.getAsJsonObject("systems").keySet());
        fresh.removeAll(st.systems.keySet());
        pairs(o, f -> true);   // a stance the start did not have before, where nothing has happened between the two yet
        if (fresh.isEmpty()) return;
        for (String f : fresh) st.systems.put(f, new Gson().fromJson(o.getAsJsonObject("systems").get(f), FactionSystem.class));
        fill(o, fresh::contains);
        save();
        Menus.tellGm("diplomacy: new on the map: " + fresh.stream().map(Diplomacy::name).collect(java.util.stream.Collectors.joining(", ")));
    }

    /**
     * The world's start (the 177th: *"please fill the starting reputations"*), once, from the private {@value #START} (made from
     * `06d` §3 by the Lore's `_tools/falloutak_diplomacy_start.py`): {"reputations": [[a, b, v]], "players": {f: v}, "treaties":
     * [[kind, a, b]], "subjects": [[sub, over, kind, share]], "radios": [f], "heads": {f: n}, "kin": {f: k}, "loyal": [[f, job, key,
     * v, why]]}. A reputation already there (a deed since) stays.
     */
    /** Laws the start has and an older world has not (the 232nd's three, {@link Joining}): each faction's own, what the game or the GM set stays. */
    static void newLaws(Path start) {
        try {
            String t = Store.readText(start);
            JsonObject o = t == null ? null : JsonParser.parseString(t).getAsJsonObject();
            if (o == null || !o.has("systems")) return;
            int n = 0;
            for (var e : o.getAsJsonObject("systems").entrySet()) {
                FactionSystem s = st.systems.get(e.getKey()), is = new Gson().fromJson(e.getValue(), FactionSystem.class);
                if (s != null) for (String l : Joining.LAWS.keySet()) if (is.laws.containsKey(l) && s.laws.putIfAbsent(l, is.laws.get(l)) == null) n++;
            }
            if (n > 0) save();
        } catch (Exception e) { /* an unreadable start leaves the world as it is */ }
    }

    static void seed(Path start) {
        String t;
        try { t = Store.readText(start); } catch (Exception e) { return; }
        if (t == null) return;
        JsonObject o = JsonParser.parseString(t).getAsJsonObject();
        if (st.systems.isEmpty() && o.has("systems")) for (var e : o.getAsJsonObject("systems").entrySet())   // stage 6, also into an older start
            st.systems.put(e.getKey(), new Gson().fromJson(e.getValue(), FactionSystem.class));
        if (st.seeded) { save(); return; }
        fill(o, f -> true);
        st.seeded = true;
        save();
    }

    /** The start's rows that touch one of {@code who}. */
    private static void fill(JsonObject o, java.util.function.Predicate<String> who) {
        pairs(o, who);
        rest(o, who);
    }

    private static void pairs(JsonObject o, java.util.function.Predicate<String> who) {
        if (o.has("reputations")) for (JsonElement e : o.getAsJsonArray("reputations")) {
            JsonArray r = e.getAsJsonArray();
            String a = r.get(0).getAsString(), b = r.get(1).getAsString();
            if ((who.test(a) || who.test(b)) && !Reputation.pairs.containsKey(Reputation.key(a, b))) Reputation.changePair(a, b, r.get(2).getAsInt(), "the start (06d)", "the world");
        }
    }

    private static void rest(JsonObject o, java.util.function.Predicate<String> who) {
        if (o.has("players")) for (var e : o.getAsJsonObject("players").entrySet())
            if (who.test(e.getKey()) && !Reputation.values.containsKey(e.getKey())) Reputation.change(e.getKey(), e.getValue().getAsInt(), "the start (06d)", "the world");
        if (o.has("treaties")) for (JsonElement e : o.getAsJsonArray("treaties")) {
            JsonArray r = e.getAsJsonArray();
            if ((who.test(r.get(1).getAsString()) || who.test(r.get(2).getAsString())) && !has(r.get(1).getAsString(), r.get(2).getAsString(), r.get(0).getAsString())) sign(r.get(1).getAsString(), r.get(2).getAsString(), r.get(0).getAsString(), "the start");
        }
        if (o.has("subjects")) for (JsonElement e : o.getAsJsonArray("subjects")) {
            JsonArray r = e.getAsJsonArray();
            if (who.test(r.get(0).getAsString()) || who.test(r.get(1).getAsString())) makeSubject(r.get(0).getAsString(), r.get(1).getAsString(), r.get(2).getAsString(), r.get(3).getAsDouble());
        }
        if (o.has("radios")) for (JsonElement e : o.getAsJsonArray("radios")) if (who.test(e.getAsString())) st.radios.add(e.getAsString());
        if (o.has("heads")) for (var e : o.getAsJsonObject("heads").entrySet()) if (who.test(e.getKey())) st.heads.put(e.getKey(), e.getValue().getAsDouble());
        if (o.has("kin")) for (var e : o.getAsJsonObject("kin").entrySet()) if (who.test(e.getKey())) st.kin.put(e.getKey(), e.getValue().getAsString());
        if (o.has("loyal")) { JsonArray l = new JsonArray(); for (JsonElement e : o.getAsJsonArray("loyal")) if (who.test(e.getAsJsonArray().get(0).getAsString())) l.add(e); seedLoyal(l); }
    }

    /** `06d`'s starting states of world groups (the 180th's check: Rožná's gone appointer, the cellar gang's engineers' plot, the Rebels'
     *  held groups): [faction, job ("*" every job), key, value, why], live lines on their loyalty. */
    static void seedLoyal(JsonArray rows) {
        for (JsonElement e : rows) {
            JsonArray r = e.getAsJsonArray();
            String f = r.get(0).getAsString(), job = r.get(1).getAsString();
            FactionSystem s = st.systems.get(f);
            if (s == null) continue;
            for (String j : job.equals("*") ? new ArrayList<>(s.jobs.keySet()) : List.of(job))
                Society.live(Abroad.loyaltyLines(f, j), r.get(2).getAsString(), r.get(4).getAsString(), r.get(3).getAsDouble());
        }
    }

    static void save() { if (file != null) Store.save(file, st); }
}
