package cz.lollywood.falloutak;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.line;
import static cz.lollywood.falloutak.Menus.say;
import static cz.lollywood.falloutak.Menus.tellGm;

/**
 * TODO 113, THE TRADE ROUTES (Marek 12-13, 27th: *"they need logistics (some people to transfer the good over some road preferably using a
 * vehicle and being armed for defence) + agreement of both sides + to actually be profitable, they need to sell goods that are more
 * expensive in the place and buy cheaper goods in the place at the time they get there ... the measure, timing and rate are also
 * important."*; 28th: the journey *"agreed"*, *"since the caravan passes through other places, it can sell and buy at more than one
 * place"*, *"they can also buy and sell in bigger trading route"*, without vehicles first, the ambush *"settled by the plugin from the
 * guards' strength"*) [mine, EXAMPLE unless quoted]:
 * <ul>
 *   <li>a ROUTE is the plan: its towns in order from the base, what to sell and buy at each (a row of the base's store, how many, the
 *   lowest price a unit is sold at, the highest one is bought at), the group whose idle people go (porters and guards in one: each
 *   carries what he can beside his own things, {@link Kit#room}, and fights), the pack animals ({@value #ANIMAL_KG} kg each), how often it sets out, and its purse of
 *   9 mm rounds (the currency) to buy with; its ledger keeps each trip;</li>
 *   <li>a CARAVAN is one trip: it takes the goods to sell from the base's store (as much as it can carry) and the purse, walks a crew's
 *   {@value #DAY_KM} km a day from town to town, rolls the danger every 4 hours where it is on the road (the crews' rule: a hostile group
 *   spotted in time is kept away from, one not spotted falls on it and the fight goes by both sides' strength; overrun, it loses half its
 *   goods and purse and turns home; raiders weigh it, below), and trades at each town on the town's market (the barter's
 *   prices and walk: the group's Economy against the town's traders, the land, the market, the season; each unit moves the market);
 *   home, the goods go into the base's store and the purse back to the route;</li>
 *   <li>time moves with the GM's Pass time, as the crews' and the base's.</li>
 *   <li>TOLLS AND TAXES (28th: *"we should look into the toll+tax issue seriously"*; the survey: the `game-mechanics-research` skill,
 *   `reference/trade.md`; 29th: *"flat tax per person etc. would work better for most communities. But some tolls may ask for similar
 *   percental tax, if it makes sense."*; the 242nd: reasonable in the Union's lands, *"completely random and unreasonable"* out of them): {@link Tolls}: a patrol
 *   met in peace takes the book's flat toll a head in the Union's land, whatever it likes outside; the Union's army in its own land keeps a customs post and
 *   takes a share of the goods' worth ({@value #CUSTOMS}, the Sound's and the pound toll's 1-2 %); raiders: the flat toll from a caravan of friends (29th: *"even some
 *   riders may ask for reasonable flat tolls if you have good reputation with them"*: {@value Reputation#FRIENDLY}), else by its strength (below); a town taxes an
 *   outsider's trade on its market by its place ({@link Tolls#tax}), the base's own town nothing.</li>
 *   <li>THE AGREEMENT (28th: *"either the deal with local leader, or trade just directly with the supplier (but local leader may later
 *   want a cut if not made the agreement before)"*): the leader's deal, made in person (Rhetorics and Economy {@value #DEAL_SKILL}, 29th:
 *   *"it needs both, but each can be with a different person"*: the best of the party in the town at each), lowers the tax to {@value #AGREED_TAX}; trading directly, the route buys its town's own produce from the
 *   producer (his price, untaxed), but each trip the leader notices it {@value #NOTICE} of the time and wants the tax he missed;
 *   paid, every trade there pays him the outsider's rate from then on; unpaid (the purse too thin), the town is closed to the route
 *   until the purse settles it.</li>
 *   <li>WHO GOES (28th: *"you could pay people for the caravan or you could make deal with local leader for him to send his people (but
 *   then you do not make the profit)"*; 29th: *"a paid escort from a power - this makes more sense, especially for the competent
 *   factions"*): besides the group's own people, HIRED HANDS carry and guard for {@value #HAND_DAY} a day each; an ESCORT from a power
 *   (a patrol of the map) fights for {@value #ESCORT_DAY} a soldier a day, as strong as that power's soldiers (a competent power's are
 *   worth more for the same pay), and that power's own patrols and customs let it pass; the wages are paid from the purse when it sets
 *   out, as many as it pays. Or THE LEADER'S PEOPLE of a town you have a deal with go instead of yours: none of yours is at risk, but
 *   what the trip gained (the purse and the goods' worth above what went out) is his.</li>
 *   <li>RAIDERS WEIGH THE CARAVAN (31st: *"Raider also should not try to mess with them if they are strong enough - power can actually
 *   let you ignore tolls"*): raiders who talk let a caravan stronger than they are pass, ask a flat toll a carrier of one up to half
 *   their strength, and take a quarter only when {@value #STRONG} times stronger (friends never more than the flat toll); raiders out
 *   for a fight keep off a caravan {@value #STRONG} times stronger than they are.</li>
 *   <li>THE DEAL'S PREPARED PRICES (31st: *"part of the deals with local producers and leaders could be partially prepared prices. So
 *   they could use the negotiaters skills, or at least hedge the 50 points, since in this case the trade is pre-estabilished"*): at a
 *   town whose leader made the deal, the caravan trades at the better of its own Economy and the negotiator's (the party's best Economy
 *   when the deal was made), and nobody pays the starter's {@value Talks#INITIATOR}; bought direct from a producer, no starter's 50
 *   either. A STALL (31st: *"they can also open stall and inthat case, they get the 50 points advantage"*): the caravan stays N days
 *   at a town's market and the customers come to it, so they pay the 50; a day it turns over at most {@value #STALL_DAY} of the town's
 *   market of a kind each way, and the days are paid as the road's.</li>
 * </ul>
 */
final class Caravans {
    private Caravans() {}

    static final double DAY_KM = Crews.DAY_KM, LIGHT_KG = 25, ANIMAL_KG = 100, WEEK_H = 168;
    static final String ACTIVITY = "caravan";
    static final int MAX_LEDGER = 12, DEAL_SKILL = 75;
    static final double OUTSIDER_TAX = 0.10, AGREED_TAX = 0.05, NOTICE = 0.25, CUSTOMS = 0.02;
    /** Raiders weigh the caravan: the ratio past which they take a quarter or it keeps them off; a stall's day of a town's market, its
     *  longest stay [mine, EXAMPLE]. */
    static final double STRONG = 2, STALL_DAY = 0.1;
    static final int MAX_STALL = 14;
    /** A hired hand's wage and an escort's soldier's, a day [mine, EXAMPLE]. */
    /** 95 (40th: *"the inexpirienced hired hand working for day's food+water and +15% top"*): a hired hand eats the caravan's keep and gets 15 %
     *  of a day's clean keep besides; an escort's soldier (his skill, his kit, the risk) a whole day's keep besides [mine]. */
    static final int HAND_DAY = (int) Math.round(0.15 * Talks.keepDay()), ESCORT_DAY = Talks.keepDay(), MAX_HIRED = 20;
    /**
     * THE KEEP ON THE ROAD (Marek 12-14, 35th: *"The minimum keep is not charged yet - charge it. That is THE principal issue why long
     * caravans are hard ... They cannot bring all the provision all the travel and need to buy it in local communities"*; 32nd, 86b: never
     * less than *"food, water and other resources they consume during the time, and that is also what you need is you use your own
     * people"*; 37th: *"Food I and II is radioactive. Unless they are ghouls, they will not eat T1 food, if they can help it, and
     * instead only eat T3 food."*) [mine, EXAMPLE]: each day on the road or at a stall everyone the caravan takes ({@link #need}) eats
     * {@value #KEEP_FOOD} portions (a walking day: 16 hours at rest and 8 walking with a 25 kg load, {@link Rules#walkFood}: ~33 food
     * points, 8 a portion) and drinks {@value #KEEP_WATER} l: the living clean food (Food III) and clean water, a ghoul the hot food; the
     * Food they carry first, then the community's they pass (the nearest town: from its producers at their price where the caravan has its
     * leader's deal or trades direct, else its market, the caravan starting the trade without a deal; the purchase drains that market);
     * water drawn and boiled where the ground round is clean ({@value #CLEAN_WATER} of it or more) and the land has water, else bought
     * as Water III; a pack animal grazes in summer and autumn and eats hay bought at {@value #FODDER} a day in winter and spring. Short of
     * money they eat the hot food they carry rather than starve, then go hungry. The hired and the escort are paid their wages besides.
     * The base no longer feeds the people away on a caravan.
     */
    static final double KEEP_FOOD = 4, KEEP_WATER = 3, CLEAN_WATER = 0.5;

    /** Who carries more eats more: the walking day's portions by the kg on his back ({@link Rules#walkFood}, the players' own), {@value #KEEP_FOOD} at {@value #LIGHT_KG} kg or less. */
    static double keepFood(double kg) { return KEEP_FOOD * day(Math.max(LIGHT_KG, kg)) / day(LIGHT_KG); }

    private static double day(double kg) { return 16 + 8 * Rules.walkFood(Rules.BODY_KG, kg, DAY_KM / 8, Rules.TERRAIN); }
    static final int FODDER = Talks.hours(0.2);   // ~10 kg of hay a beast a day, ~0.02 work hours a kg [inf]
    /**
     * BY RIVER (Marek 12-14, 35th: *"You use river to travel part of the way in very cheap, simple (and also safe as far as this new world
     * is concerned) way. Then you can continue using road or rail to reach the rest of the way."*; `09f` §1, round 1: *"Boats will stick
     * to the river"*, a boat 40 km a day downstream with 1-2 t): a leg between two towns on one navigable river goes by water,
     * {@value #DOWN_KM} km a day downstream and {@value #UP_KM} upstream, towed from the bank [mine, EXAMPLE]; nobody is met on the water;
     * hired barges of {@value #BARGE_KG} kg (the goods, {@value #PERSON_LOAD} kg a person, {@value #ANIMAL_LOAD} an animal) at
     * {@value #BARGE_DAY} a day each, the boatman and his mate [mine, EXAMPLE], paid as the leg starts; a purse too thin walks it. The rivers
     * by their towns downstream [real]; the Vltava's dams above Prague (Orlík, Slapy: no locks for barges) leave it from Prague down; the
     * Saale joins the Labe at Barby, by Calbe; the locks worked by hand [mine].
     */
    static final double DOWN_KM = 40, UP_KM = 15, BARGE_KG = 2000, PERSON_LOAD = 80, ANIMAL_LOAD = 400;
    static final int BARGE_DAY = (int) Math.round(2.4 * Talks.keepDay());   // the boatman and his mate unfed (2 x 1.15) and the barge's hire [mine]
    static final Map<String, List<String>> RIVERS = new LinkedHashMap<>();
    static {
        RIVERS.put("the Traun", List.of("Bad Ischl", "Gmunden", "Wels", "Linz"));
        RIVERS.put("the Danube", List.of("Regensburg", "Straubing", "Deggendorf", "Passau", "Linz", "Ybbs an der Donau", "Melk", "Krems an der Donau",
                "Tulln an der Donau", "Wien", "Bratislava"));
        RIVERS.put("the Salzach and the Inn", List.of("Hallein", "Salzburg", "Burghausen", "Braunau am Inn", "Passau"));
        RIVERS.put("the Vltava", List.of("Praha", "Mělník"));
        RIVERS.put("the Labe", List.of("Pardubice", "Přelouč", "Kolín", "Poděbrady", "Brandýs nad Labem-Stará Boleslav", "Mělník", "Roudnice nad Labem",
                "Litoměřice", "Ústí nad Labem", "Děčín", "Dresden", "Meißen", "Riesa", "Torgau", "Lutherstadt Wittenberg", "Dessau", "Calbe (Saale)", "Magdeburg"));
        RIVERS.put("the Saale", List.of("Halle (Saale)", "Bernburg (Saale)", "Calbe (Saale)"));
        RIVERS.put("the Vistula", List.of("Kraków", "Sandomierz"));
        RIVERS.put("the Oder", List.of("Kędzierzyn-Koźle", "Opole", "Wrocław"));
    }

    /** The river both towns lie on, else null. */
    static String river(String a, String b) {
        if (a == null || b == null || a.equals(b)) return null;
        for (var e : RIVERS.entrySet()) if (e.getValue().contains(a) && e.getValue().contains(b)) return e.getKey();
        return null;
    }

    /** The km a day of a leg: by water down or up a river, else on foot. */
    static double legKmDay(String from, String to) {
        String rv = river(from, to);
        if (rv == null) return DAY_KM;
        List<String> l = RIVERS.get(rv);
        return l.indexOf(to) > l.indexOf(from) ? DOWN_KM : UP_KM;
    }

    /** A cart and its horse on a barge, kg [mine]. */
    static final double CART_LOAD = 700;

    /** The barges a load needs: its goods, its people, its animals and its carts. */
    static int barges(Trip t) { return (int) Math.ceil((kg(t.cargo) + PERSON_LOAD * (carriers(t) + t.soldiers) + ANIMAL_LOAD * t.animals + CART_LOAD * vehicles(t).size()) / BARGE_KG - 1e-9); }

    /** A town's agreement for the routes: "leader" (its rate) or "direct" (the producer, untaxed until noticed), what went untaxed,
     *  the leader's demand (the tax he missed), a closed town. */
    static final class Deal {
        String kind = "leader";
        double rate = AGREED_TAX;
        /** The negotiator's Economy (the leader's deal: the party's best when it was made). */
        double economy;
        int evaded, demand;
        boolean closed;
    }

    static final Map<String, Deal> deals = new LinkedHashMap<>();

    /** The tax on a town's market for the routes: none at home, the leader's rate, else an outsider's. */
    static double tax(String town) {
        if (Crews.home() != null && Crews.home().name().equals(town)) return 0;
        Deal d = deals.get(town);
        double stranger = Tolls.tax(town);
        return d != null && d.kind.equals("leader") ? Math.min(d.rate, stranger) : stranger;
    }

    static String deal(FalloutakPlugin pl, Character c, String town) { return deal(pl, List.of(c), town); }

    /** The leader's deal, in person (the party in the town): its best Rhetorics and its best Economy, each against {@value #DEAL_SKILL}. */
    static String deal(FalloutakPlugin pl, List<Character> party, String town) {
        if (town == null) return "! no town within " + Txt.f(Barter.MARKET_KM) + " km: the leader is met in person";
        Deal d = deals.get(town);
        if (d != null && d.kind.equals("leader")) return "! " + town + " has a deal with you already (" + Math.round(100 * d.rate) + " %)";
        if (d != null && d.closed) return "! the leader of " + town + " wants " + Barter.money(d.demand) + " first (what your routes owe him)";
        Character talker = talker(party, "leader:" + town), reckoner = best(party, "Economy");
        double rh = talker == null ? 0 : said(talker, party, "leader:" + town), ec = reckoner == null ? 0 : reckoner.skill("Economy");
        if (rh < DEAL_SKILL || ec < DEAL_SKILL)
            return "! the leader of " + town + " will not bind himself to you: Rhetorics " + DEAL_SKILL + " to win him (the party's best " + Math.round(rh)
                    + ") and Economy " + DEAL_SKILL + " to set the terms (the party's best " + Math.round(ec) + "), one person or two";
        Character c = talker;
        boolean cheated = d != null && d.kind.equals("cut");   // traded past him once: no better than an outsider's rate
        Deal n = new Deal();
        n.rate = cheated ? OUTSIDER_TAX : AGREED_TAX;
        n.economy = ec;
        deals.put(town, n);
        save();
        String who = talker == reckoner ? c.name : talker.name + " and " + reckoner.name;
        tellGm("caravans: " + who + " made a deal with the leader of " + town + ": the routes pay " + Math.round(100 * n.rate) + " % on its market");
        return "The leader of " + town + " agrees: your routes trade on its market for " + Math.round(100 * n.rate) + " % (an outsider pays "
                + Math.round(100 * Tolls.tax(town)) + " % this week), at prices " + reckoner.name + " set (Economy " + Math.round(ec) + ", nobody pays for starting the trade).";
    }

