package cz.lollywood.falloutak;

import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** TODO 77, two of the ravens' parts (`09d` §1): a roost's hoard of shiny things, the Pirates' clever messengers (229th). */
class RoostTest extends MockGame {

    @BeforeEach
    void map() {
        Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside");
        Travel.map.places.add(new WorldMap.Place(Roost.LAB, 10, 10, "town", "", 40));
        Travel.nestsGone.clear();
    }

    @AfterEach
    void noMap() { Arena.use = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); Travel.nestsGone.clear(); Roost.overI = Roost.overJ = Double.NaN; }

    private int count(PlayerMock p, String id) {
        int n = 0;
        for (ItemStack it : p.getInventory().getContents()) if (id.equals(Items.id(it))) n += it.getAmount();
        return n;
    }

    @Test
    void theNestsTakenDownGiveTheirBrass() {
        PlayerMock p = player();
        String r = Travel.takeDownNests(plugin, p);
        assertTrue(r.contains("all that shines") && r.contains("9x19 rounds"), r);
        int n = count(p, Barter.NINE.get(0));
        assertTrue(n >= Roost.BRASS_MIN && n <= Roost.BRASS_MAX, n + " rounds");
        assertTrue(Travel.takeDownNests(plugin, p).startsWith("!"), "once: the nests are down");
        int cells = 0, all = 2000;
        Random rnd = new Random(5);
        for (int i = 0; i < all; i++) if (Roost.hoard(p, rnd).contains("fusion microcell")) cells++;
        assertEquals(all / (double) Roost.CELL_OF, cells, 45, "a cell once in ten");
        assertTrue(count(p, Roost.CELL) > 0, "a real item: " + Roost.CELL);
    }

    @Test
    void aMessengerPassesByDayNearTheirLaboratoryOnly() {
        WorldMap m = Travel.map;
        int seen = 0, all = 6000;
        Random rnd = new Random(5);
        for (int i = 0; i < all; i++) if (!Roost.pass(m, 10, rnd).isEmpty()) seen++;
        assertEquals(all / (double) Roost.MESSENGER_OF, seen, 90);
        for (int i = 0; i < 200; i++) assertEquals("", Roost.pass(m, 22, rnd), "never at night");
        for (int i = 0; i < 200; i++) assertEquals("", Roost.pass(m, 24 * 3 + 3, rnd), "nor before dawn on the fourth day");
        m.places.removeIf(x -> x.name().equals(Roost.LAB));
        for (int i = 0; i < 200; i++) assertEquals("", Roost.pass(m, 10, rnd), "no laboratory, no messenger");
        assertFalse(Roost.over());
    }

    @Test
    void shotDownItsNoteTellsOfAnEscapedCreature() {
        PlayerMock p = player();
        assertTrue(Roost.shoot(plugin, p).startsWith("!"), "none flies");
        Roost.overI = Travel.pi; Roost.overJ = Travel.pj;
        p.getInventory().setItemInMainHand(null);
        assertTrue(Roost.shoot(plugin, p).startsWith("! a gun or a bow"), "with bare hands");
        assertTrue(Roost.over(), "and it still flies");
        p.getInventory().setItemInMainHand(Items.made(Production.design("Rifles", "Hunting rifle"), 1, 100));
        Character c = plugin.character(p);
        int k = Rules.skillIndex("Guns");
        c.points[k] -= (int) Math.round(c.skill("Guns")) - 40;
        String r = Roost.shoot(plugin, p);
        assertTrue(r.contains("you miss"), r);
        assertFalse(Roost.over(), "one shot");
        Roost.overI = Travel.pi; Roost.overJ = Travel.pj;
        c.points[k] += 60;
        r = Roost.shoot(plugin, p);
        assertTrue(r.contains("it drops") && r.contains("All cages counted"), "no escapee near: " + r);
        int i = (int) Travel.pi, j = (int) Travel.pj;
        Travel.map.lairs.add(new WorldMap.Src("creature:dogs", "dogs", "", "creature", i + 2, j, 0, 4, 1, 0, false, true));
        assertTrue(Roost.note(Travel.map).contains("All cages counted"), "feral dogs are nobody's experiment");
        Travel.map.lairs.add(new WorldMap.Src("creature:hounds", "hounds", "", "creature", i, j + 10, 0, 5, 1, 0, false, true));
        String n = Roost.note(Travel.map);
        assertTrue(n.contains("More of ours are out") && n.contains(" km east of here"), n);
    }
}
