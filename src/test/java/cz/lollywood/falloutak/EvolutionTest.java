package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The evolving organs (`GMd-BODIES.md` §8; ACCEPTED 11-17; RULED 12-11: *"Markočák auguments start at T1 for the 6 points."*, *"a group
 * of genes to select from and add to databank"*; 12-13, 23rd: priority raised): ten organs at T1, evolution points from surviving, a tier
 * up for 3 / 4 / 5 points grown in a month, a d6 at each growth (1 = a mutation instead), every organ into the gene bank.
 */
class EvolutionTest extends MockGame {

    @AfterEach
    void none() { Cos.OPTIONS.clear(); plugin.base.bank.clear(); }

    private static Character evolving() {
        Character c = Character.sample("evo");
        c.created = true;
        Map<String, Double> o = new LinkedHashMap<>(Map.of(Evolution.KEY, 1.0));
        c.effects.add(new Character.Effect("CoS: test", "cos", "cos:x", true, new int[7], o, 0, null, 100));
        Evolution.start(c);
        return c;
    }

    @Test
    void tenOrgansEachALadderOfFourTiers() {
        List<String> organs = Evolution.organs();
        assertEquals(10, organs.size(), organs.toString());
        for (String o : organs)
            for (int t = 1; t <= 4; t++) {
                Data.Gene g = Evolution.gene(o, t);
                assertNotNull(g, o + " " + t);
                assertEquals(List.of("ORGAN", o, t), List.of(g.slot(), g.family(), g.tierNo()));
                assertFalse(g.free(), "never in the free pool");
            }
        assertEquals(0.05, Evolution.gene("Evolution boost", 1).other().get("xp"), 1e-9);
        assertEquals(0.4, Evolution.gene("General excretion", 4).poison(), 1e-9);
        assertEquals(List.of(0, 5, 10, 15), List.of(1, 2, 3, 4).stream().map(t -> Evolution.gene("Pouch", t).load()).toList());
    }

    @Test
    void theOptionGivesTheTenAtT1AndBanksThem() {
        Cos.OPTIONS.putAll(Cos.read(new ByteArrayInputStream(("{\"rows\": [{\"id\": \"x-evo\", \"name\": \"Evolution test\", \"kind\": \"opt\", "
                + "\"price\": 6, \"owners\": [\"A\"], \"repeat\": false, \"other\": {\"evolution\": 1}}]}").getBytes(StandardCharsets.UTF_8))));
        Character c = Character.sample("evo");
        c.created = true;
        String r = Cos.grant(c, "x-evo", "");
        assertTrue(r.contains("10 evolving organs at T1"), r);
        assertTrue(Evolution.evolves(c));
        for (String o : Evolution.organs()) assertEquals(1, Evolution.tier(c, o), o);
        assertTrue(c.hasGene("Pouch I"), "for good, in force");
        assertTrue(plugin.base.banks("Pouch I"), "into the gene bank");
        assertFalse(plugin.base.banks("Pouch II"));
        assertEquals(105, gain(c, 100), "Evolution boost I: XP +5 %");
    }

    private static long gain(Character c, long n) {
        long before = c.xp;
        c.gainXp(n);
        return c.xp - before;
    }

    @Test
    void pointsFromSurviving() {
        Character c = evolving();
        c.hp = -2;
        Evolution.watch(c);
        assertEquals(0, c.evoPoints, 1e-9, "still dying");
        c.hp = 3;
        Evolution.watch(c);
        assertEquals(1, c.evoPoints, 1e-9, "a dying state survived");
        c.survival.put(Rules.Stat.RADS, 310.0);
        Evolution.watch(c);
        assertEquals(3, c.evoPoints, 1e-9, "two rads stages crossed");
        c.survival.put(Rules.Stat.RADS, 100.0);
        Evolution.watch(c);
        c.survival.put(Rules.Stat.RADS, 160.0);
        Evolution.watch(c);
        assertEquals(4, c.evoPoints, 1e-9, "a stage crossed again after falling back (12-11: no loophole)");
        Random rnd = new Random(1);
        for (int h = 0; h < 8760; h++) Evolution.hour(c, rnd);
        assertEquals(5, c.evoPoints, 1e-9, "+1 a year");
        Character plain = Character.sample("plain");
        plain.hp = -1;
        Evolution.watch(plain);
        plain.hp = 5;
        Evolution.watch(plain);
        assertEquals(0, plain.evoPoints, 1e-9, "no augment, no points");
    }

    @Test
    void theLastStageOfADiseaseSurvived() {
        Character c = evolving();
        Diseases.Disease d = Diseases.ALL.values().stream().filter(x -> !x.lethal() && x.stages().size() > 1).findFirst().orElseThrow();
        Diseases.Case k = new Diseases.Case();
        k.name = d.name();
        k.sev = 1;
        k.immune = true;
        c.diseases.add(k);
        Diseases.hour(c, new Random(2));
        assertEquals(d.stages().size() - 1, k.worst, "its last stage reached");
        k.sev = 1e-9;
        Diseases.hour(c, new Random(2));
        assertFalse(c.diseases.contains(k), "over");
        assertEquals(1, c.evoPoints, 1e-9, "its last stage survived");
    }

    @Test
    void anOrganGrowsATierInAMonth() {
        Character c = evolving();
        assertTrue(Evolution.grow(c, "Pouch").contains("costs 3 points"));
        c.evoPoints = 7;
        assertNull(Evolution.grow(c, "Pouch"));
        assertEquals(4, c.evoPoints, 1e-9);
        assertTrue(Evolution.grow(c, "Wrist sting").contains("still grows"), "one at a time [mine]");
        Random six = new Random() { @Override public int nextInt(int bound) { return bound - 1; } };   // the d6 a 6
        for (int h = 0; h < 719; h++) Evolution.hour(c, six);
        assertEquals(1, Evolution.tier(c, "Pouch"), "a month");
        Evolution.hour(c, six);
        assertEquals(2, Evolution.tier(c, "Pouch"));
        assertFalse(c.hasGene("Pouch I"), "the lower tier gone");
        assertEquals(List.of("Pouch II"), c.evoGrown);
        assertNull(Evolution.grow(c, "Wrist sting"));
        Random one = new Random() { @Override public int nextInt(int bound) { return 0; } };   // the d6 a 1
        int mutations = c.mutated.size();
        for (int h = 0; h < 720; h++) Evolution.hour(c, one);
        assertEquals(1, Evolution.tier(c, "Wrist sting"), "evolution wastes: a mutation instead");
        assertTrue(c.news.stream().anyMatch(n -> n.contains("evolution wastes")), c.news.toString());
        assertEquals(1, c.evoPoints, 1e-9, "the points spent (7 - 3 - 3)");
        assertTrue(c.mutated.size() >= mutations);
    }
}
