package cz.lollywood.falloutak;

import com.google.gson.Gson;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.line;
import static cz.lollywood.falloutak.Menus.say;
import static cz.lollywood.falloutak.Menus.tellGm;

/**
 * TODO 119, THE SHELTER'S AI, its hacking and the door (Lore `12-PROLOGUE` §4; Marek 12-13, 30th: *"they try to take stock of the situation,
 * which may be to some extend prevented by the shelter AI - so hacking part"*; *"open the door, which only players can choose to and at any
 * time"*; 31st: *"The AI holding it closed until hacked could be canon"*, *"maybe just AI spooking them that it is dangerous would be
 * enough"*, *"the way in may be caved a bit and needs to be digged out"*). Every number EXAMPLE, the name and the texts mine.
 * <ul>
 *   <li><b>four floors</b>, one after the other (Cyberpunk RED's architecture) at Fallout 3's terminal tiers, Computer Science 25 / 50 / 75 /
 *   100: the register (what the store holds), the stores' locks (goods out of it, builds and digging), the commander's record (who leads),
 *   the door;</li>
 *   <li><b>a check is sure at the need</b> (11-14); below it a player may try (11-29): the terminal's word guess (Fallout 3), its words and
 *   tries set so that a careful guesser gets in as often as his skill ÷ the need ({@link #TABLE}, simulated); out of tries it locks for 1,
 *   3, then 7 days, never for good;</li>
 *   <li><b>other ways</b>: a loyal group whose statblock reaches the need, the operator's code of event #46 (the first two floors), the
 *   GM's button for the players' own idea, and the regulation's year running out;</li>
 *   <li>it never touches the food (31st: *"all food is brought and cooked by humans"*): the meals, the upkeep, the repairs, the infirmary
 *   and the events' repairs draw on the store as before.</li>
 * </ul>
 */
final class ShelterAi {
    private ShelterAi() {}

    /** Czech for an order, a rule, a regulation: the provozní řád is what it was given to keep [the name mine]. */
    static final String NAME = "ŘÁD";
    /** The regulation's days inside (31st: *"survive inside for at least a year"*). */
    static final int YEAR = 365;

    /** A floor: its key, name, Computer Science need, its words' letters; what it holds, what it opens, the file found on it. */
    record Floor(String key, String name, int need, int letters, String holds, String opens, String file) {}

    static final String REGISTER = "register", STORES = "stores", COMMANDER = "commander", DOOR = "door";
    static final List<Floor> FLOORS = List.of(
            new Floor(REGISTER, "The register", 25, 5, "What the store holds is not for visitors.",
                    "the count of the store: what is there and how long the food lasts",
                    "THE LIST. 116 names, one for each bed: the councillors, the regional office, the contractor's family. Arrived on day D: none. "
                            + "Those inside are entered as visitors, unannounced. A visitor gets a bunk, three meals and no information."),
            new Floor(STORES, "The stores' locks", 50, 7, "The store issues meals, medicine and spare parts for the rooms; nothing to visitors, no material for building.",
                    "the store's chests, the builds, the digging and every other job",
                    "THE LOCKS. Each exception goes to the contractor's office in Prague, for approval within 30 working days. The first request, for "
                            + "light bulbs, was sent on day 2. The line has been dead since day D. The system waits, as the regulation asks."),
            new Floor(COMMANDER, "The commander's record", 75, 9, "The shelter's commander is appointed by the system.",
                    "the record of who commands the shelter: write in whom you want",
                    "THE COMMANDER. The regulation asks for the most qualified person present. The form has one criterion: the lowest price "
                            + "offered. One person filled the form in."),
            new Floor(DOOR, "The door", 100, 11, "The door opens after a year by the regulation, or at the ministry's all-clear.",
                    "the door's lock; the door itself opens only when you agree to it",
                    "THE DOOR. Accepted on paper two years before day D; the inspector did not go down, the stairs were wet. A note by whoever wrote "
                            + "the rule: A year, because nobody lives through the first one out there. If you read this, you got past everything I "
                            + "wrote. Then it is yours to decide."));

    static Floor floor(String key) { for (Floor f : FLOORS) if (f.key().equals(key)) return f; return null; }

