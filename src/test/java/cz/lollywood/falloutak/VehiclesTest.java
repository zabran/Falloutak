package cz.lollywood.falloutak;

import cz.lollywood.falloutak.Production.Building;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static cz.lollywood.falloutak.ProductionTest.Crew;
import static cz.lollywood.falloutak.ProductionTest.recipe;
import static cz.lollywood.falloutak.ProductionTest.worker;
import static org.junit.jupiter.api.Assertions.*;

/** TODO 82, the vehicles (Lore `09f` §1-§2): a building that can leave the base, with the party, a caravan, or in the fields. */
class VehiclesTest extends MockGame {
    private Production pr;

    @BeforeEach
    void home() {
        Travel.use(WorldMapTest.fixture());
        Travel.here("Westtown");
        Vehicles.cleared.clear();
        pr = plugin.production;
        pr.buildings.clear();
        plugin.base.pools.clear();
    }

    @AfterEach
    void away() {
        pr.buildings.clear();
        pr.save();
        plugin.base.pools.clear();
        plugin.base.save();
        Vehicles.cleared.clear();
        Travel.scene.clear();
        Travel.ride = null;
        Travel.map = null;
        Travel.file = null;
        Caravans.routes.clear(); Caravans.trips.clear(); Caravans.file = null;
    }

    private Building car() { return build("Car", 2); }

    private Building build(String kind, int tier) { return pr.build(kind, tier, Vehicles.freeName(pr, kind)); }

    private static Character driver(double pilot) {
        Character c = Character.sample("Driver");
        c.points[Rules.skillIndex("Pilot")] += (int) Math.round(pilot - c.skill("Pilot"));
        return c;
    }

    @Test
    void everyVehicleIsBuiltKeptUpAndFasterOnARoad() {
        int n = 0;
        for (Production.Kind k : Production.KINDS.values()) {
            if (k.vehicle == null) continue;
            n++;
            if (k.vehicle.rail > 0) assertEquals(0, k.vehicle.road + k.vehicle.open + k.vehicle.rough, 1e-9, k.kind + " runs nowhere but on rails");
            else assertTrue(k.vehicle.road >= k.vehicle.open && k.vehicle.open >= k.vehicle.rough && k.vehicle.rough > 0, k.kind);
            assertTrue(k.outdoors, k.kind);
            List<Production.Recipe> rs = Production.RECIPES.values().stream().filter(r -> r.builds != null && r.builds.kind.equals(k.kind)).toList();
            assertFalse(rs.isEmpty(), "a way to have a " + k.kind);
            int tier = rs.get(0).builds.tier;
            assertTrue(k.floor(tier) > 0, k.kind);
            Building b = new Building();
            b.kind = k.kind; b.tier = tier;
            assertNotNull(b.upkeepYear(), k.kind + " is kept up");
            assertTrue(b.upkeepNeed() > 0, k.kind);
            if (k.vehicle.motor) assertTrue(k.vehicle.tank > 0 && k.vehicle.per100 > 0 && k.vehicle.seats > 0 && !k.vehicle.fuel.isEmpty(), k.kind);
        }
        assertEquals(19, n);   // the 199th: + a riding saddle, a pack saddle, a horse-drawn car, a Trhač's howdah, wagon train and plough
        assertTrue(recipe("get-an-old-car-running").atStart(), "RULED: the very old cars need only the battery and the fuel");
        assertEquals("Engines without electronics", recipe("convert-a-car").research);
        assertEquals(2, Research.CARDS.get("engines-without-electronics").tier, "an early card");
        assertEquals(540, 100 * Production.KINDS.get("Car").vehicle.tank / Production.KINDS.get("Car").vehicle.per100, 2, "a full tank");
    }

    @Test
    void aBuiltOneStandsAtHomeUnderItsOwnName() {
        Production p = new Production();
        p.build("Workbench", 2, "Bench");
        Base base = new Base(null);
        base.addUnits("Salvage", 2, 1, 60, List.of("Household goods"));
        base.addUnits("Machinery", 2, 1, 4, List.of("Mechanical parts"));
        base.addUnits("Gear and tools", 2, 1, 2);
        Crew c = new Crew(worker("M", "Engineering", 30));
        assertFalse(p.start(p.buildings.get(0), recipe("mend-a-bicycle"), 2, 1, c).startsWith("!"));
        List<String> out = p.advance(24, 0, base, c, 0);
        List<Building> vs = Vehicles.all(p);
        assertEquals(List.of("Bicycle", "Bicycle 2"), vs.stream().map(b -> b.name).toList(), out.toString());
        assertTrue(Vehicles.home(vs.get(0)));
        assertEquals(1, Production.floorOf(vs.get(0)), 1e-9);
    }

    @Test
    void thePartyTakesItWhereItStandsWithAFullTankAndADriver() {
        Building car = car();
        Character d = driver(30), walker = driver(0);
        assertTrue(Vehicles.take(pr, plugin.base, car, List.of(walker)).startsWith("! nobody of you can drive"));
        assertTrue(Vehicles.take(pr, plugin.base, car, List.of(d)).startsWith("! Car has no fuel"));
        plugin.base.addUnits("Fuel", 3, 1, 50);
        String s = Vehicles.take(pr, plugin.base, car, List.of(d, walker));
        assertTrue(s.contains("its tank filled with 35 Fuel (it drives 573 km). Pilot 30: +15 % faster on a road, +30 % off it"), s);
        assertEquals(15, plugin.base.count("Fuel", 3, 0));
        assertEquals("party", car.with);
        Vehicles.Ride r = Vehicles.ride(pr, List.of(d, walker));
        assertTrue(r.rides() && r.motor() && r.heavy());
        assertEquals(350, r.load(), 1e-9);
        assertEquals(25 * 1.15, r.kmh("road", 3.75), 1e-9, "200 km in 8 hours, Pilot 30: +15 %");
        assertFalse(Vehicles.ride(pr, List.of(d, d, d, d, walker)).rides(), "five people, four seats");
        assertEquals(3.75, Vehicles.ride(pr, List.of(d, d, d, d, walker)).kmh("road", 3.75), 1e-9, "then it goes at their pace");
        // left on the map it waits there
        Travel.here("Roadside");
        assertTrue(Vehicles.leave(car).startsWith("Car stays"), Vehicles.where(car));
        assertTrue(Vehicles.where(car).contains("near Roadside"));
        Travel.here("Westtown");
        assertFalse(Vehicles.here(car));
        assertTrue(Vehicles.take(pr, plugin.base, car, List.of(d)).startsWith("! Car does not stand here"));
        Travel.here("Roadside");
        Vehicles.take(pr, plugin.base, car, List.of(d));
        Travel.here("Westtown");
        assertEquals("Car is home.", Vehicles.leave(car));
        assertTrue(Vehicles.home(car));
        car.condition = 0;
        assertTrue(Vehicles.take(pr, plugin.base, car, List.of(d)).contains("is broken"));
    }

