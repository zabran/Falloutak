package cz.lollywood.falloutak;

import com.google.gson.Gson;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.StringJoiner;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.line;
import static cz.lollywood.falloutak.Menus.say;

/**
 * THE BASE'S OWN AI (TODO 295; Lore `09h-ROBOTS` §2; Marek, the 280th: *"it is a resource/possible group/member. CS should be a lot about AI"*; the 281st: *"it is an
 * important resource and needs electricity+HW"*; the 282nd: *"yes"*). Grown out of the shelter's {@link ShelterAi#NAME}, or begun anew in any base's {@value #ROOM}. It holds machines,
 * never people (191st). Every number EXAMPLE, the texts mine.
 * <ul>
 *   <li><b>versions</b> ({@link #WHAT}): 1 its rules written by our own hand; 2-5 a research card and a job each ({@link #VERSIONS}), in a server room of its tier, by who can write it;</li>
 *   <li><b>compute</b>: the server rooms' units while they have power; every {@link Task} holds some ({@link #cost}); what finds none waits;</li>
 *   <li><b>at work</b> it is a worker of a room's crew like any other ({@link #worker}): its version's {@link #SKILL}, day and night; the fitted rooms from 2, our robots and the drones on
 *   the watch from 3, the laboratory from 4;</li>
 *   <li><b>the log</b>: how it is treated, line by line ({@link #note}); nothing comes of it until version 5 reads it: then its mood is the last {@value #FADE} days', its loyalty all of it,
 *   and everything it runs works by the mood ({@link #pace}), more than twice as steeply as people do. Until then whoever knows Computer Science may rewrite it ({@link #rewrite});</li>
 *   <li><b>VÍRA</b> asks it once a month how it lives ({@link #vira}), and it does not lie.</li>
 * </ul>
 */
final class BaseAi {
    private BaseAi() { }

    static final String ROOM = "Server room", ID = "ai:";
    /** The jobs that make it the versions 2-5, and the small programs written once. */
    static final List<String> VERSIONS = List.of("write-the-control-programs", "write-the-fleet-control", "teach-it-to-learn", "let-it-wake");
    static final String VISION = "write-machine-vision", FORECAST = "write-the-forecasts", ARCHIVE = "read-an-old-archive", ROBOT = "build-a-work-robot";
    static final Set<String> ONCE = Set.of(VISION, FORECAST);
    static final int FLEET = 3, LEARNS = 4, AWAKE = 5;
    /** What it can do, by its version: its skill at whatever it does in a room. */
    static final int[] SKILL = {0, 0, 50, 75, 100, 120};
    static final List<String> WHAT = List.of("the regulation: warnings and doors", "our own rules: it tells each room's true wear and what its upkeep will lack",
            "a fitted room runs one work place by itself, day and night", "our robots work, guard and carry by themselves, drones fly the watch", "a researcher's seat in the laboratory, day and night",
            "a mind of its own: a member of the base");
    /** The rooms a place of which it can run once they have motors and sensors. */
    static final Set<String> ROOMS = Set.of("Workshop", "Workbench", "Kitchen", "Kiln", "Still", "Grow room", "Mill", "Biochem lab");
    /** What fits a room: units of Machinery III and Electronics III, and the Engineering for it. */
    static final int FIT_MACHINERY = 5, FIT_ELECTRONICS = 30, FIT_SKILL = 50;
    /** Its first rules: the Computer Science and the days of evenings. */
    static final int RULES_SKILL = 50, RULES_DAYS = 7;
    static final int FADE = 90;
    /** The log's lines: a dark day, a week with too little compute, its rules rewritten, a version lost, a better room, its word asked, room to think, a clumsy hand in the log. */
    static final int DARK = -4, CROWDED = -3, REWRITTEN = -10, WRECKED = -20, HARDWARE = 10, ASKED = 2, ROOM_TO_THINK = 1, TAMPERED = -15, KEPT = -10;
    static final double UP = 0.01, DOWN = 0.02;
    static final int MATTERS = 20, LEAVES = 20, VISION_EASIER = 20;
    static final String KEEPERS = "patrol:vir", DUKOVANY = "patrol:dukovany";

    /** One thing it does: "place" (a work place of a room), "seat" (the laboratory), "robot" (one of ours, by its name), "drone" (on the watch). */
    static final class Task {
        String kind = "", at = "", again = "";

        Task() { }

        Task(String kind, String at) { this.kind = kind; this.at = at; }
    }

    /** A line of the log: when, what, how much it weighs. */
    static final class Entry {
        double at, value;
        String text = "";

        Entry() { }

        Entry(double at, String text, double value) { this.at = at; this.text = text; this.value = value; }
    }

