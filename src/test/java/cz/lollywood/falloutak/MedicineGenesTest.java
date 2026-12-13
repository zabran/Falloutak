package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 54 and 55 (RULED 11-29: *"gene therapy should be medical instead of biology"*; Marek 12-13, 23rd: *"all medical actions are part
 * of Medical skill, especially genes were already ruled as Medical"*): the course a critical check of Medicine, its fumbles; the
 * conflict roll's Medicine ease; the gene ways and their research by Medicine.
 */
class MedicineGenesTest extends MockGame {

    /** A Random whose nextInt answers in turn (d100 = n + 1). */
    static Random scripted(int... ints) {
        Deque<Integer> q = new ArrayDeque<>();
        for (int i : ints) q.add(i);
        return new Random() { @Override public int nextInt(int bound) { return q.isEmpty() ? 0 : Math.min(bound - 1, q.poll()); } };
    }

    @Test
    void theCourseIsACriticalCheckOfMedicine() {
        assertEquals(100, Character.therapyChance(100, 1, 2, 0), 1e-9, "100 × clinic × T2: sure, no roll (no 98 % cap)");
        assertEquals(100, Character.therapyChance(150, 1.5, 4, 0), 1e-9, "150 × 1.5 × T4 0.6 = 135: sure");
        assertEquals(60, Character.therapyChance(100, 1, 4, 0), 1e-9, "100 × 1 × T4 0.6 = 60 %");
        Character c = Character.sample("Kit");
        String sure = c.giveTherapy(Data.GENES.get("Lean muscle"), 100, 1, false, true, scripted(99, 99, 99));
        assertTrue(sure.contains("the course sure"), sure);
        assertFalse(sure.contains("FAILED"));
    }

    @Test
    void aFailedCoursesFumbles() {
        Data.Gene g = Data.GENES.values().stream().filter(x -> x.tierNo() == 4 && x.adult() && !x.slot().equals("ORGAN")).findFirst().orElseThrow();
        Character a = Character.sample("Kit");
        String wasted = a.giveTherapy(g, 100, 1, false, true, scripted(99, 10));   // rolled 100 of 60 %, then 11: wasted
        assertTrue(wasted.contains("the course wasted"), wasted);
        assertTrue(a.therapies.isEmpty());
        Character b = Character.sample("Kit");
        String fights = b.giveTherapy(g, 100, 1, false, true, scripted(99, 80));    // then 81: its sickness twice as long
        assertTrue(fights.contains("twice as long"), fights);
        assertEquals(168 * 2, b.effects.stream().filter(e -> e.name().startsWith("Fever")).mapToDouble(e -> e.hoursLeft()).max().orElse(0), 1e-9);
        Character d = Character.sample("Kit");
        String astray = d.giveTherapy(g, 100, 1, false, true, scripted(99, 97, 0, 0, 0, 0, 0, 0));   // then 98: a mutation
        assertTrue(astray.contains("lands astray"), astray);
        assertTrue(d.therapies.isEmpty(), "a mutation in its place, not the gene");
    }

    @Test
    void theConflictRollsMedicineEase() {
        assertEquals(0, Character.medicineEase(99));
        assertEquals(1, Character.medicineEase(100));
        assertEquals(2, Character.medicineEase(150));
        assertEquals(2, Character.medicineEase(300), "no more");
    }

    @Test
    void theGeneWaysAndTheirResearchAreMedicine() {
        for (String r : List.of("Gene therapy, T1 gene", "Gene therapy, T2 gene", "Gene therapy from a sample", "Gene therapy from a found vector", "Weak gene therapy"))
            assertEquals("Medicine", Production.RECIPES.values().stream().filter(x -> x.name.equals(r)).findFirst().orElseThrow().skill, r);
        for (String c : List.of("gene-extraction", "pre-war-vectors", "gene-therapy-simplified"))
            assertEquals("Medicine", Research.CARDS.get(c).science, c);
    }
}
