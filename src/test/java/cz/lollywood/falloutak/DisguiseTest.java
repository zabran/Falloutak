package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The 170th's disguises ({@link Disguise}, Lore `06b` §8b): the d20 SRD's opposed check at 5 % a point, the outfit, suspicion. */
class DisguiseTest {
    private static Character dressed(String... theirs) {
        Character c = Character.sample("Spy");
        for (String s : Character.ARMOUR_SLOTS) c.armour.put(s, new Character.Worn("Leather Armor", s, 100, "", "", 1));
        c.disguise = "raiders:kostelec";
        c.disguiseSlots.addAll(java.util.List.of(theirs));
        return c;
    }

    @Test
    void aWatchersChanceIsTheSrdsOpposedCheckOnOurScale() {
        assertEquals(0.05, Disguise.seenThrough(50, 60, 1, false, false, false), 1e-9, "50 − 30 − 25 = −5: the floor, 5 %");
        assertEquals(0.25, Disguise.seenThrough(50, 60, 1, true, false, false), 1e-9, "all know each other: +30 (friends or associates +6)");
        assertEquals(0.425, Disguise.seenThrough(50, 60, 0.5, false, true, true), 1e-9, "half an outfit −12.5, another species +10, suspicious +25");
        assertEquals(1, Disguise.seenThrough(50, 300, 0, false, false, false), 1e-9, "not in their clothes: no disguise at all (New Vegas)");
    }

    @Test
    void theOutfitNeedsTheirChestAndCountsItsPieces() {
        assertEquals(0, Disguise.outfit(dressed("Head", "Legs")), 1e-9, "their helmet and trousers, his own coat: not one of them");
        assertEquals(0.5, Disguise.outfit(dressed("Chest", "Head")), 1e-9);
        assertEquals(1, Disguise.outfit(dressed("Chest", "Head", "Legs", "Feet")), 1e-9);
        Character c = dressed("Chest", "Head");
        c.armour.remove("Head");
        assertEquals(0.25, Disguise.outfit(c), 1e-9, "only what he wears counts");
        c.disguise = "";
        assertEquals(0, Disguise.outfit(c), 1e-9);
    }

    @Test
    void caughtOnceTheyAreSuspiciousAWeek() {
        Character c = dressed("Chest");
        assertFalse(Disguise.suspicious(c, c.disguise, 10));
        Disguise.caught(c, c.disguise, 10);
        assertTrue(Disguise.suspicious(c, c.disguise, 17));
        assertFalse(Disguise.suspicious(c, c.disguise, 18));
        double sp = Disguise.spycraft(c);
        assertEquals(Disguise.seenThrough(50, sp, 0.25, false, false, true), Disguise.chance(c, 12, false), 1e-9, "+25 while suspicious");
        assertEquals(Disguise.seenThrough(50, sp, 0.25, false, false, false), Disguise.chance(c, 18, false), 1e-9);
    }
}
