package cz.lollywood.falloutak;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * WHAT THE ROADS BRING (TODO 115, the 241st). Marek on the prices: *"yes, but with full cost, i.e. risks attached, tolls etc."*; on the hubs: *"Big hub should be more about the amount of people there than market
 * share. But it should count as well. Please, use these 2 variables to set it."* Both are worked out beforehand on the GM's own map (the lore's `fallout_trade_prices.py`, `fallout_trade_hubs.py`) and read here from the
 * private {@value #FILE}: {"kinds": [..], "prices": {"shut": {town: [plenty of each kind]}, "open": {..}}, "hubs": {"shut": {town: Economy}, "open": {..}}}, twice, for one road changes them all: THE D1 SHUT AND OPEN.
 * <ul>
 * <li>a town's plenty of a kind (−1 half as dear again .. +1 a third cheaper) = what its people make and what reaches it, whichever is cheaper, the keep, guards, tolls, losses and the merchant's profit in it: it stands
 * for the 25 km circles round the makers ({@link Barter#sources}), which stay for who MAKES a thing (the producers) and wherever no such file is;</li>
 * <li>a hub's traders have 150 of Economy, a big one's 200 (the 20th), beside the GM's own config "trade.hubs", which wins.</li>
 * </ul>
 */
final class Roads {
    private Roads() {}

    static final String FILE = "roads.json", ROAD = "road:", D1 = "road:d1";

    static final Map<String, float[]> SHUT = new LinkedHashMap<>(), OPEN = new LinkedHashMap<>();
    static final Map<String, Integer> HUBS_SHUT = new LinkedHashMap<>(), HUBS_OPEN = new LinkedHashMap<>();
    static final List<String> KINDS = new ArrayList<>();

    static void load(Path folder) {
        clear();
        try {
            String t = Store.readText(folder.resolve(FILE));
            if (t != null) read(JsonParser.parseString(t).getAsJsonObject());
        } catch (Exception e) { clear(); if (Menus.pl != null) Menus.pl.getLogger().warning(FILE + ": " + e); }
    }

    static void clear() { SHUT.clear(); OPEN.clear(); HUBS_SHUT.clear(); HUBS_OPEN.clear(); KINDS.clear(); }

    static void read(JsonObject o) {
        for (JsonElement e : o.getAsJsonArray("kinds")) KINDS.add(e.getAsString());
        JsonObject p = o.getAsJsonObject("prices"), h = o.getAsJsonObject("hubs");
        for (String s : List.of("shut", "open")) {
            for (var e : p.getAsJsonObject(s).entrySet()) {
                float[] f = new float[KINDS.size()];
                for (int k = 0; k < f.length; k++) { JsonElement v = e.getValue().getAsJsonArray().get(k); f[k] = v.isJsonNull() ? Float.NaN : v.getAsFloat(); }
                (s.equals("shut") ? SHUT : OPEN).put(e.getKey(), f);
            }
            for (var e : h.getAsJsonObject(s).entrySet()) (s.equals("shut") ? HUBS_SHUT : HUBS_OPEN).put(e.getKey(), e.getValue().getAsInt());
        }
    }

    static boolean loaded() { return !SHUT.isEmpty(); }

    /** The D1 lets carts through: {@value #D1} stands among the tolls, or the GM said so. */
    static boolean open() { return Diplomacy.st.tolls.containsKey(D1); }

    /** The GM opens or shuts it by hand (a quarrel, a blown bridge). */
    static String set(boolean open) {
        if (open == open()) return "The D1 is " + (open ? "open" : "shut") + " already";
        if (open) Diplomacy.st.tolls.put(D1, 0.0); else Diplomacy.st.tolls.remove(D1);
        Diplomacy.save();
        return "The D1 is " + (open ? "OPEN: the markets and the hubs take the new roads" : "SHUT again: the markets take the old roads");
    }

    /** A town's plenty of a kind by the roads, or null (no such file, town or kind, or nothing reaches it). */
    static Double plenty(String town, String kind) {
        float[] f = town == null ? null : (open() ? OPEN : SHUT).get(town);
        int k = KINDS.indexOf(kind);
        return f == null || k < 0 || Float.isNaN(f[k]) ? null : (double) f[k];
    }

    static Map<String, Integer> hubs() { return open() ? HUBS_OPEN : HUBS_SHUT; }

    /** The land's map with what the roads bring to the market of the nearest town in reach. */
    static void onto(Map<String, Double> land, WorldMap m, double i, double j) {
        if (!loaded()) return;
        WorldMap.Place q = m.nearest(i, j);
        if (q == null || !q.kind().equals("town") || m.km(i, j, q.i() + 0.5, q.j() + 0.5) > Barter.MARKET_KM) return;
        for (String k : KINDS) { Double p = plenty(q.name(), k); if (p != null) land.put(ROAD + k, p); }
    }
}
