package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** The city houses' elevators (TODO 256). */
class ElevatorsTest extends MockGame {
    Path dir;
    Elevators e;

    @BeforeEach
    void one() throws Exception {
        dir = Files.createTempDirectory("lifts");
        Files.writeString(dir.resolve(Elevators.FILE), "{\"elevators\":[{\"world\":\"" + world.getName() + "\",\"name\":\"The tall house\",\"x\":100,\"z\":50,\"dx\":1,\"dz\":0,\"floors\":[4,8,12,16,20],\"dead\":false},"
                + "{\"world\":\"" + world.getName() + "\",\"name\":\"The ruin\",\"x\":200,\"z\":50,\"dx\":0,\"dz\":-1,\"floors\":[4,12,16],\"all\":[4,8,12,16,20],\"dead\":true}]}");
        e = plugin.elevators;
        assertTrue(e.load(dir).contains("2 in"));
    }

    private PlayerMock at(int i, int floor) { PlayerMock p = player(); plugin.character(p); p.teleport(e.lifts.get(i).landing(world, floor)); return p; }

    @Test
    void itTakesEverybodyAtTheDoorAndNobodyElse() {
        PlayerMock a = at(0, 0), b = at(0, 0), c = player();
        c.teleport(new Location(world, 110, 4, 50));
        assertEquals(new Elevators.At(e.lifts.get(0), 0), e.at(a.getLocation()));
        assertNull(e.at(c.getLocation()));
        assertTrue(e.ride(a, 3).contains("floor 3"));
        assertEquals(16, a.getLocation().getY(), 1e-9);
        assertEquals(16, b.getLocation().getY(), 1e-9);
        assertEquals(4, c.getLocation().getY(), 1e-9);
        assertEquals(102.5, a.getLocation().getX(), 1e-9, "out on the landing");
        assertTrue(e.ride(a, 3).startsWith("!"));
        assertTrue(e.ride(c, 1).startsWith("!"));
    }

    @Test
    void aDeadOneIsAShaftToClimb() {
        PlayerMock p = at(1, 0);
        Character c = plugin.character(p);
        assertTrue(e.ride(p, 1).contains("EMP"));
        assertEquals(4, p.getLocation().getY(), 1e-9);
        int n = Elevators.reach(c);
        assertEquals((int) Math.floor(c.skill("Athletics") / Elevators.CLIMB), n);
        c.points[Rules.skillIndex("Athletics")] += 200;
        assertTrue(Elevators.reach(c) > n);
        double was = c.clock;
        assertTrue(e.climb(p, 1).contains("floor 2"), "the house's own number: the first floor is gone");
        assertEquals(12, p.getLocation().getY(), 1e-9);
        c.points[Rules.skillIndex("Athletics")] -= 400;
        assertTrue(e.climb(p, 0).startsWith("!"), "too weak for it");
        assertTrue(c.clock >= was);
    }

    @Test
    void theGmGivesItPowerAndItIsKept() {
        PlayerMock p = at(1, 0);
        p.setOp(true);
        e.page(p);
        click("GM: it runs");
        assertTrue(e.runs(e.lifts.get(1)));
        Elevators again = new Elevators(plugin);
        again.load(dir);
        assertTrue(again.runs(again.lifts.get(1)), "kept");
        assertTrue(e.ride(p, 2).contains("floor 3"));
    }

    @Test
    void nearHisMisfortuneEvenADeadOneComesAndGoesWrong() {
        PlayerMock p = at(1, 0);
        Character c = CapersTest.hold(plugin.character(p), "arag");
        assertTrue(e.ride(p, 1).startsWith("!"));
        c.switched.add("jinx");
        assertFalse(e.ride(p, 1).startsWith("!"), "it comes when it is called");
    }

    @Test
    void eachWayItGoesWrong() {
        Elevators.Lift l = e.lifts.get(0);
        PlayerMock a = at(0, 0), b = at(0, 0);
        List<org.bukkit.entity.Player> in = new ArrayList<>(List.of(a, b));
        double was = plugin.character(a).clock;
        e.wrong(l, 0, 2, in, a, Elevators.Mishap.STUCK, new Random(1));
        assertEquals(12, a.getLocation().getY(), 1e-9);
        assertTrue(plugin.character(a).clock >= was + 1 && plugin.character(b).clock >= 1, "their hours in the dark");
        e.wrong(l, 2, 4, in, a, Elevators.Mishap.WRONG, new Random(1));
        assertTrue(a.getLocation().getY() != 20 && a.getLocation().getY() != 12, "neither here nor there");
        assertTrue(e.wrong(l, 0, 1, in, a, Elevators.Mishap.WITHOUT, new Random(1)).contains("others are gone"));
        assertEquals(8, b.getLocation().getY(), 1e-9);
        assertNotEquals(8, a.getLocation().getY(), 1e-9);
        assertTrue(e.wrong(l, 0, 1, new ArrayList<>(List.of(a)), a, Elevators.Mishap.WITHOUT, new Random(1)).contains("without you"));
        assertTrue(e.wrong(l, 0, 4, in, a, Elevators.Mishap.MUSIC, new Random(1)).contains("song"));
        assertEquals(20, a.getLocation().getY(), 1e-9);
        assertTrue(e.runs(l));
        e.wrong(l, 0, 4, in, a, Elevators.Mishap.DROP, new Random(1));
        assertTrue(a.getLocation().getY() < 20);
        assertFalse(e.runs(l), "its cable is gone");
    }

    /** The 244th: *"with some chance the original, i.e. crash or explode"*. */
    @Test
    void itCrashesDownTheWholeShaftOrExplodes() {
        Elevators.Lift l = e.lifts.get(0);
        PlayerMock a = at(0, 0), far = player();
        Character c = plugin.character(a), f = plugin.character(far);
        far.teleport(new Location(world, 150, 20, 50));
        c.points[Rules.skillIndex("Athletics")] = -200;
        c.hp = c.hpMax();
        double was = c.hp, his = f.hp;
        e.wrong(l, 0, 4, new ArrayList<>(List.of(a)), a, Elevators.Mishap.CRASH, new Random(1));
        assertEquals(l.floors()[0], a.getLocation().getY(), 1e-9, "down on the ground floor");
        assertTrue(c.hp < was, "a fall of the whole shaft");
        assertTrue(e.why(l).contains("cable"));
        c.hp = c.hpMax(); was = c.hp;
        e.wrong(l, 0, 3, new ArrayList<>(List.of(a)), a, Elevators.Mishap.BURST, new Random(1));
        assertEquals(l.floors()[3], a.getLocation().getY(), 1e-9);
        assertTrue(c.hp < was, "he stood beside it");
        assertEquals(his, f.hp, 1e-9, "far enough");
        assertFalse(e.runs(l));
        assertTrue(e.why(l).contains("hole"));
        int bad = 0;
        Random r = new Random(5);
        for (int i = 0; i < 7000; i++) if (Elevators.Mishap.values()[r.nextInt(Elevators.Mishap.values().length)].ordinal() >= Elevators.Mishap.CRASH.ordinal()) bad++;
        assertEquals(2000, bad, 200, "two times in seven");
    }
}
