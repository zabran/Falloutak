package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.line;
import static cz.lollywood.falloutak.Menus.say;

/**
 * WAREHOUSES (Marek 12-14, 36th: *"you can have a warehouse and either sell it locally or make caravan from that place with a lot
 * cheaper options"*; 37th: *"Warehouse - yes. It can also be a middle point for restock you caravans and work as local shop selling your
 * goods (+50 Economy bonus). Also, you can buy the land from local authorities, if they are able to have actual laws working."*)
 * [mine, EXAMPLE]: a store of its own at a town and a purse. It is rented on the town's leader's deal ({@value #RENT} a week from its
 * purse; {@value #BEHIND} weeks behind and the leader shuts it, its goods held until paid), or its land is bought
 * ({@value #LAND_WEEKS} weeks' rent from your 9 mm) where a power's law holds (one of its posts within {@value Barter#MARKET_KM} km).
 * A route's stop there stores what the caravan carries or takes what it holds; a caravan passing it takes its clean food for the keep to
 * its next stop; a route may set out from it and come back to it (its goods and its purse). Its shop sells its goods to the town's
 * market each day with the customers starting the trade (+{@value Talks#INITIATOR}, the stall's rule), at most a tenth of the town's
 * market of a kind a day, never under a thing's worth after the town's tax; a local keeper runs it for {@value #KEEPER_DAY} a day.
 */
final class Warehouses {
    private Warehouses() {}

    static final int RENT = 50, LAND_WEEKS = 100, BEHIND = 4, KEEPER_DAY = 20;

    static final class Warehouse {
        String town = "";
        boolean owned, shop, shut;
        /** The week its rent is paid to (rented); the shop's hours accounted. */
        double paidTo, shopClock;
        Map<String, Integer> goods = new LinkedHashMap<>();
        int purse, takings;
        List<String> ledger = new ArrayList<>();
    }

    static final List<Warehouse> list = new ArrayList<>();

    static Warehouse at(String town) { for (Warehouse w : list) if (w.town.equals(town)) return w; return null; }

    /** The power whose post stands within {@value Barter#MARKET_KM} km of a town (its law holds there), else null. */
    static String lawAt(String town) {
        WorldMap.Place q = Travel.map == null ? null : Travel.map.place(town);
        if (q == null) return null;
        String best = null;
        double bd = Barter.MARKET_KM;
        for (WorldMap.Src s : Travel.map.bases) {
            if (!"patrol".equals(s.kind) || s.group == null || s.cleared) continue;
            double d = Travel.map.km(q.i() + 0.5, q.j() + 0.5, s.i + 0.5, s.j + 0.5);
            if (d <= bd) { bd = d; best = s.group; }
        }
        return best;
    }

    /** Rents a warehouse at a town on its leader's deal. */
    static String rent(String town) {
        if (Travel.map == null || Travel.map.place(town) == null) return "! no such town: " + town;
        if (at(town) != null) return "! you have a warehouse at " + town;
        Caravans.Deal d = Caravans.deals.get(town);
        if (d == null || !d.kind.equals("leader")) return "! the leader of " + town + " rents only to whom he has a deal with";
        Warehouse w = new Warehouse();
        w.town = Travel.map.place(town).name();
        w.paidTo = Barter.week();
        list.add(w);
        Caravans.save();
        return "A warehouse at " + w.town + ", rented for " + Barter.money(RENT) + " a week from its purse.";
    }

    /** The land's price: {@value #LAND_WEEKS} weeks' rent. */
    static int landPrice() { return LAND_WEEKS * RENT; }

    /** Buys the land of a warehouse (a new one or the rented one) where a power's law holds; paid by whoever buys it. */
    static String buy(String town, java.util.function.IntPredicate pay) {
        if (Travel.map == null || Travel.map.place(town) == null) return "! no such town: " + town;
        String law = lawAt(town);
        if (law == null) return "! no power's law holds at " + town + ": nobody can sell you its land, only its leader rent it";
        Warehouse w = at(town);
        if (w != null && w.owned) return "! the land at " + town + " is yours";
        if (!pay.test(landPrice())) return "! the land costs " + Barter.money(landPrice());
        if (w == null) { w = new Warehouse(); w.town = Travel.map.place(town).name(); list.add(w); }
        w.owned = true;
        w.shut = false;
        Caravans.save();
        return "The land of your warehouse at " + w.town + " is yours, under " + Caravans.powerName(law) + "'s law (" + Barter.money(landPrice()) + ").";
    }

