package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * `OPEN.md` 61 answered (RULED 12-03 (2), Marek: *"you need to either tame a queen (harder, as you need to get inside existing colony
 * and survive), steal queen as young or buy it as young."* · *"You should need a few drons tamed, but that should be trivial."* ·
 * *"different types of honey (medical and food + maybe others)"* · *"Wax - Fuel II R1 seems right"*): a queen and drones found a colony
 * in the base's store; the apiary takes its honey, medical honey and wax.
 */
class BeeColonyTest extends MockGame {

    @BeforeEach
    void map() {
        Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside");
        Travel.weather = "clear"; Travel.weatherSet = true; Travel.season = 2; Travel.sceneTerrain = "field";
    }

    @AfterEach
    void noMap() {
        Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); Travel.weatherSet = false;
        Travel.season = 3; Bees.raidFight = null; Bees.openI = Bees.openJ = Double.NaN; Bees.queenForSale = false; Talks.credit = 0;
    }

    private Travel.Met colony() {
        Travel.Met m = new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get(Bees.KIND), "sight", 6), true);
        Travel.scene.add(m);
        return m;
    }

    private static void skill(Character c, String s, double v) {
        int i = Rules.skillIndex(s);
        for (int k = 0; k < 40 && Math.abs(c.skill(s) - v) > 0.5; k++) c.points[i] += (int) Math.round(v - c.skill(s));
        assertEquals(v, c.skill(s), 0.5, s);
    }

    @Test
    void theDronesTrivialTheQueenByHerStrength() {
        Arena.Foe q = Arena.FOES.get(Bees.QUEEN_FOE), d = Arena.FOES.get(Bees.DRONE_FOE), w = Arena.FOES.get("bees");
        double f = Math.pow(500.0 / 12, 3) / 1000;   // grams to kg at the worker's scale
        assertEquals(0.200 * f, q.massKg(), 0.05, "a queen's ~200 mg, scaled as the worker");
        assertEquals(0.200 * f, d.massKg(), 0.05, "a drone's ~200 mg");
        assertFalse(d.venom(), "a drone has no sting");
        assertTrue(q.venom() && q.massKg() > w.massKg());
        assertEquals(Rules.TAME_MIN, Bees.need(Bees.DRONE_FOE), "trivial: the least need");
        assertTrue(Bees.need(Bees.QUEEN_FOE) > Bees.need(Bees.DRONE_FOE), Bees.need(Bees.QUEEN_FOE) + " against " + Bees.need(Bees.DRONE_FOE));
        assertTrue(Bees.need(Bees.QUEEN_FOE) < Bees.need("hornets"), "the hive's fight is the hard part, not her check");
    }

    @Test
    void dronesInSpringAndSummerOnly() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        skill(c, "Biology", Bees.need(Bees.DRONE_FOE));
        Travel.season = 0;
        assertTrue(Bees.drones(plugin, p).startsWith("! the colony keeps no drones now"));
        Travel.season = 3;
        assertTrue(Bees.drones(plugin, p).startsWith("!"), "driven out in autumn");
        assertEquals(0, c.beeDrones);
        Travel.season = 1;
        String r = Bees.drones(plugin, p);
        assertFalse(r.startsWith("!"), r);
        assertEquals(Bees.DRONES, c.beeDrones);
        assertTrue(Bees.drones(plugin, p).startsWith("! you have"), "a few are enough");
    }

    @Test
    void aYoungQueenStolenUnnoticedBySneak() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        Travel.Met m = colony();
        skill(c, "Sneak", Bees.STEAL_NEED);
        Travel.season = 0;
        assertTrue(Bees.steal(plugin, p, m).startsWith("! no queen cells now"));
        Travel.season = 2;
        String r = Bees.steal(plugin, p, m);
        assertTrue(r.startsWith("Sneak " + Bees.STEAL_NEED + " ≥ " + Bees.STEAL_NEED), r);
        assertEquals(Bees.YOUNG, c.beeQueen);
        assertNull(Arena.current, "no fight");
        assertTrue(Bees.steal(plugin, p, m).startsWith("! you carry a queen already"));
    }

    @Test
    void failedTheColonyRisesAndAWonHiveGivesItsQueen() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        Travel.Met m = colony();
        skill(c, "Sneak", Bees.STEAL_NEED - 10);
        String r = Bees.steal(plugin, p, m);
        assertTrue(r.contains("the colony rises") && r.contains("You open the hive"), r);
        assertTrue(c.beeQueen.isEmpty());
        assertNotNull(Arena.current, "the hive's fight on the battle map");
        assertSame(Arena.current, Bees.raidFight);
        assertTrue(Arena.current.enemiesFirst, "inside their home: they act first");
        long bees = Arena.current.targets.values().stream().filter(t -> !t.ally).count();
        assertEquals(Math.round(6 * Bees.RAID_FACTOR), bees, "the whole colony defends its hive");
        assertFalse(Bees.open());
        for (Battle.Target t : Arena.current.targets.values()) { t.hp = 0; t.dead = true; }   // survived and won
        plugin.battle.stop(p);
        assertTrue(Bees.open(), "the hive lies open");
        skill(c, "Biology", Bees.need(Bees.QUEEN_FOE) - 5);
        assertTrue(Bees.tameQueen(plugin, p).startsWith("! Biology"), "a check, no roll: too low");
        assertTrue(Bees.open(), "someone else may try");
        skill(c, "Biology", Bees.need(Bees.QUEEN_FOE));
        r = Bees.tameQueen(plugin, p);
        assertFalse(r.startsWith("!"), r);
        assertEquals(Bees.LAYING, c.beeQueen);
        assertFalse(Bees.open(), "one queen a hive");
    }

    @Test
    void aLostRaidOpensNothingAndTheOpenHiveStaysWhereItWas() {
        PlayerMock p = player();
        Travel.Met m = colony();
        assertFalse(Bees.enter(plugin, p, m).startsWith("!"));
        plugin.battle.stop(p);   // he runs: they are all still in it
        assertFalse(Bees.open());
        Bees.openI = Travel.pi; Bees.openJ = Travel.pj;
        assertTrue(Bees.open());
        Travel.pi += 1;   // the party moves on
        assertFalse(Bees.open());
    }

    @Test
    void theTradersSometimesSellAYoungQueen() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        Travel.season = 0;
        Random r = new Random(5);
        for (int k = 0; k < 200; k++) { Bees.drawSale(r); assertFalse(Bees.queenForSale, "none in winter"); }
        Travel.season = 1;
        int sold = 0;
        for (int k = 0; k < 4000; k++) { Bees.drawSale(r); if (Bees.queenForSale) sold++; }
        assertEquals(Bees.SALE_CHANCE, sold / 4000.0, 0.03);
        Bees.queenForSale = true;
        int price = Bees.price(c);
        assertEquals(Talks.buyPrice("Livestock", 4, 1, c), price, "a Tier IV item's price (93: the Livestock row by the work)");
        Talks.credit = price - 1;
        assertTrue(Bees.buy(plugin, p).startsWith("! not enough credit"));
        Talks.credit = price;
        assertFalse(Bees.buy(plugin, p).startsWith("!"));
        assertEquals(Bees.YOUNG, c.beeQueen);
        assertEquals(0, Talks.credit);
        assertFalse(Bees.queenForSale, "they had one");
    }

    @Test
    void aQueenAndAFewDronesFoundAColonyInTheStore() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        int before = plugin.base.count("Livestock", Bees.COLONY_TIER, Bees.COLONY_RARITY);
        assertTrue(Bees.found(plugin, p).startsWith("! no queen"));
        c.beeQueen = Bees.LAYING;
        c.beeDrones = Bees.DRONES - 1;
        assertTrue(Bees.found(plugin, p).startsWith("! the queen needs " + Bees.DRONES + " drones"), "the drones for every queen");
        c.beeDrones = Bees.DRONES;
        assertFalse(Bees.found(plugin, p).startsWith("!"));
        assertEquals(before + 1, plugin.base.count("Livestock", Bees.COLONY_TIER, Bees.COLONY_RARITY));
        assertTrue(plugin.base.unlockedName(Bees.COLONY), "the apiary may take it by name");
        assertTrue(c.beeQueen.isEmpty() && c.beeDrones == 0);
        assertTrue(Bees.actions(plugin, p).isEmpty(), "nothing carried: no button");
        c.beeDrones = 1;
        assertEquals(1, Bees.actions(plugin, p).size());
    }

    @Test
    void theButtonsOnTheTravelMenuAndTheActionsMenu() {
        PlayerMock p = player();
        colony();
        Menus.actions(p);
        Ui.Page t = click("Travel (the world map)");
        assertNotNull(t.button("Bees: tame " + Bees.DRONES + " drones"), t.labels().toString());
        assertNotNull(t.button("Bees: steal a young queen"), t.labels().toString());
        assertNotNull(t.button("Bees: enter the hive"), t.labels().toString());
        Character c = plugin.character(p);
        skill(c, "Biology", 30);
        click("Bees: tame " + Bees.DRONES + " drones");
        assertEquals(Bees.DRONES, c.beeDrones);
        Menus.actions(p);
        Ui.Page a = page();
        assertNotNull(a.button("Your bees: " + Bees.DRONES + " drones"), a.labels().toString());
    }

    @Test
    void theApiaryTakesHoneyMedicalHoneyAndWax() {
        Production.Recipe r = Production.RECIPES.get("take-honey");
        assertNotNull(r);
        assertTrue(r.harvest, "the flowers of the nuclear autumn");
        assertEquals("Apiary", r.building);
        assertEquals(1, r.inputs.size());
        Production.Ttr col = r.inputs.get(0);
        assertTrue(col.tool, "the colony stays");
        assertEquals(List.of(Bees.COLONY), col.items);
        assertEquals("Livestock", col.type);
        assertEquals(Bees.COLONY_TIER, col.tier);
        assertEquals(Bees.COLONY_RARITY, col.rarity);
        int food = 0, med = 0, propolis = 0, wax = 0;
        for (Production.Ttr m : r.makes) {
            if (m.items.contains("Honey")) { assertEquals("Food", m.type); assertEquals(3, m.tier); assertEquals(2, m.rarity); food = m.count; }
            if (m.items.contains("Medical honey")) {
                assertEquals("Medicine", m.type); assertEquals(1, m.tier); assertTrue(m.rarity <= 1); med = m.count;
                assertFalse(m.items.contains("Propolis"), "63rd: no output cap, the medical honey and the propolis apart");
            }
            if (m.items.contains("Propolis")) {   // the medical honey's row (RULED 12-03 (3): yes), its own output
                assertEquals("Medicine", m.type); assertEquals(1, m.tier); assertTrue(m.rarity <= 1); propolis = m.count;
            }
            if (m.items.contains("Beeswax")) { assertEquals("Fuel", m.type); assertEquals(2, m.tier); assertTrue(m.rarity <= 1); wax = m.count; }
        }
        // RULED 12-03 (3): the giant colony's budget by its metabolism, insects mass^0.75 across species (Chown et al. 2007)
        double ratio = 12.0 / 30000 * Math.pow(Math.pow(500.0 / 12, 3), 0.75);   // its 12 workers against a honeybee colony's 30 000
        assertEquals(1.76, ratio, 0.01, "one giant worker burns as ~4 400 honeybees");
        double eats = 69, kg = 15;   // a honeybee colony eats 59-79 kg a year (Illinois), 15 kg taken (Titera, the low end)
        assertEquals(eats / (eats + kg), r.eats, 0.001, "the colony eats 82 % of its flow first");
        double surplus = ratio * kg;
        assertEquals(Math.round(surplus * 4 / 5 / 0.230), food, "a portion 230 g (700 kcal, honey 304 kcal a 100 g)");
        assertEquals(Math.round(surplus / 5 / 0.030), med, "the fifth kept for wounds in doses of 30 g");
        assertEquals(Math.round(ratio * 0.100 / 0.005), propolis, "the propolis (50-150 g a colony, Abu Fares 2008) in doses of 5 g");
        assertEquals(2, wax, "frame hives' cappings, 1 kg a 75 of honey (FAO): 0.35 kg, given as 1 kg with the old comb renewed (98: 0.5 kg a unit)");
    }

    @Test
    void theBeesEatFirstSoAPoorYearLeavesNothing() {
        Production.Recipe r = Production.RECIPES.get("take-honey");
        assertEquals(1.0, Production.surplus(r, 1.0), 1e-9, "a full year: the recipe's count");
        assertEquals((0.9 - r.eats) / (1 - r.eats), Production.surplus(r, 0.9), 1e-9);
        assertTrue(Production.surplus(r, 0.9) < 0.5, "10 % fewer flowers: under half the honey");
        assertEquals(0, Production.surplus(r, 0.80), 1e-9, "below 82 %: they eat it all");
        Production.Recipe field = Production.RECIPES.get("field-potatoes");
        assertEquals(0, field.eats, 1e-9);
        assertEquals(0.6, Production.surplus(field, 0.6), 1e-9, "a crop without eaters: the factor itself");
    }

    @Test
    void halfTheFoodHoneyFermentedIntoMead() {
        Production.Recipe take = Production.RECIPES.get("take-honey"), mead = Production.RECIPES.get("take-honey-for-mead");
        assertNotNull(mead);
        assertEquals(take.eats, mead.eats, 1e-9);
        assertEquals(take.days, mead.days, 1e-9, "the same season");
        int food = 0, drinks = 0, food0 = 0;
        for (Production.Ttr m : take.makes) if (m.items.contains("Honey")) food0 = m.count;
        for (Production.Ttr m : mead.makes) {
            if (m.items.contains("Honey")) food = m.count;
            if (m.items.contains("Mead")) { assertEquals("Chems", m.type); assertEquals(1, m.tier); drinks = m.count; }
        }
        assertEquals(food0 / 2.0, food, 1, "half the food honey left");
        assertEquals(Math.round(food0 / 2.0 * 0.230 * 10), drinks, 2, "10 drinks a kg [EXAMPLE]");
        Data.Chem m = Data.CHEMS.get("Mead"), a = Data.CHEMS.get("Alcohol");
        assertNotNull(m, "mead is a chem of its own, as the bitters and absinthe are");
        for (Data.Stage[] st : List.of(new Data.Stage[]{a.effect(), m.effect()}, new Data.Stage[]{a.dependence(), m.dependence()},
                new Data.Stage[]{a.withdrawal(), m.withdrawal()})) {
            assertEquals(st[0].hours(), st[1].hours(), 1e-9, "it is alcohol");
            assertArrayEquals(st[0].mods(), st[1].mods());
            assertEquals(st[0].other(), st[1].other());
        }
        assertEquals(a.chance(), m.chance(), 1e-9);
        assertEquals("1", Items.ttrOf("chem:Mead")[1], "Chems I");
    }

    @Test
    void aSeasonAtTheApiaryFillsTheStoreAndKeepsTheColony() {
        Production pr = new Production();
        Production.Building ap = pr.build("Apiary", 3, "A");
        Base base = new Base(null);
        base.knownMaker = pr::makesNamed;
        Production.Recipe take = ProductionTest.recipe("take-honey");
        ProductionTest.Crew crew = SaltLivestockTest.crew("Biology");
        pr.start(ap, take, 1, 1, crew);
        assertNotNull(pr.takeInputs(ap, take, base, 0), "no colony: nothing to take");
        base.addUnits("Livestock", Bees.COLONY_TIER, Bees.COLONY_RARITY, 1, List.of(Bees.COLONY));
        base.addUnits("Gear and tools", 3, 1, 2);   // the building's upkeep tool, if it asks one
        pr.build("Gene pens", 3, "G");   // 12-08 (7): the genetically modified colony dosed each week, so it lives
        base.addUnits("Medicine", 4, 1, 30, List.of("Stimpak"));
        double t = 0;
        for (int d = 0; d < 400 && ap.job != null; d++) { pr.advance(24, t, base, crew, 0); t += 24; }
        assertNull(ap.job, "the season is over");
        assertTrue(t >= 180 * 24, "not before the season's 180 days: " + t / 24);
        assertEquals(92, base.count("Food", 3, 2), "the food honey, Food III R2");
        assertEquals(211, base.count("Medicine", 1, 1), "the medical honey and the propolis, Medicine I R1");
        assertEquals(2, base.count("Fuel", 2, 1), "the wax, Fuel II R1 (98: 0.5 kg a unit)");
        assertEquals(1, base.count("Livestock", Bees.COLONY_TIER, Bees.COLONY_RARITY), "the colony stays");
    }

    @Test
    void medicalHoneyDressesAWoundTheFoodHoneyDoesNot() {
        PlayerMock p = player();
        Character pat = plugin.character(p);
        Diseases.Disease d = Diseases.ALL.values().stream().filter(x -> x.acts() != null && x.acts().containsKey("honey")).findFirst().orElseThrow();
        p.getInventory().addItem(Items.make(Items.storeId("Food", 3, 2, "Honey"), 1));
        assertTrue(Meds.forAct(p, d, new Diseases.Case(), "honey", pat).startsWith("!"), "the food honey is no dressing");
        p.getInventory().addItem(Items.make(Meds.id("Medical honey"), 1));
        assertEquals("honey", Meds.forAct(p, d, new Diseases.Case(), "honey", pat));
        p.getInventory().addItem(Items.make(Items.thingId("Medicine", 1, 1, "Honey"), 1));
        assertEquals("honey", Meds.forAct(p, d, new Diseases.Case(), "honey", pat), "an old Honey dose still dresses");
        assertTrue(Meds.forAct(p, d, new Diseases.Case(), "honey", pat).startsWith("!"), "both used");
    }
}
