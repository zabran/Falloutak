package cz.lollywood.falloutak;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** TODO 119: the shelter's terminal and the way out, clicked as players would ({@link ShelterAi}). */
class ShelterAiMenuTest extends MockGame {
    PlayerMock p;

    @BeforeEach
    void setUp() {
        clear();
        assertTrue(Prologue.start(plugin).startsWith("The prologue starts"));
        p = player(0.5, 0.5, false);   // no GM
        for (String s : List.of("Computer Science", "Engineering", "Survival", "Sneak", "Crafting")) skill(p, s, 0);
    }

    @AfterEach
    void clear() {   // the data folder may outlive a test
        plugin.production.prologue = false;
        plugin.production.buildings.clear();
        plugin.production.spaces.clear();
        plugin.production.shelterStocked = false;
        plugin.production.save();
        plugin.roster.pop.groups.clear();
        plugin.roster.save();
        ShelterYear.st = new ShelterYear.State();
        ShelterYear.save();
        ShelterAi.doors.clear();
        ShelterAi.reset();
        ShelterAi.save();
    }

    /** The character's skill brought to this. */
    private void skill(PlayerMock who, String s, double to) {
        Character c = plugin.character(who);
        for (int i = 0; i < 3; i++) c.points[Rules.skillIndex(s)] += to - c.skill(s);   // a skill under 0 shows 0
        assertEquals(to, c.skill(s), 1e-9);
    }

    private void terminal(PlayerMock who) { Prologue.menu(plugin, who); click("A terminal"); }

    private void tomorrow() { plugin.roster.pop.worldHours += 24; }

    private static String pw(String account) { return ShelterAi.st.passwords.get(account); }

    @Test
    void theWholeWayFromTheTestAccountToTheOpenShelter() {
        for (String s : List.of("Survival", "Crafting", "Engineering", "Computer Science")) skill(p, s, 60);
        Prologue.menu(plugin, p);
        assertTrue(page().text().contains("Notice: ŘÁD: No data from the surface."), page().text());
        click("A terminal");
        click("test");
        assertTrue(page().text().contains("Passwords: at least twelve characters") && page().text().contains("Shelter opened 2041"), page().text());
        click("Back");
        // the auditor's: written down
        click("Search the rooms for a password");
        click("auditor");
        assertTrue(page().text().contains("You have its password: " + pw("auditor")), page().text());
        click("Log in", "pw", pw("auditor"));
        String all = page().text();
        assertTrue(all.contains("item 14: a steel cabinet") && all.contains("THE LIST: 116 names") && all.contains("The dog's name and then your daughter's"), all);
        assertTrue(all.contains("Radio: really at 0 %") && all.contains("The spare parts room (communication)"), all);
        assertFalse(page().labels().stream().anyMatch(l -> l.startsWith("Unlock")), "read-only");
        // the duty officer's: locked away
        tomorrow();
        terminal(p);
        click("Force the cabinet in the command post");
        click("communication");
        click("Log in", "pw", pw("communication"));
        click("Unlock: The spare parts room");
        assertEquals("", plugin.production.space("parts").locked);
        assertNotNull(page().button("Unlock: The store room"));
        assertNull(page().button("Unlock: The security room"), "not his");
        // the deputy mayor's: from the hints
        terminal(p);
        click("leadership");
        assertFalse(page().text().contains(pw("leadership")));
        String near = pw("leadership").substring(0, pw("leadership").length() - 1) + "~";
        click("Log in", "pw", near);
        assertTrue(page().text().contains(near + " → " + near.substring(0, near.length() - 1) + "_ (as long as the right one)"), page().text());
        assertTrue(page().text().contains("takes today: 4"), page().text());
        click("Log in", "pw", pw("leadership"));
        for (String r : List.of("The store room", "The security room", "The unfinished laboratory", "The prepared grow room")) click("Unlock: " + r);
        assertFalse(page().labels().stream().anyMatch(l -> l.startsWith("Unlock:")), page().labels().toString());
        assertNull(page().button("Open the bolts"), "never the critical systems");
        // the contractor's: hacked and unblocked
        terminal(p);
        click("maintenance");
        assertTrue(page().text().contains("Blocked: only the leadership's account"), page().text());
        tomorrow();
        page().click("Look the machine over");
        assertTrue(page().text().contains("version 2.1"), page().text());
        for (int i = 0; i < 5; i++) { tomorrow(); click("Measure the key on the board"); }
        click("Log in with the key");
        assertTrue(said(p).contains("! the account is blocked"));
        terminal(p);
        click("leadership");
        click("Unblock the maintenance account");
        terminal(p);
        click("maintenance");
        click("Log in with the key");
        assertTrue(page().text().contains("line 1: keep them in for a year"), page().text());
        click("Open the bolts of the outer door");
        assertTrue(said(p).contains("the bolts of the outer door are open"));
        // the stairwell, then their word
        Works.jobForm(p, null, "Base", Production.WAY_ID, "", "");
        assertNotNull(page().button("Start"));
        plugin.production.rubble = 0;
        ShelterAi.wayOut(plugin, p);
        click("Open the shelter");
        assertFalse(plugin.production.prologue);
        assertTrue(said(p).contains("The shelter opens on day 8"), "a week, for one who can do it all");
    }

    @Test
    void theStoreAndItsJobsAreTheirsFromTheFirstDay() {   // the 191st: nothing people can look into or carry is the AI's
        Prologue.menu(plugin, p);
        click("What the store holds");
        assertTrue(page().text().startsWith("The food lasts everyone") && page().text().contains("Food: "), page().text());
        Works.jobForm(p, null, "Base", "set-up-a-common-room", "common", "");
        assertNotNull(page().button("Start"));
        Works.spaces(p);
        assertTrue(page().text().contains("The unfinished laboratory: 80 m2, LOCKED (the leadership account)"), page().text());
    }

