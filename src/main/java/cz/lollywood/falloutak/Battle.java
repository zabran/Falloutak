package cz.lollywood.falloutak;

import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Pillager;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.*;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.*;

/**
 * The battle CONTROLS as Marek set them 2026-11-14 (`02d-SHEET-LAYOUT.md` §5), on one player with test items and two target dummies:
 * right click = the next mode of the weapon in hand (single, burst, AIMED), left click = fire/strike AT AN ENEMY IN SIGHT (Marek
 * 11-14: *"attack should not be allowed without targeting enemy"*); an aimed shot goes at the body part under the crosshair (Marek
 * 11-14: *"could the aiming take into consideration what body part do I aim at?"*), shown live in the action bar. Right click with
 * a quick item uses it, at an enemy too (Marek 11-14: *"non-weapon items (including granade) cannot be used when targeting enemy"*).
 * Shift = the next stance, standing → crouched → prone → standing (Marek 11-14: crawling was lost when shift only toggled crouch).
 * F = the weapon held into the left hand and back (0 AP, {@link LeftHand}), E = the pack (4 AP on the first click inside it), reload automatic, the hotbar = two hands + quick
 * items + end turn. Movement and stances by Marek's own table, from Fallout Tactics ({@link Rules#STEP_AP}): counted from where
 * the last action was taken, so walking back refunds it (Marek 11-13), and a stance change is movement (Marek 11-14): shifting back
 * to an earlier stance on the same block refunds the changes.
 */
public final class Battle implements Listener {
    /** A way to attack; {@code power} = an energy weapon's power setting (TODO 108, `05c-WEAPONS` §1-§3, RULED 12-12: ½, 1, ×2). */
    record Mode(String name, int ap, int toHit, int ammo, boolean aimed, double power) {
        Mode(String name, int ap, int toHit, int ammo, boolean aimed) { this(name, ap, toHit, ammo, aimed, 1); }

        /** The shots it takes from the magazine (an overcharge two; the low setting's half is counted in {@link #drained}). */
        int need() { return power > 1 ? (int) Math.ceil(power) * Math.max(1, ammo) : ammo; }
    }

    static final class Weapon {
        final String name, skill; final List<Mode> modes; final int magazine, range; final boolean twoHanded;
        int minDmg = 1, maxDmg = 1, minStrength = 0;
        String perk = "", ammo = "", damageType = "Normal";
        double ammoDamage = 0, ammoPenetration = 0;   // the workbook's ammo columns: damage modifier, penetration
        /** FNV's item health; the condition = health / this. [EXAMPLE until the workbook has a column] */
        double maxHealth = 100;
        /** The hotbar item's tag ("smg", "knife", "w:<design>"), the rounds' category it loads (own gear), thrown (each attack throws
         *  one you carry), a rocket's blast where it lands (09d round 3: the party's own gear, `data/weapons.json`). */
        String tag = "", ammoKind = "";
        /** What this fight's state knows it by: its name; the second of two of one design its own (the 286th). */
        String kept;
        /** The 286th: its second hand works it at every shot (a bow's string, a pump, a bolt, a net): never in one hand. */
        boolean needsBoth;
        boolean thrown, wears = true;
        /** The 268th: what a thrown one weighs and its shape in the throw's one law ({@link Combat#throwBlocks}). */
        double kg, shape = 1;
        int blastMin, blastMax;
        /** 05d round 3: a stun weapon's second damage, Electrical (Marek: *"2 weapons damages (normal+lightning) sounds OK"*); a crossbow
         *  takes no archer's Strength; the real models (shown in the item's description). */
        int shockMin, shockMax;
        boolean crossbow;
        /** The 114th: how far its shot is heard, blocks (JA2's {@code ubAttackVolume} by the gun's class; 0 = not a firearm / unknown). */
        int heard;
        /** 174 (Marek 12-18, the 113th: *"like revolver."*): loaded a shell at a time as a revolver ({@link #byRound}): a pump's tube, a double's barrels. */
        boolean byRound;
        /** 167 (Marek 12-18, the 104th: *"Crossbows - agreed."*; GURPS B276: a crossbow's Acc 4 to a bow's 2-3): its to-hit bonus; a
         *  crossbow's draw, the Strength that cocks it by hand ({@link #reloadAp}); 169 (b) (*"one character gets to skill 100 with the 2H
         *  swords and 2H flail"*, GURPS's greatsword and flail stay ready): the weapon skill from which its blows cost 1 AP less. */
        int acc, cockSt, skilledAt;
        /** TODO 108 (`05c-WEAPONS` §1-§3): what this gun gives its loads ("high-pressure chamber", "guided launcher"; empty = nothing). */
        String provides = "";
        /** 05d round 4 (Marek: *"lets follow GURPS here"*): the damage a point of Strength over 5 adds (under 5 takes), GURPS's
         *  thrust or swing slope x the wound; the armour's DR a 2040s edge ignores (titanium 0.2, diamond 0.4, monomolecular 0.8). */
        double strDmg, pen;
        /** TODO 38: the dart's penetration, added to its blow only when it decides whether the dose gets in (MedDarts.through). */
        int dartPen;
        /** 05d round 7 (Marek 11-27: the Plasma saber *"Powerful, but with large energy needs - user may need to reload in middle of
         *  fight."*): a melee weapon's blows on one Power cell (0 = none); the cell is its magazine, swapped as a reload. */
        int cell;
        /** TODO 81 (RULED 11-30: *"the energy use should be about equal to the output"*): what a shot (a blow) takes of a Power
         *  cell's {@link #CELL_UNITS} (`weapons.json`, the average energy gun 100); 0 = not a fusion weapon. */
        int draw;
        /** 05d round 7 (RULED 11-27: black powder; *"reload must have cost in AP"*): its own reload's AP (0 = Fallout 2's 2), its lock
         *  (flint, match, cap: the misfires), black powder (fouls after {@link #FOUL_SHOTS}, smokes); the mono edge PIERCES (the
         *  armour's DT and DR a fifth, *"Should the mono edge pierce? - yes."*). */
        int reload;
        String lock = "";
        boolean powder, pierce;
        /** 05d round 7 (RULED 11-27, §7b): the bolas and the net entangle (legs, body); the spear-thrower throws what it names (the
         *  javelins carried); the war flail ignores the guard (it wraps round a blocking blade). */
        String entangle = "", throwsName = "";
        boolean noGuard;
        /** 97th (Marek 12-17: *"throwing weapons should be a bit worse for melee than the equivalent that cannot be thrown"*): a
         *  throwing blade's melee in hand ({@link #inHand}: its twin row's, `weapons.json`'s "swing", at {@link #IN_HAND} of its
         *  damage); null for the rest. */
        Weapon swing;
        String swingName = "";
        String models = "";
        /** TODO 122: the rounds of a fast-fired burst at Guns over {@link #FAST_SKILL} (a self-loading or a double-action gun), 0 = none; TODO 124:
         *  it can subdue ({@link Subdue}). */
        int fast;
        boolean blunt;
        Weapon(String name, String skill, int magazine, int range, boolean twoHanded, Mode... modes) {
            this.name = name; this.kept = name; this.skill = skill; this.magazine = magazine; this.range = range; this.twoHanded = twoHanded; this.modes = List.of(modes);
        }
        boolean melee() { return magazine == 0; }
    }

    // the workbook's one weapon (`data/items.json`): AP 5, burst 3 (fast fire, by his Guns: the 209th), 12 rounds, range 25, one hand;
    // aimed +1 AP (the sheet); the burst's +1 AP is MINE (no column for it); the aimed penalty is the body part's (Fallout 2, {@link Rules.Part})
    static final Weapon SMG = pistol();

    private static Weapon pistol() {
        com.google.gson.JsonObject o = Data.item("10mm Pistol");
        int ap = o != null ? o.get("ap").getAsInt() : 5, cap = o != null ? o.get("capacity").getAsInt() : 12;
        int burst = o != null ? o.get("burst_size").getAsInt() : 3, range = o != null ? o.get("range").getAsInt() : 25;
        boolean two = o != null && o.get("hands").getAsInt() == 2;
        Weapon w = new Weapon(o != null ? o.get("name").getAsString() : "10mm Pistol", "Guns", cap, range, two,
                new Mode("Single", ap, 0, 1, false), new Mode("Aimed", ap + 1, 0, 1, true));
        w.fast = burst;   // the 209th (Marek 12-25: *"the finger-burst should come from the skill"*): the workbook's burst is the finger's, not the gun's
        w.minDmg = o != null ? o.get("minimum_damage").getAsInt() : 5;
        w.maxDmg = o != null ? o.get("maximum_damage").getAsInt() : 12;
        w.minStrength = o != null ? o.get("min_strength").getAsInt() : 3;
        w.maxHealth = 80;   // FNV's 10mm pistol: ~395 rounds before it breaks = 5 x (80 - 1) at 0.2 a round (Fallout Wiki) [EXAMPLE]
        w.perk = o != null && o.has("perk") ? o.get("perk").getAsString() : "Accurate";
        w.damageType = o != null && o.has("damage_type") ? o.get("damage_type").getAsString() : "Normal";
        // the Battle tab's own example load: 10mm JHP (damage +0.6, penetration -0.2)
        com.google.gson.JsonObject am = Data.item("10mm JHP");
        w.ammo = "10mm JHP";
        w.ammoDamage = am != null ? am.get("damage_modifier").getAsDouble() : 0.6;
        w.ammoPenetration = am != null ? am.get("penetraction").getAsDouble() : -0.2;
        w.tag = "smg";
        return w;
    }
    /** A knife reaches the next block (Fallout's adjacent hex): 2 blocks from the eye. */
    static final Weapon KNIFE = knife();

    /** EXAMPLE stats: Fallout 2's combat knife (3-10, Strength 2); the workbook has no knife. */
    private static Weapon knife() {
        Weapon k = new Weapon("Combat knife", "Knives", 0, 2, false,
                new Mode("Swing", 3, 0, 0, false), new Mode("Thrust", 4, 10, 0, false), new Mode("Aimed", 4, 0, 0, true));
        k.minDmg = 3; k.maxDmg = 10; k.minStrength = 2;
        k.tag = "knife";
        return k;
    }

    /** Part 7's weapon designs in the battle (`data/weapons.json`, EXAMPLE numbers), by name; "Fists" = the bare hands. */
    static final Map<String, Weapon> GEAR = loadGear();
    /** The 286th: the same weapons once more, for the second hand: two pistols of one design are two, each with its rounds, its condition, its jam. */
    static final String SECOND = "#2";
    static final Map<String, Weapon> TWIN = twins();

    private static Map<String, Weapon> twins() {
        Map<String, Weapon> m = loadGear();
        for (Weapon w : m.values()) for (Weapon x : w.swing == null ? List.of(w) : List.of(w, w.swing)) { x.tag = "w:" + w.name + SECOND; x.kept = w.name + SECOND; }
        return m;
    }

    /** What a raider, a patrolman, a trader or a figurant carries when his row names no weapon: a used 9mm pistol (TODO 122, question 235; Marek
     *  12-25: *"They should have the 9 mm"*; until 0.331.0 the workbook's rare 10mm). */
    static final Weapon SIDEARM = GEAR.getOrDefault("9mm pistol", SMG);

    private static Map<String, Weapon> loadGear() {
        Map<String, Weapon> m = new LinkedHashMap<>();
        try (java.io.InputStream in = Battle.class.getResourceAsStream("/data/weapons.json")) {
            if (in == null) return m;
            for (com.google.gson.JsonElement e : com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8))
                    .getAsJsonObject().getAsJsonArray("rows")) {
                com.google.gson.JsonObject o = e.getAsJsonObject();
                String name = o.get("name").getAsString(), skill = o.get("skill").getAsString();
                Weapon w;
                if (o.has("workbook") && o.get("workbook").getAsBoolean()) {
                    Weapon b = pistol();
                    w = new Weapon(b.name, b.skill, b.magazine, b.range, b.twoHanded, b.modes.toArray(new Mode[0]));
                    w.minDmg = b.minDmg; w.maxDmg = b.maxDmg; w.minStrength = b.minStrength; w.perk = b.perk; w.damageType = b.damageType;
                    w.ammo = b.ammo; w.ammoDamage = b.ammoDamage; w.ammoPenetration = b.ammoPenetration; w.fast = b.fast;
                } else {
                    int ap = o.get("ap").getAsInt(), range = o.get("range").getAsInt(), burst = o.has("burst") ? o.get("burst").getAsInt() : 0;
                    boolean thrown = o.has("thrown") && o.get("thrown").getAsBoolean();
                    int mag = thrown ? 99 : o.has("magazine") ? o.get("magazine").getAsInt() : 0;
                    boolean two = o.has("hands") && o.get("hands").getAsInt() == 2;
                    List<Mode> modes = new ArrayList<>();
                    if (mag == 0) { modes.add(new Mode("Swing", ap, 0, 0, false)); modes.add(new Mode("Thrust", ap + 1, 10, 0, false)); modes.add(new Mode("Aimed", ap + 1, 0, 0, true)); }   // the blunt ones' Subdue: below
                    else if (thrown) { modes.add(new Mode("Throw", ap, 0, 1, false)); modes.add(new Mode("Aimed throw", ap + 1, 0, 1, true)); }
                    else {
                        modes.add(new Mode("Single", ap, 0, 1, false));
                        if (burst > 1) modes.add(new Mode("Burst (" + burst + ")", ap + 1, 0, burst, false));
                        modes.add(new Mode("Aimed", ap + 1, 0, 1, true));
                        if (powerSet(name, skill, o.has("ammo") ? o.get("ammo").getAsString() : "")) {   // TODO 108 (`05e` §7)
                            modes.add(new Mode("Low power (½)", Math.max(1, ap - CHARGE_AP / 2), 0, 1, false, 0.5));
                            modes.add(new Mode("Overcharge (×2)", ap + CHARGE_AP, 0, 1, false, 2));
                        }
                    }
                    w = new Weapon(name, skill, mag, range, two, modes.toArray(new Mode[0]));
                    w.minDmg = o.get("min").getAsInt(); w.maxDmg = o.get("max").getAsInt();
                    w.minStrength = o.has("str") ? o.get("str").getAsInt() : 0;
                    w.damageType = o.has("type") ? o.get("type").getAsString() : "Normal";
                    w.perk = o.has("perk") ? o.get("perk").getAsString() : "";
                    w.thrown = thrown;
                    w.kg = o.has("kg") ? o.get("kg").getAsDouble() : 0;
                    w.shape = o.has("shape") ? o.get("shape").getAsDouble() : 1;
                    if (o.has("blast")) { w.blastMin = o.getAsJsonArray("blast").get(0).getAsInt(); w.blastMax = o.getAsJsonArray("blast").get(1).getAsInt(); }
                    if (o.has("shock")) { w.shockMin = o.getAsJsonArray("shock").get(0).getAsInt(); w.shockMax = o.getAsJsonArray("shock").get(1).getAsInt(); }
                    w.crossbow = o.has("crossbow") && o.get("crossbow").getAsBoolean();
                    w.byRound = o.has("by_round") && o.get("by_round").getAsBoolean();
                    w.heard = o.has("heard") ? o.get("heard").getAsInt() : 0;
                    w.acc = o.has("acc") ? o.get("acc").getAsInt() : 0;
                    w.cockSt = o.has("cock_st") ? o.get("cock_st").getAsInt() : 0;
                    w.skilledAt = o.has("skilled_at") ? o.get("skilled_at").getAsInt() : 0;
                    w.provides = o.has("provides") ? o.get("provides").getAsString() : "";
                    w.fast = o.has("fast") ? o.get("fast").getAsInt() : 0;
                    w.needsBoth = o.has("both") && o.get("both").getAsBoolean();
                    w.blunt = o.has("blunt") && o.get("blunt").getAsBoolean();
                    w.strDmg = o.has("str_dmg") ? o.get("str_dmg").getAsDouble() : 0;
                    w.pen = o.has("pen") ? o.get("pen").getAsDouble() : 0;
                    w.dartPen = o.has("dart_pen") ? o.get("dart_pen").getAsInt() : 0;
                    w.cell = o.has("cell") ? o.get("cell").getAsInt() : 0;
                    w.draw = o.has("draw") ? o.get("draw").getAsInt() : 0;
                    w.reload = o.has("reload") ? o.get("reload").getAsInt() : 0;
                    w.lock = o.has("lock") ? o.get("lock").getAsString() : "";
                    w.powder = o.has("powder") && o.get("powder").getAsBoolean();
                    w.pierce = o.has("pierce") && o.get("pierce").getAsBoolean();
                    w.entangle = o.has("entangle") ? o.get("entangle").getAsString() : "";
                    w.throwsName = o.has("throws") ? o.get("throws").getAsString() : "";
                    w.swingName = o.has("swing") ? o.get("swing").getAsString() : "";
                    w.noGuard = o.has("noguard") && o.get("noguard").getAsBoolean();
                }
                w.ammoKind = o.has("ammo") ? o.get("ammo").getAsString() : "";
                w.models = o.has("models") ? o.get("models").getAsString() : "";
                double hp = o.has("health") ? o.get("health").getAsDouble() : 100;
                w.wears = hp > 0 && !w.thrown;
                w.maxHealth = hp > 0 ? hp : 1000;
                w.tag = "w:" + name;
                m.put(name, w);
            }
            for (Weapon w : m.values()) if (!w.swingName.isEmpty() && m.get(w.swingName) != null) w.swing = inHand(w, m.get(w.swingName));
        } catch (java.io.IOException ex) { throw new IllegalStateException("data/weapons.json: " + ex.getMessage(), ex); }
        return m;
    }

    /** 97th: a throwing blade's damage in hand against its twin's that is never thrown (*"the difference can be negligable"*) [mine]. */
    static final double IN_HAND = 0.9;
    /** The in-hand modes' mark on the throwing blade's mode list. */
    static final String IN_HAND_MARK = " in hand";

    /** The throwing blade in hand: its twin's modes, reach, Strength slope and type at {@link #IN_HAND} of its damage; the blade's
     *  own hands, Strength, edge (its pen, the better) and tag; it neither wears nor is spent. */
    static Weapon inHand(Weapon t, Weapon twin) {
        Weapon h = new Weapon(t.name, twin.skill, 0, twin.range, t.twoHanded, twin.modes.toArray(new Mode[0]));
        h.minDmg = Math.max(1, (int) Math.round(twin.minDmg * IN_HAND));
        h.maxDmg = Math.max(h.minDmg, (int) Math.round(twin.maxDmg * IN_HAND));
        h.minStrength = t.minStrength; h.damageType = twin.damageType; h.strDmg = twin.strDmg; h.pen = Math.max(t.pen, twin.pen);
        h.perk = twin.perk; h.tag = t.tag; h.wears = false; h.maxHealth = t.maxHealth; h.models = t.models;
        return h;
    }

    // ------------------------------------------------------------------ the bound perks the battle runs (02c; Marek 11-20)
    /** The weapons the plugin knows: Signature Weapon's choices (more come with part 7's items). */
    static List<Weapon> weapons() {
        List<Weapon> l = new ArrayList<>(List.of(SMG, KNIFE));
        for (Weapon w : GEAR.values()) if (!w.name.equals(SMG.name) && !w.name.equals("Fists") && !w.name.equals(KNIFE.name)) l.add(w);
        return l;
    }
    /** Signature Weapon on this weapon (02c): +15 to hit, one crit degree better, it never breaks (wear or a critical failure). */
    static boolean signature(Character c, Weapon w) { return c.hasPerk("Signature Weapon: " + w.name); }
    /** Weapon Master on this weapon's family (02c): its attacks −1 AP (at least 1) and +25 % damage. */
    static boolean master(Character c, Weapon w) { return c.hasPerk("Weapon Master: " + w.skill); }
    /** Nemesis against this target's kind (02c): +15 to hit and +25 % damage. */
    static boolean nemesis(Character c, Target t) { return t != null && c.hasPerk("Nemesis: " + t.kind); }
    /** A mode's AP for this character (Weapon Master; the CoS shop's shovel gift, {@code ap_shovel}, on a shovel's blow). */
    static int apOf(Character c, Weapon w, Mode m) {
        int ap = master(c, w) ? Math.max(1, m.ap() - 1) : m.ap();
        if (w.skilledAt > 0 && c != null && weaponSkill(c, w.skill) >= w.skilledAt) ap = Math.max(1, ap - 1);   // 169 (b): a master swings it ready
        double sh = shovel(w) ? c.other("ap_shovel") : 0;   // TODO 52 (Marek 12-12: "fighting with specifically shovels should also use -1 AP")
        if (c != null && w.skill.equals("Unarmed")) sh += c.other("ap_unarmed");   // TODO 52
        if (m.name().startsWith("Steady") || m.name().startsWith(CLEAN) || m.name().equals(ONE) || m.name().equals(TWO)) return m.ap();
        return Feats.ap(c, w, sh == 0 ? ap : Math.max(1, ap + (int) Math.round(sh)));   // TODO 59
    }

    /** 167: a crossbow's steady aim (its stock, a trigger, no draw to hold), a to-hit bonus every shot. */
    static void steady(Combat.Shot sh, Weapon w) { if (w.acc != 0) sh.extra.put("a crossbow's steady aim", w.acc); }

    /** A shovel swung as a weapon (TODO 52). */
    static boolean shovel(Weapon w) { return w.melee() && w.name.toLowerCase(java.util.Locale.ROOT).contains("shovel"); }
    /** The perks' damage factor: each ×1.25, multiplied (Marek 11-20: *"they probably should multiply, if read as written"*). */
    static double perkDamage(Character c, Weapon w, Target t) { return (master(c, w) ? 1.25 : 1) * (nemesis(c, t) ? 1.25 : 1) * Laurels.mega(c); }
    /** A crit's degree with Signature Weapon: one better, at most 6. */
    static int perkDegree(Character c, Weapon w, int degree) { return signature(c, w) ? Math.min(6, degree + 1) : degree; }

    /**
     * Part 5's target: the Battle tab's own raider, Nájezdník 2 (AC 5, DR 20 %, DT 2, PE 6, ST 5, EN 3, AG 4, LK 5; C and I not
     * given, 5) [EXAMPLE: 30 HP, the tab gives him none]. Blood = 4 x HP max (the workbook). Dying from 0 to -EN HP, dead below.
     */
    static final class Target {
        String name;
        /** The whole body's DT and DR: one value, or (TODO 34) the parts' mean by their areas from the front (a blast, a cone, the
         *  kill XP's yardstick and morale read it). */
        int hpMax;   // the 201st: a trained animal's by its level
        int ac;
        /** The 265th: the AP he has put into the wall he climbs ({@link Raiders#climb}). */
        int climbed;
        /** The 249th: what it was born with ({@link WildGenes#live}: the seed its sample is read by), its frame against a crippled limb, its ears and its hunch against whoever sneaks. */
        int geneSeed = -1, frame;
        double heartbeat, hunch;
        List<String> born = List.of();
        int dt;
        double dr;
        /** TODO 34 (RULED 11-28 night: *"add different armor values"*): DT and DR by the part hit (in {@link Rules.Part}'s order; null
         *  = {@link #dt}, {@link #dr} everywhere): a person's own pieces ({@link #worn}), a creature's hide or scales by part. */
        int[] partDt;
        double[] partDr;
        /** TODO 34: the pieces a person wears (a raider's own, at their condition): found on him by a search ({@link Loot}). */
        List<Character.Worn> worn = List.of();
        /** The 214th: the implants in him ({@link Harvest#fit}); taken down by a *Snatcher*'s hand. */
        List<Harvest.Metal> metal = List.of();
        boolean spared;
        /** The 214th: he hears his side's radio ({@link Hack#onAir}); whom it went for last, one of a player's animals ({@link Training#pack}). */
        boolean radio;
        UUID prey;
        /** TODO 93: his skin, one of his kind's (`textures/entity/people/<name>.png` in our pack), null = Minecraft's own face. */
        String skin;
        /** A man's shape (people, the humanoid robots, the Jóžins): an unaimed hit lands by the real body's areas ({@link Battle#lands}). */
        boolean humanoid;
        /** TODO 268: never backs off, gives up or runs ({@link WorldMap#relentless}). */
        boolean relentless;
        /** TODO 52: stared down ({@link CosWear#stare}): its rolls are worse already. */
        boolean stared;
        /** TODO 77: a blind digger (the Krtek): it feels the ground's trembling instead of seeing ({@link Senses#feels}). */
        boolean tremor;
        /** TODO 77 ({@link Burrow}): it digs; it is under the ground now (nothing to aim at); a round it has listened there; its blow comes from below. */
        boolean digs, under, listened, fromBelow;
        /** TODO 94 ({@link Waters}): it lives in the water and never leaves it; it pulls whom it bites under; the rounds nobody was within its reach. */
        boolean swims, drags;
        int idle;
        /** The 114th: his lamp's beam, blocks (a person carries {@link #FOE_BEAM}; 0 none): {@link #lit}. */
        int beam;
        /** TODO 57 ({@link Lead}): what a leader in range lends one of the party's own people: to his skill, to his DT, AP for his next turn. */
        int led, guard, rally;
        /** TODO 230 ({@link Hack}): who has turned this machine, does it fight by itself (Daemon), has it his order; is it on a commanded net; its key's characters read; the group it was of. */
        UUID hacker;
        boolean daemon, ordered, net;
        int key, netWas = Integer.MIN_VALUE;
        int dtAt(Rules.Part p) { return guard + (partDt == null || p == null ? dt : partDt[p.ordinal()]); }
        /** TODO 116: the hide its herd was given, on every part. */
        void harden(int moreDt, double moreDr) {
            dt = Math.max(0, dt + moreDt);
            dr = Math.max(0, Math.min(0.9, dr + moreDr));
            if (partDt != null) { partDt = partDt.clone(); for (int i = 0; i < partDt.length; i++) partDt[i] = Math.max(0, partDt[i] + moreDt); }
            if (partDr != null) { partDr = partDr.clone(); for (int i = 0; i < partDr.length; i++) partDr[i] = Math.max(0, Math.min(0.9, partDr[i] + moreDr)); }
        }
        double drAt(Rules.Part p) { return partDr == null || p == null ? dr : partDr[p.ordinal()]; }
        /** TODO 77 (`05b` §1, RULED 11-18: Fire = being set aflame): its Fire DT and DR by part, null = its Normal ones: a person's
         *  pieces' own Fire (as on a player), a creature's statblock `fire`. */
        int[] fireDt;
        double[] fireDr;
        /** TODO 77 (`09d` §1, the Ropák: *its fat burns, a burning one spreads fire*): the flare of its fat the first time fire reaches it
         *  (min, max Fire to each figure beside it; null = none), and whether it has flared (once: the fat is burnt). */
        int[] flare;
        boolean flared;
        /** DT against a hit of this type here: Fire through its Fire armour, the rest as {@link #dtAt(Rules.Part)}. */
        int dtAt(Rules.Part p, String type) {
            return "Fire".equals(type) && fireDt != null ? fireDt[(p == null ? Rules.Part.TORSO : p).ordinal()] : dtAt(p);
        }
        double drAt(Rules.Part p, String type) {
            return "Fire".equals(type) && fireDr != null ? fireDr[(p == null ? Rules.Part.TORSO : p).ordinal()] : drAt(p);
        }
        final int[] a;
        int hp;
        double blood, bleeding = 0;
        boolean down, out, blind, armCrippled, legCrippled, dead;
        int outRounds;
        // his own turn (Raiders): AP, his gun, his stance; skill 50 [EXAMPLE: the Battle tab's two shooters' value, he has none]
        int skill;
        int ap, ammo = SIDEARM.magazine, stance;
        /** His ranged weapon (09d round 5: the raiders' bows beside the pistols, `data/arena-foes.json`), and the rounds or arrows he
         *  carries besides the loaded ones (they hoard: Marek 11-24, *"they will hoard it, it is what ensures that they have dominance"*);
         *  with none left he draws his knife. */
        Weapon gun = SIDEARM;
        int reserve = 99;
        /** The name of the weapon he fights with (the pistol, a bow, a machete), for the search of his body. */
        String weaponName = SIDEARM.name;
        /** An ALLY OF CONVENIENCE (09d round 5, Marek 11-24: *"if some other enemy attacks on the same map, it may make the group that does
         *  not fight already allies of convinience instead"*): he fights the others, never the party; his kill XP is paid (once). */
        boolean ally, paid;
        /** A try to tame it went wrong: it is past taming in this fight ({@link Taming#tameInFight}). */
        boolean maddened;
        /** RULED 12-08 (8): tamed in this fight (it goes to the base after it); a war beast's tamer (it comes along with him). */
        boolean tamed;
        /** The 236th: whose Kulička it is; who told it he is innocent, and when. */
        UUID ball, taunted;
        int tauntRound;
        UUID beastOf;
        /** The 200th ({@link Training}): which of the trained animals it is; whom its master set it on; at heel by him. */
        String beastId = "";
        UUID setOn;
        boolean heel;
        /** The 201st ({@link Driving}): their vehicle's driver (his Pilot, 0 nobody), one who runs people down; the blocks it ran and in which round, the round it last ran
         *  somebody down; what a move takes off its shots; its HP at its last turn. */
        double pilot;
        boolean reckless;
        int run, ranRound = -9, ramRound = -9, moveHit = -10, hpSeen;
        /** TODO 82, the 199th: the party's vehicle or saddled animal this figure is ({@link Wheels}): it never acts by itself; null = none. */
        Production.Building wheels;
        /** The 200th ({@link Motors}): the others' vehicle this figure is, the party's once the fight is won; null = none. */
        Production.Building prize;
        /** A creature of the world map's encounters (09d round 2): its own attack in melee instead of the gun; a HUNTED one that is not
         *  hostile runs from the party (and is gone once it is far enough: escaped). */
        boolean melee, flees, escaped;
        /** TODO 77: a SWARM's radius (the hornet swarm; 0 = a figure): no figure but a cloud, nothing to hit; smoke or fire drives it off. */
        double swarm;
        /** TODO 77, the bats (RULED 12-02: *"Yes, lets use bats underground."*): a swarm that finds its way by ECHO (smoke does not drive
         *  it off, darkness does not hinder it), the % a bite that gets through carries rabies, the rounds after which the colony has
         *  streamed past and is gone (0 = it stays). */
        boolean echo;
        double rabies;
        /** TODO 77: the acid slug's slime, % of a leather or rubber piece's condition a touch ({@link Slime}). */
        double slime;
        /** TODO 77: the dam beaver goes through wood ({@link Lodge}). */
        boolean gnaws;
        int leaves;
        /** TODO 77, the bats (Marek 12-04: *"they should be possible to fight with normal weapons, just ineffectively"*): a CLOUD of animals
         *  (its HP their count) that every hit fells one of; the fallen so far (their meat stays on the floor). */
        boolean cloud;
        int fallen;
        /** TODO 77, the templated dogs (round 7): the ghost dog UNSEEN until it bites (invisible, nothing to aim at); the howler's howl
         *  radius and the round it last howled. */
        boolean unseen;
        double howl;
        int howledRound = -99;
        /** TODO 77 (RULED 12-04 (1)): a dream frog's fumes, their reach in blocks (`Dream`); 0 = none. */
        double fumes;
        /** The 242nd ({@link Core}): it burns the radiation it has stored; what is left of it, rads. */
        Core.Spec core;
        double left;
        /** TODO 77 (RULED 12-04 (2)): a guard goose's steel beak: light armour's DT halved ({@link Raiders#beakDt}). */
        boolean pierceLight;
        /** TODO 77 (the Pirates' eagle-owl, a candidate: Marek 12-02 *"could be"*): it STOOPS at the head ({@link Raiders#stoop}) and
         *  SNATCHES a small thing from his pack ({@link Raiders#snatch}), then flies off with it: what it holds and whose (back to
         *  him at the fight's end unless it got away). */
        boolean stoop, snatch;
        ItemStack snatched;
        UUID snatchedFrom;
        /** 05d round 7: entangled (1 the bolas: the legs, 2 the net: the body); the round a sedative dart puts him to sleep (-1 none). */
        int entangled, sedatedAt = -1, hold;
        /** `04j` §7h (0.111.0): the round the double dose's breathing stage kills him unless naloxone reaches him (-1 none); drowsy
         *  from a dose too small for him (AP −1 each turn). */
        int breathStopAt = -1;
        boolean drowsy;
        /** 05d round 7: asleep from the dart's sedative (out of the fight; the party takes him alive on the field after it); 05d §7c: in
         *  a pit (his next turn goes on climbing out). */
        boolean asleep, inPit;
        int minDmg = 5, maxDmg = 12, reach = 1, attackAp = 4;
        String attack = "bite";
        /** 04d §1: its hit carries venom (the Radmie's): {@link Poison#bite} where it lands. */
        boolean venom;
        /** It reaches the whole body whatever its own height (the Radmie rears up to lunge; `from_above` in arena-foes.json, TODO 32). */
        boolean fromAbove;
        /** 05 §5 (RULED 11-14, Fallout 2's AI packets; 0.120.0): it breaks and runs under this % of its HP max (0 = never). */
        int runAway;
        /** `04d` §3.7 (TODO 12, 0.127.0): the poison in him from the darts (his bar: {@link #poisonMax}); his attributes before it. */
        double poison;
        int[] unpoisoned;
        /** 05 §5 (TODO 13, 0.125.0): its group gave up (hands raised): out of the fight, surrendered at its end ({@link Morale}). */
        boolean gaveUp;
        /** The battle map's ground (null in the demo): a running animal at its edge is gone. */
        org.bukkit.util.BoundingBox field;
        /** Its group on the battle map (09d round 3: *"dangers should also attack each other"*): figures of other groups are its prey,
         *  but a patrol and a caravan (peaceable) leave each other be. */
        int group;
        boolean peaceable;
        /** The party hurt it (touched) / the last hit was the party's (its kill XP is the party's: Fallout 2 pays the player's kills). */
        boolean touched, byParty;
        /** TODO 26: hurt since its last turn (a shot from someone it cannot perceive makes it run: F2's {@code _combat_ai}). */
        boolean hurtSinceTurn;
        /** 172 (the 112th): the scene's round until which the riot gas it breathed still burns (`Raiders.gasOn`), and its strength. */
        long riotUntil = -1;
        int riotStrength;
        /** What its body gives the party that holds the field (09d round 3: food from a hunt): raw meat in kg, raw hides. */
        double meatKg;
        int hides;
        /** The talk on the battle map (09d round 4): this figure is talking and holds; caught off guard by an attack in the talk (+10 to
         *  hit it for the rest of the party's turn); its statblock's key (raider, patrol, trader, or the creature's), for the loot. */
        boolean talking, surprised, dared;   // dared: past a Presence (TODO 59)
        String foe = "";
        /** TODO 107 (Marek 12-12: *"we must specify for each creature if it is mutated by radiation or gene editing or both"*): its marks
         *  (the statblock's {@code mutated}; a ghoul figurant's from his body): mutated by radiation (one category, Marek 12-12, 17th); the
         *  Pirates' gene editing; a wolf pack's sapient alpha (its first figure). The CoS weapons' {@code versus} read them. */
        boolean radiation, genes, alpha;
        /** TODO 98: the HP a rest-only weapon took (a CoS blade's): no Stimpak and the like gives them back, only rest. */
        int restOnly;
        double gunHealth = SIDEARM.maxHealth;
        boolean dropped, broken, moved, steadied, lostTurn;
        /** 300 ({@link LeftHand}): a second weapon on him for the other hand, or null; its condition (0-1), its rounds; out of action (jammed, dropped, empty); both strike now for so many AP (-1: one). */
        Weapon second;
        double secondCond;
        int secondAmmo, both = -1;
        boolean secondOut;
        /** Lying on the ground (knocked down or out, dying): the prone +4 AC and +20 to be hit within reach. */
        boolean lying() { return down || out || dying(); }
        /** What he is, for Nemesis (`data/foes.json`): the demo's raiders are Raiders. */
        String kind = "Raiders";
        /** The anomalies (09c, round 10: *"raiders walking into anomalies - it should happen and they should get affected by the
         *  anomaly."*): the ones he has noticed (he walks round them) or missed; AP lost next turn (the lightning, the cold); held this turn. */
        final Set<String> noticed = new HashSet<>(), missed = new HashSet<>();
        int apLoss;
        boolean held, frozen;
        /** His gun jammed (05 §9, round 11): his next turn begins by clearing it. */
        boolean jammed;
        /** TODO 51 ({@link Bodies#wearsOff}): blinded by a light, put to flight by a display, for so many turns of his. */
        boolean dazzled, scared;
        /** TODO 124: what subduing blows have put into him ({@link Subdue}): at his HP he is out cold. TODO 175: eyes a flash blinds twice as long. */
        int stun;
        boolean night;
        int dazzle, scare;
        /** TODO 81: his fusion gun's heat in this fight. */
        final Combat.Heat heat = new Combat.Heat();
        /** Its body's mass (TODO 41: its HP and its poison bar grow with it), a man's unless its statblock says. */
        double massKg = Rules.BODY_KG;
        /**
         * A ROBOT (TODO 28, RULED 11-29, `05d-MACHINES`): no blood, no pain, no morale, no surrender, no doses; Electrical and EMP
         * through its own Isolation ({@code isoDt}, {@code isoDr}, the DR may be negative: no clothes), and no shock but its systems
         * switched off by the part hit ({@link Emp#robotOff}): its sensors (blind), its gun, its melee arm, its legs, or stopped (out
         * of the fight, whole). A shooter's right arm holds its gun; out of ammo or with the gun off it fights with its own melee.
         * Fixed = it never moves (a turret).
         */
        boolean machine, shooter, gunOff, meleeOff, legsOff, stopped, fixed;
        /** TODO 28: a drone's own part (null for the rest), the grenades a bomber has left, the mortar's rounds left. */
        Drones.Spec drone;
        int bombs, mortar;
        /** TODO 28 (`05d-MACHINES` §2): a player's own drone: its operator, its item, its design's flight, its battery's minutes, the load
         *  of rounds in its gun (from his gear), the round its own AP was last refreshed ({@link PlayerDrones}). Null owner = not one. */
        UUID owner;
        String item = "", loadKey, mortarKey;
        Production.Drone own;
        double charge;
        int apRound = -1;
        /** TODO 91: an enemy operator's drone: the figure that flies it (null = the AI's own, or a player's); on the operator, the
         *  drone he flies and whether he is on its controller now (his own turn is its). TODO 28: its link cut (a jammer, or its
         *  operator down): it hovers or holds, no attack, no spotting ({@link Jammer}). */
        UUID operator, flies;
        boolean linkLost, piloting;
        /** The world map's kind he came as ("" the GM's own figures): what he does with a party that is down ({@link Held#fate}). */
        String from = "";
        /** 291: the round he last found no way to the one he went for ({@link Judge#goes}). */
        int noWay = -9;
        /** TODO 28: the comrades a wheeled robot of the party carries ({@link PlayerDrones}). */
        final List<UUID> carried = new ArrayList<>();
        boolean flying() { return drone != null && drone.flying() && !dead; }
        int isoDt;
        double isoDr;
        /** Its own attack's damage type: an electric arm's Electrical goes through the player's Isolation and shocks him (TODO 28). */
        String attackType = "Normal";
        /** Its kill XP, set from its statblock as it was made (TODO 41: {@link Battle#killXp}); -1 = work it out when paid. */
        long xp = -1;
        static final int[] RAIDER_A = {5, 6, 3, 5, 5, 4, 5};
        /** The Battle tab's raider (the demo's): Nájezdník 2's statblock, his HP by his mass (TODO 41: a man's 70 kg, S5 E3 = 26). */
        Target(String name) { this(name, Rules.bodyHp(Rules.BODY_KG, RAIDER_A, Rules.BODY_TEMPLATE_HP), 5, 2, 0.2, RAIDER_A, 50); }
        Target(String name, int hpMax, int ac, int dt, double dr, int[] a, int skill) {
            this.byParty = true;   // the demo's raiders fall only to the player
            this.name = name; this.hpMax = hpMax; this.ac = ac; this.dt = dt; this.dr = dr; this.a = a.clone(); this.skill = skill;
            this.hp = hpMax; this.blood = 4.0 * hpMax;
        }
        /** Can still take part: neither dead, dying, beaten (a raider's gun gone) nor escaped. */
        boolean inFight() {
            if (wheels != null) return false;   // a cart fights nobody and is nobody's prey
            if (machine) return !escaped && !stopped && !dead && (gunWorks() || armWorks());
            return !escaped && !asleep && !gaveUp && (melee ? !dead && !dying() : canFight(this));
        }
        /** A robot's gun still fires: not off, not broken, rounds loaded or carried. */
        boolean gunWorks() { return shooter && !gunOff && !broken && !Combat.broken(gunHealth) && (ammo > 0 || reserve > 0); }
        /** A robot's own melee still strikes. */
        boolean armWorks() { return !meleeOff && maxDmg > 0; }
        /** Out of the fight for its end (Marek 11-27, verbatim: *"I think fight should end (should players choose that they do not want to
         *  just kill them) when all enemies are unable to fight (paralysed, asleep, dying, in too much pain etc.). I would say that in that
         *  case, they all count as surrendered."*): not in it, knocked out, or in the net. */
        boolean outOfIt() { return !inFight() || out || entangled == 2 || linkLost; }
        boolean dying() { return !dead && hp <= 0; }
        String label() {
            List<String> st = new ArrayList<>();
            if (dead) st.add("dead");
            else if (dying()) st.add("dying");
            if (!dead && breathStopAt >= 0) st.add("NOT BREATHING");
            if (!dead && asleep) st.add("asleep"); else if (!dead && out) st.add("out");
            if (!dead && !out && stun > 0) st.add("stun " + stun);
            if (!dead && gaveUp) st.add("gave up");
            if (!dead && drowsy && !asleep) st.add("drowsy"); else if (!dead && inPit) st.add("in a pit");
            else if (!dead && down) st.add("down"); else if (!dead && stance == 1) st.add("crouched");
            if (!dead && stopped) st.add(linkLost ? "no link: landed" : "STOPPED");
            else if (!dead && linkLost) st.add("LINK LOST");
            if (!dead && piloting) st.add("flying a drone");
            if (blind) st.add(machine ? "sensors off" : "blind");
            if (!dead && gunOff) st.add("gun off");
            if (!dead && machine && meleeOff) st.add("arm off");
            if (!dead && legsOff) st.add("legs off");
            if (armCrippled) st.add("arm crippled");
            if (legCrippled) st.add("leg crippled");
            if (!dead && jammed) st.add("gun jammed");
            if (!dead && broken) st.add("gun destroyed"); else if (!dead && Combat.broken(gunHealth)) st.add("gun broken"); else if (!dead && dropped) st.add("gun dropped");
            if (!dead && bleeding > 0) st.add("bleeding " + Txt.f(bleeding));
            if (wheels != null) return name + " · " + Math.max(0, hp) + "/" + hpMax + " HP" + (dead ? machine ? " · a wreck" : " · dead" : "");
            if (!dead && ally) st.add("ALLY");
            return name + " · " + hp + "/" + hpMax + " HP" + (st.isEmpty() ? "" : " · " + String.join(", ", st));
        }
    }

    /** A block of the round's order (05-BATTLE §1): the party's (its players at once, then its thinking drones) or the others' (one by one). */
    record TurnBlock(boolean party, List<UUID> who) {}

    /** One stretch of movement in one stance, from the block where it began (a stance change starts a new one). */
    record Leg(int stance, Location from) {}

    static final class State {
        ItemStack[] saved;
        int ap, apAtAnchor;                  // AP now / AP when the last action was taken
        final List<Leg> legs = new ArrayList<>();   // the movement since the last action; legs.get(0).from = the anchor
        boolean steadied, packCharged;
        /** TODO 114: Dragon-Blood Tattoo's crit spent, Stun Gun up the Sleeve's free draw spent (this fight). */
        boolean tattooUsed, sleeveUsed;
        /** The 236th ({@link Capers}): Broken Cinematic runs, a free hand given; Bad News's critical hits this round; the target he had when the GM was asked for the roll. */
        boolean film, frenzy;
        int news, newsRound = -1;
        Aim held;
        long lastLeft, lastRight, lastShown, lastEventAt;
        String lastBarText = "", lastEvent;
        final Map<String, Integer> mode = new HashMap<>(), ammo = new HashMap<>();
        /** The fight he is in, and its enemies (shared with the other players in it). */
        Fight fight;
        /** HIS OWN GEAR (a fight on a battle map, 09d round 3): the rounds he carries by category, what he used (rounds by category,
         *  "stim", "grenade", "gasgren", "thrown:<name>"), how many quick items he has, and each kit weapon's item in his inventory. */
        boolean own;
        final Map<String, Integer> reserve = new HashMap<>(), used = new HashMap<>(), quick = new HashMap<>();
        /** TODO 52 ({@link Makes}): the grenades of a master hand he carries, by what bursts, in the order they fly. */
        final Map<String, java.util.Deque<String>> masters = new HashMap<>();
        final Map<String, String> source = new HashMap<>();
        /** TODO 98: the CoS option of a weapon in his hands (its tag -> the option id). */
        final Map<String, String> cos = new HashMap<>();
        /** RULED 12-04 (4): a weapon's quality by its tag (assembled from better parts: its damage a little more), from its item. */
        final Map<String, Double> quality = new HashMap<>();
        /** 05d round 1 (*"Ammo variants per calibre - yes."*): the load in each weapon's magazine ("category|load"; one load a
         *  magazine, the reload takes the load he carries most of) [the rule mine]. */
        final Map<String, String> load = new HashMap<>();
        /** 05d §5: the accessories on each of his own weapons (slot -> name), from its item. */
        final Map<String, Map<String, String>> acc = new HashMap<>();
        List<UUID> dummies = new ArrayList<>();
        Map<UUID, Target> targets = new HashMap<>();
        final Set<String> dropped = new HashSet<>(), broken = new HashSet<>();
        /** 98th (Marek 12-17: *"the weapon should not be "spend" after throw, just on ground or stuck in a body. Only explosives are
         *  fully spend after single use."*): his thrown blades where they lie this fight (picked up: {@link #pickUp}). */
        final List<Landed> landed = new ArrayList<>();
        /** TODO 26 ({@link Senses}): sneaking (a mode, free); the block his turn began on and whether he attacked since (a sneaker's sound). */
        boolean sneaking, attacked, loud, muffled;
        /** The 114th: how far his loudest shot of this turn carries (blocks: its gun's reach, a third suppressed). */
        double reach;
        /** A rage cannot aim (the CoS shop's 12-12): the aimed modes are not offered. */
        boolean noAim;
        Location turnFrom;
        /** Each weapon's item health (FNV); missing = new. */
        final Map<String, Double> health = new HashMap<>();
        int kits = 2;
        /** No raider can fight any more: the demo is ending. A gun was fired (indoors it rings the ears, 03b §3c). */
        boolean over, burning, gunfire;
        /** Rounds the environment forces (no raiders, his own inventory): Marek 11-18, round 23. */
        boolean env;
        /** His own count of the scene's rounds (from the zones' round when he entered): a cloud ages once a round however many play. */
        long sceneRound;
        /** The gas clouds this demo made: gone when it ends. */
        final List<Zones.Zone> clouds = new ArrayList<>();
        boolean armCrippled, blind;
        /** The 287th: the weapon in his left hand ({@link LeftHand}: a second weapon or the shield, never both), or null. The 286th: the long weapon held in one hand, the shield up in the other; both
         *  strike now; what follows the first of the two. */
        Weapon left;
        boolean oneHand, dual, struck;
        Runnable then;
        /** The weapons whose chosen mode is counted with "Steady" before it ({@link #mode}). */
        final Set<String> steadyFirst = new HashSet<>();
        /** Where among his things each weapon lay. */
        final Map<String, Integer> from = new HashMap<>();
        /** The raiders are taking their turn: the player waits. */
        boolean enemyTurn;
        /** Rounds kept without danger (`09b` round 11): the player's own choice, or the Black Rain's warning; why. */
        boolean hold;
        String holdWhy = "";
        /** 293: he gave up ({@link Held#giveUp}): weapon down, hands raised, for the rest of this fight. */
        boolean gaveUp;
        /** The guns jammed (05 §9, round 11): firing one again is the clearing check. */
        final Set<String> jammed = new HashSet<>();
        /** Of them those a fumble has jammed fast ({@link Try}): cleared only after the fight. */
        final Set<String> stuck = new HashSet<>();
        /** A wall he has begun to climb ({@link Climbing}). */
        Climbing.Begun climb;
        /** TODO 81: his fusion guns' heat (by tag) and his fusion shots, this fight only. */
        final Map<String, Combat.Heat> heat = new HashMap<>();
        /** TODO 108: the guns that fired half a shot at low power (the next low shot takes the whole one). */
        final Set<String> halfShot = new HashSet<>();
        int fusionShots;
        int round = 1, lostTurns;
        /** The Chi Master's Occultism for the punches' names (05d round 6), -1 without the perk; set before the modes are read. */
        double chi = -1;
        /** GMd-BODIES §8: the wrist sting's poison while a sting is left today (0 none); the sensing sense's readings this fight. */
        int sting, sensed;
        /** {@link Bodies} (TODO 51): the discharges left today; the wings' turns in a row and the last; the light and the display spent, the display's round. */
        int zaps, flights, flewRound = -9, aweRound = -9;
        boolean smitten, awed, stared;
        /** TODO 272: his cloud of pollen shaken out in this fight; this turn only his legs obey ({@link BeastGifts#runs}). */
        boolean clouded, moveOnly;
        /** TODO 57 ({@link Lead}): he has rallied them; he was told who leads him; the AP a rally gives his next turn. */
        boolean rallied, ledTold, winded;   // winded: Second Wind spent (Feats)
        int rally;
        /** TODO 59 ({@link Feats}): his own turns so far; the hits in a row; the AP only movement can use; a kill paid back this turn; the turns of
         *  a fallen ally's fury left and how many had fallen; the to-hit of the attack on him; Dead Man's Hand spent; he faints; his word spoken this round. */
        /** TODO 44: where his turn began ({@link Feats#roots}). */
        Location turnAt;
        int ownTurns, streak, varangian, fallen, against, spokenRound;
        double free;
        boolean reaped, killed, handUsed, faints;
        /** Run 'n Gun: no steadying needed (set as the modes are read). */
        boolean runs;
        /** TODO 122: his Guns, for fast fire ({@link #fastFire}; set as his turn's modes are read). */
        double guns;
        /** The 214th: a Snatcher's hand; his one false order given ({@link Feats#falseOrder}). */
        boolean gentle, hammed;
        /** TODO 175: his own turns a flashbang still blinds him ({@link Subdue#wearsOff}). */
        int dazzle;
        /** AP lost at the next turn (05d round 5: the shock on a player, `05d` §2e). */
        int apLoss;
        /** The 212th ({@link Snares}): the hold of the jaws round his leg (-1 none): no step till he is out. */
        int jaws = -1;
        /** 05d round 7: the AP already paid into a long action ("reload:" or "clean:" + the weapon's tag); the shots each black-powder
         *  gun fired since it was cleaned; the round his black-powder smoke hangs over him. */
        final Map<String, Integer> progress = new HashMap<>(), fired = new HashMap<>();
        int smokeRound = -1;
        /** The AP he left unused at his turn's end (carried, `turnAp`); the way he faced then (05c §11: facing, yaw); his shield (its
         *  name, its item's id, its health now). */
        int carry;
        float faceYaw;
        String shield, shieldSource, shieldCos;
        double shieldHealth;
        /** The 287th: the shield hangs on his back, not in his left hand; its item. */
        boolean slung;
        ItemStack shieldItem;
        /** 05c §11: his standing shield set down as a wall (null while he holds it). */
        Wall wall;
        /** TODO 28: the flight he is flying now (his drone, his body left standing), or null; his drones up (each figure, its item). */
        PlayerDrones.Flight flight;
        /** TODO 82, the 199th: his place on a vehicle or an animal, null on foot. */
        Wheels.Seat seat;
        final Map<UUID, String> launched = new HashMap<>();
        org.bukkit.scheduler.BukkitTask task;
        Deque<Runnable> pending = new ArrayDeque<>();
        /** The character as the demo began: given back if he dies in it (it is a demo). */
        int hp0, legs0;
        double bleeding0;
        final EnumMap<Rules.Stat, Double> survival0 = new EnumMap<>(Rules.Stat.class);
        BossBar bar;
        int stance() { return legs.get(legs.size() - 1).stance(); }
    }

    /**
     * One fight and everyone in it (09d round 2, the battle maps): the enemies are the fight's, the players each keep their own turn's
     * state. The order is part 5's (02c §7, the games' own): THE ATTACKER ACTS FIRST, the rest by Sequence; the party's PCs play one
     * after another, so they play AT ONCE (Marek 11-13: *"PCs that are on the same side ... and play right after one other (no enemy in
     * between) can play simultanously"*): a round is the party's turn and the enemies' turn, whichever side attacked first; the party's
     * turn ends when every player in it has ended his. The battle demo is a fight of one player.
     */
    /** A trap set in this fight (05d §7c): where, by whom (his skill of its kind then), the way he faced (a directional mine); known =
     *  an enemy spotted it (they walk round it now); sprung = gone. */
    /** A standing shield set down (05c §11, the pavise: *"set down 4 AP: a wall for whoever is behind it"*): where it stands, the way it
     *  faces (its front toward the enemy), its look on the field (a display entity, gone when it is taken up or the fight ends). */
    static final class Wall {
        final double x, z;
        final int y;
        final float yaw;
        UUID display;
        Wall(double x, int y, double z, float yaw) { this.x = x; this.y = y; this.z = z; this.yaw = yaw; }
    }

    static final class Trap {
        final Data.TrapDef def;
        final int x, y, z;
        final UUID setter;
        final double setterSkill;
        final float yaw;
        boolean known, sprung;
        /** The 212th ({@link Snares}): laid by them: their name, their groups in this fight; who has looked for it; its mark once seen. */
        String owner;
        final Set<Integer> owners = new HashSet<>();
        final Set<UUID> looked = new HashSet<>();
        UUID mark;
        Trap(Data.TrapDef def, int x, int y, int z, UUID setter, double setterSkill, float yaw) {
            this.def = def; this.x = x; this.y = y; this.z = z; this.setter = setter; this.setterSkill = setterSkill; this.yaw = yaw;
        }
    }

    static final class Fight {
        /** 05d §7c: the traps the party set in this fight. */
        final List<Trap> traps = new ArrayList<>();
        /** The 237th: the fight as it was, for the GM. */
        final Tape tape = new Tape();
        /** TODO 77: the blocks an acid slug crept over ({@link Slime#key}). */
        final Set<Long> slime = new HashSet<>();
        /** TODO 77: the puffballs' spores in the air ({@link Spores}). */
        final List<Spores.Cloud> spores = new ArrayList<>();
        /** They found nobody up any more and went their way ({@link Held#turn}): over, and nobody's victory ({@link Travel#beaten}). */
        boolean leftLying;
        /** A great battle or a boss's ({@link Laurels#great}): null until asked. */
        Boolean great;
        final Map<UUID, Target> targets = new HashMap<>();
        final List<UUID> dummies = new ArrayList<>();
        /** 05 §5 (TODO 13): the GM forced the attack in the talk: a weaker group fights anyway (it still gives up under a third). */
        boolean forced;
        /** TODO 114, Students in Temptation: a world-map encounter's fight with people he could talk to or a creature that did not attack. */
        boolean negotiable;
        final List<UUID> players = new ArrayList<>();
        final Set<UUID> done = new HashSet<>();
        /** The 236th ({@link Settled}): who would rather not play it out; what the GM is about to let happen. */
        final Set<UUID> settle = new HashSet<>();
        Settled.Plan plan;
        final Deque<Runnable> pending = new ArrayDeque<>();
        org.bukkit.scheduler.BukkitTask task;
        int round = 1;
        boolean over, enemyPhase, enemiesFirst, started;
        /** The 214th, *One Eye Open*: an ambush on the party that found it awake: round 1 goes by the Initiative too. */
        boolean awake;
        /** The party's ambush (the battle map's AMBUSH): in its first round a foe not yet hit is unaware (05d round 5). */
        boolean ambush;
        /** TODO 59: whom a Field Surgeon has brought back in this fight. */
        final Set<UUID> operated = new HashSet<>();
        /** The demo restores a character who dies in it; so does a fight on a battle map (its kit is still the demo's). */
        boolean demo = true;
        /** How the enemies are named ("the raiders", "the enemies"). */
        String them = "the raiders";
        /** Everyone who took part; the battle map's ground (a player at its edge gets away); who got away, who died; the XP settled. */
        final List<UUID> members = new ArrayList<>();
        org.bukkit.util.BoundingBox field;
        /** The 202nd: the land the field is a part of: a chase over its edge goes on there ({@link Chase}); null: none. */
        Chase.Land land;
        final Set<UUID> fled = new HashSet<>(), died = new HashSet<>();
        /** TODO 28: the players whose drone jammer is on ({@link Jammer}). */
        final Set<UUID> jammers = new HashSet<>();
        /** 05-BATTLE §1 (RULED 11-13/14; Marek 11-30: Baldur's Gate 3's way, *"So yes."*): the round's order as blocks, the one
         *  playing now, and the players whose turn it is (the end of the party's block waits for them). */
        final List<TurnBlock> blocks = new ArrayList<>();
        int block = -1;
        final Set<UUID> turn = new HashSet<>();
        /** TODO 28: the enemies the party's spotters see now (they glow; {@link PlayerDrones#spot}). */
        final Set<UUID> spotted = new HashSet<>();
        /** TODO 280: the base's works this fight is fought behind ({@link Ground}); empty anywhere else. */
        final List<Ground.Work> works = new ArrayList<>();
        /** TODO 280: what the enemies came for (x, z): whoever sees nobody goes on toward it instead of holding ({@link Raiders#onto}); null: nothing. */
        double[] aim;
        boolean settled;
        /** What each player still on the field when it ended takes home (meat, hides), given when his inventory is back. */
        final Map<UUID, List<ItemStack>> spoils = new HashMap<>();
        /** The talk in progress on the battle map (09d round 4), or null. */
        Talk talk;
        /** Each player leaving (the arena sends him back), and the fight's end (the last one out). */
        java.util.function.Consumer<Player> onLeave = q -> { };
        Runnable onEnd = () -> { };
        Fight() {}
        Fight(String them) { this.them = them; }
    }

    /**
     * THE TALK ON THE BATTLE MAP (`09d` round 4, Marek 11-24: *"the talking should already start on the battle map, so players should have
     * chance to get into positions at least. Failure happens during that. Only one of players talks (selectable). Also, players can attack
     * during the fight to get slight advantage."*): the speaker's check (Rhetorics + 20 the first sight − 20 they came to fight, ruled
     * *"yes"* the same day) is rolled when it begins; it lasts {@value #TALK_ROUNDS} rounds of the party's turns, in which everyone moves
     * into position while the talkers hold; a failed one goes wrong at the end of the party's turn of round {@code failAt} and they shoot
     * first; a good one ends with them going their way for their full kill XP; an attack in it breaks it and catches them off guard
     * [the rounds, the moment and the +10 mine, EXAMPLE].
     */
    static final class Talk {
        final UUID speaker;
        final String speakerName, who, check;
        /** The round at whose end it goes wrong (0 = it would end well); the GM can bring it forward (09d round 5). */
        int failAt;
        /** TODO 77: an alpha's pack, a lucid Jóžin's group: teeth and claws, not guns. */
        boolean beasts;
        Talk(UUID speaker, String speakerName, String who, String check, int failAt) {
            this.speaker = speaker; this.speakerName = speakerName; this.who = who; this.check = check; this.failAt = failAt;
        }
    }

    static final int TALK_ROUNDS = 3, TALK_SURPRISE = 10;

    final FalloutakPlugin pl;
    final Raiders raiders;
    /** TODO 28: the players' own drones in the fight. */
    final PlayerDrones drones;
    /** TODO 82, the 199th: what the party travels with, in the fight. */
    final Wheels wheels;
    private final NamespacedKey key;
    private final Map<UUID, State> states = new HashMap<>();
    final Random rnd = new Random();
    java.util.function.IntSupplier d100 = () -> rnd.nextInt(100) + 1;   // the dice (a test may fix them)

    Battle(FalloutakPlugin pl) {
        this.pl = pl;
        this.key = new NamespacedKey(pl, "fo_item");
        this.raiders = new Raiders(this);
        this.drones = new PlayerDrones(this);
        this.wheels = new Wheels(this);
        // the aim is read EVERY TICK (Marek 11-14: *"The aiming body part change activates irregularily."*): Paper fires a move
        // event for turning only past ~10 degrees, so a small or slow change of aim never arrived as an event
        pl.getServer().getScheduler().runTaskTimer(pl, this::tickAim, 1L, 1L);
    }

    /** Each tick: the action bar again when what it shows has changed (the part under the crosshair), else once a second. */
    private void tickAim() {
        long now = System.currentTimeMillis();
        for (var e : states.entrySet()) {
            Player p = pl.getServer().getPlayer(e.getKey());
            if (p == null) continue;
            State s = e.getValue();
            Component bar = bar(p, s, pl.character(p));
            String txt = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(bar);
            if (!txt.equals(s.lastBarText) || now - s.lastShown > 1000) { p.sendActionBar(bar); s.lastBarText = txt; s.lastShown = now; }
        }
    }

    /**
     * An entity's look and manners (no AI, silent, invulnerable): real Paper does them all; the test server (MockBukkit) leaves some
     * unimplemented, and only that is ignored, so the battle's logic runs in the unit tests (Marek 11-18: test all but the UX and UI).
     */
    /** In water or rain. */
    static boolean wet(Entity e) { return orElse(e::isInWaterOrRain, () -> false); }

    /** A value the test server may lack (MockBukkit): the fallback there, the real one on Paper. */
    static <T> T orElse(java.util.function.Supplier<T> s, java.util.function.Supplier<T> fallback) {
        try { return s.get(); } catch (RuntimeException e) { if (!e.getClass().getSimpleName().equals("UnimplementedOperationException")) throw e; return fallback.get(); }
    }

    static void cosmetic(Runnable r) {
        try { r.run(); } catch (RuntimeException e) { if (!e.getClass().getSimpleName().equals("UnimplementedOperationException")) throw e; }
    }

    boolean inBattle(Player p) { return states.containsKey(p.getUniqueId()); }

    /** The fights going on now, each once (not the environment's rounds): the ravens circle over them (TODO 77, 12-04 (9)). */
    java.util.Collection<Fight> fights() {
        Set<Fight> s = new java.util.LinkedHashSet<>();
        for (State st : states.values()) if (!st.env && st.fight != null) s.add(st.fight);
        return s;
    }

    /** TODO 28: he is flying his drone (his body stands where he left it, his eyes are the drone's). */
    boolean flying(Player p) { State s = states.get(p.getUniqueId()); return s != null && s.flight != null; }

    /** In the fight and where he stands (not flying a drone): a body a line of fire or a blast can meet. */
    boolean stands(Player p) { return inBattle(p) && !flying(p); }

    /** The player's battle (for the tests), or null. */
    State state(Player p) { return states.get(p.getUniqueId()); }

    // ------------------------------------------------------------------ start / stop
    void start(Player p, Character c) {
        Fight f = new Fight();
        State s = join(p, c, f);
        dummy(p, s, 8, "Raider (target dummy)");
        dummy(p, s, 3, "Raider, close (target dummy)");
        Log.send(p, Component.text("Battle demo: right click = mode (single, burst, aimed), left click AT AN ENEMY = fire; the action bar names the "
                + "body part under your crosshair. Shift = next stance (standing, crouched, prone; back to an earlier one on the same block = refunded). "
                + "Quick items: right click, at an enemy too. F = the weapon you hold into the left hand and back, E = the pack, walk to spend AP (walking back refunds it), the clock = "
                + "end turn: then the raiders take their turn and shoot back. /sheet repair = a repair kit on the weapon in hand. /sheet legs 0-2 breaks legs for the test. /sheet battle again "
                + "to stop. Round 1: your turn.", NamedTextColor.AQUA));
        f.started = true;
        show(p, s, c, null);
    }

    /** The player's fight, or null. */
    Fight fightOf(Player p) { State s = states.get(p.getUniqueId()); return s == null ? null : s.fight; }

    /** The players of a fight still in it (online, in the battle). */
    List<Player> players(Fight f) {
        List<Player> l = new ArrayList<>();
        for (UUID u : f.players) { Player q = pl.getServer().getPlayer(u); if (q != null && inBattle(q) && states.get(u).fight == f) l.add(q); }
        return l;
    }

    /** A line to everyone in the fight. */
    void tell(Fight f, String text, NamedTextColor colour) { for (Player q : players(f)) Log.send(q, Component.text(text, colour)); }

    /** Puts a player into a fight with the demo's kit (the workbook's pistol, a knife, the quick items). */
    State join(Player p, Character c, Fight f) { return join(p, c, f, false); }

    /** The same with HIS OWN GEAR (a battle map, 09d round 3): {@link #ownKit}. */
    State join(Player p, Character c, Fight f, boolean own) {
        if (inEnv(p)) stop(p);
        State s = new State();
        s.fight = f;
        s.targets = f.targets;
        s.dummies = f.dummies;
        s.pending = f.pending;
        s.round = f.round;
        if (!f.players.contains(p.getUniqueId())) f.players.add(p.getUniqueId());
        if (!f.members.contains(p.getUniqueId())) f.members.add(p.getUniqueId());
        s.sceneRound = pl.zones.round;
        s.saved = p.getInventory().getContents().clone();
        for (int i = 0; i < s.saved.length; i++) if (s.saved[i] != null) s.saved[i] = s.saved[i].clone();
        s.own = own;
        if (own) { for (int i = 0; i < 9; i++) p.getInventory().setItem(i, null); }   // his pack stays his; the hotbar is the battle's
        else {
            ItemStack[] worn = p.getInventory().getArmorContents().clone();
            p.getInventory().clear();
            p.getInventory().setArmorContents(worn);   // the armour stays on in the demo (05c)
        }
        Feats.tick(pl);   // TODO 59: what holds now, his first turn
        Feats.turn(s, c, fallen(f));
        s.ap = s.apAtAnchor = c.apMax();
        s.faceYaw = p.getLocation().getYaw();
        s.legs.add(new Leg(0, p.getLocation().toBlockLocation()));
        s.ammo.put("smg", SMG.magazine);
        s.turnFrom = p.getLocation().toBlockLocation();
        s.hp0 = c.hp; s.bleeding0 = c.bleeding; s.legs0 = c.brokenLegs; s.survival0.putAll(c.survival);
        s.bar = BossBar.bossBar(Component.text(""), 1f, BossBar.Color.BLUE, BossBar.Overlay.NOTCHED_10);
        Sfx.to(p, "combat.start");
        p.showBossBar(s.bar);
        states.put(p.getUniqueId(), s);
        String episode = c.episode(java.util.concurrent.ThreadLocalRandom.current(), true);   // 03b §7b: at the start of each fight (round 8)
        if (episode != null) Log.send(p, Component.text(episode, NamedTextColor.LIGHT_PURPLE));
        var inv = p.getInventory();
        if (own) { ownKit(p, s); return s; }
        inv.setItem(0, tagged(Material.IRON_HORSE_ARMOR, "smg", SMG.name, "right hand · the workbook's weapon: 5-12 Normal, range " + SMG.range + ", Accurate",
                "right click: next mode (single, burst, aimed)", "aimed: the body part under your crosshair", "left click at an enemy: fire"));
        inv.setItem(1, tagged(Material.IRON_SWORD, "knife", KNIFE.name, "at hand, drawn for 0 AP · reach: the next block", "F: into the left hand (0 AP)"));
        inv.setItem(2, tagged(Material.HONEY_BOTTLE, "stim", "Stimpak", "quick item (belt): 2 AP", "right click: use on yourself"));
        inv.setItem(3, tagged(Material.FIRE_CHARGE, "grenade", "Frag grenade", "quick item (belt): right click throws it at what you aim at",
                "4 AP (EXAMPLE) · " + thrownAs("grenade") + " · Grenades skill"));
        inv.setItem(4, tagged(Material.TORCH, "flare", "Flare", "quick item (belt): right click throws it, 2 AP", "EXAMPLE"));
        inv.setItem(5, tagged(Material.SLIME_BALL, "gasgren", "Riot gas grenade", "quick item (belt): right click throws it, 4 AP",
                "a cloud of riot gas I, radius " + GAS_RADIUS + ", for " + GAS_ROUNDS + " rounds (03b §3c) [EXAMPLE]", "P −3, to hit −20, AP −2 inside"));
        for (int i = 6; i < 8; i++) inv.setItem(i, tagged(Material.GRAY_STAINED_GLASS_PANE, "locked", "no quick slot",
                "a belt or bandolier gives more quick slots", "(the trait Prospector takes one)"));
        inv.setItem(8, tagged(Material.CLOCK, "end", "End turn", "click: end the turn (the demo refills your AP)"));
        inv.setItem(9, tagged(Material.IRON_NUGGET, "ammo", "10mm ball x60", "in the pack: E opens it (4 AP on the first click)"));
        inv.setItem(10, tagged(Material.POTION, "water", "Water bottle", "in the pack"));
        inv.setItem(11, tagged(Material.COOKED_BEEF, "food", "Dried meat", "in the pack"));
        inv.setItem(12, tagged(Material.SHEARS, "kit", "Weapon repair kit x2", "in the pack · Q, Repair: on the weapon in hand, 4 AP",
                "Fallout: New Vegas: +10 to +30 % condition by your repair skill (Crafting)"));
        inv.setHeldItemSlot(0);
        return s;
    }

    // ------------------------------------------------------------------ his own gear (09d round 3: "your own gear in fights")
    /** The rounds' categories (part 7's designs). */
    static final Set<String> ROUNDS = Production.roundsCategories();
    /** TODO 81 (RULED 11-30: *"The 10 shots per cell was average."*): a Power cell's charge in units; a shot (a blow) draws its
     *  weapon's {@link Weapon#draw} of it, the average energy gun 100 (10 shots), the plasma saber 166 (6 blows) [the units mine]. */
    static final int CELL_UNITS = 1000;

    /** What one shot (a blow) of {@code w} takes from its ammo's reserve: a fusion weapon its draw, anything else 1. */
    static int drawOf(Weapon w) { return w.draw > 0 ? w.draw : w.ammoKind.equals("Power") ? CELL_UNITS / 10 : 1; }

    /** The shots (blows) left in what he carries for {@code w}: its rounds, or its cells' charge over its draw. */
    static int spareOf(State s, Weapon w) { return reserveOf(s, w.ammoKind) / drawOf(w); }

    /** A fusion GUN (TODO 81): its shots heat it and give rads; the plasma saber's blows are no shots [mine]. */
    static boolean fusion(Weapon w) { return w.ammoKind.equals("Power") && !w.melee(); }

    // ------------------------------------------------------------------ TODO 98: a CoS weapon in his hands (`SHOP-OPEN.md`)
    static Cos.CosWeapon cosW(State s, Weapon w) { String id = s == null ? null : s.cos.get(w.tag); return id == null ? null : Cos.WEAPON_OF.get(id); }

    static boolean unbreakable(State s, Weapon w) { Cos.CosWeapon cw = cosW(s, w); return cw != null && cw.unbreakable(); }

    /** The CoS accessory fitted on this weapon of his (its own or moved from a CoS weapon: Marek 12-12, 15th, *"the effect moves with
     *  it"*), or null. */
    static Cos.CosAcc cosAcc(State s, Weapon w) {
        Map<String, String> fit = s == null ? null : s.acc.get(w.tag);
        if (fit != null) for (String n : fit.values()) { Cos.CosAcc a = Cos.ACC_OF.get(n); if (a != null) return a; }
        return null;
    }

    /** His CoS weapon's damage x against the target's marks (TODO 107): the best that applies, 1 if none. */
    static double cosVersus(Cos.CosWeapon cw, Target tg) {
        if (cw == null || tg == null || cw.versus() == null) return 1;
        double f = 1;
        for (Map.Entry<String, Double> e : cw.versus().entrySet()) if (marked(tg, e.getKey())) f = Math.max(f, e.getValue());
        return f;
    }

    /** Does the figure carry this mark (TODO 107)? */
    static boolean marked(Target t, String mark) {
        return switch (mark) {
            case "radiation" -> t.radiation;
            case "genes" -> t.genes;
            case "sapient_wolf" -> t.alpha;
            default -> false;
        };
    }

    /** The mark a x applies for, for the log. */
    static String markSaid(Cos.CosWeapon cw, Target tg) {
        if (cw == null || tg == null || cw.versus() == null) return "";
        for (Map.Entry<String, Double> e : cw.versus().entrySet())
            if (marked(tg, e.getKey()) && e.getValue() == cosVersus(cw, tg))
                return switch (e.getKey()) {
                    case "radiation" -> "mutated by radiation"; case "genes" -> "gene-edited"; case "sapient_wolf" -> "a sapient wolf"; default -> e.getKey();
                };
        return "";
    }

    /** The muzzle's reach that blows smoke and gas away (a CoS rifle's, a 12.7's blast) [mine, EXAMPLE]. */
    static final double SMOKE_CLEAR = 4;

    /**
     * A muzzle blast that clears smoke and gas in front of it (a CoS rifle's, RULED 12-12: *"its muzzle blast clears smoke and gas in
     * front of it"*): every thrown cloud (a ball: a grenade's, a smoke pot's, a swarm's own is none) the line of fire's first
     * {@value #SMOKE_CLEAR} blocks pass through is gone; the GM's boxes (a hall, a cellar) and the anomalies stay [mine]. The clouds gone.
     */
    static int clearSmoke(Zones zones, Location eye, Location to) {
        if (zones == null || eye.getWorld() == null) return 0;
        org.bukkit.util.Vector dir = to.toVector().subtract(eye.toVector());
        if (dir.lengthSquared() < 1e-9) return 0;
        dir.normalize();
        String w = eye.getWorld().getName();
        List<Zones.Zone> gone = new ArrayList<>();
        for (Zones.Zone z : zones.list) {
            if (!z.ball || (z.anomaly != null && !z.anomaly.isEmpty())) continue;
            for (double d = 0; d <= SMOKE_CLEAR + 1e-9; d += 0.5)
                if (z.contains(w, eye.getX() + dir.getX() * d, eye.getY() + dir.getY() * d, eye.getZ() + dir.getZ() * d)) { gone.add(z); break; }
        }
        for (Zones.Zone z : gone) zones.remove(z);
        return gone.size();
    }

    /** The AC his CoS weapon gives while he holds it (the best of his two hands). */
    static int cosAc(State s) {
        int ac = 0, spread = Bodies.spread(s);   // TODO 51: she stands spread
        if (s != null) for (String id : s.cos.values()) { Cos.CosWeapon cw = Cos.WEAPON_OF.get(id); if (cw != null) ac = Math.max(ac, cw.ac()); }
        return ac + spread;
    }

    /** Its damage factor under the open night sky (Minecraft's night, the sky's full light above him). */
    static double cosNight(Player p, Cos.CosWeapon cw) {
        if (cw == null || cw.night() == 1) return 1;
        try {
            long t = p.getWorld().getTime();
            return t >= 13000 && t < 23000 && p.getLocation().getBlock().getLightFromSky() >= 15 ? cw.night() : 1;
        } catch (RuntimeException ex) { return 1; }   // a test world without light
    }

    /** The day his CoS weapon's re-rolls count in (Minecraft's day). */
    static long gameDay(Player p) { return p.getWorld().getFullTime() / 24000; }

    // ------------------------------------------------------------------ TODO 108 (`05c-WEAPONS` §1-§3, RULED 12-12, 15th: *"Power setting - this
    // is cool. Accepted."*): an energy weapon's shot set from ½ to ×2 (the civilian laser pistol locked at ×1). The cell's draw, the heat and
    // the AP's charge part follow the energy (the cell gives a fixed power: a 5-AP gun = 3 handling + 2 charging); the damage by physics:
    // heat put into the target (laser, plasma, electric) in step with the energy, a Gauss slug by the guns' square root; above ×1 the
    // waste heat wears it by the setting squared [the wear mine]
    /** The AP of the charge at ×1. */
    static final int CHARGE_AP = 2;

    /** Which guns get the setting: a Power gun of the Energy Weapons skill, but the civilian laser pistol (locked at ×1). A method, not
     *  a field: the weapons load in the class's static start, before any later field is set. */
    static boolean powerSet(String name, String skill, String ammo) {
        return skill.equals("Energy Weapons") && ammo.equals("Power") && !name.equals("Civilian laser pistol");
    }

    /** The damage at this setting: a slug (Normal damage) by the square root of the energy, heat in step with it. */
    static double powerDamage(Weapon w, double power) {
        return power == 1 ? 1 : w.damageType.equals("Normal") ? Math.sqrt(power) : power;
    }

    /** The shots a shot at this setting takes from the magazine; the low setting takes one every second shot. */
    static int drained(State s, Weapon w, Mode m, int spent) {
        if (m.power() >= 1) return (int) Math.round(spent * m.power());
        if (spent <= 0) return 0;
        boolean owed = s.halfShot.remove(w.tag);
        if (!owed) s.halfShot.add(w.tag);
        return owed ? 1 : 0;
    }

    /** TODO 81 (RULED 11-30, the heat by each gun): a fusion gun's heat capacity in a cell's units, a shot heating it by its draw: a
     *  one-handed gun {@value #HEAT_HAND} (6 shots of the average gun), a two-handed one twice that, a gun with a burst mode at least
     *  three bursts [the numbers mine, EXAMPLE]. */
    static final int HEAT_HAND = 600;

    static int heatCap(Weapon w) {
        int burst = 0;
        for (Mode m : w.modes) burst = Math.max(burst, m.ammo());
        return Math.max(w.twoHanded ? 2 * HEAT_HAND : HEAT_HAND, burst > 1 ? 3 * burst * drawOf(w) : 0);
    }

    /** The fight's round (the demo's own when there is no fight). */
    static int roundNow(State s) { return s.fight != null ? s.fight.round : s.round; }

    /**
     * The battle's hotbar from what he carries [the form mine]: his first two weapons (part 7's designs with a row in
     * `data/weapons.json`; none = his fists) in the hands at their own condition, loaded from the rounds he carries of their category
     * (a power cell = {@value #CELL_UNITS} units, each shot its gun's draw; a thrown weapon = how many he carries); his Stimpaks, frag, pipe and
     * fire grenades, riot gas grenades as the quick items with their counts; his pack (the rest of the inventory) as it is.
     */
    void ownKit(Player p, State s) {
        List<Weapon> hands = new ArrayList<>();
        Map<String, Integer> thrown = new HashMap<>();
        for (int k = -1; k < s.saved.length; k++) {   // the 287th: what lies in the off-hand slot first
            if (k == LeftHand.SLOT) continue;
            int at = k < 0 ? LeftHand.SLOT : k;
            ItemStack it = at < s.saved.length ? s.saved[at] : null;
            String id = Items.id(it);
            if (id == null) continue;
            int n = it.getAmount();
            if (id.equals("gear:Stimpak")) { s.quick.merge("stim", n, Integer::sum); continue; }
            String[] th = Items.thing(id);
            if (th != null && th[0].equals("Power")) { s.reserve.merge("Power", n * CELL_UNITS, Integer::sum); continue; }
            Production.Design d = Items.made(id);
            if (d == null) continue;
            if (d.category.equals("Shields") && s.shield == null && Data.SHIELDS.containsKey(d.name)) {   // 05c §11: the off hand
                s.shield = d.name;
                s.shieldSource = id;
                s.shieldCos = Items.cosOf(it);   // TODO 52
                s.shieldHealth = Items.madeCondition(it) / 100.0 * Data.SHIELDS.get(d.name).health();
                s.shieldItem = it.clone();
                s.slung = s.left != null;   // the 287th: never two weapons and a shield
                continue;
            }
            if (ROUNDS.contains(d.category)) { s.reserve.merge(d.key(), n, Integer::sum); continue; }
            Makes.count(s.masters, d.name, it);   // TODO 52
            switch (d.name) {
                case "Frag grenade", "Military frag grenade", "Pipe grenade" -> { s.quick.merge("grenade", n, Integer::sum); continue; }
                case FIRE_BOTTLE -> { s.quick.merge("firegren", n, Integer::sum); continue; }   // TODO 77: it burns
                case SMOKE_POT -> { s.quick.merge("smokepot", n, Integer::sum); continue; }   // TODO 77: its smoke drives a swarm off
                case "Riot gas grenade" -> { s.quick.merge("gasgren", n, Integer::sum); continue; }
                case Subdue.FLASHBANG -> { s.quick.merge("flashgren", n, Integer::sum); continue; }   // TODO 175
                case EMP_GRENADE -> { s.quick.merge("empgren", n, Integer::sum); continue; }   // TODO 27
                default -> { }
            }
            Weapon w = GEAR.get(d.name);
            if (w == null || w.name.equals("Fists")) continue;
            if (w.thrown) thrown.merge(w.name, n, Integer::sum);
            if (at == LeftHand.SLOT) {   // the 287th: the second weapon
                if (!oneHanded(w)) { Log.send(p, Component.text("The " + w.name + " needs both hands at every shot: it cannot be used from your left hand.", NamedTextColor.GRAY)); continue; }
                s.left = w;
                bring(s, w, it, id, at);
                continue;
            }
            if ((w == s.left || hands.contains(w) && !w.thrown) && hands.size() < 2) w = TWIN.get(d.name);   // the 286th: a second one of the same design is a weapon of its own
            if (!hands.contains(w) && hands.size() < 2) {
                hands.add(w);
                bring(s, w, it, id, at);
            }
        }
        Weapon fists = GEAR.get("Fists");
        while (hands.size() < 2) hands.add(fists);
        var inv = p.getInventory();
        // TODO 122 (the 49th; 12-16, of the loaded guns: *"there should also be a few belt slots that are free"*): a weapon he put on a belt
        // slot (hotbar keys 3-6) before the fight hangs there loaded, a long gun on its sling, drawn for nothing
        Map<Integer, Weapon> hung = new LinkedHashMap<>();
        for (int i = BELT_FIRST; i <= BELT_LAST; i++) {
            Weapon w = i < s.saved.length ? beltWeapon(s.saved[i]) : null;
            if (w == null || w == s.left || hands.contains(w) || hung.containsValue(w)) continue;
            hung.put(i, w);
            bring(s, w, s.saved[i], Items.id(s.saved[i]), i);
        }
        List<Weapon> all = new ArrayList<>(hands);
        all.addAll(hung.values());
        if (s.left != null) all.add(s.left);
        for (Weapon w : all) {
            if (w.thrown) {   // the spear-thrower: the javelins; one kind in both hands: each what lies in its own
                int n = thrown.getOrDefault(w.throwsName.isEmpty() ? w.name : w.throwsName, 0), his = s.left != null && s.left.name.equals(w.name) && w.throwsName.isEmpty() ? s.saved[LeftHand.SLOT].getAmount() : 0;
                s.ammo.put(w.tag, w == s.left && his > 0 ? his : n - his);
            } else if (!w.melee() || w.cell > 0) reload(s, w);   // 05d round 7: the saber's cell
            for (String at : Accessories.attacks(s.acc.get(w.tag))) { Weapon x = GEAR.get(at); if (x != null && !x.melee()) reload(s, x); }   // the launcher
        }
        inv.setItem(0, held(p, s, hands.get(0), "right hand"));
        inv.setItem(1, held(p, s, hands.get(1), "at hand, drawn for 0 AP"));
        hung.forEach((i, w) -> inv.setItem(i, held(p, s, w, "on the belt, drawn for 0 AP")));
        LeftHand.draw(this, p, s);
        // the belt (Marek 11-27, verbatim: *""Belt: in a fight with your own gear" - this needs to be possible to prepare before battle."*):
        // what he put on hotbar keys 3-6 before the fight stays there; the Stimpaks and grenades he did not place take their usual slot,
        // or the first free one; what is left free takes the pack's items in the fight (the pack opened for 4 AP)
        boolean[] taken = new boolean[9];
        Set<String> placedKinds = new HashSet<>();
        for (int i = BELT_FIRST; i <= BELT_LAST; i++) {
            if (hung.containsKey(i)) { taken[i] = true; continue; }
            ItemStack it = i < s.saved.length ? s.saved[i] : null;
            String kind = beltKind(it);
            if (kind == null || placedKinds.contains(kind)) { inv.setItem(i, null); continue; }
            taken[i] = true;
            if (kind.startsWith("item:")) inv.setItem(i, it.clone());   // his own item: used from here, taken from his gear after the fight
            else { placedKinds.add(kind); quick(inv, s, i, kind); }
        }
        for (String kind : List.of("stim", "grenade", "firegren", "gasgren", "empgren", "smokepot", "flashgren")) {
            if (placedKinds.contains(kind) || s.quick.getOrDefault(kind, 0) <= 0) continue;
            int at = BELT_HOME.get(kind);
            if (taken[at]) { at = -1; for (int i = BELT_FIRST; i <= BELT_LAST; i++) if (!taken[i]) { at = i; break; } }
            if (at < 0) continue;   // a full belt: the rest stays in the pack
            taken[at] = true;
            quick(inv, s, at, kind);
        }
        for (int i = pl.character(p).has("Prospector") && !taken[BELT_LAST] ? BELT_LAST : 6; i < 8; i++)   // TODO 59: Prospector, one quick slot fewer
            inv.setItem(i, tagged(Material.GRAY_STAINED_GLASS_PANE, "locked", "no quick slot", "a belt or bandolier gives more quick slots"));
        inv.setItem(8, tagged(Material.CLOCK, "end", "End turn", "click: end your turn; when everyone has, it is theirs"));
        Log.send(p, Component.text("Your belt (hotbar keys 3-6): what you put there before the fight is on it. A free belt slot takes a Super Stimpak, "
                + "a Hypo, a chem or a medicine dragged from your pack (4 AP to open it); right click uses it on you, " + BELT_AP + " AP.", NamedTextColor.GRAY));
        inv.setHeldItemSlot(0);
        s.kits = 0;
        drones.deploy(p, s, pl.character(p));   // TODO 28: the drones that came along with the company, up beside him
        if (s.fight != null) Risen.deploy(this, p, s, rnd);   // TODO 47
        deployBeasts(p, s);   // 12-08 (8), the 200th: the trained animals he leads
        deployRobots(p, s);   // TODO 230: his own robots
        show(p, s, pl.character(p), null);
    }

    /** One of his weapons as it lies in the fight's hotbar or in his left hand. */
    ItemStack held(Player p, State s, Weapon w, String where) {
        Material m = w.name.equals("Fists") ? Material.LEATHER : shovel(w) ? Material.IRON_SHOVEL : w.melee() || w.thrown ? Material.IRON_SWORD : Material.IRON_HORSE_ARMOR;
        String what = w.minDmg + "-" + w.maxDmg + " " + w.damageType + (w.melee() ? ", reach " + (w.range - 1) + (w.cell > 0 ? ", " + ammoOf(s, w) + " blows on its cell" : "") : w.thrown ? ", thrown " + reach(pl.character(p), w) + " blocks, " + ammoOf(s, w) + " carried"
                : ", range " + w.range + ", " + cap(s, w) + " a load of " + w.ammoKind + " (" + ammoOf(s, w) + " in" + loadName(s, w) + ", " + spareOf(s, w) + " more)")
                + (w.blastMax > 0 ? ", bursts " + w.blastMin + "-" + w.blastMax : "");
        return tagged(m, w.tag, w.name, where + (s.own ? " · your own" : "") + " · " + w.skill + " · " + what, "right click: next mode" + (oneHanded(w) ? " (\"" + BOTH + "\" with a weapon in the left hand)" : "")
                + " · left click at an enemy: attack", oneHanded(w) ? "F: into the left hand (0 AP)" : "it needs both hands");
    }

    Weapon weaponOf(ItemStack it) { return weapon(id(it)); }

    /** A weapon that can hang on the belt or by its sling, or null (TODO 122). */
    static Weapon beltWeapon(ItemStack it) {
        Production.Design d = it == null ? null : Items.made(Items.id(it));
        Weapon w = d == null || d.category.equals("Shields") ? null : GEAR.get(d.name);
        return w == null || w.name.equals("Fists") ? null : w;
    }

    /** One of his own weapons comes into the fight: which item it is, its quality, what is fitted to it, its condition. */
    private void bring(State s, Weapon w, ItemStack it, String id, int at) {
        s.source.put(w.tag, id);
        s.from.put(w.tag, at);
        s.quality.put(w.tag, Items.quality(it));   // RULED 12-04 (4)
        s.acc.put(w.tag, Accessories.fitted(it));
        String co = Items.cosOf(it);   // TODO 98: a CoS weapon
        if (co != null) s.cos.put(w.tag, co); else s.cos.remove(w.tag);
        if (w.wears) s.health.put(w.kept, Items.madeCondition(it) / 100.0 * w.maxHealth);
    }

    /** The belt's counted kinds and their usual slot (before 0.109.0 their fixed one). */
    static final Map<String, Integer> BELT_HOME = Map.of("stim", 2, "grenade", 3, "firegren", 4, "empgren", 4, "gasgren", 5, "smokepot", 5, "flashgren", 5);
    /** TODO 77: the smoke pot (Grenades I R1): a cloud of smoke where it lands; smoke and fire drive a hornet swarm off (`09d` §1). */
    static final String SMOKE_POT = "Smoke pot";
    /** TODO 77: the fire bottle (a quick item of its own: it burns, `05b` §1). */
    static final String FIRE_BOTTLE = "Fire bottle";
    /** TODO 27: the EMP's source (weapons round 2: the pulse grenade, Tier IV R3). */
    static final String EMP_GRENADE = "Pulse grenade";

    /** TODO 28: a quick item's belt slot drawn again after its count changed (the bomber took his grenades); empty at 0. */
    void requick(Player p, State s, String kind) {
        var inv = p.getInventory();
        for (int i = BELT_FIRST; i <= BELT_LAST; i++)
            if (kind.equals(id(inv.getItem(i)))) { if (s.quick.getOrDefault(kind, 0) > 0) quick(inv, s, i, kind); else inv.setItem(i, null); }
    }

    void quick(org.bukkit.inventory.PlayerInventory inv, State s, int slot, String id) {
        int n = s.quick.getOrDefault(id, 0);
        switch (id) {
            case "stim" -> inv.setItem(slot, tagged(Material.HONEY_BOTTLE, id, "Stimpak x" + n, "quick item (belt): 2 AP: right click, on yourself", "your own"));
            case "grenade" -> inv.setItem(slot, tagged(Material.FIRE_CHARGE, id, "Grenade x" + n, "quick item (belt): 4 AP: right click throws it (" + thrownAs(id) + ") · Grenades", "your own"));
            case "firegren" -> inv.setItem(slot, tagged(Material.BLAZE_POWDER, id, "Fire bottle x" + n, "quick item (belt): " + Combat.FIRE_BOTTLE_AP
                    + " AP: right click throws it (" + thrownAs(id) + "): flames " + Combat.FIRE_BOTTLE_MIN + "-"
                    + Combat.FIRE_BOTTLE_MAX + " Fire within " + Combat.GRENADE_RADIUS + " blocks, whom they reach is set aflame · Grenades", "your own"));
            case "smokepot" -> inv.setItem(slot, tagged(Material.GUNPOWDER, id, "Smoke pot x" + n, "quick item (belt): 4 AP: right click throws it: "
                    + "a cloud of smoke, radius " + SMOKE_RADIUS + ", " + SMOKE_ROUNDS + " rounds (it hides; it drives a swarm off) · Grenades", "your own"));
            case "empgren" -> inv.setItem(slot, tagged(Material.HEART_OF_THE_SEA, id, "Pulse grenade x" + n, "quick item (belt): 4 AP: right click throws it: an EMP "
                    + Emp.MIN + "-" + Emp.MAX + " (no harm to flesh; powered armour and implants off until mended)", "your own"));
            case "flashgren" -> inv.setItem(slot, tagged(Material.GLOWSTONE_DUST, id, "Flashbang x" + n, "quick item (belt): 4 AP: right click throws it: who faces it within "
                    + Subdue.REACH + " blocks is blind for a turn (two through night vision), AP −" + Subdue.BANG_AP + " unless the ears are covered; look away yourself · Grenades", "your own"));
            default -> inv.setItem(slot, tagged(Material.SLIME_BALL, id, "Riot gas grenade x" + n, "quick item (belt): 4 AP: right click throws it", "your own"));
        }
    }

    /** What an item on a belt slot before the fight is there: a counted kind (stim, grenade, gasgren), "item:<id>" (used itself), or null. */
    static String beltKind(ItemStack it) {
        String id = Items.id(it);
        if (id == null) return null;
        if (id.equals("gear:Stimpak")) return "stim";
        Production.Design d = Items.made(id);
        if (d != null) switch (d.name) {
            case "Frag grenade", "Military frag grenade", "Pipe grenade" -> { return "grenade"; }
            case FIRE_BOTTLE -> { return "firegren"; }
            case SMOKE_POT -> { return "smokepot"; }
            case "Riot gas grenade" -> { return "gasgren"; }
            case Subdue.FLASHBANG -> { return "flashgren"; }
            case EMP_GRENADE -> { return "empgren"; }
            default -> { }
        }
        return beltUsable(id) ? "item:" + id : null;
    }

    /** A real item used from the belt on oneself: an injector, a medicine taken by oneself, a vaccine, a chem. */
    static boolean beltUsable(String iid) {
        if (PlayerDrones.drone(iid) != null) return true;   // TODO 28: a drone on the belt is its controller
        if (Jammer.is(iid)) return true;   // TODO 28: the jammer, switched on or off
        String med = Meds.name(iid);
        if (med != null && (Meds.INJECTORS.contains(med) || Meds.SELF.contains(med) || Meds.VACCINES.containsKey(med))) return true;
        return iid.startsWith("chem:") && Data.CHEMS.containsKey(iid.substring(5));
    }

    /**
     * After a fight with his own gear: what he used is gone from the inventory he gets back (rounds by category, the lowest tier first;
     * power cells by the shots; Stimpaks; grenades), his weapons keep the condition they ended with (a destroyed one is gone), a thrown
     * weapon is picked up again if he held the field to the end, else it is lost.
     */
    void settleGear(Player p, State s) {
        Fight f = s.fight;
        boolean held = f.over && !f.fled.contains(p.getUniqueId()) && !f.died.contains(p.getUniqueId());
        List<Map.Entry<String, Integer>> uses = new ArrayList<>(s.used.entrySet());
        uses.sort(Comparator.comparing((Map.Entry<String, Integer> u) -> u.getKey().equals("Power")));   // TODO 28: a swapped cell by its id first, the weapons' draw from the rest
        for (Map.Entry<String, Integer> u : uses) {
            String k = u.getKey();
            int n = u.getValue();
            if (n <= 0) continue;
            switch (k) {
                case "stim" -> removeIds(p, id -> id.equals("gear:Stimpak"), n);
                case "grenade" -> removeIds(p, id -> { Production.Design d = Items.made(id); return d != null && (d.name.equals("Frag grenade") || d.name.equals("Military frag grenade") || d.name.equals("Pipe grenade")); }, n);
                case "firegren" -> removeIds(p, id -> { Production.Design d = Items.made(id); return d != null && d.name.equals(FIRE_BOTTLE); }, n);
                case "gasgren" -> removeIds(p, id -> { Production.Design d = Items.made(id); return d != null && d.name.equals("Riot gas grenade"); }, n);
                case "flashgren" -> removeIds(p, id -> { Production.Design d = Items.made(id); return d != null && d.name.equals(Subdue.FLASHBANG); }, n);
                case "empgren" -> removeIds(p, id -> { Production.Design d = Items.made(id); return d != null && d.name.equals(EMP_GRENADE); }, n);
                case "smokepot" -> removeIds(p, id -> { Production.Design d = Items.made(id); return d != null && d.name.equals(SMOKE_POT); }, n);
                case "Power" -> removeIds(p, id -> { String[] t = Items.thing(id); return t != null && t[0].equals("Power"); }, Strange.recharged(pl.character(p), (n + CELL_UNITS - 1) / CELL_UNITS));   // TODO 84: the spark coil
                default -> {
                    if (k.startsWith("item:")) { String want = k.substring(5); removeIds(p, id -> id.equals(want), n); }   // the belt's own items
                    else if (k.startsWith("thrown:")) { if (!held) { String name = k.substring(7); removeIds(p, id -> { Production.Design d = Items.made(id); return d != null && d.name.equals(name); }, n); } }
                    else removeIds(p, id -> { Production.Design d = Items.made(id); return d != null && (k.contains("|") ? d.key().equals(k) : d.category.equals(k)); }, n);
                }
            }
        }
        for (Map.Entry<String, String> e : s.source.entrySet()) {
            Weapon w = weapon(e.getKey());
            Production.Design d = Items.made(e.getValue());
            if (w == null || d == null) continue;
            if (s.broken.contains(w.kept)) { removeIds(p, id -> id.equals(e.getValue()), 1); Log.send(p, Component.text("Your " + w.name + " is destroyed.", NamedTextColor.RED)); continue; }
            if (!w.wears || !s.health.containsKey(w.kept)) continue;
            double cond = Math.max(0, Math.min(100, s.health.get(w.kept) / w.maxHealth * 100));
            recondition(p, e.getValue(), s.cos.get(e.getKey()), cond, s.acc.get(e.getKey()), s.from.getOrDefault(e.getKey(), -1));   // 05d §5: its accessories stay on it
        }
        if (!held) for (Landed l : s.landed) {   // the 288th: what he let go and left behind
            String id = l.tag().isEmpty() ? null : l.tag().equals(LeftHand.SHIELD) ? s.shieldSource : s.source.get(l.tag());
            if (id == null) continue;
            removeIds(p, x -> x.equals(id), 1);
            Log.send(p, Component.text("Your " + l.name() + " stays where you dropped it.", NamedTextColor.RED));
            if (l.tag().equals(LeftHand.SHIELD)) s.shieldSource = null;
        }
        if (s.shield != null && s.shieldSource != null) {   // 05c §11: the shield goes back at its condition (broken = 0 %, repairable)
            Data.Shield sd = Data.SHIELDS.get(s.shield);
            Production.Design d = Items.made(s.shieldSource);
            if (sd != null && d != null) recondition(p, s.shieldSource, s.shieldCos, s.shieldHealth / sd.health() * 100, null, -1);
        }
        drones.settle(p, s);   // TODO 28: his drones back into his gear at their condition and battery, or gone
    }

    /**
     * The very item he fought with at the condition it ended with. Until 0.326.0 a new plain one took its place: a CoS weapon lost its name and its
     * effects after its first fight, a better-made one its quality.
     */
    static void recondition(Player p, String id, String cos, double cond, Map<String, String> acc, int slot) {
        var inv = p.getInventory();
        ItemStack[] all = inv.getContents();
        for (int j = -1; j < all.length; j++) {   // where it lay first: of two alike each its own
            int i = j < 0 ? slot : j;
            ItemStack it = i < 0 || i >= all.length ? null : all[i];
            if (it == null || !id.equals(Items.id(it)) || !java.util.Objects.equals(cos, Items.cosOf(it))) continue;
            ItemStack one = it.clone();
            one.setAmount(1);
            if (acc != null && !acc.isEmpty()) Accessories.set(one, acc);
            Items.recondition(one, Makes.worn(Accessories.fitted(it), Items.madeCondition(it), Math.max(0, Math.min(100, cond))));   // TODO 52: a tough make
            if (it.getAmount() <= 1) { inv.setItem(i, one); return; }
            it.setAmount(it.getAmount() - 1);
            inv.setItem(i, it);
            for (ItemStack rest : inv.addItem(one).values()) p.getWorld().dropItem(p.getLocation(), rest);
            return;
        }
    }

    /** Removes up to n items whose id matches, the lowest tier first. */
    static int removeIds(Player p, java.util.function.Predicate<String> match, int n) {
        var inv = p.getInventory();
        List<Integer> slots = new ArrayList<>();
        for (int i = 0; i < inv.getSize(); i++) { String id = Items.id(inv.getItem(i)); if (id != null && match.test(id)) slots.add(i); }
        slots.sort(Comparator.comparingInt((Integer i) -> { Production.Design d = Items.made(Items.id(inv.getItem(i))); return d == null ? 0 : d.tier; })
                .thenComparingInt(i -> Makes.of(inv.getItem(i)) == null ? 1 : 0));   // TODO 52: a master's own grenades fly first, they go first
        int took = 0;
        for (int i : slots) {
            if (took >= n) break;
            ItemStack it = inv.getItem(i);
            int k = Math.min(n - took, it.getAmount());
            if (k >= it.getAmount()) inv.setItem(i, null);
            else { ItemStack less = it.clone(); less.setAmount(it.getAmount() - k); inv.setItem(i, less); }
            took += k;
        }
        return took;
    }

    /** A still raider to aim at, {@code dist} blocks ahead on the nearest standing spot, facing the player; removed when the demo stops. */
    private void dummy(Player p, State s, int dist, String name) {
        Vector dir = p.getLocation().getDirection().setY(0);
        if (dir.lengthSquared() < 1e-6) dir = new Vector(0, 0, 1);
        Location at = p.getLocation().add(dir.normalize().multiply(dist));
        Block foot = null;
        for (int dy = 3; dy >= -4 && foot == null; dy--) {
            Block b = at.getWorld().getBlockAt(at.getBlockX(), at.getBlockY() + dy, at.getBlockZ());
            if (b.isPassable() && b.getRelative(0, 1, 0).isPassable() && b.getRelative(0, -1, 0).isSolid()) foot = b;
        }
        if (foot == null) return;
        Location loc = foot.getLocation().add(0.5, 0, 0.5);
        loc.setDirection(p.getLocation().toVector().subtract(loc.toVector()));
        Pillager d = p.getWorld().spawn(loc, Pillager.class, e -> {
            cosmetic(() -> e.setAI(false)); cosmetic(() -> e.setSilent(true)); cosmetic(() -> e.setPersistent(false));
            cosmetic(() -> e.setRemoveWhenFarAway(false)); cosmetic(() -> e.setInvulnerable(true)); cosmetic(() -> e.setPatrolLeader(false));
            cosmetic(() -> e.getEquipment().clear()); cosmetic(() -> e.setCanPickupItems(false));
            e.customName(Component.text(name, NamedTextColor.RED)); e.setCustomNameVisible(true);
        });
        s.dummies.add(d.getUniqueId());
        Target t = new Target(name);
        // round 11 (Marek: *"their guns should definitely be quite used"*): 25-60 % condition [EXAMPLE]: less damage, and they jam
        t.gunHealth = Math.max(1, t.gun.maxHealth * (0.25 + 0.35 * rnd.nextDouble()));
        t.xp = killXp(t);   // the kill XP it is made with, as on a battle map (`Arena`): a raider who later draws his knife pays the same
        s.targets.put(d.getUniqueId(), t);
        d.customName(Component.text(t.label(), NamedTextColor.RED));
    }

    void stop(Player p) {
        State s = states.remove(p.getUniqueId());
        FightSchool.stop(p);   // the 288th
        if (s == null) return;
        if (s.env) { p.hideBossBar(s.bar); Log.send(p, Component.text("The rounds end.", NamedTextColor.AQUA)); return; }
        if (s.flight != null) drones.land(p, s);   // TODO 28: back in his body first
        if (s.seat != null) wheels.off(p, s);   // TODO 82
        Fight f = s.fight;
        f.players.remove(p.getUniqueId());
        f.done.remove(p.getUniqueId());
        boolean last = players(f).isEmpty();
        if (last) {
            if (f.task != null) { f.task.cancel(); f.task = null; }
            f.pending.clear();
            if (!f.settled) settle(f, f.died.isEmpty() && f.fled.containsAll(f.members));   // all got away = slipped past
        }
        removeWall(s);   // 05c §11: the pavise goes back with him
        for (Landed l : s.landed) LeftHand.unmark(l);
        if (s.burning) p.setVisualFire(false);
        if (s.gunfire && roofed(p)) {   // 03b §3c: a gunfight indoors without ear protection rings the ears for an hour
            String r = pl.character(p).ring(1);
            if (!r.isEmpty()) Log.send(p, Component.text("A gunfight under a roof: " + r + ".", NamedTextColor.GOLD));
        }
        p.hideBossBar(s.bar);
        for (Zones.Zone z : s.clouds) pl.zones.remove(z);
        p.getInventory().setContents(s.saved);
        if (s.own) { settleGear(p, s); Character ch = pl.character(p); ch.hold("the fight", 1); }   // 04j §7g: its first hour keeps him awake
        Log.send(p, Component.text((f.them.equals("the raiders") ? "Battle demo over" : "The fight is over") + (s.own ? "; your gear is as the fight left it." : "; your inventory is back."), NamedTextColor.AQUA));
        List<ItemStack> got = f.spoils.remove(p.getUniqueId());
        if (got != null && !got.isEmpty()) {
            int left = 0;
            for (ItemStack it : got) for (ItemStack rest : p.getInventory().addItem(it).values()) left += rest.getAmount();
            Log.send(p, Component.text("You take " + Arena.spoilsText(got) + (left > 0 ? " (" + left + " left behind: no room)" : "") + ".", NamedTextColor.GOLD));
        }
        Feats.fightOver(pl.character(p));   // TODO 59
        f.onLeave.accept(p);
        if (last) {
            for (String m : wheels.settle(f, pl.base, Travel.map == null || Double.isNaN(Travel.pi) ? null : new double[]{Travel.pi, Travel.pj}))   // TODO 82
                for (UUID u : f.members) { Player q = pl.getServer().getPlayer(u); if (q != null) Log.send(q, Component.text(m + ".", NamedTextColor.GOLD)); }
            for (UUID u : f.dummies) { Entity e = pl.getServer().getEntity(u); if (e != null) e.remove(); }
            for (Trap t : f.traps) Snares.unmark(this, t);
            f.onEnd.run();
        } else if (f.started && !f.over && !f.enemyPhase) partyMaybeDone(f);   // the others need not wait for him
    }

    void stopAll() { for (UUID u : new ArrayList<>(states.keySet())) { Player p = pl.getServer().getPlayer(u); if (p != null) stop(p); } }

    ItemStack tagged(Material m, String id, String name, String... lore) {
        List<Component> l = new ArrayList<>();
        for (String x : lore) l.add(Items.t(x));
        ItemStack it = Items.item(m, 1, Items.t(name, NamedTextColor.WHITE), l, false);
        ItemMeta meta = it.getItemMeta();
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, id);
        Icons.model(meta, Icons.slug(id.replace(SECOND, "")));
        it.setItemMeta(meta);
        return it;
    }

    /** The weapons he carries into the fight (his inventory's), his fists at least: 05 §5's power (TODO 13). */
    List<Weapon> carried(Player p) {
        List<Weapon> l = new ArrayList<>();
        for (ItemStack it : p.getInventory().getContents()) { Weapon w = weapon(id(it)); if (w != null && !l.contains(w)) l.add(w); }
        Weapon fists = GEAR.get("Fists");
        if (fists != null && !l.contains(fists)) l.add(fists);
        return l;
    }

    String id(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return "";
        String v = it.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING);
        return v == null ? "" : v;
    }

    private Weapon weapon(String id) {
        if (id == null) return null;
        return switch (id) { case "smg" -> SMG; case "knife" -> KNIFE; default -> !id.startsWith("w:") ? null : id.endsWith(SECOND) ? TWIN.get(id.substring(2, id.length() - SECOND.length())) : GEAR.get(id.substring(2)); };
    }

    /** The rounds in the weapon now. */
    static int ammoOf(State s, Weapon w) { return s.ammo.getOrDefault(w.tag, 0); }

    /**
     * The body behind a blow, a throw or a bow (05d rounds 3-4, Marek 11-25: *"strength and maybe even skill should increase the damage"*
     * · *"lets follow GURPS here, it seems more realistic"*): (Strength - 5) x the weapon's GURPS factor (a swing 1.5-2.3, a thrust
     * 0.8-1.7, a bow 0.84 by its draw; a crossbow, a chainsaw, a gun none; under 5 it takes), rounded; and the skill +1 for each full 50
     * over 50 (melee, thrown, bows) [the skill's rule mine, RULED round 4]. The numbers of `data/weapons.json` are an average person's.
     */
    static int handBonus(Character c, int[] attrs, Weapon w) { return handBonus(c, attrs, w, w.twoHanded); }

    /** ... held in both hands, or in one ({@link #single}). */
    static int handBonus(Character c, int[] attrs, Weapon w, boolean both) {
        boolean bow = w.skill.equals("Bows");
        if (!w.melee() && !w.thrown && !bow && w.strDmg == 0) return 0;   // 05d round 7: the sling's swing counts the arm too
        int str = (int) Math.round(((c == null ? attrs[Rules.S] : c.armStrength(attrs[Rules.S], both)) - 5) * w.strDmg);   // TODO 49: his arm's own
        int per = w.skill.equals("Unarmed") ? 25 : 50;   // round 5: the fist's damage is its technique (300 = +10)
        int sk = c != null && !w.skill.isEmpty() ? (int) Math.max(0, Math.floor((weaponSkill(c, w.skill) - 50) / per)) : 0;
        int spines = c != null && w.skill.equals("Unarmed") ? (int) Math.round(c.other("unarmed_dmg")) : 0;   // forearm spines (GMd-BODIES §8)
        return str + sk + chiDamage(c, w) + spines + (c != null && w.melee() ? (int) Math.round(c.other("melee_dmg")) : 0);   // TODO 52
    }

    /**
     * CHI MASTER (05d round 6, Marek 11-25: *"Occultism perk for punches - add it. It should be nod to eastern martial arts being
     * presented as "magic" in the media. Adding +1 per each 25 of skill and increasing reach by 1 per every 50 points (while changing
     * the punch name ...)"*): an unarmed blow +1 a 25 points of Occultism (the hidden skill; "skill" read as Occultism), its reach +1
     * block a 50, and its name grows every 50 [the names mine].
     */
    static final String CHI = "Chi Master";
    static final String[] CHI_NAMES = {"Chi Punch", "Dragon Punch", "Tiger Palm", "Force Palm", "Hundred-Pace Fist", "Empty Hand", "Heaven-Splitting Fist"};

    static double chiLevel(Character c, Weapon w) {
        return c != null && w != null && w.skill.equals("Unarmed") && c.perks.stream().anyMatch(f -> f.name().equals(CHI)) ? Math.max(0, c.occultism()) : -1;
    }

    static int chiDamage(Character c, Weapon w) { double o = chiLevel(c, w); return o < 0 ? 0 : (int) Math.floor(o / 25); }

    static int chiReach(Character c, Weapon w) { double o = chiLevel(c, w); return o < 0 ? 0 : (int) Math.floor(o / 50); }

    /** A weapon's reach or range in blocks, the Chi Master's longer punch counted. */
    static int reach(Character c, Weapon w) { return (w.thrown ? throwRange(c, w.kg, w.shape, w.twoHanded) : w.range) + chiReach(c, w); }

    /** TODO 108: the reach of a shot with the load in the magazine (a guided round flies farther than the gun's own range). */
    static int reach(State s, Character c, Weapon w) { return w.thrown ? reach(c, w) : rangeOf(s, w) + chiReach(c, w); }

    static String chiName(double occ) { return CHI_NAMES[(int) Math.max(0, Math.min(CHI_NAMES.length - 1, Math.floor(occ / 50)))]; }

    /**
     * KAMEHAMEHA (05d round 7, Marek 11-27: *"add unlock of more AP heavy AoE version (Kamehameha) from some high Occultism level"*): the
     * Chi Master's blow as a beam from Occultism 200: along the line toward the enemy aimed at, as long as the punch's reach (the Chi
     * Master's longer reach counted), it strikes EVERYONE on it (allies too) with the punch's damage until a solid block stops it; the
     * aimed one's roll decides whether it flies true; 8 AP [the level, the AP and the beam's width mine].
     */
    static final String KAME = "Kamehameha";
    static final int KAME_OCC = 200, KAME_AP = 8;

    static boolean kamehameha(double chi) { return chi >= KAME_OCC; }

    /** The bodies on a beam from {@code eye} along {@code dir} for {@code stop} blocks: their centre within half their width + 0.5 of
     *  the line and ahead of the eye (indices into {@code mids}). */
    static List<Integer> onBeam(Vector eye, Vector dir, double stop, List<Vector> mids, List<Double> halfWidths) {
        Vector d = dir.clone().normalize();
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < mids.size(); i++) {
            Vector rel = mids.get(i).clone().subtract(eye);
            double t = rel.dot(d);
            if (t < 0.3 || t > stop + 0.5) continue;
            if (rel.clone().subtract(d.clone().multiply(t)).length() <= halfWidths.get(i) + 0.5) out.add(i);
        }
        return out;
    }

    /**
     * PUNCHES THAT SCALE (05d round 5, Marek 11-25: *"punch and unarmed weapons should be able to scale a bit ... It should not be serious
     * option, but I would still like the maxed character in unarmed (300 skill, 10 strength ...) to punch through power armor."*):
     * Unarmed's skill adds +1 a 25 points over 50 (the melee families a 50, {@link #handBonus}), and from Unarmed 150 every unarmed blow
     * PIERCES: the armour's DT a fifth, as Fallout 2's Dragon and Force Punches (`isPenetrate`, its Unarmed 115 and 130 at 6 and 8 AP;
     * here a plain blow at the gate 150) [the numbers mine]. Fists at Strength 10 and Unarmed 300: 16-17 a blow, through a power
     * armour's DT 12 / DR 40 % about 9.
     */
    static boolean piercing(Character c, Weapon w) { return c != null && w.skill.equals("Unarmed") && weaponSkill(c, "Unarmed") >= PIERCING_SKILL; }

    static final int PIERCING_SKILL = 150;

    /**
     * THE GUARD (05d round 5, Marek 11-25: *"Maybe instead add AC against melee attacks from part of his weapons skill?"*): one with a
     * melee weapon or his bare hands ready turns blows aside, +1 AC against a melee attack a 10 points of that weapon's skill over 50
     * (300 = +25, a power armour's AC); none lying, none with a gun in hand [the numbers mine].
     */
    static int guardAc(double skill) { return (int) Math.max(0, Math.floor((skill - 50) / 10)); }

    /**
     * THE UNAWARE (05d round 5, Marek 11-25: *"Hitting an unaware target: double crit chance. - yes, part of the surprise."*): caught
     * mid-talk, or in the party's ambush its first round before he was hit [the reading mine].
     */
    static boolean unaware(Fight f, Target tg) { return tg != null && (tg.surprised || f != null && f.ambush && f.round == 1 && !tg.touched); }

    /**
     * RECOIL (05d round 5, Marek 11-25: *"great idea, removing part of the burst penalty. Accepted."*): on a burst, +5 to hit a point
     * of Strength over the gun's minimum, at most +15.
     */
    static int recoilBonus(int strength, Weapon w) { return recoilBonus(strength, w.minStrength, w); }

    static int recoilBonus(int strength, int min, Weapon w) { return w.melee() || w.minStrength <= 0 ? 0 : Math.min(15, 5 * Math.max(0, strength - min)); }

    /**
     * THE RELOAD (05d round 5, Marek 11-25: *"I think this should come with Guns skill over 100 instead. Agility already increases AP."*):
     * 2 AP (Fallout 2), 1 with taped magazines or a speed loader, 1 less over 100 in the gun's skill (Guns; an energy weapon's or a
     * launcher's own) [that reading mine], at least 1.
     */
    static int reloadAp(Character c, Weapon w, boolean fast) { return reloadAp(c, w, fast, false); }

    /**
     * A reload's AP (05d round 7, RULED 11-27): the weapon's own (a muzzle-loader's 20-70) or Fallout 2's 2 (1 with taped magazines or
     * a speed loader); +50 % while a black-powder gun is fouled; the skill takes **1/4 at 100, rising to 1/2 at 200, at least 1 AP**
     * (Marek: *"1/4, at least -1 ... Maybe scale it to 1/2, with at least -1 in 200 Guns"*; for a 2-AP magazine the old -1); at least 1.
     */
    static int reloadAp(Character c, Weapon w, boolean fast, boolean fouled) {
        return reloadAp(c, w, fast, fouled, w.magazine);
    }

    /** The same with the rounds to load (a revolver's round by round, 173). */
    static int reloadAp(Character c, Weapon w, boolean fast, boolean fouled, int rounds) {
        return reloadAp(c, c != null ? c.attrs(false)[Rules.S] : 10, w, fast, fouled, rounds);
    }

    /**
     * 173 (Marek 12-18, the 112th: *"magazine change could be slower (3 AP) when under some skill level. Revolver definitely needs loading
     * round by round and as fast as magazine with speed loader."*): a magazine change (a gun's or an energy weapon's own magazine, not a
     * revolver's) is Fallout 2's 2 AP, 3 under {@value #MAG_SKILL} of its skill [the 50 mine], one less with taped magazines (at least
     * 1); a revolver {@value #CYLINDER_AP} AP to open the cylinder and {@value #ROUND_AP} a round, with a speed loader as one magazine
     * [the 1 and 1 mine, EXAMPLE]; a single shot one round, Fallout 2's 2. 174 (the 113th: *"like revolver."*): a pump shotgun's tube and a
     * double's barrels load as the revolver ({@link #byRound}); no speed loader or magazine fits them.
     */
    static final int MAG_SKILL = 50, CYLINDER_AP = 1, ROUND_AP = 1;

    static boolean revolver(Weapon w) { return w.name.toLowerCase(Locale.ROOT).contains("revolver"); }

    /** 173-174: loaded a round at a time, {@value #CYLINDER_AP} AP to open it and {@value #ROUND_AP} a round: a revolver, a pump's tube, a double. */
    static boolean byRound(Weapon w) { return w.byRound || revolver(w); }

    /** 167 (GURPS B276): a crossbow cocked by hand at its own AP if his Strength reaches its draw, twice that 1-2 under, a crank's
     *  {@value #CRANK_AP} AP 3-4 under (GURPS's goat's foot), never 5 or more under ({@link #NO_COCK}). */
    static final int CRANK_AP = 20, NO_COCK = 999;

    static boolean canCock(int str, Weapon w) { return !w.crossbow || w.cockSt <= 0 || w.cockSt - str < 5; }

    static int reloadAp(Character c, int str, Weapon w, boolean fast, boolean fouled) { return reloadAp(c, str, w, fast, fouled, w.magazine); }

    static int reloadAp(Character c, int str, Weapon w, boolean fast, boolean fouled, int rounds) {
        int ap = reloadAp(c != null && !w.skill.isEmpty() ? weaponSkill(c, w.skill) : -1, str, w, fast, fouled, rounds);
        return c == null || ap >= NO_COCK ? ap : Feats.reload(c, Math.max(1, ap + (int) Math.round(c.other("reload_ap"))));   // TODO 52, 59
    }

    /** The same by the skill itself (-1: not known: a trained man's; the worth sim's fighters pass their own). */
    static int reloadAp(double sk, int str, Weapon w, boolean fast, boolean fouled, int rounds) {
        int mag = sk >= 0 && sk < MAG_SKILL ? 3 : 2;
        int base = w.reload > 0 ? w.reload
                : byRound(w) ? (fast && revolver(w) ? mag : CYLINDER_AP + ROUND_AP * Math.max(1, rounds))
                : w.magazine > 1 ? Math.max(1, mag - (fast ? 1 : 0))
                : (fast ? 1 : 2);
        if (w.crossbow && w.cockSt > 0) {
            int under = w.cockSt - str;
            if (under >= 5) return NO_COCK;
            base = under <= 0 ? base : under <= 2 ? 2 * base : CRANK_AP;
        }
        if (fouled) base = (int) Math.ceil(base * 1.5);
        if (sk < 100) return base;
        double f = 0.25 + 0.25 * Math.min(1, (sk - 100) / 100.0);
        return Math.max(1, base - Math.max(1, (int) Math.floor(base * f)));
    }

    /** 05d round 7: fouled after ~10 shots (Mäll's rebuilt handgonne: the bore had to be cleaned after about ten). */
    static final int FOUL_SHOTS = 10, CLEAN_AP = 35;
    static final String CLEAN = "Clean the bore";

    static boolean fouled(State s, Weapon w) { return w.powder && s.fired.getOrDefault(w.tag, 0) >= FOUL_SHOTS; }

    /**
     * A misfire (05d round 7): a flint 1 in 6.5 (the British trials of 1834 as quoted), twice that wet; a cap 1 in 165; a match none
     * (in rain it does not fire at all, {@link #act}). {@code roll} in [0, 1).
     */
    static boolean misfire(String lock, boolean wet, double roll) {
        return switch (lock) {
            case "flint" -> roll < (wet ? 2 : 1) / 6.5;
            case "cap" -> roll < 1 / 165.0;
            default -> false;
        };
    }

    /** The next turn's AP (05d round 7, RULED: *"Max AP is needed due to stealth"*): the max, the unused AP carried (at most the max
     *  again), less a shock's; none on a lost turn. */
    static int turnAp(int apMax, int left, int shock, boolean lost) {
        return lost ? 0 : apMax - shock + Math.max(0, Math.min(left, apMax));
    }

    /** 05c §11 (RULED: *"they should work only in one direction"*): the attacker is in front of him, within the three front directions of
     *  eight (67.5 degrees either side of where he faces; Minecraft's yaw 0 = +z). */
    static boolean frontal(float yaw, double mx, double mz, double fx, double fz) {
        double r = Math.toRadians(yaw), ax = -Math.sin(r), az = Math.cos(r), dx = fx - mx, dz = fz - mz, len = Math.hypot(dx, dz);
        if (len < 1e-6) return true;
        return (ax * dx + az * dz) / len >= Math.cos(Math.toRadians(67.5)) - 1e-9;
    }

    /** What a shield does to a hit (the ammo's penetration on its DR as on armour's): {what goes on, what it stopped}. */
    static double[] shieldHit(int dt, double dr, double raw, double pen) {
        double after = Math.max(0, raw - dt) * (1 - Math.max(0, Math.min(1, (1 - pen) * dr)));
        return new double[]{after, raw - after};
    }

    /** A player's standing height in blocks (Minecraft's hitbox): what a creature's height is set against (TODO 32). */
    static final double MAN_HEIGHT = 1.8;

    /** His shield covers this attack: held (not with a two-handed weapon), whole (50 % and over), from the front. */
    private Data.Shield covering(Player p, State s, Location from) {
        if (!shieldUp(s) || Laurels.open(pl.character(p))) return null;   // set down: a wall now ({@link #wallTake}); Mad Morik takes no cover
        Data.Shield sd = Data.SHIELDS.get(s.shield);
        Weapon held = heldWeapon(p);
        if (sd == null || handsFull(s, held) || s.shieldHealth < sd.health() * 0.5) return null;
        return frontal(s.faceYaw, p.getLocation().getX(), p.getLocation().getZ(), from.getX(), from.getZ()) ? sd : null;
    }

    /**
     * A hit from the front strikes his shield first (05c §11, RULED: *"everything the shield block strikes it"*): its DT and DR, the rest
     * goes on into his armour; it wears by all it stopped; under 50 % it no longer covers (it only obscures); at 0 broken. A gun's hit
     * passes a shield that is not bullet-rated (the riot shield). Returns the raw damage that goes on.
     */
    double shieldTake(Player p, State s, Character c, Location from, double raw, double pen, boolean bullet, StringBuilder log) {
        Data.Shield sd = covering(p, s, from);
        if (sd == null || bullet && sd.bulletsPass() || raw <= 0) return raw;
        double[] h = shieldHit(sd.dt(), sd.dr(), raw, pen);
        s.shieldHealth = Math.max(0, s.shieldHealth - h[1]);
        int pct = (int) Math.round(s.shieldHealth / sd.health() * 100);
        log.append(" Your ").append(sd.name()).append(" takes it: ").append(Math.round(h[1])).append(" stopped, ").append(Math.round(h[0]))
                .append(" goes on (its condition ").append(pct).append(" %").append(pct <= 0 ? ": BROKEN" : pct < 50 ? ": holed, it only obscures you now" : "").append(").");
        p.getWorld().playSound(p.getLocation(), org.bukkit.Sound.ITEM_SHIELD_BLOCK, 1f, 1f);
        return h[0];
    }

    /** 05c §11: a holed shield (under 50 %, not broken) still hides him from the front: one more "in the way" (-10, Fallout 2's). */
    int shieldObscures(Player p, State s, Location from) {
        if (!shieldUp(s)) return 0;
        Data.Shield sd = Data.SHIELDS.get(s.shield);
        Weapon held = heldWeapon(p);
        if (sd == null || handsFull(s, held) || s.shieldHealth <= 0 || s.shieldHealth >= sd.health() * 0.5) return 0;
        return frontal(s.faceYaw, p.getLocation().getX(), p.getLocation().getZ(), from.getX(), from.getZ()) ? 1 : 0;
    }

    // ------------------------------------------------------------------ THE PAVISE SET DOWN (05c §11)
    /** Setting a standing shield down, or taking it up again [the 4 AP RULED with the table; taking it up the same, mine]. */
    static final int PAVISE_AP = 4;

    /**
     * Behind a set-down shield [mine, EXAMPLE: a pavise ~0.6 m wide hides one man crouched or standing close behind it]: within
     * {@value #WALL_BEHIND} blocks behind its face and {@value #WALL_SIDE} to either side of its middle line.
     */
    static final double WALL_BEHIND = 2.0, WALL_SIDE = 0.7;

    static boolean behindWall(double wx, double wz, float yaw, double px, double pz) {
        double r = Math.toRadians(yaw), ax = -Math.sin(r), az = Math.cos(r), dx = px - wx, dz = pz - wz;
        double along = dx * ax + dz * az, side = Math.abs(dx * az - dz * ax);
        return along < -0.2 && along >= -WALL_BEHIND && side <= WALL_SIDE;
    }

    /** The set-down shield of the party that stands between this attacker and him: its bearer's state, or null. */
    State wallCovering(Player p, Location from) {
        State me = states.get(p.getUniqueId());
        if (me == null || me.fight == null) return null;
        for (Player q : players(me.fight)) {
            State sq = states.get(q.getUniqueId());
            if (sq == null || sq.wall == null || sq.shield == null) continue;
            Wall wl = sq.wall;
            if (behindWall(wl.x, wl.z, wl.yaw, p.getLocation().getX(), p.getLocation().getZ()) && frontal(wl.yaw, wl.x, wl.z, from.getX(), from.getZ())) return sq;
        }
        return null;
    }

    /**
     * A shot at him from the front of a set-down shield he stands behind strikes it first, as a held one (its DT and DR, the rest goes
     * on; it wears by what it stopped; under 50 % it only obscures; a gun's hit passes one that is not bullet-rated). Returns the raw
     * damage that goes on.
     */
    double wallTake(Player p, Location from, double raw, double pen, boolean bullet, StringBuilder log) {
        State sq = wallCovering(p, from);
        if (sq == null || raw <= 0) return raw;
        Data.Shield sd = Data.SHIELDS.get(sq.shield);
        if (sd == null || bullet && sd.bulletsPass() || sq.shieldHealth < sd.health() * 0.5) return raw;
        double[] h = shieldHit(sd.dt(), sd.dr(), raw, pen);
        sq.shieldHealth = Math.max(0, sq.shieldHealth - h[1]);
        int pct = (int) Math.round(sq.shieldHealth / sd.health() * 100);
        log.append(" The ").append(sd.name()).append(" set down in front of you takes it: ").append(Math.round(h[1])).append(" stopped, ").append(Math.round(h[0]))
                .append(" goes on (its condition ").append(pct).append(" %").append(pct <= 0 ? ": BROKEN" : pct < 50 ? ": holed, it only hides you now" : "").append(").");
        p.getWorld().playSound(p.getLocation(), org.bukkit.Sound.ITEM_SHIELD_BLOCK, 1f, 1f);
        return h[0];
    }

    /** What of a hit at him would go on past the base's wall, the pavise and the shield before him, nothing worn by it: a foe's look ({@link Judge}, 291). {@code shot}: only a shot meets the wall and the pavise. */
    double past(Player p, State s, Location from, double raw, double pen, boolean shot, boolean bullet) {
        Location at = p.getLocation();
        Ground.Work w = !shot || s.fight == null || s.fight.works.isEmpty() ? null
                : Ground.covering(s.fight.works, at.getX(), at.getY(), at.getZ(), from.getX(), from.getZ(), Rules.Part.TORSO, s.stance());
        if (w != null) raw = shieldHit(w.dt, w.dr, raw, pen)[0];
        State sq = shot ? wallCovering(p, from) : null;
        Data.Shield wall = sq == null ? null : Data.SHIELDS.get(sq.shield), held = covering(p, s, from);
        if (wall != null && !(bullet && wall.bulletsPass()) && sq.shieldHealth >= wall.health() * 0.5) raw = shieldHit(wall.dt(), wall.dr(), raw, pen)[0];
        if (held != null && !(bullet && held.bulletsPass())) raw = shieldHit(held.dt(), held.dr(), raw, pen)[0];
        return raw;
    }

    /** A holed set-down shield (under 50 %, not broken) still hides whoever is behind it: one more "in the way". */
    int wallObscures(Player p, Location from) {
        State sq = wallCovering(p, from);
        if (sq == null) return 0;
        Data.Shield sd = Data.SHIELDS.get(sq.shield);
        return sd != null && sq.shieldHealth > 0 && sq.shieldHealth < sd.health() * 0.5 ? 1 : 0;
    }

    /** The cells of the set-down shields: the enemies walk round them. */
    Set<Path.P> wallCells(Fight f) {
        Set<Path.P> l = new HashSet<>();
        if (f != null) for (Player q : players(f)) {
            State sq = states.get(q.getUniqueId());
            if (sq != null && sq.wall != null) l.add(new Path.P((int) Math.floor(sq.wall.x), sq.wall.y, (int) Math.floor(sq.wall.z)));
        }
        return l;
    }

    /** /sheet pavise: his standing shield set down a block in front of him, facing where he looks (4 AP), or taken up again (4 AP). */
    String pavise(Player p, Character c) {
        State s = state(p);
        if (s == null || s.fight == null) return "! a pavise is set down in a fight (Q: the fight's actions)";
        Data.Shield sd = s.shield == null ? null : Data.SHIELDS.get(s.shield);
        if (sd == null || !sd.stands()) return "! no standing shield (a pavise) with you";
        if (s.wall != null) {
            if (Math.hypot(p.getLocation().getX() - s.wall.x, p.getLocation().getZ() - s.wall.z) > 2.5) return "! go back to your " + sd.name() + " first (within 2 blocks)";
            if (!pay(p, s, c, PAVISE_AP, "taking up the " + sd.name())) return "! not enough AP (" + PAVISE_AP + ")";
            removeWall(s);
            s.slung = s.left != null;   // the 287th: with a weapon in the left hand it goes on his back
            LeftHand.draw(this, p, s);
            show(p, s, c, "the " + sd.name() + " taken up (" + PAVISE_AP + " AP)");
            return "You take up the " + sd.name() + " again (" + PAVISE_AP + " AP).";
        }
        if (s.shieldHealth <= 0) return "! your " + sd.name() + " is broken";
        if (s.slung) return "! your " + sd.name() + " hangs on your back: take it up first (" + PAVISE_AP + " AP)";
        Location l = p.getLocation();
        float yaw = l.getYaw();
        double r = Math.toRadians(yaw);
        Location at = l.clone().add(-Math.sin(r), 0, Math.cos(r));
        if (!at.getBlock().isPassable()) return "! no room in front of you";
        if (!pay(p, s, c, PAVISE_AP, "setting down the " + sd.name())) return "! not enough AP (" + PAVISE_AP + ")";
        s.wall = new Wall(at.getX(), at.getBlockY(), at.getZ(), yaw);
        s.wall.display = wallDisplay(at, yaw);
        LeftHand.draw(this, p, s);
        Sfx.to(p, "mode.next");
        show(p, s, c, "the " + sd.name() + " set down: a wall in front of you (" + PAVISE_AP + " AP)");
        return "You set the " + sd.name() + " down in front of you (" + PAVISE_AP + " AP): whoever stands close behind it is covered from its front "
                + "(" + sd.dt() + "/" + Math.round(sd.dr() * 100) + " %, its condition " + Math.round(s.shieldHealth / sd.health() * 100) + " %); your hands are free.";
    }

    /** The set-down shield's look: planks standing on the ground (cosmetic; a server without display entities shows none). */
    private UUID wallDisplay(Location at, float yaw) {
        try {
            Location base = new Location(at.getWorld(), at.getX(), at.getBlockY(), at.getZ(), yaw, 0);
            org.bukkit.entity.BlockDisplay d = at.getWorld().spawn(base, org.bukkit.entity.BlockDisplay.class, x -> {
                x.setBlock(Material.SPRUCE_PLANKS.createBlockData());
                x.setTransformation(new org.bukkit.util.Transformation(new org.joml.Vector3f(-0.35f, 0f, -0.08f), new org.joml.AxisAngle4f(),
                        new org.joml.Vector3f(0.7f, 1.3f, 0.16f), new org.joml.AxisAngle4f()));
            });
            return d.getUniqueId();
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** The set-down shield back in his hands (its look gone from the field). */
    void removeWall(State s) {
        if (s.wall == null) return;
        if (s.wall.display != null) { Entity e = pl.getServer().getEntity(s.wall.display); if (e != null) e.remove(); }
        s.wall = null;
    }

    /** 05d round 7: the Ketamine dart (the old Sedative dart): asleep in 30 rounds, so it ends a hunt, not a fight [EXAMPLE]. */
    static final int SEDATIVE_ROUNDS = 30;

    /**
     * The sleep darts' ladder (`04j` §7h, Marek 11-27 night, verbatim: *"just use that drug level as base with some other generic
     * chemical to make generic T3 tranquilizer ... With effect of sleep in 3 rounds or instant with double dose (but chance to make
     * target dying if not also add Naloxone). T4 version would make safe sleep in the instant and work on even large/highly resistant
     * creatures."*): the load's name picks the dose; {@code rounds} until asleep (0 = at once), {@code upTo} the biggest body (HP) it
     * puts to sleep (0 = any), {@code risky} the double dose's breathing stage. Game numbers only [the sizes and the risk mine, EXAMPLE].
     */
    record Dose(String name, int rounds, int upTo, boolean risky) {}

    /** A body up to this many HP is a person's or smaller: the dose's own time; bigger, the time grows with it [EXAMPLE]. */
    static final int PERSON_HP = 30;
    /** Over this many HP a creature is LARGE: only the Tier IV knockout puts it to sleep (Marek: *"work on even large"*) [EXAMPLE]. */
    static final int LARGE_HP = 60;
    /** The opium dart's body: a small animal (the dogs 19 HP, the ticks 17 by their mass, TODO 41) [EXAMPLE]. */
    static final int SMALL_HP = 20;
    /** The double dose's breathing stage: dead in this many rounds unless naloxone reaches him [EXAMPLE]. */
    static final int BREATH_ROUNDS = 10;

    /** The dose of a dart's load ({@code "Darts|<design>"}), or null for a plain dart. */
    static Dose dose(String load) {
        if (load == null) return null;
        if (load.contains("Knockout")) return new Dose("the knockout", 0, 0, false);
        if (load.contains("Tranquilliser") && load.contains("double")) return new Dose("the double dose", 0, LARGE_HP, true);
        if (load.contains("Tranquilliser")) return new Dose("the tranquilliser", 3, LARGE_HP, false);
        if (load.contains("Ketamine") || load.contains("Sedative")) return new Dose("the ketamine", SEDATIVE_ROUNDS, LARGE_HP, false);
        if (load.contains("Opium")) return new Dose("the opium", 20, SMALL_HP, false);
        return null;
    }

    /** Rounds until the dose puts a body of {@code hpMax} to sleep: -1 = too big for it (only drowsy), 0 = at once. */
    static int sleepRounds(Dose d, int hpMax) {
        if (d.upTo() > 0 && hpMax > d.upTo()) return -1;
        if (d.rounds() == 0 || d.upTo() == 0 || hpMax <= PERSON_HP) return d.rounds();
        return (int) Math.ceil(d.rounds() * hpMax / (double) PERSON_HP);
    }

    /** The double dose's chance to stop his breathing: 25 % on a person's body, more on a smaller one, less on a bigger [EXAMPLE]. */
    static double breathRisk(int hpMax) { return Math.max(0.05, Math.min(0.75, 0.25 * PERSON_HP / (double) Math.max(1, hpMax))); }

    /** `04d` §3.7, 07-ITEMS §4 (TODO 12, RULED 11-28): the poison darts' doses, the poison's own by its tier (15 / 30 / 60 / 120). */
    static final Map<String, Integer> POISON_DARTS = Map.of("Aconite darts", 15, "Venom darts", 30, "Poison darts", 60, "Toxin darts", 120);

    /** The poison a dart's load ({@code "Darts|<design>"}) carries, 0 for none. */
    static int poisonDose(String load) {
        if (load == null) return 0;
        for (Map.Entry<String, Integer> e : POISON_DARTS.entrySet()) if (load.endsWith("|" + e.getKey())) return e.getValue();
        return 0;
    }

    /** A figure's poison bar: a man's 40 (`04d`, 40 + 3 x the species' HP bonus, a human none), a bigger body more, by the cube root of
     *  its mass as its HP (TODO 41) [mine]. */
    static double poisonMax(Target t) { return 40.0 * Math.cbrt(Math.max(1, t.massKg) / Rules.BODY_KG); }

    /**
     * A poison dart's dose in a figure (`04d` §3.7, TODO 12, RULED 11-28: *"by the survival system's own poison"*, no new damage): his
     * bar fills, its stage takes its attributes as on a character (the stage's row in effects.json: Perception, Agility, Strength ...;
     * the stages' hourly HP do not come in a fight's minutes), and a full bar stops his heart. Only a dart that got through his armour
     * (Marek: Tier IV *"should not ignore armor"*): the caller's damage > 0.
     */
    static void poisonDart(Target t, int dose, StringBuilder log) { poisonDart(t, dose, log, "dart"); }

    /** As above; {@code what} the dose's carrier in the log (a dart, the wrist sting). */
    static void poisonDart(Target t, int dose, StringBuilder log, String what) {
        if (t.dead || dose <= 0 || t.machine) return;
        if (t.unpoisoned == null) t.unpoisoned = t.a.clone();
        t.poison += dose;
        double max = poisonMax(t);
        String him = t.melee ? "it" : "him";
        if (t.poison >= max) {
            t.dead = true;
            log.append(" The ").append(what).append("'s poison fills ").append(him).append(": Poison ").append(Txt.f(Math.round(t.poison))).append(" of ").append(Txt.f(Math.round(max)))
                    .append(", the heart stops. Dead.");
            return;
        }
        String st = Rules.stage(Rules.Stat.POISON, t.poison, max);
        Data.EffectRow r = st == null ? null : Data.EFFECTS.get(st);
        for (int i = 0; i < t.a.length; i++) t.a[i] = Math.max(1, t.unpoisoned[i] + (r == null || i >= r.mods().length ? 0 : r.mods()[i]));
        log.append(" The ").append(what).append("'s poison in ").append(him).append(": Poison ").append(Txt.f(Math.round(t.poison))).append(" of ").append(Txt.f(Math.round(max)))
                .append(st == null ? "" : " (" + st + ")").append(".");
    }

    /** A dart's dose lands in {@code tg} at {@code round}. */
    static void dart(Target tg, Dose d, int round, Random rnd, StringBuilder log) {
        if (d == null || tg.dead || tg.asleep || tg.machine) return;
        int n = sleepRounds(d, tg.hpMax);
        String him = tg.melee ? "it" : "him";
        if (n < 0) {
            tg.drowsy = true;
            log.append(" ").append(cap(d.name())).append(" is too little for ").append(him).append(": only drowsy (AP −1 each turn).");
            return;
        }
        if (n == 0) {
            tg.out = true; tg.outRounds = 9999; tg.asleep = true; tg.sedatedAt = -1;
            log.append(" ").append(cap(d.name())).append(": asleep at once, out of the fight.");
            if (d.risky() && rnd.nextDouble() < breathRisk(tg.hpMax)) {
                tg.breathStopAt = round + BREATH_ROUNDS;
                log.append(" HIS BREATHING STOPS: naloxone within ").append(BREATH_ROUNDS).append(" rounds, or ").append(tg.melee ? "it dies" : "he dies").append(".");
            }
            return;
        }
        if (tg.sedatedAt < 0 || round + n < tg.sedatedAt) {
            tg.sedatedAt = round + n;
            log.append(" ").append(cap(d.name())).append(" is in ").append(him).append(": asleep in ").append(n).append(" rounds, unless the fight ends first.");
        }
    }

    private static String cap(String s) { return s.isEmpty() ? s : java.lang.Character.toUpperCase(s.charAt(0)) + s.substring(1); }

    /** 05d round 7: tearing free of the bolas or the net, a turn: d100 <= 10 x Strength (a jaw trap harder by its hold). */
    static boolean tearsFree(int strength, int d100) { return tearsFree(strength, d100, 0); }

    static boolean tearsFree(int strength, int d100, int hold) { return d100 <= 10 * strength - hold; }

    // ------------------------------------------------------------------ THE TRAPS (05d §7c, RULED rounds 7-8)
    /** A walker spots a trap on d100 <= 10 x Perception + 1/2 his skill of its kind - 1/2 the setter's + its spot modifier. */
    static boolean spots(int perception, double walkerSkill, double setterSkill, int spotMod, int d100) {
        return d100 <= 10 * perception + walkerSkill / 2 - setterSkill / 2 + spotMod;
    }

    /** Inside a directional mine's cone: within its range and half its angle either side of the way it faces (yaw 0 = +z). */
    static boolean inCone(float yaw, double tx, double tz, double x, double z, int coneDeg, int range) {
        double dx = x - tx, dz = z - tz, d = Math.hypot(dx, dz);
        if (d > range + 0.5 || d < 1e-6) return d < 1e-6;
        double r = Math.toRadians(yaw);
        return (-Math.sin(r) * dx + Math.cos(r) * dz) / d >= Math.cos(Math.toRadians(coneDeg / 2.0)) - 1e-9;
    }

    /** A trap of the party's on this cell, not sprung. */
    static Trap trapAt(Fight f, int x, int y, int z) {
        if (f == null) return null;
        for (Trap t : f.traps) if (!t.sprung && t.x == x && t.y == y && t.z == z) return t;
        return null;
    }

    /** The cells of the traps the enemies have spotted: they walk round them. */
    static Set<Path.P> knownTraps(Fight f) {
        Set<Path.P> l = new HashSet<>();
        if (f != null) for (Trap t : f.traps) if (!t.sprung && t.known) l.add(new Path.P(t.x, t.y, t.z));
        return l;
    }

    /**
     * His skill setting and hiding a trap: its kind's, + an effect's {@code restrain_bonus} for a trap that holds (a snare, a leg-hold
     * trap; Web master, RULED 12-12: *"+70 % to his Traps skill with a restrictive trap (setting and hiding it)"*).
     */
    static double trapSkill(Character c, Data.TrapDef def) {
        return weaponSkill(c, def.kind()) + (def.effect().equals("held") ? c.other("restrain_bonus") : 0) + (Feats.is(c, "Thief") ? 25 : 0);   // TODO 59; +10 until the 213th
    }

    /** The same bonus to hit with a weapon that entangles (a thrown net, bolas, a lasso; Web master, RULED 12-12). */
    static int restrainToHit(Character c, Weapon w) {
        return w.entangle.isEmpty() ? 0 : (int) Math.round(c.other("restrain_bonus"));
    }

    /** /sheet trap [name]: sets the first trap of his own (or the one named) on the block he looks at, within 2 blocks, its AP. */
    /** A soul sold for a full turn's AP: on his turn only. */
    String refill(Player p) {
        State s = state(p);
        if (s == null || s.fight == null || s.fight.over || !s.fight.turn.contains(p.getUniqueId())) return "! only on your turn in a fight";
        int max = pl.character(p).apMax();
        if (s.ap >= max) return "! your AP are full";
        s.apAtAnchor += max - s.ap;
        s.ap = max;
        return "your AP are full again (" + max + ")";
    }

    /** The 214th: something won in the middle of a fight, into a free place of the pack he has with him; false: none is free. */
    boolean pocket(State s, ItemStack it) {
        if (s.saved == null || it == null) return false;
        for (int i = 0; i < Math.min(36, s.saved.length); i++) if (s.saved[i] != null && s.saved[i].isSimilar(it) && s.saved[i].getAmount() < s.saved[i].getMaxStackSize()) { s.saved[i].setAmount(s.saved[i].getAmount() + 1); return true; }
        for (int i = 9; i < Math.min(36, s.saved.length); i++) if (s.saved[i] == null || s.saved[i].getType().isAir()) { s.saved[i] = it; return true; }
        return false;
    }

    String setTrap(Player p, Character c, String[] args) {
        State s = state(p);
        if (s == null || s.fight == null) return "! traps are set in a fight (Q: the fight's actions); a pit or a deadfall is dug before one (the encounter's menu: Dig)";
        String want = args.length > 1 ? String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length)).toLowerCase(Locale.ROOT) : "";
        Production.Design pick = null;
        for (ItemStack it : s.saved) {
            Production.Design d = Items.made(Items.id(it));
            if (d == null || !Data.TRAPS.containsKey(d.name) || !want.isEmpty() && !d.name.toLowerCase(Locale.ROOT).startsWith(want)) continue;
            int have = 0;
            for (ItemStack x : s.saved) { Production.Design e = Items.made(Items.id(x)); if (e != null && e.key().equals(d.key())) have += x.getAmount(); }
            if (have > s.used.getOrDefault(d.key(), 0)) { pick = d; break; }
        }
        if (pick == null) return "! no trap of yours left to set" + (want.isEmpty() ? "" : " named " + want);
        Data.TrapDef def = Data.TRAPS.get(pick.name);
        if (def.ap() < 0) return "! a " + def.name() + " is dug before a fight, not in one (the encounter's menu: Dig, before an ambush or a hunt)";
        RayTraceResult r = p.rayTraceBlocks(3, FluidCollisionMode.NEVER);
        if (r == null || r.getHitBlock() == null || r.getHitPosition().distance(p.getEyeLocation().toVector()) > 3.5) return "! look at the ground within 2 blocks";
        org.bukkit.block.Block cell = r.getHitBlock().getRelative(org.bukkit.block.BlockFace.UP);
        if (!cell.isPassable()) return "! no room there";
        if (trapAt(s.fight, cell.getX(), cell.getY(), cell.getZ()) != null) return "! a trap is there already";
        int setAp = Feats.setAp(c, def);
        if (!pay(p, s, c, setAp, "setting the " + def.name())) return "! not enough AP (" + setAp + ")";
        s.used.merge(pick.key(), 1, Integer::sum);
        double skill = trapSkill(c, def);
        s.fight.traps.add(new Trap(def, cell.getX(), cell.getY(), cell.getZ(), p.getUniqueId(), skill, p.getLocation().getYaw()));
        int away = Laurels.retreat(c, def);   // Explosive Retreat: two steps away from it
        s.ap += away;
        s.apAtAnchor += away;
        p.spawnParticle(org.bukkit.Particle.HAPPY_VILLAGER, cell.getLocation().add(0.5, 0.2, 0.5), 6, 0.3, 0.1, 0.3, 0);
        Sfx.to(p, "mode.next");
        show(p, s, c, "the " + def.name() + " is set (" + setAp + " AP; your " + def.kind() + " " + Math.round(skill) + ")");
        return (away > 0 ? "Explosive Retreat: +" + away + " AP. " : "") + "Set the " + def.name() + " at " + cell.getX() + " " + cell.getY() + " " + cell.getZ() + " (" + def.kind() + " " + Math.round(skill) + ").";
    }

    /** An enemy walks onto a trap he did not spot: it springs on him. */
    void spring(Player p, State s, Trap tr, LivingEntity le, Target t) {
        if (tr.sprung || t.dead) return;
        Data.TrapDef d = tr.def;
        tr.sprung = !d.effect().equals("noise") && !d.effect().equals("alert");   // an alarm sounds again
        Fight f = s.fight;
        boolean ours = tr.owner == null;   // the 212th: one of theirs, and somebody else walked into it
        Snares.unmark(this, tr);
        StringBuilder log = new StringBuilder((ours ? "YOUR " + d.name().toUpperCase(Locale.ROOT) : "A " + d.name().toUpperCase(Locale.ROOT) + " of " + tr.owner) + " springs on " + t.name + ": ");
        Location at = new Location(le.getWorld(), tr.x + 0.5, tr.y, tr.z + 0.5);
        switch (d.effect()) {
            case "charge" -> {   // the 146th: the smart anti-tank mine's shaped charge strikes the one who set it off, from above
                Sfx.at(at, "explosion");
                le.getWorld().spawnParticle(org.bukkit.Particle.EXPLOSION, at.clone().add(0, 0.5, 0), 1);
                int dmg = Combat.damage(d.min() + rnd.nextInt(d.max() - d.min() + 1), 1, 0, d.pen(), t.dtAt(Rules.Part.TORSO), t.drAt(Rules.Part.TORSO), d.pen() >= 0.8);
                log.append("its charge strikes down through him: ").append(dmg).append(" HP");
                if (dmg > 0) hurt(le, t, dmg, Combat.critEffects(Rules.Part.TORSO, 0, t.a), false, 0, log);
            }
            case "held", "fall", "knock", "cut" -> {
                Rules.Part by = trapPart(d.effect());   // TODO 34: it takes him by the leg; TODO 123: the jaws and the stakes through the boot
                int dmg = d.max() <= 0 ? 0 : Combat.damage(d.min() + rnd.nextInt(d.max() - d.min() + 1), 1, 0, d.pen(), t.dtAt(by), t.drAt(by), d.pen() >= 0.8);
                log.append(dmg).append(" HP");
                if (dmg > 0) hurt(le, t, dmg, Combat.critEffects(by, 0, t.a), false, 0, log);
                if (!t.dead && d.effect().equals("held")) { t.entangled = 1; t.hold = d.hold(); log.append("; HELD by a leg (he tears free on d100 <= 10 x Strength").append(d.hold() > 0 ? " - " + d.hold() : "").append(")"); }
                if (!t.dead && d.effect().equals("knock")) { t.down = true; log.append("; knocked down"); }
                if (!t.dead && d.effect().equals("fall")) { t.down = true; t.inPit = true; log.append("; in the pit (his next turn goes on climbing out)"); }
            }
            case "blast" -> {
                log.append("it blows.");
                spare = d.friendSafe() ? PARTY : 0;   // the 147th: a smart mine spares the party
                double more = ours ? Feats.blast(pl.character(p), false, false) : 1;   // TODO 59: Demolition Expert, Firebug
                try { explode(p, s, pl.character(p), at, le, 0, log, (int) Math.round(more * d.min()), (int) Math.round(more * d.max())); } finally { spare = 0; }
            }
            case "cone" -> {
                log.append("the steel balls sweep the cone:");
                for (Map.Entry<UUID, Target> en : f.targets.entrySet()) {
                    Entity e = pl.getServer().getEntity(en.getKey());
                    Target x = en.getValue();
                    if (x.dead || !(e instanceof LivingEntity xe) || !inCone(tr.yaw, at.getX(), at.getZ(), xe.getLocation().getX(), xe.getLocation().getZ(), d.cone(), d.range())) continue;
                    if (d.friendSafe() && x.ally) continue;   // the 147th: a smart mine spares the party's allies too
                    int dmg = spread(x, xe, at, (ours ? Feats.blast(pl.character(p), false, false) : 1) * (d.min() + rnd.nextInt(d.max() - d.min() + 1)), 1, false);   // TODO 92: every part seen from the trap
                    log.append(" ").append(x.name).append(" ").append(dmg).append(" HP;");
                    hurt(xe, x, dmg, Combat.critEffects(Rules.Part.TORSO, 0, x.a), false, 0, log);
                }
                at.getWorld().spawnParticle(org.bukkit.Particle.EXPLOSION, at, 1);
                Sfx.at(at, "explosion");
                flash(at);
            }
            case "shock" -> {
                int zap = Combat.damage(d.shockMin() + rnd.nextInt(Math.max(1, d.shockMax() - d.shockMin() + 1)), 1, 0, 0, 0, 0, false);
                log.append(zap).append(" Electrical");
                hurt(le, t, zap, Combat.critEffects(Rules.Part.LEFT_LEG, 0, t.a), false, 0, log);
                if (!t.dead) log.append(shock(t, zap, machine(t), wet(le), d100));
            }
            default -> {   // noise, alert: he is seen where he is for a round
                le.setGlowing(true);
                pl.getServer().getScheduler().runTaskLater(pl, () -> le.setGlowing(false), 20L * 6);
                log.append(d.effect().equals("noise") ? "it rattles: he is there." : "a silent alert on your radio: he is there.");
            }
        }
        tell(f, log.toString(), NamedTextColor.GOLD);
    }

    /** Where a trap takes the one who walks into it (TODO 123): a leg-hold trap's jaws and a pit's stakes at the foot, through the boot;
     *  a wire and a deadfall at the leg [mine]. */
    static Rules.Part trapPart(String effect) { return effect.equals("held") || effect.equals("fall") ? Rules.Part.LEFT_FOOT : Rules.Part.LEFT_LEG; }

    /** A long action's payment (05d round 7: *"very long actions ... in parts"*): {pay now, paid after}; done when paid after = need. */
    static int[] partPay(int need, int done, int ap) {
        int pay = Math.max(0, Math.min(ap, need - done));
        return new int[]{pay, done + pay};
    }

    /** A reload, in parts across turns when it is longer than the AP at hand. */
    private void reloadStep(Player p, State s, Character c, Weapon w) {
        if (!canCock(c.attrs(false)[Rules.S], w)) { Sfx.to(p, "ap.lacking"); show(p, s, c, "the " + w.name + "'s draw is too strong for you to cock, even with a crank"); return; }
        int need = reloadAp(c, w, Accessories.fastReload(s.acc.get(w.tag)), fouled(s, w), cap(s, w) - ammoOf(s, w));   // 173: a revolver round by round
        String key = "reload:" + w.tag;
        int[] pp = partPay(need, s.progress.getOrDefault(key, 0), s.ap);
        if (pp[0] <= 0) { Sfx.to(p, "ap.lacking"); show(p, s, c, "no AP left: the reload goes on next turn (" + pp[1] + " of " + need + " AP)"); return; }
        if (!pay(p, s, c, pp[0], "reloading")) return;
        Sfx.at(p.getLocation(), "pistol.reload");
        if (pp[1] < need) { s.progress.put(key, pp[1]); show(p, s, c, "reloading the " + w.name + ": " + pp[1] + " of " + need + " AP (it goes on next turn)"); return; }
        s.progress.remove(key);
        reload(s, w);
        show(p, s, c, "reloaded the " + w.name + " (" + need + " AP)");
    }

    /** Cleaning a fouled black-powder bore: 35 AP, in parts; the shots counted from nothing again. */
    private void cleanStep(Player p, State s, Character c, Weapon w) {
        String key = "clean:" + w.tag;
        int[] pp = partPay(CLEAN_AP, s.progress.getOrDefault(key, 0), s.ap);
        if (pp[0] <= 0) { Sfx.to(p, "ap.lacking"); show(p, s, c, "no AP left: the cleaning goes on next turn (" + pp[1] + " of " + CLEAN_AP + " AP)"); return; }
        if (!pay(p, s, c, pp[0], "cleaning")) return;
        if (pp[1] < CLEAN_AP) { s.progress.put(key, pp[1]); show(p, s, c, "cleaning the " + w.name + ": " + pp[1] + " of " + CLEAN_AP + " AP"); return; }
        s.progress.remove(key);
        s.fired.remove(w.tag);
        s.mode.put(w.kept, 0);
        show(p, s, c, "the " + w.name + "'s bore is clean (" + CLEAN_AP + " AP)");
    }

    /**
     * THE SHOCK ON A PLAYER (05d round 5, Marek 11-25: *"Should players be shocked too, once robots with electric arms arrive? - yes."*;
     * the rule of §2e): the Electrical damage that passed his armour's Isolation, x1.5 wet; he endures it on d100 <= End x 10 + 20 - 10 x
     * the damage; not endured: that many AP (at least 2) less next turn, 8+ knocks him down (Stonewall keeps him up). Returns the log.
     */
    String shockPlayer(Player p, State s, Character c, int passed, boolean wet) {
        int e = (int) Math.round(passed * (wet ? 1.5 : 1));
        if (e <= 0) return "";
        String metal = Flaws.current(c, passed);   // TODO 52
        String surge = Emp.surge(c, passed, rnd);   // TODO 40 (RULED 11-29: *"the electrical damage should act as EMP"*)
        String emp = (metal.isEmpty() ? "" : " And " + metal + ".") + (surge.isEmpty() ? "" : " The current as an EMP (" + passed + ")" + surge + ".");
        int need = c.attrs(false)[Rules.E] * 10 + 20 - 10 * e, roll = d100.getAsInt();
        if (Feats.passes(c, roll, need)) return " The shock: " + e + " Electrical, you endure it (d100 " + roll + (roll <= need ? " <= " : ", lucky, against ") + need + ")." + emp;
        int lose = Math.max(2, e);
        s.apLoss = Math.max(s.apLoss, lose);
        boolean down = e >= 8 && !Feats.is(c, "Stonewall") && !Genes.stands(c);
        if (down) { s.legs.clear(); s.legs.add(new Leg(2, p.getLocation().toBlockLocation())); }
        return " The shock: " + e + " Electrical, you do not endure it (d100 " + roll + " > " + Math.max(0, need) + "): AP -" + lose + " next turn"
                + (down ? ", knocked down" : "") + "." + emp;
    }

    /**
     * THE SHOCK (05d §2e, round 4, Marek: *"The effect should not arrive always, just when it passes armor, does enough lightning damage
     * and the target does not endure it. Try to make it somewhat realistic."*) [the numbers mine]: the Electrical damage that passed the
     * armour's Isolation (a weapon's arc jumps cloth: an NPC's clothes stop none) x2 on a robot or drone, x1.5 wet; a living target
     * endures it on d100 <= End x 10 + 20 - 10 x the damage (a strong current locks the muscles whoever you are); not endured: it loses
     * that many AP next turn (at least 2), and 8+ knocks it down. A machine is not shocked (TODO 28, RULED 11-29: *"Robot shock - I think
     * they should not be shocked and instead have EMP effect in the hit part"*: {@link Emp#robotHit}): "". Returns the log's part.
     */
    static String shock(Target t, int passed, boolean machine, boolean wet, java.util.function.IntSupplier d100) {
        if (machine) return "";
        int e = (int) Math.round(passed * (wet ? 1.5 : 1));
        if (e <= 0) return "";
        boolean hit;
        String why;
        {
            int need = t.a[Rules.E] * 10 + 20 - 10 * e, roll = d100.getAsInt();
            hit = roll > need;
            why = hit ? "he does not endure it (d100 " + roll + " > " + Math.max(0, need) + ")" : "he endures it (d100 " + roll + " <= " + need + ")";
        }
        if (!hit) return " The shock: " + e + " Electrical, " + why + ".";
        t.apLoss = Math.max(t.apLoss, Math.max(2, e));
        if (e >= 8) t.down = true;
        return " The shock: " + e + " Electrical, " + why + ": AP -" + Math.max(2, e) + " next turn" + (e >= 8 ? ", knocked down" : "") + ".";
    }

    static boolean machine(Target t) { if (t.machine) return true; String k = t.kind.toLowerCase(Locale.ROOT); return k.contains("robot") || k.contains("drone"); }

    /** The gun the kill XP measures by (TODO 41; OPEN 21, Marek 11-29: *"something stronger than 5.56 carbine"*, one way for all):
     *  the hits a hunting rifle needs (12-28, Tier IV R1, the common long gun) [the gun mine; the carbine's 0.4-2.4 through DT 8-13
     *  made the armoured robots' XP explode, the 12.7 rifle he found excessive]. */
    static final String KILL_XP_GUN = "Hunting rifle";

    /** The HP a hit of the yardstick gun takes through this DT and DR, averaged over its damage range (the game's own {@link Combat#damage}). */
    static double yardstickHit(int dt, double dr) {
        Weapon w = GEAR.get(KILL_XP_GUN);
        int lo = w == null ? 12 : w.minDmg, hi = w == null ? 28 : w.maxDmg;
        double sum = 0;
        for (int d = lo; d <= hi; d++) sum += Combat.damage(d, 1, 0, 0, dt, dr, false);
        return sum / (hi - lo + 1);
    }

    /** Its damage a turn: its gun's average a shot × the shots its AP allow, or its own attack's average × the attacks (at least one). */
    static double perTurn(Target t) {
        int ap = Rules.ap(t.a);
        if (!t.melee && t.gun != null && !t.gun.modes.isEmpty()) {
            int shot = Math.max(1, t.gun.modes.get(0).ap());
            double mean = (t.gun.minDmg + t.gun.maxDmg) / 2.0, single = mean * Math.max(1, ap / shot);
            Mode burst = Raiders.burstMode(t);   // OPEN 42 (RULED 11-30: *"Should the XP count the burst? - yes."*): its rounds at the target
            return burst == null ? single : Math.max(single, mean * Combat.burstAtTarget(burst.ammo()) * (ap / Math.max(1, burst.ap())));
        }
        return (t.minDmg + t.maxDmg) / 2.0 * Math.max(1, ap / Math.max(1, t.attackAp));
    }

    /**
     * A figure's kill XP (TODO 41: {@link Rules#killXp}, 9 × the harm it can do before it dies) through the armour it HAS (Marek
     * 12-01: *"XP should include the equipment in the calculation"*): the outfit drawn, its pieces at their condition ({@link #yardstickHit(Target)}).
     */
    static long killXp(Target t) { return Rules.killXp(t.hpMax, yardstickHit(t), perTurn(t)); }

    /**
     * The yardstick's hit on this figure: by part where its armour differs (TODO 34), the hunting rifle's hit where an unaimed hit
     * lands (a man's front areas, {@link Rules#strikeShares}; a creature's {@link #CREATURE_SHARES}), each part through its own
     * armour, the mean [mine: the areas' weights]; else through its one value.
     */
    static double yardstickHit(Target t) {
        if (t.partDt == null) return yardstickHit(t.dt, t.dr);
        Map<Rules.Part, Double> sh = t.humanoid ? Rules.strikeShares(0, false, false, 1, 0) : CREATURE_SHARES;
        double sum = 0, hit = 0;
        for (Map.Entry<Rules.Part, Double> e : sh.entrySet()) {
            sum += e.getValue();
            hit += e.getValue() * yardstickHit(t.dtAt(e.getKey()), t.drAt(e.getKey()));
        }
        return sum <= 0 ? yardstickHit(t.dt, t.dr) : hit / sum;
    }

    /** The kill XP it was made with, else worked out now. */
    static long xpOf(Target t) { return t.xp >= 0 ? t.xp : killXp(t); }

    /** The magazine with its accessory (05d §5: an extended magazine x2, a drum x3). */
    static int cap(State s, Weapon w) { return (w.cell > 0 ? w.cell : w.magazine) * Accessories.magazine(s.acc.get(w.tag)); }

    /** An accessory's own attack chosen as the mode (05d §5: the bayonet, the launcher): its weapon, or null. */
    static Weapon accessoryWeapon(State s, Weapon w, Mode m) {
        for (String at : Accessories.attacks(s.acc.get(w.tag)))
            if (m.name().equals(at) || (at.equals("Under-barrel launcher") && m.name().startsWith("Launcher"))) return GEAR.get(at);
        return null;
    }

    /** The rounds he carries of a category (its calibre): every load of it; Power cells by the shots. */
    static int reserveOf(State s, String kind) {
        int n = s.reserve.getOrDefault(kind, 0);
        for (Map.Entry<String, Integer> e : s.reserve.entrySet()) if (e.getKey().startsWith(kind + "|")) n += e.getValue();
        return n;
    }

    /** The load in the magazine, for the lines (" of 9x19 JHP"), or "". */
    static String loadName(State s, Weapon w) {
        String k = s.load.get(w.tag);
        return k == null ? "" : " " + k.substring(k.indexOf('|') + 1);
    }

    /** The load's design in the weapon's magazine, or null (the demo, Power, a load the data lost). */
    static Production.Design loaded(State s, Weapon w) {
        String k = s.load.get(w.tag);
        if (k == null) return null;
        int i = k.indexOf('|');
        return Production.design(k.substring(0, i), k.substring(i + 1));
    }

    /** The ammo's damage modifier and penetration of a shot: his own load's (05d round 1), else the weapon's own (the demo). */
    static double[] ammoMods(State s, Weapon w) {
        if (w.melee() || w.thrown) return new double[]{0, w.pen};
        Production.Design d = s.own ? loaded(s, w) : null;
        double[] m = d != null && d.dmg != null ? new double[]{d.dmg, d.pen != null ? d.pen : 0} : new double[]{w.ammoDamage, w.ammoPenetration};
        if (d != null && HOT_CHAMBER.equals(w.provides) && !HOT_CHAMBER.equals(d.needs)) m[0] = todaysLoad(m[0]);
        return m;
    }

    /** TODO 108 (RULED 12-12, 14th; `05c-WEAPONS` §1-§3): the 2040s chamber, 1.25 the energy with its own Ammo IV load. */
    static final String HOT_CHAMBER = "high-pressure chamber";

    /** Today's load in a 2040s gun: the old cartridge's energy, so the damage / sqrt(1.25) (the gun's numbers are with its hot load). */
    static double todaysLoad(double dmgMod) { return (1 + dmgMod) / Math.sqrt(1.25) - 1; }

    /** May this load ("category|name") go into this gun? A 2040s load needs the 2040s chamber, a guided round the seeker's link. */
    static boolean fits(Weapon w, String key) {
        Production.Design d = design(key);
        return d == null || d.needs == null || d.needs.isEmpty() || d.needs.equals(w.provides);
    }

    /** A load made for this gun (its "provides"): the one it reaches for first. */
    static boolean own(Weapon w, String key) {
        Production.Design d = design(key);
        return d != null && d.needs != null && !d.needs.isEmpty() && d.needs.equals(w.provides);
    }

    private static Production.Design design(String key) {
        int i = key.indexOf('|');
        return i < 0 ? null : Production.design(key.substring(0, i), key.substring(i + 1));
    }

    /** TODO 108: the range of a shot: a guided round's own, else the gun's. */
    static int rangeOf(State s, Weapon w) {
        Production.Design d = s != null && s.own ? loaded(s, w) : null;
        return d != null && d.range > 0 ? d.range : w.range;
    }

    /**
     * Loads the weapon: the demo's from nothing; his own from the rounds he carries of its calibre (a thrown weapon never reloads):
     * one load a magazine, the one in it while he has more of it, else the load he carries most of [mine]; Power by each shot's draw.
     */
    static boolean reload(State s, Weapon w) {
        if (!s.own) { s.ammo.put(w.tag, cap(s, w)); return true; }
        if (w.thrown) return false;
        String key = w.ammoKind;
        if (s.reserve.getOrDefault(key, 0) <= 0) {
            String in = s.load.get(w.tag);
            key = in != null && s.reserve.getOrDefault(in, 0) > 0 && fits(w, in) ? in : null;
            if (key == null) {   // its own loads first (a 2040s gun's hot ones, a guided launcher's guided), then the most of the rest
                long most = 0;
                for (Map.Entry<String, Integer> e : s.reserve.entrySet())
                    if (e.getKey().startsWith(w.ammoKind + "|") && e.getValue() > 0 && fits(w, e.getKey())) {
                        long score = (own(w, e.getKey()) ? 1_000_000L : 0) + e.getValue();
                        if (score > most) { most = score; key = e.getKey(); }
                    }
            }
        }
        if (key == null) return false;
        int per = drawOf(w);   // TODO 81: a fusion weapon's shot (a blade's blow) draws by its output
        int have = s.reserve.getOrDefault(key, 0), n = Math.min(cap(s, w) - ammoOf(s, w), have / per);
        if (n <= 0) return false;
        s.reserve.put(key, have - n * per);
        s.ammo.put(w.tag, ammoOf(s, w) + n);
        if (key.contains("|")) s.load.put(w.tag, key);
        return true;
    }

    private static boolean quickItem(String id) { return id.equals("stim") || id.equals("grenade") || id.equals("firegren") || id.equals("gasgren") || id.equals("empgren") || id.equals("smokepot") || id.equals("flashgren") || id.equals("flare"); }

    // ------------------------------------------------------------------ the belt (Marek 11-27, verbatim: *"it should be possible for players
    // to change what is on their belts by getting it from inventory."*)
    /** The belt's quick slots of the hotbar (slots 6-7 wait for a belt or bandolier item). */
    static final int BELT_FIRST = 2, BELT_LAST = 5;
    /** Fallout 2: using an item in a fight, 2 AP (its Stimpak's). */
    static final int BELT_AP = 2;

    static boolean onBelt(int slot) { return slot >= BELT_FIRST && slot <= BELT_LAST; }

    /**
     * A real item the player put on a belt slot from his pack (the pack opened for 4 AP, Fallout 2's): right click uses it on himself
     * for {@value #BELT_AP} AP: the Super Stimpak and the Hypo (`Meds.inject`), a chem (its dose), a medicine taken by oneself (the Blood
     * Pack, antivenom, the salts, Virex ...). One of the stack is used; the fight's end takes it from his gear (`settleGear`). The
     * Stimpak keeps its own belt slot (counted at the start), so a Stimpak stack moved there is not a second supply.
     */
    String useBelt(Player p, State s, Character c, int slot) {
        ItemStack it = p.getInventory().getItem(slot);
        String iid = Items.id(it);
        if (iid == null || it == null) { show(p, s, c, null); return null; }
        String med = Meds.name(iid), what;
        if (iid.equals("gear:Stimpak")) { show(p, s, c, "the Stimpaks are on your belt already (their own slot)"); return null; }
        if (PlayerDrones.drone(iid) != null) return drones.use(p, s, c, slot);   // TODO 28: launch it, or fly it
        if (Jammer.is(iid)) return Jammer.toggle(this, p, s, c, slot);   // TODO 28: on or off
        if (!beltUsable(iid)) { show(p, s, c, Items.title(iid) + " is not used from the belt"); return null; }
        boolean injector = med != null && Meds.INJECTORS.contains(med), self = med != null && (Meds.SELF.contains(med) || Meds.VACCINES.containsKey(med));
        if (!pay(p, s, c, BELT_AP, Items.title(iid))) return null;
        if (injector) what = Meds.inject(c, med, rnd);
        else if (self) what = Meds.useSelf(c, med, rnd);
        else what = c.dose(Data.CHEMS.get(iid.substring(5)), rnd);
        Sfx.at(p.getLocation(), injector ? "stimpak" : "chem");
        it.setAmount(it.getAmount() - 1);
        p.getInventory().setItem(slot, it.getAmount() > 0 ? it : null);
        s.used.merge("item:" + iid, 1, Integer::sum);
        show(p, s, c, what + " (" + BELT_AP + " AP)");
        return what;
    }

    // ------------------------------------------------------------------ the medic's doses (TODO 15, `MedDarts`)
    /** One a medic can help in this fight: another player of it ({@code c}), or an enemy the double dose left not breathing ({@code t}). */
    record Patient(Entity e, String name, Character c, Target t) {
        boolean enemy() { return t != null; }
    }

    /** Those he can help now: the fight's other players and the enemies not breathing from the double dose (naloxone takes them alive). */
    List<Patient> patients(Player p, State s) {
        List<Patient> l = new ArrayList<>();
        if (s == null || s.fight == null) return l;
        for (Player q : players(s.fight)) if (!q.equals(p)) l.add(new Patient(q, q.getName(), pl.character(q), null));
        for (Map.Entry<UUID, Target> e : s.fight.targets.entrySet()) {
            Target t = e.getValue();
            if (t.dead || t.breathStopAt < 0) continue;
            Entity en = pl.getServer().getEntity(e.getKey());
            if (en != null) l.add(new Patient(en, t.name, null, t));
        }
        return l;
    }

    /** The patient by his entity's id, or null (healed past needing it, gone, dead). */
    Patient patient(Player p, State s, UUID id) {
        for (Patient o : patients(p, s)) if (o.e().getUniqueId().equals(id)) return o;
        return null;
    }

    /** Why this dose cannot go into him, or null (an enemy takes only naloxone, for the double dose's breathing). */
    static String refuse(Patient o, String drug, Character medic) {
        if (o.enemy()) return drug.equals("Naloxone") ? null : "only naloxone for " + o.name() + " (the double dose stopped his breathing)";
        return MedDarts.refuse(o.c(), drug, medic.skill("Medicine"));
    }

    private String dose(Patient o, String drug, Character medic) {
        return o.enemy() ? MedDarts.naloxone(o.t()) : MedDarts.give(o.c(), drug, medic.skill("Medicine"), rnd, medic);
    }

    /** His doses of a drug in the fight: the Stimpaks counted at its start, the rest in his inventory now (the belt and the pack). */
    int doses(Player p, State s, String drug) {
        if (drug.equals("Stimpak")) return s.own ? s.quick.getOrDefault("stim", 0) : 0;
        int n = 0;
        for (ItemStack it : p.getInventory().getContents()) if (it != null && MedDarts.isDose(Items.id(it), drug)) n += it.getAmount();
        return n;
    }

    /** Takes one dose: gone from his gear at the fight's end, as the belt's. */
    boolean takeDose(Player p, State s, String drug) {
        if (drug.equals("Stimpak")) {
            if (!s.own || s.quick.getOrDefault("stim", 0) <= 0) return false;
            s.quick.merge("stim", -1, Integer::sum);
            s.used.merge("stim", 1, Integer::sum);
            if (s.quick.getOrDefault("stim", 0) <= 0)
                for (int i = 0; i < 9; i++) if ("stim".equals(id(p.getInventory().getItem(i))))
                    p.getInventory().setItem(i, tagged(Material.GRAY_STAINED_GLASS_PANE, "locked", "none left", "used up in this fight"));
            return true;
        }
        var inv = p.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack it = inv.getItem(i);
            String iid = Items.id(it);
            if (it == null || !MedDarts.isDose(iid, drug)) continue;
            it.setAmount(it.getAmount() - 1);
            inv.setItem(i, it.getAmount() > 0 ? it : null);
            if (s.own) s.used.merge("item:" + iid, 1, Integer::sum);
            return true;
        }
        return false;
    }

    /** The dart weapon in his hand (a Dart gun, a Blowgun), or null. */
    Weapon dartWeapon(Player p) {
        Weapon w = heldWeapon(p);
        return w != null && w.ammoKind.equals("Darts") ? w : null;
    }

    /** The plain darts he has for a dose: those he carries and the one in the gun if it is plain. */
    static int plainDarts(State s, Weapon w) {
        int n = s.reserve.getOrDefault(MedDarts.PLAIN, 0);
        if (MedDarts.PLAIN.equals(s.load.get(w.tag))) n += ammoOf(s, w);
        return n;
    }

    /** A medic's dart: filling a plain dart with the dose and loading it (the gun's reload), then its single shot, aimed (+1 AP). */
    static int dartAp(Character c, Weapon w) { return reloadAp(c, w, false) + apOf(c, w, w.modes.get(0)) + 1; }

    /** Where the medic aims a dart at him: the site with the least armour (RULED 11-28). */
    Rules.Part dartPart(Patient o) { return MedDarts.aim(x -> dtOn(o, x)); }

    /** The medic's dart at that part of him: the chance to hit as an aimed shot (a player does not dodge his medic's dart: no AC [mine]); -1 = out of range or sight. */
    int dartChance(Player p, State s, Character c, Weapon w, Entity to, Rules.Part part) {
        if (!(to instanceof LivingEntity le) || !le.getWorld().equals(p.getWorld())) return -1;
        Location eye = p.getEyeLocation();
        Vector v = le.getEyeLocation().toVector().subtract(eye.toVector());
        double d = v.length();
        if (d > w.range) return -1;
        if (d > 1e-6 && p.getWorld().rayTraceBlocks(eye, v.clone().normalize(), d, FluidCollisionMode.NEVER, true) != null) return -1;
        Combat.Shot sh = shot(p, s, c, w, w.modes.get(0), new Aim(le, part, d), movePenalty(s, c, w, p.getLocation().toBlockLocation()));
        sh.aimed = true;
        Combat.ToHit th = Combat.toHit(sh);
        return th.outOfRange() ? -1 : Math.max(0, th.chance());
    }

    static int dtOn(Patient o, Rules.Part part) { return o.enemy() ? o.t().dt : o.c().dtAt(part, "Normal"); }

    /** TODO 59, *Medic!*: helping another takes half the AP. */
    static int handAp(Character c) { return Feats.is(c, "Medic!") ? Math.max(1, (MedDarts.HAND_AP + 1) / 2) : MedDarts.HAND_AP; }

    static final int SURGEON_AP = 4;

    /** TODO 59, *Field Surgeon*: a dying one (not dead) back to 1 HP, {@value #SURGEON_AP} AP, once each a battle. */
    String surgeon(Player p, State s, Character c, Patient o) {
        if (s == null || s.fight == null || o == null || o.c() == null) return "! not here";
        if (s.enemyTurn) return "! the raiders' turn: wait";
        Character t = o.c();
        if (!Feats.is(c, "Field Surgeon")) return "! you are no field surgeon";
        if (t.dead || t.inArrest() || t.hp > 0) return "! only one who lies dying";
        if (!Meds.holds(p, t)) return "! golden blood: nobody can stabilise " + o.name() + " without an Rh-null blood bag";
        if (p.getLocation().distance(o.e().getLocation()) > MedDarts.HAND_REACH + 1e-9) return "! step next to " + o.name();
        if (s.fight.operated.contains(o.e().getUniqueId())) return "! you have done all you could for " + o.name() + " in this fight";
        if (!pay(p, s, c, SURGEON_AP, "the knife and the clamps")) return "! not enough AP (" + SURGEON_AP + ")";
        s.fight.operated.add(o.e().getUniqueId());
        String bag = Meds.spend(p, t);
        t.healReal(1 - t.hp);
        t.bleeding = 0;
        if (o.e() instanceof Player q) Log.send(q, Component.text(p.getName() + " has you back: 1 HP, the bleeding stopped.", NamedTextColor.GREEN));
        show(p, s, c, o.name() + " is back at 1 HP");
        return o.name() + " is back at 1 HP, the bleeding stopped (Field Surgeon, once a fight)" + bag + ".";
    }

    /** A dose by hand (TODO 15): within {@link MedDarts#HAND_REACH} blocks, {@link MedDarts#HAND_AP} AP, no roll. */
    String helpHand(Player p, State s, Character c, Patient o, String drug) {
        if (s.enemyTurn) return "! the raiders' turn: wait";
        double d = p.getLocation().distance(o.e().getLocation());
        if (d > MedDarts.HAND_REACH + 1e-9)
            return "! " + o.name() + " is " + Txt.f(Math.round(d * 10) / 10.0) + " blocks away: by hand within " + Txt.f(MedDarts.HAND_REACH) + " (step next to him), or by dart";
        String no = refuse(o, drug, c);
        if (no != null) return "! " + no;
        if (doses(p, s, drug) <= 0) return "! no " + drug + " on you";
        int handAp = handAp(c);
        if (!pay(p, s, c, handAp, drug + " by hand")) return "! not enough AP for " + drug + " by hand (" + handAp + ")";
        takeDose(p, s, drug);
        String r = dose(o, drug, c);
        Sfx.at(o.e().getLocation(), "stimpak");
        show(p, s, c, drug + " into " + o.name() + " by hand (" + handAp + " AP)");
        if (o.e() instanceof Player q) Log.send(q, Component.text(p.getName() + " gives you " + drug + " by hand: " + r, NamedTextColor.GREEN));
        return drug + " into " + o.name() + " by hand (" + handAp + " AP): " + r;
    }

    /**
     * A dose by dart (TODO 15): a Plain dart filled on the spot and loaded (the gun's reload; a dart in the gun goes back to what he
     * carries), then a shot AIMED at his least armoured site (RULED 11-28: *"you can only aim at body part without armor/with low armor"*),
     * a miss loses the dose; the dose gets in only when the gun's blow beats the DT there (*"if it penetrates through armor, it gets the
     * dose in"*: a dart's 1-3 beats DT 1 at most); the dart does him no harm [mine, EXAMPLE]. The gun is empty after it.
     */
    String helpDart(Player p, State s, Character c, Patient o, String drug) {
        if (s.enemyTurn) return "! the raiders' turn: wait";
        Weapon w = dartWeapon(p);
        if (w == null) return "! a Dart gun or a Blowgun in hand";
        if (s.broken.contains(w.kept) || s.dropped.contains(w.kept) || Combat.broken(health(s, w))) return "! the " + w.name + " cannot fire";
        String no = refuse(o, drug, c);
        if (no != null) return "! " + no;
        if (doses(p, s, drug) <= 0) return "! no " + drug + " on you";
        if (plainDarts(s, w) <= 0) return "! no Plain darts to fill (a dart with a dose of its own takes no other)";
        Rules.Part part = dartPart(o);
        int chance = dartChance(p, s, c, w, o.e(), part);
        if (chance < 0) return "! " + o.name() + " is out of the " + w.name + "'s range (" + w.range + ") or out of sight";
        int ap = dartAp(c, w);
        if (!pay(p, s, c, ap, "a " + drug + " dart")) return "! not enough AP for a " + drug + " dart (" + ap + ")";
        String in = s.load.get(w.tag);
        int loaded = ammoOf(s, w);
        if (loaded > 0 && in != null) { s.reserve.merge(in, loaded, Integer::sum); s.ammo.put(w.tag, 0); }
        s.reserve.merge(MedDarts.PLAIN, -1, Integer::sum);
        if (s.own) s.used.merge(MedDarts.PLAIN, 1, Integer::sum);
        takeDose(p, s, drug);
        Sfx.at(p.getLocation(), w.skill.equals("Bows") ? "bow.shot" : "pistol.single");
        Combat.Roll r = Feats.lucky(c, Combat.roll(chance, 0, 0, c.attrs(false)[Rules.L], 0, jinxed(c), d100), false, d100, new StringBuilder());
        String head = "a " + drug + " dart at " + o.name() + "'s " + part.label + " (" + ap + " AP): to hit " + chance + " %, d100 " + r.d100();
        if (!r.hit()) { show(p, s, c, "the " + drug + " dart missed"); return "! " + head + ": MISSED, the dose lost"; }
        int raw = w.minDmg + rnd.nextInt(Math.max(1, w.maxDmg - w.minDmg + 1)), dt = dtOn(o, part);
        if (!MedDarts.through(raw, w.dartPen, dt)) {
            show(p, s, c, "the " + drug + " dart did not get through");
            return "! " + head + ": hit the " + part.label + ", but the dart (" + raw + (w.dartPen > 0 ? " + " + w.dartPen + " penetration" : "") + ") does not get through what is worn there (DT "
                    + dt + (dt >= MedDarts.PLATE ? ", a plate" : "") + "): the dose lost";
        }
        String news = dose(o, drug, c);
        Sfx.at(o.e().getLocation(), "stimpak");
        show(p, s, c, "the " + drug + " dart is in " + o.name());
        if (o.e() instanceof Player q) Log.send(q, Component.text(p.getName() + "'s " + drug + " dart in your " + part.label + ": " + news, NamedTextColor.GREEN));
        return head + ": in the " + part.label + ": " + news;
    }

    // ------------------------------------------------------------------ seeing and hearing (TODO 26, `Senses`)
    /**
     * Does a figure perceive another entity (F2's {@code isWithinPerception}, {@link Senses})? A player of a fight counts his sneaking
     * (his Sneak, how visible he is at his spot and from that side, and whether he made a sound since his turn began).
     */
    /** A figure of any fight in play by its body, or null (a player, a stranger). */
    Target figure(Entity e) {
        if (e == null || e instanceof Player) return null;
        for (State st : states.values()) { Target x = st.targets.get(e.getUniqueId()); if (x != null) return x; }
        return null;
    }

    boolean perceives(Target t, LivingEntity watcher, LivingEntity other) {
        if (t == null || watcher == null || other == null || !watcher.getWorld().equals(other.getWorld())) return false;
        Location a = watcher.getLocation(), o = other.getLocation();
        double d = a.distance(o);
        float yaw = orElse(watcher::getBodyYaw, a::getYaw);
        double phiW = Rules.bearing(yaw, a.getX(), a.getZ(), o.getX(), o.getZ());
        boolean clear = Senses.facing(phiW) > 0 && clearLine(watcher.getEyeLocation(), other.getEyeLocation());
        int stance = 0, sound = Senses.MOVED;   // another figure: standing, moving [mine]
        Double sneak = null;
        float hisYaw = o.getYaw();
        if (other instanceof Player q) {
            hisYaw = orElse(q::getBodyYaw, o::getYaw);
            State qs = states.get(q.getUniqueId());
            if (qs != null) {
                stance = qs.stance();
                sound = qs.loud ? Senses.LOUD : qs.muffled ? Senses.MUFFLED
                        : qs.attacked || qs.turnFrom != null && blocks(qs.turnFrom, o) > 0 ? Senses.MOVED : Senses.SILENT;
                if (qs.sneaking && sound == Senses.MOVED && !qs.attacked && Feats.is(pl.character(q), "Silent Running")) sound = Senses.SILENT;   // TODO 59: at full speed
                if (qs.sneaking) sneak = pl.character(q).skill("Sneak") + Cos.sneak(pl.character(q), o);
            }
        }
        double phiH = Rules.bearing(hisYaw, o.getX(), o.getZ(), a.getX(), a.getZ());
        int light = lit(other.getEyeLocation().getBlock().getLightLevel(), t.beam, d,
                other instanceof Player q2 ? lamp(q2) > 0 : figure(other) != null && figure(other).beam > 0);   // the 114th: lamps
        if (other instanceof Player q3) {   // TODO 59
            Character c3 = pl.character(q3);
            if (Feats.ghost(c3, d, light, sound == Senses.LOUD || sound == Senses.MUFFLED) && !t.tremor) return false;
            if (c3.has("Mime")) d += 2;
        }
        double reach = Senses.GUNSHOT;   // the 114th: his shot's own reach
        if (other instanceof Player q && states.get(q.getUniqueId()) != null && states.get(q.getUniqueId()).reach > 0) {
            reach = states.get(q.getUniqueId()).reach;
            if (sound == Senses.MUFFLED) sound = Senses.LOUD;   // its third already in the reach
        }
        if (watcher instanceof Player wp) {   // TODO 269: senses that hear a heartbeat, a wall between them or not
            Target ot = figure(other);
            Character wc = pl.character(wp);
            double hb = Genes.heartbeat(wc);
            if (hb > 0 && d <= hb + 1e-9 && (ot == null || !ot.machine)) return true;
            if (BeastGifts.senses(wc, d, sound != Senses.SILENT, ot != null && ot.flying(), ot != null && ot.machine, clear)) return true;   // TODO 272
            if (sneak != null) sneak = Math.max(0, sneak - BeastGifts.against(hb, wc.other("danger_sense"), d));
        } else {   // ... and the beasts' own ears (the 249th: a hard counter to whoever sneaks)
            if (t.heartbeat > 0 && d <= t.heartbeat + 1e-9) return true;
            if (sneak != null) sneak = Math.max(0, sneak - BeastGifts.against(t.heartbeat, t.hunch, d));
        }
        Senses.Seen seen = Senses.Seen.of(t.a[Rules.P], phiW, light, stance, phiH, sound, sneak, reach);
        if (watcher instanceof Player wp && Strange.has(pl.character(wp), "Shell")) seen = new Senses.Seen(seen.sight(), seen.hear() * (t.a[Rules.P] + 2) / Math.max(1, t.a[Rules.P]), seen.loud(), seen.sneak());   // TODO 84: the shell hears
        if (sound != Senses.LOUD && Overgrowth.hides(o.getBlock())) seen = new Senses.Seen(seen.sight() * Overgrowth.HIDDEN, seen.hear(), seen.loud(), seen.sneak());   // TODO 77: in a bush
        if (t.tremor) {   // TODO 77: the Krtek feels the ground, it sees nothing
            Target ot = figure(other);
            int tread = other instanceof Player q ? pl.character(q).armourClass() : Senses.treadOf(ot != null ? ot.massKg : Rules.BODY_KG);
            boolean flying = ot != null && ot.flying();
            State rides = other instanceof Player rq ? states.get(rq.getUniqueId()) : null;   // TODO 77: what carries him
            Target on = rides != null && rides.seat != null && rides.fight != null ? rides.fight.targets.get(rides.seat.on) : null;
            if (on != null && on.wheels != null) return Senses.feels(t.a[Rules.P], d, seen, Senses.vehicle(t.a[Rules.P], Wheels.drive(on).motor, sound != Senses.SILENT));
            return Senses.feels(t.a[Rules.P], d, seen, Senses.tremor(t.a[Rules.P], sound, stance, tread, flying));
        }
        return Senses.perceives(t.a[Rules.P], t.blind, d, clear, seen);
    }

    /** The 114th (Marek 12-18: *"give enemies flashlights - that should be standard accessory"*): a lamp lights to {@value #BEAM_LIGHT}
     *  (no darkness penalty) what its beam reaches, and its holder is seen by it at any distance; a person carries a T II torch of
     *  {@value #FOE_BEAM} blocks [mine, EXAMPLE]. */
    static final int BEAM_LIGHT = 13, FOE_BEAM = 15;

    /** The light at a target: lit by the shooter's beam within its reach, or by the target's own lamp. */
    static int lit(int level, int beam, double d, boolean targetShowsLamp) {
        if (level >= BEAM_LIGHT) return level;
        return targetShowsLamp || beam > 0 && d <= beam + 1e-9 ? BEAM_LIGHT : level;
    }

    /** The beam of the lamp on the weapon in his hand (0 none). */
    static int lamp(Player p) { return Accessories.beam(Accessories.fitted(p.getInventory().getItemInMainHand())); }

    /** The weapons a shot of which is heard within hearing whatever the shooter's Sneak (TODO 26) [mine]: the firearms, not a dart. */
    static final Set<String> LOUD = Set.of("Guns", "Energy Weapons", "Rockets");

    /** TODO 26: how far a shot is heard whatever his Sneak, x his hearers' Perception x {@code Senses.HEAR}: a firearm's 1, through a
     *  suppressor a third (`05c` §5: *"the shots heard at a third of the range"*; the 111th, Marek 12-18: *"the plain suppressors and
     *  the flow-through one - add stealth assasination scenerio"*), a dart's, a bow's or a blade's 0 (heard as any attack, by his Sneak). */
    static double shotCarries(Weapon w, Map<String, String> acc) {
        if (w.melee() || w.thrown || !LOUD.contains(w.skill) || "Darts".equals(w.ammoKind)) return 0;
        return Accessories.quiet(acc) ? Senses.MUFFLED_REACH : 1;
    }

    /** The 114th (Marek 12-18: *"They should be far from the gun"*): how far the shot is heard, blocks: its gun's {@code heard} (JA2's
     *  attack volume; {@link Senses#GUNSHOT} if the data has none) x {@link #shotCarries} (a third through a suppressor). */
    static double shotReach(Weapon w, Map<String, String> acc) {
        double c = shotCarries(w, acc);
        return c <= 0 ? 0 : c * (w.heard > 0 ? w.heard : Senses.GUNSHOT);
    }

    /** No block on the line between two points (the sight's line, as a shot's). */
    static boolean clearLine(Location from, Location to) {
        Vector v = to.toVector().subtract(from.toVector());
        double d = v.length();
        return d < 1e-6 || from.getWorld().rayTraceBlocks(from, v.normalize(), d, FluidCollisionMode.NEVER, true) == null;
    }

    /** The figure neither sees nor hears him: unaware of him (05d round 5's crit ×2) [mine, TODO 26]. */
    boolean unseen(State s, Entity e, Player p) {
        Target t = e == null ? null : s.targets.get(e.getUniqueId());
        return t != null && e instanceof LivingEntity le && !perceives(t, le, p);
    }

    /** Sneak on or off (free, F2's): the line for him. */
    String sneak(Player p, State s, Character c) {
        s.sneaking = !s.sneaking;
        show(p, s, c, s.sneaking ? "sneaking" : "no longer sneaking");
        return s.sneaking ? "You sneak (Sneak " + Math.round(c.skill("Sneak")) + "): each enemy sees or hears you only when your Sneak falls short of how deep "
                + "inside his range you are and how visible (the dark, a low stance and his side or back help; standing still and not attacking you "
                + "make no sound, a gunshot is heard)."
                : "You no longer sneak: seen within Perception × " + Senses.SEE + " blocks in front of them, heard within × " + Senses.HEAR + ".";
    }

    /** Cateye's flash (04i §6a): every player with Cateye in his eyes who sees a blast within this many blocks [mine]. */
    static final double FLASH_RANGE = 32;

    void flash(Location at) {
        if (at.getWorld() == null) return;
        for (Player pp : at.getWorld().getPlayers()) {
            if (pp.getLocation().distanceSquared(at) > FLASH_RANGE * FLASH_RANGE) continue;
            Character ch = pl.character(pp);
            if (ch.other("light_sensitive") <= 0) continue;
            Location eye = pp.getEyeLocation();
            Vector to = at.clone().add(0, 0.5, 0).toVector().subtract(eye.toVector());
            if (to.lengthSquared() > 1e-6 && at.getWorld().rayTraceBlocks(eye, to.clone().normalize(), to.length(), FluidCollisionMode.NEVER, true) != null) continue;
            ch.hold("the flash", 1);
            Log.send(pp, Component.text("The blast's flash in your Cateye eyes: Perception −2 for an hour.", NamedTextColor.GOLD));
        }
    }

    // ------------------------------------------------------------------ movement: legs since the last action
    private double stepCost(int stance, Character c) { return Bodies.rooted(c) ? 1000 : Rules.stepAp(Feats.gait(c, stance), Math.max(c.brokenLegs, c.missingLegs()), c.has("Brittle Bones")) * c.legFactor() * c.loadMoveFactor() * Strange.mire(c); }   // round 11: overloaded, half speed; TODO 84: held by the growth, by the magnet

    private static int blocks(Location a, Location b) { return Math.abs(a.getBlockX() - b.getBlockX()) + Math.abs(a.getBlockZ() - b.getBlockZ()); }

    /** The AP the movement since the last action costs, if the player stood at {@code at}: each leg's walk + its stance change. */
    private double spent(State s, Character c, Location at) {
        double sum = 0;
        for (int k = 0; k < s.legs.size(); k++) {
            Leg l = s.legs.get(k);
            Location end = k + 1 < s.legs.size() ? s.legs.get(k + 1).from() : at;
            sum += s.seat != null && s.seat.drives ? blocks(l.from(), end) * wheels.perBlock(s) : s.flight != null ? s.flight.cost(l.from(), end) : blocks(l.from(), end) * stepCost(l.stance(), c) * Cos.darkStep(c, l.from(), end);   // TODO 28: the drone's
            if (k > 0) sum += Feats.stanceAp(c, s.legs.get(k - 1).stance(), l.stance());
        }
        return sum;
    }

    /** The AP only movement can use (Bonus Move, TODO 59): on his own feet. */
    private static double free(State s) { return s.seat == null && s.flight == null ? s.free : 0; }

    /** Moved since the last action (for the shooting-after-moving penalty): any leg walked at least a block. */
    private boolean moved(State s, Location at) {
        if (s.seat != null && s.seat.jolted) return true;   // the ride moved under him
        for (int k = 0; k < s.legs.size(); k++) {
            Location end = k + 1 < s.legs.size() ? s.legs.get(k + 1).from() : at;
            if (blocks(s.legs.get(k).from(), end) > 0) return true;
        }
        return false;
    }

    /** AP now = AP at the anchor − the movement's cost rounded up (half an AP a block standing: two blocks for one AP). */
    private void setAp(State s, Character c, Location at) {
        s.ap = (int) Math.floor(s.apAtAnchor - Math.max(0, spent(s, c, at) - free(s)) + 1e-9);
        if (!moved(s, at)) s.steadied = false;
    }

    /** TODO 122 (the 49th, Marek 12-15: *"someone fast-triggering while ignoring any aiming and recoil ... only with Guns skill above 50"*;
     *  12-25: *"should come from the skill Gun at 50"*, so 50 is enough, the raiders' own): a burst of a gun that has none, by the burst's own
     *  rules (`Combat.spray`), 1 AP more than the single shot; anybody's, a player's or a foe's ({@link #fastFire}). */
    static final String FAST = "Fast fire";
    static final int FAST_SKILL = 50;

    /** His fast fire with this gun at these Guns, or null (no such gun, too little skill, or the gun has a burst of its own). */
    static Mode fastFire(Weapon w, double guns) {
        if (w == null || w.fast < 2 || guns < FAST_SKILL || w.modes.stream().anyMatch(x -> x.ammo() > 1)) return null;
        return new Mode(FAST + " (" + w.fast + ")", w.modes.get(0).ap() + 1, 0, w.fast, false);
    }

    /** The modes in order; after a move, "Steady (1 AP)" comes first (Marek 11-14: the optional 1 AP to steady after moving). */
    List<Mode> modes(State s, Weapon w, Location at) {
        List<Mode> l = new ArrayList<>();
        if (moved(s, at) && !s.steadied && !w.melee() && !s.runs) l.add(new Mode("Steady yourself", 1, 0, 0, false));
        for (Mode x : w.modes)   // 05d round 6: the Chi Master's punches by their names
            if (x.aimed() && s.noAim) continue;   // a rage cannot aim (the CoS shop's 12-12)
            else l.add(s.chi >= 0 && w.skill.equals("Unarmed") && !x.aimed()
                    ? new Mode(x.name().equals("Thrust") ? chiName(s.chi) + ", focused" : chiName(s.chi), x.ap(), x.toHit(), x.ammo(), x.aimed()) : x);
        Mode quick = fastFire(w, s.guns);   // TODO 122
        if (quick != null) l.add(quick);
        if (w.blunt && !w.modes.isEmpty()) l.add(new Mode(Subdue.MODE, s.gentle ? Math.max(1, (w.modes.get(0).ap() + 1) / 2) : w.modes.get(0).ap(), 0, 0, false));   // TODO 124; the 214th: a Snatcher's half
        if (w.skill.equals("Unarmed") && kamehameha(s.chi)) l.add(new Mode(KAME, KAME_AP, 0, 0, false));   // 05d round 7
        if (w.skill.equals("Unarmed") && s.sting > 0)   // GMd-BODIES §8: the wrist sting, an unarmed blow with its poison
            l.add(new Mode(Evolution.STING, w.modes.isEmpty() ? 3 : w.modes.get(0).ap(), 0, 0, false));
        if (w.skill.equals("Unarmed") && s.zaps > 0)   // TODO 51: the electric organ
            l.add(new Mode(Bodies.DISCHARGE, w.modes.isEmpty() ? 3 : w.modes.get(0).ap(), 0, 0, false));
        if (fouled(s, w)) l.add(new Mode(CLEAN + " (" + CLEAN_AP + " AP)", CLEAN_AP, 0, 0, false));   // 05d round 7: black powder
        if (w.swing != null) for (Mode x : w.swing.modes)   // 97th: the throwing blade swung in hand, never spent
            l.add(new Mode(x.name() + IN_HAND_MARK, x.ap(), x.toHit(), 0, x.aimed()));
        for (String x : Accessories.attacks(s.acc.get(w.tag)))   // 05d §5: the bayonet, the launcher as modes of the gun
            l.add(x.equals("Under-barrel launcher") ? new Mode("Launcher (40 mm)", 6, 0, 1, false) : new Mode(x, 4, 0, 0, false));
        Weapon o = other(s, w);   // the 286th: the weapon in the other hand strikes too
        if (o != null) {
            l.add(new Mode(BOTH, Math.max(plain(w, false).ap(), plain(o, false).ap()), 0, 0, false));
            if (!s.noAim && (plain(w, true).aimed() || plain(o, true).aimed())) l.add(new Mode(BOTH + ", aimed", Math.max(plain(w, true).ap(), plain(o, true).ap()), 0, 0, true));
        }
        if (w.twoHanded && !w.needsBoth && shieldUp(s)) l.add(new Mode(s.oneHand ? TWO : ONE, 0, 0, 0, false));
        return l;
    }

    // ------------------------------------------------------------------ two weapons at once, a long one in one hand (the 286th)
    /**
     * BOTH HANDS (the 286th, Marek: <i>"should be possible to dualwield any weapons you are able to use one handed, but when one has shorter range, that one is only used when attacking target in range"</i>;
     * Jagged Alliance 2's {@code IsValidSecondHandShot}, {@code AIM_PENALTY_DUAL_PISTOLS}): the weapons of his two hands at one target for the AP of the slower, each by its own roll at {@value #DUAL_HIT}, never
     * in bursts; whichever does not reach him stays still, and the other strikes as if it were alone. A TWO-HANDED WEAPON IN ONE HAND (<i>"with double the strength requirement (except weapons like bow, which need
     * both hands to function) with standard penality for not enough strength"</i>): at once with another weapon, behind a held shield (his choice, a mode), or when his other arm is so poor that one hand does better.
     */
    static final String BOTH = "Both hands", ONE = "Hold it in one hand, the shield up", TWO = "Hold it in both hands, the shield down";
    static final int DUAL_HIT = -20;

    /** Is his shield in his left hand (not set down, not on his back)? */
    static boolean shieldUp(State s) { return s.shield != null && s.wall == null && !s.slung; }

    /** Can it be used in one hand at all? */
    static boolean oneHanded(Weapon w) { return w != null && !(w.twoHanded && w.needsBoth) && !w.name.equals("Fists"); }

    /** What his left hand can strike with at the same time as {@code w} in the right one, or null. */
    static Weapon other(State s, Weapon w) { return s.left != null && w != s.left && oneHanded(w) && oneHanded(s.left) ? s.left : null; }

    /** Its plain shot or blow (its first mode), or the aimed one if it has any. */
    private static Mode plain(Weapon w, boolean aimed) { if (aimed) for (Mode m : w.modes) if (m.aimed()) return m; return w.modes.get(0); }

    /** Is it in one hand now? */
    static boolean single(State s, Character c, Weapon w) {
        if (!w.twoHanded) return true;
        if (w.needsBoth) return false;
        if (s.dual || s.oneHand && shieldUp(s)) return true;
        int str = c.attrs(false)[Rules.S];
        return c.armToHit(false) + Combat.STRENGTH_SHORT * Math.max(0, strengthFor(c, w, true) - str) > c.armToHit(true) + Combat.STRENGTH_SHORT * Math.max(0, strengthFor(c, w, false) - str);
    }

    /** The Strength it asks for: twice as much for a two-handed one in one hand. */
    static int strengthFor(Character c, Weapon w, boolean single) { return Feats.minStrength(c, w.twoHanded && single ? 2 * w.minStrength : w.minStrength); }

    /** No hand left for a shield: a two-handed weapon in both. */
    private static boolean handsFull(State s, Weapon held) { return held != null && held.twoHanded && !(s.oneHand && !held.needsBoth); }

    /** Why this one of the two stays still whatever is done now (destroyed, jammed fast, empty with no rounds left, too hot), or "". */
    private String useless(Player p, State s, Character c, Weapon w) {
        if (s.broken.contains(w.kept)) return "destroyed";
        if (Combat.broken(health(s, w))) return "broken";
        if (s.stuck.contains(w.kept)) return "jammed fast";
        if (w.melee() && s.stance() == 2) return "no melee lying down";
        if (w.thrown ? ammoOf(s, w) <= 0 : (!w.melee() || w.cell > 0) && ammoOf(s, w) <= 0 && s.own && spareOf(s, w) <= 0) return w.thrown ? "none left" : "empty";
        if (fusion(w) && (c.electronicsOff || s.heat.containsKey(w.tag) && s.heat.get(w.tag).mustCool(roundNow(s), heatCap(w)))) return c.electronicsOff ? "its cell is out" : "too hot";
        return w.lock.equals("match") && p.isInWaterOrRain() && !Genes.spark(c) ? "its match is out" : "";
    }

    /** Must this one be seen to first (picked up, its jam cleared, loaded)? A click does it, as with one weapon. */
    private static boolean waits(State s, Weapon w) { return s.dropped.contains(w.kept) || s.jammed.contains(w.kept) || (!w.melee() && !w.thrown || w.cell > 0) && ammoOf(s, w) <= 0; }

    /** Both hands at whoever is under the crosshair: those of the two that reach him. */
    private void pair(Player p, State s, Character c, Weapon held, boolean aimed) {
        final Aim set = s.held;
        s.held = null;
        Aim a = set;
        List<Weapon> can = new ArrayList<>();
        for (Weapon w : List.of(held, s.left)) {
            Aim x = set != null ? (Math.round(set.dist()) <= reach(s, c, w) ? set : null) : aim(p, reach(s, c, w));
            if (x == null || !useless(p, s, c, w).isEmpty()) continue;
            a = x;
            can.add(w);
        }
        for (Weapon w : can) if (waits(s, w)) { s.held = a; act(p, s, c, w, plain(w, aimed), -1); s.held = null; return; }
        if (can.size() < 2) { Weapon w = can.isEmpty() ? held : can.get(0); s.held = can.isEmpty() ? null : a; act(p, s, c, w, plain(w, aimed), -1); s.held = null; return; }
        final Weapon r = can.get(0), l = can.get(1);
        final Mode mr = plain(r, aimed), ml = plain(l, aimed);
        final int ap = Math.max(apOf(c, r, mr), apOf(c, l, ml));
        final Aim at = a;
        if (s.ap < ap && !s.film) { Sfx.to(p, "ap.lacking"); show(p, s, c, "not enough AP for both hands (" + ap + ")"); return; }
        Target t = s.targets.get(at.target().getUniqueId());
        Runnable second = () -> {
            if (!inBattle(p) || s.enemyTurn || s.dropped.contains(l.kept) || at.target().isDead() || t != null && (t.dead || t.dying())) return;   // he is down already: the other hand holds
            both(s, () -> { s.held = at; act(p, s, c, l, ml, 0); s.held = null; });
        };
        s.then = second;
        s.struck = false;
        both(s, () -> { s.held = at; act(p, s, c, r, mr, ap); s.held = null; });
        boolean later = s.then == null;   // the GM sets the first roll (Loaded Dice): the second comes after it
        s.then = null;
        if (!later && s.struck) second.run();
    }

    private static void both(State s, Runnable r) {
        boolean was = s.dual;
        s.dual = true;
        try { r.run(); } finally { s.dual = was; }
    }

    /** What a click with it would do now. */
    Mode modeNow(State s, Weapon w, Player p) { return mode(s, w, p.getLocation().toBlockLocation()); }

    private Mode mode(State s, Weapon w, Location at) {
        List<Mode> ms = modes(s, w, at);
        // "Steady" comes before the first mode after a step; whoever had chosen another keeps it (until 0.394.0 an aimed shot became a plain one by a step)
        boolean steady = ms.get(0).name().startsWith("Steady");
        if (steady ? s.steadyFirst.add(w.kept) : s.steadyFirst.remove(w.kept)) s.mode.computeIfPresent(w.kept, (k, i) -> i == 0 ? 0 : steady ? i + 1 : i - 1);
        return ms.get(Math.min(s.mode.getOrDefault(w.kept, 0), ms.size() - 1));
    }

    private String stanceLine(State s, Character c) {
        int st = s.stance();
        StringBuilder b = new StringBuilder(Rules.STANCES[st] + ": " + Txt.f(stepCost(st, c)) + " AP a block");
        if (st == 1) b.append(" · AC +2 · ranged +5 · melee −20");
        if (st == 2) b.append(" · AC +4 · ranged +15 · no melee · +20 to be hit at short range");
        if (c.brokenLegs > 0) b.append(" · ").append(c.brokenLegs).append(c.brokenLegs == 1 ? " leg" : " legs").append(" broken");
        if (s.sneaking) b.append(" · SNEAKING");   // TODO 26
        return b.toString();
    }

    /** Shows the boss bar and the action bar now; an event's message stays in the action bar for 2.5 s. */
    void show(Player p, State s, Character c, String event) {
        long now = System.currentTimeMillis();
        if (event != null) { s.lastEvent = event; s.lastEventAt = now; Log.bar(p, event); }
        s.guns = c.skill("Guns");   // TODO 122
        s.gentle = Feats.is(c, "Snatcher");   // the 214th
        s.runs = Feats.is(c, "Run 'n Gun");
        if (c.has("Fast Shot")) s.noAim = true;   // TODO 59
        Component bar = bar(p, s, c);
        p.sendActionBar(bar);
        s.lastBarText = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(bar);
        s.lastShown = now;
    }

    private Component bar(Player p, State s, Character c) {
        Location at = p.getLocation().toBlockLocation();
        String event = System.currentTimeMillis() - s.lastEventAt < 2500 ? s.lastEvent : null;
        s.bar.name(Component.text("Round " + s.round + (s.env ? " · " + (s.hold && !c.envHarm() ? s.holdWhy : envWhat(c)).toUpperCase(java.util.Locale.ROOT) : "") + (s.fight == null || s.fight.over ? "" : s.fight.enemyPhase ? " · " + s.fight.them.toUpperCase(java.util.Locale.ROOT) + "' TURN" : s.enemyTurn ? " · WAITING FOR THE OTHERS" : "") + " · HP " + c.hp + " / " + c.hpMax()
                + " · AP " + s.ap + " / " + c.apMax() + (free(s) > 0 ? " (+" + Txt.f(free(s)) + " to move)" : "") + " · " + stanceLine(s, c) + (s.blind ? " · blind" : "")));
        s.bar.progress(Math.max(0f, Math.min(1f, s.ap / (float) Math.max(1, c.apMax()))));
        String id = id(p.getInventory().getItemInMainHand());
        Weapon w = weapon(id);
        Component bar;
        if (w != null) {
            s.chi = chiLevel(c, w); s.sting = Evolution.stingReady(c); s.zaps = Bodies.zapsLeft(c);
            Mode m = mode(s, w, at);
            int pen = movePenalty(s, c, w, at);
            if (m.name().startsWith(BOTH)) { Component two = pairBar(p, s, c, w, m, pen); return event != null ? Component.text(event + "  ", NamedTextColor.GREEN).append(two) : two; }
            Aim a = aim(p, reach(s, c, w));
            String look = a == null ? (w.melee() ? "no enemy within reach" : "no enemy in your sights")
                    : a.part() == null ? who(a.target()) + ": aim at the body"
                    : who(a.target()) + " · " + a.part().label + (m.aimed() ? " (" + sign(a.part().toHit) + ")" : "") + " · " + Txt.f(Math.round(a.dist() * 10) / 10.0) + " bl."
                    + " · " + Combat.toHit(shot(p, s, c, w, m, a, pen)).chance() + " %" + Feats.aware(c, s.targets.get(a.target().getUniqueId()));
            bar = Component.text(w.name + ": " + m.name() + " · " + apOf(c, w, m) + " AP", NamedTextColor.WHITE)
                    .append(Component.text(m.toHit() != 0 ? " · to hit " + sign(m.toHit()) : "", NamedTextColor.YELLOW))
                    .append(Component.text(pen != 0 ? " · moved " + pen + " (steady: 1 AP)" : "", NamedTextColor.RED))
                    .append(Component.text(!w.melee() ? (w.thrown ? " · " + ammoOf(s, w) + " to throw" : " · ammo " + ammoOf(s, w) + "/" + cap(s, w) + (s.own ? loadName(s, w) + " (+" + spareOf(s, w) + ")" : "")) : "", NamedTextColor.GRAY))
                    .append(Component.text(fusion(w) && s.heat.containsKey(w.tag) ? " · heat " + s.heat.get(w.tag).percent(roundNow(s), heatCap(w)) + " %"
                            + (s.heat.get(w.tag).mustCool(roundNow(s), heatCap(w)) ? " COOLING" : "") : "", NamedTextColor.GOLD))   // TODO 81
                    .append(Component.text(!s.jammed.contains(w.kept) ? "" : !s.stuck.contains(w.kept)
                            ? " · JAMMED (fire: clear it, " + apOf(c, w, m) + " AP, " + Try.odds(Combat.clearJam(c.skill("Crafting")), Combat.jamNeed(cond(s, w))) + ")" : " · JAMMED FAST (another weapon)", NamedTextColor.RED))
                    .append(Component.text(" · cond " + Math.round(cond(s, w) * 100) + " %" + (Combat.broken(health(s, w)) ? " BROKEN" : ""),
                            cond(s, w) >= 0.75 ? NamedTextColor.GRAY : NamedTextColor.GOLD))
                    .append(Component.text("  » " + look, a != null && a.part() != null ? NamedTextColor.GOLD : NamedTextColor.DARK_GRAY));
        } else if (id.equals("grenade") || id.equals("flare") || id.equals("firegren")) {
            int range = throwRange(c, id);
            Aim a = aim(p, range);
            bar = Component.text((id.equals("grenade") ? "Frag grenade · 4 AP" : id.equals("firegren") ? "Fire bottle · " + Combat.FIRE_BOTTLE_AP + " AP"
                    : "Flare · 2 AP") + " · range " + range, NamedTextColor.WHITE)
                    .append(Component.text("  » " + (a != null && a.part() != null ? who(a.target()) + " · " + Txt.f(Math.round(a.dist() * 10) / 10.0) + " bl."
                            : "at the ground you look at"), NamedTextColor.GOLD));
        } else if (s.env) bar = Component.text(Rules.STANCES[s.stance()] + " · AP " + s.ap + " · Oxygen " + Math.round(c.survival.getOrDefault(Rules.Stat.OXYGEN, 0.0))
                + "/" + Math.round(c.max(Rules.Stat.OXYGEN)) + " · " + envWhat(c) + " · the Pip-Boy: act, end the round", NamedTextColor.GOLD);
        else bar = Component.text(Rules.STANCES[s.stance()] + " · AP " + s.ap, NamedTextColor.AQUA);
        if (event != null) bar = Component.text(event + "  ", NamedTextColor.GREEN).append(bar);
        return bar;
    }

    /** The bar of both hands: the AP, each one's chance at whom it reaches, its rounds, what keeps it still. */
    private Component pairBar(Player p, State s, Character c, Weapon held, Mode m, int pen) {
        StringBuilder each = new StringBuilder();
        Aim seen = null;
        int ap = 0, n = 0;
        for (Weapon w : List.of(held, s.left)) if (aim(p, reach(s, c, w)) != null && useless(p, s, c, w).isEmpty()) n++;
        final boolean two = n > 1;
        for (Weapon w : List.of(held, s.left)) {
            Mode x = plain(w, m.aimed());
            String no = useless(p, s, c, w);
            Aim a = aim(p, reach(s, c, w));
            if (a != null && a.part() != null) seen = a;
            if (no.isEmpty() && (a != null || n == 0)) ap = Math.max(ap, apOf(c, w, x));
            int[] chance = {-1};
            if (no.isEmpty() && a != null && a.part() != null) { Runnable look = () -> chance[0] = Combat.toHit(shot(p, s, c, w, x, a, pen)).chance(); if (two) both(s, look); else look.run(); }
            each.append(each.isEmpty() ? "" : " + ").append(w.name).append(w.melee() ? "" : " " + ammoOf(s, w) + (w.thrown ? "" : "/" + cap(s, w)))
                    .append(!no.isEmpty() ? " (" + no + ")" : waits(s, w) ? " (" + (s.dropped.contains(w.kept) ? "dropped" : s.jammed.contains(w.kept) ? "JAMMED" : "empty") + ": a click sees to it)" : chance[0] >= 0 ? " " + chance[0] + " %" : a == null && n > 0 ? " (too far)" : "");
        }
        return Component.text(m.name() + " · " + ap + " AP · " + each, NamedTextColor.WHITE)
                .append(Component.text(pen != 0 ? " · moved " + pen + " (steady: 1 AP)" : "", NamedTextColor.RED))
                .append(Component.text("  » " + (seen == null ? "no enemy in your sights" : who(seen.target()) + " · " + seen.part().label + (m.aimed() ? " (" + sign(seen.part().toHit) + ")" : "") + " · " + Txt.f(Math.round(seen.dist() * 10) / 10.0) + " bl."), seen != null ? NamedTextColor.GOLD : NamedTextColor.DARK_GRAY));
    }

    static String sign(int v) { return (v > 0 ? "+" : v < 0 ? "−" : "±") + Math.abs(v); }

    private int movePenalty(State s, Character c, Weapon w, Location at) {
        return !Feats.is(c, "Run 'n Gun") && moved(s, at) && !s.steadied && !w.melee() ? riding(s, c, w.twoHanded ? -20 : -10) : 0;
    }

    /** The 201st: on a moving ride the penalty is as its driver holds it ({@link Driving#steady}). */
    private int riding(State s, Character c, int penalty) { return s.seat == null || s.fight == null ? penalty : Feats.is(c, "Road Warrior") ? 0 : (int) Math.round(penalty * Driving.steady(wheels.driver(s.fight, s.seat.on))); }

    /** The round of the fight this figure is in. */
    private int roundOf(Target t) { for (State x : states.values()) if (x.fight != null && x.fight.targets.containsValue(t)) return x.fight.round; return 0; }

    /** An action: pays its AP; the movement before it can no longer be refunded (Marek 11-13). */
    boolean pay(Player p, State s, Character c, int ap, String what) {
        if (s.film) { Capers.rolls(s); anchor(p, s); return true; }   // the 236th: Broken Cinematic
        if (s.moveOnly && ap > 0) { show(p, s, c, "only your legs still obey"); return false; }   // TODO 272
        if (s.ap < ap) { Sfx.to(p, "ap.lacking"); show(p, s, c, "not enough AP for " + what + " (" + ap + ")"); return false; }
        walked(p, s);
        Log.write(Log.who(p), "→ " + what + ": " + ap + " AP (" + s.ap + " → " + (s.ap - ap) + "), " + Rules.STANCES[s.stance()] + " at " + Log.spot(p.getLocation()) + (s.fight == null ? "" : ", round " + s.fight.round));
        Tape.begins(this, s.fight, p.getUniqueId(), null, p.getName(), what);   // the 237th: the GM may change it
        s.ap -= ap;
        anchor(p, s);
        if (s.seat != null) s.seat.jolted = false;
        if (ap > 0 && Feats.proc(c, Feats.ACTION)) {   // TODO 58: Lucky Action
            s.ap += ap;
            s.apAtAnchor += ap;
            Log.send(p, Component.text("LUCKY ACTION: the " + ap + " AP of " + what + " come back.", NamedTextColor.GOLD));
        }
        return true;
    }

    /** Into the log: where he went since he last did something. */
    private void walked(Player p, State s) {
        String from = s.legs.isEmpty() ? "" : Log.spot(s.legs.get(0).from()), to = Log.spot(p.getLocation());
        if (!from.isEmpty() && !from.equals(to)) Log.write(Log.who(p), "goes " + from + " → " + to + ", " + Math.max(0, s.apAtAnchor - s.ap) + " AP");
    }

    /** The 237th: back in his fight (the GM turned time back to when he was still in it). */
    void rejoin(Player p, State s) {
        if (states.get(p.getUniqueId()) == s) return;
        states.put(p.getUniqueId(), s);
        if (!s.fight.players.contains(p.getUniqueId())) s.fight.players.add(p.getUniqueId());
        p.showBossBar(s.bar);
        if (s.wall != null) s.wall.display = wallDisplay(new Location(p.getWorld(), s.wall.x, s.wall.y, s.wall.z), s.wall.yaw);
    }

    /** His movement counts from where he stands now, with the AP he has. */
    void anchor(Player p, State s) {
        int st = s.stance();
        if (s.free > 0) s.free = Math.max(0, s.free - spent(s, pl.character(p), p.getLocation().toBlockLocation()));
        s.legs.clear();
        s.legs.add(new Leg(st, p.getLocation().toBlockLocation()));
        s.apAtAnchor = s.ap;
    }

    /** TODO 82: a passenger carried along: no AP of his, but he shoots as after a move. */
    void carried(Player p, State s) {
        anchor(p, s);
        s.steadied = false;
        if (s.seat != null) s.seat.jolted = true;
    }

    /** On the ground, at no AP (thrown off a vehicle). */
    void prone(Player p, State s) {
        s.legs.clear();
        s.legs.add(new Leg(2, p.getLocation().toBlockLocation()));
        s.apAtAnchor = s.ap;
    }

    // ------------------------------------------------------------------ where a hit lands on a figure (TODO 34)
    /** An unaimed hit on a creature [mine, EXAMPLE]: its body 55 %, its head 15 %, each of its four legs 7.5 % (the forelegs read as the
     *  arms: the aim reads every body on a man's model, {@link Rules#part}). */
    static final EnumMap<Rules.Part, Double> CREATURE_SHARES = new EnumMap<>(Map.of(Rules.Part.TORSO, 0.55, Rules.Part.HEAD, 0.15,
            Rules.Part.LEFT_ARM, 0.075, Rules.Part.RIGHT_ARM, 0.075, Rules.Part.LEFT_LEG, 0.075, Rules.Part.RIGHT_LEG, 0.075));

    /**
     * TODO 34 (RULED 11-28 night): the part an UNAIMED hit lands on, for the figure's armour there: on a man's shape by the real
     * body's areas seen from the attacker's side (`04d` §1, {@link Rules#strikePart}, as on the players), on a creature by
     * {@link #CREATURE_SHARES}; and its crit is that part's (the 247th: *"the generic shot wthout aim should hit random body part"*;
     * Fallout 2 put every uncalled crit on the torso's table).
     */
    static Rules.Part lands(Target t, Entity body, Location from, Random r) {
        if (t == null) return Rules.Part.TORSO;
        if (!t.humanoid) {
            double u = r.nextDouble(), acc = 0;
            for (Map.Entry<Rules.Part, Double> e : CREATURE_SHARES.entrySet()) { acc += e.getValue(); if (u < acc) return e.getKey(); }
            return Rules.Part.TORSO;
        }
        if (body == null || from == null) return Rules.strikePart(0, false, false, r.nextDouble());
        Location at = body.getLocation();
        double phi = Rules.bearing(at.getYaw(), at.getX(), at.getZ(), from.getX(), from.getZ());
        return Rules.strikePart(phi, false, false, r.nextDouble());
    }

    /**
     * TODO 92 (`04d` §1, RULED 11-28 night: *"hit all parts with the direction-ration"*; Marek 11-30: *"I think we have ruled blasts
     * based on real profile from the side"*): a blast or a cone's spray on a figure with armour by part strikes every part at once,
     * as on a player ({@link Character#blastHit}): on a man's shape each part its share of the body seen from the burst
     * ({@link Rules#strikeShares}, the eight directions) × his presented area in his stance ({@link Rules#exposure}), through its own
     * armour, summed and rounded once; a creature by {@link #CREATURE_SHARES} [mine: no creature's profile by direction]. A figure of
     * one value everywhere takes the hit as before.
     */
    static int spread(Target t, Entity body, Location from, double raw, double mult, boolean bypass) {
        return spread(t, body, from, raw, mult, bypass, "Normal");
    }

    /** The same of a damage type (TODO 77: Fire through each part's Fire armour, {@link Target#dtAt(Rules.Part, String)}). */
    static int spread(Target t, Entity body, Location from, double raw, double mult, boolean bypass, String type) {
        boolean byType = "Fire".equals(type) && t.fireDt != null;
        if (t.partDt == null && !byType) return Combat.damage(raw, mult, 0, 0, t.dt + t.guard, t.dr, bypass);
        EnumMap<Rules.Part, Double> shares = new EnumMap<>(Rules.Part.class);
        if (!t.humanoid) shares.putAll(CREATURE_SHARES);
        else {
            double phi = 0;
            if (body != null && from != null) {
                Location at = body.getLocation();
                phi = Rules.bearing(at.getYaw(), at.getX(), at.getZ(), from.getX(), from.getZ());
            }
            double ex = Rules.exposure(t.stance, phi);
            for (Map.Entry<Rules.Part, Double> e : Rules.strikeShares(phi, false, false, 1, t.stance).entrySet()) shares.put(e.getKey(), e.getValue() * ex);
        }
        double sum = 0;
        for (Map.Entry<Rules.Part, Double> e : shares.entrySet())
            if (e.getValue() > 0) sum += e.getValue() * Combat.damageExact(raw, mult, 0, 0, t.dtAt(e.getKey(), type), t.drAt(e.getKey(), type), bypass);
        return (int) Math.round(sum);
    }

    /** The hit's armour in the log: "; DT 2, DR 20 %", or by part where his differs (TODO 34): "; his torso DT 2, DR 20 %, head DT 0, DR 0 %". */
    static String armourSaid(Target t, Map<Rules.Part, Integer> landed) {
        if (t == null) return "; DT 0, DR 0 %";
        if (t.partDt == null || landed.isEmpty()) return "; DT " + t.dt + ", DR " + Math.round(t.dr * 100) + " %";
        StringBuilder b = new StringBuilder("; his");
        String sep = " ";
        for (Rules.Part q : landed.keySet()) {
            b.append(sep).append(q.label).append(" DT ").append(t.dtAt(q)).append(", DR ").append(Math.round(t.drAt(q) * 100)).append(" %");
            sep = ", ";
        }
        return b.toString();
    }

    // ------------------------------------------------------------------ aiming
    /** The enemy under the crosshair, the body part the crosshair is on (null = beside the body) and the distance. */
    record Aim(LivingEntity target, Rules.Part part, double dist) {}

    /** 98th: a thrown blade where it lies: stuck in a body ({@code in}, that one's), or on the ground near whom it missed. The 288th: a weapon or the shield he let go ({@code tag}, {@link LeftHand#drop}), its look on the field. */
    record Landed(String name, Location at, UUID in, String tag, UUID mark) { Landed(String name, Location at, UUID in) { this(name, at, in, "", null); } }

    /** Picking a thrown blade up in a fight (as a dropped weapon, 2 AP) and the reach it lies within [mine]. */
    static final int PICKUP_AP = 2;
    static final double PICKUP_REACH = 2;

    /** Where a thrown blade lies: in the body it hit, else 1-2 blocks off him on the ground (a miss flies past) [the spot mine]. */
    Landed landedAt(String name, LivingEntity target, boolean hit) {
        if (hit) return new Landed(name, target.getLocation(), target.getUniqueId());
        double ang = rnd.nextDouble() * 2 * Math.PI, off = 1 + rnd.nextDouble();
        return new Landed(name, target.getLocation().clone().add(Math.cos(ang) * off, 0, Math.sin(ang) * off), null);
    }

    /** The blade's spot now: a body's where it lies (only once it is down: dead or out), the ground's as it fell; null = not yet. */
    Location spotOf(State s, Landed l) {
        if (l.in() == null) return l.at();
        Entity e = org.bukkit.Bukkit.getEntity(l.in());
        Target t = s.fight != null ? s.fight.targets.get(l.in()) : s.targets.get(l.in());
        boolean down = t == null || t.dead || t.out || e == null || e.isDead();
        return down ? (e != null ? e.getLocation() : l.at()) : null;
    }

    /** His thrown blades he can pick up now (within reach, a body's once it is down). */
    List<Landed> reachable(Player p, State s) {
        List<Landed> out = new ArrayList<>();
        for (Landed l : s.landed) {
            Location at = spotOf(s, l);
            if (at != null && at.getWorld().equals(p.getWorld()) && at.distance(p.getLocation()) <= PICKUP_REACH + 0.5) out.add(l);
        }
        return out;
    }

    /** 98th: a thrown blade picked up in the fight: back to throw (every weapon of his that throws it), not lost after the fight. */
    String pickUp(Player p, Character c, Landed l) {
        State s = states.get(p.getUniqueId());
        if (s == null || !s.landed.contains(l)) return "! it is not there";
        if (s.enemyTurn) return "! the enemies' turn: wait";
        if (!reachable(p, s).contains(l)) return "! it lies out of reach (" + PICKUP_REACH + " blocks" + (l.in() != null ? ", or in one still standing" : "") + ")";
        if (!l.tag().isEmpty()) return LeftHand.take(this, p, s, c, l);   // the 288th: what he let go
        if (!pay(p, s, c, PICKUP_AP, "picking it up")) return "! not enough AP (" + PICKUP_AP + ")";
        s.landed.remove(l);
        for (Weapon w : GEAR.values())
            if (w.thrown && (w.throwsName.isEmpty() ? w.name : w.throwsName).equals(l.name()) && s.ammo.containsKey(w.tag)) s.ammo.merge(w.tag, 1, Integer::sum);
        s.used.computeIfPresent("thrown:" + l.name(), (k, v) -> v <= 1 ? null : v - 1);
        Sfx.at(p.getLocation(), "weapon.pickup");
        show(p, s, c, "picked the " + l.name() + " up (" + PICKUP_AP + " AP)");
        return "Picked the " + l.name() + " up (" + PICKUP_AP + " AP).";
    }

    /**
     * Looks along the crosshair up to {@code range} blocks (walls stop it; players are never targets: one side). The ray is 0.3 wide,
     * so it catches the arms, which stick out of the mob's hitbox; the aimed point is where the ray passes the target's middle, read
     * against Minecraft's own body model ({@link Rules#part}).
     */
    private Aim aim(Player p, double range) {
        Location eye = p.getEyeLocation();
        Vector dir = eye.getDirection();
        RayTraceResult r = p.getWorld().rayTrace(eye, dir, range, FluidCollisionMode.NEVER, true, 0.3,
                e -> e instanceof LivingEntity le && !(e instanceof Player) && !le.isDead() && Anomalies.seenBy(e, p));   // another's mirage figure is not there for him
        if (r == null || !(r.getHitEntity() instanceof LivingEntity t)) return null;
        Location f = t.getLocation();
        double ox = eye.getX() - f.getX(), oz = eye.getZ() - f.getZ();
        double dd = dir.getX() * dir.getX() + dir.getZ() * dir.getZ();
        double k = dd < 1e-9 ? 0 : -(ox * dir.getX() + oz * dir.getZ()) / dd;
        double px = eye.getX() + dir.getX() * k, py = eye.getY() + dir.getY() * k, pz = eye.getZ() + dir.getZ() * k;
        double height = t.getHeight();
        double yaw = Math.toRadians(orElse(t::getBodyYaw, () -> t.getLocation().getYaw()));
        double fx = -Math.sin(yaw), fz = Math.cos(yaw);   // where it faces (Minecraft: yaw 0 = south, +z)
        double rx = -fz, rz = fx;                         // its own right (facing south, the right hand is west)
        double lat = ((px - f.getX()) * rx + (pz - f.getZ()) * rz) / height;
        double h = (py - f.getY()) / height;
        double tl = Math.hypot(ox, oz);
        boolean facing = tl > 1e-6 && (fx * ox + fz * oz) / tl > 0.5;
        return new Aim(t, Rules.part(h, lat, facing), eye.distance(new Location(eye.getWorld(), px, py, pz)));
    }

    private static String who(Entity e) {
        Component n = e.customName();
        return n != null ? net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(n) : e.getType().name().toLowerCase(Locale.ROOT);
    }

    private double skillOf(Character c, String skill) { return weaponSkill(c, skill); }

    /** A weapon skill: one of the 15 or a combination skill (Knives, Hammers ...). */
    static double weaponSkill(Character c, String skill) {
        if (Rules.SKILLS.stream().anyMatch(x -> x.name().equals(skill))) return c.skill(skill);
        return Rules.COMBOS.stream().filter(x -> x.name().equals(skill)).findFirst().map(x -> x.value().applyAsDouble(c.skills())).orElse(0.0);
    }

    /** Left click with a weapon: steady, or an attack at the enemy under the crosshair (none = refused, no AP spent). */
    /**
     * TODO 77: what cannot be aimed at, and why, before any AP is paid: a hornet swarm's cloud (`09d` §1: *"nothing to shoot"*), a ghost
     * dog unseen (its chameleon skin, until it bites); else null.
     */
    static String unaimable(Target t, boolean melee) {
        if (t.cloud) return null;   // TODO 77, the bats (12-04): big enough to shoot or strike; a hit fells one of the cloud
        if (t.swarm > 0) return "a cloud of hornets: nothing to " + (melee ? "strike" : "shoot") + "; smoke or fire drives it off";
        if (t.unseen) return "you cannot see it to aim: its chameleon skin hides it until it bites";
        if (t.under && t.swims) return "it is under the water, only a wave runs there: a blast reaches it, or step to the edge and it comes up at you";
        if (t.under) return "it is under the ground, only its ridge runs there: a blast reaches it, or stand still till it comes up to listen";
        return null;
    }

    /** The 236th, Started blasting: does he hold a loaded gun on somebody he could hit now; and the shot he did not mean. */
    boolean aiming(Player p, State s, Character c) {
        Weapon w = heldWeapon(p);
        if (w == null || w.melee() || w.thrown || ammoOf(s, w) <= 0 || s.broken.contains(w.kept) || s.dropped.contains(w.kept) || s.jammed.contains(w.kept) || s.ap < apOf(c, w, w.modes.get(0))) return false;
        Aim a = aim(p, reach(s, c, w));
        return a != null && a.part() != null;
    }

    void fires(Player p, State s, Character c) { act(p, s, c, heldWeapon(p)); }

    private void act(Player p, State s, Character c, Weapon w) { act(p, s, c, w, null, -1); }

    /** ... with this mode (null: the one chosen), for so many AP (−1: its own). */
    private void act(Player p, State s, Character c, Weapon w, Mode set, int cost) {
        final Weapon first = w;
        final boolean dual = s.dual;
        Location at = p.getLocation().toBlockLocation();
        s.chi = chiLevel(c, w); s.sting = Evolution.stingReady(c); s.zaps = Bodies.zapsLeft(c);
        Mode m = set != null ? set : mode(s, w, at);
        if (m.name().startsWith(BOTH)) { pair(p, s, c, w, m.aimed()); return; }
        if (m.name().equals(ONE) || m.name().equals(TWO)) { s.oneHand = m.name().equals(ONE); s.mode.put(w.kept, 0); show(p, s, c, s.oneHand ? "one hand on it: it asks for Strength " + strengthFor(c, w, true) + ", your shield covers you" : "both hands on it, the shield down"); return; }
        if (m.name().startsWith("Steady")) {
            if (pay(p, s, c, 1, "steadying")) { Sfx.to(p, "steady"); s.steadied = true; s.mode.put(w.kept, 0); show(p, s, c, "steadied: no moving penalty"); }
            return;
        }
        if (m.name().startsWith(CLEAN)) { cleanStep(p, s, c, w); return; }   // 05d round 7
        Weapon sub = accessoryWeapon(s, w, m);   // 05d §5: the bayonet or the launcher on this gun
        if (sub != null) { w = sub; m = sub.modes.get(0); }
        else if (w.swing != null && m.name().endsWith(IN_HAND_MARK)) {   // 97th: the throwing blade in hand
            String base = m.name().substring(0, m.name().length() - IN_HAND_MARK.length());
            for (Mode x : w.swing.modes) if (x.name().equals(base)) m = x;
            w = w.swing;
        }
        if (w.melee() && s.stance() == 2) { show(p, s, c, "prone: no melee attacks (the stance table)"); return; }
        Aim a = s.held != null ? s.held : aim(p, reach(s, c, w));
        s.held = null;
        org.bukkit.block.Block puff = a == null && !w.melee() && s.fight != null ? Spores.aimed(p, reach(s, c, w)) : null;   // TODO 77: a puffball shot open
        if (puff != null && !w.thrown && ammoOf(s, w) >= m.need() && !Combat.broken(health(s, w)) && !s.jammed.contains(w.kept)) {
            if (!pay(p, s, c, apOf(c, w, m), "shooting the puffball")) return;
            s.ammo.put(w.tag, Math.max(0, ammoOf(s, w) - m.need()));
            Sfx.at(p.getLocation(), "pistol.single");
            Spores.burst(this, s.fight, List.of(puff), p.getName() + " shoots a puffball open");
            show(p, s, c, "the puffball bursts (" + apOf(c, w, m) + " AP)");
            return;
        }
        if (a == null) {
            Sfx.to(p, "ap.lacking");
            show(p, s, c, !w.melee() ? "no enemy in your sights (range " + reach(s, c, w) + "): aim at one" : "no enemy within reach: step next to one");
            return;
        }
        if (a.part() == null) { Sfx.to(p, "ap.lacking"); show(p, s, c, "the crosshair is beside " + who(a.target()) + ": aim at the body"); return; }
        if (pl.anomalies.hidden(a.target().getLocation(), p.getLocation())) {   // 09c §2: unseen from outside a blind spot (only area attacks reach him)
            Sfx.to(p, "ap.lacking"); show(p, s, c, "you cannot see him: he is inside a blind spot (only a grenade's blast reaches him)"); return;
        }
        if (w.cell > 0 && ammoOf(s, w) <= 0) {   // 05d round 7: the cell is spent: this click swaps it (a reload's AP)
            if (s.own && spareOf(s, w) <= 0) { show(p, s, c, "the " + w.name + "'s cell is spent and you carry no other " + w.ammoKind); return; }
            int rap = reloadAp(c, w, false);
            if (pay(p, s, c, rap, "swapping the cell")) { reload(s, w); Sfx.at(p.getLocation(), "pistol.reload"); show(p, s, c, "a fresh cell (" + rap + " AP): " + ammoOf(s, w) + " blows"); }
            return;
        }
        if (!w.melee() && !w.thrown && ammoOf(s, w) == 0 && (!s.own || spareOf(s, w) > 0)) { reloadStep(p, s, c, w); return; }   // 05d round 7
        if (!w.melee() && ammoOf(s, w) < m.need()) { Sfx.at(p.getLocation(), "pistol.empty"); show(p, s, c, w.thrown ? "none left to throw" : "not enough ammo for " + m.name() + (s.own ? " (" + spareOf(s, w) + " " + (fusion(w) ? "shots of Power" : w.ammoKind) + " left)" : "")); return; }
        if (s.broken.contains(w.kept)) { show(p, s, c, "the " + w.name + " is destroyed (a critical failure)"); return; }
        if (c.electronicsOff && fusion(w)) { Sfx.at(p.getLocation(), "pistol.empty"); show(p, s, c, "its cell is out: your electronics are off (the Pip-Boy's actions)"); return; }   // TODO 84
        if (s.dropped.contains(w.kept)) {   // a critical failure dropped it: picking it up is an action [2 AP mine]
            if (pay(p, s, c, 2, "picking the weapon up")) { Sfx.at(p.getLocation(), "weapon.pickup"); s.dropped.remove(w.kept); show(p, s, c, "picked the " + w.name + " up again (2 AP)"); }
            return;
        }
        if (Combat.broken(health(s, w))) { show(p, s, c, "the " + w.name + " is broken: a repair kit first (Q: the fight's actions)"); return; }
        if (!w.melee() && s.jammed.contains(w.kept)) {   // 05 §9 (round 11): firing a jammed gun clears it, the attack's AP; a check (TODO 37, RULED 11-29)
            int have = Combat.clearJam(c.skill("Crafting")), need = Combat.jamNeed(cond(s, w));
            if (s.stuck.contains(w.kept)) { Sfx.at(p.getLocation(), "pistol.empty"); show(p, s, c, "the round sits fast in the " + w.name + ": another weapon; it is cleared after the fight"); return; }
            if (!pay(p, s, c, apOf(c, w, m), "clearing the jam")) return;
            Try.Roll roll = Try.at(c, have, need);   // 61, RULED 11-29: *"The jam - yes, roll bellow skill need."*
            if (!roll.ok()) {
                Sfx.at(p.getLocation(), "pistol.empty");
                if (roll.fumble()) s.stuck.add(w.kept);
                show(p, s, c, "the jam holds" + roll.text("30 + Crafting / 2 =") + (roll.fumble() ? " and the round sits fast now: another weapon, it is cleared after the fight" : ": again, or another weapon"));
                return;
            }
            s.jammed.remove(w.kept);
            Sfx.at(p.getLocation(), "pistol.reload");
            show(p, s, c, "the jam cleared" + roll.text("30 + Crafting / 2 ="));
            return;
        }
        if (!Laurels.refuses(c).isEmpty()) { Sfx.to(p, "ap.lacking"); show(p, s, c, Laurels.refuses(c)); return; }
        if (s.fight != null && s.fight.talk != null && s.ap >= apOf(c, w, m)) breakTalk(s.fight, p);
        if (s.fight != null && s.ap >= apOf(c, w, m)) {
            Target ta = s.fight.targets.get(a.target().getUniqueId());
            if (ta != null && ta.ally && ta.owner == null && !ta.tamed && ta.beastOf == null && ta.wheels == null) betray(s.fight, ta.group, p);   // TODO 28: his own drone is no ally to betray
            if (ta != null && neutral(s.fight, ta)) provoke(s.fight, ta.group, p);
        }
        Target sw = s.fight == null ? null : s.fight.targets.get(a.target().getUniqueId());
        String no = sw == null ? null : unaimable(sw, w.melee());   // TODO 77: a swarm's cloud, a ghost dog unseen
        if (no != null) { Sfx.to(p, "ap.lacking"); show(p, s, c, no); return; }
        int pen = movePenalty(s, c, w, at);
        final int ap = cost >= 0 ? cost : apOf(c, w, m);
        Combat.Shot sh = shot(p, s, c, w, m, a, pen);
        Combat.ToHit th = Combat.toHit(sh);
        if (th.outOfRange()) { Sfx.to(p, "ap.lacking"); show(p, s, c, "out of range (" + reach(s, c, w) + " blocks)"); return; }
        // TODO 269: a spark in the forearm lights the match in the wet (the Tiefling's gene)
        if (w.lock.equals("match") && p.isInWaterOrRain() && !Genes.spark(c)) { Sfx.to(p, "ap.lacking"); show(p, s, c, "the match is out in the wet: the " + w.name + " cannot fire"); return; }
        if (fusion(w) && s.heat.containsKey(w.tag) && s.heat.get(w.tag).mustCool(roundNow(s), heatCap(w))) {   // TODO 81: it must cool first
            Sfx.to(p, "ap.lacking");
            show(p, s, c, "the " + w.name + " must cool (heat " + s.heat.get(w.tag).percent(roundNow(s), heatCap(w)) + " %): it fires again under 50 %,"
                    + " a third off for each round it does not fire");
            return;
        }
        String nearest = Capers.blind(p, s, a.target());   // the 236th: Free Hand
        if (!nearest.isEmpty()) { Sfx.to(p, "ap.lacking"); show(p, s, c, nearest); return; }
        final Aim held = a;
        final Runnable then = s.then;
        if (Combat.fate.isEmpty() && s.ap >= ap && Capers.loaded(p, c, who(a.target()) + ", " + w.name + ", " + m.name(), th.chance(), () -> {
            if (!inBattle(p) || s.enemyTurn) return;
            s.held = held;
            if (!dual) { act(p, s, c, first, set, cost); return; }
            both(s, () -> act(p, s, c, first, set, cost));
            c.forced = "";   // he set the first of the two
            if (then != null) then.run();
        })) { s.then = null; return; }
        if (!pay(p, s, c, ap, w.name + ", " + m.name() + " at " + (s.targets.containsKey(a.target().getUniqueId()) ? s.targets.get(a.target().getUniqueId()).name : who(a.target())))) return;
        s.struck = true;
        if (s.fight != null) {   // the 237th: the same attack once more, by the GM's word
            final Fight ff = s.fight;
            final Target was = s.targets.get(a.target().getUniqueId());
            Tape.again(() -> {
                Player q = pl.getServer().getPlayer(p.getUniqueId());
                LivingEntity le = was != null ? Tape.body(ff, was) : held.target();
                if (q == null || le == null || le.isDead()) return;
                s.held = new Aim(le, held.part(), held.dist());
                if (dual) both(s, () -> act(q, s, c, first, set, cost)); else act(q, s, c, first, set, cost);
                s.held = null;
            });
        }
        if (Combat.fate.isEmpty() && misfire(w.lock, w.lock.equals("flint") && p.isInWaterOrRain(), rnd.nextDouble()) && !Feats.escapes(c)) {   // 05d round 7: a flash in the pan; the charge stays in (only a flintlock minds the wet)
            Sfx.at(p.getLocation(), "pistol.empty");
            p.getWorld().spawnParticle(org.bukkit.Particle.SMOKE, p.getEyeLocation(), 8, 0.2, 0.2, 0.2, 0.01);
            show(p, s, c, "MISFIRE: a flash in the pan, the " + w.name + " stays loaded (" + ap + " AP)");
            return;
        }
        Sfx.at(p.getLocation(), w.melee() ? (m.name().startsWith("Thrust") ? "knife.thrust" : "knife.swing") : w.skill.equals("Bows") ? "bow.shot" : m.ammo() > 1 ? "pistol.burst" : "pistol.single");
        int[] me = c.attrs(false);
        final int arm = handBonus(c, me, w, !single(s, c, w));
        boolean off = unaware(s.fight, s.targets.get(a.target().getUniqueId())) || unseen(s, a.target(), p);   // TODO 26: unseen = unaware
        s.attacked = true;   // TODO 26: a sound; a gunshot is heard whatever his Sneak
        double carries = shotCarries(w, s.acc.get(w.tag));   // the 111th: a suppressed shot carries a third as far (`05c` §5)
        if (carries >= 1) s.loud = true;
        else if (carries > 0) s.muffled = true;
        s.reach = Math.max(s.reach, shotReach(w, s.acc.get(w.tag)));   // the 114th: its gun's own reach (JA2's volume)
        boolean silent = s.sneaking && unseen(s, a.target(), p);   // TODO 59: Silent Death
        double cc = (Rules.critChance(me, Capers.rule("luck") ? 0 : c.skill("Sneak")) + Feats.crit(s, c, w)) * (off ? 2 : 1) * Feats.critTimes(s);   // 05d round 5: the unaware; TODO 59
        int better = Feats.better(c, w.melee()), downBefore = Feats.down(s);
        int pt = Combat.partTerm(a.part(), m.aimed(), sh.blocks);
        StringBuilder laurel = new StringBuilder();   // what his achievements did to the roll
        Combat.Roll r0 = Laurels.roll(c, th.chance(), cc, pt, me[Rules.L], better, jinxed(c), d100, laurel);
        Cos.CosWeapon cw = cosW(s, w);   // TODO 98: its re-rolls a day, of a critical failure or of a miss
        Cos.CosAcc ca = cosAcc(s, w);   // its accessory's re-rolls of a miss, wherever it is fitted
        String by = null;
        if (Combat.sure) { }   // the GM's word stands
        else if (r0.critFail()) { if (cw != null && Cos.useToday(c, "fumble:" + s.cos.get(w.tag), cw.fumbleRerolls(), gameDay(p))) by = cw.name(); }
        else if (!r0.hit()) {
            if (cw != null && Cos.useToday(c, "miss:" + s.cos.get(w.tag), cw.missRerolls(), gameDay(p))) by = cw.name();
            else if (ca != null && Cos.useToday(c, "miss:" + ca.option() + ":acc", ca.missRerolls(), gameDay(p))) by = ca.name();
        }
        boolean again = by != null;
        Combat.Roll r = again ? Combat.roll(th.chance(), cc, pt, me[Rules.L], better, jinxed(c), d100) : r0;
        if (again) Log.send(p, Component.text("The " + by + " rolls again (" + (r0.critFail() ? "a critical failure" : "a miss") + ", once of its day's).", NamedTextColor.GOLD));
        if (!Combat.sure) r = Feats.lucky(c, r, w.melee(), d100, laurel);   // TODO 58, 59: Slayer, Lucky Crit, Mega Crit
        Tape.fell(r);
        Target tg = s.targets.get(a.target().getUniqueId());
        List<String> why = new ArrayList<>();
        double feats = Feats.factor(c, w, tg, silent, why) * Capers.frenzy(s) * Capers.news(c, s, w, r.crit());
        if (s.frenzy) why.add("Free Hand");
        if (Capers.news(c, w) && s.news > 0) why.add("Bad'Fucking'News");
        boolean burst = !w.melee() && m.ammo() > 1;
        // the jam (05 §9, round 11): which round sticks; those before it leave the barrel, the stuck one is lost (JA2)
        int jamRound = w.melee() || signature(c, w) || (cw != null && cw.noJam()) ? -1 : Combat.jamAt(cond(s, w), m.ammo(), d100, jamExtra(c));
        if (jamRound < 0 && !w.melee() && Capers.news(c, w) && rnd.nextInt(100) < Capers.NEWS_JAM) jamRound = 0;
        if (jamRound >= 0 && (Combat.sure || Feats.escapes(c) || Capers.rule("jam"))) jamRound = -1;   // the 212th: Lucky Escape
        int shots = jamRound < 0 ? m.ammo() : jamRound, spent = jamRound < 0 ? m.ammo() : jamRound + 1;
        if (jamRound >= 0) s.jammed.add(w.kept);
        StringBuilder log = new StringBuilder();
        log.append(!w.melee() ? "Fired at " : "Struck at ").append(tg != null ? tg.name : who(a.target())).append(", ").append(sh.blocks).append(" blocks: ")
                .append(m.name()).append(m.aimed() ? " at the " + a.part().label : "").append(dual ? " with the " + w.name : "").append(" (").append(ap).append(" AP). To hit ")
                .append(th.chance()).append(" % =");
        final String wskill = w.skill;
        th.terms().forEach((k, v) -> log.append(" ").append(k.equals("skill") ? wskill + " " + v : sign(v) + " " + k));
        log.append(". Rolled ").append(r.d100()).append(r.d100() >= 100 ? " (a 100 always misses)" : "").append(laurel).append(": ");
        String result;
        SprayLines sprayAt = null;   // TODO 42: a burst's lines and what each body on them took
        int[] sprayHits = null;
        boolean stray = false;   // TODO 87: a missed single shot flies on
        if (m.name().equals(Evolution.STING)) Evolution.stingUsed(c);   // three a day, hit or miss
        boolean eel = m.name().equals(Bodies.DISCHARGE);   // TODO 51
        if (eel) Bodies.zapUsed(c);
        if (!w.melee() && shots == 0) {
            log.append("JAMMED: the round sticks in the chamber, nothing fires (the round lost; firing again clears it if 30 + Crafting / 2 reaches ")
                    .append(Combat.jamNeed(cond(s, w))).append(").");
            result = "JAMMED";
            Sfx.at(p.getLocation(), "pistol.empty");
        } else if (Anomalies.figure(a.target())) {   // 09c §2, round 10: a mirage's figure; the shot or the blow is spent on nothing
            log.append("it goes through ").append(who(a.target())).append(": NOTHING IS THERE (a figure of the mirage).");
            result = (w.melee() ? "a blow" : "a shot") + " at nothing: the mirage";
            pl.anomalies.dissolve(a.target());
        } else if (r.critFail()) {
            Combat.Failure f = Combat.critFailure(Capers.misfortune(this, p.getLocation(), r.degree()), Combat.fireWeapon(w.damageType));
            String what = f.names().isEmpty() ? "nothing worse than a miss" : String.join(", ", f.names());
            log.append("CRITICAL FAILURE (degree ").append(r.degree()).append("): ").append(what).append(".");
            result = "critical failure: " + what;
            critFailure(p, s, c, w, f, log);
            Sfx.at(p.getLocation(), "crit.fail");
            Narrator.fumble(p.getLocation(), f, c.female);
        } else if (m.name().equals(KAME)) {   // 05d round 7: the beam strikes everyone on its line
            result = beam(p, s, c, w, a, r, me, log);
            if (!inBattle(p)) { Log.send(p, Component.text(log.toString(), NamedTextColor.GRAY)); return; }
        } else if (w.blastMax > 0) {   // a rocket: it explodes where it lands (on him if it hit, 1-3 blocks off if it missed)
            Location boom = a.target().getLocation().toBlockLocation();
            if (!r.hit()) boom.add(rnd.nextInt(5) - 2, 0, rnd.nextInt(5) - 2);
            log.append(r.hit() ? (r.crit() ? "CRITICAL HIT" : "HIT") + ": it bursts on him." : "MISS: it bursts beside him.");
            result = r.hit() ? "the rocket hit" : "the rocket missed";
            double bm = 1 + ammoMods(s, w)[0];   // TODO 108: the load's warhead (a guided round's twice the explosive, a scrap shell's black powder)
            spare = smart(s, w) ? PARTY : 0;   // the 147th: a guided rocket spares the party
            try {
                bm *= Feats.blast(c, Combat.fireWeapon(w.damageType), false);   // TODO 59
                explode(p, s, c, boom, r.hit() ? a.target() : null, r.crit() ? perkDegree(c, w, r.degree()) : 0, log,
                        (int) Math.round(w.blastMin * bm), (int) Math.round(w.blastMax * bm), w.damageType, true);
            } finally { spare = 0; }
            if (!inBattle(p)) { Log.send(p, Component.text(log.toString(), NamedTextColor.GRAY)); return; }
        } else {
            int hits;
            String spray = "";
            if (burst) {   // Fallout 2's spray (Combat.spray, TODO 42): the rounds at him (+20 on a crit), the centre's misses on through him, the side lines
                sprayAt = sprayLines(p.getEyeLocation(), a.target(), w.range, p,
                        x -> x instanceof Player q ? stands(q) : s.targets.containsKey(x.getUniqueId()) && !s.targets.get(x.getUniqueId()).dead);
                int[] chance = new int[sprayAt.bodies().size()];
                Arrays.fill(chance, th.chance());   // the others' own to-hit taken as his [mine: F2 works each one's out]
                sprayHits = Combat.spray(shots, r.crit(), sprayAt.lines(), chance, d100);
                hits = sprayHits[0];
                int others = 0;
                for (int i = 1; i < sprayHits.length; i++) others += sprayHits[i];
                spray = " " + hits + " of the " + shots + " round(s) hit him" + (others > 0 ? ", " + others + " others" : "") + ", " + (shots - hits - others) + " flew wide.";
            } else hits = r.hit() ? 1 : 0;
            if (hits == 0) {
                log.append(burst ? "the burst misses him." : "MISS.").append(spray);
                result = "missed";
                Sfx.at(a.target().getLocation(), w.melee() ? "melee.miss" : "bullet.miss");
                stray = !burst && !w.melee() && (!w.thrown || Laurels.has(c, "ez")) && w.maxDmg > 0;   // F2: a ranged shot, not a throw (the net does no harm)
            } else {
                Rules.Part part = m.aimed() ? a.part() : lands(tg, a.target(), p.getLocation(), rnd);   // the 247th: where it lands, its crit too (a burst's: its first round's)
                int deg = r.crit() ? perkDegree(c, w, r.degree()) : 0;
                Combat.CritEffects fx = Combat.critEffects(part, deg, tg != null ? tg.a : new int[]{5, 5, 5, 5, 5, 5, 5}, tg != null ? tg.frame : 0, blow(tg, w));
                boolean subdue = m.name().equals(Subdue.MODE) && Subdue.works(tg);   // TODO 124: a blow meant to take him alive
                if (subdue) fx = Subdue.soft(fx);
                double mult = Combat.critMultiplier(part, deg);
                int total = 0;
                List<Integer> each = new ArrayList<>();
                StringBuilder shocks = new StringBuilder();   // 05d §2e: what the shocks did
                boolean dosed = false;   // TODO 38: a dart got its dose through his armour
                Map<Rules.Part, Integer> landed = new EnumMap<>(Rules.Part.class);   // TODO 34: where each round struck his armour
                for (int i = 0; i < hits; i++) {
                    Rules.Part hitAt = i == 0 || m.aimed() ? part : lands(tg, a.target(), p.getLocation(), rnd);   // TODO 34: the armour where it lands
                    double mul = Combat.critMultiplier(hitAt, deg);   // each round by the part it struck
                    boolean through = Combat.through(hitAt, deg);
                    landed.merge(hitAt, 1, Integer::sum);
                    double base = (Feats.harm(c, w.minDmg, w.maxDmg, rnd) + arm + Feats.flat(c, w) + Laurels.thrown(c, w.thrown, rnd) + Cos.charge(c, w, s.turnFrom, p.getLocation(), a.target().getLocation())) * Combat.conditionDamage(cond(s, w))
                            * quality(s, w) * perkDamage(c, w, tg) * feats * (w.melee() ? Rules.meleeFactor(c.tpl().bonusDamage()) : 1)   // round 15: the body's melee damage
                            * powerDamage(w, m.power())   // TODO 108: the power setting
                            * cosNight(p, cw)   // TODO 98: under the open night sky
                            * cosVersus(cw, tg);   // TODO 107: x against the target's marks
                    if (r.crit() && cw != null) for (int k = 0; k < cw.critDice(); k++) base += 1 + rnd.nextInt(Math.max(1, cw.critSides()));   // its crit dice
                    if (r.crit() && ca != null) for (int k = 0; k < ca.critDice(); k++) base += 1 + rnd.nextInt(Math.max(1, ca.critSides()));   // its accessory's
                    double[] am = ammoMods(s, w);
                    if (eel) base = Bodies.zap(tg != null && tg.machine, rnd);
                    boolean arc = eel || w.damageType.equals("Electrical");   // 05d §2e: through the Isolation, not the armour (a person's: none)
                    boolean robot = tg != null && tg.machine;   // TODO 28: a robot's own Isolation (RULED 11-29), its DR may be negative
                    int dtv = tg != null && !arc ? tg.dtAt(hitAt, w.damageType) : 0;   // TODO 77: a fire weapon through his Fire armour
                    if (piercing(c, w)) dtv = (int) Math.round(dtv / 5.0);   // round 5: Unarmed 150 pierces (Fallout 2's Force Punch)
                    int dmg = robot && arc ? Emp.passes((int) Math.round(Math.max(1, base) * Math.max(1, mul) * (1 + am[0])), tg.isoDt, tg.isoDr)
                            : Combat.damage(Math.max(1, base), mul, am[0], am[1], dtv, tg != null && !arc ? tg.drAt(hitAt, w.damageType) : 0, through || w.pierce);
                    if (w.maxDmg <= 0) dmg = 0;   // 05d round 7: the net does no harm, it entangles
                    int elec = arc ? dmg : 0;
                    if (w.shockMax > 0) {   // round 3
                        int zap = w.shockMin + rnd.nextInt(w.shockMax - w.shockMin + 1);
                        if (robot) zap = Emp.passes(zap, tg.isoDt, tg.isoDr);
                        dmg += zap; elec += zap;
                    }
                    // TODO 28 (RULED 11-29): a robot's systems by the part hit, the HP once; a living target's shock
                    if (elec > 0 && tg != null && !tg.dead) shocks.append(robot ? Emp.robotHit(tg, hitAt, elec) : shock(tg, elec, false, wet(a.target()), d100));
                    if (w.ammoKind.equals("Darts") && tg != null && MedDarts.through((int) Math.round(base), w.dartPen, tg.dtAt(hitAt))) dosed = true;
                    each.add(dmg);
                    total += dmg;
                }
                if (w.maxDmg > 0) total += Feats.anatomy(c, tg, total);   // TODO 59: Living Anatomy
                log.append(r.crit() ? "CRITICAL HIT, degree " + deg + ", the " + part.label + " (x" + Txt.f(mult) + ")" : "HIT").append(spray).append(" Damage ")
                        .append(total).append(hits > 1 ? " " + each : "").append(" (").append(w.minDmg).append("-").append(w.maxDmg)
                        .append(arm != 0 ? (arm > 0 ? " + " : " - ") + Math.abs(arm) + " Strength and skill" : "")
                        .append(w.shockMax > 0 ? " + the shock " + w.shockMin + "-" + w.shockMax + " Electrical" : "")
                        .append(w.melee() ? "" : ", " + w.ammo)
                        .append(Combat.conditionDamage(cond(s, w)) < 1 ? "; x" + Txt.f(Math.round(Combat.conditionDamage(cond(s, w)) * 100) / 100.0) + " for its condition" : "")
                        .append(quality(s, w) > 1 ? "; x" + Txt.f(Math.round(quality(s, w) * 100) / 100.0) + " for its better parts" : "")
                        .append(perkDamage(c, w, tg) > 1 ? "; x" + Txt.f(perkDamage(c, w, tg)) + (master(c, w) ? " Weapon Master" : "") + (nemesis(c, tg) ? " Nemesis" : "") : "")
                        .append(why.isEmpty() ? "" : "; x" + Txt.f(Math.round(feats * 100) / 100.0) + " " + String.join(", ", why))
                        .append(cosVersus(cw, tg) > 1 ? "; x" + Txt.f(cosVersus(cw, tg)) + " the " + cw.name() + " against the " + markSaid(cw, tg) : "")
                        .append(armourSaid(tg, landed)).append(fx.bypass() ? ", through the armour" : "").append(").");
                if (!fx.names().isEmpty()) log.append(" The crit: ").append(String.join(", ", fx.names())).append(".");
                log.append(shocks);
                result = (r.crit() ? "CRIT " : "hit ") + total + " HP";
                Sfx.at(a.target().getLocation(), w.melee() ? "knife.flesh" : "bullet.flesh");
                if (r.crit()) {   // the hit's own sound and the narrator (Marek 11-19: "Just make crits have normal sound + the narrator speach")
                    Narrator.crit(a.target().getLocation(), part, fx, false);   // the raiders are men (the workbook's Nájezdník)
                }
                if (tg != null) {
                    int hp0 = tg.hp;
                    if (subdue) {
                        hurt(a.target(), tg, Subdue.harm(total), fx, false, 0, log);
                        log.append(" (to subdue: ").append(Subdue.harm(total)).append(" HP of it)").append(Subdue.stun(tg, total, fx.knockedOut()));
                        if (tg.out && Feats.is(c, "Snatcher")) tg.spared = true;   // the 214th
                        label(a.target(), tg);
                    } else hurt(a.target(), tg, tg.cloud ? cloudHits(each) : total, fx, r.crit(), deg, log);   // TODO 77: a bat cloud, a hit a bat
                    if (cw != null && cw.restOnly() && !tg.machine && !tg.cloud && hp0 > tg.hp) {   // TODO 98: only rest gives these back
                        tg.restOnly = Math.min(tg.hpMax, tg.restOnly + hp0 - tg.hp);
                        log.append(" The ").append(cw.name()).append("'s wounds heal only by rest.");
                    }
                    if (cw != null && cw.bleed() > 0 && total > 0 && !tg.machine && !tg.cloud && !tg.dead && tg.bleeding < cw.bleed()) {   // its hit bleeds
                        tg.bleeding = cw.bleed();
                        log.append(" He bleeds ").append(cw.bleed()).append(" Blood a round (the ").append(cw.name()).append(").");
                    }
                    if (Combat.fireWeapon(w.damageType) && total > 0) ignite(p, s, a.target(), tg, log);   // TODO 77: set aflame
                    if (!tg.dead && !w.entangle.isEmpty()) {   // 05d round 7: the bolas the legs, the net the whole body
                        tg.entangled = Math.max(tg.entangled, w.entangle.equals("body") ? 2 : 1);
                        log.append(" ENTANGLED (").append(tg.entangled == 2 ? "the net" : "the bolas").append("): his turns go on tearing free (d100 <= 10 x Strength).");
                        if (netDowns(tg)) { log.append(" The net fouls its rotors: IT FALLS AND SMASHES."); label(a.target(), tg); }
                    }
                    if (!tg.dead && tg.machine && w.ammoKind.equals("Darts")) log.append(" A machine: no flesh for the dose.");   // TODO 28
                    else if (!tg.dead && w.ammoKind.equals("Darts")) {   // the sleep darts' ladder (`04j` §7h), the poison darts (TODO 12): only through his armour (TODO 38: the dart's penetration)
                        String ld = s.load.getOrDefault(w.tag, "");
                        Dose sd = dose(ld);
                        int pd = poisonDose(ld);
                        boolean dd = ld.endsWith("|" + Dream.DART);   // RULED 12-04 (2): the frog's sweat, a figure flees
                        if (!dosed && (sd != null || pd > 0 || dd))
                            log.append(" The dart does not get through his armour (DT ").append(tg.dtAt(landed.keySet().iterator().next()))
                                    .append(tg.dtAt(landed.keySet().iterator().next()) >= MedDarts.PLATE ? ", a plate" : "").append("): no dose.");
                        else if (dosed) {
                            dart(tg, sd, s.fight != null ? s.fight.round : s.round, rnd, log);
                            if (!tg.dead) poisonDart(tg, pd, log);
                            Dream.dart(tg, ld, log);
                        }
                    }
                    if (m.name().equals(Evolution.STING) && total > 0 && !tg.dead && !tg.machine) poisonDart(tg, (int) Math.round(c.other("sting")), log, "sting");   // its poison through the hit
                    int kb = Combat.knockback(total);
                    if (kb > 0 && !tg.dead) knockback(p.getLocation(), a.target(), kb, log);
                    result += " · " + tg.label().substring(tg.name.length() + 3);
                }
            }
        }
        if (sprayHits != null && inBattle(p)) {   // TODO 42: the others on the burst's lines (no crit on them, F2): the enemies and the party alike
            double cfx = Combat.conditionDamage(cond(s, w)) * quality(s, w);
            double[] am = ammoMods(s, w);
            for (int i = 1; i < sprayHits.length && inBattle(p); i++)
                if (sprayHits[i] > 0)
                    catches(sprayAt.bodies().get(i), s, p.getName() + "'s burst catches you:", p.getLocation(), w, sprayHits[i], cfx, am[0], am[1], true, log);
        }
        if (stray && inBattle(p)) {   // TODO 87: the missed shot flies on; it strikes the first on its line its roll allows
            final Weapon fw = w;
            final Mode fm = m;
            LivingEntity ez = Laurels.strays(p, s, c, w.thrown, a.target(), sh.range);   // Ez: a throw that missed finds an ally
            LivingEntity x = w.thrown ? ez : strayShot(p.getEyeLocation(), a.target(), p, w, s, y -> Combat.toHit(shot(p, s, c, fw, fm,
                    new Aim(y, a.part(), p.getEyeLocation().distance(y.getEyeLocation())), pen)).chance() + (y instanceof Player q ? Laurels.brute(pl.character(q), true) : 0));
            if (x != null) {
                double[] am = ammoMods(s, w);
                log.append(w.thrown ? " The throw goes astray (Ez)." : " The missed shot flies on.");
                catches(x, s, p.getName() + "'s missed shot hits you:", p.getLocation(), w, 1, Combat.conditionDamage(cond(s, w)) * quality(s, w), am[0], am[1], true, log);
                result += ": it flies on into " + (x instanceof Player q ? q.getName() : s.targets.get(x.getUniqueId()).name);
            }
        }
        if (!w.melee()) {
            double h = health(s, w);
            boolean twice = Feats.is(c, "Overclock") && w.skill.equals("Energy Weapons");   // TODO 59
            if (w.wears && !Combat.broken(h) && !signature(c, w) && !unbreakable(s, w)) {   // FNV: 0.2 item health a round fired; a Signature Weapon never breaks
                Production.Design ld = s.own ? loaded(s, w) : null;   // 05d round 1: black-powder loads foul x3
                s.health.put(w.kept, Math.max(1, h - (Capers.rule("jam") ? 0 : 1) * Combat.WEAR_PER_ROUND * (twice ? 2 : 1) * spent * (ld != null ? ld.foul : 1) * Math.max(1, m.power() * m.power())));
                if (Combat.broken(health(s, w))) log.append(" The ").append(w.name).append(" breaks from wear (its last health point): a repair kit (Q).");
            }
            int drawn = drained(s, w, m, spent);   // TODO 108: the power setting's share of the magazine
            s.ammo.put(w.tag, Math.max(0, ammoOf(s, w) - drawn));
            if (w.powder && spent > 0) {   // 05d round 7: black powder fouls the bore and hangs a white cloud over the shooter for the round
                s.fired.merge(w.tag, spent, Integer::sum);
                s.smokeRound = s.round;
                p.getWorld().spawnParticle(org.bukkit.Particle.CAMPFIRE_COSY_SMOKE, p.getLocation().add(0, 1.4, 0), 25, 0.6, 0.5, 0.6, 0.01);
                if (s.fired.get(w.tag) == FOUL_SHOTS) log.append(" The bore is FOULED: each reload +50 % AP until it is cleaned (a mode, ").append(CLEAN_AP).append(" AP).");
            }
            if (s.own) s.used.merge(w.thrown ? "thrown:" + (w.throwsName.isEmpty() ? w.name : w.throwsName) : s.load.getOrDefault(w.tag, w.ammoKind),
                    w.thrown ? spent : drawn * drawOf(w), Integer::sum);
            if (s.own && w.thrown && w.blastMax <= 0)   // 98th: not spent, it lies in his body or on the ground near him
                for (int k = 0; k < spent; k++) s.landed.add(landedAt(w.throwsName.isEmpty() ? w.name : w.throwsName, a.target(), r.hit()));
            if (fusion(w) && spent > 0) {   // TODO 81: the gun's heat and D-D's neutrons, within this fight
                int rn = roundNow(s);
                Combat.Heat hh = s.heat.computeIfAbsent(w.tag, k -> new Combat.Heat());
                int cap = heatCap(w);
                hh.fired((int) Math.round(spent * m.power() * drawOf(w)), rn, cap);
                log.append(" Heat ").append(hh.percent(rn, cap)).append(" %").append(hh.mustCool(rn, cap)
                        ? ": IT MUST COOL (no shot until under 50 %; a third off for each round it does not fire)" : "").append(".");
                int rad = s.own ? Combat.fusionRads(s.fusionShots, spent) : 0;   // the demo's kit leaves no mark
                s.fusionShots += spent;
                if (rad > 0) {
                    double was = c.survival.getOrDefault(Rules.Stat.RADS, 0.0);
                    c.survival.put(Rules.Stat.RADS, was + rad);
                    c.radiationRolls(was, was + rad, rnd);
                    log.append(" +").append(rad).append(" rad from the cell's neutrons (every ").append(Combat.FUSION_RAD_SHOTS).append("th shot of a fight).");
                }
            }
            if (jamRound > 0) { log.append(" THE GUN JAMS after ").append(shots).append(" round(s), the next one lost (firing again clears it if 30 + Crafting / 2 reaches ")
                    .append(Combat.jamNeed(cond(s, w))).append(")."); result += " · JAMMED"; }
            if (ammoOf(s, w) <= 0 && !s.broken.contains(w.kept) && !w.thrown) {   // reload automatic when out of ammo (Marek 11-14), 2 AP (Fallout 2)
                int rap = reloadAp(c, w, Accessories.fastReload(s.acc.get(w.tag)), fouled(s, w), cap(s, w) - ammoOf(s, w));   // 173: a revolver round by round   // 05d §5 taped magazines, a speed loader; round 5 the skill
                if (s.ap >= rap && (!s.own || spareOf(s, w) > 0)) { s.ap -= rap; s.apAtAnchor = s.ap; reload(s, w); log.append(" Reloaded automatically (" + rap + " AP)."); Sfx.at(p.getLocation(), "pistol.reload"); }
                else log.append(s.own && spareOf(s, w) <= 0 ? " Empty, and no " + w.ammoKind + " left."
                        : " Empty: click it to reload (" + rap + " AP" + (rap > c.apMax() ? ", over several turns" : "") + ").");
            }
            if (!Accessories.quiet(s.acc.get(w.tag))) s.gunfire = true;   // 05d §5: a suppressor
            if (w.skill.equals("Guns") && s.fight != null && s.fight.field != null) Research.deed("bullet-moulds", 1);   // TODO 21
            if (cw != null && cw.clearsSmoke() && !w.melee()) {   // TODO 98: a CoS rifle's muzzle blast
                int gone = clearSmoke(pl.zones, p.getEyeLocation(), a.target().getEyeLocation());
                if (gone > 0) log.append(" The muzzle blast blows ").append(gone == 1 ? "the cloud" : gone + " clouds").append(" in front of it away.");
            }
            Rules.Gas here = c.gasHere();
            if (here != null && here.ignites()) {   // 03b §3c: a spark or a flame sets it off, a blast as a grenade's over the pocket
                log.append(" The muzzle flash sets off the ").append(here.name()).append("!");
                burnAway(p, c);   // it burns away [mine]
                explode(p, s, c, p.getLocation().toBlockLocation(), null, 0, log);
                if (!inBattle(p)) { Log.send(p, Component.text(log.toString(), NamedTextColor.GRAY)); return; }
            }
        }
        if (w.cell > 0) {   // 05d round 7: each blow drains the cell
            s.ammo.put(w.tag, Math.max(0, ammoOf(s, w) - 1));
            if (s.own) s.used.merge(s.load.getOrDefault(w.tag, w.ammoKind), drawOf(w), Integer::sum);
            if (ammoOf(s, w) <= 0) log.append(" The cell is spent: the next click swaps it (").append(reloadAp(c, w, false)).append(" AP).");
        }
        if (w.melee() && s.fight != null && s.fight.field != null) Research.deed("stock-removal", Feats.down(s) - downBefore);   // TODO 21
        if (inBattle(p)) log.append(Feats.after(s, c, downBefore, r.hit()));   // TODO 59: a kill's AP, the streak
        if ((w.blastMax > 0 || Combat.fireWeapon(w.damageType)) && inBattle(p)) scorch(p, s, c, w.maxDmg > 0 ? w.maxDmg : w.blastMax, log);
        Log.send(p, Component.text(log.toString(), NamedTextColor.GRAY));
        show(p, s, c, result);
        checkOver(p, s, c);
    }

    /** The shot's inputs from the world: the distance, the light at the target, who stands in the way. */
    private Combat.Shot shot(Player p, State s, Character c, Weapon w, Mode m, Aim a, int pen) {
        int[] me = c.attrs(false);
        Target tg = s.targets.get(a.target().getUniqueId());
        Combat.Shot sh = new Combat.Shot();
        sh.skill = skillOf(c, w.skill) + m.toHit();
        sh.blocks = Math.max(1, (int) Math.round(a.dist()));
        sh.above = p.getLocation().getY() - a.target().getLocation().getY();   // the high ground (Marek 11-30)
        sh.spotted = s.fight != null && s.fight.spotted.contains(a.target().getUniqueId());   // the party's spotters see him (Marek 11-30)
        sh.perception = me[Rules.P];
        sh.strength = me[Rules.S];
        boolean single = single(s, c, w);   // the 286th
        sh.minStrength = strengthFor(c, w, single);   // TODO 59
        if (s.dual) sh.extra.put("two weapons at once", DUAL_HIT);
        sh.weaponPerk = Accessories.perk(w.perk, s.acc.get(w.tag));   // 05d §5: a scope, a long barrel
        steady(sh, w);
        sh.melee = w.melee();
        sh.aimed = m.aimed();
        sh.part = a.part();
        sh.lightLevel = lit(a.target().getEyeLocation().getBlock().getLightLevel(), Accessories.beam(s.acc.get(w.tag)), a.dist(), tg != null && tg.beam > 0);   // the 114th: lamps
        sh.blind = s.blind;
        // a target on the ground lies like a crawling one: the prone +4 AC (Marek's Tactics note) and +20 within reach (Combat)
        sh.targetAc = tg != null ? tg.ac + (tg.lying() ? Rules.STANCE_AC[2] : tg.stance == 1 ? Rules.STANCE_AC[1] : 0) : 0;
        sh.targetDown = tg != null && tg.lying();
        sh.obstacles = w.melee() ? 0 : inTheWay(p, a);
        sh.huge = a.target().getWidth() > 1.4;
        sh.stance = s.stance();
        sh.senses = c.senses();
        sh.extra.put("prosthetic arm", s.dual && w == s.left ? c.leftToHit() : c.armToHit(!single));
        if (shieldUp(s) && !s.dual && (!w.twoHanded || s.oneHand && !w.needsBoth) && Data.SHIELDS.containsKey(s.shield)) {   // 05c §11: a shield too heavy for him
            int shortOf = Data.SHIELDS.get(s.shield).minStr() - me[Rules.S];
            if (shortOf > 0) sh.extra.put("shield too heavy", -20 * shortOf);
        }
        Map<String, String> fit = s.acc.get(w.tag);   // 05d §5: the sights, the bipod
        if (Accessories.night(fit)) sh.senses = Math.max(sh.senses, 2);
        if (Accessories.toHit(fit) != 0) sh.extra.put(w.melee() ? "grip" : "sight", Accessories.toHit(fit));
        if (Accessories.bipod(fit) > 0 && m.ammo() > 1 && !moved(s, p.getLocation().toBlockLocation())) sh.extra.put("bipod", Accessories.bipod(fit));   // the 112th: by its tier
        if (m.ammo() > 1 && recoilBonus(me[Rules.S], sh.minStrength, w) > 0) sh.extra.put("Strength over the minimum", recoilBonus(me[Rules.S], sh.minStrength, w));   // round 5
        if (w.melee() && !w.noGuard && tg != null && !tg.lying() && tg.gun != null && tg.gun.melee() && guardAc(tg.skill) > 0)   // 05d round 7: not a flail
            sh.extra.put("his guard", -guardAc(tg.skill));   // round 5: his blade turns blows aside
        if (signature(c, w)) sh.extra.put("Signature Weapon", 15);
        if (!w.melee() && sh.blocks > Character.MYOPIA_RANGE && c.nearSightedNow()) sh.extra.put("short sight, no glasses", -10);   // 22nd
        if (restrainToHit(c, w) != 0) sh.extra.put("restraints (Web master)", restrainToHit(c, w));
        if (shotgunAtFlyer(tg, w) != 0) sh.extra.put("a shotgun at a flyer", shotgunAtFlyer(tg, w));   // TODO 28
        if (nemesis(c, tg)) sh.extra.put("Nemesis", 15);
        if (s.fight != null && Driving.fast(tg, s.fight.round)) sh.extra.put("at speed", Driving.dodge(tg.pilot));   // the 201st: its driver
        if (tg != null && tg.surprised) sh.extra.put("caught mid-talk", TALK_SURPRISE);
        if (m.aimed()) sh.extra.put("aimed (targeting eyes, Steady, propranolol)", (int) Math.round(c.other("aimed")));
        if (c.other("to_hit") != 0) sh.extra.put(Cos.raging(c) ? "rage, Twitchy" : Laurels.edge(c) != 0 ? "Mad Morik, MacGyver, Twitchy" : "Twitchy", (int) Math.round(c.other("to_hit")));   // the trait as a gene (03c §8); a rage
        int gasHit = c.gasPenalty()[1];
        if (gasHit != 0) sh.extra.put(c.gasHere() != null ? c.gasHere().name() : "riot gas", gasHit);   // smoke −10, riot gas −20 (03b §3c)
        Laurels.toHit(p, s, c, sh.extra);
        Feats.toHit(s, c, w, single, m.aimed(), a.part() != null && a.part() != Rules.Part.TORSO, tg, sh);   // TODO 59
        if (smart(s, w)) sh.extra.put("a smart weapon, by your Computer Science", Hack.tuned(c));   // the 214th
        veil(pl.zones, p.getEyeLocation(), a.target().getEyeLocation(), sh, w.melee());
        BeastGifts.echo(c, a.dist(), sh);   // TODO 272
        sh.movePenalty = pen;
        sh.range = reach(s, c, w);
        Cos.CosWeapon cw = cosW(s, w);
        if (cw != null && cw.toHit() != 0) sh.extra.put(cw.name(), cw.toHit());   // TODO 98
        Production.Design ld = s.own ? loaded(s, w) : null;
        if (ld != null && ld.hit != 0) sh.extra.put("guided round", ld.hit);   // TODO 108: the seeker in the round
        return sh;
    }

    /**
     * A hiding cloud on the line of fire (the Trhač's pollen, smoke, the acid fog; Zones#veil): its to-hit on a ranged shot, under the
     * cloud's name. The shooter's own smoke around his eyes is the same cover seen from the other side, so the worst counts, once.
     */
    static void veil(Zones zones, Location from, Location to, Combat.Shot sh, boolean melee) {
        if (melee || zones == null) return;
        Zones.Zone z = zones.veil(from, to);
        if (z == null) return;
        int v = Rules.OBSCURES.get(z.gas) * z.strength;
        for (String g : Rules.OBSCURES.keySet()) {
            Integer own = sh.extra.remove(g);
            if (own != null) v = Math.min(v, own);
        }
        sh.extra.put(z.gas, v);
    }

    /** Fallout 2: −10 for each creature in the line of fire (players count: a friend in the way is in the way). */
    private int inTheWay(Player p, Aim a) {
        Location eye = p.getEyeLocation();
        Vector to = a.target().getEyeLocation().toVector().subtract(eye.toVector());
        double len = to.length();
        if (len < 1e-6) return 0;
        Vector dir = to.clone().normalize();
        int n = 0;
        for (Entity e : p.getWorld().getNearbyEntities(eye.clone().add(to.clone().multiply(0.5)), len / 2 + 1, len / 2 + 1, len / 2 + 1)) {
            if (e.equals(p) || e.equals(a.target()) || !(e instanceof LivingEntity le) || le.isDead() || Anomalies.figure(e) || sameRide(p, e)) continue;
            RayTraceResult hit = e.getBoundingBox().rayTrace(eye.toVector(), dir, len - 0.3);
            if (hit == null) continue;
            State ps = states.get(p.getUniqueId());   // TODO 28: behind the wheeled drone, its cover (−30) instead of one in the way
            Target o = ps == null ? null : ps.targets.get(e.getUniqueId());
            n += inTheWayOf(o);
        }
        return n;
    }

    /** TODO 82: what he rides, or who rides with him, is not in his way (his ride's cover is its own term). */
    boolean sameRide(Player p, Entity e) {
        State s = states.get(p.getUniqueId());
        if (s == null || s.seat == null) return false;
        if (e.getUniqueId().equals(s.seat.on)) return true;
        State o = e instanceof Player q ? states.get(q.getUniqueId()) : null;
        return o != null && o.seat != null && o.seat.on.equals(s.seat.on);
    }

    /** TODO 28 (05d §2: *"against them: shotguns +20 to hit a flying drone"*) [mine, EXAMPLE]: a 12-gauge at a flyer. */
    static int shotgunAtFlyer(Target tg, Weapon w) { return tg != null && tg.flying() && w.ammoKind.startsWith("12 ga") ? 20 : 0; }

    /** TODO 28 (05d §2: nets against drones) [mine]: a net over a flyer fouls its rotors: it falls and smashes. True when it did. */
    static boolean netDowns(Target tg) {
        if (!tg.flying() || tg.entangled < 2) return false;
        tg.dead = true;
        tg.hp = 0;
        return true;
    }

    /** One in the line of fire counts 1 (F2's −10); the wheeled drone its cover / 10 (TODO 28, 05d §2: *"behind it −30 to be hit"*). */
    static int inTheWayOf(Target o) { return o != null && (o.wheels != null || o.prize != null) ? Wheels.inTheWay(o) : o != null && !o.dead && o.drone != null && o.drone.cover() > 0 ? o.drone.cover() / 10 : 1; }

    /** A burst's lines through the world (TODO 42): the bodies met, by index into {@code bodies} (0 = the target): {centre, left, right}. */
    record SprayLines(List<LivingEntity> bodies, int[][] lines) {}

    /**
     * The lines of a burst from {@code eye} at {@code target}, out to the weapon's range or the first block (Fallout 2's `_compute_spray`,
     * its hexes as blocks): the centre line through the target's middle and on; the two side lines toward the points a block either side
     * of the centre point, which is the target, or 3 blocks out along the line when he is within 3 (F2's `centerTile`). On each line the
     * living bodies its ray passes, nearest first; {@code counts} keeps those of the fight (a mirage's figures are never met).
     */
    static SprayLines sprayLines(Location eye, LivingEntity target, int range, Entity shooter, java.util.function.Predicate<LivingEntity> counts) {
        org.bukkit.World w = eye.getWorld();
        Vector from = eye.toVector();
        Vector mid = target.getLocation().add(0, target.getHeight() / 2, 0).toVector();
        Vector dir = mid.clone().subtract(from);
        double dist = dir.length();
        dir = dist < 1e-6 ? eye.getDirection().clone().normalize() : dir.multiply(1 / dist);
        Vector centre = dist <= 3 ? from.clone().add(dir.clone().multiply(3)) : mid;
        Vector side = new Vector(-dir.getZ(), 0, dir.getX());
        side = side.lengthSquared() < 1e-9 ? new Vector(1, 0, 0) : side.normalize();
        List<LivingEntity> bodies = new ArrayList<>(List.of(target));
        int[] c = sprayLine(w, from, dir, range, shooter, counts, bodies);
        int[] l = sprayLine(w, from, centre.clone().add(side).subtract(from).normalize(), range, shooter, counts, bodies);
        int[] r = sprayLine(w, from, centre.clone().subtract(side).subtract(from).normalize(), range, shooter, counts, bodies);
        return new SprayLines(bodies, new int[][]{c, l, r});
    }

    private static int[] sprayLine(org.bukkit.World w, Vector from, Vector dir, double range, Entity shooter, java.util.function.Predicate<LivingEntity> counts,
                                   List<LivingEntity> bodies) {
        Location start = new Location(w, from.getX(), from.getY(), from.getZ());
        RayTraceResult wall = w.rayTraceBlocks(start, dir, range, FluidCollisionMode.NEVER, true);
        double stop = wall != null ? wall.getHitPosition().distance(from) : range;
        Location c = start.clone().add(dir.clone().multiply(stop / 2));
        List<Map.Entry<LivingEntity, Double>> met = new ArrayList<>();
        for (Entity e : w.getNearbyEntities(c, stop / 2 + 1, stop / 2 + 1, stop / 2 + 1)) {
            if (e.equals(shooter) || !(e instanceof LivingEntity le) || le.isDead() || Anomalies.figure(e) || !counts.test(le)) continue;
            RayTraceResult hit = e.getBoundingBox().rayTrace(from, dir, stop);
            if (hit != null) met.add(Map.entry(le, hit.getHitPosition().distance(from)));
        }
        met.sort(Map.Entry.comparingByValue());
        int[] idx = new int[met.size()];
        for (int i = 0; i < idx.length; i++) {
            int k = bodies.indexOf(met.get(i).getKey());
            if (k < 0) { bodies.add(met.get(i).getKey()); k = bodies.size() - 1; }
            idx[i] = k;
        }
        return idx;
    }

    /**
     * Where a missed single shot ends (TODO 87, {@link Combat#strayHit}): along the burst's centre line, to the gun's range or the first
     * block, the bodies of the fight it passes (the dead too: a body still stops a bullet), the missed target skipped; {@code chanceAt}
     * is the shooter's to-hit at a body. Returns the body struck, or null.
     */
    LivingEntity strayShot(Location eye, LivingEntity target, Entity shooter, Weapon w, State s, java.util.function.ToIntFunction<LivingEntity> chanceAt) {
        SprayLines sl = sprayLines(eye, target, w.range, shooter, x -> x instanceof Player q ? stands(q) : s.targets.containsKey(x.getUniqueId()));
        int n = sl.bodies().size();
        int[] chance = new int[n];
        boolean[] dead = new boolean[n];
        for (int k : sl.lines()[0]) {
            if (k == 0) continue;
            LivingEntity x = sl.bodies().get(k);
            Target o = x instanceof Player ? null : s.targets.get(x.getUniqueId());
            dead[k] = o != null && o.dead;
            if (!dead[k]) chance[k] = chanceAt.applyAsInt(x);
        }
        int k = Combat.strayHit(sl.lines()[0], 0, chance, dead, d100);
        return k < 0 ? null : sl.bodies().get(k);
    }

    /**
     * Rounds that strike one on the line who was not the one aimed at (TODO 42's spray, TODO 87's missed shot), no crit (F2): a player by
     * the body's area through his armour ({@link #roundsOnPlayer}; he is told {@code toThem}), an enemy through his DT and DR, a dead one
     * only stops them. A shot of the party's counts as the party's; an enemy's on his own side does not ({@code party} false). Appends
     * " It catches ...", returns the damage.
     */
    /** The 147th (Marek 12-20: *"smart mines and other smart weapons should never do any friendly fire. That should be their main
     *  advantage."*): who a smart weapon's blast spares while it resolves: 0 none, {@link #PARTY} the party and its allies, {@link #FOES}
     *  the enemies' own side. */
    int spare;
    static final int PARTY = 1, FOES = 2;

    /** Whether this body is spared by the smart weapon resolving now ({@link #spare}). */
    boolean spared(LivingEntity x, State s) {
        Target o = x instanceof Player ? null : s.targets.get(x.getUniqueId());
        return spare == PARTY ? x instanceof Player || o != null && o.ally : spare == FOES && o != null && !o.ally;
    }

    /** A weapon with a mind of its own by its name: smart, guided, networked, autonomous (the 147th). */
    static boolean smartName(String n) {
        String l = n == null ? "" : n.toLowerCase(Locale.ROOT);
        return l.startsWith("smart ") || l.contains("guided") || l.startsWith("networked ") || l.startsWith("autonomous ");
    }

    /** The 147th: is the party's shot smart: a smart or guided gun, a guided round loaded, a smart sight fitted? */
    boolean smart(State s, Weapon w) {
        if (w == null) return false;
        if (smartName(w.name)) return true;
        Production.Design ld = s.own ? loaded(s, w) : null;
        if (ld != null && ld.needs.equals("guided launcher")) return true;
        Map<String, String> fit = s.acc.get(w.tag);
        return fit != null && (fit.containsValue("Smart scope") || fit.containsValue("Fire-control sight"));
    }

    int catches(LivingEntity x, State s, String toThem, Location from, Weapon w, int rounds, double cf, double dmgMod, double pen, boolean party,
                StringBuilder log) {
        int was = spare;   // the 147th: a smart weapon's stray or burst never strikes its own side
        spare = (party ? smart(s, w) : smartName(w == null ? null : w.name)) ? (party ? PARTY : FOES) : 0;
        try {
            if (spare != 0 && spared(x, s)) { log.append(" It passes a friend by: a smart weapon holds its fire."); return 0; }
        } finally { spare = was; }
        if (x instanceof Player q) {
            State qs = states.get(q.getUniqueId());
            if (qs == null) return 0;
            StringBuilder ql = new StringBuilder(toThem);
            int d = roundsOnPlayer(q, qs, pl.character(q), from, w, rounds, cf, null, false, 0, ql);
            Log.send(q, Component.text(ql.toString(), NamedTextColor.RED));
            log.append(" It catches ").append(q.getName()).append(": ").append(rounds).append(" round(s), ").append(d).append(" HP.");
            return d;
        }
        Target o = s.targets.get(x.getUniqueId());
        if (o == null) return 0;
        if (o.dead) { log.append(" It buries itself in ").append(o.name).append("'s body."); return 0; }
        Combat.CritEffects none = Combat.critEffects(Rules.Part.TORSO, 0, new int[]{5, 5, 5, 5, 5, 5, 5});
        int d = 0;
        for (int k = 0; k < rounds; k++) {
            Rules.Part at = lands(o, x, from, rnd);   // TODO 34: an unaimed round, where it lands
            double raw = Math.max(1, (w.minDmg + rnd.nextInt(w.maxDmg - w.minDmg + 1)) * cf);
            if (o.ally) { raw = Ground.take(s.fight, x.getLocation(), from, at, o.stance, raw, pen, o.name, log); if (raw < 0.5) continue; }   // TODO 280
            d += Combat.damage(raw, 1, dmgMod, pen, o.dtAt(at), o.drAt(at), false);
        }
        boolean touched = o.touched, byParty = o.byParty;
        log.append(" It catches ").append(o.name).append(": ").append(rounds).append(" round(s), ").append(d).append(" HP.");
        hurt(x, o, d, none, false, 0, log);
        if (!party) { o.touched = touched; o.byParty = byParty; }
        return d;
    }

    /** What a weapon's crit is to a heart (03b §3c): a blunt one's or a fist's highest to the chest, an electric one's any; a machine has none. */
    static String blow(Target t, Weapon w) { return w == null || t != null && t.machine ? "" : w.damageType.equals("Electrical") ? "electric" : w.blunt ? "blunt" : ""; }

    /** Where a round at a player lands when nobody aimed it: by his body's area seen from there (04d §1). */
    Rules.Part landsOn(Player p, State s, Location from) {
        return Rules.strikePart(Rules.bearing(s.faceYaw, p.getLocation().getX(), p.getLocation().getZ(), from.getX(), from.getZ()), false, false, 1, s.stance(), rnd.nextDouble());
    }

    /**
     * Rounds of an enemy's gun on a player (TODO 42, and TODO 31's unaimed shots): each lands by the body's area seen from {@code from}, goes
     * through the pavise, the shield and the piece over its part and wears them; an arc and a stun gun's shock through the Isolation; then
     * the whole as one hit (HP, Pain, the crit's effects once, knockback by the whole: F2 sums a burst's). Appends what each round did,
     * from " on your ..." on, and returns the damage.
     */
    int roundsOnPlayer(Player p, State s, Character c, Location from, Weapon w, int rounds, double cf, Rules.Part struck, boolean crit, int deg, StringBuilder log) {
        Combat.CritEffects fx = Combat.critEffects(struck == null ? Rules.Part.TORSO : struck, deg, c.attrs(false), Genes.frame(c), blow(null, w));   // once a burst: its first round's part
        double phi = Rules.bearing(s.faceYaw, p.getLocation().getX(), p.getLocation().getZ(), from.getX(), from.getZ());
        boolean arc = w.damageType.equals("Electrical");   // 05d round 5: his armour's Isolation stops it, not its plates
        String kind = arc ? "Isolation" : "Normal";
        boolean bullet = w.skill.equals("Guns") || w.skill.equals("Energy Weapons");
        int total = 0, elec = 0, bare = 0;
        Rules.Part first = null;   // {@code struck}: the part he aimed at, or where the first round lands ({@link #landsOn}); null: drawn here
        List<String> each = new ArrayList<>();
        Set<String> notes = new LinkedHashSet<>();   // the shield, the wall, the wear: each said once
        for (int i = 0; i < rounds; i++) {
            Rules.Part hitAt = i == 0 && struck != null ? struck : Rules.strikePart(phi, false, false, 1, s.stance(), rnd.nextDouble());   // crouched: his legs hidden from the front
            double mult = Combat.critMultiplier(hitAt, deg);
            if (first == null) first = hitAt;
            double base = (w.minDmg + rnd.nextInt(w.maxDmg - w.minDmg + 1)) * cf;
            StringBuilder held = new StringBuilder();   // 05c §11: his shield, if it covers this side
            double raw = base * Math.max(1, mult) * (1 + w.ammoDamage);
            if (!arc) raw = Ground.take(s.fight, p.getLocation(), from, hitAt, s.stance(), raw, w.ammoPenetration, "", held);   // TODO 280: the base's wall he stands behind
            if (!arc) raw = wallTake(p, from, raw, w.ammoPenetration, bullet, held);   // 05c §11: a pavise set down in front of him first
            if (!arc) raw = shieldTake(p, s, c, from, raw, w.ammoPenetration, bullet, held);
            int dmg = Combat.damage(raw, 1, 0, w.ammoPenetration, c.dtAt(hitAt, kind) + Feats.roots(c, s, p.getLocation()), c.drAt(hitAt, kind), Combat.through(hitAt, deg));
            if (arc) elec += dmg;
            if (w.shockMax > 0) {   // a stun weapon's shock (round 3), through the Isolation
                int zap = Combat.damage(w.shockMin + rnd.nextInt(w.shockMax - w.shockMin + 1), 1, 0, 0, c.dtAt(hitAt, "Isolation"), c.drAt(hitAt, "Isolation"), false);
                dmg += zap;
                elec += zap;
            }
            if (s.fight != null && s.fight.field != null && Research.plated(c, hitAt)) bare += arc ? dmg : Combat.damage(raw, 1, 0, w.ammoPenetration, 0, 0, true);   // TODO 21
            else bare += dmg;
            String wear = c.wearArmour(hitAt, (int) Math.round(raw));
            if (!wear.isEmpty()) Items.writeArmour(p, c);
            if (rounds > 1) wear += c.wearOnHit(hitAt, dmg, crit && i == 0);   // the clothes of each part struck (one round: hitPlayer's own)
            if (!held.isEmpty()) notes.add(held.toString());
            if (!wear.isEmpty()) notes.add(wear);
            each.add(hitAt.label + " " + dmg);
            total += dmg;
        }
        if (first == null) return 0;
        Research.plate(c, bare, total);
        if (rounds == 1) log.append(" on your ").append(first.label).append(", ").append(total).append(" HP (");
        else log.append(" ").append(rounds).append(" rounds, ").append(total).append(" HP: ").append(String.join(", ", each)).append(" (");
        log.append(w.minDmg).append("-").append(w.maxDmg).append(rounds > 1 ? " a round, " : ", ").append(w.ammo).append("; your DT ").append(c.dtAt(first, "Normal"))
                .append(", DR ").append(Math.round(c.drAt(first, "Normal") * 100)).append(" %")
                .append(c.armourAt(first) == null ? ", no armour" : ", " + c.armourAt(first).set()).append(rounds > 1 ? " on the " + first.label : "").append(").");
        notes.forEach(log::append);
        if (!fx.names().isEmpty()) log.append(" The crit: ").append(String.join(", ", fx.names())).append(".");
        if (elec > 0) log.append(shockPlayer(p, s, c, elec, wet(p)));   // 05d round 5
        p.playSound(p.getLocation(), org.bukkit.Sound.ENTITY_PLAYER_HURT, 1f, 1f);
        hitPlayer(p, s, c, from, total, fx, crit, deg, log, "gunshot", rounds == 1 ? first : null);
        if (crit) Narrator.crit(p.getLocation(), first, fx, c.female, p);   // he hears "you..."
        return total;
    }

    /** TODO 77: the bats a shot, a burst, a spray or a blow fells in a cloud: one each hit that did harm (the rest of its damage spent). */
    static int cloudHits(List<Integer> each) { return (int) each.stream().filter(d -> d > 0).count(); }

    /** TODO 77: a blast's damage that fells one bat of a cloud (a fragment a bat) [mine, EXAMPLE]. */
    static final int BLAST_PER_BAT = 5;

    /**
     * TODO 77, A CLOUD OF BATS hit (Marek 12-04: *"possible to fight with normal weapons, just ineffectively"*): {@code n} bats fall, each
     * its {@link Bats#MEAT_KG} of meat on the floor; the cloud thins (fewer bites, {@link Raiders#cloudBites}); the last one fallen, it
     * breaks up and its fallen lie there as one body to butcher.
     */
    void fell(Target t, int n, StringBuilder log) {
        t.touched = true; t.byParty = true;
        int k = Math.max(0, Math.min(n, t.hp));
        t.hp -= k;
        t.fallen += k;
        t.meatKg = t.fallen * Bats.MEAT_KG;
        log.append(" ").append(k == 1 ? "A bat falls" : k + " bats fall").append(" (").append(Math.max(0, t.hp)).append(" left in the cloud).");
        if (t.hp <= 0) { t.dead = true; log.append(" THE CLOUD BREAKS UP: the last bats scatter into the dark."); }
    }

    /** Damage, the crit's effects and the wound on a target dummy; its name shows the state. */
    void hurt(LivingEntity e, Target t, int dmg, Combat.CritEffects fx, boolean crit, int deg, StringBuilder log) {
        if (t.cloud) { fell(t, dmg, log); label(e, t); return; }   // TODO 77: no blood, no crit: a bat each
        if (t.wheels != null) {   // TODO 82: a vehicle's body, or the animal under a saddle
            for (State x : states.values()) if (x.fight != null && x.fight.targets.get(e.getUniqueId()) == t) { log.append(" ").append(t.name).append(": ").append(wheels.harm(x.fight, e.getUniqueId(), dmg)).append("."); return; }
            return;
        }
        t.touched = true; t.byParty = true;   // a danger's own hit puts both back (Raiders.cross)
        if (dmg > 0) t.hurtSinceTurn = true;   // TODO 26
        if (t.prize != null) {   // the 202nd: its driver turns its hard side to it
            int left = Driving.taken(t, dmg);
            if (left != dmg) { log.append(" Its driver makes ").append(left).append(" of it."); dmg = left; }
        }
        t.hp -= dmg;
        if (fx.knockedDown()) t.down = true;
        if (fx.knockedOut() && !t.machine) { t.out = true; t.outRounds = 1; }   // TODO 28: a machine is not knocked out
        if (fx.blinded()) t.blind = true;
        if (fx.crippledArm()) t.armCrippled = true;
        if (fx.crippledLeg()) t.legCrippled = true;
        if (t.machine) {   // TODO 28: no blood, no heart; wrecked at 0 HP
            if (fx.dies() || t.hp <= 0) { t.dead = true; log.append(" WRECKED."); }
            else if (t.prize != null) log.append(Driving.struck(t, dmg, roundOf(t)));   // the 201st: does its driver hold it
            label(e, t);
            Sfx.at(e.getLocation(), t.dead ? "robot.wreck" : "robot.hurt");
            return;
        }
        if (crit && dmg > 0) {   // a crit of normal damage opens a wound (the workbook's Blood note); strong from degree 4 or a cripple [mine]
            boolean strong = deg >= 4 || fx.crippledArm() || fx.crippledLeg();
            double before = t.bleeding;
            t.bleeding = Rules.bleedingPerRound(t.bleeding, strong);
            log.append(" He bleeds ").append(Txt.f(t.bleeding)).append(" Blood a round").append(before > 0 ? " (was " + Txt.f(before) + ")" : "").append(".");
        }
        if (fx.dies() || fx.heartStops() || t.hp < -t.a[Rules.E]) {   // a raider has no clinical death: a stopped heart ends him (03b §3c)
            t.dead = true;
            log.append(fx.dies() ? " Killed outright." : fx.heartStops() ? " His heart stops (" + fx.heart() + ")." : " Dead (below −" + t.a[Rules.E] + " HP, his −Endurance).");
        } else if (t.dying()) log.append(" Dying (0 to −").append(t.a[Rules.E]).append(" HP).");
        label(e, t);
        // the raiders are men (Fallout 2's HMXXXX sounds)
        if (!t.dead && !t.dying() && (fx.knockedDown() || fx.knockedOut())) Sfx.fall(e.getLocation(), "down.male", false);
        else Sfx.at(e.getLocation(), t.dead ? "death.male" : t.dying() ? "dying.male" : "hurt.male");
    }

    void label(LivingEntity e, Target t) {
        e.customName(Component.text(t.label(), t.dead ? NamedTextColor.DARK_GRAY : t.dying() ? NamedTextColor.GOLD : t.ally ? NamedTextColor.GREEN
                : t.talking ? NamedTextColor.YELLOW : NamedTextColor.RED));
        if (t.dead) {
            if (t.worn != null && !t.worn.isEmpty()) cosmetic(() -> e.getEquipment().clear());   // TODO 93: his pieces are the search's, none dropped
            e.setInvulnerable(false);
            e.setHealth(0);
        }
    }

    /** Fallout 2's knockback (melee, unarmed, explosions): the target slides back while the blocks behind him are free. */
    void knockback(Location from, LivingEntity e, int blocks, StringBuilder log) {
        Sfx.fall(e.getLocation(), "knockback", e instanceof Player pk && pl.character(pk).female);
        Vector dir = e.getLocation().toVector().subtract(from.toVector()).setY(0);
        if (dir.lengthSquared() < 1e-6) return;
        int moved = slide(e, dir, blocks);
        if (moved > 0) log.append(" ").append(name(e)).append(" knocked back ").append(moved).append(" block(s).");
    }

    /** He goes that way so many blocks while they are free; how many he went. */
    int slide(LivingEntity e, Vector dir, int blocks) {
        dir.normalize();
        Location to = e.getLocation();
        int moved = 0;
        for (int i = 0; i < blocks; i++) {
            Location n = to.clone().add(dir);
            if (!n.getBlock().isPassable() || !n.clone().add(0, 1, 0).getBlock().isPassable()) break;
            to = n;
            moved++;
        }
        if (moved > 0) e.teleport(to);
        return moved;
    }

    /** TODO 84: an anomaly throws him away from its middle (from the very middle, backwards): the knockback, and his step starts where he lands. */
    void thrown(Player p, Location from, int blocks) {
        Location at = p.getLocation();
        if (at.toVector().subtract(from.toVector()).setY(0).lengthSquared() < 1e-6) from = at.clone().add(at.getDirection().setY(0).lengthSquared() < 1e-6 ? new Vector(1, 0, 0) : at.getDirection().setY(0));
        knockback(from, p, blocks, new StringBuilder());
        State s = state(p);
        if (s != null) anchor(p, s);
    }

    /** TODO 84: the radio ghost drinks a shot out of every loaded fusion gun of his; which, or "". */
    String drains(State s) {
        List<String> l = new ArrayList<>();
        for (Map.Entry<String, Integer> e : new ArrayList<>(s.ammo.entrySet())) {
            Weapon w = weapon(e.getKey());
            if (w == null || e.getValue() <= 0 || !fusion(w) || !s.source.containsKey(w.tag)) continue;
            s.ammo.put(w.tag, e.getValue() - 1);
            s.used.merge(s.load.getOrDefault(w.tag, w.ammoKind), drawOf(w), Integer::sum);
            l.add("the " + w.name);
        }
        return String.join(" and ", l);
    }

    double health(State s, Weapon w) { return s.health.getOrDefault(w.kept, w.maxHealth); }

    /** The condition, 0 to 1 (FNV: item health / its maximum). */
    double cond(State s, Weapon w) { return health(s, w) / w.maxHealth; }

    /** RULED 12-04 (4): the weapon's quality, ×1 or more (assembled from better parts: its damage a little more). */
    static double quality(State s, Weapon w) { return s == null || w == null ? 1 : s.quality.getOrDefault(w.tag, 1.0) * (Makes.is(s.acc.get(w.tag), Makes.KEEN) ? Makes.KEEN_DAMAGE : 1); }   // TODO 52: a keen make

    /** Can this raider still fight? Not dead, not dying, a gun that is neither destroyed nor broken (knocked out he comes to). */
    static boolean canFight(Target t) { return !t.dead && !t.dying() && !t.broken && !Combat.broken(t.gunHealth); }

    /**
     * Marek 11-14: *"Just I would end the combat when enemies cannot fight."* (Fallout 2 ends it when nobody outside the player's
     * side is left in it, `_combat_should_end`): when no raider can fight, the fight is over and the demo ends 2 s later.
     * @return true when it is over
     */
    boolean checkOver(Player p, State s, Character c) {
        if (s.env) return false;
        Fight f = s.fight;
        if (f.over) return true;
        Jammer.sweep(this, f);   // TODO 28, 91: the links now (a jammer, an operator down)
        Motors.crewless(this, f);   // the 200th: their vehicle with nobody left to drive it
        for (Target t : f.targets.values()) if (!t.outOfIt() && !t.ally && !neutral(f, t)) return false;
        f.over = true;
        drones.spot(f);   // TODO 28: the spotters' glow off
        for (Target t : f.targets.values()) giveBack(t);   // TODO 77: what the eagle-owl snatched, back from its talons
        List<Player> ps = players(f);
        if (!ps.contains(p)) ps.add(p);
        List<String> why = new ArrayList<>();
        for (Target t : f.targets.values()) if (t.wheels == null && (!t.ally || t.outOfIt()))
            why.add(t.name + ": " + (t.escaped ? "got away" : t.dead ? "dead" : t.dying() ? "dying" : t.asleep ? "asleep" : t.gaveUp ? "gave up" : t.out ? "knocked out"
                    : t.entangled == 2 ? "in the net" : t.broken ? "gun destroyed" : "gun broken"));
        boolean alive = false;
        for (Target t : f.targets.values()) if (!t.dead && !t.escaped && !t.ally) alive = true;
        String text = "The fight is over: " + (f.them.equals("the raiders") ? "no raider" : "no enemy") + " can fight (" + String.join("; ", why) + "). Round " + f.round + "."
                + (alive && f.field != null ? " The living ones surrender: on the field take them alive, or finish them." : "");
        for (Player q : ps) {
            State sq = states.get(q.getUniqueId());
            if (sq != null) { sq.enemyTurn = true; sq.over = true; }   // freezes the controls until the end
            Sfx.to(q, "combat.end");
            Log.send(q, Component.text(text, NamedTextColor.GREEN));
        }
        for (String m : Hack.afterFight(f)) tell(f, m, NamedTextColor.GREEN);   // TODO 230: before the field's bodies are counted
        settle(f, false);
        if (f.field != null) for (String m : Motors.won(pl.production, f, Travel.map == null || Double.isNaN(Travel.pi) ? null : new double[]{Travel.pi, Travel.pj})) { tell(f, m + ".", NamedTextColor.GREEN); pl.production.save(); }   // the 200th
        for (String m : Taming.afterFight(pl.base, f)) tell(f, m, NamedTextColor.GREEN);   // 12-08 (8): the tamed go to the base
        for (Target t : f.targets.values()) if (Risen.is(t) && t.beastOf != null) {   // TODO 47: the second death is the last; the wounds stay
            Player m = pl.getServer().getPlayer(t.beastOf);
            if (m == null) continue;
            if (t.dead) { Risen.lose(pl.character(m), t.beastId); tell(f, t.name + " is dead for good.", NamedTextColor.GRAY); }
            else for (Risen.One o : pl.character(m).risen) if (o.id.equals(t.beastId)) o.hp = Math.max(1, t.hp);
        } else if (Programs.is(t)) {   // TODO 230: his own robot
            String news = f.demo ? null : Programs.after(pl.roster == null ? null : pl.roster.pop, f, t);
            if (news != null) tell(f, news, t.dead ? NamedTextColor.GRAY : NamedTextColor.GREEN);
            if (pl.roster != null && !f.demo) pl.roster.save();
        } else if (t.beastOf != null && (t.dead || t.dying()) && Training.byId(pl.production, t.beastId) != null) {   // 12-08 (8), the 200th: a trained animal fallen
            String kept = f.demo || t.dead ? null : Vet.kept(pl, t, ps);   // TODO 64: the best medic who stands on the field after it
            if (kept == null) Training.fell(pl.production, pl.base, t.beastId);
            tell(f, kept != null ? kept : t.name + " fell in the fight: it is gone.", kept != null ? NamedTextColor.GREEN : NamedTextColor.GRAY);
        } else if (t.beastOf != null && !f.demo) {   // the 201st: what it lived through teaches it
            Player m = pl.getServer().getPlayer(t.beastOf);
            Vet.after(Training.byId(pl.production, t.beastId), t);
            String news = m == null ? null : Training.lived(pl.production, Training.byId(pl.production, t.beastId), pl.character(m).skill("Biology"));
            if (news != null) tell(f, news, NamedTextColor.GREEN);
        }
        for (Player q : ps) { State sq = states.get(q.getUniqueId()); if (sq != null) show(q, sq, pl.character(q), "the fight is over"); }
        pl.getServer().getScheduler().runTaskLater(pl, () -> {
            for (Player q : ps) if (inBattle(q) && states.get(q.getUniqueId()).fight == f) stop(q);
        }, 40L);
        return true;
    }

    /**
     * /sheet repair: a weapon repair kit on the weapon in hand (FNV: +10 to +30 % condition by the repair skill; Mr. Fixit x2).
     * Our repair skill for a gun is Crafting (the workbook: *"crafting of non-electric and mostly simple items ... some weapons"*;
     * Engineering for electric ones). In battle it costs 4 AP [EXAMPLE: FNV is real-time].
     */
    String repair(Player p, Character c) {
        State s = states.get(p.getUniqueId());
        if (s == null) return "the demo's weapons exist only in the battle demo (/sheet battle)";
        if (s.enemyTurn) return "the raiders' turn: wait";
        Weapon w = heldWeapon(p);
        if (w == null) return "take the weapon to repair in hand";
        if (s.broken.contains(w.kept)) return "the " + w.name + " is destroyed: nothing to repair";
        if (s.kits <= 0) return "no weapon repair kit left";
        double before = cond(s, w) * 100;
        if (before >= 100 - 1e-9) return "the " + w.name + " is in perfect condition";
        if (!pay(p, s, c, 4, "the repair kit")) return "not enough AP for the repair kit (4)";
        double skill = c.skill("Crafting");
        boolean fixit = c.perks.stream().anyMatch(f -> f.name().equals("Mr. Fixit"));
        double after = Combat.kitRepair(before, skill, fixit);
        s.health.put(w.kept, after / 100 * w.maxHealth);
        s.kits--;
        Sfx.at(p.getLocation(), "repair");
        show(p, s, c, "repaired: " + Math.round(before) + " → " + Math.round(after) + " %");
        return "Weapon repair kit (4 AP): the " + w.name + " " + Math.round(before) + " % → " + Math.round(after) + " % (Crafting " + Math.round(skill)
                + (fixit ? ", Mr. Fixit x2" : "") + "); " + s.kits + " kit(s) left";
    }

    /** Jinxed: anyone in the battle with the trait makes everyone's misses fumble half the time (Fallout 2). */
    boolean jinxed(Character c) { return c.has("Jinxed"); }

    /** The weapon in the player's main hand, or null. */
    Weapon heldWeapon(Player p) { return weapon(id(p.getInventory().getItemInMainHand())); }

    /**
     * His free hands for the reflex (04d §1, TODO 29): {left, right}. A hand is free when it holds nothing: the main hand empty, the
     * off hand empty with no shield held (one set down frees it) and no two-handed weapon; a crippled arm is one free hand fewer, the
     * off hand's first [mine: the state does not say which arm].
     */
    boolean[] freeHands(Player p, State s) {
        Weapon held = heldWeapon(p);
        boolean main = p.getInventory().getItemInMainHand().getType().isAir();
        boolean off = p.getInventory().getItemInOffHand().getType().isAir() && s.left == null && !shieldUp(s) && !handsFull(s, held);
        if (s.armCrippled) { if (off) off = false; else main = false; }
        boolean rightMain = true;
        try { rightMain = p.getMainHand() != org.bukkit.inventory.MainHand.LEFT; } catch (RuntimeException ignored) { }
        return rightMain ? new boolean[]{off, main} : new boolean[]{main, off};
    }

    /** The player died in the demo: the battle ends and the character is given back as it began (a demo death is not kept). */
    void died(Player p, State s, Character c, boolean outright) {
        Sfx.at(p.getLocation(), Sfx.body(outright || c.dead ? "death" : "dying", c.female));
        if (!outright && !c.dead) Sfx.to(p, "heart.stop");
        if (s.env) {
            Log.send(p, Component.text((c.dead ? "DEAD." : "CLINICAL DEATH" + (c.arrestCause.isEmpty() ? "" : " (" + c.arrestCause + ")") + ": " + clinical(c)), NamedTextColor.DARK_RED));
            stop(p);
            return;
        }
        s.fight.died.add(p.getUniqueId());
        for (Player q : players(s.fight)) if (q != p) Achievements.remind(pl, q, "ally-down");   // TODO 102 (20th): We Simply Want Revenge
        if (players(s.fight).size() <= 1) {
            if (s.fight.task != null) { s.fight.task.cancel(); s.fight.task = null; }
            s.fight.pending.clear();
        }
        Log.send(p, Component.text((outright ? "FINAL DEATH: killed outright (the head or most of the body destroyed)."
                : (c.arrestCause.isEmpty() ? "CLINICAL DEATH (below −" + c.attrs(false)[Rules.E] + " HP): " : "CLINICAL DEATH (" + c.arrestCause + ", HP kept): ")
                + clinical(c))
                + (s.fight.demo ? " The demo ends; your character is restored as it began." : " The fight ends for you: it is real (your own gear): the others can still save you (part 3's revival)."), NamedTextColor.DARK_RED));
        if (s.fight.demo) {
            c.hp = s.hp0;
            c.bleeding = s.bleeding0;
            c.brokenLegs = s.legs0;
            c.survival.putAll(s.survival0);
            c.arrestAt = -1; c.arrestCause = ""; c.cprFrom = -1; c.oxygenZeroAt = -1;
        }
        stop(p);
    }

    /** What clinical death means for this template (03b §5, ACCEPTED 11-16). */
    static String clinical(Character c) {
        Data.Template t = c.tpl();
        if (t.atDeath().equals("torpor")) return "TORPOR, not death: no window while the body is whole and not burned; raise the HP above −Endurance and warm it (a revival roll with no time penalty).";
        if (t.atDeath().equals("self-mend")) return "the revenant shuts down and mends itself, 1 HP a day, waking above −Endurance with 10 % of its XP lost; a medic can speed it with a revival roll.";
        double w = c.deathWindow();
        return "the brain is harmed from " + Txt.f(5 * w) + " minutes and final death comes at ~" + Math.round(14.3 * w) + " minutes untouched, ~"
                + Math.round(33.3 * w) + " with CPR from the start (the cold doubles it). /sheet revive <Medicine> <minutes> [CPR minutes] <hands|adrenaline|defibrillator|icu>";
    }

    private String name(Entity e) {
        for (State s : states.values()) { Target t = s.targets.get(e.getUniqueId()); if (t != null) return t.name; }
        return e instanceof Player pp ? pp.getName() : who(e);
    }

    /**
     * The sheet's critical failure list (RULED 11-14) applied to the shooter: the weapon damaged lowers its condition (Marek 11-14;
     * the amount EXAMPLE), the fire only from a fire weapon (Marek 11-14; Fallout 2's flamers' row).
     */
    private void critFailure(Player p, State s, Character c, Weapon w, Combat.Failure f, StringBuilder log) {
        if (f.losesAmmo() && !w.melee() && !w.thrown) { if (s.own) s.used.merge(s.load.getOrDefault(w.tag, w.ammoKind), ammoOf(s, w) * drawOf(w), Integer::sum); s.ammo.put(w.tag, 0); log.append(" The magazine is empty."); }
        if (f.dropsWeapon() && unbreakable(s, w)) log.append(" The ").append(w.name).append(" never leaves his hand (CoS).");
        else if (f.dropsWeapon()) { Sfx.at(p.getLocation(), "weapon.drop"); s.dropped.add(w.kept); log.append(" Left click again to pick it up (2 AP)."); }
        if ((f.weaponDamaged() || f.weaponDestroyed()) && (signature(c, w) || unbreakable(s, w))) log.append(signature(c, w) ? " Your Signature Weapon takes no harm." : " It takes no harm (CoS).");
        else if (f.weaponDamaged()) {
            s.health.put(w.kept, Combat.damaged(health(s, w), w.maxHealth));
            log.append(" The ").append(w.name).append(" is damaged: condition ").append(Math.round(cond(s, w) * 100)).append(" % (a tenth of its health, EXAMPLE)")
                    .append(Combat.broken(health(s, w)) ? ", BROKEN: a repair kit (Q)." : ".");
        }
        if (f.weaponDestroyed() && !signature(c, w) && !unbreakable(s, w)) { s.broken.add(w.kept); log.append(" The " + w.name + " is destroyed."); }
        if (f.hitsRandom()) {
            List<UUID> others = new ArrayList<>(s.dummies);
            Collections.shuffle(others, rnd);
            for (UUID u : others) {
                Entity e = pl.getServer().getEntity(u);
                Target t = s.targets.get(u);
                if (e instanceof LivingEntity le && t != null && !t.dead) {
                    double[] am = ammoMods(s, w);
                    Rules.Part at = lands(t, le, p.getLocation(), rnd);   // TODO 34
                    int dmg = Combat.damage(w.minDmg + rnd.nextInt(w.maxDmg - w.minDmg + 1), 1, w.melee() ? 0 : am[0], w.melee() ? 0 : am[1], t.dtAt(at), t.drAt(at), false);
                    log.append(" It hit ").append(t.name).append(" for ").append(dmg).append(" HP.");
                    hurt(le, t, dmg, Combat.critEffects(Rules.Part.TORSO, 0, t.a), false, 0, log);
                    break;
                }
            }
        }
        if (f.hurt1d6()) { int d = 1 + rnd.nextInt(6); c.hp -= d; log.append(" You take ").append(d).append(" HP (").append(c.hp).append(" left)."); }
        if (f.hitsSelf()) {
            int base = w.minDmg + rnd.nextInt(w.maxDmg - w.minDmg + 1) + handBonus(c, c.attrs(false), w);
            double[] am = ammoMods(s, w);
            // Fallout 2: the flamer's own damage once, as fire, through HIS Fire DT and DR (`05c` §7; TODO 77: his clothes' Fire, the torso's)
            int dmg = f.onFire() ? Combat.damage(base, 1, am[0], am[1], c.dtAt(Rules.Part.TORSO, "Fire"), c.drAt(Rules.Part.TORSO, "Fire"), false)
                    : Combat.damage(base, 1, w.melee() ? 0 : am[0], w.melee() ? 0 : am[1], 0, 0, false);
            c.hp -= dmg;
            log.append(" You hit yourself for ").append(dmg).append(" HP (").append(c.hp).append(" left)");
            if (f.onFire()) log.append(", ").append(heat(c, dmg));   // the survival sheet: fire damage x3 into Hyperthermia
            log.append(".");
        }
        if (f.knockedDown()) { s.legs.clear(); s.legs.add(new Leg(2, p.getLocation().toBlockLocation())); log.append(" You fall: prone (getting up is a stance change)."); }
        if (f.crippledArm()) { s.armCrippled = true; log.append(" Your arm is crippled."); }
        if (f.onFire()) { Sfx.at(p.getLocation(), "burning"); s.burning = true; p.setVisualFire(true); log.append(" You are on fire (Fallout 2: the hit above is the harm, no burning over time)."); }
        if (f.losesTurn()) { s.ap = 0; s.apAtAnchor = 0; log.append(" Your turn is over."); }
    }

    // ------------------------------------------------------------------ rounds the environment forces (Marek 11-18, round 23)
    /** The jams on top (09c): the magnet's 1-2 of d6 while he stands in it, the Lodestone's 1 of d6 on his belt. */
    static int jamExtra(Character c) {
        int e = "magnet".equals(c.anomaly) ? 2 : 0;
        if (c.effects.stream().anyMatch(x -> x.slot().equals("artifact:Lodestone"))) e += 1;
        return e;
    }

    /** How near an enemy keeps a player in his rounds (round 11: off "if there are no enemies close") [mine, EXAMPLE]. */
    static final double ENEMY_NEAR = 30;

    /** The player's own rounds (round 11): on. */
    String roundsOn(Player p, Character c) {
        if (inBattle(p)) return "You are in rounds already.";
        startEnv(p, c, "your own rounds");
        return "Rounds ON: time stands still between them; end each from your Pip-Boy. Off again when no enemy is within " + (int) ENEMY_NEAR + " blocks.";
    }

    /** The player's own rounds (round 11): off, when no enemy that can fight is within {@link #ENEMY_NEAR} blocks and nothing hurts him. */
    String roundsOff(Player p, Character c) {
        State s = states.get(p.getUniqueId());
        if (s == null) return "You are not in rounds.";
        if (s.enemyTurn) return "The raiders' turn: wait.";
        for (UUID u : s.dummies) {
            Target t = s.targets.get(u);
            Entity e = pl.getServer().getEntity(u);
            if (t != null && !t.dead && !t.dying() && e != null && e.getWorld().equals(p.getWorld()) && e.getLocation().distance(p.getLocation()) < ENEMY_NEAR)
                return "No: " + t.name + " is " + Math.round(e.getLocation().distance(p.getLocation())) + " blocks away (get " + (int) ENEMY_NEAR + " away first).";
        }
        if (s.env && c.envHarm()) return "No: " + envWhat(c) + " still hurts you; the rounds go on until you are out of it.";
        stop(p);
        return s.env ? "Rounds OFF." : "You got away: the fight is over for you.";
    }

    /** Everyone in that world into rounds, held there for {@code why} (the Black Rain's warning; not the GMs in creative or spectator). */
    void holdAll(org.bukkit.World w, String why) {
        for (Player p : w.getPlayers()) {
            if (p.getGameMode() == org.bukkit.GameMode.CREATIVE || p.getGameMode() == org.bukkit.GameMode.SPECTATOR) continue;
            Character c = pl.character(p);
            if (c.away || c.dead) continue;
            State s = states.get(p.getUniqueId());
            if (s == null) startEnv(p, c, why);
            else if (s.env && !s.hold) { s.hold = true; s.holdWhy = why; }
        }
    }

    /** The Black Rain broke or ended: the rounds it held go on only for those it hurts. */
    void releaseHold(String why) {
        for (State s : states.values()) if (s.hold && s.holdWhy.equals(why)) s.hold = false;
    }

    /** In rounds because the air or a gas hurts him, not in a fight. */
    boolean inEnv(Player p) { State s = states.get(p.getUniqueId()); return s != null && s.env; }

    /**
     * Marek 11-18: *"battle rounds should also be active during taking damage from environment"*: when the air or a gas starts to
     * hurt a player out of a fight ({@link Character#envHarm}), the rounds begin as in a fight (AP, movement by AP, stances; time
     * stands still between them, game time only) and end when it stops. His own inventory stays; the Pip-Boy's Actions act (a
     * mask, the held breath, for AP) and end the round.
     */
    void startEnv(Player p, Character c) { startEnv(p, c, null); }

    /**
     * Rounds without danger (`09b` round 11, Marek 11-23, verbatim: *"it should be possible to turn battle mode on by player and tu turn if
     * off if there are no enemies close (player ran away)."* · the Black Rain *"should turn every player to the battle mode, so they can
     * realize it is going to rain and plan based on that."*): {@code why} keeps them until he ends them or the reason passes.
     */
    void startEnv(Player p, Character c, String why) {
        State s = new State();
        s.env = true;
        if (why != null) { s.hold = true; s.holdWhy = why; }
        s.sceneRound = pl.zones.round;
        s.ap = s.apAtAnchor = c.apMax();
        s.faceYaw = p.getLocation().getYaw();
        s.legs.add(new Leg(0, p.getLocation().toBlockLocation()));
        s.turnFrom = p.getLocation().toBlockLocation();
        s.bar = BossBar.bossBar(Component.text(""), 1f, BossBar.Color.YELLOW, BossBar.Overlay.NOTCHED_10);
        p.showBossBar(s.bar);
        states.put(p.getUniqueId(), s);
        String what = s.hold && !c.envHarm() ? s.holdWhy : envWhat(c);
        Log.send(p, Component.text("ROUNDS: " + what + ". Time stands still between the rounds: move by AP, act and END THE ROUND from your Pip-Boy.", NamedTextColor.GOLD));
        show(p, s, c, "rounds: " + what);
    }

    /** What the environment is doing to him, in a few words. */
    static String envWhat(Character c) {
        if (c.submerged) return "under water";
        if (!c.air) return "no air";
        if (c.rainExposed) return "out in the Black Rain";
        if (!c.anomaly.isEmpty() && Anomalies.KINDS.containsKey(c.anomaly)) return "in " + Anomalies.KINDS.get(c.anomaly).name();
        Rules.Gas g = c.gasHere();
        if (g != null) return g.name() + " " + Rules.roman(c.gasPower());
        if (c.holdingBreath) return "a held breath";
        return c.riotSore() ? "riot gas in the eyes" : "the air";
    }

    /** The round ends (from the Pip-Boy): the body's round, the zones count down; the next round, or out of danger the rounds end. */
    void endEnvRound(Player p) {
        State s = states.get(p.getUniqueId());
        if (s == null || !s.env) return;
        Character c = pl.character(p);
        pl.zones.apply(c, p);
        Hud.round(c, rnd);
        pl.zones.reach(++s.sceneRound);   // the scene's round: shared with everyone else in rounds
        c.minuteAcc += 0.1;
        while (c.minuteAcc >= 60) { c.minuteAcc -= 60; Hud.hour(c); }
        String body = c.takeNews();
        if (body != null) Log.send(p, Component.text("Round " + s.round + ": " + body + ".", NamedTextColor.GOLD));
        pl.zones.apply(c, p);
        if (c.dead || c.inArrest()) { died(p, s, c, false); return; }
        if (!c.envHarm() && !s.hold) { Log.send(p, Component.text("Out of danger.", NamedTextColor.GREEN)); stop(p); return; }
        newTurn(p, s, c);
    }

    /** An action from the menus during rounds costs AP; true = paid, or not in rounds. */
    boolean spend(Player p, int ap, String what) {
        State s = states.get(p.getUniqueId());
        if (s == null || ap <= 0) return true;
        Character c = pl.character(p);
        if (s.enemyTurn) { show(p, s, c, "the raiders' turn: wait"); return false; }
        if (!pay(p, s, c, ap, what)) return false;
        show(p, s, c, what + " (" + ap + " AP)");
        return true;
    }

    /**
     * A frag grenade (Fallout 2's [EXAMPLE]: 20-35 explosion, 4 AP, Strength 3, a 2-block blast): the throw rolls like a shot with
     * Grenades (a throw is ranged in F2: the distance term counts). A hit bursts on the target, who takes it as the attack (a crit
     * multiplies it); a miss lands 1 to distance / 2 blocks off in a random direction and bursts there. Everyone within 2 blocks
     * whom no block shields from the burst takes the damage, the thrower too, and is knocked back damage / 10. A critical failure
     * reads the sheet's list for a grenade [mine]: no ammo = a dud, dropped or hit himself = it bursts at his feet, a random hit =
     * it flies at someone else.
     */
    private void grenade(Player p, State s, Character c, int range, String kind) {
        try { grenade0(p, s, c, range, kind); } finally { wider = 0; }
    }

    /** TODO 52 ({@link Makes}): how much further the grenade in the air reaches (a master's wide one). */
    private int wider;

    private void grenade0(Player p, State s, Character c, int range, String kind) {
        Aim a = aim(p, range);
        LivingEntity te = a != null && a.part() != null ? a.target() : null;
        Location aimAt;
        if (te != null) aimAt = te.getLocation();
        else {
            RayTraceResult hitB = p.rayTraceBlocks(range, FluidCollisionMode.NEVER);
            if (hitB == null) { show(p, s, c, "nothing within your throw (" + range + " blocks): aim at an enemy or the ground"); return; }
            aimAt = hitB.getHitPosition().toLocation(p.getWorld());
        }
        int blocks = Math.max(1, (int) Math.round(aimAt.distance(p.getEyeLocation())));
        if (s.fight != null && s.fight.talk != null && s.ap >= 4) breakTalk(s.fight, p);
        boolean fire = kind.equals("fire");   // TODO 77: the fire bottle
        if (s.ap >= 4 && Capers.loaded(p, c, (te == null ? "a throw at the ground" : "a throw at " + who(te)) + ", " + blocks + " blocks; Grenades", (int) Math.round(skillOf(c, "Grenades")), () -> { if (inBattle(p) && !s.enemyTurn) grenade(p, s, c, range, kind); })) return;   // the 236th
        if (!pay(p, s, c, fire ? Combat.FIRE_BOTTLE_AP : 4, "the throw")) return;
        Sfx.at(p.getLocation(), "grenade.throw");
        String make = Makes.thrown(s.masters, kind);   // TODO 52: a master's own
        if (Makes.WIDE.equals(make)) wider = Makes.WIDER;
        double blast = Makes.STRONG.equals(make) ? Makes.STRONG_BLAST : 1;
        Target tg = te != null ? s.targets.get(te.getUniqueId()) : null;
        int[] me = c.attrs(false);
        Combat.Shot sh = new Combat.Shot();
        sh.skill = skillOf(c, "Grenades");
        sh.blocks = blocks;
        sh.perception = me[Rules.P];
        sh.strength = me[Rules.S];
        sh.minStrength = Feats.minStrength(c, 3);   // TODO 59
        sh.lightLevel = aimAt.getBlock().getLightLevel();
        sh.blind = s.blind;
        if (sh.blocks > Character.MYOPIA_RANGE && c.nearSightedNow()) sh.extra.put("short sight, no glasses", -10);   // 22nd
        // a target on the ground lies like a crawling one: the prone +4 AC (Marek's Tactics note) and +20 within reach (Combat)
        sh.targetAc = tg != null ? tg.ac + (tg.lying() ? Rules.STANCE_AC[2] : tg.stance == 1 ? Rules.STANCE_AC[1] : 0) : 0;
        sh.targetDown = tg != null && tg.lying();
        sh.obstacles = te != null ? inTheWay(p, a) : 0;
        sh.stance = s.stance();
        sh.senses = c.senses();
        sh.extra.put("prosthetic arm", c.armToHit(false));
        if (tg != null && tg.surprised) sh.extra.put("caught mid-talk", TALK_SURPRISE);
        sh.movePenalty = moved(s, p.getLocation().toBlockLocation()) && !s.steadied ? riding(s, c, -10) : 0;
        sh.range = range;
        Laurels.toHit(p, s, c, sh.extra);
        if (Laurels.edge(c) != 0) sh.extra.put("Mad Morik, MacGyver", Laurels.edge(c));
        Feats.toHit(s, c, GRENADES, false, false, tg, sh);   // TODO 59
        if (Feats.is(c, "Run 'n Gun")) sh.movePenalty = 0;
        int downBefore = Feats.down(s);
        Combat.ToHit th = Combat.toHit(sh);
        boolean unaware = unaware(s.fight, tg) || unseen(s, te, p);   // TODO 26: unseen = unaware
        s.attacked = true;
        StringBuilder laurel = new StringBuilder();
        Combat.Roll r = Feats.lucky(c, Laurels.roll(c, th.chance(), (Rules.critChance(me, Capers.rule("luck") ? 0 : c.skill("Sneak")) + Feats.crit(s, c, null)) * (unaware ? 2 : 1) * Feats.critTimes(s), 0, me[Rules.L],
                Feats.better(c, false), jinxed(c), d100, laurel), false, d100, laurel);
        StringBuilder log = new StringBuilder("Threw the " + (fire ? "fire bottle" : kind.equals("smoke") ? "smoke pot" : kind.equals("flash") ? "flashbang" : (kind.equals("gas") ? "riot gas" : kind.equals("emp") ? "pulse" : "frag") + " grenade") + " at " + (tg != null ? tg.name : te != null ? who(te) : "the ground") + ", " + blocks
                + " blocks (" + (fire ? Combat.FIRE_BOTTLE_AP : 4) + " AP). To hit " + th.chance() + " % =");
        th.terms().forEach((k, v) -> log.append(" ").append(k.equals("skill") ? "Grenades " + v : sign(v) + " " + k));
        log.append(". Rolled ").append(r.d100()).append(laurel).append(": ");
        LivingEntity ez = r.hit() || te == null ? null : Laurels.strays(p, s, c, true, te, range);   // Ez: a throw that missed lands by an ally
        Location boom;
        LivingEntity direct = null;
        if (make != null) log.append("(").append(Makes.SAYS.get(make)).append(") ");
        if (r.critFail() && r.degree() >= 2 && !Makes.SURE.equals(make)) {   // degree 1 is an ordinary miss: it scatters
            Combat.Failure f = Combat.critFailure(r.degree());
            log.append("CRITICAL FAILURE (degree ").append(r.degree()).append("): ");
            if (f.losesAmmo()) { log.append("a dud, it does not go off."); Log.send(p, Component.text(log.toString(), NamedTextColor.GRAY)); show(p, s, c, "a dud"); if (f.losesTurn()) { s.ap = 0; s.apAtAnchor = 0; } return; }
            if (f.hitsRandom()) {
                List<Entity> others = new ArrayList<>();
                for (UUID u : s.dummies) { Entity e = pl.getServer().getEntity(u); if (e != null && !e.equals(te) && !e.isDead() && !s.targets.get(u).under) others.add(e); }
                boom = others.isEmpty() ? p.getLocation() : others.get(rnd.nextInt(others.size())).getLocation();
                log.append("it flies off at random.");
            } else { boom = p.getLocation(); log.append("it bursts at your feet."); }
            if (f.losesTurn()) { s.ap = 0; s.apAtAnchor = 0; }
        } else if (r.hit()) {
            boom = aimAt;
            direct = te;
            log.append(r.crit() ? "CRITICAL HIT, degree " + r.degree() + "." : "HIT.");
        } else if (ez != null) {
            boom = ez.getLocation();
            log.append("MISS: it lands at ").append(ez instanceof Player q ? q.getName() : s.targets.get(ez.getUniqueId()).name).append("'s feet (Ez).");
        } else {
            int off = Combat.grenadeScatter(blocks, (lo, hi) -> lo + rnd.nextInt(hi - lo + 1));
            double ang = rnd.nextDouble() * 2 * Math.PI;
            boom = ground(aimAt.clone().add(Math.cos(ang) * off, 0, Math.sin(ang) * off));
            log.append("MISS: it lands ").append(off).append(" block(s) off.");
        }
        if (kind.equals("emp")) emp(p, s, c, boom, log);   // TODO 27: no blast, the EMP
        else if (kind.equals("flash")) {   // TODO 175: no blast, the light and the bang
            Sfx.at(boom, "explosion");
            flash(boom);
            log.append(Subdue.burst(this, s, boom, wider));
        }
        else if (kind.equals("smoke")) {   // TODO 77 (`09d` §1: *"smoke and fire drive it off"*): the smoke pot's cloud where it lands
            Zones.Zone z = pl.zones.ball(boom.clone().add(0, 1, 0), SMOKE_RADIUS + wider, "smoke", 1, SMOKE_ROUNDS, "a smoke pot's cloud");
            s.clouds.add(z);
            Sfx.at(boom, "gas.release");
            log.append(" A cloud of smoke rolls out: radius ").append(SMOKE_RADIUS + wider).append(", ").append(SMOKE_ROUNDS).append(" rounds (zone ").append(z.id).append(").");
            Map<UUID, Target> ts = s.fight != null ? s.fight.targets : s.targets;
            for (Map.Entry<UUID, Target> en : ts.entrySet()) {   // a swarm the cloud reaches is driven off at once (not the bats: echo)
                Target t = en.getValue();
                if (!Raiders.smokeDrives(t) || t.escaped || !(org.bukkit.Bukkit.getEntity(en.getKey()) instanceof LivingEntity le)) continue;
                if (le.getWorld().equals(boom.getWorld()) && le.getLocation().distance(boom.clone().add(0, 1, 0)) <= SMOKE_RADIUS + wider + t.swarm) log.append(driveOff(le, t, "the smoke"));
            }
            pl.zones.apply(c, p);
        } else if (kind.equals("gas")) {   // 03b §3c (Marek 11-18: "the gas granade also hits specific space"): a cloud where it lands
            Zones.Zone z = pl.zones.ball(boom.clone().add(0, 1, 0), GAS_RADIUS + wider, "riot gas", 1, GAS_ROUNDS, "a grenade's cloud");
            s.clouds.add(z);
            Sfx.at(boom, "gas.release");
            log.append(" A cloud of riot gas I bursts out: radius ").append(GAS_RADIUS + wider).append(", ").append(GAS_ROUNDS).append(" rounds (zone ").append(z.id).append(").");
            pl.zones.apply(c, p);
        } else {
            int more = direct == null ? 0 : Laurels.thrown(c, true, rnd);
            blast *= Feats.blast(c, fire, true) * Laurels.mega(c);   // TODO 59
            if (fire) { explode(p, s, c, boom, direct, r.crit() ? r.degree() : 0, log, more + Laurels.fire(c, true, (int) Math.round(blast * Combat.FIRE_BOTTLE_MIN)), more + Laurels.fire(c, true, (int) Math.round(blast * Combat.FIRE_BOTTLE_MAX)), "Fire", false); Laurels.spreads(c, true); }
            else explode(p, s, c, boom, direct, r.crit() ? r.degree() : 0, log, more + (int) Math.round(blast * Combat.GRENADE_MIN), more + (int) Math.round(blast * Combat.GRENADE_MAX));
            Zones.Zone pocket = inBattle(p) ? pl.zones.at(boom.clone().add(0, 1, 0)) : null;
            if (pocket != null && pocket.kind().ignites()) {   // the burst is a flame: the pocket goes off too
                log.append(" The burst sets off the ").append(pocket.gas).append("!");
                pl.zones.remove(pocket);
                explode(p, s, c, boom, null, 0, log);
            }
        }
        if (!inBattle(p)) { Log.send(p, Component.text(log.toString(), NamedTextColor.GRAY)); return; }
        log.append(Feats.after(s, c, downBefore, r.hit()));   // TODO 59
        if (fire || kind.equals("frag")) scorch(p, s, c, fire ? Combat.FIRE_BOTTLE_MAX : Combat.GRENADE_MAX, log);
        Log.send(p, Component.text(log.toString(), NamedTextColor.GRAY));
        show(p, s, c, (fire ? "the fire bottle burst" : kind.equals("smoke") ? "the smoke pot landed" : "the grenade burst") + (direct != null ? " on " + name(direct) : ""));
        checkOver(p, s, c);
    }

    /** A grenade as a weapon, for the perks and traits that read one (one hand, thrown). */
    static final Weapon GRENADES = grenades();

    private static Weapon grenades() { Weapon w = new Weapon("Grenade", "Grenades", 1, 15, false, new Mode("Throw", 4, 0, 1, false)); w.thrown = true; w.kg = 0.4; return w; }

    /** TODO 59, *Firebug*: what he set off catches him too: a fifth of it as fire [the share mine]. */
    private void scorch(Player p, State s, Character c, int max, StringBuilder log) {
        if (!Feats.burnsHimself(c, rnd)) return;
        int dmg = Combat.damage(Math.max(1, max / 5.0), 1, 0, 0, c.dtAt(Rules.Part.TORSO, "Fire"), c.drAt(Rules.Part.TORSO, "Fire"), false);
        log.append(" FIREBUG: you catch fire yourself, ").append(dmg).append(" HP").append(burnt(p, c, dmg));
        s.burning = true;
        if (dmg > 0) hitPlayer(p, s, c, p.getLocation(), dmg, Combat.critEffects(Rules.Part.TORSO, 0, c.attrs(false)), false, 0, log);
    }

    /** TODO 77: the smoke pot's cloud (a smoke I, as a GM's smoke zone) [mine, EXAMPLE]. */
    static final int SMOKE_RADIUS = 3, SMOKE_ROUNDS = 5;
    /** TODO 77: how far beyond a blast's radius its search reaches for a swarm's cloud (the widest swarm's radius). */
    static final double SWARM_REACH = 3;

    /** TODO 77 (the eagle-owl): what a creature snatched goes back to its owner at the fight's end unless it got away (then it is lost). */
    void giveBack(Target t) {
        if (t.snatched == null || t.escaped) return;
        Player owner = t.snatchedFrom == null ? null : pl.getServer().getPlayer(t.snatchedFrom);
        if (owner != null) {
            State os = states.get(owner.getUniqueId());
            if (os != null) os.used.merge("item:" + Items.id(t.snatched), -1, Integer::sum);   // his gear after the fight keeps it (settleGear)
            for (ItemStack left : owner.getInventory().addItem(t.snatched).values()) owner.getWorld().dropItem(owner.getLocation(), left);
            Log.send(owner, Component.text("You take your " + Items.title(Items.id(t.snatched)) + " back from the " + t.name + "'s talons.", NamedTextColor.GREEN));
        }
        t.snatched = null;
    }

    /** TODO 77: a swarm driven off (`09d` §1: smoke and fire): it leaves the fight (escaped), its cloud gone. Returns the log's sentence. */
    String driveOff(LivingEntity le, Target t, String by) {
        t.escaped = true;
        Location at = le.getLocation();
        cosmetic(() -> at.getWorld().spawnParticle(org.bukkit.Particle.SMOKE, at.clone().add(0, 0.5, 0), 40, 1.5, 0.8, 1.5, 0.05));
        le.remove();
        return " " + by.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + by.substring(1) + " drives the " + t.name + " off: it is gone.";
    }

    /**
     * TODO 27 (05b §2, RULED 11-18): the Pulse grenade's burst: everyone of the fight within its blast whom no block shields takes the
     * EMP ({@link Emp#hit}): no HP to flesh; a robot (TODO 28, RULED 11-29: *"robots should get HP damage from EMP"*) takes what passed
     * its Isolation as HP and on every part ({@link Emp#robotPulse}).
     */
    void emp(Player p, State s, Character c, Location boom, StringBuilder log) {
        int power = Emp.MIN + rnd.nextInt(Emp.MAX - Emp.MIN + 1);
        Sfx.at(boom, "gas.release");   // a dull pop, no blast [mine]
        log.append(" The pulse: EMP ").append(power).append(" within ").append(Combat.GRENADE_RADIUS + wider).append(" blocks.");
        List<Player> ps = s.fight != null ? players(s.fight) : List.of(p);
        Location mid = boom.clone().add(0, 1, 0);
        for (Player q : ps) {
            Location at = q.getLocation().clone().add(0, 1, 0);
            if (!at.getWorld().equals(mid.getWorld()) || at.distance(mid) > Combat.GRENADE_RADIUS + wider + 0.5 || !clearLine(mid, at)) continue;
            String r = Emp.hit(pl.character(q), power, rnd);
            log.append(" ").append(q.equals(p) ? "You" : q.getName()).append(": ").append(r).append(".");
            if (!q.equals(p)) Log.send(q, Component.text("A pulse grenade's EMP: " + r + ".", NamedTextColor.GOLD));
        }
        Map<UUID, Target> ts = s.fight != null ? s.fight.targets : s.targets;
        for (Map.Entry<UUID, Target> en : new ArrayList<>(ts.entrySet())) {
            Target t = en.getValue();
            if (!t.machine || t.dead || t.escaped || Wheels.plain(t)) continue;   // the 200th: a car without a computer feels nothing
            Entity e = pl.getServer().getEntity(en.getKey());
            if (!(e instanceof LivingEntity le)) continue;
            Location at = le.getLocation().clone().add(0, 1, 0);
            if (!at.getWorld().equals(mid.getWorld()) || at.distance(mid) > Combat.GRENADE_RADIUS + wider + 0.5 || !clearLine(mid, at)) continue;
            int left = Emp.robotLeft(t, power);
            log.append(" ").append(t.name).append(": ").append(Emp.robotPulse(t, power)).append(".");
            hurt(le, t, left, new Combat.CritEffects(false, false, false, false, false, false, false, false, false), false, 0, log);
        }
    }

    /** The highest standing spot at or below a point (a missed grenade rolls to the ground). */
    private static Location ground(Location l) {
        Location x = l.clone();
        for (int i = 0; i < 6 && x.getBlock().isPassable() && x.clone().add(0, -1, 0).getBlock().isPassable(); i++) x.add(0, -1, 0);
        for (int i = 0; i < 6 && !x.getBlock().isPassable(); i++) x.add(0, 1, 0);
        return x;
    }

    /**
     * What a hit does to the player, a raider's shot or a grenade's blast alike (Marek 11-14: *"fix it like the raider's shot"*):
     * HP, Pain and bleeding (the /sheet hit rules), the crit's effects, knockback away from {@code from}, death.
     */
    void hitPlayer(Player p, State s, Character c, Location from, int dmg, Combat.CritEffects fx, boolean crit, int deg, StringBuilder log) {
        hitPlayer(p, s, c, from, dmg, fx, crit, deg, log, "gunshot");
    }

    /** The same, the wound's class named (04b §5: a cut, a gunshot or a blast's fragments, a dirty wound or a bite) for its infection. */
    void hitPlayer(Player p, State s, Character c, Location from, int dmg, Combat.CritEffects fx, boolean crit, int deg, StringBuilder log, String wound) {
        hitPlayer(p, s, c, from, dmg, fx, crit, deg, log, wound, Rules.Part.TORSO);
    }

    /** The same on the part struck (04d §1, TODO 29: a strike by the area seen from the attacker's side): its clothes wear. */
    void hitPlayer(Player p, State s, Character c, Location from, int dmg, Combat.CritEffects fx, boolean crit, int deg, StringBuilder log, String wound,
                   Rules.Part part) {
        dmg = Feats.taken(c, dmg);   // TODO 59
        if (Feats.cheats(s, c, dmg, fx.dies(), d100)) { log.append(" DEAD MAN'S HAND: the blow that would have ended you is rolled again, and misses."); return; }
        if (s.faints) { s.faints = false; fx = new Combat.CritEffects(false, true, false, false, false, false, true, false, false); }   // Fainting Goat
        if (dmg > 0) Wounds.open(c, wound, false);   // 04c §2 (0.119.0): open for its first hour, then its roll (silent: the GM's)
        log.append(Achievements.glasses(p, c, crit, part));   // TODO 114: Glasses (the worn pair, 22nd)
        boolean strong = deg >= 4 || fx.crippledArm() || fx.crippledLeg();
        log.append(" You: ").append(Hud.hit(c, dmg, crit ? (strong ? "stab" : "crit") : "normal")).append(".");
        if (c.hp > 0 && (fx.knockedDown() || fx.knockedOut())) Sfx.fall(p.getLocation(), Sfx.body("down", c.female), c.female);
        else Sfx.at(p.getLocation(), Sfx.body(c.hp <= 0 ? "dying" : "hurt", c.female));
        log.append(c.wearOnHit(part, dmg, crit));
        Location here = p.getLocation().toBlockLocation();
        boolean psycho = c.other("no_knockdown") > 0;   // 04i §6a (RULED 11-27): Psycho ignores being knocked down and stunned
        if (fx.knockedDown() && Genes.stands(c)) log.append(" You stay on your feet.");
        else if (fx.knockedDown() && !Feats.is(c, "Stonewall")) { s.legs.clear(); s.legs.add(new Leg(2, here)); log.append(" You are knocked down: prone."); }
        if (fx.knockedOut() && c.other("no_knockout") > 0) log.append(" You stay conscious.");   // the CoS shop's 12-12 (a rage)
        else if (fx.knockedOut()) { s.lostTurns = Math.max(s.lostTurns, 1); s.legs.clear(); s.legs.add(new Leg(2, here)); log.append(" You are knocked out: your next turn is lost."); }
        if (fx.losesTurn() && psycho) log.append(" The stun does not take.");
        else if (fx.losesTurn()) { s.lostTurns = Math.max(s.lostTurns, 1); log.append(" You lose your next turn."); }
        if (fx.crippledArm()) { s.armCrippled = true; log.append(" Your arm is crippled."); }
        if (fx.crippledLeg()) { c.brokenLegs = Math.min(2, c.brokenLegs + 1); log.append(" A leg is crippled (").append(c.brokenLegs).append(" broken)."); }
        if (fx.blinded()) { s.blind = true; log.append(" You are blinded."); }
        if (fx.dropsWeapon()) {
            Weapon held = heldWeapon(p);
            if (held != null) { s.dropped.add(held.kept); log.append(" You drop the ").append(held.name).append("."); }
        }
        // 03b §3c: a chest blow, electricity; TODO 269: a heart the Cancer slot's genes keep clean holds where another gives out
        if (fx.heartStops() && Genes.heartHolds(c, rnd)) log.append(" Your heart holds (it is a sound one).");
        else if (fx.heartStops()) log.append(" ").append(c.stopHeart(fx.heart(), true, rnd)).append(".");
        if (fx.dies()) { c.hp = Rules.deathFloor(c.attrs(false)) - 1; log.append(" Killed outright."); }
        if ((Capers.fightsOn(c) || BeastGifts.headless(c)) && !fx.dies() && (c.inArrest() || c.hp < Rules.deathFloor(c.attrs(false)))) { s.legs.clear(); s.legs.add(new Leg(2, here)); log.append(" CLINICAL DEATH: you lie there, and when your turn comes you roll whether you care."); return; }
        if (c.inArrest() || c.hp < Rules.deathFloor(c.attrs(false))) { Log.send(p, Component.text(log.toString(), NamedTextColor.RED)); log.setLength(0); died(p, s, c, fx.dies()); return; }
        int kb = Genes.stands(c) ? 0 : Combat.knockback(dmg);
        if (kb > 0) {
            knockback(from, p, kb, log);
            int st = s.stance();
            s.legs.clear();
            s.legs.add(new Leg(st, p.getLocation().toBlockLocation()));
        }
    }

    /** The burst: everyone within 2 blocks whom no block shields (a line from the burst to his middle) takes 20-35, less DT and DR. */
    private void explode(Player p, State s, Character c, Location boom, LivingEntity direct, int critDegree, StringBuilder log) {
        explode(p, s, c, boom, direct, critDegree, log, Combat.GRENADE_MIN, Combat.GRENADE_MAX);
    }

    /** The Kamehameha's beam ({@link #KAME}): each body on its line takes the punch's damage, each its own roll. Returns the result. */
    private String beam(Player p, State s, Character c, Weapon w, Aim a, Combat.Roll r, int[] me, StringBuilder log) {
        if (!r.hit()) { log.append("MISS: the beam flies wide."); Sfx.at(a.target().getLocation(), "melee.miss"); return "the beam missed"; }
        org.bukkit.World wd = p.getWorld();
        Location eye = p.getEyeLocation();
        Vector dir = a.target().getLocation().add(0, a.target().getHeight() / 2, 0).toVector().subtract(eye.toVector());
        if (dir.lengthSquared() < 1e-6) dir = eye.getDirection();
        dir.normalize();
        double len = reach(c, w) + 0.5;
        org.bukkit.util.RayTraceResult wall = wd.rayTraceBlocks(eye, dir, len, FluidCollisionMode.NEVER, true);
        double stop = wall != null ? wall.getHitPosition().distance(eye.toVector()) : len;
        for (double d = 0.5; d <= stop; d += 0.5) wd.spawnParticle(org.bukkit.Particle.END_ROD, eye.clone().add(dir.clone().multiply(d)), 3, 0.08, 0.08, 0.08, 0.0);
        Sfx.at(p.getLocation(), "explosion");
        Location centre = eye.clone().add(dir.clone().multiply(stop / 2));
        List<LivingEntity> bodies = new ArrayList<>();
        List<Vector> mids = new ArrayList<>();
        List<Double> hw = new ArrayList<>();
        for (Entity e : wd.getNearbyEntities(centre, stop / 2 + 1.5, stop / 2 + 2, stop / 2 + 1.5)) {
            if (!(e instanceof LivingEntity le) || le.isDead() || le.equals(p)) continue;
            bodies.add(le);
            mids.add(le.getLocation().add(0, le.getHeight() / 2, 0).toVector());
            hw.add(le.getWidth() / 2);
        }
        log.append(r.crit() ? "CRITICAL: " : "").append("the beam flies ").append(Txt.f(Math.round(stop * 10) / 10.0)).append(" blocks")
                .append(wall != null ? " to a wall" : "").append(".");
        List<String> hit = new ArrayList<>();
        for (int i : onBeam(eye.toVector(), dir, stop, mids, hw)) {
            LivingEntity le = bodies.get(i);
            int base = Math.max(1, Feats.harm(c, w.minDmg, w.maxDmg, rnd) + handBonus(c, me, w));
            Target t = s.targets.get(le.getUniqueId());
            if (t != null) {
                if (t.dead) continue;
                Rules.Part at = lands(t, le, p.getLocation(), rnd);   // TODO 34: the beam strikes him where it passes [the area's odds, mine]
                int dtv = piercing(c, w) ? (int) Math.round(t.dtAt(at) / 5.0) : t.dtAt(at);
                int dmg = Combat.damage(base, 1, 0, w.pen, dtv, t.drAt(at), false);
                hit.add(t.name + " " + dmg + " HP");
                StringBuilder sub = new StringBuilder();
                hurt(le, t, dmg, Combat.critEffects(Rules.Part.TORSO, 0, t.a), false, 0, sub);
                if (!t.dead) knockback(p.getLocation(), le, Combat.knockback(dmg), sub);
                log.append(sub);
            } else if (le instanceof Player pp) {   // a player on the line is hit as by a raider's blow (the chest piece)
                Character pc = pl.character(pp);
                int dmg = Combat.damage(base, 1, 0, 0, pc.dtAt(Rules.Part.TORSO, "Normal"), pc.drAt(Rules.Part.TORSO, "Normal"), false);
                if (!pc.wearArmour(Rules.Part.TORSO, base).isEmpty()) Items.writeArmour(pp, pc);
                hit.add(pp.getName() + " " + dmg + " HP");
                State ps = states.get(pp.getUniqueId());
                StringBuilder sub = new StringBuilder();
                if (ps != null) hitPlayer(pp, ps, pc, p.getLocation(), dmg, Combat.critEffects(Rules.Part.TORSO, 0, pc.attrs(false)), false, 0, sub);
                else sub.append(" ").append(pp.getName()).append(": ").append(Hud.hit(pc, dmg, "normal")).append(".");
                Log.send(pp, Component.text("A Kamehameha's beam:" + sub, NamedTextColor.RED));
                if (!inBattle(p)) return "the beam";
            }
        }
        log.append(" The beam hits: ").append(hit.isEmpty() ? "nobody" : String.join("; ", hit)).append(".");
        return "the beam: " + (hit.isEmpty() ? "nobody hit" : hit.size() + " hit");
    }

    /** A blast of {@code dmgMin}-{@code dmgMax} at {@code boom} (a grenade, a rocket: the player's or an enemy's, TODO 42); {@code p} is
     *  the player the log is for (the thrower, or the one the enemy fired at), null for a danger's rocket at another (TODO 86: every
     *  player caught is told his own share). */
    void explode(Player p, State s, Character c, Location boom, LivingEntity direct, int critDegree, StringBuilder log, int dmgMin, int dmgMax) {
        explode(p, s, c, boom, direct, critDegree, log, dmgMin, dmgMax, "Normal", true);
    }

    /** The same of a damage type (`05b` §1, RULED: a grenade deals the type of what it holds; TODO 77: Fire through each one's Fire
     *  armour, and whom it reaches is set aflame, {@link #ignite}); {@code bang} false = a flame with no burst (the fire bottle: flames,
     *  Minecraft's burning sound, no flash and no ringing ears). */
    void explode(Player p, State s, Character c, Location boom, LivingEntity direct, int critDegree, StringBuilder log, int dmgMin, int dmgMax,
                 String type, boolean bang) {
        boolean fire = Combat.fireWeapon(type);
        org.bukkit.World w = boom.getWorld();
        if (bang) {
            w.spawnParticle(org.bukkit.Particle.EXPLOSION, boom.clone().add(0, 0.5, 0), 1);
            Sfx.at(boom, "explosion");
            flash(boom);
        } else {
            w.spawnParticle(org.bukkit.Particle.FLAME, boom.clone().add(0, 0.5, 0), 60, 1.2, 0.4, 1.2, 0.02);
            Sfx.at(boom, "burning");
        }
        Location centre = boom.clone().add(0, 0.5, 0);
        int r = Combat.GRENADE_RADIUS + wider;
        Spores.blast(this, s == null ? null : s.fight, boom, r);   // TODO 77
        List<String> hit = new ArrayList<>();
        Map<LivingEntity, Target> lit = new LinkedHashMap<>();   // TODO 77: the figures the fire reached, set aflame after the burst
        for (Entity e : w.getNearbyEntities(centre, r + 0.5 + SWARM_REACH, r + 1.5 + SWARM_REACH, r + 0.5 + SWARM_REACH)) {
            if (!(e instanceof LivingEntity le) || le.isDead()) continue;
            if (le instanceof Player fp && flying(fp)) continue;   // TODO 28: his eyes are here, his body stands elsewhere
            if (spare != 0 && spared(le, s)) continue;   // the 147th: a smart weapon's blast spares its own side
            Location mid = le.getLocation().add(0, le.getHeight() / 2, 0);
            double dist = Math.sqrt(Math.pow(mid.getX() - centre.getX(), 2) + Math.pow(mid.getY() - centre.getY(), 2) + Math.pow(mid.getZ() - centre.getZ(), 2));   // TODO 28: in 3D (a drone straight above it) [mine]
            Target st = s.targets.get(le.getUniqueId());
            if (st != null && st.swarm > 0) {   // TODO 77 (`09d` §1): no burst harms a cloud of hornets; a flame inside it drives it off
                if (st.cloud && !st.escaped && !st.dead && dist <= r + 0.5 + st.swarm)   // the bats (12-04): a fragment fells one
                    fell(st, Math.max(1, (dmgMin + rnd.nextInt(dmgMax - dmgMin + 1)) / BLAST_PER_BAT), log);
                if (fire && !st.escaped && !st.dead && dist <= r + 0.5 + st.swarm) log.append(driveOff(le, st, "the fire"));
                continue;
            }
            if (dist > r + 0.5 && !le.equals(direct)) continue;
            Vector to = mid.toVector().subtract(centre.toVector());
            if (to.lengthSquared() > 1e-6 && w.rayTraceBlocks(centre, to.clone().normalize(), to.length(), FluidCollisionMode.NEVER, true) != null) continue;
            int base = dmgMin + rnd.nextInt(dmgMax - dmgMin + 1);
            boolean isDirect = le.equals(direct);
            Target t = s.targets.get(le.getUniqueId());
            Combat.CritEffects fx = Combat.critEffects(Rules.Part.TORSO, isDirect ? critDegree : 0, t != null ? t.a : new int[]{5, 5, 5, 5, 5, 5, 5});
            double mult = isDirect ? Combat.critMultiplier(Rules.Part.TORSO, critDegree) : 1;
            if (t != null) {
                if (t.dead) continue;
                int dmg = spread(t, le, centre, t.under && !t.swims ? (int) Math.round(base * Burrow.SOIL) : base, mult, fx.bypass(), type);   // TODO 92: every part by its share seen from the burst; TODO 77: through the soil half
                hit.add(t.name + " " + dmg + " HP" + (fx.names().isEmpty() ? "" : " (" + String.join(", ", fx.names()) + ")"));
                StringBuilder sub = new StringBuilder();
                hurt(le, t, dmg, fx, isDirect && critDegree > 0, critDegree, sub);
                if (t.under) sub.append(Burrow.shaken(le, t));   // TODO 77: up it comes
                if (!t.dead) knockback(boom, le, Combat.knockback(dmg), sub);
                log.append(sub);
                if (fire && dmg > 0) lit.put(le, t);
            } else if (le instanceof Player pp) {
                // a player in the blast is hit like a raider's shot hits him: HP, Pain, knockback from the burst, death (Marek 11-14);
                // every part at once by its share seen from the burst, each through its own piece (Marek 11-28 evening: *"it should
                // hit all parts with the direction-ration"*; `Character.blastHit`)
                Character pc = pl.character(pp);
                State ps = states.get(pp.getUniqueId());
                float yaw = ps != null ? ps.faceYaw : pp.getLocation().getYaw();
                double phi = Rules.bearing(yaw, pp.getLocation().getX(), pp.getLocation().getZ(), centre.getX(), centre.getZ());
                Character.BlastHit bh = pc.blastHit(phi, base, ps != null ? ps.stance() : 0, type);   // crouched or prone, less of him to hit
                int dmg = Achievements.burning(pc, bh.dmg());   // TODO 114: Burning Trousers
                if (!bh.log().isEmpty()) Items.writeArmour(pp, pc);
                hit.add((pp.equals(p) ? "you" : pp.getName()) + " " + dmg + " HP");
                StringBuilder sub = new StringBuilder(bh.log());
                if (fire && dmg > 0) sub.append(burnt(pp, pc, dmg));   // TODO 77: aflame; fire damage into Hyperthermia (the sheet's x3)
                if (ps != null) hitPlayer(pp, ps, pc, boom, dmg, Combat.critEffects(Rules.Part.TORSO, 0, pc.attrs(false)), false, 0, sub, "gunshot", null);
                else sub.append(" ").append(pp.getName()).append(": ").append(Hud.hit(pc, dmg, "normal")).append(".");
                if (pp.equals(p)) log.append(sub);
                else Log.send(pp, Component.text("A grenade's blast:" + sub, NamedTextColor.RED));
                if (p != null && !inBattle(p)) return;   // the thrower died in his own blast: the demo has ended
            }
        }
        log.append(bang ? " The burst hits: " : " The flames reach: ").append(hit.isEmpty() ? "nobody" : String.join("; ", hit)).append(".");
        for (Map.Entry<LivingEntity, Target> e : lit.entrySet()) ignite(p, s, e.getKey(), e.getValue(), log);   // TODO 77
        if (!bang) return;
        // 03b §3c: the blast's ears, out to three times its radius (an eardrum roll 50 % / 15 %, ringing 1d6 hours)
        for (Player pp : w.getNearbyPlayers(centre, 3 * r + 0.5)) {
            String e = pl.character(pp).blast(pp.getEyeLocation().distance(centre), r, rnd);
            if (e.isEmpty()) continue;
            if (pp.equals(p)) log.append(" Your ears: ").append(e).append(".");
            else Log.send(pp, Component.text("The blast: " + e + ".", NamedTextColor.RED));
        }
    }

    /** TODO 77: how long a body set aflame shows its fire (Fallout 2: only the "fire dance", no harm over time) [mine]. */
    static final long FLAME_TICKS = 60;
    /** TODO 77: a fat body's flare reaches whoever stands beside it, its middle within this of the flare's [mine, EXAMPLE]. */
    static final double FLARE_REACH = 1.5;

    /** A body set aflame (TODO 77): its fire shows for {@link #FLAME_TICKS}, Minecraft's burning sound (Marek: *"use the MC sound,
     *  that is perfect here"*). A player who set himself alight with a fire weapon's critical failure burns to the fight's end. */
    void aflame(LivingEntity e) {
        e.setVisualFire(true);
        Sfx.at(e.getLocation(), "burning");
        pl.getServer().getScheduler().runTaskLater(pl, () -> {
            State q = e instanceof Player pp ? states.get(pp.getUniqueId()) : null;
            if (q == null || !q.burning) e.setVisualFire(false);
        }, FLAME_TICKS);
    }

    /** Fire damage on a player (05c §7: the survival sheet turns it x3 into Hyperthermia): its line in the log. */
    static String heat(Character c, int dmg) {
        double h = Combat.FIRE_HYPERTHERMIA_PER_HP * dmg;
        c.survival.put(Rules.Stat.HYPERTHERMIA, c.survival.getOrDefault(Rules.Stat.HYPERTHERMIA, 0.0) + h);
        return "fire damage: Hyperthermia +" + Txt.f(h);
    }

    /** TODO 77: a player the fire reached: aflame, and the heat. */
    String burnt(Player pp, Character pc, int dmg) {
        aflame(pp);
        return " You are set aflame, " + heat(pc, dmg) + ".";
    }

    /**
     * TODO 77 (`05b` §1, RULED 11-18: Fire = being set aflame; `09d` §1, the Ropák [my form]: *its fat burns, a burning one spreads
     * fire*): a figure fire reached burns ({@link #aflame}; no harm over time, Fallout 2). A fat body (its statblock's `flare`) flares
     * ONCE: every other figure and player whose middle is within {@link #FLARE_REACH} of its own and whom no block shields takes the
     * flare's Fire through his own Fire armour; one that has a flare of its own catches in turn (a herd goes up together).
     */
    void ignite(Player p, State s, LivingEntity e, Target t, StringBuilder log) {
        aflame(e);
        if (t == null || t.flare == null || t.flared) return;
        t.flared = true;
        org.bukkit.World w = e.getWorld();
        Location centre = e.getLocation().add(0, e.getHeight() / 2, 0);
        w.spawnParticle(org.bukkit.Particle.FLAME, centre, 40, 0.8, 0.4, 0.8, 0.03);
        List<String> hit = new ArrayList<>();
        Map<LivingEntity, Target> lit = new LinkedHashMap<>();
        StringBuilder sub = new StringBuilder();
        for (Entity x : w.getNearbyEntities(centre, FLARE_REACH + 0.5, FLARE_REACH + 1, FLARE_REACH + 0.5)) {
            if (!(x instanceof LivingEntity le) || le.equals(e) || le.isDead()) continue;
            if (le instanceof Player fp && flying(fp)) continue;   // TODO 28: his eyes are here, his body stands elsewhere
            Vector to = le.getLocation().add(0, le.getHeight() / 2, 0).toVector().subtract(centre.toVector());
            if (to.length() > FLARE_REACH) continue;
            if (to.lengthSquared() > 1e-6 && w.rayTraceBlocks(centre, to.clone().normalize(), to.length(), FluidCollisionMode.NEVER, true) != null) continue;
            int base = t.flare[0] + rnd.nextInt(t.flare[1] - t.flare[0] + 1);
            Target o = s.targets.get(le.getUniqueId());
            if (o != null) {
                if (o.dead) continue;
                int dmg = spread(o, le, centre, base, 1, false, "Fire");
                hit.add(o.name + " " + dmg + " HP");
                hurt(le, o, dmg, Combat.critEffects(Rules.Part.TORSO, 0, o.a), false, 0, sub);
                if (dmg > 0) lit.put(le, o);
            } else if (le instanceof Player pp) {
                Character pc = pl.character(pp);
                State ps = states.get(pp.getUniqueId());
                float yaw = ps != null ? ps.faceYaw : pp.getLocation().getYaw();
                double phi = Rules.bearing(yaw, pp.getLocation().getX(), pp.getLocation().getZ(), centre.getX(), centre.getZ());
                Character.BlastHit bh = pc.blastHit(phi, base, ps != null ? ps.stance() : 0, "Fire");
                int dmg = Achievements.burning(pc, bh.dmg());   // TODO 114: Burning Trousers
                if (!bh.log().isEmpty()) Items.writeArmour(pp, pc);
                hit.add((pp.equals(p) ? "you" : pp.getName()) + " " + dmg + " HP");
                StringBuilder mine = new StringBuilder(bh.log());
                if (dmg > 0) mine.append(burnt(pp, pc, dmg));
                if (ps != null) hitPlayer(pp, ps, pc, centre, dmg, Combat.critEffects(Rules.Part.TORSO, 0, pc.attrs(false)), false, 0, mine, "gunshot", null);
                else mine.append(" ").append(pp.getName()).append(": ").append(Hud.hit(pc, dmg, "normal")).append(".");
                if (pp.equals(p)) sub.append(mine);
                else Log.send(pp, Component.text("A burning " + t.name + " flares beside you:" + mine, NamedTextColor.RED));
                if (p != null && !inBattle(p)) return;
            }
        }
        log.append(" ").append(t.name).append("'s fat catches and FLARES: ").append(hit.isEmpty() ? "nobody beside it" : String.join("; ", hit))
                .append(".").append(sub);
        for (Map.Entry<LivingEntity, Target> x : lit.entrySet()) ignite(p, s, x.getKey(), x.getValue(), log);
    }

    /** A roof over the head (no sky above the eyes, trees not counted): "indoors" for the gunfight's ringing (03b §3c) [mine]. */
    static boolean roofed(Player p) {
        return p.getWorld().getHighestBlockYAt(p.getLocation(), org.bukkit.HeightMap.MOTION_BLOCKING_NO_LEAVES) > p.getEyeLocation().getBlockY();
    }

    /** The riot gas grenade's cloud [EXAMPLE, mine]: radius 3 blocks, 5 rounds (30 s), strength I. */
    static final int GAS_RADIUS = 3;
    static final int GAS_ROUNDS = 5;

    /** A gas that went off is gone: the zone the player stands in. */
    void burnAway(Player p, Character c) {
        if (!c.inZone()) return;
        Zones.Zone z = pl.zones.at(p.getEyeLocation()); if (z != null) pl.zones.remove(z);
        c.zoneGas = "";
    }

    /** How far he throws what weighs this much ({@link Combat#throwBlocks}), however strong the arm (Marek 12-31, the 267th: *"for some reason the max is set to 15. Please remove it"*); *Heave Ho!* and *Mime* in it. */
    static int throwRange(Character c, double kg, double shape, boolean both) { return Feats.throwRange(c, Combat.throwBlocks(c.armStrength(c.attrs(false)[Rules.S], both), kg, shape)); }

    static int throwRange(Character c, String quick) { return throwRange(c, quickKg(quick), 1, false); }

    /** What a quick item to throw weighs, kg: its design's own mass; the flare 0.2 [mine]. */
    static double quickKg(String id) {
        String of = switch (id) { case "firegren" -> FIRE_BOTTLE; case "smokepot" -> SMOKE_POT; case "empgren" -> EMP_GRENADE; case "flashgren" -> Subdue.FLASHBANG; case "gasgren" -> "Riot gas grenade"; case "flare" -> ""; default -> "Frag grenade"; };
        Production.Design d = of.isEmpty() ? null : Production.design("Grenades", of);
        return d == null ? id.equals("flare") ? 0.2 : GRENADES.kg : d.kg;
    }

    private static String thrownAs(String id) { return Txt.f(Math.round(10 * Combat.throwBlocks(1, quickKg(id), 1)) / 10.0) + " blocks a point of Strength at its " + Txt.f(quickKg(id)) + " kg"; }

    /** A quick item by right click, wherever the crosshair is (at an enemy too). */
    private void useItem(Player p, State s, Character c, String id) {
        if (s.own && (id.equals("stim") || id.equals("grenade") || id.equals("firegren") || id.equals("gasgren") || id.equals("empgren")
                || id.equals("smokepot") || id.equals("flashgren"))) {
            if (s.quick.getOrDefault(id, 0) <= 0) { show(p, s, c, "none left"); return; }
            int ap0 = s.ap;
            useItemNow(p, s, c, id);
            if (s.ap < ap0 || !inBattle(p)) {   // used: one fewer
                s.quick.merge(id, -1, Integer::sum);
                s.used.merge(id, 1, Integer::sum);
                if (inBattle(p) && s.quick.getOrDefault(id, 0) <= 0) {
                    for (int i = 0; i < 9; i++) if (id.equals(id(p.getInventory().getItem(i))))
                        p.getInventory().setItem(i, tagged(Material.GRAY_STAINED_GLASS_PANE, "locked", "none left", "used up in this fight"));
                }
            }
            return;
        }
        useItemNow(p, s, c, id);
    }

    private void useItemNow(Player p, State s, Character c, String id) {
        switch (id) {
            case "stim" -> {
                if (c.has("Mysophobic")) { show(p, s, c, "Mysophobic: another's hand must do it"); return; }   // TODO 59
                if (!pay(p, s, c, 2, "the Stimpak")) return;
                String r = Meds.inject(c, "Stimpak", rnd);   // 04i §6a: it stops the bleeding now
                Sfx.at(p.getLocation(), "stimpak");
                show(p, s, c, r + " (2 AP)");
            }
            case "grenade" -> grenade(p, s, c, throwRange(c, id), "frag");
            case "firegren" -> grenade(p, s, c, throwRange(c, id), "fire");   // TODO 77
            case "gasgren" -> grenade(p, s, c, throwRange(c, id), "gas");
            case "flashgren" -> grenade(p, s, c, throwRange(c, id), "flash");   // TODO 175
            case "empgren" -> grenade(p, s, c, throwRange(c, id), "emp");   // TODO 27
            case "smokepot" -> grenade(p, s, c, throwRange(c, id), "smoke");   // TODO 77
            case "flare" -> {
                int range = throwRange(c, id), ap = 2;
                Aim a = aim(p, range);
                String where;
                if (a != null && a.part() != null) where = who(a.target()) + ", " + Txt.f(Math.round(a.dist() * 10) / 10.0) + " blocks";
                else {
                    RayTraceResult r = p.rayTraceBlocks(range, FluidCollisionMode.NEVER);
                    if (r == null) { show(p, s, c, "nothing within your throw (" + range + " blocks): aim at an enemy or the ground"); return; }
                    where = "the ground " + Txt.f(Math.round(r.getHitPosition().distance(p.getEyeLocation().toVector()) * 10) / 10.0) + " blocks away";
                }
                if (!pay(p, s, c, ap, "the flare")) return;
                Sfx.at(p.getLocation(), "flare");
                show(p, s, c, "threw the flare at " + where + " (" + ap + " AP)");
            }
            default -> show(p, s, c, null);
        }
    }

    /** /sheet firstaid: first aid (Medicine) stops all bleeding (Marek 11-14: *"Bandaging here is just first aid."*); in battle it
     *  takes the whole turn (Andor), so all your AP; Medical Marvel: nobody can stabilise you while dying. */
    String firstAid(Player p, Character c) {
        if (c.bleeding <= 0) return "nothing bleeds";
        if (c.hp <= 0 && !Meds.holds(p, c)) return "Medical Marvel: nobody can stabilise you while you are dying (no first aid) without an Rh-null blood bag";
        State s = states.get(p.getUniqueId());
        if (s == null) { c.bleeding = 0; Sfx.at(p.getLocation(), "firstaid"); return "first aid (Medicine): the bleeding stops"; }
        if (s.enemyTurn) return "the raiders' turn: wait";
        if (s.ap < c.apMax()) return "first aid takes the whole turn: start a turn with all your AP (the clock ends this one)";
        s.ap = s.apAtAnchor = 0;
        int st = s.stance();
        s.legs.clear();
        s.legs.add(new Leg(st, p.getLocation().toBlockLocation()));
        c.bleeding = 0;
        show(p, s, c, "first aid: the whole turn");
        Sfx.at(p.getLocation(), "firstaid");
        return "first aid (the whole turn): the bleeding stops";
    }

    // ------------------------------------------------------------------ the keys
    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        State s = states.get(p.getUniqueId());
        if (s == null) return;
        if (e.getHand() != EquipmentSlot.HAND) { if (!s.env) e.setCancelled(true); return; }   // the left hand acts by the right one's click, no shield raised by the key
        e.setCancelled(true);
        if (s.env) return;   // the Pip-Boy and the active items: FalloutakPlugin.onUse
        Character c = pl.character(p);
        String id = id(e.getItem());
        boolean right = e.getAction() == Action.RIGHT_CLICK_AIR || e.getAction() == Action.RIGHT_CLICK_BLOCK;
        boolean left = e.getAction() == Action.LEFT_CLICK_AIR || e.getAction() == Action.LEFT_CLICK_BLOCK;
        long now = System.currentTimeMillis();
        if (left && now - s.lastLeft < 150) return;     // the swing after an attack on an entity: handled there
        if (right && now - s.lastRight < 150) return;   // the use after a right click on an entity: handled there
        if (left) s.lastLeft = now;
        if (right) s.lastRight = now;
        if (s.enemyTurn) { show(p, s, c, "the raiders' turn: wait"); return; }
        if (s.flight != null) { drones.click(p, s, c, id, left, right); return; }   // TODO 28: his clicks are the drone's
        if (id.equals("end")) { endTurn(p, s, c); return; }
        Weapon w = weapon(id);
        if (w != null) {
            if (right) nextMode(p, s, c, w);
            else if (left) act(p, s, c, w);
            return;
        }
        if (right && quickItem(id)) useItem(p, s, c, id);
        else if (right && id.isEmpty() && s.own && onBelt(p.getInventory().getHeldItemSlot())) useBelt(p, s, c, p.getInventory().getHeldItemSlot());
        else show(p, s, c, null);
    }

    /**
     * The clock: the player's turn ends, a round of bleeding (his and the raiders'), then every raider able to act takes his turn
     * ({@link Raiders}), then the player's next turn. Any click, at an enemy too.
     */
    private void endTurn(Player p, State s, Character c) {
        if (s.enemyTurn) { show(p, s, c, "the raiders' turn: wait"); return; }
        if (s.flight != null) drones.back(p, s, c, "your turn ends");   // TODO 28: back in his body first
        walked(p, s);
        Log.write(Log.who(p), "ends his turn" + (s.fight == null ? "" : " (round " + s.fight.round + ")") + ": " + Math.max(0, s.ap) + " AP left, HP " + c.hp + " / " + c.hpMax() + ", " + Rules.STANCES[s.stance()] + " at " + Log.spot(p.getLocation()));
        String hot = Flaws.turn(c, Math.max(0, s.ap));   // TODO 52
        if (!hot.isEmpty()) c.news.add(hot);
        Subdue.wearsOff(s);   // TODO 175: the flash
        s.carry = Math.max(0, s.ap);   // 05d round 7: the unused AP, carried into the next turn (at most the max)
        s.faceYaw = p.getLocation().getYaw();   // 05c §11: facing = where he looks as his turn ends
        s.ap = s.apAtAnchor = 0;
        Sfx.to(p, "turn.end");
        pl.zones.apply(c, p);
        Hud.round(c, rnd);   // bleeding, breathing, the gas (03b §3c)
        pl.zones.reach(++s.sceneRound);   // the clouds count down once a round of the scene (Marek 11-18, round 24)
        c.minuteAcc += 0.1;   // a round = 6 s of game time (Marek 11-16: time stands still between the rounds)
        c.fighting = true;    // 04 §3.1, §3.3: an hour that ends in a fight is hard work
        while (c.minuteAcc >= 60) { c.minuteAcc -= 60; Hud.hour(c); }
        c.fighting = false;
        String body = c.takeNews();
        if (body != null) Log.send(p, Component.text(body + ".", NamedTextColor.GOLD));
        if (c.dead || c.inArrest() && !Capers.fightsOn(c) && !BeastGifts.headless(c)) { died(p, s, c, false); return; }
        Fight f = s.fight;
        f.done.add(p.getUniqueId());
        s.enemyTurn = true;   // he waits: for the others, then for the enemies
        Capers.rolls(s);
        if (!partyMaybeDone(f)) {
            Log.send(p, Component.text("Your turn is over: waiting for the others.", NamedTextColor.GRAY));
            show(p, s, c, "waiting for the others");
        }
    }

    /**
     * The fight's XP, once (06b §3 and §5.4.1; 09d rounds 3-4): EVERY ENEMY BEATEN gives his kill XP ({@link Rules#killXp}: by the harm he can do before he dies) to the team, whoever
     * beat him (Marek 11-24: *"kills made by other dangers pay you no XP" - I would count that, because you may have used them to kill
     * others and running away gives full XP already.*); one that got away pays nothing; when the whole party got away at the edge alive,
     * every group it never touched was SLIPPED PAST = resolved without killing on the battle map = its full kill XP (Marek 11-23: *"When
     * you resolve the encounter non-lethaly on the battle map, you get the full kill XP."*). The players on the field at the end get ITS
     * BODIES to loot, one by one ({@link Loot}; Marek 11-24: *"allow to loot every killed/downed creature"*).
     */
    void settle(Fight f, boolean slippedPast) {
        if (f.settled) return;
        f.settled = true;
        for (UUID u : f.members) { Player q = pl.getServer().getPlayer(u); if (q != null) Achievements.fightOver(pl.character(q)); }   // TODO 114: All Too Easy off
        List<Player> team = new ArrayList<>();
        for (UUID u : f.members) { Player q = pl.getServer().getPlayer(u); if (q != null) team.add(q); }
        List<Long> hps = new ArrayList<>();   // their kill XP (TODO 41)
        Map<Integer, Boolean> groupTouched = new HashMap<>(), groupStanding = new HashMap<>();
        for (Target t : f.targets.values()) {
            groupTouched.merge(t.group, t.touched, Boolean::logicalOr);
            groupStanding.merge(t.group, !t.outOfIt(), Boolean::logicalOr);
        }
        int slipped = 0, byOthers = 0;
        for (Target t : f.targets.values()) {
            if (t.escaped || t.paid) continue;   // an ally of convenience was paid when he turned (09d round 5)
            boolean beaten = t.outOfIt();
            if (beaten) { hps.add(xpOf(t)); if (!t.byParty) byOthers++; }
            else if (slippedPast && !t.flees && !groupTouched.getOrDefault(t.group, false) && groupStanding.getOrDefault(t.group, false)) { hps.add(xpOf(t)); slipped++; }
        }
        if (pl.roster != null && !hps.isEmpty() && !team.isEmpty()) {
            java.util.Set<UUID> half = new java.util.HashSet<>();   // TODO 114: Students in Temptation
            for (Player q : team) if (Achievements.halfXp(pl.character(q), f.negotiable)) half.add(q.getUniqueId());
            String r = pl.roster.killAward(team, hps, slipped > 0 ? "an encounter slipped past on the battle map" : f.them + " beaten", half);
            for (Player q : team) Log.send(q, Component.text((slipped > 0 ? "Slipped past " + slipped + " unharmed: their full kill XP. " : "")
                    + (byOthers > 0 ? byOthers + " fell to the other dangers: theirs counts too. " : "") + r, NamedTextColor.GREEN));
        }
        if (slippedPast || f.field == null) return;   // whoever left the field left the bodies; the demo has none
        List<Player> here = players(f);
        if (here.isEmpty()) return;
        int n = Loot.collect(f, rnd);
        if (n > 0) for (Player q : here) Log.send(q, Component.text("The field is yours: " + n + " bod" + (n == 1 ? "y" : "ies")
                + " to loot (" + (Loot.indoors(pl, q) ? "Actions" : "the Travel menu") + ": The field): search, butcher (Survival), treat or take samples (Medicine).", NamedTextColor.GOLD));
    }

    /** A player at the battle map's edge gets away (09d round 3: *"get out of the map by going to the edge (just like hunted animals)"*). */
    static boolean atEdge(org.bukkit.util.BoundingBox f, Location l) {
        return f != null && (l.getBlockX() <= f.getMinX() + 1 || l.getBlockX() >= f.getMaxX() - 2 || l.getBlockZ() <= f.getMinZ() + 1 || l.getBlockZ() >= f.getMaxZ() - 2);
    }

    /** Ends the player's turn as the clock does (the tests, and the menus). */
    void endTurnFor(Player p) { State s = states.get(p.getUniqueId()); if (s != null) endTurn(p, s, pl.character(p)); }

    /**
     * THE ROUND'S ORDER (05-BATTLE §1, RULED 11-14: *"from round 2 everyone by Sequence"*; 11-13: the shared turn *"is only here to speed
     * up combat. It is not needed for players to wait for one other when there are no enemies with initiative between them."*; Marek
     * 11-30: Baldur's Gate 3's way, *"So yes."*): in round 1, and while a talk is on, the sides (the one who starts first, then the
     * other); from round 2 every figure by its Initiative (a player's sheet; a figure's 2 × PE), neighbours of one side as one block:
     * the party's players at once, then its thinking drones; the others one by one; a tie to the party [mine]. Each round anew.
     */
    List<TurnBlock> order(Fight f) {
        List<Player> ps = players(f);
        List<UUID> mine = new ArrayList<>(), ai = new ArrayList<>();
        for (UUID u : f.dummies) {
            Target t = f.targets.get(u);
            if (t == null || t.dead || t.escaped || t.wheels != null) continue;
            if (t.owner == null) ai.add(u);
            else if (Programs.alone(t.own)) mine.add(u);   // a player's other drones act in his turn, flown by him
        }
        ai.sort(Comparator.comparingInt((UUID u) -> -initiative(f.targets.get(u))));
        List<TurnBlock> out = new ArrayList<>();
        if (f.round <= 1 && !f.awake || f.talk != null) {
            List<UUID> party = new ArrayList<>();
            for (Player q : ps) party.add(q.getUniqueId());
            party.addAll(mine);
            TurnBlock us = new TurnBlock(true, party), them = new TurnBlock(false, ai);
            if (f.round <= 1 && f.enemiesFirst) {
                List<UUID> wary = new ArrayList<>();   // TODO 59, Cautious Nature: never surprised, he acts before them
                for (Player q : ps) if (!ai.isEmpty() && Feats.is(pl.character(q), "Cautious Nature")) wary.add(q.getUniqueId());
                if (!wary.isEmpty()) { out.add(new TurnBlock(true, wary)); party.removeAll(wary); }
                if (!ai.isEmpty()) out.add(them);
                if (!party.isEmpty()) out.add(us);
            }
            else { out.add(us); if (!ai.isEmpty()) out.add(them); }
            return out;
        }
        record Slot(UUID u, int key, boolean party) {}
        List<Slot> all = new ArrayList<>();
        for (Player q : ps) all.add(new Slot(q.getUniqueId(), pl.character(q).initiative(), true));
        for (UUID u : mine) all.add(new Slot(u, initiative(f.targets.get(u)), true));
        for (UUID u : ai) {   // the 200th, Beast Companion: his animal acts right after him
            Target t = f.targets.get(u);
            Player m = t.beastOf == null ? null : pl.getServer().getPlayer(t.beastOf);
            all.add(new Slot(u, m != null && ps.contains(m) && pl.character(m).hasPerk("Beast Companion") ? pl.character(m).initiative() : initiative(t), false));
        }
        all.sort(Comparator.comparingInt((Slot x) -> -x.key()).thenComparing(x -> !x.party()));
        for (Slot x : all) {
            TurnBlock last = out.isEmpty() ? null : out.get(out.size() - 1);
            if (last != null && last.party() == x.party()) last.who().add(x.u());
            else { List<UUID> l = new ArrayList<>(); l.add(x.u()); out.add(new TurnBlock(x.party(), l)); }
        }
        return out;
    }

    /** A figure's Initiative: 2 × its Perception (Fallout 2's Sequence). */
    static int initiative(Target t) { return t == null ? 0 : Rules.initiative(t.a); }

    /** The fight's start (the battle map, the GM's fights): round 1's order, the side that starts first (the players already have their turns). */
    void begin(Fight f) {
        for (Player q : players(f)) Achievements.remind(pl, q, "fight");   // TODO 102: what could apply in a fight
        f.blocks.clear();
        f.blocks.addAll(order(f));
        f.block = 0;
        if (f.blocks.isEmpty()) return;
        TurnBlock b0 = f.blocks.get(0);
        if (b0.party()) { f.turn.clear(); for (Player q : players(f)) if (b0.who().contains(q.getUniqueId())) f.turn.add(q.getUniqueId()); Tape.turn(this, f, turnOf(f)); }
        else enemyPhase(f, b0.who(), null, () -> nextBlock(f));
    }

    /** TODO 114, All Too Easy: his side's dead (players and allies) against the enemies' dead, at each round's start. */
    void allTooEasy(Fight f) {
        int ours = f.died.size(), theirs = 0;
        for (Target t : f.targets.values()) if (t.dead && t.wheels == null) { if (t.ally) ours++; else theirs++; }
        for (Player q : players(f)) Achievements.allTooEasy(pl.character(q), ours, theirs);
    }

    /** The round's next block, or the next round's first (its order from the Initiatives then). */
    void nextBlock(Fight f) {
        if (f.over || players(f).isEmpty()) return;
        if (++f.block >= f.blocks.size()) {
            f.round++;
            allTooEasy(f);   // TODO 114
            f.blocks.clear();
            f.blocks.addAll(order(f));
            f.block = 0;
            if (f.blocks.isEmpty()) return;
        }
        TurnBlock b = f.blocks.get(f.block);
        if (b.party()) partyPhase(f, b);
        else enemyPhase(f, b.who(), null, () -> nextBlock(f));
    }

    /** The party's block is over once each of its players has ended his turn: its thinking drones, then the next block. */
    boolean partyMaybeDone(Fight f) {
        List<Player> ps = players(f);
        if (ps.isEmpty()) return false;
        if (f.blocks.isEmpty()) {   // a fight begun on the party's turn without begin() (the demo, the environment's rounds)
            f.blocks.addAll(order(f));
            f.block = 0;
            for (int i = 0; i < f.blocks.size(); i++) if (f.blocks.get(i).party()) { f.block = i; break; }
            f.turn.clear();
            for (Player q : ps) f.turn.add(q.getUniqueId());
        }
        for (Player q : ps) if (f.turn.contains(q.getUniqueId()) && !f.done.contains(q.getUniqueId())) return false;
        partyDone(f, ps);
        return true;
    }

    private void partyDone(Fight f, List<Player> ps) {
        boolean last = true;   // the round's last party block: the enemies bleed and the drones' batteries run, once a round
        for (int i = f.block + 1; i < f.blocks.size(); i++) if (f.blocks.get(i).party()) last = false;
        if (last) {
            List<String> them = new ArrayList<>();
            for (var en : f.targets.entrySet()) {
                Target t = en.getValue();
                Entity e = pl.getServer().getEntity(en.getKey());
                if (t.dead || t.escaped || !(e instanceof LivingEntity le)) continue;
                if (t.bleeding > 0) {
                    t.blood = Math.max(0, t.blood - t.bleeding);
                    if (t.blood < 0.2 * 4 * t.hpMax) { t.dead = true; them.add(t.name + " bled out (Deadly Anemia: under 20 % Blood)"); }
                    else them.add(t.name + " bleeds: Blood " + Txt.f(t.blood) + " / " + 4 * t.hpMax);
                }
                label(le, t);
            }
            if (!them.isEmpty()) tell(f, String.join("; ", them) + ".", NamedTextColor.GRAY);
            drones.roundOver(f);   // TODO 28: the round on the drones' batteries
        }
        Player q0 = ps.get(0);
        if (checkOver(q0, states.get(q0.getUniqueId()), pl.character(q0))) return;
        if (f.talk != null && talkStep(f)) return;
        List<UUID> mine = new ArrayList<>();   // the block's thinking drones: their own turn after its players' (TODO 28)
        if (f.block >= 0 && f.block < f.blocks.size()) for (UUID u : f.blocks.get(f.block).who()) if (f.targets.containsKey(u)) mine.add(u);
        f.turn.clear();
        if (!mine.isEmpty()) enemyPhase(f, mine, "your drones' turn", () -> nextBlock(f));
        else nextBlock(f);
    }

    /**
     * The talk at the end of the party's turn (09d round 4): it goes wrong (they shoot first: their turn follows), it ends well (the
     * talkers go their way for their full kill XP; true when that ended the fight), or it goes on (the talkers hold in their turn).
     */
    boolean talkStep(Fight f) {
        Talk k = f.talk;
        if (k.failAt > 0 && f.round >= k.failAt) {
            endTalk(f);
            tell(f, "THE TALK GOES WRONG (" + k.speakerName + ": " + k.check + "): " + k.who + (k.beasts ? " bare their teeth. They attack first."
                    : " go for their guns. They shoot first."), NamedTextColor.RED);
            return false;
        }
        if (k.failAt == 0 && f.round >= TALK_ROUNDS) {
            List<Long> hps = new ArrayList<>();
            for (var en : f.targets.entrySet()) {
                Target t = en.getValue();
                if (!t.talking) continue;
                hps.add(xpOf(t));
                t.talking = false;
                t.escaped = true;   // they go their way
                Entity e = pl.getServer().getEntity(en.getKey());
                if (e != null) e.remove();
            }
            f.talk = null;
            List<Player> team = new ArrayList<>();
            for (UUID u : f.members) { Player q = pl.getServer().getPlayer(u); if (q != null) team.add(q); }
            String r = pl.roster != null && !team.isEmpty() && !hps.isEmpty() ? pl.roster.killAward(team, hps, "talked down on the battle map") : "";
            tell(f, "TALKED DOWN (" + k.speakerName + ": " + k.check + "): " + k.who + (k.beasts ? " back off" : " lower their guns") + " and go their way. Resolved without killing: "
                    + "their full kill XP. " + r, NamedTextColor.GREEN);
            List<Player> ps = players(f);
            if (ps.isEmpty()) return true;
            Player q0 = ps.get(0);
            return checkOver(q0, states.get(q0.getUniqueId()), pl.character(q0));
        }
        tell(f, "The talk goes on (" + k.speakerName + " talks; round " + f.round + " of " + TALK_ROUNDS + "): get into position. An attack now catches "
                + k.who + " off guard (+" + TALK_SURPRISE + " to hit them this turn).", NamedTextColor.YELLOW);
        return false;
    }

    /** A player attacks in the middle of the talk: it is over and the talkers are caught off guard until the party's turn ends. */
    void breakTalk(Fight f, Player p) {
        Talk k = f.talk;
        if (k == null) return;
        for (Target t : f.targets.values()) if (t.talking) { t.talking = false; t.surprised = true; }
        f.talk = null;
        Travel.struckFirst();   // 09d round 6: struck first, they shoot on sight from now on
        tell(f, p.getName() + " strikes in the middle of the talk: " + k.who + " are caught off guard (+" + TALK_SURPRISE + " to hit them for the rest of "
                + "your turn).", NamedTextColor.GOLD);
    }

    /** The talk is over without a word more (it went wrong, or another danger fell on the talkers). */
    void endTalk(Fight f) {
        for (Target t : f.targets.values()) t.talking = false;
        f.talk = null;
    }

    /**
     * THE GM's ATTACK (09d round 5, Marek 11-24: *"give there option for GM to trigger the enemy attack first"*): the talk goes wrong at
     * once; every player's turn ends where it stands, and the talkers act first.
     */
    String gmAttack(Fight f) {
        Talk k = f.talk;
        if (k == null || f.over) return "! no talk is going on";
        k.failAt = Math.max(1, f.round);
        f.forced = true;   // 05 §5: the GM's word: they attack even a stronger party
        tell(f, "THE GM: the talk breaks off at once. " + k.who + " go for their weapons.", NamedTextColor.RED);
        for (Player q : players(f)) if (!f.done.contains(q.getUniqueId())) endTurnFor(q);
        return "The talk breaks off: they act first.";
    }

    /**
     * ANOTHER DANGER FALLS ON THE MAP DURING THE TALK (09d rounds 5-6): while nobody shoots yet (the talk still on, whatever its check;
     * Marek 11-24: *"if they do not yet shoot each other, common enemy will make them into allies"*) the talkers become ALLIES OF
     * CONVENIENCE: they turn on the newcomers, never on the party, and the talk counts as resolved without killing (their full kill XP,
     * once). A talk that went wrong is over already (they shoot). {@code attacker} = the newcomers' group.
     */
    void allies(Fight f, int attacker) {
        Talk k = f.talk;
        if (k == null) return;
        List<Long> hps = new ArrayList<>();
        int g = -1;
        for (var en : f.targets.entrySet()) {
            Target t = en.getValue();
            if (!t.talking || t.group == attacker) continue;
            t.talking = false;
            t.ally = true;
            t.paid = true;
            g = t.group;
            hps.add(xpOf(t));
            Entity e = pl.getServer().getEntity(en.getKey());
            if (e instanceof LivingEntity le) label(le, t);
        }
        f.talk = null;
        if (g < 0) return;
        List<Player> team = new ArrayList<>();
        for (UUID u : f.members) { Player q = pl.getServer().getPlayer(u); if (q != null) team.add(q); }
        String r = pl.roster != null && !team.isEmpty() && !hps.isEmpty() ? pl.roster.killAward(team, hps, "allies of convenience on the battle map") : "";
        tell(f, "ALLIES OF CONVENIENCE: another danger falls on the map, and " + k.who + " (still talking with " + k.speakerName + ") turn their weapons on it. "
                + "Resolved without killing: their full kill XP. " + r, NamedTextColor.GREEN);
    }

    /** RULED 12-08 (8), the 200th: the trained animals he leads that know how to attack come into the fight beside him, on the party's side (the AI drives them). */
    void deployBeasts(Player p, State s) {
        if (s == null || s.fight == null) return;
        int k = 5;
        for (Production.Beast own : Training.with(pl.production, p.getUniqueId().toString())) {
            Training.Kind kd = Training.kind(own);
            Arena.Foe foe = kd == null || kd.foe() == null || !Training.knows(own, Training.Task.FIGHT) ? null : Arena.statblock(kd.foe());
            if (foe == null) continue;
            Location at = PlayerDrones.beside(p, k++);
            String name = own.name + " (" + kd.one() + ")";
            LivingEntity e = Arena.spawn(p.getWorld(), foe, at, name);
            boolean loves = pl.character(p).has("Animal Husbandry");   // TODO 59: twice what its levels bring; one fight in twenty it panics
            Target t = Training.figure(own, name, rnd, loves ? 2 : 1);   // the 201st: by its level
            Company.weaken(t, "beast:" + own.id);   // the 217th: what hunger and thirst left of it
            if (loves && rnd.nextInt(100) < 5) { t.flees = true; Log.send(p, Component.text(name + " panics and will not fight today.", NamedTextColor.GOLD)); }
            t.ally = true;
            t.paid = true;   // the party's own: no kill XP for it
            t.beastOf = p.getUniqueId();
            t.beastId = own.id;
            t.group = Npcs.group(Npcs.Side.PARTY);
            t.field = s.fight.field;
            s.fight.dummies.add(e.getUniqueId());
            s.fight.targets.put(e.getUniqueId(), t);
            label(e, t);
            Log.send(p, Component.text(own.name + " came along: it fights beside you (Q: whom it attacks, or to heel).", NamedTextColor.GREEN));
        }
        Waters.join(this, p, s);   // TODO 94: the one of theirs that lives in the water here
    }

    /** TODO 230: the robots that walk with him and have a program for the fight come into it beside him ({@link Programs}). */
    void deployRobots(Player p, State s) {
        if (s == null || s.fight == null || pl.roster == null) return;
        int k = 9;
        for (Population.Person r : Programs.running(pl.roster.pop, Programs.Task.FIGHT, p.getUniqueId().toString())) {
            LivingEntity e = Arena.spawn(p.getWorld(), Arena.FOES.get(r.from), PlayerDrones.beside(p, k++), r.name);
            Target t = Programs.figure(pl.roster.pop, r, rnd);
            Company.weaken(t, "robot:" + r.name);
            t.ally = true;
            t.paid = true;   // the party's own: no kill XP for it
            t.beastOf = p.getUniqueId();
            t.group = Npcs.group(Npcs.Side.PARTY);
            t.field = s.fight.field;
            s.fight.dummies.add(e.getUniqueId());
            s.fight.targets.put(e.getUniqueId(), t);
            label(e, t);
            Log.send(p, Component.text(r.name + " walks into the fight beside you (Q: whom it attacks, or to heel).", NamedTextColor.GREEN));
        }
    }

    /** The 214th: one word to all that follow him, beasts, robots, risen: at the dearest one's cost, once ({@code on} null: to heel, or let go). */
    String orderAll(Player p, UUID on, boolean heel) {
        State s = state(p);
        if (s == null || s.fight == null) return "! only in a fight";
        if (s.enemyTurn) return "! their turn: wait";
        List<UUID> mine = Training.pack(s.fight, p.getUniqueId());
        if (mine.isEmpty()) return "! nobody of yours is there to hear you";
        Target o = on == null ? null : s.fight.targets.get(on);
        if (on != null && (o == null || !o.inFight() || o.ally)) return "! nobody to attack there";
        Character c = pl.character(p);
        int ap = 0;
        for (UUID u : mine) ap = Math.max(ap, Training.wordAp(c, s.fight.targets.get(u)));
        if (!pay(p, s, c, ap, "a word to all of yours")) return "! not enough AP (" + ap + ")";
        List<String> who = new ArrayList<>();
        for (UUID u : mine) {
            Target t = s.fight.targets.get(u);
            String wild = Risen.is(t) ? Risen.order(c, t, rnd) : null;   // TODO 47: each of the risen may slip the leash
            if (wild != null) { tell(s.fight, wild, NamedTextColor.RED); continue; }
            t.setOn = on;
            t.heel = heel;
            who.add(t.name);
        }
        String said = String.join(", ", who) + (o != null ? ": at " + o.name + "." : heel ? ": to heel." : ": each picks its own prey.");
        show(p, s, c, said);
        return said;
    }

    /** The 200th: its master sets a trained animal on somebody ({@code on}), or calls it to heel, or lets it go ({@link Training#ORDER_AP} AP). */
    String orderBeast(Player p, UUID beast, UUID on, boolean heel) {
        State s = state(p);
        if (s == null || s.fight == null) return "! only in a fight";
        if (s.enemyTurn) return "! their turn: wait";
        Target t = s.fight.targets.get(beast), o = on == null ? null : s.fight.targets.get(on);
        if (t == null || !p.getUniqueId().equals(t.beastOf) || t.dead || t.escaped) return "! it is not there to hear you";
        if (on != null && (o == null || !o.inFight() || o.ally)) return "! nobody to attack there";
        int ap = Training.wordAp(pl.character(p), t);
        if (!pay(p, s, pl.character(p), ap, "a word to " + t.name)) return "! not enough AP (" + ap + ")";
        String wild = Risen.is(t) ? Risen.order(pl.character(p), t, rnd) : null;   // TODO 47
        if (wild != null) {
            if (pl.getServer().getEntity(beast) instanceof LivingEntity le) label(le, t);
            tell(s.fight, wild, NamedTextColor.RED);
            show(p, s, pl.character(p), "it goes wild");
            return wild;
        }
        t.setOn = on;
        t.heel = heel;
        String said = o != null ? t.name + " goes for " + o.name + "." : heel ? t.name + " stays at heel." : t.name + " picks its own prey.";
        show(p, s, pl.character(p), said);
        return said;
    }

    /** RULED 12-08 (8): the enemy animals within his reach that could be tamed in the fight (Q). */
    List<UUID> tamableNear(Player p, State s) {
        List<UUID> l = new ArrayList<>();
        if (s == null || s.fight == null) return l;
        for (var en : s.fight.targets.entrySet()) {
            Target t = en.getValue();
            if (t.dead || t.escaped || t.ally || !Taming.tamable(t.foe)) continue;
            Entity e = pl.getServer().getEntity(en.getKey());
            if (e == null || !e.getWorld().equals(p.getWorld()) || e.getLocation().distance(p.getLocation()) > Taming.FIGHT_REACH) continue;
            l.add(en.getKey());
        }
        return l;
    }

    /** RULED 12-08 (8) (*"taming animals during fight"*): Biology against its need in a fight ({@link Taming#fightNeed}), its AP; it
     *  turns on its own and pays its kill XP. */
    String tameInFight(Player p, UUID id) {
        State s = state(p);
        if (s == null || s.fight == null) return "! taming in a fight is one of the fight's actions";
        if (s.enemyTurn) return "! their turn: wait";
        Target t = s.fight.targets.get(id);
        if (t == null || !tamableNear(p, s).contains(id)) return "! nothing to tame within " + Txt.f(Taming.FIGHT_REACH) + " blocks";
        Character c = pl.character(p);
        int need = Taming.fightNeed(t.foe);
        if (t.maddened) return Taming.tameInFight(t, c.skill("Biology"), c, Try.dice);
        if (!pay(p, s, c, Taming.FIGHT_AP, "taming " + t.name)) return "! not enough AP (" + Taming.FIGHT_AP + ")";
        long xp = xpOf(t);
        String r = Taming.tameInFight(t, c.skill("Biology"), c, Try.dice);
        if (!t.tamed) { tell(s.fight, p.getName() + " tries to tame " + t.name + ": " + r.substring(2) + ".", NamedTextColor.RED); show(p, s, c, "not tamed (" + Taming.FIGHT_AP + " AP)"); return r; }
        Entity e = pl.getServer().getEntity(id);
        if (e instanceof LivingEntity le) label(le, t);
        String award = pl.roster != null ? pl.roster.killAward(List.of(p), List.of(xp), t.name + " tamed in the fight") : "";
        tell(s.fight, p.getName() + " tames " + t.name + " in the middle of the fight: it turns on its own. " + award, NamedTextColor.GREEN);
        show(p, s, c, t.name + " tamed (" + Taming.FIGHT_AP + " AP)");
        checkOver(p, s, c);   // the last enemy tamed: the fight is over
        return r;
    }

    /** A NEUTRAL figure (the GM's tools, `Npcs`): it holds as a talker does, but outside any talk; it does not keep the fight going. */
    static boolean neutral(Fight f, Target t) { return t.talking && f.talk == null; }

    /** A player attacks a neutral figure (the GM's tools): its whole group fights from now on. */
    void provoke(Fight f, int group, Player p) {
        for (var en : f.targets.entrySet()) {
            Target t = en.getValue();
            if (t.group != group || !neutral(f, t)) continue;
            t.talking = false;
            Entity e = pl.getServer().getEntity(en.getKey());
            if (e instanceof LivingEntity le) label(le, t);
        }
        tell(f, p.getName() + " attacks the neutral ones: they fight back.", NamedTextColor.RED);
    }

    /** Whether a figure is in a fight that is not over (the GM's followers stand still in it: the battle moves them). */
    boolean figureInFight(UUID u) {
        for (State s : states.values()) if (s.fight != null && !s.fight.over && s.fight.targets.containsKey(u)) return true;
        return false;
    }

    /** A player attacks an ally of convenience: the whole group is hostile again (their XP was paid already). */
    void betray(Fight f, int group, Player p) {
        boolean any = false;
        for (var en : f.targets.entrySet()) {
            Target t = en.getValue();
            if (t.group != group || !t.ally) continue;
            t.ally = false;
            any = true;
            Entity e = pl.getServer().getEntity(en.getKey());
            if (e instanceof LivingEntity le) label(le, t);
        }
        if (any) tell(f, p.getName() + " attacks the allies: they are enemies again.", NamedTextColor.RED);
    }

    /** The enemies' turn, each in Sequence order, at the player nearest to him; then {@code then}. */
    void enemyPhase(Fight f, Runnable then) { enemyPhase(f, null, null, then); }

    /**
     * A block of the others in turn ({@code who} in its order; null = every figure by Sequence), or the party's thinking drones'
     * ({@code label}); then {@code then}.
     */
    void enemyPhase(Fight f, List<UUID> who, String label, Runnable then) {
        f.enemyPhase = true;
        if (label == null) for (Target t : f.targets.values()) t.surprised = false;   // caught off guard only in the party's turn of the attack
        String what = label != null ? label : f.them + "' turn";
        for (Player q : players(f)) {
            State sq = states.get(q.getUniqueId());
            sq.enemyTurn = true;
            Capers.rolls(sq);
            sq.round = f.round;
            Log.send(q, Component.text("Round " + f.round + ": " + what + ".", label != null ? NamedTextColor.GREEN : NamedTextColor.RED));
            show(q, sq, pl.character(q), what);
        }
        raiders.run(f, who, label == null, () -> { f.enemyPhase = false; then.run(); });
    }

    /** The party's turn: every player in the fight at once. */
    void partyPhase(Fight f) { partyPhase(f, null); }

    /** A party block: its players' turns at once; the party's others wait for theirs ({@code b} null = every player). */
    void partyPhase(Fight f, TurnBlock b) {
        f.done.clear();
        List<Player> ps = players(f);
        if (ps.isEmpty()) return;
        Player q0 = ps.get(0);
        if (checkOver(q0, states.get(q0.getUniqueId()), pl.character(q0))) return;
        f.turn.clear();
        for (Player q : ps) if (b == null || b.who().contains(q.getUniqueId())) f.turn.add(q.getUniqueId());
        if (f.turn.isEmpty()) { partyDone(f, ps); return; }   // its players all gone: its drones, then on
        List<String> names = new ArrayList<>();
        for (Player q : ps) if (f.turn.contains(q.getUniqueId())) names.add(q.getName());
        for (Player q : ps) {
            State sq = states.get(q.getUniqueId());
            if (f.turn.contains(q.getUniqueId())) { newTurn(q, sq, pl.character(q)); continue; }
            sq.enemyTurn = true;   // a later slot of the order: he waits
            Capers.rolls(sq);
            Log.send(q, Component.text("Round " + f.round + ": " + String.join(", ", names) + " (their Initiative first): wait for your turn.", NamedTextColor.GRAY));
            show(q, sq, pl.character(q), String.join(", ", names) + "' turn: wait");
        }
        Tape.turn(this, f, turnOf(f));   // the 237th: kept, the GM may come back to it
    }

    private String turnOf(Fight f) {
        List<String> n = new ArrayList<>();
        for (Player q : players(f)) if (f.turn.contains(q.getUniqueId())) n.add(q.getName());
        return n.isEmpty() ? "the players' turn" : String.join(", ", n) + (n.size() == 1 ? "'s turn" : "' turn");
    }

    /** The player's turn again: full AP (none if a crit or a fumble took this turn), the movement counted from here. */
    private void newTurn(Player p, State s, Character c) {
        if (!inBattle(p) || s.fight != null && s.fight.over) return;
        if (checkOver(p, s, c)) return;
        s.enemyTurn = false;
        if (s.fight != null) s.round = s.fight.round; else s.round++;   // the environment's own rounds have no fight
        if (s.burning) { s.burning = false; p.setVisualFire(false); }
        s.steadied = false;
        int st = s.stance();
        s.legs.clear();
        s.legs.add(new Leg(st, p.getLocation().toBlockLocation()));
        s.turnFrom = p.getLocation().toBlockLocation();   // TODO 26: a sneaker's sound counts from here
        s.attacked = false;
        s.loud = false;
        s.muffled = false;
        s.reach = 0;
        boolean out = c.unconscious();   // Oxygen 0 (03b §3c): no turn while it lasts
        boolean lost = s.lostTurns > 0 || out;
        if (s.lostTurns > 0) s.lostTurns--;
        StringBuilder up = new StringBuilder();   // the 236th: Unconscious fighter
        boolean wakes = s.fight != null && Capers.wakes(c, lost, () -> 1 + rnd.nextInt(10), up);
        if (up.length() > 0) tell(s.fight, c.name + ": " + up, wakes ? NamedTextColor.GOLD : NamedTextColor.GRAY);
        s.moveOnly = false;
        if (wakes) { out = false; lost = false; }
        else if (s.fight != null && BeastGifts.runs(c, lost)) { tell(s.fight, BeastGifts.told(c, lost), NamedTextColor.GOLD); s.moveOnly = true; out = false; lost = false; }   // TODO 272
        else if (up.length() > 0) lost = true;
        if (s.gaveUp) { lost = true; wakes = s.moveOnly = false; }   // 293
        if (Capers.rule("dodge")) s.carry = 0;
        String over = rageOver(p, s, c);   // a rage ends before the AP are counted: the crash's AP come at once
        if (over != null) { s.noAim = false; Log.send(p, Component.text(Cos.rageEnd(c, over), NamedTextColor.DARK_RED)); }
        if (c.has("Waste Roamer")) s.apLoss /= 2;   // TODO 59
        int shockAp = lost ? 0 : Math.min(c.apMax(), s.apLoss);   // 05d round 5: a shock last round
        s.apLoss = 0;
        Feats.tick(pl);   // TODO 59
        s.turnAt = p.getLocation().clone();
        if (s.fight != null) { if (s.fight.round <= 1) s.ownTurns = 0; Feats.turn(s, c, fallen(s.fight)); Feats.stranger(this, p, s, c); }
        if (lost) s.free = 0;
        int carry = lost ? 0 : Math.max(0, Math.min(s.carry, c.apMax()));   // 05d round 7: unused AP carried, at most the max
        s.ap = s.apAtAnchor = turnAp(wakes || s.moveOnly ? Capers.fullAp(c) : c.apMax(), s.carry, shockAp, lost) + (lost ? 0 : s.rally);   // TODO 57: a rally, even above the maximum
        s.rally = 0;
        s.carry = 0;
        Capers.rolls(s);
        if (carry > 0) Log.send(p, Component.text(carry + " AP carried over from your last turn.", NamedTextColor.GRAY));
        if (shockAp > 0) Log.send(p, Component.text("The shock still in your muscles: " + shockAp + " AP less this turn.", NamedTextColor.RED));
        Sfx.to(p, lost ? "ap.lacking" : "turn.start");
        String pass = s.env ? "end the round from the Pip-Boy" : "click the clock to pass it";
        Log.send(p, Component.text("Round " + s.round + ": your turn" + (out ? " (UNCONSCIOUS: " + pass + ")." : s.gaveUp ? " (you gave up)." : lost ? " (lost: " + pass + ")." : "."), NamedTextColor.AQUA));
        if (s.fight != null && s.fight.talk != null) {
            Talk k = s.fight.talk;
            Log.send(p, Component.text((p.getUniqueId().equals(k.speaker) ? "You talk to " + k.who : k.speakerName + " talks to " + k.who) + " (round " + s.round
                    + " of " + TALK_ROUNDS + "): move into position. An attack breaks the talk and catches them off guard; the talk can still go wrong.", NamedTextColor.YELLOW));
        }
        Lead.turn(this, p, s, c);
        if (s.gaveUp) { Held.wait(this, p, s); return; }
        show(p, s, c, out ? "unconscious" : lost ? "this turn is lost" : "your turn: " + s.ap + " AP" + (c.bleeding > 0 ? "; bleeding " + Txt.f(c.bleeding) + " Blood a round" : ""));
    }

    /** How many of the party's side have fallen (the players out of it, the allies dead or dying). */
    int fallen(Fight f) {
        if (f == null) return 0;
        int n = f.died.size();
        for (Target t : f.targets.values()) if (t.ally && !t.machine && (t.dead || t.dying())) n++;
        for (Player q : players(f)) if (pl.character(q).hp <= 0) n++;
        return n;
    }

    /** Why his rage ends at his turn (its rounds over, no foe in sight), or null while it goes on or there is none. */
    String rageOver(Player p, State s, Character c) {
        if (!Cos.raging(c)) return null;
        Cos.Option o = Cos.rager(c);
        if (s.fight == null) return "the fight is over";
        if (Cos.rageRounds(c, s.fight.round) >= o.rage().rounds()) return o.rage().rounds() + " rounds";
        return foeInSight(p, s, c) ? null : "no foe in sight";
    }

    /** A foe of his fight he could see: alive, not his, within his sight (Perception × {@link Senses#SEE}) and nothing between [mine]. */
    boolean foeInSight(Player p, State s, Character c) {
        double reach = c.attrs(false)[Rules.P] * Senses.SEE;
        for (var e : s.targets.entrySet()) {
            Target t = e.getValue();
            if (t.dead || t.ally || t.tamed || t.escaped) continue;
            Entity x = pl.getServer().getEntity(e.getKey());
            if (!(x instanceof LivingEntity l) || l.isDead() || !x.getWorld().equals(p.getWorld())) continue;
            if (x.getLocation().distance(p.getLocation()) <= reach && clearLine(p.getEyeLocation(), l.getEyeLocation())) return true;
        }
        return false;
    }

    /** A rage started in the fight (the fight's actions, Q): its AP paid, its own AP given at once (TODO 52, Berserk). */
    String rage(Player p, Character c) {
        State s = states.get(p.getUniqueId());
        if (s == null || s.fight == null) return "! only in a fight";
        Cos.Option o = Cos.rager(c);
        if (o == null) return "! no rage of yours";
        if (s.enemyTurn) return "! not your turn";
        if (s.ap < o.rage().ap()) return "! " + o.name() + " takes " + o.rage().ap() + " AP (you have " + s.ap + ")";
        int before = c.apMax();
        String r = Cos.rageStart(c, s.fight.round);
        if (r.startsWith("!")) return r;
        int delta = c.apMax() - before - o.rage().ap();
        s.ap += delta;
        s.apAtAnchor += delta;
        s.noAim = c.other("no_aim") > 0;
        Sfx.at(p.getLocation(), Sfx.body("hurt", c.female));
        show(p, s, c, o.name().toLowerCase(Locale.ROOT) + ": " + s.ap + " AP");
        return r;
    }

    private void nextMode(Player p, State s, Character c, Weapon w) {
        s.chi = chiLevel(c, w); s.sting = Evolution.stingReady(c); s.zaps = Bodies.zapsLeft(c);
        List<Mode> ms = modes(s, w, p.getLocation().toBlockLocation());
        mode(s, w, p.getLocation().toBlockLocation());
        int i = Math.min(s.mode.getOrDefault(w.kept, 0), ms.size() - 1);
        s.mode.put(w.kept, (i + 1) % ms.size());
        Sfx.to(p, "mode.next");
        show(p, s, c, null);
    }

    /** A left click on an entity in vanilla reach comes as an attack, not as a click: the same action, along the crosshair. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onAttack(PrePlayerAttackEntityEvent e) {
        Player p = e.getPlayer();
        State s = states.get(p.getUniqueId());
        if (s == null || s.env) return;
        e.setCancelled(true);
        s.lastLeft = System.currentTimeMillis();
        if (s.enemyTurn) { show(p, s, pl.character(p), "the raiders' turn: wait"); return; }
        String id = id(p.getInventory().getItemInMainHand());
        if (s.flight != null) { drones.click(p, s, pl.character(p), id, true, false); return; }   // TODO 28: the drone's attack
        Weapon w = weapon(id);
        if (w != null) act(p, s, pl.character(p), w);
        else if (id.equals("end")) endTurn(p, s, pl.character(p));
    }

    /** A right click on an entity: the weapon's next mode, or the quick item used (at that enemy); the item's own use after it is dropped. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onInteractEntity(PlayerInteractEntityEvent e) {
        Player p = e.getPlayer();
        State s = states.get(p.getUniqueId());
        if (s == null || s.env || e.getHand() != EquipmentSlot.HAND) return;
        e.setCancelled(true);
        long now = System.currentTimeMillis();
        if (now - s.lastRight < 150) return;
        s.lastRight = now;
        if (s.enemyTurn) { show(p, s, pl.character(p), "the raiders' turn: wait"); return; }
        String id = id(p.getInventory().getItemInMainHand());
        if (s.flight != null) { drones.click(p, s, pl.character(p), id, false, true); return; }   // TODO 28
        Weapon w = weapon(id);
        if (w != null) nextMode(p, s, pl.character(p), w);
        else if (quickItem(id)) useItem(p, s, pl.character(p), id);
        else if (id.isEmpty() && s.own && onBelt(p.getInventory().getHeldItemSlot())) useBelt(p, s, pl.character(p), p.getInventory().getHeldItemSlot());
        else if (id.equals("end")) endTurn(p, s, pl.character(p));   // Marek 11-14: end turn could not be clicked at an enemy
    }

    /** The dummies take no harm from anything. */
    @EventHandler
    public void onDummyHurt(EntityDamageEvent e) {
        for (State s : states.values()) if (s.dummies.contains(e.getEntity().getUniqueId())) { e.setCancelled(true); return; }
    }

    /** TODO 33 (every player action without a typed command): Q (the drop key) in a fight opens the fight's own actions (the pavise,
     *  a trap, a repair kit), and no control is dropped. */
    @EventHandler
    public void onDrop(org.bukkit.event.player.PlayerDropItemEvent e) {
        State s = states.get(e.getPlayer().getUniqueId());
        if (s == null || s.env) return;
        e.setCancelled(true);
        Menus.fightActions(e.getPlayer());
    }

    @EventHandler
    public void onSwap(PlayerSwapHandItemsEvent e) {
        State s = states.get(e.getPlayer().getUniqueId());
        if (s == null || s.env) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        if (s.flight != null) return;   // his hands are on the drone's controls
        String what = LeftHand.swap(this, p, s);   // the 287th
        if (!what.startsWith("!")) Sfx.at(p.getLocation(), "hands");
        show(p, s, pl.character(p), what.startsWith("! ") ? what.substring(2) : what);
    }

    @EventHandler
    public void onHeld(PlayerItemHeldEvent e) {
        State s = states.get(e.getPlayer().getUniqueId());
        if (s != null) pl.getServer().getScheduler().runTask(pl, () -> show(e.getPlayer(), s, pl.character(e.getPlayer()), null));
    }

    /**
     * Shift: the next stance, standing → crouched → prone → standing (Fallout Tactics' cost: 2 AP to or from a crouch, 4 straight
     * between standing and prone). A change is movement: back to a stance held earlier on this same block, with no step since,
     * undoes the changes after it and refunds their AP (a full round from standing on one block costs nothing).
     */
    @EventHandler
    public void onSneak(PlayerToggleSneakEvent e) {
        State s = states.get(e.getPlayer().getUniqueId());
        if (s == null || !e.isSneaking()) return;
        Player p = e.getPlayer();
        Character c = pl.character(p);
        if (s.enemyTurn) { show(p, s, c, "the raiders' turn: wait"); return; }
        if (s.flight != null || s.seat != null) return;   // TODO 28: flying his drone, shift takes it down (no stance); TODO 82: he sits
        Location at = p.getLocation().toBlockLocation();
        int cur = s.stance(), target = (cur + 1) % 3;
        // an undo: the latest earlier leg in that stance with no walking since it began
        for (int j = s.legs.size() - 2; j >= 0; j--) {
            int k = j + 1;   // every leg after j must be unwalked (the later ones were checked in the earlier turns of the loop)
            Location end = k + 1 < s.legs.size() ? s.legs.get(k + 1).from() : at;
            if (blocks(s.legs.get(k).from(), end) > 0) break;
            if (s.legs.get(j).stance() == target) {
                int undone = s.legs.size() - 1 - j;
                while (s.legs.size() > j + 1) s.legs.remove(s.legs.size() - 1);
                setAp(s, c, at);
                show(p, s, c, "back to " + Rules.STANCES[target] + ": " + undone + " stance change" + (undone > 1 ? "s" : "") + " refunded");
                return;
            }
        }
        int cost = Feats.stanceAp(c, cur, target);
        s.legs.add(new Leg(target, at));
        Sfx.at(p.getLocation(), "stance");
        if (spent(s, c, at) > s.apAtAnchor + free(s) + 1e-9) {
            s.legs.remove(s.legs.size() - 1);
            show(p, s, c, "not enough AP to go " + Rules.STANCES[target] + " (" + cost + " AP)");
            return;
        }
        setAp(s, c, at);
        show(p, s, c, "now " + Rules.STANCES[target] + " (" + cost + " AP; shift round to an earlier stance here to undo)");
    }

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        State s = states.get(e.getPlayer().getUniqueId());
        if (s == null) return;
        Player p = e.getPlayer();
        Character c = pl.character(p);
        boolean lifted = false;   // the 202nd: over a block up ahead of the car, before he runs into it
        if (s.seat != null && s.seat.drives && !s.enemyTurn) {
            Location up = wheels.climb(s, e.getFrom(), e.getTo());
            if (up != null) {
                e.setTo(up);
                lifted = true;
                if (blocks(e.getFrom().toBlockLocation(), up.toBlockLocation()) == 0) return;
            }
        }
        if (!e.hasChangedBlock()) return;   // looking around: the aim is read each tick (tickAim)
        if (s.enemyTurn) { e.setCancelled(true); show(p, s, c, "the raiders' turn: wait"); return; }
        Location to = e.getTo().toBlockLocation();
        if (s.flight != null) {   // TODO 28: he flies his drone: its link, its own AP, the drone follows him
            String no = drones.beyond(p, s, e.getTo());
            if (no != null) { e.setCancelled(true); show(p, s, c, no); return; }
        }
        if (s.seat != null) {   // TODO 82: the driver moves it, on its own blocks an AP
            String no = wheels.beyond(s, e.getTo());
            if (no == null && s.seat.drives && s.fight != null && atEdge(s.fight.field, to)) no = Chase.atEdge(this, p, s, to);   // the 201st: who follows him; the 202nd: the land goes on
            if (no != null) { e.setCancelled(true); show(p, s, c, no); return; }
        }
        if (s.flight == null && s.seat == null) {   // the 212th: their traps
            String no = Snares.stops(s, e.getFrom(), to);
            if (no != null) { e.setCancelled(true); show(p, s, c, no); return; }
        }
        int rung = s.flight == null && s.seat == null ? Climbing.rungs(e.getFrom(), to) : 0;   // TODO 117: a ladder's own AP
        int snag = rung + (s.flight == null && s.seat == null ? Overgrowth.snag(to.getBlock()) : 0);   // TODO 77: a thorn bush, the knotweed's canes
        if (spent(s, c, to) + snag > s.apAtAnchor + free(s) + 1e-9) {
            e.setCancelled(true);
            show(p, s, c, rung > 0 ? "no AP left to climb on (" + Climbing.LADDER_AP + " a block)" : snag > 0 ? "no AP left to push through that" : "no AP left to go further");
            return;
        }
        s.apAtAnchor -= snag;
        String torn = s.flight == null && s.seat == null ? Overgrowth.tears(c, to.getBlock()) : "";
        if (!torn.isEmpty()) Log.send(p, Component.text(torn, NamedTextColor.GRAY));
        String ate = s.flight == null && s.seat == null ? Slime.tread(s.fight, c, to.getBlock()) : "";   // TODO 77: the acid slug's trail
        if (!ate.isEmpty()) { Log.send(p, Component.text(ate, NamedTextColor.GRAY)); Items.writeArmour(p, c); }
        if (s.flight == null && s.seat == null) Spores.step(this, s.fight, to.getBlock(), p.getName());   // TODO 77: the puffballs
        setAp(s, c, to);
        if (s.flight != null) { drones.follow(p, s, e.getTo()); show(p, s, c, null); return; }   // the map's edge is his body's, not the drone's
        if (s.seat != null) { wheels.follow(p, s, e.getFrom(), e.getTo()); Location level = lifted ? null : wheels.level(s, e.getTo()); if (level != null) e.setTo(level); }
        if (s.fight != null && s.fight.land != null) Chase.border(p, s.fight, e.getFrom(), to);
        show(p, s, c, null);
        if (s.seat == null && s.fight != null && !s.fight.traps.isEmpty())   // the 212th, once he stands there
            pl.getServer().getScheduler().runTask(pl, () -> { if (states.get(p.getUniqueId()) == s) Snares.stepped(this, p, s, c, to); });
        if (s.fight != null && !s.fight.over && atEdge(s.fight.field, to)) {
            Fight f = s.fight;
            if (s.seat != null) {   // TODO 82: everybody aboard is away
                List<Player> all = wheels.away(p, s);
                pl.getServer().getScheduler().runTask(pl, () -> { for (Player q : all) if (inBattle(q) && states.get(q.getUniqueId()).fight == f) stop(q); });
                return;
            }
            f.fled.add(p.getUniqueId());
            tell(f, p.getName() + " gets away at the edge of the map.", NamedTextColor.YELLOW);
            pl.getServer().getScheduler().runTask(pl, () -> { if (inBattle(p) && states.get(p.getUniqueId()).fight == f) stop(p); });
        }
    }

    /** The same from a test: the player steps onto the map's edge (as onMove after a paid step). */
    boolean leaveAtEdge(Player p) {
        State s = states.get(p.getUniqueId());
        if (s == null || s.fight == null || s.fight.field == null || s.fight.over) return false;
        if (s.seat != null) { if (Chase.atEdge(this, p, s, p.getLocation()) != null) return false; for (Player q : wheels.away(p, s)) stop(q); return true; }
        s.fight.fled.add(p.getUniqueId());
        stop(p);
        return true;
    }

    @EventHandler
    public void onPack(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        State s = states.get(p.getUniqueId());
        if (s == null || e.getView().getTopInventory().getType() != InventoryType.CRAFTING) return;
        if (!s.env && LeftHand.dragged(e.getSlot(), e.getClickedInventory() == p.getInventory(), e.getClick())) {   // the 287th: F or Q outside the pack
            e.setCancelled(true);
            show(p, s, pl.character(p), "the left hand: F with the weapon in your hand, or Q");
            return;
        }
        if (s.packCharged) return;
        Character c = pl.character(p);
        if (s.enemyTurn) { e.setCancelled(true); show(p, s, c, "the raiders' turn: wait"); return; }
        if (!s.sleeveUsed && Achievements.has(c, "Stun Gun up the Sleeve") && Achievements.smallWeapon(e.getCurrentItem())) {   // TODO 114
            s.sleeveUsed = true;
            s.packCharged = true;
            show(p, s, c, "the weapon up your sleeve: 0 AP (once a fight)");
            return;
        }
        int packAp = Feats.packAp(c);   // TODO 59: Quick Pockets
        if (!pay(p, s, c, packAp, "the pack")) { e.setCancelled(true); return; }
        s.packCharged = true;
        show(p, s, c, "into the pack: " + packAp + " AP (once per opening)");
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        State s = states.get(e.getPlayer().getUniqueId());
        if (s != null) s.packCharged = false;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) { stop(e.getPlayer()); }

    /** In creative mode a left click breaks blocks at once: not during the demo. */
    @EventHandler
    public void onBreak(org.bukkit.event.block.BlockBreakEvent e) { if (inBattle(e.getPlayer())) e.setCancelled(true); }

    @EventHandler
    public void onPlace(org.bukkit.event.block.BlockPlaceEvent e) { if (inBattle(e.getPlayer())) e.setCancelled(true); }
}
