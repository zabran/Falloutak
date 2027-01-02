package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.line;
import static cz.lollywood.falloutak.Menus.say;

/**
 * AN AFFAIR (258, the 239th: *"This should be about all the related stakeholders"*): a hidden quest with SEVERAL SIDES at once, in the same private file and the same journal as the others
 * ({@link Quests}). Its steps have names of their own ({@link Quests.Stage#id}), each belongs to a side, and
 * <ul>
 * <li>a step opens when those it comes {@code after} are settled ("a|b": any of them), so several stand open together;</li>
 * <li>it is skipped once one of its {@code skip} is passed (a deal made before, and nobody breaks the thing later), it lapses once its {@code until} is passed (too late for the deal);</li>
 * <li>its ways, besides every other quest's, are DEALS: with whom one must be, in person or by radio ({@code with}), what must be thought of us ({@code standing}), somebody of theirs who is fond of the
 * player ({@code dear}, {@link Dears}), their seats taken ({@code taken}: force), a skill; what is not there yet stands with its reason;</li>
 * <li>a way may settle other steps with it ({@code passes}), leave a promise in the journal ({@code owes}), move what peoples think of us and of each other ({@code rep}, {@code pairs}), and change the
 * road's toll ({@code toll}: {@link Diplomacy#tollShare}).</li>
 * </ul>
 */
final class Affairs {
    private Affairs() {}

    static final double NEAR_KM = 2, AT_KM = 6;
    static final String LAPSED = "(too late)", SKIPPED = "(not needed)";

    static boolean is(Quests.Def d) { return d != null && d.stages.stream().anyMatch(s -> !s.id.isEmpty()); }

    // ------------------------------------------------------------------ which steps stand open
    static boolean passed(Quests.Kept k, String id) { return k.passed.containsKey(id); }

    /** Why this step is never done any more: skipped, or too late; "" while it may be. */
    static String gone(Quests.Kept k, Quests.Stage s) {
        if (!s.only.isEmpty() && !passed(k, s.only)) return SKIPPED;
        for (String id : s.skip) if (passed(k, id)) return SKIPPED;
        return !s.until.isEmpty() && passed(k, s.until) ? LAPSED : "";
    }

    static boolean settled(Quests.Kept k, Quests.Def d, String id) {
        if (passed(k, id)) return true;
        for (Quests.Stage s : d.stages) if (s.id.equals(id)) return !gone(k, s).isEmpty();
        return false;
    }

    static boolean ready(Quests.Kept k, Quests.Def d, Quests.Stage s) {
        for (String a : s.after) { boolean any = false; for (String id : a.split("\\|")) any |= settled(k, d, id); if (!any) return false; }
        return true;
    }

    /** The days till somebody's way here is over (255); 0: here, or nobody to wait for. */
    static int wait(Quests.Kept k, Quests.Stage s) {
        if (s.from > 0) return k.since != Integer.MIN_VALUE && inside() ? Math.max(0, s.from - Prologue.day(Menus.pl)) : 0;
        return s.wait <= 0 || k.since == Integer.MIN_VALUE ? 0 : Math.max(0, k.since + s.wait - today(k.since));
    }

    /** The furthest day any of the living has come to. */
    private static int today(int day) {
        if (Menus.pl != null) for (Character c : Menus.pl.characters.values()) if (!c.dead) day = Math.max(day, c.day());
        return day;
    }

    static List<Quests.Stage> open(Quests.Kept k, Quests.Def d) {
        List<Quests.Stage> l = new ArrayList<>();
        for (Quests.Stage s : d.stages) if (!settled(k, d, s.id) && ready(k, d, s) && wait(k, s) == 0) l.add(s);
        return l;
    }

    static int count(Quests.Kept k, Quests.Def d) { int n = 0; for (Quests.Stage s : d.stages) if (settled(k, d, s.id)) n++; return n; }

    static boolean over(Quests.Kept k, Quests.Def d) { return count(k, d) >= d.stages.size(); }

    /** The sides in the order of their steps. */
    static Set<String> sides(Quests.Def d) { Set<String> l = new LinkedHashSet<>(); for (Quests.Stage s : d.stages) l.add(s.side); return l; }

    // ------------------------------------------------------------------ what a deal asks
    /** Is the party with them: met on the road, in a town of theirs, by one of their bases; or does our radio reach theirs. */
    static boolean with(String f) {
        for (Travel.Met m : Travel.scene) if (m.e.kind().key().equals(f) && !m.hostile()) return true;
        WorldMap.Place t = Barter.town();
        if (t != null && Joining.whose(t.name()).equals(f)) return true;
        if (Travel.map != null && !Double.isNaN(Travel.pi)) for (WorldMap.Src s : Travel.map.bases)
            if (!s.lair && !s.cleared && f.equals(s.type + ":" + s.group) && !s.hidden && Travel.map.km(Travel.pi, Travel.pj, s.i + 0.5, s.j + 0.5) <= NEAR_KM) return true;
        return Diplomacy.radio(Diplomacy.US) && Diplomacy.radio(f);
    }

