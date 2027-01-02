package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.line;
import static cz.lollywood.falloutak.Menus.say;
import static cz.lollywood.falloutak.Menus.tellGm;

/**
 * Part 9d round 3 (Marek 11-23): *"for groups like raiders and others, where you can negotiate, there should be third option to speak with
 * them, which gives bonus to negotiation (since we have seen them first)."* · *"talks or trades as menus - please continue with that."*
 * The talks and the trade of a world-map scene [every form and number here mine, EXAMPLE; trade and money are their own part, RULED
 * in part 7 §10, so this barter is a stand-in until that part is ruled]:
 * <ul>
 *   <li><b>A hostile group seen first can be talked to ON THE BATTLE MAP</b> (round 4, Marek 11-24: *"the talking should already start on
 *   the battle map, so players should have chance to get into positions at least. Failure happens during that. Only one of players
 *   talks (selectable). Also, players can attack during the fight to get slight advantage."* · the balance *"yes"*): the chosen
 *   speaker's Rhetorics against {@value #COSTLY}, eased by what the moment brings; Negotiator retries a failed check once (02c); the talk
 *   lasts {@link Battle#TALK_ROUNDS} rounds while the party moves into position; talked down = resolved without killing = its full
 *   kill XP (06b §3); a failed talk goes wrong in one of its rounds and they shoot first; an attack in it catches them off guard
 *   ({@link Battle.Talk}).</li>
 *   <li><b>A raider group or a band that comes to talk wants a TOLL</b>: pay it in goods (10 a person in the party, at what they would
 *   pay for them), talk your way out (Rhetorics {@value #COSTLY}; the check's XP), or refuse (they turn hostile).</li>
 *   <li><b>A patrol brings NEWS</b>: the nearest raider base within 15 km of the party, its group, the way and the distance; A HIDDEN
 *   CAMP only for pay (goods worth {@link #NEWS_PRICE}), a good word (Rhetorics {@value #ASK}) or after a barter with traders
 *   (round 4, Marek 11-24: *"seems fine, if barter is done/information is paid or there is successful speech check."*).</li>
 *   <li><b>Traders BARTER</b> (TODO 112: on Fallout 2's barter screen, {@link Barter}): their wares (tier I-II, drawn for the scene), an
 *   item worth 10 x 3^(tier − 1) x rarity; by the clicking player's Economy over its whole range (19th: *"please take into consideration
 *   how Economy level changes prices"*) they sell at x (1.5 − Economy / 600) and buy at x (0.5 + Economy / 600), both at x 1 at 300, the
 *   skill's top [mine, EXAMPLE]; your offer for theirs when it is worth as much, and they give no change.</li>
 * </ul>
 */
final class Talks {
    private Talks() {}

    /** 93's worths by the work (`data/worths.json`, see {@link #value(String, int, int)}): declared first, the constants below read them. */
    static final Map<String, Double> WORTHS = new java.util.HashMap<>();   // A9: decimals (a split row's finer unit, ~1.5-20)
    /** The rows the few holders sell as an oligopoly (75th) and their price over cost (`worths.json` "markups"); declared before any
     *  static field whose initialiser loads the worths ({@link #TOLL_A_HEAD}). */
    static final Map<String, Double> MARKUPS = new java.util.HashMap<>();
    static double K = 0;
    /** 160 (Marek 12-17: *"the price should be dynamic"*): the rounds' worths by the years since day D (`data/money.json`, written by
     *  `_tools/fallout_resources_sim.py --json`: the raiders mint the reman from year 1, so it buys ~4 x its worth at the start and its
     *  worth by year 5; the better rounds by their kills and the gun's wear); a row it holds overrides `worths.json`'s. */
    static double[] MONEY_YEARS = new double[0];
    static final Map<String, int[]> MONEY = new java.util.HashMap<>();
    /** 296 (the 284th: "... and then use that to get the value for people in the tiny location at specific time"): what the arms' parts are worth by the years since day D ({@code worths.json} "by_year": the guns outlast the people, so they
     *  get cheaper); the hours a gun's seller puts into it (found, mended, tried, vouched for: the 285th's "service in buying well conditioned gun"). */
    static double[] WORTH_YEARS = new double[0];
    static final Map<String, double[]> BY_YEAR = new java.util.HashMap<>();
    static double SERVICE = 0;

    static final int NEWS_KM = 15;
    /** A toll a head, the price of news: an hour's work each (93's scale) [mine]. */
    static final int TOLL_A_HEAD = hours(1), NEWS_PRICE = hours(1);

    /** Who can talk: the people (raiders, bands, patrols, traders), not the creatures nor the robots (TODO 28); a kind of the dens met
     *  in peace as people (TODO 77, the Mývalové: round 8 *"an NPC people"*, *"negotiable"*; their peace a trade, not a sight) talks too. */
    static boolean talks(WorldMap.Kind k) {
        return !k.key().startsWith("robot:") && (!k.key().startsWith("creature:") || k.people());
    }

    /**
     * TODO 77 (`09d` §1): the creatures that talk. Every wolf pack through its ALPHA (Marek 11-22: *"there are several sapient wolf
     * alphas leading packs - a bit like warewolves. Much more dangerous in how they use the pack strategically, but you can actually
     * negotiate with them."*; the kind is the alphas' packs); a Jóžin group only when one of it is not feral (Marek 11-23: *"some of
     * them may not be feral, but most are insane"*): {@link #LUCID_SHARE} of the meetings [mine, EXAMPLE]. Never the robots.
     */
    static boolean talks(Travel.Met m) { return talks(m.e.kind()) || alphaKind(m.e.kind()) || jozinKind(m.e.kind()) && m.lucid; }

    static final double LUCID_SHARE = 0.2;

    static boolean alphaKind(WorldMap.Kind k) { return k.key().equals("creature:wolves"); }

    static boolean jozinKind(WorldMap.Kind k) { return k.key().startsWith("creature:jozin"); }

    static boolean raiderKind(WorldMap.Kind k) { return k.key().startsWith("raiders:") || k.key().equals("bands"); }

    /** The talks' dice (a test may fix them). */
    static Random dice;

    static Random rnd(FalloutakPlugin pl) { return dice != null ? dice : pl.rnd; }

    /**
     * TODO 62 (RULED 11-29: *"should be check with difficulty. Roll just under that."*): what is asked sets the difficulty on the game's scale (Marek 12-30: *"25 is trivial check, 50 in normal, 75 is expert, 100 is human
     * maximum and anything above is inhuman skill level"*): a word for word's sake (news kept back, an inn's supper) {@value #ASK}; what costs them something, a toll let go or a fight they came for, {@value #COSTLY} [which is which mine];
     * what the moment brings (a bribe, a name, looks, music) is taken off it. Rhetorics at it is sure, below it a roll ({@link Try}'s law).
     */
    static final int ASK = 50, COSTLY = 75;

    static int need(int asked, int bonus) { return Math.max(5, asked - bonus); }

    static double chance(Character c, int asked, int bonus) { return c.has("Asshole") ? 0 : Rules.criticalChance(Math.round(c.skill("Rhetorics")), need(asked, bonus)); }

