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
        Reputation.pairs.clear();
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
    void noCapOnPactsOnlyTheReputationEachNeeds() {
        for (String f : List.of(V, P, I, B)) Reputation.values.put(f, 60);
        Diplomacy.sign(US, V, "non-aggression", "");
        Diplomacy.sign(US, P, "trade", "");
        Diplomacy.sign(US, I, "alliance", "");
        assertNull(Diplomacy.cannot(US, B, "defensive"), "a fourth pact: no cap (the 177th)");
        assertTrue(Diplomacy.cannot(US, V, "non-aggression").contains("already"));
        assertTrue(Diplomacy.cannot(T, P, "alliance").contains("+50"), "an alliance needs +50");
    }

    @Test
    void theWorldsPairsAreReputationsInOneLedger() {
        Diplomacy.relate(V, P, 30, "a fair trade", "GM");
        assertEquals(30, Reputation.pair(P, V));
        assertEquals(Reputation.key(V, P), Reputation.ledger.get(Reputation.ledger.size() - 1).faction());
        Reputation.save();
        Reputation.load(plugin.getDataFolder().toPath());
        assertEquals(30, Reputation.pair(V, P), "kept in reputation.json");
    }

    @Test
    void aTradePactsTollsAreAdjustable() {
        Reputation.values.put(V, 30);
        assertTrue(Diplomacy.propose(US, V, "trade", "", "", 0).contains("signs"));
        assertEquals(0, Diplomacy.toll(US, V, 9), "no tolls");
        Diplomacy.treaty(US, V, "trade").tolls = 1;
        assertEquals(9, Diplomacy.toll(US, V, 9), "all");
    }

    @Test
    void aTradePactCanTaxTheGoodsInsteadOfTheTolls() {
        Reputation.values.put(V, 30);
        assertTrue(Diplomacy.propose(US, V, "trade", "", "", 0.5, 0.02).contains("a tax of 2 %"));
        assertEquals(20, Diplomacy.charge(US, V, 30, 1000), "2 % of the goods' worth instead of the toll");
        assertEquals(5, Diplomacy.toll(US, V, 9), "no goods' worth known: the toll's share");
        assertEquals(30, Diplomacy.charge(US, P, 30, 1000), "no pact: the toll whole");
    }

    @Test
    void aCoalitionsMembersHoldItsTargetAnEnemyWithoutTheFearBonus() {
        us[0] = 250;   // under half of it each, together a match
        for (String f : List.of(V, P, I)) { Reputation.values.put(f, 20); Diplomacy.st.danger.put(Diplomacy.dk(US, f), 60.0); }
        assertTrue(Diplomacy.afraid(V, US));
        double before = Diplomacy.acceptance(US, V, "trade", true);
        Diplomacy.coalitions(ZERO);
        assertNotNull(Diplomacy.coalitionAgainst(US));
        assertTrue(Reputation.of(V) <= Reputation.ENEMY, "the players its enemy: shot on sight");
        assertEquals(Reputation.Band.ENEMY, Reputation.bandOf(V));
        assertTrue(Diplomacy.acceptance(US, V, "trade", true) < before - 25 + 1e-9, "no +25 for fear, its reputation an enemy's");
    }

    @Test
    void aMemberLeavesWhenItLikesTheTargetAndOneLeftEndsIt() {
        Diplomacy.st.strengths.put(V, 300.0);
        for (String f : List.of(P, I, B)) Diplomacy.st.danger.put(Diplomacy.dk(V, f), 60.0);
        Diplomacy.coalitions(ZERO);
        assertTrue(Diplomacy.view(P, V) <= Reputation.ENEMY, "a member holds the target an enemy");
        Diplomacy.st.danger.put(Diplomacy.dk(V, P), 10.0);
        Diplomacy.set(P, V, 60, "GM");
        assertEquals(Reputation.ENEMY, Diplomacy.view(P, V), "an enemy whatever it thinks of it otherwise");
        Diplomacy.set(P, V, 30, "GM");
        Diplomacy.set(I, V, 30, "GM");
        List<String> out = Diplomacy.coalitions(ZERO);
        assertNull(Diplomacy.coalitionAgainst(V), out.toString());
        assertTrue(String.join(" ", out).contains("one member is left"), out.toString());
    }

    @Test
    void aCoalitionEndsWhenItsTargetIsEliminated() {
        Diplomacy.st.strengths.put(V, 300.0);
        for (String f : List.of(P, I, B)) Diplomacy.st.danger.put(Diplomacy.dk(V, f), 60.0);
        Diplomacy.coalitions(ZERO);
        Diplomacy.st.gone.add(V);
        List<String> out = Diplomacy.coalitions(ZERO);
        assertNull(Diplomacy.coalitionAgainst(V));
        assertTrue(String.join(" ", out).contains("no more"), out.toString());
    }

    @Test
    void attackedEveryMemberJoinsAgainstTheTargetEvenAfraid() {
        Diplomacy.st.strengths.put(V, 300.0);
        for (String f : List.of(P, I, B)) Diplomacy.st.danger.put(Diplomacy.dk(V, f), 60.0);
        Diplomacy.coalitions(ZERO);
        Diplomacy.sign(P, I, "defensive", "");
        List<String> out = Diplomacy.attack(V, P, "");
        String s = String.join(" ", out);
        assertTrue(s.contains(Diplomacy.name(I) + " joins the coalition") && s.contains(Diplomacy.name(B) + " joins the coalition"), s);
        assertTrue(Diplomacy.has(P, I, "defensive"), "a member afraid of the target still answers: the pact stands");
    }

    @Test
    void agentsPlacedAndRadiosCarryTheNewsBeyondTwoDaysMarch() throws Exception {
        WorldMap old = Travel.map;
        try {
            String j = new String(WorldMapTest.class.getResourceAsStream("/worldmap-test.json").readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)
                    .replaceFirst("\\[0\\.449, ?0\\.455\\]", "[5, 5]");
            Travel.map = WorldMap.read(new java.io.StringReader(j));
            Diplomacy.st.seats.put(V, "Westtown");
            Diplomacy.st.seats.put(B, "Westtown");
            Diplomacy.st.seats.put(P, "Deep Wood");
            Diplomacy.st.seats.put(I, "Roadside");
            assertTrue(Diplomacy.km(I, V) > 40 && Diplomacy.km(I, P) > 40, Diplomacy.km(I, V) + " " + Diplomacy.km(I, P));
            assertTrue(Diplomacy.hearers(V, P).contains(B));
            assertFalse(Diplomacy.hearers(V, P).contains(I), "too far, no agents, no radio");
            Diplomacy.st.radios.add(B);
            Diplomacy.st.radios.add(I);
            assertTrue(Diplomacy.hearers(V, P).contains(I), "B heard it and told it by radio");
            Diplomacy.st.radios.clear();
            Society.Scheme s = new Society.Scheme();
            s.side = I; s.against = P; s.placed = true; s.agents = 2;
            plugin.roster.pop.schemes.add(s);
            assertTrue(Diplomacy.hearers(V, P).contains(I), "its agents placed in P");
        } finally { Travel.map = old; plugin.roster.pop.schemes.clear(); }
    }

    @Test
    void aSubjectOfOursPaysItsShareWeeklyByItsBand() {
        Diplomacy.st.heads.put(V, 200.0);
        Diplomacy.st.strengths.put(V, 10.0);
        us[0] = 1000;
        Reputation.values.put(V, 40);
        Diplomacy.makeSubject(V, US, "tributary", 0);
        double l = Diplomacy.loyalty(Diplomacy.subject(V));
        assertTrue(l >= 20, "pays and fights: " + l);
        assertEquals((int) Math.round(200 * 21 * 0.15), (int) Diplomacy.payments().get(V));
        List<String> out = plugin.subjectsWeek();
        assertTrue(String.join(" ", out).contains("paid " + Math.round(200 * 21 * 0.15)), out.toString());
        Reputation.values.put(V, 0);
        assertEquals((int) Math.round(200 * 21 * 0.15 * 0.5), (int) Diplomacy.payments().get(V), "pays half");
    }

    private Diplomacy.FactionSystem system(String gov, double fighters, double dependants, double farmers) {
        Diplomacy.FactionSystem s = new Diplomacy.FactionSystem();
        s.government = gov;
        s.jobs.put("dependants", dependants); s.jobs.put("fighters", fighters); s.jobs.put("farmers", farmers);
        return s;
    }

    @Test
    void aWorldFactionsGroupsHaveTheirShareOfItsHeadsAndTheLevelOfTheirWork() {
        Diplomacy.st.strengths.remove(V);
        Diplomacy.st.heads.put(V, 200.0);
        Diplomacy.st.systems.put(V, system("assembly", 5, 25, 70));
        List<Diplomacy.WorldGroup> g = Diplomacy.groups(V);
        assertEquals(3, g.size());
        double lvl = Rules.levelExact(1.5 * 2250);
        assertEquals(10, g.stream().filter(x -> x.job().equals("fighters")).findFirst().orElseThrow().heads(), 1e-9);
        assertEquals(lvl, Diplomacy.level(V), 1e-9, "the fighters' level: 1.5 years of 2250 hours, 1 XP an hour");
        assertEquals(1, g.stream().filter(x -> x.job().equals("dependants")).findFirst().orElseThrow().level(), 1e-9);
        double s = 10 * Math.sqrt(lvl) * 2 + 140 * Math.sqrt(lvl) + 50;
        assertEquals(s, Diplomacy.strength(V), 1e-6, "the clout: heads × √level, × 2 armed");
        day[0] = 365;
        assertTrue(Diplomacy.level(V) > lvl, "a year more of work");
    }

    @Test
    void itsHeadsFollowItsFightersOnTheMapByTheirShare() {
        WorldMap old = Travel.map;
        try {
            Travel.map = WorldMapTest.fixture();
            Diplomacy.st.systems.put("raiders:pond", system("prince", 15, 25, 60));
            double f = Diplomacy.fighters("raiders:pond");
            assertTrue(f > 0);
            assertEquals(f * 100 / 15, Diplomacy.heads("raiders:pond"), 1e-6);
            assertEquals(f, Diplomacy.groups("raiders:pond").stream().filter(x -> x.armed()).mapToDouble(Diplomacy.WorldGroup::heads).sum(), 1e-6);
        } finally { Travel.map = old; }
    }

    @Test
    void theStartIsSeededOnceFromThePrivateFile() throws Exception {
        java.nio.file.Path dir = java.nio.file.Files.createTempDirectory("dip");
        java.nio.file.Files.writeString(dir.resolve(Diplomacy.START), "{\"reputations\": [[\"" + V + "\", \"" + P + "\", 25]], \"players\": {\"" + I + "\": -10},"
                + " \"treaties\": [[\"trade\", \"" + V + "\", \"" + B + "\"]], \"subjects\": [[\"" + T + "\", \"" + V + "\", \"vassal\", 0.2]],"
                + " \"radios\": [\"" + V + "\"], \"heads\": {\"" + V + "\": 207}, \"kin\": {\"" + V + "\": \"villages\"},"
                + " \"systems\": {\"" + V + "\": {\"government\": \"assembly\", \"offices\": [\"Guard Captain\"], \"laws\": {\"food\": \"equal\"}, \"jobs\": {\"farmers\": 45, \"fighters\": 5}}}}");
        Diplomacy.load(dir);
        assertEquals(25, Reputation.pair(V, P));
        assertEquals(-10, Reputation.raw(I));
        assertTrue(Diplomacy.has(V, B, "trade"));
        assertEquals(V, Diplomacy.subject(T).overlord);
        assertTrue(Diplomacy.radio(V));
        assertEquals(207, Diplomacy.heads(V), 1e-9);
        assertTrue(Diplomacy.st.seeded);
        assertEquals("assembly", Diplomacy.st.systems.get(V).government);
        assertEquals(45, Diplomacy.st.systems.get(V).jobs.get("farmers"), 1e-9);
        Diplomacy.relate(V, P, 5, "since", "GM");
        Diplomacy.st.seeded = false;
        Diplomacy.seed(dir.resolve(Diplomacy.START));
        assertEquals(30, Reputation.pair(V, P), "a reputation already there stays");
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
    void aGroupWithNowhereToGoLobbiesAndPlots() {
        Population pop = plugin.roster.pop;
        Population.Group g = pop.groupOrNew("Pickers");
        g.heads = 4;
        Diplomacy.st.heads.put(V, 30.0);   // room for 3
        Society.live(g.toward.computeIfAbsent(V, x -> new ArrayList<>()), "", "the villages' kin", 80);
        assertTrue(String.join(" ", plugin.defectionWeek(List.of(g), 0)).contains("no room"));
        List<String> b = plugin.defectionWeek(List.of(g), 7 * 24);
        assertTrue(String.join(" ", b).contains("no room"), b.toString());
        assertEquals(4, g.heads, "it stays");
        assertTrue(g.demand.contains("closer ties"));
        assertNotNull(Society.plotOf(pop, g));
        assertEquals("", Society.plotOf(pop, g).backer, "no backing from a faction that is not hostile");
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
        click("Propose it", "t", "tolls: none");
        assertTrue(Diplomacy.has(US, V, "trade"));
        assertEquals(0, Diplomacy.treaty(US, V, "trade").tolls, 1e-9, "the tolls chosen: none");
        Reputation.gmPage(gm);
        click("Diplomacy (the world's factions)");
        click(Diplomacy.name(P));
        click("A deed of its");
        click("Enter it", "o", Diplomacy.name(V), "k", "attacks", "why", "a raid");
        assertEquals(5, Diplomacy.danger(P, V), 1e-9);
        click("Its level, strength, heads");
        click("Keep it", "l", 3f, "s", "", "p", "", "k", "", "h", "120", "r", true);
        assertEquals(120, Diplomacy.heads(P), 1e-9);
        assertTrue(Diplomacy.radio(P));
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
