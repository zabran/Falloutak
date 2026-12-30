package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static cz.lollywood.falloutak.Diplomacy.US;
import static org.junit.jupiter.api.Assertions.*;

/** TODO 267, THE STATE (the 249th, Marek 12-29): communities as its groups with groups of their own ({@link Realm}). */
class RealmTest extends MockGame {
    static final String T = "community:telc", V = "community:villages";
    static final Random NOW = new Random() { @Override public double nextDouble() { return 0; } }, NEVER = new Random() { @Override public double nextDouble() { return 0.999; } };
    final int[] day = {100};

    @BeforeEach
    void setUp() {
        Diplomacy.st = new Diplomacy.State();
        Diplomacy.clock = () -> day[0];
        Diplomacy.us = () -> 400;
        Reputation.values.clear(); Reputation.pairs.clear(); Reputation.ledger.clear();
        for (String f : List.of(T, V)) {
            Diplomacy.FactionSystem s = new Diplomacy.FactionSystem();
            s.government = "assembly";
            s.jobs.put("dependants", 25.0); s.jobs.put("fighters", 5.0); s.jobs.put("farmers", 60.0); s.jobs.put("traders", 10.0);
            Diplomacy.st.systems.put(f, s);
            Diplomacy.st.heads.put(f, 200.0);
        }
        assertFalse(Realm.found("the Czech Republic").startsWith("!"));
    }

    @AfterEach
    void gone() { Diplomacy.st = new Diplomacy.State(); }

    @Test
    void theHarderTheWayInTheLessTheyObey() {
        assertTrue(Realm.found("another").startsWith("!"), "one state");
        assertEquals("they like us 0 of 60", Realm.shut(T, "reputation", 0));
        Reputation.values.put(T, 70);
        assertEquals("", Realm.shut(T, "reputation", 0));
        assertTrue(Realm.sum(T, 100, 0, 0, true) > Realm.sum(V, 100, 0, 0, true), "who likes us is easier to talk round");
        assertEquals(Diplomacy.acceptance(US, V, "alliance", true, 0, 20) - Realm.GIVE, Realm.sum(V, 100, 0, 0, true), 1e-9, "the sum of every proposal, never one of its own");
        assertEquals("", Realm.shut(T, "diplomacy", 100));
        Reputation.values.put(V, -40);
        Diplomacy.us = () -> 10;
        assertTrue(Realm.shut(V, "diplomacy", 0).startsWith("they would refuse"));
        Diplomacy.us = () -> 400;
        Reputation.values.remove(V);
        double before = Realm.WAYS.get("reputation").control();
        for (Realm.WayIn w : Realm.WAYS.values()) { assertTrue(w.control() <= before, "less control the harder the way"); before = w.control(); }
        assertTrue(Realm.threat(T, 300) > Realm.threat(T, 0), "a bluff");
        List<String> out = Realm.join(T, "reputation");
        assertTrue(out.get(0).contains("joins the Czech Republic"), out.toString());
        assertEquals("it is in it", Realm.shut(T, "threat", 300));
        assertTrue(Realm.mood(T) > 0);
        Realm.join(V, "force");
        assertEquals(-40, Realm.loyalty(V, "farmers"), 1e-9);
        assertEquals(-50, Realm.loyalty(V, "fighters"), 1e-9, "the armed worst");
        assertTrue(Reputation.of(V) <= -40);
        assertEquals(0, Abroad.loyalty(V, "farmers"), 1e-9, "what they think of their own leader is another thing");
    }

