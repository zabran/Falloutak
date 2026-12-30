package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 0.65.0, `09b` round 9 (Marek 11-23, verbatim: *"I agree with the anomalies+artefacts - please add them to the plugin."* · *"the black
 * glass - make it +60 while standing still."* · *""Do you want a Stalker-style "surge" storm?" - yes, I would make it the Black Rain.
 * Build it."*): the anomalies of `09c`, their artifacts, the nut, the detector and the Black Rain.
 */
class AnomaliesTest extends MockGame {
    static Character human() { return Part3Test.of("Human", 5, 5, 5, 5, 5, 6, 5); }

    static Zones.Zone zone(String kind) {
        Zones.Zone z = new Zones.Zone();
        z.id = "1"; z.world = "world"; z.ball = true; z.r = 2; z.anomaly = kind;
        return z;
    }

    @Test
    void thirteenKindsAndTwelveArtifactsAsIn09c() {
        assertEquals(14, Anomalies.KINDS.size(), "13, the gravity one in two");
        assertEquals(12, Anomalies.ARTIFACTS.size());
        for (Anomalies.Kind k : Anomalies.KINDS.values())
            assertTrue(k.artifact().isEmpty() || Anomalies.ARTIFACTS.containsKey(k.artifact()), k.name());
        assertEquals(1, Anomalies.KINDS.get("throw").recharge());
        assertEquals(2, Anomalies.KINDS.get("lightning").recharge());
        assertEquals(0, Anomalies.KINDS.get("heat").recharge());
    }

    @Test
    void aRechargingKindFiresThenIsSpent() {
        Character c = human();
        Zones.Zone z = zone("throw");
        int hp0 = c.hp;
        String first = Anomalies.fire(c, z, 5, Part3Test.fixed(0.9, 10));   // 3d10 at 10 each = 30
        assertTrue(first.startsWith("the throw: hit for"), first);
        assertTrue(c.hp < hp0);
        assertEquals(7, z.spentUntil, "fired at round 5: spent in round 6");
        assertTrue(Anomalies.fire(c, z, 6, Part3Test.fixed(0.9, 10)).contains("spent"));
        assertTrue(Anomalies.fire(c, z, 7, Part3Test.fixed(0.9, 10)).startsWith("the throw"));
        Zones.Zone l = zone("lightning");
        Anomalies.fire(c, l, 1, Part3Test.fixed(0.9, 8));
        assertTrue(Anomalies.fire(c, l, 3, Part3Test.fixed(0.9, 8)).contains("spent"), "the lightning: two rounds");
        assertTrue(Anomalies.fire(c, l, 4, Part3Test.fixed(0.9, 8)).startsWith("lightning"));
    }

    @Test
    void luckyEscapeJerksTheBodyBackFromTheFirstHit() {
        Character c = human();                                                // Luck 5: 10 %
        int hp0 = c.hp;
        assertTrue(Anomalies.enter(c, zone("heat"), 0, Part3Test.fixed(0.5, 10)).contains("LUCKY ESCAPE"));
        assertEquals(hp0, c.hp);
        assertTrue(Anomalies.enter(c, zone("heat"), 0, Part3Test.fixed(0.5, 11)).contains("the heat: hit for"));
        assertTrue(c.hp < hp0);
        assertTrue(Anomalies.enter(c, zone("magnet"), 0, Part3Test.fixed(0.5, 1)).contains("the magnet"), "no harm: no escape needed");
    }

    @Test
    void theNormalHarmGoesThroughDtAndDr() {
        Character c = human();
        assertEquals(Math.round(Math.max(0, 30 - c.dt()) * (1 - c.dr())), c.harm(30, 0));
        assertEquals(30, c.harm(30, 4), "no Heat resistance");
    }

    @Test
    void timeRunsSixHoursARoundAndTheColdChills() {
        Character c = human();
        double clock0 = c.clock;
        Anomalies.hit(c, Anomalies.KINDS.get("time"), Part3Test.fixed(0.5, 1));
        assertEquals(clock0 + 6, c.clock, 1e-9);
        double h0 = c.survival.get(Rules.Stat.HYPOTHERMIA);
        Anomalies.hit(c, Anomalies.KINDS.get("cold"), Part3Test.fixed(0.5, 1));
        assertEquals(h0 + 10 * (1 - Math.max(0, c.resistances()[5]) / 100), c.survival.get(Rules.Stat.HYPOTHERMIA), 1e-9);
    }

    @Test
    void theEnvironmentRoundsRunOnlyForTheKindsThatHurt() {
        Character c = human();
        c.anomaly = "heat";
        assertTrue(c.envHarm());
        c.anomaly = "magnet";
        assertFalse(c.envHarm());
        c.anomaly = "";
        c.rainExposed = true;
        assertTrue(c.envHarm());
        c.wearing.add("Hazard suit");
        assertFalse(c.envHarm(), "the Black Rain runs off the suit");
    }

    @Test
    void theInsideEffects() {
        Character c = human();
        assertEquals(-30, Anomalies.insideEffect(c, "magnet").other().get("to_hit"), 1e-9);
        assertEquals(-10, Anomalies.insideEffect(c, "echo").other().get("skill:Guns"), 1e-9);
        assertEquals(-30, Anomalies.insideEffect(c, "radio").other().get("skill:Sneak"), 1e-9);
        assertNull(Anomalies.insideEffect(c, "heat"));
    }

    @Test
    void theBlackGlassGivesSixtyOnlyStandingStill() {
        Character c = human();
        double s0 = c.skillBonus("Sneak", false);
        int p0 = c.attr(Rules.P, false);
        c.belt(Set.of("Black glass"), true);
        assertEquals(s0 + 60, c.skillBonus("Sneak", false), 1e-9);
        assertEquals(p0 - 1, c.attr(Rules.P, false));
        c.belt(Set.of("Black glass"), false);
        assertEquals(s0, c.skillBonus("Sneak", false), 1e-9, "moving: no +60");
        assertEquals(p0 - 1, c.attr(Rules.P, false), "the price stays");
        c.belt(Set.of(), false);
        assertEquals(p0, c.attr(Rules.P, false), "off the belt: nothing");
        assertTrue(c.effects.stream().noneMatch(e -> e.slot().startsWith("artifact:")));
    }

    @Test
    void theArtifactsPricesAndGainsCount() {
        Character c = human();
        int r0 = c.healingRate();
        double food0 = c.hourly(Rules.Stat.FOOD);
        c.belt(Set.of("Green heart"), false);
        assertEquals(r0 + 1, c.healingRate());
        assertEquals(food0 * 1.25, c.hourly(Rules.Stat.FOOD), 1e-9);
        c.belt(Set.of("Stopped watch"), false);
        assertEquals(2, c.hourly(Rules.Stat.RADS), 1e-9, "+2 rads an hour");
        c.belt(Set.of("Ember"), false);
        c.survival.put(Rules.Stat.HYPOTHERMIA, 0.9 * c.max(Rules.Stat.HYPOTHERMIA));
        Hud.hour(c);
        assertTrue(c.survival.get(Rules.Stat.HYPOTHERMIA) <= 0.4 * c.max(Rules.Stat.HYPOTHERMIA) + 1e-9, "the ember: Minor at most");
    }

    @Test
    void theBlackRainBurnsInTheOpenAndTheSuitKeepsItOff() {
        Character c = human();
        assertNull(Anomalies.rainRound(c, Part3Test.fixed(0.5, 1)), "under a roof: nothing");
        c.rainExposed = true;
        double r0 = c.survival.get(Rules.Stat.RADS);
        int hp0 = c.hp;
        String s = Anomalies.rainRound(c, Part3Test.fixed(0.5, 4));
        assertTrue(s.startsWith("THE BLACK RAIN"), s);
        assertEquals(r0 + 25 * (1 - c.resistances()[1] / 100), c.survival.get(Rules.Stat.RADS), 1e-9);
        assertEquals(hp0 - 4, c.hp);
        c.wearing.add("Hazard suit");
        assertTrue(Anomalies.rainRound(c, Part3Test.fixed(0.5, 4)).contains("runs off"));
    }

    // ------------------------------------------------------------------ on the mock server
    @Test
    void walkingInHitsAtOnceAndTheArtifactIsTakenAtItsHeart() {
        PlayerMock p = player(0.5, 0.5, false);
        Character c = plugin.character(p);
        Zones.Zone z = plugin.zones.anomaly(new Location(world, 0.5, 5, 0.5), 2, "magnet");
        z.artifact = "Lodestone";
        plugin.hud.tick();
        assertEquals("magnet", c.anomaly);
        assertTrue(c.effects.stream().anyMatch(e -> e.slot().equals("anomaly")));
        assertTrue(Items.carried(p).containsKey("artifact:Lodestone"), "at its heart: taken");
        assertEquals("", z.artifact);
        p.teleport(new Location(world, 20.5, 4, 20.5));
        plugin.hud.tick();
        assertEquals("", c.anomaly);
        assertTrue(c.effects.stream().noneMatch(e -> e.slot().equals("anomaly")));
    }

    /** The 256th's rope, 09c §1's *"a rope tied to someone outside pulls you out (his Strength check)"*: of one that holds, by who stands outside with a rope. */
    @Test
    void aRopePullsOneOfThePartyOut() {
        PlayerMock p = player(0.5, 0.5, false), q = player(6.5, 0.5, false);
        p.teleport(new Location(world, 0.5, 4, 0.5));
        q.teleport(new Location(world, 6.5, 4, 0.5));
        Zones.Zone z = plugin.zones.anomaly(new Location(world, 6.5, 4.5, 0.5), 3, "pull");
        plugin.character(q);
        assertEquals(java.util.List.of(), plugin.anomalies.held(p), "no rope");
        p.getInventory().addItem(Items.make(Climbing.ROPE, 1));
        assertEquals(java.util.List.of(q), plugin.anomalies.held(p));
        assertEquals(80, plugin.anomalies.haulNeed(q), "three blocks deep in the pull");
        assertEquals(10.0 * plugin.character(p).attrs(false)[Rules.S], Anomalies.arm(plugin.character(p)));
        Random was = Try.dice;
        try {
            Try.dice = TryTest.at(100, 1);
            assertTrue(plugin.anomalies.haul(p, q).startsWith("! the rope runs"));
            assertEquals(6, q.getLocation().getBlockX());
            Try.dice = TryTest.at(1, 1);
            assertTrue(plugin.anomalies.haul(p, q).startsWith("You pull"));
            assertEquals(0, q.getLocation().getBlockX());
        } finally { Try.dice = was; }
        assertTrue(plugin.anomalies.haul(p, q).startsWith("! nobody"), "he is out");
        plugin.zones.remove(z);
        plugin.zones.anomaly(new Location(world, 6.5, 4.5, 0.5), 3, "heat");
        q.teleport(new Location(world, 6.5, 4, 0.5));
        assertEquals(java.util.List.of(), plugin.anomalies.held(p), "the heat holds nobody");
    }

    @Test
    void theNutSetsOffTheFirstAnomalyAndTheBlindSpotSwallowsIt() {
        PlayerMock p = player(0.5, 0.5, false);
        p.teleport(new Location(world, 0.5, 4, 0.5, -90, 0));                 // looking along +x
        Zones.Zone z = plugin.zones.anomaly(new Location(world, 6.5, 5.6, 0.5), 2, "throw");
        String s = plugin.anomalies.throwNut(p);
        assertTrue(s.contains("sets off gravity: the throw") && s.contains("spent"), s);
        assertEquals(plugin.zones.round + 2, z.spentUntil);
        plugin.zones.remove(z);
        plugin.zones.anomaly(new Location(world, 6.5, 5.6, 0.5), 2, "blind");
        assertTrue(plugin.anomalies.throwNut(p).contains("NEVER LANDS"));
    }

    @Test
    void theDetectorSaysMoreByItsTier() {
        PlayerMock p = player(0.5, 0.5, false);
        p.teleport(new Location(world, 0.5, 4, 0.5, -90, 0));
        Zones.Zone z = plugin.zones.anomaly(new Location(world, 6.5, 5, 0.5), 2, "cold");
        z.artifact = "Frost pearl";
        assertEquals("", plugin.anomalies.detect(p, Items.carried(p)));
        Items.give(p, "gear:Anomaly detector I", 1);
        String one = plugin.anomalies.detect(p, Items.carried(p));
        assertTrue(one.contains("DETECTOR: 4 m") && !one.contains("cold"), one);
        Items.give(p, "gear:Anomaly detector IV", 1);
        String four = plugin.anomalies.detect(p, Items.carried(p));
        assertTrue(four.contains("ahead") && four.contains("cold") && four.contains("AN ARTIFACT"), four);
    }

    @Test
    void theBlackRainFindsThoseUnderTheSkyAndMovesTheFieldsWhenItEnds() {
        PlayerMock gm = player(0.5, 0.5, true), out = player(10.5, 10.5, false), roofed = player(20.5, 20.5, false);
        world.getBlockAt(20, 8, 20).setType(Material.STONE);                  // a roof over the second
        plugin.character(out);
        plugin.character(roofed);
        Zones.Zone z = plugin.zones.anomaly(new Location(world, 30.5, 5, 30.5), 2, "heat");
        double x0 = z.x1, z0 = z.z1;
        assertTrue(Menus.rainCommand(gm, new String[]{"start", "3", "0"}).startsWith("The Black Rain falls"));
        plugin.anomalies.rainTick();
        assertTrue(plugin.character(out).rainExposed);
        assertFalse(plugin.character(roofed).rainExposed);
        assertTrue(plugin.character(out).envHarm(), "out in it: the rounds run");
        plugin.zones.rounds(3);
        plugin.anomalies.rainTick();                                           // its rounds are over
        assertEquals(0, plugin.anomalies.rainPhase);
        assertFalse(plugin.character(out).rainExposed);
        assertTrue(Math.abs(z.x1 - x0) <= 8 && Math.abs(z.z1 - z0) <= 8);
    }

    @Test
    void theGmCommandsPlaceAndRemove() {
        PlayerMock gm = player(0.5, 0.5, true);
        assertTrue(Menus.anomalyCommand(gm, new String[]{"place", "lift", "3"}).contains("anomaly: the lift"));
        assertTrue(Menus.anomalyCommand(gm, new String[]{"give", "Black glass"}).contains("Sneak +60 standing still"));
        assertTrue(Items.carried(gm).containsKey("artifact:Black glass"));
        assertTrue(Menus.anomalyCommand(gm, new String[]{"remove"}).startsWith("removed"));
        assertEquals("No anomalies.", Menus.anomalyCommand(gm, new String[]{"list"}));
        assertEquals("GMs only.", Menus.anomalyCommand(player(2.5, 2.5, false), new String[]{"list"}));
    }

    @Test
    void aMapsOwnFieldIsMadeOnceGlowsMoreInASurgeAndStaysPut() throws Exception {   // 12-05 (2): "lets add it"
        // a made-up passage of 3 cells along x at the feet's y 4: stone walls on both sides at head height, a vault over it
        for (int x = 40; x <= 42; x++) {
            world.getBlockAt(x, 5, 1).setType(Material.STONE);
            world.getBlockAt(x, 5, -1).setType(Material.STONE);
            world.getBlockAt(x, 6, 0).setType(Material.STONE);
        }
        String w = world.getName();
        String json = "{\"worlds\": [\"elsewhere\"], \"fields_worlds\": [\"" + w + "\"], \"fields\": [{\"id\": \"a-test-field\", "
                + "\"glow\": [[40, 4, 0], [41, 4, 0], [42, 4, 0]], \"anomalies\": [{\"kind\": \"echo\", \"x\": 40, \"y\": 4, \"z\": 0, \"r\": 1.5}, "
                + "{\"kind\": \"radio\", \"x\": 42, \"y\": 4, \"z\": 0, \"r\": 1.5, \"artifact\": \"Crystal\"}, "
                + "{\"kind\": \"no such kind\", \"x\": 0, \"y\": 4, \"z\": 0}]}]}";
        Path dir = Files.createTempDirectory("fields");
        assertTrue(plugin.anomalies.loadFields(dir).contains("no underground.json"));
        Files.writeString(dir.resolve(Bats.FILE), json);
        int before = plugin.zones.list.size();
        assertEquals("fields: 1 in [" + w + "], 2 anomalies made", plugin.anomalies.loadFields(dir));
        List<Zones.Zone> mine = plugin.zones.list.stream().filter(z -> !z.place.isEmpty()).toList();
        assertEquals(2, mine.size(), "an unknown kind skipped");
        Zones.Zone echo = mine.get(0), radio = mine.get(1);
        assertEquals("echo", echo.anomaly);
        assertEquals(40.5, echo.x1, 1e-9);
        assertEquals(5.0, echo.y1, 1e-9, "the ball's centre a block over the feet");
        assertEquals(1.5, echo.r, 1e-9);
        assertEquals("", echo.artifact);
        assertEquals("Crystal", radio.artifact);
        assertEquals("a-test-field:0@" + w, echo.place);
        assertTrue(echo.describe().contains("the map's own"), echo.describe());
        assertEquals("fields: 1 in [" + w + "]", plugin.anomalies.loadFields(dir), "made once: a restart makes none again");
        // 186: the map's bad air, its feet cells; whoever stands on one breathes the game's bad air; the GM airs a place for good
        Path air = Files.createTempDirectory("air");
        Files.writeString(air.resolve(Bats.FILE), "{\"worlds\": [\"" + w + "\"], \"bad_air\": [[60, 4, 0], [61, 4, 0], [90, 4, 0]]}");
        assertEquals("fields: 0 in [" + w + "], 3 cells of bad air", plugin.anomalies.loadFields(air));
        assertTrue(plugin.zones.mapBadAir(w, 61, 4, 0));
        assertFalse(plugin.zones.mapBadAir(w, 61, 5, 0));
        PlayerMock down = player(61.5, 0.5, false);
        down.teleport(new org.bukkit.Location(world, 61.5, 4, 0.5));
        Character dc = plugin.character(down);
        plugin.zones.apply(dc, down);
        assertEquals("bad air", dc.gasHere().name());
        assertEquals(2, plugin.anomalies.airHere(w, 60, 4, 0, 8), "the two near cells aired, the far one stays");
        assertEquals("fields: 0 in [" + w + "], 1 cells of bad air", plugin.anomalies.loadFields(air), "aired for good: a restart keeps it");
        plugin.zones.apply(dc, down);
        assertNull(dc.gasHere());
        // 187: the cellar gang's chimneys and fans air its quarters, only in the gang's world (on day D the chimneys are filled)
        Path gang = Files.createTempDirectory("gangair");
        Files.writeString(gang.resolve(Bats.FILE), "{\"worlds\": [\"" + w + "\"], \"bad_air\": [[60, 4, 0], [61, 4, 0], [90, 4, 0]],"
                + " \"bad_air_worlds\": [\"" + w + "\", \"dayD\"], \"gang_worlds\": [\"" + w + "\"], \"gang_aired\": [[90, 4, 0]]}");
        assertEquals("fields: 0 in [" + w + "], 5 cells of bad air", plugin.anomalies.loadFields(gang), "2 in the gang's world, 3 on day D");
        assertFalse(plugin.zones.mapBadAir(w, 90, 4, 0), "aired by the gang");
        assertTrue(plugin.zones.mapBadAir(w, 60, 4, 0), "a corner the gang left bad");
        assertTrue(plugin.zones.mapBadAir("dayD", 90, 4, 0), "no gang on day D");
        plugin.zones.mapAir.clear();
        plugin.anomalies.loadFields(dir);   // the test's own field back
        plugin.zones.list.remove(echo);                                        // the GM removes one: it stays removed
        assertEquals("fields: 1 in [" + w + "]", plugin.anomalies.loadFields(dir));
        assertEquals(before + 1, plugin.zones.list.size());
        // the glow: each cell's two walls and its vault, a particle a face a second, within 24 blocks
        PlayerMock p = player(41.5, 0.5, false);
        assertEquals(3 * 3, plugin.anomalies.glow(p));
        assertEquals(0, plugin.anomalies.glow(player(100.5, 0.5, false)), "too far to see it");
        PlayerMock gm = player(0.5, 0.5, true);
        double x0 = radio.x1, z0 = radio.z1;
        assertTrue(Menus.rainCommand(gm, new String[]{"start", "3", "0"}).startsWith("The Black Rain falls"));
        assertEquals(3 * 3 * Anomalies.GLOW_SURGE, plugin.anomalies.glow(p), "brighter in the surge");
        plugin.zones.rounds(3);
        plugin.anomalies.rainTick();
        assertEquals(0, plugin.anomalies.rainPhase);
        assertEquals(x0, radio.x1, 1e-9, "the Black Rain never moves the map's own");
        assertEquals(z0, radio.z1, 1e-9);
        assertEquals(3 * 3, plugin.anomalies.glow(p), "after it, as before");
        plugin.zones.list.removeIf(z -> !z.place.isEmpty());
        plugin.zones.save();
    }

    @Test
    void inTheVeryMiddleOfThePullNothingBreaks() {
        org.mockbukkit.mockbukkit.entity.PlayerMock p = player();
        org.bukkit.Location l = p.getLocation();
        Zones.Zone z = plugin.zones.anomalyAt(l.getWorld().getName(), l.getX(), l.getY(), l.getZ(), 4, "pull");
        plugin.anomalies.physical(p, plugin.character(p), z);
        assertTrue(p.getVelocity().lengthSquared() < 1e-9, "nowhere further to go: " + p.getVelocity());
        p.teleport(l.clone().add(2, 0, 0));
        plugin.anomalies.physical(p, plugin.character(p), z);
        assertEquals(-0.25, p.getVelocity().getX(), 1e-6, "towards the middle");
        plugin.zones.remove(z);
    }
}
