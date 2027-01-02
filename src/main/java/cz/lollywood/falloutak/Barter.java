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
        /** 0.258.0: the towns' events (town -> {the cause, the game week}) and the last game week drawn (-1: none yet). */
        Map<String, String[]> events = new LinkedHashMap<>();
        long eventsWeek = -1;
        /** 0.259.0: what each player has won from the casinos (uuid -> {rounds net, the game week}). */
        Map<String, double[]> casinoWon = new LinkedHashMap<>();
        /** 121 (c): a town -> the last day of the leader's leave for a stall of the players' own ({@link Stall}). */
        Map<String, Integer> leave = new LinkedHashMap<>();
        /** What a stall's takings left over that is less than a round (a player -> worth), paid with the next. */
        Map<String, Double> change = new LinkedHashMap<>();
    }

    Store store = new Store();

    Barter(FalloutakPlugin pl) {
        this.pl = pl;
        this.file = pl.getDataFolder().toPath().resolve("barter.json");
        try { if (java.nio.file.Files.exists(file)) store = GSON.fromJson(java.nio.file.Files.readString(file), Store.class); } catch (Exception e) { pl.getLogger().warning("barter.json: " + e); }
        if (store == null || store.losses == null) store = new Store();
        if (store.markets == null) store.markets = new LinkedHashMap<>();
        if (store.events == null) store.events = new LinkedHashMap<>();
        if (store.casinoWon == null) store.casinoWon = new LinkedHashMap<>();
        if (store.leave == null) store.leave = new LinkedHashMap<>();
        if (store.change == null) store.change = new LinkedHashMap<>();
        HUBS.clear();
        var hubs = pl.getConfig().getConfigurationSection("trade.hubs");
        if (hubs != null) for (String k : hubs.getKeys(false)) HUBS.put(k, hubs.getInt(k));
        Appraisal.base = pl.getConfig().getDouble("trade.cheat", Appraisal.CHEAT);
        Casino.PLACES.clear();
        Casino.PLACES.addAll(pl.getConfig().getStringList("trade.casinos"));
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

    /** Every hub now: the roads' (by people and by the trade that passes, {@link Roads}), the GM's own over them. */
    static Map<String, Integer> hubs() {
        if (Roads.hubs().isEmpty()) return HUBS;
        Map<String, Integer> l = new LinkedHashMap<>(Roads.hubs());
        l.putAll(HUBS);
        return l;
    }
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
    static final int RESEARCH_WORDS = 50, RESEARCH_NUMBERS = 75, RESEARCH_PRODUCER = 100, RESEARCH_TREND = 125, RESEARCH_WHERE = 150,
            RESEARCH_SEASONS = 150, RESEARCH_SIM = 200;
    /** Market research's tiers (Marek 12-13, 28th: *"The 100 effect I would give at 75. For 100, I would say it also says which place
     *  produces the locally produced item ... The 200 specified effect seems quite simple for needing skill 200, I would lower it to 125.
     *  And for 200, I would show detailed simulation how each goods price changes with season"*; the seasons at 150, his question, mine).
     *  The next tier's words for the player. */
    static final int[] TIERS = {RESEARCH_WORDS, RESEARCH_NUMBERS, RESEARCH_PRODUCER, RESEARCH_TREND, RESEARCH_WHERE, RESEARCH_SIM};
    static final String[] TIER_TEXT = {"what this land lacks and has plenty of, and the big news of demand", "their effect in numbers",
            "the local producers, and more news", "how soon the market comes back", "where the lacking things abound, the seasons, all the news",
            "each kind's price through the year, and the forecast"};

    static String next(double economy) {
        for (int i = 0; i < TIERS.length; i++) if (economy < TIERS[i]) return "Economy " + TIERS[i] + ": " + TIER_TEXT[i];
        return null;
    }

    /** THE SEASONS IN THE PRICES (28th: *"Seasons - Yes"*) [mine, EXAMPLE]: a kind's plenty in winter, spring, summer and autumn (the harvest
     *  fills the markets in autumn and the stores run low by spring; fuel and wood go in winter; water is short in summer). */
    static final Map<String, double[]> SEASON = new LinkedHashMap<>();
    static {
        SEASON.put("Food", new double[]{-0.25, -0.5, 0, 0.5});
        SEASON.put("Seeds", new double[]{0, -0.5, 0, 0.25});
        SEASON.put("Livestock", new double[]{0, -0.25, 0, 0.25});
        SEASON.put("Water", new double[]{0, 0.25, -0.25, 0});
        SEASON.put("Fuel", new double[]{-0.5, 0, 0.25, -0.25});
        SEASON.put("Wood", new double[]{-0.25, 0, 0.25, 0});
        SEASON.put("Textile", new double[]{-0.25, 0, 0.25, 0});
        SEASON.put("Medicine", new double[]{-0.25, 0, 0, 0});
        SEASON.put("Salt", new double[]{-0.25, -0.5, 0.25, 0});   // the salt caravans walk May-October (09e §1): low by spring, the slaughter's salting in autumn
    }

    static double season(String kind, int season) { double[] v = kind == null ? null : SEASON.get(kind); return v == null ? 0 : v[Math.floorMod(season, 4)]; }

    static String seasonList(int season) {
        List<String> cheap = new ArrayList<>(), dear = new ArrayList<>();
        for (Map.Entry<String, double[]> e : SEASON.entrySet()) { double v = e.getValue()[season]; if (v > 0) cheap.add(e.getKey()); else if (v < 0) dear.add(e.getKey()); }
        if (dear.isEmpty() && cheap.isEmpty()) return "no change";
        return (dear.isEmpty() ? "" : String.join(", ", dear) + " dearer") + (!dear.isEmpty() && !cheap.isEmpty() ? "; " : "") + (cheap.isEmpty() ? "" : String.join(", ", cheap) + " cheaper");
    }

    static String seasonWords(int season) {
        int nx = (season + 1) % 4;
        return "the season, " + WorldMap.SEASONS[season] + ": " + seasonList(season) + "; next, " + WorldMap.SEASONS[nx] + ": " + seasonList(nx);
    }

    /**
     * THE PRODUCERS (28th: *"where here in this town or local area you could find the one trader who will sell you locally produced
     * goods in bulk ans with discount, because it is the producer as opposed to distributor"*) [mine, EXAMPLE]: from Economy
     * {@value #RESEARCH_PRODUCER}, for each kind the land round a town has plenty of (and the catalogue has things of), its producer near the
     * town; he sells his kind only, in bulk, at a producer's Economy of {@value #PRODUCER_ECONOMY} (no trader's margin), from his own
     * pay of 9 mm; what he has left keeps until the game week turns, then he has made more.
     */
    static final int PRODUCER_ECONOMY = 50;
    static final Map<String, String> PRODUCERS = new LinkedHashMap<>();
    static {
        PRODUCERS.put("Food", "the farmstead"); PRODUCERS.put("Water", "the well-keepers"); PRODUCERS.put("Fuel", "the charcoal burners");
        PRODUCERS.put("Wood", "the sawmill"); PRODUCERS.put("Salvage", "the scrapyard"); PRODUCERS.put("Metal", "the smithy");
        PRODUCERS.put("Stone and glass", "the quarry"); PRODUCERS.put("Textile", "the tannery");
    }
    static final String[] DIRS = {"north", "north-east", "east", "south-east", "south", "south-west", "west", "north-west"};

    /** The kinds a land produces: plenty of them, and things of them in the catalogue; and what a source near makes (its own term
     *  {@value #MADE} or more: a community within ~{@value #SOURCE_KM} × 2/3 km of its seat, salt at its works). */
    static List<String> produced(Map<String, Double> land) {
        List<String> l = new ArrayList<>();
        for (String k : PRODUCERS.keySet()) {
            Production.ItemType ty = Production.TYPES.get(k);
            if (local(k, land) >= MADE && ty != null && !ty.items.isEmpty()) l.add(k);   // what is made here, not what only comes here
        }
        if (land != null)
            for (Map.Entry<String, Double> e : new java.util.TreeMap<>(land).entrySet()) {
                if (!e.getKey().startsWith(SRC) || e.getValue() < MADE) continue;
                String k = e.getKey().substring(SRC.length());
                if (!l.contains(k) && !goods(k).isEmpty()) l.add(k);
            }
        return l;
    }
    static final double MADE = 0.34;

    /** What a producer of a kind sells: salt's own name, else the kind's things of tier I-II and rarity 1-2. */
    static List<String> goods(String kind) {
        List<String> g = new ArrayList<>();
        if (SALT.equals(kind)) { g.add(Items.storeId("Chemicals", 1, 2, SALT)); return g; }
        Production.ItemType ty = Production.TYPES.get(kind);
        if (ty != null) for (Production.Named n : ty.items) if (n.tier <= 2 && n.rarity <= 2) g.add(Items.storeId(ty.name, n.tier, n.rarity, n.name));
        return g;
    }

    /** Where a town's producer of a kind is (the same every time): a source's own people near it, else the land's maker. */
    static String producer(String town, String kind) {
        Source s = sourceNear(town, kind);
        if (s != null) return s.who() + " (" + s.place() + ")";
        int h = Math.floorMod((town + "|" + kind).hashCode(), 32);
        return producerName(town, kind) + ", " + (1 + h % 4) + " km " + DIRS[h / 4] + " of " + town;
    }

    /** The producer's name for the menus: a source's people, else the land's maker of the kind. */
    static String producerName(String town, String kind) {
        Source s = sourceNear(town, kind);
        if (s != null) return s.who();
        return SALT.equals(kind) ? "the salt-works" : PRODUCERS.getOrDefault(kind, "the producer");
    }

    /**
     * THE GOODS' SOURCES (Marek 12-13, 32nd: *"this is exactly the most basic premise we work with from the start and why we have made
     * several rounds just about salt (and also advantages of several of communities). Yes, if it is missing, it is a bug and please fix
     * it."*): the land's plenty is its ground's AND what its people make. SALT (`09e` §1, `01b` §1 and §5): Czechia has none of its own;
     * it comes from its works by the salt roads (the Salzkammergut, Bad Reichenhall, Wieliczka and Bochnia, Kłodawa, Solivar at Prešov,
     * east Germany's Staßfurt, Bernburg and Halle), so its plenty is +1 at a works and falls by the straight distance to the nearest to
     * −1 at {@value #SALT_REACH} km and beyond [mine, EXAMPLE: Jihlava ~240 km from Bad Ischl lacks it, Linz ~70 km has some]; it is
     * salt's own kind in the markets (its row, Chemicals I R2: {@link #kindOf}). THE COMMUNITIES' ADVANTAGES (`01b` §2 and §4, `09e`):
     * each adds up to +1 to its kinds at its seat, falling to 0 at {@value #SOURCE_KM} km [mine, EXAMPLE]; a seat off the map's towns
     * is the nearest town to it (the Dukovanites' Dalešice: Náměšť nad Oslavou; the Vír dam: Bystřice nad Pernštejnem; Konopiště:
     * Benešov) [mine].
     */
    static final double SALT_REACH = 200, SOURCE_KM = 25;
    static final String SALT = "Salt", SRC = "src:";
    record Source(String place, String who, List<String> kinds) {}
    static final List<String> SALT_WORKS = List.of("Bad Ischl", "Bad Reichenhall", "Wieliczka", "Bochnia", "Kłodawa", "Prešov", "Staßfurt",
            "Bernburg (Saale)", "Halle (Saale)");
    static final List<Source> SOURCES = List.of(
            new Source("Žďár nad Sázavou", "Žďár's ironworks", List.of("Metal", "Fuel", "Gear and tools", "Machinery")),
            new Source("Humpolec", "Humpolec's brewers", List.of("Water")),   // beer = rarer Water (07-ITEMS, RULED 11-28)
            new Source("Javořice", "the mushroom pickers", List.of("Medicine")),   // crude penicillin (09e §4)
            new Source("Křemešník", "the mushroom pickers", List.of("Medicine")),
            new Source("Telč", "the pond farmers", List.of("Food")),   // the largest clean ground in reach, ponds and fish
            new Source("Třeboň", "the pond masters of Třeboň", List.of("Food")),   // salt-cured carp
            new Source("Benešov", "the Konopiště hunters", List.of("Food")),   // meat for salt
            new Source("Vlašim", "Vlašim's ammunition works", List.of("Rounds", "Machinery")),   // the rounds and the primers (Machinery III)
            new Source("Havlíčkův Brod", "the potato gene bank (the Rebels)", List.of("Seeds")),   // the seed potatoes
            new Source("Pelhřimov", "the Pirates", List.of("Electronics", "Power")),   // gear that needs their cells
            new Source("Náměšť nad Oslavou", "the Dukovanites", List.of("Machinery", "Electronics", "Power")),   // Dalešice's power, the robots
            new Source("Bystřice nad Pernštejnem", "the Vír dam keepers", List.of("Power")));   // the hills' only electric light

    /** ... and those of the big towns within ten days (TODO 246), from the server's private start of the diplomacy: {@link Diplomacy#further}. */
    static final List<Source> FURTHER = new ArrayList<>();

    static List<Source> allSources() { List<Source> l = new ArrayList<>(SOURCES); l.addAll(FURTHER); return l; }

    /** The sources are other ones now. */
    static void resettle() { srcMap = null; }

    /** The sources' sectors on a map (looked up once a map). */
    private static WorldMap srcMap;
    private static int srcN;
    private static double[][] saltAt, srcAt;
    private static List<Source> srcs = List.of();

    private static void locate(WorldMap m) {
        if (srcMap == m && srcN == m.places.size()) return;
        List<double[]> s = new ArrayList<>();
        for (String n : SALT_WORKS) { WorldMap.Place q = m.place(n); if (q != null) s.add(new double[]{q.i() + 0.5, q.j() + 0.5}); }
        srcs = allSources();
        double[][] c = new double[srcs.size()][];
        for (int k = 0; k < srcs.size(); k++) { WorldMap.Place q = m.place(srcs.get(k).place()); c[k] = q == null ? null : new double[]{q.i() + 0.5, q.j() + 0.5}; }
        saltAt = s.toArray(new double[0][]);
        srcAt = c;
        srcMap = m;
        srcN = m.places.size();
    }

    /** Salt's plenty at a distance from the nearest works: +1 there, 0 at half {@value #SALT_REACH} km, −1 from it on. */
    static double saltTerm(double km) { return -1 + 2 * Math.max(0, 1 - km / SALT_REACH); }

    /** The sources' terms at a spot: {@value #SRC}Salt always (−1..1), {@value #SRC}kind where a community near makes it (0..1). */
    static Map<String, Double> sources(WorldMap m, double i, double j) {
        locate(m);
        Map<String, Double> l = new java.util.HashMap<>();
        double ds = Double.MAX_VALUE;
        for (double[] q : saltAt) ds = Math.min(ds, m.km(i, j, q[0], q[1]));
        l.put(SRC + SALT, saltTerm(ds));
        for (int k = 0; k < srcs.size(); k++) {
            if (srcAt[k] == null) continue;
            double v = Math.max(0, 1 - m.km(i, j, srcAt[k][0], srcAt[k][1]) / SOURCE_KM);
            if (v > 0) for (String kind : srcs.get(k).kinds()) l.merge(SRC + kind, v, Math::max);
        }
        return l;
    }

    /** The land round a sector for the prices: its grounds ({@link Forage#grounds}), the land its market draws on ({@link #catchment}),
     *  its clean ground ({@link #clean}) and its sources. */
    static Map<String, Double> landAt(WorldMap m, int i, int j) {
        Map<String, Double> l = new java.util.HashMap<>(Forage.grounds(m, i, j));
        double[] c = catchment(m, i, j);
        for (int k = 0; k < CATCH.length; k++) l.put(CATCH[k], rankOf(m, k, c[k]));
        l.put("clean", clean(m, i, j));
        l.putAll(sources(m, i + 0.5, j + 0.5));
        Roads.onto(l, m, i + 0.5, j + 0.5);
        return l;
    }

    /**
     * THE LAND A MARKET DRAWS ON (12-14, found planning the 36th's circular route: a town's own 0.7 km, the forage's patch, is built-up
     * at every town, so wood and fuel lacked everywhere and metal, machinery, electronics and cloth abounded everywhere, with nothing to
     * trade on) [mine, EXAMPLE]: the forest, the built ground, the wrecks (industry and a quarter of the roads), the water and the villages
     * within {@value #CLEAN_KM} km, each ranked against the map's towns (0 the barest, 1 the richest), so the middling town is middling.
     * Food keeps its own (the fields and villages by the clean ground, 32nd).
     */
    static final String[] CATCH = {"forest", "urban", "wrecks", "water", "cloth"};
    static double[][] catchTowns;
    static WorldMap catchMap;
    static int catchN;

    /** The mean shares within {@value #CLEAN_KM} km of a sector, in {@link #CATCH}'s order. */
    static double[] catchment(WorldMap m, int i, int j) {
        int ri = (int) Math.round(CLEAN_KM / m.ey), rj = (int) Math.round(CLEAN_KM / m.ex);
        double[] s = new double[CATCH.length];
        int n = 0;
        for (int a = -ri; a <= ri; a++)
            for (int b = -rj; b <= rj; b++) {
                int x = i + a, y = j + b;
                if (!m.inside(x, y) || Math.hypot(a * m.ey, b * m.ex) > CLEAN_KM) continue;
                s[0] += m.hab("forest", x, y);
                s[1] += m.urban(x, y);
                s[2] += m.hab("industry", x, y) + 0.25 * m.hab("road", x, y);
                s[3] += m.river(x, y);
                s[4] += m.village(x, y);
                n++;
            }
        for (int k = 0; k < s.length; k++) s[k] /= Math.max(1, n);
        return s;
    }

    /** A share's rank among the map's towns, 0..1 (the mid-rank of equals); no towns: middling. Cached a map. */
    static double rankOf(WorldMap m, int k, double v) {
        if (catchMap != m || catchN != m.places.size()) {
            List<double[]> all = new ArrayList<>();
            for (WorldMap.Place q : m.places) if (q.kind().equals("town")) all.add(catchment(m, q.i(), q.j()));
            catchTowns = new double[CATCH.length][all.size()];
            for (int t = 0; t < all.size(); t++) for (int x = 0; x < CATCH.length; x++) catchTowns[x][t] = all.get(t)[x];
            for (double[] a : catchTowns) java.util.Arrays.sort(a);
            catchMap = m;
            catchN = m.places.size();
        }
        double[] a = catchTowns[k];
        if (a.length == 0) return 0.5;
        int below = 0, equal = 0;
        for (double x : a) { if (x < v - 1e-12) below++; else if (Math.abs(x - v) <= 1e-12) equal++; }
        return (below + 0.5 * equal) / a.length;
    }

    /**
     * THE FOOD-POOR LAND (Marek 12-13, 32nd: *"this is the best food area in the non-radioative land around, after all. If you want to
     * sell food, you have to do so in some area where food is poor."*): the share of clean food the ground round a market grows, within
     * {@value #CLEAN_KM} km: each sector by its ground's class, at the run of record's villagers alive at 1.5 years on it against clean
     * ground's (`_work/fallout/community/community-r14-record.json`: 0.449, 0.235, 0.101, 0 [the run]): clean 1, light 0.52, medium 0.22,
     * heavy 0. Food, seeds and livestock abound by their fields and villages times it.
     */
    static final double CLEAN_KM = 7.5;
    static final double[] CLEAN = {1, 0.52, 0.22, 0};

    static double clean(WorldMap m, int i, int j) {
        int ri = (int) Math.round(CLEAN_KM / m.ey), rj = (int) Math.round(CLEAN_KM / m.ex);
        double s = 0;
        int n = 0;
        for (int a = -ri; a <= ri; a++)
            for (int b = -rj; b <= rj; b++) {
                if (!m.inside(i + a, j + b)) continue;
                s += CLEAN[Math.max(0, Math.min(3, m.groundAt(i + a, j + b)))];
                n++;
            }
        return n == 0 ? 1 : s / n;
    }

    /** The source that makes a kind nearest a town, within {@value #SOURCE_KM} × 2/3 km (its term {@value #MADE} or more), else null. */
    static Source sourceNear(String town, String kind) {
        WorldMap m = Travel.map;
        WorldMap.Place t = m == null || town == null ? null : m.place(town);
        if (t == null) return null;
        locate(m);
        Source best = null;
        double bd = SOURCE_KM * (1 - MADE);
        for (int k = 0; k < srcs.size(); k++) {
            if (srcAt[k] == null || !srcs.get(k).kinds().contains(kind)) continue;
            double d = m.km(t.i() + 0.5, t.j() + 0.5, srcAt[k][0], srcAt[k][1]);
            if (d <= bd) { bd = d; best = srcs.get(k); }
        }
        return best;
    }

    /** The producers' meetings: town|kind -> {the meeting, the game week, what he has left}. */
    static final Map<String, Object[]> producerMets = new java.util.HashMap<>();

    /** The land round the party (the plenty of each thing), null unknown. */
    static Map<String, Double> landHere() {
        if (Travel.map == null || Double.isNaN(Travel.pi) || Double.isNaN(Travel.pj)) return null;
        try { return landAt(Travel.map, (int) Math.floor(Travel.pi), (int) Math.floor(Travel.pj)); } catch (RuntimeException e) { return null; }
    }

    /** The producers near the party's town (Economy {@value #RESEARCH_PRODUCER}): each one a barter. */
    void producersMenu(Player p) {
        WorldMap.Place tw = town();
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        if (tw == null) lines.add(Menus.line("No town within " + Txt.f(MARKET_KM) + " km.", NamedTextColor.GRAY));
        else for (String k : produced(landHere())) {
            lines.add(Menus.line(k + ": " + producer(tw.name(), k), NamedTextColor.AQUA));
            b.add(Menus.btn("To " + producerName(tw.name(), k), "he sells " + k + " in bulk, at the producer's price (Economy " + PRODUCER_ECONOMY + ")", x -> openProducer(x, tw.name(), k)));
        }
        Menus.menu(p, "The producers" + (tw == null ? "" : " near " + tw.name()), lines, b, x -> Travel.menu(pl, x));
    }

    /** A producer's barter: the same stock until the game week turns. */
    Screen openProducer(Player p, String town, String kind) {
        String key = town + "|" + kind;
        long wk = (long) Math.floor(week());
        Object[] o = producerMets.get(key);
        if (o == null || (long) o[1] != wk) {
            Travel.Met m = new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("traders"), "trade", 1), true);
            Talks.stockProducer(kind, new java.util.Random(pl.rnd.nextLong()));
            o = new Object[]{m, wk, new LinkedHashMap<>(Talks.wares)};
            producerMets.put(key, o);
        }
        Travel.Met m = (Travel.Met) o[0];
        if (Talks.tradingWith != m) {
            Talks.stockProducer(kind, new java.util.Random(0));
            @SuppressWarnings("unchecked") Map<String, Integer> left = (Map<String, Integer>) o[2];
            Talks.wares.clear();
            Talks.wares.putAll(left);
            Talks.tradingWith = m;
            Talks.bartered = false;
        }
        return open(p, m);
    }

    /** NEWS OF DEMAND (my proposal 12-13: *"a town hit by a raid, fire or sickness is short of food or medicine for a while"*; 28th: *"player
     *  will hear this based on how big the issue is with Economy 50-150 (bigger are easier)"*) [mine, EXAMPLE]: the towns within
     *  {@value #NEWS_KM} km whose market is short of a kind now (the market alone: the seasons have their line, a town's usual lack is no news), the
     *  worst first, with the event behind it: badly short heard from Economy 50, short from 100, a little short from 150. */
    static final double NEWS_KM = 60, SHORT = 0.34;
    static final int NEWS_MAX = 6;
    static final java.util.Set<String> SCARCE = java.util.Set.of("Medicine", "Chems", "Rounds", "Explosives");

    /** THE TOWNS' EVENTS behind the news [mine, EXAMPLE]: each game week a town has a {@value #EVENT_SHARE} chance of one; it drains its
     *  market of the cause's kinds by 0.5-1, which comes back as any trade does; the news names it {@value #EVENT_WEEKS} weeks. */
    static final double EVENT_SHARE = 0.05;
    static final int EVENT_WEEKS = 4;
    record Cause(String name, List<String> kinds) {}
    static final List<Cause> CAUSES = List.of(new Cause("a raid", List.of("Food", "Rounds", "Medicine")), new Cause("a fire", List.of("Wood", "Textile", "Food")),
            new Cause("a sickness", List.of("Medicine", "Chems")), new Cause("a bad harvest", List.of("Food")));

    /** The events of a game week, the same for the same week: {town, cause index, the drain} for each town hit. */
    static List<Object[]> eventsOf(long wk, List<String> towns) {
        java.util.Random r = new java.util.Random(wk * 7919 + 17);
        List<Object[]> l = new ArrayList<>();
        for (String t : towns) if (r.nextDouble() < EVENT_SHARE) l.add(new Object[]{t, r.nextInt(CAUSES.size()), 0.5 + 0.5 * r.nextDouble()});
        return l;
    }

    /** The events of the weeks since the last drawn (at most 8 back; the first call only starts the count). */
    void drawEvents() {
        if (Travel.map == null) return;
        long now = (long) Math.floor(week());
        if (store.eventsWeek < 0) { store.eventsWeek = now; save(); return; }
        if (now <= store.eventsWeek) return;
        List<String> towns = new ArrayList<>();
        for (WorldMap.Place q : Travel.map.places) if (q.kind().equals("town")) towns.add(q.name());
        for (long w = Math.max(store.eventsWeek + 1, now - 8); w <= now; w++) hit(w, eventsOf(w, towns));
        store.eventsWeek = now;
        save();
    }

    /** A week's events into the markets and the news. */
    void hit(long w, List<Object[]> evs) {
        for (Object[] e : evs) {
            String t = (String) e[0];
            Cause c = CAUSES.get((int) e[1]);
            for (String k : c.kinds()) {
                double[] v = store.markets.getOrDefault(t, Map.of()).get(k);
                double[] st = v == null ? new double[]{0, 0} : settle(v[0], v.length > 2 ? v[2] : 0, w - v[1]);
                store.markets.computeIfAbsent(t, x -> new LinkedHashMap<>()).put(k, new double[]{Math.max(-1, Math.min(st[0], -(double) e[2])), w, st[1]});
            }
            store.events.put(t, new String[]{c.name(), String.valueOf(w)});
        }
    }

    static int newsNeed(double m) { return m >= 1 ? 50 : m >= 0.67 ? 100 : 150; }

    List<String> news(double economy, String here) { return news(economy, here, Travel.pi, Travel.pj, NEWS_KM); }

    /** The same from a place and within {@code km} (the 138th: the base's radio station hears the towns that talk on the air). */
    List<String> news(double economy, String here, double pi, double pj, double km) {
        if (economy < RESEARCH_WORDS || Travel.map == null || Double.isNaN(pi) || Double.isNaN(pj)) return List.of();
        drawEvents();
        record Heard(double m, String text) {}
        List<Heard> got = new ArrayList<>();
        for (WorldMap.Place q : Travel.map.places) {
            if (!q.kind().equals("town") || q.name().equals(here)) continue;
            double d = Travel.map.km(pi, pj, q.i() + 0.5, q.j() + 0.5);
            if (d > km) continue;
            for (String k : KINDS) {
                double m = -dev(q.name(), k);   // the market only: the season has its own line, a town's usual lack is no news
                if (m < SHORT || economy < newsNeed(m)) continue;
                String[] ev = store.events.get(q.name());
                String why = ev != null && week() - Long.parseLong(ev[1]) <= EVENT_WEEKS
                        && CAUSES.stream().anyMatch(c -> c.name().equals(ev[0]) && c.kinds().contains(k)) ? ", after " + ev[0] + "," : "";
                got.add(new Heard(m, q.name() + " (" + Math.round(d) + " km)" + why + " is " + (m >= 1 ? "badly short" : m >= 0.67 ? "short" : "a little short") + " of " + k));
            }
        }
        got.sort((a, b) -> Double.compare(b.m(), a.m()));
        List<String> out = new ArrayList<>();
        for (int i = 0; i < Math.min(NEWS_MAX, got.size()); i++) out.add("news: " + got.get(i).text());
        return out;
    }

    /** Economy 200 (28th): each kind's price, % of a thing's worth to buy (and to sell now), now, in a week and in four (the market coming
     *  back), and through the year (the market back, the seasons). */
    List<String> forecast(Screen s) {
        List<String> l = new ArrayList<>();
        double buy = base(s, false), sell = base(s, true);
        for (String k : KINDS) {
            double land = plenty(k, s.land), dv = dev(s.town, k), now = season(k, Travel.season);
            java.util.function.DoubleUnaryOperator b = p -> Math.round(100 * Talks.buyFactor(buy + PLENTY * Math.max(-1.5, Math.min(1.5, p))));
            double sellNow = Math.round(100 * Talks.sellFactor(sell - PLENTY * Math.max(-1.5, Math.min(1.5, land + dv + now))));
            double w1 = devIn(dv, 1), w4 = devIn(dv, 4);
            StringBuilder y = new StringBuilder();
            for (int q = 0; q < 4; q++) y.append(q == 0 ? "" : "/").append((long) b.applyAsDouble(land + season(k, q)));
            l.add(k + ": buy " + (long) b.applyAsDouble(land + dv + now) + " % (sell " + (long) sellNow + " %) now, " + (long) b.applyAsDouble(land + w1 + now)
                    + " % in a week, " + (long) b.applyAsDouble(land + w4 + now) + " % in 4; the year " + y + " % (winter/spring/summer/autumn)");
        }
        return l;
    }

    /** The whole market research on a page (the barter's middle button). */
    void researchPage(Player p, Screen s) {
        List<Component> lines = new ArrayList<>();
        for (String x : research(s, pl.character(p).skill("Economy"))) lines.add(Menus.line(x, NamedTextColor.AQUA));
        List<Ui.Btn> bs = new ArrayList<>(List.of(Menus.btn("Back to the barter", "the same traders", x -> open(x, s.m))));
        if (Talks.producer == null && Talks.threat == 0)   // 34th: a threat in trade, the tribute's tiers as Economy for this meeting
            bs.add(Menus.btn("Lean on them", "your strength as your best speaker shows it: Economy +25 at 1x theirs, +50 at 2x, +100 at 10x for this deal; "
                    + "their reputation −2, −5, −10; too weak, they stop dealing", x -> { Menus.say(x, Tribute.threaten(pl, x, s.m)); open(x, s.m); }));
        Menus.menu(p, "Market research", lines, bs, x -> open(x, s.m));
    }
    /**
     * THE TOWNS' MARKETS (27th, toward the trade routes: *"the profitability can stop after each trade for some time, so the measure, timing
     * and rate are also important"*) [mine, EXAMPLE]: a meeting within {@value #MARKET_KM} km of a town trades on its market; what he sells
     * there floods it (its kind cheaper), what he buys drains it (dearer), by the worth over its market's size ({@link #size}); the people
     * eat a flood and the land restocks a drained market at a week's bought volume a week ({@link #EAT}, 35th: the market comes back by
     * what its people use). Market research reads it: from Economy {@value #RESEARCH_WHERE} also where a kind this land lacks abounds
     * (towns within {@value #PRODUCED_KM} km), from {@value #RESEARCH_TREND} how soon the market comes back.
     */
    static final double MARKET_KM = 15, PRODUCED_KM = 40, MARKED = 0.2;
    /**
     * THE TOWNS STOCK UP (Marek 12-14, 35th: *"market cap == trip length. If it does not, it is a bug."*; 36th: *"they must buy enough to
     * last till next merchant arrives"*, *"people do understand how local logistics and season works, so they do know if they must stock
     * up certain goods in advance"*, *"Most caravans and travel (and battles) will clearly happen in autumn"*) [mine, EXAMPLE]: of a kind
     * its land lacks, a town buys from a merchant, at the land's price, what its people use from outside (the lack × a week's bought
     * volume a week) until the next merchant it expects ({@link #horizon}): in summer the usual interval, {@value #USUAL_WEEKS} weeks by a
     * source to twice that where the land lacks it wholly (the farther, the rarer); in spring to the summer's roads, 8; in autumn through
     * winter and spring until the roads walk again in May, 26 (the year's market); in winter 16. Its stock is used up a week a week; only
     * what is sold past the stock-up floods the market; a town nobody supplied holds none. (0.271.0's want, counted back from the last
     * supply, was backwards.) A market is {@value #MARKET_WEEKS} of a week's bought volume (the elasticity, {@link #PER_HEAD}), so a
     * week's volume is {@link #EAT} of its units.
     */
    static final double MARKET_WEEKS = 0.53, EAT = 1 / MARKET_WEEKS, USUAL_WEEKS = 4;
    /** The weeks a town stocks up for by the season (winter, spring, summer, autumn); summer's −1 = the usual interval. */
    static final double[] STOCK_WEEKS = {16, 8, -1, 26};

    /** The weeks until the next merchant a town expects of a kind its land lacks by {@code lack}, in a season. */
    static double horizon(double lack, int season) {
        double h = STOCK_WEEKS[Math.floorMod(season, 4)];
        return h < 0 ? USUAL_WEEKS * (1 + lack) : h;
    }
    /**
     * A TOWN'S MARKET BY ITS PEOPLE (Marek 12-13, 31st: *"on market size, please research what would be realistic relative to the local
     * population. Market size should be based on that."*): a kind's market is the worth that floods it to plenty (its price × 0.5) or drains
     * it to want (× 1.5) = the people its market serves × the kind's share a head. A head ate 2 units of Food I a day, 140 worth a week,
     * when the shares were set; it eats 3 portions of Food III (92nd, {@link #unitScale}: Tier I-II food is deadly);
     * about a third of it bought on a market (medieval England: up to a third of the grain was for sale [real]); food is 48.5 % of a poor
     * household's spending (77 low-income countries, the ICP 2005 [real: USDA ERS]), so ~97 worth a head a week in all, health 4.5 % [real],
     * the rest's shares [inf]; a staple's price elasticity −0.61 in poor countries (cereals, Green et al. 2013, BMJ [real]) means a halved
     * price sells 0.5^−0.61 − 1 = 53 % more, so a market of a kind is 0.53 of a week's bought volume (the market comes back by half a
     * week). The people: each place's living at the start, its villages' with it, from the region's run (the GM's map, `people`).
     */
    static final Map<String, Double> PER_HEAD = Map.ofEntries(Map.entry("Food", 25.0), Map.entry("Medicine", 2.3), Map.entry("Fuel", 3.6),
            Map.entry("Textile", 2.6), Map.entry("Wood", 1.5), Map.entry("Stone and glass", 1.0), Map.entry("Metal", 1.0), Map.entry("Salvage", 1.5),
            Map.entry("Gear and tools", 1.5), Map.entry("Gear", 1.0), Map.entry("Electronics", 0.8), Map.entry("Machinery", 0.8), Map.entry("Chemicals", 1.0),
            Map.entry("Seeds", 0.8), Map.entry("Livestock", 1.5), Map.entry("Water", 0.5), Map.entry("Power", 0.5), Map.entry("Chems", 0.5),
            Map.entry("Explosives", 0.3), Map.entry("Salt", 1.8));
    // Salt [inf]: the district's washers need about twice the road's ~107 t a year for its ~23 600 living (01b §1), ~9 kg a head a year,
    // all of it bought (Czechia has none), a kg a unit at 20 (Chemicals I R2): 9 / 52 x 20 x 0.53 = 1.8
    /** A head's portions of Food III a day (04 §3.3, {@code Production}'s three). */
    static final double FOOD_PORTIONS = 3;
    /** A kind not in the table (the parts, gene therapy, implants), a town without a count of its people [mine], the least market. */
    static final double OTHER_HEAD = 0.3, DEFAULT_PEOPLE = 500, MIN_MARKET = 50;
    /** The caravan simulation's knob: every town's market × this. */
    static double MARKET_SCALE = 1;
    /** A meeting on the open road trades on the traders' own stock: a smaller market, for this meeting only [mine, EXAMPLE]. */
    static final double ROAD_SIZE = 200;

    /**
     * THE CURRENCY (Marek 12-13, 27th: *"I think ammo would work the best as curreny"*; 28th: *"Currency - yes, lets make 9 mm
     * default."*): the 9x19 round; a price is shown in remanufactured rounds ({@value #ROUND} each), a reload and a factory round at
     * their worths by their kills (79th, `fallout_merit.rounds_rule`: 17 and 19 on 12-17); every trader carries some to pay with, and "Your offer" pays the difference in them.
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

    /**
     * OTHER AMMO (Marek 12-13, 29th: *"Other ammo probably should also stay in clear ratio to this."*): a cartridge, a round made of Ammo
     * alone, counts like the 9 mm: at its worth both ways, never moving the market; its worth is the Ammo it is made of a round, so the
     * ratio to the 9 mm is that of its powder and brass (a 5.56 two 9 mm rounds, a .22 LR half, a 12.7 mm five) [mine, EXAMPLE].
     */
    static boolean ammo(String id) {
        Production.Design d = Items.made(id);
        if (d == null || !d.group.equals("Rounds") || d.parts.isEmpty()) return false;
        for (Production.Part p : d.parts) if (!p.type.equals("Ammo")) return false;
        return true;
    }

    /** A cartridge's Ammo a round (its ratio to a 9 mm round of its tier and rarity). */
    static double ammoUnits(String id) {
        Production.Design d = Items.made(id);
        if (d == null) return 1;
        double n = 0;
        for (Production.Part p : d.parts) n += p.count;
        return n / Math.max(1, d.makes);
    }

    /** Priced at its worth both ways, never moving the market: the 9 mm and every other cartridge. */
    static boolean absolute(String id) { String i = idOf(id); return currency(i) || ammo(i); }

    /** 162 (a), 96th (*"They buy what it is worth"*): a worn thing on his offer is its id and its condition (to 0.1 %, rounded down:
     *  given back never better than it came); an undamaged one its id alone. */
    static final String AT = "@@";

    static String key(String id, double cond) {
        if (id == null || cond >= Base.UNDAMAGED) return id;
        return id + AT + String.format(java.util.Locale.ROOT, "%.1f", Math.floor(Math.max(0, cond) * 10) / 10);
    }

    static String idOf(String key) { int i = key == null ? -1 : key.indexOf(AT); return i < 0 ? key : key.substring(0, i); }

    static double condOf(String key) { int i = key == null ? -1 : key.indexOf(AT); return i < 0 ? 100 : Double.parseDouble(key.substring(i + AT.length())); }

    /** A thing on an offer, named with its condition when worn. */
    static String named(String key) { double c = condOf(key); return Talks.name(idOf(key)) + (c < 100 ? " (" + (int) Math.floor(c) + " %)" : ""); }

    /** A worth with its price in 9 mm rounds. */
    static String money(int w) { return w + " (" + Txt.f(Math.round(w * 10.0 / round()) / 10.0) + "x 9mm)"; }

    /** 160: a remanufactured round's worth now (the money's, by the world's clock: `Talks.value`); {@value #ROUND} in the long run. */
    static int round() { return Math.max(1, Talks.value("Ammo", 1, 1)); }

    /** The people a town's market serves (the map's count, else {@value #DEFAULT_PEOPLE}). */
    static double people(String town) {
        WorldMap.Place q = town == null || Travel.map == null ? null : Travel.map.place(town);
        return q != null && q.people() > 0 ? q.people() : DEFAULT_PEOPLE;
    }

    /** A kind's market at a town in worth (the open road: the traders' own stock). */
    static double size(String town, String kind) {
        if (town == null) return ROAD_SIZE;
        return Math.max(MIN_MARKET, people(town) * (kind == null ? OTHER_HEAD : PER_HEAD.getOrDefault(kind, OTHER_HEAD)) * MARKET_SCALE * unitScale(kind));
    }

    /**
     * 93: the shares a head were set when Tier I was worth 10 and Tier II 30 (salt's R2 20): the same units at today's worth, by the
     * AVERAGE of the kind's Tier I and II (96, 40th: *"Where it does not help, just use average."*; rags at 63 and leather at 3 843 make
     * one Textile market: by the rags alone five leathers flooded a town).
     */
    static double unitScale(String kind) {
        if (kind == null) return 1;
        if (SALT.equals(kind)) return Talks.value("Chemicals", 1, 2) / 20.0;
        // 92nd (Marek 12-17: *"Every caravan was from the beginning in T3 food. The option of T1/T2 was only in famine ... T1/2 Food is only
        // used in famine, as fodder and by ghouls"*; 91st: Tier I-II food is deadly, its worth a surplus's): a head's market is what it eats,
        // 3 portions of Food III a day (04 §3.3) against the 2 units of Food I at 10 the shares were set at
        if ("Food".equals(kind)) return FOOD_PORTIONS * Talks.value("Food", 3, 1) / (2 * 10.0);
        // A9 (the 115th): the shares were set in the OLD units, so a split row's unit worth x its k (a market is worth, not finer units)
        return Production.TYPES.containsKey(kind) ? (Talks.valueD(kind, 1, 1) * Units.k(kind, 1) + Talks.valueD(kind, 2, 1) * Units.k(kind, 2)) / 40.0 : 1;
    }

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

    /** A town's market of a kind now: + flooded, − drained (its price's part); a flood eaten, a drain restocked at {@link #EAT} a week. */
    double dev(String town, String kind) {
        if (kind == null) return 0;
        if (town == null) return Talks.road.getOrDefault(kind, 0.0);   // the open road: the traders' own stock, this meeting
        return state(town, kind)[0];
    }

    /** The weeks of its outside need a town holds of a kind now (its stock-up, used a week a week). */
    double stock(String town, String kind) { return town == null || kind == null ? 0 : state(town, kind)[1]; }

    /** What a town takes of a kind now at the land's price, in its market's units: its stock-up to the next merchant it expects, less what
     *  it holds (0 where the land does not lack the kind). */
    double room(String town, String kind) {
        if (town == null || kind == null) return 0;
        double lack = lack(town, kind);
        return lack <= 0 ? 0 : Math.max(0, horizon(lack, Travel.season) - stock(town, kind)) * lack * EAT;
    }

    /** A town's market of a kind settled to now: {the price's deviation, the weeks it holds}; never traded: {0, 0}. */
    double[] state(String town, String kind) {
        double[] v = store.markets.getOrDefault(town, Map.of()).get(kind);
        if (v == null) return new double[]{0, 0};
        return settle(v[0], v.length > 2 ? v[2] : 0, week() - v[1]);
    }

    /** {@code e} weeks of a market: a flood eaten and a drain restocked at {@link #EAT} a week; the stock used a week a week once no
     *  flood is left. */
    static double[] settle(double d, double stock, double e) {
        double left = Math.max(0, e);
        if (d > 0) {
            double t = d / EAT;
            if (left <= t) return new double[]{d - EAT * left, stock};
            left -= t;
            d = 0;
        } else d = Math.min(0, d + EAT * left);
        return new double[]{d, Math.max(0, stock - left)};
    }

    /** The deviation with the deal's own move so far ({@code moved}, + sold): what is sold fills the town's stock-up before the price moves. */
    double devWith(String town, String kind, double moved) {
        if (kind == null) return 0;
        if (town == null) return Math.max(-1, Math.min(1, dev(null, kind) + moved));
        double d = state(town, kind)[0];
        return Math.max(-1, Math.min(1, d + (moved > 0 ? Math.max(0, moved - room(town, kind)) : moved)));
    }

    /** Trade moves a town's market: + what it got (it fills the stock-up, then floods), − what it gave (drained), by the worth over its size. */
    void move(String town, String kind, double worth) {
        if (kind == null || worth == 0) return;
        double x = worth / size(town, kind);
        if (town == null) { Talks.road.put(kind, Math.max(-1, Math.min(1, dev(null, kind) + x))); return; }
        double[] s = state(town, kind);
        double held = s[1];
        if (x > 0) {
            double lack = lack(town, kind), f = Math.min(room(town, kind), x);
            if (lack > 0) held += f / (lack * EAT);
            x -= f;
        }
        store.markets.computeIfAbsent(town, k -> new LinkedHashMap<>()).put(kind, new double[]{Math.max(-1, Math.min(1, s[0] + x)), week(), held});
    }

    /** How much a town's land lacks a kind, 0..1 (−its plenty under 0): what its people need from outside; cached a map. */
    static double lack(String town, String kind) {
        if (town == null || kind == null || Travel.map == null) return 0;
        Map<String, Double> l = landOf(town);
        return l == null ? 0 : Math.max(0, -plenty(kind, l));
    }

    /** A town's land ({@link #landAt} at its sector), cached a map (its places' count: a place added moves the sources); null unknown. */
    static Map<String, Double> landOf(String town) {
        if (town == null || Travel.map == null) return null;
        if (lackMap != Travel.map || lackN != Travel.map.places.size()) { LANDS.clear(); lackMap = Travel.map; lackN = Travel.map.places.size(); }
        if (LANDS.containsKey(town)) return LANDS.get(town);
        WorldMap.Place q = Travel.map.place(town);
        Map<String, Double> l;
        try { l = q == null ? null : landAt(Travel.map, q.i(), q.j()); } catch (RuntimeException e) { l = null; }
        Map<String, Double> gained = Diplomacy.st.plenty.get(town);   // TODO 115: what they were persuaded to sell more of
        if (l != null && gained != null) for (var e : gained.entrySet()) l.put(GAIN + e.getKey(), e.getValue());
        LANDS.put(town, l);
        return l;
    }
    static final Map<String, Map<String, Double>> LANDS = new java.util.HashMap<>();
    static WorldMap lackMap;
    static int lackN;

    /** The days a market's deviation takes to come back under {@value #MARKED} (eaten or restocked at {@link #EAT} a week). */
    static long daysBack(double dev) { return Math.max(1, (long) Math.ceil(Math.max(0, Math.abs(dev) - MARKED) / EAT * 7 - 1e-9)); }

    /** A deviation after {@code weeks} (no want: the price's part only). */
    static double devIn(double dev, double weeks) { return Math.signum(dev) * Math.max(0, Math.abs(dev) - EAT * weeks); }

    /**
     * The plenty term of what a seller asks for a row (Marek 12-16, 77th, on the plugin's market selling a holder's kind at x0.5 at its
     * seat: *"yes, oligopoly exception"*): a row the few sell as an oligopoly (75th, {@link Talks#oligopoly}) is never cheaper for their
     * plenty, only dearer for a lack; the rest as the plenty says.
     */
    static double asking(boolean oligopoly, double p) { return oligopoly ? Math.min(0, p) : p; }

    /** The plenty term of a thing's price here: the land's and the town's market, −1.5..1.5. */
    double plentyHere(Screen s, String id) { return plentyAt(s, id, null); }

    /** The plenty term with the deal's own move of each kind so far ({@code moved}: kind → the deviation the deal's earlier units add;
     *  null = none): a made thing's its parts' kinds by their worth's share ({@link #kindsOf}). */
    double plentyAt(Screen s, String id, Map<String, Double> moved) {
        double p = 0;
        for (Map.Entry<String, Double> e : kindsOf(id).entrySet()) {
            String k = e.getKey();
            double d = devWith(s.town, k, moved == null ? 0 : moved.getOrDefault(k, 0.0));
            p += e.getValue() * Math.max(-1.5, Math.min(1.5, plenty(k, s.land) + d + season(k, Travel.season)));
        }
        return p;
    }

    /**
     * 161 (a), THE MONEY PUMP (12-17): a town prices a made thing AS ITS PARTS, never apart from them: its kinds are its parts' by their
     * worth's share (a round keeps "Rounds"); anything else its own kind. As "Gear" a weapon sold at the middling x1 in a land rich in
     * parts that sold them at x0.5: buy the parts, assemble at the base, sell the weapon (`game-mechanics-research`, parts-and-pumps).
     */
    static Map<String, Double> kindsOf(String id) {
        id = idOf(id);
        Production.Design d = Items.design(id);
        if (d != null && !d.group.equals("Rounds") && !d.parts.isEmpty()) {
            Map<String, Double> m = new LinkedHashMap<>();
            double tot = 0;
            for (Production.Part p : d.parts) {
                double w = p.count * Talks.valueD(p.type, p.tier, p.rarity(d));
                m.merge(kindOf(p.type, p.tier, p.rarity(d)), w, Double::sum);
                tot += w;
            }
            if (tot > 0) {
                for (Map.Entry<String, Double> e : m.entrySet()) e.setValue(e.getValue() / tot);
                return m;
            }
        }
        String k = typeOf(id);
        return k == null ? Map.of() : Map.of(k, 1.0);
    }

    /** One unit of it through the deal: each of its kinds moved by its share of the worth over that kind's market (+ he sells, − buys). */
    void step(Screen s, String id, Map<String, Double> moved, int sign) {
        if (absolute(id)) return;
        double v = valueD(id);
        for (Map.Entry<String, Double> e : kindsOf(id).entrySet()) moved.merge(e.getKey(), sign * v * e.getValue() / size(s.town, e.getKey()), Double::sum);
    }

    /** The market moved by a deal or a game: what it got (+) and gave (−) at the things' plain worth (the walk's own steps). */
    void moveAll(Screen s, Map<String, Integer> got, Map<String, Integer> gave) {
        Map<String, Double> by = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> e : got.entrySet()) if (!absolute(e.getKey())) for (Map.Entry<String, Double> k : kindsOf(e.getKey()).entrySet()) by.merge(k.getKey(), valueD(e.getKey()) * e.getValue() * k.getValue(), Double::sum);
        for (Map.Entry<String, Integer> e : gave.entrySet()) if (!absolute(e.getKey())) for (Map.Entry<String, Double> k : kindsOf(e.getKey()).entrySet()) by.merge(k.getKey(), -valueD(e.getKey()) * e.getValue() * k.getValue(), Double::sum);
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
                    try { l = landAt(Travel.map, q.i(), q.j()); } catch (RuntimeException e) { continue; }
                    if (plenty(k, l) >= 0.34) { bd = d; best = q.name() + " (" + Math.round(d) + " km)"; }
                }
                if (best != null) where.put(k, best);
            }
        List<String> l = research(economy, s.land, dev, where);
        if (economy < RESEARCH_WORDS) return l;
        if (economy >= RESEARCH_NUMBERS && s.town != null) {   // 36th: what the town stocks up before the next merchant it expects
            List<String> w = new ArrayList<>();
            for (String k : KINDS) {
                double u = room(s.town, k), lack = lack(s.town, k);
                if (u > 0 && lack > 0) w.add(k + " for ~" + money((int) Math.round(u * size(s.town, k))) + " (" + Math.round(u / (lack * EAT)) + " wk)");
            }
            if (!w.isEmpty()) l.add("the town stocks up until the next merchant it expects, at the land's price before it moves: " + String.join(", ", w));
        }
        if (economy >= RESEARCH_PRODUCER && s.town != null)
            for (String k : produced(s.land)) l.add("the producer of " + k + ": " + producer(s.town, k) + " (in bulk, at the producer's price)");
        if (economy >= RESEARCH_SEASONS) l.add(seasonWords(Travel.season));
        l.addAll(news(economy, s.town));
        if (economy >= RESEARCH_SIM) l.addAll(forecast(s));
        String nx = next(economy);
        if (nx != null) l.add(nx);
        return l;
    }
    static final double GAMBLER_SHARE = 0.4;

    /** A game: its name, what the pot pays (× the stake, the stake back besides), and how its chance is made. */
    record Game(String name, int odds, String by) {}

    /** The games [mine, EXAMPLE]: dice and the wheel by Luck only, cards by Gambling, a wager on a fight or a race by Economy and Luck;
     *  0.259.0 (28th: *"Add in mariáš and poker as local games - they are a bit different from normal card games."*): mariáš, he the one
     *  who plays the hand against the other two (both pay him), by Gambling; poker, by Gambling and Rhetorics (the bluff). */
    static final List<Game> GAMES = List.of(new Game("Dice", 1, "Luck"), new Game("Cards", 1, "Gambling"),
            new Game("A wager on a dog fight", 1, "Economy and Luck"), new Game("The wheel", 4, "Luck"),
            new Game("Mariáš, you against two", 2, "Gambling"), new Game("Poker", 1, "Gambling and Rhetorics"));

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
     *  mariáš (2 to 1) 33 + two thirds of it; poker 50 + a third of it + a quarter of his Rhetorics over the gambler's skill;
     *  the wager 40 + a quarter of his Economy over the gambler's + 2 a Luck point; the wheel (4 to 1) 12 + 2 a Luck point. */
    static double chance(Gambler g, Character c) {
        int luck = c.attr(Rules.L, false);
        double ch = switch (g.game().name()) {
            case "Dice" -> 45 + 3 * (luck - 5);
            case "Cards" -> 50 + (c.skill("Gambling") - g.skill()) / 2;
            case "The wheel" -> 12 + 2 * (luck - 5);
            case "Mariáš, you against two" -> 33 + 2 * (c.skill("Gambling") - g.skill()) / 3;
            case "Poker" -> 50 + (c.skill("Gambling") - g.skill()) / 3 + (c.skill("Rhetorics") - g.skill()) / 4;
            default -> 40 + (c.skill("Economy") - g.skill()) / 4 + 2 * (luck - 5);
        };
        return Math.max(5, Math.min(95, ch));
    }
    /** The kinds of things the land's plenty speaks of (the prices' {@link #plenty}). */
    static final List<String> KINDS = List.of("Food", "Salt", "Water", "Fuel", "Wood", "Salvage", "Metal", "Stone and glass", "Electronics", "Machinery",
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
                    + (economy >= RESEARCH_TREND ? " (back in ~" + daysBack(e.getValue()) + " d)" : "");
            (e.getValue() < 0 ? drained : flooded).add(w);
        }
        if (!drained.isEmpty()) l.add("the town's market is short of " + String.join(", ", drained) + ": dearer now");
        if (!flooded.isEmpty()) l.add("the town's market is full of " + String.join(", ", flooded) + ": cheaper now");
        if (economy >= RESEARCH_WHERE)
            l.add(where.isEmpty() ? "nowhere near abounds in what this land lacks" : "where it abounds: " + where.entrySet().stream()
                    .map(e -> e.getKey() + " at " + e.getValue()).collect(java.util.stream.Collectors.joining(", ")));
        return l;
    }


    /** TODO 114, The Market's First Hour: his first sale in a market he has not sold in, Economy + this. */
    static final int MARKET_FIRST = 15;

    /** Their Economy: a hub's or a big hub's when the party stands near one, else a base's traders' (20th). */
    static int theirEconomy() {
        if (Talks.producer != null) return PRODUCER_ECONOMY;   // a producer, not a trader (28th)
        if (Travel.map == null || Double.isNaN(Travel.pi) || Double.isNaN(Travel.pj)) return Talks.TRADERS;
        for (Map.Entry<String, Integer> h : hubs().entrySet()) {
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
        if (t != null) return kindOf(t[0], Integer.parseInt(t[1]), Integer.parseInt(t[2]));
        Production.Design d = Items.design(id);
        return d == null ? null : d.group.equals("Rounds") ? "Rounds" : "Gear";
    }

    /**
     * How much of it the land round has, −1 none to +1 plenty [mine, EXAMPLE]: food, seeds and beasts by fields and villages, water by
     * water, fuel and wood by forest, salvage, metal and parts by towns and wrecks, hides and cloth by villages; medicine, chems, rounds
     * and explosives scarce everywhere; the rest middling. Unknown land: middling.
     */
    static double plenty(String type, Map<String, Double> land) {
        Double road = type == null || land == null ? null : land.get(Roads.ROAD + type), gain = type == null || land == null ? null : land.get(GAIN + type);
        double p = road != null ? road : local(type, land);
        return gain == null ? p : Math.max(-1, Math.min(1, p + gain));
    }

    /** What a people was persuaded to sell more of in its town for good ({@link Peoples#does}), in its land's map. */
    static final String GAIN = "gain:";

    /** What the land and its makers alone give (who produces here; and every price where no {@link Roads} are known). */
    static double local(String type, Map<String, Double> land) {
        if (type == null) return 0;
        Double src = land == null ? null : land.get(SRC + type);
        if (SALT.equals(type)) return src == null ? 0 : src;   // the land has none of its own: its works' term alone (unknown: middling)
        java.util.function.ToDoubleFunction<String> g = k -> land == null ? 0.5 : land.getOrDefault(k, 0.0);
        double share = switch (type) {
            case "Food", "Seeds", "Livestock" -> Math.max(g.applyAsDouble("field"), g.applyAsDouble("village")) * (land == null ? 1 : land.getOrDefault("clean", 1.0));
            case "Water" -> g.applyAsDouble("water");
            case "Fuel", "Wood" -> g.applyAsDouble("forest");
            case "Salvage", "Metal", "Stone and glass", "Electronics", "Machinery" -> Math.max(g.applyAsDouble("urban"), g.applyAsDouble("wrecks"));
            case "Textile" -> land != null && land.containsKey("cloth") ? land.get("cloth") : g.applyAsDouble("village");
            case "Medicine", "Chems", "Rounds", "Ammo", "Explosives" -> 0.25;
            default -> 0.5;
        };
        return Math.max(-1, Math.min(1, 2 * share - 1 + (src == null ? 0 : src)));
    }

    /** A store row's market kind: salt's row (Chemicals I R2, `Production.reserved`) is salt's own kind (its names interchangeable in
     *  the base by the TTR), else the row's type. */
    static String kindOf(String type, int tier, int rarity) {
        return "Chemicals".equals(type) && tier == 1 && rarity == 2 ? SALT : type;
    }

    /** The market he sells in (TODO 114: The Market's First Hour): the traders' kind. */
    static String market(Screen s) { return s.m.e.kind().key(); }

    /** His first sale here, and he holds The Market's First Hour: his Economy +15 for what he sells. */
    boolean firstHour(Screen s) {
        Character c = pl.character(s.p);
        return Achievements.has(c, "The Market's First Hour") && !c.metKinds.contains("market:" + market(s));
    }

    /** The deal's difference before the thing: his Economy against theirs, +50 he starts it, their reputation (20th). */
    double base(Screen s, boolean selling) {
        double e = pl.character(s.p).skill("Economy") + (selling && firstHour(s) ? MARKET_FIRST : 0) + (Talks.tradingWith == s.m ? Talks.threat : 0);
        return Talks.diff(e, theirEconomy(), true, liked(s));
    }

    /** What they think of HIM here: their band, his circle, the trader among them who likes him ({@link Dears#market}). */
    private int liked(Screen s) { Character c = pl.character(s.p); String f = s.m.e.kind().key(); return Standing.with(c, f, s.town != null) + Dears.market(c, f, s.town); }

    /** A thing's worth (a queen's: Tier IV). */
    static int value(String id) {
        if (id.equals(QUEEN)) return Talks.value("Livestock", Bees.QUEEN_TIER, Bees.QUEEN_RARITY);
        return Talks.worthAt(idOf(id), condOf(id));   // 93: by the work; a round its parts' units; 162 (a): at its condition
    }

    /** The same, exact (A9: a split row's unit ~1.5-20 rounded whole would sell a thing's parts above the thing). */
    static double valueD(String id) {
        if (id.equals(QUEEN)) return Talks.valueD("Livestock", Bees.QUEEN_TIER, Bees.QUEEN_RARITY);
        return Talks.worthAtD(idOf(id), condOf(id));
    }

    /** One of their wares: what they ask (cheaper where the land has plenty of it). */
    /** What the next unit of theirs costs, as the deal charges it: with the offers on the table moving the market (your leather
     *  floods the town's textile) and the unit's own step (A8: the screen showed 61 and the deal charged 62). */
    int price(Screen s, String id) {
        if (absolute(id)) return value(id);
        int before = sums(s, null)[1];
        s.theirs.merge(id, 1, Integer::sum);
        int after = sums(s, null)[1];
        if (s.theirs.merge(id, -1, Integer::sum) <= 0) s.theirs.remove(id);
        return after - before;
    }

    int priceAt(Screen s, String id, Map<String, Double> moved) {
        if (absolute(id)) return value(id);
        double v = valueD(id);   // A9: exact, ceiled once
        if (v <= 0) return 0;
        double ask = (v + Talks.service(idOf(id))) * Talks.buyFactor(base(s, false) + PLENTY * asking(Talks.oligopoly(id), plentyAt(s, id, moved)));
        if (Feats.is(pl.character(s.p), "Master Trader")) ask = Math.max(Math.min(ask, worthAt(s, id, moved)), 0.75 * ask);   // TODO 59: a quarter cheaper, never under what they would pay him for it
        return (int) Math.ceil(ask);
    }

    /** One of yours: what they give for it (less where the land has plenty of it). */
    int worth(Screen s, String id) { return worthAt(s, id, null); }

    int worthAt(Screen s, String id, Map<String, Double> moved) {
        if (absolute(id)) return value(id);
        double v = valueD(id);   // A9: exact, floored once
        v *= Minds.wants(s.m, id);   // TODO 77: a robot trader's food is power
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
            String id = e.getKey();
            int[] back = Talks.boughtAt.get(idOf(id));
            int left = back == null ? 0 : back[0], tot = 0;
            for (int u = 0; u < e.getValue(); u++) {   // A8: a unit at the market as it stands, then its own step (was: after it)
                int w = worthAt(s, id, moved);
                if (left > 0) { w = Math.min(w, back[1] / back[0]); left--; }
                tot += w;
                step(s, id, moved, 1);
            }
            mine += tot;
            if (each != null) each.put("mine:" + id, tot);
        }
        for (Map.Entry<String, Integer> e : s.theirs.entrySet()) {
            String id = e.getKey();
            int tot = 0;
            for (int u = 0; u < e.getValue(); u++) { tot += priceAt(s, id, moved); step(s, id, moved, -1); }   // A8: as the screen shows it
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
        if (mineSum(s) >= required(theirsSum(s))) return "! your offer covers theirs already";
        int k = 0;
        for (String id : NINE) while (mineSum(s) < required(theirsSum(s)) && Talks.take(s.p, id)) { s.mine.merge(id, 1, Integer::sum); k++; }
        int shortBy = required(theirsSum(s)) - mineSum(s);
        return k == 0 ? "! you carry no 9x19 rounds" : k + " rounds of 9 mm onto your offer" + (shortBy > 0 ? "; still " + money(shortBy) + " short" : "");
    }

    // ------------------------------------------------------------------ the moves
    /** {@code n} of a thing he carries onto his offer (taken from his inventory); false if he has none or they would give nothing. */
    boolean offer(Screen s, String id, int n) { return offer(s, id, n, null); }

    /** 162 (a): the clicked stack's own first, each unit at its condition (a worn one on the offer by its key, {@link #key}). */
    boolean offer(Screen s, String id, int n, ItemStack prefer) {
        if (id == null) return false;
        double c0 = prefer != null && id.equals(Items.id(prefer)) ? Items.madeCondition(prefer) : Talks.firstCond(s.p, id);
        if (c0 < 0 || worth(s, key(id, c0)) <= 0) return false;
        int k = 0;
        for (double c; k < n && (c = Talks.takeOne(s.p, id, prefer)) >= 0; k++) s.mine.merge(key(id, c), 1, Integer::sum);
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
        if (Talks.ask < 1) Talks.ask = 1;   // their offer changed: the haggle starts over
        Talks.wares.merge(id, -1, Integer::sum);
        s.theirs.merge(id, 1, Integer::sum);
        return true;
    }

    /** One of their offer back among their wares. */
    void unwant(Screen s, String id) {
        if (s.theirs.getOrDefault(id, 0) <= 0) return;
        if (s.theirs.merge(id, -1, Integer::sum) <= 0) s.theirs.remove(id);
        if (Talks.ask < 1) Talks.ask = 1;
        if (!id.equals(QUEEN)) Talks.wares.merge(id, 1, Integer::sum);
    }

    /**
     * HAGGLING (Marek 12-13, 28th: *"players can be given a default price from merchant and can haggle as a minigame ... with his Economy
     * tells the player some about interval where they think the merchant could stil accept, based on the currently haggled. And when
     * player haggles too long, merchant may get angry and give him worse price or deny the trade completely (or maybe even decrease their
     * reputation)."*) [mine, EXAMPLE]: their price is the opening; the lowest they would take lies {@value #SLACK_MIN}-{@value #SLACK_MAX}
     * under it (drawn each meeting, hidden). An offer short of their price is a haggle: at or above that floor they take it; below it they
     * come halfway down to it, and their patience (2-4 haggles, one more at a reputation of {@value #PATIENT_REP}) wears; spent, they are
     * angry: half the time the price goes up a tenth and they haggle no more, half the time they will not deal with him at all and their
     * faction thinks less of him (−1). His Economy against theirs judges where the floor lies: a band round it, narrower the better he
     * is, never above what they ask now. A change to their offer starts the haggle over at their price.
     */
    static final double SLACK_MIN = 0.05, SLACK_MAX = 0.25, ANGRY_DEARER = 1.1, BAND = 0.3;
    static final int PATIENT_REP = 20;

    /** What they want for their offer now: their price × the haggle's share. */
    static int required(int theirs) { return (int) Math.ceil(theirs * Talks.ask - 1e-9); }

    /** The band his Economy judges their floor in, as shares of their price: {low, high}. */
    double[] judged(Screen s) {
        double f = 1 - Talks.slack;
        double w = BAND * Math.max(0.05, Math.min(1, (theirEconomy() + Talks.INITIATOR - pl.character(s.p).skill("Economy")) / 200));
        return new double[]{Math.max(0, f - Talks.hagglePos * w), Math.min(Talks.ask, f + (1 - Talks.hagglePos) * w)};
    }

    String judgedText(Screen s, int theirs) {
        double[] j = judged(s);
        return "you judge they might take as little as " + money((int) Math.floor(theirs * j[0])) + " to " + money((int) Math.ceil(theirs * j[1]));
    }

    /** A haggle: his offer, short of their price, put to them (or the deal, when it is enough). */
    String haggle(Screen s, java.util.Random rnd) {
        int[] sm = sums(s, null);
        int mine = sm[0], theirs = sm[1];
        if (Talks.angry == 2) return "! they will not deal with you any more";
        if (theirs <= 0 || mine >= required(theirs) || Talks.broke) return deal(s);
        if (Talks.angry == 1) return "! they haggle no more: " + money(required(theirs)) + " or nothing";
        if (mine >= Math.ceil(theirs * (1 - Talks.slack) - 1e-9)) {
            Talks.ask = mine / (double) theirs;
            return "They take your offer. " + deal(s);
        }
        Talks.haggles++;
        String faction = s.m.e.kind().key();
        if (Talks.haggles >= Talks.patience + (liked(s) >= PATIENT_REP ? 1 : 0)) {
            if (rnd.nextBoolean()) {
                Talks.angry = 1;
                Talks.ask = ANGRY_DEARER;
                return "! you have haggled too long: annoyed, they now ask " + money(required(theirs)) + " and haggle no more";
            }
            Talks.angry = 2;
            String rep = Reputation.change(faction, -1, s.p.getName() + " haggled too long", "the game");
            Menus.tellGm("trade: " + s.p.getName() + " haggled too long with " + s.m.e.kind().name() + ": they will not deal with him (reputation -1)");
            return "! you have haggled too long: they will not deal with you any more. " + rep;
        }
        Talks.ask -= (Talks.ask - (1 - Talks.slack)) / 2;
        return "They come down to " + money(required(theirs)) + "; " + judgedText(s, theirs)
                + (Talks.haggles + 1 >= Talks.patience ? "; they are losing patience" : "");
    }

    /** The deal: his offer for theirs when it is worth as much; his offer is theirs, theirs his; no change. */
    String deal(Screen s) {
        Map<String, Integer> each = new java.util.HashMap<>();
        int[] sm = sums(s, each);
        int mine = sm[0], theirs = sm[1];
        if (Talks.broke) return "! they have lost enough to you: they will not deal any more";
        if (Talks.angry == 2) return "! they will not deal with you any more";
        if (theirs <= 0) return "! take something of theirs first";
        if (mine < required(theirs)) return "! your offer (" + money(mine) + ") is short of their price (" + money(required(theirs)) + ")";
        Lessons.did("trade");   // TODO 301
        int lost = 0;   // their loss at the things' plain worth (20th)
        for (Map.Entry<String, Integer> e : s.theirs.entrySet()) lost += value(Appraisal.real(e.getKey())) * e.getValue();   // what they really gave
        for (Map.Entry<String, Integer> e : s.mine.entrySet()) lost -= value(e.getKey()) * e.getValue();
        boolean first = !s.mine.isEmpty() && firstHour(s);
        moveAll(s, s.mine, Appraisal.real(s.theirs));   // the town's market: what it got floods it, what it gave drains it
        for (Map.Entry<String, Integer> e : s.mine.entrySet()) {   // sold back: the record of what he paid is used up
            String id = idOf(e.getKey());
            int[] b = Talks.boughtAt.get(id);
            if (b == null) continue;
            int n = Math.max(0, b[0] - e.getValue());
            if (n == 0) Talks.boughtAt.remove(id); else Talks.boughtAt.put(id, new int[]{n, (int) ((long) b[1] * n / b[0])});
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
            Appraisal.give(s.p, e.getKey(), e.getValue());   // a passed-off ware: the real thing in its look
            got.add(e.getValue() + " x " + Talks.name(e.getKey()));
        }
        List<String> gave = new ArrayList<>();
        Map<String, Double> brought = new java.util.TreeMap<>();   // the 241st: what they lack moves them toward what they want
        for (Map.Entry<String, Integer> e : s.mine.entrySet()) {
            gave.add(e.getValue() + " x " + named(e.getKey()));
            String[] t = Items.thing(idOf(e.getKey()));
            if (t != null) brought.merge(kindOf(t[0], Integer.parseInt(t[1]), Integer.parseInt(t[2])), valueD(e.getKey()) * e.getValue(), Double::sum);
        }
        s.mine.clear();
        s.theirs.clear();
        Talks.bartered = true;
        if (Talks.angry == 0) Talks.ask = 1;   // the next deal opens at their price
        if (first) { pl.character(s.p).metKinds.add("market:" + market(s)); pl.save(s.p.getUniqueId()); }
        String faction = s.m.e.kind().key(), extra = "";
        int rep = Math.min(OVERPAY_MAX, (mine - theirs) / OVERPAY);
        if (rep > 0) extra += " " + Reputation.change(faction, rep, s.p.getName() + " gave " + (mine - theirs) + " more than their price", "the game");
        extra += account(s, lost);
        for (Map.Entry<String, Double> e : brought.entrySet()) extra += Peoples.brought(faction, e.getKey(), e.getValue());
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
        if (won) moveAll(s, Map.of(), Appraisal.real(s.theirs)); else moveAll(s, s.mine, Map.of());
        int lost = 0;
        List<String> pot = new ArrayList<>();
        for (Map.Entry<String, Integer> e : s.mine.entrySet()) { pot.add(e.getValue() + " x " + named(e.getKey())); if (!won) lost -= value(e.getKey()) * e.getValue(); }
        for (Map.Entry<String, Integer> e : s.theirs.entrySet()) { pot.add(e.getValue() + " x " + Talks.name(e.getKey())); if (won) lost += value(Appraisal.real(e.getKey())) * e.getValue(); }
        if (won) {
            for (Map.Entry<String, Integer> e : s.mine.entrySet()) give(s.p, e.getKey(), e.getValue());
            for (Map.Entry<String, Integer> e : s.theirs.entrySet()) Appraisal.give(s.p, e.getKey(), e.getValue());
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

    static void give(Player p, String id, int n) {   // 162 (a): a worn thing back at its condition
        for (ItemStack it : Arena.stacks(idOf(id), n)) for (ItemStack rest : p.getInventory().addItem(Items.atCondition(it, condOf(id))).values()) p.getWorld().dropItem(p.getLocation(), rest);
    }

    // ------------------------------------------------------------------ the view
    /** Opens the barter with the scene's traders (their wares drawn once for the scene). */
    Screen open(Player p, Travel.Met m) {
        boolean fresh = Talks.tradingWith != m;
        if (Talks.tradingWith != m) { Talks.tradingWith = m; Talks.bartered = false; Talks.threat = 0; Talks.stock(m, new java.util.Random(pl.rnd.nextLong())); }
        Screen s = new Screen(p, m);
        if (Travel.map != null && !Double.isNaN(Travel.pi) && !Double.isNaN(Travel.pj))
            try { s.land = landAt(Travel.map, (int) Math.floor(Travel.pi), (int) Math.floor(Travel.pj)); } catch (RuntimeException ignored) { s.land = null; }
        WorldMap.Place tw = town();
        s.town = tw == null ? null : tw.name();
        Character buyer = pl.character(p);
        if (!buyer.wanted.isEmpty()) {   // TODO 59: his Fixer's man has it
            Talks.wares.merge(buyer.wanted, 1, Integer::sum);
            Log.send(p, Component.text("\"You are looking for " + Talks.name(buyer.wanted) + "? I was told you would come.\" (your Fixer)", NamedTextColor.GOLD));
            buyer.wanted = "";
        }
        if (fresh) Appraisal.passOff(this, s, pl.rnd);   // 0.261.0 (28th): some pass a ware off as a better one
        for (String x : Appraisal.appraise(s, pl.character(p), pl.rnd)) Log.send(p, Appraisal.told(x));
        s.inv = Bukkit.createInventory(s, 54, Component.text("Barter: " + (Talks.producer != null ? producerName(s.town, Talks.producer) : m.e.kind().name())));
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
                "she needs " + Bees.DRONES + " drones to found a colony") : Items.atCondition(Items.make(idOf(id), Math.max(1, Math.min(64, n))), condOf(id));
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
        s.inv.setItem(SUM_THEIRS, button(Material.GOLD_INGOT, "Their offer: " + money(required(theirs)), NamedTextColor.GOLD,
                required(theirs) != theirs ? "what they ask now (their price " + money(theirs) + ")" : "what they ask",
                "click a ware on the left: one onto it", "each one you take drains their stock: the next costs more"));
        double d = base(s, false);
        s.inv.setItem(INFO, button(Material.PAPER, s.m.e.text(), NamedTextColor.WHITE, "your offer top right, theirs below it; they give no change",
                "the deal: your Economy " + Math.round(c.skill("Economy")) + " against their " + theirEconomy() + ", +" + Talks.INITIATOR + " you start it, reputation "
                        + liked(s) + (Standing.own(c, s.m.e.kind().key(), s.town != null) != 0 ? " (your own name in it)" : "") + (Dears.market(c, s.m.e.kind().key(), s.town) == 0 ? "" : " (" + Dears.trader(c, s.m.e.kind().key(), s.town).name + ", who " + Dears.stage(Dears.trader(c, s.m.e.kind().key(), s.town)).replace("in love", "is in love").replace("fond of", "is fond of") + ": +" + Dears.market(c, s.m.e.kind().key(), s.town) + ")") + " = " + Math.round(d),
                "they ask x" + String.format(java.util.Locale.ROOT, "%.2f", Talks.buyFactor(d)) + " of a thing's worth, pay x" + String.format(java.util.Locale.ROOT, "%.2f", Talks.sellFactor(d))
                        + "; what the land has plenty of is cheaper, what it lacks dearer" + (firstHour(s) ? "; your first sale here: Economy +" + MARKET_FIRST : "")));
        List<String> rs = research(s, c.skill("Economy"));   // TODO 113: market research
        ItemStack info = s.inv.getItem(INFO);
        if (info != null) {
            ItemMeta im = info.getItemMeta();
            List<Component> l = im.lore() == null ? new ArrayList<>() : new ArrayList<>(im.lore());
            for (String x : rs.subList(0, Math.min(4, rs.size()))) l.add(t(x, NamedTextColor.AQUA));
            l.add(t("click: the whole market research (" + rs.size() + " lines)", NamedTextColor.GRAY));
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
        int need = required(theirs);
        boolean ok = theirs > 0 && mine >= need && Talks.angry != 2;
        if (ok) s.inv.setItem(DEAL, button(Material.EMERALD, "Barter", NamedTextColor.GREEN, "your offer (" + money(mine) + ") for theirs (" + money(need) + ")" + (mine > need ? ": no change" : "")));
        else if (Talks.angry == 2) s.inv.setItem(DEAL, button(Material.GRAY_DYE, "They will not deal with you", NamedTextColor.GRAY, "you haggled too long"));
        else if (theirs <= 0) s.inv.setItem(DEAL, button(Material.GRAY_DYE, "Take something of theirs", NamedTextColor.GRAY));
        else if (Talks.angry == 1) s.inv.setItem(DEAL, button(Material.GRAY_DYE, "Offer more (" + money(need - mine) + " short)", NamedTextColor.GRAY, "they haggle no more"));
        else s.inv.setItem(DEAL, button(Material.GOLD_BLOCK, "Haggle: offer yours", NamedTextColor.YELLOW, "they ask " + money(need) + ", you offer " + money(mine),
                judgedText(s, theirs), "under the lowest they would take they come halfway down to it;", "haggle too long and they grow angry"));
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
            String id = Items.id(current), was = Appraisal.claimed(current);
            if (id == null || !offer(s, id, shift && current != null ? current.getAmount() : 1, current)) r = "! they want nothing of that";
            else if (was != null) r = "They look it over: your " + Talks.name(was) + " is only a " + Talks.name(id) + ".";
        } else if (slot == DEAL) r = haggle(s, pl.rnd);
        else if (slot == GAMBLE) r = gamble(s, pl.rnd);
        else if (slot == SUM_MINE) r = pay(s);
        else if (slot == INFO) r = "research";
        else if (slot == LEAVE) r = "leave";
        else if (s.slot[slot] != null) {
            String id = s.slot[slot];
            if (wareSlot(slot)) want(s, id);
            else if (mineSlot(slot)) unoffer(s, id);
            else if (theirsSlot(slot)) unwant(s, id);
        }
        if (!r.equals("leave") && !r.equals("research")) render(s);
        return r;
    }

    /** Leaving: the offers back, the traders gone from the scene (their news if something changed hands). */
    String leave(Screen s) {
        giveBack(s);
        if (Talks.producer != null)
            for (Object[] o : producerMets.values()) if (o[0] == s.m) o[2] = new LinkedHashMap<>(Talks.wares);
        String news = Talks.bartered ? "Over the deal they tell you: " + Talks.news(true) : "";
        Travel.scene.remove(s.m);
        if (Talks.broke) Menus.tellGm("trade: " + s.m.e.kind().name() + " leave the road after their losses (removed from the scene)");
        Talks.tradingWith = null; Talks.credit = 0; Talks.wares.clear(); Talks.bartered = false; Talks.broke = false; Talks.lost = 0;
        Talks.gambler = null; Talks.gambleLost = 0; Talks.road.clear(); Talks.boughtAt.clear(); Talks.producer = null;
        Talks.ask = 1; Talks.angry = 0; Talks.haggles = 0;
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
        } else if (r.equals("research")) Bukkit.getScheduler().runTask(pl, () -> { p.closeInventory(); researchPage(p, s); });
        else if (!r.isEmpty()) Log.send(p, Component.text(r, r.startsWith("!") ? NamedTextColor.GRAY : NamedTextColor.GREEN));
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) { if (e.getView().getTopInventory().getHolder() instanceof Screen) e.setCancelled(true); }

    @EventHandler
    public void onClose(InventoryCloseEvent e) { if (e.getInventory().getHolder() instanceof Screen s) giveBack(s); }
}
