package cz.lollywood.falloutak;

import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Item health on Minecraft's own durability bar (TODO 22, RULED 11-28; built 0.121.0). */
@SuppressWarnings("removal")
class DurabilityBarTest extends MockGame {

    @Test
    void theBarIsTheCondition() {
        assertEquals(0, Items.barDamage(100), "full: no bar");
        assertEquals(500, Items.barDamage(50));
        assertEquals(Items.BAR - 1, Items.barDamage(0), "never the whole scale: vanilla would count it broken");
        assertEquals(0, Items.barDamage(130), "clamped");
    }

    @Test
    void anArmourPieceCarriesItAndVanillaWearIsCancelled() {
        ItemStack it = Items.make(Items.armourId("Leather Armor", "Chest"), 1);
        Items.setCondition(it, 40);
        assertEquals(40, Items.worn(it).condition(), 1e-9, "the condition stays the plugin's");
        if (it.getItemMeta() instanceof Damageable d && d.hasMaxDamage()) {   // the mock server may not keep the component
            assertEquals(Items.BAR, d.getMaxDamage());
            assertTrue(d.hasDamage() && d.getDamage() > 0, "the bar shows (MockBukkit clamps the damage to the material's own 80;"
                    + " the server reads the item's max damage: 600 of 1000, barDamage above)");
            assertFalse(it.getItemMeta().isUnbreakable(), "Minecraft draws no bar on an unbreakable item");
        }
        PlayerItemDamageEvent e = new PlayerItemDamageEvent(player(), it, 5);
        plugin.onItemWear(e);
        assertTrue(e.isCancelled(), "vanilla wear never touches our items");
        PlayerItemDamageEvent plain = new PlayerItemDamageEvent(player(), new ItemStack(org.bukkit.Material.IRON_SWORD), 5);
        plugin.onItemWear(plain);
        assertFalse(plain.isCancelled(), "a plain Minecraft item wears as usual");
    }
}
