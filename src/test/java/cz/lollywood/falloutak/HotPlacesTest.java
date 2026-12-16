package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

/**
 * THE RADIATION PLACES (Marek 12-16, 77th: *"the radiation areas are "places", there should be areas where you can get irradiated, if you
 * are not carefull. They should be rare in Low radiation, but quite dangerous in the medium ones."*): hot patches by the ground's class,
 * walked through by a party without a Geiger counter, gone round by one with it; caravans go round them.
 */
class HotPlacesTest extends MockGame {
    WorldMap m;

    @BeforeEach
    void map() { m = WorldMapTest.fixture(); Travel.use(m); Travel.here("Westtown"); Travel.scene.clear(); }

    @AfterEach
    void noMap() { Travel.map = null; Travel.file = null; Travel.scene.clear(); }

    @Test
    void hotPatchesAreRareOnLightGroundCommonAndDangerousOnMedium() {
        int n = 200_000;
        double[] share = new double[4], lo = {1e9, 1e9, 1e9, 1e9}, hi = new double[4];
        for (int g = 0; g <= 3; g++)
            for (int k = 0; k < n; k++) {
                double r = WorldMap.spot(2046, g, k / 500, k % 500, 2);
                if (r <= 0) continue;
                share[g] += 1.0 / n; lo[g] = Math.min(lo[g], r); hi[g] = Math.max(hi[g], r);
            }
        assertEquals(0, share[0], 1e-9, "clean ground: none");
        assertEquals(0.01, share[1], 0.002, "light ground: rare");
        assertTrue(lo[1] >= 3 && hi[1] <= 10, lo[1] + "-" + hi[1]);
        assertEquals(0.10, share[2], 0.005, "medium ground: one patch in ten");
        assertTrue(lo[2] >= 20 && hi[2] <= 60, "quite dangerous: a night there 160-480 rads: " + lo[2] + "-" + hi[2]);
        assertEquals(1, share[3], 1e-9, "heavy ground: hot all over");
        assertTrue(lo[3] >= 60 && hi[3] <= 200, lo[3] + "-" + hi[3]);
        assertEquals(WorldMap.spot(2046, 2, 7, 9, 2), WorldMap.spot(2046, 2, 7, 9, 2), "a place stays where it is");
    }

    @Test
    void theyFadeAfterFifteenYearsToNothingAtForty() {
        assertEquals(1, WorldMap.spotFade(2), 1e-12);
        assertEquals(1, WorldMap.spotFade(15), 1e-12);
        assertEquals(0.5, WorldMap.spotFade(27.5), 1e-12);
        assertEquals(0, WorldMap.spotFade(40), 1e-12);
        Arrays.fill(m.ground, (byte) 3);
        assertEquals(0, m.spotRads(5, 5, 41), 1e-12);
        assertTrue(m.spotRads(5, 5, 2) >= 60);
        assertEquals(m.spotRads(4, 4, 2), m.spotRads(5, 5, 2), 1e-12, "one patch: 2 x 2 sectors");
        Arrays.fill(m.ground, (byte) 0);
        assertEquals(0, m.spotRads(5, 5, 2), 1e-12, "clean ground");
    }

    @Test
    void walkingThroughHeavyGroundDosesTheCarelessAndTheCarefulAlike() {
        Arrays.fill(m.ground, (byte) 3);
        WorldMap.Place to = m.place("Roadside");
        Travel.Walk wk = Travel.walk(Travel.pi, Travel.pj, to.i() + 0.5, to.j() + 0.5, 1, 12, 0, true, false, WorldMapTest.fixed(0.999999));
        assertTrue(wk.hours() > 0 && wk.rads() >= 60 * wk.hours() * 0.999 && wk.rads() <= 200 * wk.hours(), wk.rads() + " rads in " + wk.hours() + " h");
        Travel.Walk counted = Travel.walk(Travel.pi, Travel.pj, to.i() + 0.5, to.j() + 0.5, 1, 12, 0, true, true, WorldMapTest.fixed(0.999999));
        assertEquals(wk.rads(), counted.rads(), 1e-9, "heavy ground has no way round");
        assertEquals(0, Travel.lastDetourH, 1e-12);
    }

