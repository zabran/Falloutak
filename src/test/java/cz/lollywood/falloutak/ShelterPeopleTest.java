package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 118, redone by the 194th (*"there is no crowd ... players cannot manage them until they get leadership"*): the shelter's groups, their
 * first troubles, the first gathering, the coach they let lead, the ways into power and the pages that open one by one ({@link ShelterPeople};
 * Lore `12-PROLOGUE` §3).
 */
class ShelterPeopleTest extends MockGame {
    static final String COACH = ShelterPeople.COACH;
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

    /** Day D with so many players, each a character (Rhetorics and Economy 40) who has created his group of ten, "G1", "G2"... */
    private void dayD(int players) {
        assertTrue(Prologue.start(plugin, true).startsWith("The prologue starts"));
        for (int i = 1; i <= players; i++) join(i);
    }

    private void join(int i) {
        PlayerMock p = player(0.5, 0.5, false);
        Character c = plugin.character(p);
        c.name = "Hero" + i;
        c.created = true;
        c.group = "";
        for (String s : List.of("Rhetorics", "Economy")) skill(c, s, 40);
        assertEquals("", ShelterPeople.found(plugin, c, "G" + i, "Human", TRADES, families && i == 4 ? 3 : 0, i == 5 ? 4 : 0));
        all.add(p);
    }

    boolean families;
    static final List<String> TRADES = List.of("Guns", "Crafting", "Survival");

    private int everybody() { int n = 0; for (Population.Group g : pop.groups) n += pop.members(g.name); return n; }

    /** A line with the players for these groups. */
    private void give(double v, int... groups) { for (int i : groups) Society.add(g("G" + i).players, "", "a test", v, 60, pop.worldHours); }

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
    void theOnlyPeopleAreThePlayersGroupsAndTheCoach() {
        dayD(6);
        assertEquals(60, everybody(), "ten a player, no crowd (the 194th)");
        assertEquals(6, pop.groups.size());
        assertEquals(61, pop.total(), "and the coach, in no group");
        assertEquals("", pop.person(COACH).group);
        assertTrue(pop.person(COACH).hp > 0);
        assertEquals("", pop.leader, "nobody leads yet");
        assertEquals("assembly", pop.government);
        assertEquals("G1", hero(1).group, "his character is one of them");
        assertEquals("safety", plugin.interests(g("G1")), "nobody picks what they want: their first trade is Guns (the 197th)");
        assertEquals("faith,safety", plugin.interests(g("G5")), "four of its ten believe");
        assertEquals(2, g("G5").leaning("faith"));
        Character ten = plugin.roster.statblock("G1");
        assertEquals(TRADES, new ArrayList<>(ten.tags));
        assertEquals(ten.skillRate(), ten.unspentSkillPoints);
        assertEquals(75, plugin.skillOf(COACH, "Rhetorics"), 1e-9, "RULED by the 196th");
        assertEquals(20, plugin.skillOf(COACH, "Leadership"), 1e-9);
        assertEquals(0, plugin.skillOf(COACH, "Engineering"), 1e-9);
    }

    @Test
    void aGroupIsCreatedOnceWithThreeTrades() {
        dayD(1);
        Character c = hero(1);
        assertTrue(ShelterPeople.found(plugin, c, "Others", "Human", TRADES, 0, 0).startsWith("! you have your group"));
        c.group = "";
        assertTrue(ShelterPeople.found(plugin, c, " ", "Human", TRADES, 0, 0).startsWith("! they need a name"));
        assertTrue(ShelterPeople.found(plugin, c, "G1", "Human", TRADES, 0, 0).startsWith("! there is a group"));
        assertTrue(ShelterPeople.found(plugin, c, "Others", "Human", List.of("Guns", "Guns", "Survival"), 0, 0).startsWith("! three different"));
        assertEquals("", ShelterPeople.found(plugin, c, "The shopkeepers' guild", "Human", TRADES, 0, 0));
        assertNotNull(plugin.roster.statblock("The shopkeepers' guild"), "a name with a space and an apostrophe keeps its statblock");
    }

    @Test
    void theGmsOwnWayHasNoCoachAndEveryPageOpen() {
        assertTrue(Prologue.start(plugin).startsWith("The prologue starts"));
        assertTrue(pop.people.isEmpty());
        pop.groupOrNew("Mine").heads = 30;
        PlayerMock p = player(0.5, 0.5, false);
        assertTrue(ShelterPeople.obeyed(plugin, p));
        for (String w : List.of("groups", "outside")) assertTrue(ShelterPeople.open(plugin, p, w), w);
        days(10);
        assertEquals("", pop.leader, "no gathering when the groups are the GM's own");
    }

