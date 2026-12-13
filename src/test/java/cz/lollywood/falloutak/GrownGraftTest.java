package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The grown grafts (Marek 12-13, 23rd: *"Grown grafts - agreed."*; 12-11: an organ gene reaches an adult by a graft, grown ones by a
 * research of their own): a job for ONE patient in an Infirmary IV, never a stored item; a surgeon puts it in, his own cells: no
 * rejection, no drugs; the organ gene for good.
 */
class GrownGraftTest extends MockGame {

    @Test
    void theWayAndItsCard() {
        Production.Recipe r = Production.RECIPES.get(Production.GRAFT);
        assertNotNull(r);
        assertEquals(List.of("Infirmary", "Medicine", "Grown grafts"), List.of(r.building, r.skill, r.research));
        assertEquals(4, r.tier, "an Infirmary IV");
        assertTrue(r.makes.isEmpty(), "never a stored item");
        assertTrue(r.days >= 30, "a month of growing");
        Research.Card c = Research.CARDS.values().stream().filter(x -> x.name.equals("Grown grafts")).findFirst().orElseThrow();
        assertEquals("Medicine", c.science);
        assertEquals(4, c.tier, "its room's tier");
        assertTrue(c.needs.containsAll(List.of("gene-extraction", "infirmary-iv")), c.needs.toString());
    }

    @Test
    void aGraftGrowsForOnePatientAndWaitsForTheSurgeon() {
        Production pr = new Production();
        pr.shelter();
        Production.Building inf = pr.build("Infirmary", 4, "Infirmary IV");
        Base base = new Base(null);
        base.addUnits("Chemicals", 4, 1, 2);
        base.addUnits("Medicine", 3, 1, 1, List.of("Blood bag"));   // his own blood: the cells
        ProductionTest.Crew crew = new ProductionTest.Crew(ProductionTest.worker("Doc", "Medicine", 150));
        assertTrue(pr.startGraft(inf, "Specimen", "Claws", crew).startsWith("!"), "not known before its research");
        pr.known.add(Production.GRAFT);
        String m = pr.startGraft(inf, "Specimen", "Claws", crew);
        assertFalse(m.startsWith("!"), m);
        assertEquals(List.of("Specimen", "Claws", 1), List.of(inf.job.patient, inf.job.gene, inf.job.runs));
        for (int h = 0; h < 40 * 24 && inf.job != null; h++) pr.advance(1, h, base, crew, 0);
        assertNull(inf.job, () -> "grown: " + inf.job.waiting + ", work " + inf.job.work + ", inputs " + inf.job.inputsTaken + ", crew " + inf.crew);
        assertEquals(List.of("Claws"), base.graftsFor("Specimen"));
        assertTrue(base.graftsFor("Someone else").isEmpty(), "it fits only him");
        assertEquals(0, base.count("Chemicals", 4, 0), "its inputs used");
    }

    @Test
    void theReadyGraftIsSaved(@TempDir Path dir) {
        Base b = new Base(dir);
        b.grafts.add("Specimen|Claws");
        b.save();
        assertEquals(List.of("Claws"), new Base(dir).graftsFor("Specimen"), "waits for its surgeon across a restart");
    }

    @Test
    void theSurgeonPutsItInForGood() {
        Character c = AirTest.human();
        assertFalse(c.hasGene("Claws"));
        String r = Part3.grownGraft(c, "Claws", 300, "clinic", "tier3", new Random(1));
        assertTrue(r.contains("SUCCESS"), r);
        assertTrue(c.hasGene("Claws"), "the organ gene in force");
        Character.Therapy t = c.therapies.get(c.therapies.size() - 1);
        assertEquals("a grown graft", t.set);
        assertEquals(-1, t.hoursLeft(), 1e-9, "for good");
        assertTrue(Part3.grownGraft(c, "Claws", 300, "clinic", "tier3", new Random(1)).contains("there already"));
        assertNotNull(c.graftGene("Fashion: hair"), "only an organ gene");
        for (int i = 0; i < 200; i++) {   // a failure never puts it in
            Character d = AirTest.human();
            String f = Part3.grownGraft(d, "Claws", 20, "field", "none", new Random(i));
            if (f.contains("FAILED")) {
                assertFalse(d.hasGene("Claws"), f);
                return;
            }
        }
        fail("no failure at Medicine 20 in the field");
    }
}
