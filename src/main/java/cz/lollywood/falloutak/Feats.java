package cz.lollywood.falloutak;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.IntSupplier;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

/**
 * THE PERKS AND THE TRAITS AT WORK (TODO 58 and 59; Marek 12-25, the 211th: *""perks are only text" - please fix that."*). Their words are in
 * {@code perks.json} and {@code traits.json}; a plain number on the sheet is there too ({@code other}: "crit", "ac", "xp" ...). Here are the rules a number cannot
 * say: when one is hurt, drunk, unseen; what a kill, a crit, a lucky roll brings. Each number is the perk's own text, else [mine, EXAMPLE].
 * The luck procs (02 §6, RULED 11-13: *"Luck is quite weak alone. This would change it"*) roll their own dice ({@link #dice}), never the fight's.
 */
final class Feats {
    private Feats() {}

    /** The procs' d100; a test that does not ask for them sets {@link #SILENT} (101 never comes true). */
    static final IntSupplier REAL = () -> 1 + ThreadLocalRandom.current().nextInt(100), SILENT = () -> 101;
    static IntSupplier dice = REAL;

    static boolean is(Character c, String perk) { return c != null && c.hasPerk(perk); }

    // ------------------------------------------------------------------ the luck procs
    /** A proc at {@code perLuck} x Luck %, x 1.5 with *Lucky Streak*; none at Luck 0. */
    static boolean proc(Character c, double perLuck) {
        if (c == null) return false;
        double ch = Math.max(0, c.attr(Rules.L, false)) * perLuck * (c.hasPerk("Lucky Streak") ? 1.5 : 1);
        return ch > 0 && dice.getAsInt() <= ch;
    }

    static final double ACTION = 1, CRIT = 1, MEGA = 1, EVADE = 2, RESIST = 2, LOOT = 0.5, BREAK = 1, BEST = 1, ESCAPE = 2;

    /** Whose hand the next roll is in, where the rule takes only a skill's number ({@link #by}); null: nobody's luck. */
    static Character hand;

    static <T> T by(Character c, java.util.function.Supplier<T> what) {
        Character was = hand;
        hand = c;
        try { return what.get(); } finally { hand = was; }
    }

    /**
     * LUCKY BREAK (the 212th: *"do audit of luck procs - it should affect every roll, or almost every roll"*; the audit's table: `02-CHARACTER` §6): a roll of his own that failed comes out
     * after all, at Luck % [mine, EXAMPLE]: a check under its need, a shot, a throw, the ear and the eye, his Endurance and Strength, an operation on him.
     */
    static boolean breaks(Character c) { return proc(c, BREAK); }

    /** His roll against a chance, his luck in it. */
    static boolean passes(Character c, double d, double chance) { return d <= chance || breaks(c); }

    /** LUCKY ESCAPE (04d §4), over everything the world rolls against his body and his things: at 2 x Luck % it does not come true. */
    static boolean escapes(Character c) { return proc(c, ESCAPE); }

    /** LUCKY BLOW: his harm's roll, the most it can be at Luck % [mine, EXAMPLE]. */
    static int harm(Character c, int min, int max, Random rnd) { return max > min && proc(c, BEST) ? max : min + rnd.nextInt(Math.max(1, max - min + 1)); }

    /** Double Loot: Luck / 2 %, four times that with *Fortune Finder* (Marek: twice was weak against Lucky Streak). */
    static boolean doubleLoot(Character c) { return proc(c, LOOT * (is(c, "Fortune Finder") ? 4 : 1)); }

    // ------------------------------------------------------------------ what state he is in
    static final Set<String> SPIRITS = Set.of("Alcohol", "Herbal bitters", "Absinthe", "Mead");
    static final double DRUNK_H = 4;

    /** Drunk: a drink within the last {@value #DRUNK_H} hours. */
    static boolean drunk(Character c) {
        for (String s : SPIRITS) for (double t : c.doses.getOrDefault(s, List.of())) if (t > c.now() - DRUNK_H) return true;
        return false;
    }

    /** HP under this share of the most he can have (and he lives). */
    static boolean under(Character c, double share) { return c.hp < share * c.hpMax(); }

    static final double LOW = 0.2, HURT = 0.5;
    static final String SLOT = "feat:";

    /** One temporary effect by its slot: on with these numbers, or off. */
    static void put(Character c, String slot, boolean on, String name, int[] mods, Map<String, Double> other) {
        String s = SLOT + slot;
        Character.Effect old = c.inSlot(s);
        if (!on) { if (old != null) c.effects.removeIf(e -> e.slot().equals(s)); return; }
        if (old != null && old.name().equals(name)) return;
        c.effects.removeIf(e -> e.slot().equals(s));
        c.add(new Character.Effect(name, "trait", s, false, mods, new LinkedHashMap<>(other), 1e6, null, 100));
    }

    private static int[] all(int v) { return new int[]{v, v, v, v, v, v, v}; }

    private static int[] mods(int s, int p, int e, int ch, int i, int a, int l) { return new int[]{s, p, e, ch, i, a, l}; }

    private static Map<String, Double> skills(double v, java.util.Collection<String> names) {
        Map<String, Double> m = new LinkedHashMap<>();
        for (String n : names) if (!Rules.HIDDEN.contains(n) && !Rules.DERIVED.containsKey(n)) m.put("skill:" + n, v);
        return m;
    }

    static final Set<String> FIGHTING = Set.of("Guns", "Athletics", "Sneak");