    // ------------------------------------------------------------------ the first issues
    @Test
    void eachGroupHasAnotherTroubleAndOnePlayerSolvesOneADay() {
        dayD(6);
        assertEquals(6, ShelterPeople.st.trouble.values().stream().distinct().count(), "six different ones");
        assertEquals(ShelterPeople.TROUBLES.size(), ShelterPeople.TROUBLES.stream().map(ShelterPeople.Trouble::skill).distinct().count(), "each another trade");
        for (ShelterPeople.Trouble t : ShelterPeople.TROUBLES) assertTrue(Rules.skillIndex(t.skill()) >= 0, t.skill());
        ShelterPeople.Trouble t = ShelterPeople.trouble(plugin, g("G2"));
        assertTrue(ShelterPeople.solve(plugin, "c", "Hero3", 0, g("G2"), 1).startsWith("! a day's work, and it is no better (" + t.skill() + " 0 of 40"), "under the need a roll");
        assertTrue(ShelterPeople.solve(plugin, "c", "Hero3", 90, g("G2"), 1).startsWith("! enough for today"), "the day is spent");
        assertEquals("", ShelterPeople.solve(plugin, "a", "Hero1", 40, g("G2"), 1), "sure at the need");
        assertEquals(40, Society.sum(g("G2").players, pop.worldHours), 1e-9);
        assertNull(ShelterPeople.trouble(plugin, g("G2")));
        assertTrue(ShelterPeople.solve(plugin, "b", "Hero2", 90, g("G2"), 1).startsWith("! nothing troubles them"));
        assertTrue(ShelterPeople.solve(plugin, "a", "Hero1", 90, g("G3"), 1).startsWith("! enough for today"));
        assertEquals("", ShelterPeople.solve(plugin, "a", "Hero1", 90, g("G3"), 2));
        days(4);
        assertEquals(COACH, pop.leader);
        assertNotNull(ShelterPeople.trouble(plugin, g("G4")), "he solves nothing: it waits for whoever will");
        pop.groupOrNew("Later").heads = 10;
        assertNull(ShelterPeople.trouble(plugin, g("Later")), "who came after day D has none");
    }

    // ------------------------------------------------------------------ the first gathering
    /** A human at level 1 as the forms make him: Charisma, Intelligence, the traits, Rhetorics tagged, so many of his points in it (−1: all). */
    private static double newTalker(int charisma, int intelligence, int points, String... traits) {
        Character c = Character.blank("New", "Human");
        java.util.Arrays.fill(c.base, 5);
        c.base[Rules.C] = charisma;
        c.base[Rules.I] = intelligence;
        for (String t : traits) { Data.Trait x = Data.find(Data.TRAITS, t); c.traits.add(new Character.Feat(x.name(), "trait", "")); }
        Forms.applyTraits(c);
        c.tags.add("Rhetorics");
        int i = Rules.skillIndex("Rhetorics"), left = points < 0 ? c.skillRate() : points;
        for (int price; left >= (price = Rules.pricePerPercent(c.skills(true)[i])); left -= price) c.points[i] += 2;   // Forms.spend's: a tagged skill 2 % a step
        return c.skill("Rhetorics");
    }

    /** The 195th: *"what crazy stats would the character have to posses to start with skill 125 at lavel 1?"* */
    @Test
    void whatANewCharacterCanHaveInRhetorics() {
        assertEquals(35, newTalker(5, 5, 5), 1e-9, "average Charisma, a third of the points");
        assertEquals(50, newTalker(8, 5, 5), 1e-9, "Charisma 8, a third of the points");
        assertEquals(55, newTalker(5, 5, -1), 1e-9, "average, every point in it");
        assertEquals(70, newTalker(8, 5, -1), 1e-9, "Charisma 8, every point");
        assertEquals(100, newTalker(10, 10, -1), 1e-9, "Charisma and Intelligence 10, every point, nothing else");
        double most = newTalker(10, 10, -1, "Good Natured", "Slick Dealer");
        assertTrue(most > 115 && most <= 125, "and both talker's traits: " + most);
        assertTrue(ShelterPeople.HIS.get("Rhetorics") >= newTalker(8, 5, -1), "only who gave everything to it outtalks the coach");
    }

