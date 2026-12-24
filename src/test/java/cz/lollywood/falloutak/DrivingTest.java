package cz.lollywood.falloutak;

import cz.lollywood.falloutak.Production.Building;
import cz.lollywood.falloutak.Production.Drive;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.LivingEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** The 201st, Marek 12-24: *"how does pilot affects the actually vehical+driving? It should have a big effects if it is a skill."* · on a chase: *"I think the movement
 *  could be just done in battle map."* ({@link Driving}, Lore `09f` §1) */
class DrivingTest extends MockGame {
    private Production pr;

    @BeforeEach
    void map() {
        Arena.use = world;
        Travel.use(WorldMapTest.fixture());
        Travel.here("Roadside");
        pr = plugin.production;
        pr.buildings.clear();
        plugin.base.pools.clear();
    }

    @AfterEach
    void noMap() {
        Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear();
        pr.buildings.clear(); pr.save(); plugin.base.pools.clear(); plugin.base.save();
    }

    private void skill(PlayerMock p, String skill, double to) { Character c = plugin.character(p); c.points[Rules.skillIndex(skill)] += (int) Math.round(to - c.skill(skill)); }

    private Building car() { Building b = pr.build("Car", 2, "Car"); b.with = Vehicles.PARTY; b.fuel = 30; return b; }

    private static UUID find(Battle.Fight f, java.util.function.Predicate<Battle.Target> w) { return f.targets.entrySet().stream().filter(e -> w.test(e.getValue())).findFirst().orElseThrow().getKey(); }

