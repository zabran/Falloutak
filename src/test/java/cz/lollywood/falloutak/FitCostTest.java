package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import static org.junit.jupiter.api.Assertions.*;

/** The fits' cost (05b §5, TODO 18, Marek 11-28: twice the material and work for a large creature, a bit more work otherwise; 0.122.0). */
class FitCostTest extends MockGame {

    @Test
    void theFactors() {
        assertEquals(2, Character.fitMaterial("large", "Chest"));
        assertEquals(1, Character.fitMaterial("large", "Feet"), "the orc's feet are the human shape");
        assertEquals(2, Character.fitMaterial("huge", "Head"));
        assertEquals(1, Character.fitMaterial("tailed", "Head"), "a trivial change: no more material");
        assertEquals(1, Character.fitMaterial(Character.STANDARD, "Chest"));
        assertEquals(2, Character.fitWork("large", "Legs"), 1e-9);
        assertEquals(1.25, Character.fitWork("tailed", "Head"), 1e-9);
        assertEquals(1.25, Character.fitWork("winged", "Chest"), 1e-9);
        assertEquals(1, Character.fitWork("winged", "Feet"), 1e-9);
    }

    @Test
    void anOrcsChestPieceTakesTwiceTheParts() {
        PlayerMock p = player();
        plugin.character(p).applyTemplate("Orc");
        assertEquals("large", plugin.character(p).fit());
        Production.Design chest = Production.piece("Metal Armor", "Chest");
        for (int k = 0; k < 3; k++) for (Production.Part q : chest.parts) plugin.base.addUnits(q.type, q.tier, chest.rarity, q.count);
        String r = Works.give(p, chest, 1, true);
        assertTrue(r.contains("made for a large body from twice the parts"), r);
        r = Works.give(p, chest, 1, true);
        assertTrue(r.startsWith("! not enough parts") && r.contains("twice the parts"), "one set left of three: " + r);
        Production.Design feet = Production.piece("Work boots", "Feet");
        assertNotNull(feet);
        {
            for (Production.Part q : feet.parts) plugin.base.addUnits(q.type, q.tier, feet.rarity, q.count);
            assertFalse(Works.give(p, feet, 1, true).startsWith("!"), "the feet: once");
        }
    }
}
