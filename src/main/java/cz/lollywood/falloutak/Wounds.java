package cz.lollywood.falloutak;

import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.StringJoiner;

/**
 * THE WOUND CARE (part 4, `_notes/Fallout/04c-MEDICINE.md` §2, RULED rounds 5-7; TODO 17, BUILT 0.119.0). A wound through the skin
 * stays OPEN for its first hour ({@value #WINDOW} h: "at once" [EXAMPLE]); what is done to it then moves its class on the ladder of the
 * infection roll ({@link #LADDER}: `04b` §4's cut 2 %, gunshot 15 %, dirty or bite 40 %), and the roll comes when the hour is over
 * ({@link #hour}):
 * <ul>
 *   <li><b>clean and irrigate</b> (clean water, soap; boiled water is as good as saline): the class one better;</li>
 *   <li><b>alcohol or iodine</b> on the wound: one better at 60 % and over, half a class at 30-60 % (spirits, slivovice), nothing
 *   under 30 %; it stings (Pain 10); on an operation's wound (the medic's hands and blade cleaned so) no infection roll at all;</li>
 *   <li><b>sewn shut at once</b> (a Medicine check): a dirty wound one worse (leave it open, close it days later); a clean one heals
 *   faster (the healing rate +1 for 3 days [EXAMPLE]).</li>
 * </ul>
 * Vinegar on a wound infection with green pus is the disease's action (× 0.8 while local, like honey). [EXAMPLE, mine: the hour, the
 * ladder's ends (a cleaned cut 1 %, a dirty wound sewn shut 60 %), half a class as half the way, the stitches' check and +1.]
 */
final class Wounds {
    private Wounds() {}

    static final double WINDOW = 1;
    /** The roll by the class: clean, a cut, a gunshot, dirty or a bite, dirty and sewn shut. */
    static final double[] LADDER = {1, 2, 15, 40, 60};
    static final int SEW_NEED = 20;
    /** The hours till the same wound is sewn again after a failure ({@link Try}). */
    static final double SEW_AGAIN = 0.25;
    static final double SEW_HOURS = 72, STING = 10;

    /** An open wound: its class, the hour it came, how far its class moved, what was done, an operation's. */
    static final class Wound {
        public String cls = "gunshot";
        public double at, shift;
        public boolean irrigated, antiseptic, sewn, surgical, clean;

        Wound() {}

        Wound(String cls, double at, boolean surgical) { this.cls = cls; this.at = at; this.surgical = surgical; }
    }

    static int index(String cls) {
        return switch (cls) {
            case "cut" -> 1;
            case "dirty", "bite" -> 3;
            default -> 2;
        };
    }

    /** Its infection roll in % now (the ladder, half steps half the way; Filthy × 2 as `04b` round 9). */
    static double pct(Character c, Wound w) {
        double i = Math.max(0, Math.min(LADDER.length - 1, index(w.cls) + w.shift + c.other("wound_worse")));   // TODO 269: harm nobody feels is tended late
        int lo = (int) Math.floor(i);
        double p = lo >= LADDER.length - 1 ? LADDER[LADDER.length - 1] : LADDER[lo] + (i - lo) * (LADDER[lo + 1] - LADDER[lo]);
        return p * (c.unwashedDays >= 7 ? 2 : 1);
    }

    /** A wound through the skin opens (a hit, a bite, an operation's cut): its roll waits for the hour. */
    static void open(Character c, String cls, boolean surgical) {
        if (c.dead) return;
        c.openWounds.add(new Wound(cls, c.now(), surgical));
    }

    /** The hour: each wound past its first hour rolls its infection (and tetanus, not for a cut or an operation) and is no longer open. */
    static String hour(Character c, Random rnd) {
        if (c.openWounds.isEmpty()) return null;
        StringJoiner j = new StringJoiner("; ");
        for (Wound w : new ArrayList<>(c.openWounds)) {
            if (c.now() - w.at < WINDOW - 1e-9 && !c.dead) continue;
            c.openWounds.remove(w);
            if (c.dead || w.clean) continue;
            String r = Diseases.woundRoll(c, w.cls, pct(c, w), !w.surgical, rnd);
            if (r != null) j.add(r);
        }
        return j.length() == 0 ? null : j.toString();
    }