    /** What a talk's button says. */
    static String odds(Character c, int asked, int bonus) { return "Rhetorics " + Math.round(c.skill("Rhetorics")) + " against " + need(asked, bonus) + ": " + (Rules.sure(chance(c, asked, bonus)) ? "sure, no roll" : "a roll at " + Math.round(chance(c, asked, bonus)) + " %"); }

    /** The speaker's word against its difficulty, and whether he made it (Negotiator: a second try with a new argument); {@code roll} 0: sure. */
    record Check(int skill, int need, int chance, int roll, int roll2, boolean ok) {
        String text() { return "Rhetorics " + skill + " against " + need + (roll == 0 ? ", sure" : ": a roll at " + chance + " %, rolled " + roll + (roll2 > 0 ? ", Negotiator's second try " + roll2 : "")) + (ok ? ": success" : ": failure"); }
        /** A passed check pays its difficulty (02 §3). */
        long xp() { return Rules.checkXp(need, false); }
    }

    static Check check(Character c, int asked, int bonus, Random rnd) {
        int sk = (int) Math.round(c.skill("Rhetorics"));
        if (c.has("Asshole")) return new Check(sk, need(asked, bonus), 0, 100, 0, false);   // TODO 59: he can never persuade
        int[] armed = Laurels.talkRoll(c);   // a fate point, the average, the best there is
        int need = need(asked, bonus + armed[0]);
        double ch = Rules.criticalChance(sk, need);
        int chance = (int) Math.round(ch);
        if (Rules.sure(ch)) return new Check(sk, need, 100, 0, 0, true);
        int r1 = armed[1] > 0 ? armed[1] : rnd.nextInt(100) + 1, r2 = 0;
        boolean ok = r1 <= ch;
        if (!ok && c.hasPerk("Negotiator")) { r2 = rnd.nextInt(100) + 1; ok = r2 <= ch; }
        if (!ok) ok = Feats.breaks(c);   // the 212th
        return new Check(sk, need, chance, r1, r2, ok);
    }

    // ------------------------------------------------------------------ a hostile group seen first
    /** Who speaks for the party (round 4: *"Only one of players talks (selectable)"*): each one's chance. */
    static void speakerMenu(FalloutakPlugin pl, Player p, Travel.Met m) {
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        lines.add(line("Who speaks to " + m.e.kind().name() + "? The talk is on the battle map: " + Battle.TALK_ROUNDS + " rounds in which the rest of you get into "
                + "position. An attack breaks it and catches them off guard; it can also go wrong, and then they shoot first.", NamedTextColor.GOLD));
        String guns = Peoples.shows(m.e.kind().key(), m.e.count(), Travel.years(), Travel.party(p).stream().mapToDouble(q -> pl.character(q).skill("Guns")).max().orElse(0));
        if (!guns.isEmpty()) lines.add(line(guns, NamedTextColor.WHITE));
        for (Player q : Travel.party(p)) {
            Character c = pl.character(q);
            int bonus = Bribe.held(c, Bribe.talk(m)) + Achievements.talkBonus(c, m.e.kind().key());
            double ch = chance(c, COSTLY, bonus);
            b.add(btn(q.getName() + " speaks (" + (Rules.sure(ch) ? "sure" : Math.round(ch) + " %") + (c.hasPerk("Negotiator") ? ", Negotiator" : "") + ")", "Rhetorics " + Math.round(c.skill("Rhetorics")) + " against " + need(COSTLY, bonus)
                    + " (they came to fight: an expert's " + COSTLY + "; eased by:" + (Standing.rhetorics(c, m.e.kind().key()) != 0 ? " " + Battle.sign(Standing.rhetorics(c, m.e.kind().key())) + " your name with them" : "")
                    + (Peoples.taste(c, m.e.kind().key()) == 0 ? "" : " " + Battle.sign(Peoples.taste(c, m.e.kind().key())) + (Peoples.taste(c, m.e.kind().key()) > 0 ? " they like how you look" : " they do not like how you look"))
                    + (Peoples.bluff(c, m.e.kind().key()) > 0 ? " +" + Peoples.BLUFF + " you see their empty guns" : "") + (Peoples.eased(m.e.kind().key()) > 0 ? " +" + Peoples.EASED + " they have what they wanted" : "") + (bonus == 0 ? " nothing" : "") + ")", x -> say(x, parley(pl, x, m, q))));
        }
        Bribe.button(pl, p, Bribe.talk(m), "them", !m.e.kind().people(), lines, b, x -> speakerMenu(pl, x, m));   // thrown over with the first word
        Menus.menu(p, "Talk to " + m.e.kind().name(), lines, b, x -> Travel.menu(pl, x));
    }

    static String parley(FalloutakPlugin pl, Player p, Travel.Met m) { return parley(pl, p, m, p); }

    /** The talk with a hostile group the party saw first, on the battle map: the speaker's check now, its outcome in its rounds. */
    static String parley(FalloutakPlugin pl, Player p, Travel.Met m, Player speaker) {
        if (!m.hostile() || !m.seen || !talks(m)) return "! you cannot talk to them";
        Character sc = pl.character(speaker);
        if (Capers.loaded(speaker, sc, "the talk with " + m.e.kind().name() + "; Rhetorics", (int) Math.round(sc.skill("Rhetorics")), () -> Menus.say(p, parley(pl, p, m, speaker)))) return "The GM sets this roll.";   // the 236th
        Check k = check(sc, COSTLY, Bribe.spend(sc, Bribe.talk(m)) + Achievements.talkBonus(sc, m.e.kind().key()), rnd(pl));   // TODO 114: Charismatic, The Orc Question
        Achievements.met(sc, m.e.kind().key());
        int failAt = k.ok() ? 0 : 1 + rnd(pl).nextInt(Battle.TALK_ROUNDS);
        Battle.Talk t = new Battle.Talk(speaker.getUniqueId(), speaker.getName(), m.e.kind().name(), k.text(), failAt);
        t.beasts = !m.e.kind().people();   // TODO 77: an alpha's pack, a lucid Jóžin's group
        tellGm("travel: " + speaker.getName() + " talks to " + m.e.kind().name() + " (" + k.text() + (k.ok() ? "" : "; it goes wrong in round " + failAt) + ")");
        return Travel.battleMap(pl, p, Arena.Mode.TALK, t, m.e.kind().key());
    }

    // ------------------------------------------------------------------ a peaceful talk
    /** The toll paid so far in this scene (by value); what was paid toward a patrol's price for the hidden camps. */
    static int paid, newsPaid;

    static int toll(Player p) { return TOLL_A_HEAD * Travel.party(p).size(); }

    /** As agreed with them ({@link Diplomacy#tollShare}). */
    static int toll(Player p, String f) { return (int) Math.round(toll(p) * Diplomacy.tollShare(f)); }

    /** What these want of him: whatever came into their heads (the 242nd; {@link Tolls}), of friends never more than the fair hour a head. */
    static int toll(Player p, Travel.Met m) {
        if (m.tollHours < 0) { m.tollHours = Tolls.hours(Tolls.dice); m.tollWhy = Tolls.why(Tolls.dice); }
        double h = Reputation.of(m.e.kind().key()) >= Reputation.FRIENDLY ? Math.min(1, m.tollHours) : m.tollHours;
        return (int) Math.round(toll(p, m.e.kind().key()) * h);
    }

