package cz.lollywood.falloutak;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.line;
import static cz.lollywood.falloutak.Menus.say;
import static cz.lollywood.falloutak.Menus.tellGm;

/**
 * THE CELLAR GANG IN JIHLAVA'S UNDERGROUND (Marek 12-04: *"the cellar gang - add them, we should also think about how they work."*;
 * `01b` §3: ~200, Prague's refugees who held out in the old town's cellars, holding the hospital's fusion unit, fixed and unreliable;
 * the world map's kind {@value #KEY}). Their quarters in the ruin (`09b` §4, `_tools/mc_underground.py`): the passages into them walled
 * with rubble but at their GATES, each kept by its guards; their people among the beds. How they work (Marek 12-04 (11): *"Dialogs
 * should not be scripted (except the generic ones)"*; *"What I need is just to make it clear that these NPCs talk."*; *"Trust - that is
 * just reputation."*):
 * <ul>
 *   <li><b>at a gate</b> (a player walks up to it, not the GM, not in a fight), by the gang's {@link Reputation}: an ENEMY, the guards
 *   fall on him at sight; FRIENDLY or better, or let in for the day by the GM, he passes; else they stop him: the first time a guard
 *   shouts the generic {@value #SHOUT} (they talk: the GM plays them), and a page with a button each: <b>talk with them</b> (the GM
 *   is told, he plays the guards, {@link Possess}), <b>turn back</b>, or <b>force your way</b> (a fight with the gate's guards where you
 *   stand, {@link Arena#fightHere}, and a feud: an enemy);</li>
 *   <li><b>their figures</b> (the guards at the gates, the people by the beds) stand there while a player is within {@value #NEAR}
 *   blocks, in the kind's look (its trim and skins), never saved;</li>
 *   <li><b>a monthly visit</b> they expect (who and why: the GM's notes), never on the day they first met ({@link #visit}).</li>
 * </ul>
 * What they want of the players and where it may lead is the GM's (his notes; their quests in the private {@code quests.json}).
 */
final class Gang {
    /** The world map's kind of the gang (its statblock: the raider's, its look: the kind's); its faction for the reputation. */
    static final String KEY = "raiders:cellar";
    /** The generic line a guard shouts at a stranger, once (Marek 12-04 (11): *"like "Who the hell are you?!""*). */
    static final String SHOUT = "Who the hell are you?!";
    /** A gate's reach, blocks; its level (± blocks). */
    static final double GATE_R = 4, LEVEL = 3;
    /** Their figures stand while a player is within so many blocks. */
    static final double NEAR = 40;
    /** The tag on their figures (removed when nobody is near, and on a restart). */
    static final String TAG = "falloutak_gang";
    /**
     * A MONTHLY VISIT (Marek 12-05: *"it should not happen on first day, but yes, it should 100% happen"*): its first day
     * {@value #VISIT_FIRST} days after the players first met the gang, then every {@value #VISIT_EVERY} [mine, EXAMPLE]; on its day the
     * first player among them makes it come: the GM is told and the quest {@value #VISIT_QUEST} (the private quests.json) is given him.
     */
    static final int VISIT_FIRST = 7, VISIT_EVERY = 30;
    static final String VISIT_QUEST = "gang-visit", STATE = "gang-state.json";
    static int firstMet = Integer.MIN_VALUE, nextVisit = Integer.MIN_VALUE;
    static Path stateFile;

    record Spot(int x, int y, int z, int guards) {}

    /** What a gate does when someone walks up to it. */
    enum Meet { ATTACK, PASS, BAR }

    final FalloutakPlugin pl;
    final List<Spot> gates = new ArrayList<>(), people = new ArrayList<>();
    final Set<String> worlds = new HashSet<>();
    /** The game day each player was let in (the GM's word); when each was last stopped (real ms); who has heard the shout. */
    final Map<UUID, Integer> letIn = new HashMap<>();
    final Map<UUID, Long> stopped = new HashMap<>();
    final Set<UUID> shouted = new HashSet<>();
    /** The figures standing: a spot's key to its entity. */
    final Map<String, UUID> figures = new HashMap<>();

    Gang(FalloutakPlugin pl) { this.pl = pl; }

