package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The wound care (04c §2, RULED rounds 5-7; TODO 17, built 0.119.0): a wound is open for its first hour, its care moves its class on
 * the infection roll's ladder, the roll comes when the hour is over; vinegar on a wound infection; the drink cap (04 §3: by mouth at
 * most 1.25 l an hour).
 */
class WoundsTest {

    static Character body() {
        Character c = DiseasesTest.human();   // Luck 0: no Lucky Escape on the catching roll
        c.clock = 500;
        return c;
    }

    static Wounds.Wound last(Character c) { return c.openWounds.get(c.openWounds.size() - 1); }

    @Test
    void theHoursDiceStartQuietInEveryTest() {
        assertSame(QuietDice.QUIET, Hud.dice, "QuietDice is registered (junit-platform.properties, META-INF/services)");
    }

    @Test
    void aWoundWaitsItsFirstHourThenRolls() {
        Character c = body();
        Wounds.open(c, "gunshot", false);
        assertEquals(15, Wounds.pct(c, last(c)), 1e-9, "a gunshot 15 % (04b §4)");
        Wounds.hour(c, PoisonTest.fail());
        assertEquals(1, c.openWounds.size(), "still open in its first hour");
        c.clock += 1;
        Wounds.hour(c, new PoisonTest.Dice(99) { @Override public double nextDouble() { return 0.1; } });   // the roll 10 < 15
        assertTrue(c.openWounds.isEmpty());
        assertNotNull(Diseases.active(c, "Wound infection"), "rolled at the hour's end: caught");
        Character d = body();
        Wounds.open(d, "gunshot", false);
        Wounds.treat(d, 0, "irrigate", 0, 50, PoisonTest.fail());
        assertEquals(2, Wounds.pct(d, last(d)), 1e-9, "irrigated: one class better, a cut's 2 %");
        d.clock += 1;
        Wounds.hour(d, new PoisonTest.Dice(99) { @Override public double nextDouble() { return 0.1; } });
        assertNull(Diseases.active(d, "Wound infection"), "the same roll of 10 now misses (2 %)");
    }

    @Test
    void theAntisepticByItsStrength() {
        assertEquals(1, Wounds.strength(96), 1e-9);
        assertEquals(1, Wounds.strength(60), 1e-9);
        assertEquals(0.5, Wounds.strength(45), 1e-9, "slivovice: half a class");
        assertEquals(0, Wounds.strength(12), 1e-9, "wine: nothing");
        Character c = body();
        Wounds.open(c, "dirty", false);
        assertEquals(40, Wounds.pct(c, last(c)), 1e-9);
        Wounds.treat(c, 0, "antiseptic", 45, Double.NaN, PoisonTest.fail());
        assertEquals((40 + 15) / 2.0, Wounds.pct(c, last(c)), 1e-9, "half the way to a gunshot's 15 %");
        assertEquals(10, c.survival.get(Rules.Stat.PAIN), 1e-9, "it stings");
        assertTrue(Wounds.treat(c, 0, "antiseptic", 96, Double.NaN, PoisonTest.fail()).startsWith("!"), "once");
        Wounds.treat(c, 0, "irrigate", 0, Double.NaN, PoisonTest.fail());
        assertEquals((15 + 2) / 2.0, Wounds.pct(c, last(c)), 1e-9, "irrigated too: another class");
        // an operation's cut with full-strength antiseptic: no roll at all
        Character s = body();
        Wounds.open(s, "gunshot", true);
        assertTrue(Wounds.treat(s, 0, "antiseptic", 100, Double.NaN, PoisonTest.fail()).contains("no infection roll"));
        s.clock += 1;
        Wounds.hour(s, new PoisonTest.Dice(0) { @Override public double nextDouble() { return 0.0; } });
        assertNull(Diseases.active(s, "Wound infection"));
        assertTrue(s.openWounds.isEmpty());
    }

    @Test
    void theStitches() {
        Character c = body();
        Wounds.open(c, "dirty", false);
        assertTrue(Wounds.treat(c, 0, "sew", 0, 19, TryTest.at(100, 1)).startsWith("! the stitches do not hold"), "under Medicine 20 a roll");
        assertTrue(Wounds.treat(c, 0, "sew", 0, 20, PoisonTest.fail()).startsWith("! it was just tried: again in 15 minutes"));
        c.tries.clear();
        Wounds.treat(c, 0, "sew", 0, 20, PoisonTest.fail());
        assertEquals(60, Wounds.pct(c, last(c)), 1e-9, "a dirty wound sewn shut at once: one worse");
        Character d = body();
        Wounds.open(d, "cut", false);
        Wounds.treat(d, 0, "sew", 0, 30, PoisonTest.fail());
        assertEquals(2, Wounds.pct(d, last(d)), 1e-9, "a clean one: no worse");
        assertEquals(1, d.other("healing_rate"), 1e-9, "and it heals faster: the healing rate +1");
        Character e = body();   // cleaned first, then sewn: no longer dirty
        Wounds.open(e, "dirty", false);
        Wounds.treat(e, 0, "irrigate", 0, 30, PoisonTest.fail());
        Wounds.treat(e, 0, "sew", 0, 30, PoisonTest.fail());
        assertEquals(15, Wounds.pct(e, last(e)), 1e-9);
        assertEquals(1, e.other("healing_rate"), 1e-9);
        e.unwashedDays = 8;
        assertEquals(30, Wounds.pct(e, last(e)), 1e-9, "Filthy doubles it (04b round 9)");
    }

    @Test
    void vinegarOnAWoundInfection() {
        Diseases.Disease d = Diseases.ALL.get("Wound infection");
        assertEquals(0.8, d.acts().get("vinegar").x(), 1e-9);
        Character c = body();
        Diseases.infect(c, d, PoisonTest.fail());
        Diseases.Case k = Diseases.active(c, "Wound infection");
        k.incubation = 0;
        k.stage = 0;
        assertTrue(Diseases.actions(d, k).contains("vinegar"));
        assertTrue(Diseases.treat(c, "Wound infection", "vinegar", "", 1).contains("green pus"));
    }

    @Test
    void byMouthAtMostOneAndAQuarterLitresAnHour() {
        Character c = body();
        c.survival.put(Rules.Stat.WATER, 0.5 * c.max(Rules.Stat.WATER));
        assertFalse(Meals.drink(c, 3, "Purified water", PoisonTest.fail()).startsWith("!"));
        String r = Meals.drink(c, 3, "Purified water", PoisonTest.fail());
        assertTrue(r.startsWith("!") && r.contains("48 min"), r);
        c.clock += 0.5;
        assertTrue(Meals.drink(c, 3, "Purified water", PoisonTest.fail()).contains("18 min"));
        c.clock += 0.3;
        assertFalse(Meals.drink(c, 3, "Purified water", PoisonTest.fail()).startsWith("!"), "48 minutes later: a litre again (1.25 l an hour)");
    }
}
