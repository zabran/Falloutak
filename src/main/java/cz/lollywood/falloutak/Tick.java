package cz.lollywood.falloutak;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * `09d` §6's WEEKLY TICK inside the plugin (round 3, Marek 11-23: *"the weekly tick inside the plugin ... please continue with that."*):
 * `LollyWood-Lore/_tools/fallout_danger_sim.py`'s `Tick.step` ported line by line on the world map's own bases and lairs, so the camps
 * move as the game's weeks pass [every rule and number the simulation's, tested there with `--test`]:
 * <ol>
 *   <li><b>food:</b> each base claims a share of the villagers in its reach (its fighters x e^(−d / (reach/2))), a ghoul faction none;
 *   fed above its need it grows by recruits, hungry it starves; a little loss to fights and disease; the need: the raiders' food over
 *   their fighters at the start, apart in the district's box and in the region round it (`09j` H);</li>
 *   <li><b>the record:</b> the region's raiders scaled to the run of record (`09b`), less what clearing took off;</li>
 *   <li><b>where:</b> a hungry hidden camp or band moves to better ground in its group's (2-10 km), a fed one now and then when much
 *   better opens; a seat grown by a quarter sends a new hidden camp out; a camp over 40 or a band over 15 splits; a small one joins a
 *   mate with room; never onto held ground;</li>
 *   <li><b>the creatures:</b> the spring births and the winter, deaths rising with the species' density against the land's capacity,
 *   hunting near the living (boar, dogs, wolves), new lairs founded from overfull ones, at most 1.6 x the start's lairs.</li>
 * </ol>
 * The state (the moved bases and lairs, the week, the need, what clearing took) is kept in the plugin's folder
 * ({@code worldmap-state.json}), never in the repository (the camps are hidden). The GM's clear and hold are the tick's.
 */
final class Tick {
    final WorldMap m;
    final WorldMap.TickData d;
    final Random rnd;
    int week;
    /** The raiders' need in the district's box and in the region round it (`09j` H); NaN until the first week sets it. */
    double need = Double.NaN, needRegion = Double.NaN, raiders0 = Double.NaN, clearedShare = 1.0;
    /** `09j` H: the region's economy follows the run of record on its own (its start's raiders, what clearing took off it); the
     *  district's are {@link #raiders0} and {@link #clearedShare}. One total for both drained the district into the region. */
    double raiders0Region = 0, clearedShareRegion = 1.0;
    final Map<String, Integer> startCount = new HashMap<>();
    final Map<String, Double> startAnimals = new HashMap<>();
    final boolean[] held;
    private double[] hunt;
    private int huntWeek = -99;
    int moves, splits, joins;

    Tick(WorldMap m, Random rnd) {
        this.m = m; this.d = m.tick; this.rnd = rnd;
        held = new boolean[m.w * m.h];
        for (WorldMap.Src l : m.lairs) if (!l.boss) { startCount.merge(l.kind, 1, Integer::sum); startAnimals.merge(l.kind, l.animals, Double::sum); }
        for (WorldMap.Src b : m.bases) if (b.eco < 0) b.eco = located(b);
        raiders0 = raiders(0); raiders0Region = raiders(1);
    }

    static double interp(double x, double[][] t) {
        if (x <= t[0][0]) return t[0][1];
        for (int k = 1; k < t.length; k++) if (x <= t[k][0]) return t[k - 1][1] + (t[k][1] - t[k - 1][1]) * (x - t[k - 1][0]) / (t[k][0] - t[k - 1][0]);
        return t[t.length - 1][1];
    }

    double years() { return d.startYear + week / 52.0; }
    double record(double years) { return interp(years, d.record); }
    double aliveShare() { return interp(years(), d.alive); }
    double people(int p) {
        if (d.r15 == null || d.r15[p] < 0) return d.pop[p] * aliveShare();
        return d.pop[p] * interp(2.0, d.alive) * course(d.r15[p], years());   // `09j` I1: a region community on its own course
    }

    /**
     * `09j` I1: a region community's living (or its patrol) at {@code years} as a share of its own at 2 years, from its share at 15
     * ({@code r}): between them the shape of the district's own curve [the simulation's `course`]; a place of the district's curve stays
     * on it exactly.
     */
    double course(double r, double years) {
        double a = interp(years, d.alive), a2 = interp(2.0, d.alive), a15 = interp(15.0, d.alive);
        return r + (1 - r) * (a - a15) / (a2 - a15);
    }

