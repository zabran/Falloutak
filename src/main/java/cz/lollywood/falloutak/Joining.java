package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleSupplier;

import static cz.lollywood.falloutak.Diplomacy.US;
import static cz.lollywood.falloutak.Diplomacy.name;
import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.line;
import static cz.lollywood.falloutak.Menus.say;
import static cz.lollywood.falloutak.Menus.tellGm;

/**
 * WHO JOINS US, WHO LEAVES, AND THE LAWS ON IT (Lore `06` §3, `06b` §6; the 232nd, Marek 12-27: *"Any recruitment should be possible like this, not just of robots. It
 * will need some persuation + compatible goverment and the person to like us. Also, when significant amount leaves faction due the the players, it should decrese
 * reputation. ... If the faction forbids people to leave, recruiment decreases reputation for every person, since we are breaking their law. Raiders will often forbid
 * leaving. Also, slaves cannot leave the normal way - they are considered goods. Also, there should be law about slavery (permitted, outside trade only and forbidden
 * (liberated on entering)) - liberating slaves could be an issue in faction diplomacy."*).
 * <ul>
 *   <li><b>three laws</b> of every faction, ours too ({@link Society#LAWS}): on {@link #LEAVING} (free, by its leader's leave, forbidden), on {@link #COMING} (we choose,
 *   open, closed), on {@link #SLAVERY} (forbidden: whoever enters is free; outside trade only; permitted);</li>
 *   <li><b>one of them asked</b>, on the road or in a town: he must like us ({@link #LIKES}), be able to live under our government and laws ({@link #here}, his job's
 *   interests), and be talked round (Rhetorics against {@link #need}: how he has it there against here, how much he likes us, his place, their law);</li>
 *   <li><b>those who come by themselves</b> to our gate each month, and our own who go, by one rule ({@link #wish});</li>
 *   <li><b>what it costs with their faction</b> ({@link #left}): every head where the law forbids it (less where only the leave is missing, nothing with it), and for each
 *   twentieth of its people gone to us within a year, free or not;</li>
 *   <li><b>slaves</b> are goods: bought ({@link #price}), run to a land without slavery, or freed ({@link #freed}): their owner and everybody who keeps slaves take it ill.</li>
 * </ul>
 * The anchors [R]: 14 % of the world's grown would move for good, 1.1 % plan to within the year (Gallup); a slave's price 150 to 1 000 days of a labourer's wage (Guthmann,
 * Scheidel 2025); up to a quarter of a raiding people slaves; a Czech serf left with his lord's letter of leave (the diet of 1497). The rest [mine, EXAMPLE].
 */
final class Joining {
    private Joining() {}

    static final String LEAVING = "leaving", COMING = "newcomers", SLAVERY = "slavery";
    static final String FREE = "free", BY_LEAVE = "by leave", FORBIDDEN = "forbidden", CHOSEN = "chosen", OPEN = "open", CLOSED = "closed", TRADE = "outside trade only", PERMITTED = "permitted";
    static final Map<String, List<String>> LAWS = new java.util.LinkedHashMap<>();
    static {
        LAWS.put(LEAVING, List.of(FREE, BY_LEAVE, FORBIDDEN));
        LAWS.put(COMING, List.of(CHOSEN, OPEN, CLOSED));
        LAWS.put(SLAVERY, List.of(FORBIDDEN, TRADE, PERMITTED));
    }

    /** He likes us: the friendly band; how far one of them may stand from his people's number; what of our rule he would still bear. */
    static final int LIKES = 20, SPREAD = 25, STAND = -15;
    static final double BASE = 50, SKILLED = 10, RISK = 20, NO_LEAVE = 10;
    static final Set<String> HANDS = Set.of("healers", "researchers", "teachers", "crafters", "builders");
    /** The reputation a head: against a law that forbids it (a trained one dearer), without a leave that was needed; the most in one deed; an exodus's step and its cost. */
    static final int AGAINST = -3, AGAINST_HAND = -5, UNASKED = -2, UNASKED_HAND = -3, MOST = -60, STEP_COST = -10;
    static final double STEP = 0.05, YEAR_WISH = 0.011, MOST_WISH = 0.14, DOUBLES = 20;
    static final int YEAR = 365, TALKED_TO = 40, TOLD_KM = 40, WAITS = 30;
    /** Slaves: their part of the unskilled where the law permits it, the days' wages one costs, how many run in a year, what an owner and the others think of one freed. */
    static final double SLAVES = 0.5, RUN = 0.02;
    static final int PRICE_DAYS = 150, LEAVE_DAYS = 30, OWNER = -5, OWNER_MOST = -50, KEEPERS = -1, KEEPERS_MOST = -15, FRIENDS = 1, FRIENDS_MOST = 10, OPPOSED = -10;
    /** The thinking robots' part of a people that has them ({@link Minds}), and the power one needs in a day. */
    static final double ROBOTS = 0.03;
    static final String ROBOT = "thinking robots", SLAVE = "slaves";

    /** The plugin's: is our door open, the power we do not use a day, what draws people to us (Magnetic Personality 1.25), who hears it at home. */
    static BooleanSupplier door = () -> false;
    static DoubleSupplier spare = () -> 0, draw = () -> 1;
    static Random dice = new Random();

