package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 36-37 (RULED 11-29): a critical action is a check, a roll only below its need (*"for these critical things like medical etc., I
 * would allow to try it with lower skill level than required, but it then becomes a roll, which you may fail and fumble."*); surgery's
 * roll with its fumbles only below the need; the revival's need rising 7 % a minute; the jam just a check. Pure Java.
 */
class CriticalChecksTest {

    /** The worst dice: every nextInt(n) gives n − 1 (a d100 of 100). */
    static Random worst() { return new Random() { @Override public int nextInt(int bound) { return bound - 1; } }; }

    @Test
    void aCriticalActionIsSureAtItsNeedAndARollBelow() {
        assertEquals(100, Rules.criticalChance(75, 75), 1e-9);
        assertEquals(100, Rules.criticalChance(300, 75), 1e-9);
        assertEquals(50, Rules.criticalChance(50, 100), 1e-9, "half the need: half the chance");
        assertEquals(0, Rules.criticalChance(0, 100), 1e-9);
        assertTrue(Rules.sure(Rules.criticalChance(100, 100)));
        assertFalse(Rules.sure(Rules.criticalChance(99.9, 100)));
    }

    @Test
    void surgeryAtTheNeedNeverRollsBelowItRollsAndFumbles() {
        Character c = AirTest.human();
        int p0 = c.attrs(false)[Rules.P];
        // Cyber Eyes (the eyes, 0.8): Medicine 150 in a clinic with factory supplies = 120 ≥ 100, sure even on the worst dice
        String ok = Part3.surgery(c, new String[]{"surgery", "Cyber Eyes", "150", "clinic", "tier3", "IV"}, worst());
        assertTrue(ok.contains("sure (no roll)"), ok);
        assertTrue(ok.contains("SUCCESS"), ok);
        assertTrue(c.attrs(false)[Rules.P] > p0, "the test is not empty: the eyes are in");
        // Medicine 100 there = 80 < 100: a roll at 80 %, the worst dice fail it, the fumble table (d100 100 at Medicine 100 = minor)
        Character d = AirTest.human();
        int hp = d.hp;
        String no = Part3.surgery(d, new String[]{"surgery", "Cyber Eyes", "100", "clinic", "tier3", "IV"}, worst());
        assertTrue(no.contains("Medicine 125 needed here"), no);
        assertTrue(no.contains("a roll at 80"), no);
        assertTrue(no.contains("FAILED, minor"), no);
        assertTrue(d.hp < hp, "the minor failure's HP");
    }

    @Test
    void theRevivalsNeedRisesSevenPercentAMinute() {
        assertEquals(100, Rules.revivalNeed(0, 0, 1), 1e-9);
        assertEquals(107, Rules.revivalNeed(1, 0, 1), 1e-9);
        assertEquals(103, Rules.revivalNeed(0, 1, 1), 1e-9, "CPR: 3 % a minute");
        assertEquals(103.5, Rules.revivalNeed(2, 0, 4), 1e-9, "Coldvein's window × 4");
        assertTrue(Double.isInfinite(Rules.revivalNeed(15, 0, 1)), "past the window: final death");
        assertEquals(0, Rules.revivalChance(400, 1.5, 15, 0, 1), 1e-9, "no skill brings him back past it");
        // the sheet's command: Medicine 200 and a defibrillator at once = sure, even on the worst dice
        Character c = AirTest.human();
        String sure = Part3.revive(c, new String[]{"revive", "200", "0", "defibrillator"}, worst());
        assertTrue(sure.contains("sure (no roll)") && sure.contains("the heart beats again"), sure);
        // Medicine 100: 50 against 100, a roll; the worst dice fail it and (Medicine 100: the ridiculous counts as) a fumble: Pain +30
        Character d = AirTest.human();
        double pain = d.survival.getOrDefault(Rules.Stat.PAIN, 0.0);
        String f = Part3.revive(d, new String[]{"revive", "100", "0", "defibrillator"}, worst());
        assertTrue(f.contains("a roll at 50"), f);
        assertTrue(f.contains("FUMBLED"), f);
        assertEquals(Math.min(100, pain + 30), d.survival.get(Rules.Stat.PAIN), 1e-9);
        assertEquals("minor", Rules.revivalFailure(70, 50, 50));
        assertEquals("fumble", Rules.revivalFailure(71, 50, 50));
        assertEquals("ridiculous", Rules.revivalFailure(96, 50, 50));
        assertEquals("fumble", Rules.revivalFailure(96, 100, 50), "a trained hand's absurd one is only a fumble");
        // the 255th: *"The less competent, the worse consequences"*
        assertEquals("minor", Rules.revivalFailure(94, 50, 90), "just under the need hardly ever: 6 in a hundred");
        assertEquals("fumble", Rules.revivalFailure(95, 50, 90));
        assertEquals("fumble", Rules.revivalFailure(41, 0, 0), "knowing nothing, six in ten");
        assertEquals("ridiculous", Rules.revivalFailure(91, 0, 0));
        assertTrue(d.reviveFailed("minor").contains("the minute lost"));
    }

    @Test
    void theJamIsJustACheck() {
        assertEquals(50, Combat.jamNeed(0.75), "just under New Vegas's 75 %: 50");
        assertEquals(51, Combat.jamNeed(0.74));
        assertEquals(63, Combat.jamNeed(0.50));
        assertEquals(88, Combat.jamNeed(0.0), "a wreck");
        assertEquals(50, Combat.clearJam(40), "Crafting 40 clears the lightest");
        assertTrue(Combat.clearJam(116) >= Combat.jamNeed(0.0), "Crafting 116 clears any");
        assertTrue(Combat.clearJam(115) < Combat.jamNeed(0.0));
    }
}
