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
        assertTrue(m.get(0).contains("ALERT") && m.get(0).contains("attempt") && m.get(0).contains("the GM plays it out"), m.toString());
        assertTrue(pop.schemes.isEmpty());
    }

    @Test
    void aSchemeInAnotherFactionIsTheGmsToPlay() {
        Society.Scheme s = scheme("sabotage", "their mill");
        s.against = "Raiders";
        assertTrue(plugin.succeed(s, 1, 0).get(0).contains("the GM plays it out"));
    }

    @Test
    void sabotageWrecksABuildingAndATheftTakesFiveAHand() {   // the 170th: "this should damage the building instead"
        if (plugin.production.buildings.isEmpty()) plugin.production.shelter();
        Production.Building b = plugin.production.buildings.get(0);
        assertTrue(plugin.succeed(scheme("sabotage", b.id), 1, 0).get(0).contains("wrecked"));
        assertEquals(0, b.condition, 1e-9, "its crew repairs it");
        plugin.base.addUnits("Metal", 1, 1, 30);
        Society.Scheme t = scheme("steal", FalloutakPlugin.storeRow("Metal", 1, 1));
        t.agents = 2;
        assertTrue(plugin.succeed(t, 1, 0).get(0).startsWith("! 15 units"), "the schemer and two agents");
        assertEquals(15, plugin.base.count("Metal", 1, 1));
    }

    @Test
    void stolenRecordsAreAFindOnTheResearch() {   // the 170th: "steeling some expensive things or technology recipe"
        Research.Card c = Research.CARDS.values().iterator().next();
        Society.Scheme s = scheme("steal", Society.TECH + c.id);
        s.against = "Raiders";
        assertTrue(plugin.succeed(s, 1, 0).get(0).contains("a find of 30 %"));
        assertEquals(30, Research.project(plugin.production, c).find, 1e-9);
        Society.Scheme t = scheme("steal", Society.TECH + c.id);
        t.against = "Raiders";
        plugin.succeed(t, 1, 0);
        assertEquals(50, Research.project(plugin.production, c).find, 1e-9, "the finds at most 50 % (08 §2)");
    }

    @Test
    void aBackingSchemersFightersAreHisGroupsLevel() {   // the 170th
        row("Jirka", "Guards");
        pop.group("Guards").xp = 1e6;
        Society.Plot pt = Society.plotFor(pop, "leader");
        pt.groups.add("Guards");
        Society.Scheme s = scheme("back", pt.id);
        s.fighters = 5;
        plugin.succeed(s, 100, 0);
        assertEquals(plugin.groupLevel("Guards"), s.level, 1e-9);
        assertTrue(s.level > 1);
    }

    @Test
    void theLieutenantsCoatHelpsSpokePassAsOneOfThem() {   // the 170th: his picks count by themselves
        String spoke = null;
        for (var e : Achievements.BY.entrySet()) for (Achievements.Fx f : e.getValue()) if (f.name().equals("The Lieutenant's Coat")) spoke = e.getKey();
        assertNotNull(spoke, "his pick is in the data");
        Character c = Character.sample("Spoke");
        double plain = Disguise.spycraft(c);
        c.person = spoke;
        assertEquals(plain + Disguise.COAT, Disguise.spycraft(c), 1e-9, "+15 Rhetorics and Sneak: spycraft +15");
        c.disguiseRole = "a priest";
        assertEquals(plain + Disguise.COAT + Disguise.PRIEST / 2, Disguise.spycraft(c), 1e-9, "as a priest, Passes for a Priest too");
    }

    @Test
    void aPartyInTheirColoursPassesTheirGroupsOnTheRoad() {   // the 170th
        WorldMap.Kind k = new WorldMap.Kind("raiders:kostelec", "the Kostelec raiders", 1, 1, 0.5, new double[]{1, 1, 1, 1}, "talk", 1, 1, 10, 6);
        WorldMap before = Travel.map;
        Travel.map = WorldMapTest.fixture();
        Travel.map.looks.put(k.key(), new WorldMap.Look("rib", "iron", List.of(), List.of()));   // the 171st: their pieces by their mark
        try {
            Character c = Character.sample("Spy");
            c.armour.put("Chest", new Character.Worn("Leather Armor", "Chest", 100).marked("rib:iron"));
            assertEquals(k.key(), Disguise.faction(c), "nothing set up: the piece on his chest is theirs");
            double held = Disguise.chance(c, 5, false);
            assertTrue(held < 100, "a starting spy, their coat alone: below the need, a roll (" + held + ")");
            StringBuilder out = new StringBuilder();
            assertEquals(Boolean.TRUE, Travel.disguised(k, List.of(c), 5, WorldMapTest.fixed(0.0), out), "the roll under the chance");
            assertTrue(out.toString().contains("take you for their own"));
            assertEquals(Boolean.FALSE, Travel.disguised(k, List.of(c), 5, WorldMapTest.fixed(0.9999), new StringBuilder()), "seen through");
            assertTrue(Disguise.suspicious(c, k.key(), 12));
            assertEquals(-10, Reputation.of(k.key()), "caught in their colours");
            for (String s : Character.ARMOUR_SLOTS) c.armour.put(s, new Character.Worn("Leather Armor", s, 100).marked("rib:iron"));
            c.seenThrough.clear();
            c.points[Rules.skillIndex("Sneak")] += 200;
            assertEquals(100, Disguise.chance(c, 30, false), 1e-9, "their full outfit and a good spy: a check, no roll");
            assertEquals(Boolean.TRUE, Travel.disguised(k, List.of(c), 30, WorldMapTest.fixed(0.9999), new StringBuilder()), "sure: the dice never asked");
            c.armour.put("Chest", new Character.Worn("Leather Armor", "Chest", 100));
            assertNull(Travel.disguised(k, List.of(c), 5, WorldMapTest.fixed(0.0), new StringBuilder()), "his own coat: no check");
        } finally { Travel.map = before; }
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
        double spy = c.skill("Sneak") / 2 + c.skill("Rhetorics") / 2 + 15;
        assertEquals(spy, plugin.skillOf("Zdeněk Offline", "Spycraft"), 1e-9, "spycraft = ½ Sneak + ½ Rhetorics + 15 (the 171st)");
        assertEquals(c.skill("Sneak"), plugin.skillOf("Zdeněk Offline", "Sneak"), 1e-9, "Sneak is Sneak");
        pop.offices.put("Spymaster", "Zdeněk Offline");
        assertEquals(spy, plugin.ourDefence(), 1e-9, "our defence: the Spymaster's");
    }

    @Test
    void aStagedCoupRisesAtOnceWithTheGroupsThatWould() {   // the 171st: *"Schemes should also have Stage Coup"*
        row("Eva", "Cooks");
        row("Old", "Guards");
        pop.group("Cooks").heads = 5;
        pop.leader = "Old";
        Society.Scheme s = new Society.Scheme();
        s.kind = "coup"; s.schemer = "Jirka"; s.target = "Cooks";
        assertTrue(Society.start(pop, s, 0).contains("will not rise"), "a content group does not rise");
        Society.add(pop.group("Cooks").loyaltyLines, "", "starved", -40, 90, 0);
        assertNull(Society.start(pop, s, 0), "at −20 or less it will");
        assertEquals("grave", Society.severity(s));
        assertEquals(60, Society.loss(s), 1e-9, "a coup found out: −60");
        List<String> m = plugin.succeed(s, 1, 0);   // nobody of ours online: the roll
        assertTrue(m.get(0).contains("STAGED COUP") && m.get(1).contains("COUP"), m.toString());
        assertTrue(pop.schemes.isEmpty());
        assertTrue(pop.plots.isEmpty(), "past the countdown: rolled at once, won or crushed");
    }

    @Test
    void aSchemeOfOnesOwnTakesItsDifficultyAndSeverityAndTheGmPlaysIt() {   // the 171st: *"Generic Scheme ... with adjustable difficulty and severity"*
        Society.Scheme s = new Society.Scheme();
        s.kind = "own"; s.schemer = "Jirka";
        assertTrue(Society.start(pop, s, 0).contains("aim in words"));
        s.goal = "forge the Quartermaster's ledger";
        s.severity = "minor";
        s.defence = Society.DIFFICULTIES.get("hard");
        assertNull(Society.start(pop, s, 0), "no target needed");
        assertEquals(10, Society.loss(s), 1e-9);
        assertEquals(Society.success(60, 0, 100), Society.roll(pop, new java.util.Random(1), n -> 60, 0).get(0).chance(), 1e-9, "hard: the defence 100");
        assertTrue(plugin.found(s).get(0).contains("a rebuke"), "a minor one found among us");
        List<String> m = plugin.succeed(s, 1, 0);
        assertTrue(m.get(0).contains("SCHEME SUCCEEDS") && m.get(0).contains("forge the Quartermaster's ledger") && m.get(0).contains("GM plays it out"), m.toString());
        assertTrue(pop.schemes.isEmpty());
        Society.Scheme t = new Society.Scheme();
        t.kind = "sabotage"; t.target = "x";
        assertEquals(30, Society.loss(t), 1e-9, "the other kinds stay serious, −30");
        assertEquals(55, Society.FOREIGN_DEFENCE, 1e-9, "another faction's defence on the new spycraft's scale");
    }
}