    double raiders() { double s = 0; for (WorldMap.Src b : m.bases) if (b.type.equals("raiders") && !b.cleared) s += b.fighters; return s; }
    /** The raiders of one economy: 0 the district's box, 1 the region round it (`09j` H). A camp on its round is of none: the record never knew it, so it takes nobody's place (the 248th). */
    double raiders(int e) {
        double s = 0;
        for (WorldMap.Src b : m.bases) if (b.type.equals("raiders") && !b.cleared && b.round == null && (inRegion(b) ? 1 : 0) == e) s += b.fighters;
        return s;
    }

    int own(int i, int j) { return (d.own[i * m.w + j] & 0xff) - 1; }
    double campable(int i, int j) { return (d.campable[i * m.w + j] & 0xff) / d.campableScale; }
    double bandable(int i, int j) { return (d.bandable[i * m.w + j] & 0xff) / d.bandableScale; }
    double hab(String h, int i, int j) { byte[] a = d.hab.get(h); return a == null ? 0 : (a[i * m.w + j] & 0xff) / d.habScale; }

    private double dist(double i1, double j1, double i2, double j2) { return Math.hypot((i1 - i2) * m.ey, (j1 - j2) * m.ex); }

    // ------------------------------------------------------------------ 1-2. food and the record
    /** Each base's food (villagers fed to it), its fighters for the claim (a ghoul faction 0), and the claims (places x bases). */
    record Supply(double[] got, double[] fig, double[][] w) {}

    Supply supply() {
        List<WorldMap.Src> bs = m.bases;
        int n = bs.size(), P = d.pop.length;
        double[] fig = new double[n], got = new double[n];
        double[][] w = new double[P][n];
        for (int k = 0; k < n; k++) fig[k] = d.ghouls.contains(bs.get(k).group) ? 0 : bs.get(k).fighters;
        for (int p = 0; p < P; p++) {
            double tot = 0;
            for (int k = 0; k < n; k++) {
                WorldMap.Src b = bs.get(k);
                double dd = dist(d.pi[p], d.pj[p], b.i, b.j);
                w[p][k] = dd <= b.reach ? Math.exp(-dd / (b.reach / 2)) : 0;
                tot += w[p][k] * fig[k];
            }
            if (tot <= 0) continue;
            double pe = people(p);
            for (int k = 0; k < n; k++) got[k] += pe * w[p][k] * fig[k] / Math.max(tot, 1e-12);
        }
        if (Double.isNaN(need) || Double.isNaN(needRegion)) {
            // the start is in balance: the RAIDERS' food over their fighters (every armed base claims its share, the patrols too, but
            // only the raiders grow or starve by it), apart in the district's box and in the region round it (`09j` H, 12-05)
            double[] g = new double[2], f = new double[2];
            for (int k = 0; k < n; k++) {
                WorldMap.Src b = bs.get(k);
                if (fig[k] <= 0 || !b.type.equals("raiders")) continue;
                int e = inRegion(b) ? 1 : 0;
                g[e] += got[k]; f[e] += fig[k];
            }
            if (Double.isNaN(need)) need = f[0] > 0 ? g[0] / f[0] : f[1] > 0 ? g[1] / f[1] : 1;
            if (Double.isNaN(needRegion)) needRegion = f[1] > 0 ? g[1] / f[1] : need;
        }
        return new Supply(got, fig, w);
    }

    /** `09j` H: a base of the region's food economy: it stood outside the district's box at the start, or split from one that did (a
     *  base keeps its economy: a band crossing the box's edge would carry its fighters from one economy's record to the other's); a
     *  map of the district alone has none. */
    boolean inRegion(WorldMap.Src b) { return (b.eco < 0 ? located(b) : b.eco) == 1; }

    /** Where a base stands: 1 outside the district's box. */
    int located(WorldMap.Src b) { return m.traderBox != null && !m.traded(b.i, b.j) ? 1 : 0; }

    /** The need of a base's economy. */
    double needOf(WorldMap.Src b) { return inRegion(b) ? needRegion : need; }

