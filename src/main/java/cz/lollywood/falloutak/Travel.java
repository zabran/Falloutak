package cz.lollywood.falloutak;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.line;
import static cz.lollywood.falloutak.Menus.say;
import static cz.lollywood.falloutak.Menus.tellGm;

/**
 * Part 9, WORLD-MAP TRAVEL with the encounter roll (`09` §3.2-§3.3, `09d`; Marek 11-23: *"start with testing that simulation and then
 * continue with world-map travel with the encounter roll into the plugin."*). The party (the players within 50 blocks of the one who
 * sets out) stands on a sector of Arag's map ({@link WorldMap}) and walks to a place, sector by sector:
 * <ul>
 *   <li>the speed by the terrain, `09` §3.2 (RULED: 30 / 20 / 10 km in 8 hours on a road / in the open / in forest or ruins), raised as
 *   Fallout 1's Outdoorsman by the best Survival (+0 to +100 %), halved when anyone carries over his limit; at most 8 hours of marching a
 *   day unless they push on;</li>
 *   <li>game time passes for everyone in the party (part 4's survival runs: food, water, sleep), outside the base;</li>
 *   <li><b>a roll every 4 hours of travel</b> (`09` §3.3, RULED) on the sectors walked: any encounter = 1 − e^(−meetings), placed where it
 *   fell, of every type (round 1): a FIGHT, a TALK, a TRADE or a SIGHT;</li>
 *   <li><b>spotting = Fallout 2's</b> with Survival (RULED): d100 below the party's best (at most 95) less the check's difficulty, EACH
 *   GROUP ITS OWN (09d round 5, Marek 11-24: *"based on terrain, weather, daytime and other conditions, the difficulty should should go
 *   up +50. Also, the check should go counter to enemy stealth check, if the enemy is trying for stealth. Without stealth, it should
 *   instead check how much visible and audible the target is."*): the conditions ({@link #conditions}, at most +50) and the group's
 *   stealth or its visibility ({@link #targetTerm}) sees it in time; a hostile one seen can be GONE ROUND (only the Survival check's XP = ITS DIFFICULTY, at
 *   least 10: Marek 11-24, *"unlike in fallout, here it should be basic skill check XP, i.e. as much as was difficulty"*), TALKED TO ON
 *   THE BATTLE MAP (the people: one speaker, a bonus for the first sight, {@link Talks}, {@link Battle.Talk}) or AMBUSHED (09d round 2, Marek 11-23: *"would it be possible to give players the
 *   option to ambush them instead"*: on the battle map, the party acts first); one not seen is an ambush ON THE PARTY, they act
 *   first;</li>
 *   <li><b>every meeting of the window at once</b> (09d round 2: *"I think it would be possible to have more encounters at once at one
 *   battle map. And sight can be turned to hunt, if players want to."*): the count by Poisson on the window's hazard (at least one, at
 *   most {@link #AT_ONCE}), all of them one scene on one battle map ({@link Arena}, the terrain where they met); a SIGHT can be HUNTED
 *   (the animal runs unless it is the hostile kind).</li>
 * </ul>
 * The GM sees the area's table (who is there, by share and type), sets the season, puts the party at a place and clears bases.
 */
final class Travel {
    private Travel() {}

    static WorldMap map;
    static Path file;
    /** The party's sector (fractional), the season (0 winter .. 3 autumn; the start point is November [mine]). */
    static double pi = Double.NaN, pj = Double.NaN;
    static int season = 3;
    static double marched;
    static int marchDay = Integer.MIN_VALUE;
    /** One meeting of the scene: what, whether it was seen in time, whether the party hunts it (a sight). */
    static final class Met {
        final WorldMap.Encounter e;
        /** Seen in time to ambush or talk (the plain check); {@code glimpsed} = seen well enough only to go round (Survival +30, 09d round 6). */
        boolean seen, glimpsed;
        boolean hunt;
        /** Its spotting check's difficulty (the go-round pays it), and whether it was sneaking (09d round 5). */
        int difficulty;
        boolean sneaking;
        /** TODO 77: a Jóžin group of which one is not feral (it talks, {@link Talks#talks(Met)}). */
        boolean lucid;
        /** The 170th: the party passed as their own (no toll, no feud's fire). */
        boolean asOwn;
        /** 290: they set off an alarm round the camp: the party is awake ({@link Bivouac}). */
        boolean rung;
        /** TODO 52: what somebody slipped them adds to the next word, % (0 none). */
        /** The 200th ({@link Motors}): the vehicle they came with, "" none. */
        String motor = "";
        /** TODO 77 ({@link Minds}): the thinking robot with these traders. */
        Minds.Part mind = Minds.Part.NONE;
        /** The 232nd ({@link Joining}): one of them asked already; whom one meets among them. */
        boolean asked;
        long seed;
        /** The 242nd ({@link Tolls}): how many hours' work a head these want of the party, and what for; -1 not yet said. */
        double tollHours = -1;
        String tollWhy = "";
        Met(WorldMap.Encounter e, boolean seen) { this(e, seen, seen); }
        Met(WorldMap.Encounter e, boolean seen, boolean glimpsed) { this.e = e; this.seen = seen; this.glimpsed = seen || glimpsed; }
        boolean hostile() { return e.type().equals("fight"); }
    }

    /** A meeting as the walk met it (TODO 77: a Jóžin group has one not feral in {@link Talks#LUCID_SHARE} of them). */
    static Met met(WorldMap.Encounter e, boolean seen, boolean glimpsed, Random rnd) {
        Met m = new Met(e, seen, glimpsed);
        if (Talks.jozinKind(e.kind())) m.lucid = rnd.nextDouble() < Talks.LUCID_SHARE;
        return m;
    }

    /**
     * Going round needs less than an ambush (09d round 6, Marek 11-24: *"avoid on world map should be easier than ambush. So consider
     * +30% bonus to Survival for simple avoid as opposed to ambush."*): the same roll, the go-round's threshold Survival +30 (at most 95).
     */
    static final int AVOID_BONUS = 30;
    /** The party's noise beyond its size (a vehicle, a cart: none yet) [mine]. */
    static final int PARTY_LOUD = 0;
    /**
     * THE FEUDS (09d round 6, Marek 11-24: *"They only attack first if it is monster or an enemy already shoots them on sight."*): the
     * people the party struck first (an ambush, a blow in a talk) shoot it on sight; the rest ask a toll first ({@link #tollFirst}).
     */
    static final Set<String> feuds = new TreeSet<>();
    /** The kind the party is talking to on the battle map (a blow in the talk starts a feud with it). */
    static String talkKind = "";

    /** The scene that stopped the journey (every meeting of that window), the terrain where they met, and where they were going. */
    static final List<Met> scene = new ArrayList<>();
    /**
     * 05d §7c (*"Spike pit: outside a fight (dug ~30 min)"*, *"Deadfall: outside a fight"*): the pits and deadfalls the party dug while
     * the scene waited (an ambush seen in time, or a hunt): the trap, its digger and his skill of its kind then. Laid on the battle map on
     * the enemies' way ({@link Arena#layDug}); left behind when the party goes round or on.
     */
    record Dug(Data.TrapDef def, java.util.UUID setter, double skill) {}
    static final List<Dug> dug = new ArrayList<>();
    /** The digging's minutes [the pit's ~30 RULED with the table; the deadfall's 20 mine, EXAMPLE]. */
    static int digMinutes(String trap) { return trap.equals("Spike pit") ? 30 : 20; }

    /** His digging's minutes: a digger's speed (an effect's {@code dig_speed}, +1 = twice as fast: the CoS shop's 12-12) divides them. */
    static int digMinutes(String trap, Character c) {
        return (int) Math.round(digMinutes(trap) / (1 + Math.max(0, c == null ? 0 : c.other("dig_speed"))));
    }

    /** The spotting check's Survival: the party's best, each with his own bonus against an ambush ({@code ambush_survival}, 12-12). */
    static double scouting(List<Character> cs) {
        double b = 0;
        // TODO 59: a Scout sees a fifth farther; TODO 269: eyes that break camouflage see an ambush too
        for (Character c : cs) if (!c.dead) b = Math.max(b, c.skill("Survival") * (Feats.is(c, "Scout") ? 1.2 : 1) + c.other("ambush_survival") + Genes.spot(c));
        return b;
    }
    static String sceneTerrain = "field";
    /** The spotting check's difficulty where and when the scene met the party (the go-round's XP). */
    static int sceneDifficulty;
    static String dest = "";
    /** The most meetings one window puts into one scene; the battle map grows with them (09d round 3) [EXAMPLE, mine]. */
    static final int AT_ONCE = 8;
    static final List<Integer> cleared = new ArrayList<>();
    /** The weekly tick (`09d` §6, round 3: *"the weekly tick inside the plugin"*), its state file, and the game day it last ran to. */
    static Tick tick;
    static Path tickFile;
    static int tickDay = Integer.MIN_VALUE;
    static final double STEP_KM = 0.2, WINDOW_H = 4, MARCH_H = 8, PARTY_BLOCKS = 50;
    /** The day's weather on the world map (09d round 5): the simulated weather's ({@link Weather}, TODO 23), unless the GM set it. */
    static final String[] WEATHER = {"clear", "rain", "fog", "snow", "black rain"};
    static String weather = "clear";
    /** The air in °C set by the GM ({@code /travel air}), over the weather's; NaN = the weather's own ({@link Weather#air}). */
    static double air = Double.NaN;
    /** The party's fire burns where it stands, until it goes on (04 §2: +10 °C for who rests by it). */
    static boolean fire;
    /** On foot in the rain or the snow (TODO 75, RULED 11-30: *"normal rain just slows it by some coeficient and may cause wet feet"*) [the quarter EXAMPLE]. */
    static final double WET_MARCH = 0.75;
    /** The team's Wild Wasteland setting (02e, Marek: *"this is settings more for whole team."*): the GM's absurd options on (04d round
     *  8: a man's bitten groin can be cut away like a finger). */
    static boolean wildWasteland = false;
    static boolean weatherSet;
    /** The conditions' difficulty at most (Marek: *"the difficulty should should go up +50"*). */
    static final int CONDITIONS_MAX = 50;
    /**
     * `09-MAPS` §8 (RULED 11-21: *"a stock that runs out"*), TODO 94: the forager-hours each sector (its index i × w + j) has been
     * scavenged; its stock thins with them ({@link Forage#stock}).
     */
    static final java.util.Map<Integer, Double> searched = new java.util.TreeMap<>();
    /**
     * RULED 12-02 (7): *"the forage area should get deplated with excesive forage/hunting and slowly renew"*: the forager-hours each
     * sector's game ("hunt:idx") and plants ("gather:idx") have had, renewing day by day ({@link #renew}); the scavenging's
     * {@link #searched} never renews (*"Scavanging does not get renewed, they are finite."*).
     */
    static final java.util.Map<String, Double> foraged = new java.util.TreeMap<>();
    /** A day's renewal of the land foraged: ×0.93, a depletion halved in ~10 days [mine, EXAMPLE]. */
    static final double RENEW = 0.93;
    static int renewDay = Integer.MIN_VALUE;
    /** The last game day the party's clock was seen at (the crews' and the safe areas' calendar). */
    static int today = Integer.MIN_VALUE;
    /**
     * RULED 12-02 (7): *"it should be possible to clear the area to make sure nobody is attacked when working there"*: an area
     * cleared (its centre sector, the last day it holds) keeps anyone working within {@link #CLEAR_KM} of it from attack.
     */
    record Safe(int i, int j, int until) {}
    static final List<Safe> safe = new ArrayList<>();
    /** The area a clearing covers and how long it stays clear [mine, EXAMPLE]. */
    static final double CLEAR_KM = 1.5;
    static final int CLEAR_DAYS = 14;
    /** The lairs a clearing fight is against, where, and its fight (a win empties them). */
    static List<WorldMap.Src> clearing;
    static int[] clearingAt;
    static Battle.Fight clearFight;
    /**
     * TODO 77, the ravens (12-04 (9): *"it should be possible to remove their nests in the area"*): where the party took the nests down
     * (its sector, the last day no pair has moved in yet). How long until one does, and the work [mine, EXAMPLE].
     */
    record NestsGone(int i, int j, int until) {}
    static final List<NestsGone> nestsGone = new ArrayList<>();
    /** TODO 77: the draws of the Krtek's digging ({@link Burrow}), its own stream (the tick's stays as it was). */
    static final Random DIG = new Random();
    static final int NESTS_DAYS = 30, NESTS_HOURS = 2;

    // ------------------------------------------------------------------ state
    static void load(Path dataFolder) {
        file = dataFolder.resolve("travel.json");
        Vehicles.cleared.clear();
        Vehicles.sunk.clear();
        Overgrowth.clear();
        Tracks.clear();
        Rails.mended.clear();
        Rails.sent.clear();
        Calendar.origin = null;   // question 228: an older save has none yet ({@code Calendar.begin})
        Weather.seed = 0; weather = "clear"; weatherSet = fire = false; Places.road.clear();
        map = WorldMap.load(dataFolder.resolve("worldmap.json"));
        pi = pj = Double.NaN; season = 3; marched = 0; marchDay = Integer.MIN_VALUE; scene.clear(); dug.clear(); dest = ""; cleared.clear(); feuds.clear();
        searched.clear(); foraged.clear(); safe.clear(); nestsGone.clear(); renewDay = today = Integer.MIN_VALUE; clearing = null; clearFight = null;
        tickFile = dataFolder.resolve("worldmap-state.json");
        tick = map != null && map.tick != null ? Tick.load(map, tickFile, new Random()) : null;
        tickDay = Integer.MIN_VALUE;
        if (Files.isRegularFile(file)) {
            try {
                JsonObject o = JsonParser.parseString(Store.readText(file)).getAsJsonObject();
                // `09j`: a journey saved on another map's box (one saved before journeys kept theirs: the district's, as the tick's
                // `LEGACY_BOX`) is moved onto this one: the party, the sectors searched and foraged, the cleared areas, the nests
                int ow = o.has("w") ? o.get("w").getAsInt() : Tick.LEGACY_BOX[2];
                int di = map == null ? 0 : (o.has("by0") ? o.get("by0").getAsInt() : Tick.LEGACY_BOX[1]) - map.by0;
                int dj = map == null ? 0 : (o.has("bx0") ? o.get("bx0").getAsInt() : Tick.LEGACY_BOX[0]) - map.bx0;
                boolean moved = di != 0 || dj != 0;
                java.util.function.IntUnaryOperator at = k -> {   // an old sector index on this map (-1 off it)
                    if (!moved) return k;
                    int i = k / ow + di, j = k % ow + dj;
                    return map.inside(i, j) ? i * map.w + j : -1;
                };
                pi = o.get("i").getAsDouble() + di; pj = o.get("j").getAsDouble() + dj; season = o.get("season").getAsInt();
                if (moved && !map.inside((int) Math.floor(pi), (int) Math.floor(pj))) pi = pj = Double.NaN;   // off this map: the start
                marched = o.get("marched").getAsDouble(); marchDay = o.get("marchDay").getAsInt();
                if (o.has("cleared")) o.getAsJsonArray("cleared").forEach(e -> cleared.add(e.getAsInt()));
                if (o.has("feuds")) o.getAsJsonArray("feuds").forEach(e -> feuds.add(e.getAsString()));
                if (o.has("tickDay")) tickDay = o.get("tickDay").getAsInt();
                air = o.has("air") ? o.get("air").getAsDouble() : Double.NaN;
                Weather.seed = o.has("weatherSeed") ? o.get("weatherSeed").getAsLong() : 0;
                if (o.has("weather")) { weather = o.get("weather").getAsString(); weatherSet = true; }
                fire = o.has("fire") && o.get("fire").getAsBoolean();
                if (o.has("rails")) for (var e : o.getAsJsonObject("rails").entrySet()) Rails.mended.put(e.getKey(), e.getValue().getAsDouble());
                if (o.has("freight")) for (var e : o.getAsJsonObject("freight").entrySet()) Rails.sent.put(e.getKey(), new Gson().fromJson(e.getValue(), double[].class));
                if (o.has("sunk")) o.getAsJsonArray("sunk").forEach(e -> { int k = at.applyAsInt(e.getAsInt()); if (k >= 0) Vehicles.sunk.add(k); });   // TODO 77
                if (o.has("dams")) { Overgrowth.dams = new java.util.TreeSet<>(); o.getAsJsonArray("dams").forEach(e -> { int k = at.applyAsInt(e.getAsInt()); if (k >= 0) Overgrowth.dams.add(k); }); }   // TODO 77
                if (o.has("dry")) o.getAsJsonArray("dry").forEach(e -> { int k = at.applyAsInt(e.getAsInt()); if (k >= 0) Lodge.dry.add(k); });   // TODO 77
                if (o.has("wildWeek")) Overgrowth.week = o.get("wildWeek").getAsInt();
                if (o.has("beetles")) o.getAsJsonArray("beetles").forEach(e -> { com.google.gson.JsonArray a = e.getAsJsonArray(); int k = at.applyAsInt(a.get(0).getAsInt()); if (k >= 0) Overgrowth.nests.add(new Overgrowth.Nest(k / map.w, k % map.w, a.get(1).getAsInt(), a.get(2).getAsInt())); });
                if (o.has("roads")) o.getAsJsonArray("roads").forEach(e -> { int k = at.applyAsInt(e.getAsInt()); if (k >= 0) Vehicles.cleared.add(k); });
                Calendar.origin = o.has("calendar") ? Long.valueOf(o.get("calendar").getAsLong()) : null;
                wildWasteland = o.has("wild_wasteland") && o.get("wild_wasteland").getAsBoolean();
                Tracks.load(o, di, dj);   // the 231st
                if (o.has("searched")) for (var e : o.getAsJsonObject("searched").entrySet()) {
                    int k = at.applyAsInt(Integer.parseInt(e.getKey()));
                    if (k >= 0) searched.put(k, e.getValue().getAsDouble());
                }
                if (o.has("foraged")) for (var e : o.getAsJsonObject("foraged").entrySet()) {   // "hunt:<sector>", "gather:<sector>"
                    int c = e.getKey().lastIndexOf(':');
                    int k = at.applyAsInt(Integer.parseInt(e.getKey().substring(c + 1)));
                    if (k >= 0) foraged.put(e.getKey().substring(0, c + 1) + k, e.getValue().getAsDouble());
                }
                if (o.has("renewDay")) renewDay = o.get("renewDay").getAsInt();
                if (o.has("today")) today = o.get("today").getAsInt();
                if (o.has("safe")) o.getAsJsonArray("safe").forEach(e -> {
                    var a = e.getAsJsonArray();
                    Safe s = new Safe(a.get(0).getAsInt() + di, a.get(1).getAsInt() + dj, a.get(2).getAsInt());
                    if (!moved || map.inside(s.i(), s.j())) safe.add(s);
                });
                if (o.has("road")) o.getAsJsonArray("road").forEach(e -> Places.road.add(java.util.UUID.fromString(e.getAsString())));
                if (o.has("nests")) o.getAsJsonArray("nests").forEach(e -> {
                    var a = e.getAsJsonArray();
                    NestsGone n = new NestsGone(a.get(0).getAsInt() + di, a.get(1).getAsInt() + dj, a.get(2).getAsInt());
                    if (!moved || map.inside(n.i(), n.j())) nestsGone.add(n);
                });
            } catch (IOException | RuntimeException e) { /* a broken file: start again at the start */ }
        }
        applyCleared();
        Quests.wild(map);   // TODO 94: what the hidden quests let loose
        start();
    }

