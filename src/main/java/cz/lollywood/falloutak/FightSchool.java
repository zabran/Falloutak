package cz.lollywood.falloutak;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Function;

/**
 * LEARNING TO FIGHT (the 288th, Marek: <i>"I think we seriously need some fight and even fight preparation tutorial. There is quite a lot of things to set"</i>). Two halves, both from the Actions page:
 * <ul>
 * <li><b>Ready for a fight?</b> ({@link #ready}): his own things as a fight would take them, line by line, what is missing in red with the button that mends it;</li>
 * <li><b>The practice</b> ({@link #start}): the battle demo with a borrowed pistol, a knife and two raiders who shoot back, one thing to do at a time; the next comes when he has DONE it. Nothing of it is kept:
 * the demo gives the character and his pack back as they were.</li>
 * </ul>
 * What he has done is read off the fight's own state twice a second ({@link #look}), so the battle knows nothing of the school. Nothing is stored with the character. [The steps, their order and the texts mine.]
 * <p>THE 289th (<i>"could this be merged into the rats in shelter quest? Honestly, the whole shelter is a big tutorial, so we should use it teach the game mechanics"</i>): the shelter's first fight teaches it, with his own things and for
 * real: {@link #before} (everybody's things looked over, what is missing and where the shelter has it), {@link #FIRST} (a thing at a time, in his own turns, what does not fit is left out) and {@link #after} (the field, the wounds, the
 * weapon). The practice stays for what rats do not do: shoot.
 */
final class FightSchool {
    private FightSchool() {}

    static FalloutakPlugin pl;

    /** One run of the practice: where he is, and what the step began with. */
    static final class Run {
        int step, ammo, round;
        double far;
        boolean opened, aimed;
        Location from;
        BossBar bar;
        /** A real fight's ({@link #FIRST}): what has been, what he held and how he used it when the step began, his Stimpaks spent; {@link #NONE} = waiting for his turn. */
        boolean real;
        final Set<Integer> past = new HashSet<>();
        Battle.Weapon held;
        String mode = "";
        int stims;
    }

    private static final int NONE = -1;

    static final Map<UUID, Run> RUNS = new HashMap<>();

    /** A step: what to do (the bar), why and how (the chat), whether it fits him now (a real fight's), done when. */
    record Step(Function<Player, String> task, String how, BiPredicate<Player, Run> fits, BiPredicate<Player, Run> done) {
        Step(String task, String how, BiPredicate<Player, Run> done) { this(p -> task, how, (p, r) -> true, done); }
    }

    private static Battle.State state(Player p) { return pl.battle.state(p); }

    private static int fired(Battle.State s) { return s.ammo.getOrDefault(Battle.SMG.tag, 0); }

    private static boolean mode(Player p, String name) {
        Battle.State s = state(p);
        Battle.Weapon w = pl.battle.heldWeapon(p);
        return w != null && pl.battle.modeNow(s, w, p).name().startsWith(name);
    }