    /** Steps 1-2: grow or starve by the food, then the region's raiders to the record. Each fed base's share of its need. */
    Map<Integer, Double> feed(double[] got) {
        Map<Integer, Double> sat = new LinkedHashMap<>();
        for (int k = 0; k < m.bases.size(); k++) {
            WorldMap.Src b = m.bases.get(k);
            if (!b.type.equals("raiders") || d.ghouls.contains(b.group) || b.round != null) continue;   // 268: riders eat where they ride
            double s = got[k] / Math.max(1e-9, b.fighters * needOf(b));
            sat.put(k, s);
            if (s >= 1) b.fighters *= 1 + d.grow * Math.min(s - 1, 1);
            else b.fighters *= 1 - d.starve * (1 - s);
            b.fighters *= 1 - d.loss;
        }
        // 2. each economy's raiders to the run of record on its own (`09j` H), what clearing took off staying off
        double[] cur = {raiders(0), raiders(1)};
        double[] target = {raiders0 * record(d.startYear + (week + 1) / 52.0) / record(d.startYear) * clearedShare,
                raiders0Region * record(d.startYear + (week + 1) / 52.0) / record(d.startYear) * clearedShareRegion};
        for (WorldMap.Src b : m.bases) {
            if (!b.type.equals("raiders") || b.round != null) continue;
            int e = inRegion(b) ? 1 : 0;
            if (cur[e] > 0) b.fighters *= target[e] / cur[e];
        }
        // `09j` I1: a region community's patrol follows its community's course
        double y1 = d.startYear + (week + 1) / 52.0;
        for (WorldMap.Src b : m.bases)
            if (!Double.isNaN(b.r15)) b.fighters = b.start * course(b.r15, y1) / course(b.r15, d.startYear);
        return sat;
    }

    // ------------------------------------------------------------------ 3. where they are
    record Site(int i, int j, double v) {}

    /** Each place's claims this week (the supply's snapshot): once a week, not in every camp's search (`09j` stage D: the region's
     *  ~1 500 searches a week each summed places x bases again). */
    static double[] others(Supply sp) {
        double[][] w = sp.w();
        double[] fig = sp.fig(), others = new double[w.length];
        for (int p = 0; p < w.length; p++) { double s = 0; for (int k = 0; k < fig.length; k++) s += w[p][k] * fig[k]; others[p] = s; }
        return others;
    }

    /** The best ground for a camp of b within rmin-rmax km: its prospective food against the others' claims ({@link #others}). */
    Site candidate(WorldMap.Src b, double rmin, double rmax, double[] others) {
        int gi = b.kind.equals("band") ? -1 : d.groups.indexOf(b.group);
        Site best = null;
        for (int t = 0; t < 48; t++) {
            double ang = rnd.nextDouble() * 2 * Math.PI, r = rmin + rnd.nextDouble() * (rmax - rmin);
            int i = (int) (b.i + r * Math.sin(ang) / m.ey), j = (int) (b.j + r * Math.cos(ang) / m.ex);
            if (!m.inside(i, j)) continue;
            double site = b.kind.equals("band") ? bandable(i, j) : campable(i, j);
            if (m.groundAt(i, j) > 1 || held[i * m.w + j] || site <= 0.02 || own(i, j) != gi) continue;
            boolean crowded = false;
            for (WorldMap.Src o : m.bases) if (o != b && dist(i, j, o.i, o.j) < 1.5) { crowded = true; break; }
            if (crowded) continue;
            double v = 0;
            for (int p = 0; p < d.pop.length; p++) {
                double dd = dist(i, j, d.pi[p], d.pj[p]);
                if (dd > b.reach) continue;
                double wk = Math.exp(-dd / (b.reach / 2)) * b.fighters;
                v += people(p) * wk / Math.max(others[p] + wk, 1e-12);
            }
            if (best == null || v > best.v) best = new Site(i, j, v);
        }
        return best;
    }

    private double lim(WorldMap.Src o) { return o.kind.equals("band") ? d.bandMax : o.kind.equals("camp") ? d.campMax : 1e9; }

