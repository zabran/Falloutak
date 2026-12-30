package cz.lollywood.falloutak;

import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * OPEN 22 (RULED 11-29: *"your ideas are good. Yes, it works."*): a wreck stripped for Salvage of its tier by its mass, its gun and
 * rounds; a stopped one twice that, or taken whole and woken in the base as a Basic Robot (`09h` §4c: power, Computer Science,
 * Engineering). OPEN 21: the kill XP measured by the hunting rifle, a raider 122 with his 9mm pistol.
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
        assertArrayEquals(new String[]{"Salvage", "3", "2", "Robot salvage"}, Items.thing("thing:Salvage|3|2|Machine wreck"), "an old save's");
        assertEquals("Military robot salvage", Items.thing("thing:Salvage|4|2|Military wreck")[3]);
        assertEquals("take-apart-robot-salvage", Production.recipe("strip-a-machine-wreck").id);
        assertEquals("Robot salvage", Machines.salvageName(3));
        assertEquals("Military robot salvage", Machines.salvageName(4));
        // the names are the catalogue's (one item in one type)
        Production.ItemType sal = Production.TYPES.get("Salvage");
        assertTrue(sal.items.stream().anyMatch(n -> n.name.equals("Robot salvage") && n.tier == 3 && n.rarity == 2), "R2: its parts work");
        assertTrue(sal.items.stream().anyMatch(n -> n.name.equals("Military robot salvage") && n.tier == 4 && n.rarity == 2));
        // Marek 11-29: Tier IV electronics and machinery found in it: the base's strip recipes, two units of the wreck each
        for (String[] w : new String[][]{{"strip-a-machine-wreck", "3"}, {"strip-a-military-wreck", "4"}}) {
            Production.Recipe r = Production.recipe(w[0]);
            assertNotNull(r, w[0]);
            int tier = Integer.parseInt(w[1]);
            assertEquals("start", r.known, "known from the start: taking a find apart");
            assertEquals("Workshop", r.building);
            assertEquals(tier, r.tier, "the building's tier caps what it makes (07 §5)");
            assertEquals(1, r.inputs.size());
            Production.Ttr in = r.inputs.get(0);
            assertTrue(in.type.equals("Salvage") && in.tier == tier && in.count == 4 && in.rarity == 2 && !in.sets_rarity, w[0] + ": 4 Salvage R2 (half the wreck works, 45th), the parts R1");
            assertTrue(r.makes.stream().anyMatch(m -> m.type.equals("Electronics") && m.tier == tier && m.count == Units.k("Electronics", tier)), w[0]);   // A9: one old unit
            assertTrue(r.makes.stream().anyMatch(m -> m.type.equals("Machinery") && m.tier == tier && m.count == Units.k("Machinery", tier)), w[0]);
        }
        // the world's fried Salvage IV (R1) is not taken by them: only the rebuild, with Electronics III, at Workshop IV
        assertTrue(Production.recipe("rebuild-pre-war-microelectronics").inputs.get(0).sets_rarity);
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
        assertTrue(r.contains("8 Robot salvage (Salvage III R2"), r);
        assertEquals(8, count(p, Items.thingId("Salvage", 3, 2, "Robot salvage")));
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
        assertTrue(rw.contains("5 Military robot salvage (Salvage IV R2"), rw);
        assertEquals(5, count(q, Items.thingId("Salvage", 4, 2, "Military robot salvage")), "250 kg, one a 50 kg");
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
        int sal = plugin.base.count("Salvage", 3, 2);
        Menus.actions(p);
        click("Captives (0), machines (1)");
        click("Cart · stopped");
        click("Strip it for salvage");
        assertEquals(sal + 4, plugin.base.count("Salvage", 3, 2), "100 kg whole: 4 Robot salvage, R2");
        assertNull(pop.person("Cart"));
        pop.people.clear();
        pop.groups.remove(g);
    }

    @Test
    void theKillXpGoesByTheHuntingRifle() {
        assertEquals("Hunting rifle", Battle.KILL_XP_GUN);
        assertEquals(9, Rules.KILL_XP, 1e-9);
        assertEquals(122, Arena.xpOfKey("raider"), "138 with the 10mm, until the 209th gave him the 9mm");
        // the armoured robots no longer explode (the carbine gave 10 866, 12 938, 34 650): generated in tables/foes.md
        assertEquals(4716, Arena.xpOfKey("humanoid-heavy"));
        assertEquals(6186, Arena.xpOfKey("tracked-robot"));
        assertEquals(49701, Arena.xpOfKey("behemoth-robot"), "16 567 by single shots; its 12.7 HMG's burst of 10 puts 3 rounds on you (OPEN 42, 11-30)");
        // the creatures within a few per cent of what was agreed at 5 x the carbine
        assertEquals(583, Arena.xpOfKey("tigers"));
        assertEquals(2518, Arena.xpOfKey("trhac"), "by its hide's parts where an unaimed hit lands (12-01; its one value gave 2 535)");
        assertEquals(51, Arena.xpOfKey("dogs"));
    }
}