    static final List<Step> STEPS = List.of(
            new Step("Shoot the raider: look at him, LEFT click", "You act while you have AP (the bar at the top). Put the crosshair on the raider: the line over your hotbar says how likely you are to hit, which part of him you look at and what the shot costs. "
                    + "A shot needs somebody in your sights.", (p, r) -> fired(state(p)) < r.ammo),
            new Step("Aim: RIGHT click until it says Aimed, then shoot", "Right click goes through what your weapon can do: a single shot, a burst, an aimed shot, and more with other weapons. Aimed, the shot goes at the part under your crosshair: the head hurts most and is hard to hit, "
                    + "a crippled leg slows him and breaks his nerve.", (p, r) -> { if (mode(p, "Aimed")) r.aimed = true; return r.aimed && fired(state(p)) < r.ammo; }),
            new Step("Walk two blocks away and come back", "Walking costs AP by the block, but only from where you last did something: come back and they are yours again. So step out and look before you decide. After a move you shoot worse, unless you steady yourself (1 AP, a right-click mode).",
                    (p, r) -> { double d = p.getLocation().distance(r.from); r.far = Math.max(r.far, d); return r.far >= 1.7 && d < 1; }),
            new Step("Crouch: SHIFT", "Standing, crouched, lying: each press the next (2 AP). Low you shoot better and are harder to hit, but you walk slower and fight badly hand to hand. Behind something solid they often cannot see you at all.", (p, r) -> state(p).stance() == 1),
            new Step("Take the knife into your hand: key 2", "Hotbar 1 is your right hand, 2 is at hand, 3-6 your belt: changing between them is free. A blade reaches the next block and needs no rounds. Hotbar 3 is a Stimpak, 4 a grenade: right click uses them.",
                    (p, r) -> pl.battle.heldWeapon(p) == Battle.KNIFE),
            new Step("Put the knife into your left hand: F", "The off-hand slot is your left hand: a second weapon OR a shield, never both. F puts there what you hold. With a weapon in each, right click finds \"Both hands\": two strikes for the price of one, each at −20. It pays only for a very good shot; "
                    + "a shield stops what comes from the front.", (p, r) -> state(p).left != null),
            new Step("Open the fight's own actions: Q", "Q holds the rest: a shield on your back or up, a weapon dropped for nothing, a trap set, the weapon repaired, sneaking, helping a friend, giving up. In a real fight look there when you do not know what to do.", (p, r) -> r.opened),
            new Step("End your turn: the clock, key 9", "The AP you leave are added to your next turn. Then it is theirs: they walk, shoot and run away by the same rules as you. End the turn behind cover.", (p, r) -> state(p).round > r.round || state(p).enemyTurn));

    // ------------------------------------------------------------------ the practice
    static String start(Player p) {
        Character c = pl.character(p);
        if (pl.battle.inBattle(p)) return "! not in a fight";
        if (c.dead || c.inArrest() || c.unconscious()) return "! not in this state";
        pl.battle.start(p, c);
        if (!pl.battle.inBattle(p)) return "! no room for it here: try it in the open";
        Run r = new Run();
        r.bar = BossBar.bossBar(Component.text(""), 0f, BossBar.Color.YELLOW, BossBar.Overlay.PROGRESS);
        p.showBossBar(r.bar);
        RUNS.put(p.getUniqueId(), r);
        begin(p, r);
        watch(p.getUniqueId());
        return "The practice: a borrowed pistol and a knife, two raiders. Nothing that happens here is kept. Leave it any time: Actions, Learn to fight.";
    }

    private static void watch(UUID id) {
        if (!RUNS.containsKey(id)) return;
        pl.getServer().getScheduler().runTaskLater(pl, () -> { Player p = pl.getServer().getPlayer(id); if (p == null) RUNS.remove(id); else { look(p); watch(id); } }, 10);
    }

    private static void begin(Player p, Run r) {
        Battle.State s = state(p);
        r.ammo = fired(s);
        r.round = s.round;
        r.from = p.getLocation().clone();
        r.far = 0;
        r.opened = r.aimed = false;
        Step x = STEPS.get(r.step);
        String head = "Practice " + (r.step + 1) + " of " + STEPS.size() + ": " + x.task().apply(p);
        r.bar.name(Component.text(head, NamedTextColor.YELLOW));
        r.bar.progress(r.step / (float) STEPS.size());
        Log.send(p, Component.text(head, NamedTextColor.GOLD));
        Log.send(p, Component.text(x.how(), NamedTextColor.GRAY));
    }

    /** What he has done by now; the next step when this one is done. */
    static void look(Player p) {
        Run r = RUNS.get(p.getUniqueId());
        if (r == null) return;
        Battle.State s = state(p);
        if (r.real) { lookReal(p, r, s); return; }
        if (s == null || s.env || s.own) { stop(p); return; }
        if (s.ap < 3 && r.step < STEPS.size() - 1 && !s.enemyTurn) s.ap = s.apAtAnchor = pl.character(p).apMax();   // the school never runs out of AP before its last step
        if (fired(s) > r.ammo) r.ammo = fired(s);   // a reload in between
        if (!STEPS.get(r.step).done().test(p, r)) return;
        Sfx.to(p, "levelup");
        r.step++;
        if (r.step < STEPS.size()) { begin(p, r); return; }
        stop(p);
        Log.send(p, Component.text("That is a fight. Go on with these two as long as you like (Q, or Actions, Learn to fight ends it). Before a real one: Actions, Learn to fight, Ready for a fight?", NamedTextColor.GREEN));
    }