    /** 06b §6: a law changes at most once a month; §5: a strongman's realm falls apart with him. */
    @Test
    void aLawStandsAMonthAndAStrongmansStateFallsApart() {
        Realm.join(T, "reputation");
        assertFalse(Realm.enact("tax", "a third").startsWith("!"));
        assertFalse(Realm.enact("tax", "none").startsWith("!"), "the first day of a state every law as they like");
        day[0] += 2;
        assertTrue(Realm.enact("tax", "a tenth").startsWith("!"), "then once a month");
        day[0] += 30;
        assertFalse(Realm.enact("tax", "a tenth").startsWith("!"));
        assertTrue(Realm.enact("tax", "a third").startsWith("!"), "not twice in a month");
        assertFalse(Realm.enact("courts", "one law").startsWith("!"), "another law may");
        for (int i = 0; i < 2; i++) for (String s : Realm.LAWS.get("granary")) assertFalse(Realm.enact("granary", s).startsWith("!"), "the granary is an order of the day");
        day[0] += 30;
        assertFalse(Realm.enact("tax", "none").startsWith("!"));
        Population pop = new Population();
        double before = Realm.mood(T);
        pop.government = "council";
        Abroad.leaderGone(US, pop, day[0] * 24.0);
        assertEquals(before, Realm.mood(T), 1e-9, "a council goes on");
        pop.government = "strongman";
        Abroad.leaderGone(US, pop, day[0] * 24.0);
        assertEquals(before - 30, Realm.mood(T), 1e-9);
    }

    /** *"The unhappy people can only pay less if you do not have proper tax system in place"*. */
    @Test
    void underControlEverybodyPaysBeyondItOnlyTheWilling() {
        Realm.join(T, "reputation"); Realm.join(V, "force");
        Realm.Member t = Realm.member(T), v = Realm.member(V);
        assertEquals(0, Realm.tax(t), "no tax yet");
        Realm.st().laws.put("tax", "a fifth");
        assertTrue(Realm.mood(V) < -20);
        v.control = 0;
        assertEquals(0, Realm.paid(v), 1e-9);
        v.control = 100;
        assertEquals(1, Realm.paid(v), 1e-9, "the angriest pay all where the state reaches");
        assertEquals((int) Math.round(200 * 21 * 0.2), Realm.tax(v));
        v.control = 40;
        assertEquals(0.4, Realm.paid(v), 1e-9);
        t.control = 0;
        assertTrue(Realm.paid(t) >= 0.5, "who does not hate it pays at least half");
        Realm.st().laws.put("money", "the state's money");
        assertEquals(0.5, Realm.paid(v), 1e-9, "its own money is easier to count");
        Realm.st().laws.put("service", "one in ten");
        v.control = 100;
        assertEquals(20, Realm.levy(v));
        assertTrue(Diplomacy.strength(US) > 400, "their levy beside ours");
        Realm.st().laws.put("granary", "the state feeds the hungry");
        assertTrue(Realm.tax(v) < 840, "the granary eats some of it");
    }

    @Test
    void theLawsAreJudgedByWhatOneIs() {
        Realm.join(T, "diplomacy");
        double farmers = Realm.loyalty(T, "farmers"), traders = Realm.loyalty(T, "traders");
        assertEquals(1, Diplomacy.tollShare(T), 1e-9);
        Realm.st().laws.put("roads", "free within the state");
        assertEquals(farmers, Realm.loyalty(T, "farmers"), 1e-9);
        assertEquals(traders + 12, Realm.loyalty(T, "traders"), 1e-9);
        assertEquals(0, Diplomacy.tollShare(T), 1e-9, "no toll within the state");
        assertEquals(12, Realm.ours("trade"));
        assertEquals(0, Realm.ours(""));
        for (List<String> options : Realm.LAWS.values()) for (String o : options) assertNotNull(RealmMenus.hint(o));
        java.util.Set<String> known = new java.util.HashSet<>();
        Realm.LAWS.values().forEach(known::addAll);
        assertTrue(known.containsAll(Realm.VIEWS.keySet()), "a view of a law there is");
        for (List<String> l : Realm.LAWS.values()) assertFalse(Realm.VIEWS.containsKey(l.get(0)), "nobody minds what was: " + l.get(0));
    }

