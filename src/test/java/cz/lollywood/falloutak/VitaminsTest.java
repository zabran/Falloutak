package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** TODO 2: the shelter's vitamin C, its rationing and the knowledge test ({@link Vitamins}; Lore `12-PROLOGUE` §3b, `04b` §5). */
class VitaminsTest extends MockGame {
    final List<PlayerMock> all = new ArrayList<>();
    final List<String> news = new ArrayList<>();
    Population pop;

    @BeforeEach
    void setUp() { clear(); plugin.rnd.setSeed(3); pop = plugin.roster.pop; }

    @AfterEach
    void clear() {
        Production p = plugin.production;
        p.prologue = false;
        p.buildings.clear();
        p.spaces.clear();
        p.shelterStocked = false;
        p.vit = new Vitamins.State();
        p.save();
        plugin.base.pools.clear();
        Population q = plugin.roster.pop;
        q.groups.clear(); q.people.clear(); q.laws.clear(); q.offices.clear(); q.plots.clear(); q.schemes.clear();
        q.leader = "";
        q.government = "appointed";
        q.worldHours = 0;
        plugin.roster.save();
        ShelterYear.st = new ShelterYear.State();
        ShelterYear.save();
        ShelterAi.reset();
        ShelterAi.save();
        ShelterPeople.reset();
        ShelterPeople.save();
        all.clear();
        news.clear();
    }

    private Vitamins.State vit() { return plugin.production.vit; }

    private void skill(Character c, String s, double to) { for (int i = 0; i < 3; i++) c.points[Rules.skillIndex(s)] += to - c.skill(s); }

    private void dayD(int players) {
        assertTrue(Prologue.start(plugin, true).startsWith("The prologue starts"));
        for (int i = 1; i <= players; i++) {
            PlayerMock p = player(0.5, 0.5, false);
            Character c = plugin.character(p);
            c.name = "Hero" + i;
            c.created = true;
            c.group = "";
            assertEquals("", ShelterPeople.found(plugin, c, "G" + i, "Human", List.of("Guns", "Crafting", "Survival"), "food"));
            all.add(p);
        }
    }

    /** As the GM passes a day: the society, the rooms, the meals, the news. */
    private void live(int n) {
        for (int i = 0; i < n; i++) {
            double was = pop.worldHours;
            pop.worldHours += 24;
            news.addAll(plugin.societyDays(was));
            plugin.production.mealFactor = 1;
            plugin.production.advance(24, was, plugin.base, plugin.workforce(), pop.total(), 0);
            news.addAll(Vitamins.news(plugin));
        }
    }

    /** Lives on until it is so; the day. */
    private long until(java.util.function.BooleanSupplier is, int most) { for (int i = 0; i < most && !is.getAsBoolean(); i++) live(1); assertTrue(is.getAsBoolean(), "within " + most + " days"); return Prologue.day(plugin); }

    private boolean heard(String s) { return news.stream().anyMatch(x -> x.startsWith("* ") && x.contains(s)); }

    @Test
    void everybodyBringsHisShareAndABottleHoldsNinety() {
        dayD(6);
        assertEquals(6 * 450, plugin.base.count("Food", 3, 1), "45 portions of potatoes a person");
        assertEquals(6 * 6, plugin.base.count("Medicine", 3, 1), "55 tablets a person, in bottles of 90");
        assertEquals(3240, vit().tablets(plugin.base));
        assertEquals(992995, plugin.base.count("Food", 3, 4), "the dry food is the shelter's");
        plugin.base.addUnits("Medicine", 3, 1, 50);   // a pharmacy's haul in the same row
        assertEquals(3240, vit().tablets(plugin.base), "is no vitamin C");
        assertEquals(100, vit().give(plugin.base, 100));
        assertEquals(84, plugin.base.count("Medicine", 3, 1), "two bottles opened");
        assertEquals(3140, vit().tablets(plugin.base));
        assertEquals(3140, vit().give(plugin.base, 9999));
        assertEquals(50, plugin.base.count("Medicine", 3, 1), "the haul's stays");
        clear();
        Prologue.start(plugin);   // the GM's own way: what the 116 bunks were counted for
        assertEquals(5220, plugin.base.count("Food", 3, 1));
        assertEquals(71, plugin.base.count("Medicine", 3, 1));
        assertEquals(71, vit().bottles);
    }