    /** Time passes: each rented warehouse's rent from its purse by the week (behind {@value #BEHIND} weeks, shut); each open shop's days. */
    static List<String> tick(FalloutakPlugin pl, double hours) {
        List<String> out = new ArrayList<>();
        double now = Barter.week();
        for (Warehouse w : list) {
            if (!w.owned) {
                while (w.paidTo + 1 <= now + 1e-9 && w.purse >= RENT) { w.purse -= RENT; w.paidTo += 1; }
                if (!w.shut && now - w.paidTo >= BEHIND) {
                    w.shut = true;
                    out.add("the leader of " + w.town + " shut your warehouse: its rent " + Math.round(now - w.paidTo) + " weeks behind, its goods held until paid");
                }
                if (w.shut && w.paidTo + BEHIND > now) w.shut = false;
            }
            if (w.shop && !w.shut) {
                w.shopClock += hours;
                while (w.shopClock >= 24 - 1e-9) { w.shopClock -= 24; String s = shopDay(pl, w); if (s != null) w.ledger.add(0, s); }
                while (w.ledger.size() > 12) w.ledger.remove(w.ledger.size() - 1);
            }
        }
        if (!list.isEmpty()) Caravans.save();
        return out;
    }

    /** A shop's day: its keeper paid, its goods sold row by row while a unit fetches its worth after the tax, a tenth of a kind's market. */
    static String shopDay(FalloutakPlugin pl, Warehouse w) {
        if (w.purse < KEEPER_DAY) { w.shop = false; return "the shop shut: no money for its keeper"; }
        w.purse -= KEEPER_DAY;
        Barter b = pl.barter;
        double rate = Caravans.tax(w.town);
        int got = 0, taxed = 0, n = 0;
        for (var e : w.goods.entrySet()) {
            String[] k = e.getKey().split("\\|");
            int tier = Integer.parseInt(k[1]), rar = Integer.parseInt(k[2]), v = Talks.value(tier, rar);
            String kind = Barter.kindOf(k[0], tier, rar);
            double cap = Caravans.STALL_DAY * Barter.size(w.town, kind), used = 0, gotX = 0, taxX = 0;
            while (e.getValue() > 0 && used + v <= cap) {
                double u = Caravans.exact(b, w.town, k[0], tier, rar, false, Talks.TRADERS, v / Barter.size(w.town, kind), Caravans.economyAt(w.town), Talks.INITIATOR);
                if (u * (1 - rate) < v - 1e-9) break;
                b.move(w.town, kind, v);
                e.setValue(e.getValue() - 1);
                used += v; gotX += u * (1 - rate); taxX += u * rate; n++;
            }
            got += (int) Math.floor(gotX + 1e-9);
            taxed += (int) Math.round(taxX);
        }
        w.goods.values().removeIf(x -> x <= 0);
        w.purse += got;
        w.takings += got;
        b.save();
        return n == 0 ? null : "the shop sold " + n + " things for " + Barter.money(got) + (taxed > 0 ? " (the town's tax " + Barter.money(taxed) + ")" : "");
    }

    /** Puts a caravan's goods of a row into a warehouse, at most n. */
    static int store(Warehouse w, Map<String, Integer> cargo, String row, int n) {
        int k = Math.min(n, cargo.getOrDefault(row, 0));
        if (k <= 0) return 0;
        cargo.merge(row, -k, Integer::sum);
        w.goods.merge(row, k, Integer::sum);
        return k;
    }

    /** Takes a row from a warehouse into a caravan, at most n and what the room holds. */
    static int take(Warehouse w, Map<String, Integer> cargo, String row, int n, double roomKg) {
        String[] k = row.split("\\|");
        double each = Math.max(0.01, Items.unitKg(k[0], Integer.parseInt(k[1])));
        int can = (int) Math.floor(Math.max(0, roomKg - Caravans.kg(cargo)) / each + 1e-9);
        int x = Math.min(Math.min(n, w.goods.getOrDefault(row, 0)), can);
        if (x <= 0) return 0;
        w.goods.merge(row, -x, Integer::sum);
        w.goods.values().removeIf(v -> v <= 0);
        cargo.merge(row, x, Integer::sum);
        return x;
    }

