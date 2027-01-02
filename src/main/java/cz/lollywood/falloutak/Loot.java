package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.line;
import static cz.lollywood.falloutak.Menus.say;
import static cz.lollywood.falloutak.Menus.tellGm;

/**
 * THE FIELD AFTER A FIGHT (`09d` round 4, Marek 11-24: *"in case of battle map, I think it would be best to allow to loot every
 * killed/downed creature. Survival could be used to do butchering here, Medical to do healing or extractions (genes, replacement organs
 * etc)."*; round 5: *"How much you get depends on skill and higher skill may give you harder to get resources. Players may also select
 * what to priorize (if some extraction may damage other parts)."*). Every body the fight left (dead, or down and dying) on the field the
 * party held, each once, from the Travel menu after the fight. EVERY CHECK IS A COMPARISON, NEVER A ROLL (02c, RULED 11-14): the skill
 * against the need [every form and number here mine, EXAMPLE]:
 * <ul>
 *   <li><b>search</b> a person: his weapon (the pistol, the bow, the machete he fought with) at its condition, the rounds or arrows he
 *   had left (they hoard them, 09d round 5);</li>
 *   <li><b>butcher</b> any body, a man's too, by one law ({@link Harvest}, the 214th), with a PRIORITY ({@link Focus}): the meat share grows with the skill (half at 0, all at
 *   100), fat 15 % of the meat; the hide, the sinew, the bones and the kind's SPECIAL PARTS (the Radmie's venom, the Trhač's pollen, the
 *   spider's silk, the Ropák's oil, claws and tusks) each need a level; the priority's own parts need {@value #FOCUS} less, the others
 *   10 more, and a FRAGILE part is ruined unless it was put first (parts first costs a tenth of the meat); Hunter doubles the yield
 *   (02c); 20 minutes + 1 a kg;</li>
 *   <li><b>treat</b> a dying one: Medicine against 30 + 20 x how deep he is below 0 HP (to −Endurance); it lives, stabilised (a captive:
 *   the GM's), else it dies under the hands; or <b>finish it off</b>;</li>
 *   <li><b>a tissue sample</b> (Medicine 20, 15 minutes): its genes for the base's research (gene research is parked);</li>
 *   <li><b>donor organs</b> from a person ({@link #ORGANS}; 09e §4.2, RULED round 5: *"Donor organs as a T II - yes"*): the kidneys,
 *   the liver, the heart, the lungs, the corneas, skin, each its Medicine level and the hours it keeps cold, with his blood group; taking
 *   the heart or the lungs ends a dying one. A creature's organ is rejected within hours (only the gene-edited pig line's works).</li>
 * </ul>
 * A passed check pays its difficulty, at least 10 (06b §2): the hardest part taken. The field is left when the party sets out again.
 */
final class Loot {
    private Loot() {}

    static final Set<String> PEOPLE = Set.of("raider", Peoples.SHOW, "raider-bow", "raider-melee", "patrol", "trader", "league");
    static final double FAT_SHARE = 0.15;
    /** How much less the priority's own parts need, and how much more the others do [mine, EXAMPLE]. */
    static final int FOCUS = 15, OFF_FOCUS = 10;
    static final int HIDE_NEED = 25, SINEW_NEED = 20, BONES_NEED = 15, SAMPLE_NEED = 20;

    /** The butcher's priority (09d round 5): the meat and fat, the hide and sinew, or the parts (bones, glands, claws). */
    enum Focus { MEAT, HIDE, PARTS }

    /** A donor organ: its name, the Medicine it needs, how many, how long it keeps cold, whether taking it ends a living donor [real hours]. */
    record Organ(String name, int need, int count, String keeps, boolean ends) {}

    static final List<Organ> ORGANS = List.of(
            new Organ("kidney", 40, 2, "24-36 hours", false),
            new Organ("liver", 60, 1, "12 hours", false),
            new Organ("heart", 70, 1, "4-6 hours", true),
            new Organ("lungs", 70, 1, "6-8 hours", true),
            new Organ("corneas", 30, 2, "a week (no drugs needed)", false),
            new Organ("skin", 30, 1, "weeks, dried (no drugs needed)", false),
            new Organ("arm", 50, 2, "6 hours, cold", false));   // 09e §6: a donor's limb, a T II graft (RULED round 2)

