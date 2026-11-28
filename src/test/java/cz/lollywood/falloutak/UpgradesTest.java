package cz.lollywood.falloutak;

import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * THE ARMOUR UPGRADES (05b §3, TODO 30, RULED 11-28, Marek: *"I definitely want upgrades. It can work similarily as the weapons
 * upgreades/accessories, maybe even share type."*; 0.126.0).
 */
class UpgradesTest extends MockGame {

    /** A set with a chest piece and Normal DT of at least 2 (so the lightweight cut's −1 shows). */
    private static Data.Armour set() {
        for (Data.Armour a : Data.ARMOUR.values())
            if (a.pieces().contains("Chest") && a.dt("Normal") >= 2 && !a.powerArmour() && a.dr("Normal") >= 10) return a;
        throw new AssertionError("no such set");
    }

    private static Character worn(Data.Armour a, String upgrades) {
        Character c = DiseasesTest.human();
        c.armour.put("Chest", new Character.Worn(a.name(), "Chest", 100, Character.STANDARD, upgrades));
        return c;
    }

    @Test
    void theyAreDesignsOfTheAccessoriesType() {
        for (String n : Upgrades.EFFECTS.keySet()) {
            Production.Design d = null;
            for (Production.Design x : Production.DESIGNS.values()) if (x.name.equals(n)) d = x;
            assertNotNull(d, n);
            assertEquals("Accessories", d.group, n + " shares the accessories' type");
            assertTrue(Upgrades.SLOTS.contains(d.category), n + " in a slot of a piece");
            assertTrue(d.tier <= 2, n + ": home-made, Tier I-II");
            assertFalse(d.parts.isEmpty());
        }
    }

    @Test
    void theyKeepInTheAccessoriesForm() {
        Map<String, String> m = Upgrades.decode("Armour shells=Reinforced plates;Armour linings=Padded lining");
        assertEquals("Reinforced plates", m.get("Armour shells"));
        assertEquals("Padded lining", m.get("Armour linings"));
        assertEquals("Armour shells=Reinforced plates;Armour linings=Padded lining", Upgrades.encode(m));
        assertEquals("", Upgrades.encode(Map.of("Sights", "Peep sight")), "a gun's accessory is no armour upgrade");
        assertEquals("", new Character.Worn("x", "Chest", 100).upgrades());
    }

    @Test
    void reinforcedAndLightweightOnTheShell() {
        Data.Armour a = set();
        Character bare = worn(a, ""), re = worn(a, "Armour shells=Reinforced plates"), lw = worn(a, "Armour shells=Lightweight cut");
        assertEquals(bare.dtAt(Rules.Part.TORSO, "Normal") + 1, re.dtAt(Rules.Part.TORSO, "Normal"));
        assertEquals(bare.drAt(Rules.Part.TORSO, "Normal") + 0.05, re.drAt(Rules.Part.TORSO, "Normal"), 1e-9);
        assertEquals(bare.wornKg() * 1.2, re.wornKg(), 1e-9);
        assertEquals(bare.dtAt(Rules.Part.TORSO, "Normal") - 1, lw.dtAt(Rules.Part.TORSO, "Normal"));
        assertEquals(bare.wornKg() * 0.7, lw.wornKg(), 1e-9);
        assertEquals(bare.dtAt(Rules.Part.HEAD, "Normal"), re.dtAt(Rules.Part.HEAD, "Normal"), "only its own piece");
        Character.Worn cut = new Character.Worn(a.name(), "Chest", 100, Character.STANDARD, "Armour shells=Lightweight cut");
        assertEquals(Math.max(0, a.dt("Normal") - 1), Character.pieceDt(a, cut, "Normal"), 1e-9, "never under 0");
        assertEquals(0, Character.pieceDt(a, cut, "Isolation") - a.dt("Isolation"), 1e-9, "a cut touches the Normal DT only");
    }

    @Test
    void aLiningWarmsAndBurnsABackingShieldsRads() {
        Data.Armour a = set();
        Character bare = worn(a, ""), lined = worn(a, "Armour linings=Padded lining"), backed = worn(a, "Armour linings=Hide backing");
        assertEquals(bare.outfit()[0] + 0.5 * 4, lined.outfit()[0], 1e-9, "Isolation DT +4 on the chest's half of the outfit");
        assertEquals(bare.outfit()[1] + 0.5 * 10, lined.outfit()[1], 1e-9);
        assertTrue(lined.comfort()[0] < bare.comfort()[0], "warmer: the cold comes later");
        assertEquals(bare.drAt(Rules.Part.TORSO, "Fire") - 0.10, lined.drAt(Rules.Part.TORSO, "Fire"), 1e-9, "padding burns");
        assertEquals(bare.armourRes(true) + 5 * 0.5, backed.armourRes(true), 1e-9, "+5 % of the outfit, by the chest's share");
        assertEquals(bare.dtAt(Rules.Part.TORSO, "Normal") + 1, backed.dtAt(Rules.Part.TORSO, "Normal"));
    }

    @Test
    void fittedWithSheetFitAndKeptOnTheItem() {
        Data.Armour a = set();
        PlayerMock p = player();
        Character c = plugin.character(p);
        p.getInventory().setItemInMainHand(Items.piece(new Character.Worn(a.name(), "Chest", 80)));
        Production.Design plates = Production.design("Armour shells", "Reinforced plates");
        assertNotNull(plates);
        p.getInventory().setItem(9, Items.made(plates, 1, 100));
        c.base[Rules.P] = 1;
        c.base[Rules.A] = 1;
        assertTrue(Accessories.command(p, c, new String[]{"fit", "9"}).contains("needs Crafting"), "Crafting 20 to fit it");
        c.base[Rules.P] = 10;
        c.base[Rules.A] = 10;
        String r = Accessories.command(p, c, new String[]{"fit", "9"});
        assertTrue(r.startsWith("Fitted the Reinforced plates"), r);
        ItemStack hand = p.getInventory().getItemInMainHand();
        Character.Worn w = Items.worn(hand);
        assertEquals("Armour shells=Reinforced plates", w.upgrades());
        assertEquals(80, w.condition(), 1e-6, "its condition kept");
        assertTrue(StorageTest.lore(hand).contains("fitted: Reinforced plates"), StorageTest.lore(hand));
        Items.setCondition(hand, 50);
        assertTrue(StorageTest.lore(hand).contains("fitted: Reinforced plates"), "a hit's wear keeps the line");
        assertEquals("Armour shells=Reinforced plates", Items.worn(Items.piece(w)).upgrades(), "a piece made again keeps them");
        String off = Accessories.command(p, c, new String[]{"fit", "off", "Armour", "shells"});
        assertTrue(off.startsWith("Took the Reinforced plates off"), off);
        assertEquals("", Items.worn(p.getInventory().getItemInMainHand()).upgrades());
        int back = 0;
        for (ItemStack it : p.getInventory().getContents()) if (it != null && Upgrades.design(Items.id(it)) != null) back += it.getAmount();
        assertEquals(1, back, "the plates back in the pack");
    }
}
