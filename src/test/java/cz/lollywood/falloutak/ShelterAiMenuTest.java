package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

/** TODO 119: the shelter's systems and the way out, clicked as players would ({@link ShelterAi}). */
class ShelterAiMenuTest extends MockGame {
    PlayerMock p;

    @BeforeEach
    void setUp() {
        clear();
        assertTrue(Prologue.start(plugin).startsWith("The prologue starts"));
        p = player(0.5, 0.5, false);   // no GM
        skill(p, "Computer Science", 0);
        skill(p, "Engineering", 0);
        skill(p, "Survival", 0);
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
        ShelterAi.reset();
        ShelterAi.save();
    }

    /** The character's skill brought to this. */
    private void skill(PlayerMock who, String s, double to) {
        Character c = plugin.character(who);
        for (int i = 0; i < 3; i++) c.points[Rules.skillIndex(s)] += to - c.skill(s);   // a skill under 0 shows 0
        assertEquals(to, c.skill(s), 1e-9);
    }

    private void open(PlayerMock who, String system) { Prologue.menu(plugin, who); click("The shelter's systems"); click(system); }

    private void tomorrow() { plugin.roster.pop.worldHours += 24; }

    private static String code(String key) { return ShelterAi.st.cases.get(key).code; }

    @Test
    void theStoreAndItsJobsAreTheirsFromTheFirstDay() {   // the 191st: nothing people can look into or carry is the AI's
        Prologue.menu(plugin, p);
        assertTrue(page().text().contains("Notice: ŘÁD: The dose at the street door is deadly"), page().text());
        click("What the store holds");
        assertTrue(page().text().startsWith("The food lasts everyone") && page().text().contains("Food: "), page().text());
        Works.jobForm(p, null, "Base", "set-up-a-common-room", "store", "");
        assertNotNull(page().button("Start"));
        Works.assemble(p);
        assertFalse(said(p).contains("ŘÁD"), "it has no say in it");
        Prologue.menu(plugin, p);
        click("The shelter's systems (0 of 6 yours)");
        assertTrue(page().text().contains("It has no hands"), page().text());
        assertEquals(java.util.List.of("The roof station", "The water treatment's controller", "The air filtration's controller", "The reactor's controller",
                "The door's controller", "ŘÁD itself", "Search the rooms for a written code"), page().labels());
    }

    @Test
    void aSystemIsLookedOverThenItsCodeTyped() {
        skill(p, "Computer Science", 20);   // half the station's need
        open(p, "The roof station");
        assertEquals(java.util.List.of("Look it over"), page().labels());
        click("Look it over");
        assertTrue(page().text().contains("Hlásič 3.2") && page().text().contains("Tries left today: 5"), page().text());
        String code = code("station"), wrong = code.startsWith("0") ? "1111" : "0000";
        click("Type the code", "code", wrong);
        assertTrue(page().text().contains(wrong + ": ") && page().text().contains("belong elsewhere") && page().text().contains("Tries left today: 4"), page().text());
        tomorrow();
        open(p, "The roof station");
        assertTrue(page().text().contains(wrong + ": ") && page().text().contains("Tries left today: 5"), "what was learnt stays: " + page().text());
        long xp = plugin.character(p).xp;
        click("Type the code", "code", code);
        assertTrue(page().text().contains("Yours: ") && page().text().contains("The dose is high"), page().text());
        assertTrue(plugin.character(p).xp >= xp + 40, "the check's difficulty");
        Prologue.menu(plugin, p);
        assertTrue(page().text().contains("Notice: The roof station: The dose is high"), page().text());
    }

    @Test
    void theDoorIsMeasuredInTheWorkshop() {
        skill(p, "Computer Science", 40);
        skill(p, "Engineering", 30);
        open(p, "The door's controller");
        click("Look it over");
        assertTrue(said(p).contains("somebody is looking at the door's controller"), "it notices, and can only talk");
        click("Open it up and measure");
        assertTrue(said(p).contains("has done a day's work"), "one step a day");
        tomorrow();
        open(p, "The door's controller");
        click("Open it up and measure");
        String c = code("door");
        assertTrue(page().text().contains("Read out of its memory: " + c.charAt(0) + " " + c.charAt(1) + " " + c.charAt(2) + " _ _ _"), page().text());
        assertNotNull(page().button("Look for a hack for Vrátný 1.0"));
        assertNotNull(page().button("Write a hack for Vrátný 1.0"));
    }