    /** Alcohol's strength in % → the share of a class it takes off: 60 % and over 1, 30-60 % ½, under 30 % 0 (RULED round 7). */
    static double strength(double alcoholPct) { return alcoholPct >= 60 ? 1 : alcoholPct >= 30 ? 0.5 : 0; }

    /** What an antiseptic item is worth: povidone-iodine, the antiseptic and spirit (96 %) in full. */
    static final Map<String, Double> ANTISEPTICS = new LinkedHashMap<>();
    static {
        ANTISEPTICS.put("Povidone-iodine", 100.0);
        ANTISEPTICS.put("Antiseptic", 100.0);
        ANTISEPTICS.put("Spirit", 96.0);
    }

    /** The clean water that irrigates: boiled, chlorinated, purified, saline (filtered water still carries germs). */
    static final List<String> IRRIGATE = List.of("Saline", "Boiled water", "Chlorinated water", "Purified water");

    /**
     * An act on open wound {@code i} (0 = the newest): "irrigate", "antiseptic" ({@code alcohol} its strength in %), "sew" ({@code medicine}
     * the medic's; NaN = the GM's word). Returns what happened, or "! why not".
     */
    static String treat(Character c, int i, String act, double alcohol, double medicine, Random rnd) {
        if (c.openWounds.isEmpty()) return "! no open wound (a wound is open for its first hour)";
        if (i < 0 || i >= c.openWounds.size()) return "! no such wound (1-" + c.openWounds.size() + ")";
        Wound w = c.openWounds.get(c.openWounds.size() - 1 - i);
        double before = pct(c, w);
        switch (act) {
            case "irrigate" -> {
                if (w.irrigated) return "! already irrigated";
                w.irrigated = true;
                w.shift -= 1;
                return "the wound irrigated with clean water: its infection roll " + Txt.f(before) + " → " + Txt.f(pct(c, w)) + " %";
            }
            case "antiseptic" -> {
                if (w.antiseptic) return "! the antiseptic is already on";
                double s = strength(alcohol);
                w.antiseptic = true;
                w.shift -= s;
                c.survival.put(Rules.Stat.PAIN, c.survival.getOrDefault(Rules.Stat.PAIN, 0.0) + STING);
                if (w.surgical && s >= 1) w.clean = true;
                return (s <= 0 ? "too weak an antiseptic (under 30 %): nothing" : "the antiseptic on (" + Math.round(alcohol) + " %"
                        + (s < 1 ? ", half a class" : "") + ")") + (w.clean ? ": the medic's hands and blade clean, no infection roll from the operation"
                        : ": its infection roll " + Txt.f(before) + " → " + Txt.f(pct(c, w)) + " %") + "; it stings (Pain +" + Math.round(STING) + ")";
            }
            case "sew" -> {
                if (w.sewn) return "! already sewn";
                double med = Double.isNaN(medicine) ? 99 : medicine;
                String no = Try.again(c, "sew");
                if (!no.isEmpty()) return no;
                Try.Roll roll = Try.at(null, med, SEW_NEED, rnd);
                if (!roll.ok()) {
                    Try.wait(c, "sew", SEW_AGAIN);
                    if (roll.fumble()) w.shift += roll.steps(1);
                    return "! the stitches do not hold" + roll.text("Medicine") + (roll.fumble() ? " and tear: its infection roll " + Txt.f(before) + " → " + Txt.f(pct(c, w)) + " %" : "") + "; again in 15 minutes";
                }
                w.sewn = true;
                boolean dirty = index(w.cls) + w.shift >= 3 - 1e-9;
                if (dirty) {
                    w.shift += 1;
                    return "a DIRTY wound sewn shut at once: its infection roll " + Txt.f(before) + " → " + Txt.f(pct(c, w)) + " % (leave a dirty wound open, close it days later)";
                }
                Meds.keepStronger(c, new Character.Effect("Sutured wound", "treatment", "treatment:sutures", false, new int[7],
                        new LinkedHashMap<>(Map.of("healing_rate", 1.0)), SEW_HOURS, null, 100), "healing_rate");
                return "the clean wound sewn: it heals faster (the healing rate +1 for 3 days)";
            }
            default -> { return "! irrigate, antiseptic or sew"; }
        }
    }

