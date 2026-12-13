package cz.lollywood.falloutak;

import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 114 (Marek 12-13, 20th: *"Please continue with TODO 114."*): the 18 [A] picks of Always a Mortel applied by the plugin, each where
 * its rule acts.
 */
class AchievementPicksTest extends MockGame {

    @AfterEach
    void noMap() { Travel.map = null; Travel.file = null; Travel.scene.clear(); }

    private static Character spoke() {
        Character c = Character.sample("Spoke");
        c.person = "spokesman";
        Achievements.sync(c);
        return c;
    }

    @Test
    void allEighteenAreBuilt() {
        assertTrue(Achievements.BY.get("spokesman").stream().filter(f -> f.use().equals("A")).allMatch(Achievements.Fx::built));
        assertTrue(Achievements.BY.get("spokesman").stream().filter(f -> f.use().equals("A")).noneMatch(f -> f.whose().contains("until")));
    }

    @Test
    void theNumbersOnHim() {   // Poisoned at Nine, Dreamer, Shock
        Character none = Character.sample("Spoke");
        Character c = spoke();
        assertEquals(none.resistances()[2] - 10, c.resistances()[2], 1e-9, "−10 % poison resistance");
        assertEquals(none.initiative() - 3, c.initiative(), "−3 Initiative");
        assertEquals(10, c.other("pain_felt"), 1e-9, "his Pain counts 10 higher");
        Achievements.sync(c);
        assertEquals(3, c.effects.stream().filter(e -> e.slot().startsWith(Achievements.A_SLOT)).count(), "once each");
        c.person = "";
        Achievements.sync(c);
        assertTrue(c.effects.stream().noneMatch(e -> e.slot().startsWith(Achievements.A_SLOT)), "unlinked: gone");
    }

    @Test
    void geniusChildTwoPointsMoreToLevelFive() {
        Character c = spoke(), none = Character.sample("Spoke");
        c.gainXp(Rules.xpForLevel(2));
        none.gainXp(Rules.xpForLevel(2));
        assertEquals(none.unspentSkillPoints + 2, c.unspentSkillPoints);
        assertEquals(0, Achievements.levelPoints(c, 6), "to level 5 only");
    }

    @Test
    void theCritsOnHim() {   // Dragon-Blood Tattoo, Axe in the Back, Glasses
        Character c = spoke();
        Battle.State s = new Battle.State();
        StringBuilder log = new StringBuilder();
        assertEquals(0, Achievements.critOn(c, s, 3, false, log), "the first crit a plain hit");
        assertTrue(log.toString().contains("dragon-blood tattoo"));
        assertEquals(3, Achievements.critOn(c, s, 3, false, log), "the next one as it is");
        assertEquals(4, Achievements.critOn(c, s, 3, true, log), "unseen: a degree worse");
        assertEquals(6, Achievements.critOn(c, s, 6, true, log), "at most the top degree");
        double guns = c.skill("Guns");
        assertEquals("", Achievements.glasses(c, true, Rules.Part.TORSO));
        assertTrue(Achievements.glasses(c, true, Rules.Part.HEAD).contains("glasses break"));
        assertEquals(guns - 15, c.skill("Guns"), 1e-9);
        assertEquals("", Achievements.glasses(c, true, Rules.Part.HEAD), "broken once");
        PlayerMock p = player();
        plugin.production.buildings.removeIf(b -> b.kind.equals("Workbench") || b.kind.equals("Workshop"));
        p.getInventory().addItem(Items.make(Items.storeId("Stone and glass", 2, 1, "Rough glass"), 1));
        assertTrue(Achievements.newLenses(p, c).contains("Workbench"), "21st: ground at the base's Workbench, none standing");
        Production.Building wb = plugin.production.build("Workbench", 1, "W");
        assertFalse(Achievements.newLenses(p, c).startsWith("!"), "the glass from his pack");
        assertEquals(guns, c.skill("Guns"), 1e-9, "new lenses");
        Achievements.glasses(c, true, Rules.Part.HEAD);
        assertTrue(Achievements.newLenses(p, c).startsWith("!"), "no glass in the pack or the store");
        plugin.base.addUnits("Stone and glass", 2, 1, 1);
        assertTrue(Achievements.newLenses(p, c).contains("from the store"), "the base's store");
        assertEquals(0, plugin.base.count("Stone and glass", 2, 1));
        Achievements.glasses(c, true, Rules.Part.HEAD);
        plugin.base.addUnits("Stone and glass", 2, 1, 1);
        wb.condition = 0;
        assertTrue(Achievements.newLenses(p, c).startsWith("!"), "a wrecked Workbench grinds nothing");
        plugin.production.buildings.remove(wb);
    }

