package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** The 212th: men eaten, Tier I to IV, what it brings, what it costs, who saw it and the law on the dead. */
class FleshTest extends MockGame {
    private static final Random LOW = new Random() { @Override public double nextDouble() { return 0; } @Override public int nextInt(int b) { return 0; } };

    @AfterEach
    void law() { Flesh.lawful = Flesh.LAWFUL; }

    private static Character eater(String... traits) {
        Character c = new Character();
        for (String t : traits) c.traits.add(new Character.Feat(t, "", ""));
        return c;
    }

    private static int strength(Character c) { return c.attr(Rules.S, false); }

    @Test
    void aMealForEveryTierEachInItsRow() {
        List<Object[]> rows = List.of(new Object[]{Flesh.RAW, 1, 1}, new Object[]{Flesh.STEW, 2, 1}, new Object[]{Flesh.CLEAN, 3, 1}, new Object[]{Flesh.DISH, 3, 3}, new Object[]{Flesh.CULTURED, 4, 1});
        for (Object[] r : rows) {
            Production.Named n = Production.TYPES.get("Food").items.stream().filter(x -> x.name.equals(r[0])).findFirst().orElseThrow();
            assertEquals(r[1], n.tier, n.name);
            assertEquals(r[2], n.rarity, n.name);
        }
        for (String made : List.of(Flesh.STEW, Flesh.DISH, Flesh.CULTURED)) assertEquals(1, Production.makersOf(made).size(), made);
        // no cheaper than their neighbours: the same food in for the same food out
        Production.Recipe stew = Production.RECIPES.get("cook-a-strange-goulash"), meat = Production.RECIPES.get("cook-wasteland-meat");
        assertEquals(meat.hours, stew.hours);
        assertEquals(meat.inputs.get(0).count, stew.inputs.get(0).count);
        assertEquals(meat.makes.get(0).count, stew.makes.get(0).count);
    }

    @Test
    void itMakesStrongAndTheShakesStay() {
        Character c = eater();
        int s = strength(c), a = c.attr(Rules.A, false);
        String r = Meals.eat(c, 2, 1, Flesh.STEW, QuietDice.QUIET);
        assertTrue(r.contains("Strength +1 for 4 h"), r);
        assertEquals(s + 1, strength(c));
        assertEquals(a, c.attr(Rules.A, false));
        r = Meals.eat(c, 2, 1, Flesh.STEW, LOW);
        assertTrue(r.contains("hands will not be still"), r);
        assertEquals(a - 1, c.attr(Rules.A, false));
        Meals.eat(c, 1, 1, Flesh.RAW, LOW);
        assertEquals(a - 2, c.attr(Rules.A, false), "again and again");
        assertEquals(1, c.effects.stream().filter(e -> e.slot().equals("flesh:shakes")).count(), "one line on the sheet");
        Character g = eater("Garrakg Returnz");
        int ga = g.attr(Rules.A, false);
        Meals.eat(g, 2, 1, Flesh.STEW, LOW);
        assertEquals(ga, g.attr(Rules.A, false), "as any other meat");
        Character t = eater();
        int ta = t.attr(Rules.A, false), ts = strength(t);
        assertTrue(Meals.eat(t, 4, 1, Flesh.CULTURED, LOW).contains("2040s ration"));
        assertEquals(ta, t.attr(Rules.A, false), "grown, never sick");
        assertEquals(ts + 1, strength(t));
        Character d = eater();
        int e0 = d.attr(Rules.E, false), s0 = strength(d);
        Meals.eat(d, 3, 3, Flesh.DISH, QuietDice.QUIET);
        assertTrue(d.attr(Rules.E, false) > e0 && strength(d) > s0, "the dish: both");
        assertEquals("", Flesh.text("Cooked meat"));
        assertTrue(Flesh.text(Flesh.RAW).contains("it was a man") && !Flesh.text(Flesh.CULTURED).contains("it was a man"));
    }