    static void use(WorldMap m) {
        map = m; pi = pj = Double.NaN; season = 3; marched = 0; marchDay = Integer.MIN_VALUE; scene.clear(); dug.clear(); cleared.clear(); feuds.clear();
        searched.clear(); foraged.clear(); safe.clear(); nestsGone.clear(); renewDay = today = Integer.MIN_VALUE; clearing = null; clearFight = null;
        tick = m != null && m.tick != null ? new Tick(m, new Random(1)) : null; tickFile = null; tickDay = Integer.MIN_VALUE;
        Tracks.clear();
        start();
    }

    /** The party starts at Jihlava (the shelter's town), else the map's first place. */
    static void start() {
        if (map == null || !Double.isNaN(pi)) return;
        WorldMap.Place p = Crews.home();
        if (p != null) { pi = p.i() + 0.5; pj = p.j() + 0.5; }
    }

    /** Puts the party at a place (the GM's, and the tests'). */
    static boolean here(String name) {
        WorldMap.Place q = map == null ? null : map.place(name);
        if (q == null) return false;
        pi = q.i() + 0.5; pj = q.j() + 0.5; scene.clear(); dug.clear(); fire = false; save();
        MapView.moved();
        return true;
    }

    static void applyCleared() {
        if (map == null || tick != null) return;   // with the tick, the state file holds the bases as they are
        for (int k : cleared) if (k >= 0 && k < map.bases.size()) map.bases.get(k).cleared = true;
    }

    static void save() {
        if (file == null) return;
        JsonObject o = new JsonObject();
        if (map != null) { o.addProperty("bx0", map.bx0); o.addProperty("by0", map.by0); o.addProperty("w", map.w); }   // `09j`: its box
        o.addProperty("i", pi); o.addProperty("j", pj); o.addProperty("season", season); o.addProperty("marched", marched);
        o.addProperty("marchDay", marchDay);
        if (!Double.isNaN(air)) o.addProperty("air", air);
        if (Weather.seed != 0) o.addProperty("weatherSeed", Weather.seed);
        if (weatherSet) o.addProperty("weather", weather);   // the GM's word holds over a restart too
        com.google.gson.JsonArray ro = new com.google.gson.JsonArray();   // TODO 74: who is on the road, over the map
        for (java.util.UUID u : Places.road) ro.add(u.toString());
        o.add("road", ro);
        if (fire) o.addProperty("fire", true);
        if (Calendar.on()) o.addProperty("calendar", Calendar.origin);
        if (!Rails.mended.isEmpty()) o.add("rails", new Gson().toJsonTree(Rails.mended));
        if (!Rails.sent.isEmpty()) o.add("freight", new Gson().toJsonTree(Rails.sent));
        if (!Vehicles.sunk.isEmpty()) o.add("sunk", new Gson().toJsonTree(Vehicles.sunk));   // TODO 77: the Krtek's holes
        if (Overgrowth.dams != null && map != null) {   // TODO 77: the beavers' dams, the beetles' nests
            o.add("dams", new Gson().toJsonTree(Overgrowth.dams));
            if (!Lodge.dry.isEmpty()) o.add("dry", new Gson().toJsonTree(Lodge.dry));
            o.addProperty("wildWeek", Overgrowth.week);
            com.google.gson.JsonArray ba = new com.google.gson.JsonArray();
            for (Overgrowth.Nest x : Overgrowth.nests) { com.google.gson.JsonArray a = new com.google.gson.JsonArray(); a.add(x.i() * map.w + x.j()); a.add(x.since()); a.add(x.burnt()); ba.add(a); }
            o.add("beetles", ba);
        }
        if (!Vehicles.cleared.isEmpty()) o.add("roads", new Gson().toJsonTree(Vehicles.cleared));   // TODO 82: the stretches somebody cleared
        if (wildWasteland) o.addProperty("wild_wasteland", true);
        Tracks.save(o);   // the 231st
        o.addProperty("tickDay", tickDay);
        o.add("cleared", new Gson().toJsonTree(cleared));
        o.add("feuds", new Gson().toJsonTree(feuds));
        JsonObject s = new JsonObject();
        for (var e : searched.entrySet()) s.addProperty(String.valueOf(e.getKey()), e.getValue());
        o.add("searched", s);
        JsonObject fo = new JsonObject();
        for (var e : foraged.entrySet()) fo.addProperty(e.getKey(), e.getValue());
        o.add("foraged", fo);
        o.addProperty("renewDay", renewDay);
        o.addProperty("today", today);
        com.google.gson.JsonArray sa = new com.google.gson.JsonArray();
        for (Safe x : safe) { com.google.gson.JsonArray a = new com.google.gson.JsonArray(); a.add(x.i()); a.add(x.j()); a.add(x.until()); sa.add(a); }
        o.add("safe", sa);
        com.google.gson.JsonArray na = new com.google.gson.JsonArray();   // TODO 77: the ravens' nests taken down
        for (NestsGone x : nestsGone) { com.google.gson.JsonArray a = new com.google.gson.JsonArray(); a.add(x.i()); a.add(x.j()); a.add(x.until()); na.add(a); }
        o.add("nests", na);
        Store.save(file, o);   // the next save tries again if the disk refused
    }

    // ------------------------------------------------------------------ the party
    static List<Player> party(Player p) {
        List<Player> l = new ArrayList<>();
        l.add(p);
        for (Entity e : p.getNearbyEntities(PARTY_BLOCKS, PARTY_BLOCKS, PARTY_BLOCKS)) if (e instanceof Player q) l.add(q);
        if (Places.road.contains(p.getUniqueId()))   // TODO 74: on the road one party, however far they fly apart over the map
            for (java.util.UUID u : Places.road) { Player q = org.bukkit.Bukkit.getPlayer(u); if (q != null && !l.contains(q)) l.add(q); }
        if (!Raids.st.taken.isEmpty() && Menus.pl != null) l.removeIf(q -> Held.of(Menus.pl, q) != Held.of(Menus.pl, p));   // 292: who is held is with those held with him
        return l;
    }

    static double best(List<Character> cs, String skill) {
        double b = 0;
        for (Character c : cs) if (!c.dead) b = Math.max(b, c.skill(skill));
        return b;
    }

    /** The speed factor: Fallout 1's Outdoorsman by the best Survival (+0 to +100 %), at the pace of the slowest of them ({@link #slowest}: his legs, his load). */
    static double speedFactor(List<Character> cs) { return speedFactor(cs, 0); }

    /** The same with a cart, a vehicle or packs that take {@code loadKg} of what is too much for them (TODO 82). */
    static double speedFactor(List<Character> cs, double loadKg) {
        double f = 1 + Math.min(100, Math.max(0, best(cs, "Survival"))) / 100, slow = slowest(cs, loadKg).f();
        return f * slow * Feats.pace(cs);   // TODO 59: Pathfinder
    }

    /** TODO 75: a man on another's back, or on a litter: whoever bears him is over his own limit, so half the pace, as with any such load. */
    static final double CARRIED = Rules.LADEN;

    /** The slowest member's share of a whole man's pace, and who he is ("" nobody). */
    record Pace(double f, String why) {}

    /** What he makes on his own feet: a broken or missing leg half, both a quarter (as his steps in a fight, {@link Rules#LEGS_AP}); dying or senseless, none. */
    static double feet(Character c) {
        if (c.dead) return 1;
        if (c.hp <= 0 || c.unconscious() || c.inArrest()) return 0;
        int n = Math.min(2, Math.max(c.brokenLegs, c.missingLegs()));
        if (c.other("crutch") > 0) n = Math.max(0, n - 1);   // 04e (the 274th): a crutch, one broken leg fewer on the road
        return n <= 0 ? 1 : 1 / Rules.LEGS_AP[n];
    }

    /**
     * THE SLOWEST SETS THE PACE (TODO 75, RULED 11-21 and 11-30): a lame one hobbles, one who cannot walk (or only crawls) is carried by a sound one,
     * a bearer each; what the beasts, the robots or the vehicle can still take ({@code loadKg} less the party's own overload) carries him for nothing. And
     * who carries the most sets it too ({@link #laden}).
     */
    static Pace slowest(List<Character> cs, double loadKg) {
        List<Character> lame = new ArrayList<>(cs.stream().filter(c -> feet(c) < 1).toList());
        lame.sort(java.util.Comparator.comparingDouble(Travel::feet));
        long sound = cs.stream().filter(c -> !c.dead && feet(c) >= 1).count();
        double spare = loadKg - Vehicles.over(cs), f = 1;
        String why = "";
        List<Character> walk = new ArrayList<>(cs);
        double goods = loadKg;
        for (Character c : lame) {
            double kg = Rules.BODY_KG + c.carriedKg, own = feet(c);
            if (spare >= kg) { spare -= kg; goods -= kg; walk.remove(c); continue; }
            boolean borne = own < CARRIED && sound > 0;
            if (borne) { sound--; own = CARRIED; }
            if (own < f) { f = own; why = c.name + (borne ? " is carried" : own <= 0 ? " cannot walk, and nobody can carry " + (c.female ? "her" : "him") : " walks on a bad leg"); }
        }
        Pace load = laden(walk, goods);
        return load.f() < f ? load : new Pace(f, why);
    }

    /**
     * THE LOAD SETS THE PACE (287, the 270th; {@link Rules#loadPace}): the best pace at which all of them can go when the cart, the beasts and the robots take
     * {@code goods} kg off whoever has too much for it; and who has the most.
     */
    static Pace laden(List<Character> cs, double goods) {
        if (fits(cs, goods, 1)) return new Pace(1, "");
        Character most = null;
        double least = 2;
        for (Character c : cs) if (!c.dead) { double p = Rules.loadPace(c.carriedKg, c.capacityKg(), c.hasPerk("Strong Back")); if (p < least) { least = p; most = c; } }
        String kg = most.name + " carries " + Math.round(most.carriedKg) + " kg";
        if (!fits(cs, goods, Rules.LADEN)) return new Pace(0, kg + ", more than twice the limit of " + Math.round(most.capacityKg()) + ": nobody marches under that");
        double lo = Rules.LADEN, hi = 1;
        for (int k = 0; k < 30; k++) { double m = (lo + hi) / 2; if (fits(cs, goods, m)) lo = m; else hi = m; }
        return new Pace(lo, kg + (most.loadTier() > 0 ? ", over the limit of " + Math.round(most.capacityKg()) : ", more than the " + Math.round(Rules.marchKg(most.capacityKg())) + " of a whole day's march"));
    }

    /** At this pace, is what each has too much no more than {@code goods} kg together. */
    private static boolean fits(List<Character> cs, double goods, double pace) {
        double kg = 0;
        for (Character c : cs) if (!c.dead) kg += Math.max(0, c.carriedKg - Rules.loadAt(pace, c.capacityKg(), c.hasPerk("Strong Back")));
        return kg <= Math.max(0, goods) + 1e-9;
    }

    /**
     * The spotting check's difficulty in % points (09d round 4: the go-round pays it as its XP, at least 10): night −20, forest or a ruined
     * town −20 (Fallout 2's tile modifier) [the numbers mine, EXAMPLE].
     */
    static int spotDifficulty(String terrain, boolean day) { return conditions(terrain, day ? 12 : 0, "clear"); }

    /** The light: day 0, dusk and dawn (an hour each side) 10, night 20 [mine, EXAMPLE]. */
    static int light(double hour) {
        double h = ((hour % 24) + 24) % 24;
        if (h >= 6 && h < 18) return 0;
        return (h >= 5 && h < 6) || (h >= 18 && h < 19) ? 10 : 20;
    }

    /** The weather: rain 10, snow 15, the black rain 15, fog 20 [mine, EXAMPLE]. */
    static int weatherTerm(String w) {
        return switch (w) { case "rain" -> 10; case "snow", "black rain" -> 15; case "fog" -> 20; default -> 0; };
    }

    /**
     * THE CONDITIONS of a spotting check (09d round 5): the light, the ground (forest or a ruined town 20, Fallout 2's tile modifier) and
     * the weather, AT MOST {@link #CONDITIONS_MAX} [the terms mine, EXAMPLE].
     */
    static int conditions(String terrain, double hour, String weather) {
        int t = terrain.equals("forest") || terrain.equals("town") ? 20 : 0;
        return Math.min(CONDITIONS_MAX, light(hour) + t + weatherTerm(weather));
    }

    /**
     * The group's own term (09d round 5): SNEAKING, their stealth check against the scout = THE WORST SNEAK IN THE GROUP, IN FULL
     * ({@link #worstSneak}; Marek 11-24: *"it should be full of the worst sneak in group"*); NOT sneaking, how visible and audible they
     * are: -5 a head over four (at most -30) and the kind's noise (a caravan's carts, a herd) [mine, EXAMPLE].
     */
    static int targetTerm(WorldMap.Kind k, int count, boolean sneaking) {
        if (sneaking) return worstSneak(k.sneak(), count);
        return -Math.min(30, 5 * Math.max(0, count - 4)) - k.loud();
    }

    /**
     * The party's own term against the enemy's senses (09d round 6, *"Should a party's own size and noise make it easier to spot?" - yes,
     * definitely*): −5 a head over four (at most −30) and its noise [mine, EXAMPLE].
     */
    static int partyTerm(int size) { return partyTerm(size, PARTY_LOUD); }

    /** The same with its vehicle's noise (TODO 82). */
    static int partyTerm(int size, int loud) { return -Math.min(30, 5 * Math.max(0, size - 4)) - loud; }
    /** What the party rides or walks beside on this journey, null on foot. */
    static Vehicles.Ride ride;

    /** THE TOLL FIRST (09d round 6): people never attack first unless the party struck them first; their fight is their peaceful meeting. */
    static WorldMap.Encounter tollFirst(WorldMap.Encounter e) {
        if (e == null || !e.type().equals("fight") || !e.kind().people() || feuds.contains(e.kind().key())) return e;
        return new WorldMap.Encounter(e.kind(), e.kind().peace(), e.count());
    }

    /** The clumsiest of a group: the kind's Sneak less 3 a head beyond the first, at most 15 less [mine, EXAMPLE]. */
    static int worstSneak(int sneak, int count) { return Math.max(0, sneak - Math.min(15, 3 * Math.max(0, count - 1))); }