    /** The 194th: *"If they do not do anything significant, Viktor should win easily against them in the first vote"*. */
    @Test
    void theCoachWinsEasilyUnlessThePlayersDoSomethingSignificant() {
        dayD(6);
        assertEquals(Map.of(COACH, 60), tally());
        ShelterPeople.st.standing.addAll(List.of("Hero1", "Hero2"));
        skill(hero(1), "Rhetorics", 55);   // more than an ordinary level-1 character has (below)
        assertEquals(60, tally().get(COACH), "talking alone wins nobody");
        // everybody talks once and he promises everything: still nobody
        for (int i = 1; i <= 6; i++) Society.add(g("G" + i).players, "promise", "", ShelterPeople.WON, 60, pop.worldHours);
        give(ShelterPeople.WON, 1, 2, 3, 4, 5, 6);
        assertEquals(60, tally().get(COACH), "55 + 20: a tie is the coach's");
        // an ordinary talker (40) needs the troubles of four groups of six solved
        skill(hero(1), "Rhetorics", 40);
        give(ShelterPeople.HELPED, 1, 2, 3);
        assertEquals("", ShelterPeople.majority(tally()), "half of them");
        give(ShelterPeople.HELPED, 4);
        assertEquals(40, tally().get("Hero1"), "helped, talked with and promised: 100 against 75");
        assertEquals("Hero1", ShelterPeople.majority(tally()));
        List<String> r = ShelterPeople.gather(plugin, 3);
        assertTrue(r.get(0).contains("THE GATHERING") && r.get(0).contains(COACH + " 20") && r.get(0).contains("Hero1 40"), r.toString());
        assertEquals("Hero1", pop.leader);
        assertFalse(ShelterPeople.st.ruled);
        assertTrue(g("G1").loyaltyLines.stream().anyMatch(l -> l.reason.equals("our choice")));
        assertTrue(g("G6").loyaltyLines.stream().anyMatch(l -> l.reason.equals("not our choice")));
        assertEquals(13, g("G1").loyaltyLines.stream().filter(l -> l.key.equals("goodwill")).mapToDouble(l -> l.value).sum(), 1e-9, "a quarter of what they did for them: 50 / 4");
        assertTrue(ShelterPeople.gather(plugin, 40).get(0).startsWith("! Hero1 leads"));
        days(40);
        assertEquals("Hero1", pop.leader);
    }

    @Test
    void withoutAMajorityTheTwoStrongestGoAgainAndATieIsTheCoachs() {
        dayD(6);
        ShelterPeople.st.standing.add("Hero1");
        give(120, 1, 2, 3);   // 30 against 30
        assertEquals("", ShelterPeople.majority(tally()));
        List<String> r = ShelterPeople.gather(plugin, 1);
        assertTrue(r.get(1).contains("again between the two strongest"), r.toString());
        assertEquals(COACH, pop.leader);
    }

    // ------------------------------------------------------------------ the pages open one by one
    @Test
    void nobodyTakesThePlayersOrdersBeforeOneOfThemLeads() {
        dayD(5);
        PlayerMock p = all.get(0);
        Production.Building shop = plugin.production.buildings.stream().filter(b -> b.name.equals("Maintenance workshop")).findFirst().orElseThrow();
        assertFalse(ShelterPeople.obeyed(plugin, p));
        assertFalse(ShelterPeople.open(plugin, p, "groups"));
        assertTrue(ShelterPeople.hands(plugin, p).all().isEmpty(), "nobody to pick");
        assertEquals(List.of(), plugin.production.pick(shop, ShelterPeople.hands(plugin, p)));
        hero(1).working = true;
        assertEquals(1, plugin.production.pick(shop, ShelterPeople.hands(plugin, p)).size(), "their own hands");
        assertEquals(1, ShelterAi.hands(plugin, p, "Guns").size(), "nor does anybody at the terminals");
        for (Population.Group x : pop.groups) Society.add(x.loyaltyLines, "x", "", 80, 60, pop.worldHours);
        assertEquals(1, ShelterAi.hands(plugin, p, "Guns").size(), "however loyal to the faction");
        Menus.actions(p);
        assertNull(page().button("Groups"));
        assertNull(page().button("Travel (the world map)"));
        days(4);
        assertEquals(COACH, pop.leader);
        assertTrue(ShelterPeople.open(plugin, p, "groups") && !ShelterPeople.open(plugin, p, "outside"));
        Menus.actions(p);
        click("Groups");
        assertNull(page().button("Lessons"));
        Menus.group(p, "G1");
        assertTrue(page().text().contains(ShelterPeople.NOT_YET) && page().text().contains("loyalty"), page().text());
        assertNull(page().button("Guards: 0"));
        Menus.faction(p);
        assertTrue(page().text().contains(ShelterPeople.NOT_YET) && page().text().contains("Laws:"), page().text());
        for (String w : List.of("Start a scheme", "Speaker: nobody", "Order: food · leaders first", "Diplomacy")) assertNull(page().button(w), "The faction is only to read (the 195th): " + w);
        ShelterPeople.page(plugin, p);
        click("Start a scheme");   // a way to power: on Who leads
        click("sway");
        assertNotNull(page().button("G2"), "the door is shut: only our own to scheme against. " + page().text());
        Works.main(p);
        assertTrue(page().text().contains("The people take no orders from you yet"));
        assertNull(page().button("Gathering outside"));
        List<String> r = ShelterPeople.power(plugin, "Hero2", "a test");
        assertTrue(r.containsAll(ShelterPeople.LED), "everybody hears what is new: " + r);
        assertTrue(ShelterPeople.obeyed(plugin, p), "any player gives orders, not only the leader (RULED 11-20)");
        assertEquals(51, ShelterPeople.hands(plugin, p).all().size());
        Menus.group(p, "G1");
        assertNotNull(page().button("Guards: 0"));
        Menus.faction(p);
        assertNotNull(page().button("Start a scheme"));
        assertNull(page().button("Diplomacy"), "the door is shut");
        assertTrue(ShelterPeople.power(plugin, "Hero3", "a test").stream().noneMatch(ShelterPeople.LED::contains), "told once");
        PlayerMock gm = player();
        assertTrue(ShelterPeople.open(plugin, gm, "outside"), "the GM sees every page");
        Prologue.stop(plugin);
        assertTrue(ShelterPeople.open(plugin, p, "outside"));
    }

