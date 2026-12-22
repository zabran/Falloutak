package cz.lollywood.falloutak;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static cz.lollywood.falloutak.Diplomacy.US;
import static org.junit.jupiter.api.Assertions.*;

/**
 * THE SOCIETY'S STAGE 5 (Lore `06c-DIPLOMACY`): relations, treaties and their breaches, danger with its eyes, fear and coalitions,
 * subjects and their bands, a group of ours leaning to another faction, the world's factions' month. The factions here are the
 * communities (no world map: every seat unknown, so every faction hears and sees at a day's march).
 */
class DiplomacyTest extends MockGame {
    static final String V = "community:villages", P = "community:pickers", I = "community:ironworks", B = "community:brewers", T = "community:telc";
    final int[] day = {0};
    final double[] us = {100};
    static final Random ZERO = new Random() { @Override public double nextDouble() { return 0; } };

    @BeforeEach
    void setUp() {
        Diplomacy.st = new Diplomacy.State();
        Diplomacy.clock = () -> day[0];
        Diplomacy.us = () -> us[0];
        Reputation.values.clear();
        Reputation.ledger.clear();
        for (String f : List.of(V, P, I, B, T)) Diplomacy.st.strengths.put(f, 100.0);
        plugin.roster.pop.groups.clear();
        plugin.roster.pop.people.clear();
        plugin.roster.pop.plots.clear();
    }

    @Test
    void aTradePactNeedsItsSumAndHalvesTheTolls() {
        assertEquals(-10, Diplomacy.acceptance(US, V, "trade", true), 1e-9, "−20 + 0 + 10 × (1 − 1) + 10 its interest");
        assertTrue(Diplomacy.propose(US, V, "trade", "", "").contains("refuses"));
        Reputation.values.put(V, 30);
        String m = Diplomacy.propose(US, V, "trade", "", "");
        assertTrue(m.contains("signs"), m);
        assertTrue(Diplomacy.has(US, V, "trade"));
        assertEquals(5, Diplomacy.toll(US, V, 9), "halved, rounded up");
        assertEquals(9, Diplomacy.toll(US, P, 9));
    }

    @Test
    void aFavourOwedMakesTheYesAndIsSpent() {
        Reputation.values.put(V, 10);   // −20 + 5 + 10 = −5: a refusal without the favour
        Diplomacy.favour(V, US, 1);
        String m = Diplomacy.propose(US, V, "trade", "", "");
        assertTrue(m.contains("signs") && m.contains("a favour spent"), m);
        assertEquals(0, Diplomacy.favours(V, US));
    }

    @Test
    void pactsAndAlliancesAtMostThreeAFaction() {
        for (String f : List.of(V, P, I, B)) Reputation.values.put(f, 60);
        Diplomacy.sign(US, V, "non-aggression", "");
        Diplomacy.sign(US, P, "trade", "");
        Diplomacy.sign(US, I, "alliance", "");
        assertTrue(Diplomacy.cannot(US, B, "defensive").contains("at most 3"));
        assertNull(Diplomacy.cannot(US, B, "passage"), "passage is no pact");
        assertTrue(Diplomacy.cannot(US, V, "non-aggression").contains("already"));
        Reputation.values.put(T, 40);
        assertTrue(Diplomacy.cannot(T, P, "alliance").contains("needs +50"), "an alliance needs +50");
    }

    @Test
    void breakingANonAggressionPactCostsTheVictimEveryoneWhoHearsOurDangerAndOurLoyalty() {
        Population.Group g = plugin.roster.pop.groupOrNew("Guards");
        g.heads = 5;
        Diplomacy.Treaty t = Diplomacy.sign(US, V, "non-aggression", "");
        List<String> out = Diplomacy.breakTreaty(t, US, "a raid");
        assertEquals(-50, Reputation.raw(V), out.toString());
        assertEquals(-25, Reputation.raw(P), "everyone who hears (no seats known: all)");
        assertEquals(25, Diplomacy.danger(US, V), 1e-9, "the victim sees it whole");
        assertEquals(12.5, Diplomacy.danger(US, P), 1e-9, "the others at a day's march: ÷ 2");
        assertEquals(-75, Reputation.of(V), "its number for us: the deeds and the danger it sees");
        assertEquals(-10, Society.sum(g.loyaltyLines, plugin.roster.pop.worldHours), 1e-9, "our groups −10");
        assertFalse(Diplomacy.has(US, V, "non-aggression"));
    }

