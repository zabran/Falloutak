package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.line;
import static cz.lollywood.falloutak.Menus.say;

/**
 * THE PLAYERS' OWN STALL (TODO 121 (c); the 31st: *"they can also open stall and inthat case, they get the 50 points advantage"*; the 32nd: *"yes, but they must get permision and pay either fine or taxes"*) [the numbers mine]:
 * a player stands a day ({@link #HOURS} h) at a town's market with things of his pack: the customers come to him and pay for starting the trade, unit by unit on the town's market, at most {@link Caravans#STALL_DAY} of it of a kind a
 * day, never under the price he set. With the leader's LEAVE (his deal, or asked for: Rhetorics {@link #LEAVE}, {@link #LEAVE_DAYS} days) the town takes its tax; without it nothing, but one day in three somebody comes round for a
 * FINE: {@link #FINE} times the tax, and the town's people think worse of him.
 */
final class Stall {
    private Stall() {}

    static final int HOURS = 8, LEAVE = 50, LEAVE_DAYS = 7, FINE = 3, WORSE = -2;
    static final double CAUGHT = 1 / 3.0;

    /** What each player has put out: an item of his pack (its id) -> how many (kept only while the server runs). */
    static final Map<String, Map<String, Integer>> out = new LinkedHashMap<>();
    /** The least he sells for, a share of the worth. */
    static final Map<String, Double> least = new LinkedHashMap<>();

    /** Until what day he has the leader's leave here (with his deal always). */
    static boolean leave(Barter b, String town) {
        Caravans.Deal d = Caravans.deals.get(town);
        return d != null && d.kind.equals("leader") || b.store.leave.getOrDefault(town, -1) >= Diplomacy.day();
    }

    static String ask(Barter b, Character c, String town) {
        if (leave(b, town)) return "! you have it already";
        double rh = c.skill("Rhetorics") + Bribe.held(c, "leader:" + town);
        String no = Try.again(c, "stall:" + town);
        if (!no.isEmpty()) return no;
        Try.Roll roll = Try.at(c, rh, LEAVE);
        Bribe.spend(c, "leader:" + town);
        if (!roll.ok()) { Try.wait(c, "stall:" + town, 24 * Try.WEEK); return "! the leader of " + town + " says no" + roll.text("Rhetorics") + ": ask again in a week, or let another of you ask"; }
        b.store.leave.put(town, Diplomacy.day() + LEAVE_DAYS);
        b.save();
        return "You may stand on the market of " + town + " for " + LEAVE_DAYS + " days, for " + Tolls.pct(Caravans.tax(town)) + " of what you sell.";
    }

    /** Why nobody would buy from him here, or "". */
    static String shut(String town) {
        Caravans.Deal d = Caravans.deals.get(town);
        if (d != null && d.closed) return "its leader wants " + Barter.money(d.demand) + " first";
        String whose = Joining.whose(town);
        return whose != null && !whose.isEmpty() && !Reputation.trades(Reputation.bandOf(whose)) ? "they do not trade with you" : "";
    }

    /** What of it a stall sells: the store's things, not a made design (its buyers want it in the hand: the barter). */
    static boolean goods(String id) { return Items.thing(id) != null; }

    static Map<String, Integer> pack(Player p) {
        Map<String, Integer> l = new LinkedHashMap<>();
        for (ItemStack it : p.getInventory().getStorageContents()) { String id = it == null ? null : Items.id(it); if (id != null && goods(id)) l.merge(id, it.getAmount(), Integer::sum); }
        return l;
    }

    /** A day at it: what it sold, unit by unit, dearest first; the takings in rounds of 9 mm. */
    static String day(FalloutakPlugin pl, Player p, String town, Random rnd) {
        String no = shut(town);
        if (!no.isEmpty()) return "! " + no;
        Character c = pl.character(p);
        Map<String, Integer> mine = out.getOrDefault(p.getUniqueId().toString(), Map.of()), has = pack(p);
        if (mine.isEmpty()) return "! nothing is put out";
        double floor = least.getOrDefault(p.getUniqueId().toString(), 0.8), econ = c.skill("Economy"), got = 0;
        Map<String, Double> used = new LinkedHashMap<>();
        List<String> did = new ArrayList<>();
        for (Map.Entry<String, Integer> e : List.copyOf(mine.entrySet())) {
            String[] t = Items.thing(e.getKey());
            int tier = Integer.parseInt(t[1]), rar = Integer.parseInt(t[2]), v = Talks.value(t[0], tier, rar), n = 0, most = Math.min(e.getValue(), has.getOrDefault(e.getKey(), 0));
            String kind = Barter.kindOf(t[0], tier, rar);
            double size = Barter.size(town, kind), sum = 0;
            while (n < most && used.getOrDefault(kind, 0.0) + v <= Caravans.STALL_DAY * size) {
                double u = Caravans.exact(pl.barter, town, t[0], tier, rar, false, econ, v / size, Caravans.economyAt(town), Talks.INITIATOR);
                if (u < floor * v - 1e-9) break;
                used.merge(kind, (double) v, Double::sum);
                pl.barter.move(town, kind, v);
                sum += u; n++;
            }
            for (int k = 0; k < n; k++) Items.take(p, e.getKey());
            if (n > 0) did.add(n + " x " + Talks.name(e.getKey()) + " for " + Barter.money((int) Math.floor(sum + 1e-9)));
            if (n >= e.getValue()) mine.remove(e.getKey()); else mine.put(e.getKey(), e.getValue() - n);
            got += sum;
        }
        boolean may = leave(pl.barter, town);
        double rate = Caravans.tax(town), tax = got * rate;
        String after = "";
        if (may) { got -= tax; if (tax >= 1) after = "; the town's tax " + Barter.money((int) Math.round(tax)); }
        else if (got > 0 && rnd.nextDouble() < CAUGHT) {
            double fine = Math.min(got, FINE * Math.max(tax, 0.02 * got));
            got -= fine;
            String whose = Joining.whose(town);
            after = "; somebody came round for a fine: " + Barter.money((int) Math.round(fine)) + (whose == null || whose.isEmpty() ? "" : ". " + Reputation.change(whose, WORSE, c.name + " stood on the market of " + town + " without leave", "the game"));
        }
        String me = p.getUniqueId().toString();
        got += pl.barter.store.change.getOrDefault(me, 0.0);
        int whole = (int) Math.floor(got + 1e-9), pay = whole - Casino.giveRounds(p, whole);   // what is less than a round comes with the next takings
        pl.barter.store.change.put(me, got - pay);
        pl.barter.save();
        after += pay > 0 ? "; you have " + Barter.money(pay) + " in your hand" : got > 0 ? "; less than a round, it waits for your next takings" : "";
        String body = Hud.pass(c, HOURS * 60);
        Menus.tellGm("trade: " + c.name + "'s stall at " + town + ": " + (did.isEmpty() ? "nothing sold" : String.join(", ", did)) + after);
        return "A day at your stall in " + town + ": " + (did.isEmpty() ? "nobody paid your price" : "sold " + String.join(", ", did)) + after + "." + (body == null ? "" : " " + body);
    }

