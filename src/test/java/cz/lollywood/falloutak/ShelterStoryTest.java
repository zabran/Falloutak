package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 288, the shelter as one quest (the 279th): the journal's five chapters written from what everybody hears, the door that waits for a
 * leader of theirs, what becomes of the coach, and the closing page ({@link ShelterStory}; Lore `12-PROLOGUE` §6).
 */
class ShelterStoryTest extends MockGame {
    static final String COACH = ShelterPeople.COACH;
    final List<PlayerMock> all = new ArrayList<>();
    Population pop;

    @BeforeEach
    void dayD() {
        clear();
        plugin.rnd.setSeed(7);
        pop = plugin.roster.pop;
        assertTrue(Prologue.start(plugin, true).startsWith("The prologue starts"));
        for (int i = 1; i <= 3; i++) {
            PlayerMock p = player(0.5, 0.5, false);
            Character c = plugin.character(p);
            c.name = "Hero" + i;
            c.created = true;
            c.group = "";
            skill(c, "Rhetorics", 40);
            skill(c, "Leadership", 30);
            assertEquals("", ShelterPeople.found(plugin, c, "G" + i, "Human", List.of("Guns", "Crafting", "Survival"), 0, 0));
            all.add(p);
        }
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
        ShelterStory.reset();
        Travel.map = null;
        Raids.st = new Raids.Saved();
        all.clear();
    }

    private static void skill(Character c, String s, double to) {
        for (int i = 0; i < 3; i++) c.points[Rules.skillIndex(s)] += to - c.skill(s);
        assertEquals(to, c.skill(s), 1e-9);
    }

    private void days(int n) { for (int i = 0; i < n; i++) { double was = pop.worldHours; pop.worldHours += 24; plugin.societyDays(was); } }

    /** The bolts open, the rubble gone: only the people's own reasons left. */
    private void way() { ShelterAi.st.bolts = true; plugin.production.rubble = 0; }

    private void open() { for (PlayerMock p : all) if (plugin.production.prologue) assertFalse(ShelterAi.agree(plugin, p, true).startsWith("!")); assertFalse(plugin.production.prologue); }

    private String journal(int chapter) { return String.join("\n", ShelterStory.st.entries.stream().filter(e -> e.chapter == chapter).map(e -> "Day " + e.day + ": " + e.text).toList()); }

    private void lead(String how) { assertFalse(ShelterPeople.power(plugin, "Hero1", how).isEmpty()); assertTrue(ShelterPeople.obeyed(plugin)); }

    /** The 281st: *"they can also just kill him"*: before they have ever gathered; nobody talks better than you any more, and he goes nowhere. */
    @Test
    void killedBeforeTheGathering() {
        PlayerMock p = all.get(0);
        int people = pop.total();
        ShelterPeople.page(plugin, p);
        click("Kill " + COACH);
        click("Kill him");
        assertNull(pop.person(COACH));
        assertFalse(ShelterPeople.coach(plugin));
        assertEquals(people - 1, pop.total());
        assertEquals(1, ShelterStory.st.dead);
        assertTrue(journal(ShelterStory.LEADS).contains("Hero1 has killed " + COACH), journal(ShelterStory.LEADS));
        for (Population.Group g : ShelterPeople.groups(plugin)) assertEquals(-Society.FOUND_LOSS, Society.sum(g.players, pop.worldHours), 1e-9, "all three were behind him: " + g.name);
        assertTrue(ShelterPeople.kill(plugin, "Hero2").get(0).startsWith("!"), "once");
        days(5);   // they gather by themselves, and nobody stands
        assertEquals("", pop.leader);
        lead("the gathering");
        way();
        open();
        assertTrue(String.join(" ", ShelterStory.st.end).contains("Hero1 killed him on day 1"), ShelterStory.st.end.toString());
        assertEquals("", ShelterStory.st.gone, "he told nobody");
        assertTrue(Raids.st.told.isEmpty());
    }

