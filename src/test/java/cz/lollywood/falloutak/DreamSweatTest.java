package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 77, the dream frog's sweat (RULED 12-04 (2), Marek: *""frog's sweat" - I think R1 is fine"* · *"Also, production should not be
 * high. The frogs should be also hard to get."*): Dream in Chems IV R1, a dose a frog a week, its darts make a figure flee.
 */
class DreamSweatTest extends MockGame {

    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); }

    @Test
    void dreamIsAChemsIvR1WithItsDarts() {
        assertArrayEquals(new String[]{"Chems", "4", "1", "Dream"}, Items.ttrOf(Dream.DOSE), "RULED 12-04 (2): R1 beside the Fallout chems");
        assertArrayEquals(new String[]{"Chems", "4", "1", "Buffout"}, Items.ttrOf("chem:Buffout"), "the row it shares");
        Data.Chem ch = Data.CHEMS.get(Dream.CHEM);
        assertNotNull(ch);
        assertEquals(0, ch.chance(), 1e-9, "no addiction [mine]");
        assertTrue(Menus.chemText(ch).startsWith(Dream.TEXT), Menus.chemText(ch));
        Production.Design d = Production.DESIGNS.values().stream().filter(x -> x.name.equals(Dream.DART)).findFirst().orElseThrow();
        assertEquals(4, d.tier);
        assertEquals(3, d.makes, "one dose loads three darts");
        assertEquals(1, d.parts.stream().filter(p -> p.type.equals("Chems")).mapToInt(p -> p.count).sum(),
                "one dose, where the knockout darts take three");
    }

    @Test
    void aDoseSwallowedIsTheDreamWhateverHeWears() {
        Character c = plugin.character(player());
        double s0 = c.skill("Survival");
        c.wearing.add("Small gas mask");
        c.maskFilters.add("gas");
        assertFalse(Dream.breathe(c), "the mask keeps the fumes out");
        String r = c.dose(Data.CHEMS.get(Dream.CHEM), new Random(1));
        assertTrue(Dream.dreaming(c), "swallowed, no mask keeps it out: " + r);
        assertTrue(r.contains("the Dream for 1 h"), r);
        assertEquals(s0 + Dream.FEAR, c.skill("Survival"), 1e-9);
        assertFalse(c.addictions.contains(Dream.CHEM));
        Hud.pass(c, 61);
        assertFalse(Dream.dreaming(c), "an hour");
    }

    @Test
    void aFrogSweatsADoseAWeekAndHoldsOne() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        assertTrue(Dream.actions(plugin, p).isEmpty(), "no frog, no button");
        assertTrue(Dream.takeSweat(plugin, p).startsWith("!"));
        Items.give(p, Dream.FROG, 2);
        plugin.dream.second(p, c, Items.carried(p));   // the count starts
        assertEquals(1, Dream.actions(plugin, p).size(), "its button in the Actions menu");
        c.clock += Dream.SWEAT_HOURS / 4;
        String r = Dream.takeSweat(plugin, p);
        assertTrue(r.startsWith("! not a dose yet") && r.contains("42 h more"), "2 frogs a quarter week: half a dose: " + r);
        c.clock += Dream.SWEAT_HOURS / 4;
        r = Dream.takeSweat(plugin, p);
        assertEquals(1, Items.carried(p).getOrDefault(Dream.DOSE, 0), "two frogs half a week: one dose: " + r);
        assertEquals(0, c.frogSweat, 1e-9);
        c.clock += 10 * Dream.SWEAT_HOURS;
        assertEquals(2, Dream.ready(c, 2), "ten weeks: still one a frog, the skin holds no more");
        assertEquals("Your dream frog hops off.", Dream.letGo(plugin, p));
        assertEquals(1, Dream.ready(c, Items.carried(p).getOrDefault(Dream.FROG, 0)), "its sweat went with it");
        Dream.takeSweat(plugin, p);
        assertEquals(2, Items.carried(p).getOrDefault(Dream.DOSE, 0));
        Dream.letGo(plugin, p);
        c.clock += Dream.SWEAT_HOURS;
        plugin.dream.second(p, c, Items.carried(p));
        assertEquals(0, c.frogSweat, 1e-9, "no frog, no sweat");
    }

    @Test
    void oneFrogAMeeting() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        int k = Rules.skillIndex("Survival");
        while (Math.round(c.skill("Survival")) < Dream.CATCH_NEED) c.points[k]++;
        c.holdingBreath = true;
        Travel.Met m = new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get(Dream.KIND), "sight", 4), true);
        Travel.scene.add(m);
        String r = Dream.katch(plugin, p, m);
        assertEquals(1, Items.carried(p).get(Dream.FROG), r);
        assertFalse(Travel.scene.contains(m), "caught one, the other three slip into the water: " + r);
    }

    @Test
    void aDreamDartMakesItFlee() {
        Battle.Target man = new Battle.Target("raider");
        StringBuilder log = new StringBuilder();
        assertFalse(Dream.dart(man, "Darts|Knockout darts", log), "another load");
        assertFalse(man.flees);
        assertTrue(Dream.dart(man, "Darts|" + Dream.DART, log));
        assertTrue(man.flees && log.toString().contains("RUNS"), log.toString());
        Battle.Target bot = Arena.target(Arena.FOES.get("humanoid-light"), "android", new Random(3));
        assertFalse(Dream.dart(bot, "Darts|" + Dream.DART, log), "a machine has no flesh for it");
        assertFalse(bot.flees);
        Battle.Target dead = new Battle.Target("raider");
        dead.dead = true;
        assertFalse(Dream.dart(dead, "Darts|" + Dream.DART, log));
    }
}
