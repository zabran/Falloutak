package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

/** TODO 119: the shelter AI's terminal, the locked store and the way out, clicked as players would ({@link ShelterAi}). */
class ShelterAiMenuTest extends MockGame {
    static final int CS = Rules.skillIndex("Computer Science");
    PlayerMock p;

    @BeforeEach
    void setUp() {
        clear();
        assertTrue(Prologue.start(plugin).startsWith("The prologue starts"));
        p = player(0.5, 0.5, false);   // no GM
        computers(p, 0);
    }

    @AfterEach
    void clear() {   // the data folder may outlive a test
        plugin.production.prologue = false;
        plugin.production.buildings.clear();
        plugin.production.spaces.clear();
        plugin.production.shelterStocked = false;
        plugin.production.save();
        plugin.roster.pop.groups.clear();
        plugin.roster.pop.government = "appointed";
        plugin.roster.pop.leader = "";
        plugin.roster.pop.appointerGone = false;
        plugin.roster.save();
        ShelterYear.st = new ShelterYear.State();
        ShelterYear.save();
        ShelterAi.reset();
        ShelterAi.save();
    }

    /** The character's Computer Science brought to this. */
    private void computers(PlayerMock who, double to) {
        Character c = plugin.character(who);
        c.points[CS] += to - c.skill("Computer Science");
        assertEquals(to, c.skill("Computer Science"), 1e-9);
    }

    private void terminal(PlayerMock who) { Prologue.menu(plugin, who); click("ŘÁD's terminal"); }

    @Test
    void takingStockWaitsForTheRegister() {
        Prologue.menu(plugin, p);
        assertNull(page().button("What the store holds"));
        assertTrue(page().text().contains("Notice: What the store holds is not for visitors."), page().text());
        computers(p, 30);
        long xp = plugin.character(p).xp;
        click("ŘÁD's terminal (0 of 4 floors open)");
        assertTrue(page().text().contains("[locked] The register (Computer Science 25)"), page().text());
        click("Get into: The register");
        assertTrue(page().text().contains("[open] The register"), page().text());
        assertTrue(plugin.character(p).xp >= xp + 25, "the check's difficulty");
        assertTrue(said(p).contains("The register is open"));
        click("Read the files");
        assertTrue(page().text().contains("116 names"), page().text());
        Prologue.menu(plugin, p);
        assertFalse(page().text().contains("not for visitors"), page().text());
        click("What the store holds");
        assertTrue(page().text().startsWith("The food lasts everyone") && page().text().contains("365 left"), page().text());
        assertTrue(page().text().contains("Food: "), page().text());
    }

    @Test
    void theLockedStoreRefusesAPlayerNotTheGm() {
        Works.jobForm(p, null, "Base", "set-up-a-common-room", "store", "");
        assertTrue(said(p).contains("ŘÁD keeps the store locked: no material for"), "refused");
        assertNull(page().button("Start"));
        Works.assemble(p);
        assertTrue(said(p).contains("nothing is issued to visitors"));
        PlayerMock gm = player();
        Works.jobForm(gm, null, "Base", "set-up-a-common-room", "store", "");
        assertNotNull(page().button("Start"));
        ShelterAi.unlock(ShelterAi.floor("stores"));
        Works.jobForm(p, null, "Base", "set-up-a-common-room", "store", "");
        assertNotNull(page().button("Start"));
    }

    /** A right click on the food chest: does the store open? */
    private boolean opens(PlayerMock who) {
        org.bukkit.block.Block b = world.getBlockAt(2, 4, 0);
        b.setType(org.bukkit.Material.CHEST);
        plugin.base.setChest("Food", java.util.List.of(new Base.Spot(world.getName(), 2, 4, 0)));
        var e = new org.bukkit.event.player.PlayerInteractEvent(who, org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK, who.getInventory().getItemInMainHand(), b,
                org.bukkit.block.BlockFace.UP, org.bukkit.inventory.EquipmentSlot.HAND);
        plugin.storage.onInteract(e);
        assertTrue(e.isCancelled(), "never the block's own chest");
        var top = who.getOpenInventory().getTopInventory();   // null while nothing is open
        return top != null && top.getHolder() instanceof Storage.Holder;
    }

    @Test
    void theStoresChestsAreLockedToo() {
        assertFalse(opens(p));
        assertTrue(said(p).contains("! ŘÁD keeps the store locked"));
        assertTrue(opens(player()), "the GM's opens");
        ShelterAi.unlock(ShelterAi.floor("stores"));
        assertTrue(opens(p));
    }

    @Test
    void theWordGuessIsPlayedOnTheScreen() {
        computers(p, 20);   // 80 % of the need: four tries
        terminal(p);
        click("Get into: The register");
        ShelterAi.Board b = ShelterAi.st.boards.get("register");
        assertEquals(b.words, page().labels());
        assertEquals(4, page().columns());
        String wrong = b.words.stream().filter(w -> !w.equals(b.password)).findFirst().orElseThrow();
        click(wrong);
        assertTrue(page().text().contains(wrong + ": ") && page().text().contains("(3)"), page().text());
        assertFalse(page().labels().contains(wrong));
        click("Back");
        click("Get into: The register");
        assertTrue(page().text().contains("(3)"), "the session stands");
        click(b.password);
        assertTrue(page().text().contains("[open] The register"), page().text());
    }

