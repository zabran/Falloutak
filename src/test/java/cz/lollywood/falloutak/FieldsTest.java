package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static cz.lollywood.falloutak.ProductionTest.Crew;
import static cz.lollywood.falloutak.ProductionTest.recipe;
import static cz.lollywood.falloutak.ProductionTest.worker;
import static org.junit.jupiter.api.Assertions.*;

/** The 198th (RULED 12-23): the fields follow the seasons, lie as one land with a plan, their hands and their parts' memories. */
class FieldsTest extends MockGame {
    @AfterEach
    void off() { Calendar.origin = null; Travel.season = 3; }

    /** People who work eight hours a day, so three share a place. */
    private static final class Village extends Crew {
        Village(int n, double biology) { for (int i = 0; i < n; i++) list.add(worker("V" + i, "Biology", biology)); }

        @Override public double hours(String id) { return 8; }
    }

    private static Production farm(int... parts) {
        Production pr = new Production();
        pr.ground = "light";
        pr.harvestSet = 100.0;   // a whole harvest whatever the year (279)
        pr.build("Granary", 2, "Granary");
        for (int n : parts) { Production.Building b = pr.build("Field", 2, Fields.freeName(pr)); b.units = n; }
        return pr;
    }

    private static Base store(int seeds) {
        Base b = new Base(null);
        b.addUnits("Seeds", 2, 1, seeds);
        b.addUnits("Gear and tools", 2, 1, 60);
        return b;
    }

    /** The world runs from this date for so many days, a day at a time as the GM passes it. */
    private static List<String> run(Production pr, Base base, Production.Workforce wf, int from, int days) {
        List<String> out = new ArrayList<>();
        for (int d = from; d < from + days; d++) out.addAll(pr.advance(24, d * 24.0, base, wf, 0));
        return out;
    }

    private static boolean said(List<String> l, String s) { return l.stream().anyMatch(x -> x.contains(s)); }

    @Test
    void aFieldIsPlotsAndEachPlotTakesAndGivesItsOwn() {
        assertEquals(10, Production.piece("Field"));
        assertEquals(1, Production.piece("Workshop"));
        assertEquals(1000, Production.floorOf("Field", 2, 10), 1e-9);
        Production pr = farm(10);
        Production.Building f = pr.buildings.get(1);
        assertEquals(4, f.slots());
        f.units = 25;
        assertEquals(12, f.slots(), "four places a 1 000 m2 begun");
        f.units = 10;
        assertEquals(410, Production.need(f, recipe("field-potatoes"), List.of()), 1e-9);
        Base base = store(9);
        Travel.season = 1;
        Crew farmer = new Crew(worker("F", "Biology", 30));
        pr.start(f, recipe("field-potatoes"), 1, 1, farmer);
        pr.advance(24, 0, base, farmer, 0);
        assertTrue(f.job.waiting.contains("10 Seeds II"), f.job.waiting);
        base.addUnits("Seeds", 2, 1, 1);
        List<String> out = pr.advance(130 * 24, 24, base, farmer, 0);
        assertTrue(said(out, "3000 Food II R1"), out.toString());
        assertEquals(10, base.count("Seeds", 2, 0), "each plot's seed is set aside");
        // stopped on the way, all its seed comes back
        pr.start(f, recipe("field-grain"), 1, 1, farmer);
        pr.advance(24, 140 * 24, base, farmer, 0);
        assertEquals(0, base.count("Seeds", 2, 0));
        pr.stop(f, farmer, base);
        assertEquals(10, base.count("Seeds", 2, 0));
    }