    /** Q was pressed. */
    static void opened(Player p) { Run r = RUNS.get(p.getUniqueId()); if (r != null) r.opened = true; }

    static void stop(Player p) {
        Run r = RUNS.remove(p.getUniqueId());
        if (r == null) return;
        p.hideBossBar(r.bar);
        if (r.real) pl.getServer().getScheduler().runTaskLater(pl, () -> after(p), 30);   // what the fight itself has to say comes first
    }

    // ------------------------------------------------------------------ the 289th: the shelter's first fight
    /** His Stimpaks at hand in a fight for his own things. */
    private static int stims(Battle.State s) { return s.quick.getOrDefault("stim", 0); }

    private static String modeOf(Player p) {
        Battle.Weapon w = pl.battle.heldWeapon(p);
        return w == null ? "" : pl.battle.modeNow(state(p), w, p).name();
    }

    /** Less of him than this is left: a Stimpak is not wasted on him any more. */
    static final double HURT = 0.5;

    /** What a first real fight teaches, a thing at a time: the first that fits him now and has not been. */
    static final List<Step> FIRST = List.of(
            new Step(p -> "You are badly hurt: the Stimpak on your belt, RIGHT click", "Hotbar 3-6 is your belt. Right click uses what hangs there: a Stimpak closes the wound and costs 2 AP. What is in the pack takes 4 AP to reach.",
                    (p, r) -> stims(state(p)) > 0 && (pl.character(p).bleeding > 0 || pl.character(p).hp <= HURT * pl.character(p).hpMax()), (p, r) -> state(p).used.getOrDefault("stim", 0) > r.stims),
            new Step(p -> { Battle.Weapon w = pl.battle.heldWeapon(p); return w == null || w.melee() ? "Strike: walk up to one of them, look at it, LEFT click" : "Shoot: look at one of them, LEFT click"; },
                    "You act while you have AP (the bar at the top). The line over your hotbar says how likely you are to hit what you look at, and what it costs. They are small and quick: nobody hits them every time.", (p, r) -> true, (p, r) -> state(p).attacked),
            new Step("End your turn: the clock, key 9", "With too few AP for another go, end it: what is left of them is added to your next turn. Then it is theirs, by the same rules.", (p, r) -> state(p).round > r.round || state(p).enemyTurn || state(p).fight != null && state(p).fight.done.contains(p.getUniqueId())),
            new Step("Choose where you stand: walk to where fewer can reach you", "They bite from every side at once. With rock beside you, or one of your own, only those in front can. Walking costs AP by the block, counted from where you last did something: come back and they are yours again, so step out and look before you decide.",
                    (p, r) -> p.getLocation().distance(r.from) >= 1),
            new Step(p -> "Use it another way: RIGHT click", "Right click goes through what your weapon can do; the line over the hotbar names what is chosen and what it costs. Aimed, you choose the part you hit: harder to do, and it hurts more.",
                    (p, r) -> { Battle.Weapon w = pl.battle.heldWeapon(p); return w != null && pl.battle.modes(state(p), w, p.getLocation().toBlockLocation()).size() > 1; }, (p, r) -> !modeOf(p).equals(r.mode)),
            new Step(p -> "Take your other weapon: keys 1 and 2", "Hotbar 1 is your right hand, 2 is at hand: changing between them is free. Something that shoots for those who are far, something with an edge for those at your feet.",
                    (p, r) -> pl.battle.weaponOf(p.getInventory().getItem(0)) != null && pl.battle.weaponOf(p.getInventory().getItem(1)) != null, (p, r) -> pl.battle.heldWeapon(p) != r.held),
            new Step("Open the fight's own actions: Q", "Q holds the rest: a friend helped, the weapon repaired, a shield taken up, a weapon dropped for nothing, a trap set, giving up. Look there when you do not know what to do.", (p, r) -> r.opened));

