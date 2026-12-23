package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;

import static cz.lollywood.falloutak.ProductionTest.Crew;
import static cz.lollywood.falloutak.ProductionTest.recipe;
import static cz.lollywood.falloutak.ProductionTest.worker;
import static org.junit.jupiter.api.Assertions.*;

/** TODO 96, the crop round (Lore `07b` §5): the crops beside the potatoes, what a field remembers, and the giant bees' pollination. */
class CropsTest extends MockGame {
    /** One run on a field of light ground where these grew, with or without a colony in its apiary: the store after it. */
    private static Base run(String crop, boolean bees, List<String> news, String... grew) {
        Production pr = new Production();
        pr.build("Reactor", 4, "Reactor");
        pr.build("Root cellar", 1, "Cellar");
        pr.ground = "light";
        Base base = new Base(null);
        base.addUnits("Seeds", 2, 1, 1);
        base.addUnits("Gear and tools", 2, 1, 2);
        if (bees) {
            pr.build("Apiary", 3, "Apiary");
            base.addUnits("Livestock", Bees.COLONY_TIER, Bees.COLONY_RARITY, 1, List.of(Bees.COLONY));
        }
        Production.Building field = pr.build("Field", 2, "Field");
        field.grew.addAll(List.of(grew));
        Crew farmer = new Crew(worker("F", "Biology", 25));
        Travel.season = crop.startsWith("clover") ? 2 : 1;   // question 228: sown in its season
        assertFalse(pr.start(field, recipe(crop), 1, 1, farmer).startsWith("!"));
        news.addAll(pr.advance(121 * 24, 14 * 24, base, farmer, 0));
        assertEquals(grew.length + 1, field.grew.size(), news.toString());
        return base;
    }

    private static boolean made(List<String> news, String what) { return news.stream().anyMatch(s -> s.contains(what)); }

    @Test
    void theSameCropTiresAFieldAndALegumeFeedsIt() {
        assertEquals(1, Production.soil(List.of(), "potatoes"), 1e-9);
        assertEquals(1, Production.soil(List.of("potatoes"), "potatoes"), 1e-9, "the second season costs nothing yet");
        assertEquals(0.9, Production.soil(List.of("potatoes", "potatoes"), "potatoes"), 1e-9);
        assertEquals(0.8, Production.soil(List.of("potatoes", "potatoes", "potatoes"), "potatoes"), 1e-9);
        assertEquals(0.8, Production.soil(List.of("potatoes", "potatoes", "potatoes", "potatoes", "potatoes"), "potatoes"), 1e-9, "no worse");
        assertEquals(1, Production.soil(List.of("potatoes", "potatoes", "potatoes"), "grain"), 1e-9, "another crop finds it fresh");
        assertEquals(1, Production.soil(List.of("potatoes", "potatoes", "potatoes", "grain"), "potatoes"), 1e-9);
        assertEquals(1.2, Production.soil(List.of("beans"), "potatoes"), 1e-9);
        assertEquals(1, Production.soil(List.of("beans"), "beans"), 1e-9, "beans gain nothing from beans");
        assertEquals(0.8 * 1.2, Production.soil(List.of("potatoes", "clover", "potatoes", "clover", "potatoes", "clover"), "potatoes"), 1e-9,
                "clover after the harvest feeds, it does not break a row of potatoes");
        assertEquals(1, Production.soil(List.of("potatoes", "potatoes", "potatoes"), "clover"), 1e-9);
        assertEquals(1, Production.soil(List.of("potatoes", "potatoes", "potatoes"), ""), 1e-9, "what is no field crop (mushrooms) is as it was");
    }

    @Test
    void aFieldGivesByWhatGrewOnIt() {
        List<String> news = new java.util.ArrayList<>();
        assertEquals(300, run("field-potatoes", false, news).count("Food", 2, 1), news.toString());
        assertEquals(240, run("field-potatoes", false, news, "potatoes", "potatoes", "potatoes").count("Food", 2, 1), news.toString());
        assertEquals(360, run("field-potatoes", false, news, "grain", "clover").count("Food", 2, 1), news.toString());
    }

    /** RULED 12-03 (2): *"Pollination - yes, production round."* */
    @Test
    void theBeesPollinateWhatNeedsInsects() {
        List<String> news = new java.util.ArrayList<>();
        run("field-beans", false, news);
        assertTrue(made(news, "85 Food II R1"), news.toString());
        news.clear();
        run("field-beans", true, news);
        assertTrue(made(news, "119 Food II R1"), news.toString());
        news.clear();
        run("field-rape", false, news);
        assertTrue(made(news, "40 Fuel II R1") && made(news, "35 Food I R1"), news.toString());
        news.clear();
        run("field-rape", true, news);
        assertTrue(made(news, "47 Fuel II R1") && made(news, "41 Food I R1"), news.toString());
        news.clear();
        run("field-potatoes", true, news);
        assertTrue(made(news, "300 Food II R1"), "potatoes need none: " + news);
        news.clear();
        Base base = run("clover-after-the-harvest", false, news, "potatoes");
        assertEquals(0, base.count("Seeds", 2, 1), "only insects set its seed: " + news);
        assertTrue(made(news, "75 Food I R1"), news.toString());
        news.clear();
        assertEquals(1, run("clover-after-the-harvest", true, news, "potatoes").count("Seeds", 2, 1), news.toString());
    }

