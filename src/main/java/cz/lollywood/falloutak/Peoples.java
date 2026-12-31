package cz.lollywood.falloutak;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.line;
import static cz.lollywood.falloutak.Menus.say;

/**
 * WHAT EACH PEOPLE WANTS, LACKS, CARRIES AND LIKES (TODO 115; Marek 12-13: *"what each community and faction has as local goal, trade, equipment"*; the 241st), from the private {@value #FILE} (the lore's
 * `fallout_goals.py`): key → {@link People}.
 * <ul>
 * <li><b>THE WANT</b>, a thing to gain (the 241st: *"a lot of the wants seem also like default state"*), is a clock of {@value #STEPS} steps: once a month it may move a step by itself (one time in four), a step more when
 * what they lack comes to their market cheap, a step back when none of it comes at all; the players move it with the goods they lack ({@link #brought}: a tenth of their people's keep for a day a step, one a week, their
 * name +{@value #THANKS}), the GM by his buttons. Full, it is REACHED: who helped a third of the way has +{@value #HELPED} with them, and the GM is told what is his on the map [the clock is Blades in the Dark's faction
 * clock; every number mine, EXAMPLE].</li>
 * <li><b>THE GUNS</b> (the 241st: *"people will use what they have money to use. And guns are both symbols of status and power. A lot of groups may show with guns they have no ammo for to posture power."*): of a raiders'
 * kind so many CARRY a gun, by their money, and it stays with them; so many have ROUNDS for it, fewer each year as before ({@link Arena#kitFor}). The rest show an empty one ({@value #SHOW}): it looks like any other until it
 * is swung. Who knows guns (Guns {@value #SEES}) sees through it and talks to them with +{@value #BLUFF}.</li>
 * <li><b>THE GUARDS' ARMS</b>: a settled people's patrol draws each man's kind of weapon by its shares and the weapon out of its own list ({@link People#arms}; {@link #guard}); its men with guns are who hires out as an
 * escort ({@link Arena#foe}). A raider's gun, bow or blade comes out of his group's own list too ({@link #raider}).</li>
 * <li><b>A WANT REACHED CHANGES NOTHING ALONE</b> (the 270th: *"I would say no, not alone, but are much easier to persuade."*): +{@value #EASED} to the sum of every proposal of ours to them ({@link #eased} in
 * {@link Diplomacy#acceptance}) and to every talk ({@link Achievements#talkBonus}). What it could change ({@link People#then}, {@link #asks}) the players talk them into, by the sum of every proposal and as the state's
 * members are ({@link #sum}): to sell more of a kind on their town's market for good ({@link Barter#plenty}), a treaty with a third (who is asked too), to bow to another or to break free, to meet others, to rob nobody
 * ({@link #calm}). What no rule can do is the GM's ({@code gm}).</li>
 * <li><b>THE LOOKS</b> (the 22nd: *"Groups could have different tastes."*): a fashion gene they like is a point of Charisma more with them, one they do not a point less: ±{@value #TASTE} to a talk.</li>
 * </ul>
 */
final class Peoples {
    private Peoples() {}

    static final String FILE = "peoples.json", SHOW = "raider-show";
    static final int STEPS = 12, THANKS = 3, HELPED = 25, SEES = 60, BLUFF = 10, TASTE = 5, KNOWN = 20, EASED = 25;
    static final double ITSELF = 0.25, CHEAP = 0.2, NONE = -0.6;

    static final class People {
        String name = "", want = "", shown = "", carries = "";
        List<String> sells = new ArrayList<>(), lacks = new ArrayList<>(), likes = new ArrayList<>(), dislikes = new ArrayList<>();
        /** Of a hundred fighters: who carries a gun, a bow, a melee weapon; and how their money stretches the rounds (1 = the raiders' mean), and once the D1 is open. */
        double gun = -1, bow, melee, money = 1, moneyOpen = -1;
        /** What they hold: "gun", "bow", "melee" → weapons by name; none for the raiders (their class's). */
        Map<String, List<String>> arms;
        Then then;
    }