    /** The day's weather where the party stands, by its own day, unless the GM set it (without a calendar it stays as it is). */
    static void dayWeather(Character lead) {
        if (!weatherSet && Weather.on()) weather = Weather.kind(epoch(lead), Weather.here());
    }

    /** The day of the world's weather his own clock stands in. */
    static long epoch(Character c) { return c.dated.epoch(c.day()); }

    /** The day's weather at a sector, for the crews and the caravans (the GM's word over it). */
    static String sky(int i, int j) { return weatherSet || !Weather.on() ? weather : Weather.kind(Weather.today(), Weather.offset(map, i + 0.5, j + 0.5)); }

    /** TODO 75 (RULED 11-30: *"travel during black rain is not possible at all, unless you are a ghoul, the travelers get into cover and wait till it stops."*): why this party stays under cover today; "" = it may go. */
    static String cover(List<Character> cs) {
        if (!weather.equals("black rain")) return "";
        for (Character c : cs) if (!c.dead && !c.isGhoul())
            return "! the black rain is falling: only a ghoul goes out in it. You take cover until it stops" + (weatherSet ? "." : " (not before midnight).");
        return "";
    }

    /** The rads an hour of those out in the black rain ({@link Weather#sootRads}). */
    static double soot(Character c) { return !weather.equals("black rain") ? 0 : Weather.on() ? Weather.sootRads(epoch(c)) : 0; }

    /** The party lights its fire: an hour for the wood, for all of it; it burns until they go on. */
    static String light(FalloutakPlugin pl, Player p, Random rnd) {
        if (map == null || Double.isNaN(pi)) return "! no world map is loaded";
        if (fire) return "! your fire is burning";
        if (!scene.isEmpty()) return "! an encounter waits (" + sceneShort() + ")";
        List<Player> ps = party(p);
        List<Character> cs = new ArrayList<>();
        for (Player q : ps) cs.add(pl.character(q));
        Character lead = pl.character(p);
        Walk wk = stay(1, lead.hourOfDay(), geiger(pl, ps), rnd);
        List<String> news = new ArrayList<>();
        for (Character c : cs) { c.outside = true; String r = Hud.pass(c, wk.hours() * 60); if (r != null) news.add(c.name + ": " + r); }
        dayWeather(lead);
        StringBuilder out = new StringBuilder();
        if (!wk.encs().isEmpty()) { out.append("You gather wood, and something comes: "); meet(wk.encs(), cs, lead, rnd, out); }
        else {
            fire = true;
            out.append("An hour for the wood, and the fire burns: up to ").append(Math.round(Weather.FIRE_C)).append(" °C warmer for all who rest by it, and dry feet, until you go on.");
        }
        if (!news.isEmpty()) out.append("\n").append(String.join("\n", news));
        save();
        for (Player q : ps) if (q != p) say(q, out.toString());
        return out.toString();
    }

    static int[] cell(double i, double j) { return new int[]{(int) Math.floor(i), (int) Math.floor(j)}; }

    static String where() {
        if (map == null || Double.isNaN(pi)) return "nowhere on the map";
        WorldMap.Place n = map.nearest(pi, pj);
        int[] c = cell(pi, pj);
        double d = map.km(pi, pj, n.i() + 0.5, n.j() + 0.5);
        return (d < 0.5 ? "at " + n.name() : String.format(Locale.ROOT, "%.1f km from %s", d, n.name())) + " (" + map.terrainAt(c[0], c[1]) + ")";
    }

    // ------------------------------------------------------------------ the journey
    /** The result of a walk: where it stopped, the hours, the encounter if one came, and why it stopped. */
    /** A walk or a stay: where it ended, its hours and km, what it met, and the rads its people took on the hot places (77th). */
    record Walk(double i, double j, double hours, double km, WorldMap.Encounter enc, String why, List<WorldMap.Encounter> encs, double rads) {
        Walk(double i, double j, double hours, double km, WorldMap.Encounter enc, String why, List<WorldMap.Encounter> encs) { this(i, j, hours, km, enc, why, encs, 0); }
        Walk(double i, double j, double hours, double km, WorldMap.Encounter enc, String why) { this(i, j, hours, km, enc, why, enc == null ? List.of() : List.of(enc), 0); }
    }

    /** Going round a hot patch seen on the Geiger counter (77th): that sector's time × this [mine, EXAMPLE]; heavy ground has no way round. */
    static final double SPOT_DETOUR = 1.5;
    /** The hours the last walk spent going round hot patches. */
    static double lastDetourH;

    /** 77th: the party sees the hot places when one of it carries a Geiger counter (his own, or built in: the Stalker's, 12-12). */
    static boolean geiger(FalloutakPlugin pl, List<Player> ps) {
        for (Player q : ps) {
            if (Items.carried(q).containsKey("gear:Geiger counter")) return true;
            Character c = pl.character(q);
            if (c != null && c.builtInGear().contains("gear:Geiger counter")) return true;
        }
        return false;
    }

    /** The rads an hour where the party stands (77th): its hot patch's, none when its counter shows the patch and it stands clear. */
    static double hereRads(boolean geiger) {
        if (map == null || Double.isNaN(pi)) return 0;
        int[] c = cell(pi, pj);
        double r = map.spotRads(c[0], c[1], years());
        return r >= 1 && !(geiger && map.groundAt(c[0], c[1]) < 3) ? r : 0;
    }

    /** How many met in a window that met someone: Poisson on its hazard, at least one, at most {@link #AT_ONCE}. */
    static int meetings(double hazard, Random rnd) {
        double p0 = Math.exp(-hazard), u = p0 + rnd.nextDouble() * (1 - p0), pk = p0, cum = p0;
        int k = 0;
        while (cum < u && k < AT_ONCE) { k++; pk *= hazard / k; cum += pk; }
        return Math.max(1, Math.min(AT_ONCE, k));
    }

    /** The window's meetings from one table, the same kind and type as one bigger group. */
    static List<WorldMap.Encounter> drawAll(List<WorldMap.Row> rows, int n, Random rnd) {
        List<WorldMap.Encounter> l = new ArrayList<>();
        for (int k = 0; k < n; k++) {
            WorldMap.Encounter e = tollFirst(WorldMap.draw(rows, rnd));
            if (e == null) continue;
            boolean merged = false;
            for (int m = 0; m < l.size() && !merged; m++) {
                WorldMap.Encounter o = l.get(m);
                if (o.kind() == e.kind() && o.type().equals(e.type())) { l.set(m, new WorldMap.Encounter(o.kind(), o.type(), o.count() + e.count())); merged = true; }
            }
            if (!merged) l.add(e);
        }
        return l;
    }

    /**
     * Walks from (i, j) toward the sector (ti, tj): the steps of {@link #STEP_KM}, each its terrain's time; every 4 hours (and at the
     * end) the roll on the hazard of the sectors walked since the last roll; an encounter is placed where the hazard fell. Stops at the
     * destination, at an encounter, or at the day's march limit (unless {@code push}). {@code hour0} = the time of day at the start.
     */
    static Walk walk(double i, double j, double ti, double tj, double factor, double hour0, double marchedBefore, boolean push, Random rnd) {
        return walk(i, j, ti, tj, factor, hour0, marchedBefore, push, false, rnd);
    }

    /** The walk; {@code geiger}: its counter shows the hot patches, and it goes round them (77th), else it walks through and takes their rads. */
    static Walk walk(double i, double j, double ti, double tj, double factor, double hour0, double marchedBefore, boolean push, boolean geiger, Random rnd) {
        lastDetourH = 0;
        double dist = map.km(i, j, ti, tj);
        int n = Math.max(1, (int) Math.ceil(dist / STEP_KM));
        double stepKm = dist / n;
        String end = "arrived";
        for (int k = 0; k < n; k++) {   // `09j` I2: the sea on the way: the walk ends at the coast (no boats yet)
            int[] c = cell(i + (ti - i) * (k + 0.5) / n, j + (tj - j) * (k + 0.5) / n);
            if (!map.inside(c[0], c[1]) || !map.terrainAt(c[0], c[1]).equals("sea")) continue;
            if (k == 0) return new Walk(i, j, 0, 0, null, "the sea");
            ti = i + (ti - i) * k / n; tj = j + (tj - j) * k / n; n = k; end = "the sea";
            break;
        }
        double[][] at = new double[n][];
        double[] kms = new double[n];
        for (int k = 0; k < n; k++) { at[k] = new double[]{i + (ti - i) * (k + 0.5) / n, j + (tj - j) * (k + 0.5) / n}; kms[k] = stepKm; }
        return march(at, kms, ti, tj, end, factor, null, hour0, marchedBefore, push, geiger, rnd);
    }

    /**
     * TODO 82: the party rides or walks beside its vehicles ({@link Vehicles.Ride}): the way of the least time for them, along the roads
     * ({@link Vehicles#path}); the blocked stretches on it cleared once, their work shared; it stops when a tank is empty.
     */
    static Walk drive(Vehicles.Ride r, int people, double i, double j, double ti, double tj, double factor, double hour0, double marchedBefore, boolean push, boolean geiger, Random rnd) {
        lastDetourH = 0;
        if (r.rails()) return byRail(r, i, j, ti, tj, factor, hour0, marchedBefore, push, geiger, rnd);
        int[] a = cell(i, j), z = cell(ti, tj);
        double block = r.heavy() ? Vehicles.CLEAR_H / Math.max(1, Math.min(4, people)) : 0;
        java.util.function.ToDoubleFunction<int[]> kmh = c -> map.terrainAt(c[0], c[1]).equals("sea") ? 0 : r.kmh(Vehicles.ground(map, c[0], c[1]), map.speed.get(map.terrainAt(c[0], c[1])) * factor);
        List<int[]> way = Vehicles.path(map, a[0], a[1], z[0], z[1], kmh, Math.max(1, Math.max(r.kmh("road", 8), r.kmh("field", 8))), block);
        if (way.isEmpty()) {
            if (a[0] == z[0] && a[1] == z[1]) way = List.of(z);
            else return new Walk(i, j, 0, 0, null, "no way for it");
        }
        double[][] at = new double[way.size()][];
        double[] kms = new double[way.size()];
        double pi0 = i, pj0 = j;
        for (int k = 0; k < at.length; k++) {
            at[k] = k == at.length - 1 ? new double[]{ti, tj} : new double[]{way.get(k)[0] + 0.5, way.get(k)[1] + 0.5};
            kms[k] = map.km(pi0, pj0, at[k][0], at[k][1]);
            pi0 = at[k][0]; pj0 = at[k][1];
        }
        return march(at, kms, ti, tj, "arrived", factor, new Drive(r, block), hour0, marchedBefore, push, geiger, rnd);
    }

    /** By rail: from the town where the party stands to the other, section by section; "no rails" when no open line joins them. */
    private static Walk byRail(Vehicles.Ride r, double i, double j, double ti, double tj, double factor, double hour0, double marchedBefore, boolean push, boolean geiger, Random rnd) {
        WorldMap.Place a = map.nearest(i, j), z = map.nearest(ti, tj);
        List<Rails.Section> way = a == null || z == null || map.km(i, j, a.i() + 0.5, a.j() + 0.5) > Vehicles.NEAR_KM ? List.of() : Rails.way(a.name(), z.name());
        if (way.isEmpty()) return new Walk(i, j, 0, 0, null, "no rails");
        List<double[]> at = new ArrayList<>();
        List<Double> kms = new ArrayList<>();
        String from = a.name();
        for (Rails.Section s : way) {
            String to = s.a().equals(from) ? s.b() : s.a();
            WorldMap.Place p = map.place(from), q = map.place(to);
            int n = Math.max(1, (int) Math.ceil(s.km() / 0.5));
            for (int k = 1; k <= n; k++) { at.add(new double[]{p.i() + 0.5 + (q.i() - p.i()) * k / (double) n, p.j() + 0.5 + (q.j() - p.j()) * k / (double) n}); kms.add(s.km() / n); }
            from = to;
        }
        return march(at.toArray(new double[0][]), kms.stream().mapToDouble(x -> x).toArray(), ti, tj, "arrived", factor, new Drive(r, 0), hour0, marchedBefore, push, geiger, rnd);
    }

    /** A ride and the hours a blocked stretch costs it. */
    record Drive(Vehicles.Ride ride, double block) {}

    /** The march along these points, each its km; {@code dr} null on foot. */
    private static Walk march(double[][] at, double[] kms, double ti, double tj, String end, double factor, Drive dr, double hour0, double marchedBefore, boolean push, boolean geiger, Random rnd) {
        int n = at.length;
        Vehicles.Ride ride = dr == null ? null : dr.ride();
        double range = ride == null ? Double.MAX_VALUE : ride.range();
        Vehicles.lastCleared = 0;
        Vehicles.lastFilled = 0;
        Vehicles.lastDams = 0;
        double t = 0, window = 0, hazard = 0, km = 0, rads = 0;
        double[] radsTo = new double[n], kmTo = new double[n];   // the rads taken and the km gone up to each step (77th)
        List<double[]> steps = new ArrayList<>();          // per step since the last roll: index, cumulative hazard, end time, hour
        for (int k = 0; k < n; k++) {
            double ci = at[k][0], cj = at[k][1], stepKm = kms[k];
            int[] c = cell(ci, cj);
            if (!map.inside(c[0], c[1])) return new Walk(ci, cj, t, km, null, "the edge of the map");
            if (km + stepKm > range + 1e-9) return new Walk(k == 0 ? ci : at[k - 1][0], k == 0 ? cj : at[k - 1][1], t, km, null, "the tank is empty", List.of(), rads);
            double h = hour0 + t;
            boolean day = !(((h % 24) + 24) % 24 >= 18 || ((h % 24) + 24) % 24 < 6);
            double walk = map.speed.get(map.terrainAt(c[0], c[1])) * factor, dt = stepKm / Math.max(0.1, (ride == null ? walk : ride.kmh(Vehicles.ground(map, c[0], c[1]), walk)) * (dr != null && dr.block() == 0 ? 1 : Overgrowth.pace(map.terrainAt(c[0], c[1]), years())));   // TODO 77: an overgrown town; a train runs through
            if (dr != null && dr.block() > 0 && Vehicles.blocked(map, c[0], c[1])) {   // TODO 82: a wreck pushed aside; TODO 77: a hole filled
                dt += dr.block() * Burrow.work(map, c[0], c[1]) / Vehicles.CLEAR_H;
                if (Vehicles.sunk.remove(c[0] * map.w + c[1])) Vehicles.lastFilled++;
                else if (Overgrowth.dammed(c[0] * map.w + c[1])) { Overgrowth.dams.remove(c[0] * map.w + c[1]); Vehicles.lastDams++; }
                else { Vehicles.cleared.add(c[0] * map.w + c[1]); Vehicles.lastCleared++; }
            }
            double hot = map.spotRads(c[0], c[1], years());
            if (hot >= 1) {
                if (geiger && map.groundAt(c[0], c[1]) < 3) { lastDetourH += dt * (SPOT_DETOUR - 1); dt *= SPOT_DETOUR; }
                else rads += hot * dt;
            }
            radsTo[k] = rads;
            hazard += WorldMap.total(Vehicles.meet(map.table(c[0], c[1], season, day), ride, h)) * dt;
            t += dt; window += dt; km += stepKm;
            kmTo[k] = km;
            steps.add(new double[]{k, hazard, t, h});
            boolean last = k == n - 1, tired = !push && marchedBefore + t >= MARCH_H - 1e-9;
            if (window >= WINDOW_H - 1e-9 || last || tired) {
                if (hazard > 0 && rnd.nextDouble() < 1 - Math.exp(-hazard)) {
                    double u = rnd.nextDouble() * hazard;
                    double[] when = steps.get(steps.size() - 1);
                    for (double[] s : steps) if (s[1] >= u) { when = s; break; }
                    int kk = (int) when[0];
                    double ei = at[kk][0], ej = at[kk][1];
                    int[] ec = cell(ei, ej);
                    double eh = when[3];
                    boolean eday = !(((eh % 24) + 24) % 24 >= 18 || ((eh % 24) + 24) % 24 < 6);
                    List<WorldMap.Encounter> all = drawAll(Vehicles.meet(map.table(ec[0], ec[1], season, eday), ride, eh), meetings(hazard, rnd), rnd);
                    return new Walk(ei, ej, when[2], kmTo[kk], all.isEmpty() ? null : all.get(0), "an encounter", all, radsTo[kk]);
                }
                window = 0; hazard = 0; steps.clear();
            }
            if (tired && !last) return new Walk(ci, cj, t, km, null, "8 hours marched today", List.of(), rads);
        }
        return new Walk(ti, tj, t, km, null, end, List.of(), rads);
    }

