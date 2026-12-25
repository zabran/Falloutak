package cz.lollywood.falloutak;

import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** A master's own touch on what he assembles ({@link Makes}), his production lines ({@link Lines}); TODO 52, RULED 12-12. */
class MakesTest extends MockGame {
    private PlayerMock p;
    private Character c;

    @BeforeEach
    void him() { p = player(); c = plugin.character(p); c.created = true; c.name = "Maker"; c.cos.clear(); }

    @AfterEach
    void none() { plugin.production.buildings.clear(); }

    private void gift(String key) { c.effects.add(new Character.Effect("CoS: a test", "cos", "cos:" + key, true, new int[7], new LinkedHashMap<>(Map.of(key, 1.0)), 0, null, 100)); }

    private static Production.Design d(String name) { return Production.DESIGNS.values().stream().filter(x -> x.name.equals(name)).findFirst().orElseThrow(); }

    /** A day on which this design gets this option from him. */
    private long dayOf(Production.Design d, String o) { for (long k = 0; k < 400; k++) if (o.equals(Makes.today(c, d, k))) return k; throw new AssertionError(o + " never comes for " + d.name); }

    @Test
    void anotherManAssemblesAPlainThingAndRawMattersGetNone() {
        assertNull(Makes.today(c, d("9mm pistol"), 1));
        gift(Makes.KEY);
        assertTrue(Makes.options(d("9mm pistol")).containsAll(List.of(Makes.TRUE, Makes.KEEN, Makes.TOUGH, Makes.ACCESSORY)));
        assertEquals(List.of(Makes.TOUGH), Makes.options(d("Riot shield")));
        assertEquals(List.of(), Makes.options(d("Telescopic sight")), "an accessory is no item type of the list");
        for (Production.Design x : Production.DESIGNS.values()) if (x.armour()) { assertEquals(4, Makes.options(x).size()); break; }
    }

    @Test
    void theOptionHoldsForTheDaySoThatNobodyDrawsItAgain() {
        gift(Makes.KEY);
        Production.Design g = d("9mm pistol");
        Set<String> seen = new LinkedHashSet<>();
        for (long day = 0; day < 60; day++) {
            String o = Makes.today(c, g, day);
            for (int i = 0; i < 3; i++) assertEquals(o, Makes.today(c, g, day));
            seen.add(o);
        }
        assertEquals(4, seen.size(), "every option comes in time: " + seen);
    }

    @Test
    void aWeaponsOptionsWork() {
        gift(Makes.KEY);
        Production.Design g = d("9mm pistol");
        StringBuilder said = new StringBuilder();
        ItemStack t = Makes.made(c, g, 1, 100, 1, dayOf(g, Makes.TRUE), said);
        assertEquals(5, Accessories.toHit(Accessories.fitted(t)));
        assertTrue(said.toString().contains("+5 to hit"));
        Battle.State s = new Battle.State();
        Battle.Weapon w = Battle.GEAR.get("9mm pistol");
        s.acc.put(w.tag, Accessories.fitted(Makes.made(c, g, 1, 100, 1, dayOf(g, Makes.KEEN), new StringBuilder())));
        assertEquals(1.1, Battle.quality(s, w), 1e-9);
        s.quality.put(w.tag, 1.2);
        assertEquals(1.32, Battle.quality(s, w), 1e-9, "and its better parts");
        Map<String, String> tough = Accessories.fitted(Makes.made(c, g, 1, 100, 1, dayOf(g, Makes.TOUGH), new StringBuilder()));
        assertEquals(92, Makes.worn(tough, 100, 90), 1e-9, "a fifth less wear: its health +25 %");
        assertEquals(95, Makes.worn(tough, 90, 95), 1e-9, "a repair is a repair");
        assertEquals(90, Makes.worn(Map.of(), 100, 90), 1e-9);
        ItemStack a = Makes.made(c, g, 1, 100, 1, dayOf(g, Makes.ACCESSORY), new StringBuilder());
        Map<String, String> on = Accessories.fitted(a);
        assertEquals(2, on.size(), on.toString());
        String slot = on.keySet().stream().filter(k -> !k.equals(Makes.SLOT)).findFirst().orElseThrow();
        assertEquals(g.tier, d(on.get(slot)).tier, "of its tier");
        p.getInventory().setItemInMainHand(a);
        assertTrue(Accessories.command(p, c, new String[] {"fit", "off", slot}).startsWith("! it was made into it"));
        assertTrue(Accessories.command(p, c, new String[] {"fit", "off", Makes.SLOT}).startsWith("! that is how"));
    }

