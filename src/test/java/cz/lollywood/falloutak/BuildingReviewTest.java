package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The 138th (Marek 12-19, the building review): the shelter's staff quarters counted as beds, its radio standing broken, its laundry;
 * the beds' weather (*"Weather protection for beds - tent can be heated as well, but yes it works"*); the holding cells (*"At least
 * T1-3"*), the laundry (the louse-borne diseases), the library (*"+1% bonus to research per every skill+XP books are inside"*), the radio
 * station (*"T3 communication building"*), the borehole (*"A Tier III well ... - add it"*), the scrubbers raised (*"Expected 50-200"*).
 */
class BuildingReviewTest {
    private final double air = Travel.air;
    private final int season = Travel.season;

    @AfterEach
    void back() { Travel.air = air; Travel.season = season; }

    private static Production.Building of(Production pr, String name) {
        return pr.buildings.stream().filter(b -> b.name.equals(name)).findFirst().orElseThrow();
    }

    @Test
    void theShelterCountsItsStaffQuartersAndStartsWithABrokenRadioAndALaundry() {
        Production pr = new Production();
        assertEquals(12, pr.shelter(), "the 143rd: its food store too");
        Production.Building q = of(pr, "Staff quarters");
        assertEquals("Dormitories", q.kind);
        assertEquals(3, q.tier);
        assertEquals(1, q.units);
        assertEquals(320, pr.bedArea(), 1e-9, "the dormitories' 240 and the staff quarters' 80 (the 138th: yes in the start)");
        Production.Building r = of(pr, "Radio");
        assertEquals("Radio station", r.kind);
        assertEquals(0, r.condition, 1e-9, "*just not in a working condition*");
        assertTrue(pr.radio(null, 100).get(0).startsWith("! Radio is dead"));
        assertEquals(3, of(pr, "Laundry").tier);
        assertTrue(pr.airCap() > 100, "the scrubbers raised for the expected 50-200: " + pr.airCap());
        assertEquals("Food store", of(pr, "Food store").kind);
        // the 143rd: the food store's 200 t and the kitchen's 13.6 t cool, its cooler cold and its freezer frozen with its power
        assertArrayEquals(new double[]{0, 0, 213600}, Spoil.room(pr), 1e-9, "not yet charged: the cooler and the freezer keep nothing");
        for (Production.Building b : pr.buildings) b.chargedDay = pr.day;
        assertArrayEquals(new double[]{778, 3050, 213600}, Spoil.room(pr), 1e-9);
        // an older save gets the three rooms when it loads (the 137th: *"just upgrade them"*)
        Production old = new Production();
        old.build("Dormitories", 3, "Dormitories").units = 3;
        old.build("Dry toilets", 3, "Toilets");
        assertEquals(10, old.upgradeShelter());
        assertEquals(0, old.upgradeShelter());
    }

    @Test
    void theShelterBelowGroundKeepsWarmAndBurnsNothing() {
        Production pr = new Production();
        pr.shelter();
        Base base = new Base(null);
        base.addUnits("Fuel", 1, 1, 100);
        Travel.air = -10;
        List<String> out = new ArrayList<>();
        pr.heatDay(60, base, out);
        assertEquals(0, pr.coldShare, 1e-9);
        assertTrue(Double.isNaN(pr.bedAir), "the shelter's: comfortable");
        assertEquals(100, base.count("Fuel", 1, 0));
    }

