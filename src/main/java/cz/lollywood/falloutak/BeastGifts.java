package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.pick;
import static cz.lollywood.falloutak.Menus.say;

/**
 * WHAT AN ANIMAL'S GENE LETS A BODY DO (TODO 272; Lore `03b` §2; the 249th, Marek 12-29, of the fifteen gifts told him: *"these examples sound really good. Please add them."*). Each is a generic key of the gene
 * ({@link Data#WILD}; the numbers mine, EXAMPLE), so any gene, implant or effect that carries it works; the laws they hang on ask here:
 * <ul>
 * <li><b>the ears and the ground</b>: {@code heartbeat} (as before, and whoever sneaks within {@link #HARK} times as far has Sneak −{@link #HEARD}: *"hard counter against sneaks"*), {@code danger_sense} (−{@link #FELT} within it), {@code tremor},
 *   {@code heat_sight}, {@code echo}: {@link Battle#perceives}, a shot's light and smoke, an ambush on the road ({@link #ambush});</li>
 * <li><b>the body in a fight</b>: {@code headless} (he may move while down), {@code glide}, {@code pollen_cloud};</li>
 * <li><b>the table</b>: {@code fuel_food}, {@code meat_only}, {@code hibernate};</li>
 * <li><b>once a week</b>: {@code silk}, {@code dream_sweat};</li>
 * <li><b>the road</b>: {@code homing}, {@code strong_scent}, {@code wall_climb}; {@code gills}: {@link Character#noAir}.</li>
 * </ul>
 */
final class BeastGifts {
    private BeastGifts() {}

    static final int HARK = 5, HEARD = 100, FELT = 50, GLIDE_AP = 3, GLIDE_LEAST = 3, GLIDE_MOST = 20, CLOUD_AP = 3;
    static final double GLIDE_KG = 30, WEEK = 168;
    static final String SILK = "Spider silk";
    static final int THREADS = 10;

    // ------------------------------------------------------------------ who sneaks
    /** What the ears and the hunch of a watcher take off a sneaker's Sneak at this distance. */
    static double against(double heartbeat, double danger, double d) { return heartbeat > 0 && d <= heartbeat * HARK + 1e-9 ? HEARD : danger > 0 && d <= danger + 1e-9 ? FELT : 0; }

    /** The best ears of a party against a group that stalks it on the road. */
    static double ambush(List<Character> cs) {
        double b = 0;
        for (Character c : cs) if (!c.dead) b = Math.max(b, Genes.heartbeat(c) > 0 ? HEARD : c.other("danger_sense") > 0 ? FELT : 0);
        return b;
    }

    /** Whoever moves within his reach is felt through the ground or the water, a wall or not; the warm are seen, lit or not (a machine is cold). */
    static boolean senses(Character c, double d, boolean moved, boolean flying, boolean machine, boolean clear) {
        return c.other("tremor") > 0 && d <= c.other("tremor") + 1e-9 && moved && !flying || c.other("heat_sight") > 0 && d <= c.other("heat_sight") + 1e-9 && clear && !machine;
    }

    /** Within so many blocks he hears where they are: the dark and the smoke cost his shot nothing. */
    static void echo(Character c, double d, Combat.Shot sh) {
        if (c.other("echo") <= 0 || d > c.other("echo") + 1e-9) return;
        sh.lightLevel = 15;
        for (String g : Rules.OBSCURES.keySet()) sh.extra.remove(g);
    }

    // ------------------------------------------------------------------ a body that has not heard the news
    /** Marek, of the hen's gene: *"you can use move actions even in clinical death or pain."* */
    static boolean headless(Character c) { return c != null && !c.dead && c.other("headless") > 0; }

    /** He is down, and his legs are not: this turn he may move and nothing else. */
    static boolean runs(Character c, boolean lost) { return headless(c) && !Capers.down(c, lost).isEmpty(); }

    // ------------------------------------------------------------------ the wings
    /** Light enough to hang on them. */
    static boolean light(Character c) { return c.other("glide") > 0 && c.carriedKg - c.wornKg() <= GLIDE_KG; }

    /** What a fall leaves of its blocks: a glider none of the height his wings hold. */
    static double fall(Character c, double blocks) { return light(c) ? Math.max(0, blocks - c.other("glide")) : blocks; }