    /** Everybody's things before they go in ({@link Drift}): his own line by line, of the others what is missing; what is red can still be mended here. */
    static void before(Player p, Quests.Kept k, Quests.Way w) {
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        lines.add(Menus.line("A fight takes your things as they lie, and most of it is decided before it begins. What is red can still be mended.", NamedTextColor.GOLD));
        boolean bare = false, ready = true;
        for (Check x : checks(p, pl.character(p))) {
            lines.add(Menus.line((x.ok() ? "✔ " : "✘ ") + x.what() + ": " + x.how(), x.ok() ? NamedTextColor.GREEN : NamedTextColor.RED));
            if (x.ok()) continue;
            ready = false;
            bare |= !x.what().startsWith("Belt");
            String how = mend(x.what());
            if (!how.isEmpty()) lines.add(Menus.line("    " + how, NamedTextColor.GRAY));
        }
        for (Player q : Travel.party(p)) {
            if (q == p) continue;
            List<String> bad = new ArrayList<>();
            for (Check x : checks(q, pl.character(q))) if (!x.ok()) bad.add(x.what().replaceAll(" \\(.*", "").toLowerCase(java.util.Locale.ROOT));
            String name = pl.character(q).name.isBlank() ? q.getName() : pl.character(q).name;
            lines.add(Menus.line((bad.isEmpty() ? "✔ " : "✘ ") + name + " comes along: " + (bad.isEmpty() ? "ready" : "look at the " + String.join(", ", bad)), bad.isEmpty() ? NamedTextColor.GREEN : NamedTextColor.RED));
            if (!bad.isEmpty()) ready = false;
            Log.send(q, Component.text(p.getName() + " is about to go in, and you stand near enough to come along. What you have ready: Actions, Learn to fight, Ready for a fight?", NamedTextColor.GOLD));
        }
        b.add(Menus.btn(ready ? "Go in" : "Go in as you are", w.text, x -> { String r = Drift.enter(pl, x, k, w); Menus.say(x, r); if (r.startsWith("!")) Quests.page(pl, x, k); }));
        if (bare) b.add(Menus.btn("Assemble items to take out", "weapons, armour and rounds out of the store's parts", Works::assemble));
        b.add(Menus.btn("Your hands", "the left hand: a shield or a second weapon", LeftHand::page));
        b.add(Menus.btn("Look again", "", x -> before(x, k, w)));
        Menus.menu(p, "Before you go in", lines, b, x -> Quests.page(pl, x, k));
    }

    /** Where what is missing comes from. */
    private static String mend(String what) {
        return what.startsWith("Right hand") || what.startsWith("At hand") ? "The store's parts make spears, bows and knives: Assemble items to take out. Then E: what you fight with on hotbar 1."
                : what.startsWith("Belt") ? "E: put Stimpaks, grenades or another weapon on hotbar 3-6."
                : what.startsWith("If you are hit") ? "A Stimpak or a bandage: whoever grabbed medicines on the way down has some."
                : what.startsWith("Armour") ? "The workshop sews padded armour (Production); what is made you take out, and put on with Actions."
                : what.startsWith("What you carry") ? "Leave in the store what you do not need in there." : "";
    }

    /** A real fight has begun for him: the lesson runs in his own turns until there is nothing left to show, or nobody left to fight. */
    static void real(Player p) {
        if (!pl.battle.inBattle(p) || RUNS.containsKey(p.getUniqueId())) return;
        Run r = new Run();
        r.real = true;
        r.step = NONE;
        r.bar = BossBar.bossBar(Component.text(""), 0f, BossBar.Color.YELLOW, BossBar.Overlay.PROGRESS);
        p.showBossBar(r.bar);
        RUNS.put(p.getUniqueId(), r);
        lookReal(p, r, state(p));
        watch(p.getUniqueId());
    }

