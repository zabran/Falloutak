package cz.lollywood.falloutak;

import org.bukkit.Material;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** TODO 136, opening locks (the 68th-70th): the key, the code, the pick, the crowbar, the powered blade. */
class LocksTest extends MockGame {
    @BeforeEach
    void none() throws Exception { Locks.st = new Locks.St(); Locks.file = null; Travel.use(WorldMapTest.fixture()); Travel.scene.clear(); }

    @AfterEach
    void off() { Locks.st = new Locks.St(); Travel.map = null; Travel.file = null; Travel.scene.clear(); }

    private static Locks.Box box(Locks.Lock k, boolean safe) { Locks.Box b = new Locks.Box(); b.id = 1; b.lock = k.key; b.safe = safe; b.seed = 7; b.sector = 5; Locks.st.boxes.add(b); return b; }

    /** The lowest roll; a miss that does no harm (the second dice low); a miss and a fumble (both high). */
    static final Random LOW = new Random() { @Override public int nextInt(int n) { return 0; } }, FUMBLE = new Random() { @Override public int nextInt(int n) { return n - 1; } };

    private static Random miss() { return new Random() { int k; @Override public int nextInt(int n) { return k++ % 2 == 0 ? n - 1 : 0; } }; }

    private static Character man(String name) { Character c = Character.sample(name); c.name = name; return c; }

    @Test
    void theHousesOfATownHideThemNowAndThen() {
        Random r = new Random(3);
        int n = 0, safes = 0;
        Map<String, Integer> locks = new HashMap<>();
        for (int k = 0; k < 4000; k++) for (Locks.Box b : Locks.find(9, 40, 0.5, 1, r)) { n++; if (b.safe) safes++; else locks.merge(b.lock, 1, Integer::sum); }
        assertEquals(4000 * 40 * 0.5 * Locks.RATE, n, 60, "one in a hundred hours on full ground");
        assertEquals(Locks.SAFES, safes / (double) n, 0.02);
        double c = n - safes;
        assertEquals(0.2, locks.get("wafer") / c, 0.04);
        assertEquals(0.1, locks.get("electronic") / c, 0.03);
        assertEquals(0.7, locks.get("double-bit") / c, 0.04);
        assertTrue(Locks.find(9, 1000, 0, 1, r).isEmpty() && Locks.find(9, 1000, 1, 0, r).isEmpty(), "no houses, or all searched");
        assertEquals(n, Locks.here(9).size());
        assertEquals(n, Locks.known().size());
        assertEquals("", Locks.told(List.of()));
    }

    @Test
    void whatPeopleHadAtHome() {
        Map<String, Integer> seen = new HashMap<>();
        double guns = 0;
        for (int k = 0; k < 5000; k++) {
            Locks.Box b = new Locks.Box(); b.seed = k * 7919L;
            List<Locks.Gun> l = Locks.guns(b);
            assertEquals(l, Locks.guns(b), "the same each time it is looked at");
            guns += l.size();
            for (Locks.Gun g : l) { seen.merge(g.name(), 1, Integer::sum); assertTrue(g.cond() >= 60 && g.cond() <= 95 && g.rounds() >= 5); }
        }
        assertEquals(1.6, guns / 5000, 0.05);
        assertTrue(seen.get("9mm pistol") > seen.get("Hunting rifle") && seen.get("Hunting rifle") > seen.get("Pump shotgun"));
        for (String n : Locks.GUNS.keySet()) { assertTrue(Battle.GEAR.containsKey(n), n); assertTrue(Production.DESIGNS.values().stream().anyMatch(d -> d.name.equals(n)), n + " has a design"); }
        assertNotNull(Locks.load(Battle.GEAR.get("Hunting rifle")));
        Locks.Box safe = new Locks.Box(); safe.safe = true; safe.seed = 5;
        int n = Locks.guns(safe).size();
        assertTrue(n >= 10 && n <= 20);
        assertTrue(Locks.loot(safe).size() > n, "and their rounds");
    }

    @Test
    void theWaysIn() {
        Character tom = man("Tom"), eda = man("Eda"), ota = man("Ota"), jan = man("Jan");
        Locks.Box b = box(Locks.Lock.DOUBLE_BIT, false);
        assertEquals("", Locks.pick(b, tom, 125, 1, miss()), "sure at the need");
        assertTrue(Locks.pick(b, tom, 200, 1, LOW).startsWith("! Tom has tried it today"));
        assertTrue(Locks.pick(b, tom, 60, 2, miss()).startsWith("The lock does not give. (Sneak 60 of 125"));
        assertEquals("", Locks.pick(b, eda, 60, 2, LOW), "less than the need: its share of it");
        assertTrue(Locks.force(b, ota, 60, false, 2, LOW).startsWith("! a crowbar"));
        assertEquals("", Locks.force(b, ota, 60, true, 2, miss()));
        assertTrue(Locks.cut(b, jan, 60, false, 2, LOW).startsWith("! a powered blade"));
        assertTrue(Locks.guess(b).startsWith("!"), "no dial, no code");
        Locks.Box safe = box(Locks.Lock.DIAL, true);
        assertTrue(Locks.force(safe, ota, 200, true, 5, LOW).startsWith("! a safe"));
        assertEquals("", Locks.cut(safe, jan, 50, true, 5, miss()));
        assertTrue(Locks.pick(box(Locks.Lock.ELECTRONIC, false), tom, 300, 1, LOW).startsWith("! no pick"));
        assertTrue(Locks.bar("Hand tools") && Locks.bar("Sledgehammer") && !Locks.bar("Club") && !Locks.bar("Bandage"));
        assertTrue(Locks.blade("Ripper") && !Locks.blade("Machete"));
        assertTrue(Battle.GEAR.containsKey("Ripper") && Battle.GEAR.containsKey("Cutter laser"));
    }