    /** The party sets out (or goes on) to a place. Returns what happened. */
    static String go(FalloutakPlugin pl, Player p, String placeName, boolean push, Random rnd) {
        if (map == null) return "! no world map is loaded (worldmap.json from fallout_danger_sim.py --export in the plugin's folder)";
        if (!scene.isEmpty()) return "! an encounter waits (" + sceneShort() + "): the menu (go round, ambush, hunt, or go on)";
        WorldMap.Place to = map.place(placeName);
        if (to == null) return "! no such place: " + placeName;
        List<Character> cs = new ArrayList<>();
        for (Player q : party(p)) cs.add(pl.character(q));
        boolean homeward = Crews.home() != null && to.name().equals(Crews.home().name());   // TODO 272
        String r = goTo(pl, p, to.name(), to.i() + 0.5, to.j() + 0.5, homeward ? BeastGifts.homing(cs) : 1, push, rnd);
        if (!r.startsWith("!")) { dest = to.name(); save(); Lessons.did("go"); }
        return r;
    }

    /** The march to a point of the map ({@code pace}: 1, a trail's {@link Tracks#PACE}). */
    static String goTo(FalloutakPlugin pl, Player p, String toName, double ti, double tj, double pace, boolean push, Random rnd) {
        if (Held.is(pl, p)) return "! you go nowhere: " + Held.of(pl, p).name + " hold you";
        Places.follow(p);   // TODO 74
        List<Player> ps = party(p);
        List<Character> cs = new ArrayList<>();
        for (Player q : ps) cs.add(pl.character(q));
        Character lead = pl.character(p);
        if (lead.day() != marchDay) { marchDay = lead.day(); marched = 0; }
        if (!push && marched >= MARCH_H - 1e-9) return "! 8 hours marched today: rest, or push on (sleep debt, part 4)";
        dayWeather(lead);
        String stop = cover(cs);   // TODO 75
        if (!stop.isEmpty()) return stop;
        boolean wet = !weather.equals("clear") && !weather.equals("fog");
        double soot = soot(lead);
        boolean counter = geiger(pl, ps);
        ride = Vehicles.ride(pl.production, cs);   // TODO 82
        if (ride != null && ride.range() < 0.5) return "! the tank is empty: leave the vehicle here, or bring it fuel";
        boolean rides = ride != null && ride.rides();
        double packs = Training.packs(pl.production, null) + Programs.packs(pl.roster.pop);   // the 200th: their dogs and goats with packs; TODO 230: their robots
        Pace slow = slowest(cs, (ride == null ? 0 : ride.load()) + packs);   // TODO 75
        if (slow.f() <= 0) return "! " + slow.why();
        Walk wk = ride == null ? walk(pi, pj, ti, tj, speedFactor(cs, packs) * pace * (wet ? WET_MARCH : 1), lead.hourOfDay(), marched, push, counter, rnd)
                : drive(ride, cs.size(), pi, pj, ti, tj, speedFactor(cs, ride.load() + packs), lead.hourOfDay(), marched, push, counter, rnd);
        if (ride != null) { Vehicles.drove(ride, wk.km(), wk.hours()); pl.production.save(); }
        Loot.clear();   // the party sets out: the last field's bodies stay behind
        fire = false;
        // time passes for the whole party, outside the base
        List<String> news = new ArrayList<>();
        for (Character c : cs) {
            c.outside = true;
            Laurels.marches(c, cs.size() == 1, wk.i() - pi, wk.j() - pj, wk.km());   // Trip to the West
            c.walking = !rides;   // 04 §3.1, §3.3: a march's hours are walking; who rides sits
            c.walkKmh = !rides && wk.hours() > 0 ? wk.km() / wk.hours() : 0;   // its food by Pandolf (0.116.0)
            c.locationRads = (wk.hours() > 0 ? wk.rads() / wk.hours() : 0) + soot;   // 77th: the hot places walked through, over the march; the black rain's
            String r = Hud.pass(c, wk.hours() * 60);
            c.walking = false;
            c.walkKmh = 0;
            if (r != null) news.add(c.name + ": " + r);
        }
        if (lead.day() != marchDay) { marchDay = lead.day(); marched = 0; }
        String weeks = catchUp(lead.day());
        renew(lead.day());
        if (!weeks.isEmpty()) tellGm("travel: " + weeks);
        marched += wk.hours();
        double fi = pi, fj = pj;
        Places.lift(pl, ps);   // TODO 74: out of a local map, over their banner
        pi = wk.i(); pj = wk.j();
        double stand = hereRads(counter);
        for (Character c : cs) c.locationRads = stand;   // where they now stand (77th)
        if (wk.rads() > 0) tellGm(String.format(Locale.ROOT, "travel: the party walked through hot ground, %.0f rads each before resistance%s", wk.rads(),
                counter ? " (heavy ground: no way round)" : " (no Geiger counter)"));
        int steps = (int) Math.min(80, Math.max(10, wk.km() * 4));
        MapView.walk(pl, fi, fj, pi, pj, steps);   // on Arag's world: 4 ticks a km, 0.5 to 4 s
        if (wk.encs().isEmpty() && "arrived".equals(wk.why()) && Places.under() != null)   // TODO 74: into the place, once the banner stands there
            org.bukkit.Bukkit.getScheduler().runTaskLater(pl, () -> { if (p.isOnline() && scene.isEmpty() && Places.under() != null) { String in = Places.enter(pl, p); if (!in.isEmpty()) say(p, in); } }, steps + 10L);
        dest = "";
        StringBuilder out = new StringBuilder(String.format(Locale.ROOT, "%.1f km in %s toward %s: now %s, %s.", wk.km(), Hud.hours(wk.hours()),
                toName, where(), lead.timeText()));
        if (wet && ride == null) out.append(" The ").append(weather).append(" made it a quarter slower.");
        if (!rides && !slow.why().isEmpty()) out.append(" ").append(slowText(slow));
        if (ride == null) { String laid = Snares.march(map, cs, Snares.sectors(fi, fj, pi, pj), rnd); if (!laid.isEmpty()) { out.append(laid).append("\n"); tellGm("travel: traps on the way:" + laid); } }   // the 212th
        if (!wk.encs().isEmpty()) meet(wk.encs(), cs, lead, rnd, out);
        else out.append(" ").append(switch (wk.why()) {
            case "arrived" -> "Arrived.";
            case "8 hours marched today" -> "8 hours marched today: rest, or push on.";
            case "the tank is empty" -> "The tank is empty: go on on foot, or bring it fuel.";
            case "no rails" -> "No mended line leads there from where you stand.";
            case "no way for it" -> "No way there for what you have with you: leave it here, or choose another place.";
            case "the sea" -> "Stopped at the coast: the sea is not walked (no boats yet); choose a way round it.";
            default -> "Stopped: " + wk.why() + ".";
        });
        if (Vehicles.lastCleared > 0) out.append("\nYou cleared ").append(Vehicles.lastCleared).append(Vehicles.lastCleared == 1 ? " blocked stretch" : " blocked stretches").append(" of the road: it stays open.");
        if (Vehicles.lastFilled > 0) out.append("\nYou filled ").append(Vehicles.lastFilled == 1 ? "a hole" : Vehicles.lastFilled + " holes").append(" where a Krtek's tunnels had let the road fall in.");
        if (Vehicles.lastDams > 0) out.append("\nYou broke ").append(Vehicles.lastDams == 1 ? "a beavers' dam" : Vehicles.lastDams + " beavers' dams").append(": the pond ran off the road.");
        if (lastDetourH > 0) out.append(String.format(Locale.ROOT, "\nThe Geiger counter clicked on the way: you went round hot ground (%s more).", Hud.hours(lastDetourH)));
        String bird = wk.encs().isEmpty() ? Roost.pass(map, lead.hourOfDay(), DIG) : "";   // TODO 77: the Pirates' messenger
        if (!bird.isEmpty()) out.append("\n").append(bird);
        if (stand > 0 && counter) out.append(String.format(Locale.ROOT, "\nThe Geiger counter: %.0f rads an hour here.", stand));
        if (!news.isEmpty()) out.append("\n").append(String.join("\n", news));
        save();
        String msg = out.toString();
        for (Player q : ps) if (q != p) say(q, msg);
        return msg;
    }

    /**
     * The window's meetings become the scene where the party now is (the march's, and the forage's while it stands, TODO 94): each group
     * spotted in time, glimpsed, or not seen (an ambush), or, nobody seeing anybody, passed by.
     */
    /**
     * The 170th ({@link Disguise}): a party wholly in a people's pieces meets them face to face: each of it checks against an average
     * watcher's need (sure at it, a roll only below, the 171st); all pass, they take it for their own (true); one seen through (false):
     * the faction suspicious of him a week, its standing −10 [mine]; null when the party is not in their pieces.
     */
    static Boolean disguised(WorldMap.Kind k, List<Character> cs, int day, Random rnd, StringBuilder out) {
        if (cs.isEmpty()) return null;
        for (Character c : cs) if (!k.key().equals(Disguise.faction(c))) return null;
        for (Character c : cs) {
            double p = Disguise.chance(c, day, false);   // the 171st: a check, a roll only below the need
            if (!Rules.sure(p) && rnd.nextDouble() * 100 >= p && !Feats.breaks(c)) {
                Disguise.caught(c, k.key(), day);
                String r = Reputation.change(k.key(), -10, "caught in their colours", c.name);
                out.append("\n").append(k.name()).append(" see through ").append(c.name).append("'s disguise (it held at ").append(Math.round(p)).append(" %): ").append(r);
                Menus.tellGm("disguise: " + k.name() + " saw through " + c.name + " (it held at " + Math.round(p) + " %)");
                return false;
            }
        }
        out.append("\n").append(k.name()).append(" take you for their own.");
        return true;
    }

    /** TODO 59, *Explorer*: what the roads are full of (the wild animals, the raiders, the small bands); the rest is special: traders, patrols, armies, robots, a lair of one. */
    static boolean generic(WorldMap.Kind k) { return k.key().startsWith("creature:") && Taming.animal(k.key()) != null || Talks.raiderKind(k); }

    static void meet(List<WorldMap.Encounter> encs, List<Character> cs, Character lead, Random rnd, StringBuilder out) { meet(encs, cs, cs, null, lead, rnd, out); }

    /** The same met in a camp (290): only those {@code up} look out, and the alarms of the {@code ring} (null: no camp) stand round it. */
    static void meet(List<WorldMap.Encounter> encs, List<Character> cs, List<Character> up, List<Bivouac.Alarm> ring, Character lead, Random rnd, StringBuilder out) {
        int[] c0 = cell(pi, pj);
        sceneTerrain = map.terrainAt(c0[0], c0[1]);
        dayWeather(lead);
        int cond = conditions(sceneTerrain, lead.hourOfDay(), weather);
        double scout = scouting(up), avoid = scout + (up.isEmpty() ? 0 : AVOID_BONUS);   // a check, not a roll (Marek 11-28): no 95 % cap
        int nose = Menus.pl == null ? 0 : Math.max(Training.nose(Menus.pl.production, null), Programs.eyes(Menus.pl.roster == null ? null : Menus.pl.roster.pop, new ArrayList<>(Menus.pl.getServer().getOnlinePlayers())));   // TODO 230: a robot's eyes too
        boolean warned = false;   // the 200th: a dog beside them smells what the dark hides
        scene.clear();
        dug.clear();
        sceneDifficulty = cond;
        List<String> passed = new ArrayList<>(), avoided = new ArrayList<>(), turned = new ArrayList<>();
        String keeper = Waters.guarded();
        boolean friend = Feats.any(cs, "Animal Friend"), explorer = Feats.any(cs, "Explorer"), ham = Feats.any(cs, "Radio Ham"), heard = false;   // TODO 59
        for (WorldMap.Encounter e : encs) {
            if (!keeper.isEmpty() && e.type().equals("fight")) { turned.add(e.kind().name()); continue; }   // TODO 94
            if (explorer && generic(e.kind())) { avoided.add(e.kind().name()); continue; }
            if (friend && e.type().equals("fight") && Taming.animal(e.kind().key()) != null) e = new WorldMap.Encounter(e.kind(), "sight", e.count());
            boolean fight = e.type().equals("fight");
            String motor = Motors.drawn(e, Motors.dice);   // the 200th: heard from far, never sneaking
            boolean sneaking = fight && rnd.nextDouble() < e.kind().stealth() && motor.isEmpty();
            int bare = cond + targetTerm(e.kind(), e.count(), sneaking) - (motor.isEmpty() ? 0 : Motors.HEARD), diff = bare - cond + Training.hidden(cond, nose);
            warned |= fight && scout < bare && scout >= diff;
            double hark = sneaking ? BeastGifts.ambush(up) : 0;   // TODO 272: ears that hear a heart, a hunch: whoever stalks them is heard
            boolean blind = up.isEmpty() && diff >= 0;   // 290: everybody asleep, only what is louder than the ground and the weather hide wakes them
            boolean seen = !fight || !blind && scout + hark >= diff, glimpsed = !fight || !blind && avoid + hark >= diff;   // Survival against the difficulty, no roll
            if (fight && !seen && Quests.knows(e.kind().key())) { seen = glimpsed = true; }   // the 231st: they know where it lies up
            if (fight && !seen && ham && Hack.onAir(e.kind().key())) { seen = glimpsed = true; heard = true; }   // the 214th, Radio Ham: they talk to each other
            // the enemy's own check (09d round 6): a sneaking group stalks the party already; one in the open by its senses against
            // the conditions and the party's size and noise; nobody seeing anybody = they pass each other by
            // its senses against the same, no roll; TODO 269: nothing of them on the wind, so a beast notices them at half
            double notices = e.kind().notice() * BeastGifts.scent(cs);
            if (!glimpsed && !sneaking && notices < cond + partyTerm(cs.size(), ride == null ? PARTY_LOUD : ride.loud())) {
                passed.add(e.text());
                continue;
            }
            boolean rung = false;
            if (ring != null && fight && !seen) {   // 290: the alarms round the camp; with nobody awake, the animal or the robot that keeps watch
                Arena.Foe who = Arena.foe(e.kind().key());
                Bivouac.Alarm a = ring.isEmpty() ? null : Bivouac.rung(ring, e.count(), who.a()[Rules.P], who.skill(), rnd);
                if (a != null && a.silent()) { seen = glimpsed = true; out.append("\n").append("Your ").append(a.def().name().toLowerCase(Locale.ROOT)).append(" tells you, and only you: somebody is out there."); }
                else if (a != null) { rung = true; out.append("\n").append("The ").append(a.def().name().toLowerCase(Locale.ROOT)).append(" goes off: you are on your feet, and they know it."); }
                else if (up.isEmpty() && nose > 0) { rung = true; out.append("\n").append("What keeps watch beside you wakes you all."); }
            }
            Boolean own = e.kind().people() && !sneaking ? disguised(e.kind(), cs, lead.day(), rnd, out) : null;   // the 170th
            if (own != null && own && e.type().equals("fight")) e = new WorldMap.Encounter(e.kind(), e.kind().peace(), e.count());
            if (own != null && !own && !e.type().equals("fight") && Reputation.band(Reputation.of(e.kind().key())).ordinal() <= Reputation.Band.HOSTILE.ordinal())
                e = new WorldMap.Encounter(e.kind(), "fight", e.count());   // caught in their colours by those who hate us: they attack (New Vegas)
            Met m = met(e, seen || own != null, glimpsed || own != null, rnd);   // TODO 77: a Jóžin group perhaps with one not feral
            m.asOwn = own != null && own;
            m.difficulty = diff;
            m.sneaking = sneaking;
            m.rung = rung;
            m.motor = motor;
            m.mind = Minds.drawn(e, Minds.dice);   // TODO 77
            scene.add(m);
            if (fight) sceneDifficulty = Math.max(sceneDifficulty, diff);
        }
        if (heard) out.append("\n").append("Your Radio Ham lifts a hand: they are on the air, close, and they have not seen you.");
        if (warned) out.append("\n").append("Your animal stops, nose in the wind: it knew of them before you did.");
        if (!passed.isEmpty()) out.append("\n").append("Unseen, and they did not notice you either: you passed each other by (").append(String.join("; ", passed)).append(").");
        if (!turned.isEmpty()) out.append("\n").append("Something came down to the bank (").append(String.join("; ", turned)).append("). The water moved, all of it at once, and they went the way they had come: ").append(keeper).append(" keeps this lake.");
        if (!avoided.isEmpty()) out.append("\n").append("Your Explorer knows a way round: ").append(String.join("; ", avoided)).append(".");
        if (!scene.isEmpty()) out.append("\n").append(sceneText());
        out.append(dangerSensed(cs));
        List<String> gm = new ArrayList<>();
        for (Met m : scene) gm.add(m.e.kind().key() + " (" + m.e.type() + ", " + m.e.count() + (m.hostile() ? (m.seen ? ", spotted" : m.glimpsed ? ", glimpsed" : ", AMBUSH") : "") + ")");
        for (String x : passed) gm.add(x + " (passed by)");
        tellGm("travel: " + String.join(" + ", gm) + " near " + where() + "; the area's table: /travel table");
    }

