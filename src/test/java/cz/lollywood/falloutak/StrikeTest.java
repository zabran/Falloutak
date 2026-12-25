package cz.lollywood.falloutak;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.EnumMap;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 04d §1 (TODO 29 and 31, RULED 11-28, Marek: *"option (a), but based by body area from this side. +arms should be more likely then
 * chest if ta least one arm is empty"*; 11-28 evening: *"use real body proportion and not the MC ones"*): an unaimed strike or shot
 * lands by the real body's projected area (ANSUR II) seen from the attacker's side; a free hand's arm shields the chest.
 */
class StrikeTest extends MockGame {

    private static double sum(EnumMap<Rules.Part, Double> a) { return a.values().stream().mapToDouble(Double::doubleValue).sum(); }

    private static final double FRONT = 363 + 1732 + 72 + 2 * 669 + 2 * 1002, SIDE = 437 + 794 + 760 + 1099;

    @Test
    void fromTheFrontTheRealBodysFrontArea() {
        assertEquals(5509, FRONT, 1e-9, "a standing adult's front: 0.55 m2 (the literature: about 0.5-0.6)");
        EnumMap<Rules.Part, Double> a = Rules.strikeShares(0, false, false);
        assertEquals(1, sum(a), 1e-9);
        assertEquals(363 / FRONT, a.get(Rules.Part.HEAD), 1e-9);
        assertTrue(a.get(Rules.Part.HEAD) < 0.07, "the head 7 %, not Minecraft's 18 %");
        assertEquals(1732 / FRONT, a.get(Rules.Part.TORSO), 1e-9);
        assertEquals(72 / FRONT, a.get(Rules.Part.GROIN), 1e-9);
        for (Rules.Part p : new Rules.Part[]{Rules.Part.LEFT_ARM, Rules.Part.RIGHT_ARM})
            assertEquals(669 / FRONT, a.get(p), 1e-9, p.label);
        for (Rules.Part[] p : new Rules.Part[][]{{Rules.Part.LEFT_LEG, Rules.Part.LEFT_FOOT}, {Rules.Part.RIGHT_LEG, Rules.Part.RIGHT_FOOT}}) {
            assertEquals(1002 / FRONT, a.get(p[0]) + a.get(p[1]), 1e-9, p[0].label + " with its foot");
            assertEquals(0.136, a.get(p[1]) * FRONT / 1002, 0.005, "TODO 123: under the boot's top 14 % of the leg from the front");
        }
        assertEquals(0, a.getOrDefault(Rules.Part.EYES, 0.0), 1e-9, "the eyes are an aimed shot's only");
    }

    @Test
    void fromTheSideTheNearLimbsTheTorsoAndTheHead() {
        EnumMap<Rules.Part, Double> right = Rules.strikeShares(90, true, true);
        assertEquals(437 / SIDE, right.get(Rules.Part.HEAD), 1e-9);
        assertTrue(right.get(Rules.Part.HEAD) < 0.15, "the head 14 % from the side, not 40 %");
        assertEquals(760 / SIDE, right.get(Rules.Part.RIGHT_ARM), 1e-9, "the near arm");
        assertEquals(1099 / SIDE, right.get(Rules.Part.RIGHT_LEG) + right.get(Rules.Part.RIGHT_FOOT), 1e-9, "the near leg hides the far one");
        assertEquals(0.213, right.get(Rules.Part.RIGHT_FOOT) * SIDE / 1099, 0.005, "from the side the foot's length: 21 %, his 1/5");
        assertEquals(0, right.get(Rules.Part.LEFT_FOOT), 1e-9);
        assertEquals(794 / SIDE, right.get(Rules.Part.TORSO), 1e-9, "the torso's side less where the near arm hangs");
        assertEquals(0, right.get(Rules.Part.LEFT_ARM), 1e-9, "the torso hides the far arm");
        assertEquals(0, right.get(Rules.Part.GROIN), 1e-9);
        EnumMap<Rules.Part, Double> left = Rules.strikeShares(-90, false, false);
        assertEquals(760 / SIDE, left.get(Rules.Part.LEFT_ARM), 1e-9);
        assertEquals(1099 / SIDE, left.get(Rules.Part.LEFT_LEG) + left.get(Rules.Part.LEFT_FOOT), 1e-9);
        assertEquals(0, left.get(Rules.Part.RIGHT_LEG), 1e-9);
        EnumMap<Rules.Part, Double> oblique = Rules.strikeShares(45, false, false);
        assertTrue(oblique.get(Rules.Part.RIGHT_ARM) > oblique.get(Rules.Part.LEFT_ARM) * 1.9, "the near arm twice the far one at 45 degrees");
        assertTrue(oblique.get(Rules.Part.TORSO) > 0 && oblique.get(Rules.Part.GROIN) > 0);
    }

    @Test
    void fromBehindNoGroinAndNoReflex() {
        EnumMap<Rules.Part, Double> back = Rules.strikeShares(180, true, true);
        assertEquals(0, back.get(Rules.Part.GROIN), 1e-9);
        assertEquals((1732 + 72) / FRONT, back.get(Rules.Part.TORSO), 1e-9, "the buttocks are the torso's; the hands cannot shield what he does not see");
        assertEquals(669 / FRONT, back.get(Rules.Part.LEFT_ARM), 1e-9);
    }

    @Test
    void aFreeHandsArmIsMoreLikelyThanTheChest() {
        EnumMap<Rules.Part, Double> none = Rules.strikeShares(0, false, false);
        EnumMap<Rules.Part, Double> one = Rules.strikeShares(0, false, true);
        assertTrue(one.get(Rules.Part.RIGHT_ARM) > one.get(Rules.Part.TORSO), "one free arm already beats the chest");
        assertEquals(none.get(Rules.Part.TORSO) * (1 - Rules.REFLEX), one.get(Rules.Part.TORSO), 1e-9);
        assertEquals(none.get(Rules.Part.LEFT_ARM), one.get(Rules.Part.LEFT_ARM), 1e-9, "the busy hand's arm as it was");
        EnumMap<Rules.Part, Double> both = Rules.strikeShares(0, true, true);
        assertEquals(none.get(Rules.Part.TORSO) * (1 - 2 * Rules.REFLEX), both.get(Rules.Part.TORSO), 1e-9);
        assertEquals(none.get(Rules.Part.HEAD), both.get(Rules.Part.HEAD), 1e-9, "the head and the groin keep theirs");
        assertEquals(none.get(Rules.Part.GROIN), both.get(Rules.Part.GROIN), 1e-9);
        assertEquals(1, sum(both), 1e-9);
    }

    @Test
    void theRollWalksTheSharesInOrder() {
        EnumMap<Rules.Part, Double> a = Rules.strikeShares(0, false, false);
        assertEquals(Rules.Part.HEAD, Rules.strikePart(0, false, false, 0.0), "the first share, the head (the enum's order)");
        assertEquals(Rules.Part.HEAD, Rules.strikePart(0, false, false, a.get(Rules.Part.HEAD) - 1e-6));
        assertEquals(Rules.Part.TORSO, Rules.strikePart(0, false, false, a.get(Rules.Part.HEAD) + 1e-6));
        assertEquals(Rules.Part.RIGHT_FOOT, Rules.strikePart(0, false, false, 0.999999), "the last share");
        assertEquals(Rules.Part.RIGHT_FOOT, Rules.strikePart(90, false, false, 0.999999), "from his right: the near foot last");
        assertEquals(Rules.Part.TORSO, Rules.strikePart(90, false, false, 0.2), "from the side: past the head (14 %), the torso");
    }

    @Test
    void theBearingIsFromWhereHeFaces() {
        // yaw 0 faces +z; facing +z his right hand points to -x
        assertEquals(0, Rules.bearing(0, 0, 0, 0, 5), 1e-9);
        assertEquals(90, Rules.bearing(0, 0, 0, -5, 0), 1e-9);
        assertEquals(-90, Rules.bearing(0, 0, 0, 5, 0), 1e-9);
        assertEquals(180, Math.abs(Rules.bearing(0, 0, 0, 0, -5)), 1e-9);
        assertEquals(0, Rules.bearing(90, 0, 0, -5, 0), 1e-9, "yaw 90 faces -x");
        assertEquals(90, Rules.bearing(90, 0, 0, 0, -5), 1e-9, "and his right is then -z");
    }

    @Test
    void theHandsHeFreeHasForTheReflex() {
        PlayerMock p = server.addPlayer();
        Battle.State s = new Battle.State();
        boolean[] f = plugin.battle.freeHands(p, s);
        assertTrue(f[0] && f[1], "both hands empty");
        p.getInventory().setItemInMainHand(new ItemStack(Material.IRON_SWORD));
        f = plugin.battle.freeHands(p, s);
        assertTrue(f[0] && !f[1], "the main (right) hand holds a blade");
        s.shield = "Riot shield";
        f = plugin.battle.freeHands(p, s);
        assertFalse(f[0] || f[1], "the off hand holds the shield");
        s.wall = new Battle.Wall(0, 64, 1, 0f);
        assertTrue(plugin.battle.freeHands(p, s)[0], "a pavise set down frees the hand");
        s.shield = null;
        s.wall = null;
        p.getInventory().setItemInMainHand(null);
        s.armCrippled = true;
        f = plugin.battle.freeHands(p, s);
        assertTrue(f[1] && !f[0], "a crippled arm: one free hand fewer, the off hand's first");
    }
}
