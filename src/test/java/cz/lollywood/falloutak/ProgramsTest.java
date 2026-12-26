package cz.lollywood.falloutak;

import org.bukkit.entity.LivingEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** TODO 230: his own robots and drones programmed: written once for a model, run by every one of ours; who walks along, what each program does, the fight. */
class ProgramsTest extends MockGame {
    private static final String ME = "00000000-0000-0000-0000-000000000001";

    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void clean() {
        Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); Travel.season = 1;
        if (plugin != null && plugin.roster != null) { plugin.roster.pop.programs.clear(); plugin.roster.pop.people.removeIf(p -> Machines.SPECIES.equals(p.species)); }
    }

    private static Character hacker(double cs, String... perks) {
        Character c = new Character();
        c.points[Rules.skillIndex("Computer Science")] += cs - c.skill("Computer Science");
        for (String p : perks) c.perks.add(new Character.Feat(p, "", ""));
        return c;
    }

    private static Population.Person robot(Population pop, String foe) {
        Population.Person p = Machines.keep(pop, "Unit", foe, null, 30, 40, 0);
        Machines.wake(p, "Diggers");
        return p;
    }

    private static void give(Population pop, String foe, Programs.Task t, int v) { pop.programs.computeIfAbsent(Programs.key(foe, t), k -> new Programs.Program()).version = v; }

    @Test
    void writtenOnceForAModelByTheAnimalsClock() {
        Population pop = new Population();
        Character c = hacker(90);
        assertEquals(90, Programs.need(pop, "drone-rifle", Programs.Task.FIGHT, 1));
        assertEquals(110, Programs.need(pop, "humanoid-light", Programs.Task.FIGHT, 1), "a Tier IV machine 20 more");
        assertEquals(210, Programs.need(pop, "drone-rifle", Programs.Task.FIGHT, 5));
        assertEquals(42, Programs.days(pop, "drone-rifle", Programs.Task.FIGHT, 1, c), "six weeks at the need");
        assertEquals(21, Programs.days(pop, "drone-rifle", Programs.Task.FIGHT, 1, hacker(140)), "twice as fast at 50 over");
        assertEquals(21, Programs.days(pop, "drone-rifle", Programs.Task.FIGHT, 1, hacker(90, "Power User")));
        assertTrue(Programs.write(pop, "drone-rifle", Programs.Task.FIGHT, ME, hacker(89)).startsWith("! Computer Science 89 of 90"));
        assertTrue(Programs.write(pop, "lifter-robot", Programs.Task.FIGHT, ME, hacker(300)).startsWith("! that body"));
        assertFalse(Programs.write(pop, "drone-rifle", Programs.Task.FIGHT, ME, c).startsWith("!"));
        assertTrue(Programs.write(pop, "work-robot", Programs.Task.CARRY, ME, c).startsWith("! you are writing"), "one at a time under 150");
        assertFalse(Programs.write(pop, "work-robot", Programs.Task.CARRY, ME, hacker(150)).startsWith("!"), "two from 150");
        assertEquals(0, Programs.version(pop, "drone-rifle", Programs.Task.FIGHT));
        pop.worldHours += 24 * 42;
        assertEquals(1, Programs.version(pop, "drone-rifle", Programs.Task.FIGHT), "from its hour");
        Programs.settle(pop);
        assertEquals(1, Programs.version(pop, "drone-rifle", Programs.Task.FIGHT), "not counted twice");
        assertEquals(120, Programs.need(pop, "drone-rifle", Programs.Task.FIGHT, 2));
        assertEquals(14, Programs.days(pop, "drone-rifle", Programs.Task.FIGHT, 2, hacker(120)), "the version's number in weeks");
        // a sister model: 60 % of the need, half the days
        give(pop, "security-robot", Programs.Task.WATCH, 1);
        assertEquals(30, Programs.need(pop, "security-robot-laser", Programs.Task.WATCH, 1));
        assertEquals(7, Programs.days(pop, "security-robot-laser", Programs.Task.WATCH, 1, hacker(30)));
        give(pop, "security-robot", Programs.Task.WATCH, 5);
        assertTrue(Programs.write(pop, "security-robot", Programs.Task.WATCH, ME, hacker(300)).startsWith("! there is nothing better"));
        for (String foe : Programs.CAN.keySet()) assertTrue(Arena.FOES.containsKey(foe), foe);
    }

    @Test
    void whoWalksAlongAndWhatTheyDoThere() {
        Population pop = new Population();
        pop.groupOrNew("Diggers");
        Population.Person a = robot(pop, "lifter-robot"), b = robot(pop, "security-robot"), t = robot(pop, "turret");
        assertEquals(3, Programs.robots(pop).size());
        assertEquals(1, Programs.most(49));
        assertEquals(4, Programs.most(150));
        assertTrue(Programs.take(pop, t, ME, 300).startsWith("!"), "bolted down");
        assertFalse(Programs.take(pop, a, ME, 20).startsWith("!"));
        assertTrue(Programs.take(pop, b, ME, 20).startsWith("! 1 walk with you"));
        assertFalse(Programs.take(pop, b, ME, 50).startsWith("!"));
        assertEquals(0, Population.workXp(b.activity), "no worker while away");
        assertEquals(0, Programs.packs(pop), 1e-9, "without the program it only walks");
        give(pop, "lifter-robot", Programs.Task.CARRY, 1);
        assertEquals(150, Programs.packs(pop), 1e-9, "a quarter of 600 kg");
        give(pop, "lifter-robot", Programs.Task.CARRY, 3);
        assertEquals(180, Programs.packs(pop), 1e-9);
        give(pop, "security-robot", Programs.Task.WATCH, 1);
        give(pop, "turret", Programs.Task.WATCH, 5);
        assertEquals(4, Programs.guards(pop), 1e-9, "the one with a player guards no base; the turret 5.0 as four dogs");
        assertFalse(Programs.home(b).startsWith("!"));
        assertEquals(6, Programs.guards(pop), 1e-9);
        assertTrue(Programs.home(b).startsWith("!"));
        PlayerMock p = player();
        assertEquals(0, Programs.eyes(pop, List.of(p)));
        b.with = p.getUniqueId().toString();
        assertEquals(1, Programs.eyes(pop, List.of(p)));
        assertNull(Programs.boost(pop, List.of(p), 2, null));
        Population.Person s = robot(pop, "scurry-robot");
        s.with = b.with;
        give(pop, "scurry-robot", Programs.Task.SEARCH, 1);
        double[] r = Programs.boost(pop, List.of(p), 2, null);
        int junk = -1, small = -1;
        for (int i = 0; i < Forage.CATCHES.size(); i++) { if (Forage.CATCHES.get(i).key().equals("junk")) junk = i; if (Forage.CATCHES.get(i).key().equals("small")) small = i; }
        assertEquals(1.25, r[junk], 1e-9);
        assertEquals(1, r[small], 1e-9);
        assertEquals(1.125, Programs.boost(pop, List.of(p), 4, null)[junk], 1e-9, "one serves two");
    }

    @Test
    void aGunDroneWithAProgramNeedsNobodyAndNoLink() {
        Production.Drone rifle = Production.DESIGNS.values().stream().filter(d -> d.name.equals("Rifle drone")).findFirst().orElseThrow().drone;
        Production.Drone fpv = Production.DESIGNS.values().stream().filter(d -> d.name.equals("FPV strike drone")).findFirst().orElseThrow().drone;
        Production.Drone hunter = Production.DESIGNS.values().stream().filter(d -> d.name.equals("Autonomous hunter drone")).findFirst().orElseThrow().drone;
        player();
        assertFalse(Programs.alone(rifle));
        assertTrue(Jammer.radio(rifle) && Programs.alone(hunter));
        give(plugin.roster.pop, "drone-rifle", Programs.Task.FIGHT, 2);
        assertTrue(Programs.alone(rifle) && !Jammer.radio(rifle), "nothing to jam");
        assertFalse(Programs.alone(fpv));
        assertEquals(70, Programs.aim(rifle, Arena.FOES.get(rifle.foe), 30));
        assertEquals(120, Programs.aim(rifle, Arena.FOES.get(rifle.foe), 120), "its owner's when better");
        assertEquals(Arena.FOES.get(hunter.foe).skill(), Programs.aim(hunter, Arena.FOES.get(hunter.foe), 10));
    }

    @Test
    void hisRobotFightsBesideHimAndItsWoundsStay() {
        PlayerMock p = player();
        Population pop = plugin.roster.pop;
        pop.groupOrNew("Diggers");
        Population.Person r = robot(pop, "security-robot");
        r.name = "Karel";
        r.with = p.getUniqueId().toString();
        give(pop, "security-robot", Programs.Task.FIGHT, 3);
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("raiders:pond"), "fight", 2), true));
        Travel.sceneTerrain = "field";
        String said = Travel.battleMap(plugin, p, Arena.Mode.AMBUSH);
        assertFalse(said.startsWith("!"), said);
        Battle.State s = plugin.battle.state(p);
        Map.Entry<java.util.UUID, Battle.Target> e = s.fight.targets.entrySet().stream().filter(x -> Programs.is(x.getValue())).findFirst().orElseThrow();
        Battle.Target t = e.getValue();
        assertTrue(t.ally && t.paid && p.getUniqueId().equals(t.beastOf));
        assertEquals(30, t.hp, "the HP it has");
        assertEquals(Arena.FOES.get("security-robot").skill() + 20, t.skill);
        assertNotNull((LivingEntity) server.getEntity(e.getKey()));
        assertEquals(1, Training.wordAp(plugin.character(p), t), "a word by Computer Science");
        t.hp = 12;
        assertNull(Programs.after(pop, s.fight, t));
        assertEquals(12, r.hp);
        t.dead = true;
        String gone = Programs.after(pop, s.fight, t);
        assertTrue(gone.contains("4 Machine wreck"), gone);
        assertNull(pop.person("Karel"));
        assertFalse(s.fight.spoils.get(p.getUniqueId()).isEmpty());
    }

    @Test
    void itIsMendedAtTheBaseAndEveryActionIsAButton() {
        PlayerMock p = player();
        Population pop = plugin.roster.pop;
        pop.groupOrNew("Diggers");
        Population.Person r = robot(pop, "work-robot");
        Character c = plugin.character(p);
        c.points[Rules.skillIndex("Engineering")] = 0;
        assertTrue(Programs.mend(plugin, p, r).startsWith("! Engineering"));
        c.points[Rules.skillIndex("Engineering")] = 200;
        plugin.base.takeUnits("Machinery", 3, 0, plugin.base.count("Machinery", 3, 0));
        assertTrue(Programs.mend(plugin, p, r).startsWith("! no Machinery"));
        plugin.base.putThing("Machinery", 3, 1, Production.TYPES.get("Machinery").items.stream().filter(n -> n.tier == 3 && n.rarity == 1).findFirst().orElseThrow().name, 1);
        assertFalse(Programs.mend(plugin, p, r).startsWith("!"));
        assertEquals(r.hpMax, r.hp);
        c.points[Rules.skillIndex("Computer Science")] = 200;
        assertEquals(List.of("work-robot"), Programs.models(pop, p));
        Menus.actions(p);
        assertEquals("Robots and programs", click("Robots and programs (1)").title());
        click("Program the work robot");
        click("Write \"carry\" 1.0");
        assertTrue(pop.programs.containsKey(Programs.key("work-robot", Programs.Task.CARRY)));
        Programs.page(plugin, p);
        click("Take " + r.name + " along");
        assertEquals(p.getUniqueId().toString(), r.with);
        click("Send " + r.name + " home");
        assertEquals("", r.with);
    }
}