    // ------------------------------------------------------------------ the words
    /** The words of each length [mine]. */
    static final Map<Integer, List<String>> WORDS = Map.of(
            5, words("ALARM BADGE BLAST BOARD BREAD CABLE CHECK CLOCK COUNT COURT CROWD DAILY DEPTH DRAIN DUCTS ENTRY FIRST FLOOD FLOOR FORMS GUARD "
                    + "GUEST HOURS INDEX ISSUE LABEL LEVEL LIGHT LIMIT LISTS METER NIGHT NORMS OFFER ORDER PANEL PAPER PLANS POWER QUIET QUOTA RADIO "
                    + "RATIO RIGHT ROOMS RULES SCALE SHAFT SHIFT SLEEP STAFF STAMP STOCK STORE STRIP TABLE TITLE TOTAL VALVE VOTES WATCH WATER"),
            7, words("ACCOUNT ADDRESS AIRLOCK ARCHIVE ARRIVAL BALANCE BATTERY BLANKET CABINET CANTEEN CAPTAIN CEILING CHAMBER CIRCUIT CLEANER COMMAND "
                    + "CONCERT CONTROL COUNCIL COUNTER CURRENT CUSTODY DEFENCE DEPOSIT DISPLAY DRAWING ECONOMY ELEMENT EVENING EXPENSE FACTORY FAILURE "
                    + "FITTING FREEZER GENERAL GRAVITY HANDLES HEATING HOLIDAY INSPECT INVOICE JANITOR JOURNAL KITCHEN LANTERN LICENCE LOCKERS MACHINE "
                    + "MANAGER MEASURE MEETING MESSAGE MINUTES MONITOR OFFICER OUTLETS PACKAGE PASSAGE PAYMENT PERMITS PRESENT PROGRAM PROJECT REACTOR "
                    + "RECEIPT RESERVE SECTION SERVICE SHELTER STORAGE SUPPORT TRAFFIC WARNING WINDOWS"),
            9, words("ALLOCATED AUTHORITY BLUEPRINT CERTIFIED CHEMICALS CIVILIANS CLEARANCE COLLECTED COMMANDER COMMITTEE COMPLAINT CONDITION CONTAINER "
                    + "CORRECTED DEPARTURE DETECTORS DIRECTIVE DOCUMENTS EMERGENCY EMPLOYEES EQUIPMENT ESSENTIAL EXECUTIVE EXEMPTION EXTENSION FOLLOWING "
                    + "FREQUENCY GENERATOR GUARANTEE HOUSEHOLD IDENTICAL INSPECTOR INSTALLED INSURANCE INVENTORY LIABILITY MACHINERY MANDATORY MECHANISM "
                    + "MINISTERS NECESSARY OCCUPANTS OPERATION OPERATORS PARAGRAPH PERMANENT PERSONNEL PRESIDENT PROCEDURE PROTECTED PROVISION QUESTIONS "
                    + "RADIATION REFERENCE REGISTERS REGULATED REMAINING RESIDENTS RESPONDED SCHEDULED SECRETARY SIGNATURE SITUATION STATEMENT STRUCTURE "
                    + "TECHNICAL TEMPORARY TREATMENT UNDERPASS VENTILATE VOLUNTEER WAREHOUSE"),
            11, words("APPLICATION APPOINTMENT ARRANGEMENT CALCULATION CATASTROPHE CERTIFICATE CIRCULATION COEFFICIENT COMBINATION COMMISSIONS "
                    + "CONCESSIONS CONTAINMENT CONTRACTORS CONVENTIONS COOPERATION CORPORATION DECLARATION DESCRIPTION DESIGNATION DESTINATION DEVELOPMENT "
                    + "DISPOSITION DISTRIBUTED ELECTRICITY ENFORCEMENT ENGINEERING ENVIRONMENT ESTABLISHED EXPLANATION EXPLORATION FOUNDATIONS GOVERNMENTS "
                    + "IMMEDIATELY IMPROVEMENT INDEPENDENT INFORMATION INSPECTIONS INSTITUTION INSTRUCTION LEGISLATION MAINTENANCE NEGOTIATION OBSERVATION "
                    + "OPPORTUNITY PARTICIPANT PERFORMANCE PERMISSIONS POSSIBILITY PREPARATION PRODUCTIONS PROGRESSIVE PROPOSITION RECOGNITION RECOMMENDED "
                    + "REGULATIONS REPLACEMENT REQUIREMENT RESERVATION RESIDENTIAL RESPONSIBLE RESTORATION RESTRICTION SUPERVISION TEMPERATURE TRANSACTION "
                    + "UNAVAILABLE VENTILATION"));

