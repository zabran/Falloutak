package cz.lollywood.falloutak;

import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.Random;

/**
 * TODO 77, a raven roost's hoard of shiny things (`09d` §1, round 7: *"I am in"*; the numbers [mine, EXAMPLE]): whoever takes the nests
 * down ({@link Travel#takeDownNests}) finds what they carried in: brass, {@value #BRASS_MIN}-{@value #BRASS_MAX} 9x19 rounds (the
 * currency), and once in {@value #CELL_OF} a fusion microcell.
 */
final class Roost {

    static final int BRASS_MIN = 3, BRASS_MAX = 12, CELL_OF = 10;
    static final String CELL = Items.storeId("Power", 4, 1, "Fusion microcell");

    private Roost() {}

    static String hoard(Player p, Random rnd) {
        int n = BRASS_MIN + rnd.nextInt(BRASS_MAX - BRASS_MIN + 1);
        give(p, Items.make(Barter.NINE.get(0), n));
        boolean cell = rnd.nextInt(CELL_OF) == 0;
        if (cell) give(p, Items.make(CELL, 1));
        return "Among the sticks, all that shines: " + n + " 9x19 rounds" + (cell ? " and a fusion microcell" : "") + ".";
    }

    private static void give(Player p, ItemStack it) {
        for (ItemStack rest : p.getInventory().addItem(it).values()) p.getWorld().dropItem(p.getLocation(), rest);
    }
}
