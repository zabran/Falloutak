package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.LivingEntity;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 28 (RULED 11-30, OPEN 53, `05d-MACHINES` §2): the drone jammer on the belt, on or off for 1 AP; within 50 blocks of its carrier a
 * drone flown by an operator loses its link (the home-built and the FPVs fall, the factory ones hover until it is off or out of reach),
 * the party's own too; the thinking one, the AI-flown and the kite go on. TODO 91: a raider group's operator flies its drone in the
 * enemies' turn (his own turn is its); he down, it falls or lands.
 */
class JammerTest extends MockGame {

    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); }

    private static Production.Design design(String cat, String name) {
        Production.Design d = Production.design(cat, name);
        assertNotNull(d, name);
        return d;
    }

    private static ItemStack drone(String name) { return Items.made(design("Drones", name), 1, 100); }

    private static ItemStack jammer() { return Items.made(design("Alarms", Jammer.NAME), 1, 100); }

    /** A battle map with two raiders (the party first); his belt: hotbar keys 3 and 4 (slots 2, 3) as given, before it. */
    private Battle.State fight(PlayerMock p, ItemStack slot2, ItemStack slot3) {
        if (slot2 != null) p.getInventory().setItem(2, slot2);
        if (slot3 != null) p.getInventory().setItem(3, slot3);
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("raiders:pond"), "fight", 2), true));
        Travel.sceneTerrain = "road";
        String r = Travel.battleMap(plugin, p, Arena.Mode.AMBUSH);
        assertTrue(r.startsWith("AMBUSH"), r);
        Battle.State s = plugin.battle.state(p);
        assertTrue(s.own);
        return s;
    }

    private Battle.Target up(Battle.State s) {
        assertEquals(1, s.launched.size(), "one drone up");
        return s.fight.targets.get(s.launched.keySet().iterator().next());
    }

    private LivingEntity body(UUID u) { return (LivingEntity) server.getEntity(u); }

    /** The fight's enemy raiders, by entity. */
    private Map<LivingEntity, Battle.Target> raiders(Battle.State s) {
        Map<LivingEntity, Battle.Target> m = new HashMap<>();
        for (UUID u : s.fight.dummies) { Battle.Target t = s.fight.targets.get(u); if (!t.ally && t.drone == null) m.put(body(u), t); }
        assertEquals(2, m.size());
        return m;
    }

    private void enemies(Battle.Fight f) { for (int i = 0; i < 200 && f.enemyPhase && !f.over; i++) server.getScheduler().performTicks(20); }

    private String turn(PlayerMock a) {
        said(a);
        plugin.battle.endTurnFor(a);
        enemies(plugin.battle.state(a).fight);
        server.getScheduler().performTicks(400);
        return said(a);
    }

    /** A figure set {@code dz} blocks off him and {@code dy} up, facing him, the lane between them cleared (the road map's cover). */
    private void put(PlayerMock a, UUID u, double dz, double dy) {
        Location here = a.getLocation(), at = here.clone().add(0, dy, dz);
        for (int x = -2; x <= 2; x++) for (int z = (int) -Math.abs(dz) - 1; z <= Math.abs(dz) + 1; z++) for (int y = 0; y <= (int) dy + 3; y++)
            world.getBlockAt(here.getBlockX() + x, here.getBlockY() + y, here.getBlockZ() + z).setType(Material.AIR);
        at.setDirection(a.getLocation().toVector().subtract(at.toVector()).setY(0));
        server.getEntity(u).teleport(at);
    }

    @Test
    void theJammerOnTheBeltSwitchesOnAndOffForOneAp() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        Battle.State s = fight(p, null, jammer());
        assertEquals("item:" + Items.id(jammer()), Battle.beltKind(p.getInventory().getItem(3)), "a belt item, used from there");
        int ap = s.ap;
        String m = plugin.battle.useBelt(p, s, c, 3);
        assertNotNull(m);
        assertTrue(m.contains("ON") && m.contains(Jammer.RANGE + " blocks"), m);
        assertTrue(s.fight.jammers.contains(p.getUniqueId()));
        assertEquals(ap - Jammer.AP, s.ap, "1 AP");
        assertNotNull(p.getInventory().getItem(3), "not used up: on for the fight");
        assertTrue(p.getInventory().getItem(3).getItemMeta().getEnchantmentGlintOverride(), "it glints while it is on");
        plugin.battle.useBelt(p, s, c, 3);
        assertFalse(s.fight.jammers.contains(p.getUniqueId()), "off again");
        assertEquals(ap - 2 * Jammer.AP, s.ap);
        assertTrue(Jammer.text(design("Alarms", Jammer.NAME)).contains("switches it on or off"), "its description says how");
        assertEquals("", Jammer.text(design("Drones", "Recon quadcopter")));
        plugin.battle.stop(p);
        assertEquals(1, java.util.Arrays.stream(p.getInventory().getContents()).filter(it -> Jammer.is(Items.id(it))).mapToInt(ItemStack::getAmount).sum(),
                "his jammer back in his gear after the fight");
    }

    @Test
    void itCutsHisOwnFactoryDroneWhichHoversUntilItIsOffOrOutOfReach() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        Battle.State s = fight(p, drone("Recon quadcopter"), jammer());
        plugin.battle.useBelt(p, s, c, 2);   // up
        Battle.Target t = up(s);
        assertTrue(Jammer.jammable(t), "flown over a radio link");
        said(p);
        plugin.battle.useBelt(p, s, c, 3);   // the jammer on, beside it
        assertTrue(said(p).contains("loses its link"));
        assertTrue(t.linkLost && !t.dead && !t.stopped, "the factory one hovers");
        assertTrue(t.label().contains("LINK LOST"), t.label());
        int ap = s.ap;
        String m = plugin.battle.useBelt(p, s, c, 2);
        assertTrue(m.contains("has lost its link"), "it cannot be flown: " + m);
        assertNull(s.flight);
        assertEquals(ap, s.ap, "no AP for it");
        plugin.battle.useBelt(p, s, c, 3);   // off
        assertFalse(t.linkLost, "its link back when the jammer is off");
        plugin.battle.useBelt(p, s, c, 3);   // on again
        assertTrue(t.linkLost);
        body(s.launched.keySet().iterator().next()).teleport(p.getLocation().clone().add(Jammer.RANGE + 10, 3, 0));
        Jammer.sweep(plugin.battle, s.fight);
        assertFalse(t.linkLost, "out of its reach: the link is back");
        plugin.battle.stop(p);
    }

    @Test
    void anFpvFallsAndALaunchInItsReachIsRefused() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        Battle.State s = fight(p, drone("FPV strike drone"), jammer());
        plugin.battle.useBelt(p, s, c, 3);   // on
        int ap = s.ap;
        String m = plugin.battle.useBelt(p, s, c, 2);
        assertTrue(m.contains("would not keep its link"), m);
        assertTrue(s.launched.isEmpty(), "not launched");
        assertEquals(ap, s.ap, "no AP for a launch that cannot happen");
        plugin.battle.useBelt(p, s, c, 3);   // off
        plugin.battle.useBelt(p, s, c, 2);   // up
        Battle.Target t = up(s);
        said(p);
        plugin.battle.useBelt(p, s, c, 3);   // on: it falls
        assertTrue(said(p).contains("it falls and smashes"));
        assertTrue(t.dead && t.linkLost, "the FPV has no hover of its own");
        said(p);
        plugin.battle.stop(p);
        assertTrue(said(p).contains("fell when its link was cut: lost"));
        assertEquals(0, java.util.Arrays.stream(p.getInventory().getContents()).filter(it -> it != null && String.valueOf(Items.id(it)).contains("FPV strike drone"))
                .mapToInt(ItemStack::getAmount).sum(), "lost from his gear");
    }

    @Test
    void theThinkingOneAndTheKiteGoOn() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        Battle.State s = fight(p, drone("Autonomous hunter drone"), jammer());
        Battle.Target hunter = up(s);   // it came along with the company
        assertTrue(hunter.own.thinks);
        plugin.battle.useBelt(p, s, c, 3);
        assertFalse(Jammer.jammable(hunter), "Tier IV: *\"being able to think for themselves\"*");
        assertFalse(hunter.linkLost);
        plugin.battle.stop(p);
        PlayerMock q = player();
        Character d = plugin.character(q);
        Battle.State k = fight(q, drone("Spotter kite"), jammer());
        plugin.battle.useBelt(q, k, d, 2);
        Battle.Target kite = up(k);
        plugin.battle.useBelt(q, k, d, 3);
        assertFalse(Jammer.jammable(kite), "the kite's line: no radio");
        assertFalse(kite.linkLost);
        plugin.battle.stop(q);
    }

    @Test
    void flyingItIntoAJammersReachIsRefusedAndACutTakesHimBack() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        Battle.State s = fight(p, drone("Recon quadcopter"), null);
        plugin.battle.useBelt(p, s, c, 2);
        plugin.battle.useBelt(p, s, c, 2);   // he flies it
        assertNotNull(s.flight);
        Battle.Target t = up(s);
        Location body = s.flight.body, near = body.clone().add(body.getX() < s.fight.field.getCenterX() ? 10 : -10, 2, 0);
        assertNull(plugin.battle.drones.beyond(p, s, near), "no jammer: free");
        s.fight.jammers.add(p.getUniqueId());   // a jammer at his body
        assertEquals("a jammer within " + Jammer.RANGE + " blocks would cut its link there", plugin.battle.drones.beyond(p, s, near));
        Jammer.sweep(plugin.battle, s.fight);
        assertTrue(t.linkLost);
        assertNull(s.flight, "its link cut: back in his body");
        plugin.battle.stop(p);
    }

    @Test
    void aRaiderGroupsOperatorAndHisDroneAtTheRuledOdds() {   // TODO 91 [the odds EXAMPLE]
        Random r = new Random(7);
        int n = 20_000, camp = 0, band = 0, home = 0, strike = 0, recon = 0;
        for (int i = 0; i < n; i++) {
            String a = Arena.operatorDrone("raiders:pond", 4, r), b = Arena.operatorDrone("bands", 4, r);
            if (a != null) {
                camp++;
                switch (a) { case "Home-built FPV" -> home++; case "FPV strike drone" -> strike++; case "Recon quadcopter" -> recon++; default -> fail(a); }
            }
            if (b != null) { band++; assertEquals("Home-built FPV", b, "a small band: the home-built only"); }
        }
        assertEquals(Arena.OPERATOR_CAMP, camp / (double) n, 0.015, "a tribe's group");
        assertEquals(Arena.OPERATOR_BAND, band / (double) n, 0.01, "a small band");
        assertEquals(0.5, home / (double) camp, 0.03);
        assertEquals(0.25, strike / (double) camp, 0.03);
        assertEquals(0.25, recon / (double) camp, 0.03, "Tier II or a simple Tier III: *\"simple T2 or R3\"*");
        for (int i = 0; i < 200; i++) {
            assertNull(Arena.operatorDrone("raiders:pond", Arena.OPERATOR_MIN - 1, r), "too few for an operator");
            assertNull(Arena.operatorDrone("patrol:somewhere", 6, r), "not a raider group");
        }
        for (String dn : new String[]{"Home-built FPV", "FPV strike drone", "Recon quadcopter"}) {
            Production.Design d = design("Drones", dn);
            assertTrue(d.tier == 2 || d.tier == 3 && d.rarity == 1, dn);
        }
    }

    @Test
    void theOperatorFliesHisReconAndHisOwnTurnIsIts() {   // TODO 91
        PlayerMock a = player();
        plugin.character(a).hp = 1000;
        Battle.State s = fight(a, null, null);
        var rs = raiders(s);
        LivingEntity opE = rs.keySet().iterator().next();
        Battle.Target op = rs.get(opE);
        Battle.Target t = Arena.operate(plugin, s.fight, world, opE, op, "Recon quadcopter", new Random(1));
        assertNotNull(t);
        assertEquals(opE.getUniqueId(), t.operator);
        assertEquals(op.skill, t.skill, "its attacks by its operator's skill");
        assertEquals(op.group, t.group, "a figure of his group");
        assertTrue(Jammer.jammable(t), "an operator's drone: jammable");
        assertTrue(op.piloting && op.label().contains("flying a drone"), op.label());
        UUID du = op.flies;
        put(a, du, 8, Drones.HOVER);
        String heard = turn(a);
        assertTrue(heard.contains(op.name + " flies his drone from where he stands"), heard);
        assertFalse(t.linkLost);
        plugin.battle.stop(a);
    }

    @Test
    void theOperatorsFpvDivesInTheEnemiesTurn() {   // TODO 91
        PlayerMock a = player();
        Character c = plugin.character(a);
        c.hp = 1000;
        Battle.State s = fight(a, null, null);
        var rs = raiders(s);
        LivingEntity opE = rs.keySet().iterator().next();
        Battle.Target op = rs.get(opE);
        Battle.Target t = Arena.operate(plugin, s.fight, world, opE, op, "FPV strike drone", new Random(1));
        put(a, op.flies, 8, Drones.HOVER);
        plugin.battle.d100 = () -> 2;
        int hp = c.hp;
        String heard = turn(a);
        assertTrue(heard.contains(t.name + " dives at you"), heard);
        assertTrue(t.dead, "spent");
        assertTrue(c.hp < hp, heard);
        assertFalse(op.piloting, "spent: he fights on with his own weapon");
        plugin.battle.stop(a);
    }

    @Test
    void theJammerDropsTheEnemysOperatorsDroneNotTheAis() {   // TODO 28 with 91
        PlayerMock a = player();
        Character c = plugin.character(a);
        c.hp = 1000;
        Battle.State s = fight(a, null, jammer());
        var rs = raiders(s);
        var it = rs.entrySet().iterator();
        var e1 = it.next();
        Battle.Target recon = Arena.operate(plugin, s.fight, world, e1.getKey(), e1.getValue(), "Recon quadcopter", new Random(1));
        put(a, e1.getValue().flies, 10, Drones.HOVER);
        Arena.Foe aiFoe = Arena.FOES.get("drone-recon");   // an AI's own recon beside it: no operator
        LivingEntity aiE = Arena.spawn(world, aiFoe, a.getLocation().clone().add(0, 0, -10), "the AI's recon");
        Battle.Target ai = Arena.target(aiFoe, "the AI's recon", new Random(1));
        ai.group = 99;   // a lair of its own
        s.fight.dummies.add(aiE.getUniqueId());
        s.fight.targets.put(aiE.getUniqueId(), ai);
        assertFalse(Jammer.jammable(ai), "the AI-flown go on");
        assertTrue(plugin.battle.raiders.spotted(s.fight, e1.getValue(), a, true), "linked, his recon spots for his side");
        plugin.battle.useBelt(a, s, c, 3);   // on
        assertTrue(recon.linkLost && !recon.dead, "the operator's factory recon hovers");
        assertFalse(e1.getValue().piloting, "his controller is dead in his hands: he fights");
        assertFalse(ai.linkLost);
        assertFalse(plugin.battle.raiders.spotted(s.fight, e1.getValue(), a, true), "cut off, it spots for nobody");
        String heard = turn(a);
        assertTrue(heard.contains(recon.name + " hovers where it is: its link is cut"), heard);
        plugin.battle.stop(a);
    }

    @Test
    void itsOperatorDownTheFpvFallsAndTheReconLandsWhole() {   // TODO 91: *"its operator down, it falls or hovers"*
        PlayerMock a = player();
        Character c = plugin.character(a);
        Battle.State s = fight(a, null, null);
        var rs = raiders(s);
        var it = rs.entrySet().iterator();
        var e1 = it.next();
        var e2 = it.next();
        Battle.Target fpv = Arena.operate(plugin, s.fight, world, e1.getKey(), e1.getValue(), "Home-built FPV", new Random(1));
        Battle.Target recon = Arena.operate(plugin, s.fight, world, e2.getKey(), e2.getValue(), "Recon quadcopter", new Random(1));
        e1.getValue().hp = 0;   // dying
        Jammer.sweep(plugin.battle, s.fight);
        assertTrue(fpv.dead && fpv.linkLost, "the FPV falls");
        assertFalse(recon.linkLost, "the other's still flies");
        e2.getValue().gaveUp = true;
        Jammer.sweep(plugin.battle, s.fight);
        assertTrue(recon.stopped && recon.linkLost && !recon.dead, "the recon lands where it is: whole");
        assertTrue(recon.outOfIt());
        assertTrue(recon.label().contains("no link: landed"), recon.label());
        e1.getValue().dead = true;
        assertTrue(plugin.battle.checkOver(a, s, c), "nothing of theirs left to fight: over");
        plugin.battle.stop(a);
    }
}