    @Test
    void aGeigerCounterGoesRoundTheHotPatchesOfMediumGround() {
        Arrays.fill(m.ground, (byte) 2);
        WorldMap.Place to = m.place("Roadside");
        Travel.Walk wk = Travel.walk(Travel.pi, Travel.pj, to.i() + 0.5, to.j() + 0.5, 1, 12, 0, true, false, WorldMapTest.fixed(0.999999));
        assertTrue(wk.rads() > 0, "the fixture's way crosses a hot patch of medium ground");
        Travel.Walk counted = Travel.walk(Travel.pi, Travel.pj, to.i() + 0.5, to.j() + 0.5, 1, 12, 0, true, true, WorldMapTest.fixed(0.999999));
        assertEquals(0, counted.rads(), 1e-12, "seen on the counter and gone round");
        assertTrue(Travel.lastDetourH > 0 && counted.hours() > wk.hours() + 1e-9, "at the cost of time: " + counted.hours() + " vs " + wk.hours());
    }

    @Test
    void thePartyTakesTheRadsOnItsSheetAndStandingThereGoesOn() {
        Arrays.fill(m.ground, (byte) 3);
        PlayerMock p = player();
        Character c = plugin.character(p);
        double r0 = c.survival.getOrDefault(Rules.Stat.RADS, 0.0);
        String r = Travel.go(plugin, p, "Roadside", true, WorldMapTest.fixed(0.999999));
        assertTrue(r.contains("toward Roadside"), r);
        assertTrue(c.survival.get(Rules.Stat.RADS) > r0 + 50, "the march's rads on his bar: " + r0 + " -> " + c.survival.get(Rules.Stat.RADS));
        assertTrue(c.locationRads >= 60, "where he stands: " + c.locationRads);
        assertTrue(Travel.table().get(Travel.table().size() - 1).contains("rads an hour"), "the GM's table shows it");
    }

    @Test
    void aGeigerCounterInThePackShowsTheGroundAndKeepsTheBarDown() {
        Arrays.fill(m.ground, (byte) 2);
        PlayerMock p = player();
        p.getInventory().addItem(Arena.stacks("gear:Geiger counter", 1).get(0));
        assertTrue(Travel.geiger(plugin, java.util.List.of(p)));
        Character c = plugin.character(p);
        double r0 = c.survival.getOrDefault(Rules.Stat.RADS, 0.0);
        String r = Travel.go(plugin, p, "Roadside", true, WorldMapTest.fixed(0.999999));
        assertTrue(r.contains("The Geiger counter clicked on the way"), r);
        assertEquals(r0, c.survival.getOrDefault(Rules.Stat.RADS, 0.0), 1e-9, "no rads: gone round");
        assertFalse(Travel.geiger(plugin, java.util.List.of(player())), "without one");
    }

    @Test
    void stayingOnAHotPatchDosesByTheHour() {
        Arrays.fill(m.ground, (byte) 3);
        double here = m.spotRads(Travel.cell(Travel.pi, Travel.pj)[0], Travel.cell(Travel.pi, Travel.pj)[1], Travel.years());
        Travel.Walk wk = Travel.stay(3, 12, false, WorldMapTest.fixed(0.999999));
        assertEquals(3 * here, wk.rads(), 1e-9);
        assertEquals(here, Travel.hereRads(true), 1e-9, "heavy ground: the counter cannot help");
        Arrays.fill(m.ground, (byte) 0);
        assertEquals(0, Travel.stay(3, 12, false, WorldMapTest.fixed(0.999999)).rads(), 1e-12);
    }

    @Test
    void aCaravanGoesRoundTheHotGroundAtTheCostOfTime() {
        WorldMap.Place a = m.place("Westtown"), z = m.place("Roadside");
        Arrays.fill(m.ground, (byte) 0);
        assertArrayEquals(new double[]{0, 0}, Caravans.hot(a.i() + 0.5, a.j() + 0.5, z.i() + 0.5, z.j() + 0.5), 1e-12);
        Arrays.fill(m.ground, (byte) 3);
        double km = m.km(a.i() + 0.5, a.j() + 0.5, z.i() + 0.5, z.j() + 0.5);
        double[] h = Caravans.hot(a.i() + 0.5, a.j() + 0.5, z.i() + 0.5, z.j() + 0.5);
        assertEquals(km, h[0], 1e-6, "all of it hot");
        assertEquals(Crews.walkHours(km) * (Travel.SPOT_DETOUR - 1), h[1], 1e-6, "half again its walk");
    }
}
