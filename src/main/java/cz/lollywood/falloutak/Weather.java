package cz.lollywood.falloutak;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.zip.GZIPInputStream;

/**
 * THE WEATHER OF THE NUCLEAR AUTUMN (TODO 23; Marek 11-28: *"Use the date number as a base, Then I would add to it day time, height, how
 * south/north we are and current weather. That should bring temperature outside."*; built on his word of 12-30): the outside air by the
 * date, the autumn's cooling, the hour, the land's height, north and south, and the day's own weather; each day wet or dry, foggy, with
 * snow where it is cold enough. Every number is the simulation's ({@code Lore _tools/fallout_weather.py}, {@code data/weather.json};
 * what it gives: {@code tables/weather.md}), fitted on the stations round Jihlava and warmed to 2046.
 * <ul>
 * <li>The days are drawn one after another from the world's own seed, so a day once asked for is always the same, and a year ahead can be
 * asked too ({@link #wetYear}); nothing but the seed is saved.</li>
 * <li>The GM's word is over it: {@link Travel#weather} set by hand, {@link Travel#air} a fixed temperature.</li>
 * <li>Without a calendar (a map alone, the tests) there is no weather: {@link #on} is false and the old rules by the season stand.</li>
 * </ul>
 */
final class Weather {
    private Weather() {}

    /** A side of the day: how far its highest goes over its mean, or its lowest under it. */
    private record Side(double dry, double wet, double warm, double bend, double sd, double skew, double top, double low, double sun) {
        double of(boolean wetDay, double z, double n, double dim, double swing) {
            double v = (wetDay ? wet : dry) + warm * z + bend * (z * z - 1) + sd * (n + skew / 6 * (n * n - 1));
            return Math.max(0.5, Math.max(low, Math.min(top, v)) - sun * dim + swing / 2);
        }
    }

    private record Month(double wetAfterDry, double wetAfterWet, double dryShift, double wetShift, double sd, double keeps, double[] spread, Side up, Side down, double both,
                         double sun, double mm, double fog, double warming, double swing, double[] curve) {}

    /** A day at the station's height (518 m, by Jihlava): its lowest, mean and highest, its rain (mm of water), wet or foggy, and whether the soot comes down with it. */
    record Day(double lo, double mean, double hi, double mm, boolean wet, boolean fog, boolean black) {}

    private static final Month[] M = new Month[12];
    private static final double[] BASE, KNOTS, COOLING, LIGHT, RAIN, HARVEST, CX, CY;
    private static final double SLOW, SLOW_KEEPS, NORTH, EAST, HEIGHT, LAT, LON, HOME_M, MELT, WET_YEAR;
    private static final int FROM, X0, Y0, W, H, CELL, STEP;
    private static final byte[] LAND;
    /** What the simulation says of a month of a year: the mean lowest, highest, the share of wet days, mm a day, the share of days with snow lying (for the test). */
    static final JsonObject EXPECT;

