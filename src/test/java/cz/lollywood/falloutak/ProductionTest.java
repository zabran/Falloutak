package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Part 7, production (`07-PRODUCTION.md` §4, RULED 11-20; the catalogue `07b`): the gate, the shelter's rooms, jobs and the automatic
 * pick, speed, rarity by the marked inputs, power and water by the working day, upkeep, days that must pass, harvests, projects.
 */
class ProductionTest {
    /** A worker with this skill (a human's base + points). */
    static Production.Worker worker(String name, String skill, double atLeast, String... perks) {
        Character c = AirTest.human();
        c.name = name;
        int i = Rules.skillIndex(skill);
        c.points[i] = 0;
        c.points[i] = atLeast - c.skill(skill);                                        // exactly that skill
        assertEquals(atLeast, c.skill(skill), 1e-9);
        for (String p : perks) c.perks.add(new Character.Feat(p, "", ""));
        return new Production.Worker("person:" + name, name, c);
    }

    /** A workforce of these workers, remembering their activities. */
    static class Crew implements Production.Workforce {
        final List<Production.Worker> list = new ArrayList<>();
        final Map<String, String> activity = new HashMap<>();

        Crew(Production.Worker... ws) { list.addAll(List.of(ws)); }

        @Override public List<Production.Worker> all() { return list; }

        @Override public void assign(String id, String a) { activity.put(id, a); }
    }

    /** A store with Tier I water: a workshop or a kiln cools with it on its working days (round 5: "these use T1 water first"). */
    static Base cooled() {
        Base b = new Base(null);
        b.addUnits("Water", 1, 1, 200);
        return b;
    }

    static Production.Recipe recipe(String id) {
        Production.Recipe r = Production.RECIPES.get(id);
        assertNotNull(r, id);
        return r;
    }

    // ------------------------------------------------------------------ the catalogue
    @Test
    void theGateEveryTierIAndIIOfEveryTypeHasSeveralWaysOneKnownAtTheStart() {
        assertEquals(26, Production.TYPES.size());                                     // round 4: parts, not finished items
        for (Production.ItemType t : Production.TYPES.values()) {
            if (t.found_only) continue;
            for (int tier = 1; tier <= 2; tier++) {
                int all = 0, start = 0;
                for (Production.Recipe r : Production.RECIPES.values())
                    for (Production.Ttr m : r.makes)
                        if (m.type.equals(t.name) && m.tier == tier) { all++; if (r.atStart()) start++; }
                assertTrue(start >= 1, t.name + " " + tier + ": no recipe known at the start (the gate, 05c §7)");
                assertTrue(all >= 2, t.name + " " + tier + ": one way only (Marek 11-20: several ways to the same TTR)");
            }
        }
        for (Production.Recipe r : Production.RECIPES.values()) {
            assertTrue(Production.KINDS.containsKey(r.building), r.name + ": " + r.building);
            for (Production.Ttr t : r.makes) {
                assertTrue(Production.TYPES.containsKey(t.type), r.name + ": " + t.type);
                // 12-08 (3): an animal's tier is its genes', not the building's (the goats bred in a shed, Pens II)
                // 52nd (Marek 12-15): the bloomery in a Kiln II "allow it to make T3 steel ineffectively (with T3 kiln having better technology)"
                // 153 (88th): food is never capped by its building's tier (the keeping is pre-industrial: Food III at Tier I); the building
                // round (86th): nor is a kitchen's or the pens' work (the fire's, the pot's, the hand's: soap, boiled water, a goose's beak)
                if (!Production.SITES.contains(r.building) && !t.type.equals("Livestock") && !t.type.equals("Food") && !r.id.equals("bloomery")
                        && !r.building.equals("Kitchen") && !r.building.equals("Pens") && !t.type.equals("Water"))   // a made water: its process's
                    assertTrue(t.tier <= r.tier, r.name + ": the building's tier caps what it makes");
            }
            for (Production.Ttr t : r.inputs) assertTrue(Production.TYPES.containsKey(t.type), r.name + ": " + t.type);
            if (!r.atStart()) assertFalse(r.research.isEmpty(), r.name + ": a researched way names its research");
        }
    }

    @Test
    void startRecipesMarkEveryInputResearchedOnesOnlyTheirMain() {
        Production.Recipe start = recipe("recast-scrap"), better = recipe("bellows-furnace");
        assertTrue(start.inputs.stream().allMatch(i -> i.sets_rarity));               // round 2: "bad recipes may need all of them"
        assertEquals(1, better.inputs.stream().filter(i -> i.sets_rarity).count());   // "for better, only 1 material is needed"
        assertTrue(better.inputs.stream().mapToInt(i -> i.count).sum() < start.inputs.stream().mapToInt(i -> i.count).sum());
    }

    // ------------------------------------------------------------------ the shelter, a job, the pick
    @Test
    void theShelterIsTwelveRoomsWithItsPowerAndWater() {
        Production pr = new Production();
        assertEquals(12, pr.shelter());                                                // A1b: + its toilets; the 138th: + the staff quarters, the radio, the laundry; the 143rd: + the food store
        assertEquals(0, pr.shelter());                                                 // once
        assertEquals(195, pr.powerCap(), 1e-9);                                       // the 119th: 200 kWe less its deuterium's 2.5 %
        assertEquals(400, pr.waterCap(), 1e-9);                                       // round 8: "400 l sounds more reasonable"
        Production.Building ws = pr.buildings.stream().filter(b -> b.kind.equals("Workshop")).findFirst().orElseThrow();
        assertEquals(2, ws.tier);
        assertTrue(Production.fits(ws, recipe("recast-scrap")));
        assertTrue(Production.fits(ws, recipe("cold-hammer-weapon-parts")));         // a Workshop does a Workbench's work
        assertFalse(Production.fits(ws, recipe("potatoes-under-lamps")));
    }

    @Test
    void aJobTakesItsInputsAndMakesItsOutputAtTheSkillsSpeed() {
        Production pr = new Production();
        pr.shelter();
        Production.Building ws = pr.buildings.stream().filter(b -> b.kind.equals("Workshop")).findFirst().orElseThrow();
        Base base = new Base(null);
        base.addUnits("Metal", 1, 1, 6);
        base.addUnits("Fuel", 2, 1, 4);
        base.addUnits("Gear and tools", 2, 1, 1);                                      // upkeep's tool of the workshop's tier (round 5)
        ws.upkeepWeek = 0;                                                             // the 118th: this period's job and its parts
        Production.dueParts(ws);
        assertFalse(ws.partsDue.isEmpty(), "a Tier II workshop's job wears its build's parts");
        ws.partsDue.forEach((k, n) -> { String[] x = k.split("\\|"); base.addUnits(x[0], Integer.parseInt(x[1]), Integer.parseInt(x[2]), n); });
        assertTrue(ws.upkeepNeed() > 0.5 && ws.upkeepNeed() < 2, "about an hour every 8 weeks: " + ws.upkeepNeed());
        ws.upkeepDone = Math.max(0, ws.upkeepNeed() - 1);                              // its last hour left
        Crew crew = new Crew(worker("Honza", "Crafting", 60));                        // twice the minimum (30): twice as fast
        String m = pr.start(ws, recipe("recast-scrap"), 2, 1, crew);
        assertTrue(m.contains("Honza"), m);
        assertEquals("production", crew.activity.get("person:Honza"));
        // the upkeep's job comes first (its hour, its parts drawn); then 4 h of recipe at x2 = 2 h a run
        pr.advance(1, 0, base, crew, 0);
        assertTrue(ws.partsDue.isEmpty());
        ws.partsCarry.keySet().forEach(k -> { String[] x = k.split("\\|"); assertEquals(0, base.count(x[0], Integer.parseInt(x[1]), Integer.parseInt(x[2])), k); });
        assertEquals(ws.upkeepNeed(), ws.upkeepDone, 1e-9);
        assertEquals(0, base.count("Metal", 2, 0));
        pr.advance(2, 1, base, crew, 0);
        assertEquals(2, base.count("Metal", 2, 1));
        pr.advance(2, 3, base, crew, 0);
        assertEquals(4, base.count("Metal", 2, 1));
        assertNull(ws.job);                                                            // two runs: done
        assertTrue(ws.crew.isEmpty());
        assertEquals("", crew.activity.get("person:Honza"));                           // idle again
        assertEquals(0, base.count("Metal", 1, 0));
        assertEquals(0, base.count("Fuel", 2, 0));
        assertTrue(base.unlocked.contains(Base.key("Metal", 2, 1)));                  // made in the base: unlocked
        assertEquals(99.9, base.pools.get(Base.key("Gear and tools", 2, 1)).average(), 1e-9);   // an hour of upkeep: a Tier II tool 0.1 % an hour (39th)
    }

    @Test
    void thePickTakesTheBestFreeWorkersUpToTheSlots() {
        Production pr = new Production();
        pr.shelter();
        Production.Building ws = pr.buildings.stream().filter(b -> b.kind.equals("Workshop")).findFirst().orElseThrow();
        Production.Building kit = pr.buildings.stream().filter(b -> b.kind.equals("Kitchen")).findFirst().orElseThrow();
        Crew crew = new Crew(worker("A", "Crafting", 35), worker("B", "Crafting", 80), worker("C", "Crafting", 50),
                worker("D", "Crafting", 45), worker("E", "Crafting", 10));
        pr.start(ws, recipe("recast-scrap"), 0, 1, crew);
        assertEquals(List.of("person:B", "person:C", "person:D"), ws.crew);            // the best first, 3 slots
        Production.Recipe meat = recipe("cook-wasteland-meat");                       // Survival 15
        pr.start(kit, meat, 0, 1, crew);
        assertFalse(kit.crew.contains("person:B"));                                    // busy elsewhere
        assertNotNull(pr.add(ws, worker("F", "Crafting", 90), crew));                  // no free slot
        pr.drop(ws, "person:D", crew);
        assertNotNull(pr.add(ws, crew.list.get(4), crew));                             // E: below the minimum
        assertNull(pr.add(ws, worker("F", "Crafting", 90), crew));
    }

    @Test
    void aHigherTiersToolsRunALowerRecipeFasterByTheMeasuredRatio() {
        // 105 (Marek's 47th, 48th): a rifle's hours by its tooling, ~350 by hand, ~120 an armoury, ~18 today's small shop, ~1.8 the
        // 2040s' automated one (today's best line, Ruger 2021)
        assertEquals(1, Production.toolFactor(2, 2), 1e-9);
        assertEquals(120.0 / 18, Production.toolFactor(3, 2), 1e-9);                   // the 86th: slower below the tools it assumes
        assertEquals(18.0 / 120, Production.toolFactor(2, 3), 1e-9);
        assertEquals(1.8 / 350, Production.toolFactor(1, 4), 1e-9);                    // the steps multiply
        // 50th: the steps by what is made (a shirt by hand 11.4 x a machine's; a small still today no faster than a pot still)
        assertEquals("textile", Production.sector("Soft armour parts"));
        assertEquals(1 / 11.4, Production.toolFactor(Production.TOOL_STEPS.get("textile"), 1, 2), 1e-9);
        assertEquals(1 / 1.2, Production.toolFactor(Production.TOOL_STEPS.get(Production.sector("Chemicals")), 2, 3), 1e-9);
        assertEquals("other", Production.sector("Nothing such"));
        Production.Recipe r = recipe("recast-scrap");
        assertEquals(2, r.tier);
        Production pr = new Production();
        pr.build("Reactor", 4, "Reactor");
        Production.Building ws = pr.build("Workshop", 3, "W3");
        ws.upkeepWeek = 0;
        ws.upkeepDone = 99;
        Base base = cooled();
        base.addUnits("Metal", 1, 1, 3);
        base.addUnits("Fuel", 2, 1, 2);
        Crew one = new Crew(worker("X", "Crafting", r.min));                           // at the minimum: an hour of work an hour
        assertEquals("steel", Production.sector("Metal"));                               // 82nd: steel's own step, not the rifle's
        assertEquals(r.hours / 30, Production.need(ws, r, List.of()), 1e-9);
        pr.start(ws, r, 1, 1, one);
        pr.advance(Math.ceil(r.hours / 30 * 10) / 10, 0, base, one, 0);
        assertNull(ws.job);                                                            // done in the share of its hours
        assertEquals(2, base.count("Metal", 2, 1));
    }