    @Test
    void aLoyalGroupMayBeAskedInAPlayersPlace() {   // the 191st: *"they could ask an NPC for help"*
        Population.Group g = plugin.roster.pop.groupOrNew("Technicians");
        g.heads = 5;
        Character sb = new Character();
        Arrays.fill(sb.points, 90);
        plugin.roster.putStatblock("Technicians", sb);
        open(p, "The reactor's controller");
        assertEquals(java.util.List.of("Look it over"), page().labels(), "they do not take his orders");
        Society.add(g.loyaltyLines, "", "a test", 60, 100, plugin.roster.pop.worldHours);
        open(p, "The reactor's controller");
        click("Look it over (ask the Technicians)");
        assertTrue(ShelterAi.st.cases.get("reactor").known);
        assertNull(page().button("Open it up and measure"), "sealed");
        tomorrow();
        open(p, "The reactor's controller");
        click("Write a hack for Jiskra 7.4 (ask the Technicians)");
        assertTrue(page().text().contains("of 10 days' work done"), page().text());
        skill(p, "Computer Science", 150);
        open(p, "The reactor's controller");
        assertNull(page().button("Write a hack for Jiskra 7.4 (ask"), "he is better than they are");
    }

    @Test
    void aCodeIsFoundWrittenDownOrInTheManuals() {
        skill(p, "Survival", 40);
        Prologue.menu(plugin, p);
        click("The shelter's systems");
        click("Search the rooms for a written code");
        assertEquals(1, ShelterAi.st.open.size());
        ShelterYear.st.codes = true;
        open(p, "The reactor's controller");
        click("The code from the manuals");
        assertTrue(ShelterAi.st.open.contains("reactor"));
        assertTrue(page().text().contains("Yours: "), page().text());
    }

    @Test
    void theDoorOpensWhenMoreThanHalfOfThePlayersWantIt() {
        PlayerMock q = player(1.5, 0.5, false), gm = player();
        Prologue.menu(plugin, p);
        click("The way out");
        assertTrue(page().text().contains("Shut: ŘÁD keeps the bolts shut") && page().text().contains("72 m3 of rubble") && page().text().contains("open in 365 days"), page().text());
        assertNull(page().button("Open the door"));
        assertTrue(ShelterAi.agree(plugin, p, true).startsWith("! the door does not open"));
        ShelterAi.unlock(ShelterAi.sys("door"));
        plugin.production.rubble = 0;
        ShelterAi.wayOut(plugin, p);
        assertTrue(page().text().contains("ŘÁD: The dose at the street door is deadly"), "it only spooks them");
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
    void theGmSeesTheCodesAndLetsTheirOwnWayCount() {
        PlayerMock gm = player();
        Prologue.gmMenu(plugin, gm);
        assertTrue(page().text().contains("station " + code("station")) && page().text().contains("door " + code("door")), "to hide them in the build: " + page().text());
        click("Theirs by their own way: The door's controller");
        click("The way in is clear");
        assertTrue(ShelterAi.st.open.contains("door") && plugin.production.rubble == 0);
        assertNull(page().button("Theirs by their own way: The door's controller"));
    }

    @Test
    void theStateIsKeptOverARestart() {
        ShelterAi.unlock(ShelterAi.sys("water"));
        String code = ShelterAi.at(ShelterAi.sys("door"), plugin.rnd).code;
        ShelterAi.st.open.add("stores");   // a floor of 0.306.0
        ShelterAi.save();
        ShelterAi.st = new ShelterAi.State();
        ShelterAi.load(plugin.getDataFolder().toPath());
        assertEquals(java.util.Set.of("water"), ShelterAi.st.open);
        assertEquals(code, ShelterAi.at(ShelterAi.sys("door"), plugin.rnd).code, "the code never changes");
        plugin.production.save();
        assertEquals(72, Production.load(plugin.getDataFolder().toPath()).rubble);
    }
}
