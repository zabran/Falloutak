package cz.lollywood.falloutak;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.StringJoiner;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.line;
import static cz.lollywood.falloutak.Menus.say;
import static cz.lollywood.falloutak.Menus.tellGm;

/**
 * HIS OWN ROBOTS AND DRONES TAUGHT BY COMPUTER SCIENCE (TODO 230; the 201st, Marek 12-24: *"We should probably later add some similar content to CS with drons, robots and AI"*;
 * Lore `05d-MACHINES` §3), beside the animals' training ({@link Training}) but as software is: <b>a program is written once for a model, and every machine of that model that is ours
 * runs it</b>.
 * <ul>
 *   <li><b>Four programs</b> ({@link Task}): carry, keep watch, search, fight by itself; each for the models that have the body for it.</li>
 *   <li><b>The gate</b> is Computer Science: the program's need, {@value #MILITARY} more for a Tier IV machine, {@value #STEP} more for each version over the first, to the
 *       {@value #VERSIONS}th; from a sister model's {@link Hack#ADAPT_PCT} % of it and half the days. No roll.</li>
 *   <li><b>The time</b>: days of evenings at the base as a written hack's ({@link Hack#write}): the program's weeks, the version's number in weeks after the first; twice as fast at 50
 *       over the need, four times from 150; half with Power User. One writes one at a time, two from Computer Science {@value #TWO}.</li>
 *   <li><b>Who obeys</b>: 1 + Computer Science / {@value #LEAD} woken robots walk with one person and carry, watch, search and fight there by what their model has; the rest
 *       keep the base. A robot without a program for the fight stands back.</li>
 *   <li><b>A gun drone with a program flies itself</b> as the autonomous hunter does: its own turn, its own aim or its owner's when better, no link to jam.</li>
 *   <li>A robot's wounds stay until somebody mends it; wrecked, it is gone, but its Salvage is the owner's.</li>
 * </ul>
 * [the programs, the models and every number mine, EXAMPLE]
 */
final class Programs {
    private Programs() {}

    /** What can be written: the word, the need, the weeks, what it does. */
    enum Task {
        CARRY("carry", 40, 1, "walks loaded: a quarter of its own weight on its back"),
        WATCH("keep watch", 50, 2, "at home it guards as two dogs do; on the road its eyes halve what the night, the forest and the weather hide"),
        SEARCH("search", 70, 4, "goes through the rubble with you: junk and household goods a quarter more for two people"),
        FIGHT("fight by itself", 90, 6, "comes into the fight on its own turn, with its own aim; nobody has to steer it, no jammer stops it");
        final String word, does;
        final int need, weeks;
        Task(String word, int need, int weeks, String does) { this.word = word; this.need = need; this.weeks = weeks; this.does = does; }
    }

    static final int MILITARY = 20, STEP = 30, VERSIONS = 5, LEAD = 50, TWO = 150, AIM = 40, AIM_STEP = 15;
    static final double LOAD = 0.25, V_LOAD = 0.1, V_GUARD = 0.25, V_FIND = 0.2, V_HIT = 10;

    /** What each model's body can do: the robots by their statblocks, the drones that carry a gun; the bomber's and the FPV's one shot stays its operator's. */
    static final Map<String, Set<Task>> CAN = new LinkedHashMap<>();
    static {
        Set<Task> hands = Set.of(Task.CARRY, Task.WATCH, Task.SEARCH), all = Set.of(Task.values());
        CAN.put("work-robot", hands);
        CAN.put("lifter-robot", Set.of(Task.CARRY));
        CAN.put("scurry-robot", Set.of(Task.WATCH, Task.SEARCH, Task.FIGHT));
        CAN.put("hover-robot", Set.of(Task.WATCH, Task.SEARCH, Task.FIGHT));
        for (String s : List.of("security-robot", "security-robot-laser", "tracked-robot", "pacifier-robot", "behemoth-robot")) CAN.put(s, Set.of(Task.CARRY, Task.WATCH, Task.FIGHT));
        for (String s : List.of("humanoid-light", "humanoid-medium", "humanoid-heavy")) CAN.put(s, all);
        CAN.put("turret", Set.of(Task.WATCH));
        CAN.put("drone-recon", Set.of(Task.WATCH, Task.SEARCH));
        for (String s : List.of("drone-rifle", "drone-wheeled", "drone-tracked")) CAN.put(s, Set.of(Task.FIGHT));
    }

