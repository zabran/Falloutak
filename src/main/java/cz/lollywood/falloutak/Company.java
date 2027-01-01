package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import java.util.UUID;
import java.util.function.Predicate;

import static cz.lollywood.falloutak.Menus.line;

/**
 * WHO COMES ALONG AND WHAT HE NEEDS (the 216th, Marek 12-26, on the count of animals one could lead: *"the limit seems artificial, since there is no longer any limit to the
 * number of sapient NPC that can follow you. I would remove it and instead focuse on having the logistical need (the food, water, etc. + the space in vehicals if used) for
 * every part of the party."*). Nobody is counted any more: the trained animals ({@link Training}), the woken robots ({@link Programs}), the figurants that follow a player
 * ({@link Npcs}) and the beasts that draw the party's carts each need their day while the party is away from home.
 * <p><b>Going short is the survival system's</b> (the 217th: *"we already have rules for going short - please, see survival system"*; {@code 04-SURVIVAL} §1, §3): each has the
 * Food and the Water bar of {@link Rules#max}, a figurant his own, an animal and a robot by its statblock's Endurance (a robot's Food is its Power). A day on the road is
 * {@value #WALK} hours walked and the rest at rest, slowed by the Starvation stage; a whole portion or litre is taken as soon as the bar has room for it, the emptiest first, out
 * of the party's packs, the leader's first. The stages (Minor to Deadly) take the attributes by their row in {@code effects.json}: a figurant's by himself, an animal's and a
 * robot's in a fight as the poison's do ({@link Battle#poisonDart}), a team's pace by the Strength and the Endurance left. An empty bar is death (04 §1); a machine without
 * power stands still.
 * <ul>
 *   <li><b>people</b>: clean food by their template and Survival, eaten and drunk with its harms ({@link Meals#eat}); a ghoul the hot food;</li>
 *   <li><b>animals</b>: a day's loss = their head's fodder and water in the pens ({@link Production#HEAD_FEED}, {@link Production#headWater}); a grazer grazes for the season's share;</li>
 *   <li><b>robots</b>: a day's loss = a unit of Power III, or a third of a Power IV (a fusion cell's three days, as the drones') [mine];</li>
 *   <li><b>the dead that walk</b> ({@link Risen}): nothing but the room.</li>
 * </ul>
 * Water is carried only where the land has none that is clean (the caravans' law); at home the base feeds them.
 * <p><b>Room</b>: in a motor every man and every robot of a man's weight takes a seat, the animals and the heavy robots their weight out of its load; beside a cart, a saddle or
 * a bicycle they walk. Somebody without room = nobody rides, all walk beside it (the old law of the seats).
 */
final class Company {
    private Company() {}

    enum Eats { CLEAN("clean food"), HOT("food"), FODDER("fodder"), CHARGE("charge"); final String word; Eats(String w) { word = w; } }

    /**
     * One of them: a day's portions on the road (a robot's in days of charge) and what each puts on his bar, the litres and theirs, his weight; {@code seat}: he sits as a man
     * does; {@code a}: his statblock's attributes (null: he needs nothing, or he has a sheet of his own, {@code man}).
     */
    record One(String key, String name, Eats eats, double food, double portion, double water, double litre, double kg, boolean seat, int[] a, Character man) {
        boolean needs() { return a != null || man != null; }
    }

