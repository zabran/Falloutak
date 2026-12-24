package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.line;
import static cz.lollywood.falloutak.Menus.say;
import static cz.lollywood.falloutak.Menus.tellGm;

/**
 * The giant bees at the base (`OPEN.md` 61, RULED 12-03 (2), Marek: *"you need to either tame a queen (harder, as you need to get
 * inside existing colony and survive), steal queen as young or buy it as young."* · *"You should need a few drons tamed, but that
 * should be trivial."*). At a wild colony met on the world map (`creature:bees`):
 * <ul>
 *   <li><b>tame drones</b>: Biology against the drone's need by its strength ({@link Rules#tameNeed}: no sting, so the least), in
 *   spring and summer, when a colony raises them [real: drones from spring, driven out in autumn];</li>
 *   <li><b>steal a young queen</b>: a capped queen cell lifted out unnoticed, Sneak against {@link #STEAL_NEED} (a check, no roll), in
 *   spring and summer [real: queen cells in the swarming season]; failed, the colony rises: the hive's fight;</li>
 *   <li><b>enter the hive</b>: the whole colony defends it ({@link #RAID_FACTOR} the bees met) on the battle map, they act first; WON
 *   (every bee dead or gone), the hive lies open and the laying queen is tamed by Biology against her need;</li>
 *   <li><b>buy a young queen</b> from the traders (the barter, a stand-in until trade is ruled: they trade with the Pirates), in spring
 *   and summer, by chance.</li>
 * </ul>
 * A queen and {@link #DRONES} drones found a colony in the base's store (Livestock IV R2, the catalogue's {@link #COLONY}); the apiary
 * takes its honey, the medical honey and the wax (`07b`). [the numbers mine, EXAMPLE; the drones for every queen, his words as said]
 */
final class Bees {
    private Bees() { }

    static final String KIND = "creature:bees", QUEEN_FOE = "bee_queen", DRONE_FOE = "bee_drones";
    static final String YOUNG = "young", LAYING = "laying";
    /** The colony's row in the base (the catalogue's Livestock IV R2). */
    static final String COLONY = "Giant bee colony";
    static final int COLONY_TIER = 4, COLONY_RARITY = 2;
    /** "A few" drones [EXAMPLE]; the Sneak a queen cell needs [EXAMPLE]; the whole colony against a raid, × the bees met [EXAMPLE]. */
    static final int DRONES = 3, STEAL_NEED = 40;
    static final double RAID_FACTOR = 2;
    /** The traders carry a young queen in spring and summer this often [EXAMPLE]; her price as a Tier IV R1 item (the barter's). */
    static final double SALE_CHANCE = 0.25;
    static final int QUEEN_TIER = 4, QUEEN_RARITY = 1;

    /** The hive's fight now; where a won raid left the hive open (the party's spot), else NaN. */
    static Battle.Fight raidFight;
    static double openI = Double.NaN, openJ = Double.NaN;
    /** The traders met now carry a young queen (drawn with their wares). */
    static boolean queenForSale;

    /** Spring and summer: queen cells and drones [real]. */
    static boolean youngSeason(int season) { return season == 1 || season == 2; }

    static boolean colony(Travel.Met m) { return m != null && m.e.kind().key().equals(KIND); }

    /** A caste's taming need by its strength (RULED 12-02: the stronger, the harder). */
    static int need(String foe) {
        Arena.Foe f = Arena.FOES.get(foe);
        return f == null ? Rules.TAME_MIN : Rules.tameNeed(Arena.target(f, foe, new Random(1)).xp);
    }

    static String carried(Character c) {
        List<String> l = new ArrayList<>();
        if (!c.beeQueen.isEmpty()) l.add("a " + c.beeQueen + " queen");
        if (c.beeDrones > 0) l.add(c.beeDrones + " drone" + (c.beeDrones == 1 ? "" : "s"));
        return String.join(", ", l);
    }

