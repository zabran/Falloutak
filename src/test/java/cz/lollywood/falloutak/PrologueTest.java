package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** TODO 105, the prologue's start (Marek 12-13, 30th: *"we may do the start here"*; `12-PROLOGUE` §2). */
class PrologueTest extends MockGame {

    @Test
    void theGmStartsItWithTheEightRoomsAndItCountsTheShelterDays() {
        Production p = plugin.production;
        p.buildings.clear();
        p.prologue = false;
        assertEquals(0, Prologue.day(plugin));
        String r = Prologue.start(plugin);
        assertTrue(r.startsWith("The prologue starts") && r.contains("12 rooms"), r);
        assertTrue(Prologue.running(p));
        assertEquals(Production.SHELTER.size(), p.buildings.size());
        assertEquals(1, Prologue.day(plugin), "the first day");
        plugin.roster.pop.worldHours += 24 * 3 + 5;
        assertEquals(4, Prologue.day(plugin));
        assertTrue(Prologue.start(plugin).startsWith("!"), "once");
        List<String> page = Prologue.page(plugin);
        assertTrue(page.get(0).startsWith("Day 4 in the shelter"), page.get(0));
        assertTrue(page.stream().anyMatch(x -> x.startsWith("Reactor: power for the base, condition 100")), page.toString());
        assertTrue(page.stream().anyMatch(x -> x.contains("Financováno z fondů EU")));
        assertTrue(Prologue.stop(plugin).contains("after 4 days"));
        assertFalse(p.prologue);
        assertEquals(0, Prologue.day(plugin));
    }
}
