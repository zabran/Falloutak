package cz.lollywood.falloutak;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.EnumMap;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 04d §1 (TODO 29, RULED 11-28, Marek: *"option (a), but based by body area from this side. +arms should be more likely then chest if
 * ta least one arm is empty"*): an unaimed strike lands by the aiming model's boxes seen from the attacker's side; a free hand's arm
 * shields the chest.
 */
class StrikeTest extends MockGame {

    private static double sum(EnumMap<Rules.Part, Double> a) { return a.values().stream().mapToDouble(Double::doubleValue).sum(); }

    @Test
    void fromTheFrontTheModelsFrontArea() {
        EnumMap<Rules.Part, Double> a = Rules.strikeShares(0, false, false);
        assertEquals(1, sum(a), 1e-9);
        assertEquals(64 / 352.0, a.get(Rules.Part.HEAD), 1e-9);
        assertEquals(88 / 352.0, a.get(Rules.Part.TORSO), 1e-9);
        assertEquals(8 / 352.0, a.get(Rules.Part.GROIN), 1e-9);
        for (Rules.Part p : new Rules.Part[]{Rules.Part.LEFT_ARM, Rules.Part.RIGHT_ARM, Rules.Part.LEFT_LEG, Rules.Part.RIGHT_LEG})
            assertEquals(48 / 352.0, a.get(p), 1e-9, p.label);
        assertEquals(0, a.getOrDefault(Rules.Part.EYES, 0.0), 1e-9, "the eyes are an aimed shot's only");
    }

    @Test
    void fromTheSideTheNearLimbsAndTheHead() {
        EnumMap<Rules.Part, Double> right = Rules.strikeShares(90, true, true);
        assertEquals(0.4, right.get(Rules.Part.HEAD), 1e-9);
        assertEquals(0.3, right.get(Rules.Part.RIGHT_ARM), 1e-9, "the near arm hides the body's side");
        assertEquals(0.3, right.get(Rules.Part.RIGHT_LEG), 1e-9, "the near leg hides the far one");
        assertEquals(0, right.get(Rules.Part.TORSO), 1e-9);
        assertEquals(0, right.get(Rules.Part.LEFT_ARM), 1e-9);
        assertEquals(0, right.get(Rules.Part.GROIN), 1e-9);
        EnumMap<Rules.Part, Double> left = Rules.strikeShares(-90, false, false);
        assertEquals(0.3, left.get(Rules.Part.LEFT_ARM), 1e-9);
        assertEquals(0.3, left.get(Rules.Part.LEFT_LEG), 1e-9);
        assertEquals(0, left.get(Rules.Part.RIGHT_LEG), 1e-9);
        EnumMap<Rules.Part, Double> oblique = Rules.strikeShares(45, false, false);
        assertTrue(oblique.get(Rules.Part.RIGHT_ARM) > oblique.get(Rules.Part.LEFT_ARM) * 1.9, "the near arm twice the far one at 45 degrees");
        assertTrue(oblique.get(Rules.Part.TORSO) > 0 && oblique.get(Rules.Part.GROIN) > 0);
    }

    @Test
    void fromBehindNoGroinAndNoReflex() {
        EnumMap<Rules.Part, Double> back = Rules.strikeShares(180, true, true);
        assertEquals(0, back.get(Rules.Part.GROIN), 1e-9);
        assertEquals(96 / 352.0, back.get(Rules.Part.TORSO), 1e-9, "the hands cannot shield what he does not see");
        assertEquals(48 / 352.0, back.get(Rules.Part.LEFT_ARM), 1e-9);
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
        assertEquals(Rules.Part.RIGHT_LEG, Rules.strikePart(0, false, false, 0.999999), "the last share");
        assertEquals(Rules.Part.RIGHT_LEG, Rules.strikePart(90, false, false, 0.999999), "from his right: the near leg last");
        assertNotEquals(Rules.Part.TORSO, Rules.strikePart(90, false, false, 0.45), "from the side never the chest");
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