    /** Their seats on the world map: {standing, all}. */
    static int[] seats(String f) {
        int[] n = {0, 0};
        if (Travel.map != null) for (WorldMap.Src s : Travel.map.bases)
            if (!s.lair && f.equals(s.type + ":" + s.group) && (s.kind.equals("seat") || f.startsWith("patrol:") && s.kind.equals("patrol"))) { n[1]++; if (!s.cleared) n[0]++; }
        return n;
    }

    /** The party in or by this town. */
    static boolean at(String town) {
        WorldMap.Place q = Travel.map == null || Double.isNaN(Travel.pi) ? null : Travel.map.place(town);
        return q != null && Travel.map.km(Travel.pi, Travel.pj, q.i() + 0.5, q.j() + 0.5) <= AT_KM;
    }

    // ------------------------------------------------------------------ hours beside something that shines (the 243rd)
    /** "step:way": where the hours stayed for it are kept. */
    static String stayKey(Quests.Stage s, Quests.Way w) { return s.id + ":" + s.ways.indexOf(w); }

    /** The hours still to stay for this way; 0: none, or all stayed. */
    static double hoursLeft(Quests.Kept k, Quests.Stage s, Quests.Way w) { return Math.max(0, w.hours - k.stayed.getOrDefault(stayKey(s, w), 0.0)); }

    /** What so many hours of it do to him, said before he goes. */
    static String price(Character c, Quests.Way w, double hours) {
        double got = Core.dose(c, hours, w.rads), now = c.survival.getOrDefault(Rules.Stat.RADS, 0.0);
        if (c.glowing()) return "the light only fills you up";
        if (got < 0.5) return "nothing of it gets to you";
        String st = Rules.stage(Rules.Stat.RADS, now + got, 1000);
        return "+" + Txt.f(Math.round(got)) + " rads, your resistance " + Math.round(Math.max(0, Math.min(100, c.resistances()[1]))) + " % counted (" + Txt.f(Math.round(now + got)) + " then" + (st == null ? "" : ": " + st) + ")";
    }

    /** He stays so many hours of it (at most what is left; {@code whole}: all of it); the last hour does the deal. */
    static String stay(Quests.Kept k, Quests.Stage s, Quests.Way w, Character c, double hours) {
        Quests.Def d = Quests.def(k);
        if (!open(k, d).contains(s) || !s.ways.contains(w)) return "! not now";
        String no = wants(k, c, w);
        if (!no.isEmpty()) return "! " + no;
        double left = hoursLeft(k, s, w), h = w.whole ? left : Math.min(left, hours);
        String news = Core.beside(c, h, w.rads);
        news = news == null ? "" : " " + news;
        k.stayed.merge(stayKey(s, w), h, Double::sum);
        if (c.dead) { k.log.add(Quests.dayTag() + c.name + " stayed too long."); Quests.save(); return "! too long." + news; }
        if (hoursLeft(k, s, w) > 1e-9) { Quests.save(); return "Another " + Txt.f(h) + " h; " + Txt.f(hoursLeft(k, s, w)) + " h more." + news; }
        no = Quests.tried(k, w, c, need(w));
        return (no.isEmpty() ? Quests.stageDone(k, d, s, w, label(c, w)) : no) + news;
    }

    // ------------------------------------------------------------------ a creature hunted (the 242nd: {@link Core})
    /** Why it cannot be hunted now, or "". */
    static String huntWants(Quests.Kept k, Character c, Quests.Way w) {
        String no = wants(k, c, w);
        return !no.isEmpty() ? no : k.hunted == c.day() ? "its trail is cold till tomorrow" : "";
    }

    /** Found and faced on the battle map; what comes of it when the fight is over ({@link #hunted}). */
    static String hunt(FalloutakPlugin pl, Player p, Quests.Kept k, Quests.Stage s, Quests.Way w) {
        Quests.Def d = Quests.def(k);
        if (!open(k, d).contains(s) || !s.ways.contains(w)) return "! not now";
        Character c = pl.character(p);
        String no = huntWants(k, c, w);
        if (!no.isEmpty()) return "! " + no;
        Arena.Foe f = Quests.foes.get(w.foe);
        if (f == null) return "! nobody knows what it is (" + w.foe + ")";
        if (f.core() != null && k.hunted != Integer.MIN_VALUE) Core.rest(f.key(), f.core(), c.day() - k.hunted);
        WorldMap.Kind kind = new WorldMap.Kind("quest:" + w.foe, f.name(), 1, 0, 1, new double[]{1, 1, 1, 1}, "fight", 1, 0, 20, 0);
        String terrain = Travel.map == null || Double.isNaN(Travel.pi) ? "town" : Travel.map.terrainAt((int) Travel.pi, (int) Travel.pj);
        String r = Arena.fight(pl, Travel.party(p), terrain, List.of(new Arena.Group(kind, 1, false)), Arena.Mode.AMBUSH, pl.rnd.nextLong(), () -> hunted(k, s, w));
        if (!r.startsWith("!")) { k.hunted = c.day(); Quests.save(); }
        return r;
    }

