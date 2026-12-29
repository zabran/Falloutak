package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** TODO 191: the children among a group's people: a row each, the school, and the day they work ({@link Children}; Lore `06` §7.1b). */
class ChildrenTest extends MockGame {
    Population pop;

    @BeforeEach
    void setUp() { clear(); plugin.rnd.setSeed(5); pop = plugin.roster.pop; }

    @AfterEach
    void clear() {
        Production p = plugin.production;
        p.prologue = false;
        p.buildings.clear();
        p.spaces.clear();
        p.shelterStocked = false;
        p.vit = new Vitamins.State();
        p.save();
        plugin.base.pools.clear();
        Population q = plugin.roster.pop;
        q.groups.clear(); q.people.clear(); q.laws.clear(); q.offices.clear(); q.plots.clear(); q.schemes.clear();
        q.leader = "";
        q.government = "appointed";
        q.worldHours = 0;
        plugin.roster.save();
        ShelterYear.st = new ShelterYear.State();
        ShelterAi.reset();
        ShelterPeople.reset();
        ShelterPeople.save();
    }

    private Population.Group group(String name, int heads) {
        Population.Group g = pop.groupOrNew(name);
        g.heads = heads;
        plugin.roster.putStatblock(name, ShelterPeople.block(name, "Human", List.of("Leadership", "Crafting", "Survival")));
        return g;
    }

    /** A nursery of this tier with so many carers of the group, their Leadership set. */
    private Production.Building school(String group, int tier, int carers, double leadership) {
        Character sb = plugin.roster.statblock(group);
        sb.points[Rules.skillIndex("Leadership")] += leadership - sb.skill("Leadership");
        plugin.roster.putStatblock(group, sb);
        Production.Building b = plugin.production.build("Nursery", tier, "Nursery " + tier);
        for (int k = 1; k <= carers; k++) b.crew.add(Population.headId(group, k));
        return b;
    }

    private void days(int n) { for (int i = 0; i < n; i++) { double was = pop.worldHours; pop.worldHours += 24; plugin.societyDays(was); } }

    /** The 197th: children among the ten make a group want them fed first, from 30 % on; nobody is added. */
    @Test
    void fromThreeOfTenAGroupWantsTheChildrenFedFirst() {
        Prologue.start(plugin, true);
        for (int i = 1; i <= 2; i++) {
            PlayerMock p = player(0.5, 0.5, false);
            Character c = plugin.character(p);
            c.name = "Hero" + i;
            c.created = true;
            c.group = "";
            assertEquals("", ShelterPeople.found(plugin, c, "G" + i, "Human", List.of("Guns", "Crafting", "Survival"), i == 1 ? 3 : 2, 0));
        }
        Population.Group g = pop.group("G1"), h = pop.group("G2");
        assertEquals(10, pop.members("G1"));
        assertEquals(3, g.young.size());
        assertEquals(3, g.doing.get("children"));
        assertEquals(7, pop.grown("G1"));
        assertEquals(7, pop.idleHeads("G1", Set.of()).size(), "seven to work");
        assertEquals(2, g.leaning("kids"));
        for (Children.Child c : g.young) assertTrue(c.age(0) >= 3 && c.age(0) < 14, "" + c.age(0));
        assertEquals("families,safety", plugin.interests(g));
        assertEquals("safety", plugin.interests(h), "two of ten are no reason");
        assertEquals(1, h.leaning("kids"));
        List<String> out = new java.util.ArrayList<>();
        Children.add(h, 1, 0, 0);
        out.addAll(Wants.look(plugin, h));   // 3 of 11: 27 %
        assertTrue(out.isEmpty(), out.toString());
        Children.add(h, 1, 0, 0);
        out.addAll(Wants.look(plugin, h));   // 4 of 12
        assertEquals(List.of("* G2 want the children fed first from now on: 33 % are children."), out);
        assertEquals("families", plugin.interest(h));
        pop.laws.put("food", "children first");
        assertEquals("safety", plugin.interest(h), "it is done: they ask for the next thing");
        h.young.remove(3); h.young.remove(2); h.heads -= 2; h.doing.put("children", 2);
        assertTrue(Wants.look(plugin, h).isEmpty() && plugin.interests(h).contains("families"), "20 %: not forgotten yet");
        h.young.remove(1); h.heads--; h.doing.put("children", 1);
        assertEquals(List.of("* G2 no longer ask for the children fed first."), Wants.look(plugin, h));
        assertEquals(15, ShelterPeople.tally(plugin, List.of(ShelterPeople.COACH)).get(ShelterPeople.COACH), "the grown choose");
        assertEquals(4, Shifts.children(pop, List.of(g, h)), 1e-9);
    }

