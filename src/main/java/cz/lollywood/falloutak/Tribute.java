package cz.lollywood.falloutak;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.line;
import static cz.lollywood.falloutak.Menus.say;
import static cz.lollywood.falloutak.Menus.tellGm;

/**
 * TRIBUTE AND THREAT (Marek 12-13, 32nd, 86e: raiders *"mostly they ask for tribute/protection fee, basically to be given good for free when
 * they are stronger. It is another type of trade. When done by players, it should have a specific rules (both asking for tribute and using
 * threat in trade)"*; the proposal `11-TRADE` §7, RULED 12-14 in the 34th) [the numbers mine, EXAMPLE; the games read: the
 * `game-mechanics-research` skill's `reference/tribute.md`]:
 * <ul>
 *   <li><b>the strength</b>: r = the party's strength (each member's harm before he falls, the crews' measure) as its best Rhetorics shows
 *   it, over theirs; the bluff ×1.5 at Rhetorics 100, the human limit, to ×3.5 at the inhuman 300 (34th);</li>
 *   <li><b>tribute on the road</b> (agreed): under 1 they refuse and pressing it is a fight; 1-2 a toll of 5 % of what they carry; 2-10 a
 *   quarter; 10 and more all of it; the same group again within a week fights;</li>
 *   <li><b>its cost</b> (34th: *"the flat toll or reasonable toll while you protect the road should not lead to reputation change, since
 *   that is not extorting, just paying for a service"*): the toll on ground the party holds costs nothing, elsewhere −2; a quarter −5, all
 *   −10 with their faction; nothing against an ENEMY;</li>
 *   <li><b>threat in trade</b> (34th: *"the same system as for tribute, just used here for Economy points bonus"*): the same tiers as
 *   Economy for this meeting, +25, +50, +100, at the same costs; under 1 they stop dealing;</li>
 *   <li><b>protection</b> (34th: *"With the tax being adjustable - bigger tax bringing less reputation and having bigger obligation"*): a
 *   town at r ≥ 2 over its armed (2.4 % of its people, `01b` §4) pays a tax of its produce each week into the base (a head's produce 21
 *   Food III a week, what it eats: 92nd, Tier I-II food only in famine, as fodder and by ghouls); its reputation a week kept safe +3 at 5 % down to −1 at 25 %; a raid on it must be answered (the party
 *   at the town) within 28 days at 5 %, 14 at 10 %, 7 at 20 %: unanswered, the protection ends and −10.</li>
 * </ul>
 * A faction turning raider (agreed 34th) comes with the society run (TODO 118).
 */
final class Tribute {
    private Tribute() {}

    static final String FILE = "tribute.json";
    static final double TOLL_SHARE = 0.05, QUARTER = 0.25, PROTECT_RATIO = 2, ARMED = 0.024, FOOD_HEAD_WEEK = 21;
    static final int CARRY_HEAD = 30, WINDOW_DAYS_AT_5 = 28;
    static final int[] TAXES = {5, 10, 15, 20, 25};

    /** A town under the players' protection: its tax (%), the week it began, the last week paid, an open raid's week (−1 none). */
    static final class Protection {
        String town = "";
        int tax;
        long since, paidTo, raid = -1;
    }

    /** The groups asked for tribute (kind key → the game week), the towns protected. */
    static final Map<String, Double> asked = new LinkedHashMap<>();
    static final List<Protection> protections = new ArrayList<>();
    static Path file;

    // ------------------------------------------------------------------ the rules (pure)
    /** The bluff: the party's best Rhetorics shows them more strength than it has; ×1.5 at 100, ×3.5 at 300. */
    static double bluff(double rhetorics) {
        double r = Math.max(0, rhetorics);
        return r <= 100 ? 1 + r / 200 : 1.5 + Math.min(200, r - 100) / 100;
    }

    /** The ratio: the party's strength as its Rhetorics shows it, over theirs. */
    static double ratio(double mine, double rhetorics, double theirs) { return theirs <= 0 ? 100 : mine * bluff(rhetorics) / theirs; }