    @Test
    void theShelterPageSaysWhatComesNext() {
        dayD(0);
        PlayerMock p = player(0.5, 0.5, false);
        all.add(p);
        Character c = plugin.character(p);
        c.created = false;
        assertTrue(ShelterPeople.next(plugin, c, false).startsWith("make your character"));
        c.created = true;
        c.name = "Hero1";
        c.group = "";
        assertTrue(ShelterPeople.next(plugin, c, false).startsWith("grab your last-minute haul"));
        assertTrue(ShelterPeople.next(plugin, c, true).startsWith("create your group"));
        ShelterPeople.found(plugin, c, "G1", "Human", TRADES, 0, 0);
        assertTrue(ShelterPeople.next(plugin, c, true).startsWith("the groups choose a leader on day 4"));
        days(4);
        assertTrue(ShelterPeople.next(plugin, c, true).startsWith("win the groups over from " + COACH));
        pop.people.clear();
        pop.leader = "";
        ShelterPeople.sync(plugin);
        assertTrue(ShelterPeople.next(plugin, c, true).startsWith("nobody leads: call a gathering"));
        ShelterPeople.power(plugin, "Hero1", "a test");
        g("G1").demand = "better food";
        assertEquals("Hero1 answers what G1 demand: better food (Groups)", ShelterPeople.next(plugin, c, true));
        g("G1").demand = "";
        assertTrue(ShelterPeople.next(plugin, c, true).startsWith("put a crew into a room"));
        plugin.production.buildings.get(0).crew.add(Population.headId("G1", 1));
        assertEquals("Hero1 gives one of G1 an office (Groups, The faction): a powerful group without one turns on you from day " + (Prologue.day(plugin) + 30), ShelterPeople.next(plugin, c, true));
        for (int i = 2; i <= 8; i++) pop.groupOrNew("G" + i).heads = 10;
        assertTrue(ShelterPeople.next(plugin, c, true).startsWith("Hero1 fills the first office"), "eight groups, none powerful");
        pop.offices.put("Doctor", "Hero1");
        assertEquals("", ShelterPeople.next(plugin, c, true), "he knows his way");
    }

    /** With five players or fewer each group has a fifth of the clout: a powerful one, which minds an office it does not hold (06b §3-§4). */
    @Test
    void fewGroupsAskForOfficesOnlyAMonthAfterAPlayerLeads() {
        dayD(4);
        days(24);
        assertEquals(COACH, pop.leader);
        for (Population.Group x : pop.groups) assertTrue(x.loyaltyLines.stream().noneMatch(l -> l.key.equals("office")), "not of the coach");
        ShelterPeople.power(plugin, "Hero1", "a test");
        List<String> l = new ArrayList<>();
        for (int i = 0; i < 29; i++) { double was = pop.worldHours; pop.worldHours += 24; l.addAll(plugin.societyDays(was)); }
        assertTrue(l.stream().noneMatch(x -> x.contains("fell")), "his fall is no blow of theirs: " + l);
        assertTrue(pop.plots.isEmpty());
        assertTrue(g("G2").loyaltyLines.stream().noneMatch(x -> x.key.equals("office")));
        pop.offices.put("Doctor", "Hero1");
        days(1);
        assertEquals(-40, g("G2").loyaltyLines.stream().filter(x -> x.key.equals("office")).mapToDouble(x -> x.value).sum(), 1e-9);
        assertEquals(15, g("G1").loyaltyLines.stream().filter(x -> x.key.equals("office")).mapToDouble(x -> x.value).sum(), 1e-9);
    }