    /** Somebody at our gate: {@code n} of a people's job who would join us; {@code how} "" asking, "run" a slave run to us, "camp" slaves of a camp we took. */
    static final class Guest { String faction = "", job = "", how = ""; int n = 1, day; }

    /** One of theirs, asked: his work, how he likes us, whether he is a machine that thinks. */
    record One(String job, double liking, boolean robot) {}

    static Population pop() { return Abroad.population.get(); }

    // ------------------------------------------------------------------ the laws
    /** A faction's law on one of the three: ours, its own where one is set, else its kind's: raiders forbid leaving and keep slaves, nobody else does. */
    static String law(String f, String law) {
        if (f.equals(US)) { Population p = pop(); return p == null ? LAWS.get(law).get(0) : Society.law(p, law); }
        Diplomacy.FactionSystem s = Diplomacy.st.systems.get(f);
        String v = s == null ? null : s.laws.get(law);
        if (v != null && LAWS.get(law).contains(v)) return v;
        boolean raiders = f.startsWith("raiders:") || f.equals("bands");
        return !raiders ? LAWS.get(law).get(0) : law.equals(LEAVING) ? FORBIDDEN : law.equals(SLAVERY) ? PERMITTED : LAWS.get(law).get(0);
    }

    /** The choices with the law of today first (a form keeps what nobody touched). */
    static List<String> nowFirst(List<String> all, String now) { List<String> l = new ArrayList<>(List.of(now)); for (String s : all) if (!s.equals(now)) l.add(s); return l; }

    static String lawsText(String f) { return "leaving " + law(f, LEAVING) + ", newcomers " + law(f, COMING) + ", slavery " + law(f, SLAVERY); }

    /** What our groups of these interests think of them (`06b` §6). */
    static double favour(Population p, String interest) {
        double v = switch (Society.law(p, LEAVING)) { case FORBIDDEN -> -5; case BY_LEAVE -> -2; default -> 0; };
        switch (Society.law(p, COMING)) {
            case OPEN -> v += (Society.has(interest, "trade") ? 5 : 0) - (Society.has(interest, "hours") ? 5 : 0);
            case CLOSED -> v += (Society.has(interest, "safety") ? 5 : 0) - (Society.has(interest, "trade") ? 5 : 0);
            default -> { }
        }
        switch (Society.law(p, SLAVERY)) {
            case PERMITTED -> v += (Society.has(interest, "trade") ? 5 : 0) - (Society.has(interest, "faith") ? 10 : 0) - (Society.has(interest, "families") ? 5 : 0) - (Society.has(interest, "hours") ? 5 : 0);
            case TRADE -> v += (Society.has(interest, "trade") ? 5 : 0) - (Society.has(interest, "faith") ? 5 : 0);
            default -> { }
        }
        return v;
    }

    /** One keeps slaves, the other frees whoever enters: a line against every treaty between them. */
    static int opposed(String a, String b) {
        String x = law(a, SLAVERY), y = law(b, SLAVERY);
        return x.equals(PERMITTED) && y.equals(FORBIDDEN) || x.equals(FORBIDDEN) && y.equals(PERMITTED) ? OPPOSED : 0;
    }

    /** A game from before the laws with slaves at work: its law permits it until its leader says otherwise. */
    static void oldSaves(Population p) { if (!p.laws.containsKey(SLAVERY) && p.people.stream().anyMatch(q -> q.captive && q.slave)) p.laws.put(SLAVERY, PERMITTED); }

    /** Our law on slavery changed: no slave works where it is not permitted (they are captives still). */
    static String changed(Population p) {
        if (Society.law(p, SLAVERY).equals(PERMITTED)) return "";
        int n = 0;
        for (Population.Person c : p.people) if (c.captive && c.slave) { c.slave = false; c.activity = "Bound"; n++; }
        return n == 0 ? "" : n + (n == 1 ? " slave is" : " slaves are") + " taken off work: captives still, to be freed, ransomed or talked round";
    }

    // ------------------------------------------------------------------ one of them
    static String interest(String f, String job) {
        Diplomacy.FactionSystem s = Diplomacy.st.systems.get(f);
        return s == null ? Abroad.JOB_INTEREST.getOrDefault(job, "") : Abroad.interests(s, job);
    }

    /** How he has it there: his group's loyalty to its leader; one nobody asks (held, a slave) −50. */
    static double home(String f, String job) { return Diplomacy.held(job) || job.equals(SLAVE) ? -50 : job.equals(ROBOT) ? 0 : Abroad.loyalty(f, job); }

    /** How he would have it here: our government and our laws by his interests, and our people's mood. */
    static double here(Population p, String interest) {
        if (p == null) return 0;
        double mood = 0;
        int n = 0;
        for (Population.Group g : p.groups) if (g.faction.isEmpty()) { int m = p.members(g.name); mood += m * g.mood; n += m; }
        return Society.governmentLine(p, interest, 0.05) + Society.lawsFavour(p, "", interest, false, false) + (n == 0 ? 0 : (mood / n - 50) / 2);
    }

