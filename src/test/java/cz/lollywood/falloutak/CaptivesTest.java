package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 14, captives (RULED 11-28, Marek: *"needs to be guarded, fed and healed. Can be nogotiated to join. Can be ransomed or sold as
 * slave. Can be used as slave worker (but still needs to be guarded). Can be harvested for organs or blood."*; the guard's skills:
 * *"survival for watch, leadership to use them correctly, with max of 100%"*). The numbers EXAMPLE.
 */
class CaptivesTest extends MockGame {

    /** A Random whose doubles come from a script (the escape rolls). */
    private static final class Seq extends Random {
        private final double[] v;
        private int i;
        Seq(double... v) { this.v = v; }
        @Override public double nextDouble() { return v[Math.min(i++, v.length - 1)]; }
    }

    private static Population.Person guard(Population pop, String name, String group) {
        Population.Person g = new Population.Person();
        g.name = name;
        g.group = group;
        g.activity = Captives.GUARDING;
        pop.people.add(g);
        return g;
    }

    @Test
    void theWatchsNumbers() {
        assertEquals(1, Captives.holds(0));
        assertEquals(2, Captives.holds(25));
        assertEquals(3, Captives.holds(74), "1 + Survival / 25, whole");
        assertEquals(0.5, Captives.escape(40, 40), 1e-9, "his Sneak against the guard's Survival, an even match");
        assertEquals(0.2, Captives.escape(20, 80), 1e-9);
        assertEquals(0.25, Captives.slaveShare(0), 1e-9, "25 % with nobody leading them");
        assertEquals(0.5, Captives.slaveShare(100), 1e-9, "+ Leadership / 4 %");
        assertEquals(1, Captives.slaveShare(400), 1e-9, "at most 100 %");
        assertEquals(60, Captives.recruitNeed(1));
        assertEquals(80, Captives.recruitNeed(3));
    }

    @Test
    void takenInAsOneOfTheBasesPeopleOutsideAnyGroup() {
        Population pop = new Population();
        Population.Person a = Captives.take(pop, "Raider", "raider", new int[]{5, 6, 3, 5, 5, 4, 5}, 0, 30, "A+", 100);
        Population.Person b = Captives.take(pop, "Raider", "patrol", null, 12, 30, "", 100);
        assertTrue(a.captive && a.group.isEmpty());
        assertEquals(1, a.hp, "taken at the HP he has, at least 1");
        assertEquals("Raider (2)", b.name, "a free name");
        assertEquals(1, a.loyalty, "a raider's band holds little");
        assertEquals(3, b.loyalty, "a patrol's discipline more");
        assertEquals(2, Captives.of(pop).size());
        assertTrue(pop.groups.isEmpty(), "no group is made for him");
        assertEquals(6, a.a[1]);
        assertEquals(Math.round(Captives.sheet(a).skill("Sneak")), Math.round(Captives.sheet(a).skill("Sneak")));
        assertTrue(Captives.sheet(a).skill("Sneak") > 0, "his own sheet from his attributes");
    }

    @Test
    void talkedRoundAfterAWeekFedAndUnharmed() {
        Population pop = new Population();
        Population.Person p = Captives.take(pop, "Raider", "raider", null, 20, 30, "O-", 1000);
        assertNotNull(Captives.notYet(p, 1100, -1_000_000), "a week first");
        assertNull(Captives.notYet(p, 1000 + Captives.WEEK, -1_000_000));
        assertNotNull(Captives.notYet(p, 1000 + Captives.WEEK, (long) (1050 / 24)), "the base's people went short during his week");
        assertNull(Captives.notYet(p, 1000 + Captives.WEEK, (long) (1000 / 24) - 1), "a short day before he came does not count");
        assertFalse(Captives.talk(p, 59, 1000 + Captives.WEEK).ok(), "Rhetorics 59 against 60: a roll, and it fails");
        assertNotNull(Captives.notYet(p, 1000 + Captives.WEEK + 10, -1_000_000), "a failed try waits a week");
        assertTrue(Captives.talk(p, 60, 1000 + 2 * Captives.WEEK).sure());
        Captives.join(p, "Scavengers");
        assertFalse(p.captive);
        assertEquals("Scavengers", p.group);
        assertEquals(1, pop.members("Scavengers"));
        assertTrue(Captives.of(pop).isEmpty());
    }

    @Test
    void hisBloodAWeekApartAndItHarmsHim() {
        Population pop = new Population();
        Population.Person p = Captives.take(pop, "Raider", "raider", null, 20, 30, "B+", 0);
        assertNull(Captives.bleed(p, 200));
        assertEquals(200, p.since, 1e-9, "harmed: his week before talking starts again");
        assertNotNull(Captives.bleed(p, 300), "a week between bags");
        assertNull(Captives.bleed(p, 200 + Captives.WEEK));
    }