    @Test
    void aBuildGivesTenPlotsAndAnOlderSavesFieldGetsThem() {
        Production pr = farm();
        Base base = store(1);
        Crew all = new Crew(worker("F", "Survival", 30));
        pr.startAt("Outside", recipe(Fields.PREPARE), 2, 1, all);
        assertEquals(1000, pr.space(Production.GROUND).floor - pr.free(pr.space(Production.GROUND)), 1e-6, "the ground is booked");
        List<String> out = pr.advance(100, 0, base, all, 0);
        assertTrue(said(out, "of 10 plots"), out.toString());
        assertEquals(20, Fields.total(pr));
        pr.advance(24, 120, base, all, 0);
        assertEquals(1, Fields.parts(pr).size(), "two parts that remember the same are one");
        Production old = farm(1, 1);
        old.buildings.get(1).job = new Production.Job();
        old.buildings.get(1).job.recipe = "field-potatoes";
        Fields.upgrade(old);
        assertEquals(20, Fields.total(old));
        assertEquals(1, old.buildings.get(1).units, "the crop that grows keeps its plot");
        Fields.upgrade(old);
        assertEquals(20, Fields.total(old), "once");
    }

    @Test
    void sownInSpringHarvestedWhenRipeAndLostToTheWinter() {
        Calendar.set(0, LocalDate.of(2047, 12, 20));
        Production pr = farm(1);
        Production.Building f = pr.buildings.get(1);
        Base base = store(1);
        Crew farmer = new Crew(worker("F", "Biology", 15));
        assertFalse(pr.start(f, recipe("field-potatoes"), 0, 1, farmer).startsWith("!"), "ordered in winter");
        run(pr, base, farmer, 0, 30);
        assertEquals("it is sown in spring", f.job.waiting);
        assertEquals(1, base.count("Seeds", 2, 0), "the seed stays in the store");
        run(pr, base, farmer, 30, 60);   // 1 March is day 72
        assertTrue(f.job.inputsTaken);
        assertEquals(41 * (1 - Fields.HARVEST), f.job.work, 1e-6, "sown and tended; the harvest waits");
        assertEquals(72 * 24, f.job.startedAt, 1e-9);
        assertTrue(Fields.line(pr, f).contains("ripe on 29 June"), Fields.line(pr, f) + " " + f.job.startedAt / 24 + " " + Calendar.text(72));
        List<String> out = run(pr, base, farmer, 90, 110);
        assertTrue(said(out, "300 Food II R1"), out.toString());
        assertEquals(List.of("potatoes"), f.grew);
        assertTrue(f.bore);
        assertNotNull(f.job);
        run(pr, base, farmer, 200, 100);
        assertEquals("it is sown in spring", f.job.waiting, "the next year's crop waits for its spring");
        // too late in the spring is no reason to wait a year for a short one, but 120 days must fit
        Travel.season = 1;
        assertTrue(Fields.waits(recipe("clover-after-the-harvest"), 0).contains("summer or autumn"));
        Travel.season = 3;
        assertTrue(Fields.waits(recipe("clover-after-the-harvest"), 330).startsWith("too late this year: it grows 70 days"), "14 November: " + Fields.waits(recipe("clover-after-the-harvest"), 330));
    }

    @Test
    void whatNobodyBringsInBeforeTheWinterIsLost() {
        assertEquals(0, Fields.lifted(40, 41, false), 1e-9);
        assertEquals(0.6, Fields.lifted(24.6, 41, true), 1e-9);
        assertEquals(1, Fields.lifted(50, 41, true), 1e-9);
        Calendar.set(0, LocalDate.of(2048, 5, 1));
        Production pr = farm(1);
        Production.Building f = pr.buildings.get(1);
        Base base = store(1);
        Crew farmer = new Crew(worker("F", "Biology", 15));
        pr.start(f, recipe("field-potatoes"), 1, 1, farmer);
        run(pr, base, farmer, 0, 20);
        farmer.list.clear();                                   // the crew goes to war after the tending
        List<String> out = run(pr, base, farmer, 20, 220);
        assertTrue(said(out, "60 % of its potatoes were in, the rest is lost") && said(out, "180 Food II R1"), out.toString());
        assertEquals(1, f.grew.size());
        // sown in May and an early winter by the GM: nothing
        Production p2 = farm(1);
        Base b2 = store(1);
        Crew one = new Crew(worker("F", "Biology", 15));
        Calendar.set(0, LocalDate.of(2048, 5, 1));
        p2.start(p2.buildings.get(1), recipe("field-potatoes"), 1, 1, one);
        run(p2, b2, one, 0, 20);
        Calendar.to(0, 20);
        assertTrue(said(run(p2, b2, one, 20, 2), "froze unripe"));
        assertEquals(0, b2.count("Food", 2, 0));
    }