    /** The hunt is over: its store kept with the quest; dead or spent, the step is done that way. */
    static String hunted(Quests.Kept k, Quests.Stage s, Quests.Way w) {
        String how = Core.after();
        if (how == null) return "";
        k.core.putAll(Core.LEFT);
        Quests.Way end = w.ends.get(how);
        if (end == null && how.equals(Core.TAMED)) for (Quests.Way x : s.ways) if (x.kind.equals("tame") && x.foe.equals(w.foe)) end = x;   // tamed in the fight: as by the quest's own way
        if (end == null) {
            Arena.Foe f = Quests.foes.get(w.foe);
            double x = f == null || f.core() == null ? 1 : Core.LEFT.getOrDefault(w.foe, f.core().rads()) / f.core().rads();
            k.log.add(Quests.dayTag() + "It got away" + (x < 0.95 ? ", " + (x > 0.6 ? "a little dimmer than it came" : x > 0.3 ? "its light half gone" : "its light nearly out") : "") + ".");
            Quests.save();
            return how;
        }
        Quests.stageDone(k, Quests.def(k), s, end, how);
        return how;
    }

    /** One of theirs fond of him, or null. */
    static Dears.Dear dear(Character c, String f) { for (Dears.Dear d : Dears.of(c)) if (d.f.equals(f) && !d.held && !d.home && d.liking >= Dears.FOND) return d; return null; }

    /** Whom the party serves by its word given here (255): the marks "+serves:" + a people. */
    static final String SERVES = "+serves:";
    static List<String> served(Quests.Kept k) { return k.passed.keySet().stream().filter(x -> x.startsWith(SERVES)).map(x -> x.substring(SERVES.length())).toList(); }

    /** The same for a quest under way: what was done before may have to have left its mark. */
    static String wants(Quests.Kept k, Character c, Quests.Way w) {
        if (past(k, w)) return "not any more";
        int n = served(k).size();
        if (n < w.least) return "only who serves " + w.least + " at once (you " + n + ")";
        if (w.most >= 0 && n > w.most) return w.most == 0 ? "only who serves nobody" : "you serve " + n;
        String no = w.marked.startsWith("+") && !passed(k, w.marked) ? "only once " + w.marked.substring(1) : wants(c, w);
        if (no.isEmpty()) no = Quests.where(k, c, w);   // TODO 94
        return no.isEmpty() ? Quests.tired(k, w, c) : no;
    }

    /** A way only while something had not been done ("-name"), and it has: it is not shown any more. */
    static boolean past(Quests.Kept k, Quests.Way w) { return w.marked.startsWith("-") && passed(k, "+" + w.marked.substring(1)) || w.marked.contains(":") && !elsewhere(w.marked); }

    /** The 284th: a mark left in another of the shelter's quests, which may still go on ("sweeper:+map"). */
    private static boolean elsewhere(String marked) { String[] q = marked.split(":", 2); return Quests.kept.stream().anyMatch(k -> k.quest.equals(q[0]) && k.passed.containsKey(q[1])); }

    /** The need of its check: its own number; a taming's by the beast's strength, as every wild animal's ({@link Taming#need}). */
    static int need(Quests.Way w) { return w.kind.equals("tame") ? Taming.need(w.foe) : w.need; }

    /** Is another quest over ("prague"), and did it leave a mark ("prague:+healed") or not leave one ("prague:-left": the lion is not where he was)? */
    static boolean ended(String quest) {
        String[] q = quest.split(":", 2);
        return Quests.kept.stream().anyMatch(k -> k.quest.equals(q[0]) && Quests.over(k, Quests.def(k)) && (q.length < 2 || k.passed.containsKey("+" + q[1].substring(1)) == (q[1].charAt(0) == '+')));
    }

