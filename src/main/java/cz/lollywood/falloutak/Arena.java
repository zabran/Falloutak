package cz.lollywood.falloutak;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Axis;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Orientable;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.generator.ChunkGenerator;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Part 9's BATTLE MAPS for the world map's encounters (`09` §3.1 C, RULED: *"a world-map encounter pastes an arena by terrain"*; `09d`
 * round 2, Marek 11-23: *"a battle arena per terrain - lets go for it."* · *"it would be possible to have more encounters at once at one
 * battle map. And sight can be turned to hunt, if players want to."*). An arena world ({@link #WORLD}, empty but for the arenas) holds
 * one arena a terrain of Arag's map (field, road, forest, town ruin), BUILT AGAIN for every fight from a new seed, so no two look
 * the same, ALWAYS 128 x 128 (09d round 5, Marek 11-24: *"instead of making several battle maps of different sizes, I think it would be
 * better to use only the 128 sized ones (or bigger) and in case of smaller encounter, place the players near the border. If the border
 * will be visible, it should be fine."*; 160 for six groups or more, {@link #sizeFor}): the party stands {@link #ESCAPE} blocks from the
 * edge behind it (round 4: *"You need 30 to run away"*), the enemies at a distance by the longest reach in the fight; the map's edge is
 * shown to each player as a world border. A fight on or near a UNIQUE LOCATION MAP (Jihlava from OpenStreetMap) happens on that map
 * itself instead, the same 128 blocks cut out of it round the place (round 5: *"if it is near/on some unique location map, it should
 * instead happen on the full unique map"*). The party is moved in, the scene's enemies (every hostile group and every hunted animal of
 * it) stand where the way they met puts them, the fight is the battle's own, and each player goes back to where he was when it ends.
 * <ul>
 *   <li><b>AMBUSH</b> (they were spotted and the party attacks): the party in cover {@link #ESCAPE} blocks from the south edge, the
 *   enemies in the open to the north at the start distance; THE PARTY ACTS FIRST (02c §7: the attacker acts first).</li>
 *   <li><b>TALK</b> (09d round 4): placed as an ambush, the talk goes on for {@link Battle#TALK_ROUNDS} rounds while the party moves
 *   into position ({@link Battle.Talk}).</li>
 *   <li><b>HUNT</b> (a sight turned into a hunt): placed as an ambush; an animal that is not hostile runs from the party and is gone once
 *   far enough.</li>
 *   <li><b>AMBUSHED</b> (not spotted): the party in the open in the middle, the enemies round it 9-14 blocks away; THEY ACT FIRST.</li>
 * </ul>
 * Each player fights with HIS OWN GEAR (09d round 3; {@link Battle#ownKit}), and a death in it is real. [The arenas' looks, sizes and
 * spots mine, EXAMPLE; Arag's builders can replace them.]
 */
final class Arena {
    private Arena() {}

    static final String WORLD = "fo_arena";
    static final int SIZE = 128, Y = 64, H = 14, MARGIN = 6, SLOT = 200, ESCAPE = 30, MAX_SIZE = 160;
    /** The arena being built: its side, the party's line (blocks from the south edge) and the enemies' start distance from it. */
    static int size = SIZE, coverZ = ESCAPE, dist = 20;
    static final String[] TERRAINS = {"field", "road", "forest", "town", Waters.SHORE};
    /** AMBUSH and HUNT: the party first, in cover; AMBUSHED: they first, round the party; TALK: placed as an ambush, the talk first;
     *  PARLEY: a peaceful meeting gone hostile, placed as an ambush but they attack first; DEFEND (TODO 280): the base's
     *  people behind their works, who saw them come: the party first. */
    enum Mode { AMBUSH, HUNT, AMBUSHED, TALK, PARLEY, DEFEND }

    /** The enemies' start distance from the party's line: 0.8 x the longest reach in the fight, 12 to 40 blocks [mine, EXAMPLE]. */
    static int startDistance(int reach) { return Math.max(12, Math.min(40, (int) Math.round(reach * 0.8))); }

    /**
     * The map's side (09d round 5): always {@link #SIZE}, the party near the edge behind it whatever the encounter's size; six groups or
     * more {@link #MAX_SIZE} [the 160 mine, EXAMPLE].
     */
    static int sizeFor(int groups, int reach) { return groups > 5 ? MAX_SIZE : SIZE; }

    /** The longest reach in the fight: the party's guns and bows (their own gear) and the enemies' (a gunner's pistol, a creature's bite). */
    static int reach(List<Player> party, List<Group> groups) {
        int r = 0;
        for (Player q : party)
            for (org.bukkit.inventory.ItemStack it : q.getInventory().getContents()) {
                Production.Design d = Items.made(Items.id(it));
                Battle.Weapon w = d == null ? null : Battle.GEAR.get(d.name);
                if (w != null && !w.melee()) r = Math.max(r, w.range);
            }
        for (Group g : groups) {
            List<Foe> m = mix(g.kind().key());
            for (Foe f : m.isEmpty() ? java.util.Collections.singletonList(foe(g.kind().key())) : m)
                if (f != null) r = Math.max(r, f.gun() ? Math.max(Battle.SIDEARM.range, reach(f)) : f.reach());
        }
        for (Group g : groups) if (raiderKind(g.kind().key())) r = Math.max(r, Math.max(Battle.SIDEARM.range, reach(Peoples.raider(g.kind().key(), "bow"))));
        return r;
    }

    /** The longest reach of the weapons on a statblock's list, 0 without one. */
    private static int reach(Foe b) {
        int r = 0;
        if (b != null) for (String n : b.weapons()) { Battle.Weapon w = Battle.GEAR.get(n); if (w != null && !w.melee()) r = Math.max(r, w.range); }
        return r;
    }

    /** A raider kind of the world map (a group's seat or camp, the small bands): their kit is drawn per figure ({@link #kitFor}). */
    static boolean raiderKind(String key) { return key.equals("bands") || key.startsWith("raiders:"); }

    /**
     * THE RAIDERS' KIT (09d round 5, Marek 11-24: *"we need more enemies with bows and melee weapons"* · *"smaller band are likely to
     * actually use bows and melee weapons more. Primers will be the main issue"*): each figure of a raider group draws its statblock, a
     * pistol, a bow or a melee weapon. A tribe's camps and seats: guns 55 % in year 2, 10 points less each year after (at least 15 %),
     * the rest bows 55 : melee 45; the small bands: guns 15 % (falling 3 points a year, at least 5 %), bows 45 %, melee the rest
     * [the shares mine, EXAMPLE; `09e` §2 the ammunition behind them]. Everyone else his kind's own.
     */
    static Foe kitFor(String kindKey, double years, Random r) { return kitFor(kindKey, years, r, 0); }

    /**
     * A MIXED machines' lair (TODO 89: where the AI's drones are met, several kinds together): the kind
     * robot:a+b+c@place lists its statblocks, and the group's n-th figure is the (n mod their count)-th, so one fight holds them all
     * (the tracked drone's mortar with a recon to spot for it) [the mix mine]. A plain robot:x@place is the list of one.
     */
    /**
     * TODO 77, the two-headed deer (round 7; `09d` §1: *"never ambushed"*): a hunt or an ambush with a watchful kind in it loses the
     * first turn: one of its heads always looks back, so it bolts before anyone acts [the form mine].
     */
    static boolean watchful(Mode mode, List<Group> groups) {
        if (mode != Mode.HUNT && mode != Mode.AMBUSH) return false;
        for (Group g : groups) { Foe f = FOES.get(g.kind().key().startsWith("creature:") ? g.kind().key().substring(9) : g.kind().key()); if (f != null && f.watchful()) return true; }
        return false;
    }

    static List<Foe> mix(String kindKey) {
        String[] kit = WorldMap.KITS.get(kindKey);   // `09j` I3: a big faction's kind: the figures its map lists
        if (kit != null) {
            List<Foe> m = new ArrayList<>();
            for (String s : kit) { Foe f = FOES.get(s); if (f != null) m.add(f); }
            return m;
        }
        if (!kindKey.startsWith("robot:")) {   // TODO 77: a pack of the templated dogs: its statblock's variants, the n-th figure the n-th
            Foe f = kindKey.startsWith("creature:") ? FOES.get(kindKey.substring(9)) : null;
            if (f == null || f.variants().isEmpty()) return List.of();
            List<Foe> m = new ArrayList<>();
            for (String s : f.variants()) { Foe v = FOES.get(s); if (v != null) m.add(v); }
            return m;
        }
        String k = kindKey.substring(6);
        if (k.contains("@")) k = k.substring(0, k.indexOf('@'));
        List<Foe> m = new ArrayList<>();
        for (String s : k.split("\\+")) { Foe f = FOES.get(s); if (f != null) m.add(f); }
        return m;
    }

    /** The share of a raiders' kind with rounds for a gun, fewer each year (09d round 5: the primers run out). */
    static double gunShare(String kindKey, double years) {
        return kindKey.equals("bands") ? Math.max(0.05, 0.15 - 0.03 * Math.max(0, years - 2)) : Math.max(0.15, Math.min(0.55, 0.55 - 0.1 * Math.max(0, years - 2)));
    }

    /** The {@code n}-th figure's statblock of a group (a mixed lair's by its order, {@link #mix}; a raider's drawn). */
    static Foe kitFor(String kindKey, double years, Random r, int n) {
        List<Foe> m = mix(kindKey);
        // `09j` I3: a faction's group draws each figure from its kit (the Alpine command's eight machines, four met at a time)
        if (m.size() > 1) return WorldMap.KITS.containsKey(kindKey) ? m.get(r.nextInt(m.size())) : m.get(Math.floorMod(n, m.size()));
        if (!raiderKind(kindKey)) return Peoples.armed(kindKey) ? Peoples.guard(kindKey, r) : foe(kindKey);   // TODO 115: a people's guards with its own arms
        double gun = gunShare(kindKey, years), show = 0, bow = kindKey.equals("bands") ? 0.45 : (1 - gun) * 0.55;
        double[] own = Peoples.kit(kindKey, gun);   // the 241st: by their money, and the guns they only show
        if (own != null) { gun = own[0]; show = own[1]; bow = own[2]; }
        double u = r.nextDouble();
        String role = u < gun ? "gun" : u < gun + show ? "show" : u < gun + show + bow ? "bow" : "melee";
        Foe f = role.equals("show") ? FOES.get(Peoples.SHOW) : Peoples.raider(kindKey, role);   // with the one fight sim: his group's own list
        return f != null ? f : FOES.get("raider");
    }

    /** TODO 91 (RULED 11-30, OPEN 53: *"even raiders could have some simple T2 or R3 drones"*): a raider group or a community's
     *  patrol of at least {@value #OPERATOR_MIN} has one operator at these odds, by its {@link Ops} [mine, EXAMPLE]. */
    static final int OPERATOR_MIN = 3;
    static final double OPERATOR_CAMP = 0.3, OPERATOR_BAND = 0.1, OPERATOR_ARMY = 0.5;

    /** Who flies what (TODO 91): a small band or a villages' militia (BAND), a tribe's camp or seat or a town's guards (CAMP), an
     *  army's remnant or the machines' people (ARMY). */
    enum Ops { BAND, CAMP, ARMY }

    /** The communities whose guards are an army's remnant or live with machines (`01b`: the Count's 44th Light Motorised Battalion,
     *  the New Taborites' 42nd Mechanised, the Dukovanites who build androids, the Vír dam's VÍRA) [mine, EXAMPLE]. */
    static final Set<String> ARMY_PATROLS = Set.of("count", "tabor", "dukovany", "vir");
    /** The villages' militia (`01b`: the Masks of Hlinsko): as a small band [mine, EXAMPLE]. */
    static final Set<String> VILLAGE_PATROLS = Set.of("hlinsko");

    /** The big factions of the travel map (`09j` I3; Ukraine RULED 12-07 (4): *"Ukraine should be here as faction against Russia"*;
     *  Hungary's remnant army 12-07 (7): *"either show it as part of union, or as another faction"*, another faction). */
    static final java.util.Set<String> FACTIONS = java.util.Set.of("union", "russia", "league", "ukraine", "hungary");

    /** `09j` I3: a big faction's kind's side (union, russia, league, ukraine, hungary): army:side-front, army:side-base, patrol:side;
     *  else null. */

    static String faction(String kindKey) {
        if (kindKey.startsWith("army:")) { String s = kindKey.substring(5); int d = s.indexOf('-'); return d < 0 ? s : s.substring(0, d); }
        if (kindKey.startsWith("patrol:") && FACTIONS.contains(kindKey.substring(7))) return kindKey.substring(7);
        return null;
    }

    /** A figure that leaves another peaceable group be (a patrol and a caravan): a town's guards and the traders; of the big factions'
     *  kinds (`09j` I3) the ones that hardly ever fight, the Union's patrols and garrisons, not the occupiers' or the fronts'. */
    static boolean peaceable(WorldMap.Kind k, String foeKey) {
        if (WorldMap.KITS.containsKey(k.key())) return k.hostile() < 0.1;
        return foeKey.equals("patrol") || foeKey.equals("trader");
    }

    /** A group's {@link Ops} by its kind, or null: no operator (the caravans, the creatures, the robots). */
    static Ops ops(String kindKey) {
        if (kindKey.equals("bands")) return Ops.BAND;
        if (kindKey.startsWith("raiders:")) return Ops.CAMP;
        // `09j` I3: the Union's machines fly their own drones (they are in their kit); Russia's and Hungary's men an army's operator; the
        // African League's men, with almost no resources (`01-WORLD`), a camp's [mine]
        String fa = faction(kindKey);
        if (fa != null) return fa.equals("union") ? null : fa.equals("league") ? Ops.CAMP : Ops.ARMY;
        if (!kindKey.startsWith("patrol:")) return null;
        String c = kindKey.substring(7);
        return ARMY_PATROLS.contains(c) ? Ops.ARMY : VILLAGE_PATROLS.contains(c) ? Ops.BAND : Ops.CAMP;
    }

    /**
     * The drone a group's operator flies (TODO 91: *"simple T2 or R3"*, Tier II or a simple Tier III), or null: a small band's the
     * home-built FPV; a tribe's or a town's the home-built FPV half the time, else the factory FPV or the recon quadcopter; an army's
     * the factory FPV or the recon quadcopter, half each [the shares mine, EXAMPLE].
     */
    static String operatorDrone(String kindKey, int count, Random r) {
        Ops o = ops(kindKey);
        if (o == null || count < OPERATOR_MIN) return null;
        if (r.nextDouble() >= switch (o) { case BAND -> OPERATOR_BAND; case CAMP -> OPERATOR_CAMP; case ARMY -> OPERATOR_ARMY; }) return null;
        if (o == Ops.BAND) return "Home-built FPV";
        double u = r.nextDouble();
        if (o == Ops.ARMY && "russia".equals(faction(kindKey)))   // RULED 11-30: Russia flies FPV, bomber and recon drones [a third each mine]
            return u < 1 / 3.0 ? "FPV strike drone" : u < 2 / 3.0 ? "Bomber hexacopter" : "Recon quadcopter";
        if (o == Ops.ARMY) return u < 0.5 ? "FPV strike drone" : "Recon quadcopter";
        return u < 0.5 ? "Home-built FPV" : u < 0.75 ? "FPV strike drone" : "Recon quadcopter";
    }

    /**
     * TODO 91: the group's operator puts his drone up beside him: a figure of his group, its attacks by his skill, its link his (he
     * down, or a jammer near it: {@link Jammer}). Null when the design or its statblock is missing.
     */
    static Battle.Target operate(FalloutakPlugin pl, Battle.Fight f, World w, LivingEntity opE, Battle.Target opT, String design, Random r) {
        Production.Design d = Production.design("Drones", design);
        Foe foe = d == null || d.drone == null ? null : FOES.get(d.drone.foe);
        if (foe == null) return null;
        String name = opT.name + "'s " + d.name;
        LivingEntity e = spawn(w, foe, opE.getLocation().clone(), name);   // a flyer rises to its hover height over him
        Battle.Target t = target(foe, name, r, opT.skill);
        t.operator = opE.getUniqueId();
        t.own = d.drone;
        t.field = opT.field;
        t.group = opT.group;
        t.byParty = false;
        t.talking = opT.talking;
        t.peaceable = opT.peaceable;   // a patrol's drone and a caravan leave each other be, as their people do
        opT.flies = e.getUniqueId();
        opT.piloting = true;
        f.dummies.add(e.getUniqueId());
        f.targets.put(e.getUniqueId(), t);
        pl.battle.label(e, t);
        pl.battle.label(opE, opT);
        return t;
    }

    /** A count of things on a 48-block arena, scaled to this one's area. */
    private static int sc(int n) { return Math.max(1, (int) Math.round(n * size * (double) size / (48.0 * 48.0))); }

    record Spot(int x, int y, int z) { Location at(World w) { return new Location(w, x + 0.5, y, z + 0.5); } }

    /** A built arena: its corner, the party's spots (in cover, in the open) and the enemies' (far, on the ring round the middle). */
    record Layout(String terrain, int x0, int z0, int size, List<Spot> cover, List<Spot> open, List<Spot> far, List<Spot> ring, int y0, int y1) {
        Layout(String terrain, int x0, int z0, int size, List<Spot> cover, List<Spot> open, List<Spot> far, List<Spot> ring) {
            this(terrain, x0, z0, size, cover, open, far, ring, Y - 1, Y + H);
        }
        Location centre(World w) { return new Location(w, x0 + size / 2.0, y0 + 1, z0 + size / 2.0); }
        org.bukkit.util.BoundingBox box() { return new org.bukkit.util.BoundingBox(x0, y0, z0, x0 + size, y1, z0 + size); }
    }

    /** One enemy's statblock (`data/arena-foes.json`): its HP from its mass ({@link Rules#bodyHp}, TODO 41; the drones' too, TODO
     *  88); a robot's Isolation, whether it is fixed (a turret) and its own attack's damage type (TODO 28);
     *  a drone's own part ({@link Drones.Spec}, TODO 28), null for the rest. */
    record Foe(String key, String name, String mob, String creature, double scale, int hp, int ac, int dt, double dr, int[] a, int skill,
               int minDmg, int maxDmg, int reach, int attackAp, String attack, boolean gun, String nemesis, double meatKg, int hides,
               List<String> weapons, int reserve, List<Part> parts, boolean venom, int runAway, boolean fromAbove,
               double massKg, int templateHp, boolean machine, int isoDt, double isoDr, boolean fixed, String attackType,
               int salvageTier, Drones.Spec drone, List<List<String>> wears, Map<Rules.Part, double[]> armour, boolean tremor,
               double[] fire, int[] flare, double swarm, List<String> variants, boolean unseen, double howl, String meat,
               boolean watchful, double chews, double fumes, double steals, boolean pierceLight, boolean stoop, boolean snatch,
               boolean echo, double rabies, int leaves, int cloud, boolean night, boolean digs, double slime, boolean gnaws, Core.Spec core, boolean swims, boolean drags) {}

    /**
     * A special part of a creature's body (09d round 5, Marek 11-24: *"How much you get depends on skill and higher skill may give you
     * harder to get resources"*): what it is (a named item of a store row), the skill and the level it needs, and whether it is FRAGILE
     * (ruined by a butcher who did not put it first) [mine, EXAMPLE].
     */
    record Part(String name, String row, int tier, int rarity, String skill, int need, boolean fragile, int count) {}

    /** TODO 107 (Marek 12-12): a creature's marks, its statblock's {@code mutated}: mutated by radiation (one category, 17th: *"I would
     *  put them into same category"*), the Pirates' gene editing. */
    record Mutated(boolean radiation, boolean genes) {}

    /** The marks by the statblock's key (declared before {@link #FOES}: its loading fills them). */
    static final Map<String, Mutated> MARKS = new HashMap<>();

    /** 292: the creatures to whom a man on the ground is no food (the statblock's {@code eats_people}: false). */
    static final java.util.Set<String> SPARES = new java.util.HashSet<>();

    /** The rows of those whose people may have arms of their own: a guard's, a raider's ({@link #armed}). */
    private static final Map<String, JsonObject> BARE = new HashMap<>();

    static final Map<String, Foe> FOES = loadFoes();

    /** TODO 115: the towns' guard with a people's own arms: its guns, its bows or its melee weapons, drawn from the list as a raider's. */
    static Foe guard(String role, List<String> arms) {
        JsonObject o = BARE.get("patrol").deepCopy();
        JsonArray w = new JsonArray();
        arms.forEach(w::add);
        o.add("weapons", w);
        o.addProperty("gun", role.equals("gun"));
        if (role.equals("melee")) { o.addProperty("mob", "VINDICATOR"); o.addProperty("reserve", 0); }
        return parseFoe(o);
    }

    /** The same of a raider (the 241st: *"people will use what they have money to use"*): his statblock by the kind of weapon, the weapon out of his group's own list. */
    static Foe raider(String role, List<String> arms) {
        JsonObject o = BARE.get(role.equals("gun") ? "raider" : "raider-" + role).deepCopy();
        JsonArray w = new JsonArray();
        arms.forEach(w::add);
        o.add("weapons", w);
        return parseFoe(o);
    }

    private static Map<String, Foe> loadFoes() {
        Map<String, Foe> m = new LinkedHashMap<>();
        try (InputStream in = Arena.class.getResourceAsStream("/data/arena-foes.json")) {
            if (in == null) return m;
            for (JsonElement e : JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("rows")) {
                Foe f = parseFoe(e.getAsJsonObject());
                m.put(f.key(), f);
                if (List.of("patrol", "raider", "raider-bow", "raider-melee").contains(f.key())) BARE.put(f.key(), e.getAsJsonObject());
            }
        } catch (Exception e) { throw new IllegalStateException("data/arena-foes.json: " + e.getMessage(), e); }
        return m;
    }

    /** One statblock row of `arena-foes.json`'s form (also a hidden quest's own creatures, {@link Quests}, kept out of {@link #FOES}). */
    static Foe parseFoe(JsonObject o) {
        JsonArray aa = o.getAsJsonArray("a");
        int[] a = new int[7];
        for (int k = 0; k < 7; k++) a[k] = aa.get(k).getAsInt();
        JsonArray d = o.has("dmg") ? o.getAsJsonArray("dmg") : null;
        double mass = o.has("mass_kg") ? o.get("mass_kg").getAsDouble() : Rules.BODY_KG;
        int tplHp = o.has("template_hp") ? o.get("template_hp").getAsInt() : Rules.BODY_TEMPLATE_HP;
        double body = o.has("body_kg") ? o.get("body_kg").getAsDouble() : Rules.BODY_KG;   // OPEN 69 (RULED 12-04 (9)): its template's own body
        JsonArray iso = o.has("iso") ? o.getAsJsonArray("iso") : null;
        if (o.has("eats_people") && !o.get("eats_people").getAsBoolean()) SPARES.add(o.get("key").getAsString());
        if (o.has("mutated")) {   // TODO 107
            JsonObject mu = o.getAsJsonObject("mutated");
            MARKS.put(o.get("key").getAsString(), new Mutated(mu.has("radiation") && mu.get("radiation").getAsBoolean(),
                    mu.has("genes") && mu.get("genes").getAsBoolean()));
        }
        return new Foe(o.get("key").getAsString(), o.get("name").getAsString(),
                o.has("mob") ? o.get("mob").getAsString() : "PILLAGER", o.has("creature") ? o.get("creature").getAsString() : "",
                o.has("scale") ? o.get("scale").getAsDouble() : 1,
                o.has("cloud") ? o.get("cloud").getAsInt() : Rules.bodyHp(mass, a, tplHp, body), o.get("ac").getAsInt(),   // a cloud: its animals
                o.get("dt").getAsInt(), o.get("dr").getAsDouble(), a, o.get("skill").getAsInt(), d == null ? 5 : d.get(0).getAsInt(),
                d == null ? 12 : d.get(1).getAsInt(), o.has("reach") ? o.get("reach").getAsInt() : 1,
                o.has("attack_ap") ? o.get("attack_ap").getAsInt() : 4, o.has("attack") ? o.get("attack").getAsString() : "",
                o.has("gun") && o.get("gun").getAsBoolean(), o.has("nemesis") ? o.get("nemesis").getAsString() : "",
                o.has("meat_kg") ? o.get("meat_kg").getAsDouble() : 0, o.has("hides") ? o.get("hides").getAsInt() : 0,
                strings(o, "weapons"), o.has("reserve") ? o.get("reserve").getAsInt() : 99, parts(o),
                o.has("venom") && o.get("venom").getAsBoolean(), o.has("run_away") ? o.get("run_away").getAsInt() : 0,
                o.has("from_above") && o.get("from_above").getAsBoolean(), mass, tplHp,
                o.has("machine") && o.get("machine").getAsBoolean(), iso == null ? 0 : iso.get(0).getAsInt(), iso == null ? 0 : iso.get(1).getAsDouble(),
                o.has("fixed") && o.get("fixed").getAsBoolean(), o.has("attack_type") ? o.get("attack_type").getAsString() : "Normal",
                o.has("salvage_tier") ? o.get("salvage_tier").getAsInt() : 0,   // OPEN 22: what its wreck strips to
                o.has("drone") ? Drones.Spec.of(o.getAsJsonObject("drone")) : null, outfits(o), partArmour(o),
                o.has("senses") && o.get("senses").getAsString().equals("tremor"),   // TODO 77: the Krtek
                pair(o, "fire"), o.has("flare") ? new int[]{o.getAsJsonArray("flare").get(0).getAsInt(), o.getAsJsonArray("flare").get(1).getAsInt()} : null,   // TODO 77: the Ropák's fat
                o.has("swarm") ? o.get("swarm").getAsDouble() : 0,   // TODO 77: a swarm's radius, no figure (the hornet swarm)
                strings(o, "variants"), o.has("unseen") && o.get("unseen").getAsBoolean(),   // TODO 77: the templated dogs' pack; the ghost dog
                o.has("howl") ? o.get("howl").getAsDouble() : 0,   // TODO 77: the howler's howl, its radius
                o.has("meat") ? o.get("meat").getAsString() : "Raw meat",   // TODO 77: the two-headed deer's venison, a delicacy
                o.has("watchful") && o.get("watchful").getAsBoolean(),   // TODO 77: never ambushed (two heads, one looking back)
                o.has("chews") ? o.get("chews").getAsDouble() : 0,   // TODO 77: the copper fox, the base's power a day one of them cuts
                o.has("fumes") ? o.get("fumes").getAsDouble() : 0,   // TODO 77: the dream frog's fumes, their reach in blocks
                o.has("steals") ? o.get("steals").getAsDouble() : 0,   // TODO 77: the lock raccoon, the store's portions a night
                o.has("pierce_light") && o.get("pierce_light").getAsBoolean(),   // TODO 77: the guard goose's beak, light armour's DT halved
                o.has("stoop") && o.get("stoop").getAsBoolean(),   // TODO 77: the eagle-owl's stoop at the head
                o.has("snatch") && o.get("snatch").getAsBoolean(),   // TODO 77: the eagle-owl snatches a small thing from a pack
                o.has("echo") && o.get("echo").getAsBoolean(),   // TODO 77: the bats find their way by echo: smoke does not drive them off
                o.has("rabies") ? o.get("rabies").getAsDouble() : 0,   // TODO 77: the bats, % a bite that gets through carries rabies
                o.has("leaves") ? o.get("leaves").getAsInt() : 0,   // TODO 77: the bats' colony streams past and is gone after these rounds
                o.has("cloud") ? o.get("cloud").getAsInt() : 0,   // TODO 77: the bats, the animals in the cloud: its HP, a hit fells one
                o.has("night") && o.get("night").getAsBoolean(),   // TODO 175
                o.has("digs") && o.get("digs").getAsBoolean(),   // TODO 77: the Krtek digs in a fight (Burrow)
                o.has("slime") ? o.get("slime").getAsDouble() : 0,   // TODO 77: the acid slug, % of a leather or rubber piece's condition a touch (Slime)
                o.has("gnaws") && o.get("gnaws").getAsBoolean(),   // TODO 77: the dam beaver goes through wood (Lodge)
                o.has("core") ? Core.Spec.of(o.getAsJsonObject("core")) : null,   // the 242nd
                o.has("swims") && o.get("swims").getAsBoolean(), o.has("drags") && o.get("drags").getAsBoolean());   // TODO 94: it lives in the water (Waters)
    }

    /** TODO 34: a person's outfits, one drawn a figure: each a list of the catalogue's armour sets he wears whole (`armour.json`). */
    private static List<List<String>> outfits(JsonObject o) {
        List<List<String>> l = new ArrayList<>();
        if (o.has("wears")) for (JsonElement e : o.getAsJsonArray("wears")) {
            List<String> one = new ArrayList<>();
            for (JsonElement x : e.getAsJsonArray()) one.add(x.getAsString());
            l.add(List.copyOf(one));
        }
        return List.copyOf(l);
    }

    /** TODO 34: a creature's DT and DR by part ({"HEAD": [dt, dr], ...}; ARMS and LEGS name both); the parts not named keep the
     *  statblock's own. Empty = one value everywhere. */
    private static Map<Rules.Part, double[]> partArmour(JsonObject o) {
        Map<Rules.Part, double[]> m = new java.util.EnumMap<>(Rules.Part.class);
        if (!o.has("armour")) return m;
        for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("armour").entrySet()) {
            JsonArray v = e.getValue().getAsJsonArray();
            double[] dd = {v.get(0).getAsDouble(), v.get(1).getAsDouble()};
            List<Rules.Part> ps = switch (e.getKey()) {
                case "ARMS" -> List.of(Rules.Part.LEFT_ARM, Rules.Part.RIGHT_ARM);
                case "LEGS" -> List.of(Rules.Part.LEFT_LEG, Rules.Part.RIGHT_LEG, Rules.Part.LEFT_FOOT, Rules.Part.RIGHT_FOOT);
                default -> List.of(Rules.Part.valueOf(e.getKey()));
            };
            for (Rules.Part q : ps) m.put(q, dd);
        }
        return m;
    }

    /** TODO 77: a statblock's [DT, DR] of one protection (`fire`: being set aflame, `05b` §1), null = not given. */
    private static double[] pair(JsonObject o, String k) {
        if (!o.has(k)) return null;
        JsonArray v = o.getAsJsonArray(k);
        return new double[]{v.get(0).getAsDouble(), v.get(1).getAsDouble()};
    }

    private static List<String> strings(JsonObject o, String k) {
        List<String> l = new ArrayList<>();
        if (o.has(k)) for (JsonElement e : o.getAsJsonArray(k)) l.add(e.getAsString());
        return l;
    }

    private static List<Part> parts(JsonObject o) {
        List<Part> l = new ArrayList<>();
        if (o.has("parts")) for (JsonElement e : o.getAsJsonArray("parts")) {
            JsonObject q = e.getAsJsonObject();
            l.add(new Part(q.get("name").getAsString(), q.get("row").getAsString(), q.get("tier").getAsInt(), q.get("rarity").getAsInt(),
                    q.get("skill").getAsString(), q.get("need").getAsInt(), q.has("fragile") && q.get("fragile").getAsBoolean(), q.has("count") ? q.get("count").getAsInt() : 1));
        }
        return l;
    }

    /** The statblock of a world map kind: raiders:* and bands = the raider, patrol:* the guard, traders the caravan's, creature:x its own,
     *  robot:x@place the robot x's (TODO 28: a robots' lair at a fixed place); a mixed one's first ({@link #mix}). */
    static Foe foe(String kindKey) {
        if (kindKey.startsWith("quest:") && Quests.foes.containsKey(kindKey.substring(6))) return Quests.foes.get(kindKey.substring(6));   // a hidden quest's own
        if (WorldMap.KITS.containsKey(kindKey)) { List<Foe> m = mix(kindKey); if (!m.isEmpty()) return m.get(0); }   // `09j` I3: its kit's first
        if (kindKey.startsWith("creature:")) { Foe f = FOES.get(kindKey.substring(9)); if (f != null) return f; }
        if (kindKey.startsWith("robot:")) {
            List<Foe> m = mix(kindKey);
            if (!m.isEmpty()) return m.get(0);
        }
        if (Peoples.armed(kindKey)) return Peoples.guard(kindKey, "gun");   // TODO 115: its men with guns (who hires out, who is reckoned with)
        if (kindKey.startsWith("patrol:")) return FOES.get("patrol");
        if (kindKey.equals("traders")) return FOES.get("trader");
        return raiderKind(kindKey) ? Peoples.raider(kindKey, "gun") : FOES.get("raider");
    }

    // ------------------------------------------------------------------ the world
    /** An empty world: nothing is generated, the arenas are built into it. */
    static final class Empty extends ChunkGenerator {
        @Override public boolean shouldGenerateNoise() { return false; }
        @Override public boolean shouldGenerateSurface() { return false; }
        @Override public boolean shouldGenerateCaves() { return false; }
        @Override public boolean shouldGenerateDecorations() { return false; }
        @Override public boolean shouldGenerateMobs() { return false; }
        @Override public boolean shouldGenerateStructures() { return false; }
        /** The spawn, given: Minecraft would look for ground in 121 empty chunks, one after another (over a minute on a busy computer: the watchdog killed the server). */
        @Override public org.bukkit.Location getFixedSpawnLocation(World w, Random r) { return new org.bukkit.Location(w, 0.5, 64, 0.5); }
    }

    /** The arena world, made on first use (the test server: its first world). */
    /** The tests' world (the mock server's flat world answers isPassable, its made worlds do not). */
    static World use;

    static World world() {
        if (use != null) return use;
        World w = Bukkit.getWorld(WORLD);
        if (w == null) w = Battle.orElse(() -> new WorldCreator(WORLD).generator(new Empty()).createWorld(), () -> null);
        if (w == null) w = Bukkit.getWorlds().get(0);
        World ww = w;
        Battle.cosmetic(() -> ww.setGameRule(org.bukkit.GameRules.RANDOM_TICK_SPEED, 0));   // leaves and crops stay as built
        Battle.cosmetic(() -> ww.setGameRule(org.bukkit.GameRules.SPAWN_MOBS, false));
        Battle.cosmetic(() -> ww.setGameRule(org.bukkit.GameRules.ADVANCE_WEATHER, false));
        return w;
    }

    /**
     * The arenas' world made as the server starts, its four grounds loaded chunk by chunk beside the game, and kept (a real server only):
     * else the first fight loads some eighty chunks one after another while everybody waits (on a busy computer half a minute, 12-27).
     */
    static void warm(FalloutakPlugin pl) {
        if (use != null || !"Paper".equals(Bukkit.getName())) return;
        World w = world();
        if (w == null || !WORLD.equals(w.getName())) return;
        for (int s = 0; s < TERRAINS.length; s++)
            for (int cx = s * SLOT - MARGIN >> 4; cx <= s * SLOT + SIZE + MARGIN >> 4; cx++)
                for (int cz = -MARGIN >> 4; cz <= SIZE + MARGIN >> 4; cz++)
                    w.getChunkAtAsync(cx, cz, true).thenAccept(c -> { if (c != null) c.addPluginChunkTicket(pl); });
    }

    static int slot(String terrain) { for (int k = 0; k < TERRAINS.length; k++) if (TERRAINS[k].equals(terrain)) return k; return 0; }

    // ------------------------------------------------------------------ building
    /** Builds the terrain's arena at its slot from {@code seed}: the ground, the things on it, and the spots. */
    static Layout build(World w, String terrain, long seed) { return build(w, terrain, seed, SIZE); }

    static Layout build(World w, String terrain, long seed, int sz) { return build(w, terrain, seed, sz, 20); }

    static Layout build(World w, String terrain, long seed, int sz, int d) {
        if (slot(terrain) == 0 && !terrain.equals("field")) terrain = "field";
        size = sz;
        dist = d;
        coverZ = Math.max(8, Math.min(ESCAPE, sz - d - 14));
        int x0 = slot(terrain) * SLOT, z0 = 0;
        Random r = new Random(seed);
        lay(w, terrain, r, x0, z0, new int[]{MARGIN, MARGIN, MARGIN, MARGIN}, java.util.Set.of());
        return spots(w, terrain, x0, z0, r);
    }

    /**
     * The 202nd, {@link Chase}: the next stretch of a fight's land, {@code i} and {@code k} stretches from its first, open to those built beside it. A road runs on
     * east and west; north and south of it lie fields.
     */
    static void stretch(Chase.Land l, int i, int k, java.util.Set<UUID> keep) {
        int[] m = new int[4];
        int[][] by = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};
        for (int n = 0; n < 4; n++) m[n] = l.stretches.contains(Chase.key(i + by[n][0], k + by[n][1])) ? 0 : MARGIN;
        size = l.size;
        lay(l.w, l.terrain.equals("road") && k != 0 || l.terrain.equals(Waters.SHORE) && i != 0 ? "field" : l.terrain, new Random(l.seed * 31 + 7919L * i + 104729L * k), l.x0 + i * l.size, l.z0 + k * l.size, m, keep);
    }

    /** The ground and what stands on it, its margins {@code g} to the west, east, north and south (0: the land goes on there); {@code keep}: figures that stay. */
    private static void lay(World w, String terrain, Random r, int x0, int z0, int[] g, java.util.Set<UUID> keep) {
        // clear: the air above, the ground below, a barrier round it (nobody walks off the map)
        for (int x = x0 - g[0]; x < x0 + size + g[1]; x++)
            for (int z = z0 - g[2]; z < z0 + size + g[3]; z++) {
                boolean edge = g[0] > 0 && x == x0 - g[0] || g[2] > 0 && z == z0 - g[2] || g[1] > 0 && x == x0 + size + g[1] - 1 || g[3] > 0 && z == z0 + size + g[3] - 1;
                for (int y = Y - 4; y < Y + H; y++) {
                    Material m = y < Y - 1 ? (y == Y - 4 ? Material.BEDROCK : Material.DIRT) : y == Y - 1 ? ground(terrain, r, x - x0, z - z0) : Material.AIR;
                    if (edge && y >= Y && y < Y + 4) m = Material.BARRIER;
                    set(w, x, y, z, m);
                }
            }
        for (Entity e : w.getEntities()) {   // what the last fight left (dropped items, figures)
            Location l = e.getLocation();
            if (!(e instanceof Player) && !keep.contains(e.getUniqueId()) && l.getX() >= x0 - g[0] && l.getX() < x0 + size + g[1] && l.getZ() >= z0 - g[2] && l.getZ() < z0 + size + g[3]) e.remove();
        }
        switch (terrain) {
            case "road" -> road(w, r, x0, z0);
            case "forest" -> forest(w, r, x0, z0);
            case "town" -> town(w, r, x0, z0);
            case Waters.SHORE -> Waters.shore(w, r, x0, z0, size);
            default -> field(w, r, x0, z0);
        }
    }

    private static Material ground(String terrain, Random r, int x, int z) {
        double u = r.nextDouble();
        return switch (terrain) {
            case "forest" -> u < 0.25 ? Material.PODZOL : u < 0.32 ? Material.MOSS_BLOCK : u < 0.36 ? Material.COARSE_DIRT : Material.GRASS_BLOCK;
            case "town" -> u < 0.45 ? Material.GRAY_CONCRETE : u < 0.6 ? Material.ANDESITE : u < 0.72 ? Material.GRAVEL : u < 0.82 ? Material.STONE
                    : u < 0.9 ? Material.COBBLESTONE : Material.COARSE_DIRT;
            case "road" -> u < 0.08 ? Material.COARSE_DIRT : Material.GRASS_BLOCK;
            default -> u < 0.06 ? Material.COARSE_DIRT : Material.GRASS_BLOCK;
        };
    }

    static void set(World w, int x, int y, int z, Material m) {
        Block b = w.getBlockAt(x, y, z);
        if (b.getType() != m) b.setType(m, false);
    }

    private static void setLog(World w, int x, int y, int z, Material m, Axis axis) {
        Block b = w.getBlockAt(x, y, z);
        b.setType(m, false);
        Battle.cosmetic(() -> { BlockData d = b.getBlockData(); if (d instanceof Orientable o) { o.setAxis(axis); b.setBlockData(o, false); } });
    }

    static boolean freeAt(World w, int x, int y, int z) { return w.getBlockAt(x, y, z).getType() == Material.AIR; }

    /** A tree: a trunk of {@code h} logs and a crown of leaves (the world's random ticks are off, so they never decay). */
    static void tree(World w, Random r, int x, int z, Material log, Material leaves, int h) {
        for (int y = Y; y < Y + h; y++) setLog(w, x, y, z, log, Axis.Y);
        int top = Y + h - 1, rad = log == Material.SPRUCE_LOG ? 2 : 2;
        for (int dy = -2; dy <= 1; dy++) {
            int rr = log == Material.SPRUCE_LOG ? Math.max(0, rad - (dy + 2) / 2) : (dy == 1 ? 1 : rad);
            for (int dx = -rr; dx <= rr; dx++)
                for (int dz = -rr; dz <= rr; dz++) {
                    if (Math.abs(dx) == rr && Math.abs(dz) == rr && r.nextBoolean()) continue;
                    int y = top + dy;
                    if (y < Y + 1 || y >= Y + H) continue;
                    if (freeAt(w, x + dx, y, z + dz)) set(w, x + dx, y, z + dz, leaves);
                }
        }
        if (freeAt(w, x, top + 1, z)) set(w, x, top + 1, z, leaves);
    }

    /** A car wreck: a body 2 x 4, a cabin on its middle half, burned and rusted [after `_tools/mc_cars.py`'s shapes]. */
    private static void car(World w, Random r, int x, int z, boolean alongX) {
        Material[] paint = {Material.RED_CONCRETE, Material.BLUE_CONCRETE, Material.WHITE_CONCRETE, Material.LIGHT_GRAY_CONCRETE,
                Material.BLACK_CONCRETE, Material.GREEN_TERRACOTTA, Material.BROWN_TERRACOTTA};
        Material body = paint[r.nextInt(paint.length)];
        int lx = alongX ? 4 : 2, lz = alongX ? 2 : 4;
        for (int dx = 0; dx < lx; dx++)
            for (int dz = 0; dz < lz; dz++) {
                set(w, x + dx, Y, z + dz, r.nextDouble() < 0.2 ? Material.ORANGE_TERRACOTTA : body);
                boolean cabin = alongX ? dx == 1 || dx == 2 : dz == 1 || dz == 2;
                if (cabin && r.nextDouble() < 0.85) set(w, x + dx, Y + 1, z + dz, r.nextDouble() < 0.5 ? Material.TINTED_GLASS : body);
            }
    }

    private static void rubble(World w, Random r, int x, int z) {
        Material[] mm = {Material.GRAVEL, Material.COBBLESTONE, Material.ANDESITE, Material.STONE_BRICKS, Material.BRICKS};
        int n = 2 + r.nextInt(4);
        for (int k = 0; k < n; k++) {
            int dx = r.nextInt(3) - 1, dz = r.nextInt(3) - 1;
            int y = Y;
            while (y < Y + 2 && !freeAt(w, x + dx, y, z + dz)) y++;
            if (y < Y + 2) set(w, x + dx, y, z + dz, mm[r.nextInt(mm.length)]);
        }
    }

    private static void field(World w, Random r, int x0, int z0) {
        // a crop strip (wheat on farmland) across the north, hay, bushes, a fence line, a ruined shed
        int cz = Math.min(z0 + size - 8, z0 + coverZ + 8 + r.nextInt(Math.max(1, dist - 10)));
        for (int x = x0 + 4; x < x0 + size - 4; x++)
            for (int z = cz; z < cz + 6; z++) if ((x + z) % 7 != 0) { set(w, x, Y - 1, z, Material.FARMLAND); set(w, x, Y, z, Material.WHEAT); }
        for (int k = 0; k < sc(7); k++) {
            int x = x0 + 3 + r.nextInt(size - 6), z = z0 + 8 + r.nextInt(size - 12);
            set(w, x, Y, z, Material.HAY_BLOCK);
            if (r.nextBoolean()) set(w, x + 1, Y, z, Material.HAY_BLOCK);
            if (r.nextDouble() < 0.4) set(w, x, Y + 1, z, Material.HAY_BLOCK);
        }
        for (int k = 0; k < sc(10); k++) {
            int x = x0 + 2 + r.nextInt(size - 4), z = z0 + 2 + r.nextInt(size - 4);
            set(w, x, Y, z, Material.OAK_LEAVES);
            if (r.nextBoolean()) set(w, x, Y, z + 1, Material.OAK_LEAVES);
        }
        int fz = z0 + coverZ + 2 + r.nextInt(3);
        for (int x = x0 + 2; x < x0 + size - 2; x++) if (r.nextDouble() < 0.8) set(w, x, Y, fz, Material.OAK_FENCE);
        int sx = x0 + 6 + r.nextInt(size - 18), sz = z0 + coverZ + 8 + r.nextInt(Math.max(1, size - coverZ - 16));
        for (int x = sx; x < sx + 6; x++)
            for (int z = sz; z < sz + 5; z++) {
                boolean wall = x == sx || x == sx + 5 || z == sz || z == sz + 4;
                if (!wall) continue;
                int h = 1 + r.nextInt(3);
                for (int y = Y; y < Y + h; y++) if (r.nextDouble() < 0.85) set(w, x, y, z, Material.COBBLESTONE);
            }
        for (int k = 0; k < sc(140); k++) {
            int x = x0 + r.nextInt(size), z = z0 + r.nextInt(size);
            if (freeAt(w, x, Y, z) && w.getBlockAt(x, Y - 1, z).getType() == Material.GRASS_BLOCK) set(w, x, Y, z, r.nextDouble() < 0.7 ? Material.SHORT_GRASS : Material.TALL_GRASS);
        }
    }

    private static void road(World w, Random r, int x0, int z0) {
        // the road east to west between the two lines, its lane marks, potholes, wrecks; a ditch and trees beside it
        int rz = Math.min(z0 + size - 12, z0 + coverZ + Math.max(5, dist / 2) - 3);
        for (int x = x0 - MARGIN + 1; x < x0 + size + MARGIN - 1; x++)
            for (int z = rz; z < rz + 7; z++) {
                double u = r.nextDouble();
                Material m = u < 0.12 ? Material.BLACK_CONCRETE : u < 0.2 ? Material.GRAVEL : u < 0.24 ? Material.COBBLESTONE : Material.GRAY_CONCRETE;
                if (z == rz + 3 && (x / 3) % 2 == 0 && u > 0.2) m = Material.WHITE_CONCRETE;
                set(w, x, Y - 1, z, m);
            }
        for (int x = x0 + 2; x < x0 + size - 2; x++) { set(w, x, Y - 1, rz - 2, Material.MUD); set(w, x, Y - 1, rz + 8, Material.MUD); }
        int cars = sc(3) + r.nextInt(3);
        for (int k = 0; k < cars; k++) car(w, r, x0 + 3 + r.nextInt(size - 8), rz + (r.nextBoolean() ? 0 : 4), r.nextDouble() < 0.75);
        for (int k = 0; k < sc(9); k++) {
            int x = x0 + 2 + r.nextInt(size - 4), z = r.nextBoolean() ? z0 + 4 + r.nextInt(Math.max(1, rz - z0 - 8)) : rz + 11 + r.nextInt(Math.max(1, size - (rz - z0) - 14));
            if (freeAt(w, x, Y, z)) tree(w, r, x, z, Material.OAK_LOG, Material.OAK_LEAVES, 4 + r.nextInt(3));
        }
        for (int k = 0; k < sc(6); k++) { int x = x0 + 2 + r.nextInt(size - 4), z = z0 + 6 + r.nextInt(size - 12); if (freeAt(w, x, Y, z)) set(w, x, Y, z, Material.OAK_LEAVES); }
        // a bus stop's ruin and a fallen sign
        int bx = x0 + 8 + r.nextInt(size - 16);
        for (int x = bx; x < bx + 4; x++) set(w, x, Y, rz - 4, Material.STONE_BRICK_WALL);
        set(w, bx, Y + 1, rz - 4, Material.STONE_BRICK_WALL);
        for (int k = 0; k < sc(80); k++) {
            int x = x0 + r.nextInt(size), z = z0 + r.nextInt(size);
            if (freeAt(w, x, Y, z) && w.getBlockAt(x, Y - 1, z).getType() == Material.GRASS_BLOCK) set(w, x, Y, z, Material.SHORT_GRASS);
        }
    }

    private static void forest(World w, Random r, int x0, int z0) {
        Material[][] kinds = {{Material.SPRUCE_LOG, Material.SPRUCE_LEAVES}, {Material.OAK_LOG, Material.OAK_LEAVES}, {Material.BIRCH_LOG, Material.BIRCH_LEAVES}};
        int trees = sc(34) + r.nextInt(10);
        for (int k = 0; k < trees; k++) {
            int x = x0 + 1 + r.nextInt(size - 2), z = z0 + 1 + r.nextInt(size - 2);
            if (!freeAt(w, x, Y, z) || !freeAt(w, x + 1, Y, z) || !freeAt(w, x - 1, Y, z)) continue;
            Material[] kk = kinds[r.nextDouble() < 0.55 ? 0 : r.nextBoolean() ? 1 : 2];
            tree(w, r, x, z, kk[0], kk[1], 5 + r.nextInt(4));
        }
        for (int k = 0; k < sc(5); k++) {   // fallen trunks
            int x = x0 + 3 + r.nextInt(size - 10), z = z0 + 3 + r.nextInt(size - 6);
            boolean ax = r.nextBoolean();
            int len = 3 + r.nextInt(4);
            for (int i = 0; i < len; i++) if (freeAt(w, x + (ax ? i : 0), Y, z + (ax ? 0 : i))) setLog(w, x + (ax ? i : 0), Y, z + (ax ? 0 : i), Material.SPRUCE_LOG, ax ? Axis.X : Axis.Z);
        }
        for (int k = 0; k < sc(8); k++) {   // rocks
            int x = x0 + 2 + r.nextInt(size - 4), z = z0 + 2 + r.nextInt(size - 4);
            if (freeAt(w, x, Y, z)) set(w, x, Y, z, r.nextBoolean() ? Material.MOSSY_COBBLESTONE : Material.COBBLESTONE);
            if (r.nextBoolean() && freeAt(w, x + 1, Y, z)) set(w, x + 1, Y, z, Material.MOSSY_COBBLESTONE);
        }
        for (int k = 0; k < sc(120); k++) {
            int x = x0 + r.nextInt(size), z = z0 + r.nextInt(size);
            Material g = w.getBlockAt(x, Y - 1, z).getType();
            if (freeAt(w, x, Y, z) && (g == Material.GRASS_BLOCK || g == Material.PODZOL || g == Material.MOSS_BLOCK))
                set(w, x, Y, z, r.nextDouble() < 0.5 ? Material.FERN : Material.SHORT_GRASS);
        }
    }

    private static void town(World w, Random r, int x0, int z0) {
        // ruined houses (walls broken to random heights, window and door gaps), rubble, wrecks, a street through the middle
        int sz = Math.min(z0 + size - 12, z0 + coverZ + Math.max(5, dist / 2) - 2);
        for (int x = x0 - MARGIN + 1; x < x0 + size + MARGIN - 1; x++) for (int z = sz; z < sz + 5; z++) set(w, x, Y - 1, z, r.nextDouble() < 0.15 ? Material.BLACK_CONCRETE : Material.GRAY_CONCRETE);
        Material[] walls = {Material.BRICKS, Material.STONE_BRICKS, Material.CRACKED_STONE_BRICKS, Material.WHITE_CONCRETE, Material.LIGHT_GRAY_CONCRETE};
        int houses = 0;
        for (int tries = 0; tries < sc(40) && houses < sc(6); tries++) {
            int wx = 6 + r.nextInt(5), wz = 5 + r.nextInt(4);
            int hx = x0 + 2 + r.nextInt(size - wx - 4), hz = r.nextBoolean() ? z0 + 3 + r.nextInt(Math.max(1, sz - z0 - wz - 5)) : sz + 7 + r.nextInt(Math.max(1, size - (sz - z0) - wz - 9));
            boolean clash = false;
            for (int x = hx - 1; x <= hx + wx && !clash; x++) for (int z = hz - 1; z <= hz + wz && !clash; z++) if (!freeAt(w, x, Y, z)) clash = true;
            if (clash) continue;
            houses++;
            Material m = walls[r.nextInt(walls.length)];
            int full = 2 + r.nextInt(4);
            int door = hx + 1 + r.nextInt(wx - 2);
            for (int x = hx; x < hx + wx; x++)
                for (int z = hz; z < hz + wz; z++) {
                    boolean wall = x == hx || x == hx + wx - 1 || z == hz || z == hz + wz - 1;
                    if (!wall) { if (r.nextDouble() < 0.12) rubble(w, r, x, z); continue; }
                    if ((z == hz || z == hz + wz - 1) && x == door) continue;   // the doorway
                    int h = Math.max(0, full - r.nextInt(3));
                    for (int y = Y; y < Y + h; y++) {
                        boolean window = y == Y + 1 && (x + z) % 3 == 0 && r.nextDouble() < 0.6;
                        if (!window) set(w, x, y, z, r.nextDouble() < 0.1 ? Material.COBBLESTONE : m);
                    }
                }
        }
        for (int k = 0; k < sc(10); k++) rubble(w, r, x0 + 2 + r.nextInt(size - 4), z0 + 2 + r.nextInt(size - 4));
        for (int k = 0; k < 2 + r.nextInt(2); k++) car(w, r, x0 + 3 + r.nextInt(size - 8), sz + r.nextInt(2), true);
        for (int k = 0; k < 4; k++) { int x = x0 + 4 + r.nextInt(size - 8); if (freeAt(w, x, Y, sz - 1)) { set(w, x, Y, sz - 1, Material.ANDESITE_WALL); if (r.nextBoolean()) set(w, x, Y + 1, sz - 1, Material.IRON_BARS); } }
        for (int k = 0; k < sc(30); k++) { int x = x0 + r.nextInt(size), z = z0 + r.nextInt(size); if (freeAt(w, x, Y, z) && r.nextBoolean()) set(w, x, Y, z, Material.DEAD_BUSH); }
    }

    // ------------------------------------------------------------------ the spots
    /** A block a body can stand in: free at the feet and the head, solid under. */
    static boolean standing(World w, int x, int y, int z) {
        return w.getBlockAt(x, y, z).isPassable() && w.getBlockAt(x, y + 1, z).isPassable() && w.getBlockAt(x, y - 1, z).getType().isSolid();
    }

    private static Layout spots(World w, String terrain, int x0, int z0, Random r) {
        List<Spot> cover = new ArrayList<>(), open = new ArrayList<>(), far = new ArrayList<>(), ring = new ArrayList<>();
        double cx = x0 + size / 2.0, cz = z0 + size / 2.0;
        for (int x = x0 + 2; x < x0 + size - 2; x++)
            for (int z = z0 + 2; z < z0 + size - 2; z++) {
                int y = Y;
                if (!standing(w, x, y, z)) continue;
                Spot s = new Spot(x, y, z);
                int dz = z - z0;
                boolean shield = false;   // something solid just north (toward the enemies)
                for (int dx = -1; dx <= 1; dx++) if (w.getBlockAt(x + dx, y, z + 1).getType().isSolid() || w.getBlockAt(x + dx, y, z + 2).getType().isSolid()) shield = true;
                if (dz >= coverZ - 4 && dz <= coverZ + 3 && shield) cover.add(s);
                double d = Math.hypot(x + 0.5 - cx, z + 0.5 - cz);
                if (d <= 4.5) open.add(s);
                if (dz >= coverZ + dist - 2 && dz <= Math.min(size - 4, coverZ + dist + 10)) far.add(s);
                if (d >= 9 && d <= Math.max(14, size / 5.0)) ring.add(s);
            }
        // when the cover is thin, the line's open spots do
        if (cover.size() < 8) for (int x = x0 + 4; x < x0 + size - 4 && cover.size() < 12; x += 2) if (standing(w, x, Y, z0 + coverZ)) cover.add(new Spot(x, Y, z0 + coverZ));
        return new Layout(terrain, x0, z0, size, spread(cover, r), spread(open, r), spread(far, r), spread(ring, r), terrain.equals(Waters.SHORE) ? Y - 1 - Waters.DEPTH : Y - 1, Y + H);
    }

    /** The spots shuffled, then kept two blocks apart (nobody stands next to another). */
    private static List<Spot> spread(List<Spot> l, Random r) {
        List<Spot> in = new ArrayList<>(l);
        java.util.Collections.shuffle(in, r);
        List<Spot> out = new ArrayList<>();
        for (Spot s : in) {
            boolean near = false;
            for (Spot o : out) if (Math.abs(o.x() - s.x()) <= 1 && Math.abs(o.z() - s.z()) <= 1) { near = true; break; }
            if (!near) out.add(s);
        }
        return out;
    }

    // ------------------------------------------------------------------ the fight
    /** An encounter in the fight: what, how many, and whether it runs (a hunted animal that is not hostile). */
    record Group(WorldMap.Kind kind, int count, boolean flees) {}

    /** The fight on a battle map now (one at a time), and where each player was. */
    static Battle.Fight current;
    private static Chase.Land land;
    static final Map<UUID, Location> back = new HashMap<>();
    static Runnable afterAll = () -> { };

    /**
     * Moves the party into the terrain's arena, sets the groups where {@code mode} puts them and starts the fight. {@code done} runs when
     * the last player has left it. Returns what happened, or a refusal ("!").
     */
    static String fight(FalloutakPlugin pl, List<Player> party, String terrain, List<Group> groups, Mode mode, long seed, Runnable done) {
        return fight(pl, party, terrain, groups, mode, seed, done, null, "");
    }

    /** The same, with a talk on the battle map ({@code talk} with the group whose kind's key is {@code talkKey}; 09d round 4). */
    static String fight(FalloutakPlugin pl, List<Player> party, String terrain, List<Group> groups, Mode mode, long seed, Runnable done, Battle.Talk talk, String talkKey) {
        return fight(pl, party, terrain, groups, mode, seed, done, talk, talkKey, null, 2);
    }

    /**
     * The same on a UNIQUE LOCATION MAP when {@code on} is given (09d round 5), and with the raiders' kit of {@code years} after day D.
     */
    static String fight(FalloutakPlugin pl, List<Player> party, String terrain, List<Group> groups, Mode mode, long seed, Runnable done, Battle.Talk talk, String talkKey,
                        WorldMap.OnUnique on, double years) {
        return fight(pl, party, terrain, groups, mode, seed, done, talk, talkKey, on, years, null);
    }

    /** A group's camp on the battle map (TODO 110, 18th): its layout pasted on the enemies' side ({@link Camps#onMap}), its tier and owner. */
    record Camp(String layout, int tier, String owner) {}

    /** The same with a camp pitched on a built map ({@code camp}; never on a unique map or a prepared site). */
    static String fight(FalloutakPlugin pl, List<Player> party, String terrain, List<Group> groups, Mode mode, long seed, Runnable done, Battle.Talk talk, String talkKey,
                        WorldMap.OnUnique on, double years, Camp camp) {
        if (current != null && !current.over && !pl.battle.players(current).isEmpty()) return "! another fight is on a battle map";
        for (Player q : party) if (pl.battle.inBattle(q)) pl.battle.stop(q);
        boolean awake = mode == Mode.AMBUSHED && (Travel.woken() || Feats.awake(party.stream().map(pl::character).toList()));   // the 214th, One Eye Open: in cover, not in their ring; 290: an alarm
        if (awake) mode = Mode.PARLEY;
        int reach = reach(party, groups);
        if (camp == null && Waters.wanted(groups)) { terrain = Waters.SHORE; on = null; }   // TODO 94: something of the water in it, theirs or ours
        World w = on == null ? world() : uniqueWorld(on.u().world());
        if (w == null) { on = null; w = world(); }
        Layout lay = on != null ? survey(w, terrain, on.x(), on.z(), on.u().size(), sizeFor(groups.size(), reach), startDistance(reach), mode == Mode.AMBUSHED)
                : build(w, terrain, seed, sizeFor(groups.size(), reach), startDistance(reach));
        if (on == null) {   // TODO 77: thorns, nettles, the knotweed; a forest the beetles have eaten
            if (terrain.equals("forest") && Travel.map != null && !Double.isNaN(Travel.pi) && Overgrowth.forest(Travel.map, Travel.pi, Travel.pj) < 1) Overgrowth.strip(w, lay, seed);
            Overgrowth.grow(w, lay, seed, Travel.years());
            if (Travel.map != null && !Double.isNaN(Travel.pi)) { int[] at = Travel.cell(Travel.pi, Travel.pj); if (Travel.map.inside(at[0], at[1])) Spores.grow(w, lay, seed, Travel.map.groundAt(at[0], at[1])); }   // TODO 77: the puffballs
        }
        if (on == null && camp != null) lay = Camps.onMap(pl, w, lay, camp.layout(), camp.tier(), camp.owner());
        String where = on != null ? "the " + on.u().name() + " map" : "the " + terrain + " map" + (camp != null ? " (their camp)" : "");
        land = new Chase.Land(w, lay.terrain(), seed, lay.x0(), lay.z0(), lay.size(), on != null ? on.u().size() : 0, on == null);   // the 202nd: a chase goes on over it
        return run(pl, party, groups, mode, seed, done, talk, talkKey, years, w, lay, where, false, awake);
    }

    /**
     * TODO 77, A FIGHT WHERE THE PARTY STANDS (the bats' roost under Jihlava, RULED 12-02: *"Yes, lets use bats underground."*): no battle map
     * and no survey of the surface (it would put them on the street over the passages); each player keeps his own spot, the enemies come
     * from {@code from}, the field the {@link #SIZE} blocks round them and a few blocks over and under their level; after it everyone stays
     * where he ended (nobody is taken back) [mine].
     */
    static String fightHere(FalloutakPlugin pl, List<Player> party, List<Group> groups, Mode mode, long seed, Runnable done, Location from, String where) {
        if (current != null && !current.over && !pl.battle.players(current).isEmpty()) return "! another fight is on a battle map";
        for (Player q : party) if (pl.battle.inBattle(q)) pl.battle.stop(q);
        List<int[]> at = new ArrayList<>();
        for (Player q : party) at.add(new int[]{q.getLocation().getBlockX(), q.getLocation().getBlockY(), q.getLocation().getBlockZ()});
        Layout lay = here(new int[]{from.getBlockX(), from.getBlockY(), from.getBlockZ()}, at, SIZE);
        size = SIZE; dist = 0; coverZ = ESCAPE;
        boolean awake = mode == Mode.AMBUSHED && Feats.awake(party.stream().map(pl::character).toList());
        return run(pl, party, groups, awake ? Mode.PARLEY : mode, seed, done, null, "", Travel.years(), from.getWorld(), lay, where, true, awake);
    }

    /** TODO 77: a fight on a map of its own already built ({@link Lodge}): everybody is taken there and back; its edge is where its layout ends, no land goes on. */
    static String inside(FalloutakPlugin pl, List<Player> party, List<Group> groups, Mode mode, long seed, Runnable done, Layout lay, String where) { return inside(pl, party, groups, mode, seed, done, lay, world(), where); }

    /** The same in a world that stands as it is: the base on its detailed map ({@link Yard}). */
    static String inside(FalloutakPlugin pl, List<Player> party, List<Group> groups, Mode mode, long seed, Runnable done, Layout lay, World w, String where) { return inside(pl, party, groups, mode, seed, done, lay, w, where, false); }

    /** The same where they can stay afterwards: a place of the real map, nobody is sent back from it ({@link Drift}). */
    static String inside(FalloutakPlugin pl, List<Player> party, List<Group> groups, Mode mode, long seed, Runnable done, Layout lay, World w, String where, boolean stay) {
        if (current != null && !current.over && !pl.battle.players(current).isEmpty()) return "! another fight is on a battle map";
        for (Player q : party) if (pl.battle.inBattle(q)) pl.battle.stop(q);
        size = lay.size(); dist = 0; coverZ = 0;
        land = null;
        return run(pl, party, groups, mode, seed, done, null, "", Travel.years(), w, lay, where, stay, false);
    }

    /** How far under and over the party's level the field of a fight where they stand reaches (a cellar's levels lie 4 apart) [mine]. */
    static final int HERE_BELOW = 6, HERE_ABOVE = 6;

    /**
     * The layout of a fight where they stand: the {@code sz} blocks round the party's middle (inside the world's x and z as given), the
     * party's spots their own (in cover and in the open alike), the enemies' (far and on the ring) at {@code from}; the field from
     * {@value #HERE_BELOW} under the lowest of them to {@value #HERE_ABOVE} over the highest.
     */
    static Layout here(int[] from, List<int[]> party, int sz) {
        double mx = from[0], mz = from[2];
        int lo = from[1], hi = from[1];
        List<Spot> ours = new ArrayList<>();
        for (int[] p : party) {
            mx += p[0]; mz += p[2];
            lo = Math.min(lo, p[1]); hi = Math.max(hi, p[1]);
            ours.add(new Spot(p[0], p[1], p[2]));
        }
        mx /= party.size() + 1; mz /= party.size() + 1;
        int x0 = (int) Math.floor(mx) - sz / 2, z0 = (int) Math.floor(mz) - sz / 2;
        List<Spot> theirs = List.of(new Spot(from[0], from[1], from[2]));
        return new Layout("underground", x0, z0, sz, ours, ours, theirs, theirs, lo - HERE_BELOW, hi + HERE_ABOVE);
    }

    /** The fight itself on a laid-out field: the enemies, the party, the order (the body shared by {@link #fight} and {@link #fightHere}). */
    private static String run(FalloutakPlugin pl, List<Player> party, List<Group> groups, Mode mode, long seed, Runnable done, Battle.Talk talk,
                              String talkKey, double years, World w, Layout lay, String where, boolean inPlace, boolean awake) {
        Battle.Fight f = new Battle.Fight("the enemies");
        f.demo = false;
        f.enemiesFirst = !awake && (mode == Mode.AMBUSHED || mode == Mode.PARLEY || watchful(mode, groups));
        f.awake = awake;
        f.ambush = mode == Mode.AMBUSH;   // 05d round 5: the unaware
        for (Group g : groups) if (g.flees() || g.kind().people() && Talks.talks(g.kind())) f.negotiable = true;   // TODO 114: Students in Temptation
        f.field = lay.box();
        f.land = inPlace ? null : land;
        current = f;
        afterAll = done;
        // the enemies: an ambush or a hunt finds them in the open in the north half, an ambush on the party round it
        List<Spot> theirs = mode == Mode.AMBUSHED ? lay.ring() : lay.far();
        theirs = new ArrayList<>(theirs);
        theirs.sort(Comparator.comparingInt(Spot::x));   // a group stands together, left to right
        Random r = new Random(seed ^ 0x5DEECE66DL);
        int k = 0, total = 0, gi = 0, en = 0, pn = 0;
        double ex = 0, ez = 0, px = 0, pz = 0, py = 0;   // the enemies' and the party's middles (the dug traps between them)
        java.util.Set<Long> stand = new java.util.HashSet<>();   // where they stand (no trap under their feet)
        for (Group g : groups) total += g.count();
        int stride = Math.max(1, theirs.size() / Math.max(1, total));
        Random ops = new Random(seed ^ 0x0DE7A7E5L);   // TODO 91: the operators' own draw (the kits' and spots' stay as they were)
        Map<Integer, String> flown = new HashMap<>();
        for (Group g : groups) {
            gi++;
            LivingEntity opE = null;
            Battle.Target opT = null;
            for (int n = 0; n < g.count(); n++) {
                Foe foe = kitFor(g.kind().key(), years, r, n);
                if (theirs.isEmpty()) break;
                Spot sp = theirs.get(Math.min(theirs.size() - 1, (k++ * stride + stride / 2) % theirs.size()));   // spread from the middle (a lone one not at the edge)
                Location at = foe.swims() ? Waters.spot(ours(lay, mode).get(0).at(w), Waters.OFF) : null;   // TODO 94
                if (at == null) at = sp.at(w);
                at.setDirection(lay.centre(w).toVector().subtract(at.toVector()).setY(0));
                ex += at.getX(); ez += at.getZ(); en++;
                stand.add(((long) sp.x() << 32) ^ (sp.z() & 0xffffffffL));
                boolean mind = Minds.figure(g.kind().key(), n) && FOES.containsKey(Minds.BODY);   // TODO 77: the thinking robot among them
                if (mind) foe = FOES.get(Minds.BODY);
                String name = mind ? Minds.NAME : (g.count() > 1 ? foe.name() + " " + (n + 1) : foe.name());
                WorldMap.Look look = Travel.map == null ? null : Travel.map.looks.get(g.kind().key());   // TODO 93: the kind's look
                LivingEntity e = spawn(w, foe, at, name);
                Battle.Target t = target(foe, name, r, foe.skill(), look);
                WildGenes.live(t);   // the 249th: this one of its kind
                if (f.ambush) t.beam = 0;   // the 119th (Marek 12-19: *"they should not do so in ambush"*): caught unready, no lamp lit
                dress(e, t, look, g.kind().name());
                t.flees = g.flees() && !t.machine;   // TODO 28: a robot attacked fights back (*"they fight only if attacked"*)
                t.field = lay.box();
                t.group = gi;
                t.from = g.kind().key();
                if (Travel.map != null && Travel.map.relentless.contains(g.kind().key())) { t.relentless = true; t.runAway = 0; }   // TODO 268
                t.peaceable = peaceable(g.kind(), foe.key());
                t.net = t.machine && !mind && (g.kind().key().startsWith("army:") || g.kind().key().startsWith("patrol:") || g.count() > 1);   // TODO 230: commanded, or several together: they speak
                t.radio = !t.fixed && (t.net || Hack.onAir(g.kind().key()));   // the 214th, Radio Ham
                t.byParty = false;
                t.talking = talk != null && g.kind().key().equals(talkKey);
                if (n == 0 && foe.key().equals("wolves") && Talks.alphaKind(g.kind())) { t.alpha = true; t.genes = true; }   // TODO 107: the pack's sapient alpha (the Pirates')
                f.dummies.add(e.getUniqueId());
                f.targets.put(e.getUniqueId(), t);
                pl.battle.label(e, t);
                opE = e;   // TODO 91: the group's last figure is its operator, if it has one
                opT = t;
            }
            String motor = Motors.of(g.kind());   // the 200th: what they came with
            if (!motor.isEmpty() && opE != null) Motors.deploy(pl, f, opE, opT, g.kind().key(), motor, g.count(), ops);
            String dn = operatorDrone(g.kind().key(), g.count(), ops);
            if (dn != null && opE != null && operate(pl, f, w, opE, opT, dn, ops) != null) flown.put(gi, dn);
        }
        // the party
        if (talk != null) for (Battle.Target t : f.targets.values()) if (t.talking) { f.talk = talk; break; }
        List<Spot> ours = ours(lay, mode);
        back.clear();
        StringBuilder who = new StringBuilder();
        int wi = 0;
        for (Group g : groups) {
            wi++;
            List<Foe> m = mix(g.kind().key());
            String names = m.size() > 1 ? String.join(" / ", m.stream().map(Foe::name).toList()) : foe(g.kind().key()).name();   // TODO 89: a mixed lair's kinds
            who.append(who.length() == 0 ? "" : ", ").append(g.count()).append(" × ").append(names).append(g.flees() ? " (hunted)" : "");
            if (flown.containsKey(wi)) who.append(" (one of them flies a ").append(flown.get(wi)).append(")");   // TODO 91
        }
        String intro = switch (mode) {
            case AMBUSH -> "AMBUSH on " + where + ": you lie in cover, they have not seen you (" + who + "). Round 1: YOUR TURN, all of you at once.";
            case HUNT -> "THE HUNT on " + where + " (" + who + "): you are downwind. Round 1: YOUR TURN; what is not hostile will run.";
            case DEFEND -> "THEY COME, and you saw them coming: " + where + " (" + who + "). You stand behind what you built. Round 1: YOUR TURN.";   // TODO 280
            case AMBUSHED -> "AMBUSHED on " + where + " (" + who + "): they are all round you and act first.";
            case TALK -> "THE TALK on " + where + " (" + who + "): " + (talk == null ? "you" : talk.speakerName) + " steps out and talks; it lasts "
                    + Battle.TALK_ROUNDS + " rounds. Move into position meanwhile. An attack breaks the talk and catches them off guard; it can also go wrong; "
                    + "another danger falling on the map can make them your allies.";
            case PARLEY -> awake ? "THEY COME FOR YOU on " + where + " (" + who + "), and " + (Travel.woken() ? "you were woken in time" : "one of you had an eye open") + ": you have your cover, and whoever is quicker goes first." : "THEY TURN HOSTILE on " + where + " (" + who + "): they go for their weapons first; you still have your cover.";
        };
        int i = 0;
        for (Player q : party) {
            if (!inPlace) back.put(q.getUniqueId(), q.getLocation().clone());   // TODO 77: a fight where they stand leaves them where they end
            Spot sp = ours.get(Math.min(ours.size() - 1, i++));
            Location at = sp.at(w);
            at.setDirection(lay.centre(w).toVector().subtract(at.toVector()).setY(0));
            if (mode == Mode.AMBUSHED) at.setDirection(theirs.isEmpty() ? at.getDirection() : theirs.get(0).at(w).toVector().subtract(at.toVector()).setY(0));
            px += at.getX(); pz += at.getZ(); py += at.getY(); pn++;
            if (MapView.viewing(q)) MapView.wings(q, false, false);   // TODO 74: down from over the world map
            q.teleport(at);
            border(q, lay);
            Character c = pl.character(q);
            pl.battle.join(q, c, f, true);   // his own gear (09d round 3), and a death in it is real
            Log.send(q, Component.text(intro + " Left click AT AN ENEMY = fire, right click = mode, shift = stance, the clock = end your turn; when every one "
                    + "of you has ended his, it is their turn. Walk to the map's edge to get away; the dangers also fight each other.", NamedTextColor.AQUA));
        }
        if (mode == Mode.AMBUSHED) Burrow.lurk(pl, f, party);   // TODO 77: the Krtek waits under their feet
        if ((mode == Mode.AMBUSH || mode == Mode.HUNT) && en > 0 && pn > 0 && !Travel.dug.isEmpty()) {   // 05d §7c: dug before the fight
            List<Battle.Trap> laid = layDug(w, lay, px / pn, pz / pn, py / pn, ex / en, ez / en, mode == Mode.HUNT, Travel.dug, stand);
            f.traps.addAll(laid);
            for (Player q : party) Log.send(q, Component.text(laid.size() + " trap(s) you dug wait on their way" + (mode == Mode.HUNT ? " (past the animals, where they will run)" : " (half-way to them)") + ".", NamedTextColor.GOLD));
        }
        Travel.dug.clear();
        if (Snares.next != null && en > 0 && pn > 0) {   // the 212th: their traps on the way to them
            java.util.Set<Integer> whose = new java.util.HashSet<>();
            for (int g = 0; g < groups.size(); g++) if (Snares.theirs(Snares.next.key(), groups.get(g).kind().key())) whose.add(g + 1);
            f.traps.addAll(Snares.lay(w, lay, px / pn, pz / pn, py / pn, ex / en, ez / en, Snares.next, whose, stand, new Random(seed ^ 0x7A4B5L)));
        }
        Snares.next = null;
        f.onLeave = q -> { unborder(q); Location l = back.remove(q.getUniqueId()); if (l != null) q.teleport(l); if (MapView.viewing(q)) MapView.wings(q, true, true); };
        List<String> kinds = groups.stream().map(g -> g.kind().key()).distinct().toList();
        f.onEnd = () -> {
            Quests.onFight(party, kinds, Travel.beaten(f));   // 12-04 (11): a quest's fight step done by the fight won
            current = null; Runnable a = afterAll; afterAll = () -> { }; a.run();
        };
        if (!inPlace) pl.battle.wheels.deploy(f, party);   // TODO 82, the 199th: what they travel with stands behind them
        f.started = true;
        pl.battle.begin(f);   // 05-BATTLE §1: round 1's order, the side that starts first
        if (!f.enemiesFirst) for (Player q : party) { Battle.State s = pl.battle.state(q); if (s != null) pl.battle.show(q, s, pl.character(q), "round 1: your turn"); }
        return intro;
    }

    /** Where the party stands: in cover, caught in the open; on a shore the nearest to the water first (TODO 94). */
    private static List<Spot> ours(Layout lay, Mode mode) {
        List<Spot> ours = mode == Mode.AMBUSHED && !lay.terrain().equals(Waters.SHORE) ? lay.open() : lay.cover();   // a talk or a parley: they were seen first, the party kept its cover
        if (ours.isEmpty()) ours = lay.open();
        if (ours.isEmpty()) ours = List.of(new Spot((int) Math.floor(lay.x0() + lay.size() / 2.0), lay.y0() + 1, lay.z0() + ESCAPE));   // a map with no ground found
        if (!lay.terrain().equals(Waters.SHORE)) return ours;
        List<Spot> l = new ArrayList<>(ours);
        l.sort(Comparator.comparingInt(Spot::x));
        return l;
    }

    /** A hunt's pits lie this far past the animals; dug traps side by side this far apart [mine, EXAMPLE]. */
    static final double HUNT_PAST = 5, DUG_APART = 2;

    /**
     * 05d §7c: the pits and deadfalls dug before the fight laid on the enemies' way [mine, EXAMPLE]: an ambush half-way between the party
     * and them (where they charge), a hunt {@value #HUNT_PAST} blocks past the animals (where they run from the party); several side by
     * side {@value #DUG_APART} blocks apart across the way; each on the nearest cell where a figure can stand (the party's height first).
     */
    static List<Battle.Trap> layDug(World w, Layout lay, double px, double pz, double py, double ex, double ez, boolean hunt, List<Travel.Dug> dug,
                                    java.util.Set<Long> occupied) {
        List<Battle.Trap> out = new ArrayList<>();
        double dx = ex - px, dz = ez - pz, len = Math.hypot(dx, dz);
        if (len < 1e-6 || dug.isEmpty()) return out;
        double ux = dx / len, uz = dz / len;
        double past = Math.max(1.5, Math.min(HUNT_PAST, toEdge(lay, ex, ez, ux, uz) - 0.5));   // short of the edge, where they would be gone
        double bx = hunt ? ex + ux * past : px + dx * 0.5, bz = hunt ? ez + uz * past : pz + dz * 0.5;
        float yaw = (float) Math.toDegrees(Math.atan2(-ux, uz));
        java.util.Set<Long> used = new java.util.HashSet<>(occupied);
        int n = dug.size();
        for (int k = 0; k < n; k++) {
            double off = (k - (n - 1) / 2.0) * DUG_APART;
            int[] c = standNear(w, lay, bx - uz * off, bz + ux * off, (int) Math.round(py), used);
            if (c == null) continue;
            Travel.Dug d = dug.get(k);
            out.add(new Battle.Trap(d.def(), c[0], c[1], c[2], d.setter(), d.skill(), yaw));
        }
        return out;
    }

    /** How far from (x, z) along (ux, uz) the map's walkable inside goes (2 blocks from each edge). */
    static double toEdge(Layout lay, double x, double z, double ux, double uz) {
        double lo = 2, hi = lay.size() - 2, t = Double.MAX_VALUE, rx = x - lay.x0(), rz = z - lay.z0();
        if (ux > 1e-9) t = Math.min(t, (hi - rx) / ux); else if (ux < -1e-9) t = Math.min(t, (lo - rx) / ux);
        if (uz > 1e-9) t = Math.min(t, (hi - rz) / uz); else if (uz < -1e-9) t = Math.min(t, (lo - rz) / uz);
        return Math.max(0, t);
    }

    /** The cell nearest the point (tx, tz) inside the map where a figure can stand (air for the feet and the head, solid ground), the
     *  height nearest {@code refY} first; within 4 blocks, or null. */
    static int[] standNear(World w, Layout lay, double tx, double tz, int refY, java.util.Set<Long> used) {
        int cx = (int) Math.floor(tx), cz = (int) Math.floor(tz);
        int[] best = null;
        double bestD = Double.MAX_VALUE;
        for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) {
            int x = cx + dx, z = cz + dz;
            double d = Math.hypot(x + 0.5 - tx, z + 0.5 - tz);
            long key = ((long) x << 32) ^ (z & 0xffffffffL);
            if (d >= bestD || d > 4.5 || used.contains(key) || x < lay.x0() + 2 || z < lay.z0() + 2 || x > lay.x0() + lay.size() - 3 || z > lay.z0() + lay.size() - 3) continue;
            int y0 = Integer.MIN_VALUE;
            for (int y = lay.y0() + 1; y <= lay.y1(); y++) {
                Block f = w.getBlockAt(x, y, z);
                if (f.isPassable() && f.getRelative(0, 1, 0).isPassable() && f.getRelative(0, -1, 0).getType().isSolid()
                        && (y0 == Integer.MIN_VALUE || Math.abs(y - refY) < Math.abs(y0 - refY))) y0 = y;
            }
            if (y0 != Integer.MIN_VALUE) { best = new int[]{x, y0, z}; bestD = d; }
        }
        if (best != null) used.add(((long) best[0] << 32) ^ (best[2] & 0xffffffffL));
        return best;
    }

    /**
     * A figure from its statblock (09d; TODO 41 its HP and mass, TODO 28 a robot's Isolation, its systems and its own gun kept in good
     * order [mine]), armed ({@link #arm}) and its kill XP set ({@link Battle#killXp}). Its group, its field and the talk are the caller's.
     */
    static Battle.Target target(Foe foe, String name, Random r) { return target(foe, name, r, foe.skill()); }

    /** The same with its attacks' skill given (TODO 28: a player's drone fights by its operator's Pilot). */
    static Battle.Target target(Foe foe, String name, Random r, int skill) { return target(foe, name, r, skill, null); }

    /** The same in a kind's look (TODO 93): its own outfits, if it has them, in place of the statblock's. */
    /** The same with its outfits drawn from {@code outfits} (the worth sim's workers: each its own stream). */
    static Battle.Target target(Foe foe, String name, Random r, Random outfits) {
        return target(foe, name, r, foe.skill(), null, outfits);
    }

    static Battle.Target target(Foe foe, String name, Random r, int skill, WorldMap.Look look) {
        return target(foe, name, r, skill, look, OUTFITS);
    }

    static Battle.Target target(Foe foe, String name, Random r, int skill, WorldMap.Look look, Random outfits) {
        List<List<String>> wears = look != null && !look.wears().isEmpty() && !foe.wears().isEmpty() ? look.wears() : foe.wears();
        Armour ar = armour(foe, wears, outfits);   // TODO 34: its armour by part (its own stream: the kits' and spots' draws stay as they were)
        Battle.Target t = new Battle.Target(name, foe.hp(), foe.ac(), ar == null ? foe.dt() : ar.dt(), ar == null ? foe.dr() : ar.dr(), foe.a(), skill);
        if (ar != null) { t.partDt = ar.partDt(); t.partDr = ar.partDr(); t.worn = ar.worn(); }
        if (ar != null && ar.fireDt() != null) { t.fireDt = ar.fireDt(); t.fireDr = ar.fireDr(); }   // TODO 77: his pieces' Fire
        else if (foe.fire() != null) {   // TODO 77: a creature's own against fire, the same everywhere (the Ropák's greasy hide: none)
            int n = Rules.Part.values().length;
            t.fireDt = new int[n];
            t.fireDr = new double[n];
            Arrays.fill(t.fireDt, (int) Math.round(foe.fire()[0]));
            Arrays.fill(t.fireDr, foe.fire()[1]);
        }
        t.flare = foe.flare();   // TODO 77: its fat flares the first time fire reaches it
        t.humanoid = humanoid(foe);
        t.beam = Loot.PEOPLE.contains(foe.key()) ? Battle.FOE_BEAM : 0;   // the 114th: a person carries a lamp (Marek: *"standard accessory"*)
        t.tremor = foe.tremor();   // TODO 77: it feels the ground, it sees nothing
        t.digs = foe.digs();
        t.swims = foe.swims(); t.drags = foe.drags();   // TODO 94: it lives in the water (Waters)
        t.melee = !foe.gun();
        t.minDmg = foe.minDmg(); t.maxDmg = foe.maxDmg(); t.reach = foe.reach(); t.attackAp = foe.attackAp(); t.attack = foe.attack();
        t.venom = foe.venom();   // 04d §1: its strike carries venom
        t.fromAbove = foe.fromAbove();   // TODO 32: it reaches the whole body (the Radmie, an adder, rears up to lunge), its height no limit
        t.runAway = foe.runAway();   // 05 §5: Fallout 2's run-away level (TODO 25)
        t.meatKg = foe.meatKg();
        t.hides = foe.hides();
        t.foe = foe.key();
        Mutated mu = MARKS.get(foe.key());   // TODO 107: its marks
        if (mu != null) { t.radiation = mu.radiation(); t.genes = mu.genes(); }
        t.massKg = foe.massKg();
        t.machine = foe.machine(); t.isoDt = foe.isoDt(); t.isoDr = foe.isoDr(); t.fixed = foe.fixed(); t.attackType = foe.attackType();
        t.drone = foe.drone();   // TODO 28
        if (t.drone != null) { t.bombs = t.drone.bombs(); t.mortar = t.drone.mortar() == null ? 0 : t.drone.mortar()[2]; }
        t.swarm = foe.swarm();   // TODO 77: the hornet swarm
        t.unseen = foe.unseen();   // TODO 77: the ghost dog, unseen until it bites
        t.howl = foe.howl();   // TODO 77: the howler
        t.fumes = foe.fumes();   // TODO 77: the dream frog
        t.pierceLight = foe.pierceLight();   // TODO 77: the guard goose
        t.stoop = foe.stoop(); t.snatch = foe.snatch();   // TODO 77: the eagle-owl
        t.night = foe.night();   // TODO 175: eyes that see by night, a flash blinds them twice as long
        t.echo = foe.echo(); t.rabies = foe.rabies(); t.slime = foe.slime(); t.gnaws = foe.gnaws(); t.leaves = foe.leaves();   // TODO 77: the bats
        t.cloud = foe.cloud() > 0;   // TODO 77: a cloud of animals a hit fells one at a time (the bats, 12-04)
        arm(t, foe, r);
        LeftHand.arm(t, foe, outfits);   // 300
        if (!foe.nemesis().isEmpty()) t.kind = foe.nemesis();
        if (foe.gun() && foe.weapons().isEmpty()) t.gunHealth = Math.max(1, t.gun.maxHealth * (0.25 + 0.35 * r.nextDouble()));   // used guns (05 §9, round 11)
        if (t.machine) { t.shooter = !t.melee; t.gunHealth = t.gun.maxHealth; t.runAway = 0; }   // its own gun, kept; no morale (TODO 28)
        if (foe.core() != null && !Core.out(foe.core())) Core.meet(t, foe.core());   // the 242nd: a hidden quest's creature that burns its radiation
        Harvest.fit(t);   // the 214th: who has an implant in him
        t.xp = Battle.killXp(t);
        return t;
    }

    /** TODO 34: the outfits' draw and their pieces' condition (not the fight's seeded stream). */
    static Random OUTFITS = new Random();

    /** TODO 34: a figure's armour: the whole body's (the parts' mean by their front areas), by part, the pieces worn. */
    record Armour(int dt, double dr, int[] partDt, double[] partDr, List<Character.Worn> worn, int[] fireDt, double[] fireDr) {}

    /** People (the raiders, the guards, the caravans' men), the humanoid robots and the Jóžins: a man's shape. A creature with its own
     *  model (the Radmie, the Trhač) never is: its statblock names no mob, and the parser's default is a pillager's. */
    static boolean humanoid(Foe f) {
        if (Loot.PEOPLE.contains(f.key())) return true;
        return f.creature().isEmpty() && Set.of("SKELETON", "STRAY", "WITHER_SKELETON", "DROWNED", "PILLAGER", "VINDICATOR").contains(f.mob());
    }

    /** The pieces' condition: scavenged and worn, 40-90 % [mine, EXAMPLE]. */
    static final double WORN_MIN = 40, WORN_MAX = 90;

    /**
     * TODO 34 (RULED 11-28 night: *"add different armor values on TODO when we will do creature run"*): a person's armour from the
     * outfit drawn ({@link Foe#wears}: the catalogue's sets, each piece at a condition, its protection by it as the players', New
     * Vegas's); a creature's from its parts' values ({@link Foe#armour}); the whole body's = the parts' mean by a man's front areas
     * (`04d` §1) or {@link Battle#CREATURE_SHARES}. Null = one value everywhere (the statblock's).
     */
    static Armour armour(Foe f, Random r) { return armour(f, f.wears(), r); }

    /** The same from these outfits (TODO 93: a kind's own, {@link WorldMap.Look#wears}, in place of its statblock's). */
    static Armour armour(Foe f, List<List<String>> wears, Random r) {
        int n = Rules.Part.values().length;
        int[] dt = new int[n];
        double[] dr = new double[n];
        int[] fdt = null;
        double[] fdr = null;
        List<Character.Worn> worn = new ArrayList<>();
        if (!wears.isEmpty()) {
            fdt = new int[n];
            fdr = new double[n];
            List<String> sets = wears.get(r.nextInt(wears.size()));
            Map<String, Character.Worn> bySlot = new HashMap<>();
            for (String set : sets) {
                Data.Armour a = Data.ARMOUR.get(set);
                if (a == null) throw new IllegalStateException(f.key() + " wears " + set + ": no such set in armour.json");
                for (String slot : a.pieces()) {
                    Character.Worn w = new Character.Worn(set, slot, Math.round(WORN_MIN + (WORN_MAX - WORN_MIN) * r.nextDouble()));
                    worn.add(w);
                    bySlot.put(slot, w);
                }
            }
            for (Rules.Part q : Rules.Part.values()) {
                Character.Worn w = bySlot.get(Character.slotOf(q));
                if (w == null) continue;
                Data.Armour a = Data.ARMOUR.get(w.set());
                double share = Character.conditionShare(w.condition());
                dt[q.ordinal()] = (int) Math.round(Character.pieceDt(a, w, "Normal") * share);
                dr[q.ordinal()] = Math.min(0.9, Character.pieceDr(a, w, "Normal") * share / 100);
                // TODO 77 (`05b` §1: Fire = being set aflame): the piece's own Fire, as on a player (a padded one's may be under 0: it burns)
                fdt[q.ordinal()] = (int) Math.round(Character.pieceDt(a, w, "Fire") * share);
                fdr[q.ordinal()] = Math.max(-1, Math.min(0.9, Character.pieceDr(a, w, "Fire") * share / 100));
            }
        } else if (!f.armour().isEmpty()) {
            for (Rules.Part q : Rules.Part.values()) {
                double[] v = f.armour().get(q);
                dt[q.ordinal()] = v == null ? f.dt() : (int) Math.round(v[0]);
                dr[q.ordinal()] = v == null ? f.dr() : v[1];
            }
        } else return null;
        Map<Rules.Part, Double> shares = humanoid(f) ? Rules.strikeShares(0, false, false, 1, 0) : Battle.CREATURE_SHARES;
        double sum = 0, mdt = 0, mdr = 0;
        for (Map.Entry<Rules.Part, Double> e : shares.entrySet()) {
            sum += e.getValue();
            mdt += e.getValue() * dt[e.getKey().ordinal()];
            mdr += e.getValue() * dr[e.getKey().ordinal()];
        }
        return new Armour((int) Math.round(mdt / sum), Math.round(mdr / sum * 1000) / 1000.0, dt, dr, List.copyOf(worn), fdt, fdr);
    }

    /** The statblock of this key: the battle map's, else a hidden quest's own creature's; null: neither. */
    static Foe statblock(String key) { return key == null ? null : FOES.containsKey(key) ? FOES.get(key) : Quests.foes.get(key); }

    /** A kill XP the GM names (06b; TODO 41): a statblock's key (its figure's kill XP) or the number itself; -1 = neither. */
    static long xpOfKey(String s) {
        String k = s.trim();
        Foe f = statblock(k);
        if (f != null) {
            Battle.Target t = target(f, f.name(), new Random(0));
            // a person's statblock, named by the GM or in the tables: a man in its own whole-body armour (each man met pays by what he
            // wears, Battle.killXp); a creature's armour is fixed, so by its parts as met
            if (!f.wears().isEmpty()) return Rules.killXp(t.hpMax, Battle.yardstickHit(f.dt(), f.dr()), Battle.perTurn(t));
            return Battle.killXp(t);
        }
        try { return Math.max(0, Math.round(Double.parseDouble(k))); } catch (NumberFormatException e) { return -1; }
    }

    /**
     * The figure's weapon from its statblock (09d round 5): a bow or a melee weapon of `data/weapons.json` drawn from the row's list, the
     * rounds or arrows it carries besides the loaded ones; a gunner's pistol otherwise.
     */
    static void arm(Battle.Target t, Foe foe, Random r) {
        t.reserve = foe.reserve();
        if (foe.weapons().isEmpty()) return;
        Battle.Weapon w = Battle.GEAR.get(foe.weapons().get(r.nextInt(foe.weapons().size())));
        if (w == null) return;
        if (w.melee()) {
            t.melee = true;
            t.minDmg = w.minDmg; t.maxDmg = w.maxDmg;
            t.reach = Math.max(1, w.range - 1);
            t.attackAp = w.modes.get(0).ap();
            t.attack = w.name.toLowerCase(java.util.Locale.ROOT);
        } else {
            t.melee = false;
            t.gun = w;
            t.ammo = w.magazine;
            t.gunHealth = Math.max(1, w.maxHealth * (0.25 + 0.35 * r.nextDouble()));
        }
        t.weaponName = w.name;
    }

    /** The map's edge shown as a world border to the player (09d round 5: *"If the border will be visible, it should be fine."*). */
    static void border(Player q, Layout lay) { border(q, lay.box(), lay.centre(q.getWorld())); }

    /** The same of a field a chase has grown ({@link Chase#square}), for somebody who stands at {@code at}. */
    static void border(Player q, org.bukkit.util.BoundingBox field, Location at) {
        double[] sq = Chase.square(field, at.getX(), at.getZ());
        Battle.cosmetic(() -> {
            org.bukkit.WorldBorder b = Bukkit.createWorldBorder();
            b.setCenter(sq[0], sq[1]);
            b.setSize(sq[2]);
            b.setWarningDistance(0);
            q.setWorldBorder(b);
        });
    }

    static void unborder(Player q) { Battle.cosmetic(() -> q.setWorldBorder(null)); }

    /** A unique map's world, loaded on first use (null when it is not on the server). */
    static World uniqueWorld(String name) {
        if (use != null) return use;
        World w = Bukkit.getWorld(name);
        if (w != null) return w;
        if (!java.nio.file.Files.isDirectory(Bukkit.getWorldContainer().toPath().resolve(name))) return null;
        return Battle.orElse(() -> new WorldCreator(name).createWorld(), () -> null);
    }

    /**
     * THE FIGHT'S GROUND ON A UNIQUE MAP (09d round 5): nothing is built; the 128 blocks round the place are surveyed as they stand. The
     * party's point ({@code px}, {@code pz}) is on its line {@link #ESCAPE} blocks from the box's south edge (in the middle when they
     * are ambushed); the ground is the median of the surface in the box, and a column whose surface is within 3 blocks of it is a spot
     * (a roof or a wall is cover, not a spot) [mine, EXAMPLE].
     */
    static Layout survey(World w, String terrain, int px, int pz, int mapSize, int sz, int d, boolean centred) {
        size = sz;
        dist = d;
        coverZ = ESCAPE;
        int x0 = mapSize <= 0 ? px - sz / 2 : Math.max(0, Math.min(mapSize - sz, px - sz / 2));   // TODO 110: a prepared site has no map bounds
        int z0 = mapSize <= 0 ? (centred ? pz - sz / 2 : pz - ESCAPE) : Math.max(0, Math.min(mapSize - sz, centred ? pz - sz / 2 : pz - ESCAPE));
        int[][] top = new int[sz][sz];
        List<Integer> sample = new ArrayList<>();
        for (int x = 0; x < sz; x++)
            for (int z = 0; z < sz; z++) {
                int xx = x0 + x, zz = z0 + z;
                top[x][z] = Battle.orElse(() -> w.getHighestBlockYAt(xx, zz, org.bukkit.HeightMap.MOTION_BLOCKING_NO_LEAVES), () -> w.getHighestBlockYAt(xx, zz));
                if ((x & 3) == 0 && (z & 3) == 0) sample.add(top[x][z]);
            }
        java.util.Collections.sort(sample);
        int ground = sample.isEmpty() ? Y : sample.get(sample.size() / 2);
        List<Spot> cover = new ArrayList<>(), open = new ArrayList<>(), far = new ArrayList<>(), ring = new ArrayList<>();
        double cx = centred ? px + 0.5 : x0 + sz / 2.0, cz = centred ? pz + 0.5 : z0 + sz / 2.0;
        double ox = px + 0.5, oz = pz + 0.5;
        int pzLine = pz - z0;
        for (int x = 2; x < sz - 2; x++)
            for (int z = 2; z < sz - 2; z++) {
                int y = top[x][z] + 1;
                if (Math.abs(y - 1 - ground) > 3 || !standing(w, x0 + x, y, z0 + z)) continue;
                Spot s = new Spot(x0 + x, y, z0 + z);
                boolean shield = false;
                for (int dx = -1; dx <= 1; dx++) if (w.getBlockAt(x0 + x + dx, y, z0 + z + 1).getType().isSolid() || w.getBlockAt(x0 + x + dx, y, z0 + z + 2).getType().isSolid()) shield = true;
                if (Math.abs(x0 + x + 0.5 - ox) <= 24 && z >= pzLine - 4 && z <= pzLine + 3 && shield) cover.add(s);
                double dc = Math.hypot(x0 + x + 0.5 - (centred ? cx : ox), z0 + z + 0.5 - (centred ? cz : oz));
                if (dc <= 4.5) open.add(s);
                if (z >= pzLine + d - 2 && z <= Math.min(sz - 4, pzLine + d + 10) && Math.abs(x0 + x + 0.5 - ox) <= 40) far.add(s);
                double dr = Math.hypot(x0 + x + 0.5 - cx, z0 + z + 0.5 - cz);
                if (dr >= 9 && dr <= Math.max(14, sz / 5.0)) ring.add(s);
            }
        Random r = new Random(((long) px << 20) ^ pz);
        if (cover.size() < 8) for (Spot s : open) if (cover.size() < 12) cover.add(s);
        if (cover.size() < 8) for (int x = 4; x < sz - 4 && cover.size() < 12; x += 2) {
            int y = top[x][Math.max(0, Math.min(sz - 1, pzLine))] + 1;
            if (standing(w, x0 + x, y, z0 + pzLine)) cover.add(new Spot(x0 + x, y, z0 + pzLine));
        }
        return new Layout(terrain, x0, z0, sz, spread(cover, r), spread(open, r), spread(far, r), spread(ring, r), ground - 8, ground + 24);
    }

    /** An item in stacks of at most 64. */
    static List<org.bukkit.inventory.ItemStack> stacks(String id, int n) {
        List<org.bukkit.inventory.ItemStack> l = new ArrayList<>();
        while (n > 0) { int k = Math.min(64, n); l.add(Items.make(id, k)); n -= k; }
        return l;
    }

    /** "12 × Raw meat, 1 × Raw hide". */
    static String spoilsText(List<org.bukkit.inventory.ItemStack> l) {
        Map<String, Integer> m = new LinkedHashMap<>();
        for (org.bukkit.inventory.ItemStack it : l) {
            String id = Items.id(it);
            String[] t = id == null ? null : Items.thing(id);
            m.merge(t != null ? t[3] : it.getType().name().toLowerCase(java.util.Locale.ROOT), it.getAmount(), Integer::sum);
        }
        List<String> out = new ArrayList<>();
        m.forEach((k, v) -> out.add(v + " × " + k));
        return String.join(", ", out);
    }

    /**
     * An enemy's figure: our own model (the Radmie, the Trhač) or the Minecraft stand-in, still, silent, its size by the statblock. A
     * person who wears the catalogue's pieces (TODO 93, Marek 11-30: *"it would be the best if armor vas visible for every NPC on the
     * character"*) stands as Paper's Mannequin, a man's shape that shows armour as a player does (an illager shows none); a server
     * without it, a pillager.
     */
    static LivingEntity spawn(World w, Foe foe, Location at, String name) {
        LivingEntity e;
        Creatures.Kind ck = foe.creature().isEmpty() ? null : Creatures.KINDS.get(foe.creature());
        if (ck != null && foe.core() != null && Core.out(foe.core())) ck = Creatures.KINDS.getOrDefault(foe.creature() + Core.DARK, ck);   // healed, it shines no more
        if (ck != null) e = Creatures.spawn(ck, at);
        else {
            EntityType type;
            try { type = EntityType.valueOf(foe.mob()); } catch (IllegalArgumentException ex) { type = EntityType.PILLAGER; }
            if (!foe.wears().isEmpty()) type = EntityType.MANNEQUIN;
            EntityType tt = type;
            Entity en = Battle.orElse(() -> w.spawnEntity(at, tt), () -> w.spawnEntity(at, EntityType.PILLAGER));
            e = en instanceof LivingEntity le0 ? le0 : (LivingEntity) w.spawnEntity(at, EntityType.PILLAGER);
            double sc = foe.scale();
            LivingEntity le = e;
            Battle.cosmetic(() -> { var a = le.getAttribute(Attribute.SCALE); if (a != null) a.setBaseValue(sc); });
        }
        LivingEntity le = e;
        if (le instanceof Mob m) { Battle.cosmetic(() -> m.setAI(false)); Battle.cosmetic(() -> m.setPersistent(false)); }
        if (foe.drone() != null && foe.drone().flying()) {   // TODO 28: a flyer hovers, its gravity off
            Battle.cosmetic(() -> le.setGravity(false));
            le.teleport(at.clone().add(0, Drones.HOVER, 0));
        }
        if (foe.swarm() > 0) Battle.cosmetic(() -> le.setInvisible(true));   // TODO 77: a swarm is its cloud (Raiders.swarm draws it)
        if (foe.unseen()) Battle.cosmetic(() -> le.setInvisible(true));   // TODO 77: the ghost dog's chameleon skin
        Battle.cosmetic(() -> le.setSilent(true));
        Battle.cosmetic(() -> le.setInvulnerable(true));
        Battle.cosmetic(() -> le.setRemoveWhenFarAway(false));
        Battle.cosmetic(() -> le.getEquipment().clear());
        Battle.cosmetic(() -> le.setCanPickupItems(false));
        le.customName(Component.text(name, NamedTextColor.RED));
        le.setCustomNameVisible(true);
        return le;
    }

    /**
     * TODO 93: a person's figure wears the pieces he was drawn ({@link Battle.Target#worn}), each in its slot as the item a search would
     * give (the set's material and dye: what protects him), with his kind's trim (who he is) and, on a Mannequin, the kind's name under
     * his own. Nothing drops from him: the pieces are the search's ({@link Loot#search}).
     */
    static void dress(LivingEntity e, Battle.Target t, WorldMap.Look look, String kindName) {
        if (look != null && !look.mark().isEmpty() && t.worn != null) {   // the 171st: his pieces bear his kind's mark, a search's too
            List<Character.Worn> marked = new ArrayList<>();
            for (Character.Worn wn : t.worn) marked.add(wn.marked(look.mark()));
            t.worn = marked;
        }
        org.bukkit.inventory.EntityEquipment eq = e.getEquipment();
        if (eq != null && t.worn != null) for (Character.Worn wn : t.worn) {
            org.bukkit.inventory.ItemStack it = Items.piece(wn);   // its mark shows as the kind's trim
            org.bukkit.inventory.EquipmentSlot slot = switch (wn.slot()) {
                case "Head" -> org.bukkit.inventory.EquipmentSlot.HEAD;
                case "Legs" -> org.bukkit.inventory.EquipmentSlot.LEGS;
                case "Feet" -> org.bukkit.inventory.EquipmentSlot.FEET;
                default -> org.bukkit.inventory.EquipmentSlot.CHEST;
            };
            eq.setItem(slot, it);
            if (e instanceof Mob) Battle.cosmetic(() -> eq.setDropChance(slot, 0f));   // a pillager stand-in; a Mannequin has no drop chance
        }
        if (e instanceof org.bukkit.entity.Mannequin m && kindName != null && !kindName.isEmpty())
            Battle.cosmetic(() -> m.setDescription(Component.text(kindName, NamedTextColor.GRAY)));
        String skin = e instanceof org.bukkit.entity.Mannequin ? skinFor(look) : null;
        t.skin = skin;
        if (skin != null && e instanceof org.bukkit.entity.Mannequin m)   // MockBukkit has no profiles: the choice is tested, t.skin
            Battle.cosmetic(() -> m.setProfile(io.papermc.paper.datacomponent.item.ResolvableProfile.resolvableProfile()
                    .skinPatch(sp -> sp.body(net.kyori.adventure.key.Key.key("falloutak", SKINS + skin))
                            .model(org.bukkit.profile.PlayerTextures.SkinModel.CLASSIC)).build()));
    }

    /** Where a skin's picture is in our pack: {@code falloutak:entity/people/<name>} = `textures/entity/people/<name>.png`. */
    static final String SKINS = "entity/people/";

    /**
     * TODO 93 (Marek 12-01: *"Require the pack, yes."*): a kind's skins are shown only when the server requires our pack (a url set,
     * `resource-pack.required`), else a player without it would see the missing texture's purple and black on every man.
     */
    static boolean skinsOn = false;

    /** One of the kind's skins for a man (the outfits' own stream), or null: none, or the pack not required. */
    static String skinFor(WorldMap.Look look) {
        if (!skinsOn || look == null || look.skins().isEmpty()) return null;
        return look.skins().get(OUTFITS.nextInt(look.skins().size()));
    }
}