    /** A peaceful talk's menu: a toll (raiders, bands) or news (patrols); traders go to the barter. */
    static void talkMenu(FalloutakPlugin pl, Player p, Travel.Met m) {
        if (m.e.type().equals("trade")) { tradeMenu(pl, p, m); return; }
        Achievements.remind(pl, p, "talk");   // TODO 102
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        lines.add(line(m.e.text(), NamedTextColor.GOLD));
        String known = Standing.known(pl.character(p), m.e.kind().key(), false);
        if (!known.isEmpty()) lines.add(line(known, NamedTextColor.GREEN));
        Standing.button(b, pl, p, m.e.kind().key(), x -> talkMenu(pl, x, m));
        if (m.asOwn) lines.add(line("They take you for their own (your disguise): no toll, the road is open.", NamedTextColor.GREEN));   // the 170th
        else if (raiderKind(m.e.kind()) && toll(p, m) <= 0) {
            lines.add(line(toll(p, m.e.kind().key()) <= 0 ? "They know you and step aside: no toll on this road any more." : "They look you over, shrug and wave you through: no toll today.", NamedTextColor.GREEN));
            b.add(btn("Walk on", "nothing more", x -> { Travel.scene.remove(m); paid = 0; Travel.menu(pl, x); }));
        }
        else if (raiderKind(m.e.kind())) {
            int toll = toll(p, m);
            lines.add(line("They block the way and want a toll: goods worth " + toll + " (" + Math.round(1.0 * toll / Math.max(1, Travel.party(p).size())) + " a head), " + m.tollWhy + "; at what they would pay. Paid so far: " + paid + ".", NamedTextColor.YELLOW));
            for (Map.Entry<String, int[]> e : sellable(p).entrySet()) {
                int v = takenAt(e.getKey(), pl.character(p), firstCond(p, e.getKey()));   // 162 (a): the one he would give, at its condition
                b.add(btn("Give: " + name(e.getKey()) + " (" + v + ")", "one of " + e.getValue()[2] + " you carry, toward the toll", x -> {
                    double got = takeOne(x, e.getKey(), null);
                    if (got >= 0) paid += takenAt(e.getKey(), pl.character(x), got);
                    if (paid >= toll(x, m)) { say(x, "The toll is paid (" + paid + "): they step aside."); tellGm("travel: " + x.getName() + " paid the toll to " + m.e.kind().name()); Travel.scene.remove(m); paid = 0; Travel.menu(pl, x); }
                    else talkMenu(pl, x, m);
                }));
            }
            Bribe.button(pl, p, Bribe.talk(m), "them", lines, b, x -> talkMenu(pl, x, m));
            b.add(btn("Talk your way out", odds(pl.character(p), COSTLY, Bribe.held(pl.character(p), Bribe.talk(m)) + Achievements.talkBonus(pl.character(p), m.e.kind().key())) + "; failed, they turn hostile", x -> {
                Check k = check(pl.character(x), COSTLY, Bribe.spend(pl.character(x), Bribe.talk(m)) + Achievements.talkBonus(pl.character(x), m.e.kind().key()), rnd(pl));
                Achievements.met(pl.character(x), m.e.kind().key());
                if (k.ok()) {
                    String r = pl.roster.award(x, k.xp(), "a toll talked away (the check, difficulty " + k.need() + ")");
                    Travel.scene.remove(m); paid = 0;
                    say(x, "No toll (" + k.text() + "): they let you through. " + r);
                    Travel.menu(pl, x);
                } else { say(x, "They will not have it (" + k.text() + ")."); say(x, turnHostile(pl, x, m)); }
            }));
            b.add(btn("Refuse and walk on", "they turn hostile", x -> say(x, turnHostile(pl, x, m))));
        } else {
            lines.add(line("They stop to talk: news of the roads. What they know of hidden camps costs goods worth " + NEWS_PRICE + " (paid so far: " + newsPaid
                    + "), or a good word.", NamedTextColor.YELLOW));
            Bribe.button(pl, p, Bribe.talk(m), "them", lines, b, x -> talkMenu(pl, x, m));
            b.add(btn("Hear their news", "what they say freely of the raiders near here (no hidden camps)", x -> { say(x, news(false)); Travel.scene.remove(m); newsPaid = 0; Travel.menu(pl, x); }));
            b.add(btn("Ask about hidden camps", odds(pl.character(p), ASK, Bribe.held(pl.character(p), Bribe.talk(m)) + Achievements.talkBonus(pl.character(p), m.e.kind().key())) + "; failed, they say only the free news", x -> {
                Check k = check(pl.character(x), ASK, Bribe.spend(pl.character(x), Bribe.talk(m)) + Achievements.talkBonus(pl.character(x), m.e.kind().key()), rnd(pl));
                Achievements.met(pl.character(x), m.e.kind().key());
                if (k.ok()) say(x, "They tell you more (" + k.text() + "): " + news(true) + " " + pl.roster.award(x, k.xp(), "news talked out of a patrol (the check, difficulty " + k.need() + ")"));
                else say(x, "They will not say more (" + k.text() + "): " + news(false));
                Travel.scene.remove(m); newsPaid = 0; Travel.menu(pl, x);
            }));
            for (Map.Entry<String, int[]> e : sellable(p).entrySet()) {
                int v = takenAt(e.getKey(), pl.character(p), firstCond(p, e.getKey()));   // 162 (a): the one he would give, at its condition
                if (v <= 0) continue;
                b.add(btn("Pay: " + name(e.getKey()) + " (" + v + ")", "one of " + e.getValue()[2] + " you carry, toward their price for the hidden camps", x -> {
                    double got = takeOne(x, e.getKey(), null);
                    if (got >= 0) newsPaid += takenAt(e.getKey(), pl.character(x), got);
                    if (newsPaid >= NEWS_PRICE) { say(x, "Paid (" + newsPaid + "): " + news(true)); Travel.scene.remove(m); newsPaid = 0; Travel.menu(pl, x); }
                    else talkMenu(pl, x, m);
                }));
            }
            b.add(btn("Part ways", "nothing more", x -> { Travel.scene.remove(m); newsPaid = 0; Travel.menu(pl, x); }));
        }
        Menus.menu(p, "Talk: " + m.e.kind().name(), lines, b, x -> Travel.menu(pl, x));
    }

    /** A peaceful meeting gone hostile: it fights now, on the battle map, they first. */
    static String turnHostile(FalloutakPlugin pl, Player p, Travel.Met m) { return turnHostile(pl, p, m, false); }

    /** They turn on the party: their attack (a toll refused), or ours ({@code ours}: tribute pressed), the treaties it breaks (`06c` §2-§3). */
    static String turnHostile(FalloutakPlugin pl, Player p, Travel.Met m, boolean ours) {
        int k = Travel.scene.indexOf(m);
        if (k < 0) return "! they are gone";
        String key = m.e.kind().key();
        for (String l : ours ? Diplomacy.attack(Diplomacy.US, key, "on the road") : Diplomacy.attack(key, Diplomacy.US, "on the road")) tellGm("diplomacy: " + l);
        Travel.scene.set(k, new Travel.Met(new WorldMap.Encounter(m.e.kind(), "fight", m.e.count()), true));
        paid = 0;
        tellGm("travel: " + m.e.kind().name() + " turned hostile");
        return Travel.battleMap(pl, p, Arena.Mode.PARLEY);
    }