    /** What the want reached could change, once somebody persuades them. */
    static final class Then {
        Map<String, Double> plenty = new LinkedHashMap<>();
        /** {whom, the kind}, {whom, how much}, {who, vassal or tributary}. */
        List<List<String>> treaty = new ArrayList<>(), rep = new ArrayList<>();
        List<String> subject = new ArrayList<>();
        int free, peace;
        String gm = "";
    }

    /** How far they are, and who brought it there. */
    static final class Clock { int at, ours, week = Integer.MIN_VALUE; double given; boolean reached, lost, told; java.util.TreeSet<String> did = new java.util.TreeSet<>(); }

    static final Map<String, People> ALL = new LinkedHashMap<>();

    static void load(Path folder) {
        ALL.clear();
        GUARDS.clear();
        try {
            String t = Store.readText(folder.resolve(FILE));
            if (t != null) read(JsonParser.parseString(t).getAsJsonObject());
        } catch (Exception e) { ALL.clear(); if (Menus.pl != null) Menus.pl.getLogger().warning(FILE + ": " + e); }
    }

    static void read(JsonObject o) { for (var e : o.entrySet()) ALL.put(e.getKey(), new Gson().fromJson(e.getValue(), People.class)); }

    static People of(String f) { return ALL.get(f); }

    static Clock clock(String f) { return Diplomacy.st.clocks.computeIfAbsent(f, k -> new Clock()); }

    // ------------------------------------------------------------------ the want
    /** What a step costs in goods: a tenth of its people's keep for a day (50 to 5 000 heads counted). */
    static double step(String f) {
        double h = Diplomacy.heads(f);
        return 0.1 * Society.clamp(Double.isNaN(h) || h <= 0 ? 200 : h, 50, 5000) * Talks.keepDay();
    }

    /** The players brought them goods of this worth: what they lack moves their clock. Returns what is said, "" nothing. */
    static String brought(String f, String kind, double worth) {
        People p = of(f);
        if (p == null || worth <= 0 || !p.lacks.contains(kind) || p.want.isEmpty()) return "";
        Clock c = clock(f);
        if (c.reached || c.lost) return "";
        c.given += worth;
        int week = Math.floorDiv(Diplomacy.day(), 7);
        if (c.given < step(f) || c.week == week) { Diplomacy.save(); return ""; }
        c.given = Math.max(0, c.given - step(f));
        c.week = week;
        c.ours++;
        String r = Reputation.change(f, THANKS, "the " + kind.toLowerCase(java.util.Locale.ROOT) + " they lacked", "the game");
        return " " + Dears.folk(f) + " needed that badly: a step toward what they want. " + r + move(f, 1);
    }

    /** The clock moved: told when it is full. */
    static String move(String f, int by) {
        Clock c = clock(f);
        People p = of(f);
        c.at = Math.max(0, Math.min(STEPS, c.at + by));
        String s = "";
        if (c.at == STEPS && !c.reached && p != null) {
            c.reached = true;
            s = " IT IS WITHIN THEIR REACH: " + p.want + ". Nothing comes of it by itself, but they are much easier to persuade now (+" + EASED + ").";
            if (3 * c.ours >= STEPS) s += " " + Reputation.change(f, HELPED, "you helped them to it: " + p.want, "the game");
            Menus.tellGm("! " + Diplomacy.name(f) + " has within its reach what it wanted: " + p.want + (asks(f).isEmpty() ? "" : ". The players may persuade them: " + String.join("; ", asks(f).stream().map(Ask::text).toList()))
                    + (p.then == null || p.then.gm.isEmpty() ? ". Shown by: " + p.shown : ". Yours, when you like: " + p.then.gm));
        }
        Diplomacy.save();
        return s;
    }