    @Test
    void theUnguardedEscapeEachWeek() {
        Population pop = new Population();
        for (int i = 0; i < 3; i++) Captives.take(pop, "Captive", "raider", null, 20, 30, "", i);
        Captives.Watch none = Captives.watch(pop.people, g -> null);
        assertEquals(0, none.guards());
        assertEquals(3, Captives.week(pop, none, new Seq(0.99)).size(), "with nobody watching they walk out");
        for (int i = 0; i < 3; i++) Captives.take(pop, "Captive", "raider", null, 20, 30, "", i);
        Character sb = Part3Test.of("Human", 5, 5, 5, 5, 5, 5, 5);
        double sv = sb.skill("Survival");
        guard(pop, "Guard", "Guards");
        Captives.Watch one = Captives.watch(pop.people, g -> sb);
        assertEquals(1, one.guards());
        assertEquals(Captives.holds(sv), one.holds());
        assertEquals(sv, one.survival(), 1e-9);
        int free = 3 - one.holds();
        assertTrue(free > 0, "the test is not empty: one guard holds " + one.holds());
        List<Population.Person> gone = Captives.week(pop, one, new Seq(0.0));
        assertEquals(free, gone.size(), "only the ones beyond what the guard holds roll");
        assertEquals(2.0, gone.get(0).since, 1e-9, "the last taken first");
        assertEquals(3 - free, Captives.of(pop).size());
        List<Population.Person> stay = Captives.week(pop, one, new Seq(0.0));
        assertTrue(stay.isEmpty(), "all held now");
        assertEquals(1, Captives.weeksCrossed(160, 170));
        assertEquals(0, Captives.weeksCrossed(170, 200));
        assertEquals(2, Captives.weeksCrossed(100, 400));
    }

    @Test
    void aSlaveWorksAtHisShareOfHisOwnSkill() {
        Population.Person p = Captives.take(new Population(), "Raider", "raider", null, 20, 30, "", 0);
        Character own = Captives.sheet(p);
        Production.Worker w = new Production.Worker("person:" + p.name, p.name, own, Captives.slaveShare(100));
        assertTrue(own.skill("Survival") > 0, "the test is not empty");
        assertEquals(own.skill("Survival") * 0.5, w.skill("Survival"), 1e-9);
        assertEquals(own.skill("Survival"), new Production.Worker("x", "x", own).skill("Survival"), 1e-9, "a free man works at all of it");
        Population pop = plugin.roster.pop;
        pop.people.clear();
        Population.Person s = Captives.take(pop, "Slave", "raider", null, 20, 30, "", 0);
        s.slave = true;
        s.activity = "Idling";
        Production.Worker in = null;
        for (Production.Worker x : plugin.workforce().all()) if (x.id().equals("person:Slave")) in = x;
        assertNotNull(in, "a slave is in the base's workforce");
        assertEquals(0.25, in.share(), 1e-9, "no guard leads him: 25 %");
        s.slave = false;
        for (Production.Worker x : plugin.workforce().all()) assertNotEquals("person:Slave", x.id(), "a bound captive does not work");
        pop.people.clear();
    }

    @Test
    void takenAliveOnTheFieldHeGoesToTheBase() {
        PlayerMock a = server.addPlayer();
        plugin.roster.pop.people.clear();
        Battle.Target t = new Battle.Target("Raider", 30, 5, 2, 0.2, new int[]{5, 6, 3, 5, 5, 4, 5}, 50);
        t.foe = "raider";
        Loot.Body x = new Loot.Body(t, new Random(3));
        x.surrendered = true;
        String r = Loot.takeAlive(plugin, a, x);
        assertTrue(r.contains("a captive"), r);
        List<Population.Person> caps = Captives.of(plugin.roster.pop);
        assertEquals(1, caps.size());
        assertEquals("raider", caps.get(0).from);
        assertEquals(x.blood, caps.get(0).blood);
        assertTrue(Loot.takeAlive(plugin, a, x).startsWith("!"), "taken once");
        plugin.roster.pop.people.clear();
        assertEquals(Map.of("raider", 1, "raider-show", 1, "raider-bow", 1, "raider-melee", 1, "patrol", 3, "trader", 2, "league", 3), Captives.LOYALTY, "every person kind has its loyalty");
        assertEquals(Loot.PEOPLE, Captives.LOYALTY.keySet());
    }

    @Test
    void everyPlayerActionIsAButton() {
        PlayerMock p = player();
        Population pop = plugin.roster.pop;
        pop.people.clear();
        Population.Group g = new Population.Group();
        g.name = "Guards";
        pop.groups.add(g);
        Population.Person gus = new Population.Person();
        gus.name = "Gus";
        gus.group = "Guards";
        gus.activity = "Idling";
        pop.people.add(gus);
        Captives.take(pop, "Raider", "raider", null, 20, 30, "A+", pop.worldHours);
        Menus.actions(p);
        assertEquals("Captives", click("Captives (1)").title());
        click("Set a guard");
        click("Gus (Guards)");
        assertEquals(Captives.GUARDING, gus.activity, "the guard set by a button");
        Ui.Page c = click("Raider");
        assertEquals("Captive Raider", c.title());
        assertNull(c.button("Put him to work (a slave)"));
        assertTrue(c.text().contains("your law on slavery (forbidden) does not permit it"), c.text());   // the 232nd
        assertTrue(c.text().contains("Sell him as a slave: your law forbids it"), c.text());
        pop.laws.put(Joining.SLAVERY, Joining.PERMITTED);
        CaptiveMenus.captive(p, "Raider");
        Ui.Page w = click("Put him to work (a slave)");
        assertTrue(pop.person("Raider").slave);
        assertNotNull(w.button("Take him off work"), w.labels().toString());
        Flesh.Piece bag = Flesh.piece("Medicine", "Blood bag", 1);   // III R2 in the catalogue; into III R1 until 0.334.0
        int bags = plugin.base.count("Medicine", bag.tier(), bag.rarity());
        click("Draw his blood (a bag)");
        assertEquals(bags + 1, plugin.base.count("Medicine", bag.tier(), bag.rarity()), "a Blood bag in the store");
        Ui.Page h = click("Harvest him (he dies)");   // the 213th
        assertNotNull(h.button("Yes"));
        CaptiveMenus.captive(p, "Raider");
        click("Set him free");
        click("Yes");
        assertNull(pop.person("Raider"), "set free by a button");
        pop.people.clear();
        pop.groups.remove(g);
    }
}
