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
 * (the traders stay in the scene); leaving ends the trade (their news if something changed hands). The prices are {@link Talks}'s
 * (the clicking player's Economy, their band's factor, {@link Reputation#priceFactor}); a young bee queen, when they have one, is a ware.
 */
final class Barter implements Listener {
    final FalloutakPlugin pl;

    Barter(FalloutakPlugin pl) { this.pl = pl; }

    /** The ware that is a young bee queen (no item of its own). */
    static final String QUEEN = "queen";

    /** One player's barter with the scene's traders: the two offers (id -> how many) and what each slot shows. */
    static final class Screen implements InventoryHolder {
        final Player p;
        final Travel.Met m;
        Inventory inv;
        final Map<String, Integer> mine = new LinkedHashMap<>(), theirs = new LinkedHashMap<>();
        final String[] slot = new String[54];
        Screen(Player p, Travel.Met m) { this.p = p; this.m = m; }
        @Override public Inventory getInventory() { return inv; }
    }

    /** The columns of their wares, of your offer and their offer, the middle's rows [mine]. */
    static final int MID = 4, SUM_MINE = MID, SUM_THEIRS = 9 + MID, INFO = 18 + MID, DEAL = 36 + MID, LEAVE = 45 + MID;

    static boolean wareSlot(int s) { return s >= 0 && s < 54 && s % 9 < MID; }

    static boolean mineSlot(int s) { return s >= 0 && s < 27 && s % 9 > MID; }

    static boolean theirsSlot(int s) { return s >= 27 && s < 54 && s % 9 > MID; }

    // ------------------------------------------------------------------ the prices (pure on the model)
    double factor(Screen s) { return Reputation.priceFactor(Reputation.bandOf(s.m.e.kind().key())); }

    /** One of their wares: what they ask (the clicking player's Economy, their band's factor). */
    int price(Screen s, String id) {
        if (id.equals(QUEEN)) return Bees.price(pl.character(s.p));
        int[] t = Talks.tr(id);
        return t == null ? 0 : (int) Math.ceil(Talks.buyPrice(t[0], t[1], pl.character(s.p)) * factor(s));
    }

    /** One of yours: what it is worth to them. */
    int worth(Screen s, String id) {
        int[] t = Talks.tr(id);
        return t == null ? 0 : Math.min(Talks.value(t[0], t[1]), (int) Math.floor(Talks.sellPrice(t[0], t[1], pl.character(s.p)) / factor(s)));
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
        if (theirs <= 0) return "! take something of theirs first";
        if (mine < theirs) return "! your offer (" + mine + ") is worth less than theirs (" + theirs + ")";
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
        Menus.tellGm("travel: " + s.p.getName() + " bartered with " + s.m.e.kind().name() + ": " + String.join(", ", gave) + " for " + String.join(", ", got));
        return "The deal: " + String.join(", ", gave) + " (" + mine + ") for " + String.join(", ", got) + " (" + theirs + ")" + (mine > theirs ? "; they give no change." : ".");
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
        double rf = factor(s);
        int mine = mineSum(s), theirs = theirsSum(s);
        s.inv.setItem(SUM_MINE, button(Material.GOLD_NUGGET, "Your offer: " + mine, NamedTextColor.GOLD, "worth to them, by your Economy " + Math.round(c.skill("Economy")),
                "click a thing in your inventory: one onto it (shift: the stack)"));
        s.inv.setItem(SUM_THEIRS, button(Material.GOLD_INGOT, "Their offer: " + theirs, NamedTextColor.GOLD, "what they ask" + (rf != 1 ? " (their prices x " + rf + ")" : ""),
                "click a ware on the left: one onto it"));
        double e = c.skill("Economy");
        s.inv.setItem(INFO, button(Material.PAPER, s.m.e.text(), NamedTextColor.WHITE, "your offer top right, theirs below it; they give no change",
                "your Economy " + Math.round(e) + ": they ask x" + String.format(java.util.Locale.ROOT, "%.2f", Talks.askFactor(e)) + " of a thing's worth, pay x"
                        + String.format(java.util.Locale.ROOT, "%.2f", Talks.payFactor(e)) + " (x1 both at " + Math.round(Talks.ECONOMY_TOP) + ")"));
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
        Talks.tradingWith = null; Talks.credit = 0; Talks.wares.clear(); Talks.bartered = false;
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