    // ------------------------------------------------------------------ what it changes
    /** Their town: the seat's, else the place nearest to their strongest base; null unknown. */
    static String town(String f) {
        String t = Diplomacy.st.seats.getOrDefault(f, Diplomacy.SEATED.get(f));
        if (t != null) return t;
        double[] s = Diplomacy.seat(f);
        WorldMap.Place q = s == null ? null : Travel.map.nearest(s[0], s[1]);
        return q == null ? null : q.name();
    }

    /** Much easier to persuade: they have what they wanted ({@value #EASED}, as one who is afraid [mine]). */
    static int eased(String f) { Clock c = Diplomacy.st.clocks.get(f); return c != null && c.reached && !c.lost ? EASED : 0; }

    /**
     * One thing a people can be talked into: its key, who is asked, the other who must agree (or ""), what it costs them off the sum, whether only one that has what it wanted can do it (there is nothing to sell before
     * the turbine turns), and the words.
     */
    record Ask(String key, String who, String other, int costs, boolean reached, String text) { }

    /** What can still be asked for in connection with {@code f}'s want: not what was done, nor what stands already, nor with who is gone. */
    static List<Ask> asks(String f) {
        List<Ask> l = new ArrayList<>();
        People p = of(f);
        if (p == null || p.then == null || clock(f).lost || Diplomacy.st.gone.contains(f)) return l;
        Then t = p.then;
        String n = Diplomacy.name(f);
        if (!t.plenty.isEmpty() && town(f) != null) l.add(new Ask("market", f, "", 0, true, "sell more " + String.join(", ", t.plenty.keySet()).toLowerCase(java.util.Locale.ROOT) + " at " + town(f)));
        if (t.free > 0 && Diplomacy.subject(f) != null) l.add(new Ask("free", f, "", Realm.GIVE, false, "break free of " + Diplomacy.name(Diplomacy.subject(f).overlord)));
        if (t.subject.size() == 2) {
            String who = t.subject.get(0);
            Diplomacy.Subject mine = Diplomacy.subject(f);
            if (!Diplomacy.st.gone.contains(who) && !Diplomacy.subjectOf(who, f) && (mine == null || !mine.overlord.equals(who))) l.add(new Ask("subject", who, "", Realm.GIVE + (int) Math.max(0, -Diplomacy.view(who, f) / 2.0), true, Diplomacy.name(who) + " bow to " + n + " as its " + t.subject.get(1)));
        }
        for (List<String> x : t.treaty) if (!Diplomacy.st.gone.contains(x.get(0)) && Diplomacy.treaty(f, x.get(0), x.get(1)) == null) l.add(new Ask("treaty " + x.get(1) + " " + x.get(0), f, x.get(0), 0, false, "sign a " + x.get(1) + " treaty with " + Diplomacy.name(x.get(0))));
        if (t.rep.stream().anyMatch(x -> !Diplomacy.st.gone.contains(x.get(0)))) l.add(new Ask("rep", f, "", 0, false, "send people to " + String.join(", ", t.rep.stream().map(x -> x.get(0)).filter(x -> !Diplomacy.st.gone.contains(x)).map(Diplomacy::name).toList())));
        if (t.peace > 0) l.add(new Ask("peace", f, "", Realm.GIVE, false, "rob nobody on the road any more"));
        l.removeIf(x -> clock(f).did.contains(x.key()));
        return l;
    }

    /**
     * Does {@code x} let itself be persuaded (≥ 0): the sum of every proposal of ours to them ({@link Diplomacy#acceptance}, 06c §6; a thing they gain by, as a trade pact), the speaker's Rhetorics a fifth in his word
     * ({@link Realm#sum}), {@link #eased}, less what it costs them ({@link Realm#GIVE} to give something up) and half of what they hold against the third.
     */
    static double sum(String x, String other, int costs, double rhetorics, int envoy, int word, boolean favours) {
        return Diplomacy.acceptance(Diplomacy.US, x, "trade", favours, envoy, word + (int) Math.round(rhetorics / Realm.WORD)) - costs + (other.isEmpty() ? 0 : Math.min(0, Diplomacy.view(x, other) / 2.0));
    }

