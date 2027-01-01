package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A10, the animals' water (the 124th, Marek 12-19: *"Seriously expensive in water, in that case. We should resolve each animal needs
 * separately"*): each head drinks its row's litres a day, the pens (the gene pens the genetically modified) draw their herd's; a day the
 * store cannot water them counts as their care missed.
 */
class AnimalWaterTest {

    @Test
    void eachHeadDrinksItsRowsWaterAndThePensDrawTheHerds() {
        Base base = new Base(null);
        base.addUnits("Livestock", 3, 2, 10);    // the big stock: a pig, a cow, a horse as one, 29 l
        base.addUnits("Livestock", 3, 1, 20);    // goats and game, 7 l
        base.addUnits("Livestock", 2, 1, 100);   // hens and rabbits, 0.3 l
        base.addUnits("Livestock", 4, 1, 4);     // the escapees, the gene pens' (1 l)
        base.addUnits("Livestock", 4, 2, 3);     // giant bee colonies drink outside
        assertEquals(10 * 29 + 20 * 7 + 100 * 0.3, Production.herdWater(base, "Pens"), 1e-9);
        assertEquals(4 * 1.0, Production.herdWater(base, Production.GENE_PENS), 1e-9);
        assertTrue(Production.headWater(3, 2) > 4 * Production.headWater(3, 1), "a cow drinks far more than a goat");
        Production pr = new Production();
        Production.Building a = pr.build("Pens", 2, "Shed"), b = pr.build("Pens", 3, "Stalls");
        assertEquals(230, pr.herdShare(a, base), 1e-9, "the herd split over the two pens");
        assertEquals(0, pr.herdShare(pr.build("Workbench", 1, "Bench"), base), 1e-9);
        assertNotNull(b);
    }

    /** The weather's (0.388.0): over 25 °C they drink twice as much, and the store's water shows it. */
    @Test
    void onAHotDayTheyDrinkTwiceAsMuch() {
        Base base = new Base(null);
        base.addUnits("Livestock", 3, 2, 10);
        Production pr = new Production();
        Production.Building a = pr.build("Pens", 2, "Shed");
        double before = Travel.air;
        try {
            Travel.air = 25;
            assertEquals(290, pr.herdShare(a, base), 1e-9, "a warm day is no hot one");
            Travel.air = 31;
            assertEquals(580, pr.herdShare(a, base), 1e-9);
        } finally { Travel.air = before; }
    }

    @Test
    void aDayWithoutWaterIsTheirCareMissed() {
        Base base = new Base(null);
        base.addUnits("Livestock", 3, 2, 4);
        Production pr = new Production();
        Production.Building pens = pr.build("Pens", 3, "Stalls");
        pens.careNeed = 14;
        pens.careDone = 14;   // every hour of care given
        pens.darkDays = 3;    // but three days the store had no water for them
        List<String> out = new java.util.ArrayList<>();
        pr.careWeek(pens, base, out);
        assertEquals(3 / 7.0, pens.careShort, 1e-9);
        assertEquals(0, pens.darkDays, "counted afresh each week");
        assertTrue(out.stream().anyMatch(x -> x.contains("3 days without water")), out.toString());
    }

    /** The 160th (206 (a)): every head eats its day, the grazers only the indoor share of the season; the store short, the care missed. */
    @Test
    void eachHeadEatsItsDayFromTheStoreTheGrazersInWinter() {
        Base base = new Base(null);
        base.addUnits("Livestock", 3, 2, 2);   // two of the big stock: grazers
        base.addUnits("Livestock", 2, 2, 2);   // two dogs: all year
        double winter = Production.herdFeed(base, "Pens", 0), summer = Production.herdFeed(base, "Pens", 2);
        assertEquals(2 * 17.8 + 2 * 2.1, winter, 1e-9);
        assertEquals(2 * 2.1, summer, 1e-9, "in summer the big stock grazes, the dogs still eat");
        assertEquals(2 * 17.8 * 2 / 3 + 2 * 2.1, Production.herdFeed(base, "Pens", 1), 1e-9, "spring: March and April indoors");
        Production pr = new Production();
        Production.Building pens = pr.build("Pens", 3, "Stalls");
        base.addUnits("Food", 1, 1, 100);
        int season = Travel.season;
        try {
            Travel.season = 0;
            List<String> out = new java.util.ArrayList<>();
            pr.feedHerds(base, out);
            assertEquals(100 - 39, base.count("Food", 1, 0), "a winter day: 39.8 portions, the fraction carried");
            assertEquals(0, pens.hungryDays, 1e-9);
            base.takeUnits("Food", 1, 0, base.count("Food", 1, 0));
            pr.feedHerds(base, out);
            assertEquals(1, pens.hungryDays, 1e-9, "nothing in the store: a whole day's feed missed");
            assertTrue(out.stream().anyMatch(x -> x.contains("fodder short")), out.toString());
        } finally { Travel.season = season; }
    }

    @Test
    void aPensHoldsItsFloorsHeadsTheRestMissTheirCare() {
        Base base = new Base(null);
        Production pr = new Production();
        Production.Building pens = pr.build("Pens", 3, "Stalls");
        base.addUnits("Livestock", 3, 2, 9);   // 9 x 6.75 m2 = 60.75 of 62.5: room for all
        assertArrayEquals(new double[]{60.75, 62.5}, pr.herdSpace(base, "Pens"), 1e-9);
        base.addUnits("Livestock", 3, 2, 9);   // 18 heads, 121.5 m2 needed
        pens.careNeed = 14;
        pens.careDone = 14;
        List<String> out = new java.util.ArrayList<>();
        pr.careWeek(pens, base, out);
        assertEquals(1 - 62.5 / 121.5, pens.careShort, 1e-9, "the share without room");
        assertTrue(out.stream().anyMatch(x -> x.contains("without room")), out.toString());
        assertEquals(0, Production.HEAD_M2[4][3], 1e-9, "the free-ranging geese take no pens' floor");
    }

    @Test
    void theSmallAnimalsLiveOnLevels() {
        Base base = new Base(null);
        Production pr = new Production();
        pr.build("Pens", 2, "Shed");
        base.addUnits("Livestock", 2, 1, 300);   // hens and rabbits on levels: 300 x 0.2 = 60 m2 of the shed's 62.5
        assertArrayEquals(new double[]{60, 62.5}, pr.herdSpace(base, "Pens"), 1e-9);
        assertEquals((0.11 / 2 + 0.7 / 2) / 2, Production.HEAD_M2[2][1], 0.01, "hens on 18 a m2 of floor, does on two tiers (the 161st)");
        assertTrue(Production.HEAD_M2[1][1] < 0.025, "a dovecote's or a rack's floor under a rat's one-level cage");
    }
}