    /** While he leads: his programme, his orders and his hoard end as when he falls, and nobody leads until they gather again. */
    @Test
    void killedWhileHeLeads() {
        days(4);
        assertEquals(COACH, pop.leader);
        ShelterPeople.st.aside.put("tins", 40);
        int tins = plugin.base.count("Food", 3, 4);
        List<String> said = ShelterPeople.kill(plugin, "Hero2");
        assertEquals("", pop.leader);
        assertFalse(ShelterPeople.st.ruled);
        assertEquals(tins + 40, plugin.base.count("Food", 3, 4), "what he had put aside is found");
        assertTrue(said.stream().anyMatch(x -> x.contains("leads no more")), said.toString());
        assertFalse(ShelterPeople.adrift(plugin));
        // a player leads already: nobody holds it against him, he was nobody's any more
        clear();
        dayD();
        days(4);
        lead("their own way");
        assertTrue(ShelterPeople.adrift(plugin));
        double before = Society.loyalty(pop.group("G1"), pop.worldHours);
        assertTrue(ShelterPeople.kill(plugin, "Hero1").get(0).contains("Nobody asks why"));
        assertEquals(before, Society.loyalty(pop.group("G1"), pop.worldHours), 1e-9);
        assertFalse(ShelterPeople.adrift(plugin));
    }

    @Test
    void theYearIsWrittenIntoItsFiveChapters() {
        PlayerMock p = all.get(0);
        Prologue.menu(plugin, p);
        click("The journal (0 of 5)");
        assertTrue(page().text().contains("[open] 1. Down the stairs: Everybody makes a character") && page().text().contains("[open] 2. Who leads: Nobody leads"), page().text());
        Population.Group g = pop.group("G1");
        ShelterPeople.solved(plugin, g, "Hero1");
        ShelterPeople.tell(plugin, List.of("* Hero1 helped G1."));
        days(4);   // they gather by themselves: the coach talks best
        assertEquals(COACH, pop.leader);
        assertTrue(journal(ShelterStory.STAIRS).contains("Day 1: Hero1 helped G1."), journal(ShelterStory.STAIRS));
        assertTrue(journal(ShelterStory.LEADS).contains("THE GATHERING") && journal(ShelterStory.LEADS).contains(COACH + " leads the shelter"), journal(ShelterStory.LEADS));
        assertFalse(journal(ShelterStory.LEADS).contains("New on your Actions page"), "the tutorial's lines are no story");
        ShelterStory.page(plugin, p);
        assertTrue(page().text().contains("[done] 1. Down the stairs") && page().text().contains("[open] 2. Who leads: " + COACH + " leads, none of you"), page().text());
        // something goes wrong, and a player meets it
        ShelterYear.st.day = Prologue.day(plugin);
        ShelterStory.write(plugin, ShelterStory.INSIDE, ShelterYear.start(plugin.shelterWorld(), ShelterYear.event(4), ShelterYear.st.day, plugin.rnd));
        ShelterPeople.deed(plugin, "Hero2", ShelterYear.event(4).name);
        assertTrue(journal(ShelterStory.INSIDE).contains(ShelterYear.event(4).name + ": Hero2 met it."), journal(ShelterStory.INSIDE));
        assertEquals(1, ShelterStory.st.met);
        ShelterStory.chapter(plugin, p, ShelterStory.INSIDE);
        assertTrue(page().text().contains("The food lasts") && page().text().contains("Hero2 met it."), page().text());
        // kept over a restart
        int n = ShelterStory.st.entries.size();
        ShelterStory.load(ShelterStory.file.getParent());
        assertEquals(n, ShelterStory.st.entries.size());
    }