    @Test
    void theLessCompetentTheWorse() {
        Character tom = man("Tom");
        Locks.Box b = box(Locks.Lock.CYLINDER, false);
        assertTrue(Locks.pick(b, tom, 10, 1, FUMBLE).startsWith("The pick snaps"));
        assertTrue(b.jammed);
        assertTrue(Locks.pick(b, tom, 200, 2, LOW).startsWith("! a pick is broken off"));
        for (int k = 0; k < 60; k++) { b.searched = false; b.seed = k; assertNotEquals("", Locks.search(b, tom, 100, miss()), "its key turns no more"); }
        double pain = tom.survival.getOrDefault(Rules.Stat.PAIN, 0.0);
        assertTrue(Locks.force(b, tom, 5, true, 3, FUMBLE).contains("Pain +"));
        assertTrue(tom.survival.get(Rules.Stat.PAIN) > pain);
        assertTrue(Locks.cut(b, tom, 5, true, 4, FUMBLE).contains("Pain +"));
        assertEquals("", Locks.force(b, tom, 50, true, 5, miss()), "the crowbar still opens it");
    }

    @Test
    void theKeyOrTheirBirthdays() {
        Character man = man("Tom");
        int keys = 0, dates = 0, papers = 0;
        for (int k = 0; k < 4000; k++) {
            Locks.Box b = new Locks.Box(); b.lock = "dial"; b.safe = true; b.seed = k * 104729L;
            assertTrue(Locks.guess(b).startsWith("! whose birthday"));
            String s = Locks.search(b, man, 100, miss());
            assertTrue(Locks.search(b, man, 100, miss()).startsWith("! the house"), "once");
            if (s.isEmpty()) { keys++; continue; }
            assertTrue(b.papers, s);
            papers++;
            if (Locks.guess(b).isEmpty()) dates++;
            assertTrue(Locks.guess(b).startsWith("! you have tried"));
        }
        assertEquals(Locks.KEY / 100, keys / 4000.0, 0.03);
        assertEquals(Locks.DATE / 100, dates / (double) papers, 0.03);
        Locks.Box b = new Locks.Box(); b.lock = "cylinder";
        assertEquals("Drawers, tins, behind the pictures: nothing.", Locks.search(b, man, 10, miss()));
        assertFalse(b.papers);
    }

    @Test
    void thePageOpensItAndGivesWhatIsInIt() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        c.created = true; c.name = "Tom";
        c.points[Rules.skillIndex("Sneak")] += 150;
        Travel.pi = Double.NaN;   // no road's danger in this test
        Locks.Box b = box(Locks.Lock.DOUBLE_BIT, false);
        Locks.page(plugin, p, b, x -> Menus.actions(x));
        assertTrue(page().text().contains("a double-bit safe lock"), page().text());
        assertTrue(page().button("Pick it") != null && page().button("Force it") != null && page().button("Look for the key") != null);
        assertNull(page().button("Try their birthdays"));
        double t0 = c.hourOfDay();
        click("Pick it");
        assertTrue(Locks.st.boxes.isEmpty(), "open and empty");
        assertEquals(1, (c.hourOfDay() - t0 + 24) % 24, 0.05, "an hour's work");
        assertTrue(java.util.Arrays.stream(p.getInventory().getContents()).anyMatch(i -> i != null && Items.made(Items.id(i)) != null && Locks.GUNS.containsKey(Items.made(Items.id(i)).name)));
    }

    @Test
    void aLockOnAChest() {
        PlayerMock p = player();
        org.bukkit.block.Block at = world.getBlockAt(2, 4, 2);
        at.setType(Material.CHEST);
        assertTrue(plugin.chests.lock(at, "nonsense").startsWith("! a lock"));
        assertEquals("the chest is shut by a cylinder lock", plugin.chests.lock(at, "cylinder"));
        String key = Chests.key(at.getLocation());
        Locks.Box b = Locks.ofChest(key, "cylinder");
        assertSame(b, Locks.ofChest(key, "cylinder"));
        assertTrue(Locks.here(-1).isEmpty(), "a chest is no house's cabinet");
        assertTrue(Locks.done(plugin, p, b, "", 75, "picked").startsWith("It is open."));
        assertEquals("", plugin.chests.store.chests.get(key).lock);
        plugin.chests.lock(at, "dial");
        assertEquals("the chest is open", plugin.chests.lock(at, "off"));
        plugin.chests.store.chests.clear();
    }
}
