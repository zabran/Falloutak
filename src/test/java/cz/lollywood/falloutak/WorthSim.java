package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.function.IntSupplier;

/**
 * THE FIGHTING VALUE OF WEAPONS AND ARMOUR (Marek 12-14, 47th: *"use the mode with biggest average damage or better just use the
 * militery equations ... they compare against average enemy, whereas we have quite a variance ... use it to get the E values"* ·
 * *"104 - yes, with E military value calculated from avarage of the simulations."*). Not a test: it runs only when
 * FALLOUTAK_SIM_WORTH names the JSON file to write (the Lore's worth tool reads it), and writes its table beside it (.md).
 *
 * Each fighter of a panel ({@link #FIGHTERS}: five builds, skill 75 in the weapon's skill) fights a target or a group of three through the
 * battle's own rules ({@link Combat}: the chance to hit with distance, light, stance and the aimed part; the roll and its crits; the
 * burst's spray over the group; DT and DR by the part hit; the blast on everyone within its reach; reloads, black powder's fouling, a
 * flint's misfires, a fusion gun's heat; the AP a turn leaves carried into the next, at most his max again, as the battle's `turnAp`:
 * 165; a weapon heavier than him at its penalty, his own Strength in the blow: the 101st) until all are down or 30 turns pass. In each situation he uses the mode (single, burst, aimed
 * at the head or the eyes, swing, thrust) that kills fastest there. A weapon's E = 1 / the time a kill takes, averaged over the
 * panel of targets and situations by their weights (the variance is in the average: a pistol that cannot get through power armour
 * pays for it there). An armour's D = how much longer the world's weapons take to kill its wearer than an unarmoured man; its O = the
 * wearer's own kill rate with the reference rifle at the AP his armour's class leaves him. The panel's and the situations' weights
 * are MINE [EXAMPLE].
 */
@EnabledIfEnvironmentVariable(named = "FALLOUTAK_SIM_WORTH", matches = ".+")
class WorthSim extends MockGame {

    static final int SKILL = 75, CAP = 30, PRE = Integer.parseInt(System.getenv().getOrDefault("FALLOUTAK_SIM_PRE", "10")),
            RUNS = Integer.parseInt(System.getenv().getOrDefault("FALLOUTAK_SIM_RUNS", "24"));
    /** The 101st (Marek 12-17: *"use set of reasonable fighters (different combination of meaningfull attributes etc.) - each will get
     *  different results with weapons+armor based on stats"*): five builds on the game's 40 attribute points (`02-CHARACTER` §1), skill
     *  75 each, equal weights [the builds mine, EXAMPLE]. Every weapon, armour and shield is measured by each in his own S P E C I A L (his
     *  Strength's blow and reach, a weapon or shield too heavy for him with the battle's penalty; his Perception, his AP, his Luck) and
     *  averaged: E = the panel's weighted mean. S P E C I A L; AP 5 + A / 2. */
    record Fighter(String name, int[] a, double w, int skill) {}
    /** 168 (Marek 12-18, the 104th: *"168 - yes."*): a civilian beside the five trained (40 points, skill 40), so a weapon's
     *  accuracy counts for the untrained (*"civilians should be better with [crossbows]"*) [the build mine, EXAMPLE]. */
    static final List<Fighter> FIGHTERS = List.of(
            new Fighter("balanced", new int[]{6, 6, 6, 5, 5, 6, 6}, 1, SKILL), new Fighter("brawler", new int[]{8, 5, 7, 3, 4, 7, 6}, 1, SKILL),
            new Fighter("marksman", new int[]{5, 8, 5, 4, 6, 6, 6}, 1, SKILL), new Fighter("heavy", new int[]{9, 5, 8, 3, 4, 5, 6}, 1, SKILL),
            new Fighter("agile", new int[]{4, 7, 5, 4, 6, 8, 6}, 1, SKILL), new Fighter("civilian", new int[]{5, 6, 6, 6, 6, 6, 5}, 1, 40));
    /** The fighter measured now (the panel's loops set it, {@link #as}). */
    int[] ME = FIGHTERS.get(0).a();
    String fighter = FIGHTERS.get(0).name();
    int skill = SKILL;
    /** A3 (the 148th, Marek 12-20: *"test in fight scenerios the negative effects of various negative states"*): a bad state's S P E C I A L
     *  deltas on the man measured: {@code meState} on the panel's own fighter (his kill rate, O), {@code targetState} on the man the
     *  world's weapons are fired at (D: his HP by S and E less the stage's own, {@code targetHp} = {HP Max, HP taken once}; his AC by his
     *  Agility). */
    int[] meState, targetState;
    int[] targetHp = new int[2];
    /** The 149th (*"The gas filter - that is another state to be tested"*): a gas's own to-hit and AP on the shooter in it (riot gas). */
    int meHit, meAp;

    void as(Fighter f) { ME = meState == null ? f.a() : shifted(f.a(), meState); fighter = f.name(); skill = f.skill(); }

    static int[] shifted(int[] a, int[] d) {
        int[] o = a.clone();
        for (int i = 0; i < o.length; i++) o[i] = Math.max(1, o[i] + d[i]);
        return o;
    }

    /** A3: the states measured, each chain in its order (a stage's HP taken once adds up along its chain). */
    static final List<String> STATES = List.of("Minor Hypothermia", "Advanced Hypothermia", "Critical Hypothermia", "Deadly Hypothermia",
            "Minor Hyperthermia", "Advanced Hyperthermia", "Critical Hyperthermia", "Deadly Hyperthermia",
            "Minor Radiation Poisoning", "Advanced Radiation Poisoning", "Critical Radiation Poisoning", "Deadly Radiation Poisoning",
            "Fatal Radiation Poisoning", "Minor Poisoning", "Advanced Poisoning", "Critical Poisoning", "Deadly Poisoning", "Fatal Poisoning",
            "In riot gas");
    /** A state that is a gas's own (`Rules.GASES`: its P, to-hit and AP while inside, unprotected), by its state's name. */
    static final Map<String, String> GAS_STATES = Map.of("In riot gas", "riot gas");

    /** 168 (Marek 12-18: *"could the simulation get optimized or sped up a bit?"*): the fighters run at once, each on his own worker
     *  (a copy of this sim's set-up: the stack, the guns carried, the load, the shields), its draws seeded in turn from this one's so a
     *  run repeats itself, its outfits its own stream ({@code Arena.OUTFITS} is one for all). */
    Random outfits = Arena.OUTFITS;
    final Map<String, WorthSim> workers = new LinkedHashMap<>();
    static final java.util.concurrent.ExecutorService POOL = java.util.concurrent.Executors.newFixedThreadPool(
            Math.max(1, Math.min(6, Runtime.getRuntime().availableProcessors())), r -> { Thread t = new Thread(r, "worthsim"); t.setDaemon(true); return t; });

    WorthSim worker(Fighter f) {
        WorthSim k = workers.computeIfAbsent(f.name(), n -> new WorthSim());
        k.meState = meState; k.targetState = targetState; k.targetHp = targetHp; k.meHit = meHit; k.meAp = meAp;
        k.as(f);
        k.stack = stack; k.brace = brace; k.loadKey = loadKey; k.loadMods = loadMods.clone();
        k.targetShield = targetShield; k.myShield = myShield; k.attackers = attackers; k.clouds = clouds; k.cloudKind = cloudKind; k.accName = accName;
        k.stealth = stealth; k.pickOnly = pickOnly; k.sitOnly = sitOnly;
        k.scen = scen; k.trap = trap; k.laid = laid; k.lines = lines; k.drone = drone; k.drones = drones; k.wall = wall;
        k.rnd = new Random(rnd.nextLong()); k.outfits = new Random(rnd.nextLong());
        return k;
    }

    <T> List<T> each(java.util.function.BiFunction<WorthSim, Fighter, T> job) {
        List<java.util.concurrent.Future<T>> fs = new ArrayList<>();
        for (Fighter f : FIGHTERS) { WorthSim k = worker(f); fs.add(POOL.submit(() -> job.apply(k, f))); }
        List<T> out = new ArrayList<>();
        for (java.util.concurrent.Future<T> x : fs) {
            try { out.add(x.get()); } catch (Exception e) { throw new IllegalStateException(e); }
        }
        return out;
    }

    static String panelText() {
        StringBuilder b = new StringBuilder("the panel");
        for (Fighter f : FIGHTERS) b.append(" ").append(f.name()).append(java.util.Arrays.toString(f.a())).append(" AP ").append(Rules.ap(f.a())).append(" skill ").append(f.skill());
        return b.toString();
    }
    static final String REF = "7.62 assault rifle";
    /** A kill it cannot make (no harm through the armour): as if it took ten fights' turns. */
    static final double NEVER = 10.0 * CAP;
    /** E by the enemy fire taken a kill (49th), else by the time a kill takes (FALLOUTAK_SIM_ONESIDED). */
    static final boolean EXPOSED = !System.getenv().containsKey("FALLOUTAK_SIM_ONESIDED");

    /** A situation: the distance, the light at the target, his stance (0 standing, 1 crouched), the group's size, its weight. */
    record Sit(int blocks, int light, int stance, int group, double w) {}

    /** A target of the panel: a statblock, the armour sets it wears instead of its own (null = its own drawn), the weight, in groups. */
    record Pick(String key, List<String> sets, double w, boolean groups, String cat) {}

    /** The categories' weights: people 60, armoured soldiers 15, creatures 20, robots 5 [mine, EXAMPLE: Marek may set them]. */
    static final List<Pick> PANEL = List.of(
            new Pick("raider", null, 18, true, "people"), new Pick("raider-bow", null, 6, true, "people"),
            new Pick("raider-melee", null, 6, true, "people"), new Pick("patrol", null, 12, true, "people"),
            new Pick("league", null, 12, true, "people"), new Pick("trader", null, 6, true, "people"),
            new Pick("raider", List.of("Combat Armor"), 12, true, "armoured"), new Pick("raider", List.of("Power Armor"), 3, false, "armoured"),
            new Pick("dogs", null, 5, true, "creatures"), new Pick("wolves", null, 5, true, "creatures"), new Pick("boar", null, 3, false, "creatures"),
            new Pick("radmie", null, 2.5, false, "creatures"), new Pick("trhac", null, 1.5, false, "creatures"), new Pick("hounds", null, 3, true, "creatures"),
            new Pick("security-robot", null, 2, false, "robots"), new Pick("humanoid-light", null, 2, false, "robots"),
            new Pick("humanoid-heavy", null, 1, false, "robots"));

