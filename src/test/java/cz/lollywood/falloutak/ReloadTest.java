package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 173 (Marek 12-18, the 112th: *"magazine change could be slower (3 AP) when under some skill level. Revolver definitely needs loading
 * round by round and as fast as magazine with speed loader."*) and the bipods by tier (*"more tiers with higher having smaller weight
 * and better stabilisation"*).
 */
class ReloadTest extends MockGame {

    @Test
    void aMagazineByTheSkillARevolverRoundByRound() {
        Battle.Weapon pistol = Battle.GEAR.get("9mm pistol"), rev = Battle.GEAR.get(".357 revolver");
        assertTrue(Battle.revolver(rev));
        assertEquals(3, Battle.reloadAp(40.0, 6, pistol, false, false, 15), "under Guns 50: 3 AP");
        assertEquals(2, Battle.reloadAp(50.0, 6, pistol, false, false, 15), "from 50: Fallout 2's 2");
        assertEquals(2, Battle.reloadAp(40.0, 6, pistol, true, false, 15), "taped magazines: one less");
        assertEquals(1, Battle.reloadAp(75.0, 6, pistol, true, false, 15));
        assertEquals(1 + 6, Battle.reloadAp(75.0, 6, rev, false, false, 6), "a revolver: open it, then a round at a time");
        assertEquals(1 + 2, Battle.reloadAp(75.0, 6, rev, false, false, 2), "two fired, two loaded");
        assertEquals(2, Battle.reloadAp(75.0, 6, rev, true, false, 6), "a speed loader: as a magazine");
        assertEquals(3, Battle.reloadAp(40.0, 6, rev, true, false, 6), "... as slow as one under 50");
        assertEquals(2, Battle.reloadAp(-1.0, 6, pistol, false, false, 15), "the skill not known: a trained man's");
        assertEquals(2, Battle.reloadAp(40.0, 6, Battle.GEAR.get("Black-powder breech-loader"), false, false, 1), "a single shot: one round, 2");
    }

    /** 174 (Marek 12-18, the 113th: *"like revolver."*): a pump's tube and a double's barrels load a shell at a time. */
    @Test
    void aPumpsTubeAndADoubleShellByShell() {
        Battle.Weapon pump = Battle.GEAR.get("Pump shotgun"), dbl = Battle.GEAR.get("Double-barrel shotgun"),
                combat = Battle.GEAR.get("Combat shotgun");
        assertTrue(Battle.byRound(pump) && Battle.byRound(dbl) && Battle.byRound(Battle.GEAR.get("Workshop pump shotgun"))
                && Battle.byRound(Battle.GEAR.get("Over-under shotgun")));
        assertTrue(!Battle.byRound(combat) && !Battle.byRound(Battle.GEAR.get("9mm pistol")), "a box magazine stays a magazine");
        assertEquals(1 + 6, Battle.reloadAp(75.0, 6, pump, false, false, 6), "the tube: open it, then a shell at a time");
        assertEquals(1 + 2, Battle.reloadAp(75.0, 6, pump, false, false, 2), "two fired, two loaded");
        assertEquals(1 + 2, Battle.reloadAp(75.0, 6, dbl, false, false, 2), "break it, two shells");
        assertEquals(1 + 2, Battle.reloadAp(75.0, 6, dbl, true, false, 2), "no speed loader for a shotgun");
        assertEquals(2, Battle.reloadAp(75.0, 6, combat, false, false, 7), "the combat shotgun's box: a magazine");
        Production.Design pd = Production.design("Shotguns", "Pump shotgun");
        assertTrue(!Accessories.fits("Taped magazines", pump, pd) && !Accessories.fits("Extended magazine", pump, pd)
                && !Accessories.fits("Speed loader", pump, pd), "no magazine or speed loader on a tube");
        assertTrue(Accessories.fits("Extended magazine", combat, Production.design("Shotguns", "Combat shotgun")));
    }

    @Test
    void theBipodsByTier() {
        assertEquals(10, Accessories.bipod(Map.of("Under-barrel", "Bipod")));
        assertEquals(15, Accessories.bipod(Map.of("Under-barrel", "Iron bipod")));
        assertEquals(20, Accessories.bipod(Map.of("Under-barrel", "Factory bipod")));
        assertEquals(0, Accessories.bipod(Map.of("Sights", "Red-dot sight")));
        Production.Design a = Production.design("Under-barrel", "Bipod"), b = Production.design("Under-barrel", "Iron bipod"),
                c = Production.design("Under-barrel", "Factory bipod");
        assertNotNull(a); assertNotNull(b); assertNotNull(c);
        assertEquals(1, a.tier);
        assertEquals(2, b.tier);
        assertEquals(3, c.tier);
        assertTrue(a.kg > b.kg && b.kg > c.kg, "lighter as the tier rises");
        assertTrue(Accessories.fits("Factory bipod", Battle.GEAR.get("Hunting rifle"), Production.design("Rifles", "Hunting rifle")));
        assertTrue(!Accessories.fits("Iron bipod", Battle.GEAR.get("9mm pistol"), Production.design("Pistols", "9mm pistol")), "not on a pistol");
    }
}
