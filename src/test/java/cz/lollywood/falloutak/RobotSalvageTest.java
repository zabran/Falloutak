package cz.lollywood.falloutak;

import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * OPEN 22 (RULED 11-29: *"your ideas are good. Yes, it works."*): a wreck stripped for Salvage of its tier by its mass, its gun and
 * rounds; a stopped one twice that, or taken whole and woken in the base as a Basic Robot (`09h` §4c: power, Computer Science,
 * Engineering). OPEN 21: the kill XP measured by the hunting rifle, a raider still 138.
 */
class RobotSalvageTest extends MockGame {

    private static int count(PlayerMock p, String id) {
        int n = 0;
        for (ItemStack it : p.getInventory().getContents()) if (it != null && id.equals(Items.id(it))) n += it.getAmount();
        return n;
    }

    @Test
    void theSalvageGoesByMassAndTier() {
        assertEquals(2, Machines.salvage(100, false), "a work robot's 100 kg");
        assertEquals(1, Machines.salvage(33, false), "at least one");
        assertEquals(1, Machines.salvage(0, false));
        assertEquals(8, Machines.salvage(190, true), "a stopped security robot whole: twice");
        assertEquals(3, Machines.tier("work-robot"));
        assertEquals(3, Machines.tier("lifter-robot"));
        assertEquals(4, Machines.tier("humanoid-heavy"));
        assertEquals(4, Machines.tier("turret"));
        assertEquals(3, Machines.tier("nonsense"), "unknown: Tier III");
        for (Arena.Foe f : Arena.FOES.values())
            assertEquals(f.machine(), f.salvageTier() >= 3, f.key() + ": every robot and only a robot strips to Salvage");
        assertEquals("Machine wreck", Machines.wreckName(3));
        assertEquals("Military wreck", Machines.wreckName(4));
        // the names are the catalogue's (one item in one type)
        Production.ItemType sal = Production.TYPES.get("Salvage");
        assertTrue(sal.items.stream().anyMatch(n -> n.name.equals("Machine wreck") && n.tier == 3 && n.rarity == 1));
        assertTrue(sal.items.stream().anyMatch(n -> n.name.equals("Military wreck") && n.tier == 4 && n.rarity == 1));
        assertEquals(40, Machines.need(3));
        assertEquals(60, Machines.need(4));
    }

    @Test
    void aStoppedRobotStripsToTwiceAWrecksSalvageWithItsGunAndRounds() {
        PlayerMock p = player();
        Battle.Target t = Arena.target(Arena.FOES.get("security-robot"), "Guard robot", new Random(5));
        t.stopped = true;
        Loot.Body x = new Loot.Body(t, new Random(1));
        assertTrue(x.machine && x.stopped && !x.dead);
        assertEquals("9mm SMG", x.weapon, "its gun stays with it");
        assertTrue(x.gunCond > 0 && x.rounds > 0, x.gunCond + " / " + x.rounds);
        assertTrue(x.state().contains("stopped, whole"), x.state());
        String r = Loot.strip(plugin, p, x);
        assertTrue(r.contains("8 Machine wreck (Salvage III)"), r);
        assertEquals(8, count(p, Items.thingId("Salvage", 3, 1, "Machine wreck")));
        assertTrue(r.contains("its 9mm SMG") && r.contains(x.rounds + " rounds"), r);
        assertTrue(Loot.strip(plugin, p, x).startsWith("!"), "stripped once");
        assertTrue(Loot.keep(plugin, p, x).startsWith("!"), "and not taken whole after");
        assertTrue(x.state().contains("stripped"), x.state());

        PlayerMock q = player();
        Battle.Target h = Arena.target(Arena.FOES.get("humanoid-heavy"), "Heavy", new Random(5));
        h.dead = true;   // wrecked: once its parts
        Loot.Body w = new Loot.Body(h, new Random(1));
        assertEquals("wrecked", w.state().split(",")[0]);
        String rw = Loot.strip(plugin, q, w);
        assertTrue(rw.contains("5 Military wreck (Salvage IV)"), rw);
        assertEquals(5, count(q, Items.thingId("Salvage", 4, 1, "Military wreck")), "250 kg, one a 50 kg");
        assertTrue(Loot.keep(plugin, q, w).startsWith("!"), "a wreck is not whole");
    }

