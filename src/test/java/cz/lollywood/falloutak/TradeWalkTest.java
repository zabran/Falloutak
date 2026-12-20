package cz.lollywood.falloutak;

import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 0.257.0, Marek 12-13 (28th): *"we also must asure that you just cannot sell it back immediately for profit, just due to that effect.
 * Buying it should get more expensive as the trade would change how dear it is, same with selling."*; *"Currency - yes, lets make 9 mm
 * default."*; Gambling *"derived skill from Economy+Luck"*.
 */
class TradeWalkTest extends MockGame {

    static final String BALL = Barter.NINE.get(2), REMAN = Barter.NINE.get(0);

    /** A tier III made thing that is not money. */
    static String good() {
        for (Production.Design d : Production.DESIGNS.values()) if (d.tier == 3 && !Barter.absolute(Items.madeId(d))) return Items.madeId(d);
        throw new AssertionError("no tier III design");
    }

    /** A made thing that is not money, worth about {@code w} (93: a factory knife is ~8 000 now, more than a pack of rounds). */
    static String goodNear(int w) {
        String best = null;
        for (Production.Design d : Production.DESIGNS.values()) {
            String id = Items.madeId(d);
            if (Barter.absolute(id)) continue;
            if (best == null || Math.abs(Talks.worth(id) - w) < Math.abs(Talks.worth(best) - w)) best = id;
        }
        return best;
    }

    static String madeIn(String category, int tier) {
        for (Production.Design d : Production.DESIGNS.values()) if (d.category.equals(category) && d.tier == tier && d.rarity == 1) return Items.madeId(d);
        throw new AssertionError("no " + category);
    }

    @Test
    void otherAmmoCountsLikeThe9mmAtItsPowdersRatio() {
        PlayerMock p = player();
        Barter.Screen s = open(p);
        String r556 = madeIn("5.56x45 rounds", 1), lr = madeIn(".22 LR rounds", 1), big = madeIn("12.7 mm rounds", 1), arrow = madeIn("Arrows", 1);
        int R = Barter.round();   // 160: the reman's worth by the year
        assertEquals(R, Barter.value(REMAN));
        assertEquals(2 * R, Barter.value(r556), "29th: a clear ratio, the Ammo it is made of: two 9 mm");
        assertEquals(Math.max(1, Math.round(R / 2.0)), Barter.value(lr), "two .22 LR from one Ammo: half");
        assertEquals(5 * R, Barter.value(big), "five");
        assertTrue(Barter.ammo(r556) && !Barter.currency(r556) && Barter.absolute(r556) && !Barter.ammo(arrow), "an arrow is goods");
        assertEquals(2 * R, plugin.barter.price(s, r556));
        assertEquals(2 * R, plugin.barter.worth(s, r556), "at its worth both ways");
        s.mine.put(r556, 30);
        assertEquals(60 * R, plugin.barter.mineSum(s), "never moving the market");
        plugin.barter.moveAll(s, Map.of(r556, 30), Map.of());
        assertEquals(0, plugin.barter.dev(s.town, Barter.typeOf(r556)), 1e-9);
    }