    /** One program of the base: the version it has, the world hour its next one is ready ({@code < 0}: none being written), who writes it. */
    static final class Program {
        int version;
        double ready = -1;
        String by = "";
    }

    // ------------------------------------------------------------------ the library
    static String key(String foe, Task t) { return foe + "|" + t.name(); }

    /** The version that runs in this model now: 0 none. One whose hour has come counts from that hour. */
    static int version(Population pop, String foe, Task t) {
        Program p = pop == null || foe == null ? null : pop.programs.get(key(foe, t));
        return p == null ? 0 : p.version + (p.ready >= 0 && p.ready <= pop.worldHours ? 1 : 0);
    }

    private static Population pop() { return Menus.pl == null || Menus.pl.roster == null ? null : Menus.pl.roster.pop; }

    static int version(String foe, Task t) { return version(pop(), foe, t); }

    static boolean military(String foe) { Arena.Foe f = Arena.FOES.get(foe); return f != null && f.salvageTier() >= 4; }

    /** A sister model has this version already: what was written for it helps. */
    static boolean adapts(Population pop, String foe, Task t, int v) { for (String s : Hack.sisters(foe)) if (!s.equals(foe) && version(pop, s, t) >= v) return true; return false; }

    /** The Computer Science the next version takes. */
    static int need(Population pop, String foe, Task t, int v) {
        double n = t.need + (military(foe) ? MILITARY : 0) + STEP * (v - 1);
        return (int) Math.ceil(n * (adapts(pop, foe, t, v) ? Hack.ADAPT_PCT / 100.0 : 1));
    }

    /** The days of evenings it takes him. */
    static int days(Population pop, String foe, Task t, int v, Character c) {
        double d = 7.0 * (v == 1 ? t.weeks : v) * (adapts(pop, foe, t, v) ? 0.5 : 1) / Training.speed(c.skill("Computer Science") - need(pop, foe, t, v));
        return (int) Math.max(1, Math.ceil(d * (c.hasPerk("Power User") ? 0.5 : 1)));
    }

    static int atOnce(double cs) { return cs >= TWO ? 2 : 1; }

    /** Why he cannot begin the next version, or null. */
    static String refused(Population pop, String foe, Task t, String who, Character c) {
        if (!CAN.getOrDefault(foe, Set.of()).contains(t)) return "that body cannot do it";
        Program p = pop.programs.get(key(foe, t));
        int v = version(pop, foe, t) + 1;
        if (v > VERSIONS) return "there is nothing better to write";
        if (p != null && p.ready > pop.worldHours) return "being written: " + left(pop, p) + " more days";
        long cs = Math.round(c.skill("Computer Science"));
        int n = need(pop, foe, t, v), busy = 0;
        if (cs < n) return "Computer Science " + cs + " of " + n;
        for (Program x : pop.programs.values()) if (x.by.equals(who) && x.ready > pop.worldHours) busy++;
        return busy >= atOnce(cs) ? "you are writing " + (busy == 1 ? "another" : busy + " others") + " now" : null;
    }

    private static int left(Population pop, Program p) { return (int) Math.max(1, Math.ceil((p.ready - pop.worldHours) / 24)); }

    static String write(Population pop, String foe, Task t, String who, Character c) {
        settle(pop);
        String no = refused(pop, foe, t, who, c);
        if (no != null) return "! " + no;
        int v = version(pop, foe, t) + 1, d = days(pop, foe, t, v, c);
        Program p = pop.programs.computeIfAbsent(key(foe, t), k -> new Program());
        p.ready = pop.worldHours + 24.0 * d;
        p.by = who;
        return "You start on \"" + t.word + "\" " + v + ".0 for the " + low(foe) + ": " + d + " days of evenings. Then every one of ours runs it.";
    }

