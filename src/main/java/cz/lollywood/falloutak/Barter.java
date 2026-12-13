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
    static final class Store { Map<String, Integer> losses = new LinkedHashMap<>(); }

    Store store = new Store();

    Barter(FalloutakPlugin pl) {
        this.pl = pl;
        this.file = pl.getDataFolder().toPath().resolve("barter.json");
        try { if (java.nio.file.Files.exists(file)) store = GSON.fromJson(java.nio.file.Files.readString(file), Store.class); } catch (Exception e) { pl.getLogger().warning("barter.json: " + e); }
        if (store == null || store.losses == null) store = new Store();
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
     * {@value #RESEARCH_NUMBERS}. GAMBLING: the two offers as the stakes, matched at the deal's prices (so his Economy decides how much his
     * stake counts), the game by Gambling against the traders' {@value #THEIR_GAMBLING}: 50 % + half the difference, 5-95 %; won, he keeps
     * his stake and takes theirs; lost, they take his. Trade routes come with the trade part (none in the game yet).
     */
    static final int RESEARCH_WORDS = 50, RESEARCH_NUMBERS = 100, THEIR_GAMBLING = 50;
    /** The kinds of things the land's plenty speaks of (the prices' {@link #plenty}). */
    static final List<String> KINDS = List.of("Food", "Water", "Fuel", "Wood", "Salvage", "Metal", "Stone and glass", "Electronics", "Machinery",
            "Textile", "Medicine", "Chems", "Rounds", "Explosives");

    /** Market research's lines by his Economy. */
    static List<String> research(double economy, Map<String, Double> land) {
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
        return l;
    }

    /** The game's chance for him: 50 % + half his Gambling over theirs, 5-95 %. */
    static double gambleChance(double his, double theirs) { return Math.max(5, Math.min(95, 50 + (his - theirs) / 2)); }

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
    int price(Screen s, String id) {
        int v = value(id);
        return v <= 0 ? 0 : (int) Math.ceil(v * Talks.buyFactor(base(s, false) + PLENTY * plenty(typeOf(id), s.land)));
    }

    /** One of yours: what they give for it (less where the land has plenty of it). */
    int worth(Screen s, String id) {
        int v = value(id);
        return v <= 0 ? 0 : (int) Math.floor(v * Talks.sellFactor(base(s, true) - PLENTY * plenty(typeOf(id), s.land)));
    }

    int mineSum(Screen s) { int v = 0; for (Map.Entry<String, Integer> e : s.mine.entrySet()) v += worth(s, e.getKey()) * e.getValue(); return v; }

    int theirsSum(Screen s) { int v = 0; for (Map.Entry<String, Integer> e : s.theirs.entrySet()) v += price(s, e.getKey()) * e.getValue(); return v; }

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
        int mine = mineSum(s), theirs = theirsSum(s);
        if (Talks.broke) return "! they have lost enough to you: they will not deal any more";
        if (theirs <= 0) return "! take something of theirs first";
        if (mine < theirs) return "! your offer (" + mine + ") is worth less than theirs (" + theirs + ")";
        int lost = 0;   // their loss at the things' plain worth (20th)
        for (Map.Entry<String, Integer> e : s.theirs.entrySet()) lost += value(e.getKey()) * e.getValue();
        for (Map.Entry<String, Integer> e : s.mine.entrySet()) lost -= value(e.getKey()) * e.getValue();
        boolean first = !s.mine.isEmpty() && firstHour(s);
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
        return "The deal: " + String.join(", ", gave) + " (" + mine + ") for " + String.join(", ", got) + " (" + theirs + ")" + (mine > theirs ? "; they give no change." : ".")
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

    /** TODO 113: a game for the two offers (matched at the deal's prices); won, both his; lost, both theirs. */
    String gamble(Screen s, java.util.Random rnd) {
        int mine = mineSum(s), theirs = theirsSum(s);
        if (Talks.broke) return "! they have lost enough to you: no more games";
        if (s.mine.isEmpty() || theirs <= 0) return "! stake something of yours against something of theirs";
        if (s.theirs.containsKey(QUEEN)) return "! they will not stake the queen";
        if (mine < theirs) return "! your stake (" + mine + ") is worth less than theirs (" + theirs + ")";
        Character c = pl.character(s.p);
        double ch = gambleChance(c.skill("Gambling"), THEIR_GAMBLING);
        int d = 1 + rnd.nextInt(100);
        boolean won = d <= ch;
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
        String extra = account(s, lost);
        String r = "The game (your Gambling " + Math.round(c.skill("Gambling")) + " against their " + THEIR_GAMBLING + ": " + Math.round(ch) + " %, rolled " + d + "): "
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

    private ItemStack shown(Screen s, String id, int n, String what) {
        ItemStack it = id.equals(QUEEN) ? button(Material.HONEYCOMB, "A young giant bee queen", NamedTextColor.GOLD, "the Pirates' breed (tier " + Bees.QUEEN_TIER + ")",
                "she needs " + Bees.DRONES + " drones to found a colony") : Items.make(id, Math.max(1, Math.min(64, n)));
        return labelled(it, List.of(t(what, NamedTextColor.YELLOW), t(n + " here; click: one " + (what.startsWith("they ask") ? "onto their offer" : "back"), NamedTextColor.GRAY)));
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
            s.inv.setItem(sl, shown(s, id, id.equals(QUEEN) ? 1 : Talks.wares.get(id), "they ask " + price(s, id)));
        }
        fillSide(s, s.mine, true);
        fillSide(s, s.theirs, false);
        Character c = pl.character(s.p);
        int mine = mineSum(s), theirs = theirsSum(s);
        s.inv.setItem(SUM_MINE, button(Material.GOLD_NUGGET, "Your offer: " + mine, NamedTextColor.GOLD, "worth to them, by your Economy " + Math.round(c.skill("Economy")),
                "click a thing in your inventory: one onto it (shift: the stack)"));
        s.inv.setItem(SUM_THEIRS, button(Material.GOLD_INGOT, "Their offer: " + theirs, NamedTextColor.GOLD, "what they ask",
                "click a ware on the left: one onto it"));
        double d = base(s, false);
        s.inv.setItem(INFO, button(Material.PAPER, s.m.e.text(), NamedTextColor.WHITE, "your offer top right, theirs below it; they give no change",
                "the deal: your Economy " + Math.round(c.skill("Economy")) + " against their " + theirEconomy() + ", +" + Talks.INITIATOR + " you start it, reputation "
                        + Reputation.of(s.m.e.kind().key()) + " = " + Math.round(d),
                "they ask x" + String.format(java.util.Locale.ROOT, "%.2f", Talks.buyFactor(d)) + " of a thing's worth, pay x" + String.format(java.util.Locale.ROOT, "%.2f", Talks.sellFactor(d))
                        + "; what the land has plenty of is cheaper, what it lacks dearer" + (firstHour(s) ? "; your first sale here: Economy +" + MARKET_FIRST : "")));
        List<String> rs = research(c.skill("Economy"), s.land);   // TODO 113: market research
        ItemStack info = s.inv.getItem(INFO);
        if (info != null) {
            ItemMeta im = info.getItemMeta();
            List<Component> l = im.lore() == null ? new ArrayList<>() : new ArrayList<>(im.lore());
            for (String x : rs) l.add(t(x, NamedTextColor.AQUA));
            im.lore(l);
            info.setItemMeta(im);
        }
        boolean stake = !s.mine.isEmpty() && theirs > 0 && mine >= theirs && !s.theirs.containsKey(QUEEN);
        double gch = gambleChance(c.skill("Gambling"), THEIR_GAMBLING);
        s.inv.setItem(GAMBLE, stake ? button(Material.RABBIT_FOOT, "Gamble for it", NamedTextColor.LIGHT_PURPLE, "your Gambling " + Math.round(c.skill("Gambling"))
                        + " against their " + THEIR_GAMBLING + ": " + Math.round(gch) + " % to win", "won: you keep your stake and take theirs; lost: they take yours",
                        "the stakes at the deal's prices (your Economy counts)")
                : button(Material.GRAY_DYE, "Gamble: stake as much as theirs", NamedTextColor.GRAY, "your offer is the stake, theirs the pot's other half"));
        boolean ok = theirs > 0 && mine >= theirs;
        s.inv.setItem(DEAL, ok ? button(Material.EMERALD, "Barter", NamedTextColor.GREEN, "your offer (" + mine + ") for theirs (" + theirs + ")" + (mine > theirs ? ": no change" : ""))
                : button(Material.GRAY_DYE, theirs <= 0 ? "Take something of theirs" : "Offer more (" + (theirs - mine) + " short)", NamedTextColor.GRAY));
        s.inv.setItem(LEAVE, button(Material.BARRIER, "Done trading", NamedTextColor.RED, "the traders go their way" + (Talks.bartered ? "; they tell you their news" : "")));
    }

    private void fillSide(Screen s, Map<String, Integer> side, boolean mine) {
        int sl = mine ? 0 : 27;
        for (Map.Entry<String, Integer> e : side.entrySet()) {
            while (sl < (mine ? 27 : 54) && !(mine ? mineSlot(sl) : theirsSlot(sl))) sl++;
            if (sl >= (mine ? 27 : 54)) return;
            s.slot[sl] = e.getKey();
            s.inv.setItem(sl, shown(s, e.getKey(), e.getValue(), mine ? "worth " + worth(s, e.getKey()) + " to them" : "they ask " + price(s, e.getKey())));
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