    /** Who speaks: his Rhetorics, his name with a people, what he brings them (a bribe, music) before he speaks and as he does (a bribe is gone with it). */
    interface Speaker { double rhetorics(); int envoy(String f); int brings(String f); int word(String f); String name(); }

    /** {who is asked, his sum} for it, the third too. */
    static Map<String, Double> sums(Ask a, Speaker s, boolean favours) {
        Map<String, Double> m = new LinkedHashMap<>();
        m.put(a.who(), sum(a.who(), a.other(), a.costs(), s.rhetorics(), s.envoy(a.who()), s.brings(a.who()), favours));
        if (!a.other().isEmpty()) m.put(a.other(), sum(a.other(), a.who(), a.costs(), s.rhetorics(), s.envoy(a.other()), s.brings(a.other()), favours));
        return m;
    }

    /** The players speak for it: everybody asked agrees (≥ 0; a favour spent where only it made the yes), or nothing is done and nothing spent. */
    static String persuade(String f, Ask a, Speaker s) {
        if (asks(f).stream().noneMatch(x -> x.key().equals(a.key()))) return "! that is done already";
        if (a.reached() && eased(f) == 0) return "! " + Diplomacy.name(f) + " have not what they want yet: there is nothing to talk about";
        for (var e : sums(a, s, true).entrySet()) if (e.getValue() < 0) return Diplomacy.name(e.getKey()) + " will not (" + Diplomacy.sign(e.getValue()) + ", 0 agrees): what they think of you, your strength, your Rhetorics, gifts and favours make it";
        for (var e : sums(a, s, false).entrySet()) { if (e.getValue() < 0) Diplomacy.favour(e.getKey(), Diplomacy.US, -1); s.word(e.getKey()); }
        String r = does(f, a, s.name() + " talked them into it");
        Menus.tellGm("diplomacy: " + s.name() + ": " + r);
        return r;
    }

    /** It is done, by the players' word or the GM's. */
    static String does(String f, Ask a, String why) {
        Then t = of(f).then;
        clock(f).did.add(a.key());
        String s = Diplomacy.name(f) + ": " + a.text();
        switch (a.key().split(" ")[0]) {
            case "market" -> {
                Map<String, Double> m = Diplomacy.st.plenty.computeIfAbsent(town(f), k -> new java.util.TreeMap<>());
                t.plenty.forEach((k, v) -> m.merge(k, v, Double::sum));
                Barter.LANDS.remove(town(f));
            }
            case "free" -> {
                Diplomacy.Subject x = Diplomacy.subject(f);
                if (x != null) { s = Diplomacy.free(x, why); Diplomacy.relate(x.overlord, f, -UNBOUND, why, "the game"); if (!x.overlord.equals(Diplomacy.US)) s += ". " + Reputation.change(x.overlord, -UNBOUND, "you talked " + Diplomacy.name(f) + " out of its hands", "the game"); }
            }
            case "subject" -> s = Diplomacy.makeSubject(a.who(), f, t.subject.get(1), 0.15);
            case "treaty" -> { Diplomacy.sign(f, a.other(), a.key().split(" ")[1], why); s = Diplomacy.name(f) + " and " + Diplomacy.name(a.other()) + " sign a " + a.key().split(" ")[1] + " treaty"; }
            case "rep" -> { for (List<String> x : t.rep) if (!Diplomacy.st.gone.contains(x.get(0))) Diplomacy.relate(f, x.get(0), (int) Math.round(Double.parseDouble(x.get(1))), why, "the game"); }
            case "peace" -> { Diplomacy.st.calm.add(f); Diplomacy.st.tolls.put(f, 0.0); }
            default -> { }
        }
        Diplomacy.save();
        return s + ".";
    }

