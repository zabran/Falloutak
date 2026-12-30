package cz.lollywood.falloutak;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import static org.junit.jupiter.api.Assertions.*;

/** TODO 16: golden blood (Rh-null): only out of who has it, only it into him, and with a bag of it he can be held and revived. */
class GoldenBloodTest extends MockGame {
    Production p;
    Production.Building infirmary;
    Production.Recipe r;

    @BeforeEach
    void base() {
        p = plugin.production;
        p.prologue = false;
        p.golden.clear();
        p.buildings.clear();
        infirmary = p.place("Infirmary", 3, new java.util.StringJoiner(", "));
        r = Production.recipe(Meds.GOLD_RECIPE);
        assertNotNull(r);
        p.known.add(r.id);
    }

    /** Anybody: the sample sheet has the trait itself. */
    PlayerMock plain() {
        PlayerMock q = player();
        plugin.character(q).traits.removeIf(f -> f.name().equals(Meds.GOLDEN));
        assertFalse(Meds.golden(plugin.character(q)));
        return q;
    }

    PlayerMock golden(String name) {
        PlayerMock q = player();
        Character c = plugin.character(q);
        c.created = true;
        c.name = name;
        if (!Meds.golden(c)) c.traits.add(new Character.Feat(Meds.GOLDEN, "gene", ""));
        assertTrue(Meds.golden(c));
        return q;
    }

    @Test
    void itIsDrawnOnlyOutOfOneWhoHasItAndOnceInThreeMonths() {
        assertTrue(p.start(infirmary, r, 0, 1, Works.hands(plain())).contains("nobody here has golden blood"));
        PlayerMock q = golden("Vera");
        Character c = plugin.character(q);
        double max = c.max(Rules.Stat.BLOOD);
        c.survival.put(Rules.Stat.BLOOD, max);
        assertEquals(1, Meds.bags(p));
        String s = p.start(infirmary, r, 5, 1, Works.hands(q));
        assertFalse(s.startsWith("!"), s);
        assertEquals(1, infirmary.job.runs, "one donor, one bag");
        assertTrue(Meds.drawn(p).contains("Vera"));
        assertEquals(0.75 * max, c.survival.get(Rules.Stat.BLOOD), 1e-6);
        c.survival.put(Rules.Stat.BLOOD, max);
        assertEquals(0, Meds.bags(p));
        p.clock += 91 * 24;
        assertEquals(1, Meds.bags(p), "three months later again");
    }

    @Test
    void noOtherBloodIsForHimAndItIsForEverybody() {
        Character c = plugin.character(golden("Vera")), other = plugin.character(plain());
        double max = c.max(Rules.Stat.BLOOD);
        c.survival.put(Rules.Stat.BLOOD, 0.2 * max);
        assertTrue(Meds.useSelf(c, "Blood bag", plugin.rnd).startsWith("! golden blood"));
        assertTrue(Meds.transfuse(other, c).startsWith("!"));
        assertEquals(0.2 * max, c.survival.get(Rules.Stat.BLOOD), 1e-9);
        assertFalse(Meds.useSelf(c, Meds.GOLD, plugin.rnd).startsWith("!"));
        assertEquals(0.45 * max, c.survival.get(Rules.Stat.BLOOD), 1e-9);
        assertFalse(Meds.useSelf(c, "Blood Pack", plugin.rnd).startsWith("!"), "no cells of anybody's");
        other.survival.put(Rules.Stat.BLOOD, 0.2 * other.max(Rules.Stat.BLOOD));
        assertTrue(Meds.useSelf(other, Meds.GOLD, plugin.rnd).contains("any group"));
        assertFalse(Meds.transfuse(c, other).startsWith("!"), "and his own is for everybody");
    }

    @Test
    void withABagAtHandHeCanBeHeld() {
        PlayerMock medic = plain();
        Character c = plugin.character(golden("Vera"));
        assertFalse(Meds.holds(medic, c));
        assertTrue(Meds.holds(medic, plugin.character(medic)), "anybody else always");
        medic.getInventory().addItem(Items.make(Meds.id(Meds.GOLD), 1));
        assertTrue(Meds.holds(medic, c));
        assertTrue(Meds.spend(medic, c).contains("went into him"));
        assertEquals(0, Meds.count(medic, Meds.GOLD));
        assertEquals("", Meds.spend(medic, plugin.character(medic)));
        assertEquals("3", Items.thing(Meds.id(Meds.GOLD))[2], "a bigger rarity than any other's");
        assertTrue(Talks.worth(Meds.id(Meds.GOLD)) > Talks.worth(Meds.id("Blood bag")), "and dearer");
    }
}