    /** The hours walked of a day on the road (the caravans' day), what it costs a man at rest else in food, a day's water, the most he drinks in a day (1.25 l an hour awake). */
    static final int WALK = 8, MOST = 20;
    static final double ROAD = WALK * Rules.ACT_FOOD.get("walk") + 24 - WALK, WATER = 24 * Rules.WATER_LOSS;
    static final double SEAT_KG = 150, GOAT_KG = 60;
    /** The days of a robot's work in a unit of Power by its tier [mine; IV = the drones' three days]. */
    static final double[] CHARGE = {0, 0, 1.0 / 3, 1, 3};
    /** What each eats first: the tiers of Food. */
    private static final Map<Eats, int[]> TIERS = Map.of(Eats.CLEAN, new int[]{3, 4, 2, 1}, Eats.HOT, new int[]{1, 2, 3, 4}, Eats.FODDER, new int[]{1, 2, 3, 4}, Eats.CHARGE, new int[]{3, 4, 2});
    private static final int[] DRINKS = {3, 2, 1, 4}, GOAT = {4, 6, 5, 1, 2, 7, 5};
    /** Nobody takes these from a pack by himself ({@link Flesh}). */
    private static final Set<String> NEVER = Set.of(Flesh.RAW, Flesh.CLEAN, Flesh.STEW, Flesh.DISH, Flesh.CULTURED);

    // ------------------------------------------------------------------ who they are
    static One of(Production.Beast b) {
        Training.Kind k = Training.kind(b);
        if (k == null) return null;
        Arena.Foe f = Arena.statblock(k.foe());
        return body("beast:" + b.id, b.name + " (" + k.one() + ")", Eats.FODDER, Production.HEAD_FEED[k.tier()][k.rarity()], grazed(k.tier(), k.rarity()), Production.headWater(k.tier(), k.rarity()),
                f == null ? GOAT_KG : f.massKg(), false, f == null ? GOAT : f.a());
    }

    /** One without a sheet: {@code full} its day's portions, {@code share} of them carried, {@code litres} its day's water. */
    private static One body(String key, String name, Eats eats, double full, double share, double litres, double kg, boolean seat, int[] a) {
        double slow = Rules.FOOD_ADAPT[Rules.fallingLevel(share(key, Rules.Stat.FOOD))];
        return new One(key, name, eats, full * share * slow, full <= 0 ? 0 : ROAD / full, litres, litres <= 0 ? 0 : WATER / litres, kg, seat, a, null);
    }

    /** The share of its fodder a head does not find itself on the road: a grazer grazes for the season's. */
    private static double grazed(int tier, int rarity) { return Production.GRAZES[tier][rarity] ? Production.FED_SHARE[Math.floorMod(Travel.season, 4)] : 1; }

    static double feed(int tier, int rarity) { return Production.HEAD_FEED[tier][rarity] * grazed(tier, rarity); }

    static One of(Population.Person r) {
        double kg = Machines.mass(r.from);
        Arena.Foe f = Arena.FOES.get(r.from);
        return body("robot:" + r.name, r.name, Eats.CHARGE, 1, 1, 0, kg, kg <= SEAT_KG, f == null ? GOAT : f.a());
    }

    static One of(String name, Character c) {
        double gain = 1 + Math.max(0, c.skill("Survival")) / 100, food = loss(c, Rules.Stat.FOOD);
        if (c.synthetic()) return new One("npc:" + name, name, Eats.CHARGE, food / ROAD, ROAD, 0, 0, Rules.BODY_KG, true, null, c);
        return new One("npc:" + name, name, c.isGhoul() ? Eats.HOT : Eats.CLEAN, food / (Meals.PORTION * gain), Meals.PORTION * gain, loss(c, Rules.Stat.WATER) / (Meals.LITRE * gain), Meals.LITRE * gain,
                Rules.BODY_KG, true, null, c);
    }

    /** What a figurant's own body loses in a day on the road ({@link Character#hourly}: his template, genes, effects, the stage's slowing). */
    static double loss(Character c, Rules.Stat st) {
        boolean w = c.walking, f = c.baseFood, d = c.baseWater, o = c.outside;
        try {
            c.baseFood = c.baseWater = false;
            c.outside = c.walking = true;
            double on = c.hourly(st);
            c.walking = false;
            return Math.max(0, -(WALK * on + (24 - WALK) * c.hourly(st)));
        } finally { c.walking = w; c.baseFood = f; c.baseWater = d; c.outside = o; }
    }

