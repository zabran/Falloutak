package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 160 (Marek 12-17, 94th: *"the price should be dynamic"*; 159: *"(a). Also, it still only helps to make the worse primers, not factory
 * primers. So while the cheapest ammo goes down, other types will go up."*): the rounds' worths by the years since day D
 * (`data/money.json`, `_tools/fallout_resources_sim.py --json`).
 */
class MoneyTest {

    private static int at(String row, double years) {
        Talks.loadWorths();
        Integer w = Talks.moneyWorth(row, years);
        assertNotNull(w, row + " in money.json");
        return w;
    }

    @Test
    void theMintBringsTheRemanDownToItsWorth() {
        assertTrue(at("Ammo|1|1", 1.5) > at("Ammo|1|1", 2) && at("Ammo|1|1", 2) > at("Ammo|1|1", 3) && at("Ammo|1|1", 3) > at("Ammo|1|1", 5),
                "the raiders mint the reman from year 1: it buys less each year");
        assertTrue(at("Ammo|1|1", 2) > 2 * Barter.ROUND, "at the start a round still buys several times its long-run worth: " + at("Ammo|1|1", 2));
        assertEquals(Barter.ROUND, at("Ammo|1|1", 5), 2, "by year 5 the money holds the long run's prices");
    }

    @Test
    void theRoundsTheMintCannotMakeRiseAgainstIt() {
        for (String row : new String[]{"Ammo|2|1", "Ammo|3|1", "Ammo|3|2"}) {
            double start = at(row, 2) / (double) at("Ammo|1|1", 2), later = at(row, 5) / (double) at("Ammo|1|1", 5);
            assertTrue(later > start && start > 1, row + ": against the reman " + start + " at the start, " + later + " at year 5");
        }
        assertTrue(at("Ammo|3|1", 5) > at("Ammo|2|1", 5) && at("Ammo|2|1", 5) > at("Ammo|1|1", 5), "the factory ball, the reload, the reman");
    }

    @Test
    void theWorldsClockPricesTheRoundsAndTheMoney() {
        double y = Travel.years();
        assertEquals(at("Ammo|1|1", y), Talks.value("Ammo", 1, 1), "Talks.value reads the table by the world's clock");
        assertEquals(Talks.value("Ammo", 1, 1), Barter.round(), "a price in 9 mm counts the reman's worth now");
        assertEquals(at("Ammo|3|1", y), Talks.value("Ammo", 3, 1));
        assertEquals(at("Ammo|1|1", 100), at("Ammo|1|1", 15), "beyond the table its last year");
    }
}