    @Test
    void aBrokenHostageDealGivesTheHostageToTheVictimAndAPeaceBondLosesThePledge() {
        List<String> h = Diplomacy.breakTreaty(Diplomacy.sign(V, P, "hostages", "Jana for Petr"), V, "");
        assertTrue(String.join(" ", h).contains("hostage is") && String.join(" ", h).contains("Jana for Petr"), h.toString());
        List<String> b = Diplomacy.breakTreaty(Diplomacy.sign(V, P, "peace bond", "a month of grain"), V, "");
        assertTrue(String.join(" ", b).contains("pledge is lost"), b.toString());
        assertEquals(-50, Diplomacy.raw(V, P), "a peace bond broken as a truce");
    }

    @Test
    void theEyesTakeKinDistanceAlliesSubjectsAndStrength() {
        Diplomacy.st.kin.put(I, "farmers");
        Diplomacy.st.kin.put(V, "farmers");
        assertEquals(1.5 / 2, Diplomacy.eyes(I, P, V), 1e-9, "kin of the victim × 1.5, a day's march ÷ 2");
        Diplomacy.sign(B, P, "alliance", "");
        assertEquals(0.5 * 2 / 3, Diplomacy.eyes(B, P, V), 1e-9, "its ally × 2/3");
        Diplomacy.makeSubject(T, P, "vassal", 0.2);
        assertEquals(0.5 * 0.1, Diplomacy.eyes(T, P, V), 1e-9, "its vassal × 0.1");
        Diplomacy.st.strengths.put(P, 1000.0);
        assertEquals(1.0 * 2, Diplomacy.eyes(V, P, V), 1e-9, "the victim itself, the strength ratio capped at 2");
    }

    @Test
    void dangerFadesTwoAMonthButNotBetweenEnemies() {
        Diplomacy.deed(P, V, 10, "a raid");
        assertEquals(10, Diplomacy.danger(P, V), 1e-9);
        assertEquals(5, Diplomacy.danger(P, I), 1e-9);
        Diplomacy.month(ZERO);
        assertEquals(8, Diplomacy.danger(P, V), 1e-9);
        assertEquals(3, Diplomacy.danger(P, I), 1e-9);
        Diplomacy.set(P, V, -60, "GM");
        Diplomacy.month(ZERO);
        assertEquals(8, Diplomacy.danger(P, V), 1e-9, "at war: no fading");
        assertEquals(1, Diplomacy.danger(P, I), 1e-9);
        assertEquals(-60 - 8, Diplomacy.view(V, P), "the danger a line off its number");
    }

    @Test
    void ReputationIsTheDeedsLessTheDangerItSeesInUs() {
        Reputation.values.put(V, 10);
        Diplomacy.st.danger.put(Diplomacy.dk(US, V), 15.0);
        assertEquals(-5, Reputation.of(V));
        Reputation.change(V, 5, "a gift", "GM");
        assertEquals(15, Reputation.raw(V));
        assertEquals(0, Reputation.of(V));
    }

    @Test
    void growingFastAddsDangerEachMonth() {
        Diplomacy.month(ZERO);                           // the snapshot
        Diplomacy.st.strengths.put(P, 135.0);            // +35 %: +3
        Diplomacy.month(ZERO);
        assertEquals(3 * 0.5 * 1.35, Diplomacy.danger(P, V), 1e-9, "3 × the eyes (a day's march ÷ 2, × the ratio 1.35)");
    }

    @Test
    void anAfraidFactionAcceptsMoreAndOffersUsNoAggression() {
        us[0] = 400;
        Reputation.values.put(V, 40);
        Diplomacy.st.danger.put(Diplomacy.dk(US, V), 30.0);
        assertTrue(Diplomacy.afraid(V, US));
        assertEquals(-20 + 10 / 2.0 + 10 * 3 + 25, Diplomacy.acceptance(US, V, "non-aggression", true), 1e-9);
        Diplomacy.proposals();
        assertEquals(1, Diplomacy.st.offers.size());
        Diplomacy.Offer o = Diplomacy.st.offers.get(0);
        assertEquals(V, o.from);
        assertEquals("non-aggression", o.kind);
        assertTrue(Diplomacy.answer(o, true, "Leader").startsWith("Signed"));
        assertTrue(Diplomacy.has(V, US, "non-aggression"));
    }

