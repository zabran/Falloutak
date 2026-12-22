package cz.lollywood.falloutak;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static cz.lollywood.falloutak.Diplomacy.US;
import static org.junit.jupiter.api.Assertions.*;

/**
 * THE SOCIETY'S STAGE 6b (Lore `06d` §4): the world's factions inside, on their groups: loyalty and standing as lines, a plot and its
 * coup, our schemes resolved on them, a group won over to us, a deed to a class.
 */
class AbroadTest extends MockGame {
    static final String V = "community:villages", P = "community:pickers";
    final int[] day = {0};
    static final Random ZERO = new Random() { @Override public double nextDouble() { return 0; } };
    static final Random ONE = new Random() { @Override public double nextDouble() { return 0.999; } };

    @BeforeEach
    void setUp() {
        Diplomacy.st = new Diplomacy.State();
        Diplomacy.clock = () -> day[0];
        Diplomacy.us = () -> 100;
        Reputation.values.clear();
        Reputation.pairs.clear();
        Reputation.ledger.clear();
        Diplomacy.FactionSystem s = new Diplomacy.FactionSystem();
        s.government = "strongman";
        s.jobs.put("dependants", 25.0); s.jobs.put("fighters", 10.0); s.jobs.put("farmers", 65.0);
        Diplomacy.st.systems.put(V, s);
        Diplomacy.st.heads.put(V, 200.0);
        plugin.roster.pop.groups.clear();
        plugin.roster.pop.schemes.clear();
    }

    private Society.Scheme scheme(String kind, String target) {
        Society.Scheme s = new Society.Scheme();
        s.kind = kind; s.schemer = "Jirka"; s.against = V; s.target = target;
        plugin.roster.pop.schemes.add(s);
        return s;
    }

    @Test
    void ourSchemeAbroadIsResolvedOnItsGroupsNotTheGms() {
        Society.Scheme s = scheme("incite", "farmers");
        assertTrue(Abroad.handles(s));
        List<String> out = plugin.succeed(s, 100, 0);
        assertTrue(String.join(" ", out).contains("incited"), out.toString());
        assertEquals(-20, Abroad.loyalty(V, "farmers"), 1e-9);
        assertTrue(plugin.roster.pop.schemes.isEmpty());
        assertFalse(Abroad.handles(scheme("sabotage", "the mill")), "a sabotage stays the GM's");
    }

    @Test
    void aGroupAtMinusThirtyPlotsAndAtAThirdOfTheCloutRises() {
        Abroad.succeed(scheme("incite", "farmers"));
        Abroad.succeed(scheme("incite", "farmers"));
        List<String> out = Abroad.month(ZERO);
        String all = String.join(" ", out);
        assertTrue(all.contains("plot against its leader") && all.contains("A COUP in"), all);
        assertNull(Abroad.plot(V), "risen: the plot is over");
        assertEquals(-40 * Abroad.SOFTEN + Abroad.NEW_REGIME, Abroad.loyalty(V, "farmers"), 1e-9, "the old rule's lines softened (the 180th), then their own new leader");
    }

    @Test
    void aCrushedCoupCostsTheBackerAndATenthOfThePlotters() {
        Abroad.WorldPlot p = Abroad.plotFor(V);
        p.jobs.add("fighters");
        p.backer = US;
        p.backed = true;
        double h = Diplomacy.heads(V), fighters = Abroad.group(V, "fighters").heads();
        List<String> out = Abroad.coup(p, ONE);
        assertTrue(String.join(" ", out).contains("crushed"), out.toString());
        assertEquals(h - fighters * 0.1, Diplomacy.heads(V), 1e-9);
        assertEquals(-30, Reputation.raw(V), "our backing known");
        assertEquals(Abroad.FORCE, Abroad.loyalty(V, "fighters"), 1e-9);
    }

    @Test
    void itsLeaderMurderedItsGroupsInTurmoilAndAStrongmansSubjectsTurn() {
        Diplomacy.makeSubject(P, V, "tributary", 0);
        List<String> out = Abroad.succeed(scheme("murder", Abroad.LEADER));
        assertTrue(String.join(" ", out).contains("murdered"), out.toString());
        assertEquals(Abroad.TURMOIL, Abroad.loyalty(V, "farmers"), 1e-9);
        assertEquals(-30, Reputation.pair(P, V), "a strongman with no heir: his realm falls apart");
    }