    @Test
    void aTentWithoutFuelSleepsColdAndItsHeatedTwinBurnsTheFloorsLoss() {
        Production pr = new Production();
        Production.Building t = pr.build("Tent", 3, "Family tent");
        Production.Kind k = t.kind();
        assertTrue(k.rise(3) > 0 && k.loss(3) > 0 && k.stove(3) > 0, "a tent stands over the outside and can be heated");
        Base base = new Base(null);
        Travel.air = -5;
        List<String> out = new ArrayList<>();
        pr.people = 4;
        pr.heatDay(4, base, out);
        assertEquals(1, pr.coldShare, 1e-9, "no fuel: all four sleep cold");
        assertEquals(-5 + k.rise(3), pr.bedAir, 1e-9);
        assertEquals(Production.COLD * (pr.crowded() ? Production.CROWDED : 1), pr.household("Common cold"), 1e-9);
        // with fuel: the floor they use (4 at 16.6 / 4 m2 each, under the 4.5 standard) kept at 18 °C
        base.addUnits("Fuel", 1, 1, 1000);
        pr.heatDay(4, base, out);
        double each = Math.min(Production.CROWD_M2_HEATING, 16.6 / 4);
        double kg = k.loss(3) * 4 * each * (18 + 5) * 24 / 1000 / (Production.FUEL_KWH * k.stove(3));
        assertEquals(0, pr.coldShare, 1e-9);
        assertEquals(18, pr.bedAir, 1e-9);
        assertEquals(1000 - Math.floor(kg + 1e-9), base.count("Fuel", 1, 0), 1, "the day's fuel: " + kg);
        // summer: no heating below 13 °C's line, the tent over the outside
        Travel.air = Double.NaN;
        Travel.season = 2;
        int before = base.count("Fuel", 1, 0);
        pr.heatDay(4, base, out);
        assertEquals(before, base.count("Fuel", 1, 0));
        assertEquals(Production.SEASON_C[2] + k.rise(3), pr.bedAir, 1e-9);
    }

    @Test
    void aCharacterInTheBaseBreathesTheWarmestBedsAir() {
        Production was = Diseases.home;
        try {
            Production pr = new Production();
            pr.build("Tent", 2, "GP tent");
            Diseases.home = pr;
            Travel.air = -8;
            pr.heatDay(10, new Base(null), new ArrayList<>());
            Character c = new Character();
            c.outside = false;
            assertEquals(-8 + pr.buildings.get(0).kind().rise(2), c.airTemp(), 1e-9);
            c.outside = true;
            assertEquals(-8, c.airTemp(), 1e-9);
        } finally {
            Diseases.home = was;
        }
    }

    /** The 139th (*"Typhus will only get there by event, so not normal issue"*): the laundry's everyday effect is on a wound's infection. */
    @Test
    void aLaundryCutsAWoundsInfectionAndTheEventsTyphusForThePeopleItWashesFor() {
        Production pr = new Production();
        pr.people = 100;
        assertEquals(1, pr.laundry(false), 1e-9, "no laundry: the wound roll as it was");
        pr.build("Reactor", 4, "Reactor");                                           // its 0.16 of power
        Production.Building l = pr.build("Laundry", 3, "Laundry");
        Production.Kind k = l.kind();
        assertEquals(1, pr.laundry(false), 1e-9, "a laundry without its water today washes nothing");
        Base base = new Base(null);
        base.addUnits("Water", 1, 1, 1000);
        assertTrue(pr.charge(l, base));
        double n = Math.min(100, k.washes(3));
        assertEquals(1.5 * n, 1000 - base.count("Water", 1, 0), 1e-9, "1.5 l a person it washes for, Tier I first");
        assertEquals((n * k.wound(3) + (100 - n)) / 100, pr.laundry(false), 1e-9);
        assertEquals((n * k.lice(3) + (100 - n)) / 100, pr.household("Epidemic typhus"), 1e-9, "the event's lice die in the wash");
        assertEquals(1, pr.household("Measles"), 1e-9);
        assertEquals(1, Production.KINDS.get("Laundry").wound(4), 1e-9, "no Tier IV laundry projected: no effect");
    }

    @Test
    void aLibraryAddsItsShareOfResearchABookOnTheShelf() {
        Production pr = new Production();
        for (int i = 0; i < 12; i++) { Hauls.Book b = new Hauls.Book(); b.title = "Book " + i; pr.library.add(b); }
        assertEquals(1, pr.libraryFactor(), 1e-9, "the shelf alone adds nothing");
        Production.Building lib = pr.build("Library", 2, "Library");
        assertEquals(0.01, lib.kind().per_book, 1e-9, "the 138th: +1 % a book");
        assertEquals(1.12, pr.libraryFactor(), 1e-9);
    }

