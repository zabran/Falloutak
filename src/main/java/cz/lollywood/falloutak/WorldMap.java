package cz.lollywood.falloutak;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.Reader;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Part 9d, the area's danger (`09d-BASES-DANGER.md`; Marek, part 9 round 2: *"I think we should rather simulate it based on were could
 * by our enemies (which ones, how many), creatures and the environmental danger."*): the world map of the region round Jihlava on ARAG'S
 * sectors (16 x 16 blocks of his Czechia), its bases (the raider groups' seats and HIDDEN camps, the small bands, the patrols) and the
 * creatures' lairs, written by `LollyWood-Lore/_tools/fallout_danger_sim.py --export` into the plugin's data folder as
 * {@code worldmap.json}. It is never in the jar or the public repository: the camps are hidden from the players.
 * <p>
 * A sector's encounter table is computed from the bases and lairs exactly as the simulation does: a base's parties out (fighters x the
 * share out a day / the party x 8 hours / 12) spread over its reach by e^(−d / (reach/2)), a lair's groups over their home range; a
 * party on foot meets them by ecology's GAS MODEL (meetings an hour = density x 2 x the meeting distance x the relative speed); each
 * kind's meetings are a FIGHT by its hostile share, else its peaceful type (TALK, TRADE, SIGHT; round 1: *"Peaceful meetings - yes,
 * lets give all encounter types."*); a sight at night needs half the distance.
 */
final class WorldMap {
    /** The terrains by their code; `09j` I2: v6's sea (4), never walked onto (no boats yet). */
    static final String[] TERRAIN = {"field", "road", "forest", "town", "sea"};
    static final String[] SEASONS = {"winter", "spring", "summer", "autumn"};

    /**
     * A kind of danger. {@code sneak} = a typical member's Sneak (the group's worst is lower: {@link Travel#worstSneak}), {@code stealth} = the share of its hostile meetings in
     * which it does (a raider ambush, a hunting predator), {@code notice} = its senses, its own check against the party (09d round 6:
     * an older export without it notices always), {@code loud} = how much easier it is to see and hear when it does not (a
     * caravan's carts, an engine, a herd) (09d round 5, Marek 11-24: *"the check should go counter to enemy stealth check, if the enemy
     * is trying for stealth. Without stealth, it should instead check how much visible and audible the target is."*) [every number of the
     * export's mine, EXAMPLE].
     */
    /**
     * TODO 93 (Marek 11-30: *"add more armors to make them look more like specific kind"*): a kind's look on its people's models: its
     * armour trim (Minecraft's pattern and material; the set's own material and dye still show what protects) and its own outfits of
     * the catalogue's sets in place of its statblock's (empty = the statblock's). From the export's kinds (`"look"`); the map is
     * private, so who wears what stays off the public repository.
     */
    /** The 171st (*"factions have a few faction-specific pieces of armor (and rest have these marks). These should pass as the disguise
     *  automatically"*): {@code own} the sets only its people wear (the export's {@code "own"}, filled with each faction's data, `06d`). */
    record Look(String trimPattern, String trimMaterial, List<List<String>> wears, List<String> skins, List<String> own) {
        Look(String trimPattern, String trimMaterial, List<List<String>> wears, List<String> skins) { this(trimPattern, trimMaterial, wears, skins, List.of()); }

        /** Its mark on a piece ("pattern:material"), "" without a trim. */
        String mark() { return trimPattern == null || trimMaterial == null ? "" : trimPattern + ":" + trimMaterial; }

        /** The kind's skins: pictures in our pack (`textures/entity/people/<name>.png`, `tools/paint_skins.py`), one drawn a man. */
        static Look parse(JsonObject o) {
            String tp = null, tm = null;
            if (o.has("trim")) { JsonArray t = o.getAsJsonArray("trim"); tp = t.get(0).getAsString(); tm = t.get(1).getAsString(); }
            List<List<String>> wears = new ArrayList<>();
            if (o.has("wears"))
                for (JsonElement e : o.getAsJsonArray("wears")) {
                    List<String> outfit = new ArrayList<>();
                    for (JsonElement s : e.getAsJsonArray()) outfit.add(s.getAsString());
                    wears.add(List.copyOf(outfit));
                }
            List<String> skins = new ArrayList<>(), own = new ArrayList<>();
            if (o.has("skins")) for (JsonElement e : o.getAsJsonArray("skins")) skins.add(e.getAsString());
            if (o.has("own")) for (JsonElement e : o.getAsJsonArray("own")) own.add(e.getAsString());
            return new Look(tp, tm, List.copyOf(wears), List.copyOf(skins), List.copyOf(own));
        }
    }

    /** `09j` I3: a big faction's kind's figures, the statblocks its map lists ("kit": a+b+c), by the kind's key; a group draws from them
     *  ({@link Arena#mix}, {@link Arena#kitFor}). Filled as maps load. */
    static final Map<String, String[]> KITS = new java.util.concurrent.ConcurrentHashMap<>();

    record Kind(String key, String name, double day, double night, double hostile, double[] season, String peace, double group,
                double range, double hp, int party, int sneak, double stealth, int loud, int notice) {
        Kind(String key, String name, double day, double night, double hostile, double[] season, String peace, double group, double range, double hp, int party) {
            this(key, name, day, night, hostile, season, peace, group, range, hp, party, 0, 0, 0, 100);
        }
        /** The people (09d round 6: they never attack first without a feud); the creatures' peaceful meeting is a sight. */
        boolean people() { return !peace.equals("sight"); }
    }

    /** A base or a lair; a base can be cleared (the players or a group took it). The weekly tick ({@link Tick}) moves, grows, splits and
     *  joins them, so where they are and how many is theirs to change. */
    static final class Src {
        final String key, group, type;
        String kind;
        int i, j;
        double fighters, animals, party, reach;
        final boolean hidden, lair;
        boolean cleared;
        /** The tick's: a seat's fighters at the start, the week it last moved, a lair's cap and whether it is a lone boss. */
        double start, cap;
        int moved = -99;
        boolean boss, gone;
        /** `09j` H: the food economy it belongs to (0 the district's box, 1 the region round it; -1 not yet set): where it stood at the
         *  start, a camp split from it the same. */
        int eco = -1;
        /** `09j` I1: a region community's patrol follows its community's course: its living at 15 years over at 2 (NaN: none). */
        double r15 = Double.NaN;
        /** TODO 268: a camp that lies nowhere twice: the stops of its year's round (i, j, i, j, ...; the first where it winters), {@link Tick#ride}; null: a camp as any. */
        int[] round;
        Src(String key, String kind, String group, String type, int i, int j, double fighters, double animals, double party, double reach,
            boolean hidden, boolean lair) {
            this.key = key; this.kind = kind; this.group = group; this.type = type; this.i = i; this.j = j; this.fighters = fighters;
            this.animals = animals; this.party = party; this.reach = reach; this.hidden = hidden; this.lair = lair; this.start = fighters;
        }
        Src copy() {
            Src c = new Src(key, kind, group, type, i, j, fighters, animals, party, reach, hidden, lair);
            c.cleared = cleared; c.start = start; c.cap = cap; c.moved = moved; c.boss = boss; c.eco = eco; c.r15 = r15; c.round = round;
            return c;
        }
    }

    /** The weekly tick's data (`fallout_danger_sim.py --export`'s "tick"): absent in an older export. */
    static final class TickData {
        double startYear, grow, starve, loss, moveBelow, opportunity, k, hunt, campableScale, bandableScale, habScale;
        int moveEvery, campMin, campMax, bandMin, bandMax;
        double[][] record, alive;
        final java.util.Set<String> ghouls = new java.util.HashSet<>();
        final List<String> groups = new ArrayList<>();
        /** A creature's habitats (weights), group, births (week, growth), winter loss, dispersal (km); TODO 77: the share of its habitat
         *  it holds on clean, light, medium and heavy ground (the deer die of radiation; all of it when the export gives none). */
        record Creature(Map<String, Double> hab, double group, int birthWeek, double growth, double winterLoss, double disp, double[] ground) {
            Creature(Map<String, Double> hab, double group, int birthWeek, double growth, double winterLoss, double disp) {
                this(hab, group, birthWeek, growth, winterLoss, disp, new double[]{1, 1, 1, 1});
            }
            double fit(int ground) { return ground < 0 || ground >= this.ground.length ? 1 : this.ground[ground]; }
        }
        /** The kinds the living hunt round their places (TODO 77: the food animals too; an older export: the three dangers). */
        final java.util.Set<String> hunted = new java.util.HashSet<>(List.of("boar", "dogs", "wolves"));
        final Map<String, Creature> creatures = new LinkedHashMap<>();
        int[] pi, pj;
        double[] pop;
        /** `09j` I1: each place's living at 15 years over at 2, a region community on its own course (negative: the district's
         *  curve); null in a map without the region. */
        double[] r15;
        byte[] own, campable, bandable;
        final Map<String, byte[]> hab = new LinkedHashMap<>();
        /** `09j` G: where the full detail stands, a sector a bit (the first the high bit); null = everywhere (a map without a coarse
         *  layer). Outside it the coarse layer has the creatures: the tick founds no lair there (it would count twice). */
        byte[] detail;
        boolean detailAt(int k) { return detail == null || (detail[k >> 3] >> (7 - (k & 7)) & 1) != 0; }
        /** TODO 140 (77th, 78th: *"due to the patrols, the bases should get iradicated, if they get too close to roads or human
         *  habitats"*; 79th: only the Union and Ukraine have the power, the League eradicates everything): km to what is watched (the
         *  Union's and Ukraine's cores and the League's land whole, the roads and towns aligned with the Union or Ukraine), a byte a sector
         *  in {@code watchedStep} km; null = none on the map. */
        byte[] watched;
        double watchedStep = 0.5;
        double watchedAt(int k) { return watched == null ? Double.MAX_VALUE : (watched[k] & 0xff) * watchedStep; }
    }

    TickData tick;

    /** A place to travel to: a town ({@code kind} "town"), or a road maintenance depot with its winter salt ("depot", 09d round 5: *"mark the
     *  depots"*), {@code note} the GM's line (its salt, who holds it); {@code people} the living its market serves (31st: the market's
     *  size by them; 0 unknown). */
    record Place(String name, int i, int j, String kind, String note, int people) {
        Place(String name, int i, int j) { this(name, i, j, "town", "", 0); }
        Place(String name, int i, int j, String kind, String note) { this(name, i, j, kind, note, 0); }
        boolean depot() { return kind.equals("depot"); }
        /** The 158th: a real mineral spring (`fallout_springs.py`, OpenStreetMap's), where mineral water is filled. */
        boolean spring() { return kind.equals("spring"); }
    }

    /**
     * A UNIQUE LOCATION MAP (09d round 5, Marek 11-24: *"if it is near/on some unique location map, it should instead happen on the full
     * unique map"*): a 1:1 world (Jihlava from OpenStreetMap by Arnis) over the sectors (i0..i1, j0..j1), its blocks from a sector by the
     * export's affine fit (x = x0 + xi i + xj j, z the same), and how near (km) still counts as on it.
     */
    record Unique(String name, String world, double i0, double i1, double j0, double j1, double x0, double xi, double xj, double z0, double zi,
                  double zj, int size, double nearKm) {
        double x(double i, double j) { return x0 + xi * i + xj * j; }
        double z(double i, double j) { return z0 + zi * i + zj * j; }
    }

    /** A kind's meetings an hour at a sector: those that are a fight, and the peaceful ones (of its peaceful type). */
    record Row(Kind kind, double fight, double peace) { double all() { return fight + peace; } }

    /** What the roll met: the kind, the type (fight, talk, trade, sight) and how many. */
    record Encounter(Kind kind, String type, int count) {
        String text() {
            return switch (type) {
                case "fight" -> count + " × " + kind.name() + ": hostile";
                case "talk" -> count + " × " + kind.name() + ": they want to talk (a toll, a parley, news)";
                case "trade" -> kind.name() + " (" + count + "): they trade";
                default -> kind.name() + " (" + count + "): seen, not attacking (hunt it, or keep away)";
            };
        }
    }

    final int w, h;
    /** The box's corner in Arag's 1280 x 624 sectors (x, y): where the world map lies on his world (MapView). */
    final int bx0, by0;
    final double ex, ey, area, mover, outShare, hoursOut, nightSight, traders;
    final byte[] terrain, ground, road16;
    /** TODO 94, the forage action: a sector's share under water (Arag's River layer: rivers and ponds) and of villages (his Low Density
     *  Residential), 0-16; null in an older export (no fish, no hens). */
    final byte[] river16, village16;
    final Map<String, Double> speed = new HashMap<>(), meet = new HashMap<>();
    final Map<String, Kind> kinds = new LinkedHashMap<>();
    /** TODO 93: the kinds' looks (only the kinds that have one). */
    final Map<String, Look> looks = new HashMap<>();
    /** TODO 268: those who neither talk, nor back off, nor give up, nor run (a kind's {@code relentless}). */
    final java.util.Set<String> relentless = new java.util.HashSet<>();

    static int[] stops(JsonObject b) {
        JsonArray a = b.getAsJsonArray("round");
        int[] r = new int[a.size()];
        for (int k = 0; k < r.length; k++) r[k] = a.get(k).getAsInt();
        return r;
    }

    /** TODO 77: a kind's hostile share by season where it differs (the guard geese fierce at their nests in spring); else its one share. */
    final Map<String, double[]> hostileBy = new HashMap<>();
    final List<Src> bases = new ArrayList<>(), lairs = new ArrayList<>();
    final List<Place> places = new ArrayList<>();
    final List<Unique> uniques = new ArrayList<>();
    private final double roadSum;
    private final Map<Double, Double> norms = new HashMap<>();
    /** `09j` stage G: the encounters outside the full detail (where the map has no camps or lairs) as a density per kind, groups out a
     *  km² at a daytime hour, on cells of {@code coarseCell} x {@code coarseCell} sectors; empty in a map without it. The raiders' and
     *  the bands' follow the record over game time ({@link #coarseRaiders}, set by the {@link Tick}). */
    final int coarseCell, coarseW, coarseH;
    final Map<String, float[]> coarse = new LinkedHashMap<>();
    double coarseRaiders = 1.0;
    /** `09j` I1: the coarse patrols' density at 15 years (each its community's course), and how far from the start's toward it the
     *  game's time is ({@link Tick#scaleCoarse}: 1 at the start, 0 at 15 years). */
    final Map<String, float[]> coarse15 = new LinkedHashMap<>();
    double coarseCourse = 1.0;
    /** `09j` stage G: the traders on the district's roads only, its box in the map's sectors (i0, i1, j0, j1); null = the whole map. */
    final int[] traderBox;
    /** The export's seed: where the hot places lie ({@link #spotRads}). */
    final long seed;

    private WorldMap(JsonObject o) {
        w = o.get("width").getAsInt(); h = o.get("height").getAsInt();
        bx0 = o.has("box") ? o.getAsJsonArray("box").get(0).getAsInt() : 0;
        by0 = o.has("box") ? o.getAsJsonArray("box").get(2).getAsInt() : 0;
        JsonArray km = o.getAsJsonArray("sectorKm");
        ex = km.get(0).getAsDouble(); ey = km.get(1).getAsDouble(); area = ex * ey;
        terrain = Base64.getDecoder().decode(o.get("terrain").getAsString());
        ground = Base64.getDecoder().decode(o.get("ground").getAsString());
        road16 = Base64.getDecoder().decode(o.get("road16").getAsString());
        seed = o.has("seed") ? o.get("seed").getAsLong() : 0;
        river16 = o.has("river16") ? Base64.getDecoder().decode(o.get("river16").getAsString()) : null;
        village16 = o.has("village16") ? Base64.getDecoder().decode(o.get("village16").getAsString()) : null;
        for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("speed").entrySet()) speed.put(e.getKey(), e.getValue().getAsDouble());
        for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("meet").entrySet()) meet.put(e.getKey(), e.getValue().getAsDouble());
        mover = o.get("mover").getAsDouble(); outShare = o.get("outShare").getAsDouble(); hoursOut = o.get("hoursOut").getAsDouble();
        nightSight = o.get("nightSight").getAsDouble(); traders = o.get("traders").getAsDouble();
        for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("kinds").entrySet()) {
            JsonObject k = e.getValue().getAsJsonObject();
            JsonArray s = k.getAsJsonArray("season");
            kinds.put(e.getKey(), new Kind(e.getKey(), k.get("name").getAsString(), k.get("day").getAsDouble(), k.get("night").getAsDouble(),
                    k.get("hostile").getAsDouble(), new double[]{s.get(0).getAsDouble(), s.get(1).getAsDouble(), s.get(2).getAsDouble(), s.get(3).getAsDouble()},
                    k.get("peace").getAsString(), k.has("group") ? k.get("group").getAsDouble() : 1, k.has("range") ? k.get("range").getAsDouble() : 0,
                    k.has("hp") ? k.get("hp").getAsDouble() : 30, k.has("party") ? k.get("party").getAsInt() : 1,
                    k.has("sneak") ? k.get("sneak").getAsInt() : 0, k.has("stealth") ? k.get("stealth").getAsDouble() : 0, k.has("loud") ? k.get("loud").getAsInt() : 0,
                    k.has("notice") ? k.get("notice").getAsInt() : 100));
            if (k.has("look")) looks.put(e.getKey(), Look.parse(k.getAsJsonObject("look")));
            if (k.has("relentless") && k.get("relentless").getAsBoolean()) relentless.add(e.getKey());
            if (k.has("kit")) KITS.put(e.getKey(), k.get("kit").getAsString().split("\\+"));
            if (k.has("hostile_season")) {
                JsonArray h = k.getAsJsonArray("hostile_season");
                hostileBy.put(e.getKey(), new double[]{h.get(0).getAsDouble(), h.get(1).getAsDouble(), h.get(2).getAsDouble(), h.get(3).getAsDouble()});
            }
        }
        for (JsonElement e : o.getAsJsonArray("bases")) {
            JsonObject b = e.getAsJsonObject();
            String kind = b.get("kind").getAsString(), group = b.get("group").getAsString(), type = b.get("type").getAsString();
            String key = kind.equals("band") ? "bands" : type + ":" + group;
            Src sb = new Src(key, kind, group, type, b.get("i").getAsInt(), b.get("j").getAsInt(), b.get("fighters").getAsDouble(), 0,
                    b.get("party").getAsDouble(), b.get("reach").getAsDouble(), b.get("hidden").getAsBoolean(), false);
            if (b.has("start")) sb.start = b.get("start").getAsDouble();
            if (b.has("moved")) sb.moved = b.get("moved").getAsInt();
            if (b.has("r15")) sb.r15 = b.get("r15").getAsDouble();
            if (b.has("round")) sb.round = stops(b);
            bases.add(sb);
        }
        for (JsonElement e : o.getAsJsonArray("lairs")) {
            JsonObject l = e.getAsJsonObject();
            String kind = l.get("kind").getAsString();
            String type = l.has("type") ? l.get("type").getAsString() : "creature";   // TODO 28: a robots' lair, robot:<statblock>@<place>
            Kind k = kinds.get(type + ":" + kind);
            Src sl = new Src(type + ":" + kind, kind, "", type, l.get("i").getAsInt(), l.get("j").getAsInt(), 0, l.get("animals").getAsDouble(),
                    k == null ? 1 : k.group(), k == null ? 1 : k.range(), true, true);
            if (l.has("boss")) sl.boss = l.get("boss").getAsBoolean();
            if (l.has("cap")) sl.cap = l.get("cap").getAsDouble();
            lairs.add(sl);
        }
        for (JsonElement e : o.getAsJsonArray("places")) {
            JsonObject p = e.getAsJsonObject();
            places.add(new Place(p.get("name").getAsString(), p.get("i").getAsInt(), p.get("j").getAsInt(),
                    p.has("kind") ? p.get("kind").getAsString() : "town", p.has("note") ? p.get("note").getAsString() : "",
                    p.has("people") ? p.get("people").getAsInt() : 0));
        }
        if (o.has("uniques")) for (JsonElement e : o.getAsJsonArray("uniques")) {
            JsonObject u = e.getAsJsonObject();
            JsonArray si = u.getAsJsonArray("i"), sj = u.getAsJsonArray("j"), ax = u.getAsJsonArray("x"), az = u.getAsJsonArray("z");
            uniques.add(new Unique(u.get("name").getAsString(), u.get("world").getAsString(), si.get(0).getAsDouble(), si.get(1).getAsDouble(),
                    sj.get(0).getAsDouble(), sj.get(1).getAsDouble(), ax.get(0).getAsDouble(), ax.get(1).getAsDouble(), ax.get(2).getAsDouble(),
                    az.get(0).getAsDouble(), az.get(1).getAsDouble(), az.get(2).getAsDouble(), u.get("size").getAsInt(),
                    u.has("nearKm") ? u.get("nearKm").getAsDouble() : 0.5));
        }
        if (o.has("coarse")) {
            JsonObject c = o.getAsJsonObject("coarse");
            coarseCell = c.get("cell").getAsInt(); coarseW = c.get("w").getAsInt(); coarseH = c.get("h").getAsInt();
            for (Map.Entry<String, JsonElement> e : c.getAsJsonObject("kinds").entrySet()) {
                float[] a = new float[coarseW * coarseH];
                ByteBuffer.wrap(Base64.getDecoder().decode(e.getValue().getAsString())).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(a);
                coarse.put(e.getKey(), a);
            }
            if (c.has("at15")) for (Map.Entry<String, JsonElement> e : c.getAsJsonObject("at15").entrySet()) {
                float[] a = new float[coarseW * coarseH];
                ByteBuffer.wrap(Base64.getDecoder().decode(e.getValue().getAsString())).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(a);
                coarse15.put(e.getKey(), a);
            }
        } else { coarseCell = 0; coarseW = 0; coarseH = 0; }
        if (o.has("traderBox")) {
            JsonArray t = o.getAsJsonArray("traderBox");
            traderBox = new int[]{t.get(0).getAsInt(), t.get(1).getAsInt(), t.get(2).getAsInt(), t.get(3).getAsInt()};
        } else traderBox = null;
        double rs = 0;
        for (int k = 0; k < w * h; k++) if (ground[k] <= 1 && traded(k / w, k % w)) rs += road16[k] / 16.0;
        roadSum = rs;
        if (o.has("tick")) tick = readTick(o.getAsJsonObject("tick"));
    }

    private static double[][] pairs(JsonArray a) {
        double[][] r = new double[a.size()][2];
        for (int k = 0; k < a.size(); k++) { r[k][0] = a.get(k).getAsJsonArray().get(0).getAsDouble(); r[k][1] = a.get(k).getAsJsonArray().get(1).getAsDouble(); }
        return r;
    }

    private static TickData readTick(JsonObject t) {
        TickData d = new TickData();
        Base64.Decoder b64 = Base64.getDecoder();
        d.startYear = t.get("startYear").getAsDouble(); d.grow = t.get("grow").getAsDouble(); d.starve = t.get("starve").getAsDouble();
        d.loss = t.get("loss").getAsDouble(); d.moveBelow = t.get("moveBelow").getAsDouble(); d.opportunity = t.get("opportunity").getAsDouble();
        d.moveEvery = t.get("moveEvery").getAsInt(); d.k = t.get("k").getAsDouble(); d.hunt = t.get("hunt").getAsDouble();
        d.campMin = t.getAsJsonArray("camp").get(0).getAsInt(); d.campMax = t.getAsJsonArray("camp").get(1).getAsInt();
        d.bandMin = t.getAsJsonArray("band").get(0).getAsInt(); d.bandMax = t.getAsJsonArray("band").get(1).getAsInt();
        d.record = pairs(t.getAsJsonArray("record")); d.alive = pairs(t.getAsJsonArray("alive"));
        t.getAsJsonArray("ghouls").forEach(e -> d.ghouls.add(e.getAsString()));
        t.getAsJsonArray("groups").forEach(e -> d.groups.add(e.getAsString()));
        for (Map.Entry<String, JsonElement> e : t.getAsJsonObject("creatures").entrySet()) {
            JsonObject c = e.getValue().getAsJsonObject();
            Map<String, Double> hab = new LinkedHashMap<>();
            for (Map.Entry<String, JsonElement> h : c.getAsJsonObject("hab").entrySet()) hab.put(h.getKey(), h.getValue().getAsDouble());
            JsonArray bi = c.getAsJsonArray("births");
            double[] ground = {1, 1, 1, 1};
            if (c.has("ground")) for (int k = 0; k < 4; k++) ground[k] = c.getAsJsonArray("ground").get(k).getAsDouble();
            d.creatures.put(e.getKey(), new TickData.Creature(hab, c.get("group").getAsDouble(), bi.get(0).getAsInt(), bi.get(1).getAsDouble(),
                    c.get("winterLoss").getAsDouble(), c.get("disp").getAsDouble(), ground));
        }
        if (t.has("hunted")) { d.hunted.clear(); t.getAsJsonArray("hunted").forEach(x -> d.hunted.add(x.getAsString())); }
        JsonObject pp = t.getAsJsonObject("people");
        JsonArray ai = pp.getAsJsonArray("i"), aj = pp.getAsJsonArray("j"), ap = pp.getAsJsonArray("pop");
        d.pi = new int[ai.size()]; d.pj = new int[ai.size()]; d.pop = new double[ai.size()];
        for (int k = 0; k < ai.size(); k++) { d.pi[k] = ai.get(k).getAsInt(); d.pj[k] = aj.get(k).getAsInt(); d.pop[k] = ap.get(k).getAsDouble(); }
        if (pp.has("r15")) {
            JsonArray r = pp.getAsJsonArray("r15");
            d.r15 = new double[r.size()];
            for (int k = 0; k < r.size(); k++) d.r15[k] = r.get(k).getAsDouble();
        }
        d.own = b64.decode(t.get("own").getAsString());
        d.campable = b64.decode(t.get("campable").getAsString()); d.campableScale = t.get("campableScale").getAsDouble();
        d.bandable = b64.decode(t.get("bandable").getAsString()); d.bandableScale = t.get("bandableScale").getAsDouble();
        d.habScale = t.get("habScale").getAsDouble();
        for (Map.Entry<String, JsonElement> h : t.getAsJsonObject("hab").entrySet()) d.hab.put(h.getKey(), b64.decode(h.getValue().getAsString()));
        if (t.has("detail")) d.detail = b64.decode(t.get("detail").getAsString());
        if (t.has("watched")) { d.watched = b64.decode(t.get("watched").getAsString()); d.watchedStep = t.get("watchedStep").getAsDouble(); }
        return d;
    }

    static WorldMap read(Reader r) { return new WorldMap(JsonParser.parseReader(r).getAsJsonObject()); }

    /** The data folder's worldmap.json, or null when there is none. */
    static WorldMap load(Path file) {
        if (!Files.isRegularFile(file)) return null;
        try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) { return read(r); }
        catch (IOException | RuntimeException e) { throw new IllegalStateException(file + ": " + e.getMessage(), e); }
    }

    boolean inside(int i, int j) { return i >= 0 && i < h && j >= 0 && j < w; }

    /** `09j` G: inside the traders' box (the whole map without one). */
    boolean traded(int i, int j) {
        return traderBox == null || (i >= traderBox[0] && i < traderBox[1] && j >= traderBox[2] && j < traderBox[3]);
    }

    /** `09j` G: a kind that follows the raiders' record (the raiders and the small bands). */
    static boolean raiderKind(String key) { return key.startsWith("raiders:") || key.equals("bands"); }
    /** A coarse kind a power's own patrols leave be (TODO 140): its patrols and armies, the traders. */
    static boolean peaceful(String key) { return key.startsWith("patrol") || key.startsWith("army") || key.equals("traders"); }
    String terrainAt(int i, int j) { return TERRAIN[terrain[i * w + j]]; }
    int groundAt(int i, int j) { int g = ground[i * w + j]; return g < 0 || Diplomacy.st.cleaned.isEmpty() ? g : Math.max(0, Math.min(3, g - Diplomacy.eased(this, i, j))); }

    /**
     * THE RADIATION PLACES (Marek 12-16, 77th: *"the radiation areas are "places", there should be areas where you can get irradiated, if
     * you are not carefull. They should be rare in Low radiation, but quite dangerous in the medium ones."*) [the numbers mine, EXAMPLE]:
     * the fallout lies in patches where the rain brought it down (`01-WORLD` §5); a patch of {@value #SPOT_PATCH} × {@value #SPOT_PATCH}
     * sectors (~900 m) is hot by its ground's chance: light ground 1 in 100 at 3-10 rads an hour, medium 1 in 10 at 20-60 (a careless
     * night there 160-480, Minor to Critical), heavy ground hot all over at 60-200; between them under 1, ignored (`04d` §2). Steady for
     * 15 years, then fading to nothing by year 40 (as the food's, `09b` round 4).
     */
    static final double[] SPOT_CHANCE = {0, 0.01, 0.10, 1}, SPOT_LOW = {0, 3, 20, 60}, SPOT_HIGH = {0, 10, 60, 200};
    static final int SPOT_PATCH = 2;

    /** The rads an hour in a sector in the game's year: its hot patch's, else 0. */
    double spotRads(int i, int j, double years) {
        if (!inside(i, j)) return 0;
        int g = Math.max(0, Math.min(3, groundAt(i, j)));
        return spot(seed, g, Math.floorDiv(i, SPOT_PATCH), Math.floorDiv(j, SPOT_PATCH), years);
    }

    /** A patch's rads an hour on ground of class g (0 clean .. 3 heavy) by the map's seed. */
    static double spot(long seed, int g, int bi, int bj, double years) {
        if (g <= 0 || unit(mix(seed, bi, bj)) >= SPOT_CHANCE[Math.min(3, g)]) return 0;
        g = Math.min(3, g);
        return (SPOT_LOW[g] + (SPOT_HIGH[g] - SPOT_LOW[g]) * unit(mix(seed + 1, bi, bj))) * spotFade(years);
    }

    /** The lasting ground's fall with the years: whole for 15, then down to nothing at 40. */
    static double spotFade(double years) { return years <= 15 ? 1 : years >= 40 ? 0 : (40 - years) / 25; }

    static long mix(long a, long b, long c) {   // SplitMix64 over the three
        long z = a * 0x9E3779B97F4A7C15L + b * 0xC2B2AE3D27D4EB4FL + c * 0x165667B19E3779F9L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    static double unit(long h) { return (h >>> 11) / (double) (1L << 53); }

    /** TODO 94: a sector's share under water (rivers, ponds; 0 outside the map or in an older export). */
    double river(int i, int j) { return river16 == null || !inside(i, j) ? 0 : (river16[i * w + j] & 0xff) / 16.0; }
    /** TODO 94: a sector's share of villages (0 outside the map or in an older export). */
    double village(int i, int j) { return village16 == null || !inside(i, j) ? 0 : (village16[i * w + j] & 0xff) / 16.0; }
    /** TODO 94: a sector's built ground: towns living and dead, industry, rubble (the tick's habitats; an older export: a town's terrain). */
    double urban(int i, int j) {
        if (!inside(i, j)) return 0;
        if (tick == null || tick.hab.isEmpty()) return terrainAt(i, j).equals("town") ? 1 : 0;
        double s = 0;
        for (String hb : new String[]{"town", "dead", "industry", "rubble"}) {
            byte[] a = tick.hab.get(hb);
            if (a != null) s += (a[i * w + j] & 0xff) / tick.habScale;
        }
        return Math.min(1, s);
    }
    /**
     * TODO 94 (RULED 12-02, the forage widened): a sector's share of one of the tick's habitats (forest, field, road, industry, rubble,
     * town, dead); an older export: 1 where the terrain is that habitat (forest, field, road, a town's ruins), else 0.
     */
    double hab(String name, int i, int j) {
        if (!inside(i, j)) return 0;
        if (tick != null && !tick.hab.isEmpty()) {
            byte[] a = tick.hab.get(name);
            return a == null ? 0 : (a[i * w + j] & 0xff) / tick.habScale;
        }
        String t = terrainAt(i, j);
        return switch (name) { case "forest", "field", "road" -> t.equals(name) ? 1 : 0; case "town" -> t.equals("town") ? 1 : 0; default -> 0; };
    }
    /** A sector's share of something. */
    interface Share { double at(int i, int j); }
    /** The mean of a share over a sector and its eight neighbours (what lies within ~0.7 km), outside the map counted as none. */
    double around(int i, int j, Share f) {
        double s = 0;
        for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) s += f.at(i + a, j + b);
        return s / 9;
    }
    /** km between two sectors' centres */
    double km(double i1, double j1, double i2, double j2) { return Math.hypot((j2 - j1) * ex, (i2 - i1) * ey); }

    /** The kernel's sum over the sectors it covers (the simulation's normalisation). */
    double norm(double reach) {
        return norms.computeIfAbsent(reach, rr -> {
            int rx = (int) Math.ceil(rr / ex), ry = (int) Math.ceil(rr / ey);
            double s = 0;
            for (int a = -ry; a <= ry; a++) for (int b = -rx; b <= rx; b++) {
                double d = Math.hypot(b * ex, a * ey);
                if (d <= rr) s += Math.exp(-d / (rr / 2));
            }
            return s;
        });
    }

    /** A base's or a lair's presence at the offset (di, dj) sectors from it, a share summing to 1 over its reach. */
    double kernel(double reach, int di, int dj) {
        if (reach <= 0) return 0;
        double d = Math.hypot(dj * ex, di * ey);
        return d > reach ? 0 : Math.exp(-d / (reach / 2)) / norm(reach);
    }

    /** The groups out a km² at a daytime hour, by kind, at a sector. */
    Map<String, Double> density(int i, int j) {
        Map<String, Double> d = new LinkedHashMap<>();
        for (Src b : bases) {
            if (b.cleared) continue;
            double k = kernel(b.reach, i - b.i, j - b.j);
            if (k == 0) continue;
            d.merge(b.key, k * (b.fighters * outShare / b.party * hoursOut / 12) / area, Double::sum);
        }
        if (inside(i, j) && traded(i, j) && groundAt(i, j) <= 1 && roadSum > 0 && road16[i * w + j] > 0)
            d.merge("traders", road16[i * w + j] / 16.0 / roadSum * traders * hoursOut / 12 / area, Double::sum);
        if (coarseCell > 0 && inside(i, j)) {
            int c = (i / coarseCell) * coarseW + j / coarseCell;
            // TODO 140 (77th: "their core is completely safe"; 78th): on what a power's own patrols watch, no creature or raider of the
            // coarse layer (a cell at a core's edge averages the wild beyond it in); the patrols, armies and traders stay
            boolean watched = tick != null && tick.watched != null && tick.watchedAt(i * w + j) == 0;
            for (Map.Entry<String, float[]> e : coarse.entrySet()) {
                if (watched && !peaceful(e.getKey())) continue;
                double v = e.getValue()[c];
                float[] at15 = coarse15.get(e.getKey());   // `09j` I1: the patrols on their communities' course
                if (at15 != null) v = at15[c] + (v - at15[c]) * coarseCourse;
                if (v > 0) d.merge(e.getKey(), v * (raiderKind(e.getKey()) ? coarseRaiders : 1.0), Double::sum);
            }
        }
        for (Src l : lairs) {
            if (l.cleared) continue;
            if (Math.abs(i - l.i) * ey > l.reach || Math.abs(j - l.j) * ex > l.reach) continue;   // TODO 77: ~20 000 lairs with the food animals
            double k = kernel(l.reach, i - l.i, j - l.j);
            if (k == 0) continue;
            d.merge(l.key, k * (l.animals / l.party) / area, Double::sum);
        }
        return d;
    }

    /** A kind's hostile share this season (0 winter .. 3 autumn): its own by season where the export gives one, else its one share. */
    double hostile(Kind k, int season) {
        double[] h = hostileBy.get(k.key());
        return h != null ? h[season] : k.hostile();
    }

    /** The sector's encounter table: every kind's meetings an hour for a party on foot, by season (0 winter .. 3 autumn) and day part. */
    List<Row> table(int i, int j, int season, boolean day) {
        String t = terrainAt(i, j);
        double vp = speed.get(t), rm = meet.get(t);
        double sweep = 2 * rm * Math.sqrt(vp * vp + mover * mover);
        List<Row> rows = new ArrayList<>();
        for (Map.Entry<String, Double> e : density(i, j).entrySet()) {
            Kind k = kinds.get(e.getKey());
            if (k == null) continue;
            double r = e.getValue() * (day ? k.day() : k.night()) * k.season()[season] * sweep;
            double h = hostile(k, season);
            double peace = r * (1 - h) * (!day && k.peace().equals("sight") ? nightSight : 1);
            if (r > 0) rows.add(new Row(k, r * h, peace));
        }
        rows.sort((a, b) -> Double.compare(b.all(), a.all()));
        return rows;
    }

    /** The meetings an hour of each type (fight, talk, trade, sight) at a sector. */
    Map<String, Double> types(List<Row> rows) {
        Map<String, Double> m = new LinkedHashMap<>();
        for (String t : new String[]{"fight", "talk", "trade", "sight"}) m.put(t, 0.0);
        for (Row r : rows) { m.merge("fight", r.fight(), Double::sum); m.merge(r.kind().peace(), r.peace(), Double::sum); }
        return m;
    }

    static double total(List<Row> rows) { double s = 0; for (Row r : rows) s += r.all(); return s; }

    /** What a meeting from this table is: a kind by its share, then a fight by its hostile share, else its peaceful type. */
    static Encounter draw(List<Row> rows, Random rnd) {
        double tot = total(rows);
        if (tot <= 0) return null;
        double u = rnd.nextDouble() * tot;
        Row pick = rows.get(rows.size() - 1);
        for (Row r : rows) { if (u < r.all()) { pick = r; break; } u -= r.all(); }
        boolean fight = rnd.nextDouble() * pick.all() < pick.fight();
        Kind k = pick.kind();
        int n = k.key().startsWith("creature:") || k.key().startsWith("robot:") ? (int) Math.max(1, Math.round(k.group())) : Math.max(1, k.party());
        return new Encounter(k, fight ? "fight" : k.peace(), n);
    }

    /** The nearest town to a sector (a depot only when there is no town). */
    Place nearest(double i, double j) {
        Place best = null;
        double bd = Double.MAX_VALUE;
        for (Place p : places) { double d = km(i, j, p.i(), p.j()) + (p.depot() || p.spring() ? 1e6 : 0); if (d < bd) { bd = d; best = p; } }
        return best;
    }

    /**
     * The unique map a fight at the sector (i, j) happens on (09d round 5): the first whose blocks it lies on, or within its {@code nearKm}
     * of its edge (then the nearest point inside), else null. Returns the map and the block (x, z) inside it, 64 blocks from its edge.
     */
    record OnUnique(Unique u, int x, int z) {}

    OnUnique unique(double i, double j) {
        for (Unique u : uniques) {
            double x = u.x(i, j), z = u.z(i, j);
            double mPerBlock = 0.001;   // a block a metre (Arnis)
            double out = Math.max(Math.max(-x, x - u.size()), Math.max(-z, z - u.size()));
            if (out * mPerBlock > u.nearKm()) continue;
            int m = 64;
            return new OnUnique(u, (int) Math.round(Math.max(m, Math.min(u.size() - m, x))), (int) Math.round(Math.max(m, Math.min(u.size() - m, z))));
        }
        return null;
    }

    Place place(String name) {
        if (named == null || namedOf != places.size() || namedOf > 0 && namedLast != places.get(namedOf - 1)) {   // asked by the hundred thousand in the powers' month (12-29): by name, made anew when the list changed
            named = new HashMap<>();
            for (Place p : places) named.putIfAbsent(p.name().toLowerCase(java.util.Locale.ROOT), p);
            namedOf = places.size();
            namedLast = namedOf == 0 ? null : places.get(namedOf - 1);
        }
        return named.get(name.replace('_', ' ').toLowerCase(java.util.Locale.ROOT));
    }
    private Map<String, Place> named;
    private int namedOf;
    private Place namedLast;
}