    /** A fight with raiders who came by car, on flat ground; everybody of theirs on foot far off in a corner. */
    private Battle.Fight fight(PlayerMock p, String who, String motor) {
        String kind = Travel.map.kinds.keySet().stream().filter(k -> k.startsWith(who)).findFirst().orElseThrow();
        Travel.Met m = new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get(kind), "fight", 3), true);
        m.motor = motor;
        Travel.scene.add(m);
        Travel.sceneTerrain = "field";
        String r = Travel.battleMap(plugin, p, Arena.Mode.AMBUSH);
        assertTrue(r.startsWith("AMBUSH"), r);
        Battle.Fight f = plugin.battle.fightOf(p);
        int y = p.getLocation().getBlockY();
        for (int x = (int) f.field.getMinX(); x <= f.field.getMaxX(); x++) for (int z = (int) f.field.getMinZ(); z <= f.field.getMaxZ(); z++) {
            world.getBlockAt(x, y - 1, z).setType(Material.STONE);
            for (int k = 0; k < 6; k++) world.getBlockAt(x, y + k, z).setType(Material.AIR);
        }
        int k = 0;
        for (UUID u : f.dummies) if (f.targets.get(u).wheels == null && f.targets.get(u).prize == null) server.getEntity(u).teleport(new Location(world, f.field.getMinX() + 4 + 2 * k++, y, f.field.getMaxZ() - 5));
        return f;
    }

    private Location at(Battle.Fight f, PlayerMock p, double dx, double dz) { return new Location(world, f.field.getCenterX() + dx, p.getLocation().getBlockY(), f.field.getCenterZ() + dz); }

    /** Their vehicle's turn, step by step. */
    private void turn(Battle.Fight f, PlayerMock p, UUID u) {
        Battle.State s = plugin.battle.state(p);
        Battle.Target t = f.targets.get(u);
        t.ap = Rules.ap(t.a);
        f.round++;
        s.pending.clear();
        Driving.turn(plugin.battle.raiders, p, s, plugin.character(p), (LivingEntity) server.getEntity(u), t, u);
        for (int k = 0; k < 500 && !s.pending.isEmpty(); k++) s.pending.poll().run();
    }

    @Test
    void everythingGoesByTheDriversSkill() {
        assertEquals(1, Driving.hand(50, true), 1e-9, "a fair driver: the vehicle's own pace");
        assertEquals(List.of(0.6, 1.4, 1.8, 1.8), List.of(Driving.hand(0, true), Driving.hand(100, true), Driving.hand(150, true), Driving.hand(300, true)).stream().map(x -> Math.round(10 * x) / 10.0).toList());
        assertEquals(1.2, Driving.hand(150, false), 1e-9, "a horse runs no faster than it can");
        assertEquals(List.of(-5, -15, -33, -45), List.of(Driving.dodge(0), Driving.dodge(45), Driving.dodge(100), Driving.dodge(300)));
        assertEquals(List.of(1.35, 1.0, 0.5, 0.0), List.of(Driving.steady(15), Driving.steady(50), Driving.steady(100), Driving.steady(200)));
        Drive car = Production.KINDS.get("Car").vehicle;
        assertEquals(15, car.pilot);
        assertTrue(Driving.holds(38, car, 20, 90), "a fifth of its body: 15 + 22");
        assertFalse(Driving.holds(36, car, 20, 90));
        // on the map: the more, the worse the ground
        assertEquals(1.5, Driving.pace("road", 100), 1e-9);
        assertEquals(2, Driving.pace("forest", 100), 1e-9);
        assertEquals(2, Driving.pace("field", 250), 1e-9, "no more than twice");
        assertEquals(0.8, Driving.thrift(100), 1e-9);
        assertEquals(List.of(0.5, 0.25, 0.05), List.of(0, 50, 200).stream().map(x -> Math.round(100 * Driving.roadblock(x)) / 100.0).toList());
        assertTrue(Driving.text(car, 100).contains("+50 % faster on a road, +100 % off it, −20 % fuel; in a fight 8.4 blocks an AP, -33 % to be hit after 8 blocks, its body takes 71 % of every hit, running down does 140 %"), Driving.text(car, 100));
    }

    @Test
    void onTheMapAGoodDriverIsFasterFartherAndGetsThrough() {
        Building b = car();
        Character fair = plugin.character(server.addPlayer("Fair")), good = plugin.character(server.addPlayer("Good"));
        fair.points[Rules.skillIndex("Pilot")] += (int) Math.round(20 - fair.skill("Pilot"));
        good.points[Rules.skillIndex("Pilot")] += (int) Math.round(100 - good.skill("Pilot"));
        Vehicles.Ride one = Vehicles.ride(pr, List.of(fair)), two = Vehicles.ride(pr, List.of(good));
        assertEquals(1.5 / 1.1, two.kmh("road", 4) / one.kmh("road", 4), 1e-9);
        assertEquals(2 / 1.2, two.kmh("field", 4) / one.kmh("field", 4), 1e-9);
        assertEquals(0.96 / 0.8, two.range() / one.range(), 1e-9, "the same tank goes farther");
        Vehicles.drove(two, 100, 1);
        assertEquals(30 - 6.5 * 0.8, b.fuel, 1e-9);
        assertTrue(Caravans.kmDay(List.of(b), 3, 0, 100) > 1.5 * Caravans.kmDay(List.of(b), 3, 0, 0));
        WorldMap.Encounter raiders = new WorldMap.Encounter(CaravansTest.kind("raiders:", "Raiders"), "fight", 3);
        assertFalse(Caravans.outruns(List.of(b), true, raiders, WorldMapTest.fixed(0.3), 20), "stopped at the roadblock");
        assertTrue(Caravans.outruns(List.of(b), true, raiders, WorldMapTest.fixed(0.3), 60), "a better hand finds a way round");
    }

    @Test
    void aHardHitThrowsAWeakDriverIntoASkid() {
        PlayerMock p = server.addPlayer("Driver");
        skill(p, "Pilot", 30);
        Building mine = car();
        Battle.Fight f = fight(p, "raiders:", "");
        UUID on = find(f, t -> t.wheels == mine);
        p.teleport(server.getEntity(on).getLocation().clone().add(1, 0, 0));
        plugin.battle.wheels.board(p, on);
        Battle.State s = plugin.battle.state(p);
        Battle.Target t = f.targets.get(on);
        assertEquals(30, plugin.battle.wheels.driver(f, on), 0.6);
        assertFalse(plugin.battle.wheels.harm(f, on, t.dt + 20).contains("SKIDS"), "it stands still");
        t.hp = t.hpMax;
        s.seat.run = 12;
        s.seat.ranRound = f.round;
        assertEquals(-10, plugin.battle.wheels.cover(p, s).get("at speed"));
        assertFalse(plugin.battle.wheels.harm(f, on, t.dt + 8).contains("SKIDS"), "a scratch");
        String r = plugin.battle.wheels.harm(f, on, t.dt + 20);
        assertTrue(r.contains("loses it (Pilot 30): IT SKIDS"), r);
        assertEquals(0, s.seat.run);
        assertEquals(Driving.SKID_AP, s.apLoss);
        assertFalse(plugin.battle.wheels.cover(p, s).containsKey("at speed"));
        skill(p, "Pilot", 60);
        s.seat.run = 12;
        t.hp = t.hpMax;
        assertFalse(plugin.battle.wheels.harm(f, on, t.dt + 20).contains("SKIDS"), "a good one holds it");
    }

    /** The 202nd: *"lets also increase damage recieved by the vehical and dealt by the vehical (driving into them) by Pilot."* · the 203rd: *"lets simplify it to all damge it takes.
     *  also the change should go up to 300."* */
    @Test
    void aGoodDriverHitsHarderAndSparesHisVehicle() {
        assertEquals(List.of(60L, 100L, 140L, 180L, 220L, 300L, 300L), java.util.stream.Stream.of(0, 50, 100, 150, 200, 300, 400).map(x -> Math.round(100 * Driving.force(x))).toList());
        assertEquals(List.of(167L, 100L, 71L, 56L, 39L, 22L, 5L, 5L), java.util.stream.Stream.of(0, 50, 100, 150, 200, 250, 300, 400).map(x -> Math.round(100 * Driving.takes(x))).toList(), "the 204th: a twentieth at 300");
        for (int x = 1; x <= 300; x++) assertTrue(Driving.takes(x) < Driving.takes(x - 1) && Driving.force(x) > Driving.force(x - 1), "every point counts, " + x);
        PlayerMock p = server.addPlayer("Driver");
        skill(p, "Pilot", 100);
        Building mine = car();
        Battle.Fight f = fight(p, "raiders:", "Car");
        UUID on = find(f, t -> t.wheels == mine), u = find(f, t -> t.prize != null);
        p.teleport(server.getEntity(on).getLocation().clone().add(1, 0, 0));
        plugin.battle.wheels.board(p, on);
        Battle.State s = plugin.battle.state(p);
        Battle.Target t = f.targets.get(on), o = f.targets.get(u);
        assertEquals(0, s.seat.run, "it stands");
        plugin.battle.wheels.harm(f, on, t.dt + 21);
        assertEquals(t.hpMax - 15, t.hp, 1, "standing too: 21 / 1.4");
        s.seat.run = 3;
        s.seat.ranRound = f.round;
        plugin.battle.wheels.harm(f, on, t.dt + 21);
        assertEquals(t.hpMax - 30, t.hp, 1, "and on the move the same");
        plugin.battle.wheels.leave(p);
        plugin.battle.wheels.harm(f, on, t.dt + 21);
        assertEquals(t.hpMax - 51, t.hp, 1, "nobody at the wheel: all of it");
        // theirs the same, by its own driver
        o.pilot = 100;
        assertEquals(15, Driving.taken(o, 21));
        o.stopped = true;
        assertEquals(21, Driving.taken(o, 21), "its driver gone");
        o.stopped = false;
        int hp = o.hp;
        StringBuilder log = new StringBuilder();
        plugin.battle.hurt((LivingEntity) server.getEntity(u), o, 21, new Combat.CritEffects(false, false, false, false, false, false, false, false, false), false, 0, log);
        assertEquals(hp - 15, o.hp);
        assertTrue(log.toString().contains("Its driver makes 15 of it"), log.toString());
    }

    /** The 204th, Marek 12-24, on a beast's half: *"yes, because another half of it should come from biology."* */
    @Test
    void aBeastIsHalfPilotHalfBiology() {
        PlayerMock p = server.addPlayer("Rider");
        Character c = plugin.character(p);
        skill(p, "Pilot", 100);
        skill(p, "Biology", 50);
        Drive horse = Production.KINDS.get("Riding saddle").vehicle, car = Production.KINDS.get("Car").vehicle, bike = Production.KINDS.get("Bicycle").vehicle;
        assertEquals(75, Vehicles.hand(c, horse), 0.6);
        assertEquals(100, Vehicles.hand(c, car), 0.6);
        assertEquals(100, Vehicles.hand(c, bike), 0.6);
        assertEquals(1.2, Driving.force(Vehicles.hand(c, horse)), 0.01, "half of Pilot's + 0.4, nothing yet of Biology's");
        skill(p, "Biology", 100);
        assertEquals(1.4, Driving.force(Vehicles.hand(c, horse)), 0.01, "both: the whole change");
        skill(p, "Pilot", 300);
        skill(p, "Biology", 300);
        assertEquals(0.05, Driving.takes(Vehicles.hand(c, horse)), 0.01);
        // who may sit on it is Biology's alone; the best hand of a party by both
        Drive howdah = Production.KINDS.get("Trhač's howdah").vehicle;
        skill(p, "Biology", 40);
        assertFalse(Wheels.canDrive(c, howdah), "Biology 60");
        skill(p, "Biology", 60);
        assertTrue(Wheels.canDrive(c, howdah));
        Character tamer = plugin.character(server.addPlayer("Tamer"));
        tamer.points[Rules.skillIndex("Biology")] += (int) Math.round(120 - tamer.skill("Biology"));
        assertEquals(Math.max(Vehicles.hand(c, true), Vehicles.hand(tamer, true)), Vehicles.hand(List.of(c, tamer), true), 1e-9);
        assertEquals("Pilot and Biology, half each:", Vehicles.hands(horse));
        assertEquals("Pilot", Vehicles.hands(car));
    }

    /** The 203rd: all harm it takes, a caravan's and a crew's vehicles overrun too. */
    @Test
    void anOverrunVehicleLosesLessUnderAGoodHand() {
        Building fair = car(), good = car(), none = car();
        Character a = plugin.character(server.addPlayer("A")), b = plugin.character(server.addPlayer("B"));
        a.points[Rules.skillIndex("Pilot")] += (int) Math.round(50 - a.skill("Pilot"));
        b.points[Rules.skillIndex("Pilot")] += (int) Math.round(150 - b.skill("Pilot"));
        plugin.roster.putStatblock("Fair hands", a);
        plugin.roster.putStatblock("Good hands", b);
        for (Building x : List.of(fair, good, none)) x.condition = 100;
        Vehicles.overrun(List.of(fair), "Fair hands");
        Vehicles.overrun(List.of(good), "Good hands");
        Vehicles.overrun(List.of(none), "nobody we know");
        assertEquals(100 - Vehicles.OVERRUN, fair.condition, 0.3);
        assertEquals(100 - Vehicles.OVERRUN / 1.8, good.condition, 0.3);
        assertEquals(100 - Vehicles.OVERRUN, none.condition, 1e-9);
    }

    @Test
    void theRaidersCarDrivesByComesAfterYouAndRunsYouDown() {
        PlayerMock p = server.addPlayer("Walker");
        Battle.Fight f = fight(p, "raiders:", "Car");
        UUID u = find(f, t -> t.prize != null);
        Battle.Target t = f.targets.get(u);
        LivingEntity e = (LivingEntity) server.getEntity(u);
        assertEquals(50, t.pilot, 1e-9);
        assertTrue(t.reckless);
        plugin.battle.d100 = () -> 100;
        p.teleport(at(f, p, 0, 0));
        // straight at him first; he jumps aside
        e.teleport(at(f, p, 14, 0));
        turn(f, p, u);
        assertTrue(e.getLocation().distance(p.getLocation()) < 2.5, "it came at him: " + e.getLocation().distance(p.getLocation()));
        assertEquals(f.round, t.ramRound);
        assertTrue(Driving.fast(t, f.round), "at speed: hard to hit");
        // then it swings round, past him, and its gunner fires on the move
        plugin.battle.d100 = () -> 60;
        int had = t.ammo + t.reserve;
        turn(f, p, u);
        double d = e.getLocation().distance(p.getLocation());
        assertTrue(d >= 5 && d <= Driving.NEAR + 2, "it drives by: " + d);
        assertTrue(t.moved && t.moveHit == -10);
        assertTrue(t.ammo + t.reserve < had, "and shoots");
        // far off, out of its sight: it comes after him
        t.ramRound = f.round + 1;
        e.teleport(at(f, p, -55, -50));
        p.teleport(at(f, p, 50, 50));
        double was = e.getLocation().distance(p.getLocation());
        turn(f, p, u);
        assertTrue(e.getLocation().distance(p.getLocation()) < was - 15);
        // and a hit that finds him
        p.teleport(at(f, p, 0, 0));
        e.teleport(at(f, p, 14, 0));
        t.ramRound = -9;
        plugin.battle.d100 = () -> 1;
        Character c = plugin.character(p);
        int hp = c.hp;
        turn(f, p, u);
        assertTrue(c.hp < hp || c.dead, "run down");
    }

    @Test
    void beatenOrUnarmedItRunsForTheEdgeUnlessYouCutItOff() {
        PlayerMock p = server.addPlayer("Driver");
        skill(p, "Pilot", 120);
        Building mine = car();
        Battle.Fight f = fight(p, "raiders:", "Car");
        UUID u = find(f, t -> t.prize != null), on = find(f, t -> t.wheels == mine);
        Battle.Target t = f.targets.get(u);
        LivingEntity e = (LivingEntity) server.getEntity(u);
        server.getEntity(on).teleport(at(f, p, 0, 0));
        p.teleport(at(f, p, 1, 0));
        plugin.battle.wheels.board(p, on);
        assertTrue(Driving.chased(plugin.battle, f));
        t.hp = t.hpMax / 4;
        e.teleport(at(f, p, 6, 0));
        for (int k = 0; k < 8 && !t.escaped; k++) {
            turn(f, p, u);
            assertTrue(t.flees);
            Location l = e.getLocation();
            if (Raiders.edge(t, l.getBlockX(), l.getBlockZ())) { assertFalse(l.distance(p.getLocation()) <= Driving.CATCH && !t.escaped && k > 6); break; }
        }
        Location edge = e.getLocation();
        assertTrue(t.escaped || Raiders.edge(t, edge.getBlockX(), edge.getBlockZ()), "it reached the edge");
        // a faster one on its tail: it does not get away
        t.escaped = false;
        if (server.getEntity(u) == null) return;
        p.teleport(edge.clone().add(edge.getX() < f.field.getCenterX() ? 10 : -10, 0, 0));
        assertEquals(p, Driving.cutOff(plugin.battle, f, edge, t));
        double wide = f.field.getWidthX() * f.field.getWidthZ();
        turn(f, p, u);
        assertFalse(t.escaped, "the 202nd: the chase goes on");
        assertEquals(2 * wide, f.field.getWidthX() * f.field.getWidthZ(), "over as much land again");
        // a worse driver lets it go at the next edge
        skill(p, "Pilot", 20);
        assertNull(Driving.cutOff(plugin.battle, f, edge, t));
        for (int k = 0; k < 15 && !t.escaped; k++) turn(f, p, u);
        assertTrue(t.escaped);
        assertTrue(Motors.won(pr, f, null).isEmpty(), "nothing of it is yours");
    }

    @Test
    void nobodyDrivesOffTheMapWithAFasterOneOnHisTail() {
        PlayerMock p = server.addPlayer("Driver");
        skill(p, "Pilot", 30);
        Building mine = car();
        Battle.Fight f = fight(p, "raiders:", "Car");
        UUID u = find(f, t -> t.prize != null), on = find(f, t -> t.wheels == mine);
        Battle.Target t = f.targets.get(u);
        t.prize.condition = 100;
        server.getEntity(on).teleport(at(f, p, 0, 0));
        p.teleport(at(f, p, 1, 0));
        plugin.battle.wheels.board(p, on);
        Battle.State s = plugin.battle.state(p);
        server.getEntity(u).teleport(at(f, p, 10, 0));
        assertTrue(Driving.blocks(t, Rules.ap(t.a)) > 0);
        t.a[Rules.A] = 10;
        String no = Driving.held(plugin.battle, p, s);
        assertNotNull(no);
        assertTrue(no.contains("stays on your tail"), no);
        assertFalse(plugin.battle.leaveAtEdge(p));
        assertFalse(f.fled.contains(p.getUniqueId()));
        server.getEntity(u).teleport(at(f, p, 45, 0));
        assertNull(Driving.held(plugin.battle, p, s), "thirty blocks ahead of it");
        server.getEntity(u).teleport(at(f, p, 10, 0));
        skill(p, "Pilot", 150);
        assertNull(Driving.held(plugin.battle, p, s), "or the better driver");
        t.stopped = true;
        skill(p, "Pilot", 20);
        assertNull(Driving.held(plugin.battle, p, s), "a dead engine follows nobody");
        assertTrue(plugin.battle.leaveAtEdge(p));
    }

    @Test
    void theirTruckIsHarderToRunDownAndSkidsToo() {
        Building b = Motors.make("Truck", true, new Random(3));
        Battle.Target t = Motors.figure(b, Arena.foe("raiders:pond"), "Their truck");
        t.pilot = Driving.pilot("army:russia-pl");
        assertEquals(60, t.pilot, 1e-9);
        assertEquals(45, Driving.pilot("traders"));
        t.run = 10;
        t.ranRound = 4;
        assertTrue(Driving.fast(t, 5));
        assertFalse(Driving.fast(t, 6), "it stood a round");
        assertEquals(20, Driving.swerve(60));
        assertEquals("", Driving.struck(t, (int) (0.2 * t.hpMax), 5), "60 against 30 + 20");
        assertTrue(Driving.struck(t, (int) (0.45 * t.hpMax), 5).contains("SKIDS"));
        assertEquals(Driving.SKID_AP, t.apLoss);
        assertFalse(Driving.fast(t, 5));
    }
}