    @Test
    void aBetterToolThanTheRecipeAsksServesAndSpeedsItUp() {
        // 52nd (Marek 12-15: "we have tools as part of building but also as separate equipment, so we should probably do efficiency
        // also with the tools, since they also have tiers"): felling by a stone axe, or at the wood step by a steel one
        Production.Recipe r = recipe("fell-trees");
        assertEquals(1, Production.ownTools(r));
        assertEquals(2, Production.ownTools(recipe("saw-pit")));                      // a pit saw is steel: its hours are a steel tool's
        assertEquals(3, Production.ownTools(recipe("machine-precision-parts")));      // the Workshop III's own tools, above its tool's
        assertEquals(3, Production.ownTools(recipe("reload-on-a-press")));            // 12-16: a progressive press is today's: never sped up again
        Production pr = new Production();
        Base base = cooled();
        base.addUnits("Gear and tools", 2, 1, 1);                                       // hand tools only, no stone tools
        Crew one = new Crew(worker("X", "Survival", r.min));
        Production.Building out = pr.startAt("Outside", r, 1, 1, one);
        assertNotNull(out);
        assertEquals(r.hours, Production.need(out, r, List.of()), 1e-9);               // before a tool is taken: the stone axe's hours
        pr.advance(0.1, 0, base, one, 0);
        assertEquals(2, out.job.toolTier);
        assertEquals(r.hours / 4.6, Production.need(out, r, List.of()), 1e-9);         // the wood step
        pr.advance(Math.ceil(r.hours / 4.6 * 10) / 10, 0.1, base, one, 0);
        assertFalse(pr.buildings.contains(out), "felled at the steel axe's pace");
        assertEquals(1, base.count("Gear and tools", 2, 0));                           // worn, not used up
    }

    @Test
    void speedCapsAtFourWorkersAddUpAndAnExtraIsHalfAgainFaster() {
        Production.Recipe r = recipe("recast-scrap");
        Production pr = new Production();
        pr.build("Reactor", 4, "Reactor");
        Production.Building ws = pr.build("Workshop", 2, "W");
        ws.upkeepWeek = 0;
        ws.upkeepDone = 99;                                                            // upkeep done for the week
        Base base = cooled();
        base.addUnits("Metal", 1, 1, 3);
        base.addUnits("Fuel", 2, 1, 2);
        Crew one = new Crew(worker("Master", "Crafting", 300));                        // x10 would be: capped at x4
        pr.start(ws, r, 1, 1, one);
        pr.advance(1, 0, base, one, 0);
        assertNull(ws.job);                                                            // 4 h of recipe in 1 h
        assertEquals(2, base.count("Metal", 2, 1));
        // two at the minimum: the hours add up (round 1-2)
        base.addUnits("Metal", 1, 1, 3);
        base.addUnits("Fuel", 2, 1, 2);
        Crew two = new Crew(worker("X", "Crafting", 30), worker("Y", "Crafting", 30));
        pr.start(ws, r, 1, 1, two);
        pr.advance(1, 1, base, two, 0);
        assertNotNull(ws.job);
        assertEquals(2, ws.job.work, 0.01);
        pr.advance(1, 2, base, two, 0);
        assertNull(ws.job);
        assertEquals(4, base.count("Metal", 2, 1));
        // an extra: the charger's spare part makes it x1.5
        Production.Recipe charge = recipe("charge-cells");
        assertTrue(charge.inputs.stream().anyMatch(i -> i.extra));
        base.addUnits("Power", 2, 1, 4);
        base.addUnits("Electronics", 2, 1, charge.inputs.stream().filter(i -> i.extra).mapToInt(i -> i.count).sum());   // A9: by the data
        Crew c3 = new Crew(worker("Z", "Engineering", 20));
        pr.start(ws, charge, 1, 1, c3);
        pr.advance(1, 3, base, c3, 0);
        assertEquals(1.5, ws.job.work, 0.01);
        assertEquals(0, base.count("Electronics", 2, 0));                              // the extra used up
    }

    @Test
    void rarityIsTheLowestOfTheMarkedInputsOnlyPerksCheatIt() {
        Production pr = new Production();
        pr.build("Reactor", 4, "Reactor");
        Production.Building ws = pr.build("Workshop", 2, "W");
        ws.upkeepWeek = 0;
        ws.upkeepDone = 99;
        Base base = cooled();
        base.addUnits("Metal", 1, 2, 3);                                               // rarity 2 scrap
        base.addUnits("Fuel", 2, 1, 2);
        Crew crew = new Crew(worker("H", "Crafting", 120));
        pr.start(ws, recipe("recast-scrap"), 1, 2, crew);                              // the start recipe marks the fuel too
        pr.advance(2, 0, base, crew, 0);
        assertEquals("needs 2 Fuel II R2", ws.job.waiting);
        base.addUnits("Fuel", 2, 2, 2);
        pr.advance(2, 2, base, crew, 0);
        assertEquals(2, base.count("Metal", 2, 2));
        // the researched way marks only the scrap: R1 fuel will do
        pr.known.add("bellows-furnace");
        Production.Building kiln = pr.build("Kiln", 2, "K");
        kiln.upkeepWeek = 0;
        kiln.upkeepDone = 99;
        base.addUnits("Metal", 1, 2, 2);
        pr.start(kiln, recipe("bellows-furnace"), 1, 2, crew);
        pr.advance(2, 4, base, crew, 0);
        assertEquals(4, base.count("Metal", 2, 2));
        // Master Craftsman: one rarity higher (02c)
        base.addUnits("Metal", 1, 1, 2);
        Crew mc = new Crew(worker("M", "Crafting", 120, "Master Craftsman"));
        pr.start(kiln, recipe("bellows-furnace"), 1, 1, mc);
        pr.advance(2, 6, base, mc, 0);
        assertEquals(6, base.count("Metal", 2, 2));
    }

    @Test
    void anUnknownRecipeWaitsForItsResearch() {
        Production pr = new Production();
        Production.Building k = pr.build("Kiln", 2, "K");
        assertTrue(pr.start(k, recipe("bellows-furnace"), 1, 1, new Crew()).startsWith("! "));
        assertTrue(pr.start(pr.build("Workbench", 1, "B"), recipe("recast-scrap"), 1, 1, new Crew()).startsWith("! "));   // the wrong room
        pr.known.add("bellows-furnace");
        assertFalse(pr.start(k, recipe("bellows-furnace"), 1, 1, new Crew()).startsWith("! "));
    }

    // ------------------------------------------------------------------ power, water, upkeep, days
    @Test
    void powerOnlyOnTheDaysItWorksTheKitchenEveryDay() {
        Production pr = new Production();
        pr.shelter();
        Base base = new Base(null);
        pr.advance(1, 0, base, new Crew(), 10);
        // the building round (researched): the filtration 0.1 + the scrubbers 0.72 (the 138th: two VA 300) + the kitchen III 5 always
        // + the 138th's laundry 0.16 and radio 0.026 (the radio is broken: it draws nothing); nobody works in the workshop: not its Tier II's 1
        // + the 143rd's food store 0.4 (its cooling)
        assertEquals(6.38, pr.powerUsed, 1e-9);
        // round 8: ten drink 20 l and wash 20 (the scrubbers' 10 l of condensate first), the kitchen 3 l each, the laundry III 1.5 each
        assertEquals(20 + (20 - 10) + 30 + 15, pr.waterUsed, 1e-9);
        assertEquals(0, base.count("Water", 2, 0));                                  // the condensate went to the washing
        Production.Building ws = pr.buildings.stream().filter(b -> b.kind.equals("Workshop")).findFirst().orElseThrow();
        base.addUnits("Metal", 1, 1, 3);
        base.addUnits("Fuel", 2, 1, 2);
        Crew crew = new Crew(worker("H", "Crafting", 30));
        ws.upkeepDone = 99;                                                            // the week's upkeep done: the hour is the job's
        pr.start(ws, recipe("recast-scrap"), 1, 1, crew);
        pr.advance(1, 1, base, crew, 10);
        assertEquals(7.38, pr.powerUsed, 1e-9);                                         // the workshop's day
        pr.advance(1, 2, base, crew, 10);
        assertEquals(7.38, pr.powerUsed, 1e-9);                                         // once a day
    }

    @Test
    void theFusionReactorMakesItsDeuteriumFromCleanWater() {
        // the 119th (Marek 12-19: "For the T4 fusion reactor, it will also need the deuterium prepared."): a day's deuterium at its full
        // output, 0.082 l of clean water a unit, electrolysed on its own power (it gives the base 195 of its 200 kWe)
        Production pr = new Production();
        pr.shelter();
        Production.Building reactor = pr.buildings.get(0), filtration = pr.buildings.get(1);
        assertEquals(0.082, reactor.kind().fuel_water, 1e-9);
        Base base = new Base(null);
        pr.advance(1, 0, base, new Crew(), 0);                                         // the first day: from its stock
        assertEquals(2920 - 1, reactor.fuelStock, 1e-9);                               // the pre-war charge: 8 years at full output (eVinci)
        assertTrue(pr.status(reactor).contains("heavy water for 2919 days"), pr.status(reactor));
        pr.advance(24, 1, base, new Crew(), 0);                                        // yesterday's spare clean water: the day's and one more
        assertEquals(2920, reactor.fuelStock, 1e-9);
        assertEquals(0, pr.fuelShort, 1e-9);
        // no clean water (the filtration stopped, the store's Tier II only): the stock carries it a day, then the power is cut
        filtration.condition = 0;
        base.addUnits("Water", 2, 1, 100);
        reactor.fuelStock = 1;
        List<String> out = pr.advance(24, 25, base, new Crew(), 0);
        assertEquals(0, pr.fuelShort, 1e-9);
        assertEquals(0, reactor.fuelStock, 1e-9);
        out = pr.advance(24, 49, base, new Crew(), 0);
        assertEquals(1, pr.fuelShort, 1e-9);
        assertEquals(0, pr.powerCap(), 1e-9);
        assertTrue(out.stream().anyMatch(x -> x.startsWith("Reactor has no heavy water left")), out.toString());
        assertEquals(100, base.count("Water", 2, 0), "dirty water is never electrolysed");
        // the store's clean water, whole litres, the rest carried: 10 of the day's 16 l
        base.addUnits("Water", 3, 1, 10);
        pr.advance(24, 73, base, new Crew(), 0);
        assertEquals(1 - 10 / (0.082 * 195), pr.fuelShort, 1e-9);
        assertEquals(0, base.count("Water", 3, 0));
        // the filtration again: the day after, its spare makes the day's and a day more toward a full stock
        filtration.condition = 100;
        pr.advance(24, 97, base, new Crew(), 0);
        assertEquals(0, pr.fuelShort, 1e-9);
        assertEquals(1, reactor.fuelStock, 1e-9);
    }