    /** What a member's word is worth to somebody: his Rhetorics, what he slipped him, his music there today. */
    private static double word(Character c, String who) { return c.skill("Rhetorics") + Bribe.held(c, who) + Music.bonus(c); }

    /** The one whose word is worth most to him. */
    private static Character talker(List<Character> party, String who) {
        Character b = null;
        for (Character c : party) if (c != null && !c.dead && (b == null || word(c, who) > word(b, who))) b = c;
        return b;
    }

    /** The word is spoken: what it was worth; the bribes are gone. */
    private static double said(Character talker, List<Character> party, String who) {
        double w = word(talker, who);
        for (Character c : party) if (c != null) Bribe.spend(c, who);
        return w;
    }

    /** The party's living member best at a skill. */
    static Character best(List<Character> party, String skill) {
        Character b = null;
        for (Character c : party) if (c != null && !c.dead && (b == null || c.skill(skill) > b.skill(skill))) b = c;
        return b;
    }

    /**
     * A POWER'S PASS FOR A ROUTE (Marek 12-14, 33rd: *"Power uses the toll to finance the patrol which protects the land, so they will want
     * the toll each time, but just like with local leaders, local power leaders may be willing to change this for a specific trade route
     * that they find important (so players may be able to negotiate to instead pay percentage from the salt trade and extend the salt
     * trade further to Jihlava and rest of Czechia, stabilizing the region)."*) [mine, EXAMPLE]: a power's patrols take their toll at every
     * meeting; its local leader, met in person at one of its posts (within {@value Barter#MARKET_KM} km), may give one route a pass
     * instead: its patrols and customs let that route's caravans by and the route pays the power {@value #PASS_SHARE} of every sale it
     * makes. He gives it only to a route he finds important, one that sells a kind where the land lacks it (salt into the district), and
     * only for Rhetorics and Economy {@value #DEAL_SKILL} as a town's leader (one person or two).
     */
    static final double PASS_SHARE = 0.03;

    /** A patrol's or an army's power: a big faction (`Arena.faction`), else the patrol's own group. */
    static String powerOf(String kindKey) {
        String f = Arena.faction(kindKey);
        if (f != null) return f;
        return kindKey.startsWith("patrol:") ? kindKey.substring(7) : kindKey;
    }

    /** A power's name for the players: its patrol's. */
    static String powerName(String power) {
        WorldMap.Kind k = Travel.map == null ? null : Travel.map.kinds.get("patrol:" + power);
        return k == null ? power : k.name();
    }

    /** The power whose post (a patrol's base) stands nearest the party within {@value Barter#MARKET_KM} km: its local leader. */
    static String postHere() {
        if (Travel.map == null || Double.isNaN(Travel.pi) || Double.isNaN(Travel.pj)) return null;
        String best = null;
        double bd = Barter.MARKET_KM;
        for (WorldMap.Src s : Travel.map.bases) {
            if (!"patrol".equals(s.kind) || s.group == null || s.cleared) continue;
            double d = Travel.map.km(Travel.pi, Travel.pj, s.i + 0.5, s.j + 0.5);
            if (d <= bd) { bd = d; best = s.group; }
        }
        return best;
    }

    /** The powers whose patrols or posts a route's way meets in peace (as the scout reads its legs). */
    static java.util.Set<String> powersOn(Route r) {
        java.util.Set<String> out = new java.util.TreeSet<>();
        List<WorldMap.Place> ps = new ArrayList<>();
        ps.add(base(r));
        for (String s : r.stops) ps.add(Travel.map.place(s));
        ps.add(base(r));
        for (int k = 1; k < ps.size(); k++) {
            double fi = ps.get(k - 1).i() + 0.5, fj = ps.get(k - 1).j() + 0.5, ti = ps.get(k).i() + 0.5, tj = ps.get(k).j() + 0.5;
            int n = Math.max(1, (int) Math.ceil(Travel.map.km(fi, fj, ti, tj)));
            for (int s = 0; s < n; s++) {
                int i = (int) Math.floor(fi + (ti - fi) * (s + 0.5) / n), j = (int) Math.floor(fj + (tj - fj) * (s + 0.5) / n);
                if (!Travel.map.inside(i, j)) continue;
                for (WorldMap.Row row : Travel.map.table(i, j, Travel.season, true))
                    if ((patrolKind(row.kind()) || customsKind(row.kind())) && row.peace() > 0) out.add(powerOf(row.kind().key()));
            }
        }
        return out;
    }

    /** Why a power finds a route important: the first kind it sells where the land lacks it ("Salt at Třešť"), else null. */
    static String important(Route r) {
        for (Order o : r.orders) {
            if (!o.sell) continue;
            WorldMap.Place q = Travel.map.place(o.stop);
            if (q == null) continue;
            Map<String, Double> land;
            try { land = Barter.landAt(Travel.map, q.i(), q.j()); } catch (RuntimeException e) { continue; }
            if (Barter.plenty(o.kind(), land) <= -Barter.MADE) return o.kind() + " at " + o.stop + ", where the land lacks it";
        }
        return null;
    }

    /** A power's pass for a route, in person at one of its posts: the route important to it, Rhetorics and Economy {@value #DEAL_SKILL}. */
    static String pass(FalloutakPlugin pl, List<Character> party, Route r, String power) {
        if (power == null) return "! no post of a power within " + Txt.f(Barter.MARKET_KM) + " km: its local leader is met in person";
        String nm = powerName(power);
        if (r.passes == null) r.passes = new LinkedHashMap<>();
        if (r.passes.containsKey(power)) return "! " + r.name + " has a pass from " + nm + " already";
        if (!powersOn(r).contains(power)) return "! " + nm + " has no patrols on the way of " + r.name + ": no toll to change";
        String why = important(r);
        if (why == null) return "! " + nm + "'s leader sees nothing in " + r.name + " for his land: a pass only for a route that sells a good where it is lacking";
        Character talker = talker(party, "post:" + power), reckoner = best(party, "Economy");
        double rh = talker == null ? 0 : said(talker, party, "post:" + power), ec = reckoner == null ? 0 : reckoner.skill("Economy");
        if (rh < DEAL_SKILL || ec < DEAL_SKILL)
            return "! " + nm + "'s leader will not change his tolls for you: Rhetorics " + DEAL_SKILL + " to win him (the party's best " + Math.round(rh)
                    + ") and Economy " + DEAL_SKILL + " to set the terms (the party's best " + Math.round(ec) + "), one person or two";
        r.passes.put(power, PASS_SHARE);
        save();
        tellGm("caravans: " + nm + " gave the route " + r.name + " a pass for " + Math.round(100 * PASS_SHARE) + " % of its sales (" + why + ")");
        return nm + "'s leader gives " + r.name + " a pass for " + why + ": his patrols and posts let your caravans by, and the route pays him "
                + Math.round(100 * PASS_SHARE) + " % of every sale instead of the tolls.";
    }

    /** The share of every sale a route pays the powers that gave it a pass. */
    static double passShare(Route r) {
        double s = 0;
        if (r != null && r.passes != null) for (double v : r.passes.values()) s += v;
        return s;
    }

    /** Trading directly with a town's producer (no deal with its leader). */
    static String direct(String town) {
        Deal d = new Deal();
        d.kind = "direct";
        d.rate = 0;
        deals.put(town, d);
        save();
        return "Your routes buy " + town + "'s own produce from the producer, untaxed; its leader may notice.";
    }

    /** An order at a stop: a row of the store, sell or buy, how many, the limit a unit (the lowest sold at, the highest bought at). */
    static final class Order {
        String stop = "", type = "";
        int tier = 1, rarity = 1, n, limit;
        boolean sell;
        /** "" a trade (sell or buy); "store" into the warehouse at the stop, "take" from it (37th). */
        String act = "";

        String row() { return type + "|" + tier + "|" + rarity; }

        /** Its market kind (salt's row is salt's own: {@link Barter#kindOf}). */
        String kind() { return Barter.kindOf(type, tier, rarity); }

        String text() {
            if ("store".equals(act)) return "store " + n + " x " + Base.genericName(type, tier, rarity) + " in the warehouse at " + stop;
            if ("take".equals(act)) return "take " + n + " x " + Base.genericName(type, tier, rarity) + " from the warehouse at " + stop;
            return (sell ? "sell " : "buy ") + n + " x " + Base.genericName(type, tier, rarity) + " at " + stop + (sell ? ", at least " : ", at most ") + Barter.money(limit) + " each";
        }
    }

    static final class Route {
        String id = "", name = "", group = "";
        List<String> stops = new ArrayList<>();
        int people = 1, animals, every = 1;
        /** Hours since it last set out (it sets out when it reaches {@code every} weeks). */
        double since = Double.MAX_VALUE / 4;
        boolean active = true;
        /** TODO 82: the vehicles it takes when they are at home ({@link Vehicles}). */
        List<String> vehicles = new ArrayList<>();
        List<Order> orders = new ArrayList<>();
        int purse;
        List<String> ledger = new ArrayList<>();
        /** Hired hands a trip, an escort (a patrol kind of the map) and its soldiers, a town whose leader sends his people instead. */
        int hands, soldiers;
        String escort = "", leader = "";
        /** The Economy of who agreed the escort's wage (121 (b)); below 0: the traders' own. */
        double bargain = -1;
        /** A stall's days at a town (31st). */
        Map<String, Integer> stalls = new LinkedHashMap<>();
        /** The powers' passes for this route (33rd): the power -> its share of every sale. */
        Map<String, Double> passes = new LinkedHashMap<>();
        /** A warehouse's town it sets out from and comes back to (37th), else the base. */
        String from = "";
    }

    /** Where a route sets out from and comes back to: its warehouse's town, else the base. */
    static WorldMap.Place base(Route r) {
        if (r != null && r.from != null && !r.from.isEmpty() && Warehouses.at(r.from) != null && Travel.map.place(r.from) != null) return Travel.map.place(r.from);
        return Crews.home();
    }

    static final class Trip {
        String route = "", group = "";
        List<String> members = new ArrayList<>(), path = new ArrayList<>();
        int leg, animals, purse, startPurse;
        /** Its driver's Pilot (the 201st). */
        double pilot;
        /** The leg's ends (sector centres) and its hours, the hours walked on it. */
        double fi, fj, ti, tj, legHours, walked, hazard, window, clock;
        /** TODO 75: the date its clock stands at (an epoch day), and the last one it spent under cover from the black rain. */
        long epoch, covered = Long.MIN_VALUE;
        Map<String, Integer> cargo = new LinkedHashMap<>();
        Map<String, Integer> sold = new LinkedHashMap<>(), bought = new LinkedHashMap<>(), paid = new LinkedHashMap<>();
        int income, spent, taxes, tolls;
        /** Who took a toll, and the day of the last ({@link Tolls}: none takes it twice a day). */
        Map<String, Integer> tolled = new LinkedHashMap<>();
        List<String> log = new ArrayList<>();
        /** Carriers not of the base (hired hands or the leader's people), the escort's soldiers, the wages paid, the worth that went out. */
        int hired, soldiers, wages, startWorth;
        String escort = "", leader = "";
        /** Hours left at a town's stall. */
        double stay;
        /** The days fed so far, the keep paid, the portions they went without (35th), the hot portions eaten for want of clean (37th). */
        int fed, keep, hungry, hot;
        /** TODO 241: the portions its people lack now, their Food bar's hollow ({@link #foodShare}): bought and eaten with the next day's. */
        double owed;
        /** On a river leg (35th): by water, no meetings; the barges' fares paid. */
        boolean boat;
        int fares;
        /** TODO 82: on a leg by its own train the town it left ("" else); others' goods aboard, in kg, and their km. */
        String railFrom = "";
        double freight, freightKm;
        /** Your own craft (91): "raft" or "barge", the warehouse it came from, its river; a raft's timber; a barge's build week. */
        String craft = "", craftOf = "", craftRiver = "";
        Map<String, Integer> raftTimber = new LinkedHashMap<>();
        double craftBuilt;
        /** TODO 82: the vehicles with it, its km a day by them (0 = on foot). */
        List<String> vehicles = new ArrayList<>();
        double kmDay;
        /** TODO 65: the guns and the armour its people took along ({@link Kit}). */
        Kit.Held kit;
        /** The 187th: the venereal diseases its people caught in the towns, theirs until they are home ({@link Venereal#evening}). */
        Map<String, Map<String, int[]>> carried = new LinkedHashMap<>();
    }

    static final List<Route> routes = new ArrayList<>();
    static final List<Trip> trips = new ArrayList<>();
    static Path file;
    static int next = 1;

    // ------------------------------------------------------------------ state
    /** A9 (the 115th): the routes' orders (a count x f, a limit a unit / f), the trips' cargo and trade, the warehouses' goods into
     *  today's units ({@link Units}); the money paid stays. */
    static void migrateUnits(Map<String, Integer> was) {
        for (Route r : routes)
            for (Order o : r.orders) {
                double f = Units.factor(was, o.row());
                if (f == 1) continue;
                o.n = Units.scale(o.n, f);
                o.limit = Math.max(1, (int) Math.round(o.limit / f));
            }
        for (Trip t : trips) { Units.scaleInts(t.cargo, was); Units.scaleInts(t.sold, was); Units.scaleInts(t.bought, was); }
        for (Warehouses.Warehouse w : Warehouses.list) Units.scaleInts(w.goods, was);
    }

    static void load(Path dataFolder) {
        file = dataFolder.resolve("caravans.json");
        routes.clear();
        trips.clear();
        deals.clear();
        Warehouses.list.clear();
        next = 1;
        if (!Files.isRegularFile(file)) return;
        try {
            JsonObject o = JsonParser.parseString(Store.readText(file)).getAsJsonObject();
            Route[] r = new Gson().fromJson(o.get("routes"), Route[].class);
            if (r != null) routes.addAll(List.of(r));
            Trip[] t = new Gson().fromJson(o.get("trips"), Trip[].class);
            if (t != null) trips.addAll(List.of(t));
            if (o.has("next")) next = o.get("next").getAsInt();
            if (o.has("deals")) {
                Map<String, Deal> m = new Gson().fromJson(o.get("deals"), new com.google.gson.reflect.TypeToken<Map<String, Deal>>() {}.getType());
                if (m != null) deals.putAll(m);
            }
            if (o.has("warehouses")) {
                Warehouses.Warehouse[] w = new Gson().fromJson(o.get("warehouses"), Warehouses.Warehouse[].class);
                if (w != null) Warehouses.list.addAll(List.of(w));
            }
        } catch (Exception e) { /* a broken file: no routes */ }
    }

    static void save() {
        if (file == null) return;
        JsonObject o = new JsonObject();
        o.add("routes", new Gson().toJsonTree(routes));
        o.add("trips", new Gson().toJsonTree(trips));
        o.addProperty("next", next);
        o.add("deals", new Gson().toJsonTree(deals));
        o.add("warehouses", new Gson().toJsonTree(Warehouses.list));
        Store.save(file, o);
    }

    static Route route(String id) { for (Route r : routes) if (r.id.equals(id) || r.name.equalsIgnoreCase(id)) return r; return null; }

    static Trip tripOf(Route r) { for (Trip t : trips) if (t.route.equals(r.id)) return t; return null; }