    // ------------------------------------------------------------------ the coach leads
    @Test
    void theCoachWastesHisFollowersHands() {
        dayD(5);
        Production.Building shop = plugin.production.buildings.stream().filter(b -> b.name.equals("Maintenance workshop")).findFirst().orElseThrow();
        for (int k = 1; k <= 10; k++) shop.crew.add(Population.headId("G2", k));   // the GM's
        days(4);
        assertEquals(COACH, pop.leader);
        for (Population.Group x : pop.groups) assertEquals(8, x.doing.get(ShelterPeople.PROGRAMME), "his Leadership 20: a fifth of the hands works");
        assertEquals(2, shop.crew.size());
        assertEquals(0, Population.workXp(ShelterPeople.PROGRAMME), "nobody learns a thing");
        assertEquals("leaders first", Society.law(pop, "food"));
        // two weeks later he cuts the rations, though the food lasts for years
        assertEquals("full", Society.law(pop, "rations"));
        days(14);
        assertEquals("reduced", Society.law(pop, "rations"));
        assertTrue(ShelterYear.days(plugin.shelterWorld()) > 5 * 365);
    }

    @Test
    void whoIsWonOverIsFreeOfTheProgrammeAtOnceButObeysNobodyYet() {
        coached();
        ShelterPeople.st.standing.add("Hero1");
        give(200, 5);
        ShelterPeople.programme(plugin);
        assertFalse(g("G5").doing.containsKey(ShelterPeople.PROGRAMME));
        assertTrue(g("G1").doing.containsKey(ShelterPeople.PROGRAMME));
        assertEquals(0.2, ShelterPeople.against(plugin), 1e-9);
        assertFalse(ShelterPeople.obeyed(plugin));
        assertEquals(1, ShelterAi.hands(plugin, all.get(0), "Guns").size());
    }

    @Test
    void hisCreditFadesInTwoMonthsWithoutABlow() {
        coached();
        double was = Society.loyalty(g("G1"), pop.worldHours);
        for (int w = 0; w < 10; w++) {
            days(7);
            double is = Society.loyalty(g("G1"), pop.worldHours);
            assertTrue(was - is < Society.JUMP, "week " + w + ": " + was + " to " + is);
            was = is;
        }
        assertEquals(0, g("G1").loyaltyLines.stream().filter(l -> l.key.startsWith("coach")).count());
    }

    @Test
    void heNeverPutsAsideMoreThanAQuarterAndItIsFoundWhenHeFalls() {
        coached();
        plugin.base.addUnits("Medicine", 3, 1, 40);   // a haul in the same row
        days(7);
        assertEquals("40 tins and 2 Medicine", ShelterPeople.hoard(), "a week's");
        assertEquals(38, medicine(), "5 % of the haul a week");
        days(100);
        assertEquals("400 tins and 10 Medicine", ShelterPeople.hoard(), "so many tins, a quarter of the haul in all");
        int dry = plugin.base.count("Food", 3, 4);   // an event of the year may have taken some
        List<String> r = ShelterPeople.power(plugin, "Hero2", "a test");
        assertEquals(dry + 400, plugin.base.count("Food", 3, 4));
        assertTrue(r.toString().contains("they find 400 tins and 10 Medicine"), r.toString());
        assertEquals("equal", Society.law(pop, "food"));
        assertEquals("full", Society.law(pop, "rations"));
        for (Population.Group x : pop.groups) assertFalse(x.doing.containsKey(ShelterPeople.PROGRAMME), x.name);
    }

    @Test
    void anEventNobodyMeetsIsHisAndOneAPlayerMeetsIsTheirs() {
        coached();
        double loyal = Society.sum(g("G1").loyaltyLines, pop.worldHours);
        ShelterPeople.unmet(plugin, "Rats in the food store");
        ShelterPeople.unmet(plugin, "Lice");
        assertEquals(loyal - 5, Society.sum(g("G1").loyaltyLines, pop.worldHours), 1e-9, "one line, the last");
        ShelterPeople.deed(plugin, "Hero1", "A pipe bursts");
        ShelterPeople.deed(plugin, "Hero2", "Lice");
        for (Population.Group x : pop.groups) assertEquals(10, Society.sum(x.players, pop.worldHours), 1e-9);
        days(91);
        assertTrue(g("G1").players.isEmpty(), "forgotten in three months");
        ShelterPeople.power(plugin, "Hero1", "a test");
        ShelterPeople.deed(plugin, "Hero1", "Lice");
        assertTrue(g("G1").players.isEmpty(), "they lead: it is their work now");
    }

