package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 53, reputation instead of karma (`06-PEOPLE` §6, RULED 11-18/11-29; Marek 12-04 (11): *"Trust - that is just reputation."*,
 * *"the GM menu for reputation should contain all factions"*): one number a faction toward the players, the bands as ruled, each deed
 * a ledger line with its reason, an enemy shot on sight (the world map's feud follows it), the barter by the band.
 */
class ReputationTest extends MockGame {

    @BeforeEach
    void map() { Travel.use(WorldMapTest.fixture()); }

    @AfterEach
    void noMap() { Travel.map = null; Travel.file = null; Travel.scene.clear(); Travel.feuds.clear(); Talks.tradingWith = null; Talks.wares.clear(); Talks.credit = 0; }

    @Test
    void theBandsAsRuled() {
        assertEquals(Reputation.Band.ENEMY, Reputation.band(-50));
        assertEquals(Reputation.Band.HOSTILE, Reputation.band(-49));
        assertEquals(Reputation.Band.HOSTILE, Reputation.band(-20));
        assertEquals(Reputation.Band.NEUTRAL, Reputation.band(-19));
        assertEquals(Reputation.Band.NEUTRAL, Reputation.band(19));
        assertEquals(Reputation.Band.FRIENDLY, Reputation.band(20));
        assertEquals(Reputation.Band.FRIENDLY, Reputation.band(49));
        assertEquals(Reputation.Band.ALLY, Reputation.band(50));
        assertEquals(1.5, Reputation.priceFactor(Reputation.Band.HOSTILE));
        assertEquals(1.0, Reputation.priceFactor(Reputation.Band.NEUTRAL));
        assertEquals(0.9, Reputation.priceFactor(Reputation.Band.FRIENDLY));
        assertEquals(0.8, Reputation.priceFactor(Reputation.Band.ALLY));
        assertFalse(Reputation.trades(Reputation.Band.HOSTILE), "hostile: no trade");
        assertTrue(Reputation.trades(Reputation.Band.NEUTRAL));
    }

    @Test
    void everyFactionThePeopleOfTheMapAndTheCommunitiesNotTheBeastsNorTheRobots() {
        var keys = Reputation.factions().stream().map(Reputation.Faction::key).toList();
        for (String k : new String[]{"raiders:cellar", "raiders:d1", "bands", "patrol:count", "patrol:dukovany", "traders", "community:pirates",
                "community:brewers", "community:villages"})
            assertTrue(keys.contains(k), k);
        assertFalse(keys.contains("creature:boar"), "a beast is no faction");
        assertTrue(keys.stream().noneMatch(k -> k.startsWith("robot:")), "nor a robot");
        assertEquals(keys.size(), keys.stream().distinct().count(), "each once");
    }

    @Test
    void aDeedIsALineWithItsReasonSavedAndReadBack() throws Exception {
        Path dir = Files.createTempDirectory("rep");
        Reputation.load(dir);
        String s = Reputation.change("community:pirates", 25, "returned their lost drone", "GM");
        assertTrue(s.contains("+25 (returned their lost drone), now 25, friendly"), s);
        Reputation.change("community:pirates", -10, "haggled them down", "GM");
        assertEquals(15, Reputation.of("community:pirates"));
        assertEquals(2, Reputation.ledger.size());
        Reputation.values.clear();
        Reputation.ledger.clear();
        Reputation.load(dir);
        assertEquals(15, Reputation.of("community:pirates"), "read back");
        assertEquals("haggled them down", Reputation.ledger.get(1).why());
    }

    @Test
    void anEnemyIsShotOnSightAndTheGmEndsTheFeud() {
        Reputation.change("raiders:d1", -45, "robbed their toll post", "GM");
        assertFalse(Travel.feuds.contains("raiders:d1"), "hostile: not shot on sight");
        Reputation.change("raiders:d1", -5, "and killed its keeper", "GM");
        assertTrue(Travel.feuds.contains("raiders:d1"), "an enemy: shot on sight");
        Reputation.endFeud("raiders:d1", "GM");
        assertEquals(Reputation.ENEMY + 1, Reputation.of("raiders:d1"));
        assertFalse(Travel.feuds.contains("raiders:d1"));
        Reputation.feud("raiders:d1", "struck in a talk");
        assertEquals(Reputation.ENEMY, Reputation.of("raiders:d1"), "a feud: an enemy at once");
        Reputation.feud("raiders:d1", "again");
        assertEquals(Reputation.ENEMY, Reputation.of("raiders:d1"), "no lower for a second feud");
        assertEquals(4, Reputation.ledger.size(), "the second feud no line: nothing changed");
    }

    @Test
    void aFeudFromBeforeTheReputationIsAnEnemy() throws Exception {
        Travel.feuds.add("raiders:pond");
        Reputation.load(Files.createTempDirectory("rep"));
        assertEquals(Reputation.ENEMY, Reputation.of("raiders:pond"));
    }

    @Test
    void theGmsPageListsEveryFactionAndADeedNeedsItsReason() {
        PlayerMock g = player();
        Menus.gm(g);
        Ui.Page all = click("Reputation (all factions)");
        assertNotNull(all.button("the Pirates (Pelhřimov): 0"), all.buttons().toString());
        assertNotNull(all.button("traders: 0"));
        click("the Pirates (Pelhřimov): 0");
        click("+20");
        clickAndClose("Enter it", "why", "");
        assertTrue(said(g).contains("! a deed needs its reason"));
        assertEquals(0, Reputation.of("community:pirates"));
        Reputation.factionPage(g, "community:pirates");
        click("+20");
        click("Enter it", "why", "brought them their lost drone");
        assertEquals(20, Reputation.of("community:pirates"));
        assertTrue(page().text().contains("+20 brought them their lost drone (" + g.getName() + ")"), page().text());
        click("Another amount");
        click("Enter it", "d", "-7", "why", "spat in their market");
        assertEquals(13, Reputation.of("community:pirates"));
    }

    @Test
    void theBarterByTheirBandHostileNoTradeFriendlyCheaper() {
        PlayerMock p = player();
        Travel.Met m = new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("traders"), "trade", 3), true);
        Travel.scene.add(m);
        Talks.tradeMenu(plugin, p, m);
        Ui.Btn buy = page().buttons().stream().filter(b -> b.label().startsWith("Buy: ")).findFirst().orElseThrow();
        int neutral = price(buy.label());
        String what = buy.label().substring(0, buy.label().lastIndexOf(" ("));
        Reputation.change("traders", 50, "saved a caravan", "GM");
        Talks.tradeMenu(plugin, p, m);
        Ui.Btn again = page().buttons().stream().filter(b -> b.label().startsWith(what + " (")).findFirst().orElseThrow();
        assertEquals((int) Math.ceil(neutral * 0.8), price(again.label()), 1, "an ally: × 0.8");
        assertTrue(page().text().contains("prices × 0.8"), page().text());
        Reputation.change("traders", -80, "robbed a caravan", "GM");
        Talks.tradeMenu(plugin, p, m);
        assertTrue(page().text().contains("will not trade with you"), page().text());
        assertTrue(page().buttons().stream().noneMatch(b -> b.label().startsWith("Buy: ")), "hostile: no trade");
    }

    private static int price(String label) { return Integer.parseInt(label.substring(label.lastIndexOf('(') + 1, label.lastIndexOf(')'))); }
}
