package cz.lollywood.falloutak;

import com.google.gson.JsonParser;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.LivingEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 77, the bats underground (RULED 12-02: *"Yes, lets use bats underground."*; `09d` §1, the map `09b` §4): the roosts in Jihlava's
 * passages from `underground.json`; whoever walks into one by day from spring to autumn wakes the colony: a fight where they stand, the
 * colony a swarm that finds them by echo (smoke does not drive it off), bites with rabies at its % and streams past after a few rounds;
 * once a day; out at night, hibernating in winter.
 */
class BatsTest extends MockGame {

    @BeforeEach
    void season() { Travel.season = 2; }   // summer

    @AfterEach
    void clean() { Arena.current = null; Travel.season = 3; plugin.bats.roosts.clear(); plugin.bats.worlds.clear(); plugin.bats.flew.clear(); plugin.bats.told.clear(); }

    /** A roost 3 blocks north of the player at his level, the test world one of the underground's; the space round him open. */
    private Bats.Roost roostBy(PlayerMock a) {
        Location l = a.getLocation();
        for (int x = -6; x <= 6; x++) for (int z = -12; z <= 6; z++) for (int y = 0; y <= 3; y++)
            world.getBlockAt(l.getBlockX() + x, l.getBlockY() + y, l.getBlockZ() + z).setType(Material.AIR);
        Bats.Roost r = new Bats.Roost(l.getBlockX(), l.getBlockY(), l.getBlockZ() - 3, 6, 400);
        plugin.bats.roosts.add(r);
        plugin.bats.worlds.add(world.getName());
        plugin.bats.saved = Bats.fresh(plugin.bats.roosts);
        return r;
    }

    private int count(PlayerMock a, String id) {
        int n = 0;
        for (org.bukkit.inventory.ItemStack it : a.getInventory().getContents()) if (it != null && id.equals(Items.id(it))) n += it.getAmount();
        return n;
    }

    @Test
    void guanoIsScrapedAtNightOrInWinterNotUnderTheAwakeColony() {
        PlayerMock a = player();
        Character c = plugin.character(a);
        roostBy(a);
        plugin.bats.flew.put(0, -1);
        assertTrue(plugin.bats.collectGuano(a, c).contains("hangs overhead"), "a summer day: the colony is home");
        c.setTimeOfDay(22);
        double before = c.now();
        String r = plugin.bats.collectGuano(a, c);
        assertTrue(r.startsWith("An hour's scraping: 8 units of Bat guano"), r);   // 400 / 50 = 8 on the floor
        assertEquals(8, count(a, Items.storeId("Chemicals", 1, 1, "Bat guano")));
        assertEquals(1, c.now() - before, 1e-6, "an hour");
        assertTrue(plugin.bats.collectGuano(a, c).startsWith("! the floor is scraped bare"));
        Menus.actions(a);
        assertTrue(page().buttons().stream().anyMatch(b -> b.label().equals("Collect guano")), "a button in the roost");
        a.teleport(a.getLocation().clone().add(20, 0, 0));
        Menus.actions(a);
        assertFalse(page().buttons().stream().anyMatch(b -> b.label().equals("Collect guano")), "none outside it");
    }

    @Test
    void aWinterHourPicksTheSleepingBatsForTheirMeat() {
        PlayerMock a = player();
        Character c = plugin.character(a);
        roostBy(a);
        assertTrue(plugin.bats.gatherBats(a, c).contains("only in winter"));
        Travel.season = 0;
        c.points[Rules.skillIndex("Survival")] += (int) Math.round(80 - c.skill("Survival"));
        int n = Bats.gatherable(c.skill("Survival"), 400);
        String r = plugin.bats.gatherBats(a, c);
        assertTrue(r.contains(n + " torpid bats"), r);
        assertEquals(Bats.portions(n), count(a, Items.storeId("Food", 1, 1, "Raw meat")));
        assertEquals(400 - n, plugin.bats.saved.colony.get(0), "the colony is smaller for good");
        Menus.actions(a);
        assertTrue(page().buttons().stream().anyMatch(b -> b.label().equals("Gather the sleeping bats")));
    }

