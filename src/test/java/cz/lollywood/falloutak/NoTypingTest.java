package cz.lollywood.falloutak;

import org.bukkit.Material;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 33 (RULED 11-28 evening, Marek: *"please make sure that all plugin player actions can be done without using console"*; 0.129.0):
 * what was only typed (/sheet fit, hud, create; pavise, trap, repair in a fight) has its buttons.
 */
class NoTypingTest extends MockGame {

    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); }

    private static Data.Armour set() {
        for (Data.Armour a : Data.ARMOUR.values()) if (a.pieces().contains("Chest") && !a.powerArmour()) return a;
        throw new AssertionError();
    }

    @Test
    void theArmourUpgradesAreFittedByButtons() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        c.base[Rules.P] = 10;
        c.base[Rules.A] = 10;   // Crafting 20
        Data.Armour a = set();
        p.getInventory().setItemInMainHand(Items.piece(new Character.Worn(a.name(), "Chest", 90)));
        p.getInventory().setItem(9, Items.made(Production.design("Armour linings", "Padded lining"), 1, 100));
        Menus.actions(p);
        Ui.Page fit = click("Fit to what you hold");
        assertTrue(fit.title().startsWith("Fit: " + a.name()), fit.title());
        Ui.Page after = click("Fit the Padded lining");
        assertEquals("Armour linings=Padded lining", Items.worn(p.getInventory().getItemInMainHand()).upgrades());
        assertNotNull(after.button("Take off the Padded lining"), after.labels().toString());
        click("Take off the Padded lining");
        assertEquals("", Items.worn(p.getInventory().getItemInMainHand()).upgrades());
    }

    @Test
    void aGunsAccessoriesToo() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        c.base[Rules.P] = 10;
        c.base[Rules.A] = 10;
        p.getInventory().setItemInMainHand(Items.made(Production.design("Rifles", "Hunting rifle"), 1, 100));
        p.getInventory().setItem(9, Items.made(Production.design("Sights", "Peep sight"), 1, 100));
        p.getInventory().setItem(10, Items.made(Production.design("Armour linings", "Padded lining"), 1, 100));
        Menus.actions(p);
        Ui.Page fit = click("Fit to what you hold");
        assertNotNull(fit.button("Fit the Peep sight"), fit.labels().toString());
        assertNull(fit.button("Fit the Padded lining"), "an armour upgrade is no gun's accessory");
        click("Fit the Peep sight");
        assertEquals("Peep sight", Accessories.fitted(p.getInventory().getItemInMainHand()).get("Sights"));
    }

    @Test
    void theSidebarAndANewCharacter() {
        PlayerMock p = player();
        Menus.actions(p);
        boolean before = plugin.hud.showAll.contains(p.getUniqueId());
        page().click(before ? "Sidebar: all stats" : "Sidebar: only the stats past stage 0");
        assertNotEquals(before, plugin.hud.showAll.contains(p.getUniqueId()), "switched by a click");
        Menus.actions(p);
        Ui.Page ask = click("New character…");
        assertEquals("New character?", ask.title(), "asked once more: the form replaces the character");
        Ui.Page form = click("Yes, open the form");
        assertTrue(form.title().startsWith("New character · 1"), form.title());
    }

    @Test
    void qInAFightOpensItsOwnActions() {
        PlayerMock p = player();
        p.getInventory().addItem(Items.made(Production.design("Pistols", "Pipe pistol"), 1, 60));
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("raiders:pond"), "fight", 2), true));
        Travel.sceneTerrain = "road";
        assertTrue(Travel.battleMap(plugin, p, Arena.Mode.AMBUSH).startsWith("AMBUSH"));
        p.getInventory().setHeldItemSlot(0);
        org.bukkit.entity.Item dropped = p.getWorld().dropItem(p.getLocation(), new ItemStack(Material.STICK));
        PlayerDropItemEvent e = new PlayerDropItemEvent(p, dropped);
        server.getPluginManager().callEvent(e);
        assertTrue(e.isCancelled(), "no control dropped");
        assertEquals("In the fight", page().title());
        if (plugin.battle.heldWeapon(p) != null) assertNotNull(page().button("Repair the weapon in hand"), page().labels().toString());
    }
}
