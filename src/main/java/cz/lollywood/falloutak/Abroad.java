package cz.lollywood.falloutak;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.Supplier;

import static cz.lollywood.falloutak.Diplomacy.US;
import static cz.lollywood.falloutak.Diplomacy.name;

/**
 * THE SOCIETY'S STAGE 6b (Lore `06d` §4; the 170th: *"we should have a system for other factions. I can resolve player faction, but
 * resolving every existing faction in game would be tedious."*): the world's factions inside, on their groups (a row a job,
 * {@link Diplomacy#groups}):
 * <ul>
 *   <li>each group's <b>loyalty</b> to its leader and its <b>standing</b> with others as dated lines (`06b` §3's, base 0);</li>
 *   <li>a group at {@value #PLOT} or less <b>plots</b>; at a third of the faction's clout the plot rises: <b>the coup</b> by the plot's
 *   clout (and its backing) against the loyal groups', as ours (`06b` §7);</li>
 *   <li><b>a scheme of ours against it</b> (murder its leader, incite or sway a group, back its plot, stage a coup) resolved on them;
 *   sabotage, theft and one's own stay the GM's;</li>
 *   <li><b>a group won over to us</b> (`06c` §5): its standing with us 50 over its loyalty, then our speaker's Rhetorics against 50 + its
 *   loyalty ÷ 5 (the captives' rule);</li>
 *   <li><b>a deed to a class</b> (`06c` §1, 217): that job's groups in every faction that hears get a line at half;</li>
 *   <li><b>THE SHADOW FACTIONS</b> (TODO 53, Marek 11-29: *"some "shadow faction" from common groups across multiple factions, like workers, farmers, fighters, researchers, traders etc. ... The reputation would
 *   usually average between the shadow and real one, except when the group in faction has low loayality to the faction compared to high reputation to the external faction - then they just like you more and may
 *   defect or you may do coup"*): what the farmers of the world think of us ({@link #shadow}: what those who hear of us think by their factions, and what we did to farmers anywhere), half of what any farmers do.</li>
 * </ul>
 * Every number as ours in `06b` or [m]; the state in {@link Diplomacy.State}.
 */
final class Abroad {
    private Abroad() {}

    static final double PLOT = -30, THIRD = 1 / 3.0, SWAY = 20, LINE_DAYS = 90, TURMOIL = -10, TURMOIL_DAYS = 30, HEIRLESS = -30,
            FORCE = -20, FORCE_DAYS = 365, NEW_REGIME = 10, BACKER = 30, TAKEN_REP = -20, LEAN = 50, WIN = 50, FALLEN = 0.1;
    /** The 180th (*"after leader is removed, if strongman - the reputation and loyalty changes with temp. bonuses should get mitigated
     *  slightly (the source is removed), the same should happen after coup"*): the passing lines his rule left keep three quarters [m, EXAMPLE]. */
    static final double SOFTEN = 0.75;
    static final String LEADER = "its leader";
    /** Which of our groups' interests a job's deed reaches [m]. */
    static final Map<String, String> JOB_INTEREST = new TreeMap<>(Map.ofEntries(Map.entry("farmers", "food"), Map.entry("gatherers", "food"),
            Map.entry("hunters", "food"), Map.entry("fighters", "safety"), Map.entry("traders", "trade"), Map.entry("scavengers", "trade"),
            Map.entry("researchers", "research"), Map.entry("teachers", "families"), Map.entry("healers", "families"),
            Map.entry("crafters", "hours"), Map.entry("builders", "hours"), Map.entry("unskilled", "hours")));

    /** A plot inside a world faction: its groups (jobs), a backer's share of the clout. */
    static final class WorldPlot { String faction = "", backer = ""; List<String> jobs = new ArrayList<>(); double backing; boolean backed; }   // backer "" is us: {@code backed} says there is one

    /** A world group leaning to us, its heads and loyalty when it leaned. */
    static final class Lean { String faction = "", job = ""; double heads, loyalty; }

    /** The plugin's: our population (our groups for a class's deed). */
    static Supplier<Population> population = () -> null;
    static Function<Population.Group, String> ourInterest = g -> g.interest;

    static double now() { return Diplomacy.day() * 24.0; }

    static String key(String f, String job) { return f + "|" + job; }

