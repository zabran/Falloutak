package cz.lollywood.falloutak;

import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static cz.lollywood.falloutak.Diplomacy.US;
import static org.junit.jupiter.api.Assertions.*;

/** 257 (the 237th, the 238th): charm is one person's: a name, a trade, a town, what they think of HIM ({@link Dears}). */
class DearsTest extends MockGame {
    static final String V = "community:villages", R = "raiders:pond", KIDS = "community:template-kids";
    final int[] day = {100};
    Population pop;

    /** Never luck, never found out; a roll of 0.99 fails whatever is not sure. */
    static Random fixed(double d) { return new Random() { @Override public double nextDouble() { return d; } }; }

    @BeforeEach
    void setUp() {
        Diplomacy.st = new Diplomacy.State();
        Diplomacy.clock = () -> day[0];
        Diplomacy.us = () -> 100;
        Reputation.values.clear(); Reputation.pairs.clear(); Reputation.ledger.clear();
        for (String f : new String[]{V, R, KIDS}) {
            Diplomacy.FactionSystem s = new Diplomacy.FactionSystem();
            s.government = f.equals(R) ? "strongman" : "assembly";
            s.jobs.put("dependants", 30.0); s.jobs.put("fighters", 10.0); s.jobs.put("farmers", 40.0); s.jobs.put("healers", 5.0); s.jobs.put("unskilled", 15.0);
            Diplomacy.st.systems.put(f, s);
            Diplomacy.st.heads.put(f, 500.0);
        }
        pop = plugin.roster.pop;
        pop.groups.clear(); pop.laws.clear(); pop.people.clear(); pop.schemes.clear();
        pop.government = "assembly";
        Joining.door = () -> true;
    }

    @AfterEach
    void after() { Joining.door = () -> false; Travel.map = null; Travel.scene.clear(); }

    private static Character able(double rhetorics) { Character c = Character.sample("Lover"); c.base[Rules.L] = 0; c.points[Rules.skillIndex("Rhetorics")] = rhetorics; return c; }

    private Dears.Dear one(Character c, String f, String job, int liking) { Dears.Dear d = Dears.make(c, f, "Telč", job, false, new Random(5)); d.liking = liking; return d; }

    @Test
    void whoeverHeMeetsIsAGrownPersonWithANameAndAnOpinion() {
        Character c = able(0);
        for (int i = 0; i < 300; i++) {
            Dears.Dear d = Dears.make(c, i % 2 == 0 ? V : R, "Telč", "farmers", i % 7 == 0, new Random(i));
            assertTrue(d.age >= Dears.GROWN, "grown people only");
            assertTrue(d.name.contains(" ") && Dears.TASTES.containsKey(d.taste));
            assertTrue(d.liking >= -Dears.LIKES && d.liking < Dears.LIKES, "an acquaintance at first");
        }
        assertEquals(300, c.dears.stream().map(d -> d.name).distinct().count(), "nobody twice");
        assertFalse(Dears.grown(KIDS));
        assertFalse(Dears.grown("creature:myvalove"), "nor beasts that talk");
        Dears.Dear t = Dears.make(c, "traders", "", "traders", false, new Random(1)), v = Dears.make(c, "community:telc", "Telč", "healers", false, new Random(2));
        assertEquals(t.name + ", a travelling trader, met on the road", Dears.who(t));
        assertEquals(v.name + ", a healer of " + Dears.folk("community:telc"), Dears.who(v), "the town said once");
        assertFalse(Dears.folk("raiders:cellar").contains("("));
        Reputation.MORE.add(new Reputation.Faction("x:u", "the Union's patrol: androids and a guard robot (papers)"));
        assertEquals("the Union", Dears.folk("x:u"));
        Reputation.MORE.removeIf(f -> f.key().equals("x:u"));
        List<Ui.Btn> b = new ArrayList<>();
        PlayerMock p = player();
        Dears.button(plugin, p, KIDS, "Třešť", x -> { }, b);
        assertTrue(b.isEmpty(), "children are courted by nobody");
        Dears.button(plugin, p, V, "Telč", x -> { }, b);
        assertEquals(1, b.size());
        Reputation.values.put(V, -90);
        Dears.page(plugin, p, V, "Telč", x -> { });
        assertTrue(page().text().contains("shoot at you on sight") && page().buttons().stream().noneMatch(q -> q.label().startsWith("Get to know")), page().text());
    }

