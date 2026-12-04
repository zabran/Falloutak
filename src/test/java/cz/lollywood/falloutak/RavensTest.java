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

    @org.junit.jupiter.api.AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); Travel.nestsGone.clear(); Loot.clear(); }

    @Test
    void theUndeadAreNeverPeckedButTheSignShows() {
        // 12-04 (9): "Pecking - they should also ignore undead."
        Character v = Part3Test.of("Coldvein", 5, 5, 5, 5, 5, 5, 5);
        assertTrue(Ravens.undead(v));
        assertFalse(Ravens.undead(Part3Test.of("Ghoul", 5, 5, 5, 5, 5, 5, 5)), "a ghoul lives");
        v.hp = -1;
        v.ravensSky = v.alone = true;
        Ravens.mark(v);
        Hud.pass(v, 60);
        assertEquals(-1, v.hp, "an hour alone and down: not one peck");
        assertTrue(Ravens.over(v), "the sign for whoever looks for him");
        assertEquals(Double.POSITIVE_INFINITY, Ravens.nextPeck(v));
    }

    @Test
    void theirNestsTakenDownKeepThemAwayForAMonth() {
        // 12-04 (9): "it should be possible to remove their nests in the area"
        Travel.use(WorldMapTest.fixture());
        Travel.here("Roadside");
        PlayerMock p = player();
        Character c = plugin.character(p);
        assertTrue(Ravens.here(), "their territories cover the land: everywhere by default");
        double t0 = c.now();
        Travel.menu(plugin, p);
        Ui.Page pg = click("Take down the raven nests");
        assertFalse(Ravens.here());
        assertEquals(t0 + Travel.NESTS_HOURS, c.now(), 1e-6, "two hours of his game time");
        assertTrue(pg.toString().contains("No ravens nest within") || said(p).contains("take them down"), pg.toString());
        assertTrue(Travel.takeDownNests(plugin, p).startsWith("!"), "down already");

        c.hp = -1;
        plugin.hud.tick();
        Hud.pass(c, 60);
        plugin.hud.tick();
        assertFalse(c.ravensSky, "none nest here");
        assertFalse(Ravens.over(c));
        assertEquals(-1, c.hp);

        Travel.today += Travel.NESTS_DAYS + 1;
        assertTrue(Ravens.here(), "a month on, a new pair has moved in");
        Travel.today -= Travel.NESTS_DAYS + 1;
        Travel.pi += 6;   // ~2.7 km away: another pair's ground
        assertTrue(Ravens.here(), "beyond " + Ravens.REACH_KM + " km they still nest");
    }

    @Test
    void aFightDrawsThemFromItsSecondRoundThenTheyCircleOverItsField() {
        // 12-04 (9): "please automate this to show anomalies, fights or dying people"
        Arena.use = world;
        Travel.use(WorldMapTest.fixture());
        Travel.here("Roadside");
        PlayerMock a = player();
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("creature:myvalove"), "fight", 3), true));
        Travel.sceneTerrain = "forest";
        String r = Travel.battleMap(plugin, a, Arena.Mode.TALK);
        assertFalse(r.startsWith("!"), r);
        Battle.Fight f = plugin.battle.state(a).fight;
        f.round = 1;
        plugin.hud.tick();
        assertFalse(plugin.ravens.flocks.keySet().stream().anyMatch(k -> k.startsWith("f:")), "not before the shots are heard");
        f.round = Ravens.FIGHT_ROUND;
        plugin.hud.tick();
        assertTrue(plugin.ravens.flocks.containsKey("f:0"), "the fight's noise: " + plugin.ravens.flocks.keySet());
        org.bukkit.Location at = plugin.ravens.flocks.get("f:0");

        Travel.nestsGone.add(new Travel.NestsGone((int) Math.floor(Travel.pi), (int) Math.floor(Travel.pj), Integer.MAX_VALUE));
        plugin.hud.tick();
        assertFalse(plugin.ravens.flocks.containsKey("f:0"), "their nests taken down: none come");
        Travel.nestsGone.clear();

        Battle.Target t = f.targets.values().iterator().next();
        t.dead = true;
        plugin.battle.stop(a);
        assertTrue(Loot.collect(f, new java.util.Random(1)) >= 1);
        a.teleport(at);
        plugin.hud.tick();
        assertTrue(plugin.ravens.flocks.containsKey("field"), "over the field while its bodies lie there");
        Loot.clear();
        plugin.hud.tick();
        assertFalse(plugin.ravens.flocks.containsKey("field"), "the field left");
        assertNull(plugin.ravens.field);
    }

    private java.util.List<org.bukkit.entity.Bat> ravens() {
        java.util.List<org.bukkit.entity.Bat> l = new java.util.ArrayList<>();
        for (org.bukkit.entity.Entity e : world.getEntities())
            if (e instanceof org.bukkit.entity.Bat b && b.getScoreboardTags().contains(Ravens.BIRD) && b.isValid()) l.add(b);
        return l;
    }

    @Test
    void nearHimTheFlockIsBirdsOnBatsAndTheyGoWhenHeIsUp() {
        // 12-04 (9): "yes, I would base them on MC bats, they can be similar."
        PlayerMock p = player();
        Character c = plugin.character(p);
        c.hp = -1;
        plugin.hud.tick();
        Hud.pass(c, 15);
        plugin.hud.tick();
        plugin.ravens.draw();
        java.util.List<org.bukkit.entity.Bat> bs = ravens();
        assertEquals(Ravens.BIRDS, bs.size(), "the flock's seven, each a bat");
        for (org.bukkit.entity.Bat b : bs) {
            double r = Math.hypot(b.getLocation().getX() - p.getLocation().getX(), b.getLocation().getZ() - p.getLocation().getZ());
            assertTrue(r >= Ravens.RADIUS * 0.8 - 1e-6 && r <= Ravens.RADIUS * 1.15 + 1e-6, "on its circle: " + r);
            assertEquals(Ravens.HEIGHT, b.getLocation().getY() - p.getLocation().getY(), 2.6, "high up");
            assertFalse(b.hasAI(), "flown on our track");
            assertTrue(b.isInvulnerable() && !b.isPersistent(), "unhurt, never saved");
            assertTrue(b.getScoreboardTags().contains(Creatures.TAG + ":raven"), "the model's name for BetterModel");
        }
        for (int i = 0; i < 5; i++) plugin.ravens.draw();
        assertEquals(Ravens.BIRDS, ravens().size(), "the same birds go round, none added");
        c.hp = 5;
        plugin.hud.tick();
        plugin.ravens.draw();
        assertTrue(ravens().isEmpty(), "up again: they fly off");
    }

    @Test
    void farOffTheyAreOnlySpecks() {
        PlayerMock p = player();
        plugin.character(p);
        org.bukkit.Location far = p.getLocation().clone().add(100, 0, 0);
        plugin.ravens.gm.put("gm:far", new Object[]{far, System.currentTimeMillis() + 60_000});
        plugin.hud.tick();
        assertTrue(plugin.ravens.flocks.containsKey("gm:far"));
        plugin.ravens.draw();
        assertTrue(ravens().isEmpty(), "beyond " + Ravens.NEAR + " blocks no bird is spawned, only the specks");
        p.teleport(far.clone().add(10, 0, 0));
        plugin.ravens.draw();
        assertEquals(Ravens.BIRDS, ravens().size(), "come near and they are birds");
    }

    @Test
    void twoLandBesideTheLoneOneTheyPeckAndRiseWhenAFriendComes() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        c.hp = -1;
        plugin.hud.tick();
        Hud.pass(c, Ravens.LAND_MIN);
        plugin.hud.tick();
        assertTrue(plugin.ravens.landing.contains(p.getUniqueId().toString()));
        for (int i = 0; i < 40; i++) plugin.ravens.draw();
        long onGround = ravens().stream().filter(b -> b.getLocation().distance(p.getLocation()) < 2.0).count();
        assertEquals(Ravens.LANDED, onGround, "two beside him, pecking");
        assertEquals(Ravens.BIRDS - Ravens.LANDED, ravens().stream().filter(b -> b.getLocation().getY() - p.getLocation().getY() > 15).count(),
                "the rest circle on");

        PlayerMock q = player(6.5, 0.5, false);
        plugin.character(q);
        plugin.hud.tick();
        assertFalse(plugin.ravens.landing.contains(p.getUniqueId().toString()), "a friend up beside him");
        for (int i = 0; i < 40; i++) plugin.ravens.draw();
        assertEquals(0, ravens().stream().filter(b -> b.getLocation().getY() - p.getLocation().getY() < 15).count(), "they rise back up");
    }

    @Test
    void itsModelHasEveryAnimationTheGamePlaysAndABatUnderIt() throws Exception {
        Creatures.Kind k = Creatures.KINDS.get("raven");
        assertEquals(org.bukkit.entity.Bat.class, k.base(), "built as Minecraft's bat is, and on one");
        com.google.gson.JsonObject m = com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(
                java.nio.file.Path.of("models/raven.bbmodel"))).getAsJsonObject();
        java.util.Set<String> names = new java.util.HashSet<>();
        for (var a : m.getAsJsonArray("animations")) names.add(a.getAsJsonObject().get("name").getAsString());
        for (String a : k.animations()) assertTrue(names.contains(a), a);
        assertTrue(names.containsAll(java.util.List.of("idle_fly", "walk_fly", "peck", "spawn")), "the flyer's names, the peck, the take-off: " + names);
    }
}