    static List<Society.Line> loyaltyLines(String f, String job) { return Diplomacy.st.wloyal.computeIfAbsent(key(f, job), k -> new ArrayList<>()); }

    static List<Society.Line> towardLines(String f, String job, String to) {
        return Diplomacy.st.wtoward.computeIfAbsent(key(f, job), k -> new TreeMap<>()).computeIfAbsent(to, k -> new ArrayList<>());
    }

    /** A world group's loyalty to its leader: its lines (base 0). */
    static double loyalty(String f, String job) { return Society.sum(Diplomacy.st.wloyal.getOrDefault(key(f, job), List.of()), now()); }

    /** A world group's standing with a faction: its faction's reputation with it + its own lines; with us the mean of that and its trade's ({@link #shadow}), but one that owes its own leader little
     *  against what it hears of us ({@value #LEAN} over its loyalty) goes by the better of the two. */
    static double standing(String f, String job, String to) {
        Map<String, List<Society.Line>> m = Diplomacy.st.wtoward.get(key(f, job));
        double v = Diplomacy.view(f, to), lines = m == null ? 0 : Society.sum(m.getOrDefault(to, List.of()), now());
        if (!to.equals(US) || !JOB_INTEREST.containsKey(job)) return v + lines;
        double s = shadow(job), best = Math.max(v, s);
        return (best - loyalty(f, job) >= LEAN ? best : (v + s) / 2) + lines;
    }

    // ------------------------------------------------------------------ the shadow factions (TODO 53)
    private static Diplomacy.State heardIn;
    private static int heardOn = Integer.MIN_VALUE;
    private static List<String> heard = List.of();

    /** Who hears of us at all, once a day ({@link Diplomacy#hearers}). */
    private static List<String> heard() {
        if (heardIn != Diplomacy.st || heardOn != Diplomacy.day()) { heardIn = Diplomacy.st; heardOn = Diplomacy.day(); heard = Diplomacy.hearers(US, US); }
        return heard;
    }

    /** What everybody of a trade thinks of us, wherever they live: the mean of their factions' numbers by their heads there, among those who hear of us, and our deeds to them. */
    static double shadow(String job) {
        double n = 0, s = 0;
        for (String f : heard()) {
            Diplomacy.WorldGroup g = f.equals(US) || !Diplomacy.st.systems.containsKey(f) ? null : group(f, job);
            if (g == null || !(g.heads() > 0)) continue;
            n += g.heads();
            s += g.heads() * Diplomacy.view(f, US);
        }
        return Society.clamp((n <= 0 ? 0 : s / n) + Diplomacy.st.classes.getOrDefault(job, 0), -100, 100);
    }

    /** A deed of ours to a trade: remembered by all of it, a line in the ledger. */
    static String shadowDeed(String job, int delta, String why, String by) {
        if (delta == 0) return "";
        int v = (int) Society.clamp(Diplomacy.st.classes.getOrDefault(job, 0) + delta, -100, 100);
        Diplomacy.st.classes.put(job, v);
        Reputation.ledger.add(new Reputation.Deed(Diplomacy.day(), CLASS + job, delta, why, by));
        Reputation.save();
        Diplomacy.save();
        return "The " + job + ", wherever they live: " + Diplomacy.sign(delta) + " (" + why + ")";
    }

    static final String CLASS = "class:";

    /** The trades that have heard something of us, for the players' page. */
    static List<String> shadows() {
        List<String> l = new ArrayList<>();
        for (String j : JOB_INTEREST.keySet()) { long v = Math.round(shadow(j)); if (v != 0) l.add(j + " " + Diplomacy.sign(v)); }
        return l;
    }

    static Diplomacy.WorldGroup group(String f, String job) {
        for (Diplomacy.WorldGroup g : Diplomacy.groups(f)) if (g.job().equals(job)) return g;
        return null;
    }

    static double clout(Diplomacy.WorldGroup g) { return g.heads() * Math.sqrt(Math.max(1, g.level())) * (g.armed() ? 2 : 1); }

    static WorldPlot plot(String f) { for (WorldPlot p : Diplomacy.st.wplots) if (p.faction.equals(f)) return p; return null; }

    static WorldPlot plotFor(String f) {
        WorldPlot p = plot(f);
        if (p == null) { p = new WorldPlot(); p.faction = f; Diplomacy.st.wplots.add(p); }
        return p;
    }

