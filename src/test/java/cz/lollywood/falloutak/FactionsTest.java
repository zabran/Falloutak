package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * `09j` I3 (RULED 12-07 (1), OPEN 77): the big factions' kinds on the travel map. A faction's land is not raiders and prey: its patrols
 * and its armies are kinds of their own, whose figures the map lists (the "kit"); Russia's men fly FPV, bomber and recon drones (RULED
 * 11-30); the Union's patrols leave a caravan be, the fronts' armies do not. The fixture's made-up north-east cell (i 0-9, j 30-39) holds
 * Russia's army 0.003 and the Union's patrol 0.001 a km² (`fallout_danger_sim.py --fixture`).
 */
class FactionsTest extends MockGame {

    @Test
    void aFactionsKindMeetsTheFiguresItsMapLists() {
        WorldMapTest.fixture();
        assertArrayEquals(new String[]{"humanoid-light", "humanoid-light", "security-robot"}, WorldMap.KITS.get("patrol:union"));
        assertEquals(List.of("humanoid-light", "humanoid-light", "security-robot"), Arena.mix("patrol:union").stream().map(Arena.Foe::key).toList(),
                "the Union's androids and its guard robot");
        assertTrue(Arena.foe("patrol:union").machine(), "the Union's patrol: machines");
        assertEquals("patrol", Arena.foe("army:russia-pl").key(), "Russia's soldiers: the guard's block");
        // each figure drawn from the kit: two androids in three
        Random r = new Random(11);
        Map<String, Integer> n = new HashMap<>();
        for (int i = 0; i < 6000; i++) n.merge(Arena.kitFor("patrol:union", 2, r, 0).key(), 1, Integer::sum);
        assertEquals(2 / 3.0, n.get("humanoid-light") / 6000.0, 0.03);
        assertEquals(1 / 3.0, n.get("security-robot") / 6000.0, 0.03);
        // the control: a machines' lair keeps its order (the n-th figure the n-th of its list), and a kind with no kit is as it was
        assertEquals("work-robot", Arena.kitFor("robot:lifter-robot+work-robot@test", 2, r, 1).key());
        assertEquals("patrol", Arena.foe("patrol:count").key(), "a town's guards");
        assertFalse(WorldMap.KITS.containsKey("patrol:count"));
    }

    @Test
    void eachSideFliesItsOwnDrones() {
        assertEquals(Arena.Ops.ARMY, Arena.ops("army:russia-pl"));
        assertEquals(Arena.Ops.ARMY, Arena.ops("patrol:russia"));
        assertEquals(Arena.Ops.ARMY, Arena.ops("army:hungary-hu"));
        assertEquals(Arena.Ops.CAMP, Arena.ops("army:league-hu"), "the League's men: almost no resources");
        assertNull(Arena.ops("patrol:union"), "the Union's machines: their drones are in their kit");
        assertNull(Arena.ops("army:union-base"));
        assertEquals(Arena.Ops.ARMY, Arena.ops("patrol:count"), "the control: the Count's battalion as it was");
        assertEquals("russia", Arena.faction("army:russia-base"));
        assertEquals("ukraine", Arena.faction("patrol:ukraine"), "12-07 (4): Ukraine a faction");
        assertEquals(Arena.Ops.ARMY, Arena.ops("patrol:ukraine"), "Ukraine's men: an army's operator");
        assertEquals(Arena.Ops.ARMY, Arena.ops("army:ukraine-ua"));
        assertEquals("hungary", Arena.faction("patrol:hungary"), "12-07 (7): Hungary's remnant army a faction");
        assertEquals(Arena.Ops.ARMY, Arena.ops("patrol:hungary"), "Hungary's men: an army's operator, not a camp's");
        assertEquals("hungary", Arena.faction("army:hungary-screen"));
        assertEquals(Arena.Ops.ARMY, Arena.ops("army:hungary-base"));
        assertNull(Arena.faction("patrol:tabor"), "the control: a community's patrol is no faction");
        assertEquals("union", Arena.faction("army:union-alps"));
        assertNull(Arena.faction("patrol:towns"));
        Random r = new Random(5);
        int n = 30_000, ops = 0, fpv = 0, bomber = 0, recon = 0, hBomber = 0;
        for (int i = 0; i < n; i++) {
            String d = Arena.operatorDrone("army:russia-pl", 8, r);
            if (d != null) {
                ops++;
                switch (d) { case "FPV strike drone" -> fpv++; case "Bomber hexacopter" -> bomber++; case "Recon quadcopter" -> recon++; default -> fail(d); }
            }
            if ("Bomber hexacopter".equals(Arena.operatorDrone("army:hungary-hu", 8, r))) hBomber++;
        }
        assertEquals(Arena.OPERATOR_ARMY, ops / (double) n, 0.015);
        assertEquals(1 / 3.0, fpv / (double) ops, 0.02);
        assertEquals(1 / 3.0, bomber / (double) ops, 0.02, "RULED 11-30: Russia's bomber drones");
        assertEquals(1 / 3.0, recon / (double) ops, 0.02);
        assertEquals(0, hBomber, "the control: another army's operator flies the FPV or the recon only");
        assertNotNull(Production.design("Drones", "Bomber hexacopter"), "the bomber is a design");
    }

