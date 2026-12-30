package cz.lollywood.falloutak;

import java.util.ArrayList;
import java.util.List;

/**
 * What a robot leaves (OPEN 22, RULED 11-29: Marek *"your ideas are good. Yes, it works."*; `05d-MACHINES`, `09h` §4c) [the numbers
 * mine, EXAMPLE]. Pure Java: the tests run it.
 * <ul>
 *   <li><b>a wreck</b> (0 HP) is stripped for Salvage of its tier at R2 ({@value #RARITY}: it still ran, so it was shielded from the EMP
 *   and its parts work, Marek 11-29: *"there should be possible to find T4 electronics and machinery in that salvage"*; the base's
 *   recipes *Strip a machine wreck* and *Strip a military wreck* take two units into Electronics and Machinery of its tier;
 *   {@code salvage_tier} in `arena-foes.json`: III the work, security,
 *   scurry, hover and lifter robots, "vehicles, machines"; IV the humanoids, the pacifier, the tracked, the behemoth and the turret,
 *   "electronics, military hardware"), one unit a {@value #KG_A_UNIT} kg of its mass (at least one), with its gun at its condition and
 *   its rounds;</li>
 *   <li><b>a stopped one</b> (its CPU and power switched off by an EMP, whole): twice the Salvage, or <b>taken whole to the base</b>,
 *   where it waits among the captives' pages until a character wakes it (`09h` §4c: *power, Computer Science to change its order,
 *   Engineering to mend it*): one unit of Power II or better from the store (a car battery), Engineering and Computer Science of at least
 *   {@link #need} each (sure at the need, no roll: critical actions), and it joins a group as a Basic Robot, a worker that needs power,
 *   not food ({@link Meals#npcFactors}); or it is stripped there for the stopped one's Salvage.</li>
 * </ul>
 */
final class Machines {
    private Machines() { }

    /** The mass a unit of Salvage stands for. */
    static final double KG_A_UNIT = 50;
    static final String SALVAGE = "Salvage";
    /** A wreck's rarity: its parts work (the world's own Salvage, R1, is fried by the EMP). */
    static final int RARITY = 2;
    /** The activity of a stopped machine kept in the base. */
    static final String STOPPED = "Stopped";
    /** The power a waking takes: a unit of this tier or better. */
    static final int POWER_TIER = 2;
    /** The species a woken machine works as (`species.json`). */
    static final String SPECIES = "Basic Robot";

    /** Its Salvage units: one a 50 kg (at least one), twice that whole. */
    static int salvage(double massKg, boolean whole) {
        int n = Math.max(1, (int) Math.round(Math.max(0, massKg) / KG_A_UNIT));
        return whole ? 2 * n : n;
    }

    /** The name its Salvage goes by (the catalogue's rows: Salvage III R2, IV R2): the parts that are carried, not the wreck (RULED 11-29, TODO 56). */
    static String salvageName(int tier) { return tier >= 4 ? "Military robot salvage" : "Robot salvage"; }
    /** What of it nobody carries off. */
    static final String STAYS = "the frame, the plates and the dead parts stay lying";

    /** Waking it: Engineering and Computer Science of at least this, by its Salvage tier (III 40, IV 60). */
    static int need(int tier) { return tier >= 4 ? 60 : 40; }

    /** Its Salvage tier by its statblock (3 if unknown). */
    static int tier(String foe) {
        Arena.Foe f = Arena.FOES.get(foe);
        return f == null || f.salvageTier() < 3 ? 3 : Math.min(4, f.salvageTier());
    }

    /** Its mass by its statblock. */
    static double mass(String foe) {
        Arena.Foe f = Arena.FOES.get(foe);
        return f == null ? Rules.BODY_KG : f.massKg();
    }

    /** The stopped machines kept in the base. */
    static List<Population.Person> of(Population pop) {
        List<Population.Person> l = new ArrayList<>();
        for (Population.Person p : pop.people) if (p.machine) l.add(p);
        return l;
    }

    /** A stopped machine taken whole: one of the base's people, in no group, doing nothing until it is woken. */
    static Population.Person keep(Population pop, String name, String foe, int[] a, int hp, int hpMax, double now) {
        Population.Person p = new Population.Person();
        String n = name == null || name.isBlank() ? "Machine" : name;
        for (int k = 2; pop.person(n) != null; k++) n = name + " (" + k + ")";
        p.name = n;
        p.machine = true;
        p.species = SPECIES;
        p.from = foe == null ? "" : foe;
        p.a = a == null || a.length != 7 ? new int[]{5, 5, 5, 1, 5, 5, 5} : a.clone();
        p.hpMax = Math.max(1, hpMax);
        p.hp = Math.max(1, Math.min(p.hpMax, hp));
        p.since = now;
        p.activity = STOPPED;
        p.state = "stopped";
        pop.people.add(p);
        return p;
    }

    /** Why this character cannot wake it, or null: the power in the store, his Engineering and Computer Science. */
    static String cannotWake(int tier, double engineering, double computers, boolean power) {
        List<String> l = new ArrayList<>();
        int need = need(tier);
        if (!power) l.add("no power: a unit of Power II or better in the store (a car battery)");
        if (engineering < need) l.add("Engineering " + Math.round(engineering) + " of " + need + " to mend it");
        if (computers < need) l.add("Computer Science " + Math.round(computers) + " of " + need + " to change its order");
        return l.isEmpty() ? null : String.join("; ", l);
    }

    /** Woken: a Basic Robot of the group from now on. */
    static void wake(Population.Person p, String group) {
        p.machine = false;
        p.species = SPECIES;
        p.group = group;
        p.activity = "Idling";
        p.state = "";
    }

    static String describe(Population.Person p) {
        int t = tier(p.from);
        return "a stopped " + (Arena.FOES.containsKey(p.from) ? Arena.FOES.get(p.from).name() : "machine") + ", " + Math.round(mass(p.from))
                + " kg: wake it (a battery, Engineering and Computer Science " + need(t) + ") or strip it for " + salvage(mass(p.from), true)
                + " " + SALVAGE + " " + (t >= 4 ? "IV" : "III") + " R" + RARITY;
    }
}
