package cz.lollywood.falloutak;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * WHAT THE UNION'S STATE DOES TO THE MAP (the 242nd; the GM's switch, {@link Diplomacy.State#union}): with a government of one kind or another its order spreads over the land from where its patrols walk already, {@link #KM} a month
 * [mine, EXAMPLE]: there the tolls and taxes are the book's ({@link Tolls}), and its patrols clear the raiders' camps and bands (the 240th); the big tribes with a seat of their own stay a matter of the players. Its pockets stand
 * closer together at once ({@link #CLOSER}).
 */
final class Union {
    private Union() {}

    static final Map<String, Double> KM = Map.of("central", 15.0, "federation", 10.0, "loose", 4.0);
    static final Map<String, Integer> CLOSER = Map.of("central", 40, "federation", 30, "loose", 15);
    static final Map<String, String> NAME = Map.of("central", "one country", "federation", "a federation", "loose", "the old loose Union");
    /** Its pockets among the world's factions. */
    static final List<String> POCKETS = List.of("patrol:union", "army:union-alps", "army:union-pl", "community:krakow", "community:munich", "community:hamburg", "patrol:hungary");

    static String found(String how) {
        if (!how.isEmpty() && !KM.containsKey(how)) return "! " + how;
        Diplomacy.st.union = how;
        Diplomacy.st.unionDay = Diplomacy.day();
        if (!how.isEmpty()) for (int a = 0; a < POCKETS.size(); a++) for (int b = a + 1; b < POCKETS.size(); b++) Diplomacy.relate(POCKETS.get(a), POCKETS.get(b), CLOSER.get(how), "one Union again", "the game");
        Diplomacy.save();
        return how.isEmpty() ? "The Union has no government" : "The Union is " + NAME.get(how) + ": its order spreads by " + Math.round(KM.get(how)) + " km a month";
    }

    /** How far beyond its patrols' old land its order reaches now, km. */
    static double km() {
        Double a = KM.get(Diplomacy.st.union);
        return a == null ? 0 : a * Math.max(0, Diplomacy.day() - Diplomacy.st.unionDay) / 30.0;
    }

    /** The camps and bands its order has reached are cleared (every month, and when the map is read); the news. */
    static List<String> clear(WorldMap m) {
        List<String> out = new ArrayList<>();
        if (m == null || km() <= 0) return out;
        java.util.function.Predicate<WorldMap.Src> reached = s -> !"seat".equals(s.kind) && Tolls.km(m, s.i, s.j) <= 0;
        int n = 0;
        if (Travel.tick != null && m == Travel.map) {
            n = (int) Travel.tick.clear(reached)[0];
            if (n > 0 && Travel.tickFile != null) Travel.tick.save(Travel.tickFile);
        } else for (int k = 0; k < m.bases.size(); k++) {
            WorldMap.Src s = m.bases.get(k);
            if (s.lair || s.cleared || !"raiders".equals(s.type) || !reached.test(s)) continue;
            s.cleared = true;
            if (m == Travel.map) Travel.cleared.add(k);
            n++;
        }
        for (Map.Entry<String, float[]> e : m.coarse.entrySet()) {
            if (!WorldMap.raiderKind(e.getKey())) continue;
            for (int c = 0; c < e.getValue().length; c++)
                if (e.getValue()[c] > 0 && Tolls.km(m, (c / m.coarseW + 0.5) * m.coarseCell, (c % m.coarseW + 0.5) * m.coarseCell) <= 0) e.getValue()[c] = 0;
        }
        if (n > 0) out.add("! The Union's patrols cleared " + n + (n == 1 ? " camp" : " camps") + " of raiders: its order reaches " + Math.round(km()) + " km farther than it did");
        return out;
    }
}