    private static List<String> words(String s) { return List.of(s.split(" ")); }

    /**
     * {tries, words} by the letters and the tenths of skill ÷ need (0.1 … 0.9): so many that one who always guesses a word fitting every
     * answer so far gets in about that often (6,000 plays each, 1-4 tries, 4-20 words; the test plays it again).
     */
    static final Map<Integer, int[][]> TABLE = Map.of(
            5, new int[][]{{1, 9}, {2, 18}, {2, 12}, {2, 8}, {3, 16}, {3, 12}, {4, 20}, {4, 15}, {4, 9}},
            7, new int[][]{{1, 9}, {2, 20}, {2, 13}, {2, 9}, {2, 7}, {3, 16}, {3, 12}, {3, 9}, {4, 14}},
            9, new int[][]{{1, 8}, {1, 5}, {2, 15}, {2, 11}, {2, 8}, {3, 20}, {3, 15}, {3, 11}, {4, 20}},
            11, new int[][]{{1, 9}, {1, 5}, {2, 19}, {2, 15}, {2, 10}, {2, 8}, {2, 6}, {3, 18}, {3, 11}});

    /** The tenth of skill ÷ need a board is made for, 1 … 9. */
    static int tenth(Floor f, double skill) { return (int) Math.max(1, Math.min(9, Math.round(10 * skill / f.need()))); }

    /** How many letters stand in the right place. */
    static int likeness(String a, String b) {
        int n = 0;
        for (int i = 0; i < Math.min(a.length(), b.length()); i++) if (a.charAt(i) == b.charAt(i)) n++;
        return n;
    }

    // ------------------------------------------------------------------ the state
    /** A terminal session that stands until it is won or lost (leaving it keeps it). */
    static final class Board { String password = ""; int tries; List<String> words = new ArrayList<>(), guesses = new ArrayList<>(); }

    static final class State {
        Set<String> open = new LinkedHashSet<>(), retried = new LinkedHashSet<>(), agree = new LinkedHashSet<>();
        Map<String, Board> boards = new LinkedHashMap<>();
        Map<String, Integer> lockouts = new LinkedHashMap<>();
        Map<String, Double> until = new LinkedHashMap<>();
        /** The regulation's year has run out and been told. */
        boolean over;
    }

    /** The days the terminal stays locked after the first, the second, any later lost session. */
    static final double[] LOCK = {1, 3, 7};
    static State st = new State();
    static Path file;

    static void load(Path folder) {
        file = folder.resolve("shelter-ai.json");
        st = new State();
        if (!Files.isRegularFile(file)) return;
        try { State s = new Gson().fromJson(Store.readText(file), State.class); if (s != null) st = s; } catch (Exception e) { /* a broken file: locked anew */ }
    }

    static void save() { if (file != null) Store.save(file, new Gson().toJsonTree(st).getAsJsonObject()); }

    /** The prologue begins or ends. */
    static void reset() { st = new State(); }

    /** Does the system still hold this floor: only while the prologue runs. */
    static boolean holds(Production p, String key) { return p.prologue && !st.open.contains(key); }

    /** The rooms whose jobs the regulation serves itself. */
    static final Set<String> SERVED = Set.of("Kitchen", "Infirmary");

    /** Why this job may not start now (null = it may): the stores' locks give out no material. */
    static String refuses(Production p, Production.Recipe r) {
        if (r == null || r.inputs.isEmpty() || SERVED.contains(r.building) || !holds(p, STORES)) return null;
        return NAME + " keeps the store locked: no material for " + r.name + " (the shelter's page → " + NAME + "'s terminal)";
    }

    /** Why nothing may be taken out of the store by hand (null = it may). */
    static String shut(Production p) {
        return holds(p, STORES) ? NAME + " keeps the store locked: nothing is issued to visitors (the shelter's page → " + NAME + "'s terminal)" : null;
    }

    /** The first floor still shut, null when none is. */
    static Floor next() { for (Floor f : FLOORS) if (!st.open.contains(f.key())) return f; return null; }

    // ------------------------------------------------------------------ the hack
    /** The operator's code opens the operator's floors, not the regulation's. */
    static boolean coded(Floor f) { return ShelterYear.st.codes && FLOORS.indexOf(f) < 2; }

    /** Hours until the terminal takes another session, 0 when it does. */
    static double wait(Floor f, double now) { return Math.max(0, st.until.getOrDefault(f.key(), 0.0) - now); }