    @Test
    void theNamesFollowTheirPeoplesGrammar() {
        assertEquals("Nováková", Dears.hers("cs", "Novák"));
        assertEquals("Černá", Dears.hers("cs", "Černý"));
        assertEquals("Procházková", Dears.hers("cs", "Procházka"));
        assertEquals("Hájková", Dears.hers("cs", "Hájek"));
        assertEquals("Němcová", Dears.hers("cs", "Němec"));
        assertEquals("Vaňková", Dears.hers("cs", "Vaněk"));
        assertEquals("Krejčí", Dears.hers("cs", "Krejčí"));
        assertEquals("Kamińska", Dears.hers("pl", "Kamiński"));
        assertEquals("Ivanova", Dears.hers("ru", "Ivanov"));
        assertEquals("Gruber", Dears.hers("de", "Gruber"));
        assertEquals("cs", Dears.people("raiders:d1"));
        assertEquals("de", Dears.people("army:union-alps"));
        assertEquals("sk", Dears.people("community:bratislava"));
        assertEquals("ru", Dears.people("army:russia-pl"));
        assertEquals("hu", Dears.people("army:hungary-hu"));
        for (var e : Dears.NAMES.names.entrySet()) for (String k : List.of("m", "f", "s")) assertTrue(e.getValue().get(k).size() >= 14, e.getKey() + " " + k);
    }

    @Test
    void sixGoodEveningsAWeekApartAndSheIsInLove() {
        Character c = able(300);
        Dears.Dear d = one(c, V, "farmers", 0);
        String[] stages = {"an acquaintance", "likes you", "likes you", "fond of you", "fond of you", "in love with you"};
        for (int i = 0; i < 6; i++) {
            assertTrue(Dears.court(c, d, fixed(0.99)).get(0).startsWith("A good evening"));
            assertEquals(stages[i], Dears.stage(d), "after " + (i + 1));
            assertTrue(Dears.court(c, d, fixed(0)).get(0).startsWith("!"), "once a week");
            day[0] += 7;
        }
        assertEquals(0, Standing.own(c, V, false), "her people like him no better");
        Character bad = able(0);
        Dears.Dear e = one(bad, V, "farmers", 0);
        Dears.court(bad, e, fixed(0.99));
        assertEquals(-Dears.LOSS, e.liking);
        assertEquals(50, Dears.need(e), 1e-9);
        e.liking = 20;
        Reputation.values.put(V, 40);
        assertEquals(55, Dears.need(e), 1e-9, "65 less a quarter of what her people think of us");
        Reputation.values.put(V, -90);
        assertFalse(Dears.not(e).isEmpty(), "shot at on sight");
    }

    @Test
    void unseenForAMonthTheyForget() {
        Character c = able(0);
        Dears.Dear d = one(c, V, "farmers", 85);
        d.inside = true;
        day[0] += 36;
        assertEquals(85, Dears.of(c).get(0).liking);
        day[0] += 8;
        assertEquals(75, Dears.of(c).get(0).liking, "two weeks over the month");
        assertEquals(75, Dears.of(c).get(0).liking, "not twice for the same weeks");
        assertFalse(d.inside);
        day[0] += 700;
        assertEquals(0, Dears.of(c).get(0).liking, "forgotten, not hated");
    }

    @Test
    void eachTradeGivesWhatItsWorkLets() {
        Character c = able(300);
        List<ItemStack> got = new ArrayList<>();
        for (var e : Dears.GOODS.entrySet()) for (var g : e.getValue().entrySet()) {
            Object[] row = Chests.row(g.getKey());
            assertNotNull(row, g.getKey());
            assertTrue(!row[0].equals("Food") || (int) row[1] >= 3, "nobody gives him food that kills: " + g.getKey());
        }
        for (var t : Dears.TASTES.values()) for (String s : t) assertNotNull(Chests.row(s), s);
        Dears.Dear h = one(c, V, "healers", 45);
        assertTrue(Dears.ask(c, h, "goods", fixed(0.99), got::add, null, null).get(0).startsWith("!"), "not fond enough");
        h.liking = 50;
        Dears.ask(c, h, "goods", fixed(0.99), got::add, null, null);
        assertEquals(1, got.size());
        assertEquals(45, h.liking, "it costs a little of it");
        h.liking = 60;
        assertTrue(Dears.ask(c, h, "goods", fixed(0.99), got::add, null, null).get(0).startsWith("!"), "once a week");
        Dears.Dear g = one(c, R, "fighters", 60);
        Dears.ask(c, g, "away", fixed(0.99), got::add, null, null);
        assertEquals(Dears.AWAY, Dears.away(c, R, false));
        assertEquals(0, Dears.away(c, V, false));
        assertEquals(Dears.AWAY, Dears.away(c, R, true));
        assertEquals(0, Dears.away(c, R, true), "once");
        Dears.Dear t = one(c, V, "traders", 60);
        assertEquals(15, Dears.market(c, "traders", "Telč"), "whoever's kind the market is, the town is hers");
        assertEquals(0, Dears.market(c, V, "Třebíč"));
        assertEquals(15, Dears.market(c, V, null), "her party on the road");
        t.held = true;
        assertEquals(0, Dears.market(c, V, "Telč"));
    }