    void where(Supply sp, Map<Integer, Double> sat) {
        List<WorldMap.Src> news = new ArrayList<>();
        double[] others = others(sp);
        for (Map.Entry<Integer, Double> e : sat.entrySet()) {
            WorldMap.Src b = m.bases.get(e.getKey());
            if (b.gone || b.cleared) continue;
            double s = e.getValue(), mx = lim(b), mn = b.kind.equals("band") ? d.bandMin - 2 : d.campMin - 4;
            double gotK = sp.got()[e.getKey()];
            boolean look = s < d.moveBelow || rnd.nextDouble() < d.opportunity;
            if ((b.kind.equals("camp") || b.kind.equals("band")) && look && week - b.moved >= d.moveEvery) {
                Site c = candidate(b, 2.0, 10.0, others);
                if (c != null && c.v > gotK * (s < d.moveBelow ? 1.2 : 1.5)) { b.i = c.i; b.j = c.j; b.moved = week; moves++; }
            }
            if (b.kind.equals("seat")) {
                double surplus = b.fighters - b.start;
                if (surplus > Math.max(d.campMin + 5, 0.25 * b.start)) {
                    Site c = candidate(b, 3.0, 10.0, others);
                    if (c != null) {
                        double give = Math.min(surplus, d.campMax);
                        b.fighters -= give;
                        WorldMap.Src nb = new WorldMap.Src(b.key, "camp", b.group, b.type, c.i, c.j, give, 0, b.party, Math.min(b.reach, 8), true, false);
                        nb.moved = week; nb.start = give; nb.eco = b.eco;
                        news.add(nb); splits++;
                    }
                }
            } else if (b.fighters > mx) {
                Site c = candidate(b, 3.0, 8.0, others);
                if (c != null) {
                    double half = b.fighters / 2;
                    b.fighters = half;
                    WorldMap.Src nb = b.copy();
                    nb.i = c.i; nb.j = c.j; nb.fighters = half; nb.moved = week;
                    news.add(nb); splits++;
                } else b.fighters = mx;   // no ground to split onto: the extra drift off to the villages
            }
            if ((b.kind.equals("camp") || b.kind.equals("band")) && b.fighters < mn) {
                WorldMap.Src mate = null;
                double md = Double.MAX_VALUE;
                for (WorldMap.Src o : m.bases) {
                    if (o == b || o.gone || o.cleared || !o.group.equals(b.group) || o.fighters + b.fighters > lim(o)) continue;
                    double dd = (o.i - b.i) * (o.i - b.i) + (o.j - b.j) * (o.j - b.j);
                    if (dd < md) { md = dd; mate = o; }
                }
                if (mate != null) mate.fighters += b.fighters;
                b.gone = true; joins++;
            }
        }
        m.bases.removeIf(b -> b.gone);
        m.bases.addAll(news);
    }

    // ------------------------------------------------------------------ 3b. the riders (TODO 268)
    /** The weeks a riders' camp is on its round (the tick's year begins in the middle of November): from the middle of March to the end of October. */
    static final int RIDE_FROM = 18, RIDE_TO = 50;

    /** The stop of a round of n it lies at in a week of the tick's year: the first in winter, then one after another, home at the end. */
    static int stop(int wk, int n) { return wk < RIDE_FROM || wk >= RIDE_TO ? 0 : Math.min(n - 1, 1 + (wk - RIDE_FROM) * (n - 1) / (RIDE_TO - RIDE_FROM)); }

    /** Each riders' camp to its stop of this week; whom it lost it finds again on the way, one a week, up to what it was [mine]. A camp cleared is gone for good. */
    void ride() {
        for (WorldMap.Src b : m.bases) {
            if (b.round == null || b.gone || b.cleared) continue;
            int k = stop(week % 52, b.round.length / 2), i = b.round[2 * k], j = b.round[2 * k + 1];
            if ((b.i != i || b.j != j) && !held[i * m.w + j]) { b.i = i; b.j = j; b.moved = week; moves++; }   // ground held by a guard post they ride round
            b.fighters = Math.min(b.start, b.fighters + 1);
        }
    }

    // ------------------------------------------------------------------ 4. the creatures
    /** The living within 3 km of a sector (the hunting pressure), refreshed each quarter. */
    double hunters(int i, int j) {
        if (hunt == null || huntWeek + 13 <= week) { hunt = new double[m.w * m.h]; huntWeek = week; }
        int k = i * m.w + j;
        if (hunt[k] == 0) {
            double s = 0;
            for (int p = 0; p < d.pop.length; p++) if (dist(d.pi[p], d.pj[p], i, j) <= 3) s += people(p);
            hunt[k] = s + 1e-9;
        }
        return hunt[k];
    }