    /** Why he cannot be asked at all, or null. */
    static String cannot(Population p, String f, One o) {
        if (law(US, COMING).equals(CLOSED)) return "your own law takes nobody in";
        if (o.liking() < LIKES) return "he does not like you enough (" + Diplomacy.sign(o.liking()) + " of +" + LIKES + ")";
        double h = here(p, interest(f, o.job()));
        if (h < STAND) return "he would not live under your " + (p == null ? "rule" : p.government) + " and your laws (" + Diplomacy.sign(h) + ", " + STAND + " is what he would bear)";
        if (o.robot() && law(US, SLAVERY).equals(PERMITTED)) return "a law that permits slaves would make goods of it";
        if (o.robot() && spare.getAsDouble() < 1) return "you have no power to spare for it (a unit a day)";
        return null;
    }

    /** The Rhetorics that talks him round. */
    static double need(Population p, String f, One o, boolean leave) {
        double n = BASE + (home(f, o.job()) - here(p, interest(f, o.job()))) / 2 - (o.liking() - LIKES) / 2 + (HANDS.contains(o.job()) ? SKILLED : 0);
        n += switch (law(f, LEAVING)) { case FORBIDDEN -> RISK; case BY_LEAVE -> leave ? 0 : NO_LEAVE; default -> 0; };
        return Society.clamp(n, 10, 200);
    }

    /** Whom of {@code people} of theirs one meets, the one who likes us best first: their work by their people's, each his own number round theirs. */
    static List<One> met(String f, int people, double known, long seed) {
        Diplomacy.FactionSystem s = Diplomacy.st.systems.get(f);
        List<String> jobs = new ArrayList<>();
        double all = 0;
        if (s != null) for (var e : s.jobs.entrySet()) if (!e.getKey().equals("dependants") && !Diplomacy.held(e.getKey())) { jobs.add(e.getKey()); all += e.getValue(); }
        List<One> l = new ArrayList<>();
        for (int i = 0; i < people; i++) {
            double u = WorldMap.unit(WorldMap.mix(seed, i, 11)) * all;
            String job = "people";
            for (String j : jobs) { u -= s.jobs.get(j); if (u <= 0) { job = j; break; } }
            boolean robot = robots(f) > 0 && WorldMap.unit(WorldMap.mix(seed, i, 12)) < ROBOTS;
            l.add(new One(robot ? ROBOT : job, Abroad.standing(f, job, US) + known + SPREAD * (2 * WorldMap.unit(WorldMap.mix(seed, i, 13)) - 1), robot));
        }
        l.sort(Comparator.comparingDouble(One::liking).reversed());
        return l;
    }

    static double robots(String f) {
        double h = Diplomacy.heads(f);
        return Double.isNaN(h) || !(Minds.HOMES.containsKey(f) || f.equals(Minds.UNION)) ? 0 : ROBOTS * h;
    }

    // ------------------------------------------------------------------ he comes, and what it costs
    /** They are ours: heads of a group of their own (`06` §3: *"it almost always creates a new group"*) with their work's XP; a thinking robot a row of its own. */
    static String arrive(Population p, String f, String job, int n) {
        Population.Group g = p.groupOrNew(job.equals(SLAVE) ? "The freed" : "From " + name(f));
        if (job.equals(ROBOT)) {
            for (int k = 0; k < n; k++) {
                Arena.Foe b = Arena.FOES.get(Minds.BODY);
                int hp = b == null ? 30 : b.hp();
                Population.Person r = Machines.keep(p, Minds.NAME, Minds.BODY, b == null ? null : b.a(), hp, hp, p.worldHours);
                Machines.wake(r, g.name);
                r.species = "Android";   // round 12: the Android's mind in its own body
            }
        } else {
            g.heads += n;
            Venereal.arrivals.accept(g, n);
        }
        g.xp += n * Diplomacy.workedXp(f);
        return n + (n == 1 ? " joins " : " join ") + g.name;
    }

    /**
     * {@code n} of theirs gone to us: each against a law that forbids it, or without the leave it asks for; and for every twentieth of their people gone within a year, whatever
     * the law. Their heads fall.
     */
    static List<String> left(String f, int n, boolean hand, boolean leave) { return left(f, n, hand, leave, 0); }

    /** {@code least}: what a whole group taken costs at the least ({@link Abroad#TAKEN_REP}). */
    static List<String> left(String f, int n, boolean hand, boolean leave, int least) {
        List<String> out = new ArrayList<>();
        String law = law(f, LEAVING);
        int each = law.equals(FORBIDDEN) ? hand ? AGAINST_HAND : AGAINST : law.equals(BY_LEAVE) && !leave ? hand ? UNASKED_HAND : UNASKED : 0;
        if (each != 0) out.add(Diplomacy.relate(US, f, Math.max(MOST, each * n), "took " + n + " of its people " + (law.equals(FORBIDDEN) ? "against its law" : "without its leave"), "the game"));
        double h = Diplomacy.heads(f);
        if (Double.isNaN(h) || h <= 0) return out;
        int day = Diplomacy.day();
        List<int[]> gone = Diplomacy.st.toUs.computeIfAbsent(f, k -> new ArrayList<>());
        gone.removeIf(x -> day - x[0] >= YEAR);
        double before = 0;
        for (int[] x : gone) before += x[1];
        double all = h + before;   // its people at the year's start
        gone.add(new int[]{day, n});
        int steps = (int) (Math.floor((before + n) / all / STEP + 1e-9) - Math.floor(before / all / STEP + 1e-9));
        int cost = Math.max(MOST, Math.min(least, STEP_COST * steps));
        if (cost < 0) out.add(Diplomacy.relate(US, f, cost, Math.round(100 * (before + n) / all) + " % of its people gone to us within a year", "the game"));
        if (Diplomacy.st.heads.containsKey(f)) Diplomacy.st.heads.put(f, Math.max(0, h - n));
        Diplomacy.save();
        return out;
    }