    @Test
    void holdingCellsCutTheEscapesOfTheCaptivesTheGuardsDoNotHold() {
        Production pr = new Production();
        assertEquals(1, pr.cellEscape(0), 1e-9);
        Production.Building c1 = pr.build("Holding cell", 1, "Lockup");
        Production.Building c3 = pr.build("Holding cell", 3, "Cells");
        double e1 = c1.kind().escape(1), e3 = c3.kind().escape(3);
        assertTrue(e3 < e1 && e1 < 1, "a better cell, fewer escapes: " + e1 + " " + e3);
        int places3 = (int) c3.kind().cells(3);
        assertEquals(e3, pr.cellEscape(0), 1e-9, "the best cell first");
        assertEquals(e1, pr.cellEscape(places3), 1e-9);
        assertEquals(1, pr.cellEscape(places3 + (int) c1.kind().cells(1)), 1e-9, "beyond the cells");
        // the week: no guard, in a cell he still must break out of it (the factor alone)
        Population pop = new Population();
        Population.Person p = new Population.Person();
        p.name = "Raider";
        p.captive = true;
        pop.people.add(p);
        Captives.Watch none = new Captives.Watch(0, 0, 0, 0);
        Random above = new Random() { @Override public double nextDouble() { return Math.min(0.999, e3 + 0.01); } };
        assertTrue(Captives.week(pop, none, above, pr::cellEscape).isEmpty(), "the roll above the cell's factor: he stays");
        Random below = new Random() { @Override public double nextDouble() { return e3 / 2; } };
        assertEquals(1, Captives.week(pop, none, below, pr::cellEscape).size());
    }

    @Test
    void theBoreholeGivesCleanWaterOnItsPumpsPower() {
        Production.Kind w = Production.KINDS.get("Well");
        assertTrue(w.stores(1).containsKey("Water|2"), "the dug well's: the germs' roll stays");
        assertTrue(w.stores(3).containsKey("Water|3"), "the sealed borehole's: clean");
        assertTrue(w.power(3) > 0, "a submersible pump");
        assertEquals(0, w.power(1), 1e-9, "the dug well's windlass");
    }

    @Test
    void aMendedRadioHearsFartherThanTheRoad() {
        Production pr = new Production();
        Production.Building r = pr.build("Radio station", 3, "Radio");
        assertTrue(r.kind().radioKm(3) > Talks.NEWS_KM, "farther than a trader's news: " + r.kind().radioKm(3));
        assertEquals(r.kind().radioKm(3), pr.radioKm(), 1e-9);
    }

    /** The 144th (Marek 12-19): a cereal beside the potatoes and its mill (*"a mill - Could be T2 building that is then part of T3
     *  kitchen"*), the vertical farm and the automated barn as upgrades, cultured meat. */
    @Test
    void theGrainItsMillTheVerticalFarmAndTheAutomatedBarn() {
        Production.Recipe g = ProductionTest.recipe("field-grain");
        assertEquals(110, g.days);
        assertEquals(2, g.makes.get(0).tier);
        assertEquals(260, g.makes.get(0).count, "by food energy x 0.86 of the potatoes' 300");
        assertEquals(2, ProductionTest.recipe("field-grain-on-potash").makes.get(0).rarity, "the step between");
        // milling: the bran off, a way; from the step between to clean, kept flour
        Production.Recipe m1 = ProductionTest.recipe("mill-field-grain"), m2 = ProductionTest.recipe("mill-clean-flour");
        assertEquals(100, m1.inputs.get(0).count);
        assertEquals(List.of(2, 2, 80), List.of(m1.makes.get(0).tier, m1.makes.get(0).rarity, m1.makes.get(0).count));
        assertEquals(List.of(1, 20), List.of(m1.makes.get(1).tier, m1.makes.get(1).count), "the bran: the beasts' feed");
        assertEquals(List.of(3, 2, 80), List.of(m2.makes.get(0).tier, m2.makes.get(0).rarity, m2.makes.get(0).count), "clean flour keeps as kept food");
        Production pr = new Production();
        assertTrue(Production.fits(pr.build("Mill", 2, "Mill"), m1));
        assertFalse(Production.fits(pr.build("Kitchen", 2, "K2"), m1), "the mill's work is Kitchen III's, not II's");
        assertTrue(Production.fits(pr.build("Kitchen", 3, "K3"), m2), "the 138th: part of the Tier III kitchen");
        assertEquals(1, ProductionTest.recipe("sort-seed-grain-from-the-stores").makes.get(0).count);
        // the vertical farm: four layers on 2 power, the old crops faster
        Production.Building g3 = pr.build("Grow room", 3, "G3"), g4 = pr.build("Grow room", 4, "G4");
        Production.Recipe lamps = ProductionTest.recipe("potatoes-under-lamps"), vf = ProductionTest.recipe("vertical-farm-crops");
        assertEquals(4 * lamps.makes.get(0).count, vf.makes.get(0).count);
        assertEquals(2, Production.KINDS.get("Grow room").power(4), 1e-9);
        assertEquals(4, g4.slots());
        assertTrue(Production.fits(g4, vf) && !Production.fits(g3, vf));
        assertTrue(Production.toolFactor(g4, lamps) < Production.toolFactor(g3, lamps), "the food tools' Tier IV step");
        assertEquals("Grow room", ProductionTest.recipe("raise-a-grow-room-to-iv").builds.kind);
        // the automated barn: half the care; cultured meat in its wing
        Production.Building p3 = pr.build("Pens", 3, "Stalls"), p4 = pr.build("Pens", 4, "Barn");
        assertEquals(1, Production.careFactor(p3), 1e-9);
        assertEquals(0.5, Production.careFactor(p4), 1e-9);
        assertTrue(Production.raises(ProductionTest.recipe("raise-stalls-to-iv")));
        Production.Recipe cm = ProductionTest.recipe("culture-meat");
        assertTrue(Production.fits(p4, cm) && !Production.fits(p3, cm));
        assertEquals(List.of(30, 10), List.of(cm.inputs.get(0).count, cm.makes.get(0).count), "3 portions in for 1 out");
    }