    /** Every second and at each turn's start: what holds now. {@code roof}: something over his head; {@code home}: he stands on his Home Turf. */
    static void state(Character c, boolean roof, boolean home) {
        if (c.dead) return;
        put(c, "nerd", is(c, "Nerd Rage!") && under(c, LOW), "Nerd Rage! (under 20 % HP)", mods(3, 0, 0, 0, 0, 0, 0), Map.of("dt", 15.0));
        put(c, "diehard", is(c, "Die Hard") && under(c, HURT), "Die Hard (under half his HP)", new int[7], Map.of("dr", 20.0));
        put(c, "hot", c.has("Hot Blooded") && under(c, HURT), "Hot Blooded (under half his HP)", mods(0, -2, 0, 0, 0, -2, 0), Map.of());
        put(c, "turf", is(c, "Home Turf") && home, "Home Turf", new int[7], turf());
        boolean sq = c.has("Way of the Squeezins"), drunk = sq && drunk(c);
        Map<String, Double> dull = new LinkedHashMap<>();
        if (drunk) { for (Rules.Skill s : Rules.SKILLS) if (!FIGHTING.contains(s.name())) dull.putAll(skills(-20, List.of(s.name()))); dull.put("ap", 2.0); }
        put(c, "squeezins", sq, drunk ? "Way of the Squeezins (drunk)" : "Way of the Squeezins (sober)", drunk ? mods(0, -2, 0, 0, -2, 0, 0) : new int[7], drunk ? dull : Map.of("ap", -1.0));
        put(c, "claustro", c.has("Claustrophobia"), roof ? "Claustrophobia: walls round him" : "Claustrophobia: the open sky", all(roof ? -1 : 1), Map.of());
        boolean even = c.level % 2 == 0;
        put(c, "levels", c.has("Disparnumerophobia"), even ? "Disparnumerophobia: an even level" : "Disparnumerophobia: an odd level", all(even ? 1 : -1), Map.of());
        put(c, "flesh", Flesh.known(c), "They know what he eats", mods(0, 0, 0, Flesh.SEEN_C, 0, 0, 0), Map.of());   // the 212th; Garrakg Returnz's "anyone who knows"
        if (c.has("Manic Depressive")) {
            boolean up = new Random(31L * c.day() + c.name.hashCode()).nextBoolean();   // the day's own coin: the same all day
            put(c, "manic", true, up ? "Manic Depressive: a good day" : "Manic Depressive: a bad day", all(up ? 1 : -1), Map.of());
        } else put(c, "manic", false, "", null, null);
    }

    private static Map<String, Double> turf() {
        List<String> l = new ArrayList<>();
        for (Rules.Skill s : Rules.SKILLS) l.add(s.name());
        Map<String, Double> m = skills(10, l);
        m.put("ap", 2.0);
        return m;
    }

    /** The place a *Home Turf* names: the base while he is in it, an area while the party stands there. */
    static boolean home(Character c) {
        String at = null;
        for (Character.Feat f : c.perks) if (f.name().startsWith("Home Turf: ")) at = f.name().substring(11);
        if (at == null) return false;
        if (at.equals("The base")) return !c.outside;
        if (!c.outside || Travel.map == null || Double.isNaN(Travel.pi)) return false;
        WorldMap.Place n = Travel.map.nearest(Travel.pi, Travel.pj);
        return n != null && n.name().equalsIgnoreCase(at) && Travel.map.km(Travel.pi, Travel.pj, n.i() + 0.5, n.j() + 0.5) < 0.5;
    }

    static void tick(FalloutakPlugin pl) {
        for (Player p : org.bukkit.Bukkit.getOnlinePlayers()) {
            Character c = pl.characters.get(p.getUniqueId());
            if (c != null && !c.away) state(c, !c.outside || Battle.orElse(() -> Battle.roofed(p), () -> false), home(c));
        }
    }

    // ------------------------------------------------------------------ a fight's turns
    /** The first turns of a fight (*Two-Pump Chump*), an ally fallen (*Varangian Blood*): his AP this turn; called before they are counted. */
    static void turn(Battle.State s, Character c, int fallen) {
        s.ownTurns++;
        s.reaped = s.killed = false;
        s.free = freeMove(c);
        boolean two = c.has("Two-Pump Chump"), first = s.ownTurns <= 2;
        put(c, "pump", two, first ? "Two-Pump Chump: his first two turns" : "Two-Pump Chump: spent", new int[7], Map.of("ap", first ? 2.0 : -1.0));
        if (c.has("Varangian Blood")) {
            if (fallen > s.fallen) s.varangian = 4;
            else if (s.varangian > 0) s.varangian--;
            put(c, "varangian", s.varangian > 0, s.varangian > 2 ? "Varangian Blood: the fury" : "Varangian Blood: spent", new int[7], Map.of("ap", s.varangian > 2 ? 3.0 : -4.0));
        }
        s.fallen = Math.max(s.fallen, fallen);
    }

    /** The fight over: what lived only in it. */
    static void fightOver(Character c) { c.effects.removeIf(e -> e.slot().equals(SLOT + "pump") || e.slot().equals(SLOT + "varangian")); }

    /** The AP a turn that only movement can use: *Bonus Move* 3, *Circus Freak* 2, two bionic legs one block's ({@link Rules#stepAp}; 03c §2, TODO 49). */
    static double freeMove(Character c) { return (is(c, "Bonus Move") ? 3 : 0) + (c.has("Circus Freak") ? 2 : 0) + (c.bionicLegs() ? Rules.stepAp(0, 0, false) : 0); }

    /** *Quick Recovery*: getting up costs 1 AP. */
    static int stanceAp(Character c, int from, int to) { int ap = Rules.stanceChangeAp(from, to); return from == 2 && to != 2 && is(c, "Quick Recovery") ? Math.min(1, ap) : ap; }

    /** *Tunnel Rat*: crawling costs no more than walking. */
    static int gait(Character c, int stance) { return stance == 2 && is(c, "Tunnel Rat") ? 0 : stance; }

    /** The pack: Fallout 2's 4 AP, one less with *Quick Pockets*. */
    static int packAp(Character c) { return is(c, "Quick Pockets") ? 3 : 4; }

    // ------------------------------------------------------------------ his attack
    static final Set<String> GUNS = Set.of("Guns", "Energy Weapons", "Rockets");

    static boolean gun(Battle.Weapon w) { return !w.melee() && !w.thrown && GUNS.contains(w.skill); }