    static {
        try (InputStream in = Weather.class.getResourceAsStream("/data/weather.json"); InputStream hs = Weather.class.getResourceAsStream("/data/heights.bin")) {
            JsonObject o = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            BASE = list(o, "base"); KNOTS = list(o, "knots"); HARVEST = list(o, "harvest");
            double[] warming = list(o, "warming"), swing = list(o, "swing_warming");
            for (int m = 0; m < 12; m++) {
                JsonObject x = o.getAsJsonArray("months").get(m).getAsJsonObject();
                M[m] = new Month(num(x, "wet_after_dry"), num(x, "wet_after_wet"), num(x, "dry_shift"), num(x, "wet_shift"), num(x, "sd"), num(x, "keeps"), list(x, "spread"), side(x, "up"), side(x, "down"),
                        num(x, "both"), num(x, "sun"), num(x, "mm"), num(x, "fog"), warming[m], swing[m], doubles(o.getAsJsonArray("curve").get(m).getAsJsonArray()));
            }
            JsonObject s = o.getAsJsonObject("slow"), p = o.getAsJsonObject("place"), a = o.getAsJsonObject("autumn"), g = o.getAsJsonObject("map");
            SLOW = num(s, "share"); SLOW_KEEPS = num(s, "keeps");
            NORTH = num(p, "north"); EAST = num(p, "east"); HEIGHT = num(p, "height100"); LAT = num(p, "lat"); LON = num(p, "lon"); HOME_M = num(p, "height");
            FROM = (int) num(a, "from"); COOLING = list(a, "cooling"); LIGHT = list(a, "sunlight"); RAIN = list(a, "rain");
            MELT = num(o, "melt"); WET_YEAR = num(o, "wet_year");
            CX = list(g, "cx"); CY = list(g, "cy");
            X0 = (int) num(g, "x0"); Y0 = (int) num(g, "y0"); W = (int) num(g, "w"); H = (int) num(g, "h"); CELL = (int) num(g, "cell"); STEP = (int) num(g, "step");
            LAND = new GZIPInputStream(hs).readAllBytes();
            EXPECT = o.getAsJsonObject("expect");
        } catch (IOException e) { throw new IllegalStateException("data/weather.json: " + e.getMessage(), e); }
    }

    private static double num(JsonObject o, String k) { return o.get(k).getAsDouble(); }
    private static double[] list(JsonObject o, String k) { return doubles(o.getAsJsonArray(k)); }
    private static double[] doubles(JsonArray a) { double[] v = new double[a.size()]; for (int k = 0; k < v.length; k++) v[k] = a.get(k).getAsDouble(); return v; }
    private static Side side(JsonObject x, String k) {
        JsonObject o = x.getAsJsonObject(k);
        return new Side(num(o, "dry"), num(o, "wet"), num(o, "warm"), num(o, "bend"), num(o, "sd"), num(o, "skew"), num(o, "top"), num(o, "low"), num(o, "sun"));
    }

    // ------------------------------------------------------------------ the days
    /** The world's own weather, saved with the journey; 0 = not drawn yet (the server draws it as it starts, {@link #begin}). */
    static long seed;
    private static long drawnOf, first, at;

    /** A world without a weather of its own gets one. */
    static void begin() { if (seed == 0) { seed = new Random().nextLong() | 1; Travel.save(); } }

    private static double fast, slow;
    private static boolean wetBefore;
    private static final List<Day> days = new ArrayList<>();

    static boolean on() { return Calendar.on(); }

    /** The weather of a date (an epoch day), drawn from the day before it, and so on back to the first of the year of the war. */
    static Day day(long epoch) {
        if (drawnOf != seed || days.isEmpty() || epoch < first) {
            days.clear();
            drawnOf = seed;
            first = Math.min(epoch, LocalDate.of(FROM, 1, 1).toEpochDay()) - 30;
            at = first - 1;
            Random r = new Random(WorldMap.mix(seed, first, 0x3EA7L));
            fast = r.nextGaussian(); slow = r.nextGaussian(); wetBefore = r.nextDouble() < 0.4;
        }
        while (at < epoch) days.add(next(++at));
        return days.get((int) (epoch - first));
    }