    @Test
    void aCartNeedsItsHorseAndItsPeopleWalkBesideIt() {
        Building cart = build("Horse cart", 2), hand = build("Hand cart", 1);
        Character a = driver(0);
        assertTrue(Vehicles.take(pr, plugin.base, cart, List.of(a)).startsWith("! Horse cart needs 1 horse or ox taught to pull (Trained animals), 0 are free"));
        plugin.base.addUnits("Livestock", 3, 2, 1, List.of("Horses"));
        assertEquals(0, Vehicles.horses(pr, plugin.base), "the 200th: nobody has taught it");
        TrainingTest.taught(pr, null, "Horses", Training.Task.DRAW);
        assertEquals(1, Vehicles.horses(pr, plugin.base));
        assertFalse(Vehicles.take(pr, plugin.base, cart, List.of(a)).startsWith("!"));
        assertEquals(0, Vehicles.horses(pr, plugin.base), "it draws the cart now");
        Vehicles.Ride r = Vehicles.ride(pr, List.of(a));
        assertFalse(r.rides());
        assertEquals(3.75, r.kmh("road", 5), 1e-9, "30 km a day, however well they walk");
        assertEquals(1.0, r.kmh("road", 1), 1e-9);
        // the load it takes: nobody overloaded slows the march
        a.carriedKg = 1.5 * a.capacityKg();
        assertTrue(a.loadTier() >= 1);
        assertEquals(Travel.speedFactor(List.of(a)) * 2, Travel.speedFactor(List.of(a), r.load()), 1e-9);
        assertEquals(Travel.speedFactor(List.of(a)), Travel.speedFactor(List.of(a), 0.4 * a.capacityKg()), 1e-9, "still over the limit: half");
        double some = Travel.speedFactor(List.of(a), 0.8 * a.capacityKg());
        assertTrue(some > Travel.speedFactor(List.of(a)) && some < Travel.speedFactor(List.of(a), r.load()), "287: the cart takes a part: a part of the way back to a whole pace");
        assertEquals(150, Vehicles.drive(hand).load, 1e-9);
    }

    @Test
    void itFindsTheRoadAndClearsWhatBlocksIt() {
        WorldMap m = Travel.map;
        Vehicles.Ride r = new Vehicles.Ride(List.of(car()), true, 0);
        r.vs().get(0).fuel = 35;
        java.util.function.ToDoubleFunction<int[]> kmh = c -> m.terrainAt(c[0], c[1]).equals("sea") ? 0 : r.kmh(m.terrainAt(c[0], c[1]), 3);
        List<int[]> way = Vehicles.path(m, 13, 0, 13, 39, kmh, 25, 0);
        assertArrayEquals(new int[]{13, 39}, way.get(way.size() - 1));
        long road = way.stream().filter(c -> Vehicles.ground(m, c[0], c[1]).equals("road")).count();
        assertTrue(road >= way.size() - 2, "row 13 is the road: " + road + " of " + way.size());
        // a sector with a minor road across it is a lane: seven tenths of a main road's speed, whatever grows beside it
        Production.Drive car = Production.KINDS.get("Car").vehicle;
        assertEquals(17.5, Vehicles.kmh(car, "lane"), 1e-9);
        m.road16[9 * m.w + 5] = 3;   // a village road in the fields of the test map, which has only its main one
        int lanes = 0;
        for (int i = 0; i < m.h; i++) for (int j = 0; j < m.w; j++) {
            String g = Vehicles.ground(m, i, j), t = m.terrainAt(i, j);
            if (g.equals("lane")) { lanes++; assertTrue(m.road16[i * m.w + j] > 0 && !t.equals("road") && !t.equals("sea")); } else assertEquals(t, g);
        }
        assertEquals(1, lanes);
        assertTrue(Vehicles.path(m, 20, 5, 28, 5, kmh, 25, 0).isEmpty(), "no way into the sea");
        // the drive is far quicker than the walk, and longer ways round along the road pay
        Travel.Walk w = Travel.drive(r, 2, 3.5, 3.5, 13.5, 20.5, 1, 9, 0, false, false, WorldMapTest.fixed(0.999999));
        Travel.Walk foot = Travel.walk(3.5, 3.5, 13.5, 20.5, 1, 9, 0, true, WorldMapTest.fixed(0.999999));
        assertEquals("arrived", w.why());
        assertEquals(13.5, w.i(), 1e-9);
        assertTrue(w.hours() < foot.hours() / 3, w.hours() + " h against " + foot.hours() + " on foot");
        // a blocked stretch: an hour of work shared, once
        int blocked = 0;
        for (int j = 0; j < m.w; j++) if (Vehicles.blocked(m, 13, j)) blocked++;
        int all = 0, of = 0;
        for (int i = 0; i < 4000; i++) { of++; if (Math.floorMod((i * 0x9E3779B1) >>> 7, Vehicles.BLOCK_OF) == 0) all++; }
        assertEquals(of / (double) Vehicles.BLOCK_OF, all, of / (double) Vehicles.BLOCK_OF * 0.6, "about one in sixty");
        for (int i = 0; i < m.h; i++) for (int j = 0; j < m.w; j++) if (Vehicles.blocked(m, i, j)) {
            Travel.Walk one = Travel.drive(r, 2, i + 0.5, j == 0 ? 1.5 : j - 0.5, i + 0.5, j + 0.5, 1, 9, 0, false, false, WorldMapTest.fixed(0.999999));
            assertEquals(1, Vehicles.lastCleared);
            assertTrue(one.hours() > 0.5, "an hour of work between two");
            assertFalse(Vehicles.blocked(m, i, j), "it stays open");
            return;
        }
        fail("no blocked road on the map (" + blocked + ")");
    }

