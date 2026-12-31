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

    // ------------------------------------------------------------------ 06d's starting states (the 180th's check)
    private static Diplomacy.FactionSystem system(String f, String gov, double heads, Object... jobs) {
        Diplomacy.FactionSystem s = new Diplomacy.FactionSystem();
        s.government = gov;
        for (int i = 0; i < jobs.length; i += 2) s.jobs.put((String) jobs[i], ((Number) jobs[i + 1]).doubleValue());
        Diplomacy.st.systems.put(f, s);
        Diplomacy.st.heads.put(f, heads);
        return s;
    }

    private static com.google.gson.JsonArray rows(String json) { return com.google.gson.JsonParser.parseString(json).getAsJsonArray(); }

    @Test
    void roznasGoneAppointerMakesEveryGroupRiseAndTheCoupEndsTheGrievance() {
        String R = "community:rozna";
        system(R, "appointed", 300, "crafters", 60, "farmers", 40);
        Diplomacy.seedLoyal(rows("[[\"community:rozna\", \"*\", \"regime\", -20, \"the company that appointed it is gone\"]]"));
        assertEquals(-20, Abroad.loyalty(R, "crafters"), 1e-9);
        List<String> out = Abroad.month(ZERO);
        assertTrue(String.join(" ", out).contains("A COUP in"), out.toString());
        assertEquals(-10 + Abroad.NEW_REGIME, Abroad.loyalty(R, "farmers"), 1e-9, "the old regime's grievance ends with it; appointed −10 stays (the GM's to change)");
        assertEquals("Rožná's uranium miners", Diplomacy.name(R));
    }

    @Test
    void aHeldGroupNeitherPlotsNorCountsButAPlotOfTheFreeWaits() {
        String B = P;   // a faction of the test world (the Rebels are on the real map only)
        system(B, "council", 100, "fighters", 50, "unskilled", 20, "held inmates", 30);
        double free = Diplomacy.strength(B);
        Diplomacy.seedLoyal(rows("[[\"community:pickers\", \"held inmates\", \"held\", -50, \"held\"], [\"community:pickers\", \"unskilled\", \"start\", -40, \"a plot waiting\"]]"));
        Abroad.month(ZERO);
        Abroad.WorldPlot p = Abroad.plot(B);
        assertNotNull(p, "the unskilled plot");
        assertEquals(List.of("unskilled"), p.jobs, "the held do not");
        assertTrue(Abroad.share(p) < Abroad.THIRD, "a plot waiting: under a third of the free's clout");
        system(B, "council", 100, "fighters", 50, "unskilled", 20);
        assertEquals(Diplomacy.strength(B), free, 1e-9, "the held add nothing to its strength");
    }

    @Test
    void theWorldsLawsActOnLoyaltyAndATheocracysPeopleHoldTheFaith() {   // 221, the 181st
        Diplomacy.FactionSystem s = system(P, "theocracy", 100, "farmers", 50, "fighters", 50);
        s.laws.put("faith", "one faith");
        s.laws.put("justice", "death");
        Abroad.month(ZERO);
        assertEquals(15 + 10 - 5, Abroad.loyalty(P, "farmers"), 1e-9, "the faithful's theocracy +15 and one faith +10; the death penalty −5 for the food's");
        assertEquals(15 + 10 + 5 - 5, Abroad.loyalty(P, "fighters"), 1e-9, "the fighters like the hard justice +5; the volunteers' service −5");
        assertNull(Abroad.plot(P), "no plot in a believing theocracy");
        s.government = "assembly";
        s.laws.put("faith", "free");
        Abroad.month(ZERO);
        assertEquals(10 - 5, Abroad.loyalty(P, "farmers"), 1e-9, "an assembly +10, no faith lines once free");
        assertEquals("food,faith", Abroad.interests(withFaith(), "farmers"));
        assertEquals("faith", Abroad.interests(withFaith(), "dependants"));
    }

    private static Diplomacy.FactionSystem withFaith() { Diplomacy.FactionSystem s = new Diplomacy.FactionSystem(); s.government = "theocracy"; return s; }

    @Test
    void anAttackOnTheBrewersSanctuaryIsSeenByEveryone() {
        String H = "community:brewers";
        system(H, "company", 100, "crafters", 100).laws.put("sanctuary", "no fighting");
        Diplomacy.attack(V, H, "");
        assertTrue(Diplomacy.danger(V, P) >= Diplomacy.SANCTUARY, "even the far pickers: " + Diplomacy.danger(V, P));
        double before = Diplomacy.danger(P, V);
        Diplomacy.attack(P, V, "");
        assertTrue(Diplomacy.danger(P, H) < Diplomacy.SANCTUARY, "no sanctuary, no flat danger");
        assertTrue(Diplomacy.danger(P, V) > before);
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
        assertEquals(40 - 60, Reputation.raw(V), "two thirds of its people gone to us (the 232nd): the most one deed costs");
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

    // ------------------------------------------------------------------ the shadow factions and the titles (TODO 53)
    @Test
    void aGroupGoesHalfByItsFactionHalfByItsTrade() {
        Diplomacy.FactionSystem s = new Diplomacy.FactionSystem();
        s.government = "strongman";
        s.jobs.put("farmers", 100.0);
        Diplomacy.st.systems.put(P, s);
        Diplomacy.st.heads.put(P, 130.0);   // as many farmers as in the villages (65 % of 200)
        Diplomacy.st.radios.add(V); Diplomacy.st.radios.add(P);
        Reputation.change(V, 40, "a test", "the GM");
        double other = Reputation.of(P);
        assertEquals(20 + other / 2, Abroad.shadow("farmers"), 1, "the farmers of both, by their heads");
        assertEquals((40 + Abroad.shadow("farmers")) / 2, Abroad.standing(V, "farmers", US), 1e-9);
        assertEquals((other + Abroad.shadow("farmers")) / 2, Abroad.standing(P, "farmers", US), 1e-9, "a people who never met us has heard from the others");
        double before = Abroad.standing(P, "farmers", US), fighters = Abroad.standing(V, "fighters", US);
        assertTrue(String.join("", Abroad.classDeed(US, "farmers", 20, "their harvest saved")).contains("The farmers, wherever they live: +20"));
        assertEquals(before + 10, Abroad.standing(P, "farmers", US), 1e-9, "half of the deed, everywhere");
        assertEquals(fighters, Abroad.standing(V, "fighters", US), 1e-9, "only theirs");
        assertEquals("class:farmers", Reputation.ledger.get(Reputation.ledger.size() - 1).faction());
        assertTrue(Abroad.shadows().stream().anyMatch(x -> x.startsWith("farmers +")), Abroad.shadows().toString());
        // one that owes its leader little goes by the better of the two, and leans to us
        Society.add(Abroad.loyaltyLines(V, "farmers"), "", "beaten", -25, 90, Abroad.now());
        assertEquals(Math.max(40, Abroad.shadow("farmers")), Abroad.standing(V, "farmers", US), 1e-9);
        assertEquals(Diplomacy.view(V, P), Abroad.standing(V, "farmers", P), 1e-9, "only toward us");
    }

    @Test
    void theTitlesGoBeforeUs() {
        assertEquals("", Reputation.title());
        for (int k = 0; k < Reputation.FRIENDS; k++) Reputation.change("community:t" + k, 20, "a test", "the GM");
        assertEquals("Champion", Reputation.title());
        assertEquals(Reputation.CHAMPION, Reputation.title(P));
        assertEquals(0, Reputation.title("raiders:pond"));
        assertTrue(Reputation.titleText().contains("Champions"));
        int raw = Reputation.raw(P);
        assertEquals(raw + Reputation.CHAMPION, Reputation.of(P));
        for (int k = 0; k < 9; k++) Reputation.ledger.add(new Reputation.Deed(day[0], "raiders:pond", -50, Reputation.AMBUSH, "the game"));
        assertEquals("Champion", Reputation.title(), "raiders ambushed are nobody's grief");
        for (int k = 0; k < Reputation.BLOWS; k++) Reputation.ledger.add(new Reputation.Deed(day[0], "traders", -50, k % 2 == 0 ? Reputation.AMBUSH : Reputation.IN_A_TALK, "the game"));
        assertEquals("Berserker", Reputation.title());
        assertEquals(raw + Reputation.BERSERKER, Reputation.of(P));
        java.util.function.IntSupplier was = Reputation.clock;
        Reputation.clock = () -> Reputation.YEAR + 1;
        try { assertEquals("Champion", Reputation.title(), "a year later it is forgotten"); } finally { Reputation.clock = was; }
    }

    @Test
    void hisDeedsCountTwiceWithKarmaBeacon() {
        org.mockbukkit.mockbukkit.entity.PlayerMock p = player();
        Character c = plugin.character(p);
        c.name = "Ota";
        int raw = Reputation.raw(P);
        Reputation.change(P, 3, "Ota gave more than their price", "the game");
        assertEquals(raw + 3, Reputation.raw(P));
        c.perks.add(new Character.Feat(Reputation.BEACON, "perk", ""));
        Reputation.change(P, 3, "Ota gave more than their price", "the game");
        assertEquals(raw + 9, Reputation.raw(P));
        Reputation.change(P, -2, "caught in their colours", "Ota");
        assertEquals(raw + 5, Reputation.raw(P), "the bad too");
        Reputation.change(P, 5, "a quest done", "the game");
        assertEquals(raw + 10, Reputation.raw(P), "what we all did counts once");
    }
}