    /** What this way still wants; "" when it can be taken now. */
    static String wants(Character c, Quests.Way w) {
        if (!w.quest.isEmpty() && !ended(w.quest)) {
            String[] q = w.quest.split(":", 2);
            return "not before \"" + (Quests.defs.containsKey(q[0]) ? Quests.defs.get(q[0]).name : q[0]) + "\" is done" + (q.length > 1 ? ", and ended another way" : "");
        }
        if (!w.at.isEmpty() && !at(w.at)) return "in " + w.at + ", in person";
        if (!w.taken.isEmpty()) {
            int[] n = seats(w.taken);
            return n[1] == 0 ? "nobody knows where their seats are" : n[0] > 0 ? "their seats still stand (" + n[0] + " of " + n[1] + ")" : "";
        }
        if (!w.law.isEmpty()) {
            String[] l = w.law.split(":", 2);
            Population pop = Menus.pl == null || Menus.pl.roster == null ? null : Menus.pl.roster.pop;
            if (pop == null || !Society.law(pop, l[0]).equals(l[1])) return "our law first: " + l[0] + ", " + l[1];
        }
        for (var e : w.pays.entrySet()) {
            String[] i = e.getKey().split("\\|");
            int have = Menus.pl == null || Menus.pl.base == null ? 0 : Menus.pl.base.count(i[0], Integer.parseInt(i[1]), 0);
            if (have < e.getValue()) return e.getValue() + " " + i[0] + " " + Rules.roman(Integer.parseInt(i[1])) + " from the store (we have " + have + ")";
        }
        for (var e : w.standing.entrySet()) if (Reputation.of(e.getKey()) < e.getValue())
            return Dears.folk(e.getKey()) + " must think better of you (" + Diplomacy.sign(Reputation.of(e.getKey())) + " of " + Diplomacy.sign(e.getValue()) + ")";
        if (!w.dear.isEmpty() && dear(c, w.dear) == null) return "nobody among them is fond of you (+" + Dears.FOND + ")";
        if (w.radio && inside()) return !Quests.working(Menus.pl, "Radio station") ? "over the radio, and ours does not work" : ShelterAi.radio(Menus.pl.production) ? "" : "over the radio: the communication account operates it (A terminal)";
        if (!w.with.isEmpty() && w.dear.isEmpty() && !with(w.with)) return "with " + Dears.folk(w.with) + " in person, or by radio";
        return "";   // its skill is tried: below the need a roll ({@link Quests#tried})
    }

    /** The shelter's year still runs. */
    private static boolean inside() { return Menus.pl != null && Menus.pl.production != null && Menus.pl.production.prologue; }

    static String label(Character c, Quests.Way w) {
        Dears.Dear d = w.dear.isEmpty() ? null : dear(c, w.dear);
        return (w.button.isEmpty() ? w.text : w.button).replace("{name}", d == null ? "somebody of theirs" : d.name) + (w.skill.isEmpty() ? "" : " (" + w.skill + " " + need(w) + (w.kind.equals("tame") ? ", by its strength" : "") + ")");
    }

    /** A deal struck: its step is passed, and what it brings with it. */
    static String deal(Quests.Kept k, Quests.Stage s, Quests.Way w, Character c) {
        Quests.Def d = Quests.def(k);
        if (!open(k, d).contains(s) || !s.ways.contains(w)) return "! not now";
        String no = wants(k, c, w);
        if (!no.isEmpty()) return "! " + no;
        if (hoursLeft(k, s, w) > 0) return stay(k, s, w, c, w.hours);
        if (w.vote != null) return Election.asked(k, d, s, w, c);
        no = Quests.tried(k, w, c, need(w));
        if (!no.isEmpty()) return no;
        if (w.times > 1) { String one = Quests.once(k, w, c.day()); if (!one.isEmpty()) return one; }   // TODO 94
        if (w.home) k.home = Waters.nearest(Travel.map, Travel.pi, Travel.pj);
        return Quests.stageDone(k, d, s, w, label(c, w));
    }

    /** The step's marks and its way's consequences (from {@link Quests#stageDone}). */
    static void pass(Quests.Kept k, Quests.Def d, Quests.Stage s, Quests.Way w, String how) {
        k.passed.put(s.id, how);
        if (w == null) {   // the GM's button chose no way: a road that opens whichever way was taken opens all the same (the 241st: {@link Roads})
            for (Quests.Way any : s.ways) for (var e : any.toll.entrySet()) if (e.getKey().startsWith(Roads.ROAD)) { Diplomacy.st.tolls.put(e.getKey(), e.getValue()); Diplomacy.save(); }
            return;
        }
        bring(k, d, w, how);
    }

    /** A step with a term: the day it opened is written down; past it, what was put off comes of itself (daily, and after every step). */
    static void terms(Quests.Kept k) {
        Quests.Def d = Quests.def(k);
        if (!is(d)) return;
        int day = today(k.since == Integer.MIN_VALUE ? 0 : k.since);
        for (Quests.Stage s : open(k, d)) if (s.within > 0 && s.late != null) {
            int from = k.opened.computeIfAbsent(s.id, x -> day);
            if (day - from >= s.within) { Quests.stageDone(k, d, s, s.late, "too late"); return; }   // what opens by it has its own turn
        }
    }

    static int daysLeft(Quests.Kept k, Quests.Stage s) { return s.within <= 0 ? 0 : Math.max(0, k.opened.getOrDefault(s.id, today(k.since == Integer.MIN_VALUE ? 0 : k.since)) + s.within - today(k.since == Integer.MIN_VALUE ? 0 : k.since)); }

    static void day() { for (Quests.Kept k : List.copyOf(Quests.kept)) terms(k); }