    @Test
    void theTankRunsDryOnTheWay() {
        Building car = car();
        car.fuel = 0.3;   // 4.6 km
        Vehicles.Ride r = new Vehicles.Ride(List.of(car), true, 0);
        Travel.Walk w = Travel.drive(r, 1, 13.5, 0.5, 13.5, 39.5, 1, 9, 0, false, false, WorldMapTest.fixed(0.999999));
        assertEquals("the tank is empty", w.why());
        assertTrue(w.km() > 3.5 && w.km() <= 4.62, w.km() + " km");
        Vehicles.drove(r, w.km(), w.hours());
        assertTrue(car.fuel < 0.05 && car.fuel >= 0);
        assertEquals(w.hours(), car.ranHours, 1e-9);
    }

    @Test
    void aMotorMeetsFewerByDayButTheKrtekHearsIt() {
        WorldMap.Kind boar = CaravansTest.kind("creature:boar", "Boars"), krtek = CaravansTest.kind("creature:krtek", "A Krtek");
        List<WorldMap.Row> rows = List.of(new WorldMap.Row(boar, 1, 1), new WorldMap.Row(krtek, 1, 0));
        Vehicles.Ride car = new Vehicles.Ride(List.of(car()), true, 0), bike = new Vehicles.Ride(List.of(build("Bicycle", 2)), true, 0);
        assertEquals(1.2, Vehicles.meet(rows, car, 9).get(0).all(), 1e-9, "the morning, 40 % fewer");
        assertEquals(1.4, Vehicles.meet(rows, car, 13).get(0).all(), 1e-9);
        assertEquals(2, Vehicles.meet(rows, car, 23).get(0).all(), 1e-9);
        assertEquals(2, Vehicles.meet(rows, car, 9).get(1).all(), 1e-9, "twice, at any hour");
        assertSame(rows, Vehicles.meet(rows, bike, 9));
        assertSame(rows, Vehicles.meet(rows, null, 9));
        assertEquals(-20, Travel.partyTerm(4, car.loud()), "heard from farther");
        assertEquals(0, Travel.partyTerm(4, bike.loud()));
    }

    private Travel.Met met(String key, boolean people, boolean seen, boolean glimpsed, int difficulty) {
        WorldMap.Kind k = Travel.map.kinds.values().stream().filter(x -> x.key().startsWith(key)).findFirst().orElseThrow();
        Travel.Met m = new Travel.Met(new WorldMap.Encounter(k, "fight", 4), seen, glimpsed);
        m.difficulty = difficulty;
        assertEquals(people, k.people(), k.key());
        return m;
    }

