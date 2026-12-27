package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * TODO 77, two of the ravens' parts (`09d` §1; the numbers [mine, EXAMPLE]):
 * <ul>
 *   <li><b>A roost's hoard</b> of shiny things: whoever takes the nests down ({@link Travel#takeDownNests}) finds what they carried in:
 *   brass, {@value #BRASS_MIN}-{@value #BRASS_MAX} 9x19 rounds (the currency), and once in {@value #CELL_OF} a fusion microcell.</li>
 *   <li><b>The Pirates' messengers</b> (the 229th: they *"make sense if they are clever and can complete orders"*, drones would do it but for
 *   the case that the Pirates *"want them to be less suspicious"*): ravens their laboratory has made clever, as its wolves and raccoons.
 *   The Pirates have a radio, but anybody hears it, and a drone is shot at sight; nobody looks twice at a raven. So they carry what nobody
 *   is to know: which of the laboratory's creatures got out. By day, on a march nobody was met on, one passes within
 *   {@value #MESSENGER_KM} km of it once in {@value #MESSENGER_OF}. Shot down (his skill with the gun or bow in his hands against
 *   {@value #MESSENGER_NEED}, a check, no roll; one shot, then it is gone), its note is his.</li>
 * </ul>
 */
final class Roost {

    static final int BRASS_MIN = 3, BRASS_MAX = 12, CELL_OF = 10;
    static final double MESSENGER_KM = 40, NOTE_KM = 80;
    static final int MESSENGER_OF = 12, MESSENGER_NEED = 60;
    static final String LAB = "Pelhřimov", CELL = Items.storeId("Power", 4, 1, "Fusion microcell");

    /** A messenger in the air over the party, where it was seen. */
    static double overI = Double.NaN, overJ = Double.NaN;

    private Roost() {}

    // ------------------------------------------------------------------ the hoard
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

    // ------------------------------------------------------------------ the messenger
    static boolean over() { return !Double.isNaN(overI) && overI == Travel.pi && overJ == Travel.pj; }

    /** After a march by day nobody was met on: does one pass over them; what they see, or "". */
    static String pass(WorldMap m, double hour, Random rnd) {
        overI = overJ = Double.NaN;
        double h = ((hour % 24) + 24) % 24;
        WorldMap.Place lab = m == null ? null : m.place(LAB);
        if (lab == null || h < 6 || h >= 18 || m.km(Travel.pi, Travel.pj, lab.i() + 0.5, lab.j() + 0.5) > MESSENGER_KM || rnd.nextInt(MESSENGER_OF) != 0) return "";
        overI = Travel.pi;
        overJ = Travel.pj;
        return "A lone raven flies over you, straight as a ruler. It sees you, goes round out of a pistol's reach and takes its line again. There is something on its leg.";
    }

    /** The world map's button while it is over them. */
    static void button(FalloutakPlugin pl, Player p, List<Ui.Btn> b) {
        if (!over()) return;
        b.add(Menus.btn("Shoot the raven with the note", "a gun or a bow in your hands, its skill " + MESSENGER_NEED + " (sure at it): one shot, then it is gone",
                x -> { x.sendMessage(Component.text(shoot(pl, x), NamedTextColor.GOLD)); Travel.menu(pl, x); }));
    }

    static String shoot(FalloutakPlugin pl, Player p) {
        if (!over()) return "! no messenger flies here";
        Production.Design d = Items.made(Items.id(p.getInventory().getItemInMainHand()));
        Battle.Weapon w = d == null ? null : Battle.GEAR.get(d.name);
        if (w == null || w.melee() || w.thrown) return "! a gun or a bow in your hands first";
        int skill = (int) Math.round(Battle.weaponSkill(pl.character(p), w.skill));
        overI = overJ = Double.NaN;
        if (skill < MESSENGER_NEED) return w.skill + " " + skill + " < " + MESSENGER_NEED + ": you miss, and the raven is gone over the trees.";
        return w.skill + " " + skill + " ≥ " + MESSENGER_NEED + ": it drops. On its leg a note in a film canister. " + note(Travel.map);
    }

    /** What the Pirates write to each other: which of their creatures has got out, and where it dens (the nearest within {@value #NOTE_KM} km). */
    static String note(WorldMap m) {
        WorldMap.Src best = null;
        double bd = NOTE_KM;
        for (WorldMap.Src l : m.lairs) {
            if (!"creature".equals(l.type) || l.gone || l.cleared || l.animals <= 0) continue;
            Arena.Foe f = Arena.foe(l.key);
            if (f == null || !Arena.MARKS.getOrDefault(f.key(), new Arena.Mutated(false, false)).genes()) continue;
            double d = m.km(Travel.pi, Travel.pj, l.i + 0.5, l.j + 0.5);
            if (d < bd) { bd = d; best = l; }
        }
        if (best == null) return "\"All cages counted, none missing.\"";
        WorldMap.Kind k = m.kinds.get(best.key);
        double di = best.i + 0.5 - Travel.pi, dj = best.j + 0.5 - Travel.pj;   // south and east
        return String.format(Locale.ROOT, "\"More of ours are out: %s, about %.0f km %s of here. Nobody is to say whose they are, and not a word of it on the radio.\"",
                k != null ? k.name() : best.kind, bd, Talks.compass(-di * m.ey, dj * m.ex));
    }
}