    @Test
    void whoeverLeadsATradeCarriesIt() {
        Character c = able(300);
        Dears.Dear d = Dears.make(c, V, "Telč", "farmers", true, new Random(1));
        d.liking = 70;
        double was = Abroad.standing(V, "farmers", US);
        Dears.ask(c, d, "speak", fixed(0.99), x -> { }, null, null);
        assertEquals(was + Dears.SPEAKS, Abroad.standing(V, "farmers", US), 1e-9);
        assertEquals(was, Abroad.standing(V, "fighters", US), 1e-9, "only his own");
        day[0] += 7;
        Dears.ask(c, d, "turn", fixed(0.99), x -> { }, null, null);
        assertEquals(-Dears.TURNS, Abroad.loyalty(V, "farmers"), 1e-9);
        assertEquals(3 * Dears.FOUND, Dears.risk(d, "turn"), 1e-9);
        Diplomacy.st.heads.put(V, 120.0);
        assertEquals(2 * Dears.FOUND, Dears.risk(d, "speak"), 1e-9, "where all know each other");
    }

    @Test
    void foundOutHerOwnPeopleHoldHer() {
        Character c = able(300);
        Dears.Dear d = one(c, V, "healers", 90);
        d.inside = true;
        List<String> r = Dears.ask(c, d, "goods", fixed(0), x -> { }, null, null);
        assertTrue(d.held, r.toString());
        assertFalse(d.inside);
        assertEquals(Dears.CAUGHT, Reputation.raw(V));
        assertFalse(Dears.not(d).isEmpty());
        int was = d.liking;
        Dears.freed(d);
        assertFalse(d.held);
        assertEquals(Math.min(100, was + Dears.FREED), d.liking);
        List<String> l = Dears.leave(c, d);
        assertEquals(Dears.LEFT, d.liking);
        assertEquals(2, l.size(), "and tells them");
        assertEquals(Dears.CAUGHT - Dears.ASKED, Reputation.raw(V));
    }

    @Test
    void theOtherOneInTheSameTownHearsOfIt() {
        Character c = able(300);
        Dears.Dear a = one(c, V, "farmers", 85), b = Dears.make(c, V, "Telč", "healers", false, new Random(9)), far = Dears.make(c, V, "Třebíč", "healers", false, new Random(10));
        a.inside = true;
        far.liking = 85;
        b.liking = 0;
        Dears.court(c, b, fixed(0.4));
        assertEquals(70, a.liking);
        assertFalse(a.inside);
        assertEquals(85, far.liking);
    }