    @Test
    void aCoalitionFormsAgainstTheDangerousAndEndsWhenTheDangerFades() {
        Diplomacy.st.strengths.put(V, 300.0);
        for (String f : List.of(P, I, B)) Diplomacy.st.danger.put(Diplomacy.dk(V, f), 60.0);
        List<String> out = Diplomacy.coalitions(ZERO);
        Diplomacy.Coalition c = Diplomacy.coalitionAgainst(V);
        assertNotNull(c, out.toString());
        assertEquals(List.of(P, I, B), c.members);
        for (String f : List.of(P, I, B)) Diplomacy.st.danger.put(Diplomacy.dk(V, f), 20.0);
        Diplomacy.coalitions(ZERO);
        assertNull(Diplomacy.coalitionAgainst(V));
    }

    @Test
    void noCoalitionWhenTheyCannotMatchItAndItsAllies() {
        Diplomacy.st.strengths.put(V, 300.0);
        Diplomacy.st.strengths.put(T, 200.0);
        Diplomacy.sign(V, T, "alliance", "");
        for (String f : List.of(P, I, B)) Diplomacy.st.danger.put(Diplomacy.dk(V, f), 60.0);
        Diplomacy.coalitions(ZERO);
        assertNull(Diplomacy.coalitionAgainst(V), "300 against 500");
    }

    @Test
    void aSubjectsLoyaltyBandsAndItsRising() {
        Diplomacy.st.strengths.put(P, 50.0);
        Diplomacy.st.strengths.put(V, 200.0);
        Diplomacy.makeSubject(P, V, "vassal", 0.2);
        assertEquals(-75 * 0.25, Diplomacy.loyalty(Diplomacy.subject(P)), 1e-9);
        assertEquals("pays half, defends only itself", Diplomacy.band(Diplomacy.loyalty(Diplomacy.subject(P))));
        for (String f : List.of(I, B, T)) Diplomacy.makeSubject(f, V, "vassal", 0.1);
        assertEquals(-75 * 0.25 - 5, Diplomacy.loyalty(Diplomacy.subject(P)), 1e-9, "a vassal past 3: −5");
        Diplomacy.set(P, V, -60, "GM");
        Diplomacy.subjects(ZERO);
        assertNull(Diplomacy.subject(P), "it rose and won (its 50 against 200: 20 %, the roll 0)");
        assertTrue(Diplomacy.has(P, V, "truce"));
        assertEquals(0.15, makeTributary(), 1e-9);
    }

    double makeTributary() { Diplomacy.makeSubject(T, I, "tributary", 0.25); return Diplomacy.subject(T).share; }

    @Test
    void aTruceLastsThreeMonthsAndOneATenPercentOfTheWarsBalance() {
        day[0] = 40;
        Diplomacy.Treaty t = Diplomacy.truce(V, P, 0.35);
        assertEquals(40 + 6 * 30, t.until);
        day[0] = 40 + 180;
        Diplomacy.month(ZERO);
        assertFalse(Diplomacy.has(V, P, "truce"));
    }

    @Test
    void aNonAggressionPactEndsAtAMonthsNoticeAndATradePactCostsTen() {
        Reputation.values.put(V, 30);
        Diplomacy.Treaty n = Diplomacy.sign(US, V, "non-aggression", "");
        Diplomacy.end(n, US);
        assertEquals(30, n.endsAt);
        assertTrue(Diplomacy.has(US, V, "non-aggression"));
        day[0] = 30;
        Diplomacy.month(ZERO);
        assertFalse(Diplomacy.has(US, V, "non-aggression"));
        Diplomacy.end(Diplomacy.sign(US, V, "trade", ""), US);
        assertEquals(20, Reputation.raw(V));
    }

    @Test
    void anAttackBreaksTheTreatiesForbiddingItAndItsPartnersAreCalled() {
        Reputation.values.put(V, 30);
        Diplomacy.sign(V, P, "defensive", "");
        Diplomacy.sign(US, V, "non-aggression", "");
        List<String> out = Diplomacy.attack(US, V, "");
        assertFalse(Diplomacy.has(US, V, "non-aggression"));
        assertEquals(25 + 10, Diplomacy.danger(US, V), 1e-9, "the breach 25 and an attack on one that liked us 10");
        assertTrue(String.join(" ", out).contains("joins"), out.toString());
        Diplomacy.st.strengths.put(I, 10.0);
        Diplomacy.sign(T, I, "defensive", "");
        Diplomacy.st.danger.put(Diplomacy.dk(US, I), 30.0);
        List<String> o2 = Diplomacy.attack(US, T, "");
        assertFalse(Diplomacy.has(T, I, "defensive"), "an afraid partner refuses the call: the pact ends " + o2);
        assertEquals(-30, Diplomacy.raw(I, T));
    }

