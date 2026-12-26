package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** What each level is good for (the 211th): {@code data/guide.json} says what the rules do (after a change: Lore `_tools/fallout_guide.py`). */
class GuideTest extends MockGame {

    @Test
    void everyAttributeAndEverySkillAPlayerSeesHasItsPage() {
        for (String a : Rules.SPECIAL) assertEquals(10, Guide.ROWS.get(a).levels.size(), a);
        for (Rules.Skill s : Rules.SKILLS) assertEquals(!Rules.HIDDEN.contains(s.name()), Guide.has(s.name()), s.name());
        for (Guide.Row r : Guide.ROWS.values()) {
            assertFalse(r.en.isBlank() || r.cs.isBlank() || r.levels.isEmpty(), r.name);
            for (Guide.Line l : r.levels) assertFalse(l.en.isBlank() || l.cs.isBlank(), r.name + " " + l.at);
        }
    }

    @Test
    void theAttributesSayWhatTheRulesDo() {
        java.util.Map<String, String> kinds = java.util.Map.of("9mm pistol", "pistols", "7.62 assault rifle", "assault rifles", "Pump shotgun", "assault rifles, shotguns", "Hunting rifle", "hunting", "5.56 light machine gun", "light machine guns",
                "7.62 machine gun", "7.62 machine guns", "12.7 anti-materiel rifle", "anti-materiel rifles", "12.7 heavy machine gun", "12.7 heavy machine guns", "Laser rifle", "laser, plasma and Gauss rifles", "Sledgehammer", "sledgehammers");
        for (int n = 1; n <= 10; n++) {
            String[] said = (Guide.at("Strength", n) + " ").split("still too heavy: ");   // the 212th: the types it adds, the types still out
            for (var k : kinds.entrySet()) {
                int need = Battle.GEAR.get(k.getKey()).minStrength;
                assertEquals(need == n, said[0].contains(" " + k.getValue()) && !(k.getValue().equals("pistols") && n != 3), n + ": adds " + k.getValue() + "? " + said[0]);
                if (!k.getValue().startsWith("laser")) assertEquals(need > n, said.length > 1 && said[1].contains(k.getValue()), n + ": without " + k.getValue() + "? " + Guide.at("Strength", n));
            }
            int[] a = {5, n, n, 5, n, n, 5};
            assertTrue(Guide.at("Agility", n).startsWith(Rules.ap(a) + " AP"), "" + n);
            assertTrue(Guide.at("Agility", n).endsWith("AC " + Rules.ac(a)));
            assertTrue(Guide.at("Perception", n).startsWith("Initiative " + Rules.initiative(a) + "; sees " + n * Senses.SEE + " blocks, hears " + n * Senses.HEAR + ";"));
            int far = Combat.distanceTerm(20, n, "", false);
            assertTrue(Guide.at("Perception", n).endsWith((far > 0 ? "+" : "−") + Math.abs(far)), Guide.at("Perception", n) + " / " + far);
            assertTrue(Guide.at("Intelligence", n).startsWith(Rules.skillPointsPerLevel(a, 5) + " skill points"));
        }
        for (Guide.Row r : Guide.ROWS.values()) if (r.kind.equals("attribute")) for (Rules.Skill s : Rules.SKILLS) {   // what a point adds to a skill's start
            if (Rules.HIDDEN.contains(s.name()) || s.name().equals("Gambling")) continue;
            int i = List.of(Rules.SPECIAL).indexOf(r.name);
            int[] lo = {5, 5, 5, 5, 5, 5, 5}, hi = {5, 5, 5, 5, 5, 5, 5};
            hi[i]++;
            assertEquals(s.base().applyAsDouble(hi) - s.base().applyAsDouble(lo), r.skills.getOrDefault(s.name(), 0), 1e-9, r.name + " to " + s.name());
        }
    }

    @Test
    void theSkillsNameEveryPerkAtItsGateAndCountEveryRecipe() {
        for (Data.Perk k : Data.PERKS.values()) {
            if (!k.also().isEmpty()) continue;
            for (Data.Alt a : k.alts()) for (String s : a.skills()) if (Guide.has(s) || s.equals("Unarmed"))
                assertTrue(Guide.ROWS.get(s.equals("Unarmed") ? "Athletics" : s).levels.stream().anyMatch(l -> l.perk && l.at == (int) a.value() && (l.en + ", ").contains(k.name() + ", ")), k.name() + " at " + s + " " + a.value());
        }
        for (Rules.Skill s : Rules.SKILLS) {
            if (!Guide.has(s.name())) continue;
            long recipes = Production.RECIPES.values().stream().filter(r -> s.name().equals(r.skill)).count();
            int said = 0;
            for (Guide.Line l : Guide.ROWS.get(s.name()).levels) if (l.work && l.en.contains(" recipe")) said += Integer.parseInt(l.en.substring(0, l.en.indexOf(' ')));
            assertEquals(recipes, said, s.name());
        }
    }