    @BeforeEach
    void map() { Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() { Travel.map = null; Travel.file = null; Travel.scene.clear(); Talks.tradingWith = null; Talks.wares.clear(); Talks.credit = 0; Talks.bartered = false; Talks.broke = false; Talks.lost = 0; Talks.gambler = null; Talks.gambleLost = 0; Talks.road.clear(); Talks.boughtAt.clear(); }

    private Barter.Screen open(PlayerMock p) {
        Travel.Met m = new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("traders"), "trade", 3), true);
        Travel.scene.add(m);
        Talks.tradeMenu(plugin, p, m);
        plugin.barter.store.markets.clear();
        return (Barter.Screen) p.getOpenInventory().getTopInventory().getHolder();
    }

    private static int count(PlayerMock p, String id) {
        int n = 0;
        for (ItemStack it : p.getInventory().getContents()) if (it != null && id.equals(Items.id(it))) n += it.getAmount();
        return n;
    }

    @Test
    void eachUnitTakenCostsMoreAndEachSoldFetchesLess() {
        PlayerMock p = player();
        Barter.Screen s = open(p);
        String g = good();
        Talks.wares.put(g, 20);
        int first = plugin.barter.price(s, g);
        for (int k = 0; k < 10; k++) assertTrue(plugin.barter.want(s, g));
        int ten = plugin.barter.theirsSum(s);
        assertTrue(ten > 10 * first, "the stock drains as he takes: " + ten + " > 10 x " + first);
        s.theirs.clear();
        s.mine.put(g, 10);
        int sold = plugin.barter.mineSum(s);
        assertTrue(sold < 10 * plugin.barter.worth(s, g), "the market floods as he sells: " + sold);
        s.mine.clear();
    }

    /** Buys ten of a thing worth ~100, then asks what they would give for the same ten. */
    private int[] roundTrip(PlayerMock p, boolean road) {
        Barter.Screen s = open(p);
        if (road) s.town = null;
        String g = goodNear(100);
        Talks.wares.put(g, 20);
        for (int k = 0; k < 20; k++) p.getInventory().addItem(Items.make(REMAN, 64));
        for (int k = 0; k < 10; k++) plugin.barter.want(s, g);
        int paid = plugin.barter.theirsSum(s);
        assertTrue(plugin.barter.pay(s).contains("9 mm"), "the currency pays the difference");
        assertTrue(plugin.barter.mineSum(s) >= paid, "the purse covers it: " + plugin.barter.mineSum(s) + " / " + paid + " for 10 " + g);
        assertFalse(plugin.barter.deal(s).startsWith("!"));
        assertEquals(10, count(p, g));
        s.mine.put(g, 10);
        int back = plugin.barter.mineSum(s);
        s.mine.clear();
        return new int[]{paid, back};
    }

    @Test
    void nothingBoughtSellsStraightBackForMore() {
        for (boolean road : new boolean[]{false, true}) {
            PlayerMock p = player();
            int[] r = roundTrip(p, road);
            assertTrue(r[1] <= r[0], (road ? "the road" : "the town") + ": paid " + r[0] + ", back " + r[1]);
            noMap(); map();
        }
        PlayerMock rich = player();   // Economy far above theirs: they ask under a thing's worth and pay over it (20th) ...
        plugin.character(rich).points[Rules.skillIndex("Economy")] = 250;
        int[] r = roundTrip(rich, false);
        assertTrue(r[1] <= r[0], "... yet what he bought of them they take back at most at what he paid: " + r[0] + " / " + r[1]);
    }

    @Test
    void theWalkAloneNeverPaysARoundTripInOneDeal() {
        PlayerMock p = player();
        Barter.Screen s = open(p);
        s.mine.put(good(), 10);
        s.theirs.put(good(), 10);
        int[] sm = plugin.barter.sums(s, null);
        assertTrue(sm[1] >= sm[0], "selling ten and buying ten back costs him: " + sm[0] + " / " + sm[1]);
        s.mine.clear();
        s.theirs.clear();
    }

    @Test
    void theCurrencyIsTheNineMillimetreRound() {
        int R = Barter.round();   // 160: the reman's worth by the year
        assertEquals(R, Barter.value(REMAN));
        assertEquals(Talks.worth(Barter.NINE.get(1)), Barter.value(Barter.NINE.get(1)));   // 93: by the work (its parts)
        assertEquals(Talks.worth(BALL), Barter.value(BALL), "93: nothing makes a factory round now: three reloads' work (the tier step)");
        assertTrue(Barter.value(BALL) > Barter.value(Barter.NINE.get(1)) && Barter.value(Barter.NINE.get(1)) >= Barter.value(REMAN));
        assertEquals(27 * R + " (27x 9mm)", Barter.money(27 * R));
        assertTrue(Barter.money(3 * R + R / 2).endsWith(" (3.5x 9mm)"), Barter.money(3 * R + R / 2));
        PlayerMock p = player();
        open(p);
        assertTrue(Talks.wares.getOrDefault(REMAN, 0) >= 20, "every trader carries rounds to pay with");
        Barter.Screen s = (Barter.Screen) p.getOpenInventory().getTopInventory().getHolder();
        assertEquals(Barter.value(BALL), plugin.barter.price(s, BALL), "money counts at its worth: no difference on it");
        assertEquals(R, plugin.barter.worth(s, REMAN));
        s.mine.put(REMAN, 30);
        assertEquals(30 * R, plugin.barter.mineSum(s), "and it does not flood the market");
        s.mine.clear();
    }

    @Test
    void gamblingIsHalfEconomyAndThreeLuck() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        int l = c.attr(Rules.L, false);
        assertEquals(c.skill("Economy") / 2 + 3 * l + c.skillBonus("Gambling", false), c.skill("Gambling"), 1e-9);
        double g = c.skill("Gambling");
        c.points[Rules.skillIndex("Economy")] += 40;
        assertEquals(g + 20, c.skill("Gambling"), 1e-9, "it grows with Economy");
        c.points[Rules.skillIndex("Gambling")] = 12;
        assertEquals(g + 20, c.skill("Gambling"), 1e-9, "points of its own count for nothing");
        int before = c.unspentSkillPoints;
        c.tags.add("Gambling");
        c.migrate();
        assertEquals(before + 12, c.unspentSkillPoints, "an old save's Gambling points come back to spend");
        assertEquals(0, c.points[Rules.skillIndex("Gambling")]);
        assertFalse(c.tags.contains("Gambling"));
        assertFalse(Forms.taggable(c).contains("Gambling"), "no tag");
    }
}
