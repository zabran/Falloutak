package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** The players' own stall on a town's market (TODO 121 (c)). */
class StallTest extends MockGame {
    static final String TOWN = "Roadside";
    final String food = Items.storeId("Food", 3, 1, "Clean meat");

    @BeforeEach
    void one() {
        Travel.use(WorldMapTest.fixture());
        Travel.map.coarse.keySet().removeIf(Tolls::union);
        Tolls.forget();
        Travel.here(TOWN);
        Diplomacy.st = new Diplomacy.State();
        Diplomacy.clock = () -> 10;
        Caravans.deals.clear(); Caravans.file = null;
        plugin.barter.store.markets.clear(); plugin.barter.store.leave.clear();
        Stall.out.clear(); Stall.least.clear();
    }

    @AfterEach
    void none() { Travel.map = null; Travel.scene.clear(); Caravans.deals.clear(); Stall.out.clear(); Stall.least.clear(); Diplomacy.st = new Diplomacy.State(); }

    private PlayerMock seller(int n) {
        PlayerMock p = player();
        p.getInventory().clear();
        for (int left = n; left > 0; left -= 64) p.getInventory().addItem(Items.make(food, Math.min(64, left)));
        String id = Stall.pack(p).keySet().iterator().next();
        Stall.out.put(p.getUniqueId().toString(), new LinkedHashMap<>(Map.of(id, n)));
        Stall.least.put(p.getUniqueId().toString(), 0.1);
        return p;
    }

    private static Random never() { return new Random() { @Override public double nextDouble() { return 0.99; } }; }
    private static Random always() { return new Random() { @Override public double nextDouble() { return 0; } }; }

    @Test
    void theCustomersComeAndPayForStartingIt() {
        PlayerMock p = seller(60);
        Character c = plugin.character(p);
        double clock = c.clock;
        plugin.barter.store.leave.put(TOWN, 10);
        String r = Stall.day(plugin, p, TOWN, never());
        assertTrue(r.contains("sold ") && r.contains("tax") && r.contains("in your hand"), r);
        assertTrue(Casino.roundsWorth(p) > 0, "paid in rounds");
        assertTrue(plugin.barter.store.change.get(p.getUniqueId().toString()) < Barter.round(), "less than a round waits");
        assertEquals(clock + Stall.HOURS, c.clock, 1e-9, "a day of his");
        int left = Stall.pack(p).values().stream().mapToInt(x -> x).sum();
        assertTrue(left < 60, "gone from his pack");
        double u = Caravans.exact(plugin.barter, TOWN, "Food", 3, 1, false, c.skill("Economy"), 0, Caravans.economyAt(TOWN), Talks.INITIATOR),
                w = Caravans.exact(plugin.barter, TOWN, "Food", 3, 1, false, c.skill("Economy"), 0, Caravans.economyAt(TOWN), -Talks.INITIATOR);
        assertTrue(u > w, "better than walking up to them");
    }

    @Test
    void aDaySellsNoMoreThanATenthOfTheMarketAndNothingUnderHisPrice() {
        PlayerMock p = seller(1200);
        double size = Barter.size(TOWN, "Food");
        int v = Talks.value("Food", 3, 1);
        Stall.day(plugin, p, TOWN, never());
        int sold = 1200 - Stall.pack(p).values().stream().mapToInt(x -> x).sum();
        assertTrue(sold > 0 && sold < 1200, "a day is not enough for so much");
        assertTrue(sold * v <= Caravans.STALL_DAY * size + 1e-6, sold + " x " + v + " of " + size);
        Stall.least.put(p.getUniqueId().toString(), 3.0);
        assertTrue(Stall.day(plugin, p, TOWN, never()).contains("nobody paid your price"));
    }

    @Test
    void leaveIsAskedForOrFined() {
        PlayerMock p = seller(20);
        Character c = plugin.character(p);
        c.points[Rules.skillIndex("Rhetorics")] = -200;
        assertTrue(Stall.ask(plugin.barter, c, TOWN).startsWith("! the leader"));
        assertFalse(Stall.leave(plugin.barter, TOWN));
        assertTrue(Stall.day(plugin, p, TOWN, always()).contains("a fine"));
        c.points[Rules.skillIndex("Rhetorics")] = 200;
        assertTrue(Stall.ask(plugin.barter, c, TOWN).startsWith("! it was just tried: again in 7 days"));
        c.tries.clear();
        assertTrue(Stall.ask(plugin.barter, c, TOWN).contains("7 days"));
        assertTrue(Stall.leave(plugin.barter, TOWN));
        Diplomacy.clock = () -> 18;
        assertFalse(Stall.leave(plugin.barter, TOWN), "over");
        Caravans.Deal d = new Caravans.Deal();
        Caravans.deals.put(TOWN, d);
        assertTrue(Stall.leave(plugin.barter, TOWN), "his deal is leave enough");
        d.closed = true; d.demand = 5;
        assertTrue(Stall.day(plugin, p, TOWN, never()).startsWith("!"));
    }

    @Test
    void itsPage() {
        PlayerMock p = seller(5);
        Stall.out.clear();
        Stall.page(plugin, p, TOWN);
        assertTrue(page().text().contains("nothing is put out"));
        click(page().labels().stream().filter(l -> l.startsWith("Put out")).findFirst().orElseThrow());
        assertTrue(page().text().contains("Put out: 5 x"));
        click("Stand there a day");
        assertTrue(page().title().contains("Your stall"));
    }
}
