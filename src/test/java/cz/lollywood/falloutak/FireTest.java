package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 77, the Ropák's fire (`09d` §1 [my form]: *its fat burns, a burning one spreads fire*), on `05b` §1 (RULED 11-18: Fire = being
 * set aflame; a grenade deals the type of what it holds) and `05c` §7 (burning as Fallout 2's code: no harm over time): a Fire hit goes
 * through the Fire armour, whom fire reaches is set aflame, a fat body flares once onto whoever stands beside it, the fire bottle is
 * thrown as Fallout 2's Molotov cocktail and burns.
 */
class FireTest extends MockGame {

    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); }

    @Test
    void aPersonsFireArmourIsHisPiecesOwnFire() {
        Random was = Arena.OUTFITS;
        try {
            int differ = 0, burns = 0;
            for (int seed = 0; seed < 12; seed++) {
                Arena.OUTFITS = new Random(seed);
                Battle.Target t = Arena.target(Arena.FOES.get("patrol"), "guard", new Random(1));
                assertNotNull(t.fireDt, "a man in his pieces: their Fire");
                Map<String, Character.Worn> bySlot = new HashMap<>();
                for (Character.Worn w : t.worn) bySlot.put(w.slot(), w);
                for (Rules.Part q : Rules.Part.values()) {
                    Character.Worn w = bySlot.get(Character.slotOf(q));
                    int dt = 0;
                    double dr = 0;
                    if (w != null) {
                        Data.Armour a = Data.ARMOUR.get(w.set());
                        double share = Character.conditionShare(w.condition());
                        dt = (int) Math.round(Character.pieceDt(a, w, "Fire") * share);
                        dr = Math.max(-1, Math.min(0.9, Character.pieceDr(a, w, "Fire") * share / 100));
                    }
                    assertEquals(dt, t.dtAt(q, "Fire"), w + " at " + q);
                    assertEquals(dr, t.drAt(q, "Fire"), 1e-9, w + " at " + q);
                    assertEquals(t.dtAt(q), t.dtAt(q, "Normal"), "Normal as before");
                    if (Math.abs(t.drAt(q, "Fire") - t.drAt(q)) > 1e-9) differ++;
                    if (t.drAt(q, "Fire") < 0) burns++;
                }
            }
            assertTrue(differ > 0, "Fire is not the Normal armour (the test is not empty)");
            assertTrue(burns > 0, "the gambeson's padding burns (Fire DR under 0): one of the guards' outfits");
        } finally {
            Arena.OUTFITS = was;
        }
    }

    @Test
    void theRopakHasNoFireArmourAndItsFatFlaresACreatureWithoutOneKeepsItsHide() {
        Battle.Target r = Arena.target(Arena.FOES.get("ropak"), "Ropák", new Random(1));
        assertArrayEquals(new int[]{3, 8}, r.flare, "its fat's flare [EXAMPLE]");
        assertFalse(r.flared);
        for (Rules.Part q : Rules.Part.values()) { assertEquals(0, r.dtAt(q, "Fire")); assertEquals(0, r.drAt(q, "Fire"), 1e-9); }
        assertEquals(10, Battle.spread(r, null, null, 10, 1, false, "Fire"), "fire takes it whole");
        assertEquals(Combat.damage(10, 1, 0, 0, 1, 0.1, false), Battle.spread(r, null, null, 10, 1, false), "its hide against the rest");
        assertTrue(Battle.spread(r, null, null, 10, 1, false) < 10, "the test is not empty");
        Battle.Target wolf = Arena.target(Arena.FOES.get("wolves"), "wolf", new Random(1));
        assertNull(wolf.fireDt);
        assertNull(wolf.flare);
        for (double raw : new double[]{3, 12, 30})
            assertEquals(Battle.spread(wolf, null, null, raw, 1, false), Battle.spread(wolf, null, null, raw, 1, false, "Fire"), "its hide's own");
    }

    @Test
    void aPlayersFireBlastGoesThroughHisPiecesFireAndHeatsHim() {
        Character bare = DiseasesTest.human(), gambeson = DiseasesTest.human(), metal = DiseasesTest.human();
        for (String s : List.of("Chest", "Legs")) gambeson.armour.put(s, new Character.Worn("Gambeson", s, 100));
        for (String s : List.of("Head", "Chest", "Legs")) metal.armour.put(s, new Character.Worn("Metal Armor", s, 100));
        int naked = bare.blastHit(0, 20, 0, "Fire").dmg();
        assertEquals(20, naked, "bare, standing, from the front: the whole of it");
        assertEquals(naked, gambeson.blastHit(0, 20, 0, "Fire").dmg(), "the padding stops no fire (its Fire DR −10: none below 0)");
        assertTrue(gambeson.blastHit(0, 20, 0).dmg() < naked, "but it stops a blast's fragments");
        assertTrue(metal.blastHit(0, 20, 0, "Fire").dmg() < naked, "metal is great against fire (Marek)");
        Character c = DiseasesTest.human();
        double h0 = c.survival.getOrDefault(Rules.Stat.HYPERTHERMIA, 0.0);
        assertTrue(Battle.heat(c, 5).contains("Hyperthermia +15"));
        assertEquals(h0 + 15, c.survival.get(Rules.Stat.HYPERTHERMIA), 1e-9, "fire damage x3 into Hyperthermia (the survival sheet)");
    }

    /** A clear floor round {@code here}: the battle map's cover out of the way. */
    private void clear(Location here, int x0, int x1, int z0, int z1) {
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) for (int y = 0; y <= 3; y++)
            world.getBlockAt(here.getBlockX() + x, here.getBlockY() + y, here.getBlockZ() + z).setType(Material.AIR);
    }

    @Test
    void aBurningRopaksFatFlaresOntoWhoeverStandsBesideItAndTheHerdGoesUpTogether() {
        PlayerMock a = player();
        Character c = plugin.character(a);
        c.hp = 1000;
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("creature:ropak"), "fight", 4), true));
        Travel.sceneTerrain = "road";
        String r = Travel.battleMap(plugin, a, Arena.Mode.AMBUSH);
        assertTrue(r.startsWith("AMBUSH"), r);
        Battle.State s = plugin.battle.state(a);
        List<UUID> ids = new ArrayList<>(s.targets.keySet());
        assertTrue(ids.size() >= 3, "a herd: " + ids.size());
        Location here = a.getLocation().clone().add(0, 0, 6);
        here.setYaw(0f);
        here.setPitch(0f);
        clear(here, -4, 12, -4, 4);
        for (int i = 3; i < ids.size(); i++) server.getEntity(ids.get(i)).teleport(here.clone().add(0, 0, 40 + 3 * i));   // the rest far off
        LivingEntity[] le = new LivingEntity[3];
        Battle.Target[] t = new Battle.Target[3];
        double[] dx = {0, 1, 7};   // A, B beside it, C well away
        for (int i = 0; i < 3; i++) {
            le[i] = (LivingEntity) server.getEntity(ids.get(i));
            t[i] = s.targets.get(ids.get(i));
            assertNotNull(t[i].flare, "a Ropák");
            t[i].hp = 1000;
            le[i].teleport(here.clone().add(dx[i], 0, 0));
        }
        a.teleport(here.clone().add(-1, 0, 0));   // beside A, two blocks from B
        double heat0 = c.survival.getOrDefault(Rules.Stat.HYPERTHERMIA, 0.0);
        StringBuilder log = new StringBuilder();
        plugin.battle.ignite(a, s, le[0], t[0], log);
        String said = log.toString();
        assertTrue(t[0].flared && t[1].flared, "A flared, and B caught from it: " + said);
        assertFalse(t[2].flared, "C stands too far: " + said);
        int tookB = 1000 - t[1].hp, tookA = 1000 - t[0].hp;
        assertTrue(tookB >= 3 && tookB <= 8, "B took A's flare whole (no Fire armour): " + tookB + " " + said);
        assertTrue(tookA >= 3 && tookA <= 8, "and A took B's: " + tookA);
        assertEquals(1000, t[2].hp, "C untouched");
        assertEquals(2, said.split("FLARES", -1).length - 1, "each fat flares once: " + said);
        int took = 1000 - c.hp;
        assertTrue(took > 0, "the player beside A is caught: " + said);
        assertEquals(heat0 + Combat.FIRE_HYPERTHERMIA_PER_HP * took, c.survival.get(Rules.Stat.HYPERTHERMIA), 1e-9, "and heated");
        assertTrue(le[0].isVisualFire() && le[1].isVisualFire() && a.isVisualFire(), "set aflame");
        assertFalse(le[2].isVisualFire());
        StringBuilder again = new StringBuilder();
        plugin.battle.ignite(a, s, le[1], t[1], again);
        assertFalse(again.toString().contains("FLARES"), "its fat is burnt: no second flare");
        server.getScheduler().performTicks(Battle.FLAME_TICKS + 1);
        assertFalse(le[0].isVisualFire() || le[1].isVisualFire() || a.isVisualFire(), "no harm over time (Fallout 2): the flames die down");
        plugin.battle.stop(a);
    }

    @Test
    void aFireBlastReadsTheFireArmourAndSetsWhomItReachesAflame() {
        PlayerMock p = player();
        plugin.character(p).hp = 1000;
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("raiders:pond"), "fight", 1), true));
        Travel.sceneTerrain = "road";
        String r = Travel.battleMap(plugin, p, Arena.Mode.AMBUSH);
        assertTrue(r.startsWith("AMBUSH"), r);
        Battle.State s = plugin.battle.state(p);
        UUID u = s.targets.keySet().iterator().next();
        Battle.Target t = s.targets.get(u);
        LivingEntity le = (LivingEntity) server.getEntity(u);
        Location here = p.getLocation().clone().add(0, 0, 6);
        here.setYaw(0f);
        here.setPitch(0f);
        clear(here, -4, 4, -4, 4);
        for (UUID o : s.targets.keySet()) if (!o.equals(u)) server.getEntity(o).teleport(here.clone().add(0, 0, 40));
        int n = Rules.Part.values().length;
        t.partDt = new int[n];
        Arrays.fill(t.partDt, 100);   // nothing Normal gets through
        t.partDr = new double[n];
        t.fireDt = new int[n];
        t.fireDr = new double[n];
        Arrays.fill(t.fireDr, 0.5);   // half of the fire does
        t.flare = null;
        t.hp = 100_000;
        le.teleport(here);
        Location boom = here.clone().add(0, 0, 1.5);
        StringBuilder normal = new StringBuilder();
        plugin.battle.explode(p, s, plugin.character(p), boom, null, 0, normal, 10, 10);
        assertEquals(100_000, t.hp, "a Normal burst stops on his plates: " + normal);
        assertFalse(le.isVisualFire());
        int want = Battle.spread(t, le, boom.clone().add(0, 0.5, 0), 10, 1, false, "Fire");
        assertTrue(want > 0, "the test is not empty");
        StringBuilder log = new StringBuilder();
        plugin.battle.explode(p, s, plugin.character(p), boom, null, 0, log, 10, 10, "Fire", false);
        assertEquals(want, 100_000 - t.hp, "the flames through his Fire armour: " + log);
        assertTrue(log.toString().contains("The flames reach"), log.toString());
        assertTrue(le.isVisualFire(), "set aflame");
        plugin.battle.stop(p);
    }

    private static int carried(PlayerMock a, String name) {
        int n = 0;
        for (Map.Entry<String, Integer> e : Items.carried(a).entrySet()) {
            Production.Design d = Items.made(e.getKey());
            if (d != null && d.name.equals(name)) n += e.getValue();
        }
        return n;
    }

    @Test
    void theFireBottleIsAQuickItemOfItsOwnThrownAsFallout2sMolotovAndItBurns() {
        PlayerMock a = player();
        ItemStack bottles = Items.made(Production.design("Grenades", Battle.FIRE_BOTTLE), 2, 100), frag = Items.made(Production.design("Grenades", "Frag grenade"), 1, 100);
        assertNotNull(bottles, "the design exists");
        assertEquals("firegren", Battle.beltKind(bottles));
        assertEquals("grenade", Battle.beltKind(frag), "a frag grenade stays one");
        a.getInventory().setItem(12, bottles);
        a.getInventory().setItem(13, frag);
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("raiders:pond"), "fight", 1), true));
        Travel.sceneTerrain = "field";
        assertFalse(Travel.battleMap(plugin, a, Arena.Mode.AMBUSH).startsWith("!"));
        Battle.State s = plugin.battle.state(a);
        assertEquals(2, s.quick.get("firegren"));
        assertEquals(1, s.quick.get("grenade"));
        int slot = -1;
        for (int i = Battle.BELT_FIRST; i <= Battle.BELT_LAST; i++) if ("firegren".equals(plugin.battle.id(a.getInventory().getItem(i)))) slot = i;
        assertTrue(slot >= 0, "on the belt");
        // thrown for real at a raider three blocks ahead in clear air (as EmpTest's pulse grenade): 5 AP, one fewer, he burns
        Location l = a.getLocation().clone().add(0, 120, 0);
        l.setYaw(0);
        l.setPitch(0);
        a.teleport(l);
        UUID u = s.fight.dummies.get(0);
        org.bukkit.entity.Entity re = server.getEntity(u);
        re.teleport(l.clone().add(0, 0, 3));
        Battle.Target t = s.targets.get(u);
        t.hp = 100_000;
        s.ap = s.apAtAnchor = 20;
        s.lastLeft = 0;
        s.lastRight = 0;
        plugin.battle.d100 = () -> 2;   // a hit, never a critical failure
        a.getInventory().setHeldItemSlot(slot);
        server.getPluginManager().callEvent(new PlayerInteractEvent(a, Action.RIGHT_CLICK_AIR, a.getInventory().getItemInMainHand(), null, BlockFace.SELF, EquipmentSlot.HAND));
        assertEquals(20 - Combat.FIRE_BOTTLE_AP, s.ap, "Fallout 2's Molotov: 5 AP: " + said(a));
        assertEquals(1, s.quick.get("firegren"));
        assertEquals(1, s.quick.get("grenade"), "the frag grenade stays");
        assertTrue(t.hp < 100_000, "the flames reach him: " + said(a));
        assertTrue(100_000 - t.hp <= Combat.FIRE_BOTTLE_MAX * 4, "8-20 Fire (a crit at most x4)");
        assertTrue(((LivingEntity) re).isVisualFire(), "he burns");
        plugin.battle.stop(a);
        assertEquals(1, carried(a, Battle.FIRE_BOTTLE), "the thrown one is gone from his gear");
        assertEquals(1, carried(a, "Frag grenade"), "the frag grenade is not");
    }
}
