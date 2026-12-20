package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 0.61.0, `09b` round 6 (Marek 11-22: *"Salt for livestock, and the salt-water cell's chlorine and lye: build them?" - yes*):
 * the salt lick is an optional EXTRA on the breeding (it speeds the job, never blocks it); goats and pigs in stalls (Pens III); the
 * card Chlor-alkali splits brine into bleach and lye, and bleach makes water safe without fuel. Also: a stopped job gives a named
 * input back to its own row (salt R2), not to rarity 1.
 */
class SaltLivestockTest {
    static ProductionTest.Crew crew(String skill) {
        return new ProductionTest.Crew(ProductionTest.worker("A", skill, 40));
    }

    @Test
    void theRabbitsBreedWithoutSaltAndALickIsTakenFromTheSaltRowOnly() {
        Production pr = new Production();
        Production.Building pens = pr.build("Pens", 2, "P");
        Base base = new Base(null);
        base.addUnits("Livestock", 2, 1, 2);
        base.addUnits("Food", 1, 1, 50);   // 88th: the young's fodder (152 (a))
        base.addUnits("Chemicals", 1, 1, 4, List.of("Lye"));        // lye is no salt lick
        Production.Recipe breed = ProductionTest.recipe("breed-rabbits");
        assertTrue(Production.inputsText(breed).contains("extra: 1 Salt"), Production.inputsText(breed));
        pr.start(pens, breed, 1, 1, crew("Biology"));
        assertNull(pr.takeInputs(pens, breed, base, 0), "no salt: the job still runs");
        assertFalse(pens.job.extra);
        assertEquals(4, base.count("Chemicals", 1, 1), "the lye untouched");
        // with a sack of salt brought in, the next run takes one unit of the R2 row as its lick
        base.addUnits("Livestock", 2, 1, 2);
        base.addUnits("Food", 1, 1, 50);   // 88th: the young's fodder (152 (a))
        base.putThing("Chemicals", 1, 2, "Salt", 2);
        Production.Building pens2 = pr.build("Pens", 2, "P2");
        pr.start(pens2, breed, 1, 1, crew("Biology"));
        assertNull(pr.takeInputs(pens2, breed, base, 0));
        assertTrue(pens2.job.extra);
        assertEquals(1, base.count("Chemicals", 1, 2));
        assertEquals(4, base.count("Chemicals", 1, 1));
    }

    @Test
    void anUnlockedButEmptySaltRowLeavesTheLickOut() {
        Production pr = new Production();
        Production.Building pens = pr.build("Pens", 2, "P");
        Base base = new Base(null);
        base.unlocked.add("Salt");
        base.addUnits("Livestock", 2, 1, 2);
        base.addUnits("Food", 1, 1, 50);   // 88th: the young's fodder (152 (a))
        Production.Recipe breed = ProductionTest.recipe("breed-rabbits");
        pr.start(pens, breed, 1, 1, crew("Biology"));
        assertNull(pr.takeInputs(pens, breed, base, 0));
        assertFalse(pens.job.extra);
    }