    static String news() { return news(false); }

    /** The nearest raider base within {@link #NEWS_KM} km of the party; a hidden camp only when {@code hidden} (paid, talked out, bartered). */
    static String news(boolean hidden) { return news(hidden, Travel.pi, Travel.pj, NEWS_KM, true); }

    /** The same from a place and within {@code km} (the 138th: the base's radio hears the farther news); {@code gm} tells the GM. */
    static String news(boolean hidden, double pi, double pj, double km, boolean gm) {
        WorldMap m = Travel.map;
        if (m == null) return "They know nothing.";
        StringBuilder ours = new StringBuilder();   // 285: they saw where our people were taken
        for (Raids.Taken t : Raids.st.taken) {
            WorldMap.Src c = Raids.camp(t);
            if (c != null && !t.known && (!c.hidden || hidden) && m.km(pi, pj, c.i + 0.5, c.j + 0.5) <= km) ours.append(" ").append(Raids.told(t));
        }
        WorldMap.Src best = null;
        double bd = Double.MAX_VALUE;
        for (WorldMap.Src b : m.bases) {
            if (b.cleared || !b.type.equals("raiders") || (b.hidden && !hidden)) continue;
            double d = m.km(pi, pj, b.i + 0.5, b.j + 0.5);
            if (d < bd) { bd = d; best = b; }
        }
        if (best == null || bd > km) return "\"The roads round here have been quiet.\"";
        double di = best.i + 0.5 - pi, dj = best.j + 0.5 - pj;   // south and east
        String way = compass(-di * m.ey, dj * m.ex);
        WorldMap.Kind k = m.kinds.get("raiders:" + best.group);
        String who = best.kind.equals("band") ? "a small band" : k != null ? k.name() : "raiders";
        if (gm) tellGm("travel: the news told the party of " + best.key + " (" + best.kind + ", " + Math.round(best.fighters) + ")");
        return String.format(Locale.ROOT, "\"Watch out: %s, about %.0f km %s of here%s.\"", who, bd, way, best.hidden ? ", hidden in a camp" : "") + ours;
    }

    static String compass(double north, double east) {
        String[] dirs = {"east", "north-east", "north", "north-west", "west", "south-west", "south", "south-east"};
        double a = Math.toDegrees(Math.atan2(north, east));
        return dirs[(int) Math.floorMod(Math.round(a / 45.0), 8)];
    }

    // ------------------------------------------------------------------ the barter
    /** An item's worth [EXAMPLE]: 10 x 3^(tier − 1) x rarity. */
    static int value(int tier, int rarity) { return (int) Math.round(10 * Math.pow(3, Math.max(0, tier - 1)) * Math.max(1, rarity)); }

    /**
     * WHAT A THING IS WORTH BY THE WORK THAT MAKES IT (93-94; Marek 12-14, 39th: *"needed work + the needed resources to get it + the
     * danger + needed skill, that all times some constant"*; 40th: K realistic, *"Your cartidge cost seems to make sense"*): each row's worth
     * from `data/worths.json` (generated by `_tools/fallout_worths.py`: the cheapest way known from the start, else the best known; K =
     * the 9x19 round's work, so a round stays 10); a row it lacks: an R1's worth x the rarity, else the old example by tier and rarity.
     */
    static synchronized void loadWorths() {
        if (!WORTHS.isEmpty()) return;
        try (java.io.InputStream in = Talks.class.getResourceAsStream("/data/worths.json")) {
            if (in == null) { WORTHS.put("", 0.0); return; }
            com.google.gson.JsonObject o = com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
            K = o.has("k") ? o.get("k").getAsDouble() : 0;
            for (var e : o.getAsJsonObject("rows").entrySet()) WORTHS.put(e.getKey(), e.getValue().getAsDouble());
            SERVICE = o.has("service") ? o.get("service").getAsDouble() : 0;
            if (o.has("by_year")) {
                var y = o.getAsJsonObject("by_year");
                WORTH_YEARS = doubles(y.getAsJsonArray("years"));
                for (var e : y.getAsJsonObject("rows").entrySet()) BY_YEAR.put(e.getKey(), doubles(e.getValue().getAsJsonArray()));
            }
            if (o.has("markups")) for (var e : o.getAsJsonObject("markups").entrySet()) MARKUPS.put(e.getKey(), e.getValue().getAsDouble());
        } catch (Exception e) { WORTHS.put("", 0.0); }
        try (java.io.InputStream in = Talks.class.getResourceAsStream("/data/money.json")) {
            if (in == null) return;
            com.google.gson.JsonObject o = com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
            var ys = o.getAsJsonArray("years");
            MONEY_YEARS = new double[ys.size()];
            for (int i = 0; i < ys.size(); i++) MONEY_YEARS[i] = ys.get(i).getAsDouble();
            for (var e : o.getAsJsonObject("rows").entrySet()) {
                var a = e.getValue().getAsJsonArray();
                int[] v = new int[a.size()];
                for (int i = 0; i < a.size(); i++) v[i] = a.get(i).getAsInt();
                MONEY.put(e.getKey(), v);
            }
        } catch (Exception e) { MONEY.clear(); }
    }

    private static double[] doubles(com.google.gson.JsonArray a) { double[] v = new double[a.size()]; for (int i = 0; i < v.length; i++) v[i] = a.get(i).getAsDouble(); return v; }

    /** A row's worth at the years since day D, as {@link #moneyWorth}; null: the same in every year. */
    static Double yearWorth(String row, double years) {
        double[] v = BY_YEAR.get(row);
        if (v == null || v.length != WORTH_YEARS.length || v.length == 0) return null;
        if (years <= WORTH_YEARS[0]) return v[0];
        for (int i = 1; i < v.length; i++) if (years <= WORTH_YEARS[i]) return v[i - 1] + (years - WORTH_YEARS[i - 1]) / (WORTH_YEARS[i] - WORTH_YEARS[i - 1]) * (v[i] - v[i - 1]);
        return v[v.length - 1];
    }

    /** What a seller of guns asks on top of the thing: he has found it, mended it, tried it, and stands by it. Nobody pays it to a stranger, nor for a pipe gun made while you wait. */
    static double service(String id) {
        if (WORTHS.isEmpty()) loadWorths();
        Production.Design d = SERVICE <= 0 || id == null ? null : Items.design(id);
        Battle.Weapon w = d == null || d.armour() ? null : Battle.GEAR.get(d.name);
        return w != null && d.tier >= 2 && !w.melee() && !w.thrown && List.of("Guns", "Energy Weapons", "Rockets").contains(w.skill) ? SERVICE * K : 0;
    }