    /** The plot's share of the faction's clout: its groups' and its backing. */
    static double share(WorldPlot p) {
        double all = 0, in = 0;
        for (Diplomacy.WorldGroup g : Diplomacy.groups(p.faction)) { if (Diplomacy.held(g.job())) continue; double c = clout(g); all += c; if (p.jobs.contains(g.job())) in += c; }
        if (p.faction.equals(Raids.of())) {   // the 265th: our groups live there and weigh as its own do, behind a plot we back
            double c = Raids.clout(Menus.pl), ours = c >= 1 ? 0 : all * c / (1 - c);
            all += ours;
            if (p.backed) in += ours;
        }
        return (all <= 0 ? 0 : in / all) + p.backing;
    }

    // ------------------------------------------------------------------ the month
    /** Each month: the lines run out; a group at −30 or less joins its faction's plot; a plot at a third of the clout rises; a group whose
     *  standing with us is 50 over its loyalty leans to us (told, once). */
    static List<String> month(Random rnd) {
        List<String> out = new ArrayList<>();
        double now = now();
        for (List<Society.Line> l : Diplomacy.st.wloyal.values()) Society.expire(l, now);
        for (Map<String, List<Society.Line>> m : Diplomacy.st.wtoward.values()) for (List<Society.Line> l : m.values()) Society.expire(l, now);
        for (String f : Diplomacy.all()) {
            if (f.equals(US) || !Diplomacy.st.systems.containsKey(f)) continue;
            politics(f);   // 221: its government and laws on its groups' loyalty
            for (Diplomacy.WorldGroup g : Diplomacy.groups(f)) {
                if (g.job().equals("dependants")) continue;
                double l = loyalty(f, g.job());
                if (l <= PLOT && !Diplomacy.held(g.job())) { WorldPlot p = plotFor(f); if (!p.jobs.contains(g.job())) { p.jobs.add(g.job()); out.add(name(f) + "'s " + g.job() + " plot against its leader (loyalty " + Math.round(l) + ")"); } }
                boolean leaning = false;
                for (Lean x : Diplomacy.st.wleans) if (x.faction.equals(f) && x.job.equals(g.job())) leaning = true;
                if (!leaning && standing(f, g.job(), US) - l >= LEAN) {
                    Lean x = new Lean(); x.faction = f; x.job = g.job(); x.heads = g.heads(); x.loyalty = l;
                    Diplomacy.st.wleans.add(x);
                    out.add("! " + name(f) + "'s " + g.job() + " (" + Math.round(g.heads()) + ") would join us: win them over on the Diplomacy page");
                }
            }
            WorldPlot p = plot(f);
            if (p != null && share(p) >= THIRD) out.addAll(coup(p, rnd));
        }
        Diplomacy.save();
        return out;
    }

    /** A world faction's coup (`06b` §7, as ours): the plot's clout and backing against the loyal groups'. Won: a new leader, the
     *  plotters +10 a year, its backer +30 with the new rule; lost: a tenth of the plotters fall, the rest forced (−20 a year). */
    static List<String> coup(WorldPlot p, Random rnd) {
        List<String> out = new ArrayList<>();
        Diplomacy.st.wplots.remove(p);
        double s = Society.clamp(share(p), 0, 1);
        String f = p.faction;
        boolean won = rnd.nextDouble() < s;
        String gone = won ? leaderGone(f, population.get(), now()) : null;   // the 180th: the old rule's passing lines soften first
        if (won) for (var e : Diplomacy.st.wloyal.entrySet())   // the grievance against the old regime (06d's start: Rožná's gone appointer) ends with it
            if (e.getKey().startsWith(f + "|")) e.getValue().removeIf(l -> l.live() && l.key.equals("regime"));
        for (String job : p.jobs) {
            if (won) Society.add(loyaltyLines(f, job), "", "their own new leader", NEW_REGIME, FORCE_DAYS, now());
            else Society.add(loyaltyLines(f, job), "", "a coup crushed", FORCE, FORCE_DAYS, now());
        }
        if (won) {
            out.add("! A COUP in " + name(f) + ": " + String.join(", ", p.jobs) + " won (" + Math.round(100 * s) + " %): a new leader (the GM names him)"
                    + (!p.backed ? "" : ", backed by " + name(p.backer)));
            out.add(gone);
            if (p.backed) out.add(Diplomacy.relate(p.backer, f, (int) BACKER, "backed the coup that won", "the game"));
        } else {
            Double h = Diplomacy.st.heads.get(f);
            double lost = 0;
            for (String job : p.jobs) { Diplomacy.WorldGroup g = group(f, job); if (g != null) lost += g.heads() * FALLEN; }
            if (h != null) Diplomacy.st.heads.put(f, Math.max(0, h - lost));
            out.add("! A coup in " + name(f) + " was crushed (" + Math.round(100 * s) + " %): " + Math.round(lost) + " of the plotters fell"
                    + (!p.backed ? "" : "; " + name(p.backer) + "'s backing known: " + Diplomacy.relate(p.backer, f, -(int) BACKER, "backed a coup that failed", "the game")));
        }
        Diplomacy.save();
        return out;
    }

