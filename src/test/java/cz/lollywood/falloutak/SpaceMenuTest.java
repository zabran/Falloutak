package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import static org.junit.jupiter.api.Assertions.*;

/** TODO 207: the base's space on the production pages, clicked as a player would (Marek's 163rd: *"allow players to select the space"*). */
class SpaceMenuTest extends MockGame {
    PlayerMock p;

    @BeforeEach
    void setUp() {
        clear();
        plugin.production.prologue = true;
        plugin.production.shelter();
        p = player();
    }

    @AfterEach
    void clear() {   // the data folder may outlive a test
        plugin.production.buildings.clear();
        plugin.production.spaces.clear();
        plugin.production.prologue = false;
        plugin.production.save();
    }

    private Production.Building job(String recipe) {
        for (Production.Building b : plugin.production.buildings) if (b.job != null && b.job.recipe.equals(recipe)) return b;
        return null;
    }

    @Test
    void theSpacePageShowsTheRoomsAndBreaksTheReserveOpen() {
        Works.main(p);
        String button = page().labels().stream().filter(l -> l.startsWith("The base's space")).findFirst().orElseThrow();
        click(button);
        String t = page().text();
        assertTrue(t.contains("The prepared grow room: 231 m2, 231 m2 free"), t);
        assertTrue(t.contains("The sealed reserve: 56 m2, WALLED UP"), t);
        assertTrue(t.contains("The mess hall: 128 m2, 0 m2 free"), t);
        assertTrue(t.contains("No open ground while the shelter's door is shut"), t);
        click("Break open: The sealed reserve");
        assertTrue(page().text().contains("The sealed reserve: 56 m2, 56 m2 free"), page().text());
        assertFalse(plugin.production.space("reserve").sealed);
        assertTrue(said(p).contains("The sealed reserve is open"));
    }

    @Test
    void aPlayerPicksTheRoomABuildGoesInto() {
        Works.jobForm(p, null, "Base", "set-up-a-common-room");
        assertTrue(page().text().contains("takes 40 m2 of floor"), page().text());
        assertTrue(page().labels().stream().noneMatch(l -> l.startsWith("The mess hall")), "no floor there: " + page().labels());
        click(page().labels().stream().filter(l -> l.startsWith("The spare parts room")).findFirst().orElseThrow());
        click("Start");
        assertEquals("parts", job("set-up-a-common-room").job.space);
        assertTrue(said(p).contains("started"));
        Works.spaces(p);
        assertTrue(page().text().contains("The spare parts room: 64 m2, 24 m2 free"), page().text());
        assertTrue(page().text().contains("under way"), page().text());
    }

    @Test
    void aPlayerNamesTheRoomTheDiggingCuts() {
        Works.jobForm(p, null, "Base", Production.DIG_ID);
        assertTrue(page().labels().stream().anyMatch(l -> l.startsWith("The kitchen")), "a standing room driven wider");
        assertTrue(page().labels().stream().noneMatch(l -> l.startsWith("The sealed reserve")));
        click("A new room");
        click("Dig", "n", "Naše chodba");
        click("Start", "n", 3f);
        Production.Building site = job(Production.DIG_ID);
        assertEquals("Naše chodba", site.job.newSpace);
        assertEquals(3, site.job.runs);
        assertTrue(plugin.production.digging());
        assertEquals("Naše chodba: 10 m2 cut out of the rock (10 m2 in all, 10 free)", plugin.production.dug(site.job));
    }

    @Test
    void aRefusalSaysWhatTheRoomLacks() {
        plugin.production.known.add("raise-a-kitchen-to-iv");
        Works.jobForm(p, null, "Base", "raise-a-kitchen-to-iv");   // a raise picks no room: it stays in its own
        click("Start");
        String s = said(p);
        assertTrue(s.contains("The kitchen has 56 m2 free, Kitchen (Tier IV) takes 70"), s);
        plugin.production.known.remove("raise-a-kitchen-to-iv");
        said(p);
        Works.jobForm(p, null, "Outside", "prepare-a-field");
        s = said(p);
        assertTrue(s.contains("nothing outdoors can be built while the shelter's door is shut"), s);
    }
}