    // ------------------------------------------------------------------ into power in any way needed
    @Test
    void anotherGatheringNeedsAThirdOfThePeopleAndAMonth() {
        coached();
        long d = Prologue.day(plugin);
        assertTrue(ShelterPeople.notNow(plugin, d).startsWith("nobody stands"));
        ShelterPeople.st.standing.add("Hero1");
        assertTrue(ShelterPeople.notNow(plugin, d).startsWith("they gathered"));
        give(200, 1);
        assertTrue(ShelterPeople.notNow(plugin, ShelterPeople.st.metAt + 30).startsWith("a third"), "10 of 50");
        give(200, 2);
        assertEquals("", ShelterPeople.notNow(plugin, ShelterPeople.st.metAt + 30));
        days(30);
        List<String> r = ShelterPeople.gather(plugin, Prologue.day(plugin));
        assertTrue(r.toString().contains(COACH + " stays"), r.toString());
        give(200, 1, 2, 3);
        days(30);
        r = ShelterPeople.gather(plugin, Prologue.day(plugin));
        assertEquals("Hero1", pop.leader, r.toString());
    }

    /** The day the players would win, one of them talking so well and the others 30, doing so much: "t" talks every week, "h" the troubles solved in the first week, "p" promises, "e" an event a month met, "r" the store's record shown on day 40. */
    private long won(int players, double rhetorics, String doing) {
        clear();
        server.getOnlinePlayers().forEach(q -> ((PlayerMock) q).disconnect());
        dayD(players);
        days(4);
        ShelterPeople.st.standing.add("Hero1");
        skill(hero(1), "Rhetorics", rhetorics);
        for (int i = 2; i <= players; i++) skill(hero(i), "Rhetorics", 30);
        if (doing.contains("p")) for (Population.Group x : pop.groups) Society.add(x.players, "promise", "", ShelterPeople.WON, ShelterPeople.WON_DAYS, pop.worldHours);
        for (int w = 0; w < 26; w++) {
            for (int i = 1; i <= players; i++) {
                if (doing.contains("t")) ShelterPeople.talk(plugin, "p" + i, "Hero" + i, hero(i).skill("Rhetorics"), g("G" + (1 + (i + w) % players)), Prologue.day(plugin));
                if (w == 0 && doing.contains("h")) assertEquals("", ShelterPeople.solve(plugin, "p" + i, "Hero" + i, 60, g("G" + i), Prologue.day(plugin)));
            }
            if (w % 4 == 2 && doing.contains("e")) ShelterPeople.deed(plugin, "Hero2", "an event");
            if (w == 5 && doing.contains("r")) { ShelterAi.st.in.add(ShelterAi.AUDITOR); ShelterPeople.show(plugin); }
            days(7);
            if (Prologue.day(plugin) >= ShelterPeople.st.metAt + ShelterPeople.AGAIN && ShelterPeople.majority(tally()).equals("Hero1")) return Prologue.day(plugin);
        }
        return -1;
    }

    /** Swept 12-23 over 3, 5 and 6 players, the best talker 30, 40 and 50, the others 30: nobody acting, never; one thing done alone, talks or
     *  troubles, never or on day 49-97; talks, troubles and promises together on day 34-57. */
    @Test
    void noOneThingBeatsTheCoachAllOfItTogetherDoesInTwoMonths() {
        long d = won(6, 40, "h");
        assertTrue(d < 0 || d >= 49, "the troubles alone: day " + d);
        d = won(6, 40, "t");
        assertTrue(d < 0 || d >= 49, "talks alone: day " + d);
        d = won(6, 40, "thp");
        assertTrue(d >= 34 && d <= 57, "talks, troubles and promises: day " + d);
    }

    @Test
    void theRecordTurnsThePeopleAgainstHim() {
        coached();
        days(7);
        assertFalse(ShelterPeople.record(), "nobody can read it");
        assertTrue(ShelterAi.stock(plugin).stream().noneMatch(x -> x.startsWith("The record")));
        ShelterAi.st.in.add(ShelterAi.AUDITOR);
        assertTrue(ShelterPeople.record());
        assertTrue(ShelterAi.stock(plugin).stream().anyMatch(x -> x.startsWith("The record: 40 tins")));
        double was = Society.sum(g("G1").loyaltyLines, pop.worldHours);
        assertTrue(ShelterPeople.show(plugin).get(0).contains("40 tins signed out"));
        assertEquals(was - 30, Society.sum(g("G1").loyaltyLines, pop.worldHours), 1e-9);
        assertFalse(ShelterPeople.record(), "once");
    }