    @Test
    void aChildIsCountedTillItWorksAndBringsWhatItLearnt() {
        Population.Group g = group("G", 10);
        plugin.production.build("Kitchen", 3, "Kitchen");
        g.xp = 10 * Rules.xpForLevel(3);
        double level = plugin.groupLevel("G");
        Children.add(g, 1, 14.99, 0);
        assertEquals(11, pop.members("G"));
        assertEquals(level, plugin.groupLevel("G"), 1e-9, "a child does not lower the level");
        g.young.get(0).xp = 500;
        double was = g.xp;
        days(3);
        assertEquals(1, g.young.size(), "not yet");
        List<String> out = List.of();
        for (int i = 0; i < 3 && !g.young.isEmpty(); i++) { double w = pop.worldHours; pop.worldHours += 24; out = plugin.societyDays(w); }
        assertTrue(out.stream().anyMatch(x -> x.contains("A child of G is 15 and works")), out.toString());
        assertTrue(g.young.isEmpty() && !g.doing.containsKey("children"));
        assertEquals(11, pop.members("G"));
        assertEquals(11, pop.idleHeads("G", Set.of()).size());
        assertEquals(was + 500, g.xp, 1e-9, "what it learnt is the group's");
        assertTrue(plugin.groupLevel("G") < level, "it knows less than they do");
    }

    /** A lesson is the ruled one (1 + Leadership ÷ 25 an hour); a Tier III school's pupil learns as much a week as a grown-up at work. */
    @Test
    void theSchoolTeachesByItsBestCarerTheOlderFirst() {
        Population.Group g = group("G", 20);
        Children.add(g, 10, 10, 0);
        Children.add(g, 3, 4, 0);
        Children.add(g, 1, 13, 0);
        Production.Building one = school("G", 1, 1, 50);
        days(7);
        assertEquals(0, g.young.stream().mapToDouble(c -> c.xp).sum(), 1e-9, "a nursery room only minds them");
        plugin.production.buildings.remove(one);
        Production.Building two = school("G", 2, 1, 50);
        assertEquals(3, Children.lesson(two, Map.of("head:G:1", new Production.Worker("head:G:1", "", plugin.roster.statblock("G")))), 1e-9, "3 XP an hour");
        days(7);
        assertEquals(72, g.young.get(0).xp, 1e-6, "24 h x 3 XP");
        assertEquals(11, g.young.stream().filter(c -> c.xp > 71).count(), "eleven a carer: all who are six or more");
        assertEquals(3, g.young.stream().filter(c -> c.xp == 0).count(), "the little ones play");
        plugin.production.buildings.remove(two);
        Children.add(g, 5, 6.5, pop.worldHours);
        school("G", 3, 1, 50);
        days(7);
        assertEquals(72 + 90, g.young.get(0).xp, 1e-6, "books and a computer: a quarter more");
        assertEquals(5, g.young.stream().filter(c -> c.xp == 0 && c.age(pop.worldHours) >= 6).count(), "no seat for the youngest five");
    }

    /** The laws (the 197th): when school begins and ends, how many hours, and from when they work. */
    @Test
    void theLawsSayWhenTheyLearnAndWhenTheyWork() {
        Population.Group g = group("G", 10);
        plugin.production.build("Kitchen", 3, "Kitchen");
        Children.add(g, 1, 12, 0);
        Children.add(g, 1, 8, 0);
        Children.add(g, 1, 5, 0);
        days(1);
        assertEquals(1, g.helpPace, 1e-9, "nobody under fifteen works");
        assertEquals(0, Children.favour(pop, "families,hours"), 1e-9);
        assertFalse(pop.schooled);
        Society.number(pop, "work from", 7);
        days(7);
        // 0.73 and 0.6 of a hand on top of ten; the 56 hours of a week each
        assertEquals(1.133, g.helpPace, 1e-9);
        double slow = Society.pace(g, pop.worldHours);
        g.helpPace = 1;
        g.loyaltyLines.clear();
        double alone = Society.pace(g, pop.worldHours);
        g.helpPace = 1.133;
        assertEquals(1.133 * alone, Society.pace(g, pop.worldHours), 1e-6);
        assertTrue(slow <= 1.133 * alone + 1e-9);
        assertEquals(56, g.young.get(0).xp, 1e-6, "an XP an hour, as anybody");
        assertEquals(-15, Children.favour(pop, "families,hours"), 1e-9);
        assertEquals(0, Children.favour(pop, "hours"), 1e-9);
        school("G", 2, 1, 50);
        days(1);
        assertTrue(pop.schooled);
        // 24 h of lessons for the elder, 16 for the younger; the rest of the shift is work
        assertEquals(24, g.young.get(0).lessons, 1e-9);
        assertEquals(16, g.young.get(1).lessons, 1e-9);
        assertEquals(1 + (0.73 * 32 + 0.6 * 40) / 56 / 10, g.helpPace, 1e-9);
        assertEquals(-10, Children.favour(pop, "families"), 1e-9, "the school is worth something to them");
        assertEquals(5, Children.favour(pop, "research"), 1e-9);
        Society.number(pop, "work from", 15);
        Society.number(pop, "lessons", 50);
        double was = g.young.get(0).xp;
        days(7);
        assertEquals(was + (26 + 6.5) * 3, g.young.get(0).xp, 1e-6, "over 26 h half, over 39 nothing");
        assertEquals(-10, Children.favour(pop, "families"), 1e-9, "the whole day");
        Society.number(pop, "school from", 4);
        Society.number(pop, "lessons", 24);
        was = g.young.get(2).xp;
        days(7);
        assertEquals(was + 16 * 3 * 0.5, g.young.get(2).xp, 1e-6, "too early for much of it");
        Society.number(pop, "school until", 6);
        days(1);
        assertEquals(0, g.young.get(0).lessons, 1e-9, "out of school");
        assertEquals(-5, Children.favour(pop, "families"), 1e-9);
    }