    /** What a way brings with it. */
    static void bring(Quests.Kept k, Quests.Def d, Quests.Way w, String how) {
        for (String m : served(k)) if (w.served != 0 && m.contains(":")) Reputation.change(m, w.served, "the quest '" + d.name + "'", "the game");
        for (String id : w.passes) k.passed.putIfAbsent(id, how);
        if (!w.says.isEmpty()) k.log.add(Quests.dayTag() + w.says);
        if (!w.owes.isEmpty()) { k.owed.add(w.owes); k.log.add(Quests.dayTag() + "You promised: " + w.owes); Menus.tellGm("the quest '" + d.name + "': they promised " + w.owes); }
        effects(d, w.rep, w.pairs, w.toll);
        if (!w.union.isEmpty()) k.log.add(Quests.dayTag() + Union.found(w.union) + ".");
        if (!w.realm.isEmpty() && !Realm.stands()) k.log.add(Quests.dayTag() + Realm.found(w.realm) + ".");   // TODO 267
        for (Quests.Clean one : w.clean) {
            Quests.Clean n = new Quests.Clean();
            n.place = one.place; n.km = one.km; n.days = one.days; n.worse = one.worse; n.from = Diplomacy.day();
            Diplomacy.st.cleaned.add(n);
        }
        if (!w.clean.isEmpty()) Diplomacy.save();
        for (var e : w.steps.entrySet()) { String m = Peoples.move(e.getKey(), e.getValue()); if (!m.isEmpty()) k.log.add(Quests.dayTag() + m.trim()); }
        if (Menus.pl != null && Menus.pl.base != null) for (var e : w.pays.entrySet()) { String[] i = e.getKey().split("\\|"); Menus.pl.base.takeUnits(i[0], Integer.parseInt(i[1]), 0, e.getValue()); }
        if (w.hands != null && Menus.pl != null && Menus.pl.roster != null) k.log.add(Quests.dayTag() + Joining.arrive(Menus.pl.roster.pop, w.hands.from, w.hands.job, w.hands.n) + ".");
        if (!w.coach.isEmpty() && Menus.pl != null) k.log.add(Quests.dayTag() + ShelterPeople.settled(Menus.pl, w.coach));   // the 280th
        if (!w.chest.isEmpty()) Quests.chest(k, d, w.chest);
        if (Menus.pl != null && Menus.pl.production != null && Menus.pl.base != null) shelter(k, d, w);
        if (w.beast != null && Menus.pl != null && Menus.pl.production != null && Menus.pl.base != null) {
            Production.Beast b = Training.give(Menus.pl.production, Menus.pl.base, Training.own(w.beast), List.of());
            b.name = w.beast.name;
            Menus.pl.production.save();
        }
    }

    /** The 283rd: what a way does to the base it is played in: its groups' feelings, its store, its rooms, its way out. */
    private static void shelter(Quests.Kept k, Quests.Def d, Quests.Way w) {
        FalloutakPlugin pl = Menus.pl;
        if (!w.mood.isEmpty()) { ShelterPeople.feel(pl, k.group, w.mood, w.moodDays, d.name); pl.roster.save(); }
        for (var e : w.brings.entrySet()) { String[] i = e.getKey().split("\\|"); pl.base.addUnits(i[0], Integer.parseInt(i[1]), 1, e.getValue(), i.length > 2 ? List.of(i[2]) : List.of()); }
        if (w.treaty != null) for (String kind : w.treaty.kinds) if (Diplomacy.holds(Diplomacy.US, w.treaty.with, kind) == null && Reputation.of(w.treaty.with) >= Diplomacy.TERMS.get(kind).min()) Diplomacy.sign(Diplomacy.US, w.treaty.with, kind, "the quest '" + d.name + "'");
        if (w.book != null && Hauls.book(pl.production, w.book.title) == null) {
            Hauls.Book b = new Hauls.Book();
            b.title = w.book.title; b.tier = w.book.tier; b.rarity = w.book.rarity; b.kind = w.book.kind; b.skill = w.book.skill; b.from = "the quest '" + d.name + "'";
            pl.production.library.add(b);
            pl.production.save();
        }
        if (w.mend > 0) { for (Production.Building b : pl.production.buildings) if (b.kind.equals(w.building) && !b.site) b.condition = Math.max(b.condition, w.mend); pl.production.save(); }
        if (w.room != null) {
            Production.Space s = w.room.space.isEmpty() ? null : pl.production.space(w.room.space);
            if (s != null) { pl.production.unseal(s); if (!w.room.name.isEmpty()) s.name = w.room.name; }   // the base's own, walled up until now
            else pl.production.addSpace("dug" + pl.production.nextId++, w.room.name, w.room.m2, false, true);
            pl.production.save();
        }
        if (!w.out.isEmpty()) { ShelterAi.st.tunnel = w.out; ShelterAi.save(); }
        if (!w.favour.isEmpty()) Diplomacy.favour(w.favour, Diplomacy.US, 1);
    }