    @Test
    void aLostSessionShowsTheLock() {
        computers(p, 5);
        terminal(p);
        click("Get into: The register");
        ShelterAi.Board b = ShelterAi.st.boards.get("register");
        while (ShelterAi.st.boards.containsKey("register"))
            click(page().labels().stream().filter(w -> !w.equals(b.password)).findFirst().orElseThrow());
        assertTrue(page().text().contains("The terminal is locked for 24 h"), page().text());
        click("Get into: The register");
        assertTrue(said(p).contains("! the terminal is locked"));
        plugin.roster.pop.worldHours += 24;
        terminal(p);
        assertFalse(page().text().contains("The terminal is locked"), page().text());
    }

    @Test
    void aLoyalGroupDoesItForThem() {
        Population.Group g = plugin.roster.pop.groupOrNew("Technicians");
        g.heads = 5;
        Character sb = new Character();
        Arrays.fill(sb.points, 60);
        plugin.roster.putStatblock("Technicians", sb);
        terminal(p);
        assertNull(page().button("Have the Technicians do it"));
        assertTrue(page().text().contains("The Technicians could do it"), page().text());
        Society.add(g.loyaltyLines, "", "a test", 60, 100, plugin.roster.pop.worldHours);
        terminal(p);
        click("Have the Technicians do it: The register");
        assertTrue(ShelterAi.st.open.contains("register"));
    }

    @Test
    void theOperatorsCodeOpensTheFirstTwo() {
        ShelterYear.st.codes = true;
        terminal(p);
        click("The operator's code: The register");
        click("The operator's code: The stores' locks");
        assertNull(page().button("The operator's code"));
        assertEquals("commander", ShelterAi.next().key());
    }

    @Test
    void theCommandersRecordNamesTheLeader() {
        plugin.character(p).name = "Bořivoj";
        ShelterAi.st.open.addAll(java.util.List.of("register", "stores"));
        computers(p, 75);
        terminal(p);
        assertNull(page().button("The commander's record"));
        click("Get into: The commander's record");
        assertTrue(plugin.roster.pop.appointerGone, "`06b` §5: every group −30");
        click("The commander's record: nobody");
        click("Bořivoj");
        assertEquals("Bořivoj", plugin.roster.pop.leader);
        assertTrue(Menus.rules(p), "his laws and offices now");
        plugin.roster.pop.government = "council";
        terminal(p);
        assertNull(page().button("The commander's record"), "a council needs no record");
    }

    @Test
    void theDoorOpensWhenMoreThanHalfOfThePlayersWantIt() {
        PlayerMock q = player(1.5, 0.5, false), gm = player();
        Prologue.menu(plugin, p);
        click("The way out");
        assertTrue(page().text().contains("Shut: ŘÁD holds the lock") && page().text().contains("72 m3 of rubble") && page().text().contains("opens in 365 days"), page().text());
        assertNull(page().button("Open the door"));
        assertTrue(ShelterAi.agree(plugin, p, true).startsWith("! the door does not open"));
        for (ShelterAi.Floor f : ShelterAi.FLOORS) ShelterAi.unlock(f);
        plugin.production.rubble = 0;
        ShelterAi.wayOut(plugin, p);
        assertTrue(page().text().contains("ŘÁD: The dose at the street door is deadly") || page().text().contains("ŘÁD: "), "it only spooks them");
        click("Open the door");
        assertTrue(plugin.production.prologue, "one of two");
        assertTrue(said(q).contains("wants the door open: 1 of the 2"));
        click("Rather wait");
        assertNotNull(page().button("Open the door"));
        click("Open the door");
        ShelterAi.wayOut(plugin, q);
        click("Open the door");
        assertFalse(plugin.production.prologue);
        assertNotNull(plugin.production.space(Production.GROUND), "the ground outside is theirs");
        assertTrue(said(p).contains("The door opens on day 1"));
        assertTrue(said(gm).contains("365 days before the regulation's year ends"));
        assertTrue(ShelterAi.st.open.isEmpty() && plugin.production.rubble == 0);
    }

    @Test
    void theGmLetsTheirOwnWayCount() {
        PlayerMock gm = player();
        Prologue.gmMenu(plugin, gm);
        click("ŘÁD: open The register");
        click("ŘÁD: open The stores' locks");
        click("The way in is clear");
        assertEquals(0, plugin.production.rubble);
        assertTrue(page().text().contains("ŘÁD: open register, stores; 0 m3"), page().text());
    }

    @Test
    void theStateIsKeptOverARestart() {
        ShelterAi.unlock(ShelterAi.floor("register"));
        ShelterAi.st.until.put("stores", 99.0);
        ShelterAi.save();
        ShelterAi.st = new ShelterAi.State();
        ShelterAi.load(plugin.getDataFolder().toPath());
        assertTrue(ShelterAi.st.open.contains("register"));
        assertEquals(99, ShelterAi.st.until.get("stores"));
        plugin.production.save();
        assertEquals(72, Production.load(plugin.getDataFolder().toPath()).rubble);
    }
}