    /** Nobody rations and nobody knows: they sicken together, an old woman remembers, nobody dies of it. */
    @Test
    void eatenAsItComesItIsGoneInTwoMonthsAndThePeopleHelpThemselvesLate() {
        dayD(6);
        long potatoes = until(() -> heard("The last of the potatoes"), 30);
        assertTrue(potatoes >= 14 && potatoes <= 18, "day " + potatoes);
        assertEquals(0, vit().days, 1e-9);
        assertEquals("the fresh food is gone: count what is left (The food store)", Vitamins.next(plugin));
        long tablets = until(() -> heard("The last vitamin C tablet"), 80);
        assertTrue(tablets >= 50 && tablets <= 75, "day " + tablets);   // the coach puts a quarter aside
        long minor = until(() -> heard("Minor Scurvy"), 40);
        assertTrue(minor - tablets >= 28 && minor - tablets <= 31, "thirty days later: " + minor);
        assertEquals(0.95, Vitamins.work(plugin.production), 1e-9);
        assertEquals("the people have scurvy: The food store", Vitamins.next(plugin));
        live(1);
        assertTrue(pop.group("G1").moodLines.stream().anyMatch(l -> l.key.equals("scurvy") && l.value == -3));
        until(() -> heard("Advanced Scurvy"), 40);
        assertEquals(0.8, Vitamins.work(plugin.production), 1e-9);
        double was = Society.sum(pop.group("G1").loyaltyLines, pop.worldHours);
        long folk = until(() -> heard("An old woman remembers"), 30);
        assertTrue(folk <= 160, "day " + folk);
        assertTrue(vit().sprouts && vit().folk);
        assertTrue(pop.group("G1").loyaltyLines.stream().anyMatch(l -> l.key.equals("scurvy") && l.value == -10), "the leader's name: " + was);
        until(() -> heard("The scurvy is over"), 30);
        assertEquals(1, Vitamins.work(plugin.production), 1e-9);
        assertEquals(1, news.stream().filter(x -> x.contains("An old woman")).count(), "told once");
        live(3);
        assertTrue(pop.group("G1").moodLines.stream().noneMatch(l -> l.key.equals("scurvy")), "forgotten");
        assertEquals(60, pop.groups.stream().mapToInt(g -> pop.members(g.name)).sum());
    }

    /** RULED: *"give them at least a year"*; one every 4th day is enough. */
    @Test
    void everyFourthDayItLastsTheYear() {
        dayD(6);
        ShelterPeople.power(plugin, "Hero1", "a test");
        vit().every = 4;
        int says = Vitamins.lasts(2700, 3240, 61, 4);
        assertTrue(says >= 320 && says <= 400, "the page's count: " + says);
        assertTrue(Vitamins.lasts(2700, 3240, 61, 0) < 75 && Vitamins.lasts(2700, 3240, 61, 2) > 150);
        live(4);
        assertTrue(plugin.base.count("Food", 3, 1) >= 2700 - 2 * 60 - 61, "a portion each, once in four days: " + plugin.base.count("Food", 3, 1));
        for (int i = 0; i < 36; i++) { live(10); assertTrue(vit().days < 30, "day " + Prologue.day(plugin) + ": " + vit().days); }
        assertTrue(news.stream().noneMatch(x -> x.contains("Scurvy")), "no scurvy in the first year");
        assertFalse(vit().folk);
    }

    @Test
    void theSproutsCureItAndWhoKnewItIsRemembered() {
        dayD(5);
        vit().days = 62;
        Vitamins.sprout(plugin, "Hero2");
        for (Population.Group g : pop.groups) assertEquals(ShelterPeople.DEED, Society.sum(g.players, pop.worldHours), 1e-9, "before a player leads: a deed");
        live(1);
        assertEquals(59, vit().days, 1e-9, "three days a day");
        live(20);
        assertEquals(0, vit().days, 1e-9);
        ShelterPeople.power(plugin, "Hero1", "a test");
        Vitamins.sprout(plugin, "");
        assertTrue(pop.group("G1").loyaltyLines.stream().anyMatch(l -> l.key.equals("scurvy") && l.value == Vitamins.THANKS), "a leader's own");
    }

    /** The characters eat from the same kitchen: their share of the fresh, a tablet, the sprouts; or their own bottle. */
    @Test
    void aCharacterEatsWhatTheKitchenGivesOut() {
        dayD(3);
        Production pr = plugin.production;
        Character c = plugin.character(all.get(0));
        vit().every = 4;
        pr.vitKeep = true;
        pr.vitDue = false;
        int fresh = plugin.base.count("Food", 3, 1);
        Meals.baseDay(c, pr, plugin.base, ConditionsTest.always(0.99));
        assertEquals(1, c.scurvy, 1e-9);
        assertEquals(fresh, plugin.base.count("Food", 3, 1), "the potatoes are kept");
        pr.vitDue = true;
        Meals.baseDay(c, pr, plugin.base, ConditionsTest.always(0.99));
        assertEquals(0, c.scurvy, 1e-9);
        assertEquals(fresh - 1, plugin.base.count("Food", 3, 1), "one is his");
        plugin.base.takeUnits("Food", 3, 1, fresh - 1);
        c.scurvy = 20;
        int tablets = vit().tablets(plugin.base);
        Meals.baseDay(c, pr, plugin.base, ConditionsTest.always(0.99));
        assertEquals(17, c.scurvy, 1e-9);
        assertEquals(tablets - 1, vit().tablets(plugin.base), "no potatoes: a tablet");
        pr.vitDue = false;
        vit().sprouts = true;
        Meals.baseDay(c, pr, plugin.base, ConditionsTest.always(0.99));
        assertEquals(14, c.scurvy, 1e-9, "sprouts every day");
        pr.prologue = false;
        vit().sprouts = false;
        Meals.baseDay(c, pr, plugin.base, ConditionsTest.always(0.99));
        assertEquals(11, c.scurvy, 1e-9, "the door is open: it passes");
    }

