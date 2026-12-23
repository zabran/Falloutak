package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** TODO 118: the shelter's people, the first gathering, the coach they let lead and the ways into power ({@link ShelterPeople}; Lore `12-PROLOGUE` §3). */
class ShelterPeopleTest extends MockGame {
    static final String COACH = ShelterPeople.COACH, STAFF = "The centre's staff", FAMILIES = "The family corner", YOUNG = "The student crowd", FAITHFUL = "The parish choir";
    final List<PlayerMock> all = new ArrayList<>();
    Population pop;

    @BeforeEach
    void setUp() {
        clear();
        plugin.rnd.setSeed(7);
        pop = plugin.roster.pop;
    }

    @AfterEach
    void clear() {   // the data folder may outlive a test
        Production p = plugin.production;
        p.prologue = false;
        p.buildings.clear();
        p.spaces.clear();
        p.shelterStocked = false;
        p.save();
        plugin.base.pools.clear();
        Population q = plugin.roster.pop;
        q.groups.clear();
        q.people.clear();
        q.laws.clear();
        q.offices.clear();
        q.plots.clear();
        q.schemes.clear();
        q.leader = "";
        q.government = "appointed";
        q.worldHours = 0;
        plugin.roster.save();
        ShelterYear.st = new ShelterYear.State();
        ShelterYear.save();
        ShelterAi.reset();
        ShelterAi.save();
        ShelterPeople.reset();
        ShelterPeople.save();
        all.clear();
    }

    private static void skill(Character c, String s, double to) {
        for (int i = 0; i < 3; i++) c.points[Rules.skillIndex(s)] += to - c.skill(s);
        assertEquals(to, c.skill(s), 1e-9);
    }

    /** Day D with so many players, each a character (his Rhetorics 40) and his ten. */
    private void dayD(int players) { dayD(players, players); }

    private void dayD(int players, int expected) {
        assertTrue(Prologue.start(plugin, ShelterPeople.BEDS, expected).startsWith("The prologue starts"));
        for (int i = 1; i <= players; i++) {
            PlayerMock p = player(0.5, 0.5, false);
            Character c = plugin.character(p);
            c.name = "Hero" + i;
            c.created = true;
            c.group = "";
            for (String s : List.of("Rhetorics", "Economy")) skill(c, s, 40);
            assertEquals("", ShelterPeople.found(plugin, c, "Ten of " + i, "Human", List.of("Guns", "Crafting", "Survival")));
            all.add(p);
        }
    }

    private int everybody() { int n = 0; for (Population.Group g : pop.groups) n += pop.members(g.name); return n + all.size(); }

    private void days(int n) { for (int i = 0; i < n; i++) { double was = pop.worldHours; pop.worldHours += 24; plugin.societyDays(was); } }

    /** As the GM passes a day: the groups' work, the society, the rooms and the meals. */
    private void live(int n) {
        for (int i = 0; i < n; i++) {
            double was = pop.worldHours;
            plugin.roster.work(24);
            news.addAll(plugin.societyDays(was));
            Meals.npcFactors(plugin.production, pop, plugin.roster::statblock, x -> plugin.roster.statblock(x) == null ? 0 : plugin.roster.statblock(x).skill("Survival"), java.util.Set.of());
            plugin.production.mealFactor *= Society.rations(pop);
            plugin.production.advance(24, was, plugin.base, plugin.workforce(), pop.total(), 0);
        }
    }

    final List<String> news = new ArrayList<>();

    private Character hero(int i) { return plugin.character(all.get(i - 1)); }

    private Population.Group g(String n) { return pop.group(n); }

    private Map<String, Integer> tally() { return ShelterPeople.tally(plugin, ShelterPeople.candidates(plugin)); }

    private int medicine() { return plugin.base.count("Medicine", 3, 1); }

    private void open(int i) { Prologue.menu(plugin, all.get(i - 1)); click("Who leads"); }

    /** Day D, five players, nobody stands: on the fourth day the people let the coach lead. */
    private void coached() {
        dayD(5);
        days(4);
        assertEquals(COACH, pop.leader);
        assertTrue(ShelterPeople.st.ruled);
    }

    // ------------------------------------------------------------------ the people
    @Test
    void theCrowdIsAboutADozenAGroupInAsManyGroupsAsThereArePeopleFor() {
        assertEquals(List.of(), ShelterPeople.share(0));
        assertEquals(List.of(5), ShelterPeople.share(5));
        assertEquals(List.of(13, 13, 12, 12), ShelterPeople.share(50), "six players: the staff, the parents, the young, the faithful (06b §9)");
        assertEquals(6, ShelterPeople.share(134).size(), "no more groups than kinds");
        assertEquals(134, ShelterPeople.share(134).stream().mapToInt(Integer::intValue).sum());
    }