    /**
     * A danger sense ({@code danger_sense}, the CoS shop's 12-12: *"when a trap or an enemy is within 100 m"*): a hostile group in the
     * scene that nobody spotted is felt, not seen, by whoever has it: "" when nobody does or every hostile one was spotted.
     */
    static String dangerSensed(List<Character> cs) {
        boolean unseen = scene.stream().anyMatch(m -> m.hostile() && !m.seen && !m.glimpsed);
        if (!unseen) return "";
        List<String> who = new ArrayList<>();
        for (Character c : cs) if (!c.dead && c.other("danger_sense") > 0) who.add(c.name);
        return who.isEmpty() ? "" : "\n" + String.join(", ", who) + ": something is wrong here.";
    }

    /**
     * TODO 94: the party STAYS at its sector for {@code hours} from {@code hour0} (foraging): the march's roll every 4 hours on the
     * sector's hazard, hour by hour (day and night); an encounter stops it in the hour it fell. The Walk's hours = the hours spent.
     */
    static Walk stay(double hours, double hour0, Random rnd) { return stay(hours, hour0, false, rnd); }

    /** The stay; its rads the hot patch's where it stands (77th: none when its Geiger counter shows the patch and it stands clear). */
    static Walk stay(double hours, double hour0, boolean geiger, Random rnd) {
        int[] c = cell(pi, pj);
        double hot = hereRads(geiger);
        double t = 0, window = 0, hazard = 0;
        List<double[]> steps = new ArrayList<>();   // per hour since the last roll: cumulative hazard, end time, hour of day
        while (t < hours - 1e-9) {
            double dt = Math.min(1, hours - t), h = hour0 + t;
            double hd = ((h % 24) + 24) % 24;
            boolean day = !(hd >= 18 || hd < 6);
            hazard += WorldMap.total(map.table(c[0], c[1], season, day)) * dt;
            t += dt; window += dt;
            steps.add(new double[]{hazard, t, h});
            if (window >= WINDOW_H - 1e-9 || t >= hours - 1e-9) {
                if (hazard > 0 && rnd.nextDouble() < 1 - Math.exp(-hazard)) {
                    double u = rnd.nextDouble() * hazard;
                    double[] at = steps.get(steps.size() - 1);
                    for (double[] s : steps) if (s[0] >= u) { at = s; break; }
                    double eh = at[2], ehd = ((eh % 24) + 24) % 24;
                    boolean eday = !(ehd >= 18 || ehd < 6);
                    List<WorldMap.Encounter> all = drawAll(map.table(c[0], c[1], season, eday), meetings(hazard, rnd), rnd);
                    if (safeAt(c[0], c[1], today)) all.removeIf(e -> e.type().equals("fight"));   // RULED 12-02 (7): a cleared area
                    if (!all.isEmpty()) return new Walk(pi, pj, at[1], 0, all.get(0), "an encounter", all, hot * at[1]);
                }
                window = 0; hazard = 0; steps.clear();
            }
        }
        return new Walk(pi, pj, hours, 0, null, "done", List.of(), hot * hours);
    }

    // ------------------------------------------------------------------ the scene
    static boolean anyHostile() { for (Met m : scene) if (m.hostile()) return true; return false; }
    /** A hostile group nobody saw even well enough to go round: they attack first. */
    static boolean ambushed() { for (Met m : scene) if (m.hostile() && !m.glimpsed) return true; return false; }
    /** Somebody of them set off an alarm: nobody of the party is caught asleep (290). */
    static boolean woken() { for (Met m : scene) if (m.rung) return true; return false; }
    /** Every hostile group seen in time to ambush or talk to. */
    static boolean allSeen() { for (Met m : scene) if (m.hostile() && !m.seen) return false; return true; }
    /** A hostile group seen only well enough to go round (09d round 6). */
    static boolean glimpsedOnly() { for (Met m : scene) if (m.hostile() && m.glimpsed && !m.seen) return true; return false; }
    static boolean anyHunted() { for (Met m : scene) if (m.hunt && !m.hostile()) return true; return false; }

    static String sceneShort() {
        List<String> l = new ArrayList<>();
        for (Met m : scene) l.add(m.e.count() + " × " + m.e.kind().name());
        return String.join(", ", l);
    }

    static String sceneText() {
        List<String> l = new ArrayList<>();
        for (Met m : scene)
            l.add((m.hostile() ? (m.seen ? "SPOTTED IN TIME: " : m.glimpsed ? "GLIMPSED (only to go round): " : "AMBUSH! ") : m.hunt ? "HUNTED: " : "ENCOUNTER: ") + m.e.text() + (m.motor.isEmpty() ? "" : ", with a " + m.motor.toLowerCase(Locale.ROOT)) + Minds.text(m.mind)
                    + (m.hostile() ? " (" + (m.sneaking ? "sneaking" : "in the open") + ", the spotting's difficulty " + m.difficulty + ")" : "") + ".");
        if (anyHostile()) l.add("The weather: " + weather + "; the ground: " + sceneTerrain + ".");
        if (ambushed() && woken()) l.add("You are awake: a plain fight, you in cover, whoever is quicker first: to the battle map (" + sceneTerrain + ").");
        else if (ambushed()) l.add("They act first (unless one of you sleeps with One Eye Open): to the battle map (" + sceneTerrain + ").");
        else if (anyHostile() && !allSeen()) l.add("Go round them (Survival +" + AVOID_BONUS + "; each group's check pays its difficulty, at least 10: " + goRoundXp()
                + " XP), try to get the jump on them (a roll; failed, they act first), or face them (seen too late to take position: they act first).");
        else if (anyHostile()) l.add("Go round them (each group's Survival check pays its difficulty, at least 10: " + goRoundXp() + " XP), talk to them on the battle map "
                + "(you saw them first: a bonus), or ambush them (on the battle map, you act first).");
        for (Met m : scene) if (m.e.type().equals("sight")) { l.add("A sight can be hunted (the menu)."); break; }
        return String.join("\n", l);
    }

    /**
     * Going round the hostile ones, all seen in time: ONLY THE SURVIVAL CHECK'S XP (Marek 11-23, `09d` round 3: *"When you dodge encounter
     * on the world map, you only get the Survival check XP"*), which is OUR check's XP, its difficulty, at least 10 (Marek 11-24: *"unlike in
     * fallout, here it should be basic skill check XP, i.e. as much as was difficulty"*; 06b §2), to the scout (the party's best Survival);
     * the peaceful ones stay in the scene.
     */
    static String goRound(FalloutakPlugin pl, Player p) {
        if (!anyHostile() || ambushed()) return "! nothing seen in time to go round";
        List<String> what = new ArrayList<>();
        for (Met m : scene) if (m.hostile()) what.add(m.e.text());
        Player scout = p;
        double bs = -1;
        for (Player q : party(p)) { double v = pl.character(q).skill("Survival"); if (v > bs) { bs = v; scout = q; } }
        long xp = goRoundXp();
        String ds = diffs();
        String r = pl.roster.award(scout, xp, "an encounter dodged (the Survival checks, difficulty " + ds + ")");
        tellGm("travel: went round " + String.join(", ", what) + ". " + r);
        scene.removeIf(Met::hostile);
        dug.clear();   // what was dug for them stays behind
        return "You go round them unseen: " + scout.getName() + "'s Survival check" + (ds.contains("+") ? "s" : "") + " (difficulty " + ds + "), " + xp + " XP.";
    }

    static List<Character> partyOf(FalloutakPlugin pl, Player p) { List<Character> l = new ArrayList<>(); for (Player q : party(p)) l.add(pl.character(q)); return l; }

    /** The best Survival of them. */
    static Character scout(List<Character> cs) { Character b = null; for (Character c : cs) if (b == null || c.skill("Survival") > b.skill("Survival")) b = c; return b; }

    /** TODO 61: glimpsed only (Survival under the spotting's difficulty): the chance to get into position before them, every group a roll of its own. */
    static double jumpChance(double survival) { double c = 1; for (Met m : scene) if (m.hostile() && !m.seen) c *= Rules.criticalChance(survival, m.difficulty) / 100; return 100 * c; }

    /** Tried: seen in time after all, or they act first. */
    static String jump(FalloutakPlugin pl, Player p, Random rnd) {
        if (!glimpsedOnly() || ambushed()) return "! nobody to get the jump on";
        List<Character> cs = partyOf(pl, p);
        Character sc = scout(cs);
        Try.Roll last = null;
        for (Met m : scene) if (m.hostile() && !m.seen) { last = Try.at(sc, scouting(cs), m.difficulty, rnd); if (!last.ok()) break; }
        boolean ok = last.ok();
        for (Met m : scene) if (m.hostile()) { if (ok) m.seen = true; else m.seen = m.glimpsed = false; }
        save();
        return ok ? "You are round them before they know" + last.text("Survival") + ": talk, dig in or ambush them." : "! A twig, and every head turns" + last.text("Survival") + ": they act first.";
    }

    /** The go-round's XP: each hostile group's check pays its difficulty, at least 10 (09d rounds 4-5). */
    static long goRoundXp() { long x = 0; for (Met m : scene) if (m.hostile()) x += dodgeXp(m.difficulty); return x; }

    private static String diffs() {
        List<String> l = new ArrayList<>();
        for (Met m : scene) if (m.hostile()) l.add(String.valueOf(m.difficulty));
        return String.join(" + ", l);
    }

    /** The XP for an encounter dodged: the spotting check's difficulty, at least 10 (06b §2). */
    static long dodgeXp(int difficulty) { return Math.max(10, difficulty); }

    /** The scene's groups for the battle map: every hostile one, and the hunted animals (which run unless they are the hostile kind). */
    static List<Arena.Group> groups(boolean hunted) {
        List<Arena.Group> g = new ArrayList<>();
        for (Met m : scene) {
            if (m.hostile()) g.add(new Arena.Group(m.e.kind(), m.e.count(), false));
            else if (hunted && m.hunt) g.add(new Arena.Group(m.e.kind(), m.e.count(), true));
        }
        return g;
    }

    /**
     * To the battle map (09d round 2): AMBUSH = the hostile ones were all seen and the party attacks (the hunted animals too), the
     * party first; AMBUSHED = one was not seen, they act first; HUNT = no hostile one, the hunted animals. The scene's fought and
     * hunted groups are gone when the fight ends; the others stay.
     */
    static String battleMap(FalloutakPlugin pl, Player p, Arena.Mode mode) { return battleMap(pl, p, mode, null, ""); }

    /** The same with the talk on the battle map (09d round 4): {@code talk} with the group of {@code talkKey}. */
    static String battleMap(FalloutakPlugin pl, Player p, Arena.Mode mode, Battle.Talk talk, String talkKey) {
        if (scene.isEmpty()) return "! no encounter waits";
        if ((mode == Arena.Mode.AMBUSH || mode == Arena.Mode.TALK) && (!anyHostile() || ambushed() || !allSeen()))
            return "! nothing hostile seen in time to ambush or talk to" + (glimpsedOnly() ? " (only glimpsed: go round them, or face them and they act first)" : "");
        if (mode == Arena.Mode.HUNT && (anyHostile() || !anyHunted())) return anyHostile() ? "! the hostile ones first (go round them or ambush them; the hunted join an ambush)" : "! mark what you hunt first";
        if (mode == Arena.Mode.AMBUSHED && !ambushed() && !glimpsedOnly()) return "! nobody ambushed you";
        List<Arena.Group> g = groups(mode != Arena.Mode.AMBUSHED);
        if (g.isEmpty()) return "! nobody to fight";
        WorldMap.OnUnique on = map.unique(pi, pj);
        if (on == null && pl.chests != null) on = Camps.site(pl.chests.store.sites, pi, pj, 0.5);   // TODO 110 (18th): a base's prepared location
        Arena.Camp camp = on == null ? campHere() : null;   // TODO 110 (18th): a group's camp on the map
        java.util.Set<String> foes = new java.util.HashSet<>();
        for (Arena.Group x : g) foes.add(x.kind().key());
        Snares.next = Snares.forFight(map, pi, pj, foes);   // the 212th: whose ground this is
        String r = Arena.fight(pl, party(p), sceneTerrain, g, mode, pl.rnd.nextLong(), Travel::afterFight, talk, talkKey, on, years(), camp);
        if (!r.startsWith("!")) tellGm("travel: " + mode.name().toLowerCase(Locale.ROOT) + (on != null ? " on the map " + on.u().name() + " (" + on.x() + ", " + on.z() + ")"
                : " on the " + sceneTerrain + " battle map" + (camp != null ? " at their camp (" + camp.layout() + ", its chest owned)" : "")) + ": " + sceneShort());
        if (r.startsWith("!")) Snares.next = null;
        if (!r.startsWith("!")) {
            talkKind = mode == Arena.Mode.TALK ? talkKey : "";
            Tracks.fight = Tracks.lair != null ? Arena.current : null;   // the 231st
            clearFight = clearing != null ? Arena.current : null;   // RULED 12-02 (7): a clearing fight's win empties the lairs
            if (mode == Arena.Mode.AMBUSH) for (Met m : scene) if (m.hostile() && m.e.kind().people())
                Reputation.feud(m.e.kind().key(), Reputation.AMBUSH);   // they were struck first: an enemy (TODO 53)
            save();
        }
        return r;
    }

    /** A camp's things' tier on the battle map [mine, EXAMPLE]. */
    static final int CAMP_TIER = 2;

    /**
     * TODO 110 (18th): the fight is at a group's camp when the party's sector holds a camp, a band or a seat (with no prepared site) of a
     * hostile group met there: its layout by the map's terrain ({@link Camps#layoutFor}).
     */
    static Arena.Camp campHere() {
        if (map == null || Double.isNaN(pi) || Double.isNaN(pj)) return null;
        int i = (int) Math.floor(pi), j = (int) Math.floor(pj);
        java.util.Set<String> met = new java.util.HashSet<>();
        for (Met m : scene) if (m.hostile()) met.add(m.e.kind().key());
        for (WorldMap.Src b : map.bases)
            if (!b.cleared && !b.gone && b.i == i && b.j == j && met.contains(b.key) && !b.kind.equals("patrol"))
                return new Arena.Camp(Camps.layoutFor(sceneTerrain), CAMP_TIER, map.kinds.containsKey(b.key) ? map.kinds.get(b.key).name() : b.group);   // its faction by name
        return null;
    }

    /** The years since day D now (the tick's clock, else the start point's): the raiders' kit follows it. */
    static double years() {
        if (tick != null) return tick.years();
        return map != null && map.tick != null ? map.tick.startYear : 2;
    }

    /** The party struck in the middle of a talk: a feud with that kind (09d round 6). */
    static void struckFirst() {
        if (talkKind.isEmpty()) return;
        Reputation.feud(talkKind, Reputation.IN_A_TALK);
        feuds.add(talkKind);
        save();
    }

    /** The GM makes the talk go wrong NOW (09d round 5, Marek: *"give there option for GM to trigger the enemy attack first"*). */
    static String gmAttack(FalloutakPlugin pl) {
        Battle.Fight f = Arena.current;
        if (f == null || f.over || f.talk == null) return "! no talk is going on on a battle map";
        return pl.battle.gmAttack(f);
    }

    /** The battle map's fight is over: the fought and hunted groups leave the scene. */
    static void afterFight() {
        if (clearing != null) {
            if (beaten(clearFight)) {
                List<String> l = new ArrayList<>();
                for (WorldMap.Src x : clearing) { l.add(x.kind); x.animals = 0; }
                Burrow.cleared(l, DIG);   // TODO 77: what the Krtek's claws had brought up
                cleared(clearingAt[0], clearingAt[1], (today == Integer.MIN_VALUE ? 1 : today) + CLEAR_DAYS);
                if (tick != null && tickFile != null) tick.save(tickFile);
                tellGm("travel: the area cleared (" + String.join(", ", l) + "): nobody working within " + CLEAR_KM + " km is attacked for "
                        + CLEAR_DAYS + " days");
            } else tellGm("travel: the clearing fight was not won: the area is not cleared");
            clearing = null;
            clearFight = null;
        }
        Tracks.afterFight();   // the 231st: what fell at the trail's end is gone from its lair
        Bees.afterFight();   // RULED 12-03 (2): a won raid leaves the hive open
        scene.removeIf(m -> m.hostile() || m.hunt);
        save();
    }

    /** The encounter is played out (a talk, a trade, a sight let be, or a fight the GM ran): the way is free again. */
    static String resolved() {
        if (scene.isEmpty()) return "! no encounter waits";
        String t = sceneShort();
        scene.clear();
        dug.clear();
        Tracks.lair = null;
        return "Done with: " + t;
    }