    @Test
    void aBlastInTheCloudFellsABatAFiveOfItsDamage() {
        PlayerMock a = player();
        Character c = plugin.character(a);
        roostBy(a);
        plugin.bats.second(a, c, false);
        Battle.State s = plugin.battle.state(a);
        UUID u = s.fight.targets.keySet().iterator().next();
        Battle.Target t = s.fight.targets.get(u);
        StringBuilder log = new StringBuilder();
        plugin.battle.explode(a, s, c, server.getEntity(u).getLocation(), (LivingEntity) server.getEntity(u), 0, log, 20, 35);
        assertTrue(t.fallen >= 20 / Battle.BLAST_PER_BAT && t.fallen <= 35 / Battle.BLAST_PER_BAT, t.fallen + ": " + log);
        assertEquals(40 - t.fallen, t.hp);
        assertFalse(t.dead || t.escaped, "a frag's burst: a few of the cloud, not the cloud");
        plugin.battle.stop(a);
    }

    @Test
    void whenItStreamsOutItsFallenStayAndTheColonyIsThatMuchSmaller() {
        PlayerMock a = player();
        Character c = plugin.character(a);
        roostBy(a);
        plugin.bats.second(a, c, false);
        Battle.Fight f = plugin.battle.state(a).fight;
        UUID u = f.targets.keySet().iterator().next();
        Battle.Target t = f.targets.get(u);
        plugin.battle.fell(t, 4, new StringBuilder());
        String heard = "";
        for (int round = 0; round < 6 && !f.over; round++) heard += theirTurn(a);
        assertTrue(t.dead, heard);
        assertTrue(heard.contains("4 dead bats lie on the floor"), heard);
        assertEquals(4 * Bats.MEAT_KG, t.meatKg, 1e-12, "a body to butcher");
        plugin.battle.stop(a);   // the fight's end runs as the last of them leaves it
        assertEquals(396, plugin.bats.saved.colony.get(0), "4 fewer in the roost");
    }

    private void enemies(Battle.Fight f) { for (int i = 0; i < 200 && f.enemyPhase && !f.over; i++) server.getScheduler().performTicks(20); }

    private String theirTurn(PlayerMock a) {
        said(a);
        plugin.battle.endTurnFor(a);
        Battle.State s = plugin.battle.state(a);
        if (s != null && s.fight != null) enemies(s.fight);
        return said(a);
    }

    @Test
    void theStatblockIsASwarmThatFindsItsWayByEcho() {
        Arena.Foe f = Arena.FOES.get("bats");
        assertNotNull(f);
        assertEquals(3.0, f.swarm(), 1e-9);
        assertTrue(f.echo(), "echo");
        assertEquals(1.0, f.rabies(), 1e-9);
        assertEquals(3, f.leaves());
        assertEquals("bites", f.attack());
        assertFalse(f.venom());
        assertEquals("BAT", f.mob());
        Battle.Target t = Arena.target(f, "Bat colony", new Random(1));
        assertTrue(t.echo && t.swarm == 3.0 && t.leaves == 3 && t.rabies == 1.0);
        assertFalse(Arena.FOES.get("swarms").echo(), "the hornets have no echo");
        assertSame(f, Arena.foe(Bats.KIND.key()), "the colony's kind is its statblock");
        assertEquals(40, f.cloud(), "12-04: a cloud of 40 bats");
        assertEquals(40, f.hp(), "its HP the bats in it");
        assertEquals(30, f.ac(), "erratic flyers: hard to hit");
        assertTrue(t.cloud);
        assertEquals(40, t.hp);
        assertEquals(40, t.hpMax);
        assertFalse(Arena.target(Arena.FOES.get("swarms"), "Hornet swarm", new Random(1)).cloud, "the hornets stay a cloud nothing hits");
    }