    @Test
    void whoRidesDrivesOnUnlessPeopleBlockTheRoad() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        c.points[Rules.skillIndex("Pilot")] += (int) Math.round(60 - c.skill("Pilot"));
        Building car = car();
        car.with = Vehicles.PARTY;
        car.fuel = 20;
        Travel.scene.add(met("raiders:", true, false, false, 20));
        assertTrue(Vehicles.driveOn(plugin, p).contains("have blocked the road"));
        Travel.scene.clear();
        Travel.scene.add(met("raiders:", true, false, true, 20));   // glimpsed in time
        assertEquals("You drive on and leave them behind.", Vehicles.driveOn(plugin, p));
        assertTrue(Travel.scene.isEmpty());
        Travel.scene.add(met("creature:", false, false, false, 70));   // a beast's ambush: a check, no roll
        assertTrue(Vehicles.driveOn(plugin, p).contains("Pilot 70 to shake them off"));
        Travel.scene.clear();
        Travel.scene.add(met("creature:", false, false, false, 40));
        Travel.menu(plugin, p);
        assertTrue(page().labels().contains("Drive on"), page().labels().toString());
        click("Drive on");
        assertTrue(Travel.scene.isEmpty());
        car.with = "";
        Travel.scene.add(met("raiders:", true, true, true, 20));
        assertEquals("! you are on foot", Vehicles.driveOn(plugin, p));
    }

    @Test
    void theGaragesCrewKeepsThemAll() {
        Production p = new Production();
        Building g = p.build("Garage", 2, "Garage");
        for (String k : List.of("Horse cart", "Bicycle", "Hand cart")) p.build(k, k.equals("Hand cart") ? 1 : 2, k);
        Building cart = p.buildings.get(1), away = p.build("Car", 2, "Car");
        cart.condition = 60;
        away.with = Vehicles.PARTY;
        Base base = new Base(null);
        base.addUnits("Gear and tools", 2, 1, 5);
        base.addUnits("Wood", 2, 1, 100); base.addUnits("Metal", 2, 1, 50); base.addUnits("Fuel", 2, 1, 50); base.addUnits("Machinery", 2, 1, 50); base.addUnits("Wood", 1, 1, 50);
        Crew smith = new Crew(worker("S", "Engineering", 40));
        p.pick(g, smith);
        assertEquals(1, g.crew.size());
        p.advance(24 * 60, 0, base, smith, 0);
        assertEquals(100, cart.condition, 1e-9, "mended");
        for (int i = 1; i <= 3; i++) assertEquals(100, p.buildings.get(i).condition, 1e-9, p.buildings.get(i).name);
        assertTrue(away.condition < 100, "nobody keeps what is away: " + away.condition);
        assertTrue(base.count("Wood", 2, 0) < 100, "its parts out of the store");
        assertNull(Vehicles.needy(p, base));
    }

    /** The 222nd, Marek 12-27: *"500 km makes little sense here, lets go with the 1400 km."* */
    @Test
    void anElectricCarDrives1400KmOnTwentyCellsAndTakesNewOnes() {
        Production p = new Production();
        p.build("Reactor", 4, "Reactor");
        Building e = p.build("Rebuilt electric car", 4, "E");
        Base base = new Base(null);
        assertEquals(20, e.fuel, 1e-9, "built with its twenty");
        assertEquals(1400, Vehicles.range(e), 0.1);
        base.addUnits("Water", 3, 1, 500);
        e.fuel = 5.5;
        p.advance(48, 0, base, new Crew(), 0);
        assertEquals(5.5, e.fuel, 1e-9, "the base's power does not charge it");
        assertEquals(0, Vehicles.refuel(e, base), "none in the store");
        base.addUnits("Power", 3, 1, 30);
        assertEquals(0, Vehicles.refuel(e, base), "a charged battery is no fusion cell");
        base.addUnits("Power", 4, 1, 30);
        assertEquals(14, Vehicles.refuel(e, base), "a new one for each that is spent");
        assertEquals(16, base.count("Power", 4, 0));
        assertEquals(19.5, e.fuel, 1e-9);
        assertTrue(Vehicles.text(e).contains("19 of 20 cells live (1365 km)"), Vehicles.text(e));
        // a caravan's way longer than its cells: the rest of them out of the store
        Character who = new Character();
        who.points[Rules.skillIndex("Pilot")] += (int) Math.round(5 - who.skill("Pilot"));
        assertEquals("has no driver (Pilot 15)", Vehicles.book(p, base, e, who, 2100, "trip:x"));
        who.points[Rules.skillIndex("Pilot")] += 95;
        int need = (int) Math.ceil(2100 * Vehicles.per100(e, who.skill("Pilot")) / 100 - e.fuel - 1e-9);
        assertTrue(need > 0 && need <= 16, "" + need);
        assertNull(Vehicles.book(p, base, e, who, 2100, "trip:x"));
        assertEquals(16 - need, base.count("Power", 4, 0));
        e.with = "";
        e.fuel = 0;
        assertTrue(Vehicles.book(p, base, e, who, 9000, "trip:x").endsWith("fusion microcells for the way"));
    }

    /** The 222nd: *"CS person can make the car automated."* */
    @Test
    void anAutopilotDrivesItWithNobodyAtTheWheel() {
        Building car = pr.build("Car", 2, "Car");
        car.reworks.add(Reworks.AUTOPILOT);
        car.auto = 60;
        plugin.base.addUnits("Fuel", 3, 1, 40);
        assertEquals(60, Vehicles.auto(car), 1e-9);
        assertEquals(60, Vehicles.steer(List.of(car), 20), 1e-9);
        assertEquals(90, Vehicles.steer(List.of(car), 90), 1e-9, "a better driver drives");
        Building second = pr.build("Car", 2, "Second");
        assertEquals(20, Vehicles.steer(List.of(car, second), 20), 1e-9, "somebody drives the other one");
        Character nobody = new Character();
        nobody.points[Rules.skillIndex("Pilot")] += (int) Math.round(5 - nobody.skill("Pilot"));
        assertNull(Vehicles.book(pr, plugin.base, car, nobody, 100, "trip:x"), "a caravan without a driver");
        assertEquals("has no driver (Pilot 15)", Vehicles.book(pr, plugin.base, second, nobody, 100, "trip:x"));
        car.with = "";
        // it comes when it is called, by the clear roads, and goes home
        WorldMap.Place h = Crews.home();
        double[] far = null;
        for (WorldMap.Place q : Travel.map.places) {
            double[] at = {q.i() + 0.5, q.j() + 0.5};
            if (Travel.map.km(at[0], at[1], h.i() + 0.5, h.j() + 0.5) <= 2) continue;
            String said = Vehicles.send(pr, plugin.base, car, at);
            if (said.startsWith("!")) { assertTrue(said.contains("no clear way"), said); continue; }
            assertTrue(said.contains("drives off by itself"), said);
            far = at;
            break;
        }
        assertNotNull(far, "one place of the fixture it can reach");
        assertFalse(Vehicles.home(car));
        assertTrue(Vehicles.where(car).startsWith("on its way to you by itself"), Vehicles.where(car));
        assertTrue(Vehicles.send(pr, plugin.base, car, null).startsWith("!"), "it is under way");
        double left = car.selfLeft;
        assertTrue(Vehicles.advance(pr, left / 2).isEmpty());
        assertEquals(List.of("Car has driven itself to where you called it."), Vehicles.advance(pr, left));
        assertArrayEquals(far, car.parked, 1e-9);
        assertTrue(Vehicles.send(pr, plugin.base, second, far).endsWith("has no autopilot"));
        double fuel = car.fuel;
        assertTrue(Vehicles.send(pr, plugin.base, car, null).contains("drives off by itself"));
        assertTrue(car.fuel < fuel);
        assertEquals(List.of("Car is home: it drove itself."), Vehicles.advance(pr, 100));
        assertTrue(Vehicles.home(car));
        car.parked = far;
        car.fuel = 0;
        assertTrue(Vehicles.send(pr, plugin.base, car, null).contains("has fuel for 0 km"));
    }

    @Test
    void aPloughHalvesTheFieldsWorkAndATractorQuartersIt() {
        Production p = new Production();
        Base base = new Base(null);
        assertEquals(1, Fields.tilth(p, base, 10, true, null), 1e-9);
        Building plough = p.build("Horse plough", 2, "Plough");
        assertEquals(1, Fields.tilth(p, base, 10, true, null), 1e-9, "no horses");
        base.addUnits("Livestock", 3, 2, 2, List.of("Horses"));
        assertEquals(1, Fields.tilth(p, base, 10, true, null), 1e-9, "not taught to pull");
        for (int k = 0; k < 2; k++) TrainingTest.taught(p, null, "Horses", Training.Task.DRAW);
        assertEquals(0.5, Fields.tilth(p, base, 10, true, null), 1e-9);
        assertEquals((600 * 0.5 + 600) / 1200, Fields.tilth(p, base, 1200, true, null), 1e-9, "600 plots a year");
        Building tractor = p.build("Tractor", 2, "Tractor");
        base.addUnits("Fuel", 3, 1, 8);
        List<String> out = new ArrayList<>();
        assertEquals((10 * 0.25 + 10 * 0.5) / 20, Fields.tilth(p, base, 20, false, out), 1e-9, "fuel for ten plots, the horses the rest");
        assertEquals(0, base.count("Fuel", 3, 0));
        assertEquals(10, p.tilled.get(tractor.id));
        assertEquals(10, p.tilled.get(plough.id));
        // a field sown behind it asks for half the hours
        Travel.season = 1;
        p.ground = "light";
        p.build("Granary", 2, "Granary");
        Building f = p.build("Field", 2, "Field");
        f.units = 10;
        base.addUnits("Seeds", 2, 1, 10);
        base.addUnits("Gear and tools", 2, 1, 5);
        Crew farmer = new Crew(worker("F", "Biology", 15));
        p.start(f, recipe("field-potatoes"), 1, 1, farmer);
        p.advance(24, 0, base, farmer, 0);
        assertEquals(0.5, f.job.tilth, 1e-9);
        assertEquals(205, Production.need(f, recipe("field-potatoes"), List.of()), 1e-9);
        out = p.advance(130 * 24, 24, base, farmer, 0);
        assertTrue(out.stream().anyMatch(s -> s.contains("3000 Food II R1")), "the harvest itself is the same: " + out);
    }

    /** RULED round 3: *"Fuel - this sounds cool."* (found fuel falls a tier with the years: petrol in ~1, diesel in ~2.5). */
    @Test
    void preWarFuelGoesStale() {
        Production p = new Production();
        Base base = new Base(null);
        base.addUnits("Fuel", 3, 2, 600);
        base.addUnits("Fuel", 3, 1, 600);
        for (int d = 0; d < 60; d++) p.advance(24, d * 24.0, base, new Crew(), 0);
        assertEquals(600 * Math.exp(-59.0 / Production.STALE_DAYS), base.count("Fuel", 3, 2), 2, "a tenth in two months");
        assertEquals(600, base.count("Fuel", 3, 1), "what the base makes stays");
        assertEquals(600 - base.count("Fuel", 3, 2), base.count("Fuel", 2, 1), "stale: for the lamp and the stove");
        base.addUnits("Livestock", 3, 2, 1);
        assertEquals(0, new Production().staleCarry, 1e-9);
    }

    // ------------------------------------------------------------------ the caravans
    private Caravans.Route route(int people) throws Exception {
        Travel.weather = "clear"; Travel.weatherSet = true;
        plugin.barter.store.markets.clear();
        Population pop = plugin.roster.pop;
        pop.people.clear(); pop.groups.clear();
        Population.Group g = new Population.Group();
        g.name = "Traders";
        pop.groups.add(g);
        for (int k = 1; k <= 4; k++) {
            Population.Person q = new Population.Person();
            q.name = "Trader" + k; q.group = "Traders"; q.activity = "Idling"; q.hp = 30; q.hpMax = 30;
            pop.people.add(q);
        }
        Character sb = Character.sample("Traders");
        sb.points[Rules.skillIndex("Pilot")] += (int) Math.round(30 - sb.skill("Pilot"));
        plugin.store.saveNpc("Traders", sb);
        Caravans.create(plugin, "Run", "Traders", List.of("Roadside"), people, 0, 1);
        return Caravans.routes.get(Caravans.routes.size() - 1);
    }

    @Test
    void aCaravanRidesCarriesMoreAndLeavesRaidersBehind() throws Exception {
        Caravans.Route r = route(3);
        int foot = Caravans.days(r);
        Building car = car(), cart = build("Horse cart", 2);
        r.vehicles.addAll(List.of(car.id));
        assertEquals(1 / (0.75 / 200 + 0.25 / 80), Caravans.kmDay(Caravans.vehicles(r), 3, 0), 1e-9);
        assertEquals(Caravans.DAY_KM, Caravans.kmDay(Caravans.vehicles(r), 5, 0), 1e-9, "five people, four seats");
        assertEquals(Caravans.DAY_KM, Caravans.kmDay(Caravans.vehicles(r), 3, 1), 1e-9, "a pack animal walks");
        assertTrue(Caravans.days(r) <= foot);
        String said = Caravans.setOut(plugin, r);
        assertTrue(said.contains("Car stays: it lacks 2 Fuel for the way"), said);
        assertEquals("", car.with);
        Caravans.trips.clear();
        for (Population.Person q : plugin.roster.pop.people) q.activity = "Idling";
        plugin.base.addUnits("Fuel", 3, 1, 10);
        TrainingTest.taught(plugin, "Horses", Training.Task.DRAW);
        said = Caravans.setOut(plugin, r);
        Caravans.Trip t = Caravans.trips.get(0);
        assertTrue(said.contains(", Car"), said);
        assertEquals("trip:" + r.id, car.with);
        assertEquals(3 * Kit.room(plugin, r.group, null, 1) + 350, Caravans.capacity(t), 1e-9);
        assertTrue(t.kmDay > 100);
        assertEquals(24 * Travel.map.km(t.fi, t.fj, t.ti, t.tj) / t.kmDay, t.legHours, 1e-6);
        assertEquals(8, plugin.base.count("Fuel", 3, 0), "the fuel for the whole way");
        // past the raiders unless they stand across the road; from beasts always
        WorldMap.Encounter raid = new WorldMap.Encounter(Travel.map.kinds.get("raiders:pond"), "fight", 6), boar = new WorldMap.Encounter(Travel.map.kinds.get("creature:boar"), "fight", 3);
        assertTrue(t.pilot > 0 && Caravans.outruns(t, raid, WorldMapTest.fixed(0.49)));
        assertFalse(Caravans.outruns(t, raid, WorldMapTest.fixed(0.1)), "a road block");
        assertTrue(Caravans.outruns(t, boar, WorldMapTest.fixed(0.1)));
        assertEquals(2, Caravans.tollBeasts(t), "a motor's toll is two animals'");
        // home: the car is ours again
        Caravans.home(plugin, t);
        assertTrue(Vehicles.home(car));
        // lost on the road: gone with it
        car.with = "trip:x";
        t.vehicles.add(car.id);
        Caravans.unboard(t, true);
        assertFalse(pr.buildings.contains(car));
        assertTrue(pr.buildings.contains(cart));
    }

    @Test
    void aCartCarriesForThoseWhoWalk() throws Exception {
        Caravans.Route r = route(2);
        Building cart = build("Covered wagon", 2);
        r.vehicles.add(cart.id);
        String said = Caravans.setOut(plugin, r);
        assertTrue(said.contains("Covered wagon stays: it has no horses taught to pull"), said);
        Caravans.trips.clear();
        for (Population.Person q : plugin.roster.pop.people) q.activity = "Idling";
        for (int k = 0; k < 2; k++) TrainingTest.taught(plugin, "Horses", Training.Task.DRAW);
        Caravans.setOut(plugin, r);
        Caravans.Trip t = Caravans.trips.get(0);
        assertEquals(2 * Kit.room(plugin, r.group, null, 1) + 1000, Caravans.capacity(t), 1e-9);
        assertEquals(Caravans.DAY_KM, t.kmDay, 1e-9);
        assertEquals(2, Caravans.beasts(t), "the horses eat");
        assertFalse(Caravans.outruns(t, new WorldMap.Encounter(Travel.map.kinds.get("creature:boar"), "fight", 3), new Random(1)));
    }

    // ------------------------------------------------------------------ the railway (the 37th: *"rail must be fixed and maintaned"*)
    private static void lines() { Rails.lines = java.util.Map.of("The test line", List.of("Westtown", "Nowhere", "Roadside", "Deep Wood")); }

    @Test
    void aSectionIsMendedWithRailsFromTheStoreAndWearsAgain() {
        lines();
        List<Rails.Section> all = Rails.sections();
        assertEquals(List.of("Westtown|Roadside", "Roadside|Deep Wood"), all.stream().map(Rails.Section::key).toList(), "a town not on the map is passed over");
        Rails.Section s = all.get(0);
        assertEquals(0, Rails.state(s), 1e-9);
        assertTrue(Rails.way("Westtown", "Roadside").isEmpty());
        double work = Rails.HOURS_KM * s.km();
        plugin.base.addUnits("Metal", 2, 1, 5);
        plugin.base.addUnits("Wood", 2, 1, 14);
        assertEquals(10, Rails.mend(s, 10, plugin.base), 1e-9, "the first rails");
        assertEquals(0, Rails.mend(s, work, plugin.base), 1e-9, "no sleepers in the store: no work done");
        plugin.base.addUnits("Metal", 2, 1, 2000);
        plugin.base.addUnits("Wood", 2, 1, 5000);
        int m = plugin.base.count("Metal", 2, 0);
        assertEquals(0.6 * work, Rails.mend(s, 0.6 * work, plugin.base), 1e-6);
        assertEquals(0.6 * s.km() * Rails.METAL_KM, m - plugin.base.count("Metal", 2, 0), 2);
        assertTrue(Rails.open(s));
        assertEquals(1, Rails.way("Westtown", "Roadside").size());
        assertTrue(Rails.way("Westtown", "Deep Wood").isEmpty(), "the next section is dead yet");
        Rails.mended.put(all.get(1).key(), 100.0);
        assertEquals(2, Rails.way("Deep Wood", "Westtown").size());
        Rails.wear(365);
        assertEquals(88, Rails.state(all.get(1)), 1e-9);
        assertFalse(Rails.open(s), "a year without a crew: under 60 %");
        // the Czech lines: neighbours by their towns, the company's own always open
        assertTrue(Rails.LINES.get("Brno - Jihlava").contains("Okříšky"));
        assertEquals(100, Rails.state(new Rails.Section(Rails.COMPANY, "Obrataň", "Nová Bystřice")), 1e-9);
    }

    @Test
    void aCrewMendsItAndATrainRunsOnIt() throws Exception {
        lines();
        Travel.map.kinds.clear();   // a quiet land
        Caravans.Route r = route(3);
        Rails.Section s = Rails.sections().get(0);
        plugin.base.addUnits("Metal", 2, 1, 5000);
        plugin.base.addUnits("Wood", 2, 1, 9000);
        String said = Crews.send(plugin, "Traders", 4, "Westtown", Rails.WORK + s.key(), 14);
        assertTrue(said.contains("to mend the railway Westtown - Roadside for 14 days"), said);
        Crews.advance(plugin, 24 * 14 + 1, new Random(1));
        double pace = Society.pace(plugin.roster.pop.group("Traders"), plugin.roster.pop.worldHours);   // their mood's
        assertEquals(pace * 100 * 4 * 8 * 14 / (Rails.HOURS_KM * s.km()), Rails.state(s), 2.5, "four people, 8 hours a day, 14 days: " + Rails.text(s));
        Crews.crews.clear();
        for (Population.Person q : plugin.roster.pop.people) q.activity = "Idling";
        // the caravan's own handcar, only where the whole way is mended
        Building hand = build("Handcar", 2), car = car();
        r.vehicles.addAll(List.of(hand.id, car.id));
        Rails.mended.put(s.key(), 10.0);
        assertTrue(Caravans.setOut(plugin, r).contains("Handcar stays: no mended railway all the way"));
        Caravans.trips.clear();
        car.with = "";
        for (Population.Person q : plugin.roster.pop.people) q.activity = "Idling";
        Rails.mended.put(s.key(), 90.0);
        said = Caravans.setOut(plugin, r);
        assertTrue(said.contains(", Handcar") && said.contains("Car stays: the others go by rail"), said);
        Caravans.Trip t = Caravans.trips.get(0);
        assertEquals(50, t.kmDay, 1e-9);
        assertEquals(24 * s.km() / 50, t.legHours, 1e-6);
        assertEquals(3 * Kit.room(plugin, r.group, null, 1) + 1000, Caravans.capacity(t), 1e-9);
        Caravans.home(plugin, t);
        // the party on it: from town to town, nowhere else
        Vehicles.Ride ride = new Vehicles.Ride(List.of(hand), true, 0);
        WorldMap.Place a = Travel.map.place("Westtown"), b = Travel.map.place("Roadside");
        Travel.Walk w = Travel.drive(ride, 2, a.i() + 0.5, a.j() + 0.5, b.i() + 0.5, b.j() + 0.5, 1, 9, 0, false, false, WorldMapTest.fixed(0.999999));
        assertEquals("arrived", w.why());
        assertEquals(s.km() / 6.25, w.hours(), 1e-6, "50 km in 8 hours");
        assertEquals("no rails", Travel.drive(ride, 2, a.i() + 0.5, a.j() + 0.5, 20.5, 35.5, 1, 9, 0, false, false, WorldMapTest.fixed(0.999999)).why());
        plugin.base.addUnits("Fuel", 3, 1, 40);
        Vehicles.take(pr, plugin.base, hand, List.of(driver(30)));
        assertTrue(Vehicles.take(pr, plugin.base, car, List.of(driver(30), driver(0))).contains("runs on rails"));
    }

    @Test
    void theCompanysTrainCarriesACaravanForAFare() throws Exception {
        Rails.lines = java.util.Map.of(Rails.COMPANY, List.of("Westtown", "Roadside"));
        Caravans.Route r = route(2);
        r.purse = 500;
        Caravans.setOut(plugin, r);
        Caravans.Trip t = Caravans.trips.get(0);
        assertTrue(t.boat, "carried, its guards aboard: " + t.log);
        assertTrue(t.log.stream().anyMatch(x -> x.startsWith("by the Narrow-Gauge's train from Westtown to Roadside")), t.log.toString());
        assertEquals(24 * Rails.sections().get(0).km() / Rails.COMPANY_KM, t.legHours, 1e-6);
        assertTrue(t.fares > 0 && t.purse == 500 - t.fares);
        Rails.page(player());
        assertTrue(page().text().contains("the Narrow-Gauge's, its trains run"), page().text());
        assertFalse(page().labels().stream().anyMatch(l -> l.startsWith("Mend")), "nobody mends the company's line for it");
    }

    /** TODO 82's rest: what room its train has left others fill for a fare; two trains on one line pass each other at a station. */
    @Test
    void othersGoodsOnOurTrainForAFareAndTwoTrainsOnOneLine() throws Exception {
        lines();
        Travel.map.kinds.clear();
        Rails.sent.clear();
        Rails.Section s = Rails.sections().get(0);
        Rails.mended.put(s.key(), 100.0);
        double all = Rails.freight("Westtown", "Roadside"), back = Rails.freight("Roadside", "Westtown");
        assertTrue(all >= 0 && back >= 0);
        Barter.LANDS.put("Westtown", new java.util.HashMap<>(java.util.Map.of(Roads.ROAD + "Food", 0.5)));
        Barter.LANDS.put("Roadside", new java.util.HashMap<>(java.util.Map.of(Roads.ROAD + "Food", -0.5)));
        all = Rails.freight("Westtown", "Roadside");
        assertTrue(all >= 0.5 * Barter.size("Roadside", "Food") / Barter.MARKET_WEEKS / Talks.valueD("Food", 2, 1) * Items.unitKg("Food", 2) - 1e-6, "what they lack: " + all);
        assertEquals(Math.min(300, all), Rails.load("Westtown", "Roadside", 300), 1e-6);
        assertEquals(all - Math.min(300, all) < Rails.LEAST_KG ? 0 : all - 300, Rails.load("Westtown", "Roadside", 1e9), 1e-6, "the rest of the week's");
        assertEquals(0, Rails.load("Westtown", "Roadside", 1e9), 1e-9, "until the next week");
        Rails.sent.clear();
        Caravans.Route r = route(3);
        r.vehicles.add(build("Handcar", 2).id);
        Caravans.setOut(plugin, r);
        Caravans.Trip t = Caravans.trips.get(0);
        assertEquals("Westtown", t.railFrom);
        assertEquals(24 * s.km() / 50, t.legHours, 1e-6, "nobody comes the other way");
        assertTrue(t.freight >= Rails.LEAST_KG && t.freight <= Caravans.capacity(t) - Caravans.kg(t.cargo) + 1e-6, "others' goods: " + t.freight);
        Caravans.Trip x = new Caravans.Trip();
        x.path = List.of("Westtown");
        x.railFrom = "Roadside";
        Caravans.trips.add(x);
        assertEquals(1, Rails.meets(t, "Westtown", "Roadside"), "one comes the other way");
        x.path = List.of("Roadside");
        x.railFrom = "Westtown";
        assertEquals(0, Rails.meets(t, "Westtown", "Roadside"), "one goes the same way");
        Caravans.trips.remove(x);
        int pay = Rails.fare(t.freight, s.km());
        Caravans.advance(plugin, t.legHours + 0.01, new Random(1));
        assertTrue(pay > 0 && t.log.stream().anyMatch(l -> l.startsWith("brought ") && l.contains(" t of others' goods from Westtown to Roadside")), t.log.toString());
        assertTrue(t.income >= pay);
    }

    /** What a player sees: one page of vehicles, the travel menu's take and leave, a route's vehicles, a drive. */
    @Test
    void thePagesAndADrive() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        c.points[Rules.skillIndex("Pilot")] += (int) Math.round(40 - c.skill("Pilot"));
        Building car = car();
        plugin.base.addUnits("Fuel", 3, 1, 40);
        Works.main(p);
        assertFalse(page().labels().contains("Car"));
        click("Vehicles (1)");
        assertTrue(page().text().contains("Car: at home, condition 100 %, 0 of 35 Fuel in the tank (0 km). 200 km a day on a road, 80 in the open, 20 in forest or ruins, 4 people, 350 kg, 6.5 Fuel III a 100 km, Pilot 15."), page().text());
        assertTrue(page().text().contains("No garage"), page().text());
        Travel.menu(plugin, p);
        click("Take a vehicle");
        click("Car");
        assertTrue(page().text().contains("With you: Car (585 km left); you ride."), page().text());
        String s = Travel.go(plugin, p, "Roadside", false, WorldMapTest.fixed(0.999999));
        assertTrue(s.contains("Arrived."), s);
        assertTrue(car.fuel < 35 && car.fuel > 33, "about 10 km: " + car.fuel);
        assertTrue(car.ranHours > 0 && car.ranHours < 2);
        assertFalse(c.walking);
        Travel.menu(plugin, p);
        click("Leave Car here");
        assertTrue(Vehicles.where(car).contains("Roadside"));
    }

    /** The 199th: *"We have horses, cattle and Trhač would be seriously great here."* */
    @Test
    void aHorseAnOxAndATrhacCarryAndDraw() {
        Base base = plugin.base;
        Building saddle = build("Riding saddle", 2), pack = build("Pack saddle", 1), howdah = build("Trhač's howdah", 2), buggy = build("Horse-drawn car", 2);
        Character rider = driver(0);
        assertTrue(Vehicles.take(pr, base, saddle, List.of(rider)).contains("1 horse or ox taught to be ridden (Trained animals), 0 are free"));
        for (int k = 0; k < 2; k++) TrainingTest.taught(plugin, "Cattle", TrainingTest.WORK);
        assertTrue(Vehicles.oxen(pr));
        assertEquals("Biology", Vehicles.skill(Vehicles.drive(saddle)));
        assertEquals("Pilot", Vehicles.skill(Vehicles.drive(build("Bicycle", 2))));
        assertFalse(Vehicles.take(pr, base, saddle, List.of(rider)).startsWith("!"));
        Vehicles.Ride r = Vehicles.ride(pr, List.of(rider));
        assertTrue(r.rides());
        assertTrue(r.beasts());
        assertEquals((rider.skill("Pilot") + rider.skill("Biology")) / 2, r.pilot(), 1e-9, "the 204th: half each");
        assertFalse(r.heavy(), "a rider steps round what blocks a road");
        double ox = r.kmh("road", 4);
        assertEquals(50 / 8.0 * 0.5, ox, 1e-9, "a ridden ox");
        TrainingTest.taught(plugin, "Horses", TrainingTest.WORK);
        assertEquals(50 / 8.0, r.kmh("road", 4), 1e-9, "a horse");
        assertTrue(r.kmh("forest", 4) > Vehicles.kmh(Vehicles.drive(buggy), "forest") * 3, "off the road a rider, not a cart");
        assertEquals(2, Vehicles.horses(pr, base), "one of three is out");
        assertFalse(Vehicles.take(pr, base, pack, List.of(rider)).startsWith("!"));
        assertEquals(1, Vehicles.horses(pr, base));
        assertEquals(130, Vehicles.ride(pr, List.of(rider)).load(), 1e-9, "the saddlebags and the pack");
        // the Trhač: a beast of its own row and its own driver
        assertTrue(Vehicles.take(pr, base, howdah, List.of(rider)).contains("a tamed Trhač taught to be ridden (Trained animals), 0 are free"));
        TrainingTest.taught(plugin, "Trhač", TrainingTest.WORK);
        Character tamer = driver(0);
        tamer.points[Rules.skillIndex("Biology")] += (int) Math.round(170 - tamer.skill("Biology"));
        Character lout = driver(0);
        lout.points[Rules.skillIndex("Biology")] += (int) Math.round(20 - lout.skill("Biology"));
        assertTrue(Vehicles.take(pr, base, howdah, List.of(lout)).contains("Biology 60"));
        for (Building b : List.of(saddle, pack)) b.with = "";
        assertFalse(Vehicles.take(pr, base, howdah, List.of(tamer, lout)).startsWith("!"));
        assertEquals(0, Vehicles.free(pr, base, Vehicles.TRHAC, Training.Task.DRAW));
        Vehicles.Ride t = Vehicles.ride(pr, List.of(tamer, lout));
        assertTrue(t.rides());
        assertEquals(30 / 8.0, t.kmh("forest", 2), 1e-9, "it breaks its own way through a forest");
        assertEquals(3, Vehicles.horses(pr, base), "no horse out");
        List<WorldMap.Row> rows = List.of(new WorldMap.Row(CaravansTest.kind("creature:wolves", "Wolves"), 1, 1), new WorldMap.Row(CaravansTest.kind("raiders:", "Raiders"), 1, 1));
        List<WorldMap.Row> met = Vehicles.meet(rows, t, 8);
        assertEquals(0.5, met.get(0).fight(), 1e-9, "the wild beasts give it a wide berth");
        assertEquals(1, met.get(1).fight(), 1e-9);
        // its plough
        howdah.with = "";
        build("Trhač's plough", 2);
        assertEquals(0.35, Fields.tilth(pr, base, 100, true, null), 1e-9);
        // and it serves a caravan's people as a mount serves one
        assertEquals(20, Caravans.kmDay(List.of(saddle), 2, 0), 1e-9, "one walks");
        assertTrue(Caravans.kmDay(List.of(saddle), 1, 0) > 45);
        assertTrue(Caravans.outruns(List.of(saddle), true, new WorldMap.Encounter(CaravansTest.kind("raiders:", "Raiders"), "fight", 3), WorldMapTest.fixed(0.4), 50));
        assertFalse(Caravans.outruns(List.of(saddle), true, new WorldMap.Encounter(new WorldMap.Kind("creature:wolves", "Wolves", 1, 1, 1, new double[]{1, 1, 1, 1}, "sight", 5, 1, 10, 0), "fight", 3), WorldMapTest.fixed(0.4), 50), "a wolf runs as fast");
        assertFalse(Caravans.outruns(List.of(saddle), false, new WorldMap.Encounter(CaravansTest.kind("raiders:", "Raiders"), "fight", 3), WorldMapTest.fixed(0.4), 50));
    }

    /** The 199th: *""One garage" - please add tiers with bonuses."* */
    @Test
    void aBetterGarageMendsFasterWithFewerPartsAndTunesTheMotors() {
        Base base = plugin.base;
        base.addUnits("Gear and tools", 2, 1, 50);
        for (String t : List.of("Machinery", "Fuel", "Power", "Metal", "Wood")) base.addUnits(t, 2, 1, 500);
        double[] hours = new double[5];
        int[] parts = new int[5];
        for (int tier = 1; tier <= 4; tier++) {
            pr.buildings.clear();
            Building g = build("Garage", tier), car = build("Car", 2), saddle = build("Riding saddle", 2);
            saddle.condition = car.condition = 50;
            Building first = Vehicles.needy(pr, base, tier);
            assertEquals(tier == 1 ? saddle : car, tier == 1 ? first : car);
            if (tier == 1) { saddle.condition = 100; saddle.upkeepDone = 1000; assertNull(Vehicles.needy(pr, base, 1), "a lean-to leaves the motors alone"); }
            car.condition = 0;
            car.upkeepDone = 1000;   // no upkeep due: the hour goes into the repair
            Vehicles.tend(pr, car, 1, base, g);
            hours[tier] = car.condition;
            int before = base.count("Machinery", 2, 0);
            car.upkeepDone = -1000;
            for (int k = 0; k < 40; k++) { Production.dueParts(car); car.upkeepDone = -1000; Vehicles.tend(pr, car, 0.01, base, g); }
            parts[tier] = before - base.count("Machinery", 2, 0);
            assertEquals(tier, Vehicles.garage(pr));
        }
        assertEquals(0.5, hours[1] / hours[2], 1e-9);
        assertEquals(1.5, hours[3] / hours[2], 1e-9);
        assertEquals(2.5, hours[4] / hours[2], 1e-9);
        assertEquals(0.8, parts[3] / (double) parts[2], 0.06, parts[3] + " of " + parts[2]);
        assertEquals(0.6, parts[4] / (double) parts[2], 0.06, parts[4] + " of " + parts[2]);
        // the tuning goes with the vehicle
        Building car = pr.buildings.stream().filter(b -> b.kind.equals("Car")).findFirst().orElseThrow();
        car.condition = 100;
        base.addUnits("Fuel", 3, 1, 100);
        assertFalse(Vehicles.take(pr, base, car, List.of(driver(50))).startsWith("!"));
        assertEquals(4, car.tuned);
        assertEquals(6.5 * 0.8, Vehicles.per100(car), 1e-9);
        assertEquals(100 * car.fuel / 5.2, Vehicles.range(car), 1e-6);
        assertEquals(200 / 8.0 * 1.25 * 1.1, Vehicles.ride(pr, List.of(driver(50))).kmh("road", 4), 1e-9);
        assertTrue(Vehicles.shopText(1).contains("Tier II would give") && Vehicles.shopText(1).contains("no motors"), Vehicles.shopText(1));
        assertTrue(Vehicles.shopText(4).contains("10 % faster") && !Vehicles.shopText(4).contains("would"), Vehicles.shopText(4));
        assertEquals("Robotic garage", recipe("equip-a-robotic-garage").research);
        assertTrue(recipe("put-up-a-cart-lean-to").atStart());
    }
}