    @Test
    void theBeesNeedTheirApiaryAndNoBeeFliesUnderLamps() {
        Production pr = new Production();
        Base base = new Base(null);
        base.addUnits("Livestock", 4, 2, 1);
        assertFalse(pr.bees(base), "a colony without an apiary");
        Production.Building a = pr.build("Apiary", 3, "Apiary"), field = pr.build("Field", 2, "Field"), room = pr.build("Grow room", 3, "Room");
        assertTrue(pr.bees(base));
        Production.Recipe beans = recipe("field-beans"), clover = recipe("clover-after-the-harvest");
        assertEquals(1.4, pr.grown(field, beans, "Food", base), 1e-9);
        assertEquals(1, pr.grown(field, beans, "Seeds", base), 1e-9, "a seed lot is a seed lot");
        assertEquals(1, pr.grown(room, beans, "Food", base), 1e-9);
        assertEquals(0, pr.grown(room, clover, "Seeds", base), 1e-9);
        room.grew.addAll(List.of("potatoes", "potatoes", "potatoes"));
        assertEquals(1, pr.grown(room, recipe("field-potatoes"), "Food", base), 1e-9, "its soil is changed");
        a.condition = 0;
        assertFalse(pr.bees(base));
        assertFalse(pr.bees(null));
    }

    @Test
    void theFieldRemembersSixCropsAndKeepsThemInTheSave() {
        Production pr = new Production();
        Production.Building f = pr.build("Field", 2, "Field");
        f.grew.addAll(List.of("a", "b", "c", "d", "e", "potatoes"));
        Base base = new Base(null);
        base.addUnits("Seeds", 2, 1, 1);
        base.addUnits("Gear and tools", 2, 1, 2);
        Crew farmer = new Crew(worker("F", "Biology", 25));
        Travel.season = 1;
        pr.start(f, recipe("field-grain"), 1, 1, farmer);
        pr.advance(121 * 24, 14 * 24, base, farmer, 0);
        assertEquals(List.of("b", "c", "d", "e", "potatoes", "grain"), f.grew);
        Production q = Store.GSON.fromJson(Store.GSON.toJson(pr), Production.class);
        assertEquals(f.grew, q.buildings.get(0).grew);
    }

    /** The counts are without insects; oil and fibre by the kilo in their names' own units. */
    @Test
    void theCropsAreWorthTheirWork() {
        Production.Recipe rape = recipe("field-rape"), flax = recipe("field-flax"), nettle = recipe("gather-nettle-fibre"), beans = recipe("field-beans"),
                diesel = recipe("make-biodiesel-from-rapeseed-oil");
        assertEquals(4, rape.makes.get(0).count * Items.kg(Items.thingId("Fuel", 2, 1, "Rapeseed oil")), 1e-6, "4 kg of oil of 12.7 kg of seed");
        assertEquals(18, flax.makes.get(0).count * Items.kg(Items.thingId("Textile", 1, 1, "Flax fibre")), 0.01);
        double a = flax.makes.get(0).count / flax.hours, b = nettle.makes.get(0).count / nettle.hours;
        assertEquals(1, a / b, 0.1, "as much fibre an hour as nettles give (the TTR: one row, one worth)");
        assertEquals(25, beans.makes.get(0).count * 1.4 * Items.kg(Items.thingId("Food", 2, 1, "Field beans")), 0.5, "2.5 t a ha with insects");
        assertEquals(4, diesel.makes.get(0).count);
        assertEquals(4, diesel.inputs.get(0).count * Items.kg(Items.thingId("Fuel", 2, 1, "Rapeseed oil")), 1e-6, "a kilo for a kilo");
        for (Production.Recipe r : Production.RECIPES.values())
            if ("Field".equals(r.building) && r.name.startsWith("Field ")) assertFalse(r.crop.isEmpty(), r.name + " is remembered by its field");
    }

    /** A crop poorer in portions is no outdated potato: the list shows it. */
    @Test
    void noCropIsHiddenBehindAnother() {
        Production pr = new Production();
        pr.build("Field", 2, "Field");
        for (String id : List.of("field-beans", "field-rape", "field-flax", "clover-after-the-harvest", "field-grain")) assertNull(pr.outdatedBy(recipe(id)), id);
    }

    @Test
    void aBeanMealHoldsLonger() {
        Character c = Character.blank("A", "Human");
        c.survival.put(Rules.Stat.FOOD, 10.0);
        int e = c.attr(Rules.E, false);
        String r = Meals.eat(c, 2, 1, "Field beans", ConditionsTest.always(0.99));
        assertEquals(e + 1, c.attr(Rules.E, false), r);
        assertTrue(Meals.harmText("Food", 2, 1, "Field beans").contains("Endurance +1"), Meals.harmText("Food", 2, 1, "Field beans"));
    }

    /** What a player sees: the field's page and the list of what to sow. */
    @Test
    void thePagesSayWhatTheSoilGives() {
        Production pr = plugin.production;
        List<Production.Building> was = List.copyOf(pr.buildings);
        try {
            Production.Building f = pr.build("Field", 2, "The long field");
            PlayerMock gm = player();
            Works.building(gm, f.id);
            assertTrue(page().text().contains("Nothing has grown here yet. No bees"), page().text());
            f.grew.addAll(List.of("potatoes", "potatoes", "potatoes", "clover"));
            Works.building(gm, f.id);
            assertTrue(page().text().contains("It bore potatoes, potatoes, potatoes, clover: potatoes again 96 %, another crop 120 %."), page().text());
            assertTrue(Works.recipeTip(recipe("field-grain"), f).contains("HERE 120 % (the soil, the bees)"));
            assertFalse(Works.recipeTip(recipe("field-grain")).contains("HERE"));
            click("Start a job");
            assertTrue(page().text().contains("another crop 120 %"), page().text());
        } finally { pr.buildings.clear(); pr.buildings.addAll(was); pr.save(); }
    }
}