    /** In a fight: from where he stands down to the ground he looks at, twice as far as it is deep. */
    static String glide(Player p, Battle b) {
        Battle.State s = b.state(p);
        Character c = b.pl.character(p);
        if (c.other("glide") <= 0) return "! no wings that glide";
        String no = Bodies.refused(s, GLIDE_AP);
        if (no != null) return no;
        if (s.seat != null) return "! get off first";
        if (!light(c)) return "! too heavy: " + Txt.f(GLIDE_KG) + " kg in the pack at most";
        Location to = Bodies.landing(p, GLIDE_MOST);
        double deep = to == null ? 0 : p.getLocation().getY() - to.getY();
        if (deep < GLIDE_LEAST) return "! look at open ground at least " + GLIDE_LEAST + " blocks below you";
        if (Math.hypot(to.getX() - p.getLocation().getX(), to.getZ() - p.getLocation().getZ()) > 2 * deep + 1) return "! too far: two blocks on for each block down";
        if (s.fight.field != null && !s.fight.field.contains(to.toVector())) return "! that is over the edge of the map";
        if (!b.pay(p, s, c, GLIDE_AP, "gliding")) return "! " + GLIDE_AP + " AP";
        p.teleport(to);
        b.anchor(p, s);
        b.show(p, s, c, "you glide down " + Math.round(deep) + " blocks");
        return "You glide down " + Math.round(deep) + " blocks";
    }

    /** Once a fight: a cloud of his own pollen, as the Trhač's. */
    static String cloud(Player p, Battle b) {
        Battle.State s = b.state(p);
        Character c = b.pl.character(p);
        if (c.other("pollen_cloud") <= 0) return "! no flowers on you";
        String no = Bodies.refused(s, CLOUD_AP);
        if (no != null) return no;
        if (s.clouded) return "! once a fight";
        if (!b.pay(p, s, c, CLOUD_AP, "the pollen")) return "! " + CLOUD_AP + " AP";
        s.clouded = true;
        if (b.pl.zones != null) b.pl.zones.ball(p.getLocation().add(0, 1, 0), Creatures.POLLEN_RADIUS, "pollen", 1, Creatures.POLLEN_ROUNDS, c.name + "'s pollen");
        return "You shake yourself: a cloud of pollen " + Math.round(Creatures.POLLEN_RADIUS) + " blocks round you for " + Creatures.POLLEN_ROUNDS + " rounds";
    }

    static void buttons(Player p, Battle.State s, List<Ui.Btn> l) {
        Battle b = Menus.pl.battle;
        Character c = Menus.pl.character(p);
        if (c.other("glide") > 0) l.add(btn("Glide down", GLIDE_AP + " AP: to the open ground you look at, at least " + GLIDE_LEAST + " blocks below you, two on for each down; " + Txt.f(GLIDE_KG) + " kg in the pack at most",
                x -> { say(x, glide(x, b)); Menus.fightActions(x); }));
        if (c.other("pollen_cloud") > 0 && !s.clouded) l.add(btn("Shake out your pollen", CLOUD_AP + " AP, once a fight: a cloud that hides whoever stands in it, for " + Creatures.POLLEN_ROUNDS + " rounds",
                x -> { say(x, cloud(x, b)); Menus.fightActions(x); }));
    }

    // ------------------------------------------------------------------ the table
    /** What an Oil drinker can drink; the wood, the coal and the gas he leaves. */
    static final Set<String> DRINKS = Set.of("Ropák oil", "Rendered fat", "Rapeseed oil", "Linseed oil", "Ropák diesel", "Biodiesel", "E-fuel", "Pre-war diesel", "Petrol");
    /** What grew: it feeds a meat eater by half. */
    static final Set<String> GROWN = Set.of("Wild greens", "Wild mushrooms", "Bran", "Hay", "Oil cake", "Field potatoes", "Field mushrooms", "Field grain", "Field beans", "Leached food", "Potash-grown crops",
            "Skimmed-field crops", "Field flour", "Potatoes", "Mushrooms", "Sauerkraut", "Dried roots", "Preserves", "Milled flour", "Bramboračka", "Bramboráky", "Rice", "Flour", "Dried beans", "Grain");

    /** The share of a portion a meat eater gets out of it. */
    static double fed(Character c, String name) { return c.other("meat_only") > 0 && name != null && GROWN.contains(name) ? 1 - Math.min(1, c.other("meat_only")) : 1; }