    /** Those whose hour has come are the version that runs; their writers' XP (the need's). */
    static void settle(Population pop) {
        for (Map.Entry<String, Program> e : pop.programs.entrySet()) {
            Program p = e.getValue();
            if (p.ready < 0 || p.ready > pop.worldHours) continue;
            String[] k = e.getKey().split("\\|");
            Task t = Task.valueOf(k[1]);
            int n = need(pop, k[0], t, p.version + 1);
            p.version++;
            p.ready = -1;
            Player q = Menus.pl == null || p.by.isEmpty() ? null : Menus.pl.getServer().getPlayer(UUID.fromString(p.by));
            if (q != null) say(q, "\"" + t.word + "\" " + p.version + ".0 runs in every " + low(k[0]) + " of ours. " + Menus.pl.roster.award(q, n, "a program written (the Computer Science check, difficulty " + n + ")"));
            p.by = "";
        }
    }

    static String low(String foe) { return Hack.name(foe).toLowerCase(Locale.ROOT); }

    // ------------------------------------------------------------------ the woken robots
    /** One of ours that was woken: a person of a group with a machine's body. */
    static boolean robot(Population.Person p) { return p != null && !p.machine && !p.captive && Machines.SPECIES.equals(p.species) && CAN.containsKey(p.from) && !p.from.startsWith("drone-"); }

    static List<Population.Person> robots(Population pop) { List<Population.Person> l = new ArrayList<>(); if (pop != null) for (Population.Person p : pop.people) if (robot(p)) l.add(p); return l; }

    /** Those with a player ("" = at home; null = with any player) whose model runs this. */
    static List<Population.Person> running(Population pop, Task t, String with) {
        List<Population.Person> l = new ArrayList<>();
        for (Population.Person p : robots(pop)) if (version(pop, p.from, t) > 0 && (with == null ? !p.with.isEmpty() : p.with.equals(with))) l.add(p);
        return l;
    }

    static int most(double cs) { return 1 + (int) (Math.max(0, cs) / LEAD); }

    static double by(int version, double step) { return 1 + step * (Math.max(1, Math.min(VERSIONS, version)) - 1); }

    static String take(Population pop, Population.Person r, String who, double cs) {
        if (!robot(r)) return "! no such robot";
        if (!r.with.isEmpty()) return r.with.equals(who) ? "! it is with you" : "! somebody else has it";
        if ("turret".equals(r.from)) return "! it is bolted down";
        int n = 0;
        for (Population.Person x : robots(pop)) if (x.with.equals(who)) n++;
        if (n >= most(cs)) return "! " + n + " walk with you: no more than " + most(cs) + " at Computer Science " + Math.round(cs) + " (1, and 1 more for every " + LEAD + ")";
        r.with = who;
        r.activity = "Expedition";
        return r.name + " walks with you" + (version(pop, r.from, Task.FIGHT) > 0 ? " and into your fights." : "; it has no program for a fight and stands back.");
    }

    static String home(Population.Person r) {
        if (r == null || r.with.isEmpty()) return "! it is at home";
        r.with = "";
        r.activity = "Idling";
        return r.name + " goes home to " + r.group + ".";
    }

    // ------------------------------------------------------------------ what the programs do
    /** The base's watch, in untaught dogs ({@link Taming#guard}). */
    static double guards(Population pop) { double n = 0; for (Population.Person p : running(pop, Task.WATCH, "")) n += 2 * by(version(pop, p.from, Task.WATCH), V_GUARD); return n; }

    static double guards() { Population p = pop(); return p == null ? 0 : guards(p); }

    /** The best eyes with the party, as a nose's level ({@link Training#hidden}): a robot's beside them, or a fusion recon's over them (a battery's half an hour is no march). */
    static int eyes(Population pop, List<Player> party) {
        int n = 0;
        for (Player p : party) {
            for (Population.Person r : running(pop, Task.WATCH, p.getUniqueId().toString())) n = Math.max(n, version(pop, r.from, Task.WATCH));
            if (version(pop, "drone-recon", Task.WATCH) > n && carries(p, "drone-recon", true)) n = version(pop, "drone-recon", Task.WATCH);
        }
        return n;
    }