    @Test
    void thePlayersTensAndTheCrowdFillTheBeds() {
        dayD(6);
        assertEquals(116, everybody());
        assertEquals(List.of(STAFF, FAMILIES, YOUNG, FAITHFUL), ShelterPeople.st.crowd);
        assertEquals(10, pop.members("Ten of 1"));
        assertEquals("Ten of 1", hero(1).group);
        assertEquals("", pop.leader, "nobody leads yet");
        assertEquals("assembly", pop.government);
        assertEquals(5, g(FAMILIES).doing.get("children"), "4 of 10");
        assertEquals("faith", g(FAITHFUL).interest);
        assertEquals(2, g(FAMILIES).leaning("kids"));
        Character sb = plugin.roster.statblock(STAFF);
        assertNotNull(sb, "a name with a space and an apostrophe keeps its statblock");
        assertTrue(sb.skill("Engineering") > sb.skill("Pilot") && sb.unspentSkillPoints == 0);
        Character ten = plugin.roster.statblock("Ten of 1");
        assertEquals(List.of("Guns", "Crafting", "Survival"), new ArrayList<>(ten.tags));
        assertEquals(ten.skillRate(), ten.unspentSkillPoints, "the player spends them");
        // the coach: one of the staff, his own skills over theirs
        assertEquals(STAFF, pop.person(COACH).group);
        assertEquals(75, plugin.skillOf(COACH, "Rhetorics"), 1e-9);
        assertEquals(20, plugin.skillOf(COACH, "Leadership"), 1e-9);
        assertEquals(sb.skill("Engineering"), plugin.skillOf(COACH, "Engineering"), 1e-9);
    }

    @Test
    void fewerOrMorePlayersThanExpectedAndTheBedsAreStillFull() {
        dayD(3, 6);
        assertEquals(116 - 33, everybody(), "the other three's places wait until they gather");
        ShelterPeople.gather(plugin, 1);
        assertEquals(116, everybody());
        clear();
        dayD(7, 5);
        assertEquals(116, everybody(), "two more: the crowd is thinner");
    }

    @Test
    void aPlayersPeopleAreFoundedOnceWithThreeTrades() {
        dayD(1);
        Character c = hero(1);
        assertTrue(ShelterPeople.found(plugin, c, "Others", "Human", List.of("Guns", "Crafting", "Survival")).startsWith("! you have your people"));
        c.group = "";
        assertTrue(ShelterPeople.found(plugin, c, " ", "Human", List.of("Guns", "Crafting", "Survival")).startsWith("! they need a name"));
        assertTrue(ShelterPeople.found(plugin, c, STAFF, "Human", List.of("Guns", "Crafting", "Survival")).startsWith("! there is a group"));
        assertTrue(ShelterPeople.found(plugin, c, "Others", "Human", List.of("Guns", "Guns", "Survival")).startsWith("! three different"));
    }

    @Test
    void theGmsOwnGroupsStayHisAndTheOldStartHasNobody() {
        assertTrue(Prologue.start(plugin).startsWith("The prologue starts"));
        assertTrue(pop.groups.isEmpty());
        pop.groupOrNew("Mine").heads = 30;
        days(10);
        assertEquals("", pop.leader, "no gathering when the groups are the GM's own");
    }

    // ------------------------------------------------------------------ the first gathering
    @Test
    void aGroupFollowsTheOneWhoTalksBest() {
        dayD(5);
        assertEquals(Map.of(COACH, 116), tally(), "nobody else stands: everybody listens to him");
        ShelterPeople.st.standing.add("Hero1");
        assertEquals(61, tally().get(COACH), "the crowd");
        assertEquals(55, tally().get("Hero1"), "five players and their fifty stand together");
        skill(hero(1), "Rhetorics", 75);
        assertEquals(61, tally().get(COACH), "a tie: he had the microphone first");
        skill(hero(1), "Rhetorics", 76);
        assertEquals(116, tally().get("Hero1"));
        skill(hero(1), "Rhetorics", 60);
        Society.add(g(FAMILIES).players, "a", "", 16, 10, pop.worldHours);
        assertEquals(55 + pop.members(FAMILIES), tally().get("Hero1"), "won over by a talk and a promise");
    }