    // ------------------------------------------------------------------ the plan
    static String create(FalloutakPlugin pl, String name, String group, List<String> stops, int people, int animals, int every) {
        if (Travel.map == null || Crews.home() == null) return "! no world map is loaded";
        if (name == null || name.isBlank() || route(name) != null) return "! a new route needs a name of its own";
        if (pl.roster.statblock(group) == null) return "! " + group + " has no statblock (the GM's /npc)";
        if (stops.isEmpty()) return "! at least one town";   // 36th: "More towns - this should not be limited. Best trade routes are circular"
        for (String s : stops) if (Travel.map.place(s) == null) return "! no such place: " + s;
        if (people < 1 || animals < 0 || every < 1) return "! at least one person, and every week or more";
        Route r = new Route();
        r.id = "route" + next++;
        r.name = name.trim();
        r.group = pl.roster.pop.group(group) != null ? pl.roster.pop.group(group).name : group;
        for (String s : stops) r.stops.add(Travel.map.place(s).name());
        r.people = people; r.animals = animals; r.every = every;
        routes.add(r);
        save();
        return "The route " + r.name + ": " + Crews.home().name() + " - " + String.join(" - ", r.stops) + " - home, " + people + " of " + r.group
                + (animals > 0 ? " and " + animals + " pack animals" : "") + ", every " + every + " week" + (every == 1 ? "" : "s") + " (" + Math.round(km(r)) + " km).";
    }

    static String order(Route r, String stop, String type, int tier, int rarity, boolean sell, int n, int limit) { return order(r, stop, type, tier, rarity, sell ? "sell" : "buy", n, limit); }

    /** An order: "sell", "buy", or at a warehouse's town "store" (what the caravan carries) or "take" (what it holds). */
    static String order(Route r, String stop, String type, int tier, int rarity, String way, int n, int limit) {
        if (!r.stops.contains(stop)) return "! " + stop + " is not on the route";
        boolean wh = "store".equals(way) || "take".equals(way);
        if (wh && Warehouses.at(stop) == null) return "! you have no warehouse at " + stop;
        if (wh) limit = Math.max(1, limit);
        if (Production.TYPES.get(type) == null) return "! no such type: " + type;
        if (tier < 1 || tier > 3 || rarity < 1 || rarity > 4 || n < 1 || limit < 1) return "! tier I-III, rarity 1-4, at least one, a price of 1 or more";
        Order o = new Order();
        o.stop = stop; o.type = type; o.tier = tier; o.rarity = rarity; o.sell = "sell".equals(way); o.n = n; o.limit = limit; o.act = wh ? way : "";
        r.orders.add(o);
        save();
        return "Order: " + o.text() + ".";
    }

    /** The whole way: home, the towns, home. */
    static double km(Route r) {
        List<WorldMap.Place> ps = new ArrayList<>();
        ps.add(base(r));
        for (String s : r.stops) ps.add(Travel.map.place(s));
        ps.add(base(r));
        double km = 0;
        for (int k = 1; k < ps.size(); k++) km += Travel.map.km(ps.get(k - 1).i() + 0.5, ps.get(k - 1).j() + 0.5, ps.get(k).i() + 0.5, ps.get(k).j() + 0.5);
        return km;
    }

    /** {@code each}: the goods one of them carries, kg (question 286, *"Yes, use their carry limit"*, and the 269th: his food, water, arms and own things come out of it): {@link Kit#room}. */
    static double capacity(double each, int people, int animals) { return people * each + animals * ANIMAL_KG; }

    /** The goods the group's people ({@code kit} what they hold) and the hired (plain humans) carry on their own backs, kg. */
    static double backs(String group, int people, int hired, Kit.Held kit) {
        return people * Kit.room(Menus.pl, group, kit, people) + (hired > 0 ? hired * Kit.room(Menus.pl, "", null, 1) : 0);
    }

    /** The same of a route as it would set out now, with the kit its caravans are to have ({@link Kit#room}); a leader's people are plain men. */
    static double backs(Route r) {
        double plain = Kit.room(Menus.pl, "", null, 1);
        return r.leader.isEmpty() ? r.people * Kit.room(Menus.pl, r.group, Kit.CARAVANS) + r.hands * plain : r.people * plain;
    }

    /** What the mean carrier has on him before any goods, kg ({@link Kit#own}). */
    static double own(String group, int people, int hired, Kit.Held kit) {
        if (people + hired <= 0) return 0;
        Character sb = Locals.statblock(Menus.pl, group), plain = Locals.statblock(Menus.pl, "");
        return (people * Kit.own(sb, Kit.arms(sb, kit, people)) + hired * Kit.own(plain, Kit.arms(plain, null, 1))) / (people + hired);
    }

    /** What a head has on his back now, kg: what the pack animals and the vehicles do not take. */
    static double pack(double goods, double others, int carriers) { return carriers <= 0 ? 0 : Math.max(0, goods - others) / carriers; }

    /** What the pack animals and the vehicles of a trip carry, kg. */
    static double others(Trip t) {
        double kg = t.animals * ANIMAL_KG;
        for (Production.Building b : vehicles(t)) if (b.condition > 0) kg += Vehicles.drive(b).load;
        return kg;
    }

    // ------------------------------------------------------------------ its vehicles (TODO 82, the 31st: *"using car allows you to take
    // more goods and move faster + run away from most raiders (unless they block the road) etc."*)
    /** The vehicles a trip has with it. */
    static List<Production.Building> vehicles(Trip t) { return Vehicles.byId(Menus.pl == null ? null : Menus.pl.production, t.vehicles); }

    /** The route's vehicles that are not broken. */
    static List<Production.Building> vehicles(Route r) {
        List<Production.Building> l = Vehicles.byId(Menus.pl == null ? null : Menus.pl.production, r.vehicles);
        l.removeIf(b -> b.condition <= 0);
        return l;
    }

    /** What people, pack animals and vehicles carry together. */
    static double capacity(Trip t) {
        return backs(t.group, t.members.size(), t.hired, t.kit) + others(t);
    }

    /** The km a day of so many people with these vehicles: all of them riding and no pack animals, the slowest one's ({@link Vehicles#ON_ROAD} of
     *  the way on roads); else the walkers'. */
    static double kmDay(List<Production.Building> vs, int people, int animals) { return kmDay(vs, people, animals, 0); }

    /** Who drives a route's vehicles: its group's hand. */
    static double driver(Route r) { return Menus.pl == null || Menus.pl.roster == null || r.vehicles == null || r.vehicles.isEmpty() ? 0 : Vehicles.steer(vehicles(r), Menus.pl.roster.statblock(r.group).skill("Pilot")); }

    static double kmDay(List<Production.Building> vs, int people, int animals, double pilot) {
        if (vs.isEmpty() || Vehicles.seats(vs) < people || animals > 0 && !rails(vs)) return DAY_KM;   // a train takes the animals aboard
        double v = Double.MAX_VALUE;
        boolean oxen = Menus.pl != null && Vehicles.oxen(Menus.pl.production);
        for (Production.Building b : vs) {
            Production.Drive d = Vehicles.drive(b);
            double k = Production.efficiency(b) * Vehicles.team(d, oxen) * Training.pace(Menus.pl == null ? null : Menus.pl.production, d) * Vehicles.shop(b.tuned).speed();
            double p = d.motor ? pilot : 0;   // the 201st
            v = Math.min(v, d.rail > 0 ? d.rail * k : k / (Vehicles.ON_ROAD / d.road / Driving.pace("road", p) + (1 - Vehicles.ON_ROAD) / d.open / Driving.pace("field", p)));
        }
        return Math.max(DAY_KM, v);
    }

    /** Do they all run on rails. */
    static boolean rails(List<Production.Building> vs) { return !vs.isEmpty() && vs.stream().allMatch(b -> Vehicles.drive(b).rail > 0); }

    /** Is the route's whole way, town to town and home, by open railway. */
    static boolean railRoute(Route r) {
        String at = base(r).name();
        List<String> l = new ArrayList<>(r.stops);
        l.add(at);
        for (String to : l) { if (Rails.way(at, to).isEmpty()) return false; at = to; }
        return true;
    }

    /** Is this leg wholly on the company's own line: its train carries anybody for a fare (`06d`). */
    static List<Rails.Section> company(String from, String to) {
        List<Rails.Section> w = from == null ? List.of() : Rails.way(from, to);
        return w.stream().allMatch(Rails.Section::company) ? w : List.of();
    }

    static boolean motor(List<Production.Building> vs) { return vs.stream().anyMatch(b -> Vehicles.drive(b).motor); }

    /** Its beasts for the fodder: the pack animals and the vehicles' horses. */
    static int beasts(Trip t) { int n = t.animals; for (Production.Building b : vehicles(t)) n += Vehicles.drive(b).draught; return n; }

    /** What a toll counts as animals: a cart one, a motor two [mine]. */
    static int tollBeasts(Trip t) { int n = t.animals; for (Production.Building b : vehicles(t)) n += Vehicles.drive(b).motor ? 2 : 1; return n; }

    /** The route's vehicles that can go now, booked for the trip, their fuel for the whole way out of the store; {@code said} gets why one stays. */
    static void board(FalloutakPlugin pl, Route r, Trip t, List<String> said) {
        double km = km(r);
        Character sb = pl.roster.statblock(r.group);
        boolean byRail = r.vehicles.stream().map(pl.production::building).anyMatch(b -> Vehicles.is(b) && Vehicles.drive(b).rail > 0) && railRoute(r);
        for (Production.Building b : Vehicles.byId(pl.production, r.vehicles)) {
            Production.Drive d = Vehicles.drive(b);
            if (d.rail > 0 != byRail) { said.add(b.name + (byRail ? " stays: the others go by rail" : " stays: no mended railway all the way")); continue; }
            String no = Vehicles.book(pl.production, pl.base, b, sb, km, Vehicles.TRIP + r.id);
            if (no != null) { said.add(b.name + " stays: it " + no); continue; }
            t.vehicles.add(b.id);
        }
    }

    /** Its vehicles leave it: home, or lost with it on the road. */
    static void unboard(Trip t, boolean lost) {
        if (t.vehicles == null || t.vehicles.isEmpty()) return;
        for (Production.Building b : vehicles(t)) {
            if (lost) Menus.pl.production.buildings.remove(b);
            b.with = "";
        }
        t.vehicles.clear();
        Menus.pl.production.save();
    }

    /** Does a riding caravan leave them behind ({@link #outruns(List, boolean, WorldMap.Encounter, Random, double)}). */
    static boolean outruns(Trip t, WorldMap.Encounter e, Random rnd) { return outruns(vehicles(t), t.kmDay > DAY_KM, e, rnd, t.pilot); }

    /** A motor always leaves beasts behind, people unless they stand across the road and its driver finds no way round ({@link Driving#roadblock}); riders people on foot half the time
     *  ({@link Vehicles#OUTRIDE}), no beast: it runs as fast. */
    static boolean outruns(List<Production.Building> vs, boolean rides, WorldMap.Encounter e, Random rnd, double pilot) {
        if (!rides) return false;
        if (motor(vs)) return !e.kind().people() || rnd.nextDouble() >= Driving.roadblock(pilot);
        return e.kind().people() && rnd.nextDouble() < Vehicles.OUTRIDE;
    }

    static double kg(Map<String, Integer> cargo) {
        double kg = 0;
        for (var e : cargo.entrySet()) { String[] k = e.getKey().split("\\|"); kg += Items.unitKg(k[0], Integer.parseInt(k[1])) * e.getValue(); }
        return kg;
    }

    // ------------------------------------------------------------------ the prices at a town
    /** A town's traders' Economy: a hub's, else a base's (the barter's {@link Barter#hubs}). */
    static int economyAt(String town) { return Barter.hubs().getOrDefault(town, Talks.TRADERS); }

    /** A unit's price at a town for the caravan: buying (they ask) or selling (they pay), with the deal's own move so far. */
    static int unit(Barter b, String town, String type, int tier, int rarity, boolean buying, double econ, double moved) {
        return unit(b, town, type, tier, rarity, buying, econ, moved, economyAt(town));
    }

    static int unit(Barter b, String town, String type, int tier, int rarity, boolean buying, double econ, double moved, int theirs) {
        return unit(b, town, type, tier, rarity, buying, econ, moved, theirs, -Talks.INITIATOR);
    }

    /** {@code start}: −{@value Talks#INITIATOR} the caravan starts the trade, 0 the deal's prepared prices, +{@value Talks#INITIATOR} a stall. */
    static int unit(Barter b, String town, String type, int tier, int rarity, boolean buying, double econ, double moved, int theirs, double start) {
        double u = exact(b, town, type, tier, rarity, buying, econ, moved, theirs, start);
        return buying ? (int) Math.ceil(u - 1e-9) : (int) Math.floor(u + 1e-9);
    }

    /** A unit's price unrounded: an order's sum is rounded once (31st's sim: a worth-10 unit's tax rounded up was 20 %, not 10). */
    static double exact(Barter b, String town, String type, int tier, int rarity, boolean buying, double econ, double moved, int theirs, double start) {
        Map<String, Double> land = Barter.landOf(town);   // cached a map
        String kind = Barter.kindOf(type, tier, rarity);
        double dev = b.devWith(town, kind, moved);   // 35th: a sale fills the town's want before its price moves
        double p = Math.max(-1.5, Math.min(1.5, Barter.plenty(kind, land) + dev + Barter.season(kind, Travel.season)));
        double d = econ - theirs + start;
        int v = Talks.value(type, tier, rarity);
        return buying ? v * Talks.buyFactor(d + Barter.PLENTY * Barter.asking(Talks.oligopoly(type, tier, rarity), p)) : v * Talks.sellFactor(d - Barter.PLENTY * p);
    }

    // ------------------------------------------------------------------ the time
    /** The GM's Pass time: the routes due set out, the caravans walk, trade and come home. Returns what the GM is told. */
    static List<String> advance(FalloutakPlugin pl, double hours, Random rnd) {
        List<String> out = new ArrayList<>();
        if (Travel.map == null || hours <= 0) return out;
        out.addAll(Tribute.tick(pl));   // 34th: the protected towns' weeks
        out.addAll(Warehouses.tick(pl, hours));   // 37th: the warehouses' rent and shops
        for (Route r : routes) {
            if (tripOf(r) != null) continue;
            r.since += hours;
            if (r.active && r.since >= r.every * WEEK_H) out.add(setOut(pl, r));
        }
        for (Trip t : new ArrayList<>(trips)) {
            double h = 0;
            while (h < hours - 1e-9 && trips.contains(t)) {
                t.epoch = Weather.on() ? Calendar.date((long) Math.floor((pl.roster.pop.worldHours - hours + h) / 24)).toEpochDay() : 0;   // TODO 75: its hour's own day
                double used = step(pl, t, Math.min(1, hours - h), rnd, out);
                h += used;
                if (used <= 1e-12) break;
            }
        }
        save();
        return out;
    }