    @Test
    void aStrongmanGoneSoftensThePassingLinesHisRuleLeftNotItsHistory() {   // the 180th
        Population.Group ours = plugin.roster.pop.groupOrNew("Scouts");
        ours.heads = 5;
        Society.add(ours.toward.computeIfAbsent(V, k -> new java.util.ArrayList<>()), "", "raided us", -20, 90, 0);
        Society.live(ours.toward.get(V), "old", "an old grudge", -8);
        Diplomacy.st.danger.put(Diplomacy.dk(V, P), 40.0);
        Diplomacy.st.danger.put(Diplomacy.dk(P, V), 40.0);
        Reputation.changePair(P, V, -25, "a war", "the game");
        Abroad.succeed(scheme("incite", "farmers"));
        List<String> out = Abroad.succeed(scheme("murder", Abroad.LEADER));
        assertTrue(String.join(" ", out).contains("keep 75 %"), out.toString());
        assertEquals(-20 * Abroad.SOFTEN + Abroad.TURMOIL, Abroad.loyalty(V, "farmers"), 1e-9, "the incitement softened, the turmoil new");
        assertEquals(-20 * Abroad.SOFTEN - 8, Society.sum(ours.toward.get(V), 0), 1e-9, "our scouts' passing grudge softened, the live one kept");
        assertEquals(30, Diplomacy.st.danger.get(Diplomacy.dk(V, P)), 1e-9, "the danger seen in it");
        assertEquals(40, Diplomacy.st.danger.get(Diplomacy.dk(P, V)), 1e-9, "the danger it sees in others stays");
        assertEquals(-25, Reputation.pair(P, V), "the deeds' ledger stays");
    }

    @Test
    void aCouncilsLeaderMurderedSoftensNothingTheGmsWordAsTheMurder() {
        Diplomacy.st.systems.get(V).government = "council";
        Abroad.succeed(scheme("incite", "farmers"));
        Abroad.succeed(scheme("murder", Abroad.LEADER));
        assertEquals(-20 + Abroad.TURMOIL, Abroad.loyalty(V, "farmers"), 1e-9, "not his person's rule: nothing softens");
        Diplomacy.st.systems.get(V).government = "prince";
        List<String> out = Abroad.leaderDies(V, "dead");
        assertTrue(out.get(0).contains("leader is dead"), out.toString());
        assertEquals(-20 * Abroad.SOFTEN + Abroad.TURMOIL, Abroad.loyalty(V, "farmers"), 1e-9, "a prince's: softened (the new turmoil replaces the old)");
    }

    @Test
    void aBackedPlotRisesSooner() {
        Abroad.WorldPlot p = Abroad.plotFor(V);
        p.jobs.add("fighters");
        double before = Abroad.share(p);
        Society.Scheme s = scheme("back", "its plot");
        s.fighters = 20; s.level = 4;
        Abroad.succeed(s);
        assertTrue(Abroad.share(p) > before);
        assertEquals(US, p.backer);
    }

    @Test
    void aSwayedGroupLeansToUsAndIsWonOver() {
        Reputation.values.put(V, 40);
        Abroad.succeed(scheme("sway", "farmers"));
        assertEquals(60, Abroad.standing(V, "farmers", US), 1e-9);
        List<String> out = Abroad.month(ZERO);
        assertTrue(String.join(" ", out).contains("would join us"), out.toString());
        Abroad.Lean x = Diplomacy.st.wleans.get(0);
        assertEquals(50, Abroad.need(x), 1e-9, "50 + its loyalty ÷ 5");
        List<String> w = Abroad.winOver(x, 60, ZERO);
        assertTrue(String.join(" ", w).contains("join us"), w.toString());
        Population.Group g = plugin.roster.pop.group(Diplomacy.name(V) + "'s farmers");
        assertNotNull(g);
        assertEquals(130, g.heads);
        assertEquals(70, Diplomacy.heads(V), 1e-9);
        assertEquals(40 - 20, Reputation.raw(V), "it took its farmers: −20");
        assertTrue(g.xp > 0, "their work's XP comes with them");
    }

    @Test
    void aDeedToAClassReachesThatJobsGroupsAtHalf() {
        Diplomacy.FactionSystem s = new Diplomacy.FactionSystem();
        s.jobs.put("traders", 10.0);
        Diplomacy.st.systems.put(P, s);
        Diplomacy.st.heads.put(P, 50.0);
        Population.Group ours = plugin.roster.pop.groupOrNew("Merchants");
        ours.heads = 5;
        Abroad.ourInterest = g -> "trade";
        Abroad.classDeed(US, "traders", -20, "traders robbed");
        assertEquals(-10, Abroad.standing(P, "traders", US) - Diplomacy.view(P, US), 1e-9, "the pickers' traders heard it");
        Abroad.classDeed(V, "traders", -20, "a caravan burned");
        assertEquals(-10, Society.sum(ours.toward.get(V), 0), 1e-9, "our traders too");
    }
}