    /** What the overlord holds against it, and against us, when its subject is talked out of its hands: as a whole group won over ({@link Abroad}, 06c §5b: at least 20). */
    static final int UNBOUND = 20;

    /** Raiders talked into living in peace: no toll, no tribute, no raid. */
    static boolean calm(String f) { return Diplomacy.st.calm.contains(f); }

    /** What can come of it, for the GM's page. */
    static String then(String f) {
        People p = of(f);
        List<String> l = new ArrayList<>(asks(f).stream().map(Ask::text).toList());
        if (p != null && p.then != null && !p.then.gm.isEmpty()) l.add("yours: " + p.then.gm);
        return String.join("; ", l);
    }

    /** The buttons on their page for who may speak for us: each with the sums of all who are asked. */
    static void askButtons(Player pl, String f, List<Ui.Btn> b, java.util.function.Consumer<Player> back) {
        if (clock(f).lost || !known(Menus.pl.character(pl), f)) return;
        for (Ask a : asks(f)) {
            if (a.reached() && eased(f) == 0) continue;
            Map<String, Double> m = sums(a, speaker(pl), true);
            double least = m.values().stream().mapToDouble(x -> x).min().orElse(0);
            b.add(btn("Persuade them: " + a.text() + " (" + Diplomacy.sign(least) + ")", String.join(" · ", m.entrySet().stream().map(e -> Diplomacy.name(e.getKey()) + " " + Diplomacy.sign(e.getValue())).toList())
                    + " (0 agrees). A proposal's sum with a fifth of your Rhetorics" + (eased(f) > 0 ? ", +" + EASED + " now that they have what they wanted" : "; much easier once they have what they want") + (a.costs() > 0 ? ", -" + a.costs() + " for what they give up" : ""),
                    x -> { say(x, persuade(f, a, speaker(x))); back.accept(x); }));
        }
    }

    static Speaker speaker(Player p) {
        return new Speaker() {
            public double rhetorics() { return Menus.pl.character(p).skill("Rhetorics"); }
            public int envoy(String f) { return DiplomacyMenus.envoy(p, f); }
            public int brings(String f) { return DiplomacyMenus.brings(p, f); }
            public int word(String f) { return DiplomacyMenus.word(p, f); }
            public String name() { return p.getName(); }
        };
    }

    // ------------------------------------------------------------------ the guards' arms
    private static final Map<String, Arena.Foe> GUARDS = new java.util.HashMap<>();

    /** Has this kind's patrol arms of its own. */
    static boolean armed(String kindKey) { People p = of(kindKey); return p != null && p.arms != null && p.gun >= 0 && !Arena.raiderKind(kindKey); }

    /** One of them with that kind of weapon ("gun", "bow", "melee"); of a kind they do not have, with a gun. */
    static Arena.Foe guard(String kindKey, String role) {
        List<String> l = of(kindKey).arms.getOrDefault(role, List.of());
        String r = l.isEmpty() ? "gun" : role;
        return GUARDS.computeIfAbsent(kindKey + "/" + r, k -> Arena.guard(r, of(kindKey).arms.get(r)));
    }

    /** A raider of this group with that kind of weapon, out of its own list (the private file's; none there: the raiders' common ones). */
    static Arena.Foe raider(String kindKey, String role) {
        People p = of(kindKey);
        List<String> l = p == null || p.arms == null ? List.of() : p.arms.getOrDefault(role, List.of());
        if (l.isEmpty()) return Arena.FOES.get(role.equals("gun") ? "raider" : "raider-" + role);
        return GUARDS.computeIfAbsent(kindKey + "/" + role, k -> Arena.raider(role, l));
    }

    /** One drawn by their shares. */
    static Arena.Foe guard(String kindKey, Random r) {
        People p = of(kindKey);
        double u = 100 * r.nextDouble();
        return guard(kindKey, u < p.gun ? "gun" : u < p.gun + p.bow ? "bow" : "melee");
    }