    /**
     * Somebody sits down at a floor: "" when it opened (his skill reaches the need), "! why" when he cannot, or null when it comes to
     * guessing: the {@link Board} stands ready.
     */
    static String enter(Floor f, double skill, double now, Random rnd) {
        if (st.open.contains(f.key())) return "! that floor is open already";
        if (f != next()) return "! " + next().name() + " comes first";
        if (Rules.check(skill, f.need())) { unlock(f); return ""; }
        double w = wait(f, now);
        if (w > 0) return "! the terminal is locked for " + hours(w);
        if (st.boards.get(f.key()) == null) st.boards.put(f.key(), board(f, skill, rnd));
        return null;
    }

    static Board board(Floor f, double skill, Random rnd) {
        int[] t = TABLE.get(f.letters())[tenth(f, skill) - 1];
        List<String> all = new ArrayList<>(WORDS.get(f.letters()));
        java.util.Collections.shuffle(all, rnd);
        Board b = new Board();
        b.tries = t[0];
        b.words.addAll(all.subList(0, t[1]));
        b.password = b.words.get(rnd.nextInt(b.words.size()));
        java.util.Collections.sort(b.words);
        return b;
    }

    /**
     * A word tried: "" when it was the password (the floor opens), else what the terminal says. Out of tries it locks; {@code second} the
     * one who has *Power User* (*"a failed one may be retried once"*, half the time): one more session a floor, then half the lock.
     */
    static String guess(Floor f, String word, String id, boolean second, double now) {
        Board b = st.boards.get(f.key());
        if (b == null || !b.words.contains(word) || b.guesses.contains(word)) return "! no such word on the screen";
        if (word.equals(b.password)) { unlock(f); return ""; }
        b.guesses.add(word);
        b.tries--;
        if (b.tries > 0) return word + ": " + likeness(word, b.password) + " of " + f.letters() + " letters right, " + b.tries + (b.tries == 1 ? " try" : " tries") + " left";
        st.boards.remove(f.key());
        if (second && st.retried.add(id + ":" + f.key())) return word + ": wrong. The session is lost, but you know a way back in (Power User): start again";
        int n = st.lockouts.merge(f.key(), 1, Integer::sum);
        double h = 24 * LOCK[Math.min(n, LOCK.length) - 1] * (second ? 0.5 : 1);
        st.until.put(f.key(), now + h);
        return word + ": wrong. The terminal locks for " + hours(h);
    }

    static String hours(double h) { return h >= 48 ? Txt.f(Math.round(h / 24 * 10) / 10.0) + " days" : Math.round(Math.max(1, h)) + " h"; }

    /** A floor opens, whatever did it. */
    static void unlock(Floor f) {
        st.open.add(f.key());
        st.boards.remove(f.key());
        st.until.remove(f.key());
    }

    // ------------------------------------------------------------------ the year
    /** What the AI says of the outside, by the day: it only spooks them (31st); it never forces, nothing else follows from it. */
    static String warning(long day) {
        List<String> l = day <= 60 ? List.of("The dose at the street door is deadly. The regulation recommends sitting down.",
                "Outside: ash and fires, no all-clear. Residents are asked not to queue at the door.",
                "The camera above the entrance shows nobody. The system does not call that a good sign.")
                : day <= 180 ? List.of("A crowd at the shopping centre again, all hungry. The shops above are empty; our store is not.",
                "Shots outside on four nights this week.", "The street camera counts smoke from eleven fires. Nobody puts them out.")
                : List.of("There was no harvest. Those outside eat what they find, and a lit door is found first.",
                "The crowd is smaller every week. They did not go home.",
                "The system has computed how an early departure ends. It would rather not say.");
        return l.get((int) (day / 7 % l.size()));
    }

    /** A day of the prologue: the regulation's year runs out (every floor opens), or a week's warning once the door is theirs. */
    static List<String> day(Production p, Population pop, long day) {
        if (!p.prologue) return List.of();
        if (day > YEAR) {
            if (st.over) return List.of();
            st.over = true;
            for (Floor f : FLOORS) unlock(f);
            appointerGone(pop);
            return List.of("* " + NAME + ": the regulation's year is over. The register, the stores, the commander's record and the door are released.");
        }
        return st.open.contains(DOOR) && day % 7 == 0 ? List.of("* " + NAME + " over the speakers: " + warning(day)) : List.of();
    }

