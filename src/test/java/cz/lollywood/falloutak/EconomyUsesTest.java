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
    void noMap() { Travel.map = null; Travel.file = null; Travel.scene.clear(); Talks.tradingWith = null; Talks.wares.clear(); Talks.credit = 0; Talks.bartered = false; Talks.broke = false; Talks.lost = 0; Talks.gambler = null; Talks.gambleLost = 0; }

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
    void aTownsMarketRemembersTheTradeAndComesBack() {   // 27th: "the profitability can stop after each trade for some time"
        PlayerMock p = player();
        p.getInventory().addItem(Items.make(BarterTest.LEATHER, 30));
        Barter.Screen s = open(p);
        assertEquals("Roadside", s.town, "a meeting by a town trades on its market");
        plugin.barter.store.markets.clear();
        plugin.barter.move("Roadside", "Textile", plugin.barter.room("Roadside", "Textile") * Barter.size("Roadside", "Textile"));   // 36th: a stock-up fills first
        int before = plugin.barter.worth(s, BarterTest.LEATHER);
        double eco0 = plugin.character(p).skill("Economy"), rep0 = Reputation.of("traders");
        // the ware bought from another market than the leather sold (Rags would share the Textile market the sale floods)
        String ware = Talks.wares.keySet().stream().filter(w -> !w.startsWith("made:") && plugin.barter.price(s, w) > 0 && !Barter.absolute(w) && !"Textile".equals(Barter.typeOf(w))).min((a, b) -> plugin.barter.price(s, a) - plugin.barter.price(s, b)).orElseThrow();
        plugin.barter.want(s, ware);
        while (plugin.barter.mineSum(s) < plugin.barter.theirsSum(s)) assertTrue(plugin.barter.offer(s, BarterTest.LEATHER, 1));
        assertFalse(plugin.barter.deal(s).startsWith("!"));
        double flooded = plugin.barter.dev("Roadside", "Textile");
        assertTrue(flooded > 0, "what he sold floods it: " + flooded);
        assertTrue(plugin.barter.dev("Roadside", Barter.typeOf(ware)) < 0, "what he bought drains it: " + ware + " " + Barter.typeOf(ware) + " " + plugin.barter.dev("Roadside", Barter.typeOf(ware)) + " stock " + plugin.barter.store.markets.get("Roadside"));
        if (rep0 == 0) Reputation.values.remove("traders");   // a fair deal raised his name with them (+5): the market alone here
        assertTrue(plugin.barter.worth(s, BarterTest.LEATHER) <= before, "leather fetches less there now: " + before + " -> " + plugin.barter.worth(s, BarterTest.LEATHER) + ", flooded " + flooded + ", Economy " + eco0 + " -> " + plugin.character(p).skill("Economy") + ", rep " + rep0 + " -> " + Reputation.of("traders"));
        plugin.barter.store.markets.get("Roadside").get("Textile")[1] -= 0.05;   // a third of a day ago
        assertEquals(Math.max(0, flooded - Barter.EAT * 0.05), plugin.barter.dev("Roadside", "Textile"), 1e-9, "35th: the people eat a flood at a week's volume a week");
        assertEquals(3, Barter.daysBack(0.8), "0.8 -> 0.2 at 1.89 a week: 3 days");
    }

    @Test
    void marketResearchReadsTheTownAndWhereThingsAbound() {   // 27th: "where local stuff is produced ... how the prices are likely going to change"
        Map<String, Double> land = Map.of("forest", 1.0);
        Map<String, Double> dev = Map.of("Wood", 0.8, "Food", -0.4);
        Map<String, String> where = Map.of("Food", "Westtown (12 km)");
        List<String> at100 = Barter.research(100, land, dev, where);
        assertTrue(at100.stream().anyMatch(x -> x.contains("short of Food +20")), at100.toString());
        assertTrue(at100.stream().anyMatch(x -> x.contains("full of Wood -40")), at100.toString());
        assertTrue(at100.stream().noneMatch(x -> x.contains("Westtown")), "where: from 150");
        List<String> at150 = Barter.research(150, land, dev, where);
        assertTrue(at150.stream().anyMatch(x -> x.contains("Food at Westtown (12 km)")), at150.toString());
        assertTrue(Barter.research(124, land, dev, where).stream().noneMatch(x -> x.contains("back in")), "the trend: from 125 (28th)");
        List<String> at200 = Barter.research(200, land, dev, where);
        assertTrue(at200.stream().anyMatch(x -> x.contains("Wood -40 (back in ~3 d)")), at200.toString());
    }

    @Test
    void eachGameItsOwnChance() {   // 27th: "Some would be changed be Economy, some only by Luck."
        Character c = AirTest.human();   // Luck 10
        Barter.Gambler dice = new Barter.Gambler(Barter.GAMES.get(0), 50, 5, 100, 200), cards = new Barter.Gambler(Barter.GAMES.get(1), 50, 5, 100, 200),
                wager = new Barter.Gambler(Barter.GAMES.get(2), 50, 5, 100, 200), wheel = new Barter.Gambler(Barter.GAMES.get(3), 50, 5, 100, 200);
        assertEquals(60, Barter.chance(dice, c), 1e-9, "dice: 45 + 3 a Luck point over 5");
        assertEquals(22, Barter.chance(wheel, c), 1e-9, "the wheel: 12 + 2 a Luck point");
        assertEquals(50 + (c.skill("Gambling") - 50) / 2, Barter.chance(cards, c), 1e-9, "cards: Gambling");
        assertEquals(40 + (c.skill("Economy") - 50) / 4 + 10, Barter.chance(wager, c), 1e-9, "the wager: Economy and Luck");
        c.points[Rules.skillIndex("Gambling")] += 100;
        assertEquals(60, Barter.chance(dice, c), 1e-9, "dice: Luck only");
        assertEquals(4, Barter.GAMES.get(3).odds(), "the wheel pays 4 to 1");
    }

    @Test
    void notEveryTraderGambles() {
        java.util.Random rnd = new java.util.Random(7);
        int n = 0;
        for (int k = 0; k < 1000; k++) {
            Barter.Gambler g = Barter.drawGambler(rnd);
            if (g == null) continue;
            n++;
            assertTrue(g.min() < g.max() && g.limit() == 2 * g.max(), g.toString());
        }
        assertTrue(n > 300 && n < 500, "about 40 %: " + n);
    }

    @Test
    void aGameForTheTwoOffers() {
        PlayerMock p = player();
        p.getInventory().addItem(Items.make(BarterTest.LEATHER, 20));
        Barter.Screen s = open(p);
        String ware = Talks.wares.keySet().stream().filter(w -> !w.startsWith("made:") && plugin.barter.price(s, w) > 0 && !Barter.absolute(w) && Talks.wares.get(w) >= 2)   // two games
                .min((a, b) -> plugin.barter.price(s, a) - plugin.barter.price(s, b)).orElseThrow();
        Talks.gambler = null;
        assertTrue(plugin.barter.gamble(s, new Random(1)).contains("none of them gambles"));
        int most = Math.max(1000, 10 * plugin.barter.price(s, ware));   // the cheapest ware is the trader's draw: the bet covers it
        Talks.gambler = new Barter.Gambler(Barter.GAMES.get(1), 50, 1, most, 5 * most);   // cards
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
        Barter.Gambler g = new Barter.Gambler(Barter.GAMES.get(0), 50, 10, 40, 80);
        assertTrue(Barter.refusal(g, 5, 5, false).contains("the bet is 10-40"));
        assertTrue(Barter.refusal(g, 50, 5, false).contains("the bet is 10-40"));
        assertTrue(Barter.refusal(g, 20, 30, false).contains("more than your stake pays"), "dice: even money");
        assertNull(Barter.refusal(new Barter.Gambler(Barter.GAMES.get(3), 50, 10, 40, 400), 20, 80, false), "the wheel: 4 x the stake");
        Talks.gambleLost = 80;
        assertTrue(Barter.refusal(g, 20, 20, false).contains("plays no more"), "his limit lost");
    }
}