    /** A route sets out: its people, its goods to sell from the base's store (as much as they carry), its purse. */
    static String setOut(FalloutakPlugin pl, Route r) {
        Trip t = new Trip();
        boolean his = !r.leader.isEmpty();
        if (his) {
            Deal d = deals.get(r.leader);
            if (d == null || !d.kind.equals("leader")) { r.active = false; return r.name + ": no deal with the leader of " + r.leader + ", so his people do not go (paused)"; }
            t.hired = r.people;
            t.leader = r.leader;
        } else {
            List<String> free = Crews.idleIds(pl.roster.pop, r.group, pl.takenWorkers());   // TODO 65: rows and heads
            if (free.size() < r.people) { r.since = r.every * WEEK_H - 24; return r.name + ": " + r.group + " has " + free.size() + " idle of " + r.people + " needed: a day's wait"; }
            for (int k = 0; k < r.people; k++) { Population.Person p = pl.roster.pop.person(free.get(k)); if (p != null) p.activity = ACTIVITY; t.members.add(free.get(k)); }
            t.kit = Kit.draw(pl.base, Kit.order(pl.roster.pop.group(r.group), Kit.CARAVANS), r.people);
        }
        t.route = r.id;
        t.group = r.group;
        t.animals = r.animals;
        t.purse = t.startPurse = r.purse;
        r.purse = 0;
        int days = days(r), hands = his ? 0 : r.hands, soldiers = r.escort.isEmpty() ? 0 : r.soldiers;
        while (hands > 0 && t.purse < wages(r, hands, 0, days)) hands--;
        while (soldiers > 0 && t.purse < wages(r, hands, soldiers, days)) soldiers--;
        t.hired += hands;
        t.soldiers = soldiers;
        t.escort = soldiers > 0 ? r.escort : "";
        t.wages = wages(r, hands, soldiers, days);
        t.purse -= t.wages;
        String crew = (hands > 0 ? ", " + hands + " hired hands" : "") + (soldiers > 0 ? ", " + soldiers + " of " + escortName(r.escort) : "")
                + (his ? ", the leader of " + r.leader + "'s " + r.people + " people" : "") + (t.wages > 0 ? " (wages " + Barter.money(t.wages) + ")" : "")
                + (hands < (his ? 0 : r.hands) || soldiers < (r.escort.isEmpty() ? 0 : r.soldiers) ? "; the purse paid no more" : "");
        List<String> stays = new ArrayList<>();
        if (r.vehicles != null && base(r) == Crews.home()) board(pl, r, t, stays);   // TODO 82
        t.pilot = Vehicles.steer(vehicles(t), pl.roster.statblock(r.group).skill("Pilot"));   // the 201st: its driver, or (the 222nd) its autopilot
        t.kmDay = kmDay(vehicles(t), carriers(t) + t.soldiers, t.animals, t.pilot);
        for (Production.Building b : vehicles(t)) crew += ", " + b.name;
        if (!stays.isEmpty()) crew += " (" + String.join("; ", stays) + ")";
        double room = capacity(t);
        Warehouses.Warehouse from = base(r) == Crews.home() ? null : Warehouses.at(r.from);
        for (Order o : r.orders) {
            if (!o.sell && !"store".equals(o.act)) continue;
            int want = o.n - t.cargo.getOrDefault(o.row(), 0);
            if (from != null) { Warehouses.take(from, t.cargo, o.row(), want, room); continue; }   // 37th: from its warehouse's goods
            int can = (int) Math.floor((room - kg(t.cargo)) / Math.max(0.01, Items.unitKg(o.type, o.tier)));
            int n = Math.min(Math.min(want, can), pl.base.count(o.type, o.tier, o.rarity));
            if (n > 0 && pl.base.takeUnits(o.type, o.tier, o.rarity, n) > 0) t.cargo.merge(o.row(), n, Integer::sum);
        }
        t.startWorth = t.purse + worth(t.cargo);
        t.path.addAll(r.stops);
        WorldMap.Place h = base(r);
        t.path.add(h.name());
        startLeg(t, h.i() + 0.5, h.j() + 0.5, h.name());
        r.since = 0;
        trips.add(t);
        pl.roster.save();
        tellGm("caravans: " + r.name + " sets out (" + t.members.size() + " of " + r.group + crew + ", " + Math.round(kg(t.cargo)) + " kg of goods, " + Barter.money(t.purse) + ")");
        return r.name + " sets out for " + t.path.get(0) + " with " + Math.round(kg(t.cargo)) + " kg of goods and " + Barter.money(t.purse) + crew + ".";
    }

    /** The trip's days: on the road (its whole way at {@value #DAY_KM} km a day, a river's legs by water) and at its stalls. */
    static int days(Route r) {
        List<WorldMap.Place> ps = new ArrayList<>();
        ps.add(base(r));
        for (String s : r.stops) ps.add(Travel.map.place(s));
        ps.add(base(r));
        double d = 0, v = kmDay(vehicles(r), r.people + r.hands + (r.escort.isEmpty() ? 0 : r.soldiers), r.animals, driver(r));   // TODO 82
        boolean rides = v > DAY_KM;
        double wet = rides || !Weather.on() ? 1 : Weather.roadLonger(Weather.today());   // TODO 75
        for (int k = 1; k < ps.size(); k++) {
            double fi = ps.get(k - 1).i() + 0.5, fj = ps.get(k - 1).j() + 0.5, ti = ps.get(k).i() + 0.5, tj = ps.get(k).j() + 0.5;
            boolean water = river(ps.get(k - 1).name(), ps.get(k).name()) != null;
            if (rides) water = false;
            double railKm = rails(vehicles(r)) ? Rails.km(Rails.way(ps.get(k - 1).name(), ps.get(k).name())) : 0;   // TODO 82
            if (railKm > 0) { d += railKm / v; continue; }
            d += (Travel.map.km(fi, fj, ti, tj) / (water ? legKmDay(ps.get(k - 1).name(), ps.get(k).name()) : v) + (water ? 0 : hot(fi, fj, ti, tj)[1] / 24 * DAY_KM / v)) * (water ? 1 : wet);
        }
        return Math.max(1, (int) Math.ceil(d - 1e-9)) + stallDays(r);
    }

    static int stallDays(Route r) {
        int n = 0;
        if (r.stalls != null) for (String s : r.stops) n += r.stalls.getOrDefault(s, 0);
        return n;
    }

    /** A stall at a stop: its days (0 none). */
    static String stall(Route r, String stop, int days) {
        if (!r.stops.contains(stop)) return "! " + stop + " is not on the route";
        if (r.stalls == null) r.stalls = new LinkedHashMap<>();
        int d = Math.max(0, Math.min(MAX_STALL, days));
        if (d == 0) r.stalls.remove(stop); else r.stalls.put(stop, d);
        save();
        return d == 0 ? "No stall at " + stop + "." : "A stall at " + stop + " for " + d + " day" + (d == 1 ? "" : "s") + ": the customers come to you (they pay for "
                + "starting the trade), at most " + Math.round(100 * STALL_DAY) + " % of the town's market of a kind a day.";
    }

    static int wages(int hands, int soldiers, int days) { return days * (HAND_DAY * hands + ESCORT_DAY * soldiers); }

    /** 50th: a hired hand's pay a day in this town (the caravan feeds him): its premium of its keep; an escort's soldier its whole keep. */
    static int handDay(String town) { return town == null ? HAND_DAY : (int) Math.round(Talks.premium(town) * Talks.keepDay(town)); }
    static int escortDay(String town) { return town == null ? ESCORT_DAY : Talks.keepDay(town); }

    /**
     * AN ESCORT'S WAGE (TODO 121 (b), the 32nd: *"This should be dynamic, every escort may ask different wage based on his skills, equipment, how the mercenery market is saturated, how well the trder negotiates (Economy) etc.
     * Basically, they should never work for less than food, water and other resources they consume during the time"*) [the numbers mine, EXAMPLE], a soldier a day beside the food the caravan gives him: the town's keep × his worth in a
     * fight ({@link #soldier}: skill and kit in one, a common raider's 1) × the market ({@link #demand}) × the haggle of who agreed it against a trader's Economy, half to double; never less than the rounds and the wear, a quarter of
     * the keep.
     */
    static int escortDay(Route r) {
        double keep = escortDay(r.from), least = WEAR * keep;
        return (int) Math.round(Math.max(least, keep * kept(soldier(r.escort)) * demand(r) * haggle(r)));
    }

    /** A soldier's worth in keeps: a common raider's one, the better the dearer, though twice as good is not twice as dear. */
    static double kept(double soldier) { return 0.5 + 0.5 * Math.pow(soldier, 0.7); }

    /** What is left of a keep that nobody goes under; the seasons' call for guards (most caravans go in autumn: the 36th); the share of a power's fighters who hire out. */
    static final double WEAR = 0.25, FOR_HIRE = 0.05;
    static final double[] SEASON_CALL = {0.8, 1, 1, 1.25};

    /** One soldier of that power against a common raider, by what he does in a fight (the kill XP's harm: his skill, his weapons and his armour). */
    static double soldier(String power) {
        Arena.Foe f = Arena.foe(power), raider = Arena.FOES.get("raider");
        if (f == null || raider == null) return 1;
        return SOLDIERS.computeIfAbsent(power + f.weapons(), k -> { double a = 0, b = 0; for (int i = 0; i < 5; i++) { a += Arena.target(f, f.name(), new Random(i)).xp; b += Arena.target(raider, raider.name(), new Random(i)).xp; } return b <= 0 ? 1 : a / b; });
    }
    private static final Map<String, Double> SOLDIERS = new java.util.HashMap<>();

    /** The market for guards: the season's call, and the dearer the more of that power's few for hire you have out already (up to double). */
    static double demand(Route r) {
        double fighters = 0;
        if (Travel.map != null) for (WorldMap.Src s : Travel.map.bases) if (!s.lair && !s.cleared && samePower(s.type + ":" + s.group, r.escort)) fighters += s.fighters;
        int out = 0;
        for (Trip t : trips) if (!t.escort.isEmpty() && samePower(t.escort, r.escort) && !t.route.equals(r.id)) out += t.soldiers;
        return SEASON_CALL[Math.floorMod(Travel.season, 4)] * (1 + Math.min(1, (out + r.soldiers) / Math.max(20, FOR_HIRE * fighters)));
    }

    static double haggle(Route r) { return r.bargain < 0 ? 1 : Math.max(0.5, Math.min(2, Talks.buyFactor(r.bargain - Talks.TRADERS))); }

    /** 50th: the hired hands' and the escort's wages of a trip of this route, by the food of the town where it sets out (famine, plenty: {@link Talks#wageDay(String)}). */
    static int wages(Route r, int hands, int soldiers, int days) { return days * (handDay(r.from) * hands + (soldiers > 0 ? escortDay(r) * soldiers : 0)); }

    /** The goods' worth (the store's rows). */
    static int worth(Map<String, Integer> cargo) {
        double w = 0;   // A9: exact, rounded once
        for (var e : cargo.entrySet()) { String[] r = e.getKey().split("\\|"); w += Talks.valueD(r[0], Integer.parseInt(r[1]), Integer.parseInt(r[2])) * Math.max(0, e.getValue()); }
        return (int) Math.round(w);
    }

    static String escortName(String key) {
        WorldMap.Kind k = Travel.map == null ? null : Travel.map.kinds.get(key);
        return k == null ? key : k.name();
    }

    /** One power's: a big faction's army and patrols are one; any other patrol only itself. */
    static boolean samePower(String a, String b) {
        String fa = Arena.faction(a), fb = Arena.faction(b);
        return fa != null ? fa.equals(fb) : a.equals(b);
    }

    /** An escort's strength: as many of that power's soldiers (its kind's statblock, as the battle map makes it). */
    static double escortHarm(Trip t, Random rnd) {
        if (t.soldiers <= 0 || t.escort.isEmpty()) return 0;
        Arena.Foe f = Arena.foe(t.escort);
        return f == null ? 0 : t.soldiers * Arena.target(f, f.name(), rnd).xp / Rules.KILL_XP;
    }

    /** A leg from {@code from} (a town, or null from the open road): on foot, or by water when both ends lie on one river (35th). */
    private static void startLeg(Trip t, double fi, double fj, String from) {
        WorldMap.Place to = Travel.map.place(t.path.get(t.leg));
        t.fi = fi; t.fj = fj; t.ti = to.i() + 0.5; t.tj = to.j() + 0.5;
        double km = Travel.map.km(t.fi, t.fj, t.ti, t.tj);
        t.legHours = (Crews.walkHours(km) + hot(t.fi, t.fj, t.ti, t.tj)[1]) * DAY_KM / Math.max(DAY_KM, t.kmDay);   // 77th: round the hot patches; TODO 82: faster by car
        t.walked = 0;
        t.boat = false;
        t.railFrom = "";
        if (rails(vehicles(t))) {   // TODO 82: by their own train
            double by = Rails.km(Rails.way(from == null ? "" : from, to.name()));
            if (by <= 0) return;
            int meets = Rails.meets(t, from, to.name());
            t.railFrom = from;
            t.legHours = 24 * by / t.kmDay + meets * Rails.PASS_H;
            if (meets > 0) t.log.add("waited at a station for " + (meets == 1 ? "a train" : meets + " trains") + " of yours to pass");
            t.freight = Rails.load(from, to.name(), Math.max(0, capacity(t) - kg(t.cargo)));
            t.freightKm = by;
            if (t.freight > 0) t.log.add("took " + Txt.f(Math.round(t.freight / 100) / 10.0) + " t of others' goods aboard at " + from);
            return;
        }
        List<Rails.Section> line = company(from, to.name());
        if (!line.isEmpty() && t.kmDay <= Rails.COMPANY_KM) {   // the Narrow-Gauge's train, its guards aboard
            double kgs = kg(t.cargo) + PERSON_LOAD * (carriers(t) + t.soldiers) + ANIMAL_LOAD * t.animals + CART_LOAD * vehicles(t).size(), by = Rails.km(line);
            int fare = Rails.fare(kgs, by);
            if (fare <= t.purse) {
                t.purse -= fare;
                t.fares += fare;
                t.boat = true;
                t.legHours = 24 * by / Rails.COMPANY_KM;
                t.log.add("by the Narrow-Gauge's train from " + from + " to " + to.name() + ", " + Barter.money(fare));
                return;
            }
        }
        String rv = river(from, to.name());
        if (rv == null || t.kmDay > DAY_KM && motor(vehicles(t))) return;   // a motor caravan keeps to the road
        double kmDay = legKmDay(from, to.name()), days = km / kmDay;
        if (t.craft == null) t.craft = "";
        if (kmDay == DOWN_KM) Warehouses.board(t, from, rv);   // 91: your barge or raft at a warehouse here
        boolean own = !t.craft.isEmpty();
        double load = kg(t.cargo) + PERSON_LOAD * (carriers(t) + t.soldiers) + ANIMAL_LOAD * t.animals + CART_LOAD * vehicles(t).size();
        double carries = !own ? 0 : t.craft.equals("barge") ? Warehouses.BARGE_LOAD : Warehouses.RAFT_LOAD;
        int crew = !own ? 0 : t.craft.equals("barge") ? Warehouses.BARGE_CREW : Warehouses.RAFT_CREW;
        int n = own ? (int) Math.ceil(Math.max(0, load - carries) / BARGE_KG - 1e-9) : barges(t), boatmen = Math.max(0, crew - carriers(t) - t.soldiers);
        int fare = (int) Math.ceil(n * BARGE_DAY * days + boatmen * Talks.wageDay(from) * Math.ceil(days - 1e-9) - 1e-9);   // 50th: the town's
        if (fare > t.purse) {
            t.log.add("no money for the barges at " + from + ": they walk along " + rv + (own ? ", your " + t.craft + " left moored there" : ""));
            if (own) { Warehouses.Warehouse w = Warehouses.at(from); if (w != null) { if (t.craft.equals("barge")) w.barges.add(t.craftBuilt); else w.rafts.add(t.raftTimber); } t.craft = ""; }
            return;
        }
        t.purse -= fare;
        t.fares += fare;
        t.boat = true;
        t.legHours = 24 * days;
        t.log.add("by water " + (kmDay == DOWN_KM ? "down " : "up ") + rv + " from " + from + " to " + to.name() + ": " + (own ? "your " + t.craft + (n > 0 ? " and " : "") : "")
                + (n > 0 || !own ? n + " barge" + (n == 1 ? "" : "s") : "") + (boatmen > 0 ? ", " + boatmen + " boatmen hired" : "") + (own && kmDay != DOWN_KM ? ", towed by your animals" : "")
                + ", " + Barter.money(fare) + String.format(Locale.ROOT, ", %.1f days", days));
    }

    /** Sells units of a row at a town's market for whatever it pays (a raft's timber, a barge's firewood), the tax and the passes' share off; the money. */
    static int dump(Barter b, Trip t, String town, String row, int n, double econ, double start, double rate) {
        String[] k = row.split("\\|");
        int tier = Integer.parseInt(k[1]), rar = Integer.parseInt(k[2]), v = Talks.value(k[0], tier, rar);
        String kind = Barter.kindOf(k[0], tier, rar);
        double share = passShare(route(t.route)), got = 0, tax = 0, cut = 0;
        for (int i = 0; i < n; i++) {
            double u = exact(b, town, k[0], tier, rar, false, econ, v / Barter.size(town, kind), economyAt(town), start);
            b.move(town, kind, v);
            got += u * (1 - rate - share); tax += u * rate; cut += u * share;
        }
        int g = (int) Math.floor(got + 1e-9);
        t.purse += g; t.income += g; t.taxes += (int) Math.round(tax); t.tolls += (int) Math.round(cut);
        return g;
    }