    /** RULED 12-08 (4) (OPEN 84 (a): *"pig and cattle R2"*), `07c` §1: the goats in a shed, the big stock (pigs, cattle) in the stalls. */
    @Test
    void goatsLiveInAShedAndTheBigStockInStalls() {
        Production.Recipe goats = ProductionTest.recipe("breed-goats");
        assertEquals("Pens", goats.building);
        assertEquals(2, goats.tier, "an animal's tier is its genes', not the building's (12-08 (3))");
        assertEquals(List.of("Goats"), goats.makes.get(0).items);
        assertEquals(3, goats.makes.get(0).tier);
        Production.Recipe big = ProductionTest.recipe("breed-the-big-stock");
        assertEquals(2, big.tier, "the building round (86th): pigs and cattle in pens too, never gated by the stalls");
        Production pr = new Production();
        assertTrue(Production.toolFactor(pr.build("Pens", 3, "Stalls"), big) < 1.0 / 7, "the stalls care for them ~7x faster (a barn's machines)");
        assertEquals(1.0, Production.toolFactor(pr.build("Pens", 2, "Pens"), big), 1e-9);
        assertEquals(List.of("Pigs", "Cattle"), big.makes.get(0).items);
        assertTrue(big.inputs.stream().anyMatch(t -> t.type.equals("Livestock") && t.tier == 3 && t.rarity == 2), "the big stock's row, R2");
        Production.Recipe stalls = ProductionTest.recipe("build-stalls");
        assertEquals("Pens", stalls.builds.kind);
        assertEquals(3, stalls.builds.tier);
        Production.Recipe milk = ProductionTest.recipe("milk-the-goats");
        assertTrue(milk.inputs.stream().anyMatch(t -> t.tool && t.type.equals("Livestock") && t.tier == 3), "the goats are kept");
        assertEquals(List.of("Goat milk"), milk.makes.get(0).items);
        Production.Recipe cows = ProductionTest.recipe("milk-the-cows");
        assertTrue(cows.inputs.stream().anyMatch(t -> t.tool && t.rarity == 2 && t.items.contains("Cattle")), "the cows are kept");
        assertTrue(cows.makes.get(0).count > milk.makes.get(0).count, "a cow's milk several times a goat's");
        // the rows: goats III R1, pigs and cattle III R2, Tier IV only the genetically modified
        for (Object[] w : new Object[][]{{"Goats", 3, 1}, {"Pigs", 3, 2}, {"Cattle", 3, 2}, {"Giant bee colony", 4, 2}, {"Guard geese", 4, 3}}) {
            Production.Named n = Production.TYPES.get("Livestock").items.stream().filter(x -> x.name.equals(w[0])).findFirst().orElseThrow();
            assertEquals(w[1], n.tier, (String) w[0]);
            assertEquals(w[2], n.rarity, (String) w[0]);
        }
        // 12-08 (7): Tier IV R1 holds only the Pirates' escapees tamed (genetically modified)
        assertTrue(Production.TYPES.get("Livestock").items.stream().filter(x -> x.tier == 4 && x.rarity == 1)
                .allMatch(x -> Taming.INTO.values().stream().anyMatch(i -> i.name().equals(x.name))), "only the tamed escapees");
        // an old save's job runs the new way
        assertSame(goats, Production.recipe("breed-goats-and-pigs"));
        assertNull(Production.RECIPES.get("breed-goats-and-pigs"));
        // the slaughter by the row: the big stock's head about a pig's and a cow's mean
        assertEquals(450, ProductionTest.recipe("slaughter-big-stock").makes.get(0).count);
    }

    /** RULED 12-08 (3)-(4), `07c` §1: the pens' care by the head count; missed: fewer young, a second week losses. */
    @Test
    void thePensCareForTheirAnimalsOrLoseThem() {
        Base base = new Base(null);
        base.addUnits("Livestock", 3, 1, 10);   // 10 goats: 2 h a day
        base.addUnits("Livestock", 1, 1, 5);    // caught rats: no care
        assertEquals(2.0, Production.careDay(base), 1e-9);
        Production pr = new Production();
        Production.Building pens = pr.build("Pens", 2, "Shed");
        pens.careNeed = 14;
        // the care done: nothing short (the control)
        pens.careDone = pens.careNeed;
        List<String> out = new java.util.ArrayList<>();
        pr.careWeek(pens, base, out);
        assertEquals(0, pens.careShort, 1e-9);
        assertTrue(out.isEmpty());
        // none done: fewer young, nobody dies yet
        pens.careDone = 0;
        pr.careWeek(pens, base, out);
        assertEquals(1, pens.careShort, 1e-9);
        assertEquals(10, base.count("Livestock", 3, 1), "a first week: fewer young only");
        // a second week: a tenth of the uncared die; the caught rats need no care
        pr.careWeek(pens, base, out);
        assertEquals(9, base.count("Livestock", 3, 1));
        assertEquals(5, base.count("Livestock", 1, 1));
        assertTrue(out.stream().anyMatch(x -> x.contains("1 died")), out.toString());
    }

    @Test
    void splitBrineMakesBleachAndLyeOnlyOnceTheCardIsKnown() {
        Production.Recipe split = ProductionTest.recipe("split-brine");
        assertEquals("research", split.known);
        assertEquals("Chlor-alkali", split.research);
        assertTrue(Production.inputsText(split).contains("1 Salt (Chemicals I R2)"), Production.inputsText(split));
        Production.Ttr bleach = split.makes.stream().filter(t -> t.tier == 2).findFirst().orElseThrow();
        Production.Ttr lye = split.makes.stream().filter(t -> t.tier == 1).findFirst().orElseThrow();
        assertEquals(List.of("Bleach"), bleach.items);
        assertEquals(List.of("Lye"), lye.items);
        Production pr = new Production();
        Base base = new Base(null);
        base.knownMaker = pr::makesNamed;
        assertFalse(base.unlockedName("Bleach"), "bleach opens with the card");
        pr.known.add(split.id);
        assertTrue(base.unlockedName("Bleach"));
    }