    // ------------------------------------------------------------------ 221: the world's laws act (the 181st)
    /**
     * 221 (the 181st: *"should not this affect only group loyality (and only if they actually do not like the faith and government)? I
     * would expect that people in theocracies are to some extend all religious"*): a world faction's government and laws on its groups'
     * loyalty as ours (`06b` §5-§6: each group's interest for or against; {@link Society#governmentLine}, {@link Society#lawsFavour}),
     * a live line each; in a theocracy or a one-faith faction every group holds the faith besides its job's interest. Its leader's and
     * the offices' lines are left out (their holders unknown); a held group is not asked.
     */
    static void politics(String f) {
        Diplomacy.FactionSystem sy = Diplomacy.st.systems.get(f);
        if (sy == null) return;
        Population tp = new Population();
        tp.government = sy.government;
        for (var e : sy.laws.entrySet()) if (Society.LAWS.containsKey(e.getKey())) tp.laws.put(e.getKey(), e.getValue());
        List<Diplomacy.WorldGroup> gs = Diplomacy.groups(f);
        double all = 0;
        for (Diplomacy.WorldGroup g : gs) if (!Diplomacy.held(g.job())) all += clout(g);
        for (Diplomacy.WorldGroup g : gs) {
            if (Diplomacy.held(g.job())) continue;
            String interest = interests(sy, g.job());
            List<Society.Line> l = loyaltyLines(f, g.job());
            Society.live(l, "government", "the " + sy.government, Society.governmentLine(tp, interest, all <= 0 ? 0 : clout(g) / all));
            Society.live(l, "laws", "its laws for or against its " + (interest.isEmpty() ? "people" : interest), Society.lawsFavour(tp, g.job(), interest, false, false));
        }
    }

    /** A world group's interests: its job's (`JOB_INTEREST`), and the faith in a theocracy or under one faith (the 181st). */
    static String interests(Diplomacy.FactionSystem sy, String job) {
        String i = JOB_INTEREST.getOrDefault(job, "");
        boolean faithful = sy.government.equals("theocracy") || "one faith".equals(sy.laws.get("faith"));
        return !faithful ? i : i.isEmpty() ? "faith" : i + ",faith";
    }

    // ------------------------------------------------------------------ a leader gone (the 180th)
    /** Its leader dies (murdered, or the GM's word): a successor by its government (the GM names him), its groups −10 for a month; a
     *  strongman's or a prince's (06b §5: his rule rides on his person) also softens the passing lines he left, and with no named heir
     *  every subject of his −30. */
    static List<String> leaderDies(String f, String how) {
        List<String> out = new ArrayList<>();
        Diplomacy.FactionSystem sy = Diplomacy.st.systems.get(f);
        String gov = sy == null ? "" : sy.government;
        boolean personal = gov.equals("strongman") || gov.equals("prince");
        if (personal) out.add(leaderGone(f, population.get(), now()));
        double t = now();
        for (Diplomacy.WorldGroup g : Diplomacy.groups(f)) Society.add(loyaltyLines(f, g.job()), "turmoil", "its leader " + how, TURMOIL, TURMOIL_DAYS, t);
        out.add(0, "! " + name(f) + "'s leader is " + how + ": a successor by its " + (gov.isEmpty() ? "rule" : gov) + " (the GM names him); its groups " + (int) TURMOIL + " for a month");
        if (personal)   // 06b §5: no named heir, a realm of mixed loyalties falls apart
            for (Diplomacy.Subject x : Diplomacy.st.subjects) if (x.overlord.equals(f)) out.add(Diplomacy.relate(x.subject, f, (int) HEIRLESS, "its strongman gone, no heir", "the game"));
        Diplomacy.save();
        return out;
    }