    /** Up to {@code dt} hours of the walk; a town reached trades, home ends the trip. */
    private static double step(FalloutakPlugin pl, Trip t, double dt, Random rnd, List<String> out) {
        if (t.stay > 1e-9) {   // at a town's stall: no road's danger; a new day's customers each 24 hours
            double d = Math.min(dt, t.stay), before = t.stay;
            t.stay -= d;
            t.clock += d;
            keep(pl, t);
            if (!trips.contains(t)) return Math.max(d, 1e-6);   // TODO 241: starved
            if (t.stay > 1e-9 && Math.floor((before - 1e-9) / 24) != Math.floor((t.stay - 1e-9) / 24)) { t.log.add(trade(pl, t, t.path.get(t.leg), rnd, true)); pl.townEvening(t, t.path.get(t.leg)); }
            if (t.stay <= 1e-9) { t.stay = 0; t.leg++; startLeg(t, t.ti, t.tj, t.path.get(t.leg - 1)); }
            return Math.max(d, 1e-6);
        }
        double pace = pace(pl, t), d = Math.min(dt, pace <= 0 ? dt : Math.max(0, t.legHours - t.walked) / pace);
        if (pace <= 0 && t.covered != t.epoch) { t.covered = t.epoch; t.log.add("under cover from the black rain"); }
        t.walked += d * pace;
        t.clock += d;
        keep(pl, t);
        if (!trips.contains(t)) return Math.max(d, 1e-6);
        if (d > 0) danger(pl, t, d, rnd);
        if (d > 0) for (Production.Building b : vehicles(t)) {   // TODO 82: its wear and its tank, 8 hours of the 24 on the road
            Production.Drive dr = Vehicles.drive(b);
            b.ranHours += d / 3;
            if (dr.motor && t.legHours > 0) b.fuel = Math.max(0, b.fuel - Travel.map.km(t.fi, t.fj, t.ti, t.tj) * d / t.legHours * Vehicles.per100(b, t.pilot) / 100);
        }
        if (!trips.contains(t)) return d;
        if (t.walked >= t.legHours - 1e-9) {
            String at = t.path.get(t.leg);
            if (t.freight > 0) {   // TODO 82: the fare for what others sent
                int pay = Rails.fare(t.freight, t.freightKm);
                t.purse += pay;
                t.income += pay;
                t.log.add("brought " + Txt.f(Math.round(t.freight / 100) / 10.0) + " t of others' goods from " + t.railFrom + " to " + at + ": " + Barter.money(pay));
                t.freight = 0;
            }
            if (t.leg == t.path.size() - 1) { out.add(home(pl, t)); return Math.max(d, 1e-6); }
            Route rt = route(t.route);
            int sd = rt == null || rt.stalls == null ? 0 : rt.stalls.getOrDefault(at, 0);
            t.log.add(trade(pl, t, at, rnd, sd > 0));
            pl.townEvening(t, at);
            if (sd > 0) { t.stay = sd * 24.0; return Math.max(d, 1e-6); }
            t.leg++;
            startLeg(t, t.ti, t.tj, at);
        }
        return Math.max(d, 1e-6);
    }

    /**
     * TODO 75, the weather on its road as on the party's ({@link Travel#WET_MARCH}): rain and snow take a quarter of its way, while the black rain falls the living
     * wait in cover; not on the water, by rail or in cars.
     */
    static double pace(FalloutakPlugin pl, Trip t) {
        if (t.boat || t.kmDay > DAY_KM || !Weather.on() && !Travel.weatherSet) return 1;
        int[] c = at(t);
        String sky = Travel.weatherSet ? Travel.weather : Weather.kind(t.epoch, Weather.offset(Travel.map, c[0] + 0.5, c[1] + 0.5));
        if (sky.equals("clear") || sky.equals("fog")) return 1;
        if (sky.equals("black rain") && (t.hired > 0 || t.soldiers > 0 || t.members.stream().anyMatch(n -> !ghoul(pl.roster.pop.person(n))))) return 0;
        return Travel.WET_MARCH;
    }

    /** The days' keep due by the trip's clock, each bought where the caravan is (35th). */
    static void keep(FalloutakPlugin pl, Trip t) {
        while ((t.fed + 1) * 24.0 <= t.clock + 1e-9 && trips.contains(t)) { t.fed++; keepDay(pl, t); }
    }

    /** The town nearest a point (its community's market feeds a caravan passing), else null. */
    static WorldMap.Place nearestTown(double i, double j) {
        WorldMap.Place best = null;
        double bd = Double.MAX_VALUE;
        for (WorldMap.Place q : Travel.map.places)
            if (q.kind().equals("town")) { double d = Travel.map.km(i, j, q.i() + 0.5, q.j() + 0.5); if (d < bd) { bd = d; best = q; } }
        return best;
    }

    /** A day's keep: Food III for the living, Food I for a ghoul (and Water III where the land lacks water) bought from the community
     *  passed, hay in winter and spring. */
    static void keepDay(FalloutakPlugin pl, Trip t) {
        double[] need = need(pl, t);   // {clean portions, a ghoul's portions, litres}
        if (need[0] + need[1] + need[2] <= 0 && beasts(t) <= 0) return;
        int[] c = at(t);
        WorldMap.Place q = nearestTown(c[0] + 0.5, c[1] + 0.5);
        Barter b = pl.barter;
        Character sb = pl.roster.statblock(t.group);
        double econ = !t.leader.isEmpty() ? Talks.TRADERS : sb == null ? 0 : sb.skill("Economy");
        Deal deal = q == null ? null : deals.get(q.name());
        boolean agreed = deal != null && deal.kind.equals("leader"), direct = deal != null && deal.kind.equals("direct");
        if (agreed && t.leader.isEmpty()) econ = Math.max(econ, deal.economy);
        Map<String, Double> land = q == null ? null : Barter.landOf(q.name());
        boolean farms = (agreed || direct) && land != null && Barter.produced(land).contains("Food");   // 37th: from its producers at their price
        double start = agreed ? 0 : -Talks.INITIATOR, cost = 0;
        double ghouls = need[0] + need[1] <= 0 ? 0 : need[1] / (need[0] + need[1]);
        int clean = (int) Math.ceil(need[0] + t.owed * (1 - ghouls) - 1e-9), low = (int) Math.ceil(need[1] + t.owed * ghouls - 1e-9);
        String stage0 = stage(pl, t);
        clean -= eat(t, clean, 3, 4);   // what they carry first: clean food for the living
        low -= eat(t, low, 1, 2);       // a ghoul eats the hot food
        low -= eat(t, low, 3, 4);
        boolean cleanWater = land == null || land.getOrDefault("clean", 1.0) >= CLEAN_WATER;
        int water = cleanWater && (q == null || Barter.lack(q.name(), "Water") <= 0) ? 0 : (int) Math.ceil(need[2] - 1e-9);
        int[] got = new int[3];
        Object[][] buy = {{"Food", 3, clean, 0}, {"Food", 1, low, 1}, {"Water", 3, water, 2}};
        for (Object[] w : buy) {
            String kind = (String) w[0];
            int tier = (int) w[1], n = (int) w[2], v = Talks.value(kind, tier, 1);
            boolean prod = kind.equals("Food") && farms;
            for (int k = 0; k < n; k++) {
                double moved = q == null ? 0 : -v / Barter.size(q.name(), kind);
                double u = q == null ? v : prod ? exact(b, q.name(), kind, tier, 1, true, econ, moved, Barter.PRODUCER_ECONOMY, 0)
                        : exact(b, q.name(), kind, tier, 1, true, econ, moved, economyAt(q.name()), start);
                if (Math.ceil(cost + u - 1e-9) > t.purse) break;
                cost += u;
                got[(int) w[3]]++;
                if (q != null) b.move(q.name(), kind, -v);
            }
        }
        if (Travel.season == 0 || Travel.season == 1) cost += Math.min(Math.max(0, t.purse - Math.ceil(cost - 1e-9)), FODDER * (double) beasts(t));
        int paid = (int) Math.ceil(cost - 1e-9);
        t.purse -= paid;
        t.keep += paid;
        int lack = clean - got[0] + low - got[1];
        int hot = eat(t, lack, 1, 2);   // short of money: the hot food they carry rather than starve
        lack -= hot;
        t.hot += hot;
        if (lack > 0) {
            if (t.hungry == 0) t.log.add("short of money for the keep: they go hungry (" + lack + " portions short a day)");
            t.hungry += Math.max(0, lack - (int) Math.floor(t.owed));
        }
        t.owed = Math.max(0, lack);
        String stage = stage(pl, t);
        if (stage != null && !stage.equals(stage0)) t.log.add(stage);
        if (foodShare(pl, t) <= 1e-9) starved(pl, t);
    }

    /** What is left of its people's Food bar, one for them all: the group's statblock's ({@link Rules#max}), less the portions they lack (TODO 241, the 217th: going short is the survival system's). */
    static double foodShare(FalloutakPlugin pl, Trip t) {
        Character sb = pl == null || pl.roster == null || t.owed <= 0 ? null : pl.roster.statblock(t.group);
        if (sb == null) return 1;
        int eaters = Math.max(1, t.members.size() + t.hired + t.soldiers);
        return Math.max(0, 1 - t.owed * Meals.PORTION * (1 + Math.max(0, sb.skill("Survival")) / 100) / (eaters * sb.max(Rules.Stat.FOOD)));
    }

    static String stage(FalloutakPlugin pl, Trip t) { return Rules.stage(Rules.Stat.FOOD, foodShare(pl, t), 1); }

    /** The group's statblock as hungry as they are, for as long as {@code f} asks. */
    private static double hungryAs(FalloutakPlugin pl, Trip t, Character sb, java.util.function.ToDoubleFunction<Character> f) {
        double share = foodShare(pl, t);
        if (sb == null || share >= 1) return f.applyAsDouble(sb);
        Double was = sb.survival.get(Rules.Stat.FOOD);
        sb.survival.put(Rules.Stat.FOOD, Math.min(sb.survival.getOrDefault(Rules.Stat.FOOD, sb.max(Rules.Stat.FOOD)), share * sb.max(Rules.Stat.FOOD)));
        try { return f.applyAsDouble(sb); } finally { if (was == null) sb.survival.remove(Rules.Stat.FOOD); else sb.survival.put(Rules.Stat.FOOD, was); }
    }

    /** Food 0: nobody comes back (04 §1). */
    private static void starved(FalloutakPlugin pl, Trip t) {
        List<String> heads = new ArrayList<>();
        for (String name : t.members) { Population.Person p = pl.roster.pop.person(name); if (p != null) pl.roster.pop.people.remove(p); else if (Population.isHead(name)) heads.add(name); Society.death(pl.roster.pop, t.group, pl.roster.pop.worldHours); }
        t.members.clear();
        t.hired = t.soldiers = 0;
        pl.removeHeads(heads);
        pl.roster.save();
        trips.remove(t);
        unboard(t, true);
        Route rt = route(t.route);
        if (rt != null) rt.ledger.add(0, "starved on the road: none came back");
        tellGm("caravans: " + t.group + "'s caravan starved on the road: none came back");
    }

    /** Portions of Food of tiers lo..hi eaten from the cargo, at most {@code n}: the lowest tier of the range first. */
    static int eat(Trip t, int n, int lo, int hi) {
        int ate = 0;
        for (int tier = lo; tier <= hi && ate < n; tier++)
            for (var e : t.cargo.entrySet()) {
                if (ate >= n) break;
                if (!e.getKey().startsWith("Food|" + tier + "|")) continue;
                int k = Math.min(n - ate, Math.max(0, e.getValue()));
                e.setValue(e.getValue() - k);
                ate += k;
            }
        return ate;
    }

    /**
     * A day's need of the caravan (37th): each of its people by his body's template (a body running on power eats nothing; the template's
     * food and water factors; the group's Survival makes a portion go further, as in the base), {@link #keepFood} portions by the load and
     * {@value #KEEP_WATER} l a head; the living eat clean food (Food III), a ghoul the hot (Food I); the hired as the group's humans; the
     * escort's soldiers unless they are machines. {clean portions, a ghoul's portions, litres}.
     */
    static double[] need(FalloutakPlugin pl, Trip t) {
        Character sb = pl.roster.statblock(t.group);
        double gain = 1 + Math.max(0, sb == null ? 0 : sb.skill("Survival")) / 100, clean = 0, low = 0, water = 0;
        double eats = t.boat || t.stay > 0 || t.kmDay > DAY_KM ? KEEP_FOOD : keepFood(own(t.group, t.members.size(), t.hired, t.kit) + pack(kg(t.cargo), others(t), carriers(t)));
        for (String name : t.members) {
            Population.Person p = pl.roster.pop.person(name);
            Data.Template tp = Data.TEMPLATES.getOrDefault(p == null ? (sb == null ? "Human" : sb.tpl().name()) : p.species, Data.TEMPLATES.get("Human"));   // a head: his group's
            if (tp != null && "power".equals(tp.needs())) continue;
            double f = (tp == null ? 1 : tp.foodFactor()) / gain, w = (tp == null ? 1 : tp.waterFactor()) / gain;
            if (ghoul(p)) low += eats * f; else { clean += eats * f; water += KEEP_WATER * w; }
        }
        clean += t.hired * eats / gain;
        water += t.hired * KEEP_WATER / gain;
        Arena.Foe f = t.soldiers > 0 && !t.escort.isEmpty() ? Arena.foe(t.escort) : null;
        if (t.soldiers > 0 && (f == null || !f.machine())) { clean += t.soldiers * KEEP_FOOD; water += t.soldiers * KEEP_WATER; }
        double slow = Rules.FOOD_ADAPT[Rules.fallingLevel(foodShare(pl, t))];   // 04 §3: the hungry body goes on less
        return new double[]{clean * slow, low * slow, water};
    }

    /** A ghoul (his species): he eats hot food and drinks any water (37th: *"Unless they are ghouls"*). */
    static boolean ghoul(Population.Person p) { return p != null && p.species != null && p.species.toLowerCase(Locale.ROOT).contains("ghoul"); }

    /** A trip's keep at the base's prices (a Food III portion at its worth), for the planner: days × (its people × {@value #KEEP_FOOD}
     *  clean portions, its animals' hay in winter and spring); the water left out (drawn where the ground is clean). */
    static int keepOf(int heads, int animals, int days) { return keepOf(heads, animals, days, KEEP_FOOD); }

    static int keepOf(int heads, int animals, int days, double eats) {
        return days * (int) Math.round(heads * eats * Talks.value("Food", 3, 1) + (Travel.season <= 1 ? FODDER * animals : 0));
    }

    /**
     * THE HOT PATCHES ON A LEG (Marek 12-16, 76th: *"Every raider or radiation area makes the route worse"*; 77th: the radiation places,
     * {@link WorldMap#spotRads}) [mine, EXAMPLE]: a caravan's people know their road's hot patches and go round them, heavy ground too,
     * each hot sector's walk × {@link Travel#SPOT_DETOUR}; they take no rads. {the hot km, the extra hours}.
     */
    static double[] hot(double fi, double fj, double ti, double tj) {
        WorldMap m = Travel.map;
        double km = m.km(fi, fj, ti, tj), hotKm = 0, years = Travel.years();
        int n = Math.max(1, (int) Math.ceil(km / Travel.STEP_KM));
        for (int k = 0; k < n; k++) {
            int i = (int) Math.floor(fi + (ti - fi) * (k + 0.5) / n), j = (int) Math.floor(fj + (tj - fj) * (k + 0.5) / n);
            if (m.spotRads(i, j, years) >= 1) hotKm += km / n;
        }
        return new double[]{hotKm, Crews.walkHours(hotKm) * (Travel.SPOT_DETOUR - 1)};
    }

