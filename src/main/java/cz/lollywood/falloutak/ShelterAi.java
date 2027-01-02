package cz.lollywood.falloutak;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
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
 * TODO 119, THE SHELTER'S NETWORK, its AI and the door (Lore `12-PROLOGUE` §4; Marek 12-23, the 191st and 192nd). *"shelter has a network of
 * computers + elevated accounts"*: the access terminals, the AI, and two small systems of their own, the reactor's (fusion batteries) and the
 * air's (a battery for a few hours). What one may do depends on the ACCOUNT one is logged in as, never on hacking a device; an AI holds
 * machines, never people. Every number EXAMPLE, the names and the texts mine.
 * <ul>
 *   <li><b>test</b>: no password, the basic data; <b>auditor</b>: its password is written down somewhere, reads everything; <b>communication</b>:
 *   its password is locked away, the radio, some of the doors, writes the files but the security's; <b>leadership</b>: its password only hinted
 *   at in what the auditor may read, every door inside, everything but the critical systems; <b>maintenance</b>: everything (the outer door, the
 *   reactor and the air shut down for service, the AI edited): hacked, and unblocked from the leadership's account;</li>
 *   <li><b>a password is a real one</b>, long and of any characters, and never changes; whoever has Computer Science {@link #READ} may see
 *   which of the characters he typed were right;</li>
 *   <li><b>the hack</b> (the maintenance account takes a key, no password): the hardware and the software looked over, then the key measured as
 *   the board uses it, or a hack written for the very version, less work when somebody has one for the version before;</li>
 *   <li>a loyal group may be asked to do a step in a player's place; one step a day each.</li>
 * </ul>
 */
final class ShelterAi implements Listener {
    private final FalloutakPlugin pl;

    ShelterAi(FalloutakPlugin pl) { this.pl = pl; }

    /** Czech for an order, a rule, a regulation [the name mine]. */
    static final String NAME = "ŘÁD", VERSION = "2.1", BEFORE = "2.0";
    /** The regulation's days inside (31st: *"survive inside for at least a year"*); the year the shelter was opened (its sign). */
    static final int YEAR = 365, OPENED = 2041;

    static final String TEST = "test", AUDITOR = "auditor", COMMUNICATION = "communication", LEADERSHIP = "leadership", MAINTENANCE = "maintenance";

    /** An account: its key, whose it is, what it may do. */
    record Account(String key, String whose, String rights) {}

    /** In the order of their rights. */
    static final List<Account> ACCOUNTS = List.of(
            new Account(TEST, "left over from the day the system was handed over, no password", "reads the basic data"),
            new Account(AUDITOR, "the regional office's inspector, twice a year", "reads everything, writes nothing"),
            new Account(COMMUNICATION, "the duty officer", "the radio, some of the doors, writes any file but the security's"),
            new Account(LEADERSHIP, "the deputy mayor", "every door inside, writes any file, unblocks accounts; never the critical systems"),
            new Account(MAINTENANCE, "the contractor's; blocked since the handover", "everything: the outer door, the reactor and the air shut down for service, " + NAME + " itself"));

    static Account account(String key) { for (Account a : ACCOUNTS) if (a.key().equals(key)) return a; return null; }

    // ------------------------------------------------------------------ the state
    static final class State {
        /** The passwords (made at the start, never changed), and what the deputy mayor made his of: the dog, the daughter, her year. */
        Map<String, String> passwords = new LinkedHashMap<>();
        String dog = "", daughter = "";
        int year;
        /** The accounts they are in; the passwords they have found. */
        Set<String> in = new LinkedHashSet<>(Set.of(TEST)), found = new LinkedHashSet<>(), agree = new LinkedHashSet<>();
        /** What was typed for each account and, once somebody has read it, which characters were right. */
        Map<String, List<String>> tries = new LinkedHashMap<>();
        Map<String, Long> day = new LinkedHashMap<>(), busy = new LinkedHashMap<>();
        Map<String, Integer> today = new LinkedHashMap<>();
        /** The maintenance account: looked over, somebody's hack for the version before found, the key's measuring and the hack's writing (1 = done), unblocked. */
        boolean known, older, unblocked;
        double measured, written;
        /** The outer door's bolts are open; the speakers are off; the regulation's year has run out and been told. */
        boolean bolts, quiet, over;
        /** The 283rd: another way out, in a quest's own words ("" none): neither the bolts nor the rubble stand in it. */
        String tunnel = "";
    }

    static State st = new State();
    static Path file;

    static void load(Path folder) {
        file = folder.resolve("shelter-ai.json");
        st = new State();
        doors.clear();
        try { if (Files.isRegularFile(folder.resolve(DOORS))) doors(Store.readText(folder.resolve(DOORS))); } catch (Exception e) { /* no doors to lock */ }
        if (!Files.isRegularFile(file)) return;
        try { State s = new Gson().fromJson(Store.readText(file), State.class); if (s != null) st = s; } catch (Exception e) { /* a broken file: logged in as nobody */ }
        st.in.removeIf(k -> account(k) == null);
        st.in.add(TEST);
    }

    static void save() { if (file != null) Store.save(file, new Gson().toJsonTree(st).getAsJsonObject()); }

    /** The prologue begins or ends. */
    static void reset() { st = new State(); }

    static boolean in(String account) { return st.in.contains(account); }

    // ------------------------------------------------------------------ the passwords
    static final List<String> DOGS = List.of("Baryk", "Azor", "Ferda", "Punta", "Alik", "Bobik", "Cezar", "Argo", "Zorro", "Brit", "Rocky", "Bady"),
            DAUGHTERS = List.of("Klara", "Eliska", "Tereza", "Natalie", "Barbora", "Veronika", "Lucie", "Adela", "Karolina", "Kristyna");
    static final String SIGNS = "!?#*+@%&=", LETTERS = "abcdefghjkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    private static String random(int n, Random rnd) { StringBuilder s = new StringBuilder(); for (int i = 0; i < n; i++) s.append(LETTERS.charAt(rnd.nextInt(LETTERS.length()))); return s.toString(); }

    /** An account's password: "" for test (none) and maintenance (a key, nothing one types). */
    static String password(String account, Random rnd) {
        if (st.passwords.isEmpty()) {
            st.passwords.put(AUDITOR, "Revize-" + random(4, rnd) + "-" + random(4, rnd));
            st.passwords.put(COMMUNICATION, random(4, rnd) + "#" + random(5, rnd) + "." + random(4, rnd));
            st.dog = DOGS.get(rnd.nextInt(DOGS.size()));
            st.daughter = DAUGHTERS.get(rnd.nextInt(DAUGHTERS.size()));
            st.year = OPENED - 12 - rnd.nextInt(20);
            String sign = String.valueOf(SIGNS.charAt(rnd.nextInt(SIGNS.length())));
            int at = rnd.nextInt(3);   // where he put the sign: the hints say only that there is one
            st.passwords.put(LEADERSHIP, st.dog + (at == 0 ? sign : "") + st.daughter + (at == 1 ? sign : "") + st.year + (at == 2 ? sign : ""));
        }
        return st.passwords.getOrDefault(account, "");
    }

    /** They hold this password: found, or on the last page of the manuals (event #46: the auditor's). */
    static boolean has(String account) { return st.found.contains(account) || account.equals(AUDITOR) && ShelterYear.st.codes; }

    /** Computer Science to see which characters were right (the 192nd: *"with CS 50, check which characters were right when entered"*). */
    static final double READ = 50;
    /** Wrong passwords an account takes a day. */
    static final int TRIES = 5;

    static boolean reads(double cs) { return Rules.check(cs, READ); }

    /**
     * A password typed: "" = logged in; else what the terminal says. {@code cs} the Computer Science of whoever types it, {@code power} his
     * *Power User* (half the time: twice the tries).
     */
    static String login(String account, String typed, double cs, boolean power, long day, Random rnd) {
        if (in(account)) return "! you are logged in already";
        if (account.equals(MAINTENANCE)) return "! it asks for a key, not for a password";
        String pw = password(account, rnd), t = typed == null ? "" : typed;
        if (t.isBlank()) return "! no password";
        if (st.day.getOrDefault(account, -1L) != day) { st.day.put(account, day); st.today.put(account, 0); }
        if (st.today.get(account) >= TRIES * (power ? 2 : 1)) return "! the account takes no more passwords today";
        if (t.equals(pw)) { st.in.add(account); return ""; }
        st.today.merge(account, 1, Integer::sum);
        st.tries.computeIfAbsent(account, k -> new ArrayList<>()).add(t);
        return "Wrong password" + (reads(cs) ? ". " + right(pw, t) : ".");
    }

    /** Which of the typed characters were right, and whether it is as long as the right one. */
    static String right(String password, String typed) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < typed.length(); i++) s.append(i < password.length() && typed.charAt(i) == password.charAt(i) ? typed.charAt(i) : '_');
        return typed + " → " + s + (typed.length() == password.length() ? " (as long as the right one)" : typed.length() < password.length() ? " (the right one is longer)" : " (the right one is shorter)");
    }

    // ------------------------------------------------------------------ the steps ("! why" = it cannot be done; "" = done)
    /** A search is Survival (12-12, 18th); the events' easy check. */
    static final double SEARCH = 40;
    /** The cabinet with the envelope: a cylinder lock picked, or the cabinet forced with a crowbar and a hammer, loud (`09e` §2, the 70th). */
    static final double PICK = 75, FORCE = 50;
    /** The network's machine: seen what it is; its key measured; a hack written from nothing, or from somebody's for the version before. */
    static final double LOOK = 40, MEASURE = 60, WRITE = 100, ADAPT = 60;
    /** Their days of work at the need. */
    static final double MEASURE_DAYS = 5, WRITE_DAYS = 10, ADAPT_DAYS = 5;

    static final String ONCE = "! one step a day each";

    static boolean free(String who, long day) { return st.busy.getOrDefault(who, 0L) < day; }

    private static boolean rolls(double skill, double need, Random rnd) { double c = Rules.criticalChance(skill, need); return Rules.sure(c) || rnd.nextDouble() * 100 < c || Feats.breaks(Feats.hand); }

    static boolean hacked() { return st.measured >= 1 - 1e-9 || st.written >= 1 - 1e-9; }

    /** The rooms searched for the auditor's password (*"passwords written somewhere"*). */
    static String search(String who, double survival, long day, Random rnd) {
        if (has(AUDITOR)) return "! you have the auditor's password";
        if (!free(who, day)) return ONCE;
        st.busy.put(who, day);
        password(AUDITOR, rnd);
        if (!rolls(survival, SEARCH, rnd)) return "Drawers, lockers, the backs of calendars. Nothing today.";
        st.found.add(AUDITOR);
        return "";
    }

    /** The cabinet in the command post with the duty officer's envelope (*"password locked somewhere"*). */
    static String cabinet(String who, double skill, boolean force, long day, Random rnd) {
        if (has(COMMUNICATION)) return "! the cabinet is empty";
        if (!free(who, day)) return ONCE;
        st.busy.put(who, day);
        password(COMMUNICATION, rnd);
        if (!rolls(skill, force ? FORCE : PICK, rnd)) return force ? "The whole floor has heard it, and the cabinet still holds." : "The lock does not give.";
        st.found.add(COMMUNICATION);
        return "";
    }

    /** What the account's machine is: its hardware, its software's version. */
    static String look(String who, double cs, long day, Random rnd) {
        if (st.known) return "! you know what it is";
        if (!free(who, day)) return ONCE;
        st.busy.put(who, day);
        if (!rolls(cs, LOOK, rnd)) return "A day over it, and it is still a cabinet that hums.";
        st.known = true;
        return "";
    }

    /** What the look tells. */
    static String machine() {
        return "The rack in the command post: " + NAME + " runs on it and keeps the accounts, version " + VERSION + ". Its disks are encrypted, and the key goes through one chip on the board each time it starts: "
                + "it can be measured there with the workshop's instruments. No hack for " + VERSION + " has ever been seen; one for " + BEFORE + " was going round before day D.";
    }

    /** The key measured on the board (Engineering, *"making them work is engineering"*): a day at the need is a fifth of it, less below, more above. */
    static String measure(String who, double engineering, boolean workshop, long day) {
        if (!st.known) return "! look the machine over first";
        if (hacked()) return "! you have the key";
        if (!workshop) return "! it takes the workshop's instruments (the maintenance workshop is out of order)";
        if (engineering < MEASURE / 2) return "! it takes at least Engineering " + Txt.f(MEASURE / 2);
        if (!free(who, day)) return ONCE;
        st.busy.put(who, day);
        st.measured = Math.min(1, st.measured + Math.min(4, engineering / MEASURE) / MEASURE_DAYS);
        return hacked() ? "" : "The key: " + Math.round(st.measured * 100) + " % of it read.";
    }

    /** Everybody's computers searched for the hack that was going round. */
    static String older(String who, double survival, long day, Random rnd) {
        if (!st.known) return "! look the machine over first: a hack fits one version only";
        if (st.older) return "! you have it";
        if (!free(who, day)) return ONCE;
        st.busy.put(who, day);
        if (!rolls(survival, SEARCH, rnd)) return "A day over other people's disks: holiday photos.";
        st.older = true;
        return "";
    }

    /** A hack written for this very version: from the one for the version before, or from nothing. A plain gate, as production's (11-29). */
    static String write(String who, double cs, boolean power, long day) {
        if (!st.known) return "! look the machine over first: a hack fits one version only";
        if (hacked()) return "! you have the key";
        double need = st.older ? ADAPT : WRITE;
        if (!Rules.check(cs, need)) return "! it takes Computer Science " + Txt.f(need) + (st.older ? "" : " from nothing, " + Txt.f(ADAPT) + " with a hack for " + BEFORE + " to start from");
        if (!free(who, day)) return ONCE;
        st.busy.put(who, day);
        st.written = Math.min(1, st.written + Math.min(4, cs / need) * (power ? 2 : 1) / (st.older ? ADAPT_DAYS : WRITE_DAYS));
        return hacked() ? "" : "The hack for " + VERSION + ": " + Math.round(st.written * 100) + " % done.";
    }

    /** Into the maintenance account: the key in hand and the account unblocked. */
    static String maintenance() {
        if (in(MAINTENANCE)) return "! you are logged in already";
        if (!st.unblocked) return "! the account is blocked: only the leadership's can unblock it";
        if (!hacked()) return "! it asks for a key you do not have";
        st.in.add(MAINTENANCE);
        return "";
    }

    // ------------------------------------------------------------------ the doors inside
    static final String DOORS = "shelter-doors.json", WAY = "way";
    /** The locked doors' blocks (the door's halves and its buttons), "world x y z" → the space's key ("way" = the outer door). */
    static final Map<String, String> doors = new HashMap<>();

    /** The private file of the build's doors (written by the Lore tool `falloutak_shelter.py doors`). */
    static void doors(String json) {
        JsonObject o = new Gson().fromJson(json, JsonObject.class);
        for (JsonElement w : o.getAsJsonArray("worlds")) for (JsonElement d : o.getAsJsonArray("doors")) for (JsonElement a : d.getAsJsonObject().getAsJsonArray("at")) {
            JsonArray p = a.getAsJsonArray();
            doors.put(w.getAsString() + " " + p.get(0).getAsInt() + " " + p.get(1).getAsInt() + " " + p.get(2).getAsInt(), d.getAsJsonObject().get("space").getAsString());
        }
    }

    /** Why this block's door does not open, null when it does. */
    static String shut(Production p, String world, int x, int y, int z) {
        String key = p.prologue ? doors.get(world + " " + x + " " + y + " " + z) : null;
        if (key == null) return null;
        if (key.equals(WAY)) return st.bolts ? null : "The outer door: its bolts are shut.";
        Production.Space s = p.space(key);
        return s == null || s.locked.isEmpty() ? null : s.name + ": the lock's light is red (" + s.locked + "'s to open).";
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = false)
    public void onDoor(PlayerInteractEvent e) {
        Block b = e.getClickedBlock();
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || b == null || pl.production == null) return;
        String why = shut(pl.production, b.getWorld().getName(), b.getX(), b.getY(), b.getZ());
        if (why == null || Works.gm(e.getPlayer())) return;
        e.setCancelled(true);
        say(e.getPlayer(), "! " + why);
    }

    /** The rooms still locked that this account opens. */
    static List<Production.Space> opens(Production p, String account) {
        List<Production.Space> l = new ArrayList<>();
        for (Production.Space s : p.spaces) if (s.locked.equals(COMMUNICATION) && !account.equals(AUDITOR) && !account.equals(TEST) || s.locked.equals(LEADERSHIP) && (account.equals(LEADERSHIP) || account.equals(MAINTENANCE))) l.add(s);
        return l;
    }

    // ------------------------------------------------------------------ what follows from an account
    /** The set may be operated: outside the prologue always, in it by the communication account and those above it. */
    static boolean radio(Production p) { return !p.prologue || in(COMMUNICATION) || in(LEADERSHIP) || in(MAINTENANCE); }

    /** The reactor's and the air's own systems, shut down for service and not only watched: their wear events half as often, the checks {@link #SERVICE} easier. */
    static boolean serviced(String room) { return in(MAINTENANCE) && (room.equals("Reactor") || room.equals("Air scrubbers")) || BaseAi.st.version > 0 && Menus.pl != null && BaseAi.on(Menus.pl.production); }   // TODO 295: under our rules it sees the wear coming in every room

    static final double SERVICE = 10;

    /** What the AI says: it has no eyes outside, it reads from the regulation's table; it only spooks them (31st), nothing follows from it. */
    static String warning(long day) {
        List<String> l = List.of("No data from the surface. By the table in annex 3 the dose outside is deadly. The regulation recommends sitting down.",
                "No all-clear has been received. Residents are asked not to queue at the door.",
                "No data from the surface. The table in annex 3 is valid for the whole year.");
        return l.get((int) (day / 7 % l.size()));
    }

    /** What is on the air (the only thing that reaches them from outside): the danger is the people (31st: *"a lot people outside with hunger"*). */
    static String air(long day) {
        return day <= 14 ? "one emergency broadcast over and over, then nothing."
                : day <= 60 ? "voices asking for food, for water, for people by name. Somebody says the dust is no longer the worst of it."
                : day <= 180 ? "a village warns every other village about armed people on the road. They were let in, and then they stayed."
                : day <= YEAR ? "fewer voices every week. Those who still speak speak of their guards and of what a sack of flour costs."
                : "a few steady voices, places with walls and names. They ask who else is left.";
    }

    /** A day of the prologue: the regulation's year runs out (the bolts open), or once a week a warning once the bolts are open. */
    static List<String> day(Production p, long day) {
        if (!p.prologue) return List.of();
        if (day > YEAR) {
            if (st.over) return List.of();
            st.over = true;
            st.bolts = true;
            return List.of("* " + NAME + ": the regulation's year is over. The bolts of the outer door are open.");
        }
        return st.bolts && !st.quiet && day % 7 == 0 ? List.of("* " + NAME + " over the speakers: " + warning(day)) : List.of();
    }

    // ------------------------------------------------------------------ the way out
    /** What still keeps them in (empty = only the players' word). The rubble lies behind the outer door. */
    static List<String> bars(Production p) {
        List<String> l = new ArrayList<>();
        if (!st.tunnel.isEmpty()) return l;
        if (!st.bolts) l.add("the bolts of the outer door are shut");
        if (p.rubble > 0) l.add(Txt.f(p.rubble) + " m3 of rubble lie in the stairwell behind it (" + (int) Math.ceil(p.rubble / Production.DIG.way_run)
                + " runs of Clear the way in, Work anywhere in the base)");
        return l;
    }

    /** Why the stairwell cannot be dug out yet, null when it can: nobody gets to it through the shut door. */
    static String noWay() { return st.bolts ? null : "the rubble lies behind the outer door, and its bolts are shut (the shelter's page → The way out)"; }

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

    /** A player says yes, or takes it back; at more than half they go out. Returns what he is told. */
    static String agree(FalloutakPlugin pl, Player p, boolean yes) {
        if (!pl.production.prologue) return "! the shelter is open already";
        List<String> bars = ShelterStory.ready(pl);
        if (!bars.isEmpty()) return "! there is no way out yet: " + String.join("; ", bars);
        String id = p.getUniqueId().toString();
        if (!yes) { st.agree.remove(id); save(); return "You would rather wait."; }
        st.agree.add(id);
        int n = agreed(), need = needed(voters().size());
        if (n < need) {
            save();
            tell(ShelterStory.DOOR, name(pl, p) + " wants to open the shelter: " + n + " of the " + need + " it takes. (The shelter's page → The way out)");
            return "You want the shelter open.";
        }
        int d = Prologue.day(pl);
        String way = !st.bolts || pl.production.rubble > 0 ? st.tunnel : "";
        ShelterStory.write(pl, ShelterStory.DOOR, !way.isEmpty() ? "You leave on day " + d + ": " + way + "." : "The shelter opens on day " + d + ".");
        tell(ShelterStory.DOOR, "The shelter opens on day " + d + ". " + Prologue.stop(pl));
        ShelterStory.show(pl);
        tellGm("the shelter opened on day " + d + (way.isEmpty() ? "" : " by another way: " + way) + (d <= YEAR ? ", " + (YEAR + 1 - d) + " days before the regulation's year ends: the first year outside is far harder" : ""));
        return "";
    }

    private static void tell(String s) { tell(ShelterStory.DOORS, s); }

    /** What everybody hears, into the journal's chapter too (TODO 288). */
    private static void tell(int chapter, String s) {
        ShelterStory.write(Menus.pl, chapter, s);
        for (Player o : Bukkit.getOnlinePlayers()) Log.send(o, Component.text(s, NamedTextColor.GOLD));
    }

    // ------------------------------------------------------------------ who does a step
    /** Who does it: a player, or a group's best in his place. */
    record Hand(String id, String name, String group, Character c) {
        double skill(String s) { return c.skill(s) + Capers.before(c); }   // Planet Dirt: a machine from before day D
        boolean power() { return c.hasPerk("Power User"); }
    }

    /** `06b`: orders are obeyed from this loyalty on. */
    static final double LOYAL = 20;

    /** The player, then the best loyal group when it is better than he is at that skill. */
    static List<Hand> hands(FalloutakPlugin pl, Player p, String skill) {
        List<Hand> l = new ArrayList<>();
        Hand me = new Hand(p.getUniqueId().toString(), name(pl, p), "", pl.character(p)), best = null;
        l.add(me);
        if (!ShelterPeople.obeyed(pl)) return l;   // the 194th: nobody works for them before one of them leads
        for (Population.Group g : pl.roster.pop.groups) {
            Character sb = g.faction.isEmpty() && pl.roster.pop.members(g.name) > 0 ? pl.roster.statblock(g.name) : null;
            if (sb == null || Society.loyalty(g, pl.roster.pop.worldHours) < LOYAL || sb.skill(skill) <= me.skill(skill)) continue;
            if (best == null || sb.skill(skill) > best.skill(skill)) best = new Hand("group:" + g.name, "the " + g.name, g.name, sb);
        }
        if (best != null) l.add(best);
        return l;
    }

    private interface Step { String run(Hand h, long day); }

    /** A step's buttons, the player's own and a group's in his place; {@code won} what is told when it is done, its need's XP to who did it. */
    private static void step(FalloutakPlugin pl, Player p, List<Ui.Btn> b, String label, String skill, double need, String tip, String won, java.util.function.Consumer<Player> again, Step run) {
        for (Hand h : hands(pl, p, skill)) b.add(btn(label + (h.group().isEmpty() ? "" : " (ask " + h.name() + ")"),
                tip + ": " + (h.group().isEmpty() ? "your " : "their ") + skill + " " + Math.round(h.skill(skill)) + " against " + Txt.f(need) + "; a day's work", x -> {
                    long day = Prologue.day(pl);
                    String r = free(h.id(), day) ? Feats.by(h.group().isEmpty() ? pl.character(x) : null, () -> run.run(h, day)) : "! " + h.name() + ": enough for today, one step a day";
                    save();
                    if (r.isEmpty()) {
                        long xp = Rules.checkXp(need, false);
                        if (h.group().isEmpty()) pl.roster.award(x, xp, label); else pl.roster.pool(h.group(), xp);
                        tell(h.name() + ": " + won);
                    } else say(x, r);
                    again.accept(x);
                }));
    }

    // ------------------------------------------------------------------ the pages
    /** The shelter page's lines. */
    static List<String> notices(FalloutakPlugin pl) {
        List<String> l = new ArrayList<>();
        int d = Prologue.day(pl);
        if (!st.quiet && d <= YEAR) l.add(NAME + ": " + warning(d));
        if (pl.production.radioKm() > 0) l.add("On the air: " + air(d));
        return l;
    }

    static void buttons(FalloutakPlugin pl, List<Ui.Btn> b) {
        b.add(btn("What the store holds", "taking stock: every kind of goods by its tier, how long the food lasts", x -> stock(pl, x)));
        b.add(btn("A terminal", "the shelter's network: log in, " + st.in.size() + " of " + ACCOUNTS.size() + " accounts yours", x -> terminal(pl, x)));
        b.add(btn("The way out", "the outer door and the stairwell: what still keeps you in, who wants to go", x -> wayOut(pl, x)));
    }

    static void terminal(FalloutakPlugin pl, Player p) {
        password(TEST, pl.rnd);   // they are what they are from the first look
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        lines.add(line("The shelter's network: the terminals, " + NAME + " in the command post, and two small systems of their own, the reactor's (fusion batteries) and the air's (a battery for a few hours).", NamedTextColor.GOLD));
        for (Account a : ACCOUNTS) {
            boolean in = in(a.key());
            lines.add(line((in ? "[logged in] " : "[" + (a.key().equals(MAINTENANCE) ? st.unblocked ? "a key" : "blocked" : "a password") + "] ") + a.key() + ", " + a.whose() + ": " + a.rights() + ".", in ? NamedTextColor.GREEN : NamedTextColor.GRAY));
            b.add(btn(a.key(), in ? "what it shows and what it may do" : "log in", x -> page(pl, x, a)));
        }
        if (!has(AUDITOR) && !in(AUDITOR)) step(pl, p, b, "Search the rooms for a password", "Survival", SEARCH, "somebody always writes it down", "the auditor's password was on the back of a calendar.", x -> terminal(pl, x),
                (h, day) -> search(h.id(), h.skill("Survival"), day, pl.rnd));
        if (!has(COMMUNICATION) && !in(COMMUNICATION)) {
            step(pl, p, b, "Pick the cabinet in the command post", "Sneak", PICK, "a cylinder lock, and nobody hears it", "the cabinet is open, and nobody has heard it: the duty officer's envelope, sealed.", x -> terminal(pl, x),
                    (h, day) -> cabinet(h.id(), h.skill("Sneak") + Feats.fingers(h.c()), false, day, pl.rnd));
            step(pl, p, b, "Force the cabinet in the command post", "Crafting", FORCE, "a crowbar and a hammer, everybody hears it", "the cabinet is open: the duty officer's envelope, sealed. The whole floor has heard it. In here that costs nothing; outside, noise brings whoever is near.", x -> terminal(pl, x),
                    (h, day) -> cabinet(h.id(), h.skill("Crafting"), true, day, pl.rnd));
        }
        Menus.menu(p, "A terminal", lines, b, x -> Prologue.menu(pl, x));
    }

    /** The passwords an account was tried with today (before the first, on day 0 too: none; the bots' round of 0.344.0 broke on it). */
    static int tried(String account, long day) { return st.day.getOrDefault(account, -1L) == day ? st.today.getOrDefault(account, 0) : 0; }

    static void page(FalloutakPlugin pl, Player p, Account a) {
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        List<Ui.In> in = new ArrayList<>();
        if (in(a.key())) {
            for (String s : files(pl, a.key())) lines.add(line(s, NamedTextColor.GRAY));
            for (Production.Space s : opens(pl.production, a.key())) b.add(btn("Unlock: " + s.name, Txt.f(s.floor) + " m2", x -> { tell(s.name + " is unlocked" + inside(pl, s)); page(pl, x, a); }));
            if (a.key().equals(LEADERSHIP) && !st.unblocked) b.add(btn("Unblock the maintenance account", "it still wants its key", x -> { st.unblocked = true; save(); tell("The maintenance account is unblocked."); page(pl, x, a); }));
            if (!st.quiet && List.of(COMMUNICATION, LEADERSHIP, MAINTENANCE).contains(a.key())) b.add(btn("Turn the announcements off", "the speakers are a file like any other", x -> { st.quiet = true; save(); tell(NAME + " says nothing more over the speakers."); page(pl, x, a); }));
            if (a.key().equals(MAINTENANCE) && !st.bolts) b.add(btn("Open the bolts of the outer door", "behind it the stairwell and its rubble; the street is shut off by it still", x -> {
                st.bolts = true;
                save();
                tell(ShelterStory.DOOR, NAME + ": the bolts of the outer door are open. This is against the regulation. It has been written down.");
                tellGm("the shelter's outer door unbolted by " + x.getName() + " (the maintenance account)");
                page(pl, x, a);
            }));
            Menus.menu(p, "Logged in: " + a.key(), lines, b, x -> terminal(pl, x));
            return;
        }
        lines.add(line(a.key() + ", " + a.whose() + ": " + a.rights() + ".", NamedTextColor.GRAY));
        if (a.key().equals(MAINTENANCE)) { hack(pl, p, a, lines, b); return; }
        String pw = password(a.key(), pl.rnd);
        double cs = pl.character(p).skill("Computer Science") + Capers.before(pl.character(p));
        long day = Prologue.day(pl);
        if (has(a.key())) lines.add(line("You have its password: " + pw, NamedTextColor.GREEN));
        for (String t : st.tries.getOrDefault(a.key(), List.of())) lines.add(line(reads(cs) ? right(pw, t) : t + ": wrong", NamedTextColor.YELLOW));
        int left = TRIES * (pl.character(p).hasPerk("Power User") ? 2 : 1) - tried(a.key(), day);
        lines.add(line("Passwords it takes today: " + Math.max(0, left) + ". " + (reads(cs) ? "You can tell which characters were right." : "With Computer Science " + Txt.f(READ) + " one can tell which characters were right."), NamedTextColor.GRAY));
        in.add(Ui.In.text("pw", Component.text("Password")).initial(has(a.key()) ? pw : "").maxLength(40).build());
        b.add(form("Log in", "big and small letters matter", (v, x) -> {
            boolean first = !in(a.key());
            String r = login(a.key(), v.getText("pw"), pl.character(x).skill("Computer Science") + Capers.before(pl.character(x)), pl.character(x).hasPerk("Power User"), Prologue.day(pl), pl.rnd);
            save();
            if (r.isEmpty() && first) {
                if (!has(a.key())) pl.roster.award(x, Rules.checkXp(READ, false), "the " + a.key() + " password");
                into(pl, a, name(pl, x));
            } else say(x, r);
            page(pl, x, a);
        }));
        Menus.menu(p, "Log in: " + a.key(), lines, in, b, x -> terminal(pl, x), 2);
    }

    /** A room opened, and what lay in it now in the store (THE 280th). */
    private static String inside(FalloutakPlugin pl, Production.Space s) {
        String got = pl.production.unlock(s, pl.base);
        pl.production.save();
        return got.isEmpty() ? "." : ". Inside, now in the store: " + got + ".";
    }

    static void into(FalloutakPlugin pl, Account a, String who) {
        tell(who + " is logged in as " + a.key() + ": " + a.rights() + ".");
        tellGm("the shelter's network: the " + a.key() + " account taken by " + who);
    }

    private static void hack(FalloutakPlugin pl, Player p, Account a, List<Component> lines, List<Ui.Btn> b) {
        java.util.function.Consumer<Player> again = x -> page(pl, x, a);
        lines.add(line((st.unblocked ? "Unblocked. " : "Blocked: only the leadership's account can unblock it. ") + (hacked() ? "You have its key." : "It asks for a key, not for a password."), NamedTextColor.WHITE));
        if (!st.known) step(pl, p, b, "Look the machine over", "Computer Science", LOOK, "what hardware it is, which version runs on it", "it is known now what keeps the accounts.", again, (h, day) -> look(h.id(), h.skill("Computer Science"), day, pl.rnd));
        else {
            lines.add(line(machine(), NamedTextColor.GRAY));
            if (st.measured > 0 && !hacked()) lines.add(line("The key: " + Math.round(st.measured * 100) + " % of it read.", NamedTextColor.AQUA));
            if (st.written > 0 && !hacked()) lines.add(line("The hack for " + VERSION + ": " + Math.round(st.written * 100) + " % done.", NamedTextColor.AQUA));
            if (!hacked()) {
                step(pl, p, b, "Measure the key on the board", "Engineering", MEASURE, Txt.f(MEASURE_DAYS) + " days at the need, more below it, less above", "the key is read, whole.", again, (h, day) -> measure(h.id(), h.skill("Engineering"), workshop(pl.production), day));
                if (!st.older) step(pl, p, b, "Look for the hack for " + BEFORE, "Survival", SEARCH, "on everybody's computers and disks", "a hack for " + BEFORE + ", on somebody's old disk.", again, (h, day) -> older(h.id(), h.skill("Survival"), day, pl.rnd));
                step(pl, p, b, st.older ? "Rewrite the hack for " + VERSION : "Write a hack for " + VERSION, "Computer Science", st.older ? ADAPT : WRITE, Txt.f(st.older ? ADAPT_DAYS : WRITE_DAYS) + " days at the need, less above", "the hack works.", again,
                        (h, day) -> write(h.id(), h.skill("Computer Science"), h.power(), day));
            }
        }
        if (hacked()) b.add(btn("Log in with the key", st.unblocked ? "everything is yours" : "blocked still", x -> {
            String r = maintenance();
            save();
            if (r.isEmpty()) into(pl, a, name(pl, x)); else say(x, r);
            page(pl, x, a);
        }));
        Menus.menu(p, "Log in: " + a.key(), lines, b, x -> terminal(pl, x));
    }

    /** What an account shows: the basic data, everything, what it may do. */
    static List<String> files(FalloutakPlugin pl, String account) {
        List<String> l = new ArrayList<>();
        password(account, pl.rnd);
        switch (account) {
            case TEST -> {
                l.add("Day " + Prologue.day(pl) + ". Persons present: " + pl.roster.pop.total() + " (on the list: 0). Reactor: OK. Air: OK. Water: OK. Outer door: " + (st.bolts ? "unbolted" : "shut, by the regulation") + ".");
                l.add("Shelter opened " + OPENED + ". Financed from EU funds. Handover protocol: signed. The test account is to be deleted after the handover.");
                l.add("Passwords: at least twelve characters, a capital letter, a number and a special character, no accents. " + TRIES + " wrong ones a day.");
                l.add("The auditor's password is changed every half a year; to be memorised, NOT written down again.");
            }
            case AUDITOR -> {
                for (String k : List.of("Reactor", "Air scrubbers", "Water filtration", "Radio station")) for (Production.Building x : pl.production.buildings)
                    if (x.kind.equals(k)) l.add(x.name + ": really at " + Math.round(x.condition) + " %.");
                l.add("Doors: " + locks(pl.production) + "; the outer one by the maintenance account, or after a year.");
                l.add("Inventory of the command post, item 14: a steel cabinet, in it a sealed envelope, the communication account's password.");
                l.add("The regulation, § 9: a year. Beside it, by hand: because nobody lives through the first one out there. Not by law, by common sense.");
                l.add("THE LIST: 116 names, one for each bed: the councillors, the regional office, the contractor's family. Arrived on day D: none.");
                l.addAll(mail());
            }
            case COMMUNICATION -> {
                l.add(pl.production.radioKm() > 0 ? "The radio is yours. On the air: " + air(Prologue.day(pl)) : "The radio is yours to operate, once somebody mends it.");
                l.add("Duty log, the last entry: line to Prague dead. Line to the regional office dead. Went to look at the street. (No entry after that.)");
            }
            case LEADERSHIP -> {
                l.add("Every door inside is yours. The outer door, the reactor, the air and " + NAME + " itself: maintenance only.");
                l.add("Order 1, a draft: In a crisis the shelter is commanded by the deputy mayor. Order 2, a draft: If he does not come, by whoever the others listen to.");
            }
            default -> {
                l.add("Everything is yours. The reactor and the air can be shut down for a proper service, one at a time: the reactor's own batteries last, the air's only a few hours.");
                l.add(NAME + "'s orders, line 1: keep them in for a year. Line 2: keep them alive. Nobody has written which one comes first.");
            }
        }
        return l;
    }

    /** The deputy mayor's mail: his password is only hinted at. */
    static List<String> mail() {
        return List.of("Mail to the leadership account, from the vet: " + st.dog + " is due for his vaccination.",
                "Mail to the leadership account, from the IT office: The dog's name and then your daughter's with her year of birth is not a safe password, not even with a special character somewhere in it. Please change it.",
                "Mail from the leadership account, to his sister: " + st.daughter + " gave the speech at the opening. " + (OPENED - st.year) + " years old and not nervous at all. I was.");
    }

    private static String locks(Production p) {
        List<String> l = new ArrayList<>();
        for (Production.Space s : p.spaces) if (!s.locked.isEmpty()) l.add(s.name + " (" + s.locked + ")");
        return l.isEmpty() ? "none locked inside" : String.join(", ", l);
    }

    /** The maintenance workshop stands and works. */
    static boolean workshop(Production p) { for (Production.Building b : p.buildings) if (b.kind.equals("Workshop") && b.condition > 0) return true; return false; }

    /** Taking stock: the store by type and tier (they look inside, nobody keeps it from them). */
    static List<String> stock(FalloutakPlugin pl) {
        List<String> l = new ArrayList<>();
        l.add("The food lasts everyone " + Math.round(ShelterYear.days(pl.shelterWorld())) + " days by today's rations; the regulation's year has "
                + Math.max(0, YEAR + 1 - Prologue.day(pl)) + " left.");
        for (String type : Base.types()) {
            StringBuilder s = new StringBuilder();
            for (int t = 1; t <= 4; t++) { int n = ShelterYear.units(pl.base, type, t); if (n > 0) s.append(s.length() == 0 ? "" : " · ").append(Rules.roman(t)).append(" ").append(n); }
            if (s.length() > 0) l.add(type + ": " + s);
        }
        if (ShelterPeople.record()) l.add("The record: " + ShelterPeople.hoard() + " signed out \"for the leadership\" since the coach leads. Everybody could see it (Who leads).");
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
        List<String> bars = ShelterStory.ready(pl);
        lines.add(line("Day " + d + ". The way out: " + (!st.tunnel.isEmpty() ? st.tunnel + ". The outer door may stay as it is." : "the airlock, the outer door, the stairwell, 20 m up to the street."), NamedTextColor.GOLD));
        for (String s : bars) lines.add(line("Still in the way: " + s + ".", NamedTextColor.RED));
        if (!st.bolts && st.tunnel.isEmpty()) lines.add(line("By the regulation the bolts open in " + Math.max(0, YEAR + 1 - d) + " days; before that only the maintenance account opens them.", NamedTextColor.GRAY));
        for (String n : notices(pl)) lines.add(line(n, NamedTextColor.AQUA));
        if (bars.isEmpty()) {
            int need = needed(voters().size());
            boolean mine = st.agree.contains(p.getUniqueId().toString());
            lines.add(line("Nothing keeps you in but you: " + agreed() + " of the " + need + " it takes want to go. Once the shelter is open, its year is over.", NamedTextColor.WHITE));
            if (!mine) b.add(btn("Open the shelter", "your word; it opens when more than half of the players online want it", x -> { String r = agree(pl, x, true); if (!r.isEmpty()) { say(x, r); wayOut(pl, x); } }));
            else b.add(btn("Rather wait", "take your word back", x -> { say(x, agree(pl, x, false)); wayOut(pl, x); }));
        }
        lines.add(line("Out there are people with guns. Who has never crouched behind cover or aimed at a leg tries it here first: Practise a fight.", NamedTextColor.GRAY));   // TODO 301
        b.add(btn("Practise a fight", "three minutes, a borrowed pistol, two raiders: nothing of it is kept", x -> say(x, FightSchool.start(x))));
        Menus.menu(p, "The way out", lines, b, x -> Prologue.menu(pl, x));
    }

    /** The GM's: the passwords (to hide in the build, on a body, in somebody's head), the players' own way in, the doors, the rubble. */
    static void gmButtons(FalloutakPlugin pl, List<Component> lines, List<Ui.Btn> b) {
        password(TEST, pl.rnd);
        save();
        lines.add(line("The network's passwords: " + String.join(", ", st.passwords.entrySet().stream().map(e -> e.getKey() + " " + e.getValue()).toList()) + ". Logged in: " + String.join(", ", st.in)
                + (hacked() ? "; the key is theirs" : "") + ". Locked: " + locks(pl.production) + "; the outer door " + (st.bolts ? "unbolted" : "bolted") + "; " + Txt.f(Math.max(0, pl.production.rubble)) + " m3 of rubble", NamedTextColor.GRAY));
        for (Account a : ACCOUNTS) if (!in(a.key())) b.add(btn("Their own way: the " + a.key() + " account", "talked out of somebody, tricked, found: whatever they did, it worked", x -> { st.in.add(a.key()); save(); into(pl, a, "their own way"); Prologue.gmMenu(pl, x); }));
        for (Production.Space s : pl.production.spaces) if (!s.locked.isEmpty()) b.add(btn("Forced: " + s.name, "the door gave way", x -> { tell(s.name + " is open" + inside(pl, s)); Prologue.gmMenu(pl, x); }));
        if (pl.production.rubble > 0) b.add(btn("The way in is clear", "the rubble gone by the players' own way", x -> { pl.production.rubble = 0; pl.production.save(); Prologue.gmMenu(pl, x); }));
    }
}
