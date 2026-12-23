package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

/** Question 228 (RULED 12-23): the year turns with the days; day D is 15 May 2046, a game without the prologue starts on 1 November 2047. */
class CalendarTest extends MockGame {
    @AfterEach
    void off() { Calendar.origin = null; Travel.season = 3; }

    @Test
    void theSeasonsTurnByWholeMonths() {
        int[] want = {0, 0, 1, 1, 1, 2, 2, 2, 3, 3, 3, 0};
        for (int m = 1; m <= 12; m++) assertEquals(want[m - 1], Calendar.season(LocalDate.of(2047, m, 15)), "month " + m);
        assertEquals(LocalDate.of(2047, 12, 1), Calendar.next(0, LocalDate.of(2047, 5, 3)));
        assertEquals(LocalDate.of(2048, 3, 1), Calendar.next(1, LocalDate.of(2047, 5, 3)));
        assertEquals(LocalDate.of(2048, 6, 1), Calendar.next(2, LocalDate.of(2047, 6, 1)), "a season already begun comes again next year");
    }

    @Test
    void theDaysMoveItAndTheGmJumpsAhead() {
        Calendar.set(100, Calendar.DAY_D);
        assertEquals(1, Travel.season);
        assertEquals("15 May 2046, spring", Calendar.text(100));
        Calendar.tick(117);
        assertEquals(2, Travel.season, "1 June");
        assertEquals(LocalDate.of(2046, 7, 5), Calendar.date(100 + 51), "the prologue's day 52 is the feast of 5 July");
        assertTrue(ShelterYear.HOLIDAYS.contains(52));
        assertEquals(LocalDate.of(2046, 12, 24), Calendar.date(100 + 223));
        assertEquals(200, Calendar.toWinter(100));
        Calendar.to(3, 117);
        assertEquals("1 September 2046, autumn", Calendar.text(117));
        Calendar.to(3, 117);
        assertEquals("1 September 2046, autumn", Calendar.text(117), "the season it is changes nothing");
        Calendar.to(0, 117);
        assertEquals(0, Calendar.toWinter(117));
        assertEquals("1 March", Calendar.dayText(117 + 90, 117));
    }

    @Test
    void anOlderSaveKeepsTheSeasonItsGmHadSet() {
        Travel.season = 3;
        Calendar.begin(7, false);
        assertEquals(LocalDate.of(2047, 11, 1), Calendar.date(7));
        Calendar.origin = null;
        Travel.season = 1;
        Calendar.begin(40, true);
        assertEquals("1 March 2048, spring", Calendar.text(40));
        Calendar.begin(80, true);
        assertEquals("1 March 2048, spring", Calendar.text(40), "a calendar that runs is never begun again");
        // without one, only the season turns, as before
        Calendar.origin = null;
        Calendar.to(2, 40);
        assertEquals(2, Travel.season);
        assertEquals("summer", Calendar.text(40));
        assertEquals(Integer.MAX_VALUE, Calendar.toWinter(40));
    }

    @Test
    void theWorldsClockTurnsItAndTheSaveKeepsIt() throws Exception {
        Calendar.set(0, LocalDate.of(2048, 2, 20));
        assertEquals(0, Travel.season);
        plugin.roster.pop.worldHours = 0;
        plugin.roster.work(24 * 20);
        assertEquals(1, Travel.season, "11 March");
        java.nio.file.Path dir = java.nio.file.Files.createTempDirectory("travel");
        java.nio.file.Path was = Travel.file;
        try {
            Travel.file = dir.resolve("travel.json");
            Travel.pi = Travel.pj = 1;
            Travel.save();
            Long o = Calendar.origin;
            Calendar.origin = null;
            Travel.load(dir);
            assertEquals(o, Calendar.origin);
        } finally { Travel.file = was; Travel.use(null); plugin.roster.pop.worldHours = 0; }
    }

    @Test
    void thePrologueStartsInMay() {
        Prologue.start(plugin);
        try { assertEquals("15 May 2046, spring", Calendar.text(Diplomacy.day())); } finally { Prologue.stop(plugin); }
    }
}
