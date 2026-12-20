package cz.lollywood.falloutak;

import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 0.261.0, Marek 12-13 (28th): *"Appraisal - yes! Great idea! ... some could present them as better than they are and want players to pay
 * more. During trade, appraisel is rolled/checked automatically and if player succeed, they know the exact stats and this entire mechanics
 * is ignored, if not, they may be presented different item and buy overpriced handgun thinking it is a plasma cannon."*
 */
class AppraisalTest extends MockGame {

    @BeforeEach
    void map() { Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() {
        Travel.map = null; Travel.file = null; Travel.scene.clear(); Talks.tradingWith = null; Talks.wares.clear(); Talks.credit = 0; Talks.bartered = false;
        Talks.broke = false; Talks.lost = 0; Talks.gambler = null; Talks.gambleLost = 0; Talks.road.clear(); Talks.boughtAt.clear(); Talks.passedOff.clear();
        Talks.appraisedBy.clear(); Talks.ask = 1; Talks.angry = 0; Talks.haggles = 0; Appraisal.base = 0;
    }

    private Barter.Screen open(PlayerMock p) {
        Travel.Met m = new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("traders"), "trade", 3), true);
        Travel.scene.add(m);
        Talks.tradeMenu(plugin, p, m);
        plugin.barter.store.markets.clear();
        return (Barter.Screen) p.getOpenInventory().getTopInventory().getHolder();
    }

    /** A die that always rolls this (0-1). */
    static Random rolls(double v) { return new Random() { @Override public double nextDouble() { return v; } }; }

    static String name(ItemStack it) { return PlainTextComponentSerializer.plainText().serialize(it.getItemMeta().displayName()); }

    @Test
    void theItemsOwnSkillOrEconomyLooksItOver() {
        String food = MarketResearchTest.first("Food");
        assertEquals("Survival", Appraisal.skillOf(food));
        assertEquals("Guns", Appraisal.skillOf(Barter.NINE.get(0)), "a made thing's own skill");
        Character c = AirTest.human();
        int tier = Talks.tr(food)[0];
        assertEquals(Math.max(5, Math.min(95, Math.max(30 + c.skill("Survival") - 20 * tier, 30 + c.skill("Economy") - 30 * tier))), Appraisal.chance(c, food), 1e-9);
        double before = Appraisal.chance(c, food);
        c.points[Rules.skillIndex("Survival")] += 30;
        assertTrue(Appraisal.chance(c, food) > before || before == 95, "the item's skill helps");
    }

    @Test
    void whoCheatsDependsOnReputationBusinessAndHowFrequentedThePlaceIs() {
        Appraisal.base = Appraisal.CHEAT;
        PlayerMock p = player();
        Barter.Screen s = open(p);
        double inTown = Appraisal.cheatChance(plugin.barter, s);
        assertEquals(Appraisal.CHEAT - Appraisal.FREQUENTED, inTown, 1e-9, "a town's market");
        s.town = null;
        assertEquals(Appraisal.CHEAT, Appraisal.cheatChance(plugin.barter, s), 1e-9, "the open road");
        Reputation.change(s.m.e.kind().key(), -5, "the test", "the test");
        assertEquals(Appraisal.CHEAT + Appraisal.BAD_REP, Appraisal.cheatChance(plugin.barter, s), 1e-9, "they think little of him");
        plugin.barter.store.losses.put(s.m.e.kind().key(), Barter.WEAKEN);
        assertEquals(Appraisal.CHEAT + Appraisal.BAD_REP + Appraisal.BAD_BUSINESS, Appraisal.cheatChance(plugin.barter, s), 1e-9, "business goes badly");
        plugin.barter.store.losses.clear();
    }

    @Test
    void aMissedAppraisalPaysForTheBetterAndGetsTheWorse() {
        PlayerMock p = player();
        Barter.Screen s = open(p);
        String[] f = foodWithBetter();
        String real = f[0], shown = f[1];
        Talks.wares.put(real, 4);
        assertTrue(Barter.value(shown) > Barter.value(real));
        Talks.wares.remove(shown);   // the trader's random stock may carry the better one already (then nothing is passed off)
        assertTrue(Appraisal.passOff(real, shown));
        assertTrue(Talks.wares.containsKey(shown) && !Talks.wares.containsKey(real), "shown as the better");
        assertTrue(plugin.barter.price(s, shown) > plugin.barter.price(s, real), "at the better one's price");
        plugin.character(p).points[Rules.skillIndex("Economy")] = -100;   // he cannot tell
        plugin.character(p).points[Rules.skillIndex("Survival")] = -100;
        assertTrue(Appraisal.appraise(s, plugin.character(p), rolls(0.5)).isEmpty(), "5 %: missed");
        assertTrue(Talks.passedOff.containsKey(shown));
        int stacks = plugin.barter.price(s, shown) / (64 * Barter.value(TradeWalkTest.REMAN)) + 2;   // a purse for whatever better one it shows
        for (int k = 0; k < stacks; k++) p.getInventory().addItem(Items.make(TradeWalkTest.REMAN, 64));
        plugin.barter.want(s, shown);
        plugin.barter.pay(s);
        int lostBefore = Talks.lost, paid = 0;
        for (var e : s.mine.entrySet()) paid += Barter.value(e.getKey()) * e.getValue();
        assertFalse(plugin.barter.deal(s).startsWith("!"));
        ItemStack got = java.util.Arrays.stream(p.getInventory().getContents()).filter(it -> it != null && shown.equals(Appraisal.claimed(it))).findFirst().orElseThrow();
        assertEquals(real, Items.id(got), "the game reads the real thing");
        assertEquals(name(Items.make(shown, 1)), name(got), "it looks like the better one");
        assertEquals(Barter.value(real) - paid, Talks.lost - lostBefore, "their loss: the real thing's worth");
        plugin.character(p).points[Rules.skillIndex("Economy")] = 100;   // a fair price for it back
        String r = plugin.barter.click(s, p.getInventory(), 0, got, false);
        assertTrue(r.startsWith("They look it over: your " + Talks.name(shown) + " is only a " + Talks.name(real)), r);
    }

    /** 92nd: a food a market trades that has a dearer one of its type to be passed off as (which one moves with the prices: Food III
     *  R1 and R2 cost about the same while the preserving's work is small); {the real one, the better one shown}. */
    static String[] foodWithBetter() {
        String[] best = null;
        for (Production.Named n : Production.TYPES.get("Food").items) {   // the dearest such (a cheap one sells back for nothing)
            String id = Items.storeId("Food", n.tier, n.rarity, n.name);
            String shown = Appraisal.better(id, new Random(3));
            if (shown != null && (best == null || Barter.value(id) > Barter.value(best[0]))) best = new String[]{id, shown};
        }
        assertNotNull(best, "a food with a better one to be passed off as");
        return best;
    }

    @Test
    void aGoodAppraisalSeesThroughForEveryone() {
        PlayerMock p = player();
        Barter.Screen s = open(p);
        String[] f = foodWithBetter();
        String real = f[0], shown = f[1];
        Talks.wares.put(real, 4);
        Talks.wares.remove(shown);   // as above: not already on the counter
        assertTrue(Appraisal.passOff(real, shown));
        plugin.character(p).points[Rules.skillIndex("Economy")] = 300;
        var seen = Appraisal.appraise(s, plugin.character(p), rolls(0.5));
        assertEquals(1, seen.size(), "95 %: seen through");
        assertTrue(seen.get(0).contains("is only a " + Talks.name(real)), seen.get(0));
        assertEquals(4, Talks.wares.get(real), "shown as it is");
        assertFalse(Talks.wares.containsKey(shown));
        assertTrue(Talks.passedOff.isEmpty());
        assertTrue(Appraisal.appraise(s, plugin.character(p), rolls(0.01)).isEmpty(), "once");
    }

    @Test
    void producersAreHonest() {
        Appraisal.base = 1;
        PlayerMock p = player();
        plugin.barter.openProducer(p, "Roadside", "Wood");
        assertTrue(Talks.passedOff.isEmpty());
        assertEquals(0, Appraisal.cheatChance(plugin.barter, (Barter.Screen) p.getOpenInventory().getTopInventory().getHolder()), 1e-9);
        Talks.producer = null;
        Barter.producerMets.clear();
    }
}
