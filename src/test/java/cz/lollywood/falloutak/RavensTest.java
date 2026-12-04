package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 77, the raven flocks (`09d` §1; round 7: *"the attack on wounded would be only on defenceless that are alone"*; 12-02: *"they
 * could show us dying people etc., but they should not be much enemies"*): they gather over one lying dying or dead out under the sky
 * by day, peck only the lone and defenceless, circle over gravity and time, and over a place the GM sets. Game time only.
 */
class RavensTest extends MockGame {

    /** A human of fives (HP 25, dead below −5) lying dying at 08:00 game time, out under the open sky and alone. */
    private static Character lyingOut() {
        Character c = Part3Test.of("Human", 5, 5, 5, 5, 5, 5, 5);
        c.hp = -1;
        c.ravensSky = true;
        c.alone = true;
        Ravens.mark(c);
        return c;
    }

    @Test
    void theyGatherOverOneLyingOutThereAfterAQuarterOfAnHour() {
        Character c = lyingOut();
        assertEquals(c.now(), c.lyingSince, 1e-9, "the game time he went down");
        assertFalse(Ravens.over(c), "not at once");
        Hud.pass(c, 14);
        assertFalse(Ravens.over(c));
        Hud.pass(c, 1);
        assertTrue(Ravens.over(c), "15 game minutes lying there");
        assertTrue(Hud.around(c).stream().anyMatch(s -> s.startsWith("ravens circle over you")), Hud.around(c).toString());
        c.ravensSky = false;
        assertFalse(Ravens.over(c), "under a roof none see him");
        c.ravensSky = true;
        c.hp = 3;
        Ravens.mark(c);
        assertEquals(-1, c.lyingSince, 1e-9, "up again: the time is cleared");
        assertFalse(Ravens.over(c));
    }

    @Test
    void aDeadBodyDrawsThemTooButIsNotPecked() {
        Character c = lyingOut();
        c.dead = true;
        Hud.pass(c, 20);
        assertTrue(Ravens.over(c), "over the dead as over the dying");
        assertFalse(Ravens.defenceless(c), "the dead are no one to peck");
        assertEquals(Double.POSITIVE_INFINITY, Ravens.nextPeck(c));
    }

    @Test
    void theyPeckOneLyingAloneAndDefencelessEveryTenMinutesFromHalfAnHour() {
        Character c = lyingOut();
        String r = Hud.pass(c, 29);
        assertEquals(-1, c.hp, "nothing before 30 minutes");
        r = Hud.pass(c, 31);   // to 60: pecks at 30, 40, 50 and 60
        assertEquals(-5, c.hp, "4 pecks of 1 HP: " + r);
        assertNotNull(r);
        assertTrue(r.contains("a raven lands beside you and pecks"), r);
        assertFalse(c.inArrest(), "−5 is still dying (dead below −5)");
        Hud.pass(c, 10);
        assertTrue(c.inArrest(), "the next peck takes him below −Endurance: clinical death");
        Hud.pass(c, 10);
        assertEquals(-7, c.hp, "the body in clinical death is still defenceless");
    }

    @Test
    void neverOneWithOthersNearOrUnderARoofOrAtNight() {
        Character c = lyingOut();
        c.alone = false;
        Hud.pass(c, 60);
        assertEquals(-1, c.hp, "someone up within 16 blocks: they keep circling");
        assertTrue(Ravens.over(c), "but the sign is there");

        Character d = lyingOut();
        d.ravensSky = false;
        Hud.pass(d, 60);
        assertEquals(-1, d.hp, "under a roof");

        Character n = Part3Test.of("Human", 5, 5, 5, 5, 5, 5, 5);
        n.dayStart = 17 + 40 / 60.0;   // 17:40: the first peck would fall at 18:10
        n.hp = -1;
        n.ravensSky = n.alone = true;
        Ravens.mark(n);
        Hud.pass(n, 120);
        assertEquals(-1, n.hp, "at night they roost");
        assertFalse(Ravens.over(n));
    }

    @Test
    void neverOneWhoCanFight() {
        Character c = Part3Test.of("Human", 5, 5, 5, 5, 5, 5, 5);
        c.ravensSky = c.alone = true;
        Ravens.mark(c);
        assertFalse(Ravens.lying(c));
        assertFalse(Ravens.defenceless(c), "up and able: no one for them");
        int hp = c.hp;
        Hud.pass(c, 120);
        assertEquals(hp, c.hp);
        assertEquals(-1, c.lyingSince, 1e-9);
    }

    @Test
    void onTheServerTheyReadTheSkyAndWhoIsNear() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        c.hp = -1;
        plugin.hud.tick();
        assertTrue(c.ravensSky, "the flat world: nothing over his head");
        assertTrue(c.alone);
        assertTrue(c.lyingSince >= 0);
        said(p);
        Hud.pass(c, 15);
        plugin.hud.tick();
        assertTrue(plugin.ravens.flocks.containsKey(p.getUniqueId().toString()), "his flock circles");
        String s = said(p);
        assertTrue(s.contains("Ravens gather and circle high over you"), s);
        plugin.hud.tick();
        assertFalse(said(p).contains("Ravens gather"), "told once");

        PlayerMock q = player(8.5, 0.5, false);
        plugin.hud.tick();
        assertFalse(c.alone, "a friend 8 blocks away, up");
        plugin.character(q).hp = -2;
        plugin.hud.tick();
        assertTrue(c.alone, "one lying down himself drives no raven off");

        world.getBlockAt(0, 10, 0).setType(org.bukkit.Material.STONE);
        plugin.hud.tick();
        assertFalse(c.ravensSky, "a roof over him");
        assertFalse(plugin.ravens.flocks.containsKey(p.getUniqueId().toString()));
        plugin.ravens.draw();   // the look: whatever the test server can draw
    }

    @Test
    void theGmSetsAFlockOverAPlaceAndSendsItOff() {
        PlayerMock g = player();
        Menus.gm(g);
        click("Ravens over a place");
        assertEquals(1, plugin.ravens.gm.size());
        assertTrue(said(g).contains("Ravens circle over"));
        plugin.hud.tick();
        assertEquals(1, plugin.ravens.flocks.keySet().stream().filter(k -> k.startsWith("gm:")).count(), "it circles");
        plugin.ravens.draw();
        click("Ravens over a place (1)");
        assertTrue(plugin.ravens.gm.isEmpty(), "the same place again: off");
        assertTrue(said(g).contains("fly off"));
    }

    @Test
    void theyCircleOverGravityAndTimeByDay() {
        PlayerMock p = player();
        plugin.character(p);
        for (String k : new String[]{"time", "pull", "heat"}) {
            Zones.Zone z = AnomaliesTest.zone(k);
            z.id = k;
            z.world = world.getName();
            z.x1 = 20; z.y1 = 5; z.z1 = 0;
            plugin.zones.list.add(z);
        }
        plugin.hud.tick();
        assertTrue(plugin.ravens.flocks.containsKey("a:time"));
        assertTrue(plugin.ravens.flocks.containsKey("a:pull"));
        assertFalse(plugin.ravens.flocks.containsKey("a:heat"), "only gravity and time (09c §1)");
        plugin.character(p).dayStart = 22;
        plugin.hud.tick();
        assertFalse(plugin.ravens.flocks.containsKey("a:time"), "at night they roost");
    }

    @Test
    void aFlockIsSevenBirdsHighUpOnACircle() {
        for (long f : new long[]{0, 17, 1000}) {
            var birds = Ravens.birds(f, 3);
            assertEquals(Ravens.BIRDS, birds.size());
            for (double[] b : birds) {
                double r = Math.hypot(b[0], b[2]);
                assertTrue(r >= Ravens.RADIUS * 0.8 - 1e-9 && r <= Ravens.RADIUS * 1.15 + 1e-9, "r " + r);
                assertTrue(Math.abs(b[1] - Ravens.HEIGHT) <= 2.5 + 1e-9, "h " + b[1]);
            }
        }
    }
}
