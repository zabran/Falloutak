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

/** An evening's music at home and in a settlement ({@link Music}), the bribe wherever somebody is persuaded ({@link Bribe}); TODO 52, RULED 12-12, the 206th. */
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
    void anEveningInATownIsMoneyFoodABedAndAGoodWord() {
        gift(Music.KEY, 1);
        c.points[Rules.skillIndex("Rhetorics")] += 200;
        Character friend = Character.sample("friend");
        for (Character x : List.of(c, friend)) { x.survival.put(Rules.Stat.FOOD, 1.0); x.survival.put(Rules.Stat.SLEEP, 5.0); x.sleepDebt = 0; x.sleptToday = 0; }
        String telc = Music.faction("Telč");
        assertTrue(Music.town(c, List.of(c, friend), telc, null, 10, new Random(1)).text().startsWith("! only in a settlement"));
        Music.Evening e = Music.town(c, List.of(c, friend), telc, "Telč", 10, new Random(1));
        assertTrue(e.text().contains("The inn feeds the 2 of you and gives you its beds"), e.text());
        assertEquals(Math.round(Talks.wageDay("Telč") * c.skill("Rhetorics") / 50), e.money());
        assertEquals(1 + Meals.dayNeed(friend, Rules.Stat.FOOD), friend.survival.get(Rules.Stat.FOOD), 1e-6);
        assertEquals(37, friend.survival.get(Rules.Stat.SLEEP), 1e-6, "eight hours at 4");
        assertEquals(8, friend.sleptToday);
        assertTrue(Music.town(c, List.of(c), telc, "Telč", 10, new Random(1)).text().startsWith("! once an evening"));
        c.clock += 24;
        assertFalse(Music.town(c, List.of(c), telc, "Telč", 11, new Random(1)).text().startsWith("!"), "every evening");
        assertEquals("community:villages", Music.faction("Batelov"));
    }

    @Test
    void whomNobodyStopsForStillFillsAQuarterOfAHat() {
        gift(Music.KEY, 1);
        c.points[Rules.skillIndex("Rhetorics")] = -500;
        c.survival.put(Rules.Stat.FOOD, 1.0);
        Music.Evening e = Music.town(c, List.of(c), "community:villages", "Batelov", 40, new Random(1));
        assertTrue(e.text().contains("The inn wants its beds paid"), e.text());
        assertEquals(Math.round(Talks.wageDay("Batelov") * 0.25), e.money());
        assertEquals(1.0, c.survival.get(Rules.Stat.FOOD), 1e-9);
        assertEquals(0, Reputation.of("community:villages"));
    }

    @Test
    void aPointWithThemComesNowAndThenAtMostOnceAWeek() {
        gift(Music.KEY, 1);
        c.points[Rules.skillIndex("Rhetorics")] += 300;   // 95 % at most: half of it 47
        int evenings = 700, points = 0;
        long last = -100;
        Random r = new Random(7);
        for (long d = 1; d <= evenings; d++) {
            Reputation.values.clear();
            c.clock += 24;
            Music.town(c, List.of(c), "community:telc", "Telč", d, r);
            if (Reputation.of("community:telc") == 1) { assertTrue(d - last >= 7, "day " + d); last = d; points++; }
        }
        // after the week's rest about 0.95 x 0.47 an evening: one in 6 + 1 / 0.446 = 8.2 days
        assertEquals(evenings / 8.24, points, 6);
    }

    @Test
    void thatDayInThatTownHisWordCountsMore() {
        Travel.use(WorldMapTest.fixture());
        String at = null;
        for (WorldMap.Place q : Travel.map.places) if (q.kind().equals("town")) { Travel.here(q.name()); at = q.name(); break; }
        assertNotNull(at);
        gift(Music.KEY, 1);
        String f = Music.faction(at);
        int day = Diplomacy.day();
        double spy = Disguise.spycraft(c);
        int talk = Achievements.talkBonus(c, "traders");
        assertEquals(0, Music.bonus(c));
        Music.town(c, List.of(c), f, at, day, new Random(1));
        assertEquals(10, Music.bonus(c));
        assertEquals(spy + 10, Disguise.spycraft(c), 1e-9);
        assertEquals(talk + 10, Achievements.talkBonus(c, "traders"));
        c.tries.remove("music in " + at);
        assertEquals(0, Music.bonus(c), "not in another town");
        assertEquals(10, Music.with(c, f), "but with its own people");
        assertEquals(0, Music.with(c, "raiders:pond"));
        c.clock += 24;
        assertEquals(0, Music.with(c, f), "nor the day after");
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
        assertEquals(30, Bribe.held(c, Bribe.talk(m)));
        assertEquals(0, java.util.Arrays.stream(p.getInventory().getContents()).filter(x -> x != null && Items.made(Items.id(x)) == gun).count(), "it is gone");
        assertFalse(has("Slip them something"), "one at a time");
        assertEquals(0, Bribe.held(c, Bribe.talk(new Travel.Met(m.e, true))), "the next ones on the road got nothing");
        assertEquals(30, Bribe.spend(c, Bribe.talk(m)));
        assertEquals(0, Bribe.held(c, Bribe.talk(m)), "it counts once");
    }

    @Test
    void aBribeIsForWhoeverHeGaveItTo() {
        gift("bribe", 30);
        Bribe.slip(c, "treaty:community:telc");
        assertEquals(0, Bribe.held(c, "talk:1"));
        assertEquals(0, Bribe.spend(c, Bribe.WATCHER));
        assertEquals(30, Bribe.held(c, "treaty:community:telc"));
        double bare = Diplomacy.acceptance(Diplomacy.US, "community:telc", "trade", false, 0), word = Diplomacy.acceptance(Diplomacy.US, "community:telc", "trade", false, 0, 30);
        assertEquals(bare + 15, word, 1e-9, "on the reputation's scale: half a point each");
    }

    @Test
    void itCountsWithACaptiveATownsLeaderASchemeAndAWatcher() {
        gift("bribe", 30);
        Bribe.slip(c, "leader:Telč");
        c.points[Rules.skillIndex("Economy")] += 300;
        c.points[Rules.skillIndex("Rhetorics")] += (int) Math.round(Caravans.DEAL_SKILL - 20 - c.skill("Rhetorics"));
        double rh = c.skill("Rhetorics");
        assertTrue(rh < Caravans.DEAL_SKILL && rh + 30 >= Caravans.DEAL_SKILL, "his own word is not enough: " + rh);
        Caravans.deals.remove("Telč");
        assertFalse(Caravans.deal(plugin, c, "Telč").startsWith("!"));
        assertEquals(0, Bribe.held(c, "leader:Telč"), "and it is gone");
        Caravans.deals.remove("Telč");
        assertTrue(Caravans.deal(plugin, c, "Telč").startsWith("!"));
        Society.Scheme s = new Society.Scheme();
        s.agents = 1; s.slip = 30; s.schemer = "him"; s.defence = 55;
        Population pop = new Population();
        pop.schemes.add(s);
        assertEquals(Society.success(80, 1, 55), Society.roll(pop, new Random(1), n -> 50, 55).get(0).chance(), 1e-9);
        Bribe.slip(c, Bribe.WATCHER);
        Menus.disguise(p);
        assertFalse(has("Slip a watcher something"));
    }

    @Test
    void anybodyAtTheTableTheGmIsTold() {
        Menus.actions(p);
        assertFalse(has("Slip somebody something"));
        gift("bribe", 30);
        Production.Design gun = Production.design("Pistols", "9mm pistol");
        p.getInventory().addItem(Items.made(gun, 1, 100));
        Menus.actions(p);
        click("Slip somebody something");
        page().buttons().stream().filter(b -> b.label().startsWith("9mm pistol")).findFirst().ifPresent(b -> click(b.label()));
        assertEquals(0, java.util.Arrays.stream(p.getInventory().getContents()).filter(x -> x != null && Items.made(Items.id(x)) == gun).count());
        assertEquals(0, Bribe.held(c, Bribe.WATCHER), "the GM counts it, not the next page");
    }
}
