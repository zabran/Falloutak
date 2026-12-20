package cz.lollywood.falloutak;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * A9, THE PARTS' MINIMUM (Marek 12-18, the 114th: *"make minimum amount of parts something reasonable for their worth. If we have too
 * little parts, it would make partial repairs impossible."*; the 115th: *"The parts minimum - 6."*): every assembled item takes at least
 * six units; an item short of them got a FINER UNIT of its dearest divisible row (the weapons' and armour's parts, Electronics,
 * Textile), a unit 1/k of the old one everywhere: its worth and kilos a unit 1/k, every count x k (`itemtypes.json` "split", written by
 * the Lore's `_tools/fallout_units.py`). This class knows the split and MIGRATES what was saved in older units: the stores' counts once
 * (the marker {@code units.json} beside the state holds the split it was last saved in), a carried thing by its own tag (the split it
 * was made in; none = before A9) whenever it comes into the base, a player joins or a saved game is loaded.
 */
final class Units {
    private Units() {}

    /** The marker: the split ("type|tier" → k) the saved state is in. */
    static final String MARKER = "units.json";
    /** A carried thing's split at its making (none: made before A9, every row at 1). */
    static NamespacedKey KEY;

    /** How many of today's units make one of the old (1 for a row not split). */
    static int k(String type, int tier) {
        Production.ItemType t = type == null ? null : Production.TYPES.get(type);
        Integer v = t == null || t.split == null ? null : t.split.get(String.valueOf(tier));
        return v == null || v < 1 ? 1 : v;
    }

    /** Today's split, "type|tier" → k. */
    static Map<String, Integer> now() {
        Map<String, Integer> m = new TreeMap<>();
        for (Production.ItemType t : Production.TYPES.values())
            if (t.split != null) t.split.forEach((tier, v) -> { if (v != null && v > 1) m.put(t.name + "|" + tier, v); });
        return m;
    }

    /** Today's units over those of {@code was} for a row ("type|tier" or "type|tier|rarity"); {@code was} null = every row at 1. */
    static double factor(Map<String, Integer> was, String row) {
        if (row == null) return 1;
        String[] r = row.split("\\|");
        if (r.length < 2) return 1;
        int tier;
        try { tier = Integer.parseInt(r[1]); } catch (NumberFormatException e) { return 1; }
        int old = was == null ? 1 : Math.max(1, was.getOrDefault(r[0] + "|" + tier, 1));
        return k(r[0], tier) / (double) old;
    }

    static int scale(int n, double f) { return f == 1 ? n : (int) Math.round(n * f); }

    static double scale(double n, double f) { return n * f; }

    /** A map keyed by rows, its counts in today's units. */
    static void scaleInts(Map<String, Integer> m, Map<String, Integer> was) {
        if (m != null) m.replaceAll((row, n) -> n == null ? null : scale(n, factor(was, row)));
    }

    static void scaleDoubles(Map<String, Double> m, Map<String, Integer> was) {
        if (m != null) m.replaceAll((row, n) -> n == null ? null : n * factor(was, row));
    }

    /** Whether the split {@code was} differs from today's for any row. */
    static boolean differs(Map<String, Integer> was) {
        Map<String, Integer> now = now();
        Map<String, Integer> w = was == null ? Map.of() : was;
        for (String r : now.keySet()) if (!now.get(r).equals(w.getOrDefault(r, 1))) return true;
        for (String r : w.keySet()) if (w.get(r) != null && w.get(r) != 1 && !w.get(r).equals(now.getOrDefault(r, 1))) return true;
        return false;
    }

    // ------------------------------------------------------------------ the marker
    /** The split the state in {@code dir} was saved in; null when there is no marker. */
    static Map<String, Integer> readMarker(Path dir) {
        Path f = dir == null ? null : dir.resolve(MARKER);
        if (f == null || !Files.isRegularFile(f)) return null;
        try {
            com.google.gson.JsonObject o = com.google.gson.JsonParser.parseString(Files.readString(f)).getAsJsonObject();
            Map<String, Integer> m = new TreeMap<>();
            if (o.has("split")) for (var e : o.getAsJsonObject("split").entrySet()) m.put(e.getKey(), e.getValue().getAsInt());
            return m;
        } catch (IOException | RuntimeException e) { return null; }
    }

    static void writeMarker(Path dir) {
        if (dir == null) return;
        com.google.gson.JsonObject o = new com.google.gson.JsonObject();
        o.addProperty("note", "A9: the split rows' units the saved state is counted in (\"type|tier\" -> today's units in one of the old)");
        com.google.gson.JsonObject s = new com.google.gson.JsonObject();
        now().forEach(s::addProperty);
        o.add("split", s);
        try { Files.createDirectories(dir); Files.writeString(dir.resolve(MARKER), o.toString()); } catch (IOException ignored) { }
    }

    // ------------------------------------------------------------------ a carried thing
    /** The row of a carried thing ("type|tier"), or null for anything else. */
    static String rowOf(String id) {
        String[] t = Items.thing(id);
        if (t == null) t = Items.ttrOf(id);
        return t == null ? null : t[0] + "|" + t[1];
    }

    /** The split a stack was made in: its tag, else 1 (before A9). */
    static int madeIn(ItemStack it) {
        if (it == null || KEY == null || !it.hasItemMeta()) return 1;
        Integer v = it.getItemMeta().getPersistentDataContainer().get(KEY, PersistentDataType.INTEGER);
        return v == null || v < 1 ? 1 : v;
    }

    /** Tags a new thing of a split row with today's split. */
    static ItemStack tag(ItemStack it, String id) {
        String row = rowOf(id);
        if (it == null || row == null || KEY == null) return it;
        String[] r = row.split("\\|");
        int k = k(r[0], Integer.parseInt(r[1]));
        if (k == 1) return it;
        ItemMeta m = it.getItemMeta();
        if (m == null) return it;
        m.getPersistentDataContainer().set(KEY, PersistentDataType.INTEGER, k);
        it.setItemMeta(m);
        return it;
    }

    /** A stack's units in today's units (its amount x today's k over the k it was made in). */
    static int unitsOf(ItemStack it) {
        if (it == null) return 0;
        String id = Items.id(it), row = rowOf(id);
        if (row == null) return it.getAmount();
        String[] r = row.split("\\|");
        return (int) Math.round(it.getAmount() * k(r[0], Integer.parseInt(r[1])) / (double) madeIn(it));
    }

    /** Every thing of a split row in the inventory into today's units (more stacks where it overflows: what does not fit is returned). */
    static List<ItemStack> convert(Inventory inv) {
        List<ItemStack> over = new ArrayList<>();
        if (inv == null) return over;
        ItemStack[] c = inv.getContents();
        for (int i = 0; i < c.length; i++) {
            ItemStack it = c[i];
            if (it == null || it.getType() == Material.AIR) continue;
            String id = Items.id(it), row = rowOf(id);
            if (row == null) continue;
            String[] r = row.split("\\|");
            int now = k(r[0], Integer.parseInt(r[1]));
            if (madeIn(it) == now) continue;
            int n = unitsOf(it);
            ItemStack one = tag(it.clone(), id);
            int max = Math.max(1, one.getMaxStackSize());
            one.setAmount(Math.min(max, n));
            inv.setItem(i, n > 0 ? one : null);
            for (n -= Math.min(max, n); n > 0; n -= Math.min(max, n)) {
                ItemStack more = one.clone();
                more.setAmount(Math.min(max, n));
                over.addAll(inv.addItem(more).values());
            }
        }
        return over;
    }

    /** The rows the stores hold, for a report: "type|tier" → today's k. */
    static Map<String, Integer> report() { return new LinkedHashMap<>(now()); }
}