    /** The mark of a voice that hears everything and tells it once a month (255). */
    static final String VOICE = "+voice";
    static void month(java.util.Random rnd) {
        for (Quests.Kept k : Quests.kept) if (k.passed.containsKey(VOICE)) {
            String s = Peoples.tell(rnd);
            if (s != null) { k.log.add(Quests.dayTag() + "The voice: “" + s + ". You did not hear it from me. You did not hear it at all.”"); Quests.save(); }
        }
    }

    static void effects(Quests.Def d, Map<String, Integer> rep, List<Quests.Pair> pairs, Map<String, Double> toll) {
        String why = "the quest '" + d.name + "'";
        for (var e : rep.entrySet()) Reputation.change(e.getKey(), e.getValue(), why, "the game");
        for (Quests.Pair p : pairs) Diplomacy.relate(p.a, p.b, p.by, why, "the game");
        if (!toll.isEmpty()) { Diplomacy.st.tolls.putAll(toll); Diplomacy.save(); }
    }

    // ------------------------------------------------------------------ the journal
    static void page(FalloutakPlugin pl, Player p, Quests.Kept k) {
        Quests.Def d = Quests.def(k);
        Character c = pl.character(p);
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        lines.add(line("What has happened:", NamedTextColor.GRAY));
        for (String s : k.log.subList(Math.max(0, k.log.size() - 8), k.log.size())) lines.add(line(" " + s, NamedTextColor.WHITE));
        for (String o : k.owed) lines.add(line("Promised: " + o, NamedTextColor.LIGHT_PURPLE));
        steps(pl, p, k, d, c, lines, b);
        if (over(k, d)) lines.add(line(d.end.text + " (what follows is the GM's)", NamedTextColor.GOLD));
        if (Works.gm(p)) gm(pl, k, d, b);
        Quests.common(pl, p, k, b);
        Menus.menu(p, d.name, lines, b, Menus::actions);
    }

    /** The steps that stand open, side by side, and their ways. */
    static void steps(FalloutakPlugin pl, Player p, Quests.Kept k, Quests.Def d, Character c, List<Component> lines, List<Ui.Btn> b) {
        List<Quests.Stage> open = open(k, d);
        for (String side : sides(d)) {
            List<Quests.Stage> mine = d.stages.stream().filter(s -> s.side.equals(side)).toList(), now = open.stream().filter(s -> s.side.equals(side)).toList();
            boolean over = mine.stream().allMatch(s -> settled(k, d, s.id));
            if (over && mine.stream().noneMatch(s -> passed(k, s.id))) continue;
            lines.add(line((side.isEmpty() ? "The rest" : side) + (over ? ": settled." : now.isEmpty() ? ": later." : ":"), over ? NamedTextColor.DARK_GREEN : now.isEmpty() ? NamedTextColor.DARK_GRAY : NamedTextColor.GOLD));
            for (Quests.Stage s : now) {
                lines.add(line(" " + s.name + ": " + s.text + (s.within > 0 ? " (" + daysLeft(k, s) + " days left)" : s.until.isEmpty() ? "" : " (while there is time)"), NamedTextColor.YELLOW));
                Speech.listen(pl, k, s.name, b);
                for (Quests.Way w : s.ways) {
                    if (past(k, w)) continue;
                    if (w.kind.equals("hunt")) {
                        String no = huntWants(k, c, w);
                        if (no.isEmpty()) b.add(btn(w.button, w.text, x -> { String r = hunt(pl, x, k, s, w); say(x, r); if (r.startsWith("!")) Quests.page(pl, x, k); }));
                        else lines.add(line("  · " + w.button + ": " + no + ".", NamedTextColor.DARK_GRAY));
                        continue;
                    }
                    if (!w.kind.equals("deal") && !w.kind.equals("tame")) { lines.add(line("  · " + (w.kind.equals("walk") || w.kind.equals("works") ? w.button + ": " + w.text : Quests.label(d, w)) + Quests.progress(k, w) + (Quests.resolves(w) ? "" : " (the GM's call)"), NamedTextColor.WHITE)); Quests.wayButton(pl, p, k, w, b); continue; }
                    String no = wants(k, c, w);
                    double left = hoursLeft(k, s, w);
                    if (!w.pays.isEmpty() && no.isEmpty()) lines.add(line("  · " + label(c, w) + ": it takes " + pays(w) + " from the store.", NamedTextColor.WHITE));
                    if (no.isEmpty() && left > 0) {   // the 243rd: hours beside what shines, its price told first
                        if (!w.whole && left > 1) b.add(btn(label(c, w) + ": an hour", w.text + "; " + Txt.f(w.hours - left) + " of " + Txt.f(w.hours) + " h stayed; " + price(c, w, 1) + Quests.odds(c, w, need(w)), x -> { say(x, stay(k, s, w, pl.character(x), 1)); Speech.after(pl, x, k); }));
                        if (w.whole || left <= 1 || c.glowing() || c.survival.getOrDefault(Rules.Stat.RADS, 0.0) + Core.dose(c, left, w.rads) < Rules.CRISIS_RADS)   // what would kill him is not offered at one press
                            b.add(btn(label(c, w) + ": " + Txt.f(left) + " h", w.text + "; in one go; " + price(c, w, left) + Quests.odds(c, w, need(w)), x -> { say(x, stay(k, s, w, pl.character(x), left)); Speech.after(pl, x, k); }));
                        lines.add(line("  · " + label(c, w) + ": " + Txt.f(left) + " h beside it, " + (w.whole ? "one of you, in one go" : "in turns, as you like") + ": " + price(c, w, left) + ".", NamedTextColor.WHITE));
                    }
                    else if (no.isEmpty()) b.add(btn(label(c, w) + Quests.times(k, w), w.text + Quests.odds(c, w, need(w)) + (w.vote == null ? "" : "; as they stand today: " + Election.poll(w.vote, c)), x -> { say(x, deal(k, s, w, pl.character(x))); Speech.after(pl, x, k); }));
                    else lines.add(line("  · " + label(c, w) + Quests.times(k, w) + ": " + no + ".", NamedTextColor.DARK_GRAY));
                }
            }
        }
        for (Quests.Stage s : d.stages) if (!settled(k, d, s.id) && wait(k, s) > 0 && (!Quests.shared(d) || ready(k, d, s) && s.from == 0)) lines.add(line("On the way here: " + s.side + (wait(k, s) == 1 ? ", tomorrow." : ", in " + wait(k, s) + " days."), NamedTextColor.GRAY));
    }