    /** He has a drone of this model in his pack ({@code far}: one that flies for days, with a charge left). */
    static boolean carries(Player p, String foe, boolean far) {
        for (ItemStack it : p.getInventory().getContents()) {
            Production.Drone d = it == null ? null : PlayerDrones.drone(Items.id(it));
            if (d != null && foe.equals(d.foe) && (!far || d.fusion && Items.charge(it, d) > 0)) return true;
        }
        return false;
    }

    /** The kg the robots with the players carry. */
    static double packs(Population pop) { double kg = 0; for (Population.Person p : running(pop, Task.CARRY, null)) kg += LOAD * Machines.mass(p.from) * by(version(pop, p.from, Task.CARRY), V_LOAD); return kg; }

    /** What the searchers with them multiply of each find, on what the animals already do ({@link Training#boost}); null without any. */
    static double[] boost(Population pop, List<Player> party, int people, double[] had) {
        double g = 0;
        int n = 0;
        for (Player p : party) {
            for (Population.Person r : running(pop, Task.SEARCH, p.getUniqueId().toString())) { n++; g = Math.max(g, by(version(pop, r.from, Task.SEARCH), V_FIND)); }
            int v = version(pop, "drone-recon", Task.SEARCH);
            if (v > 0 && carries(p, "drone-recon", false)) { n++; g = Math.max(g, by(v, V_FIND)); }
        }
        if (n == 0) return had;
        double[] r = had == null ? new double[Forage.CATCHES.size()] : had.clone();
        double more = Training.RUBBLE_GAIN * g * Math.min(1, n * (double) Training.SERVES / Math.max(1, people));
        for (int i = 0; i < r.length; i++) {
            if (had == null) r[i] = 1;
            if (Training.gain("Dogs", Forage.CATCHES.get(i).key()) == Training.RUBBLE_GAIN) r[i] = Math.max(r[i], 1 + more);   // a dog's nose and a robot's eyes find the same things
        }
        return r;
    }

    // ------------------------------------------------------------------ in the fight
    /** A drone that needs nobody at the stick: the thinking one, or a gun drone whose model has the program. */
    static boolean alone(Production.Drone d) { return d != null && (d.thinks || version(d.foe, Task.FIGHT) > 0); }

    /** Its aim: the program's by its version, its statblock's for the thinking one, or its owner's Pilot when better. */
    static int aim(Production.Drone d, Arena.Foe foe, int pilot) {
        int v = version(d.foe, Task.FIGHT);
        return Math.max(pilot, Math.max(d.thinks ? foe.skill() : 0, v > 0 ? AIM + AIM_STEP * v : 0));
    }

    static final String ID = "robot:";

    static boolean is(Battle.Target t) { return t != null && t.beastId != null && t.beastId.startsWith(ID); }

    /** Its figure: its statblock at the HP it has, its aim better by the program's version. */
    static Battle.Target figure(Population pop, Population.Person r, Random rnd) {
        Battle.Target t = Arena.target(Arena.FOES.get(r.from), r.name, rnd);
        if (r.hp > 0) t.hp = Math.min(t.hpMax, r.hp);
        t.skill += (int) Math.round(V_HIT * (Math.max(1, version(pop, r.from, Task.FIGHT)) - 1));
        t.beastId = ID + r.name;
        return t;
    }

    /** After the fight: its wounds stay; a stopped one starts again; a wrecked one is gone, its Salvage its owner's. What is told, or null. */
    static String after(Population pop, Battle.Fight f, Battle.Target t) {
        Population.Person r = pop == null ? null : pop.person(t.beastId.substring(ID.length()));
        if (!robot(r)) return null;
        if (!t.dead) { r.hpMax = t.hpMax; r.hp = Math.max(1, t.hp); return t.stopped ? r.name + " starts again." : null; }
        pop.people.remove(r);
        int tier = Machines.tier(r.from), n = Machines.salvage(Machines.mass(r.from), false);
        if (f != null && t.beastOf != null) f.spoils.computeIfAbsent(t.beastOf, k -> new ArrayList<>()).addAll(Arena.stacks(Items.storeId(Machines.SALVAGE, tier, Machines.RARITY, Machines.wreckName(tier)), n));
        return r.name + " is a wreck: " + n + " " + Machines.wreckName(tier) + " to take home.";
    }