    @Test
    void noSeasonUnderLamps() {
        Travel.season = 0;
        Production pr = farm();
        Production.Building room = pr.build("Grow room", 3, "Room");
        assertFalse(Fields.outdoors(room, recipe("field-potatoes")));
        assertTrue(recipe("potatoes-under-lamps").sow.isEmpty());
        for (Production.Recipe r : Production.RECIPES.values())
            if ("Field".equals(r.building) && r.days > 0) assertFalse(r.sow.isEmpty(), r.name + " has its season");
        assertEquals(List.of(1), recipe("field-grain").sow);
        assertEquals(List.of(1, 2), recipe("mushroom-beds").sow);
    }

    @Test
    void thePlanSowsEachCropWhereTheSoilGivesItMost() {
        Calendar.set(0, LocalDate.of(2048, 2, 28));
        Production pr = farm(10, 10, 10);
        Production.Building a = pr.buildings.get(1), b = pr.buildings.get(2), c = pr.buildings.get(3);
        a.grew.addAll(List.of("potatoes", "potatoes"));
        b.grew.addAll(List.of("grain", "beans"));
        c.grew.addAll(List.of("potatoes", "grain"));
        pr.fieldPlan.put("field-beans", 8);
        pr.fieldPlan.put("field-potatoes", 10);
        pr.fieldPlan.put("field-grain", 10);
        pr.fieldHands = 60;
        Village v = new Village(60, 20);
        Base base = store(40);
        List<String> out = run(pr, base, v, 0, 3);
        assertTrue(said(out, "The fields' plan: potatoes on 10 plots"), out.toString());
        assertEquals("field-potatoes", b.job.recipe, "after the beans");
        assertEquals("field-grain", a.job.recipe, "a third year of potatoes would tire it");
        assertEquals("field-beans", c.job == null ? pr.buildings.get(4).job.recipe : c.job.recipe);
        assertEquals(30, Fields.total(pr));
        int free = 0;
        for (Production.Building x : Fields.parts(pr)) if (x.job == null) free += x.units;
        assertEquals(2, free, "the plan leaves two plots");
        // the hands: called while there is work, free when there is none
        run(pr, base, v, 3, 40);
        assertEquals(0, Fields.parts(pr).stream().mapToInt(x -> x.crew.size()).sum(), "tended: the people are free");
        assertTrue(v.activity.values().stream().allMatch(String::isEmpty), v.activity.toString());
        out = run(pr, base, v, 43, 160);
        assertTrue(said(out, "3600 Food II R1"), "potatoes after beans, 10 plots x 300 x 1.2: " + out);
        assertTrue(said(out, "2600 Food II R1") && said(out, "680 Food II R1"), out.toString());
        assertEquals(40, base.count("Seeds", 2, 0), "every plot gave its seed back");
        // and again the next spring by itself, moved on
        out = run(pr, base, v, 203, 200);
        assertTrue(said(out, "The fields' plan: potatoes on 10 plots"), out.toString());
        assertEquals(2, pr.fieldYear, "the winter it began in and the next");
    }

    @Test
    void aPlanWithoutSeedOrGroundSaysSoOnceAndSowsWhatItCan() {
        Calendar.set(0, LocalDate.of(2048, 3, 1));
        Production pr = farm(10);
        pr.fieldPlan.put("field-potatoes", 6);
        pr.fieldHands = 9;
        Village v = new Village(9, 20);
        Base base = store(4);
        List<String> out = run(pr, base, v, 0, 5);
        assertTrue(said(out, "potatoes on 4 plots"), out.toString());
        assertEquals(1, out.stream().filter(s -> s.contains("2 plots of potatoes wait: they need 1 Saved seed a plot")).count(), out.toString());
        base.addUnits("Seeds", 2, 1, 50);
        out = run(pr, base, v, 5, 2);
        assertTrue(said(out, "potatoes on 2 plots"), out.toString());
        pr.fieldPlan.put("field-grain", 20);
        out = run(pr, base, v, 7, 3);
        assertTrue(said(out, "grain on 4 plots") && said(out, "16 plots of grain wait: no free ground for them"), out.toString());
    }

