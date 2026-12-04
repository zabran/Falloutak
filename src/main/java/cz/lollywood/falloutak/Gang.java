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
 * `01b` §3: ~200, Prague's refugees who held out in the old town's cellars, holding the hospital's fusion unit, fixed and unreliable;
 * the world map's kind {@value #KEY}, people who talk before they fight). Their quarters in the ruin (`09b` §4,
 * `_tools/mc_underground.py`): the passages into them walled with rubble but at their GATES, each kept by its guards; their people
 * among the beds. How they work (Marek 12-04 (11): *"they will want to know what they can use them for"*; *"Most of these
 * things I will have to handle as GM in game"*):
 * <ul>
 *   <li><b>at a gate</b> (a stranger walks up to it, not the GM, not in a fight): the guards stop him and ask what he is good for, a page
 *   with a button each: <b>talk your way in</b> (Rhetorics {@value #TALK_NEED}, a check, never a roll; failed, they will not hear more
 *   today), <b>offer them food</b> ({@value #FOOD} portions) or <b>medicine</b> ({@value #MEDICINE}: what they lack), <b>ask what they
 *   need</b> (their errands, {@link Quests#errands}), <b>turn back</b>, or <b>force your way</b> (a fight with the gate's guards where
 *   you stand, {@link Arena#fightHere}, and a feud) [the numbers mine, EXAMPLE];</li>
 *   <li><b>let in</b> for the game day; <b>trusted</b> (one of their errands done, or the GM's word): their gates open to him;
 *   <b>a feud</b> (forced, or struck in a talk on the world map: {@link Travel#feuds}): the guards fall on him at sight;</li>
 *   <li><b>their figures</b> (the guards at the gates, the people by the beds) stand there while a player is within {@value #NEAR}
 *   blocks, in the kind's look (its trim and skins), never saved.</li>
 * </ul>
 * What they want of the players and where it may lead is the GM's (his notes; the errands' texts in the private {@code quests.json}).
 */
final class Gang {
    /** The world map's kind of the gang (its statblock: the raider's, its look: the kind's). */
    static final String KEY = "raiders:cellar";
    /** Rhetorics that talks the guards round [mine, EXAMPLE]; the food and the medicine (items) that buy a day in. */
    static final int TALK_NEED = 60, FOOD = 2, MEDICINE = 1;
    /** The state's file in the plugin's folder: who they trust. */
    static final String STATE = "gang-state.json";
    /** Who they trust (a player's UUID → his name): their gates open to him. */
    static final Map<String, String> friends = new java.util.LinkedHashMap<>();
    static Path stateFile;
    /** A gate's reach, blocks; its level (± blocks). */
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

    /** Who they trust, from {@value #STATE} (absent or broken: nobody). */
    static void loadState(Path folder) {
        stateFile = folder.resolve(STATE);
        friends.clear();
        try {
            String t = Store.readText(stateFile);
            if (t == null) return;
            JsonObject o = JsonParser.parseString(t).getAsJsonObject();
            if (o.has("friends")) for (var e : o.getAsJsonObject("friends").entrySet()) friends.put(e.getKey(), e.getValue().getAsString());
        } catch (Exception e) { friends.clear(); }
    }

    static void saveState() {
        if (stateFile == null) return;
        JsonObject o = new JsonObject(), f = new JsonObject();
        for (var e : friends.entrySet()) f.addProperty(e.getKey(), e.getValue());
        o.add("friends", f);
        Store.save(stateFile, o);
    }

    /** They trust him from now on (an errand of theirs done, or the GM's word). */
    static void trust(String uuid, String name, String why) {
        if (friends.put(uuid, name) == null) tellGm("gang: the cellar gang trusts " + name + " (" + why + ")");
        saveState();
    }

    static void distrust(String uuid) {
        String n = friends.remove(uuid);
        if (n != null) tellGm("gang: the cellar gang no longer trusts " + n);
        saveState();
    }

    static boolean trusted(UUID u) { return friends.containsKey(u.toString()); }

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

    /** What the gate does: a feud, they attack; trusted or let in today, he passes; else they stop him. */
    static Meet meet(boolean feud, boolean trusted, Integer letInDay, int day) {
        if (feud) return Meet.ATTACK;
        return trusted || letInDay != null && letInDay == day ? Meet.PASS : Meet.BAR;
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
            Meet m = meet(Travel.feuds.contains(KEY), trusted(p.getUniqueId()), letIn.get(p.getUniqueId()), c.day());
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

    /** The gate's page: they want to know who he is and what he is good for; a button for each answer. */
    void page(Player p, Character c, Spot g) {
        List<Component> lines = new ArrayList<>();
        lines.add(line(g.guards() + " of the cellar gang step into the passage: \"Who are you, and what are you good for?\"", NamedTextColor.GOLD));
        lines.add(line("Thin, wary people with Prague's speech; about 200 of them hold Jihlava's cellars and the hospital's power. Their gates are "
                + "guarded, the other ways walled with rubble.", NamedTextColor.GRAY));
        List<Ui.Btn> b = new ArrayList<>();
        int day = c.day();
        if (!Integer.valueOf(day).equals(talkFailed.get(p.getUniqueId())))
            b.add(btn("Talk your way in", "your Rhetorics " + Math.round(c.skill("Rhetorics")) + " against " + TALK_NEED + " (a check, no roll); failed, "
                    + "not again today", x -> say(x, talk(x, pl.character(x)))));
        b.add(btn("Offer them food (" + FOOD + " portions)", "they are short of it: they let you in for the day", x -> say(x, offer(x, pl.character(x), "Food", FOOD))));
        b.add(btn("Offer them medicine (" + MEDICINE + ")", "any medicine: they lack it; they let you in for the day",
                x -> say(x, offer(x, pl.character(x), "Medicine", MEDICINE))));
        b.add(btn("Ask what they need", "what they would have you do for them", x -> needs(x, g)));
        b.add(btn("Turn back", "nothing happens", x -> say(x, "You turn back.")));
        b.add(btn("! Force your way", "a fight with the " + g.guards() + " guards where you stand, and a feud with the gang",
                x -> fight(x, g, Arena.Mode.PARLEY, "you force your way: the cellar gang's guards go for their weapons")));
        Menus.menu(p, "The cellar gang's gate", lines, b, null);
    }

    /** "Ask what they need": their errands no one has taken (the private quests' texts), each to take; else what they always lack. */
    void needs(Player p, Spot g) {
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        lines.add(line("\"Food. Medicine. And hands for what we cannot do ourselves.\"", NamedTextColor.GOLD));
        for (Quests.Def d : Quests.errands(KEY)) {
            lines.add(line(d.name + ": " + (d.stages.isEmpty() ? "" : d.stages.get(0).text), NamedTextColor.WHITE));
            b.add(btn("Take it: " + d.name, "it is yours till it is done or you give it up (the Actions menu)", x -> {
                Quests.Kept k = Quests.take(x, pl.character(x), d);
                say(x, "You take it: " + d.name + ". Its page is in the Actions menu.");
                Quests.page(pl, x, k);
            }));
        }
        if (b.isEmpty()) lines.add(line("Nothing more they will tell you now.", NamedTextColor.GRAY));
        b.add(btn("Back", "to the gate", x -> page(x, pl.character(x), g)));
        Menus.menu(p, "What the cellar gang needs", lines, b, x -> page(x, pl.character(x), g));
    }

    /** "Talk your way in": Rhetorics {@value #TALK_NEED} lets him in for the day; failed, they will not hear more today. */
    String talk(Player p, Character c) {
        int day = c.day();
        if (Integer.valueOf(day).equals(talkFailed.get(p.getUniqueId()))) return "! they will not hear more from you today";
        if (talks(c.skill("Rhetorics"))) {
            letIn.put(p.getUniqueId(), day);
            return "Your Rhetorics " + Math.round(c.skill("Rhetorics")) + " (" + TALK_NEED + " needed): they hear you out and step aside. You are let in for the day.";
        }
        talkFailed.put(p.getUniqueId(), day);
        return "! your Rhetorics " + Math.round(c.skill("Rhetorics")) + " (" + TALK_NEED + " needed): they have heard enough. Offer them something, "
                + "or turn back.";
    }

    /** "Offer them food / medicine": {@code n} items of the type from what he carries; he is let in for the day. */
    String offer(Player p, Character c, String type, int n) {
        List<String> got = new ArrayList<>();
        for (ItemStack it : p.getInventory().getContents()) {
            String id = it == null ? null : Items.id(it);
            String[] th = id == null ? null : Items.thing(id);
            if (th != null && th[0].equals(type)) for (int k = 0; k < it.getAmount(); k++) got.add(id);
        }
        String what = type.equals("Food") ? (n == 1 ? "portion of food" : "portions of food") : "medicine";
        if (got.size() < n) return "! " + n + " " + what + " needed: you carry " + got.size();
        for (int k = 0; k < n; k++) Items.take(p, got.get(k));
        letIn.put(p.getUniqueId(), c.day());
        return "You hand over " + n + " " + what + ". They take it and step aside: you are let in for the day.";
    }

    /** The GM's page: who they trust, the feud, his word on each. */
    void gmPage(Player p) {
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        lines.add(line(gates.size() + " gates, " + people.size() + " of their people drawn" + (worlds.isEmpty() ? " (no underground.json: no gang)" : " in " + worlds),
                NamedTextColor.GRAY));
        boolean feud = Travel.feuds.contains(KEY);
        lines.add(line(feud ? "A FEUD: their guards fall on any player at sight." : "No feud.", feud ? NamedTextColor.RED : NamedTextColor.GREEN));
        lines.add(line("They trust: " + (friends.isEmpty() ? "nobody" : String.join(", ", friends.values())), NamedTextColor.WHITE));
        for (Player q : Bukkit.getOnlinePlayers())
            if (!trusted(q.getUniqueId())) b.add(btn("Trust " + q.getName(), "their gates open to him", x -> { trust(q.getUniqueId().toString(), q.getName(), "the GM"); gmPage(x); }));
        for (var e : new ArrayList<>(friends.entrySet()))
            b.add(btn("No longer trust " + e.getValue(), "a stranger at their gates again", x -> { distrust(e.getKey()); gmPage(x); }));
        b.add(btn(feud ? "End the feud" : "! Start a feud", feud ? "they stop them at the gates again" : "they fall on any player at sight", x -> {
            if (Travel.feuds.contains(KEY)) Travel.feuds.remove(KEY); else Travel.feuds.add(KEY);
            gmPage(x);
        }));
        Menus.menu(p, "The cellar gang (GM)", lines, b, Menus::gm);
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