    /** The 279th: *"the group management and whole faction system should be opened before opening the door, so after that, it just continues."* */
    @Test
    void theDoorWaitsForALeaderOfTheirsAndEverythingGoesOn() {
        days(4);
        way();
        PlayerMock p = all.get(0);
        assertTrue(ShelterAi.agree(plugin, p, true).contains("none of you leads the shelter"));
        ShelterAi.wayOut(plugin, p);
        assertNull(page().button("Open the shelter"));
        assertTrue(page().text().contains("none of you leads the shelter"), page().text());
        lead("the people's vote");
        pop.offices.put("Speaker", COACH);
        pop.laws.put("rations", "extra");
        double loyal = Society.loyalty(pop.group("G2"), pop.worldHours);
        plugin.removeHead(Population.headId("G3", 10));
        open();
        assertEquals("Hero1", pop.leader);
        assertEquals("extra", pop.laws.get("rations"));
        assertEquals(COACH, pop.offices.get("Speaker"));
        assertEquals(loyal, Society.loyalty(pop.group("G2"), pop.worldHours), 1e-9, "nobody starts anew");
        assertTrue(page().text().contains("31 came down with you. 1 died: 30 go out."), page().text());
        assertTrue(page().text().contains("Hero1 leads them.") && page().text().contains(COACH + " keeps his office"), page().text());
        // it stays on the shelf
        Hauls.library(p);
        click("The shelter's journal");
        assertTrue(page().text().contains("The door of the shelter under Jihlava is open"), page().text());
        click("5. The door (" + ShelterStory.st.entries.stream().filter(e -> e.chapter == ShelterStory.DOOR).count() + ")");
        assertTrue(page().text().contains("wants to open the shelter") && page().text().contains("The shelter opens on day"), page().text());
    }

    /** The 279th: *"unless resolved in good way, he could emigrate and turn against them."* */
    @Test
    void aPeaceKeepsTheCoach() {
        days(4);
        ShelterPeople.st.aside.put("tins", 40);
        ShelterPeople.show(plugin);
        lead("the people's vote");
        assertTrue(ShelterPeople.adrift(plugin));
        PlayerMock p = all.get(0);
        ShelterPeople.page(plugin, p);
        assertTrue(page().text().contains(COACH + " has no place among you"), page().text());
        assertTrue(page().button("Make peace with " + COACH).tip().contains("against 70 (he was shamed before everybody)"), "the record shown: " + page().button("Make peace with " + COACH).tip());
        skill(plugin.character(p), "Leadership", 75);   // the better of the two
        click("Make peace with " + COACH);
        assertFalse(ShelterPeople.adrift(plugin));
        assertTrue(journal(ShelterStory.LEADS).contains("Hero1 made peace with " + COACH));
        way();
        open();
        assertNotNull(pop.person(COACH));
        assertTrue(String.join(" ", ShelterStory.st.end).contains(COACH + " stays"), ShelterStory.st.end.toString());
    }

    @Test
    void withoutAPlaceHeGoesAndTellsThoseWhoWouldComeForTheBase() throws Exception {
        days(4);
        lead("the people's vote");
        assertEquals("50", String.valueOf(Math.round(ShelterPeople.PEACE)));
        assertFalse(ShelterPeople.st.hurt, "a vote shames nobody");
        way();
        Arena.use = world;
        Travel.use(WorldMapTest.fixture());
        List<Raids.Near> near = Raids.near();
        PlayerMock gm = player();
        open();
        assertNull(pop.person(COACH));
        assertTrue(String.join(" ", ShelterStory.st.end).contains("he knows every door, every store and all your names"), ShelterStory.st.end.toString());
        assertTrue(String.join(" ", ShelterStory.st.end).contains("31 came down with you. Nobody died: 31 go out."), ShelterStory.st.end.toString());
        assertTrue(said(gm).contains("the coach: " + COACH + " has left the base"), "where he is only the GM hears");
        assertEquals(near.stream().anyMatch(n -> Raids.will(n.key()) != Raids.Will.STAY) ? 1 : 0, Raids.st.told.size());
        assertFalse(near.isEmpty(), "the fixture has raiders in reach");
        assertTrue(Raids.st.told.values().iterator().next() > pop.worldHours + 170 * 24);
        for (PlayerMock p : all) assertFalse(said(p).contains("has left the base"));
    }

