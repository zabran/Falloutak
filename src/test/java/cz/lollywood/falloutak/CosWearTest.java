package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.*;

/** What a purchase gives to wear ({@link CosWear}, TODO 52), on MADE-UP options; and an own weapon that stays itself after a fight. */
class CosWearTest extends MockGame {
    private PlayerMock p;
    private Character c;

    private static String row(String id, String rest) { return "{\"id\":\"" + id + "\",\"name\":\"" + id + "\",\"kind\":\"opt\",\"price\":4" + rest + "}"; }

    @BeforeEach
    void options() {
        Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside");
        String rows = String.join(",",
                row("w-band", ",\"items\":[\"Test band\"],\"wear\":{\"things\":[{\"name\":\"Test band\",\"as\":\"circlet\",\"look\":\"GOLDEN_HELMET\",\"mods\":{\"charisma\":3}}]}"),
                row("w-cape", ",\"weapon\":{\"base\":\"Compound crossbow\",\"name\":\"Test bow\"},\"wear\":{\"things\":[{\"name\":\"Test cape\",\"as\":\"piece\",\"base\":\"Combat Leather Jacket\",\"slot\":\"Chest\",\"other\":{\"sneak_dark\":20}}],\"all\":{\"other\":{\"near_to_hit\":-10}}}"),
                row("w-set", ",\"weapon\":{\"base\":\"Collector's sword\",\"name\":\"Test blade\",\"bleed\":5},\"wear\":{\"things\":[{\"name\":\"Test shield\",\"as\":\"shield\",\"base\":\"Ballistic shield\"},"
                        + "{\"name\":\"Test ring\",\"as\":\"ring\",\"look\":\"GOLD_NUGGET\",\"mods\":{\"luck\":1},\"other\":{\"unbent\":1,\"stare\":1},\"others\":{\"mods\":{\"luck\":-2}}}],\"all\":{\"other\":{\"stare_free\":1}}}"));
        Cos.OPTIONS.clear();
        Cos.OPTIONS.putAll(Cos.read(new ByteArrayInputStream(("{\"rows\":[" + rows + "]}").getBytes(StandardCharsets.UTF_8))));
        p = player();
        c = plugin.character(p);
        c.created = true;
    }

    @AfterEach
    void none() {
        Cos.OPTIONS.clear(); Cos.WEAPON_OF.clear(); CosWear.clear();
        Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear();
    }

    private ItemStack mine(Predicate<ItemStack> f) { return Arrays.stream(p.getInventory().getContents()).filter(x -> x != null && f.test(x)).findFirst().orElse(null); }

    private ItemStack thing(String name) { return mine(x -> CosWear.thing(x) != null && CosWear.thing(x).name().equals(name)); }

    private List<String> second() { c.setArmour(Items.readArmour(p), false, false); return CosWear.second(p, c, plugin.battle.state(p)); }

