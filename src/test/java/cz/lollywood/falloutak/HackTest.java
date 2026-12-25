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
    void theKeyGrowsWithTheMachine() {
        int drone = Hack.length("drone-rifle"), guard = Hack.length("security-robot"), heavy = Hack.length("humanoid-heavy"), giant = Hack.length("behemoth-robot");
        assertTrue(drone < guard && guard < heavy && heavy < giant && giant <= 20, drone + " " + guard + " " + heavy + " " + giant);
        assertEquals(9, guard, "a security robot about 131 strong");
        assertEquals(5, Hack.half("security-robot"));
        for (Arena.Foe f : Arena.FOES.values()) if (f.machine()) assertTrue(Hack.length(f.key()) >= 2, f.key());
        assertEquals(0, Hack.reads(coder(49)));
        assertEquals(1, Hack.reads(coder(50)));
        assertEquals(3, Hack.reads(coder(150)));
        assertEquals(6, Hack.reads(coder(150, "Power User")));
    }

    @Test
    void theAccessPointIsItsLinkOrThePortOnItsBody() {
        Battle.Fight f = new Battle.Fight("the machines");
        Battle.Target lone = machine("security-robot"), other = machine("security-robot"), kite = machine("drone-kite");
        lone.group = other.group = 1;
        kite.group = 2;
        f.targets.put(UUID.randomUUID(), lone);
        assertFalse(Hack.linked(f, lone), "alone with its last order: it speaks with nobody");
        assertEquals(Hack.PORT, Hack.reach(f, lone, Hack.BEST));
        f.targets.put(UUID.randomUUID(), other);
        assertTrue(Hack.linked(f, lone), "two of them speak with each other");
        assertEquals(Hack.RADIO, Hack.reach(f, lone, "Software radio"));
        assertEquals(10, Hack.reach(f, lone, "Rewired handset"));
        assertEquals(40, Hack.reach(f, lone, "Cognitive radio"));
        assertEquals(Hack.PORT, Hack.reach(f, lone, ""), "no radio: only its port (the 212th)");
        for (String r : Hack.RADIOS.keySet()) assertNotNull(Production.design("Alarms", r), r);
        lone.linkLost = true;
        assertFalse(Hack.linked(f, lone), "a jammer cuts it: nothing to listen to");
        kite.operator = UUID.randomUUID();
        assertFalse(Hack.linked(f, kite), "on a wire");
        Battle.Target fpv = machine("drone-fpv");
        fpv.operator = UUID.randomUUID();
        assertTrue(Hack.linked(null, fpv), "flown over the radio");
        Battle.Target soldier = machine("security-robot");
        soldier.net = true;
        assertTrue(Hack.linked(null, soldier), "commanded");
    }

    @Test
    void heListensThenReadsItsKeyWhichNeverChanges() {
        Population pop = new Population();
        Battle.Target t = machine("security-robot");
        assertTrue(Hack.open(t));
        assertFalse(Hack.open(Arena.target(Arena.FOES.get("raider"), "x", new Random(1))), "never a man");
        assertFalse(Hack.look(pop, coder(20), t, () -> 51).isEmpty(), "Computer Science 20 of 40: a roll at 50 %");
        assertTrue(Hack.look(pop, coder(20), t, () -> 50).isEmpty());
        assertTrue(pop.models.contains("security-robot"));
        assertTrue(Hack.look(pop, coder(40), t, () -> 100).isEmpty(), "sure at the need");
        String k0 = Hack.key(t);
        assertEquals(9, k0.replace(" ", "").length());
        assertEquals("_________", k0.replace(" ", ""));
        Battle.Target best = machine("security-robot");
        assertEquals(3, Hack.go(coder(100), best, true, () -> 100), "the cognitive radio finds one more");
        assertEquals(0, Hack.go(coder(25), best, true, () -> 51), "but teaches nobody");
        assertEquals(2, Hack.go(coder(100), t, () -> 100));
        String k1 = Hack.key(t).replace(" ", "");
        assertEquals(7, k1.chars().filter(ch -> ch == '_').count());
        assertEquals(0, Hack.go(coder(25), t, () -> 51), "under 50 a roll for one");
        assertEquals(1, Hack.go(coder(25), t, () -> 50));
        String k2 = Hack.key(t).replace(" ", "");
        for (int i = 0; i < 9; i++) if (k1.charAt(i) != '_') assertEquals(k1.charAt(i), k2.charAt(i), "what is read stays, and it never changes");
        Hack.go(coder(300), t, () -> 100);
        assertEquals(9, t.key, "never more than there are");
        assertFalse(Hack.key(t).contains("_"));
    }

    @Test
    void backdoorStaysOpenToAModelAndToItsNet() {
        Character c = coder(150, "Backdoor", "Daemon");
        UUID me = UUID.randomUUID();
        Battle.Fight f = new Battle.Fight("the machines");
        Battle.Target a = machine("security-robot"), b = machine("humanoid-heavy"), far = machine("humanoid-heavy");
        a.group = b.group = 1;
        far.group = 2;
        a.net = b.net = far.net = true;
        for (Battle.Target t : List.of(a, b, far)) f.targets.put(UUID.randomUUID(), t);
        assertFalse(Hack.back(f, c, me, a));
        Hack.force(c, me, a, false);
        assertTrue(a.ally && a.paid && a.daemon && me.equals(a.hacker));
        assertEquals(150, a.skill, "with his Computer Science as its skill");
        assertFalse(Hack.waits(a));
        assertTrue(Hack.back(f, c, me, b), "the others of its net");
        assertFalse(Hack.back(f, c, me, far), "not another's");
        assertTrue(Hack.back(null, c, me, machine("security-robot")), "a model once got into");
        c.perks.clear();
        assertFalse(Hack.back(f, c, me, b));
        Battle.Target o = machine("security-robot");
        Hack.force(coder(100), me, o, false);
        assertTrue(Hack.waits(o), "without a Daemon it waits for an order");
        o.ordered = true;
        assertFalse(Hack.waits(o));
        assertTrue(Hack.waits(o), "one order, one turn");
        assertEquals(0, Hack.orderAp(coder(100)));
        assertEquals(1, Hack.orderAp(coder(99)));
    }

    @Test
    void aHackIsMuchSkilledWorkAndForOneModelOnly() {
        Population pop = new Population();
        int need = Hack.writeNeed(pop, "security-robot");
        assertTrue(need >= 125 && need <= 140, "" + need);
        assertTrue(Hack.write(pop, coder(need - 1), "security-robot").startsWith("!"), "the need is a gate there, never a roll");
        Character c = coder(need);
        double d = Hack.days(pop, "security-robot", c);
        assertTrue(d >= 25 && d <= 28, "about a month of evenings: " + d);
        assertEquals(Math.ceil(d / 2), Hack.days(pop, "security-robot", coder(2 * need)), 1, "twice the skill, half the days");
        assertEquals(Math.ceil(d / 2), Hack.days(pop, "security-robot", coder(need, "Power User")), 1);
        assertFalse(Hack.write(pop, c, "security-robot").startsWith("!"));
        assertTrue(Hack.write(pop, c, "security-robot").startsWith("!"), "being written");
        assertFalse(Hack.written(pop, "security-robot"));
        assertFalse(Hack.adapts(pop, "security-robot-laser"));
        pop.worldHours += 24 * d;
        assertTrue(Hack.written(pop, "security-robot"));
        assertFalse(Hack.written(pop, "security-robot-laser"), "the exact model");
        assertTrue(Hack.adapts(pop, "security-robot-laser") && !Hack.adapts(pop, "humanoid-heavy"));
        assertTrue(Hack.writeNeed(pop, "security-robot-laser") <= Math.ceil(0.6 * Hack.strength("security-robot-laser")) + 1e-9);
        assertTrue(Hack.state(pop, "security-robot").contains("anybody"));
    }

    @Test
    void inAFightStepByStepAndAWrittenOneAtOnce() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        c.points[Rules.skillIndex("Computer Science")] = 0;
        c.points[Rules.skillIndex("Computer Science")] = 150 - c.skill("Computer Science");
        p.getInventory().addItem(Items.made(Production.design("Alarms", "Software radio"), 1, 100));
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("raiders:pond"), "fight", 3), true));
        Travel.sceneTerrain = "field";
        String r = Travel.battleMap(plugin, p, Arena.Mode.AMBUSH);
        assertFalse(r.startsWith("!"), r);
        Battle.State s = plugin.battle.state(p);
        s.ap = s.apAtAnchor = 40;
        s.enemyTurn = false;
        UUID u = s.fight.dummies.get(0), v = s.fight.dummies.get(1);
        assertTrue(Hack.near(p, plugin.battle, s).isEmpty(), "men have no radio in them");
        Battle.Target t = machine("security-robot"), w = machine("security-robot-laser");
        t.group = w.group = 7;
        s.fight.targets.put(u, t);
        s.fight.targets.put(v, w);
        server.getEntity(u).teleport(p.getLocation().add(0, 0, 18));
        server.getEntity(v).teleport(p.getLocation().add(0, 0, 25));
        assertEquals(List.of(u), Hack.near(p, plugin.battle, s), "its link from 20 blocks");
        assertEquals("", Hack.mute(p, plugin.battle, s));
        org.bukkit.inventory.ItemStack[] gear = s.saved;
        s.saved = new org.bukkit.inventory.ItemStack[0];
        assertTrue(Hack.near(p, plugin.battle, s).isEmpty(), "no radio, no link");
        assertTrue(Hack.mute(p, plugin.battle, s).contains("speaks over the radio"), "and he is told why");
        s.saved = gear;
        assertTrue(Hack.act(p, plugin.battle, u, "go").startsWith("!"), "looked over first");
        assertFalse(Hack.act(p, plugin.battle, u, "look").startsWith("!"));
        assertEquals(38, s.ap);
        assertTrue(Hack.act(p, plugin.battle, u, "take").startsWith("!"), "its key first");
        Hack.act(p, plugin.battle, u, "go");
        assertEquals(3, t.key);
        assertTrue(Hack.act(p, plugin.battle, u, "off").startsWith("!"), "3 of the 5 the emergency stop asks");
        Hack.act(p, plugin.battle, u, "go");
        Hack.act(p, plugin.battle, u, "go");
        assertEquals(29, s.ap);
        long xp = c.xp;
        String said = Hack.act(p, plugin.battle, u, "take");
        assertTrue(said.contains("is yours"), said);
        assertEquals(27, s.ap);
        assertTrue(c.xp > xp, "its kill XP at once");
        assertEquals(Npcs.group(Npcs.Side.PARTY), t.group);
        assertEquals(List.of(u), Hack.mine(p, s));
        assertFalse(Hack.order(p, plugin.battle, u).startsWith("!"));
        assertTrue(Hack.mine(p, s).isEmpty(), "ordered already");
        // a written hack: no skill, no key, at once; the laser one speaks with nobody now, so by its port
        c.points[Rules.skillIndex("Computer Science")] = -c.skill("Computer Science") + c.points[Rules.skillIndex("Computer Science")];
        server.getEntity(v).teleport(p.getLocation().add(0, 0, 18));
        assertTrue(Hack.near(p, plugin.battle, s).isEmpty());
        server.getEntity(v).teleport(p.getLocation().add(0, 0, 2));
        assertEquals(List.of(v), Hack.near(p, plugin.battle, s));
        plugin.roster.pop.hacks.put("security-robot", 0.0);
        assertTrue(Hack.act(p, plugin.battle, v, "take").startsWith("!"), "a sister's hack does not fit");
        plugin.roster.pop.hacks.put("security-robot-laser", 0.0);
        assertTrue(Hack.act(p, plugin.battle, v, "off").contains("is off"));
        assertTrue(w.stopped && !w.ally && w.outOfIt(), "whole, where it stood");
        assertTrue(new Loot.Body(w, new Random(1)).stopped);
        assertEquals(1, Hack.afterFight(s.fight).size());
        assertTrue(t.stopped);
        assertEquals(0, Hack.afterFight(s.fight).size(), "once");
        plugin.roster.pop.hacks.clear();
        plugin.roster.pop.models.clear();
        plugin.battle.stop(p);
    }
}