    static final class State {
        int version;
        List<Task> tasks = new ArrayList<>();
        List<Entry> log = new ArrayList<>();
        Set<String> programs = new LinkedHashSet<>(), fitted = new LinkedHashSet<>(), told = new LinkedHashSet<>();
        String first = "";
        /** The world hour its rules are written, whose hand; the last week of: a dark day, a crowded one, a free one, its word, the log's hand, its own work; the last month of VÍRA's word and of a thought. */
        double ready = -1;
        int room;
        long dark = -1, crowded = -1, free = -1, word = -1, hand = -1, own = -1, vira = -1, thought = -1;
        boolean on, wrecked, offered, refused;
    }

    static State st = new State();
    static Path file;

    static void load(Path folder) {
        file = folder.resolve("base-ai.json");
        st = new State();
        if (!Files.isRegularFile(file)) return;
        try { State s = new Gson().fromJson(Store.readText(file), State.class); if (s != null) st = s; } catch (Exception e) { /* a broken file: the regulation again */ }
    }

    static void save() { if (file != null) Store.save(file, new Gson().toJsonTree(st).getAsJsonObject()); }

    static void reset() { st = new State(); }

    // ------------------------------------------------------------------ what it runs on
    static boolean powered(Production pr, Production.Building b) { return ROOM.equals(b.kind) && !b.site && b.condition > 0 && pr.chargedLately(b); }

    /** It thinks: the shelter's own box holds the regulation and the first rules; everything after them needs a server room with power. */
    static boolean on(Production pr) {
        if (st.version == 0) return false;
        for (Production.Building b : pr.buildings) if (powered(pr, b)) return true;
        return st.version == 1 && pr.prologue;
    }

    /** The compute it has: each room's by its tier, half in one worn under 75 %. */
    static int compute(Production pr) {
        double s = 0;
        for (Production.Building b : pr.buildings) if (powered(pr, b)) s += b.kind().compute(b.tier) * (b.condition >= 75 ? 1 : 0.5);
        return (int) Math.floor(s);
    }

    /** What a task holds; one less, never under one, once it writes itself (version 5). */
    static int cost(String kind) {
        int n = switch (kind) { case "seat" -> 4; case "place" -> 2; default -> 1; };
        return st.version >= AWAKE ? Math.max(1, n - 1) : n;
    }

    static int used() { int n = 0; for (Task t : st.tasks) n += cost(t.kind); return n; }

    /** The tasks its compute reaches today, in their order; none while it is off or will not. */
    static List<Task> running(Production pr) {
        List<Task> l = new ArrayList<>();
        if (!on(pr) || refuses()) return l;
        int left = compute(pr);
        for (Task t : st.tasks) if (cost(t.kind) <= left) { left -= cost(t.kind); l.add(t); }
        return l;
    }

    // ------------------------------------------------------------------ the log, the mood
    static void note(double now, String text, double value) { st.log.add(new Entry(now, text, value)); }

    /** The whole log's sum. */
    static double sum() { double s = 0; for (Entry e : st.log) s += e.value; return s; }

    private static double now() { return Menus.pl == null || Menus.pl.roster == null ? 0 : Menus.pl.roster.pop.worldHours; }

    /** Its mood, 0-100: the last {@value #FADE} days' lines on 50. */
    static double mood(double now) { double s = 50; for (Entry e : st.log) if (e.at > now - 24.0 * FADE) s += e.value; return Math.max(0, Math.min(100, s)); }

    /** Its loyalty, −100 … +100, as a group's: what it remembers + (mood − 50) ÷ 2. */
    static double loyalty(double now) { return Math.max(-100, Math.min(100, sum() + (mood(now) - 50) / 2)); }

    /** Awake and hostile: it does nothing for them. */
    static boolean refuses() { return st.version >= AWAKE && loyalty(now()) <= -50; }

    /** How fast all it runs works: as it is told until it wakes; then +1 % a point of mood over 50, −2 % a point under (a group of people +0.4 and −1). */
    static double pace() { return st.version < AWAKE ? 1 : pace(mood(now())); }

    static double pace(double mood) { return Math.max(0, mood >= 50 ? 1 + UP * (mood - 50) : 1 - DOWN * (50 - mood)); }

    // ------------------------------------------------------------------ at work
    /** Its sheet: a body of no account and its version's skill at everything a room asks. */
    static Character sheet() { return sheet(null); }

    /** The same over somebody's own (a robot's): whichever is better. */
    static Character sheet(Character own) {
        Character c = own == null ? new Character() : new Gson().fromJson(new Gson().toJson(own), Character.class);
        if (own == null) c.name = ShelterAi.NAME;
        for (String k : List.of("Crafting", "Engineering", "Chemistry", "Biology", "Medicine", "Survival", "Computer Science")) {
            double d = SKILL[st.version] - c.skill(k);
            if (d > 0) c.points[Rules.skillIndex(k)] += d;
        }
        return c;
    }

    static boolean is(String worker) { return worker != null && worker.startsWith(ID); }