    /** An attack's AP ({@link Battle#apOf} after the others): at least 1. */
    static int ap(Character c, Battle.Weapon w, int ap) {
        if (c == null) return ap;
        int d = (gun(w) && c.hasPerk("Bonus Rate of Fire") ? -1 : 0) + (w.melee() && c.hasPerk("Bonus HtH Attacks") ? -1 : 0)
                + (!w.melee() && c.has("Fast Shot") ? -1 : 0) + (!w.melee() && c.has("Trigger Discipline") ? 1 : 0);
        return d == 0 ? ap : Math.max(1, ap + d);
    }

    /** *Quick Draw*: half the AP of a reload. */
    static int reload(Character c, int ap) { return is(c, "Quick Draw") ? Math.max(1, (int) Math.ceil(ap / 2.0)) : ap; }

    /** *Heave Ho!* throws twice as far, *Mime* a quarter less: grenades and thrown weapons. */
    static int throwRange(Character c, double blocks) { return (int) Math.max(1, Math.round(blocks * (is(c, "Heave Ho!") ? 2 : 1) * (c != null && c.has("Mime") ? 0.75 : 1))); }

    /** *Weapon Handling*: a weapon's Strength requirement less 2. */
    static int minStrength(Character c, int need) { return is(c, "Weapon Handling") ? Math.max(0, need - 2) : need; }

    /** A body that lives: no robot, no vehicle, no swarm. */
    static boolean living(Battle.Target t) { return t != null && !t.machine && !t.cloud && t.wheels == null; }

    static boolean mechanical(Battle.Target t) { return t != null && (t.machine || t.wheels != null); }

    static void toHit(Battle.State s, Character c, Battle.Weapon w, boolean aimed, boolean bodyPart, Battle.Target t, Combat.Shot sh) { toHit(s, c, w, !w.twoHanded, aimed, bodyPart, t, sh); }

    /** The to-hit terms of his perks and traits, by name; {@code single}: the weapon in one hand. */
    static void toHit(Battle.State s, Character c, Battle.Weapon w, boolean single, boolean aimed, boolean bodyPart, Battle.Target t, Combat.Shot sh) {
        Map<String, Integer> x = sh.extra;
        boolean hands = w.skill.equals("Unarmed");
        if (is(c, "Grease Monkey") && mechanical(t)) x.put("Grease Monkey", 15);
        if (is(c, "Living Anatomy") && aimed && bodyPart && living(t)) x.put("Living Anatomy", 15);
        if (is(c, "Drunken Master") && w.melee() && drunk(c)) x.put("Drunken Master", 20);
        if (c.has("One Hander") && !hands) x.put("One Hander", single ? 20 : -40);   // the 286th: by how it is held
        if (c.has("Good Natured")) x.put("Good Natured", -10);
        if (c.has("Way of the Squeezins") && !w.melee() && drunk(c)) x.put("drunk", -15);
        if (c.has("Two-Pump Chump") && s.ownTurns > 0) x.put("Two-Pump Chump", s.ownTurns <= 2 ? 25 : -15);
        if (c.has("Psychopath")) x.put("Psychopath", -10 + 4 * s.streak);
        if (is(c, "Sniper") && !w.melee()) sh.noRange = true;
    }

    /** His crit chance beyond Luck and Sneak, in %. */
    static double crit(Battle.State s, Character c, Battle.Weapon w) {
        return c.other("crit") + (w != null && w.melee() && c.hasPerk("Predator") ? PREDATOR : 0) + (c.has("Psychopath") ? -5 + 2 * s.streak : 0);
    }

    /** TODO 44: the beast's *Predator*, a crit in the hundred; the plant's *Deep Roots*, its DT while it stands where its turn began, or rooted. */
    static final int PREDATOR = 10, ROOTS_DT = 2;

    static int roots(Character c, Battle.State s, org.bukkit.Location at) {
        return c.hasPerk("Deep Roots") && (Bodies.rooted(c) || s != null && s.turnAt != null && s.turnAt.getWorld().equals(at.getWorld()) && s.turnAt.distance(at) < 0.8) ? ROOTS_DT : 0;
    }

    /** ... and what multiplies it: *Varangian Blood* in its fury. */
    static double critTimes(Battle.State s) { return s.varangian > 2 ? 2 : 1; }

    /** The crit table's own terms: *Better Criticals* +20, *Heavy Handed* −30 with a blow. */
    static int better(Character c, boolean melee) { return (is(c, "Better Criticals") ? 20 : 0) - (melee && c.has("Heavy Handed") ? 30 : 0); }

    /** The roll after the perks and the luck: *Slayer* (every blow that lands is a crit), Lucky Crit, Mega Crit. */
    static Combat.Roll lucky(Character c, Combat.Roll r, boolean melee, IntSupplier d100, StringBuilder log) {
        if (!r.hit()) {
            if (r.d100() >= 100 || r.chance() <= 0 || !breaks(c)) return r;   // a 100 always misses
            log.append(r.critFail() ? " LUCKY BREAK: only a miss." : " LUCKY BREAK: a hit after all.");
            return new Combat.Roll(r.chance(), r.d100(), r.delta(), !r.critFail(), false, false, 0, r.critChance());
        }
        if (!r.crit()) {
            boolean slayer = melee && is(c, "Slayer"), luck = !slayer && proc(c, CRIT);
            if (!slayer && !luck) return r;
            log.append(slayer ? " Slayer." : " LUCKY CRIT.");
            r = new Combat.Roll(r.chance(), r.d100(), r.delta(), true, true, false, degree(d100.getAsInt() + better(c, melee)), r.critChance());
        }
        if (r.degree() < 6 && proc(c, MEGA)) { log.append(" MEGA CRIT: a degree better."); r = new Combat.Roll(r.chance(), r.d100(), r.delta(), true, true, false, r.degree() + 1, r.critChance()); }
        return r;
    }

