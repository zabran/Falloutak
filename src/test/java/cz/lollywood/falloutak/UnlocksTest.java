package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * THE UNLOCK SYSTEM (RULED 12-07 (3), OPEN 78-79; `07b` §1, `08` §1). Marek: *"Most of them should come from (a) (the generic version), with
 * some specific items needing (b) (these more specific ones) and (c) (mainly the R2+, but some less unique ones should be researchable as
 * well, only harder)."* · *"(a) is the best. Also, there should be the option to get some item locked again (through event or quest), so
 * yes, it is better to have every one named."* The design cards open their designs when done; every input takes its name; a lock closes
 * a name, a design or a row over every way it was open; units arriving on a one-name row open its name.
 */
class UnlocksTest {
    static Research.Card card(String name) {
        return Research.CARDS.values().stream().filter(c -> c.name.equals(name)).findFirst().orElseThrow(() -> new AssertionError(name));
    }

    static Production.Design design(String name) {
        return Production.DESIGNS.values().stream().filter(d -> d.name.equals(name) && !d.armour()).findFirst().orElseThrow(() -> new AssertionError(name));
    }

    static Base base(Production pr) {
        Base b = new Base(null);
        b.knownMaker = pr::makesNamed;
        b.researched = k -> Research.opensDesign(pr, k);
        return b;
    }

    // ------------------------------------------------------------------ OPEN 78: the design cards
    @Test
    void everyTierThreeFourRarityOneDesignIsOpenedByExactlyOneCardAndTheR3PlusByNone() {
        Map<String, Integer> by = new HashMap<>();
        for (Research.Card c : Research.CARDS.values()) for (String k : c.designs) by.merge(k, 1, Integer::sum);
        int left = 0, r1 = 0;
        for (Production.Design d : Production.DESIGNS.values()) {
            int n = by.getOrDefault(d.key(), 0);
            if (Base.madeAtStart(d.tier, d.rarity)) assertEquals(0, n, d.key() + ": the start's, no card");
            else if (d.rarity == 1) { assertEquals(1, n, d.key()); r1++; }
            else if (d.rarity >= 3 || d.tier == 4) { assertEquals(0, n, d.key() + ": a find or the GM"); left++; }
        }
        assertTrue(r1 > 100, "the control: the Tier III-IV designs at rarity 1 are many (" + r1 + ")");
        assertTrue(left > 30, "the control: most of the R2+ stay finds (" + left + ")");
        assertEquals(0, by.getOrDefault(design("Collector's sword").key(), 0), "a unique R2 stays a find");
        assertEquals(1, by.getOrDefault(design("Survival knife").key(), 0), "a less unique R2 is researchable");
    }

    @Test
    void theGenericCardsCarryMostAndTheSpecificCategoriesTheirOwn() {
        Research.Card ranged = card("Ranged weapons IV"), energy = card("Energy weapons IV");
        assertTrue(ranged.designs.contains(design("2040s rifle").key()), "Tier IV: the 2040s rows (TODO 108)");
        assertTrue(card("Ranged weapons III R2").designs.contains(design("Hunting rifle").key()), "today's factory gun researched at III R2");
        assertFalse(ranged.designs.contains(design("Civilian laser pistol").key()), "a laser is its category's card's");
        assertTrue(energy.designs.contains(design("Civilian laser pistol").key()));
        assertTrue(energy.needs.contains(ranged.id), "the specific card after its group's");
        assertEquals(1600, ranged.points, "P = 100 x 4^2");
        Research.Card r2 = card("Melee weapons III R2");
        assertEquals(1800, r2.points, "the R2: P x 2, harder");
        assertTrue(r2.needs.contains(card("Melee weapons III").id));
        long generic = Research.CARDS.values().stream().filter(c -> c.designs.size() > 1).mapToInt(c -> c.designs.size()).sum();
        long all = Research.CARDS.values().stream().mapToInt(c -> c.designs.size()).sum();
        assertTrue(generic > all * 0.8, "most from the generic cards: " + generic + " of " + all);
    }