    @Test
    void sixWhoAgreeHaveMoreThanHalfAndTwoWhoDoNotLoseToTheCoach() {
        dayD(6);
        ShelterPeople.st.standing.add("Hero1");
        assertEquals("Hero1", ShelterPeople.majority(tally()), "66 of 116");
        ShelterPeople.st.standing.add("Hero2");
        ShelterPeople.st.voice.put("Ten of 3", "Hero2");
        assertEquals("", ShelterPeople.majority(tally()));
        for (int i = 4; i <= 6; i++) ShelterPeople.st.voice.put("Ten of " + i, COACH);   // they trust neither
        List<String> r = ShelterPeople.gather(plugin, 1);
        assertTrue(r.get(0).contains("THE GATHERING") && r.get(0).contains(COACH + " 83"), r.toString());
        assertEquals(COACH, pop.leader);
    }

    @Test
    void withoutAMajorityTheTwoStrongestGoAgain() {
        dayD(6);
        ShelterPeople.st.standing.addAll(List.of("Hero1", "Hero2"));
        for (int i = 3; i <= 6; i++) ShelterPeople.st.voice.put("Ten of " + i, i < 5 ? "Hero1" : "Hero2");   // 33, 33 and the crowd's 50
        List<String> r = ShelterPeople.gather(plugin, 1);
        assertTrue(r.get(1).contains("again between the two strongest"), r.toString());
        assertEquals("Hero1", pop.leader, "Hero2's people come over: 66 against 50");
        assertFalse(ShelterPeople.st.ruled);
        assertEquals(1, g("Ten of 1").loyaltyLines.stream().filter(l -> l.reason.equals("our choice")).count());
        assertEquals(1, g(STAFF).loyaltyLines.stream().filter(l -> l.reason.equals("not our choice")).count());
        assertTrue(ShelterPeople.gather(plugin, 40).get(0).startsWith("! Hero1 leads"));
        days(40);
        assertEquals("Hero1", pop.leader);
        assertNull(g(STAFF).doing.get(ShelterPeople.PROGRAMME));
    }

    // ------------------------------------------------------------------ the coach leads
    @Test
    void theCoachWastesHisFollowersHandsAndThePlayersOwnStayTheirs() {
        dayD(5);
        Production.Building shop = plugin.production.buildings.stream().filter(b -> b.name.equals("Maintenance workshop")).findFirst().orElseThrow();
        int heads = g(YOUNG).heads;
        for (int k = 1; k <= heads; k++) shop.crew.add(Population.headId(g(YOUNG).name, k));
        shop.crew.add(Population.headId("Ten of 1", 1));
        days(4);
        assertEquals(COACH, pop.leader);
        int wasted = (int) Math.round(heads * 0.8);
        assertEquals(wasted, g(YOUNG).doing.get(ShelterPeople.PROGRAMME), "his Leadership 20: a fifth of the hands works");
        assertEquals(heads - wasted + 1, shop.crew.size());
        assertTrue(shop.crew.contains(Population.headId("Ten of 1", 1)));
        assertEquals(5, g(FAMILIES).doing.get("children"), "the children are not in it");
        assertEquals((int) Math.round((g(FAMILIES).heads - 5) * 0.8), g(FAMILIES).doing.get(ShelterPeople.PROGRAMME));
        assertEquals(0, Population.workXp(ShelterPeople.PROGRAMME), "nobody learns a thing");
        assertNull(g("Ten of 1").doing.get(ShelterPeople.PROGRAMME));
        assertTrue(Society.loyalty(g("Ten of 1"), pop.worldHours) >= 20, "they follow their own: all their work reaches the store");
        assertEquals("leaders first", Society.law(pop, "food"));
        // two weeks later he cuts the rations, though the food lasts for years
        assertEquals("full", Society.law(pop, "rations"));
        days(14);
        assertEquals("reduced", Society.law(pop, "rations"));
        assertTrue(ShelterYear.days(plugin.shelterWorld()) > 5 * 365);
    }