    /** Where the caravan is on its leg (a sector). */
    static int[] at(Trip t) {
        double f = t.legHours <= 0 ? 1 : Math.min(1, t.walked / t.legHours);
        return new int[]{(int) Math.floor(t.fi + (t.ti - t.fi) * f), (int) Math.floor(t.fj + (t.tj - t.fj) * f)};
    }

    /** The danger every 4 hours where it is (the crews' rule; walked by day). */
    static void danger(FalloutakPlugin pl, Trip t, double dt, Random rnd) {
        WorldMap m = Travel.map;
        int[] c = at(t);
        if (t.boat || !m.inside(c[0], c[1]) || Travel.safeAt(c[0], c[1], Travel.today)) return;   // 35th: safe on the water
        t.hazard += WorldMap.total(m.table(c[0], c[1], Travel.season, true)) * dt;
        t.window += dt;
        if (t.window < Travel.WINDOW_H - 1e-9) return;
        double hz = t.hazard;
        t.window = 0; t.hazard = 0;
        if (hz <= 0 || rnd.nextDouble() >= 1 - Math.exp(-hz)) return;
        Character sb = pl.roster.statblock(t.group);
        double scout = sb == null ? 0 : sb.skill("Survival");
        int cond = Travel.conditions(m.terrainAt(c[0], c[1]), 12, Travel.sky(c[0], c[1]));
        for (WorldMap.Encounter e : Travel.drawAll(m.table(c[0], c[1], Travel.season, true), Travel.meetings(hz, rnd), rnd)) {
            if (!trips.contains(t)) return;
            if ((e.type().equals("fight") || e.type().equals("talk") && Talks.raiderKind(e.kind())) && outruns(t, e, rnd)) { t.log.add("drove on past " + e.text()); continue; }   // TODO 82
            if (e.type().equals("fight")) {
                boolean sneaking = rnd.nextDouble() < e.kind().stealth();
                if (scout >= cond + Travel.targetTerm(e.kind(), e.count(), sneaking)) { t.log.add("kept away from " + e.text()); continue; }
                if (Talks.raiderKind(e.kind()) && strength(pl, t, rnd) >= STRONG * Crews.harm(e, rnd)) { t.log.add(e.text() + ": they weighed the caravan and kept off"); continue; }
                fallenOn(pl, t, e, rnd);
            } else if (e.type().equals("talk") && Talks.raiderKind(e.kind())) {
                t.log.add(raiders(t, e.kind(), Crews.harm(e, rnd), strength(pl, t, rnd)));
            } else {
                String s = peaceful(t, e);
                if (s != null) t.log.add(s);
            }
        }
    }

    /**
     * Raiders who talk weigh the caravan (31st: *"they must either fight them off or never go the route with these. Or have deal with them
     * (20+ reputation). Raider also should not try to mess with them if they are strong enough"*): a caravan stronger than they are passes;
     * up to {@value #STRONG} times its strength they ask what comes into their heads ({@link Tolls#whim}); past it they take anything up to half; friends
     * ({@value Reputation#FRIENDLY}) never more than the fair toll.
     */
    static String raiders(Trip t, WorldMap.Kind k, double harm, double strength) {
        if (strength >= harm) return k.name() + " weighed the caravan and let it pass";
        if (Reputation.of(k.key()) >= Reputation.FRIENDLY) return toll(t, k.name() + " (friends)", pact(t, k, Tolls.flat(carriers(t), tollBeasts(t))), "");
        if (harm < STRONG * strength) return whim(t, k, Tolls.whim(Tolls.WILD, Tolls.dice));
        double share = Tolls.robbed(Tolls.dice) * Diplomacy.tollShare(k.key());
        for (var c : t.cargo.entrySet()) c.setValue((int) Math.floor(c.getValue() * (1 - share)));
        return k.name() + " took what they liked: " + Tolls.pct(share) + " of the goods";
    }

    /** A toll by whim, and what for. */
    private static String whim(Trip t, WorldMap.Kind k, double share) {
        if (share <= 0) return k.name() + " waved the caravan through";
        return toll(t, k.name(), pact(t, k, (int) Math.ceil(share * (worth(t.cargo) + t.purse) - 1e-9)), ", " + Tolls.why(Tolls.dice));
    }

    /** The caravan's strength: its people, the hired (or the leader's people) as the group's statblock, its escort. */
    static double strength(FalloutakPlugin pl, Trip t, Random rnd) {
        double men = hungryAs(pl, t, pl.roster.statblock(t.group), sb -> {
            double mine = t.hired * Crews.harm(sb, null) + Kit.harm(pl.roster.pop, sb, t.members, t.kit);
            return mine + Reworks.harm(sb, vehicles(t));   // the 200th: the guns on their mounts
        });
        return men + escortHarm(t, rnd);
    }

    /** A meeting in peace on the road (raiders who talk: {@link #raiders}): a customs post's share, a patrol's toll. */
    static String peaceful(Trip t, WorldMap.Encounter e) {
        WorldMap.Kind k = e.kind();
        if (t.soldiers > 0 && (patrolKind(k) || customsKind(k)) && samePower(k.key(), t.escort)) return k.name() + " let its own power's escort pass";
        Route rt = route(t.route);
        double km = Travel.map == null ? Double.NaN : law(t);
        if ((patrolKind(k) || customsKind(k)) && rt != null && rt.passes != null && (rt.passes.containsKey(powerOf(k.key())) || km <= 0 && rt.passes.containsKey("union")))
            return k.name() + " let the caravan by on its pass";
        if (!patrolKind(k)) return null;
        if (km <= 0 || Tolls.union(k.key())) {   // the Union: by the book
            if (customsKind(k)) return toll(t, k.name() + "'s customs", pact(t, k, customs(t.cargo)), "");
            if (again(t, "union")) return k.name() + " looked at today's stamp";
            return toll(t, k.name(), pact(t, k, Tolls.flat(carriers(t), tollBeasts(t))), ", by the book, and a stamp for the day");
        }
        if (again(t, k.key())) return k.name() + " knew the caravan: they had their toll today";
        return whim(t, k, Tolls.share(km, Tolls.dice));
    }

    /** Whether these had their toll of the caravan today; from now on they had. */
    private static boolean again(Trip t, String who) { Integer d = t.tolled.put(who, Travel.today); return d != null && d == Travel.today; }

    /** Km from the Union's land where the caravan is. */
    private static double law(Trip t) { int[] c = at(t); return Tolls.km(Travel.map, c[0], c[1]); }

    /** `06c` §2: a trade pact with the kind or its power: its share of the toll, or its tax of the goods' worth (the 178th). */
    static int pact(Trip t, WorldMap.Kind k, int due) {
        String key = Diplomacy.treaty(Diplomacy.US, k.key(), "trade") != null ? k.key() : powerOf(k.key());
        return (int) Math.round(Diplomacy.charge(Diplomacy.US, key, due, worth(t.cargo)) * Diplomacy.tollShare(k.key()));
    }

    static boolean patrolKind(WorldMap.Kind k) { return k.key().startsWith("patrol:") || k.key().startsWith("army:"); }

    /** A power's army in its own land (`09j` I3: army:side-base): a customs post. */
    static boolean customsKind(WorldMap.Kind k) { return k.key().startsWith("army:") && k.key().endsWith("-base"); }

    /** The customs on the goods carried: {@value #CUSTOMS} of their worth, rounded up (the purse is money, not goods). */
    static int customs(Map<String, Integer> cargo) { return (int) Math.ceil(worth(cargo) * CUSTOMS - 1e-9); }

    /** Those who carry: the group's people and the hired (or the leader's people). */
    static int carriers(Trip t) { return t.members.size() + t.hired; }

    /** A toll due, from the purse, else in goods at their worth (21st: *"they only want goods of some value"*); {@code why} what they say it is for. */
    static String toll(Trip t, String who, int due, String why) {
        int[] p = pay(t, due);
        t.tolls += p[0] + p[1];
        return who + " took the road's toll: " + Barter.money(p[0]) + (p[1] > 0 ? " and goods worth " + p[1] : "") + why;
    }

    /** What is due, from the purse, else in goods at their worth: {from the purse, in goods}. */
    static int[] pay(Trip t, int due) {
        int paid = Math.min(Math.max(0, due), t.purse);
        t.purse -= paid;
        int goods = 0;
        for (var k : t.cargo.entrySet()) {
            if (paid + goods >= due) break;
            String[] r = k.getKey().split("\\|");
            int v = Talks.value(r[0], Integer.parseInt(r[1]), Integer.parseInt(r[2]));
            while (k.getValue() > 0 && paid + goods < due) { k.setValue(k.getValue() - 1); goods += v; }
        }
        return new int[]{paid, goods};
    }

    /** Fallen on: the crews' fight by strength; overrun, half the goods and the purse are lost and the caravan turns home. */
    static void fallenOn(FalloutakPlugin pl, Trip t, WorldMap.Encounter e, Random rnd) {
        double mine = strength(pl, t, rnd);
        double theirs = Crews.harm(e, rnd), r = mine <= 0 ? 99 : theirs / mine;
        boolean holds = r < 1;
        double share = Crews.casualties(r);
        List<String> dead = new ArrayList<>(), hurt = new ArrayList<>(), deadHeads = new ArrayList<>();
        int went = t.members.size();
        for (String name : new ArrayList<>(t.members)) {
            if (rnd.nextDouble() >= share) continue;
            Population.Person p = pl.roster.pop.person(name);
            if (rnd.nextDouble() < Crews.DEAD_SHARE) { dead.add(Population.label(name)); t.members.remove(name); if (p != null) pl.roster.pop.people.remove(p); else if (Population.isHead(name)) deadHeads.add(name); }
            else { hurt.add(Population.label(name)); if (p != null) { p.state = "wounded"; if (p.hpMax > 0) p.hp = Math.max(1, p.hp / 2); } }
        }
        for (int k = 0; k < dead.size(); k++) Society.death(pl.roster.pop, t.group, pl.roster.pop.worldHours);   // the society: the base mourns
        pl.removeHeads(deadHeads);   // TODO 65: the dead heads leave the count, the highest first
        Kit.fought(t.kit);
        if (!holds) Kit.lost(t.kit, dead.size(), went);
        int hiredLost = 0, soldiersLost = 0;   // the hired and the escort: a casualty leaves the caravan
        for (int k = t.hired; k > 0; k--) if (rnd.nextDouble() < share) hiredLost++;
        for (int k = t.soldiers; k > 0; k--) if (rnd.nextDouble() < share) soldiersLost++;
        t.hired -= hiredLost;
        t.soldiers -= soldiersLost;
        String what = String.format(Locale.ROOT, "fallen on by %s (their strength %.1f against yours %.1f)", e.text(), theirs, mine)
                + (dead.isEmpty() ? "" : "; killed: " + String.join(", ", dead)) + (hurt.isEmpty() ? "" : "; hurt: " + String.join(", ", hurt))
                + (hiredLost > 0 ? "; " + hiredLost + (t.leader.isEmpty() ? " hired" : " of the leader's people") + " lost" : "")
                + (soldiersLost > 0 ? "; " + soldiersLost + " of the escort lost" : "")
                + (holds ? ": beaten off" : "; overrun: half the goods and the purse lost, they turn home");
        t.log.add(what);
        tellGm("caravans: " + t.group + "'s caravan: " + what);
        if (!holds) {
            for (var k : t.cargo.entrySet()) k.setValue((int) Math.floor(k.getValue() * (1 - Crews.LOST_FLEEING)));
            t.purse = (int) Math.floor(t.purse * (1 - Crews.LOST_FLEEING));
            Vehicles.overrun(vehicles(t), t.group);   // shot at, driven into a ditch
            int[] c = at(t);
            while (t.path.size() > t.leg + 1) t.path.remove(t.leg);   // home is the last
            startLeg(t, c[0] + 0.5, c[1] + 0.5, null);
        }
        pl.roster.save();
        if (carriers(t) == 0) {
            trips.remove(t);
            unboard(t, true);
            Route rt = route(t.route);
            if (rt != null) rt.ledger.add(0, "lost on the road: none came back (" + Barter.money(t.purse) + " and the goods gone)");
            tellGm("caravans: " + t.group + "'s caravan: none came back");
        }
    }

    /**
     * Trading at a town: first what it sells here, unit by unit while a unit fetches at least its limit; then what it buys here, while a
     * unit costs at most its limit, the purse pays and the people and animals can carry it. Every unit moves the town's market.
     */
    static String trade(FalloutakPlugin pl, Trip t, String town, Random rnd) { return trade(pl, t, town, rnd, false); }