    /** One body on the field. */
    static final class Body {
        final String name, foe;
        final boolean person;
        boolean dead;
        final double meatKg;
        final int hides, hpMax, hp, endurance;
        /** Its kill XP by its statblock (TODO 41). */
        final long xp;
        /** His weapon (its name, condition in %, 0 = none or destroyed) and the rounds or arrows he had (09d round 5). */
        final String weapon;
        final boolean bow;
        final double gunCond;
        /** 300: the weapon of his other hand ("" none), its condition. */
        final String second;
        final double secondCond;
        final int rounds;
        boolean searched, butchered, treated, sampled, bled;
        /** The 214th, *Snatcher*: choked or beaten down by one who meant to take him alive. */
        final boolean spared;
        /** TODO 51: the half litres of its blood drunk ({@link Bodies#left}). */
        int drunk;
        /** TODO 34: the pieces he wore (a raider's own), each at its condition. */
        List<Character.Worn> worn = List.of();
        /** 05d round 7, the dart: asleep (alive, taken unhurt), or it ran off the map with the dose in it (a TRAIL: followed by Survival
         *  it is found asleep, else lost); taken alive. */
        boolean asleep, trail, lost, taken;
        /** `04j` §7h (0.111.0): the double dose stopped his breathing; naloxone saves him, else he is dead within {@code breathLeft}
         *  rounds of the fight's end (the field's clock starts at its first look: {@code breathUntil}, in the clock's hours). */
        boolean breathless;
        int breathLeft;
        double breathUntil = Double.NaN;
        /** Out of the fight at its end and alive (knocked out, in the net, his gun gone): surrendered (Marek 11-27), taken alive or finished. */
        boolean surrendered;
        /** A robot (TODO 28): wrecked, not dead; stopped by its EMP = whole, for salvage; stripped or taken whole (OPEN 22). */
        boolean machine, stopped, stripped, kept;
        /** Its mass and its Salvage tier (OPEN 22, {@link Machines}). */
        final double massKg;
        final int salvageTier;
        final Set<String> organs = new java.util.HashSet<>();
        /** The 214th: the implants still in him ({@link Harvest#implant}). */
        final List<Harvest.Metal> metal = new ArrayList<>();
        /** A person's blood group (the donor organ's match), drawn by Central Europe's shares [EXAMPLE]. */
        final String blood;
        /** His attributes (a captive's own sheet, TODO 14). */
        final int[] a;
        /** What it was born with ({@link WildGenes#live}); -1 = never looked at. */
        final int seed;

        Body(Battle.Target t, Random rnd) {
            name = t.name; foe = t.foe; person = PEOPLE.contains(t.foe); dead = t.dead; meatKg = t.meatKg; hides = t.hides; hpMax = t.hpMax;
            hp = t.hp; endurance = Math.max(1, t.a[Rules.E]); a = t.a.clone(); xp = Battle.xpOf(t);
            weapon = person || t.machine ? t.weaponName : "";   // OPEN 22: a robot's gun stays with its wreck
            bow = t.gun != null && t.gun.skill.equals("Bows") && !t.weaponName.equals(Battle.KNIFE.name) && t.weaponName.equals(t.gun.name);
            boolean ranged = t.gun != null && t.weaponName.equals(t.gun.name);
            gunCond = !person && !(t.machine && ranged) || t.broken ? 0 : ranged ? Math.max(1, 100 * t.gunHealth / t.gun.maxHealth) : 30 + rnd.nextInt(41);
            rounds = (person || t.machine) && ranged ? Math.max(0, t.ammo) + Math.max(0, Math.min(99, t.reserve)) : 0;
            second = person && t.second != null ? t.second.name : "";   // 300
            secondCond = Math.max(1, 100 * t.secondCond);
            massKg = t.massKg;
            seed = t.geneSeed;   // the 249th: the sample holds the genes it fought with
            salvageTier = t.machine ? Machines.tier(t.foe) : 0;
            blood = person ? bloodGroup(rnd) : "";
            asleep = !t.dead && t.asleep;
            surrendered = !t.machine && !t.dead && !t.escaped && !t.asleep && !t.dying() && t.outOfIt();   // TODO 28: a robot is no captive
            stopped = t.machine && t.stopped && !t.dead; machine = t.machine;
            trail = t.escaped && !t.dead && t.sedatedAt >= 0;
            worn = person ? t.worn : List.of();
            metal.addAll(t.metal);
            spared = t.spared;
        }

        boolean creature() { return !person; }

        String state() {
            List<String> l = new ArrayList<>();
            if (trail && !asleep && !dead) return lost ? "the trail lost" : "ran off with your dart in " + (person ? "him" : "it") + ": a trail to follow";
            l.add(dead ? (machine ? "wrecked" : "dead") : stopped ? "stopped, whole (for salvage)" : taken ? "taken alive"
                    : breathless ? "asleep, NOT BREATHING (the double dose): naloxone now" : asleep ? "asleep"
                    : surrendered ? "surrendered" : treated ? "stabilised" : "dying");
            if (stripped) l.add("stripped");
            if (kept) l.add("taken whole to the base");
            if (searched) l.add("searched");
            if (butchered) l.add("butchered");
            if (sampled) l.add("sampled");
            if (!organs.isEmpty()) l.add("organs taken: " + String.join(", ", organs));
            return String.join(", ", l);
        }
    }

