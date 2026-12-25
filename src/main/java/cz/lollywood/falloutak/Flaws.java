package cz.lollywood.falloutak;

import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.ListIterator;

/**
 * WHAT A BODY FULL OF METAL SUFFERS FROM (TODO 52, RULED 12-12; the numbers but the first and the last [mine]): the flaws that come with a gift of implants ({@link Gifts}, kind
 * {@code implants}), by the private cos.json's generic keys:
 * <ul>
 * <li><b>{@value #HEAT}</b>: that much Pain for a hard turn, one he ends with at most {@value #LEFT} AP unspent;</li>
 * <li><b>{@value #POWER}</b>: his implants eat a unit of Power II or better every so many days, from his pack or at home from the store (half a kilo of cells, ~100 Wh, against
 * the watt and a half three implants draw); with none they go dark one and all but the hardened and the passive ones ({@link Emp}), until he feeds them;</li>
 * <li><b>{@value #METAL}</b>: water and lightning hurt the metal: every implant and prosthesis loses the current's points in % of its condition, and {@value #SOAK} % an hour under water;</li>
 * <li>the fourth is a plain malus of his Charisma, no key.</li>
 * </ul>
 */
final class Flaws {
    private Flaws() {}

    static final String HEAT = "flaw_heat", POWER = "flaw_power", METAL = "flaw_metal";
    static final int LEFT = 1, SOAK = 10;

    /** The turn is over with {@code left} AP unspent: the metal's heat, or "". */
    static String turn(Character c, int left) {
        double heat = c.other(HEAT);
        if (heat <= 0 || left > LEFT || c.implants().isEmpty()) return "";
        c.addPain(heat);
        return "the implants run hot: Pain +" + Txt.f(heat);
    }

    /** Lightning, a shock, a live wire: {@code e} points of current that got through; what it did to the metal, or "". */
    static String current(Character c, int e) { return c.other(METAL) > 0 && e > 0 ? wear(c, e, "the current burns the metal") : ""; }

    /** An hour in the water. */
    static String water(Character c) { return c.other(METAL) > 0 ? wear(c, SOAK, "the water gets into the metal") : ""; }

    private static String wear(Character c, double by, String why) {
        List<String> l = new ArrayList<>();
        for (ListIterator<Character.Effect> it = c.effects.listIterator(); it.hasNext(); ) {
            Character.Effect e = it.next();
            if (!e.worn() || e.condition() <= 0) continue;
            Character.Effect n = e.withCondition(e.condition() - by);
            it.set(n);
            l.add(Emp.base(e.name()) + " " + Math.round(n.condition()) + " %" + (n.condition() <= 0 ? " (BROKEN)" : ""));
        }
        return l.isEmpty() ? "" : why + ": " + String.join(", ", l);
    }

    // ------------------------------------------------------------------ the implants' own hunger
    /** An hour passes: fed when their last cell is empty; the news, or null. {@code p} = the player, null when he is not here (they wait for him). */
    static String hour(FalloutakPlugin pl, Player p, Character c) {
        if (c.other(POWER) <= 0 || !starved(c).isEmpty() || c.implants().isEmpty()) return null;
        if (c.implantsFed < 0) c.implantsFed = c.clock + days(c) * 24;   // the first cell came with them
        if (c.clock < c.implantsFed || p == null || c.dead) return null;
        if (cell(pl, p, c)) { c.implantsFed = c.clock + days(c) * 24; return "your implants took a unit of Power (good for " + Txt.f(days(c)) + " days)"; }
        List<String> l = new ArrayList<>();
        for (Character.Effect e : new ArrayList<>(c.implants())) {
            String b = Emp.base(e.name());
            if (Emp.PASSIVE.contains(b) || Emp.SHIELDED.contains(b)) continue;
            c.effects.remove(e);
            c.implantsOff.add(e);
            c.implantsStarved.add(e.name());
            l.add(b);
        }
        return l.isEmpty() ? null : "NO POWER for your implants: dark till you feed them (Actions): " + String.join(", ", l);
    }

    static double days(Character c) { return Math.max(0.5, c.other(POWER)); }

    /** Those dark for want of power, not by an EMP. */
    static List<Character.Effect> starved(Character c) {
        List<Character.Effect> l = new ArrayList<>();
        for (Character.Effect e : c.implantsOff) if (c.implantsStarved.contains(e.name())) l.add(e);
        return l;
    }

    /** A unit of Power II or better: from his pack, at home from the store. */
    private static boolean cell(FalloutakPlugin pl, Player p, Character c) {
        if (Battle.removeIds(p, Flaws::isCell, 1) > 0) return true;
        if (c.outside || pl.base == null) return false;
        for (int t = Machines.POWER_TIER; t <= 4; t++) if (pl.base.takeUnits("Power", t, 0, 1) > 0) { pl.base.save(); return true; }
        return false;
    }

    static boolean isCell(String id) { String[] t = Items.thing(id); return t != null && t[0].equals("Power") && Integer.parseInt(t[1]) >= Machines.POWER_TIER; }

    static String feed(FalloutakPlugin pl, Player p, Character c) {
        List<Character.Effect> l = starved(c);
        if (l.isEmpty()) return "! they have their power";
        if (!cell(pl, p, c)) return "! no unit of Power II or better in your pack" + (c.outside ? "" : " or in the store");
        c.implantsOff.removeAll(l);
        c.effects.addAll(l);
        c.implantsStarved.clear();
        c.implantsFed = c.clock + days(c) * 24;
        return "Your implants wake: " + String.join(", ", l.stream().map(e -> Emp.base(e.name())).toList()) + " (good for " + Txt.f(days(c)) + " days).";
    }

    static void button(FalloutakPlugin pl, Player p, Character c, List<Ui.Btn> b) {
        if (!starved(c).isEmpty()) b.add(Menus.btn("Feed your implants", "a unit of Power II or better, from your pack or at home from the store: they work again for " + Txt.f(days(c)) + " days",
                x -> { Menus.say(x, feed(pl, x, pl.character(x))); pl.save(x.getUniqueId()); Menus.actions(x); }));
    }
}
