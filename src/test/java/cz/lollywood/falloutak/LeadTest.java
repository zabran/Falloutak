package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.LivingEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** THE LEADER'S BONUS (TODO 57, RULED 11-13: *"leaders do not stack, but you cannot lead yourself ... Charisma setting range sounds good"*) and the perks of Leadership. */
class LeadTest extends MockGame {
    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); Travel.season = 1; }

    private Character led(PlayerMock p, int charisma, double leadership) {
        Character c = plugin.character(p);
        c.base[Rules.C] = charisma;
        c.points[Rules.skillIndex("Leadership")] = 0;
        c.points[Rules.skillIndex("Leadership")] = leadership - c.unled()[Rules.skillIndex("Leadership")];
        assertEquals(leadership, c.unled()[Rules.skillIndex("Leadership")], 1e-9);
        return c;
    }

    private static void perk(Character c, String... names) { for (String n : names) c.perks.add(new Character.Feat(n, "", "")); }

    @Test
    void aTenthOfTheBestLeadersLeadershipToEverySkillInHisRangeNeverHisOwn() {
        PlayerMock boss = player(), man = player(), second = player();
        Character a = led(boss, 5, 80), b = led(man, 5, 5), c = led(second, 5, 40);
        man.teleport(boss.getLocation().add(10, 0, 0));
        second.teleport(boss.getLocation().add(12, 0, 0));
        double guns = b.unled()[Rules.skillIndex("Guns")], own = b.skills(true)[Rules.skillIndex("Guns")];
        Lead.tick(plugin);
        assertEquals(8, b.led, 1e-9);
        assertEquals(guns + 8, b.skill("Guns"), 1e-9);
        assertEquals(own, b.skills(true)[Rules.skillIndex("Guns")], 1e-9, "a level-up reads his own");
        assertEquals(4, a.led, 1e-9, "the leader is led by the second one, never by himself");
        assertEquals(8, c.led, 1e-9, "the best one, never the sum");
        assertEquals(80, a.unled()[Rules.skillIndex("Leadership")], 1e-9);
        assertEquals(8, Lead.lends(a), 1e-9, "what he is lent does not come back through him");
        assertEquals(b.unled()[Rules.skillIndex("Occultism")], b.skill("Occultism"), 1e-9, "the hidden skill is not led");
        // out of his 15 blocks (Charisma 5), but within the second one's
        man.teleport(boss.getLocation().add(16, 0, 0));
        Lead.tick(plugin);
        assertEquals(4, b.led, 1e-9);
        perk(a, "Commander");
        Lead.tick(plugin);
        assertEquals(12, b.led, 1e-9, "Commander: his range twice, and half as much again to a player character in it (the 213th)");
        assertEquals(8, Lead.best(Lead.all(plugin), man.getUniqueId(), man.getLocation(), false).by(), 1e-9, "a figurant of the party: the plain size");
        a.perks.clear();
        double plain = Lead.range(a);
        assertEquals(3 * a.attrs(false)[Rules.C], plain, 1e-9);
        a.traits.add(new Character.Feat("Pack Leader", "", ""));
        assertEquals(1.5 * plain, Lead.range(a), 1e-9, "Pack Leader: 1.5 times");
        a.dead = true;
        Lead.tick(plugin);
        assertEquals(4, b.led, 1e-9, "a dead man leads nobody");
        b.points[Rules.skillIndex("Guns")] += 400;
        assertEquals(Rules.SKILL_MAX, b.skill("Guns"), 1e-9, "300 stays the most");
    }

    @Test
    void myPeopleReachesEveryoneAndEveryGroup() {
        PlayerMock boss = player(), man = player();
        Character a = led(boss, 5, 120), b = led(man, 5, 5);
        man.teleport(boss.getLocation().add(500, 0, 0));
        Lead.tick(plugin);
        assertEquals(0, b.led, 1e-9);
        assertEquals(0, Lead.people(plugin), 1e-9);
        perk(a, "My People");
        Lead.tick(plugin);
        assertEquals(12, b.led, 1e-9);
        assertEquals(0, a.led, 1e-9);
        assertEquals(12, Lead.people(plugin), 1e-9, "at its plain size");
        Character sheet = new Character();
        plugin.roster.putStatblock("Diggers", sheet);
        assertEquals(12, plugin.roster.statblock("Diggers").led, 1e-9);
        // 03b: "no leader's bonus works on her"
        assertTrue(Lead.follows(b));
        b.template = "Fallen Angel";
        assertTrue(b.hasGene("Non serviam"));
        assertFalse(Lead.follows(b));
        Lead.tick(plugin);
        assertEquals(0, b.led, 1e-9);
    }

    @Test
    void loyaltyMentorAndTheLoneWolf() {
        PlayerMock boss = player(), man = player();
        Character a = led(boss, 5, 100), b = led(man, 5, 5);
        man.teleport(boss.getLocation().add(5, 0, 0));
        perk(a, "Ferocious Loyalty", "Mentor");
        int dt = b.dtAt(Rules.Part.TORSO, "Normal");
        Lead.tick(plugin);
        assertEquals(dt, b.dtAt(Rules.Part.TORSO, "Normal"));
        a.hp = a.hpMax() / 2 - 1;
        Lead.tick(plugin);
        assertEquals(dt + 5, b.dtAt(Rules.Part.TORSO, "Normal"), "he bleeds, they stand");
        assertTrue(Lead.mentor(plugin));
        Population pop = new Population();
        pop.groupOrNew("Diggers").doing.put("production", 4);
        double plain = pop.work(24, Map.of()).get("Diggers");
        assertEquals(1.5 * plain, pop.work(24, Map.of(), Lead.MENTOR).get("Diggers"), 1e-9);
        int before = Achievements.recruitBonus(a);
        perk(a, "Magnetic Personality");
        assertEquals(before + 20, Achievements.recruitBonus(a));
        // the lone wolf
        b.traits.add(new Character.Feat("Lone Wolf", "", ""));
        int per = b.attrs(false)[Rules.P], ini = b.initiative();
        Lead.tick(plugin);
        assertEquals(0, b.led, 1e-9, "never led");
        assertEquals(per, b.attrs(false)[Rules.P], "not alone: his friend is near");
        man.teleport(boss.getLocation().add(40, 0, 0));
        Lead.tick(plugin);
        assertEquals(per + 2, b.attrs(false)[Rules.P]);
        assertEquals(ini + 2 * 2 + 5, b.initiative());
        Lead.tick(plugin);
        assertEquals(1, b.effects.stream().filter(e -> e.slot().equals(Lead.LONE)).count(), "once");
        man.teleport(boss.getLocation().add(3, 0, 0));
        Lead.tick(plugin);
        assertEquals(per, b.attrs(false)[Rules.P]);
    }

    @Test
    void inAFightHeLeadsThePartysPeopleAndRalliesThemOnce() {
        PlayerMock boss = player(), man = player();
        man.teleport(boss.getLocation().add(3, 0, 0));
        Character a = led(boss, 6, 70), b = led(man, 5, 5);
        perk(a, "Rally");
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("raiders:pond"), "fight", 2), true));
        Travel.sceneTerrain = "field";
        String r = Travel.battleMap(plugin, boss, Arena.Mode.AMBUSH);
        assertFalse(r.startsWith("!"), r);
        Battle.State s = plugin.battle.state(boss), t = plugin.battle.state(man);
        assertNotNull(t, "both are in it: " + r);
        // one raider made theirs, by his side
        UUID u = s.fight.dummies.get(0);
        Battle.Target ally = s.fight.targets.get(u);
        ally.ally = true;
        LivingEntity e = (LivingEntity) server.getEntity(u);
        e.teleport(boss.getLocation().add(0, 0, 4));
        man.teleport(boss.getLocation().add(3, 0, 0));
        s.rallied = false;
        t.rally = 0;
        Lead.figures(plugin, s.fight);
        assertEquals(7, ally.led);
        assertEquals(0, s.fight.targets.get(s.fight.dummies.get(1)).led, "never a foe");
        assertTrue(Lead.allNear(plugin.battle, boss, s, a));
        // Second Wind (the 213th): once a battle, in his own turn, his AP full again and his Pain gone
        assertTrue(Feats.wind(plugin.battle, boss).startsWith("!"), "without the perk");
        perk(a, "Second Wind");
        s.enemyTurn = false;
        s.ap = 1;
        a.survival.put(Rules.Stat.PAIN, 40.0);
        assertTrue(Feats.wind(plugin.battle, boss).startsWith("Second Wind: +" + (a.apMax() - 1)));
        assertEquals(a.apMax(), s.ap);
        assertEquals(0, a.survival.get(Rules.Stat.PAIN), 1e-9);
        s.ap = 1;
        assertTrue(Feats.wind(plugin.battle, boss).startsWith("!"), "once a battle");
        int ap = t.ap;
        String said = Lead.rally(plugin.battle, boss, s, a);
        assertTrue(said.contains(man.getName()) && said.contains(ally.name), said);
        assertEquals(ap + 2, t.ap + t.rally, "now, or at his next turn");
        assertEquals(2, ally.rally);
        assertTrue(Lead.rally(plugin.battle, boss, s, a).startsWith("!"), "once a battle");
        man.teleport(boss.getLocation().add(30, 0, 0));
        assertFalse(Lead.allNear(plugin.battle, boss, s, a), "not all in his 18 blocks");
        plugin.battle.stop(man);
        plugin.battle.stop(boss);
    }
}
