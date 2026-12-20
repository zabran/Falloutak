package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The 111th (Marek 12-18: *"the plain suppressors and the flow-through one - add stealth assasination scenerio"*): a shot through a
 * suppressor is heard at a third of a gunshot's range (`05c` §5), whatever his Sneak; beyond that only as any attack, by his Sneak.
 */
class SuppressorTest extends MockGame {

    @Test
    void aSuppressedShotCarriesAThirdAsFar() {
        Battle.Weapon pistol = Battle.GEAR.get("9mm pistol");
        assertEquals(1, Battle.shotCarries(pistol, null), 1e-12);
        for (String sup : new String[]{"Oil-filter suppressor", "Suppressor", "Factory suppressor", "Flow-through suppressor"})
            assertEquals(Senses.MUFFLED_REACH, Battle.shotCarries(pistol, Map.of("Muzzle devices", sup)), 1e-12, sup);
        assertEquals(1, Battle.shotCarries(pistol, Map.of("Sights", "Red-dot sight")), 1e-12, "a sight does not quiet it");
        assertEquals(1, Battle.shotCarries(pistol, Map.of("Muzzle devices", "Long barrel")), 1e-12, "nor a long barrel");
        assertEquals(0, Battle.shotCarries(Battle.GEAR.get("Recurve bow"), null), 1e-12, "a bow is heard as any attack");
        assertEquals(0, Battle.shotCarries(Battle.GEAR.get("Machete"), null), 1e-12, "and a blade");
    }

    @Test
    void whoHearsIt() {
        int pe = 6;   // the 114th: a pistol's shot carries 60 + 1 blocks for him, a suppressed one 20 + 1
        Senses.Seen shot = Senses.Seen.of(pe, 180, 15, 1, 0, Senses.LOUD, 100.0, 60);
        Senses.Seen muffled = Senses.Seen.of(pe, 180, 15, 1, 0, Senses.MUFFLED, 100.0, 60);
        assertTrue(Senses.perceives(pe, false, 60, false, shot));
        assertFalse(Senses.perceives(pe, false, 62, false, shot));
        assertTrue(Senses.perceives(pe, false, 20.9, false, muffled), "within a third, he hears it");
        assertFalse(Senses.perceives(pe, false, 25, false, muffled), "at 25 blocks the suppressed shot is lost under a good Sneak");
    }

    /** The 114th (Marek 12-18: *"They should be far from the gun"*): each gun its own reach, JA2's attack volume. */
    @Test
    void eachGunItsReach() {
        assertEquals(60, Battle.shotReach(Battle.GEAR.get("9mm pistol"), null), 1e-9);
        assertEquals(75, Battle.shotReach(Battle.GEAR.get("9mm SMG"), null), 1e-9, "an SMG");
        assertEquals(80, Battle.shotReach(Battle.GEAR.get("Hunting rifle"), null), 1e-9);
        assertEquals(80, Battle.shotReach(Battle.GEAR.get("Pump shotgun"), null), 1e-9);
        assertEquals(82, Battle.shotReach(Battle.GEAR.get("5.56 light machine gun"), null), 1e-9);
        assertEquals(80.0 / 3, Battle.shotReach(Battle.GEAR.get("Hunting rifle"), Map.of("Muzzle devices", "Suppressor")), 1e-9, "a third suppressed");
        assertEquals(0, Battle.shotReach(Battle.GEAR.get("Recurve bow"), null), 1e-9);
        assertTrue(Senses.hearsShot(5, 30, 80.0 / 3 + 5) && !Senses.hearsShot(3, 30, 80.0 / 3), "the hearer's Perception - 5");
    }
}
