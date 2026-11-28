package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 26, seeing and hearing in a fight (RULED 11-14 as Fallout 2's {@code isWithinPerception}); the Sneak check without a roll (Marek
 * 11-28: *"skill checks should not be rolls in Falloťák. So we need to change it in a way that it is harder to pass sneak check the more
 * visible/heard you are."*), its factors Jagged Alliance 2's tables and the army's seen areas.
 */
class SensesTest extends MockGame {

    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); }

    @Test
    void notSneakingFallout2sRanges() {
        assertTrue(Senses.perceives(5, false, 25, true, true, null), "seen in front within Perception × 5");
        assertFalse(Senses.perceives(5, false, 25.5, true, true, null));
        assertFalse(Senses.perceives(5, false, 12, false, true, null), "behind him: not seen ...");
        assertTrue(Senses.perceives(5, false, 10, false, true, null), "... but heard within Perception × 2");
        assertFalse(Senses.perceives(5, false, 12, true, false, null), "a wall between: not seen");
        assertTrue(Senses.perceives(5, false, 9, true, false, null), "heard through it");
        assertFalse(Senses.perceives(5, true, 12, true, true, null), "a blinded watcher sees nothing");
        assertTrue(Senses.inFront(0, 0, 0, 0, 5), "yaw 0 faces +z");
        assertTrue(Senses.inFront(0, 0, 0, 5, 0.01), "at his side: the front half");
        assertFalse(Senses.inFront(0, 0, 0, 0, -5));
    }

    @Test
    void ja2sTablesAndTheArmysAreas() {
        assertEquals(1, Senses.facing(0), 1e-9);
        assertEquals(0.857, Senses.facing(45), 1e-9);
        assertEquals(0.571, Senses.facing(-90), 1e-9);
        assertEquals(0, Senses.facing(135), 1e-9, "behind-side: CJC's 0 (JA2, 1998: stealth attacks easier)");
        assertEquals(0, Senses.facing(180), 1e-9);
        assertEquals(1.0, Senses.light(15), 1e-9, "full light = JA2's daylight");
        assertEquals(0.43, Senses.light(4), 1e-9, "moonlight = JA2's normal night");
        assertEquals(0.09, Senses.light(0), 1e-9, "darkness = JA2's darkest");
        assertEquals(1, Senses.size(0, 0), 1e-9);
        assertEquals(Math.sqrt(Rules.exposure(2, 0)), Senses.size(2, 0), 1e-9);
        assertTrue(Senses.size(2, 0) < Senses.size(1, 0) && Senses.size(1, 0) < 1, "prone smaller than crouched, crouched than standing, head-on");
    }

    @Test
    void theCheckIsAComparisonInsideFallout2sCuts() {
        double r = 25;
        assertTrue(Senses.within(6, r, 50), "within a quarter: always perceived");
        assertFalse(Senses.within(17, r, 0), "beyond two thirds: never, whatever his Sneak");
        assertEquals(60, Senses.need(10, r), 1e-9);
        assertTrue(Senses.within(10, r, 50), "Sneak 50 against 60: perceived");
        assertFalse(Senses.within(13, r, 50), "Sneak 50 against 48: not");
        assertTrue(Senses.within(10, r, 50) == Senses.within(10, r, 50), "no roll: the same every time");
        assertTrue(Senses.within(6, r, 120));
        assertFalse(Senses.within(6, r, 121), "over 120 the quarter is a block less (F2's)");
    }

    @Test
    void theMoreVisibleOrHeardTheHarder() {
        double sneak = 40, d = 12;
        Senses.Sneaker day = Senses.Sneaker.of(5, sneak, 0, 15, 0, 0, Senses.SILENT);
        assertEquals(25, day.sight(), 1e-9);
        assertTrue(Senses.perceives(5, false, d, true, true, day), "standing in daylight, straight ahead: seen (need " + Senses.need(d, 25) + ")");
        Senses.Sneaker night = Senses.Sneaker.of(5, sneak, 0, 4, 0, 0, Senses.SILENT);
        assertFalse(Senses.perceives(5, false, d, true, true, night), "the same at night: unseen (" + night.sight() + " blocks of sight)");
        Senses.Sneaker prone = Senses.Sneaker.of(5, sneak, 0, 15, 2, 0, Senses.SILENT);
        assertFalse(Senses.perceives(5, false, d, true, true, prone), "prone head-on: unseen");
        Senses.Sneaker side = Senses.Sneaker.of(5, sneak, 90, 15, 0, 0, Senses.SILENT);
        assertFalse(Senses.perceives(5, false, d, true, true, side), "at his side: unseen");
        // hearing (behind him, so not seen): silent, walking, crawling, a gunshot
        assertFalse(Senses.perceives(5, false, 3, false, true, Senses.Sneaker.of(5, sneak, 180, 15, 0, 0, Senses.SILENT)), "standing still: no sound");
        Senses.Sneaker walk = Senses.Sneaker.of(5, sneak, 180, 15, 0, 0, Senses.MOVED), crawl = Senses.Sneaker.of(5, sneak, 180, 15, 2, 0, Senses.MOVED);
        assertTrue(Senses.perceives(5, false, 5, false, true, walk), "walking, 5 blocks: heard (need 50)");
        assertFalse(Senses.perceives(5, false, 5, false, true, crawl), "crawling, 5 blocks: not (JA2: two ninths quieter)");
        assertTrue(Senses.perceives(5, false, 9.9, false, true, Senses.Sneaker.of(5, 200, 180, 15, 2, 0, Senses.LOUD)), "a gunshot: heard whatever his Sneak");
        assertFalse(Senses.perceives(5, false, 10.5, false, true, Senses.Sneaker.of(5, 0, 180, 15, 0, 0, Senses.LOUD)), "beyond hearing even a gunshot");
    }

    /** Places a figure in clear air facing +z (yaw 0). */
    private static Location place(Entity e, Location at) {
        Location l = at.clone();
        l.setYaw(0);
        l.setPitch(0);
        e.teleport(l);
        return l;
    }

    @Test
    void inAFightTheyActOnlyOnWhomTheyPerceiveAndTheSneakIsAButton() {
        PlayerMock a = player();
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("raiders:pond"), "fight", 2), true));
        Travel.sceneTerrain = "road";
        assertTrue(Travel.battleMap(plugin, a, Arena.Mode.AMBUSH).startsWith("AMBUSH"));
        Battle.State s = plugin.battle.state(a);
        Battle.Fight f = s.fight;
        UUID u1 = f.dummies.get(0), u2 = f.dummies.get(1);
        Battle.Target t1 = f.targets.get(u1), t2 = f.targets.get(u2);
        LivingEntity e1 = (LivingEntity) server.getEntity(u1), e2 = (LivingEntity) server.getEntity(u2);
        Location x = a.getLocation().clone().add(0, 120, 0);
        place(e1, x);
        place(e2, x.clone().add(60, 0, 0));
        int p = t1.a[Rules.P];
        List<org.bukkit.entity.Player> ps = plugin.battle.players(f);
        a.teleport(x.clone().add(0, 0, 8));
        assertEquals(a, plugin.battle.raiders.pick(f, u1, ps), "in front of him: seen");
        assertFalse(plugin.battle.unseen(s, e1, a));
        a.teleport(x.clone().add(0, 0, -(p * Senses.HEAR + 3)));
        assertNull(plugin.battle.raiders.pick(f, u1, ps), "behind him, beyond his hearing: he goes for nobody");
        assertTrue(plugin.battle.unseen(s, e1, a), "unaware of him: the crit ×2");
        // sneaking, by the button: still, close behind him = silent; a block walked = the hearing check
        Menus.fightActions(a);
        click("Sneak: OFF");
        assertTrue(s.sneaking);
        assertNotNull(page().button("Sneak: ON"));
        a.teleport(x.clone().add(0, 0, -3));
        s.turnFrom = a.getLocation().toBlockLocation();
        assertFalse(plugin.battle.perceives(t1, e1, a), "standing still behind him: no sound");
        a.teleport(x.clone().add(1, 0, -3));
        double sneak = plugin.character(a).skill("Sneak"), d = e1.getLocation().distance(a.getLocation()), need = Senses.need(d, p * Senses.HEAR);
        assertTrue(sneak < need, "the test is not empty: Sneak " + sneak + " against " + need);
        assertTrue(plugin.battle.perceives(t1, e1, a), "a block walked: heard (Sneak " + sneak + " against " + need + ")");
        s.sneaking = false;
        // nobody perceived: the one shot at by an unseen attacker runs (F2's _combat_ai), the other holds
        a.teleport(x.clone().add(30, 0, -40));
        assertNull(plugin.battle.raiders.pick(f, u1, ps));
        assertNull(plugin.battle.raiders.pick(f, u2, ps));
        t1.hurtSinceTurn = true;
        t1.byParty = true;
        said(a);
        plugin.battle.endTurnFor(a);
        server.getScheduler().performTicks(400);
        String turn = said(a);
        assertTrue(t1.flees, turn);
        assertTrue(turn.contains("somebody is shooting at"), turn);
        assertFalse(t2.flees, turn);
        assertTrue(turn.contains(t2.name + " sees and hears none of you"), turn);
        if (plugin.battle.inBattle(a)) plugin.battle.stop(a);
    }
}