    @Test
    void whoIsWonOverIsFreeOfTheProgrammeAtOnce() {
        coached();
        assertTrue(g(FAITHFUL).doing.containsKey(ShelterPeople.PROGRAMME));
        ShelterPeople.st.standing.add("Hero1");
        Society.add(g(FAITHFUL).players, "x", "", 150, 60, pop.worldHours);
        ShelterPeople.programme(plugin);
        assertFalse(g(FAITHFUL).doing.containsKey(ShelterPeople.PROGRAMME));
        assertTrue(g(STAFF).doing.containsKey(ShelterPeople.PROGRAMME));
        assertTrue(ShelterPeople.withUs(plugin, g(FAITHFUL)) && !ShelterPeople.withUs(plugin, g(STAFF)));
        // the terminals: the players' own and those won over may be asked for help, his followers may not
        List<String> asked = ShelterAi.hands(plugin, all.get(0), "Biology").stream().map(ShelterAi.Hand::group).toList();
        assertTrue(asked.contains(FAITHFUL), asked.toString());
        assertFalse(ShelterAi.hands(plugin, all.get(0), "Engineering").stream().anyMatch(h -> h.group().equals(STAFF)));
    }

    @Test
    void hisCreditFadesInTwoMonthsWithoutABlow() {
        coached();
        double was = Society.loyalty(g(FAITHFUL), pop.worldHours);
        for (int w = 0; w < 10; w++) {
            days(7);
            double is = Society.loyalty(g(FAITHFUL), pop.worldHours);
            assertTrue(was - is < Society.JUMP, "week " + w + ": " + was + " to " + is);
            was = is;
        }
        assertEquals(0, g(FAITHFUL).loyaltyLines.stream().filter(l -> l.key.startsWith("coach")).count());
    }

    @Test
    void heNeverPutsAsideMoreThanAQuarterAndItIsFoundWhenHeFalls() {
        coached();
        int had = medicine();
        assertEquals(6380, had);
        days(7);
        assertEquals(had - 319, medicine(), "5 % a week");
        days(60);
        assertEquals(had - 1595, medicine(), "a quarter in all");
        List<String> r = ShelterPeople.power(plugin, "Hero2", "a test");
        assertEquals(had, medicine());
        assertTrue(r.toString().contains("they find 1595 Medicine"), r.toString());
        assertEquals("equal", Society.law(pop, "food"));
        assertEquals("full", Society.law(pop, "rations"));
        for (Population.Group x : pop.groups) assertFalse(x.doing.containsKey(ShelterPeople.PROGRAMME), x.name);
        assertTrue(g("Ten of 1").loyaltyLines.stream().noneMatch(l -> l.key.equals("own")));
    }

    @Test
    void anEventNobodyMeetsIsHisAndOneAPlayerMeetsIsTheirs() {
        coached();
        double loyal = Society.sum(g(STAFF).loyaltyLines, pop.worldHours);
        ShelterPeople.unmet(plugin, "Rats in the food store");
        ShelterPeople.unmet(plugin, "Lice");
        assertEquals(loyal - 5, Society.sum(g(STAFF).loyaltyLines, pop.worldHours), 1e-9, "one line, the last");
        ShelterPeople.deed(plugin, "Hero1", "A pipe bursts");
        ShelterPeople.deed(plugin, "Hero2", "Lice");
        assertEquals(10, Society.sum(g(STAFF).players, pop.worldHours), 1e-9);
        assertTrue(g("Ten of 1").players.isEmpty(), "his own need no proof");
        days(91);
        assertTrue(g(STAFF).players.isEmpty(), "forgotten in three months");
    }

    // ------------------------------------------------------------------ into power in any way needed
    @Test
    void anotherGatheringNeedsAThirdOfThePeopleAndAMonth() {
        coached();
        long d = Prologue.day(plugin);
        assertTrue(ShelterPeople.notNow(plugin, d).startsWith("nobody stands"));
        ShelterPeople.st.standing.add("Hero1");
        assertTrue(ShelterPeople.notNow(plugin, d).startsWith("they gathered"));
        assertEquals("", ShelterPeople.notNow(plugin, ShelterPeople.st.metAt + 30));
        for (int i = 3; i <= 5; i++) ShelterPeople.st.voice.put("Ten of " + i, COACH);
        assertTrue(ShelterPeople.notNow(plugin, ShelterPeople.st.metAt + 30).startsWith("a third"), "22 of 116");
        ShelterPeople.st.voice.clear();
        days(30);
        List<String> r = ShelterPeople.gather(plugin, Prologue.day(plugin));
        assertTrue(r.toString().contains(COACH + " stays"), r.toString());
        for (String n : List.of(STAFF, FAMILIES)) Society.add(g(n).players, "x", "", 90, 60, pop.worldHours);
        days(30);
        r = ShelterPeople.gather(plugin, Prologue.day(plugin));
        assertEquals("Hero1", pop.leader, r.toString());
    }