    /** The GM's buttons on them. */
    static void gm(FalloutakPlugin pl, Quests.Kept k, Quests.Def d, List<Ui.Btn> b) {
            for (Quests.Stage s : open(k, d)) b.add(btn("GM: passed: " + s.name, "the GM's call", x -> { say(x, Quests.stageDone(k, d, s, null, "the GM")); Speech.after(pl, x, k); }));
            if (!k.passed.isEmpty()) b.add(btn("GM: a step back", "undo one that was passed; what it brought stays", x -> Menus.pick(x, "Which one", "", new ArrayList<>(k.passed.keySet()), id -> name(d, id), id -> k.passed.get(id),
                    (y, id) -> { k.passed.remove(id); k.stage = count(k, d); k.log.add(Quests.dayTag() + "(the GM took back: " + name(d, id) + ")"); Quests.save(); Quests.page(pl, y, k); }, y -> Quests.page(pl, y, k))));
            if (!k.owed.isEmpty()) b.add(btn("GM: a promise kept", "it leaves the journal's list", x -> Menus.pick(x, "Which one", "", new ArrayList<>(k.owed), o -> o, o -> "",
                    (y, o) -> { k.owed.remove(o); k.log.add(Quests.dayTag() + "You kept your word: " + o); Quests.save(); Quests.page(pl, y, k); }, y -> Quests.page(pl, y, k))));
    }

    static String pays(Quests.Way w) { return String.join(", ", w.pays.entrySet().stream().map(e -> e.getValue() + " " + e.getKey().replaceAll("\\|.*", "") + " " + Rules.roman(Integer.parseInt(e.getKey().replaceAll(".*\\|", "")))).toList()); }

    static String name(Quests.Def d, String id) { for (Quests.Stage s : d.stages) if (s.id.equals(id)) return s.name; return id; }

    /** Every mark a quest can leave, by a way, its failure, a hunt's end, a term gone by. */
    static Set<String> marks(Quests.Def d) {
        Set<String> m = new LinkedHashSet<>();
        for (Quests.Stage s : d.stages) {
            if (s.late != null) m.addAll(s.late.passes);
            for (Quests.Way w : s.ways) {
                m.addAll(w.passes);
                if (w.fail != null) m.addAll(w.fail.passes);
                for (Quests.Way e : w.ends.values()) m.addAll(e.passes);
            }
        }
        return m;
    }

