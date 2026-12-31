package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 94, the hidden quests' engine, on a MADE-UP quest (`quests-test.json`; the real ones live only in the server's private file): a
 * creature among a player's catch (never a crew's), kept or let go; its care day by day, a tamagotchi (RULED 12-02: *"make it a bit more
 * tamagochi"*); the stages by a check, by taming against its strength (RULED 12-02 (4): *"Stronger creature being harder to tame."*), by
 * care; the rest the GM's call.
 */
class QuestsTest extends MockGame {

    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.weather = "clear"; Travel.weatherSet = true; }

    @AfterEach
    void noQuests() {
        Quests.defs.clear(); Quests.foes.clear(); Quests.kept.clear(); Quests.file = null; Quests.defsFile = null;
        Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); Travel.weatherSet = false;
        Travel.searched.clear(); Travel.foraged.clear(); Travel.safe.clear();
    }

    static Path withQuests() throws Exception {
        Path dir = Files.createTempDirectory("quests");
        try (var in = QuestsTest.class.getResourceAsStream("/quests-test.json")) { Files.copy(in, dir.resolve("quests.json")); }
        Quests.load(dir);
        return dir;
    }

    /** A Random that must not be drawn from. */
    static final class NoDraw extends Random {
        @Override public double nextDouble() { throw new AssertionError("drew a number"); }
    }

    static String fish = Items.storeId("Food", 1, 1, "Raw fish");

    /** The player catches the test quest's creature (the chance forced) on his clock's day. */
    private Quests.Kept caught(PlayerMock p) {
        assertNotNull(Quests.onCatch(p, plugin.character(p), "fish", 1, WorldMapTest.fixed(0.0)));
        return Quests.of(p).get(0);
    }

    @Test
    void tamingIsHarderTheStrongerTheAnimal() {
        assertEquals(47, Rules.tameNeed(51), "a feral dog");
        assertEquals(69, Rules.tameNeed(108), "a wolf");
        assertEquals(117, Rules.tameNeed(583), "a tiger");
        assertEquals(Rules.TAME_MIN, Rules.tameNeed(5), "a weak thing: the least");
        assertEquals(Rules.TAME_MIN, Rules.tameNeed(0));
        assertTrue(Rules.tameNeed(2518) > Rules.tameNeed(1096) && Rules.tameNeed(1096) > Rules.tameNeed(583));
    }

    @Test
    void noPrivateFileNoQuestsAndNoDraw() throws Exception {
        Quests.load(Files.createTempDirectory("none"));
        assertTrue(Quests.defs.isEmpty());
        assertTrue(Quests.loadDefs().startsWith("no quests.json"));
        PlayerMock p = player();
        assertNull(Quests.onCatch(p, plugin.character(p), "fish", 50, new NoDraw()), "nothing to find: the forage's draws stay as they were");
    }

    @Test
    void thePrivateFileGivesTheQuestAndItsCreature() throws Exception {
        withQuests();
        Quests.Def d = Quests.defs.get("test");
        assertNotNull(d);
        assertEquals(4, d.stages.size());
        assertEquals("fish", d.find.catchKey);
        assertEquals(2, d.care.feeds.get("Raw fish"));
        assertEquals(List.of("Dirty water", "River water"), d.care.waters);
        assertNotNull(Quests.foes.get("test-newt"));
        assertNull(Arena.FOES.get("test-newt"), "a quest's creature stays out of the battle map's statblocks");
        assertTrue(Quests.xp(d) > 0);
        assertEquals(Rules.tameNeed(Quests.xp(d)), Quests.need(d, d.stages.get(1).ways.get(0)));
        assertEquals(30, Quests.need(d, d.stages.get(0).ways.get(0)));
    }

    @Test
    void theChanceOfOneAmongMany() {
        assertEquals(0.02, Quests.chance(0.02, 1), 1e-12);
        assertEquals(1 - Math.pow(0.98, 50), Quests.chance(0.02, 50), 1e-12);
        assertEquals(0, Quests.chance(0.02, 0));
        assertEquals(0, Quests.chance(0, 9));
    }

    @Test
    void aPlayersForageFindsItOneAtATimeAndACrewsHaulNever() throws Exception {
        withQuests();
        Travel.here("Roadside");
        Travel.map.kinds.clear();
        PlayerMock p = player();
        plugin.character(p).points[Rules.skillIndex("Survival")] += 200;
        // the haul alone (what a crew runs) never finds it
        double[] g = new double[Forage.CATCHES.size()];
        g[Forage.idx("fish")] = 1;
        Forage.Haul h = Forage.haul(plugin.character(p), g, "hunt", 2, 12, 8, "clear", 1, new Random(3), false);
        assertTrue(h.n()[Forage.idx("fish")] > 0);
        assertTrue(Quests.kept.isEmpty(), "a crew's catch: never");
        String r = "";
        for (int k = 0; k < 6 && Quests.kept.isEmpty(); k++) r = Forage.forage(plugin, p, "hunt", 8, new Random(40 + k));
        assertEquals(1, Quests.kept.size(), r);
        assertTrue(r.contains("Among them, an odd newt: no food"), r);
        Quests.Kept k = Quests.of(p).get(0);
        assertFalse(k.kept, "to keep or let go");
        for (int x = 0; x < 6; x++) Forage.forage(plugin, p, "hunt", 8, new Random(60 + x));
        assertEquals(1, Quests.kept.size(), "one at a time on the server");
    }

    @Test
    void theCareDayByDayATamagotchi() throws Exception {
        withQuests();
        PlayerMock p = player();
        Character c = plugin.character(p);
        Quests.Kept k = caught(p);
        int d0 = c.day();
        Quests.keep(k);
        assertEquals(25, k.health, 1e-9, "weak, close to dying");
        assertEquals(d0 - 1, k.fedUntil, "hungry");
        assertEquals(d0 + 2, k.cleanUntil, "its tub filled where it was caught");
        Items.give(p, fish, 3);
        assertTrue(Quests.feed(p, k, "Raw fish", d0).startsWith("Fed"));
        assertEquals(d0 + 1, k.fedUntil, "a raw fish: two days");
        Quests.feed(p, k, "Raw fish", d0);
        assertEquals(d0 + 2, k.fedUntil, "three days ahead at most");
        assertTrue(Quests.feed(p, k, "Raw fish", d0).startsWith("! it has food for 3 days"));
        assertEquals(1, Quests.countNamed(p, "Raw fish"), "the refused one stays with him");
        assertTrue(Quests.feed(p, k, "Eggs", d0).startsWith("! it does not eat"));
        c.clock += 48;   // two days on
        assertTrue(Quests.catchUp(k, c.day()).isEmpty());
        assertEquals(35, k.health, 1e-9, "two days fed and clean: +5 each");
        assertEquals(d0 + 1, k.day, "today is still his to tend");
        c.clock += 72;   // three more, nothing done
        List<String> news = Quests.catchUp(k, c.day());
        assertEquals(0, k.health, 1e-9);
        assertTrue(Quests.kept.isEmpty(), "dead: gone from the list");
        assertTrue(news.get(0).contains("died on day " + (d0 + 4)), news.toString());
    }

    @Test
    void itsWaterFromTheStreamOrFromWhatHeCarries() throws Exception {
        withQuests();
        Travel.here("Westtown");
        PlayerMock p = player();
        Quests.Kept k = caught(p);
        Quests.keep(k);
        int d = plugin.character(p).day();
        assertFalse(Quests.byWater(), "Westtown: no water near");
        assertTrue(Quests.water(p, k, d + 5, Quests.byWater()).startsWith("! its tub takes 4 l"));
        Items.give(p, Items.storeId("Water", 1, 1, "Dirty water"), 3);
        Items.give(p, Items.storeId("Water", 2, 1, "River water"), 2);
        assertTrue(Quests.water(p, k, d + 5, false).startsWith("Its water changed (4 l of your water)"));
        assertEquals(d + 7, k.cleanUntil);
        assertEquals(1, Quests.carriedWater(p, Quests.def(k)), "4 of the 5 litres");
        Travel.here("Roadside");
        assertTrue(Quests.byWater(), "by the stream");
        assertTrue(Quests.water(p, k, d + 9, true).startsWith("Its water changed (from the water here)"));
        assertEquals(1, Quests.carriedWater(p, Quests.def(k)), "free");
    }

    @Test
    void theStagesByACheckByTamingByCareThenTheGm() throws Exception {
        withQuests();
        PlayerMock p = player();
        Character c = plugin.character(p);
        Quests.Kept k = caught(p);
        Quests.keep(k);
        Quests.Def d = Quests.def(k);
        Quests.Way look = d.stages.get(0).ways.get(0), tame = d.stages.get(1).ways.get(0);
        assertEquals("an odd newt", Quests.called(k));
        assertTrue(Quests.attempt(k, tame, c).startsWith("! not this stage's"), "in order");
        int bi = Rules.skillIndex("Biology");
        c.points[bi] = 0;
        while (c.skill("Biology") >= 30) c.points[bi] -= 10;
        String no = Quests.attempt(k, look, c);
        assertTrue(no.startsWith("! it did not work (Biology") && no.contains("of 30: a roll at"), no);
        assertEquals(0, k.stage);
        assertEquals("! you tried: again in 7 days, or another of you", Quests.attempt(k, look, c));
        k.tried.clear();
        c.points[Rules.skillIndex("Biology")] += 300;
        assertEquals("A mark under its skin.", Quests.attempt(k, look, c));
        assertEquals(1, k.stage);
        assertEquals("the test newt", Quests.called(k), "named once its first stage is done");
        assertEquals("It trusts you.", Quests.attempt(k, tame, c));
        assertEquals(2, k.stage);
        // the care: 3 days fed and clean, then well (40)
        Items.give(p, fish, 9);
        for (int day = 0; day < 3; day++) {
            Quests.feed(p, k, "Raw fish", c.day());
            Quests.water(p, k, c.day(), true);
            c.clock += 24;
            Quests.catchUp(k, c.day());
        }
        assertEquals(40, k.health, 1e-9);
        assertEquals(3, k.stage, "well after its days of care");
        assertEquals(0, k.careDays);
        assertTrue(Quests.attempt(k, d.stages.get(3).ways.get(0), c).startsWith("! not a check"), "a fight: not built, the GM's call");
        assertEquals("Done.", Quests.stageDone(k, d, "the GM"));
        assertEquals(4, k.stage, "the quest's end");
    }

    @Test
    void aStageDoneLocksAndOpensTheBasesItems() throws Exception {   // RULED 12-07 (3): *"locked again (through event or quest)"*
        withQuests();
        PlayerMock p = player();
        Quests.Kept k = caught(p);
        Quests.keep(k);
        Quests.Def d = Quests.def(k);
        d.stages.get(0).locks.add("Lye");
        d.stages.get(0).opens.add("Salt");
        assertTrue(plugin.base.unlockedName("Lye"), "the control: a start recipe makes lye");
        assertFalse(plugin.base.unlockedName("Salt"), "the control: nothing makes salt");
        Quests.stageDone(k, d, "the GM");
        assertFalse(plugin.base.unlockedName("Lye"), "the stage locked it");
        assertTrue(plugin.base.unlockedName("Salt"), "and opened salt");
        d.stages.get(0).locks.clear();
        d.stages.get(0).opens.clear();
    }

    @Test
    void caredButNotWellYetWaits() throws Exception {
        withQuests();
        PlayerMock p = player();
        Character c = plugin.character(p);
        Quests.Kept k = caught(p);
        Quests.keep(k);
        k.stage = 2;
        k.health = 10;
        Items.give(p, fish, 9);
        for (int day = 0; day < 4; day++) {
            Quests.feed(p, k, "Raw fish", c.day());
            Quests.water(p, k, c.day(), true);
            c.clock += 24;
            Quests.catchUp(k, c.day());
        }
        assertEquals(30, k.health, 1e-9);
        assertEquals(2, k.stage, "4 days of care, yet not well (30 < 40)");
        assertEquals(4, k.careDays);
    }

    @Test
    void theStateIsSaved() throws Exception {
        Path dir = withQuests();
        PlayerMock p = player();
        Quests.Kept k = caught(p);
        Quests.keep(k);
        k.stage = 2;
        k.health = 61;
        Quests.save();
        Quests.kept.clear();
        Quests.load(dir);
        assertEquals(1, Quests.kept.size());
        Quests.Kept back = Quests.kept.get(0);
        assertTrue(back.kept);
        assertEquals(2, back.stage);
        assertEquals(61, back.health, 1e-9);
        assertEquals(p.getUniqueId().toString(), back.owner);
    }

    @Test
    void itsButtonsAndPage() throws Exception {
        withQuests();
        PlayerMock p = player();
        caught(p);
        Menus.actions(p);
        Ui.Page found = click("An odd newt: keep it or let it go");
        assertTrue(found.text().contains("Among them, an odd newt"), found.text());
        Ui.Page kept = click("Keep it (a tub of water)");
        assertTrue(kept.text().contains("health 25 %") && kept.text().contains("HUNGRY"), kept.text());
        assertTrue(kept.text().contains("A mark: Something about its skin is odd."), kept.text());
        assertNotNull(kept.button("Look at its skin (Biology 30)"));
        assertNull(kept.button("Feed it Raw fish (1)"), "nothing to feed it with");
        Items.give(p, fish, 1);
        Menus.actions(p);
        Ui.Page again = click("! An odd newt (health 25 %, hungry)");
        Ui.Page fed = click("Feed it Raw fish (1)");
        assertTrue(fed.text().contains("Food till day"), fed.text());
        click("Let it go");
        click("Yes, let it go");
        assertTrue(Quests.kept.isEmpty());
        assertNotNull(again);
    }

    @Test
    void theGmPage() throws Exception {
        withQuests();
        PlayerMock p = player();
        Menus.gm(p);
        Ui.Page g = click("Hidden quests (0 found)");
        assertTrue(g.text().contains("found as one in 2 of a player's fish"), g.text());
        Ui.Page given = click("Give me an odd newt");
        assertEquals(1, Quests.kept.size());
        assertNotNull(given.button("Keep it (a tub of water)"));
        click("Keep it (a tub of water)");
        Ui.Page gm = click("GM: this stage done");
        assertEquals(1, Quests.kept.get(0).stage);
        assertNotNull(gm);
    }

    /** TODO 267: a cache searched beside what shines: its rads are paid at each try, until the light is out. */
    @Test
    void aCheckBesideWhatShinesPaysItsRads() {
        Quests.Way w = new Quests.Way();
        w.kind = "check"; w.skill = "Sneak"; w.need = 70; w.hours = 2; w.rads = 120;
        assertTrue(Quests.shines(w));
        Character c = Part3Test.of("Human", 5, 5, 5, 5, 5, 5, 5);
        assertTrue(Quests.shine(c, w).startsWith("2 h beside what shines, each try: +"), Quests.shine(c, w));
        double was = c.survival.getOrDefault(Rules.Stat.RADS, 0.0);
        Core.beside(c, w.hours, w.rads);
        assertEquals(Core.dose(c, 2, 120), c.survival.get(Rules.Stat.RADS) - was, 1.0);
        w.lit = "nobody-knows";
        assertTrue(Quests.shines(w), "that quest is not over");
        w.rads = 0;
        assertEquals("", Quests.shine(c, w));
    }
}