    /** A round's worth at the years since day D (linear between the table's years, its ends beyond), or null when the table lacks the row. */
    static Integer moneyWorth(String row, double years) {
        int[] v = MONEY.get(row);
        if (v == null || MONEY_YEARS.length != v.length || v.length == 0) return null;
        if (years <= MONEY_YEARS[0]) return v[0];
        for (int i = 1; i < v.length; i++)
            if (years <= MONEY_YEARS[i]) {
                double f = (years - MONEY_YEARS[i - 1]) / (MONEY_YEARS[i] - MONEY_YEARS[i - 1]);
                return (int) Math.round(v[i - 1] + f * (v[i] - v[i - 1]));
            }
        return v[v.length - 1];
    }

    /** Sold as an oligopoly (75th): its row, else its R1's. */
    static boolean oligopoly(String type, int tier, int rarity) {
        if (WORTHS.isEmpty()) loadWorths();
        return type != null && (MARKUPS.containsKey(type + "|" + tier + "|" + Math.max(1, rarity)) || MARKUPS.containsKey(type + "|" + tier + "|1"));
    }

    /** A thing sold as an oligopoly: its row's (a made thing, a weapon or a piece, is not a row). */
    static boolean oligopoly(String id) {
        if (id == null) return false;
        String[] t = Items.thing(id);
        if (t == null) t = Items.ttrOf(id);
        return t != null && oligopoly(t[0], Integer.parseInt(t[1]), Integer.parseInt(t[2]));
    }

    static int value(String type, int tier, int rarity) {
        return (int) Math.max(1, Math.round(valueD(type, tier, rarity)));   // a unit's worth as the screens show it, whole
    }

    /** A9 (the 115th): a unit's worth EXACT (a split row's finer unit ~1.5-20: a Shiv's 7 Hard weapon parts I are 10.5, not 14); sums of
     *  many units (an item's parts, a cargo, a market's size) take this, a single unit on a screen {@link #value(String, int, int)}. */
    static double valueD(String type, int tier, int rarity) {
        if (WORTHS.isEmpty()) loadWorths();
        int r = Math.max(1, rarity);
        Integer m = "Ammo".equals(type) ? moneyWorth(type + "|" + tier + "|" + r, Travel.years()) : null;   // 160: by the world's clock
        if (m != null) return m;
        Double y = type == null ? null : yearWorth(type + "|" + tier + "|" + r, Travel.years());
        if (y != null) return y;
        Double w = type == null ? null : WORTHS.get(type + "|" + tier + "|" + r);
        if (w == null && type != null) for (int q = 1; q < r; q++) {   // a row the market has not priced yet: never under what its commoner ones come to (the Rh-null bag over the blood bag's)
            Double w1 = WORTHS.get(type + "|" + tier + "|" + q);
            if (w1 != null) w = Math.max(w == null ? 0 : w, w1 * r / q);
        }
        return w != null ? w : value(tier, rarity);
    }

    /** A thing's worth: its row's; a made thing's (a weapon, a piece, a round) the sum of its parts over what one assembly makes,
     *  ALWAYS (161 (a), THE MONEY PUMP, 12-17: the buyers' cap sold a design under its parts, so a capped one bought and taken apart at
     *  the base sold dearer as parts; its parts now go by its fighting worth, `07b` §4, so none is worth less than they are). */
    static int worth(String id) {
        double w = worthD(id);
        return w <= 0 ? 0 : (int) Math.max(1, Math.round(w));
    }

    /** A9 (the 115th): a thing's worth EXACT (a split row's unit ~1.5-20, a made thing its parts' exact sum over its batch): the barter
     *  prices a unit from it (floored when he sells, ceiled when he buys), so a thing taken apart never sells above itself whole. */
    static double worthD(String id) {
        if (id == null) return 0;
        String[] t = Items.thing(id);
        if (t == null) t = Items.ttrOf(id);
        if (t != null) return valueD(t[0], Integer.parseInt(t[1]), Integer.parseInt(t[2]));
        Production.Design d = Items.design(id);   // 162 (a): an armour piece its piece's parts
        if (d == null) return 0;
        double s = 0;
        for (Production.Part p : d.parts) s += p.count * valueD(p.type, p.tier, p.rarity(d));
        return s / Math.max(1, d.makes);
    }

    /** 162 (a), WORN ITEMS IN TRADE (Marek 12-17, 96th: *"They buy what it is worth"*): a thing's worth at its condition, linearly
     *  (a gun at half its condition is worth half its parts, as the Mess Chest gives them: the only way it stays its parts' worth). */
    static int worthAt(String id, double cond) {
        int w = worth(id);
        return cond >= Base.UNDAMAGED ? w : (int) Math.round(w * Math.max(0, cond) / 100.0);
    }

    /** The same, exact (A9). */
    static double worthAtD(String id, double cond) {
        double w = worthD(id);
        return cond >= Base.UNDAMAGED ? w : w * Math.max(0, cond) / 100.0;
    }

    /** A hired hand's day (95; 40th: *"the inexpirienced hired hand working for day's food+water and +15% top"*): his clean keep's worth. */
    static int keepDay() { return (int) Math.round(Caravans.KEEP_FOOD * value("Food", 3, 1) + Caravans.KEEP_WATER * value("Water", 3, 1)); }

    /** A local's day's wage where nobody feeds him (a keeper, a builder, a boatman): his keep and 15 % [95, mine]. */
    static int wageDay() { return (int) Math.round(1.15 * keepDay()); }

    /**
     * THE WAGE BY THE TOWN (Marek 12-15, 50th: *"just like in normal market, the price should by dynamic. If there is extreme famine,
     * people may work for just T2 food. If the area is rich, people here may want more ... flat pay of T3 when there can be serious
     * famine in the location sounded seriously wrong"*): the town's food now, its land's plenty, its market's and the season's on the
     * market's own scale (−1.5 want .. 1.5 plenty, {@link Barter#plenty}); in FAMINE ({@value #FAMINE} or less) a hand works for Food II's
     * keep, else Food III's; his premium 15 % and 15 % more a point of plenty (a rich land: up to 37.5 %) [the thresholds mine, EXAMPLE].
     * No town (or no market yet): the region's flat keep and wage.
     */
    static final double FAMINE = -1, PREMIUM = 0.15;

    static double foodPlenty(String town) {
        Barter b = Menus.pl == null ? null : Menus.pl.barter;
        if (b == null || town == null) return 0;
        Map<String, Double> land = Barter.landOf(town);
        double p = (land == null ? 0 : Barter.plenty("Food", land)) + b.dev(town, "Food") + Barter.season("Food", Travel.season);
        return Math.max(-1.5, Math.min(1.5, p));
    }

    /** A town's day's keep: the food its hands settle for (Food II in famine) and clean water. */
    static int keepDay(String town) {
        if (town == null) return keepDay();
        int tier = foodPlenty(town) <= FAMINE ? 2 : 3;
        return (int) Math.round(Caravans.KEEP_FOOD * value("Food", tier, 1) + Caravans.KEEP_WATER * value("Water", 3, 1));
    }

    /** A town's premium over the keep: 15 %, 15 % more a point of plenty. */
    static double premium(String town) { return PREMIUM * (1 + Math.max(0, town == null ? 0 : foodPlenty(town))); }

    /** A town's day's wage where nobody feeds him: its keep and its premium. */
    static int wageDay(String town) { return town == null ? wageDay() : (int) Math.round((1 + premium(town)) * keepDay(town)); }