    /** The 280th: *"if he leaves, turn it into a trivial side quest"*: begun by itself, every way settles it. */
    @Test
    void hisLeavingIsASideQuest() throws Exception {
        Quests.Def d = new Quests.Def();
        d.key = ShelterPeople.GONE;
        d.name = "a test";
        d.starts = "He left.";
        d.level = 2;
        Quests.Stage one = new Quests.Stage();
        one.id = "settled";
        one.name = "A word";
        one.done = "Settled.";
        Quests.Way back = new Quests.Way(), quiet = new Quests.Way();
        back.kind = quiet.kind = "deal";
        back.coach = "back";
        quiet.coach = "quiet";
        one.ways = List.of(back, quiet);
        d.stages.add(one);
        java.nio.file.Path was = Quests.file;
        Quests.file = null;
        Quests.defs.put(d.key, d);
        try {
            days(4);
            lead("the people's vote");
            pop.person(COACH).name = "Karel Novotný";   // the GM's own name for him
            ShelterPeople.st.coach = "Karel Novotný";
            way();
            Arena.use = world;
            Travel.use(WorldMapTest.fixture());
            open();
            assertNull(pop.person("Karel Novotný"));
            assertEquals(1, Raids.st.told.size());
            assertEquals(1, Quests.kept.size());
            Quests.Kept k = Quests.kept.get(0);
            assertTrue(k.log.get(0).contains("He left."));
            Affairs.bring(k, d, back, "a test");
            assertNotNull(pop.person("Karel Novotný"), "he lives with us again");
            assertEquals(75, pop.person("Karel Novotný").skills.get("Rhetorics"));
            assertTrue(Raids.st.told.isEmpty(), "nobody knows the base from him any more");
            assertTrue(k.log.get(k.log.size() - 1).contains("Karel Novotný lives with you again."));
            assertEquals("They have nothing more to hear from " + COACH + ".", ShelterPeople.settled(plugin, "quiet"));
        } finally { Quests.defs.remove(d.key); Quests.kept.clear(); Quests.file = was; }
    }

    /** The 280th: what the locked rooms hold; the 281st: the way out wants nothing of it. */
    @Test
    void theLockedRoomsHoldWhatIsGoodToHaveAndNothingTheWayOutNeeds() {
        Production pr = plugin.production;
        Base base = plugin.base;
        assertEquals(3700, base.count("Wood", 2, 0), "the boards of the pallets the food stands on");
        int blocks = base.count("Wood", 1, 0);
        assertFalse(String.join("; ", ShelterStory.ready(plugin)).contains("timber"));
        ShelterAi.st.in.add(ShelterAi.COMMUNICATION);
        ShelterAi.page(plugin, all.get(0), ShelterAi.account(ShelterAi.COMMUNICATION));
        click("Unlock: The store room");
        assertTrue(said(all.get(1)).contains("The store room is unlocked. Inside, now in the store: 900 Wood I (timber props)"));
        assertTrue(base.count("Wood", 1, 0) == blocks + 900 && base.unlockedName("Logs") && base.count("Gear and tools", 2, 0) > 0, "and something to dig with");
        assertEquals("", pr.unlock(pr.space("storeroom"), base), "once");
        for (Production.Plan p : Production.PLAN) for (Production.Stock x : p.holds) assertTrue(x.tier <= 2 || p.key.equals("grow"), "no Tier III but the grow room's own lamps and seeds: " + x.type);
        // whoever goes out without having opened them finds them all the same
        int metal = base.count("Metal", 1, 0);
        Prologue.stop(plugin);
        assertEquals(metal + 40, base.count("Metal", 1, 0));
    }

    /** The 280th: what an event costs is met by a better thing too, the plainest first. */
    @Test
    void steelMendsAPipeToo() {
        Base base = plugin.base;
        ShelterYear.Event pipe = ShelterYear.event(4);
        assertEquals(List.of("Metal 1 5"), pipe.cost);
        base.pools.clear();
        base.addUnits("Metal", 1, 1, 2);
        base.addUnits("Metal", 3, 1, 10);
        ShelterYear.start(plugin.shelterWorld(), pipe, 20, plugin.rnd);
        Character c = plugin.character(all.get(0));
        skill(c, pipe.skill, 100);
        ShelterYear.Open o = ShelterYear.st.open.get(0);
        assertEquals(pipe.name + ": met.", ShelterYear.meet(plugin.shelterWorld(), o, c, "x", plugin.rnd).get(0));
        assertEquals(0, base.count("Metal", 1, 1));
        assertEquals(7, base.count("Metal", 3, 1));
    }

    @Test
    void theGmsOwnWayNeedsNoLeader() {
        List<PlayerMock> who = new ArrayList<>(all);
        clear();
        all.addAll(who);
        Prologue.start(plugin, false);
        way();
        open();
        assertTrue(ShelterStory.st.end.get(1).endsWith("go out with you."), ShelterStory.st.end.toString());
    }
}