    @Test
    void theConstantsItQuotes() {
        assertEquals(50, Battle.FAST_SKILL);
        assertEquals(150, Battle.PIERCING_SKILL);
        assertEquals(40, Hack.LOOK);
        assertEquals(100, Hack.VOICE);
        assertEquals(9, Hack.length("security-robot"));
        assertEquals(131, Hack.strength("security-robot"), 1);
        assertEquals(178, Hack.strength("humanoid-heavy"), 1);
        assertEquals(106, Hack.strength("drone-rifle"), 1);
        assertEquals(20, Accessories.FIT_CRAFTING);
        assertEquals(75, Caravans.DEAL_SKILL);
        assertEquals(30, Loot.TRAIL_NEED);
        assertEquals(40, Flesh.BLOOD_NEED);
        assertArrayEquals(new int[]{40, 50, 70, 90}, java.util.Arrays.stream(Programs.Task.values()).mapToInt(t -> t.need).toArray());
        assertEquals(30, Programs.STEP);
        assertEquals(75, ShelterAi.PICK, 1e-9);
        assertEquals(50, ShelterAi.FORCE, 1e-9);
        assertEquals(47, Taming.need("dogs"), 1);
        assertEquals(69, Taming.need("wolves"), 1);
        assertEquals(117, Taming.need("tigers"), 1);
        assertEquals(50, Captives.recruitNeed(0));
        assertEquals(90, Chests.need(40, 0, 0.1, false, false, Chests.Hold.LOOSE), 1);
        assertEquals(125, Rules.surgeryMedicine(1, 1, Rules.operationFactor("eyes")), 1);
        assertEquals(167, Rules.surgeryMedicine(1, 1, Rules.operationFactor("brain")), 1);
        assertEquals(1 / 6.0, Rules.xpShare(6, 0), 0.01);
        assertEquals(0.25, Rules.xpShare(6, 100), 0.01);
        assertEquals(0.5, Rules.xpShare(6, 200), 0.01);
        assertEquals(1, Rules.xpShare(6, 250), 1e-9);
        assertEquals(42, Combat.jamNeed(0.749) * 2 - 60, 1e-9, "Crafting 42 clears a jam just under three quarters");
        for (int[] x : new int[][]{{0, 10}, {25, 15}, {50, 20}, {75, 25}, {100, 30}}) assertEquals(x[1], Combat.kitRepair(0, x[0], false), 1e-9);
        assertEquals(0.6, Driving.hand(0, true), 1e-9);
        assertEquals(1, Driving.hand(50, true), 1e-9);
        assertEquals(1.8, Driving.hand(150, true), 1e-9);
        assertEquals(1, Driving.steady(50), 1e-9);
        assertEquals(0, Driving.steady(150), 1e-9);
        assertEquals(3, Driving.force(300), 1e-9);
        assertEquals(0.05, Driving.takes(300), 1e-9);
        assertEquals(4, Training.atOnce(50));
        assertEquals(0, Training.orderAp(100));
        assertEquals(2, Talks.buyFactor(-100), 1e-9);
        assertEquals(0.25, Talks.sellFactor(-100), 1e-9);
        assertEquals(1, Rules.fallDice(6));
    }

    @Test
    void itIsShownAtTheCreationAndOnTheSheet() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        SheetView.open(p, c, SheetView.Page.SKILLS);
        click("What does each skill do?");
        Ui.Page pg = click("Guns " + Math.round(c.skill("Guns")));
        assertTrue(pg.toString().contains("fast fire"), "its levels");
        SheetView.open(p, c, SheetView.Page.OVERVIEW);
        click("What does each attribute do?");
        assertTrue(click("Strength " + c.attr(Rules.S, true)).toString().contains("still too heavy"));
        Set<String> tips = new HashSet<>();
        Character d = new Character();
        d.applyTemplate("Human");
        Forms.startPoints(d);
        Forms.attributes(p, plugin, d, "");
        assertTrue(page().toString().contains("at 6: " + Guide.at("Strength", 6)), "the + says what one more brings");
        click("What does each skill do?");
    }
}