    void creatures() {
        int wk = week % 52;
        Map<String, Double> tot = new HashMap<>();
        for (WorldMap.Src l : m.lairs) if (!l.boss) tot.merge(l.kind, l.animals, Double::sum);
        for (WorldMap.Src l : m.lairs) {
            WorldMap.TickData.Creature c = d.creatures.get(l.kind);
            if (l.boss || c == null) continue;
            if (wk >= 5 && wk < 18) l.animals *= Math.pow(1 - c.winterLoss(), 1 / 13.0);
            if (wk == c.birthWeek()) l.animals *= 1 + c.growth();
            double d0 = 1 - Math.pow((1 - c.winterLoss()) * (1 + c.growth()), -1 / 52.0);
            double n = tot.getOrDefault(l.kind, 0.0) / Math.max(1e-9, d.k * startAnimals.getOrDefault(l.kind, 1.0));
            l.animals *= 1 - d0 * n;
        }
        for (WorldMap.Src l : m.lairs)
            if (d.hunted.contains(l.kind)) l.animals *= Math.max(0, 1 - d.hunt * hunters(l.i, l.j) / 1000);   // TODO 77: the food animals too
        List<WorldMap.Src> founded = new ArrayList<>();
        for (WorldMap.Src l : m.lairs) {
            WorldMap.TickData.Creature c = d.creatures.get(l.kind);
            if (l.boss || c == null) continue;
            double cap = l.cap > 0 ? l.cap : c.group() * 1.6;
            while (l.animals > cap && founded.size() < 400) {
                int[] site = null;
                for (int t = 0; t < 30 && site == null; t++) {
                    double ang = rnd.nextDouble() * 2 * Math.PI, r = 0.5 + rnd.nextDouble() * (c.disp() - 0.5);
                    int i = (int) (l.i + r * Math.sin(ang) / m.ey), j = (int) (l.j + r * Math.cos(ang) / m.ex);
                    if (!m.inside(i, j) || !d.detailAt(i * m.w + j)) continue;   // `09j` G: none outside the full detail
                    if (d.watchedAt(i * m.w + j) <= l.reach) continue;   // TODO 140: the powers' own patrols would hunt it down
                    double h = 0;
                    for (Map.Entry<String, Double> e : c.hab().entrySet()) h += hab(e.getKey(), i, j) * e.getValue();
                    if (h * c.fit(m.groundAt(i, j)) > 0.3) site = new int[]{i, j};   // TODO 77: the deer not on hot ground
                }
                if (site == null) break;   // no free ground near: they stay and crowd (the density deaths take it)
                l.animals -= c.group();
                WorldMap.Src nl = new WorldMap.Src(l.key, l.kind, "", "creature", site[0], site[1], 0, c.group(), l.party, l.reach, true, true);
                nl.cap = c.group() * 1.6;
                founded.add(nl);
            }
        }
        m.lairs.removeIf(l -> !l.boss && l.animals < 0.5);
        m.lairs.addAll(founded);
        Map<String, Integer> cnt = new HashMap<>();
        for (WorldMap.Src l : m.lairs) if (!l.boss) cnt.merge(l.kind, 1, Integer::sum);
        for (Map.Entry<String, Integer> e : cnt.entrySet()) {
            int limit = (int) (startCount.getOrDefault(e.getKey(), 0) * 1.6) + 1;
            if (e.getValue() <= limit) continue;
            List<WorldMap.Src> mine = new ArrayList<>();
            for (WorldMap.Src l : m.lairs) if (l.kind.equals(e.getKey()) && !l.boss) mine.add(l);
            mine.sort(Comparator.comparingDouble(l -> l.animals));
            m.lairs.removeAll(mine.subList(0, e.getValue() - limit));
        }
    }

    /** One week. */
    void step() {
        m.bases.removeIf(b -> b.cleared);   // a base the GM cleared is gone (clear() took its share already)
        Supply sp = supply();
        Map<Integer, Double> sat = feed(sp.got());
        where(sp, sat);
        ride();
        creatures();
        week++;
        scaleCoarse();
    }

    /** `09j` G: the coarse layer's raiders and bands (outside the full detail) follow the record over game time, as the bases do. */
    void scaleCoarse() {
        m.coarseRaiders = record(years()) / record(d.startYear);
        // `09j` I1: the coarse patrols between the start's density (1) and the one at 15 years (0), on the course's shape
        m.coarseCourse = (course(0, years()) - course(0, 15)) / (course(0, d.startYear) - course(0, 15));
    }

    // ------------------------------------------------------------------ the GM's
    /** Every raider base within km of (i, j) is gone; what it held comes off the region's raiders for good; a group with no base left
     *  leaves its ground to whoever moves in. Returns {bases, fighters}. */
    double[] clear(double i0, double j0, double km) { return clear(b -> dist(b.i + 0.5, b.j + 0.5, i0, j0) <= km); }

