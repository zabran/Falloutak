package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 0.258.0, Marek 12-13 (28th): market research's tiers (*"The 100 effect I would give at 75. For 100, I would say it also says which
 * place produces the locally produced item ... I would lower it to 125. And for 200, I would show detailed simulation how each goods
 * price changes with season"*), news of demand (*"based on how big the issue is with Economy 50-150"*), the seasons.
 */
class MarketResearchTest extends MockGame {

    @BeforeEach
    void map() { Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() {
        Travel.map = null; Travel.file = null; Travel.scene.clear(); Travel.season = 3; Talks.tradingWith = null; Talks.wares.clear(); Talks.credit = 0;
        Talks.bartered = false; Talks.broke = false; Talks.lost = 0; Talks.gambler = null; Talks.gambleLost = 0; Talks.road.clear(); Talks.boughtAt.clear();
        Talks.producer = null; Barter.producerMets.clear();
    }

    private Barter.Screen open(PlayerMock p) {
        Travel.Met m = new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("traders"), "trade", 3), true);
        Travel.scene.add(m);
        Talks.tradeMenu(plugin, p, m);
        plugin.barter.store.markets.clear();
        return (Barter.Screen) p.getOpenInventory().getTopInventory().getHolder();
    }

    static String first(String type) {
        for (Production.Named n : Production.TYPES.get(type).items) if (n.tier <= 2 && n.rarity <= 2) return Items.storeId(type, n.tier, n.rarity, n.name);
        throw new AssertionError(type);
    }

    @Test
    void theTiersAsRuled() {
        assertEquals("Economy 75: their effect in numbers", Barter.next(60));
        assertTrue(Barter.next(90).startsWith("Economy 100: the local producers"));
        assertTrue(Barter.next(110).startsWith("Economy 125: how soon"));
        assertTrue(Barter.next(140).startsWith("Economy 150: where the lacking things abound, the seasons"));
        assertTrue(Barter.next(199).startsWith("Economy 200: each kind's price through the year"));
        assertNull(Barter.next(200));
        Map<String, Double> land = Map.of("forest", 1.0);
        assertFalse(Barter.research(74, land).get(1).contains("-50"), "numbers from 75");
        assertTrue(Barter.research(75, land).get(1).contains("Wood -50"), Barter.research(75, land).toString());
        Map<String, Double> dev = Map.of("Wood", 0.8);
        assertTrue(Barter.research(124, land, dev, Map.of()).stream().noneMatch(x -> x.contains("back in")));
        assertTrue(Barter.research(125, land, dev, Map.of()).stream().anyMatch(x -> x.contains("back in ~3 d")), "how soon it comes back: from 125");
    }

    @Test
    void theSeasonsMoveThePrices() {
        PlayerMock p = player();
        Barter.Screen s = open(p);
        String food = first("Food");
        Travel.season = 1;
        int spring = plugin.barter.price(s, food);
        Travel.season = 3;
        int autumn = plugin.barter.price(s, food);
        assertTrue(spring > autumn, "the stores run low by spring, the harvest fills them: " + spring + " / " + autumn);
        String w = Barter.seasonWords(3);
        assertTrue(w.startsWith("the season, autumn: Fuel dearer; Food, Seeds, Livestock cheaper; next, winter: Food, Fuel, Wood, Textile, Medicine, Salt dearer"), w);
    }

    @Test
    void economy200SimulatesTheYear() {
        PlayerMock p = player();
        Barter.Screen s = open(p);
        plugin.character(p).points[Rules.skillIndex("Economy")] = 200;
        List<String> rs = plugin.barter.research(s, plugin.character(p).skill("Economy"));
        String food = rs.stream().filter(x -> x.startsWith("Food: buy")).findFirst().orElseThrow(() -> new AssertionError(rs.toString()));
        assertTrue(food.contains("in a week") && food.contains("(winter/spring/summer/autumn)"), food);
        assertTrue(rs.stream().anyMatch(x -> x.startsWith("the season, autumn")), "the seasons");
        assertTrue(rs.stream().noneMatch(x -> x.startsWith("Economy ")), "nothing left to learn");
    }

    @Test
    void theProducerSellsHisKindInBulkAtTheProducersPrice() {
        Map<String, Double> forest = Map.of("forest", 1.0, "field", 0.0, "village", 0.0, "water", 0.0, "urban", 0.0, "wrecks", 0.0);
        assertEquals(List.of("Fuel", "Wood"), Barter.produced(forest));
        String where = Barter.producer("Roadside", "Wood");
        assertEquals(where, Barter.producer("Roadside", "Wood"), "the same place every time");
        assertTrue(where.startsWith("the sawmill, ") && where.endsWith(" of Roadside") && where.contains(" km "), where);
        PlayerMock p = player();
        Barter.Screen t = open(p);
        String wood = first("Wood");
        int atTrader = plugin.barter.price(t, wood);
        plugin.barter.leave(t);
        Barter.Screen s = plugin.barter.openProducer(p, "Roadside", "Wood");
        assertEquals(Barter.PRODUCER_ECONOMY, Barter.theirEconomy(), "a producer, not a trader");
        for (String id : Talks.wares.keySet()) assertTrue(Barter.currency(id) || "Wood".equals(Barter.typeOf(id)), "his kind only: " + id);
        assertTrue(Talks.wares.values().stream().mapToInt(Integer::intValue).max().orElse(0) >= 15, "in bulk");
        assertTrue(plugin.barter.price(s, wood) < atTrader, "no trader's margin: " + plugin.barter.price(s, wood) + " < " + atTrader);
        String ware = Talks.wares.keySet().stream().filter(id -> !Barter.absolute(id)).findFirst().orElseThrow();
        int had = Talks.wares.get(ware);
        p.getInventory().addItem(Items.make(TradeWalkTest.REMAN, 64), Items.make(TradeWalkTest.REMAN, 64));
        for (int k = 0; k < 3; k++) assertTrue(plugin.barter.want(s, ware));
        plugin.barter.pay(s);
        assertFalse(plugin.barter.deal(s).startsWith("!"));
        plugin.barter.leave(s);
        assertNull(Talks.producer);
        plugin.barter.openProducer(p, "Roadside", "Wood");
        assertEquals(had - 3, Talks.wares.get(ware), "what he has left keeps this week");
        plugin.barter.leave((Barter.Screen) p.getOpenInventory().getTopInventory().getHolder());
        Barter.producerMets.get("Roadside|Wood")[1] = (long) Barter.producerMets.get("Roadside|Wood")[1] - 1;
        plugin.barter.openProducer(p, "Roadside", "Wood");
        assertNotEquals(Talks.tradingWith, null);
        assertTrue(Talks.wares.values().stream().mapToInt(Integer::intValue).sum() > 0, "the week turned: he has made more");
    }

    @Test
    void aTownsMarketIsItsPeopleTimesTheKindsShare() throws Exception {
        assertEquals(Barter.DEFAULT_PEOPLE * 25 * Barter.unitScale("Food"), Barter.size("Roadside", "Food"), 1e-6, "a town without its count: " + Barter.DEFAULT_PEOPLE + " people");
        String json;
        try (var in = WorldMapTest.class.getResourceAsStream("/worldmap-test.json")) { json = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8); }
        json = json.replace("{\"name\":\"Roadside\",\"i\":13,\"j\":20}", "{\"name\":\"Roadside\",\"i\":13,\"j\":20,\"people\":1200}");
        Travel.use(WorldMap.read(new java.io.StringReader(json)));
        assertEquals(1200, Travel.map.place("Roadside").people(), "the map's count of the living its market serves");
        double food = 1200 * 25 * Barter.unitScale("Food");   // 93: 25 Food I's worth a head, in today's worth
        assertEquals(food, Barter.size("Roadside", "Food"), 1e-6, "31st: Food, 25 a head");
        assertEquals(1200 * 0.8 * Barter.unitScale("Electronics"), Barter.size("Roadside", "Electronics"), 1e-6, "Electronics 0.8 a head");
        assertEquals(Barter.ROAD_SIZE, Barter.size(null, "Food"), 1e-6, "the open road: the traders' own stock");
        plugin.barter.store.markets.clear();
        plugin.barter.move("Roadside", "Food", food / 10);
        assertEquals(0.1, plugin.barter.dev("Roadside", "Food"), 1e-6, "a tenth of the market's worth into it");
        plugin.barter.store.markets.clear();
    }

    @Test
    void newsOfDemandBiggerIsHeardSooner() {
        Travel.here("Westtown");
        Travel.season = 1;   // spring: food runs low
        plugin.barter.store.markets.clear();
        plugin.barter.store.events.clear();
        plugin.barter.store.eventsWeek = (long) Math.floor(Barter.week());
        plugin.barter.hit((long) Math.floor(Barter.week()), List.<Object[]>of(new Object[]{"Roadside", 0, 1.0}));   // a raid: food, rounds, medicine
        plugin.barter.move("Roadside", "Wood", -0.4 * Barter.size("Roadside", "Wood"));   // a little short
        List<String> at150 = plugin.barter.news(150, "Westtown");
        assertTrue(at150.stream().anyMatch(x -> x.equals("news: Roadside (9 km), after a raid, is badly short of Food")), at150.toString());
        assertTrue(at150.stream().anyMatch(x -> x.equals("news: Roadside (9 km) is a little short of Wood")), "not the raid's: " + at150);
        assertTrue(at150.stream().noneMatch(x -> x.contains("Deep Wood")), "what a town always lacks is no news: " + at150);
        assertTrue(plugin.barter.news(50, "Westtown").stream().anyMatch(x -> x.contains("badly short of Food")), "the big news from 50");
        assertTrue(plugin.barter.news(50, "Westtown").stream().noneMatch(x -> x.contains("a little short")), "the small from 150");
        assertTrue(plugin.barter.news(40, "Westtown").isEmpty(), "nothing under 50");
        assertEquals(50, Barter.newsNeed(1.2));
        assertEquals(100, Barter.newsNeed(0.8));
        assertEquals(150, Barter.newsNeed(0.4));
        int hits = 0;
        for (long w = 0; w < 400; w++) hits += Barter.eventsOf(w, List.of("A", "B", "C", "D", "E")).size();
        assertEquals(0.05, hits / 2000.0, 0.015, "a town is hit about one week in twenty");
        assertEquals(Barter.eventsOf(7, List.of("A", "B")).size(), Barter.eventsOf(7, List.of("A", "B")).size(), "the same week, the same events");
    }
}
