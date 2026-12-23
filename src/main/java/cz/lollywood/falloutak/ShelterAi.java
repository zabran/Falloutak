package cz.lollywood.falloutak;

import com.google.gson.Gson;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.form;
import static cz.lollywood.falloutak.Menus.line;
import static cz.lollywood.falloutak.Menus.say;
import static cz.lollywood.falloutak.Menus.tellGm;

/**
 * TODO 119, THE SHELTER'S AI, getting into its systems and the door (Lore `12-PROLOGUE` §4). The 191st (Marek 12-23): an AI holds only the
 * MACHINES it is wired to, never people (*"unless it sends army of robots with guns ... everyone will ignore it"*), and nothing one can look
 * into or carry (*"if we can look inside, we know"*). So it holds the door (31st: *"The AI holding it closed until hacked could be canon"*),
 * its sensors and the makers' controllers, and it talks. Every number EXAMPLE, the names and the texts mine.
 * <ul>
 *   <li><b>each system is its own hardware and software</b> ({@link #SYSTEMS}), in any order; the need by its tier as a stopped machine's
 *   ({@link Machines#need}: III 40, IV 60), the AI itself 100; whoever has the AI has them all;</li>
 *   <li><b>look it over</b> first (what hardware, which version, what is weak about it), then any of: <b>type its code</b> (it never changes,
 *   each try tells something, more to a better skill, five tries a day), <b>measure</b> it (Engineering reads the code's digits out of its
 *   memory), <b>find</b> a hack for that very version on somebody's computer, or <b>write</b> one (days of work);</li>
 *   <li>a code may be <b>written down</b> somewhere (a search, the manuals of event #46, the GM's own hiding places);</li>
 *   <li>a <b>loyal group</b> may be asked to do any step in a player's place; one step a day each.</li>
 * </ul>
 */
final class ShelterAi {
    private ShelterAi() {}

    /** Czech for an order, a rule, a regulation [the name mine]. */
    static final String NAME = "ŘÁD";
    /** The regulation's days inside (31st: *"survive inside for at least a year"*). */
    static final int YEAR = 365;

    /**
     * A system: its key and name, its hardware, its software's version, the need, its code's digits (0 = a key too long to type), is the code
     * written down somewhere, can its memory be read, does somebody here have a hack for the version, the days it takes to write one, the
     * room it runs ("" none), what it does while it is not theirs, what they get, what they find in it.
     */
    record Sys(String key, String name, String hardware, String software, int need, int digits, boolean note, boolean memory, boolean hack, int days,
               String room, String holds, String opens, String found) {}

    static final String STATION = "station", DOOR = "door", CORE = "core";
    static final List<Sys> SYSTEMS = List.of(
            new Sys(STATION, "The roof station", "a dose meter, a thermometer and two cameras by the antenna mast, one board for all of it", "Hlásič 3.2", 40, 4, false, true, true, 5, "",
                    NAME + " passes on only its own warnings", "the station's own readings: the dose and what the cameras see",
                    "The upper camera has filmed the car park for fourteen years. Nobody ever asked for the pictures."),
            new Sys("water", "The water treatment's controller", "the maker's panel on the filters", "Pramen 5.1", 40, 4, true, true, false, 5, "Water filtration",
                    "it says a fault only when the thing has stopped, and calls the maker's service", "its service pages: faults seen early, their repairs easier",
                    "The filter alarm rings by the contract, after so many hours, whatever the filter looks like."),
            new Sys("air", "The air filtration's controller", "the same maker's panel on the fans", "Dech 5.0", 40, 4, true, true, false, 5, "Air scrubbers",
                    "it says a fault only when the thing has stopped, and calls the maker's service", "its service pages: faults seen early, their repairs easier",
                    "Next service: three years after day D. The invoice is attached."),
            new Sys("reactor", "The reactor's controller", "a sealed cabinet, the maker's seal on every screw", "Jiskra 7.4", 60, 6, false, false, false, 10, "Reactor",
                    "it says a fault only when the thing has stopped, and calls the maker's service", "its service pages: faults seen early, their repairs easier",
                    "Two hundred warnings nobody has read. All but three are about the printer."),
            new Sys(DOOR, "The door's controller", "a plain industrial controller behind a cover in the airlock, older than the shelter", "Vrátný 1.0", 60, 6, false, true, true, 10, "",
                    NAME + " keeps the bolts shut for the regulation's year", "the bolts; the door itself opens only when you agree to it",
                    "Accepted on paper; the inspector did not go down, the stairs were wet. And a note: A year, because nobody lives through the first one out there. If you read this, it is yours to decide."),
            new Sys(CORE, NAME + " itself", "a rack in the command post, its disks encrypted, the key in the board's own memory", NAME + " 2.1", 100, 0, false, true, false, 20, "",
                    "it follows the regulation, whatever happens outside", "everything it is wired to, and the truth instead of the warnings",
                    "THE LIST: 116 names, one for each bed: the councillors, the regional office, the contractor's family. Arrived on day D: none. You are entered as visitors, unannounced."));

