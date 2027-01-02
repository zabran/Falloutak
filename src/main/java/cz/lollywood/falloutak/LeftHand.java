package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * THE LEFT HAND (the 287th, Marek: <i>"how do you select the second gun? I think we need a slot for that, unless it is possible to bring it into shield slot. It should also not be possible to have 2 weapons
 * and shield"</i>): Minecraft's own off-hand slot holds ONE thing, a shield or a second weapon. What lies there when a fight begins is in his left hand; nothing there = the first shield of his pack comes up, as
 * ever. F puts the weapon of the right hand there and brings back what was there (0 AP, as changing hands); the shield on his back or up again {@link #STRAP_AP} AP [the AP the pavise's RULED 4, mine for this].
 * Whatever he then holds of the hotbar strikes together with it ({@link Battle#BOTH}). Until 0.395.0 the fight took the first two weapons of the pack and the first shield, all three.
 */
final class LeftHand {
    private LeftHand() {}

    /** The off hand in the inventory's numbering. */
    static final int SLOT = 40;
    static final int STRAP_AP = Battle.PAVISE_AP;
    /** The hotbar's places a weapon can be in, in a fight: the right hand's two and the belt. */
    private static final int LAST = Battle.BELT_LAST;

    /** The weapon this is, if one hand can use it, or null. */
    static Battle.Weapon weapon(ItemStack it) { Battle.Weapon w = Battle.beltWeapon(it); return Battle.oneHanded(w) ? w : null; }

    static Data.Shield shield(ItemStack it) {
        Production.Design d = it == null ? null : Items.made(Items.id(it));
        return d == null || !d.category.equals("Shields") ? null : Data.SHIELDS.get(d.name);
    }

    private static ItemStack at(Player p, int slot) { return slot == SLOT ? p.getInventory().getItemInOffHand() : p.getInventory().getItem(slot); }

    private static void put(Player p, int slot, ItemStack it) {
        if (slot == SLOT) p.getInventory().setItemInOffHand(it == null ? new ItemStack(Material.AIR) : it);
        else p.getInventory().setItem(slot, it);
    }

    private static boolean empty(ItemStack it) { return it == null || it.getType().isAir(); }

    // ------------------------------------------------------------------ in a fight
    /** The slot as it is now: the second weapon, the shield he holds up, or nothing. */
    static void draw(Battle b, Player p, Battle.State s) {
        if (s.left != null) put(p, SLOT, b.held(p, s, s.left, "left hand"));
        else if (Battle.shieldUp(s) && s.shieldItem != null) put(p, SLOT, s.shieldItem.clone());
        else if (s.own || s.shield != null || b.weaponOf(at(p, SLOT)) != null) put(p, SLOT, null);
    }

    private static void slot(Battle b, Player p, Battle.State s, int i, Battle.Weapon w) { put(p, i, b.held(p, s, w, i == 0 ? "right hand" : i == 1 ? "at hand, drawn for 0 AP" : "on the belt, drawn for 0 AP")); }

    /** F: the weapon he holds into the left hand, the left one's into the right. What it did, or "! why not". */
    static String swap(Battle b, Player p, Battle.State s) {
        int at = p.getInventory().getHeldItemSlot();
        if (Battle.shieldUp(s)) {   // the shield is there: F changes the weapon in his right hand
            p.getInventory().setHeldItemSlot(at == 0 ? 1 : 0);
            return "the other weapon (0 AP); your left hand holds the shield (Q: on your back)";
        }
        Battle.Weapon fists = Battle.GEAR.get("Fists"), held = b.heldWeapon(p), was = s.left;
        if (held == null || held == fists) {
            if (was == null) { p.getInventory().setHeldItemSlot(at == 0 ? 1 : 0); return "the other hand (0 AP)"; }
            if (held == null && !empty(at(p, at))) return "! hold a weapon or an empty place of the hotbar: what is in your left hand comes there";
            s.left = null;
            slot(b, p, s, at, was);
            draw(b, p, s);
            return "the " + was.name + " in your right hand, the left one free (0 AP)";
        }
        if (!Battle.oneHanded(held)) return "! the " + held.name + " needs both hands at every shot: it cannot go into the left one";
        s.left = held;
        if (was != null) slot(b, p, s, at, was);
        else {
            slot(b, p, s, at, fists);
            for (int i = 0; i <= LAST; i++) { Battle.Weapon w = b.weaponOf(at(p, i)); if (w != null && w != fists) { p.getInventory().setHeldItemSlot(i); was = w; break; } }
        }
        draw(b, p, s);
        return "the " + held.name + " in your left hand" + (was == null ? "" : ", the " + was.name + " in your right one") + " (0 AP)";
    }

    /** The shield from his back into the left hand, or onto his back. */
    static String strap(Battle b, Player p, Battle.State s, Character c) {
        if (s.shield == null) return "! no shield with you";
        if (s.wall != null) return "! your " + s.shield + " stands on the ground: take it up first";
        boolean up = s.slung;
        Battle.Weapon was = s.left;
        int to = -1;
        if (up && was != null) {   // the second weapon makes room: an empty place of the hotbar
            Battle.Weapon fists = Battle.GEAR.get("Fists");
            for (int i = 0; i <= LAST && to < 0; i++) { ItemStack it = at(p, i); if (empty(it) || b.weaponOf(it) == fists) to = i; }
            if (to < 0) return "! no free place on your belt for the " + was.name;
        }
        if (!b.pay(p, s, c, STRAP_AP, "the shield")) return "! not enough AP (" + STRAP_AP + ")";
        s.slung = !up;
        s.oneHand = false;
        if (to >= 0) { s.left = null; slot(b, p, s, to, was); }
        draw(b, p, s);
        b.show(p, s, c, up ? "the " + s.shield + " up" : "the " + s.shield + " on your back");
        return up ? "The " + s.shield + " is up in your left hand (" + STRAP_AP + " AP)" + (to >= 0 ? ", the " + was.name + " back on your belt." : ".") : "The " + s.shield + " hangs on your back (" + STRAP_AP + " AP): your left hand is free.";
    }

    /** In a fight the slot is changed by F and the buttons, never by a hand in the pack. */
    static boolean dragged(int slot, boolean his, org.bukkit.event.inventory.ClickType how) { return slot == SLOT && his || how == org.bukkit.event.inventory.ClickType.SWAP_OFFHAND; }

    /** What the left hand holds, in words. */
    static String says(Battle.State s) { return s.left != null ? "the " + s.left.name : Battle.shieldUp(s) ? "the " + s.shield : "nothing"; }

    /** The fight's own buttons (Q). */
    static void fightButtons(Player p, Battle b, Battle.State s, Character c, List<Ui.Btn> l) {
        Battle.Weapon held = b.heldWeapon(p);
        if (!Battle.shieldUp(s) && (Battle.oneHanded(held) || s.left != null))
            l.add(Menus.btn(Battle.oneHanded(held) ? "The " + held.name + " into the left hand" : "The " + s.left.name + " into the right hand", "F, 0 AP. The left hand holds " + says(s)
                    + "; with a weapon in each, right click finds \"" + Battle.BOTH + "\" among the modes", x -> { Menus.say(x, swap(b, x, s)); b.show(x, s, c, null); Menus.fightActions(x); }));
        if (s.shield != null && s.wall == null)
            l.add(Menus.btn(s.slung ? "Take up the shield" : "The shield on your back", STRAP_AP + " AP: " + (s.slung ? "the " + s.shield + " into the left hand" + (s.left == null ? "" : ", the " + s.left.name + " back on the belt")
                    : "the left hand free for a second weapon"), x -> { Menus.say(x, strap(b, x, s, c)); Menus.fightActions(x); }));
    }

    // ------------------------------------------------------------------ before one
    /** Before a fight: what each hand will hold, a button for each thing the left one can. */
    static void page(Player p) {
        List<Ui.Btn> l = new ArrayList<>();
        List<Component> lines = new ArrayList<>();
        ItemStack off = at(p, SLOT);
        Battle.Weapon left = weapon(off);
        Data.Shield sd = shield(off);
        List<String> right = new ArrayList<>();
        for (int i = 0; i < SLOT && right.size() < 2; i++) { Battle.Weapon w = Battle.beltWeapon(p.getInventory().getItem(i)); if (w != null && !right.contains(w.name)) right.add(w.name); }
        lines.add(Menus.line("Right hand: " + (right.isEmpty() ? "your fists" : right.get(0) + (right.size() > 1 ? "; at hand for 0 AP: " + right.get(1) : "")) + " (the first two weapons of the hotbar and the pack)", NamedTextColor.WHITE));
        String pack = "";
        if (left == null && sd == null) for (ItemStack it : p.getInventory().getStorageContents()) { Data.Shield x = shield(it); if (x != null) { pack = x.name(); break; } }
        lines.add(Menus.line("Left hand: " + (left != null ? left.name : sd != null ? sd.name() : !pack.isEmpty() ? pack + ", the first shield of your pack" : empty(off) ? "nothing" : "nothing to fight with"), NamedTextColor.WHITE));
        lines.add(Menus.line("The left hand is the off-hand slot beside your armour: a shield OR a second weapon. F puts what you hold there. With a weapon in each hand both strike at once (the mode \"" + Battle.BOTH + "\"): each at "
                + Battle.DUAL_HIT + " to hit, for the AP of the slower one.", NamedTextColor.GRAY));
        for (int i = 0; i < 36; i++) {
            ItemStack it = p.getInventory().getItem(i);
            Battle.Weapon w = weapon(it);
            Data.Shield x = shield(it);
            if (w == null && x == null) continue;
            final int from = i;
            l.add(Menus.btn((w != null ? w.name : x.name()) + " (" + Math.round(Items.madeCondition(it)) + " %)", w == null ? "the shield in the left hand" : "the second weapon in the left hand"
                    + (w.twoHanded ? ": a long one in one hand asks for twice its Strength (" + 2 * w.minStrength + ")" : ""), y -> { Menus.say(y, move(y, from)); page(y); }));
        }
        if (!empty(off)) l.add(Menus.btn("Nothing in the left hand", "what is there goes into the pack", y -> { Menus.say(y, clear(y)); page(y); }));
        Menus.menu(p, "Your hands in a fight", lines, l, Menus::actions);
    }

    /** One of a stack (or the thing itself) from the pack into the left hand; what was there takes its place. */
    static String move(Player p, int from) {
        ItemStack it = at(p, from), was = at(p, SLOT);
        if (weapon(it) == null && shield(it) == null) return "! it is not there any more";
        int take = weapon(it) != null && weapon(it).thrown ? Math.max(1, it.getAmount() / 2) : 1;   // half of the throwing knives, one of anything else
        boolean all = it.getAmount() <= take;
        if (!all && !empty(was) && p.getInventory().firstEmpty() < 0) return "! no room in your pack for what your left hand holds";
        ItemStack one = it.clone();
        if (!all) { one.setAmount(take); ItemStack rest = it.clone(); rest.setAmount(it.getAmount() - take); put(p, from, rest); }
        else put(p, from, empty(was) ? null : was.clone());
        put(p, SLOT, one);
        if (!all && !empty(was)) p.getInventory().addItem(was.clone());
        return Items.title(Items.id(one)) + " in your left hand.";
    }

    static String clear(Player p) {
        ItemStack was = at(p, SLOT);
        if (empty(was)) return "! your left hand is empty";
        int to = p.getInventory().firstEmpty();
        if (to < 0) return "! no room in your pack";
        put(p, to, was.clone());
        put(p, SLOT, null);
        return "Your left hand is free.";
    }

    // ------------------------------------------------------------------ the foes (300, the 287th: "let them use what seems best for them")
    /** One in so many of the people with a one-handed gun carries a second one, with a one-handed blade or club a second of his kind's [mine, EXAMPLE]; a gunman has a knife besides, as ever. */
    static final int SECOND_GUN = 6, SECOND_BLADE = 3;

    static void arm(Battle.Target t, Arena.Foe foe, java.util.Random r) {
        if (t.machine || !Loot.PEOPLE.contains(t.foe)) return;
        Battle.Weapon main = t.melee ? Battle.GEAR.get(t.weaponName) : t.gun;
        if (main == null || main.melee() != t.melee || main.twoHanded || !Battle.oneHanded(main) || r.nextInt(main.melee() ? SECOND_BLADE : SECOND_GUN) != 0) return;
        List<Battle.Weapon> l = new ArrayList<>();
        for (String n : foe.weapons()) { Battle.Weapon w = Battle.GEAR.get(n); if (w != null && !w.twoHanded && Battle.oneHanded(w) && !w.thrown && w.melee() == main.melee()) l.add(w); }
        t.second = l.isEmpty() ? main : l.get(r.nextInt(l.size()));
        t.secondCond = 0.25 + 0.35 * r.nextDouble();   // as his first (05 §9)
        t.secondAmmo = t.second.magazine;
    }

    /**
     * What both do for {@code ap} AP against what he would do with the first alone ({@code apOne}, {@code one}: his shot, blow or burst and what it does): so many blows or shots, each by its chance and the harm
     * that gets through; both cost the slower one's AP and {@link Battle#DUAL_HIT} each, the AP left over go to the first. Best = the more harm.
     */
    static boolean pays(int ap, int apOne, double one, int ap1, double chance1, double harm1, int ap2, double chance2, double harm2) {
        int two = Math.max(ap1, ap2), n = ap / two;
        double alone = ap / apOne * one;
        return n > 0 && n * (Math.max(0, chance1 + Battle.DUAL_HIT) * harm1 + Math.max(0, chance2 + Battle.DUAL_HIT) * harm2) + (ap - n * two) / ap1 * chance1 * harm1 > alone + 1e-9;
    }

    /** The weapon his other hand strikes with too, or null if it has none that reaches or one hand alone does more (his burst too, if he would fire it: {@code burst}): his second one, else a gunman's knife. */
    static Battle.Weapon second(Battle.Target t, double dist, boolean sees, Battle.Mode burst, int burstChance, java.util.function.IntSupplier shot, java.util.function.IntSupplier blow, int dt, double dr) {
        Battle.Weapon main = in(t), w = t.second == null || t.secondOut ? null : t.second;
        if (t.machine || t.both >= 0 || !Loot.PEOPLE.contains(t.foe) || t.armCrippled || !t.melee && (main.twoHanded || main.needsBoth) || t.melee && main != null && main.twoHanded) return null;
        if (w != null && (w.melee() ? dist > w.range - 0.25 : t.secondAmmo <= 0 || !sees || dist > w.range)) w = null;
        if (w == null && !t.melee && dist <= Battle.KNIFE.range - 0.25) w = Battle.KNIFE;
        if (w == null) return null;
        double[] one = {0, 0}, two = {0, 0};
        int ap1 = t.melee ? t.attackAp : Raiders.shotAp(t), ap2 = w.modes.get(0).ap();
        one[0] = t.melee ? blow.getAsInt() : shot.getAsInt();
        one[1] = harm(t, dt, dr);
        as(t, w, -1, () -> { two[0] = t.melee ? blow.getAsInt() : shot.getAsInt(); two[1] = harm(t, dt, dr); });
        return pays(t.ap, burst == null ? ap1 : burst.ap(), burst == null ? one[0] * one[1] : burstChance * one[1] * Combat.burstAtTarget(burst.ammo()), ap1, one[0], one[1], ap2, two[0], two[1]) ? w : null;
    }

    private static double harm(Battle.Target t, int dt, double dr) { return Combat.damageExact(Judge.raw(t), 1, 0, t.melee || t.gun == null ? 0 : t.gun.ammoPenetration, dt, dr, false); }

    /** What he strikes with now: his gun, his second weapon, his own blade (null: a creature's own). */
    static Battle.Weapon in(Battle.Target t) { return !t.melee ? t.gun : t.attack.equals("knife") ? Battle.KNIFE : Battle.GEAR.get(t.weaponName); }

    static double near(org.bukkit.entity.LivingEntity a, org.bukkit.entity.LivingEntity b) { return a.getLocation().distance(b.getLocation()); }

    static void term(Battle.Target t, Combat.Shot sh) { if (t.both >= 0) sh.extra.put("two weapons at once", Battle.DUAL_HIT); }

    static String told(Battle.Target t, int ap) { return t.both < 0 ? ap + " AP" : t.both > 0 ? "both hands, " + t.both + " AP" : "his other hand"; }

    /** One attack with each hand: the first, then the other if he can still. */
    static void both(Battle.Target t, Battle.Weapon w, Runnable first, Runnable other) {
        int ap = Math.max(t.melee ? t.attackAp : Raiders.shotAp(t), w.modes.get(0).ap());
        t.ap -= ap;
        strikeBoth(t, w, ap, first, other);
    }

    private static void strikeBoth(Battle.Target t, Battle.Weapon w, int ap, Runnable first, Runnable other) {
        t.both = ap;
        try { first.run(); } finally { t.both = -1; }
        if (!t.dead && !t.dying() && !t.down && !t.out && !t.lostTurn) as(t, w, 0, other);
    }

    /** His blows with what his AP allow: both hands while it pays ({@code w} null: one), then the first alone. */
    static void queue(Battle.Target t, java.util.Deque<Runnable> q, Battle.Weapon w, Runnable first, Runnable other) {
        if (w != null) {
            int ap = Math.max(t.attackAp, w.modes.get(0).ap());
            for (; t.ap >= ap; t.ap -= ap) q.add(() -> strikeBoth(t, w, ap, first, other));
        }
        int n = Math.max(0, t.ap / t.attackAp);
        for (int i = 0; i < n; i++) q.add(first);
        t.ap -= n * t.attackAp;
    }

    /** As if {@code w} were what he fights with: its own rounds, condition and faults; then his first weapon again. */
    static void as(Battle.Target t, Battle.Weapon w, int both, Runnable r) {
        int was = t.both;
        t.both = both;
        if (w == null || w == in(t) && (w != t.second || both != 0)) { try { r.run(); } finally { t.both = was; } return; }
        Battle.Weapon gun = t.gun;
        double health = t.gunHealth;
        int ammo = t.ammo, lo = t.minDmg, hi = t.maxDmg, reach = t.reach, ap = t.attackAp;
        boolean melee = t.melee, jammed = t.jammed, dropped = t.dropped, broken = t.broken;
        String attack = t.attack;
        t.melee = w.melee();
        if (w.melee()) { t.minDmg = w.minDmg; t.maxDmg = w.maxDmg; t.reach = Math.max(1, w.range - 1); t.attackAp = w.modes.get(0).ap(); t.attack = w == Battle.KNIFE ? "knife" : w.name.toLowerCase(java.util.Locale.ROOT); }
        else { t.gun = w; t.gunHealth = Math.max(1, t.secondCond * w.maxHealth); t.ammo = t.secondAmmo; t.jammed = t.dropped = t.broken = false; }
        try { r.run(); } finally {
            if (w == t.second && !w.melee()) { t.secondCond = t.gunHealth / w.maxHealth; t.secondAmmo = t.ammo; t.secondOut |= t.jammed || t.dropped || t.broken || t.ammo <= 0; }
            t.gun = gun; t.gunHealth = health; t.ammo = ammo; t.minDmg = lo; t.maxDmg = hi; t.reach = reach; t.attackAp = ap; t.attack = attack;
            t.melee = melee; t.jammed = jammed; t.dropped = dropped; t.broken = broken;
            t.both = was;
        }
    }
}