    @Test
    void withoutPowerTheWorkshopWaits() {
        Production pr = new Production();
        Production.Building ws = pr.build("Workshop", 2, "W");
        Base base = new Base(null);
        base.addUnits("Metal", 1, 1, 3);
        base.addUnits("Fuel", 2, 1, 2);
        Crew crew = new Crew(worker("H", "Crafting", 30));
        pr.start(ws, recipe("recast-scrap"), 1, 1, crew);
        pr.advance(10, 0, base, crew, 0);
        assertEquals("no power or water left today", ws.job.waiting);
        assertEquals(0, ws.job.work, 1e-9);
    }

    @Test
    void aMissedUpkeepJobWearsTheBuildingByItsTierAndItsCrewRepairsIt() {
        // round 6 (Marek 11-20): "The buildings must have condition lost in some absolute number - bigger tier, the less maintanance
        // and the longer it lasts abandoned." · "players must not be forced out before first year" [the clocks EXAMPLE]; the 118th
        // (177): "higher tiers fix rarely but in longer jobs": a job every 8 / 21 / 104 weeks at Tier II / III / IV (the 119th)
        Production pr = new Production();
        pr.shelter();
        Base base = new Base(null);
        List<String> out = pr.advance(170, 0, base, new Crew(), 0);
        Production.Building reactor = pr.buildings.get(0), filtration = pr.buildings.get(1);
        Production.Building ws = pr.buildings.stream().filter(b -> b.kind.equals("Workshop")).findFirst().orElseThrow();
        Production.Building dorm = pr.buildings.stream().filter(b -> b.kind.equals("Dormitories")).findFirst().orElseThrow();
        assertEquals(100, reactor.condition, 1e-9);                                    // no job due yet
        assertEquals(100, filtration.condition, 1e-9);
        assertTrue(out.stream().noneMatch(x -> x.contains("upkeep missed")), out.toString());
        // the first year with no tools: everything still works fully; the filtration's jobs due at weeks 21 and 42 missed
        out = pr.advance(52 * 168, 170, base, new Crew(), 0);
        assertEquals(100 - 2 * 21 * 100.0 / 260, filtration.condition, 1e-9);          // T III: 0 in 5 years running
        assertEquals(1, Production.efficiency(filtration), 1e-9);
        assertEquals(100 - 6 * 8 * 100.0 / 780, ws.condition, 1e-9);                   // T II idle (no job): 0 in 15 years abandoned
        assertEquals(100, reactor.condition, 1e-9);                                    // T IV: its first job at 104 weeks
        assertEquals(100 - 2 * 21 * 100.0 / 2080, dorm.condition, 1e-9);              // the 137th: its T III jobs missed, idle (no crew hours)
        assertTrue(out.contains("Water filtration: upkeep missed 2 jobs (one every 21 weeks), condition 100 → 83.8 %"), out.toString());
        // ... and down below 75 % it says so (the jobs at 63 and 84)
        out = pr.advance(10 * 168, 170 + 52 * 168, base, new Crew(), 0);
        assertTrue(out.contains("Water filtration: upkeep missed a job (one every 21 weeks), condition 83.8 → 75.8 %"), out.toString());
        out = pr.advance(21 * 168, 170 + 62 * 168, base, new Crew(), 0);
        assertTrue(out.contains("Water filtration: upkeep missed a job (one every 21 weeks), condition 75.8 → 67.7 %: it works less from now"), out.toString());
        out = pr.advance(20 * 168, 170 + 83 * 168, base, new Crew(), 0);
        assertEquals(100 - 104 * 100.0 / 1300, reactor.condition, 1e-9);              // its first job missed: 8 %, the same share as every tier's
        assertTrue(out.contains("Reactor: upkeep missed a job (one every 104 weeks), condition 100 → 92 %"), out.toString());
        // the GM's event (round 6: "The prologue should be full of events") [mine]
        double r0 = reactor.condition;
        assertEquals("Reactor: condition " + Production.pct(r0) + " → " + Production.pct(r0 - 30) + " % (works at 91 %)", pr.damage(reactor, 30));
        Crew crew = new Crew(worker("Tech", "Engineering", 40));
        pr.pick(reactor, crew);                                                        // an automatic room's crew: its upkeep
        assertEquals(List.of("person:Tech"), reactor.crew);
        // round 5: "upkeep needs tools of the same tier": without a Tier IV tool nothing moves
        double t = 170 + 103 * 168;                                                    // just past the reactor's first job
        base.addUnits("Gear and tools", 3, 1, 1);                                      // Tier III: not enough for the reactor
        pr.advance(5, t, base, crew, 0);
        assertEquals(r0 - 30, reactor.condition, 1e-9);
        assertTrue(pr.status(reactor).contains("WAITS: it needs Gear and tools of Tier IV or better"), pr.status(reactor));
        // the reactor's job: its year's researched hours over 104 weeks, as a fusion plant's divertor change (EU DEMO: every 2 years)
        assertEquals(Production.UPKEEP.get("Reactor").get(4).hours() * 104 / 52, reactor.upkeepNeed(), 1e-9);
        assertTrue(reactor.upkeepNeed() > 500, "a long job: " + reactor.upkeepNeed());
        assertTrue(pr.status(reactor).contains("a job every 104 weeks"), pr.status(reactor));
        base.addUnits("Gear and tools", 4, 1, 1);
        reactor.upkeepDone = pr.upkeep(reactor) - 1;                                   // the job's last hour, its parts drawn
        reactor.partsDue.clear();
        pr.advance(1 + 10, t + 5, base, crew, 0);                                      // 1 h upkeep (Tier IV), then repairs +0.4 an hour
        assertEquals(r0 - 30 + 4, reactor.condition, 1e-9);                            // round 7: a Tier IV room far more time demanding
        assertEquals((100 - reactor.condition) / 0.4, Production.repairHours(reactor), 1e-9);
        assertTrue(pr.status(reactor).contains(", repair " + Txt.f((100 - reactor.condition) / 0.4) + " crew h"), pr.status(reactor));
        assertEquals(99.45, base.pools.get(Base.key("Gear and tools", 4, 1)).average(), 1e-9);   // 11 h of work: a Tier IV tool 0.05 % an hour
        assertEquals(1, base.pools.get(Base.key("Gear and tools", 3, 1)).fresh);      // the Tier III one untouched
    }

    @Test
    void aRoomsRepairIsSlowerTheHigherItsTier() {
        // round 7 (Marek 11-21: "Yes, needed far less often, but far more time demanding.") [the numbers EXAMPLE]
        assertEquals(4, Production.repairPerHour(1), 1e-9);
        assertEquals(2, Production.repairPerHour(2), 1e-9);
        assertEquals(1, Production.repairPerHour(3), 1e-9);
        assertEquals(0.4, Production.repairPerHour(4), 1e-9);
        Production pr = new Production();
        int[] fromZero = {25, 50, 100, 250};
        for (int tier = 1; tier <= 4; tier++) {
            Production.Building b = pr.build("Workshop", tier, "W" + tier);
            b.condition = 0;
            assertEquals(fromZero[tier - 1], Production.repairHours(b), 1e-9);
        }
        // two workers repair twice as fast (their hours add up), the tool wears 1 % a crew hour
        Production.Building ws = pr.build("Workshop", 2, "W");
        ws.condition = 50;
        ws.upkeepWeek = 0;                                                             // this week's upkeep already done
        ws.upkeepDone = ws.upkeepNeed();
        Base base = new Base(null);
        base.addUnits("Gear and tools", 2, 1, 1);
        Crew crew = new Crew(worker("A", "Crafting", 40), worker("B", "Crafting", 40));
        pr.pick(ws, crew);
        pr.advance(5, 1, base, crew, 0);
        assertEquals(50 + 2 * 5 * 2, ws.condition, 1e-9);
        assertEquals(99, base.pools.get(Base.key("Gear and tools", 2, 1)).average(), 1e-9);   // 10 crew h at 0.1 %
    }

    @Test
    void aJobRoomWearsOnlyTheHoursItWorks() {
        // round 6: a missed job = its period's running hours at the running rate, the rest idle [EXAMPLE]
        Production pr = new Production();
        Production.Building ws = pr.build("Workshop", 2, "W");
        ws.upkeepWeek = 0;
        ws.ranHours = 40;
        double idle = 8 * 168 - 40;                                                    // a Tier II job every 8 weeks
        assertEquals(40 * 100.0 / (104 * 168) + idle * 100.0 / (780 * 168), pr.periodWear(ws), 1e-9);
        ws.upkeepDone = ws.upkeepNeed() / 2;                                           // half the job done: half the wear
        assertEquals((40 * 100.0 / (104 * 168) + idle * 100.0 / (780 * 168)) / 2, pr.periodWear(ws), 1e-9);
    }

    @Test
    void higherTiersFixRarelyButInLongerJobsWithTheirParts() {
        // the 118th (Marek 12-18, 177): "As long as "higher tiers fix rarely but in longer jobs" still works (needed for the reactor!)
        // then it is fine." The hours and parts a year researched (`consumption.md` 6-7), a job every 2 / 8 / 21 / 104 weeks
        assertEquals(List.of(2, 8, 21, 104), List.of(Production.upkeepWeeks(1), Production.upkeepWeeks(2), Production.upkeepWeeks(3), Production.upkeepWeeks(4)));
        Production pr = new Production();
        Production.Building w2 = pr.build("Workshop", 2, "W2"), w3 = pr.build("Workshop", 3, "W3"), w4 = pr.build("Workshop", 4, "W4");
        assertTrue(w2.upkeepNeed() < w3.upkeepNeed() && w3.upkeepNeed() < w4.upkeepNeed(), w2.upkeepNeed() + " " + w3.upkeepNeed() + " " + w4.upkeepNeed());
        assertEquals(Production.UPKEEP.get("Workshop").get(3).hours() * 21 / 52, w3.upkeepNeed(), 1e-9);
        // the 137th ("upkeep run - do it"): the dormitories costed too, a site still not
        assertEquals(Production.UPKEEP.get("Dormitories").get(1).hours() * 2 / 52, pr.build("Dormitories", 1, "D").upkeepNeed(), 1e-9);
        assertEquals(0, pr.build("Base", 1, "B").upkeepNeed(), 1e-9);
        // a job's parts: its year's over its jobs, the fractions carried; a Tier IV workshop's parts include Machinery IV
        Production.dueParts(w4);
        Production.Upkeep u4 = Production.UPKEEP.get("Workshop").get(4);
        for (Map.Entry<String, Double> e : u4.parts().entrySet()) {
            double owe = e.getValue() * 104 / 52;
            assertEquals((int) Math.floor(owe + 1e-9), (int) w4.partsDue.getOrDefault(e.getKey(), 0), e.getKey());
            assertEquals(owe - Math.floor(owe + 1e-9), w4.partsCarry.get(e.getKey()), 1e-9, e.getKey());
        }
        assertTrue(w4.partsDue.containsKey("Machinery|4|1"), w4.partsDue.toString());
        // without its parts the job waits, the crew works on; with them the first hour draws them
        Base base = new Base(null);
        base.addUnits("Gear and tools", 4, 1, 1);
        Crew crew = new Crew(worker("A", "Engineering", 60));
        pr.pick(w4, crew);
        w4.upkeepWeek = 0;
        pr.advance(1, 0, base, crew, 0);
        assertEquals(0, w4.upkeepDone, 1e-9);
        assertTrue(pr.status(w4).contains("WAITS for its parts: "), pr.status(w4));
        w4.partsDue.forEach((k, n) -> { String[] x = k.split("\\|"); base.addUnits(x[0], Integer.parseInt(x[1]), Integer.parseInt(x[2]), n); });
        pr.advance(1, 1, base, crew, 0);
        assertEquals(1, w4.upkeepDone, 1e-9);
        assertTrue(w4.partsDue.isEmpty());
        assertEquals(0, base.count("Machinery", 4, 1));
        // the next period's parts: the carried fractions with the new share
        Map<String, Double> carry = new HashMap<>(w4.partsCarry);
        Production.dueParts(w4);
        for (Map.Entry<String, Double> e : u4.parts().entrySet()) {
            double owe = carry.get(e.getKey()) + e.getValue() * 104 / 52;
            assertEquals((int) Math.floor(owe + 1e-9), (int) w4.partsDue.getOrDefault(e.getKey(), 0), e.getKey());
        }
        // the animals' care stays weekly, apart from the job
        Production.Building pens = pr.build("Pens", 2, "P");
        base.addUnits("Livestock", 3, 1, 10);                                          // 2 h a day
        pr.advance(1, 2, base, new Crew(), 0);
        assertEquals(14, pens.careNeed, 1e-9);
        assertTrue(pr.status(pens).contains("the animals' care 0/14 h this week"), pr.status(pens));
    }

