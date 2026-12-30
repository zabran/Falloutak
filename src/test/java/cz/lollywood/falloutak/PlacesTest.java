package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.event.player.PlayerMoveEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.time.LocalDate;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** TODO 74: in and out of the local maps, the road over the world map; TODO 23: a roof's and a cellar's air. */
class PlacesTest extends MockGame {
    World town, over;

    /** Westtown (the base's own, the fixture's first place) is a 1:1 map of 1 800 blocks, four sectors a side. */
    @BeforeEach
    void maps() {
        Arena.use = world;
        Travel.use(WorldMapTest.fixture());
        Travel.map.lairs.clear(); Travel.map.bases.clear();
        Travel.weather = "clear"; Travel.weatherSet = true;
        town = server.addSimpleWorld("town1");
        over = server.addSimpleWorld(MapView.WORLD);
        WorldMap.Place h = Crews.home();
        Travel.map.uniques.clear();
        Travel.map.uniques.add(new WorldMap.Unique("Westtown", "town1", h.i() - 2, h.i() + 2, h.j() - 2, h.j() + 2, -450.0 * (h.j() - 2), 0, 450, -450.0 * (h.i() - 2), 450, 0, 1800, 0.5));
        Places.road.clear();
        MapView.viewers.clear();
    }

    @AfterEach
    void off() {
        Places.road.clear(); MapView.viewers.clear(); MapView.flew.clear();
        Calendar.origin = null; Weather.seed = 0; Travel.air = Double.NaN;
        Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); Travel.weatherSet = false;
    }

    /** "marched today 168:14 of 8 h" were minutes and seconds (found on the real server, 12-30). */
    @Test
    void hoursAreSaidAsHours() {
        assertEquals("0 min", Hud.hours(0));
        assertEquals("36 min", Hud.hours(0.6));
        assertEquals("1 h 56 min", Hud.hours(1.935));
        assertEquals("8 h", Hud.hours(8));
        assertEquals("3 days 4 h", Hud.hours(76.4));
        assertEquals("2 days", Hud.hours(48.5));
        PlayerMock p = player();
        Travel.here("Roadside");
        Travel.menu(plugin, p);
        assertTrue(page().text().contains("marched today 0 min of 8 h"), page().text());
    }

    private void ticks(int n) { server.getScheduler().performTicks(n); }

    @Test
    void theFitGoesBothWays() {
        WorldMap.Unique u = Travel.map.uniques.get(0);
        WorldMap.Unique real = new WorldMap.Unique("Jihlava", "jihlava2_ruin", 1482.2, 1488.8, 985.9, 992.5, -450832.51329510176, -0.007697908196007575, 457.26594345475183,
                -676316.5682130068, 456.26418495257934, 0.035505356192970794, 3000, 0.5);
        for (WorldMap.Unique x : List.of(u, real)) {
            double i = (x.i0() + x.i1()) / 2 + 0.3, j = (x.j0() + x.j1()) / 2 - 0.4;
            double[] at = Places.sector(x, x.x(i, j), x.z(i, j));
            assertEquals(i, at[0], 1e-6);
            assertEquals(j, at[1], 1e-6);
        }
        assertSame(real, only(real, 1485.5, 988.5), "Jihlava's own place lies on its map");
        assertNull(only(real, 1495, 988.5));
    }

    private static WorldMap.Unique only(WorldMap.Unique u, double i, double j) {
        List<WorldMap.Unique> was = List.copyOf(Travel.map.uniques);
        Travel.map.uniques.clear(); Travel.map.uniques.add(u);
        try { return Places.under(i, j); } finally { Travel.map.uniques.clear(); Travel.map.uniques.addAll(was); }
    }

    /** From the town out on the road, over the map, and home again; two of them, one party however far they fly apart. */
    @Test
    void aMarchLiftsThemAndTheirArrivalSetsThemDown() {
        PlayerMock p = player(), q = player();
        Travel.here("Westtown");
        p.teleport(new Location(town, 700, 5, 700)); q.teleport(new Location(town, 703, 5, 700));
        String r = Travel.go(plugin, p, "Roadside", true, new Random(3));
        assertFalse(r.startsWith("!"), r);
        assertEquals(MapView.WORLD, p.getWorld().getName(), "over the banner");
        assertEquals(MapView.WORLD, q.getWorld().getName());
        assertTrue(p.getAllowFlight() && Places.road.contains(p.getUniqueId()) && Places.road.contains(q.getUniqueId()));
        q.teleport(q.getLocation().add(300, 0, 0));
        assertEquals(2, Travel.party(p).size(), "one party on the road");
        Travel.menu(plugin, p);
        assertTrue(page().text().contains("You are on the road"), page().text());
        assertFalse(page().labels().toString().contains("Back from the world map"), "no way back into a town that is not here: " + page().labels());
        assertTrue(MapView.back(p).startsWith("! you are on the road"));
        Travel.scene.clear();
        for (int k = 0; k < 5 && Places.under() == null; k++) { Travel.marched = 0; r = Travel.go(plugin, p, "Westtown", true, new Random(3)); Travel.scene.clear(); }
        assertTrue(r.contains("Arrived"), r);
        ticks(120);
        assertEquals("town1", p.getWorld().getName(), "home");
        assertEquals("town1", q.getWorld().getName());
        assertTrue(Places.road.isEmpty() && !p.isFlying() && !MapView.viewing(p));
    }

    @Test
    void theEdgeAsks() {
        PlayerMock p = player();
        Travel.here("Westtown");
        p.teleport(new Location(town, 10, 5, 700));
        Travel.menu(plugin, p);
        Places l = new Places(plugin);
        l.onMove(new PlayerMoveEvent(p, new Location(town, 10, 5, 700), new Location(town, 9, 5, 700)));
        assertNotEquals("The edge of Westtown", page().title());
        p.teleport(new Location(town, 3, 5, 700));
        l.onMove(new PlayerMoveEvent(p, new Location(town, 4, 5, 700), new Location(town, 3, 5, 700)));
        assertEquals("The edge of Westtown", page().title());
        page().click("Stay in Westtown");
        assertEquals(10, p.getLocation().getX(), 1e-9, "a few steps back");
        p.teleport(new Location(town, 3, 5, 700));
        Places.ask(plugin, p, Travel.map.uniques.get(0));
        page().click("Out to the world map");
        assertEquals(MapView.WORLD, p.getWorld().getName());
        WorldMap.Unique u = Travel.map.uniques.get(0);
        assertEquals(3, u.x(Travel.pi, Travel.pj), 1e-6, "the banner where he walked out");
        assertEquals(700, u.z(Travel.pi, Travel.pj), 1e-6);
        // a click on the place takes him back in; on another it offers the way
        WorldMap.Place far = Travel.map.place("Roadside");
        Places.clicked(plugin, p, far.i() + 0.5, far.j() + 0.5);
        assertEquals("Roadside", page().title());
        assertTrue(page().labels().get(0).startsWith("To Roadside ("), page().labels().toString());
        Travel.menu(plugin, p);
        assertTrue(page().labels().contains("Go into Westtown"), page().labels().toString());
        Places.clicked(plugin, p, Travel.pi + 0.5, Travel.pj + 0.5);
        assertEquals("town1", p.getWorld().getName());
        assertTrue(Places.road.isEmpty());
        // the banner goes with him through the streets
        p.teleport(new Location(town, 1125, 5, 1125));
        Travel.menu(plugin, p);
        assertEquals(1125, u.x(Travel.pi, Travel.pj), 1e-6);
        assertTrue(page().text().contains("at Westtown"), page().text());
        // the banner away: whoever stayed at home cannot take it
        Travel.here("Roadside");
        assertTrue(Places.out(plugin, p).startsWith("! the party's banner is away"));
    }

    /** The road is kept over a restart, and who left the game on it comes back over the banner. */
    @Test
    void theRoadIsKept(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) {
        PlayerMock p = player();
        Travel.here("Roadside");
        Travel.file = dir.resolve("travel.json");
        Places.road.add(p.getUniqueId());
        Travel.save();
        Places.road.clear();
        Travel.load(dir);
        assertTrue(Places.road.contains(p.getUniqueId()));
        Travel.use(WorldMapTest.fixture());
        Travel.here("Roadside");
        assertTrue(Places.road.contains(p.getUniqueId()));
        new Places(plugin).onJoin(new org.bukkit.event.player.PlayerJoinEvent(p, net.kyori.adventure.text.Component.empty()));
        ticks(15);
        assertEquals(MapView.WORLD, p.getWorld().getName());
    }

    /** TODO 23 (*"any inside should be more iolated"*): a roof takes two thirds of the day's swing, a cellar keeps the year's mean. */
    @Test
    void aRoofAndACellar() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        int g = town.getHighestBlockYAt(700, 700);
        p.teleport(new Location(town, 700.5, g + 1, 700.5));
        assertEquals(Places.OPEN, Places.shelter(p));
        for (int x = 696; x <= 704; x++) for (int z = 696; z <= 704; z++) town.getBlockAt(x, g + 5, z).setType(Material.STONE);
        assertEquals(Places.ROOF, Places.shelter(p));
        p.teleport(new Location(town, 700.5, g - 3, 700.5));
        assertEquals(Places.CELLAR, Places.shelter(p));
        p.teleport(new Location(world, 0.5, 10, 0.5));
        assertEquals(Places.OPEN, Places.shelter(p), "only on a local map");
        Travel.here("Westtown");
        Weather.seed = 11;
        Calendar.set(Diplomacy.day(), LocalDate.of(2049, 1, 20));
        c.outside = true;
        double open = Weather.air(c), mean = Weather.day(Weather.today()).mean() + Weather.here();
        c.place = Places.ROOF;
        assertEquals(mean + (open - mean) / 3, Weather.air(c), 1e-9);
        c.place = Places.CELLAR;
        double cellar = Weather.air(c);
        assertTrue(cellar > 2 && cellar < 9, "the ground keeps the year's mean: " + cellar);
        Calendar.set(Diplomacy.day(), LocalDate.of(2049, 7, 20));
        assertEquals(cellar, Weather.air(c), 1.5, "summer and winter alike");
        c.walking = true;
        assertNotEquals(cellar, Weather.air(c), 0.5, "on a march he is in the open");
        c.walking = false;
        Travel.weather = "rain";
        assertEquals(0, Conditions.wetness(c.outside && c.place == Places.OPEN, Travel.weather));
        Travel.air = -10;
        c.place = Places.ROOF;
        assertEquals(-10, Weather.air(c), "the GM's word holds");
    }
}