    private static Day next(long epoch) {
        LocalDate d = LocalDate.ofEpochDay(epoch);
        Random r = new Random(WorldMap.mix(seed, epoch, 0x3EA8L));
        Month m = M[d.getMonthValue() - 1];
        int k = autumn(d);
        double cool = k < 0 ? 0 : COOLING[k], light = k < 0 ? 1 : LIGHT[k], rain = k < 0 ? 1 : RAIN[k];
        boolean wet = r.nextDouble() < (wetBefore ? m.wetAfterWet : m.wetAfterDry) * rain;
        wetBefore = wet;
        fast = m.keeps * fast + Math.sqrt(1 - m.keeps * m.keeps) * r.nextGaussian();
        slow = SLOW_KEEPS * slow + Math.sqrt(1 - SLOW_KEEPS * SLOW_KEEPS) * r.nextGaussian();
        double z = spread(m.spread, Math.sqrt(1 - SLOW) * fast + Math.sqrt(SLOW) * slow);
        double mean = base(d) + m.warming + cool + (wet ? m.wetShift : m.dryShift) + m.sd * z;
        double dim = m.sun - Math.max(0, m.sun - (1 - light) * (0.25 + 0.5 * m.sun) / 0.5);   // a dimmer sun: a cloudier day's swing
        double e = r.nextGaussian(), e2 = m.both * e + Math.sqrt(1 - m.both * m.both) * r.nextGaussian();
        double up = m.up.of(wet, z, e, dim, m.swing), down = m.down.of(wet, z, e2, dim, m.swing);
        double mm = wet ? 1 - (m.mm - 1) * Math.log(1 - r.nextDouble()) : 0;
        boolean fog = r.nextDouble() < m.fog, soot = r.nextDouble() < sootShare(d);
        return new Day(mean - down, mean, mean + up, mm, wet, !wet && fog, wet && soot);
    }

    /** The month of the nuclear autumn (0 = January 2046), -1 before the war and after its fifteen years. */
    private static int autumn(LocalDate d) {
        int k = (d.getYear() - FROM) * 12 + d.getMonthValue() - 1;
        return d.isBefore(Calendar.DAY_D) || k < 0 || k >= COOLING.length ? -1 : k;
    }

    /** The mean of the date before the war and its warming: a year's curve of two waves. */
    private static double base(LocalDate d) {
        double a = 2 * Math.PI * d.getDayOfYear() / 365.25;
        return BASE[0] + BASE[1] * Math.cos(a) + BASE[2] * Math.sin(a) + BASE[3] * Math.cos(2 * a) + BASE[4] * Math.sin(2 * a);
    }

    /** How far from the usual the real years go in this month: hard frosts further than thaws. */
    private static double spread(double[] v, double y) {
        int n = KNOTS.length;
        if (y <= KNOTS[0]) return v[0] + (y - KNOTS[0]) * (v[1] - v[0]) / (KNOTS[1] - KNOTS[0]);
        if (y >= KNOTS[n - 1]) return v[n - 1] + (y - KNOTS[n - 1]) * (v[n - 1] - v[n - 2]) / (KNOTS[n - 1] - KNOTS[n - 2]);
        int k = 1;
        while (y > KNOTS[k]) k++;
        return v[k - 1] + (v[k] - v[k - 1]) * (y - KNOTS[k - 1]) / (KNOTS[k] - KNOTS[k - 1]);
    }

    /**
     * What the fields give in a year, % of a normal harvest (question 279, Marek 12-30: *"On the harvest, yes, base it on the clendar"*): the nuclear
     * autumn's of record (hard for four harvests, then mild, RULED 11-22: {@code fallout_community_sim}); whole before the war, from 2061 on and
     * without a calendar.
     */
    static double harvest(int year) { return !on() || year < FROM ? 100 : 100 * HARVEST[Math.min(HARVEST.length - 1, year - FROM)]; }

    // ------------------------------------------------------------------ the seasonal black rain (`04b` §5, RULED: each autumn, weeks of it, weaker every year; out in it +2 rads an hour in the first autumns)
    /** The share of the wet autumn days (September to November) the soot and the fallout come down with, by the years after the war [mine, EXAMPLE]. */
    private static final double[] SOOT_SHARE = {1, 0.5, 0.25};
    private static final double[] SOOT_RADS = {2, 2, 1};

    private static double sootShare(LocalDate d) {
        int n = d.getYear() - FROM, m = d.getMonthValue();
        return n < 0 || n >= SOOT_SHARE.length || m < 9 || m > 11 ? 0 : SOOT_SHARE[n];
    }

    /** The rads an hour for one out in it on this date; the GM's own black rain in later years as the last one counted. */
    static double sootRads(long epoch) {
        int n = LocalDate.ofEpochDay(epoch).getYear() - FROM;
        return SOOT_RADS[Math.max(0, Math.min(SOOT_RADS.length - 1, n))];
    }

