package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Modifier;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 20, what a character keeps between sessions (Marek 11-15: *"instead of adding new values endlessly"*; 12-31, the 272nd: *"it seems needlessly complicated"*, *"look if some more values could get
 * simplified or merged"*): 214 values became 155. A new one is the last resort, and this number the place to say so.
 */
class StoredValuesTest {
    static final int MOST = 155;

    @Test
    void aCharacterKeepsNoMoreValuesThanThis() {
        long n = Arrays.stream(Character.class.getDeclaredFields()).filter(f -> !f.isSynthetic() && !Modifier.isStatic(f.getModifiers()) && !Modifier.isTransient(f.getModifiers())).count();
        assertTrue(n <= MOST, n + " stored values, " + MOST + " are allowed. A clock goes on the waiting list (Character.hold), a daily or a session's count to Feats.useToday or onceASession, a state that lasts"
                + " some hours is an Effect, what follows from other values is no value. None of these will do? Then raise the number, with the reason.");
    }

    @Test
    void theWaitingListAndTheCounters() {
        Character c = AirTest.human();
        assertFalse(c.holds("a thing"));
        c.hold("a thing", 2);
        assertEquals(2, c.left("a thing"), 1e-9);
        c.clock += 1.5;
        assertEquals(0.5, c.left("a thing"), 1e-9);
        c.clock += 1;
        assertFalse(c.holds("a thing"));
        c.hold("another", 1);
        assertFalse(c.tries.containsKey("a thing"), "what is over leaves the list");
        assertEquals(24 - c.hourOfDay(), c.tomorrow(), 1e-9);
        Feats.useToday(c, "sting", 3);
        Feats.useToday(c, "sting", 3);
        Feats.useToday(c, "zap", 3);
        assertEquals(2, Feats.today(c, "sting", 3));
        Feats.useToday(c, "sting", 4);
        assertEquals(1, Feats.today(c, "sting", 4));
        assertEquals(0, Feats.today(c, "sting", 3), "yesterday's count is gone");
        assertEquals(1, Feats.today(c, "zap", 3), "another's stays");
        assertTrue(c.flip("jinx") && c.on("jinx") && !c.flip("jinx") && !c.on("jinx"));
        Character same = Store.fromJson(Store.toJson(c));
        assertEquals(c.featUses, same.featUses);
        assertEquals(c.tries, same.tries);
    }
}