    double[] clear(java.util.function.Predicate<WorldMap.Src> which) {
        double[] before = {raiders(0), raiders(1)};
        double n = 0, f = 0;
        java.util.Set<String> lost = new java.util.HashSet<>();
        for (WorldMap.Src b : m.bases) {
            if (b.cleared || !b.type.equals("raiders") || !which.test(b)) continue;
            b.cleared = true; n++; f += b.fighters; lost.add(b.group);
        }
        // what came off each economy stays off it (`09j` H)
        if (before[0] > 0) clearedShare *= raiders(0) / Math.max(1e-9, before[0]);
        if (before[1] > 0) clearedShareRegion *= raiders(1) / Math.max(1e-9, before[1]);
        for (WorldMap.Src b : m.bases) if (!b.cleared) lost.remove(b.group);
        for (String g : lost) {
            int gi = d.groups.indexOf(g);
            if (gi < 0) continue;
            for (int k = 0; k < d.own.length; k++) if ((d.own[k] & 0xff) - 1 == gi) d.own[k] = 0;   // -1 + 1
        }
        return new double[]{n, f};
    }

    /** A guard post holds the ground within km: no camp moves or splits into it. Returns the sectors held. */
    int hold(double i0, double j0, double km) {
        int n = 0;
        for (int i = 0; i < m.h; i++) for (int j = 0; j < m.w; j++) if (dist(i + 0.5, j + 0.5, i0, j0) <= km && !held[i * m.w + j]) { held[i * m.w + j] = true; n++; }
        return n;
    }

    // ------------------------------------------------------------------ the state
    void save(Path file) {
        JsonObject o = new JsonObject();
        o.addProperty("week", week); o.addProperty("need", need); o.addProperty("raiders0", raiders0); o.addProperty("clearedShare", clearedShare);
        o.addProperty("rounds", true);   // it knows the camps on a round: a cleared one never comes back from the map
        o.addProperty("needOf", "raiders");   // `09j` H: the need over the raiders (an older save's counted the patrols)
        if (!Double.isNaN(needRegion)) o.addProperty("needRegion", needRegion);
        o.addProperty("raiders0Region", raiders0Region); o.addProperty("clearedShareRegion", clearedShareRegion);
        // `09j` stage E: the box the sectors count from, so a bigger map can take the save over
        o.addProperty("bx0", m.bx0); o.addProperty("by0", m.by0); o.addProperty("w", m.w); o.addProperty("h", m.h);
        Gson g = new Gson();
        o.add("startCount", g.toJsonTree(startCount)); o.add("startAnimals", g.toJsonTree(startAnimals));
        byte[] h = new byte[held.length];
        for (int k = 0; k < held.length; k++) h[k] = (byte) (held[k] ? 1 : 0);
        o.addProperty("held", Base64.getEncoder().encodeToString(h));
        o.addProperty("own", Base64.getEncoder().encodeToString(d.own));
        o.add("bases", list(m.bases));
        o.add("lairs", list(m.lairs));
        Store.save(file, o);   // the next save tries again if the disk refused
    }

    private static JsonArray list(List<WorldMap.Src> l) {
        JsonArray a = new JsonArray();
        for (WorldMap.Src s : l) {
            JsonObject o = new JsonObject();
            o.addProperty("key", s.key); o.addProperty("kind", s.kind); o.addProperty("group", s.group); o.addProperty("type", s.type);
            o.addProperty("i", s.i); o.addProperty("j", s.j); o.addProperty("fighters", s.fighters); o.addProperty("animals", s.animals);
            o.addProperty("party", s.party); o.addProperty("reach", s.reach); o.addProperty("hidden", s.hidden); o.addProperty("lair", s.lair);
            o.addProperty("cleared", s.cleared); o.addProperty("start", s.start); o.addProperty("cap", s.cap); o.addProperty("moved", s.moved);
            o.addProperty("boss", s.boss);
            if (s.eco >= 0) o.addProperty("eco", s.eco);
            if (!Double.isNaN(s.r15)) o.addProperty("r15", s.r15);
            if (s.round != null) { JsonArray r = new JsonArray(); for (int x : s.round) r.add(x); o.add("round", r); }
            a.add(o);
        }
        return a;
    }