    static Sys sys(String key) { for (Sys s : SYSTEMS) if (s.key().equals(key)) return s; return null; }

    // ------------------------------------------------------------------ the state
    /** What they know of a system: looked over; its code (made at the start, never changed); the tries and what each told; the digits read. */
    static final class Case {
        boolean known;
        String code = "", read = "";
        List<String> tries = new ArrayList<>();
        int today;
        long day;
        /** The days of work a hack being written has taken so far. */
        double written;
    }

    static final class State {
        Map<String, Case> cases = new LinkedHashMap<>();
        Set<String> open = new LinkedHashSet<>(), agree = new LinkedHashSet<>();
        /** Whoever has done his step, and the day he did it. */
        Map<String, Long> busy = new LinkedHashMap<>();
        /** The regulation's year has run out and been told. */
        boolean over;
    }

    static State st = new State();
    static Path file;

    static void load(Path folder) {
        file = folder.resolve("shelter-ai.json");
        st = new State();
        if (!Files.isRegularFile(file)) return;
        try { State s = new Gson().fromJson(Store.readText(file), State.class); if (s != null) st = s; } catch (Exception e) { /* a broken file: nothing known yet */ }
        st.open.removeIf(k -> sys(k) == null);   // 0.306.0's floors are gone
    }

    static void save() { if (file != null) Store.save(file, new Gson().toJsonTree(st).getAsJsonObject()); }

    /** The prologue begins or ends. */
    static void reset() { st = new State(); }