    /** One asked: talked round (a check, a roll only below the need), he comes and his people's law answers. */
    static List<String> persuade(Population p, String f, One o, double rhetorics, boolean leave, Random rnd) {
        List<String> out = new ArrayList<>();
        String no = cannot(p, f, o);
        if (no != null) { out.add("! " + no); return out; }
        double need = need(p, f, o, leave), ch = Rules.criticalChance(rhetorics, need);
        if (!(Rules.sure(ch) || rnd.nextDouble() * 100 < ch)) { out.add("He stays with his own (Rhetorics " + Math.round(rhetorics) + " of " + Math.round(need) + ")."); return out; }
        out.add("! One of " + name(f) + " (" + o.job() + "): " + arrive(p, f, o.job(), 1) + ".");
        out.addAll(left(f, 1, HANDS.contains(o.job()) || o.robot(), leave));
        return out;
    }

    // ------------------------------------------------------------------ the month
    /** The part of a people that would move in a year: 1.1 % plan to (Gallup) at a friendly number and a life as good; twice as many for each 20 they like it more or have it worse; never over 14 %. */
    static double wish(double standing, double gap, String law) {
        double w = YEAR_WISH * Math.pow(2, (standing - LIKES) / DOUBLES + gap / DOUBLES);
        return Math.min(MOST_WISH, w) * (law.equals(FORBIDDEN) ? 0.25 : law.equals(BY_LEAVE) ? 0.5 : 1);
    }

    static int drawn(double expected, Random r) { int n = (int) Math.floor(expected); return n + (r.nextDouble() < expected - n ? 1 : 0); }

    /** Do they hear of our life: a neighbour within two days' march, a partner of a treaty, a radio on both sides. */
    static boolean hears(String f) {
        double km = Diplomacy.km(US, f);
        return !Double.isNaN(km) && km <= TOLD_KM || !Diplomacy.treaties(US, f).isEmpty() || Diplomacy.radio(US) && Diplomacy.radio(f);
    }

    /** Each month, the door open: who comes to our gate (taken in at once by an open law, choosing left to the leader, a closed one lets nobody ask), who of ours goes. */
    static List<String> month(Random r) {
        List<String> out = new ArrayList<>();
        Population p = pop();
        if (p == null || !door.getAsBoolean()) return out;
        int day = Diplomacy.day();
        for (Guest g : new ArrayList<>(p.gate)) if (day - g.day >= WAITS) { p.gate.remove(g); out.add(text(g) + " waited a month at the gate and went away"); }
        String coming = law(US, COMING);
        if (!coming.equals(CLOSED)) for (String f : Diplomacy.all()) {
            if (f.equals(US) || !Diplomacy.st.systems.containsKey(f) || !hears(f)) continue;
            for (Diplomacy.WorldGroup g : Diplomacy.groups(f)) {
                if (g.job().equals("dependants") || Diplomacy.held(g.job())) continue;
                double st = Abroad.standing(f, g.job(), US), h = here(p, interest(f, g.job()));
                if (h < STAND || st <= Reputation.HOSTILE) continue;
                double heads = g.job().equals("unskilled") ? g.heads() - slaves(f) : g.heads();
                come(p, f, g.job(), drawn(heads * wish(st, h - home(f, g.job()), law(f, LEAVING)) * draw.getAsDouble() / 12, r), "", coming, out);
            }
            if (robots(f) > 0 && cannot(p, f, new One(ROBOT, LIKES, true)) == null)
                come(p, f, ROBOT, drawn(robots(f) * wish(Abroad.standing(f, "people", US), here(p, ""), law(f, LEAVING)) / 12, r), "", coming, out);
            if (law(US, SLAVERY).equals(FORBIDDEN)) come(p, f, SLAVE, drawn(slaves(f) * RUN / 12, r), "run", CHOSEN, out);
        }
        for (Population.Group g : new ArrayList<>(p.groups)) {   // our own by the same rule: to whom they like best that takes people in
            if (!g.faction.isEmpty() || g.heads <= 0) continue;
            String to = "";
            double best = Double.NEGATIVE_INFINITY;
            for (String f : Diplomacy.all()) if (!f.equals(US) && !law(f, COMING).equals(CLOSED) && hears(f)) { double s = Diplomacy.standing(g, f, p.worldHours); if (s > best) { best = s; to = f; } }
            if (to.isEmpty()) continue;
            int n = Math.min(g.heads, drawn(g.heads * wish(best, -Society.loyalty(g, p.worldHours), law(US, LEAVING)) / 12, r));
            if (n > 0) { goes.accept(g, n); out.add("! " + n + " of " + g.name + " left us for " + name(to) + (law(US, LEAVING).equals(FREE) ? "" : ", against the law")); }
        }
        return out;
    }

