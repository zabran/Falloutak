package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.Material;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 77, the Pirates' giant bees (RULED 12-02: *"the giant bees will be created by Pirates to resolve this issue"*; *"They may be needed
 * for plants and easy to tame."*): wild colonies on the world map, defending only their hive; a flying figure with a mild sting that
 * soon flees; EASY TO TAME by the strength rule itself (RULED 12-02 (4)): far below the giant hornet. Their hive, honey, wax and the fields'
 * pollination: `OPEN.md` 61.
 */
class BeesTest extends MockGame {

    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); }

    private static Battle.Target of(String key) { return Arena.target(Arena.FOES.get(key), key, new Random(1)); }

    @Test
    void aHoneybeeScaledUpFlyingWithAMildSting() {
        Arena.Foe f = Arena.FOES.get("bees");
        assertNotNull(f);
        assertEquals(0.100 * Math.pow(500.0 / 12, 3) / 1000, f.massKg(), 0.05, "100 mg at ~12 mm, by its length cubed to 0.5 m");
        assertEquals(Rules.bodyHp(f.massKg(), f.a(), Rules.BODY_TEMPLATE_HP), f.hp());
        assertTrue(f.drone().flying() && f.venom() && !f.machine());
        assertEquals(0, f.swarm(), 1e-9, "a figure, not a cloud");
        assertTrue(f.runAway() >= 50, "it soon flees");
    }

    @Test
    void easyToTameByTheStrengthRuleItself() {
        Battle.Target bee = of("bees"), hornet = of("hornets"), dog = of("dogs");
        int bees = Rules.tameNeed(bee.xp), hornets = Rules.tameNeed(hornet.xp), dogs = Rules.tameNeed(dog.xp);
        assertTrue(bee.xp < hornet.xp && bee.xp < dog.xp, bee.xp + " / " + hornet.xp + " / " + dog.xp);
        assertTrue(bees < dogs && bees < hornets, "Biology " + bees + " against a feral dog's " + dogs + " and a giant hornet's " + hornets);
        assertTrue(bees <= 40, "easy: " + bees);
    }

    @Test
    void wildColoniesOnTheWorldMapNoneInTheWinter() {
        WorldMap.Kind k = Travel.map.kinds.get("creature:bees");
        assertNotNull(k);
        assertEquals(0, k.season()[0], 1e-9, "they winter in the hive");
        assertTrue(k.hostile() <= 0.1 + 1e-9, "they defend only their hive");
        assertEquals("bees", Arena.foe("creature:bees").key());
    }

    @Test
    void itFliesInAndStingsAsTheHornetDoes() {
        PlayerMock a = player();
        Character c = plugin.character(a);
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("creature:bees"), "fight", 1), true));
        Travel.sceneTerrain = "field";
        assertFalse(Travel.battleMap(plugin, a, Arena.Mode.AMBUSH).startsWith("!"));
        Location here = a.getLocation();
        for (int x = -3; x <= 3; x++) for (int z = -20; z <= 20; z++) for (int y = 0; y <= 5; y++)
            world.getBlockAt(here.getBlockX() + x, here.getBlockY() + y, here.getBlockZ() + z).setType(Material.AIR);
        UUID u = plugin.battle.state(a).fight.targets.keySet().iterator().next();
        server.getEntity(u).teleport(a.getLocation().clone().add(0, Drones.HOVER, 6));
        int hp = c.hp;
        plugin.battle.d100 = () -> 30;
        said(a);
        plugin.battle.endTurnFor(a);
        Battle.Fight f = plugin.battle.state(a).fight;
        for (int i = 0; i < 200 && f.enemyPhase && !f.over; i++) server.getScheduler().performTicks(20);
        String heard = said(a);
        assertTrue(heard.contains("Giant bee attacks you (sting"), heard);
        assertTrue(c.hp < hp, heard);
        plugin.battle.stop(a);
    }
}
