package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** A machine taken over by Computer Science (TODO 230, the skills audit), the perks Power User, Backdoor and Daemon, the hack written at the base. */
class HackTest extends MockGame {
    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); Travel.season = 1; }

    private static Battle.Target machine(String foe) { return Arena.target(Arena.FOES.get(foe), foe, new Random(1)); }

    private static Character coder(double cs, String... perks) {
        Character c = new Character();
        c.points[Rules.skillIndex("Computer Science")] = 0;
        c.points[Rules.skillIndex("Computer Science")] = cs - c.skill("Computer Science");
        for (String p : perks) c.perks.add(new Character.Feat(p, "", ""));
        return c;
    }

    @Test
    void theNeedGrowsWithTheMachineAndAWrittenHackEasesIt() {
        int drone = Hack.need("drone-rifle", false, false), guard = Hack.need("security-robot", false, false), heavy = Hack.need("humanoid-heavy", false, false), giant = Hack.need("behemoth-robot", false, false);
        assertTrue(drone < guard && guard < heavy && heavy < giant && giant <= Rules.SKILL_MAX, drone + " " + guard + " " + heavy + " " + giant);
        assertTrue(guard >= 120 && guard <= 140, "a security robot about 131: " + guard);
        assertEquals(guard - Hack.WRITTEN, Hack.need("security-robot", true, false));
        assertEquals(guard - Hack.OFF, Hack.need("security-robot", false, true));
        assertEquals(Hack.kind("security-robot"), Hack.kind("security-robot-laser"), "one make, one hack");
        for (Arena.Foe f : Arena.FOES.values()) if (f.machine()) assertTrue(Hack.need(f.key(), false, false) >= Hack.LEAST, f.key());
    }

    @Test
    void atTheNeedHeIsInBelowItHeMayTryAndPowerUserTriesTwice() {
        Population pop = new Population();
        UUID me = UUID.randomUUID();
        Battle.Target t = machine("security-robot");
        assertTrue(Hack.open(t));
        assertFalse(Hack.open(Arena.target(Arena.FOES.get("raider"), "x", new Random(1))), "never a man");
        assertNull(Hack.crack(coder(Hack.need("security-robot", false, false)), me, pop, t, false, () -> 100), "sure at the need");
        assertTrue(t.ally && t.paid && !t.daemon && me.equals(t.hacker));
        assertFalse(Hack.open(t), "it is ours");
        assertTrue(Hack.waits(t), "it waits for an order");
        t.ordered = true;
        assertFalse(Hack.waits(t));
        assertTrue(Hack.waits(t), "one order, one turn");
        // below it
        Battle.Target u = machine("security-robot");
        Character c = coder(60);
        double ch = Hack.chance(c, pop, u, false);
        assertEquals(100.0 * 60 / Hack.need("security-robot", false, false), ch, 1e-9);
        assertTrue(Hack.crack(c, me, pop, u, false, () -> 100).contains("shuts you out"));
        assertTrue(Hack.crack(c, me, pop, u, false, () -> 1).startsWith("!"), "once a fight");
        Battle.Target v = machine("security-robot");
        Character twice = coder(60, "Power User");
        assertTrue(Hack.crack(twice, me, pop, v, false, () -> 100).contains("once more"));
        assertNull(Hack.crack(twice, me, pop, v, true, () -> 1), "the second try");
        assertTrue(v.stopped && !v.ally && v.outOfIt(), "switched off, whole");
        assertTrue(new Loot.Body(v, new Random(1)).stopped);
    }

    @Test
    void backdoorOpensAKindAgainAndADaemonFightsByItself() {
        Population pop = new Population();
        UUID me = UUID.randomUUID();
        Character c = coder(150, "Backdoor", "Daemon");
        Battle.Target a = machine("security-robot");
        assertNull(Hack.crack(c, me, pop, a, false, () -> 100));
        assertTrue(a.daemon);
        assertEquals(150, a.skill, "with his Computer Science as its skill");
        assertFalse(Hack.waits(a));
        c.points[Rules.skillIndex("Computer Science")] -= 140;
        assertEquals(100, Hack.chance(c, pop, machine("security-robot-laser"), false), 1e-9, "a system once got into stays open");
        assertTrue(Hack.chance(c, pop, machine("humanoid-heavy"), false) < 10);
        c.perks.clear();
        assertTrue(Hack.chance(c, pop, machine("security-robot"), false) < 10);
        assertEquals(0, Hack.orderAp(coder(100)));
        assertEquals(1, Hack.orderAp(coder(99)));
    }

    @Test
    void aHackIsWrittenAtTheBaseInDays() {
        Population pop = new Population();
        assertTrue(Hack.write(pop, coder(10), "security-robot").startsWith("!"), "the need is a gate there, never a roll");
        Character c = coder(Hack.writeNeed("security-robot"));
        assertFalse(Hack.write(pop, c, "security-robot").startsWith("!"));
        assertTrue(Hack.write(pop, c, "security-robot-laser").startsWith("!"), "being written");
        assertFalse(Hack.written(pop, "security-robot"));
        pop.worldHours += 24 * Hack.days("security-robot", false);
        assertTrue(Hack.written(pop, "security-robot") && Hack.written(pop, "security-robot-laser"));
        assertEquals(Hack.days("security-robot", false) / 2, Hack.days("security-robot", true), 1e-9, "Power User: half the time");
        assertTrue(Hack.state(pop, "security-robot").contains("written"));
        assertEquals(100, Hack.chance(c, pop, machine("security-robot"), false), 1e-9);
    }

    @Test
    void inAFightItTurnsOnItsOwnAndStandsWholeAfterIt() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        c.points[Rules.skillIndex("Computer Science")] += 290;
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("raiders:pond"), "fight", 2), true));
        Travel.sceneTerrain = "field";
        String r = Travel.battleMap(plugin, p, Arena.Mode.AMBUSH);
        assertFalse(r.startsWith("!"), r);
        Battle.State s = plugin.battle.state(p);
        s.ap = s.apAtAnchor = 40;
        s.enemyTurn = false;
        UUID u = s.fight.dummies.get(0);
        assertTrue(Hack.near(p, plugin.battle, s).isEmpty(), "men have no radio in them");
        Battle.Target t = machine("security-robot");
        s.fight.targets.put(u, t);
        server.getEntity(u).teleport(p.getLocation().add(0, 0, 8));
        assertEquals(List.of(u), Hack.near(p, plugin.battle, s));
        long xp = c.xp;
        String said = Hack.act(p, plugin.battle, u, false);
        assertTrue(said.contains("is yours"), said);
        assertEquals(34, s.ap);
        assertTrue(c.xp > xp, "its kill XP at once");
        assertEquals(Npcs.group(Npcs.Side.PARTY), t.group);
        assertEquals(List.of(u), Hack.mine(p, s));
        assertFalse(Hack.order(p, plugin.battle, u).startsWith("!"));
        assertTrue(Hack.mine(p, s).isEmpty(), "ordered already");
        assertEquals(1, Hack.afterFight(s.fight).size());
        assertTrue(t.stopped);
        assertEquals(0, Hack.afterFight(s.fight).size(), "once");
        plugin.battle.stop(p);
    }
}