    /** The open wounds for the medic and the sheet. */
    static String show(Character c) {
        StringJoiner j = new StringJoiner("\n");
        int n = c.openWounds.size();
        for (int k = 0; k < n; k++) {
            Wound w = c.openWounds.get(n - 1 - k);
            double left = Math.max(0, WINDOW - (c.now() - w.at)) * 60;
            List<String> done = new ArrayList<>();
            if (w.irrigated) done.add("irrigated");
            if (w.antiseptic) done.add("antiseptic");
            if (w.sewn) done.add("sewn");
            j.add("Open wound " + (k + 1) + ": " + (w.surgical ? "an operation's cut" : "a " + w.cls + " wound") + ", the infection roll "
                    + (w.clean ? "none (clean hands and blade)" : Txt.f(pct(c, w)) + " %") + " in " + Math.round(left) + " min"
                    + (done.isEmpty() ? "" : " (" + String.join(", ", done) + ")"));
        }
        return j.toString();
    }

    /** /sheet wound [open &lt;cut|gunshot|dirty|bite&gt; | irrigate|antiseptic|sew [n] [alcohol %]] (the GM's word: the checks pass). */
    static String command(Character c, String[] a, Random rnd) {
        if (a.length < 2) return c.openWounds.isEmpty() ? "No open wound." : show(c);
        if (a[1].equals("open")) {
            open(c, a.length > 2 ? a[2] : "gunshot", false);
            return show(c);
        }
        int n = a.length > 2 ? Integer.parseInt(a[2]) - 1 : 0;
        return treat(c, n, a[1], a.length > 3 ? Double.parseDouble(a[3]) : 100, Double.NaN, rnd);
    }

    // ------------------------------------------------------------------ the medic's items (04c §2)
    /** The best antiseptic he carries (its name), or null. */
    static String antisepticOf(Player p) {
        for (String n : ANTISEPTICS.keySet()) if (carries(p, n)) return n;
        return null;
    }

    /** The clean water he carries for irrigation, or null. */
    static String waterOf(Player p) {
        for (String n : IRRIGATE) if (carries(p, n)) return n;
        return null;
    }

    /** The 289th: one act on every open wound it has not been done to, as long as what it takes lasts (one of it a wound); what happened, or "! why not". */
    static String all(Player p, Character c, String act, double medicine, Random rnd) {
        boolean water = act.equals("irrigate");
        int n = 0;
        double from = 0, to = 0;
        for (int i = 0; i < c.openWounds.size(); i++) {
            Wound w = c.openWounds.get(c.openWounds.size() - 1 - i);
            if (water ? w.irrigated : w.antiseptic) continue;
            String with = water ? waterOf(p) : antisepticOf(p);
            if (with == null) break;
            double before = pct(c, w);
            if (treat(c, i, act, water ? 0 : ANTISEPTICS.get(with), medicine, rnd).startsWith("!")) continue;
            takeOne(p, with);
            n++;
            from = Math.max(from, before);
            to = Math.max(to, pct(c, w));
        }
        if (n == 0) return "! nothing left to do, or nothing to do it with";
        return (n == 1 ? "a wound" : n + " wounds") + (water ? " washed out with clean water" : " cleaned with an antiseptic, and it stings") + ": the infection roll " + Txt.f(from) + " → " + Txt.f(to) + " %";
    }

    static boolean carries(Player p, String name) {
        for (Map.Entry<String, Integer> e : Items.carried(p).entrySet()) {
            String[] t = Items.thing(e.getKey());
            if (t != null && t[3].equals(name) && e.getValue() > 0) return true;
        }
        return Meds.opened(p, name) > 0;   // TODO 7: an opened bottle's uses left
    }

    static boolean takeOne(Player p, String name) {   // TODO 7: a bottle of povidone-iodine is 3 uses (Meds.USES)
        return Meds.useOne(p, name, id -> { String[] t = Items.thing(id); return t != null && t[3].equals(name); });
    }
}
