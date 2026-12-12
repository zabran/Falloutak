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
 * and trading should work on opening some inventory as well."*): the NPC places' chests, their loot, the theft's check, the pockets.
 */
class ChestsTest extends MockGame {

    @Test
    void aPlacesThingsComeFromItsKindsTableAtItsTier() {
        for (String kind : List.of("camp", "base", "home")) {
            for (int seed = 0; seed < 20; seed++) {
                List<ItemStack> l = Chests.roll(kind, 2, new Random(seed));
                int[] n = Chests.STACKS.get(kind);
                assertTrue(l.size() >= n[0] - 1 && l.size() <= n[1], kind + " " + l.size());   // a row with nothing at the tier may fall out
                for (ItemStack it : l) assertNotNull(Items.id(it), kind + ": a known item");
            }
        }
        assertTrue(Chests.roll("nowhere", 2, new Random(1)).isEmpty());
    }

    @Test
    void aCachesOwnList() {   // a quest cache's (106): a row's thing, a design, rounds
        List<ItemStack> l = Chests.spec(List.of("Chems|3|2", "made:2040s pistol|1", "rounds:3|30"), new Random(4));
        assertEquals(3, l.size());
        assertEquals(2, l.get(0).getAmount());
        assertTrue(Items.id(l.get(0)).startsWith("chem:") || Items.id(l.get(0)).contains("Chems"), Items.id(l.get(0)));
        assertEquals("2040s pistol", Items.made(Items.id(l.get(1))).name);
        assertEquals(30, l.get(2).getAmount());
        assertEquals("Rounds", Items.made(Items.id(l.get(2))).group);
    }

    @Test
    void theThiefsChance() {   // [mine, after Fallout 2's steal]
        assertEquals(31, Chests.chance(60, 5, false, 2), "Sneak 60 - 5 x Perception 5 - 2 x 2 kg");
        assertEquals(51, Chests.chance(60, 5, true, 2), "+20 from behind");
        assertEquals(5, Chests.chance(0, 10, false, 0), "never below 5");
        assertEquals(95, Chests.chance(200, 1, true, 0), "never above 95");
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
