package cz.lollywood.falloutak;

import com.google.gson.Gson;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.function.DoubleSupplier;

/**
 * THE SOCIETY'S STAGE 5: BETWEEN FACTIONS (Lore `06c-DIPLOMACY`; RULED 164th: *"specify them as well as penality for breaking them"*,
 * the 165th: no just causes; the 170th: *"we should have a system for other factions. I can resolve player faction, but resolving every
 * existing faction in game would be tedious."*): the world's factions keep their own relations, treaties, danger, coalitions and
 * subjects, and act on them each month by the rules below; the GM enters their deeds, the players' are the game's.
 * <ul>
 *   <li><b>relations</b> (§1): a number for each pair of world factions, −100 … +100 ({@link State#pairs}); the players' with a faction is
 *   its reputation ({@link Reputation}); the danger an observer sees in a faction is a negative line on its number for it;</li>
 *   <li><b>treaties</b> (§2, {@link #TERMS}): what each gives, how long, what it needs to sign, what breaking it costs the breaker with the
 *   victim, with everyone who hears, and in danger; pacts and alliances together at most {@value #MAX_PACTS} a faction;</li>
 *   <li><b>danger</b> (§3): a deed seen by every observer through its eyes (kin × 1.5, distance 1 ÷ (1 + km ÷ 20), an ally's 2/3, a
 *   vassal's 0.1, the strengths' ratio 0.1 … 2), growing fast and being the strongest within a day's march, fading −2 a month (not
 *   at war); fear (≥ 25 and at less than half its strength: +25 to accept its proposals) and boldness; the coalition at ≥ 50;</li>
 *   <li><b>subjects</b> (§4): tributaries and vassals, their loyalty to the overlord and its bands; a rising;</li>
 *   <li><b>defection and the backed coup</b> (§5): a group of ours whose standing with another faction is 50 over its loyalty;</li>
 *   <li><b>proposals and favours</b> (§6): the acceptance sum.</li>
 * </ul>
 * The numbers are the note's (each [G] from the games there, [m] mine); its state: {@value #FILE}.
 */
final class Diplomacy {
    private Diplomacy() {}

    /** The players' faction (its numbers with the others are {@link Reputation}'s). */
    static final String US = "";
    static final String FILE = "diplomacy.json";
    /** A day's march (`09` §3.2, RULED: 20 km in the open): the danger's distance, the strongest near, who hears. */
    static final double MARCH_KM = 20;
    static final int DAYS_A_MONTH = 30, MAX_PACTS = 3, FEAR = 25, COALITION = 50, COALITION_ENDS = 25, DEFECT_GAP = 50;
    /** §3's deeds: a place taken 30 × its share of the victim's heads, an attack 5 (10 on one that likes it), a murder known 25, a plot
     *  backed 10 (§5), the strongest within a day's march 5, growing 1 a month for every 10 %, fading 2 a month. */
    static final double TAKEN = 30, ATTACK = 5, ATTACK_FRIEND = 10, MURDER = 25, BACKED = 10, NEAR = 5, GROWTH = 1, FADE = 2, KIN = 1.5;
    /** §4: a subject's loyalty −75 × its strength ÷ the overlord's, −0.25 a point of the overlord's danger, −5 a vassal past 3. */
    static final double LIBERTY = 75, OVERLORD_DANGER = 0.25, PAST_THREE = 5;
    /** §5 [m]: a hostile backer commits a tenth of its fighters; a group leaning to defect has a week to be won back. */
    static final double COMMITTED = 0.1, DEFECT_DAYS = 7;

    /** A treaty's terms (§2): to sign {@code min} (its number for the proposer), {@code days} (−1 until ended), the notice to end it, what
     *  ending it costs; breaking it costs {@code victim} / {@code heard} / {@code danger}; {@code pact} counts toward the 3; {@code loyalty}
     *  the breaker's own groups −10. */
    record Terms(String key, String text, int min, int days, int notice, int endCost, int victim, int heard, int danger, boolean pact,
                 boolean loyalty, boolean noAttack) { }

