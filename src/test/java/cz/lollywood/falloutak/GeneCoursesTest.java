package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The T3 and T4 gene courses by research (Marek 12-13, 24th: *"T3+T4 courses - they should get the researches."*): a T3 course by
 * *Tuned gene vectors* in the Infirmary III, a T4 course by *Designer gene vectors* in the Biochem lab IV (25th: *"chemicals and
 * genes could use a separate building, at least at tier 4"*), all by Medicine; Tier III water caps nothing (25th: *"T3 water should be
 * fine for any T4 use"*); the Infirmary IV (the grown grafts' room) its own card; the gene research no longer parked.
 */
class GeneCoursesTest extends MockGame {

    private static Production.Recipe way(String name) {
        return Production.RECIPES.values().stream().filter(r -> r.name.equals(name)).findFirst().orElseThrow(() -> new AssertionError(name));
    }

    private static Research.Card card(String name) {
        return Research.CARDS.values().stream().filter(c -> c.name.equals(name)).findFirst().orElseThrow(() -> new AssertionError(name));
    }

    @Test
    void aCourseOfEveryTier() {
        for (int t = 1; t <= 4; t++) {
            int tier = t;
            assertTrue(Production.RECIPES.values().stream().anyMatch(r -> r.makes.stream().anyMatch(m -> m.type.equals("Gene therapy") && m.tier == tier
                    && m.items != null && m.items.contains("Gene therapy (a T" + tier + " gene)"))), "a way makes a T" + t + " course");
        }
        Production.Recipe t3 = way("Gene therapy, T3 gene"), t4 = way("Gene therapy, T4 gene");
        assertEquals(List.of("Infirmary", "Medicine", "research", "Tuned gene vectors"), List.of(t3.building, t3.skill, t3.known, t3.research));
        assertEquals(3, t3.tier);
        assertEquals(List.of("Biochem lab", "Medicine", "research", "Designer gene vectors"), List.of(t4.building, t4.skill, t4.known, t4.research));
        assertEquals(4, t4.tier, "a T4 course in the Biochem lab IV");
        for (Production.Recipe r : Production.RECIPES.values())   // 25th: the Tier IV chemistry and genes out of the workshop
            if (r.building.equals("Workshop")) assertTrue(r.makes.stream().noneMatch(m -> m.tier == 4 && List.of("Chemicals", "Chems", "Medicine", "Gene therapy").contains(m.type)), r.name);
        assertTrue(t3.min >= 100 && t4.min >= 150);
    }

    @Test
    void aT4CourseFromTheFiltrationsTierIIIWater() {
        Production pr = new Production();
        pr.shelter();
        Production.Building lab = pr.build("Biochem lab", 4, "Biochem lab");
        Base base = new Base(null);
        base.addUnits("Chemicals", 4, 1, 2);
        base.addUnits("Medicine", 2, 1, 2, List.of("Saline"));
        ProductionTest.Crew crew = new ProductionTest.Crew(ProductionTest.worker("Doc", "Medicine", 150));
        Production.Recipe t4 = way("Gene therapy, T4 gene");
        pr.known.add(t4.id);
        String m = pr.start(lab, t4, 1, 1, crew);
        assertFalse(m.startsWith("!"), m);
        for (int h = 0; h < 30 * 24 && lab.job != null; h++) pr.advance(1, h, base, crew, 0);
        assertNull(lab.job, () -> lab.job.waiting);
        assertEquals(1, base.count("Gene therapy", 4, 0), "25th: Tier III water caps nothing: a T4 course");
        assertEquals(0, base.count("Gene therapy", 3, 0));
    }

    @Test
    void theCards() {
        Research.Card tuned = card("Tuned gene vectors"), designer = card("Designer gene vectors"), inf = card("Infirmary IV");
        assertEquals(List.of("Medicine", "Medicine", "Medicine"), List.of(tuned.science, designer.science, inf.science), "medical: Medicine");
        assertEquals(List.of(3, 4, 4), List.of(tuned.tier, designer.tier, inf.tier));
        assertTrue(designer.needs.containsAll(List.of(tuned.id, "biochem-lab")), "the designer genes after the tuned ones, in the Biochem lab");
        Production.Recipe raise = inf.target();
        assertNotNull(raise.builds);
        assertEquals("Infirmary", raise.builds.kind);
        assertEquals(4, raise.builds.tier);
        assertFalse(card("Pre-war vectors").parked || card("Gene therapy, simplified").parked, "the gene research open");
        assertTrue(Research.CARDS.values().stream().noneMatch(c -> c.parked));
    }
}