    /** Central Europe's blood groups by share (A+ 36, O+ 31, B+ 14, AB+ 6, A− 6, O− 5, B− 1.5, AB− 0.5) [inf, EXAMPLE]. */
    static String bloodGroup(Random rnd) {
        String[] g = {"A+", "O+", "B+", "AB+", "A-", "O-", "B-", "AB-"};
        double[] w = {36, 31, 14, 6, 6, 5, 1.5, 0.5};
        double u = rnd.nextDouble() * 100, acc = 0;
        for (int k = 0; k < g.length; k++) { acc += w[k]; if (u < acc) return g[k]; }
        return "A+";
    }

    static final List<Body> bodies = new ArrayList<>();
    /** The fight's party (the kill XP of one found asleep after it). */
    static final List<java.util.UUID> team = new ArrayList<>();
    /** Following a darted one's trail [mine, EXAMPLE: the dose drops it within ~3 minutes, a few hundred metres off]: Survival, 20 min. */
    static final int TRAIL_NEED = 30;

    /** The fight's bodies: every figure dead or dying on the field (not one that got away, nor an ally of convenience still standing). */
    static int collect(Battle.Fight f, Random rnd) {
        bodies.clear();
        team.clear();
        team.addAll(f.members);
        for (Battle.Target t : f.targets.values())
            if (t.owner != null || t.tamed || t.beastOf != null || t.wheels != null || t.prize != null) continue;   // TODO 28: a player's own drone goes back into his gear, or is lost: never a body to strip [mine]; 12-08 (8): nor the tamed, nor a war beast
            else if (!t.escaped && (t.dead || t.dying() || t.asleep || t.outOfIt()) || t.escaped && !t.dead && t.sedatedAt >= 0) {
                Body x = new Body(t, rnd);
                if (!t.dead && t.breathStopAt >= 0) { x.breathless = true; x.breathLeft = Math.max(1, t.breathStopAt - f.round); }
                bodies.add(x);
            }
        return bodies.size();
    }

    /** `04j` §7h: the breathing stage's clock on the field ({@link Battle#BREATH_ROUNDS} rounds of 6 s from the fight's end): it starts
     *  at the field's first look; past it the one not breathing is dead. True if he died now. */
    static boolean settleBreath(Character c, Body x) {
        if (!x.breathless || x.dead) return false;
        if (Double.isNaN(x.breathUntil)) { x.breathUntil = c.now() + x.breathLeft * 6.0 / 3600; return false; }
        if (c.now() <= x.breathUntil) return false;
        x.breathless = false;
        x.asleep = false;
        x.dead = true;
        return true;
    }

    /** Naloxone from the pack into one the double dose left not breathing: he breathes again and sleeps on (taken alive) [mine]. */
    static String naloxone(FalloutakPlugin pl, Player p, Body x) {
        Character c = pl.character(p);
        if (settleBreath(c, x)) return x.name + " stopped breathing for good before you reached " + (x.person ? "him" : "it") + ": dead.";
        if (!x.breathless || x.dead) return "! " + x.name + " breathes: no naloxone needed";
        if (!Meds.takeChem(p, "Naloxone")) return "! no naloxone in your pack: " + x.name + " has seconds left";
        x.breathless = false;
        return "Naloxone into " + x.name + ": " + (x.person ? "he" : "it") + " breathes again and sleeps on. Take " + (x.person ? "him" : "it")
                + " alive." + spend(c, 0.5);
    }

    static void clear() { bodies.clear(); }

    /** A level the skill reaches (the comparison of 02c's ruled skill check). */
    static boolean reaches(Character c, String skill, int need) { return c.skill(skill) >= need; }

    /** A part's need under a priority: its own {@value #FOCUS} less, another's {@value #OFF_FOCUS} more, none as it is. */
    static int need(int base, Focus own, Focus focus) { return focus == null ? base : focus == own ? base - FOCUS : base + OFF_FOCUS; }

    /** A creature's special parts (`data/arena-foes.json`). */
    static List<Arena.Part> parts(Body x) {
        Arena.Foe f = Arena.FOES.get(x.foe);
        return f == null ? List.of() : f.parts();
    }

    // ------------------------------------------------------------------ the menus
    static void menu(FalloutakPlugin pl, Player p) {
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        for (Body x : bodies) if (settleBreath(pl.character(p), x)) say(p, x.name + " stopped breathing for good: the double dose, and no naloxone. Dead.");
        lines.add(line("The field after the fight: " + bodies.size() + " bod" + (bodies.size() == 1 ? "y" : "ies") + ". Each can be searched or butchered, "
                + "treated or sampled once; the time it takes is yours. Your skill decides how much you get, and what.", NamedTextColor.GOLD));
        for (Body x : bodies) b.add(btn(x.name + " (" + x.state() + ")", x.person ? "a person: search, treat, samples, organs, blood, implants, the rest of him" : x.machine ? "a machine: strip it for salvage" + (x.stopped ? ", or take it whole" : "")
                : "a creature: butcher, treat, samples",
                q -> body(pl, q, x)));
        b.add(btn("Leave the field", "the bodies stay behind", q -> { clear(); say(q, "You leave the field."); back(pl, q); }));
        Menus.menu(p, "The field", lines, b, q -> back(pl, q));
    }

