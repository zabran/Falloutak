package cz.lollywood.falloutak;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Locale;

/**
 * THE YEAR (Lore `07b` §5, question 228, RULED 12-23: *"228 - Yes."*, the fields follow the seasons): the date the world's clock stands
 * at, and the season it brings ({@link Travel#season}: the market, the heating, the bats, the weather and the fields all read it). Until
 * now the GM turned the season by hand; now it turns with the days, and his button moves the calendar.
 * <ul>
 * <li>Day D is 15 May 2046 (May RULED, its 15th mine: the feast days of {@link ShelterYear} count from it); the prologue starts there.</li>
 * <li>A game without the prologue starts on 1 November 2047 (1.5 years after; *"the start point is November"* [mine]).</li>
 * <li>The seasons by whole months: winter December to February, spring March to May, summer June to August, autumn September to
 * November.</li>
 * </ul>
 * The day is the world's ({@code pop.worldHours} / 24, {@link Production}'s own); saved with the world map's state.
 */
final class Calendar {
    private Calendar() {}

    static final LocalDate DAY_D = LocalDate.of(2046, 5, 15), START = LocalDate.of(2047, 11, 1);
    private static final DateTimeFormatter LONG = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH), SHORT = DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH);

    /** The world's day 0 as an epoch day; null = no calendar: the season stays where it was put (the tests, a map alone). */
    static Long origin;

    static boolean on() { return origin != null; }

    static LocalDate date(long day) { return LocalDate.ofEpochDay(origin + day); }

    /** The season of a date: 0 winter, 1 spring, 2 summer, 3 autumn. */
    static int season(LocalDate d) { return d.getMonthValue() % 12 / 3; }

    /** The world's {@code day} is this date from now on. */
    static void set(long day, LocalDate is) { origin = is.toEpochDay() - day; tick(day); }

    /** A day begins: its season. */
    static void tick(long day) { if (on()) Travel.season = season(date(day)); }

    /** The next first day of a season after {@code from} (winter 1 December, spring 1 March ...). */
    static LocalDate next(int season, LocalDate from) {
        LocalDate d = LocalDate.of(from.getYear(), season == 0 ? 12 : 3 * season, 1);
        return d.isAfter(from) ? d : d.plusYears(1);
    }

    /** The GM's: this season begins today (the calendar jumps forward to its first day); without a calendar only the season turns. */
    static void to(int season, long day) {
        int s = Math.floorMod(season, 4);
        if (!on()) { Travel.season = s; return; }
        if (season(date(day)) != s) set(day, next(s, date(day)));
        Travel.season = s;
    }

    /** A game's first calendar: a new one's start, or for an older save the first day of the season its GM had set. */
    static void begin(long day, boolean saved) {
        if (on()) return;
        int s = Math.floorMod(Travel.season, 4);
        set(day, !saved || s == 3 ? START : next(s, START));
    }

    /** The whole days left before the winter (0 in winter; without a calendar as many as anything needs). */
    static int toWinter(long day) {
        if (!on()) return Travel.season == 0 ? 0 : Integer.MAX_VALUE;
        LocalDate d = date(day);
        return season(d) == 0 ? 0 : (int) ChronoUnit.DAYS.between(d, next(0, d));
    }

    /** "12 April 2048, spring" (the season alone without a calendar). */
    static String text(long day) { return on() ? date(day).format(LONG) + ", " + WorldMap.SEASONS[season(date(day))] : WorldMap.SEASONS[Math.floorMod(Travel.season, 4)]; }

    /** "3 August", or "in N days" without a calendar. */
    static String dayText(long then, long now) { return on() ? date(then).format(SHORT) : "in " + Math.max(0, then - now) + " days"; }
}
