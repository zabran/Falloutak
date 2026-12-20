package cz.lollywood.falloutak;

import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A8 (the economy's market model): TODO 7, the found pharmacy by worth (RULED 11-28, Marek: *"OK, seems fine if it gives more per
 * unit."*), TODO 63, the maggots bred by Biology (RULED 11-29: *"Breeding maggots - biology."*), and the 158th's 2040s rations packed
 * in a Kitchen IV (*"they could be created in T4 Kitchen with right research"*).
 */
class FoundPharmacyTest extends MockGame {

    private static ItemStack med(String name, int n) { return Items.make(Meds.id(name), n); }

    @Test
    void thePreciousPharmacyIsRarerTheTrivialGivesMoreAUnit() {
        for (String n : java.util.List.of("Blood bag", "Oxygen cylinder", "Antivenom", "Antitoxin"))
            assertEquals("thing:Medicine|3|2|" + n, Meds.id(n), n + ": precious, R2");
        for (String n : java.util.List.of("Vitamin C tablets", "Potassium iodide", "Povidone-iodine", "Hemostatic gauze", "Penicillin"))
            assertEquals("thing:Medicine|3|1|" + n, Meds.id(n), n + ": trivial, R1");
        assertEquals("2", Items.ttrOf("chem:Tacrolimus")[2], "tacrolimus beside azathioprine, R2");
    }

    @Test
    void aBottleOfPovidoneIodineIsThreeUsesKeptOpenBetweenThem() {
        PlayerMock a = player();
        a.getInventory().addItem(med("Povidone-iodine", 1));
        assertEquals("Povidone-iodine", Wounds.antisepticOf(a));
        for (int i = 0; i < 3; i++) assertTrue(Wounds.takeOne(a, "Povidone-iodine"), "use " + (i + 1));
        assertFalse(Wounds.takeOne(a, "Povidone-iodine"), "the bottle empty");
        assertNull(Wounds.antisepticOf(a));
        // the gauze through the medic's dressing: the pack's two other uses stay with him after the unit is gone
        a.getInventory().addItem(med("Hemostatic gauze", 1));
        assertEquals("Hemostatic gauze", Meds.dressing(a));
        assertEquals(0, Meds.count(a, "Hemostatic gauze"), "the unit opened");
        assertEquals(2, Meds.opened(a, "Hemostatic gauze"));
        assertEquals("Hemostatic gauze", Meds.dressing(a));
        assertEquals("Hemostatic gauze", Meds.dressing(a));
        assertNull(Meds.dressing(a), "three dressings from one pack");
        // a one-use name is still one a unit
        a.getInventory().addItem(med("Penicillin", 2));
        assertEquals(2, Meds.take(a, "Penicillin", 5));
    }

    @Test
    void aBottleOfVitaminCCoversNinetyDaysAndASecondAddsItsOwn() {
        Character c = AirTest.human();
        c.clock = 100;
        String r = Meds.useSelf(c, "Vitamin C tablets", new Random(1));
        assertTrue(r.contains("90 days"), r);
        double hour = c.now();
        assertTrue(hour + 89 * 24 - c.vitaminAt <= 24 && hour + 89 * 24 - c.vitaminAt >= 0, "day 90 still a vitamin C day");
        assertTrue(hour + 91 * 24 - c.vitaminAt > 24, "day 92 not");
        Meds.useSelf(c, "Vitamin C tablets", new Random(1));
        assertEquals(hour + (2 * Meds.VITAMIN_C_DAYS - 1) * 24.0, c.vitaminAt, 1e-9, "two bottles: 180 days");
        assertTrue(Meds.useSelf(c, "Potassium iodide", new Random(1)).contains("whole group"));
    }

    @Test
    void theRationsArePackedInAKitchenFourByResearchAndTheMaggotsBredByBiology() {
        for (String id : java.util.List.of("pack-2040s-rations", "pack-rad-binding-rations", "pack-combat-rations")) {
            Production.Recipe r = Production.RECIPES.get(id);
            assertNotNull(r, id);
            assertEquals("Kitchen", r.building, id);
            assertEquals(4, r.tier, id);
            assertEquals("research", r.known, id);
            assertEquals("Fortified rations", r.research, id);
        }
        assertEquals("Biology", Production.RECIPES.get("breed-maggots").skill);
    }
}