    // ------------------------------------------------------------------ the place
    /** How much warmer or colder it is on this sector of the world map than at the station: its height, north and south, east. */
    static double offset(WorldMap map, double i, double j) {
        if (map == null || Double.isNaN(i)) return 0;
        double x = map.bx0 + j, y = map.by0 + i;
        double dx = x - CX[0], dy = y - CY[0], det = CX[1] * CY[2] - CX[2] * CY[1];
        double lon = Math.toDegrees((CY[2] * dx - CX[2] * dy) / det), merc = (CX[1] * dy - CY[1] * dx) / det;
        double lat = Math.toDegrees(2 * Math.atan(Math.exp(merc)) - Math.PI / 2);
        return (height(x, y) - HOME_M) / 100 * HEIGHT + (lat - LAT) * NORTH + (lon - LON) * EAST;
    }

    /** The land's height, m, at a sector of Arag's grid (the mean of the {@code 4 x 4} round it; off the map the station's). */
    static double height(double x, double y) {
        int a = Math.floorDiv((int) Math.floor(x) - X0, CELL), b = Math.floorDiv((int) Math.floor(y) - Y0, CELL);
        return a < 0 || b < 0 || a >= W || b >= H ? HOME_M : (LAND[b * W + a] & 0xff) * (double) STEP;
    }

    /** Where the party stands, and where the base is. */
    static double here() { return offset(Travel.map, Travel.pi, Travel.pj); }
    static double home() { WorldMap.Place h = Travel.map == null ? null : Crews.home(); return h == null ? 0 : offset(Travel.map, h.i() + 0.5, h.j() + 0.5); }

    // ------------------------------------------------------------------ what is asked
    /** The world's date today. */
    static long today() { return Calendar.date(Diplomacy.day()).toEpochDay(); }

    /**
     * A clock of one's own on the world's calendar: the party's hours run on by themselves on a march, so its midnight comes before the
     * world's; when the world's day turns, both stand at the world's date again.
     */
    static final class Since {
        private long world = Long.MIN_VALUE;
        private int day;
        long epoch(int own) {
            long w = today();
            if (w != world || own < day) { world = w; day = own; }
            return w + own - day;
        }
    }

    /** The air of an hour, °C: from the night's lowest up to the day's highest by the month's own curve, down again towards the next night's. */
    static double at(long epoch, double hour, double offset) {
        double[] c = M[LocalDate.ofEpochDay(epoch).getMonthValue() - 1].curve;
        double h = ((hour % 24) + 24) % 24;
        int a = (int) Math.floor(h);
        double share = c[a] + (c[(a + 1) % 24] - c[a]) * (h - a);
        int low = 0, high = 0;
        for (int k = 1; k < 24; k++) { if (c[k] < c[low]) low = k; if (c[k] > c[high]) high = k; }
        double lo = day(h > high ? epoch + 1 : epoch).lo, hi = day(h < low ? epoch - 1 : epoch).hi;
        return lo + (hi - lo) * share + offset;
    }

    /** The day's weather in a word of {@link Travel#WEATHER}: snow where the day's mean is under 1 °C. */
    static String kind(long epoch, double offset) {
        Day d = day(epoch);
        return d.wet ? d.mean + offset < 1 ? "snow" : d.black ? "black rain" : "rain" : d.fog ? "fog" : "clear";
    }

    /** The snow lying, mm of water: what fell on the days under 1 °C less what melted since the summer. */
    static double cover(long epoch, double offset) {
        LocalDate d = LocalDate.ofEpochDay(epoch), from = LocalDate.of(d.getMonthValue() >= 8 ? d.getYear() : d.getYear() - 1, 8, 1);
        double pack = 0;
        for (long k = from.toEpochDay(); k <= epoch; k++) {
            Day x = day(k);
            double t = x.mean + offset;
            pack = Math.max(0, pack + (t < 1 ? x.mm : 0) - MELT * Math.max(0, t));
        }
        return pack;
    }
    /** Snow lies from here on (about a centimetre). */
    static final double LIES = 2;