    /** What they yield at a ratio: nothing under 1, a toll of 5 % to 2, a quarter to 10, all from 10. */
    static double share(double r) { return r < 1 ? 0 : r < 2 ? TOLL_SHARE : r < 10 ? QUARTER : 1; }

    /** The reputation it costs with their faction: a toll on held ground nothing, elsewhere −2; a quarter −5; all −10; an ENEMY nothing. */
    static int cost(double share, boolean held, int reputation) {
        if (share <= 0 || reputation <= Reputation.ENEMY) return 0;
        if (share <= TOLL_SHARE) return held ? 0 : -2;
        return share < 1 ? -5 : -10;
    }

    /** A threat in trade: Economy for this meeting by the same tiers. */
    static int threatBonus(double r) { return r < 1 ? 0 : r < 2 ? 25 : r < 10 ? 50 : 100; }

    /** A protected town's reputation a week kept safe: +3 at 5 %, +2 at 10 %, +1 at 15 %, 0 at 20 %, −1 at 25 %. */
    static int repWeek(int tax) { return Math.round((20 - tax) / 5f); }

    /** The days to answer a raid on a protected town: 28 at 5 %, 14 at 10 %, 7 at 20 %. */
    static double window(int tax) { return WINDOW_DAYS_AT_5 * 5.0 / Math.max(1, tax); }

    // ------------------------------------------------------------------ the strengths
    static double strength(FalloutakPlugin pl, List<Player> party) {
        double s = 0;
        for (Player q : party) { Character c = pl.character(q); if (c != null && !c.dead) s += Crews.harm(c, null); }
        return s;
    }

    static double rhetorics(FalloutakPlugin pl, List<Player> party) {
        double b = 0;
        for (Player q : party) { Character c = pl.character(q); if (c != null && !c.dead) b = Math.max(b, c.skill("Rhetorics") + (Laurels.has(c, "little-putin") ? Capers.IRON : 0)); }
        return b;
    }

    /** The ratio of the party over a meeting (its count of its kind's figures, with the dice the crews' fights roll). */
    static double ratio(FalloutakPlugin pl, Player p, Travel.Met m, Random rnd) {
        List<Player> party = Travel.party(p);
        return ratio(strength(pl, party), rhetorics(pl, party), Crews.harm(m.e, rnd));
    }

    /** What a meeting carries: traders their stock's worth, anyone else {@value #CARRY_HEAD} a head. */
    static int carried(FalloutakPlugin pl, Travel.Met m) {
        if (m.e.type().equals("trade")) {
            if (Talks.tradingWith != m) { Talks.tradingWith = m; Talks.bartered = false; Talks.threat = 0; Talks.stock(new Random(pl.rnd.nextLong())); }
            return Talks.stockWorth;
        }
        return CARRY_HEAD * m.e.count();
    }

    static boolean held() {
        if (Travel.map == null || Double.isNaN(Travel.pi) || Double.isNaN(Travel.pj)) return false;
        return Travel.safeAt((int) Math.floor(Travel.pi), (int) Math.floor(Travel.pj), Travel.today);
    }

    // ------------------------------------------------------------------ tribute on the road
    /** The demand's page: their strength against yours, what they would yield, its cost. */
    static void menu(FalloutakPlugin pl, Player p, Travel.Met m) {
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        double r = ratio(pl, p, m, new Random(m.hashCode()));   // the same reading while the page is open
        double sh = share(r);
        int worth = (int) Math.round(sh * carried(pl, m));
        int c = cost(sh, held(), Reputation.of(m.e.kind().key()));
        lines.add(line(m.e.text() + ": your strength as your best speaker shows it, " + Txt.f(Math.round(r * 10) / 10.0) + " times theirs.", NamedTextColor.GOLD));
        lines.add(line(sh == 0 ? "They would refuse: pressing it is a fight." : "They would yield " + (sh == 1 ? "all they carry" : sh == QUARTER ? "a quarter of what they carry"
                : "a toll, " + Math.round(100 * sh) + " % of what they carry") + ": " + Barter.money(worth) + (c == 0 ? ", at no cost with them" + (held() && sh == TOLL_SHARE ? " (your road: a service)" : "")
                : ", their reputation " + c) + ".", sh == 0 ? NamedTextColor.RED : NamedTextColor.YELLOW));
        if (asked.containsKey(m.e.kind().key()) && Barter.week() - asked.get(m.e.kind().key()) < 1)
            lines.add(line("You asked them within the week: asked again, they fight.", NamedTextColor.RED));
        b.add(btn(sh == 0 ? "Press it" : "Demand it", sh == 0 ? "a fight, they first" : "they pay in 9 mm rounds", x -> {
            say(x, demand(pl, x, m, r));
            if (Travel.scene.contains(m) && !m.hostile()) menu(pl, x, m); else Travel.menu(pl, x);
        }));
        b.add(btn("Leave it", "back to the road", x -> Travel.menu(pl, x)));
        Menus.menu(p, "Tribute: " + m.e.kind().name(), lines, b, x -> Travel.menu(pl, x));
    }

