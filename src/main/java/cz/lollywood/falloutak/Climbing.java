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
 * <li>an elevator's dead shaft: {@link Elevators}, {@value #FLOOR} a floor by its cable;</li>
 * <li>A CLIMBING ROPE (the 256th: *"please, add it as a tool for climbing"*; ten metres with a hook, Gear and tools II): his own, thrown up or hooked on for {@value #HOOK_AP} AP, or let down by one of the party who stands at the top with
 * one: up to {@value #ROPE_HIGH} blocks, {@value #ROPE_BLOCK} a block and a floor instead of {@value #BLOCK}, as fast as a ladder; and the only way DOWN a drop of {@value #DROP} blocks and more [the numbers mine, EXAMPLE]; it comes along
 * after him. It also pulls one of the party out of an anomaly ({@link Anomalies#haul}).</li>
 * </ul>
 */
final class Climbing {
    private Climbing() {}

    static final int BLOCK = 20, FLOOR = Elevators.CLIMB, WALL_AP = 4, LADDER_AP = 2, HIGHEST = 8;
    /** How much higher a fall counts when he does not land on his feet [mine]. */
    static final int HEADLONG = 3;
    static final String ROPE = "gear:Climbing rope";
    static final int ROPE_BLOCK = 5, ROPE_HIGH = 10, HOOK_AP = 4, DROP = 4;
    private static final Set<Material> RUNGS = Set.of(Material.LADDER, Material.VINE, Material.SCAFFOLDING, Material.TWISTING_VINES, Material.TWISTING_VINES_PLANT, Material.WEEPING_VINES,
            Material.WEEPING_VINES_PLANT, Material.CAVE_VINES, Material.CAVE_VINES_PLANT);

    /** Whose rope he climbs by: none, his own (thrown or hooked on first), one let down by another at the top. */
    enum Rope { NONE, OWN, LET_DOWN }

    /** What stands before him: where he comes to, how many blocks up (or {@code down}), whether over it (a fence) or onto it, by whose rope. */
    record Wall(Location to, int height, boolean over, boolean down, Rope rope) {
        int need() { return Climbing.need(height, rope != Rope.NONE); }
        int ap() { return (rope == Rope.NONE ? WALL_AP : LADDER_AP) * height + (rope == Rope.OWN ? HOOK_AP : 0); }
        /** Not without a rope: too high a wall, any drop. */
        boolean bare() { return !down && height <= HIGHEST; }
    }

    static int need(int blocks, boolean rope) { return (rope ? ROPE_BLOCK : BLOCK) * blocks; }

    /** His own rope, or one of the party's who stands at the top, awake. */
    static Rope rope(Player p, Location top) {
        if (Items.has(p, ROPE)) return Rope.OWN;
        if (Menus.pl != null) for (Player q : Travel.party(p)) {
            if (q == p || !q.getWorld().equals(top.getWorld()) || q.getLocation().distance(top) > 3 || !Items.has(q, ROPE)) continue;
            Character k = Menus.pl.characters.get(q.getUniqueId());
            if (k != null && !k.dead && !k.inArrest() && !k.unconscious()) return Rope.LET_DOWN;
        }
        return Rope.NONE;
    }

    /** A climb begun in a fight: which wall, from where, the AP still to go. */
    record Begun(Wall wall, Location from, int left) { }

    static boolean open(Block b) { return b.isPassable(); }

    private static Location on(Block b) { return new Location(b.getWorld(), b.getX() + 0.5, b.getY(), b.getZ() + 0.5); }

    /** Too thin to stand on: he goes over it. */
    static boolean thin(Material m) { String n = m.name(); return n.endsWith("FENCE") || n.endsWith("FENCE_GATE") || n.endsWith("_WALL") || n.endsWith("PANE") || n.endsWith("BARS"); }

    /** The wall he faces, or null: nothing there, too high, no room above it or beyond it. */
    static Wall wall(Player p) {
        Location at = p.getLocation().toBlockLocation();
        int turn = Math.floorMod(Math.round(p.getLocation().getYaw() / 90f), 4), dx = new int[]{0, -1, 0, 1}[turn], dz = new int[]{1, 0, -1, 0}[turn];
        Block foot = at.getBlock(), front = foot.getRelative(dx, 0, dz);
        int h = 0;
        while (h <= ROPE_HIGH && !(open(front.getRelative(0, h, 0)) && open(front.getRelative(0, h + 1, 0)))) h++;
        if (h == 0) return drop(p, foot, front);
        if (h > ROPE_HIGH) return null;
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
        Location to = on(land);
        to.setYaw(p.getLocation().getYaw());
        to.setPitch(p.getLocation().getPitch());
        return new Wall(to, h, over, false, rope(p, to));
    }

    /** The drop before him, from {@value #DROP} blocks to a rope's length: down on dry ground, never into water or fire. */
    private static Wall drop(Player p, Block foot, Block front) {
        if (open(foot.getRelative(0, -1, 0))) return null;
        int d = 0;
        while (d <= ROPE_HIGH && open(front.getRelative(0, -d - 1, 0))) { d++; if (front.getRelative(0, -d, 0).isLiquid()) return null; }
        if (d < DROP || d > ROPE_HIGH) return null;
        Location to = on(front.getRelative(0, -d, 0));
        to.setYaw(p.getLocation().getYaw());
        return new Wall(to, d, false, true, rope(p, foot.getLocation()));
    }

    static boolean clings(Character c) { return c.other("wall_climb") > 0; }

    static double hand(Character c) { return c.skill("Athletics") + c.other("climb"); }

    /** Why he climbs nothing at all; "" when he may. */
    static String cannot(Character c) { return c.brokenLegs > 0 || c.missingLegs() > 0 ? "not on that leg" : c.loadTier() >= 2 ? "not under that load" : ""; }

    /** Why not this one; "" when he may try it. */
    static String cannot(Character c, Wall w) {
        String no = cannot(c);
        return no.isEmpty() && w.rope() == Rope.NONE && !w.bare() && !clings(c) ? "not without a climbing rope" : no;
    }

    static String odds(Character c, double need) { return clings(c) ? "you cling to it, no check" : "Athletics " + Math.round(hand(c)) + " of " + Txt.f(need) + ": " + Try.odds(hand(c), need); }

    /** A step up on rungs in a fight: its AP over the walk's. */
    static int rungs(Location from, Location to) { return to.getBlockY() > from.getBlockY() && (RUNGS.contains(from.getBlock().getType()) || RUNGS.contains(to.getBlock().getType())) ? LADDER_AP * (to.getBlockY() - from.getBlockY()) : 0; }

    /** He climbs it now: up there, or back at its foot, or down on his back. */
    static String up(Player p, Character c, Wall w, Random rnd) {
        Try.Roll r = clings(c) ? Try.at(c, 1, 0, rnd) : Try.at(c, hand(c), w.need(), rnd);
        String blocks = w.height() + (w.height() == 1 ? " block." : " blocks.");
        if (r.ok()) {
            p.teleport(w.to());
            return (w.down() ? "Down" : w.over() ? "Over it" : "Up") + (clings(c) ? "" : (w.rope() == Rope.NONE ? "" : " by the rope") + r.text("Athletics")) + ": " + blocks;
        }
        if (w.down()) {
            if (!r.fumble()) return "! you hang over the edge, and climb back" + r.text("Athletics") + ".";
            p.teleport(w.to());
        } else if (!r.fumble()) return "! your hands slip and you slide back down" + r.text("Athletics") + ".";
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
        Location here = p.getLocation().toBlockLocation();
        boolean on = s.climb != null && s.climb.from().equals(here);
        Wall w = on ? s.climb.wall() : wall(p);
        if (w == null) return "! nothing to climb before you";
        String no = cannot(c, w);
        if (!no.isEmpty()) return "! " + no;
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
        String no = cannot(c, w), what = (w.down() ? "Let yourself down here (" : w.over() ? "Climb over it (" : "Climb up here (") + w.height() + (w.height() == 1 ? " block)" : " blocks)");
        if (!no.isEmpty()) { lines.add(Menus.line(what + ": " + no + ".", NamedTextColor.DARK_GRAY)); return; }
        String by = clings(c) || w.rope() == Rope.NONE ? "" : w.rope() == Rope.OWN ? "by your rope; " : "by the rope let down to you; ";
        b.add(Menus.btn(g == null ? what : "Climb on (" + g.left() + " AP more)", by + odds(c, w.need()) + (fight ? "; " + w.ap() + " AP in all, over more turns if need be" : "") + "; failed, you slide back or fall", x -> {
            Menus.say(x, fight ? fight(pl, x) : up(x, pl.character(x), w, Try.dice));
            back.accept(x);
        }));
    }
}
