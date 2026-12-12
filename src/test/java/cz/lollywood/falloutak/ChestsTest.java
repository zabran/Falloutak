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
        List<String> t3 = Data.GENES.values().stream().filter(g -> g.tierNo() == 3 && !g.slot().equals("ORGAN") && g.adult()).map(Data.Gene::name).toList();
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
    void theTheftsNeed() {   // 18th: harder by nearness and kg, no bounds, a check where the skill clears it [the numbers mine]
        assertEquals(141, Chests.need(5, 6, 1, false, Chests.Hold.LOOSE), 1e-9, "50 + 10 x P 5 + 6 x 6 blocks nearer + 5 x 1 kg");
        assertEquals(101, Chests.need(5, 6, 1, true, Chests.Hold.LOOSE), 1e-9, "-40 from behind");
        assertEquals(165, Chests.need(5, 2, 1, false, Chests.Hold.LOOSE), 1e-9, "nearer: harder");
        assertEquals(186, Chests.need(5, 6, 10, false, Chests.Hold.LOOSE), 1e-9, "heavier: harder");
        assertEquals(282, Chests.need(5, 6, 1, false, Chests.Hold.HAND), 1e-9, "held x2");
        assertEquals(2820, Chests.need(5, 6, 1, false, Chests.Hold.WORN), 1e-9, "worn x20");
        assertTrue(Chests.need(10, 0, 10, false, Chests.Hold.LOOSE) > 250, "out of the old 5-95 bounds");
        assertEquals(100, Chests.chance(141, 141), 1e-9, "at the need: sure, no roll");
        assertTrue(Rules.sure(Chests.chance(200, 141)));
        assertEquals(50, Chests.chance(70.5, 141), 1e-9, "below: a roll at Sneak / need");
        double pants = Chests.chance(100, Chests.need(5, 1.5, 1, false, Chests.Hold.WORN));
        assertTrue(pants > 0 && pants < 5, "his trousers: almost impossible, only almost (" + pants + ")");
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