    /** The beasts that draw one of the party's carts, or are ridden. */
    static One team(Production.Building b) {
        Production.Drive d = Vehicles.drive(b);
        if (d.draught <= 0) return null;
        Training.Kind k = Training.KINDS.get(Vehicles.TRHAC.equals(d.beast) ? Vehicles.TRHAC : "Horses");
        return body("team:" + b.id, b.name + "'s " + (d.draught == 1 ? "beast" : "team"), Eats.FODDER, d.draught * Production.HEAD_FEED[k.tier()][k.rarity()], grazed(k.tier(), k.rarity()),
                d.draught * Production.headWater(k.tier(), k.rarity()), 0, false, Arena.FOES.get(k.foe()).a());
    }

    /** All that follow this player. */
    static List<One> of(FalloutakPlugin pl, UUID who) {
        List<One> l = new ArrayList<>();
        for (Production.Beast b : Training.with(pl.production, who.toString())) { One o = of(b); if (o != null) l.add(o); }
        if (pl.roster != null) for (Population.Person r : Programs.robots(pl.roster.pop)) if (r.with.equals(who.toString())) l.add(of(r));
        Character his = pl.characters.get(who);   // the dead that walk for him: no need but the room
        if (his != null) for (Risen.One r : his.risen) l.add(new One(r.id, r.name + " (risen)", Eats.CLEAN, 0, 0, 0, 0, Risen.FOE.massKg(), true, null, null));
        for (String n : Npcs.followers(who)) { Character c = pl.npc(n); if (c != null && !c.dead) l.add(of(n, c)); }
        return l;
    }

    // ------------------------------------------------------------------ the room in a motor
    /** Has everybody a place in it: the men their seats, then the rest; and the kilos of its load they take. */
    record Room(boolean all, double kg, String why) {}

    static Room room(List<One> company, int players, int seats, double loadKg) {
        int men = players;
        for (One o : company) if (o.man() != null) men++;
        if (men > seats) return new Room(false, 0, men + " of you and " + seats + (seats == 1 ? " seat" : " seats"));
        int free = seats - men;
        double kg = 0;
        for (One o : company) {
            if (o.man() != null || o.kg() <= 0) continue;
            if (o.seat() && free > 0) { free--; continue; }
            kg += o.kg();
            if (kg > loadKg) return new Room(false, 0, "no room for " + o.name());
        }
        return new Room(true, kg, "");
    }

    /** All that follow these characters' players. */
    static List<One> of(FalloutakPlugin pl, List<Character> cs) {
        List<One> l = new ArrayList<>();
        if (pl != null) for (Map.Entry<UUID, Character> e : pl.characters.entrySet()) for (Character c : cs) if (c == e.getValue()) l.addAll(of(pl, e.getKey()));
        return l;
    }

    // ------------------------------------------------------------------ the day's end on the road
    /** Is there clean water to be had where the party stands (the caravans' law, {@link Caravans#keepDay}). */
    static boolean drawn() {
        if (Travel.map == null || Double.isNaN(Travel.pi)) return true;
        WorldMap.Place q = Caravans.nearestTown(Travel.pi, Travel.pj);
        Map<String, Double> land = q == null ? null : Barter.landOf(q.name());
        return (land == null || land.getOrDefault("clean", 1.0) >= Caravans.CLEAN_WATER) && (q == null || Barter.lack(q.name(), "Water") <= 0);
    }

    /** Does this one see to the carts' beasts: the first of the players of the party that are out. */
    private static boolean teamster(FalloutakPlugin pl, Player p) {
        for (Player q : Travel.party(p)) if (q != p && pl.character(q).outside && q.getUniqueId().compareTo(p.getUniqueId()) < 0) return false;
        return true;
    }

    static List<One> mouths(FalloutakPlugin pl, Player p) {
        List<One> l = of(pl, p.getUniqueId());
        if (teamster(pl, p)) for (Production.Building b : Vehicles.with(pl.production, Vehicles.PARTY)) { One o = team(b); if (o != null) l.add(o); }
        return l;
    }