    /** Heads of ours gone (the plugin renames the workers; a bare test only counts). */
    static java.util.function.ObjIntConsumer<Population.Group> goes = (g, n) -> g.heads -= n;

    private static void come(Population p, String f, String job, int n, String how, String coming, List<String> out) {
        if (n <= 0) return;
        Guest g = new Guest();
        g.faction = f; g.job = job; g.n = n; g.how = how; g.day = Diplomacy.day();
        if (coming.equals(OPEN) && how.isEmpty()) { out.add("! " + text(g) + " came to our open gate: " + arrive(p, f, job, n)); out.addAll(left(f, n, HANDS.contains(job) || job.equals(ROBOT), false)); return; }
        p.gate.add(g);
        out.add("! At our gate: " + text(g) + (how.equals("run") ? " run from their owners, free by our law" : " would join us") + " (the faction's page)");
    }

    static String text(Guest g) { return g.n + " of " + name(g.faction) + "'s " + g.job; }

    // ------------------------------------------------------------------ the slaves
    /** The slaves among a people: half of its unskilled where its law permits it. */
    static double slaves(String f) {
        if (!law(f, SLAVERY).equals(PERMITTED)) return 0;
        for (Diplomacy.WorldGroup g : Diplomacy.groups(f)) if (g.job().equals("unskilled")) return SLAVES * g.heads();
        return 0;
    }

    static int price() { return PRICE_DAYS * Talks.wageDay(); }

    static int leavePrice(String job) { return LEAVE_DAYS * Talks.wageDay() * (HANDS.contains(job) || job.equals(ROBOT) ? 2 : 1); }

    /**
     * Slaves of theirs made free by us (run to our land, taken out of a camp): their owner {@value #OWNER} a head, every other that keeps slaves and hears of it a little, those
     * who forbid it a little for us; the unskilled of every people that hears (`06c` §1).
     */
    static List<String> freed(String f, int n, String how) {
        List<String> out = new ArrayList<>();
        if (n <= 0) return out;
        out.add(Diplomacy.relate(US, f, Math.max(OWNER_MOST, OWNER * n), n + " of its slaves " + how, "the game"));
        int ill = 0, well = 0;
        for (String o : Diplomacy.hearers(US, f)) {
            String l = law(o, SLAVERY);
            if (l.equals(PERMITTED)) { Diplomacy.relate(US, o, Math.max(KEEPERS_MOST, KEEPERS * n), "heard: we freed " + name(f) + "'s slaves", "the game"); ill++; }
            else if (l.equals(FORBIDDEN)) { Diplomacy.relate(US, o, Math.min(FRIENDS_MOST, FRIENDS * n), "heard: we freed " + name(f) + "'s slaves", "the game"); well++; }
        }
        out.add(ill + " who keep slaves heard of it (" + Math.max(KEEPERS_MOST, KEEPERS * n) + "), " + well + " who forbid it (+" + Math.min(FRIENDS_MOST, FRIENDS * n) + ")");
        out.addAll(Abroad.classDeed(US, "unskilled", Math.min(20, 2 * n), "freed slaves"));
        double h = Diplomacy.heads(f);
        if (Diplomacy.st.heads.containsKey(f)) Diplomacy.st.heads.put(f, Math.max(0, h - n));
        Diplomacy.save();
        return out;
    }

    /** The camps of slave keepers we took: their slaves are ours to decide on. {@code fighters} fell or fled there. */
    static String camp(String f, double fighters) {
        Population p = pop();
        double all = Diplomacy.fighters(f), s = slaves(f);
        int n = all <= 0 || s <= 0 ? 0 : (int) Math.round(s * Math.min(1, fighters / all));
        if (p == null || n <= 0) return "";
        Guest g = new Guest();
        g.faction = f; g.job = SLAVE; g.how = "camp"; g.n = n; g.day = Diplomacy.day();
        p.gate.add(g);
        return n + " slaves were kept there: what becomes of them is on the faction's page";
    }

    /** The answer to one at the gate: taken in (slaves are freed by it; {@code paid}: their owner had his price), kept as slaves, or sent away. */
    static List<String> answer(Population p, Guest g, String what, boolean paid) {
        List<String> out = new ArrayList<>();
        if (!p.gate.remove(g)) { out.add("! they are gone"); return out; }
        boolean slaves = g.job.equals(SLAVE);
        switch (what) {
            case "in" -> {
                out.add("! " + text(g) + ": " + arrive(p, g.faction, g.job, g.n) + ".");
                if (!slaves) out.addAll(left(g.faction, g.n, HANDS.contains(g.job) || g.job.equals(ROBOT), paid));
                else if (!paid) out.addAll(freed(g.faction, g.n, g.how.equals("camp") ? "freed from its camp" : "run to our land and free here"));
            }
            case "free" -> { out.add(text(g) + " go where they like, free."); if (!paid) out.addAll(freed(g.faction, g.n, "freed by us")); }
            case "keep" -> {
                for (int k = 0; k < g.n; k++) { Population.Person c = Captives.take(p, "Slave", "", null, 15, 15, "", p.worldHours); c.slave = true; c.activity = "Idling"; c.state = "a slave"; }
                out.add(g.n + " of them are your slaves now.");
                for (String o : Diplomacy.hearers(US, g.faction)) if (law(o, SLAVERY).equals(FORBIDDEN)) Diplomacy.relate(US, o, -Math.min(FRIENDS_MOST, 2 * g.n), "heard: we keep slaves", "the game");
            }
            default -> {
                out.add(text(g) + (slaves ? " are left to their owners." : " are sent away."));
                if (slaves && g.how.equals("run")) out.add(Diplomacy.relate(US, g.faction, Math.min(FRIENDS_MOST, 2 * g.n), "sent its slaves back", "the game"));
            }
        }
        return out;
    }

