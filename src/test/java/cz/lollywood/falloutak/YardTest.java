package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.Material;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** The 265th: a raid on the base as the players built it on the detailed map; what the survivors carry; a town joined as groups; ours carried off tracked, found and freed. */
class YardTest extends MockGame {
    static final String POND = "raiders:pond";
    Population pop;
    Population.Group g;

    @BeforeEach
    void base() throws Exception {
        Arena.use = null;
        Arena.current = null;
        Travel.use(WorldMapTest.fixture());
        Raids.st = new Raids.Saved();
        Raids.folder = null;
        Raids.wish.clear();
        Locals.kept.clear();
        Locals.folder = null;
        Crews.crews.clear();
        Caravans.trips.clear();
        Tracks.clear();
        pop = plugin.roster.pop;
        pop.people.clear();
        pop.groups.clear();
        g = new Population.Group();
        g.name = "Watch";
        g.heads = 12;
        g.doing.put("guarding", 5);
        pop.groups.add(g);
        Character sb = Character.sample("Watch");
        sb.name = "Watch";
        sb.points[Rules.skillIndex("Guns")] += 100;
        plugin.store.saveNpc("Watch", sb);
        plugin.production.buildings.clear();
        plugin.production.beasts.clear();
        plugin.production.prologue = false;
        plugin.production.perimeter = 400;
        Yard.Middle m = new Yard.Middle();   // the base's middle on this server's own map
        m.world = world.getName(); m.x = 0; m.y = 4; m.z = 0;
        Raids.st.middle = m;
    }