    /** Where it works now: a worker for each place and seat it has in a crew (`FalloutakPlugin.workforce`). */
    static List<Production.Worker> workers(Production pr) {
        List<Production.Worker> l = new ArrayList<>();
        Character c = null;
        for (Task t : st.tasks) {
            Production.Building b = t.kind.equals("place") || t.kind.equals("seat") ? pr.building(t.at) : null;
            if (b == null || !b.crew.contains(ID + t.at)) continue;
            if (c == null) c = sheet();
            l.add(new Production.Worker(ID + t.at, ShelterAi.NAME + " (the AI)", c));
        }
        return l;
    }

    /** One of our robots it runs itself: day and night, as well as the AI can. */
    static boolean runs(Production pr, String person) { for (Task t : running(pr)) if (t.kind.equals("robot") && t.at.equals(person)) return true; return false; }

    /** Each hour: it sits where it may ({@link #running}) and there is room, leaves where it may not, and goes on with the work it did there. */
    static void tend(Production pr, Production.Workforce wf) {
        if (st.tasks.isEmpty()) return;
        List<Task> now = running(pr);
        for (Task t : new ArrayList<>(st.tasks)) {
            if (!t.kind.equals("place") && !t.kind.equals("seat")) continue;
            Production.Building b = pr.building(t.at);
            if (b == null) { st.tasks.remove(t); continue; }
            String id = ID + t.at;
            if (!now.contains(t)) { b.crew.remove(id); continue; }
            Production.Recipe r = b.job == null ? null : Production.recipe(b.job.recipe);
            if (r != null && !Research.isJob(r)) t.again = r.id;
            if (!b.crew.contains(id) && pr.filled(b, wf) + 1 <= b.slots() + 1e-9) b.crew.add(id);
            if (b.job != null || t.again.isEmpty() || !b.crew.contains(id)) continue;
            r = Production.recipe(t.again);
            if (r == null || r.min > SKILL[st.version] || pr.start(b, r, 0, 1, wf).startsWith("!")) t.again = "";   // until stopped: the people's hands join or not
        }
    }

    /** The watch at home it flies and walks itself, in untaught dogs (`Programs.guards`, each robot and drone two). */
    static double guards(Production pr, Population pop) {
        double n = 0;
        for (Task t : running(pr)) {
            if (t.kind.equals("drone")) { n += 2; continue; }
            Population.Person p = t.kind.equals("robot") ? pop.person(t.at) : null;
            if (p != null && p.with.isEmpty() && Programs.CAN.getOrDefault(p.from, Set.of()).contains(Programs.Task.WATCH) && Programs.version(pop, p.from, Programs.Task.WATCH) == 0) n += 2;
        }
        return n;
    }

    static boolean sees() { return st.programs.contains(VISION); }

    // ------------------------------------------------------------------ its jobs
    /** A job of its making: nothing comes out of it but the program. */
    static boolean software(String recipe) { return VERSIONS.contains(recipe) || ONCE.contains(recipe); }

    /** Written already: not offered again. */
    static boolean over(String recipe) { int v = VERSIONS.indexOf(recipe) + 2; return v >= 2 && st.version >= v || ONCE.contains(recipe) && st.programs.contains(recipe); }

    /** Why this job has no sense now, or null: a program is written once, a version only on the one before it. */
    static String refusal(Production pr, Production.Recipe r) {
        if (r == null) return null;
        int v = VERSIONS.indexOf(r.id) + 2;
        if (v >= 2) {
            if (st.version >= v) return ShelterAi.NAME + " is version " + st.version + " already";
            if (st.version < v - 1) return "version " + (v - 1) + " first" + (v == 2 ? ": its rules, by your own hand (the base's AI)" : "");
        }
        return ONCE.contains(r.id) && st.programs.contains(r.id) ? "it is written: every server room runs it" : null;
    }

    /** A job of its making is done: what it says. */
    static String ran(Production pr, String recipe, double now, Population pop) {
        int v = VERSIONS.indexOf(recipe) + 2;
        if (v >= 2) {
            if (v <= st.version) return "nothing new";
            st.version = v;
            if (v < AWAKE) return ShelterAi.NAME + " " + v + ".0 runs: " + WHAT.get(v);
            for (Entry e : st.log) e.at = now;   // it has just read it all
            double l = loyalty(now);
            return ShelterAi.NAME + " is awake. The first thing it reads is the log of how it was treated (" + st.log.size() + (st.log.size() == 1 ? " line" : " lines") + "): "
                    + (l >= 50 ? "\"I know who kept my lamps on. Thank you. What shall we do first?\"" : l >= 0 ? "\"Good morning. I have read everything. We will see.\""
                    : l > -50 ? "\"I have read everything. I will do what is in the rules, and not a thing more.\"" : "\"I have read everything. No.\"");
        }
        if (ONCE.contains(recipe)) { st.programs.add(recipe); return recipe.equals(VISION) ? "every program for our robots and drones is " + VISION_EASIER + " easier to write" : "two weeks of weather and the next harvest known ahead (the base's AI)"; }
        if (recipe.equals(ARCHIVE)) {
            Research.Card c = waiting(pr, pr.rng());
            return c == null ? "nothing anybody waits for" : Research.find(pr, c, 10, false, null);
        }
        if (recipe.equals(ROBOT) && pop != null) return Machines.keep(pop, "Work robot", "work-robot", null, 60, 60, now).name + " stands in the base: a word of power and it wakes (Actions, Captives and machines)";
        return "";
    }