    /** Grown is who has a grown body, is out of school and may work. */
    @Test
    void whenTheyAreGrownIsTheLaws() {
        assertEquals(15, Children.grownAt(pop));
        Society.number(pop, "work from", 10);
        assertEquals(15, Children.grownAt(pop), "a child at work is still a child");
        Society.number(pop, "school until", 18);
        assertEquals(18, Children.grownAt(pop));
        Population.Group g = group("G", 10);
        plugin.production.build("Kitchen", 3, "Kitchen");
        Children.add(g, 1, 16, 0);
        days(1);
        assertEquals(1, g.young.size(), "a student of sixteen");
        assertEquals(1 + 0.93 / 10, g.helpPace, 1e-9, "no school stands: it works the whole day");
        Society.number(pop, "school until", 15);
        days(1);
        assertTrue(g.young.isEmpty());
        assertEquals(1, g.helpPace, 1e-9);
    }

    /** The leader's sliders on the faction's page. */
    @Test
    void theLawIsSetOnSliders() {
        group("G", 10);
        PlayerMock gm = player();
        Menus.faction(gm);
        assertTrue(page().text().contains("children: school from 6 to 15, 24 h a week (under 10 16); work from 15."), page().text());
        click("Law: children · " + Children.laws(pop));
        click("Set the law", "school_from", 7f, "school_until", 12f, "lessons", 30f, "work_from", 12f);
        assertEquals("school from 7 to 12, 30 h a week (under 10 20); work from 12", Children.laws(pop));
        Population q = Store.GSON.fromJson(Store.GSON.toJson(pop), Population.class);
        assertEquals(30, Society.number(q, "lessons"), "saved");
        Menus.faction(gm);
        click("Law: children · " + Children.laws(pop));
        click("Set the law", "school_from", 9f, "school_until", 6f, "lessons", 30f, "work_from", 12f);
        assertTrue(Children.laws(pop).startsWith("no school"), Children.laws(pop));
    }

    @Test
    void aChildEatsLess() {
        Population.Group g = group("G", 10);
        Meals.npcFactors(plugin.production, pop, x -> null, x -> 0, Set.of());
        double grown = plugin.production.mealFactor;
        Children.add(g, 10, 8, 0);
        Meals.npcFactors(plugin.production, pop, x -> null, x -> 0, Set.of());
        assertEquals(grown * (1 + Children.EATS) / 2, plugin.production.mealFactor, 1e-9);
    }

    /** The count and the rows go together: an older save's births, a death, the GM's word. */
    @Test
    void theRowsFollowTheCount() {
        Population.Group g = group("G", 10);
        g.doing.put("children", 2);   // a save from before the rows
        Children.sync(g, 1000);
        assertEquals(2, g.young.size());
        assertEquals(0, g.young.get(0).age(1000), 1e-9);
        for (int i = 0; i < 9; i++) plugin.removeHead(Population.headId("G", 1));
        Children.sync(g, 1000);
        assertEquals(g.doing.getOrDefault("children", 0), g.young.size());
        assertTrue(g.young.size() <= g.heads);
        g = group("H", 5);
        PlayerMock gm = player();
        Menus.group(gm, "H");
        click("GM: its children (0)");
        click("Set", "n", 2f, "a", 12f);
        assertEquals(7, pop.members("H"));
        assertEquals(2, g.young.size());
        assertTrue(page().text().contains("2 children, 12 to 12 years old; the next is grown in 3 years"), page().text());
        click("GM: its children (2)");
        click("Set", "n", -1f, "a", 12f);
        assertEquals(6, pop.members("H"));
        assertEquals(1, g.young.size());
        Population q = Store.GSON.fromJson(Store.GSON.toJson(pop), Population.class);
        assertEquals(12, q.group("H").young.get(0).age(pop.worldHours), 1e-6, "saved");
    }

    /** 12-29, a bots' round: the freed were 1 006, and the page of their count could not be shown. */
    @Test
    void aGroupOfMoreThanAThousandIsCountedToo() {
        Population.Group g = group("H", 1006);
        Menus.group(player(), "H");
        click("GM: the count 1006");
        click("Set", "n", 1500f);
        assertEquals(1500, g.heads);
    }
}