    @Test
    void theTalks() {   // Charismatic, The Orc Question, Twelve Villages
        Character c = spoke();
        assertEquals(10, Achievements.talkBonus(c, "raiders:pond"), "a first meeting");
        Achievements.met(c, "raiders:pond");
        assertEquals(0, Achievements.talkBonus(c, "raiders:pond"), "met already");
        Reputation.change("raiders:pond", -30, "a test", "GM");
        assertEquals(15, Achievements.talkBonus(c, "raiders:pond"), "a hostile faction: +15");
        Reputation.change("raiders:pond", 30, "a test", "GM");
        assertEquals(10, Achievements.recruitBonus(c));
        assertEquals(0, Achievements.recruitBonus(Character.sample("Nobody")));
    }

    @Test
    void theFightsAndTheBody() {   // Burning Trousers, All Too Easy, Stun Gun up the Sleeve, Students in Temptation
        Character c = spoke();
        assertEquals(11, Achievements.burning(c, 10), "fire and explosions +10 %");
        assertEquals(10, Achievements.burning(Character.sample("Nobody"), 10));
        double med = c.skill("Medicine");
        Achievements.allTooEasy(c, 2, 1);
        assertEquals(med - 5, c.skill("Medicine"), 1e-9, "more of his side dead: −5");
        Achievements.allTooEasy(c, 2, 2);
        assertEquals(med, c.skill("Medicine"), 1e-9, "even again: off");
        Achievements.allTooEasy(c, 3, 0);
        Achievements.fightOver(c);
        assertEquals(med, c.skill("Medicine"), 1e-9, "the fight over: off");
        Production.Design knife = Production.DESIGNS.values().stream().filter(d -> d.group.equals("Melee weapons") && Items.kg(Items.madeId(d)) <= 1.5).findFirst().orElseThrow();
        assertTrue(Achievements.smallWeapon(Items.make(Items.madeId(knife), 1)));
        assertFalse(Achievements.smallWeapon(new ItemStack(org.bukkit.Material.STICK)));
        assertTrue(Achievements.halfXp(c, true));
        assertFalse(Achievements.halfXp(c, false));
        PlayerMock p = player(), q = player(2.5, 0.5, false);
        plugin.character(p).person = "spokesman";
        long before = plugin.character(p).xp, qb = plugin.character(q).xp;
        plugin.roster.killAward(List.of(p, q), List.of(100L), "a test", java.util.Set.of(p.getUniqueId()));
        assertEquals((plugin.character(q).xp - qb) / 2, plugin.character(p).xp - before, 1, "half his share");
    }

    @Test
    void theRestOfTheWorld() {   // Out of Toilet Paper, Photographic Memory, Research Swap, The Market's First Hour
        Character c = spoke();
        assertEquals(3, Achievements.gut(c, "Dysentery", 3), 1e-9, "no map: not away");
        Travel.use(WorldMapTest.fixture());
        Travel.here("Roadside");
        if (Achievements.awayFromBase()) assertEquals(8, Achievements.gut(c, "Dysentery", 3), 1e-9, "away from the base: +5 %");
        assertEquals(4, Achievements.gut(c, "Influenza", 4), 1e-9, "only the gut's two");
        assertEquals(18, Achievements.readingHours(c, 36), "half the time");
        Character other = Character.sample("Other");
        Production.Worker him = new Production.Worker("pc:x:Spoke", "Spoke", c, 1, ""), mate = new Production.Worker("pc:y:Other", "Other", other, 1, "");
        assertEquals(10, Achievements.researchBonus(List.of(him, mate)), 1e-9, "a shared project");
        assertEquals(0, Achievements.researchBonus(List.of(him)), 1e-9, "alone");
        assertEquals(0, Achievements.researchBonus(List.of(mate, new Production.Worker("pc:z:Z", "Z", other, 1, ""))), 1e-9, "not his");
    }

    @Test
    void theMarketsFirstHour() {
        PlayerMock p = player();
        plugin.character(p).person = "spokesman";
        Travel.use(WorldMapTest.fixture());
        Travel.here("Roadside");
        p.getInventory().addItem(Items.make(BarterTest.LEATHER, 10));
        Travel.Met m = new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("traders"), "trade", 3), true);
        Travel.scene.add(m);
        Talks.tradeMenu(plugin, p, m);
        Barter.Screen s = (Barter.Screen) p.getOpenInventory().getTopInventory().getHolder();
        int first = plugin.barter.worth(s, BarterTest.LEATHER);
        assertTrue(plugin.barter.firstHour(s));
        plugin.character(p).marketsSold.add(Barter.market(s));
        assertTrue(plugin.barter.worth(s, BarterTest.LEATHER) < first, "his first sale here was worth more (Economy +15)");
        Talks.tradingWith = null; Talks.wares.clear();
    }
}