    @Test
    void waterOfALowerTierComesFromTheStore() {
        // round 5 (Marek 11-20): "Lower-tier water - yes, agreed." · "workshop, kiln, still, scrubbers - I would make it rule that these
        // use T1 water first (reversed priority)."
        // round 8 ("Water: switch to the realistic version - yes"): 100 people drink 200 l and wash 200 l, the kitchen 3 l each
        Production pr = new Production();
        pr.shelter();
        Base base = new Base(null);
        base.addUnits("Water", 1, 1, 100);
        base.addUnits("Water", 2, 1, 100);
        base.addUnits("Food", 3, 1, 300);                                               // Marek 11-24: the people eat 3 portions a day
        List<String> out = pr.advance(1, 0, base, new Crew(), 100);
        // the people drink 200 of the filtration's 400; round 9: they wash with the scrubbers' condensate of the day (100) and the
        // store's Tier II (100), never Tier I unless chosen; the kitchen's 300 l: the filtration's other 200, then the store's best
        // first (only Tier I is left: 100)
        assertEquals(400, pr.waterUsed, 1e-9);
        assertEquals(0, base.count("Water", 1, 0));
        assertEquals(0, base.count("Water", 2, 0));
        Production.Building kitchen = pr.buildings.stream().filter(b -> b.kind.equals("Kitchen")).findFirst().orElseThrow();
        assertEquals(1, kitchen.waterTier);                                            // its food no better than Tier I water
        assertTrue(out.stream().noneMatch(s -> s.contains("short")), out.toString());
        // the 138th: the laundry's 1.5 l a person comes last of all, and in the shelter's 400 l there is none left for 100 people
        assertTrue(out.stream().anyMatch(s -> s.startsWith("Laundry: no power or water")), out.toString());
        // 210 people: they drink 20 l from the store (Tier II), wash with the condensate 210 and Tier II 80, 130 l short; the kitchen waits
        Production big = new Production();
        big.shelter();
        Base b2 = new Base(null);
        b2.addUnits("Water", 1, 1, 100);
        b2.addUnits("Water", 2, 1, 100);
        out = big.advance(1, 0, b2, new Crew(), 210);
        assertTrue(out.stream().anyMatch(s -> s.contains("the people drank 20 l of Tier II") && s.contains("one harm")), out.toString());
        assertTrue(out.contains("Washing: 130 l short today (420 l for 210 people)"), out.toString());
        assertTrue(out.stream().anyMatch(s -> s.startsWith("Kitchen and food store: no power or water")), out.toString());
        // not enough of any: the room waits and nothing is taken
        Production dry = new Production();
        dry.build("Reactor", 4, "Reactor");
        Production.Building k = dry.build("Kitchen", 3, "K");
        Base none = new Base(null);
        none.addUnits("Water", 1, 1, 15);
        assertTrue(dry.advance(1, 0, none, new Crew(), 4).stream().anyMatch(s -> s.startsWith("K: no power or water")));
        assertEquals(15 - 8, none.count("Water", 1, 0));                              // they drank 8, never washed in Tier I, the kitchen took none
        assertEquals(-1, k.chargedDay);
    }

    @Test
    void theWashingTakesTheCondensateFirstAndTheWoundedGetTheCleanWater() {
        // round 9 (Marek 11-21): "Washing takes the scrubbers' condensed water of the day first" - seems usable. · "I think germ water
        // is fine without wound." · "that one can be selected, so choosing the scrubber water and choosing T2 is the same answer"
        Production pr = new Production();
        pr.shelter();
        Base base = new Base(null);
        base.addUnits("Water", 1, 1, 50);
        base.addUnits("Water", 2, 1, 5);
        List<String> out = pr.advance(1, 0, base, new Crew(), 10, 4);
        // the 4 wounded's 8 l from the filtration; the 6 others' 12 l: the day's condensate 10, then the store's Tier II 2 (as filtered)
        assertEquals(3, base.count("Water", 2, 0));                                  // 5 − 2, and no condensate left for the store
        assertEquals(5, base.count("Water", 1, 0));                                  // washing: Tier I not chosen; 182: the kitchen's
                                                                                       // cleaning (3 l a person) takes it first, then
                                                                                       // the 138th's laundry (1.5 l a person)
        assertTrue(out.stream().noneMatch(s -> s.startsWith("Washing")), out.toString());   // germs on whole skin: no harm, none short
        assertEquals(0, pr.unwashed, 1e-9);
        // with fewer people the condensate is left over and goes into the store as Water II the same day
        Production small = new Production();
        small.shelter();
        small.washTier2 = false;                                                    // the players wash with clean water only
        Base b2 = new Base(null);
        small.advance(1, 0, b2, new Crew(), 10, 0);
        assertEquals(0, b2.count("Water", 2, 0));                                   // 182: stored, then the kitchen's dishes took it
                                                                                      // (the worst water first, before the filtration's)
        // round 11 (Marek 11-21): "Washing wounded with condensed water is worse, so boiled is used here instead." The wounded with
        // only the store's Tier II: taken as boiled water, its rads told, no infection roll
        Production poor = new Production();
        poor.build("Reactor", 4, "Reactor");
        Base b3 = new Base(null);
        b3.addUnits("Water", 2, 1, 10);
        out = poor.advance(1, 0, b3, new Crew(), 3, 2);
        assertTrue(out.stream().anyMatch(s -> s.contains("2 wounded washed in the store's Tier II water as boiled water: +1 rad each, no germs")), out.toString());
        assertTrue(out.stream().noneMatch(s -> s.contains("wound-infection")), out.toString());
        assertTrue(out.contains("Washing: 2 l short today (6 l for 3 people)"), out.toString());
        // the order: the wounded the clean water, then the store's Tier II (boiled), then the day's condensate (germs: a roll)
        assertArrayEquals(new int[]{Production.FILTRATION, 3, 2, Production.CONDENSATE}, poor.washOrder(true));
        assertArrayEquals(new int[]{Production.CONDENSATE, 2, Production.FILTRATION, 3}, poor.washOrder(false));
        double[] hurt = new double[6], whole = new double[6];
        hurt[Production.CONDENSATE] = 4;
        whole[2] = 6;                                                                 // the unwounded's filtered water: nothing told
        assertEquals(List.of("Washing: 2 wounded washed in the scrubbers' condensate: a wound-infection roll at 2 % each"),
                Production.washHarm(hurt, whole));
        // one row, two named items: the store's Water II is handed out as either
        assertTrue(Production.TYPES.get("Water").items.stream().filter(n -> n.tier == 2).map(n -> n.name).toList()
                .containsAll(List.of("Boiled water", "Filtered water")));
    }

    @Test
    void tierOneOnlyWhenChosenAndGoingUnwashedMakesThePeopleDirtyThenFilthy() {
        // round 9 (Marek 11-21): "we should make rules for the penalities. At least it should make infections and wounds/healing worse."
        Production pr = new Production();
        pr.build("Reactor", 4, "Reactor");
        pr.washTier1 = true;
        Base base = new Base(null);
        base.addUnits("Water", 1, 1, 30);
        List<String> out = pr.advance(1, 0, base, new Crew(), 5, 0);
        assertEquals(10, base.count("Water", 1, 0));                                 // 10 drunk, 10 washed with
        assertTrue(out.stream().anyMatch(s -> s.contains("5 people washed in Tier I water: +4 rads each")), out.toString());
        // a week with no water at all: 1, 2, ... 7 days unwashed on average
        Production dry = new Production();
        dry.build("Reactor", 4, "Reactor");
        List<String> week = dry.advance(24 * 3, 0, new Base(null), new Crew(), 5, 0);
        assertEquals(3, dry.unwashed, 1e-9);
        assertTrue(week.stream().anyMatch(s -> s.contains("Dirty (unwashed 3 days): wound-infection rolls x1.5")), week.toString());
        week = dry.advance(24 * 4, 72, new Base(null), new Crew(), 5, 0);
        assertEquals(7, dry.unwashed, 1e-9);
        assertTrue(week.stream().anyMatch(s -> s.contains("Filthy (unwashed 7 days)")), week.toString());
        // half the water every day: everyone washes every other day, about one day unwashed: no penalty
        Production half = new Production();
        half.build("Reactor", 4, "Reactor");
        for (int d = 0; d < 30; d++) {
            Base b = new Base(null);
            b.addUnits("Water", 3, 1, 10 + 5);                                      // 10 to drink, 5 of the 10 to wash
            half.advance(24, d * 24, b, new Crew(), 5, 0);
        }
        assertEquals(1, half.unwashed, 0.01);
        assertEquals(1, Production.infectionFactor(2.9), 0);
        assertEquals(1.5, Production.infectionFactor(3), 0);
        assertEquals(2, Production.infectionFactor(7), 0);
        // the healing rate −1 when filthy, never below 0
        Character c = new Character();
        int clean = c.healingRate();
        c.unwashedDays = 7;
        assertEquals(Math.max(0, clean - 1), c.healingRate());
        c.unwashedDays = 6.9;
        assertEquals(clean, c.healingRate());
    }

    @Test
    void aProductRoomsProductIsNoBetterThanItsWorstWater() {
        // the kitchen cooks with Tier I water: its Tier II meat comes out Tier I (one harm more, 04 §3.9)
        Production pr = new Production();
        pr.build("Reactor", 4, "Reactor");
        Production.Building k = pr.build("Kitchen", 3, "K");
        Base base = new Base(null);
        base.addUnits("Water", 1, 1, 40);
        base.addUnits("Food", 1, 1, 4);                                                 // the building round: a batch of four at a fire
        base.addUnits("Food", 3, 1, 15);                                                // the people's 15 portions, the best first
        base.addUnits("Fuel", 1, 1, 1);
        Crew crew = new Crew(worker("C", "Survival", 30));
        pr.start(k, recipe("cook-wasteland-meat"), 1, 1, crew);
        List<String> out = pr.advance(2, 0, base, crew, 5);                            // 5 people: drink 10, wash 10, the kitchen 15
        assertNull(k.job, out.toString());
        // 182 (the 124th): the kitchen's 3 l a person is its cleaning, the worst water first, capping nothing: the meat stays Tier II
        assertEquals(4, base.count("Food", 2, 1), out.toString());
        assertEquals(0, base.count("Food", 1, 1));
        assertTrue(base.count("Water", 1, 0) < 40, "the dishes took the Tier I water");
        // a recipe that makes water is not capped: its own water input is the product [mine]
        base.addUnits("Water", 2, 1, 10);                                             // nobody in the base that day: the kitchen draws none
        base.addUnits("Fuel", 1, 1, 2);
        pr.start(k, recipe("boil-filtered-water"), 1, 1, crew);
        pr.advance(2, 24, base, crew, 0);
        assertNull(k.job);
        assertEquals(10, base.count("Water", 3, 1));
    }