    @Test
    void aCheckBelowItsNeedIsAChanceOnceAWeek() {
        dayD(1);
        assertEquals("", Vitamins.check(plugin, "a", 40, Vitamins.COUNT, 1));
        assertEquals("", Vitamins.check(plugin, "a", 50, Vitamins.SPROUT, 1), "a sure one costs nothing");
        assertEquals("You find nothing. Somebody else may.", Vitamins.check(plugin, "a", 0, Vitamins.SPROUT, 1));
        assertTrue(Vitamins.check(plugin, "a", 0, Vitamins.SPROUT, 5).startsWith("! you have thought about it: again in 3 days"));
        assertFalse(Vitamins.check(plugin, "a", 0, Vitamins.SPROUT, 8).startsWith("!"));
        assertFalse(Vitamins.check(plugin, "b", 0, Vitamins.SPROUT, 5).startsWith("!"), "another player may");
    }

    /** As the players click it: counted by one, planned by those who lead, the beans once the fresh food is gone. */
    @Test
    void countedPlannedAndSproutedByClicks() {
        dayD(3);
        PlayerMock p = all.get(0);
        skill(plugin.character(p), "Survival", 60);
        Prologue.menu(plugin, p);
        click("The food store");
        assertTrue(page().text().contains("Fresh and kept: 1350. Vitamin C tablets: 1620."), page().text());
        assertNull(page().button("Give it out every 4th day"));
        click("Count it: what is missing here?");
        assertTrue(vit().counted);
        assertTrue(page().text().contains("Vitamin C is given out as it comes") && page().text().contains("The people take no orders from you"), page().text());
        assertNull(page().button("Give it out every 4th day"), "nobody obeys yet");
        assertNull(page().button("Where could more of it come from?"), "there are potatoes: nobody thinks of it");
        ShelterPeople.power(plugin, "Hero2", "a test");
        assertEquals("the vitamin C needs a plan (The food store)", Vitamins.next(plugin));
        Vitamins.page(plugin, p);
        click("Give it out every 4th day");
        assertEquals(4, vit().every);
        assertEquals("", Vitamins.next(plugin));
        plugin.base.takeUnits("Food", 3, 1, 1350);
        Vitamins.page(plugin, p);
        click("Where could more of it come from?");
        assertTrue(vit().sprouts);
        assertTrue(page().text().contains("The beans sprout"), page().text());
        assertNull(page().button("I know what to do"));
        Vitamins.State was = vit();
        Production q = Store.GSON.fromJson(Store.GSON.toJson(plugin.production), Production.class);
        assertTrue(q.vit.sprouts && q.vit.counted && q.vit.every == 4 && q.vit.bottles == was.bottles, "saved");
    }

    /** Rice is no potato: the kitchen cannot turn the dry stores into food with vitamin C. */
    @Test
    void sauerkrautIsNotMadeOfRice() {
        dayD(1);
        Production pr = plugin.production;
        Production.Building kitchen = pr.buildings.stream().filter(b -> b.kind.equals("Kitchen")).findFirst().orElseThrow();
        for (String id : List.of("sauerkraut", "cook-a-hot-meal", "kiln-dry-roots")) {
            String r = pr.start(kitchen, Production.RECIPES.get(id), 1, 4, plugin.workforce());
            assertTrue(r.startsWith("!") && r.contains("the sealed stores are rice"), id + ": " + r);
        }
        String r = pr.start(kitchen, Production.RECIPES.get("sauerkraut"), 1, 1, plugin.workforce());
        assertFalse(r.contains("the sealed stores"), r);
        assertNull(Vitamins.refusal(Production.RECIPES.get("dry-jerky"), 2), "a better row stands in as ever");
    }

    /** The GM starts it again: nothing counted, nobody ill, the bottles that are there. */
    @Test
    void anotherStartForgetsWhatWasKnown() {
        dayD(1);
        vit().sprouts = vit().counted = true;
        vit().days = 40;
        Prologue.stop(plugin);
        assertTrue(Prologue.start(plugin, true).startsWith("The prologue starts"));
        assertFalse(vit().sprouts || vit().counted);
        assertEquals(0, vit().days, 1e-9);
        assertEquals(6, vit().bottles);
    }

    @Test
    void theGmPassesTheTestForWhatAPlayerKnew() {
        dayD(1);
        PlayerMock gm = player();
        Prologue.gmMenu(plugin, gm);
        assertTrue(page().text().contains("Vitamin C: as it comes"), page().text());
        click("They know to sprout the beans");
        assertTrue(vit().sprouts);
        assertNull(page().button("They know to sprout the beans"));
    }
}