    // ------------------------------------------------------------------ at a wild colony
    /** The world map's buttons at a colony met in peace. */
    static void buttons(FalloutakPlugin pl, Player p, Travel.Met m, List<Ui.Btn> b) {
        String when = youngSeason(Travel.season) ? "" : " (spring and summer only)";
        b.add(btn("Bees: tame " + DRONES + " drones" + when, "Biology " + need(DRONE_FOE) + " (no sting: trivial); a queen needs them to found a colony",
                x -> { say(x, drones(pl, x)); Travel.menu(pl, x); }));
        b.add(btn("Bees: steal a young queen" + when, "Sneak " + STEAL_NEED + ": a capped queen cell lifted out unnoticed; failed, the colony rises",
                x -> { say(x, steal(pl, x, m)); if (Arena.current == null) Travel.menu(pl, x); }));
        b.add(btn("Bees: enter the hive", "the whole colony defends it (" + Math.round(m.e.count() * RAID_FACTOR) + " bees), they act first; "
                + "won, tame its queen (Biology " + need(QUEEN_FOE) + ")", x -> { say(x, enter(pl, x, m)); if (Arena.current == null) Travel.menu(pl, x); }));
    }

    static String drones(FalloutakPlugin pl, Player p) {
        Character c = pl.character(p);
        if (!youngSeason(Travel.season)) return "! the colony keeps no drones now: they are raised in spring and summer";
        if (c.beeDrones >= DRONES) return "! you have " + c.beeDrones + " drones already";
        int need = need(DRONE_FOE);
        long bio = Math.round(c.skill("Biology") + c.other("insect_biology"));   // TODO 52: a gift of his
        if (bio < need) return "! Biology " + bio + " < " + need + ": the drones will not follow you";
        c.beeDrones = DRONES;
        pl.save(p.getUniqueId());
        return "Biology " + bio + " ≥ " + need + ": " + DRONES + " drones follow you (" + carried(c) + "). Found a colony in the Actions menu.";
    }

    static String steal(FalloutakPlugin pl, Player p, Travel.Met m) {
        Character c = pl.character(p);
        if (!youngSeason(Travel.season)) return "! no queen cells now: young queens are raised in spring and summer";
        if (!c.beeQueen.isEmpty()) return "! you carry a queen already";
        long sneak = Math.round(c.skill("Sneak"));
        if (sneak >= STEAL_NEED) {
            c.beeQueen = YOUNG;
            pl.save(p.getUniqueId());
            return "Sneak " + sneak + " ≥ " + STEAL_NEED + ": you lift a capped queen cell out of the comb unnoticed: a young queen ("
                    + carried(c) + "). She needs " + DRONES + " drones.";
        }
        return "Sneak " + sneak + " < " + STEAL_NEED + ": the guards notice you and the colony rises.\n" + enter(pl, p, m);
    }

    /** The hive raided: the whole colony on the battle map, they act first. */
    static String enter(FalloutakPlugin pl, Player p, Travel.Met m) {
        if (!Travel.scene.contains(m)) return "! the colony is not here any more";
        int n = (int) Math.max(1, Math.round(m.e.count() * RAID_FACTOR));
        Travel.Met raid = new Travel.Met(new WorldMap.Encounter(m.e.kind(), "fight", n), false);
        int at = Travel.scene.indexOf(m);
        Travel.scene.set(at, raid);
        String r = Travel.battleMap(pl, p, Arena.Mode.AMBUSHED);
        if (r.startsWith("!")) { Travel.scene.set(Travel.scene.indexOf(raid), m); return r; }
        raidFight = Arena.current;
        return "You open the hive: the whole colony rises against you (" + n + " bees). " + r;
    }

    /** The battle map's fight is over (from {@link Travel#afterFight}): a won raid leaves the hive open where the party stands. */
    static void afterFight() {
        if (raidFight == null) return;
        if (Travel.beaten(raidFight)) {
            openI = Travel.pi;
            openJ = Travel.pj;
            tellGm("travel: the bees' hive raided and won: its queen may be tamed");
        }
        raidFight = null;
    }

    static boolean open() { return !Double.isNaN(openI) && openI == Travel.pi && openJ == Travel.pj; }

    /** The world map's button while a won hive lies open. */
    static void openButton(FalloutakPlugin pl, Player p, List<Ui.Btn> b) {
        if (!open()) return;
        b.add(btn("Bees: tame the hive's queen", "the colony beaten, she sits on the comb: Biology " + need(QUEEN_FOE),
                x -> { say(x, tameQueen(pl, x)); Travel.menu(pl, x); }));
    }