    /** Mending one: Engineering as for waking it, a unit of its tier's Machinery from the store. */
    static String mend(FalloutakPlugin pl, Player p, Population.Person r) {
        if (!robot(r) || r.hp >= r.hpMax) return "! nothing to mend";
        if (!r.with.isEmpty()) return "! at the base: send it home first";
        Character c = pl.character(p);
        int tier = Machines.tier(r.from), n = Machines.need(tier);
        long en = Math.round(c.skill("Engineering"));
        if (en < n) return "! Engineering " + en + " of " + n;
        if (pl.base.takeUnits("Machinery", tier, 0, 1) <= 0) return "! no Machinery " + Rules.roman(tier) + " in the store";
        r.hp = r.hpMax;
        String s = Hud.pass(c, 120);
        return r.name + " is whole again (a unit of Machinery " + Rules.roman(tier) + ", two hours)." + (s == null ? "" : " " + s);
    }

    // ------------------------------------------------------------------ the pages
    /** The models he can write for: the robots and stopped machines at the base, the drones in his pack, those that have a program already. */
    static List<String> models(Population pop, Player p) {
        Set<String> l = new java.util.LinkedHashSet<>();
        for (Population.Person x : pop.people) if ((x.machine || robot(x)) && CAN.containsKey(x.from)) l.add(x.from);
        for (ItemStack it : p.getInventory().getContents()) { Production.Drone d = it == null ? null : PlayerDrones.drone(Items.id(it)); if (d != null && !d.thinks && CAN.containsKey(d.foe)) l.add(d.foe); }
        for (String k : pop.programs.keySet()) l.add(k.split("\\|")[0]);
        return new ArrayList<>(l);
    }

    static void actions(FalloutakPlugin pl, Player p, List<Ui.Btn> b) {
        if (pl.roster == null || models(pl.roster.pop, p).isEmpty()) return;
        b.add(btn("Robots and programs (" + robots(pl.roster.pop).size() + ")", "write a program for a model (Computer Science): every robot and drone of it that is ours runs it; take a robot along", x -> page(pl, x)));
    }

    /** What a model runs, on one line. */
    static String text(Population pop, String foe) {
        StringJoiner j = new StringJoiner(", ");
        for (Task t : Task.values()) {
            int v = version(pop, foe, t);
            Program g = pop.programs.get(key(foe, t));
            if (v > 0) j.add(t.word + " " + v + ".0");
            if (g != null && g.ready > pop.worldHours) j.add(t.word + " " + (v + 1) + ".0 in " + left(pop, g) + " days");
        }
        return Hack.name(foe) + ": " + (j.length() == 0 ? "no program yet" : j.toString());
    }

    static void page(FalloutakPlugin pl, Player p) {
        Population pop = pl.roster.pop;
        settle(pop);
        pl.roster.save();
        String me = p.getUniqueId().toString();
        long cs = Math.round(pl.character(p).skill("Computer Science"));
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        lines.add(line("Your Computer Science " + cs + ": " + most(cs) + " robot" + (most(cs) == 1 ? "" : "s") + " walk with you, " + atOnce(cs) + " program" + (atOnce(cs) == 1 ? "" : "s") + " written at once. A program is written once for a model: every one of ours runs it.", NamedTextColor.GRAY));
        for (String foe : models(pop, p)) { lines.add(line(text(pop, foe), NamedTextColor.AQUA)); b.add(btn("Program the " + low(foe), "what its body can be taught: " + words(foe), x -> model(pl, x, foe))); }
        for (Population.Person r : robots(pop)) {
            lines.add(line(r.name + ", a " + low(r.from) + " of " + r.group + ", " + r.hp + "/" + r.hpMax + " HP" + (r.with.isEmpty() ? "" : r.with.equals(me) ? " · with you" : " · with another"), r.with.equals(me) ? NamedTextColor.GREEN : NamedTextColor.YELLOW));
            if (r.with.isEmpty()) b.add(btn("Take " + r.name + " along", "it does there what its model has programs for", x -> { say(x, take(pop, r, me, pl.character(x).skill("Computer Science"))); pl.roster.save(); page(pl, x); }));
            else if (r.with.equals(me)) b.add(btn("Send " + r.name + " home", "back to " + r.group + "'s work", x -> { say(x, home(r)); pl.roster.save(); page(pl, x); }));
            if (r.with.isEmpty() && r.hp < r.hpMax) b.add(btn("Mend " + r.name, "Engineering " + Machines.need(Machines.tier(r.from)) + ", a unit of Machinery " + Rules.roman(Machines.tier(r.from)) + ", two hours", x -> { say(x, mend(pl, x, r)); pl.roster.save(); page(pl, x); }));
        }
        Menus.menu(p, "Robots and programs", lines, b, Menus::actions);
    }