    /** The demand at a ratio: paid, refused into a fight, or a fight when asked again within the week. */
    static String demand(FalloutakPlugin pl, Player p, Travel.Met m, double r) {
        String key = m.e.kind().key();
        double wk = Barter.week();
        Double last = asked.get(key);
        if ((last != null && wk - last < 1) || share(r) == 0) {
            tellGm("tribute: " + p.getName() + "'s party pressed " + m.e.kind().name() + " (" + Txt.f(Math.round(r * 10) / 10.0) + "x): a fight");
            return (share(r) == 0 ? "They refuse." : "Asked again within the week, they will not pay.") + " " + Talks.turnHostile(pl, p, m, true);
        }
        double sh = share(r);
        int worth = (int) Math.round(sh * carried(pl, m));
        if (sh <= TOLL_SHARE) worth = Diplomacy.charge(Diplomacy.US, key, worth, carried(pl, m));   // 06c §2: a trade pact's toll share or tax
        int c = cost(sh, held(), Reputation.of(key));
        asked.put(key, wk);
        if (sh > TOLL_SHARE) for (Diplomacy.Treaty t : Diplomacy.treaties(Diplomacy.US, key))   // goods seized from a trade partner
            if (t.kind.equals("trade")) for (String l : Diplomacy.breakTreaty(t, Diplomacy.US, "its goods seized")) tellGm("diplomacy: " + l);
        save();
        Casino.giveRounds(p, worth);
        Travel.scene.remove(m);
        if (Talks.tradingWith == m) { Talks.tradingWith = null; Talks.wares.clear(); }
        String rep = c == 0 ? "" : " " + Reputation.change(key, c, "tribute: " + (sh == 1 ? "all they carried" : sh == QUARTER ? "a quarter" : "a toll"), p.getName());
        if (c < 0 && key.equals("traders")) for (String l : Abroad.classDeed(Diplomacy.US, "traders", c, "traders robbed on the road")) tellGm("diplomacy: " + l);   // 06c §1
        tellGm("tribute: " + p.getName() + "'s party took " + Barter.money(worth) + " of " + m.e.kind().name() + " (" + Txt.f(Math.round(r * 10) / 10.0) + "x)");
        return "They pay " + Barter.money(worth) + " and go their way." + rep;
    }

    // ------------------------------------------------------------------ threat in trade
    /** A threat in the barter: Economy for this meeting by the tiers, at the same cost; too weak, they stop dealing. */
    static String threaten(FalloutakPlugin pl, Player p, Travel.Met m) {
        if (Talks.threat > 0) return "! you have leaned on them already";
        return threatenAt(p, m, ratio(pl, p, m, new Random(m.hashCode())));
    }

