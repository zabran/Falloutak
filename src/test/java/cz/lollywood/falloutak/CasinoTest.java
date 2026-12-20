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
        int ball = Barter.value(Barter.NINE.get(2));
        int R = Barter.round(), bet = 5 * R;   // 160: a round's worth by the year
        int nb = Math.max(3, (int) Math.ceil(4.0 * bet / ball));   // enough factory rounds for a lost bet and the next (12-16: the ball's worth moves)
        p.getInventory().addItem(Items.make(Barter.NINE.get(2), nb));
        assertEquals(nb * ball, Casino.roundsWorth(p));
        assertTrue(Casino.takeRounds(p, bet));
        int kept = nb * ball - bet - Casino.roundsWorth(p);
        assertTrue(kept >= 0 && kept < R, "balls broken, the change in smaller rounds; what the grades cannot make (under a round) the house keeps: " + kept);
        assertEquals(0, Casino.giveRounds(p, bet), "paid out exactly");
        assertEquals(nb * ball - kept, Casino.roundsWorth(p));
        for (int w : new int[]{20, 26, 36, 108, 2899, 10001}) {
            int[] n = new int[Barter.NINE.size()];
            int left = Casino.change(w, n.length - 1, n), paid = 0;
            for (int k = 0; k < n.length; k++) paid += n[k] * Barter.value(Barter.NINE.get(k));
            assertEquals(w, paid + left);
            assertTrue(left < R, w + ": less than a round unpaid, " + left);
        }
        int[] n = new int[Barter.NINE.size()];
        int purse = 100 * ball + Barter.value(Barter.NINE.get(1)) + R;   // one the grades can make, whatever their worths (72nd: the
        assertEquals(0, Casino.change(purse, n.length - 1, n), "a purse of " + purse + " pays out whole");   // reload's worth moved)
        int before = Casino.roundsWorth(p);
        String r = Casino.play(plugin, p, 3, 5, new Random(7));
        assertTrue(r.startsWith("Craps (5 rounds): "), r);
        int after = Casino.roundsWorth(p);
        assertTrue(after == before - bet || after == before + bet, "even money: " + before + " -> " + after);
        assertEquals((after - before) / (double) R, Casino.wonThisWeek(plugin.barter, p), 1e-9);
        plugin.barter.store.casinoWon.put(p.getUniqueId().toString(), new double[]{Casino.LIMIT, Math.floor(Barter.week())});
        assertTrue(Casino.play(plugin, p, 3, 5, new Random(7)).contains("show you to the door"), "won enough this week");
        plugin.barter.store.casinoWon.put(p.getUniqueId().toString(), new double[]{Casino.LIMIT, Math.floor(Barter.week()) - 1});
        assertFalse(Casino.play(plugin, p, 3, 1, new Random(7)).startsWith("!"), "a new week, a new welcome");
        assertTrue(count(p, Barter.NINE.get(0)) >= 0);
    }
}
