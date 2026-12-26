package cz.lollywood.falloutak;

import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

import java.util.Random;

/**
 * Every test starts with the hour's own dice quiet (`Hud.dice`, 0.118.0-0.119.0): no luck proc (Double Healing), no poison cure, no
 * wound infection from the hour, so a test of another rule that runs {@code Hud.hour} is not a 1-in-5 flake. The tests of those rolls
 * set their own dice (PoisonTest, WoundsTest). Registered by `META-INF/services` (JUnit's extension autodetection).
 */
public class QuietDice implements BeforeEachCallback {
    /** The highest roll every time: a d100 of 100, a double of 0.999. */
    static final Random QUIET = new Random() {
        @Override public int nextInt(int bound) { return bound - 1; }
        @Override public double nextDouble() { return 0.999; }
        @Override public boolean nextBoolean() { return false; }
    };

    @Override
    public void beforeEach(ExtensionContext context) { Hud.dice = QUIET; Feats.dice = Feats.SILENT; Harvest.dice = Feats.SILENT; }   // TODO 58: no luck proc either
}
