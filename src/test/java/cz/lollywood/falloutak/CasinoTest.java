package cz.lollywood.falloutak;

import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 0.259.0, Marek 12-13 (28th): *"Each game has its own chance - agreed. Add in mariáš and poker as local games - they are a bit different
 * from normal card games. There could also be casino and maybe some of these analog gambling machines."*
 */
class CasinoTest extends MockGame {

    @BeforeEach
    void map() { Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() { Travel.map = null; Travel.file = null; Casino.PLACES.clear(); Barter.HUBS.clear(); Casino.bet.clear(); plugin.barter.store.casinoWon.clear(); }

    private static int count(PlayerMock p, String id) {
        int n = 0;
        for (ItemStack it : p.getInventory().getContents()) if (it != null && id.equals(Items.id(it))) n += it.getAmount();
        return n;
    }

    @Test
    void mariasAndPokerAreTheirOwnGames() {
        Character c = AirTest.human();
        Barter.Gambler marias = new Barter.Gambler(Barter.GAMES.get(4), 50, 5, 100, 200), poker = new Barter.Gambler(Barter.GAMES.get(5), 50, 5, 100, 200);
        assertEquals(2, Barter.GAMES.get(4).odds(), "mariáš: you against two, both pay you");
        assertEquals(33 + 2 * (c.skill("Gambling") - 50) / 3, Barter.chance(marias, c), 1e-9);
        assertEquals(50 + (c.skill("Gambling") - 50) / 3 + (c.skill("Rhetorics") - 50) / 4, Barter.chance(poker, c), 1e-9, "the bluff: Rhetorics");
        double before = Barter.chance(poker, c);
        c.points[Rules.skillIndex("Rhetorics")] += 40;
        assertEquals(before + 10, Barter.chance(poker, c), 1e-9);
    }

    @Test
    void aCasinoStandsInTheHubsAndTheGmsPlaces() {
        assertNull(Casino.here(), "no hub, no casino");
        Barter.HUBS.put("Roadside", 150);
        assertEquals("Roadside", Casino.here());
        Barter.HUBS.clear();
        Casino.PLACES.add("Roadside");
        assertEquals("Roadside", Casino.here());
        Travel.here("Westtown");
        assertNull(Casino.here(), "too far");
    }

    @Test
    void theHouseKeepsItsEdgeAtLuckFive() {
        assertEquals(0.9, Casino.slotReturn(5), 1e-9, "the slots give back 90 %");
        assertTrue(Casino.slotReturn(10) > 1, "a lucky one beats them");
        assertEquals(100, Casino.reels(0.001, 5));
        assertEquals(10, Casino.reels(0.01, 5));
        assertEquals(2, Casino.reels(0.2, 5));
        assertEquals(0, Casino.reels(0.3, 5));
        Character c = AirTest.human();
        int l = c.attr(Rules.L, false) - 5;
        assertEquals(47 + l, Casino.chance(0, c), 1e-9, "red or black");
        assertEquals(100 / 37.0 * (1 + 0.1 * l), Casino.chance(1, c), 1e-9, "a number");
        assertEquals(46 + (c.skill("Gambling") - 60) / 5 + l / 2.0, Casino.chance(2, c), 1e-9, "blackjack: Gambling counts");
        assertEquals(48.5 + l, Casino.chance(3, c), 1e-9, "craps");
    }

    @Test
    void itPlaysForNineMillimetreRoundsAndShowsTheBigWinnersTheDoor() {
        Casino.PLACES.add("Roadside");
        PlayerMock p = player();
        assertTrue(Casino.play(plugin, p, 0, 5, new Random(1)).startsWith("! you carry too few"), "no rounds, no bet");
        p.getInventory().addItem(Items.make(Barter.NINE.get(2), 3));   // three factory rounds: 27 rounds' worth
        assertEquals(270, Casino.roundsWorth(p));
        assertTrue(Casino.takeRounds(p, 50));
        assertEquals(220, Casino.roundsWorth(p), "a ball broken, the change in smaller rounds");
        Casino.giveRounds(p, 50);
        assertEquals(270, Casino.roundsWorth(p));
        int before = Casino.roundsWorth(p);
        String r = Casino.play(plugin, p, 3, 5, new Random(7));
        assertTrue(r.startsWith("Craps (5 rounds): "), r);
        int after = Casino.roundsWorth(p);
        assertTrue(after == before - 50 || after == before + 50, "even money: " + before + " -> " + after);
        assertEquals((after - before) / 10.0, Casino.wonThisWeek(plugin.barter, p), 1e-9);
        plugin.barter.store.casinoWon.put(p.getUniqueId().toString(), new double[]{Casino.LIMIT, Math.floor(Barter.week())});
        assertTrue(Casino.play(plugin, p, 3, 5, new Random(7)).contains("show you to the door"), "won enough this week");
        plugin.barter.store.casinoWon.put(p.getUniqueId().toString(), new double[]{Casino.LIMIT, Math.floor(Barter.week()) - 1});
        assertFalse(Casino.play(plugin, p, 3, 1, new Random(7)).startsWith("!"), "a new week, a new welcome");
        assertTrue(count(p, Barter.NINE.get(0)) >= 0);
    }
}
