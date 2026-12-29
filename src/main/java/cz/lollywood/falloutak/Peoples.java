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
 * name +{@value #THANKS}), the GM by his buttons. Full, it is REACHED: the GM is told what to change on the map, and who helped a third of the way has +{@value #HELPED} with them [the clock is Blades in the Dark's faction
 * clock; every number mine, EXAMPLE].</li>
 * <li><b>THE GUNS</b> (the 241st: *"people will use what they have money to use. And guns are both symbols of status and power. A lot of groups may show with guns they have no ammo for to posture power."*): of a raiders'
 * kind so many CARRY a gun, by their money, and it stays with them; so many have ROUNDS for it, fewer each year as before ({@link Arena#kitFor}). The rest show an empty one ({@value #SHOW}): it looks like any other until it
 * is swung. Who knows guns (Guns {@value #SEES}) sees through it and talks to them with +{@value #BLUFF}.</li>
 * <li><b>THE LOOKS</b> (the 22nd: *"Groups could have different tastes."*): a fashion gene they like is a point of Charisma more with them, one they do not a point less: ±{@value #TASTE} to a talk.</li>
 * </ul>
 */
final class Peoples {
    private Peoples() {}

    static final String FILE = "peoples.json", SHOW = "raider-show";
    static final int STEPS = 12, THANKS = 3, HELPED = 25, SEES = 60, BLUFF = 10, TASTE = 5, KNOWN = 20;
    static final double ITSELF = 0.25, CHEAP = 0.2, NONE = -0.6;

    static final class People {
        String name = "", want = "", shown = "", carries = "";
        List<String> sells = new ArrayList<>(), lacks = new ArrayList<>(), likes = new ArrayList<>(), dislikes = new ArrayList<>();
        /** Of a hundred fighters: who carries a gun, a bow, a melee weapon; and how their money stretches the rounds (1 = the raiders' mean), and once the D1 is open. */
        double gun = -1, bow, melee, money = 1, moneyOpen = -1;
    }

    /** How far they are, and who brought it there. */
    static final class Clock { int at, ours, week = Integer.MIN_VALUE; double given; boolean reached, lost, told; }

    static final Map<String, People> ALL = new LinkedHashMap<>();

    static void load(Path folder) {
        ALL.clear();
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
            s = " THEY HAVE IT: " + p.want + ".";
            if (3 * c.ours >= STEPS) s += " " + Reputation.change(f, HELPED, "you helped them to it: " + p.want, "the game");
            Menus.tellGm("! " + Diplomacy.name(f) + " has reached what it wanted: " + p.want + " (what it changes on the map is yours; shown by: " + p.shown + ")");
        }
        Diplomacy.save();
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
            if (c.reached) out.add("! " + Diplomacy.name(f) + " has what it wanted: " + p.want);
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
        if (k.reached) l.add(line("They have what they wanted: " + p.want + ".", NamedTextColor.GREEN));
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
