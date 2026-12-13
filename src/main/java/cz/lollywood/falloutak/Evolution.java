package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.StringJoiner;

import static cz.lollywood.falloutak.Menus.*;

/**
 * THE EVOLVING ORGANS (`GMd-BODIES.md` §8; ACCEPTED 11-17: *"I accept these."*; RULED 12-11: *"I have completely missed this and it is
 * a great idea. Yes, lets go that way."* · *"Markočák auguments start at T1 for the 6 points."* · *"a group of genes to select from
 * and add to databank"*; 12-13, 23rd: *"increase that priority then"*): the body keeps evolving organs as an adult, no lab, no
 * operation. Evolution points from surviving: +1 each dying state survived, each disease's last stage, each rads stage crossed, and
 * +1 a year (radiation taken on purpose is no loophole, 12-11: *"Removing radiation should not be trivial until very late game."*). An
 * organ a tier up costs its tier's price ({@link #COST}: T2 3, T3 4, T4 5) and grows in a month; at each growth a d6, on a 1 a random
 * mutation instead (the points spent). The organs are ORGAN genes whose family is the organ, one a tier ({@code <organ> I-IV});
 * the shop's option gives the generic key {@link #KEY} and the ten at T1; every organ laid on goes into the base's gene bank (TODO 99).
 */
final class Evolution {
    private Evolution() {}

    /** The option's key: the body evolves. */
    static final String KEY = "evolution";
    /** The points for an organ at a tier (T1 2 when an organ is missing: §8's price). */
    static final int[] COST = {0, 2, 3, 4, 5};
    static final double GROW_HOURS = 720, YEAR_HOURS = 8760;
    /** The therapy's set: an evolved organ, for good. */
    static final String SET = "evolved";

    static boolean evolves(Character c) { return c != null && c.other(KEY) > 0; }

    /** The organs (their families), in the data's order. */
    static List<String> organs() {
        Set<String> l = new LinkedHashSet<>();
        for (Data.Gene g : Data.GENES.values())
            if (g.slot().equals("ORGAN") && !g.family().isEmpty() && g.name().equals(g.family() + " I")) l.add(g.family());
        return new ArrayList<>(l);
    }

    static Data.Gene gene(String organ, int tier) { return Data.gene(organ + " " + Rules.roman(tier)); }

    /** The organ's tier in this body now (0 = none). */
    static int tier(Character c, String organ) {
        int t = 0;
        for (Character.Therapy th : c.therapies)
            if (th.active() && th.g().slot().equals("ORGAN") && organ.equals(th.g().family())) t = Math.max(t, th.g().tierNo());
        return t;
    }

    /** The organ at a tier for good, the lower one gone. Returns its gene. */
    static Data.Gene lay(Character c, String organ, int tier) {
        Data.Gene g = gene(organ, tier);
        if (g == null) return null;
        c.therapies.removeIf(th -> th.g() != null && th.g().slot().equals("ORGAN") && organ.equals(th.g().family()));
        c.therapies.add(new Character.Therapy(g.name(), 0, 0, "on", SET));
        return g;
    }

    /** The option's handover: the ten organs at T1 (12-11). Returns the genes laid on (for the bank). */
    static List<String> start(Character c) {
        c.evoRadStage = Character.radStage(c.survival.getOrDefault(Rules.Stat.RADS, 0.0));   // the stages he has already are no new ones
        List<String> got = new ArrayList<>();
        for (String o : organs()) if (tier(c, o) == 0) { Data.Gene g = lay(c, o, 1); if (g != null) got.add(g.name()); }
        return got;
    }

    /** A point earned, told by the hour's news. */
    static void point(Character c, String why) {
        if (!evolves(c) || c.dead) return;
        c.evoPoints += 1;
        c.news.add("evolution +1 (" + why + "): " + Txt.f(c.evoPoints) + " points");
    }

    /** What may grow now: "<organ> T<n> → T<n+1>, N points" for each organ below T4. */
    static String offer(Character c, String organ) {
        int t = tier(c, organ);
        return t >= 4 ? organ + " IV (the top)" : organ + " " + (t == 0 ? "(none)" : Rules.roman(t)) + " → " + Rules.roman(t + 1) + ": " + COST[t + 1] + " points";
    }