    private static List<WorldMap.Src> unlist(JsonArray a) {
        List<WorldMap.Src> l = new ArrayList<>();
        for (JsonElement e : a) {
            JsonObject o = e.getAsJsonObject();
            WorldMap.Src s = new WorldMap.Src(o.get("key").getAsString(), o.get("kind").getAsString(), o.get("group").getAsString(), o.get("type").getAsString(),
                    o.get("i").getAsInt(), o.get("j").getAsInt(), o.get("fighters").getAsDouble(), o.get("animals").getAsDouble(),
                    o.get("party").getAsDouble(), o.get("reach").getAsDouble(), o.get("hidden").getAsBoolean(), o.get("lair").getAsBoolean());
            s.cleared = o.get("cleared").getAsBoolean(); s.start = o.get("start").getAsDouble(); s.cap = o.get("cap").getAsDouble();
            s.moved = o.get("moved").getAsInt(); s.boss = o.get("boss").getAsBoolean();
            if (o.has("eco")) s.eco = o.get("eco").getAsInt();
            if (o.has("r15")) s.r15 = o.get("r15").getAsDouble();
            if (o.has("round")) s.round = WorldMap.stops(o);
            l.add(s);
        }
        return l;
    }

    /** The district's box (bx0, by0, w, h) in Arag's sectors: a save made before saves kept their box (`09j` stage E) was made on it. */
    static final int[] LEGACY_BOX = {504, 314, 303, 213};