    /** Who buys a slave of us: the nearest within two days' march that trades with us and does not forbid it; null nobody. */
    static String buyer() {
        String best = null;
        double at = TOLD_KM;
        for (String f : Diplomacy.all()) {
            if (f.equals(US) || law(f, SLAVERY).equals(FORBIDDEN) || !Reputation.trades(Reputation.bandOf(f))) continue;
            double km = Diplomacy.km(US, f);
            if (!Double.isNaN(km) && km <= at) { at = km; best = f; }
        }
        return best;
    }

    static String sold(Player p, String to) {
        Casino.giveRounds(p, price());
        for (String o : Diplomacy.hearers(US, to)) if (law(o, SLAVERY).equals(FORBIDDEN)) Diplomacy.relate(US, o, -2, "heard: we sold a man as a slave", "the game");
        return "to " + name(to) + " for " + Barter.money(price());
    }

    /** What a law's choice does, on the leader's page. */
    static String hint(String law, String s) {
        return switch (law + "/" + s) {
            case "leaving/free" -> "who has had enough goes; a group that leans to others may leave";
            case "leaving/by leave" -> "half as many go, a group must ask; every group -2";
            case "leaving/forbidden" -> "a quarter as many run, no group leaves in peace; every group -5";
            case "newcomers/chosen" -> "each waits at the gate for the leader's word";
            case "newcomers/open" -> "everybody who comes is one of us at once; workers -5, traders +5";
            case "newcomers/closed" -> "nobody is taken in, nobody can be recruited; guards +5, traders -5";
            case "slavery/forbidden" -> "whoever enters is free: slaves run to you, their owners take it ill";
            case "slavery/outside trade only" -> "none at home, captives may be sold abroad; the faithful -5, traders +5";
            case "slavery/permitted" -> "captives may be put to work, slaves bought; the faithful -10, families and workers -5, traders +5; thinking robots stay away";
            default -> "";
        };
    }

    // ------------------------------------------------------------------ the pages
    private static void tell(FalloutakPlugin pl, Player p, List<String> l) { for (String s : l) if (!s.isEmpty()) { say(p, s); tellGm("joining: " + s); } pl.roster.save(); }

    /** On the road: one of a people met in peace, once a meeting. */
    static void road(FalloutakPlugin pl, Player p, Travel.Met m, List<Ui.Btn> b) {
        if (m.hostile() || !m.e.kind().people() || !Talks.talks(m)) return;
        Dears.button(pl, p, m.e.kind().key(), "", y -> Travel.menu(pl, y), b);   // 257: whoever speaks for them is somebody
        if (m.asked) return;
        b.add(btn("Ask whether one of them would join you", "he must like you, bear your government and laws, and be talked round (Rhetorics); some peoples forbid leaving",
                x -> ask(pl, x, m.e.kind().key(), Math.max(1, m.e.count()), seed(m), y -> Travel.menu(pl, y), () -> m.asked = true)));
    }

    private static long seed(Travel.Met m) { if (m.seed == 0) m.seed = 1 + dice.nextInt(Integer.MAX_VALUE - 1); return m.seed; }

    /** Whose a town is: a people's own seat, else whose patrols hold it, else the villages'. */
    static String whose(String town) {
        String seat = Diplomacy.seated(town);
        if (seat != null) return seat;
        String power = Warehouses.lawAt(town);
        return power == null ? Music.faction(town) : Diplomacy.st.systems.containsKey("patrol:" + power) ? "patrol:" + power : power;
    }

    /** In a town: an evening's talk, once a month a town. */
    static void town(FalloutakPlugin pl, Player p, String town, List<Ui.Btn> b) {
        String f = whose(town);
        Dears.button(pl, p, f, town, y -> Travel.menu(pl, y), b);
        int month = Math.floorDiv(Diplomacy.day(), Diplomacy.DAYS_A_MONTH);
        if (Diplomacy.st.asked.getOrDefault(town, Integer.MIN_VALUE) == month || !Reputation.trades(Reputation.bandOf(f))) return;
        b.add(btn("Ask round " + town + " who would move to you", "an evening among its people (" + name(f) + "), once a month: one who likes you, can live under your rule, and is talked round",
                x -> ask(pl, x, f, TALKED_TO, WorldMap.mix(town.hashCode(), month, 7), y -> Travel.menu(pl, y), () -> { Diplomacy.st.asked.put(town, month); Diplomacy.save(); })));
    }