    static String trade(FalloutakPlugin pl, Trip t, String town, Random rnd, boolean stall) {
        Route r = route(t.route);
        if (r == null) return "at " + town + ": no plan";
        Deal deal = deals.get(town);
        if (deal != null && deal.closed) {
            if (t.purse < deal.demand) return "at " + town + ": closed to the route, its leader wants " + Barter.money(deal.demand) + " first";
            t.purse -= deal.demand; t.taxes += deal.demand;
            t.log.add("paid " + town + "'s leader the " + Barter.money(deal.demand) + " he wanted");
            deal.demand = 0; deal.closed = false;
        }
        Character sb = pl.roster.statblock(t.group);
        double econ = !t.leader.isEmpty() ? Talks.TRADERS : sb == null ? 0 : sb.skill("Economy"), rate = tax(town);   // his people trade as a base's traders
        boolean direct = deal != null && deal.kind.equals("direct"), agreed = deal != null && deal.kind.equals("leader");
        if (agreed && t.leader.isEmpty()) econ = Math.max(econ, deal.economy);   // the negotiator's prices
        double start = stall ? Talks.INITIATOR : agreed ? 0 : -Talks.INITIATOR;
        Map<String, Double> used = new LinkedHashMap<>();   // a stall's day: the worth turned over of each kind, each way
        double share = passShare(r);   // the powers' passes (33rd): their share of every sale
        List<String> made = new ArrayList<>();   // 38th: a producer always sells his kind, his Tier III too; the deal only gives his price
        Map<String, Double> land = Barter.landOf(town);
        if (land != null) made = Barter.produced(land);
        Barter b = pl.barter;
        List<String> did = new ArrayList<>();
        int taxed = 0, evaded = 0;
        Warehouses.Warehouse wh = Warehouses.at(town);
        if (wh != null && !wh.shut)   // 37th: stored first
            for (Order o : r.orders)
                if ("store".equals(o.act) && o.stop.equals(town)) { int k = Warehouses.store(wh, t.cargo, o.row(), o.n); if (k > 0) did.add("stored " + k + " x " + Base.genericName(o.type, o.tier, o.rarity)); }
        for (Order o : r.orders) {
            if (!o.sell || !o.act.isEmpty() || !o.stop.equals(town)) continue;
            int n = 0, v = Talks.value(o.type, o.tier, o.rarity);
            double cap = stall ? STALL_DAY * Barter.size(town, o.kind()) : Double.MAX_VALUE, gotX = 0, taxX = 0, shareX = 0;
            while (n < o.n && t.cargo.getOrDefault(o.row(), 0) > 0) {
                if (used.getOrDefault("sell:" + o.kind(), 0.0) + v > cap) break;
                double u = exact(b, town, o.type, o.tier, o.rarity, false, econ, v / Barter.size(town, o.kind()), economyAt(town), start);
                if (u * (1 - rate - share) < o.limit - 1e-9) break;
                used.merge("sell:" + o.kind(), (double) v, Double::sum);
                b.move(town, o.kind(), v);
                t.cargo.merge(o.row(), -1, Integer::sum);
                gotX += u * (1 - rate - share); taxX += u * rate; shareX += u * share; n++;
            }
            int got = (int) Math.floor(gotX + 1e-9);   // the sale's sum rounded once, the town's tax with it
            t.purse += got;
            taxed += (int) Math.round(taxX);
            t.tolls += (int) Math.round(shareX);   // the passes' share: in place of the tolls
            if (n > 0) { did.add("sold " + n + " x " + Base.genericName(o.type, o.tier, o.rarity) + " for " + Barter.money(got)); t.income += got; t.sold.merge(o.row(), n, Integer::sum); String whose = Diplomacy.seated(town); if (whose != null) { String b1 = Peoples.brought(whose, Barter.kindOf(o.type, o.tier, o.rarity), Talks.valueD(o.type, o.tier, o.rarity) * n); if (!b1.isEmpty()) did.add(b1.trim()); } }
        }
        double room = Math.max(capacity(t), Warehouses.room(t, town));   // 91: your craft carries more on the water
        for (Order o : r.orders) {
            if (o.sell || !o.act.isEmpty() || !o.stop.equals(town)) continue;
            if (o.tier > 2 && !Barter.hubs().containsKey(town) && !made.contains(o.kind()))   // 38th: *"farms should always be willing to sell"*
                { did.add("no " + Base.genericName(o.type, o.tier, o.rarity) + " here (tier III only in a hub or from its producer)"); continue; }
            boolean producer = (direct || agreed) && made.contains(o.kind());   // 36th's circle [mine], 37th: the deal reaches his producers at their price; direct goes past him, untaxed
            int n = 0, v = Talks.value(o.type, o.tier, o.rarity);
            double kgEach = Items.unitKg(o.type, o.tier), cap = stall && !producer ? STALL_DAY * Barter.size(town, o.kind()) : Double.MAX_VALUE;
            double paidX = 0, taxX = 0, evadedX = 0, r0 = producer && direct ? 0 : rate;
            while (n < o.n) {
                if (used.getOrDefault("buy:" + o.kind(), 0.0) + v > cap) break;
                double moved = -v / Barter.size(town, o.kind());
                double u = producer ? exact(b, town, o.type, o.tier, o.rarity, true, econ, moved, Barter.PRODUCER_ECONOMY, 0)   // a producer's deal: prepared
                        : exact(b, town, o.type, o.tier, o.rarity, true, econ, moved, economyAt(town), start);
                double cost = u * (1 + r0);
                if (cost > o.limit + 1e-9 || Math.ceil(paidX + cost - 1e-9) > t.purse || kg(t.cargo) + kgEach > room + 1e-9) break;
                used.merge("buy:" + o.kind(), (double) v, Double::sum);
                b.move(town, o.kind(), -v);
                t.cargo.merge(o.row(), 1, Integer::sum);
                paidX += cost; taxX += u * r0; n++;
                if (producer && direct) evadedX += u * Tolls.tax(town);
            }
            int paid = (int) Math.ceil(paidX - 1e-9);   // the purchase's sum rounded once
            t.purse -= paid;
            taxed += (int) Math.round(taxX);
            evaded += (int) Math.ceil(evadedX - 1e-9);
            if (n > 0) { did.add("bought " + n + " x " + Base.genericName(o.type, o.tier, o.rarity) + (producer ? " from the producer" : "") + " for " + Barter.money(paid)); t.spent += paid; t.bought.merge(o.row(), n, Integer::sum); t.paid.merge(o.row(), paid, Integer::sum); }
        }
        t.taxes += taxed;
        if (wh != null && !wh.shut) {   // 37th: then taken, and the clean food for the road
            for (Order o : r.orders)
                if ("take".equals(o.act) && o.stop.equals(town)) { int k = Warehouses.take(wh, t.cargo, o.row(), o.n, room); if (k > 0) did.add("took " + k + " x " + Base.genericName(o.type, o.tier, o.rarity)); }
            String rs = Warehouses.restock(pl, t, town, room);
            if (rs != null) t.log.add(rs);
        } else if (wh != null) did.add("its warehouse shut by the leader");
        String lc = Warehouses.landing(pl, t, town, econ, agreed ? 0 : -Talks.INITIATOR, rate);   // 91: sold wholesale, not at the stall
        if (lc != null) did.add(lc);
        b.save();
        String notice = "";
        if (direct && evaded > 0) {
            deal.evaded += evaded;
            if (rnd.nextDouble() < NOTICE) {   // the leader notices: the tax he missed, and his cut from now on
                deal.kind = "cut"; deal.rate = OUTSIDER_TAX; deal.demand = deal.evaded; deal.evaded = 0;
                if (t.purse >= deal.demand) { t.purse -= deal.demand; t.taxes += deal.demand; notice = "; its leader noticed and took the " + Barter.money(deal.demand) + " he missed, and an outsider's tax from now on"; deal.demand = 0; }
                else { deal.closed = true; notice = "; its leader noticed: he wants " + Barter.money(deal.demand) + " he missed, the town is closed to the route until paid"; }
                tellGm("caravans: the leader of " + town + " noticed " + r.name + " trading past him" + notice);
            }
            save();
        }
        return "at " + town + (stall ? "'s stall" : "") + ": " + (did.isEmpty() ? "nothing at its prices" : String.join(", ", did)) + (taxed > 0 ? "; the town's tax " + Barter.money(taxed) : "") + notice;
    }

    /** Home: the goods into the base's store, the purse back to the route, the people idle, the trip into the ledger. */
    static String home(FalloutakPlugin pl, Trip t) {
        trips.remove(t);
        if (t.carried != null) Venereal.home(pl.roster.pop, t.carried);   // the 187th
        Kit.back(pl.base, t.kit);
        unboard(t, false);   // TODO 82
        Route r = route(t.route);
        if (!t.leader.isEmpty()) {   // 28th: *"but then you do not make the profit"*
            int gain = t.purse + worth(t.cargo) - t.startWorth;
            if (gain > 0) { int[] p = pay(t, gain); t.log.add("the leader of " + t.leader + " kept the gain, " + Barter.money(p[0]) + (p[1] > 0 ? " and goods worth " + p[1] : "")); }
        }
        List<String> got = new ArrayList<>();
        Warehouses.Warehouse wh = r == null || base(r) == Crews.home() ? null : Warehouses.at(r.from);
        String c = Warehouses.home(t, wh);   // 91
        if (c != null) t.log.add(c);
        for (var e : t.cargo.entrySet()) {
            if (e.getValue() <= 0) continue;
            String[] k = e.getKey().split("\\|");
            int tier = Integer.parseInt(k[1]), rar = Integer.parseInt(k[2]);
            if (wh != null) { wh.goods.merge(e.getKey(), e.getValue(), Integer::sum); got.add(e.getValue() + " x " + Base.genericName(k[0], tier, rar) + " into the warehouse"); }
            else if (pl.base.putThing(k[0], tier, rar, Base.genericName(k[0], tier, rar), e.getValue())) got.add(e.getValue() + " x " + Base.genericName(k[0], tier, rar));
        }
        for (String name : t.members) {
            Population.Person p = pl.roster.pop.person(name);
            if (p != null && ACTIVITY.equals(p.activity)) p.activity = "Idling";
        }
        pl.roster.save();
        String name = r == null ? t.route : r.name;
        String line = String.format(Locale.ROOT, "%s: sold for %s, bought for %s (taxes %s, tolls %s%s, keep %s%s%s), the purse %s -> %s; home %s",
                Travel.dayNow(pl) >= 0 ? "day " + Travel.dayNow(pl) : "a trip", Barter.money(t.income), Barter.money(t.spent), Barter.money(t.taxes),
                Barter.money(t.tolls), t.wages > 0 ? ", wages " + Barter.money(t.wages) : "", Barter.money(t.keep), t.fares > 0 ? ", barges " + Barter.money(t.fares) : "",
                t.hungry > 0 ? ", " + t.hungry + " portions gone without" : "", Barter.money(t.startPurse),
                Barter.money(t.purse), got.isEmpty() ? "with nothing" : "with " + String.join(", ", got)) + (t.log.isEmpty() ? "" : " (" + String.join("; ", t.log) + ")");
        if (r != null) {
            r.purse += t.purse;
            r.ledger.add(0, line);
            while (r.ledger.size() > MAX_LEDGER) r.ledger.remove(r.ledger.size() - 1);
        }
        save();
        return name + " is home: " + line;
    }

    /** A leg's hazards walked: {hostile meetings, patrols who take a toll, customs posts} expected (by day, the season's tables); how far from the Union's land its worst stretch is (km, NaN unknown). */
    static double[] legHazards(double fi, double fj, double ti, double tj) {
        double km = Travel.map.km(fi, fj, ti, tj), fight = 0, patrol = 0, posts = 0, wild = Double.NaN;
        int n = Math.max(1, (int) Math.ceil(km));
        double dt = Crews.walkHours(km / n);
        for (int k = 0; k < n; k++) {
            int i = (int) Math.floor(fi + (ti - fi) * (k + 0.5) / n), j = (int) Math.floor(fj + (tj - fj) * (k + 0.5) / n);
            if (!Travel.map.inside(i, j)) continue;
            double law = Tolls.km(Travel.map, i, j);
            if (!(law <= wild)) wild = Double.isNaN(law) ? wild : law;
            for (WorldMap.Row row : Travel.map.table(i, j, Travel.season, true)) {
                fight += row.fight() * dt;
                if (customsKind(row.kind())) posts += row.peace() * dt;
                else if (patrolKind(row.kind())) patrol += row.peace() * dt;
            }
        }
        return new double[]{fight, patrol, posts, wild};
    }

    static String dangerWord(double h) {
        double p = 1 - Math.exp(-h);
        return p < 0.05 ? "quiet" : p < 0.2 ? "some danger" : p < 0.5 ? "dangerous" : "deadly";
    }

    /**
     * SCOUTING THE ROAD (28th: *"tolls and how dangerous the way is - this is important, but it is not part of local research. It would
     * have to be part of trade routes working similar to the Market Research action."*) [mine, EXAMPLE]: by the route's group, each leg's
     * danger (Survival 50 in words, 100 the chance of a hostile meeting a trip) and its patrols' tolls, and each town's tax and terms
     * (Economy 50).
     */
    static List<String> scout(FalloutakPlugin pl, Route r) {
        Character sb = pl.roster.statblock(r.group);
        double surv = sb == null ? 0 : sb.skill("Survival"), eco = sb == null ? 0 : sb.skill("Economy");
        List<String> l = new ArrayList<>();
        if (surv < 50 && eco < 50) { l.add("the road unscouted: Survival 50 tells its danger, Economy 50 its tolls and taxes"); return l; }
        List<WorldMap.Place> ps = new ArrayList<>();
        ps.add(base(r));
        for (String s : r.stops) ps.add(Travel.map.place(s));
        ps.add(base(r));
        for (int k = 1; k < ps.size(); k++) {
            WorldMap.Place a = ps.get(k - 1), z = ps.get(k);
            double[] h = legHazards(a.i() + 0.5, a.j() + 0.5, z.i() + 0.5, z.j() + 0.5);
            String danger = surv >= 100 ? Math.round(100 * (1 - Math.exp(-h[0]))) + " % a hostile meeting" : surv >= 50 ? dangerWord(h[0]) : "";
            double[] hk = hot(a.i() + 0.5, a.j() + 0.5, z.i() + 0.5, z.j() + 0.5);   // 77th: the hot patches, gone round
            if (surv >= 50 && hk[0] >= 0.05) danger += String.format(Locale.ROOT, "%shot ground %.1f km, gone round (+%s)", danger.isEmpty() ? "" : ", ", hk[0], Hud.hours(hk[1]));
            String toll = eco < 50 ? "" : String.format(Locale.ROOT, "about %.1f patrols who take a toll (%s)", h[1], h[3] <= 0 ? Tolls.law(h[3]) : "up to " + Tolls.pct(Tolls.top(h[3])) + " of all you carry, each as he likes")
                    + (h[2] >= 0.05 ? String.format(Locale.ROOT, ", about %.1f customs posts taking %d %% of the goods' worth", h[2], Math.round(100 * CUSTOMS)) : "");
            l.add(a.name() + " - " + z.name() + " (" + Math.round(Travel.map.km(a.i() + 0.5, a.j() + 0.5, z.i() + 0.5, z.j() + 0.5)) + " km): "
                    + danger + (!danger.isEmpty() && !toll.isEmpty() ? ", " : "") + toll);
        }
        if (eco >= 50) for (String s : r.stops) l.add("at " + s + ": " + terms(s));
        return l;
    }

    static String terms(String town) {
        Deal d = deals.get(town);
        if (d == null) return "an outsider's tax, " + Math.round(100 * Tolls.tax(town)) + " % this week; no deal with its leader";
        return switch (d.kind) {
            case "leader" -> "the leader's deal, " + Math.round(100 * d.rate) + " %, its prepared prices (Economy " + Math.round(d.economy) + ")";
            case "direct" -> "its own produce bought from the producer, untaxed (" + Barter.money(d.evaded) + " so far past the leader); the market "
                    + Math.round(100 * Tolls.tax(town)) + " %";
            default -> "the leader's cut, " + Math.round(100 * Tolls.tax(town)) + " %" + (d.closed ? "; CLOSED until " + Barter.money(d.demand) + " is paid" : "");
        };
    }

    /** Who goes on a route and what it costs a trip. */
    static String who(Route r) {
        int hands = r.leader.isEmpty() ? r.hands : 0, soldiers = r.escort.isEmpty() ? 0 : r.soldiers;
        String s = r.leader.isEmpty() ? r.people + " of " + r.group + (hands > 0 ? " and " + hands + " hired hands" : "") : "the leader of " + r.leader + "'s " + r.people + " people (the gain is his)";
        if (soldiers > 0) s += ", " + soldiers + " of " + escortName(r.escort) + " as escort";
        double goods = 0, others = r.animals * ANIMAL_KG;
        for (Order o : r.orders) if (o.sell || "store".equals(o.act)) goods += o.n * Items.unitKg(o.type, o.tier);
        for (Production.Building b : vehicles(r)) others += Vehicles.drive(b).load;
        double each = backs(r) / Math.max(1, r.people + hands),
                eats = keepFood(own(r.group, r.people, hands, null) + Math.min(each, pack(goods, others, r.people + hands)));   // by what they set out with
        int w = wages(r, hands, soldiers, days(r)), k = keepOf(r.people + hands + soldiers, r.animals, days(r), eats);
        return "Who goes: " + s + (w > 0 ? "; wages " + Barter.money(w) + " a trip" : "") + "; their keep ~" + Barter.money(k)
                + " a trip (" + Txt.f(Math.round(10 * eats) / 10.0) + " portions of clean Food III a head a day, carried or bought on the way" + (Travel.season <= 1 && r.animals > 0 ? ", the animals' hay" : "") + ")";
    }

    /** An escort from a power (a patrol of the map, by its name or key): not one that will not deal with you. */
    static String escort(Route r, String power, int soldiers) { return escort(r, power, soldiers, -1); }

    /** ... agreed by somebody of this Economy. */
    static String escort(Route r, String power, int soldiers, double economy) {
        if (power == null || power.equals("none") || soldiers <= 0) { r.escort = ""; r.soldiers = 0; save(); return "No escort on " + r.name + "."; }
        WorldMap.Kind k = null;
        for (WorldMap.Kind q : Travel.map.kinds.values()) if (q.key().startsWith("patrol:") && (q.name().equals(power) || q.key().equals(power))) k = q;
        if (k == null) return "! no such power's patrol: " + power;
        if (!Reputation.trades(Reputation.bandOf(k.key()))) return "! " + k.name() + " will not escort you (your standing with them)";
        r.escort = k.key();
        r.soldiers = Math.min(MAX_HIRED, soldiers);
        r.bargain = economy;
        save();
        return r.soldiers + " of " + k.name() + " will escort " + r.name + ", " + Barter.money(escortDay(r)) + " a day each beside their food (a soldier of theirs is worth " + Txt.f(Math.round(10 * soldier(r.escort)) / 10.0) + " raiders; the market x" + Txt.f(Math.round(100 * demand(r)) / 100.0) + ", your haggle x" + Txt.f(Math.round(100 * haggle(r)) / 100.0) + ").";
    }