    /** *"Their local goverment/leader can also be changed afterwards, but it will not be liked."* */
    @Test
    void anotherGovernmentIsNotLiked() {
        Realm.join(T, "reputation"); Realm.join(V, "reputation");
        double t = Realm.loyalty(T, "farmers"), v = Realm.loyalty(V, "farmers"), control = Realm.member(T).control;
        String out = String.join(" ", Realm.impose(T, "appointed", "Kit"));
        assertTrue(out.contains("from assembly to appointed") && out.contains("Kit over it"), out);
        assertEquals("appointed", Diplomacy.st.systems.get(T).government);
        assertEquals(t - 40, Realm.loyalty(T, "farmers"), 1e-9);
        assertEquals(v - 5, Realm.loyalty(V, "farmers"), 1e-9, "the others fear for theirs");
        assertEquals(control - 20, Realm.member(T).control, 1e-9);
        assertFalse(Realm.impose(V, "", "Kit").get(0).startsWith("!"), "one may hold several governments");
    }

    /** *"Leaving means rebelion, so you can remove their goverment by force without another penalities."* */
    @Test
    void leavingIsARebellionAndOnePutDownLosesItsGovernment() {
        Realm.join(V, "force");
        Realm.st().laws.put("tax", "a third");
        Realm.Member v = Realm.member(V);
        assertTrue(Realm.mood(V) <= -50);
        assertTrue(String.join(" ", Realm.month(0, NEVER)).contains("grumbles"));
        assertFalse(v.rebel);
        assertTrue(String.join(" ", Realm.month(0, NOW)).contains("a rebellion"));
        assertTrue(v.rebel);
        assertEquals(0, Realm.tax(v));
        assertEquals(0, Realm.levy(v));
        assertTrue(Realm.impose(V, "appointed", "").get(0).startsWith("!"), "first it must be beaten");
        double odds = Realm.odds(V);
        Realm.st().laws.put("arms", "the army's alone");
        assertTrue(Realm.odds(V) > odds, "arms in the army's hands");
        assertTrue(Realm.ends(V, true).contains("is beaten and stays"));
        double after = Realm.loyalty(V, "farmers");
        assertTrue(after > -40, "what drove them out is fought out");
        double control = v.control;
        assertTrue(Realm.impose(V, "appointed", "Kit").get(0).contains("nobody may complain"));
        assertEquals(after, Realm.loyalty(V, "farmers"), 1e-9, "no further penalty");
        assertEquals(control, v.control, 1e-9);
        day[0] += Realm.FALLEN_DAYS + 1;
        Realm.impose(V, "council", "");
        assertTrue(Realm.loyalty(V, "farmers") < after, "later it is a wrong again");
        v.rebel = true;
        assertTrue(Realm.ends(V, false).contains("is gone"));
        assertNull(Realm.member(V));
    }

    @Test
    void theControlGrowsWhereTheMarshalIs() {
        Realm.join(T, "diplomacy");
        Realm.Member t = Realm.member(T);
        double g = Realm.grows(t, 100, 0);
        Realm.st().marshalAt = T;
        assertEquals(g + 5, Realm.grows(t, 100, 0), 1e-9);
        assertTrue(Realm.grows(t, 100, 200) < Realm.grows(t, 100, 0), "far is slow");
        Realm.st().laws.put("courts", "one law");
        assertEquals(g + 6, Realm.grows(t, 100, 0), 1e-9);
        for (int i = 0; i < 40; i++) Realm.month(100, NEVER);
        assertEquals(100, t.control, 1e-9);
    }

    @Test
    void itsPagesOpen() {
        var p = player(0.5, 0.5, true);
        Reputation.values.put(T, 70);
        RealmMenus.page(p);
        click("Take a community in");
        RealmMenus.ways(p, T);
        click("By reputation");
        assertNotNull(Realm.member(T));
        RealmMenus.member(p, T);
        click("Another government");
        RealmMenus.page(p);
        click("Law of the state: tax");
        Diplomacy.st.realm.members.get(0).rebel = true;
        RealmMenus.member(p, T);
        click("GM: the rising is BEATEN");
        assertFalse(Realm.member(T).rebel);
    }
}