    @Test
    void aDealIsHarderTheMoreFollowHim() {
        coached();
        assertEquals(150, ShelterPeople.deal(plugin), 1e-9, "everybody does");
        ShelterPeople.st.standing.add("Hero1");
        give(200, 1);
        open(1);
        assertNull(page().button("A deal: he stays the Speaker, you lead"));
        assertTrue(page().text().contains("he laughs at it"), "a fifth against him: why should he");
        give(200, 2);
        assertEquals(110, ShelterPeople.deal(plugin), 1e-9);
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
        Society.join(pop, g("G4"), "demand");   // a plot of its own already
        give(200, 3, 4);
        List<String> r = ShelterPeople.rise(plugin);
        assertTrue(r.get(0).contains("it is a BATTLE"), r.toString());
        assertEquals(1, pop.plots.size());
        Society.Plot p = pop.plots.get(0);
        assertEquals("leader", p.goal);
        assertEquals(List.of("G3", "G4"), new ArrayList<>(p.groups), "those won over, nobody else");
        plugin.coup(p, true);
        assertEquals("Hero3", pop.leader);
        assertTrue(ShelterPeople.st.ruled, "until somebody looks or the day ends");
        assertTrue(ShelterPeople.sync(plugin).get(0).contains(COACH + " leads no more: Hero3 does"));
        assertFalse(ShelterPeople.st.ruled);
        assertTrue(ShelterPeople.sync(plugin).isEmpty());
        assertTrue(ShelterPeople.obeyed(plugin));
    }

    @Test
    void aMurderOrTheGmsWordEndsHimTooAndWithNobodyTheyGatherAgain() {
        coached();
        pop.people.removeIf(x -> x.name.equals(COACH));
        pop.leader = "";
        days(1);
        assertFalse(ShelterPeople.st.ruled);
        assertFalse(ShelterPeople.obeyed(plugin), "nobody leads, nobody obeys");
        assertEquals(Map.of(), tally(), "nobody to follow");
        assertTrue(ShelterPeople.notNow(plugin, Prologue.day(plugin)).startsWith("nobody stands"));
        ShelterPeople.st.standing.add("Hero4");
        ShelterPeople.gather(plugin, Prologue.day(plugin));
        assertEquals("Hero4", pop.leader);
    }

    @Test
    void theGmsLeaderBeforeTheyEverMetIsTheEndOfTheChoice() {
        dayD(4);
        pop.leader = "Hero2";
        List<String> r = ShelterPeople.sync(plugin);
        assertEquals("* Hero2 leads the shelter.", r.get(0));
        assertTrue(r.containsAll(ShelterPeople.LED) && r.containsAll(ShelterPeople.MET));
        assertTrue(ShelterPeople.sync(plugin).isEmpty());
        days(10);
        assertEquals("Hero2", pop.leader, "nobody gathers over his head");
    }

    @Test
    void theOpenDoorEndsHisTime() {
        coached();
        assertTrue(Prologue.stop(plugin).startsWith("The prologue ends"));
        assertEquals("", pop.leader);
        assertNull(g("G1").doing.get(ShelterPeople.PROGRAMME));
        assertEquals("equal", Society.law(pop, "food"));
        assertFalse(ShelterPeople.st.on);
        assertEquals(50, everybody(), "the people stay");
        assertTrue(ShelterPeople.obeyed(plugin), "out of the shelter as ever");
    }

    @Test
    void theStateIsKeptOverARestart() {
        coached();
        days(8);
        ShelterPeople.st.standing.add("Hero1");
        ShelterPeople.solved(plugin, g("G1"), "Hero1");
        ShelterPeople.save();
        ShelterPeople.State was = ShelterPeople.st;
        ShelterPeople.load(plugin.getDataFolder().toPath());
        assertNotSame(was, ShelterPeople.st);
        assertTrue(ShelterPeople.st.on && ShelterPeople.st.ruled);
        assertEquals(was.aside, ShelterPeople.st.aside);
        assertEquals(was.trouble, ShelterPeople.st.trouble);
        assertEquals(-1, ShelterPeople.st.trouble.get("G1"));
        assertEquals(List.of("Hero1"), ShelterPeople.st.standing);
        Population q = Store.GSON.fromJson(Store.GSON.toJson(pop), Population.class);
        assertEquals(75, q.person(COACH).skills.get("Rhetorics"));
    }