    /** `06b` §5: an appointed leader's government loses its appointer: −20 more on every group. */
    static void appointerGone(Population pop) { if (pop.government.equals("appointed")) pop.appointerGone = true; }

    // ------------------------------------------------------------------ the door
    /** What still keeps the door shut (empty = only the players' word). */
    static List<String> bars(Production p) {
        List<String> l = new ArrayList<>();
        if (holds(p, DOOR)) l.add(NAME + " holds the lock");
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

    /** A player says yes, or takes it back; at more than half the door opens. Returns what he is told. */
    static String agree(FalloutakPlugin pl, Player p, boolean yes) {
        if (!pl.production.prologue) return "! the door is open already";
        List<String> bars = bars(pl.production);
        if (!bars.isEmpty()) return "! the door does not open: " + String.join("; ", bars);
        String id = p.getUniqueId().toString(), who = pl.character(p).name == null ? p.getName() : pl.character(p).name;
        if (!yes) { st.agree.remove(id); save(); return "You would rather wait."; }
        st.agree.add(id);
        int n = agreed(), need = needed(voters().size());
        if (n < need) {
            save();
            tell(who + " wants the door open: " + n + " of the " + need + " it takes. (The shelter's page → The way out)");
            return "You want the door open.";
        }
        int d = Prologue.day(pl);
        String end = Prologue.stop(pl);
        tell("The door opens on day " + d + ". " + (d <= YEAR ? NAME + ": noted, against the recommendation. " : NAME + ": the register is closed. ") + end);
        tellGm("the shelter's door opened on day " + d + (d <= YEAR ? ", " + (YEAR + 1 - d) + " days before the regulation's year ends: the first year outside is far harder" : ""));
        return "";
    }

    private static void tell(String s) { for (Player o : Bukkit.getOnlinePlayers()) o.sendMessage(Component.text(s, NamedTextColor.GOLD)); }

    // ------------------------------------------------------------------ the pages
    /** The shelter page's lines: what the system still holds, its warning once the door is theirs. */
    static List<String> notices(FalloutakPlugin pl) {
        List<String> l = new ArrayList<>();
        for (Floor f : FLOORS) if (holds(pl.production, f.key())) l.add(f.holds());
        if (!holds(pl.production, DOOR) && !st.over) l.add(warning(Prologue.day(pl)));
        l.add("Report every fault to the maintenance workshop.");
        return l;
    }

    static void buttons(FalloutakPlugin pl, List<Ui.Btn> b) {
        b.add(btn(NAME + "'s terminal (" + st.open.size() + " of " + FLOORS.size() + " floors open)", "the shelter's management system in the command post: get into it by Computer Science", x -> terminal(pl, x)));
        if (!holds(pl.production, REGISTER)) b.add(btn("What the store holds", "taking stock: every kind of goods by its tier, how long the food lasts", x -> stock(pl, x)));
        b.add(btn("The way out", "the door: what still keeps it shut, who wants it open", x -> wayOut(pl, x)));
    }

    /** The odds shown: sure at the need, else what the board is made for. */
    static String odds(Floor f, double skill) { return Rules.check(skill, f.need()) ? "sure" : "about " + tenth(f, skill) * 10 + " % for a careful guesser"; }

    static void terminal(FalloutakPlugin pl, Player p) {
        double now = pl.roster.pop.worldHours, cs = pl.character(p).skill("Computer Science");
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        lines.add(line(NAME + ", the shelter's management system. Financed from EU funds. Visitors inside: " + pl.roster.pop.total() + "; persons on the list: 0.", NamedTextColor.GREEN));
        for (Floor f : FLOORS) lines.add(line((st.open.contains(f.key()) ? "[open] " : "[locked] ") + f.name() + " (Computer Science " + f.need() + "): " + f.opens(),
                st.open.contains(f.key()) ? NamedTextColor.GREEN : NamedTextColor.GRAY));
        Floor f = next();
        if (f != null) {
            double w = wait(f, now);
            if (w > 0) lines.add(line("The terminal is locked for " + hours(w) + " more: a session was lost. Whoever reaches " + f.need() + " gets in anyway.", NamedTextColor.RED));
            b.add(btn("Get into: " + f.name(), "your Computer Science " + Math.round(cs) + " against " + f.need() + ": " + odds(f, cs)
                    + (st.boards.containsKey(f.key()) ? "; a session stands open" : ""), x -> sit(pl, x, f)));
            if (coded(f)) b.add(btn("The operator's code: " + f.name(), "from the appendix of the rooms' manuals", x -> { unlock(f); opened(pl, f, "the operator's code"); terminal(pl, x); }));
            for (Population.Group g : pl.roster.pop.groups) {
                Character sb = g.faction.isEmpty() && pl.roster.pop.members(g.name) > 0 ? pl.roster.statblock(g.name) : null;
                if (sb == null || !Rules.check(sb.skill("Computer Science"), f.need())) continue;
                if (Society.loyalty(g, now) < LOYAL) {
                    lines.add(line("The " + g.name + " could do it (Computer Science " + Math.round(sb.skill("Computer Science")) + "), but they do not take your orders: loyalty "
                            + Math.round(Society.loyalty(g, now)) + " of " + Txt.f(LOYAL) + ".", NamedTextColor.YELLOW));
                    continue;
                }
                b.add(btn("Have the " + g.name + " do it: " + f.name(), "their Computer Science " + Math.round(sb.skill("Computer Science")) + " reaches " + f.need() + "; the XP is theirs", x -> {
                    unlock(f);
                    pl.roster.pool(g.name, Rules.checkXp(f.need(), false));
                    opened(pl, f, "the " + g.name);
                    terminal(pl, x);
                }));
            }
        }
        if (!holds(pl.production, COMMANDER) && pl.roster.pop.government.equals("appointed")) b.add(btn("The commander's record: " + (pl.roster.pop.leader.isEmpty() ? "nobody" : pl.roster.pop.leader),
                "write in who commands the shelter; a commander by a hacked record has no right of his own: every group −30 (06b)", x -> commander(pl, x)));
        if (!st.open.isEmpty()) b.add(btn("Read the files", "what the open floors held", x -> files(pl, x)));
        Menus.menu(p, NAME + "'s terminal", lines, b, x -> Prologue.menu(pl, x));
    }

    /** `06b`: orders are obeyed from this loyalty on. */
    static final double LOYAL = 20;

    private static void sit(FalloutakPlugin pl, Player p, Floor f) {
        String r = enter(f, pl.character(p).skill("Computer Science"), pl.roster.pop.worldHours, pl.rnd);
        if (r == null) { save(); screen(pl, p, f); return; }
        if (r.isEmpty()) won(pl, p, f); else say(p, r);
        terminal(pl, p);
    }

    private static void won(FalloutakPlugin pl, Player p, Floor f) {
        opened(pl, f, pl.character(p).name == null ? p.getName() : pl.character(p).name);
        pl.roster.award(p, Rules.checkXp(f.need(), false), NAME + "'s terminal: " + f.name());
    }

    /** What an opened floor changes, told to all. */
    static void opened(FalloutakPlugin pl, Floor f, String who) {
        if (f.key().equals(COMMANDER)) { appointerGone(pl.roster.pop); pl.roster.save(); }
        save();
        tell(NAME + ": " + f.name() + " is open (" + who + "): " + f.opens() + ".");
        tellGm("the shelter's AI: " + f.name() + " opened by " + who);
    }

    /** The word guess: the words as buttons, each guess with its letters in the right place. */
    static void screen(FalloutakPlugin pl, Player p, Floor f) {
        Board s = st.boards.get(f.key());
        if (s == null) { terminal(pl, p); return; }
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        lines.add(line("One of these words is the password. A wrong one tells how many of its letters stand in the right place.", NamedTextColor.GREEN));
        lines.add(line("Tries left: " + "■ ".repeat(s.tries).trim() + " (" + s.tries + "); then the terminal locks. Leaving keeps the session as it stands.", NamedTextColor.GREEN));
        for (String g : s.guesses) lines.add(line(g + ": " + likeness(g, s.password) + " of " + f.letters() + " letters right", NamedTextColor.YELLOW));
        for (String w : s.words) if (!s.guesses.contains(w)) b.add(new Ui.Btn(w, "try it", 100, (v, x) -> {
            String r = guess(f, w, x.getUniqueId().toString(), pl.character(x).hasPerk("Power User"), pl.roster.pop.worldHours);
            if (r.isEmpty()) { won(pl, x, f); terminal(pl, x); return; }
            save();
            say(x, r);
            if (st.boards.containsKey(f.key())) screen(pl, x, f); else { if (wait(f, pl.roster.pop.worldHours) > 0) tellGm("the shelter's AI locked its terminal after " + x.getName()); terminal(pl, x); }
        }));
        Menus.menu(p, NAME + " · " + f.name(), lines, List.of(), b, x -> terminal(pl, x), 4);
    }

    private static void files(FalloutakPlugin pl, Player p) {
        List<Component> lines = new ArrayList<>();
        for (Floor f : FLOORS) if (st.open.contains(f.key())) lines.add(line(f.file(), NamedTextColor.GREEN));
        Menus.menu(p, NAME + "'s files", lines, List.of(), x -> terminal(pl, x));
    }

    private static void commander(FalloutakPlugin pl, Player p) {
        List<String> people = new ArrayList<>();
        for (Player o : Bukkit.getOnlinePlayers()) { String n = pl.character(o).name; if (n != null && !n.isBlank()) people.add(n); }
        for (Population.Person m : pl.roster.pop.people) if (!m.captive && !m.machine && !m.group.isBlank()) people.add(m.name);
        Menus.pick(p, "The commander's record", people.isEmpty() ? "Nobody has a name yet." : "Whose name stands there. The system obeys the record; the people need not.", people, s -> s,
                s -> "Leadership " + Math.round(pl.skillOf(s, "Leadership")), (x, s) -> {
                    pl.roster.pop.leader = s;
                    pl.roster.save();
                    tell(NAME + ": the commander of the shelter is " + s + ". The record has been corrected.");
                    tellGm("the shelter's commander is now " + s + " (" + x.getName() + " at the terminal)");
                    terminal(pl, x);
                }, x -> terminal(pl, x));
    }

    /** Taking stock: the store by type and tier. */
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
        if (holds(pl.production, DOOR)) lines.add(line("By the regulation it opens in " + Math.max(0, YEAR + 1 - d) + " days.", NamedTextColor.GRAY));
        else if (d <= YEAR) lines.add(line(NAME + ": " + warning(d), NamedTextColor.AQUA));
        if (bars.isEmpty()) {
            int need = needed(voters().size());
            boolean mine = st.agree.contains(p.getUniqueId().toString());
            lines.add(line("Nothing keeps it shut but you: " + agreed() + " of the " + need + " it takes want it open. Once open, the shelter's year is over.", NamedTextColor.WHITE));
            if (!mine) b.add(btn("Open the door", "your word; it opens when more than half of the players online want it", x -> { String r = agree(pl, x, true); if (r.isEmpty()) Menus.actions(x); else { say(x, r); wayOut(pl, x); } }));
            else b.add(btn("Rather wait", "take your word back", x -> { say(x, agree(pl, x, false)); wayOut(pl, x); }));
        }
        Menus.menu(p, "The way out", lines, b, x -> Prologue.menu(pl, x));
    }

