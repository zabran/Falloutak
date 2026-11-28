package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** Morale per creature (05 §5, RULED 11-14: Fallout 2's AI packets; TODO 25, built 0.120.0). */
class MoraleTest {

    static Battle.Target raider(int runAway) {
        Battle.Target t = new Battle.Target("Raider", 30, 5, 2, 0.2, new int[]{5, 6, 3, 5, 5, 4, 5}, 50);
        t.runAway = runAway;
        return t;
    }

    @Test
    void itBreaksUnderItsRunAwayShareOfHp() {
        Battle.Target t = raider(40);
        t.hp = 12;
        assertNull(Raiders.morale(t), "12 of 30 = 40 %: not under it");
        assertFalse(t.flees);
        t.hp = 11;
        String r = Raiders.morale(t);
        assertNotNull(r);
        assertTrue(r.contains("breaks and runs") && r.contains("40 %"), r);
        assertTrue(t.flees);
        assertNull(Raiders.morale(t), "once");
    }

    @Test
    void blindedOrALegCrippledItRunsTooButNeverAtZero() {
        Battle.Target b = raider(25);
        b.blind = true;
        assertTrue(Raiders.morale(b).contains("blinded"));
        Battle.Target l = raider(25);
        l.legCrippled = true;
        assertTrue(Raiders.morale(l).contains("leg crippled"));
        Battle.Target never = raider(0);
        never.hp = 1;
        never.blind = true;
        assertNull(Raiders.morale(never), "the Radmie, the ticks, Jožin: never");
        assertFalse(never.flees);
        Battle.Target dying = raider(40);
        dying.hp = 0;
        assertNull(Raiders.morale(dying), "a dying one runs nowhere");
    }

    @Test
    void theStatblocksCarryTheirLevels() {
        assertEquals(40, Arena.FOES.get("raider").runAway());
        assertEquals(75, Arena.FOES.get("trader").runAway());
        assertEquals(0, Arena.FOES.get("radmie").runAway());
        assertEquals(25, Arena.FOES.get("tigers").runAway());
    }
}