    /** Fallout 2's crit degrees by the third d100 ({@link Combat#roll}). */
    static int degree(int r) { return r <= 20 ? 1 : r <= 45 ? 2 : r <= 70 ? 3 : r <= 90 ? 4 : r <= 100 ? 5 : 6; }

    /** Added to each round's or blow's harm, before the armour. */
    static int flat(Character c, Battle.Weapon w) {
        return (w.melee() ? (is(c, "Bonus HtH Damage") ? 4 : 0) + (c.has("Heavy Handed") ? 4 : 0) : !w.thrown && w.maxDmg > 0 && is(c, "Bonus Ranged Damage") ? 4 : 0);
    }

    /** *Living Anatomy*: +5 a hit against the living, once an attack, past the armour (as Fallout 2 adds it). */
    static int anatomy(Character c, Battle.Target t, int total) { return total > 0 && is(c, "Living Anatomy") && living(t) ? 5 : 0; }

    /** What multiplies his weapon's harm; {@code why} gets each one's name. {@code unseen}: he sneaks and this one has not noticed him. */
    static double factor(Character c, Battle.Weapon w, Battle.Target t, boolean unseen, List<String> why) {
        double f = body(c, t, why);
        if (w.melee() && c.has("Way of the Squeezins") && drunk(c)) f *= say(why, "drunk", 1.25);
        if (unseen && is(c, "Silent Death")) f *= say(why, "Silent Death", 2);
        if (is(c, "Overclock") && (w.skill.equals("Energy Weapons") || w.skill.equals("Techno Weapons"))) f *= say(why, "Overclock", 1.25);
        if (Combat.fireWeapon(w.damageType)) f *= fire(c, why);
        if (w.thrown && is(c, "Heave Ho!")) f *= say(why, "Heave Ho!", 1.25);
        return f;
    }

    private static double say(List<String> why, String name, double v) { if (why != null) why.add(name); return v; }

    /** Whatever he strikes with. */
    private static double body(Character c, Battle.Target t, List<String> why) {
        double f = 1;
        if (c.has("Finesse")) f *= say(why, "Finesse", 0.75);
        if (c.has("Sadomasochist")) f *= say(why, "Sadomasochist", 1.33);
        if (c.has("Hot Blooded") && under(c, HURT)) f *= say(why, "Hot Blooded", 1.15);
        if (is(c, "Grease Monkey") && mechanical(t)) f *= say(why, "Grease Monkey", 1.15);
        if (c.has("Opportunist") && t != null) f *= say(why, "Opportunist", t.hp < 0.3 * t.hpMax ? 1.5 : 0.75);
        return f;
    }

    private static double fire(Character c, List<String> why) {
        return (is(c, "Pyromaniac") ? say(why, "Pyromaniac", 1.25) : 1) * (c.has("Firebug") ? say(why, "Firebug", 1.25) : 1);
    }

    /** A blast of his: a grenade, a rocket, a mine, a charge; {@code thrown} by his arm, {@code fire} a flame and no blast. */
    static double blast(Character c, boolean fire, boolean thrown) {
        if (c == null) return 1;
        double f = (c.has("Finesse") ? 0.75 : 1) * (c.has("Sadomasochist") ? 1.33 : 1) * (thrown && c.hasPerk("Heave Ho!") ? 1.25 : 1);
        return f * (fire ? fire(c, null) : (c.hasPerk("Demolition Expert") ? 1.5 : 1) * (c.has("Firebug") ? 1.25 : 1));
    }

    /** *Firebug*: 15 % that he catches fire himself with what burns or bursts. */
    static boolean burnsHimself(Character c, Random rnd) { return c != null && c.has("Firebug") && rnd.nextInt(100) < 15; }

    /** Whoever cannot fight any more on the other side: what a kill is counted by. */
    static int down(Battle.State s) {
        int n = 0;
        for (Battle.Target t : s.targets.values()) if (!t.ally && t.wheels == null && (t.dead || t.dying())) n++;
        return n;
    }

    /** After an attack of his: the streak, and what a kill gives back (*Grim Reaper's Sprint* 2 AP, *Serial Killer* 3, each once a turn). */
    static String after(Battle.State s, Character c, int before, boolean hit) {
        s.streak = hit ? s.streak + 1 : 0;
        if (down(s) <= before) return "";
        Laurels.killed(c, down(s) - before);
        int back = 0;
        if (is(c, "Grim Reaper's Sprint") && !s.reaped) { s.reaped = true; back += 2; }
        if (c.has("Serial Killer") && !s.killed) { s.killed = true; back += 3; }
        if (back == 0) return "";
        s.ap += back;
        s.apAtAnchor += back;
        return " The kill gives you " + back + " AP.";
    }

    // ------------------------------------------------------------------ an attack on him
    /** Their roll at him, after his luck: a crit rerolled (*Dead Man's Hand*, once a battle), a hit that misses, a crit that is a plain hit. */
    static Combat.Roll against(Battle.State s, Character c, Combat.Roll r, IntSupplier again, StringBuilder log) {
        s.against = r.chance();
        if (Combat.sure) return r;   // the 237th: the GM's word stands
        if (r.crit() && is(c, "Dead Man's Hand") && !s.handUsed) {
            s.handUsed = true;
            int d = again.getAsInt();
            boolean hit = d <= r.chance() && d < 100;
            log.append(" DEAD MAN'S HAND: the crit is rolled again (").append(d).append(hit ? ": a hit)." : ": a miss).");
            r = new Combat.Roll(r.chance(), d, r.chance() - d, hit, false, false, 0, 0);
        }
        if (r.hit() && proc(c, EVADE)) { log.append(" LUCKY EVADE: it misses you."); return new Combat.Roll(r.chance(), r.d100(), r.delta(), false, false, false, 0, 0); }
        if (!r.crit()) return r;
        String how = proc(c, RESIST) ? " LUCKY: the crit is a plain hit." : c.has("Circus Freak") && dice.getAsInt() <= 25 ? " Circus Freak: the crit is a plain hit." : null;
        if (how == null && c.has("Fainting Goat") && dice.getAsInt() <= 35) {
            how = " Fainting Goat: a plain hit, and you faint: down, your next turn lost.";
            s.faints = true;
        }
        if (how == null) return r;
        log.append(how);
        return new Combat.Roll(r.chance(), r.d100(), r.delta(), true, false, false, 0, r.critChance());
    }

