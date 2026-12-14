package cz.lollywood.falloutak;

import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 112 (Marek 12-12, 17th: *"pickpocketing and trading should work on opening some inventory as well."*): the barter on Fallout 2's
 * screen: their wares, your offer, their offer, the deal, no change.
 */
class BarterTest extends MockGame {

    @BeforeEach
    void map() { Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() { Barter.MARKET_SCALE = 1; Travel.map = null; Travel.file = null; Travel.scene.clear(); Talks.tradingWith = null; Talks.wares.clear(); Talks.credit = 0; Talks.bartered = false; Bees.queenForSale = false; }

    static final String LEATHER = Items.storeId("Textile", 2, 1, "Tanned leather");

    private Barter.Screen open(PlayerMock p) {
        Travel.Met m = new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("traders"), "trade", 3), true);
        Travel.scene.add(m);
        Talks.tradeMenu(plugin, p, m);
        assertTrue(p.getOpenInventory().getTopInventory().getHolder() instanceof Barter.Screen, "the barter screen opens");
        return (Barter.Screen) p.getOpenInventory().getTopInventory().getHolder();
    }

    private static int count(PlayerMock p, String id) {
        int n = 0;
        for (ItemStack it : p.getInventory().getContents()) if (it != null && id.equals(Items.id(it))) n += it.getAmount();
        return n;
    }

    private static int slotOf(Barter.Screen s, String id, java.util.function.IntPredicate where) {
        for (int k = 0; k < 54; k++) if (where.test(k) && id.equals(s.slot[k])) return k;
        return -1;
    }

    @Test
    void theScreensThreePlacesAndItsMiddle() {
        int wares = 0, mine = 0, theirs = 0;
        for (int k = 0; k < 54; k++) {
            int n = (Barter.wareSlot(k) ? 1 : 0) + (Barter.mineSlot(k) ? 1 : 0) + (Barter.theirsSlot(k) ? 1 : 0);
            assertTrue(n <= 1, "slot " + k + " is one place at most");
            if (k % 9 == Barter.MID) assertEquals(0, n, "the middle column is the sums and buttons");
            wares += Barter.wareSlot(k) ? 1 : 0; mine += Barter.mineSlot(k) ? 1 : 0; theirs += Barter.theirsSlot(k) ? 1 : 0;
        }
        assertEquals(24, wares);
        assertEquals(12, mine);
        assertEquals(12, theirs);
    }

    @Test
    void yourOfferForTheirsWhenItIsWorthAsMuchAndNoChange() {
        PlayerMock p = player();
        p.getInventory().addItem(Items.make(LEATHER, 5));
        Barter.Screen s = open(p);
        Barter.MARKET_SCALE = 0.2;   // a small market: a cheap leather's flood shows past the rounding
        plugin.barter.move(s.town, "Textile", plugin.barter.room(s.town, "Textile") * Barter.size(s.town, "Textile"));   // 36th: its stock-up filled first
        Character c = plugin.character(p);
        int each = plugin.barter.worth(s, LEATHER);
        double d = Talks.diff(c.skill("Economy"), Talks.TRADERS, true, 0) - Barter.PLENTY * Barter.plenty("Textile", s.land);
        assertEquals((int) Math.floor(Talks.value(2, 1) * Talks.sellFactor(d)), each, "his Economy against a base's 100, -50 he starts it (21st), the land's leather (20th)");
        // one leather onto the offer from his inventory, then the stack
        ItemStack stack = java.util.Arrays.stream(p.getInventory().getContents()).filter(x -> x != null && LEATHER.equals(Items.id(x))).findFirst().orElseThrow();
        plugin.barter.click(s, p.getInventory(), 0, stack, false);
        assertEquals(1, s.mine.get(LEATHER));
        assertEquals(4, count(p, LEATHER));
        stack = java.util.Arrays.stream(p.getInventory().getContents()).filter(x -> x != null && LEATHER.equals(Items.id(x))).findFirst().orElseThrow();
        plugin.barter.click(s, p.getInventory(), 0, stack, true);
        assertEquals(5, s.mine.get(LEATHER), "shift: the whole stack");
        assertEquals(0, count(p, LEATHER));
        assertTrue(plugin.barter.mineSum(s) < 5 * each && 3 * plugin.barter.mineSum(s) >= 2 * 5 * each, "each one sold floods the market a little (28th): " + plugin.barter.mineSum(s));
        Barter.MARKET_SCALE = 1;
        int back = slotOf(s, LEATHER, Barter::mineSlot);
        assertTrue(back >= 0);
        plugin.barter.click(s, s.inv, back, null, false);
        assertEquals(4, s.mine.get(LEATHER), "one taken back");
        assertEquals(1, count(p, LEATHER));
        // the cheapest ware onto their offer
        String cheapest = null;
        for (String w : Talks.wares.keySet()) if (cheapest == null || plugin.barter.price(s, w) < plugin.barter.price(s, cheapest)) cheapest = w;
        int left = Talks.wares.get(cheapest), price = plugin.barter.price(s, cheapest);
        plugin.barter.click(s, s.inv, slotOf(s, cheapest, Barter::wareSlot), null, false);
        assertEquals(1, s.theirs.get(cheapest));
        assertEquals(left - 1, Talks.wares.get(cheapest), "off their wares");
        assertEquals(price, plugin.barter.theirsSum(s));
        if (plugin.barter.mineSum(s) < price) {
            assertTrue(plugin.barter.click(s, s.inv, Barter.DEAL, null, false).startsWith("! your offer"), "short: no deal");
            return;
        }
        int had = count(p, cheapest);
        String r = plugin.barter.click(s, s.inv, Barter.DEAL, null, false);
        assertTrue(r.startsWith("The deal: 4 x Tanned leather"), r);
        assertEquals(4 * each > price, r.contains("no change"), "no change: " + r);
        assertEquals(had + 1, count(p, cheapest), "the ware is his");
        assertTrue(s.mine.isEmpty() && s.theirs.isEmpty());
        assertEquals(1, count(p, LEATHER), "his offer is theirs");
        assertTrue(Talks.bartered);
        assertEquals("leave", plugin.barter.click(s, s.inv, Barter.LEAVE, null, false));
        assertTrue(plugin.barter.leave(s).startsWith("Over the deal they tell you"), "their news after a deal");
        assertTrue(Travel.scene.isEmpty(), "the traders go their way");
    }

    @Test
    void nothingTheirsNoDealAndClosingGivesBothOffersBack() {
        PlayerMock p = player();
        p.getInventory().addItem(Items.make(LEATHER, 2));
        Barter.Screen s = open(p);
        assertTrue(plugin.barter.offer(s, LEATHER, 2));
        assertTrue(plugin.barter.deal(s).startsWith("! take something"));
        String ware = Talks.wares.keySet().iterator().next();
        int left = Talks.wares.get(ware);
        assertTrue(plugin.barter.want(s, ware));
        plugin.barter.giveBack(s);
        assertEquals(2, count(p, LEATHER), "his back");
        assertEquals(left, Talks.wares.get(ware), "theirs back among the wares");
        assertFalse(Travel.scene.isEmpty(), "the traders still there");
    }

    @Test
    void aYoungQueenIsAWare() {   // RULED 12-03 (2), now on the screen
        PlayerMock p = player();
        Character c = plugin.character(p);
        Bees.queenForSale = true;
        p.getInventory().addItem(Items.make(Items.storeId("Textile", 2, 1, "Tanned leather"), 64));
        Barter.Screen s = open(p);
        Bees.queenForSale = true;   // the stock's own draw may have taken it away
        plugin.barter.render(s);
        assertTrue(slotOf(s, Barter.QUEEN, Barter::wareSlot) >= 0, "among their wares");
        plugin.barter.click(s, s.inv, slotOf(s, Barter.QUEEN, Barter::wareSlot), null, false);
        assertEquals(Bees.price(c), plugin.barter.theirsSum(s));
        plugin.barter.offer(s, LEATHER, 64);
        if (plugin.barter.mineSum(s) < Bees.price(c)) return;   // a dear queen: not this test's question
        assertTrue(plugin.barter.deal(s).contains("a young bee queen"));
        assertEquals(Bees.YOUNG, c.beeQueen);
        assertFalse(Bees.queenForSale);
        assertEquals(0, Talks.credit, "no credit left over");
    }

    @Test
    void theirBandSetsThePricesAndAHostileBandWillNotTrade() {
        PlayerMock p = player();
        Barter.Screen s = open(p);
        String ware = Talks.wares.keySet().iterator().next();
        int neutral = plugin.barter.price(s, ware);
        Reputation.change("traders", 50, "saved a caravan", "GM");
        assertTrue(plugin.barter.price(s, ware) < neutral, "an ally (+50 in the difference): cheaper");
        p.closeInventory();
        Reputation.change("traders", -80, "robbed a caravan", "GM");
        Talks.tradeMenu(plugin, p, s.m);
        assertTrue(page().text().contains("will not trade with you"), page().text());
        var top = p.getOpenInventory().getTopInventory();
        assertFalse(top != null && top.getHolder() instanceof Barter.Screen, "no screen");
    }
}
