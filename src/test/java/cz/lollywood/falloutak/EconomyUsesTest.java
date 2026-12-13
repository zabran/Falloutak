package cz.lollywood.falloutak;

import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 113, Economy's other uses (Marek 12-13, 19th: *"It should also help with gambling, trade roads and market research etc."*; 26th:
 * *"you can continue with TODO 113"*): market research on the barter screen by Economy; a game for the two offers, matched at the deal's
 * prices (Economy) and won by Gambling.
 */
class EconomyUsesTest extends MockGame {

    @BeforeEach
    void map() { Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() { Travel.map = null; Travel.file = null; Travel.scene.clear(); Talks.tradingWith = null; Talks.wares.clear(); Talks.credit = 0; Talks.bartered = false; Talks.broke = false; Talks.lost = 0; }

    private Barter.Screen open(PlayerMock p) {
        Travel.Met m = new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("traders"), "trade", 3), true);
        Travel.scene.add(m);
        Talks.tradeMenu(plugin, p, m);
        return (Barter.Screen) p.getOpenInventory().getTopInventory().getHolder();
    }

    private static int count(PlayerMock p, String id) {
        int n = 0;
        for (ItemStack it : p.getInventory().getContents()) if (it != null && id.equals(Items.id(it))) n += it.getAmount();
        return n;
    }

    @Test
    void marketResearchByEconomy() {
        Map<String, Double> land = Map.of("forest", 1.0, "field", 0.0, "village", 0.0, "water", 0.5, "urban", 0.0, "wrecks", 0.0);
        assertTrue(Barter.research(30, land).get(0).contains("Economy 50 tells"), "under 50: nothing");
        List<String> words = Barter.research(60, land);
        assertTrue(words.get(0).contains("lacks") && words.get(0).contains("Food") && words.get(0).contains("Medicine"), words.toString());
        assertTrue(words.get(1).contains("Fuel") && words.get(1).contains("Wood") && !words.get(1).contains("-"), "in words: " + words);
        List<String> nums = Barter.research(120, land);
        assertTrue(nums.get(1).contains("Wood -50") && nums.get(0).contains("Food +50"), "in numbers from 100: " + nums);
    }

    @Test
    void theGamesChance() {
        assertEquals(50, Barter.gambleChance(50, 50), 1e-9);
        assertEquals(75, Barter.gambleChance(100, 50), 1e-9);
        assertEquals(95, Barter.gambleChance(300, 50), 1e-9);
        assertEquals(5, Barter.gambleChance(0, 200), 1e-9);
    }

    @Test
    void aGameForTheTwoOffers() {
        PlayerMock p = player();
        p.getInventory().addItem(Items.make(BarterTest.LEATHER, 20));
        Barter.Screen s = open(p);
        String ware = Talks.wares.keySet().stream().filter(w -> plugin.barter.price(s, w) > 0).min((a, b) -> plugin.barter.price(s, a) - plugin.barter.price(s, b)).orElseThrow();
        assertTrue(plugin.barter.gamble(s, new Random(1)).startsWith("!"), "nothing staked");
        plugin.barter.want(s, ware);
        while (plugin.barter.mineSum(s) < plugin.barter.theirsSum(s)) assertTrue(plugin.barter.offer(s, BarterTest.LEATHER, 1));
        int left = count(p, BarterTest.LEATHER), staked = s.mine.get(BarterTest.LEATHER);
        Random win = new Random() { @Override public int nextInt(int bound) { return 0; } };   // a d100 of 1
        String r = plugin.barter.gamble(s, win);
        assertTrue(r.contains("YOU WIN"), r);
        assertEquals(left + staked, count(p, BarterTest.LEATHER), "his stake back");
        assertEquals(1, count(p, ware), "and theirs");
        plugin.barter.want(s, ware);
        while (plugin.barter.mineSum(s) < plugin.barter.theirsSum(s)) assertTrue(plugin.barter.offer(s, BarterTest.LEATHER, 1));
        int before = count(p, BarterTest.LEATHER), wares = Talks.wares.getOrDefault(ware, 0);
        Random lose = new Random() { @Override public int nextInt(int bound) { return 99; } };   // a d100 of 100
        r = plugin.barter.gamble(s, lose);
        assertTrue(r.contains("you lose your stake"), r);
        assertEquals(before, count(p, BarterTest.LEATHER), "the stake was already off his inventory: gone");
        assertEquals(1, count(p, ware), "no second one");
        assertEquals(wares + 1, Talks.wares.get(ware), "theirs back among their wares");
        assertTrue(s.mine.isEmpty() && s.theirs.isEmpty());
    }
}