    /** The kill XP of the mean one of them (their guns, bows and melee weapons by the shares). */
    static double xp(String kindKey, Random rnd) {
        People p = of(kindKey);
        double s = 0;
        for (String role : List.of("gun", "bow", "melee")) {
            double share = role.equals("gun") ? p.gun : role.equals("bow") ? p.bow : p.melee;
            if (share <= 0) continue;
            Arena.Foe f = guard(kindKey, role);
            s += share / 100 * Arena.target(f, f.name(), rnd).xp;
        }
        return s;
    }

    /** How the things they lack stand in their market (the mean plenty), NaN unknown. */
    static double market(String f) {
        People p = of(f);
        String town = Diplomacy.st.seats.getOrDefault(f, Diplomacy.SEATED.get(f));
        if (p == null || p.lacks.isEmpty() || town == null) return Double.NaN;
        double s = 0;
        int n = 0;
        for (String k : p.lacks) { Double v = Roads.plenty(town, k); if (v != null) { s += v; n++; } }
        return n == 0 ? Double.NaN : s / n;
    }

    /** Once a month every clock. */
    static List<String> month(Random rnd) {
        List<String> out = new ArrayList<>();
        for (String f : ALL.keySet()) {
            People p = of(f);
            Clock c = clock(f);
            if (p.want.isEmpty() || c.reached || c.lost || Diplomacy.st.gone.contains(f)) continue;
            double m = market(f);
            int by = (rnd.nextDouble() < ITSELF ? 1 : 0) + (m >= CHEAP ? 1 : m <= NONE ? -1 : 0);
            if (by == 0) continue;
            move(f, by);
            if (c.reached) out.add("! " + Diplomacy.name(f) + " has within its reach what it wanted: " + p.want + " (much easier to persuade now)");
        }
        return out;
    }

    /** Whether he knows what they want: a friend, somebody of theirs who is his, or the GM's word. */
    static boolean known(Character c, String f) { return Reputation.of(f) >= KNOWN || clock(f).told || c != null && !Dears.inside(c, f).isEmpty(); }

    /** Somebody who hears everything tells what one more people wants that nobody of us knows yet (255); null: there is none. */
    static String tell(Random rnd) {
        List<String> l = ALL.keySet().stream().filter(f -> !of(f).want.isEmpty() && !known(null, f) && !clock(f).reached && !clock(f).lost).sorted().toList();
        if (l.isEmpty()) return null;
        String f = l.get(rnd.nextInt(l.size()));
        clock(f).told = true;
        Diplomacy.save();
        return Diplomacy.name(f) + " want " + of(f).want;
    }

    /** Their page's lines for the players. */
    static List<Component> lines(Character c, String f) {
        List<Component> l = new ArrayList<>();
        People p = of(f);
        if (p == null) return l;
        if (!p.sells.isEmpty() || !p.lacks.isEmpty())
            l.add(line((p.sells.isEmpty() ? "They sell nothing" : "They sell: " + String.join(", ", p.sells)) + (p.lacks.isEmpty() ? "." : ". They lack: " + String.join(", ", p.lacks) + "."), NamedTextColor.WHITE));
        if (p.want.isEmpty()) return l;
        Clock k = clock(f);
        if (k.reached) l.add(line("Within their reach: " + p.want + ". Nothing comes of it by itself, but they are much easier to persuade: +" + EASED + " to every proposal and talk.", NamedTextColor.GREEN));
        else if (k.lost) l.add(line("What they wanted is lost: " + p.want + ".", NamedTextColor.RED));
        else if (known(c, f)) l.add(line("They want: " + p.want + " (" + k.at + " of " + STEPS + "). What they lack, sold to them or given, brings them nearer.", NamedTextColor.GOLD));
        else l.add(line("What they want they tell their friends (reputation " + KNOWN + ").", NamedTextColor.GRAY));
        return l;
    }

