package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A3 (Marek's 148th: *"test in fight scenerios the negative effects of various negative states and then rated the survival system by how
 * well they can prevert it and what it helps"*): the fight sim measures a bad state on the man as the battle's rules make it. Shot at, his
 * HP Max follows S + 2 E (by his mass: the ratio) less the stage's own, the HP his stage's chain took once already gone, his AC his
 * Agility (the HP taken is off his fight's HP, never a wound he starts with); shooting, his own S P E C I A L carry the stage (his AP by his Agility).
 */
class SurvivalStatesTest extends MockGame {

    @Test
    void aBadStateLowersTheShotMansHpAndAcAndTheShootersOwnAttributes() {
        Data.EffectRow deadly = Data.EFFECTS.get("Deadly Radiation Poisoning");
        assertNotNull(deadly);
        Arena.Foe f = Arena.FOES.get("raider");
        Battle.Target well = Arena.target(f, f.name(), new Random(1), new Random(1));
        Battle.Target t = Arena.target(f, f.name(), new Random(1), new Random(1));
        WorthSim s = new WorthSim();
        s.targetState = deadly.mods().clone();
        s.targetHp = new int[]{0, -20};   // Critical's 5 and Deadly's 15 taken once on the way
        s.inState(t, f);
        int[] a = WorthSim.shifted(well.a, deadly.mods());
        int max = Math.max(1, (int) Math.round(well.hpMax * (double) Rules.hpMax(a, f.templateHp()) / Rules.hpMax(well.a, f.templateHp())) - 20);
        assertEquals(max, t.hpMax);
        assertTrue(t.hpMax < well.hpMax, "Strength -4 and Endurance -3 take HP Max");
        assertEquals(t.hpMax, t.hp, "a whole man of fewer HP: a wound he started with would credit the attackers for not shooting");
        assertEquals(well.ac + deadly.mods()[Rules.A], t.ac, "his AC is his Agility");
        assertArrayEquals(a, t.a);

        WorthSim.Fighter balanced = WorthSim.FIGHTERS.get(0);
        s.meState = deadly.mods().clone();
        s.as(balanced);
        assertArrayEquals(WorthSim.shifted(balanced.a(), deadly.mods()), s.ME);
        assertTrue(Rules.ap(s.ME) < Rules.ap(balanced.a()), "Agility -5 costs him AP");
        s.meState = null;
        s.as(balanced);
        assertArrayEquals(balanced.a(), s.ME, "well again: his own");
    }

    @Test
    void everyStateTheSimMeasuresIsInTheEffects() {
        for (String st : WorthSim.STATES)
            assertTrue(Data.EFFECTS.containsKey(st) || Rules.GASES.containsKey(WorthSim.GAS_STATES.getOrDefault(st, "")), st);
        assertEquals(-20, Rules.GASES.get(WorthSim.GAS_STATES.get("In riot gas")).toHit(), "the riot gas's own to-hit on the man in it");
        assertEquals(1, WorthSim.shifted(new int[]{2, 1, 1, 1, 1, 1, 1}, new int[]{-6, 0, 0, 0, 0, 0, 0})[Rules.S], "never under 1");
    }
}
