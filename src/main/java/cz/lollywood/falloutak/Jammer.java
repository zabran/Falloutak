package cz.lollywood.falloutak;

import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * THE DRONE JAMMER (TODO 28, RULED 11-30, OPEN 53, `05d-MACHINES` §2; Marek: *"The jammer - OK, I would maybe increase range a bit."* ·
 * *"Jamming should work in most cases, especially against T3 drons - T4 could be too advanced for that, being able to think for
 * themselves."*) and THE ENEMIES' OPERATORS' LINK (TODO 91, *"even raiders could have some simple T2 or R3 drones"*).
 * <p>
 * The jammer (Alarms III R2) on a player's belt: a right click switches it on or off ({@value #AP} AP). On, it cuts the link of every
 * drone flown by an operator within {@value #RANGE} blocks of him (of his body while he flies a drone): the home-built and the FPVs fall
 * and smash, the factory ones hover (a ground one holds) until it is off or out of reach. The party's own drones too (*"yours too"*).
 * Tier IV (it thinks for itself), the AI-flown and the kite (its line, no radio) go on. An enemy operator's drone also loses its link
 * when he is down (out of the fight or running): the FPV falls, the factory one hovers, then lands where it is, out of the fight and
 * whole. [the range, the AP, the fall and the landing mine, EXAMPLE]
 */
final class Jammer {
    /** The design's name (`designs.json`, Alarms III R2). */
    static final String NAME = "Drone jammer";
    /** Its reach round its carrier, in blocks; switching it on or off [EXAMPLE: Marek *"increase range a bit"*]. */
    static final int RANGE = 50, AP = 1;

    private Jammer() {}

    /** A jammer item. */
    static boolean is(String iid) {
        Production.Design d = iid == null ? null : Items.made(iid);
        return d != null && d.name.equals(NAME);
    }

    /**
     * A drone a jammer can cut off: one flown by an operator over a radio link (a player's own, or an enemy operator's: its design's flight
     * in {@code own}), never the one that thinks for itself (Tier IV) nor the kite (its line, no battery); never the AI-flown.
     */
    static boolean jammable(Battle.Target t) {
        if (t == null || t.drone == null || t.dead) return false;
        if (t.own != null) return radio(t.own);
        return t.operator != null;
    }

    /** A design flown over a radio link: not the thinking one, not the kite's line. */
    static boolean radio(Production.Drone own) { return own != null && !Programs.alone(own) && own.minutes > 0; }

    /** Cut off, it falls (the home-built and the FPVs: no hover of their own), else it hovers (a ground one holds). */
    static boolean falls(Battle.Target t) { return t.own != null ? t.own.falls : t.drone != null && t.drone.dive(); }

    /** An enemy operator's drone whose operator is down: out of the fight, or running. */
    static boolean operatorDown(Battle.Fight f, Battle.Target t) {
        if (t.operator == null) return false;
        Battle.Target op = f.targets.get(t.operator);
        return op == null || op.outOfIt() || op.flees;
    }

    /** Where each jammer that is on stands: its carrier's body (his body, not the drone, while he flies one). */
    static List<Location> on(Battle b, Battle.Fight f) {
        List<Location> l = new ArrayList<>();
        if (f == null || f.jammers.isEmpty()) return l;
        for (Player q : b.players(f)) {
            if (!f.jammers.contains(q.getUniqueId()) || f.died.contains(q.getUniqueId()) || f.fled.contains(q.getUniqueId())) continue;
            Battle.State s = b.state(q);
            l.add(s != null && s.flight != null ? s.flight.body : q.getLocation());
        }
        return l;
    }

    /** Within the reach of one of these jammers. */
    static boolean jammedAt(List<Location> jammers, Location at) {
        for (Location j : jammers) if (j.getWorld() != null && j.getWorld().equals(at.getWorld()) && j.distance(at) <= RANGE) return true;
        return false;
    }

    /**
     * The links now (each jammer where its carrier stands, each enemy operator up or down): a drone newly cut off falls (dead) or hovers
     * (its operator down: lands, stopped); one out of reach again has its link back; a player flying a drone that lost it is back in his
     * body; an operator flies his drone while it is up and linked. Said only when something changes.
     */
    static void sweep(Battle b, Battle.Fight f) {
        if (f == null || f.over) return;
        List<Location> js = on(b, f);
        for (Map.Entry<UUID, Battle.Target> en : f.targets.entrySet()) {
            Battle.Target t = en.getValue();
            if (!jammable(t) || t.stopped) continue;
            Entity e = b.pl.getServer().getEntity(en.getKey());
            if (!(e instanceof LivingEntity le)) continue;
            boolean down = operatorDown(f, t), jammed = jammedAt(js, le.getLocation());
            if (!down && !jammed) {
                if (t.linkLost) {
                    t.linkLost = false;
                    b.label(le, t);
                    b.tell(f, t.name + " has its link back: " + (t.flying() ? "it flies again." : "it drives again."), NamedTextColor.GRAY);
                }
                continue;
            }
            if (t.linkLost && !down) continue;   // already cut off by a jammer: it hovers on
            boolean flew = t.flying();
            String why = down ? "its operator is down" : "a jammer within " + RANGE + " blocks";
            t.linkLost = true;
            if (falls(t)) {
                t.dead = true;
                t.hp = 0;
                ground(le, flew);
                b.tell(f, t.name + " loses its link (" + why + "): it falls and smashes.", NamedTextColor.YELLOW);
            } else if (down) {
                t.stopped = true;
                ground(le, flew);
                b.tell(f, t.name + " loses its link (" + why + "): it " + (flew ? "hovers, then lands where it is" : "stops where it is")
                        + ": out of the fight, whole.", NamedTextColor.YELLOW);
            } else b.tell(f, t.name + " loses its link (" + why + "): it " + (flew ? "hovers" : "stops") + " where it is until the jammer is off or out of reach.",
                    NamedTextColor.YELLOW);
            b.label(le, t);
            if (t.owner != null) {   // the player flying it is back in his body
                Player q = b.pl.getServer().getPlayer(t.owner);
                Battle.State s = q == null ? null : b.state(q);
                if (s != null && s.flight != null && s.flight.drone.equals(en.getKey())) b.drones.back(q, s, b.pl.character(q), "its link is cut");
            }
        }
        for (Map.Entry<UUID, Battle.Target> en : f.targets.entrySet()) {   // the operators: on the controller while theirs is up and linked
            Battle.Target op = en.getValue();
            if (op.flies == null) continue;
            Battle.Target d = f.targets.get(op.flies);
            boolean was = op.piloting;
            op.piloting = d != null && !d.dead && !d.stopped && !d.linkLost && !op.outOfIt() && !op.flees;
            if (was != op.piloting && b.pl.getServer().getEntity(en.getKey()) instanceof LivingEntity ole) b.label(ole, op);
        }
        b.drones.spot(f);   // what the party's spotters see, the links settled
    }

    /** A drone out of the air: down to the ground where it is. */
    private static void ground(LivingEntity le, boolean flew) {
        if (!flew) return;
        Battle.cosmetic(() -> le.setGravity(true));
        le.teleport(le.getWorld().getHighestBlockAt(le.getLocation()).getLocation().add(0.5, 1, 0.5));
    }

    /** A right click on the jammer on his belt: on or off ({@value #AP} AP), the links swept at once. */
    static String toggle(Battle b, Player p, Battle.State s, Character c, int slot) {
        Battle.Fight f = s.fight;
        if (f == null) { b.show(p, s, c, "the jammer works in a fight"); return null; }
        boolean on = !f.jammers.contains(p.getUniqueId());
        if (!b.pay(p, s, c, AP, on ? "switching the jammer on" : "switching the jammer off")) return null;
        if (on) f.jammers.add(p.getUniqueId()); else f.jammers.remove(p.getUniqueId());
        ItemStack it = p.getInventory().getItem(slot);
        if (it != null) {
            var meta = it.getItemMeta();
            if (meta != null) {
                Battle.cosmetic(() -> meta.setEnchantmentGlintOverride(on));   // it glints while it is on
                it.setItemMeta(meta);
                p.getInventory().setItem(slot, it);
            }
        }
        String m = on ? p.getName() + " switches a drone jammer ON: within " + RANGE + " blocks of him no drone flown by an operator keeps its link (the party's neither); "
                + "the home-built and the FPVs fall, the others hover. A thinking drone, the AI-flown and the kite go on."
                : p.getName() + " switches the drone jammer off.";
        b.tell(f, m, on ? NamedTextColor.GREEN : NamedTextColor.GRAY);
        sweep(b, f);
        b.show(p, s, c, "the jammer is " + (on ? "on" : "off") + " (" + AP + " AP)");
        return m;
    }

    /** The jammer item's line (its description). */
    static String text(Production.Design d) {
        return d == null || !d.name.equals(NAME) ? "" : "\non your belt in a fight, right click switches it on or off (" + AP + " AP): within " + RANGE
                + " blocks of you no drone flown by an operator keeps its link (yours neither); a thinking drone, the AI-flown and the kite go on";
    }
}