    @Test
    void aStoppedRobotTakenWholeIsWokenInTheBaseAsABasicRobotByButtons() {
        PlayerMock p = player();
        Population pop = plugin.roster.pop;
        pop.people.clear();
        Population.Group g = new Population.Group();
        g.name = "Workers";
        pop.groups.add(g);
        Battle.Target t = Arena.target(Arena.FOES.get("lifter-robot"), "Lifter", new Random(5));
        t.stopped = true;
        Loot.Body x = new Loot.Body(t, new Random(1));
        String r = Loot.keep(plugin, p, x);
        assertTrue(r.contains("waits to be woken") && r.contains("40"), r);
        assertEquals(1, Machines.of(pop).size());
        assertTrue(Captives.of(pop).isEmpty(), "a machine is no captive");
        Population.Person m = pop.person("Lifter");
        assertEquals("Basic Robot", m.species);
        assertEquals(Machines.STOPPED, m.activity);
        assertEquals("", m.group);
        // it eats and drinks nothing
        Meals.npcFactors(plugin.production, pop.people, k -> 0);
        assertEquals(0, plugin.production.mealFactor, 1e-9);
        assertEquals(0, plugin.production.drinkFactor, 1e-9);
        // waking: power, Engineering, Computer Science
        String why = Machines.cannotWake(3, 10, 10, false);
        assertTrue(why.contains("no power") && why.contains("Engineering 10 of 40") && why.contains("Computer Science 10 of 40"), why);
        assertNull(Machines.cannotWake(3, 40, 40, true), "sure at the need");
        assertNotNull(Machines.cannotWake(4, 40, 40, true), "a Tier IV machine needs 60");
        Character c = plugin.character(p);
        c.points[Rules.skillIndex("Engineering")] += 200;
        c.points[Rules.skillIndex("Computer Science")] += 200;
        plugin.base.addUnits("Power", 2, 1, 1);
        int power = plugin.base.count("Power", 2, 0);
        long xp0 = c.xp;
        Menus.actions(p);
        assertEquals("Captives", click("Captives (0), machines (1)").title());
        assertEquals("Machine Lifter", click("Lifter · stopped").title());
        click("Wake it (a battery from the store)");
        click("Workers");
        assertFalse(m.machine);
        assertEquals("Workers", m.group, "a Basic Robot of the group");
        assertEquals("Basic Robot", m.species);
        assertEquals(power - 1, plugin.base.count("Power", 2, 0), "the battery used");
        assertEquals(xp0 + 80, c.xp, "two checks, each its difficulty");
        assertTrue(Machines.of(pop).isEmpty());
        // another one, stripped in the base: the stopped one's Salvage into the store
        Battle.Target t2 = Arena.target(Arena.FOES.get("work-robot"), "Cart", new Random(5));
        t2.stopped = true;
        Loot.keep(plugin, p, new Loot.Body(t2, new Random(1)));
        int sal = plugin.base.count("Salvage", 3, 1);
        Menus.actions(p);
        click("Captives (0), machines (1)");
        click("Cart · stopped");
        click("Strip it for salvage");
        assertEquals(sal + 4, plugin.base.count("Salvage", 3, 1), "100 kg whole: 4 Machine wreck");
        assertNull(pop.person("Cart"));
        pop.people.clear();
        pop.groups.remove(g);
    }

    @Test
    void theKillXpGoesByTheHuntingRifleAndKeepsTheRaiderAt138() {
        assertEquals("Hunting rifle", Battle.KILL_XP_GUN);
        assertEquals(9, Rules.KILL_XP, 1e-9);
        assertEquals(138, Arena.xpOfKey("raider"));
        // the armoured robots no longer explode (the carbine gave 10 866, 12 938, 34 650): generated in tables/foes.md
        assertEquals(4716, Arena.xpOfKey("humanoid-heavy"));
        assertEquals(6186, Arena.xpOfKey("tracked-robot"));
        assertEquals(16567, Arena.xpOfKey("behemoth-robot"));
        // the creatures within a few per cent of what was agreed at 5 x the carbine
        assertEquals(583, Arena.xpOfKey("tigers"));
        assertEquals(2535, Arena.xpOfKey("trhac"));
        assertEquals(51, Arena.xpOfKey("dogs"));
    }
}
