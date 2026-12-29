package cz.lollywood.falloutak;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 110-111 (Marek 12-12, 17th: *"There should be chests that players can loot in NPC bases, homes and camps. Also, pickpocketing
 * and trading should work on opening some inventory as well."*): the NPC places' chests, their loot, the theft's check, the pockets;
 * the 18th: the things of the area, the theft a check (no roll where the skill clears it), the held and worn harder.
 */
class ChestsTest extends MockGame {

    @Test
    void everyThingOfAPlaceIsAThingOfTheRows() {   // a guard: a renamed row breaks this, not the game
        for (var e : Chests.THINGS.entrySet())
            for (Chests.Thing x : e.getValue()) {
                if (x.name().equals("rounds") || x.name().equals("weapon")) continue;
                assertNotNull(Chests.row(x.name()), e.getKey() + ": " + x.name() + " is no row's thing");
                assertNotNull(Items.id(Chests.draw(x.name(), 3, 1, new Random(1))), x.name());
                assertTrue(x.ground().isEmpty() || List.of("urban", "village", "water", "field", "forest", "wild", "wrecks").contains(x.ground()), x.ground());
            }
    }

    @Test
    void aPlacesThingsComeFromItsKindAtItsTier() {
        for (String kind : List.of("camp", "base", "home")) {
            for (int seed = 0; seed < 20; seed++) {
                List<ItemStack> l = Chests.roll(kind, 2, null, new Random(seed));
                int[] n = Chests.STACKS.get(kind);
                assertTrue(l.size() >= n[0] - 1 && l.size() <= n[1], kind + " " + l.size());
                for (ItemStack it : l) assertNotNull(Items.id(it), kind + ": a known item");
                assertEquals(l.size(), l.stream().map(Items::id).distinct().count(), "none twice");
            }
        }
        assertTrue(Chests.roll("nowhere", 2, null, new Random(1)).isEmpty());
    }

    @Test
    void theLandRoundDecidesWhatAPlaceHas() {   // 18th: "realistic by what they could have in the area"
        Chests.Thing potatoes = Chests.THINGS.get("home").stream().filter(x -> x.name().equals("Field potatoes")).findFirst().orElseThrow();
        Chests.Thing firewood = Chests.THINGS.get("home").stream().filter(x -> x.name().equals("Firewood")).findFirst().orElseThrow();
        java.util.Map<String, Double> farm = java.util.Map.of("field", 1.0, "village", 1.0), wood = java.util.Map.of("forest", 1.0, "wild", 1.0);
        assertTrue(Chests.weight(potatoes, 2, farm) > 5 * Chests.weight(potatoes, 2, wood), "a farmstead's potatoes");
        assertTrue(Chests.weight(firewood, 2, wood) > 5 * Chests.weight(firewood, 2, farm), "a forest home's firewood");
        int farmPotatoes = 0, woodPotatoes = 0;
        for (int seed = 0; seed < 200; seed++) {
            for (ItemStack it : Chests.roll("home", 2, farm, new Random(seed))) if (Items.id(it).contains("Field potatoes")) farmPotatoes++;
            for (ItemStack it : Chests.roll("home", 2, wood, new Random(seed))) if (Items.id(it).contains("Field potatoes")) woodPotatoes++;
        }
        assertTrue(farmPotatoes > 4 * woodPotatoes, farmPotatoes + " against " + woodPotatoes);
    }

    @Test
    void aPlacesTierBoundsItsThings() {
        Chests.Thing penicillin = Chests.THINGS.get("base").stream().filter(x -> x.name().equals("Penicillin")).findFirst().orElseThrow();
        assertEquals(3, Chests.tierOf(penicillin));
        assertEquals(0, Chests.weight(penicillin, 1, null), "two tiers above: none");
        assertEquals(Chests.weight(penicillin, 3, null) * Chests.TIER_ABOVE, Chests.weight(penicillin, 2, null), 1e-9, "one above: a quarter");
    }

    @Test
    void aCachesOwnList() {   // a quest cache's (106): a row's thing, a named thing, a design, rounds
        List<ItemStack> l = Chests.spec(List.of("Chems|3|2", "made:2040s pistol|1", "rounds:3|30", "item:Pervitin|2"), null, new Random(4));
        assertEquals(4, l.size());
        assertEquals(2, l.get(0).getAmount());
        assertTrue(Items.id(l.get(0)).startsWith("chem:") || Items.id(l.get(0)).contains("Chems"), Items.id(l.get(0)));
        assertEquals("2040s pistol", Items.made(Items.id(l.get(1))).name);
        assertEquals(30, l.get(2).getAmount());
        assertEquals("Rounds", Items.made(Items.id(l.get(2))).group);
        assertTrue(Items.id(l.get(3)).contains("Pervitin"), Items.id(l.get(3)));
        assertEquals(2, l.get(3).getAmount());
    }

    @Test
    void aCachesGeneIsOneTheBankLacks() {   // 18th: "random gene that is not yet in the bank"
        List<String> t3 = Data.GENES.values().stream().filter(g -> g.tierNo() == 3 && !g.slot().equals("ORGAN") && g.adult() && !Data.WILD.contains(g.name())).map(Data.Gene::name).toList();
        assertTrue(t3.size() > 2);
        List<String> bank = new java.util.ArrayList<>(t3.subList(1, t3.size()));   // all but the first
        for (int seed = 0; seed < 10; seed++) assertEquals(t3.get(0), Chests.gene(3, bank, new Random(seed)), "the one it lacks");
        assertTrue(t3.contains(Chests.gene(3, t3, new Random(1))), "all banked: any of the tier");
        List<ItemStack> two = Chests.spec(List.of("gene:3|2"), bank.subList(2, bank.size()), new Random(3));
        assertEquals(2, two.size());
        assertNotEquals(Items.id(two.get(0)), Items.id(two.get(1)), "two of a tier: two genes");
        for (ItemStack it : two) assertTrue(Items.id(it).startsWith("therapy:"), Items.id(it));
    }

    @Test
    void theTheftsNeed() {   // 19th: "Survival of the target +50 +5*kg", behind and busy easier, +50 held, +150 worn [behind, busy, far mine]
        assertEquals(91, Chests.need(40, 0, 0.2, false, false, Chests.Hold.LOOSE), 1e-9, "Survival 40 + 50 + 5 x 0.2 kg");
        assertEquals(66, Chests.need(40, 0, 0.2, true, false, Chests.Hold.LOOSE), 1e-9, "-25 from behind");
        assertEquals(41, Chests.need(40, 0, 0.2, true, true, Chests.Hold.LOOSE), 1e-9, "-25 busy (talking to another player)");
        assertEquals(141, Chests.need(40, 0, 0.2, false, false, Chests.Hold.HAND), 1e-9, "+50 in his hand");
        assertEquals(241, Chests.need(40, 0, 0.2, false, false, Chests.Hold.WORN), 1e-9, "+150 worn");
        assertEquals(135, Chests.need(40, 0, 9, false, false, Chests.Hold.LOOSE), 1e-9, "heavier: harder");
        assertEquals(91 - 40, Chests.need(40, 12, 0.2, false, false, Chests.Hold.LOOSE), 1e-9, "a bystander 12 blocks off: -4 a block beyond 2");
        assertEquals(0, Chests.need(0, 40, 0, true, true, Chests.Hold.LOOSE), 1e-9, "never below 0");
        assertEquals(100, Chests.chance(91, 91), 1e-9, "at the need: sure, no roll");
        assertTrue(Rules.sure(Chests.chance(200, 91)));
        assertEquals(50, Chests.chance(45.5, 91), 1e-9, "below: a roll at Sneak / need");
        assertEquals(300, Chests.XP_CAP, "a theft's XP at most the skill's top");
    }

    @Test
    void aCaughtThiefGivesBackAndPaysOrChoosesPrisonOrAFight() {   // 19th
        PlayerMock p = player();
        Block b = world.getBlockAt(20, 4, 20);
        b.setType(Material.CHEST);
        assertEquals("community:pickers", Chests.factionOf("the mushroom pickers"), "a faction by its name");
        assertEquals("community:pickers", Chests.factionOf("community:pickers"), "or its key");
        assertEquals("", Chests.factionOf("nobody we know"));
        plugin.chests.own(b, "home", 2, "the mushroom pickers");
        Chests.Owned o = plugin.chests.store.chests.get(Chests.key(b.getLocation()));
        assertEquals("community:pickers", o.faction);
        String place = Chests.key(o.world, o.x, o.y, o.z);
        String leather = Items.storeId("Textile", 2, 1, "Tanned leather");
        p.getInventory().addItem(Items.make(leather, 2));
        plugin.chests.store.stolen.put(p.getUniqueId() + "|" + place, new java.util.ArrayList<>(List.of(leather + "*3")));   // he took 3, has 2
        org.bukkit.entity.Zombie z = world.spawn(new Location(world, 21, 4, 21), org.bukkit.entity.Zombie.class);
        int rep = Reputation.of("community:pickers");
        Chests.Caught c = plugin.chests.caught(p, new Chests.Watcher(z, "Old Bára", Character.sample("Old Bára")), place, o.faction, null,
                b.getLocation(), 0, "a test");
        assertEquals(rep - Chests.REP_CAUGHT, Reputation.of("community:pickers"), "their reputation falls");
        assertEquals(Chests.FINE_BASE + 2 * 3 * Chests.worth(leather), c.fine, "10 + twice the worth of what he took");
        plugin.chests.caughtMenu(p);
        assertTrue(page().text().contains("Old Bára caught you stealing"), page().text());
        click("Give back what you took");
        assertEquals(0, java.util.Arrays.stream(p.getInventory().getContents()).filter(x -> x != null && leather.equals(Items.id(x))).count(), "his two back");
        assertEquals(Chests.FINE_BASE + 2 * 3 * Chests.worth(leather) + 2 * Chests.worth(leather), c.fine, "the one he no longer has: twice its worth more");
        assertTrue(java.util.Arrays.stream(((org.bukkit.block.Chest) b.getState()).getInventory().getContents()).anyMatch(x -> x != null && leather.equals(Items.id(x))), "into the chest");
        // he pays in goods until the fine is covered
        p.getInventory().addItem(Items.make(Items.storeId("Textile", 2, 1, "Tanned leather"), 64));
        plugin.chests.caughtMenu(p);   // the choice again, his goods on it
        for (int k = 0; k < 64 && plugin.chests.caught.containsKey(p.getUniqueId()); k++) clickAndClose(page().buttons().stream().filter(x -> x.label().startsWith("Pay: ")).findFirst().orElseThrow().label());
        assertFalse(plugin.chests.caught.containsKey(p.getUniqueId()), "given back and paid: they let it go");
        // caught again: the fight
        plugin.chests.caught(p, new Chests.Watcher(z, "Old Bára", Character.sample("Old Bára")), place, "", null, b.getLocation(), 10, "a test");
        plugin.chests.caughtMenu(p);
        clickAndClose("Fight");
        assertEquals(Npcs.Side.HOSTILE, Npcs.side(z), "she turns hostile");
        // and the prison
        plugin.chests.caught(p, new Chests.Watcher(z, "Old Bára", Character.sample("Old Bára")), place, "", null, b.getLocation(), 10, "a test");
        plugin.chests.caughtMenu(p);
        clickAndClose("Go to their prison");
        assertFalse(plugin.chests.caught.containsKey(p.getUniqueId()));
    }

    @Test
    void aWornThingGivenBackForANewOneAddsWhatItLacksToTheFine() {
        // 162 (a): he stole a new gun and gives back his worn one of the same name: the chest gets it at its condition (made new, the
        // worn one laundered a gun), and twice the worth it lacks goes onto the fine
        Talks.loadWorths();
        PlayerMock p = player();
        Block b = world.getBlockAt(22, 4, 22);
        b.setType(Material.CHEST);
        plugin.chests.own(b, "home", 2, "the mushroom pickers");
        Chests.Owned o = plugin.chests.store.chests.get(Chests.key(b.getLocation()));
        String place = Chests.key(o.world, o.x, o.y, o.z);
        Production.Design d = Production.design("Rifles", "Hunting rifle");
        String gun = Items.madeId(d);
        p.getInventory().addItem(Items.made(d, 1, 40));
        plugin.chests.store.stolen.put(p.getUniqueId() + "|" + place, new java.util.ArrayList<>(List.of(gun + "*1")));
        org.bukkit.entity.Zombie z = world.spawn(new Location(world, 23, 4, 23), org.bukkit.entity.Zombie.class);
        Chests.Caught c = plugin.chests.caught(p, new Chests.Watcher(z, "Old Bára", Character.sample("Old Bára")), place, o.faction, null,
                b.getLocation(), 0, "a test");
        int fine = c.fine;
        plugin.chests.giveBack(p, c);
        assertEquals(fine + 2 * (Talks.worth(gun) - Talks.worthAt(gun, 40)), c.fine);
        double in = -1;
        for (ItemStack it : ((org.bukkit.block.Chest) b.getState()).getInventory().getContents()) if (it != null && gun.equals(Items.id(it))) in = Items.madeCondition(it);
        assertEquals(40, in, 1e-9, "into the chest at its condition");
    }

    @Test
    void hisHandAndHisPiecesAreTheRowBelowAndCanBeTaken() {   // 18th: the held thing and the worn pieces
        Character bob = Character.sample("Bob");
        bob.armour.clear();
        bob.armour.put("Chest", new Character.Worn("Robes", "Chest", 80));
        bob.armour.put("Legs", new Character.Worn("Robes", "Legs", 80));
        plugin.npcs.put("Bob", bob);
        try {
            org.bukkit.entity.Zombie z = world.spawn(new Location(world, 5, 5, 5), org.bukkit.entity.Zombie.class);
            z.getEquipment().setItemInMainHand(new ItemStack(Material.IRON_SWORD));
            Chests.Pockets h = new Chests.Pockets(z, "Bob");
            h.inv = Bukkit.createInventory(h, 18);
            Chests.body(h, z, bob);
            assertEquals(java.util.Map.of(9, "hand", 10, "Chest", 11, "Legs"), h.body);
            assertEquals(Material.IRON_SWORD, h.inv.getItem(9).getType());
            assertNotNull(Items.id(h.inv.getItem(11)), "his trousers as the piece a search would give");
            plugin.chests.stripped(h, 11, "Legs");
            assertFalse(bob.armour.containsKey("Legs"), "off his statblock");
            assertFalse(h.body.containsKey(11));
            plugin.chests.stripped(h, 9, "hand");
            assertTrue(z.getEquipment().getItemInMainHand().getType().isAir(), "out of his hand");
        } finally {
            plugin.npcs.remove("Bob");
        }
    }

    @Test
    void anOwnedChestFillsOnceAndTheGmMarksIt() {
        assertTrue(plugin.chests.own(null, "camp", 1, "").startsWith("!"), "no chest looked at");
        Block b = world.getBlockAt(3, 4, 3);
        b.setType(Material.CHEST);
        String r = plugin.chests.own(b, "camp", 2, "the raiders");
        assertTrue(r.contains("the raiders's") || r.contains("the raiders"), r);
        Chests.Owned o = plugin.chests.store.chests.get(Chests.key(b.getLocation()));
        assertEquals("camp", o.kind);
        assertFalse(o.filled);
        Inventory inv = Bukkit.createInventory(null, 27);
        plugin.chests.fill(inv, o);
        assertTrue(o.filled);
        assertTrue(java.util.Arrays.stream(inv.getContents()).anyMatch(x -> x != null && !x.getType().isAir()), "its things");
        assertTrue(plugin.chests.own(b, "pockets", 1, "").startsWith("!"), "a place's kind only");
    }

    @Test
    void aCachesChestIsPlacedWhereItIsFound() {   // TODO 106 (17th: "put it directly into lootable chest")
        PlayerMock p = player();
        Location at = plugin.chests.place(p.getLocation(), "cache", 3, "tester", List.of("Chems|2|1"));
        assertEquals(Material.CHEST, world.getBlockAt(at).getType());
        Chests.Owned o = plugin.chests.store.chests.get(Chests.key(at));
        assertEquals(List.of("Chems|2|1"), o.loot);
        Inventory inv = Bukkit.createInventory(null, 27);
        plugin.chests.fill(inv, o);
        assertEquals(1, java.util.Arrays.stream(inv.getContents()).filter(x -> x != null && !x.getType().isAir()).count(), "its own list only");
    }

    /** A made-up errand of one stage whose done places a cache's chest (the real ones: the private quests.json). */
    static Quests.Def cacheQuest() {
        Quests.Def d = new Quests.Def();
        d.key = "x-quest"; d.name = "Test quest"; d.level = 3; d.starts = "You remember a test cache.";
        Quests.Stage s = new Quests.Stage();
        s.name = "The cache"; s.text = "Find it."; s.done = "Found."; s.size = 1;
        s.chest.add("Chems|2|1");
        d.stages.add(s);
        return d;
    }

    @Test
    void aGrantStartsItsQuestAndAFoundCacheIsAChestByItsFinder() throws Exception {   // TODO 106 (17th)
        java.nio.file.Path dir = java.nio.file.Files.createTempDirectory("cos");
        try (var in = ChestsTest.class.getResourceAsStream("/cos-test.json")) { java.nio.file.Files.copy(in, dir.resolve("cos.json")); }
        Cos.load(dir);
        Quests.defs.put("x-quest", cacheQuest());
        try {
            PlayerMock p = player();
            Character c = Character.sample("tester");
            c.created = true;
            Cos.grant(c, "x-dig", "");
            assertTrue(Cos.deliver(p, c).contains("the quest 'Test quest'"), "the grant starts it");
            assertTrue(Quests.live("x-quest"));
            assertFalse(Cos.deliver(p, c).contains("Test quest"), "once");
            Quests.Kept k = Quests.kept.stream().filter(x -> x.quest.equals("x-quest")).findFirst().orElseThrow();
            int before = plugin.chests.store.chests.size();
            Quests.stageDone(k, Quests.defs.get("x-quest"), "a test");
            assertEquals(before + 1, plugin.chests.store.chests.size(), "the cache's chest by him");
            Chests.Owned o = plugin.chests.store.chests.values().stream().filter(x -> x.kind.equals("cache")).findFirst().orElseThrow();
            assertEquals(List.of("Chems|2|1"), o.loot);
            assertEquals(Material.CHEST, world.getBlockAt(o.x, o.y, o.z).getType());
        } finally {
            Quests.defs.remove("x-quest");
            Quests.kept.removeIf(x -> x.quest.equals("x-quest"));
            Cos.OPTIONS.clear();
        }
    }

    @Test
    void hisPocketsAreDrawnOnceAndKept() {   // TODO 111
        Character bob = Character.sample("Bob");
        List<String> first = plugin.chests.pocketsOf("Bob", bob);
        assertTrue(first.size() >= 0 && first.size() <= 3);
        assertSame(first, plugin.chests.pocketsOf("Bob", bob), "kept between tries");
        for (String s : first) assertNotNull(Items.make(s.substring(0, s.lastIndexOf('*')), 1), s);
    }
}
