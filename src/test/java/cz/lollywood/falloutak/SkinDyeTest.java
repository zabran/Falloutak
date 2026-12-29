package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

/** The 252nd (Marek 12-29: *"the lower layer should be skin and clothes should be above that"*): a gene's skin dyes only what is bare, on our own drawn people. */
class SkinDyeTest {
    private static final File PEOPLE = new File("pack/assets/falloutak/textures/entity/people");
    private static final SkinDye.Part[] LIMBS = {SkinDye.Part.RARM, SkinDye.Part.LARM};

    static BufferedImage man(String name) throws Exception { return ImageIO.read(new File(PEOPLE, name + ".png")); }
    static List<SkinDye.Cover> with(String... names) { List<SkinDye.Cover> l = new ArrayList<>(); for (String n : names) l.add(Objects.requireNonNull(SkinDye.cover(n), n)); return l; }

    /** How many pixels of rows {@code from} to {@code to} of a face changed, of how many. */
    static int changed(BufferedImage a, BufferedImage b, SkinDye.Part p, int side, boolean over, int from, int to) {
        int[] f = SkinDye.face(p, side, over, false);
        int n = 0;
        for (int y = from; y < to; y++) for (int x = 0; x < f[2]; x++) if (a.getRGB(f[0] + x, f[1] + y) != b.getRGB(f[0] + x, f[1] + y)) n++;
        return n;
    }

    @Test
    void theBareSkinIsDyedAndTheClothesAreNot() throws Exception {
        for (File f : Objects.requireNonNull(PEOPLE.listFiles())) {
            if (f.getName().startsWith("myvalove")) continue;      // raccoons: their face is fur already
            BufferedImage in = ImageIO.read(f), out = SkinDye.dye(in, false, with("green"));
            String who = f.getName();
            assertTrue(changed(in, out, SkinDye.Part.HEAD, 3, false, 3, 6) > 4, who + ": the face");
            int trunk = 0;
            for (int side = 2; side < 6; side++) trunk += changed(in, out, SkinDye.Part.BODY, side, false, 2, 12) + changed(in, out, SkinDye.Part.BODY, side, true, 0, 12);
            assertTrue(trunk <= 6, who + ": " + trunk + " pixels of his clothes");
            assertEquals(0, changed(in, out, SkinDye.Part.HEAD, 0, true, 0, 8), who + ": his hat");
            for (int side = 2; side < 6; side++) assertEquals(0, changed(in, out, SkinDye.Part.HEAD, side, true, 0, 2), who + ": his hat");
        }
    }

    /** A brown coat on a brown man (the first try dyed it with him). */
    @Test
    void aCoatOfHisOwnColourStaysACoat() throws Exception {
        BufferedImage in = man("traders_1"), out = SkinDye.dye(in, false, with("red"));
        int hands = 0, sleeves = 0;
        for (SkinDye.Part p : LIMBS) for (int side = 2; side < 6; side++) { hands += changed(in, out, p, side, false, 10, 12); sleeves += changed(in, out, p, side, false, 0, 8); }
        assertTrue(hands > 20, "his hands " + hands);
        assertTrue(sleeves < 8, "his sleeves " + sleeves);
    }

    /** Every picture has its eyes elsewhere (Mojang's own in row 4, our people's in row 3): they stay, and a mask sits by them. */
    @Test
    void theEyesAreFoundInWhateverRow() throws Exception {
        BufferedImage in = man("airmen_3"), low = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        low.setData(in.getData());
        for (int y = 15; y > 8; y--) for (int x = 8; x < 16; x++) low.setRGB(x, y, in.getRGB(x, y - 1));      // his face a row lower
        for (BufferedImage face : List.of(in, low)) {
            double[] tone = SkinDye.tone(face, false);
            int[][] e = SkinDye.eyes(face, SkinDye.bare(face, false, tone), tone);
            assertNotNull(e);
            int row = face == in ? 3 : 4;
            assertEquals(row, e[0][0]);
            int[] at = new int[e[1].length + e[2].length];
            System.arraycopy(e[1], 0, at, 0, e[1].length);
            System.arraycopy(e[2], 0, at, e[1].length, e[2].length);
            Arrays.sort(at);
            assertArrayEquals(new int[]{1, 2, 5, 6}, at);
            BufferedImage out = SkinDye.dye(face, false, with("fur"));
            for (int x : at) assertEquals(face.getRGB(8 + x, 8 + row), out.getRGB(8 + x, 8 + row), "his eyes stay");
            BufferedImage mask = SkinDye.dye(face, false, with("mask", "slit"));
            assertTrue(SkinDye.lab(mask.getRGB(8, 8 + row))[0] < 25, "the mask round the eyes");
            assertNotEquals(face.getRGB(8 + e[1][0], 8 + row), mask.getRGB(8 + e[1][0], 8 + row), "and his eyes a cat's");
        }
    }

    @Test
    void anOldPictureIsMadeWholeAndNoSkinIsNone() throws Exception {
        BufferedImage in = man("pond_1"), old = in.getSubimage(0, 0, 64, 32);
        BufferedImage w = SkinDye.whole(old);
        assertEquals(64, w.getHeight());
        assertEquals(in.getRGB(44, 31), w.getRGB(39, 63), "the left arm is the right one's mirror");
        assertFalse(SkinDye.slim(w));
        assertNull(SkinDye.dye(new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB), null, with("green")));
        assertNull(SkinDye.cover("nothing such"));
    }
}