    static String fuel(Player p, Character c, String id) {
        String[] th = Items.thing(id);
        if (c.other("fuel_food") <= 0 || th == null || !DRINKS.contains(th[3])) return "! not for your stomach";
        String no = Meals.cannotEat(c);
        if (no != null) return "! " + no;
        if (!Items.take(p, id)) return "! it is gone";
        double got = Meals.PORTION * (1 + c.skill("Survival") / 100);
        Meals.bump(c, Rules.Stat.FOOD, got);
        return "Drank " + th[3] + ": Food +" + Math.round(got);
    }

    /** Asleep in the base he runs as low as a badger in winter: what is left of the hour's food and water. */
    static double hibernates(Character c) { return c.sleeping && !c.outside ? 1 - Math.min(0.9, c.other("hibernate")) : 1; }

    // ------------------------------------------------------------------ once a week
    /** Hours till the next is ready (0 = now); the first a week after the gene took hold. */
    static double wait(Character c, String key) {
        double last = c.weekly.computeIfAbsent(key, k -> c.now());
        return Math.max(0, last + WEEK - c.now());
    }

    private static String weekly(Player p, Character c, String key, String id, int n, String what) {
        if (c.other(key) <= 0) return "! not in your body";
        double w = wait(c, key);
        if (w > 1e-9) return "! about " + (int) Math.ceil(w) + " h more";
        c.weekly.put(key, c.now());
        Items.give(p, id, n);
        Menus.pl.save(p.getUniqueId());
        return what;
    }

    static String silk(Player p, Character c) { return weekly(p, c, "silk", Items.thingId("Textile", 1, 2, SILK), THREADS, "You draw a week's thread: " + THREADS + " × " + SILK + " (Textile I)"); }

    static String sweat(Player p, Character c) { return weekly(p, c, "dream_sweat", Dream.DOSE, 1, "You scrape your own skin: 1 × Dream (Chems IV)"); }

    /** The Actions menu's buttons. */
    static List<Ui.Btn> actions(Player p, Character c) {
        List<Ui.Btn> b = new ArrayList<>();
        if (c.other("silk") > 0) b.add(btn("Draw your silk" + ready(c, "silk"), THREADS + " units of " + SILK + " a week, out of your own spinnerets", x -> { say(x, silk(x, c)); Menus.actions(x); }));
        if (c.other("dream_sweat") > 0) b.add(btn("Scrape off your Dream" + ready(c, "dream_sweat"), "a dose a week, off your own skin", x -> { say(x, sweat(x, c)); Menus.actions(x); }));
        if (c.other("fuel_food") > 0) {
            Map<String, Integer> carry = Items.carried(p);
            List<String> ids = new ArrayList<>();
            for (String id : carry.keySet()) { String[] th = Items.thing(id); if (th != null && th[0].equals("Fuel") && DRINKS.contains(th[3])) ids.add(id); }
            if (!ids.isEmpty()) b.add(btn("Drink fuel", "a unit of it is a meal to you", x -> pick(x, "Drink fuel", "A unit of it is a meal to you, and no harm in it.", ids, id -> Items.thing(id)[3] + " (" + carry.get(id) + ")", id -> "",
                    (y, id) -> { say(y, fuel(y, c, id)); Menus.actions(y); }, Menus::actions)));
        }
        return b;
    }

    private static String ready(Character c, String key) { double w = wait(c, key); return w <= 1e-9 ? "" : " (in " + (int) Math.ceil(w) + " h)"; }

    // ------------------------------------------------------------------ the road
    /** Home by the shortest way: the best of the group shows it. */
    static double homing(List<Character> cs) {
        double b = 0;
        for (Character c : cs) if (!c.dead) b = Math.max(b, c.other("homing"));
        return 1 + b;
    }

    /** How well a beast's nose finds the group: twice where one of them reeks, half where none of them smells at all. */
    static double scent(List<Character> cs) { return cs.stream().anyMatch(c -> !c.dead && c.other("strong_scent") > 0) ? 2 : cs.stream().allMatch(Genes::noScent) ? 0.5 : 1; }

    /** Told at his turn. */
    static String told(Character c, boolean lost) { return c.name + " is down (" + Capers.down(c, lost) + "), and his legs have not heard of it: he may move."; }
}