    static final Map<String, Terms> TERMS = new LinkedHashMap<>();
    static {
        for (Terms t : List.of(
                new Terms("truce", "no attack (after a fight or a war); 3 months + 1 a 10 % of the war's balance", -100, 90, 0, 0, -50, -25, 25, false, true, true),
                new Terms("non-aggression", "no attack; until ended at a month's notice", 0, -1, DAYS_A_MONTH, 0, -50, -25, 25, true, true, true),
                new Terms("trade", "tolls halved both ways; seizing its goods breaks it", 0, -1, 0, -10, -30, -10, 10, true, false, false),
                new Terms("passage", "its people cross the land (the territory law)", 0, -1, 0, -10, -40, -10, 15, false, false, true),
                new Terms("defensive", "each defends the other when attacked; a refused call −30 and it ends", 20, -1, 0, 0, -50, -25, 25, true, true, true),
                new Terms("alliance", "defence; an offensive call may be refused at −10", 50, -1, 0, -20, -100, -40, 25, true, false, true),
                new Terms("peace bond", "a pledge each (a month of the other's food), held by a third or swapped; 6 months", -100, 180, 0, 0, -50, -25, 25, false, true, true),
                new Terms("hostages", "a named person each, home after 3 months", -100, 90, 0, 0, 0, 0, 0, false, false, true),
                new Terms("promise", "what it says (stop raiding our caravans, leave this ground); 3 months", -100, 90, 0, 0, -50, -10, 10, false, false, false)))
            TERMS.put(t.key(), t);
    }

    static final class Treaty {
        String id = "", kind = "", a = "", b = "", note = "";
        int from, until = -1, endsAt = -1;
    }

    /** §4: a tributary keeps its rule and wars and pays 15 %; a vassal pays 10-25 % (the deal), joins the overlord's wars, none of its own. */
    static final class Subject {
        String subject = "", overlord = "", kind = "tributary", band = "";
        double share = 0.15;
        int since;
        boolean rising;
    }

    static final class Coalition { String target = ""; List<String> members = new ArrayList<>(); int formed; }

    /** A proposal to the players (a world faction's), open until its day. */
    static final class Offer { String id = "", from = "", to = "", kind = ""; int until; }

    static final class State {
        Map<String, Integer> pairs = new TreeMap<>();
        Map<String, Double> danger = new TreeMap<>(), levels = new TreeMap<>(), strengths = new TreeMap<>(), lastStrength = new TreeMap<>();
        Map<String, Integer> favours = new TreeMap<>();
        Map<String, String> kin = new TreeMap<>(), seats = new TreeMap<>();
        List<String> bold = new ArrayList<>();
        List<Treaty> treaties = new ArrayList<>();
        List<Subject> subjects = new ArrayList<>();
        List<Coalition> coalitions = new ArrayList<>();
        List<Offer> offers = new ArrayList<>();
        List<Reputation.Deed> ledger = new ArrayList<>();
        int month = Integer.MIN_VALUE, nextId = 1;
    }

    static State st = new State();
    static Path file;
    /** The players' strength (the plugin sets it: {@link Society#power}, the clout without the seats). */
    static DoubleSupplier us = () -> 0;

    // ------------------------------------------------------------------ who, how strong, where
    /** The players' faction, then every world faction ({@link Reputation#factions}). */
    static List<String> all() {
        List<String> l = new ArrayList<>();
        l.add(US);
        for (Reputation.Faction f : Reputation.factions()) if (!f.key().isEmpty()) l.add(f.key());
        return l;
    }

    static String name(String f) { return f.equals(US) ? "the players' faction" : Reputation.name(f); }