    /** A day of all that follow him: the day's loss off their bars, what they eat and drink out of the packs, who dies of it. Null when there is nothing to tell. */
    static String day(FalloutakPlugin pl, Player p, Character c) {
        if (pl == null || pl.roster == null) return null;
        List<One> l = mouths(pl, p);
        l.removeIf(o -> !o.needs());
        if (l.isEmpty()) return null;
        if (!c.outside) {   // at home the base feeds them
            List<One> fed = l.stream().filter(o -> BARS.stream().anyMatch(st -> lack(o, st) > 1e-6)).toList();   // who was full stays so: a week passed at home is no seven saves
            for (One o : fed) for (Rules.Stat st : BARS) put(o, st, max(o, st));
            if (!fed.isEmpty()) saved(pl, fed);
            return null;
        }
        List<Player> packs = new ArrayList<>();
        packs.add(p);
        for (Player q : Travel.party(p)) if (q != p && pl.character(q).outside) packs.add(q);
        for (One o : l) { put(o, Rules.Stat.FOOD, bar(o, Rules.Stat.FOOD) - o.food() * o.portion()); put(o, Rules.Stat.WATER, bar(o, Rules.Stat.WATER) - o.water() * o.litre()); }
        List<String> news = new ArrayList<>();
        StringJoiner lack = new StringJoiner(", ");
        Set<String> hungry = serve(l, Rules.Stat.FOOD, o -> eat(o, packs, news));
        for (Eats e : Eats.values()) {
            double n = 0;
            for (One o : l) if (o.eats() == e && hungry.contains(o.key())) n += Math.floor(lack(o, Rules.Stat.FOOD) / o.portion() + 1e-9);
            if (e == Eats.CHARGE && packs.stream().anyMatch(q -> Items.carried(q).keySet().stream().anyMatch(Flaws::isCell))) continue;   // a bigger cell waits for its room
            if (n > 0) lack.add(e == Eats.CHARGE ? Txt.f(n) + (n == 1 ? " day of charge" : " days of charge") : Txt.f(n) + (n == 1 ? " portion of " : " portions of ") + e.word);
        }
        boolean land = drawn();
        Map<String, Integer> drunk = new HashMap<>();
        Set<String> dry = serve(l, Rules.Stat.WATER, o -> drink(o, land ? null : packs, drunk, news));
        double litres = 0;
        for (One o : l) if (dry.contains(o.key()) && drunk.getOrDefault(o.key(), 0) < most(o)) litres += Math.floor(lack(o, Rules.Stat.WATER) / o.litre() + 1e-9);
        if (litres > 0) lack.add(Txt.f(litres) + " l of water");
        for (One o : l) {
            boolean thirst = bar(o, Rules.Stat.WATER) <= 1e-9;
            if (o.eats() == Eats.CHARGE) { if (bar(o, Rules.Stat.FOOD) <= 1e-9) news.add(o.name() + " stands still: no power"); }
            else if (thirst || bar(o, Rules.Stat.FOOD) <= 1e-9) { dies(pl, o); news.add(o.name() + " died of " + (thirst ? "thirst" : "hunger")); }
        }
        saved(pl, l);
        if (lack.length() == 0 && news.isEmpty()) return null;
        String ill = String.join(", ", l.stream().filter(o -> !stages(o).isEmpty()).map(o -> o.name() + " (" + String.join(", ", stages(o)) + ")").toList());
        return (lack.length() == 0 ? "Those with you" : "Those with you went short of " + lack) + (ill.isEmpty() ? "" : ": " + ill) + (news.isEmpty() ? "" : "; " + String.join("; ", news)) + ".";
    }

    /** Whole portions or litres round the company, the emptiest bar first, until no bar has room for one more or there is none: who still lacks one. */
    private static Set<String> serve(List<One> l, Rules.Stat st, Predicate<One> takes) {
        Set<String> none = new HashSet<>();
        while (true) {
            One who = null;
            for (One o : l) if (unit(o, st) > 0 && !none.contains(o.key()) && lack(o, st) >= unit(o, st) - 1e-9 && (who == null || bar(o, st) / max(o, st) < bar(who, st) / max(who, st))) who = o;
            if (who == null) return none;
            if (!takes.test(who)) none.add(who.key());
        }
    }

