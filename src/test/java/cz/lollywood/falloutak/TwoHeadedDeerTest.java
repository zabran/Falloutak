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
        assertEquals("Raw meat", deer.meat());
        Production.Named v = Production.TYPES.get("Food").items.stream().filter(n -> n.name.equals("Two-headed venison")).findFirst().orElseThrow();
        assertEquals(1, v.tier);
        assertEquals(2, v.rarity, "a delicacy: a lot better to trade, its own row");
        assertTrue(Talks.value(v.tier, v.rarity) > Talks.value(1, 1));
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
        assertEquals(Items.storeId("Food", 1, 1, "Raw meat"), Loot.meatId(new Loot.Body(d, new Random(1))));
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
}