    private static void lookReal(Player p, Run r, Battle.State s) {
        if (s == null || s.fight == null || s.fight.demo) { stop(p); return; }
        if (s.over || r.step == FIRST.size()) { p.hideBossBar(r.bar); return; }
        if (r.step != NONE && FIRST.get(r.step).done().test(p, r)) {
            r.past.add(r.step);
            r.step = NONE;
            Sfx.to(p, "levelup");
        }
        if (s.enemyTurn) { r.bar.name(Component.text("Their turn: yours comes by itself", NamedTextColor.GRAY)); return; }
        if (r.step != NONE && s.round - r.round >= 2) { r.past.add(r.step); r.step = NONE; }   // two turns of it: he has other things to do
        if (r.step > 0 && !r.past.contains(0) && FIRST.get(0).fits().test(p, r)) r.step = NONE;   // the wound first
        if (r.step != NONE) { r.bar.name(Component.text(FIRST.get(r.step).task().apply(p) + (s.ap < 2 && r.step != 2 ? " (no AP left: key 9 ends the turn)" : ""), NamedTextColor.YELLOW)); return; }
        for (int i = 0; i < FIRST.size(); i++) if (!r.past.contains(i) && FIRST.get(i).fits().test(p, r)) { first(p, r, s, i); return; }
        r.step = FIRST.size();
        p.hideBossBar(r.bar);
        Log.send(p, Component.text("That is how a fight goes. The rest of this one is yours.", NamedTextColor.GREEN));
    }

    private static void first(Player p, Run r, Battle.State s, int i) {
        r.step = i;
        r.round = s.round;
        r.from = p.getLocation().clone();
        r.opened = false;
        r.held = pl.battle.heldWeapon(p);
        r.mode = modeOf(p);
        r.stims = s.used.getOrDefault("stim", 0);
        String task = FIRST.get(i).task().apply(p);
        r.bar.name(Component.text(task, NamedTextColor.YELLOW));
        r.bar.progress(Math.min(1, r.past.size() / (float) FIRST.size()));
        Log.send(p, Component.text(task, NamedTextColor.GOLD));
        Log.send(p, Component.text(FIRST.get(i).how(), NamedTextColor.GRAY));
    }

    /** After it: what a fight leaves to do, each with its button. */
    static void after(Player p) {
        if (!p.isOnline() || pl.battle.inBattle(p)) return;
        Character c = pl.character(p);
        if (c.dead || c.inArrest() || c.unconscious()) return;
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        lines.add(Menus.line("A fight is over when three things are done.", NamedTextColor.GOLD));
        boolean hurt = c.bleeding > 0 || c.hp < c.hpMax();
        lines.add(Menus.line("1. The wounds: you have " + c.hp + " of " + c.hpMax() + " HP" + (c.bleeding > 0 ? " and you BLEED" : "") + (hurt ? ". A dressing heals you faster for a day, 8 hours of rest heal you at all." : "."), hurt ? NamedTextColor.RED : NamedTextColor.GREEN));
        int n = Loot.bodies.size();
        lines.add(Menus.line("2. The field: " + (n == 0 ? "nothing lies there." : n + (n == 1 ? " body lies" : " bodies lie") + " there. People are searched, animals butchered for the kitchen: once each, before you go on."), n == 0 ? NamedTextColor.GRAY : NamedTextColor.WHITE));
        ItemStack it = p.getInventory().getItem(0);
        Battle.Weapon w = Battle.beltWeapon(it);
        double cond = w == null ? 0 : Items.madeCondition(it);
        lines.add(Menus.line("3. The weapon: " + (w == null ? "nothing on hotbar 1." : w.name + ", " + Math.round(cond) + " %. Every use wears it; below 50 % it jams or breaks, a repair kit or the workshop mends it."), w != null && cond < 50 ? NamedTextColor.RED : NamedTextColor.WHITE));
        lines.add(Menus.line("What you have just met did not shoot. Before you meet somebody who does, try crouching, cover and the aimed shot: Practise a fight.", NamedTextColor.GRAY));
        Menus.wounds(p, c, lines, b, FightSchool::after);
        if (hurt) b.add(Menus.btn(c.bleeding > 0 ? "First aid (stop your bleeding)" : "Dress your wounds", c.bleeding > 0 ? "the bleeding stops" : "Medicine 20 (" + Try.odds(c.skill("Medicine"), 20) + ") and a dressing", x -> { Menus.say(x, Menus.firstAid(x, c, c, "your")); after(x); }));
        if (n > 0) b.add(Menus.btn("The field: " + n + (n == 1 ? " body" : " bodies"), "search, butcher (Survival), treat or take samples (Medicine)", x -> Loot.menu(pl, x)));
        b.add(Menus.btn("Ready for the next one?", "your own things looked over again", FightSchool::ready));
        b.add(Menus.btn("Practise a fight", "people with guns, about three minutes: nothing of it is kept", x -> Menus.say(x, start(x))));
        Menus.menu(p, "After the fight", lines, b, Menus::actions);
    }

