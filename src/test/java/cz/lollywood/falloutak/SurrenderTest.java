package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * THE SURRENDER (05 §5, TODO 13, RULED 11-28, Marek: *"compare only fighters x firepowers ... lets count that comparison with armor as
 * well, to make sure few people in power armor does not surrender against army with sticks"*; 0.125.0).
 */
class SurrenderTest extends MockGame {

    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); }

    /** A figure with a stick: 3-9 damage, 3 AP a blow, skill 60, unarmoured. */
    private static Battle.Target stick(String name) {
        Battle.Target t = new Battle.Target(name, 30, 5, 0, 0, new int[]{5, 5, 5, 5, 5, 5, 5}, 60);
        t.melee = true;
        t.minDmg = 3;
        t.maxDmg = 9;
        t.attackAp = 3;
        t.foe = "raider-melee";
        return t;
    }

    /** A figure in power armour (AC 20, DT 12, DR 40 %) with a plasma rifle, skill 80. */
    private static Battle.Target armoured(String name) {
        Battle.Target t = new Battle.Target(name, 60, 20, 12, 0.4, new int[]{8, 7, 8, 5, 6, 6, 5}, 80);
        t.gun = Battle.GEAR.get("Plasma rifle");
        t.foe = "patrol";
        return t;
    }

    private static double side(List<Battle.Target> ts, Morale.Guard g) {
        double s = 0;
        for (Battle.Target t : ts) s += Morale.power(t, g);
        return s;
    }

    @Test
    void theDamageThroughTheArmourOverTheWholeRange() {
        assertEquals(0, Morale.through(3, 9, 0, 0, 12, 0.4), 1e-9, "a stick never gets through DT 12");
        assertEquals(36 / 11.0, Morale.through(10, 20, 0, 0, 12, 0), 1e-9, "10-20 against DT 12: (1 + ... + 8) / 11");
        assertEquals(36 / 11.0 * 0.6, Morale.through(10, 20, 0, 0, 12, 0.4), 1e-9);
        assertEquals(36 / 11.0 * 0.8, Morale.through(10, 20, 0, 0.5, 12, 0.4), 1e-9, "penetration halves the DR");
        assertEquals(0.05, Morale.hitChance(10, 50), 1e-9, "F2's floor");
        assertEquals(0.95, Morale.hitChance(200, 5), 1e-9, "and ceiling");
    }

    @Test
    void aFewInPowerArmourNeverGiveUpToAnArmyWithSticks() {
        List<Battle.Target> mob = new ArrayList<>(), few = new ArrayList<>();
        for (int i = 0; i < 30; i++) mob.add(stick("Mob " + i));
        for (int i = 0; i < 3; i++) few.add(armoured("Knight " + i));
        double mobPower = side(mob, Morale.guard(few)), fewPower = side(few, Morale.guard(mob));
        assertEquals(0, mobPower, 1e-9, "thirty sticks: no power against power armour");
        assertTrue(fewPower > 10, "three plasma rifles: " + fewPower);
        assertEquals(Morale.Choice.FIGHT, Morale.choose(fewPower, mobPower, true, false), "the few fight on: the mob cannot hurt them");
        assertEquals(Morale.Choice.GIVE_UP, Morale.choose(mobPower, fewPower, true, false), "the mob, struck, gives up");
        assertEquals(Morale.Choice.BACK_OFF, Morale.choose(mobPower, fewPower, false, false), "unstruck, it never attacks them");
        assertEquals(Morale.Choice.GIVE_UP, Morale.choose(mobPower, fewPower, false, true), "the GM forced it: it fights until it breaks");
    }

    @Test
    void notAHeadCount() {
        // two men with a plasma rifle against six with sticks, all unarmoured: the guns are the power, not the heads
        List<Battle.Target> sticks = new ArrayList<>(), guns = new ArrayList<>();
        for (int i = 0; i < 6; i++) sticks.add(stick("Stick " + i));
        for (int i = 0; i < 2; i++) { Battle.Target g = stick("Gun " + i); g.melee = false; g.gun = Battle.GEAR.get("Plasma rifle"); guns.add(g); }
        Morale.Guard bare = new Morale.Guard(5, 0, 0);
        double s = side(sticks, bare), g = side(guns, bare);
        assertTrue(g > s, "two rifles out-gun six sticks: " + g + " against " + s);
        assertEquals(Morale.Choice.FIGHT, Morale.choose(g, s, false, false));
        assertNotEquals(Morale.Choice.FIGHT, Morale.choose(s, g, false, false), "the six do not attack the two");
    }

    @Test
    void whoCannotFightIsNotCounted() {
        Morale.Guard bare = new Morale.Guard(5, 0, 0);
        double one = Morale.power(stick("A"), bare);
        assertTrue(one > 0);
        Battle.Target dead = stick("Dead"); dead.dead = true;
        Battle.Target dying = stick("Dying"); dying.hp = 0;
        Battle.Target asleep = stick("Asleep"); asleep.asleep = true;
        Battle.Target out = stick("Out"); out.out = true;
        Battle.Target net = stick("Net"); net.entangled = 2;
        Battle.Target frozen = stick("Frozen"); frozen.frozen = true;
        Battle.Target runs = stick("Runs"); runs.flees = true;
        Battle.Target gave = stick("Gave"); gave.gaveUp = true;
        Battle.Target arm = armoured("Arm"); arm.armCrippled = true;   // the plasma rifle is two-handed
        for (Battle.Target t : List.of(dead, dying, asleep, out, net, frozen, runs, gave))
            assertEquals(0, Morale.power(t, bare), 1e-9, t.name);
        assertTrue(Battle.GEAR.get("Plasma rifle").twoHanded);
        assertEquals(0, Morale.power(arm, bare), 1e-9, "an arm crippled under a two-handed gun");
        Battle.Target leg = stick("Leg"); leg.legCrippled = true;
        assertEquals(one, Morale.power(leg, bare), 1e-9, "a crippled leg still fights");
        assertEquals(new Morale.Guard(0, 0, 0), Morale.guard(List.of(dead, runs)), "nobody able: no guard");
    }

    @Test
    void theGroupsAreTheHostileSapients() {
        Battle.Fight f = new Battle.Fight();
        Battle.Target a = stick("A"), b = stick("B"), dog = stick("Dog"), ally = stick("Ally");
        b.group = 2;
        dog.foe = "dogs";
        ally.ally = true;
        f.targets.put(java.util.UUID.randomUUID(), a);
        f.targets.put(java.util.UUID.randomUUID(), b);
        f.targets.put(java.util.UUID.randomUUID(), dog);
        f.targets.put(java.util.UUID.randomUUID(), ally);
        List<List<Battle.Target>> gs = Morale.sapientGroups(f);
        assertEquals(2, gs.size(), "two groups of people; the dogs are no sapients, the ally is the party's");
        assertTrue(gs.stream().noneMatch(g -> g.contains(dog) || g.contains(ally)));
    }

    @Test
    void onTheBattleMapTheyGiveUpAndTheFightEnds() {
        PlayerMock p = player();
        p.getInventory().addItem(Items.made(Production.design("Energy weapons", "Plasma rifle"), 1, 100));
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("raiders:pond"), "fight", 2), true));
        Travel.sceneTerrain = "road";
        String r = Travel.battleMap(plugin, p, Arena.Mode.AMBUSH);
        assertTrue(r.startsWith("AMBUSH"), r);
        Battle.Fight f = plugin.battle.state(p).fight;
        assertNotNull(f);
        List<Battle.Target> them = new ArrayList<>(f.targets.values());
        assertFalse(them.isEmpty());
        for (Battle.Target t : them) {   // their guns taken: a blow of 1, 10 AP each
            t.melee = true; t.minDmg = 1; t.maxDmg = 1; t.attackAp = 10;
        }
        assertFalse(plugin.battle.raiders.weigh(f), "backing off does not end it at once");
        assertTrue(them.stream().allMatch(t -> t.flees), "unstruck and weaker: they back off");
        for (Battle.Target t : them) { t.flees = false; t.touched = true; }
        assertTrue(plugin.battle.raiders.weigh(f), "struck: they give up and the fight is over");
        assertTrue(them.stream().allMatch(t -> t.gaveUp && t.outOfIt()));
        assertTrue(f.over);
        Loot.Body body = new Loot.Body(them.get(0), new java.util.Random(1));
        assertTrue(body.surrendered, "taken alive or finished at the fight's end");
    }
}
