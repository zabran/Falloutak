package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * THE POISONS AND THEIR DARTS (TODO 11-12, 0.127.0; 07-ITEMS §4, RULED 11-28: four tiers, refining doubles the dose, every poison R2,
 * Marek: *"Since all poisons are same, I agree to just make them all R2."*; the darts put their Poison into the target by the survival
 * system's own bar).
 */
class PoisonDartsTest {

    private static int[] ttr(String name) {
        for (Production.Named n : Production.TYPES.get("Chemicals").items) if (n.name.equals(name)) return new int[]{n.tier, n.rarity};
        return null;
    }

    private static Production.Recipe recipe(String name) {
        for (Production.Recipe r : Production.RECIPES.values()) if (r.name.equals(name)) return r;
        return null;
    }

    private static boolean has(List<Production.Ttr> l, int tier, int rarity, int count) {
        for (Production.Ttr t : l) if (t.type.equals("Chemicals") && t.tier == tier && t.rarity == rarity && t.count == count) return true;
        return false;
    }

    private static Battle.Target body(String name, int hp) {
        return new Battle.Target(name, hp, 5, 0, 0, new int[]{5, 6, 5, 5, 5, 6, 5}, 50);
    }

    @Test
    void everyPoisonIsR2OfItsTier() {
        assertArrayEquals(new int[]{1, 2}, ttr("Aconite"));
        assertArrayEquals(new int[]{2, 2}, ttr("Refined aconite"));
        assertArrayEquals(new int[]{2, 2}, ttr("Radmie venom"), "the same dose (30) as the refined aconite");
        for (String n : List.of("Refined venom", "Moonseed extract", "Strychnos extract")) assertArrayEquals(new int[]{3, 2}, ttr(n), n);
        assertArrayEquals(new int[]{4, 2}, ttr("Purified toxin"));
        assertArrayEquals(new int[]{1, 3}, ttr("Moonseed vine"), "the living plants, kept like the ephedra");
    }

    @Test
    void refiningTwoMakesOneATierUp() {
        Production.Recipe a = recipe("Refine poison"), b = recipe("Refine poison further"), x = recipe("Extract poison"), t = recipe("Purify toxin");
        for (Production.Recipe r : new Production.Recipe[]{a, b, x, t}) assertNotNull(r);
        assertTrue(has(a.inputs, 1, 2, 2) && has(a.makes, 2, 2, 1), "2 Tier I poisons -> 1 Tier II");
        assertTrue(has(b.inputs, 2, 2, 2) && has(b.makes, 3, 2, 1), "2 Tier II -> 1 Tier III");
        assertTrue(a.atStart() && b.atStart(), "refining any existing poison (Marek): no card");
        assertTrue(has(x.inputs, 1, 3, 2) && has(x.makes, 3, 2, 1), "the living plants -> Tier III");
        assertEquals("research", x.known);
        assertEquals("research", t.known, "Tier IV: the special refining, a research card");
        assertEquals("Biochem lab", t.building);   // 25th: Tier IV chemistry its own building
        assertEquals(4, t.tier);
        assertTrue(has(t.makes, 4, 2, 1));
        for (Production.Recipe r : Production.RECIPES.values())
            for (Production.Ttr m : r.makes) assertFalse(m.items.contains("Aconite"), r.name + ": the aconite is found only (it shares salt's row)");
    }

    @Test
    void theDartsAreAnAssemblyOfADartAndThePoison() {
        int tier = 0;
        for (String n : List.of("Aconite darts", "Venom darts", "Poison darts", "Toxin darts")) {
            tier++;
            Production.Design d = Production.design("Darts", n);
            assertNotNull(d, n);
            assertEquals(tier, d.tier, n);
            boolean poison = false;
            for (Production.Part p : d.parts) if (p.type.equals("Chemicals") && p.rarity(d) == 2 && p.tier == tier && p.count == 3) poison = true;
            assertTrue(poison, n + ": three doses of its tier's poison (R2)");
            assertEquals(3, d.makes, n + ": three darts, a dose each");
        }
    }

    @Test
    void theLoadNamesItsDose() {
        assertEquals(15, Battle.poisonDose("Darts|Aconite darts"));
        assertEquals(30, Battle.poisonDose("Darts|Venom darts"));
        assertEquals(60, Battle.poisonDose("Darts|Poison darts"));
        assertEquals(120, Battle.poisonDose("Darts|Toxin darts"));
        assertEquals(0, Battle.poisonDose("Darts|Plain darts"));
        assertEquals(0, Battle.poisonDose("Darts|Knockout darts"));
        assertEquals(0, Battle.poisonDose(null));
    }

    @Test
    void theDoseFillsHisBarAndItsStageTakesHisAttributes() {
        Battle.Target t = body("Raider", 30);
        int[] base = t.a.clone();
        assertEquals(40, Battle.poisonMax(t), 1e-9, "a man's bar: 40");
        StringBuilder log = new StringBuilder();
        Battle.poisonDart(t, 15, log);
        assertEquals(15, t.poison, 1e-9);
        assertTrue(log.toString().contains("Advanced Poisoning"), log.toString());   // 37.5 %
        assertEquals(base[Rules.P] - 2, t.a[Rules.P]);
        assertEquals(base[Rules.I] - 2, t.a[Rules.I]);
        assertEquals(base[Rules.A], t.a[Rules.A], "Advanced takes no Agility");
        Battle.poisonDart(t, 15, log);   // 75 %: Deadly, from his own attributes (the stages are not summed)
        assertEquals(base[Rules.P] - 4, t.a[Rules.P]);
        assertEquals(base[Rules.A] - 2, t.a[Rules.A]);
        assertEquals(base[Rules.S] - 2, t.a[Rules.S]);
        assertFalse(t.dead);
        Battle.poisonDart(t, 15, log);
        assertTrue(t.dead, "a full bar stops his heart");
        assertTrue(log.toString().contains("the heart stops"), log.toString());
    }

    @Test
    void aBiggerBodyHoldsMore() {
        Battle.Target beast = body("Radmie", 90);
        beast.melee = true;
        beast.massKg = 70 * 27;   // TODO 41: the bar by the body's mass, 27 × a man's = 3 × his 40
        assertEquals(120, Battle.poisonMax(beast), 1e-9);
        StringBuilder log = new StringBuilder();
        Battle.poisonDart(beast, 30, log);
        assertFalse(beast.dead);
        assertTrue(log.toString().contains("in it") && log.toString().contains("Advanced"), log.toString());
        Battle.Target other = body("Radmie 2", 90);
        other.massKg = 70 * 27;
        Battle.poisonDart(other, 120, log);
        assertTrue(other.dead, "the Tier IV dose: very hard to survive (Marek)");
    }

    @Test
    void attributesNeverUnderOne() {
        Battle.Target t = new Battle.Target("Weakling", 30, 5, 0, 0, new int[]{1, 2, 1, 1, 1, 1, 1}, 30);
        Battle.poisonDart(t, 34, new StringBuilder());   // 85 %: Fatal, Perception -6
        assertEquals(1, t.a[Rules.P]);
        assertEquals(1, t.a[Rules.S]);
        List<Integer> all = new ArrayList<>();
        for (int v : t.a) all.add(v);
        assertTrue(all.stream().allMatch(v -> v >= 1), all.toString());
    }
}