    // ------------------------------------------------------------------ the page
    static void menu(Player p) {
        List<Ui.Btn> b = new ArrayList<>();
        boolean on = RUNS.containsKey(p.getUniqueId()), demo = pl.battle.inBattle(p) && state(p) != null && !state(p).own;
        if (!pl.battle.inBattle(p)) {
            b.add(Menus.btn("Ready for a fight?", "your own things as a fight would take them, and what is missing", FightSchool::ready));
            b.add(Menus.btn("Practise a fight", STEPS.size() + " things to try, about three minutes: a borrowed pistol, two raiders, nothing of it is kept", x -> Menus.say(x, start(x))));
        } else if (demo) b.add(Menus.btn(on ? "Leave the practice" : "End the practice fight", "you and your things as before it", x -> { stop(x); pl.battle.stop(x); }));
        List<Component> lines = new ArrayList<>();
        lines.add(Menus.line("A fight goes by turns: you spend your action points (AP), then they do. Most of it is decided before it begins: what you hold, what hangs on your belt, what covers you.", NamedTextColor.WHITE));
        if (on && demo) lines.add(Menus.line("Now: " + STEPS.get(RUNS.get(p.getUniqueId()).step).task().apply(p), NamedTextColor.GOLD));
        Menus.menu(p, "Learn to fight", lines, b, Menus::actions);
    }

    /** A line of the check: what, how it stands, whether it is all right. */
    record Check(String what, String how, boolean ok) {}

    /** His things as a fight would take them. */
    static List<Check> checks(Player p, Character c) {
        List<Check> l = new ArrayList<>();
        var inv = p.getInventory();
        int str = c.attrs(false)[Rules.S];
        List<ItemStack> arms = new ArrayList<>();
        for (int i = 0; i < 36 && arms.size() < 2; i++) { ItemStack it = inv.getItem(i); if (Battle.beltWeapon(it) != null) arms.add(it); }
        if (arms.isEmpty()) l.add(new Check("Right hand", "nothing but your fists: a weapon on hotbar 1", false));
        String[] where = {"Right hand (hotbar 1)", "At hand, free to change to (hotbar 2)"};
        for (int i = 0; i < arms.size(); i++) l.add(arm(where[i], arms.get(i), inv.getContents(), c, str, false));
        ItemStack off = inv.getItemInOffHand();
        Data.Shield sd = LeftHand.shield(off);
        for (int i = 0; i < 36 && sd == null && LeftHand.weapon(off) == null; i++) sd = LeftHand.shield(inv.getItem(i));
        if (LeftHand.weapon(off) != null) l.add(arm("Left hand", off, inv.getContents(), c, str, true));
        else l.add(new Check("Left hand", sd == null ? "free (a shield or a second weapon can be there)" : sd.name() + (sd.minStr() > str ? ": it asks for Strength " + sd.minStr() + ", you have " + str : ""), sd == null || sd.minStr() <= str));
        List<String> belt = new ArrayList<>();
        for (int i = Battle.BELT_FIRST; i <= Battle.BELT_LAST; i++) { ItemStack it = inv.getItem(i); if (Battle.beltWeapon(it) != null || Battle.beltKind(it) != null) belt.add(Items.title(Items.id(it))); }
        l.add(new Check("Belt (hotbar 3-6)", belt.isEmpty() ? "nothing put there: Stimpaks, grenades, chems, a second loaded gun; whatever is in the pack costs 4 AP to reach" : String.join(", ", belt), !belt.isEmpty()));
        int stims = Items.carried(p).getOrDefault("gear:Stimpak", 0), dressings = Meds.count(p, "Bandage") + Meds.count(p, "Hemostatic gauze") + Meds.count(p, "Tourniquet");
        l.add(new Check("If you are hit", stims + dressings == 0 ? "nothing to stop a bleeding" : (stims > 0 ? stims + " Stimpak(s)" : "") + (stims > 0 && dressings > 0 ? ", " : "") + (dressings > 0 ? dressings + " dressings" : ""), stims + dressings > 0));
        Map<String, Rules.Part> parts = new LinkedHashMap<>(Map.of());
        parts.put("head", Rules.Part.HEAD); parts.put("body", Rules.Part.TORSO); parts.put("arms", Rules.Part.LEFT_ARM); parts.put("legs", Rules.Part.LEFT_LEG);
        List<String> bare = new ArrayList<>(), worn = new ArrayList<>();
        parts.forEach((n, x) -> { int dt = c.dtAt(x, "Normal"); double dr = c.drAt(x, "Normal"); if (dt <= 0 && dr < 0.05) bare.add(n); else worn.add(n + " " + dt + "/" + Math.round(100 * dr) + " %"); });
        l.add(new Check("Armour (DT/DR)", (worn.isEmpty() ? "" : String.join(", ", worn)) + (bare.isEmpty() ? "" : (worn.isEmpty() ? "" : "; ") + "bare: " + String.join(", ", bare)), !bare.contains("head") && !bare.contains("body")));
        double kg = Items.weight(p, c), can = Rules.carryKg(c.attrs(true), c.skill("Athletics"));
        l.add(new Check("What you carry", Math.round(kg) + " of " + Math.round(can) + " kg" + (kg > can ? ": too much, every step costs more AP; leave something behind" : ""), kg <= can));
        return l;
    }

