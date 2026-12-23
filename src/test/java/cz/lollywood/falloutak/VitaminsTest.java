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
            assertEquals("", ShelterPeople.found(plugin, c, "G" + i, "Human", List.of("Guns", "Crafting", "Survival"), 0, 0));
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
            plugin.production.dayHook = b -> { for (PlayerMock p : all) Meals.baseDay(plugin.character(p), plugin.production, b, ConditionsTest.always(0.99)); };
            plugin.production.advance(24, was, plugin.base, plugin.workforce(), pop.total(), 0);
            plugin.production.dayHook = null;
            news.addAll(Vitamins.news(plugin));
        }
    }

    /** Lives on until it is so; the day. */
    private long until(java.util.function.BooleanSupplier is, int most) { for (int i = 0; i < most && !is.getAsBoolean(); i++) live(1); assertTrue(is.getAsBoolean(), "within " + most + " days"); return Prologue.day(plugin); }

    private boolean heard(String s) { return news.stream().anyMatch(x -> x.startsWith("* ") && x.contains(s)); }

    @Test
    void everybodyBringsHisShareIntoTheKitchensBox() {
        dayD(6);
        assertEquals(6 * 450, plugin.base.count("Food", 3, 1), "45 portions of potatoes a person");
        assertEquals(6 * 630, vit().tablets, "55 tablets a person, in whole bottles of 90");
        assertEquals(0, plugin.base.count("Medicine", 3, 1), "no medicine: nobody treats a fever with them");
        assertEquals(992995, plugin.base.count("Food", 3, 4), "the dry food is the shelter's");
        assertEquals(100, vit().give(100));
        assertEquals(3680, vit().give(9999));
        vit().tablets = 200;
        Prologue.stop(plugin);
        assertEquals(2, plugin.base.count("Medicine", 3, 1), "the door is open: the whole bottles left are the store's");
        clear();
        Prologue.start(plugin);   // the GM's own way: what the 116 bunks were counted for
        assertEquals(5220, plugin.base.count("Food", 3, 1));
        assertEquals(71 * 90, vit().tablets);
        assertEquals(0, plugin.base.count("Medicine", 3, 1));
        clear();
        plugin.production.shelter();
        plugin.production.stockShelter(plugin.base);   // stocked by the GM's button before it
        assertEquals(71, plugin.base.count("Medicine", 3, 1));
        Prologue.start(plugin, true);
        assertEquals(71 * 90, vit().tablets);
    }

    /** The 196th: *"the pills+potatoes should last at least a year"*; the 197th: *"lets only make this happen optimally once players win"*. */
    @Test
    void theVitaminCLastsTheYearOnceThePlayersLeadInTimeAndTheCoachWastesAQuarter() {
        for (int players : new int[]{1, 6}) for (int won : new int[]{57, 999}) {
            clear();
            dayD(players);
            Character c = plugin.character(all.get(0));
            live(4);
            assertEquals(ShelterPeople.COACH, pop.leader);
            assertEquals(3, vit().every, "nobody counts it");
            if (won < 366) {
                live(won - 5);
                int left = Vitamins.lasts(plugin, 3);
                List<String> l = ShelterPeople.power(plugin, "Hero1", "a test");
                assertTrue(l.stream().anyMatch(x -> x.contains("every 4th day is enough")), l.toString());
                assertEquals(4, vit().every);
                assertEquals(left * 4 / 3.0, Vitamins.lasts(plugin, 4), 2);
            }
            long potatoes = until(() -> heard("The last of the potatoes"), 200);
            assertTrue(won < 366 ? potatoes >= 125 && potatoes <= 165 : potatoes >= 105 && potatoes <= 135, players + "/" + won + ": the potatoes till day " + potatoes);
            if (won < 366) {
                until(() -> Prologue.day(plugin) >= 366, 366);
                assertTrue(vit().days < 30 && c.scurvy < 30, players + ": " + vit().days + ", " + c.scurvy);
                assertTrue(news.stream().noneMatch(x -> x.contains("Scurvy")), "no scurvy in the first year");
            } else {
                long end = until(() -> heard("The last vitamin C tablet"), 250), ill = until(() -> heard("Minor Scurvy"), 60);
                assertTrue(end >= 255 && end <= 305 && ill > end + 20 && ill <= 340, players + ": the end on day " + end + ", ill on day " + ill);
                until(() -> Prologue.day(plugin) >= 366, 366);
                assertTrue(Vitamins.stage(plugin.production) <= 2, "bad, nobody dies of it within the year: " + vit().days);
            }
        }
    }

    /** Past the end of it they sicken together; it is told in time. */
    @Test
    void whenItRunsOutThePeopleSickenStageByStage() {
        dayD(6);
        plugin.base.takeUnits("Food", 3, 1, 2700);
        vit().tablets = 810;   // for 67 mouths: given out 12 times, 48 days
        live(1);
        assertTrue(heard("The last of the potatoes") && heard("The vitamin C lasts "), news.toString());
        assertTrue(Vitamins.next(plugin).startsWith("the vitamin C runs out"));
        long tablets = until(() -> heard("The last vitamin C tablet"), 70);
        assertTrue(tablets >= 30 && tablets <= 45, "day " + tablets);
        long minor = until(() -> heard("Minor Scurvy"), 40);
        assertTrue(minor - tablets >= 25 && minor - tablets <= 35, "thirty days later: " + minor);
        assertEquals(0.95, Vitamins.work(plugin.production), 1e-9);
        assertEquals("the people have scurvy: The food store", Vitamins.next(plugin));
        live(1);
        assertTrue(pop.group("G1").moodLines.stream().anyMatch(l -> l.key.equals("scurvy") && l.value == -3));
        until(() -> heard("Advanced Scurvy"), 40);
        assertEquals(0.8, Vitamins.work(plugin.production), 1e-9);
        Vitamins.sprout(plugin, "");
        until(() -> heard("The scurvy is over"), 30);
        assertEquals(1, Vitamins.work(plugin.production), 1e-9);
        live(3);
        assertTrue(pop.group("G1").moodLines.stream().noneMatch(l -> l.key.equals("scurvy")), "forgotten");
    }

    @Test
    void theKitchenKeepsThePotatoesForTheirDayAndServesAHotMealAtOnce() {
        dayD(6);
        plugin.base.addUnits("Food", 4, 1, 50);
        plugin.base.addUnits("Food", 3, 3, 10);
        live(1);
        assertEquals(0, plugin.base.count("Food", 3, 3), "a hot meal is not kept");
        vit().every = 4;
        live(7);
        assertTrue(Math.abs(plugin.base.count("Food", 3, 1) - (2700 - 2 * 67)) <= 25, "a portion each, once in four days: " + plugin.base.count("Food", 3, 1));
        assertEquals(50, plugin.base.count("Food", 4, 1), "the rations last");
        assertEquals(244, Vitamins.lasts(2700, 1026, 61, 4));
        assertEquals(61, Vitamins.lasts(2700, 1026, 61, 1));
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
        int tablets = vit().tablets;
        Meals.baseDay(c, pr, plugin.base, ConditionsTest.always(0.99));
        assertEquals(17, c.scurvy, 1e-9);
        assertEquals(tablets - 1, vit().tablets, "no potatoes: a tablet");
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
        assertEquals("", Vitamins.check(plugin, "a", 60, Vitamins.SPROUT, 1));
        assertEquals("", Vitamins.check(plugin, "a", 50, Vitamins.SPROUT, 1), "a sure one costs nothing");
        assertEquals("You find nothing. Somebody else may.", Vitamins.check(plugin, "a", 0, Vitamins.SPROUT, 1));
        assertTrue(Vitamins.check(plugin, "a", 0, Vitamins.SPROUT, 5).startsWith("! you have thought about it: again in 3 days"));
        assertFalse(Vitamins.check(plugin, "a", 0, Vitamins.SPROUT, 8).startsWith("!"));
        assertFalse(Vitamins.check(plugin, "b", 0, Vitamins.SPROUT, 5).startsWith("!"), "another player may");
    }

    /** As the players click it: the kitchen's ration, more often for who leads, the beans once it runs low. */
    @Test
    void plannedAndSproutedByClicks() {
        dayD(3);
        PlayerMock p = all.get(0);
        skill(plugin.character(p), "Survival", 60);
        Prologue.menu(plugin, p);
        click("The food store");
        assertTrue(page().text().contains("Fresh and kept: 1350. Vitamin C tablets: 1890.") && page().text().contains("a portion of potatoes every 3rd day")
                && page().text().contains("every 4th day would be enough"), page().text());
        assertNull(page().button("Give it out every 4th day"), "nobody obeys yet");
        assertNull(page().button("Where could more of it come from?"), "there is enough: nobody thinks of it");
        assertEquals("", Vitamins.next(plugin));
        ShelterPeople.power(plugin, "Hero2", "a test");
        Vitamins.page(plugin, p);
        click("Give it out every 2nd day");
        assertEquals(2, vit().every);
        plugin.base.takeUnits("Food", 3, 1, 1350);
        vit().tablets = 90;
        Vitamins.page(plugin, p);
        click("Where could more of it come from?");
        assertTrue(vit().sprouts);
        assertTrue(page().text().contains("The beans sprout"), page().text());
        assertNull(page().button("I know what to do"));
        Production q = Store.GSON.fromJson(Store.GSON.toJson(plugin.production), Production.class);
        assertTrue(q.vit.sprouts && q.vit.every == 2 && q.vit.tablets == 90, "saved");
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
        vit().sprouts = true;
        vit().days = 40;
        Prologue.stop(plugin);
        assertTrue(Prologue.start(plugin, true).startsWith("The prologue starts"));
        assertFalse(vit().sprouts);
        assertEquals(0, vit().days, 1e-9);
        assertEquals(630, vit().tablets + 90 * plugin.base.count("Medicine", 3, 1), "nothing lost");
    }

    @Test
    void theGmPassesTheTestForWhatAPlayerKnew() {
        dayD(1);
        PlayerMock gm = player();
        Prologue.gmMenu(plugin, gm);
        assertTrue(page().text().contains("Vitamin C: every 3rd day"), page().text());
        click("They know to sprout the beans");
        assertTrue(vit().sprouts);
        assertNull(page().button("They know to sprout the beans"));
    }
}
