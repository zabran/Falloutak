package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.EnumMap;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** The 247th: an unaimed hit's crit is the crit of the part it lands on, both ways; enemies aim as Fallout 2's do (270); a blow to the chest and a shock stop a heart in the fight itself. */
class AimTest extends MockGame {
    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); Travel.season = 1; }

    private static Battle.Target of(String key) { return Arena.target(Arena.FOES.get(key), key, new Random(1)); }

    private static Combat.Shot shot(double skill, int blocks) {
        Combat.Shot sh = new Combat.Shot();
        sh.skill = skill; sh.blocks = blocks; sh.range = 30; sh.perception = 6; sh.strength = 5; sh.part = Rules.Part.TORSO;
        return sh;
    }

    /** How many of so many shots he aims, by the part. */
    private Map<Rules.Part, Integer> aims(Battle.Target t, double skill, int n) {
        Map<Rules.Part, Integer> m = new EnumMap<>(Rules.Part.class);
        plugin.battle.rnd.setSeed(7);
        for (int i = 0; i < n; i++) {
            t.ap = 1;
            Combat.Shot sh = shot(skill, 4);
            Rules.Part x = plugin.battle.raiders.called(t, sh);
            assertEquals(x != null, sh.aimed);
            assertEquals(x == null ? Rules.Part.TORSO : x, sh.part);
            assertEquals(x == null ? 1 : 0, t.ap, "an aimed shot costs 1 AP more, one he thinks better of nothing");
            if (x != null) m.merge(x, 1, Integer::sum);
        }
        return m;
    }

    private static int sum(Map<Rules.Part, Integer> m) { return m.values().stream().mapToInt(x -> x).sum(); }

    @Test
    void aRaiderAimsOneShotInThreeASoldierInFiveAnAnimalNever() {
        int n = 24000;
        Map<Rules.Part, Integer> raider = aims(of("raider"), 200, n);
        assertEquals(7, raider.size(), "every part but the torso, which is no aim");
        assertEquals(n / 3.0 * 7 / 8, sum(raider), n * 0.015);
        for (int k : raider.values()) assertEquals(n / 24.0, k, n * 0.008);
        assertEquals(n / 5.0 * 7 / 8, sum(aims(of("patrol"), 200, n)), n * 0.015);
        assertEquals(n / 10.0 * 7 / 8, sum(aims(of("trader"), 200, n)), n * 0.015);
        assertEquals(0, sum(aims(of("wolves"), 200, 3000)), "no wits, no aim");
        // Fallout 2's least chance: at 45 % only what he would still hit once in ten (the limbs, the groin); the head's -40 and the eyes' -60 he leaves
        Map<Rules.Part, Integer> poor = aims(of("raider"), 45 - Combat.toHit(shot(0, 4)).chance(), n);
        assertFalse(poor.containsKey(Rules.Part.EYES));
        assertFalse(poor.containsKey(Rules.Part.HEAD));
        assertTrue(poor.containsKey(Rules.Part.LEFT_LEG));
        Battle.Target spent = of("raider");
        spent.ap = 0;
        for (int i = 0; i < 200; i++) assertNull(plugin.battle.raiders.called(spent, shot(200, 4)), "no AP to spare");
    }

    @Test
    void anUnaimedCritIsThePartsItLandsOn() {
        int[] five = {5, 5, 5, 5, 5, 5, 5};
        Battle.Target man = of("raider");
        assertNotNull(man);
        Map<Rules.Part, Integer> m = new EnumMap<>(Rules.Part.class);
        Random r = new Random(3);
        for (int i = 0; i < 20000; i++) m.merge(Battle.lands(man, null, null, r), 1, Integer::sum);
        Map<Rules.Part, Double> area = Rules.strikeShares(0, false, false);
        area.forEach((p, v) -> assertEquals(v, m.getOrDefault(p, 0) / 20000.0, 0.015, p.label));
        Battle.Target plain = new Battle.Target("a man of one armour everywhere");
        plain.humanoid = true;
        plain.partDt = null;
        assertTrue(r.ints(300).mapToObj(i -> Battle.lands(plain, null, null, r)).distinct().count() > 4, "one armour everywhere is no torso alone");
        assertTrue(Combat.critEffects(Rules.Part.LEFT_FOOT, 4, five).crippledLeg(), "a foot's crit is its leg's");
        for (Rules.Part p : Rules.Part.values()) for (int d = 0; d <= 6; d++) assertEquals(Combat.critEffects(p, d, five).bypass(), Combat.through(p, d));
    }

    @Test
    void aBlowToTheChestAndAShockStopAHeart() {
        Battle.Target man = of("raider"), robot = of("security-robot");
        assertEquals("blunt", Battle.blow(man, Battle.GEAR.get("Sledgehammer")));
        assertEquals("electric", Battle.blow(man, Battle.GEAR.get("Arc rifle")));
        assertEquals("", Battle.blow(man, Battle.GEAR.get("Claw knuckles")));
        assertEquals("", Battle.blow(robot, Battle.GEAR.get("Arc rifle")), "a machine has no heart");
        assertEquals("blunt", Raiders.blow(robot, false), "its fist to a man's chest");
        assertEquals("", Raiders.blow(robot, true));
        int[] five = {5, 5, 5, 5, 5, 5, 5};
        assertTrue(Combat.critEffects(Rules.Part.TORSO, 6, five, 0, "blunt").heartStops());
        assertFalse(Combat.critEffects(Rules.Part.TORSO, 6, five, 0, "blunt").dies(), "instead of killed outright");
        assertFalse(Combat.critEffects(Rules.Part.LEFT_LEG, 6, five, 0, "electric").heartStops(), "the chest only");
        assertEquals(1, Combat.critEffects(Rules.Part.RIGHT_ARM, 4, five, 0, "blunt").crippledArm() ? 1 : 0);
        assertFalse(Combat.critEffects(Rules.Part.RIGHT_ARM, 4, five, 3, "blunt").crippledArm(), "the frame counts there too");
    }

    /** The whole way: an enemy's blows on a player who cannot parry them, till one of each has crippled an arm and a leg. */
    @Test
    void anEnemysCritCripplesAPlayersLimb() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        c.base[Rules.E] = 1;
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("raiders:pond"), "fight", 1), true));
        Travel.sceneTerrain = "field";
        String said = Travel.battleMap(plugin, p, Arena.Mode.AMBUSH);
        assertFalse(said.startsWith("!"), said);
        Battle.State s = plugin.battle.state(p);
        Battle.Target t = s.fight.targets.get(s.fight.dummies.get(0));
        LivingEntity le = (LivingEntity) server.getEntity(s.fight.dummies.get(0));
        boolean arm = false, leg = false;
        plugin.battle.rnd.setSeed(11);   // once: neighbouring seeds begin alike
        for (int k = 0; k < 400 && !(arm && leg); k++) {
            c.hp = 500; c.brokenLegs = 0; c.dead = false;
            c.survival.put(Rules.Stat.BLOOD, c.max(Rules.Stat.BLOOD));
            s.armCrippled = false; s.lostTurns = 0;
            StringBuilder log = new StringBuilder();
            s.legs.clear(); s.legs.add(new Battle.Leg(0, p.getLocation().toBlockLocation()));
            Location from = p.getLocation().clone().add(0, 0, 5);
            plugin.battle.roundsOnPlayer(p, s, c, from, Battle.GEAR.get("Hunting rifle"), 1, 1, plugin.battle.landsOn(p, s, from), true, 5, log);
            arm |= s.armCrippled;
            leg |= c.brokenLegs > 0;
        }
        assertTrue(arm, "an unaimed crit that lands on an arm cripples it");
        assertTrue(leg, "and one on a leg");
        assertNotNull(t);
        assertNotNull(le);
    }
}