    /** One portion (a robot a cell) out of the packs. */
    private static boolean eat(One o, List<Player> packs, List<String> news) {
        boolean power = o.eats() == Eats.CHARGE;
        if (o.man() != null && !power && Meals.cannotEat(o.man()) != null) return false;
        for (int tier : TIERS.get(o.eats())) {
            if (power && CHARGE[tier] * o.portion() > lack(o, Rules.Stat.FOOD) + 1e-9) continue;   // a fusion cell waits until all of it goes in
            String[] t = take(packs, power ? "Power" : "Food", tier);
            if (t == null) continue;
            if (power || o.man() == null) put(o, Rules.Stat.FOOD, bar(o, Rules.Stat.FOOD) + (power ? CHARGE[tier] : 1) * o.portion());
            else caught(o, Meals.eat(o.man(), tier, Integer.parseInt(t[2]), t[3], Hud.rnd()), news);
            return true;
        }
        return false;
    }

    /** One litre, out of the packs or ({@code packs} null) of the land's clean water; dry past Advanced the plain water counts less ({@link Meals#plainWaterShare}). */
    private static boolean drink(One o, List<Player> packs, Map<String, Integer> drunk, List<String> news) {
        if (o.man() != null && Meals.cannotDrink(o.man()) != null || drunk.getOrDefault(o.key(), 0) >= most(o)) return false;
        if (packs != null) {
            String[] t = null;
            int tier = 0;
            for (int k : DRINKS) if (t == null) { t = take(packs, "Water", k); tier = k; }
            if (t == null) return false;
            drunk.merge(o.key(), 1, Integer::sum);
            if (o.man() != null) { o.man().tries.remove("drink"); caught(o, Meals.drink(o.man(), tier, t[3], Hud.rnd()), news); return true; }
        } else drunk.merge(o.key(), 1, Integer::sum);
        put(o, Rules.Stat.WATER, bar(o, Rules.Stat.WATER) + o.litre() * Meals.plain(Rules.fallingLevel(bar(o, Rules.Stat.WATER) / max(o, Rules.Stat.WATER))));
        return true;
    }

    private static void caught(One o, String told, List<String> news) { if (told.contains("CAUGHT")) news.add(o.name() + ": " + told.substring(told.indexOf("; ") + 2)); }

    /** The litres it can drink in a day: a man {@value #MOST}, the others as many of their days' needs. */
    private static int most(One o) { return (int) Math.ceil(MOST * (o.man() != null ? 1 : o.water() * Meals.LITRE / WATER)); }

    /** The first unit of this tier in the packs, the commonest first; its parts, or null. */
    private static String[] take(List<Player> packs, String type, int tier) {
        for (Player q : packs)
            for (String id : Items.carried(q).keySet().stream().sorted(Comparator.comparingInt(Company::rarity)).toList()) {
                String[] t = Items.thing(id);
                if (t != null && t[0].equals(type) && t[1].equals(String.valueOf(tier)) && !NEVER.contains(t[3]) && Items.take(q, id)) return t;
            }
        return null;
    }

    private static int rarity(String id) { String[] t = Items.thing(id); return t == null ? 0 : Integer.parseInt(t[2]); }

    /** An animal is gone from the herd, a team with its trained heads (the cart stays where it stands), a man lies dead. */
    private static void dies(FalloutakPlugin pl, One o) {
        if (o.man() != null) { o.man().dead = true; Npcs.fell(o.name()); return; }
        String id = o.key().substring(o.key().indexOf(':') + 1);
        if (o.key().startsWith("beast:")) { Training.fell(pl.production, pl.base, id); return; }
        for (Production.Building b : Vehicles.with(pl.production, Vehicles.PARTY)) if (o.key().equals("team:" + b.id)) {
            Production.Drive d = Vehicles.drive(b);
            List<Production.Beast> team = new ArrayList<>(Training.knowing(pl.production, Vehicles.task(d), ""));
            team.removeIf(x -> Vehicles.TRHAC.equals(d.beast) != Vehicles.TRHAC.equals(x.kind));
            for (int k = 0; k < Math.min(d.draught, team.size()); k++) Training.fell(pl.production, pl.base, team.get(k).id);
            Vehicles.leave(b);
        }
    }

