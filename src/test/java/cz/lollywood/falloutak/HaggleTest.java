package cz.lollywood.falloutak;

import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 0.260.0, Marek 12-13 (28th): *"players can be given a default price from merchant and can haggle as a minigame ... with his Economy tells
 * the player some about interval where they think the merchant could stil accept, based on the currently haggled. And when player haggles
 * too long, merchant may get angry and give him worse price or deny the trade completely (or maybe even decrease their reputation)."*
 */
class HaggleTest extends MockGame {

    @BeforeEach
    void map() { Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() {
        Travel.map = null; Travel.file = null; Travel.scene.clear(); Talks.tradingWith = null; Talks.wares.clear(); Talks.credit = 0; Talks.bartered = false;
        Talks.broke = false; Talks.lost = 0; Talks.gambler = null; Talks.gambleLost = 0; Talks.road.clear(); Talks.boughtAt.clear();
        Talks.ask = 1; Talks.angry = 0; Talks.haggles = 0;
    }

    private Barter.Screen open(PlayerMock p) {
        Travel.Met m = new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("traders"), "trade", 3), true);
        Travel.scene.add(m);
        Talks.tradeMenu(plugin, p, m);
        plugin.barter.store.markets.clear();
        Barter.Screen s = (Barter.Screen) p.getOpenInventory().getTopInventory().getHolder();
        Talks.wares.put(TradeWalkTest.good(), 5);
        Talks.slack = 0.2;
        Talks.patience = 2;
        Talks.hagglePos = 0.5;
        for (int k = 0; k < 8; k++) p.getInventory().addItem(Items.make(TradeWalkTest.REMAN, 64));
        return s;
    }

    private static int count(PlayerMock p, String id) {
        int n = 0;
        for (ItemStack it : p.getInventory().getContents()) if (it != null && id.equals(Items.id(it))) n += it.getAmount();
        return n;
    }

    /** His offer in remanufactured rounds, as near as they go to {@code share} of their price. */
    private int offer(Barter.Screen s, double share) {
        s.mine.clear();
        int target = (int) Math.ceil(plugin.barter.theirsSum(s) * share);
        int r = Barter.round();   // 160: the reman's worth by the year
        s.mine.put(TradeWalkTest.REMAN, (target + r - 1) / r);
        return plugin.barter.mineSum(s);
    }

    @Test
    void anOfferAtTheirFloorIsTaken() {
        PlayerMock p = player();
        Barter.Screen s = open(p);
        String g = TradeWalkTest.good();
        plugin.barter.want(s, g);
        int theirs = plugin.barter.theirsSum(s);
        int mine = offer(s, 0.81);
        assertTrue(mine < theirs);
        String r = plugin.barter.haggle(s, new Random(1));
        assertTrue(r.startsWith("They take your offer. The deal: "), r);
        assertEquals(1, count(p, g));
        assertEquals(1, Talks.ask, 1e-9, "the next deal opens at their price");
    }

    @Test
    void underItTheyComeHalfwayThenLoseTheirPatience() {
        PlayerMock p = player();
        Barter.Screen s = open(p);
        plugin.barter.want(s, TradeWalkTest.good());
        int theirs = plugin.barter.theirsSum(s);
        offer(s, 0.5);
        String r = plugin.barter.haggle(s, new Random(1));
        assertTrue(r.startsWith("They come down to " + Barter.money(Barter.required(theirs))), r);
        assertEquals(0.9, Talks.ask, 1e-9, "halfway from their price to their floor (0.8)");
        assertTrue(r.contains("you judge they might take as little as"), r);
        Random dearer = new Random(), refuse = new Random();
        dearer.setSeed(seedFor(true));
        refuse.setSeed(seedFor(false));
        int rep = Reputation.of(s.m.e.kind().key());
        r = plugin.barter.haggle(s, dearer);
        assertTrue(r.startsWith("! you have haggled too long: annoyed, they now ask"), r);
        assertEquals(Barter.ANGRY_DEARER, Talks.ask, 1e-9);
        assertTrue(plugin.barter.haggle(s, new Random(1)).startsWith("! they haggle no more"));
        Talks.angry = 0; Talks.ask = 0.9; Talks.haggles = 1;
        r = plugin.barter.haggle(s, refuse);
        assertTrue(r.startsWith("! you have haggled too long: they will not deal with you any more"), r);
        assertEquals(rep - 1, Reputation.of(s.m.e.kind().key()), "their faction thinks less of him");
        offer(s, 2);
        assertTrue(plugin.barter.deal(s).startsWith("! they will not deal with you any more"), "not even at their price");
        Reputation.change(s.m.e.kind().key(), 1, "the test", "the test");
    }

    private static long seedFor(boolean first) {
        for (long k = 0; ; k++) if (new Random(k).nextBoolean() == first) return k;
    }

    @Test
    void hisEconomyJudgesTheirFloorAndAChangeStartsOver() {
        PlayerMock p = player();
        Barter.Screen s = open(p);
        String g = TradeWalkTest.good();
        plugin.barter.want(s, g);
        double[] j = plugin.barter.judged(s);
        assertTrue(j[0] <= 0.8 && 0.8 <= j[1], "the band holds their floor: " + j[0] + "-" + j[1]);
        plugin.character(p).points[Rules.skillIndex("Economy")] = 200;
        double[] k = plugin.barter.judged(s);
        assertTrue(k[1] - k[0] < j[1] - j[0], "a better trader judges closer");
        offer(s, 0.5);
        plugin.barter.haggle(s, new Random(1));
        assertTrue(Talks.ask < 1);
        plugin.barter.want(s, g);
        assertEquals(1, Talks.ask, 1e-9, "their offer changed: back to their price");
        s.mine.clear();
        int stacks = (int) Math.ceil(plugin.barter.theirsSum(s) / (64.0 * plugin.barter.worth(s, Barter.NINE.get(2)))) + 1;   // a factory knife
        for (int n = 0; n < stacks; n++) p.getInventory().addItem(Items.make(Barter.NINE.get(2), 64));   // (12-16, 129 ON: ~13 000)
        assertTrue(plugin.barter.pay(s).contains("9 mm"));
        assertTrue(plugin.barter.mineSum(s) >= plugin.barter.theirsSum(s), "the rounds pay what they ask now: " + plugin.barter.mineSum(s) + " / " + plugin.barter.theirsSum(s));
    }
}
