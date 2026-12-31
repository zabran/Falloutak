package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** TODO 23, 75: the weather of the nuclear autumn: what the simulation says of it ({@code tables/weather.md}), the place, the hour, the GM's word, the march, the fire, the black rain. */
class WeatherTest extends MockGame {

    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Weather.seed = 11; Travel.weatherSet = Travel.fire = false; Travel.air = Double.NaN; }

    @AfterEach
    void off() {
        Calendar.origin = null; Weather.seed = 0; Travel.weather = "clear"; Travel.weatherSet = Travel.fire = false; Travel.air = Double.NaN; Travel.season = 3;
        Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear();
    }

    private static void today(int y, int m, int d) { Calendar.set(Diplomacy.day(), LocalDate.of(y, m, d)); }
    private static long e(int y, int m, int d) { return LocalDate.of(y, m, d).toEpochDay(); }
    /** The first day from here on of this weather at the station. */
    private static LocalDate first(LocalDate from, String kind) { LocalDate d = from; while (!Weather.kind(d.toEpochDay(), 0).equals(kind)) d = d.plusDays(1); return d; }

    @Test
    void theMonthsAreTheSimulations() {
        int runs = 150;
        String[] years = {"2047", "2050", "2055"};
        double[][][] sum = new double[3][12][5];
        for (int s = 1; s <= runs; s++) {
            Weather.seed = s * 7919L;
            for (int y = 0; y < 3; y++) for (int m = 0; m < 12; m++) {
                LocalDate a = LocalDate.of(Integer.parseInt(years[y]), m + 1, 1);
                double[] t = sum[y][m];
                int n = a.lengthOfMonth();
                for (int d = 0; d < n; d++) { Weather.Day x = Weather.day(a.toEpochDay() + d); t[0] += x.lo() / n / runs; t[1] += x.hi() / n / runs; t[2] += (x.wet() ? 1.0 : 0) / n / runs; t[3] += x.mm() / n / runs; }
                for (int d = 5; d <= 25; d += 10) t[4] += (Weather.cover(a.withDayOfMonth(d).toEpochDay(), 0) > Weather.LIES ? 1 : 0) / 3.0 / runs;
            }
        }
        String[] what = {"the nights", "the days", "the wet days", "the rain", "the snow lying"};
        double[] near = {0.7, 0.7, 0.03, 0.35, 0.12};
        for (int y = 0; y < 3; y++) for (int m = 0; m < 12; m++) for (int k = 0; k < 5; k++)
            assertEquals(Weather.EXPECT.getAsJsonArray(years[y]).get(m).getAsJsonArray().get(k).getAsDouble(), sum[y][m][k], near[k], years[y] + " " + (m + 1) + ": " + what[k]);
    }

    @Test
    void aDayIsAlwaysTheSameWhateverIsAskedFirst() {
        Weather.Day d = Weather.day(e(2049, 3, 3));
        Weather.day(e(2055, 1, 1));
        assertEquals(d, Weather.day(e(2049, 3, 3)));
        Weather.seed = 12;
        assertNotEquals(d, Weather.day(e(2049, 3, 3)), "another world, another weather");
        Weather.seed = 11;
        assertEquals(d, Weather.day(e(2049, 3, 3)), "drawn again from the seed alone");
        assertTrue(Weather.day(e(2040, 7, 1)).hi() > 10, "a date long before the war");
    }

    @Test
    void theHourGoesFromTheNightsLowestToTheAfternoonsHighest() {
        for (int k = 0; k < 400; k++) {
            long day = e(2048, 1, 1) + k;
            double lo = 99, hi = -99, was = Weather.at(day, 0, 0);
            for (double h = 0; h < 24; h += 0.25) { double t = Weather.at(day, h, 0); lo = Math.min(lo, h <= 14 ? t : 99); hi = Math.max(hi, h >= 8 ? t : -99); assertEquals(was, t, 4, "no leaps"); was = t; }
            Weather.Day d = Weather.day(day);
            if (Weather.day(day - 1).hi() > d.lo() && d.hi() > Weather.day(day + 1).lo())   // else a front: the evening goes on warming, or the morning was warmer { assertEquals(d.lo(), lo, 0.01, "the lowest"); assertEquals(d.hi(), hi, 0.01, "the highest"); }
            assertEquals(Weather.at(day, 24 - 1e-6, 0), Weather.at(day + 1, 0, 0), LocalDate.ofEpochDay(day + 1).getDayOfMonth() == 1 ? 1 : 0.01, "midnight is one");
        }
    }

    @Test
    void theLandsHeightAndTheNorthMakeItColder() {
        assertEquals(530, Weather.height(668, 413), 60, "Jihlava");
        assertTrue(Weather.height(830, 462) < 330, "Brno");
        assertTrue(Weather.height(1359, 437) > 750, "Zakopane");
        WorldMap whole = Travel.map;   // the fixture lies at Arag's north-western corner: 0, 0
        double here = Weather.offset(whole, 413, 668), brno = Weather.offset(whole, 462, 830), zakopane = Weather.offset(whole, 437, 1359), berlin = Weather.offset(whole, -373, 321);
        assertEquals(0, here, 0.5, "Jihlava is the station's height");
        assertTrue(brno > 1 && zakopane < -1.5, brno + " " + zakopane);
        assertEquals((518 - Weather.height(321, -373)) / 100 * 0.61 - 0.46 * (52.5 - 49.4) + 0.06 * 2.2, berlin, 0.4, "Berlin: lower, but three degrees north");
    }

    @Test
    void aClockAheadOfTheWorldsHasItsOwnDay() {
        int[] day = {40};
        var clock = Diplomacy.clock;
        Diplomacy.clock = () -> day[0];
        try {
            Calendar.set(40, LocalDate.of(2048, 5, 1));
            Weather.Since s = new Weather.Since();
            assertEquals(e(2048, 5, 1), s.epoch(7));
            assertEquals(e(2048, 5, 2), s.epoch(8), "past his midnight on the march, the world not yet");
            day[0] = 41;
            assertEquals(e(2048, 5, 2), s.epoch(8), "the world's day turned too");
        } finally { Diplomacy.clock = clock; }
    }

    @Test
    void theAirIsTheWeathersAndTheGmsWordIsOverIt() {
        Character c = DiseasesTest.human();
        c.outside = true;
        assertTrue(Double.isNaN(c.airTemp()), "no calendar, no weather");
        today(2048, 1, 20);
        assertEquals(Weather.at(e(2048, 1, 20), c.hourOfDay(), Weather.here()), c.airTemp(), 1e-9);
        assertEquals(Weather.day(e(2048, 1, 20)).mean() + Weather.home(), Production.outsideC(), 1e-9, "the beds' outside");
        PlayerMock g = player();
        g.setOp(true);
        Travel.command(plugin, g, new String[]{"air", "-20"});
        assertEquals(-20, c.airTemp(), 1e-9);
        assertEquals(-20, Production.outsideC(), 1e-9);
        assertTrue(Travel.command(plugin, g, new String[]{"air", "off"}).contains("goes with the weather"));
        assertTrue(c.airTemp() > -20);
        Travel.command(plugin, g, new String[]{"weather", "fog"});
        Travel.dayWeather(c);
        assertEquals("fog", Travel.weather, "the GM's weather stays");
        assertEquals("fog", Travel.sky(3, 3));
        Travel.command(plugin, g, new String[]{"weather", "auto"});
        assertFalse(Travel.weatherSet);
        assertEquals(Weather.kind(Travel.epoch(plugin.character(g)), Weather.here()), Travel.weather);
    }

    @Test
    void theSeedTheGmsWordAndTheFireAreKept() throws Exception {
        Path f = Files.createTempDirectory("weather");
        Travel.file = f.resolve("travel.json");
        Weather.seed = 4711; Travel.weather = "snow"; Travel.weatherSet = Travel.fire = true;
        Travel.save();
        Weather.seed = 0; Travel.weather = "clear"; Travel.weatherSet = Travel.fire = false;
        Travel.load(f);
        assertEquals(4711, Weather.seed);
        assertTrue(Travel.weatherSet && Travel.fire && Travel.weather.equals("snow"));
        Travel.weatherSet = Travel.fire = false;
        Travel.save();
        Travel.load(f);
        assertFalse(Travel.weatherSet || Travel.fire);
        assertEquals("clear", Travel.weather);
    }

    @Test
    void theBlackRainFallsInTheFirstAutumnsOnly() {
        int[] n = new int[2060];
        for (int s = 1; s <= 40; s++) {
            Weather.seed = s;
            for (LocalDate d = LocalDate.of(2046, 1, 1); d.getYear() < 2052; d = d.plusDays(1)) if (Weather.kind(d.toEpochDay(), 0).equals("black rain")) {
                n[d.getYear()]++;
                assertTrue(d.getMonthValue() >= 9 && d.getMonthValue() <= 11, d.toString());
            }
        }
        assertTrue(n[2046] > n[2047] && n[2047] > n[2048] && n[2048] > 0, n[2046] + " " + n[2047] + " " + n[2048]);
        assertTrue(n[2046] / 40.0 > 9 && n[2046] / 40.0 < 28, "weeks of it: " + n[2046] / 40.0);
        assertEquals(0, n[2049] + n[2050] + n[2051]);
        assertEquals(2, Weather.sootRads(e(2047, 10, 1)));
        assertEquals(1, Weather.sootRads(e(2050, 10, 1)), "the GM's own later");
    }

    @Test
    void onlyAGhoulGoesOutInTheBlackRain() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        today(2047, 10, 10);
        Travel.weather = "black rain"; Travel.weatherSet = true;
        Travel.here("Roadside");
        for (String r : List.of(Travel.go(plugin, p, "Westtown", false, new Random(1)), Forage.forage(plugin, p, "gather", 1, new Random(1)), Tracks.look(plugin, p, new Random(1))))
            assertTrue(r.startsWith("! the black rain is falling"), r);
        c.necrosis = true;
        assertFalse(Travel.go(plugin, p, "Westtown", false, new Random(1)).startsWith("!"));
        assertEquals(2, Travel.soot(c));
        Travel.weather = "rain";
        assertEquals(0, Travel.soot(c));
    }

    @Test
    void theRainSlowsTheMarchByAQuarter() {
        PlayerMock p = player();
        Travel.map.lairs.clear(); Travel.map.bases.clear();
        Travel.weatherSet = true;
        double[] h = new double[3];
        String[] w = {"clear", "rain", "snow"};
        for (int k = 0; k < 3; k++) {
            Travel.here("Roadside"); Travel.weather = w[k]; Travel.marched = 0; Travel.scene.clear();
            String r = Travel.go(plugin, p, "Westtown", false, new Random(3));
            h[k] = Travel.marched;
            assertEquals(k > 0, r.contains("a quarter slower"), r);
        }
        assertEquals(h[0] / Travel.WET_MARCH, h[1], 0.06, "his Survival a little less after the first march");
        assertEquals(h[1], h[2], 0.06);
    }

    /** TODO 75 (RULED: the slowest member sets the pace): a bad leg, one who cannot walk, a beast or a cart that takes him. */
    @Test
    void theSlowestSetsThePace() {
        Character a = Character.sample("Tom"), b = Character.sample("Eva"), c = Character.sample("Jan");
        a.name = "Tom"; b.name = "Eva"; c.name = "Jan";
        for (Character x : List.of(a, b, c)) x.carriedKg = 0;
        List<Character> cs = List.of(a, b, c);
        double whole = Travel.speedFactor(cs);
        assertEquals("", Travel.slowest(cs, 0).why());
        a.brokenLegs = 1;
        assertEquals(0.5, Travel.slowest(cs, 0).f(), 1e-9);
        assertEquals("Tom walks on a bad leg: the party goes at half its pace.", Travel.slowText(Travel.slowest(cs, 0)));
        assertEquals(whole / 2, Travel.speedFactor(cs), 1e-9);
        a.brokenLegs = 2;
        assertEquals("Tom is carried: the party goes at half its pace.", Travel.slowText(Travel.slowest(cs, 0)), "both: a sound one bears him");
        b.brokenLegs = 2;
        assertEquals(0.25, Travel.slowest(List.of(a, b), 0).f(), 1e-9, "nobody sound to bear them: they crawl");
        assertEquals(0.25, Travel.slowest(cs, 0).f(), 1e-9, "one bearer bears one");
        assertEquals(0.5, Travel.slowest(cs, Rules.BODY_KG + 1).f(), 1e-9, "a beast takes the other");
        assertEquals(1, Travel.slowest(cs, 2 * Rules.BODY_KG + 1).f(), 1e-9, "a cart both");
        c.carriedKg = c.capacityKg() + 50;
        assertEquals(0.5, Travel.slowest(cs, 2 * Rules.BODY_KG + 1).f(), 1e-9, "their load comes first");
        b.brokenLegs = 0;
        c.carriedKg = 0;
        a.brokenLegs = 0;
        a.hp = -1;
        assertEquals(0, Travel.feet(a), "dying");
        assertEquals(0.5, Travel.slowest(cs, 0).f(), 1e-9);
        assertEquals("Tom cannot walk, and nobody can carry " + (a.female ? "her" : "him") + ".", Travel.slowText(Travel.slowest(List.of(a), 0)));
    }

    /** Question 287 (the 270th): the pace under a load, joined to the overload of round 11. */
    @Test
    void theLoadSetsThePace() {
        double cap = Rules.PLAIN_KG, march = Rules.marchKg(cap);
        assertEquals(1, Rules.loadPace(march, cap, false), 1e-9);
        assertEquals(0.75, Rules.loadPace((march + cap) / 2, cap, false), 1e-9, "evenly between them");
        assertEquals(0.5, Rules.loadPace(cap, cap, false), 1e-9, "the overload's half begins at the limit: no jump");
        assertEquals(0.5, Rules.loadPace(cap + 0.1, cap, false), 1e-9);
        assertEquals(0.5, Rules.loadPace(2 * cap, cap, false), 1e-9);
        assertEquals(0, Rules.loadPace(2 * cap + 0.1, cap, false), 1e-9, "as paralysed");
        assertTrue(Rules.loadPace(cap, cap, true) > 0.5, "Strong Back: nothing up to a quarter over");
        assertEquals(0.5, Rules.loadPace(1.25 * cap, cap, true), 1e-9);
        for (double f : new double[]{1, 0.9, 0.7, 0.55}) for (boolean sb : new boolean[]{false, true}) assertEquals(f, Rules.loadPace(Rules.loadAt(f, cap, sb), cap, sb), 1e-9);
        for (double kg = 0, last = 2; kg < 2.2 * cap; kg++) { double f = Rules.loadPace(kg, cap, false); assertTrue(f <= last + 1e-12, "never faster with more"); last = f; }
        Character a = Character.sample("Tom"), b = Character.sample("Eva");
        a.name = "Tom"; b.name = "Eva";
        a.carriedKg = 10; b.carriedKg = 10;
        List<Character> cs = List.of(a, b);
        double whole = Travel.speedFactor(cs), c = a.capacityKg(), m = Rules.marchKg(c);
        assertEquals("", Travel.slowest(cs, 0).why());
        a.carriedKg = (m + c) / 2;
        assertEquals(whole * 0.75, Travel.speedFactor(cs), 1e-6, "the most laden sets the pace");
        assertEquals("Tom carries " + Math.round(a.carriedKg) + " kg, more than the " + Math.round(m) + " of a whole day's march: the party goes at 75 % of its pace.", Travel.slowText(Travel.slowest(cs, 0)));
        assertEquals(whole, Travel.speedFactor(cs, (c - m) / 2 + 0.01), 1e-6, "the packs take what is too much");
        b.carriedKg = a.carriedKg;
        double half = Travel.slowest(cs, (c - m) / 2).f();
        assertEquals(0.875, half, 0.01, "shared where it helps most");
        a.carriedKg = 1.4 * c;
        assertEquals("Tom carries " + Math.round(a.carriedKg) + " kg, over the limit of " + Math.round(c) + ": the party goes at half its pace.", Travel.slowText(Travel.slowest(cs, 0)));
        a.carriedKg = 2.1 * c;
        assertEquals(0, Travel.slowest(cs, 0).f(), 1e-9);
        assertTrue(Travel.slowText(Travel.slowest(cs, 0)).endsWith("nobody marches under that."));
        assertEquals(0.5, Travel.slowest(cs, 0.2 * c).f(), 1e-6, "a goat takes a little: half");
        a.dead = true;
        assertEquals(0.75, Travel.slowest(cs, 0).f(), 1e-6, "the dead carry nothing");
    }

    @Test
    void aBadLegOnTheMarchAndOnThePage() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        Travel.map.lairs.clear(); Travel.map.bases.clear();
        Travel.weatherSet = true;
        double[] h = new double[2];
        for (int k = 0; k < 2; k++) {
            c.brokenLegs = k;
            Travel.here("Roadside"); Travel.marched = 0; Travel.scene.clear();
            String r = Travel.go(plugin, p, "Westtown", true, new Random(3));
            h[k] = Travel.marched;
            assertEquals(k > 0, r.contains(c.name + " walks on a bad leg: the party goes at half its pace."), r);
        }
        assertEquals(2 * h[0], h[1], 0.2);
        Travel.menu(plugin, p);
        assertTrue(page().text().contains("walks on a bad leg"), page().text());
    }

    /** TODO 75: the caravans in the rain, and under cover from the black rain unless they are ghouls. */
    @Test
    void theCaravansGoThroughTheRain() {
        Population pop = plugin.roster.pop;
        Population.Person one = new Population.Person();
        one.name = "Trader"; one.group = "Traders";
        pop.people.add(one);
        Caravans.Trip t = new Caravans.Trip();
        t.members.add("Trader");
        t.legHours = 100; t.ti = 3; t.tj = 3; t.kmDay = Caravans.DAY_KM;
        assertEquals(1, Caravans.pace(plugin, t), "no calendar, no weather");
        today(2047, 10, 1);
        LocalDate d = LocalDate.of(2047, 9, 1);
        for (String w : List.of("clear", "rain", "snow", "black rain")) {
            LocalDate x = first(w.equals("rain") ? LocalDate.of(2048, 5, 1) : d, w);
            t.epoch = x.toEpochDay();
            double here = Weather.offset(Travel.map, 0.5, 0.5);
            if (Weather.kind(t.epoch, here).equals(w)) assertEquals(w.equals("clear") ? 1 : w.equals("black rain") ? 0 : Travel.WET_MARCH, Caravans.pace(plugin, t), 1e-9, w);
        }
        Travel.weatherSet = true; Travel.weather = "black rain";
        assertEquals(0, Caravans.pace(plugin, t));
        one.species = "Ghoul";
        assertEquals(Travel.WET_MARCH, Caravans.pace(plugin, t), 1e-9, "ghouls walk in it");
        t.hired = 1;
        assertEquals(0, Caravans.pace(plugin, t), "their hired hand does not");
        t.boat = true;
        assertEquals(1, Caravans.pace(plugin, t));
        t.boat = false; t.kmDay = 60;
        assertEquals(1, Caravans.pace(plugin, t), "in cars");
        double wet = Weather.roadLonger(e(2048, 5, 10)), soot = Weather.roadLonger(e(2046, 10, 10));
        assertTrue(wet > 1.03 && wet < 1.15, "" + wet);
        assertTrue(soot > 1.12 && soot < 1.3, "" + soot);
    }

    /** TODO 23, the 43rd: the hearths' ash. */
    @Test
    void theHearthsLeaveTheirAsh() {
        Production pr = new Production();
        pr.build("Cabin", 2, "Cabin");
        assertEquals(100, Production.ashOf());
        String kind = Production.KINDS.values().stream().filter(k -> k.stove(2) > 0 && k.area(2) > 0).map(k -> k.kind).findFirst().orElseThrow();
        pr.buildings.clear();
        pr.build(kind, 2, "House");
        Base base = new Base(null);
        base.addUnits("Fuel", 1, 1, 100_000);
        Travel.air = -10;
        java.util.List<String> out = new java.util.ArrayList<>();
        for (int k = 0; k < 30; k++) pr.heatDay(6, base, out);
        int burnt = 100_000 - base.count("Fuel", 1, 0);
        assertTrue(burnt > 200, "" + burnt);
        assertEquals(burnt / 100, base.count("Chemicals", 1, 1));
        assertTrue(out.stream().anyMatch(x -> x.contains("the hearths' ash: +")), out.toString());
    }

    @Test
    void theFireWarmsThoseWhoRestAndDriesTheirFeet() {
        PlayerMock p = player();
        Travel.map.lairs.clear(); Travel.map.bases.clear();
        Character c = plugin.character(p);
        Travel.here("Roadside");
        Travel.air = -5;
        String r = Travel.light(plugin, p, new Random(1));
        assertTrue(Travel.fire && r.contains("the fire burns"), r);
        assertTrue(Travel.light(plugin, p, new Random(1)).startsWith("!"));
        assertEquals(5, c.airTemp(), 1e-9, "ten degrees warmer");
        assertEquals(0, Conditions.wetness(false, "rain"));
        double t = c.trench = 5;
        Conditions.trenchHour(c, 5, "rain", new Random(1));
        assertEquals(t - 1, c.trench, 1e-9, "dry by the fire");
        c.walking = true;
        assertEquals(-5, c.airTemp(), 1e-9, "on the march there is none");
        c.walking = false;
        Travel.air = 8;
        assertEquals(c.comfort()[0], c.airTemp(), 1e-9, "never warmer than he likes");
        Travel.air = 28;
        assertEquals(28, c.airTemp(), 1e-9);
        Travel.go(plugin, p, "Westtown", false, new Random(3));
        assertFalse(Travel.fire, "left behind");
    }

    @Test
    void oneYearOfThreeIsWet() {
        int n = 0, of = 0;
        for (int s = 1; s <= 60; s++) { Weather.seed = s * 31L; for (int y = 2047; y < 2055; y++, of++) if (Weather.wetYear(y)) n++; }
        assertEquals(1.0 / Slugs.WET_OF, n / (double) of, 0.07);
        today(2050, 5, 1);
        assertEquals(Weather.wetYear(2050), Slugs.wet(plugin.production));
    }

    @Test
    void theMenusSayIt() {
        PlayerMock g = player();
        g.setOp(true);
        today(2048, 1, 20);
        Travel.here("Roadside");
        Character c = plugin.character(g);
        c.outside = true;
        List<net.kyori.adventure.text.Component> l = new java.util.ArrayList<>();
        Travel.dayWeather(c);
        Travel.airLines(c, l);
        String s = l.stream().map(net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText()::serialize).reduce("", (a, b) -> a + "\n" + b);
        assertTrue(s.contains("°C now (") && s.contains("you are warm enough walking down to 2 °C, resting down to 10 °C"), s);
        Travel.menu(plugin, g);
        Travel.weatherMenu(plugin, g);
    }
}