    // ------------------------------------------------------------------ the bars (04 §1)
    private static final List<Rules.Stat> BARS = List.of(Rules.Stat.FOOD, Rules.Stat.WATER);

    private static Map<String, Double> kept() { return Menus.pl == null || Menus.pl.roster == null ? Map.of() : Menus.pl.roster.pop.bars; }

    /** The share left of a bar of one without a sheet (kept only while something is missing). */
    static double share(String key, Rules.Stat st) { return kept().getOrDefault(key + "|" + st, 1.0); }

    static double max(One o, Rules.Stat st) { return o.man() != null ? o.man().max(st) : Rules.max(st, o.a(), 0, 0, 0, 0); }

    static double bar(One o, Rules.Stat st) { return o.man() != null ? o.man().survival.getOrDefault(st, max(o, st)) : share(o.key(), st) * max(o, st); }

    private static double lack(One o, Rules.Stat st) { return max(o, st) - bar(o, st); }

    private static double unit(One o, Rules.Stat st) { return st == Rules.Stat.FOOD ? o.portion() : o.litre(); }

    private static void put(One o, Rules.Stat st, double v) {
        double m = max(o, st);
        v = Math.max(0, Math.min(m, v));
        if (o.man() != null) o.man().survival.put(st, v);
        else if (v >= m - 1e-9) kept().remove(o.key() + "|" + st);
        else kept().put(o.key() + "|" + st, v / m);
    }

    private static void saved(FalloutakPlugin pl, List<One> l) {
        for (One o : l) if (o.man() != null) pl.saveNpc(o.name());
        pl.roster.save();
    }

    /** Its stages of hunger and thirst as it names them (a machine's Power Loss). */
    static List<String> stages(One o) {
        List<String> l = new ArrayList<>();
        for (Rules.Stat st : BARS) {
            String s = o.man() != null ? o.man().label(o.man().stageNow(st)) : Rules.stage(st, share(o.key(), st), 1);
            if (s != null) l.add(o.eats() == Eats.CHARGE ? s.replace("Starvation", "Power Loss") : s);
        }
        return l;
    }

    /** What the stages leave of these attributes (never below 1, as the poison's in a fight). */
    static int[] left(String key, int[] a) {
        int[] r = a.clone();
        for (Rules.Stat st : BARS) {
            Data.EffectRow row = Data.EFFECTS.get(String.valueOf(Rules.stage(st, share(key, st), 1)));
            if (row != null) for (int i = 0; i < r.length; i++) r[i] += row.mods()[i];
        }
        for (int i = 0; i < r.length; i++) r[i] = Math.max(Math.min(1, a[i]), r[i]);
        return r;
    }

    /** An animal or a robot into a fight with what hunger and thirst left it: its attributes, and the HP they carry (a man's: S + 2 E). */
    static void weaken(Battle.Target t, String key) {
        int[] r = left(key, t.a);
        int hp = Rules.hpMax(r, 0) - Rules.hpMax(t.a, 0);
        if (hp < 0) { t.hpMax = Math.max(1, t.hpMax + hp); t.hp = Math.max(1, Math.min(t.hp, t.hpMax)); }
        System.arraycopy(r, 0, t.a, 0, r.length);
    }

    /** The pace of a cart's team: the smaller of the Strength and the Endurance left to it ({@link Vehicles.Ride#kmh}) [mine]. */
    static double pace(Production.Building b) {
        One o = team(b);
        if (o == null) return 1;
        int[] r = left(o.key(), o.a());
        return Math.min((double) r[Rules.S] / o.a()[Rules.S], (double) r[Rules.E] / o.a()[Rules.E]);
    }

