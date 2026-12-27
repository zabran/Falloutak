package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.LivingEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;
import java.util.Random;
import java.util.TreeSet;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 77, nature takes the land back (`09d` §1; the forms agreed in the 229th): thorns, nettles and the knotweed on the battle map (the AP,
 * the scratches, the hiding), the overgrown towns, the beavers' dams over the roads and their ponds, the beetles' bare forests and the
 * burning of a nest.
 */
class OvergrowthTest extends MockGame {

    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); Overgrowth.clear(); }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); }

    private int count(Arena.Layout lay, Material m) {
        int n = 0;
        for (int x = lay.x0(); x < lay.x0() + lay.size(); x++) for (int z = lay.z0(); z < lay.z0() + lay.size(); z++) if (world.getBlockAt(x, Arena.Y, z).getType() == m) n++;
        return n;
    }

    @Test
    void everyBattleMapHasItsBushesAndNobodyStandsInOne() {
        for (String t : List.of("field", "road", "forest", "town")) {
            Arena.Layout lay = Arena.build(world, t, 5);
            int before = count(lay, Material.STONE) + count(lay, Material.OAK_LOG) + count(lay, Material.SPRUCE_LOG);
            Overgrowth.grow(world, lay, 5, 6);
            assertTrue(count(lay, Overgrowth.THORN) > 5, t + ": thorns " + count(lay, Overgrowth.THORN));
            assertTrue(count(lay, Overgrowth.NETTLE) > 5, t + ": nettles");
            assertEquals(t.equals("town"), count(lay, Overgrowth.CANE) > 0, t + ": the knotweed in the town only");
            assertEquals(before, count(lay, Material.STONE) + count(lay, Material.OAK_LOG) + count(lay, Material.SPRUCE_LOG), "nothing that stood is gone");
            for (List<Arena.Spot> l : List.of(lay.cover(), lay.open(), lay.far(), lay.ring())) for (Arena.Spot s : l)
                assertFalse(Overgrowth.snag(world.getBlockAt(s.x(), s.y(), s.z())) > 0, t + ": a spot in the thorns");
        }
    }

    @Test
    void theKnotweedThickensByTheYear() {
        assertEquals(0.15, Overgrowth.growth(1.5), 1e-9);
        assertEquals(1, Overgrowth.growth(12), 1e-9);
        assertEquals(1, Overgrowth.growth(40), 1e-9);
        Arena.Layout lay = Arena.build(world, "town", 9);
        Overgrowth.grow(world, lay, 9, 1.5);
        int young = count(lay, Overgrowth.CANE);
        lay = Arena.build(world, "town", 9);
        Overgrowth.grow(world, lay, 9, 12);
        assertTrue(count(lay, Overgrowth.CANE) > 3 * Math.max(1, young), young + " then " + count(lay, Overgrowth.CANE));
        assertEquals(1, Overgrowth.pace("road", 12), 1e-9);
        assertEquals(0.75, Overgrowth.pace("town", 12), 1e-9, "a quarter slower");
        // the streets grown shut: only in and beside a town, more of them later, the same ones until cut
        WorldMap m = Travel.map;
        int[] n = new int[2];
        for (int i = 0; i < m.h; i++) for (int j = 0; j < m.w; j++) {
            boolean early = Overgrowth.choked(m, i, j, 1.5), late = Overgrowth.choked(m, i, j, 12);
            if (early) { n[0]++; assertTrue(late, "it does not shrink"); }
            if (late) n[1]++;
            if (late) {
                boolean town = false;
                for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) if (m.inside(i + a, j + b) && m.terrainAt(i + a, j + b).equals("town")) town = true;
                assertTrue(town);
                Vehicles.cleared.add(i * m.w + j);
                assertFalse(Overgrowth.choked(m, i, j, 12), "cut");
            }
        }
        assertTrue(n[1] > n[0], n[0] + " then " + n[1]);
    }

    @Test
    void aBushCostsAnApTearsBareLegsAndHides() {
        PlayerMock a = player();
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("creature:dogs"), "fight", 1), true));
        Travel.sceneTerrain = "field";
        assertFalse(Travel.battleMap(plugin, a, Arena.Mode.AMBUSH).startsWith("!"));
        Battle.State s = plugin.battle.state(a);
        Character c = plugin.character(a);
        Location here = a.getLocation().toBlockLocation();
        for (int x = -4; x <= 6; x++) for (int z = -4; z <= 12; z++) for (int y = 0; y <= 3; y++) world.getBlockAt(here.getBlockX() + x, here.getBlockY() + y, here.getBlockZ() + z).setType(Material.AIR);
        plugin.battle.anchor(a, s);
        Block bush = world.getBlockAt(here.getBlockX() + 1, here.getBlockY(), here.getBlockZ());
        bush.setType(Overgrowth.THORN);
        Location in = here.clone().add(1.5, 0, 0.5);   // the mock's block hands out its own location
        // his legs bare
        for (Rules.Part leg : List.of(Rules.Part.LEFT_LEG, Rules.Part.RIGHT_LEG)) assertTrue(c.dtAt(leg, "Normal") >= 0);
        int ap = s.ap, hp = c.hp;
        String torn = Overgrowth.tears(c, bush);
        boolean bare = Math.max(c.dtAt(Rules.Part.LEFT_LEG, "Normal"), c.dtAt(Rules.Part.RIGHT_LEG, "Normal")) <= 0;
        assertEquals(bare, !torn.isEmpty(), torn);
        assertEquals(bare ? hp - Overgrowth.SCRATCH : hp, c.hp);
        var step = new org.bukkit.event.player.PlayerMoveEvent(a, a.getLocation(), in.clone());
        plugin.battle.onMove(step);
        assertFalse(step.isCancelled());
        int with = ap - s.ap;
        a.teleport(here.clone().add(0.5, 0, 0.5));
        s.ap = s.apAtAnchor = ap;
        plugin.battle.anchor(a, s);
        bush.setType(Material.AIR);
        plugin.battle.onMove(new org.bukkit.event.player.PlayerMoveEvent(a, a.getLocation(), in.clone()));
        assertEquals(with, ap - s.ap + Overgrowth.SNAG, "an AP more than the open step");
        s.ap = s.apAtAnchor = 1;
        plugin.battle.anchor(a, s);
        bush.setType(Overgrowth.CANE);
        var no = new org.bukkit.event.player.PlayerMoveEvent(a, a.getLocation(), in.clone());
        plugin.battle.onMove(no);
        assertTrue(no.isCancelled(), "no AP to push through");
        assertEquals("", Overgrowth.tears(c, bush), "the canes tear nothing");
        // hidden: a dog that sees him in the open does not see him in the bush from as far
        UUID u = s.targets.keySet().iterator().next();
        Battle.Target dog = s.targets.get(u);
        LivingEntity le = (LivingEntity) server.getEntity(u);
        s.attacked = false; s.loud = false; s.sneaking = false;
        double far = 0;
        for (int d = 3; d <= 12; d++) {
            Location at = here.clone().add(0.5, 0, d + 0.5);
            at.setDirection(new org.bukkit.util.Vector(0, 0, -1));
            le.teleport(at);
            world.getBlockAt(here).setType(Material.AIR);
            boolean open = plugin.battle.perceives(dog, le, a);
            world.getBlockAt(here).setType(Overgrowth.THORN);
            boolean hid = plugin.battle.perceives(dog, le, a);
            assertTrue(open || !hid, "a bush never shows him");
            if (open && !hid) far = d;
        }
        assertTrue(Overgrowth.hides(world.getBlockAt(here)));
        world.getBlockAt(here).setType(Material.AIR);
        plugin.battle.stop(a);
    }

    @Test
    void nobodyDiesOfABrambleAndNettlesSting() {
        Character c = plugin.character(player());
        c.armour.clear();
        Block b = world.getBlockAt(3, 4, 3);
        if (Math.max(c.dtAt(Rules.Part.LEFT_LEG, "Normal"), c.dtAt(Rules.Part.RIGHT_LEG, "Normal")) > 0) return;   // a hide of his own
        b.setType(Overgrowth.THORN);
        c.hp = 2;
        assertTrue(Overgrowth.tears(c, b).contains("1 HP"));
        assertEquals("", Overgrowth.tears(c, b));
        assertEquals(1, c.hp);
        b.setType(Overgrowth.NETTLE);
        double pain = c.survival.getOrDefault(Rules.Stat.PAIN, 0.0);
        assertTrue(Overgrowth.tears(c, b).contains("Pain"));
        assertEquals(pain + Overgrowth.STING, c.survival.get(Rules.Stat.PAIN), 1e-9);
    }

    @Test
    void theBeaversDamTheRoadsByTheStreams() {
        WorldMap m = Travel.map;
        int[] s = Overgrowth.streams(m);
        assertTrue(s.length > 0, "the fixture's road crosses its river");
        for (int k : s) assertTrue(m.river(k / m.w, k % m.w) > 0 && m.groundAt(k / m.w, k % m.w) < 2);
        int i = s[0] / m.w, j = s[0] % m.w;
        Overgrowth.dams = new TreeSet<>(List.of(s[0]));
        assertTrue(Vehicles.blocked(m, i, j));
        if (!Vehicles.sunk.contains(s[0])) assertEquals(Overgrowth.BREAK_H, Burrow.work(m, i, j));
        assertEquals(1, Forage.grounds(m, i, j).get("water"), 1e-9, "a pond full of fish");
        PlayerMock p = player();
        Travel.pi = i + 0.5; Travel.pj = j + 0.5;
        Travel.menu(plugin, p);
        assertTrue(page().text().contains("Beavers have dammed the stream"), page().text());
        double was = plugin.character(p).now();
        String r = Overgrowth.breakDam(plugin, p);
        assertTrue(r.startsWith("You pull the dam apart"), r);
        assertEquals(was + Overgrowth.BREAK_H, plugin.character(p).now(), 0.1, "alone, all four hours");
        assertFalse(Overgrowth.dammed(s[0]));
        assertTrue(Overgrowth.breakDam(plugin, p).startsWith("!"));
    }

    @Test
    void theWorldKeepsAboutAsManyDamsAndMoreNests() {
        WorldMap m = Travel.map;
        Random rnd = new Random(4);
        Overgrowth.week(m, rnd);
        assertNotNull(Overgrowth.dams);
        double sum = 0;
        int weeks = 3000;
        for (int w = 0; w < weeks; w++) { Overgrowth.week(m, rnd); sum += Overgrowth.dams.size(); }
        double want = Overgrowth.streams(m).length / (double) Overgrowth.DAM_OF;
        assertEquals(want, sum / weeks, Math.max(0.5, want * 0.4));
        for (Overgrowth.Nest n : Overgrowth.nests) assertEquals("forest", m.terrainAt(n.i(), n.j()));
    }

    @Test
    void aNestEatsTheForestUntilItIsBurnt() {
        WorldMap m = Travel.map;
        int fi = -1, fj = -1;
        for (int i = 3; i < m.h - 3 && fi < 0; i++) for (int j = 3; j < m.w - 3; j++) if (m.terrainAt(i, j).equals("forest")) { fi = i; fj = j; break; }
        assertTrue(fi >= 0);
        Overgrowth.dams = new TreeSet<>();
        Overgrowth.nests.add(new Overgrowth.Nest(fi, fj, 0, -1));
        Overgrowth.week = 0;
        assertEquals(0.5, Overgrowth.nests.get(0).radius(0), 1e-9);
        assertEquals(2.5, Overgrowth.nests.get(0).radius(52), 1e-9);
        assertEquals(Overgrowth.NEST_MAX, Overgrowth.nests.get(0).radius(5000), 1e-9);
        assertEquals(1, Overgrowth.forest(m, fi + 0.5 + 1.5 / m.ey, fj + 0.5), 1e-9, "a kilometre and a half off, still green");
        Overgrowth.week = 52;
        assertEquals(Overgrowth.BARE, Overgrowth.forest(m, fi + 0.5 + 1.5 / m.ey, fj + 0.5), 1e-9, "a year later bare");
        PlayerMock p = player();
        Travel.pi = fi + 0.5; Travel.pj = fj + 0.5;
        Travel.menu(plugin, p);
        assertTrue(page().text().contains("eaten bare"), page().text());
        double whole = Forage.grounds(m, fi, fj).get("forest");
        Character c = plugin.character(p);
        int k = Rules.skillIndex("Survival");
        while (Math.round(c.skill("Survival")) >= Overgrowth.BURN_NEED) c.points[k]--;
        assertTrue(Overgrowth.burn(plugin, p).startsWith("! Survival"));
        c.points[k] += 40;
        assertTrue(Overgrowth.burn(plugin, p).startsWith("! a fire bottle"));
        String bottle = null;
        for (var d : Production.DESIGNS.values()) if (d.name.equals(Battle.FIRE_BOTTLE)) bottle = Items.madeId(d);
        assertNotNull(bottle, "a design");
        p.getInventory().addItem(Items.make(bottle, 1));
        String r = Overgrowth.burn(plugin, p);
        assertTrue(r.contains("the brood trees burn"), r);
        assertEquals(52, Overgrowth.nests.get(0).burnt());
        assertNull(Overgrowth.near(m, Travel.pi, Travel.pj, 3), "no living nest");
        assertEquals(Overgrowth.BARE, Overgrowth.forest(m, fi + 0.5, fj + 0.5), 1e-9, "the trees are not back at once");
        Overgrowth.week = 52 + 52 * 10;
        assertEquals(1, Overgrowth.forest(m, fi + 0.5, fj + 0.5), 1e-9, "ten years on");
        assertTrue(Forage.grounds(m, fi, fj).get("forest") > whole, "and there is something to gather again");
    }

    @Test
    void anEatenForestIsBareOnTheBattleMapToo() {
        Arena.Layout lay = Arena.build(world, "forest", 11);
        int leaves = 0, left = 0;
        for (int x = lay.x0(); x < lay.x0() + lay.size(); x++) for (int z = lay.z0(); z < lay.z0() + lay.size(); z++) for (int y = Arena.Y; y < Arena.Y + Arena.H; y++)
            if (world.getBlockAt(x, y, z).getType().name().endsWith("_LEAVES")) leaves++;
        Overgrowth.strip(world, lay, 11);
        for (int x = lay.x0(); x < lay.x0() + lay.size(); x++) for (int z = lay.z0(); z < lay.z0() + lay.size(); z++) for (int y = Arena.Y; y < Arena.Y + Arena.H; y++) {
            String n = world.getBlockAt(x, y, z).getType().name();
            if (n.endsWith("_LEAVES")) left++;
            assertFalse(n.endsWith("_LOG") && !n.startsWith("STRIPPED_"), "bark left on a trunk");
        }
        assertTrue(leaves > 500 && left < leaves * 0.3, leaves + " leaves, then " + left);
    }

    @Test
    void theDamsAndNestsAreSaved() throws Exception {
        java.nio.file.Path f = java.nio.file.Files.createTempFile("travel", ".json");
        Travel.file = f;
        Overgrowth.dams = new TreeSet<>(List.of(77));
        Overgrowth.week = 31;
        Overgrowth.nests.add(new Overgrowth.Nest(4, 6, 2, -1));
        Travel.save();
        String s = java.nio.file.Files.readString(f);
        assertTrue(s.contains("\"dams\"") && s.contains("\"beetles\"") && s.contains("\"wildWeek\""), s);
        java.nio.file.Files.deleteIfExists(f);
    }
}
