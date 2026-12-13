package cz.lollywood.falloutak;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The sessions (Marek 12-13, 21st: *"OK, could we base it on us getting into the fallouťák mode that day?"*): a real day counts once the
 * GM opens /gm with a player's character on line; The Death Spell (once in 10 sessions) is named to the GM when ready.
 */
class SessionsTest extends MockGame {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 13);

    @BeforeEach
    void fresh() {
        Achievements.sessions = new Achievements.Sessions();
        Achievements.deathTold.clear();
    }

    private PlayerMock spokeOnLine() {
        PlayerMock pc = player(0.5, 0.5, false);
        Character c = Character.sample(pc.getName());
        c.name = "Spoke";
        c.person = "spokesman";
        plugin.characters.put(pc.getUniqueId(), c);
        return pc;
    }

    @Test
    void aDayCountsOnceWithAPlayerOnLine() {
        PlayerMock gm = player();
        assertEquals("", Achievements.session(plugin, gm, DAY), "the GM alone: no session");
        assertEquals(0, Achievements.sessions.count);
        spokeOnLine();
        PlayerMock notGm = player(0.5, 0.5, false);
        assertEquals("", Achievements.session(plugin, notGm, DAY), "only the GM's /gm counts");
        assertTrue(Achievements.session(plugin, gm, DAY).contains("session 1 counted"));
        assertEquals("", Achievements.session(plugin, gm, DAY), "once a day");
        Achievements.session(plugin, gm, DAY.plusDays(1));
        assertEquals(2, Achievements.sessions.count);
        Achievements.Sessions saved = Achievements.sessions;
        Achievements.loadSessions(plugin);
        assertEquals(saved.count, Achievements.sessions.count, "kept in sessions.json");
        assertEquals(saved.day, Achievements.sessions.day);
    }

    @Test
    void theDeathSpellEveryTenSessions() {
        PlayerMock gm = player();
        PlayerMock pc = spokeOnLine();
        Character c = plugin.character(pc);
        Achievements.Fx f = Achievements.of(c).stream().filter(x -> x.name().equals(Achievements.DEATH_SPELL)).findFirst().orElseThrow();
        for (int d = 0; d < 9; d++) assertFalse(Achievements.session(plugin, gm, DAY.plusDays(d)).contains("Death Spell"), "session " + (d + 1));
        String tenth = Achievements.session(plugin, gm, DAY.plusDays(9));
        assertTrue(tenth.contains("The Death Spell (Spoke): ready, 10 sessions"), tenth);
        assertFalse(Achievements.session(plugin, gm, DAY.plusDays(9)).contains("Death Spell"), "told once a session");
        assertTrue(Achievements.deathSpellReady(c));
        assertFalse(Achievements.switchOn(c, f, Achievements.NON_COMBAT.get(0)).startsWith("!"));
        assertEquals(10, c.deathSpellAt, "its ten count from its use");
        assertFalse(Achievements.deathSpellReady(c));
        Achievements.switchOff(c, f);
        assertFalse(Achievements.session(plugin, gm, DAY.plusDays(10)).contains("Death Spell"), "one session after its use");
        assertEquals(1, Achievements.since(c));
    }
}