    @Test
    void theAnimalsDrinkASpringsWaterAndOnlyTierOneCapsTheirMilk() {
        // 181 (Marek's 124th: "Yes to both. Only T1 water is issue here."): the pens drink a spring's Tier II first; Tier II leaves the
        // goats' milk Tier II, Tier I (the rads) caps it to Tier I
        for (int w : new int[]{2, 1}) {
            Production pr = new Production();
            pr.build("Reactor", 4, "Reactor");
            pr.build("Root cellar", 1, "Cellar");   // the 142nd: the food kept cool, as the shelter's rooms kept it before
            Production.Building pens = pr.build("Pens", 2, "Pens");
            Base base = new Base(null);
            base.addUnits("Water", w, 1, 20);
            base.addUnits("Livestock", 3, 1, 2);
            base.addUnits("Food", 1, 1, 3);
            base.addUnits("Chemicals", 1, 2, 1);
            Crew crew = new Crew(worker("M", "Biology", 40));
            assertFalse(pr.start(pens, recipe("milk-the-goats"), 1, 1, crew).startsWith("!"));
            int season = Travel.season;
            Travel.season = 2;   // A10: summer, the goats graze (in winter they would eat the run's fodder)
            List<String> out;
            try { out = pr.advance(30, 0, base, crew, 0); } finally { Travel.season = season; }
            assertEquals(w == 2 ? 4 : 0, base.count("Food", 2, 0), "Water " + w + ": " + out);
            assertEquals(w == 2 ? 0 : 4, base.count("Food", 1, 0), "Water " + w + ": " + out);
        }
    }

    @Test
    void aBetterTierStandsInOnlyWhenThePlayerChoosesIt() {
        // 183 (the 124th: "yes, heigher tier can also be used for lower tier job"), the player's choice (a dearer thing never spent
        // unasked); never as good as what the recipe makes of that type
        Production.Recipe parts = recipe("make-mechanical-parts");   // 2 Metal II + a Gear and tools II tool -> 1 Machinery II
        Production.Ttr metal = parts.inputs.stream().filter(i -> i.type.equals("Metal")).findFirst().orElseThrow();
        assertEquals(2, Production.topTier(parts, metal, false));
        assertEquals(4, Production.topTier(parts, metal, true));
        Production.Recipe recast = recipe("recast-scrap");          // Metal I -> Metal II: never Metal II or better into it
        Production.Ttr scrap = recast.inputs.stream().filter(i -> i.type.equals("Metal")).findFirst().orElseThrow();
        assertEquals(1, Production.topTier(recast, scrap, true));
        Production.Ttr drug = new Production.Ttr();
        drug.type = "Chems"; drug.tier = 1;
        assertEquals(1, Production.topTier(parts, drug, true), "a drug is another thing by tier");
        Production pr = new Production();
        pr.build("Reactor", 4, "Reactor");
        Production.Building ws = pr.build("Workshop", 2, "W");
        Base base = new Base(null);
        base.addUnits("Water", 1, 1, 40);                                               // its cooling
        base.addUnits("Metal", 3, 1, 2);
        base.addUnits("Gear and tools", 2, 1, 1);
        Crew crew = new Crew(worker("S", "Crafting", 80));
        ws.upkeepDone = 99;
        pr.start(ws, parts, 1, 1, crew);
        pr.advance(4, 0, base, crew, 0);
        assertNotNull(ws.job, "not chosen: it waits for its Metal II");
        assertEquals(2, base.count("Metal", 3, 0));
        ws.job.betterTiers = true;
        pr.advance(4, 4, base, crew, 0);
        assertEquals(0, base.count("Metal", 3, 0), "chosen: the Metal III stands in");
        assertEquals(1, base.count("Machinery", 2, 0));
    }

    @Test
    void aBetterWaterStandsInButNeverAsGoodAsTheWaterMade() {
        // round 8 (Marek 11-21): "yes, fix that, but with care. Adding T III water to recipe making T II water from T I would be idiotic."
        Production.Recipe boil = recipe("boil-water"), distil = recipe("distil-water"), brew = recipe("home-brew");
        Production.Ttr boilW = boil.inputs.stream().filter(i -> i.type.equals("Water")).findFirst().orElseThrow();
        Production.Ttr distilW = distil.inputs.stream().filter(i -> i.type.equals("Water")).findFirst().orElseThrow();
        Production.Ttr brewW = brew.inputs.stream().filter(i -> i.type.equals("Water")).findFirst().orElseThrow();
        assertEquals(1, Production.topTier(boil, boilW));                              // I -> II: Tier I only
        assertEquals(2, Production.topTier(distil, distilW));                          // I -> III: Tier II will do too
        assertEquals(4, Production.topTier(brew, brewW));                              // not water made: any better water
        Production.Ttr fuel = brew.inputs.stream().filter(i -> i.type.equals("Food")).findFirst().orElseThrow();
        assertEquals(1, Production.topTier(brew, fuel));                               // only Water stands in
        Production pr = new Production();
        pr.build("Reactor", 4, "Reactor");
        Production.Building k = pr.build("Kitchen", 3, "K");
        Base base = new Base(null);
        base.addUnits("Food", 1, 1, 3);
        base.addUnits("Water", 3, 1, 1);                                               // no Tier I in the store, only clean water
        Crew crew = new Crew(worker("C", "Chemistry", 30));
        pr.start(k, brew, 1, 1, crew);
        pr.advance(1, 0, base, crew, 0);
        assertTrue(k.job == null || k.job.inputsTaken, k.job == null ? "" : k.job.waiting);   // the home brew takes the Tier III water (then ferments set aside, 40th)
        assertEquals(0, base.count("Water", 3, 0));
        // boiling never takes the better water
        Production pr2 = new Production();
        pr2.build("Reactor", 4, "Reactor");
        Production.Building k2 = pr2.build("Kitchen", 3, "K");
        Base b2 = new Base(null);
        b2.addUnits("Water", 3, 1, 10);
        b2.addUnits("Fuel", 1, 1, 2);
        Crew c2 = new Crew(worker("S", "Survival", 30));
        pr2.start(k2, boil, 1, 1, c2);
        pr2.advance(1, 0, b2, c2, 0);
        assertEquals("needs 10 Water I", k2.job.waiting);
        assertEquals(10, b2.count("Water", 3, 0));
    }

    @Test
    void theRepairJobMendsWornParts() {
        // round 5 [mine, EXAMPLE]: a run = 1 material of the tier + 1 h at the minimum 25; the kit's points (Mr. Fixit x2) to up to 3 parts
        Production pr = new Production();
        Production.Building wb = pr.build("Workbench", 2, "B");
        Base base = new Base(null);
        int per = 3 * Units.k("Hard armour parts", 2);   // A9: a run's 3 parts are 3 OLD units
        int H = BaseTest.count(Production.piece("Metal Armor", "Chest"), "Hard armour parts"), runs = (H + per - 1) / per;
        base.disassemble(Production.piece("Metal Armor", "Chest"), 1, 60);           // its H hard (and soft) at 60 %
        base.addUnits("Metal", 2, 1, runs + 2);
        Production.Recipe r = Production.repairRecipe("Hard armour parts", 2);
        assertNotNull(r);
        assertTrue(Production.fits(wb, r));
        assertFalse(Production.fits(wb, Production.repairRecipe("Hard armour parts", 3)));   // the building's tier caps it
        assertNull(Production.RECIPES.get(r.id));                                       // not in the recipe lists
        Crew crew = new Crew(worker("F", "Crafting", 100, "Mr. Fixit"));
        String m = pr.start(wb, r, 0, 1, crew);
        assertTrue(m.contains("until stopped"), m);
        List<String> out = pr.advance(runs, 0, base, crew, 0);                         // a run an hour at most; 60 points: 3 to full a run
        assertNull(wb.job, out.toString());
        assertEquals(0, base.worn("Hard armour parts", 2, 1));
        assertEquals(H, base.pools.get(Base.key("Hard armour parts", 2, 1)).fresh);
        assertEquals(2, base.count("Metal", 2, 1));                                     // a run of three a Metal: 3 + 3 + ... (the last fewer)
        assertTrue(out.stream().anyMatch(s -> s.contains("the repair is done")), out.toString());
        // Jury Rigging: any material of the tier when its own is missing
        base.disassemble(Production.piece("Metal Armor", "Head"), 1, 50);
        base.addUnits("Wood", 2, 1, 1);
        base.takeUnits("Metal", 2, 0, 2);
        Crew rig = new Crew(worker("J", "Crafting", 100, "Jury Rigging"));
        pr.start(wb, r, 1, 1, rig);
        pr.advance(1, runs, base, rig, 0);
        assertEquals(0, base.count("Wood", 2, 0));
        int hh = BaseTest.count(Production.piece("Metal Armor", "Head"), "Hard armour parts");   // 161 (a): the helmet's hard parts
        int mended = Math.min(per, hh);
        assertEquals((mended * 80 + (hh - mended) * 50) / (double) hh, base.pools.get(Base.key("Hard armour parts", 2, 1)).average(), 1e-9);   // up to 3 of them +30 (no Mr. Fixit)
    }

