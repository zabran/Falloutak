package cz.lollywood.falloutak;

import java.util.ArrayList;
import java.util.List;

/**
 * THE SURRENDER OF SAPIENTS (05 §5, TODO 13, RULED 11-28, Marek: *"I would compare only fighters x firepowers ... vs other side
 * fighters x firepower. But yes, lets count that comparison with armor as well, to make sure few people in power armor does not
 * surrender against army with sticks. With people crippled, paralyzed, running away etc. not able to fight not counted. Individual
 * morale would work in large scale battle, but not here. And head count does not work with chance of massive technology+skill
 * disparity."*). A side's power = the sum over its fighters still able of their best attack's expected damage per AP against the
 * other side's average armour (the chance to hit its AC, the damage through its DT and DR). A sapient group with a power under a
 * third of the party's [EXAMPLE] gives up as a whole at the start of its turn; one weaker than the party that the party has not yet
 * struck never attacks it: it backs off (a group never attacks an enemy stronger than itself, RULED 11-28), unless the GM forced the
 * attack. The fight's own end then counts the ones who gave up as surrendered (taken alive or finished, 0.110.0). Crits, cover and the
 * range are left out [mine]: the two sides are measured the same way.
 */
final class Morale {
    private Morale() {}

    /** Under this share of the party's power a sapient group gives up [EXAMPLE]. */
    static final double GIVE_UP = 1.0 / 3;

    /** A side's average armour, as the other side meets it: AC, Normal DT and DR. */
    record Guard(double ac, double dt, double dr) {}

    /** Fallout's to-hit, simplified: the skill less the AC, 5-95 % (F2's clamp). */
    static double hitChance(double skill, double ac) { return Math.max(5, Math.min(95, skill - ac)) / 100.0; }

    /** A hit's expected damage through the armour: over the whole damage range, max(0, raw x (1 + the ammo's modifier) − DT) x (1 − DR'). */
    static double through(int min, int max, double ammoDamage, double pen, double dt, double dr) {
        double drE = Math.max(0, Math.min(1, (1 - pen) * dr)), sum = 0;
        int n = 0;
        for (int r = min; r <= Math.max(min, max); r++) { sum += Math.max(0, r * (1 + ammoDamage) - dt) * (1 - drE); n++; }
        return n == 0 ? 0 : sum / n;
    }

    /** An attack's expected damage per AP against this guard (a burst's rounds each counted). */
    static double firepower(double skill, int min, int max, double ammoDamage, double pen, int rounds, int ap, Guard g) {
        if (ap <= 0) return 0;
        return hitChance(skill, g.ac()) * through(min, max, ammoDamage, pen, g.dt(), g.dr()) * Math.max(1, rounds) / ap;
    }

    /** The best of a weapon's modes in this skill's hands. */
    static double firepower(Battle.Weapon w, double skill, Guard g) {
        if (w == null) return 0;
        double best = 0;
        for (Battle.Mode m : w.modes)
            best = Math.max(best, firepower(skill + m.toHit(), w.minDmg, w.maxDmg, w.ammoDamage, w.ammoPenetration, m.ammo(), m.ap(), g));
        return best;
    }

    /** Still able to fight: not dead, dying, down and out, asleep, netted, frozen (paralysed), fleeing or given up; not crippled past
     *  fighting (an arm crippled under a two-handed gun). */
    static boolean able(Battle.Target t) {
        if (t.outOfIt() || t.flees || t.gaveUp || t.frozen) return false;
        return !(t.armCrippled && !t.melee && t.gun != null && t.gun.twoHanded);
    }

    /** A figure's firepower against the other side's guard. */
    static double power(Battle.Target t, Guard g) {
        if (!able(t)) return 0;
        if (t.melee || t.gun == null) return firepower(t.skill, t.minDmg, t.maxDmg, 0, 0, 1, t.attackAp, g);
        return firepower(t.gun, t.skill, g);
    }

    /** The guard of the able figures (none able: no armour). */
    static Guard guard(List<Battle.Target> ts) {
        double ac = 0, dt = 0, dr = 0;
        int n = 0;
        for (Battle.Target t : ts) if (able(t)) { ac += t.ac; dt += t.dt; dr += t.dr; n++; }
        return n == 0 ? new Guard(0, 0, 0) : new Guard(ac / n, dt / n, dr / n);
    }

    /** A player's guard: his AC with his armour, his chest piece's Normal DT and DR. */
    static Guard guard(Character c) {
        return new Guard(c.agilityAc() + c.armourAc(), c.dtAt(Rules.Part.TORSO, "Normal"), c.drAt(Rules.Part.TORSO, "Normal"));
    }

    /** The average of guards (the party's players). */
    static Guard mean(List<Guard> gs) {
        if (gs.isEmpty()) return new Guard(0, 0, 0);
        double ac = 0, dt = 0, dr = 0;
        for (Guard g : gs) { ac += g.ac(); dt += g.dt(); dr += g.dr(); }
        return new Guard(ac / gs.size(), dt / gs.size(), dr / gs.size());
    }

    /** A player's power: the best of the weapons he carries in his skill (his fists at least), if he can still fight. */
    static double power(Character c, List<Battle.Weapon> carried, Guard g) {
        if (c == null || c.dead || c.hp <= 0) return 0;
        double best = 0;
        for (Battle.Weapon w : carried) if (w != null) best = Math.max(best, firepower(w, Battle.weaponSkill(c, w.skill), g));
        return best;
    }

    /** What a group does at the start of its turn. */
    enum Choice { FIGHT, BACK_OFF, GIVE_UP }

    /**
     * The group's choice: under a third of the party's power it gives up; weaker than the party and not yet struck by it (and the GM
     * did not force the attack) it backs off; else it fights. A party with no power left meets no surrender.
     */
    static Choice choose(double group, double party, boolean struck, boolean forced) {
        if (party <= 0) return Choice.FIGHT;
        if (group < GIVE_UP * party) return struck || forced ? Choice.GIVE_UP : Choice.BACK_OFF;
        if (group < party && !struck && !forced) return Choice.BACK_OFF;
        return Choice.FIGHT;
    }

    /** The groups of hostile sapient figures (not allies, not neutral talkers), by their group number. */
    static List<List<Battle.Target>> sapientGroups(Battle.Fight f) {
        java.util.Map<Integer, List<Battle.Target>> by = new java.util.TreeMap<>();
        for (Battle.Target t : f.targets.values())
            if (Loot.PEOPLE.contains(t.foe) && !t.relentless && !t.ally && !Battle.neutral(f, t) && !t.talking && !t.dead && !t.escaped)
                by.computeIfAbsent(t.group, k -> new ArrayList<>()).add(t);
        return new ArrayList<>(by.values());
    }
}