    @Test
    void aHitFellsOneBatAndTheCloudThinsUntilItBreaksUp() {
        Battle.Target t = Arena.target(Arena.FOES.get("bats"), "Bat colony", new Random(1));
        assertEquals(2, Battle.cloudHits(List.of(12, 0, 7)), "a burst: each bullet that did harm a bat");
        assertEquals(0, Battle.cloudHits(List.of(0)), "a hit that did no harm fells none");
        t.ap = 10;   // its turn's AP (5 + Agility 10 / 2)
        assertEquals(5, Raiders.cloudBites(t), "the whole cloud: 5 bites");
        StringBuilder log = new StringBuilder();
        plugin.battle.fell(t, 2, log);
        assertEquals(38, t.hp);
        assertEquals(2, t.fallen);
        assertEquals(2 * Bats.MEAT_KG, t.meatKg, 1e-12, "their meat on the floor");
        assertTrue(log.toString().contains("2 bats fall (38 left in the cloud)"), log.toString());
        t.hp = 8;
        assertEquals(1, Raiders.cloudBites(t), "a fifth of it left: a fifth of the bites");
        t.hp = 20;
        assertEquals(Math.max(1, Math.round(5 * 0.5)), Raiders.cloudBites(t));
        t.hp = 3;
        log.setLength(0);
        plugin.battle.fell(t, 9, log);
        assertEquals(0, t.hp, "no more fall than there are");
        assertTrue(t.dead);
        assertTrue(log.toString().contains("THE CLOUD BREAKS UP"), log.toString());
    }

    @Test
    void theGuanoBuildsUpAndAWinterHourPicksTheSleepingBats() {
        assertEquals(12 + 600 * Bats.GUANO_DAY * 10, Bats.guanoNow(12, 600, 1, 11), 1e-9);
        assertEquals(12, Bats.guanoNow(12, 600, 11, 11), 1e-9, "the same day: nothing added");
        assertEquals(30, Bats.gatherable(0, 600));
        assertEquals(30 + 40, Bats.gatherable(80, 600), "half his Survival");
        assertEquals(7, Bats.gatherable(80, 7), "at most what is left");
        assertEquals(1, Bats.portions(50), "50 bats a portion");
        assertEquals(1, Bats.portions(99));
        assertEquals(0, Bats.portions(49));
        Bats.Saved s = Bats.fresh(List.of(new Bats.Roost(0, 0, 0, 6, 600)));
        assertEquals(List.of(600), s.colony);
        assertEquals(600 * Bats.GUANO_START, s.guano.get(0), 1e-9, "the old deposit");
    }

    @Test
    void smokeDrivesTheHornetsOffButNotTheBats() {
        Battle.Target hornets = Arena.target(Arena.FOES.get("swarms"), "Hornet swarm", new Random(1));
        Battle.Target bats = Arena.target(Arena.FOES.get("bats"), "Bat colony", new Random(1));
        Battle.Target tick = Arena.target(Arena.FOES.get("ticks"), "Giant tick", new Random(1));
        assertTrue(Raiders.smokeDrives(hornets));
        assertFalse(Raiders.smokeDrives(bats), "they find their way by echo");
        assertFalse(Raiders.smokeDrives(tick), "a figure is no swarm");
        assertNull(Battle.unaimable(bats, false), "12-04: big enough to shoot");
        assertNull(Battle.unaimable(bats, true), "or to strike");
        assertTrue(Battle.unaimable(hornets, false).contains("smoke or fire"), Battle.unaimable(hornets, false));
    }

    @Test
    void theColonyIsGoneAfterItsRoundsAndOneRollCoversARoundsBites() {
        Battle.Target bats = Arena.target(Arena.FOES.get("bats"), "Bat colony", new Random(1));
        assertFalse(Raiders.gone(bats, 1));
        assertFalse(Raiders.gone(bats, 3), "three rounds");
        assertTrue(Raiders.gone(bats, 4));
        Battle.Target hornets = Arena.target(Arena.FOES.get("swarms"), "Hornet swarm", new Random(1));
        assertFalse(Raiders.gone(hornets, 99), "a swarm without leaves stays");
        assertEquals(0, Raiders.rabiesPct(1, 0), 1e-12);
        assertEquals(1, Raiders.rabiesPct(1, 1), 1e-9);
        assertEquals(100 * (1 - Math.pow(0.99, 5)), Raiders.rabiesPct(1, 5), 1e-9);
        assertTrue(Raiders.rabiesPct(1, 5) < 5, "less than the sum: one roll");
    }

    @Test
    void whatTheColonyDoesBySeasonAndTime() {
        assertEquals(Bats.State.HIBERNATING, Bats.state(0, false));
        assertEquals(Bats.State.HIBERNATING, Bats.state(0, true));
        assertEquals(Bats.State.HOME, Bats.state(1, false));
        assertEquals(Bats.State.OUT, Bats.state(1, true));
        assertEquals(Bats.State.HOME, Bats.state(2, false));
        assertEquals(Bats.State.HOME, Bats.state(3, false));
        assertNull(Bats.decide(Bats.State.HOME, null, 5), "at home and not flown: it wakes");
        assertNull(Bats.decide(Bats.State.HOME, 4, 5), "flew yesterday: it wakes again");
        assertTrue(Bats.decide(Bats.State.HOME, 5, 5).contains("flew today"));
        assertTrue(Bats.decide(Bats.State.HIBERNATING, null, 5).contains("asleep for the winter"));
        assertTrue(Bats.decide(Bats.State.OUT, null, 5).contains("out hunting"));
    }