    /** A robot on the road with its power at 0. */
    static boolean still(Population.Person r) { return !r.with.isEmpty() && share("robot:" + r.name, Rules.Stat.FOOD) <= 1e-9; }

    /** A machine character's own cell from his pack (the 217th: the road has no charging point): "! why" or what it did. */
    static String cell(Player p, Character c) {
        double m = c.max(Rules.Stat.FOOD), v = c.survival.getOrDefault(Rules.Stat.FOOD, m);
        for (int tier : TIERS.get(Eats.CHARGE)) if (take(List.of(p), "Power", tier) != null) {
            c.survival.put(Rules.Stat.FOOD, Math.min(m, v + CHARGE[tier] * ROAD));
            return "Power " + Math.round(c.survival.get(Rules.Stat.FOOD)) + "/" + Math.round(m) + " (a unit of Power " + Rules.roman(tier) + ")";
        }
        return "! no unit of Power II or better in your pack";
    }

    /** The fodder a day the herd at home does not eat: those who are out with a player, and the carts' teams. */
    static double awayFeed(FalloutakPlugin pl, Production p, String careKind) {
        if (pl == null) return 0;
        double f = 0;
        boolean out = false;
        for (Map.Entry<UUID, Character> e : pl.characters.entrySet()) {
            if (!e.getValue().outside || e.getValue().dead) continue;
            out = true;
            for (Production.Beast b : Training.with(p, e.getKey().toString())) { Training.Kind k = Training.kind(b); if (k != null && Production.careKind(k.tier()).equals(careKind)) f += feed(k.tier(), k.rarity()); }
        }
        if (out) for (Production.Building b : Vehicles.with(p, Vehicles.PARTY)) {
            One o = team(b);
            if (o != null && Production.careKind(Vehicles.TRHAC.equals(Vehicles.drive(b).beast) ? Training.KINDS.get(Vehicles.TRHAC).tier() : 3).equals(careKind)) f += o.food();
        }
        return f;
    }

    // ------------------------------------------------------------------ told
    /** What a day of them takes: "3 portions of fodder, 7 l of water (the land here has it)". */
    static String needs(List<One> l) {
        Map<Eats, Double> n = new LinkedHashMap<>();
        double w = 0;
        for (One o : l) { n.merge(o.eats(), o.food(), Double::sum); w += o.water(); }
        StringJoiner j = new StringJoiner(", ");
        n.forEach((e, v) -> { if (v > 0.049) j.add(Txt.f(Math.round(v * 10) / 10.0) + (e == Eats.CHARGE ? v == 1 ? " day of charge (Power III, IV = 3)" : " days of charge (Power III, IV = 3)" : " portions of " + e.word)); });
        if (w > 0.049) j.add(Txt.f(Math.round(w * 10) / 10.0) + " l of water" + (drawn() ? " (the land here has it)" : " (none clean here)"));
        return j.length() == 0 ? "nothing: they graze and drink on the way" : j.toString();
    }

    /** On the travel menu and the animals' and robots' pages: who is with him, their day, who goes hungry or thirsty. */
    static void lines(FalloutakPlugin pl, Player p, List<Component> lines) {
        List<One> l = mouths(pl, p);
        if (l.isEmpty()) return;
        List<String> names = l.stream().map(One::name).toList();
        lines.add(line("With you: " + (names.size() <= 6 ? String.join(", ", names) : names.size() + " in all") + ". Their day on the road: " + needs(l) + "; out of your packs.", NamedTextColor.AQUA));
        List<String> ill = l.stream().filter(o -> o.needs() && !stages(o).isEmpty()).map(o -> o.name() + " (" + String.join(", ", stages(o)) + ")").toList();
        if (!ill.isEmpty()) lines.add(line("Going short: " + String.join(", ", ill) + ". As your own Food and Water: at 0 they die, a machine stands still.", NamedTextColor.RED));
    }
}