    @AfterEach
    void off() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); Raids.st = new Raids.Saved(); Locals.kept.clear(); Tracks.clear(); Diplomacy.st = new Diplomacy.State(); }

    Production.Building build(String kind, int tier, int units) {
        Production.Building b = new Production.Building();
        b.id = kind + tier; b.kind = kind; b.name = kind; b.tier = tier; b.units = units;
        plugin.production.buildings.add(b);
        return b;
    }

    PlayerMock made(String name, double x, double y, double z) {
        PlayerMock p = player();
        plugin.character(p).created = true;
        plugin.character(p).name = name;
        plugin.character(p).hp = plugin.character(p).hpMax();
        p.teleport(new Location(world, x, y, z));
        return p;
    }

    /** A wall of cobble two high along x at this z, a dirt step behind it (toward the middle, −z), a gap where the gate is. */
    void wall(int x0, int x1, int z, int gate) {
        for (int x = x0; x <= x1; x++) {
            if (x == gate) continue;
            world.getBlockAt(x, 4, z).setType(Material.COBBLESTONE);
            world.getBlockAt(x, 5, z).setType(Material.COBBLESTONE);
            world.getBlockAt(x, 4, z - 1).setType(Material.DIRT);
        }
    }

    /** The raiders' camp due south of the base, so that they come from +z. */
    WorldMap.Src camp(double fighters) {
        WorldMap.Src best = null;
        for (WorldMap.Src b : Travel.map.bases) { if (b.key.equals(POND) && best == null) { best = b; b.j = Crews.home().j(); b.i = Crews.home().i() + 8; b.fighters = fighters; } else if (b.key.equals(POND)) b.cleared = true; }
        assertNotNull(best);
        return best;
    }

    void home() { Travel.pi = Crews.home().i() + 0.5; Travel.pj = Crews.home().j() + 0.5; }

    // ------------------------------------------------------------------ what stands where
    @Test
    void oneLookAtAWallMarksAllOfItThatWasBuilt() {
        Production.Building b = build("Stone wall", 2, 6);
        wall(-20, 19, 30, 0);
        PlayerMock p = made("Eda", 5.5, 4, 25.5);
        assertEquals(0, Ground.plan(plugin.production, true).share(), 1e-9, "built, but it stands nowhere yet");
        Location look = p.getLocation();
        look.setYaw(0); look.setPitch(10);
        p.teleport(look);
        String s = Yard.mark(p, b);
        assertTrue(s.contains("39 m of it"), s);   // 40 long with a gap of one for the gate
        assertEquals(39, b.at.size());
        assertEquals(4, Yard.lengths(b));
        assertEquals(40.0 / 400, Ground.plan(plugin.production, true).share(), 1e-9);
        assertTrue(Yard.mark(p, b).startsWith("! this one is marked"), "once");
        assertTrue(b.at.stream().allMatch(c -> c[1] == 4 && c[3] == 6 && c[2] == 30), "its foot and its top");
        List<Ground.Work> works = Yard.works(plugin.production, world.getName());
        assertEquals(4, works.size());
        for (Ground.Work w : works) {
            int lo = 99, hi = -99;
            for (long k : w.cells.keySet()) { lo = Math.min(lo, (int) (k >> 32)); hi = Math.max(hi, (int) (k >> 32)); }
            assertTrue(hi - lo <= 11, "a length is ten metres in a row: " + lo + " to " + hi);
        }
        p.teleport(new Location(world, 5.5, 4, 25.5, 180, 0));
        assertTrue(Yard.mark(p, b).startsWith("! look at"), "nothing there");
        p.teleport(new Location(world, 300, 4, 0));
        assertTrue(Yard.mark(p, b).contains("too far"));
    }

    @Test
    void aLongerWallThanWasBuiltIsMarkedFromWhereHeLooks() {
        Production.Building b = build("Palisade", 1, 1);
        wall(-40, 40, 30, 99);
        PlayerMock p = made("Eda", 0.5, 4, 25.5);
        p.teleport(new Location(world, 0.5, 4, 25.5, 0, 10));
        assertTrue(Yard.mark(p, b).contains("10 m of it"));
        assertTrue(b.at.stream().allMatch(c -> Math.abs(c[0]) <= 10), "round where he looks");
        assertTrue(Yard.mark(p, b).startsWith("! all 1 lengths"));
    }

    @Test
    void aTowerIsMarkedFromItsTopAndATrenchFromItsFloor() {
        Production.Building t = build("Watchtower", 1, 1), d = build("Trench", 1, 3);
        world.getBlockAt(10, 8, 28).setType(Material.OAK_PLANKS);
        PlayerMock p = made("Eda", 10.5, 9, 28.5);
        assertTrue(Yard.mark(p, t).contains("1 of 1"));
        assertArrayEquals(new int[]{10, 9, 28}, t.at.get(0));
        for (int x = -12; x < 12; x++) world.getBlockAt(x, 3, 34).setType(Material.AIR);
        p.teleport(new Location(world, 0.5, 3, 34.5));
        String s = Yard.mark(p, d);
        assertEquals(24, d.at.size(), s);
        assertTrue(d.at.stream().allMatch(c -> c[1] == 3 && c[3] == 4), "a block deep");
        Ground.Plan g = Ground.plan(plugin.production, true);
        assertEquals(1, g.towers());
        assertEquals(3, g.lengths().size());
    }

    @Test
    void theCrewPutsALengthUpWhereHeStandsAndLooks() {
        Production.Building b = build("Palisade", 1, 2);
        PlayerMock p = made("Eda", 0.5, 4, 30.5);
        p.teleport(new Location(world, 0.5, 4, 30.5, -90, 0));   // east
        String s = Yard.raise(p, b);
        assertTrue(s.startsWith("10 m of Palisade"), s);
        assertEquals(Material.SPRUCE_LOG, world.getBlockAt(5, 5, 30).getType());
        assertEquals(Material.COARSE_DIRT, world.getBlockAt(5, 4, 29).getType(), "the step on the base's side");
        assertEquals(Material.AIR, world.getBlockAt(5, 4, 31).getType());
        p.teleport(new Location(world, 10.5, 4, 30.5, -90, 0));
        assertFalse(Yard.raise(p, b).startsWith("!"));
        assertTrue(Yard.raise(p, b).startsWith("! every length"));
        assertEquals(20, b.at.size());
    }

    /** The 268th (*"we already have a buildingsystem on place that should cover this"*): ordered as any building, with the place shown, it stands there when the work is done. */
    @Test
    void whatIsOrderedOnTheMapStandsThereWhenItIsDone() {
        Production pr = plugin.production;
        PlayerMock p = made("Eda", 0.5, 4, 30.5);
        p.teleport(new Location(world, 0.5, 4, 30.5, -90, 0));   // east
        Production.Recipe r = Production.RECIPES.get("raise-a-palisade");
        assertFalse(Production.raises(r), "Tier I: it builds one, it raises none");
        assertTrue(Yard.shows(p, "Palisade", 1) && Yard.shows(p, "Watchtower", 1) && Yard.shows(p, "Trench", 1));
        assertFalse(Yard.shows(p, "Field", 1));
        pr.prologue = false;
        pr.ground();
        pr.known.add(r.id);
        Production.Building s = pr.startAt("Base", r, 2, 1, () -> List.of(), Production.GROUND + Yard.look(p), "");
        assertNotNull(s, pr.refused);
        assertArrayEquals(new int[]{0, 4, 30, 3}, s.job.spot);
        assertEquals(Production.GROUND, s.job.space);
        Production.Building b = build("Palisade", 1, 1);
        assertEquals("10 m of it stand on the map", Yard.stand(b, s.job));
        assertEquals(Material.SPRUCE_LOG, world.getBlockAt(5, 5, 30).getType());
        b.units = 2;
        assertEquals("10 m of it stand on the map", Yard.stand(b, s.job), "the second run goes on from the first");
        assertEquals(20, b.at.size());
        assertEquals(20, b.at.stream().mapToInt(c -> c[0]).max().orElse(0) - b.at.stream().mapToInt(c -> c[0]).min().orElse(0) + 1, "in one row");
        assertTrue(Yard.raise(p, b).startsWith("! every length"));
    }

    /** The whole way: ordered, its wood taken, the crew's hours worked, and it stands on the map; the second length goes on from the first. */
    @Test
    void theCrewsWorkEndsWithItStandingOnTheMap() {
        Production pr = plugin.production;
        PlayerMock p = made("Eda", 0.5, 4, 30.5);
        p.teleport(new Location(world, 0.5, 4, 30.5, -90, 0));
        Production.Recipe r = Production.RECIPES.get("raise-a-palisade");
        pr.prologue = false;
        pr.ground();
        pr.known.add(r.id);
        Base store = ProductionTest.cooled();
        for (Production.Ttr i : r.inputs) store.addUnits(i.type, i.tier, 1, i.count * 3);
        ProductionTest.Crew crew = new ProductionTest.Crew(ProductionTest.worker("Jan", "Survival", 60), ProductionTest.worker("Ota", "Survival", 60), ProductionTest.worker("Iva", "Survival", 60), ProductionTest.worker("Ema", "Survival", 60));
        Production.Building site = pr.startAt("Base", r, 2, 1, crew, Production.GROUND + Yard.look(p), "");
        assertNotNull(site, pr.refused);
        List<String> out = new java.util.ArrayList<>();
        for (int d = 0; d < 120 && site.job != null; d++) out.addAll(pr.advance(24, d * 24, store, crew, 4, 0));
        String said = String.join(" | ", out);
        Production.Building wall = pr.buildings.stream().filter(b -> b.kind.equals("Palisade")).findFirst().orElse(null);
        assertNotNull(wall, said);
        assertEquals(2, wall.units, said);
        assertTrue(said.contains("10 m of it stand on the map"), said);
        assertEquals(20, wall.at.size(), "both lengths");
        assertEquals(Material.SPRUCE_LOG, world.getBlockAt(5, 4, 30).getType());
        assertEquals(Material.SPRUCE_LOG, world.getBlockAt(15, 5, 30).getType());
        assertEquals(20.0 / pr.perimeter, Ground.plan(pr, true).share(), 1e-9, "and it guards");
    }

    @Test
    void theCrewDigsATrenchAndRaisesATowerWhereHeStands() {
        for (int x = 0; x < 24; x++) { world.getBlockAt(x, 3, 40).setType(Material.GRASS_BLOCK); world.getBlockAt(x, 2, 40).setType(Material.DIRT); }
        world.getBlockAt(4, 3, 40).setType(Material.STONE_BRICKS);   // a street's edge: nobody digs through it
        Production.Building d = build("Trench", 1, 1), t = build("Watchtower", 1, 1);
        PlayerMock p = made("Eda", 0.5, 4, 40.5);
        p.teleport(new Location(world, 0.5, 4, 40.5, -90, 0));
        String s = Yard.raise(p, d);
        assertTrue(s.startsWith("9 m of Trench dug"), s);
        assertEquals(Material.AIR, world.getBlockAt(7, 3, 40).getType());
        assertEquals(Material.STONE_BRICKS, world.getBlockAt(4, 3, 40).getType());
        assertTrue(d.at.stream().allMatch(c -> c[1] == 3 && c[3] == 4));
        p.teleport(new Location(world, 20.5, 4, 50.5, -90, 0));
        s = Yard.raise(p, t);
        assertTrue(s.startsWith("Watchtower put up"), s);
        int[] f = t.at.get(0);
        assertFalse(world.getBlockAt(f[0], f[1] - 1, f[2]).isPassable(), "a floor under his feet");
        assertTrue(world.getBlockAt(f[0], f[1], f[2]).isPassable());
        assertTrue(Yard.raise(p, t).startsWith("! every one"));
        t.units = 2;
        assertTrue(Yard.raise(p, t).startsWith("! no room"), "one stands there");
    }

    // ------------------------------------------------------------------ behind a wall
    @Test
    void aWallCoversByItsHeightOverHisFeet() {
        for (Rules.Part x : Rules.Part.values()) {
            boolean up = x == Rules.Part.HEAD || x == Rules.Part.EYES || x == Rules.Part.LEFT_ARM || x == Rules.Part.RIGHT_ARM;
            assertTrue(Ground.covers(x, 0, 2), "over his head: " + x);
            assertEquals(!up, Ground.covers(x, 0, 1), "to his chest: " + x);
            assertTrue(Ground.covers(x, 1, 1), "crouched: " + x);
            assertTrue(Ground.covers(x, 2, 0.5), "lying behind a kerb: " + x);
            assertFalse(Ground.covers(x, 2, 0), "beside nothing: " + x);
        }
        Production.Building b = build("Stone wall", 2, 4);
        wall(-20, 19, 30, 99);
        b.world = world.getName();
        b.at.addAll(Yard.wall(world, world.getBlockAt(0, 4, 30), 40, new HashSet<>()));
        assertEquals(40, b.at.size());
        List<Ground.Work> w = Yard.works(plugin.production, world.getName());
        assertNotNull(Ground.covering(w, 0.5, 5, 29.5, 10, 60, Rules.Part.TORSO, 0), "on the step, from the south-east");
        assertNull(Ground.covering(w, 0.5, 5, 29.5, 10, 60, Rules.Part.HEAD, 0));
        assertNull(Ground.covering(w, 0.5, 5, 29.5, 0, 0, Rules.Part.TORSO, 0), "from the yard");
        assertNull(Ground.covering(w, 0.5, 4, 20.5, 0, 60, Rules.Part.TORSO, 0), "far behind it");
        assertNull(Ground.covering(w, 0.5, 6, 30.5, 0, 60, Rules.Part.TORSO, 0), "on top of it");
    }

    // ------------------------------------------------------------------ the fight on the base itself
    private Raids.Event atTheGate(int n, boolean unseen) {
        Raids.Event e = Raids.come(plugin, POND, n, true, 0.05, new Random(1));
        e.night = false; e.seen = !unseen; e.at = pop.worldHours;
        Raids.gate(plugin, e);
        e.unseen = unseen;
        return e;
    }

    private Production.Building walled(int gate) {
        Production.Building b = build("Stone wall", 2, 8);
        wall(-40, 39, 30, gate);
        b.world = world.getName();
        b.at.addAll(Yard.wall(world, world.getBlockAt(5, 4, 30), 80, new HashSet<>()));
        return b;
    }

    @Test
    void aRaidIsFoughtOnTheBaseAsItStands() {
        camp(60);
        walled(99);
        home();
        PlayerMock p = made("Eda", 3.5, 5, 29.5);
        PlayerMock q = made("Bety", 500.5, 4, 500.5);   // home by the banner, but elsewhere on the map
        atTheGate(6, false);
        Material was = world.getBlockAt(20, 4, 12).getType();
        assertEquals("", Raids.fight(plugin));
        Battle.Fight f = Arena.current;
        assertEquals(3, p.getLocation().getBlockX(), "he keeps his own place");
        assertEquals(5, p.getLocation().getBlockY());
        assertEquals(29, p.getLocation().getBlockZ());
        assertTrue(Math.abs(q.getLocation().getX()) <= 40 && q.getLocation().getZ() < 30.1 && q.getLocation().getZ() > 25, "the other one gets a step behind the wall: " + q.getLocation());
        assertEquals(8, f.works.size());
        for (var t : f.targets.entrySet()) {
            Location l = server.getEntity(t.getKey()).getLocation();
            assertSame(world, l.getWorld());
            if (!t.getValue().ally && !t.getValue().machine) assertTrue(l.getZ() > 38, "they form up beyond the wall: " + l);
            else if (t.getValue().ally) assertTrue(l.getZ() < 31, "ours behind it: " + l);
        }
        assertEquals(was, world.getBlockAt(20, 4, 12).getType(), "nothing is built or torn down");
        assertEquals(0.5, f.aim[0], 1e-9);
        assertEquals(0.5, f.aim[1], 1e-9);
        for (Battle.Target t : f.targets.values()) if (!t.ally) { t.dead = true; t.hp = -30; }
        plugin.battle.checkOver(p, plugin.battle.state(p), plugin.character(p));
        server.getScheduler().performTicks(80);
        assertNull(Raids.st.event);
        assertTrue(said(p).contains("THE BASE HOLDS"));
    }

    /** Found on the real Jihlava: City Park's roof filled the side they come from, and they stood on it. */
    @Test
    void theyComeByTheStreetNotOverTheRoofs() {
        camp(60);
        walled(0);
        for (int x = -70; x < 70; x++) for (int z = 44; z < 90; z++) if (x < -6 || x > 6) world.getBlockAt(x, 14, z).setType(Material.STONE);   // a house on each side of a street of twelve
        for (int x = -70; x < 70; x++) if (x < -6 || x > 6) for (int y = 4; y < 14; y++) world.getBlockAt(x, y, 44).setType(Material.BRICKS);
        Arena.Layout l = Yard.survey(Raids.st.middle == null ? null : Yard.middle(), new double[]{0, 1}, 20, List.of(), Yard.works(plugin.production, world.getName()), false);
        assertNotNull(l);
        assertTrue(l.far().size() >= 12, "" + l.far().size());
        for (Arena.Spot s : l.far()) { assertEquals(4, s.y(), "on the ground: " + s); assertTrue(s.z() >= 38, "beyond the wall: " + s); }
    }

    @Test
    void nobodySawThemAndTheyStandInTheYard() {
        camp(60);
        walled(99);
        home();
        PlayerMock p = made("Eda", 3.5, 4, 2.5);
        atTheGate(6, true);
        assertEquals("", Raids.fight(plugin));
        assertEquals(3, p.getLocation().getBlockX());
        for (var t : Arena.current.targets.entrySet()) if (!t.getValue().ally && !t.getValue().machine) {
            Location l = server.getEntity(t.getKey()).getLocation();
            assertTrue(Math.hypot(l.getX(), l.getZ()) <= 26, "round the middle: " + l);
        }
    }

    @Test
    void whoFindsNoGateClimbsTheWall() {
        camp(60);
        walled(99);
        home();
        g.doing.clear();
        g.heads = 0;
        PlayerMock p = made("Eda", 3.5, 4, -20.5);
        atTheGate(4, false);
        assertEquals("", Raids.fight(plugin));
        Battle.Fight f = Arena.current;
        int k = 0;
        for (var e : f.targets.entrySet()) if (!e.getValue().machine) {
            e.getValue().a[Rules.P] = 1;
            server.getEntity(e.getKey()).teleport(new Location(world, -10.5 + 4 * k++, 4, 31.5));   // at its foot, the wall across the whole map
        }
        for (int x = -70; x < 70; x++) for (int y = 4; y < 6; y++) world.getBlockAt(x, y, 30).setType(Material.COBBLESTONE);
        StringBuilder all = new StringBuilder();
        for (int r = 0; r < 3 && !f.over; r++) {
            plugin.battle.endTurnFor(p);
            for (int i = 0; i < 200 && f.enemyPhase && !f.over; i++) server.getScheduler().performTicks(20);
            all.append(said(p));
        }
        long in = f.targets.entrySet().stream().filter(e -> !e.getValue().machine && server.getEntity(e.getKey()).getLocation().getZ() < 30).count();
        assertTrue(in >= 3 && all.toString().contains("over the wall"), in + " are in: " + all);
    }

    @Test
    void aTrapLiesWhereItWasLaid() {
        camp(60);
        walled(99);
        home();
        made("Eda", 3.5, 5, 29.5);
        String name = Data.TRAPS.keySet().iterator().next();
        for (int[] at : new int[][]{{7, 40}, {0, 0}}) {
            Raids.Laid l = new Raids.Laid();
            l.name = name; l.skill = 50;
            if (at[1] > 0) { l.world = world.getName(); l.x = at[0]; l.y = 4; l.z = at[1]; }
            Raids.st.traps.add(l);
        }
        atTheGate(6, false);
        assertEquals("", Raids.fight(plugin));
        List<Battle.Trap> t = Arena.current.traps;
        assertTrue(t.stream().anyMatch(x -> x.x == 7 && x.z == 40));
        assertEquals(2, t.stream().filter(x -> x.def.name().equals(name)).count());
        assertTrue(t.stream().allMatch(x -> x.z > 30), "before the wall");
    }

    // ------------------------------------------------------------------ what they carry
    @Test
    void theyTakeWhatTheyCanCarryBesideTheirOwnThings() {
        double one = Kit.room(plugin, "Watch", null, 1);
        assertTrue(one > 15 && one < 50, "his own things come first: " + one);
        assertEquals(12 * one, Raids.load(plugin), 1e-6);
        g.young.add(new Children.Child(0));
        g.young.add(new Children.Child(0));
        assertEquals(10 * one, Raids.load(plugin), 1e-6, "the children carry nothing");
        g.young.clear();
        plugin.base.putThing("Metal", 3, 2, null, 100000);
        plugin.base.putThing("Livestock", 2, 1, null, 7);
        Production.Building cart = null;
        for (var k : Production.KINDS.entrySet()) if (cart == null && k.getValue().vehicle != null && k.getValue().vehicle.motor && k.getValue().vehicle.rail <= 0) cart = build(k.getKey(), 2, 1);
        assertNotNull(cart);
        cart.fuel = 10000;
        assertEquals(1, Raids.driven(plugin.production, plugin.base).size());
        Raids.come(plugin, POND, 8, true, 0.05, new Random(1)).seen = true;
        String s = Raids.lose(plugin, true);
        double kg = plugin.base.count("Metal", 3, 2) * Items.unitKg("Metal", 3, 2);
        assertEquals(12 * one + Vehicles.drive(cart).load, kg, Items.unitKg("Metal", 3, 2) + 1e-6, s);
        assertEquals(7, plugin.base.count("Livestock", 2, 1), "the herd walks along");
        assertEquals(List.of(cart), plugin.production.buildings, "and the car");
        assertTrue(s.contains("1 carts and vehicles"), s);
    }

    @Test
    void whoFleesTheLostYardGrabsAQuarterOfIt() {
        double one = Kit.room(plugin, "Watch", null, 1);
        plugin.base.putThing("Metal", 3, 2, null, 100000);
        plugin.base.putThing("Livestock", 2, 1, null, 7);
        Raids.come(plugin, POND, 8, true, 0.05, new Random(1));
        Raids.lose(plugin, false);
        double kg = plugin.base.count("Metal", 3, 2) * Items.unitKg("Metal", 3, 2);
        assertEquals(g.heads * one / 4, kg, Items.unitKg("Metal", 3, 2) + 1e-6);
        assertEquals(0, plugin.base.count("Livestock", 2, 1));
    }

    // ------------------------------------------------------------------ a town joined as groups of it
    private String town(String f, String coming) {
        Travel.map.places.add(0, new WorldMap.Place("Goodtown", Crews.home().i() + 1, Crews.home().j() + 1, "town", "", 900));
        Diplomacy.SEATED.put(f, "Goodtown");
        Diplomacy.FactionSystem s = new Diplomacy.FactionSystem();
        s.laws.put(Joining.COMING, coming); s.laws.put(Joining.LEAVING, Joining.BY_LEAVE); s.laws.put(Joining.SLAVERY, Joining.TRADE);
        Diplomacy.st.systems.put(f, s);
        Diplomacy.st.heads.put(f, 900.0);
        return f;
    }

    @Test
    void aTownTakesOurGroupsInAsItsOwn() {
        String f = town("community:good", Joining.OPEN);
        Diplomacy.sign(Diplomacy.US, "raiders:pond", "truce", "");
        Diplomacy.sign(f, "traders", "trade", "");
        Diplomacy.makeSubject("community:small", Diplomacy.US, "tributary", 0.15);
        Raids.come(plugin, POND, 8, true, 0.05, new Random(1)).seen = true;
        Raids.lose(plugin, true);
        assertTrue(Raids.towns().stream().anyMatch(t -> t.name().equals("Goodtown")));
        String s = Raids.join(plugin, "Goodtown");
        assertTrue(s.contains("your groups are groups of"), s);
        assertEquals(f, Raids.of());
        assertNull(Diplomacy.subject(Diplomacy.US), "nobody's vassals");
        assertNull(Diplomacy.subject("community:small"), "and lords of nobody");
        assertEquals(912, Diplomacy.heads(f), 1e-9);
        assertEquals(Joining.TRADE, Society.law(pop, Joining.SLAVERY), "its laws");
        assertTrue(Society.enact(pop, Joining.SLAVERY, Joining.PERMITTED).startsWith("!"));
        assertFalse(Diplomacy.has(Diplomacy.US, "raiders:pond", "truce"), "our treaties ended with our faction");
        assertTrue(Diplomacy.has(Diplomacy.US, "traders", "trade"), "its own hold for us");
        assertNotNull(Diplomacy.cannot(Diplomacy.US, "traders", "alliance"));
        assertEquals(0, Diplomacy.charge(Diplomacy.US, f, 50, Double.NaN), "no toll among our own");
        // a new base of our own again: by its law on leaving
        Travel.pi = 20.5; Travel.pj = 25.5;
        String l = Raids.found(plugin, "New Hope", null);
        assertTrue(l.startsWith("New Hope"), l);
        assertEquals("", Raids.of());
        assertEquals(900, Diplomacy.heads(f), 1e-9);
        assertEquals(-24, Reputation.raw(f), "twelve without its leave, −2 each");
        assertEquals(Joining.FORBIDDEN, Society.law(pop, Joining.SLAVERY), "our own laws");
        Diplomacy.SEATED.remove("community:good");
    }

    @Test
    void whoTakesNobodyInStaysShutAndWhoChoosesIsTalkedRound() {
        String f = town("community:good", Joining.CLOSED);
        Raids.come(plugin, POND, 8, true, 0.05, new Random(1)).seen = true;
        Raids.lose(plugin, true);
        assertTrue(Raids.join(plugin, "Goodtown").contains("takes nobody in"));
        Diplomacy.st.systems.get(f).laws.put(Joining.COMING, Joining.CHOSEN);
        assertEquals(50, Raids.word(f));
        PlayerMock p = made("Eda", 0, 4, 0);
        plugin.character(p).points[Rules.skillIndex("Rhetorics")] = 0;
        assertTrue(plugin.character(p).skill("Rhetorics") < 50);
        assertTrue(Raids.ask(plugin, p, "Goodtown").contains("will not have you"));
        assertTrue(Raids.ask(plugin, p, "Goodtown").contains("just tried"));
        Reputation.values.put(f, 25);
        assertEquals(0, Raids.word(f), "they are fond of us");
        Diplomacy.st.heads.put(f, 50.0);
        assertTrue(Raids.join(plugin, "Goodtown").contains("no room for 12"));
        Diplomacy.SEATED.remove("community:good");
    }

    // ------------------------------------------------------------------ ours carried off
    private Raids.Taken carriedOff(double fighters) {
        camp(fighters);
        home();
        g.heads = 40;
        for (int k = 0; k < 6; k++) g.young.add(new Children.Child(0));
        Population.Person v = new Population.Person();
        v.name = "Vera"; v.group = "Watch";
        pop.people.add(v);
        Raids.come(plugin, POND, 8, true, 0.05, new Random(1));
        Raids.lose(plugin, false);
        assertEquals(1, Raids.st.taken.size());
        return Raids.st.taken.get(0);
    }

    @Test
    void whoIsCarriedOffIsKeptInTheirCampAndComesHomeWhenItFalls() {
        int all = 41;
        Raids.Taken t = carriedOff(9);
        WorldMap.Src c = Raids.camp(t);
        assertNotNull(c);
        assertEquals(9, c.fighters, 1e-9, "their own camp, not the base they took");
        assertTrue(t.n() > 5 && t.n() < 25, "" + t.n());
        int here = Raids.people(pop);
        assertTrue(here + t.n() < all, "a third of the caught fell");
        assertEquals(9, Raids.host(c), "the whole camp");
        c.fighters = 72;
        assertEquals(24, Raids.host(c), "so many on the map at a time");
        Raids.stormed(plugin, c, 4, 0, false);
        assertEquals(68, c.fighters, 1e-9);
        Raids.stormed(plugin, c, 20, 4, true);
        assertEquals(1, Raids.st.taken.size(), "more of them hold the camp");
        assertEquals(44, c.fighters, 1e-9);
        assertFalse(c.cleared);
        c.fighters = 20;
        Raids.stormed(plugin, c, 15, 5, true);
        assertTrue(Raids.st.taken.isEmpty());
        assertTrue(c.cleared);
        assertEquals(here + t.n(), Raids.people(pop), "all of them back");
        assertTrue(g.young.size() <= 6, "no child twice: " + g.young.size());
    }

    @Test
    void theirTrailLeadsFromTheLostBaseToTheCampForTwoDays() {
        Raids.Taken t = carriedOff(9);
        double i = t.fi + 0.5, j = t.fj + 0.5;
        Travel.today = t.day;
        List<Tracks.Sign> l = Tracks.signs(Travel.map, i, j, "clear", 12, 0, java.util.Set.of()).stream().filter(s -> Tracks.people(s.lair())).toList();
        assertEquals(1, l.size());
        int lone = Tracks.need(l.get(0).kind(), 1, false, Travel.map.terrainAt(t.fi, t.fj), "clear", 12, 0);
        assertEquals(lone - 30, l.get(0).need(), "so many people hide it badly");
        assertTrue(Tracks.text(l.get(0), 0, "south").startsWith("OURS"));
        assertTrue(Tracks.signs(Travel.map, i + 4, j, "clear", 12, 0, java.util.Set.of()).stream().anyMatch(s -> Tracks.people(s.lair())), "half-way there too");
        assertTrue(Tracks.signs(Travel.map, i, j + 8, "clear", 12, 0, java.util.Set.of()).stream().noneMatch(s -> Tracks.people(s.lair())), "off its way nothing");
        Travel.today = t.day + Tracks.KEEP_DAYS + 1;
        assertTrue(Tracks.signs(Travel.map, i, j, "clear", 12, 0, java.util.Set.of()).stream().noneMatch(s -> Tracks.people(s.lair())), "cold");
    }

    @Test
    void whoFollowsTheTrailStandsBeforeTheirCampAndAFightWonThereFreesThem() {
        Raids.Taken t = carriedOff(9);
        PlayerMock p = made("Eda", 0.5, 4, 0.5);
        t.known = true;
        Travel.pi = t.i + 0.5; Travel.pj = t.j + 0.5;
        String s = Raids.march(plugin, p, t, false);
        assertTrue(s.contains("Ours are kept there"), s);
        assertEquals(1, Travel.scene.size());
        assertTrue(Travel.scene.get(0).hostile() && Travel.scene.get(0).seen);
        Arena.use = world;
        String r = Travel.battleMap(plugin, p, Arena.Mode.AMBUSH);
        assertFalse(r.startsWith("!"), r);
        Battle.Fight f = Arena.current;
        int here = Raids.people(pop), n = t.n();
        for (Battle.Target x : f.targets.values()) if (!x.ally) { x.dead = true; x.hp = -30; }
        plugin.battle.checkOver(p, plugin.battle.state(p), plugin.character(p));
        server.getScheduler().performTicks(80);
        assertTrue(Raids.st.taken.isEmpty(), "free");
        assertEquals(here + n, Raids.people(pop));
        assertTrue(said(p).contains("home again"));
    }

    @Test
    void laterATownOrARaiderWeHoldTellsWhereTheyAre() {
        Raids.Taken t = carriedOff(9);
        PlayerMock p = made("Eda", 0.5, 4, 0.5);
        assertTrue(Raids.march(plugin, p, t, false).startsWith("! nobody knows"));
        WorldMap.Place town = new WorldMap.Place("Goodtown", t.i, t.j, "town", "", 900);
        assertEquals(30, Raids.asked(t, town), "next door");
        List<Ui.Btn> b = new ArrayList<>();
        Raids.town(plugin, p, town, b);
        assertEquals(1, b.size());
        Population.Person c = Captives.take(pop, "Raider", "raider", null, 15, 15, "", pop.worldHours);
        b.clear();
        Raids.prisoner(plugin, p, c, b, x -> { });
        assertEquals(1, b.size());
        plugin.character(p).points[Rules.skillIndex("Rhetorics")] = 200;
        CaptiveMenus.captive(p, c.name);
        click("Ask him where they keep ours");
        assertTrue(t.known);
        assertTrue(said(p).contains("Ours are with"));
        b.clear();
        Raids.town(plugin, p, town, b);
        assertTrue(b.isEmpty(), "known already");
        // a patrol's news of a hidden camp is news of ours in it
        WorldMap.Src s = Raids.camp(t);
        t.known = false;
        if (s.hidden) { Talks.news(false, t.i, t.j, 15, false); assertFalse(t.known, "a hidden one only for pay or a good word"); }
        assertTrue(Talks.news(true, t.i, t.j, 15, false).contains("Ours are with"));
        assertTrue(t.known);
        // their camp moves: somebody has to find them again; it falls: they walk home
        s.i += 2;
        assertEquals(1, Raids.kept(plugin).size());
        assertEquals(s.i, t.i);
        assertFalse(t.known);
        for (WorldMap.Src x : Travel.map.bases) if (x.key.equals(POND)) x.cleared = true;
        assertTrue(Raids.kept(plugin).get(0).contains("home again"));
        assertTrue(Raids.st.taken.isEmpty());
    }

    @Test
    void thePagesOpenAndWhatIsKeptComesBack(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) {
        Raids.load(dir);
        Yard.Middle m = new Yard.Middle();
        m.world = world.getName(); m.y = 4;
        Raids.st.middle = m;
        walled(99);
        PlayerMock p = made("Eda", 0.5, 4, 20.5);
        Raids.menu(plugin, p);
        click("The base on the map");
        click("The base's middle is where I stand");
        assertEquals(20, Raids.st.middle.z);
        Raids.Taken t = carriedOff(9);
        Raids.save();
        int n = t.n();
        Raids.load(dir);
        assertEquals(n, Raids.st.taken.get(0).n());
        assertTrue(Raids.open());
        Raids.menu(plugin, p);
        Raids.gmPage(plugin, p);
        click("Tell the players where");
        assertTrue(Raids.st.taken.get(0).known);
        click("Bring those " + n + " home");
        assertTrue(Raids.st.taken.isEmpty());
        Raids.folder = null;
        Locals.folder = null;
    }
}