    /**
     * The 180th: a faction's leader gone (a strongman's or a prince's death, any coup won; ours too): the passing (dated) lines his rule
     * left keep {@link #SOFTEN} of their value: its groups' loyalty, every group's standing toward it (the world's and ours), and the
     * danger every faction sees in it (its fading part of the reputation). The deeds' ledger stays: it is the faction's history.
     * {@code pop} our population (null: only the world's lines); {@code now} the world hour.
     */
    static String leaderGone(String f, Population pop, double now) {
        int n = 0;
        if (f.equals(US) && pop != null && Society.personal(pop.government)) Realm.heirless((int) HEIRLESS);   // 06b §5: the state's members as his vassals
        if (f.equals(US)) { if (pop != null) for (Population.Group g : pop.groups) if (g.faction.isEmpty()) n += Society.soften(g.loyaltyLines, now, SOFTEN); }
        else for (var e : Diplomacy.st.wloyal.entrySet()) if (e.getKey().startsWith(f + "|")) n += Society.soften(e.getValue(), now, SOFTEN);
        for (Map<String, List<Society.Line>> m : Diplomacy.st.wtoward.values()) { List<Society.Line> l = m.get(f); if (l != null) n += Society.soften(l, now, SOFTEN); }
        if (pop != null) for (Population.Group g : pop.groups) { List<Society.Line> l = g.toward.get(f); if (l != null) n += Society.soften(l, now, SOFTEN); }
        int seen = 0;
        String pre = f + ">";
        for (var e : Diplomacy.st.danger.entrySet()) if (e.getKey().startsWith(pre)) { e.setValue(e.getValue() * SOFTEN); seen++; }
        Diplomacy.save();
        return name(f) + "'s leader gone: " + n + " passing line" + (n == 1 ? "" : "s") + " of loyalty and standing and the danger " + seen
                + " faction" + (seen == 1 ? "" : "s") + " see in it keep " + Math.round(SOFTEN * 100) + " % (the source is removed)";
    }

    // ------------------------------------------------------------------ our schemes on them
    /** A scheme of ours this stage resolves: murder, incite, sway, back or stage a coup in a faction with a system. */
    static boolean handles(Society.Scheme s) {
        return !s.against.isEmpty() && Diplomacy.st.systems.containsKey(s.against) && List.of("murder", "incite", "sway", "back", "coup").contains(s.kind);
    }

    /** The targets of a scheme in another faction: its leader, its groups, its plot. */
    static List<String> targets(String f, String kind) {
        List<String> t = new ArrayList<>();
        if (kind.equals("murder")) t.add(LEADER);
        else if (kind.equals("back")) { if (plot(f) != null) t.add("its plot"); }
        else for (Diplomacy.WorldGroup g : Diplomacy.groups(f)) if (!g.job().equals("dependants")) t.add(g.job());
        return t;
    }

    /** A scheme of ours (or of a side's) succeeds in another faction; {@code fighters}' force for a backing at {@code level}. */
    static List<String> succeed(Society.Scheme s) {
        List<String> out = new ArrayList<>();
        String f = s.against, side = s.side.isEmpty() ? US : s.side;
        double t = now();
        switch (s.kind) {
            case "murder" -> out.addAll(leaderDies(f, "murdered (" + Society.who(s) + ")"));
            case "incite" -> { Society.add(loyaltyLines(f, s.target), "", "incited by " + Society.who(s), -SWAY, LINE_DAYS, t); out.add(name(f) + "'s " + s.target + " are incited against its leader (−20 for 3 months)"); }
            case "sway" -> { Society.add(towardLines(f, s.target, side), "", "swayed by " + name(side) + "'s agents", SWAY, LINE_DAYS, t); out.add(name(f) + "'s " + s.target + " warm to " + name(side) + " (+20 for 3 months)"); }
            case "back" -> {
                WorldPlot p = plot(f);
                if (p == null) { out.add(name(f) + " has no plot to back now"); break; }
                double all = 0;
                for (Diplomacy.WorldGroup g : Diplomacy.groups(f)) all += clout(g);
                double force = 2.0 * s.fighters * Math.sqrt(Math.max(1, s.level));
                p.backing += force / Math.max(1e-9, force + all);
                p.backer = side;
                p.backed = true;
                out.add("! " + name(side) + " backs the plot in " + name(f) + " with " + s.fighters + " fighters (+" + Math.round(100 * force / (force + all)) + " % of its clout)");
            }
            case "coup" -> {
                WorldPlot p = plotFor(f);
                if (!p.jobs.contains(s.target)) p.jobs.add(s.target);
                if (!p.backed && !side.equals(f)) { p.backer = side; p.backed = true; }
                out.add("! A staged coup in " + name(f) + ": its " + s.target + " rise now");
                out.addAll(coup(p, new Random()));
            }
            default -> { }
        }
        Diplomacy.save();
        return out;
    }

