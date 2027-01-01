package cz.lollywood.falloutak;

import cz.lollywood.falloutak.Production.Building;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.player.PlayerMoveEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** TODO 82, the 199th (*"vehicles in battle ... please add that"*, *"Trhač would be seriously great here"*): {@link Wheels}. */
class WheelsTest extends MockGame {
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

    private Building with(String kind, int tier) {
        Building b = pr.build(kind, tier, kind);
        b.with = Vehicles.PARTY;
        b.fuel = 30;
        return b;
    }

    private Battle.Fight fight(PlayerMock p) {
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("raiders:pond"), "fight", 2), true));
        Travel.sceneTerrain = "road";
        String r = Travel.battleMap(plugin, p, Arena.Mode.AMBUSH);
        assertTrue(r.startsWith("AMBUSH"), r);
        return plugin.battle.fightOf(p);
    }

    private void skill(PlayerMock p, String skill, double to) {
        Character c = plugin.character(p);
        c.points[Rules.skillIndex(skill)] += (int) Math.round(to - c.skill(skill));
    }

    private UUID of(Battle.Fight f, Building v) {
        for (var e : f.targets.entrySet()) if (e.getValue().wheels == v) return e.getKey();
        throw new AssertionError("no figure of " + v.name);
    }

    private UUID enemy(Battle.Fight f) {
        for (UUID u : f.dummies) if (!f.targets.get(u).ally) return u;
        throw new AssertionError("no enemy");
    }

    /** A flat, empty field round him, so nothing stands in the way. */
    private void flat(Battle.Fight f, int y) {
        for (int x = (int) f.field.getMinX(); x <= f.field.getMaxX(); x++) for (int z = (int) f.field.getMinZ(); z <= f.field.getMaxZ(); z++) {
            world.getBlockAt(x, y - 1, z).setType(Material.STONE);
            for (int k = 0; k < 6; k++) world.getBlockAt(x, y + k, z).setType(Material.AIR);
        }
    }

    /** He steps a block along x, as the server tells it. */
    private boolean step(PlayerMock p, int dx) {
        Location from = p.getLocation().clone(), to = from.clone().add(dx, 0, 0);
        PlayerMoveEvent e = new PlayerMoveEvent(p, from, to);
        plugin.battle.onMove(e);
        if (!e.isCancelled() && plugin.battle.inBattle(p)) p.teleport(to);
        return !e.isCancelled();
    }

    @Test
    void whatTheyTravelWithStandsBehindThemAndNeverActs() {
        PlayerMock p = server.addPlayer("Driver");
        Building car = with("Car", 2), saddle = with("Riding saddle", 2), train = with("Handcar", 2), home = pr.build("Truck", 3, "Truck");
        car.condition = 50;
        Battle.Fight f = fight(p);
        Battle.Target c = f.targets.get(of(f, car)), h = f.targets.get(of(f, saddle));
        assertEquals(90, c.hpMax);
        assertEquals(45, c.hp, "as worn as it is");
        assertTrue(c.ally && c.machine && !c.inFight());
        assertEquals("horses", h.foe, "a horse is its own statblock");
        assertFalse(h.inFight());
        for (Building v : List.of(train, home)) assertTrue(f.targets.values().stream().noneMatch(t -> t.wheels == v), v.name);
        for (Battle.TurnBlock b : plugin.battle.order(f)) for (UUID u : b.who()) assertTrue(f.targets.get(u) == null || f.targets.get(u).wheels == null, "it has no turn");
        assertEquals("Car · 45/90 HP", c.label());
        assertEquals(4, Battle.inTheWayOf(c), "behind a car −40 %");
        Entity e = server.getEntity(of(f, car));
        assertTrue(e.getLocation().distance(p.getLocation()) < 9);
        assertEquals(1, Loot.collect(f, new Random(1)) + 1, "nobody loots their own car");
        assertTrue(plugin.battle.leaveAtEdge(p), "he runs, on foot");
        assertEquals(50, car.condition, 1e-9);
        assertEquals("", car.with, "he left it on the field");
        assertNotNull(car.parked);
    }

    @Test
    void theDriverMovesItWithEverybodyAboardAndTheEdgeTakesThemAll() {
        PlayerMock p = server.addPlayer("Driver"), q = server.addPlayer("Rider");
        q.teleport(p.getLocation());
        skill(p, "Pilot", 50);
        Building car = with("Car", 2);
        Battle.Fight f = fight(p);
        assertTrue(plugin.battle.inBattle(q), "the party");
        UUID on = of(f, car);
        LivingEntity body = (LivingEntity) server.getEntity(on);
        int y = p.getLocation().getBlockY();
        flat(f, y);
        Location mid = new Location(world, f.field.getCenterX(), y, f.field.getCenterZ());
        body.teleport(mid);
        p.teleport(mid.clone().add(20, 0, 0));
        assertTrue(plugin.battle.wheels.board(p, on).startsWith("! nothing to get on"));
        p.teleport(mid.clone().add(1, 0, 0));
        q.teleport(mid.clone().add(0, 0, 2));
        Battle.State s = plugin.battle.state(p), t = plugin.battle.state(q);
        int ap = s.ap;
        assertTrue(plugin.battle.wheels.board(p, on).startsWith("You drive it"));
        assertTrue(s.seat.drives);
        assertEquals(ap - Wheels.BOARD_AP, s.ap);
        assertEquals("You ride with them.", plugin.battle.wheels.board(q, on));
        assertFalse(t.seat.drives);
        assertEquals(List.of(p, q), plugin.battle.wheels.aboard(f, on));
        // six blocks an AP, the others with him; a passenger does not steer
        assertFalse(step(q, 1));
        int before = s.ap, his = t.ap;
        Location was = q.getLocation().clone();
        for (int k = 0; k < 6; k++) assertTrue(step(p, 1), "block " + k);
        assertEquals(before - 1, s.ap, "six blocks for one AP");
        assertEquals(6, body.getLocation().getX() - mid.getX(), 1.6);
        assertEquals(6, q.getLocation().getX() - was.getX(), 1.6, "the passenger came along");
        assertEquals(his, t.ap, "at no AP of his");
        assertTrue(t.seat.jolted, "but he shoots as after a move");
        // the cover, and the speed
        for (int k = 0; k < 3; k++) step(p, 1);
        assertEquals(java.util.Map.of("in Car", -40, "at speed", -17), plugin.battle.wheels.cover(q, t));
        // off the map together
        for (int k = 0; k < 200 && !f.fled.contains(p.getUniqueId()); k++) { s.ap = 10; s.apAtAnchor = 10; plugin.battle.anchor(p, s); step(p, 1); }
        assertTrue(f.fled.containsAll(List.of(p.getUniqueId(), q.getUniqueId())), "both away");
        server.getScheduler().performTicks(2);
        assertFalse(plugin.battle.inBattle(p) || plugin.battle.inBattle(q));
        assertEquals(Vehicles.PARTY, car.with, "and the car with them");
        assertNull(car.parked);
    }

    @Test
    void aShotThatOnlyTheCarStoppedStrikesTheCarAndAWreckThrowsThemOff() {
        PlayerMock p = server.addPlayer("Driver");
        skill(p, "Pilot", 40);
        Building car = with("Car", 2);
        Battle.Fight f = fight(p);
        UUID on = of(f, car);
        p.teleport(server.getEntity(on).getLocation().clone().add(1, 0, 0));
        plugin.battle.wheels.board(p, on);
        Battle.State s = plugin.battle.state(p);
        Battle.Target t = f.targets.get(on);
        assertEquals("", plugin.battle.wheels.stops(p, s, 95, 30, 20), "wide of both");
        assertEquals("", plugin.battle.wheels.stops(p, s, 100, 90, 20), "a 100 always misses");
        String r = plugin.battle.wheels.stops(p, s, 60, 30, 20);
        assertTrue(r.contains("It strikes Car: 15 HP, 75 of 90 left"), r + ": 14 past its plates, by a hand of 40 (the 203rd)");
        assertEquals("it does nothing to it", plugin.battle.wheels.harm(f, on, 5));
        Character c = plugin.character(p);
        int hp = c.hp;
        r = plugin.battle.wheels.harm(f, on, 200);
        assertTrue(r.contains("A WRECK"), r);
        assertNull(s.seat);
        assertTrue(c.hp < hp && c.hp >= hp - Wheels.THROWN);
        assertEquals(2, s.stance(), "on the ground");
        assertTrue(plugin.battle.wheels.near(p, s).isEmpty(), "a wreck takes nobody");
        plugin.battle.stop(p);
        assertEquals(0, car.condition, 1e-9);
        assertNotNull(car.parked);
    }

    @Test
    void aHorseShotUnderHimIsOneLessInTheHerd() {
        PlayerMock p = server.addPlayer("Rider");
        plugin.base.addUnits("Livestock", 3, 2, 2, List.of("Horses"));
        Production.Beast horse = TrainingTest.taught(plugin, "Horses", Training.Task.RIDE);
        Building saddle = with("Riding saddle", 2);
        Battle.Fight f = fight(p);
        UUID on = of(f, saddle);
        p.teleport(server.getEntity(on).getLocation().clone().add(1, 0, 0));
        plugin.battle.wheels.board(p, on);
        Battle.State s = plugin.battle.state(p);
        assertTrue(s.seat.drives, "a horse asks no skill");
        assertTrue(p.getLocation().getY() > server.getEntity(on).getLocation().getY() + 1, "he sits on it");
        assertTrue(plugin.battle.wheels.stops(p, s, 45, 30, 12).contains("Riding saddle"), "a horse has no walls, but it is most of what there is to hit");
        plugin.battle.wheels.harm(f, on, 500);
        plugin.battle.stop(p);
        assertEquals(2, plugin.base.count("Livestock", 3, 2));
        assertNull(Training.byId(plugin.production, horse.id), "the one that was taught");
        assertTrue(saddle.condition < 100 && saddle.parked != null);
    }

    @Test
    void heRunsAnEnemyDownAfterARunUp() {
        PlayerMock p = server.addPlayer("Driver");
        skill(p, "Pilot", 90);
        Building car = with("Car", 2);
        Battle.Fight f = fight(p);
        UUID on = of(f, car), foe = enemy(f);
        int y = p.getLocation().getBlockY();
        flat(f, y);
        Location mid = new Location(world, f.field.getCenterX(), y, f.field.getCenterZ());
        server.getEntity(on).teleport(mid);
        for (UUID u : f.dummies) if (!f.targets.get(u).ally) server.getEntity(u).teleport(mid.clone().add(-15, 0, 9));
        server.getEntity(foe).teleport(mid.clone().add(9, 0, 0));
        p.teleport(mid.clone().add(0.4, 0, 0));
        plugin.battle.wheels.board(p, on);
        Battle.State s = plugin.battle.state(p);
        assertNull(plugin.battle.wheels.ahead(p, s), "no run-up yet");
        for (int k = 0; k < 7; k++) assertTrue(step(p, 1));
        assertEquals(foe, plugin.battle.wheels.ahead(p, s));
        s.ap = 8;
        plugin.battle.anchor(p, s);
        plugin.battle.d100 = () -> 10;
        Battle.Target t = f.targets.get(foe);
        int hp = t.hp;
        String r = plugin.battle.wheels.ram(p);
        assertTrue(r.contains("RUN DOWN"), r);
        assertTrue(t.hp < hp);
        assertTrue(t.down || t.dead);
        assertTrue(t.byParty, "the party's kill");
        assertEquals(5, s.ap);
        assertEquals("! nobody right ahead of you, or no run-up (4 blocks this turn)", plugin.battle.wheels.ram(p));
        // the numbers: half to all of it, by the run-up
        Random rnd = new Random(3);
        for (int k = 0; k < 200; k++) { int n = Wheels.ramDamage(Production.KINDS.get("Car").vehicle, 16, 50, rnd); assertTrue(n >= 20 && n <= 40, "" + n); }
        assertTrue(Wheels.ramDamage(Production.KINDS.get("Car").vehicle, 4, 50, rnd) <= 22);
        for (int k = 0; k < 200; k++) { int n = Wheels.ramDamage(Production.KINDS.get("Car").vehicle, 16, 100, rnd); assertTrue(n >= 28 && n <= 56, "the 202nd, a good driver: " + n); }
        assertEquals(95, Wheels.ramChance(120, 10));
    }

    @Test
    void aTrhacCarriesFourOutOfTheWolvesReach() {
        List<PlayerMock> ps = new ArrayList<>();
        for (int k = 0; k < 3; k++) { PlayerMock q = server.addPlayer("P" + k); if (k > 0) q.teleport(ps.get(0).getLocation()); ps.add(q); }
        skill(ps.get(0), "Biology", 30);
        skill(ps.get(1), "Biology", 80);
        plugin.base.addUnits("Livestock", 3, 3, 1, List.of("Trhač"));
        Building howdah = with("Trhač's howdah", 2);
        Battle.Fight f = fight(ps.get(0));
        UUID on = of(f, howdah);
        Battle.Target t = f.targets.get(on);
        assertEquals("trhac", t.foe);
        for (PlayerMock q : ps) q.teleport(server.getEntity(on).getLocation().clone().add(1, 0, 0));
        assertTrue(plugin.battle.wheels.board(ps.get(0), on).contains("you cannot drive it (Biology 60)"));
        assertTrue(plugin.battle.wheels.board(ps.get(1), on).startsWith("You drive it"));
        plugin.battle.wheels.board(ps.get(2), on);
        assertEquals(ps.get(1), plugin.battle.wheels.aboard(f, on).get(0));
        Battle.State s = plugin.battle.state(ps.get(2));
        assertTrue(ps.get(2).getLocation().getY() - server.getEntity(on).getLocation().getY() > 3);
        // a wolf below bites the beast, not the rider
        LivingEntity wolf = (LivingEntity) world.spawnEntity(server.getEntity(on).getLocation().clone().add(1.5, 0, 0), org.bukkit.entity.EntityType.WOLF);
        Battle.Target w = Arena.target(Arena.FOES.get("wolves"), "Wolf", new Random(1));
        w.minDmg = w.maxDmg = 30;
        String r = plugin.battle.wheels.bitten(ps.get(2), s, wolf, w);
        assertTrue(r.startsWith("Wolf cannot reach you up there and goes for Trhač's howdah: "), r);
        assertTrue(t.hp < t.hpMax);
        // the driver gets off: nobody else can drive it, it stands
        plugin.battle.state(ps.get(1)).ap = 5;
        assertEquals("You get off.", plugin.battle.wheels.leave(ps.get(1)));
        assertTrue(plugin.battle.wheels.aboard(f, on).stream().noneMatch(q -> plugin.battle.state(q).seat.drives));
        assertFalse(step(ps.get(2), 1));
    }

    @Test
    void everyVehicleHasItsPlaceInAFight() {
        for (Production.Kind k : Production.KINDS.values()) {
            if (k.vehicle == null || k.vehicle.rail > 0 || k.till != null && k.vehicle.pace <= 0) continue;
            Production.Drive d = k.vehicle;
            assertTrue(d.pace > 0, k.kind);
            assertTrue(!d.mount.isEmpty() || d.hp > 0, k.kind);
            if (!d.mount.isEmpty()) assertNotNull(Arena.FOES.get(d.mount), k.kind);
            assertTrue(d.cover % 10 == 0 && d.cover <= 60, k.kind);
            if (d.mount.isEmpty()) assertFalse(Wheels.look(d).isEmpty(), k.kind);
            assertTrue(Wheels.seats(d) >= 1);
        }
    }

    /** A whole enemy turn against somebody aboard: the car is in their to-hit, and what it stops strikes it. */
    @Test
    void theEnemiesShootAtWhoSitsInIt() {
        PlayerMock p = server.addPlayer("Driver");
        skill(p, "Pilot", 40);
        Building car = with("Car", 2);
        Battle.Fight f = fight(p);
        UUID on = of(f, car);
        int y = p.getLocation().getBlockY();
        flat(f, y);
        Location mid = new Location(world, f.field.getCenterX(), y, f.field.getCenterZ());
        server.getEntity(on).teleport(mid);
        for (UUID u : f.dummies) if (!f.targets.get(u).ally) server.getEntity(u).teleport(mid.clone().add(8, 0, 1));
        p.teleport(mid.clone().add(1, 0, 0));
        plugin.battle.wheels.board(p, on);
        Battle.State s = plugin.battle.state(p);
        Battle.Target t = f.targets.get(on);
        while (p.nextMessage() != null) { }
        int first = t.hp;
        StringBuilder all = new StringBuilder();
        for (int round = 0; round < 12 && plugin.battle.inBattle(p) && s.seat != null; round++) {
            plugin.character(p).hp = 60;
            plugin.battle.endTurnFor(p);
            for (int k = 0; k < 200 && s.enemyTurn; k++) server.getScheduler().performTicks(5);
            for (String m; (m = p.nextMessage()) != null; ) all.append(m).append('\n');
        }
        String log = all.toString();   // whoever the dice brought: a gun fires, a bow looses an arrow, a knife flies
        if (log.contains(" at you, ") || log.contains("attacks you")) assertTrue(log.contains("-40 in Car") || log.contains("\u221240 in Car"), log);
        else fail("nobody attacked: " + log);
        assertTrue(!log.contains("It strikes Car") || t.hp <= first, log);
    }
}