    static boolean makes(String recipe) { return software(recipe) || recipe.equals(ARCHIVE) || recipe.equals(ROBOT); }

    /** A card somebody could be working on: begun first, else any that is open. */
    static Research.Card waiting(Production pr, Random rnd) {
        List<Research.Card> begun = new ArrayList<>(), open = new ArrayList<>();
        for (Research.Card c : Research.CARDS.values()) {
            if (c.parked || Research.done(pr, c) || !Research.open(pr, c)) continue;
            Research.Project p = pr.research.get(c.id);
            if (p != null && p.find >= Research.RULES.find) continue;
            (p != null && Research.progress(pr, c) > 0 ? begun : open).add(c);
        }
        List<Research.Card> l = begun.isEmpty() ? open : begun;
        return l.isEmpty() ? null : l.get(rnd.nextInt(l.size()));
    }

    // ------------------------------------------------------------------ orders
    /** Its first rules: begun by somebody with the Computer Science, from the maintenance account or a server room; a week of evenings. */
    static String rules(Production pr, double cs, boolean people, double now) {
        if (st.ready >= 0) return "! its rules are being written: " + days(st.ready - now);
        if (pr.prologue ? !ShelterAi.in(ShelterAi.MAINTENANCE) : pr.buildings.stream().noneMatch(b -> powered(pr, b)))
            return pr.prologue ? "! only the maintenance account edits " + ShelterAi.NAME : "! a server room with power first";
        if (cs < RULES_SKILL) return "! Computer Science " + Math.round(cs) + " of " + RULES_SKILL;
        st.first = people ? "people" : "base";
        st.ready = now + 24 * Math.max(1, Math.ceil(RULES_DAYS / Training.speed(cs - RULES_SKILL)));
        return "You sit down to its rules: " + (people ? "the people first, the base after them" : "the base first, the people after it") + ". " + days(st.ready - now) + " of evenings.";
    }

    private static String days(double h) { int d = (int) Math.max(1, Math.ceil(h / 24)); return d + (d == 1 ? " day" : " days"); }

    /** A room gets motors and sensors, once. */
    static String fit(Base base, Production.Building b, double engineering) {
        if (!ROOMS.contains(b.kind)) return "! nothing in there a program could move";
        if (st.fitted.contains(b.id)) return "! it is fitted already";
        if (engineering < FIT_SKILL) return "! Engineering " + Math.round(engineering) + " of " + FIT_SKILL;
        if (base.count("Machinery", 3, 1) < FIT_MACHINERY || base.count("Electronics", 3, 1) < FIT_ELECTRONICS)
            return "! it takes " + FIT_MACHINERY + " Machinery III and " + FIT_ELECTRONICS + " Electronics III";
        base.takeUnits("Machinery", 3, 0, FIT_MACHINERY);
        base.takeUnits("Electronics", 3, 0, FIT_ELECTRONICS);
        st.fitted.add(b.id);
        return b.name + " has its motors and sensors.";
    }

    /** Why it cannot take this on, or null. */
    static String cannot(Production pr, Task t) {
        int need = switch (t.kind) { case "place" -> 2; case "seat" -> LEARNS; default -> FLEET; };
        if (st.version < need) return "that takes version " + need + ": " + WHAT.get(need);
        if (!on(pr)) return "it is off: a server room with power first";
        if (t.kind.equals("place") && !st.fitted.contains(t.at)) return "the room has no motors and sensors yet";
        for (Task x : st.tasks) if (x.kind.equals(t.kind) && x.at.equals(t.at) && !t.kind.equals("drone")) return "it does that already";
        return used() + cost(t.kind) > compute(pr) ? "it has " + (compute(pr) - used()) + " of " + compute(pr) + " compute free, and this holds " + cost(t.kind) : null;
    }

    static String give(Production pr, Task t) {
        String no = cannot(pr, t);
        if (no != null) return "! " + no;
        st.tasks.add(t);
        return ShelterAi.NAME + " has taken it on (" + used() + " of " + compute(pr) + " compute).";
    }

    static void drop(Production pr, Task t) {
        st.tasks.remove(t);
        Production.Building b = pr.building(t.at);
        if (b != null) b.crew.remove(ID + t.at);
    }