    @Test
    void bleachMakesWaterSafeWithoutFuel() {
        Production pr = new Production();
        Production.Building k = pr.build("Kitchen", 2, "K");
        Base base = new Base(null);
        base.knownMaker = pr::makesNamed;
        Production.Recipe chl = ProductionTest.recipe("chlorinate-water");
        pr.known.add(chl.id);
        pr.known.add(ProductionTest.recipe("split-brine").id);
        base.addUnits("Water", 1, 1, 500);
        pr.start(k, chl, 1, 1, crew("Chemistry"));
        String miss = pr.takeInputs(k, chl, base, 0);
        assertNotNull(miss, "no bleach in the store");
        base.addUnits("Chemicals", 2, 1, 5, List.of("Bleach"));   // 98: 1 kg in 0.2 kg units
        assertNull(pr.takeInputs(k, chl, base, 0));
        assertEquals(0, base.count("Water", 1, 0));
        assertEquals(0, base.count("Chemicals", 2, 0));
        assertEquals(List.of("Chlorinated water"), chl.makes.get(0).items);
    }

    @Test
    void aStoppedJobGivesTheSaltBackToTheSaltRow() {
        Production pr = new Production();
        Production.Building k = pr.build("Kitchen", 3, "K");
        Base base = new Base(null);
        base.addUnits("Food", 3, 1, 20);
        base.addUnits("Water", 3, 1, 1);
        base.putThing("Chemicals", 1, 2, "Salt", 1);
        ProductionTest.Crew c = crew("Survival");
        Production.Recipe jerky = ProductionTest.recipe("salt-meat-in-brine");
        pr.start(k, jerky, 1, 1, c);
        assertNull(pr.takeInputs(k, jerky, base, 0));
        assertEquals(0, base.count("Chemicals", 1, 2));
        assertTrue(pr.stop(k, c, base).contains("stopped"));
        assertEquals(1, base.count("Chemicals", 1, 2), "back in the salt row");
        assertEquals(0, base.count("Chemicals", 1, 1), "not into the lye and vinegar row");
    }

    @Test
    void theChlorAlkaliCardHasItsEureka() {
        assertTrue(Research.CARDS.containsKey("chlor-alkali"), "the card exists: " + Research.CARDS.keySet());
        assertNotNull(Research.CARDS.get("chlor-alkali").eureka);
    }
    /** RULED 12-08 (6): the free-ranging small stock above ground loses a share to the night's predators unless a coop or pens shut it in. */
    @Test
    void theCoopShutsTheFreeRangersInForTheNight() {
        Production.Recipe coop = ProductionTest.recipe("build-a-coop");
        assertEquals("Coop", coop.builds.kind);
        assertEquals(2, coop.builds.tier, "a simple Tier II pen");
        assertTrue(Production.KINDS.containsKey("Coop"));
        Production open = new Production();
        open.aboveGround = true;
        Base hens = new Base(null);
        hens.addUnits("Livestock", 2, 1, 100);
        open.advance(24 * 3, 0, hens, new ProductionTest.Crew(), 0);
        assertEquals(99, hens.count("Livestock", 2, 1), "0.4 a night of 100: one taken on the third night");
        // the controls: shut in a coop; or the base still underground
        Production shut = new Production();
        shut.aboveGround = true;
        shut.build("Coop", 2, "Coop");
        Base safe = new Base(null);
        safe.addUnits("Livestock", 2, 1, 100);
        shut.advance(24 * 3, 0, safe, new ProductionTest.Crew(), 0);
        assertEquals(100, safe.count("Livestock", 2, 1));
        Production under = new Production();
        Base below = new Base(null);
        below.addUnits("Livestock", 2, 1, 100);
        under.advance(24 * 3, 0, below, new ProductionTest.Crew(), 0);
        assertEquals(100, below.count("Livestock", 2, 1), "underground: no predators");
    }
}
