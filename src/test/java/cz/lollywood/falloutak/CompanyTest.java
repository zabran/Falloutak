package cz.lollywood.falloutak;

import org.bukkit.entity.Villager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** The 216th: nobody counts who comes along; everyone of them eats, drinks and takes room ({@link Company}). */
class CompanyTest extends MockGame {
    @BeforeEach
    void road() { Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); Travel.season = 0; plugin.production.beasts.clear(); plugin.production.buildings.clear(); plugin.roster.pop.bars.clear(); }

    @AfterEach
    void noRoad() { Travel.map = null; Travel.file = null; Travel.scene.clear(); Travel.season = 1; plugin.production.beasts.clear(); plugin.production.buildings.clear(); plugin.production.save(); }

    private static final String HAY = Items.thingId("Food", 1, 1, "Hay"), BREAD = Items.thingId("Food", 3, 1, "Bread"), CELL = Items.thingId("Power", 3, 1, "Li-ion pack"), FUSION = Items.thingId("Power", 4, 1, "Fusion cell");

    private Production.Beast along(PlayerMock p, String kind) {
        Production.Beast b = TrainingTest.taught(plugin, kind, Training.Task.values()[0]);
        b.with = p.getUniqueId().toString();
        return b;
    }

    private static int has(PlayerMock p, String id) { return Items.carried(p).getOrDefault(id, 0); }

    private static final Rules.Stat FOOD = Rules.Stat.FOOD, WATER = Rules.Stat.WATER;

    /** The days of {@link Company#day} until the news holds this. */
    private int until(PlayerMock p, String what, int most) {
        for (int k = 1; k <= most; k++) { String n = Company.day(plugin, p, plugin.character(p)); if (n != null && n.contains(what)) return k; }
        return -1;
    }

    @Test
    void aDayComesOutOfThePacks() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        Production.Beast a = along(p, "Dogs");
        along(p, "Dogs");
        assertNull(Company.day(plugin, p, c), "at home the base feeds them");
        assertTrue(plugin.roster.pop.bars.isEmpty());
        c.outside = true;
        Items.give(p, HAY, 9);
        assertNull(Company.day(plugin, p, c), "fed");
        assertEquals(5, has(p, HAY), "2.1 portions a dog, whole ones: two each");
        assertEquals(0.1 * Company.ROAD / 2.1 / Rules.max(FOOD, Arena.FOES.get("dogs").a(), 0, 0, 0, 0), 1 - Company.share("beast:" + a.id, FOOD), 1e-9, "the tenth waits on the bar for its portion");
        assertNull(Company.day(plugin, p, c));
        assertEquals(1, has(p, HAY));
        String n = Company.day(plugin, p, c);
        assertTrue(n.startsWith("Those with you went short of 3 portions of fodder"), n);
        assertEquals(0, has(p, HAY));
        Items.give(p, HAY, 9);
        assertNull(Company.day(plugin, p, c), "the lack is made good with the day, as in the base");
    }

    @Test
    void hungerIsTheSurvivalSystemsToTheEnd() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        Production.Beast rex = along(p, "Dogs");
        String key = "beast:" + rex.id;
        c.outside = true;
        int[] dog = Arena.FOES.get("dogs").a();
        double days = 0.2 * Rules.max(FOOD, dog, 0, 0, 0, 0) / Company.ROAD;
        assertEquals((int) Math.floor(days) + 1, until(p, "Minor Starvation", 40), "a fifth of its reserve");
        Battle.Target full = Training.figure(rex, "Rex", new java.util.Random(1)), thin = Training.figure(rex, "Rex", new java.util.Random(1));
        Company.weaken(thin, key);
        assertEquals(full.a[Rules.S] - 1, thin.a[Rules.S], "Minor Starvation's row in effects.json");
        assertEquals(full.a[Rules.E], thin.a[Rules.E]);
        assertEquals(full.hp - 1, thin.hp, "S + 2 E");
        assertEquals(full.skill, thin.skill);
        assertTrue(until(p, "Deadly Starvation", 90) > 0);
        thin = Training.figure(rex, "Rex", new java.util.Random(1));
        Company.weaken(thin, key);
        assertEquals(1, thin.a[Rules.S], "4 less 3");
        assertEquals(full.a[Rules.P] - 2, thin.a[Rules.P]);
        assertTrue(until(p, "died of hunger", 90) > 0);
        assertNull(Training.byId(plugin.production, rex.id), "gone from the herd");
        assertNull(Company.day(plugin, p, c), "nobody to feed");
    }

    @Test
    void thirstIsQuickerAndTheLandGivesWater() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        Production.Beast rex = along(p, "Dogs");
        Company.One o = Company.of(plugin, p.getUniqueId()).get(0);
        assertEquals(1.5, o.water(), 1e-9);
        assertEquals(Company.drawn(), Company.needs(List.of(o)).contains("the land here has it"));
        assertEquals(Company.WATER, o.water() * o.litre(), 1e-9, "a day's litres = a day's loss of the bar");
        c.outside = true;
        Items.give(p, HAY, 9);
        if (Company.drawn()) { assertNull(Company.day(plugin, p, c)); assertTrue(Company.share("beast:" + rex.id, WATER) > 0.6); }
        double max = Rules.max(WATER, Arena.FOES.get("dogs").a(), 0, 0, 0, 0);
        assertEquals(3, (int) Math.ceil(max / Company.WATER), "dead on the third day without any, as a frail man");
        plugin.roster.pop.bars.put("beast:" + rex.id + "|WATER", 0.5);
        Battle.Target t = Training.figure(rex, "Rex", new java.util.Random(1));
        Company.weaken(t, "beast:" + rex.id);
        assertEquals(Arena.FOES.get("dogs").a()[Rules.E] - 2, t.a[Rules.E], "Advanced Dehydration");
        assertTrue(Company.stages(Company.of(plugin, p.getUniqueId()).get(0)).contains("Advanced Dehydration"));
    }

    @Test
    void aRobotRunsDownAndStandsStill() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        Population pop = plugin.roster.pop;
        Population.Person r = ProgramsTest.robot(pop, "security-robot");
        ProgramsTest.give(pop, "security-robot", Programs.Task.WATCH, 1);
        r.with = p.getUniqueId().toString();
        c.outside = true;
        Items.give(p, FUSION, 1);
        assertNull(Company.day(plugin, p, c));
        assertEquals(1, has(p, FUSION), "it waits until its three days are gone");
        assertNull(Company.day(plugin, p, c));
        assertNull(Company.day(plugin, p, c));
        assertEquals(0, has(p, FUSION));
        assertEquals(1, Company.share("robot:" + r.name, FOOD), 1e-9);
        Items.give(p, CELL, 1);
        assertNull(Company.day(plugin, p, c));
        assertEquals(0, has(p, CELL), "a day's");
        assertTrue(until(p, "Minor Power Loss", 30) > 0);
        assertEquals(1, Programs.running(pop, Programs.Task.WATCH, r.with).size(), "weaker, yet it works");
        assertTrue(until(p, "stands still", 90) > 0);
        assertEquals(0, Programs.running(pop, Programs.Task.WATCH, r.with).size());
        assertEquals(p.getUniqueId().toString(), r.with);
        Items.give(p, CELL, 1);
        Company.day(plugin, p, c);
        assertEquals(1, Programs.running(pop, Programs.Task.WATCH, r.with).size(), "a cell starts it again");
        c.outside = false;
        Company.day(plugin, p, c);
        assertTrue(pop.bars.isEmpty(), "at home on the base's power");
        pop.people.remove(r);
        pop.programs.clear();
    }

    @Test
    void aManWhoFollowsHasHisOwnBars() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        plugin.spawnFigurant(new org.bukkit.Location(world, 3, 4, 0), "Bob", "Human");
        Villager v = (Villager) world.getEntities().stream().filter(e -> "Bob".equals(Items.npcName(e))).findFirst().orElseThrow();
        Npcs.follow(v, "Bob", p);
        Character bob = plugin.npc("Bob");
        Company.One o = Company.of(plugin, p.getUniqueId()).get(0);
        assertEquals(Company.Eats.CLEAN, o.eats());
        assertEquals(Company.ROAD * bob.tpl().foodFactor(), o.food() * o.portion(), 1e-9, "his body's own loss of a day on the road");
        assertEquals(Company.WATER * bob.tpl().waterFactor(), o.water() * o.litre(), 1e-9);
        assertFalse(bob.outside || bob.walking, "only asked");
        c.outside = true;
        Items.give(p, BREAD, 5);
        Items.give(p, Items.thingId("Food", 1, 1, Flesh.RAW), 3);
        Company.day(plugin, p, c);
        assertTrue(has(p, BREAD) <= 2, "four portions a day at Survival 0");
        for (int k = 0; k < 3; k++) Company.day(plugin, p, c);
        assertEquals(0, has(p, BREAD));
        assertEquals(3, has(p, Items.thingId("Food", 1, 1, Flesh.RAW)), "nobody takes a man's flesh from your pack by himself");
        assertTrue(until(p, "Minor Starvation", 40) > 0);
        assertTrue(bob.stages().contains("Minor Starvation"));
        assertEquals(bob.base[Rules.S] + bob.tpl().mods()[Rules.S] - 1, bob.attrs(false)[Rules.S], "on his own sheet, so in a fight too");
        assertTrue(until(p, "Bob died of hunger", 120) > 0);
        assertTrue(bob.dead);
        assertNull(Npcs.leader(v));
        assertEquals(List.of(), Company.of(plugin, p.getUniqueId()));
    }

    @Test
    void nobodyLivesOnAnEmptyBar() {   // 04 §1 (RULED 11-15), not built until the 217th
        for (Rules.Stat st : List.of(FOOD, WATER)) {
            Character c = Character.blank("X", "Human");
            c.survival.put(st, 0.5);
            Hud.hour(c);
            assertTrue(c.inArrest(), st + " at 0");
            assertEquals(st == FOOD ? "hunger" : "thirst", c.arrestCause);
        }
        String machine = Data.TEMPLATES.values().stream().filter(t -> "power".equals(t.needs())).map(Data.Template::name).findFirst().orElseThrow();
        Character m = Character.blank("M", machine);
        m.survival.put(FOOD, 0.0);
        Hud.hour(m);
        assertFalse(m.inArrest());
        assertTrue(m.unconscious(), "switched off");
        PlayerMock p = player();
        assertTrue(Company.cell(p, m).startsWith("! no unit"));
        Items.give(p, CELL, 1);
        assertEquals("Power " + Math.round(Company.ROAD) + "/" + Math.round(m.max(FOOD)) + " (a unit of Power III)", Company.cell(p, m));
        assertFalse(m.unconscious());
    }

    @Test
    void theRoomInAMotor() {
        Company.One dog = new Company.One("beast:1", "Rex", Company.Eats.FODDER, 2, 1, 1, 1, 35, false, new int[7], null), horse = new Company.One("beast:2", "Šemík", Company.Eats.FODDER, 17, 1, 29, 1, 500, false, new int[7], null),
                robot = new Company.One("robot:R", "R", Company.Eats.CHARGE, 1, 1, 0, 0, 90, true, new int[7], null), man = new Company.One("npc:B", "Bob", Company.Eats.CLEAN, 4, 8, 3, 25, 80, true, null, new Character());
        assertEquals(new Company.Room(true, 0, ""), Company.room(List.of(), 4, 4, 300));
        assertFalse(Company.room(List.of(man), 4, 4, 300).all(), "five men, four seats");
        assertEquals(new Company.Room(true, 35, ""), Company.room(List.of(man, dog, robot), 2, 4, 300), "the robot on the fourth seat, the dog on the load");
        assertEquals(125, Company.room(List.of(man, dog, robot), 3, 4, 300).kg(), 1e-9, "no seat left: both on the load");
        assertTrue(Company.room(List.of(horse), 1, 4, 300).why().contains("Šemík"));
    }

    @Test
    void aCarWithADogAndACartWithATeam() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        Production pr = plugin.production;
        Production.Building car = pr.build("Car", 2, "Car 1");
        car.with = Vehicles.PARTY;
        double bare = Vehicles.ride(pr, List.of(c)).load();
        Production.Beast rex = along(p, "Dogs");
        Vehicles.Ride r = Vehicles.ride(pr, List.of(c));
        assertTrue(r.rides());
        assertEquals(bare - Arena.FOES.get("dogs").massKg(), r.load(), 1e-9);
        for (int k = 0; k < 3; k++) along(p, "Horses");
        r = Vehicles.ride(pr, List.of(c));
        assertFalse(r.rides());
        assertTrue(r.why().startsWith("no room for"), r.why());
        pr.beasts.clear();
        car.with = "";
        Production.Building cart = null;
        for (String k : Production.KINDS.keySet()) if (cart == null && Production.KINDS.get(k).vehicle != null && Production.KINDS.get(k).vehicle.draught > 0 && Production.KINDS.get(k).vehicle.beast.isEmpty()) cart = pr.build(k, 2, k + " 1");
        assertNotNull(cart);
        cart.with = Vehicles.PARTY;
        Company.One team = Company.mouths(plugin, p).get(0);
        assertEquals(Vehicles.drive(cart).draught * 17.8, team.food(), 1e-9, "in winter hay");
        Travel.season = 2;
        assertEquals(0, Company.mouths(plugin, p).get(0).food(), 1e-9, "in summer they graze");
        Travel.season = 0;
        c.outside = true;
        assertEquals(team.food(), Company.awayFeed(plugin, pr, "Pens"), 1e-9, "the store at home feeds them not");
        double pace = Vehicles.ride(pr, List.of(c)).kmh("road", 99);
        plugin.roster.pop.bars.put(team.key() + "|FOOD", 0.5);
        assertEquals(pace * 6 / 8, Vehicles.ride(pr, List.of(c)).kmh("road", 99), 1e-9, "Advanced Starvation: Strength 8 less 2");
        plugin.roster.pop.bars.put(team.key() + "|WATER", 0.1);
        assertEquals(pace * 4 / 7, Vehicles.ride(pr, List.of(c)).kmh("road", 99), 1e-9, "Deadly Dehydration: Endurance 7 less 3");
        c.outside = false;
        assertEquals(0, Company.awayFeed(plugin, pr, "Pens"), 1e-9);
        assertNotNull(rex);
    }

    @Test
    void itIsToldOnTheTravelMenu() {
        PlayerMock p = player();
        Production.Beast rex = along(p, "Dogs");
        Travel.menu(plugin, p);
        assertTrue(page().toString().contains("Their day on the road: 2.1 portions of fodder"), page().toString());
        plugin.roster.pop.bars.put("beast:" + rex.id + "|FOOD", 0.7);
        Travel.menu(plugin, p);
        assertTrue(page().toString().contains("Going short: Rex") || page().toString().contains("(Minor Starvation)"), page().toString());
        assertEquals(List.of(), Company.of(plugin, UUID.randomUUID()));
    }
}
