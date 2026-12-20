package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;

import java.util.StringJoiner;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A1b's defences (`07d` §5a, §5d; Marek's 124th: *"walls and a watchtower - Multiple tiers, protection in case of raid + alert + against
 * any sort of stealth action (including copper foxes eating cables etc.)"*; the 129th: *"all defensive buildings should have some
 * DT+DR+health"*; the 137th: *"seems OK, we can use that."*): the kinds' DT, DR and health, a wall built in lengths of 10 m, the proofed
 * share of the perimeter, the electric fence only with power, the upkeep by length, each by its research card.
 */
class DefencesTest {
    @Test
    void theKindsCarryTheirDtDrHealthAndSight() {
        Production.Kind pal = Production.KINDS.get("Palisade"), brick = Production.KINDS.get("Brick wall"), tower = Production.KINDS.get("Watchtower");
        assertEquals(7, Production.Kind.at(pal.dt_tiers, 1), 1e-9, "logs 25 cm of FM 5-103's 91: 26 x 25/91");
        assertEquals(0.30, Production.Kind.at(pal.dr_tiers, 1), 1e-9, "wood 30 %");
        assertEquals(12, Production.Kind.at(brick.dt_tiers, 2), 1e-9, "one brick, 21.5 of 46 cm");
        assertEquals(Math.round(15 * 10768 * 2.20462), Production.Kind.at(brick.health_tiers, 2), 1, "15 x its lbs");
        assertEquals(0, Production.Kind.at(Production.KINDS.get("Fence").dt_tiers, 3), 1e-9, "the 129th: wires are not bullet proof");
        for (int t = 1; t < 3; t++) assertTrue(Production.Kind.at(tower.sight_tiers, t + 1) > Production.Kind.at(tower.sight_tiers, t));
        assertTrue(brick.proof && Production.KINDS.get("Concrete wall").proof && Production.KINDS.get("Electric fence").proof);
        assertFalse(pal.proof || Production.KINDS.get("Fence").proof || Production.KINDS.get("Gabion wall").proof);
        String card = Production.yields(brick, 2);
        assertTrue(card.contains("DT 12, DR 50 %") && card.contains("keeps the copper foxes and lock raccoons out"), card);
    }

    @Test
    void aWallIsBuiltInLengthsAndItsUpkeepGrowsWithThem() {
        Production pr = new Production();
        StringJoiner made = new StringJoiner(", ");
        Production.Building w = pr.place("Brick wall", 2, made);
        assertEquals(1, w.units);
        w.condition = 50;
        assertSame(w, pr.place("Brick wall", 2, made), "the next 10 m lengthen the standing wall");
        assertEquals(2, w.units);
        assertEquals(75, w.condition, 1e-9, "the new length at 100 %");
        assertTrue(made.toString().contains("lengthened to 20 m"), made.toString());
        assertNotSame(w, pr.place("Watchtower", 1, made), "a tower stands alone");
        assertEquals(2, pr.buildings.size());
        Production.Upkeep one = new Production().place("Brick wall", 2, new StringJoiner(",")).upkeepYear();
        assertNotNull(one, "the 137th's upkeep run costs the walls");
        assertEquals(2 * one.hours(), w.upkeepYear().hours(), 1e-9);
    }

    @Test
    void proofedWallsShareThePerimeterAndTheElectricFenceNeedsItsPower() {
        Production pr = new Production();
        assertEquals(400, pr.perimeter, 1e-9);
        Production.Building w = pr.build("Brick wall", 2, "Brick wall");
        w.units = 20;
        assertEquals(0.5, pr.proofed(), 1e-9, "200 m of a 400 m perimeter");
        pr.build("Fence", 3, "Fence").units = 20;
        assertEquals(0.5, pr.proofed(), 1e-9, "chain-link keeps no fox out");
        Production.Building e = pr.build("Electric fence", 3, "Electric fence");
        e.units = 30;
        assertEquals(0.5, pr.proofed(), 1e-9, "never powered");
        pr.day = 10;
        e.chargedDay = 9;                                                             // powered yesterday: the night's
        assertEquals(1, pr.proofed(), 1e-9, "powered: all 400 m enclosed (at most all)");
        w.condition = 0;
        assertEquals(0.75, pr.proofed(), 1e-9, "a ruined wall keeps nothing out");
        Works.nextPerimeter(pr);
        assertEquals(800, pr.perimeter, 1e-9);
        assertEquals(300.0 / 800, pr.proofed(), 1e-9);
    }

    @Test
    void eachDefenceIsBuiltByItsResearchCard() {
        for (String[] x : new String[][]{{"raise-a-palisade", "Palisade", "1"}, {"plant-a-hedge", "Hedge", "1"},
                {"build-a-brick-wall", "Brick wall", "2"}, {"build-a-stone-wall", "Stone wall", "2"}, {"put-up-a-fence", "Fence", "3"},
                {"put-up-an-electric-fence", "Electric fence", "3"}, {"cast-a-concrete-wall", "Concrete wall", "3"},
                {"fill-a-gabion-wall", "Gabion wall", "3"}, {"dig-a-crawl-trench", "Trench", "1"}, {"dig-a-fighting-trench", "Trench", "2"},
                {"roof-a-trench", "Trench", "3"}, {"build-a-timber-watchtower", "Watchtower", "1"}, {"build-a-stone-watchtower", "Watchtower", "2"},
                {"erect-a-steel-watchtower", "Watchtower", "3"}, {"put-up-lights-and-alarms", "Lights and alarms", "3"}}) {
            Production.Recipe r = Production.RECIPES.get(x[0]);
            assertNotNull(r, x[0]);
            assertEquals("research", r.known, x[0]);
            assertEquals(x[1], r.builds.kind, x[0]);
            assertEquals(Integer.parseInt(x[2]), r.builds.tier, x[0]);
            assertTrue(Research.CARDS.values().stream().anyMatch(c -> c.recipes.contains(x[0])), x[0] + " has a card");
        }
    }
}