    /** In the shut shelter there is no Travel page yet (the 194th): the field is on the Actions' own. */
    static boolean indoors(FalloutakPlugin pl, Player p) { return !ShelterPeople.open(pl, p, "outside"); }

    private static void back(FalloutakPlugin pl, Player p) { if (indoors(pl, p)) Menus.actions(p); else Travel.menu(pl, p); }

    static void body(FalloutakPlugin pl, Player p, Body x) {
        Character c = pl.character(p);
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        if (settleBreath(c, x)) say(p, x.name + " stopped breathing for good: the double dose, and no naloxone. Dead.");
        lines.add(line(x.name + ": " + x.state() + (x.person ? "; blood group " + x.blood : "") + ".", NamedTextColor.GOLD));
        if (x.breathless && !x.dead)   // `04j` §7h: seconds, so first
            b.add(btn("Naloxone, now (from your pack)", "the double dose stopped " + (x.person ? "his" : "its") + " breathing: anything else first and "
                    + (x.person ? "he" : "it") + " dies", q -> { say(q, naloxone(pl, q, x)); body(pl, q, x); }));
        if (x.trail && !x.lost && !x.asleep) {   // first found: the dart's dose drops it a few minutes off
            b.add(btn("Follow the trail (Survival " + trailNeed(pl) + ")", "your Survival " + Math.round(c.skill("Survival")) + ", 20 minutes: found asleep, or the trail is lost",
                    q -> { say(q, track(pl, q, x)); body(pl, q, x); }));
        }
        if (x.trail && !x.asleep || x.taken) {
            b.add(btn("Back to the field", bodies.size() + " bodies", q -> menu(pl, q)));
            Menus.menu(p, "The field: " + x.name, lines, b, q -> menu(pl, q));
            return;
        }
        if ((x.asleep || x.surrendered) && !x.dead && !x.breathless)
            b.add(btn("Take " + (x.person ? "him" : "it") + " alive (bound)", (x.person ? "a captive" : "for the pens or the lab") + ": the GM places " + (x.person ? "him" : "it"),
                    q -> { say(q, takeAlive(pl, q, x)); body(pl, q, x); }));
        if (x.machine && !x.stripped && !x.kept) {   // OPEN 22
            int n = Machines.salvage(x.massKg, x.stopped && !x.dead);
            b.add(btn("Strip it for salvage", n + " " + Machines.salvageName(x.salvageTier) + " (Salvage " + (x.salvageTier >= 4 ? "IV" : "III") + " R2: the parts that work; " + Machines.STAYS + ")"
                    + (x.gunCond > 0 && !x.weapon.isEmpty() ? ", its " + x.weapon : "") + (x.rounds > 0 ? ", " + x.rounds + " rounds" : "") + "; half an hour",
                    q -> { say(q, strip(pl, q, x)); body(pl, q, x); }));
            if (x.stopped && !x.dead)
                b.add(btn("Take it whole to the base", "it waits there to be woken (a battery, Engineering and Computer Science " + Machines.need(x.salvageTier)
                        + "): a Basic Robot for a group; its " + Math.round(x.massKg) + " kg: the big ones need a cart, the GM's", q -> { say(q, keep(pl, q, x)); body(pl, q, x); }));
        }
        Risen.bodyButton(pl, p, x, b);   // TODO 47
        if (x.dead && Bodies.takesBlood(c) && Bodies.left(x) > 0 && Bodies.noBlood(c) == null)   // TODO 51
            b.add(btn("Drink its blood (" + Txt.f(Bodies.left(x) * Bodies.BLOOD_L) + " l left)", "half a litre: a portion of food and its water", q -> { say(q, Bodies.from(c, x)); body(pl, q, x); }));
        if (x.person && !x.searched)
            b.add(btn("Search him", "his " + (x.weapon.isEmpty() ? "weapon" : x.weapon) + " and what he had left", q -> { say(q, search(pl, q, x)); body(pl, q, x); }));
        if (!x.machine && !x.butchered && (x.creature() || x.dead) && Harvest.Carcass.of(x).anything()) {   // the 214th: one way for every body
            String it = x.person ? "Cut him up" : "Butcher it", skin = x.person ? "skin" : "hide";
            lines.add(line(Harvest.preview(c, Harvest.Carcass.of(x)) + (x.person || Harvest.SAPIENT.contains(x.foe) ? " " + (x.person ? "He was a man" : "It could speak") + "; whoever sees you will not forget it." : ""), NamedTextColor.GRAY));
            if (c.hasPerk(Harvest.PERK)) b.add(btn(it, "Nothing Wasted: all of it as if put first, a quarter more, twice the glands, " + Math.round(Harvest.minutes(Harvest.Carcass.of(x), null, true)) + " minutes", q -> { say(q, Harvest.cut(pl, q, x, null)); body(pl, q, x); }));
            else {
                b.add(btn(it + ": meat first", "more meat, quicker; the rest needs " + OFF_FOCUS + " more, a fragile part is ruined", q -> { say(q, Harvest.cut(pl, q, x, Focus.MEAT)); body(pl, q, x); }));
                b.add(btn(it + ": " + skin + " first", "skinned slowly (+20 min): the " + skin + " and the sinew need " + FOCUS + " less", q -> { say(q, Harvest.cut(pl, q, x, Focus.HIDE)); body(pl, q, x); }));
                b.add(btn(it + ": the inside first", "the bones, the innards" + (parts(x).isEmpty() ? "" : ", glands, claws") + " need " + FOCUS + " less (+15 min)", q -> { say(q, Harvest.cut(pl, q, x, Focus.PARTS)); body(pl, q, x); }));
            }
        }
        if (!x.dead && !x.treated && x.hp <= 0) {
            b.add(btn("Treat " + (x.person ? "him" : "it") + " (Medicine " + treatNeed(x) + ")", "your Medicine " + Math.round(c.skill("Medicine"))
                    + ": " + Try.odds(c.skill("Medicine"), treatNeed(x)) + " to keep " + (x.person ? "him alive (a captive)" : "it alive") + (reaches(c, "Medicine", treatNeed(x)) ? "" : "; failed, " + (x.person ? "he" : "it") + " dies"),
                    q -> { say(q, treat(pl, q, x)); body(pl, q, x); }));
        }
        if (!x.dead && !x.treated)
            b.add(btn("Finish " + (x.person ? "him" : "it") + " off", "dead", q -> { x.dead = true; say(q, x.name + " is dead."); body(pl, q, x); }));
        if (!x.sampled && !x.machine)
            b.add(btn("Take a tissue sample (Medicine " + SAMPLE_NEED + ")", "15 minutes, " + Try.odds(c.skill("Medicine"), SAMPLE_NEED) + ": read at the base's gene bank", q -> { say(q, sample(pl, q, x)); body(pl, q, x); }));
        if (x.person && !x.treated) {
            for (Organ o : ORGANS) {
                if (x.organs.contains(o.name())) continue;
                b.add(btn("Take the " + o.name() + " (Medicine " + o.need() + ")", Try.odds(c.skill("Medicine"), o.need()) + "; keeps " + o.keeps() + ", blood group " + x.blood + (o.ends() && !x.dead ? "; it ends him" : "") + (reaches(c, "Medicine", o.need()) ? "" : "; failed, it is spoiled"),
                        q -> { say(q, organ(pl, q, x, o.name())); body(pl, q, x); }));
            }
        }
        if (x.dead) for (Harvest.Metal m : List.copyOf(x.metal))   // the 214th
            b.add(btn("Take out his " + m.text(), "at your Medicine it costs it " + Math.round(Rules.salvageLoss(c.skill("Medicine"))) + " % of its condition; " + Harvest.MINUTES + " minutes", q -> { say(q, Harvest.implant(pl, q, x, m)); body(pl, q, x); }));
        if (Flesh.bags(x) > 0)   // the 213th
            b.add(btn("Draw his blood (Medicine " + Flesh.BLOOD_NEED + ")", Flesh.bags(x, c) + " blood bags: what has not clotted yet; 20 minutes, " + Try.odds(c.skill("Medicine"), Flesh.BLOOD_NEED), q -> { say(q, Flesh.bleed(pl, q, x)); body(pl, q, x); }));
        b.add(btn("Back to the field", bodies.size() + " bodies", q -> menu(pl, q)));
        Menus.menu(p, "The field: " + x.name, lines, b, q -> menu(pl, q));
    }