    static String state(Trip t) {
        String to = t.path.get(t.leg);
        return (t.leg == t.path.size() - 1 ? "coming home" : "on the way to " + to) + " (" + Hud.hours(Math.max(0, t.legHours - t.walked)) + " left on the leg" + (Weather.on() && t.covered == Weather.today() ? ", under cover from the black rain" : "") + "), "
                + Math.round(kg(t.cargo)) + " kg, " + Barter.money(t.purse);
    }

    // ------------------------------------------------------------------ the page
    /** A power's post (33rd): each route, its pass or a button to ask for one. */
    static void passMenu(FalloutakPlugin pl, Player p, String power) {
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        String nm = powerName(power);
        lines.add(line(nm + "'s local leader: his patrols take their toll at every meeting, it pays for them; for a route that brings his land a lacking good "
                + "he may take " + Math.round(100 * PASS_SHARE) + " % of its sales instead (Rhetorics and Economy " + DEAL_SKILL + ", one of you or two).", NamedTextColor.GRAY));
        Bribe.button(pl, p, "post:" + power, "the leader here", lines, b, x -> passMenu(pl, x, power));
        for (Route r : routes) {
            if (r.passes != null && r.passes.containsKey(power)) { lines.add(line(r.name + ": his pass, " + Math.round(100 * r.passes.get(power)) + " % of its sales", NamedTextColor.GREEN)); continue; }
            b.add(btn("A pass for " + r.name, String.join(" - ", r.stops), x -> {
                List<Character> cs = new ArrayList<>();
                for (Player q : Travel.party(x)) cs.add(pl.character(q));
                say(x, pass(pl, cs, r, power));
                passMenu(pl, x, power);
            }));
        }
        Menus.menu(p, "The post of " + nm, lines, b, x -> Travel.menu(pl, x));
    }

    static void menu(FalloutakPlugin pl, Player p) {
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        WorldMap.Place h = Crews.home();
        if (h == null) {
            lines.add(line("No world map is loaded.", NamedTextColor.RED));
            Menus.menu(p, "Trade routes", lines, b, x -> Travel.menu(pl, x));
            return;
        }
        lines.add(line("Trade routes from the base at " + h.name() + ": a group's idle people carry what each can and guard the goods (" + Kit.plain(pl) + " for goods; who carries more eats more), a pack "
                + "animal " + Math.round(ANIMAL_KG) + " kg; " + Math.round(DAY_KM) + " km a day; they trade at each town on its market, within your prices. "
                + "Time moves with the GM's Pass time.", NamedTextColor.GRAY));
        for (Route r : routes) {
            Trip t = tripOf(r);
            lines.add(line(r.name + " (" + String.join(" - ", r.stops) + ", every " + r.every + " wk, " + r.people + " of " + r.group + (r.animals > 0 ? " + " + r.animals + " animals" : "")
                    + "): " + (t != null ? state(t) : r.active ? "at home, purse " + Barter.money(r.purse) : "paused"), NamedTextColor.YELLOW));
            b.add(btn(r.name, "its orders, its purse, its ledger", x -> routePage(pl, x, r)));
        }
        List<String> groups = new ArrayList<>();
        for (Population.Group g : pl.roster.pop.groups) if (pl.roster.statblock(g.name) != null) groups.add(g.name);
        if (!groups.isEmpty())
            b.add(btn("A new route", "its towns, its people, how often",
                    x -> Menus.ask(x, "A new trade route", "The towns in order, separated by commas (world-map names); the caravan goes from the base through them "
                                    + "and back.", List.of(Ui.In.text("name", Component.text("Name")).maxLength(40).build(),
                                    Menus.choice("group", "Whose people", groups),
                                    Ui.In.text("stops", Component.text("Towns")).maxLength(2000).build(),
                                    Ui.In.numberRange("people", Component.text("People"), 1, 20).step(1f).initial(3f).width(300).build(),
                                    Ui.In.numberRange("animals", Component.text("Pack animals"), 0, 20).step(1f).initial(0f).width(300).build(),
                                    Ui.In.numberRange("every", Component.text("Every how many weeks"), 1, 12).step(1f).initial(2f).width(300).build()),
                            Menus.form("Make it", "the plan; it sets out at the next Pass time", (v, y) -> {
                                List<String> st = new ArrayList<>();
                                for (String s : v.getText("stops").split(",")) if (!s.isBlank()) st.add(s.trim());
                                String res = create(pl, v.getText("name"), v.getText("group"), st, Math.round(v.getFloat("people")), Math.round(v.getFloat("animals")),
                                        Math.round(v.getFloat("every")));
                                say(y, res);
                                menu(pl, y);
                            }), y -> menu(pl, y))));
        b.add(btn("Warehouses (" + Warehouses.list.size() + ")", "a store and a shop at a town, a middle point for your caravans", x -> Warehouses.menu(pl, x)));
        Menus.menu(p, "Trade routes", lines, b, x -> Travel.menu(pl, x));
    }

    private static String vehiclesText(Route r) {
        List<String> l = new ArrayList<>();
        for (Production.Building b : vehicles(r)) l.add(b.name);
        double v = kmDay(vehicles(r), r.people + r.hands + (r.escort.isEmpty() ? 0 : r.soldiers), r.animals, driver(r));
        return l.isEmpty() ? "" : " with " + String.join(", ", l) + (v > DAY_KM ? " (they ride, " + Math.round(v) + " km a day)" : " (on foot beside them)");
    }

    static void routePage(FalloutakPlugin pl, Player p, Route r) {
        if (r.vehicles == null) r.vehicles = new ArrayList<>();
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        Trip t = tripOf(r);
        lines.add(line(r.name + ": " + base(r).name() + " - " + String.join(" - ", r.stops) + " - " + (base(r) == Crews.home() ? "home" : "its warehouse") + " (" + Math.round(km(r)) + " km, about "
                + days(r) + " days); " + r.people + " of " + r.group + (r.animals > 0 ? " and " + r.animals + " pack animals" : "")
                + vehiclesText(r) + " carry " + Math.round(backs(r) + r.animals * ANIMAL_KG + vehicles(r).stream().mapToDouble(q -> Vehicles.drive(q).load).sum()) + " kg; every " + r.every + " week" + (r.every == 1 ? "" : "s") + "; purse " + Barter.money(r.purse)
                + (t != null ? "; now " + state(t) : ""), NamedTextColor.GOLD));
        lines.add(line(who(r), NamedTextColor.YELLOW));
        for (Order o : r.orders) lines.add(line("- " + o.text(), NamedTextColor.AQUA));
        if (r.stalls != null) for (var e : r.stalls.entrySet()) lines.add(line("- a stall at " + e.getKey() + " for " + e.getValue() + " day" + (e.getValue() == 1 ? "" : "s"), NamedTextColor.AQUA));
        for (String sc : scout(pl, r)) lines.add(line(sc, NamedTextColor.GREEN));
        for (String l : r.ledger) lines.add(line(l, NamedTextColor.GRAY));
        List<String> types = new ArrayList<>(Production.TYPES.keySet());
        b.add(btn("An order", "sell or buy a row of the store at one of its towns, with your price",
                x -> Menus.ask(x, "An order on " + r.name, "Sell: taken from the base's store when it sets out, sold while a unit fetches at least your price. Buy: while a "
                                + "unit costs at most your price, the purse pays and they can carry it. Prices are worths (a 9 mm round = " + Barter.round() + " now).",
                        List.of(Menus.choice("stop", "At", r.stops), Menus.choice("type", "Type", types),
                                Ui.In.numberRange("tier", Component.text("Tier"), 1, 3).step(1f).initial(1f).width(300).build(),
                                Ui.In.numberRange("rarity", Component.text("Rarity"), 1, 4).step(1f).initial(1f).width(300).build(),
                                Menus.choice("way", "Sell, buy, store or take", List.of("sell", "buy", "store in the warehouse", "take from the warehouse")),
                                Ui.In.numberRange("n", Component.text("How many"), 1, 10000).step(1f).initial(10f).width(300).build(),
                                Ui.In.numberRange("limit", Component.text("Your price a unit (worth)"), 1, 2000).step(1f).initial(10f).width(300).build()),
                        Menus.form("Add it", "into the plan", (v, y) -> {
                            say(y, order(r, v.getText("stop"), v.getText("type"), Math.round(v.getFloat("tier")), Math.round(v.getFloat("rarity")),
                                    v.getText("way").split(" ")[0], Math.round(v.getFloat("n")), Math.round(v.getFloat("limit"))));
                            routePage(pl, y, r);
                        }), y -> routePage(pl, y, r))));
        List<Production.Building> own = Vehicles.all(pl.production);
        if (!own.isEmpty() && base(r) == Crews.home())
            b.add(btn("Vehicles (" + vehicles(r).size() + ")", "carts carry more; when everybody rides and there are no pack animals the caravan goes at the vehicles' pace and drives on past most raiders", x ->
                    Menus.pick(x, "Vehicles on " + r.name, "Choose one to add it or take it off. Their fuel for the whole way comes out of the store as they leave; a motor needs a driver in the group.",
                            own.stream().map(q -> q.id).toList(), id -> (r.vehicles.contains(id) ? "✔ " : "") + pl.production.building(id).name, id -> Vehicles.text(pl.production.building(id)),
                            (y, id) -> { if (!r.vehicles.remove(id)) r.vehicles.add(id); save(); routePage(pl, y, r); }, y -> routePage(pl, y, r))));
        b.add(btn("Hired hands (" + r.hands + ")", "carry " + Math.round(Kit.room(pl, "", null, 1)) + " kg of goods each and guard, " + Barter.money(handDay(r.from)) + " a day each from the purse",
                x -> Menus.ask(x, "Hired hands on " + r.name, "Paid from the purse when it sets out, for the whole way (" + days(r) + " days); as many as it pays.",
                        List.of(Ui.In.numberRange("n", Component.text("Hands"), 0, MAX_HIRED).step(1f).initial((float) r.hands).width(300).build()),
                        Menus.form("Hire them", "each trip", (v, y) -> { r.hands = Math.round(v.getFloat("n")); save(); routePage(pl, y, r); }), y -> routePage(pl, y, r))));
        b.add(btn("A stall", "stay days at a town's market: the customers come to you and pay for starting the trade",
                x -> Menus.ask(x, "A stall on " + r.name, "The caravan stays at the town's market and sells and buys there each day, the customers starting the "
                                + "trade (you gain the " + Talks.INITIATOR + " points they pay); a day at most " + Math.round(100 * STALL_DAY) + " % of the town's market of a kind "
                                + "each way; the days are paid as the road's. 0 days: no stall.",
                        List.of(Menus.choice("stop", "At", r.stops), Ui.In.numberRange("days", Component.text("Days"), 0, MAX_STALL).step(1f).initial(2f).width(300).build()),
                        Menus.form("Set it", "each trip", (v, y) -> { say(y, stall(r, v.getText("stop"), Math.round(v.getFloat("days")))); routePage(pl, y, r); }), y -> routePage(pl, y, r))));
        List<String> powers = new ArrayList<>(List.of("none"));
        for (WorldMap.Kind k : Travel.map.kinds.values()) if (k.key().startsWith("patrol:")) powers.add(k.name());
        b.add(btn("An escort" + (r.escort.isEmpty() ? "" : " (" + r.soldiers + " of " + escortName(r.escort) + ")"), "a power's soldiers, "
                        + (r.escort.isEmpty() ? "each at his own price" : Barter.money(escortDay(r)) + " a day each") + "; that power's patrols and customs let you pass",
                x -> Menus.ask(x, "An escort for " + r.name, "Its soldiers fight as that power's do and ask by it: their skill and kit, the season, how many of theirs you have out already, and your Economy; paid from the purse "
                                + "when it sets out (" + days(r) + " days), as many as it pays.",
                        List.of(Menus.choice("power", "Whose", powers), Ui.In.numberRange("n", Component.text("Soldiers"), 0, MAX_HIRED).step(1f).initial((float) r.soldiers).width(300).build()),
                        Menus.form("Agree it", "each trip", (v, y) -> { say(y, escort(r, v.getText("power"), Math.round(v.getFloat("n")), pl.character(y).skill("Economy"))); routePage(pl, y, r); }), y -> routePage(pl, y, r))));
        List<String> leaders = new ArrayList<>(List.of("our own people"));
        for (String s : r.stops) { Deal d = deals.get(s); if (d != null && d.kind.equals("leader")) leaders.add(s); }
        if (leaders.size() > 1 || !r.leader.isEmpty())
            b.add(btn("The leader's people" + (r.leader.isEmpty() ? "" : " (" + r.leader + ")"), "a town you have a deal with sends its people instead of yours: none of yours at risk, the gain is his",
                    x -> Menus.ask(x, "Who goes on " + r.name, "His people trade as a base's traders; what the trip gains above what went out is his.",
                            List.of(Menus.choice("who", "Whose people", leaders)),
                            Menus.form("So be it", "from the next trip", (v, y) -> { r.leader = "our own people".equals(v.getText("who")) ? "" : v.getText("who"); save(); routePage(pl, y, r); }),
                            y -> routePage(pl, y, r))));
        if (!r.orders.isEmpty()) b.add(btn("Drop the last order", r.orders.get(r.orders.size() - 1).text(), x -> { r.orders.remove(r.orders.size() - 1); save(); routePage(pl, x, r); }));
        b.add(btn("Put 9 mm rounds in its purse", "all the 9x19 rounds you carry", x -> {
            int w = Casino.roundsWorth(x);
            if (w > 0 && Casino.takeRounds(x, w)) { r.purse += w; save(); say(x, Barter.money(w) + " into " + r.name + "'s purse."); }
            routePage(pl, x, r);
        }));
        if (t == null && r.purse > 0) b.add(btn("Take its purse", Barter.money(r.purse) + " in 9 mm rounds", x -> { r.purse = Casino.giveRounds(x, r.purse); save(); routePage(pl, x, r); }));
        for (String s : r.stops) {
            Deal d = deals.get(s);
            if (d == null) b.add(btn(s + ": buy direct", "its own produce from the producer, past its leader (untaxed; he may notice)", x -> { say(x, direct(s)); routePage(pl, x, r); }));
            else if (d.kind.equals("direct")) b.add(btn(s + ": the market again", "no more past the leader", x -> { deals.remove(s); save(); routePage(pl, x, r); }));
        }
        List<String> froms = new ArrayList<>(List.of("the base"));
        for (Warehouses.Warehouse w : Warehouses.list) froms.add(w.town);
        if (froms.size() > 1 && t == null)
            b.add(btn("Sets out from: " + (base(r) == Crews.home() ? "the base" : r.from), "a warehouse: its goods and its people's road start there (37th)",
                    x -> Menus.ask(x, "Where " + r.name + " sets out from", "From a warehouse the caravan loads its goods there and brings back what is left there.",
                            List.of(Menus.choice("from", "From", froms)),
                            Menus.form("So be it", "from the next trip", (v, y) -> { r.from = "the base".equals(v.getText("from")) ? "" : v.getText("from"); save(); routePage(pl, y, r); }),
                            y -> routePage(pl, y, r))));
        b.add(btn(r.active ? "Pause it" : "Resume it", r.active ? "it sets out no more until resumed" : "it sets out at its next due time", x -> { r.active = !r.active; save(); routePage(pl, x, r); }));
        if (t == null) b.add(btn("Set out now", "at the next Pass time", x -> { r.since = r.every * WEEK_H; r.active = true; save(); routePage(pl, x, r); }));
        if (t == null) b.add(btn("Give the route up", "its purse to you first", x -> { Casino.giveRounds(x, r.purse); routes.remove(r); save(); menu(pl, x); }));
        Menus.menu(p, "Route: " + r.name, lines, b, x -> menu(pl, x));
    }
}
