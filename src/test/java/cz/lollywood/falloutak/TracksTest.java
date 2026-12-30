package cz.lollywood.falloutak;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** The 231st: animals tracked on the world map by Survival ({@link Tracks}). */
class TracksTest extends MockGame {
    WorldMap m;

    @BeforeEach
    void theMap() {
        m = WorldMapTest.fixture();
        Travel.use(m);
        Travel.weather = "clear"; Travel.weatherSet = true;
    }

    @AfterEach
    void noMap() {
        Travel.map = null; Travel.file = null; Travel.scene.clear(); Travel.weatherSet = false; Travel.weather = "clear";
        Tracks.clear(); Quests.defs.clear(); Quests.kept.clear();
    }

    private static void set(Character c, String skill, double to) { c.points[Rules.skillIndex(skill)] += to - c.skill(skill); }

    static WorldMap.Kind k(WorldMap m, String s) { return m.kinds.get("creature:" + s); }

    @Test
    void whatATrailTakes() {
        WorldMap.Kind boar = k(m, "boar"), wolves = k(m, "wolves"), tigers = k(m, "tigers");
        int herd = Tracks.need(boar, 6, false, "field", "clear", 12, 0), pack = Tracks.need(wolves, 6, false, "field", "clear", 12, 0);
        assertEquals(30 - 10 - boar.loud(), herd, "a sounder of six: 30, less 5 a head over four and its noise");
        assertEquals(30 + wolves.sneak() / 3 - 10, pack, "who sneaks leaves less");
        assertEquals(30 + tigers.sneak() / 3 + 40, Tracks.need(tigers, 4, true, "field", "clear", 12, 0), "one particular animal: 40 more");
        assertEquals(Math.max(5, pack - 30), Tracks.need(wolves, 6, false, "field", "snow", 12, 0), "fresh snow");
        assertEquals(pack + 40, Tracks.need(wolves, 6, false, "town", "rain", 12, 0), "rain on asphalt");
        assertEquals(pack + 20, Tracks.need(wolves, 6, false, "field", "clear", 1, 0), "by night");
        assertEquals(pack + 20, Tracks.need(wolves, 6, false, "town", "rain", 12, 1), "a hound's nose halves what the ground hides");
        assertEquals(Tracks.need(wolves, 6, false, "field", "snow", 12, 0), Tracks.need(wolves, 6, false, "field", "snow", 12, 4), "it does not make the snow worse");
        assertEquals(5, Tracks.need(boar, 18, false, "field", "snow", 12, 0), "never under 5");
    }

    @Test
    void theTrailsRoundAPlace() {
        WorldMap.Place r = m.place("Roadside");
        List<Tracks.Sign> l = Tracks.signs(m, r.i() + 0.5, r.j() + 0.5, "clear", 12, 0, Set.of());
        Tracks.Sign t = l.stream().filter(x -> x.lair().key.equals("creature:tigers")).findFirst().orElseThrow();
        assertTrue(t.one() && t.count() == 4, "the lone lair's: one particular pack");
        assertTrue(l.stream().noneMatch(x -> x.lair().key.startsWith("robot:")), "machines are no game");
        for (int i = 1; i < l.size(); i++) assertTrue(l.get(i - 1).need() <= l.get(i).need(), "the easiest first");
        assertTrue(l.stream().allMatch(x -> x.km() <= Math.max(x.lair().reach, x.kind().range()) + Tracks.CAST_KM));
        WorldMap.Src boar = m.lairs.stream().filter(x -> x.key.equals("creature:boar")).findFirst().orElseThrow();
        for (int n = 1; n <= 4; n++) { WorldMap.Src c = boar.copy(); c.i = boar.i + n; m.lairs.add(c); }
        l = Tracks.signs(m, boar.i + 0.5, boar.j + 0.5, "clear", 12, 0, Set.of());
        assertEquals(2, l.stream().filter(x -> x.lair().key.equals("creature:boar")).count(), "a kind's nearest two");
        l = Tracks.signs(m, boar.i + 0.5, boar.j + 0.5, "clear", 12, 0, Set.of("creature:boar"));
        assertTrue(l.get(0).asked() && l.get(0).one(), "a quest's quarry: first, and told from the others of its kind");
        assertEquals(0, Tracks.signs(m, 0.5, 39.5, "clear", 12, 0, Set.of()).stream().filter(x -> x.lair().key.equals("creature:tigers")).count(), "too far");
    }