    /** The harm that reaches him: *Sadomasochist* a third more. */
    static int taken(Character c, int dmg) { return dmg > 0 && c.has("Sadomasochist") ? (int) Math.round(dmg * 1.33) : dmg; }

    /** A blow that would end him, rolled again (*Dead Man's Hand*, once a battle): true = it misses. */
    static boolean cheats(Battle.State s, Character c, int dmg, boolean dies, IntSupplier d100) {
        if (s == null || s.handUsed || !is(c, "Dead Man's Hand")) return false;
        if (!dies && c.hp - dmg >= Rules.deathFloor(c.attrs(false))) return false;
        s.handUsed = true;
        return d100.getAsInt() > (s.against > 0 ? s.against : 50);
    }

    /** *Ghost*: nobody sees him beyond 10 blocks in the dark, moving or not (a shot still is heard). */
    static boolean ghost(Character c, double d, int light, boolean loud) { return is(c, "Ghost") && d > 10 && light <= 6 && !loud; }

    /** What *Awareness* tells of the one he aims at, beyond the HP everybody sees. */
    static String aware(Character c, Battle.Target t) {
        if (!is(c, "Awareness") || t == null || t.wheels != null) return "";
        String gun = t.melee || t.gun == null ? "its " + (t.attack == null || t.attack.isEmpty() ? "blows" : t.attack) + " " + t.minDmg + "-" + t.maxDmg
                : t.gun.name + (t.gun.melee() ? "" : " " + t.ammo + "+" + t.reserve);
        return " · DT " + t.dt + " DR " + Math.round(t.dr * 100) + " % · " + gun;
    }

    // ------------------------------------------------------------------ nerve
    /** How hard it is to overawe one: the law of taming and hacking, by how strong it is (its kill XP). */
    static int nerve(Battle.Target t) { return Rules.tameNeed(Math.max(10, Battle.xpOf(t))); }

    /** Its level beside a player's [mine, EXAMPLE]: 25 of its kill XP a level (a raider 5). */
    static int levelOf(Battle.Target t) { return (int) Math.max(1, Math.round(Battle.xpOf(t) / 25.0)); }

    /** *Presence*: one of a lower level must pass morale before it attacks him first (its nerve on a d100); true = it holds this turn. */
    static boolean holdsBack(Character c, Battle.Target t, IntSupplier d100) {
        if (!is(c, "Presence") || t.machine || t.swarm > 0 || t.touched || t.dared || levelOf(t) >= c.level) return false;
        if (d100.getAsInt() > nerve(t)) return true;
        t.dared = true;
        return false;
    }

    static final int WORD_AP = 4;

    /** Whom *Silver Tongue* may talk to: people who still fight. */
    static List<Battle.Target> listeners(Battle.State s) {
        List<Battle.Target> l = new ArrayList<>();
        if (s != null && s.fight != null) for (Battle.Target t : s.fight.targets.values())
            if (!t.ally && !t.machine && !t.outOfIt() && t.wheels == null && t.foe != null && Loot.PEOPLE.contains(t.foe)) l.add(t);
        return l;
    }

    /** What it takes: the hardest nerve among them, 5 a further one of them, less 20 once half of them are down. */
    static int wordNeed(Battle.State s) {
        int top = 0, up = 0, all = 0;
        for (Battle.Target t : s.fight.targets.values()) if (!t.ally && t.wheels == null && t.foe != null && Loot.PEOPLE.contains(t.foe)) all++;
        for (Battle.Target t : listeners(s)) { top = Math.max(top, nerve(t)); up++; }
        return Math.max(10, top + 5 * Math.max(0, up - 1) - (2 * up <= all && all > 1 ? 20 : 0));
    }

    /**
     * *Silver Tongue*: a fight talked down in the middle of it, a boss's too; once a turn, {@value #WORD_AP} AP: Rhetorics at the need sure, below it a roll (RULED 11-29).
     * They give up when half of them are down, else they go their way: their full kill XP as for a talk.
     */
    static String word(Battle b, Player p) {
        Battle.State s = b.state(p);
        if (s == null || s.fight == null || s.fight.over) return "! only in a fight";
        if (s.enemyTurn) return "! not your turn";
        Character c = b.pl.character(p);
        if (!is(c, "Silver Tongue")) return "! you have no silver tongue";
        if (c.has("Asshole")) return "! nobody was ever persuaded by you";
        List<Battle.Target> all = listeners(s);
        if (all.isEmpty()) return "! nobody here to talk to";
        if (s.spokenRound == s.fight.round) return "! once a turn: let it sink in";
        int need = wordNeed(s), sk = (int) Math.round(c.skill("Rhetorics"));
        boolean give = 2 * all.size() <= s.fight.targets.values().stream().filter(t -> !t.ally && t.wheels == null && t.foe != null && Loot.PEOPLE.contains(t.foe)).count();
        if (!b.pay(p, s, c, WORD_AP, "your word")) return "! not enough AP (" + WORD_AP + ")";
        s.spokenRound = s.fight.round;
        double ch = Rules.criticalChance(sk, need);
        int d = Rules.sure(ch) ? 0 : b.d100.getAsInt();
        if (d > ch && !breaks(c)) return "Rhetorics " + sk + " against " + need + " (d100 " + d + " vs " + Math.round(ch) + " %): they do not listen.";
        List<Long> xps = new ArrayList<>();
        for (Map.Entry<UUID, Battle.Target> e : new ArrayList<>(s.fight.targets.entrySet())) {
            Battle.Target t = e.getValue();
            if (!all.contains(t)) continue;
            xps.add(Battle.xpOf(t));
            t.paid = true;
            Entity x = b.pl.getServer().getEntity(e.getKey());
            if (give) { t.gaveUp = true; if (x instanceof LivingEntity le) b.label(le, t); }
            else { t.escaped = true; if (x != null) x.remove(); }
        }
        List<Player> team = new ArrayList<>();
        for (UUID u : s.fight.members) { Player q = b.pl.getServer().getPlayer(u); if (q != null) team.add(q); }
        String r = b.pl.roster == null || team.isEmpty() ? "" : b.pl.roster.killAward(team, xps, "talked down in the fight");
        b.tell(s.fight, p.getName() + (give ? " talks them into giving up: weapons down, hands up. " : " talks them down: they back off and go their way. ") + r, NamedTextColor.GREEN);
        b.checkOver(p, s, c);
        return "They listen (Rhetorics " + sk + " against " + need + ").";
    }

