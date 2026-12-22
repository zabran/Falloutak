package cz.lollywood.falloutak;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * THE SOCIETY'S STAGE 4b in the plugin (`06b` §8; the 168th): a scheme's world parts (a murder and the succession, a sabotage, a
 * theft), the coup's battle while players can be there, and a leader's skills from his character with his player offline.
 */
class SchemesTest extends MockGame {
    Population pop;

    @BeforeEach
    void setUp() {
        pop = plugin.roster.pop;
        pop.people.clear();
        pop.groups.clear();
        pop.plots.clear();
        pop.schemes.clear();
        pop.offices.clear();
        pop.leader = "";
        pop.government = "appointed";
    }

    private Population.Person row(String name, String group) {
        Population.Person p = new Population.Person();
        p.name = name; p.group = group; p.activity = "Idling"; p.hp = 30; p.hpMax = 30;
        pop.groupOrNew(group);
        pop.people.add(p);
        return p;
    }

    private Society.Scheme scheme(String kind, String target) {
        Society.Scheme s = new Society.Scheme();
        s.kind = kind; s.schemer = "Jirka"; s.target = target;
        pop.schemes.add(s);
        return s;
    }

    @Test
    void aMurderedLeaderDiesMournedAndAStrongmansStrongestGroupTakesOver() {
        row("Old", "Guards");
        row("Ota", "Guards");
        row("Eva", "Cooks");
        pop.group("Guards").heads = 10;   // the strongest group
        pop.leader = "Old";
        pop.government = "strongman";
        List<String> m = plugin.succeed(scheme("murder", "Old"), 1, 0);
        assertTrue(m.get(0).contains("murdered") && m.get(0).contains("agents' whispers"), m.toString());
        assertNull(pop.person("Old"));
        assertEquals("Ota", pop.leader, m.toString());
        assertTrue(Society.sum(pop.group("Guards").moodLines, 0) < 0, "mourned by his group");
        assertTrue(pop.schemes.isEmpty());
    }

    @Test
    void aPlayersCharacterIsNeverKilledByARoll() {
        PlayerMock p = player();
        plugin.character(p).name = "Hero";
        List<String> m = plugin.succeed(scheme("murder", "Hero"), 1, 0);
        assertTrue(m.get(0).contains("attempt") && m.get(0).contains("the GM plays it out"), m.toString());
        assertTrue(pop.schemes.isEmpty());
    }

    @Test
    void aSchemeInAnotherFactionIsTheGmsToPlay() {
        Society.Scheme s = scheme("sabotage", "their mill");
        s.against = "Raiders";
        assertTrue(plugin.succeed(s, 1, 0).get(0).contains("the GM plays it out"));
    }

    @Test
    void sabotageIdlesABuildingAWeekAndATheftTakesFiveAHand() {
        if (plugin.production.buildings.isEmpty()) plugin.production.shelter();
        Production.Building b = plugin.production.buildings.get(0);
        assertTrue(plugin.succeed(scheme("sabotage", b.id), 1, 0).get(0).contains("idle for a week"));
        assertEquals(7 * 24, b.sabotagedUntil, 1e-9);
        plugin.base.addUnits("Metal", 1, 1, 30);
        Society.Scheme t = scheme("steal", FalloutakPlugin.storeRow("Metal", 1, 1));
        t.agents = 2;
        assertTrue(plugin.succeed(t, 1, 0).get(0).startsWith("! 15 units"), "the schemer and two agents");
        assertEquals(15, plugin.base.count("Metal", 1, 1));
    }

    @Test
    void theCoupWaitsForItsBattleWhilePlayersCanBeThere() {   // the 168th
        row("Eva", "Cooks");
        pop.group("Cooks").heads = 5;
        Society.Plot pt = Society.plotFor(pop, "leader");
        pt.groups.add("Cooks");
        pop.group("Cooks").plot = pt.id;
        PlayerMock p = player();
        plugin.character(p).group = "Cooks";
        assertTrue(plugin.coupOrBattle(pt).get(0).contains("BATTLE"));
        assertTrue(pt.coupPending && pop.plots.contains(pt), "nothing rolled");
        plugin.character(p).group = "";   // none of ours online: the roll
        plugin.coupOrBattle(pt);
        assertFalse(pop.plots.contains(pt), "rolled: won or crushed, the plot ends");
    }

    @Test
    void anOfflineLeadersSkillsCount() throws Exception {   // the 168th: offline he counts "as him being in the base"
        Character c = Character.sample("Zdeněk Offline");
        c.name = "Zdeněk Offline";
        c.group = "Guards";
        plugin.store.save(java.util.UUID.randomUUID(), c);
        assertEquals(c.skill("Leadership"), plugin.skillOf("Zdeněk Offline", "Leadership"), 1e-9, "his saved character");
        assertEquals("Guards", plugin.groupOf("zdeněk offline"));
        double spy = (c.skill("Sneak") + c.skill("Rhetorics")) / 2;
        assertEquals(spy, plugin.skillOf("Zdeněk Offline", "Sneak"), 1e-9, "spycraft = (Sneak + Rhetorics) ÷ 2");
        pop.offices.put("Spymaster", "Zdeněk Offline");
        assertEquals(spy, plugin.ourDefence(), 1e-9, "our defence: the Spymaster's");
    }
}
