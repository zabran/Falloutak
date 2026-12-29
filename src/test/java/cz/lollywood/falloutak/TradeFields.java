package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.io.DataOutputStream;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * WHAT A MERCHANT'S ROAD COSTS (TODO 115; Marek 12-28, the 241st: *"yes, but with full cost, i.e. risks attached, tolls etc."*). Not a
 * test: it runs only when FALLOUTAK_FIELDS names a file to write and FALLOUTAK_SIM_MAP a world map (the GM's own, never in this
 * repository). For every block of {@value #BLOCK} sectors it draws four-hour windows as a caravan's danger does ({@link Caravans#danger}:
 * {@link Travel#meetings}, {@link Travel#drawAll}) and settles each meeting by the caravans' own rules (seen in time, weighed, a toll, a
 * quarter of the goods, overrun, the casualties), for each number of guards of {@link #GUARDS}. What a REGULAR merchant pays otherwise
 * than a stranger [mine]: he holds each power's pass (the 33rd's 3 %, counted on the map, not here), so in the Union's land nobody tolls him; out of
 * it everybody does, as they like ({@link Tolls}, the 242nd). Twice: the main road shut, and open.
 */
class TradeFields extends MockGame {
    static final int BLOCK = 4, DRAWS = 12, PEOPLE = 4, ANIMALS = 20;   // a lean crew (the 37th's best): the drivers, and as many guards as the road asks for
    static final int[] GUARDS = {0, 3, 6, 10, 16};
    static final int COLS = GUARDS.length * 3;

    @AfterEach
    void noSim() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.weatherSet = false; Travel.safe.clear(); }

    /** One figure's strength of a kind (its statblock's harm before it falls), the mean of many. */
    static double unit(String kind) {
        Arena.Foe f = Arena.foe(kind);
        if (f == null) return 0;
        Random r = new Random(kind.hashCode());
        double s = 0;
        for (int k = 0; k < 60; k++) s += Arena.target(f, f.name(), r).xp / Rules.KILL_XP;
        return s / 60;
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "FALLOUTAK_FIELDS", matches = ".+")
    void fields() throws Exception {
        WorldMap m;
        try (Reader rd = Files.newBufferedReader(Path.of(System.getenv("FALLOUTAK_SIM_MAP")))) { m = WorldMap.read(rd); }
        Arena.use = world;
        Travel.use(m);
        Travel.weather = "clear";
        Travel.weatherSet = true;
        int season = Integer.parseInt(System.getenv().getOrDefault("FALLOUTAK_SEASON", "3"));   // autumn: "most caravans and travel ... will clearly happen in autumn" (36th)
        int scout = Integer.parseInt(System.getenv().getOrDefault("FALLOUTAK_SCOUT", "40"));   // the merchant's own way-finder: an ordinary one, Survival 40 [mine]
        Tolls.km(m, 1, 1);   // the Union's land worked out once, before the threads
        final double man = unit("traders"), guard = unit("patrol:towns");
        Map<String, Double> unit = new java.util.HashMap<>();
        for (WorldMap.Kind k : m.kinds.values()) unit.put(k.key(), unit(k.key()));
        System.out.printf(java.util.Locale.ROOT, "STRENGTH a trader %.2f, a guard %.2f; a party of the raiders: %s%n", man, guard, m.kinds.values().stream().filter(Talks::raiderKind)
                .map(k -> k.key() + " " + Math.round(k.party() * unit.get(k.key()))).toList());
        int h = m.h / BLOCK, w = m.w / BLOCK;
        float[][] rows = new float[h][];
        for (int bi = 0; bi < h; bi += 12) for (int bj = 0; bj < w; bj += 12) m.table(bi * BLOCK, bj * BLOCK, season, true);   // the map's own caches filled by one thread first
        var pool = new java.util.concurrent.ForkJoinPool(Integer.parseInt(System.getenv().getOrDefault("FALLOUTAK_THREADS", "3")));
        pool.submit(() -> java.util.stream.IntStream.range(0, h).parallel().forEach(bi -> {
            float[] line = new float[w * 2 * COLS];
            Random rnd = new Random(461L * bi);
            for (int bj = 0; bj < w; bj++) {
                int i = bi * BLOCK + BLOCK / 2, j = bj * BLOCK + BLOCK / 2;
                List<WorldMap.Row> table = null;
                while (table == null) try { table = m.table(i, j, season, true); } catch (java.util.ConcurrentModificationException e) { Thread.onSpinWait(); }
                double hz = WorldMap.total(table) * Travel.WINDOW_H;
                if (hz <= 0) continue;
                block(line, bj * 2 * COLS, table, hz, Travel.conditions(m.terrainAt(i, j), 12, "clear"), scout, man, guard, unit, Tolls.km(m, i, j), rnd);
            }
            rows[bi] = line;
        })).get();
        pool.shutdown();
        try (DataOutputStream out = new DataOutputStream(new java.io.BufferedOutputStream(Files.newOutputStream(Path.of(System.getenv("FALLOUTAK_FIELDS")))))) {
            out.writeInt(h); out.writeInt(w); out.writeInt(GUARDS.length);
            for (float[] l : rows) for (float v : l) out.writeFloat(v);
        }
    }

    /** Every kind a market holds: the research page's and the rest. */
    static java.util.Set<String> all() { java.util.Set<String> l = new java.util.LinkedHashSet<>(Barter.KINDS); l.addAll(List.of("Gear and tools", "Livestock", "Chemicals", "Seeds", "Power", "Explosives", "Rounds")); return l; }

    /** What every town's own land gives (its plenty of each kind without the makers and the salt: those are the roads' to bring), and the makers. */
    @Test
    @EnabledIfEnvironmentVariable(named = "FALLOUTAK_TOWNS", matches = ".+")
    void towns() throws Exception {
        WorldMap m;
        try (Reader rd = Files.newBufferedReader(Path.of(System.getenv("FALLOUTAK_SIM_MAP")))) { m = WorldMap.read(rd); }
        Arena.use = world;
        Travel.use(m);
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        Map<String, Map<String, Double>> towns = new java.util.LinkedHashMap<>();
        for (WorldMap.Place q : m.places) {
            if (!q.kind().equals("town")) continue;
            Map<String, Double> land = Barter.landAt(m, q.i(), q.j());
            land.keySet().removeIf(k -> k.startsWith(Barter.SRC));
            Map<String, Double> l = new java.util.LinkedHashMap<>();
            for (String k : all()) l.put(k, k.equals(Barter.SALT) ? -1.0 : Math.round(Barter.plenty(k, land) * 1000) / 1000.0);
            towns.put(q.name(), l);
        }
        out.put("towns", towns);
        out.put("kinds", Barter.KINDS);
        out.put("sources", Barter.SOURCES);
        out.put("salt", Barter.SALT_WORKS);
        out.put("keepDay", Talks.keepDay());
        Map<String, double[]> worth = new java.util.LinkedHashMap<>();
        for (String k : all()) for (int t = 1; t <= 4; t++) if (!k.equals(Barter.SALT)) worth.put(k + "|" + t, new double[]{Talks.valueD(k, t, 1), Items.unitKg(k, t, 1)});
        worth.put("Salt|1", new double[]{Talks.valueD("Chemicals", 1, 2), Items.unitKg("Chemicals", 1, 2)});
        out.put("worth", worth);
        Files.writeString(Path.of(System.getenv("FALLOUTAK_TOWNS")), new com.google.gson.Gson().toJson(out));
    }

    /**
     * A block's hour of walking: for the main road shut and open, for each number of guards {the goods' share lost, the tolls as a share of what he carries (summed as -ln(1 - share)), the men lost}. The tolls: {@link Tolls}: in the
     * Union's land none (he holds its pass, counted on the map), outside every town's patrol by its whim, raiders the wild's.
     */
    static void block(float[] line, int at, List<WorldMap.Row> table, double hz, int cond, int scout, double man, double guard, Map<String, Double> unit, double km, Random rnd) {
        double p = (1 - Math.exp(-hz)) / DRAWS / Travel.WINDOW_H, wild = WILD;
        for (int n = 0; n < DRAWS; n++)
            for (WorldMap.Encounter e : Travel.drawAll(table, Travel.meetings(hz, rnd), rnd)) {
                WorldMap.Kind k = e.kind();
                boolean raider = Talks.raiderKind(k), fight = e.type().equals("fight"), talk = e.type().equals("talk") && raider;
                if (!fight && !talk) continue;   // the patrols' tolls below, by the day
                double theirs = e.count() * unit.getOrDefault(k.key(), 0.0);
                boolean seen = fight && scout >= cond + Travel.targetTerm(k, e.count(), rnd.nextDouble() < k.stealth());
                for (int d1 = 0; d1 < 2; d1++) {
                    boolean calmed = d1 == 1 && (k.key().equals("raiders:airmen") || k.key().equals("raiders:d1"));
                    if (calmed && k.key().equals("raiders:airmen")) continue;
                    for (int g = 0; g < GUARDS.length; g++) {
                        int c = at + d1 * COLS + g * 3;
                        double mine = PEOPLE * man + GUARDS[g] * guard, r = theirs / mine;
                        if (calmed) line[c + 1] += (float) (p * wild / 4);
                        else if (fight) {
                            if (seen || theirs <= 0 || raider && mine >= Caravans.STRONG * theirs) continue;
                            if (r >= 1) line[c] += (float) (p * Crews.LOST_FLEEING);
                            line[c + 2] += (float) (p * Crews.casualties(r) * (GUARDS[g] + PEOPLE));
                        } else if (mine < theirs) {
                            if (theirs < Caravans.STRONG * mine) line[c + 1] += (float) (p * wild);
                            else line[c] += (float) (p * Tolls.WILD / 2);
                        }
                    }
                }
            }
        if (km <= 0) return;
        double whim = Tolls.meanLog(Tolls.top(km));
        for (WorldMap.Row row : table) {
            if (!Caravans.patrolKind(row.kind()) || Arena.faction(row.kind().key()) != null) continue;   // a power's: its pass
            for (int c = 0; c < 2 * GUARDS.length; c++) line[at + c * 3 + 1] += (float) ((1 - Math.exp(-24 * row.peace())) / 24 * whim);   // once a day
        }
    }

    private static final double WILD = Tolls.meanLog(Tolls.WILD);
}
