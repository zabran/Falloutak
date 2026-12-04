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
import org.bukkit.inventory.ItemStack;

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
 * `01b` §3: ~200 holding the old town's cellars and the hospital's fusion unit, fixed and unreliable; the world map's kind
 * {@value #KEY}, people who talk before they fight). Their quarters in the ruin (`09b` §4, `_tools/mc_underground.py`): the passages
 * into them walled with rubble but at their GATES, each kept by its guards; their people among the beds. How they work beyond this is
 * `OPEN.md` [the form mine, EXAMPLE]:
 * <ul>
 *   <li><b>at a gate</b> (whoever walks up to it, not the GM, not in a fight): the guards bar the way and say their terms, a page with a
 *   button each: <b>talk your way in</b> (Rhetorics {@value #TALK_NEED}, a check, never a roll; failed, they will not hear more today),
 *   <b>pay the toll</b> ({@value #TOLL} portions of food), <b>turn back</b>, or <b>force your way</b> (a fight with the gate's guards
 *   where you stand, {@link Arena#fightHere}, and a feud);</li>
 *   <li><b>let in</b> for the game day; <b>a feud</b> (forced, or struck in a talk on the world map: {@link Travel#feuds}): the guards
 *   fall on him at sight;</li>
 *   <li><b>their figures</b> (the guards at the gates, the people by the beds) stand there while a player is within {@value #NEAR}
 *   blocks, in the kind's look (its trim and skins), never saved.</li>
 * </ul>
 */
final class Gang {
    /** The world map's kind of the gang (its statblock: the raider's, its look: the kind's). */
    static final String KEY = "raiders:cellar";
    /** Rhetorics that talks the guards round [mine, EXAMPLE]; the toll in portions of food; a gate's reach, blocks; its level (± blocks). */
    static final int TALK_NEED = 60, TOLL = 2;
    static final double GATE_R = 4, LEVEL = 3;
    /** Their figures stand while a player is within so many blocks. */
    static final double NEAR = 40;
    /** The tag on their figures (removed when nobody is near, and on a restart). */
    static final String TAG = "falloutak_gang";

    record Spot(int x, int y, int z, int guards) {}

    /** What a gate does when someone walks up to it. */
    enum Meet { ATTACK, PASS, BAR }

    final FalloutakPlugin pl;
    final List<Spot> gates = new ArrayList<>(), people = new ArrayList<>();
    final Set<String> worlds = new HashSet<>();
    /** The game day each player was let in; the day a talk failed (no more talk that day); when each was last stopped (real ms). */
    final Map<UUID, Integer> letIn = new HashMap<>(), talkFailed = new HashMap<>();
    final Map<UUID, Long> stopped = new HashMap<>();
    /** The figures standing: a spot's key to its entity. */
    final Map<String, UUID> figures = new HashMap<>();

    Gang(FalloutakPlugin pl) { this.pl = pl; }

    /** Reads the gang's part of {@value Bats#FILE} (its gates, people and worlds); none = no gang below ground. */
    String load(Path folder) {
        gates.clear(); people.clear(); worlds.clear();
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

    /** What the gate does: a feud, they attack; let in today, he passes; else they bar the way. */
    static Meet meet(boolean feud, Integer letInDay, int day) {
        if (feud) return Meet.ATTACK;
        return letInDay != null && letInDay == day ? Meet.PASS : Meet.BAR;
    }

    /** Whether his Rhetorics talks the guards round (a check: a comparison, never a roll). */
    static boolean talks(double rhetorics) { return rhetorics >= TALK_NEED; }

    /** The world map's kind of the gang (the loaded map's, else its numbers as `worldmap.json` has them). */
    static WorldMap.Kind kind() {
        WorldMap.Kind k = Travel.map == null ? null : Travel.map.kinds.get(KEY);
        return k != null ? k : new WorldMap.Kind(KEY, "the cellar gang (Jihlava)", 1, 0.15, 0.7, new double[]{1, 1, 1, 1}, "talk", 6, 0, 26, 6);
    }

    /** Each second, each player in the gang's world: at a gate they bar the way (once in a while), let him by, or fall on him. */
    void second(Player p, Character c, boolean inFight) {
        if (inFight || gates.isEmpty() || !worlds.contains(p.getWorld().getName())) return;
        if (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR) return;
        Location l = p.getLocation();
        for (Spot g : gates) {
            if (!near(g, l.getX(), l.getY(), l.getZ())) continue;
            Meet m = meet(Travel.feuds.contains(KEY), letIn.get(p.getUniqueId()), c.day());
            if (m == Meet.PASS) return;
            long now = System.currentTimeMillis();
            Long last = stopped.get(p.getUniqueId());
            if (last != null && now - last < 15_000) return;   // not every second (the look: real time)
            stopped.put(p.getUniqueId(), now);
            if (m == Meet.ATTACK) { fight(p, g, Arena.Mode.AMBUSHED, "the cellar gang's guards know you: they fall on you at the gate"); return; }
            page(p, c, g);
            return;
        }
    }

    /** The gate's page: their terms, a button for each answer. */
    void page(Player p, Character c, Spot g) {
        List<Component> lines = new ArrayList<>();
        lines.add(line(g.guards() + " of the cellar gang bar the passage: \"The old town is ours, and what lies under it. Pay, talk, or turn back.\"",
                NamedTextColor.GOLD));
        lines.add(line("About 200 of them hold Jihlava's cellars and the hospital's power; their gates are guarded, the other ways walled with rubble.",
                NamedTextColor.GRAY));
        List<Ui.Btn> b = new ArrayList<>();
        int day = c.day();
        if (!Integer.valueOf(day).equals(talkFailed.get(p.getUniqueId())))
            b.add(btn("Talk your way in", "your Rhetorics " + Math.round(c.skill("Rhetorics")) + " against " + TALK_NEED + " (a check, no roll); failed, "
                    + "not again today", x -> say(x, talk(x, pl.character(x)))));
        b.add(btn("Pay the toll (" + TOLL + " portions of food)", "they let you in for the day", x -> say(x, pay(x, pl.character(x)))));
        b.add(btn("Turn back", "nothing happens", x -> say(x, "You turn back.")));
        b.add(btn("! Force your way", "a fight with the " + g.guards() + " guards where you stand, and a feud with the gang",
                x -> fight(x, g, Arena.Mode.PARLEY, "you force your way: the cellar gang's guards go for their weapons")));
        Menus.menu(p, "The cellar gang's gate", lines, b, null);
    }

    /** "Talk your way in": Rhetorics {@value #TALK_NEED} lets him in for the day; failed, they will not hear more today. */
    String talk(Player p, Character c) {
        int day = c.day();
        if (Integer.valueOf(day).equals(talkFailed.get(p.getUniqueId()))) return "! they will not hear more from you today";
        if (talks(c.skill("Rhetorics"))) {
            letIn.put(p.getUniqueId(), day);
            return "Your Rhetorics " + Math.round(c.skill("Rhetorics")) + " (" + TALK_NEED + " needed): they shrug and step aside. You are let in for the day.";
        }
        talkFailed.put(p.getUniqueId(), day);
        return "! your Rhetorics " + Math.round(c.skill("Rhetorics")) + " (" + TALK_NEED + " needed): they laugh you off. Pay the toll, or turn back.";
    }

    /** "Pay the toll": {@value #TOLL} portions of food from what he carries; he is let in for the day. */
    String pay(Player p, Character c) {
        List<String> food = new ArrayList<>();
        for (ItemStack it : p.getInventory().getContents()) {
            String id = it == null ? null : Items.id(it);
            String[] th = id == null ? null : Items.thing(id);
            if (th != null && th[0].equals("Food")) for (int k = 0; k < it.getAmount(); k++) food.add(id);
        }
        if (food.size() < TOLL) return "! the toll is " + TOLL + " portions of food: you carry " + food.size();
        for (int k = 0; k < TOLL; k++) Items.take(p, food.get(k));
        letIn.put(p.getUniqueId(), c.day());
        return "You hand over " + TOLL + " portions of food. They step aside: you are let in for the day.";
    }

    /** A fight with a gate's guards where the party stands; a feud with the gang from now on. */
    void fight(Player p, Spot g, Arena.Mode mode, String why) {
        List<Player> party = new ArrayList<>();
        for (Player q : Travel.party(p)) if (q.getWorld().equals(p.getWorld()) && !party.contains(q)) party.add(q);
        Location from = new Location(p.getWorld(), g.x() + 0.5, g.y(), g.z() + 0.5);
        String r = Arena.fightHere(pl, party, List.of(new Arena.Group(kind(), Math.max(1, g.guards()), false)), mode, pl.rnd.nextLong(), () -> { },
                from, "the cellar gang's gate under Jihlava");
        if (r.startsWith("!")) { say(p, r); return; }
        Travel.feuds.add(KEY);
        say(p, why + ".");
        tellGm("gang: a fight at the cellar gang's gate " + g.x() + " " + g.y() + " " + g.z() + " with " + p.getName() + "; a feud with the gang");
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