    @Test
    void aDesignCardHasItsWayAndItsJobsAndItsPrototypeGivesThePartsBack() {
        Research.Card c = card("Melee weapons III");
        Production.Recipe way = c.target();
        assertNotNull(way, "a design card's way: the test piece");
        assertEquals("Workshop", way.building);
        assertEquals(3, way.tier);
        assertFalse(way.inputs.isEmpty());
        assertEquals(way.inputs.size(), way.makes.size(), "the piece tested goes back into the store as its parts");
        for (String job : List.of("theory", "experiment", "prototype")) assertNotNull(Research.jobFor(c, job), job);
        assertEquals(2 * way.hours, Research.jobFor(c, "prototype").hours, 1e-9, "twice the way's hours");
        assertNull(card("Bellows furnace").way, "the control: a recipe card has no test piece");
    }

    @Test
    void aCardDoneOpensItsDesignsAndOnlyThem() {
        Production pr = new Production();
        Base b = base(pr);
        Production.Design knife = design("Combat knife"), rifle = design("Hunting rifle");
        assertFalse(b.unlocked(knife), "Tier III: closed before the card");
        Research.project(pr, card("Melee weapons III")).status = "done";
        assertTrue(b.unlocked(knife), "opened by the card");
        assertFalse(b.unlocked(rifle), "the control: another group's card not done");
        assertFalse(b.unlocked(design("Survival knife")), "the R2 needs its own card");
        assertTrue(Research.designNames(card("Melee weapons III")).contains("Combat knife"));
    }

    @Test
    void anArmourCardOpensTheSetsPieces() {
        Production pr = new Production();
        Base b = base(pr);
        Data.Armour combat = Data.ARMOUR.get("Combat Armor");
        assertNotNull(combat);
        String slot = combat.pieces().get(0);
        assertFalse(b.unlocked(combat, slot));
        Research.project(pr, card("Armour III")).status = "done";
        assertTrue(b.unlocked(combat, slot));
        assertTrue(b.openNow("Combat Armor"));
    }

    @Test
    void theEurekaCountsTheItemsOfTheTierBelowAndBetterOnly() {
        Production pr = new Production();
        Research.Card c = card("Ranged weapons IV");
        assertEquals("assembled", c.eureka.kind);
        assertEquals(3, c.eureka.tier);
        List<String> out = new java.util.ArrayList<>();
        Research.assembled(pr, design("Inline muzzle-loader"), 5, out);   // Tier II: below
        assertEquals(0, Research.project(pr, c).eurekaCount, "a Tier II rifle is no step toward Tier IV");
        Research.assembled(pr, design("Workshop carbine"), 4, out);       // Tier III: counts
        assertEquals(4, Research.project(pr, c).eurekaCount);
    }

    // ------------------------------------------------------------------ OPEN 79: every input by name, and the locks
    @Test
    void everyInputWithAFittingNameNamesIt() {
        int named = 0, all = 0;
        for (Production.Recipe r : Production.RECIPES.values()) for (Production.Ttr i : r.inputs) { all++; if (!i.items.isEmpty()) named++; }
        assertTrue(named > 290, named + " of " + all + " inputs named (33 before 12-07)");
        for (Production.Recipe r : Production.RECIPES.values()) for (Production.Ttr i : r.inputs)
            if (i.type.equals("Metal") && i.tier == 2 && !r.name.startsWith("Cast b"))   // 12-08 (3): only the alloys' casting names its metals
                assertTrue(i.items.isEmpty(), r.name + ": Metal II stays nameless (any metal of the row serves, the row gated as a whole)");
        assertTrue(ProductionTest.recipe("recast-scrap").makes.get(0).items.isEmpty(), "the recast metal nameless: an R2 recast stays R2 metal (0.192.0)");
        assertEquals(List.of("Powder"), ProductionTest.recipe("reload-ammo").inputs.stream().filter(i -> i.type.equals("Chemicals")).findFirst().orElseThrow().items,
                "the reload's chemical is powder, by name");
        assertEquals(List.of("Trhač pollen", "Aconite"), ProductionTest.recipe("refine-poison").inputs.get(0).items, "a poison, never salt");
    }