    /** Pays and starts an organ's growth a tier up (a month). Null when started, else why not. */
    static String grow(Character c, String organ) {
        if (!evolves(c)) return "the body does not evolve";
        if (!c.evoGrowing.isEmpty()) return "the " + c.evoGrowing + " still grows (" + SheetView.hours(c.evoLeft) + " left)";
        if (!organs().contains(organ)) return organ + " is no evolving organ";
        int t = tier(c, organ);
        if (t >= 4) return organ + " is at T4";
        int cost = COST[t + 1];
        if (c.evoPoints + 1e-9 < cost) return organ + " to T" + (t + 1) + " costs " + cost + " points; " + Txt.f(c.evoPoints) + " now";
        c.evoPoints -= cost;
        c.evoGrowing = gene(organ, t + 1).name();
        c.evoLeft = GROW_HOURS;
        return null;
    }

    /** Every round and hour: a dying state survived, a rads stage crossed (each stage up counts, again after falling back). */
    static void watch(Character c) {
        if (!evolves(c) || c.dead) return;
        if (c.hp <= 0) c.evoDying = true;
        else if (c.evoDying) { c.evoDying = false; point(c, "a dying state survived"); }
        int s = Character.radStage(c.survival.getOrDefault(Rules.Stat.RADS, 0.0));
        for (int k = c.evoRadStage + 1; k <= s; k++) point(c, "the rads' stage " + k + " crossed");
        c.evoRadStage = s;
    }

    /** One game hour: the year's point and the growth; the grown gene goes to {@code c.evoGrown} for the bank. */
    static void hour(Character c, Random rnd) {
        if (!evolves(c) || c.dead) return;
        watch(c);
        c.evoYear += 1;
        if (c.evoYear >= YEAR_HOURS) { c.evoYear -= YEAR_HOURS; point(c, "a year"); }
        if (c.evoGrowing.isEmpty()) return;
        c.evoLeft -= 1;
        if (c.evoLeft > 1e-9) return;
        Data.Gene g = Data.gene(c.evoGrowing);
        c.evoGrowing = "";
        c.evoLeft = 0;
        if (g == null) return;
        int d = 1 + rnd.nextInt(6);
        if (d == 1) { c.news.add("evolution wastes (d6 1): instead of " + g.name() + " a mutation: " + c.rollMutation(rnd)); return; }
        lay(c, g.family(), g.tierNo());
        c.evoGrown.add(g.name());
        c.news.add("evolution (d6 " + d + "): " + g.name() + " has grown: " + g.text());
    }

    /** The sheet's line. */
    static String status(Character c) {
        return Txt.f(c.evoPoints) + " evolution points" + (c.evoGrowing.isEmpty() ? "" : "; " + c.evoGrowing + " grows, " + SheetView.hours(c.evoLeft) + " left");
    }

    // ------------------------------------------------------------------ the menu
    static void menu(Player p) {
        Character c = pl.character(p);
        if (!evolves(c)) { actions(p); return; }
        List<Component> lines = new ArrayList<>();
        lines.add(line(status(c), NamedTextColor.WHITE));
        lines.add(line("Points: +1 each dying state survived, each disease's last stage, each rads stage crossed; +1 a year. A tier up: T2 3, "
                + "T3 4, T4 5 points, grown in a month; a d6 at each growth, on a 1 a random mutation instead.", NamedTextColor.GRAY));
        List<Ui.Btn> b = new ArrayList<>();
        for (String o : organs()) {
            Data.Gene now = gene(o, Math.max(1, tier(c, o)));
            b.add(btn(offer(c, o), now == null ? "" : now.text(), x -> {
                String why = grow(c, o);
                say(x, why == null ? o + ": grows for a month (" + c.evoGrowing + ")" : "! " + why);
                if (why == null) tellGm(x.getName() + " (" + c.name + ") evolves: " + c.evoGrowing + " grows");
                menu(x);
            }));
        }
        if (p.hasPermission("falloutak.gm")) b.add(btn("GM: +1 evolution point", "a survival the plugin did not see", x -> {
            c.evoPoints += 1;
            tellGm(x.getName() + " gave " + c.name + " an evolution point (" + Txt.f(c.evoPoints) + ")");
            menu(x);
        }));
        Menus.menu(p, "Evolution: " + c.name, lines, b, Menus::actions);
    }
}
