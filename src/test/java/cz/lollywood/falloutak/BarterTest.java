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

    /** 296 (the 285th: *"what you still pay for is getting one when you do not have any ... and the service in buying well conditioned gun"*): a gun's seller asks his four hours on top, nobody pays them to a stranger; the arms' worth goes by the years. */
    @Test
    void aGunCostsItsSellersHoursToo() {
        PlayerMock p = player();
        Barter.Screen s = open(p);
        String gun = made("9mm pistol"), knife = made("Combat knife"), bow = made("Self bow");
        assertEquals(Talks.SERVICE * Talks.K, Talks.service(gun), 1e-9);
        assertTrue(Talks.service(gun) > 0);
        assertEquals(0, Talks.service(knife), 1e-9);
        assertEquals(0, Talks.service(bow), 1e-9);
        assertEquals(0, Talks.service(made("Pipe pistol")), 1e-9);
        assertEquals(0, Talks.service(made("9x19 ball")), 1e-9);
        double f = Talks.buyFactor(Talks.diff(plugin.character(p).skill("Economy"), Talks.TRADERS, false, 0));
        assertTrue(plugin.barter.price(s, gun) > Talks.worthD(gun) * f * 0.5 + Talks.service(gun) * 0.5, "its parts and his work");
        assertTrue(plugin.barter.worth(s, gun) < plugin.barter.price(s, gun), "never a pump");
        for (var e : Talks.BY_YEAR.entrySet()) {
            assertEquals(e.getValue()[0], Talks.yearWorth(e.getKey(), 0), 1e-9, e.getKey());
            assertEquals(e.getValue()[e.getValue().length - 1], Talks.yearWorth(e.getKey(), 99), 1e-9);
            double mid = (Talks.WORTH_YEARS[0] + Talks.WORTH_YEARS[1]) / 2;
            assertEquals((e.getValue()[0] + e.getValue()[1]) / 2, Talks.yearWorth(e.getKey(), mid), 1e-9, "a line between the years");
        }
        assertFalse(Talks.BY_YEAR.isEmpty());
        assertNull(Talks.yearWorth("Wood|1|1", 3));
    }

    private static String made(String name) { return Items.madeId(Production.DESIGNS.values().stream().filter(d -> d.name.equals(name)).findFirst().orElseThrow()); }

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
        assertEquals((int) Math.floor(Talks.value("Textile", 2, 1) * Talks.sellFactor(d)), each, "his Economy against a base's 100, -50 he starts it (21st), the land's leather (20th)");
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
        Reputation.values.clear();   // the static numbers start neutral, whatever another test in this JVM left (seen at 0.283.0)
        Reputation.ledger.clear();
        PlayerMock p = player();
        Barter.Screen s = open(p);
        String ware = Talks.wares.keySet().stream().filter(w -> !Barter.absolute(w)).max(java.util.Comparator.comparingInt(Barter::value)).orElseThrow();   // a dear one: rounding hides nothing; no currency, no rounds (one price for all: seen at 0.383.0)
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

    @Test
    void aTownPricesAMadeThingAsItsParts() {
        // 161 (a), THE MONEY PUMP (12-17): as "Gear" a weapon sold at the middling x1 where its parts sold at x0.5 (a land rich in
        // parts): buy the parts, assemble at the base, sell the weapon. Its market is now its parts' kinds by their worth's share.
        Talks.loadWorths();
        PlayerMock p = player();
        Barter.Screen s = open(p);
        String id = Items.madeId(Production.design("Rifles", "Hunting rifle"));
        java.util.Map<String, Double> k = Barter.kindsOf(id);
        assertEquals(1.0, k.values().stream().mapToDouble(Double::doubleValue).sum(), 1e-9);
        assertTrue(k.containsKey("Firearm parts") && !k.containsKey("Gear"), k.toString());
        int before = plugin.barter.price(s, id);
        plugin.barter.move(s.town, "Gear", 50 * Barter.size(s.town, "Gear"));
        assertEquals(before, plugin.barter.price(s, id), "the old Gear kind no longer moves it");
        plugin.barter.move(s.town, "Firearm parts", 50 * Barter.size(s.town, "Firearm parts"));
        assertTrue(plugin.barter.price(s, id) < before, "a town flooded with gun parts sells the gun cheaper: " + before + " -> " + plugin.barter.price(s, id));
        assertEquals(java.util.Map.of("Rounds", 1.0), Barter.kindsOf(Items.madeId(Production.design("Rifle rounds", "Rifle reloads"))));
    }

    @Test
    void everyMadeThingIsWorthExactlyItsParts() {
        // 161 (a), THE MONEY PUMP (12-17): the buyers' cap is gone; a weapon or a piece is always its parts' worth over its batch, so
        // nothing bought whole and taken apart at the base sells dearer as parts (or the other way)
        Talks.loadWorths();
        int n = 0;
        for (Production.Design d : Production.DESIGNS.values()) {
            if (d.parts.isEmpty()) continue;
            double s = 0;
            for (Production.Part p : d.parts) s += p.count * Talks.valueD(p.type, p.tier, p.rarity(d));   // A9: exact
            assertEquals(Math.max(1, Math.round(s / Math.max(1, d.makes))), Talks.worth(Items.madeId(d)), d.name);
            n++;
        }
        assertTrue(n > 300, "every design: " + n);
    }

    @Test
    void aWornThingSellsAtItsConditionAndComesBackWorn() {
        // 162 (a), 96th (*"They buy what it is worth"*): a worn gun at its condition's share of its parts, linearly; offered and taken
        // back it keeps its condition (given back new, the offer was a free repair)
        Talks.loadWorths();
        PlayerMock p = player();
        Production.Design d = Production.design("Rifles", "Hunting rifle");
        String id = Items.madeId(d);
        p.getInventory().addItem(Items.made(d, 1, 100));
        p.getInventory().addItem(Items.made(d, 1, 40));
        Barter.Screen s = open(p);
        ItemStack worn = null;
        for (ItemStack it : p.getInventory().getContents()) if (it != null && id.equals(Items.id(it)) && Items.madeCondition(it) < 50) worn = it;
        assertNotNull(worn);
        assertEquals(100, Talks.firstCond(p, id), 1e-9, "the undamaged one first in his pack");
        assertTrue(plugin.barter.offer(s, id, 1, worn), "the clicked one, not the first");
        String key = Barter.key(id, 40);
        assertEquals(1, s.mine.get(key), s.mine.toString());
        assertEquals(id, Barter.idOf(key));
        assertEquals(40, Barter.condOf(key), 1e-9);
        assertEquals(Math.round(Talks.worth(id) * 0.4), Barter.value(key));
        assertEquals(0.4, plugin.barter.worth(s, key) / (double) plugin.barter.worth(s, id), 0.001, "they pay for it 40 % of an undamaged one");
        plugin.barter.unoffer(s, key);
        assertTrue(s.mine.isEmpty());
        double back = -1;
        for (ItemStack it : p.getInventory().getContents()) if (it != null && id.equals(Items.id(it)) && Items.madeCondition(it) < 100) back = Items.madeCondition(it);
        assertEquals(40, back, 1e-9, "back at its condition, not new");
        assertEquals(2, count(p, id));
        assertEquals(id, Barter.key(id, 99.7), "undamaged (the store's 99.5) is its id alone");
        assertEquals(id + Barter.AT + "33.3", Barter.key(id, 33.38), "rounded down: never back better");
    }

    @Test
    void anArmourPieceIsWorthItsPiecesPartsAtItsCondition() {
        // 162 (a): a piece sold for nothing (no worth for an "armour:" item); it is its piece's design, at its condition
        Talks.loadWorths();
        Production.Design d = Production.piece("Metal Armor", "Chest");
        String id = Items.armourId("Metal Armor", "Chest");
        assertEquals(Talks.worth(Items.madeId(d)), Talks.worth(id));
        assertNotNull(Talks.tr(id));
        assertEquals(d.name, Talks.name(id));
        PlayerMock p = player();
        p.getInventory().addItem(Items.atCondition(Items.make(id, 1), 30));
        Barter.Screen s = open(p);
        assertTrue(plugin.barter.offer(s, id, 1));
        assertEquals(Talks.worthAt(id, 30), Barter.value(Barter.key(id, 30)));
        assertEquals(Barter.kindsOf(Items.madeId(d)), Barter.kindsOf(Barter.key(id, 30)), "priced as its parts");
        double c = Talks.takeOne(p, id, null);
        assertEquals(-1, c, 1e-9, "the offer holds it");
        plugin.barter.giveBack(s);
        assertEquals(30, Talks.takeOne(p, id, null), 1e-9, "given back at its condition");
    }

    @Test
    void aRepairKitMendsAtMostItsOwnWorthAndATollTakesAWornThingAtItsCondition() {
        // 162 (a), 96th (*"repair repairs what it is worth as well"*): the armour kit's points, at most its worth of the piece's
        Talks.loadWorths();
        int kit = Talks.worth("gear:Armour repair kit");
        for (String set : new String[]{"Leather Armor", "Power Armor"}) {
            Character.Worn w = new Character.Worn(set, "Chest", 50, Character.STANDARD, "", 1);
            double full = Combat.kitRepair(50, 100, false) - 50, cap = 100.0 * kit * 3 / Talks.worth(Items.armourId(set, "Chest"));
            assertEquals(Math.min(full, cap), Menus.kitGain(w, 100, false), 1e-9, set + ": a master gets three times an unskilled hand's");
        }
        Character.Worn pa = new Character.Worn("Power Armor", "Chest", 50, Character.STANDARD, "", 1);
        assertTrue(Menus.kitGain(pa, 100, false) < 3, "a sliver on power armour");
        assertEquals(3 * Menus.kitGain(pa, 0, false), Menus.kitGain(pa, 100, false), 1e-9, "97th: the skill gets more from the same kit");
        // a toll or a fine: the one he gives at its condition
        String gun = Items.madeId(Production.design("Rifles", "Hunting rifle"));
        assertEquals(Talks.worthAt(gun, 25), Talks.takenAt(gun, null, 25));
        assertEquals(Talks.worth(gun), Talks.takenAt(gun, null, 100));
    }
}