    @Test
    void aRepairRunTakesTheWorthItRestores() {
        // 162 (a), 96th (*"repair repairs what it is worth as well"*): a run's work = the worth it restores less its material's, over K
        // (a work hour's worth), at the minimum skill; a flat hour returned ~x7 on dear parts and lost on cheap ones
        Talks.loadWorths();
        final String PART = "Light weapon parts";   // 0.395.0: a dear part of the same gun (Firearm parts IV cost less than the metal now)
        Production pr = new Production();
        Production.Building wb = pr.build("Workbench", 4, "B");
        Base base = new Base(null);
        Production.Design p40 = Production.design("Pistols", "2040s pistol");
        int floor = 3 * Units.k(PART, 4);   // A9: the rule's 3 parts a run are 3 OLD units
        base.disassemble(p40, (int) Math.ceil((double) floor / BaseTest.count(p40, PART)), 50);   // that many Light weapon parts IV or more at 50 %
        Production.Recipe r = Production.repairRecipe(PART, 4);
        String mat = r.inputs.get(0).type;
        base.addUnits(mat, 4, 1, 2 * Units.k(mat, 4));
        Crew crew = new Crew(worker("M", "Crafting", 25));                            // the minimum: 15 points, at its pace
        pr.start(wb, r, 1, 1, crew);
        pr.advance(1, 0, base, crew, 0);
        double v = Talks.valueD(PART, 4, 1), mv = Talks.valueD(mat, 4, 1) * Units.k(mat, 4);
        int worn = base.worn(PART, 4, 1);
        int n4 = Math.min(worn, Math.max(floor, (int) Math.ceil(mv / (0.15 * v))));
        assertEquals(n4, wb.job.repairParts);
        assertEquals(15, wb.job.repairPoints, 1e-9);
        assertEquals((n4 * 0.15 * v - mv) / Talks.K, wb.job.repairNeed, 1e-9);
        assertTrue(wb.job.repairNeed > 5, "a dear part's run is long: " + wb.job.repairNeed);
        assertEquals(worn, base.worn(PART, 4, 1), "not mended within the hour");
        pr.advance(Math.ceil(wb.job.repairNeed), 1, base, crew, 0);
        assertNull(wb.job, "the one run done");
        assertEquals((n4 * 65 + (worn - n4) * 50) / (double) worn, base.pools.get(Base.key(PART, 4, 1)).average(), 1e-9);
        // a cheap part whose material is dearer than one mend: as many parts a run as cover the material, the least run
        Production.Building wb1 = pr.build("Workbench", 1, "C");
        Production.Design robes = Production.design("Body armour", "Robes");
        int rp = 30 * BaseTest.count(robes, "Soft armour parts");
        base.disassemble(robes, 30, 50);                                                 // 30 robes' Soft armour parts I at 50 %
        int tk = Units.k("Textile", 1);
        base.addUnits("Textile", 1, 1, tk);                                               // A9: a run's one OLD unit of its material
        pr.start(wb1, Production.repairRecipe("Soft armour parts", 1), 1, 1, crew);
        pr.advance(0.01, 20, base, crew, 0);
        double sv = Talks.valueD("Soft armour parts", 1, 1), tv = Talks.valueD("Textile", 1, 1) * tk;
        int n = Math.max(3 * Units.k("Soft armour parts", 1), (int) Math.ceil(tv / (0.15 * sv)));
        assertEquals(Math.min(rp, n), wb1.job.repairParts);
        assertEquals(Math.max(Production.REPAIR_MIN_HOURS, (wb1.job.repairParts * 0.15 * sv - tv) / Talks.K), wb1.job.repairNeed, 1e-9);
        assertTrue(wb1.job.repairParts * 0.15 * sv >= tv - 1e-9 || wb1.job.repairParts == rp, "the run restores at least its material");
    }

    @Test
    void theRecipesAreRankedAndTheFullyOutdatedFound() {
        // round 5 (Marek 11-20): "filter both by input and output and that the best recipes are shown on top, and probably hide these
        // fully outdated"
        Production pr = new Production();
        pr.build("Workshop", 2, "W");
        Production.Recipe old = recipe("recast-scrap"), better = recipe("bellows-furnace");
        assertTrue(Production.dominates(better, old));
        assertFalse(Production.dominates(old, better));
        assertNull(pr.outdatedBy(old));                                                // not known yet
        pr.known.add(better.id);
        assertNull(pr.outdatedBy(old));                                                // known, but no kiln to run it
        pr.build("Kiln", 2, "K");
        assertEquals(better, pr.outdatedBy(old));
        // the best first: the highest tier made, then the fewest inputs and hours a unit made
        List<Production.Recipe> metal = Production.rank(Production.RECIPES.values(), "metal ii", "");
        assertFalse(metal.isEmpty());
        for (Production.Recipe r : metal) assertTrue(Production.matches(r.makes, "metal ii"), r.name);
        for (int i = 1; i < metal.size(); i++) {
            Production.Recipe a = metal.get(i - 1), b = metal.get(i);
            assertTrue(Production.madeTier(a, "metal ii") > Production.madeTier(b, "metal ii")
                    || Production.perUnit(a, "metal ii") <= Production.perUnit(b, "metal ii") + 1e-9, a.name + " before " + b.name);
        }
        for (Production.Recipe r : Production.rank(Production.RECIPES.values(), "", "salvage")) assertTrue(Production.matches(r.inputs, "salvage"), r.name);
    }

    @Test
    void daysMustPassWhateverTheHandsAndHarvestsFollowTheFactor() {
        Production pr = new Production();
        pr.build("Reactor", 4, "Reactor");
        pr.build("Root cellar", 1, "Cellar");   // the 142nd: the food kept cool, as the shelter's rooms kept it before
        Production.Building ws = pr.build("Workshop", 2, "W");
        Base base = cooled();
        int tk = Units.k("Textile", 1), t2 = Units.k("Textile", 2);   // A9: two raw hides and one leather, in today's units
        base.addUnits("Textile", 1, 1, 2 * tk);
        base.addUnits("Chemicals", 1, 1, 1);
        base.addUnits("Gear and tools", 2, 1, 1);                                      // 13 weeks of the workshop's upkeep
        base.addUnits("Water", 1, 1, 3000);                                            // and its water for the 90 days
        Crew crew = new Crew(worker("T", "Crafting", 100));
        pr.start(ws, recipe("tan-hides"), 1, 1, crew);
        pr.advance(24, 0, base, crew, 0);
        // 40th: the work is done, the 90 days are not: the hides wait in the pit, the workshop and its crew are free
        assertNull(ws.job, "set aside: the room is free");
        assertEquals("", crew.activity.get("person:T"));
        assertEquals(1, pr.aside.size());
        assertEquals(0, base.count("Textile", 2, 1));
        assertTrue(Production.setsAside(ws, recipe("tan-hides")));
        assertFalse(Production.setsAside(pr.build("Field", 2, "F0"), recipe("field-potatoes")), "a field holds its days: the land is in use");
        pr.advance(90 * 24, 24, base, crew, 0);
        assertTrue(pr.aside.isEmpty());
        assertEquals(t2, base.count("Textile", 2, 1));
        // a field at half a harvest (the nuclear autumn): 10 potatoes → 5
        Production.Building field = pr.build("Field", 2, "Field");
        pr.harvestSet = 50.0;
        base.addUnits("Seeds", 2, 1, 1);
        base.addUnits("Gear and tools", 2, 1, 1);                                      // 17 weeks of upkeep: without a tool the field breaks (round 5)
        Crew farmer = new Crew(worker("F", "Biology", 15));
        pr.start(field, recipe("field-potatoes"), 1, 1, farmer);
        int was = Travel.season;
        Travel.season = 1;                                                             // question 228: sown in spring
        try { pr.advance(121 * 24, 14 * 24, base, farmer, 0); } finally { Travel.season = was; }
        // on clean ground half comes in Tier III (09e round 5): 75 + 75 of a 300 harvest at half
        assertEquals(75, base.count("Food", 2, 1));
        assertEquals(75, base.count("Food", 3, 1));
        assertEquals(1, base.count("Seeds", 2, 1));                                    // the seed is set aside first (the 198th)
    }

    @Test
    void aGrowRoomIsBuiltFromTheStartAndGrowsTheFieldsWaysIndoors() {
        // part 8 round 8 (Marek 11-21: "Grow room III can be build from the start, if players bring seeds and soil, it makes sense."):
        // the soil, the grow lamps and the racks; no research
        Production.Recipe build = recipe("build-a-grow-room");
        assertTrue(build.atStart());
        assertEquals("Grow room", build.builds.kind);
        assertEquals(3, build.builds.tier);
        Production pr = new Production();
        pr.build("Reactor", 4, "Reactor");
        pr.build("Root cellar", 1, "Cellar");   // the 142nd: the food kept cool, as the shelter's rooms kept it before
        Base base = new Base(null);
        base.addUnits("Stone and glass", 1, 1, 20);                                     // the soil (two flowerpots hauls)
        base.addUnits("Electronics", 3, 1, 2 * Units.k("Electronics", 3));              // the grow lamps (A9: two old units)
        base.addUnits("Wood", 2, 1, 4);
        Crew gardener = new Crew(worker("G", "Biology", 80));
        assertNotNull(pr.startAt("Base", build, 1, 1, gardener));
        pr.advance(24, 0, base, gardener, 0);
        Production.Building room = pr.buildings.stream().filter(b -> "Grow room".equals(b.kind)).findFirst().orElseThrow();
        assertEquals(3, room.tier);
        assertEquals(0, base.count("Stone and glass", 1, 1));
        // round 7 ("Should it grow the field's Tier II ways indoors" - yes.): the whole harvest under lamps
        pr.harvestSet = 50.0;
        base.addUnits("Water", 3, 1, 3000);                                             // the room draws its water every day
        base.addUnits("Seeds", 2, 1, 1);
        base.addUnits("Gear and tools", 3, 1, 1);
        Crew farmer = new Crew(worker("F", "Biology", 15));
        assertTrue(Production.fits(room, recipe("field-potatoes")));
        assertTrue(Production.fits(room, recipe("select-seed")));
        assertTrue(Production.fits(room, recipe("potatoes-under-lamps")));                 // the pre-war seed's Food III
        pr.start(room, recipe("field-potatoes"), 1, 1, farmer);
        pr.advance(121 * 24, 14 * 24, base, farmer, 0);
        assertEquals(300, base.count("Food", 2, 1));                                    // no harvest factor indoors
        assertEquals(1, base.count("Seeds", 2, 1));
    }

    @Test
    void projectsMakeBuildingsAndSitesComeAndGo() {
        Production pr = new Production();
        Base base = new Base(null);
        Production.Recipe kiln = recipe("build-a-kiln");                                // 45th: its real masses, read from the recipe
        for (Production.Ttr in : kiln.inputs) base.addUnits(in.type, in.tier, 1, in.count);
        Crew crew = new Crew(worker("A", "Crafting", 50), worker("B", "Crafting", 50));
        Production.Building site = pr.startAt("Base", kiln, 1, 1, crew);
        assertNotNull(site);
        assertEquals(2, site.crew.size());
        pr.advance(kiln.hours / 4, 0, base, crew, 0);                                  // its hours of work at x2 by two
        assertTrue(pr.buildings.stream().anyMatch(b -> b.kind.equals("Kiln") && b.tier == 2));
        assertFalse(pr.buildings.contains(site));                                      // the site is gone with its job
        Production.Building out = pr.startAt("Outside", recipe("gather-wood"), 2, 1, crew);
        assertEquals("gathering", crew.activity.get("person:A"));                      // outside: 0 XP until part 9
        pr.advance(2, 6, base, crew, 0);
        assertEquals(240, base.count("Wood", 1, 1), "98: sticks and deadwood in 0.5 kg units");
        assertFalse(pr.buildings.contains(out));
    }

    @Test
    void stoppingGivesTheRunsInputsBack() {
        Production pr = new Production();
        pr.build("Reactor", 4, "Reactor");
        Production.Building ws = pr.build("Workshop", 2, "W");
        Base base = new Base(null);
        base.addUnits("Metal", 1, 1, 3);
        base.addUnits("Fuel", 2, 1, 2);
        Crew crew = new Crew(worker("H", "Crafting", 30));
        pr.start(ws, recipe("recast-scrap"), 0, 1, crew);
        pr.advance(1, 0, base, crew, 0);
        assertEquals(0, base.count("Metal", 1, 0));
        assertTrue(pr.stop(ws, crew, base).contains("stopped"));
        assertEquals(3, base.count("Metal", 1, 1));
        assertEquals(2, base.count("Fuel", 2, 1));
        assertTrue(ws.crew.isEmpty());
    }

