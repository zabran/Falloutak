package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 92 (`04d` §1, RULED 11-28 night: *"hit all parts with the direction-ration"*; Marek 11-30: *"I think we have ruled blasts
 * based on real profile from the side"*): a blast or a cone on a figure with armour by part strikes every part at once by its
 * share seen from the burst, through its own armour, exactly as on a player; a creature by its areas; one value everywhere as before.
 */
class BlastFigureTest extends MockGame {

    private static final double RAW = 30;

    /** A man's figure whose parts carry this character's own armour (Normal). */
    private static Battle.Target asFigure(Character c) {
        Battle.Target t = Arena.target(Arena.FOES.get("raider"), "raider", new Random(1));
        t.humanoid = true;
        t.stance = 0;
        int n = Rules.Part.values().length;
        t.partDt = new int[n];
        t.partDr = new double[n];
        for (Rules.Part q : Rules.Part.values()) {
            t.partDt[q.ordinal()] = c.dtAt(q, "Normal");
            t.partDr[q.ordinal()] = Math.max(0, Math.min(1, c.drAt(q, "Normal")));
        }
        return t;
    }

    private static Character wearing(String set, String... slots) {
        Character c = DiseasesTest.human();
        for (String s : slots) c.armour.put(s, new Character.Worn(set, s, 100));
        return c;
    }

    /** The body at the origin facing south (yaw 0), the burst 2 blocks away at the bearing {@code deg}. */
    private Location around(PlayerMock body, int deg) {
        body.teleport(new Location(world, 0.5, 64, 0.5, 0f, 0f));
        double r = Math.toRadians(deg);
        // Rules.bearing: ahead (yaw 0) = +z, his right = -x
        return new Location(world, 0.5 - 2 * Math.sin(r), 64, 0.5 + 2 * Math.cos(r));
    }

    @Test
    void aFiguresBlastIsAPlayersWithTheSameArmourFromEverySide() {
        PlayerMock body = player();
        int differ = 0, last = -1;
        for (String[] kit : List.of(new String[]{"Forged helmet", "Head"}, new String[]{"Combat Armor", "Chest"},
                new String[]{"Combat Armor", "Head", "Chest", "Legs"})) {
            for (int deg = -180; deg < 180; deg += 45) {
                Location from = around(body, deg);
                double phi = Rules.bearing(0f, 0.5, 0.5, from.getX(), from.getZ());
                assertEquals(0, Math.sin(Math.toRadians(phi - deg)), 1e-6, "the burst where it is meant to be");
                assertTrue(Math.cos(Math.toRadians(phi - deg)) > 0.99, "the burst where it is meant to be: " + phi);
                Character c = wearing(kit[0], Arrays.copyOfRange(kit, 1, kit.length));
                Battle.Target t = asFigure(c);
                int fig = Battle.spread(t, body, from, RAW, 1, false);
                assertEquals(wearing(kit[0], Arrays.copyOfRange(kit, 1, kit.length)).blastHit(phi, RAW).dmg(), fig,
                        kit[0] + " " + kit[1] + " from " + deg);
                if (last >= 0 && fig != last) differ++;
                last = fig;
            }
        }
        assertTrue(differ > 0, "the side it comes from matters (the test is not empty)");
    }

    /** A man's figure, bare but by part, his head under {@code headDt}. */
    private static Battle.Target bare(int headDt) {
        Battle.Target t = Arena.target(Arena.FOES.get("raider"), "raider", new Random(1));
        t.humanoid = true;
        t.stance = 0;
        t.partDt = new int[Rules.Part.values().length];
        t.partDr = new double[Rules.Part.values().length];
        t.partDt[Rules.Part.HEAD.ordinal()] = headDt;
        return t;
    }

    @Test
    void aHelmetAloneStopsMoreOfItFromTheSideThanFromTheFront() {
        PlayerMock body = player();
        Battle.Target t = bare(100);   // a helmet that stops it all
        assertEquals((int) Math.round(RAW * (1 - Rules.strikeShares(0, false, false).get(Rules.Part.HEAD))),
                Battle.spread(t, body, around(body, 0), RAW, 1, false), "all but his head's share from the front");
        int front = Battle.spread(t, body, around(body, 0), RAW, 1, false);
        int side = Battle.spread(t, body, around(body, 90), RAW, 1, false);
        assertTrue(side < front, "his head is 14 % of him from the side, 7 % from the front: " + side + " / " + front);
        int mean = Combat.damage(RAW, 1, 0, 0, t.dt, t.dr, false);
        assertTrue(front != mean || side != mean, "no longer the parts' mean: " + mean);
    }

    @Test
    void aCrouchedFigureTakesLessOfIt() {
        PlayerMock body = player();
        Battle.Target t = bare(0);
        int standing = Battle.spread(t, body, around(body, 0), RAW, 1, false);
        assertEquals((int) Math.round(RAW), standing, "bare and standing: the whole blast");
        t.stance = 1;
        int crouched = Battle.spread(t, body, around(body, 0), RAW, 1, false);
        assertEquals((int) Math.round(RAW * Rules.exposure(1, 0)), crouched, "the squat shows less of him");
        assertTrue(crouched < standing);
    }

    @Test
    void aCreatureByItsAreasAndOneValueAsBefore() {
        Battle.Target boar = Arena.target(Arena.FOES.get("boar"), "boar", new Random(1));
        double want = 0;   // its body 55 %, its head 15 %, each leg 7.5 % (Battle.CREATURE_SHARES), each through its own hide
        Map<Rules.Part, Double> sh = Map.of(Rules.Part.TORSO, 0.55, Rules.Part.HEAD, 0.15, Rules.Part.LEFT_ARM, 0.075,
                Rules.Part.RIGHT_ARM, 0.075, Rules.Part.LEFT_LEG, 0.075, Rules.Part.RIGHT_LEG, 0.075);
        for (Map.Entry<Rules.Part, Double> e : sh.entrySet())
            want += e.getValue() * Math.max(0, RAW - boar.dtAt(e.getKey())) * (1 - boar.drAt(e.getKey()));
        assertEquals((int) Math.round(want), Battle.spread(boar, null, null, RAW, 1, false));
        Battle.Target wolf = Arena.target(Arena.FOES.get("wolves"), "wolf", new Random(1));
        assertNull(wolf.partDt);
        for (double raw : new double[]{3, 12, RAW})
            assertEquals(Combat.damage(raw, 2, 0, 0, wolf.dt, wolf.dr, true), Battle.spread(wolf, null, null, raw, 2, true), "one value: as before");
    }

    @Test
    void aGrenadesBurstReadsHisPartsFromWhereItGoesOff() {   // the blast itself, end to end
        Arena.use = world;
        Travel.use(WorldMapTest.fixture());
        Travel.here("Roadside");
        try {
            PlayerMock p = player();
            plugin.character(p).hp = 1000;
            Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("raiders:pond"), "fight", 1), true));
            Travel.sceneTerrain = "road";
            String r = Travel.battleMap(plugin, p, Arena.Mode.AMBUSH);
            assertTrue(r.startsWith("AMBUSH"), r);
            Battle.State s = plugin.battle.state(p);
            UUID u = s.targets.keySet().iterator().next();
            Battle.Target t = s.targets.get(u);
            org.bukkit.entity.LivingEntity le = (org.bukkit.entity.LivingEntity) server.getEntity(u);
            Location here = p.getLocation().clone().add(0, 0, 6);
            here.setYaw(0f);
            here.setPitch(0f);
            for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) for (int y = 0; y <= 3; y++)
                world.getBlockAt(here.getBlockX() + x, here.getBlockY() + y, here.getBlockZ() + z).setType(Material.AIR);
            int n = Rules.Part.values().length;
            t.partDt = new int[n];
            t.partDr = new double[n];
            t.partDt[Rules.Part.HEAD.ordinal()] = 20;   // a helmet that stops it all, the rest bare
            t.partDr[Rules.Part.HEAD.ordinal()] = 0.5;
            t.humanoid = true;
            t.stance = 0;
            int[] took = new int[2];
            int[] deg = {0, 90};
            for (int k = 0; k < 2; k++) {
                t.hp = 100_000;
                le.teleport(here);
                double rr = Math.toRadians(deg[k]);
                Location boom = new Location(world, here.getX() - 2 * Math.sin(rr), here.getY(), here.getZ() + 2 * Math.cos(rr));
                int want = Battle.spread(t, le, boom.clone().add(0, 0.5, 0), 24, 1, false);
                plugin.battle.explode(p, s, plugin.character(p), boom, null, 0, new StringBuilder(), 24, 24);
                took[k] = 100_000 - t.hp;
                assertEquals(want, took[k], "the burst at " + deg[k] + " degrees");
            }
            assertTrue(took[1] < took[0], "his helmet guards more of him from the side: " + took[1] + " / " + took[0]);
            plugin.battle.stop(p);
        } finally {
            Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear();
        }
    }
}
