package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;

import java.util.EnumMap;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The stances by the body (Marek 11-28 night: *"Crouching+crowling stance - please research it. Also, in case of explosion, smaller
 * overall profil should help from getting hit."*): the crouch as an upright kneel from ANSUR II (`_tools/fallout_body_areas.py`),
 * prone by the published areas of a prone soldier (Akesson 2021 after Saarelainen 2007: 0.08 m2 head-on, 0.38 m2 side-on).
 */
class PostureTest extends MockGame {

    private static final double FRONT = 5509, SIDE = 3090;   // the standing body, cm2

    @Test
    void theKneelFromTheBody() {
        assertEquals(Rules.KNEEL, Rules.BANDS_CROUCHED[0][1][1], 1e-9, "his top is the head's top band");
        assertEquals(0.717, Rules.KNEEL, 0.005, "the hips as low as a kneel's: men 126 cm, women 116");
        double[][][] tool = {{{0.5348, 0.5894, 0.0683, 0.0683}, {0.5894, 0.7170, 0.0701, 0.0904}},   // the tool's own print
            {{0.1980, 0.2335, 0.1147, 0.0870}, {0.2335, 0.3309, 0.1857, 0.0870}, {0.3309, 0.5371, 0.1857, 0.0786}},
            {{0.1980, 0.2335, 0.0710, 0.0000}},
            {{0.0699, 0.1805, 0.0207, 0.0491}, {0.1805, 0.3309, 0.0539, 0.0539}, {0.3309, 0.5371, 0.0623, 0.0623}},
            {{0.0000, 0.0400, 0.0511, 0.1358}, {0.0400, 0.2830, 0.0569, 0.0569}, {0.1980, 0.2830, 0.0000, 0.2260}}};
        for (int i = 0; i < 5; i++) for (int j = 0; j < tool[i].length; j++) for (int q = 0; q < 4; q++)
            assertEquals(tool[i][j][q], Rules.BANDS_CROUCHED[i][j][q], i == 4 && j == 2 && q == 3 ? 2e-3 : 2e-4,   // the folded thigh's
                    "band " + i + "/" + j + "/" + q);   // side width is a ratio: per sex then averaged (the tool) or of the means (here)
        for (int i = 0; i < 4; i++) {
            assertEquals(1, Rules.seen(i, 1, false, 1), 1e-9, "part " + i + " keeps its front, only lower");
            if (i != 2) assertEquals(1, Rules.seen(i, 1, true, 1), 1e-9);
        }
        assertEquals(0.45, Rules.seen(4, 1, false, 1), 0.01, "a leg from the front: the shin and foot only, the thigh folded forward (Marek: \"it should be femurs that are hidden\")");
        assertEquals(1, Rules.seen(4, 1, true, 1), 1e-9, "from the side the folded thigh shows as much as it stood");
        assertEquals(1, Rules.seen(4, 0.3, false, 2), 1e-9, "lying down, all of him within reach");
    }

    @Test
    void theCrouchHidesALittleFromTheFrontNothingFromTheSide() {
        assertEquals(0.80, Rules.exposure(1, 0), 0.01);
        assertEquals(1, Rules.exposure(1, 90), 1e-9);
        assertEquals(1, Rules.exposure(0, 37), 1e-9, "standing is the measure");
        EnumMap<Rules.Part, Double> kneel = Rules.strikeShares(0, false, false, 1, 1), stand = Rules.strikeShares(0, false, false);
        assertTrue(kneel.get(Rules.Part.LEFT_LEG) < stand.get(Rules.Part.LEFT_LEG) * 0.7, "his legs less likely from the front");
        assertTrue(kneel.get(Rules.Part.TORSO) > stand.get(Rules.Part.TORSO), "his chest the more");
        assertEquals(1, kneel.values().stream().mapToDouble(Double::doubleValue).sum(), 1e-9);
    }

    @Test
    void proneByThePublishedAreas() {
        assertEquals(800 / FRONT, Rules.exposure(2, 0), 1e-9, "head toward the burst: 15 % of a standing man");
        assertEquals(800 / FRONT, Rules.exposure(2, 180), 1e-9, "feet toward it, the same");
        assertEquals(3800 / SIDE, Rules.exposure(2, 90), 1e-9, "side-on his whole length faces it: 123 % of a standing man's side");
        double r = Math.sqrt(0.5);
        assertEquals((800 + 3800) * r / ((FRONT + SIDE) * r), Rules.exposure(2, 45), 1e-9);
        assertEquals(Rules.exposure(2, 45), Rules.exposure(2, 30), 1e-9, "in the eight directions");
        double got = 0, all = 0;
        for (int k = 0; k < 8; k++) {
            double rr = Math.toRadians(k * 45), st = FRONT * Math.abs(Math.cos(rr)) + SIDE * Math.abs(Math.sin(rr));
            got += Rules.exposure(2, k * 45) * st;
            all += st;
        }
        assertEquals(0.53, got / all, 0.05, "over the eight directions about half");
    }

    @Test
    void aBlastFindsLessOfACrouchedOrProneMan() {
        Character stand = DiseasesTest.human(), kneel = DiseasesTest.human(), prone = DiseasesTest.human();
        double through = Math.max(0, 30 - stand.dtAt(Rules.Part.TORSO, "Normal")) * (1 - Math.max(0, stand.drAt(Rules.Part.TORSO, "Normal")));
        assertTrue(through > 20, "the test is not empty: " + through);
        assertEquals(Math.round(through), stand.blastHit(0, 30).dmg());
        assertEquals(Math.round(through * Rules.exposure(1, 0)), kneel.blastHit(0, 30, 1).dmg(), "crouched, from the front");
        assertEquals(Math.round(through * 800 / FRONT), prone.blastHit(0, 30, 2).dmg(), "prone, head toward the burst");
        assertTrue(prone.blastHit(0, 30, 2).dmg() < kneel.blastHit(0, 30, 1).dmg());
        assertEquals(Math.round(through * 3800 / SIDE), DiseasesTest.human().blastHit(90, 30, 2).dmg(), "prone side-on takes more");
    }
}