    // ------------------------------------------------------------------ as a player clicks it
    @Test
    void fromAGroupToPowerByClicks() {
        PlayerMock gm = player();
        Prologue.gmMenu(plugin, gm);
        click("Start the prologue (day D)");
        click("Start", "g", true);
        assertTrue(ShelterPeople.st.on);
        for (int i = 1; i <= 3; i++) {
            PlayerMock p = player(0.5, 0.5, false);
            Character c = plugin.character(p);
            c.name = "Hero" + i;
            c.created = true;
            c.group = "";
            for (Rules.Skill s : Rules.SKILLS) if (!Rules.DERIVED.containsKey(s.name())) skill(c, s.name(), 50);
            all.add(p);
            Prologue.menu(plugin, p);
            assertTrue(page().text().contains("NEXT: grab your last-minute haul") && page().text().contains("Nobody leads the shelter"), page().text());
            click("Create your group");
            click("Human");
            click("There they are", "n", "G" + i, "a", "Guns", "b", "Economy", "c", "Survival", "k", 3f, "f", 0f);
            assertEquals("G" + i, c.group);
        }
        assertEquals("families,safety", plugin.interests(g("G2")));
        open(1);
        assertTrue(page().text().contains(COACH + ", a motivational coach") && page().text().contains("Behind them today: " + COACH + " 21 of 21"), page().text());
        click("Stand for leader");
        click("G2 · in trouble");
        ShelterPeople.Trouble t = ShelterPeople.trouble(plugin, g("G2"));
        assertTrue(page().text().contains("10 people: Guns, Economy, Survival. They want the children fed first (30 % are children), more guards and arms (their trades).") && page().text().contains("In trouble: " + t.says()), page().text());
        click("Talk with them");   // Rhetorics 50 against 50: heard for sure
        assertTrue(page().text().contains("With you: Hero1 listened to them +10"), page().text());
        assertTrue(ShelterPeople.talk(plugin, all.get(0).getUniqueId().toString(), "Hero1", 50, g("G3"), 1).startsWith("! one long talk a week"));
        click("Promise them the children fed first");
        assertNull(page().button("Promise them the children fed first"), "one promise a group");
        click("Help them: " + t.done());
        assertNull(page().button("Help them: " + t.done()));
        assertTrue(page().text().contains("They back Hero1 (" + COACH + " 75, Hero1 110)"), page().text());
        open(1);
        click("Call the gathering");
        assertTrue(page().text().contains(COACH + " leads: he talks well"), page().text());
        // the store's record, then the vote a month later
        days(35);
        ShelterAi.st.in.add(ShelterAi.AUDITOR);
        give(100, 1, 2, 3);
        open(1);
        click("Show everybody the store's record");
        click("Call another gathering");
        assertEquals("Hero1", pop.leader, page().text());
        assertTrue(page().text().contains("Hero1 leads the shelter."), page().text());
        assertTrue(g("G2").loyaltyLines.stream().anyMatch(l -> l.reason.equals("a promise made")), "now it is his to keep");
        assertNull(page().button("Stand for leader"));
        assertNull(page().button("G2"), "the talks are over: Groups has them now");
        for (int i = 1; i <= 3; i++) assertTrue(hero(i).xp >= ShelterPeople.XP);
    }

    @Test
    void theGmsPageCountsWhatThePlayersDidRenamesTheCoachAndGivesThePowerAway() {
        dayD(4);
        PlayerMock gm = player();
        Prologue.gmMenu(plugin, gm);
        assertTrue(page().text().contains("The people: 40 in 4 groups; nobody leads"), page().text());
        click("Helped their own way: G1");
        assertEquals(40, Society.sum(g("G1").players, pop.worldHours), 1e-9);
        assertNull(page().button("Helped their own way: G1"));
        click("What the players did");
        click("Set", "g", "everybody", "r", "a song in the dark", "v", 20f);
        assertEquals(60, Society.sum(g("G1").players, pop.worldHours), 1e-9);
        assertEquals(20, Society.sum(g("G4").players, pop.worldHours), 1e-9);
        click("The coach: " + COACH + ", Rhetorics 75");
        click("Set", "n", "Karel Rychlý", "r", 120f);
        assertNotNull(pop.person("Karel Rychlý"));
        assertEquals(120, plugin.skillOf("Karel Rychlý", "Rhetorics"), 1e-9);
        click("The gathering now");
        assertEquals("Karel Rychlý", pop.leader);
        click("The players take power their own way");
        click("Hero4");
        assertEquals("Hero4", pop.leader);
        assertFalse(ShelterPeople.st.ruled);
    }

    /** Whole days with the meals, the rations and the rooms; and whatever they think of him, nobody goes over to a faction outside a shut door. */
    @Test
    void aYearUnderTheCoachKillsNobodyAndNobodyIsForcedToActButHisPeopleTireOfHim() {
        families = true;
        dayD(5);
        live(30);
        for (Population.Group x : pop.groups) assertTrue(Society.loyalty(x, pop.worldHours) > 0, "after a month nobody is against him: " + x.name + " " + Society.loyalty(x, pop.worldHours));
        live(335);
        assertEquals(366, Prologue.day(plugin));
        assertEquals(COACH, pop.leader, "nobody stood against him");
        assertTrue(everybody() >= 46, "alive: " + everybody());
        assertTrue(news.stream().noneMatch(x -> x.contains("DEFECTS") || x.contains("leans to")), "through a shut door");
        for (Population.Group x : pop.groups) { assertTrue(x.mood > 20, x.name + " " + x.mood); assertTrue(Society.loyalty(x, pop.worldHours) < 10, x.name); }
        assertTrue(news.stream().anyMatch(x -> x.contains("went unanswered")), "their demands go unheard");
        assertFalse(ShelterPeople.obeyed(plugin), "and still nobody obeys the players");
    }
}