    /** The party may dig before this scene's fight: an ambush seen in time (they have not seen the party), or a hunt. */
    static boolean canDig() { return anyHostile() ? !ambushed() && allSeen() : anyHunted(); }

    /** The dug-only traps (a pit, a deadfall) he carries, by name, with the id of one of each. */
    static java.util.Map<String, String> diggable(Player p) {
        java.util.Map<String, String> l = new java.util.LinkedHashMap<>();
        for (org.bukkit.inventory.ItemStack it : p.getInventory().getContents()) {
            String id = Items.id(it);
            Production.Design d = id == null ? null : Items.made(id);
            if (d != null && Data.TRAPS.containsKey(d.name) && Data.TRAPS.get(d.name).ap() < 0) l.putIfAbsent(d.name, id);
        }
        return l;
    }

    /** /travel dig [name]: one of his pits or deadfalls dug on the enemies' way while the scene waits (his time passes). */
    static String dig(FalloutakPlugin pl, Player p, String want) {
        if (scene.isEmpty()) return "! no encounter waits";
        if (!canDig()) return ambushed() || glimpsedOnly() ? "! no time to dig: they are on you" : "! nothing to dig for (an ambush seen in time, or a hunt)";
        String name = null, id = null;
        for (var e : diggable(p).entrySet())
            if (want.isEmpty() || e.getKey().toLowerCase(Locale.ROOT).startsWith(want.toLowerCase(Locale.ROOT))) { name = e.getKey(); id = e.getValue(); break; }
        if (name == null) return "! no pit or deadfall with you" + (want.isEmpty() ? "" : " named " + want);
        String one = id;
        if (Battle.removeIds(p, x -> x.equals(one), 1) < 1) return "! no " + name + " with you";
        Data.TrapDef def = Data.TRAPS.get(name);
        Character c = pl.character(p);
        double skill = Battle.trapSkill(c, def);
        dug.add(new Dug(def, p.getUniqueId(), skill));
        int min = digMinutes(name, c);
        String r = Hud.pass(c, min);
        return "You " + (name.equals("Spike pit") ? "dig a spike pit" : "set a " + name.toLowerCase(Locale.ROOT)) + " on their way (" + min + " min; your "
                + def.kind() + " " + Math.round(skill) + "): it waits for them on the battle map (" + dug.size() + " dug)." + (r == null ? "" : " " + r);
    }

    // ------------------------------------------------------------------ the land foraged, the areas cleared (RULED 12-02 (7))
    /** Day by day the land foraged renews: every sector's game and plants by {@link #RENEW} a day since the last call. */
    static void renew(int day) {
        if (day == Integer.MIN_VALUE) return;
        today = Math.max(today, day);
        if (renewDay == Integer.MIN_VALUE) { renewDay = day; return; }
        int n = day - renewDay;
        if (n <= 0) return;
        double f = Math.pow(RENEW, n);
        foraged.replaceAll((k, v) -> v * f);
        foraged.values().removeIf(v -> v < 0.05);
        renewDay = day;
    }

    /** The day now: the party's clock as last seen, or a character's online (the GM's Pass time moves them all). */
    static int dayNow(FalloutakPlugin pl) {
        int d = today;
        for (Player q : pl.getServer().getOnlinePlayers()) d = Math.max(d, pl.character(q).day());
        return d == Integer.MIN_VALUE ? 1 : d;
    }

    /** Is the sector (i, j) safe on {@code day}: within {@link #CLEAR_KM} of an area cleared until then, or held by a guard post. */
    static boolean safeAt(int i, int j, int day) {
        if (map == null) return false;
        if (tick != null && map.inside(i, j) && tick.held[i * map.w + j]) return true;
        for (Safe x : safe) if (x.until() >= day && map.km(i + 0.5, j + 0.5, x.i() + 0.5, x.j() + 0.5) <= CLEAR_KM) return true;
        return false;
    }

    /** The area round (i, j) cleared until {@code until} (a fight won, or nothing hostile living there). */
    static void cleared(int i, int j, int until) {
        safe.removeIf(x -> x.until() < today);
        safe.add(new Safe(i, j, until));
        save();
    }

    /** What lives within {@link #CLEAR_KM} of the party and would attack: the hostile creatures' lairs and the robots' (not the empty). */
    static List<WorldMap.Src> residents() {
        List<WorldMap.Src> l = new ArrayList<>();
        if (map == null || Double.isNaN(pi)) return l;
        for (WorldMap.Src x : map.lairs) {
            WorldMap.Kind k = map.kinds.get(x.key);
            if (k == null || k.hostile() <= 0 || x.animals < 0.5 || x.gone) continue;
            if (map.km(pi, pj, x.i + 0.5, x.j + 0.5) <= CLEAR_KM) l.add(x);
        }
        return l;
    }

    /** The raider bases standing within {@link #CLEAR_KM}: the GM's fight (his *clear*), never the party's clearing alone. */
    static List<WorldMap.Src> basesNear() {
        List<WorldMap.Src> l = new ArrayList<>();
        if (map == null || Double.isNaN(pi)) return l;
        for (WorldMap.Src b : map.bases) if (!b.cleared && !b.gone && b.fighters >= 0.5 && map.km(pi, pj, b.i + 0.5, b.j + 0.5) <= CLEAR_KM) l.add(b);
        return l;
    }

    /** Every enemy of the fight out of it (dead, dying, fled or given up): a won fight; not one where they left the party lying. */
    static boolean beaten(Battle.Fight f) {
        if (f == null || f.leftLying) return false;
        boolean any = false;
        for (Battle.Target t : f.targets.values()) {
            if (t.ally || t.paid) continue;
            any = true;
            if (t.inFight()) return false;
        }
        return any;
    }

    /**
     * The party clears the area (RULED 12-02 (7)): nothing hostile living within {@link #CLEAR_KM}: it is clear at once; else a fight
     * against all of it on the battle map, the party first (an ambush); won, the lairs are emptied and the area clear for
     * {@link #CLEAR_DAYS} days. A raider base there is the GM's fight first.
     */
    static String clearArea(FalloutakPlugin pl, Player p) {
        if (map == null || Double.isNaN(pi)) return "! no world map is loaded";
        if (!scene.isEmpty()) return "! an encounter waits (" + sceneShort() + ")";
        Character lead = pl.character(p);
        renew(lead.day());
        int[] c = cell(pi, pj);
        List<WorldMap.Src> bases = basesNear();
        if (!bases.isEmpty()) return "! a raider base stands within " + CLEAR_KM + " km (" + bases.get(0).group + "): the GM's fight first (his clear)";
        List<WorldMap.Src> res = residents();
        if (res.isEmpty()) {
            cleared(c[0], c[1], today + CLEAR_DAYS);
            return "Nothing hostile lives within " + CLEAR_KM + " km: the area is clear for " + CLEAR_DAYS + " days (nobody working here is attacked).";
        }
        scene.clear();
        dug.clear();
        for (WorldMap.Src x : res) {
            Met m = new Met(new WorldMap.Encounter(map.kinds.get(x.key), "fight", (int) Math.max(1, Math.round(x.animals))), true);
            scene.add(m);
        }
        sceneTerrain = map.terrainAt(c[0], c[1]);
        clearing = res;
        clearingAt = c;
        String r = battleMap(pl, p, Arena.Mode.AMBUSH);
        if (r.startsWith("!")) { clearing = null; scene.clear(); }
        return r;
    }

    /**
     * TODO 77, the ravens (12-04 (9): *"it should be possible to remove their nests in the area"*): the party finds the nests within
     * {@link Ravens#REACH_KM} (a pair or two: their territories of ~14 km²), high in the pines and on the pylons, and takes them down:
     * {@link #NESTS_HOURS} hours of everyone's game time; no raven comes here for {@link #NESTS_DAYS} days, until a new pair moves in.
     */
    static String takeDownNests(FalloutakPlugin pl, Player p) {
        if (map == null || Double.isNaN(pi)) return "! no world map is loaded";
        if (!scene.isEmpty()) return "! an encounter waits (" + sceneShort() + ")";
        Character lead = pl.character(p);
        renew(lead.day());
        if (!Ravens.here()) return "! the ravens' nests within " + Txt.f(Ravens.REACH_KM) + " km are down already";
        List<String> news = new ArrayList<>();
        for (Player q : party(p)) {
            Character c = pl.character(q);
            c.outside = true;
            String r = Hud.pass(c, NESTS_HOURS * 60);
            if (r != null) news.add(c.name + ": " + r);
        }
        renew(lead.day());
        int[] c = cell(pi, pj);
        nestsGone.removeIf(x -> x.until() < today);
        nestsGone.add(new NestsGone(c[0], c[1], today + NESTS_DAYS));
        save();
        return "You find the ravens' nests within " + Txt.f(Ravens.REACH_KM) + " km, high in the pines and on the pylons, and take them down ("
                + NESTS_HOURS + " hours): no raven comes here for " + NESTS_DAYS + " days, until a new pair moves in. " + Roost.hoard(p, DIG)
                + (news.isEmpty() ? "" : "\n" + String.join("\n", news));
    }

    // ------------------------------------------------------------------ the GM's
    /** The area's table at the party's sector: every kind with its meetings in 4 hours and its type. */
    static List<String> table() {
        List<String> l = new ArrayList<>();
        if (map == null || Double.isNaN(pi)) { l.add("no world map"); return l; }
        int[] c = cell(pi, pj);
        for (boolean day : new boolean[]{true, false}) {
            List<WorldMap.Row> rows = map.table(c[0], c[1], season, day);
            double tot = WorldMap.total(rows);
            var ty = map.types(rows);
            l.add(String.format(Locale.ROOT, "%s, %s: an encounter %.0f %% in 4 h (a fight %.0f %%)", WorldMap.SEASONS[season], day ? "by day" : "at night",
                    100 * (1 - Math.exp(-tot * WINDOW_H)), 100 * (1 - Math.exp(-ty.get("fight") * WINDOW_H))));
            for (WorldMap.Row r : rows) {
                if (r.all() / Math.max(1e-12, tot) < 0.02) continue;
                l.add(String.format(Locale.ROOT, "  %s %.0f %% (fight %.0f %% of them)", r.kind().name(), 100 * r.all() / tot, 100 * r.fight() / r.all()));
            }
        }
        l.add("ground: " + new String[]{"clean", "light", "medium", "heavy"}[Math.max(0, Math.min(3, map.groundAt(c[0], c[1])))]
                + String.format(Locale.ROOT, "; radiation here %.0f rads an hour", map.spotRads(c[0], c[1], years())));
        return l;
    }

    /** The weeks the game has passed since the tick last ran: one step each (the first call only sets the day). */
    static String catchUp(int day) {
        if (tick == null) return "";
        if (tickDay == Integer.MIN_VALUE) { tickDay = day; save(); return ""; }
        int n = 0;
        List<int[]> holes = new ArrayList<>();
        while (day - tickDay >= 7 && n < 520) { tick.step(); holes.addAll(Burrow.week(map, DIG)); Overgrowth.week(map, DIG); tickDay += 7; n++; }
        if (n == 0) return "";
        Quests.wild(map);   // TODO 94
        String fell = Burrow.news(map, holes, pi, pj, Burrow.NEWS_KM);
        if (!fell.isEmpty()) tellGm(fell);
        if (tickFile != null) tick.save(tickFile);
        save();
        return n + " week(s) of the world's tick: " + tick.summary();
    }

    /** The GM holds the ground within {@code km} of the party (a guard post): no camp moves or splits into it. */
    static String hold(double km) {
        if (tick == null) return "! no tick on this world map (an older export)";
        int n = tick.hold(pi, pj, km);
        if (tickFile != null) tick.save(tickFile);
        return String.format(Locale.ROOT, "%d sectors within %.1f km held: no camp moves or splits into them", n, km);
    }

    /** The GM clears every raider base within {@code km} of the party (a fight won there): the tick's own clear when there is one. */
    static String clear(double km) {
        if (map == null) return "! no world map";
        for (WorldMap.Src b : map.bases)   // the 232nd: the slaves kept in the camps taken
            if (!b.cleared && b.type.equals("raiders") && map.km(pi, pj, b.i + 0.5, b.j + 0.5) <= km) { String s = Joining.camp(b.key, b.fighters); if (!s.isEmpty()) tellGm("joining: " + s); if (Menus.pl != null) Raids.cleared(Menus.pl, b); }
        if (tick != null) {
            double[] r = tick.clear(pi, pj, km);
            if (tickFile != null) tick.save(tickFile);
            return String.format(Locale.ROOT, "%d raider bases (%.0f fighters) within %.1f km cleared; the region's raiders stay that much fewer, and a group "
                    + "with no base left leaves its ground to whoever moves in (the tick)", (int) r[0], r[1], km);
        }
        int n = 0;
        double f = 0;
        for (int k = 0; k < map.bases.size(); k++) {
            WorldMap.Src b = map.bases.get(k);
            if (b.cleared || !b.type.equals("raiders") || map.km(pi, pj, b.i + 0.5, b.j + 0.5) > km) continue;
            b.cleared = true; cleared.add(k); n++; f += b.fighters;
        }
        save();
        return String.format(Locale.ROOT, "%d raider bases (%.0f fighters) within %.1f km cleared", n, f, km);
    }

