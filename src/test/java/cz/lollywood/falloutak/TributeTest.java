package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 0.270.0, Marek 12-14 (34th) on the tribute and threat proposal: the bluff *"1.5x at 100 ... up to 3.5x at 300"*; tribute on the road
 * *"agreed"*; a toll on the road you protect *"should not lead to reputation change"*; the threat in trade *"the same system as for
 * tribute, just used here for Economy points bonus"*; protection *"bigger tax bringing less reputation and having bigger obligation"*.
 */
class TributeTest extends MockGame {

    @BeforeEach
    void map() { Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); Tribute.asked.clear(); Tribute.protections.clear(); Tribute.file = null; Reputation.values.clear(); }

    @AfterEach
    void noMap() {
        Travel.map = null; Travel.file = null; Travel.scene.clear(); Talks.tradingWith = null; Talks.wares.clear(); Talks.threat = 0; Talks.broke = false;
        Tribute.asked.clear(); Tribute.protections.clear(); Reputation.values.clear();
    }

    @Test
    void theBluffAndTheTiers() {
        assertEquals(1, Tribute.bluff(0), 1e-9);
        assertEquals(1.5, Tribute.bluff(100), 1e-9, "the human limit");
        assertEquals(2.5, Tribute.bluff(200), 1e-9);
        assertEquals(3.5, Tribute.bluff(300), 1e-9, "the inhuman 300");
        assertEquals(3.5, Tribute.bluff(400), 1e-9);
        assertEquals(3, Tribute.ratio(2, 100, 1), 1e-9);
        assertEquals(0, Tribute.share(0.99), 1e-9, "they refuse");
        assertEquals(0.05, Tribute.share(1), 1e-9, "a toll");
        assertEquals(0.25, Tribute.share(2), 1e-9, "a quarter");
        assertEquals(1, Tribute.share(10), 1e-9, "all of it");
        assertEquals(25, Tribute.threatBonus(1.5));
        assertEquals(50, Tribute.threatBonus(5));
        assertEquals(100, Tribute.threatBonus(12));
        assertEquals(0, Tribute.threatBonus(0.5));
    }

    @Test
    void aTollOnYourRoadIsAServiceTheRestCostsReputation() {
        assertEquals(0, Tribute.cost(0.05, true, 0), "a toll on the road you protect");
        assertEquals(-2, Tribute.cost(0.05, false, 0));
        assertEquals(-5, Tribute.cost(0.25, true, 0), "a quarter is extortion even on your road");
        assertEquals(-10, Tribute.cost(1, false, 0));
        assertEquals(0, Tribute.cost(1, false, Reputation.ENEMY), "nothing against an enemy");
    }

    @Test
    void aDemandPaysInRoundsAndCostsReputation() {
        PlayerMock p = player();
        Travel.Met m = new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("traders"), "trade", 3), true);
        Travel.scene.add(m);
        int carried = Tribute.carried(plugin, m);
        assertTrue(carried > 0, "their stock's worth");
        int before = rounds(p);
        String s = Tribute.demand(plugin, p, m, 3);
        assertTrue(s.startsWith("They pay"), s);
        assertEquals(Math.round(0.25 * carried), rounds(p) - before, 10, "a quarter, in 9 mm");
        assertEquals(-5, Reputation.of("traders"));
        assertFalse(Travel.scene.contains(m), "they go their way");
        assertTrue(Tribute.asked.containsKey("traders"), "asked this week");
    }

    @Test
    void aThreatInTradeIsTheSameTiersAsEconomy() {
        PlayerMock p = player();
        Travel.Met m = new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("traders"), "trade", 3), true);
        String s = Tribute.threatenAt(p, m, 3);
        assertEquals(50, Talks.threat, s);
        assertEquals(-5, Reputation.of("traders"));
        Talks.threat = 0;
        s = Tribute.threatenAt(p, m, 0.5);
        assertTrue(Talks.broke && s.startsWith("They do not believe you"), s);
    }

    @Test
    void protectionByAnAdjustableTax() {
        assertEquals(3, Tribute.repWeek(5));
        assertEquals(2, Tribute.repWeek(10));
        assertEquals(0, Tribute.repWeek(20));
        assertEquals(-1, Tribute.repWeek(25), "a big tax: they like you less");
        assertEquals(28, Tribute.window(5), 1e-9);
        assertEquals(14, Tribute.window(10), 1e-9);
        assertEquals(7, Tribute.window(20), 1e-9, "a big tax: a bigger obligation");
        assertTrue(Tribute.protectAt("Roadside", 10, 1.5).startsWith("! Roadside will not pay you"), "2x its armed needed");
        assertTrue(Tribute.protectAt("Roadside", 10, 3).startsWith("Roadside is under your protection"));
        assertTrue(Tribute.protectAt("Roadside", 10, 3).startsWith("! Roadside is under your protection already"));
        Tribute.Protection x = Tribute.protection("Roadside");
        x.paidTo -= 2;   // two weeks owed
        x.raid = -1;
        int food = plugin.base.count("Food", 3, 1);
        java.util.List<String> out = Tribute.tick(plugin);
        int week = (int) Math.round(Barter.people("Roadside") * Tribute.FOOD_HEAD_WEEK * 0.10);
        assertTrue(plugin.base.count("Food", 3, 1) - food >= week, "92nd: its tax in Food III, what it eats, into the base: " + out);
        assertTrue(Tribute.release("Roadside").startsWith("Roadside is no longer"));
        assertNull(Tribute.protection("Roadside"));
    }

    @Test
    void anUnansweredRaidEndsTheProtection() {
        assertTrue(Tribute.protectAt("Roadside", 20, 3).startsWith("Roadside is under"));
        Tribute.Protection x = Tribute.protection("Roadside");
        x.raid = x.paidTo - 3;   // raided three weeks ago: 21 days, the window at 20 % is 7
        x.paidTo -= 1;
        Travel.pi = Double.NaN; Travel.pj = Double.NaN;   // the party is nowhere near (the fixture's places all lie within 15 km)
        Tribute.tick(plugin);
        assertNull(Tribute.protection("Roadside"), "it pays no more");
        assertEquals(-10, Reputation.of(Tribute.townKey("Roadside")));
    }

    /** The 9 mm the player holds, and what did not fit dropped at their feet (`Barter.give`: a rich trader's quarter can outweigh a pack). */
    int rounds(PlayerMock p) {
        int w = 0;
        java.util.List<org.bukkit.inventory.ItemStack> all = new java.util.ArrayList<>(java.util.Arrays.asList(p.getInventory().getContents()));
        for (org.bukkit.entity.Item d : p.getWorld().getEntitiesByClass(org.bukkit.entity.Item.class)) all.add(d.getItemStack());
        for (org.bukkit.inventory.ItemStack it : all) {
            if (it == null) continue;
            String id = Items.id(it);
            if (id != null && Barter.currency(id)) w += Barter.value(id) * it.getAmount();
        }
        return w;
    }
}
