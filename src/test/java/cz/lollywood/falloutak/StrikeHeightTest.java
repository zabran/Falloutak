package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;

import java.util.EnumMap;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 04d §1, TODO 32 (RULED 11-28 evening, Marek: *"good point for melee attacks from smaller creatures"*): a creature smaller than
 * the man reaches only the parts below its height (the real body's bands by height, ANSUR II); a man lying down is all within reach;
 * the Radmie (the radioactive adder) rears up to lunge at the whole body.
 */
class StrikeHeightTest extends MockGame {

    private static double sum(EnumMap<Rules.Part, Double> a) { return a.values().stream().mapToDouble(Double::doubleValue).sum(); }

    @Test
    void theBandsHoldThePartsAreasUpToTheirHeights() {
        for (int i = 0; i < 5; i++) {
            assertEquals(1, Rules.below(i, 1.0, false), 1e-9, "all of part " + i + " below the top of the head");
            if (i != 2) assertEquals(1, Rules.below(i, 1.0, true), 1e-9);
        }
        assertEquals(0, Rules.below(0, 0.8, false), 1e-9, "the head and neck start at the breastbone (0.82)");
        assertEquals(0, Rules.below(1, 0.48, false), 1e-9, "the torso starts at the crotch (0.48)");
        assertEquals(1, Rules.below(4, 0.49, false), 1e-9, "the leg ends there");
        assertEquals(0.78, Rules.below(4, 0.4, false), 0.01, "below 0.4 of the height: three quarters of a leg");
        assertEquals(0.04, Rules.below(3, 0.4, false), 0.01, "and the hanging hand's tips (from 0.35)");
        assertEquals(0, Rules.below(3, 0.35, false), 1e-9);
    }

    @Test
    void aDogsBiteFindsTheLegsAndTheHands() {
        double reach = Rules.reach(0.85 * 0.85, Battle.MAN_HEIGHT, 0, false);   // a feral dog: a wolf scaled 0.85
        assertEquals(0.40, reach, 0.01);
        EnumMap<Rules.Part, Double> a = Rules.strikeShares(0, false, false, reach);
        assertEquals(1, sum(a), 1e-9);
        assertEquals(0, a.get(Rules.Part.HEAD), 1e-9);
        assertEquals(0, a.get(Rules.Part.TORSO), 1e-9);
        assertEquals(0, a.get(Rules.Part.GROIN), 1e-9);
        assertTrue(a.get(Rules.Part.LEFT_LEG) + a.get(Rules.Part.LEFT_FOOT) > 0.45 && a.get(Rules.Part.RIGHT_LEG) + a.get(Rules.Part.RIGHT_FOOT) > 0.45, "the legs almost all of it");
        assertTrue(a.get(Rules.Part.LEFT_ARM) > 0 && a.get(Rules.Part.LEFT_ARM) < 0.05, "the hands a little");
        EnumMap<Rules.Part, Double> free = Rules.strikeShares(0, true, true, reach);
        assertEquals(a, free, "no chest within its reach: nothing for the reflex to shield");
        EnumMap<Rules.Part, Double> side = Rules.strikeShares(90, false, false, reach);
        assertEquals(0, side.get(Rules.Part.LEFT_LEG), 1e-9, "from his right the far leg stays hidden");
        assertTrue(side.get(Rules.Part.RIGHT_LEG) + side.get(Rules.Part.RIGHT_FOOT) > 0.9);
        assertEquals(0, side.get(Rules.Part.LEFT_FOOT), 1e-9, "nor its foot");
    }

    @Test
    void aWolfReachesTheGroinAndTheChestsBottom() {
        double reach = Rules.reach(0.85 * 1.1, Battle.MAN_HEIGHT, 0, false);
        EnumMap<Rules.Part, Double> a = Rules.strikeShares(0, false, false, reach);
        assertTrue(a.get(Rules.Part.GROIN) > 0 && a.get(Rules.Part.TORSO) > 0, "a wolf (0.52 of him) reaches over the crotch");
        assertEquals(0, a.get(Rules.Part.HEAD), 1e-9);
        EnumMap<Rules.Part, Double> rat = Rules.strikeShares(0, false, false, Rules.reach(0.3, Battle.MAN_HEIGHT, 0, false));
        assertEquals(1, rat.get(Rules.Part.LEFT_LEG) + rat.get(Rules.Part.RIGHT_LEG) + rat.get(Rules.Part.LEFT_FOOT) + rat.get(Rules.Part.RIGHT_FOOT), 1e-9, "a rat: the feet and the calves");
        assertTrue(rat.get(Rules.Part.LEFT_FOOT) > a.get(Rules.Part.LEFT_FOOT), "its bite finds the boot more often than a wolf's");
        EnumMap<Rules.Part, Double> floor = Rules.strikeShares(0, false, false, 0);
        assertEquals(1, sum(floor), 1e-9, "a strike from the floor still finds the feet");
    }

    @Test
    void theReachByTheStanceAndFromAbove() {
        assertTrue(Rules.reach(1.95, Battle.MAN_HEIGHT, 0, false) >= 1, "a man (a drowned's 1.95) or a bigger creature reaches all");
        assertEquals(Rules.strikeShares(0, true, false), Rules.strikeShares(0, true, false, 1.08), "over his height = the whole body");
        double dog = 0.85 * 0.85;
        assertEquals(dog / Battle.MAN_HEIGHT, Rules.reach(dog, Battle.MAN_HEIGHT, 1, false), 1e-9, "in his standing height: his kneel lowers his parts");
        java.util.EnumMap<Rules.Part, Double> kneel = Rules.strikeShares(0, false, false, dog / Battle.MAN_HEIGHT, 1);
        assertTrue(kneel.get(Rules.Part.TORSO) > 0.2, "a dog reaches a kneeling man's chest: " + kneel.get(Rules.Part.TORSO));
        assertEquals(0, kneel.get(Rules.Part.HEAD), 1e-9, "not yet his head (from 0.53)");
        assertEquals(1, Rules.reach(dog, Battle.MAN_HEIGHT, 2, false), 1e-9, "lying down, all of him is within reach");
        assertEquals(1, Rules.reach(0.6, Battle.MAN_HEIGHT, 0, true), 1e-9, "a creature that rears up");
        assertTrue(Arena.FOES.get("radmie").fromAbove(), "the Radmie, the radioactive adder, rears up and lunges at the whole body");
        assertFalse(Arena.FOES.get("dogs").fromAbove());
        assertFalse(Arena.FOES.get("raider-melee").fromAbove());
    }
}