    /** The one who likes us best of those met: what he says, what stands against it, the words; a letter of leave bought; a slave bought. */
    static void ask(FalloutakPlugin pl, Player p, String f, int people, long seed, Consumer<Player> back, Runnable done) {
        Population pop = pl.roster.pop;
        Character c = pl.character(p);
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        One o = met(f, people, Standing.own(c, f, false), seed).get(0);
        lines.add(line(name(f) + ": " + lawsText(f) + ". Yours: " + lawsText(US) + ".", NamedTextColor.GRAY));
        String no = cannot(pop, f, o), law = law(f, LEAVING);
        String who = o.robot() ? "a thinking robot" : "one of the " + o.job();
        lines.add(line("The one of them who likes you best is " + who + " (" + Diplomacy.sign(o.liking()) + ").", NamedTextColor.GOLD));
        if (no != null) lines.add(line("He will not come: " + no + ".", NamedTextColor.RED));
        else {
            int word = word(c, f);
            lines.add(line("Rhetorics " + Math.round(need(pop, f, o, false)) + " talks him round (yours " + word + "): 50, half of how he has it there (" + Diplomacy.sign(home(f, o.job())) + ") against here ("
                    + Diplomacy.sign(here(pop, interest(f, o.job()))) + "), less how he likes you" + (HANDS.contains(o.job()) ? ", +10 his trade" : "")
                    + (law.equals(FORBIDDEN) ? ", +20 his people forbid it" : law.equals(BY_LEAVE) ? ", +10 without his leader's leave" : "") + ".", NamedTextColor.WHITE));
            Bribe.button(pl, p, "join:" + f, "him", lines, b, x -> ask(pl, x, f, people, seed, back, done));
            int cost = law.equals(FORBIDDEN) ? HANDS.contains(o.job()) || o.robot() ? AGAINST_HAND : AGAINST : law.equals(BY_LEAVE) ? HANDS.contains(o.job()) || o.robot() ? UNASKED_HAND : UNASKED : 0;
            b.add(btn("Talk him into coming with you", (cost == 0 ? "his people let him go" : "his people " + (law.equals(FORBIDDEN) ? "forbid it" : "want to be asked") + ": " + cost + " with them")
                    + "; once a twentieth of them has come to you within a year, " + STEP_COST + " more", x -> talk(pl, x, f, o, false, back, done)));
            if (law.equals(BY_LEAVE)) {
                int price = leavePrice(o.job());
                if (Casino.roundsWorth(p) >= price) b.add(btn("Buy his letter of leave (" + Barter.money(price) + ")", "a month of his wage to their leader: nobody holds it against you, and he comes more easily",
                        x -> { if (Casino.takeRounds(x, price)) talk(pl, x, f, o, true, back, done); else say(x, "! you have too few rounds"); }));
                else lines.add(line("His letter of leave costs " + Barter.money(price) + ": you carry " + Barter.money(Casino.roundsWorth(p)) + ".", NamedTextColor.DARK_GRAY));
            }
        }
        if (!law(f, SLAVERY).equals(FORBIDDEN)) slave(pl, p, f, lines, b, back, done);
        Menus.menu(p, "Would one of them join you?", lines, b, back);
    }

    static int word(Character c, String f) { return (int) Math.round(c.skill("Rhetorics")) + Achievements.recruitBonus(c) + Bribe.held(c, "join:" + f) + Music.with(c, f); }

    private static void talk(FalloutakPlugin pl, Player p, String f, One o, boolean leave, Consumer<Player> back, Runnable done) {
        Character c = pl.character(p);
        double need = need(pl.roster.pop, f, o, leave);
        int word = word(c, f);
        Bribe.spend(c, "join:" + f);
        done.run();
        List<String> r = Feats.by(c, () -> persuade(pl.roster.pop, f, o, word, leave, pl.rnd));
        tell(pl, p, r);
        if (r.get(0).startsWith("! One of")) say(p, pl.roster.award(p, Math.round(need), "one of " + name(f) + " talked into joining (Rhetorics, difficulty " + Math.round(need) + ")"));
        back.accept(p);
    }

    /** One of their slaves bought: free the moment he enters a land that forbids it, a slave where ours permits it. */
    private static void slave(FalloutakPlugin pl, Player p, String f, List<Component> lines, List<Ui.Btn> b, Consumer<Player> back, Runnable done) {
        int price = price();
        String ours = law(US, SLAVERY);
        lines.add(line("Slaves are goods here, and leave only bought: " + Barter.money(price) + " each. " + (ours.equals(FORBIDDEN) ? "In your land he is free." : ours.equals(PERMITTED) ? "Your law lets you keep him." : "Your law lets nobody bring one home."),
                ours.equals(TRADE) ? NamedTextColor.DARK_GRAY : NamedTextColor.GRAY));
        if (ours.equals(TRADE)) return;
        if (Casino.roundsWorth(p) < price) { lines.add(line("You carry " + Barter.money(Casino.roundsWorth(p)) + ": too few to buy one.", NamedTextColor.DARK_GRAY)); return; }
        b.add(btn(ours.equals(FORBIDDEN) ? "Buy a slave's freedom" : "Buy a slave", Barter.money(price) + ": " + (ours.equals(FORBIDDEN) ? "free on your ground, he joins your people" : "guarded and put to work at home"), x -> {
            if (!Casino.takeRounds(x, price)) { say(x, "! you have too few rounds"); return; }
            done.run();
            Guest g = new Guest();
            g.faction = f; g.job = SLAVE; g.how = "bought"; g.day = Diplomacy.day();
            pl.roster.pop.gate.add(g);
            tell(pl, x, answer(pl.roster.pop, g, ours.equals(FORBIDDEN) ? "in" : "keep", true));
            back.accept(x);
        }));
    }

