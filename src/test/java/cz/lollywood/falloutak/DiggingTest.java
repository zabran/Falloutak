package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** TODO 207 (Marek's 163rd: *"link building to space ... allow players to select the space where to build buildings"*): the base's
 *  spaces, the floor every building takes in one, and the digging of new rooms ({@link Production.Space}; Lore `12-PROLOGUE` §6). */
class DiggingTest {
    /** The kinds that take no floor: lengths along the perimeter, and the sites. */
    static final Set<String> NO_FLOOR = Set.of("Palisade", "Hedge", "Brick wall", "Stone wall", "Fence", "Electric fence", "Concrete wall",
            "Gabion wall", "Trench", "Lights and alarms", "Base", "Outside");

    /** The shelter in its prologue. */
    static Production shelter() {
        Production pr = new Production();
        pr.prologue = true;
        assertEquals(12, pr.shelter());
        return pr;
    }

    static ProductionTest.Crew crew() {
        return new ProductionTest.Crew(ProductionTest.worker("A", "Crafting", 60), ProductionTest.worker("B", "Crafting", 60));
    }

    /** Everything this recipe takes, for so many runs. */
    static Base stocked(Production.Recipe r, int runs) {
        Base b = ProductionTest.cooled();
        for (Production.Ttr i : r.inputs) b.addUnits(i.type, i.tier, 1, i.tool ? 5 : i.count * runs);
        return b;
    }

    /** A site's job at its last hour, worked to the end of the run. */
    static List<String> finish(Production pr, Production.Building site, Base base, Production.Workforce wf, double at) {
        Production.Recipe r = Production.recipe(site.job.recipe);
        if (site.crew.isEmpty()) for (Production.Worker w : wf.all()) site.crew.add(w.id());
        List<String> out = new ArrayList<>(pr.advance(0.1, at, base, wf, 0));
        assertTrue(site.job.inputsTaken, r.name + " waits: " + site.job.waiting);
        site.job.work = r.hours * 10;
        out.addAll(pr.advance(0.1, at + 0.1, base, wf, 0));
        return out;
    }

    static Production.Space space(Production pr, String id) {
        Production.Space s = pr.space(id);
        assertNotNull(s, id);
        return s;
    }

    // ------------------------------------------------------------------ the floors
    @Test
    void everyKindTakesFloorAtEveryTierItIsBuiltAt() {
        for (Production.Recipe r : Production.RECIPES.values()) {
            if (r.builds == null || NO_FLOOR.contains(r.builds.kind)) continue;
            assertTrue(Production.floorOf(r.builds.kind, r.builds.tier, 1) > 0, r.name + ": " + r.builds.kind + " " + r.builds.tier + " takes no floor");
        }
        for (String k : NO_FLOOR) if (Production.KINDS.containsKey(k)) for (int t = 1; t <= 4; t++) assertEquals(0, Production.floorOf(k, t, 1), k);
        for (String k : List.of("Field", "Pens", "Well", "Watchtower", "Wind turbine", "Solar array", "Palisade", "Ice house"))
            assertTrue(Production.KINDS.get(k).outdoors, k);
        for (String k : List.of("Kitchen", "Workshop", "Grow room", "Dormitories", "Laboratory")) assertFalse(Production.KINDS.get(k).outdoors, k);
    }

    @Test
    void aRaiseNeverTakesLessFloorThanTheStandingTier() {
        for (Production.Recipe r : Production.RECIPES.values())
            if (Production.raises(r))
                assertTrue(Production.floorOf(r.builds.kind, r.builds.tier, 1) >= Production.floorOf(r.builds.kind, r.builds.tier - 1, 1) - 1e-9,
                        r.name + ": " + Production.floorOf(r.builds.kind, r.builds.tier - 1, 1) + " -> " + Production.floorOf(r.builds.kind, r.builds.tier, 1));
    }

    // ------------------------------------------------------------------ the shelter's rooms
    @Test
    void theSheltersTwelveRoomsStandInTheirOwnSpaces() {
        Production pr = shelter();
        assertEquals(22, pr.spaces.size());
        assertEquals(2157, pr.spaces.stream().mapToDouble(s -> s.floor).sum(), 1e-9);
        for (Production.Building b : pr.buildings) {
            Production.Space s = space(pr, b.space);
            assertTrue(pr.taken(s) <= s.floor + 1e-9, b.name + " takes " + pr.taken(s) + " of " + s.floor);
        }
        assertEquals("kitchen", pr.building(pr.buildings.stream().filter(b -> b.kind.equals("Kitchen")).findFirst().orElseThrow().id).space);
        assertEquals(0, pr.free(space(pr, "mess")), 1e-9, "the people eat there");
        for (String id : List.of("lab", "storeroom", "common", "parts", "grow")) assertEquals(space(pr, id).floor, pr.free(space(pr, id)), 1e-9, id);
        // rooms that hold their building with floor to spare count too (the radio takes 10 of the command post's 64)
        double spare = 0;
        for (Production.Space s : pr.spaces) if (!s.sealed) spare += pr.free(s);
        assertEquals(spare, pr.freeFloor(), 1e-9);
        assertTrue(pr.freeFloor() >= 535, "" + pr.freeFloor());
        assertNull(pr.space(Production.GROUND), "the door is shut");
        assertEquals(0, pr.shelterSpaces(), "once");
    }

    @Test
    void theWalledUpReserveIsBrokenOpenOnce() {
        Production pr = shelter();
        Production.Space s = space(pr, "reserve");
        assertTrue(s.sealed);
        double before = pr.freeFloor();
        assertTrue(pr.spaceRefusal("Common room", 1, s, 0).contains("walled up"));
        assertFalse(pr.unseal(s).startsWith("!"));
        assertEquals(before + 56, pr.freeFloor(), 1e-9);
        assertNull(pr.spaceRefusal("Common room", 1, s, 0));
        assertTrue(pr.unseal(s).startsWith("!"));
        assertTrue(pr.unseal(null).startsWith("!"));
    }

    // ------------------------------------------------------------------ building in a space
    @Test
    void aBuildStandsInTheSpaceThePlayersPicked() {
        Production pr = shelter();
        Production.Recipe r = ProductionTest.recipe("set-up-a-common-room");
        ProductionTest.Crew wf = crew();
        Production.Building site = pr.startAt("Base", r, 1, 1, wf, "parts", "");
        assertNotNull(site);
        assertEquals(64 - 40, pr.free(space(pr, "parts")), 1e-9, "booked while it is being built");
        List<String> out = finish(pr, site, stocked(r, 1), wf, 0);
        Production.Building made = pr.buildings.stream().filter(b -> b.kind.equals("Common room")).findFirst().orElseThrow();
        assertEquals("parts", made.space);
        assertEquals(24, pr.free(space(pr, "parts")), 1e-9, "the booking became the building, counted once");
        assertTrue(out.stream().anyMatch(s -> s.contains("in The spare parts room")), out.toString());
        pr.buildings.remove(made);
        assertEquals(64, pr.free(space(pr, "parts")), 1e-9, "pulled down, its floor is free again");
    }

    @Test
    void twoBuildsNeverTakeTheSameFloor() {
        Production pr = shelter();
        Production.Recipe r = ProductionTest.recipe("set-up-a-common-room");
        ProductionTest.Crew wf = crew();
        assertNotNull(pr.startAt("Base", r, 1, 1, wf, "parts", ""));
        assertNull(pr.startAt("Base", r, 1, 1, wf, "parts", ""), "24 m2 left for 40");
        assertTrue(pr.spacesFor("Common room", 1, 0).stream().noneMatch(s -> s.id.equals("parts")));
        assertNotNull(pr.startAt("Base", r, 1, 1, wf, "common", ""));
    }

    @Test
    void aBuildOfManyRunsStopsWhenItsRoomIsFull() {
        Production pr = shelter();
        Production.Recipe r = ProductionTest.recipe("set-up-a-common-room");
        ProductionTest.Crew wf = crew();
        Base base = stocked(r, 5);
        Production.Building site = pr.startAt("Base", r, 0, 1, wf, "common", "");   // 80 m2: two of 40
        finish(pr, site, base, wf, 0);
        assertNotNull(site.job, "the second fits");
        List<String> out = finish(pr, site, base, wf, 1);
        assertNull(site.job);
        assertFalse(pr.buildings.contains(site), "its site is gone");
        assertTrue(out.stream().anyMatch(s -> s.contains("stops: The common room has 0 m2 free")), out.toString());
        assertEquals(2, pr.buildings.stream().filter(b -> b.kind.equals("Common room") && b.space.equals("common")).count());
    }

    @Test
    void behindTheShutDoorNothingIsBuiltOutside() {
        Production pr = shelter();
        ProductionTest.Crew wf = crew();
        Production.Recipe field = ProductionTest.recipe("prepare-a-field");
        assertNull(pr.startAt("Outside", field, 1, 1, wf));
        assertTrue(pr.spaceRefusal("Field", 2, space(pr, "grow"), 0).contains("open ground"));
        pr.ground();   // even a base that had its grounds before the prologue began
        assertTrue(pr.spaceRefusal("Field", 2, space(pr, Production.GROUND), 0).contains("door is shut"));
        assertTrue(pr.spaceRefusal("Common room", 1, space(pr, Production.GROUND), 0).contains("door is shut"));
        pr.prologue = false;
        assertNull(pr.spaceRefusal("Field", 2, space(pr, Production.GROUND), 0));
        assertNull(pr.spaceRefusal("Common room", 1, space(pr, Production.GROUND), 0), "a hut on open ground");
        assertNotNull(pr.startAt("Outside", field, 1, 1, wf, Production.GROUND, ""));
    }

    @Test
    void theGroundHoldsTheFieldsAVillageKeepsWithinAKilometre() {
        Production pr = new Production();
        Production.Space g = pr.ground();
        assertEquals(314.2, g.floor / 10000, 0.05);
        assertTrue(g.floor / Production.floorOf("Field", 2, 1) > 3000, "3 000 fields of 0.1 ha");
        assertSame(g, pr.ground());
        assertEquals(0, pr.freeFloor(), 1e-9, "the ground is no room");
        assertEquals("314.2 ha", Production.floorText(g.floor));
    }

    // ------------------------------------------------------------------ the raises
    @Test
    void aRaiseTakesOnlyTheDifferenceAndStaysInItsRoom() {
        Production pr = shelter();
        Production.Building k = pr.buildings.stream().filter(b -> b.kind.equals("Kitchen")).findFirst().orElseThrow();
        Production.Recipe r = ProductionTest.recipe("raise-a-kitchen-to-iv");
        pr.known.add(r.id);
        ProductionTest.Crew wf = new ProductionTest.Crew(ProductionTest.worker("E", "Engineering", 150));
        assertNull(pr.startAt("Base", r, 1, 1, wf, "grow", ""), "70 m2 in the kitchen's 56, whatever other room is free");
        assertTrue(pr.start(pr.build("Base", 4, "s"), r, 1, 1, wf).contains("The kitchen has 56 m2 free"), "it says what the room lacks");
        space(pr, "kitchen").floor += 2 * Production.DIG.m2;   // two runs of the digging
        Production.Building site = pr.startAt("Base", r, 1, 1, wf);
        assertNotNull(site);
        assertEquals("kitchen", site.job.space);
        assertEquals(6, pr.free(space(pr, "kitchen")), 1e-9, "14 of the 20 dug");
        finish(pr, site, stocked(r, 1), wf, 0);
        assertEquals(4, k.tier);
        assertEquals("kitchen", k.space);
        assertEquals(6, pr.free(space(pr, "kitchen")), 1e-9);
    }

    @Test
    void twoRaisesWorkOnTwoBuildings() {
        Production pr = shelter();
        Production.Recipe r = ProductionTest.recipe("raise-a-workbench-to-ii");
        ProductionTest.Crew wf = crew();
        Production.Building a = pr.build("Workbench", 1, "A"), b = pr.build("Workbench", 1, "B");
        pr.house(a, "lab");
        pr.house(b, "parts");
        Production.Building s1 = pr.startAt("Base", r, 1, 1, wf), s2 = pr.startAt("Base", r, 1, 1, wf);
        assertEquals(Set.of(a.id, b.id), Set.of(s1.job.raise, s2.job.raise));
        assertNull(pr.startAt("Base", r, 1, 1, wf), "no third to raise");
        String own = s2.job.raise;
        finish(pr, s2, stocked(r, 2), wf, 0);
        assertEquals(2, pr.building(own).tier);
        assertEquals(3, a.tier + b.tier, "only its own");
    }

    // ------------------------------------------------------------------ the digging
    @Test
    void aRunCutsTenSquareMetresAndGivesTheStone() {
        Production pr = shelter();
        Production.Recipe r = ProductionTest.recipe(Production.DIG_ID);
        assertTrue(r.atStart());
        assertEquals(Production.DIG.m2 * Production.DIG.high * Production.DIG.rock_h * 1.5, r.hours, 1e-9, "10 m2 x 4 m x 10 h a m3, half as long again with no props (the 281st)");
        assertTrue(r.inputs.stream().allMatch(i -> i.extra || Production.equipment(i) && i.tier == 1), "nothing it cannot do without");
        ProductionTest.Crew wf = new ProductionTest.Crew(ProductionTest.worker("D", "Survival", 40));
        Base base = stocked(r, 2);
        assertFalse(pr.digging());
        double free = pr.freeFloor();
        Production.Building site = pr.startAt("Base", r, 2, 1, wf, "", "The new hall");
        assertTrue(pr.digging(), "the cave-in may come (#11)");
        finish(pr, site, base, wf, 0);
        Production.Space s = pr.spaces.get(pr.spaces.size() - 1);
        assertEquals("The new hall", s.name);
        assertTrue(s.dug && !s.outdoors && !s.sealed);
        assertEquals(10, s.floor, 1e-9);
        assertEquals(free + 10, pr.freeFloor(), 1e-9);
        assertEquals(20000, base.count("Stone and glass", 1, 1));
        assertEquals(400, base.count("Wood", 1, 1), "the second run's props are still there");
        finish(pr, site, base, wf, 1);
        assertEquals(20, s.floor, 1e-9, "the second run drives the same room on");
        assertEquals(23, pr.spaces.size());
        assertFalse(pr.digging());
        assertNull(pr.spaceRefusal("Laundry", 1, s, 0), "20 m2 hold a laundry I");
    }

    @Test
    void aStandingRoomIsDrivenWider() {
        Production pr = shelter();
        Production.Recipe r = ProductionTest.recipe(Production.DIG_ID);
        ProductionTest.Crew wf = new ProductionTest.Crew(ProductionTest.worker("D", "Survival", 40));
        finish(pr, pr.startAt("Base", r, 1, 1, wf, "mess", ""), stocked(r, 1), wf, 0);
        assertEquals(138, space(pr, "mess").floor, 1e-9);
        assertEquals(10, pr.free(space(pr, "mess")), 1e-9, "the tables keep their 128, the new floor is free");
        assertNull(pr.startAt("Base", r, 1, 1, wf, "reserve", ""), "walled up");
        pr.prologue = false;
        pr.ground();
        assertNull(pr.startAt("Base", r, 1, 1, wf, Production.GROUND, ""), "no room is cut out of a meadow");
    }

    @Test
    void aCaveInLosesTheRunAndItsProps() {
        ShelterYearTest.Shelter w = new ShelterYearTest.Shelter();
        Production.Recipe r = ProductionTest.recipe(Production.DIG_ID);
        ProductionTest.Crew wf = new ProductionTest.Crew(ProductionTest.worker("D", "Survival", 40));
        assertEquals("", w.pr.caveIn(), "nobody digs");
        Production.Building site = w.pr.startAt("Base", r, 1, 1, wf, "", "Tunnel");
        site.job.work = 390;
        site.job.inputsTaken = true;
        String s = ShelterYear.apply(w, ShelterYear.event(11).hit, "", new Random(1));
        assertTrue(s.contains("the digging's run is lost"), s);
        assertEquals(0, site.job.work, 1e-9);
        assertFalse(site.job.inputsTaken, "new props before digging on");
        assertNotNull(site.job, "the job goes on");
    }

    // ------------------------------------------------------------------ older saves, the GM's, the prologue's end
    @Test
    void anOlderSaveGetsItsSpaces() {
        Production old = shelter();   // the shelter after its year
        old.prologue = false;
        old.build("Field", 2, "Field");
        old.build("Common room", 1, "Common room");
        old.spaces.clear();
        for (Production.Building b : old.buildings) b.space = "";
        assertEquals(23, old.upgradeSpaces());
        for (Production.Building b : old.buildings) assertFalse(b.space.isEmpty(), b.name);
        assertEquals(Production.GROUND, old.buildings.get(12).space);
        assertFalse(space(old, old.buildings.get(13).space).outdoors, "a room before the open ground");
        assertEquals(0, old.upgradeSpaces(), "once");

        Production camp = new Production();   // a base that never was the shelter
        camp.build("Tent", 1, "Tent");
        assertEquals(1, camp.upgradeSpaces(), "no shelter's rooms");
        assertEquals(Production.GROUND, camp.buildings.get(0).space);

        Production year = shelter();   // in the middle of the prologue: no open ground
        year.spaces.clear();
        for (Production.Building b : year.buildings) b.space = "";
        assertEquals(22, year.upgradeSpaces());
        assertNull(year.space(Production.GROUND));
        for (Production.Building b : year.buildings) assertFalse(b.space.isEmpty(), b.name);
    }

    @Test
    void aBuildingNobodyPickedARoomForFindsOne() {
        Production pr = shelter();
        Production.Building lab = pr.build("Laboratory", 2, "Laboratory");
        pr.house(lab, "");
        assertEquals("grow", lab.space, "the roomiest");
        Production.Building villa = pr.build("Villa", 2, "Villa");
        pr.house(villa, "");
        assertEquals("", villa.space, "196 m2: no room in the shelter, and the door is shut");
        pr.prologue = false;
        pr.house(villa, "");
        assertEquals(Production.GROUND, villa.space);
        assertNotNull(new Production().startAt("Base", ProductionTest.recipe("set-up-a-common-room"), 1, 1, crew()), "a bare base stands on open ground");
    }
}