    @Test
    void whoeverSawItRemembersAMonth() {
        Character c = eater("Garrakg Returnz");
        int ch = c.attr(Rules.C, false);
        Feats.state(c, false, false);
        assertEquals(ch, c.attr(Rules.C, false), "nobody knows");
        c.fleshSeen = c.now();
        Feats.state(c, false, false);
        assertEquals(ch - 2, c.attr(Rules.C, false));
        c.fleshSeen = c.now() - 24 * Flesh.SEEN_DAYS;
        Feats.state(c, false, false);
        assertEquals(ch, c.attr(Rules.C, false), "forgotten");
        PlayerMock p = player();
        assertEquals("", Flesh.seen(p, plugin.character(p)), "alone");
        assertTrue(plugin.character(p).fleshSeen < 0);
        player().teleport(p.getLocation());
        assertTrue(Flesh.seen(p, plugin.character(p)).contains("Somebody saw you"));
        assertEquals("", Flesh.seen(p, plugin.character(p)), "said once");
    }

    @Test
    void offADeadManByHisFoodAndNeverTwice() {
        PlayerMock p = player();
        Battle.Target t = Arena.target(Arena.FOES.get("raider"), "a raider", new Random(1));
        Loot.Body x = new Loot.Body(t, new Random(1));
        assertTrue(Flesh.butcher(plugin, p, x).startsWith("!"), "he lives");
        x.dead = true;
        String r = Flesh.butcher(plugin, p, x);
        assertFalse(r.startsWith("!"), r);
        int n = 0;
        for (org.bukkit.inventory.ItemStack it : p.getInventory().getContents()) if (it != null && Items.storeId("Food", 3, 1, Flesh.CLEAN).equals(Items.id(it))) n += it.getAmount();
        assertEquals(Flesh.portions(plugin.character(p).skill("Survival")), n, "a raider eats clean food");
        assertTrue(n >= 20 && n <= 40);
        assertTrue(Flesh.butcher(plugin, p, x).startsWith("!"));
        assertEquals(Flesh.RAW, Flesh.fleshOf(new Loot.Body(Arena.target(Arena.FOES.get("trader"), "a trader", new Random(1)), new Random(1))));
    }

    @Test
    void theLawOnTheDead() {
        Population pop = new Population();
        assertEquals(Flesh.BURIED, Society.law(pop, Flesh.LAW));
        double before = Society.lawsFavour(pop, "x", "food", false, false), faith = Society.lawsFavour(pop, "x", "faith", false, false);
        String raw = Items.storeId("Food", 1, 1, Flesh.RAW), grown = Items.storeId("Food", 4, 1, Flesh.CULTURED);
        Flesh.lawful = () -> false;
        assertTrue(Flesh.refused(raw) && !Flesh.refused(grown) && !Flesh.refused(Items.storeId("Food", 1, 1, "Raw meat")));
        assertNotNull(Flesh.refusal(Production.RECIPES.get("cook-a-strange-goulash")));
        assertNull(Flesh.refusal(Production.RECIPES.get("culture-human-steaks")));
        assertNull(Flesh.refusal(Production.RECIPES.get("cook-wasteland-meat")));
        Flesh.lawful = () -> true;
        assertFalse(Flesh.refused(raw));
        assertNull(Flesh.refusal(Production.RECIPES.get("cook-a-neighbour-in-cream")));
        pop.laws.put(Flesh.LAW, Flesh.EATEN);
        assertEquals(before + Flesh.LOYALTY, Society.lawsFavour(pop, "x", "food", false, false), 1e-9);
        assertEquals(faith + Flesh.FAITH, Society.lawsFavour(pop, "x", "faith", false, false), 1e-9);
        java.util.Map<String, Integer> kept = new java.util.LinkedHashMap<>(Reputation.values);
        try {
            Reputation.values.clear();
            Reputation.values.put("patrol:count", 30);
            assertEquals(1, Flesh.law(pop, Flesh.BURIED, Flesh.EATEN).size());
            assertEquals(30 + Flesh.WORD, Reputation.values.get("patrol:count"));
            assertTrue(Flesh.law(pop, Flesh.BURIED, Flesh.EATEN).isEmpty(), "heard once");
        } finally { Reputation.values.clear(); Reputation.values.putAll(kept); }
    }
}
