package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

/**
 * 291, WHOM A FOE GOES FOR (RULED 12-31, the 275th: *"I think we do not need to make them too clever, but they should not attack targets they
 * cannot effectively hit or damage, or that is harmless."*): the nearest worth it that he can attack from where he stands, else the nearest worth
 * going to, else the nearest as ever ({@link Raiders#prey}). Worth it: he would hit it at least {@link #HIT} times in a hundred (Fallout 2's own
 * {@code min_to_hit}: the median of its 187 AI packets and its raider's), and an average hit still does a share of its damage behind the wall, the
 * shield and the armour in its way. An animal judges neither its chances nor a shield: the nearest DANGER. No foe of any kind goes for the downed or for a drone that carries nothing while somebody is up who can
 * hurt it (the 276th: *"every type of enemy should go for the danger first and ignore downed enemies"*).
 */
final class Judge {
    private Judge() {}

    static final int HIT = Raiders.CALLED_LEAST;
    /** The share of an average hit that must get through (*"unless you have gun able to penetrate at ease"*) [mine, EXAMPLE]. */
    static final double HURT = 0.25;
    /** One he found no way to is let be this many rounds, if he can attack somebody else [mine, EXAMPLE]. */
    static final int NO_WAY = 3;

    /** He thinks about it: a machine, a person however dull, or a beast with a wit that would aim ({@link Raiders#CALLED_WIT}). */
    static boolean wits(Battle.Target t) { return t.machine || Loot.PEOPLE.contains(t.foe) || t.a[Rules.I] >= Raiders.CALLED_WIT; }

    /** A drone that only looks: no gun that works, nothing to dive with, to drop or to fire over a wall. */
    static boolean looker(Battle.Target o) {
        return o.drone != null && o.drone.spotter() && !o.gunWorks() && !o.drone.dive() && o.bombs <= 0 && o.mortar <= 0;
    }

    /** No danger: a drone that only looks, and whoever is out of the fight already (out cold, netted, its link cut). */
    static boolean harmless(Battle.Target o) { return looker(o) || o.outOfIt(); }

    /** ... and a player who is down (unconscious, or knocked out with his next turn gone) or has given up (293). */
    static boolean harmless(Battle.State s, Character c) { return c.unconscious() || s != null && (s.gaveUp || s.lostTurns > 0 && s.stance() == 2); }

    static boolean hurts(double raw, double through) { return through >= Math.max(1, HURT * raw) - 1e-9; }

    /** The order of the targets, the lowest first and the nearest of them; {@code goes}: he can walk to one he cannot attack from here. */
    static int rank(boolean harmless, boolean worth, boolean now, boolean goes) {
        return harmless ? now ? 4 : 5 : now ? worth ? 0 : 2 : worth && goes ? 1 : 3;
    }

    /** He can go to another: not a turret, legs on, and not just come back from finding no way. */
    static boolean goes(Battle.Fight f, Battle.Target t) { return !t.fixed && !t.legsOff && (f == null || f.round >= t.noWay + NO_WAY); }

    /** His average hit before anything stops it. */
    static double raw(Battle.Target t) {
        if (t.melee || t.gun == null) return (t.minDmg + t.maxDmg) / 2.0;
        return (t.gun.minDmg + t.gun.maxDmg) / 2.0 * Combat.conditionDamage(t.gunHealth / t.gun.maxHealth) * (1 + t.gun.ammoDamage);
    }

    /** What stops his hit: the plates ("Normal"), a hot breath's "Fire", an arc's or a stun gun's "Isolation". */
    static String kind(Battle.Target t) {
        String d = t.melee || t.gun == null ? t.attackType : t.gun.shockMax > 0 ? "Electrical" : t.gun.damageType;
        return d.equals("Electrical") ? "Isolation" : t.melee && d.equals("Fire") ? "Fire" : "Normal";
    }

    /** Worth his attack: a player as he stands before him, {@code now} = he can attack him from here (his chance counts then). */
    static boolean worth(Raiders r, Battle.Target t, LivingEntity le, Player p, Battle.State s, Character c, boolean now) {
        if (!wits(t) || s == null) return true;
        boolean gun = !t.melee && t.gun != null;
        if (gun && now && r.chanceNow(p, s, c, le, t, t.gun.modes.get(0)) < HIT) return false;
        if (gun && t.gun.blastMax > 0) return true;   // a burst goes round a shield
        String k = kind(t);
        double raw = gun && t.gun.shockMax > 0 ? (t.gun.shockMin + t.gun.shockMax) / 2.0 : raw(t), pen = gun ? t.gun.ammoPenetration : 0;
        double on = k.equals("Isolation") ? raw : r.b.past(p, s, le.getLocation(), raw, pen, gun, gun && (t.gun.skill.equals("Guns") || t.gun.skill.equals("Energy Weapons")));
        return hurts(raw, Combat.damageExact(on, 1, 0, pen, c.dtAt(Rules.Part.TORSO, k), c.drAt(Rules.Part.TORSO, k), false));
    }

    /** The same of another figure. */
    static boolean worth(Raiders r, Battle.Fight f, Battle.Target t, LivingEntity le, LivingEntity ol, Battle.Target o, boolean now) {
        if (!wits(t)) return true;
        boolean gun = !t.melee && t.gun != null;
        if (gun && now && Combat.toHit(r.aimAt(f, le, t, ol, o, t.gun.modes.get(0))).chance() < HIT) return false;
        if (gun && t.gun.blastMax > 0 || kind(t).equals("Isolation")) return true;
        double raw = raw(t);
        return hurts(raw, Combat.damageExact(raw, 1, 0, gun ? t.gun.ammoPenetration : 0, o.dtAt(Rules.Part.TORSO), o.drAt(Rules.Part.TORSO), false));
    }
}
