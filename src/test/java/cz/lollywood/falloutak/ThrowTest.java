package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** The throw's one law (Marek 12-31, the 267th-268th): Strength, weight and shape, no cap and no range of its own on any thing thrown. */
class ThrowTest extends MockGame {
    static Character strong(int s) {
        Character c = Character.sample("Eda");
        c.created = true;
        c.effects.clear();
        c.traits.clear();
        c.base[Rules.S] += s - c.attrs(false)[Rules.S];
        assertEquals(s, c.attrs(false)[Rules.S]);
        return c;
    }

    @Test
    void theWeightAndTheArmDecide() {
        assertEquals(15, Combat.throwBlocks(5, 0.4, 1), 1e-9, "Fallout's frag grenade at Strength 5");
        assertEquals(27, Combat.throwBlocks(9, 0.4, 1), 1e-9, "the 267th: no cap");
        double metres = 6.28 / Combat.THROW;
        assertEquals(35, metres * Combat.throwBlocks(5, 0.4, 1), 0.5, "FM 3-23.30: the average soldier's 0.4 kg, 35 m");
        assertEquals(4, metres * Combat.throwBlocks(5, 7.26, 1), 0.2, "a man's shot");
        assertTrue(Combat.throwBlocks(5, 0.8, 1) < Combat.throwBlocks(5, 0.4, 1), "the heavier the nearer");
    }

    @Test
    void everyThrownThingFollowsIt() {
        for (Battle.Weapon w : Battle.GEAR.values()) {
            if (!w.thrown) continue;
            assertTrue(w.kg > 0, w.name + " has no weight");
            assertEquals(Math.round(Combat.throwBlocks(5, w.kg, w.shape)), w.range, w.name + ": its row's range is a man's of Strength 5");
            Character five = strong(5), nine = strong(9);
            assertEquals(Math.max(1, Math.round(Combat.throwBlocks(9, w.kg, w.shape))), Battle.reach(nine, w), w.name);
            assertTrue(Battle.reach(nine, w) > Battle.reach(five, w), w.name + ": the stronger the farther");
            Production.Design d = Production.design("Throwing weapons", w.name);
            if (w.throwsName.isEmpty()) assertEquals(d.kg, w.kg, 1e-9, w.name + ": the design's own mass");
        }
        Map<String, Battle.Weapon> g = Battle.GEAR;
        assertEquals(2, g.get("Spear-thrower").shape, 1e-9);
        assertEquals(0.8, g.get("Throwing knife").shape, 1e-9, "thrown flat");
        assertEquals(1, g.get("Javelin").shape, 1e-9);
        assertEquals(List.of(12, 8, 4), List.of(g.get("Bolas").range, g.get("Lasso").range, g.get("Net").range));
    }

    @Test
    void theGrenadesToo() {
        Character c = strong(5);
        assertEquals(15, Battle.throwRange(c, "grenade"));
        assertEquals(10, Battle.throwRange(c, "firegren"), "0.8 kg: no cap of its own");
        assertEquals(21, Battle.throwRange(strong(10), "firegren"));
        assertEquals(18, Battle.throwRange(c, "flashgren"));
        for (String id : List.of("grenade", "firegren", "gasgren", "flashgren", "empgren", "smokepot", "flare")) assertTrue(Battle.quickKg(id) > 0.1 && Battle.quickKg(id) < 1, id);
        c.perks.add(new Character.Feat("Heave Ho!", "perk", ""));
        assertEquals(30, Battle.throwRange(c, "grenade"), "twice as far");
    }

    /** Question 286 (*"Yes, use their carry limit"*): who goes out for the base carries what he can, and eats by it. */
    @Test
    void crewsAndCaravansCarryWhatEachCan() throws Exception {
        Character sb = strong(8);
        sb.name = "Movers";
        plugin.store.saveNpc("Movers", sb);
        double each = Locals.carries(plugin, "Movers"), plain = Locals.carries(plugin, "");
        assertEquals(sb.capacityKg(), each, 1e-9);
        assertEquals(93, plain, 3, "a plain man");   // the wiki says it
        assertTrue(each > plain);
        Crews.Crew c = new Crews.Crew();
        c.id = "crew9"; c.group = "Movers";
        c.members.addAll(List.of("A", "B", "C"));
        assertEquals(3 * each, Crews.canBring(c, 20), 1e-9);
        assertEquals(2 * each + plain, Caravans.backs("Movers", 2, 1), 1e-9, "the hired man is a plain one");
        assertEquals(Caravans.KEEP_FOOD, Caravans.keepFood(0), 1e-9);
        assertEquals(Caravans.KEEP_FOOD, Caravans.keepFood(25), 1e-9);
        assertTrue(Caravans.keepFood(80) > 1.8 * Caravans.KEEP_FOOD && Caravans.keepFood(80) < 2.5 * Caravans.KEEP_FOOD, "" + Caravans.keepFood(80));
        assertEquals(30, Caravans.pack(160, 100, 2), 1e-9, "the animals first");
    }

    /** The 267th: *"Engineering is supposed to be mainly about electronics and crafting about common things"*. */
    @Test
    void commonThingsAreCraftings() {
        for (String n : List.of("Palisades", "Melee weapons I R2", "Armour I R2", "Bellows furnace", "Hide tents")) {
            Research.Card k = Research.CARDS.values().stream().filter(x -> x.name.equals(n)).findFirst().orElseThrow();
            assertEquals("Crafting", k.science, n);
        }
        for (Research.Card k : Research.CARDS.values()) if (k.tier == 1) assertNotEquals("Engineering", k.science, k.name + ": nothing of Tier I is electronics");
    }
}