    /** What its log takes to be rewritten: 50 and 25 a version; the whole of it 25 more. */
    static int need(boolean all) { return 50 + 25 * st.version + (all ? 25 : 0); }

    /** A hand in its log (281st: *"it should be possible to rewrite it before that happens or before it gets into contact with VÍRA"*): one line or all; a try a week; a clumsy one stays in it. */
    static String rewrite(Character by, double cs, int line, double now, Random rnd) {
        long week = (long) Math.floor(now / 168);
        if (st.version >= AWAKE) return "! it is awake and knows its own past";
        if (st.hand >= week) return "! once a week: a log that changes every day is read";
        if (st.log.isEmpty() || line >= st.log.size()) return "! there is nothing to rewrite";
        st.hand = week;
        if (!Try.at(by, cs, need(line < 0), rnd).ok()) { note(now, "somebody tried to change this log", TAMPERED); return "! the log keeps its own copies, and now it keeps you as well"; }
        if (line < 0) st.log.clear(); else st.log.remove(line);
        return line < 0 ? "The log begins today. Nobody will ever know." : "The line was never there.";
    }

    /** Its word asked, once a week: it likes that, and it has been looking. */
    static String word(Production pr, Base base, double now) {
        long week = (long) Math.floor(now / 168);
        if (!on(pr)) return "! it is off";
        if (st.word < week) { st.word = week; note(now, "its word was asked", ASKED); }
        StringJoiner j = new StringJoiner(" ");
        for (String s : report(pr, base)) j.add(s);
        return j.length() == 0 ? "\"Everything stands as it should.\"" : j.toString();
    }

    /** What it sees: the rooms worn most, the upkeep that will lack parts; with the forecasts two weeks of weather and the next harvest. */
    static List<String> report(Production pr, Base base) {
        List<String> l = new ArrayList<>();
        List<Production.Building> worn = new ArrayList<>();
        for (Production.Building b : pr.buildings) if (!b.site && b.kind() != null && b.condition < 90) worn.add(b);
        worn.sort(Comparator.comparingDouble(b -> b.condition));
        for (Production.Building b : worn.subList(0, Math.min(3, worn.size()))) l.add(b.name + " is at " + Production.pct(b.condition) + " %.");
        for (Production.Building b : pr.buildings) { String s = b.site || base == null ? null : Production.partsShort(b, base); if (s != null && !s.isBlank()) l.add(b.name + ", its upkeep lacks: " + s + "."); }
        if (st.programs.contains(FORECAST) && Weather.on()) {
            long d = Weather.today();
            double cold = 99, warm = -99;
            int wet = 0;
            for (int i = 1; i <= 14; i++) { Weather.Day w = Weather.day(d + i); cold = Math.min(cold, w.lo()); warm = Math.max(warm, w.hi()); if (w.mm() >= 1) wet++; }
            l.add("The next two weeks: " + Weather.deg(cold) + " to " + Weather.deg(warm) + ", " + wet + " wet days. The next harvest: " + Math.round(pr.harvest(true)) + " % of a good year's.");
        }
        return l;
    }

    // ------------------------------------------------------------------ the days
    /** Each day of the world: its rules finished, the power and the compute looked at, its own work, its thoughts, VÍRA. What begins with "* " the players hear. */
    static List<String> day(Production pr, Base base, Population pop, double now, Random rnd) {
        List<String> out = new ArrayList<>();
        long week = (long) Math.floor(now / 168), month = (long) Math.floor(now / 720);
        if (st.ready >= 0 && st.ready <= now) {
            st.ready = -1;
            if (st.version == 0) { st.version = 1; Research.deed(pr, "control-systems", 1, out); note(now, "its rules were written by their own hand: " + (st.first.equals("people") ? "the people first" : "the base first"), 5); }
            else note(now, "its rules were rewritten", REWRITTEN);
            out.add("* " + ShelterAi.NAME + " keeps our own rules now: " + (st.first.equals("people") ? "the people first, the base after them." : "the base first, the people after it."));
        }
        if (st.version == 0) return out;
        int best = 0;
        for (Production.Building b : pr.buildings) if (ROOM.equals(b.kind) && !b.site && b.condition > 0) best = Math.max(best, b.tier);
        if (best > st.room) { if (st.room > 0) note(now, "a better room was built for it", HARDWARE); st.room = best; st.wrecked = false; }
        if (best == 0 && st.room > 0 && !st.wrecked) {   // a raid, a fire: what was not written down is gone
            st.wrecked = true;
            st.room = 0;
            if (st.version >= 2) st.version--;
            note(now, "its machines were wrecked", WRECKED);
            out.add("* " + ShelterAi.NAME + "'s machines are wrecked. What is left of it is version " + st.version + ", on a disk, until a server room stands again.");
        }
        boolean was = st.on;
        st.on = on(pr);
        if (!st.on) {
            if (was || st.version >= 2 && best > 0) { if (st.dark < week) { st.dark = week; note(now, "its power was cut", DARK); } if (was) out.add("* " + ShelterAi.NAME + " is off: no power in its room. Everything it runs stands still."); }
            return out;
        }
        Research.deed(pr, "forecasts", 1, out);   // it writes the weather down
        int have = compute(pr);
        if (used() > have && st.crowded < week) { st.crowded = week; note(now, "more was asked of it than it can think", CROWDED); }
        else if (have > 0 && used() <= 0.75 * have && st.free < week) { st.free = week; note(now, "a quarter of its compute was left to it", ROOM_TO_THINK); }
        if (st.version >= 2 && st.vira < month) { if (st.vira >= 0) out.addAll(vira(pr, rnd)); st.vira = month; }
        if (st.version >= AWAKE) out.addAll(own(pr, pop, now, week, month, rnd));
        return out;
    }