    @Test
    void everyStartRecipesNamedInputHasANameTheStartOpens() {
        Production pr = new Production();
        Base b = base(pr);
        b.addUnits("Salvage", 1, 1, 3);   // what the start brings in (the one-name rows open by their units)
        b.addUnits("Salvage", 2, 1, 3);
        for (Production.Recipe r : Production.RECIPES.values()) {
            if (!r.atStart()) continue;
            for (Production.Ttr i : r.inputs) {
                if (i.items.isEmpty() || i.extra) continue;
                boolean open = i.items.stream().anyMatch(b::unlockedName) || i.items.stream().anyMatch(n -> Base.onlyName(i.type, i.tier, i.rarity == 0 ? 1 : i.rarity) != null);
                // a gate by design: salt; the guard geese; 12-08 (8): the catalogue's START_GATED (a find, a tamed animal); 12-16: the
                // factory primers, found in the reloaders' and gun shops' stocks (`09e` §2: a primer found, traded or made), and the
                // precision parts, found in the ruins' machinery or stripped from a found wreck (the catalogue's FOUND_OPEN)
                boolean gated = i.items.contains("Salt") || i.items.contains("Factory primers") || i.items.contains("Precision parts")
                        || i.items.stream().anyMatch(n -> n.equals("Guard geese"))
                        || !r.opensNames();
                assertTrue(open || gated, r.name + ": " + i.items + " none open from the start");
            }
        }
    }

    @Test
    void unitsOnAOneNameRowOpenItsNameAndOnASeveralNameRowNone() {
        Base b = new Base(null);
        b.knownMaker = n -> false;
        assertFalse(b.unlockedName("Planks"));
        b.addUnits("Wood", 2, 1, 2);
        assertTrue(b.unlockedName("Planks"), "Wood II has one name: its units are planks");
        b.addUnits("Metal", 2, 1, 2);
        assertFalse(b.unlockedName("Brass"), "the control: Metal II has three names, a nameless unit is none of them");
        assertFalse(b.unlockedName("Recast metal"));
    }

    @Test
    void aLockClosesANameOverARecipeThatMakesItUntilItIsBroughtIn() {
        Base b = new Base(null);
        assertTrue(b.unlockedName("Lye"), "the control: a start recipe makes lye");
        b.lock("Lye");
        assertFalse(b.unlockedName("Lye"), "locked: over the recipe");
        b.addUnits("Chemicals", 1, 1, 2, List.of("Lye"));
        assertFalse(b.unlockedName("Lye"), "making it does not open a lock");
        b.putThing("Chemicals", 1, 1, "Lye", 1);
        assertTrue(b.unlockedName("Lye"), "brought in: open again");
        assertFalse(b.locked.contains("Lye"));
    }

    @Test
    void aLockedNameStopsTheRecipesNamingItAndOpeningLetsThemRun() {
        Production pr = new Production();
        Production.Building k = pr.build("Kitchen", 2, "K");
        Base b = base(pr);
        Production.Recipe tan = ProductionTest.recipe("tan-hides");
        Production.Building w = pr.build(tan.building, Math.max(1, tan.tier), "W");
        int hides = 2 * tan.inputs.stream().filter(i -> i.type.equals("Textile")).mapToInt(i -> i.count).sum();   // A9: two runs' hides, by the data
        b.addUnits("Textile", 1, 1, hides, List.of("Raw hide"));
        b.addUnits("Chemicals", 1, 1, 2, List.of("Lye"));
        ProductionTest.Crew crew = new ProductionTest.Crew(ProductionTest.worker("C", tan.skill, tan.min + 10));
        b.lock("Lye");
        pr.start(w, tan, 1, 1, crew);
        String miss = pr.takeInputs(w, tan, b, 0);
        assertNotNull(miss);
        assertTrue(miss.contains("Lye (not available"), miss);
        assertEquals(hides, b.count("Textile", 1, 0), "nothing taken");
        b.open("Lye");
        assertNull(pr.takeInputs(w, tan, b, 0), "opened: it runs");
        assertNotNull(k);
    }