    @Test
    void theWayInWords() {
        WorldMap.Src x = m.lairs.get(0);
        assertEquals("north", Tracks.way(m, x.i + 5.5, x.j + 0.5, x), "rows run south");
        assertEquals("east", Tracks.way(m, x.i + 0.5, x.j - 4.5, x));
        assertEquals("south-west", Tracks.way(m, x.i - 4.5, x.j + 5.5, x));
    }

    /** Nobody met on the way: every roll at its top. */
    static final double NOBODY = 0.999999;

    @Test
    void lookedForFollowedAndMet() {
        Travel.here("Roadside");
        PlayerMock p = player();
        Character c = plugin.character(p);
        set(c, "Survival", 200);
        double t0 = c.now();
        String r = Tracks.look(plugin, p, WorldMapTest.fixed(NOBODY));
        assertTrue(r.contains("trails read"), r);
        assertEquals(1, c.now() - t0, 0.01, "an hour");
        Travel.menu(plugin, p);
        assertTrue(page().labels().contains("Look for tracks") && page().labels().stream().anyMatch(x -> x.startsWith("The tracks round you")), page().labels().toString());
        click("The tracks round you");
        String tiger = page().labels().stream().filter(x -> x.contains(k(m, "tigers").name())).findFirst().orElseThrow(() -> new AssertionError(page().labels().toString()));
        assertTrue(tiger.contains("4 of them") && tiger.contains("km"), "read far over its need: the number and the distance: " + tiger);
        Tracks.Sign s = Tracks.found.stream().filter(x -> x.lair().key.equals("creature:tigers")).findFirst().orElseThrow();
        long xp = c.xp;
        plugin.rnd.setSeed(1);
        Tracks.trail = new Tracks.Trail();
        Tracks.trail.key = s.lair().key; Tracks.trail.i = s.lair().i; Tracks.trail.j = s.lair().j; Tracks.trail.until = c.day() + 2; Tracks.trail.one = true;
        r = Tracks.follow(plugin, p, false, WorldMapTest.fixed(NOBODY));
        assertTrue(r.contains("The trail ends"), r);
        assertEquals(1, Travel.scene.size());
        Travel.Met met = Travel.scene.get(0);
        assertTrue(met.seen && met.e.kind().key().equals("creature:tigers") && met.e.count() == 4, "they are before the party, seen first");
        assertTrue(c.xp > xp, "a check followed to its end pays");
        assertSame(s.lair(), Tracks.lair);
        assertNull(Tracks.trail);
        assertTrue(Tracks.look(plugin, p, WorldMapTest.fixed(NOBODY)).startsWith("! an encounter waits"));
        Travel.resolved();
        assertNull(Tracks.lair, "let be: nothing is gone from the lair");
        assertEquals(4, s.lair().animals, 1e-9);
    }

    @Test
    void whoCannotReadItIsToldOnlyThatItIsThere() {
        Travel.here("Roadside");
        PlayerMock p = player();
        Character c = plugin.character(p);
        set(c, "Survival", 0);
        Tracks.look(plugin, p, WorldMapTest.fixed(NOBODY));
        Tracks.page(plugin, p);
        Tracks.Sign s = Tracks.found.stream().filter(x -> x.lair().key.equals("creature:tigers")).findFirst().orElseThrow();
        assertTrue(Tracks.skill(plugin, p) < s.need());
        assertTrue(page().labels().stream().noneMatch(x -> x.contains(s.kind().name())), "not what it is");
        assertTrue(page().text().contains(String.valueOf(s.need())), "what would read it: " + page().text());
        assertTrue(Tracks.take(plugin, p, s).startsWith("! none of you could read this trail (Survival " + s.need()));
    }