    static String threatenAt(Player p, Travel.Met m, double r) {
        String key = m.e.kind().key();
        int bonus = threatBonus(r) + (threatBonus(r) > 0 ? Genes.threaten(Menus.pl == null ? null : Menus.pl.character(p)) : 0);   // TODO 269: horns and red skin
        if (bonus == 0 && r > 1 && Menus.pl != null && Menus.pl.character(p).has("Asshole")) bonus = 25;   // TODO 59: whoever is weaker always gives way to him
        if (bonus == 0) {
            Talks.broke = true;
            String rep = Reputation.change(key, -2, "a threat in trade, not believed", p.getName());
            return "They do not believe you (" + Txt.f(Math.round(r * 10) / 10.0) + "x): they will not deal with you now. " + rep;
        }
        Talks.threat = bonus;
        double sh = bonus == 25 ? TOLL_SHARE : bonus == 50 ? QUARTER : 1;
        int c = cost(sh, false, Reputation.of(key));
        String rep = c == 0 ? "" : " " + Reputation.change(key, c, "a threat in trade", p.getName());
        tellGm("tribute: " + p.getName() + " leaned on " + m.e.kind().name() + " in trade (Economy +" + bonus + ")");
        return "They give way (" + Txt.f(Math.round(r * 10) / 10.0) + "x): Economy +" + bonus + " in this deal." + rep;
    }

    // ------------------------------------------------------------------ protection
    static Protection protection(String town) { for (Protection x : protections) if (x.town.equals(town)) return x; return null; }

    /** The strength of a town's own armed: 2.4 % of its people as the towns' patrols (any patrol where the map has none). */
    static double townStrength(String town, Random rnd) {
        if (Travel.map == null) return 0;
        WorldMap.Kind k = Travel.map.kinds.get("patrol:towns");
        if (k == null) for (WorldMap.Kind x : Travel.map.kinds.values()) if (x.key().startsWith("patrol:")) { k = x; break; }
        if (k == null) return 0;
        int n = (int) Math.max(1, Math.round(Barter.people(town) * ARMED));
        return Crews.harm(new WorldMap.Encounter(k, "talk", n), rnd);
    }

    /** The town's protection at a tax, in person: the party at r ≥ {@value #PROTECT_RATIO} over its armed. */
    static String protect(FalloutakPlugin pl, Player p, String town, int tax) {
        if (protection(town) != null) return "! " + town + " is under your protection already";
        List<Player> party = Travel.party(p);
        return protectAt(town, tax, ratio(strength(pl, party), rhetorics(pl, party), townStrength(town, new Random(town.hashCode()))));
    }

    static String protectAt(String town, int tax, double r) {
        if (protection(town) != null) return "! " + town + " is under your protection already";
        if (r < PROTECT_RATIO) return "! " + town + " will not pay you: your strength as it sees it is " + Txt.f(Math.round(r * 10) / 10.0) + " times its armed, "
                + Txt.f(PROTECT_RATIO) + " needed";
        Protection x = new Protection();
        x.town = town; x.tax = tax; x.since = (long) Math.floor(Barter.week()); x.paidTo = x.since;
        protections.add(x);
        save();
        tellGm("tribute: " + town + " under the players' protection for " + tax + " % of its produce");
        return town + " is under your protection: " + tax + " % of its produce each week into the base; a raid on it must be answered within "
                + Txt.f(Math.round(window(tax) * 10) / 10.0) + " days; " + (repWeek(tax) >= 0 ? "+" : "") + repWeek(tax) + " reputation a week it is kept safe.";
    }

    static String release(String town) {
        Protection x = protection(town);
        if (x == null) return "! " + town + " is not under your protection";
        protections.remove(x);
        save();
        return town + " is no longer under your protection.";
    }

    /** The town's faction key for its reputation. */
    static String townKey(String town) { return "town:" + town; }