    /** A caravan passing a warehouse takes its clean food (Food III) for the keep to its next stop (37th: a middle point to restock). */
    static String restock(FalloutakPlugin pl, Caravans.Trip t, String town, double roomKg) {
        Warehouse w = at(town);
        if (w == null || w.shut || t.leg + 1 >= t.path.size()) return null;
        WorldMap.Place a = Travel.map.place(town), z = Travel.map.place(t.path.get(t.leg + 1));
        if (a == null || z == null) return null;
        double days = Travel.map.km(a.i() + 0.5, a.j() + 0.5, z.i() + 0.5, z.j() + 0.5) / Caravans.legKmDay(town, z.name());
        int want = (int) Math.ceil(Caravans.need(pl, t)[0] * Math.ceil(days) - 1e-9), took = 0;
        for (String row : new ArrayList<>(w.goods.keySet())) {
            if (took >= want) break;
            if (row.startsWith("Food|3|") || row.startsWith("Food|4|")) took += take(w, t.cargo, row, want - took, roomKg);
        }
        return took > 0 ? "at " + town + "'s warehouse: took " + took + " portions of clean food for the road" : null;
    }

    // ------------------------------------------------------------------ the menus
    static void menu(FalloutakPlugin pl, Player p) {
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        lines.add(line("Warehouses: a store and a purse at a town, rented on its leader's deal (" + Barter.money(RENT) + " a week) or its land bought where a power's law holds ("
                + Barter.money(landPrice()) + "); routes store and take there, caravans restock clean food there, a route may set out from it; its shop sells your goods (+50).", NamedTextColor.WHITE));
        for (Warehouse w : list) {
            lines.add(line(w.town + (w.owned ? " (yours)" : " (rented)") + (w.shut ? " SHUT" : "") + ": " + w.goods.values().stream().mapToInt(i -> i).sum() + " things, purse "
                    + Barter.money(w.purse) + (w.shop ? ", the shop open" : ""), NamedTextColor.AQUA));
            b.add(btn(w.town, "its goods, its purse, its shop", x -> page(pl, x, w)));
        }
        b.add(btn("A warehouse at a town", "rent it on the leader's deal, or buy the land where a power's law holds",
                x -> Menus.ask(x, "A warehouse", "Rent: the town's leader must have a deal with you. Buy: a power's post within " + Math.round(Barter.MARKET_KM) + " km keeps the law there.",
                        List.of(Ui.In.text("town", Component.text("Town")).maxLength(60).build(), Menus.choice("how", "How", List.of("rent", "buy the land"))),
                        Menus.form("Do it", "the warehouse", (v, y) -> {
                            String t = v.getText("town").trim();
                            say(y, "rent".equals(v.getText("how")) ? rent(t) : buy(t, w -> Casino.takeRounds(y, w)));
                            menu(pl, y);
                        }), y -> menu(pl, y))));
        Menus.menu(p, "Warehouses", lines, b, x -> Caravans.menu(pl, x));
    }

    static void page(FalloutakPlugin pl, Player p, Warehouse w) {
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        lines.add(line(w.town + (w.owned ? ": the land yours" : ": rented, paid to week " + Math.round(w.paidTo)) + (w.shut ? "; SHUT by its leader until the rent is paid" : "")
                + "; purse " + Barter.money(w.purse) + "; the shop's takings " + Barter.money(w.takings), NamedTextColor.WHITE));
        for (var e : w.goods.entrySet()) { String[] k = e.getKey().split("\\|"); lines.add(line(e.getValue() + " x " + Base.genericName(k[0], Integer.parseInt(k[1]), Integer.parseInt(k[2])), NamedTextColor.WHITE)); }
        for (String s : w.ledger) lines.add(line(s, NamedTextColor.GRAY));
        b.add(btn(w.shop ? "Close the shop" : "Open the shop", w.shop ? "its goods stay in store" : "a local keeper sells its goods, " + Barter.money(KEEPER_DAY) + " a day from its purse",
                x -> { w.shop = !w.shop; Caravans.save(); page(pl, x, w); }));
        b.add(btn("Put 9 mm rounds in its purse", "all the 9x19 rounds you carry", x -> {
            int v = Casino.roundsWorth(x);
            if (v > 0 && Casino.takeRounds(x, v)) { w.purse += v; Caravans.save(); }
            page(pl, x, w);
        }));
        if (w.purse > 0) b.add(btn("Take its purse", Barter.money(w.purse), x -> { Casino.giveRounds(x, w.purse); w.purse = 0; Caravans.save(); page(pl, x, w); }));
        if (!w.owned) b.add(btn("Buy its land", Barter.money(landPrice()) + " where a power's law holds", x -> { say(x, buy(w.town, v -> Casino.takeRounds(x, v))); page(pl, x, w); }));
        if (w.goods.isEmpty()) b.add(btn("Give it up", "its purse to you first", x -> { Casino.giveRounds(x, w.purse); list.remove(w); Caravans.save(); menu(pl, x); }));
        Menus.menu(p, "Warehouse: " + w.town, lines, b, x -> menu(pl, x));
    }
}
