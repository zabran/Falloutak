package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The 114th (Marek 12-18: *"give enemies flashlights - that should be standard accessory"*): a lamp lights what its beam reaches
 * and shows its holder at any distance; a person carries one.
 */
class LampTest extends MockGame {

    @Test
    void aBeamLightsWhatItReachesAndShowsItsHolder() {
        assertEquals(Battle.BEAM_LIGHT, Battle.lit(4, 15, 12, false), "within the torch's beam: lit");
        assertEquals(4, Battle.lit(4, 15, 20, false), "past it: the dark");
        assertEquals(Battle.BEAM_LIGHT, Battle.lit(4, 0, 60, true), "his own lamp shows him at any distance");
        assertEquals(15, Battle.lit(15, 15, 5, true), "by day nothing changes");
        assertEquals(0, Combat.lightTerm(Battle.BEAM_LIGHT, 10), "a lit man costs no darkness penalty");
        assertTrue(Combat.lightTerm(4, 10) < 0);
    }

    @Test
    void theLampsAsAccessories() {
        assertEquals(15, Accessories.beam(Map.of("Under-barrel", "Clamped flashlight")));
        assertEquals(50, Accessories.beam(Map.of("Under-barrel", "Weapon light")));
        assertEquals(0, Accessories.beam(Map.of("Under-barrel", "Bipod")));
        assertTrue(Accessories.fits("Clamped flashlight", Battle.GEAR.get("9mm pistol"), Production.design("Pistols", "9mm pistol")), "on a pistol");
        assertTrue(Accessories.fits("Weapon light", Battle.GEAR.get("Pump shotgun"), Production.design("Shotguns", "Pump shotgun")), "on a shotgun");
        assertTrue(!Accessories.fits("Weapon light", Battle.GEAR.get("Machete"), null), "not on a blade");
        Production.Design a = Production.design("Under-barrel", "Clamped flashlight"), b = Production.design("Under-barrel", "Weapon light");
        assertTrue(a != null && b != null && a.tier == 2 && b.tier == 3, "T II and T III");
        assertTrue(a.parts.stream().anyMatch(p -> p.type.equals("Power")) && b.parts.stream().anyMatch(p -> p.type.equals("Power")), "a battery each");
    }
}