    /** The weeks since each protection was last paid: its tax into the base, its reputation, its raids and their answer. */
    static List<String> tick(FalloutakPlugin pl) {
        List<String> out = new ArrayList<>();
        if (Travel.map == null || protections.isEmpty()) return out;
        long now = (long) Math.floor(Barter.week());
        List<String> towns = new ArrayList<>();
        for (WorldMap.Place q : Travel.map.places) if (q.kind().equals("town")) towns.add(q.name());
        answer();
        for (Protection x : new ArrayList<>(protections)) {
            for (long w = x.paidTo + 1; w <= now; w++) {
                if (x.raid >= 0 && (w - x.raid) * 7 > window(x.tax)) {
                    protections.remove(x);
                    out.add(x.town + ": a raid left unanswered; it pays you no more. " + Reputation.change(townKey(x.town), -10, "a raid under your protection, unanswered", "the world"));
                    break;
                }
                for (Object[] e : Barter.eventsOf(w, towns))
                    if (e[0].equals(x.town) && Barter.CAUSES.get((int) e[1]).name().equals("a raid") && x.raid < 0) { x.raid = w; out.add(x.town + " was raided: answer it within " + Txt.f(Math.round(window(x.tax) * 10) / 10.0) + " days"); }
                int food = (int) Math.round(Barter.people(x.town) * FOOD_HEAD_WEEK * x.tax / 100.0);
                if (pl != null && pl.base != null) pl.base.addUnits("Food", 3, 1, food);
                if (x.raid < 0 && repWeek(x.tax) != 0) Reputation.change(townKey(x.town), repWeek(x.tax), "a week under your protection at " + x.tax + " %", "the world");
                out.add(x.town + " paid " + food + " Food III (" + x.tax + " %)");
                x.paidTo = w;
            }
        }
        save();
        for (String s : out) tellGm("protection: " + s);
        return out;
    }

    /** The party at a protected town answers its open raid. */
    static void answer() {
        if (Travel.map == null || Double.isNaN(Travel.pi) || Double.isNaN(Travel.pj)) return;
        for (Protection x : protections) {
            if (x.raid < 0) continue;
            WorldMap.Place q = Travel.map.place(x.town);
            if (q != null && Travel.map.km(Travel.pi, Travel.pj, q.i() + 0.5, q.j() + 0.5) <= Barter.MARKET_KM) {
                x.raid = -1;
                tellGm("protection: the players answered the raid on " + x.town);
                save();
            }
        }
    }

    /** The town's page: under protection or not, the taxes to offer. */
    static void townMenu(FalloutakPlugin pl, Player p, String town) {
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        Protection x = protection(town);
        if (x != null) {
            lines.add(line(town + " is under your protection: " + x.tax + " % of its produce a week" + (x.raid >= 0 ? "; a RAID waits for your answer" : "") + ".", NamedTextColor.GREEN));
            b.add(btn("End the protection", "it pays no more; you owe it nothing", y -> { say(y, release(town)); townMenu(pl, y, town); }));
        } else {
            lines.add(line("Protection for " + town + " (" + (int) Barter.people(town) + " people): a tax of its produce each week; the bigger the tax, the less they like you and the sooner you "
                    + "must answer a raid. Your strength as your best speaker shows it must be " + Txt.f(PROTECT_RATIO) + " times its armed.", NamedTextColor.GRAY));
            for (int t : TAXES)
                b.add(btn(t + " %", (repWeek(t) >= 0 ? "+" : "") + repWeek(t) + " reputation a safe week; a raid answered within " + Txt.f(Math.round(window(t) * 10) / 10.0) + " days",
                        y -> { say(y, protect(pl, y, town, t)); townMenu(pl, y, town); }));
        }
        Menus.menu(p, "Protection: " + town, lines, b, y -> Travel.menu(pl, y));
    }

    // ------------------------------------------------------------------ the file
    static void load(Path folder) {
        file = folder.resolve(FILE);
        asked.clear(); protections.clear();
        if (!Files.exists(file)) return;
        try {
            JsonObject o = new Gson().fromJson(Files.readString(file, StandardCharsets.UTF_8), JsonObject.class);
            if (o.has("asked")) for (var e : o.getAsJsonObject("asked").entrySet()) asked.put(e.getKey(), e.getValue().getAsDouble());
            if (o.has("protections")) for (Protection x : new Gson().fromJson(o.get("protections"), Protection[].class)) protections.add(x);
        } catch (Exception e) { tellGm("tribute: " + FILE + " unreadable: " + e.getMessage()); }
    }

    static void save() {
        if (file == null) return;
        JsonObject o = new JsonObject();
        o.add("asked", new Gson().toJsonTree(asked));
        o.add("protections", new Gson().toJsonTree(protections));
        try { Files.writeString(file, new GsonBuilder().setPrettyPrinting().create().toJson(o), StandardCharsets.UTF_8); } catch (Exception ignored) { }
    }
}
