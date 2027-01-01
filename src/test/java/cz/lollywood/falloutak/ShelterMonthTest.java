package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The 281st (Marek: *"We may do a list of expected actions (maybe ordered list - what they do each day in a month) that players are to do in shelter and must be
 * possible."*): the shelter's first month out of the stores it really has on day D, nobody's haul counted and every locked door shut until the step that opens it
 * (Lore `12-PROLOGUE` §7). A step that cannot be taken fails here, not at the table.
 */
class ShelterMonthTest {
    Production pr;
    Base base;
    ProductionTest.Crew crew;
    double at, worked;

    /** People on an eight-hour shift, as every group works. */
    static class Shift extends ProductionTest.Crew {
        Shift(Production.Worker... ws) { super(ws); }

        @Override public double hours(String id) { return 8; }
    }

    /** Day D: the rooms, the doors locked, the stores; thirty ordinary workers out of sixty people, eight hours a day. */
    @BeforeEach
    void dayD() {
        pr = new Production();
        pr.prologue = true;
        pr.shelter();
        pr.lockDoors(true);
        pr.rubble = Production.DIG.way;
        base = new Base(null);
        assertTrue(pr.stockShelter(base, true) > 0);
        base.addUnits("Water", 3, 1, 5000);   // the filtration's
        List<Production.Worker> w = new ArrayList<>();
        for (int i = 0; i < 30; i++) w.add(ProductionTest.worker("W" + i, List.of("Crafting", "Crafting", "Engineering", "Survival", "Biology").get(i % 5), 45));
        crew = new Shift(w.toArray(new Production.Worker[0]));
        at = worked = 0;
        ShelterAi.reset();
        ShelterAi.st.bolts = true;   // hacked, or the year's end: `ShelterAiTest`
    }

    @AfterEach
    void bolted() { ShelterAi.reset(); }

    /** One step: started where it is done, worked by those who can, to its end; the days it took. */
    private double step(String id, int runs) { return step(id, runs, ""); }

    private double step(String id, int runs, String space) {
        Production.Recipe r = ProductionTest.recipe(id);
        Production.Building b;
        if (r.building.equals("Base")) {
            b = pr.startAt("Base", r, runs, 1, crew, space, "");
            assertNotNull(b, r.name + ": " + pr.refused);
        } else {
            b = pr.buildings.stream().filter(x -> !x.site && pr.recipesFor(x).contains(r)).findFirst().orElse(null);
            assertNotNull(b, r.name + ": no room of the shelter does it");
            b.crew.clear();
            String m = pr.start(b, r, runs, 1, crew);
            assertFalse(m.startsWith("!"), r.name + ": " + m);
        }
        for (Production.Worker w : crew.all()) if (w.skill(r.skill) >= r.min && !b.crew.contains(w.id())) b.crew.add(w.id());
        assertFalse(b.crew.isEmpty(), r.name + ": nobody can");
        double from = at;
        b.job.betterTiers = true;   // the page's switch: a better tier serves where a lower is asked
        List<String> out = new ArrayList<>();
        while (b.job != null && at - from < 24 * 365) { out.addAll(pr.advance(1, at, base, crew, 0)); at += 1; }
        worked += at - from;
        assertNull(b.job, r.name + " stands after a year: " + (b.job == null ? "" : b.job.waiting));
        b.crew.clear();
        return (at - from) / 24;
    }

    private void open(String... rooms) { for (String d : rooms) pr.unlock(pr.space(d), base); }

    private int made(String category, String name, int n) {
        assertTrue(base.assemble(Production.design(category, name), n), n + " x " + name + " of what was made: " + Production.design(category, name).parts.stream()
                .map(p -> p.count * n + " " + p.type + " " + p.tier + " (have " + base.count(p.type, p.tier, 1) + ")").toList());
        return n;
    }

    /** Week by week, nobody's haul in it: what half of sixty people get done, one job after another, while the rest keep the place going. */
    @Test
    void theFirstMonthIsPossibleOutOfTheSheltersOwnStores() {
        // week 1, before anybody has opened a single door: a place to sit together, food hot, the first arms
        step("furnish-a-common-room", 1, "common");
        step("split-firewood", 1);
        step("shape-stocks-and-staves", 34);
        step("recast-scrap", 20);
        step("forge-weapon-parts", 24);
        made("Spears", "Metal spear", 12);
        made("Bows", "Recurve bow", 6);
        made("Arrows", "Metal-headed arrows", 10);
        double arms = worked / 24;
        // armour for twelve out of the spare bedding and the racks
        step("sew-soft-armour-parts", 72);
        step("hammer-plates", 56);
        for (String slot : List.of("Chest", "Legs")) assertTrue(base.assemble(Production.piece("Raider Armor", slot), 12), slot);
        // the digging needs no door either
        double rock = pr.freeFloor();
        step("dig-a-room", 2);
        assertEquals(rock + 20, pr.freeFloor(), 1e-9);
        // week 2, the store room and the spare parts (the communication account)
        open("storeroom", "parts");
        step("fit-out-a-classroom", 1, "storeroom");
        made("Bows", "Crossbow", 4);
        made("Arrows", "Crossbow bolts", 4);
        // week 3, the laboratory, the grow room, the security room (the leadership account)
        open("lab", "grow", "guard");
        step("build-a-laboratory", 1, "lab");
        step("build-a-grow-room", 1, "grow");
        double month = worked / 24;
        // the way out, whenever they want it
        step("clear-the-way-in", 6);
        assertEquals(0, pr.rubble, 1e-9);
        assertTrue(arms <= 4, "the first arms: day " + arms);
        assertTrue(month <= 30, "thirty people's month: day " + month);
    }

    /** A better tier serves by as much of the thing, never unit for unit: 60 units of rags are 2 kg, and so are 10 of woven cloth (A9's finer units). */
    @Test
    void aBetterTierStandsInByItsWeight() {
        base.pools.clear();
        base.addUnits("Textile", 2, 1, 9);
        Production.Building ws = pr.buildings.stream().filter(x -> x.kind.equals("Workshop")).findFirst().orElseThrow();
        assertFalse(pr.start(ws, ProductionTest.recipe("sew-soft-armour-parts"), 1, 1, crew).startsWith("!"));
        ws.job.betterTiers = true;
        pr.advance(1, 0, base, crew, 0);
        assertTrue(ws.job.waiting.contains("Textile"), ws.job.waiting);
        base.addUnits("Textile", 2, 1, 2);
        pr.advance(1, 1, base, crew, 0);
        assertEquals(1, base.count("Textile", 2, 0), "ten of the eleven");
    }

    /** TODO 295, the 282nd (*"what can be build teoretically with the hauls?"*): the electronics shop's and the hardware store's hauls in an average man's hands give the base's AI its
     *  server room and a fitted workshop, behind the shut door; the two cards out of the laboratory the shelter can build. */
    @Test
    void twoHaulsGiveTheAiItsRoomInsideTheShutShelter() {
        for (String h : List.of("electronics", "hardware")) for (Hauls.Item i : Hauls.HAULS.get(h).brings(HaulsTest.AVERAGE)) base.addUnits(i.type(), i.tier(), i.rarity(), i.count(), i.names());
        BaseAi.reset();
        open("storeroom", "parts");
        Production.Recipe cast = ProductionTest.recipe("recast-scrap");
        step("recast-scrap", (int) Math.ceil((30.0 - base.count("Metal", 2, 1)) / cast.makes.get(0).count));
        for (String c : List.of("rebuilt-computers", "control-systems")) {
            assertEquals(2, Research.CARDS.get(c).lab, c);
            pr.known.addAll(Research.CARDS.get(c).recipes);
        }
        crew.list.add(ProductionTest.worker("Radim", "Engineering", 50));   // one of the players
        step("set-up-a-server-room", 1, "storeroom");
        for (int k = 0; k < 2; k++) pr.advance(24, at += 24, base, crew, 0);   // its first charge
        assertTrue(BaseAi.compute(pr) >= 4, "the reactor feeds it: " + BaseAi.compute(pr));
        BaseAi.st.version = 1;
        crew.list.add(ProductionTest.worker("Ada", "Computer Science", 75));
        step("write-the-control-programs", 1);
        assertEquals(2, BaseAi.st.version);
        Production.Building ws = pr.buildings.stream().filter(b -> b.kind.equals("Workshop")).findFirst().orElseThrow();
        assertFalse(BaseAi.fit(base, ws, 50).startsWith("!"));
        assertFalse(BaseAi.give(pr, new BaseAi.Task("place", ws.id)).startsWith("!"));
        BaseAi.tend(pr, crew);
        assertTrue(ws.crew.contains(BaseAi.ID + ws.id));
        BaseAi.reset();
    }

    /** "no matter what is left": an empty store, one man, no tool, no timber. */
    @Test
    void oneManWithNothingDigsOut() {
        base.pools.clear();
        crew = new Shift(ProductionTest.worker("Last", "Survival", 20));
        double d = step("clear-the-way-in", 6);
        assertEquals(0, pr.rubble, 1e-9);
        assertTrue(d < 110, d + " days for the way out");
        d = step("dig-a-room", 1);
        assertTrue(d < 151, d + " days for ten square metres");
    }
}