    // ------------------------------------------------------------------ the actions
    /** The minutes pass for the one who works (part 4's survival runs). */
    private static String spend(Character c, double minutes) {
        String r = Hud.pass(c, minutes);
        return r == null ? "" : " " + r;
    }

    /** Into his inventory; what does not fit falls at his feet (the forage's catch too, TODO 94). */
    static void give(Player p, List<ItemStack> l) {
        for (ItemStack it : l) for (ItemStack rest : p.getInventory().addItem(it).values()) p.getWorld().dropItem(p.getLocation(), rest);
    }

    /** The first design of this name (the weapons and arrows a raider carries). */
    static Production.Design named(String name) {
        for (Production.Design d : Production.DESIGNS.values()) if (d.name.equals(name)) return d;
        return null;
    }

    /** The rounds a raider's gun leaves (05d round 1: its calibre): the lowest-tier load of its category, his remanufactured ones. */
    static Production.Design roundsFor(String weapon) {
        Battle.Weapon w = Battle.GEAR.get(weapon);
        String kind = w != null && !w.ammoKind.isEmpty() ? w.ammoKind : "9x19 rounds";
        Production.Design best = null;
        for (Production.Design d : Production.DESIGNS.values())
            if (d.category.equals(kind) && (best == null || d.tier < best.tier)) best = d;
        return best;
    }

