package cz.lollywood.falloutak;

import cz.lollywood.falloutak.Bivouac.Part;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** 290 (RULED 12-31, the 274th): the camp on the road: the watches, the alarms round it, and who comes in the night. */
class BivouacTest extends MockGame {

    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); Bivouac.chosen.clear(); }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); Bivouac.chosen.clear(); }

    private static Bivouac.Alarm alarm(String name) { return new Bivouac.Alarm(Data.TRAPS.get(name), 40); }

    private static Production.Design design(String name) {
        for (Production.Design d : Production.DESIGNS.values()) if (d.name.equals(name)) return d;
        throw new AssertionError(name);
    }

    private static List<WorldMap.Encounter> raiders(int n) { return List.of(new WorldMap.Encounter(Travel.map.kinds.get("raiders:pond"), "fight", n)); }

    /** Raiders come on a camp in which {@code up} are awake, with these alarms round it. */
    private String come(List<Character> cs, List<Character> up, List<Bivouac.Alarm> ring, Random rnd) {
        StringBuilder out = new StringBuilder();
        Travel.meet(raiders(3), cs, up, ring, cs.get(0), rnd, out);
        return out.toString();
    }

    @Test
    void theNightIsSharedAmongTheWatchers() {
        List<Part> all = List.of(Part.WATCH, Part.WATCH, Part.WATCH, Part.WATCH);
        List<Integer> who = new ArrayList<>();
        for (double t = 0.5; t < 8; t++) { List<Integer> up = Bivouac.awake(all, t, 8); assertEquals(1, up.size()); who.add(up.get(0)); }
        assertEquals(List.of(0, 0, 1, 1, 2, 2, 3, 3), who, "one after another, two hours each");
        assertEquals(6, Bivouac.sleeps(all, 0, 8), 1e-9);
        List<Part> mixed = List.of(Part.SLEEP, Part.WATCH, Part.UP);
        assertEquals(List.of(1, 2), Bivouac.awake(mixed, 3, 8));
        assertEquals(8, Bivouac.sleeps(mixed, 0, 8), 1e-9);
        assertEquals(0, Bivouac.sleeps(mixed, 1, 8), 1e-9, "the only one on watch has the whole night");
        assertTrue(Bivouac.awake(List.of(Part.SLEEP), 1, 8).isEmpty());
        assertEquals(9, Bivouac.tillDawn(21), 1e-9);
        assertEquals(4, Bivouac.tillDawn(2), 1e-9);
        assertEquals(24, Bivouac.tillDawn(6), 1e-9);
    }

    @Test
    void whoeverComesInWalksIntoAnAlarmByTheTrapsLaw() {
        List<Bivouac.Alarm> four = List.of(alarm("Tin-can line"), alarm("Tin-can line"), alarm("Tin-can line"), alarm("Tin-can line"));
        for (int k = 0; k < 50; k++) assertNotNull(Bivouac.rung(four, 1, 0, 0, new Random(k)), "a closed ring and eyes that see nothing");
        for (int k = 0; k < 50; k++) assertNull(Bivouac.rung(four, 5, 10, 100, new Random(k)), "eyes nothing escapes: 100 + 50 - 20");
        int one = 0, n = 4000;
        Random r = new Random(3);
        for (int k = 0; k < n; k++) if (Bivouac.rung(four.subList(0, 1), 1, 0, 0, r) != null) one++;
        assertEquals(0.25, one / (double) n, 0.03, "one line closes a quarter of the ring");
        int band = 0;
        for (int k = 0; k < n; k++) if (Bivouac.rung(four, 3, 6, 50, r) != null) band++;   // each spots it at 60 + 25 - 20 = 65
        assertEquals(1 - Math.pow(0.65, 3), band / (double) n, 0.03, "three men: one of them trips");
        assertTrue(alarm("Motion sensor").silent() && !alarm("Battery bell").silent() && !alarm("Electric wire").silent());
        assertEquals(1, Bivouac.closed(7), 1e-9);
    }

    @Test
    void aQuietNight() {
        PlayerMock a = player(), b = player(2.5, 0.5, false);
        Character ca = plugin.character(a), cb = plugin.character(b);
        for (Character c : List.of(ca, cb)) c.survival.put(Rules.Stat.SLEEP, 10.0);
        double t0 = ca.timeAbs();
        String r = Bivouac.camp(plugin, a, 8, WorldMapTest.fixed(0.999999));
        assertTrue(r.contains("nobody comes"), r);
        assertTrue(r.contains(ca.name + " slept 4 h") && r.contains(cb.name + " slept 4 h"), r);
        assertEquals(8, ca.timeAbs() - t0, 1e-6, "eight hours went by");
        assertFalse(ca.sleeping || cb.sleeping, "they are up in the morning");
        assertTrue(ca.outside && ca.survival.get(Rules.Stat.SLEEP) > 10);
        Bivouac.chosen.put(a.getUniqueId(), Part.UP);
        Bivouac.chosen.put(b.getUniqueId(), Part.SLEEP);
        double sa = ca.survival.get(Rules.Stat.SLEEP), sb = cb.survival.get(Rules.Stat.SLEEP);
        r = Bivouac.camp(plugin, a, 8, WorldMapTest.fixed(0.999999));
        assertTrue(r.contains(ca.name + " did not sleep") && r.contains(cb.name + " slept 8 h"), r);
        assertTrue(ca.survival.get(Rules.Stat.SLEEP) < sa && cb.survival.get(Rules.Stat.SLEEP) > sb);
    }

    @Test
    void theRoadGoesOnOverTheCamp() {
        PlayerMock a = player();
        Character c = plugin.character(a);
        double t0 = c.timeAbs();
        String r = Bivouac.camp(plugin, a, 8, WorldMapTest.fixed(0.0));
        assertTrue(r.contains("with nobody on watch, something comes"), r);
        assertTrue(c.timeAbs() - t0 < 8 && c.timeAbs() > t0, "in the hour it fell");
        assertFalse(c.sleeping);
        Travel.scene.clear();
        Travel.scene.add(new Travel.Met(raiders(1).get(0), true));
        assertTrue(Bivouac.camp(plugin, a, 8, WorldMapTest.fixed(0.9)).startsWith("! an encounter waits"));
    }

    @Test
    void asleepNobodySeesThem() {
        PlayerMock a = player();
        Character c = plugin.character(a);
        c.points[Rules.skillIndex("Survival")] += 300;
        come(List.of(c), List.of(c), List.of(), new Random(1));
        assertTrue(Travel.allSeen(), "awake, he sees them in time");
        come(List.of(c), List.of(), List.of(), new Random(1));
        assertTrue(Travel.ambushed() && !Travel.woken(), "asleep, nobody does: " + Travel.sceneText());
        assertTrue(Travel.sceneText().contains("They act first"));
        String r = Travel.battleMap(plugin, a, Arena.Mode.AMBUSHED);
        assertTrue(r.startsWith("AMBUSHED"), r);
        plugin.battle.stop(a);
    }

    @Test
    void theAlarmWakesThemAndTheSilentOneTellsThemAlone() {
        PlayerMock a = player();
        Character c = plugin.character(a);
        List<Bivouac.Alarm> cans = new ArrayList<>(), sensors = new ArrayList<>();
        for (int k = 0; k < 4; k++) { cans.add(new Bivouac.Alarm(Data.TRAPS.get("Tin-can line"), 400)); sensors.add(new Bivouac.Alarm(Data.TRAPS.get("Motion sensor"), 400)); }
        String said = come(List.of(c), List.of(), sensors, new Random(1));
        assertTrue(said.contains("Your motion sensor tells you, and only you"), said);
        assertTrue(Travel.allSeen() && !Travel.ambushed(), "seen in time: they may be gone round, talked to or ambushed");
        said = come(List.of(c), List.of(), cans, new Random(1));
        assertTrue(said.contains("The tin-can line goes off"), said);
        assertTrue(Travel.ambushed() && Travel.woken());
        assertTrue(Travel.sceneText().contains("You are awake"));
        Travel.menu(plugin, a);
        page();
        String r = Travel.battleMap(plugin, a, Arena.Mode.AMBUSHED);
        assertTrue(r.contains("you were woken in time") && r.contains("whoever is quicker goes first"), r);
        assertTrue(Arena.current.awake);
        plugin.battle.stop(a);
    }

    @Test
    void thePage() {
        PlayerMock a = player(), b = player(2.5, 0.5, false);
        a.getInventory().addItem(Items.made(design("Tin-can line"), 2, 100));
        b.getInventory().addItem(Items.made(design("Battery bell"), 1, 100));
        Travel.menu(plugin, a);
        click("Camp here");
        String text = page().text();
        assertTrue(text.contains("Tin-can line x 2") && text.contains("Battery bell"), text);
        assertTrue(text.contains("75 % of the ring"), text);
        assertTrue(text.contains("takes a watch: 4 h awake") || text.contains("takes a watch"), text);
        String me = plugin.character(a).name;
        click(me + ": takes a watch");
        assertEquals(Part.SLEEP, Bivouac.chosen.get(a.getUniqueId()));
        click(me + ": sleeps through");
        assertEquals(Part.UP, Bivouac.chosen.get(a.getUniqueId()));
        click("Camp 8 h");
        assertTrue(said(a).contains("You camp"));
        assertEquals(2, Items.carried(a).entrySet().stream().filter(e -> { Production.Design d = Items.made(e.getKey()); return d != null && d.name.equals("Tin-can line"); }).mapToInt(java.util.Map.Entry::getValue).sum(), "the lines are taken up again");
    }
}