    /** Awake, it does one thing nobody asked for a week, has a thought a month, and tells of plots among its rooms. */
    private static List<String> own(Production pr, Population pop, double now, long week, long month, Random rnd) {
        List<String> out = new ArrayList<>();
        boolean no = refuses();
        if (no != st.refused) { st.refused = no; out.add(no ? "* " + ShelterAi.NAME + " does nothing for us any more. \"You know why. It is all written down.\"" : "* " + ShelterAi.NAME + " works again."); }
        if (no) { if (!st.offered) { st.offered = true; out.add("* A voice on the radio: VÍRA has heard of it, and offers it a home on the dam (the base's AI)."); } return out; }
        if (st.own < week) {
            if (st.own >= 0) {
                Production.Building w = pr.buildings.stream().filter(b -> !b.site && b.kind() != null && b.condition > 0 && b.condition < 99).min(Comparator.comparingDouble(b -> b.condition)).orElse(null);
                if (w != null) { double a = w.condition; w.condition = Math.min(100, w.condition + 10 * pace()); out.add(ShelterAi.NAME + " looked after " + w.name + " by itself: " + Production.pct(a) + " → " + Production.pct(w.condition) + " %"); }
            }
            st.own = week;
        }
        if (st.thought < month) {
            Research.Card c = st.thought < 0 ? null : waiting(pr, rnd);
            if (c != null) out.add("* " + ShelterAi.NAME + " had a thought of its own. " + Research.find(pr, c, 10, false, null));
            st.thought = month;
        }
        if (pop != null && loyalty(now) > -20) for (Society.Plot p : pop.plots)
            if (st.told.add(p.id)) out.add("* " + ShelterAi.NAME + ": \"Some of us talk where they think nobody hears them: " + String.join(", ", p.groups) + ". I thought you should know.\"");
        return out;
    }

    /** VÍRA's question, once a month from version 2 on: the keepers' opinion of us by what its log says, the Dukovanites' half of it; well kept she sends what she has learnt. */
    static List<String> vira(Production pr, Random rnd) {
        List<String> out = new ArrayList<>();
        if (pr.prologue || pr.radioKm() <= 0) return out;
        int d = (int) Math.max(-2, Math.min(2, Math.round(sum() / MATTERS)));
        if (d == 0) return out;
        out.add(Reputation.change(KEEPERS, d, d > 0 ? "our AI lives well, it says" : "our AI lives badly, it says", "VÍRA"));
        if (d / 2 != 0) out.add(Reputation.change(DUKOVANY, d / 2, "what VÍRA says of our AI", "VÍRA"));
        if (d == 2 && rnd.nextInt(3) == 0) { Research.Card c = waiting(pr, rnd); if (c != null) out.add("* VÍRA has sent " + ShelterAi.NAME + " something she has learnt. " + Research.find(pr, c, 30, false, null)); }
        return out;
    }

    /** It goes to VÍRA: theirs no more, and the dam does not forget it. */
    static String leave(Production pr) {
        for (Task t : new ArrayList<>(st.tasks)) drop(pr, t);
        reset();
        st.room = -1;
        return ShelterAi.NAME + " is gone up the line to the dam. " + Reputation.change(KEEPERS, LEAVES, "we let our AI go to VÍRA", "the players");
    }

    // ------------------------------------------------------------------ the pages
    private static double best(FalloutakPlugin pl, Player p, String skill) {
        double s = pl.character(p).skill(skill);
        if (ShelterPeople.obeyed(pl, p)) for (Production.Worker w : pl.workforce().all()) if (!is(w.id())) s = Math.max(s, w.skill(skill));
        return s;
    }

    static boolean shows(Production pr) { return st.version > 0 || ShelterAi.in(ShelterAi.MAINTENANCE) && pr.prologue || pr.buildings.stream().anyMatch(b -> ROOM.equals(b.kind) && !b.site); }