    @Test
    void cloverFollowsTheHarvestWithTheSeedTheSpringDoesNotNeed() {
        Calendar.set(0, LocalDate.of(2048, 3, 1));
        Production pr = farm(6);
        pr.fieldPlan.put("field-potatoes", 6);
        pr.fieldClover = true;
        pr.fieldHands = 6;
        Village v = new Village(6, 30);
        Base base = store(10);
        List<String> out = run(pr, base, v, 0, 160);
        assertTrue(said(out, "Clover into the stubble of 4 plots"), out.toString());   // ten lots, six kept for the spring
        out = run(pr, base, v, 160, 110);
        assertTrue(said(out, "300 Food I R1"), "four plots x 75 of hay: " + out);
        assertEquals(6, base.count("Seeds", 2, 0), "without bees no clover seed");
        out = run(pr, base, v, 270, 250);
        assertTrue(said(out, "1440 Food II R1"), "four plots after clover x 1.2: " + out);
    }

    @Test
    void aPartsOwnRotationGoesRound() {
        Calendar.set(0, LocalDate.of(2048, 3, 1));
        Production pr = farm(2, 3);
        Production.Building own = pr.buildings.get(1);
        own.turn = new ArrayList<>(List.of("field-beans", Fields.FALLOW, "field-potatoes"));
        pr.fieldPlan.put("field-grain", 3);
        pr.fieldHands = 6;
        Village v = new Village(6, 30);
        Base base = store(12);
        run(pr, base, v, 0, 3 * 365 - 10);
        assertEquals(List.of("beans", "potatoes"), own.grew);
        assertEquals(0, own.turnAt % 3, "round again");
        assertEquals(List.of("grain", "grain", "grain"), pr.buildings.get(2).grew);
        assertEquals(2, own.units);
    }

    @Test
    void anOrderNobodySowedIsTakenBackByTheWinter() {
        Calendar.set(0, LocalDate.of(2048, 3, 1));
        Production pr = farm(5);
        pr.fieldPlan.put("field-grain", 5);
        Base base = store(5);
        List<String> out = run(pr, base, new Crew(), 0, 280);
        assertTrue(said(out, "nobody sowed its grain this year"), out.toString());
        assertNull(pr.buildings.get(1).job);
        assertEquals(5, base.count("Seeds", 2, 0));
    }

    @Test
    void theBeesGatherOnTheirCrops() {
        Production pr = new Production();
        assertEquals(1, Fields.nectar(pr), 1e-9);
        pr.bloom.put("rape", 20);
        pr.bloom.put("potatoes", 50);
        assertEquals(1 + 10 / 148.0, Fields.nectar(pr), 1e-9);
        double honey = Production.surplus(recipe("take-honey"), Fields.nectar(pr));
        assertEquals(1.38, honey, 0.01, "20 plots of rape: a third more honey");
        pr.bloom.put("clover", 5000);
        assertEquals(2, Fields.nectar(pr), 1e-9, "no more than the flow again");
    }

    @Test
    void rapeAndFlaxOilServeThePanAndTheSoap() {
        for (String id : List.of("fry-on-lard", "boil-soap"))
            assertTrue(recipe(id).inputs.stream().anyMatch(i -> i.items != null && i.items.containsAll(List.of("Rendered fat", "Rapeseed oil", "Linseed oil"))), id);
        assertEquals(2, recipe("field-flax").makes.stream().filter(m -> "Fuel".equals(m.type)).mapToDouble(m -> m.count * 0.1).sum(), 1e-9, "2 kg of linseed oil");
    }