    static String search(FalloutakPlugin pl, Player p, Body x) {
        if (!x.person || x.searched) return "! nothing to search";
        x.searched = true;
        List<ItemStack> got = new ArrayList<>();
        Production.Design gun = x.weapon.isEmpty() ? null : named(x.weapon);
        Production.Design rounds = x.bow ? named("Metal-headed arrows") : roundsFor(x.weapon);
        if (x.gunCond > 0 && gun != null) got.add(Items.made(gun, 1, x.gunCond));
        Production.Design second = x.second.isEmpty() ? null : named(x.second);   // 300
        if (second != null) got.add(Items.made(second, 1, x.secondCond));
        if (x.rounds > 0 && rounds != null) for (int n = x.rounds; n > 0; n -= 64) got.add(Items.made(rounds, Math.min(64, n), 100));
        for (Character.Worn w : x.worn) got.add(Items.piece(w));   // TODO 34: what he wore
        give(p, got);
        return got.isEmpty() ? "Nothing on " + x.name + " worth taking." : "On " + x.name + ": " + (x.gunCond > 0 && gun != null ? "his " + x.weapon + " (" + Math.round(x.gunCond) + " %)" : "no weapon") + (second == null ? "" : ", a second weapon, the " + x.second + " (" + Math.round(x.secondCond) + " %)")
                + (x.rounds > 0 ? ", " + x.rounds + (x.bow ? " arrows" : " rounds") : "") + pieces(x.worn) + ".";
    }