    @Test
    void aGroupLeaningToAFriendlyFactionDefectsAfterAWeek() {
        Population pop = plugin.roster.pop;
        Population.Group g = pop.groupOrNew("Pickers");
        g.heads = 4;
        Society.live(g.toward.computeIfAbsent(V, x -> new ArrayList<>()), "", "the villages' kin", 80);
        List<Population.Group> ours = List.of(g);
        List<String> a = plugin.defectionWeek(ours, 0);
        assertTrue(String.join(" ", a).contains("leans to"), a.toString());
        assertEquals(V, g.defectTo);
        List<String> b = plugin.defectionWeek(ours, 7 * 24);
        assertTrue(String.join(" ", b).contains("DEFECTS"), b.toString());
        assertEquals(0, g.heads);
    }

    @Test
    void aGroupLeaningToAHostileFactionPlotsWithItsBacking() {
        Population pop = plugin.roster.pop;
        Population.Group g = pop.groupOrNew("Pickers");
        g.heads = 4;
        Reputation.values.put(V, -30);
        Society.live(g.toward.computeIfAbsent(V, x -> new ArrayList<>()), "", "promised land", 120);
        plugin.defectionWeek(List.of(g), 0);
        List<String> b = plugin.defectionWeek(List.of(g), 7 * 24);
        assertTrue(String.join(" ", b).contains("backing"), b.toString());
        Society.Plot p = Society.plotOf(pop, g);
        assertNotNull(p);
        assertEquals(V, p.backer);
        assertTrue(p.backing > 0);
        assertEquals(4, g.heads, "it stays to plot");
        assertEquals(Diplomacy.BACKED, Diplomacy.danger(V, US), 1e-9, "its danger +10 in our eyes");
    }

    @Test
    void aLeanThatFallsUnderFiftyIsOver() {
        Population.Group g = plugin.roster.pop.groupOrNew("Pickers");
        g.heads = 4;
        List<Society.Line> l = g.toward.computeIfAbsent(V, x -> new ArrayList<>());
        Society.live(l, "k", "kin", 80);
        plugin.defectionWeek(List.of(g), 0);
        Society.live(l, "k", "kin", 20);
        List<String> b = plugin.defectionWeek(List.of(g), 7 * 24);
        assertTrue(String.join(" ", b).contains("no longer leans"), b.toString());
        assertEquals(4, g.heads);
    }

    @Test
    void trueFacesAddFiftyToTheWatchersNeed() {
        assertEquals(150, Disguise.need(5, false, false, false, true), 1e-9);
        assertEquals(100, Disguise.need(5, false, false, false), 1e-9);
    }

    @Test
    void thePagesOpenTheLeaderProposesAndTheGmEntersADeed() {
        org.mockbukkit.mockbukkit.entity.PlayerMock gm = player();
        Reputation.values.put(V, 30);
        Menus.faction(gm);
        click("Diplomacy");
        click(Diplomacy.name(V));
        click("Propose: trade");
        assertTrue(Diplomacy.has(US, V, "trade"));
        Reputation.gmPage(gm);
        click("Diplomacy (the world's factions)");
        click(Diplomacy.name(P));
        click("A deed of its");
        click("Enter it", "o", Diplomacy.name(V), "k", "attacks", "why", "a raid");
        assertEquals(5, Diplomacy.danger(P, V), 1e-9);
        click("Its level, strength, seat, kin");
        click("Keep it", "l", 3f, "s", "", "p", "", "k", "");
        assertEquals(3, Diplomacy.level(P), 1e-9);
        assertFalse(Diplomacy.st.strengths.containsKey(P), "an empty strength: by its fighters");
        click("Make it a subject");
        click("Make it so", "o", Diplomacy.name(V), "k", "vassal", "s", 20f);
        assertEquals(V, Diplomacy.subject(P).overlord);
    }

    @Test
    void theStateIsSavedAndLoaded() {
        Diplomacy.sign(V, P, "trade", "");
        Diplomacy.st.danger.put(Diplomacy.dk(V, P), 12.0);
        Diplomacy.save();
        Diplomacy.load(plugin.getDataFolder().toPath());
        assertTrue(Diplomacy.has(V, P, "trade"));
        assertEquals(12, Diplomacy.danger(V, P), 1e-9);
    }
}