    /** The share of a month's days that are wet, by its own two chances. */
    private static double wetShare(Month m, double rain) { double p0 = m.wetAfterDry * rain, p1 = m.wetAfterWet * rain; return p0 / (1 - p1 + p0); }

    /** How much longer a road on foot takes at this time of the year, as whoever plans it reckons: its wet days a quarter slower, those of the black rain in cover. */
    static double roadLonger(long epoch) {
        LocalDate d = LocalDate.ofEpochDay(epoch);
        int k = autumn(d);
        double wet = wetShare(M[d.getMonthValue() - 1], k < 0 ? 1 : RAIN[k]), black = wet * sootShare(d);
        return 1 / (1 - black - (wet - black) * (1 - Travel.WET_MARCH));
    }

    /** A year whose March to August bring the slugs out: more rain than its months give at the mean, one year of three. */
    static boolean wetYear(int year) {
        double fell = 0, usual = 0;
        for (LocalDate d = LocalDate.of(year, 3, 1); d.getMonthValue() < 9; d = d.plusDays(1)) {
            Month m = M[d.getMonthValue() - 1];
            int k = autumn(d);
            fell += day(d.toEpochDay()).mm;
            usual += wetShare(m, k < 0 ? 1 : RAIN[k]) * m.mm;
        }
        return fell > WET_YEAR * usual;
    }

    // ------------------------------------------------------------------ the party's fire (04 §2, RULED 11-15: *"Should a fire or heated room count as positive weather? - yes."*: +10 °C)
    static final double FIRE_C = 10;

    /** The air a character outside is in: the GM's when he set it, else the weather's of his hour where the party stands; NaN = none known. By the party's fire up to {@link #FIRE_C} warmer, never more than he likes. */
    static double air(Character c) {
        double t = !Double.isNaN(Travel.air) ? Travel.air : on() ? at(c.dated.epoch(c.day()), c.hourOfDay(), here()) : Double.NaN;
        if (c.place != Places.OPEN && !c.walking && on() && Double.isNaN(Travel.air)) t = inside(c.place, c.dated.epoch(c.day()), t);
        return Travel.fire && !c.walking && !c.fighting && !Double.isNaN(t) ? Math.max(t, Math.min(t + FIRE_C, c.comfort()[0])) : t;
    }

    /**
     * The air inside (TODO 23; Marek 11-28: *"any inside should be more iolated"*) [mine, EXAMPLE]: under an unheated roof a third of the day's swing round its mean;
     * below the ground the mean of the year gone by, as deep earth keeps it.
     */
    static double inside(int place, long epoch, double open) {
        double mean = day(epoch).mean + here();
        return place == Places.CELLAR ? earth(epoch) + here() : mean + (open - mean) / 3;
    }

    private static long earthOf = Long.MIN_VALUE, earthSeed;
    private static double earth;

    /** The mean of the last 365 days, at the station. */
    static double earth(long epoch) {
        if (epoch == earthOf && earthSeed == seed) return earth;
        long from = Math.max(Math.min(epoch, LocalDate.of(FROM, 1, 1).toEpochDay()), epoch - 364);
        double s = 0;
        for (long k = from; k <= epoch; k++) s += day(k).mean;
        earthOf = epoch; earthSeed = seed;
        return earth = s / (epoch - from + 1);
    }

    /** "rain, 4 °C now (1 to 7 today), snow lies": for the party where it stands. */
    static String text(long epoch, double hour, double offset) {
        Day d = day(epoch);
        return Travel.weather + ", " + deg(at(epoch, hour, offset)) + " now (" + Math.round(d.lo + offset) + " to " + deg(d.hi + offset) + " today)" + (cover(epoch, offset) > LIES ? ", snow lies" : "");
    }

    static String deg(double t) { return String.format(Locale.ROOT, "%d °C", Math.round(t)); }
}