    /** What a player sees and clicks: one page for the land, the plan by a slider, the hands, a part's last crop and its own rotation. */
    @Test
    void onePageForAllTheFields() {
        Production pr = plugin.production;
        List<Production.Building> was = List.copyOf(pr.buildings);
        try {
            pr.buildings.clear();
            Calendar.set(Diplomacy.day(), LocalDate.of(2048, 4, 12));
            PlayerMock gm = player();
            Production.Building f = pr.build("Field", 2, "Field"), g = pr.build("Field", 2, "Field 2");
            f.units = 10;
            g.units = 5;
            f.grew.addAll(List.of("beans", "potatoes", "potatoes"));
            Works.main(gm);
            assertFalse(page().labels().contains("Field"), "no button a field: " + page().labels());
            click("The fields (15 plots)");
            String t = page().text();
            assertTrue(t.contains("12 April 2048, spring, 233 days to the winter. The land: 15 plots of 100 m2 (1500 m2) in 2 parts."), t);
            assertTrue(t.contains("Field, 10 plots. Last crop: potatoes (2 years running). Now: free."), t);
            assertTrue(t.contains("Field 2, 5 plots. Last crop: none yet."), t);
            assertTrue(t.contains("the harvest of 2048 at 25 % of a normal one"), t);   // 279
            assertTrue(t.contains("Sown now it would give: potatoes 675 portions (soil 90 %); grain 650 portions"), t);   // the 199th
            click("The year's plan");
            click("potatoes");
            page().click("Plan it", "n", 12f);
            assertEquals(12, pr.fieldPlan.get("field-potatoes"));
            t = page().text();
            assertTrue(t.contains("Planned: 12 of 15 plots.") && t.contains("848 portions: food for 0.8 people") && t.contains("the soil −52 against fresh ground"), t);   // seven of them a third year on the same ground
            click("Clover after the harvest: no");
            assertTrue(pr.fieldClover);
            Works.fields(gm);
            assertTrue(page().text().contains("Every spring: 12 potatoes, clover after the harvest."), page().text());
            click("Hands: by hand");
            page().click("Set", "n", 7f);
            assertEquals(7, pr.fieldHands);
            click("Field (10 plots)");
            assertTrue(page().text().contains("potatoes again 90 %"), page().text());
            click("Its own rotation");
            page().click("Set", "y0", "beans", "y1", "fallow");
            assertEquals(List.of("field-beans", ""), f.turn);
            assertTrue(page().text().contains("Its own rotation: beans, fallow; next: beans."), page().text());
            click("Its own rotation");
            page().click("Set", "y0", "the year's plan");
            assertTrue(f.turn.isEmpty());
            // sown by hand on a part of it
            click("Start a job");
            click("Field beans");
            page().click("Start", "p", 4f);
            assertEquals(6, f.units);
            Production.Building part = pr.buildings.get(2);
            assertEquals(4, part.units);
            assertEquals("field-beans", part.job.recipe);
            assertEquals(List.of("beans", "potatoes", "potatoes"), part.grew);
        } finally {
            pr.buildings.clear(); pr.buildings.addAll(was);
            pr.fieldPlan.clear(); pr.fieldClover = false; pr.fieldHands = 0;
            pr.save();
        }
    }