    // ------------------------------------------------------------------ its page
    static void button(FalloutakPlugin pl, String town, List<Ui.Btn> b) {
        b.add(btn("A stall of your own on the market of " + town, "a day of your time; the customers come to you and pay for starting the trade", x -> page(pl, x, town)));
    }

    static void page(FalloutakPlugin pl, Player p, String town) {
        String me = p.getUniqueId().toString(), no = shut(town);
        Character c = pl.character(p);
        Map<String, Integer> mine = out.computeIfAbsent(me, k -> new LinkedHashMap<>()), has = pack(p);
        mine.keySet().removeIf(id -> !has.containsKey(id));
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        boolean may = leave(pl.barter, town);
        double floor = least.getOrDefault(me, 0.8);
        lines.add(line(may ? "You have the leader's leave: the town takes " + Tolls.pct(Caravans.tax(town)) + " of what you sell." : "You have no leave: no tax, but one day in three a fine, " + FINE + " times the tax, and they think worse of you.", may ? NamedTextColor.GREEN : NamedTextColor.GOLD));
        lines.add(line("A day sells at most " + Math.round(100 * Caravans.STALL_DAY) + " % of the town's market of a kind; nothing under " + Math.round(100 * floor) + " % of its worth.", NamedTextColor.GRAY));
        for (Map.Entry<String, Integer> e : mine.entrySet()) lines.add(line("Put out: " + e.getValue() + " x " + Talks.name(e.getKey()), NamedTextColor.WHITE));
        if (!may) {
            double rh = c.skill("Rhetorics") + Bribe.held(c, "leader:" + town);
            b.add(btn("Ask the leader for leave", LEAVE_DAYS + " days, for " + Tolls.pct(Caravans.tax(town)) + " of what you sell; Rhetorics " + Math.round(rh) + " of " + LEAVE + ": " + Try.odds(rh, LEAVE), x -> { say(x, ask(pl.barter, c, town)); page(pl, x, town); }));
        }
        if (!no.isEmpty()) lines.add(line("Stand there a day: " + no + ".", NamedTextColor.DARK_GRAY));
        else if (mine.isEmpty()) lines.add(line("Stand there a day: nothing is put out.", NamedTextColor.DARK_GRAY));
        else b.add(btn("Stand there a day", HOURS + " hours of yours", x -> { say(x, day(pl, x, town, pl.rnd)); page(pl, x, town); }));
        b.add(btn("Your least price", "now " + Math.round(100 * floor) + " % of a thing's worth", x -> Menus.ask(x, "Your least price", "In % of a thing's worth; a rare thing goes for more, a flooded market for less.",
                List.of(Ui.In.numberRange("f", Component.text("Not under, %"), 10, 300).step(5f).initial((float) Math.round(100 * floor)).width(300).build()),
                Menus.form("Set it", "", (v, y) -> { least.put(me, Math.round(v.getFloat("f")) / 100.0); page(pl, y, town); }), y -> page(pl, y, town))));
        for (Map.Entry<String, Integer> e : has.entrySet()) {
            String id = e.getKey(), name = Talks.name(id);
            if (mine.containsKey(id)) b.add(btn("Take back " + name, "", x -> { mine.remove(id); page(pl, x, town); }));
            else b.add(btn("Put out " + e.getValue() + " x " + name, "all you carry of it", x -> { mine.put(id, e.getValue()); page(pl, x, town); }));
        }
        if (has.isEmpty()) lines.add(line("Nothing in your pack a stall could sell (made things go at the barter).", NamedTextColor.DARK_GRAY));
        Menus.menu(p, "Your stall in " + town, lines, b, x -> Travel.menu(pl, x));
    }
}
