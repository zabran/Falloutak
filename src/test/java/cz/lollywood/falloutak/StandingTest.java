package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** TODO 52, the reputations and who reads people ({@link Standing}; RULED 11-18 *"starts friendly"*, 12-12 *"their standing in their society and status, not just toward player faction"*),
 *  and TODO 53's Rhetorics by the band. */
class StandingTest extends MockGame {
    private static final String POND = "raiders:pond", MARKET = "traders", COUNT = "patrol:count", FAR = "community:pickers";

    @BeforeEach
    void world() {
        Diplomacy.st = new Diplomacy.State();
        Diplomacy.file = null;
        Diplomacy.clock = () -> 100;
        Diplomacy.us = () -> 100;
        Reputation.values.clear(); Reputation.pairs.clear(); Reputation.ledger.clear();
    }

    @AfterEach
    void none() { Diplomacy.st = new Diplomacy.State(); Reputation.values.clear(); Reputation.ledger.clear(); }

    private static Character known(Object... kv) {
        Character c = Character.sample("tester");
        java.util.Map<String, Double> o = new java.util.LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) o.put((String) kv[i], ((Number) kv[i + 1]).doubleValue());
        c.effects.add(new Character.Effect("CoS: a test", "cos", "cos:t", true, new int[7], o, 0, null, 100));
        return c;
    }

    @Test
    void theCriminalWorldKnowsHim() {
        Character king = known(Standing.UNDERWORLD, 20), plain = Character.sample("nobody");
        for (String f : List.of(POND, "bands")) {
            assertEquals(20, Standing.with(king, f, false));
            assertEquals(Reputation.Band.FRIENDLY, Standing.band(king, f, false), "starts friendly");
            assertEquals(Reputation.Band.NEUTRAL, Standing.band(plain, f, false));
        }
        assertEquals(0, Standing.with(king, MARKET, true), "no name with honest people");
        Reputation.change(POND, -30, "a test", "GM");
        assertEquals(Reputation.Band.HOSTILE, Standing.band(plain, POND, false));
        assertEquals(Reputation.Band.NEUTRAL, Standing.band(king, POND, false), "with him they still deal");
        Reputation.change(POND, -30, "a test", "GM");
        assertEquals(Reputation.Band.ENEMY, Standing.band(king, POND, false), "an enemy is shot on sight, known or not");
        assertEquals("", Standing.known(king, POND, false));
    }

    @Test
    void theElitesKnowHerWhereTheyRuleOrOwn() {
        Character lady = known(Standing.ELITES, 20);
        assertEquals(20, Standing.with(lady, MARKET, true), "the merchants of a town's market");
        assertEquals(0, Standing.with(lady, MARKET, false), "not the pedlar on the road");
        assertEquals(0, Standing.with(lady, POND, true), "nor a gang");
        assertTrue(Standing.known(lady, COUNT, true).contains("+20"));
    }

    @Test
    void rhetoricsGoesByTheBand() {   // RULED 11-29: "±10 % a band"
        Character c = Character.sample("tester"), king = known(Standing.UNDERWORLD, 20);
        c.metKinds.add(POND); king.metKinds.add(POND);
        int[][] rows = {{-60, -20}, {-30, -10}, {0, 0}, {25, 10}, {60, 20}};
        for (int[] r : rows) {
            Reputation.values.put(POND, r[0]);
            assertEquals(r[1], Achievements.talkBonus(c, POND), "at " + r[0]);
        }
        Reputation.values.put(POND, 0);
        assertEquals(10, Achievements.talkBonus(king, POND));
        Reputation.values.put(POND, 45);
        assertEquals(20, Achievements.talkBonus(king, POND), "45 and his own 20: an ally");
    }

    @Test
    void anEnvoyOfAGoodNameSignsWhatOthersCannot() {
        Diplomacy.FactionSystem s = new Diplomacy.FactionSystem();
        s.government = "prince";
        s.jobs.put("fighters", 100.0);
        Diplomacy.st.systems.put(COUNT, s);
        Diplomacy.st.heads.put(COUNT, 100.0);
        assertNotNull(Diplomacy.cannot(Diplomacy.US, COUNT, "defensive"), "a defence needs +20");
        assertNull(Diplomacy.cannot(Diplomacy.US, COUNT, "defensive", 20));
        assertEquals(10, Diplomacy.acceptance(Diplomacy.US, COUNT, "defensive", true, 20) - Diplomacy.acceptance(Diplomacy.US, COUNT, "defensive", true), 1e-9, "half of it in the sum");
        assertTrue(Diplomacy.propose(Diplomacy.US, COUNT, "defensive", "", "(her)", 0.5, -1).startsWith("!"));
        assertFalse(Diplomacy.propose(Diplomacy.US, COUNT, "defensive", "", "(her)", 0.5, -1, 20).startsWith("!"));
    }

    @Test
    void whoReadsThemSeesWhoTheyAreAmongTheirOwn() {
        assertTrue(Standing.reads(known(Standing.READ_UNDERWORLD, 1), POND));
        assertFalse(Standing.reads(known(Standing.READ_UNDERWORLD, 1), COUNT));
        assertTrue(Standing.reads(known(Standing.READ_ELITES, 1), COUNT));
        assertFalse(Standing.reads(Character.sample("nobody"), COUNT));
        Diplomacy.FactionSystem s = new Diplomacy.FactionSystem();
        s.government = "strongman";
        s.offices.add("Guard Captain");
        s.laws.put("territory", "tolls");
        s.jobs.put("farmers", 40.0); s.jobs.put("fighters", 40.0); s.jobs.put("leaders", 5.0); s.jobs.put("held inmates", 15.0);
        Diplomacy.st.systems.put(POND, s);
        Diplomacy.st.heads.put(POND, 200.0);
        Abroad.loyaltyLines(POND, "farmers").add(new Society.Line("test", "hunger", -35, -1));
        Abroad.plotFor(POND).jobs.add("farmers");
        Diplomacy.makeSubject(FAR, POND, "tributary", 0.15);
        List<String> l = Standing.read(POND);
        String all = String.join("\n", l);
        assertTrue(l.get(0).startsWith("Those before you, its fighters: "), all);
        assertTrue(all.contains("government: strongman; offices: Guard Captain; its laws: territory tolls"), all);
        assertTrue(all.contains("farmers: 80 people") && all.contains("loyalty -35 (ready to rise)"), all);
        assertTrue(all.contains("held inmates: 30 people kept by force, no say"), all);
        assertTrue(all.contains("They plot against the leader: farmers"), all);
        double f = 0, c = 0;
        for (Diplomacy.WorldGroup g : Diplomacy.groups(POND)) if (!Diplomacy.held(g.job())) { c += Abroad.clout(g); if (!g.job().equals("farmers")) f += Abroad.clout(g); }
        assertTrue(all.contains("Behind its leader stand " + Math.round(100 * f / c) + " % of the clout"), all);
        assertTrue(String.join(" ", Standing.read(FAR)).contains("nobody's people"), "no system known");
        s = new Diplomacy.FactionSystem(); s.government = "households"; s.jobs.put("gatherers", 100.0);
        Diplomacy.st.systems.put(FAR, s); Diplomacy.st.heads.put(FAR, 90.0);
        assertTrue(String.join(" ", Standing.read(FAR)).contains("It is the tributary of"), Standing.read(FAR).toString());
    }

    @Test
    void theOptionsSayWhatTheyDo() {
        java.util.Map<String, Double> o = new java.util.LinkedHashMap<>();
        o.put(Standing.ELITES, 20.0); o.put(Standing.READ_ELITES, 1.0); o.put(Standing.UNDERWORLD, 20.0); o.put(Standing.READ_UNDERWORLD, 1.0);
        String t = Cos.numbers(new int[7], o);
        assertTrue(t.contains("+20 reputation of his own with those who rule") && t.contains("+20 reputation of his own with raiders and bands") && !t.contains("rep_") && !t.contains("assess_"), t);
    }
}