    /** What does not hold together in an affair's definition (the tests, and the GM's page on loading). */
    static List<String> errors(Quests.Def d) {
        List<String> l = new ArrayList<>();
        Set<String> ids = new LinkedHashSet<>();
        for (Quests.Stage s : d.stages) if (s.id.isEmpty() || !ids.add(s.id)) l.add(d.key + ": a step with no id of its own: " + s.name);
        Set<String> marks = marks(d);
        for (Quests.Stage s : d.stages) {
            if (!s.only.isEmpty() && !marks.contains(s.only)) l.add(d.key + "/" + s.id + ": nothing leaves the mark " + s.only);
            if (s.within > 0 != (s.late != null)) l.add(d.key + "/" + s.id + ": a term and what comes after it belong together");
            for (Quests.Way w : s.ways) if (w.vote != null) { for (var e : w.vote.voters.entrySet()) if (e.getValue() <= 0) l.add(d.key + "/" + s.id + ": nobody knows how many " + e.getKey() + " are"); if (w.vote.rivals.isEmpty() || w.fail == null || !w.fail.closes) l.add(d.key + "/" + s.id + ": a vote wants somebody else who stands, and what comes when he wins"); }
        }
        for (Quests.Stage s : d.stages) for (Quests.Way w : s.ways) if (!w.marked.isEmpty() && !(w.marked.contains(":") ? Quests.defs.containsKey(w.marked.split(":")[0]) && marks(Quests.defs.get(w.marked.split(":")[0])).contains(w.marked.split(":", 2)[1]) : marks.contains("+" + w.marked.substring(1)))) l.add(d.key + "/" + s.id + ": nothing leaves the mark " + w.marked);
        Speech.errors(d.key + "/the end", d.end.speech, marks, l);
        for (Quests.Stage s : d.stages) {
            Speech.errors(d.key + "/" + s.id, s.speech, marks, l);
            Speech.errors(d.key + "/" + s.id, s.answer, marks, l);
            for (Quests.Way w : s.ways) { Speech.errors(d.key + "/" + s.id, w.speech, marks, l); if (w.fail != null) Speech.errors(d.key + "/" + s.id, w.fail.speech, marks, l); }
            if (s.late != null) Speech.errors(d.key + "/" + s.id, s.late.speech, marks, l);
            List<String> named = new ArrayList<>(s.skip);
            for (String a : s.after) named.addAll(List.of(a.split("\\|")));
            if (!s.until.isEmpty()) named.add(s.until);
            for (Quests.Way w : s.ways) { named.addAll(w.passes); for (Quests.Way e : w.ends.values()) named.addAll(e.passes); }
            for (Quests.Way w : s.ways) {
                if (!w.quest.isEmpty()) {
                    String[] q = w.quest.split(":", 2);
                    Quests.Def o = Quests.defs.get(q[0]);
                    if (o == null) l.add(d.key + "/" + s.id + ": no such quest: " + q[0]);
                    else if (q.length > 1 && (q[1].length() < 2 || "+-".indexOf(q[1].charAt(0)) < 0 || !marks(o).contains("+" + q[1].substring(1))))
                        l.add(d.key + "/" + s.id + ": nothing in " + q[0] + " leaves the mark " + q[1]);
                }
                if (!w.law.isEmpty()) { String[] q = w.law.split(":", 2); if (q.length < 2 || !Society.LAWS.getOrDefault(q[0], List.of()).contains(q[1])) l.add(d.key + "/" + s.id + ": no such law: " + w.law); }
                for (String x : w.pays.keySet()) if (!Production.TYPES.containsKey(x.replaceAll("\\|.*", ""))) l.add(d.key + "/" + s.id + ": nothing in the store is called " + x);
            }
            named.removeIf(x -> x.startsWith("+"));   // a mark, no step
            for (String id : named) if (!ids.contains(id)) l.add(d.key + "/" + s.id + ": no step " + id);
            for (Quests.Way w : s.ways) {
                if (w.kind.equals("tame") && Arena.statblock(w.foe) == null) l.add(d.key + "/" + s.id + ": nobody knows what is tamed there (" + w.foe + ")");
                if (w.kind.equals("tame") && w.need != 0) l.add(d.key + "/" + s.id + ": a taming's need comes from the beast's strength, not from the quest");   // the 244th
                if (w.beast != null && Arena.statblock(w.beast.foe) == null) l.add(d.key + "/" + s.id + ": no such beast (" + w.beast.foe + ")");
            }
        }
        if (d.end.beast != null && Arena.statblock(d.end.beast.foe) == null) l.add(d.key + "/the end: no such beast (" + d.end.beast.foe + ")");
        if (d.wild != null && Arena.statblock(d.wild.foe) == null) l.add(d.key + ": nothing to run wild (" + d.wild.foe + ")");
        if (!d.care.until.isEmpty() && !ids.contains(d.care.until)) l.add(d.key + ": its care waits for no step " + d.care.until);
        for (Quests.Stage s : d.stages) for (Quests.Way w : s.ways) {
            if (w.kind.equals("research") && w.card == null) l.add(d.key + "/" + s.id + ": a research way without its card");
            if (w.kind.equals("luck") && w.luck == null) l.add(d.key + "/" + s.id + ": a find by luck, and nothing to find");
        }
        Quests.Kept k = new Quests.Kept();
        for (int i = 0; i <= d.stages.size() && !over(k, d); i++) {   // can it be played to its end, step after step
            List<Quests.Stage> o = open(k, d);
            if (o.isEmpty()) { k.since = Integer.MIN_VALUE; o = open(k, d); }
            if (o.isEmpty()) { l.add(d.key + ": stuck after " + k.passed.keySet()); break; }
            k.passed.put(o.get(0).id, "x");
        }
        return l;
    }
}