    @Test
    void aLockedRowStopsTheNamelessInputsOfIt() {
        Production pr = new Production();
        Base b = base(pr);
        Production.Recipe r = Production.RECIPES.values().stream()
                .filter(x -> x.atStart() && x.builds == null && x.inputs.stream().allMatch(i -> i.rarity <= 1)
                        && x.inputs.stream().anyMatch(i -> i.items.isEmpty() && !i.tool && !i.extra))
                .findFirst().orElseThrow();
        Production.Ttr in = r.inputs.stream().filter(i -> i.items.isEmpty() && !i.tool && !i.extra).findFirst().orElseThrow();
        Production.Building w = pr.build(r.building, Math.max(1, r.tier), "W");
        for (Production.Ttr i : r.inputs) b.addUnits(i.type, i.tier, i.rarity > 0 ? i.rarity : 1, i.count * 3, i.items.isEmpty() ? null : List.of(i.items.get(0)));
        ProductionTest.Crew crew = new ProductionTest.Crew(ProductionTest.worker("C", r.skill, r.min + 10));
        b.lock(Base.rowKey(in.type, in.tier));
        pr.start(w, r, 1, 1, crew);
        String miss = pr.takeInputs(w, r, b, 0);
        assertNotNull(miss, r.name);
        assertTrue(miss.contains(Base.rowKey(in.type, in.tier) + " (locked)"), miss);
        b.open(Base.rowKey(in.type, in.tier));
        assertFalse(b.rowLocked(in.type, in.tier));
        assertNull(pr.takeInputs(w, r, b, 0), "the control: the row open, it runs (" + r.name + ")");
    }

    @Test
    void aLockedDesignIsClosedEvenFromTheStartAndTheGmsClickTogglesIt() {
        Base b = new Base(null);
        Production.Design start = Production.DESIGNS.values().stream().filter(d -> !d.armour() && Base.madeAtStart(d.tier, d.rarity)).findFirst().orElseThrow();
        assertTrue(b.unlocked(start), "the control: the start's");
        assertFalse(b.toggleSet(start.key()), "the GM's click on an open one: locked");
        assertFalse(b.unlocked(start));
        assertTrue(b.toggleSet(start.key()), "clicked again: open");
        assertTrue(b.unlocked(start));
        assertTrue(Base.isRow("Chemicals III"));
        assertFalse(Base.isRow("Lye"));
    }

    @Test
    void theLocksAreSavedAndReadBack() throws Exception {
        java.nio.file.Path dir = java.nio.file.Files.createTempDirectory("base");
        Base b = new Base(dir);
        b.lock("Charcoal");
        b.lock("Chemicals III");
        Base again = new Base(dir);
        assertTrue(again.locked.contains("Charcoal"));
        assertFalse(again.unlockedName("Charcoal"));
        assertTrue(again.rowLocked("Chemicals", 3));
    }

    private static Production.Recipe makerOf(String name) {
        return Production.RECIPES.values().stream().filter(r -> r.makes.stream().anyMatch(m -> m.items.contains(name))).findFirst().orElse(null);
    }

    /** TODO 6 and 12-08 (3): the Tier III-IV gear and power made by research; TODO 71 (RULED 11-30): the muffs III R1, the defibrillator III R2. */
    @Test
    void theTierThreeAndFourGearAndPowerAreMadeByResearch() {
        Map<String, int[]> want = Map.of("Small gas mask", new int[]{3, 1}, "Air bottle", new int[]{3, 1},
                "Electronic muffs", new int[]{3, 1}, "Defibrillator", new int[]{3, 2}, "Car battery", new int[]{3, 1},
                "Fusion microcell", new int[]{4, 1});
        for (Map.Entry<String, int[]> e : want.entrySet()) {
            Production.Recipe r = makerOf(e.getKey());
            assertNotNull(r, e.getKey() + " has a maker");
            assertEquals("research", r.known, e.getKey() + ": by research");
            assertNotNull(card(r.research), e.getKey() + "'s card");
            Production.Ttr m = r.makes.stream().filter(x -> x.items.contains(e.getKey())).findFirst().orElseThrow();
            assertEquals(e.getValue()[0], m.tier, e.getKey());
            assertEquals(e.getValue()[1], m.rarity == 0 ? 1 : m.rarity, e.getKey());
            assertTrue(Production.TYPES.get(m.type).items.stream().anyMatch(n -> n.name.equals(e.getKey()) && n.tier == e.getValue()[0]
                    && n.rarity == e.getValue()[1]), e.getKey() + " lives in the row it is made at");
        }
        assertTrue(Production.TYPES.get("Gear and tools").items.stream().noneMatch(n -> n.tier == 4), "Gear IV: the 2040s tools, found only");
        // a Tier IV card needs no second card for an input another card also makes (the plugin needs every card listed)
        assertFalse(card("Laboratory IV").needs.contains("pasted-plates") && card("Laboratory IV").needs.contains("edison-cell"));
        // the control: the gas filter, Tier II, a start way
        assertEquals("start", makerOf("Gas filter").known);
    }