    @Test
    void theRecordTurnsThePeopleAgainstHim() {
        coached();
        days(7);
        assertFalse(ShelterPeople.record(), "nobody can read it");
        assertTrue(ShelterAi.stock(plugin).stream().noneMatch(x -> x.startsWith("The record")));
        ShelterAi.st.in.add(ShelterAi.AUDITOR);
        assertTrue(ShelterPeople.record());
        assertTrue(ShelterAi.stock(plugin).stream().anyMatch(x -> x.startsWith("The record: 319 Medicine")));
        double was = Society.sum(g(STAFF).loyaltyLines, pop.worldHours);
        assertTrue(ShelterPeople.show(plugin).get(0).contains("319 Medicine"));
        assertEquals(was - 30, Society.sum(g(STAFF).loyaltyLines, pop.worldHours), 1e-9);
        assertFalse(ShelterPeople.record(), "once");
    }

    @Test
    void aDealIsHarderTheMoreFollowHim() {
        coached();
        assertEquals(150, ShelterPeople.deal(plugin), 1e-9, "everybody does");
        ShelterPeople.st.standing.add("Hero1");
        assertEquals(50 + 100 * 61 / 116.0, ShelterPeople.deal(plugin), 1e-9);
        skill(hero(1), "Economy", 160);
        open(1);
        click("A deal: he stays the Speaker, you lead");
        assertEquals("Hero1", pop.leader);
        assertEquals(COACH, pop.offices.get("Speaker"), "he is good at it");
    }

    @Test
    void aCoupIsABattleAndItsWinnerIsThePlayersCandidate() {
        coached();
        ShelterPeople.st.standing.add("Hero3");
        Society.join(pop, g(FAMILIES), "demand");   // a plot of its own already
        Society.add(g(FAMILIES).players, "x", "", 150, 60, pop.worldHours);
        List<String> r = ShelterPeople.rise(plugin);
        assertTrue(r.get(0).contains("it is a BATTLE"), r.toString());
        assertEquals(1, pop.plots.size());
        Society.Plot p = pop.plots.get(0);
        assertEquals("leader", p.goal);
        assertEquals(6, p.groups.size(), "the five tens and the parents");
        plugin.coup(p, true);
        assertEquals("Hero3", pop.leader);
        assertTrue(ShelterPeople.st.ruled, "until somebody looks or the day ends");
        assertTrue(ShelterPeople.sync(plugin).get(0).contains(COACH + " leads no more: Hero3 does"));
        assertFalse(ShelterPeople.st.ruled);
        assertTrue(ShelterPeople.sync(plugin).isEmpty());
    }

    @Test
    void aMurderOrTheGmsWordEndsHimTooAndWithNobodyTheyGatherAgain() {
        coached();
        pop.people.removeIf(x -> x.name.equals(COACH));
        pop.leader = "";
        days(1);
        assertFalse(ShelterPeople.st.ruled);
        assertEquals(Map.of(), tally(), "nobody to follow");
        assertTrue(ShelterPeople.notNow(plugin, Prologue.day(plugin)).startsWith("nobody stands"));
        ShelterPeople.st.standing.add("Hero4");
        ShelterPeople.gather(plugin, Prologue.day(plugin));
        assertEquals("Hero4", pop.leader);
    }

    @Test
    void theOpenDoorEndsHisTime() {
        coached();
        assertTrue(Prologue.stop(plugin).startsWith("The prologue ends"));
        assertEquals("", pop.leader);
        assertNull(g(STAFF).doing.get(ShelterPeople.PROGRAMME));
        assertEquals("equal", Society.law(pop, "food"));
        assertEquals(0, ShelterPeople.st.beds);
        assertEquals(12, pop.members(FAITHFUL), "the people stay");
    }

    @Test
    void theStateIsKeptOverARestart() {
        coached();
        days(8);
        ShelterPeople.st.standing.add("Hero1");
        ShelterPeople.save();
        ShelterPeople.State was = ShelterPeople.st;
        ShelterPeople.load(plugin.getDataFolder().toPath());
        assertNotSame(was, ShelterPeople.st);
        assertTrue(ShelterPeople.st.ruled);
        assertEquals(was.aside, ShelterPeople.st.aside);
        assertEquals(was.founders, ShelterPeople.st.founders);
        assertEquals(List.of("Hero1"), ShelterPeople.st.standing);
        Population q = Store.GSON.fromJson(Store.GSON.toJson(pop), Population.class);
        assertEquals(75, q.person(COACH).skills.get("Rhetorics"));
    }

