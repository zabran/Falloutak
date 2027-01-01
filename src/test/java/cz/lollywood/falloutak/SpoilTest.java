package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Spoiling food (07 §19, RULED 11-24, Marek verbatim: *"Should food go fresh → stale (one tier down) → spoiled (Tier I) - yes. With T2
 * staying T2 for quite long and preservation slowling the spoiling."* · *"yes, it increases the rarity of the food. Also, I would count
 * food in cold and preserved in cool as not spoiling."*): a row's daily share steps a tier down, the place and the kept food.
 */
class SpoilTest {
    @Test
    void theDaysByTierPlaceAndKeeping() {
        assertEquals(21, Spoil.days(3, 1, "warm"), 1e-9);
        assertEquals(180, Spoil.days(3, 1, "cool"), 1e-9);
        assertEquals(63, Spoil.days(2, 1, "warm"), 1e-9, "Tier II stays Tier II for quite long");
        assertEquals(3, Spoil.days(1, 1, "warm"), 1e-9, "raw or spoiled food rots away");
        assertEquals(2, Spoil.days(3, 3, "warm"), 1e-9, "A7: the hot meal (Food III R3) 2 days warm");
        assertEquals(-1, Spoil.days(4, 1, "warm"), 1e-9, "A7: the 2040s rations keep indefinitely");
        assertEquals(-1, Spoil.days(4, 2, "warm"), 1e-9, "the rad-binding ration is no kept food: it never spoils");
        assertEquals(-1, Spoil.days(2, 3, "warm"), 1e-9, "the sealed tins");
        assertEquals(-1, Spoil.days(3, 1, "frozen"), 1e-9, "nothing spoils frozen (the 143rd: 11-24's cold)");
        assertEquals(405, Spoil.days(3, 1, "cold"), 1e-9, "the 143rd: 0 °C keeps 2.25x the 5 °C days (FAO's square-root model)");
        assertEquals(9, Spoil.days(3, 3, "cold"), 1e-9, "the hot meal: 4 cool x 2.25");
        assertEquals(-1, Spoil.days(3, 2, "cold"), 1e-9, "kept food never spoils below warm");
        // round 2 (Marek 11-24): kept food is Tier III R2; Tier II R2 is the step between; rarity 3 the sealed tins
        assertEquals(-1, Spoil.days(3, 2, "cool"), 1e-9, "kept food never spoils in a cool store");
        assertEquals(180, Spoil.days(3, 2, "warm"), 1e-9);
        assertEquals(63, Spoil.days(2, 2, "warm"), 1e-9, "the step between spoils as Tier II (the radiation keeps the germs out)");
        assertEquals(540, Spoil.days(2, 2, "cool"), 1e-9);
        assertEquals(-1, Spoil.days(2, 3, "warm"), 1e-9, "the pre-war tins never spoil");
    }

    @Test
    void theStoresRowsStepDownByTheirShareEachDay() {
        Production pr = new Production();
        pr.build("Kitchen", 2, "K");                                   // no cellar, no shelter: warm
        Base base = new Base(null);
        base.addUnits("Food", 3, 1, 100);
        base.addUnits("Food", 1, 1, 30);
        base.addUnits("Food", 3, 2, 40);                                // kept food
        assertArrayEquals(new double[]{0, 0, 0}, Spoil.room(pr), 1e-9, "a kitchen keeps no food below III");
        String s = Spoil.store(pr, base);
        assertTrue(s.contains("4 Food III → II") && s.contains("10 Food I rotted away"), s);
        assertEquals(96, base.count("Food", 3, 1));
        assertEquals(4, base.count("Food", 2, 1));
        assertEquals(20, base.count("Food", 1, 1));
        assertEquals(0.762, pr.spoilCarry.get(Base.key("Food", 3, 1)), 1e-3, "the part carried to tomorrow");
        assertEquals(40, base.count("Food", 3, 2), "40 / 180 a day: nothing yet");
        // a cellar: cool, the kept food stops; an ice house: cold, nothing spoils
        pr.build("Root cellar", 1, "Cellar");
        assertArrayEquals(new double[]{0, 0, 1630}, Spoil.room(pr), 1e-9, "its ~60 bushels");
        pr.build("Ice house", 2, "Ice");
        assertArrayEquals(new double[]{0, 5100, 1630}, Spoil.room(pr), 1e-9, "the 143rd: an ice house is cold, not frozen");
        pr.build("Freezer", 2, "Freezer").chargedDay = pr.day;
        assertArrayEquals(new double[]{336, 5100, 1630}, Spoil.room(pr), 1e-9);
        assertNull(Spoil.store(pr, base), "80 kg of food: all of it frozen");
    }

    /** The 142nd (Marek 12-19: *"Yes, build the cold and cool capacity + granary as the cool capacity."*). */
    @Test
    void theGranaryAndTheShelterKitchenKeepCoolAndAFreezerColdOnlyWithItsPower() {
        Production pr = new Production();
        pr.build("Dormitories", 1, "Dorms");
        assertArrayEquals(new double[]{0, 0, 0}, Spoil.room(pr), 1e-9, "a sleeping room keeps no food");
        Production.Building k = pr.build("Kitchen", 3, "Kitchen and food store");
        assertArrayEquals(new double[]{0, 0, 13600}, Spoil.room(pr), 1e-9, "its food store does the granary's work; no power: its cooler and freezer warm");
        k.chargedDay = pr.day;
        assertArrayEquals(new double[]{778, 3050, 13600}, Spoil.room(pr), 1e-9, "the 143rd: its reach-in freezer and walk-in cooler");
        k.chargedDay = -1;
        pr.build("Granary", 2, "Granary");
        assertArrayEquals(new double[]{0, 0, 27200}, Spoil.room(pr), 1e-9);
        Production.Building f = pr.build("Freezer", 2, "Freezer");
        assertEquals(0, Spoil.room(pr)[0], 1e-9, "not charged today");
        f.chargedDay = pr.day;
        assertEquals(336, Spoil.room(pr)[0], 1e-9);
        f.condition = 0;
        assertEquals(0, Spoil.room(pr)[0], 1e-9, "a dead freezer keeps nothing");
        assertTrue(Production.yields(Production.KINDS.get("Granary"), 2).contains("keeps 13.6 t of food cool (5 °C)"));
        Production.Building w = pr.build("Freezer", 3, "Walk-in");
        w.chargedDay = pr.day;
        assertEquals(2440, Spoil.room(pr)[0], 1e-9, "the walk-in freezer (A1c's Freezer III); the chests are dead");
        assertEquals(2, Production.KINDS.get("Freezer").power(3), 1e-9);
        assertEquals("Freezer", ProductionTest.recipe("set-up-a-walk-in-freezer").builds.kind);
        Production.Recipe fs = ProductionTest.recipe("build-a-food-store");   // the 144th: a large cool store above ground
        assertEquals("Food store", fs.builds.kind);
        assertEquals(200000, Production.KINDS.get("Food store").keepsKg("cool", 3), 1e-9);
        Production.Recipe g = ProductionTest.recipe("build-a-granary");
        assertEquals("Granary", g.builds.kind);
        assertEquals(2, g.builds.tier);
    }

    @Test
    void theRoomsTakeTheColdestFirstAndTheBestFoodFirstTheRestSpoilsWarm() {
        Production pr = new Production();
        Production.Building f = pr.build("Freezer", 2, "Freezer");    // 336 kg cold with its power
        pr.build("Root cellar", 1, "Cellar");                         // 1 630 kg cool
        f.chargedDay = pr.day;
        Base base = new Base(null);
        base.addUnits("Food", 4, 1, 100);     // 50 kg: the freezer first
        base.addUnits("Food", 3, 1, 1000);    // 500 kg: the freezer's other 286 kg, the rest cool
        base.addUnits("Food", 3, 2, 2000);    // kept: after the fresh of its tier, cool
        base.addUnits("Food", 2, 1, 2000);    // what is left of the cellar, the rest warm
        base.addUnits("Food", 2, 3, 500);     // sealed: no room
        double[] fill = new double[4];
        Map<String, double[]> at = Spoil.lay(pr, base, fill);
        // A2: each row by its portion's kilos (Food IV none named: 0.5; III R1 0.65, III R2 0.23, II R1 0.91)
        double k4 = Items.unitKg("Food", 4, 1), k31 = Items.unitKg("Food", 3, 1), k32 = Items.unitKg("Food", 3, 2), k21 = Items.unitKg("Food", 2, 1);
        double f31 = (336 - 100 * k4) / k31, c31 = 1000 - f31, c21 = (1630 - c31 * k31 - 2000 * k32) / k21, w21 = 2000 - c21;
        assertTrue(f31 > 0 && c21 > 0 && w21 > 0, "the freezer and the cellar both fill");
        assertArrayEquals(new double[]{100, 0, 0, 0}, at.get(Base.key("Food", 4, 1)), 1e-9);
        assertArrayEquals(new double[]{f31, 0, c31, 0}, at.get(Base.key("Food", 3, 1)), 1e-9);
        assertArrayEquals(new double[]{0, 0, 2000, 0}, at.get(Base.key("Food", 3, 2)), 1e-9);
        assertArrayEquals(new double[]{0, 0, c21, w21}, at.get(Base.key("Food", 2, 1)), 1e-9);
        assertNull(at.get(Base.key("Food", 2, 3)), "the sealed take no room");
        assertArrayEquals(new double[]{336, 0, 1630, w21 * k21}, fill, 1e-6);
        String s = Spoil.store(pr, base);
        assertTrue(s.startsWith("Spoiling (frozen 336 of 336 kg, cool 1.6 of 1.6 t, " + Spoil.kg(w21 * k21) + " warm): "), s);
        int s31 = (int) Math.floor(c31 / 180 + 1e-9), s21 = (int) Math.floor(c21 / 540 + w21 / 63 + 1e-9);
        assertEquals(1000 - s31, base.count("Food", 3, 1), "the cool ones / 180 days");
        assertEquals(2000, base.count("Food", 3, 2), "kept food never spoils cool");
        assertEquals(2000 - s21 + s31, base.count("Food", 2, 1), "cool / 540 + warm / 63 spoiled, the stale Tier III in");
        assertEquals(s21, base.count("Food", 1, 1));
        assertEquals(100, base.count("Food", 4, 1), "nothing spoils frozen");
    }

    /** The 144th (Marek 12-19: *"Put the 200 t in as dry food"*): the base package's stores, once, with the shelter's rooms. */
    @Test
    void theShelterIsStockedOnceWithTwoHundredTonnesOfDryFood() {
        Production pr = new Production();
        Base base = new Base(null);
        assertEquals(12, pr.shelter());
        int n = pr.stockShelter(base);
        assertEquals(992995 + 5220 + 71 + 3700 + 1300 + 1450 + 300 + 400, n);   // the 281st: the pallets, the bedding, the racks, the oil.   // A2: the dry row's real portions (~0.2 kg), 7.8 years for the 116
        assertEquals(992995, base.count("Food", 3, 4), "rice, flour, dried beans, grain and tins: sealed (R4: R3 is the hot meal, TODO 8)");
        assertEquals(5220, base.count("Food", 3, 1), "45 portions of potatoes a person for the 116 bunks (round 9)");
        assertEquals(71, base.count("Medicine", 3, 1), "55 vitamin C tablets a person, in bottles of 90");
        assertEquals(200000, base.count("Food", 3, 4) * Items.unitKg("Food", 3, 4) + base.count("Food", 3, 1) * Items.unitKg("Food", 3, 1)
                + base.count("Medicine", 3, 1) * Items.unitKg("Medicine", 3, 1), 0.2, "200 t with the tablets, each row by its portion (A2)");
        assertEquals(0.198, Items.unitKg("Food", 3, 4), 1e-9, "a dry portion: 700 kcal of grain or flour");
        for (String name : List.of("Rice", "Flour", "Dried beans", "Grain", "Tinned food", "Potatoes", "Vitamin C tablets"))
            assertTrue(base.unlocked.contains(name), name);
        assertEquals(0, pr.stockShelter(base), "once");
        // the sealed take no cool room and never spoil; the potatoes lie in the food store, cool
        double[] fill = new double[4];
        Spoil.lay(pr, base, fill);
        assertEquals(5220 * 0.6475, fill[2], 1e-6, "only the potatoes take the food store's room (their row's portion, A2)");
        assertEquals(0, fill[3], 1e-6);
    }

    @Test
    void anIceHouseIsColdItsFoodKeepsTwoAndAQuarterTimesTheCoolDays() {   // the 143rd
        Production pr = new Production();
        pr.build("Ice house", 2, "Ice");
        Base base = new Base(null);
        base.addUnits("Food", 3, 1, 810);
        String s = Spoil.store(pr, base);
        assertTrue(s.equals("Spoiling (cold 0.5 of 5.1 t, 0 kg warm): 2 Food III → II"), s);   // 810 / 405; A2: 810 x 0.65 kg
    }

    @Test
    void aDayInTheBaseSpoilsAndTheKeepingRecipesAreTheSaltSimulations() {
        Production pr = new Production();
        pr.build("Kitchen", 2, "K");
        Base base = new Base(null);
        base.addUnits("Food", 3, 3, 10);   // A7: the hot meal is the 2-day row now (the 2040s rations never spoil)
        base.addUnits("Food", 4, 1, 10);
        List<String> out = pr.advance(48, 0, base, new ProductionTest.Crew(), 0);   // the first day passes, then it spoils
        assertTrue(out.stream().anyMatch(x -> x.startsWith("Spoiling (") && x.contains("5 Food III R3 → II")), out.toString());
        assertTrue(out.stream().noneMatch(x -> x.contains("Food IV")), out.toString());
        assertEquals(10, base.count("Food", 4, 1), "the rations keep");
        Production.Recipe salt = ProductionTest.recipe("salt-meat-in-brine"), kraut = ProductionTest.recipe("sauerkraut"),
                jerky = ProductionTest.recipe("dry-jerky"), smoke = ProductionTest.recipe("hot-smoke-meat"), pem = ProductionTest.recipe("make-pemmican"),
                kiln = ProductionTest.recipe("kiln-dry-roots");
        assertEquals(20, salt.inputs.get(0).count);                    // salt 7 %: a kilo for 20 portions (10 kg)
        assertEquals(100, kraut.inputs.get(0).count);                  // 2 %: a kilo for 100 portions
        assertEquals(1, jerky.inputs.size(), "drying needs no salt");
        assertEquals(8, smoke.inputs.get(1).count, "1.5 kg of wood a kg of meat");
        assertEquals(15, kiln.inputs.get(1).count, "3 kg of wood a kg");
        for (Production.Recipe r : List.of(salt, kraut, jerky, smoke, pem, kiln)) {
            assertEquals(3, r.makes.get(0).tier, r.id);
            assertEquals(3, r.inputs.get(0).tier, r.id + ": from clean food (round 2)");
            assertFalse(Production.reserved("Food", 3, 2, r.makes.get(0).items), r.id + ": its kept food lands in Food III R2");
        }
        assertEquals("Root cellar", ProductionTest.recipe("dig-a-root-cellar").builds.kind);
        assertEquals("Ice house", ProductionTest.recipe("build-an-ice-house").builds.kind);
        assertEquals("Freezer", ProductionTest.recipe("set-up-a-freezer").builds.kind);
    }
}