    @Test
    void withoutTheSkillOneOnlyHearsThatItWasWrong() {
        terminal(p);
        click("leadership");
        click("Log in", "pw", "heslo");
        assertTrue(page().text().contains("heslo: wrong") && page().text().contains("With Computer Science 50 one can tell"), page().text());
        PlayerMock q = player(1.5, 0.5, false);
        skill(q, "Computer Science", 50);
        terminal(q);
        click("leadership");
        assertTrue(page().text().contains("heslo → _"), "another reads what he typed: " + page().text());
    }

    @Test
    void aLoyalGroupMayBeAskedInAPlayersPlace() {   // the 191st: *"they could ask an NPC for help"*
        Population.Group g = plugin.roster.pop.groupOrNew("Technicians");
        g.heads = 5;
        Character sb = new Character();
        Arrays.fill(sb.points, 90);
        plugin.roster.putStatblock("Technicians", sb);
        terminal(p);
        assertNull(page().button("Search the rooms for a password (ask"), "they do not take his orders");
        Society.add(g.loyaltyLines, "", "a test", 60, 100, plugin.roster.pop.worldHours);
        terminal(p);
        click("Search the rooms for a password (ask the Technicians)");
        assertTrue(ShelterAi.has("auditor"));
        click("Pick the cabinet in the command post (ask the Technicians)");
        assertTrue(said(p).contains("! the Technicians: enough for today"));
        assertFalse(ShelterAi.has("communication"));
    }

    @Test
    void theBuildsDoorsStayShutInTheWorldToo() {
        ShelterAi.doors("{\"worlds\": [\"" + world.getName() + "\"], \"doors\": [{\"space\": \"lab\", \"at\": [[2, 4, 0]]}]}");
        Block b = world.getBlockAt(2, 4, 0);
        b.setType(Material.STONE_BUTTON);
        assertTrue(press(p, b));
        assertTrue(said(p).contains("! The unfinished laboratory: the lock's light is red (leadership's to open)"));
        assertFalse(press(player(), b), "the GM's hand opens it");
        plugin.production.space("lab").locked = "";
        assertFalse(press(p, b));
    }

    private boolean press(PlayerMock who, Block b) {
        PlayerInteractEvent e = new PlayerInteractEvent(who, Action.RIGHT_CLICK_BLOCK, who.getInventory().getItemInMainHand(), b, BlockFace.UP, EquipmentSlot.HAND);
        server.getPluginManager().callEvent(e);
        return e.useInteractedBlock() == org.bukkit.event.Event.Result.DENY;
    }

    @Test
    void theShelterOpensWhenMoreThanHalfOfThePlayersWantIt() {
        PlayerMock q = player(1.5, 0.5, false), gm = player();
        Prologue.menu(plugin, p);
        click("The way out");
        assertTrue(page().text().contains("the bolts of the outer door are shut") && page().text().contains("72 m3 of rubble") && page().text().contains("open in 365 days"), page().text());
        assertNull(page().button("Open the shelter"));
        assertTrue(ShelterAi.agree(plugin, p, true).startsWith("! there is no way out yet"));
        ShelterAi.st.bolts = true;
        plugin.production.rubble = 0;
        ShelterAi.wayOut(plugin, p);
        assertTrue(page().text().contains("By the table in annex 3"), "it only spooks them");
        click("Open the shelter");
        assertTrue(plugin.production.prologue, "one of two");
        assertTrue(said(q).contains("wants to open the shelter: 1 of the 2"));
        click("Rather wait");
        click("Open the shelter");
        ShelterAi.wayOut(plugin, q);
        click("Open the shelter");
        assertFalse(plugin.production.prologue);
        assertNotNull(plugin.production.space(Production.GROUND), "the ground outside is theirs");
        assertTrue(plugin.production.spaces.stream().allMatch(s -> s.locked.isEmpty()), "and every door inside");
        assertTrue(said(gm).contains("365 days before the regulation's year ends"));
        assertTrue(ShelterAi.st.in.equals(java.util.Set.of("test")) && plugin.production.rubble == 0);
    }

    @Test
    void theGmSeesThePasswordsAndLetsTheirOwnWayCount() {
        PlayerMock gm = player();
        Prologue.gmMenu(plugin, gm);
        assertTrue(page().text().contains("auditor " + pw("auditor")) && page().text().contains("leadership " + pw("leadership")), "to hide them in the build: " + page().text());
        click("Their own way: the communication account");
        click("Forced: The unfinished laboratory");
        click("The way in is clear");
        assertTrue(ShelterAi.in("communication") && plugin.production.rubble == 0 && plugin.production.space("lab").locked.isEmpty());
    }

    @Test
    void theStateIsKeptOverARestart() {
        String pw = ShelterAi.password("leadership", plugin.rnd);
        ShelterAi.st.in.add("auditor");
        ShelterAi.st.in.add("stores");   // something of an older version
        ShelterAi.save();
        ShelterAi.st = new ShelterAi.State();
        ShelterAi.load(plugin.getDataFolder().toPath());
        assertEquals(java.util.Set.of("test", "auditor"), ShelterAi.st.in);
        assertEquals(pw, ShelterAi.password("leadership", plugin.rnd), "it never changes");
        plugin.production.save();
        Production back = Production.load(plugin.getDataFolder().toPath());
        assertEquals(72, back.rubble);
        assertEquals("leadership", back.space("lab").locked);
    }
}