    // ------------------------------------------------------------------ the store's things (part 7's types)
    @Test
    void theStoreKeepsEveryTypeLowestRarityFirst() {
        Base b = new Base(null);
        b.addUnits("Metal", 2, 2, 2);
        b.addUnits("Metal", 2, 1, 3);
        assertEquals(5, b.count("Metal", 2, 0));
        assertEquals(1, b.takeUnits("Metal", 2, 0, 4));                                // the lowest first: three R1, one R2
        assertEquals(1, b.count("Metal", 2, 2));
        assertEquals(0, b.takeUnits("Metal", 2, 0, 5));                                // not enough: nothing taken
        assertEquals(1, b.count("Metal", 2, 0));
        b.addUnits("Gear and tools", 2, 1, 1);   // the TTR: the gas filters and the kit "about the same worth" (Marek 11-28): one row
        Base.Pool tools = b.pools.get(Base.key("Gear and tools", 2, 1));
        assertTrue(b.choices(tools).contains("Armour repair kit"));
        assertTrue(b.choices(tools).contains("Gas filter"));
        assertEquals("gear:Armour repair kit", Items.storeId("Gear and tools", 2, 1, "Armour repair kit"));
        assertArrayEquals(new String[]{"Chems", "4", "1", "Buffout"}, Items.ttrOf("chem:Buffout"));   // 04i: the 2040s = Tier IV
        assertTrue(b.putThing("Food", 3, 1, "Potatoes", 4));
        assertTrue(b.takeThing(Base.key("Food", 3, 1), "Potatoes"));
        assertEquals(3, b.count("Food", 3, 1));
        b.wear("Gear and tools", 2, 60);
        b.wear("Gear and tools", 2, 60);                                               // worn out: gone
        assertEquals(0, b.count("Gear and tools", 2, 0));
        assertEquals(26, Base.types().size());                                         // round 4: parts, not finished items
    }

    // ------------------------------------------------------------------ round 4 (Marek 11-20)
    @Test
    void everyAssembledItemTakesKnownParts() {
        assertEquals(490, Production.DESIGNS.size());   // the 212th: the three link radios; the 209th: the Workshop pistol; TODO 175: the flashbang; the 154th (A4): the HE rocket (T III), the Diamond-edged arrows (T IV); the 146th: the four tripods, the smart anti-tank mine; the 112th: the steel and factory bipods (T II, T III); the 103rd: the Arc rifle (the arc caster's Tier IV); the 98th: the Titanium hatchet (the one-handed Tier IV axe); TODO 52 (0.238.0): the Steel shovel; TODO 98 (0.236.0): the Two-handed sword, the 7.62x39 revolver (the CoS weapons' rows); TODO 108 (0.234.0): the 2040s guns and launchers, their hot and guided loads, the five T IV accessories, mines and alarms; the EOD suit's pieces at T III; 0.225.0: the lasso, the boomerang; 0.206.0: the bio-silk vest; 0.192.0: the claw knuckles, the beak spear, the silk vest, the down jacket; 0.189.0: the Dream darts (RULED 12-04 (2)); 0.155.0: the 60 mm mortar bombs I-III (OPEN 55); 0.151.0: the 11 drones and the drone jammer (TODO 28); 0.138.0: the air and smart dart rifles (TODO 38), the pulse pistol (TODO 35); 0.137.0: the pulse grenade (TODO 27, the EMP); 0.127.0: the four poison darts (07-ITEMS §4); 0.126.0: the four armour upgrades (05b §3); 0.111.0: the sleep darts (opium, the tranquilliser and its double dose, the knockout; 04j §7h); 0.104.0: the traps by kind (05d §7c); 0.103.0: the throws, blows and darts, the stones and darts; 0.102.0: the six shields; 0.101.0: the armour of rounds 7-8 (20 sets, their pieces); 0.100.0: black powder (4 guns, 4 loads); 0.97.0: the plasma saber; 0.96.0: Tier IV of 2046, the accessories; 0.95.0: every weapon type Tier I-IV; 0.94.0: the calibres' loads, the region's guns, the sci-fi (05d)
        for (Production.Design d : Production.DESIGNS.values()) {
            assertFalse(d.parts.isEmpty(), d.key());
            for (Production.Part p : d.parts) assertTrue(Production.TYPES.containsKey(p.type), d.key() + ": " + p.type);
        }
        for (Production.Category c : Production.CATEGORIES)
            assertTrue(Production.DESIGNS.values().stream().anyMatch(d -> d.category.equals(c.name) && d.tier <= 2 && d.rarity == 1), c.name);
        assertNotNull(Production.piece("Power Armor", "Feet"));
        assertTrue(Production.LEGACY.containsKey("Pistol ammo"));
    }

    @Test
    void aBuildingWorksLessAsItsConditionFalls() {
        // "could be good at the start, since it will get worse as condition worsens."
        Production pr = new Production();
        Production.Building r = pr.build("Reactor", 4, "Reactor");
        assertEquals(1, Production.efficiency(r), 1e-9);
        r.condition = 75;
        assertEquals(1, Production.efficiency(r), 1e-9);
        r.condition = 37.5;
        assertEquals(0.75, Production.efficiency(r), 1e-9);
        assertEquals(195 * 0.75, pr.powerCap(), 1e-9);                                 // the 119th: 195 to the base
        r.condition = 0;
        assertEquals(0, pr.powerCap(), 1e-9);
        // the crew's work too: a workshop at 37.5 %, a worker at twice the minimum: 2 h of work an hour x 0.75
        r.condition = 100;
        Production.Building ws = pr.build("Workshop", 2, "W");
        ws.condition = 37.5;
        Base base = cooled();
        base.addUnits("Metal", 1, 1, 3);
        base.addUnits("Fuel", 2, 1, 2);
        Crew crew = new Crew(worker("H", "Crafting", 60));
        pr.advance(1, 0, base, crew, 0);
        ws.upkeepDone = 99;                                                            // the week's upkeep done: the hour is the job's
        pr.start(ws, recipe("recast-scrap"), 1, 1, crew);
        pr.advance(1, 1, base, crew, 0);
        assertEquals(1.5, ws.job.work, 1e-9);
        assertTrue(pr.status(ws).contains("condition 37.5 % (works at 75 %)"), pr.status(ws));
    }

    @Test
    void theProductionPerksAreOfferedAndRun() {
        // round 4: "Production perks - yes, add them as part of this update."
        for (String p : List.of("Salvager", "Assembly Line", "Master Craftsman", "Cook", "Good Harvest", "Quartermaster", "Foreman"))
            assertFalse(Data.PERKS.get(p).parked(), p);
        // part 8 in the plugin (0.51.0): the research ones offered in their RULED forms, Reverse Engineer with them
        for (String p : List.of("Data Miner", "Prototype", "Lab Rat", "Flash of Insight", "Reverse Engineer")) assertFalse(Data.PERKS.get(p).parked(), p);
        // Quartermaster: the faction's upkeep -20 % (02c) [the base's buildings: mine]
        Production pr = new Production();
        Production.Building ws = pr.build("Workshop", 2, "W");
        pr.advance(1, 0, new Base(null), new Crew(worker("Q", "Economy", 100, "Quartermaster")), 0);
        assertEquals(ws.upkeepNeed() * 0.8, pr.upkeep(ws), 1e-9);
        pr.advance(1, 1, new Base(null), new Crew(), 0);
        assertEquals(ws.upkeepNeed(), pr.upkeep(ws), 1e-9);
        // Salvager: +50 % from found junk taken apart; the half carried to the next run
        assertTrue(Production.salvage(recipe("take-apart-junk")));
        assertFalse(Production.salvage(recipe("recast-scrap")));
        Production.Building wb = pr.build("Workbench", 2, "B");
        Base base = new Base(null);
        base.addUnits("Salvage", 1, 1, 40);
        Crew crew = new Crew(worker("S", "Crafting", 50, "Salvager"));
        pr.start(wb, recipe("take-apart-junk"), 2, 1, crew);
        pr.advance(10, 2, base, crew, 0);
        assertNull(wb.job);
        assertEquals(24, base.count("Metal", 1, 1));                                  // 12 + 12
    }

    @Test
    void aRaiseUpgradesTheStandingBuildingAndNeedsOne() {
        // THE BUILDING ROUND: a raise upgrades the standing building of the tier below, never a second one for the increment's price
        Production pr = new Production();
        Base base = new Base(null);
        Production.Recipe raise = recipe("raise-a-kitchen-to-ii");
        Crew crew = new Crew(worker("A", "Crafting", 100), worker("B", "Crafting", 100));
        assertNull(pr.startAt("Base", raise, 1, 1, crew), "no Kitchen I to raise");
        Production.Building hearth = pr.build("Kitchen", 1, "Hearth");
        for (Production.Ttr in : raise.inputs) base.addUnits(in.type, in.tier, 1, in.count);
        assertNotNull(pr.startAt("Base", raise, 1, 1, crew));
        pr.advance(40, 0, base, crew, 0);
        assertEquals(1, pr.buildings.stream().filter(b -> b.kind.equals("Kitchen")).count(), "one kitchen, raised");
        assertEquals(2, hearth.tier);
        assertEquals("Hearth", hearth.name);
    }

    @Test
    void aTiersOwnPowerAndPlacesAHearthDrawsNone() {
        // THE BUILDING ROUND (researched): a hearth draws no power, today's kitchen 110-150 kWh a day (5 unit-days)
        Production pr = new Production();
        Production.Building hearth = pr.build("Kitchen", 1, "Hearth"), modern = pr.build("Kitchen", 3, "Kitchen");
        Production.Kind k = Production.KINDS.get("Kitchen");
        assertEquals(0, k.power(1), 1e-9);
        assertEquals(5, k.power(3), 1e-9);
        assertEquals(2, hearth.slots());
        assertEquals(3, modern.slots());
        assertEquals(1, Production.KINDS.get("Workshop").power(2), 1e-9, "the shelter's maintenance workshop: lights and a grinder");
    }

    @Test
    void aHearthDriesTheJerkySlowerThanTodaysKitchen() {
        // THE BUILDING ROUND (86th: "every bigger tier building should have an advantage, but it cannot be gate"): the jerky at a
        // hearth, its hours timed for today's slicer and racks, the food's steps slower (3.1 and 1.4)
        Production pr = new Production();
        Production.Recipe jerky = recipe("dry-jerky");
        assertEquals(1, jerky.tier);
        assertEquals(1, Production.toolFactor(pr.build("Kitchen", 3, "K"), jerky), 1e-9);
        assertEquals(3.1 * 1.4, Production.toolFactor(pr.build("Kitchen", 1, "Hearth"), jerky), 1e-9);
        assertEquals(1.4, Production.toolFactor(pr.build("Kitchen", 2, "Range"), jerky), 1e-9);
    }

    @Test
    void aGeneratorBurnsItsFuelOnlyForThePowerUsedBeyondTheFreeSources() {
        // 184 (Marek's 124th: "Reactors (any plant/power generator) needs more versions and tiers"): a fuelled generator promises only
        // what its fuel in store covers, and burns it for the power used beyond the free sources [a test kind; the real ones researched]
        Production.Kind g = new Production.Kind();
        g.kind = "Test genset"; g.automatic = true; g.daily = true; g.slots = 1;
        g.produces.put("power", 10.0);
        g.fuel_type = "Fuel"; g.fuel_tier = 1; g.fuel_per_unit = 2;
        Production.KINDS.put(g.kind, g);
        try {
            Production pr = new Production();
            pr.build("Test genset", 3, "Genset");
            Base base = new Base(null);
            base.addUnits("Fuel", 2, 1, 12);                                              // a better fuel serves
            pr.coverFuel(base);
            assertEquals(6, pr.fuelledCap, 1e-9, "12 fuel at 2 a unit-day: 6 of its 10");
            assertEquals(6, pr.powerCap(), 1e-9);
            pr.lastFree = 0;
            List<String> out = new ArrayList<>();
            pr.burnFuel(base, 4, out);                                                    // 4 unit-days used: 8 fuel
            assertEquals(4, base.count("Fuel", 2, 0), out.toString());
            pr.lastFree = 5;
            pr.burnFuel(base, 4, out);                                                    // the free sources covered it: none burnt
            assertEquals(4, base.count("Fuel", 2, 0));
        } finally {
            Production.KINDS.remove("Test genset");
        }
    }