    // ------------------------------------------------------------------ once a session
    /** Whether one of these may be used again now: {@code n} a session (the GM's count of evenings). */
    /** How often he has done it that day (his own day, or another clock's); and once more. */
    static int today(Character c, String what, long day) { return c.featUses.getOrDefault(what + "@day" + day, 0); }
    static void useToday(Character c, String what, long day) {
        c.featUses.keySet().removeIf(k -> k.startsWith(what + "@day") && !k.endsWith("@day" + day));
        c.featUses.merge(what + "@day" + day, 1, Integer::sum);
    }

    static boolean onceASession(Character c, String what, int n) { return c.featUses.getOrDefault(what + "@" + Achievements.sessions.count, 0) < n; }

    static void use(Character c, String what) {
        c.featUses.keySet().removeIf(k -> k.matches(".*@\\d+") && !k.endsWith("@" + Achievements.sessions.count));
        c.featUses.merge(what + "@" + Achievements.sessions.count, 1, Integer::sum);
    }

    static final String STRANGER = "Mysterious Stranger";

    /** *Mysterious Stranger*: in a real fight, once he is under half his HP [the moment mine], a friend nobody knows. For Arag twice a session, with a gift (Marek). */
    static void stranger(Battle b, Player p, Battle.State s, Character c) {
        if (!is(c, STRANGER) || s.fight == null || s.fight.demo || s.fight.over || !under(c, HURT)) return;
        boolean his = "Arag".equals(Achievements.holder(c));
        if (!onceASession(c, STRANGER, his ? 2 : 1)) return;
        Arena.Foe foe = Arena.FOES.get("patrol");
        if (foe == null) return;
        use(c, STRANGER);
        LivingEntity e = Arena.spawn(p.getWorld(), foe, PlayerDrones.beside(p, 8), STRANGER);
        Battle.Target t = Arena.target(foe, STRANGER, b.rnd, STRANGER_SKILL);
        t.ally = t.paid = true;
        t.group = Npcs.group(Npcs.Side.PARTY);
        t.field = s.fight.field;
        s.fight.dummies.add(e.getUniqueId());
        s.fight.targets.put(e.getUniqueId(), t);
        b.label(e, t);
        b.tell(s.fight, "Somebody in a long coat steps out beside " + p.getName() + ", nods, and starts shooting. Nobody knows this face.", NamedTextColor.GOLD);
        if (his) Menus.tellGm("Mysterious Stranger: he brings " + c.name + " a gift after the fight (yours to pick).");
    }

    /** The stranger's skill: a master's [mine, EXAMPLE]. */
    static final int STRANGER_SKILL = 120;

    // ------------------------------------------------------------------ away from the fight
    /** *Pathfinder*: the whole team's world-map travel takes a quarter less time. */
    static double pace(List<Character> cs) { return (cs.stream().anyMatch(c -> !c.dead && is(c, "Pathfinder")) ? 1 / 0.75 : 1) * Laurels.pace(cs); }

    /** Stealing and picking a lock: *Master Thief* +50 (+20 until the 213th). */
    static double fingers(Character c) { return is(c, "Master Thief") ? 50 : 0; }

    /** *Sapper* (the 214th): any trap laid, and any taken apart, for this many AP. */
    static final int SAPPER = 2;

    static int apartAp(Character c) { return is(c, "Sapper") ? SAPPER : Snares.DISARM_AP; }

    /** Setting a trap: a charge in half the AP with *Demolition Expert*, any at all for {@value #SAPPER} with *Sapper*. */
    static int setAp(Character c, Data.TrapDef d) { return is(c, "Sapper") ? Math.min(SAPPER, d.ap()) : is(c, "Demolition Expert") && (d.effect().equals("blast") || d.effect().equals("cone") || d.effect().equals("charge")) ? Math.max(1, (d.ap() + 1) / 2) : d.ap(); }

    /** *Animal Friend*: a wild animal leaves him alone until the party has touched it. */
    static boolean spares(Character c, Battle.Target t) { return is(c, "Animal Friend") && !t.touched && !t.ally && t.foe != null && Taming.tamable(t.foe); }

    static boolean any(List<Character> cs, String perk) { return cs.stream().anyMatch(c -> !c.dead && is(c, perk)); }

    /** Fuller words for the pick: what is asked for, and what the GM still plays. */
    static final Map<String, String> GM = Map.of(
            "Fixer", "Actions: you name the thing, the next trader has it",
            "Mutate!", "Actions: you pick the trait that goes and the one that comes",
            "Silver Tongue", "in a fight: Q, Talk them down",
            "Field Surgeon", "in a fight: Q, Help another",
            "Light Step", "round their camps, on the fronts, on the march",
            "Mysterious Stranger", "in a fight, once you are under half your HP");

    // ------------------------------------------------------------------ people
    /** Who speaks for them today, for *Sex Appeal*: a woman or a man, the same all day [the coin mine]. */
    static boolean woman(String kind, int day) { return new Random(31L * day + kind.hashCode()).nextBoolean(); }

