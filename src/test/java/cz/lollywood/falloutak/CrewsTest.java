package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 95, the crews sent out from the base (`09g-FORAGE` §2, RULED 12-02: *"it should be possible to send people from base to forage and
 * scavange, not just the party of PCs"*): a group's idle people walk to a place, work there 8 hours a day by the group's statblock as the
 * players forage, meet the place's danger, and bring the haul into the base's store; the time moves with the GM's Pass time.
 */
class CrewsTest extends MockGame {

    Population pop;
    Character sb;

    @BeforeEach
    void setUp() throws Exception {
        Arena.use = world;
        Travel.use(WorldMapTest.fixture());
        Travel.weather = "clear";
        Travel.weatherSet = true;
        Crews.crews.clear(); Crews.left.clear();
        Crews.file = null;
        pop = plugin.roster.pop;
        pop.people.clear();
        pop.groups.clear();
        Population.Group g = new Population.Group();
        g.name = "Scouts";
        pop.groups.add(g);
        for (int k = 1; k <= 4; k++) {
            Population.Person p = new Population.Person();
            p.name = "Scout" + k;
            p.group = "Scouts";
            p.activity = "Idling";
            p.hp = 30;
            p.hpMax = 30;
            pop.people.add(p);
        }
        sb = Character.sample("Scouts");
        sb.name = "Scouts";
        sb.unspentSkillPoints = 0;
        sb.points[Rules.skillIndex("Survival")] += 200;
        plugin.store.saveNpc("Scouts", sb);
    }

    @AfterEach
    void down2() {
        Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); Travel.weatherSet = false;
        Travel.searched.clear(); Travel.foraged.clear(); Travel.safe.clear(); Crews.crews.clear(); Crews.file = null;
    }

    @Test
    void theBaseIsTheShelterTownAndThePlacesAreWithinReach() {
        assertEquals("Westtown", Crews.home().name(), "the fixture has no Jihlava: the first place");
        assertEquals(0, Crews.km(Crews.home()), 1e-9);
        assertEquals("Westtown", Crews.places().get(0).name(), "the base's own ground first");
        for (WorldMap.Place q : Crews.places()) assertTrue(Crews.km(q) <= Crews.RANGE_KM, q.name());
        assertEquals(12, Crews.walkHours(10), 1e-9, "10 km = half a day's march, by day");
        assertEquals(2, Crews.idle(pop, "Scouts").size() - 2);
    }

    @Test
    void aCrewSetsOutWorksAndBringsItsHaulHome() {
        Travel.map.kinds.clear();   // a quiet land
        int meat0 = plugin.base.count("Food", 1, 1);
        double xp0 = pop.group("Scouts").xp;
        String r = Crews.send(plugin, "Scouts", 3, "Westtown", "hunt", 1);
        assertFalse(r.startsWith("!"), r);
        assertEquals(1, Crews.crews.size());
        assertEquals(1, Crews.idle(pop, "Scouts").size(), "three of four out");
        assertEquals(Crews.ACTIVITY, pop.person("Scout1").activity);
        assertEquals(0, pop.work(10).getOrDefault("Scouts", 0.0), 1e-9, "the three outside and the idle one: no base work XP (06 §2.1)");
        Crews.advance(plugin, 6, new Random(3));
        Crews.Crew c = Crews.crews.get(0);
        assertTrue(Crews.state(c).startsWith("hunt and fish at Westtown"), Crews.state(c));
        assertFalse(c.carried.isEmpty(), "six hours' work carried: " + c.carried);
        var back = Crews.advance(plugin, 24, new Random(4));
        assertTrue(Crews.crews.isEmpty(), "home after their day");
        assertTrue(back.get(0).contains("is back from Westtown") && back.get(0).contains("Raw meat"), back.toString());
        assertTrue(plugin.base.count("Food", 1, 1) > meat0, "the haul in the base's store");
        assertEquals(4, Crews.idle(pop, "Scouts").size(), "idle again");
        assertTrue(pop.group("Scouts").xp > xp0, "their checks' XP into the pool");
    }

    @Test
    void aCrewWorksAtItsGroupsPace() {   // the 168th: "Crews out on the map aren't slowed by mood." - they should be
        Travel.map.kinds.clear();   // a quiet land
        Population.Group g = pop.group("Scouts");
        g.striking = true;
        assertFalse(Crews.send(plugin, "Scouts", 3, "Westtown", "hunt", 1).startsWith("!"));
        Crews.advance(plugin, 6, new Random(3));
        Crews.Crew c = Crews.crews.get(0);
        assertTrue(c.carried.isEmpty(), "on strike out there too: nothing found");
        assertEquals(0, c.effort, 1e-9);
        g.striking = false;   // loyalty 0: half its work (its dues, 06b §3)
        Crews.advance(plugin, 1, new Random(3));
        assertEquals(0.5, c.effort, 1e-9, "an hour at half pace: half an hour's finds owed");
        Crews.advance(plugin, 1, new Random(3));
        assertEquals(0, c.effort, 1e-9, "two hours: one hour's finds");
    }

    @Test
    void theyWalkThereAndBackByTheDaysMarch() {
        Travel.map.kinds.clear();
        WorldMap.Place road = Travel.map.place("Roadside");
        double walk = Crews.walkHours(Crews.km(road));
        assertTrue(walk > 8 && walk < 14, "~9 km: " + walk);
        Crews.send(plugin, "Scouts", 2, "Roadside", "hunt", 1);
        Crews.Crew c = Crews.crews.get(0);
        Crews.advance(plugin, 5, new Random(1));
        assertTrue(Crews.state(c).startsWith("walking to Roadside"), Crews.state(c));
        assertTrue(c.carried.isEmpty(), "nothing on the road");
        Crews.advance(plugin, walk - 5 + 24, new Random(2));
        assertTrue(Crews.state(c).startsWith("coming back from Roadside"), Crews.state(c));
        assertTrue(c.carried.containsKey("Food|1|1|Raw fish"), "fish from the stream: " + c.carried);
        int fish0 = plugin.base.count("Food", 1, 1);
        Crews.advance(plugin, walk + 1, new Random(3));
        assertTrue(Crews.crews.isEmpty());
        assertTrue(plugin.base.count("Food", 1, 1) > fish0);
    }

    @Test
    void calledBackTheyWalkHomeFromWhereTheyAre() {
        Travel.map.kinds.clear();
        Crews.send(plugin, "Scouts", 2, "Deep Wood", "gather", 5);
        Crews.Crew c = Crews.crews.get(0);
        Crews.advance(plugin, 3, new Random(1));
        assertTrue(Crews.recall(c).contains("called back"));
        assertEquals(3, c.back, 1e-9, "the 3 hours they came");
        assertEquals(0, c.work, 1e-9);
        Crews.advance(plugin, 4, new Random(1));
        assertTrue(Crews.crews.isEmpty(), "home");
        assertEquals(4, Crews.idle(pop, "Scouts").size());
    }

    @Test
    void aGroupSpottedInTimeIsKeptAwayFrom() {
        Crews.send(plugin, "Scouts", 4, "Westtown", "hunt", 3);
        Crews.Crew c = Crews.crews.get(0);
        Crews.met(plugin, c, new WorldMap.Encounter(Travel.map.kinds.get("creature:dogs"), "fight", 6), 500, 20, WorldMapTest.fixed(0.0));
        assertTrue(c.log.get(c.log.size() - 1).startsWith("kept away"), c.log.toString());
        assertEquals(4, c.members.size());
    }

    @Test
    void theStrengthIsTheHarmBeforeDyingByStatsGearAndHp() {
        Population.Person p = pop.person("Scout1");
        double bare = Crews.harm(sb, p);
        assertTrue(bare > 0);
        Battle.Weapon best = null;
        for (Battle.Weapon w : Battle.GEAR.values()) if (best == null || w.maxDmg + w.minDmg > best.maxDmg + best.minDmg) best = w;
        String name = null;
        for (var e : Battle.GEAR.entrySet()) if (e.getValue() == best) name = e.getKey();
        p.weapon1 = name;
        assertTrue(Crews.harm(sb, p) > bare, "a better weapon: more harm (" + name + ")");
        p.weapon1 = "";
        p.hp = 10;
        assertTrue(Crews.harm(sb, p) < bare, "a wounded man does less before he falls");
        p.hp = 30;
        WorldMap.Kind dogs = Travel.map.kinds.get("creature:dogs");
        assertEquals(10 * Crews.harm(new WorldMap.Encounter(dogs, "fight", 1), new Random(1)), Crews.harm(new WorldMap.Encounter(dogs, "fight", 10), new Random(1)),
                1e-6, "ten dogs, ten times one");
        assertEquals(0.2, Crews.casualties(0.6), 1e-9, "Lanchester: 1 - sqrt(1 - 0.36)");
        assertEquals(0.75, Crews.casualties(1.5), 1e-9, "overrun: r / 2");
        assertEquals(1, Crews.casualties(5), 1e-9);
        assertEquals(0, Crews.casualties(0), 1e-9);
    }

    @Test
    void unseenTheFightGoesByStrength() {
        Crews.send(plugin, "Scouts", 4, "Westtown", "hunt", 3);
        Crews.Crew c = Crews.crews.get(0);
        c.carried.put("Food|1|1|Raw meat", 10.0);
        WorldMap.Kind dogs = Travel.map.kinds.get("creature:dogs");
        double mine = 0;
        for (String n : c.members) mine += Crews.harm(sb, pop.person(n));
        double dog = Crews.harm(new WorldMap.Encounter(dogs, "fight", 1), new Random(1));
        int few = (int) Math.max(1, Math.floor(0.5 * mine / dog)), many = (int) Math.ceil(3 * mine / dog);
        assertTrue(few * dog < mine, "the few weaker than the crew");
        Crews.met(plugin, c, new WorldMap.Encounter(dogs, "fight", few), -1e9, 20, WorldMapTest.fixed(0.99));   // unseen; nobody falls (0.99)
        assertTrue(c.log.get(c.log.size() - 1).contains("beaten off"), c.log.toString());
        assertTrue(c.work > 0, "they work on");
        assertEquals(10, c.carried.get("Food|1|1|Raw meat"), 1e-9, "the haul kept");
        assertEquals(4, c.members.size());
        Crews.met(plugin, c, new WorldMap.Encounter(dogs, "fight", many), -1e9, 20, WorldMapTest.fixed(0.5));   // falls (0.5 < 1), hurt (0.5 >= 1/3)
        assertTrue(c.log.get(c.log.size() - 1).contains("overrun"), c.log.toString());
        assertEquals("wounded", pop.person("Scout1").state);
        assertEquals(15, pop.person("Scout1").hp, "half his HP");
        assertEquals(5, c.carried.get("Food|1|1|Raw meat"), 1e-9, "half the haul lost fleeing");
        assertEquals(0, c.work, 1e-9, "they flee home");
        Crews.met(plugin, c, new WorldMap.Encounter(dogs, "fight", many * 3), -1e9, 20, WorldMapTest.fixed(0.0));   // all fall, all killed
        assertTrue(Crews.crews.isEmpty(), "none came back");
        assertEquals(0, pop.membersOf("Scouts").size(), "gone from the population");
    }

    @Test
    void aClearedAreaKeepsThemSafe() {
        Crews.send(plugin, "Scouts", 2, "Westtown", "hunt", 3);
        Crews.Crew c = Crews.crews.get(0);
        Travel.today = 5;
        Travel.cleared(3, 3, 19);
        assertTrue(Travel.safeAt(3, 3, 19));
        assertFalse(Travel.safeAt(3, 3, 20), "the clearing holds 14 days");
        assertFalse(Travel.safeAt(20, 35, 10), "far from it: not safe");
        Crews.danger(plugin, c, 4, 12, WorldMapTest.fixed(0.0));
        assertTrue(c.log.isEmpty(), "nobody attacks within the cleared area");
        Travel.today = 20;
        Crews.danger(plugin, c, 4, 12, WorldMapTest.fixed(0.0));
        assertFalse(c.log.isEmpty(), "past its days the danger is back");
    }

    @Test
    void raidersWhoTalkTakeAToll() {
        Crews.send(plugin, "Scouts", 2, "Westtown", "scavenge", 2);
        Crews.Crew c = Crews.crews.get(0);
        c.carried.put("Salvage|1|1|Junk", 8.0);
        WorldMap.Kind pond = Travel.map.kinds.get("raiders:pond");
        assertTrue(Talks.raiderKind(pond));
        Crews.met(plugin, c, new WorldMap.Encounter(pond, "talk", 8), 0, 0, new Random(1));
        assertEquals(6, c.carried.get("Salvage|1|1|Junk"), 1e-9, "a quarter taken");
        Crews.met(plugin, c, new WorldMap.Encounter(Travel.map.kinds.get("traders"), "trade", 6), 0, 0, new Random(1));
        assertEquals(6, c.carried.get("Salvage|1|1|Junk"), 1e-9, "traders pass");
    }

    @Test
    void theDangerRollsEveryFourHoursAtThePlace() {
        Crews.send(plugin, "Scouts", 2, "Westtown", "hunt", 3);
        Crews.Crew c = Crews.crews.get(0);
        Crews.danger(plugin, c, 3, 12, WorldMapTest.fixed(0.0));
        assertTrue(c.log.isEmpty(), "under 4 hours: no roll yet");
        Crews.danger(plugin, c, 1, 12, WorldMapTest.fixed(0.0));   // the window full, the roll meets; Survival 200 spots everything
        assertFalse(c.log.isEmpty(), "Westtown's dogs or its Radmie met");
        assertTrue(c.log.get(0).startsWith("kept away"), c.log.toString());
    }

    @Test
    void aMembersMishapIsHisAndTheGmsCall() {
        Travel.map.kinds.clear();
        sb.points[Rules.skillIndex("Survival")] += (int) Math.round(10 - sb.skill("Survival"));
        assertTrue(sb.skill("Survival") >= 10 && sb.skill("Survival") < 20, "the junk's need only: " + sb.skill("Survival"));
        assertDoesNotThrow(() -> plugin.store.saveNpc("Scouts", sb));
        Society.live(pop.group("Scouts").loyaltyLines, "test", "loyal", 20);   // its whole work an hour (the 168th: the crews paced)
        Crews.send(plugin, "Scouts", 1, "Westtown", "scavenge", 1);
        Crews.advance(plugin, 1, WorldMapTest.fixed(0.0));   // every chance met: a cut, the half of them underfoot first (TODO 123)
        Population.Person p = pop.person("Scout1");
        assertEquals("a nail through the sole", p.state);
        assertEquals(24, p.hp, "a fifth of his HP");
        assertTrue(Crews.crews.get(0).log.get(0).contains("Scout1: a nail through the sole"));
        int[] cell = {3, 3};
        assertEquals(1, Travel.searched.get(cell[0] * Travel.map.w + cell[1]), 1e-9, "a member-hour searched");
    }

    @Test
    void sendingIsChecked() {
        assertTrue(Crews.send(plugin, "Scouts", 5, "Westtown", "hunt", 1).startsWith("! Scouts has 4 idle"));
        assertTrue(Crews.send(plugin, "Scouts", 1, "Nowhere", "hunt", 1).startsWith("! no such place"));
        assertTrue(Crews.send(plugin, "Scouts", 1, "Westtown", "fly", 1).startsWith("!"));
        assertTrue(Crews.send(plugin, "Scouts", 1, "Westtown", "hunt", 15).startsWith("! 1 to 14 days"));
        assertTrue(Crews.send(plugin, "Nobody", 1, "Westtown", "hunt", 1).startsWith("! Nobody has no statblock"));
        assertTrue(Crews.crews.isEmpty());
    }

    @Test
    void theCrewsAreSaved() throws Exception {
        Path dir = Files.createTempDirectory("crews");
        Crews.load(dir);
        Crews.send(plugin, "Scouts", 2, "Roadside", "gather", 3);
        Crews.crews.get(0).carried.put("Medicine|1|1|Herbs", 2.5);
        Crews.save();
        Crews.crews.clear();
        Crews.load(dir);
        assertEquals(1, Crews.crews.size());
        Crews.Crew c = Crews.crews.get(0);
        assertEquals("Roadside", c.place);
        assertEquals(2, c.members.size());
        assertEquals(2.5, c.carried.get("Medicine|1|1|Herbs"), 1e-9);
        assertEquals("gather", c.activity);
    }

    @Test
    void sentFromTheTravelMenuWithoutTyping() {
        PlayerMock p = player();
        Menus.actions(p);
        click("Travel (the world map)");
        Ui.Page m = click("Crews from the base (0 out)");
        assertEquals("Crews outside", m.title());
        assertTrue(m.text().contains("Idle people: Scouts 4"), m.text());
        click("Send a crew");
        Ui.Page after = click("Send", "group", "Scouts", "n", 2f, "place", "Roadside", "activity", "Gather plants", "days", 2f);
        assertEquals(1, Crews.crews.size());
        assertEquals("gather", Crews.crews.get(0).activity);
        assertNotNull(after.button("Call back: Scouts at Roadside"), after.labels().toString());
        click("Call back: Scouts at Roadside");
        assertEquals(0, Crews.crews.get(0).work, 1e-9);
    }

    @Test
    void theGmsPassTimeMovesThem() {
        Travel.map.kinds.clear();
        PlayerMock gm = player();
        Crews.send(plugin, "Scouts", 2, "Westtown", "gather", 1);
        Menus.passTime(gm, null);
        clickAndClose("Pass", "h", 30f, "m", 0f);
        assertTrue(Crews.crews.isEmpty(), "30 hours: their day worked and home (the base's own ground)");
        assertEquals(4, Crews.idle(pop, "Scouts").size());
    }

    /** TODO 82, the 199th: *"using them to haul what foraging crews find" - please add that.* */
    @Test
    void aCrewBringsWhatItCanCarryAndItsVehiclesTheRest() {
        Travel.map.kinds.clear();
        Production pr = plugin.production;
        pr.buildings.clear();
        plugin.base.pools.clear();
        WorldMap.Place far = Crews.places().stream().filter(q -> Crews.km(q) > 5).findFirst().orElseThrow();
        double km = Crews.km(far);
        // on foot: each his own limit (question 286)
        double two = 2 * Kit.room(plugin, "Scouts", null, 1);
        assertFalse(Crews.send(plugin, "Scouts", 2, far.name(), "scavenge", 1).startsWith("!"));
        Crews.Crew c = Crews.crews.get(0);
        assertEquals(20, c.kmDay, 1e-9);
        c.clock = 24;
        assertEquals(two, Crews.canBring(c, km), 1e-9);
        String junk = "Salvage|1|1|Junk";
        double u = Crews.kg(junk);
        c.out = c.work = c.back = 0;
        c.carried.put(junk, (two + 150) / u);
        java.util.List<String> out = Crews.advance(plugin, 1, new Random(1));
        assertTrue(String.join("", out).contains("too heavy to bring, it waits at " + far.name() + ": 150 kg"), out.toString());
        assertEquals(two / u, plugin.base.count("Salvage", 1, 0), 1);
        assertEquals(150, Crews.kg(Crews.left.get(far.name())), 1e-6);
        // the dearest a kilo first
        java.util.Map<String, Double> pile = new java.util.LinkedHashMap<>(java.util.Map.of(junk, 100 / u, "Medicine|3|1|", 3.0)), home = new java.util.LinkedHashMap<>();
        Crews.load(pile, home, Crews.kg("Medicine|3|1|") * 3);
        assertEquals(3, home.get("Medicine|3|1|"), 1e-9);
        assertFalse(home.containsKey(junk));
        // a horse cart fetches it, one round trip a while
        Production.Building cart = pr.build("Horse cart", 2, "Cart");
        String r = Crews.send(plugin, "Scouts", 1, far.name(), Crews.FETCH, 1, java.util.List.of(cart.id));
        assertTrue(r.contains("Cart stays: it has no horses taught to pull"), r);
        Crews.crews.clear();
        pop.people.forEach(p -> p.activity = "Idling");
        TrainingTest.taught(plugin, "Horses", Training.Task.DRAW);
        r = Crews.send(plugin, "Scouts", 1, far.name(), Crews.FETCH, 1, java.util.List.of(cart.id));
        assertTrue(r.contains("with Cart") && r.contains("fetch what was left there"), r);
        assertTrue(cart.with.startsWith(Crews.CREW));
        assertEquals(0, Vehicles.horses(pr, plugin.base));
        int before = plugin.base.count("Salvage", 1, 0);
        out = Crews.advance(plugin, 24 * 8, new Random(1));
        assertTrue(Crews.left.isEmpty(), out.toString());
        assertEquals(150 / u, plugin.base.count("Salvage", 1, 0) - before, 1.01);
        assertTrue(Vehicles.home(cart));
        assertTrue(cart.ranHours > 0);
        assertTrue(Crews.send(plugin, "Scouts", 1, far.name(), Crews.FETCH, 1).startsWith("! nothing of yours"));
    }

    @Test
    void aCarTakesTheCrewThereAndGoesBackAndForth() throws Exception {
        Travel.map.kinds.clear();
        Production pr = plugin.production;
        pr.buildings.clear();
        plugin.base.pools.clear();
        WorldMap.Place far = Crews.places().stream().filter(q -> Crews.km(q) > 5).findFirst().orElseThrow();
        double km = Crews.km(far);
        Production.Building car = pr.build("Car", 2, "Car");
        sb.points[Rules.skillIndex("Pilot")] += 100;
        plugin.store.saveNpc("Scouts", sb);
        plugin.base.addUnits("Fuel", 3, 1, 60);
        String r = Crews.send(plugin, "Scouts", 3, far.name(), "scavenge", 2, java.util.List.of(car.id));
        assertTrue(r.contains("riding: Car"), r);
        Crews.Crew c = Crews.crews.get(0);
        assertTrue(c.kmDay > 140 && c.out < 3, "there in " + c.out + " h");
        assertEquals(3 + 3, c.members.size() + Vehicles.hands(java.util.List.of(car)), "a car of 350 kg stands for three more hands");
        int trips = Crews.trips(car, km, 48, c.pilot);
        assertTrue(c.pilot >= 100 && trips > Crews.trips(car, km, 48, 0), "a good driver goes oftener: " + trips);
        c.clock = 48;
        assertEquals(3 * Kit.room(plugin, "Scouts", null, 1) + 350.0 * (1 + trips), Crews.canBring(c, km), 1e-9);
        int fuel = plugin.base.count("Fuel", 3, 0);
        double u = Crews.kg("Salvage|1|1|Junk");
        c.out = c.work = c.back = 0;
        c.carried.put("Salvage|1|1|Junk", 1000 / u);
        String out = String.join("", Crews.advance(plugin, 1, new Random(1)));
        assertTrue(out.contains("(2 round trips of their vehicles)"), out);
        assertEquals(1000 / u, plugin.base.count("Salvage", 1, 0), 1.01);
        assertEquals(2 * Math.ceil(2 * km * 6.5 * Driving.thrift(c.pilot) / 100 - 1e-9), fuel - plugin.base.count("Fuel", 3, 0), 1e-9, "its trips' fuel");
        assertTrue(Vehicles.home(car));
    }

    @Test
    void whoNeverComesBackLeavesTheCarOnTheRoad() {
        Production pr = plugin.production;
        pr.buildings.clear();
        WorldMap.Place far = Crews.places().stream().filter(q -> Crews.km(q) > 5).findFirst().orElseThrow();
        Production.Building bike = pr.build("Bicycle", 2, "Bicycle");
        assertFalse(Crews.send(plugin, "Scouts", 1, far.name(), "hunt", 1, java.util.List.of(bike.id)).startsWith("!"));
        Crews.Crew c = Crews.crews.get(0);
        assertTrue(Crews.rides(c));
        WorldMap.Kind k = Travel.map.kinds.values().stream().filter(x -> x.people()).findFirst().orElseThrow();
        for (int i = 0; i < 60 && !Crews.crews.isEmpty(); i++) { c.work = 5; c.out = 0; Crews.fallenOn(plugin, c, new WorldMap.Encounter(k, "fight", 60), new Random(i)); }
        assertTrue(Crews.crews.isEmpty());
        assertEquals("", bike.with);
        assertNotNull(bike.parked, "it stands where they fell");
        assertTrue(bike.condition >= 1 && bike.condition < 100, "" + bike.condition);
    }

    @Test
    void whatWaitsThereIsSaved() throws Exception {
        Path dir = Files.createTempDirectory("crews");
        Crews.load(dir);
        Crews.left.put("Westtown", new java.util.LinkedHashMap<>(java.util.Map.of("Salvage|1|1|Junk", 12.5)));
        Crews.save();
        Crews.left.clear();
        Crews.load(dir);
        assertEquals(12.5, Crews.left.get("Westtown").get("Salvage|1|1|Junk"), 1e-9);
        assertTrue(Crews.leftText("Westtown").contains("Junk"));
        Crews.left.clear();
    }
}