    /** Reads the gang's part of {@value Bats#FILE} (its gates, people and worlds); none = no gang below ground. */
    String load(Path folder) {
        gates.clear(); people.clear(); worlds.clear();
        loadState(folder);
        Path f = folder.resolve(Bats.FILE);
        if (!Files.exists(f)) return "gang: no " + Bats.FILE + ": no cellar gang below ground";
        try {
            JsonObject o = JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8)).getAsJsonObject();
            parse(o, gates, people, worlds);
            return "gang: " + gates.size() + " gates, " + people.size() + " people in " + worlds;
        } catch (Exception e) {
            return "gang: " + Bats.FILE + " unreadable (" + e.getMessage() + ")";
        }
    }

    static void loadState(Path folder) {
        stateFile = folder.resolve(STATE);
        firstMet = nextVisit = Integer.MIN_VALUE;
        try {
            String t = Store.readText(stateFile);
            if (t == null) return;
            JsonObject o = JsonParser.parseString(t).getAsJsonObject();
            if (o.has("first_met")) firstMet = o.get("first_met").getAsInt();
            if (o.has("next_visit")) nextVisit = o.get("next_visit").getAsInt();
        } catch (Exception e) { firstMet = nextVisit = Integer.MIN_VALUE; }
    }

    static void saveState() {
        if (stateFile == null) return;
        JsonObject o = new JsonObject();
        o.addProperty("first_met", firstMet);
        o.addProperty("next_visit", nextVisit);
        Store.save(stateFile, o);
    }

    /** The players met the gang (a gate, or a quest of theirs): the first visit's day set, not that day. */
    static void met(int day) {
        if (firstMet != Integer.MIN_VALUE) return;
        firstMet = day;
        nextVisit = day + VISIT_FIRST;
        saveState();
    }

    /** Among them: within {@value #NEAR} blocks of a gate or of their people, in their world. */
    boolean among(Player p) {
        if (!worlds.contains(p.getWorld().getName())) return false;
        Location l = p.getLocation();
        for (List<Spot> part : List.of(gates, people))
            for (Spot s : part) if (Math.hypot(l.getX() - s.x() - 0.5, l.getZ() - s.z() - 0.5) <= NEAR && Math.abs(l.getY() - s.y()) <= 8) return true;
        return false;
    }

    /** The visit's day come and a player among them: the GM told, its quest given to him (anew after the last one's). */
    boolean visit(Player p, Character c) {
        if (nextVisit == Integer.MIN_VALUE || c.day() < nextVisit || !among(p)) return false;
        tellGm("gang: the monthly visit comes today, " + p.getName() + " among the gang (GMc §2)");
        Quests.Def d = Quests.defs.get(VISIT_QUEST);
        if (d != null) {
            Quests.kept.removeIf(k -> k.quest.equals(d.key) && k.stage >= d.stages.size());   // last month's, done
            if (!Quests.live(d.key)) { Quests.take(p, c, d); say(p, "Quest '" + d.name + "': see your journal (the Actions menu)."); }
        }
        while (nextVisit <= c.day()) nextVisit += VISIT_EVERY;
        saveState();
        return true;
    }

    /** The gang's part of the file: {@code gang.posts} the gates (and their guards), {@code gang.people}, {@code gang_worlds}. */
    static void parse(JsonObject o, List<Spot> gates, List<Spot> people, Set<String> worlds) {
        if (o.has("gang_worlds")) for (JsonElement w : o.getAsJsonArray("gang_worlds")) worlds.add(w.getAsString());
        if (!o.has("gang")) return;
        JsonObject g = o.getAsJsonObject("gang");
        for (String part : new String[]{"posts", "people"}) {
            JsonArray a = g.has(part) ? g.getAsJsonArray(part) : new JsonArray();
            for (JsonElement e : a) {
                JsonObject s = e.getAsJsonObject();
                Spot sp = new Spot(s.get("x").getAsInt(), s.get("y").getAsInt(), s.get("z").getAsInt(), s.has("guards") ? s.get("guards").getAsInt() : 0);
                (part.equals("posts") ? gates : people).add(sp);
            }
        }
    }

    /** At a gate: within its reach and at its level. */
    static boolean near(Spot s, double x, double y, double z) {
        return Math.hypot(x - (s.x() + 0.5), z - (s.z() + 0.5)) <= GATE_R && Math.abs(y - s.y()) <= LEVEL;
    }

    /** What the gate does by the gang's band: an enemy, they attack; friendly or let in today, he passes; else they stop him. */
    static Meet meet(Reputation.Band band, Integer letInDay, int day) {
        if (band == Reputation.Band.ENEMY) return Meet.ATTACK;
        return band == Reputation.Band.FRIENDLY || band == Reputation.Band.ALLY || letInDay != null && letInDay == day ? Meet.PASS : Meet.BAR;
    }

    /** The world map's kind of the gang (the loaded map's, else its numbers as `worldmap.json` has them). */
    static WorldMap.Kind kind() {
        WorldMap.Kind k = Travel.map == null ? null : Travel.map.kinds.get(KEY);
        return k != null ? k : new WorldMap.Kind(KEY, "the cellar gang (Jihlava)", 1, 0.15, 0.7, new double[]{1, 1, 1, 1}, "talk", 6, 0, 26, 6);
    }

    /** Each second, each player in the gang's world: at a gate they stop him (once in a while), let him by, or fall on him. */
    void second(Player p, Character c, boolean inFight) {
        if (inFight || gates.isEmpty() || !worlds.contains(p.getWorld().getName())) return;
        if (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR) return;
        visit(p, c);   // 12-05: the monthly visit on its day
        Location l = p.getLocation();
        for (Spot g : gates) {
            if (!near(g, l.getX(), l.getY(), l.getZ())) continue;
            Meet m = meet(Standing.band(c, KEY, false), letIn.get(p.getUniqueId()), c.day());
            if (m == Meet.PASS) return;
            long now = System.currentTimeMillis();
            Long last = stopped.get(p.getUniqueId());
            if (last != null && now - last < 15_000) return;   // not every second (the look: real time)
            stopped.put(p.getUniqueId(), now);
            if (m == Meet.ATTACK) { fight(p, g, Arena.Mode.AMBUSHED, "the cellar gang's guards know you: they fall on you at the gate"); return; }
            met(c.day());
            page(p, g);
            return;
        }
    }

    /** A guard speaks: to everyone within 16 blocks of the gate. */
    static void speak(Spot g, World w, String text) {
        Location at = new Location(w, g.x() + 0.5, g.y(), g.z() + 0.5);
        for (Player q : w.getPlayers())
            if (q.getLocation().distanceSquared(at) <= 16 * 16)
                q.sendMessage(Component.text("<Cellar gang guard> " + text, NamedTextColor.GOLD));
    }

    /** The gate's page: generic, no scripted talk (the GM plays them). */
    void page(Player p, Spot g) {
        List<Component> lines = new ArrayList<>();
        if (shouted.add(p.getUniqueId())) {
            speak(g, p.getWorld(), SHOUT);
            tellGm("gang: " + p.getName() + " at the cellar gang's gate " + g.x() + " " + g.y() + " " + g.z() + " (first time): they shout at him");
            lines.add(line(g.guards() + " of the cellar gang step into the passage, weapons up: \"" + SHOUT + "\"", NamedTextColor.GOLD));
        } else lines.add(line(g.guards() + " of the cellar gang bar the passage.", NamedTextColor.GOLD));
        lines.add(line("Thin, wary people with Prague's speech; about 200 of them hold Jihlava's cellars and the hospital's power. Their gates are "
                + "guarded, the other ways walled with rubble. They talk (the GM plays them).", NamedTextColor.GRAY));
        List<Ui.Btn> b = new ArrayList<>();
        b.add(btn("Talk with them", "the GM plays the guards", x -> {
            tellGm("gang: " + x.getName() + " talks to the guards at the gate " + g.x() + " " + g.y() + " " + g.z()
                    + ": play them (GM menu, Take over an NPC; let him in: The cellar gang)");
            say(x, "The guards wait for what you have to say.");
        }));
        b.add(btn("Turn back", "nothing happens", x -> say(x, "You turn back.")));
        b.add(btn("! Force your way", "a fight with the " + g.guards() + " guards where you stand, and a feud with the gang (an enemy)",
                x -> fight(x, g, Arena.Mode.PARLEY, "you force your way: the cellar gang's guards go for their weapons")));
        Menus.menu(p, "The cellar gang's gate", lines, b, null);
    }

    /** The GM's page: their reputation, the players stopped at their gates, his word on each. */
    void gmPage(Player p) {
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        int v = Reputation.of(KEY);
        Reputation.Band bd = Reputation.band(v);
        lines.add(line(gates.size() + " gates, " + people.size() + " of their people drawn" + (worlds.isEmpty() ? " (no underground.json: no gang)" : " in " + worlds),
                NamedTextColor.GRAY));
        lines.add(line("Their reputation: " + v + ", " + bd.text + (bd == Reputation.Band.ENEMY ? ": their guards fall on any player at sight"
                : bd == Reputation.Band.FRIENDLY || bd == Reputation.Band.ALLY ? ": their gates open" : ": strangers stopped at the gates"), bd.color));
        b.add(btn("Their reputation and ledger", "a deed with its reason (06 §6)", x -> Reputation.factionPage(x, KEY)));
        for (Player q : Bukkit.getOnlinePlayers()) {
            if (q.equals(p)) continue;
            int day = pl.character(q).day();
            boolean in = Integer.valueOf(day).equals(letIn.get(q.getUniqueId()));
            b.add(btn((in ? "Stop " : "Let in for the day: ") + q.getName(), in ? "stopped at the gates again" : "the guards let him pass today", x -> {
                if (Integer.valueOf(pl.character(q).day()).equals(letIn.get(q.getUniqueId()))) letIn.remove(q.getUniqueId());
                else letIn.put(q.getUniqueId(), pl.character(q).day());
                gmPage(x);
            }));
        }
        b.add(btn(bd == Reputation.Band.ENEMY ? "End the feud" : "! Start a feud", bd == Reputation.Band.ENEMY ? "hostile: stopped at the gates again"
                : "an enemy: they fall on any player at sight", x -> {
            if (Reputation.bandOf(KEY) == Reputation.Band.ENEMY) Reputation.endFeud(KEY, x.getName());
            else Reputation.feud(KEY, "the GM's feud");
            gmPage(x);
        }));
        Menus.menu(p, "The cellar gang (GM)", lines, b, Menus::gm);
    }

    /** A fight with a gate's guards where the party stands; a feud with the gang from now on (an enemy). */
    void fight(Player p, Spot g, Arena.Mode mode, String why) {
        List<Player> party = new ArrayList<>();
        for (Player q : Travel.party(p)) if (q.getWorld().equals(p.getWorld()) && !party.contains(q)) party.add(q);
        Location from = new Location(p.getWorld(), g.x() + 0.5, g.y(), g.z() + 0.5);
        String r = Arena.fightHere(pl, party, List.of(new Arena.Group(kind(), Math.max(1, g.guards()), false)), mode, pl.rnd.nextLong(), () -> { },
                from, "the cellar gang's gate under Jihlava");
        if (r.startsWith("!")) { say(p, r); return; }
        if (mode == Arena.Mode.PARLEY) Reputation.feud(KEY, "forced their gate");
        say(p, why + ".");
        tellGm("gang: a fight at the cellar gang's gate " + g.x() + " " + g.y() + " " + g.z() + " with " + p.getName());
    }

    /** Their figures: standing where a player is within {@value #NEAR} blocks, gone where nobody is (each second). */
    void draw() {
        if (gates.isEmpty() && people.isEmpty()) return;
        for (String wn : worlds) {
            World w = Bukkit.getWorld(wn);
            if (w == null) continue;
            List<Player> ps = w.getPlayers();
            for (int i = 0; i < gates.size() + people.size(); i++) {
                boolean gate = i < gates.size();
                Spot s = gate ? gates.get(i) : people.get(i - gates.size());
                int n = gate ? Math.max(1, s.guards()) : 1;
                for (int k = 0; k < n; k++) {
                    String key = wn + ":" + i + ":" + k;
                    Location at = new Location(w, s.x() + 0.5 + (k == 0 ? 0 : k % 2 == 1 ? 1.2 : -1.2), s.y(), s.z() + 0.5);
                    boolean seen = false;
                    for (Player q : ps) if (q.getLocation().distanceSquared(at) <= NEAR * NEAR) { seen = true; break; }
                    UUID u = figures.get(key);
                    Entity e = u == null ? null : Bukkit.getEntity(u);
                    if (Possess.held(u)) continue;                    // the GM plays it: it goes where he goes
                    if (seen && (e == null || e.isDead())) {
                        LivingEntity le = figure(w, at, gate ? "Cellar gang guard" : "Cellar gang", new Random(key.hashCode()));
                        if (le != null) figures.put(key, le.getUniqueId());
                    } else if (!seen && e != null) {
                        e.remove();
                        figures.remove(key);
                    }
                }
            }
        }
    }

    /** One of them standing: the kind's statblock's figure in its look, still, never saved. */
    static LivingEntity figure(World w, Location at, String name, Random r) {
        Arena.Foe foe = Arena.foe(KEY);
        if (foe == null) return null;
        WorldMap.Look look = Travel.map == null ? null : Travel.map.looks.get(KEY);
        LivingEntity e = Arena.spawn(w, foe, at, name);
        Battle.Target t = Arena.target(foe, name, r, foe.skill(), look);
        Battle.cosmetic(() -> Arena.dress(e, t, look, "the cellar gang"));
        e.setPersistent(false);
        e.addScoreboardTag(TAG);
        return e;
    }

    /** Every figure gone (the plugin's end). */
    void clear() {
        for (UUID u : figures.values()) { Entity e = Bukkit.getEntity(u); if (e != null) e.remove(); }
        figures.clear();
    }
}