    /** The system's case, its code drawn when it is first asked for. */
    static Case at(Sys s, Random rnd) {
        Case c = st.cases.computeIfAbsent(s.key(), k -> new Case());
        if (c.code.length() != s.digits()) {
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < s.digits(); i++) b.append(rnd.nextInt(10));
            c.code = b.toString();
        }
        return c;
    }

    static boolean open(Sys s) { return st.open.contains(s.key()); }

    /** Does the AI still keep this one from them: only while the prologue runs. */
    static boolean holds(Production p, String key) { return p.prologue && !st.open.contains(key); }

    /** They read this room's controller themselves: its faults are seen early (its wear events half as often, their checks {@link #SERVICE} easier). */
    static boolean serviced(String room) { for (Sys s : SYSTEMS) if (!s.room().isEmpty() && s.room().equals(room) && open(s)) return true; return false; }

    static final double SERVICE = 10;

    /** It is theirs; with the AI itself, all it is wired to. */
    static void unlock(Sys s) {
        st.open.add(s.key());
        if (s.key().equals(CORE)) for (Sys o : SYSTEMS) st.open.add(o.key());
    }

    // ------------------------------------------------------------------ the steps ("! why" = it cannot be done; the rest is what came of it)
    /** To see what a machine is takes less than getting into it. */
    static final double LOOK = 20;
    /** A search is Survival (12-12, 18th). */
    static final double SEARCH = 40;
    static final int TRIES = 5;

    static boolean free(String who, long day) { return st.busy.getOrDefault(who, 0L) < day; }

    /** One step a day each. */
    private static void spend(String who, long day) { st.busy.put(who, day); }

    static double lookNeed(Sys s) { return s.need() - LOOK; }

    private static boolean rolls(double skill, double need, Random rnd) { double c = Rules.criticalChance(skill, need); return Rules.sure(c) || rnd.nextDouble() * 100 < c; }

    static final String ONCE = "! one step a day each";
    static String tired(String name) { return "! " + name + " has done a day's work on the systems today"; }

    /** Looked over: the hardware, the software's version, what is weak about it. */
    static String look(Sys s, String who, double cs, long day, Random rnd) {
        Case c = at(s, rnd);
        if (c.known) return "! you know what it is";
        if (!free(who, day)) return ONCE;
        spend(who, day);
        if (!rolls(cs, lookNeed(s), rnd)) return "A day over it, and it is still a box with a cable.";
        c.known = true;
        return s.name() + ": " + weak(s);
    }

    /** What the look tells. */
    static String weak(Sys s) {
        return s.hardware() + "; it runs " + s.software() + ". " + (s.digits() > 0 ? "It asks for a code of " + s.digits() + " digits. " : "It asks for a key nobody types by hand. ")
                + (s.memory() ? "Its memory can be reached with the workshop's instruments. " : "Its memory is sealed: nothing to measure. ")
                + (s.hack() ? "An old, common version: somebody here may have a hack for it. " : "Nobody has a hack for this version: it would have to be written. ")
                + (s.note() ? "The crew used it every day: the code may be written down somewhere." : "");
    }

    /**
     * A code typed: "" = it was right. The code never changes and every answer stays on the page; a better skill reads more out of the answer
     * ({@link #answer}). {@code power}: *Power User*, half the time: twice the tries a day.
     */
    static String type(Sys s, String guess, double cs, long day, boolean power, Random rnd) {
        Case c = at(s, rnd);
        if (!c.known) return "! look it over first: what does it even ask for?";
        if (s.digits() == 0) return "! that key is not typed by hand";
        String g = guess == null ? "" : guess.trim();
        if (!g.matches("\\d{" + s.digits() + "}")) return "! " + s.digits() + " digits";
        if (c.day != day) { c.day = day; c.today = 0; }
        if (c.today >= TRIES * (power ? 2 : 1)) return "! it takes no more codes today";
        c.today++;
        if (g.equals(c.code)) { unlock(s); return ""; }
        String a = g + ": " + answer(c.code, g, cs / s.need());
        c.tries.add(a);
        return a;
    }

    /** What an answer tells: how many digits stand right; from half the need also how many belong elsewhere; from the need on, which ones stand right. */
    static String answer(String code, String guess, double share) {
        int right = 0, all = 0;
        StringBuilder which = new StringBuilder();
        for (int i = 0; i < code.length(); i++) { boolean r = code.charAt(i) == guess.charAt(i); if (r) right++; which.append(which.length() == 0 ? "" : " ").append(r ? guess.charAt(i) : '_'); }
        for (char d = '0'; d <= '9'; d++) { char x = d; all += (int) Math.min(code.chars().filter(q -> q == x).count(), guess.chars().filter(q -> q == x).count()); }
        String n = share >= 1 ? "right: " + which : right + " right";
        return share >= 0.5 ? n + ", " + (all - right) + " more belong elsewhere" : n;
    }

    /** Opened up and measured (Engineering, *"making them work is engineering"*): the digits read out of its memory, all at the need, else a share of them. */
    static String measure(Sys s, String who, double engineering, boolean workshop, long day, Random rnd) {
        Case c = at(s, rnd);
        if (!c.known) return "! look it over first";
        if (!s.memory()) return "! its memory is sealed: nothing to measure";
        if (!workshop) return "! the workshop's instruments are needed (the maintenance workshop is out of order)";
        if (!free(who, day)) return ONCE;
        int k = (int) Math.floor(s.digits() * Math.min(1, engineering / s.need()) + 1e-9);
        if (s.digits() > 0 && k <= c.read.replace("_", "").length()) return "! nothing more to be read with that skill";
        spend(who, day);
        if (s.digits() == 0) {
            if (!rolls(engineering, s.need(), rnd)) return "A day of measuring: the key goes by too fast to be caught whole.";
            unlock(s);
            return "";
        }
        if (k >= s.digits()) { unlock(s); return ""; }
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.digits(); i++) b.append(i < k ? c.code.charAt(i) : '_');
        c.read = b.toString();
        return "Read out of its memory: " + c.read.replace("", " ").trim();
    }

    /** Everybody's computers and disks searched for a hack for this very version. */
    static String find(Sys s, String who, double survival, long day, Random rnd) {
        Case c = at(s, rnd);
        if (!c.known) return "! look it over first: a hack fits one version only";
        if (!s.hack()) return "! nobody has one for " + s.software();
        if (!free(who, day)) return ONCE;
        spend(who, day);
        if (!rolls(survival, SEARCH, rnd)) return "A day over other people's disks: holiday photos.";
        unlock(s);
        return "";
    }

    /** A hack written for it: a day's work of somebody at the need, more the better he is (the crews' own rule, at most x4). */
    static String write(Sys s, String who, double cs, boolean power, long day, Random rnd) {
        Case c = at(s, rnd);
        if (!c.known) return "! look it over first: a hack fits one version only";
        if (!Rules.check(cs, s.need())) return "! writing one needs Computer Science " + s.need();
        if (!free(who, day)) return ONCE;
        spend(who, day);
        c.written += Math.min(4, cs / s.need()) * (power ? 2 : 1);
        if (c.written >= s.days() - 1e-9) { unlock(s); return ""; }
        return "The hack for " + s.software() + ": " + Txt.f(Math.round(c.written * 10) / 10.0) + " of " + s.days() + " days' work done";
    }

    /** The rooms searched for a code written down: one of those the crew used every day; null = nothing found. */
    static Sys notes(String who, double survival, long day, Random rnd) {
        spend(who, day);
        List<Sys> l = SYSTEMS.stream().filter(s -> s.note() && !open(s)).toList();
        if (l.isEmpty() || !rolls(survival, SEARCH, rnd)) return null;
        Sys s = l.get(rnd.nextInt(l.size()));
        unlock(s);
        return s;
    }

    /** The manuals of event #46 have the machines' codes in an appendix. */
    static boolean coded(Sys s) { return ShelterYear.st.codes && !s.room().isEmpty(); }

    // ------------------------------------------------------------------ what it says, and what is so
    /** What the AI says: the dose, always the dose; it only spooks them (31st), nothing follows from it. */
    static String warning(long day) {
        List<String> l = List.of("The dose at the street door is deadly. The regulation recommends sitting down.",
                "No all-clear has been received. Residents are asked not to queue at the door.",
                "The dose at the street door is deadly. This announcement was approved for the whole year.");
        return l.get((int) (day / 7 % l.size()));
    }

    /** What the roof station shows: the dose falls within weeks, the danger is the people (31st: *"a lot people outside with hunger"*). */
    static String outside(long day) {
        return day <= 14 ? "The dose is high and falls every day. Nobody in the street."
                : day <= 60 ? "The dose is down to a small part of the first days'. People everywhere; the shops are empty already."
                : day <= 180 ? "The dose is low. Fewer fires, more people with guns. They fight over a dead horse."
                : day <= YEAR ? "The dose is low. The fields were hardly sown. Fewer people every week; those who are left keep together and are armed."
                : "The dose is low. The car park is empty, the street too.";
    }

    /** A day of the prologue: the regulation's year runs out (the bolts open), or once a week a warning while the door is theirs but the AI is not. */
    static List<String> day(Production p, long day) {
        if (!p.prologue) return List.of();
        if (day > YEAR) {
            if (st.over) return List.of();
            st.over = true;
            unlock(sys(DOOR));
            return List.of("* " + NAME + ": the regulation's year is over. The bolts of the door are open.");
        }
        return st.open.contains(DOOR) && !st.open.contains(CORE) && day % 7 == 0 ? List.of("* " + NAME + " over the speakers: " + warning(day)) : List.of();
    }

    // ------------------------------------------------------------------ the door
    /** What still keeps the door shut (empty = only the players' word). */
    static List<String> bars(Production p) {
        List<String> l = new ArrayList<>();
        if (holds(p, DOOR)) l.add(NAME + " keeps the bolts shut");
        if (p.rubble > 0) l.add(Txt.f(p.rubble) + " m3 of rubble lie in the stairwell (" + (int) Math.ceil(p.rubble / Production.DIG.way_run)
                + " runs of Clear the way in, Work anywhere in the base)");
        return l;
    }

    /** More than half of those who play. */
    static int needed(int players) { return Math.max(1, players / 2 + 1); }

    /** Those whose word counts: the players online, the GM only when alone. */
    static List<Player> voters() {
        List<Player> all = new ArrayList<>(Bukkit.getOnlinePlayers()), l = new ArrayList<>();
        for (Player p : all) if (!Works.gm(p)) l.add(p);
        return l.isEmpty() ? all : l;
    }

    private static int agreed() { int n = 0; for (Player p : voters()) if (st.agree.contains(p.getUniqueId().toString())) n++; return n; }

    static String name(FalloutakPlugin pl, Player p) { String n = pl.character(p).name; return n == null || n.isBlank() ? p.getName() : n; }

    /** A player says yes, or takes it back; at more than half the door opens. Returns what he is told. */
    static String agree(FalloutakPlugin pl, Player p, boolean yes) {
        if (!pl.production.prologue) return "! the door is open already";
        List<String> bars = bars(pl.production);
        if (!bars.isEmpty()) return "! the door does not open: " + String.join("; ", bars);
        String id = p.getUniqueId().toString();
        if (!yes) { st.agree.remove(id); save(); return "You would rather wait."; }
        st.agree.add(id);
        int n = agreed(), need = needed(voters().size());
        if (n < need) {
            save();
            tell(name(pl, p) + " wants the door open: " + n + " of the " + need + " it takes. (The shelter's page → The way out)");
            return "You want the door open.";
        }
        int d = Prologue.day(pl);
        tell("The door opens on day " + d + ". " + Prologue.stop(pl));
        tellGm("the shelter's door opened on day " + d + (d <= YEAR ? ", " + (YEAR + 1 - d) + " days before the regulation's year ends: the first year outside is far harder" : ""));
        return "";
    }

    private static void tell(String s) { for (Player o : Bukkit.getOnlinePlayers()) o.sendMessage(Component.text(s, NamedTextColor.GOLD)); }

    // ------------------------------------------------------------------ who does a step
    /** Who does it: a player, or a group's best in his place. */
    record Hand(String id, String name, String group, Character c) {
        double skill(String s) { return c.skill(s); }
        boolean power() { return c.hasPerk("Power User"); }
    }

    /** `06b`: orders are obeyed from this loyalty on. */
    static final double LOYAL = 20;

    /** The player, then the best loyal group when it is better than he is at that skill. */
    static List<Hand> hands(FalloutakPlugin pl, Player p, String skill) {
        List<Hand> l = new ArrayList<>();
        Hand me = new Hand(p.getUniqueId().toString(), name(pl, p), "", pl.character(p)), best = null;
        l.add(me);
        for (Population.Group g : pl.roster.pop.groups) {
            Character sb = g.faction.isEmpty() && pl.roster.pop.members(g.name) > 0 ? pl.roster.statblock(g.name) : null;
            if (sb == null || Society.loyalty(g, pl.roster.pop.worldHours) < LOYAL || sb.skill(skill) <= me.skill(skill)) continue;
            if (best == null || sb.skill(skill) > best.skill(skill)) best = new Hand("group:" + g.name, "the " + g.name, g.name, sb);
        }
        if (best != null) l.add(best);
        return l;
    }

    private interface Step { String run(Hand h); }

    /** A step's buttons: the player's own, a group's in his place. */
    private static void step(FalloutakPlugin pl, Player p, List<Ui.Btn> b, Sys s, String label, String skill, double need, String tip, Step run) {
        for (Hand h : hands(pl, p, skill)) b.add(btn(label + (h.group().isEmpty() ? "" : " (ask " + h.name() + ")"),
                tip + ": " + (h.group().isEmpty() ? "your " : "their ") + skill + " " + Math.round(h.skill(skill)) + " against " + Txt.f(need) + "; a day's work", x -> {
                    String r = free(h.id(), Prologue.day(pl)) ? run.run(h) : tired(h.name());
                    save();
                    if (r.isEmpty()) done(pl, x, s, h); else say(x, r);
                    system(pl, x, s);
                }));
    }

    /** A system is theirs: told to all, its difficulty's XP to who did it. */
    private static void done(FalloutakPlugin pl, Player x, Sys s, Hand h) {
        long xp = Rules.checkXp(s.need(), false);
        if (h.group().isEmpty()) pl.roster.award(x, xp, s.name()); else pl.roster.pool(h.group(), xp);
        opened(s, h.name());
    }

    static void opened(Sys s, String who) {
        save();
        tell(s.name() + " is yours (" + who + "): " + s.opens() + ". " + s.found());
        tellGm("the shelter's systems: " + s.name() + " opened by " + who);
    }

    // ------------------------------------------------------------------ the pages
    /** The shelter page's lines. */
    static List<String> notices(FalloutakPlugin pl) {
        List<String> l = new ArrayList<>();
        int d = Prologue.day(pl);
        if (!st.open.contains(CORE) && d <= YEAR) l.add(NAME + ": " + warning(d));
        if (st.open.contains(STATION)) l.add("The roof station: " + outside(d));
        return l;
    }

    static void buttons(FalloutakPlugin pl, List<Ui.Btn> b) {
        b.add(btn("What the store holds", "taking stock: every kind of goods by its tier, how long the food lasts", x -> stock(pl, x)));
        b.add(btn("The shelter's systems (" + st.open.size() + " of " + SYSTEMS.size() + " yours)", "what " + NAME + ", the shelter's AI, is wired to: get into the controllers, or into " + NAME + " itself", x -> systems(pl, x)));
        b.add(btn("The way out", "the door: what still keeps it shut, who wants it open", x -> wayOut(pl, x)));
    }

    static void systems(FalloutakPlugin pl, Player p) {
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        lines.add(line(NAME + " runs the shelter's machines by the regulation. It has no hands: whatever people do, it can only talk about it.", NamedTextColor.GOLD));
        for (Sys s : SYSTEMS) {
            lines.add(line((open(s) ? "[yours] " + s.name() + ": " + s.opens() : s.name() + ": " + s.holds()) + ".", open(s) ? NamedTextColor.GREEN : NamedTextColor.GRAY));
            b.add(btn(s.name(), open(s) ? "yours" : at(s, pl.rnd).known ? s.software() + ", need " + s.need() : "nobody has looked at it yet", x -> system(pl, x, s)));
        }
        if (SYSTEMS.stream().anyMatch(s -> s.note() && !open(s))) for (Hand h : hands(pl, p, "Survival"))
            b.add(btn("Search the rooms for a written code" + (h.group().isEmpty() ? "" : " (ask " + h.name() + ")"), "a label in a locker, a pencilled number on a pipe: " + (h.group().isEmpty() ? "your " : "their ")
                    + "Survival " + Math.round(h.skill("Survival")) + " against " + Txt.f(SEARCH) + "; a day's work", x -> {
                long day = Prologue.day(pl);
                if (!free(h.id(), day)) { say(x, tired(h.name())); systems(pl, x); return; }
                Sys s = notes(h.id(), h.skill("Survival"), day, pl.rnd);
                if (s == null) say(x, "Nothing written anywhere today."); else done(pl, x, s, h);
                save();
                systems(pl, x);
            }));
        Menus.menu(p, "The shelter's systems", lines, b, x -> Prologue.menu(pl, x));
    }

    static void system(FalloutakPlugin pl, Player p, Sys s) {
        Case c = at(s, pl.rnd);
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        List<Ui.In> in = new ArrayList<>();
        long day = Prologue.day(pl);
        if (open(s)) {
            lines.add(line("Yours: " + s.opens() + ".", NamedTextColor.GREEN));
            lines.add(line(s.found(), NamedTextColor.GRAY));
            if (s.key().equals(STATION)) lines.add(line(outside(day), NamedTextColor.WHITE));
            Menus.menu(p, s.name(), lines, b, x -> systems(pl, x));
            return;
        }
        lines.add(line("Now " + s.holds() + ".", NamedTextColor.GRAY));
        if (coded(s)) b.add(btn("The code from the manuals", "the appendix of the rooms' manuals has it", x -> { unlock(s); opened(s, "the manuals"); system(pl, x, s); }));
        if (!c.known) {
            lines.add(line("Nobody here knows what it is yet: which hardware, which software, what is weak about it.", NamedTextColor.WHITE));
            step(pl, p, b, s, "Look it over", "Computer Science", lookNeed(s), "its nameplate, its papers, its version", h -> {
                String r = look(s, h.id(), h.skill("Computer Science"), day, pl.rnd);
                if (c.known && s.room().isEmpty() && !s.key().equals(STATION)) tell(NAME + ": somebody is looking at " + (s.key().equals(CORE) ? "me" : "the door's controller") + ". It has been entered in the book of faults.");
                return r;
            });
            Menus.menu(p, s.name(), lines, b, x -> systems(pl, x));
            return;
        }
        lines.add(line(weak(s), NamedTextColor.WHITE));
        if (!c.read.isEmpty()) lines.add(line("Read out of its memory: " + c.read.replace("", " ").trim(), NamedTextColor.AQUA));
        for (String t : c.tries) lines.add(line(t, NamedTextColor.YELLOW));
        if (c.written > 0) lines.add(line("The hack for it: " + Txt.f(Math.round(c.written * 10) / 10.0) + " of " + s.days() + " days' work done.", NamedTextColor.AQUA));
        if (s.digits() > 0) {
            boolean power = pl.character(p).hasPerk("Power User");
            int left = TRIES * (power ? 2 : 1) - (c.day == day ? c.today : 0);
            lines.add(line("The code never changes; each answer tells something, more to a better Computer Science (half the need, the need: " + s.need() + "). Tries left today: " + Math.max(0, left) + ".", NamedTextColor.GRAY));
            in.add(Ui.In.text("code", Component.text("Its code, " + s.digits() + " digits")).initial("").maxLength(s.digits()).build());
            b.add(form("Type the code", "one of today's tries", (v, x) -> {
                String r = type(s, v.getText("code"), pl.character(x).skill("Computer Science"), Prologue.day(pl), pl.character(x).hasPerk("Power User"), pl.rnd);
                save();
                if (r.isEmpty()) done(pl, x, s, hands(pl, x, "Computer Science").get(0)); else say(x, r);
                system(pl, x, s);
            }));
        }
        if (s.memory()) step(pl, p, b, s, "Open it up and measure", "Engineering", s.need(), s.digits() > 0 ? "the digits of its code out of its memory, as many as the skill reaches" : "the key caught as the board reads it",
                h -> measure(s, h.id(), h.skill("Engineering"), workshop(pl.production), day, pl.rnd));
        if (s.hack()) step(pl, p, b, s, "Look for a hack for " + s.software(), "Survival", SEARCH, "on everybody's computers and disks", h -> find(s, h.id(), h.skill("Survival"), day, pl.rnd));
        step(pl, p, b, s, "Write a hack for " + s.software(), "Computer Science", s.need(), s.days() + " days' work in all, less the better one is", h -> write(s, h.id(), h.skill("Computer Science"), h.power(), day, pl.rnd));
        Menus.menu(p, s.name(), lines, in, b, x -> systems(pl, x), 2);
    }

    /** The maintenance workshop stands and works. */
    static boolean workshop(Production p) { for (Production.Building b : p.buildings) if (b.kind.equals("Workshop") && b.condition > 0) return true; return false; }

    /** Taking stock: the store by type and tier (nothing the AI could keep from them: they look inside). */
    static List<String> stock(FalloutakPlugin pl) {
        List<String> l = new ArrayList<>();
        l.add("The food lasts everyone " + Math.round(ShelterYear.days(pl.shelterWorld())) + " days by today's rations; the regulation's year has "
                + Math.max(0, YEAR + 1 - Prologue.day(pl)) + " left.");
        for (String type : Base.types()) {
            StringBuilder s = new StringBuilder();
            for (int t = 1; t <= 4; t++) { int n = ShelterYear.units(pl.base, type, t); if (n > 0) s.append(s.length() == 0 ? "" : " · ").append(Rules.roman(t)).append(" ").append(n); }
            if (s.length() > 0) l.add(type + ": " + s);
        }
        return l;
    }

    private static void stock(FalloutakPlugin pl, Player p) {
        List<Component> lines = new ArrayList<>();
        for (String s : stock(pl)) lines.add(line(s, lines.isEmpty() ? NamedTextColor.GOLD : NamedTextColor.GRAY));
        Menus.menu(p, "What the store holds", lines, List.of(), x -> Prologue.menu(pl, x));
    }

    static void wayOut(FalloutakPlugin pl, Player p) {
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        int d = Prologue.day(pl);
        List<String> bars = bars(pl.production);
        lines.add(line("Day " + d + ". The way out: the airlock, the stairwell, 20 m up to the street.", NamedTextColor.GOLD));
        for (String s : bars) lines.add(line("Shut: " + s + ".", NamedTextColor.RED));
        if (holds(pl.production, DOOR)) lines.add(line("By the regulation the bolts open in " + Math.max(0, YEAR + 1 - d) + " days.", NamedTextColor.GRAY));
        for (String n : notices(pl)) lines.add(line(n, NamedTextColor.AQUA));
        if (bars.isEmpty()) {
            int need = needed(voters().size());
            boolean mine = st.agree.contains(p.getUniqueId().toString());
            lines.add(line("Nothing keeps it shut but you: " + agreed() + " of the " + need + " it takes want it open. Once open, the shelter's year is over.", NamedTextColor.WHITE));
            if (!mine) b.add(btn("Open the door", "your word; it opens when more than half of the players online want it", x -> { String r = agree(pl, x, true); if (r.isEmpty()) Menus.actions(x); else { say(x, r); wayOut(pl, x); } }));
            else b.add(btn("Rather wait", "take your word back", x -> { say(x, agree(pl, x, false)); wayOut(pl, x); }));
        }
        Menus.menu(p, "The way out", lines, b, x -> Prologue.menu(pl, x));
    }

    /** The GM's: every code (to hide it in the shelter's build, on a body, in somebody's head), the players' own way in, the rubble. */
    static void gmButtons(FalloutakPlugin pl, List<Component> lines, List<Ui.Btn> b) {
        StringBuilder codes = new StringBuilder();
        for (Sys s : SYSTEMS) if (s.digits() > 0) codes.append(codes.length() == 0 ? "" : ", ").append(s.key()).append(" ").append(at(s, pl.rnd).code);
        save();
        lines.add(line("The systems' codes, to hide where you like: " + codes + ". Theirs: " + (st.open.isEmpty() ? "none" : String.join(", ", st.open)) + "; " + Txt.f(Math.max(0, pl.production.rubble))
                + " m3 of rubble in the way in", NamedTextColor.GRAY));
        for (Sys s : SYSTEMS) if (!open(s)) b.add(btn("Theirs by their own way: " + s.name(), "cut out, talked out of somebody, tricked: whatever they did, it worked", x -> { unlock(s); opened(s, "their own way"); Prologue.gmMenu(pl, x); }));
        if (pl.production.rubble > 0) b.add(btn("The way in is clear", "the rubble gone by the players' own way", x -> { pl.production.rubble = 0; pl.production.save(); Prologue.gmMenu(pl, x); }));
    }
}