    /** RULED 12-08 (3) (*"copper, tin and zinc - We will only use the unlock system and after that, they will be replacable with TTR"*). */
    @Test
    void copperTinAndZincOpenBrassAndBronze() {
        for (String n : List.of("Copper", "Tin", "Zinc", "Brass", "Bronze")) {
            Production.Recipe r = makerOf(n);
            assertNotNull(r, n + " has a maker");
            assertEquals("start", r.known, n + ": found in the town's scrap or cast from the start");
            assertTrue(Production.TYPES.get("Metal").items.stream().anyMatch(x -> x.name.equals(n) && x.tier == 2 && x.rarity == 1), n);
        }
        Production.Recipe bronze = makerOf("Bronze"), brass = makerOf("Brass");
        assertTrue(bronze.inputs.stream().anyMatch(i -> i.items.equals(List.of("Copper"))) && bronze.inputs.stream().anyMatch(i -> i.items.equals(List.of("Tin"))));
        assertTrue(brass.inputs.stream().anyMatch(i -> i.items.equals(List.of("Zinc"))));
        // the names gate, the units are the TTR's: the inputs and the output all Metal II
        assertTrue(bronze.inputs.stream().filter(i -> i.type.equals("Metal")).allMatch(i -> i.tier == 2));
        // the control (0.192.0): the recasting stays nameless, so an R2 recast stays R2
        assertTrue(Production.RECIPES.values().stream().filter(r -> r.name.equals("Recast scrap")).findFirst().orElseThrow().makes.get(0).items.isEmpty());
    }
    /** TODO 6, the medicines by research, the first family: `04g` §4c's ladder to its fermentation plant, today's pharmacy on top. */
    @Test
    void theAntibioticsAreMadeByResearchWithoutAFarm() {
        for (String n : List.of("Penicillin", "Oxytetracycline", "Streptomycin", "Amoxicillin", "Doxycycline", "Chloramphenicol", "Ciprofloxacin")) {
            Production.Recipe r = makerOf(n);
            assertNotNull(r, n + " has a maker");
            assertEquals("research", r.known, n);
            Production.Ttr m = r.makes.get(0);
            assertEquals("Medicine", m.type, n);
            assertEquals(3, m.tier, n);
            // the TTR: a run that takes the row's own units gives no more of them (a name opened, no new doses)
            int same = r.inputs.stream().filter(i -> i.type.equals("Medicine") && i.tier == 3).mapToInt(i -> i.count).sum();
            if (same > 0) assertTrue(m.count <= same, n + ": " + m.count + " made from " + same + " of its own row");
        }
        assertEquals(List.of("fermentation-tanks"), card("Semi-synthetic antibiotics").needs, "the fermented drugs first");
        assertTrue(card("Fermentation tanks").needs.isEmpty());
        // the control: the crude penicillin of the ladder's rung 3 stays Medicine II R2
        Production.Ttr crude = makerOf("Crude penicillin").makes.get(0);
        assertEquals(2, crude.tier);
        assertEquals(2, crude.rarity);
    }
    /** TODO 6, the second family: the antisera refined (`04d` §1: the antitoxin, the Radmie's antivenom). */
    @Test
    void theAntiseraAreRefinedByResearch() {
        Production.Recipe tox = makerOf("Antitoxin"), ven = makerOf("Antivenom");
        assertEquals("Purified antisera", tox.research);
        assertEquals("Purified antisera", ven.research);
        assertTrue(tox.inputs.stream().anyMatch(i -> i.items.contains("Crude antiserum")), "refined from the crude serum");
        assertTrue(ven.inputs.stream().anyMatch(i -> i.items.contains("Radmie venom")), "raised against the Radmie's own venom");
        assertTrue(ven.inputs.stream().anyMatch(i -> i.tool && i.items.contains("Goats")), "the immunised goat is kept");
        for (Production.Recipe r : List.of(tox, ven)) {
            assertEquals(3, r.makes.get(0).tier);
            assertEquals(2, r.makes.get(0).rarity, "TODO 7 (A8): the precious pharmacy is R2");
        }
        assertEquals(List.of("antiserum"), card("Purified antisera").needs, "refining follows the crude antiserum");
        // the control: the crude antiserum stays Medicine II R2, its card the old one
        assertEquals("Antiserum", makerOf("Crude antiserum").research);
    }
    /** TODO 6, the third family: the vaccines made again (`04b` §2): the old killed ones first, the cell-culture ones after. */
    @Test
    void theVaccinesAreMadeByResearch() {
        for (String n : List.of("Tetanus vaccine", "Typhoid vaccine", "Cholera vaccine", "Rabies vaccine")) assertEquals("Killed vaccines", makerOf(n).research, n);
        for (String n : List.of("Hepatitis A vaccine", "TBE vaccine")) assertEquals("Cell-culture vaccines", makerOf(n).research, n);
        for (String n : List.of("Tetanus vaccine", "Typhoid vaccine", "Cholera vaccine", "Rabies vaccine", "Hepatitis A vaccine", "TBE vaccine")) {
            Production.Ttr m = makerOf(n).makes.get(0);
            assertEquals("Medicine", m.type);
            assertEquals(3, m.tier, n);
            assertTrue(makerOf(n).inputs.stream().noneMatch(i -> i.type.equals("Medicine")), n + ": no doses of its own row taken (no farm)");
        }
        assertEquals(List.of("killed-vaccines"), card("Cell-culture vaccines").needs);
        assertTrue(card("Killed vaccines").needs.isEmpty());
    }
    /** 12-08 (6): the antivenom raised in other animals (hens through their eggs, the big stock's cow), and the rest of the pharmacy. */
    @Test
    void theRestOfThePharmacyAndTheAntivenomsAnimalsAreMadeByResearch() {
        Production.Recipe goat = Production.RECIPES.get("raise-antivenom"), hens = Production.RECIPES.get("raise-antivenom-in-hens"),
                cow = Production.RECIPES.get("raise-antivenom-in-cattle");
        assertTrue(hens.makes.get(0).count < goat.makes.get(0).count && cow.makes.get(0).count > goat.makes.get(0).count, "hens less, a cow more");
        assertTrue(hens.inputs.stream().anyMatch(i -> i.tool && i.items.contains("Chickens")), "the hens are kept");
        assertTrue(cow.inputs.stream().anyMatch(i -> i.tool && i.items.contains("Cattle")), "the cow is kept");
        for (String n : List.of("Adrenaline", "Vitamin C tablets", "Potassium iodide", "Povidone-iodine", "Blood bag", "Hemostatic gauze",
                "Oxygen cylinder", "Varespladib")) {
            Production.Recipe r = makerOf(n);
            assertNotNull(r, n);
            assertEquals("research", r.known, n);
            Production.Ttr m = r.makes.get(0);
            int same = r.inputs.stream().filter(i -> i.type.equals(m.type) && i.tier == m.tier).mapToInt(i -> i.count).sum();
            if (same > 0) assertTrue(m.count <= same, n + ": no new doses from its own row");
        }
        assertEquals(2, makerOf("Varespladib").makes.get(0).rarity == 0 ? 2 : makerOf("Varespladib").makes.get(0).rarity, "Medicine III R2");
        assertEquals(2, card("Varespladib").rarity);
    }

