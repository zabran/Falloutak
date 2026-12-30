package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * CLIMBING (TODO 117, the 27th: *"climbing - this is a gap"*; its form agreed 12-30: *"I mostly agree here. Just check if the clibing speed is right compared to our walking/crunched and other speed in AP"*):
 * <ul>
 * <li>a bare wall or a fence before him, up to {@value #HIGHEST} blocks: Athletics {@value #BLOCK} a block of its height (5 blocks are the human limit without a rope), below it a roll ({@link Try}): failed, he slides back;
 * a fumble, and he falls from the top, not on his feet ({@link Part3#fall});</li>
 * <li>in a fight it takes {@value #WALL_AP} AP a block, over as many turns as it needs while he stays at its foot; up a ladder or a vine {@value #LADDER_AP} a block, no check. By the steps' own table ({@link Rules#STEP_AP}: 0.5 AP a
 * block walking, 1 crouched, 1.5 crawling; a turn of ten AP is six seconds) that is 3.3, 1.7 and 1.1 m a second on the ground, 0.8 on a ladder, 0.4 on a wall [the two AP mine];</li>
 * <li>a gene's {@code climb} adds to his Athletics here, {@code wall_climb} needs no check; a broken leg climbs nothing;</li>
 * <li>an elevator's dead shaft: {@link Elevators}, {@value #FLOOR} a floor by its cable.</li>
 * </ul>
 */
final class Climbing {
    private Climbing() {}

    static final int BLOCK = 20, FLOOR = Elevators.CLIMB, WALL_AP = 4, LADDER_AP = 2, HIGHEST = 8;
    /** How much higher a fall counts when he does not land on his feet [mine]. */
    static final int HEADLONG = 3;
    private static final Set<Material> RUNGS = Set.of(Material.LADDER, Material.VINE, Material.SCAFFOLDING, Material.TWISTING_VINES, Material.TWISTING_VINES_PLANT, Material.WEEPING_VINES,
            Material.WEEPING_VINES_PLANT, Material.CAVE_VINES, Material.CAVE_VINES_PLANT);

    /** What stands before him: where he comes to, how many blocks up, whether over it (a fence) or onto it. */
    record Wall(Location to, int height, boolean over) {
        int need() { return BLOCK * height; }
        int ap() { return WALL_AP * height; }
    }

    /** A climb begun in a fight: which wall, from where, the AP still to go. */
    record Begun(Wall wall, Location from, int left) { }

    static boolean open(Block b) { return b.isPassable(); }

    /** Too thin to stand on: he goes over it. */
    static boolean thin(Material m) { String n = m.name(); return n.endsWith("FENCE") || n.endsWith("FENCE_GATE") || n.endsWith("_WALL") || n.endsWith("PANE") || n.endsWith("BARS"); }

    /** The wall he faces, or null: nothing there, too high, no room above it or beyond it. */
    static Wall wall(Player p) {
        Location at = p.getLocation().toBlockLocation();
        int turn = Math.floorMod(Math.round(p.getLocation().getYaw() / 90f), 4), dx = new int[]{0, -1, 0, 1}[turn], dz = new int[]{1, 0, -1, 0}[turn];
        Block foot = at.getBlock(), front = foot.getRelative(dx, 0, dz);
        int h = 0;
        while (h <= HIGHEST && !(open(front.getRelative(0, h, 0)) && open(front.getRelative(0, h + 1, 0)))) h++;
        if (h == 0 || h > HIGHEST) return null;
        for (int y = 2; y <= h + 1; y++) if (!open(foot.getRelative(0, y, 0))) return null;   // no room over his own head
        boolean over = thin(front.getRelative(0, h - 1, 0).getType());
        if (!over && h == 1) return null;   // a step, a jump
        Block land = front.getRelative(0, h, 0);
        if (over) {
            Block beyond = front.getRelative(dx, h, dz);
            if (!open(beyond) || !open(beyond.getRelative(0, 1, 0))) return null;
            int down = 0;
            while (down <= h + 2 && open(beyond.getRelative(0, -down - 1, 0))) down++;
            if (down > h + 2) return null;   // an abyss behind it
            land = beyond.getRelative(0, -down, 0);
        }
        Location to = land.getLocation().add(0.5, 0, 0.5);
        to.setYaw(p.getLocation().getYaw());
        to.setPitch(p.getLocation().getPitch());
        return new Wall(to, h, over);
    }

    static boolean clings(Character c) { return c.other("wall_climb") > 0; }

    static double hand(Character c) { return c.skill("Athletics") + c.other("climb"); }

    /** Why he climbs nothing at all; "" when he may. */
    static String cannot(Character c) { return c.brokenLegs > 0 || c.missingLegs() > 0 ? "not on that leg" : c.loadTier() >= 2 ? "not under that load" : ""; }

    static String odds(Character c, double need) { return clings(c) ? "you cling to it, no check" : "Athletics " + Math.round(hand(c)) + " of " + Txt.f(need) + ": " + Try.odds(hand(c), need); }

    /** A step up on rungs in a fight: its AP over the walk's. */
    static int rungs(Location from, Location to) { return to.getBlockY() > from.getBlockY() && (RUNGS.contains(from.getBlock().getType()) || RUNGS.contains(to.getBlock().getType())) ? LADDER_AP * (to.getBlockY() - from.getBlockY()) : 0; }

    /** He climbs it now: up there, or back at its foot, or down on his back. */
    static String up(Player p, Character c, Wall w, Random rnd) {
        Try.Roll r = clings(c) ? Try.at(c, 1, 0, rnd) : Try.at(c, hand(c), w.need(), rnd);
        if (r.ok()) {
            p.teleport(w.to());
            return (w.over() ? "Over it" : "Up") + (clings(c) ? "" : r.text("Athletics")) + ": " + w.height() + (w.height() == 1 ? " block." : " blocks.");
        }
        if (!r.fumble()) return "! your hands slip and you slide back down" + r.text("Athletics") + ".";
        String fell = Part3.fall(c, w.height() + HEADLONG, rnd);
        return "! you fall from the top, on your back" + r.text("Athletics") + (fell == null ? ": nothing but your pride." : ". " + fell);
    }

    // ------------------------------------------------------------------ in a fight
    /** The AP he has go into the climb; the last of them take him up. */
    static String fight(FalloutakPlugin pl, Player p) {
        Battle.State s = pl.battle.state(p);
        Character c = pl.character(p);
        if (s == null) return "! no fight";
        if (s.enemyTurn) return "! their turn: wait";
        if (s.seat != null || s.flight != null) return "! not from here";
        String no = cannot(c);
        if (!no.isEmpty()) return "! " + no;
        Location here = p.getLocation().toBlockLocation();
        boolean on = s.climb != null && s.climb.from().equals(here);
        Wall w = on ? s.climb.wall() : wall(p);
        if (w == null) return "! nothing to climb before you";
        int left = on ? s.climb.left() : w.ap(), now = Math.min(s.ap, left);
        if (now <= 0) return "! no AP left";
        if (!pl.battle.pay(p, s, c, now, "climbing")) return "! no AP left";
        left -= now;
        s.climb = left > 0 ? new Begun(w, here, left) : null;
        if (left > 0) return "You climb: " + left + " AP more, on your next turn (stay where you are).";
        int hp = c.hp;
        String r = up(p, c, w, Try.dice);
        if (c.hp < hp || r.contains("on your back")) { s.legs.clear(); s.legs.add(new Battle.Leg(2, p.getLocation().toBlockLocation())); }
        pl.battle.anchor(p, s);
        pl.battle.show(p, s, c, null);
        return r;
    }

    static void button(FalloutakPlugin pl, Player p, Character c, List<Ui.Btn> b, List<Component> lines, java.util.function.Consumer<Player> back) {
        boolean fight = pl.battle.inBattle(p);
        Battle.State s = fight ? pl.battle.state(p) : null;
        Begun g = s == null || s.climb == null || !s.climb.from().equals(p.getLocation().toBlockLocation()) ? null : s.climb;
        Wall w = g != null ? g.wall() : wall(p);
        if (w == null) return;
        String no = cannot(c), what = (w.over() ? "Climb over it (" : "Climb up here (") + w.height() + (w.height() == 1 ? " block)" : " blocks)");
        if (!no.isEmpty()) { lines.add(Menus.line(what + ": " + no + ".", NamedTextColor.DARK_GRAY)); return; }
        b.add(Menus.btn(g == null ? what : "Climb on (" + g.left() + " AP more)", odds(c, w.need()) + (fight ? "; " + w.ap() + " AP in all, over more turns if need be" : "") + "; failed, you slide back or fall", x -> {
            Menus.say(x, fight ? fight(pl, x) : up(x, pl.character(x), w, Try.dice));
            back.accept(x);
        }));
    }
}
