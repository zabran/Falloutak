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

    static final int LAND_WEEKS = 100, BEHIND = 4;
    /** A storehouse's week a local's day's wage, its keeper's day the same (93's scale) [mine]. */
    static final int RENT = Talks.wageDay(), KEEPER_DAY = Talks.wageDay();

    /**
     * OWN RAFTS AND BARGES (Marek 12-14, 37th: *"you can build raft from T1 wood+tools, or barge from T2. For numbers, check how much
     * work and resources these took historically."*; 38th: *"91 - that sounds great, thank you, accepted."*; the history read:
     * `game-mechanics-research` `reference/river-craft.md`): built at a warehouse of yours on a river from its goods, by local hands at
     * a local's wage a day each from its purse (`Talks.wageDay`), its Gear and tools wearing by their tier a work hour (`Production.toolWear`) of {@value #WORK_H}-hour
     * days [mine]. A RAFT [real: a Vltava section of 15-26 logs, ~25-30 m³, bound in 2-3 days]: {@value #RAFT_WOOD} kg of Wood I by
     * {@value #RAFT_HANDS} in {@value #RAFT_DAYS} days with Gear and tools I; {@value #RAFT_LOAD} kg on top, a crew of {@value #RAFT_CREW};
     * downstream only, and where it leaves the river its timber is sold at the town's market (the crew walks on). A BARGE [real: an Inn
     * Plätte of 1935, 25 t, 18 days by 3 boatbuilders]: {@value #BARGE_WOOD} kg of Wood II (planks, root knees) and {@value #BARGE_METAL} kg
     * of Metal I (clamps and cramps) by {@value #BARGE_HANDS} in {@value #BARGE_DAYS} days with Gear and tools II; {@value #BARGE_LOAD} kg, a
     * crew of {@value #BARGE_CREW} (boatmen hired for the places the caravan cannot man); down free, up towed by the caravan's animals, one
     * each {@value #TOW_KG} kg of its load [real: 1 horse per 5-10 t]; it lasts {@value #BARGE_YEARS} years [real: 4-6]; it waits at a
     * warehouse of yours where it leaves the river, else it is broken up and sold there as firewood [real: the Gmunden Trauners]. A caravan
     * going downstream from a warehouse with craft takes a barge, else a raft [mine].
     */
    static final int RAFT_WOOD = 12000, RAFT_HANDS = 4, RAFT_DAYS = 3, RAFT_LOAD = 3000, RAFT_CREW = 4;
    static final int BARGE_WOOD = 5000, BARGE_METAL = 30, BARGE_HANDS = 3, BARGE_DAYS = 18, BARGE_LOAD = 25000, BARGE_CREW = 5, BARGE_YEARS = 5, TOW_KG = 7500;
    static final int WORK_H = 8;
    static final String FIREWOOD = "Fuel|1|1";

    /** A raft or barge being built: ready at that game week; a raft's timber rows. */
    static final class Build {
        String kind = "";
        double ready;
        Map<String, Integer> timber = new LinkedHashMap<>();
    }

    static final class Warehouse {
        String town = "";
        boolean owned, shop, shut;
        /** The week its rent is paid to (rented); the shop's hours accounted. */
        double paidTo, shopClock;
        Map<String, Integer> goods = new LinkedHashMap<>();
        int purse, takings;
        List<String> ledger = new ArrayList<>();
        /** Its own craft (91): each raft its timber's rows, each barge the week it was built; the builds under way; the tools' wear carried by tier. */
        List<Map<String, Integer>> rafts = new ArrayList<>();
        List<Double> barges = new ArrayList<>();
        List<Build> builds = new ArrayList<>();
        Map<String, Double> wear = new LinkedHashMap<>();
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
            if (w.builds == null) w.builds = new ArrayList<>();
            for (Build b : new ArrayList<>(w.builds)) {
                if (b.ready > now + 1e-9) continue;
                w.builds.remove(b);
                if (b.kind.equals("raft")) w.rafts.add(b.timber); else w.barges.add(b.ready);
                out.add("at " + w.town + ": your " + b.kind + " is built");
            }
            for (Double built : new ArrayList<>(w.barges))
                if (now - built >= BARGE_YEARS * 52.0) {
                    w.barges.remove(built);
                    w.goods.merge(FIREWOOD, BARGE_WOOD, Integer::sum);
                    out.add("at " + w.town + ": a barge " + BARGE_YEARS + " years old broken up, " + BARGE_WOOD + " kg of firewood into the store");
                }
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
            int tier = Integer.parseInt(k[1]), rar = Integer.parseInt(k[2]), v = Talks.value(k[0], tier, rar);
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

    // ------------------------------------------------------------------ rafts and barges (91)
    /** The river a town lies on, else null. */
    static String riverOf(String town) {
        for (var e : Caravans.RIVERS.entrySet()) if (e.getValue().contains(town)) return e.getKey();
        return null;
    }

    /** The units of a type and tier it holds, every rarity. */
    static int units(Warehouse w, String type, int tier) {
        int n = 0;
        for (var e : w.goods.entrySet()) if (e.getKey().startsWith(type + "|" + tier + "|")) n += e.getValue();
        return n;
    }

    /** Takes n units of a type and tier from its goods, the lowest rarity first; the rows taken. */
    static Map<String, Integer> takeUnits(Warehouse w, String type, int tier, int n) {
        Map<String, Integer> got = new LinkedHashMap<>();
        List<String> rows = new ArrayList<>();
        for (String k : w.goods.keySet()) if (k.startsWith(type + "|" + tier + "|")) rows.add(k);
        rows.sort(java.util.Comparator.comparingInt(k -> Integer.parseInt(k.split("\\|")[2])));
        for (String k : rows) {
            if (n <= 0) break;
            int x = Math.min(n, w.goods.get(k));
            w.goods.merge(k, -x, Integer::sum);
            got.merge(k, x, Integer::sum);
            n -= x;
        }
        w.goods.values().removeIf(v -> v <= 0);
        return got;
    }

    /** Its Gear and tools of at least a tier, the lower tiers and rarities first (a better tool is not worn unasked). */
    static List<String> toolRows(Warehouse w, int tier) {
        List<String> l = new ArrayList<>();
        for (var e : w.goods.entrySet()) {
            String[] k = e.getKey().split("\\|");
            if (k[0].equals("Gear and tools") && e.getValue() > 0 && Integer.parseInt(k[1]) >= tier) l.add(e.getKey());
        }
        l.sort(java.util.Comparator.comparingInt((String k) -> Integer.parseInt(k.split("\\|")[1])).thenComparingInt(k -> Integer.parseInt(k.split("\\|")[2])));
        return l;
    }

    /** Builds a raft or a barge at a warehouse on a river: its goods, its tools worn, the hands' wages from its purse; ready in its days. */
    static String build(Warehouse w, String kind) {
        boolean raft = kind.equals("raft");
        if (!raft && !kind.equals("barge")) return "! a raft or a barge";
        if (w.shut) return "! the warehouse at " + w.town + " is shut";
        if (riverOf(w.town) == null) return "! " + w.town + " lies on no river the boats use";
        int tier = raft ? 1 : 2, hands = raft ? RAFT_HANDS : BARGE_HANDS, days = raft ? RAFT_DAYS : BARGE_DAYS, wood = raft ? RAFT_WOOD : BARGE_WOOD;
        int wages = hands * days * Talks.wageDay(), hours = hands * days * WORK_H;
        double x = w.wear.getOrDefault("" + tier, 0.0) + hours * Production.toolWear(tier) / 100.0;   // the tier's wear a work hour (39th), the wear carried
        int need = Math.max(1, (int) Math.ceil(x - 1e-9)), worn = (int) Math.floor(x + 1e-9);
        List<String> tools = toolRows(w, tier);
        int have = 0;
        for (String k : tools) have += w.goods.get(k);
        String tt = tier == 1 ? "I" : "II";
        if (have < need) return "! " + need + " Gear and tools " + tt + " or better needed in its store (" + hours + " work hours wear " + Txt.f(hours * Production.toolWear(tier) / 100.0) + "), it holds " + have;
        if (units(w, "Wood", tier) < wood) return "! " + wood + " kg of Wood " + tt + " needed in its store, it holds " + units(w, "Wood", tier);
        if (!raft && units(w, "Metal", 1) < BARGE_METAL) return "! " + BARGE_METAL + " kg of Metal I needed in its store (the clamps), it holds " + units(w, "Metal", 1);
        if (w.purse < wages) return "! the " + hands + " hands' wages, " + Barter.money(wages) + ", are more than its purse";
        Build b = new Build();
        b.kind = kind;
        b.ready = Barter.week() + days / 7.0;
        Map<String, Integer> t = takeUnits(w, "Wood", tier, wood);
        if (raft) b.timber = t;
        else takeUnits(w, "Metal", 1, BARGE_METAL);
        for (String k : tools) while (x >= 1 - 1e-9 && w.goods.getOrDefault(k, 0) > 0) { x -= 1; w.goods.merge(k, -1, Integer::sum); }
        w.goods.values().removeIf(v -> v <= 0);
        w.wear.put("" + tier, x);
        w.purse -= wages;
        w.builds.add(b);
        Caravans.save();
        return "A " + kind + " is being built at " + w.town + ": " + wood + " kg of Wood " + tt + (raft ? "" : " and " + BARGE_METAL + " kg of Metal I") + ", " + hands
                + " hands for " + days + " days (" + Barter.money(wages) + "), " + worn + " Gear and tools worn out; ready in " + days + " days.";
    }

    /** A caravan about to go down a river from a town takes your barge there, else your raft (91). */
    static void board(Caravans.Trip t, String town, String river) {
        Warehouse w = at(town);
        if (w == null || w.shut || t.craft != null && !t.craft.isEmpty()) return;
        if (!w.barges.isEmpty()) { t.craft = "barge"; t.craftBuilt = w.barges.remove(0); }
        else if (!w.rafts.isEmpty()) { t.craft = "raft"; t.raftTimber = w.rafts.remove(0); }
        else return;
        t.craftOf = w.town;
        t.craftRiver = river;
        t.log.add("took your " + t.craft + " at " + town);
        Caravans.save();
    }

    /** The load a towed barge carries: the goods and the people (the animals walk the towpath). */
    static double towLoad(Caravans.Trip t) { return Caravans.kg(t.cargo) + Caravans.PERSON_LOAD * (Caravans.carriers(t) + t.soldiers); }

    /** Whether the caravan's craft goes on from this town: the next leg on its river, down (a barge also up, its animals towing it). */
    static boolean goesOn(Caravans.Trip t, String town) {
        if (t.craft == null || t.craft.isEmpty() || t.leg + 1 >= t.path.size()) return false;
        String next = t.path.get(t.leg + 1), rv = Caravans.river(town, next);
        if (rv == null || !rv.equals(t.craftRiver)) return false;
        if (Caravans.legKmDay(town, next) == Caravans.DOWN_KM) return true;
        return t.craft.equals("barge") && t.animals >= Math.ceil(towLoad(t) / TOW_KG - 1e-9);
    }

    /** The room the craft gives at a town it goes on from (its load less the people's and animals' weight), else 0. */
    static double room(Caravans.Trip t, String town) {
        if (!goesOn(t, town)) return 0;
        return (t.craft.equals("barge") ? BARGE_LOAD : RAFT_LOAD) - Caravans.PERSON_LOAD * (Caravans.carriers(t) + t.soldiers) - Caravans.ANIMAL_LOAD * t.animals;
    }

    /** Where the craft leaves the river (or cannot be towed on): a raft's timber sold at the market, a barge left at your warehouse or broken up. */
    static String landing(FalloutakPlugin pl, Caravans.Trip t, String town, double econ, double start, double rate) {
        if (t.craft == null || t.craft.isEmpty() || goesOn(t, town)) return null;
        String s;
        if (t.craft.equals("raft")) {
            int got = 0, n = 0;
            for (var e : t.raftTimber.entrySet()) { got += Caravans.dump(pl.barter, t, town, e.getKey(), e.getValue(), econ, start, rate); n += e.getValue(); }
            s = "the raft's timber sold, " + n + " kg for " + Barter.money(got);
        } else {
            Warehouse w = at(town);
            if (w != null && !w.shut) { w.barges.add(t.craftBuilt); s = "your barge left at the warehouse"; }
            else s = "your barge broken up, its firewood sold for " + Barter.money(Caravans.dump(pl.barter, t, town, FIREWOOD, BARGE_WOOD, econ, start, rate));
        }
        t.craft = ""; t.craftOf = ""; t.craftRiver = ""; t.raftTimber = new LinkedHashMap<>();
        return s;
    }

    /** The craft at the trip's end: into the warehouse it comes home to, a raft's timber (or a barge's firewood) into the store. */
    static String home(Caravans.Trip t, Warehouse wh) {
        if (t.craft == null || t.craft.isEmpty()) return null;
        String s;
        if (t.craft.equals("barge") && wh != null) { wh.barges.add(t.craftBuilt); s = "the barge back at the warehouse"; }
        else if (t.craft.equals("barge")) { t.cargo.merge(FIREWOOD, BARGE_WOOD, Integer::sum); s = "the barge broken up for firewood"; }
        else { for (var e : t.raftTimber.entrySet()) t.cargo.merge(e.getKey(), e.getValue(), Integer::sum); s = "the raft's timber brought in"; }
        t.craft = ""; t.craftOf = ""; t.craftRiver = ""; t.raftTimber = new LinkedHashMap<>();
        return s;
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
        String rv = riverOf(w.town);
        if (rv != null) {
            lines.add(line("On " + rv + ": " + w.rafts.size() + " rafts, " + w.barges.size() + " barges" + (w.builds.isEmpty() ? "" : ", " + w.builds.size() + " being built")
                    + "; a caravan going down from here takes a barge, else a raft.", NamedTextColor.AQUA));
            b.add(btn("Build a raft", RAFT_WOOD + " kg of Wood I, Gear and tools I, " + RAFT_HANDS + " hands x " + RAFT_DAYS + " days (" + Barter.money(RAFT_HANDS * RAFT_DAYS * Talks.wageDay())
                    + "); " + RAFT_LOAD + " kg on top, downstream only, its timber sold where it lands", x -> { say(x, build(w, "raft")); page(pl, x, w); }));
            b.add(btn("Build a barge", BARGE_WOOD + " kg of Wood II, " + BARGE_METAL + " kg of Metal I, Gear and tools II, " + BARGE_HANDS + " hands x " + BARGE_DAYS + " days ("
                    + Barter.money(BARGE_HANDS * BARGE_DAYS * Talks.wageDay()) + "); " + BARGE_LOAD + " kg, towed up by your animals, " + BARGE_YEARS + " years", x -> { say(x, build(w, "barge")); page(pl, x, w); }));
        }
        b.add(btn("Put 9 mm rounds in its purse", "all the 9x19 rounds you carry", x -> {
            int v = Casino.roundsWorth(x);
            if (v > 0 && Casino.takeRounds(x, v)) { w.purse += v; Caravans.save(); }
            page(pl, x, w);
        }));
        if (w.purse > 0) b.add(btn("Take its purse", Barter.money(w.purse), x -> { w.purse = Casino.giveRounds(x, w.purse); Caravans.save(); page(pl, x, w); }));
        if (!w.owned) b.add(btn("Buy its land", Barter.money(landPrice()) + " where a power's law holds", x -> { say(x, buy(w.town, v -> Casino.takeRounds(x, v))); page(pl, x, w); }));
        if (w.goods.isEmpty()) b.add(btn("Give it up", "its purse to you first", x -> { Casino.giveRounds(x, w.purse); list.remove(w); Caravans.save(); menu(pl, x); }));
        Menus.menu(p, "Warehouse: " + w.town, lines, b, x -> menu(pl, x));
    }
}
