package cz.lollywood.falloutak;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 41 (RULED 11-29): a creature's HP from its mass, the kill XP 5 × the harm it can do before it dies; TODO 28 (RULED 11-29,
 * `05d-MACHINES`): robots in the fight, their HP by the same rule at × 1, Isolation for EMP and Electrical, no shock but the EMP
 * effect in the hit part, their own melee when the gun is off, their fixed lairs on the world map.
 */
class BodiesAndRobotsTest extends MockGame {

    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); }

    /** The ruled HP (TODO 41 and 28, 11-29; the drones TODO 88, 11-30): each from its statblock's mass by the character formula. */
    static final Map<String, Integer> RULED = Map.ofEntries(
            Map.entry("raider", 26), Map.entry("dogs", 19), Map.entry("wolves", 27), Map.entry("boar", 39), Map.entry("tigers", 48),
            Map.entry("ticks", 17), Map.entry("spider", 24), Map.entry("ropak", 27), Map.entry("jozin", 46), Map.entry("krtek", 79),
            Map.entry("radmie", 95), Map.entry("krtek-old", 122), Map.entry("trhac", 195),
            Map.entry("work-robot", 36), Map.entry("security-robot", 46), Map.entry("security-robot-laser", 49), Map.entry("scurry-robot", 25),
            Map.entry("hover-robot", 24), Map.entry("lifter-robot", 72), Map.entry("humanoid-light", 40), Map.entry("humanoid-medium", 45),
            Map.entry("humanoid-heavy", 61), Map.entry("pacifier-robot", 53), Map.entry("tracked-robot", 115), Map.entry("behemoth-robot", 154),
            Map.entry("turret", 49), Map.entry("drone-fpv", 6), Map.entry("drone-bomber", 10), Map.entry("drone-recon", 4),
            Map.entry("drone-rifle", 21), Map.entry("drone-wheeled", 57), Map.entry("drone-tracked", 81));

    @Test
    void everyStatblocksHpComesFromItsSourcedMass() throws Exception {
        try (var in = Arena.class.getResourceAsStream("/data/arena-foes.json")) {
            for (JsonElement e : JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("rows")) {
                JsonObject o = e.getAsJsonObject();
                String k = o.get("key").getAsString();
                // every statblock's HP comes from its mass, the drones' too (TODO 88, RULED 11-30: "Drone HP - mass rule.")
                assertFalse(o.has("hp"), k + ": no HP is typed");
                assertTrue(o.has("mass_kg") && o.get("mass_kg").getAsDouble() > 0, k + ": its mass");
                assertFalse(o.get("mass_src").getAsString().isBlank(), k + ": where its mass is from");
            }
        }
        for (Map.Entry<String, Integer> r : RULED.entrySet()) assertEquals(r.getValue(), Arena.FOES.get(r.getKey()).hp(), r.getKey());
        Arena.Foe j = Arena.FOES.get("jozin");
        assertEquals(10, j.templateHp(), "a ghoul's template");
        assertEquals(Arena.FOES.get("jozin").hp(), Arena.FOES.get("jozin2").hp());
        assertEquals(Data.TEMPLATES.get("Human").hp(), Rules.BODY_TEMPLATE_HP, "a human's own HP in the formula");
        assertEquals(Data.TEMPLATES.get("Ghoul").hp(), j.templateHp(), "Jóžin's, a ghoul's");
        Battle.Target demo = new Battle.Target("raider");
        assertEquals(26, demo.hpMax, "the Battle tab's raider is a 70 kg man too");
        // the bosses stay bosses: the Radmie, the Trhač and the old Krtek far over anything common
        for (String boss : List.of("radmie", "trhac", "krtek-old"))
            for (String common : List.of("raider", "dogs", "wolves", "boar", "tigers", "ticks", "spider", "ropak"))
                assertTrue(Arena.FOES.get(boss).hp() > 1.9 * Arena.FOES.get(common).hp(), boss + " vs " + common);
    }

    @Test
    void theKillXpIsNineTimesTheHarmItCanDoBeforeItDies() {
        assertEquals(245 / 17.0, Battle.yardstickHit(2, 0.2), 1e-9, "the hunting rifle 12-28 through a raider's DT 2, DR 20 %");
        Battle.Target raider = Arena.target(Arena.FOES.get("raider"), "raider", new Random(1));
        assertEquals(7.5, Battle.perTurn(raider), 1e-9, "his 9mm pistol's 5-10 once a turn (7 AP, 4 a shot, 5 fired fast: one round of three at the target)");   // until 0.331.0 the 10mm's 8.5
        // Marek 12-01: *"XP should include the equipment in the calculation"*: the man met pays through what he wears
        assertEquals(Rules.killXp(raider.hpMax, Battle.yardstickHit(raider), 7.5), Battle.killXp(raider), "9 × 26 / his hit through his pieces × 7.5");
        assertEquals(Battle.killXp(raider), raider.xp, "set as it was made");
        assertEquals(122, Arena.xpOfKey("raider"), "the statblock named: 9 × 26 / 14.41 × 7.5 (its DT 2, DR 20 %); 138 with the 10mm");
        assertEquals(250, Arena.xpOfKey("250"), "the GM's own number");
        assertEquals(-1, Arena.xpOfKey("nonsense"));
        long dog = Arena.xpOfKey("dogs"), tiger = Arena.xpOfKey("tigers"), trhac = Arena.xpOfKey("trhac");
        assertTrue(dog > 0 && dog < 138 && tiger > 138 && trhac > tiger, dog + " / " + tiger + " / " + trhac);
        for (String k : Arena.FOES.keySet()) assertTrue(Arena.xpOfKey(k) > 0, k + ": a kill pays");
        // a robot's harm by its own gun
        Battle.Target sec = Arena.target(Arena.FOES.get("security-robot"), "x", new Random(1));
        assertEquals(25.5, Battle.perTurn(sec), 1e-9, "the 9mm SMG's burst of 10 once a turn (7 AP, 6 a burst): its centre third, 3 rounds (OPEN 42)");
        Battle.Target lifter = Arena.target(Arena.FOES.get("lifter-robot"), "x", new Random(1));
        assertTrue(Battle.killXp(lifter) > 2 * Rules.killXp(lifter.hpMax, Battle.yardstickHit(lifter.dt, lifter.dr), 8.5),
                "the burst raises a machine-gun robot's kill XP: " + Battle.killXp(lifter));
        // the kill is paid by the statblock: a figure out of the fight is beaten
        assertTrue(Battle.xpOf(sec) > 0);
    }

    @Test
    void aRobotsStatblockIsAMachinesWithItsOwnGunInGoodOrder() {
        Battle.Target t = Arena.target(Arena.FOES.get("security-robot"), "guard", new Random(3));
        assertTrue(t.machine && Battle.machine(t));
        assertTrue(t.shooter && !t.melee);
        assertEquals("9mm SMG", t.gun.name);
        assertEquals(t.gun.maxHealth, t.gunHealth, 1e-9, "its own gun, kept");
        assertEquals(0, t.runAway, "no morale");
        assertEquals("Robots and androids", t.kind, "Nemesis");
        assertEquals(190, t.massKg, 1e-9);
        assertEquals("punch", t.attack, "its own melee for when the gun is off");
        assertTrue(t.inFight());
        Battle.Target turret = Arena.target(Arena.FOES.get("turret"), "turret", new Random(3));
        assertTrue(turret.fixed && turret.shooter && !turret.armWorks(), "a turret: guns only, never moves");
        assertTrue(List.of("7.62 machine gun", "Rocket launcher", "Laser rifle").contains(turret.gun.name), turret.gun.name);
        Battle.Target pac = Arena.target(Arena.FOES.get("pacifier-robot"), "pacifier", new Random(3));
        assertTrue(pac.melee && !pac.shooter);
        assertEquals("Electrical", pac.attackType, "the electric arm");
        assertEquals(2, pac.isoDt);
        assertEquals(0.1, pac.isoDr, 1e-9);
        assertEquals(-0.2, Arena.FOES.get("work-robot").isoDr(), 1e-9, "most robots very low or negative: no clothes");
        for (Arena.Foe f : Arena.FOES.values()) if (f.machine()) {
            assertTrue(f.isoDt() <= 2 && f.isoDr() <= 0.2, f.key() + ": Isolation very low");
            assertEquals(0, f.meatKg(), 1e-9, f.key());
            assertEquals("Robots and androids", f.nemesis(), f.key());
            for (String w : f.weapons()) assertNotNull(Battle.GEAR.get(w), f.key() + ": " + w + " is ours");
        }
    }

    @Test
    void anEmpOrElectricalHitSwitchesOffTheHitPartsSystem() {
        Battle.Target t = Arena.target(Arena.FOES.get("security-robot"), "guard", new Random(3));
        assertTrue(Emp.robotOff(t, Rules.Part.HEAD, Emp.ROBOT_PART - 1).isEmpty(), "under 10: nothing");
        assertFalse(Emp.robotOff(t, Rules.Part.HEAD, Emp.ROBOT_PART).isEmpty());
        assertTrue(t.blind, "its sensors");
        String gun = Emp.robotHit(t, Rules.Part.RIGHT_ARM, 12);
        assertTrue(t.gunOff && gun.contains("fights on with its punch"), gun);
        assertFalse(t.gunWorks());
        assertTrue(t.armWorks() && t.inFight(), "its punch is left");
        assertFalse(Emp.robotOff(t, Rules.Part.LEFT_ARM, 10).isEmpty());
        assertTrue(t.meleeOff);
        assertFalse(t.inFight(), "nothing left to fight with");
        Battle.Target u = Arena.target(Arena.FOES.get("security-robot"), "guard 2", new Random(3));
        Emp.robotOff(u, Rules.Part.LEFT_LEG, 10);
        assertTrue(u.legsOff);
        assertTrue(Emp.robotOff(u, Rules.Part.TORSO, Emp.ROBOT_CORE - 1).isEmpty(), "the CPU and power hardened: 39 is not enough");
        assertFalse(u.stopped);
        Emp.robotOff(u, Rules.Part.GROIN, Emp.ROBOT_CORE);
        assertTrue(u.stopped && !u.inFight() && !u.dead, "stopped: out of the fight, whole");
        assertTrue(u.label().contains("STOPPED") && u.label().contains("legs off"), u.label());
        // a robot with no gun: either arm holds its melee
        Battle.Target w = Arena.target(Arena.FOES.get("work-robot"), "cart", new Random(3));
        assertTrue(w.inFight());
        Emp.robotOff(w, Rules.Part.RIGHT_ARM, 10);
        assertTrue(w.meleeOff && !w.inFight(), "its manipulator off");
        // a turret has no legs to lose; a living target has no systems
        Battle.Target tu = Arena.target(Arena.FOES.get("turret"), "turret", new Random(3));
        assertTrue(Emp.robotOff(tu, Rules.Part.RIGHT_LEG, 50).isEmpty());
        Battle.Target man = new Battle.Target("raider");
        assertTrue(Emp.robotOff(man, Rules.Part.TORSO, 100).isEmpty());
        assertFalse(man.stopped);
    }

    @Test
    void thePulseGrenadeGoesThroughItsIsolationToEveryPart() {
        Battle.Target w = Arena.target(Arena.FOES.get("work-robot"), "cart", new Random(3));
        assertEquals(120, Emp.robotLeft(w, 100), "Isolation 0 / −20 %: a bare machine lets more through");
        String r = Emp.robotPulse(w, 100);
        assertTrue(r.contains("= 120 HP") && w.stopped && w.blind && w.meleeOff && w.legsOff, r);
        Battle.Target pac = Arena.target(Arena.FOES.get("pacifier-robot"), "pacifier", new Random(3));
        assertEquals(88, Emp.robotLeft(pac, 100), "(100 − 2) × 0.9");
        assertEquals(38, Emp.passes(32, 0, -0.2), "the pulse pistol's least on a work robot");
        assertEquals(32, Emp.passes(32, 0, 0), "and on a security robot");
    }

    @Test
    void aMachineTakesNoDoseAndNoShock() {
        Battle.Target t = Arena.target(Arena.FOES.get("humanoid-light"), "android", new Random(3));
        StringBuilder log = new StringBuilder();
        Battle.dart(t, Battle.dose("Darts|Knockout darts"), 1, new Random(1), log);
        assertFalse(t.asleep || t.out);
        Battle.poisonDart(t, 120, log);
        assertEquals(0, t.poison, 1e-9);
        assertFalse(t.dead);
        assertEquals("", Battle.shock(t, 9, true, false, () -> 100));
        assertEquals(0, t.apLoss);
    }

    @Test
    void thePoisonBarAndTheSleepDartsFollowTheBody() {
        assertEquals(40, Battle.poisonMax(Arena.target(Arena.FOES.get("raider"), "r", new Random(1))), 1e-9, "a man's 40");
        assertEquals(40 * Math.cbrt(1000 / 70.0), Battle.poisonMax(Arena.target(Arena.FOES.get("radmie"), "r", new Random(1))), 1e-9);
        assertTrue(Battle.poisonMax(Arena.target(Arena.FOES.get("dogs"), "d", new Random(1))) < 30, "a dog's smaller body");
        Battle.Dose opium = Battle.dose("Darts|Opium darts"), tranq = Battle.dose("Darts|Tranquilliser darts");
        assertTrue(Battle.sleepRounds(opium, Arena.FOES.get("dogs").hp()) >= 0, "the dogs are small animals");
        assertTrue(Battle.sleepRounds(opium, Arena.FOES.get("ticks").hp()) >= 0, "the ticks too");
        assertEquals(-1, Battle.sleepRounds(opium, Arena.FOES.get("spider").hp()), "the spider is not");
        assertTrue(Battle.sleepRounds(tranq, Arena.FOES.get("tigers").hp()) >= 0, "a tiger is no longer LARGE");
        assertEquals(-1, Battle.sleepRounds(tranq, Arena.FOES.get("krtek").hp()), "a Krtek is");
    }

    @Test
    void theRobotsLairsAreFixedSightsAndNeverTalk() {
        assertEquals("Security robot", Arena.foe("robot:security-robot@somewhere").name());
        assertEquals("Lifter robot", Arena.foe("robot:lifter-robot@testplant").name());
        WorldMap.Src lair = null;
        for (WorldMap.Src l : Travel.map.lairs) if (l.key.equals("robot:lifter-robot@testplant")) lair = l;
        assertNotNull(lair, "the made-up robots' lair of the test map");
        assertTrue(lair.boss, "fixed: it neither breeds nor moves");
        WorldMap.Kind k = Travel.map.kinds.get("robot:lifter-robot@testplant");
        assertNotNull(k);
        assertEquals(0, k.hostile(), 1e-9, "they fight only if attacked");
        assertEquals("sight", k.peace());
        assertFalse(k.people());
        assertFalse(Talks.talks(k), "robots do not talk");
        assertEquals(72, (int) Math.round(k.hp()));
        WorldMap.Encounter e = WorldMap.draw(List.of(new WorldMap.Row(k, 0, 1)), new Random(1));
        assertEquals(2, e.count(), "the lair's group");
    }

    private void enemies(Battle.Fight f) { for (int i = 0; i < 200 && f.enemyPhase && !f.over; i++) server.getScheduler().performTicks(20); }

    @Test
    void onTheBattleMapTheyFightBackTheGrenadeWrecksThemAndAGunOffMeansTheirMelee() {
        PlayerMock a = player();
        Character c = plugin.character(a);
        // the test plant's lifter robots (an iron golem: MockBukkit has no copper golem's size), hunted: they do not run, they fight back
        Travel.Met m = new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("robot:lifter-robot@testplant"), "sight", 2), true);
        m.hunt = true;
        Travel.scene.add(m);
        Travel.sceneTerrain = "field";
        String r = Travel.battleMap(plugin, a, Arena.Mode.HUNT);
        assertFalse(r.startsWith("!"), r);
        Battle.State s = plugin.battle.state(a);
        Battle.Fight f = s.fight;
        assertEquals(2, f.targets.size());
        UUID first = null;
        for (Map.Entry<UUID, Battle.Target> en : f.targets.entrySet()) {
            assertTrue(en.getValue().machine && !en.getValue().flees, "a robot attacked fights back");
            assertEquals(72, en.getValue().hpMax);
            if (first == null) first = en.getKey();
        }
        Battle.Target t = f.targets.get(first);
        Entity e = server.getEntity(first);
        StringBuilder log = new StringBuilder();
        plugin.battle.emp(a, s, c, e.getLocation(), log);
        assertTrue(t.dead, "EMP 100-150 × 1.1 through its Isolation 0 / −10 %, 72 HP: " + log);
        assertTrue(log.toString().contains("WRECKED"), log.toString());
        // the other one, hit by a shooter it cannot sense: no morale, it does not run (TODO 28)
        UUID second = null;
        for (UUID u : f.targets.keySet()) if (!u.equals(first)) second = u;
        Battle.Target t2 = f.targets.get(second);
        server.getEntity(second).teleport(a.getLocation().clone().add(0, 0, 40));
        t2.hurtSinceTurn = true;
        t2.byParty = true;
        said(a);
        plugin.battle.endTurnFor(a);
        enemies(f);
        server.getScheduler().performTicks(400);
        String held = said(a);
        assertFalse(t2.flees, "a robot holds or fights: " + held);
        plugin.battle.stop(a);
        Travel.scene.clear();
        // a security robot whose gun the current switched off fights with its punch
        String key = "robot:security-robot@test";
        Travel.map.kinds.put(key, new WorldMap.Kind(key, "the test guards [made up]", 1, 1, 1.0, new double[]{1, 1, 1, 1}, "sight", 1, 1, 46, 1));
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get(key), "fight", 1), true));
        Travel.sceneTerrain = "field";
        r = Travel.battleMap(plugin, a, Arena.Mode.AMBUSH);
        assertFalse(r.startsWith("!"), r);
        Battle.Fight g = plugin.battle.state(a).fight;
        UUID gu = g.targets.keySet().iterator().next();
        Battle.Target guard = g.targets.get(gu);
        assertTrue(guard.shooter);
        Location near = a.getLocation().clone().add(2, 0, 0);   // beside him: it hears him (TODO 26)
        near.setDirection(a.getLocation().toVector().subtract(near.toVector()));
        server.getEntity(gu).teleport(near);
        Emp.robotHit(guard, Rules.Part.RIGHT_ARM, 15);
        said(a);
        plugin.battle.endTurnFor(a);
        enemies(g);
        server.getScheduler().performTicks(400);
        String heard = said(a);
        assertTrue(guard.melee, "its punch now: " + heard + " | " + guard.label());
        assertTrue(heard.contains("gun is off: it fights with its punch"), heard);
        plugin.battle.stop(a);
    }

    @Test
    void thePacifiersElectricArmGoesThroughHisIsolationAndActsAsAnEmp() {
        PlayerMock a = player();
        Character c = plugin.character(a);
        assertNull(c.fit(Data.IMPLANTS.get("Neural Link"), 2, null));
        String key = "robot:pacifier-robot@test";
        Travel.map.kinds.put(key, new WorldMap.Kind(key, "the test pacifier [made up]", 1, 1, 1.0, new double[]{1, 1, 1, 1}, "sight", 1, 1, 53, 1));
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get(key), "fight", 1), true));
        Travel.sceneTerrain = "field";
        assertFalse(Travel.battleMap(plugin, a, Arena.Mode.AMBUSH).startsWith("!"));
        Battle.Fight g = plugin.battle.state(a).fight;
        UUID pu = g.targets.keySet().iterator().next();
        Battle.Target pac = g.targets.get(pu);
        assertEquals("Electrical", pac.attackType);
        Location near = a.getLocation().clone().add(1, 0, 0);   // within its reach
        near.setDirection(a.getLocation().toVector().subtract(near.toVector()));
        server.getEntity(pu).teleport(near);
        plugin.battle.d100 = () -> 2;   // it hits (not a crit's 1)
        said(a);
        plugin.battle.endTurnFor(a);
        enemies(g);
        server.getScheduler().performTicks(400);
        String heard = said(a);
        assertTrue(heard.contains("electric arm") && heard.contains("Electrical; your Isolation DT"), heard);
        assertTrue(Emp.anyOff(c), "20-30 through no Isolation switches his Neural Link off: " + heard);
        plugin.battle.stop(a);
    }
}