    /** Hours of plain work in worth (K an hour). */
    static int hours(double h) { if (WORTHS.isEmpty()) loadWorths(); return (int) Math.max(1, Math.round(h * (K > 0 ? K : 10))); }

    /**
     * THE PRICES (Marek 12-13, 20th: *"I would say this depends on Economy difference between them (random people will have it low, traders
     * will have it 100 in bases, 150 in hubs and 200 in big hubs) +50 for the one initiating the trade (always player) +reputation
     * difference (like always: faction+group) +big bonus/malus based on how much of that good there is in the area. ... I would say 0 mean
     * all 1x, -50 would give you 1.5x buy and 0.5x sell, -100 2x buy and 0.25x sell, -200 4x buy and 0.1x sell etc. or something like
     * that. With it working in other direction as well"*): the deal's difference d = his Economy − theirs − {@value #INITIATOR} (the
     * one who starts it PAYS it: Marek 12-13, 21st: *"start it means +50 penality, positive reputation is a bonus, negative is a malus. So
     * Economy 40 vs base trader is -110."*) + their faction's reputation + the area's plenty of the thing ({@link Barter}); his buying and selling factors on an
     * item's worth by d, through his points and mirrored above 0 (log-linear between them, the last step's slope beyond).
     */
    static final double[][] DEARER = {{0, 1}, {50, 1.5}, {100, 2}, {200, 4}}, CHEAPER = {{0, 1}, {50, 0.5}, {100, 0.25}, {200, 0.1}};
    /** What starting the trade costs its starter (the player, 20th-21st); a base's traders' Economy, a hub's and a big hub's (20th). */
    static final int INITIATOR = 50, TRADERS = 100, HUB = 150, BIG_HUB = 200;

    /** The curve through the points (x ≥ 0), log-linear between them, the last step's slope beyond. */
    static double curve(double[][] pts, double x) {
        x = Math.max(0, x);
        int k = 1;
        while (k < pts.length - 1 && x > pts[k][0]) k++;
        double x0 = pts[k - 1][0], x1 = pts[k][0], y0 = Math.log(pts[k - 1][1]), y1 = Math.log(pts[k][1]);
        return Math.exp(y0 + (y1 - y0) * (x - x0) / (x1 - x0));
    }

    /** What he pays of a thing's worth at the deal's difference d (above 0 cheaper, below dearer). */
    static double buyFactor(double d) { return d >= 0 ? curve(CHEAPER, d) : curve(DEARER, -d); }

    /** What he gets for a thing's worth at d (above 0 more, below less). */
    static double sellFactor(double d) { return d >= 0 ? curve(DEARER, d) : curve(CHEAPER, -d); }

    /** The difference of a deal: his Economy against theirs, 50 against whoever starts it (21st), their reputation (a bonus or a malus). */
    static double diff(double his, double theirs, boolean heStarts, int reputation) { return his - theirs + (heStarts ? -INITIATOR : INITIATOR) + reputation; }

    /** What a base's traders ask (he starts it, neutral, the area not counted): the bee queen's price. */
    static int buyPrice(String type, int tier, int rarity, Character c) {
        return (int) Math.ceil(value(type, tier, rarity) * buyFactor(diff(c.skill("Economy"), TRADERS, true, 0)));
    }

    /** What a base's traders pay (he starts it, neutral, the area not counted). */
    static int sellPrice(String type, int tier, int rarity, Character c) {
        return (int) Math.floor(value(type, tier, rarity) * sellFactor(diff(c.skill("Economy"), TRADERS, true, 0)));
    }

    /**
     * What his goods count for when THEY ask goods of him (a toll, a fine, a price for news): no trade, nothing of theirs changes hands
     * (Marek 12-13, 21st: *"they do not trade, they only want goods of some value, so players cannot get their goods when paying
     * fine/toll."*), so each thing counts at its worth.
     */
    static int takenAt(String id, Character c) { return worth(id); }

    /** 162 (a): the one he gives at its condition. */
    static int takenAt(String id, Character c, double cond) { return worthAt(id, cond); }

    /** An item id's tier and rarity, or null (what has none cannot be traded). */
    static int[] tr(String id) {
        if (id == null) return null;
        String[] t = Items.thing(id);
        if (t == null) t = Items.ttrOf(id);
        if (t != null) return new int[]{Integer.parseInt(t[1]), Integer.parseInt(t[2])};
        Production.Design d = Items.design(id);
        return d == null ? null : new int[]{d.tier, d.rarity};
    }

    static String name(String id) {
        String[] t = Items.thing(id);
        if (t == null) t = Items.ttrOf(id);
        if (t != null) return t[3];
        Production.Design d = Items.design(id);
        return d != null ? d.name : id;
    }

    /** What the player carries that can be traded: id -> {tier, rarity, how many}. */
    static Map<String, int[]> sellable(Player p) {
        Map<String, int[]> m = new LinkedHashMap<>();
        for (ItemStack it : p.getInventory().getContents()) {
            String id = Items.id(it);
            int[] t = tr(id);
            if (t == null) continue;
            int[] o = m.computeIfAbsent(id, k -> new int[]{t[0], t[1], 0});
            o[2] += it.getAmount();
        }
        return m;
    }

    /** Takes one of the item from the player. */
    static boolean take(Player p, String id) { return takeOne(p, id, null) >= 0; }

    /** 162 (a), 96th: takes one of the item (one like {@code prefer} when he holds such, else the first) and gives its condition
     *  (100 undamaged); -1 when he has none. */
    static double takeOne(Player p, String id, ItemStack prefer) {
        ItemStack hit = null;
        if (prefer != null && id.equals(Items.id(prefer))) for (ItemStack it : p.getInventory().getContents()) if (it != null && it.isSimilar(prefer)) { hit = it; break; }
        if (hit == null) for (ItemStack it : p.getInventory().getContents()) if (it != null && id.equals(Items.id(it))) { hit = it; break; }
        if (hit == null) return -1;
        ItemStack one = hit.clone();
        one.setAmount(1);
        double c = Items.madeCondition(hit);
        return p.getInventory().removeItem(one).isEmpty() ? c : -1;
    }

    /** The condition of the one {@link #take} would take (100 undamaged; -1 none). */
    static double firstCond(Player p, String id) {
        for (ItemStack it : p.getInventory().getContents()) if (it != null && id.equals(Items.id(it))) return Items.madeCondition(it);
        return -1;
    }