    /** Its fighters on the world map now (the tick's bases of its kind, not cleared or gone). */
    static double fighters(String f) {
        if (Travel.map == null || f.equals(US)) return 0;
        double s = 0;
        for (WorldMap.Src b : Travel.map.bases) if (f.equals(b.kind) && !b.cleared && !b.gone) s += b.fighters;
        return s;
    }

    /** Its fighters' level: the GM's, else 1 until the world's groups (stage 6) give their own. */
    static double level(String f) { return st.levels.getOrDefault(f, 1.0); }

    /** Its strength as the society's clout (`06b` §4: heads × √level, × 2 armed): the players' {@link #us}; a world faction the GM's
     *  number, else its fighters × 2 × √level; NaN when unknown (no bases, nothing set). */
    static double strength(String f) {
        if (f.equals(US)) return us.getAsDouble();
        Double set = st.strengths.get(f);
        if (set != null) return set;
        double n = fighters(f);
        return n > 0 ? 2 * n * Math.sqrt(Math.max(1, level(f))) : Double.NaN;
    }

    /** a's strength over o's, 0.1 … 2 (§3's eyes); 1 when either is unknown [m]. */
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
        String s = st.seats.get(f);
        if (s != null) { WorldMap.Place p = m.place(s); if (p != null) return new double[]{p.i() + 0.5, p.j() + 0.5}; }
        WorldMap.Src best = null;
        for (WorldMap.Src b : m.bases) if (f.equals(b.kind) && !b.cleared && !b.gone && (best == null || b.fighters > best.fighters)) best = b;
        return best == null ? null : new double[]{best.i + 0.5, best.j + 0.5};
    }

    /** The km between two seats; NaN when either is unknown. */
    static double km(String a, String b) {
        if (a.equals(b)) return 0;
        double[] x = seat(a), y = seat(b);
        return x == null || y == null ? Double.NaN : Travel.map.km(x[0], x[1], y[0], y[1]);
    }

    /** Kin (§3, × 1.5: the same faith or class): the GM's word, else the kind's family ("raiders:pond" → raiders); communities none. */
    static String kinOf(String f) {
        String k = st.kin.get(f);
        if (k != null) return k;
        if (f.equals(US) || f.startsWith("community:")) return "";
        int c = f.indexOf(':');
        return c > 0 ? f.substring(0, c) : f;
    }

    static boolean kin(String a, String b) { String k = kinOf(a); return !k.isEmpty() && k.equals(kinOf(b)); }

    // ------------------------------------------------------------------ §1 relations
    static String pair(String a, String b) { return a.compareTo(b) <= 0 ? a + "|" + b : b + "|" + a; }

    /** The stored number of a pair (the players': the faction's reputation without the danger). */
    static int raw(String a, String b) {
        if (a.equals(b)) return 100;
        if (a.equals(US)) return Reputation.raw(b);
        if (b.equals(US)) return Reputation.raw(a);
        return st.pairs.getOrDefault(pair(a, b), 0);
    }

    /** o's number for a: the pair's, the danger o sees in a off it (§3); the players' with a faction its reputation. */
    static int view(String o, String a) {
        if (o.equals(a)) return 100;
        if (o.equals(US)) return Reputation.of(a);
        if (a.equals(US)) return Reputation.of(o);
        return (int) Math.round(raw(o, a) - seen(a, o));
    }

    /** A deed between two factions moves their number, a line in the ledger (the players' goes to {@link Reputation#change}). */
    static String relate(String a, String b, int delta, String why, String by) {
        if (delta == 0 || a.equals(b)) return "";
        if (a.equals(US) || b.equals(US)) return Reputation.change(a.equals(US) ? b : a, delta, why, by);
        int v = (int) Society.clamp(raw(a, b) + delta, -100, 100);
        st.pairs.put(pair(a, b), v);
        st.ledger.add(new Reputation.Deed(day(), pair(a, b), delta, why, by));
        if (st.ledger.size() > 400) st.ledger.remove(0);
        return name(a) + " and " + name(b) + ": " + sign(delta) + " (" + why + "), now " + v;
    }

    /** The GM sets a world pair's number (its start). */
    static String set(String a, String b, int v, String by) { return relate(a, b, v - raw(a, b), "set by the GM", by); }

    /** A group's standing with a faction (§1, 217): its faction's number + its own lines (sway, a deed to its class). */
    static double standing(Population.Group g, String faction, double now) {
        return view(g.faction, faction) + Society.sum(g.toward.getOrDefault(faction, List.of()), now);
    }

    // ------------------------------------------------------------------ §2 treaties
    static List<Treaty> treaties(String a, String b) {
        List<Treaty> l = new ArrayList<>();
        for (Treaty t : st.treaties) if ((t.a.equals(a) && t.b.equals(b)) || (t.a.equals(b) && t.b.equals(a))) l.add(t);
        return l;
    }

    static boolean has(String a, String b, String kind) { for (Treaty t : treaties(a, b)) if (t.kind.equals(kind)) return true; return false; }

    static int pacts(String f) { int n = 0; for (Treaty t : st.treaties) if ((t.a.equals(f) || t.b.equals(f)) && TERMS.get(t.kind).pact()) n++; return n; }

    static String other(Treaty t, String f) { return t.a.equals(f) ? t.b : t.a; }

    static boolean allied(String a, String b) { return has(a, b, "alliance"); }

    /** Halves a toll between the two when they have a trade pact (§2). */
    static int toll(String a, String b, int due) { return has(a, b, "trade") ? (due + 1) / 2 : due; }

    /** Why the two cannot sign it, or null: its number (the acceptor's for the proposer), the cap of 3 pacts, one of a kind at a time. */
    static String cannot(String from, String to, String kind) {
        Terms k = TERMS.get(kind);
        if (k == null) return "no such treaty";
        if (from.equals(to)) return "not with itself";
        if (has(from, to, kind)) return "they already have one";
        if (view(to, from) < k.min()) return name(to) + " needs " + sign(k.min()) + " for it (has " + sign(view(to, from)) + ")";
        if (k.pact() && (pacts(from) >= MAX_PACTS || pacts(to) >= MAX_PACTS)) return "pacts and alliances: at most " + MAX_PACTS + " a faction";
        return null;
    }

    /** §6: the acceptor's sum for the proposer's treaty (≥ 0 accepts): −20 + its number ÷ 2 + 10 × (the proposer's strength ÷ its own
     *  − 1, the ratio 0.1 … 4 [m]) + 20 a favour owed + 10 its interest + 25 when afraid. */
    static double acceptance(String from, String to, String kind, boolean useFavours) {
        return -20 + view(to, from) / 2.0 + 10 * (ratio(from, to, 0.1, 4) - 1) + (useFavours ? 20 * favours(to, from) : 0)
                + (interest(to, from, kind) ? 10 : 0) + (afraid(to, from) ? 25 : 0);
    }

    /** Its interest [m]: a trade pact always; a defence, an alliance or no aggression while it fears another faction (≥ 25). */
    static boolean interest(String to, String from, String kind) {
        if (kind.equals("trade")) return true;
        if (!List.of("non-aggression", "defensive", "alliance").contains(kind)) return false;
        for (String f : all()) if (!f.equals(to) && !f.equals(from) && seen(f, to) >= FEAR) return true;
        return false;
    }

    /** A proposal: to the players an offer for them; otherwise the acceptor's sum decides (a favour spent when only it made the yes). */
    static String propose(String from, String to, String kind, String note, String by) {
        String why = cannot(from, to, kind);
        if (why != null) return "! " + why;
        if (to.equals(US)) {
            Offer o = new Offer();
            o.id = "o" + st.nextId++; o.from = from; o.to = to; o.kind = kind; o.until = day() + 7;
            st.offers.add(o);
            save();
            Menus.tellGm("diplomacy: " + name(from) + " offers the players a " + kind + " treaty");
            return name(from) + " offers you a " + kind + " treaty (a week to answer, the faction's page)";
        }
        double bare = acceptance(from, to, kind, false), full = acceptance(from, to, kind, true);
        if (full < 0) return name(to) + " refuses the " + kind + " treaty (" + Txt.f(Math.round(full)) + ")";
        if (bare < 0) favour(to, from, -1);
        sign(from, to, kind, note);
        return name(to) + " signs the " + kind + " treaty with " + name(from) + " (" + Txt.f(Math.round(full)) + (bare < 0 ? ", a favour spent" : "") + ") " + by;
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
        for (Treaty t : treaties(a, b)) if (t.kind.equals("truce")) st.treaties.remove(t);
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

    /** Who hears a breach [m]: every faction within two days' march of either, or with no seat known, or a treaty partner of either. */
    static List<String> hearers(String a, String b) {
        List<String> l = new ArrayList<>();
        for (String f : all()) {
            if (f.equals(a) || f.equals(b)) continue;
            double ka = km(f, a), kb = km(f, b);
            boolean near = Double.isNaN(ka) || Double.isNaN(kb) || ka <= 2 * MARCH_KM || kb <= 2 * MARCH_KM;
            if (near || !treaties(f, a).isEmpty() || !treaties(f, b).isEmpty()) l.add(f);
        }
        return l;
    }

    /** A treaty broken (an attack, goods seized, a promise not kept): the victim, everyone who hears, the breaker's danger, its own groups
     *  −10 for a truce's kind (the caller's: {@link #ourLoyalty}), a pledge lost, a hostage the victim's to judge. */
    static List<String> breakTreaty(Treaty t, String breaker, String why) {
        List<String> out = new ArrayList<>();
        Terms k = TERMS.get(t.kind);
        String v = other(t, breaker);
        st.treaties.remove(t);
        out.add("! " + name(breaker) + " broke the " + t.kind + " treaty with " + name(v) + (why.isEmpty() ? "" : " (" + why + ")"));
        String r = relate(breaker, v, k.victim(), "broke the " + t.kind + " treaty", "the game");
        if (!r.isEmpty()) out.add(r);
        if (k.heard() != 0) for (String h : hearers(breaker, v)) relate(breaker, h, k.heard(), "heard: " + name(breaker) + " broke a " + t.kind + " treaty", "the game");
        if (k.heard() != 0) out.add("everyone who hears: " + sign(k.heard()) + " with " + name(breaker));
        if (k.danger() > 0) out.addAll(deed(breaker, v, k.danger(), "broke a " + t.kind + " treaty"));
        if (k.loyalty() && breaker.equals(US)) out.add(ourLoyalty.apply(-10, "we broke a " + t.kind + " treaty"));
        if (t.kind.equals("peace bond")) out.add(name(breaker) + "'s pledge is lost" + (t.note.isEmpty() ? "" : ": " + t.note));
        if (t.kind.equals("hostages")) out.add(name(breaker) + "'s hostage is " + name(v) + "'s to judge" + (t.note.isEmpty() ? "" : ": " + t.note));
        save();
        return out;
    }

    /** The players' own groups' loyalty line (the plugin's; the tests' a note). */
    static java.util.function.BiFunction<Integer, String, String> ourLoyalty = (d, why) -> "our groups " + sign(d) + " loyalty (" + why + ")";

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

    /** a attacks v (a fight it starts): +5 (+10 on one that likes it), and every treaty between them that forbids it is broken. */
    static List<String> attack(String a, String v, String why) {
        List<String> out = new ArrayList<>();
        double base = view(v, a) >= Reputation.FRIENDLY ? ATTACK_FRIEND : ATTACK;
        for (Treaty t : treaties(a, v)) if (TERMS.get(t.kind).noAttack()) out.addAll(breakTreaty(t, a, why));
        out.addAll(deed(a, v, base, "attacked " + name(v) + (why.isEmpty() ? "" : ": " + why)));
        for (Treaty t : new ArrayList<>(st.treaties)) {   // the victim's partners called to its defence
            if (!(t.kind.equals("defensive") || t.kind.equals("alliance")) || !(t.a.equals(v) || t.b.equals(v))) continue;
            String p = other(t, v);
            if (p.equals(a)) continue;
            if (p.equals(US)) out.add("! " + name(v) + " calls the players to its defence against " + name(a) + " (the faction's page: answer or refuse, −30)");
            else if (afraid(p, a)) out.addAll(refuseCall(t, p, false));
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

    /** §4: its number for the overlord − 75 × its strength ÷ the overlord's − 0.25 a point of the overlord's danger − 5 a vassal past 3. */
    static double loyalty(Subject s) {
        double r = ratio(s.subject, s.overlord, 0, 100);
        return view(s.subject, s.overlord) - LIBERTY * r - OVERLORD_DANGER * seen(s.overlord, s.subject) - PAST_THREE * Math.max(0, vassals(s.overlord) - 3);
    }

    static String band(double l) {
        return l >= 20 ? "pays and fights" : l > -20 ? "pays half, defends only itself" : l > -50 ? "pays nothing, seeks a backer" : "rises for its freedom";
    }

    // ------------------------------------------------------------------ §5 defection, §6 favours
    /** Favours a owes b (§6: a deed for it puts one on its books; one request it would refuse). */
    static int favours(String a, String b) { return st.favours.getOrDefault(a + ">" + b, 0); }

    static void favour(String debtor, String creditor, int n) {
        int v = Math.max(0, favours(debtor, creditor) + n);
        if (v == 0) st.favours.remove(debtor + ">" + creditor); else st.favours.put(debtor + ">" + creditor, v);
        save();
    }

    /** A group to leave (§5): to defect with its heads, or to plot with the faction's backing (the plugin carries it out). */
    record Leaning(String group, String faction, boolean plot) { }

    /** The week's §5 on our groups: a standing with another faction 50 over its loyalty starts a week's lean (told), and at its end it
     *  defects (that faction not hostile to us) or plots with its backing (hostile); a lean that falls under 50 is over. */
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
            if (!g.defectTo.equals(to)) {
                g.defectTo = to; g.defectAt = now + DEFECT_DAYS * 24;
                out.add("! " + g.name + " leans to " + name(to) + " (standing " + Math.round(best + loyal) + ", loyalty " + Math.round(loyal)
                        + "): in a week it " + (hostile(to) ? "plots with its backing" : "defects to it") + " unless won back");
                continue;
            }
            if (now >= g.defectAt) {
                todo.add(new Leaning(g.name, to, hostile(to)));
                g.defectTo = ""; g.defectAt = -1;
            }
        }
        return out;
    }

    static boolean hostile(String f) { return Reputation.of(f) <= Reputation.HOSTILE; }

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

    // ------------------------------------------------------------------ the month
    /** Today (the plugin sets it: the world's days, as the society counts them). */
    static java.util.function.IntSupplier clock = () -> Reputation.clock.getAsInt();

    static int day() { return clock.getAsInt(); }

    /**
     * Each month crossed (at most 12 at once): danger fades (not at war) and grows with growth; offers and treaties run out; the bold
     * told; coalitions formed and ended; subjects' bands and risings; the world's factions propose to the players and to each other.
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
        for (var e : new ArrayList<>(st.danger.entrySet())) {   // fading, none while the two are at war (enemies)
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
        out.addAll(subjects(rnd));
        out.addAll(proposals());
        save();
        return out;
    }

    /** §3's coalition: each member's danger below 25 ends it; at ≥ 50 three or more may join against a faction, together a match for it
     *  and its allies; each joins by its weakness (1 − ½ × its strength ÷ the target's, [m]); the players are told, never enrolled. */
    static List<String> coalitions(Random rnd) {
        List<String> out = new ArrayList<>();
        for (Coalition c : new ArrayList<>(st.coalitions)) {
            c.members.removeIf(x -> !all().contains(x));
            boolean over = true;
            for (String x : c.members) if (seen(c.target, x) >= COALITION_ENDS) over = false;
            if (over || c.members.size() < 2) { st.coalitions.remove(c); out.add("The coalition against " + name(c.target) + " has ended"); }
        }
        for (String a : all()) {
            if (coalitionAgainst(a) != null) continue;
            double sa = strength(a);
            if (Double.isNaN(sa) || sa <= 0) continue;
            double against = sa;
            for (Treaty t : st.treaties) if (t.kind.equals("alliance") && (t.a.equals(a) || t.b.equals(a))) { double s = strength(other(t, a)); if (!Double.isNaN(s)) against += s; }
            List<String> may = new ArrayList<>();
            for (String o : all()) if (!o.equals(a) && !o.equals(US) && !allied(o, a) && !subjectOf(o, a) && seen(a, o) >= COALITION) may.add(o);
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
            out.add("! A COALITION against " + name(a) + ": " + String.join(", ", names) + " (attacked, all join; no separate peace)");
            if (!a.equals(US) && seen(a, US) >= COALITION) out.add("! The players may join the coalition against " + name(a) + " (the GM's word)");
        }
        return out;
    }

    static Coalition coalitionAgainst(String a) { for (Coalition c : st.coalitions) if (c.target.equals(a)) return c; return null; }

    /** §4 each month: a subject's band told on a change; one rising: two world factions by their strengths ([m]: its strength ÷ both),
     *  freed with a truce or held; the players' the GM's (a battle). */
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

    /** The world's factions propose [m]: one afraid of the players offers them no aggression; one friendly (≥ +20) a trade pact; two
     *  that fear the same third a defensive pact, two friendly ones a trade pact (each by the acceptor's sum). */
    static List<String> proposals() {
        List<String> out = new ArrayList<>();
        List<String> fs = all();
        for (String f : fs) {
            if (f.equals(US)) continue;
            boolean open = false;
            for (Offer o : st.offers) if (o.from.equals(f)) open = true;
            if (open) continue;
            if (afraid(f, US) && !has(f, US, "non-aggression") && !has(f, US, "alliance") && cannot(f, US, "non-aggression") == null) out.add(propose(f, US, "non-aggression", "", ""));
            else if (view(f, US) >= Reputation.FRIENDLY && cannot(f, US, "trade") == null) out.add(propose(f, US, "trade", "", ""));
        }
        for (int i = 0; i < fs.size(); i++) for (int j = i + 1; j < fs.size(); j++) {
            String a = fs.get(i), b = fs.get(j);
            if (a.equals(US) || b.equals(US)) continue;
            String kind = null;
            for (String t : fs) if (!t.equals(a) && !t.equals(b) && seen(t, a) >= FEAR && seen(t, b) >= FEAR) kind = "defensive";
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
        sign(o.from, o.to, o.kind, "");
        Menus.tellGm("diplomacy: " + by + " signed " + name(o.from) + "'s " + o.kind + " treaty");
        return "Signed: the " + o.kind + " treaty with " + name(o.from);
    }

    // ------------------------------------------------------------------ the file
    static String sign(double d) { return (d >= 0 ? "+" : "") + Math.round(d); }

    static void load(Path folder) {
        file = folder.resolve(FILE);
        st = new State();
        try {
            String t = Store.readText(file);
            if (t != null) { State s = new Gson().fromJson(t, State.class); if (s != null) st = s; }
        } catch (Exception e) { st = new State(); }
    }

    static void save() {
        if (file == null) return;
        Store.save(file, st);
    }

    static String pct(double f) { return String.format(Locale.ROOT, "%d %%", Math.round(f * 100)); }
}