    // ------------------------------------------------------------------ as a player clicks it
    @Test
    void fromTheirTenPeopleToPowerByClicks() {
        PlayerMock gm = player();
        Prologue.gmMenu(plugin, gm);
        click("Start the prologue (day D)");
        click("Start", "n", 80f, "p", 2f);
        assertEquals(80, ShelterPeople.st.beds);
        for (int i = 1; i <= 2; i++) {
            PlayerMock p = player(0.5, 0.5, false);
            Character c = plugin.character(p);
            c.name = "Hero" + i;
            c.created = true;
            c.group = "";
            skill(c, "Rhetorics", 50);
            all.add(p);
            Prologue.menu(plugin, p);
            assertTrue(page().text().contains("Nobody leads the shelter"), page().text());
            click("Your people");
            click("Human");
            click("They are with you", "n", "Ten of " + i, "a", "Guns", "b", "Economy", "c", "Survival");
            assertEquals("Ten of " + i, c.group);
        }
        assertEquals(80, everybody());
        open(1);
        assertTrue(page().text().contains(COACH + ", a motivational coach"), page().text());
        click("Stand for leader");
        click("Talk with " + FAMILIES);   // Rhetorics 50 against 50: heard for sure
        assertTrue(page().text().contains("with you: Hero1 listened to them +10"), page().text());
        assertTrue(ShelterPeople.talk(plugin, all.get(0).getUniqueId().toString(), "Hero1", 50, g(YOUNG), 1).startsWith("! one long talk a week"));
        click("Promise " + FAMILIES + " the children fed first");
        assertNull(page().button("Promise " + FAMILIES + " the children fed first"), "one promise a group");
        assertTrue(page().text().contains(FAMILIES + ", " + pop.members(FAMILIES) + ": parents with their children, from the play corner; back " + COACH + " (" + COACH + " 75, Hero1 70)"), page().text());
        click("Call the gathering");
        assertTrue(page().text().contains(COACH + " leads: he talks well"), page().text());
        // the second player's people may be told to back somebody else
        open(2);
        click("Your people back: Hero1");
        click(COACH);
        assertEquals(COACH, ShelterPeople.st.voice.get("Ten of 2"));
        click("Your people back: " + COACH);
        click("Hero1");
        // the store's record, then the vote a month later
        days(35);
        ShelterAi.st.in.add(ShelterAi.AUDITOR);
        for (String n : ShelterPeople.st.crowd) Society.add(g(n).players, "x", "a month of work together", 40, 60, pop.worldHours);
        open(1);
        click("Show everybody the store's record");
        click("Call another gathering");
        assertEquals("Hero1", pop.leader, page().text());
        assertTrue(page().text().contains("Hero1 leads the shelter."), page().text());
        assertTrue(g(FAMILIES).loyaltyLines.stream().anyMatch(l -> l.reason.equals("a promise made")), "now it is his to keep");
        assertNull(page().button("Stand for leader"));
        assertTrue(hero(1).xp >= ShelterPeople.XP && hero(2).xp >= ShelterPeople.XP);
    }

    @Test
    void theGmsPageSetsThePeopleRenamesTheCoachAndGivesThePowerAway() {
        dayD(4);
        PlayerMock gm = player();
        Prologue.gmMenu(plugin, gm);
        click("The people: 116");
        click("Set", "n", 90f, "p", 4f);
        assertEquals(90, everybody());
        click("The coach's name: " + COACH);
        click("Rename", "n", "Karel Rychlý");
        assertNotNull(pop.person("Karel Rychlý"));
        click("The gathering now");
        assertEquals("Karel Rychlý", pop.leader);
        click("The players take power their own way");
        click("Hero4");
        assertEquals("Hero4", pop.leader);
        assertFalse(ShelterPeople.st.ruled);
    }

    @Test
    void aYearUnderTheCoachKillsNobodyAndNobodyIsForcedToActButHisPeopleTireOfHim() {
        dayD(5);
        live(60);   // with the rooms, the meals and the rations
        days(305);
        assertEquals(COACH, pop.leader, "nobody stood against him");
        assertTrue(everybody() >= 110, "alive: " + everybody());
        assertTrue(Society.loyalty(g(FAMILIES), pop.worldHours) < 10 && Society.loyalty(g(STAFF), pop.worldHours) < 20);
        for (Population.Group x : pop.groups) assertTrue(x.mood > 20, x.name + " " + x.mood);
        assertTrue(news.stream().anyMatch(x -> x.contains("went unanswered")), "their demands go unheard");
    }
}