    @Test
    void anArmourPiecesOptionsWork() {
        gift(Makes.KEY);
        Production.Design g = Production.piece("Combat Armor", "Chest");
        Character.Worn plain = new Character.Worn("Combat Armor", "Chest", 100, Character.STANDARD);
        Data.Armour a = Data.ARMOUR.get("Combat Armor");
        Character.Worn pl = Makes.piece(c, g, plain, dayOf(g, Makes.PLATED), new StringBuilder());
        assertEquals(Character.pieceDt(a, plain, "Normal") + 1, Character.pieceDt(a, pl, "Normal"));
        assertEquals(Character.pieceDr(a, plain, "Isolation") + 10, Character.pieceDr(a, Makes.piece(c, g, plain, dayOf(g, Makes.LINED), new StringBuilder()), "Isolation"), 1e-9);
        assertEquals(0.75, Upgrades.weight(Makes.piece(c, g, plain, dayOf(g, Makes.LIGHT), new StringBuilder())), 1e-9);
        ItemStack it = Items.piece(Makes.piece(c, g, plain, dayOf(g, Makes.TOUGH), new StringBuilder()));
        assertTrue(Makes.is(Upgrades.decode(Items.worn(it).upgrades()), Makes.TOUGH), "kept on the item");
        p.getInventory().setChestplate(it);
        c.setArmour(Items.readArmour(p), false, false);
        c.armour.put("Chest", c.armour.get("Chest").at(80));
        Items.writeArmour(p, c);
        assertEquals(84, Items.worn(p.getInventory().getChestplate()).condition(), 1e-6);
        assertEquals(84, c.armour.get("Chest").condition(), 1e-6);
    }

    @Test
    void roundsComeBetterOrMoreAndNeverPumpTheStore() {
        gift(Makes.KEY);
        Production.Design b = d("9x19 ball");
        ItemStack more = Makes.made(c, b, 50, 100, 1, dayOf(b, Makes.MORE), new StringBuilder());
        assertEquals(60, more.getAmount());
        ItemStack load = Makes.made(c, b, 50, 100, 1, dayOf(b, Makes.LOAD), new StringBuilder());
        assertTrue(List.of("9x19 JHP", "9x19 AP").contains(Items.made(Items.id(load)).name));
        var chest = plugin.getServer().createInventory(null, 27);
        chest.addItem(more, load);
        assertEquals(0, Storage.sortMess(chest, plugin.base), "they stay rounds");
        Production.Design g = d("9mm pistol");
        ItemStack gun = Makes.made(c, g, 1, 100, 1, dayOf(g, Makes.ACCESSORY), new StringBuilder());
        Map<String, Integer> plain = new LinkedHashMap<>(), his = new LinkedHashMap<>();
        for (Map.Entry<ItemStack, Map<String, Integer>> e : List.of(Map.entry(Items.made(g, 1, 100), plain), Map.entry(gun, his))) {
            Base base = new Base(null);
            var one = plugin.getServer().createInventory(null, 27);
            one.addItem(e.getKey());
            assertEquals(1, Storage.sortMess(one, base));
            base.pools.forEach((k, v) -> e.getValue().put(k, base.count(v.type, v.tier, v.rarity)));
        }
        assertEquals(plain, his, "the accessory made into it gives nothing back");
    }

    @Test
    void inTheStoreItIsATenthMoreButNotOfRawMatter() {
        gift(Makes.KEY);
        List<Production.Worker> him = List.of(new Production.Worker("pc:x", "Maker", c)), other = List.of(new Production.Worker("npc", "N", Character.sample("n")));
        assertEquals(1.1, Makes.store(him, "Medicine"), 1e-9);
        assertEquals(1, Makes.store(him, "Metal"), 1e-9);
        assertEquals(1, Makes.store(him, "Water"), 1e-9);
        assertEquals(1, Makes.store(other, "Medicine"), 1e-9);
    }

    @Test
    void aProductionLineLetsACrewWorkAtItsMastersSkill() {
        Production pr = plugin.production;
        Production.Recipe r = Production.RECIPES.values().stream().filter(x -> x.repairs.isEmpty() && !Research.isJob(x) && x.builds == null && !x.harvest && !x.makes.isEmpty() && x.min >= 40 && x.skill.equals("Engineering")).findFirst().orElseThrow();
        Production.Building b = new Production.Building();
        b.id = "w"; b.name = "The workshop"; b.kind = r.building; b.tier = Math.max(1, r.tier);
        b.job = new Production.Job();
        b.job.recipe = r.id;
        pr.buildings.add(b);
        assertTrue(Lines.set(pr, b, c, "pc:me").startsWith("! you know no such thing"));
        gift(Lines.KEY);
        c.points[Rules.skillIndex("Engineering")] += 120;
        double his = c.skill("Engineering");
        assertEquals((int) Math.floor(his / 50), Lines.most(c));
        assertFalse(Lines.set(pr, b, c, "pc:me").startsWith("!"));
        assertEquals(10, Lines.at(b, r, 10), 1e-9, "not set up yet");
        Production.Workforce wf = () -> List.of();
        List<String> out = new ArrayList<>();
        Lines.pass(b, null, 100, wf, out);
        assertEquals(Lines.HOURS, b.lineLeft, 1e-9, "without him nothing moves");
        Production.Worker me = new Production.Worker("pc:me", "Maker", c);
        for (int h = 0; h < 48; h++) Lines.pass(b, me, 1, wf, out);
        assertEquals(1, out.size(), out.toString());
        assertEquals(his, Lines.at(b, r, 10), 1e-9);
        assertEquals(his + 50, Lines.at(b, r, his + 50), 1e-9, "a better one works at his own");
        Production.Recipe another = Production.RECIPES.values().stream().filter(x -> !x.id.equals(r.id)).findFirst().orElseThrow();
        assertEquals(10, Lines.at(b, another, 10), 1e-9, "its recipe only");
        Character low = Character.sample("low");
        java.util.Arrays.fill(low.points, 0);
        Production.Worker w = new Production.Worker("npc:1", "Low", low);
        Production.Workforce hands = () -> List.of(w);
        if (low.skill(r.skill) < r.min) {
            assertTrue(pr.candidates(r, hands).isEmpty());
            assertEquals(1, pr.candidates(b, r, hands, List.of()).size(), "the line carries him");
        }
        assertTrue(Lines.refused(pr, b, c, "pc:me").contains("it has one"));
        Lines.down(b);
        assertEquals("", b.line);
    }

