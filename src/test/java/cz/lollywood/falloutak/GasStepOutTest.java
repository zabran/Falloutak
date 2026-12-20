package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.LivingEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 172 (a) (Marek 12-18, the 111th: *"the reason for riot gas is to make them move. Without gas, at makes no sense to stay there."*): a
 * figure without a mask walks out of a gas cloud on its turn; smoke only hides it, and a machine breathes nothing.
 */
class GasStepOutTest extends MockGame {

    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); }

    @Test
    void whoLeavesACloud() {
        Battle.Target man = Arena.target(Arena.FOES.get("raider"), "Raider", new Random(1));
        Zones.Zone gas = new Zones.Zone();
        gas.gas = "riot gas";
        Zones.Zone smoke = new Zones.Zone();
        smoke.gas = "smoke";
        assertTrue(Raiders.leavesGas(man, gas));
        assertFalse(Raiders.leavesGas(man, smoke), "smoke only hides him");
        assertFalse(Raiders.leavesGas(man, null), "no cloud");
        Battle.Target robot = Arena.target(Arena.FOES.get("security-robot"), "Security robot", new Random(1));
        assertFalse(Raiders.leavesGas(robot, gas), "a machine breathes nothing");
        man.out = true;
        assertFalse(Raiders.leavesGas(man, gas), "out cold, he cannot");
    }

    /** The 112th (*"the tear gas is quite bad, it should have the effect for at least turn after"*): 10 minutes after, as the player's. */
    @Test
    void theRiotGasBurnsAfter() {
        Battle.Target man = Arena.target(Arena.FOES.get("raider"), "Raider", new Random(1));
        int[] none = new int[3], riot = {-3, -20, -2};
        assertArrayEquals(riot, Raiders.gasTerms(none, man, 1, 10), "in the cloud");
        assertArrayEquals(riot, Raiders.gasTerms(none, man, 0, 11), "a round after, out of it");
        assertArrayEquals(riot, Raiders.gasTerms(none, man, 0, 10 + Raiders.RIOT_AFTER_ROUNDS - 1));
        assertArrayEquals(none, Raiders.gasTerms(none, man, 0, 10 + Raiders.RIOT_AFTER_ROUNDS), "10 minutes on: gone");
        Battle.Target other = Arena.target(Arena.FOES.get("raider"), "Raider", new Random(2));
        assertArrayEquals(none, Raiders.gasTerms(none, other, 0, 11), "one who never breathed it");
    }

    /** A draw whose pond band holds a gunman (the test needs one: a clubman's turn is a charge, not a step out). */
    static final long GUNMAN_SEED = 1;

    @Test
    void aRaiderInRiotGasStepsOutOnHisTurn() {
        PlayerMock a = player();
        plugin.rnd.setSeed(GUNMAN_SEED);   // the band's kits from a fixed draw: unseeded, the pond raiders came out all clubs 4 runs in 14
        plugin.battle.rnd.setSeed(GUNMAN_SEED);
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("raiders:pond"), "fight", 1), true));
        Travel.sceneTerrain = "field";
        assertFalse(Travel.battleMap(plugin, a, Arena.Mode.AMBUSH).startsWith("!"));
        Battle.Fight f = plugin.battle.state(a).fight;
        Location here = a.getLocation();
        for (int x = -14; x <= 14; x++)
            for (int z = -14; z <= 24; z++) {
                world.getBlockAt(here.getBlockX() + x, here.getBlockY() - 1, here.getBlockZ() + z).setType(Material.STONE);
                for (int y = 0; y <= 4; y++) world.getBlockAt(here.getBlockX() + x, here.getBlockY() + y, here.getBlockZ() + z).setType(Material.AIR);
            }
        UUID u = null;
        for (var e : f.targets.entrySet()) if (!e.getValue().melee && !e.getValue().dead) { u = e.getKey(); break; }
        assertNotNull(u, "a gunman among them");
        int i = 0;
        for (UUID o : f.targets.keySet())   // the others far off to the side, out of the cloud and out of his way
            if (!o.equals(u)) server.getEntity(o).teleport(here.clone().add(-12 + 3 * i++, 0, 22));
        Location spot = here.clone().add(0, 0, 8);
        server.getEntity(u).teleport(spot);
        Zones.Zone cloud = plugin.zones.ball(spot.clone().add(0, 1, 0), Battle.GAS_RADIUS, "riot gas", 1, Battle.GAS_ROUNDS, "a test's grenade");
        said(a);
        plugin.battle.endTurnFor(a);
        for (int k = 0; k < 200 && f.enemyPhase && !f.over; k++) server.getScheduler().performTicks(20);
        String heard = said(a);
        String name = f.targets.get(u).name;
        assertTrue(heard.contains(name + " steps out of the riot gas"), heard);
        Location eye = ((LivingEntity) server.getEntity(u)).getEyeLocation();
        assertFalse(cloud.contains(eye.getWorld().getName(), eye.getX(), eye.getY(), eye.getZ()), "he stands outside the cloud");
        plugin.battle.stop(a);
    }
}