    static String command(FalloutakPlugin pl, Player p, String[] a) {
        String arg = a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT);
        boolean gm = p.hasPermission("falloutak.gm");
        switch (arg) {
            case "" -> { menu(pl, p); return null; }
            case "where" -> { return "The party is " + where() + "; " + WorldMap.SEASONS[season] + "; marched today " + Hud.hours(marched) + "."; }
            case "to", "push" -> {
                if (a.length < 2) return "/travel to <place>";
                return go(pl, p, String.join(" ", java.util.Arrays.copyOfRange(a, 1, a.length)), arg.equals("push"), pl.rnd);
            }
            case "round" -> { return goRound(pl, p); }
            case "ambush" -> { return battleMap(pl, p, ambushed() || !allSeen() ? Arena.Mode.AMBUSHED : Arena.Mode.AMBUSH); }
            case "hunt" -> {
                for (Met m : scene) if (m.e.type().equals("sight")) m.hunt = true;
                return anyHostile() ? "The sights are hunted: they join an ambush." : battleMap(pl, p, Arena.Mode.HUNT);
            }
            case "on" -> { return resolved(); }
            case "dig" -> { return dig(pl, p, a.length > 1 ? String.join(" ", java.util.Arrays.copyOfRange(a, 1, a.length)) : ""); }
            case "map", "look" -> { return MapView.viewing(p) ? MapView.back(p) : MapView.look(pl, p); }
            case "depots" -> { return depots(); }
            case "springs" -> { return springs(); }
            case "forage" -> {   // TODO 94 (its buttons: the Travel menu's Forage here)
                String act = a.length > 1 ? a[1].toLowerCase(Locale.ROOT) : "hunt";
                if (!Forage.ACTIVITIES.contains(act)) return "! /travel forage [hunt|gather|scavenge] [hours 1-" + Forage.MAX_HOURS + "]";
                int hrs = 4;
                if (a.length > 2) try { hrs = Integer.parseInt(a[2]); } catch (NumberFormatException e) { return "! /travel forage [hunt|gather|scavenge] [hours 1-" + Forage.MAX_HOURS + "]"; }
                return Forage.forage(pl, p, act, hrs, pl.rnd);
            }
            default -> { }
        }
        if (!gm) return "/travel [where|to <place>|push <place>|round|ambush|hunt|dig [pit|deadfall]|on|map|depots|springs|forage [hunt|gather|scavenge] [hours]]";
        switch (arg) {
            case "table" -> { return String.join("\n", table()); }
            case "attack" -> { return gmAttack(pl); }
            case "feud" -> {
                if (a.length > 1 && a[1].equalsIgnoreCase("clear")) {
                    for (String f : new ArrayList<>(feuds)) if (a.length <= 2 || f.equals(a[2])) Reputation.endFeud(f, "the GM");
                    if (a.length > 2) feuds.remove(a[2]); else feuds.clear();
                    save();
                    return "Feuds: " + (feuds.isEmpty() ? "none" : String.join(", ", feuds));
                }
                if (a.length > 1 && map != null && map.kinds.containsKey(a[1])) { Reputation.feud(a[1], "the GM's feud"); feuds.add(a[1]); save(); }
                return "Feuds (they shoot on sight): " + (feuds.isEmpty() ? "none" : String.join(", ", feuds)) + " · /travel feud <kind> | clear [kind]";
            }
            case "weather" -> {
                if (a.length < 2) return "The weather: " + weather + (weatherSet ? " (set by the GM)" : " (its own)");
                String w = String.join(" ", java.util.Arrays.copyOfRange(a, 1, a.length)).toLowerCase(Locale.ROOT);
                if (w.equals("auto")) { weatherSet = false; dayWeather(p == null ? new Character() : pl.character(p)); save(); return "The weather goes its own way again: " + weather + "."; }
                for (String x : WEATHER) if (x.startsWith(w)) { weather = x; weatherSet = true; save(); return "The weather: " + x + " (until /travel weather auto)."; }
                return "! /travel weather clear|rain|fog|snow|black rain|auto";
            }
            case "air" -> {   // 04 §3.1: the GM's air over the weather's
                if (a.length > 1) air = a[1].equalsIgnoreCase("off") ? Double.NaN : Double.parseDouble(a[1].replace(",", "."));
                save();
                return Double.isNaN(air) ? Weather.on() ? "The air goes with the weather: " + Weather.deg(Weather.at(Weather.today(), 12, Weather.here())) + " at noon today." : "The air: none set (the body counts it comfortable)." : String.format(Locale.ROOT, "The air: %.0f °C.", air);
            }
            case "wild" -> {   // 02e: the team's Wild Wasteland setting
                if (a.length > 1) wildWasteland = a[1].equalsIgnoreCase("on");
                save();
                return "Wild Wasteland: " + (wildWasteland ? "ON (the GM's absurd options)" : "off") + ".";
            }
            case "season" -> {
                if (a.length > 1) for (int k = 0; k < 4; k++) if (WorldMap.SEASONS[k].startsWith(a[1].toLowerCase(Locale.ROOT))) Calendar.to(k, Diplomacy.day());
                save();
                return "The season: " + Calendar.text(Diplomacy.day());
            }
            case "here" -> {
                if (a.length < 2 || !here(String.join(" ", java.util.Arrays.copyOfRange(a, 1, a.length)))) return "! /travel here <place>";
                return "The party is now " + where();
            }
            case "clear" -> { return clear(a.length > 1 ? Double.parseDouble(a[1]) : 3); }
            case "hold" -> { return hold(a.length > 1 ? Double.parseDouble(a[1]) : 3); }
            case "tick" -> {
                if (tick == null) return "! no tick on this world map (an older export)";
                int n = a.length > 1 ? Integer.parseInt(a[1]) : 1;
                for (int k = 0; k < n; k++) tick.step();
                if (tickFile != null) tick.save(tickFile);
                return tick.summary();
            }
            default -> { return "/travel [where|to|push|round|ambush|hunt|dig [pit|deadfall]|on|map|depots|springs|forage [hunt|gather|scavenge] [hours]] · GM: table|season <s>|weather <w>|air <°C>|wild on|off|attack|feud [kind|clear]|here <place>|clear [km]|hold [km]|tick [weeks]"; }
        }
    }

    /** The menu's dig buttons (05d §7c): one for each kind of pit or deadfall he carries, and what is dug already. */
    static void digButtons(FalloutakPlugin pl, Player p, List<Component> lines, List<Ui.Btn> b) {
        if (!dug.isEmpty()) {
            List<String> l = new ArrayList<>();
            for (Dug d : dug) l.add(d.def().name().toLowerCase(Locale.ROOT));
            lines.add(line("Dug on their way: " + String.join(", ", l) + ".", NamedTextColor.GOLD));
        }
        for (String name : diggable(p).keySet()) {
            Data.TrapDef def = Data.TRAPS.get(name);
            b.add(btn((name.equals("Spike pit") ? "Dig a spike pit" : "Set a " + name.toLowerCase(Locale.ROOT)) + " on their way (" + digMinutes(name, pl.character(p)) + " min)",
                    def.min() + "-" + def.max() + " damage, " + (def.effect().equals("fall") ? "in the pit: its next turn lost climbing out" : "knocked down")
                    + "; your " + def.kind() + " " + Math.round(Battle.weaponSkill(pl.character(p), def.kind())) + " against their eyes; "
                    + (anyHostile() ? "half-way to them (where they charge)" : "past the animals (where they run)"),
                    x -> { say(x, dig(pl, x, name)); menu(pl, x); }));
        }
    }

    // ------------------------------------------------------------------ the mineral springs (the 158th)
    /**
     * The 158th (Marek 12-20: *""Mineral water is filled at a spring the GM puts on the map" - please add them based on existing
     * springs."*): the real mineral springs on the world map (`fallout_springs.py`: OpenStreetMap's, a spa's springs one place; none in
     * Vysočina, the Ministry of Health's register lists none there either: the nearest ~80 km from Jihlava). The party fills mineral
     * water (Water III R3) at one it stands by; the base's {@link #FILL_RECIPE} runs only with one within an hour's walk of its home
     * [the distances mine, EXAMPLE].
     */
    static final double SPRING_REACH_KM = 5, SPRING_AT_KM = 0.5;
    static final int FILL_MAX = 20;
    static final String FILL_RECIPE = "fill-at-a-mineral-spring";

    /** The springs, nearest to the sector first. */
    static List<WorldMap.Place> springsBy(double i, double j) {
        List<WorldMap.Place> l = new ArrayList<>();
        if (map == null) return l;
        for (WorldMap.Place q : map.places) if (q.spring()) l.add(q);
        l.sort(Comparator.comparingDouble(q -> map.km(i, j, q.i() + 0.5, q.j() + 0.5)));
        return l;
    }

    /** Why the base cannot fill mineral water (no spring near its home), or null; null for any other recipe. */
    static String springRefusal(Production.Recipe r) {
        if (r == null || !FILL_RECIPE.equals(r.id)) return null;
        WorldMap.Place h = Crews.home();
        if (h == null) return r.name + ": no world map, so no mineral spring is known";
        List<WorldMap.Place> s = springsBy(h.i() + 0.5, h.j() + 0.5);
        if (s.isEmpty()) return r.name + ": no mineral spring on this map";
        double d = map.km(h.i() + 0.5, h.j() + 0.5, s.get(0).i() + 0.5, s.get(0).j() + 0.5);
        if (d <= SPRING_REACH_KM) return null;
        return String.format(Locale.ROOT, "%s: no mineral spring within %.0f km of the base; the nearest is %s, %.0f km (fill it there: Travel)",
                r.name, SPRING_REACH_KM, s.get(0).name(), d);
    }

    /** The spring the party stands by, or null. */
    static WorldMap.Place springHere() {
        if (map == null || Double.isNaN(pi)) return null;
        List<WorldMap.Place> s = springsBy(pi, pj);
        return !s.isEmpty() && map.km(pi, pj, s.get(0).i() + 0.5, s.get(0).j() + 0.5) <= SPRING_AT_KM ? s.get(0) : null;
    }

    /** He fills litres of mineral water at the spring the party stands by (into his pack, what fits). */
    static String fill(Player p, int litres) {
        WorldMap.Place s = springHere();
        if (s == null) return "! no mineral spring here";
        int n = Math.max(1, Math.min(FILL_MAX, litres));
        Map<Integer, ItemStack> left = p.getInventory().addItem(Items.make(Items.storeId("Water", 3, 3, "Mineral water"), n));
        int lost = 0;
        for (ItemStack x : left.values()) lost += x.getAmount();
        return "At " + s.name() + ": " + (n - lost) + " l of mineral water filled (Water III R3)" + (lost > 0 ? "; no room for " + lost + " l" : "") + ".";
    }

    /** The springs the players know of, nearest first. */
    static String springs() {
        if (map == null || Double.isNaN(pi)) return "! no world map";
        List<String> l = new ArrayList<>();
        for (WorldMap.Place q : springsBy(pi, pj)) {
            if (l.size() >= 10) break;
            l.add(String.format(Locale.ROOT, "%s, %.0f km", q.name(), map.km(pi, pj, q.i() + 0.5, q.j() + 0.5)));
        }
        return l.isEmpty() ? "No mineral spring is marked on this map." : "The mineral springs (mineral water, Water III R3), nearest first:\n" + String.join("\n", l);
    }

    /** The salt depots the players know of (09d round 5, Marek: *"mark the depots"*): the road maintenance depots, nearest first. */
    static String depots() {
        if (map == null) return "! no world map";
        List<String> l = new ArrayList<>();
        List<WorldMap.Place> ds = new ArrayList<>();
        for (WorldMap.Place q : map.places) if (q.depot()) ds.add(q);
        ds.sort(Comparator.comparingDouble(q -> map.km(pi, pj, q.i() + 0.5, q.j() + 0.5)));
        for (WorldMap.Place q : ds) l.add(String.format(Locale.ROOT, "%s, %.1f km", q.name(), map.km(pi, pj, q.i() + 0.5, q.j() + 0.5)));
        return l.isEmpty() ? "No salt depot is marked on this map." : "The road maintenance depots (their winter salt: dissolve, settle and boil it down before eating):\n" + String.join("\n", l);
    }

    // ------------------------------------------------------------------ the menu
    /** The 187th: a character's evening at a town's house: he can catch it only from a worker there who has it; the GM hears what passed. */
    private static void townHouse(FalloutakPlugin pl, Player p, String town, boolean own) {
        Venereal.Town t = pl.townHouse(town);
        if (t == null || t.pop.laws.getOrDefault("brothel", "free").equals("banned")) { say(p, "! " + town + " has no such house: its law bans them."); menu(pl, p); return; }
        boolean safe = own && Meds.take(p, "Condoms", 1) == 1 || t.pop.laws.getOrDefault("brothel", "free").equals("licensed");
        String r = Venereal.visit(t.b, null, pl.character(p), safe, pl.rnd);
        Venereal.save();
        say(p, "You spend the evening in " + town + ".");
        Menus.tellGm(p.getName() + " at the brothel of " + town + (safe ? " (a condom)" : " (no condom)") + ": " + r);
        menu(pl, p);
    }

    /** "Tom walks on a bad leg: the party goes at half its pace." */
    static String slowText(Pace s) { return s.why() + (s.f() <= 0 ? "." : ": the party goes at " + (Math.abs(s.f() - 0.5) < 0.005 ? "half" : Math.abs(s.f() - 0.25) < 0.005 ? "a quarter of" : Math.round(100 * s.f()) + " % of") + " its pace."); }

    /** The weather and what his clothes make of it: walking and lying still. */
    static void airLines(Character c, List<Component> lines) {
        double t = c.outside ? c.airTemp() : !Double.isNaN(air) ? air : Weather.on() ? Weather.at(epoch(c), c.hourOfDay(), Weather.here()) : Double.NaN;
        if (Double.isNaN(t)) { lines.add(line("The weather: " + weather + ".", NamedTextColor.GRAY)); return; }
        lines.add(line("The weather: " + (Double.isNaN(air) ? Weather.text(epoch(c), c.hourOfDay(), Weather.here()) : weather + ", " + Weather.deg(air)) + (fire ? "; your fire burns" : "") + (c.place == Places.OPEN || Double.isNaN(t) || !c.outside ? "" : "; here " + Places.shelterText(c.place) + " " + Weather.deg(t)) + ".", NamedTextColor.GRAY));
        int[] cf = c.comfort();
        int walk = Rules.ACT_SHIFT.get("walk");
        double low = Double.isNaN(air) ? Weather.day(epoch(c)).lo() + Weather.here() + (fire ? Weather.FIRE_C : 0) : air;
        lines.add(line("Dressed as you are, you are warm enough walking down to " + Weather.deg(cf[0] - walk) + ", resting down to " + Weather.deg(cf[0]) + (t > cf[1] - walk ? "; too warm to march over " + Weather.deg(cf[1] - walk) : "") + ".",
                t < cf[0] - walk || t > cf[1] ? NamedTextColor.RED : low < cf[0] || t > cf[1] - walk ? NamedTextColor.YELLOW : NamedTextColor.GRAY));
    }

    static void menu(FalloutakPlugin pl, Player p) {
        if (Held.is(pl, p)) { Held.menu(pl, p); return; }   // 292
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        Places.follow(p);   // TODO 74: the banner where he walked to on a local map
        if (map != null) Tribute.tick(pl);   // 34th: the protected towns' weeks, a raid answered by coming
        if (map == null) {
            lines.add(line("No world map is loaded: worldmap.json (fallout_danger_sim.py --export) belongs in the plugin's folder.", NamedTextColor.RED));
            Menus.menu(p, "Travel", lines, b, Menus::actions);
            return;
        }
        Character c = pl.character(p);
        if (c.day() != marchDay) { marchDay = c.day(); marched = 0; }
        if (Strange.dark(c)) {   // TODO 84: the crystal's price
            lines.add(line("Your Pip-Boy's map is dark today: the crystal on your belt fills it with stations. Tomorrow it may be back; another of the party can lead, or take the crystal off your belt.", NamedTextColor.RED));
            Menus.menu(p, "Travel", lines, b, Menus::actions);
            return;
        }
        lines.add(line("The party (you and the players within " + (int) PARTY_BLOCKS + " blocks) is " + where() + ".", NamedTextColor.WHITE));
        Lessons.travel(pl, p, lines, b);   // TODO 301
        Component water = Waters.line();   // TODO 94
        if (water != null) lines.add(water);
        String scout = Feats.scout(party(p).stream().map(pl::character).toList());   // TODO 59
        if (!scout.isEmpty()) lines.add(line(scout, NamedTextColor.GREEN));
        Company.lines(pl, p, lines);   // the 216th: who is with him and what they need
        String air = Feats.any(party(p).stream().map(pl::character).toList(), "Radio Ham") || party(p).stream().anyMatch(q -> Strange.has(pl.character(q), "Crystal")) ? Hack.heard(map, pi, pj) : "";   // the 214th; TODO 84: the crystal
        if (!air.isEmpty()) lines.add(line(air, NamedTextColor.GREEN));
        dayWeather(c);
        lines.add(line(c.timeText() + " · " + Calendar.text(Diplomacy.day()) + " · marched today " + Hud.hours(marched) + " of 8 h", NamedTextColor.GRAY));
        airLines(c, lines);
        List<Character> party = party(p).stream().map(pl::character).toList();
        Vehicles.Ride with = Vehicles.ride(pl.production, party);
        Pace slow = with != null && with.rides() ? new Pace(1, "") : slowest(party, (with == null ? 0 : with.load()) + Training.packs(pl.production, null) + Programs.packs(pl.roster.pop));   // TODO 75
        if (!slow.why().isEmpty()) lines.add(line(slowText(slow), NamedTextColor.RED));
        if (Arena.current != null && !Arena.current.over && Arena.current.talk != null && p.hasPermission("falloutak.gm"))
            b.add(btn("GM: they attack now", "the talk on the battle map goes wrong at once: they act first (09d round 5)", x -> { say(x, gmAttack(pl)); }));
        if (!Loot.bodies.isEmpty())
            b.add(btn("The field: " + Loot.bodies.size() + " bod" + (Loot.bodies.size() == 1 ? "y" : "ies"), "search, butcher (Survival), treat or take samples (Medicine)",
                    x -> Loot.menu(pl, x)));
        Bees.openButton(pl, p, b);   // RULED 12-03 (2): the beaten hive's queen
        Burrow.button(pl, p, b);   // TODO 77: the molehills of a Krtek beaten here
        Overgrowth.here(pl, p, lines, b);   // TODO 77: a dam, a dying forest
        Roost.button(pl, p, b);   // TODO 77: the Pirates' messenger over them
        if (scene.isEmpty()) Music.townButton(pl, p, b, x -> menu(pl, x));   // TODO 52: busking
        Vehicles.travel(p, lines, b);   // TODO 82: drive on, take or leave one
        if (!scene.isEmpty()) {
            lines.add(line("On the " + sceneTerrain + ":", NamedTextColor.GRAY));
            for (Met m : scene)
                lines.add(line((m.hostile() ? (m.seen ? "Spotted in time: " : m.glimpsed ? "Glimpsed (only to go round): " : "AMBUSH: ") : m.hunt ? "Hunted: " : "Encounter: ") + m.e.text(),
                        m.hostile() ? NamedTextColor.RED : m.hunt ? NamedTextColor.GOLD : NamedTextColor.YELLOW));
            if (ambushed()) b.add(btn(woken() ? "To the battle map: you are awake" : "To the battle map: they act first", woken() ? "an alarm woke you (" + sceneTerrain + "): you in cover, the quicker first" : "an ambush on you (" + sceneTerrain + "): every hostile group of the scene", x -> { say(x, battleMap(pl, x, Arena.Mode.AMBUSHED)); }));
            else if (anyHostile() && !allSeen()) {
                b.add(btn("Go round them", "Survival +" + AVOID_BONUS + " (09d round 6): only the Survival check's XP, to your scout (06b §3)", x -> { say(x, goRound(pl, x)); menu(pl, x); }));
                double hand = scouting(partyOf(pl, p)), ch = jumpChance(hand);
                b.add(btn("Get the jump on them (" + Math.round(ch) + " %)", "Survival " + Math.round(hand) + " against the spotting's difficulty (" + diffs() + "): a roll; done, you may talk to them or ambush them; failed, they act first", x -> { say(x, jump(pl, x, pl.rnd)); menu(pl, x); }));
                b.add(btn("Face them: they act first", "seen too late to take position (" + sceneTerrain + ")", x -> { say(x, battleMap(pl, x, Arena.Mode.AMBUSHED)); }));
            }
            else if (anyHostile()) {
                b.add(btn("Go round them", "unseen: only the Survival check's XP, to your scout (06b §3)", x -> { say(x, goRound(pl, x)); menu(pl, x); }));
                for (Met m : scene) if (m.hostile() && Talks.talks(m))
                    b.add(btn("Talk to " + m.e.kind().name(), "on the battle map: one of you speaks, Rhetorics against " + Talks.COSTLY
                            + " (they came to fight; a bribe, a name eases it; under it a roll); the rest get into position; talked down = their full kill XP",
                            x -> Talks.speakerMenu(pl, x, m)));
                digButtons(pl, p, lines, b);
                b.add(btn("Ambush them", "the battle map (" + sceneTerrain + "): you in cover, YOU act first" + (anyHunted() ? "; the hunted animals too" : ""),
                        x -> { say(x, battleMap(pl, x, Arena.Mode.AMBUSH)); }));
            }
            for (Met m : scene) if (m.e.type().equals("talk") || m.e.type().equals("trade"))
                b.add(btn((m.e.type().equals("trade") ? "Trade with " : "Talk with ") + m.e.kind().name(),
                        m.e.type().equals("trade") ? "barter: their wares for your goods" : Talks.raiderKind(m.e.kind()) ? "they want a toll" : "news of the roads",
                        x -> Talks.talkMenu(pl, x, m)));
            for (Met m : scene) Minds.button(pl, p, m, lines, b);   // TODO 77: a thinking robot among them
            for (Met m : scene) Joining.road(pl, p, m, b);   // the 232nd: would one of them join us
            for (Met m : scene) if ((m.e.type().equals("talk") || m.e.type().equals("trade")) && !m.hostile())   // 34th: tribute on the road
                b.add(btn("Demand tribute of " + m.e.kind().name(), "your strength as your best speaker shows it against theirs: a toll at 1x, a quarter at 2x, all at 10x; "
                        + "under 1x a fight", x -> Tribute.menu(pl, x, m)));
            for (Met m : scene) if (m.e.type().equals("sight") && Talks.talks(m))   // TODO 77: the alpha's parley, a lucid Jóžin's bargain
                b.add(btn((Talks.alphaKind(m.e.kind()) ? "Talk with the alpha: " : "Bargain with a Jóžin: ") + m.e.kind().name(),
                        Talks.alphaKind(m.e.kind()) ? "it knows what prowls round its ground" : "one of them is not feral: it holds out a find",
                        x -> Talks.beastMenu(pl, x, m)));
            for (Met m : scene) if (Bees.colony(m) && !m.hostile()) Bees.buttons(pl, p, m, b);   // RULED 12-03 (2): a colony's drones and queen
            for (Met m : scene) if (Dream.frogs(m) && !m.hostile()) Dream.buttons(pl, p, m, b);   // RULED 12-04 (1): catch a dream frog
            for (Met m : scene) if (Geese.geese(m) && !m.hostile()) Geese.buttons(pl, p, m, b);   // RULED 12-04 (2): catch a guard goose
            for (Met m : scene) if (!m.hostile()) Taming.buttons(pl, p, m, b);   // RULED 12-08 (7): catch a wild animal alive
            for (Met m : scene) if (m.e.type().equals("sight"))
                b.add(btn((m.hunt ? "Do not hunt: " : "Hunt: ") + m.e.kind().name(), "a sight turned into a hunt: it runs unless it is the hostile kind"
                        + (anyHostile() ? " (it joins the ambush)" : ""), x -> { m.hunt = !m.hunt; menu(pl, x); }));
            if (!anyHostile() && anyHunted()) digButtons(pl, p, lines, b);
            if (!anyHostile() && anyHunted()) b.add(btn("Hunt now", "the battle map (" + sceneTerrain + "): you downwind, you act first", x -> { say(x, battleMap(pl, x, Arena.Mode.HUNT)); }));
            b.add(btn(anyHostile() ? "It is over (the GM ran it)" : "Done (go on)", "the encounter is played out: the way is free", x -> { say(x, resolved()); menu(pl, x); }));
            if (!dest.isEmpty() && !anyHostile()) b.add(btn("Then on to " + dest, "after the encounter", x -> { say(x, resolved()); say(x, go(pl, x, dest, false, pl.rnd)); menu(pl, x); }));
        } else {
            Tracks.buttons(pl, p, lines, b);   // the 231st: the animals' trails
            if (!fire) b.add(btn("Make a fire", "an hour to gather wood; then all who rest here are up to " + Math.round(Weather.FIRE_C) + " °C warmer and their feet dry, until you go on",
                    x -> { say(x, light(pl, x, pl.rnd)); menu(pl, x); }));   // 04 §2
            b.add(btn("Camp here", "the night on the road: who keeps watch, your alarms round the camp, how long; something may come upon you", x -> Bivouac.menu(pl, x)));   // 290
            b.add(btn("Forage here", "hours where you stand: hunt and fish, gather plants and herbs, or scavenge (Survival); "
                    + "something may come upon you", x -> Forage.menu(pl, x)));   // TODO 94
            b.add(btn("Crews from the base (" + Crews.crews.size() + " out)", "send a group's idle people to forage or scavenge at a "
                    + "place for days, or call them back", x -> Crews.menu(pl, x)));   // TODO 95
            b.add(btn("Trade routes (" + Caravans.routes.size() + ")", "caravans of a group's people from the base: their towns, what they sell and buy "
                    + "at what price, how often", x -> Caravans.menu(pl, x)));   // TODO 113
            String casino = Casino.here();   // 0.259.0 (28th): a casino in the hubs
            if (casino != null) b.add(btn("The casino at " + casino, "the house's games for 9 mm rounds: the wheel, blackjack, craps, the old slot machines",
                    x -> Casino.menu(pl, x)));
            WorldMap.Place tw = Barter.town();   // 0.258.0 (28th): market research 100 finds the town's producers
            if (tw != null && !tw.name().equals(Crews.home() == null ? "" : Crews.home().name())) Joining.town(pl, p, tw.name(), b);   // the 232nd
            if (tw != null) Raids.town(pl, p, tw, b);   // 285
            if (tw != null) {   // the 187th: a town's own house
                Stall.button(pl, tw.name(), b);   // 121 (c)
                b.add(btn("An evening at the brothel of " + tw.name(), "no questions asked there", x -> townHouse(pl, x, tw.name(), false)));
                if (Meds.opened(p, "Condoms") > 0 || Meds.count(p, "Condoms") > 0)
                    b.add(btn("The same, with a condom of your own", "one of the box; the risk × 0.2", x -> townHouse(pl, x, tw.name(), true)));
            }
            if (tw != null && !Caravans.routes.isEmpty() && !tw.name().equals(Crews.home() == null ? "" : Crews.home().name())) Bribe.button(pl, p, "leader:" + tw.name(), "the leader of " + tw.name(), lines, b, x -> menu(pl, x));
            if (tw != null && !Caravans.routes.isEmpty() && !tw.name().equals(Crews.home() == null ? "" : Crews.home().name()))
                b.add(btn("The leader of " + tw.name(), "a deal for your trade routes: " + Math.round(100 * Caravans.AGREED_TAX) + " % on its market, not an outsider's "
                        + Math.round(100 * Tolls.tax(tw.name())) + " % this week (Rhetorics and Economy " + Caravans.DEAL_SKILL + ", one of you or two)", x -> {
                            List<Character> cs = new ArrayList<>();   // 29th: both skills, each may be another's
                            for (Player q : party(x)) cs.add(pl.character(q));
                            say(x, Caravans.deal(pl, cs, tw.name()));
                            menu(pl, x);
                        }));
            if (tw != null && !tw.name().equals(Crews.home() == null ? "" : Crews.home().name()))   // 34th: protection for a tax of its produce
                b.add(btn((Tribute.protection(tw.name()) != null ? "Your protection of " : "Protection for ") + tw.name(), "a weekly tax of its produce for your protection: "
                        + "the bigger the tax, the less they like you and the sooner you must answer a raid", x -> Tribute.townMenu(pl, x, tw.name())));
            String post = Caravans.postHere();   // 0.269.0 (33rd): a power's local leader at its post may give a route a pass
            if (post != null && !Caravans.routes.isEmpty())
                b.add(btn("The post of " + Caravans.powerName(post), "a pass for one of your routes: his patrols let your caravans by for "
                        + Math.round(100 * Caravans.PASS_SHARE) + " % of the route's sales, not a toll at every meeting (for a route that brings a lacking good)",
                        x -> Caravans.passMenu(pl, x, post)));
            if (tw != null && c.skill("Economy") >= Barter.RESEARCH_PRODUCER && !Barter.produced(Barter.landHere()).isEmpty())
                b.add(btn("The producers near " + tw.name(), "market research (Economy " + Barter.RESEARCH_PRODUCER + "): who makes "
                        + String.join(", ", Barter.produced(Barter.landHere())) + " here; they sell in bulk, at the producer's price", x -> pl.barter.producersMenu(x)));
            int[] here = cell(pi, pj);
            if (safeAt(here[0], here[1], c.day()))
                lines.add(line("The area round you is cleared: nobody working here is attacked.", NamedTextColor.GREEN));
            else {
                List<WorldMap.Src> res = residents();
                b.add(btn("Clear the area" + (res.isEmpty() ? "" : " (" + res.size() + " lair" + (res.size() == 1 ? "" : "s") + " within " + CLEAR_KM + " km)"),
                        res.isEmpty() ? "nothing hostile lives here: clear at once for " + CLEAR_DAYS + " days"
                                : "attack all that lives within " + CLEAR_KM + " km on the battle map, you first; won, nobody working here is attacked for " + CLEAR_DAYS + " days",
                        x -> { say(x, clearArea(pl, x)); if (Arena.current == null) menu(pl, x); }));   // RULED 12-02 (7)
            }
            if (Ravens.here())   // TODO 77, 12-04 (9): the ravens' nests in the area
                b.add(btn("Take down the raven nests", "the nests within " + Txt.f(Ravens.REACH_KM) + " km (" + NESTS_HOURS + " hours): no raven "
                        + "circles over or pecks the lone ones here for " + NESTS_DAYS + " days", x -> { say(x, takeDownNests(pl, x)); menu(pl, x); }));
            else lines.add(line("No ravens nest within " + Txt.f(Ravens.REACH_KM) + " km: their nests were taken down.", NamedTextColor.GRAY));
            WorldMap.Place spring = springHere();   // the 158th
            if (spring != null)
                b.add(btn("Fill mineral water at " + spring.name(), "Water III R3 into your pack, up to " + FILL_MAX + " l", x -> Menus.ask(x,
                        "Mineral water", "At " + spring.name() + ": how many litres?",
                        List.of(Ui.In.numberRange("l", Component.text("Litres"), 1, FILL_MAX).step(1).initial(10).build()),
                        Menus.form("Fill", "into your pack", (v, y) -> { say(y, fill(y, Math.round(v.getFloat("l")))); menu(pl, y); }), y -> menu(pl, y))));
            List<WorldMap.Place> near = new ArrayList<>(map.places);
            near.sort(Comparator.comparingDouble(q -> map.km(pi, pj, q.i() + 0.5, q.j() + 0.5)));
            int shown = 0, depots = 0, springs = 0;
            for (WorldMap.Place q : near) {
                double d = map.km(pi, pj, q.i() + 0.5, q.j() + 0.5);
                if (d < 0.5) continue;
                if (q.depot() ? ++depots > 3 : q.spring() ? ++springs > 3 : ++shown > 14) continue;
                b.add(btn(String.format(Locale.ROOT, "To %s (%.1f km)", q.name(), d), q.depot() ? "a road maintenance depot: its winter salt (a scavenging target); a roll every 4 hours"
                        : q.spring() ? "a mineral spring: fill mineral water there (Water III R3); a roll every 4 hours"
                        : "set out: a roll every 4 hours; at most 8 hours a day", x -> { say(x, go(pl, x, q.name(), false, pl.rnd)); menu(pl, x); }));
            }
            if (marched >= MARCH_H - 1e-9 && !dest.isEmpty())
                b.add(btn("Push on to " + dest, "past the day's 8 hours (sleep debt, part 4)", x -> { say(x, go(pl, x, dest, true, pl.rnd)); menu(pl, x); }));
        }
        WorldMap.Unique in = Places.under();   // TODO 74: the local map under the banner
        boolean road = Places.road.contains(p.getUniqueId());
        if (road) lines.add(line("You are on the road, over the world map: click a place to go there" + (in == null ? "." : ", or " + in.name() + " to go in."), NamedTextColor.AQUA));
        if (in != null && scene.isEmpty() && !in.world().equals(p.getWorld().getName()) && Maps.there(in.world()))
            b.add(btn("Go into " + in.name(), "the place itself, on foot, a block a metre: the whole party", x -> { String r = Places.enter(pl, x); say(x, r.isEmpty() ? "! nobody to go in" : r); }));
        if (road) { }
        else if (MapView.viewing(p)) b.add(btn("Back from the world map", "to where you were", x -> { say(x, MapView.back(x)); menu(pl, x); }));
        else b.add(btn("Look at the world map", "Arag's Czechia, ~28 m a block: up over your party's banner, flying", x -> { say(x, MapView.look(pl, x)); }));
        if (p.hasPermission("falloutak.gm")) {
            b.add(btn("GM: the area's table", "who is here, by share and type (the hidden camps' too)", x -> { say(x, String.join("\n", table())); menu(pl, x); }));
            b.add(btn("GM: season " + WorldMap.SEASONS[season], "the seasons turn with the days; this jumps the calendar to the next one's first day", x -> { Calendar.to(season + 1, Diplomacy.day()); save(); menu(pl, x); }));
            b.add(btn("GM: the weather", "the days to come; the weather and the temperature by your word, or its own way again", x -> weatherMenu(pl, x)));   // TODO 23
            b.add(btn("GM: clear 3 km", "every raider base within 3 km of the party is gone (a fight won there)", x -> { say(x, clear(3)); menu(pl, x); }));
            if (tick != null) {
                b.add(btn("GM: hold 3 km", "a guard post: no camp moves or splits into the ground within 3 km", x -> { say(x, hold(3)); menu(pl, x); }));
                b.add(btn("GM: a week of the tick", "the camps move, grow, split and join, the creatures breed and die (09d §6)", x -> {
                    tick.step(); if (tickFile != null) tick.save(tickFile); say(x, tick.summary()); menu(pl, x); }));
            }
        }
        Menus.menu(p, "Travel: the world map", lines, b, Menus::actions);
    }

    // ------------------------------------------------------------------ the GM's weather (TODO 23)
    static void weatherMenu(FalloutakPlugin pl, Player g) {
        if (!g.hasPermission("falloutak.gm")) return;
        Character c = pl.character(g);
        dayWeather(c);
        List<Component> lines = new ArrayList<>();
        lines.add(line("The weather: " + weather + (weatherSet ? " (your word)" : " (its own)") + "; the air: " + (Double.isNaN(air) ? "the weather's" : Weather.deg(air) + " (your word)") + ".", NamedTextColor.WHITE));
        if (Weather.on()) {
            double o = Weather.here();
            for (long k = 0, e = epoch(c); k < 10; k++) {
                Weather.Day d = Weather.day(e + k);
                lines.add(line(java.time.LocalDate.ofEpochDay(e + k).format(java.time.format.DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH)) + ": " + Weather.kind(e + k, o) + ", " + Math.round(d.lo() + o) + " to " + Weather.deg(d.hi() + o), NamedTextColor.GRAY));
            }
        }
        List<Ui.Btn> b = new ArrayList<>();
        b.add(btn("Set it", "until you let it go its own way", x -> Menus.ask(x, "The weather", "What you set holds everywhere until you let it go.",
                List.of(Menus.choice("w", "The weather", List.of(WEATHER)), Ui.In.bool("t", Component.text("The temperature too")).initial(!Double.isNaN(air)).build(),
                        Ui.In.numberRange("c", Component.text("°C, day and night"), -40, 45).step(1f).initial((float) Math.max(-40, Math.min(45, Math.round(Double.isNaN(air) ? 5 : air)))).width(300).build()),
                Menus.form("Set", "for everyone", (v, y) -> {
                    weather = v.getText("w");
                    weatherSet = true;
                    air = Boolean.TRUE.equals(v.getBoolean("t")) ? Math.round(v.getFloat("c")) : Double.NaN;
                    save();
                    weatherMenu(pl, y);
                }), y -> weatherMenu(pl, y))));
        if (weatherSet || !Double.isNaN(air)) b.add(btn("Let it go its own way", "the simulated weather again", x -> { weatherSet = false; air = Double.NaN; dayWeather(pl.character(x)); save(); weatherMenu(pl, x); }));
        Menus.menu(g, "The weather", lines, b, x -> menu(pl, x));
    }
}
