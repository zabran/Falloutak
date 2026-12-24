package cz.lollywood.falloutak;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * THE ARMOUR UPGRADES (05b §3, TODO 30, RULED 11-28, Marek: *"I definitely want upgrades. It can work similarily as the weapons
 * upgreades/accessories, maybe even share type."*; 0.126.0): designs of the accessories' group, one a slot on a piece (the shell,
 * the inside), kept on the piece's item like a gun's accessories and fitted with {@code /sheet fit} (Crafting
 * {@value Accessories#FIT_CRAFTING}). Their effects on the piece they are on, from One Man's Trash's armour bench and New Vegas's
 * reinforced and lightweight finds [EXAMPLE, mine 11-18]: the protections by the piece's condition as its own, the weight on it.
 */
final class Upgrades {
    private Upgrades() {}

    /** The two slots of a piece: the shell (outside) and the inside. */
    static final List<String> SLOTS = List.of("Armour shells", "Armour linings");

    /** What an upgrade adds to its piece: DT and DR (in %) by damage type, the weight's factor, radiation resistance in % of the
     *  whole outfit (by the slot's share). */
    record Effect(Map<String, Integer> dt, Map<String, Integer> dr, double weight, double rad) {}

    static final Map<String, Effect> EFFECTS = new LinkedHashMap<>();
    static {
        EFFECTS.put("Reinforced plates", new Effect(Map.of("Normal", 1), Map.of("Normal", 5), 1.2, 0));   // riveted plates over it
        EFFECTS.put("Lightweight cut", new Effect(Map.of("Normal", -1), Map.of(), 0.7, 0));               // cut down, lighter straps
        EFFECTS.put("Padded lining", new Effect(Map.of("Isolation", 4), Map.of("Isolation", 10, "Fire", -10), 1, 0));   // fur or felt: it burns
        EFFECTS.put("Hide backing", new Effect(Map.of("Normal", 1), Map.of("Fire", 5), 1, 5));            // raw-hide panels behind
    }

    /** The upgrades kept on a piece ("slot=name;slot=name", the accessories' own form) as slot -> name. */
    static Map<String, String> decode(String s) {
        Map<String, String> m = new LinkedHashMap<>();
        if (s == null || s.isEmpty()) return m;
        for (String part : s.split(";")) {
            int i = part.indexOf('=');
            if (i > 0) m.put(part.substring(0, i), part.substring(i + 1));
        }
        return m;
    }

    static String encode(Map<String, String> m) {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, String> e : m.entrySet())
            if (SLOTS.contains(e.getKey()) || e.getKey().equals(Makes.SLOT)) b.append(b.length() > 0 ? ";" : "").append(e.getKey()).append('=').append(e.getValue());
        return b.toString();
    }

    private static Iterable<Effect> on(Character.Worn w) {
        java.util.ArrayList<Effect> l = new java.util.ArrayList<>();
        if (w != null) for (String n : decode(w.upgrades()).values()) { Effect e = EFFECTS.getOrDefault(n, Makes.ON_PIECE.get(n)); if (e != null) l.add(e); }
        return l;
    }

    /** The DT its upgrades add to the piece for this damage type. */
    static int dt(Character.Worn w, String type) { int s = 0; for (Effect e : on(w)) s += e.dt().getOrDefault(type, 0); return s; }

    /** The DR (in %) its upgrades add to the piece for this damage type (a lining's Fire DR is negative: it burns). */
    static double dr(Character.Worn w, String type) { double s = 0; for (Effect e : on(w)) s += e.dr().getOrDefault(type, 0); return s; }

    /** The weight's factor from its upgrades (reinforced x 1.2, lightweight x 0.7). */
    static double weight(Character.Worn w) { double f = 1; for (Effect e : on(w)) f *= e.weight(); return f; }

    /** The radiation resistance (in %) its upgrades give the whole outfit, by the slot's share. */
    static double rad(Character.Worn w) {
        double s = 0;
        for (Effect e : on(w)) s += e.rad();
        return w == null ? 0 : s * Character.SLOT_SHARE.getOrDefault(w.slot(), 0.0);
    }

    /** An upgrade's design (the accessories' group, a slot of a piece), or null. */
    static Production.Design design(String id) {
        Production.Design d = Accessories.design(id);
        return d != null && SLOTS.contains(d.category) ? d : null;
    }
}