    /** The Food II a harvest's own line says it brought. */
    private static int brought(List<String> out) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("Field potatoes done → (\\d+) Food II").matcher(String.join("\n", out));
        assertTrue(m.find(), out.toString());
        return Integer.parseInt(m.group(1));
    }

    /** 279 (12-30: *"base it on the clendar"*): the harvests of record by the year, the GM's word over them. */
    @Test
    void theHarvestFollowsTheYears() {
        Production pr = farm(10);
        pr.harvestSet = null;
        assertEquals(100, pr.harvest(false), "no calendar, no nuclear autumn");
        assertEquals("", pr.harvestText());
        int[][] is = {{2046, 35}, {2047, 35}, {2048, 25}, {2049, 30}, {2050, 35}, {2051, 70}, {2055, 83}, {2060, 98}, {2061, 100}, {2080, 100}, {2045, 100}};
        for (int[] y : is) {
            Calendar.set(Diplomacy.day(), LocalDate.of(y[0], 6, 1));
            assertEquals(y[1], pr.harvest(false), 1e-9, y[0] + "");
            assertEquals(y[1], pr.harvest(true), 1e-9, "in summer the next harvest is this year's");
        }
        Calendar.set(Diplomacy.day(), LocalDate.of(2047, 11, 1));
        assertEquals(35, pr.harvest(false), 1e-9);
        assertEquals(25, pr.harvest(true), 1e-9, "in autumn the next one is the coming year's");
        assertEquals("the harvest of 2048 at 25 %", pr.harvestText());
        Calendar.set(Diplomacy.day(), LocalDate.of(2048, 1, 10));
        assertEquals("the harvest of 2048 at 25 %", pr.harvestText());
        pr.harvestSet = 60.0;
        assertEquals(60, pr.harvest(false), 1e-9);
        assertEquals("the harvest of 2048 at 60 %", pr.harvestText());
    }

    /** What the land gives in a hard year and in the first good one; the spring says which it will be. */
    @Test
    void aHardYearAndTheFirstGoodHarvest() {
        int[] food = new int[2];
        int k = 0;
        for (int year : new int[]{2048, 2051}) {
            Calendar.set(0, LocalDate.of(year, 2, 28));
            Production pr = farm(10);
            pr.harvestSet = null;
            pr.fieldPlan.put("field-potatoes", 10);
            pr.fieldHands = 8;
            Base base = store(10);
            java.util.Map<String, Double> want = Fields.plan(pr, base).made();
            List<String> out = run(pr, base, new Village(8, 60), 0, 270);
            assertTrue(said(out, year == 2048 ? "a grey sky, a weak sun. The fields will give about 25 %" : "The first good harvest since the war: about 70 %"), out.stream().filter(x -> x.contains("spring")).toList().toString());
            food[k] = brought(out);
            assertEquals(want.entrySet().stream().filter(x -> x.getKey().startsWith("Food|")).mapToDouble(java.util.Map.Entry::getValue).sum(), food[k++], 1, "the plan's page promised it");
            assertEquals(10, base.count("Seeds", 2, 0), "the seed first, however poor the year");
        }
        assertEquals(3000 * 0.25, food[0], 1);
        assertEquals(3000 * 0.70, food[1], 1);
        Production pr = farm(10);
        pr.harvestSet = null;
        Calendar.set(0, LocalDate.of(2061, 3, 1));
        assertTrue(Fields.skyText(pr).contains("A whole harvest at last"));
        Calendar.set(0, LocalDate.of(2062, 3, 1));
        assertEquals("", Fields.skyText(pr));
    }

    @Test
    void anOlderSaveKeepsTheGmsNumberAndAnUntouchedOneGetsTheYears(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) throws Exception {
        java.nio.file.Files.writeString(dir.resolve("production.json"), "{\"harvest\": 80.0}");
        Production pr = Production.load(dir);
        assertEquals(80, pr.harvestSet);
        pr.save();
        assertEquals(80, Production.load(dir).harvestSet, "and it stays");
        java.nio.file.Files.writeString(dir.resolve("production.json"), "{\"harvest\": 100.0}");
        assertNull(Production.load(dir).harvestSet, "100 was nobody's word");
    }

    /** The 199th: *"please also show in that page expected results based on soil+bee use."*: what the page promises is what the harvest brings. */
    @Test
    void thePageExpectsWhatTheHarvestBrings() {
        Calendar.set(0, LocalDate.of(2048, 3, 1));
        for (String[] land : new String[][]{{"clean", "bees", "field-beans", "field-potatoes"}, {"medium", "", "field-grain", "field-rape"}}) {
            String ground = land[0];
            boolean bees = !land[1].isEmpty();
            Production pr = farm(10, 10, 10, 10);
            pr.ground = ground;
            pr.harvestSet = bees ? 80.0 : null;   // or the year's own, 25 % in 2048 (279)
            if (bees) pr.build("Apiary", 3, "Apiary");
            List<Production.Building> f = Fields.parts(pr);
            f.get(0).grew.addAll(List.of("potatoes", "potatoes", "potatoes"));
            f.get(0).seedGen = 2;
            f.get(1).grew.addAll(List.of("grain", "beans"));
            f.get(2).grew.add("grain");
            List<String> ids = List.of("field-potatoes", "field-grain", "field-beans", "field-rape");
            Village v = new Village(8, 60);
            for (int i = 0; i < 4; i++) {
                if (!List.of(land).contains(ids.get(i))) continue;
                for (Production.Building x : pr.buildings) x.condition = 100;   // the years between: the apiary kept up
                Production.Building b = f.get(i);
                Production.Recipe r = recipe(ids.get(i));
                if (pr.groundRefusal(b, r) != null) continue;
                Base base = store(100);   // its own store: what the crop before left in it would spoil meanwhile
                if (bees) base.addUnits("Livestock", Bees.COLONY_TIER, Bees.COLONY_RARITY, 5);   // without its Tier IV medicine a colony dies within half a year
                java.util.Map<String, Double> want = Fields.expected(pr, base, b, r);
                java.util.Map<String, Integer> before = new java.util.HashMap<>();
                for (String k : want.keySet()) { String[] t = k.split("\\|", -1); before.put(k, base.count(t[0], Integer.parseInt(t[1]), 0)); }
                assertFalse(pr.start(b, r, 1, 1, v).startsWith("!"));
                run(pr, base, v, 0, 1);
                before.replaceAll((k, n) -> { String[] t = k.split("\\|", -1); return base.count(t[0], Integer.parseInt(t[1]), 0); });
                assertFalse(Fields.growingText(pr, base, b).isEmpty());
                for (int d = 1; d < 170 && b.job != null; d++) run(pr, base, v, d, 1);   // the store counted as it comes in, before any of it spoils
                assertNull(b.job, b.name + " " + r.id);
                for (var e : want.entrySet()) {
                    String[] t = e.getKey().split("\\|", -1);
                    assertEquals(e.getValue(), base.count(t[0], Integer.parseInt(t[1]), 0) - before.get(e.getKey()), 1.01, ground + (bees ? ", bees, " : ", ") + r.id + " " + e.getKey());
                }
            }
        }
    }

    @Test
    void thePagesSayWhatTheSoilAndTheBeesDo() {
        Production pr = farm(10, 10);
        pr.people = 10;
        Base base = store(100);
        Production.Building a = Fields.parts(pr).get(0), b = Fields.parts(pr).get(1);
        a.grew.addAll(List.of("potatoes", "potatoes", "potatoes"));
        b.grew.addAll(List.of("grain", "beans"));
        String at = Fields.expectText(pr, base, a);
        assertTrue(at.contains("potatoes 2400 portions (soil 80 %)"), at);
        assertTrue(at.contains("beans 850 portions (no bees: they would add 40 %)"), at);
        assertTrue(Fields.expectText(pr, base, b).startsWith("potatoes 3600 portions (soil 120 %)"), Fields.expectText(pr, base, b));
        pr.fieldPlan.put("field-potatoes", 10);
        pr.fieldPlan.put("field-beans", 10);
        Fields.Year y = Fields.plan(pr, base);
        assertEquals(3600 + 850, y.food(), 1e-6, "the potatoes after the beans, the beans on the tired part");
        assertEquals(600, y.soil(), 1e-6);
        assertEquals(0, y.bees(), 1e-6);
        assertEquals(0, y.left());
        pr.build("Apiary", 3, "Apiary");
        base.addUnits("Livestock", Bees.COLONY_TIER, Bees.COLONY_RARITY, 1);
        y = Fields.plan(pr, base);
        assertEquals(340, y.bees(), 1e-6);
        String text = Fields.yearText(pr, base);
        assertTrue(text.contains("food for 4.4 people (you are 10)") && text.contains("the soil +600, your bees +340"), text);
        pr.fieldPlan.put("field-grain", 5);
        assertEquals(5, Fields.plan(pr, base).left());
        assertTrue(Fields.yearText(pr, base).contains("5 plots find no ground"));
    }
}