    @Test
    void aGrenadeOfHisIsStrongerWiderOrSure() {
        gift(Makes.KEY);
        assertEquals(List.of(Makes.STRONG, Makes.WIDE, Makes.SURE), Makes.options(d("Frag grenade")));
        assertEquals(List.of(Makes.WIDE, Makes.SURE), Makes.options(d(Battle.SMOKE_POT)), "a smoke pot has no blast");
        for (String n : Makes.THROWN.keySet()) assertEquals("Grenades", d(n).category, n);
        Production.Design g = d("Frag grenade");
        StringBuilder said = new StringBuilder();
        org.bukkit.inventory.ItemStack his = Makes.made(c, g, 2, 100, 1, dayOf(g, Makes.WIDE), said), plain = Items.made(g, 3, 100);
        assertTrue(said.toString().contains("a block further"), said.toString());
        assertEquals(Makes.WIDE, Makes.of(his));
        assertNull(Makes.of(plain));
        Map<String, java.util.Deque<String>> m = new java.util.HashMap<>();
        Makes.count(m, g.name, plain);
        Makes.count(m, g.name, his);
        assertEquals(Makes.WIDE, Makes.thrown(m, "frag"));
        assertEquals(Makes.WIDE, Makes.thrown(m, "frag"));
        assertNull(Makes.thrown(m, "frag"), "then the common ones");
        assertNull(Makes.thrown(m, "gas"));
    }

    @Test
    void hisGrenadesFlyFirstAndAreGoneFirst() {
        gift(Makes.KEY);
        Production.Design g = d("Frag grenade");
        p.getInventory().clear();
        p.getInventory().setItem(10, Items.made(g, 3, 100));
        p.getInventory().setItem(11, Makes.made(c, g, 2, 100, 1, dayOf(g, Makes.SURE), new StringBuilder()));
        assertEquals(1, Battle.removeIds(p, id -> Items.made(id) == g, 1));
        assertEquals(3, p.getInventory().getItem(10).getAmount(), "else a master's grenade would be thrown again and again");
        assertEquals(1, p.getInventory().getItem(11).getAmount());
    }

    @Test
    void thrownInAFightItReachesFurtherAndNeverFails() {
        gift(Makes.KEY);
        plugin.battle.start(p, c);
        Battle.State s = plugin.battle.state(p);
        java.util.UUID u = s.dummies.iterator().next();
        org.bukkit.entity.Entity re = server.getEntity(u);
        org.bukkit.Location l = p.getLocation().clone().add(0, 120, 0);
        l.setYaw(0);
        l.setPitch(0);
        p.teleport(l);
        re.teleport(l.clone().add(0, 0, 3));
        Battle.Target t = s.targets.get(u);
        t.hp = 100_000;
        int slot = -1;
        for (int i = Battle.BELT_FIRST; i <= Battle.BELT_LAST; i++) if ("grenade".equals(plugin.battle.id(p.getInventory().getItem(i)))) slot = i;
        assertTrue(slot >= 0);
        s.masters.computeIfAbsent("frag", x -> new java.util.ArrayDeque<>()).add(Makes.SURE);
        s.ap = s.apAtAnchor = 20;
        s.lastLeft = s.lastRight = 0;
        plugin.battle.d100 = () -> 100;   // the worst throw there is
        p.getInventory().setHeldItemSlot(slot);
        server.getPluginManager().callEvent(new org.bukkit.event.player.PlayerInteractEvent(p, org.bukkit.event.block.Action.RIGHT_CLICK_AIR, p.getInventory().getItemInMainHand(), null, org.bukkit.block.BlockFace.SELF, org.bukkit.inventory.EquipmentSlot.HAND));
        StringBuilder log = new StringBuilder();
        for (String m; (m = p.nextMessage()) != null; ) log.append(m).append('\n');
        assertTrue(log.toString().contains("it never fails"), log.toString());
        assertFalse(log.toString().contains("CRITICAL FAILURE"), log.toString());
        assertTrue(log.toString().contains("MISS: it lands"), log.toString());
        assertTrue(s.masters.get("frag").isEmpty());
        plugin.battle.stop(p);
    }
}