    private Battle.State fight() {
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("raiders:pond"), "fight", 2), true));
        Travel.sceneTerrain = "road";
        String r = Travel.battleMap(plugin, p, Arena.Mode.AMBUSH);
        assertTrue(r.startsWith("AMBUSH"), r);
        Battle.State s = plugin.battle.state(p);
        s.enemyTurn = false;
        return s;
    }

    /** One of the others set down this many blocks from him, looking at him. */
    private Map.Entry<org.bukkit.entity.LivingEntity, Battle.Target> foe(Battle.State s, double blocks, int k) {
        UUID u = s.fight.dummies.get(k);
        var le = (org.bukkit.entity.LivingEntity) plugin.getServer().getEntity(u);
        Location at = p.getLocation().clone().add(blocks, 0, 0);
        at.setDirection(p.getLocation().toVector().subtract(at.toVector()));
        for (int x = 0; x <= (int) blocks + 1; x++) for (int y = 0; y <= 3; y++) for (int z = -1; z <= 1; z++)   // the arena's cover is drawn anew each time: none between them
            p.getWorld().getBlockAt(p.getLocation().getBlockX() + x, p.getLocation().getBlockY() + y, p.getLocation().getBlockZ() + z).setType(org.bukkit.Material.AIR);
        le.teleport(at);
        Battle.Target t = s.fight.targets.get(u);
        t.blind = t.out = false;
        return Map.entry(le, t);
    }

    @Test
    void aCircletGivesItsNumbersOnlyWhileItIsOnHisHead() {
        int was = c.attrs(false)[Rules.C], forGood = c.attrs(true)[Rules.C];
        String r = Cos.grant(c, "w-band", "");
        assertTrue(r.contains("Test band to wear, into the pack") && !r.contains("the GM hands over"), r);
        assertEquals("handed over: Test band", Cos.deliver(p, c));
        assertEquals("", Cos.deliver(p, c), "once");
        assertTrue(second().isEmpty());
        assertEquals(was, c.attrs(false)[Rules.C], "in the pack it does nothing");
        ItemStack it = thing("Test band");
        p.getInventory().remove(it);
        p.getInventory().setHelmet(it);
        assertEquals(List.of("On: Test band (+3 " + Rules.SPECIAL[Rules.C] + ")."), second());
        assertEquals(was + 3, c.attrs(false)[Rules.C]);
        assertEquals(forGood, c.attrs(true)[Rules.C], "not a permanent one: a perk's gate does not read it");
        assertTrue(second().isEmpty(), "said once");
        p.getInventory().setHelmet(null);
        assertEquals(List.of("Off: Test band."), second());
        assertEquals(was, c.attrs(false)[Rules.C]);
    }

    @Test
    void aPieceIsItsRowAndWhoeverWearsItHasItsGift() {
        Cos.grant(c, "w-cape", "");
        assertEquals("handed over: Test bow, Test cape", Cos.deliver(p, c));
        ItemStack it = thing("Test cape");
        assertEquals("Combat Leather Jacket", Items.worn(it).set());
        p.getInventory().remove(it);
        p.getInventory().setChestplate(it);
        second();
        assertEquals(20, c.other("sneak_dark"), 1e-9);
        assertTrue(c.armour.containsKey("Chest"), "armour as its row");
        c.cos.clear();   // another man in the same cape: nothing binds it
        second();
        assertEquals(20, c.other("sneak_dark"), 1e-9);
    }

    @Test
    void aRingBoundToHimHurtsAnotherAndTheAnomaliesOfTimeAndGravityPassHimBy() {
        int was = c.attrs(false)[Rules.L];
        Cos.grant(c, "w-set", "");
        Cos.deliver(p, c);
        second();
        assertEquals(Math.min(was + 1, c.attrs(false)[Rules.L]), c.attrs(false)[Rules.L]);
        assertEquals(1, c.other("unbent"), 1e-9, "on his finger while it is on him");
        for (String a : List.of("throw", "pull", "lift", "time")) assertTrue(CosWear.unbent(c, a), a);
        for (String a : List.of("lightning", "heat", "cold", "magnet", "echo")) assertFalse(CosWear.unbent(c, a), a);
        Zones.Zone z = plugin.zones.list.stream().findFirst().orElse(null);
        assertNull(z, "a clean world");
        z = new Zones.Zone();
        z.id = "t"; z.world = p.getWorld().getName(); z.ball = true; z.x1 = p.getLocation().getX(); z.y1 = p.getLocation().getY() + 0.5; z.z1 = p.getLocation().getZ(); z.r = 4;
        z.anomaly = "throw"; z.artifact = "Feather stone";
        plugin.zones.list.add(z);
        int hp = c.hp;
        plugin.anomalies.apply(p, c);
        assertEquals(hp, c.hp, "the throw does not take him");
        assertEquals("", c.anomaly);
        assertEquals("", z.artifact, "but its heart he may empty");
        c.cos.clear();   // on another's finger
        assertTrue(second().stream().anyMatch(x -> x.contains("bound to another")));
        assertEquals(was - 2, c.attrs(false)[Rules.L]);
        assertEquals(0, c.other("unbent"), 1e-9);
        z.anomaly = "magnet";
        plugin.anomalies.apply(p, c);
        assertEquals("magnet", c.anomaly);
        plugin.zones.list.clear();
    }

    @Test
    void theWholeSetInAFightAndTheStare() {
        Cos.grant(c, "w-set", "");
        Cos.deliver(p, c);
        second();
        Battle.State s = fight();
        second();
        assertEquals("w-set", s.shieldCos, "his shield in the off hand");
        assertTrue(s.cos.containsValue("w-set"));
        assertTrue(CosWear.whole(s, c, "w-set"));
        var a = foe(s, 4, 0);
        var b = foe(s, 5, 1);
        s.ap = s.apAtAnchor = 10;
        int skill = a.getValue().skill;
        String r = CosWear.stare(p, plugin.battle, a.getKey().getUniqueId());
        assertFalse(r.startsWith("!"), r);
        assertEquals(skill - 10, a.getValue().skill);
        assertEquals(8, s.ap);
        assertTrue(CosWear.stare(p, plugin.battle, a.getKey().getUniqueId()).startsWith("! he does not meet"), "one man once");
        assertFalse(CosWear.stare(p, plugin.battle, b.getKey().getUniqueId()).startsWith("!"), "the whole set: as often as he likes");
        b.getValue().stared = false;
        s.shieldCos = null;   // the shield gone
        assertFalse(CosWear.whole(s, c, "w-set"));
        assertTrue(CosWear.stare(p, plugin.battle, b.getKey().getUniqueId()).startsWith("! once a fight"));
        s.stared = false;
        a.getValue().stared = false;
        a.getValue().machine = true;
        assertTrue(CosWear.stare(p, plugin.battle, a.getKey().getUniqueId()).startsWith("! he does not"), "no eyes of flesh");
        plugin.battle.stop(p);
    }

    @Test
    void theFoesCloseToHimMissMoreWithBothOn() {
        Cos.grant(c, "w-cape", "");
        Cos.deliver(p, c);
        ItemStack it = thing("Test cape");
        p.getInventory().remove(it);
        p.getInventory().setChestplate(it);
        Battle.State s = fight();
        second();
        Combat.Shot near = new Combat.Shot(), far = new Combat.Shot();
        CosWear.near(near, s, c, 2);
        CosWear.near(far, s, c, 3);
        assertEquals(-10, near.extra.values().stream().mapToInt(Integer::intValue).sum());
        assertTrue(far.extra.isEmpty());
        s.cos.clear();   // the bow laid down
        Combat.Shot none = new Combat.Shot();
        CosWear.near(none, s, c, 1);
        assertTrue(none.extra.isEmpty());
        plugin.battle.stop(p);
    }

    @Test
    void anOwnWeaponAndItsShieldStayThemselvesAfterAFight() {   // until 0.326.0 a plain new one took its place
        Cos.grant(c, "w-set", "");
        Cos.deliver(p, c);
        Production.Design nine = Production.design("Pistols", "9mm pistol");
        p.getInventory().addItem(Items.made(nine, 1, 90, 1.2));
        Battle.State s = fight();
        for (var e : s.health.entrySet()) e.setValue(Battle.GEAR.get(e.getKey()).maxHealth * 0.6);
        s.shieldHealth *= 0.7;
        plugin.battle.stop(p);
        ItemStack blade = mine(x -> "w-set".equals(Items.cosOf(x)) && Items.made(Items.id(x)) != null && Items.made(Items.id(x)).name.equals("Collector's sword"));
        assertNotNull(blade, "still his own");
        assertEquals(60, Items.madeCondition(blade), 1.0);
        ItemStack sh = thing("Test shield");
        assertNotNull(sh);
        assertEquals(70, Items.madeCondition(sh), 1.0);
        ItemStack gun = mine(x -> Items.made(Items.id(x)) == nine);
        assertEquals(1.2, Items.quality(gun), 1e-9, "its better parts too");
        assertEquals(60, Items.madeCondition(gun), 1.0);
        assertEquals(1, Arrays.stream(p.getInventory().getContents()).filter(x -> x != null && Items.made(Items.id(x)) == nine).count());
    }

    @Test
    void aRevokeTakesTheThingsAndForgetsOnlyItsOwnMarks() {
        Cos.grant(c, "w-set", ""); Cos.grant(c, "w-band", "");
        Cos.deliver(p, c);
        c.cos.add("w-other"); c.cosGiven.add("w-other:gift"); c.cosGiven.add("w-other:gene:Racing metabolism");
        assertFalse(Cos.revoke(c, "w-set").startsWith("!"));
        Cos.takeBack(p, c);
        assertNull(thing("Test ring")); assertNull(thing("Test shield"));
        assertNotNull(thing("Test band"));
        assertTrue(c.cosGiven.containsAll(List.of("w-other:gift", "w-other:gene:Racing metabolism", "w-band:wear:Test band")), c.cosGiven.toString());
        assertTrue(c.cosGiven.stream().noneMatch(x -> x.startsWith("w-set")));
    }

    @Test
    void theStoreNeverTakesAPurchaseApart() {
        Cos.grant(c, "w-set", "");
        Cos.deliver(p, c);
        var chest = plugin.getServer().createInventory(null, 27);
        ItemStack blade = mine(x -> "w-set".equals(Items.cosOf(x)));
        chest.addItem(blade);
        assertEquals(0, Storage.sortMess(chest, plugin.base));
        assertNotNull(chest.getItem(0));
    }
}
