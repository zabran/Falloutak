package cz.lollywood.falloutak;

import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** TODO 77, a raven roost's hoard of shiny things (`09d` §1). */
class RoostTest extends MockGame {

    @BeforeEach
    void map() {
        Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside");
        Travel.nestsGone.clear();
    }

    @AfterEach
    void noMap() { Arena.use = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); Travel.nestsGone.clear(); }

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
}