    @Test
    void aWellFillsTheStoreAndAFilterRaisesItsWater() {
        // 184 (the 124th: "Water filtration is quite needed"): a well's spring water into the store a day, a filter's Tier I turned to II
        Production.Kind w = new Production.Kind();
        w.kind = "Test well"; w.automatic = true; w.daily = true;
        w.stores.put("Water|2", 300.5);
        Production.Kind f = new Production.Kind();
        f.kind = "Test filter"; f.automatic = true; f.daily = true;
        f.turns_from = "Water|1"; f.turns_to = "Water|2"; f.turns_per_day = 100;
        Production.KINDS.put(w.kind, w);
        Production.KINDS.put(f.kind, f);
        try {
            Production pr = new Production();
            pr.build("Test well", 1, "Well");
            pr.build("Test filter", 2, "Filter");
            Base base = new Base(null);
            base.addUnits("Water", 1, 1, 150);
            List<String> out = new ArrayList<>();
            pr.storeDaily(base, out);
            assertEquals(400, base.count("Water", 2, 0), "300 from the well, 100 turned");
            assertEquals(50, base.count("Water", 1, 0));
            pr.storeDaily(base, out);
            assertEquals(751, base.count("Water", 2, 0), "the well's half litres carried; the filter turned the last 50");
            assertEquals(0, base.count("Water", 1, 0));
        } finally {
            Production.KINDS.remove("Test well");
            Production.KINDS.remove("Test filter");
        }
    }

    @Test
    void aTierGivesItsOwnPowerAndBurnsItsOwnFuelAndTheSunFollowsTheSeason() {
        // 184 (the 124th: "more versions and tiers"): a tier's own output and fuel; the sun's output by the season (winter, spring,
        // summer, autumn) [a test kind; the real ones researched: PVGIS at Jihlava]
        Production.Kind g = new Production.Kind();
        g.kind = "Test gasifier"; g.automatic = true; g.daily = true;
        g.produces.put("power", 5.0);
        g.produces_tiers.put("power", new double[]{0, 5, 20, 0});
        g.fuel_type = "Fuel"; g.fuel_tier = 1; g.fuel_tiers = new double[]{0, 4, 2, 0};
        Production.Kind s = new Production.Kind();
        s.kind = "Test solar"; s.automatic = true; s.daily = true;
        s.produces.put("power", 10.0);
        s.season = new double[]{0.5, 1.25, 1.5, 0.75};
        Production.KINDS.put(g.kind, g);
        Production.KINDS.put(s.kind, s);
        int was = Travel.season;
        try {
            Production pr = new Production();
            pr.build("Test gasifier", 2, "Old");
            pr.build("Test gasifier", 3, "New");
            Base base = new Base(null);
            base.addUnits("Fuel", 1, 1, 48);
            pr.coverFuel(base);
            // the cheapest tier first in order of the fuel's tier: both take Fuel I, so in the list's order; 48 fuel: the old 5 at 4 = 20,
            // the new 14 left at 2 = 14 (of its 20)
            assertEquals(5 + 14, pr.fuelledCap, 1e-9);
            assertEquals(2, g.fuelPer(3), 1e-9);
            assertEquals(4, g.fuelPer(2), 1e-9);
            assertEquals(20, g.makes("power", 3), 1e-9);
            pr.build("Test solar", 3, "Roof");
            Travel.season = 0;
            assertEquals(5, pr.freePower(), 1e-9, "winter: half the sun");
            Travel.season = 2;
            assertEquals(15, pr.freePower(), 1e-9, "summer");
            assertTrue(Production.yields(s, 3).contains("gives 15 power a day"), Production.yields(s, 3));
            assertTrue(Production.yields(g, 2).contains("burning 4 Fuel I+"), Production.yields(g, 2));
        } finally {
            Travel.season = was;
            Production.KINDS.remove("Test gasifier");
            Production.KINDS.remove("Test solar");
        }
    }

    @Test
    void thePowerAndWaterBuildingsAreTheResearchedOnes() {
        // 184 (Marek's 124th: "Reactors (any plant/power generator) needs more versions and tiers" · "Water filtration is quite needed
        // ... T2 and T3 versions make sense"; "make sure "researched" value you provide is researched"): the catalogue's kinds
        Production.Kind wg = Production.KINDS.get("Wood-gas generator"), sun = Production.KINDS.get("Solar array"),
                wind = Production.KINDS.get("Wind turbine"), hydro = Production.KINDS.get("Water power"), well = Production.KINDS.get("Well"),
                cistern = Production.KINDS.get("Cistern"), sand = Production.KINDS.get("Sand filter"), diesel = Production.KINDS.get("Diesel generator");
        assertTrue(wg.fuelled() && diesel.fuelled() && !sun.fuelled() && !wind.fuelled() && !hydro.fuelled());
        assertTrue(wg.fuelPer(2) > wg.fuelPer(3), "the hand-built gasifier burns more than the automated one");
        assertEquals(wg.makes("power", 2), wg.makes("power", 3), 1e-9);
        assertEquals(3, diesel.fuel_tier);
        assertTrue(hydro.makes("power", 3) > 10 * hydro.makes("power", 2), "a river weir's turbine, a brook's wheel");
        int was = Travel.season;
        try {
            Travel.season = 0;
            double sunWinter = sun.makes("power", 3), windWinter = wind.makes("power", 3);
            Travel.season = 2;
            assertTrue(sun.makes("power", 3) > 3 * sunWinter, "the sun three times stronger in summer (PVGIS)");
            assertTrue(windWinter > 2 * wind.makes("power", 3), "the wind twice as strong in winter (ERÚ)");
        } finally {
            Travel.season = was;
        }
        assertEquals(1, well.stores.size());
        assertTrue(well.stores.containsKey("Water|2") && well.tank > 0 && cistern.tank > 0 && cistern.stores.containsKey("Water|2"));
        assertEquals("Water|1", sand.turns_from);
        assertEquals("Water|2", sand.turns_to);
        for (String id : List.of("set-up-a-diesel-generator", "build-a-solar-array", "build-a-water-wheel", "set-up-a-small-hydro-turbine",
                "build-a-wood-gas-generator", "set-up-an-automated-gasifier", "erect-a-wind-turbine", "dig-a-well", "build-a-cistern",
                "build-a-sand-filter", "set-up-a-water-filtration")) {
            Production.Recipe r = recipe(id);
            assertNotNull(r, id);
            assertNotNull(r.builds, id);
            assertFalse(r.atStart(), id + ": built by its research card");
            assertFalse(r.research.isEmpty(), id);
        }
        assertFalse(recipe("erect-a-wind-turbine").name.startsWith("Raise"), "a build stands alone");
        // the 126th: the filtration IV "what could be theoretically possible" (2.7x a membrane's water), the fusion unit built
        Production.Kind wf = Production.KINDS.get("Water filtration");
        assertEquals(400, wf.makes("water", 3), 1e-9);
        assertEquals(1080, wf.makes("water", 4), 1e-9);
        assertTrue(wf.power(4) / wf.makes("water", 4) < wf.power(3) / wf.makes("water", 3), "less power a litre");
        assertTrue(Production.raises(recipe("raise-a-water-filtration-to-iv")));
        assertEquals("Reactor", recipe("build-a-fusion-reactor").builds.kind);
        assertEquals(4, recipe("build-a-fusion-reactor").builds.tier);
        assertFalse(recipe("build-a-fusion-reactor").atStart());
    }

    @Test
    void belowGroundTheAirUnitsMustMoveFiveCubicMetresAnHourAPerson() {
        // 186 (Marek's 126th: "B) underground - look for what mines, shelters etc. need to make air breathable"; 127th: "agreed"):
        // 5.2 m3 an hour a person holds the CO2 at the mines' 0.5 %; the 138th: the shelter's two VA 300 serve 115.4 (*"Expected 50-200"*)
        Production pr = new Production();
        pr.build("Air scrubbers", 3, "Air scrubbers");
        assertEquals(115.4, pr.airCap(), 1e-9);
        List<String> out = new ArrayList<>();
        pr.airDay(115, out);
        assertFalse(pr.badAir(), "115 people: CO2 " + pr.co2);
        assertTrue(out.isEmpty());
        pr.airDay(160, out);
        assertTrue(pr.badAir());
        assertEquals(0.04 + 100 * 0.0237 * 160 / (115.4 * 5.2), pr.co2, 1e-9);
        assertTrue(out.get(0).startsWith("Bad air below ground: 160 people"), out.toString());
        pr.aboveGround = true;   // 185: above ground the air needs nothing
        pr.airDay(160, out);
        assertFalse(pr.badAir());
        pr.aboveGround = false;
        Production none = new Production();
        none.airDay(5, out);
        assertTrue(none.badAir(), "below ground with no air unit at all");
        // the characters in the base: P and I −1 while the base's air is bad, not outside
        Character c = new Character();
        int p = c.attr(Rules.P, false), i = c.attr(Rules.I, false);
        c.baseBadAir = true;
        assertEquals(p - 1, c.attr(Rules.P, false));
        assertEquals(i - 1, c.attr(Rules.I, false));
        assertEquals(p, c.attr(Rules.P, true), "a temporary value: level-up never reads it");
        c.outside = true;
        assertEquals(p, c.attr(Rules.P, false), "outside, the base's air is not his");
    }

    @Test
    void aCisternFillsOnlyItsTankAndTheRainFollowsTheSeason() {
        // 184: a cistern's rain into the store up to its tank (the rest runs off), more in summer [a test kind]
        Production.Kind c = new Production.Kind();
        c.kind = "Test cistern"; c.automatic = true; c.daily = true;
        c.stores.put("Water|2", 100.0);
        c.season = new double[]{1, 1, 2, 1};
        c.tank = 250;
        Production.KINDS.put(c.kind, c);
        int was = Travel.season;
        try {
            Production pr = new Production();
            pr.build("Test cistern", 1, "Cistern");
            Base base = new Base(null);
            List<String> out = new ArrayList<>();
            Travel.season = 2;
            pr.storeDaily(base, out);
            assertEquals(200, base.count("Water", 2, 0), "summer: twice the rain");
            pr.storeDaily(base, out);
            assertEquals(250, base.count("Water", 2, 0), "the tank full: the rest runs off");
            base.takeUnits("Water", 2, 0, 100);
            Travel.season = 0;
            pr.storeDaily(base, out);
            assertEquals(250, base.count("Water", 2, 0), "drawn down, filled again");
            assertTrue(Production.yields(c, 1).contains("its tank 250 l"), Production.yields(c, 1));
            c.tank_tiers = new double[]{250, 1000, 0, 0};
            pr.build("Test cistern", 2, "Brick cistern");
            pr.storeDaily(base, out);
            assertEquals(450, base.count("Water", 2, 0), "two cisterns' rain (100 + 100 in winter), the tanks 1 250 l together");
            assertTrue(Production.yields(c, 2).contains("its tank 1 000 l") || Production.yields(c, 2).contains("its tank 1000 l"), Production.yields(c, 2));
        } finally {
            Travel.season = was;
            Production.KINDS.remove("Test cistern");
        }
    }
}