    /**
     * The saved state onto the map (its bases and lairs replaced), or a new tick from the map's start. The fixed lairs (the bosses, the
     * robots' places, TODO 28) are the map's, never the tick's (it neither breeds nor removes them): one a newer map has and the save
     * lacks is added; so are the lairs of a creature kind the save never knew (a newer map's new kind, TODO 77). A save made on ANOTHER
     * BOX (`09j` stage E: the district's before the region's map) is moved onto this one: its bases, lairs, held and owned ground by the
     * difference; outside its old box the map's own bases and lairs are added, and the start's counts and raiders with them.
     */
    static Tick load(WorldMap m, Path file, Random rnd) {
        Tick t = new Tick(m, rnd);
        if (file == null || !Files.isRegularFile(file)) return t;
        List<WorldMap.Src> fixed = new ArrayList<>(), mapLairs = new ArrayList<>(m.lairs), mapBases = new ArrayList<>(m.bases);
        for (WorldMap.Src l : m.lairs) if (l.boss) fixed.add(l);
        try {
            JsonObject o = JsonParser.parseString(Store.readText(file)).getAsJsonObject();
            byte[] own = Base64.getDecoder().decode(o.get("own").getAsString());
            int[] ob = o.has("bx0") ? new int[]{o.get("bx0").getAsInt(), o.get("by0").getAsInt(), o.get("w").getAsInt(), o.get("h").getAsInt()}
                    : own.length == m.w * m.h ? new int[]{m.bx0, m.by0, m.w, m.h} : LEGACY_BOX.clone();
            int di = ob[1] - m.by0, dj = ob[0] - m.bx0, ow = ob[2], oh = ob[3];
            boolean other = di != 0 || dj != 0 || ow != m.w || oh != m.h;
            java.util.function.BiPredicate<Integer, Integer> inOld = (i, j) -> i - di >= 0 && i - di < oh && j - dj >= 0 && j - dj < ow;
            m.bases.clear(); m.bases.addAll(unlist(o.getAsJsonArray("bases")));
            m.lairs.clear(); m.lairs.addAll(unlist(o.getAsJsonArray("lairs")));
            for (WorldMap.Src s : m.bases) { s.i += di; s.j += dj; if (s.eco < 0) s.eco = t.located(s); }   // an older save: where it stands
            for (WorldMap.Src s : m.lairs) { s.i += di; s.j += dj; }
            for (WorldMap.Src f : fixed)
                if (m.lairs.stream().noneMatch(l -> l.boss && l.key.equals(f.key) && l.i == f.i && l.j == f.j)) m.lairs.add(f);
            t.week = o.get("week").getAsInt();
            t.scaleCoarse();
            t.raiders0 = o.get("raiders0").getAsDouble(); t.clearedShare = o.get("clearedShare").getAsDouble();
            // `09j` H: an older save's need counted the patrols: set again (over the raiders, by economy) at its next week
            t.need = o.has("needOf") ? o.get("need").getAsDouble() : Double.NaN;
            t.needRegion = o.has("needRegion") ? o.get("needRegion").getAsDouble() : Double.NaN;
            // `09j` H: an older save's raiders0 counted both economies: split by where its raiders stand (a district's save: all the
            // district's; the region's start then comes from the map's own bases below)
            if (o.has("raiders0Region")) t.raiders0Region = o.get("raiders0Region").getAsDouble();
            else {
                double r0 = t.raiders(0), r1 = t.raiders(1);
                t.raiders0Region = r0 + r1 > 0 ? t.raiders0 * r1 / (r0 + r1) : 0;
                t.raiders0 -= t.raiders0Region;
            }
            t.clearedShareRegion = o.has("clearedShareRegion") ? o.get("clearedShareRegion").getAsDouble() : 1.0;
            t.startCount.clear(); t.startAnimals.clear();
            for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("startCount").entrySet()) t.startCount.put(e.getKey(), e.getValue().getAsInt());
            for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("startAnimals").entrySet()) t.startAnimals.put(e.getKey(), e.getValue().getAsDouble());
            // TODO 77: a creature kind newer than the save (the copper fox in r26 on a server ticking since r25): its lairs from the map,
            // its start counted as the map's; a kind the save knows keeps the save's lairs (moved, bred, cleared)
            Map<String, Integer> nc = new HashMap<>();
            Map<String, Double> na = new HashMap<>();
            for (WorldMap.Src l : mapLairs)
                if (!l.boss && !t.startAnimals.containsKey(l.kind)) { m.lairs.add(l); nc.merge(l.kind, 1, Integer::sum); na.merge(l.kind, l.animals, Double::sum); }
            t.startCount.putAll(nc);
            t.startAnimals.putAll(na);
            if (!o.has("rounds"))   // a save older than the camps on a round takes the map's (the 248th)
                for (WorldMap.Src b : mapBases) if (b.round != null && m.bases.stream().noneMatch(x -> x.key.equals(b.key) && x.round != null)) m.bases.add(b);
            if (other) {   // `09j` stage E: outside the save's old box, the map's own bases and lairs (of kinds the save knows; new kinds above)
                for (WorldMap.Src b : mapBases)
                    if (b.round == null && !inOld.test(b.i, b.j)) {
                        m.bases.add(b);
                        if (b.type.equals("raiders")) { if (t.inRegion(b)) t.raiders0Region += b.fighters; else t.raiders0 += b.fighters; }
                    }
                for (WorldMap.Src l : mapLairs)
                    if (!l.boss && !inOld.test(l.i, l.j) && !na.containsKey(l.kind)) {
                        m.lairs.add(l);
                        t.startCount.merge(l.kind, 1, Integer::sum);
                        t.startAnimals.merge(l.kind, l.animals, Double::sum);
                    }
            }
            byte[] h = Base64.getDecoder().decode(o.get("held").getAsString());
            for (int k = 0; k < h.length && k < ow * oh; k++) {
                int i = k / ow + di, j = k % ow + dj;
                if (m.inside(i, j)) t.held[i * m.w + j] = h[k] != 0;
            }
            if (own.length == ow * oh)
                for (int k = 0; k < own.length; k++) {
                    int i = k / ow + di, j = k % ow + dj;
                    if (m.inside(i, j)) m.tick.own[i * m.w + j] = own[k];
                }
        } catch (IOException | RuntimeException e) { /* a broken state: the map's start */ }
        return t;
    }

    /** A line for the GM. */
    String summary() {
        int camps = 0, bands = 0;
        for (WorldMap.Src b : m.bases) if (b.type.equals("raiders")) { if (b.kind.equals("camp")) camps++; else if (b.kind.equals("band")) bands++; }
        Map<String, Double> an = new HashMap<>();
        for (WorldMap.Src l : m.lairs) if (!l.boss) an.merge(l.kind, l.animals, Double::sum);
        List<String> cr = new ArrayList<>();
        for (Map.Entry<String, Double> e : startAnimals.entrySet()) cr.add(e.getKey() + " " + Math.round(100 * an.getOrDefault(e.getKey(), 0.0) / e.getValue()) + " %");
        return String.format(java.util.Locale.ROOT, "week %d (%.2f years after day D): %d raiders, %d hidden camps, %d bands; moves %d, splits %d, joins %d; creatures of the start: %s",
                week, years(), Math.round(raiders()), camps, bands, moves, splits, joins, String.join(", ", cr));
    }
}
