package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * TODO 112, THE BARTER AS AN INVENTORY (Marek 12-12, 17th: *"pickpocketing and trading should work on opening some inventory as well."*),
 * after Fallout 2's barter screen: a chest view of six rows. Their WARES on the left (four columns); in the middle the two sums, the deal
 * and leaving; on the right YOUR OFFER (the top three rows) and THEIR OFFER (the bottom three). A click on a thing in your own inventory
 * puts one of it on your offer (shift: the whole stack), a click on a ware one on theirs; a click on an offered thing takes one back.
 * The deal goes through when your offer is worth at least theirs to them; they give no change. Closing the view gives both offers back
 * (the traders stay in the scene); leaving ends the trade (their news if something changed hands); a young bee queen, when they have
 * one, is a ware. THE PRICES (Marek 12-13, 20th; {@link Talks#buyFactor}): the deal's difference = his Economy − theirs (a base's 100,
 * a hub's 150, a big hub's 200) + 50 he starts it + their faction's reputation ± the land's plenty of each thing; above 0 he buys
 * cheaper and sells dearer. Giving more than their price raises their faction's reputation; a meeting's traders who lose too much stop
 * and leave, and a faction's losses are told to the GM (*"too many trades that make faction lose out could weaken it, too unsuccesful
 * trader is removed and PJ could bring other consequences"*).
 */
final class Barter implements Listener {
    final FalloutakPlugin pl;
    private final java.nio.file.Path file;
    private static final com.google.gson.Gson GSON = new com.google.gson.GsonBuilder().setPrettyPrinting().create();

    /** Each faction's worth lost to the players in barters (20th: the GM's signal of abuse). */
    static final class Store {
        Map<String, Integer> losses = new LinkedHashMap<>();
        /** The towns' markets (27th: *"that trade can very much change the local logistics"*): town -> kind -> {the stock's deviation
         *  (+ flooded, − drained, −1..1), the game week it was last set}. */
        Map<String, Map<String, double[]>> markets = new LinkedHashMap<>();
    }

    Store store = new Store();

    Barter(FalloutakPlugin pl) {
        this.pl = pl;
        this.file = pl.getDataFolder().toPath().resolve("barter.json");
        try { if (java.nio.file.Files.exists(file)) store = GSON.fromJson(java.nio.file.Files.readString(file), Store.class); } catch (Exception e) { pl.getLogger().warning("barter.json: " + e); }
        if (store == null || store.losses == null) store = new Store();
        if (store.markets == null) store.markets = new LinkedHashMap<>();
        HUBS.clear();
        var hubs = pl.getConfig().getConfigurationSection("trade.hubs");
        if (hubs != null) for (String k : hubs.getKeys(false)) HUBS.put(k, hubs.getInt(k));
    }

    void save() {
        try { java.nio.file.Files.createDirectories(file.getParent()); java.nio.file.Files.writeString(file, GSON.toJson(store)); } catch (Exception e) { pl.getLogger().warning("barter.json: " + e); }
    }

    /** The ware that is a young bee queen (no item of its own). */
    static final String QUEEN = "queen";

    /** One player's barter with the scene's traders: the two offers (id -> how many) and what each slot shows. */
    static final class Screen implements InventoryHolder {
        final Player p;
        final Travel.Met m;
        Inventory inv;
        final Map<String, Integer> mine = new LinkedHashMap<>(), theirs = new LinkedHashMap<>();
        final String[] slot = new String[54];
        /** The land round the sector (the plenty of each thing), null unknown. */
        Map<String, Double> land;
        /** The town whose market this is (within {@link #MARKET_KM} km), null the open road. */
        String town;
        Screen(Player p, Travel.Met m) { this.p = p; this.m = m; }
        @Override public Inventory getInventory() { return inv; }
    }

    /** The columns of their wares, of your offer and their offer, the middle's rows [mine]. */
    static final int MID = 4, SUM_MINE = MID, SUM_THEIRS = 9 + MID, INFO = 18 + MID, GAMBLE = 27 + MID, DEAL = 36 + MID, LEAVE = 45 + MID;

    static boolean wareSlot(int s) { return s >= 0 && s < 54 && s % 9 < MID; }

    static boolean mineSlot(int s) { return s >= 0 && s < 27 && s % 9 > MID; }

    static boolean theirsSlot(int s) { return s >= 27 && s < 54 && s % 9 > MID; }

    // ------------------------------------------------------------------ the prices (pure on the model; Marek 12-13, 20th)
    /** The hubs (a place's name -> its traders' Economy: 150 a hub, 200 a big hub; the GM's, config "trade.hubs"); within {@value #HUB_KM} km of one, its. */
    static final Map<String, Integer> HUBS = new LinkedHashMap<>();
    static final double HUB_KM = 2;
    /** The area's plenty of a thing in the difference: ± this (20th: *"big bonus/malus"*) [mine, EXAMPLE]. */
    static final double PLENTY = 50;
    /** Every this much he gives above their price, their faction +1 toward his (20th), at most {@value #OVERPAY_MAX} a deal [mine, EXAMPLE]. */
    static final int OVERPAY = 50, OVERPAY_MAX = 5;
    /** A meeting's traders who lose more than this share of their stock's worth stop dealing and leave (20th: *"too unsuccesful trader is
     *  removed"*); a faction's every {@value #WEAKEN} of losses the GM is told it is weaker (*"could weaken it"*) [mine, EXAMPLE]. */
    static final double BROKE_SHARE = 0.5;
    static final int WEAKEN = 500;
    /**
     * TODO 113, ECONOMY'S OTHER USES (Marek 12-13, 19th: *"It should also help with gambling, trade roads and market research etc."*)
     * [the readings and numbers mine, EXAMPLE]. MARKET RESEARCH: what the land round lacks and has plenty of (the prices' plenty term):
     * nothing under Economy {@value #RESEARCH_WORDS}, the kinds in words from it, their effect on the deal in numbers from
     * {@value #RESEARCH_NUMBERS}. GAMBLING (27th: *"gambling numbers should be based on the specific game played. Some would be changed be
     * Economy, some only by Luck ... gamblers will be a type of traders. And every one will have minimal and maximal bet and limit, when
     * they stop playing with you."*): a meeting's traders have a gambler {@value #GAMBLER_SHARE} of the time, with his own game ({@link
     * #GAMES}), bets and limit; his offer is the stake (between the bet's least and most at the deal's prices: Economy), theirs the pot
     * (at most the stake × the game's odds); won, he keeps his stake and takes the pot; lost, they take his stake; once the gambler has
     * lost his limit to him he plays no more; the trade's loss books apply. Trade routes come with the trade part.
     */
    static final int RESEARCH_WORDS = 50, RESEARCH_NUMBERS = 100, RESEARCH_WHERE = 150, RESEARCH_TREND = 200;
    /**
     * THE TOWNS' MARKETS (27th, toward the trade routes: *"the profitability can stop after each trade for some time, so the measure, timing
     * and rate are also important"*) [mine, EXAMPLE]: a meeting within {@value #MARKET_KM} km of a town trades on its market; what he sells
     * there floods it (its kind cheaper), what he buys drains it (dearer), by the worth over {@value #MARKET_SIZE}; it recovers by half each
     * {@value #HALF_WEEKS} game week (the region's tick). Market research reads it: from Economy {@value #RESEARCH_WHERE} also where a kind
     * this land lacks abounds (towns within {@value #PRODUCED_KM} km), from {@value #RESEARCH_TREND} how soon the market comes back.
     */
    static final double MARKET_KM = 15, MARKET_SIZE = 400, HALF_WEEKS = 1, PRODUCED_KM = 40, MARKED = 0.2;
    /** A meeting on the open road trades on the traders' own stock: a smaller market, for this meeting only [mine, EXAMPLE]. */
    static final double ROAD_SIZE = 200;

    /**
     * THE CURRENCY (Marek 12-13, 27th: *"I think ammo would work the best as curreny"*; 28th: *"Currency - yes, lets make 9 mm
     * default."*): the 9x19 round; a price is shown in remanufactured rounds ({@value #ROUND} each), a reload is 3 of them, a factory
     * round 9 (the TTR's worths); every trader carries some to pay with, and "Your offer" pays the difference in them.
     */
    static final List<String> NINE = List.of("made:9x19 rounds|1|1|9x19 remanufactured", "made:9x19 rounds|2|1|9x19 reloads",
            "made:9x19 rounds|3|1|9x19 ball");
    static final int ROUND = 10;

    /** The currency: a 9x19 round of rarity I (remanufactured, a reload, a factory ball); it counts at its worth both ways and does not
     *  move the market [mine: a price is already in rounds, so the deal's difference must not discount the rounds a second time]. */
    static boolean currency(String id) {
        Production.Design d = Items.made(id);
        return d != null && d.category.equals("9x19 rounds") && d.rarity == 1;
    }

    /** A worth with its price in 9 mm rounds. */
    static String money(int w) { return w + " (" + Txt.f(Math.round(w * 10.0 / ROUND) / 10.0) + "x 9mm)"; }

    static double size(String town) { return town == null ? ROAD_SIZE : MARKET_SIZE; }

    /** The meeting's town: the nearest within {@value #MARKET_KM} km, else null (the open road has no market). */
    static WorldMap.Place town() {
        if (Travel.map == null || Double.isNaN(Travel.pi) || Double.isNaN(Travel.pj)) return null;
        WorldMap.Place best = null;
        double bd = MARKET_KM;
        for (WorldMap.Place q : Travel.map.places)
            if (q.kind().equals("town")) {
                double d = Travel.map.km(Travel.pi, Travel.pj, q.i() + 0.5, q.j() + 0.5);
                if (d <= bd) { bd = d; best = q; }
            }
        return best;
    }

    static double week() { return Travel.years() * 52; }

    /** A town's market of a kind now: + flooded, − drained, back by half each {@value #HALF_WEEKS} week. */
    double dev(String town, String kind) {
        if (kind == null) return 0;
        if (town == null) return Talks.road.getOrDefault(kind, 0.0);   // the open road: the traders' own stock, this meeting
        double[] v = store.markets.getOrDefault(town, Map.of()).get(kind);
        if (v == null) return 0;
        return v[0] * Math.pow(0.5, Math.max(0, week() - v[1]) / HALF_WEEKS);
    }

    /** Trade moves a town's market: + what it got (flooded), − what it gave (drained), by the worth over {@value #MARKET_SIZE}. */
    void move(String town, String kind, double worth) {
        if (kind == null || worth == 0) return;
        double now = Math.max(-1, Math.min(1, dev(town, kind) + worth / size(town)));
        if (town == null) { Talks.road.put(kind, now); return; }
        store.markets.computeIfAbsent(town, k -> new LinkedHashMap<>()).put(kind, new double[]{now, week()});
    }

    /** The weeks a market's deviation takes to come back under {@value #MARKED} [the half-life's]. */
    static long weeksBack(double dev) { return Math.max(1, Math.round(Math.ceil(Math.log(Math.abs(dev) / MARKED) / Math.log(2) * HALF_WEEKS))); }

    /** The plenty term of a thing's price here: the land's and the town's market, −1.5..1.5. */
    double plentyHere(Screen s, String id) { return plentyAt(s, id, 0); }

    /** The plenty term with the deal's own move of the kind so far ({@code moved}: the deviation the deal's earlier units add). */
    double plentyAt(Screen s, String id, double moved) {
        String k = typeOf(id);
        double d = k == null ? 0 : Math.max(-1, Math.min(1, dev(s.town, k) + moved));
        return Math.max(-1.5, Math.min(1.5, plenty(k, s.land) + d));
    }

    /** The market moved by a deal or a game: what it got (+) and gave (−) at the things' plain worth (the walk's own steps). */
    void moveAll(Screen s, Map<String, Integer> got, Map<String, Integer> gave) {
        Map<String, Double> by = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> e : got.entrySet()) if (typeOf(e.getKey()) != null && !currency(e.getKey())) by.merge(typeOf(e.getKey()), (double) value(e.getKey()) * e.getValue(), Double::sum);
        for (Map.Entry<String, Integer> e : gave.entrySet()) if (typeOf(e.getKey()) != null && !currency(e.getKey())) by.merge(typeOf(e.getKey()), -(double) value(e.getKey()) * e.getValue(), Double::sum);
        for (Map.Entry<String, Double> e : by.entrySet()) move(s.town, e.getKey(), e.getValue());
        if (s.town != null) save();
    }

    /** Market research for this screen: the land, the town's market, where the lacking kinds abound, the trends. */
    List<String> research(Screen s, double economy) {
        Map<String, Double> dev = new LinkedHashMap<>();
        if (s.town != null) for (String k : KINDS) { double d = dev(s.town, k); if (Math.abs(d) >= MARKED) dev.put(k, d); }
        Map<String, String> where = new LinkedHashMap<>();
        if (economy >= RESEARCH_WHERE && Travel.map != null && !Double.isNaN(Travel.pi) && !Double.isNaN(Travel.pj))
            for (String k : KINDS) {
                if (plenty(k, s.land) > -0.34) continue;
                String best = null;
                double bd = PRODUCED_KM;
                for (WorldMap.Place q : Travel.map.places) {
                    if (!q.kind().equals("town") || q.name().equals(s.town)) continue;
                    double d = Travel.map.km(Travel.pi, Travel.pj, q.i() + 0.5, q.j() + 0.5);
                    if (d > bd) continue;
                    Map<String, Double> l;
                    try { l = Forage.grounds(Travel.map, q.i(), q.j()); } catch (RuntimeException e) { continue; }
                    if (plenty(k, l) >= 0.34) { bd = d; best = q.name() + " (" + Math.round(d) + " km)"; }
                }
                if (best != null) where.put(k, best);
            }
        return research(economy, s.land, dev, where);
    }
    static final double GAMBLER_SHARE = 0.4;

    /** A game: its name, what the pot pays (× the stake, the stake back besides), and how its chance is made. */
    record Game(String name, int odds, String by) {}

    /** The games [mine, EXAMPLE]: dice and the wheel by Luck only, cards by Gambling, a wager on a fight or a race by Economy and Luck. */
    static final List<Game> GAMES = List.of(new Game("Dice", 1, "Luck"), new Game("Cards", 1, "Gambling"),
            new Game("A wager on a dog fight", 1, "Economy and Luck"), new Game("The wheel", 4, "Luck"));

    /** This meeting's gambler: his game, his own skill in it (Gambling or Economy), the bets' least and most, his limit. */
    record Gambler(Game game, int skill, int min, int max, int limit) {}

    /** Draws a meeting's gambler, or null (most traders do not gamble). */
    static Gambler drawGambler(java.util.Random rnd) {
        if (rnd.nextDouble() >= GAMBLER_SHARE) return null;
        Game g = GAMES.get(rnd.nextInt(GAMES.size()));
        int max = 60 + 20 * rnd.nextInt(8);
        return new Gambler(g, 30 + rnd.nextInt(61), 5 + 5 * rnd.nextInt(4), max, 2 * max);
    }

    /** His chance in the gambler's game, 5-95 %: dice 45 + 3 a Luck point over 5; cards 50 + half his Gambling over the gambler's;
     *  the wager 40 + a quarter of his Economy over the gambler's + 2 a Luck point; the wheel (4 to 1) 12 + 2 a Luck point. */
    static double chance(Gambler g, Character c) {
        int luck = c.attr(Rules.L, false);
        double ch = switch (g.game().name()) {
            case "Dice" -> 45 + 3 * (luck - 5);
            case "Cards" -> 50 + (c.skill("Gambling") - g.skill()) / 2;
            case "The wheel" -> 12 + 2 * (luck - 5);
            default -> 40 + (c.skill("Economy") - g.skill()) / 4 + 2 * (luck - 5);
        };
        return Math.max(5, Math.min(95, ch));
    }
    /** The kinds of things the land's plenty speaks of (the prices' {@link #plenty}). */
    static final List<String> KINDS = List.of("Food", "Water", "Fuel", "Wood", "Salvage", "Metal", "Stone and glass", "Electronics", "Machinery",
            "Textile", "Medicine", "Chems", "Rounds", "Explosives");

    /** Market research's lines by his Economy (the land alone). */
    static List<String> research(double economy, Map<String, Double> land) { return research(economy, land, Map.of(), Map.of()); }

    /** Market research's lines by his Economy: the land; the town's drained and flooded kinds; from {@value #RESEARCH_WHERE} where the
     *  lacking ones abound; from {@value #RESEARCH_TREND} how soon the market comes back. */
    static List<String> research(double economy, Map<String, Double> land, Map<String, Double> dev, Map<String, String> where) {
        List<String> l = new ArrayList<>();
        if (economy < RESEARCH_WORDS) { l.add("market research: Economy " + RESEARCH_WORDS + " tells what this land lacks and has plenty of"); return l; }
        List<String> lacks = new ArrayList<>(), plenty = new ArrayList<>();
        for (String k : KINDS) {
            double v = plenty(k, land);
            String w = k + (economy >= RESEARCH_NUMBERS ? " " + (v > 0 ? "-" : "+") + Math.round(Math.abs(PLENTY * v)) : "");
            if (v <= -0.34) lacks.add(w); else if (v >= 0.34) plenty.add(w);
        }
        l.add("market research: it lacks " + (lacks.isEmpty() ? "nothing much" : String.join(", ", lacks)));
        l.add("it has plenty of " + (plenty.isEmpty() ? "nothing much" : String.join(", ", plenty)) + (economy >= RESEARCH_NUMBERS ? " (the deal's difference)" : ""));
        List<String> drained = new ArrayList<>(), flooded = new ArrayList<>();
        for (Map.Entry<String, Double> e : dev.entrySet()) {
            String w = e.getKey() + (economy >= RESEARCH_NUMBERS ? " " + (e.getValue() > 0 ? "-" : "+") + Math.round(Math.abs(PLENTY * e.getValue())) : "")
                    + (economy >= RESEARCH_TREND ? " (back in ~" + weeksBack(e.getValue()) + " wk)" : "");
            (e.getValue() < 0 ? drained : flooded).add(w);
        }
        if (!drained.isEmpty()) l.add("the town's market is short of " + String.join(", ", drained) + ": dearer now");
        if (!flooded.isEmpty()) l.add("the town's market is full of " + String.join(", ", flooded) + ": cheaper now");
        if (economy >= RESEARCH_WHERE)
            l.add(where.isEmpty() ? "nowhere near abounds in what this land lacks" : "where it abounds: " + where.entrySet().stream()
                    .map(e -> e.getKey() + " at " + e.getValue()).collect(java.util.stream.Collectors.joining(", ")));
        else l.add("Economy " + RESEARCH_WHERE + ": where the lacking things abound; " + RESEARCH_TREND + ": how soon the market comes back");
        return l;
    }


    /** TODO 114, The Market's First Hour: his first sale in a market he has not sold in, Economy + this. */
    static final int MARKET_FIRST = 15;

    /** Their Economy: a hub's or a big hub's when the party stands near one, else a base's traders' (20th). */
    static int theirEconomy() {
        if (Travel.map == null || Double.isNaN(Travel.pi) || Double.isNaN(Travel.pj)) return Talks.TRADERS;
        for (Map.Entry<String, Integer> h : HUBS.entrySet()) {
            WorldMap.Place q = Travel.map.place(h.getKey());
            if (q != null && Travel.map.km(Travel.pi, Travel.pj, q.i() + 0.5, q.j() + 0.5) <= HUB_KM) return h.getValue();
        }
        return Talks.TRADERS;
    }

    /** A thing's type for the area's plenty: a row's type, "Rounds" for a load, "Gear" for another made thing; null for none. */
    static String typeOf(String id) {
        if (id == null || id.equals(QUEEN)) return null;
        String[] t = Items.thing(id);
        if (t == null) t = Items.ttrOf(id);
        if (t != null) return t[0];
        Production.Design d = Items.made(id);
        return d == null ? null : d.group.equals("Rounds") ? "Rounds" : "Gear";
    }

    /**
     * How much of it the land round has, −1 none to +1 plenty [mine, EXAMPLE]: food, seeds and beasts by fields and villages, water by
     * water, fuel and wood by forest, salvage, metal and parts by towns and wrecks, hides and cloth by villages; medicine, chems, rounds
     * and explosives scarce everywhere; the rest middling. Unknown land: middling.
     */
    static double plenty(String type, Map<String, Double> land) {
        if (type == null) return 0;
        java.util.function.ToDoubleFunction<String> g = k -> land == null ? 0.5 : land.getOrDefault(k, 0.0);
        double share = switch (type) {
            case "Food", "Seeds", "Livestock" -> Math.max(g.applyAsDouble("field"), g.applyAsDouble("village"));
            case "Water" -> g.applyAsDouble("water");
            case "Fuel", "Wood" -> g.applyAsDouble("forest");
            case "Salvage", "Metal", "Stone and glass", "Electronics", "Machinery" -> Math.max(g.applyAsDouble("urban"), g.applyAsDouble("wrecks"));
            case "Textile" -> g.applyAsDouble("village");
            case "Medicine", "Chems", "Rounds", "Ammo", "Explosives" -> 0.25;
            default -> 0.5;
        };
        return Math.max(-1, Math.min(1, 2 * share - 1));
    }

    /** The market he sells in (TODO 114: The Market's First Hour): the traders' kind. */
    static String market(Screen s) { return s.m.e.kind().key(); }

    /** His first sale here, and he holds The Market's First Hour: his Economy +15 for what he sells. */
    boolean firstHour(Screen s) {
        Character c = pl.character(s.p);
        return Achievements.has(c, "The Market's First Hour") && !c.marketsSold.contains(market(s));
    }

    /** The deal's difference before the thing: his Economy against theirs, +50 he starts it, their reputation (20th). */
    double base(Screen s, boolean selling) {
        double e = pl.character(s.p).skill("Economy") + (selling && firstHour(s) ? MARKET_FIRST : 0);
        return Talks.diff(e, theirEconomy(), true, Reputation.of(s.m.e.kind().key()));
    }

    /** A thing's worth (a queen's: Tier IV). */
    static int value(String id) {
        if (id.equals(QUEEN)) return Talks.value(Bees.QUEEN_TIER, Bees.QUEEN_RARITY);
        int[] t = Talks.tr(id);
        return t == null ? 0 : Talks.value(t[0], t[1]);
    }

    /** One of their wares: what they ask (cheaper where the land has plenty of it). */
    int price(Screen s, String id) { return priceAt(s, id, 0); }

    int priceAt(Screen s, String id, double moved) {
        int v = value(id);
        if (currency(id)) return v;
        return v <= 0 ? 0 : (int) Math.ceil(v * Talks.buyFactor(base(s, false) + PLENTY * plentyAt(s, id, moved)));
    }

    /** One of yours: what they give for it (less where the land has plenty of it). */
    int worth(Screen s, String id) { return worthAt(s, id, 0); }

    int worthAt(Screen s, String id, double moved) {
        int v = value(id);
        if (currency(id)) return v;
        return v <= 0 ? 0 : (int) Math.floor(v * Talks.sellFactor(base(s, true) - PLENTY * plentyAt(s, id, moved)));
    }

    /**
     * THE DEAL PRICED UNIT BY UNIT (Marek 12-13, 28th: *"we also must asure that you just cannot sell it back immediately for profit,
     * just due to that effect. Buying it should get more expensive as the trade would change how dear it is, same with selling."*)
     * [the order mine]: his things first, each flooding its kind, then theirs, each draining it; every unit at the market as it leaves
     * it (after its own step), so a round trip never gains by the move; and what he bought of them this meeting they take back at most
     * at what he paid (their asking above 0 and paying above 1 is the 20th's rule: this keeps it from a round trip). Returns {his
     * offer, theirs}; {@code each} (when not null) gets every thing's total ("mine:" or "theirs:" + id).
     */
    int[] sums(Screen s, Map<String, Integer> each) {
        Map<String, Double> moved = new java.util.HashMap<>();
        int mine = 0, theirs = 0;
        for (Map.Entry<String, Integer> e : s.mine.entrySet()) {
            String id = e.getKey(), k = typeOf(id);
            double step = value(id) / size(s.town);
            int[] back = Talks.boughtAt.get(id);
            int left = back == null ? 0 : back[0], tot = 0;
            for (int u = 0; u < e.getValue(); u++) {
                int w = worthAt(s, id, k == null || currency(id) ? 0 : moved.merge(k, step, Double::sum));
                if (left > 0) { w = Math.min(w, back[1] / back[0]); left--; }
                tot += w;
            }
            mine += tot;
            if (each != null) each.put("mine:" + id, tot);
        }
        for (Map.Entry<String, Integer> e : s.theirs.entrySet()) {
            String id = e.getKey(), k = typeOf(id);
            double step = value(id) / size(s.town);
            int tot = 0;
            for (int u = 0; u < e.getValue(); u++) tot += priceAt(s, id, k == null || currency(id) ? 0 : moved.merge(k, -step, Double::sum));
            theirs += tot;
            if (each != null) each.put("theirs:" + id, tot);
        }
        return new int[]{mine, theirs};
    }

    int mineSum(Screen s) { return sums(s, null)[0]; }

    int theirsSum(Screen s) { return sums(s, null)[1]; }

    /** The currency (28th): his 9x19 rounds onto his offer until it covers theirs, the cheapest grade first. */
    String pay(Screen s) {
        if (theirsSum(s) <= 0) return "! take something of theirs first";
        if (mineSum(s) >= theirsSum(s)) return "! your offer covers theirs already";
        int k = 0;
        for (String id : NINE) while (mineSum(s) < theirsSum(s) && Talks.take(s.p, id)) { s.mine.merge(id, 1, Integer::sum); k++; }
        int shortBy = theirsSum(s) - mineSum(s);
        return k == 0 ? "! you carry no 9x19 rounds" : k + " rounds of 9 mm onto your offer" + (shortBy > 0 ? "; still " + money(shortBy) + " short" : "");
    }

    // ------------------------------------------------------------------ the moves
    /** {@code n} of a thing he carries onto his offer (taken from his inventory); false if he has none or they would give nothing. */
    boolean offer(Screen s, String id, int n) {
        if (id == null || worth(s, id) <= 0) return false;
        int k = 0;
        while (k < n && Talks.take(s.p, id)) k++;
        if (k > 0) s.mine.merge(id, k, Integer::sum);
        return k > 0;
    }

    /** One of his offered things back into his inventory. */
    void unoffer(Screen s, String id) {
        if (s.mine.getOrDefault(id, 0) <= 0) return;
        if (s.mine.merge(id, -1, Integer::sum) <= 0) s.mine.remove(id);
        give(s.p, id, 1);
    }

    /** One of their wares onto their offer. */
    boolean want(Screen s, String id) {
        if (id.equals(QUEEN)) {
            if (!Bees.queenForSale || s.theirs.containsKey(QUEEN)) return false;
            s.theirs.put(QUEEN, 1);
            return true;
        }
        if (Talks.wares.getOrDefault(id, 0) <= 0) return false;
        Talks.wares.merge(id, -1, Integer::sum);
        s.theirs.merge(id, 1, Integer::sum);
        return true;
    }

    /** One of their offer back among their wares. */
    void unwant(Screen s, String id) {
        if (s.theirs.getOrDefault(id, 0) <= 0) return;
        if (s.theirs.merge(id, -1, Integer::sum) <= 0) s.theirs.remove(id);
        if (!id.equals(QUEEN)) Talks.wares.merge(id, 1, Integer::sum);
    }

    /** The deal: his offer for theirs when it is worth as much; his offer is theirs, theirs his; no change. */
    String deal(Screen s) {
        Map<String, Integer> each = new java.util.HashMap<>();
        int[] sm = sums(s, each);
        int mine = sm[0], theirs = sm[1];
        if (Talks.broke) return "! they have lost enough to you: they will not deal any more";
        if (theirs <= 0) return "! take something of theirs first";
        if (mine < theirs) return "! your offer (" + mine + ") is worth less than theirs (" + theirs + ")";
        int lost = 0;   // their loss at the things' plain worth (20th)
        for (Map.Entry<String, Integer> e : s.theirs.entrySet()) lost += value(e.getKey()) * e.getValue();
        for (Map.Entry<String, Integer> e : s.mine.entrySet()) lost -= value(e.getKey()) * e.getValue();
        boolean first = !s.mine.isEmpty() && firstHour(s);
        moveAll(s, s.mine, s.theirs);   // the town's market: what it got floods it, what it gave drains it
        for (Map.Entry<String, Integer> e : s.mine.entrySet()) {   // sold back: the record of what he paid is used up
            int[] b = Talks.boughtAt.get(e.getKey());
            if (b == null) continue;
            int n = Math.max(0, b[0] - e.getValue());
            if (n == 0) Talks.boughtAt.remove(e.getKey()); else Talks.boughtAt.put(e.getKey(), new int[]{n, (int) ((long) b[1] * n / b[0])});
        }
        for (Map.Entry<String, Integer> e : s.theirs.entrySet())
            if (!e.getKey().equals(QUEEN)) Talks.boughtAt.merge(e.getKey(), new int[]{e.getValue(), each.getOrDefault("theirs:" + e.getKey(), 0)},
                    (a, b) -> new int[]{a[0] + b[0], a[1] + b[1]});
        List<String> got = new ArrayList<>();
        for (Map.Entry<String, Integer> e : s.theirs.entrySet()) {
            if (e.getKey().equals(QUEEN)) {
                Talks.credit = Bees.price(pl.character(s.p));   // the queen's own sale (Bees.buy takes it whole)
                String r = Bees.buy(pl, s.p);
                Talks.credit = 0;
                got.add(r.startsWith("!") ? "no queen (" + r.substring(2) + ")" : "a young bee queen");
                continue;
            }
            give(s.p, e.getKey(), e.getValue());
            got.add(e.getValue() + " x " + Talks.name(e.getKey()));
        }
        List<String> gave = new ArrayList<>();
        for (Map.Entry<String, Integer> e : s.mine.entrySet()) gave.add(e.getValue() + " x " + Talks.name(e.getKey()));
        s.mine.clear();
        s.theirs.clear();
        Talks.bartered = true;
        if (first) { pl.character(s.p).marketsSold.add(market(s)); pl.save(s.p.getUniqueId()); }
        String faction = s.m.e.kind().key(), extra = "";
        int rep = Math.min(OVERPAY_MAX, (mine - theirs) / OVERPAY);
        if (rep > 0) extra += " " + Reputation.change(faction, rep, s.p.getName() + " gave " + (mine - theirs) + " more than their price", "the game");
        extra += account(s, lost);
        Menus.tellGm("travel: " + s.p.getName() + " bartered with " + s.m.e.kind().name() + ": " + String.join(", ", gave) + " for " + String.join(", ", got)
                + " (their loss " + lost + ")");
        return "The deal: " + String.join(", ", gave) + " (" + money(mine) + ") for " + String.join(", ", got) + " (" + money(theirs) + ")" + (mine > theirs ? "; they give no change." : ".")
                + (first ? " (Your first sale in this market: Economy +" + MARKET_FIRST + ".)" : "") + extra;
    }

    /** Their loss (a deal's or a game's) into the meeting's and the faction's books: weaker, broke (20th). Returns the words for him. */
    String account(Screen s, int lost) {
        String faction = s.m.e.kind().key(), extra = "";
        Talks.lost += lost;
        int before = store.losses.getOrDefault(faction, 0), after = before + lost;
        store.losses.put(faction, after);
        save();
        if (lost > 0 && after / WEAKEN > Math.max(0, before) / WEAKEN)
            Menus.tellGm("trade: " + s.m.e.kind().name() + " have lost " + after + " worth to the players in barters: weaker (yours to say how; abuse?)");
        if (Talks.stockWorth > 0 && Talks.lost > BROKE_SHARE * Talks.stockWorth) {
            Talks.broke = true;
            extra += " They have lost too much to you: they will not deal any more.";
            Menus.tellGm("trade: " + s.m.e.kind().name() + " lost " + Talks.lost + " of their " + Talks.stockWorth + " this meeting: too unsuccessful, they leave the road");
        }
        return extra;
    }

    /** Why the gambler will not play this stake for this pot now, or null. */
    static String refusal(Gambler g, int stake, int pot, boolean queen) {
        if (g == null) return "! none of them gambles";
        if (Talks.broke || Talks.gambleLost >= g.limit()) return "! " + g.game().name() + ": the gambler has lost enough to you, he plays no more";
        if (stake <= 0 || pot <= 0) return "! your offer is the stake, theirs the pot";
        if (queen) return "! they will not stake the queen";
        if (stake < g.min() || stake > g.max()) return "! the bet is " + g.min() + "-" + g.max() + " (your stake " + stake + ")";
        if (pot > stake * g.game().odds()) return "! the pot (" + pot + ") is more than your stake pays (" + stake * g.game().odds() + ")";
        if (Talks.gambleLost + pot > g.limit()) return "! the gambler risks at most " + (g.limit() - Talks.gambleLost) + " more";
        return null;
    }

    /** TODO 113: a game with the meeting's gambler; won, his stake back and the pot; lost, his stake theirs. */
    String gamble(Screen s, java.util.Random rnd) {
        int mine = mineSum(s), theirs = theirsSum(s);
        Gambler g = Talks.gambler;
        String no = refusal(g, mine, theirs, s.theirs.containsKey(QUEEN));
        if (no != null) return no;
        Character c = pl.character(s.p);
        double ch = chance(g, c);
        int d = 1 + rnd.nextInt(100);
        boolean won = d <= ch;
        if (won) moveAll(s, Map.of(), s.theirs); else moveAll(s, s.mine, Map.of());
        int lost = 0;
        List<String> pot = new ArrayList<>();
        for (Map.Entry<String, Integer> e : s.mine.entrySet()) { pot.add(e.getValue() + " x " + Talks.name(e.getKey())); if (!won) lost -= value(e.getKey()) * e.getValue(); }
        for (Map.Entry<String, Integer> e : s.theirs.entrySet()) { pot.add(e.getValue() + " x " + Talks.name(e.getKey())); if (won) lost += value(e.getKey()) * e.getValue(); }
        if (won) {
            for (Map.Entry<String, Integer> e : s.mine.entrySet()) give(s.p, e.getKey(), e.getValue());
            for (Map.Entry<String, Integer> e : s.theirs.entrySet()) give(s.p, e.getKey(), e.getValue());
        } else for (Map.Entry<String, Integer> e : s.theirs.entrySet()) Talks.wares.merge(e.getKey(), e.getValue(), Integer::sum);
        s.mine.clear();
        s.theirs.clear();
        Talks.bartered = true;
        Talks.gambleLost += lost;
        String extra = account(s, lost);
        String r = g.game().name() + " (by " + g.game().by() + ": " + Math.round(ch) + " %, rolled " + d + "): "
                + (won ? "YOU WIN the pot: " : "you lose your stake: ") + String.join(", ", pot) + extra;
        Menus.tellGm("travel: " + s.p.getName() + " gambled with " + s.m.e.kind().name() + ": " + (won ? "won" : "lost") + " (" + String.join(", ", pot) + ")");
        return r;
    }

    /** Both offers given back: his to him, theirs among their wares (the view closed, the traders still there). */
    void giveBack(Screen s) {
        for (Map.Entry<String, Integer> e : s.mine.entrySet()) give(s.p, e.getKey(), e.getValue());
        s.mine.clear();
        for (Map.Entry<String, Integer> e : s.theirs.entrySet()) if (!e.getKey().equals(QUEEN)) Talks.wares.merge(e.getKey(), e.getValue(), Integer::sum);
        s.theirs.clear();
    }

    static void give(Player p, String id, int n) {
        for (ItemStack it : Arena.stacks(id, n)) for (ItemStack rest : p.getInventory().addItem(it).values()) p.getWorld().dropItem(p.getLocation(), rest);
    }

    // ------------------------------------------------------------------ the view
    /** Opens the barter with the scene's traders (their wares drawn once for the scene). */
    Screen open(Player p, Travel.Met m) {
        if (Talks.tradingWith != m) { Talks.tradingWith = m; Talks.bartered = false; Talks.stock(new java.util.Random(pl.rnd.nextLong())); }
        Screen s = new Screen(p, m);
        if (Travel.map != null && !Double.isNaN(Travel.pi) && !Double.isNaN(Travel.pj))
            try { s.land = Forage.grounds(Travel.map, (int) Math.floor(Travel.pi), (int) Math.floor(Travel.pj)); } catch (RuntimeException ignored) { s.land = null; }
        WorldMap.Place tw = town();
        s.town = tw == null ? null : tw.name();
        s.inv = Bukkit.createInventory(s, 54, Component.text("Barter: " + m.e.kind().name()));
        render(s);
        p.openInventory(s.inv);
        Achievements.remind(pl, p, "trade");   // TODO 102
        return s;
    }

    private static ItemStack labelled(ItemStack it, List<Component> lore) {
        if (it == null) return null;
        ItemMeta im = it.getItemMeta();
        if (im == null) return it;
        List<Component> l = im.lore() == null ? new ArrayList<>() : new ArrayList<>(im.lore());
        l.addAll(0, lore);
        im.lore(l);
        it.setItemMeta(im);
        return it;
    }

    private static Component t(String s, NamedTextColor c) { return Component.text(s, c).decoration(TextDecoration.ITALIC, false); }

    private static ItemStack button(Material m, String name, NamedTextColor c, String... lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta im = it.getItemMeta();
        im.displayName(t(name, c));
        List<Component> l = new ArrayList<>();
        for (String x : lore) l.add(t(x, NamedTextColor.GRAY));
        im.lore(l);
        it.setItemMeta(im);
        return it;
    }

    private ItemStack shown(Screen s, String id, int n, String what) { return shown(s, id, n, what, what.startsWith("they ask")); }

    private ItemStack shown(Screen s, String id, int n, String what, boolean ware) {
        ItemStack it = id.equals(QUEEN) ? button(Material.HONEYCOMB, "A young giant bee queen", NamedTextColor.GOLD, "the Pirates' breed (tier " + Bees.QUEEN_TIER + ")",
                "she needs " + Bees.DRONES + " drones to found a colony") : Items.make(id, Math.max(1, Math.min(64, n)));
        return labelled(it, List.of(t(what, NamedTextColor.YELLOW), t(n + " here; click: one " + (ware ? "onto their offer" : "back"), NamedTextColor.GRAY)));
    }

    /** Every slot drawn from the model. */
    void render(Screen s) {
        s.inv.clear();
        java.util.Arrays.fill(s.slot, null);
        List<String> wares = new ArrayList<>();
        for (Map.Entry<String, Integer> w : Talks.wares.entrySet()) if (w.getValue() > 0 && Talks.tr(w.getKey()) != null) wares.add(w.getKey());
        if (Bees.queenForSale && !s.theirs.containsKey(QUEEN)) wares.add(QUEEN);
        int k = 0;
        for (int sl = 0; sl < 54 && k < wares.size(); sl++) if (wareSlot(sl)) {
            String id = wares.get(k++);
            s.slot[sl] = id;
            s.inv.setItem(sl, shown(s, id, id.equals(QUEEN) ? 1 : Talks.wares.get(id), "they ask " + money(price(s, id)) + (id.equals(QUEEN) ? "" : ", more as you take more")));
        }
        Map<String, Integer> each = new java.util.HashMap<>();
        int[] sm = sums(s, each);
        fillSide(s, s.mine, true, each);
        fillSide(s, s.theirs, false, each);
        Character c = pl.character(s.p);
        int mine = sm[0], theirs = sm[1];
        s.inv.setItem(SUM_MINE, button(Material.GOLD_NUGGET, "Your offer: " + money(mine), NamedTextColor.GOLD, "worth to them, by your Economy " + Math.round(c.skill("Economy")),
                "click a thing in your inventory: one onto it (shift: the stack)", "click here: pay the difference in 9 mm rounds",
                "each one you sell floods the market a little: the next fetches less"));
        s.inv.setItem(SUM_THEIRS, button(Material.GOLD_INGOT, "Their offer: " + money(theirs), NamedTextColor.GOLD, "what they ask",
                "click a ware on the left: one onto it", "each one you take drains their stock: the next costs more"));
        double d = base(s, false);
        s.inv.setItem(INFO, button(Material.PAPER, s.m.e.text(), NamedTextColor.WHITE, "your offer top right, theirs below it; they give no change",
                "the deal: your Economy " + Math.round(c.skill("Economy")) + " against their " + theirEconomy() + ", +" + Talks.INITIATOR + " you start it, reputation "
                        + Reputation.of(s.m.e.kind().key()) + " = " + Math.round(d),
                "they ask x" + String.format(java.util.Locale.ROOT, "%.2f", Talks.buyFactor(d)) + " of a thing's worth, pay x" + String.format(java.util.Locale.ROOT, "%.2f", Talks.sellFactor(d))
                        + "; what the land has plenty of is cheaper, what it lacks dearer" + (firstHour(s) ? "; your first sale here: Economy +" + MARKET_FIRST : "")));
        List<String> rs = research(s, c.skill("Economy"));   // TODO 113: market research
        ItemStack info = s.inv.getItem(INFO);
        if (info != null) {
            ItemMeta im = info.getItemMeta();
            List<Component> l = im.lore() == null ? new ArrayList<>() : new ArrayList<>(im.lore());
            for (String x : rs) l.add(t(x, NamedTextColor.AQUA));
            im.lore(l);
            info.setItemMeta(im);
        }
        Gambler gm = Talks.gambler;
        if (gm != null) {
            String no = refusal(gm, mine, theirs, s.theirs.containsKey(QUEEN));
            String[] lore = {"by " + gm.game().by() + ": " + Math.round(chance(gm, c)) + " % to win; the pot up to " + gm.game().odds() + " x your stake",
                    "a bet of " + gm.min() + "-" + gm.max() + " (your offer at the deal's prices: your Economy counts)",
                    "he plays until he has lost " + gm.limit() + " (" + Math.max(0, gm.limit() - Talks.gambleLost) + " more)",
                    "won: your stake back and the pot; lost: he takes your stake"};
            s.inv.setItem(GAMBLE, no == null ? button(Material.RABBIT_FOOT, "Gamble: " + gm.game().name(), NamedTextColor.LIGHT_PURPLE, lore)
                    : button(Material.GRAY_DYE, "Gamble: " + gm.game().name(), NamedTextColor.GRAY, no.substring(2), lore[0], lore[1]));
        }
        boolean ok = theirs > 0 && mine >= theirs;
        s.inv.setItem(DEAL, ok ? button(Material.EMERALD, "Barter", NamedTextColor.GREEN, "your offer (" + money(mine) + ") for theirs (" + money(theirs) + ")" + (mine > theirs ? ": no change" : ""))
                : button(Material.GRAY_DYE, theirs <= 0 ? "Take something of theirs" : "Offer more (" + money(theirs - mine) + " short)", NamedTextColor.GRAY));
        s.inv.setItem(LEAVE, button(Material.BARRIER, "Done trading", NamedTextColor.RED, "the traders go their way" + (Talks.bartered ? "; they tell you their news" : "")));
    }

    private void fillSide(Screen s, Map<String, Integer> side, boolean mine, Map<String, Integer> each) {
        int sl = mine ? 0 : 27;
        for (Map.Entry<String, Integer> e : side.entrySet()) {
            while (sl < (mine ? 27 : 54) && !(mine ? mineSlot(sl) : theirsSlot(sl))) sl++;
            if (sl >= (mine ? 27 : 54)) return;
            s.slot[sl] = e.getKey();
            int tot = each.getOrDefault((mine ? "mine:" : "theirs:") + e.getKey(), 0);
            String all = e.getValue() > 1 ? " for the " + e.getValue() : "";
            s.inv.setItem(sl, shown(s, e.getKey(), e.getValue(), (mine ? "worth " + money(tot) + " to them" : "they ask " + money(tot)) + all, false));
            sl++;
        }
    }

    // ------------------------------------------------------------------ the clicks
    /** A click: on his own inventory (offer), a ware (want), an offered thing (back), the deal, leaving. Nothing moves by itself. */
    String click(Screen s, Inventory clicked, int slot, ItemStack current, boolean shift) {
        String r = "";
        if (clicked != null && clicked != s.inv) {
            String id = Items.id(current);
            if (id == null || !offer(s, id, shift && current != null ? current.getAmount() : 1)) r = "! they want nothing of that";
        } else if (slot == DEAL) r = deal(s);
        else if (slot == GAMBLE) r = gamble(s, pl.rnd);
        else if (slot == SUM_MINE) r = pay(s);
        else if (slot == LEAVE) r = "leave";
        else if (s.slot[slot] != null) {
            String id = s.slot[slot];
            if (wareSlot(slot)) want(s, id);
            else if (mineSlot(slot)) unoffer(s, id);
            else if (theirsSlot(slot)) unwant(s, id);
        }
        if (!r.equals("leave")) render(s);
        return r;
    }

    /** Leaving: the offers back, the traders gone from the scene (their news if something changed hands). */
    String leave(Screen s) {
        giveBack(s);
        String news = Talks.bartered ? "Over the deal they tell you: " + Talks.news(true) : "";
        Travel.scene.remove(s.m);
        if (Talks.broke) Menus.tellGm("trade: " + s.m.e.kind().name() + " leave the road after their losses (removed from the scene)");
        Talks.tradingWith = null; Talks.credit = 0; Talks.wares.clear(); Talks.bartered = false; Talks.broke = false; Talks.lost = 0;
        Talks.gambler = null; Talks.gambleLost = 0; Talks.road.clear(); Talks.boughtAt.clear();
        return news;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Screen s) || !(e.getWhoClicked() instanceof Player p)) return;
        e.setCancelled(true);
        String r = click(s, e.getClickedInventory(), e.getSlot(), e.getCurrentItem(), e.isShiftClick());
        if (r.equals("leave")) {
            String news = leave(s);
            Bukkit.getScheduler().runTask(pl, () -> { p.closeInventory(); if (!news.isEmpty()) Menus.say(p, news); Travel.menu(pl, p); });
        } else if (!r.isEmpty()) p.sendMessage(Component.text(r, r.startsWith("!") ? NamedTextColor.GRAY : NamedTextColor.GREEN));
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) { if (e.getView().getTopInventory().getHolder() instanceof Screen) e.setCancelled(true); }

    @EventHandler
    public void onClose(InventoryCloseEvent e) { if (e.getInventory().getHolder() instanceof Screen s) giveBack(s); }
}
