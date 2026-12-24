package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** An evening's music at home and in a settlement ({@link Music}), the bribe in a talk on the road ({@link Talks}); TODO 52, RULED 12-12. */
class MusicTest extends MockGame {
    private PlayerMock p;
    private Character c;

    @BeforeEach
    void him() { p = player(); c = plugin.character(p); c.created = true; plugin.roster.pop.groups.clear(); Reputation.values.clear(); }

    @AfterEach
    void none() { plugin.roster.pop.groups.clear(); Reputation.values.clear(); Travel.scene.clear(); Talks.dice = null; Travel.map = null; Travel.file = null; }

    private boolean has(String label) { return page().buttons().stream().anyMatch(b -> b.label().equals(label)); }

    private void gift(String key, double v) { c.effects.add(new Character.Effect("CoS: a test", "cos", "cos:" + key, true, new int[7], new LinkedHashMap<>(Map.of(key, v)), 0, null, 100)); }

    @Test
    void anEveningAtHomeLiftsHisGroupForADay() {
        Population.Group g = new Population.Group();
        g.name = "Ours";
        plugin.roster.pop.groups.add(g);
        c.group = "Ours";
        assertTrue(Music.home(plugin, c, 3).startsWith("! you play nothing"));
        gift(Music.KEY, 1);
        double was = Society.sum(g.moodLines, Abroad.now());
        assertFalse(Music.home(plugin, c, 3).startsWith("!"));
        assertEquals(was + 5, Society.sum(g.moodLines, Abroad.now()), 1e-9);
        assertTrue(Music.home(plugin, c, 3).startsWith("! once"));
        Music.home(plugin, c, 4);
        assertEquals(was + 5, Society.sum(g.moodLines, Abroad.now()), 1e-9, "it does not pile up");
    }

    @Test
    void buskingFeedsThePartyOnceAWeek() {
        gift(Music.KEY, 1);
        c.points[Rules.skillIndex("Rhetorics")] += 200;
        Character friend = Character.sample("friend");
        for (Character x : List.of(c, friend)) x.survival.put(Rules.Stat.FOOD, 1.0);
        assertTrue(Music.town(c, List.of(c, friend), Music.faction("Telč"), null, 10, new Random(1)).startsWith("! only in a settlement"));
        String r = Music.town(c, List.of(c, friend), Music.faction("Telč"), "Telč", 10, new Random(1));
        assertTrue(r.contains("a day's food for the 2 of you"), r);
        assertEquals(1 + Meals.dayNeed(friend, Rules.Stat.FOOD), friend.survival.get(Rules.Stat.FOOD), 1e-6);
        assertEquals(1, Reputation.of("community:telc"));
        assertTrue(Music.town(c, List.of(c), Music.faction("Telč"), "Telč", 16, new Random(1)).startsWith("! once a week"));
        assertFalse(Music.town(c, List.of(c), Music.faction("Telč"), "Telč", 17, new Random(1)).startsWith("!"));
        assertEquals("community:villages", Music.faction("Batelov"));
        c.points[Rules.skillIndex("Rhetorics")] = -500;
        c.musicTown = -1;
        double food = c.survival.get(Rules.Stat.FOOD);
        assertTrue(Music.town(c, List.of(c), "community:villages", "Batelov", 40, new Random(1)).contains("nobody stops"));
        assertEquals(food, c.survival.get(Rules.Stat.FOOD), 1e-9);
    }

    @Test
    void whatHeSlipsThemCountsTowardTheNextWord() {
        Travel.use(WorldMapTest.fixture());
        Travel.here("Roadside");
        Travel.Met m = new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("raiders:pond"), "toll", 2), true);
        Travel.scene.add(m);
        Production.Design gun = Production.design("Pistols", "9mm pistol");
        p.getInventory().addItem(Items.made(gun, 1, 100));
        Talks.talkMenu(plugin, p, m);
        assertFalse(has("Slip them something"), "he has no such way with them");
        gift("bribe", 30);
        Talks.talkMenu(plugin, p, m);
        click("Slip them something");
        page().buttons().stream().filter(b -> b.label().startsWith("9mm pistol")).findFirst().ifPresent(b -> click(b.label()));
        assertEquals(30, m.bribe);
        assertEquals(0, java.util.Arrays.stream(p.getInventory().getContents()).filter(x -> x != null && Items.made(Items.id(x)) == gun).count(), "it is gone");
        assertFalse(has("Slip them something"), "once a talk");
    }
}
