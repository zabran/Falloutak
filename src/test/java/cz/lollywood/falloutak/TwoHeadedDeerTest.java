package cz.lollywood.falloutak;

import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 77, the Pirates' escapees (round 7: *"accepted"*; `09d` §1): the two-headed deer, never ambushed (one head always looks back: a
 * hunt or an ambush with it starts with their turn, it bolts first), its meat a delicacy (the venison its own row, Food I R2).
 */
class TwoHeadedDeerTest extends MockGame {

    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); }

    @Test
    void aDeerWithASecondHead() {
        Arena.Foe f = Arena.FOES.get("deer2"), deer = Arena.FOES.get("deer");
        assertTrue(f.watchful() && !deer.watchful());
        assertEquals(deer.massKg() + 5, f.massKg(), 1e-9, "its second head and neck");
        assertTrue(f.a()[Rules.P] > deer.a()[Rules.P], "two heads see more");
        assertEquals("Two-headed venison", f.meat());
        assertEquals("Clean meat", deer.meat(), "87th: the wild deer's meat is clean");
        Production.Named v = Production.TYPES.get("Food").items.stream().filter(n -> n.name.equals("Two-headed venison")).findFirst().orElseThrow();
        assertEquals(1, v.tier);
        assertEquals(2, v.rarity, "a delicacy: a lot better to trade, its own row");
        assertTrue(Talks.value("Food", v.tier, v.rarity) > Talks.value("Food", 1, 1));
    }

    @Test
    void neverAmbushed() {
        WorldMap.Kind k2 = Travel.map.kinds.get("creature:deer2"), k = Travel.map.kinds.get("creature:deer");
        assertNotNull(k2, "the sim's row reaches the export");
        assertTrue(Arena.watchful(Arena.Mode.HUNT, List.of(new Arena.Group(k2, 3, true))));
        assertTrue(Arena.watchful(Arena.Mode.AMBUSH, List.of(new Arena.Group(k, 8, true), new Arena.Group(k2, 3, true))), "one in the scene is enough");
        assertFalse(Arena.watchful(Arena.Mode.HUNT, List.of(new Arena.Group(k, 8, true))));
        assertFalse(Arena.watchful(Arena.Mode.AMBUSHED, List.of(new Arena.Group(k2, 3, true))), "only the side that thought it went first");
    }

    @Test
    void theHuntStartsWithItsTurn() {
        for (String kind : List.of("creature:deer2", "creature:deer")) {
            PlayerMock a = player();
            Travel.scene.clear();
            Travel.Met m = new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get(kind), "sight", 3), true);
            m.hunt = true;
            Travel.scene.add(m);
            Travel.sceneTerrain = "forest";
            String r = Travel.battleMap(plugin, a, Arena.Mode.HUNT);
            assertFalse(r.startsWith("!"), r);
            assertEquals(kind.equals("creature:deer2"), plugin.battle.state(a).fight.enemiesFirst, kind);
            plugin.battle.stop(a);
        }
    }

    @Test
    void itsMeatIsTheVenison() {
        PlayerMock p = player();
        plugin.character(p).points[Rules.skillIndex("Survival")] += 100;
        Battle.Target t = Arena.target(Arena.FOES.get("deer2"), "Two-headed deer", new Random(1));
        t.hp = 0;
        t.dead = true;
        Loot.Body x = new Loot.Body(t, new Random(1));
        assertEquals(Items.storeId("Food", 1, 2, "Two-headed venison"), Loot.meatId(x));
        Battle.Target d = Arena.target(Arena.FOES.get("deer"), "Fallow or red deer", new Random(1));
        // 87th (Marek 12-17: *"deers always give T3 food"*; `09d` §1: radiation kills them, so the living ones are clean)
        assertEquals(Items.storeId("Food", 3, 1, "Clean meat"), Loot.meatId(new Loot.Body(d, new Random(1))));
        assertEquals(Items.storeId("Food", 3, 1, "Clean fat"), Loot.fatId(new Loot.Body(d, new Random(1))));
        for (String k : List.of("roe", "mouflon"))
            assertEquals(Items.storeId("Food", 3, 1, "Clean meat"), Loot.meatId(new Loot.Body(Arena.target(Arena.FOES.get(k), k, new Random(1)), new Random(1))), k);
        Battle.Target b = Arena.target(Arena.FOES.get("boar"), "Wild boar", new Random(1));
        assertEquals(Items.storeId("Food", 1, 1, "Raw fat"), Loot.fatId(new Loot.Body(b, new Random(1))), "the boar roots in the soil: wasteland meat");
        String r = Loot.butcher(plugin, p, x, null);
        assertFalse(r.startsWith("!"), r);
        int venison = 0, raw = 0;
        for (ItemStack it : p.getInventory().getContents()) {
            String id = Items.id(it);
            if (id == null) continue;
            if (id.equals(Items.storeId("Food", 1, 2, "Two-headed venison"))) venison += it.getAmount();
            if (id.equals(Items.storeId("Food", 1, 1, "Raw meat"))) raw += it.getAmount();
        }
        assertTrue(venison > 0, r);
        assertEquals(0, raw, "no plain raw meat from it");
    }

    // Marek 12-03: "all food in T1R2 needs to be worth just as much. And it should bring some other advantage."
    @Test
    void theDelicacySharpensTheEyes() {
        Character c = plugin.character(player());
        int p0 = c.attr(Rules.P, false), s0 = c.attr(Rules.S, false);
        String r = Meals.eat(c, 1, 2, Meals.VENISON, new Random(1));
        assertTrue(r.contains("Perception +1 for 2 h"), r);
        assertTrue(r.contains("rads"), "still raw Tier I food: " + r);
        assertEquals(p0 + 1, c.attr(Rules.P, false));
        assertEquals(s0, c.attr(Rules.S, false));
        Meals.eat(c, 2, 1, Meals.MEAT_MEAL, new Random(1));
        assertEquals(p0 + 1, c.attr(Rules.P, false), "its own slot beside the meat meal's");
        assertEquals(s0 + 1, c.attr(Rules.S, false));
        Meals.eat(c, 1, 2, Meals.VENISON, new Random(1));
        assertEquals(p0 + 1, c.attr(Rules.P, false), "a second portion does not stack");
        Hud.pass(c, 121);
        assertEquals(p0, c.attr(Rules.P, false), "gone after 2 hours");
        String plain = Meals.eat(c, 1, 1, "Raw meat", new Random(1));
        assertFalse(plain.contains("Perception"), plain);
    }

    @Test
    void everyFoodIR2IsWorthTheSame() {
        List<String> row = Production.TYPES.get("Food").items.stream().filter(n -> n.tier == 1 && n.rarity == 2).map(n -> n.name).toList();
        assertFalse(row.isEmpty());
        for (String n : row) assertTrue(Meals.BOOSTS.containsKey(n), n + ": a Food I R2 carries a boost, as the venison");
        assertEquals(2 * Talks.value("Food", 1, 1), Talks.value("Food", 1, 2), 1, "the row's worth in trade, whatever its name");
        assertTrue(Talks.MEAT.contains(Meals.VENISON), "a wolf takes it as meat, at its worth");
    }

    @Test
    void itsRarityPassesIntoNoProduct() {
        // a run at rarity 2 whose only R2 input is the venison (every other marked input has no named R2 row): nothing it makes
        // lands above R1 but a step's own rarity (maggots), or the delicacy's worth would leak into a row with no use for it
        int checked = 0;
        for (Production.Recipe r : Production.RECIPES.values()) {
            if (r.inputs.stream().noneMatch(i -> i.sets_rarity && i.type.equals("Food") && i.tier == 1)) continue;
            boolean othersAtR2 = r.inputs.stream().filter(i -> i.sets_rarity && !(i.type.equals("Food") && i.tier == 1))
                    .allMatch(i -> Production.TYPES.get(i.type).items.stream().anyMatch(n -> n.tier == i.tier && n.rarity == 2));
            if (!othersAtR2) continue;
            for (Production.Ttr m : r.makes) {
                int rr = Production.landing(m, m.tier, 2);
                assertTrue(rr == 1 || rr == m.rarity, r.name + " makes " + m.type + " " + m.tier + " R" + rr + " of the venison");
                checked++;
            }
        }
        assertTrue(checked >= 5, "checked " + checked);
        assertTrue(ProductionTest.recipe("render-fat").inputs.stream().noneMatch(i -> i.sets_rarity), "its fat is not the delicacy");
    }

    @Test
    void itsFatIsPlainFat() {
        Production pr = new Production();
        pr.build("Reactor", 4, "Reactor");
        Production.Building k = pr.build("Kitchen", 2, "K");
        Base base = new Base(null);
        base.addUnits("Water", 3, 1, 40);
        base.addUnits("Gear and tools", 2, 1, 2);
        base.addUnits("Food", 1, 2, 2, List.of(Meals.VENISON));
        ProductionTest.Crew crew = new ProductionTest.Crew(ProductionTest.worker("C", "Survival", 40));
        String s = pr.start(k, ProductionTest.recipe("render-fat"), 1, 2, crew);
        assertFalse(s.startsWith("!"), s);
        List<String> out = pr.advance(12, 0, base, crew, 0);
        assertEquals(10, base.count("Fuel", 2, 1), "98: 1 kg of fat in 0.1 kg units: " + out + " " + (k.job == null ? "" : k.job.waiting));
        assertEquals(0, base.count("Fuel", 2, 2), "no R2 fat");
        assertEquals(0, base.count("Food", 1, 2), "the venison went in");
    }
}