    @Test
    void herEyesAreTheAgentASchemeNeeds() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        c.name = "Lover";
        c.base[Rules.L] = 0;
        Dears.Dear d = one(c, R, "fighters", 90);
        assertFalse(Diplomacy.agentsIn(US, R));
        d.inside = true;
        assertTrue(Diplomacy.agentsIn(US, R));
        assertFalse(Diplomacy.agentsIn(US, V));
        Menus.schemeForm(p, false, "incite", R, "fighters");
        assertFalse(page().text().contains("An agent placed inside them"), "nothing to tick");
        page().click("Start it", "a", 0f);
        assertEquals(1, pop.schemes.size(), said(p));
        Society.Scheme s = pop.schemes.get(0);
        assertTrue(s.placed);
        assertEquals(1, s.agents, "she is one");
        plugin.found(s);
        assertTrue(d.held, "the scheme found out, she with it");
        assertEquals(0, s.agents);
        assertFalse(Diplomacy.agentsIn(US, R));
    }

    @Test
    void sheComesToLiveWithUs() {
        Character c = able(300);
        Dears.Dear d = one(c, R, "healers", 90);
        pop.laws.put(Joining.COMING, "closed");
        assertTrue(Dears.home(pop, d).get(0).startsWith("! your own law"));
        pop.laws.clear();
        Dears.home(pop, d);
        assertTrue(d.home);
        assertNotNull(pop.person(d.name));
        assertEquals("From " + Diplomacy.name(R), pop.person(d.name).group);
        assertEquals(Joining.AGAINST_HAND, Reputation.raw(R), "their law forbids it");
        day[0] += 400;
        assertEquals(90, Dears.of(c).get(0).liking, "at home nobody is forgotten");
    }

    @Test
    void theCharmOf0346BecomesSomebody() {
        Character c = able(0);
        c.charms.put(V, 15);
        c.charms.put(R, -4);
        c.charms.put(KIDS, 20);
        c.charmDay.put(V, 90);
        assertEquals(1, Dears.of(c).size(), "whoever liked him; no child");
        assertEquals(60, c.dears.get(0).liking);
        assertTrue(c.charms.isEmpty() && c.charmDay.isEmpty());
        Character same = Store.fromJson(Store.GSON.toJson(c));
        assertEquals(c.dears.get(0).name, same.dears.get(0).name, "saved with him");
        assertEquals(60, same.dears.get(0).liking);
    }

    @Test
    void thePagesFromTheFirstWordToTheBase() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        c.points[Rules.skillIndex("Rhetorics")] += 300;
        Dears.page(plugin, p, V, "Telč", x -> { });
        click("Get to know a healer");
        Dears.Dear d = c.dears.get(0);
        assertEquals("healers", d.job);
        String t = page().text();
        assertTrue(t.contains(d.name) && t.contains("Find me something") && t.contains("Be my eyes there"), "what is not yet, with the reason: " + t);
        for (int i = 0; i < 6; i++) { d.liking = Math.max(d.liking, 15 * i); click("An evening with"); assertTrue(page().text().contains("the next in 7 days"), page().text()); day[0] += 7; Dears.person(plugin, p, d, x -> Dears.page(plugin, x, V, "Telč", y -> { })); }
        assertTrue(d.liking >= Dears.LOVES, d.liking + "");
        click("How is it among your people?");
        assertTrue(page().text().contains("government: assembly"));
        Dears.person(plugin, p, d, x -> Dears.page(plugin, x, V, "Telč", y -> { }));
        click("Meet whoever leads your healers");
        assertTrue(c.dears.get(1).head && page().text().contains("who leads the healers"), page().text());
        Dears.person(plugin, p, d, x -> Dears.page(plugin, x, V, "Telč", y -> { }));
        click("Stay, and be my eyes there");
        assertTrue(d.inside);
        click("Come and live with us");
        assertTrue(d.home && pop.person(d.name) != null);
        assertFalse(page().text().contains("lives with you"), "at home, not in Telč");
        Dears.all(plugin, p);
        assertTrue(page().text().contains(d.name) && page().text().contains("lives with you"));
        p.setOp(true);
        Dears.gm(p, new Menus.Who("Lover", c, p, p));
        assertTrue(page().text().contains(d.name));
        click(c.dears.get(1).name);
        click("Keep", "n", "Marie Tichá", "t", "Telč", "l", 55f, "h", false, "x", false);
        assertEquals("Marie Tichá", c.dears.get(1).name);
        assertEquals(55, c.dears.get(1).liking);
        click("Marie Tichá");
        click("Keep", "n", "Marie Tichá", "t", "", "l", 55f, "h", false, "x", true);
        assertEquals(1, c.dears.size(), "dead");
    }

    @Test
    void onTheRoadWhoeverSpeaksForThem() {
        PlayerMock p = player();
        Reputation.values.put(R, 60);
        Travel.use(WorldMapTest.fixture());
        Travel.here("Roadside");
        WorldMap.Kind k = new WorldMap.Kind(R, "the Pond raiders", 1, 1, 0, new double[]{1, 1, 1, 1}, "talk", 6, 0, 30, 6);
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(k, "talk", 6), true));
        Travel.menu(plugin, p);
        click("Somebody of theirs");
        click("Get to know the one who speaks for them");
        Dears.Dear d = plugin.character(p).dears.get(0);
        assertEquals("fighters", d.job);
        assertEquals("", d.town);
        Travel.menu(plugin, p);
        click("Somebody of theirs (you know 1)");
        assertTrue(page().text().contains("one new face a day"));
        click(d.name);
        assertTrue(page().text().contains("Look away when I come"));
    }
}