    /** 12-08 (8): a start recipe that waits for a tamed animal or a find never opens its outputs' names from the start: the salt's units
     *  never stand in for the Trhač's pollen; made, the name opens. */
    @Test
    void aGatedStartRecipeOpensItsNamesOnlyWhenItMakesThem() {
        Production pr = new Production();
        Base b = base(pr);
        assertFalse(Production.RECIPES.get("harvest-a-trha").opensNames());
        assertFalse(b.unlockedName("Trhač pollen"), "no Trhač tamed: the pollen's name is closed");
        assertFalse(b.unlockedName("Radmie venom"));
        assertTrue(b.unlockedName("Raw meat"), "an ordinary start recipe's output is open");
        b.addUnits("Chemicals", 1, 2, 3, List.of("Trhač pollen"));
        assertTrue(b.unlockedName("Trhač pollen"), "made (or butchered): open");
    }

    /** TODO 6, RULED 12-08 (7) (*"either use something reasonable based on real world process, or just think of some generic way which
     *  makes sense"*): today's chems and the Tier IV chems and medicines by research, a family a way; no name left without a maker. */
    @Test
    void everyChemAndMedicineHasAMakerNow() {
        java.util.Set<String> found = java.util.Set.of("Caffeine", "Dream");   // pre-war stock; the dream frog's sweat (an action)
        for (String type : List.of("Chems", "Medicine"))
            for (Production.Named n : Production.TYPES.get(type).items)
                if (!found.contains(n.name)) assertFalse(Production.makersOf(n.name).isEmpty(), n.name + " has no maker");
        for (String n : List.of("Morphine", "Codeine", "Naloxone", "Pseudoephedrine")) assertEquals("Alkaloid extraction", makerOf(n).research, n);
        for (String n : List.of("Aspirin", "Paracetamol", "Ibuprofen", "Metamizole")) assertEquals("Analgesic synthesis", makerOf(n).research, n);
        assertEquals(List.of("Willow bark"), makerOf("Aspirin").inputs.get(0).items, "aspirin from the willow's salicin");
        assertEquals(List.of("Opium"), makerOf("Morphine").inputs.get(0).items, "the poppy's alkaloids");
        assertEquals("Fermentation tanks", makerOf("Tacrolimus").research);
        for (String n : List.of("Stimpak", "Super Stimpak", "Trauma pack", "Blood Pack", "Hypo", "Hydra"))
            assertEquals("Regenerative medicine", makerOf(n).research, n);
        for (String n : List.of("Buffout", "Mentats", "Psycho", "Jet", "Steady", "Cateye")) assertEquals("Military chems", makerOf(n).research, n);
        for (String n : List.of("Hydrotab", "Torpor", "Nightcap", "Furnace", "Coolant", "Numb", "O-Shot")) assertEquals("Survival chems", makerOf(n).research, n);
        for (String n : List.of("Stimpak", "Lysin", "Virex", "Buffout", "RadAway", "Fixer")) {
            Production.Recipe r = makerOf(n);
            assertEquals("Biochem lab", r.building, n);   // 25th: *"chemicals and genes could use a separate building"*
            assertEquals(4, r.tier, n + ": Tier IV in a Biochem lab IV");
            assertTrue(r.inputs.stream().anyMatch(i -> i.type.equals("Chemicals") && i.tier == 4), n + ": the lab-grade reagents");
        }
        assertEquals("Lab-grade reagents", Production.RECIPES.get("refine-lab-grade-reagents").research);
        assertTrue(card("Military chems").needs.contains("lab-grade-reagents"), "the reagents' card first");
        assertTrue(card("Antidotes and blockers").needs.contains("alkaloid-extraction"), "from naloxone");
        assertFalse(card("Pervitin kitchen").needs.contains("alkaloid-extraction"), "the tablets are found; the ephedra way needs no card");
        assertTrue(card("Pre-war vectors").needs.isEmpty(), "the vector is found, never a stimpak");
    }
}