    static String tameQueen(FalloutakPlugin pl, Player p) {
        Character c = pl.character(p);
        if (!open()) return "! no hive lies open here";
        if (!c.beeQueen.isEmpty()) return "! you carry a queen already";
        int need = need(QUEEN_FOE);
        long bio = Math.round(c.skill("Biology") + c.other("insect_biology"));   // TODO 52: a gift of his
        if (bio < need) return "! Biology " + bio + " < " + need + ": she will not take to you (someone else may try)";
        c.beeQueen = LAYING;
        openI = openJ = Double.NaN;
        pl.save(p.getUniqueId());
        return "Biology " + bio + " ≥ " + need + ": the queen takes to you: a laying queen (" + carried(c) + "). She needs " + DRONES + " drones.";
    }

    // ------------------------------------------------------------------ the traders' young queen (the barter's stand-in)
    static void drawSale(Random rnd) { queenForSale = youngSeason(Travel.season) && rnd.nextDouble() < SALE_CHANCE; }

    static int price(Character c) { return Talks.buyPrice("Livestock", QUEEN_TIER, QUEEN_RARITY, c); }

    static String buy(FalloutakPlugin pl, Player p) {
        Character c = pl.character(p);
        if (!queenForSale) return "! they have no queen";
        if (!c.beeQueen.isEmpty()) return "! you carry a queen already";
        int price = price(c);
        if (Talks.credit < price) return "! not enough credit: sell them something first";
        Talks.credit -= price;
        Talks.bartered = true;
        queenForSale = false;
        c.beeQueen = YOUNG;
        pl.save(p.getUniqueId());
        return "A young giant bee queen of the Pirates' breed, in a box with her attendants (" + carried(c) + "). She needs " + DRONES + " drones.";
    }

    // ------------------------------------------------------------------ the base: a colony founded
    /** The Actions menu's button while he carries bees. */
    static List<Ui.Btn> actions(FalloutakPlugin pl, Player p) {
        Character c = pl.character(p);
        List<Ui.Btn> b = new ArrayList<>();
        if (c.beeQueen.isEmpty() && c.beeDrones == 0) return b;
        b.add(btn("Your bees: " + carried(c), "a queen and " + DRONES + " drones found a colony at the base", x -> page(pl, x)));
        return b;
    }

    static void page(FalloutakPlugin pl, Player p) {
        Character c = pl.character(p);
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        lines.add(line("You carry " + (carried(c).isEmpty() ? "no bees" : carried(c)) + ".", NamedTextColor.WHITE));
        lines.add(line("A colony needs a queen (tamed in a hive, stolen or bought young) and " + DRONES + " drones.", NamedTextColor.GRAY));
        b.add(btn("Found a colony at the base", "the base's store gets a " + COLONY + " (Livestock IV R2): the apiary takes its honey and wax",
                x -> { say(x, found(pl, x)); Menus.actions(x); }));
        b.add(btn("Let them go", "they fly off", x -> { say(x, letGo(pl, x)); Menus.actions(x); }));
        Menus.menu(p, "Your bees", lines, b, Menus::actions);
    }

    static String found(FalloutakPlugin pl, Player p) {
        Character c = pl.character(p);
        if (c.beeQueen.isEmpty()) return "! no queen: tame one in a hive, steal a young one or buy one";
        if (c.beeDrones < DRONES) return "! the queen needs " + DRONES + " drones (you have " + c.beeDrones + ")";
        if (pl.base == null) return "! no base";
        pl.base.addUnits("Livestock", COLONY_TIER, COLONY_RARITY, 1, List.of(COLONY));
        String q = c.beeQueen;
        c.beeQueen = "";
        c.beeDrones = 0;
        pl.save(p.getUniqueId());
        tellGm(String.format(Locale.ROOT, "bees: %s founded a colony at the base (a %s queen)", p.getName(), q));
        return "The " + q + " queen and her drones take to a hive at the base: a " + COLONY + " in the store (the apiary: Take honey).";
    }

    static String letGo(FalloutakPlugin pl, Player p) {
        Character c = pl.character(p);
        c.beeQueen = "";
        c.beeDrones = 0;
        pl.save(p.getUniqueId());
        return "Your bees fly off.";
    }
}