    /** The traders' wares of this scene: item id -> stock; and the party's credit with them. */
    static final Map<String, Integer> wares = new LinkedHashMap<>();
    static int credit;
    /** Something changed hands with the traders this scene: then they share their news, the hidden camps too (round 4). */
    static boolean bartered;
    static Travel.Met tradingWith;
    /** TODO 112 (20th): their stock's worth when drawn, what they have lost to the players this meeting, and broke (they deal no more). */
    static int stockWorth, lost;
    /** A threat in this meeting's trade (34th): the Economy it adds ({@link Tribute#threaten}). */
    static int threat;
    static boolean broke;
    /** TODO 113 (27th): the meeting's gambler, if one of them gambles, and what he has lost to the players in games. */
    static Barter.Gambler gambler;
    static int gambleLost;
    /** 0.257.0 (28th): the open road's market, the traders' own stock (kind -> its deviation, this meeting only); and what he bought of
     *  them this meeting (id -> {how many, what he paid}): they take it back at most at that. */
    static final Map<String, Double> road = new java.util.HashMap<>();
    /** 0.260.0, the haggle (28th): the lowest share of their price they would take (1 − the slack, hidden), the share they ask now, the
     *  haggles their patience bears and those spent, where the floor sits in his judged band (0-1), and their anger (1 dearer, no more
     *  haggling; 2 no deal at all). */
    static double slack, ask = 1, hagglePos;
    static int patience = 3, haggles, angry;
    /** 0.258.0 (28th): the kind of the producer he trades with, null a trader. */
    static String producer;
    /** 0.261.0, appraisal (28th): their wares passed off (shown id -> the real one), and who has looked each over (uuid|shown). */
    static final Map<String, String> passedOff = new java.util.HashMap<>();
    static final java.util.Set<String> appraisedBy = new java.util.HashSet<>();
    static final Map<String, int[]> boughtAt = new java.util.HashMap<>();

    /** A producer's stock (28th: *"in bulk ans with discount"*) [mine, EXAMPLE]: up to four of his kind's tier I-II things, 15-40 of
     *  each, and his pay in 9 mm; no gambler. */
    static void stockProducer(String kind, Random rnd) {
        stock(rnd);
        wares.clear();
        gambler = null;
        Bees.queenForSale = false;
        List<String> goods = Barter.goods(kind);   // salt's works sell salt (32nd)
        java.util.Collections.shuffle(goods, rnd);
        for (int k = 0; k < Math.min(4, goods.size()); k++) wares.put(goods.get(k), 15 + rnd.nextInt(26));
        wares.merge(Barter.NINE.get(0), 20 + rnd.nextInt(41), Integer::sum);
        stockWorth = 0;
        for (Map.Entry<String, Integer> w : wares.entrySet()) stockWorth += worth(w.getKey()) * w.getValue();
        producer = kind;
    }

    /** The same for a meeting: a truck of theirs brings more (the 200th, {@link Motors#load}). */
    static void stock(Travel.Met m, Random rnd) {
        stock(rnd);
        int dream = Spores.forSale(Travel.map, Travel.pi, Travel.pj, rnd);   // TODO 77: the mushroom pickers' dried puffballs
        if (dream > 0) { wares.merge(Dream.DOSE, dream, Integer::sum); stockWorth += worth(Dream.DOSE) * dream; }
        if (m != null && !m.motor.isEmpty()) Motors.load(rnd);
        Minds.stock(m, rnd);   // TODO 77
    }

    /** Their wares, drawn once for the scene: six goods and two made things of tier I-II. */
    static void stock(Random rnd) {
        wares.clear();
        credit = 0;
        List<String> goods = new ArrayList<>(), made = new ArrayList<>();
        for (Production.ItemType ty : Production.TYPES.values())
            for (Production.Named n : ty.items) if (n.tier <= 2 && n.rarity <= 2) goods.add(Items.storeId(ty.name, n.tier, n.rarity, n.name));
        for (Production.Design d : Production.DESIGNS.values()) if (d.tier <= 2) made.add(Items.madeId(d));
        java.util.Collections.shuffle(goods, rnd);
        java.util.Collections.shuffle(made, rnd);
        for (int k = 0; k < Math.min(6, goods.size()); k++) wares.put(goods.get(k), 2 + rnd.nextInt(9));
        for (int k = 0; k < Math.min(2, made.size()); k++) wares.put(made.get(k), 1 + rnd.nextInt(2));
        Bees.drawSale(rnd);   // RULED 12-03 (2): a young queen bought (they trade with the Pirates)
        stockWorth = 0; lost = 0; broke = false;
        gambler = Barter.drawGambler(rnd);
        gambleLost = 0;
        road.clear();
        boughtAt.clear();
        producer = null;
        passedOff.clear();
        appraisedBy.clear();
        // the currency (Marek 12-13, 28th: "Currency - yes, lets make 9 mm default."): every trader carries 9x19 rounds to pay with
        // [the amounts mine, EXAMPLE]
        wares.merge(Barter.NINE.get(0), 20 + rnd.nextInt(41), Integer::sum);
        wares.merge(Barter.NINE.get(1), 2 + rnd.nextInt(9), Integer::sum);
        slack = Barter.SLACK_MIN + (Barter.SLACK_MAX - Barter.SLACK_MIN) * rnd.nextDouble();   // the haggle (28th)
        patience = 2 + rnd.nextInt(3);
        hagglePos = rnd.nextDouble();
        ask = 1; haggles = 0; angry = 0;
        for (Map.Entry<String, Integer> w : wares.entrySet()) stockWorth += worth(w.getKey()) * w.getValue();
    }

    // ------------------------------------------------------------------ the creatures that talk (TODO 77)
    /** What a wolf takes [mine]: meat and fat (the venison at its row's worth, twice raw meat's). */
    static final Set<String> MEAT = Set.of("Raw meat", "Cooked meat", "Raw fat", Meals.VENISON);
    /** The meat given toward the alpha's price for the old ones' dens (by value, as a patrol's {@link #NEWS_PRICE}). */
    static int meatPaid;

    /** 92nd (Marek 12-17: *"T1/2 Food is only used in famine, as fodder and by ghouls"*): to the pack a portion of meat is a meal, its rads
     *  nothing to it: a meal's worth (Food III's), the venison twice by its rarity. */
    static int meatWorth(String id) {
        String[] t = Items.ttrOf(id);
        return value("Food", 3, 1) * (t == null ? 1 : Math.max(1, Integer.parseInt(t[2])));
    }

    /** A talking creature met in peace: the alpha's parley, or a lucid Jóžin's bargain. */
    static void beastMenu(FalloutakPlugin pl, Player p, Travel.Met m) {
        if (alphaKind(m.e.kind())) alphaMenu(pl, p, m);
        else jozinMenu(pl, p, m);
    }