    /** The world's weapons a soldier is hurt with (an armour's D), by weight: what the fighters round Jihlava hold, by their numbers and how often they fight (`threats.json`, GENERATED by the Lore's `fallout_threats.py`
     *  from each group's own list, the 241st), the rare ones under {@value #RARE} % left out; and the raiders' lists by the kind of weapon, whom the panel's raiders are drawn from. */
    static final Map<String, Double> THREATS = new LinkedHashMap<>();
    static final Map<String, Arena.Foe> RAIDERS = new HashMap<>();
    static final double RARE = 1;
    static {
        com.google.gson.JsonObject o = com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(WorthSim.class.getResourceAsStream("/threats.json"), java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
        for (var e : o.getAsJsonObject("threats").entrySet()) if (e.getValue().getAsDouble() >= RARE) THREATS.put(e.getKey(), e.getValue().getAsDouble());
        for (var r : o.getAsJsonObject("lists").entrySet()) {
            List<String> l = new ArrayList<>();
            for (var e : r.getValue().getAsJsonObject().entrySet()) for (int k = 0; k < Math.round(40 * e.getValue().getAsDouble()); k++) l.add(e.getKey());
            RAIDERS.put(r.getKey().equals("gun") ? "raider" : "raider-" + r.getKey(), Arena.raider(r.getKey(), l));
        }
    }

    /** A target's statblock: a raider with his groups' own weapons. */
    static Arena.Foe foe(String key) { return RAIDERS.getOrDefault(key, Arena.FOES.get(key)); }

    /** The 114th (Marek 12-18: *"make them spread out and fire from longer range ... They should be far from the gun"*): the stealth's
     *  group three abreast {@value #STEALTH_SPREAD} blocks apart, met at 20-60 blocks (he may sneak closer) [the spread, the distances
     *  and their weights mine]. */
    static final double STEALTH_SPREAD = 8;

    static List<Sit> stealthSits() {
        int[] d = {20, 30, 45, 60};
        double[] dw = {0.30, 0.30, 0.25, 0.15};
        List<Sit> l = new ArrayList<>();
        for (int i = 0; i < d.length; i++)
            for (int light : new int[]{15, 4})
                for (int st = 0; st <= 1; st++)
                    l.add(new Sit(d[i], light, st, 3, dw[i] * (light == 15 ? 0.7 : 0.3) * (st == 0 ? 0.6 : 0.4)));
        return l;
    }

    static List<Sit> sits(boolean groups) {
        int[] d = {3, 8, 15, 25, 40};
        double[] dw = {0.15, 0.25, 0.25, 0.20, 0.15};
        List<Sit> l = new ArrayList<>();
        for (int i = 0; i < d.length; i++)
            for (int light : new int[]{15, 4})
                for (int st = 0; st <= 1; st++)
                    for (int g : groups ? new int[]{1, 3} : new int[]{1})
                        l.add(new Sit(d[i], light, st, g, dw[i] * (light == 15 ? 0.7 : 0.3) * (st == 0 ? 0.6 : 0.4) * (groups ? 0.5 : 1)));
        return l;
    }

    /** A way to attack: the mode, aimed the part, and the distance he closes to before he fires (0 = where he stands, in range). */
    record Policy(Battle.Mode m, Rules.Part part, int stop, boolean flank, boolean cloud) {
        Policy(Battle.Mode m, Rules.Part part, int stop) { this(m, part, stop, false, false); }
        Policy(Battle.Mode m, Rules.Part part, int stop, boolean flank) { this(m, part, stop, flank, false); }

        String text() { return m.name() + (m.aimed() ? " " + part.label : "") + (flank ? ", flanking" : "") + (cloud ? ", cloud first" : ""); }
    }

    /** 98th (Marek 12-17: *"shields are effectively a weak cover. You need to flank it, not attack it directly."*): against a man
     *  with a shield every policy also comes FLANKING: each turn (he faces his attacker again in his own) the attacker first walks out
     *  of the shield's front (the battle's {@code frontal}: ±67.5°), the chord {@value #FLANK} x the distance, in the open, then strikes
     *  past it; only where the walk leaves him the mode's AP. The best of both, as any policy. */
    static final double FLANK = 2 * Math.sin(Math.toRadians(67.5 / 2));
    boolean flankedNow;
    /** The attackers on a man with a shield: the panel's own group sizes (1 and 3, as {@link #sits}); several spread out round him
     *  (the walk's turns), then he faces one of them a turn and the others' shots go past his shield. */
    static final int[] ATTACKERS = {1, 3};
    int attackers = 1;

    List<Policy> policiesFor(Battle.Weapon w) {
        List<Policy> l = policies(w);
        if (skill < Battle.FAST_SKILL) l.removeIf(p -> p.m().name().equals(Battle.FAST));   // TODO 122: the untrained cannot
        if (targetShield != null) {
            List<Policy> all = new ArrayList<>(l);
            for (Policy p : l) all.add(new Policy(p.m(), p.part(), p.stop(), true));
            l = all;
        }
        if (clouds > 0) {   // 104th: each tactic with the cloud thrown first, or not (the best of both)
            List<Policy> all = new ArrayList<>(l);
            for (Policy p : l) all.add(new Policy(p.m(), p.part(), p.stop(), p.flank(), true));
            l = all;
        }
        return l;
    }

    /** The distances a shooter may close to first (Fallout 2's scale: 4 % a block beyond 2 x (PE - 2)); 0 = from his range. 103rd: 25 and
     *  18 too: with only 12, 6, 2 a gun of range 30 could not stop at 18, so a longer reach came out WORSE (the arc rifle under the arc
     *  caster, its 18 a stop it had and the rifle had not). */
    static final int[] STOPS = {0, 25, 18, 12, 6, 2};

    static List<Policy> policies(Battle.Weapon w) {
        List<Policy> l = new ArrayList<>();
        for (int stop : w.melee() ? new int[]{0} : STOPS)
            for (Battle.Mode m : w.modes) {
                if (m.aimed()) { l.add(new Policy(m, Rules.Part.HEAD, stop)); l.add(new Policy(m, Rules.Part.EYES, stop)); }
                else l.add(new Policy(m, Rules.Part.TORSO, stop));
            }
        if (w.fast > 1 && w.modes.stream().noneMatch(m -> m.ammo() > 1)) for (int stop : STOPS)   // TODO 122: fast fire, the trained man's (`fight` skips it under Guns 50)
            l.add(new Policy(new Battle.Mode(Battle.FAST, w.modes.get(0).ap() + 1, 0, w.fast, false), Rules.Part.TORSO, stop));
        return l;
    }

    // ------------------------------------------------------------------ B1: the gaps (the 96th, the 104th, the 273rd)
    /**
     * THE PREPARED GROUND and THE AMBUSH (Marek, the 96th: *"Mines+traps are a bit complicated - they can be only used when prepared and are only effective when someone triggers them. Alarms protect against
     * being ambushed, so they completely change ambush scenario (which, if it is not part of the tests, it should be)."*). In both the foes COME ON: who fights hand to hand all the way, a gunman to
     * {@value #STAND} blocks; walking they do not fire.
     * <ul>
     *   <li>"prepared" (an ambush seen in time, a hunt, a raid): they start {@link #FROM} blocks off; {@link #laid} traps lie {@value #BELT} blocks before him, each on one foe's way; it leads over
     *   it at {@value #PATH}; the battle's own look for it ({@code Battle.spots}: spotted, he stops short and all go round it), else it springs as {@code Battle.spring}; the machete waits for them;</li>
     *   <li>"ambushed" (`Arena.AMBUSHED`): round him at {@link #RING} blocks, they fire first at a man in the open, and in their ring his cover hides him from half of them. An alarm line that sounds
     *   ({@link #COVERS}: the share of the camp's round one covers; nobody of them spotted it) finds him in his cover, whoever is quicker first (the law of *One Eye Open*); its shock strikes the first.</li>
     * </ul>
     * [the distances, the path's half, the covers and the ring's half mine, EXAMPLE]
     */
    String scen;
    Data.TrapDef trap;
    int laid, lines;
    static final int[] FROM = {25, 40}, RING = {9, 12, 14}, LAID = {1, 2, 4}, LINES = {1, 2, 4};
    static final double BELT = 16, STAND = 12, PATH = 0.5;
    static final Map<String, Double> COVERS = Map.of("Tin-can line", 0.25, "Battery bell", 0.25, "Electric wire", 0.25, "Stun mine", 0.25, "Motion sensor", 0.5, "Linked sensor net", 1.0,
            "Autonomous sentry net", 1.0);
    boolean inRing;
    boolean[] knownTrap = new boolean[0], sprungTrap = new boolean[0];

    boolean comes() { return scen != null; }

    /** The new events' own dice, drawn once a fight whether or not there are any: the same fight with and without them (the 149th's common draws). */
    Random side = new Random(1);

    void aside(Runnable r) { Random main = rnd; rnd = side; try { r.run(); } finally { rnd = main; } }

    static List<Sit> comingSits(int[] at) {
        List<Sit> l = new ArrayList<>();
        for (int d : at) for (int light : new int[]{15, 4}) for (int g : new int[]{1, 3}) l.add(new Sit(d, light, 0, g, (light == 15 ? 0.7 : 0.3) / at.length / 2));
        return l;
    }

    /** Before the first turn: the traps whole, the ambush sprung or heard. */
    void before(List<Body> bodies, double dist, Sit s) {
        side = new Random(rnd.nextLong());
        aside(() -> ready(bodies, dist, s));
    }

    private void ready(List<Body> bodies, double dist, Sit s) {
        inRing = false;
        knownTrap = new boolean[laid]; sprungTrap = new boolean[laid];
        flies = new ArrayList<>();
        for (int i = 0; i < drones; i++) flies.add(new Fly(Arena.target(drone, drone.name(), rnd, new Random(rnd.nextLong())), drone));
        if (scen == null) return;
        for (Body b : bodies) b.comer = comers;
        if (!scen.equals("ambushed")) return;
        boolean heard = lines > 0 && rnd.nextDouble() < Math.min(1, lines * COVERS.get(trap.name()));
        if (heard) for (Body b : bodies) if (Battle.spots(b.t.a[Rules.P], b.t.skill, skill, trap.spot(), d100.getAsInt())) heard = false;
        if (heard && trap.effect().equals("shock")) zap(bodies.get(0));
        inRing = !heard;
        if (!heard || rnd.nextBoolean()) expo += enemyFire(dist, heard, s.light(), bodies);
    }

    void zap(Body b) {
        int z = Combat.damage(trap.shockMin() + rnd.nextInt(Math.max(1, trap.shockMax() - trap.shockMin() + 1)), 1, 0, 0, 0, 0, false);
        if (b.t.machine) z = Emp.passes(z, b.t.isoDt, b.t.isoDr);
        harm(b.t, z, null);
        Battle.shock(b.t, z, b.t.machine, false, d100);
        if (b.t.down) b.floored = true;
        if (b.t.apLoss > 0) { b.busy = Math.min(1, b.t.apLoss / (double) Rules.ap(b.t.a)); b.t.apLoss = 0; }
    }

    /** The foes' turn in a scenario where they come on. */
    void comeOn(List<Body> bodies, double dist) {
        for (int i = 0; i < bodies.size(); i++) {
            Body b = bodies.get(i);
            if (b.out()) continue;
            b.busy = 0;
            if (b.lost) { b.lost = false; b.busy = 1; continue; }
            int ap = Rules.ap(b.t.a);
            if (b.held) {   // the jaws: 4 AP a try
                b.busy = b.comer ? 1 : 4.0 / ap;
                if (Battle.tearsFree(b.t.a[Rules.S], d100.getAsInt(), trap.hold())) b.held = false; else continue;
            }
            double d = Math.max(1, dist - b.near), hold = b.comer ? 1 : STAND, go = Math.min(ap, d - hold);
            b.there = go <= 0;
            if (go <= 0) continue;
            b.busy = go / ap;
            if (scen.equals("prepared") && d > BELT && d - go <= BELT) {
                b.near += d - BELT;
                if (over(b, i, bodies, dist)) continue;
                go -= d - BELT;
                if (b.t.dead) continue;
            }
            b.near += go;
        }
    }

    /** He comes to the belt: the traps on his way. Whether his walk ends there. */
    boolean over(Body b, int i, List<Body> bodies, double dist) {
        for (int j = i; j < laid; j += bodies.size()) {
            if (sprungTrap[j] || knownTrap[j] || rnd.nextDouble() >= PATH) continue;
            if (Battle.spots(b.t.a[Rules.P], b.t.skill, skill, trap.spot(), d100.getAsInt())) { knownTrap[j] = true; return true; }
            sprungTrap[j] = true;
            Rules.Part leg = Battle.trapPart(trap.effect());
            int raw = trap.max() <= 0 ? 0 : trap.min() + rnd.nextInt(trap.max() - trap.min() + 1);
            switch (trap.effect()) {
                case "charge" -> harm(b.t, Combat.damage(raw, 1, 0, trap.pen(), b.t.dtAt(Rules.Part.TORSO), b.t.drAt(Rules.Part.TORSO), trap.pen() >= 0.8), null);
                case "held", "fall", "knock", "cut" -> {
                    if (raw > 0) harm(b.t, Combat.damage(raw, 1, 0, trap.pen(), b.t.dtAt(leg), b.t.drAt(leg), trap.pen() >= 0.8), Combat.critEffects(leg, 0, b.t.a));
                    switch (trap.effect()) { case "held" -> b.held = true; case "fall" -> { b.lost = b.floored = true; } case "knock" -> b.floored = true; default -> { } }
                }
                case "blast" -> {
                    for (Body o : bodies) if (!o.out() && Math.hypot(o.side - b.side, o.near - b.near) <= Combat.GRENADE_RADIUS + 0.5)
                        harm(o.t, Battle.spread(o.t, null, null, trap.min() + rnd.nextInt(trap.max() - trap.min() + 1), 1, false, "Normal"), null);
                }
                case "cone" -> {
                    for (Body o : bodies) if (!o.out() && Battle.inCone(0, b.side, 0, o.side, b.near - o.near, trap.cone(), trap.range()))
                        harm(o.t, Battle.spread(o.t, null, null, trap.min() + rnd.nextInt(trap.max() - trap.min() + 1), 1, false, "Normal"), null);
                }
                case "shock" -> zap(b);
                default -> { }
            }
            return true;
        }
        return false;
    }

    /** The panel's group now fights hand to hand (no gun, no bow of its own). */
    boolean comers;

    static boolean comer(Arena.Foe f) { return !f.gun() && f.weapons().stream().map(Battle.GEAR::get).allMatch(w -> w == null || w.melee()); }

    /**
     * THE DRONES (the 96th: *"Drones are like additional fighters or weapons that can be shot at"*): each a figure of the battle's own statblock beside him: launched for {@code LAUNCH_AP}, flown for
     * {@code TAKE_AP} of his a turn (one that thinks for itself: none), its own AP and attack at his skill (the pilot's; the thinking one's own); the FPV dives once, the bomber drops its bombs, a
     * spotter's sight is the battle's +10 on his shots. The foes shoot at the nearest; what hits one goes through its own DT and DR, till it falls [1-2 shots of the
     * reference rifle a turn, their standing {@value #OFF} blocks off mine, EXAMPLE].
     */
    static final class Fly {
        final Battle.Target t; final Arena.Foe f; int bombs; boolean gone;
        Fly(Battle.Target t, Arena.Foe f) { this.t = t; this.f = f; bombs = f.drone().bombs(); }
        boolean up() { return !gone && !t.dead; }
        boolean thinks() { return f.key().equals("drone-hunter"); }
    }
    Arena.Foe drone;
    int drones;
    List<Fly> flies = new ArrayList<>();
    static final double OFF = 10;

    /** The battle's law (`Raiders.prey`): they shoot at the NEAREST they can hit: an armed drone nearer to them than he is takes it all. An unarmed one (a spotter) is left alone while a man is in sight ({@link Judge}, 291). */
    boolean decoy(double dist) { return flies.stream().anyMatch(x -> x.up() && !x.f.drone().spotter() && (x.f.drone().bombs() > 0 ? Drones.HOVER : OFF) < dist); }

    boolean spotter() { return flies.stream().anyMatch(x -> x.up() && x.f.drone().spotter()); }

    /** The one he flies: one pair of eyes, one drone at a time; the next when it is gone. */
    Fly flown() { for (Fly x : flies) if (x.up() && !x.f.drone().spotter() && !x.thinks()) return x; return null; }

    /** What of his AP the drones take this turn. */
    int pilots(int turn, int ap) {
        int n = turn == 0 ? drones * PlayerDrones.LAUNCH_AP : 0;
        if (flown() != null) n += PlayerDrones.TAKE_AP;
        return Math.min(ap, n);
    }

    static Battle.Weapon burst(String name, int ap, int min, int max) {
        Battle.Weapon w = new Battle.Weapon(name, "Grenades", 99, 3, false, new Battle.Mode("Drop", ap, 0, 1, false));
        w.minDmg = 0; w.maxDmg = 0; w.minStrength = 1; w.thrown = true; w.wears = false; w.kg = 0.4; w.blastMin = min; w.blastMax = max;
        return w;
    }

    /** The drones' own turn. */
    void fly(List<Body> bodies, Sit s) {
        Fly his = flown();
        for (Fly x : flies) {
            if (!x.up() || x.f.drone().spotter() || !x.thinks() && x != his) continue;
            int[] me0 = me; int sk = skill; String acc0 = accName; double[] lm = loadMods; String lk = loadKey; Data.Shield sh0 = myShield;
            me = x.t.a; if (x.thinks()) skill = x.t.skill; accName = null; loadMods = new double[]{0, 0}; loadKey = null; myShield = null;
            try {
                int ap = Rules.ap(x.t.a);
                Battle.Weapon w = x.f.drone().dive() ? burst("FPV", x.f.attackAp(), x.f.minDmg(), x.f.maxDmg()) : x.f.drone().bombs() > 0 ? burst("Bomb", x.f.attackAp(), x.f.minDmg(), x.f.maxDmg())
                        : Battle.GEAR.get(x.f.weapons().get(0));
                boolean near = x.f.drone().dive() || x.f.drone().bombs() > 0;
                while (ap > 0 && bodies.stream().anyMatch(b -> !b.out())) {
                    if (near && x.f.drone().bombs() > 0 && x.bombs <= 0) break;
                    Battle.Mode m = null;
                    for (Battle.Mode k : w.modes) if (!k.aimed() && k.ap() <= ap && (m == null || k.ammo() > m.ammo())) m = k;
                    if (m == null) break;
                    ap -= m.ap();
                    attack(w, m, Rules.Part.TORSO, bodies, near ? 1 : (int) OFF, s);
                    if (x.f.drone().dive()) { x.gone = true; break; }
                    x.bombs--;
                }
            } finally { me = me0; skill = sk; accName = acc0; loadMods = lm; loadKey = lk; myShield = sh0; }
        }
    }

    /** The foes' shots at the drones, their share of the fire. */
    void shotAt(List<Body> bodies, Sit s, double dist) {
        Battle.Weapon ref = Battle.GEAR.get(REF);
        for (Body b : bodies) {
            if (b.out()) continue;
            for (int k = 0; k < 1 + rnd.nextInt(2); k++) {
                if (!decoy(dist)) return;
                Fly x = flies.stream().filter(y -> y.up() && !y.f.drone().spotter()).findFirst().orElseThrow();
                Combat.Shot sh = new Combat.Shot();
                sh.skill = ENEMY_SKILL; sh.blocks = (int) (x.f.drone().bombs() > 0 ? Drones.HOVER : OFF); sh.perception = 6; sh.strength = 6; sh.range = 40; sh.lightLevel = s.light(); sh.targetAc = x.t.ac;
                if (d100.getAsInt() > Combat.toHit(sh).chance()) continue;
                harm(x.t, Combat.damage(ref.minDmg + rnd.nextInt(ref.maxDmg - ref.minDmg + 1), 1, 0, ref.pen, x.t.dtAt(Rules.Part.TORSO), x.t.drAt(Rules.Part.TORSO), false), null);
            }
        }
    }

    /** B1 (the 104th: *"good idea about shield wall and thrown items"*): the man with the shield stands in a wall of three: only an end man can be got round, on his open side: one fight in three. */
    boolean wall, open = true;
    /** Thrown things against shields: the world's thrown weapons, equal weights. */
    static final Map<String, Double> THROWN_THREATS = new LinkedHashMap<>();
    static { for (String n : List.of("Javelin", "Throwing knife", "Tomahawk", "Throwing axe")) THROWN_THREATS.put(n, 1.0); }

    // ------------------------------------------------------------------ one fight
    Random rnd = new Random(1);
    /** The wielder's S P E C I A L in a fight: the panel's fighter's own (101st: no longer lifted to the weapon's minimum). */
    int[] me = ME;
    /** 48th (*"you can have several loaded at once to fire"*): a single-shot gun carried this many times, all loaded at the start; each
     *  reload then readies one of them. Two sit in the hands (the other hand 0 AP); 60th (*"Add in 5th loaded cannon in bag"*, and *"there
     *  should also be a few belt slots that are free"*): the next {@value #BELT_FREE} on the belt, {@value #BELT_GUN_AP} AP each (free, as he said: BUILT so 0.330.0), the rest
     *  from the pack, opened for {@value #PACK_AP} AP, two at a time into the hands (the battle's `onPack`); each only where quicker than
     *  reloading. BELT_FREE is mine: the belt's four quick slots, one kept for Stimpaks (TODO 122 builds loaded weapons on the belt). */
    int brace = 1;
    static final int PACK_AP = 4, BELT_FREE = 3, BELT_GUN_AP = 0;
    /** 161 (a) (Marek 12-17, the 95th: the parts by fighting worth): a thrown weapon carried this many (0 = as many as he throws, the
     *  old 99), each throw one, none picked up in the fight; when they are gone he fights on with his fists (everyone's backup). Each
     *  item's share of the stack's value is its worth, as a loaded single-shot gun's of its set (48th); the spear-thrower's stack is the
     *  javelins it throws. */
    int stack = 0;
    static final int[] STACKS = {1, 2, 3, 4, 6};
    /** 96th (Marek 12-17: *"Grenades are throwable weapons with AoE - if you can simulate rockets, then why not grenades?"*): the
     *  battle's grenades as thrown blast weapons, by the stack carried as the thrown ones, fists when they are gone (`Battle.grenade`):
     *  the pipe, the frag and the military frag throw the same there (20-35 Normal in {@code Combat.GRENADE_RADIUS} blocks, 4 AP,
     *  the throw's one law, Strength 3), so one sim gives the three; the fire bottle 8-20 Fire, 5 AP; a miss lands 1
     *  to distance / 2 blocks off (Fallout 2's scatter). The pulse grenade ({@link #PULSE}) and the clouds ({@link #clouds}) below. */
    static final List<String> FRAGS = List.of("Frag grenade", "Pipe grenade", "Military frag grenade");
    static final String FIRE_BOTTLE = "Fire bottle";
    /** 104th gaps (the 96th's method): the pulse grenade (TODO 27) thrown as the frags, its blast the battle's EMP ({@code Battle.emp}:
     *  {@link Emp#MIN}-{@link Emp#MAX} less a machine's Isolation as HP, no crit; nothing to flesh), and never spent on flesh: against
     *  a group with no machine he fights with his fists at once. A robot's parts the pulse disables are not counted (kills only). */
    static final String PULSE = "Pulse grenade";

    static Battle.Weapon grenade(String name) {
        boolean fire = name.equals(FIRE_BOTTLE), emp = name.equals(PULSE);
        int ap = fire ? Combat.FIRE_BOTTLE_AP : 4, range = 15;   // by his Strength and its weight: rangeOf
        Battle.Weapon w = new Battle.Weapon(name, "Grenades", 99, range, false, new Battle.Mode("Throw", ap, 0, 1, false));
        w.minDmg = 0; w.maxDmg = 0; w.minStrength = 3; w.thrown = true; w.wears = false; w.kg = fire ? 0.8 : 0.4;
        w.blastMin = fire ? Combat.FIRE_BOTTLE_MIN : emp ? Emp.MIN : Combat.GRENADE_MIN;
        w.blastMax = fire ? Combat.FIRE_BOTTLE_MAX : emp ? Emp.MAX : Combat.GRENADE_MAX;
        w.damageType = fire ? "Fire" : emp ? "EMP" : "Normal";
        return w;
    }

    /** 104th gaps (the 96th: *"accesorries can be tested by adding it to various weapons and seeing the difference"*): a cloud he
     *  carries this many of and may throw before he fights with his own weapon: the riot gas grenade's ({@code Battle.GAS_RADIUS},
     *  {@code GAS_ROUNDS}; riot gas I: P −3, to hit −20, AP −2 inside, `Rules.GASES`) or the smoke pot's ({@code SMOKE_RADIUS},
     *  {@code SMOKE_ROUNDS}; −10 a shot into, out of or through it, `Rules.OBSCURES`), thrown as a grenade (4 AP, Grenades, 3 x Strength
     *  at most 15, a miss scattering). The enemy inside fires at him through it (his exposure, {@link #enemyFire}); his own shot into
     *  smoke takes its −10; a blow in the gas puts him in it (−20 to hit, AP −2: no mask). A tactic throws it or not, the best of both. */
    int clouds = 0;
    String cloudKind;   // "gas" or "smoke"
    int cloudUntil = -1, cloudThrown = -1;
    /** The battle's −10 on a shot after moving (RULED 11-14): a figure that walked out of the gas this round. */
    static final int MOVED_HIT = -10;
    double cloudX, cloudZ;
    static final int CLOUD_AP = 4;
    static final int[] CLOUD_STACKS = {0, 1, 2};

    /** 104th gaps (the 96th, the same words): an accessory on the gun ({@code Accessories.EFFECTS}) as the battle applies it: its
     *  range perk, its to-hit, night vision, the 1-AP reload, the magazine x, the bipod's +10 on a burst when he has not moved this turn;
     *  tried on each of {@link #ACC_REFS} it fits ({@code Accessories.fits}), with and without, the same draws. A suppressor's quiet only
     *  keeps the gunfire from carrying (the battle's {@code gunfire}): no part of a fight here, a gap until the ambush; a bayonet and the
     *  launcher are weapons of their own. */
    String accName;
    /** The 114th (Marek 12-18: *"give enemies flashlights - that should be standard accessory"*): the people and the soldiers carry a
     *  lamp ({@link Battle#lit}): in the dark his shots at them are lit by it, theirs at him within its beam; his own lamp lights what
     *  its beam reaches and shows him to them at any distance. */
    static final java.util.Set<String> LAMPS = java.util.Set.of("people", "armoured");
    boolean lamps;
    /** The 119th (Marek 12-19: *"they should not do so in ambush - not in every case should the be ready"*): their lamps are lit only
     *  when one of them noticed him coming (the battle's AMBUSHED, not its AMBUSH: `Arena`); caught unready they fight unlit (lighting
     *  one under fire marks the man who holds it) [the last mine]; in the stealth's ambush never. */
    boolean lampsOn;

    int myBeam() { return accName == null ? 0 : Accessories.BEAM.getOrDefault(accName, 0); }
    boolean movedNow;
    static final List<String> ACC_REFS = List.of("9mm pistol", ".357 revolver", "9mm SMG", "Hunting rifle", "7.62 assault rifle",
            "Pump shotgun", "5.56 light machine gun", "Recurve bow");   // a gun of each kind an accessory fits [mine]

    Accessories.Effect acc() { return accName == null ? null : Accessories.EFFECTS.get(accName); }

    /** The 111th (Marek 12-18: *"the plain suppressors and the flow-through one - add stealth assasination scenerio"*): THE STEALTH
     *  SCENARIO. He sneaks (his Sneak = his skill), crouched, unseen by a group of three who do not know he is there, each facing a way
     *  of its own. One who does not perceive him does not fire at him (his exposure only while one does) and takes his blows at the
     *  unaware's double crit chance (the battle's TODO 26). After each of his attacks one becomes aware if hurt, if the shot carried
     *  (`Battle.shotReach`: its gun's JA2 volume in blocks + the hearer's Perception - 5, a suppressed one's a third: the 114th), or if it now sees or hears him
     *  (`Senses.perceives`: his attack's sound, his Sneak, the light, his crouch, its facing); each stretch he sneaks closer the same
     *  check. Measured on the people of the panel in groups of three [the scenario mine]. */
    boolean stealth;
    /** 170 (the 111th: *"if we adjust heavy weapons to be only used by strong people, we should do the same thing here with special
     *  equipment"*): the panel's targets and situations an item is measured on (null = all): the dark for a night sight, people in
     *  groups for the stealth. */
    java.util.function.Predicate<Pick> pickOnly;
    java.util.function.Predicate<Sit> sitOnly;

    /** Whether an unaware body now sees or hears him (`Senses`, as the battle's `perceives`): his sound, his Sneak, crouched. */
    boolean notices(Body b, double dist, Sit s, int sound) {
        int per = b.t.a[Rules.P];
        Senses.Seen seen = Senses.Seen.of(per, b.facing, Battle.lit(s.light(), lampsOn ? Battle.FOE_BEAM : 0, dist, myBeam() > 0), 1, 0, sound, (double) skill);
        return Senses.perceives(per, false, dist, true, seen);
    }

    /** After an attack in the stealth scenario: who becomes aware (hurt, the shot carried, or he is noticed). */
    void alert(Battle.Weapon w, List<Body> bodies, int[] hp0, double dist, Sit s) {
        double reach = Battle.shotReach(w, accName == null ? null : Map.of("acc", accName));   // the 114th: its gun's reach, a third suppressed
        for (int i = 0; i < bodies.size(); i++) {
            Body b = bodies.get(i);
            if (b.out() || b.located) continue;   // the 119th: a hurt one may yet hear where he is
            double near = Math.max(1, dist - b.near);
            double db = Math.sqrt(near * near + b.side * b.side);   // each from the gun
            if (Senses.hearsShot(b.t.a[Rules.P], db, reach) || notices(b, db, s, Senses.MOVED)) { b.aware = true; b.located = true; }
            else if (b.t.hp < hp0[i]) b.aware = true;   // the 119th: hurt, it knows somebody shoots, not from where
        }
    }

    boolean gas() { return "gas".equals(cloudKind); }

    boolean cloudUp() { return cloudKind != null && cloudUntil > turnNow; }

    /** Whether a body stands where the cloud is (the blast's reach, as {@link #attack}'s). */
    boolean geom(Body b) {
        int r = gas() ? Battle.GAS_RADIUS : Battle.SMOKE_RADIUS;
        return Math.sqrt(cloudX * cloudX + (b.side - cloudZ) * (b.side - cloudZ) + 0.25) <= r + 0.5;
    }

    /** Whether a body is in the cloud now: the smoke while it lasts; the riot gas only the round it lands (172 (a), Marek 12-18: *"the
     *  reason for riot gas is to make them move"*: on their turn they walk out, as the battle's `Raiders.leaveGas`). */
    boolean inCloud(Body b) { return cloudUp() && geom(b) && (!gas() || turnNow == cloudThrown); }

    /** 172 (a): a body that walked out of the gas this round: standing in the open, its shots after a move. */
    boolean steppedOut(Body b) { return gas() && cloudThrown >= 0 && turnNow == cloudThrown + 1 && geom(b); }

    /** The cloud thrown at the first one up: a grenade's roll (no crit: a fumble lands it as a miss) [mine]. */
    void throwCloud(Body tb, List<Body> bodies, int blocks, Sit s) {
        Combat.Shot sh = new Combat.Shot();
        sh.skill = skill; sh.blocks = Math.max(1, blocks); sh.perception = me[Rules.P]; sh.strength = me[Rules.S]; sh.minStrength = 3;
        sh.lightLevel = s.light(); sh.targetAc = tb.t.ac + (tb.t.down ? Rules.STANCE_AC[2] : s.stance() == 1 ? Rules.STANCE_AC[1] : 0);
        sh.targetDown = tb.t.down; sh.range = thrown(0.4, 1); sh.stance = 1;
        Combat.Roll r = Combat.roll(Combat.toHit(sh).chance(), Rules.critChance(me, 0), 0, me[Rules.L], 0, d100);
        double bx = 0, bz = tb.side;
        if (!r.hit() || r.critFail()) {
            int off = Combat.grenadeScatter(blocks, (lo, hi) -> lo + rnd.nextInt(hi - lo + 1));
            double ang = rnd.nextDouble() * 2 * Math.PI;
            bx = Math.cos(ang) * off; bz = tb.side + Math.sin(ang) * off;
        }
        cloudX = bx; cloudZ = bz;
        cloudThrown = turnNow;
        if (gas()) for (Body b : bodies) if (!b.t.dead && geom(b)) b.gassed = true;   // 172 (the 112th): it burns 10 minutes after
        cloudUntil = turnNow + (gas() ? 2 : Battle.SMOKE_ROUNDS);   // the gas: its round and their walk out (172 (a)); then another may be thrown
    }

    /** The enemy's chance at him (49th) with a cloud on them: the mean over those still up, each inside it at its terms (riot gas
     *  P −3 and to hit −20; smoke −10 a shot out of it) [the mean mine]; with none, {@link #enemyChance}. */
    double enemyFire(double blocks, boolean covered, int light, List<Body> bodies) {
        light = Battle.lit(light, lampsOn ? Battle.FOE_BEAM : 0, blocks, myBeam() > 0);   // the 114th: their lamps, his
        if (stealth) {   // the 111th, the 119th: only those who know where he is fire, each from where it stands now
            double sum = 0;
            int n = 0;
            for (Body b : bodies) {
                if (b.t.dead || b.fled) continue;
                n++;
                if (b.located) sum += enemyChance(Math.max(1, blocks - b.near), covered, light);
            }
            return n == 0 ? 0 : sum / n;
        }
        double mine = decoy(blocks) ? 0 : 1;   // B1: the nearest is shot at
        if (comes()) {   // B1: each from where it stands now, by what of its turn it did not walk; hand to hand only beside him
            double sum = 0;
            int n = 0;
            for (Body b : bodies) {
                if (b.out()) continue;
                n++;
                double d = Math.max(1, blocks - b.near);
                double c = b.comer ? d <= 1.5 ? enemyChance(1, false, light) : 0 : inRing && covered ? (enemyChance(d, true, light) + enemyChance(d, false, light)) / 2 : enemyChance(d, covered, light);
                sum += c * (1 - b.busy);
            }
            return n == 0 ? 0 : mine * sum / n;
        }
        if (mine < 1) return mine * enemyChance(blocks, covered, light);
        if (!cloudUp() && bodies.stream().noneMatch(b -> !b.t.dead && b.gassed)) return enemyChance(blocks, covered, light);
        Rules.Gas riot = Rules.GASES.get("riot gas");
        double sum = 0;
        int n = 0;
        for (Body b : bodies) {
            if (b.t.dead) continue;
            n++;
            sum += inCloud(b) ? enemyChance(blocks, covered, light, gas() ? riot.p() : 0, gas() ? riot.toHit() : Rules.OBSCURES.get("smoke"))
                    : b.gassed ? enemyChance(blocks, covered, light, riot.p(), riot.toHit() + (steppedOut(b) ? MOVED_HIT : 0))   // 172: after, and walked out
                    : enemyChance(blocks, covered, light);
        }
        return n == 0 ? enemyChance(blocks, covered, light) : sum / n;
    }

    /** The fists' own best tactic in the cell (picked as any weapon's), used when his thrown stack is gone. */
    Policy fallback;
    final Map<String, Policy> fistsBest = new HashMap<>();
    IntSupplier d100 = () -> 1 + rnd.nextInt(100);
    /** 59th (*"for darts, try various loads - just as in case of more possible ammo, you need to test ammo+weapons combinations"*): the
     *  load in the gun ("category|name", null = the plain load) and its damage modifier and penetration; a dart's dose by its name. */
    String loadKey;
    double[] loadMods = {0, 0};
    int turnNow;

    /** FALLOUTAK_SIM_ALL_LOADS (the rounds by damage, 79th: *"if they deal different damage, then these prices make 0 sense"*): every
     *  load that fits, the beaten ones too, each with its rounds a kill (`loads_rpk`), for the rounds' prices by kills. */
    static final boolean ALL_LOADS = System.getenv().containsKey("FALLOUTAK_SIM_ALL_LOADS");

    /** The loads worth trying in a gun: every one that fits it, less those another beats on damage and penetration alike (a dart's
     *  dose is its own: every dosed dart is tried). */
    static List<Production.Design> loads(Battle.Weapon w) {
        List<Production.Design> all = new ArrayList<>();
        for (Production.Design d : Production.DESIGNS.values())
            if (d.category.equals(w.ammoKind) && Battle.fits(w, d.category + "|" + d.name)) all.add(d);
        if (ALL_LOADS) return all;
        List<Production.Design> keep = new ArrayList<>();
        for (Production.Design d : all) {
            String key = d.category + "|" + d.name;
            boolean dosed = Battle.dose(key) != null || Battle.poisonDose(key) > 0;
            double dm = d.dmg == null ? 0 : d.dmg, pn = d.pen == null ? 0 : d.pen;
            boolean beaten = false;
            for (Production.Design o : all) {
                if (o == d || dosed) continue;
                String ok = o.category + "|" + o.name;
                double om = o.dmg == null ? 0 : o.dmg, op = o.pen == null ? 0 : o.pen;
                boolean oDosed = Battle.dose(ok) != null || Battle.poisonDose(ok) > 0;
                if (om >= dm && op >= pn && (om > dm || op > pn || oDosed || all.indexOf(o) < all.indexOf(d))) { beaten = true; break; }
            }
            if (!beaten) keep.add(d);
        }
        return keep;
    }

    /** A body of the group: its figure, where it stands across the line of fire (blocks). */
    static final class Body {
        Battle.Target t; double side; boolean aware = true, gassed; double facing;
        /** The 119th (stealth): it knows where he is; it ran; it lies in cover; how far it has come toward him. */
        boolean located, fled, broke, covered; double near;
        /** B1: fights hand to hand (comes all the way); held by a leg; its next turn lost; thrown down for his next turn; the share of its turn not spent on firing; it stands where it wants to be. */
        boolean comer, held, lost, floored, there; double busy;
        boolean out() { return t.dead || fled; }
    }

    /** Morale as the battle's ({@link Raiders#morale}: his own HP under his run-away share, blinded, a leg crippled): he breaks and runs, out
     *  of the fight. The mark it leaves on the figure is taken off again (the sim uses a figure for many fights). */
    static boolean breaks(Battle.Target t) {
        boolean ran = t.flees;
        t.flees = false;
        boolean now = Raiders.morale(t) != null;
        t.flees = ran;
        return now;
    }

    /**
     * The 119th (Marek 12-19: *"when enemy does not see you, but knows you are here, he either runs away (at least get cover) or tries
     * to find you. Did you just make them stand and get killed? Also, yes, unaware should get the double crit chance and not know where
     * the shooter is, which means the cannot find cover nor get closer or run away."*): the foes' turn in the stealth scenario, as the
     * battle's raiders take theirs (`Raiders`: one hurt by a shooter it neither sees nor hears runs): one who knows where he is takes
     * cover where it can answer him (his shots at it: in the way and crouched), else comes on to find him, a block an AP in the open; the
     * unaware do nothing [the cover and the search mine, as the battle walks a raider to a spot with a shot].
     */
    void foesAct(List<Body> bodies, double dist, Sit s) {
        for (Body b : bodies) {
            if (b.out() || !b.aware) continue;
            if (!b.located) { b.fled = true; continue; }
            double d = Math.max(1, dist - b.near);
            if (enemyChance(d, true, Battle.lit(s.light(), 0, d, myBeam() > 0)) > 0) { b.covered = true; continue; }
            b.covered = false;
            b.near += Math.min(Rules.ap(b.t.a), Math.max(0, d - 1));
        }
    }

    /** The result of a fight: turns, kills (a fight cut at the cap counts each one alive by the share of his HP taken), rounds, and his
     *  EXPOSURE: the enemy's chance to hit him summed over the turns (49th: *"fist has no reach and you are exposed, with guns, you can
     *  shoot from distance and cover"*). */
    record Out(double turns, double kills, int rounds, double expo) {}

    /** The enemy shooting at him (49th): a raider's skill 50 and PE 6 with a rifle of range 40 [mine, EXAMPLE]; a gunman in position is
     *  crouched behind cover (+2 AC, one obstacle in the line); moving, or fighting hand to hand, he stands in the open. */
    static final int ENEMY_SKILL = 50, SOLDIER_AC = 5;

    static double enemyChance(double blocks, boolean covered, int light) { return enemyChance(blocks, covered, light, 0, 0); }

    /** The same, the enemy in a cloud: his Perception and to-hit by its terms (104th). */
    static double enemyChance(double blocks, boolean covered, int light, int perception, int toHit) {
        Combat.Shot sh = new Combat.Shot();
        sh.skill = ENEMY_SKILL; sh.blocks = Math.max(1, (int) Math.round(blocks)); sh.perception = 6 + perception; sh.strength = 6; sh.range = 40;
        if (toHit != 0) sh.extra.put("cloud", toHit);
        sh.lightLevel = light; sh.targetAc = SOLDIER_AC + (covered ? Rules.STANCE_AC[1] : 0); sh.obstacles = covered ? 1 : 0;
        return Math.max(0, Math.min(100, Combat.toHit(sh).chance())) / 100.0;
    }

    /** The reference: a man standing in the open 8 blocks away by day. */
    static final double C_REF = enemyChance(8, false, 15);
    double expo;

    Battle.Target make(Pick p, int cond) {
        Arena.Foe f = foe(p.key());
        if (f == null) throw new IllegalStateException("no statblock " + p.key());
        Battle.Target t = Arena.target(f, f.name(), rnd, outfits);
        if (p.sets() != null) dress(t, f, p.sets(), cond);
        if (targetState != null) inState(t, f);
        return t;
    }

    /** A3: the man shot at in a bad state, by the battle's rules: HP Max S + 2 E + the template's (by his mass: the ratio), less the
     *  stage's own HP Max and the HP its chain took once: the fight's HP, never a wound he starts with (a capped fight credits the HP
     *  taken, so the attackers' search picked not shooting at all: 156 turns a kill at 25 blocks); AC his Agility. */
    void inState(Battle.Target t, Arena.Foe f) {
        int[] a = shifted(t.a, targetState);
        double k = (double) Rules.hpMax(a, f.templateHp()) / Math.max(1, Rules.hpMax(t.a, f.templateHp()));
        int max = Math.max(1, (int) Math.round(t.hpMax * k) + targetHp[0] + targetHp[1]);
        setInt(t, "hpMax", max);
        setInt(t, "ac", t.ac + targetState[Rules.A]);
        System.arraycopy(a, 0, t.a, 0, a.length);
        t.hp = max;
        t.blood = 4.0 * max;
    }

    static void setInt(Battle.Target t, String field, int v) {
        try {
            java.lang.reflect.Field fl = Battle.Target.class.getDeclaredField(field);
            fl.setAccessible(true);
            fl.setInt(t, v);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    /** His armour: these sets at this condition (a soldier's own, new), as Arena.armour does with drawn ones. */
    /** The 114th (Marek 12-18: *"shields have extreme price but light armor close to none? This is wierd."*): a set of fewer than
     *  four pieces is also measured as a FULL SUIT of its own protection (its name + this), so a lone helmet is worth its share of what
     *  a suit like it is worth, as a set's helmet is; worn alone the attackers simply aim at the bare body (the Motorbike helmet's D
     *  1.02 beside the Riot gear's head at the same DT 2, DR 30 %) [the rule mine]. */
    static final String FULL = " (full)";
    static final List<String> SLOTS = List.of("Head", "Chest", "Legs", "Feet");
    static final List<String> HIT_SLOTS = List.of("Head", "Chest", "Legs");   // a suit with these three is a set of its own (its boots come beside it)

    static void dress(Battle.Target t, Arena.Foe f, List<String> sets, int cond) {
        int n = Rules.Part.values().length;
        int[] dt = new int[n];
        double[] dr = new double[n];
        Map<String, Character.Worn> bySlot = new LinkedHashMap<>();
        for (String set : sets) {
            boolean full = set.endsWith(FULL);   // the 114th: a lone piece's protection on every slot
            String nm = full ? set.substring(0, set.length() - FULL.length()) : set;
            Data.Armour a = Data.ARMOUR.get(nm);
            if (a == null) throw new IllegalStateException("no armour " + set);
            for (String slot : full ? SLOTS : a.pieces()) bySlot.put(slot, new Character.Worn(nm, slot, cond));
        }
        int[] fdt = new int[n];
        double[] fdr = new double[n];
        for (Rules.Part q : Rules.Part.values()) {
            Character.Worn w = bySlot.get(Character.slotOf(q));
            if (w == null) continue;
            Data.Armour a = Data.ARMOUR.get(w.set());
            double share = Character.conditionShare(w.condition());
            dt[q.ordinal()] = (int) Math.round(Character.pieceDt(a, w, "Normal") * share);
            dr[q.ordinal()] = Math.min(0.9, Character.pieceDr(a, w, "Normal") * share / 100);
            fdt[q.ordinal()] = (int) Math.round(Character.pieceDt(a, w, "Fire") * share);
            fdr[q.ordinal()] = Math.max(-1, Math.min(0.9, Character.pieceDr(a, w, "Fire") * share / 100));
        }
        t.partDt = dt; t.partDr = dr; t.fireDt = fdt; t.fireDr = fdr;
    }

    /** A grenade flies 3 x his Strength at most (`Battle.grenade`); any other weapon its range. */
    /** The throw's one law ({@link Combat#throwBlocks}) by his Strength. */
    int thrown(double kg, double shape) { return Math.max(1, (int) Math.round(Combat.throwBlocks(me[Rules.S], kg, shape))); }

    int rangeOf(Battle.Weapon w) {
        return w.thrown ? thrown(w.kg, w.shape) : w.range;
    }

    /** The AP his armour's class takes from his own (05c §3b; a power armour that runs weighs half). */
    static int classAp(List<String> sets) {
        double kg = 0;
        for (String set : sets) {
            Data.Armour a = Data.ARMOUR.get(set);
            for (String slot : a.pieces()) kg += a.weightKg() * a.shares().getOrDefault(slot, 0.0) * (a.powerArmour() ? 0.5 : 1);
        }
        int k = 0;
        while (k < Character.CLASS_KG.length && kg > Character.CLASS_KG[k] + 1e-9) k++;
        return Character.CLASS_AP[k];
    }

    Out fight(Battle.Weapon w, Policy pol, List<Battle.Target> group, Sit s, int apTurn) {
        me = ME.clone();   // 101st: the fighter's own; a weapon heavier than him at the battle's -20 a point short
        List<Body> bodies = new ArrayList<>();
        double gap = stealth ? STEALTH_SPREAD : 1.5;   // the 114th: the stealth's group spread out
        for (int i = 0; i < group.size(); i++) { Body b = new Body(); b.t = group.get(i); b.side = i == 0 ? 0 : i == 1 ? -gap : gap; bodies.add(b); }
        boolean single = w.magazine == 1 && !w.melee() && !w.thrown;
        Accessories.Effect ae = w.melee() || w.thrown ? null : acc();   // 104th: the accessory's magazine x and 1-AP reload
        int magX = ae == null ? 1 : Math.max(1, ae.magazine());
        boolean fast = ae != null && ae.fastReload();
        int mag = w.melee() ? 0 : w.thrown ? (stack > 0 ? stack : 99) : w.magazine * (single ? Math.min(2, brace) : magX), rounds = 0, fired = 0, loading = 0;
        // 97th: a throwing blade's last one stays in his hand and fights as its melee twin (Battle.inHand); else fists when they are gone
        boolean keepsOne = w.thrown && stack > 0 && w.swing != null;
        Battle.Weapon fists = keepsOne ? w.swing : Battle.GEAR.get("Fists");
        boolean out = false;   // his thrown stack is gone: fists (or the last blade in hand) from here
        if (PULSE.equals(w.name) && stack > 0 && bodies.stream().noneMatch(b -> b.t.machine)) mag = 0;   // 104th: never spent on flesh
        cloudUntil = -1; cloudThrown = -1;
        if (stealth) for (Body b : bodies) { b.aware = false; b.facing = rnd.nextDouble() * 360 - 180; }   // the 111th
        lampsOn = false;   // the 119th: lit only if one of them noticed him coming (by day it makes no difference)
        if (lamps && !stealth) {
            boolean ready = s.light() >= Battle.BEAM_LIGHT;
            for (Body b : bodies) {
                if (ready) break;
                double f0 = b.facing;
                b.facing = rnd.nextDouble() * 360 - 180;
                ready = notices(b, Math.sqrt(s.blocks() * s.blocks() + b.side * b.side), s, Senses.MOVED);
                b.facing = f0;
            }
            lampsOn = ready;
        }
        int cloudsLeft = pol.cloud() ? clouds : 0;   // 104th: the clouds he carries, thrown first where the tactic says so
        int belt = single ? Math.min(BELT_FREE, Math.max(0, brace - 2)) : 0;   // loaded guns on the belt
        int stowed = single ? Math.max(0, brace - 2 - belt) : 0;   // and in the pack
        double dist = s.blocks();
        Combat.Heat heat = new Combat.Heat();
        int cap = Battle.fusion(w) ? Battle.heatCap(w) : 0;
        expo = 0;
        if (targetShield != null) targetShieldHp = targetShield.health();   // each fight with a whole shield
        boolean ranged = !w.melee(), waits;
        open = !wall || rnd.nextInt(3) == 0;
        before(bodies, dist, s);
        int carry = 0;   // 165 (Marek 12-17, the 99th: *"AP not used is carried into next round"*): the battle's `turnAp`, at most the max again
        for (int turn = 0; turn < CAP; turn++) {
            turnNow = turn;
            Body first = null;
            for (Body b : bodies) if (!b.out()) { first = b; break; }
            int gasAp = gas() && cloudUp() && !ranged && dist <= 1.5 && first != null && inCloud(first)
                    ? Rules.GASES.get("riot gas").ap() : 0;   // 104th: a blow in his own gas, AP −2 (03b §3c; no mask)
            final int apNow = apTurn + Math.min(carry, apTurn) + gasAp;
            int ap = apNow;
            movedNow = false;
            waits = false;
            if (drones > 0 && bodies.stream().allMatch(Body::out)) break;   // the drones ended it
            int fly = pilots(turn, ap);
            if (fly > 0) { expo += enemyFire(dist, ranged, s.light(), bodies) * fly / apNow; ap -= fly; }
            flankedNow = open && targetShield != null && attackers > 1 && turn >= Math.ceil(FLANK * s.blocks() / apTurn)
                    && rnd.nextInt(attackers) != 0;   // 98th: spread out round him, he faces another this turn
            for (Body b : bodies) {
                b.t.down = false;   // the fallen get up in their own turn
                if (b.floored) { b.t.down = true; b.floored = false; }   // B1: a trap threw it down in its own turn
                if (!b.t.dead && b.t.sedatedAt >= 0 && turn >= b.t.sedatedAt) b.t.dead = true;   // the dart's sleep: out of the fight
            }
            while (ap > 0) {
                Body tb = null;
                for (Body b : bodies) if (!b.out()) { tb = b; break; }
                if (tb == null) {   // all down or gone: the ones that ran count their wounds only (the 119th)
                    double k = 0;
                    for (Body b : bodies) k += b.t.dead || b.broke ? 1 : Math.min(1, Math.max(0, 1 - b.t.hp / (double) b.t.hpMax));
                    return new Out(turn + (apNow - ap) / (double) apNow, k, rounds, expo);
                }
                double far = Math.max(1, dist - (stealth || comes() ? tb.near : 0));   // the 119th: the one he aims at may have come on
                if (!out && w.thrown && stack > 0 && mag <= (keepsOne ? 1 : 0) && fists != null) {
                    w = fists; ranged = false; out = true;
                    pol = fallback != null ? fallback : new Policy(fists.modes.get(0), Rules.Part.TORSO, 0);
                }
                if (cloudsLeft > 0 && !cloudUp() && (!gas() || bodies.stream().anyMatch(b -> !b.t.dead && !b.gassed))) {   // 104th: the cloud first, from where his throw reaches (a grenade's weight)
                    int tr = thrown(0.4, 1);
                    if (dist > tr) {
                        int mv = (int) Math.min(ap, Math.ceil(dist - tr));
                        for (int i = 0; i < mv; i++) expo += enemyFire(dist - i, false, s.light(), bodies) / apNow;
                        dist -= mv; ap -= mv; movedNow = true;
                        continue;
                    }
                    if (ap < CLOUD_AP) break;
                    expo += enemyFire(dist, ranged, s.light(), bodies) * CLOUD_AP / apNow;
                    ap -= CLOUD_AP; cloudsLeft--;
                    throwCloud(tb, bodies, (int) Math.round(dist), s);
                    continue;
                }
                int reach = pol.stop() > 0 ? Math.min(rangeOf(w), pol.stop()) : rangeOf(w);
                if (comes() && far > reach && !tb.there) { waits = true; break; }   // B1: they come: he waits in his cover
                if (far > reach) {
                    int mv = (int) Math.min(ap, Math.ceil(far - reach));
                    for (int i = 0; i < mv; i++) expo += enemyFire(dist - i, false, s.light(), bodies) / apNow;   // walking in the open
                    dist -= mv; ap -= mv; movedNow = true;
                    if (stealth) for (Body b : bodies) {
                        double nb = Math.max(1, dist - b.near);
                        if (!b.out() && !b.located && notices(b, Math.sqrt(nb * nb + b.side * b.side), s, Senses.MOVED)) { b.aware = true; b.located = true; }
                    }
                    continue;
                }
                if (open && pol.flank() && !flankedNow && targetShield != null && targetShieldHp >= 0.5 * targetShield.health()) {
                    int fl = (int) Math.ceil(FLANK * Math.max(1, dist));   // 98th: out of the shield's front, then the blow past it
                    if (ap - fl >= pol.m().ap()) {
                        for (int i = 0; i < fl; i++) expo += enemyFire(dist, false, s.light(), bodies) / apNow;
                        ap -= fl;
                        movedNow = true;
                        flankedNow = true;
                    }
                }
                int rl = single ? Battle.reloadAp((double) skill, me[Rules.S], w, fast, w.powder && fired >= Battle.FOUL_SHOTS, 1) : 0;   // 167: a crossbow by his Strength
                if (single && mag <= 0 && loading <= 0) {
                    if (belt > 0 && BELT_GUN_AP < rl) {   // the next loaded one from the belt
                        if (ap < BELT_GUN_AP) break;
                        expo += enemyFire(dist, true, s.light(), bodies) * BELT_GUN_AP / apNow;
                        ap -= BELT_GUN_AP; belt--; mag++;
                        continue;
                    }
                    if (stowed > 0 && PACK_AP < Math.min(2, stowed) * rl) {   // then from the pack, two into the hands (4 AP at once)
                        if (ap < PACK_AP) break;
                        expo += enemyFire(dist, true, s.light(), bodies) * PACK_AP / apNow;
                        ap -= PACK_AP;
                        int take = Math.min(2, stowed);
                        stowed -= take; mag += take;
                        continue;
                    }
                }
                if (!w.melee() && !w.thrown && mag <= 0) {   // a reload longer than a turn goes on in the next (a muzzle-loader's)
                    if (loading <= 0) loading = Battle.reloadAp((double) skill, me[Rules.S], w, fast, w.powder && fired >= Battle.FOUL_SHOTS, w.magazine * magX);   // 173: his skill, the rounds
                    int put = Math.min(ap, loading);
                    expo += enemyFire(dist, true, s.light(), bodies) * put / apNow;
                    ap -= put; loading -= put;
                    if (loading == 0) mag = w.magazine * magX;
                    continue;
                }
                Battle.Mode m = pol.m();
                if (m.ap() > ap || (!w.melee() && !w.thrown && m.need() > mag)) {   // the single shot or the swing when the chosen does not fit
                    m = w.modes.get(0);
                    if (m.ap() > ap) {
                        if (single && mag < 2 && belt > 0 && ap >= BELT_GUN_AP && BELT_GUN_AP < rl) {   // the turn's rest readies the next
                            expo += enemyFire(dist, true, s.light(), bodies) * BELT_GUN_AP / apNow;
                            ap -= BELT_GUN_AP; belt--; mag++;
                            continue;
                        }
                        break;
                    }
                }
                if (cap > 0 && heat.mustCool(turn, cap)) break;
                expo += enemyFire(dist, ranged, s.light(), bodies) * m.ap() / apNow;
                ap -= m.ap();
                if (Battle.misfire(w.lock, false, rnd.nextDouble())) continue;
                int shots = w.melee() ? 0 : Math.max(1, m.need());
                if (!w.melee()) { mag -= shots; rounds += shots; fired += shots; }
                else rounds++;
                if (cap > 0) heat.fired((int) Math.round(shots * m.power() * Battle.drawOf(w)), turn, cap);
                int[] hp0 = null;
                if (stealth) { hp0 = new int[bodies.size()]; for (int i = 0; i < hp0.length; i++) hp0[i] = bodies.get(i).t.hp; }
                boolean lost = attack(w, m, m.aimed() ? pol.part() : Rules.Part.TORSO, bodies, (int) Math.round(far), s);
                if (stealth) alert(w, bodies, hp0, dist, s);
                if (lost) {
                    expo += enemyFire(dist, ranged, s.light(), bodies) * ap / apNow;
                    ap = 0;   // a critical failure: the turn's rest lost, none carried
                }
            }
            if (ap > 0) expo += enemyFire(dist, ranged || waits, s.light(), bodies) * ap / apNow;   // the rest of his turn where he stands
            if (drones > 0) { double at = dist; aside(() -> { fly(bodies, s); shotAt(bodies, s, at); }); }
            carry = Math.max(0, ap);
            for (Body b : bodies) if (!b.out() && breaks(b.t)) b.fled = b.broke = true;   // B2 (the price audit): the battle's own morale, in every scenario
            if (comes()) { double at = dist; aside(() -> comeOn(bodies, at)); }
            if (stealth) foesAct(bodies, dist, s);   // the 119th: their turn
        }
        double k = 0;
        for (Body b : bodies) k += b.t.dead || b.broke ? 1 : Math.min(1, Math.max(0, 1 - b.t.hp / (double) b.t.hpMax));
        return new Out(drones > 0 && bodies.stream().allMatch(Body::out) ? turnNow : CAP, k, rounds, expo);
    }

    /** One attack. Returns whether his turn ends (a critical failure). */
    boolean attack(Battle.Weapon w, Battle.Mode m, Rules.Part part, List<Body> bodies, int blocks, Sit s) {
        Body tb = null;
        for (Body b : bodies) if (!b.out()) { tb = b; break; }
        Battle.Target tg = tb.t;
        Combat.Shot sh = new Combat.Shot();
        sh.skill = skill + m.toHit();
        if (spotter() && Combat.spotTerm(true, sh.blocks) != 0) sh.extra.put("spotted", Combat.spotTerm(true, sh.blocks));   // B1
        if (meHit != 0) sh.extra.put("his state", meHit);   // the 149th: a gas's to-hit on him
        sh.blocks = Math.max(1, blocks);
        sh.perception = me[Rules.P]; sh.strength = me[Rules.S]; sh.minStrength = w.minStrength;
        Battle.steady(sh, w);   // 167: a crossbow's steady aim
        sh.weaponPerk = w.perk; sh.melee = w.melee(); sh.aimed = m.aimed(); sh.part = part;
        sh.lightLevel = Battle.lit(s.light(), myBeam(), blocks, lampsOn);   // the 114th: lamps; the 119th: lit only when ready
        if (cloudUp() && inCloud(tb)) {   // 104th: his shot into the smoke; his blow inside his own gas
            if (!gas() && !w.melee()) sh.extra.put("smoke", Rules.OBSCURES.get("smoke"));
            if (gas() && w.melee()) sh.extra.put("riot gas", Rules.GASES.get("riot gas").toHit());
        }
        Accessories.Effect ae = w.melee() || w.thrown ? null : acc();
        if (ae != null) {   // 104th: the accessory as the battle's shot takes it (perk, night, sight, bipod)
            sh.weaponPerk = Accessories.perk(w.perk, Map.of("acc", accName));
            if (ae.night()) sh.senses = Math.max(sh.senses, 2);
            if (ae.toHit() != 0) sh.extra.put("sight", ae.toHit());
            if (ae.bipod() > 0 && m.ammo() > 1 && !movedNow) sh.extra.put("bipod", ae.bipod());
        }
        if (myShield != null && myShield.minStr() > me[Rules.S]) sh.extra.put("shield too heavy", -20 * (myShield.minStr() - me[Rules.S]));
        boolean shieldCovers = targetShield != null && !flankedNow && targetShieldHp >= 0.5 * targetShield.health();
        if (targetShield != null && !flankedNow && !shieldCovers && targetShieldHp > 0) sh.obstacles += 1;   // holed: it only obscures him
        sh.targetAc = tg.ac + (tg.down ? Rules.STANCE_AC[2] : s.stance() == 1 && !steppedOut(tb) ? Rules.STANCE_AC[1] : 0);   // 172 (a): out in the open
        if (stealth && tb.covered) {   // the 119th: it took cover
            sh.obstacles += 1;
            if (s.stance() != 1 && !tg.down) sh.targetAc += Rules.STANCE_AC[1];
        }
        sh.targetDown = tg.down;
        sh.range = rangeOf(w);
        sh.stance = w.melee() ? 0 : 1;   // a gunman in position fires crouched (49th)
        if (m.ammo() > 1 && Battle.recoilBonus(me[Rules.S], w) > 0) sh.extra.put("Strength over the minimum", Battle.recoilBonus(me[Rules.S], w));
        Combat.ToHit th = Combat.toHit(sh);
        double crit = Rules.critChance(me, stealth ? skill : 0) * (stealth && !tb.aware ? 2 : 1);   // the 111th: his Sneak; the unaware x2
        Combat.Roll r = Combat.roll(th.chance(), crit, Combat.partTerm(part, m.aimed(), sh.blocks), me[Rules.L], 0, d100);
        if (r.critFail()) {
            Combat.Failure f = Combat.critFailure(r.degree(), Combat.fireWeapon(w.damageType));
            return f.losesTurn() || f.dropsWeapon();
        }
        double pf = m.power() == 1 ? 1 : Battle.powerDamage(w, m.power());
        if (w.blastMax > 0) {   // where it lands: on him, or 1-2 blocks off (Battle: rnd(5) - 2 on each axis); all within the reach take it
            double bx = r.hit() ? 0 : rnd.nextInt(5) - 2, bz = r.hit() ? tb.side : tb.side + rnd.nextInt(5) - 2;
            if (!r.hit() && w.skill.equals("Grenades")) {   // 96th: a thrown grenade's miss, 1 to distance / 2 blocks off (Battle.grenade)
                int off = Combat.grenadeScatter(blocks, (lo, hi) -> lo + rnd.nextInt(hi - lo + 1));
                double ang = rnd.nextDouble() * 2 * Math.PI;
                bx = Math.cos(ang) * off; bz = tb.side + Math.sin(ang) * off;
            }
            for (Body b : bodies) {
                if (b.out()) continue;
                double dd = Math.sqrt(bx * bx + (b.side - bz) * (b.side - bz) + 0.25);
                boolean direct = r.hit() && b == tb;
                if (dd > Combat.GRENADE_RADIUS + 0.5 && !direct) continue;
                if (PULSE.equals(w.name)) {   // 104th: the battle's emp, no crit; flesh takes no HP
                    int power = (int) Math.round((w.blastMin + rnd.nextInt(w.blastMax - w.blastMin + 1)) * pf);
                    if (b.t.machine) harm(b.t, Emp.passes(power, b.t.isoDt, b.t.isoDr), null);
                    continue;
                }
                int deg = direct && r.crit() ? r.degree() : 0;
                Combat.CritEffects fx = Combat.critEffects(Rules.Part.TORSO, deg, b.t.a);
                int base = (int) Math.round((w.blastMin + rnd.nextInt(w.blastMax - w.blastMin + 1)) * pf * (1 + loadMods[0]));   // the load's warhead, as the battle's (left out until 0.390.0: a scrap shell burst like an HE one)
                harm(b.t, Battle.spread(b.t, null, null, base, Combat.critMultiplier(Rules.Part.TORSO, deg), fx.bypass(), w.damageType), fx);
            }
            return false;
        }
        int[] hits = new int[bodies.size()];
        int first = bodies.indexOf(tb);
        if (!w.melee() && m.ammo() > 1) {   // the burst's spray: the target on the centre line, the others on the side lines
            List<Body> order = new ArrayList<>();
            order.add(tb);
            for (Body b : bodies) if (b != tb && !b.out()) order.add(b);
            int[][] lines = {{0}, order.size() > 1 ? new int[]{1} : new int[0], order.size() > 2 ? new int[]{2} : new int[0]};
            int[] chance = new int[order.size()];
            java.util.Arrays.fill(chance, th.chance());
            int[] sp = Combat.spray(m.ammo(), r.crit(), lines, chance, d100);
            for (int i = 0; i < order.size(); i++) hits[bodies.indexOf(order.get(i))] += sp[i];
        } else if (r.hit()) hits[first] = 1;
        double[] am = w.melee() || w.thrown ? new double[]{0, w.pen} : loadMods.clone();   // the gun with the load tried (59th)
        boolean arc = w.damageType.equals("Electrical");
        for (int i = 0; i < bodies.size(); i++) {
            Body b = bodies.get(i);
            if (hits[i] == 0 || b.t.dead) continue;
            int deg = i == first && r.crit() ? r.degree() : 0;   // the crit is the target's (F2: on every round of the burst at him)
            int total = 0;
            Combat.CritEffects fxAll = null;
            for (int h = 0; h < hits[i]; h++) {
                Rules.Part at = m.aimed() && i == first ? part : Battle.lands(b.t, null, null, rnd);
                Combat.CritEffects fx = Combat.critEffects(at, deg, b.t.a);
                if (fxAll == null) fxAll = fx;
                double mult = Combat.critMultiplier(at, deg);
                int hb = w.melee() || w.thrown || w.skill.equals("Bows") || w.strDmg != 0   // 101st: the fighter's own Strength
                        ? (int) Math.round((me[Rules.S] - 5) * w.strDmg) + (int) Math.max(0, Math.floor((skill - 50) / (w.skill.equals("Unarmed") ? 25.0 : 50.0))) : 0;
                double base = (w.minDmg + rnd.nextInt(Math.max(1, w.maxDmg - w.minDmg + 1)) + hb) * pf;
                int dmg;
                if (b.t.machine && arc) dmg = Emp.passes((int) Math.round(Math.max(1, base) * Math.max(1, mult) * (1 + am[0])), b.t.isoDt, b.t.isoDr);
                else if (shieldCovers && !arc && !(targetShield.bulletsPass() && (w.skill.equals("Guns") || w.skill.equals("Energy Weapons")))) {
                    double[] sh2 = Battle.shieldHit(targetShield.dt(), targetShield.dr(), Math.max(1, base) * Math.max(1, mult) * (1 + am[0]), am[1]);
                    targetShieldHp = Math.max(0, targetShieldHp - sh2[1]);
                    dmg = Combat.damage(sh2[0], 1, 0, am[1], b.t.dtAt(at, w.damageType), b.t.drAt(at, w.damageType), fx.bypass() || w.pierce);
                }
                else dmg = Combat.damage(Math.max(1, base), mult, am[0], am[1], arc ? 0 : b.t.dtAt(at, w.damageType), arc ? 0 : b.t.drAt(at, w.damageType),
                        fx.bypass() || w.pierce);
                if (w.maxDmg <= 0) dmg = 0;
                if (w.shockMax > 0) {
                    int zap = w.shockMin + rnd.nextInt(w.shockMax - w.shockMin + 1);
                    dmg += b.t.machine ? Emp.passes(zap, b.t.isoDt, b.t.isoDr) : zap;
                }
                total += dmg;
                if (loadKey != null && w.ammoKind.equals("Darts") && MedDarts.through((int) Math.round(base), w.dartPen, b.t.dtAt(at, w.damageType)))
                    dosed = true;
            }
            harm(b.t, total, fxAll);
            if (dosed && !b.t.dead) {   // the battle's own doses: sleep (at once, or in rounds), or the poison's bar
                StringBuilder log = new StringBuilder();
                Battle.Dose d = Battle.dose(loadKey);
                if (d != null) Battle.dart(b.t, d, turnNow, rnd, log);
                int pd = Battle.poisonDose(loadKey);
                if (pd > 0) Battle.poisonDart(b.t, pd, log);
                if (b.t.asleep) b.t.dead = true;
            }
            dosed = false;
        }
        return false;
    }

    boolean dosed;

    /** 96th (Marek 12-17: *"Shields can ge used in simulation just like armor, from one direction."*): the shield the TARGET holds in
     *  {@link #killTime} (every shot of the world's weapons comes from his front: the battle's {@code shieldTake}, its DT and DR before
     *  the armour, worn by what it stops, covering at 50 % and more, then only obscuring; a gun's or an energy weapon's hit passes one
     *  that is not bullet-rated), and the one HE holds when his kill rate is measured (the battle's -20 to hit a point of Strength
     *  short). His weapon then is one-handed: the commonest handgun ({@link #SHIELD_REF}) [the reference mine]. */
    static final String SHIELD_REF = "9mm pistol";
    /** The 99th (Marek 12-17: *"riot shield - just simulate melee"*): a shield bullets pass is measured against the world's blows, the
     *  raider brawler's own weapons (`arena-foes.json`, equal weights), its holder with the commonest one-handed blade [the reference mine];
     *  the armours' D against the same ({@code D_melee}) prices it beside them. */
    static final Map<String, Double> MELEE_THREATS = new LinkedHashMap<>();
    static {
        for (String n : List.of("Machete", "Metal spear", "Club", "Fire axe", "Hatchet", "Sharpened stick")) MELEE_THREATS.put(n, 1.0);
    }
    static final String MELEE_REF = "Machete";
    /** 104th: the weapons a support item (a cloud) is tried on: the commonest handgun, long gun and blade [mine]. */
    static final List<String> SUPPORT_REFS = List.of(SHIELD_REF, "Hunting rifle", MELEE_REF);
    Data.Shield targetShield, myShield;
    double targetShieldHp;

    /** As the battle's {@code hurt} (59th: the sim counted a knockout as a kill, so fists "killed" power armour by head crits): a knockout
     *  costs the target one round (he lies there: down until his next turn), a machine is never knocked out; only death or 0 HP kill. */
    static void harm(Battle.Target t, int dmg, Combat.CritEffects fx) {
        t.hp -= Math.max(0, dmg);
        if (fx != null && fx.dies()) t.dead = true;
        if (fx != null && (fx.knockedDown() || fx.knockedOut() && !t.machine)) t.down = true;
        if (t.hp <= 0) t.dead = true;
    }

    // ------------------------------------------------------------------ averages
    /** Time a kill takes, rounds a kill uses and the enemy fire he takes a kill (his exposure / C_REF) in one cell (a target and a
     *  situation), with the policy that takes the least enemy fire a kill there. */
    record Cell(double tpk, double rpk, String mode, double fpk) {}

    Cell cell(Battle.Weapon w, Pick p, Sit s, int apTurn, int cond) {
        if (w.thrown && stack > 0) {   // 161 (a): the fists' best here (97th: the last blade's in hand), for when the stack is gone
            Battle.Weapon f = w.swing != null ? w.swing : Battle.GEAR.get("Fists");
            int keep = stack;
            stack = 0;
            fallback = f == null ? null : fistsBest.computeIfAbsent(fighter + " " + apTurn + " " + (w.swing != null ? w.name + " in hand " : "") + p.key() + p.sets() + s,
                    k -> bestPolicy(f, p, s, apTurn, cond));
            stack = keep;
        }
        Policy best = pick(w, policiesFor(w), p, s, apTurn, cond);
        double t = 0, k = 0, x = 0;
        int rd = 0;
        for (int i = 0; i < RUNS; i++) { Out o = fight(w, best, group(p, s, cond), s, apTurn); t += o.turns(); k += o.kills(); rd += o.rounds(); x += o.expo(); }
        return new Cell(k < 1e-9 ? NEVER : Math.min(NEVER, t / k), k < 1e-9 ? rd / (double) RUNS * NEVER / CAP : rd / k, best.text(),
                k < 1e-9 ? NEVER : Math.min(NEVER, x / C_REF / k));
    }

    /** The policy that takes the least enemy fire a kill in the cell (as {@link #cell} picks it). */
    Policy bestPolicy(Battle.Weapon w, Pick p, Sit s, int apTurn, int cond) {
        return pick(w, policiesFor(w), p, s, apTurn, cond);
    }

    /** 168: the search by halving: every policy a third of PRE fights, then the best quarter (2 at least) the rest; the best of those
     *  by all its fights (PRE each had made the search ~97 % of a run). The 149th (Marek 12-20: *"Lower Agility came out as harder to
     *  kill - this shows that there is a bug in simulation"*): every policy fights on the SAME draws (common random numbers), each stage
     *  its own; on different draws three fights a policy picked at random among near ones (the hunting rifle at 3 blocks aimed at the head,
     *  its score 2.54 against the plain shot's 1.55), so any change in the target (its AC up or down) moved the kill by 14-29 %. */
    Policy pick(Battle.Weapon w, List<Policy> pols, Pick p, Sit s, int apTurn, int cond) {
        if (pols.size() == 1) return pols.get(0);
        int first = Math.max(2, PRE / 3);
        long s1 = rnd.nextLong(), s2 = rnd.nextLong(), after = rnd.nextLong();
        double[][] a = new double[pols.size()][3];
        for (int j = 0; j < pols.size(); j++) { rnd = new Random(s1); tryOut(w, pols.get(j), p, s, apTurn, cond, first, a[j]); }
        List<Integer> order = new ArrayList<>();
        for (int j = 0; j < pols.size(); j++) order.add(j);
        order.sort(java.util.Comparator.comparingDouble(j -> score(a[j])));
        List<Integer> kept = order.subList(0, Math.min(order.size(), Math.max(2, (pols.size() + 3) / 4)));
        if (PRE > first) for (int j : kept) { rnd = new Random(s2); tryOut(w, pols.get(j), p, s, apTurn, cond, PRE - first, a[j]); }
        int best = kept.get(0);
        for (int j : kept) if (score(a[j]) < score(a[best])) best = j;
        rnd = new Random(after);   // the cell's own fights on draws of their own
        return pols.get(best);
    }

    double score(double[] a) { return a[1] < 1e-9 ? NEVER : Math.min(NEVER, (EXPOSED ? a[2] / C_REF : a[0]) / a[1]); }

    void tryOut(Battle.Weapon w, Policy pol, Pick p, Sit s, int apTurn, int cond, int n, double[] a) {
        for (int i = 0; i < n; i++) { Out o = fight(w, pol, group(p, s, cond), s, apTurn); a[0] += o.turns(); a[1] += o.kills(); a[2] += o.expo(); }
    }

    List<Battle.Target> group(Pick p, Sit s, int cond) {
        comers = comer(foe(p.key()));   // B1
        lamps = LAMPS.contains(p.cat());   // the 114th: a person carries a lamp (Battle.FOE_BEAM)
        List<Battle.Target> g = new ArrayList<>();
        for (int i = 0; i < (p.groups() ? s.group() : 1); i++) g.add(make(p, cond));
        return g;
    }

    /** FALLOUTAK_SIM_CELLS (a diagnosis, 59th): each cell's target, situation, mode, time and enemy fire a kill into the .md. */
    static final boolean CELLS = System.getenv().containsKey("FALLOUTAK_SIM_CELLS");
    final StringBuilder cellLog = new StringBuilder();

    /** A weapon over the panel: the weighted time a kill takes, by category too, the rounds a kill, the modes used. */
    /** A weapon over the fighters' panel (101st): each fighter at his own AP + the armour class's {@code classAp}, the numbers their
     *  weighted mean. */
    @SuppressWarnings("unchecked")
    Map<String, Object> weapon(Battle.Weapon w, int classAp) {
        Map<String, Object> o = new LinkedHashMap<>();
        double fw = 0;
        Map<String, Double> ef = new LinkedHashMap<>();
        List<Map<String, Object>> ones = each((k, f) -> k.weaponOne(w, Rules.ap(k.ME) + classAp));
        for (int i = 0; i < FIGHTERS.size(); i++) {
            Fighter f = FIGHTERS.get(i);
            Map<String, Object> one = ones.get(i);
            fw += f.w();
            ef.put(f.name(), (Double) one.get("E"));
            for (Map.Entry<String, Object> e : one.entrySet()) {
                if (e.getValue() instanceof Double v) o.merge(e.getKey(), f.w() * v, (a, b) -> (Double) a + (Double) b);
                else if (e.getValue() instanceof Map<?, ?> m) {
                    Map<String, Double> into = (Map<String, Double>) o.computeIfAbsent(e.getKey(), k -> new LinkedHashMap<String, Double>());
                    for (Map.Entry<?, ?> x : m.entrySet()) into.merge((String) x.getKey(), f.w() * ((Number) x.getValue()).doubleValue(), Double::sum);
                }
            }
        }
        for (Map.Entry<String, Object> e : o.entrySet()) {
            if (e.getValue() instanceof Double v) e.setValue(v / fw);
            else if (e.getValue() instanceof Map<?, ?> m) for (Map.Entry<String, Double> x : ((Map<String, Double>) m).entrySet()) x.setValue(x.getValue() / fw);
        }
        o.put("E_f", ef);   // each fighter's own: `fallout_fight_worth` values a weapon by those strong enough to wield it
        o.put("min_str", w.minStrength);
        return o;
    }

    Map<String, Object> weaponOne(Battle.Weapon w, int apTurn) {
        double tw = 0, tt = 0, rr = 0, er = 0, ff = 0;
        Map<String, double[]> cat = new LinkedHashMap<>();
        Map<String, Double> modes = new LinkedHashMap<>();
        for (Pick p : PANEL)
            for (Sit s : stealth ? stealthSits() : "prepared".equals(scen) ? comingSits(FROM) : "ambushed".equals(scen) ? comingSits(RING) : sits(p.groups())) {
                if (scen != null && s.group() > 1 && !p.groups()) continue;
                if (pickOnly != null && !pickOnly.test(p) || sitOnly != null && !sitOnly.test(s)) continue;   // 170: what it is for
                Cell c = cell(w, p, s, apTurn, 100);
                if (CELLS) cellLog.append(String.format(Locale.ROOT, "| %s | %s%s | %d bl, light %d, %s, x%d | %s | %.1f | %.2f | %.1f |%n", w.name, p.key(),
                        p.sets() == null ? "" : " " + p.sets(), s.blocks(), s.light(), s.stance() == 1 ? "crouched" : "standing", p.groups() ? s.group() : 1,
                        c.mode(), c.tpk(), c.fpk(), c.rpk()));
                double wt = p.w() * s.w();
                tw += wt; tt += wt * c.tpk(); rr += wt * c.rpk(); er += wt / c.tpk(); ff += wt * c.fpk();
                cat.computeIfAbsent(p.cat(), k -> new double[2]);
                cat.get(p.cat())[0] += wt; cat.get(p.cat())[1] += wt * (EXPOSED ? c.fpk() : c.tpk());
                modes.merge(c.mode(), wt, Double::sum);
            }
        Map<String, Object> o = new LinkedHashMap<>();
        o.put("tpk", tt / tw);
        o.put("E", EXPOSED ? tw / ff : tw / tt);   // 49th: kills a unit of enemy fire he takes (Lanchester's a / b), the reference man's
        o.put("E_time", tw / tt);              // kills a turn, the enemy not shooting back (the first runs')
        o.put("E_rate", er / tw);   // the kills a turn averaged directly (each enemy kind met for the same time): beside E, for comparison
        o.put("rounds_per_kill", rr / tw);
        Map<String, Double> ce = new LinkedHashMap<>();
        for (Map.Entry<String, double[]> e : cat.entrySet()) ce.put(e.getKey(), e.getValue()[0] / e.getValue()[1]);
        o.put("E_by", ce);
        Map<String, Double> ms = new LinkedHashMap<>();
        for (Map.Entry<String, Double> e : modes.entrySet()) ms.put(e.getKey(), Math.round(e.getValue() / tw * 1000) / 1000.0);
        o.put("modes", ms);
        return o;
    }

    /** An armour: what the world's weapons pay to kill its wearer (one man): the enemy fire their shooters take a kill (49th: the
     *  measure their policies are picked by; the 149th: by time, the search's slowest-but-safest pick made a man of lower AC 1.3 x
     *  harder to kill), against an unarmoured one. */
    double killTime(List<String> sets) {
        return killTime(sets, THREATS);
    }

    double killTime(List<String> sets, Map<String, Double> threats) {
        double tw = 0, tt = 0;
        Pick man = new Pick("raider", sets, 1, false, "x");
        List<double[]> parts = each((k, f) -> {   // 101st: the panel fires the world's weapons at him; 168: each on his own worker
            double a = 0, b = 0;
            for (Map.Entry<String, Double> e : threats.entrySet()) {
                Battle.Weapon w = Battle.GEAR.get(e.getKey());
                if (w == null) throw new IllegalStateException("no weapon " + e.getKey());
                for (Sit s : sits(false))
                    for (int n : k.targetShield == null ? new int[]{1} : ATTACKERS) {   // 98th: a shield faces one of several attackers
                        k.attackers = n;
                        Cell c = k.cell(w, man, s, Rules.ap(k.ME), 100);
                        double wk = (k.targetShield == null ? 1 : 1.0 / ATTACKERS.length) * f.w();
                        a += e.getValue() * s.w() * wk; b += e.getValue() * s.w() * wk * (EXPOSED ? c.fpk() : c.tpk());
                    }
                k.attackers = 1;
            }
            return new double[]{a, b};
        });
        for (double[] x : parts) { tw += x[0]; tt += x[1]; }
        return tt / tw;
    }

    /** Fists' E in each special scenario (the base of what an item for it adds). */
    final Map<String, Double> e0In = new LinkedHashMap<>();

    /** 170: set the scenario an item is measured in ("stealth", "dark", or null = the whole panel). */
    void scenario(String scen) {
        stealth = "stealth".equals(scen);
        pickOnly = stealth ? p -> p.cat().equals("people") : null;
        sitOnly = stealth ? s -> s.group() == 3 : "dark".equals(scen) ? s -> s.light() < 15 : null;
    }

    /** B1: the traps and mines on prepared ground, the alarms in the ambush, the drones over the whole panel: each beside the reference weapons, none, one, two (four), the same draws. */
    void gaps(String only, Map<String, Object> sup, StringBuilder md) {
        Map<String, Map<String, Object>> base = new LinkedHashMap<>();
        for (Data.TrapDef d : Data.TRAPS.values()) {
            if (!only.isEmpty() && !d.name().matches(only)) continue;
            boolean alarm = d.kind().equals("Alarms");
            gap(d.name(), alarm ? "ambushed" : "prepared", alarm ? LINES : LAID, n -> { trap = d; laid = alarm ? 0 : n; lines = alarm ? n : 0; }, sup, md, base);
        }
        Map<String, Object> byFoe = new LinkedHashMap<>();
        for (Production.Design d : Production.DESIGNS.values()) {
            if (d.drone == null || d.drone.foe.isEmpty() || !only.isEmpty() && !d.name.matches(only)) continue;
            Arena.Foe f = Arena.FOES.get(d.drone.foe);
            if (f == null) throw new IllegalStateException("no statblock " + d.drone.foe);
            if (byFoe.containsKey(f.key())) { sup.put(d.name, byFoe.get(f.key())); continue; }   // the same figure flies as the same
            gap(d.name, null, new int[]{1, 2}, n -> { drone = f; drones = n; }, sup, md, base);
            byFoe.put(f.key(), sup.get(d.name));
        }
        trap = null; drone = null; laid = lines = drones = 0;
    }

    private void gap(String name, String sc, int[] counts, java.util.function.IntConsumer set, Map<String, Object> sup, StringBuilder md, Map<String, Map<String, Object>> base) {
        scen = sc;
        Map<String, Object> byRef = new LinkedHashMap<>();
        byRef.put("_runs", RUNS);
        if (sc != null) byRef.put("_e0", e0In.computeIfAbsent(sc, k -> { set.accept(0); rnd = new Random(31 + k.hashCode()); return (Double) weapon(Battle.GEAR.get("Fists"), 0).get("E"); }));
        for (String rn : SUPPORT_REFS) {
            Battle.Weapon rw = Battle.GEAR.get(rn);
            Map<String, Object> e = new LinkedHashMap<>();
            e.put("min_str", rw.minStrength); e.put("melee", rw.melee());
            if (sc != null) e.put("for", sc);
            set.accept(0);
            e.put("0", base.computeIfAbsent(rn + "|" + sc, k -> accRun(rw, null)));
            for (int n : counts) {
                set.accept(n);
                Map<String, Object> one = accRun(rw, null);
                e.put(String.valueOf(n), one);
                @SuppressWarnings("unchecked") Map<String, Double> by = (Map<String, Double>) one.get("E_by");
                @SuppressWarnings("unchecked") double e0 = (double) ((Map<String, Object>) e.get("0")).get("E");
                md.append(String.format(Locale.ROOT, "| %s + %d %s%s | | | %.3f (without %.3f) | %.3f | %.3f | %.3f | %.3f | | %s |%n", rn, n, name, sc == null ? "" : " (" + sc + ")", (double) one.get("E"), e0,
                        by.getOrDefault("people", 0.0), by.getOrDefault("armoured", 0.0), by.getOrDefault("creatures", 0.0), by.getOrDefault("robots", 0.0), one.get("modes")));
            }
            byRef.put(rn, e);
        }
        set.accept(0);
        scen = null;
        sup.put(name, byRef);
    }

    /** One reference gun with this accessory (null = none) over the panel, the plain load, its draws seeded by the gun alone. */
    Map<String, Object> accRun(Battle.Weapon rw, String an) {
        accName = an;
        loadKey = null; loadMods = new double[]{0, 0};
        rnd = new Random(rw.name.hashCode() + 17);
        Map<String, Object> o = weapon(rw, 0);
        accName = null;
        Map<String, Object> one = new LinkedHashMap<>();
        one.put("E", o.get("E")); one.put("E_f", o.get("E_f")); one.put("E_by", o.get("E_by")); one.put("modes", o.get("modes"));
        return one;
    }

    @Test
    void simulate() throws Exception {
        Path out = Path.of(System.getenv("FALLOUTAK_SIM_WORTH"));
        String only = System.getenv().getOrDefault("FALLOUTAK_SIM_ONLY", "");
        Arena.OUTFITS = new Random(7);
        Map<String, Object> all = new LinkedHashMap<>();
        Map<String, Object> ws = new LinkedHashMap<>();
        StringBuilder md = new StringBuilder("# The fighting value of weapons and armour (WorthSim: " + panelText()
                + ", " + PRE + " + " + RUNS + " fights a cell)\n\n| weapon | T | R | E (kills a turn) | people | armoured | creatures | robots | rounds a kill | modes |\n|---|---|---|---|---|---|---|---|---|---|\n");
        Map<String, String[]> bestLoad = new LinkedHashMap<>();
        for (Battle.Weapon w : Battle.GEAR.values()) {
            if (!only.isEmpty() && !w.name.matches(only)) continue;
            if (w.maxDmg <= 0 && w.blastMax <= 0) continue;   // the net, the lasso: no harm
            List<Production.Design> ls = w.melee() || w.thrown ? List.of() : loads(w);
            Map<String, Object> o = null;
            Map<String, Double> byLoad = new LinkedHashMap<>(), rpkLoad = new LinkedHashMap<>();
            Map<String, Object> byCat = new LinkedHashMap<>();
            for (int li = 0; li <= ls.size(); li++) {   // 59th: every load that fits (the plain one only where it has none)
                if (li == ls.size() && !ls.isEmpty()) break;
                Production.Design d = li < ls.size() ? ls.get(li) : null;
                loadKey = d == null ? null : d.category + "|" + d.name;
                loadMods = d == null ? new double[]{0, 0} : new double[]{d.dmg == null ? 0 : d.dmg, d.pen == null ? 0 : d.pen};
                if (d != null && Battle.HOT_CHAMBER.equals(w.provides) && !Battle.HOT_CHAMBER.equals(d.needs)) loadMods[0] = Battle.todaysLoad(loadMods[0]);   // the battle's own (TODO 108): left out until 0.389.0, so a 2040s load was worth no more than today's
                rnd = new Random(w.name.hashCode());
                Map<String, Object> oi = weapon(w, 0);
                if (d != null) {
                    oi.put("load", d.name); byLoad.put(d.name, (Double) oi.get("E"));
                    rpkLoad.put(d.name, (Double) oi.get("rounds_per_kill")); byCat.put(d.name, oi.get("E_by"));
                }
                if (o == null || (Double) oi.get("E") > (Double) o.get("E")) { o = oi; bestLoad.put(w.name, new String[]{loadKey, String.valueOf(loadMods[0]), String.valueOf(loadMods[1])}); }
            }
            if (!byLoad.isEmpty()) o.put("loads", byLoad);
            if (ALL_LOADS && !rpkLoad.isEmpty()) { o.put("loads_rpk", rpkLoad); o.put("loads_by", byCat); }
            loadKey = null; loadMods = new double[]{0, 0};
            if (w.thrown) o.put("carried", 99);   // 161 (a): the unlimited stack, never one item's worth
            ws.put(w.name, o);
            @SuppressWarnings("unchecked") Map<String, Double> by = (Map<String, Double>) o.get("E_by");
            md.append(String.format(Locale.ROOT, "| %s | | | %.3f | %.3f | %.3f | %.3f | %.3f | %.1f | %s |%n", w.name, (double) o.get("E"),
                    by.getOrDefault("people", 0.0), by.getOrDefault("armoured", 0.0), by.getOrDefault("creatures", 0.0), by.getOrDefault("robots", 0.0),
                    (double) o.get("rounds_per_kill"), o.get("modes")));
        }
        // 48th: the single-shot guns carried two (the battle's two weapons in hand) and four loaded at once; 60th: five and more
        for (Battle.Weapon w : Battle.GEAR.values()) {
            if (w.magazine != 1 || w.thrown || w.melee() || w.maxDmg <= 0 && w.blastMax <= 0 || !ws.containsKey(w.name)) continue;
            String[] bl = bestLoad.get(w.name);
            loadKey = bl == null ? null : bl[0];
            loadMods = bl == null ? new double[]{0, 0} : new double[]{Double.parseDouble(bl[1]), Double.parseDouble(bl[2])};
            for (int n : new int[]{2, 4, 5, 6, 8}) {
                brace = n;
                rnd = new Random(w.name.hashCode() + n);
                Map<String, Object> o = weapon(w, 0);
                if (bl != null && bl[0] != null) o.put("load", bl[0].substring(bl[0].indexOf('|') + 1));
                o.put("brace", n);
                ws.put(w.name + " (" + n + " loaded)", o);
                @SuppressWarnings("unchecked") Map<String, Double> by = (Map<String, Double>) o.get("E_by");
                md.append(String.format(Locale.ROOT, "| %s (%d loaded) | | | %.3f | %.3f | %.3f | %.3f | %.3f | %.1f | %s |%n", w.name, n,
                        (double) o.get("E"), by.getOrDefault("people", 0.0), by.getOrDefault("armoured", 0.0), by.getOrDefault("creatures", 0.0),
                        by.getOrDefault("robots", 0.0), (double) o.get("rounds_per_kill"), o.get("modes")));
            }
            brace = 1;
            loadKey = null; loadMods = new double[]{0, 0};
        }
        // 161 (a): the thrown weapons carried 1, 2, 3, 4 and 6, fists when they are gone
        for (Battle.Weapon w : Battle.GEAR.values()) {
            if (!w.thrown || w.maxDmg <= 0 && w.blastMax <= 0 || !ws.containsKey(w.name)) continue;
            for (int n : STACKS) {
                stack = n;
                rnd = new Random(w.name.hashCode() + 100 + n);
                Map<String, Object> o = weapon(w, 0);
                o.put("carried", n);
                ws.put(w.name + " (" + n + " carried)", o);
                @SuppressWarnings("unchecked") Map<String, Double> by = (Map<String, Double>) o.get("E_by");
                md.append(String.format(Locale.ROOT, "| %s (%d carried) | | | %.3f | %.3f | %.3f | %.3f | %.3f | %.1f | %s |%n", w.name, n,
                        (double) o.get("E"), by.getOrDefault("people", 0.0), by.getOrDefault("armoured", 0.0), by.getOrDefault("creatures", 0.0),
                        by.getOrDefault("robots", 0.0), (double) o.get("rounds_per_kill"), o.get("modes")));
            }
            stack = 0;
        }
        // 96th: the grenades by the stack carried, fists when they are gone (the three frags one sim)
        for (String g : List.of(FRAGS.get(0), FIRE_BOTTLE, PULSE)) {
            if (!only.isEmpty() && !g.matches(only)) continue;
            Battle.Weapon w = grenade(g);
            for (int n : STACKS) {
                stack = n;
                rnd = new Random(g.hashCode() + 100 + n);
                Map<String, Object> o = weapon(w, 0);
                o.put("carried", n);
                o.put("grenade", true);
                if (g.equals(PULSE)) o.put("for", "robots");   // 170 (the 111th): valued where it is used, against machines
                for (String name : FRAGS.contains(g) ? FRAGS : List.of(g)) ws.put(name + " (" + n + " carried)", o);
                @SuppressWarnings("unchecked") Map<String, Double> by = (Map<String, Double>) o.get("E_by");
                md.append(String.format(Locale.ROOT, "| %s (%d carried) | | | %.3f | %.3f | %.3f | %.3f | %.3f | %.1f | %s |%n", g, n,
                        (double) o.get("E"), by.getOrDefault("people", 0.0), by.getOrDefault("armoured", 0.0), by.getOrDefault("creatures", 0.0),
                        by.getOrDefault("robots", 0.0), (double) o.get("rounds_per_kill"), o.get("modes")));
            }
            stack = 0;
        }
        // 104th gaps: the clouds as accessories (the 96th: *"adding it to various weapons and seeing the difference"*): each reference
        // weapon with none, one and two carried, the same draws for each, thrown first where a tactic finds it better
        Map<String, Object> sup = new LinkedHashMap<>();
        for (String[] cl : new String[][]{{"Riot gas grenade", "gas"}, {"Smoke pot", "smoke"}}) {
            if (!only.isEmpty() && !cl[0].matches(only)) continue;
            Map<String, Object> byRef = new LinkedHashMap<>();
            // 170 (the 111th): the smoke is for the man who must cross open ground to them (it hides both sides alike, so a gunman
            // firing from where he stands gains nothing): the blade [mine]
            for (String rn : cl[1].equals("smoke") ? List.of(MELEE_REF) : SUPPORT_REFS) {
                Battle.Weapon rw = Battle.GEAR.get(rn);
                if (rw == null) throw new IllegalStateException("no weapon " + rn);
                Map<String, Object> e = new LinkedHashMap<>();
                e.put("min_str", rw.minStrength);
                e.put("melee", rw.melee());
                for (int n : CLOUD_STACKS) {
                    clouds = n; cloudKind = cl[1];
                    rnd = new Random(rn.hashCode() + 31L * cl[1].hashCode());
                    Map<String, Object> o = weapon(rw, 0);
                    Map<String, Object> one = new LinkedHashMap<>();
                    one.put("E", o.get("E")); one.put("E_f", o.get("E_f")); one.put("E_by", o.get("E_by")); one.put("modes", o.get("modes"));
                    e.put(String.valueOf(n), one);
                    @SuppressWarnings("unchecked") Map<String, Double> by = (Map<String, Double>) o.get("E_by");
                    md.append(String.format(Locale.ROOT, "| %s + %d %s | | | %.3f | %.3f | %.3f | %.3f | %.3f | %.1f | %s |%n", rn, n, cl[0],
                            (double) o.get("E"), by.getOrDefault("people", 0.0), by.getOrDefault("armoured", 0.0), by.getOrDefault("creatures", 0.0),
                            by.getOrDefault("robots", 0.0), (double) o.get("rounds_per_kill"), o.get("modes")));
                }
                clouds = 0; cloudKind = null;
                byRef.put(rn, e);
            }
            sup.put(cl[0], byRef);
        }
        // 104th gaps: the accessories, each on every reference gun it fits, with and without (the same draws); those with no part in
        // a fight here (a suppressor's quiet alone) are left out: gaps
        Map<String, Map<String, Object>> accBase = new LinkedHashMap<>();
        for (Map.Entry<String, Accessories.Effect> ae : Accessories.EFFECTS.entrySet()) {
            String an = ae.getKey();
            Accessories.Effect ef = ae.getValue();
            if (!only.isEmpty() && !an.matches(only)) continue;
            // 170 (the 111th): a suppressor is measured in the stealth scenario, a night sight in the dark, each against fists there
            boolean quiet = ef.quiet(), nightOnly = ef.night() && ef.perk().isEmpty() && ef.toHit() == 0 || Accessories.BEAM.containsKey(an);   // the 114th: a lamp in the dark
            if (!ef.attack().isEmpty() || (!quiet && !nightOnly && ef.perk().isEmpty() && ef.toHit() == 0 && !ef.fastReload() && ef.magazine() <= 1 && ef.bipod() == 0))
                continue;
            String scen = quiet ? "stealth" : nightOnly ? "dark" : null;
            scenario(scen);
            Map<String, Object> byRef = new LinkedHashMap<>();
            byRef.put("_runs", RUNS);   // the 114th: the noise threshold scales with the fights (fallout_fight_worth.support)
            if (scen != null) byRef.put("_e0", e0In.computeIfAbsent(scen, k -> { rnd = new Random(31 + k.hashCode()); return (Double) weapon(Battle.GEAR.get("Fists"), 0).get("E"); }));
            for (String rn : ACC_REFS) {
                Battle.Weapon rw = Battle.GEAR.get(rn);
                Production.Design gd = Production.DESIGNS.values().stream().filter(d -> d.name.equals(rn) && !d.group.equals("Accessories")).findFirst().orElse(null);
                if (rw == null || gd == null) throw new IllegalStateException("no gun " + rn);
                if (!Accessories.fits(an, rw, gd)) continue;
                Map<String, Object> e = new LinkedHashMap<>();
                e.put("min_str", rw.minStrength);
                e.put("melee", false);
                if (scen != null) e.put("for", scen);
                e.put("0", accBase.computeIfAbsent(rn + "|" + scen, k -> accRun(rw, null)));
                Map<String, Object> one = accRun(rw, an);
                e.put("1", one);
                byRef.put(rn, e);
                md.append(String.format(Locale.ROOT, "| %s + %s%s | | | %.3f (without %.3f) | | | | | | %s |%n", rn, an, scen == null ? "" : " (" + scen + ")",
                        (double) one.get("E"), (double) accBase.get(rn + "|" + scen).get("E"), one.get("modes")));
            }
            if (byRef.keySet().stream().anyMatch(k -> !k.startsWith("_"))) sup.put(an, byRef);
            scenario(null);
        }
        accName = null;
        gaps(only, sup, md);
        if (!sup.isEmpty()) all.put("support", sup);
        all.put("weapons", ws);
        Map<String, int[]> fs = new LinkedHashMap<>();
        for (Fighter f : FIGHTERS) fs.put(f.name(), f.a());
        all.put("fighters", fs);
        if (only.isEmpty() || System.getenv().containsKey("FALLOUTAK_SIM_ARMOUR")) {
            // the armours in parts (next22/parts.py): only those whose name FALLOUTAK_SIM_ARMOUR matches; empty or 1 = all
            String suits = System.getenv().getOrDefault("FALLOUTAK_SIM_ARMOUR", "").replaceAll("^1?$", ".*");
            Map<String, Object> as = new LinkedHashMap<>();
            rnd = new Random(11);
            double none = killTime(List.of());
            boolean blows = Data.SHIELDS.values().stream().anyMatch(Data.Shield::bulletsPass);   // the 99th: only for a shield bullets pass
            rnd = new Random(12);
            double noneM = blows ? killTime(List.of(), MELEE_THREATS) : 1;   // the 99th: against the brawler's blows
            Battle.Weapon ref = Battle.GEAR.get(REF);
            md.append("\n| armour | kg | AP | D (the fire a kill of him costs / unarmoured) | D against blows | O (his own kill rate) |\n|---|---|---|---|---|---|\n");
            Map<Integer, Double> eAt = new LinkedHashMap<>();
            for (Data.Armour a : Data.ARMOUR.values()) {
                if (!a.name().matches(suits)) continue;
                rnd = new Random(a.name().hashCode());
                double d = killTime(List.of(a.name())) / none;
                rnd = new Random(a.name().hashCode() + 1);
                double dm = blows ? killTime(List.of(a.name()), MELEE_THREATS) / noneM : 0;
                int ap = classAp(List.of(a.name()));   // 101st: the AP his armour's class takes from each fighter's own
                if (!eAt.containsKey(ap)) { rnd = new Random(8 + ap); eAt.put(ap, (Double) weapon(ref, ap).get("E")); }
                if (!eAt.containsKey(0)) { rnd = new Random(8); eAt.put(0, (Double) weapon(ref, 0).get("E")); }
                double o = eAt.get(ap) / eAt.get(0);
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("D", d); m.put("D_melee", dm); m.put("O", o); m.put("ap", ap);
                as.put(a.name(), m);
                md.append(String.format(Locale.ROOT, "| %s | %.1f | %d | %.3f | %.3f | %.3f |%n", a.name(), a.weightKg(), ap, d, dm, o));
            }
            for (Data.Armour a : Data.ARMOUR.values()) {   // the 114th: a partial set as a full suit of its own protection
                if (!a.name().matches(suits) || a.pieces().containsAll(HIT_SLOTS) || as.containsKey(a.name() + FULL)) continue;   // a suit is measured as it is; a lone piece (the boots too: TODO 123, they take their hits) as if it covered all
                String nm = a.name() + FULL;
                rnd = new Random(nm.hashCode());
                double d = killTime(List.of(nm)) / none;
                rnd = new Random(nm.hashCode() + 1);
                double dm = blows ? killTime(List.of(nm), MELEE_THREATS) / noneM : 0;
                int ap = classAp(List.of(a.name()));
                if (!eAt.containsKey(ap)) { rnd = new Random(8 + ap); eAt.put(ap, (Double) weapon(ref, ap).get("E")); }
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("D", d); m.put("D_melee", dm); m.put("O", eAt.get(ap) / eAt.get(0)); m.put("ap", ap); m.put("full", a.name());
                as.put(nm, m);
                md.append(String.format(Locale.ROOT, "| %s | | %d | %.3f | %.3f | %.3f |%n", nm, ap, d, dm, (double) m.get("O")));
            }
            // 48th: pieces are parts of a body; worn together as a set they compare with a whole armour (103)
            Map<String, List<String>> combos = new LinkedHashMap<>();
            combos.put("Ballistic helmet + Police vest + Ballistic leg plates", List.of("Ballistic helmet", "Police vest", "Ballistic leg plates"));
            combos.put("Ballistic helmet + Police vest + Ballistic leg plates + Army boots",
                    List.of("Ballistic helmet", "Police vest", "Ballistic leg plates", "Army boots"));
            combos.put("Ballistic helmet + Bio-silk vest + Ballistic leg plates + Army boots",
                    List.of("Ballistic helmet", "Bio-silk vest", "Ballistic leg plates", "Army boots"));
            for (Map.Entry<String, List<String>> e : combos.entrySet()) {
                if (!e.getKey().matches(suits)) continue;
                rnd = new Random(e.getKey().hashCode());
                double d = killTime(e.getValue()) / none;
                rnd = new Random(e.getKey().hashCode() + 1);
                double dm = blows ? killTime(e.getValue(), MELEE_THREATS) / noneM : 0;
                int ap = classAp(e.getValue());
                if (!eAt.containsKey(ap)) { rnd = new Random(8 + ap); eAt.put(ap, (Double) weapon(ref, ap).get("E")); }
                if (!eAt.containsKey(0)) { rnd = new Random(8); eAt.put(0, (Double) weapon(ref, 0).get("E")); }
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("D", d); m.put("D_melee", dm); m.put("O", eAt.get(ap) / eAt.get(0)); m.put("ap", ap); m.put("pieces", e.getValue());
                as.put(e.getKey(), m);
                md.append(String.format(Locale.ROOT, "| %s | | %d | %.3f | %.3f | %.3f |%n", e.getKey(), ap, d, dm, (double) m.get("O")));
            }
            all.put("armour", as);
            all.put("unarmoured_tpk", none);
        }
        if (only.isEmpty() || System.getenv().containsKey("FALLOUTAK_SIM_STATES")) {   // A3, the 148th: what a bad state costs a fighter
            Map<String, Object> ss = new LinkedHashMap<>();
            Battle.Weapon ref = Battle.GEAR.get(REF);
            rnd = new Random(11);
            double none = killTime(List.of());
            rnd = new Random(8);
            double e0 = (Double) weapon(ref, 0).get("E");
            md.append("\n| state | S P E C I A L | HP Max, taken | D (the fire a kill of him costs / well) | O (his own kill rate / well) |\n|---|---|---|---|---|\n");
            Map<String, Integer> once = new HashMap<>();
            for (String st : STATES) {
                Data.EffectRow e = Data.EFFECTS.get(st);
                Rules.Gas g = Rules.GASES.get(GAS_STATES.getOrDefault(st, ""));
                if (e == null && g == null) throw new IllegalStateException("no effect " + st);
                int[] mods = e != null ? e.mods().clone() : new int[]{0, g.p(), 0, 0, 0, 0, 0};
                int hit = g == null ? 0 : g.toHit(), ap = g == null ? 0 : g.ap();
                int taken = e == null ? 0 : once.merge(st.substring(st.indexOf(' ') + 1), (int) Math.round(e.other().getOrDefault("hp_once", 0.0)), Integer::sum);
                int maxLess = e == null ? 0 : (int) Math.round(e.other().getOrDefault("hp_max", 0.0));
                double d = 1;
                if (mods[Rules.S] != 0 || mods[Rules.E] != 0 || mods[Rules.A] != 0 || mods[Rules.L] != 0 || maxLess != 0 || taken != 0) {
                    targetState = mods.clone(); targetHp = new int[]{maxLess, taken};   // P, C, I: nothing of the man shot at moves
                    rnd = new Random(11);   // the same draws as the well man's: the difference is the state's
                    d = killTime(List.of()) / none;
                    targetState = null; targetHp = new int[2];
                }
                meState = mods.clone(); meHit = hit; meAp = ap;
                rnd = new Random(8);
                double o = (Double) weapon(ref, ap).get("E") / e0;
                meState = null; meHit = 0; meAp = 0;
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("D", d); m.put("O", o); m.put("mods", mods); m.put("hp_max", maxLess); m.put("hp_taken", taken);
                if (g != null) { m.put("to_hit", hit); m.put("ap", ap); }
                ss.put(st, m);
                md.append(String.format(Locale.ROOT, "| %s | %s%s | %d, %d | %.3f | %.3f |%n", st, java.util.Arrays.toString(mods),
                        g == null ? "" : ", to hit " + hit + ", AP " + ap, maxLess, taken, d, o));
            }
            all.put("states", ss);
        }
        if (only.isEmpty() || System.getenv().containsKey("FALLOUTAK_SIM_SHIELDS")) {   // 96th: the shields, armour from one side
            Map<String, Object> ss = new LinkedHashMap<>();
            Map<String, Double> noneBy = new LinkedHashMap<>(), e1By = new LinkedHashMap<>();
            Map<String, Map<String, Double>> e1F = new LinkedHashMap<>();
            rnd = new Random(11);
            noneBy.put("guns", killTime(List.of()));
            rnd = new Random(12);
            noneBy.put("melee", killTime(List.of(), MELEE_THREATS));
            rnd = new Random(13);
            noneBy.put("thrown", killTime(List.of(), THROWN_THREATS));
            for (String rn : List.of(SHIELD_REF, MELEE_REF)) {
                rnd = new Random(rn.hashCode());
                Map<String, Object> r1 = weapon(Battle.GEAR.get(rn), 0);
                e1By.put(rn, (Double) r1.get("E"));
                @SuppressWarnings("unchecked") Map<String, Double> f1 = (Map<String, Double>) r1.get("E_f");
                e1F.put(rn, f1);
            }
            md.append("\n| shield | against | D (held, his front) | O (his kill rate with his reference) |\n|---|---|---|---|\n");
            for (Data.Shield sd : Data.SHIELDS.values()) {
                boolean melee = sd.bulletsPass();   // the 99th: bullets pass it, its use is against blows
                String vs = melee ? "melee" : "guns", rn = melee ? MELEE_REF : SHIELD_REF;
                Battle.Weapon ref = Battle.GEAR.get(rn);
                targetShield = sd;
                rnd = new Random(sd.name().hashCode());
                double d = killTime(List.of(), melee ? MELEE_THREATS : THREATS) / noneBy.get(vs);
                wall = true;   // B1: in a wall of three; against thrown things
                rnd = new Random(sd.name().hashCode());
                double dw = killTime(List.of(), melee ? MELEE_THREATS : THREATS) / noneBy.get(vs);
                wall = false;
                rnd = new Random(sd.name().hashCode() + 1);
                double dt = killTime(List.of(), THROWN_THREATS) / noneBy.get("thrown");
                targetShield = null;
                myShield = sd;
                rnd = new Random(rn.hashCode());
                Map<String, Object> rw = weapon(ref, 0);
                double o = (Double) rw.get("E") / e1By.get(rn);   // 101st: the panel, a shield too heavy for some at its penalty
                Map<String, Double> of = new LinkedHashMap<>();
                @SuppressWarnings("unchecked") Map<String, Double> wf = (Map<String, Double>) rw.get("E_f");
                for (Map.Entry<String, Double> x : wf.entrySet()) of.put(x.getKey(), x.getValue() / e1F.get(rn).get(x.getKey()));
                myShield = null;
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("D", d); m.put("D_wall", dw); m.put("D_thrown", dt); m.put("O", o); m.put("O_f", of); m.put("min_str", sd.minStr()); m.put("ref", rn); m.put("vs", vs);
                ss.put(sd.name(), m);
                md.append(String.format(Locale.ROOT, "| %s | %s | %.3f (in a wall %.3f, thrown %.3f) | %.3f |%n", sd.name(), vs, d, dw, dt, o));
            }
            all.put("shields", ss);
            all.put("shield_ref_E", e1By);
        }
        all.put("source", "WorthSim (Falloutak src/test): " + panelText() + ", " + PRE + " + " + RUNS
                + " fights a cell; the panel's and the situations' weights MINE [EXAMPLE]");
        Files.createDirectories(out.toAbsolutePath().getParent());
        // the 118th: a fight the foes never fire back in (a suppressed shot unheard, the dark) gives an infinite E: written as
        // Infinity (Python's json reads it), never a lost run (sim109's full and support runs died here after 70 minutes)
        Files.writeString(out, new com.google.gson.GsonBuilder().setPrettyPrinting().serializeSpecialFloatingPointValues().create().toJson(all));
        if (CELLS) md.append("\n| weapon | target | situation | mode | turns a kill | enemy fire a kill | rounds a kill |\n|---|---|---|---|---|---|---|\n").append(cellLog);
        Files.writeString(Path.of(out.toString().replaceAll("\\.json$", "") + ".md"), md.toString());
    }
}