    @Test
    void theRoostsReachIsItsCircleAtItsLevel() {
        Bats.Roost r = new Bats.Roost(100, -7, 200, 6, 300);
        assertTrue(Bats.near(r, 100.5, -7, 200.5));
        assertTrue(Bats.near(r, 106, -7, 200.5), "5.5 away");
        assertFalse(Bats.near(r, 107, -7, 200.5), "6.5 away");
        assertTrue(Bats.near(r, 100.5, -4, 200.5), "3 over: still its level");
        assertFalse(Bats.near(r, 100.5, -3, 200.5), "4 over: the level above (a cellar's levels lie 4 apart)");
    }

    @Test
    void theGeneratorsFileGivesTheRoostsAndTheWorlds() throws Exception {
        String json = "{\"version\": 1, \"worlds\": [\"jihlava2\", \"jihlava2_ruin\"], \"roosts\": [{\"x\": 310, \"y\": -7, \"z\": 420, \"r\": 6, "
                + "\"colony\": 600}, {\"x\": 350, \"y\": -8, \"z\": 470}]}";
        Set<String> w = new HashSet<>();
        List<Bats.Roost> l = Bats.parse(JsonParser.parseString(json).getAsJsonObject(), w);
        assertEquals(Set.of("jihlava2", "jihlava2_ruin"), w);
        assertEquals(List.of(new Bats.Roost(310, -7, 420, 6, 600), new Bats.Roost(350, -8, 470, 6, 300)), l);
        Path dir = Files.createTempDirectory("bats");
        assertTrue(plugin.bats.load(dir).contains("no bats"), "no file, no bats");
        Files.writeString(dir.resolve(Bats.FILE), json);
        String got = plugin.bats.load(dir);
        assertEquals("bats: 2 roosts in " + plugin.bats.worlds, got);
        assertEquals(Set.of("jihlava2", "jihlava2_ruin"), plugin.bats.worlds);
        assertEquals(2, plugin.bats.roosts.size());
        Files.writeString(dir.resolve(Bats.FILE), "{not json");
        assertTrue(plugin.bats.load(dir).contains("unreadable"));
        assertTrue(plugin.bats.roosts.isEmpty());
    }

    @Test
    void theFieldOfAFightWhereTheyStand() {
        Arena.Layout lay = Arena.here(new int[]{10, -7, 0}, List.of(new int[]{0, -6, 20}, new int[]{2, -9, 22}), 128);
        assertEquals("underground", lay.terrain());
        assertEquals(List.of(new Arena.Spot(0, -6, 20), new Arena.Spot(2, -9, 22)), lay.cover(), "each his own spot");
        assertEquals(lay.cover(), lay.open());
        assertEquals(List.of(new Arena.Spot(10, -7, 0)), lay.ring(), "they come from the roost");
        assertEquals(lay.ring(), lay.far());
        assertEquals(-9 - Arena.HERE_BELOW, lay.y0());
        assertEquals(-6 + Arena.HERE_ABOVE, lay.y1());
        assertEquals((int) Math.floor(4.0) - 64, lay.x0(), "the middle of the three");
        assertEquals((int) Math.floor(14.0) - 64, lay.z0());
    }

    @Test
    void walkingIntoTheRoostByDayWakesTheColonyWhereTheyStand() {
        PlayerMock a = player();
        Character c = plugin.character(a);
        Bats.Roost r = roostBy(a);
        Location stood = a.getLocation().clone();
        plugin.bats.second(a, c, false);
        Battle.State s = plugin.battle.state(a);
        assertNotNull(s, "a fight");
        assertNotNull(s.fight);
        assertEquals(stood.getBlockX(), a.getLocation().getBlockX(), "he stays where he stood");
        assertEquals(stood.getBlockZ(), a.getLocation().getBlockZ());
        UUID u = s.fight.targets.keySet().iterator().next();
        Battle.Target t = s.fight.targets.get(u);
        assertTrue(t.echo && t.swarm > 0, "the colony");
        assertTrue(((LivingEntity) server.getEntity(u)).isInvisible(), "a cloud, no figure");
        assertEquals(r.x() + 0.5, server.getEntity(u).getLocation().getX(), 1e-6, "it comes from the roost");
        assertTrue(s.fight.enemiesFirst, "it falls on them first");
        assertEquals(c.day(), plugin.bats.flew.get(0), "it flew today");
        plugin.battle.stop(a);
        assertEquals(stood.getBlockX(), a.getLocation().getBlockX(), "nobody is taken back after it");
    }

