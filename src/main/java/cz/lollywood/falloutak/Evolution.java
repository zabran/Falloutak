package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;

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

    // ------------------------------------------------------------------ the organs at work (26th: *"why are the others not covered by
    // plugin? Please add them."*); by their genes' generic keys, so a grafted organ works in any body
    /** The wrist sting's attack mode and its uses a day. */
    static final String STING = "Wrist sting";
    static final int STINGS_A_DAY = 3;
    /** A pouch holds small items only, each at most this [mine]. */
    static final double POUCH_KG = 0.5;
    /** Putting an item into the pouch in rounds; drawing it is free (§8: 0 AP) [mine]. */
    static final int POUCH_IN_AP = 2;

    static int day(Character c) { return (int) Math.floor(c.now() / 24); }

    static int stingsLeft(Character c) {
        if (c.other("sting") <= 0) return 0;
        return c.evoStingDay != day(c) ? STINGS_A_DAY : Math.max(0, STINGS_A_DAY - c.evoStings);
    }

    /** The sting's poison when one is left today, else 0 (the battle's mode). */
    static int stingReady(Character c) { return c != null && stingsLeft(c) > 0 ? (int) Math.round(c.other("sting")) : 0; }

    static void stingUsed(Character c) {
        if (c.evoStingDay != day(c)) { c.evoStingDay = day(c); c.evoStings = 0; }
        c.evoStings++;
    }

    /** Keratin plates: DT +2 on the torso (T1), the arms (T2), the legs (T3), the head (T4); never the eyes or the groin [the order mine]. */
    static int plateDt(Character c, Rules.Part part) {
        int t = (int) Math.round(c.other("plates"));
        if (t <= 0 || part == null) return 0;
        int need = switch (part) { case TORSO -> 1; case LEFT_ARM, RIGHT_ARM -> 2; case LEFT_LEG, RIGHT_LEG, LEFT_FOOT, RIGHT_FOOT -> 3; case HEAD -> 4; default -> 99; };
        return t >= need ? 2 : 0;
    }

    /** Keratin plates with the torso bared (no armour piece on it): C −1. */
    static boolean bared(Character c) { return c.other("plates") > 0 && c.armourAt(Rules.Part.TORSO) == null; }

    /** The Issti antibody's share against a venom from this creature (its kind chosen once), else 0. */
    static double antibody(Character c, String from) {
        double a = c.other("antibody");
        return a > 0 && from != null && !c.evoVenom.isEmpty() && from.toLowerCase(Locale.ROOT).startsWith(c.evoVenom.toLowerCase(Locale.ROOT)) ? a : 0;
    }

    /** The venomous kinds the antibody may be made against (the creatures' data). */
    static List<String> venomous() {
        Set<String> l = new TreeSet<>();
        for (Arena.Foe f : Arena.FOES.values()) if (f.venom()) l.add(f.name());
        return new ArrayList<>(l);
    }

    /** Regeneration's pace (× a year for a limb, × the splint's six weeks); 1 without it or under Blood 75 % (paused). */
    static double regrowing(Character c) {
        double r = c.other("regrow");
        return r > 0 && c.fraction(Rules.Stat.BLOOD) >= 0.75 ? r : 0;
    }

    static double crippledHeal(Character c) {
        double f = c.other("crippled_heal");
        return f > 1 && c.fraction(Rules.Stat.BLOOD) >= 0.75 ? f : 1;
    }

    static int pouchSize(Character c) { return (int) Math.round(c.other("pouch")); }

    static double pouchKg(Character c) { double s = 0; for (String id : c.pouch) s += Items.kg(id); return s; }

    /** One game hour of the organs: a full day's food heals (Vampire mitochondria), a missing limb regrows (Regeneration). */
    static void organsHour(Character c) {
        if (c.dead) return;
        double heal = c.other("food_heal");
        if (heal > 0) {
            if (c.stageOf(Rules.Stat.FOOD, c.survival.getOrDefault(Rules.Stat.FOOD, c.max(Rules.Stat.FOOD)), c.max(Rules.Stat.FOOD)) != null) c.evoFed = false;
            if (Math.round(c.clock) % 24 == 0) {
                int n = Math.max(0, Math.min(c.hpMax() - c.hp, (int) Math.round(heal)));
                if (c.evoFed && n > 0 && !c.inArrest()) { c.hp += n; c.news.add("Vampire mitochondria: a full day's food heals " + n + " HP"); }
                c.evoFed = true;
            }
        }
        double rg = regrowing(c);
        if (rg <= 0) return;
        for (int i = 0; i < c.effects.size(); i++) {
            Character.Effect e = c.effects.get(i);
            if (!e.slot().startsWith("limb:") || !e.source().equals("injury")) continue;
            String limb = e.slot().substring(5).replace('_', ' ');
            double h = e.other().getOrDefault("regrow_h", 0.0) + rg;   // a limb in a year at T1, t times as fast
            if (h >= YEAR_HOURS) { c.effects.remove(i--); c.news.add("Regeneration: the " + limb + " has grown back"); continue; }
            Map<String, Double> o = new LinkedHashMap<>(e.other());
            o.put("regrow_h", h);
            o.put("efficiency", Math.floor(100 * h / YEAR_HOURS));
            c.effects.set(i, new Character.Effect("Regrowing " + limb, e.source(), e.slot(), true, e.mods(), o, 0, e.next(), e.condition()));
        }
    }

    /** The pouch: draw an item (free) or put a small carried one in. */
    static void pouch(Player p) {
        Character c = pl.character(p);
        int size = pouchSize(c);
        List<Component> lines = new ArrayList<>();
        lines.add(line("Pouch: " + c.pouch.size() + " of " + size + " small items (at most " + Txt.f(POUCH_KG) + " kg each); only a strip search "
                + "finds them; drawing one is free (0 AP), putting one in " + POUCH_IN_AP + " AP in rounds.", NamedTextColor.WHITE));
        List<Ui.Btn> b = new ArrayList<>();
        for (String id : new ArrayList<>(c.pouch))
            b.add(btn("Draw: " + Items.describe(id).split("\n")[0], "into your hand's inventory, 0 AP", x -> {
                if (c.pouch.remove(id)) x.getInventory().addItem(Items.make(id, 1));
                pouch(x);
            }));
        if (c.pouch.size() < size)
            for (Map.Entry<String, Integer> e : Items.carried(p).entrySet())
                if (Items.kg(e.getKey()) <= POUCH_KG + 1e-9)
                    b.add(btn("Put in: " + Items.describe(e.getKey()).split("\n")[0], Txt.f(Items.kg(e.getKey())) + " kg", x -> {
                        if (pl.battle.inBattle(x) && !pl.battle.spend(x, POUCH_IN_AP, "the pouch")) { pouch(x); return; }
                        if (c.pouch.size() < pouchSize(c) && Items.take(x, e.getKey())) c.pouch.add(e.getKey());
                        pouch(x);
                    }));
        Menus.menu(p, "Pouch", lines, b, Menus::actions);
    }

    /** A strip search of a body: what its pouch hides goes to the searcher. Returns what was found. */
    static String stripSearch(Player searcher, Character c) {
        if (c.pouch.isEmpty()) return "a strip search: nothing hidden on " + c.name;
        List<String> found = new ArrayList<>();
        for (String id : c.pouch) { searcher.getInventory().addItem(Items.make(id, 1)); found.add(Items.describe(id).split("\n")[0]); }
        c.pouch.clear();
        return "a strip search of " + c.name + " finds, hidden in a pouch under the skin: " + String.join(", ", found);
    }

    /** The sensing sense's reading of a foe in the fight: HP, Pain, Blood (0 AP); its uses a fight. */
    static String sense(Battle.Target t) {
        return t.name + ": HP " + t.hp + "/" + t.hpMax + ", Pain " + (t.machine ? "none (a machine)" : t.down || t.out ? "overwhelming" : "bearable")
                + ", Blood " + (t.machine ? "none" : Txt.f(Math.round(t.blood * 10) / 10.0)) + (t.bleeding > 0 ? ", bleeding " + Txt.f(t.bleeding) : "")
                + (t.poison > 0 ? ", Poison " + Txt.f(Math.round(t.poison)) : "");
    }

    /** The Issti antibody's venomous kind, chosen once (the GM may change it). */
    static void antibodyPick(Player p) {
        Character c = pl.character(p);
        if (!c.evoVenom.isEmpty() && !p.hasPermission("falloutak.gm")) { say(p, "! chosen already: " + c.evoVenom); actions(p); return; }
        pick(p, "Issti antibody: against", "One venomous kind, for good.", venomous(), v -> v, v -> "", (y, v) -> {
            c.evoVenom = v;
            say(y, "the Issti antibody: against " + v);
            tellGm(y.getName() + " (" + c.name + "): the Issti antibody against " + v);
            actions(y);
        }, Menus::actions);
    }

    /** The sensing sense in a fight: pick a foe, read him (0 AP); its readings a fight. */
    static void senseMenu(Player p) {
        Character c = pl.character(p);
        Battle.State st = pl.battle.state(p);
        if (st == null) { actions(p); return; }
        int left = (int) Math.round(c.other("sense")) - st.sensed;
        Map<String, Battle.Target> by = new LinkedHashMap<>();
        int i = 0;
        for (Battle.Target t : st.targets.values()) if (!t.dead && !t.ally) by.put(t.name + " #" + (++i), t);
        if (left <= 0 || by.isEmpty()) { say(p, left <= 0 ? "! no reading left this fight" : "! no foe in this fight"); actions(p); return; }
        pick(p, "Sensing sense", left + " left this fight; 0 AP.", new ArrayList<>(by.keySet()), k -> k, k -> "", (x, k) -> {
            st.sensed++;
            say(x, "Sensing sense: " + sense(by.get(k)));
            actions(x);
        }, Menus::actions);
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
        if (c.other("antibody") > 0)
            b.add(btn("Issti antibody: " + (c.evoVenom.isEmpty() ? "choose its venom" : "against " + c.evoVenom), "chosen once (the GM can change it)",
                    Evolution::antibodyPick));
        if (p.hasPermission("falloutak.gm")) b.add(btn("GM: +1 evolution point", "a survival the plugin did not see", x -> {
            c.evoPoints += 1;
            tellGm(x.getName() + " gave " + c.name + " an evolution point (" + Txt.f(c.evoPoints) + ")");
            menu(x);
        }));
        Menus.menu(p, "Evolution: " + c.name, lines, b, Menus::actions);
    }
}