    @Test
    void theLeaguesFightersCarryMostlyTierTwoAndFewRounds() {
        // 12-08 (1): *"Africa should have massive army, but with only some T3 and mostly using T2 equipment. And terrible supply+medicine"*
        Arena.Foe league = Arena.FOES.get("league"), guard = Arena.FOES.get("patrol");
        assertNotNull(league, "the League fighter's block");
        int t2 = 0;
        for (String w : league.weapons()) {
            int t = Loot.named(w).tier;
            assertTrue(t == 2 || t == 3, w + ": Tier II or III");
            if (t == 2) t2++;
        }
        assertTrue(t2 * 2 > league.weapons().size() && t2 < league.weapons().size(), "most weapons Tier II, some Tier III: " + t2);
        int o2 = 0;
        for (List<String> set : league.wears()) {
            int top = set.stream().mapToInt(n -> Data.ARMOUR.get(n).tier()).max().orElse(0);
            assertTrue(top == 2 || top == 3, set + ": Tier II or III");
            if (top == 2) o2++;
        }
        assertTrue(o2 * 2 > league.wears().size() && o2 < league.wears().size(), "most outfits Tier II, some Tier III: " + o2);
        assertTrue(league.reserve() < guard.reserve(), "terrible supply: fewer spare rounds than a guard");
        assertTrue(Loot.PEOPLE.contains("league"), "a person: searched, taken alive");
        // the control: the guard's block draws no weapon of its own (a gunner's pistol)
        assertTrue(guard.weapons().isEmpty());
    }

    @Test
    void theUnionsPatrolsLeaveACaravanBeTheFrontsDoNot() {
        WorldMap m = WorldMapTest.fixture();
        assertTrue(Arena.peaceable(m.kinds.get("patrol:union"), "humanoid-light"), "the Union's patrol (hostile 2 %)");
        assertFalse(Arena.peaceable(m.kinds.get("army:russia-pl"), "patrol"), "Russia's army, though it wears the guard's block");
        assertTrue(Arena.peaceable(m.kinds.get("patrol:count"), "patrol"), "the control: a town's guards");
        assertFalse(Arena.peaceable(m.kinds.get("raiders:pond"), "raider"));
    }

    @Test
    void anArmysDensityIsReadAsTheSimulationWroteIt() {
        WorldMap m = WorldMapTest.fixture();
        Map<String, Double> d = m.density(5, 35);
        assertEquals(0.003, d.get("army:russia-pl"), 1e-9);
        assertEquals(0.001, d.get("patrol:union"), 1e-9);
        assertNull(m.density(15, 35).get("army:russia-pl"), "the control: the cell south of it holds none");
        WorldMap.Kind k = m.kinds.get("army:russia-pl");
        assertEquals(8, k.party());
        assertEquals(0.5, k.night(), 1e-12, "an army keeps watch at night");
        double r = 0;
        for (WorldMap.Row row : m.table(5, 35, 2, true)) if (row.kind().key().equals("army:russia-pl")) r = row.all();
        assertTrue(r > 0, "met there");
    }
}