    // ------------------------------------------------------------------ a world group won over, a deed to a class
    /** The need to win a leaning group over: 50 + its loyalty ÷ 5 (the captives' rule). */
    static double need(Lean x) { return WIN + x.loyalty / 5; }

    /** Our speaker wins the group over (a check, a roll only below the need): it joins us as a group of ours with its heads and their
     *  work's XP; its faction loses them, −20 with us and the danger of a place taken by their share. */
    static List<String> winOver(Lean x, double rhetorics, Random rnd) {
        List<String> out = new ArrayList<>();
        Diplomacy.st.wleans.remove(x);
        double ch = Rules.criticalChance(rhetorics, need(x));
        if (!(Rules.sure(ch) || rnd.nextDouble() * 100 < ch || Feats.breaks(Feats.hand))) {
            out.add(name(x.faction) + "'s " + x.job + " are not won over (Rhetorics " + Math.round(rhetorics) + " against " + Math.round(need(x)) + ")");
            Diplomacy.save();
            return out;
        }
        Population pop = population.get();
        int n = (int) Math.round(x.heads);
        if (pop != null && n > 0) {
            Population.Group g = pop.groupOrNew(name(x.faction) + "'s " + x.job);
            g.heads += n;
            Venereal.arrivals.accept(g, n);   // the 187th: with what their town has
            g.xp += n * Diplomacy.workedXp(x.faction);
        }
        double h = Diplomacy.heads(x.faction);
        out.add("! " + n + " of " + name(x.faction) + "'s " + x.job + " join us");
        out.addAll(Joining.left(x.faction, n, Joining.HANDS.contains(x.job), false, (int) TAKEN_REP));   // the 232nd: its law on leaving, and how many of it have gone to us
        if (!Double.isNaN(h)) Diplomacy.st.heads.put(x.faction, Math.max(0, h - n));
        if (!Double.isNaN(h) && h > 0) out.addAll(Diplomacy.taken(US, x.faction, n / h, "its " + x.job));
        Diplomacy.save();
        return out;
    }

    /** A deed to a class (`06c` §1, 217: traders robbed, slaves freed, farmers burned out): that job's groups in every faction that hears
     *  get a line toward the doer at half, for 3 months [m]; ours by their interest. */
    static List<String> classDeed(String actor, String job, int delta, String why) {
        if (actor.equals(US)) return List.of(shadowDeed(job, delta, why, "the players"));   // TODO 53: ours the whole trade remembers, half of it in every group's mind
        double half = delta / 2.0, t = now();
        int n = 0;
        List<String> hear = new ArrayList<>(Diplomacy.hearers(actor, actor));
        for (String f : hear) {
            if (f.equals(US) || !Diplomacy.st.systems.containsKey(f) || group(f, job) == null) continue;
            Society.add(towardLines(f, job, actor), "", why, half, LINE_DAYS, t);
            n++;
        }
        Population pop = population.get();
        String interest = JOB_INTEREST.getOrDefault(job, "");
        if (pop != null && hear.contains(US) && !interest.isEmpty())
            for (Population.Group g : pop.groups)
                if (g.faction.isEmpty() && Society.has(ourInterest.apply(g), interest)) { Society.add(g.toward.computeIfAbsent(actor, k -> new ArrayList<>()), "", why, half, LINE_DAYS, t); n++; }
        Diplomacy.save();
        return List.of("A deed to the " + job + " (" + why + "): " + n + " groups that heard " + Diplomacy.sign(half) + " toward " + name(actor));
    }
}