    /** TODO 34: ", his Raider Armor (chest 62 %, legs 71 %)": the pieces a search took, by set. */
    static String pieces(List<Character.Worn> worn) {
        if (worn.isEmpty()) return "";
        Map<String, List<String>> by = new LinkedHashMap<>();
        for (Character.Worn w : worn) by.computeIfAbsent(w.set(), k -> new ArrayList<>()).add(w.slot().toLowerCase(Locale.ROOT) + " " + Math.round(w.condition()) + " %");
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, List<String>> e : by.entrySet()) b.append(", his ").append(e.getKey()).append(" (").append(String.join(", ", e.getValue())).append(")");
        return b.toString();
    }

    /** OPEN 22: a robot stripped on the field: its Salvage (twice from a stopped one), its gun and its rounds into the pack. */
    static String strip(FalloutakPlugin pl, Player p, Body x) {
        if (!x.machine || x.stripped || x.kept) return "! nothing to strip";
        x.stripped = true;
        Research.deed("machine-vision", 1);   // TODO 295
        int n = Machines.salvage(x.massKg, x.stopped && !x.dead);
        boolean twice = Feats.doubleLoot(pl.character(p));   // TODO 58
        if (twice) n *= 2;
        String name = Machines.salvageName(x.salvageTier);
        List<ItemStack> got = new ArrayList<>();
        for (int k = n; k > 0; k -= 64) got.add(Items.make(Items.thingId(Machines.SALVAGE, x.salvageTier, Machines.RARITY, name), Math.min(64, k)));
        Production.Design gun = x.weapon.isEmpty() ? null : named(x.weapon);
        Production.Design rounds = roundsFor(x.weapon);
        if (x.gunCond > 0 && gun != null) got.add(Items.made(gun, 1, x.gunCond));
        if (x.rounds > 0 && rounds != null) for (int k = x.rounds; k > 0; k -= 64) got.add(Items.made(rounds, Math.min(64, k), 100));
        give(p, got);
        return "You strip " + x.name + (x.stopped && !x.dead ? " (whole, so twice the parts)" : "") + (twice ? " (DOUBLE LOOT)" : "") + ": " + n + " " + name + " (Salvage " + (x.salvageTier >= 4 ? "IV" : "III") + " R2: in the base four are taken apart to Electronics and Machinery "
                + (x.salvageTier >= 4 ? "IV" : "III") + "; " + Machines.STAYS + ")"
                + (x.gunCond > 0 && gun != null ? ", its " + x.weapon + " (" + Math.round(x.gunCond) + " %)" : "") + (x.rounds > 0 && rounds != null ? ", " + x.rounds + " rounds" : "")
                + "." + spend(pl.character(p), 30);
    }

    /** OPEN 22: a stopped robot taken whole: one of the base's people, stopped, until a character wakes it ({@link Machines}). */
    static String keep(FalloutakPlugin pl, Player p, Body x) {
        if (!x.machine || !x.stopped || x.dead || x.stripped || x.kept) return "! nothing whole to take";
        x.kept = true;
        Machines.keep(pl.roster.pop, x.name, x.foe, x.a, x.hp, x.hpMax, pl.roster.pop.worldHours);
        pl.roster.save();
        tellGm("the field: " + p.getName() + " took the stopped " + x.name + " (" + x.foe + ", " + Math.round(x.massKg) + " kg) whole to the base");
        return "You take " + x.name + " whole: in the base it waits to be woken (Actions, Captives and machines: a battery, Engineering and Computer Science "
                + Machines.need(x.salvageTier) + "), a Basic Robot for a group; or strip it there." + spend(pl.character(p), 20);
    }

    /** The meat share: half at Survival 0, all at 100; +10 points meat first, −10 parts first round a fragile part. */
    static double meatShare(double survival, Focus focus, boolean fragileParts) {
        double k = 0.5 + Math.max(0, Math.min(100, survival)) / 200 + (focus == Focus.MEAT ? 0.1 : 0) - (focus == Focus.PARTS && fragileParts ? 0.1 : 0);
        return Math.max(0.4, Math.min(1, k));
    }

    /** The meat a body gives, its own name (TODO 77: the two-headed deer's venison), and the fat beside it. */
    static String meatId(Body x) { return id(Harvest.meat(Harvest.Carcass.of(x))); }

    static String fatId(Body x) { return id(Harvest.fat(Harvest.Carcass.of(x))); }

    private static String id(String name) { Flesh.Piece p = Flesh.piece("Food", name, 1); return Items.storeId("Food", p.tier(), p.rarity(), name); }

    /** The trail's need: half with an animal taught to hunt beside them (the 200th). */
    static int trailNeed(FalloutakPlugin pl) { return pl != null && !Training.knowing(pl.production, Training.Task.HUNT, null).isEmpty() ? Training.hidden(TRAIL_NEED, Training.nose(pl.production, null)) : TRAIL_NEED; }

    /** Following the trail of one that ran off darted: Survival against {@value #TRAIL_NEED}; found asleep it counts as beaten (its kill XP). */
    static String track(FalloutakPlugin pl, Player p, Body x) {
        if (!x.trail || x.lost || x.asleep) return "! no trail to follow";
        Character c = pl.character(p);
        long sv = Math.round(c.skill("Survival") + Genes.track(c));   // TODO 269: a nose on the trail
        int need = trailNeed(pl);
        if (sv < need) { x.lost = true; return "You lose " + x.name + "'s trail (Survival " + sv + " of " + need + "): it wakes somewhere and is gone." + spend(c, 20); }
        x.asleep = true;
        String xp = pl.roster.award(p, need, "a darted " + x.name + " tracked (the Survival check, difficulty " + need + ")");
        List<Player> on = new ArrayList<>();
        for (java.util.UUID u : team) { Player q = pl.getServer().getPlayer(u); if (q != null) on.add(q); }
        if (on.isEmpty()) on.add(p);
        String kill = pl.roster.killAward(on, List.of(x.xp), x.name + " found asleep");
        return "You follow " + x.name + "'s trail (Survival " + sv + " of " + need + ") and find " + (x.person ? "him" : "it") + " asleep under the dart's dose. "
                + xp + " Beaten: " + kill + spend(c, 20);
    }

    /** One asleep from the dart, bound and taken alive (the GM places a creature in the pens or the lab, a person as a captive). */
    static String takeAlive(FalloutakPlugin pl, Player p, Body x) {
        if (!(x.asleep || x.surrendered) || x.dead || x.taken) return "! nothing alive to take";
        if (x.breathless) return "! " + x.name + " is not breathing: naloxone first";
        x.taken = true;
        String how = x.asleep ? "asleep from a dart" : "surrendered";
        boolean tame = !x.person && Taming.into(x.foe) != null;   // RULED 12-08 (7): an animal goes to the base bound, to be tamed
        tellGm("the field: " + p.getName() + " took " + x.name + " (" + x.foe + ") alive, " + how + ": " + (x.person ? "a captive in the base"
                : tame ? "bound at the base, to tame" : "for the lab"));
        if (x.person) captive(pl, x);   // TODO 14: one of the base's captives (Actions -> Captives)
        if (tame) return "You bind " + x.name + " and take it alive, " + (x.asleep ? "still asleep" : "surrendered") + ". "
                + Taming.bind(pl.production, x.foe) + spend(pl.character(p), 10);
        return "You bind " + x.name + " and take " + (x.person ? "him" : "it") + " alive, " + (x.asleep ? "still asleep" : "surrendered") + ": "
                + (x.person ? "a captive: he goes to the base (Actions, Captives: guard him, feed him, talk him round, put him to work)" : "for the lab; the GM places it")
                + "." + spend(pl.character(p), 10);
    }

    /** A person taken alive or kept alive becomes one of the base's captives (TODO 14), at the HP he has (at least 1). */
    static void captive(FalloutakPlugin pl, Body x) {
        Population.Person m = Captives.take(pl.roster.pop, x.name, x.foe, x.a, x.hp, x.hpMax, x.blood, pl.roster.pop.worldHours);
        m.metal.addAll(x.metal);
        if (x.spared) m.loyalty = Math.max(0, m.loyalty - 1);   // the 214th, Snatcher
        m.spared = x.spared;
        pl.roster.save();
    }

    /** Treating a dying one: 30 + 20 x how deep below 0 HP he is (to −Endurance) [mine, EXAMPLE]. */
    static int treatNeed(Body x) { return 30 + (int) Math.round(20 * Math.max(0, Math.min(1, -x.hp / (double) x.endurance))); }

    static String treat(FalloutakPlugin pl, Player p, Body x) {
        if (x.dead || x.treated) return "! nothing to treat";
        x.treated = true;
        Character c = pl.character(p);
        int need = treatNeed(x);
        long med = Math.round(c.skill("Medicine"));
        Try.Roll roll = Try.at(c, med, need);
        if (!roll.ok()) { x.dead = true; return "You try to keep " + x.name + " alive" + roll.text("Medicine") + ": " + (x.person ? "he dies" : "it dies") + " under your hands." + spend(c, 20); }
        tellGm("the field: " + p.getName() + " stabilised " + x.name + " (" + x.foe + ")" + (x.person ? ": a captive in the base" : ": it lives"));
        if (x.person) captive(pl, x);   // TODO 14
        return "You stabilise " + x.name + roll.text("Medicine") + ": " + (x.person ? "he lives, a captive in the base (Actions, Captives)" : "it lives; the GM decides what comes of it") + ". "
                + pl.roster.award(p, need, "a wounded enemy stabilised (the Medicine check, difficulty " + need + ")") + spend(c, 20);
    }

    static String sample(FalloutakPlugin pl, Player p, Body x) {
        if (x.sampled) return "! sampled already";
        x.sampled = true;
        Character c = pl.character(p);
        long med = Math.round(c.skill("Medicine"));
        Try.Roll roll = Try.at(c, med, SAMPLE_NEED);
        if (!roll.ok()) return "The sample from " + x.name + " is spoiled" + roll.text("Medicine") + "." + spend(c, 15);
        int ground = Travel.map == null || Double.isNaN(Travel.pi) ? 0 : Travel.map.groundAt((int) Travel.pi, (int) Travel.pj);
        give(p, List.of(Items.make(bodyId("Tissue sample", x) + WildGenes.mark(x.foe, x.person, ground, x.seed >= 0 ? x.seed : pl.rnd.nextInt(1_000_000)), 1)));
        return "A tissue sample from " + x.name + roll.text("Medicine") + ": its genes, for the base's gene bank. "
                + pl.roster.award(p, SAMPLE_NEED, "a tissue sample (the Medicine check)") + spend(c, 15);
    }

    /** The kidney (the round-4 call). */
    static String organ(FalloutakPlugin pl, Player p, Body x) { return organ(pl, p, x, "kidney"); }

    static String organ(FalloutakPlugin pl, Player p, Body x, String what) {
        Organ o = null;
        for (Organ k : ORGANS) if (k.name().equals(what)) o = k;
        if (o == null || !x.person || x.treated || x.organs.contains(what)) return "! no organ to take (a creature's is rejected within hours)";
        Character c = pl.character(p);
        long med = Math.round(c.skill("Medicine"));
        Try.Roll roll = Try.at(c, med, o.need());
        x.organs.add(what);
        if (o.ends()) x.dead = true;
        if (!roll.ok()) return "The " + o.name() + " of " + x.name + " is spoiled under your knife" + roll.text("Medicine") + "." + spend(c, 60);
        String label = "Donor " + o.name();
        give(p, List.of(Items.make("body:" + label + "|" + x.blood, o.count())));
        return "From " + x.name + ": " + (o.count() > 1 ? o.count() + " × " : "the ") + o.name() + ", blood group " + x.blood + ", in a cold box: it keeps " + o.keeps()
                + roll.text("Medicine") + ". " + pl.roster.award(p, o.need(), "a donor " + o.name() + " (the Medicine check)") + spend(c, 60);
    }

    /** A body's part as an item: body:<what>|<whose> (not a store row: no recipe takes it as an input). */
    static String bodyId(String what, Body x) {
        String whose = x.name.replaceAll(" \\d+$", "");
        return "body:" + what + "|" + whose;
    }
}
