package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;
import org.bukkit.inventory.ItemStack;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * RULED 12-04 (4) (Marek: *"it should be always possible to use higher R for lower R recipes as well with the effect being slightly
 * increased"*): a run whose output lands below its rarity gives a little more; an assembly may take the better parts (the player's
 * choice), a weapon or a piece then a little better, the other things a little more [the 10 % a step EXAMPLE].
 */
class BetterRarityTest extends MockGame {

    @Test
    void aRunsHigherRarityLandingLowerGivesALittleMore() {
        assertEquals(1.0, Production.stepUp(0), 1e-9);
        assertEquals(1.1, Production.stepUp(1), 1e-9);
        assertEquals(1.2, Production.stepUp(2), 1e-9);
        assertEquals(1.0, Production.stepUp(-1), 1e-9, "never less");
        Production pr = new Production();
        Production.Building wb = pr.build("Workbench", 1, "W");
        Base base = new Base(null);
        Production.Recipe leach = ProductionTest.recipe("leach-lye");
        ProductionTest.Crew crew = SaltLivestockTest.crew("Chemistry");
        base.addUnits("Fuel", 1, 2, 1000);   // R2 fuel (Ropák oil) and R2 water: the lye cannot be R2 (Chemicals I R2 is the salt's)
        base.addUnits("Water", 1, 2, 50);
        base.addUnits("Gear and tools", 3, 1, 2);
        assertTrue(Production.reserved("Chemicals", 1, 2, List.of("Lye")));
        String said = pr.start(wb, leach, 10, 2, crew);
        assertFalse(said.startsWith("!"), said);
        double t = 0;
        for (int d = 0; d < 60 && wb.job != null; d++) { pr.advance(24, t, base, crew, 0); t += 24; }
        assertNull(wb.job, "ten runs done");
        assertEquals(0, base.count("Chemicals", 1, 2), "no R2 lye: the row is the salt's");
        assertEquals(11, base.count("Chemicals", 1, 1), "ten runs of one, a tenth more each: 11");
    }

    @Test
    void anAssemblyMayTakeTheBetterPartsOnlyWhenAsked() {
        Base base = new Base(null);
        Production.Design spear = Production.DESIGNS.values().stream().filter(d -> d.name.equals("Metal spear")).findFirst().orElseThrow();
        int h = spear.parts.get(0).count, l = spear.parts.get(1).count;   // its blade's and shaft's parts (161 (a): by its fighting worth)
        assertEquals("Hard weapon parts", spear.parts.get(0).type);
        base.addUnits("Hard weapon parts", 2, 2, h);   // a better blade (R2) and plain shafts
        base.addUnits("Light weapon parts", 2, 1, l);
        assertEquals(0, base.canAssemble(spear), "its own R1 blade is missing");
        assertTrue(base.betterParts(spear));
        assertEquals(1, base.canAssemble(spear, true), "the R2 blade stands in");
        assertTrue(base.missing(spear).contains("Hard weapon parts II"), "the plain way still says what it lacks");
        double[] got = base.assembleBetter(spear, 1, false);
        assertNotNull(got);
        assertEquals(100, got[0], 1e-9);
        assertEquals(h / (double) (h + l), got[1], 1e-9, "the blade's parts a step up");
        assertEquals(0, base.count("Hard weapon parts", 2, 2));
        assertEquals(0, base.count("Light weapon parts", 2, 1));
        assertNull(base.assembleBetter(spear, 1, false), "nothing left");
        base.addUnits("Hard weapon parts", 2, 1, h);
        base.addUnits("Hard weapon parts", 2, 3, h);
        base.addUnits("Light weapon parts", 2, 1, l);
        got = base.assembleBetter(spear, 1, false);
        assertEquals(2.0 * h / (h + l), got[1], 1e-9, "the best first: the R3 blade (two steps), the R1 one stays");
        assertEquals(h, base.count("Hard weapon parts", 2, 1));
        assertTrue(Works.betterItem(spear), "a weapon: itself better");
    }

    @Test
    void aBetterPieceHasALittleMoreDtAndDrAndKeepsIt() {
        Character c = plugin.character(player());
        c.armour.put("Chest", new Character.Worn("Metal Armor", "Chest", 100));
        int dt = c.dtAt(Rules.Part.TORSO, "Normal");
        double dr = c.drAt(Rules.Part.TORSO, "Normal");
        assertTrue(dt >= 2 && dr > 0, dt + " " + dr);
        c.armour.put("Chest", new Character.Worn("Metal Armor", "Chest", 100, Character.STANDARD, "", 1.5));
        assertTrue(c.dtAt(Rules.Part.TORSO, "Normal") > dt, "DT × 1.5");
        assertTrue(c.drAt(Rules.Part.TORSO, "Normal") > dr, "DR × 1.5");
        Character.Worn w = new Character.Worn("Metal Armor", "Chest", 80, Character.STANDARD, "", 1.1);
        assertEquals(1.1, w.at(50).quality(), 1e-9, "a repair keeps it");
        assertEquals(1.0, new Character.Worn("Metal Armor", "Chest", 80, Character.STANDARD, "", 0).quality(), 1e-9, "an old save: 1");
        ItemStack it = Items.piece(w);
        assertEquals(1.1, Items.worn(it).quality(), 1e-9, "through its item");
        assertEquals(1.0, Items.worn(Items.piece(new Character.Worn("Metal Armor", "Chest", 80))).quality(), 1e-9);
    }

    @Test
    void aBetterWeaponCarriesItsQualityIntoTheFight() {
        Production.Design spear = Production.DESIGNS.values().stream().filter(d -> d.name.equals("Metal spear")).findFirst().orElseThrow();
        ItemStack it = Items.made(spear, 1, 100, 1.1);
        assertEquals(1.1, Items.quality(it), 1e-9);
        assertEquals(1.0, Items.quality(Items.made(spear, 1, 100)), 1e-9);
        assertTrue(it.getItemMeta().lore().toString().contains("+10 %"), it.getItemMeta().lore().toString());
        Battle.State st = new Battle.State();
        Battle.Weapon w = Battle.GEAR.get("Metal spear");
        assertNotNull(w);
        assertEquals(1.0, Battle.quality(st, w), 1e-9);
        st.quality.put(w.tag, Items.quality(it));
        assertEquals(1.1, Battle.quality(st, w), 1e-9, "its damage × 1.1");
    }

    @Test
    void theOtherThingsComeALittleMore() {
        Production.Design darts = Production.DESIGNS.values().stream().filter(d -> d.name.equals("Plain darts")).findFirst().orElseThrow();
        assertFalse(Works.betterItem(darts), "darts: more of them, not better ones");
        var p = player();
        plugin.base.addUnits("Light weapon parts", 1, 2, 10 * darts.parts.get(0).count + 1);   // ten batches' parts and one (A9: by the data)
        String r = Works.giveBetter(p, darts, 5, false);   // 5 batches of 3 from R2 parts: 15 × 1.1 = 16.5
        assertEquals(16, Items.carried(p).getOrDefault(Items.madeId(darts), 0), r);
        assertEquals(0.5, plugin.base.extraCarry.get(darts.key()), 1e-9, "the half carried");
        r = Works.giveBetter(p, darts, 5, false);
        assertEquals(16 + 17, Items.carried(p).getOrDefault(Items.madeId(darts), 0), "16.5 + the half: 17 " + r);
        assertTrue(Works.giveBetter(p, darts, 5, false).startsWith("!"), "one part left");
    }
}
