package cz.lollywood.falloutak;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The crossbow against the bow (Marek 12-12: "crossbows should need less strength, but need more AP/shot, being less effective with
 * high strength. Bows also get strength bonus which crossbow do not get."): against every bow of its tier and rarity a crossbow needs
 * less Strength and more AP a shot, and no crossbow adds the archer's Strength to its damage.
 */
class CrossbowRuleTest {

    @Test
    void aCrossbowNeedsLessStrengthMoreApAndTakesNoStrengthDamage() throws Exception {
        com.google.gson.JsonArray rows;
        try (var in = CrossbowRuleTest.class.getResourceAsStream("/data/weapons.json")) {
            rows = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("rows");
        }
        int crossbows = 0, pairs = 0;
        for (JsonElement ce : rows) {
            JsonObject c = ce.getAsJsonObject();
            if (!c.has("crossbow") || !c.get("crossbow").getAsBoolean()) continue;
            crossbows++;
            String name = c.get("name").getAsString();
            assertEquals(0, c.has("str_dmg") ? c.get("str_dmg").getAsDouble() : 0, 1e-9, name + ": no Strength damage");
            assertEquals(0, Battle.GEAR.get(name).strDmg, 1e-9, name + ": none in the battle either");
            for (JsonElement be : rows) {
                JsonObject b = be.getAsJsonObject();
                boolean bow = "Bows".equals(b.get("skill").getAsString()) && !b.has("crossbow") && "Arrows".equals(b.has("ammo") ? b.get("ammo").getAsString() : "");
                if (!bow || b.get("tier").getAsInt() != c.get("tier").getAsInt() || b.get("rarity").getAsInt() != c.get("rarity").getAsInt()) continue;
                pairs++;
                assertTrue(c.get("str").getAsInt() < b.get("str").getAsInt(), name + " needs less Strength than the " + b.get("name").getAsString());
                // 167 (12-18): a shot WITH its reload (a bow's Fallout 2 one, a crossbow's own, GURPS's Ready 4 to 2)
                int cc = c.get("ap").getAsInt() + (c.has("reload") ? c.get("reload").getAsInt() : 2), bc = b.get("ap").getAsInt() + (b.has("reload") ? b.get("reload").getAsInt() : 2);
                assertTrue(cc > bc, name + " takes more AP a shot with its reload than the " + b.get("name").getAsString());
            }
        }
        assertTrue(crossbows >= 4, "the four crossbows");
        assertTrue(pairs >= 3, "a bow beside them: T2 R1, T3 R1, T3 R2");
    }
}
