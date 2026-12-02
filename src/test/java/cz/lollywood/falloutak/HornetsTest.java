package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.Material;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 77, the giant hornets (round 6: *"some may get bigger as well (in line with ticks)"*; RULED 12-02: *"These would be big enough to
 * shoot."*): a world-map kind (nests in the wood, towns and ruins, a summer creature) and a flying figure on the battle map that flies in
 * and strikes from above with a venomous sting; a shotgun's spread +20 at it as at any flyer; no link a jammer cuts.
 */
class HornetsTest extends MockGame {

    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); }

    private List<UUID> nest(PlayerMock a, int count) {
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("creature:hornets"), "fight", count), true));
        Travel.sceneTerrain = "field";
        String r = Travel.battleMap(plugin, a, Arena.Mode.AMBUSH);
        assertFalse(r.startsWith("!"), r);
        Location here = a.getLocation();
        for (int x = -3; x <= 3; x++) for (int z = -30; z <= 30; z++) for (int y = 0; y <= 5; y++)
            world.getBlockAt(here.getBlockX() + x, here.getBlockY() + y, here.getBlockZ() + z).setType(Material.AIR);
        return new ArrayList<>(plugin.battle.state(a).fight.targets.keySet());
    }

    private void put(PlayerMock a, UUID u, double dz, double dy) {
        Location at = a.getLocation().clone().add(0, dy, dz);
        at.setDirection(a.getLocation().toVector().subtract(at.toVector()).setY(0));
        server.getEntity(u).teleport(at);
    }

    private void enemies(Battle.Fight f) { for (int i = 0; i < 200 && f.enemyPhase && !f.over; i++) server.getScheduler().performTicks(20); }

    private String turn(PlayerMock a) {
        said(a);
        plugin.battle.endTurnFor(a);
        enemies(plugin.battle.state(a).fight);
        server.getScheduler().performTicks(400);
        return said(a);
    }

    @Test
    void itsStatblockIsAHornetScaledAsTheTickWas() {
        Arena.Foe f = Arena.FOES.get("hornets");
        assertNotNull(f);
        assertEquals(15.6, f.massKg(), 1e-9);
        assertEquals(0.4775 * Math.pow(800.0 / 25, 3) / 1000, f.massKg(), 0.05, "477.5 mg at 25 mm, by its length cubed to 0.8 m");
        assertEquals(Rules.bodyHp(15.6, f.a(), Rules.BODY_TEMPLATE_HP), f.hp());
        assertTrue(f.drone().flying() && !f.machine() && f.venom() && f.fromAbove());
        assertEquals(12, f.drone().move());
        Battle.Target t = Arena.target(f, "Giant hornet", new Random(1));
        assertTrue(t.flying() && t.melee, "a flyer that strikes in melee");
        assertFalse(Jammer.jammable(t), "no link to cut");
        assertTrue(t.xp > 0);
    }

    @Test
    void theWorldMapHasItsNestsAsAKind() {
        WorldMap.Kind k = Travel.map.kinds.get("creature:hornets");
        assertNotNull(k, "the sim's row reaches the export");
        assertEquals("giant hornets", k.name());
        assertEquals(0, k.season()[0], 1e-9, "none in the winter");
        assertEquals(1, k.season()[2], 1e-9, "the summer's");
        assertEquals("hornets", Arena.foe("creature:hornets").key());
    }

    @Test
    void itFliesInAndStingsFromAbove() {
        PlayerMock a = player();
        Character c = plugin.character(a);
        UUID u = nest(a, 1).get(0);
        put(a, u, 8, Drones.HOVER);
        Battle.Target h = plugin.battle.state(a).fight.targets.get(u);
        assertTrue(h.flying());
        int hp = c.hp;
        plugin.battle.d100 = () -> 30;   // a plain hit, no crit: a crit may knock him back, and its next round would fly it on
        Location stood = a.getLocation().clone();
        said(a);
        plugin.battle.endTurnFor(a);
        enemies(plugin.battle.state(a).fight);
        String heard = said(a);
        assertTrue(heard.contains("Giant hornet attacks you (sting"), heard);
        assertTrue(heard.contains("Rolled 30: HIT") && !heard.contains("knocked back"), heard);
        assertTrue(heard.contains("The venom"), "a venomous sting: " + heard);
        assertTrue(c.hp < hp, heard);
        Location l = server.getEntity(u).getLocation();
        assertEquals(stood.getY() + Raiders.STING_HEIGHT, l.getY(), 1e-6, "it came down to his chest");
        assertEquals(1, l.toVector().setY(0).distance(stood.toVector().setY(0)), 1e-6, "a block off where he stood: " + l + " / " + stood);
        plugin.battle.stop(a);
    }

    @Test
    void farOffItOnlyFliesItsBlocks() {
        PlayerMock a = player();
        Character c = plugin.character(a);
        UUID u = nest(a, 1).get(0);
        put(a, u, 28, Drones.HOVER);
        int hp = c.hp;
        String heard = turn(a);
        assertTrue(heard.contains("Giant hornet flies 12 block(s) toward you"), heard);
        assertEquals(hp, c.hp);
        plugin.battle.stop(a);
    }

    @Test
    void aShotgunsSpreadAtItAsAtAnyFlyer() {
        Battle.Target t = Arena.target(Arena.FOES.get("hornets"), "Giant hornet", new Random(1));
        Battle.Weapon shotgun = Battle.GEAR.values().stream().filter(w -> w.ammoKind.startsWith("12 ga")).findFirst().orElseThrow();
        assertEquals(20, Battle.shotgunAtFlyer(t, shotgun));
    }
}