    /** *Sex Appeal*: +2 Charisma with the other sex, -2 with the same: 5 Rhetorics a point ({@link Rules#SKILLS}). */
    static int appeal(Character c, String kind) { return c == null || !c.has("Sex Appeal") ? 0 : woman(kind, c.day()) != c.female ? 10 : -10; }

    // ------------------------------------------------------------------ the land
    /** *Scout*: what this land holds and the nearest settlement, without a search; "" with none in the party. */
    static String scout(List<Character> cs) {
        if (!any(cs, "Scout") || Travel.map == null || Double.isNaN(Travel.pi)) return "";
        WorldMap.Place n = Travel.map.nearest(Travel.pi, Travel.pj);
        double di = n.i() + 0.5 - Travel.pi, dj = n.j() + 0.5 - Travel.pj;
        int[] c = Travel.cell(Travel.pi, Travel.pj);
        double[] g = Forage.ground(Travel.map, c[0], c[1]);
        List<String> l = new ArrayList<>();
        for (int k = 0; k < g.length; k++) if (g[k] > 0) l.add(Forage.CATCHES.get(k).name().toLowerCase(java.util.Locale.ROOT));
        return "Your Scout: " + n.name() + " lies " + Txt.f(Math.round(Travel.map.km(Travel.pi, Travel.pj, n.i() + 0.5, n.j() + 0.5) * 10) / 10.0) + " km " + Talks.compass(-di * Travel.map.ey, dj * Travel.map.ex)
                + " of here. This land has: " + (l.isEmpty() ? "nothing" : String.join(", ", l)) + ".";
    }

    // ------------------------------------------------------------------ the base
    /** *Reverse Engineer*: things taken apart in the Mess Chest: the best part's first open card gets a find and the inspiration, one card a time [that mine]. */
    static String reverse(FalloutakPlugin pl, Player p, java.util.Collection<String> parts) {
        if (parts.isEmpty() || !is(pl.character(p), "Reverse Engineer")) return "";
        List<String> best = new ArrayList<>(parts);
        best.sort((a, b) -> Integer.parseInt(b.substring(b.indexOf('|') + 1)) - Integer.parseInt(a.substring(a.indexOf('|') + 1)));
        for (String t : best) {
            String type = t.substring(0, t.indexOf('|'));
            int tier = Integer.parseInt(t.substring(t.indexOf('|') + 1));
            for (Research.Card c : Research.CARDS.values()) {
                Production.Recipe r = c.parked || Research.done(pl.production, c) ? null : c.target();
                Research.Project q = pl.production.research.get(c.id);
                if (r == null || q != null && q.find >= Research.RULES.find || r.makes.stream().noneMatch(m -> m.type.equals(type) && m.tier == tier)) continue;
                String s = Research.find(pl.production, c, 0, true, pl.workforce());
                pl.production.save();
                return s;
            }
        }
        return "";
    }

    // ------------------------------------------------------------------ the menus
    /** *Second Wind* (Athletics 150, the 213th: *"lets add something better for 150 gate"*): once a battle, in his own turn, his AP are full again and his Pain is gone. */
    static String wind(Battle b, Player p) {
        Battle.State s = b.state(p);
        if (s == null || s.fight == null) return "! no fight";
        Character c = b.pl.character(p);
        if (!is(c, "Second Wind") || s.winded) return "! you have had your second wind";
        if (s.enemyTurn) return "! their turn: wait";
        int more = c.apMax() - (int) Math.floor(s.ap);
        if (more <= 0) return "! your AP are full: spend them first";
        s.winded = true;
        s.ap += more;
        s.apAtAnchor += more;
        c.survival.put(Rules.Stat.PAIN, 0.0);
        b.show(p, s, c, "Second Wind: +" + more + " AP");
        return "Second Wind: +" + more + " AP, and nothing hurts.";
    }

    // ------------------------------------------------------------------ the 214th's eight
    /** *Radio Ham*: his link radio's reach, how far he hears who is on the air (km), what a false order takes of their next turn. */
    static final double HAM = 2, HEARS_KM = 6;

    /** *Getaway Driver*: what is left of the harm his vehicle takes under him: half of it at the perk's gate, none at {@link Driving#MASTER} (his word: *"could go even to zero at max Pilot"*). */
    static double getaway(Character c) {
        if (!is(c, "Getaway Driver")) return 1;
        return Math.max(0, Math.min(0.5, 0.5 * (Driving.MASTER - c.skill("Pilot")) / (Driving.MASTER - 75)));
    }

    /** ... and how far behind him a pursuer has lost him. */
    static int lostAt(Character c) { return is(c, "Getaway Driver") ? Driving.CATCH / 2 : Driving.CATCH; }

    /** *Snatcher*: a choke, a blow to subdue for half the AP. */
    static int gentle(Character c, int ap) { return is(c, "Snatcher") ? Math.max(1, (ap + 1) / 2) : ap; }

    /** *One Eye Open*: somebody of them is never caught unready, and nobody beside him. */
    static boolean awake(List<Character> cs) { return any(cs, "One Eye Open"); }

    /** *Grey Eminence*: one of the players' characters who holds the threads (a test sets it). */
    static java.util.function.BooleanSupplier grey = () -> Menus.pl != null && Menus.pl.characters.values().stream().anyMatch(c -> !c.dead && is(c, "Grey Eminence"));

    /** *Radio Ham*, once a battle: a false order on their own channel: whoever of them has a radio loses half his AP next turn. */
    static String falseOrder(Battle b, Player p) {
        Battle.State s = b.state(p);
        if (s == null || s.fight == null) return "! no fight";
        Character c = b.pl.character(p);
        if (!is(c, "Radio Ham") || s.hammed) return "! they know your voice by now";
        if (s.enemyTurn) return "! their turn: wait";
        int n = 0;
        for (Battle.Target t : s.fight.targets.values()) if (t.radio && !t.ally && t.inFight()) { t.apLoss = Math.max(t.apLoss, (Rules.ap(t.a) + 1) / 2); n++; }
        if (n == 0) return "! nobody here has a radio";
        s.hammed = true;
        b.tell(s.fight, p.getName() + " on their own channel, in their own officer's voice: \"Hold. Hold where you are.\" " + n + (n == 1 ? " of them loses" : " of them lose") + " half the next turn.", NamedTextColor.GOLD);
        return "False order: " + n + " heard it, half their AP next turn.";
    }