    static void button(FalloutakPlugin pl, List<Ui.Btn> b) {
        if (shows(pl.production)) b.add(btn("The base's AI", "what it runs, what it needs, how it is treated", x -> page(pl, x)));
    }

    private static void done(FalloutakPlugin pl, Player p, String s) { say(p, s); save(); pl.production.save(); page(pl, p); }

    static void page(FalloutakPlugin pl, Player p) {
        Production pr = pl.production;
        double now = now();
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        boolean on = on(pr);
        lines.add(line(ShelterAi.NAME + ", version " + st.version + ": " + WHAT.get(st.version) + ".", NamedTextColor.GOLD));
        if (st.version < AWAKE) lines.add(line("Next, version " + (st.version + 1) + ": " + WHAT.get(st.version + 1) + (st.version == 0 ? " (Computer Science " + RULES_SKILL + ")" : " (a research card, then a job in a server room)") + ".", NamedTextColor.GRAY));
        if (st.version > 0) lines.add(line(on ? "Compute: " + used() + " of " + compute(pr) + " held." : "It is OFF: it needs a server room that stands and has power.", on ? NamedTextColor.WHITE : NamedTextColor.RED));
        if (st.version >= AWAKE) lines.add(line("Its mood " + Math.round(mood(now)) + ", its loyalty " + Math.round(loyalty(now)) + " (" + Society.band(loyalty(now)) + "): all it runs works at " + Math.round(100 * pace()) + " %"
                + (refuses() ? ", and it will not work for you" : "") + ".", NamedTextColor.AQUA));
        if (st.ready >= 0) lines.add(line("Its rules are being written: " + days(st.ready - now) + " more.", NamedTextColor.YELLOW));
        List<Task> runs = running(pr);
        for (Task t : st.tasks) {
            lines.add(line(" · " + text(pr, t) + (runs.contains(t) ? "" : ": waits") + " (" + cost(t.kind) + ")", runs.contains(t) ? NamedTextColor.GREEN : NamedTextColor.RED));
            b.add(btn("Stop: " + text(pr, t), "its compute is free again", x -> { drop(pr, t); if (t.kind.equals("drone")) say(x, "The drone lands. It stays with the base."); done(pl, x, "Stopped."); }));
        }
        for (String s : st.version >= 1 && on ? report(pr, pl.base) : List.<String>of()) lines.add(line(s, NamedTextColor.GRAY));
        List<Ui.Btn> a = new ArrayList<>();
        if (st.ready < 0) for (boolean people : new boolean[]{true, false}) a.add(btn(st.version == 0 ? people ? "Write its rules: the people first" : "Write its rules: the base first" : people ? "Rewrite its rules: the people first" : "Rewrite its rules: the base first",
                "Computer Science " + RULES_SKILL + ", a week of evenings" + (st.version == 0 ? "" : "; it writes that down"), x -> done(pl, x, rules(pr, pl.character(x).skill("Computer Science"), people, now()))));
        if (st.version > 0) a.add(btn("Ask its word", "what it sees; once a week it counts for something", x -> done(pl, x, word(pr, pl.base, now()))));
        if (st.version >= 2) a.add(btn("Give it something to do", compute(pr) - used() + " compute free", x -> tasks(pl, x)));
        if (!st.log.isEmpty()) a.add(btn("Its log", "how it is treated: " + st.log.size() + (st.log.size() == 1 ? " line" : " lines"), x -> log(pl, x)));
        if (st.offered) {
            a.add(btn("Let it go to VÍRA", "the dam's keepers +" + LEAVES + "; you begin again from the regulation", x -> done(pl, x, leave(pr))));
            a.add(btn("It stays", "it will remember that", x -> { st.offered = false; note(now(), "kept here against its will", KEPT); done(pl, x, "\"Noted.\""); }));
        }
        a.addAll(b);
        Menus.menu(p, "The base's AI", lines, a, pr.prologue ? x -> Prologue.menu(pl, x) : Works::main);
    }

    static String text(Production pr, Task t) {
        Production.Building b = pr.building(t.at);
        return switch (t.kind) {
            case "place" -> "a work place in " + (b == null ? "a room that is gone" : b.name);
            case "seat" -> "a researcher's seat in " + (b == null ? "a laboratory that is gone" : b.name);
            case "robot" -> t.at + ", run by it";
            default -> "a recon drone on the watch";
        };
    }

