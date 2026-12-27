package cz.lollywood.falloutak;

import cz.lollywood.falloutak.Production.Building;
import cz.lollywood.falloutak.Production.Drive;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** The 200th, Marek 12-23: *"vehical re-works/tunning? changing used fuel system, adding plating, installing machine gun on it etc."* ({@link Reworks}), *"please build the
 *  mounted guns. For raiders, vehicals should be very rare"* ({@link Motors}); Lore `09f` §1. */
class ReworksTest extends MockGame {
    private Random dice;

    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); dice = Motors.dice; }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); Motors.dice = dice; }

    private Building garage(int tier) { return plugin.production.build("Garage", tier, "Garage"); }

    private Building car() { return plugin.production.build("Car", 2, "Car"); }

    private void store(Map<String, Integer> parts) { parts.forEach((k, n) -> plugin.base.addUnits(k.substring(0, k.indexOf('|')), Integer.parseInt(k.substring(k.indexOf('|') + 1)), 1, n, List.of())); }

    /** Straight onto it, as the garage's crew would. */
    private void fit(Building b, String... names) { for (String n : names) { b.rework = n; Reworks.done(b); } }

    @Test
    void anotherFuelAnotherBill() {
        Building b = car();
        Drive car = Vehicles.drive(b);
        assertSame(b.kind().vehicle, car, "as its kind until somebody works on it");
        fit(b, "Wood-gas generator");
        Drive wood = Vehicles.drive(b), kind = Production.KINDS.get("Wood-gas car").vehicle;
        assertEquals(1, wood.fuel_tier);
        assertEquals(kind.per100, wood.per100, 1e-9, "the wood-gas car's firewood");
        assertEquals(kind.road, wood.road, 1e-9);
        assertEquals(kind.load, wood.load, 1e-9);
        assertEquals(kind.pilot, wood.pilot);
        assertEquals(300, 100 * wood.tank / wood.per100, 1e-9, "a hopper for 300 km");
        b.fuel = 50;
        b.rework = "Spirit carburettor";
        assertTrue(Reworks.done(b).contains("in place of Wood-gas generator"));
        assertEquals(List.of("Spirit carburettor"), b.reworks, "one fuel at a time");
        assertEquals(0, b.fuel, 1e-9, "the wood is out of it");
        assertEquals(2, Vehicles.drive(b).fuel_tier);
        assertEquals(6.5 * 1.6, Vehicles.drive(b).per100, 1e-9);
        fit(b, "Electric drive");
        assertTrue(Vehicles.cells(Vehicles.drive(b)));
        assertEquals(Production.KINDS.get("Rebuilt electric car").vehicle.per100, Vehicles.drive(b).per100, 1e-3, "the electric car's 20 cells for 1 400 km");
        assertEquals(1400, 100 * Vehicles.drive(b).tank / Vehicles.drive(b).per100, 1e-6);
        assertEquals(20, b.fuel, 1e-9, "its new cells are live");
        assertEquals(6.5, b.kind().vehicle.per100, 1e-9, "its kind stays what it was");
        assertEquals("Fuel", b.kind().vehicle.fuel);
    }

    @Test
    void platesStopMoreAndWeighMore() {
        Building b = car();
        Drive bare = b.kind().vehicle;
        fit(b, "Thick boards");
        assertEquals(bare.cover + 15, Vehicles.drive(b).cover);
        assertEquals(bare.dt, Vehicles.drive(b).dt, "boards hide you, they stop no bullet");
        fit(b, "Steel plates");
        Drive steel = Vehicles.drive(b);
        assertEquals(List.of("Steel plates"), b.reworks);
        assertEquals(bare.dt + 9, steel.dt);
        assertEquals((int) Math.round(bare.hp * 1.6), steel.hp);
        assertEquals(bare.load - 250, steel.load, 1e-9);
        assertTrue(steel.road < bare.road && steel.pace < bare.pace && steel.per100 > bare.per100);
        fit(b, "Second tank");
        assertEquals("it could not carry the weight", Reworks.refused(plugin.production, plugin.base, b, Reworks.ALL.get("Wood-gas generator"), 999, 0));
        // every one of them: something to show, nothing broken
        for (Reworks.Rework r : Reworks.ALL.values()) for (String kind : List.of("Car", "Truck", "Tractor", "Horse cart", "Horse-drawn car", "Trhač's howdah", "Rebuilt electric car", "Covered wagon")) {
            Building x = new Building();
            x.kind = kind;
            if (!Reworks.fits(x, r)) continue;
            Drive d = Reworks.with(x, r);
            assertTrue(d.pace > 0 && d.road >= 0 && d.per100 >= 0 && d.cover <= Reworks.COVER_MOST && d.hp >= x.kind().vehicle.hp, r.name() + " on a " + kind);
            assertFalse(Reworks.change(x.kind().vehicle, d).isEmpty() && !r.slot().equals("gun"), r.name());
        }
        Building saddle = new Building();
        saddle.kind = "Riding saddle";
        assertTrue(Reworks.ALL.values().stream().noneMatch(r -> r.fits().test(saddle.kind().vehicle)), "nobody plates a horse");
    }

    @Test
    void theGaragesCrewDoesItWithPartsOutOfTheStore() {
        Production p = plugin.production;
        Building b = car();
        Reworks.Rework r = Reworks.ALL.get("Ram bar");
        assertEquals("it takes a garage of Tier II", Reworks.refused(p, plugin.base, b, r, 99, 0));
        Building g = garage(2);
        assertEquals("Tuning 20 < 35", Reworks.refused(p, plugin.base, b, r, 20, 0));
        assertEquals("the store has 0 of 45 Metal II", Reworks.refused(p, plugin.base, b, r, 99, 0));
        store(Reworks.parts(r, b));
        assertTrue(Reworks.order(p, plugin.base, b, r, 35, 0).startsWith("Ram bar for Car: 12"));
        assertEquals(0, plugin.base.count("Metal", 2, 0), "the parts are out of the store");
        assertTrue(Reworks.order(p, plugin.base, b, Reworks.ALL.get("Second tank"), 99, 0).startsWith("! the garage works on it"));
        List<String> out = new ArrayList<>();
        for (int h = 0; h < 11; h++) assertTrue(Reworks.work(p, g, 1, out));
        assertTrue(b.reworks.isEmpty());
        Reworks.work(p, g, 1, out);
        assertEquals(List.of("Car: Ram bar fitted."), out);
        assertFalse(Reworks.work(p, g, 1, out), "nothing more to do: the crew goes on to its job");
        assertEquals(b.kind().vehicle.ram + 25, Vehicles.drive(b).ram);
        assertTrue(Reworks.off(p, plugin.base, b, "Ram bar").contains("half its parts"));
        assertEquals(22, plugin.base.count("Metal", 2, 0));
        assertSame(b.kind().vehicle, Vehicles.drive(b));
        // a truck takes twice the plates, a better garage works faster
        Building truck = p.build("Truck", 3, "Truck");
        assertEquals(240, Reworks.parts(Reworks.ALL.get("Sheet metal"), truck).get("Metal|2"));
        g.tier = 4;
        truck.rework = "Sheet metal";
        truck.reworkLeft = 5;
        for (int h = 0; h < 2; h++) Reworks.work(p, g, 1, out);
        assertEquals(List.of("Sheet metal"), truck.reworks, "two hours at two and a half times the pace");
        assertEquals("it takes the research Wood-gas engines", Reworks.refused(p, plugin.base, b, Reworks.ALL.get("Wood-gas generator"), 99, 0));
    }

    /** The 222nd, Marek 12-27: *"since the batteries are quite tiny ... you can put in even more batteries as a part of tunning"*. */
    @Test
    void moreCellsDriveFarther() {
        Building e = plugin.production.build("Rebuilt electric car", 4, "E");
        double km = Vehicles.range(e);
        assertEquals(1400, km, 0.1);
        Reworks.Rework two = Reworks.ALL.get("Second cell rack"), four = Reworks.ALL.get("Four cell racks"), tank = Reworks.ALL.get("Second tank"), drive = Reworks.ALL.get("Electric drive");
        assertFalse(Reworks.fits(e, tank), "a petrol tank on an electric car");
        assertFalse(Reworks.fits(e, Reworks.ALL.get("Big silencer")));
        assertTrue(Reworks.fits(e, two));
        fit(e, "Second cell rack");
        assertEquals(2 * km, Vehicles.range(e), 1e-6, "forty cells");
        assertEquals(Vehicles.drive(e).load, e.kind().vehicle.load - 12, 1e-9, "they weigh ten kilos");
        fit(e, "Four cell racks");
        assertEquals(List.of("Four cell racks"), e.reworks);
        assertEquals(4 * km, 100 * Vehicles.drive(e).tank / Vehicles.drive(e).per100, 1e-6, "eighty");
        // taken off: the live cells come back, the spent ones are spent
        e.fuel = 50.5;
        plugin.base.addUnits("Power", 4, 1, 1, List.of());
        assertTrue(Reworks.off(plugin.production, plugin.base, e, "Four cell racks").contains("back in the store"));
        assertEquals(20, e.fuel, 1e-9);
        assertEquals(1 + 30, plugin.base.count("Power", 4, 0));
        // a petrol car: racks only behind an electric drive, which waits until its tank is off
        Building b = car();
        assertFalse(Reworks.fits(b, two));
        fit(b, "Second tank");
        garage(4);
        assertEquals("take the Second tank off first", Reworks.refused(plugin.production, plugin.base, b, drive, 300, 0));
        b.reworks.clear();
        fit(b, "Electric drive", "Second cell rack");
        assertEquals(2800, Vehicles.range(b), 1e-6);
        assertEquals("! take the Second cell rack off first", Reworks.off(plugin.production, plugin.base, b, "Electric drive"));
        // a truck takes twice of everything
        Building t = plugin.production.build("Truck", 3, "Truck");
        fit(t, "Electric drive");
        assertEquals(40, t.fuel, 1e-9);
        assertEquals(40, Reworks.parts(drive, t).get("Power|4"));
        assertEquals(1400 * 40 / 20.0 * 6.5 / 21, Vehicles.range(t), 1e-6);
    }

    /** The 222nd: *"car tunning is a combination of Engineer and Pilot"*, *"CS person can make the car automated"*; the 223rd: a combined skill; *"author's or any cooperating pilot"*. */
    @Test
    void anEngineerAndADriverTuneItAndAProgrammerMakesItDriveItself() {
        Production p = plugin.production;
        PlayerMock me = server.addPlayer();
        Character c = plugin.character(me);
        Building b = car(), cart = p.build("Horse cart", 2, "Cart");
        Reworks.Rework ram = Reworks.ALL.get("Ram bar"), boards = Reworks.ALL.get("Thick boards"), auto = Reworks.ALL.get("Autopilot");
        assertTrue(Reworks.tuned(b, ram) && Reworks.tuned(b, boards) && !Reworks.tuned(cart, boards) && !Reworks.tuned(b, auto));
        assertEquals(c.skill("Engineering") / 2 + c.skill("Pilot") / 2 + 15, Reworks.skill(plugin, me, b, ram), 1e-9);
        assertEquals(Rules.TUNING.value().applyAsDouble(c.skills()), Reworks.skill(plugin, me, b, ram), 1e-9, "the sheet's number");
        assertEquals(c.skill("Crafting"), Reworks.skill(plugin, me, cart, boards), 1e-9, "a cart is no car");
        assertEquals(c.skill("Computer Science"), Reworks.skill(plugin, me, b, auto), 1e-9);
        // whoever of ours at home drives best helps to write it: you, or your party, or the settlement's people
        assertEquals(new Reworks.Hand("yours", c.skill("Pilot")), Reworks.pilot(plugin, me));
        PlayerMock driver = server.addPlayer();
        driver.teleport(me.getLocation());
        Character d = plugin.character(driver);
        d.name = "Karel";
        d.points[Rules.skillIndex("Pilot")] += 60;
        assertEquals(new Reworks.Hand("Karel", d.skill("Pilot")), Reworks.pilot(plugin, me));
        assertTrue(d.skill("Pilot") > c.skill("Pilot"));
        d.dead = true;
        assertEquals("yours", Reworks.pilot(plugin, me).name(), "the dead help nobody");
        garage(4);
        assertEquals("it takes the research Microelectronics", Reworks.refused(p, plugin.base, b, auto, 200, 0));
        Research.project(p, Research.CARDS.values().stream().filter(k -> k.name.equals("Microelectronics")).findFirst().orElseThrow()).status = "done";
        assertEquals("Computer Science 74 < 75", Reworks.refused(p, plugin.base, b, auto, 74, 200));
        store(Reworks.parts(auto, b));
        assertTrue(Reworks.order(p, plugin.base, b, auto, 75, 80).startsWith("Autopilot for Car: 60"));
        b.reworkLeft = 0;
        assertEquals("Car: it drives itself now, as well as Pilot 60.", Reworks.done(b));
        assertEquals(60, Vehicles.auto(b), 1e-9);
        assertEquals(0, Vehicles.drive(b).pilot, "nobody has to sit at its wheel");
        assertEquals("it has it", Reworks.refused(p, plugin.base, b, auto, 200, 80), "a better programmer alone changes nothing: it is the driving it copies");
        assertNull(Reworks.refused(p, plugin.base, b, auto, 75, 120), "after a better pilot it is written anew");
        assertTrue(Reworks.order(p, plugin.base, b, auto, 75, 120).startsWith("Autopilot for Car: 8"), "no parts, eight hours of trying it");
        assertTrue(Reworks.done(b).contains("written anew, as well as Pilot 90"));
        assertEquals(List.of("Autopilot"), b.reworks);
        assertTrue(Reworks.off(p, plugin.base, b, "Autopilot").contains("half its parts"));
        assertEquals(0, Vehicles.auto(b), 1e-9);
        assertEquals(15, Vehicles.drive(b).pilot);
    }

    private static String made(String name) { return Items.madeId(Production.DESIGNS.values().stream().filter(d -> d.name.equals(name)).findFirst().orElseThrow()); }

    private Building armed(PlayerMock p, String gun, int rounds) {
        Building b = car();
        assertTrue(Reworks.mount(plugin, p, b).startsWith("! Car has no mount"));
        fit(b, "Gun mount");
        p.getInventory().setItemInMainHand(Items.make(made("Hunting rifle"), 1));
        Battle.Weapon w = Battle.GEAR.get(gun);
        String load = Motors.rounds(w);
        for (ItemStack it : Arena.stacks(load, rounds)) p.getInventory().addItem(it);
        p.getInventory().setItemInMainHand(Items.make(made(gun), 1));
        String r = Reworks.mount(plugin, p, b);
        assertTrue(r.startsWith("The " + gun + " is on Car's mount. " + rounds), r);
        assertEquals(rounds, b.gunRounds);
        assertTrue(p.getInventory().getItemInMainHand().getType().isAir());
        return b;
    }

    @Test
    void aGunGoesOnTheMountAndComesDownAgain() {
        PlayerMock p = player();
        Building b = armed(p, "7.62 machine gun", 120);
        assertTrue(Reworks.off(plugin.production, plugin.base, b, "Gun mount").startsWith("! take the gun down"));
        assertTrue(Vehicles.text(b).contains("7.62 machine gun"), Vehicles.text(b));
        assertTrue(Reworks.dismount(plugin, p, b).startsWith("You take the 7.62"));
        assertTrue(Items.carried(p).containsKey(made("7.62 machine gun")));
        assertEquals("", b.gun);
        assertFalse(Reworks.fit(Battle.GEAR.get("Fists")));
        assertTrue(Reworks.fit(Battle.GEAR.get("Rocket launcher")));
        Building again = plugin.production.building(b.id);
        assertEquals(0, again.gunRounds);
    }

    private Battle.State fight(PlayerMock a, String kind, int n) {
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get(kind), "fight", n), true));
        Travel.sceneTerrain = "field";
        String r = Travel.battleMap(plugin, a, Arena.Mode.TALK);
        assertFalse(r.startsWith("!"), r);
        return plugin.battle.state(a);
    }

    @Test
    void whoRidesFiresTheMountedGun() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        c.points[Rules.skillIndex("Guns")] += 150;
        c.points[Rules.skillIndex("Pilot")] += 60;
        Building b = armed(p, "7.62 machine gun", 150);
        b.with = Vehicles.PARTY;
        Battle.State s = fight(p, "creature:wolves", 1);
        UUID on = s.fight.targets.entrySet().stream().filter(e -> e.getValue().wheels == b).findFirst().orElseThrow().getKey();
        UUID wolf = s.fight.targets.entrySet().stream().filter(e -> !e.getValue().ally).findFirst().orElseThrow().getKey();
        Battle.Target car = s.fight.targets.get(on), w = s.fight.targets.get(wolf);
        assertEquals(100, car.ammo);
        assertEquals(50, car.reserve);
        assertFalse(car.inFight(), "it fights for nobody by itself");
        assertEquals("! you are not aboard", plugin.battle.wheels.fire(p, wolf, 0));
        p.teleport(server.getEntity(on).getLocation().clone().add(1, 0, 0));
        s.enemyTurn = false;
        s.ap = 40;
        assertTrue(plugin.battle.wheels.board(p, on).startsWith("You drive it"));
        LivingEntity e = (LivingEntity) server.getEntity(wolf);
        Location gun = server.getEntity(on).getLocation();
        for (int x = -1; x <= 8; x++) for (int y = 0; y < 4; y++) for (int z = -1; z <= 1; z++) gun.clone().add(x, y, z).getBlock().setType(org.bukkit.Material.AIR);
        e.teleport(gun.clone().add(6, 0, 0));
        assertTrue(plugin.battle.wheels.inSight(p, s, car).contains(wolf));
        plugin.battle.d100 = () -> 1;
        int ap = s.ap;
        String r = plugin.battle.wheels.fire(p, wolf, 0);
        assertFalse(r.startsWith("!"), r);
        assertTrue(car.ammo < 100, r);
        assertTrue(s.ap < ap && w.touched && w.byParty, "his AP, the party's doing");
        assertEquals(Math.round(Battle.weaponSkill(c, "Guns")), car.skill);
        assertEquals(gun.getYaw(), server.getEntity(on).getLocation().getYaw(), 1e-3, "the vehicle did not turn");
        assertEquals(-20, plugin.battle.wheels.cover(p, s).get("at Car's gun"), "a bare mount: half the car's 40");
        b.reworks.set(0, "Gun ring with a shield");
        assertEquals(-40, plugin.battle.wheels.cover(p, s).get("in Car"), "the shield keeps it");
        car.ammo = 0;
        if (!s.fight.over) {
            car.jammed = false;
            assertTrue(plugin.battle.wheels.serve(p).startsWith("A new belt: 50 in it"));
            s.seat.run = 5;
            s.seat.ranRound = s.fight.round;
            assertTrue(plugin.battle.wheels.fire(p, wolf, 0).contains("hands were on the wheel"));
            car.ammo = 30;
            car.reserve = 7;
        }
        int left = car.ammo + car.reserve;
        plugin.battle.stop(p);
        assertEquals(left, b.gunRounds, "what is left stays in its box");
        assertTrue(b.gunCond < 100);
    }

    @Test
    void theirsAreRareAndNeedAWorkshopAndFuel() {
        assertEquals(0, Motors.share("raiders:x", 8, 49, 5), "a small camp keeps no workshop");
        assertEquals(0.01, Motors.share("raiders:x", 8, 60, 5), 1e-9, "one meeting in a hundred");
        assertEquals(0, Motors.share("raiders:x", 3, 60, 5));
        assertEquals(0, Motors.share("bands", 9, 500, 1));
        assertEquals(0, Motors.share("creature:wolves", 9, 500, 1));
        assertEquals(0, Motors.share("patrol:union", 3, 500, 5), "robots walk");
        assertTrue(Motors.share("traders", 5, 0, 5) > Motors.share("raiders:x", 20, 200, 5) * 4, "mostly for goods");
        assertTrue(Motors.share("army:russia-pl", 8, 0, 5) > Motors.share("army:league-hu", 8, 0, 5), "who has next to nothing drives next to nothing");
        assertEquals(2 * Motors.share("traders", 5, 0, 5), Motors.share("traders", 5, 0, 1), 1e-9, "while the old diesel burned");
        WorldMap.Encounter e = new WorldMap.Encounter(Travel.map.kinds.get("traders"), "trade", 5);
        Random r = new Random(4);
        int n = 0;
        for (int k = 0; k < 20000; k++) if (Motors.drawn(e, r).equals("Truck")) n++;
        assertEquals(Motors.share("traders", 5, 0, Travel.years()), n / 20000.0, 0.006);
    }

    @Test
    void aTruckBringsMoreGoods() {
        Travel.Met m = new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("traders"), "trade", 5), true);
        Talks.stock(m, new Random(7));
        double foot = Talks.stockWorth;
        m.motor = "Truck";
        Talks.stock(m, new Random(7));
        assertTrue(Talks.stockWorth >= 3 * foot, foot + " " + Talks.stockWorth);
        assertTrue(m.e.text().length() > 0);
    }

    @Test
    void theirCarFiresIsWonOrDrivesOff() {
        String raiders = Travel.map.kinds.keySet().stream().filter(k -> k.startsWith("raiders:")).findFirst().orElseThrow();
        PlayerMock a = player();
        Travel.Met m = new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get(raiders), "fight", 3), true);
        m.motor = "Car";
        Travel.scene.add(m);
        assertTrue(Travel.sceneText().contains(", with a car"), Travel.sceneText());
        Travel.sceneTerrain = "field";
        String r = Travel.battleMap(plugin, a, Arena.Mode.TALK);
        assertFalse(r.startsWith("!"), r);
        Battle.State s = plugin.battle.state(a);
        Battle.Target car = s.fight.targets.values().stream().filter(t -> t.prize != null).findFirst().orElseThrow();
        assertTrue(car.inFight() && car.fixed && car.gunWorks(), "its gunner fires from where it stands");
        assertEquals("Workshop machine gun", car.gun.name);
        assertTrue(car.dt > Production.KINDS.get("Car").vehicle.dt, "plated");
        assertTrue(car.xp > 0);
        assertTrue(Wheels.plain(car), "no computer in it for a pulse to kill");
        assertFalse(plugin.battle.checkOver(a, s, plugin.character(a)));
        // its people down, it is theirs no more
        int before = plugin.production.buildings.size();
        for (Battle.Target t : s.fight.targets.values()) if (!t.ally && t.prize == null) { t.dead = true; t.hp = -20; }
        assertTrue(plugin.battle.checkOver(a, s, plugin.character(a)));
        assertEquals(before + 1, plugin.production.buildings.size());
        Building won = plugin.production.buildings.get(before);
        assertEquals("Car", won.kind);
        assertNotNull(won.parked, "it stands where they fought");
        assertEquals(List.of("Sheet metal", "Gun mount"), won.reworks);
        assertTrue(won.gunRounds > 0 && won.condition > 0);
        assertTrue(Loot.bodies.stream().noneMatch(x -> x.name.contains("car")), "nobody's body");
        // those who ran drove off with it
        Battle.Fight f = new Battle.Fight();
        Building b = Motors.make("Truck", true, new Random(3));
        Battle.Target t = Motors.figure(b, Arena.foe(raiders), "Their truck"), man = new Battle.Target("Raider", 30, 5, 0, 0, new int[]{5, 5, 5, 5, 5, 5, 5}, 50);
        t.group = man.group = 3;
        man.escaped = true;
        f.targets.put(UUID.randomUUID(), t);
        f.targets.put(UUID.randomUUID(), man);
        Motors.crewless(plugin.battle, f);
        assertTrue(t.escaped);
        assertTrue(Motors.won(plugin.production, f, null).isEmpty());
    }
}