    /** ... and the GM's, with his buttons. */
    static void gm(Player pl, String f, List<Component> lines, List<Ui.Btn> b, java.util.function.Consumer<Player> back) {
        People p = of(f);
        if (p == null) return;
        Clock k = clock(f);
        lines.add(line("It wants: " + p.want + " (" + (k.reached ? "REACHED" : k.lost ? "LOST" : k.at + " of " + STEPS) + "; " + k.ours + " by the players; shown by: " + p.shown + "). Sells " + String.join(", ", p.sells) + "; lacks "
                + String.join(", ", p.lacks) + (p.carries.isEmpty() ? "" : "; carries: " + p.carries) + ".", NamedTextColor.GOLD));
        if (!then(f).isEmpty()) lines.add(line("What can come of it, once somebody persuades them: " + then(f) + ".", NamedTextColor.GRAY));
        for (Ask a : asks(f)) b.add(btn("GM: " + a.text(), "done now, by your word", x -> { say(x, does(f, a, "the GM's word")); back.accept(x); }));
        b.add(btn("Its want: a step on", k.at + " of " + STEPS, x -> { say(x, Diplomacy.name(f) + ": a step on." + move(f, 1)); back.accept(x); }));
        b.add(btn("Its want: a step back", "", x -> { k.reached = false; move(f, -1); say(x, Diplomacy.name(f) + ": a step back"); back.accept(x); }));
        b.add(btn(k.lost ? "Its want: possible again" : "Its want: lost for good", "", x -> { k.lost = !k.lost; Diplomacy.save(); back.accept(x); }));
    }

    // ------------------------------------------------------------------ the guns
    /** Of a kind's figures {with rounds, with an empty gun, with a bow}, the rest melee; null = the old draw (no such people, or a kind of its own statblock). */
    static double[] kit(String kindKey, double base) {
        People p = of(kindKey);
        if (p == null || p.gun < 0 || !Arena.raiderKind(kindKey)) return null;
        double carry = p.gun / 100, loaded = Math.min(carry, base * (Roads.open() && p.moneyOpen >= 0 ? p.moneyOpen : p.money));   // the D1's trade buys rounds
        return new double[]{loaded, carry - loaded, p.bow / 100};
    }

    /** What a band of so many seems to hold, and what he makes of it: "" nothing to say. */
    static String shows(String kindKey, int count, double years, double guns_) {
        double[] k = kit(kindKey, Arena.gunShare(kindKey, years));
        if (k == null) return "";
        long guns = Math.round(count * (k[0] + k[1])), empty = Math.round(count * k[1]);
        if (guns <= 0) return "They show no gun.";
        return "They show " + guns + (guns == 1 ? " gun" : " guns") + (guns_ >= SEES && empty > 0 ? ", " + (empty >= guns ? "none of them loaded" : empty + " of them empty: no magazine, a finger too easy on the trigger") + "." : ".");
    }

    /** Who sees that they posture talks the harder with them. */
    static int bluff(Character c, String kindKey) {
        double[] k = kit(kindKey, Arena.gunShare(kindKey, Travel.years()));
        return k != null && k[1] >= 0.1 && c != null && c.skill("Guns") >= SEES ? BLUFF : 0;
    }

    // ------------------------------------------------------------------ the looks
    /** +1 they like how he looks, −1 they do not, 0 (both, or nothing to see). */
    static int looks(Character c, String f) { return c == null ? 0 : looks(of(f), c.lookGene()); }

    static int looks(People p, String look) {
        if (p == null || look.isEmpty()) return 0;
        boolean like = p.likes.stream().anyMatch(look::contains), not = p.dislikes.stream().anyMatch(look::contains);
        return like == not ? 0 : like ? 1 : -1;
    }

    static int taste(Character c, String f) { return TASTE * looks(c, f); }
}
