package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 98 (Marek 12-14, 43rd: *"98 - change unit weight. That is why we have the weight as a property."*; 40th, on 96: *"Change just the
 * weight instead"*): a dear name of a material row has a lighter unit, so that a unit of each costs about the row's; the recipes are
 * written in kilos and counted in the names' units.
 */
class NameWeightTest extends MockGame {

    static Production.Recipe recipe(String name) {
        return Production.RECIPES.values().stream().filter(r -> r.name.equals(name)).findFirst().orElseThrow();
    }

    @Test
    void aDearNameHasALighterUnit() {
        assertEquals(0.05, Production.nameKg("Chemicals", "Potash"), 1e-9, "a handful of potash a unit");
        assertEquals(0, Production.nameKg("Chemicals", "Lye"), 1e-9, "the row's cheapest name keeps the row's unit");
        assertEquals(0.05, Items.kg(Items.storeId("Chemicals", 1, 1, "Potash")), 1e-9);
        assertEquals(1, Items.kg(Items.storeId("Chemicals", 1, 1, "Lye")), 1e-9);
        assertEquals(0.25, Items.kg(Items.storeId("Stone and glass", 2, 1, "Rough glass")), 1e-9);
    }

    @Test
    void aWeaponWeighsItsOwnKgNotItsParts() {
        // 99 (44th: *"Weigth of the final armor/weapons does not need to be equal to weight of its parts"*); 161 (a), 12-17: the parts
        // go by the fighting worth, the weight stays its work's parts' kg (`designs.json` "kg")
        int n = 0;
        for (Production.Design d : Production.DESIGNS.values()) {
            if (d.kg <= 0 || d.drone != null || d.armour()) continue;
            assertEquals(d.kg, Items.kg(Items.madeId(d)), 1e-9, d.name);
            n++;
        }
        assertTrue(n > 100, "the weapons and the rest carry their kg: " + n);
        // a thing whose parts by its fighting worth weigh otherwise than it does weighs its own kg (which one moves with the sim's record)
        int differ = 0;
        for (Production.Design d : Production.DESIGNS.values()) {
            if (d.kg <= 0 || d.drone != null || d.armour()) continue;
            double parts = d.parts.stream().mapToDouble(p -> p.count * Items.unitKg(p.type, p.tier)).sum() / d.makes;
            if (Math.abs(parts - d.kg) > 0.25 * d.kg) { assertEquals(d.kg, Items.kg(Items.madeId(d)), 1e-9, d.name + ", parts " + parts); differ++; }
        }
        assertTrue(differ > 10, "many things' parts by worth weigh otherwise than they do: " + differ);
    }

    @Test
    void theRecipesCountInTheNamesUnits() {
        Production.Recipe melt = recipe("Melt glass");
        Production.Ttr flux = melt.inputs.stream().filter(i -> i.type.equals("Chemicals") && i.tier == 1).findFirst().orElseThrow();
        assertEquals(List.of("Potash", "Soda"), flux.items, "42nd: potash or soda");
        assertEquals(40, flux.count, "2 kg of flux in 50 g units");
        assertEquals(32, melt.makes.get(0).count, "8 kg of glass in 250 g units");
        Production.Recipe remelt = recipe("Remelt broken glass");
        assertEquals(200, remelt.inputs.get(0).count, "10 kg of cullet in 50 g units");
        assertEquals(36, remelt.makes.get(0).count);
    }
}
