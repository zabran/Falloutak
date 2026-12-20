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
    void notSneakingTheRangesByFacingLightAndSize() {
        Senses.Seen day = Senses.Seen.of(5, 0, 15, 0, 0, Senses.SILENT, null);
        assertEquals(25, day.sight(), 1e-9, "Perception × 5 straight ahead in daylight");
        assertEquals(10, day.hear(), 1e-9, "heard within × 2 even standing still, when not sneaking");
        assertTrue(Senses.perceives(5, false, 25, true, day));
        assertFalse(Senses.perceives(5, false, 25.5, true, day));
        assertFalse(Senses.perceives(5, false, 12, false, day), "a wall between: not seen ...");
        assertTrue(Senses.perceives(5, false, 9, false, day), "... but heard through it");
        assertFalse(Senses.perceives(5, true, 12, true, day), "a blinded watcher sees nothing");
        Senses.Seen night = Senses.Seen.of(5, 0, 4, 0, 0, Senses.SILENT, null);
        assertEquals(25 * 0.43, night.sight(), 1e-9, "the light for everyone (Marek 11-28: sneaking only increases the odds)");
        assertFalse(Senses.perceives(5, false, 12, true, night));
        assertEquals(25 * 0.571, Senses.Seen.of(5, 90, 15, 0, 0, Senses.SILENT, null).sight(), 1e-9, "at his side");
        assertEquals(0, Senses.Seen.of(5, 180, 15, 0, 0, Senses.SILENT, null).sight(), 1e-9, "behind him: not seen at all");
        assertEquals(25 * Math.sqrt(Rules.exposure(2, 0)), Senses.Seen.of(5, 0, 15, 2, 0, Senses.SILENT, null).sight(), 1e-9, "prone head-on");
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
        assertTrue(Senses.size(2, 0) < Senses.size(1, 0) && Senses.size(1, 0) < 1, "prone smaller than crouched, crouched than standing, head-on");
    }

    @Test
    void sneakingHalvesTheRangeEvery75AndNeverToNothing() {
        assertEquals(25 * 2.0 / 3, Senses.reach(25, 0.0), 1e-9, "sneaking with no skill: two thirds (F2's failing Sneak)");
        assertEquals(25 * 2.0 / 3 / 2, Senses.reach(25, 75.0), 1e-9, "every 75 halves it");
        double f2 = Senses.reach(25, 100.0);
        assertTrue(f2 > 25 / 4.0 && f2 < 25 / 4.0 + 0.5, "Sneak 100 ≈ F2's working Sneak, a quarter: " + f2);
        double top = Senses.reach(25, 300.0);
        assertEquals(25 * 2.0 / 3 / 16, top, 1e-9);
        assertTrue(top > 1 && top < 1.1, "300: about a block straight ahead in daylight: crazy, not invisible (" + top + ")");
        assertTrue(Senses.reach(25, 1000.0) > 0, "never nothing");
        assertEquals(25, Senses.reach(25, null), 1e-9, "not sneaking: all of it");
        assertEquals(0, Senses.need(17, 25), 1e-9, "beyond two thirds no Sneak is needed");
        assertEquals(75, Senses.need(25 / 3.0, 25), 1e-9, "a third of the range needs 75");
        assertEquals(Double.POSITIVE_INFINITY, Senses.need(0, 25), "touching him: no Sneak is enough");
        assertTrue(Senses.need(1, 25) > Senses.need(5, 25), "no roll: the closer, the more it needs");
    }

    @Test
    void theMoreVisibleOrHeardTheHarder() {
        double sneak = 40, d = 9;
        Senses.Seen day = Senses.Seen.of(5, 0, 15, 0, 0, Senses.SILENT, sneak);
        assertTrue(Senses.perceives(5, false, d, true, day), "standing in daylight, straight ahead, 9 blocks: seen (reach " + Senses.reach(25, sneak) + ")");
        assertFalse(Senses.perceives(5, false, d, true, Senses.Seen.of(5, 0, 4, 0, 0, Senses.SILENT, sneak)), "the same at night: unseen");
        assertFalse(Senses.perceives(5, false, d, true, Senses.Seen.of(5, 0, 15, 2, 0, Senses.SILENT, sneak)), "prone head-on: unseen");
        assertFalse(Senses.perceives(5, false, d, true, Senses.Seen.of(5, 90, 15, 0, 0, Senses.SILENT, sneak)), "at his side: unseen");
        assertTrue(Senses.perceives(5, false, d, true, Senses.Seen.of(5, 0, 15, 0, 0, Senses.SILENT, null)), "not sneaking, the same spot: seen");
        // hearing (behind him, so not seen): a sneaker still, walking, crawling, a gunshot
        assertFalse(Senses.perceives(5, false, 3, true, Senses.Seen.of(5, 180, 15, 0, 0, Senses.SILENT, sneak)), "a sneaker standing still: no sound");
        assertTrue(Senses.perceives(5, false, 3, true, Senses.Seen.of(5, 180, 15, 0, 0, Senses.SILENT, null)), "not sneaking he is heard even still");
        Senses.Seen walk = Senses.Seen.of(5, 180, 15, 0, 0, Senses.MOVED, sneak), crawl = Senses.Seen.of(5, 180, 15, 2, 0, Senses.MOVED, sneak);
        double w = Senses.reach(10, sneak), c = Senses.reach(10 * 7.0 / 9, sneak);
        assertTrue(Senses.perceives(5, false, (w + c) / 2, true, walk), "walking: heard at " + (w + c) / 2);
        assertFalse(Senses.perceives(5, false, (w + c) / 2, true, crawl), "crawling: not (JA2: two ninths quieter)");
        assertTrue(Senses.perceives(5, false, 59.9, true, Senses.Seen.of(5, 180, 15, 2, 0, Senses.LOUD, 300.0)), "a gunshot: heard whatever his Sneak (the 114th: JA2's 60)");
        assertFalse(Senses.perceives(5, false, 60.5, true, Senses.Seen.of(5, 180, 15, 0, 0, Senses.LOUD, 0.0)), "beyond hearing even a gunshot");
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
        plugin.character(a).points[Rules.skillIndex("Sneak")] += 300;   // a master sneaker: the same walk unheard
        assertFalse(plugin.battle.perceives(t1, e1, a), "Sneak " + plugin.character(a).skill("Sneak") + ": unheard at " + d);
        plugin.character(a).points[Rules.skillIndex("Sneak")] -= 300;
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
