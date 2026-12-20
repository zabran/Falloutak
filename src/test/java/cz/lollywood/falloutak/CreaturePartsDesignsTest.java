package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * OPEN 68, RULED 12-04 (4) (Marek: *"Add R2 designs that use them."*): an R2 design for each creature part (the claws, the silk, the
 * guard geese's beaks and down), the part at R2 and the rest at R1; the geese's beaks and down as their own rows (RULED 12-04 (2)).
 */
class CreaturePartsDesignsTest extends MockGame {

    static Production.Design design(String cat, String name) {
        return Production.DESIGNS.values().stream().filter(d -> d.category.equals(cat) && d.name.equals(name)).findFirst().orElseThrow();
    }

    static void parts(Production.Design d, Object... want) {   // type, tier, rarity, count ...
        assertEquals(want.length / 4, d.parts.size(), d.name);
        for (int i = 0; i < want.length; i += 4) {
            Production.Part p = d.parts.get(i / 4);
            assertEquals(want[i], p.type, d.name);
            assertEquals(want[i + 1], p.tier, d.name);
            assertEquals(want[i + 2], p.rarity(d), d.name + " " + p.type);
            if ((Integer) want[i + 3] < 0) assertTrue(p.count >= 1, d.name + " " + p.type);   // -1: by its fighting worth (161 (a)), any count
            else assertEquals(want[i + 3], p.count, d.name + " " + p.type);
        }
    }

    @Test
    void eachCreaturePartHasAnR2DesignTheRestAtR1() {
        Production.Design claws = design("Unarmed weapons", "Claw knuckles"), spear = design("Spears", "Beak spear"),
                vest = design("Body armour", "Silk vest"), jacket = design("Body armour", "Down jacket");
        parts(claws, "Hard weapon parts", 1, 2, -1, "Textile", 1, 1, -1);
        parts(spear, "Hard weapon parts", 2, 2, -1, "Light weapon parts", 2, 1, -1);   // 161 (a): the counts by its fighting worth
        parts(vest, "Textile", 1, 2, -1, "Soft armour parts", 1, 1, -1);
        parts(jacket, "Textile", 2, 2, Units.k("Textile", 2), "Textile", 2, 1, Units.k("Textile", 2));   // one old unit each (A9)
        for (Production.Design d : List.of(claws, spear, vest, jacket)) assertEquals(2, d.rarity, d.name);
        assertArrayEquals(new String[]{"Hard weapon parts", "1", "2", "Krtek claws"}, Items.ttrOf(Items.storeId("Hard weapon parts", 1, 2, "Krtek claws")));
        assertArrayEquals(new String[]{"Textile", "1", "2", "Spider silk"}, Items.ttrOf(Items.storeId("Textile", 1, 2, "Spider silk")));
        assertArrayEquals(new String[]{"Hard weapon parts", "2", "2", "Steel beak"}, Items.ttrOf(Items.storeId("Hard weapon parts", 2, 2, "Steel beak")));
        assertArrayEquals(new String[]{"Textile", "2", "2", "Goose down"}, Items.ttrOf(Items.storeId("Textile", 2, 2, "Goose down")));
        Base base = new Base(null);
        base.unlocked.add(claws.key());
        int hc = BaseTest.count(claws, "Hard weapon parts"), tc = BaseTest.count(claws, "Textile");   // by its fighting worth (161 (a))
        base.addUnits("Hard weapon parts", 1, 2, hc, java.util.Collections.nCopies(hc, "Krtek claws"));
        base.addUnits("Textile", 1, 1, tc);
        assertEquals(1, base.canAssemble(claws), "the Krtek's claws and a plain wrap");
        assertFalse(base.betterParts(claws), "nothing better than its own rows");
    }

    @Test
    void theR2WeaponsAreBetterInTheirTierWithoutLiftingTheNext() {
        Battle.Weapon claws = Battle.GEAR.get("Claw knuckles"), wrap = Battle.GEAR.get("Wrapped knuckles"), brass = Battle.GEAR.get("Brass knuckles");
        assertTrue(claws.maxDmg > wrap.maxDmg, "a cut: more damage");
        assertEquals(wrap.strDmg, claws.strDmg, 1e-9, "163, the 97th: a punch scales with Strength as a punch, whatever is on the fist");
        assertEquals(brass.strDmg, Battle.GEAR.get("Spiked glove").strDmg, 1e-9, "the spiked glove as the knuckles (it took a knife's impaling x2)");
        assertTrue(claws.maxDmg < brass.maxDmg, "Tier II still above it");
        assertTrue(claws.maxHealth > wrap.maxHealth);
        assertEquals(3, brass.minDmg, "the brass knuckles unchanged (3-6)");
        assertEquals(6, brass.maxDmg);
        Battle.Weapon beak = Battle.GEAR.get("Beak spear"), metal = Battle.GEAR.get("Metal spear"), steel = Battle.GEAR.get("Steel spear");
        assertEquals(metal.maxDmg, beak.maxDmg, "the forged spear's thrust");
        assertEquals(0.1, beak.pen, 1e-9, "its harder point through armour");
        assertEquals(0, metal.pen, 1e-9);
        assertTrue(beak.maxHealth > metal.maxHealth);
        assertEquals(24, steel.maxDmg, "the steel spear unchanged (9-24)");
    }

    @Test
    void theR2PiecesSilkAgainstABladeDownAgainstTheCold() {
        Data.Armour vest = Data.ARMOUR.get("Silk vest"), jacket = Data.ARMOUR.get("Down jacket"), arctic = Data.ARMOUR.get("Arctic gear");
        assertEquals(1, vest.tier());
        assertEquals(2, vest.rarity());
        assertTrue(vest.dt("Normal") >= 1 && vest.weightKg() <= 1.0, "light and tough");
        assertEquals(2, jacket.rarity());
        assertTrue(jacket.dr("Isolation") > arctic.dr("Isolation"), "warmer than the arctic gear's down");
        assertTrue(jacket.weightKg() < arctic.weightKg() * arctic.shares().get("Chest"), "and lighter than its chest");
        Character c = plugin.character(player());
        double bare = c.outfit()[0];
        c.armour.put("Chest", new Character.Worn("Down jacket", "Chest", 100));
        double warm = c.outfit()[0];
        assertTrue(warm > bare, "it warms: " + bare + " -> " + warm);
        c.armour.put("Chest", new Character.Worn("Down jacket", "Chest", 100, Character.STANDARD, "", 1.1));
        assertTrue(c.outfit()[0] > warm, "from better parts, a little warmer (RULED 12-04 (4))");
    }

    @Test
    void theGeeseGiveTheirBeaksAndDown() {
        Production.Recipe kill = Production.RECIPES.get("slaughter-a-goose"), fat = Production.RECIPES.get("fatten-and-slaughter-a-goose"),
                down = Production.RECIPES.get("gather-goose-down");
        assertNotNull(down);
        for (Production.Recipe r : List.of(kill, fat)) {
            Production.Ttr beak = r.makes.stream().filter(m -> m.type.equals("Hard weapon parts")).findFirst().orElseThrow();
            assertEquals(List.of("Steel beak"), beak.items, r.name);
            assertEquals(2, Production.landing(beak, beak.tier, 1), r.name + ": its own row, R2");
        }
        Production.Ttr d = down.makes.get(0);
        assertEquals(List.of("Goose down"), d.items);
        assertEquals(2, Production.landing(d, d.tier, 1));
        assertTrue(down.inputs.get(0).tool, "the flock is kept");
        Arena.Part p = Arena.FOES.get("guardgeese").parts().get(0);
        assertEquals("Steel beak", p.name());
        assertEquals(2, p.tier());
        assertEquals(2, p.rarity());
    }

    @Test
    void aNamedOutputLandsOnlyWhereItsNameLives() {
        Production.Recipe weave = Production.RECIPES.get("weave-cloth"), filters = Production.RECIPES.get("gas-filters");
        Production.Ttr cloth = weave.makes.get(0), filter = filters.makes.get(0);
        assertEquals(1, Production.landing(cloth, 2, 2), "silk woven at R2: woven cloth, R1 (the R2 row is the down's)");
        assertEquals(1, Production.landing(filter, 2, 2), "an R2 gas filter does not exist: R1");
        Production.Recipe rework = Production.RECIPES.get("rework-weapon-parts-i-into-ii");
        assertEquals(1, Production.landing(rework.makes.get(0), 2, 2), "reworked claws: Hard weapon parts II R1 (the R2 row is the beaks')");
        Production.Ttr panel = Production.RECIPES.get("stitch-leather-panels").makes.get(0);
        assertEquals(2, Production.landing(panel, 2, 2), "a nameless output still takes an empty row: R2 panels for Tier II R2 armour");
    }
}
