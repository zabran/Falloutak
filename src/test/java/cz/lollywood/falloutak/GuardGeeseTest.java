package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 77, the Pirates' escapees: the guard geese (RULED 12-04 (1): *"they can be bred for eggs, meat, fat, steel beaks ... The only
 * issue is to have enough of them to guard the base."*; 12-04 (2): the rows as proposed, *"all seems fine"*).
 */
class GuardGeeseTest extends MockGame {

    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); }

    @Test
    void wildFlocksFierceAtTheirNestsInSpring() {
        Arena.Foe f = Arena.FOES.get("guardgeese");
        assertTrue(f.pierceLight(), "the steel beak");
        assertTrue(f.watchful(), "a farm's alarm: never ambushed");
        assertFalse(Arena.FOES.get("lockraccoon").pierceLight());
        WorldMap.Kind k = Travel.map.kinds.get(Geese.KIND);
        assertNotNull(k, "the sim's row reaches the export");
        assertEquals(0.8, Travel.map.hostile(k, 1), 1e-9, "spring: at the nests");
        assertEquals(0.05, Travel.map.hostile(k, 0), 1e-9, "winter");
        assertEquals(0.05, k.hostile(), 1e-9, "its row's own share");
        WorldMap.Kind frog = Travel.map.kinds.get(Dream.KIND);
        assertEquals(frog.hostile(), Travel.map.hostile(frog, 1), 1e-9, "a kind without a share by season keeps its one");
    }

    @Test
    void itsBeakHalvesALightOutfitsDt() {
        Battle.Target goose = Arena.target(Arena.FOES.get("guardgeese"), "goose", new Random(3));
        Battle.Target fox = Arena.target(Arena.FOES.get("copperfox"), "fox", new Random(3));
        Character c = plugin.character(player());
        assertEquals(0, c.armourClass());
        assertEquals(2, Raiders.beakDt(goose, c, 4, "Normal"), "a light outfit: half");
        assertEquals(2, Raiders.beakDt(goose, c, 5, "Normal"), "rounded down");
        assertEquals(4, Raiders.beakDt(fox, c, 4, "Normal"), "a fox's teeth: the whole DT");
        assertEquals(4, Raiders.beakDt(goose, c, 4, "Fire"), "only its blow");
        for (String s : List.of("Head", "Chest", "Legs")) c.armour.put(s, new Character.Worn("Metal Armor", s, 100));
        assertEquals(2, c.armourClass(), "metal armour: heavy");
        assertEquals(4, Raiders.beakDt(goose, c, 4, "Normal"), "it does not get through heavier armour");
    }

    @Test
    void oneGooseAMeetingIntoTheBasesPens() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        int k = Rules.skillIndex("Survival");
        while (Math.round(c.skill("Survival")) >= Geese.CATCH_NEED) c.points[k]--;
        Travel.Met m = new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get(Geese.KIND), "sight", 6), true);
        Travel.scene.add(m);
        String r = Geese.katch(plugin, p, m);
        assertTrue(r.contains("< " + Geese.CATCH_NEED), r);
        assertEquals(0, Items.carried(p).getOrDefault(Geese.GOOSE, 0));
        assertFalse(Travel.scene.contains(m), "the flock took off");
        while (Math.round(c.skill("Survival")) < Geese.CATCH_NEED) c.points[k]++;
        Travel.scene.add(m);
        r = Geese.katch(plugin, p, m);
        assertEquals(1, Items.carried(p).get(Geese.GOOSE), r);
        assertFalse(Travel.scene.contains(m), "one a meeting");
        assertEquals("Guard goose (alive)", Items.title(Geese.GOOSE));
        assertEquals(6, Items.kg(Geese.GOOSE), 1e-9);
        assertEquals(1, Geese.actions(plugin, p).size(), "its button in the Actions menu");
        Items.give(p, Geese.GOOSE, 1);
        int before = Geese.atBase(plugin.base);
        r = Geese.pen(plugin, p);
        assertEquals(before + 2, Geese.atBase(plugin.base), r);
        assertTrue(r.contains("2 guard geese in the base's pens"), r);
        assertEquals(0, Items.carried(p).getOrDefault(Geese.GOOSE, 0));
        assertTrue(Geese.actions(plugin, p).isEmpty());
    }

    @Test
    void aFlockOfTenKeepsTheFoxesAndRaccoonsOff() {
        Base base = new Base(null);
        assertEquals(0, Geese.guard(base), 1e-9);
        base.addUnits("Livestock", Geese.TIER, Geese.RARITY, 5, List.of(Geese.NAME));
        assertEquals(0.5, Geese.guard(base), 1e-9, "five keep off half");
        Production pr = new Production();
        pr.build("Ice house", 2, "Ice house");
        base.addUnits("Food", 1, 1, 6);
        ProductionTest.Crew crew = new ProductionTest.Crew();
        int season = Travel.season;
        Travel.season = 2;   // A10: summer, the geese graze (their winter share would come off the same store)
        try { pr.advance(2, 0, base, crew, 0); } finally { Travel.season = season; }
        WorldMap.Place h = Crews.home();
        Travel.map.lairs.add(new WorldMap.Src("creature:lockraccoon", "lockraccoon", "", "creature", h.i(), h.j(), 0, 4, 2, 2, true, true));
        Travel.map.lairs.add(new WorldMap.Src("creature:copperfox", "copperfox", "", "creature", h.i(), h.j(), 0, 2, 2, 2, true, true));
        assertEquals(2.0, PowerLines.food().share(), 1e-9, "4 raccoons: 2 portions a night");
        assertEquals(0.2, PowerLines.today().share(), 1e-9, "2 foxes: 20 % of the power");
        Works.toggleAboveGround(pr);
        Travel.season = 2;
        List<String> out;
        try { out = pr.advance(24, 2, base, crew, 0); } finally { Travel.season = season; }
        assertEquals(5, base.count("Food", 1, 1), "five geese: one portion of two taken: " + out);
        assertEquals(0.1, pr.chewed, 1e-9, "and half the chewing");
        base.addUnits("Livestock", Geese.TIER, Geese.RARITY, 5, List.of(Geese.NAME));
        assertEquals(1, Geese.guard(base), 1e-9);
        Travel.season = 2;
        try { out = pr.advance(24, 26, base, crew, 0); } finally { Travel.season = season; }
        assertEquals(5, base.count("Food", 1, 1), "a flock of ten: nothing taken " + out);
        assertEquals(0, pr.chewed, 1e-9, "no line chewed");
        base.addUnits("Livestock", Geese.TIER, Geese.RARITY, 10, List.of(Geese.NAME));
        assertEquals(1, Geese.guard(base), 1e-9, "more than ten keep off no more than all");
    }

    @Test
    void theBaseBreedsThemAndTakesEggsMeatAndFatAtR1() {
        Production.Recipe breed = Production.RECIPES.get("breed-the-guard-geese"), eggs = Production.RECIPES.get("collect-goose-eggs"),
                kill = Production.RECIPES.get("slaughter-a-goose");
        assertNotNull(breed);
        assertNotNull(eggs);
        assertNotNull(kill);
        for (Production.Recipe r : List.of(breed, eggs, kill)) {
            Production.Ttr g = r.inputs.stream().filter(i -> i.type.equals("Livestock")).findFirst().orElseThrow();
            assertEquals(List.of(Geese.NAME), g.items, r.name + " takes them BY NAME");
            assertEquals(Geese.RARITY, g.rarity);
            assertTrue(r.inputs.stream().noneMatch(i -> i.sets_rarity), r.name + ": no input sets the outputs' rarity");
        }
        assertTrue(eggs.inputs.get(0).tool, "the layers are kept");
        Production.Ttr young = breed.makes.get(0);
        assertEquals(3, Production.landing(young, young.tier, 1), "the goslings: Livestock IV R3");
        assertEquals(List.of(Geese.NAME), young.items);
        for (Production.Recipe r : List.of(eggs, kill))
            for (Production.Ttr m : r.makes) {
                if (m.type.equals("Hard weapon parts")) continue;   // 0.192.0: the slaughter's steel beak (CreaturePartsDesignsTest)
                assertEquals("Food", m.type);
                assertEquals(1, m.tier);
                assertEquals(1, Production.landing(m, m.tier, 1), r.name + ": Food I R1, never the birds' R3");
            }
        assertEquals(List.of("Eggs"), eggs.makes.get(0).items);
        assertEquals(List.of("Raw meat", "Raw fat"), kill.makes.get(0).items);
    }

    @Test
    void wellFedTheirEggsMeatAndFatAreTierIii() {
        // RULED 12-04 (4): "low rarity is fine, but if they are well fed, they should be T3" (07b §5: a month on clean feed)
        Production.Recipe eggs = Production.RECIPES.get("collect-clean-goose-eggs"), fat = Production.RECIPES.get("fatten-and-slaughter-a-goose");
        assertNotNull(eggs);
        assertNotNull(fat);
        for (Production.Recipe r : List.of(eggs, fat)) {
            Production.Ttr feed = r.inputs.stream().filter(i -> i.type.equals("Food")).findFirst().orElseThrow();
            assertEquals(3, feed.tier, r.name + ": clean feed");
            assertTrue(r.inputs.stream().noneMatch(i -> i.sets_rarity), r.name);
            for (Production.Ttr m : r.makes) {
                if (m.type.equals("Hard weapon parts")) continue;   // 0.192.0: the steel beak
                assertEquals("Food", m.type);
                assertEquals(3, m.tier, r.name + ": Tier III");
                assertEquals(1, Production.landing(m, m.tier, 1), r.name + ": low rarity is fine");
            }
            assertEquals("Base", r.building, "free-ranging: the pens and the kitchen cap their output below Tier III");
        }
        assertEquals(30, fat.days, 1e-9, "a month on clean feed before slaughter");
        assertTrue(eggs.inputs.stream().filter(i -> i.type.equals("Livestock")).findFirst().orElseThrow().tool, "the layers are kept");
        assertEquals(List.of("Clean eggs"), eggs.makes.get(0).items);
        assertEquals(List.of("Clean meat", "Clean fat"), fat.makes.get(0).items);
        assertArrayEquals(new String[]{"Food", "3", "1", "Clean meat"}, Items.ttrOf(Items.storeId("Food", 3, 1, "Clean meat")));
    }
}