    private static Check arm(String where, ItemStack it, ItemStack[] pack, Character c, int str, boolean left) {
        Battle.Weapon w = Battle.beltWeapon(it);
        int need = Battle.strengthFor(c, w, left), rounds = 0;
        double cond = Items.madeCondition(it);
        if (!w.melee() && !w.thrown) for (ItemStack x : pack) {
            Production.Design d = x == null ? null : Items.made(Items.id(x));
            String[] th = x == null ? null : Items.thing(Items.id(x));
            if (d != null && d.category.equals(w.ammoKind) || w.ammoKind.equals("Power") && th != null && th[0].equals("Power")) rounds += x.getAmount();
        }
        List<String> bad = new ArrayList<>();
        if (!w.melee() && !w.thrown && rounds == 0) bad.add("NO ROUNDS for it (" + w.ammoKind + ")");
        if (cond < 50) bad.add("worn: it will jam or break, repair it");
        if (need > str) bad.add("it asks for Strength " + need + ", you have " + str + ": −" + 20 * (need - str) + " to hit");
        return new Check(where, w.name + ", " + Math.round(cond) + " %" + (w.melee() ? "" : w.thrown ? ", " + it.getAmount() : rounds > 0 ? ", " + rounds + " " + (w.ammoKind.equals("Power") ? "cells" : "rounds") : "") + (bad.isEmpty() ? "" : ": " + String.join("; ", bad)), bad.isEmpty());
    }

    static void ready(Player p) {
        Character c = pl.character(p);
        List<Component> lines = new ArrayList<>();
        int bad = 0;
        for (Check x : checks(p, c)) { lines.add(Menus.line((x.ok() ? "✔ " : "✘ ") + x.what() + ": " + x.how(), x.ok() ? NamedTextColor.GREEN : NamedTextColor.RED)); if (!x.ok()) bad++; }
        lines.add(Menus.line(bad == 0 ? "You are ready." : "The fight takes your things as they lie: put them on the hotbar with E before it begins, a fight does not wait.", bad == 0 ? NamedTextColor.GREEN : NamedTextColor.GRAY));
        List<Ui.Btn> b = new ArrayList<>();
        b.add(Menus.btn("Your hands", "the left hand: a shield or a second weapon", LeftHand::page));
        b.add(Menus.btn("Look again", "", FightSchool::ready));
        b.add(Menus.btn("Practise a fight", "about three minutes, nothing of it is kept", x -> Menus.say(x, start(x))));
        Menus.menu(p, "Ready for a fight?", lines, b, FightSchool::menu);
    }
}
