package cz.lollywood.falloutak;

import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.nio.file.Files;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A9, THE PARTS' MINIMUM (Marek 12-18, the 115th: *"The parts minimum - 6."*): every assembled item takes six units or more, by a finer
 * unit of its dearest divisible row (`itemtypes.json` "split") or a bigger batch; the saved state and the carried things move into the
 * finer units once, and nothing's worth changes with the unit.
 */
class UnitsTest extends MockGame {
    @Test
    void everyAssembledItemTakesSixPartsOrMore() {
        int n = 0;
        for (Production.Design d : Production.DESIGNS.values()) {
            if (d.group.equals("Rounds") || d.parts.isEmpty()) continue;
            assertTrue(d.parts.stream().mapToInt(p -> p.count).sum() >= 6, d.name + " " + d.slot);
            n++;
        }
        assertTrue(n > 300, "every design: " + n);
        assertEquals(30, Units.k("Textile", 1));               // the data's split, read by the plugin
        assertEquals(1, Units.k("Metal", 2));                  // a row not split
        assertEquals(1, Units.k("Power", 4), "a cell is used whole: never split");
        assertEquals(1, Units.k("Machinery", 2), "the primers' row: a unit is 20 of them");
    }

    @Test
    void theStoresMoveIntoTheFinerUnitsOnce() throws Exception {
        Base b = plugin.base;
        int k = Units.k("Firearm parts", 3);
        b.addUnits("Firearm parts", 3, 1, 4);                   // as an old save held them
        b.disassemble(Production.piece("Metal Armor", "Chest"), 1, 60);
        Base.Pool hard = b.pools.get(Base.key("Hard armour parts", 2, 1));
        int h = hard.count;
        Caravans.Route r = new Caravans.Route();
        Caravans.Order o = new Caravans.Order();
        o.type = "Firearm parts"; o.tier = 3; o.n = 2; o.limit = 4229; o.sell = true;
        r.orders.add(o);
        Caravans.routes.add(r);
        try {
            Files.deleteIfExists(plugin.getDataFolder().toPath().resolve(Units.MARKER));   // a save from before A9: no marker
            plugin.migrateUnits();
            assertEquals(4 * k, b.count("Firearm parts", 3, 1));
            assertEquals(h * Units.k("Hard armour parts", 2), hard.count);
            assertEquals(60, hard.average(), 1e-9, "a worn part keeps its condition");
            assertEquals(2 * k, o.n);
            assertEquals(Math.round(4229.0 / k), o.limit, "the limit a unit / k");
            Map<String, Integer> marker = Units.readMarker(plugin.getDataFolder().toPath());
            assertEquals(k, marker.get("Firearm parts|3"));
            plugin.migrateUnits();                               // once: the marker says it is done
            assertEquals(4 * k, b.count("Firearm parts", 3, 1));
        } finally { Caravans.routes.remove(r); }
    }

    @Test
    void aThingCarriedFromBeforeTheSplitCountsInTodaysUnits() {
        PlayerMock p = player();
        String id = Items.storeId("Textile", 1, 1, "Rags");
        ItemStack made = Items.make(id, 2);
        assertEquals(Units.k("Textile", 1), Units.madeIn(made), "a new thing is tagged with its split");
        ItemStack old = made.clone();                            // as it was made before A9: no tag
        ItemMeta m = old.getItemMeta();
        m.getPersistentDataContainer().remove(Units.KEY);
        old.setItemMeta(m);
        assertEquals(1, Units.madeIn(old));
        assertEquals(2 * Units.k("Textile", 1), Units.unitsOf(old));
        p.getInventory().clear();
        p.getInventory().addItem(old);
        plugin.unitsOf(p);                                      // as on joining
        int n = 0;
        for (ItemStack it : p.getInventory().getContents()) if (it != null && id.equals(Items.id(it))) { n += it.getAmount(); assertEquals(Units.k("Textile", 1), Units.madeIn(it)); }
        assertEquals(2 * Units.k("Textile", 1), n, "two old rags are sixty of today's units");
    }

    @Test
    void nothingIsWorthMoreTakenApartAndAMarketKeepsItsSize() {
        Talks.loadWorths();
        Production.Design shiv = Production.design("Knives", "Shiv");
        double parts = shiv.parts.stream().mapToDouble(p -> p.count * Talks.valueD(p.type, p.tier, 1)).sum();
        assertEquals(Math.round(parts), Talks.worth(Items.madeId(shiv)), "its parts' exact worth (Hard weapon parts I: some 3 a unit)");
        assertNotEquals(Math.rint(Talks.valueD("Hard weapon parts", 1, 1)), Talks.valueD("Hard weapon parts", 1, 1), "a finer unit keeps its decimals: " + Talks.valueD("Hard weapon parts", 1, 1));
        // a kind's market is set in the OLD units: the split does not shrink it
        double t = (Talks.valueD("Textile", 1, 1) * Units.k("Textile", 1) + Talks.valueD("Textile", 2, 1) * Units.k("Textile", 2)) / 40.0;
        assertEquals(t, Barter.unitScale("Textile"), 1e-9);
        // the repair takes one OLD unit of its material
        assertEquals(Units.k("Textile", 1), Production.repairRecipe("Soft armour parts", 1).inputs.get(0).count);
    }
}