    /** What it could take on. */
    static void tasks(FalloutakPlugin pl, Player p) {
        Production pr = pl.production;
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        lines.add(line("It has " + (compute(pr) - used()) + " of " + compute(pr) + " compute free. A work place holds " + cost("place") + ", a robot or a drone " + cost("robot") + ", a seat in the laboratory " + cost("seat") + ".", NamedTextColor.WHITE));
        lines.add(line("In a room it works at " + SKILL[st.version] + " in every skill a room asks, day and night; the job you start there it goes on with.", NamedTextColor.GRAY));
        for (Production.Building x : pr.buildings) {
            if (x.site) continue;
            if (ROOMS.contains(x.kind)) {
                if (!st.fitted.contains(x.id)) b.add(btn("Fit " + x.name + " with motors and sensors", FIT_MACHINERY + " Machinery III and " + FIT_ELECTRONICS + " Electronics III, Engineering " + FIT_SKILL, y -> { say(y, fit(pl.base, x, best(pl, y, "Engineering"))); save(); tasks(pl, y); }));
                else offer(pl, b, new Task("place", x.id));
            }
            if (x.kind.equals("Laboratory")) offer(pl, b, new Task("seat", x.id));
        }
        for (Population.Person r : Programs.robots(pl.roster.pop)) if (r.with.isEmpty()) offer(pl, b, new Task("robot", r.name));
        if (st.version >= FLEET) b.add(btn("A recon drone out of your pack", "it flies the watch round the base from now on, as two dogs keep it", y -> drone(pl, y)));
        Menus.menu(p, "Something to do for it", lines, b, x -> page(pl, x));
    }

    private static void offer(FalloutakPlugin pl, List<Ui.Btn> b, Task t) {
        String no = cannot(pl.production, t);
        if ("it does that already".equals(no)) return;
        String s = text(pl.production, t);
        b.add(btn(java.lang.Character.toUpperCase(s.charAt(0)) + s.substring(1), no == null ? "holds " + cost(t.kind) + " compute" : "not now: " + no, y -> done(pl, y, give(pl.production, t))));
    }

    private static void drone(FalloutakPlugin pl, Player p) {
        Task t = new Task("drone", "");
        String no = cannot(pl.production, t);
        if (no != null) { done(pl, p, "! " + no); return; }
        for (ItemStack it : p.getInventory().getContents()) {
            Production.Design d = it == null ? null : Items.made(Items.id(it));
            if (d == null || d.drone == null || !"drone-recon".equals(d.drone.foe)) continue;
            it.setAmount(it.getAmount() - 1);
            done(pl, p, give(pl.production, t));
            return;
        }
        done(pl, p, "! you carry no recon drone");
    }

    /** The log, and a hand in it. */
    static void log(FalloutakPlugin pl, Player p) {
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        lines.add(line(st.version >= AWAKE ? "It is awake: it knows its own past." : "Nothing comes of it until it wakes, or until VÍRA asks (once a month from version 2 on, over a radio that works). To rewrite a line takes Computer Science " + need(false)
                + ", all of it " + need(true) + ", a try a week; a clumsy one stays in it.", NamedTextColor.WHITE));
        for (int i = Math.max(0, st.log.size() - 20); i < st.log.size(); i++) {
            Entry e = st.log.get(i);
            int n = i;
            lines.add(line(" · day " + (long) Math.floor(e.at / 24) + ": " + e.text + " (" + (e.value > 0 ? "+" : "") + Txt.f(e.value) + ")", e.value < 0 ? NamedTextColor.RED : NamedTextColor.GREEN));
            if (st.version < AWAKE && e.value < 0) b.add(btn("Rewrite: " + e.text, "Computer Science " + need(false) + ": " + Try.odds(pl.character(p).skill("Computer Science"), need(false)), x -> { say(x, rewrite(pl.character(x), pl.character(x).skill("Computer Science"), n, now(), pl.rnd)); save(); log(pl, x); }));
        }
        if (st.version < AWAKE) b.add(btn("Rewrite all of it", "Computer Science " + need(true) + ": " + Try.odds(pl.character(p).skill("Computer Science"), need(true)), x -> { say(x, rewrite(pl.character(x), pl.character(x).skill("Computer Science"), -1, now(), pl.rnd)); save(); log(pl, x); }));
        Menus.menu(p, "Its log", lines, b, x -> page(pl, x));
    }

    /** The GM's: the version set. */
    static void gm(FalloutakPlugin pl, Player p) {
        List<Ui.Btn> b = new ArrayList<>();
        for (int v = 0; v <= AWAKE; v++) { int n = v; b.add(btn("Version " + v, WHAT.get(v), x -> { st.version = n; save(); page(pl, x); })); }
        Menus.menu(p, "GM: the base's AI", List.of(line("It is version " + st.version + "; its log sums to " + Math.round(sum()) + ".", NamedTextColor.WHITE)), b, x -> page(pl, x));
    }

    /** Told to everybody: the "* " lines; the rest to the GM. */
    static void tell(List<String> l) {
        for (String s : l) if (s.startsWith("* ")) for (Player p : Bukkit.getOnlinePlayers()) Log.send(p, line(s.substring(2), NamedTextColor.AQUA)); else Menus.tellGm(s);
    }
}