    static void fightButtons(Player p, Battle b, Battle.State s, List<Ui.Btn> l) {
        Character c = b.pl.character(p);
        if (is(c, "Radio Ham") && s.fight != null && !s.hammed && !s.enemyTurn && s.fight.targets.values().stream().anyMatch(t -> t.radio && !t.ally && t.inFight()))
            l.add(Menus.btn("A false order on their channel", "once a battle, no AP: everybody of theirs with a radio loses half his next turn's AP", x -> { Menus.say(x, falseOrder(b, x)); Menus.fightActions(x); }));
        if (is(c, "Second Wind") && s.fight != null && !s.winded && !s.enemyTurn)
            l.add(Menus.btn("Second Wind", "once a battle: all " + c.apMax() + " AP back now, and your Pain is gone", x -> { Menus.say(x, wind(b, x)); Menus.fightActions(x); }));
        if (!is(c, "Silver Tongue") || listeners(s).isEmpty()) return;
        int need = wordNeed(s), sk = (int) Math.round(c.skill("Rhetorics"));
        double ch = Rules.criticalChance(sk, need);
        l.add(Menus.btn("Talk them down", WORD_AP + " AP, once a turn: Rhetorics " + sk + " against " + need + (Rules.sure(ch) ? " (you can)" : " (a roll at " + Math.round(ch) + " %)")
                + "; they give up or go their way", x -> { Menus.say(x, word(b, x)); Menus.fightActions(x); }));
    }

    static void buttons(Player p, Character c, List<Ui.Btn> b) {
        if (is(c, "Fixer")) {
            if (!c.wanted.isEmpty()) b.add(Menus.btn("Fixer: " + Talks.name(c.wanted) + " is on its way", "the next trader you meet has it", Menus::actions));
            else if (onceASession(c, "Fixer", 1)) b.add(Menus.btn("Fixer: have something found", "once a session: anything that exists in the region; the next trader you meet has it, at his price", Feats::wish));
        }
        if (is(c, "Mutate!") && !c.featUses.containsKey("Mutate!")) b.add(Menus.btn("Mutate!", "one of your traits goes, another comes; once", Feats::mutate));
    }

    /** What a Fixer can be asked for: the chems, every design and piece the catalogue knows. */
    static List<String> wishes() {
        List<String> l = new ArrayList<>();
        for (String x : Menus.allItems()) if (x.startsWith("chem:") || x.startsWith("armour:")) l.add(x);
        for (Production.Design d : Production.DESIGNS.values()) l.add(Items.madeId(d));
        l.removeIf(x -> Talks.worth(x) <= 0);
        return l;
    }

    static void wish(Player p) {
        Menus.pick(p, "Your Fixer", "What should be found? Anything that exists in the region; the next trader you meet has one.", wishes(), Talks::name, x -> "worth about " + Talks.worth(x), (x, id) -> {
            Character c = Menus.pl.character(x);
            if (!onceASession(c, "Fixer", 1)) { Menus.say(x, "! once a session"); return; }
            use(c, "Fixer");
            c.wanted = id;
            Menus.say(x, "Your Fixer nods: " + Talks.name(id) + ". The next trader you meet will have it.");
            Menus.tellGm("Fixer: " + c.name + " wants " + Talks.name(id));
        }, Menus::actions);
    }

    /** *Mutate!* (Marek: *good; as a perk it reaches people without mods or therapies*): the trait that goes, then the one that comes. */
    static void mutate(Player p) {
        Character c = Menus.pl.character(p);
        List<String> mine = new ArrayList<>();
        for (Character.Feat f : c.traits) mine.add(f.name());
        if (mine.isEmpty()) { Menus.say(p, "! you have no trait to swap"); return; }
        Menus.pick(p, "Mutate!: which trait goes?", "Once, and for good.", mine, n -> n, n -> { Data.Trait t = Data.TRAITS.get(n); return t == null ? "" : t.bonus() + "; " + t.drawback(); }, (x, out) -> {
            List<String> l = new ArrayList<>();
            for (Data.Trait t : Data.TRAITS.values()) if (t.status().equals("in") && !mine.contains(t.name()) && !c.tpl().forbiddenTraits().contains(t.name())) l.add(t.name());
            Menus.pick(x, "Mutate!: what comes for " + out + "?", "", l, n -> n, n -> { Data.Trait t = Data.TRAITS.get(n); return t.bonus() + "; " + t.drawback(); },
                    (y, in) -> { Menus.say(y, swap(c, out, in)); Menus.actions(y); }, Feats::mutate);
        }, Menus::actions);
    }

    static String swap(Character c, String out, String in) {
        Data.Trait t = Data.TRAITS.get(in);
        if (t == null || !is(c, "Mutate!") || c.featUses.containsKey("Mutate!") || !c.traits.removeIf(f -> f.name().equals(out))) return "! nothing to swap";
        c.featUses.put("Mutate!", 1);
        c.effects.removeIf(e -> e.slot().equals("trait:" + out));
        c.traits.add(new Character.Feat(t.name(), "trait (" + t.from() + ")", t.bonus() + "; " + t.drawback()));
        if (t.hasNumbers()) c.effects.add(new Character.Effect(t.name(), "trait", "trait:" + t.name(), true, t.mods().clone(), new LinkedHashMap<>(t.other()), 0, null, 100));
        return out + " is gone; " + in + ": " + t.bonus() + "; " + t.drawback() + ".";
    }

    static void news(Player p, String text) { if (!text.isEmpty()) Log.send(p, Component.text(text.trim(), NamedTextColor.GOLD)); }
}