    /** The 145th (192: *"yes, build it"*; *"e-fuel should be in T3"*; Still IV merged into the Biochem lab IV): the flash kiln, e-fuel
     *  at the still's III drawing its 4 power every day of the run, the biochem lab doing the still's work. */
    @Test
    void theFlashKilnTheEFuelAndTheBiochemLabsStill() {
        Production pr = new Production();
        Production.Recipe flash = ProductionTest.recipe("flash-sinter-ceramics");
        assertEquals(List.of(4, 2), List.of(flash.makes.get(0).tier, flash.makes.get(0).count), "two Stone and glass IV");
        assertTrue(Production.fits(pr.build("Kiln", 4, "K4"), flash) && !Production.fits(pr.build("Kiln", 3, "K3"), flash));
        assertEquals(2, Production.KINDS.get("Kiln").power(4), 1e-9);
        assertEquals(0, Production.KINDS.get("Kiln").power(3), 1e-9);
        assertEquals("Kiln", ProductionTest.recipe("raise-a-kiln-to-iv").builds.kind);
        // e-fuel: a still of III, five days, its 4 power each of them (the run is never set aside)
        Production.Recipe ef = ProductionTest.recipe("make-e-fuel");
        assertEquals(List.of(3, 16), List.of(ef.makes.get(0).tier, ef.makes.get(0).count));
        assertEquals(List.of("E-fuel"), ef.makes.get(0).items);
        assertEquals(4, ef.power, 1e-9);
        Production.Building s2 = pr.build("Still", 2, "S2"), s3 = pr.build("Still", 3, "S3");
        assertTrue(Production.fits(s3, ef) && !Production.fits(s2, ef));
        assertFalse(Production.setsAside(s3, ef), "the unit stays busy its five days");
        Base base = new Base(null);
        base.addUnits("Water", 3, 1, 24);
        pr.known.add(ef.id);
        ProductionTest.Crew crew = new ProductionTest.Crew(ProductionTest.worker("C", "Chemistry", 60));
        s3.upkeepDone = 99;
        assertFalse(pr.start(s3, ef, 1, 1, crew).startsWith("! "));
        assertEquals(4, Production.jobPower(s3), 1e-9);
        assertTrue(Production.everyDay(s3, base), "its day drawn whether worked or not");
        assertTrue(Production.everyDay(s2, base) == false);
        // the Biochem lab IV does the still's work, faster (no Still IV)
        Production.Building bio = pr.build("Biochem lab", 4, "Bio");
        Production.Recipe spirit = ProductionTest.recipe("distil-spirit");
        assertTrue(Production.fits(bio, spirit) && Production.fits(bio, ef));
        assertTrue(Production.toolFactor(bio, spirit) < Production.toolFactor(s3, spirit));
    }
}