    @Test
    void theWeatherTheDaysAndAnEmptyLairStopIt() {
        Travel.here("Roadside");
        PlayerMock p = player();
        Character c = plugin.character(p);
        set(c, "Survival", 60);
        WorldMap.Src wolf = m.lairs.stream().filter(x -> x.key.equals("creature:wolves")).findFirst().orElseThrow();
        Tracks.trail = new Tracks.Trail();
        Tracks.trail.key = wolf.key; Tracks.trail.i = wolf.i; Tracks.trail.j = wolf.j; Tracks.trail.until = c.day() + 2;
        Travel.weather = "black rain";
        set(c, "Survival", 0);
        assertTrue(Tracks.follow(plugin, p, false, WorldMapTest.fixed(NOBODY)).startsWith("! you lose it"));
        assertNotNull(Tracks.trail, "it may clear up tomorrow");
        JsonObject o = new JsonObject();
        Tracks.save(o);
        Tracks.trail = null;
        Tracks.load(o, 2, 3);
        assertEquals(wolf.i + 2, Tracks.trail.i, "kept with the journey, moved with its box");
        Tracks.trail.i = wolf.i; Tracks.trail.j = wolf.j;
        Travel.weather = "clear";
        set(c, "Survival", 200);
        Tracks.trail.until = c.day() - 1;
        assertTrue(Tracks.follow(plugin, p, false, WorldMapTest.fixed(NOBODY)).contains("gone cold"));
        assertNull(Tracks.trail);
        assertTrue(Tracks.follow(plugin, p, false, WorldMapTest.fixed(NOBODY)).startsWith("! no trail"));
    }

    @Test
    void halfThePaceAndTheLairLosesWhatFalls() {
        Travel.here("Roadside");
        PlayerMock p = player();
        Character c = plugin.character(p);
        double i = Travel.pi, j = Travel.pj, t0 = c.now();
        Travel.goTo(plugin, p, "x", i, j + 8, 1, false, WorldMapTest.fixed(NOBODY));
        double plain = c.now() - t0;
        Travel.pi = i; Travel.pj = j; Travel.marched = 0; t0 = c.now();
        Travel.goTo(plugin, p, "x", i, j + 8, Tracks.PACE, false, WorldMapTest.fixed(NOBODY));
        assertEquals(2, (c.now() - t0) / plain, 0.15, "reading the ground takes twice the time");
        WorldMap.Src boar = m.lairs.stream().filter(x -> x.key.equals("creature:boar")).findFirst().orElseThrow();
        Tracks.lair = boar;
        Tracks.caught(1);
        assertEquals(17, boar.animals, 1e-9, "one caught alive is out of the lair");
        Battle.Fight f = new Battle.Fight();
        for (int n = 0; n < 4; n++) { Battle.Target t = new Battle.Target("Boar", 20, 0, 0, 0, new int[]{5, 5, 5, 5, 5, 5, 5}, 50); t.dead = n < 2; t.escaped = n == 2; t.melee = true; f.targets.put(java.util.UUID.randomUUID(), t); }
        Tracks.fight = f;
        Tracks.afterFight();
        assertEquals(15, boar.animals, 1e-9, "two fell, one ran, one still stands");
        assertNull(Tracks.lair);
    }

    @Test
    void aQuestsQuarry() {
        PlayerMock p = player();
        Quests.Def d = new Quests.Def();
        d.key = "t"; d.name = "The old tigers"; d.giver = "x";
        Quests.Way w = new Quests.Way();
        w.kind = "track"; w.foe = "creature:tigers"; w.text = "find them";
        assertTrue(Quests.resolves(w));
        assertTrue(Quests.label(d, w).contains("Look for tracks"));
        Quests.Stage s = new Quests.Stage();
        s.ways.add(w);
        s.done = "You found them.";
        Quests.Stage then = new Quests.Stage();
        then.text = "what becomes of them is yours";
        d.stages.add(s); d.stages.add(then);
        Quests.defs.put("t", d);
        Quests.take(p, plugin.character(p), d);
        assertEquals(Set.of("creature:tigers"), Quests.tracked(p));
        assertEquals("", Quests.onTrack(p, "creature:boar"));
        String said = Quests.onTrack(p, "creature:tigers");
        assertEquals("You found them.", said);
        assertEquals(Set.of(), Quests.tracked(p), "the step is done");
        w.foe = "";
        assertFalse(Quests.resolves(w), "with no quarry named it is the GM's call");
        // what a diary taught: the ways of the beast, once its stage is passed
        assertFalse(Quests.knows("creature:tigers"));
        WorldMap.Place r = m.place("Roadside");
        java.util.function.IntSupplier need = () -> Tracks.signs(m, r.i() + 0.5, r.j() + 0.5, "clear", 12, 0, Set.of()).stream().filter(x -> x.lair().key.equals("creature:tigers")).findFirst().orElseThrow().need();
        int before = need.getAsInt();
        s.knows = "creature:tigers";
        assertTrue(Quests.knows("creature:tigers") && !Quests.knows("creature:boar"));
        assertEquals(before - Tracks.ONE, need.getAsInt(), "their trail told from any other");
    }
}