    /** The gate: who asks to be let in; the leader or the GM answers. */
    static void gate(FalloutakPlugin pl, Player p) {
        Population pop = pl.roster.pop;
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        boolean rules = Menus.rules(p);
        lines.add(line("Your laws: " + lawsText(US) + ".", NamedTextColor.GRAY));
        if (pop.gate.isEmpty()) lines.add(line("Nobody waits at the gate.", NamedTextColor.GRAY));
        if (!rules) lines.add(line("Who comes in is the leader's word.", NamedTextColor.GRAY));
        for (Guest g : pop.gate) {
            boolean slaves = g.job.equals(SLAVE);
            String law = law(g.faction, LEAVING);
            lines.add(line(text(g) + (slaves ? g.how.equals("run") ? ": run from their owners" : ": in the camp you took" : ": would join you; their people's law on leaving: " + law) + " (since day " + g.day + ")", NamedTextColor.GOLD));
            if (rules) b.add(btn(text(g), "take them in, or not", x -> guest(pl, x, g)));
        }
        Menus.menu(p, "At the gate", lines, b, Menus::faction);
    }

    static void guest(FalloutakPlugin pl, Player p, Guest g) {
        Population pop = pl.roster.pop;
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        boolean slaves = g.job.equals(SLAVE), hand = HANDS.contains(g.job) || g.job.equals(ROBOT);
        String law = law(g.faction, LEAVING), ours = law(US, SLAVERY);
        int each = slaves ? OWNER : law.equals(FORBIDDEN) ? hand ? AGAINST_HAND : AGAINST : law.equals(BY_LEAVE) ? hand ? UNASKED_HAND : UNASKED : 0;
        lines.add(line(text(g) + ". " + name(g.faction) + ": " + lawsText(g.faction) + ".", NamedTextColor.GOLD));
        lines.add(line(slaves ? "Taken in, they are free, and their owner counts it as theft: " + each + " a head with him (at most " + OWNER_MOST + "), " + KEEPERS + " a head with every other that keeps slaves, +" + FRIENDS + " with those who forbid it."
                : each == 0 ? "Their people let them go." : "Their people " + (law.equals(FORBIDDEN) ? "forbid it" : "want to be asked") + ": " + each + " a head with them.", NamedTextColor.WHITE));
        if (!slaves || !ours.equals(PERMITTED) || g.how.equals("camp")) b.add(btn("Take them in", slaves ? "free, among your people" : "a group of their own", x -> act(pl, x, g, "in", false)));
        int price = slaves ? price() * g.n : leavePrice(g.job) * g.n;
        if ((slaves && g.how.equals("run") || !slaves && law.equals(BY_LEAVE))) {
            if (Casino.roundsWorth(p) >= price) b.add(btn("Take them in and pay " + name(g.faction) + " (" + Barter.money(price) + ")", slaves ? "their price: nobody has been robbed" : "their letters of leave", x -> {
                if (Casino.takeRounds(x, price)) act(pl, x, g, "in", true); else say(x, "! you have too few rounds");
            }));
            else lines.add(line((slaves ? "Their price is " : "Their letters of leave cost ") + Barter.money(price) + ": you carry " + Barter.money(Casino.roundsWorth(p)) + ".", NamedTextColor.DARK_GRAY));
        }
        if (slaves && g.how.equals("camp")) {
            b.add(btn("Set them free to go", "they go where they like", x -> act(pl, x, g, "free", false)));
            if (ours.equals(PERMITTED)) b.add(btn("Keep them as slaves", "guarded and put to work; those who forbid slavery hear of it", x -> act(pl, x, g, "keep", false)));
            else lines.add(line("Keep them as slaves: your law does not permit it.", NamedTextColor.DARK_GRAY));
        }
        if (slaves && ours.equals(FORBIDDEN)) lines.add(line("Send them back: your law makes whoever enters free.", NamedTextColor.DARK_GRAY));
        else if (!g.how.equals("camp")) b.add(btn(slaves ? "Send them back" : "Send them away", slaves ? "their owner thanks you" : "no hard feelings", x -> act(pl, x, g, "away", false)));
        Menus.menu(p, "At the gate: " + g.n + " " + g.job, lines, b, x -> gate(pl, x));
    }

    private static void act(FalloutakPlugin pl, Player p, Guest g, String what, boolean paid) { tell(pl, p, answer(pl.roster.pop, g, what, paid)); gate(pl, p); }
}