    @Test
    void itBitesThoseInsideAndSmokeDoesNotStopItButItStreamsPastAfterThreeRounds() {
        PlayerMock a = player();
        Character c = plugin.character(a);
        roostBy(a);
        plugin.bats.second(a, c, false);
        Battle.Fight f = plugin.battle.state(a).fight;
        UUID u = f.targets.keySet().iterator().next();
        f.targets.get(u).rabies = 100;   // every bite rabid: the roll shows
        enemies(f);
        String heard = said(a);
        assertTrue(heard.contains("Bat colony engulfs you: 5 bites"), heard);
        assertTrue(heard.contains("Bitten by bats: Rabies"), heard);
        plugin.zones.ball(server.getEntity(u).getLocation().clone().add(0, 0, 1), 2, "smoke", 1, 9, "a test's smoke");
        heard = theirTurn(a);
        assertFalse(f.targets.get(u).escaped, "smoke does not drive it off: " + heard);
        assertTrue(heard.contains("engulfs you"), heard);
        for (int round = 0; round < 4 && !f.targets.get(u).escaped; round++) heard += theirTurn(a);
        assertTrue(f.targets.get(u).escaped, heard);
        assertTrue(heard.contains("The Bat colony streams past you and out of the roost: it is gone."), heard);
        assertTrue(f.over, "nothing left to fight");
    }

    @Test
    void onceADayOutAtNightAndAsleepInWinter() {
        PlayerMock a = player();
        Character c = plugin.character(a);
        roostBy(a);
        plugin.bats.flew.put(0, c.day());
        plugin.bats.second(a, c, false);
        assertNull(plugin.battle.state(a), "flew today: no fight");
        assertTrue(said(a).contains("flew today"));
        plugin.bats.second(a, c, false);
        assertEquals("", said(a), "told once a day");
        c.dayStart += 24;
        c.setTimeOfDay(22);
        plugin.bats.second(a, c, false);
        assertNull(plugin.battle.state(a), "at night: out hunting");
        assertTrue(said(a).contains("out hunting"));
        c.dayStart += 24;
        c.setTimeOfDay(10);
        Travel.season = 0;
        plugin.bats.second(a, c, false);
        assertNull(plugin.battle.state(a), "winter: asleep");
        assertTrue(said(a).contains("asleep for the winter"));
        Travel.season = 1;
        c.dayStart += 24;
        plugin.bats.second(a, c, false);
        assertNotNull(plugin.battle.state(a), "a spring day: it wakes");
        plugin.battle.stop(a);
    }

    @Test
    void notOutsideTheUndergroundsWorldsNorForTheGmNorInAFight() {
        PlayerMock a = player();
        Character c = plugin.character(a);
        roostBy(a);
        plugin.bats.second(a, c, true);
        assertNull(plugin.battle.state(a), "already in a fight");
        a.setGameMode(org.bukkit.GameMode.CREATIVE);
        plugin.bats.second(a, c, false);
        assertNull(plugin.battle.state(a), "the GM walks through");
        a.setGameMode(org.bukkit.GameMode.SURVIVAL);
        plugin.bats.worlds.clear();
        plugin.bats.second(a, c, false);
        assertNull(plugin.battle.state(a), "another world");
        plugin.bats.worlds.add(world.getName());
        a.teleport(a.getLocation().clone().add(0, 4, 0));
        plugin.bats.second(a, c, false);
        assertNull(plugin.battle.state(a), "the level above");
        a.teleport(a.getLocation().clone().add(0, -4, 0));
        plugin.bats.second(a, c, false);
        assertNotNull(plugin.battle.state(a), "at the roost");
        plugin.battle.stop(a);
    }
}