    private static String words(String foe) { StringJoiner j = new StringJoiner(", "); for (Task t : Task.values()) if (CAN.getOrDefault(foe, Set.of()).contains(t)) j.add(t.word); return j.toString(); }

    static void model(FalloutakPlugin pl, Player p, String foe) {
        Population pop = pl.roster.pop;
        Character c = pl.character(p);
        String me = p.getUniqueId().toString();
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        lines.add(line(text(pop, foe) + ".", NamedTextColor.GOLD));
        for (Task t : Task.values()) {
            if (!CAN.getOrDefault(foe, Set.of()).contains(t)) continue;
            int v = version(pop, foe, t) + 1;
            String no = refused(pop, foe, t, me, c);
            lines.add(line(t.word + ": it " + t.does + ".", NamedTextColor.GRAY));
            if (no != null) { lines.add(line("  " + v + ".0: not now, " + no + ".", NamedTextColor.DARK_GRAY)); continue; }
            b.add(btn("Write \"" + t.word + "\" " + v + ".0", "Computer Science " + need(pop, foe, t, v) + (adapts(pop, foe, t, v) ? " (from the sister model's)" : "") + ", " + days(pop, foe, t, v, c) + " days of evenings"
                    + (v > 1 ? "; " + gains(t) : ""), x -> { say(x, write(pop, foe, t, me, pl.character(x))); pl.roster.save(); model(pl, x, foe); }));
        }
        Menus.menu(p, "Program: " + Hack.name(foe), lines, b, x -> page(pl, x));
    }

    /** What a version more brings. */
    static String gains(Task t) {
        return switch (t) {
            case CARRY -> "+" + Math.round(100 * V_LOAD) + " % of the load";
            case WATCH -> "+" + Math.round(100 * V_GUARD) + " % of its watch at home; a third is hidden from 3.0, a quarter from 5.0";
            case SEARCH -> "+" + Math.round(100 * V_FIND) + " % of what it finds";
            case FIGHT -> "a robot +" + Math.round(V_HIT) + " to hit, a drone's own aim +" + AIM_STEP;
        };
    }

    /** The GM's: a program found, bought, won. */
    static void gm(FalloutakPlugin pl, Player g) {
        List<Ui.Btn> b = new ArrayList<>();
        for (String foe : CAN.keySet()) for (Task t : Task.values()) if (CAN.get(foe).contains(t) && version(pl.roster.pop, foe, t) < VERSIONS)
            b.add(btn(Hack.name(foe) + ": " + t.word + " " + (version(pl.roster.pop, foe, t) + 1) + ".0", "the base has it at once", x -> {
                pl.roster.pop.programs.computeIfAbsent(key(foe, t), k -> new Program()).version++;
                pl.roster.save();
                tellGm(x.getName() + " gave the base the program \"" + t.word + "\" for the " + low(foe));
                gm(pl, x);
            }));
        Menus.menu(g, "Give a program", List.of(line("Every machine of that model that is theirs runs it.", NamedTextColor.GRAY)), b, Menus::gm);
    }
}