    /** The GM's: the players' own way in counts (the open solution, 31st), the rubble too. */
    static void gmButtons(FalloutakPlugin pl, List<Component> lines, List<Ui.Btn> b) {
        lines.add(line(NAME + ": open " + (st.open.isEmpty() ? "nothing" : String.join(", ", st.open)) + "; " + Txt.f(Math.max(0, pl.production.rubble)) + " m3 of rubble in the way in", NamedTextColor.GRAY));
        Floor f = next();
        if (f != null) b.add(btn(NAME + ": open " + f.name(), "the players' own way worked: talked round, forced, its power cut", x -> { unlock(f); opened(pl, f, "their own way"); Prologue.gmMenu(pl, x); }));
        if (pl.production.rubble > 0) b.add(btn("The way in is clear", "the rubble gone by the players' own way", x -> { pl.production.rubble = 0; pl.production.save(); Prologue.gmMenu(pl, x); }));
    }

    /** For the tests: a careful guesser at a board: always a word that fits every answer so far. */
    static boolean play(Floor f, double skill, Random rnd) {
        Board b = board(f, skill, rnd);
        List<String> left = new ArrayList<>(b.words);
        for (int i = 0; i < b.tries; i++) {
            String g = left.get(rnd.nextInt(left.size()));
            if (g.equals(b.password)) return true;
            int k = likeness(g, b.password);
            left.removeIf(w -> w.equals(g) || likeness(w, g) != k);
        }
        return false;
    }

    static { for (var e : WORDS.entrySet()) if (e.getValue().stream().anyMatch(w -> w.length() != e.getKey())) throw new IllegalStateException("a word of " + e.getKey() + " letters: " + Arrays.toString(e.getValue().toArray())); }
}