    /**
     * The alpha's parley in a peaceful meeting [mine, EXAMPLE, as a patrol's news]: it names its pack's ground and warns of what prowls
     * round it, the nearest creature den within {@link #NEWS_KM} km ({@link #dens}); the OLD ONES' dens (a boss: the tigers, the old
     * Krtek, the Jóžins) only for meat worth {@link #NEWS_PRICE} or a good word (Rhetorics {@value #ASK}, the check's XP).
     */
    static void alphaMenu(FalloutakPlugin pl, Player p, Travel.Met m) {
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        lines.add(line("The alpha of " + m.e.kind().name() + " steps out of the pack and speaks, a few rough words: this is its ground, and it "
                + "knows what prowls round it. Of the old ones' dens it tells only for meat worth " + NEWS_PRICE + " (given so far: " + meatPaid
                + "), or a good word.", NamedTextColor.GOLD));
        Bribe.button(pl, p, Bribe.talk(m), "the alpha", true, lines, b, x -> alphaMenu(pl, x, m));
        b.add(btn("Hear the alpha", "the nearest den round its ground (no old ones')", x -> { say(x, dens(false)); Travel.scene.remove(m); meatPaid = 0; Travel.menu(pl, x); }));
        b.add(btn("Ask about the old ones' dens", odds(pl.character(p), ASK, Bribe.held(pl.character(p), Bribe.talk(m)) + Music.bonus(pl.character(p))) + "; failed, it says only the nearest den", x -> {
            Check k = check(pl.character(x), ASK, Bribe.spend(pl.character(x), Bribe.talk(m)) + Music.bonus(pl.character(x)), rnd(pl));
            if (k.ok()) say(x, "It tells you more (" + k.text() + "): " + dens(true) + " " + pl.roster.award(x, k.xp(), "an alpha talked round (the check, difficulty " + k.need() + ")"));
            else say(x, "It will not say more (" + k.text() + "): " + dens(false));
            Travel.scene.remove(m); meatPaid = 0; Travel.menu(pl, x);
        }));
        for (Map.Entry<String, int[]> e : sellable(p).entrySet()) {
            if (!MEAT.contains(name(e.getKey()))) continue;
            int v = meatWorth(e.getKey());
            if (v <= 0) continue;
            b.add(btn("Give: " + name(e.getKey()) + " (" + v + ")", "one of " + e.getValue()[2] + " you carry, toward its price for the old ones' dens", x -> {
                if (take(x, e.getKey())) meatPaid += v;
                if (meatPaid >= NEWS_PRICE) { say(x, "The pack eats (" + meatPaid + "): " + dens(true)); Travel.scene.remove(m); meatPaid = 0; Travel.menu(pl, x); }
                else alphaMenu(pl, x, m);
            }));
        }
        b.add(btn("Part ways", "the pack goes its way", x -> { Travel.scene.remove(m); meatPaid = 0; Travel.menu(pl, x); }));
        Menus.menu(p, "The alpha: " + m.e.kind().name(), lines, b, x -> Travel.menu(pl, x));
    }

    /**
     * The nearest creature den within {@link #NEWS_KM} km of the party, not the wolves' own; the old ones' (a boss's) only when
     * {@code bosses}; never a robots' (the GM's places, `GMb-PLACES.md`).
     */
    static String dens(boolean bosses) {
        WorldMap m = Travel.map;
        if (m == null) return "It knows nothing.";
        WorldMap.Src best = null;
        double bd = Double.MAX_VALUE;
        for (WorldMap.Src l : m.lairs) {
            if (!l.type.equals("creature") || l.kind.equals("wolves") || l.gone || l.cleared || l.animals <= 0 || (l.boss && !bosses)) continue;
            double d = m.km(Travel.pi, Travel.pj, l.i + 0.5, l.j + 0.5);
            if (d < bd) { bd = d; best = l; }
        }
        if (best == null || bd > NEWS_KM) return "\"Nothing of ours to fear round here.\"";
        double di = best.i + 0.5 - Travel.pi, dj = best.j + 0.5 - Travel.pj;   // south and east
        WorldMap.Kind k = m.kinds.get(best.key);
        tellGm("travel: an alpha told the party of " + best.key + " (" + (best.boss ? "a boss" : Math.round(best.animals) + " animals") + ")");
        return String.format(Locale.ROOT, "\"Keep from %s, about %.0f km %s of here.\"", k != null ? k.name() : best.kind, bd, compass(-di * m.ey, dj * m.ex));
    }

    /** What a lucid Jóžin still says (`09d` §1: it repeats kept words, asks to come home) [mine]. */
    static final List<String> KEPT = List.of("Home... I want to go home.", "Good day. Good day.", "Where is mum?", "Come, I will show you.");
    /** The find a lucid Jóžin holds out, drawn once for its meeting. */
    static String jozinFind;
    static Travel.Met jozinWith;

    /** One find of a Jóžin's hoard [mine]: a good or a made thing of Tier I-II, as the traders' wares are drawn. */
    static String find(Random rnd) {
        List<String> all = new ArrayList<>();
        for (Production.ItemType ty : Production.TYPES.values())
            for (Production.Named n : ty.items) if (n.tier <= 2 && n.rarity <= 2) all.add(Items.storeId(ty.name, n.tier, n.rarity, n.name));
        for (Production.Design d : Production.DESIGNS.values()) if (d.tier <= 2) all.add(Items.madeId(d));
        return all.get(rnd.nextInt(all.size()));
    }

    /**
     * A lucid Jóžin met in peace (`09d` §1, Marek 11-23: *"They are no longer sapient and just trys to resemble speach, trying to still
     * be human"*): it repeats kept words, holds out one of its finds and takes anything given for it (it cannot weigh worth), asks to
     * come home; the deal is forgotten by the next day: nothing of it is kept [mine, EXAMPLE].
     */
    static void jozinMenu(FalloutakPlugin pl, Player p, Travel.Met m) {
        if (jozinWith != m) { jozinWith = m; jozinFind = find(new Random(pl.rnd.nextLong())); }
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        String said = KEPT.get(Math.floorMod(jozinFind.hashCode(), KEPT.size()));
        lines.add(line("One of " + m.e.kind().name() + " is not feral. It mumbles words it kept: \"" + said + "\" It holds out a find, " + name(jozinFind)
                + ", and wants something for it; anything will do. Tomorrow it will not remember you.", NamedTextColor.GOLD));
        for (Map.Entry<String, int[]> e : sellable(p).entrySet())
            b.add(btn("Give: " + name(e.getKey()), "one of " + e.getValue()[2] + " you carry, for its find (" + name(jozinFind) + ")", x -> {
                if (!take(x, e.getKey())) { jozinMenu(pl, x, m); return; }
                for (ItemStack rest : x.getInventory().addItem(Items.make(jozinFind, 1)).values()) x.getWorld().dropItem(x.getLocation(), rest);
                say(x, "It takes the " + name(e.getKey()) + ", turns it over, and gives you the " + name(jozinFind) + ". \"Home...\" It sinks back into the bog.");
                tellGm("travel: " + x.getName() + " bargained with a lucid Jóžin: " + name(e.getKey()) + " for " + name(jozinFind));
                Travel.scene.remove(m); jozinWith = null; Travel.menu(pl, x);
            }));
        b.add(btn("Leave it", "it stays by the water, mumbling", x -> { Travel.scene.remove(m); jozinWith = null; Travel.menu(pl, x); }));
        Menus.menu(p, "A Jóžin: " + m.e.kind().name(), lines, b, x -> Travel.menu(pl, x));
    }

    static void tradeMenu(FalloutakPlugin pl, Player p, Travel.Met m) {
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        Reputation.Band rb = Standing.band(pl.character(p), m.e.kind().key(), Barter.town() != null);   // TODO 53: hostile, no trade; the band sets the prices
        if (!Reputation.trades(rb)) {
            lines.add(line(m.e.text() + " will not trade with you (" + rb.text + ").", NamedTextColor.RED));
            b.add(btn("Leave them", "they go their way", x -> { Travel.scene.remove(m); tradingWith = null; credit = 0; wares.clear(); Travel.menu(pl, x); }));
            Menus.menu(p, "Trade: " + m.e.kind().name(), lines, b, x -> Travel.menu(pl, x));
            return;
        }
        pl.barter.open(p, m);   // TODO 112 (17th): Fallout 2's barter screen
    }
}
