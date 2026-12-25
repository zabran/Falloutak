package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;

import java.util.EnumMap;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 04d §1 (RULED 11-28 evening, Marek: *"I think it should hit all parts with the direction-ration"*): a blast strikes every part
 * at once, each by its share of the body seen from the burst, through its own piece; the eight directions as the shield's.
 */
class BlastTest extends MockGame {

    private static final double RAW = 30;

    /** A set with every piece (head, chest, legs) and some Normal DT and DR. */
    private static Data.Armour fullSet() {
        for (Data.Armour a : Data.ARMOUR.values())
            if (a.pieces().containsAll(java.util.List.of("Head", "Chest", "Legs")) && a.dt("Normal") >= 2 && a.dr("Normal") >= 10 && !a.powerArmour()) return a;
        throw new AssertionError("no full set");
    }

    private static Character wearing(Data.Armour a, String... slots) {
        Character c = DiseasesTest.human();
        for (String s : slots) c.armour.put(s, new Character.Worn(a.name(), s, 100));
        return c;
    }

    private static int oldChestOnly(Character c) {
        return Combat.damage(RAW, 1, 0, 0, c.dtAt(Rules.Part.TORSO, "Normal"), c.drAt(Rules.Part.TORSO, "Normal"), false);
    }

    @Test
    void evenArmourGivesWhatTheChestPieceAloneGaveBefore() {
        Character bare = DiseasesTest.human();
        Character full = wearing(fullSet(), "Head", "Chest", "Legs", "Feet");   // TODO 123: the boots too, the feet take their share
        for (int phi = -180; phi < 180; phi += 45) {
            assertEquals(oldChestOnly(bare), bare.blastHit(phi, RAW).dmg(), "no armour, from " + phi);
            assertEquals(oldChestOnly(full), full.blastHit(phi, RAW).dmg(), "a whole set, from " + phi);
        }
        assertTrue(oldChestOnly(full) < oldChestOnly(bare), "the set stops some of it (the test is not empty)");
    }

    @Test
    void aChestPieceAloneNoLongerGuardsTheWholeBody() {
        Data.Armour a = fullSet();
        Character chest = wearing(a, "Chest");
        Character.BlastHit h = chest.blastHit(0, RAW);
        assertTrue(h.dmg() > oldChestOnly(chest), "the bare head and legs take theirs in full: " + h.dmg() + " against " + oldChestOnly(chest));
        assertTrue(h.dmg() < oldChestOnly(DiseasesTest.human()), "and the chest piece still stops its part");
        EnumMap<Rules.Part, Double> sh = Rules.strikeShares(0, false, false);
        double bareThrough = Math.max(0, RAW - chest.dtAt(Rules.Part.LEFT_LEG, "Normal")) * (1 - Math.max(0, chest.drAt(Rules.Part.LEFT_LEG, "Normal")));
        assertEquals(sh.get(Rules.Part.LEFT_LEG) * bareThrough, h.parts().get(Rules.Part.LEFT_LEG), 1e-9, "a leg: its share of the whole blast, bare");
        double sum = h.parts().values().stream().mapToDouble(Double::doubleValue).sum();
        assertEquals(Math.round(sum), h.dmg(), "the HP = the parts' sum");
    }

    @Test
    void aHelmetStopsMoreOfABlastFromTheSide() {
        Data.Armour a = fullSet();
        Character front = wearing(a, "Head"), side = wearing(a, "Head");
        double f = front.blastHit(0, RAW).parts().values().stream().mapToDouble(Double::doubleValue).sum();
        double s = side.blastHit(90, RAW).parts().values().stream().mapToDouble(Double::doubleValue).sum();
        assertTrue(s < f, "the head 14 % from the side, 7 % from the front: " + s + " < " + f);
    }

    @Test
    void eachPieceWearsByItsPartsShares() {
        Data.Armour a = fullSet();
        Character one = wearing(a, "Chest"), blast = wearing(a, "Chest");
        one.wearArmour(Rules.Part.TORSO, RAW);
        double fullLoss = 100 - one.armour.get("Chest").condition();
        assertTrue(fullLoss > 0, "the hit beats the piece's DT (the test is not empty)");
        Character.BlastHit h = blast.blastHit(0, RAW);
        EnumMap<Rules.Part, Double> sh = Rules.strikeShares(0, false, false);
        double chestShare = sh.get(Rules.Part.TORSO) + sh.get(Rules.Part.LEFT_ARM) + sh.get(Rules.Part.RIGHT_ARM);
        assertEquals(fullLoss * chestShare, 100 - blast.armour.get("Chest").condition(), 1e-9, "the chest piece covers the torso and both arms");
        assertTrue(h.log().contains("(chest)"), h.log());
    }

    @Test
    void theStrikeAndTheBlastUseTheShieldsEightDirections() {
        assertEquals(45, Rules.octant(30), 1e-9);
        assertEquals(0, Rules.octant(20), 1e-9);
        assertEquals(0, Rules.octant(22.5), 1e-9, "a tie toward the front");
        assertEquals(45, Rules.octant(67.5), 1e-9, "the shield's edge is still the front's");
        assertEquals(90, Rules.octant(100), 1e-9);
        assertEquals(-45, Rules.octant(-30), 1e-9);
        assertEquals(180, Math.abs(Rules.octant(170)), 1e-9);
        assertEquals(180, Math.abs(Rules.octant(-160)), 1e-9);
        assertEquals(45, Rules.octant(390), 1e-9, "wrapped");
        assertEquals(Rules.strikeShares(45, true, false), Rules.strikeShares(30, true, false), "30 degrees strikes as 45");
        for (double phi = -180; phi < 180; phi += 0.5) {   // the shield's front = the three front directions
            double r = Math.toRadians(phi), dx = -5 * Math.sin(r), dz = 5 * Math.cos(r);   // yaw 0 faces +z, the right hand -x
            double b = Rules.bearing(0, 0, 0, dx, dz);
            assertEquals(Battle.frontal(0, 0, 0, dx, dz), Math.abs(Rules.octant(b)) <= 45, "at " + phi);
        }
    }
}
