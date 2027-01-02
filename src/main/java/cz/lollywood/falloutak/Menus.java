package cz.lollywood.falloutak;

import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.dialog.DialogResponseView;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.input.SingleOptionDialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.time.Duration;
import java.util.*;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * The menus (Marek 11-16: *"I will need some DM menu and all players will need some actions options. Finding all actions by
 * instruction and not being sure which you shuld use at the time is bad. Please, think about how it should work in a game."*).
 * The design (`_notes/Fallout/10-PLUGIN.md`): nobody types a command. The Pip-Boy (right click) opens YOUR actions, only
 * those you can take now, the urgent ones first, each with what it does and its chance; right-clicking another character opens the
 * actions ON HIM; what you cannot do now is listed with the reason. Players choose what they do; time passes by the GM (his
 * menu's clock) or the demo clock. The GM's menu: pick a character, then body, items, changes, time.
 */
final class Menus {
    private Menus() {}

    static FalloutakPlugin pl;

    // ------------------------------------------------------------------ dialog helpers
    /** A button's width: its label's pixels (the client's own font widths) + a margin, 150 to 400 (Marek 11-17: labels overflowed). */
    static int width(String label) { return Math.max(150, Math.min(400, Txt.width(label, false) + 24)); }

    static Ui.Btn btn(String label, String tip, Consumer<Player> then) { return new Ui.Btn(label, tip, 0, (v, p) -> then.accept(p)); }

    static Ui.Btn form(String label, String tip, BiConsumer<DialogResponseView, Player> then) { return new Ui.Btn(label, tip, 0, then); }

    /** A menu of buttons, with lines of text above them (grey = what you cannot do now, and why). */
    static void menu(Player p, String title, List<Component> lines, List<Ui.Btn> buttons, Consumer<Player> back) {
        menu(p, title, lines, List.of(), buttons, back, 2);
    }

    /** A menu with inputs above its buttons (a filter, a name); the buttons made by {@link #form} read them. */
    static void menu(Player p, String title, List<Component> lines, List<Ui.In> inputs, List<Ui.Btn> buttons, Consumer<Player> back, int columns) {
        Ui.Btn exit = back == null ? btn("Close", "close", x -> {}) : btn("Back", "back", back);
        Ui.show(new Ui.Page(p, title, List.copyOf(lines), 400, List.copyOf(inputs), Ui.Type.MULTI, List.copyOf(buttons), exit, columns, true));
    }

    /** Lists longer than this get a filter first (Marek 11-17: "You need to replace that with lists, best with filters."). */
    static final int FILTER_AT = 10;
    /** At most so many of a list on one page (12-29: the bots' round opened the free workers of a group of thousands, and the server stood still making their buttons); every list of the game's own things (the names
     *  of all items, some 700) still stands whole. */
    static final int PICK_PAGE = 1000;

    /**
     * A list to pick from: one button a value, its details on hover (Marek 11-17: a cycling input is unusable over 3 values); a filter
     * (a text box and a Filter button) above a long list.
     */
    static void pick(Player p, String title, String text, List<String> values, Function<String, String> label, Function<String, String> tip,
                     BiConsumer<Player, String> then, Consumer<Player> back) {
        pick(p, title, text, values, label, tip, then, back, "");
    }

    static void pick(Player p, String title, String text, List<String> values, Function<String, String> label, Function<String, String> tip,
                     BiConsumer<Player, String> then, Consumer<Player> back, String filter) { pick(p, title, text, values, label, tip, then, back, filter, 0); }

    /** The list from its {@code from}th match on, {@link #PICK_PAGE} at a time; the filter looks through all of it. */
    static void pick(Player p, String title, String text, List<String> values, Function<String, String> label, Function<String, String> tip,
                     BiConsumer<Player, String> then, Consumer<Player> back, String filter, int from) {
        String f = filter == null ? "" : filter.trim().toLowerCase(Locale.ROOT);
        List<Ui.Btn> b = new ArrayList<>();
        List<Ui.In> in = new ArrayList<>();
        boolean long_ = values.size() > FILTER_AT;
        if (long_) {
            in.add(Ui.In.text("f", Component.text("Filter")).initial(filter == null ? "" : filter).maxLength(32).build());
            b.add(form("Filter", "show only what contains the text", (v, x) -> pick(x, title, text, values, label, tip, then, back, v.getText("f"))));
        }
        int n = 0;
        boolean more = false;
        for (String v : values) {
            if (f.isEmpty() && n < from) { n++; continue; }
            if (n >= from + PICK_PAGE) { more = true; break; }
            String l = label.apply(v);
            if (!f.isEmpty() && !l.toLowerCase(Locale.ROOT).contains(f) && !tip.apply(v).toLowerCase(Locale.ROOT).contains(f)) continue;
            if (n++ >= from) b.add(btn(l, tip.apply(v), x -> then.accept(x, v)));
        }
        if (from > 0) b.add(btn("The " + PICK_PAGE + " before", "back in the list", x -> pick(x, title, text, values, label, tip, then, back, filter, Math.max(0, from - PICK_PAGE))));
        if (more) b.add(btn("The next ones", (f.isEmpty() ? values.size() - from - PICK_PAGE + " more" : "more that match") + "; or write a filter", x -> pick(x, title, text, values, label, tip, then, back, filter, from + PICK_PAGE)));
        List<Component> lines = new ArrayList<>();
        if (!text.isEmpty()) lines.add(line(text, NamedTextColor.GRAY));
        if (n == 0) lines.add(line("Nothing matches: change the filter.", NamedTextColor.RED));
        menu(p, title, lines, in, b, back, 2);
    }

    /** A form: inputs and one confirming button. */
    static void ask(Player p, String title, String text, List<Ui.In> inputs, Ui.Btn yes, Consumer<Player> back) {
        Ui.show(new Ui.Page(p, title, List.of(Component.text(text)), 300, List.copyOf(inputs), Ui.Type.CONFIRM, List.of(yes),
                btn("Back", "back", back), 1, true));
    }

    static Ui.In choice(String key, String label, List<String> values) { return Ui.In.choice(key, label, values); }

    static Component line(String s, NamedTextColor col) { return Component.text(s, col); }

    static void say(Player p, String s) { for (String l : s.split("\n")) Log.send(p, Component.text(l, l.startsWith("!") ? NamedTextColor.RED : NamedTextColor.YELLOW)); }

    /** Tells every GM online (a surgery, a revival: so the GM can object). */
    static void tellGm(String s) {
        Log.write("GM", s);
        for (Player g : Bukkit.getOnlinePlayers()) if (g.hasPermission("falloutak.gm")) Log.send(g, Component.text("[GM] " + s, NamedTextColor.GRAY));
    }

    static String pct(double v) { return Txt.f(Math.round(v * 10) / 10.0) + " %"; }

    static String chemText(Data.Chem ch) {
        StringBuilder sb = new StringBuilder();
        if (ch.name().equals(Dream.CHEM)) sb.append(Dream.TEXT);
        if (ch.effect() != null) sb.append(stageText(ch.effect())).append(" for ").append(SheetView.hours(ch.effect().hours()));
        if (ch.crash() != null) sb.append("\nthen ").append(stageText(ch.crash())).append(" for ").append(SheetView.hours(ch.crash().hours()));
        sb.append("\n").append(ch.chance() > 0 ? "addiction " + Math.round(ch.chance() * 100) + " % " + (ch.perDay() ? "a day of use" : "a dose") + " (more with recent doses)" : "no addiction");
        if (ch.withdrawal() != null && ch.chance() > 0) sb.append("\naddicted: ").append(stageText(ch.withdrawal())).append(" for ").append(SheetView.hours(ch.withdrawal().hours()));
        if (ch.cures() != null) sb.append("\nends the ").append(ch.cures()).append(" addiction");
        return sb.toString();
    }

    static String stageText(Data.Stage s) {
        Character.Effect e = new Character.Effect("", "chem", "", false, s.mods(), s.other(), s.hours(), null, 100);
        String t = SheetView.effText(e);
        return t.replace("+1 radaway", "rads out").replace("no numbers", "no change");
    }

    /** Players within {@code r} blocks (not himself). */
    static List<Player> near(Player p, double r) {
        List<Player> l = new ArrayList<>();
        for (Player o : p.getWorld().getPlayers())
            if (!o.equals(p) && o.getLocation().distanceSquared(p.getLocation()) <= r * r) l.add(o);
        return l;
    }

    /** A charging point for a synthetic body [mine]: a redstone block within 3 blocks. */
    static boolean nearCharger(Player p) {
        Location l = p.getLocation();
        for (int x = -3; x <= 3; x++) for (int y = -2; y <= 2; y++) for (int z = -3; z <= 3; z++)
            if (l.clone().add(x, y, z).getBlock().getType() == Material.REDSTONE_BLOCK) return true;
        return false;
    }

    // ------------------------------------------------------------------ who is acted on: a player or an NPC figurant
    /** A character in the world: a player, or an NPC figurant (its statblock; the GM plays it, so it agrees by itself). */
    record Who(String name, Character c, Player player, org.bukkit.entity.Entity entity) {
        void tell(String s, NamedTextColor col) { if (player != null) Log.send(player, Component.text(s, col)); }
        boolean npc() { return player == null; }
    }

    static Who of(Player p) { return new Who(p.getName(), pl.character(p), p, p); }

    static Who whoOf(org.bukkit.entity.Entity e) {
        if (e instanceof Player p) return of(p);
        String n = Items.npcName(e);
        Character c = n == null ? null : pl.npc(n);
        return c == null ? null : new Who(n, c, null, e);
    }

    /** Players and figurants within {@code r} blocks (not himself). */
    static List<Who> around(Player p, double r) {
        List<Who> l = new ArrayList<>();
        for (org.bukkit.entity.Entity e : p.getNearbyEntities(r, r, r)) {
            if (e.equals(p)) continue;
            Who w = whoOf(e);
            if (w != null) l.add(w);
        }
        return l;
    }

    // ------------------------------------------------------------------ TODO 33: what was only typed
    /** The accessories of the gun or bow in the main hand, or the upgrades of the armour piece there: fitted and taken off by
     *  buttons (the same as {@code /sheet fit}, {@link Accessories#command}). */
    static void fitPage(Player p, Character c) {
        org.bukkit.inventory.ItemStack hand = p.getInventory().getItemInMainHand();
        Character.Worn piece = Items.worn(hand);
        Production.Design gun = piece == null ? Accessories.held(p) : null;
        if (piece == null && gun == null) { say(p, "! hold a gun, a bow, a blade with a grip to fit or an armour piece in your main hand"); actions(p); return; }
        String what = piece != null ? piece.set() + " (" + piece.slot().toLowerCase(Locale.ROOT) + ")" : gun.name;
        Map<String, String> on = piece != null ? Upgrades.decode(piece.upgrades()) : Accessories.fitted(hand);
        List<Ui.Btn> b = new ArrayList<>();
        List<Component> lines = new ArrayList<>();
        lines.add(line(what + ": " + (on.isEmpty() ? "nothing fitted" : String.join(", ", on.values())), NamedTextColor.GOLD));
        for (Map.Entry<String, String> e : on.entrySet()) {
            String[] args = ("fit off " + e.getKey()).split(" ");
            b.add(btn("Take off the " + e.getValue(), "back into your pack (" + e.getKey() + ")", x -> { say(x, Accessories.command(x, c, args)); fitPage(x, c); }));
        }
        Battle.Weapon w = gun == null ? null : Battle.GEAR.get(gun.name);
        for (int i = 0; i < p.getInventory().getSize(); i++) {
            org.bukkit.inventory.ItemStack it = p.getInventory().getItem(i);
            if (it == null) continue;
            Production.Design u = piece != null ? Upgrades.design(Items.id(it)) : null;
            String[] a = piece != null ? (u == null ? null : new String[] {u.name, u.category}) : Accessories.of(it);   // TODO 98: a CoS accessory too
            if (a == null || piece == null && !Accessories.fits(a[0], w, gun)) continue;
            String slot = String.valueOf(i);
            b.add(btn("Fit the " + a[0] + (on.containsKey(a[1]) ? " (for the " + on.get(a[1]) + ")" : ""),
                    a[1] + " · Crafting " + Accessories.FIT_CRAFTING, x -> { say(x, Accessories.command(x, c, new String[]{"fit", slot})); fitPage(x, c); }));
        }
        if (b.isEmpty()) lines.add(line("Nothing of yours fits it, and nothing is on it.", NamedTextColor.DARK_GRAY));
        menu(p, "Fit: " + what, lines, b, Menus::actions);
    }

    /** Starts the creation form for a new character (the template page on; {@code /sheet create} too). */
    static void startCreation(Player p, Character c) {
        Character draft = Character.sample(p.getName());
        draft.name = p.getName();
        draft.group = c.group;
        int before = pl.roster.pop.unlocked.size();          // the faction's premium templates and traits (03b §2b; Forms.opened)
        String cos = Cos.toForm(c, draft, p.getName(), pl.roster.pop);   // TODO 97: his first character takes his list; a later one none of the PC's
        if (pl.roster.pop.unlocked.size() != before) pl.roster.save();
        if (!cos.isEmpty()) say(p, cos);
        // TODO 100: Occultism opened for the whole faction (grp-occultism; 12-12: the faction, not his group) opens it for him
        if (pl.roster.pop.factionUnlocked().contains("Occultism") && !draft.unlocked.contains("Occultism")) draft.unlocked.add("Occultism");
        Forms.create(p, pl, draft);
    }

    /** New character: asked once more, since the finished form replaces the character. */
    static void newCharacter(Player p, Character c) {
        List<Ui.Btn> b = new ArrayList<>();
        b.add(btn("Yes, open the form", "from the template page on; " + c.name + " is replaced when you finish it", x -> startCreation(x, c)));
        menu(p, "New character?", List.of(line("When you finish the form, it replaces " + c.name + ".", NamedTextColor.RED)), b, Menus::actions);
    }

    /**
     * A fight's own actions (TODO 33), opened by Q (the drop key) in a fight: the standing shield set down or taken up, a trap of his
     * own set on the block he looks at, a repair kit on the weapon in hand (the same as {@code /sheet pavise}, {@code trap},
     * {@code repair}); a medic's dose to another (TODO 15: {@link #helpPick}).
     */
    static void fightActions(Player p) {
        Character c = pl.character(p);
        Battle.State s = pl.battle.state(p);
        if (s == null || s.fight == null) { actions(p); return; }
        List<Ui.Btn> b = new ArrayList<>();
        List<Component> lines = new ArrayList<>();
        lines.add(line("AP " + s.ap + " · the fight's own actions (Q)", NamedTextColor.WHITE));
        FightSchool.opened(p);   // the 288th
        if (s.fight.demo) b.add(btn("Learn to fight", "the practice: what to try now, or leave it", FightSchool::menu));
        Data.Shield sd = s.shield == null ? null : Data.SHIELDS.get(s.shield);
        LeftHand.fightButtons(p, pl.battle, s, c, b);   // the 287th
        if (sd != null && sd.stands() && !s.slung)
            b.add(btn(s.wall == null ? "Set down the " + sd.name() : "Take up the " + sd.name(), Battle.PAVISE_AP + " AP: " + (s.wall == null
                    ? "a wall a block in front of you, facing where you look" : "within 2 blocks of it"), x -> { say(x, pl.battle.pavise(x, c)); fightActions(x); }));
        Set<String> kinds = new LinkedHashSet<>();
        if (s.saved != null) for (org.bukkit.inventory.ItemStack it : s.saved) {
            Production.Design d = it == null ? null : Items.made(Items.id(it));
            if (d != null && Data.TRAPS.containsKey(d.name)) kinds.add(d.name);
        }
        for (String k : kinds) {
            String[] args = ("trap " + k.toLowerCase(Locale.ROOT)).split(" ");
            b.add(btn("Set a " + k, "on the block you look at, within 2 blocks: " + (Data.TRAPS.get(k).ap() < 0 ? "dug before a fight" : Feats.setAp(c, Data.TRAPS.get(k)) + " AP"), x -> { say(x, pl.battle.setTrap(x, c, args)); fightActions(x); }));
        }
        if (pl.battle.heldWeapon(p) != null)
            b.add(btn("Repair the weapon in hand", "a weapon repair kit: 4 AP", x -> { say(x, pl.battle.repair(x, c)); fightActions(x); }));
        for (Battle.Landed l : pl.battle.reachable(p, s))   // 98th: a thrown blade where it lies
            b.add(btn("Pick up the " + l.name(), Battle.PICKUP_AP + " AP: " + (l.in() != null ? "out of the body it struck" : "off the ground"),
                    x -> { say(x, pl.battle.pickUp(x, c, l)); fightActions(x); }));
        b.add(btn(s.sneaking ? "Sneak: ON" : "Sneak: OFF", (s.sneaking ? "you sneak: " : "free: ") + "each enemy sees or hears you only when your Sneak "
                + Math.round(c.skill("Sneak")) + " falls short of how deep inside his range you are and how visible (no roll; the dark and a low stance help; "
                + "standing still and not attacking you make no sound)", x -> { say(x, pl.battle.sneak(x, s, c)); fightActions(x); }));   // TODO 26
        Climbing.button(pl, p, c, b, lines, Menus::fightActions);   // TODO 117
        Capers.inFight(p, c, b);   // the 236th: his achievements' own
        Cos.Option rage = Cos.rager(c);   // TODO 52: a rage of his (Berserk, RULED 12-12)
        if (rage != null) {
            String no = Cos.rageRefused(c);
            b.add(btn(rage.name() + (Cos.raging(c) ? ": ON (" + Cos.rageRounds(c, s.fight.round) + " of " + rage.rage().rounds() + " rounds)" : " (" + rage.rage().ap() + " AP)"),
                    no.isEmpty() ? Cos.numbers(rage.rage().onMods(), rage.rage().onOther()) + "; until no foe is in sight or " + rage.rage().rounds()
                            + " rounds, then the crash: " + Cos.numbers(rage.rage().crashMods(), rage.rage().crashOther()) + " for " + Txt.f(rage.rage().crashHours()) + " h"
                            : "not now: " + no,
                    x -> { say(x, pl.battle.rage(x, c)); fightActions(x); }));
        }
        CosWear.buttons(p, s, b);   // TODO 52: the stare
        pl.battle.wheels.buttons(p, s, b);   // TODO 82, the 199th: get on, run down, get off
        Bodies.buttons(p, s, b);   // TODO 51: what his body can do
        Training.fightButtons(p, s, b);   // the 200th: his trained animals, sent or called to heel
        for (java.util.UUID id : Subdue.near(p, pl.battle, s)) {   // TODO 124: from behind, on one not aware of him
            Battle.Target t = s.fight.targets.get(id);
            long un = Math.round(Battle.weaponSkill(pl.character(p), "Unarmed")), need = Subdue.chokeNeed(t);
            b.add(btn("Choke " + t.name + " out", "from behind, quiet, " + Subdue.CHOKE_AP + " AP: Unarmed " + need + (un >= need ? " (you can)" : " (yours " + un + ": a roll at "
                    + Math.round(Rules.criticalChance(un, need)) + " %; failed, he knows of you)"), x -> { say(x, Subdue.choke(x, pl.battle, id)); fightActions(x); }));
        }
        Snares.buttons(p, pl.battle, s, b);   // the 212th: their traps
        Hack.buttons(p, pl.battle, s, b);   // TODO 230: the machines near
        String mute = Hack.mute(p, pl.battle, s);   // the 212th: a link, and no radio to answer it
        if (!mute.isEmpty()) lines.add(line(mute, NamedTextColor.GRAY));
        Feats.fightButtons(p, pl.battle, s, b);   // TODO 59: Silver Tongue
        if (s.fight != null && !s.rallied && pl.character(p).hasPerk("Rally"))   // TODO 57
            b.add(btn("Rally them", "+" + Lead.RALLY + " AP to everyone within " + Math.round(Lead.range(pl.character(p))) + " blocks, once a battle (by itself at your first turn with all of them in range)",
                    x -> { say(x, Lead.rally(pl.battle, x, s, pl.character(x))); fightActions(x); }));
        if (!pl.battle.tamableNear(p, s).isEmpty())   // RULED 12-08 (8)
            b.add(btn("Tame an animal", "Biology over its need in a fight (calm + " + Taming.FIGHT_MARGIN + "), " + Taming.FIGHT_AP + " AP, within "
                    + Txt.f(Taming.FIGHT_REACH) + " blocks: it turns on its own", Menus::tamePick));
        if (!pl.battle.patients(p, s).isEmpty())   // TODO 15
            b.add(btn("Help another (a medic's dose)", "by hand within " + Txt.f(MedDarts.HAND_REACH) + " blocks (" + MedDarts.HAND_AP
                    + " AP), or a plain dart filled with the dose and shot (a Dart gun or a Blowgun in hand)", Menus::helpPick));
        Held.button(p, pl.battle, s, b);   // 293: give up
        if (b.isEmpty()) lines.add(line("Nothing here now: no standing shield, no trap, no weapon in hand, nobody to help.", NamedTextColor.DARK_GRAY));
        menu(p, "In the fight", lines, b, null);
    }

    /** RULED 12-08 (8): the animals within reach to tame in the fight (Q → Tame an animal). */
    static void tamePick(Player p) {
        Battle.State s = pl.battle.state(p);
        if (s == null || s.fight == null) { actions(p); return; }
        long bio = Math.round(pl.character(p).skill("Biology"));
        List<Ui.Btn> b = new ArrayList<>();
        for (java.util.UUID id : pl.battle.tamableNear(p, s)) {
            Battle.Target t = s.fight.targets.get(id);
            int need = Taming.fightNeed(t.foe);
            b.add(btn(t.name + " (Biology " + need + ")", Taming.FIGHT_AP + " AP whatever comes of it, your Biology " + bio + ": " + Try.odds(bio, need) + (bio >= need ? "" : "; it may turn on you"),
                    x -> { say(x, pl.battle.tameInFight(x, id)); fightActions(x); }));
        }
        menu(p, "Tame which?", List.of(line("Your Biology " + bio + "; in a fight an animal needs its calm need + " + Taming.FIGHT_MARGIN + ".",
                NamedTextColor.GRAY)), b, Menus::fightActions);
    }

    /** TODO 15: the others a medic can help in this fight (Q → Help another). */
    static void helpPick(Player p) {
        Battle.State s = pl.battle.state(p);
        if (s == null || s.fight == null) { actions(p); return; }
        List<Ui.Btn> b = new ArrayList<>();
        for (Battle.Patient o : pl.battle.patients(p, s)) {
            double d = p.getLocation().distance(o.e().getLocation());
            b.add(btn(o.name() + " · " + Txt.f(Math.round(d * 10) / 10.0) + " blocks", patientState(o), x -> helpOn(x, o.e().getUniqueId())));
        }
        menu(p, "Help whom?", List.of(line(b.isEmpty() ? "Nobody here to help." : "By hand within " + Txt.f(MedDarts.HAND_REACH) + " blocks ("
                + MedDarts.HAND_AP + " AP), or a plain dart filled with the dose and shot (a Dart gun or a Blowgun in hand).", NamedTextColor.GRAY)), b, Menus::fightActions);
    }

    static String patientState(Battle.Patient o) {
        if (o.enemy()) return "NOT BREATHING (the double dose): naloxone takes him alive";
        Character t = o.c();
        return t.dead ? "dead" : t.inArrest() ? "CLINICAL DEATH" : "HP " + t.hp + "/" + t.hpMax() + (t.hp <= 0 ? " (dying)" : "") + (t.bleeding > 0 ? " · bleeding" : "")
                + (t.breathingStage() ? " · BREATHING STOPPED" : "") + (Poison.poisoned(t) ? " · poisoned" : "");
    }

    /** TODO 15: the doses for one of them: by hand within reach, by dart with a dart weapon in hand (the chance and the share it gets into). */
    static void helpOn(Player p, java.util.UUID id) {
        Battle.State s = pl.battle.state(p);
        Battle.Patient o = s == null ? null : pl.battle.patient(p, s, id);
        if (o == null) { fightActions(p); return; }
        Character c = pl.character(p);
        List<Ui.Btn> b = new ArrayList<>();
        List<Component> lines = new ArrayList<>();
        List<String> cannot = new ArrayList<>();
        double d = p.getLocation().distance(o.e().getLocation());
        lines.add(line(o.name() + " · " + patientState(o) + " · " + Txt.f(Math.round(d * 10) / 10.0) + " blocks · your AP " + s.ap, NamedTextColor.WHITE));
        Battle.Weapon w = pl.battle.dartWeapon(p);
        Rules.Part part = pl.battle.dartPart(o);
        int chance = w == null ? -1 : pl.battle.dartChance(p, s, c, w, o.e(), part);
        boolean near = d <= MedDarts.HAND_REACH + 1e-9, darts = w != null && Battle.plainDarts(s, w) > 0;
        boolean any = false;
        for (String drug : MedDarts.DRUGS) {
            int n = pl.battle.doses(p, s, drug);
            if (n <= 0) continue;
            any = true;
            String no = Battle.refuse(o, drug, c);
            if (no != null) { cannot.add(drug + ": " + no); continue; }
            if (near) b.add(btn(drug + " by hand (" + n + ")", MedDarts.HAND_AP + " AP, no roll",
                    x -> { say(x, pl.battle.helpHand(x, pl.battle.state(x), c, o, drug)); helpOn(x, id); }));
            if (darts && chance >= 0) b.add(btn(drug + " by dart (" + n + ")", Battle.dartAp(c, w) + " AP (a plain dart filled and loaded, a shot aimed at his "
                    + part.label + ", DT " + Battle.dtOn(o, part) + "): to hit " + chance + " %, through it "
                    + Math.round(MedDarts.odds(w.minDmg, w.maxDmg, w.dartPen, Battle.dtOn(o, part)) * 100) + " %; a miss loses the dose",
                    x -> { say(x, pl.battle.helpDart(x, pl.battle.state(x), c, o, drug)); helpOn(x, id); }));
        }
        if (Feats.is(c, "Field Surgeon") && o.c() != null && !o.c().dead && !o.c().inArrest() && o.c().hp <= 0)   // TODO 59
            b.add(btn("Bring back (Field Surgeon)", Battle.SURGEON_AP + " AP, within reach: to 1 HP, the bleeding stopped; once each a fight", x -> { say(x, pl.battle.surgeon(x, pl.battle.state(x), c, o)); helpOn(x, id); }));
        if (!any) cannot.add("You carry none of " + String.join(", ", MedDarts.DRUGS));
        if (!near) cannot.add("By hand: within " + Txt.f(MedDarts.HAND_REACH) + " blocks (step next to him)");
        if (w == null) cannot.add("By dart: a Dart gun or a Blowgun in hand");
        else if (!darts) cannot.add("By dart: no Plain darts (a dart with a dose of its own takes no other)");
        else if (chance < 0) cannot.add("By dart: out of the " + w.name + "'s range (" + w.range + ") or out of sight");
        for (String x : cannot) lines.add(line(x, NamedTextColor.DARK_GRAY));
        menu(p, "Help " + o.name(), lines, b, Menus::helpPick);
    }

    // ------------------------------------------------------------------ the player's own actions
    static void actions(Player p) {
        Character c = pl.character(p);
        List<Ui.Btn> b = new ArrayList<>();
        List<Component> lines = new ArrayList<>();
        List<String> cannot = new ArrayList<>();
        Map<String, Integer> carry = Items.carried(p);
        double[] am = c.arrestMinutes();
        String state = c.dead ? "DEAD" : c.inArrest() ? "CLINICAL DEATH " + Hud.clock(am[0] + am[1]) + (c.arrestCause.isEmpty() ? "" : " (" + c.arrestCause + ")") + ": only others can act"
                : c.unconscious() ? "UNCONSCIOUS: only others can act"
                : "HP " + c.hp + "/" + c.hpMax() + (c.hp <= 0 ? " (dying)" : "") + (c.bleeding > 0 ? " · bleeding " + Txt.f(c.bleeding) : "")
                + (c.sleeping ? " · " + (c.synthetic() ? "cleaning memory" : "resting") : "");
        lines.add(line(c.name + " · " + state, c.hp > 0 && !c.inArrest() && !c.unconscious() ? NamedTextColor.WHITE : NamedTextColor.RED));
        for (String s : Hud.around(c)) lines.add(line(s, NamedTextColor.GOLD));
        boolean able = !c.dead && !c.inArrest() && !c.unconscious();
        if (pl.battle.inEnv(p)) b.add(btn("! End the round", "6 s of game time pass: the air, the gas, bleeding (03b §3c)", x -> pl.battle.endEnvRound(x)));
        // round 11: rounds by the player's own choice, and off when no enemy is near
        if (!pl.battle.inBattle(p)) b.add(btn("Rounds ON", "time stands still between your rounds: move by AP, act, end each round here", x -> { say(x, pl.battle.roundsOn(x, c)); actions(x); }));
        else b.add(btn("Rounds OFF", "only when no enemy that can fight is within " + (int) Battle.ENEMY_NEAR + " blocks and nothing hurts you", x -> { say(x, pl.battle.roundsOff(x, c)); actions(x); }));
        if (able) { gear(p, c, carry, b, cannot); armourRepair(p, c, carry, b, cannot); }
        if (Evolution.evolves(c)) b.add(btn("Evolution (" + Txt.f(c.evoPoints) + " points)", Evolution.status(c), Evolution::menu));   // GMd-BODIES §8
        if (able && Evolution.pouchSize(c) > 0)   // the organs at work (26th)
            b.add(btn("Pouch (" + c.pouch.size() + "/" + Evolution.pouchSize(c) + ")", "small items only a strip search finds; drawn for 0 AP", Evolution::pouch));
        if (able && c.hasPerk(Poison.PROOF)) b.add(btn("A grain of venom", "Mithridates: one " + Poison.VENOM + " a month, +5 % resistance to it, at most 50 (you have " + Math.round(100 * c.venomProof) + "); a weak bite if your body does not hold it",
                    x -> { say(x, Poison.grain(x, c, pl.rnd)); actions(x); }));
        if (c.other("antibody") > 0 && c.evoVenom.isEmpty() && !Evolution.evolves(c))
            b.add(btn("Issti antibody: choose its venom", "one venomous kind, for good", Evolution::antibodyPick));
        if (able && c.other("sense") > 0 && pl.battle.inBattle(p) && pl.battle.state(p) != null)
            b.add(btn("Sensing sense (" + Math.max(0, Math.round(c.other("sense")) - pl.battle.state(p).sensed) + " left)", "a foe's HP, Pain and Blood, 0 AP", Evolution::senseMenu));
        Bodies.actions(p, c, able, b, cannot);   // TODO 51: blood, roots, the healing touch
        if (able && (!pl.battle.inBattle(p) || pl.battle.state(p) != null && pl.battle.state(p).fight == null)) Climbing.button(pl, p, c, b, lines, Menus::actions);   // TODO 117
        if (able && !pl.battle.inBattle(p)) Feats.buttons(p, c, b);   // TODO 59: Fixer, Mutate!
        if (able && !pl.battle.inBattle(p)) Gifts.button(pl, p, c, b);   // TODO 52: what he bought and has not taken
        if (able && !pl.battle.inBattle(p)) Music.homeButton(pl, c, b);
        if (able && !pl.battle.inBattle(p)) Bribe.anybody(pl, p, b, Menus::actions);
        if (able && !pl.battle.inBattle(p)) Flaws.button(pl, p, c, b);
        if (able && !pl.battle.inBattle(p)) Risen.button(pl, p, c, b);   // TODO 47
        if (able && Emp.anyOff(c)) {   // TODO 27: what an EMP switched off, mended by Engineering (a check, no roll)
            if (pl.battle.inBattle(p)) cannot.add("Mend what the EMP switched off: not in rounds");
            else b.add(btn("Mend what the EMP switched off", Emp.line(c) + "; your Engineering " + Math.round(c.skill("Engineering")) + " against "
                    + Emp.MEND_PER_TIER + " a tier (an hour; below it a roll)", x -> { say(x, Emp.mend(c, c.skill("Engineering"), pl.rnd)); String t = pl.battle.inBattle(x) ? null : Hud.pass(c, 60); if (t != null) say(x, t); actions(x); }));
        }
        // TODO 33 (RULED 11-28 evening: every player action without a typed command)
        if (able) b.add(btn("Learn to fight", "is everything ready for a fight? · a practice with a borrowed pistol, three minutes", FightSchool::menu));   // the 288th
        if (able && !pl.battle.inBattle(p)) b.add(btn("Your hands in a fight", "a second weapon or a shield in the left hand", LeftHand::page));   // the 287th
        if (able && (Accessories.held(p) != null || Items.worn(p.getInventory().getItemInMainHand()) != null))
            b.add(btn("Fit to what you hold", "a gun's or a bow's accessories, an armour piece's upgrades: fit or take off (Crafting "
                    + Accessories.FIT_CRAFTING + ")", x -> fitPage(x, c)));
        if (able) {
            if (c.bleeding > 0 || (c.hp < c.hpMax() && c.inSlot("treatment:dressing") == null))
                b.add(btn(c.bleeding > 0 ? "First aid (stop your bleeding)" : "Dress your wounds", c.bleeding > 0 ? "the bleeding stops"
                        : "Medicine 20 (" + Try.odds(c.skill("Medicine"), 20) + ") and a dressing: the healing rate +1 for the next 24 hours", x -> { say(x, firstAid(x, c, c, "your")); actions(x); }));
            if (!pl.battle.inBattle(p)) wounds(p, c, lines, b, Menus::actions);
            // round 9: outside the base a character's own days since a wash count; a wash ends them
            b.add(btn(c.outside ? "Back in the base" : "Leave the base", c.outside ? "the base's daily washing covers you again"
                    : "outside, your own days since a wash count (Dirty from 3, Filthy from 7)", x -> { c.outside = !c.outside; actions(x); }));
            if (c.outside && c.unwashedDays > 0)
                b.add(btn("Wash (2 l)", washText(), x -> { c.unwashedDays = 0; say(x, "Washed. " + washText()); actions(x); }));
            // 04b §5 (Marek 11-24: *"washing with soap should be a setting"*): his switch, a bar from the pack every 14 days
            int bars = carry.getOrDefault(Diseases.SOAP_ID, 0);
            b.add(btn(c.washSoap ? "Soap: ON" : "Soap: OFF", c.washSoap
                    ? (c.soapDays > 0 ? "you wash with soap: catching from the sick ×" + Diseases.SOAP + "; this bar " + Math.round(c.soapDays) + " more days"
                    : "no bar left: carry Soap (Chemicals II) and a new one is taken") + "; " + bars + " in your pack"
                    : "wash with soap: ×" + Diseases.SOAP + " on catching from the sick (04b §5), a bar lasts " + Math.round(Diseases.SOAP_DAYS) + " days; "
                    + bars + " in your pack", x -> { c.washSoap = !c.washSoap; actions(x); }));
            // Marek 11-24: eating and drinking from the pack (in the base the base's daily lot feeds you while the GM passes time)
            List<String> foods = new ArrayList<>(), waters = new ArrayList<>();
            for (String id : carry.keySet()) {
                String[] th = Items.thing(id);
                if (th == null) continue;
                if (th[0].equals("Food")) foods.add(id);
                if (th[0].equals("Water")) waters.add(id);
            }
            String noEat = Meals.cannotEat(c), noDrink = Meals.cannotDrink(c);
            if (noDrink == null && Meals.drinkWait(c) > 1e-9) noDrink = Meals.drinkWaitText(c);   // 04 §3: 1.25 l an hour
            if (!foods.isEmpty() && noEat == null) b.add(btn("Eat", "a portion: Food +" + Math.round(Meals.PORTION) + " (a light meal; "
                    + "the tier is the harm, 04 §3.9)", x -> eat(x, c, false)));
            else cannot.add("Eat: " + (noEat != null ? noEat : "you carry no food"));
            if (!waters.isEmpty() && noDrink == null) b.add(btn("Drink", "a litre: Water +" + Math.round(Meals.LITRE) + " (the tier is the harm, "
                    + "04 §3.9)", x -> eat(x, c, true)));
            else cannot.add("Drink: " + (noDrink != null ? noDrink : "you carry no water"));
            for (Map.Entry<String, Integer> e : Meds.injectors(p).entrySet()) {   // 04i §6a: the Stimpak, the Super Stimpak, the Hypo
                String in = e.getKey();
                if (c.dead || c.inArrest() || (!in.equals("Hypo") && c.hp >= c.hpMax() && c.bleeding <= 0)) continue;
                b.add(btn("Use " + in + " (" + e.getValue() + ")", injectorText(in), x -> { say(x, inject(x, c, "you", in)); actions(x); }));
            }
            if (Meds.count(p, "Splint") > 0 && c.brokenLegs > c.splints.size() && !c.dead)   // 0.108.0
                b.add(btn("Splint your leg (" + Meds.count(p, "Splint") + ")", "your Medicine 20 (a check): it knits in 6 weeks", x -> { say(x, splintWith(x, c, c)); actions(x); }));
            if (Meds.count(p, "Trauma pack") > 0 && !c.dead && !c.inArrest())
                b.add(btn("Trauma pack (" + Meds.count(p, "Trauma pack") + ")", "on yourself: 10 minutes, your Medicine 40 (a check)", x -> { say(x, trauma(x, c, c)); actions(x); }));
            for (Map.Entry<String, Integer> e : Meds.selfUse(p).entrySet()) {   // 04i: vitamin C, a blood bag, antivenom, the vaccines
                String mn = e.getKey();
                b.add(btn("Use " + mn + " (" + e.getValue() + ")", "a dose, on yourself", x -> {
                    if (Meds.wrong(c, mn) != null) { say(x, "! " + Meds.wrong(c, mn)); actions(x); return; }
                    if (Meds.take(x, mn, 1) < 1) return;
                    say(x, Meds.useSelf(c, mn, pl.rnd));
                    actions(x);
                }));
            }
            for (Map.Entry<String, Integer> e : carry.entrySet()) {
                if (!e.getKey().startsWith("chem:")) continue;
                Data.Chem ch = Data.CHEMS.get(e.getKey().substring(5));
                if (ch == null) continue;
                String no = Care.watched(c, ch.name());   // 04e (the 274th): somebody sits with him
                if (no != null) { cannot.add(no.substring(2)); continue; }
                b.add(btn("Take " + ch.name() + " (" + e.getValue() + ")", chemText(ch), x -> {
                    if (!Items.take(x, "chem:" + ch.name())) return;
                    say(x, Part3.dose(c, new String[]{"dose", ch.name()}, pl.rnd));
                    actions(x);
                }));
            }
            b.add(btn(c.synthetic() ? (c.sleeping ? "Stop cleaning memory" : "Clean memory") : (c.sleeping ? "Get up" : "Rest / sleep"),
                    (c.synthetic() ? "Memory +4 an hour while time passes" : "while time passes: Sleep +4 an hour, Pain −3")
                            + (c.healingRate() < 0 ? "; Fatal Radiation Poisoning: you LOSE " + -c.healingRate() + " HP every 8 hours, resting or not"
                            : "; every 8 hours of rest without bleeding heal " + c.healingRate() + " HP (your healing rate)"),
                    x -> { c.sleeping = !c.sleeping; c.restHours = 0; if (c.sleeping) c.working = false; actions(x); }));
            b.add(btn(c.working ? "Stop working" : "Work in the base", "downtime work: 1 XP an hour while the GM passes time (06b), "
                    + "into your group's pool too" + (c.workedHours > 0 ? "; " + c.workedHours + " h waiting" : ""),
                    x -> { c.working = !c.working; if (c.working) c.sleeping = false; actions(x); }));
            if (pl.elevators != null) pl.elevators.button(p, b);   // TODO 256: at an elevator's door
            if (pl.bats != null && pl.bats.at(p) >= 0 && !pl.battle.inBattle(p)) {   // TODO 77 (12-04): in a bats' roost under Jihlava
                b.add(btn("Collect guano", "an hour scraping the roost's floor: Bat guano, Chemicals I (the nitre of black powder)",
                        x -> { say(x, pl.bats.collectGuano(x, c)); actions(x); }));
                if (Travel.season == 0) b.add(btn("Gather the sleeping bats", "winter: an hour picking torpid bats off the vault ("
                        + Bats.GATHER_BASE + " and half your Survival), 50 a portion of Raw meat", x -> { say(x, pl.bats.gatherBats(x, c)); actions(x); }));
                else cannot.add("Gather the sleeping bats: only in winter, when they hibernate");
            }
            if (c.synthetic()) {
                if (nearCharger(p)) b.add(btn("Recharge", "an hour at the charging point: Power +30 (the GM passes the hour)", x -> {
                    c.survival.put(Rules.Stat.FOOD, Math.min(c.max(Rules.Stat.FOOD), c.survival.get(Rules.Stat.FOOD) + 30));
                    say(x, "Power " + Math.round(c.survival.get(Rules.Stat.FOOD)) + "/" + Math.round(c.max(Rules.Stat.FOOD)));
                    actions(x);
                }));
                else cannot.add("Recharge: no charging point near (a redstone block within 3 blocks)");
                if (c.hasPerk("Self-Diagnosis") && c.hp < c.hpMax() && !c.dead) {   // TODO 44
                    String no = Try.again(c, "mend yourself");
                    int hp = Math.max(1, (int) Math.round(c.skill("Engineering") / 10));
                    if (!no.isEmpty()) cannot.add("Mend yourself: once a day");
                    else if (pl.battle.inBattle(p)) cannot.add("Mend yourself: not in rounds");
                    else b.add(btn("Mend yourself (+" + hp + " HP)", "an hour at your own hatch, no kit; once a day (Engineering ÷ 10)", x -> {
                        Try.wait(c, "mend yourself", 24);
                        String news = Hud.pass(c, 60);
                        c.healReal(hp);
                        say(x, "An hour's work on yourself: HP " + c.hp + "/" + c.hpMax() + "." + (news == null ? "" : " " + news));
                        actions(x);
                    }));
                }
                b.add(btn("Take a cell", "a unit of Power II or better from your pack: III = a day on the road, II a third, IV three days", x -> { say(x, Company.cell(x, c)); actions(x); }));
            }
            double rads = c.survival.getOrDefault(Rules.Stat.RADS, 0.0);
            if (rads >= 100 && !c.holds("mutation")) b.add(btn("Expel rads (yearly)", "once a year: 100-500 rads out for ONE mutation; "
                    + "d100 + (Luck − 5) × 4 − 10 a 100 above the first: 50 % bad, 30 neutral, 20 good at Luck 5", x -> expel(x, c)));
            else if (rads < 100) cannot.add("Expel rads: you hold under 100 rads");
            else cannot.add("Expel rads: once a year (next in " + Math.round(c.left("mutation") / 24) + " game days)");
            if (carry.keySet().stream().noneMatch(k -> k.startsWith("chem:"))) cannot.add("Take a chem: you carry none");
        }
        List<Who> by = around(p, 4);
        for (Who o : by) {
            Character oc = o.c();
            String tag = oc.dead ? " (dead)" : oc.inArrest() ? " (CLINICAL DEATH)" : oc.hp <= 0 ? " (dying)" : oc.bleeding > 0 ? " (bleeding)" : "";
            b.add(btn((tag.contains("CLINICAL") || tag.contains("dying") ? "! " : "") + o.name() + (o.npc() ? " (NPC)" : "") + tag,
                    "what you can do for or to " + o.name(), x -> on(x, whoOf(o.entity()))));
        }
        if (by.isEmpty()) cannot.add("Help someone: nobody within 4 blocks");
        Clones.button(pl, p, c, b);   // TODO 52
        if (c.dead && !c.group.isEmpty() && !pl.roster.pop.membersOf(c.group).isEmpty())
            b.add(btn("! A new character from " + c.group, "your character is dead: make a new one from his group (its template and "
                    + "training, XP = the pool / the headcount; your own attributes, traits and perks; the last 2 levels' points again)", x -> takeOverPick(x, c)));
        if (c.perksDue() > 0 && !c.dead) b.add(btn("Pick a perk (" + c.perksDue() + ")", "a perk level: the perks whose gate you meet", x -> perkPick(x, c, null)));
        if (pl.production.prologue) b.add(btn("The shelter (day " + Prologue.day(pl) + ")", "the prologue: its rooms, their state, the plaques, the notices", x -> Prologue.menu(pl, x)));   // TODO 105
        if (!pl.production.hauls.containsKey(p.getUniqueId().toString()))
            b.add(btn("The last-minute haul", "day D, the prologue: grab ONE haul for the base on the way down into the shelter (once)", Hauls::page));
        if (ShelterPeople.open(pl, p, "outside"))   // the 194th: the prologue's pages open one by one
            b.add(btn("Travel (the world map)", "the party's journey to a place: a roll every 4 hours on the way (part 9d)", x -> Travel.menu(pl, x)));
        else if (!Loot.bodies.isEmpty() && !pl.battle.inBattle(p)) b.add(btn("The field: " + Loot.bodies.size() + " bod" + (Loot.bodies.size() == 1 ? "y" : "ies"), "search, butcher (Survival), treat or take samples (Medicine)", x -> Loot.menu(pl, x)));   // the 289th: the shelter's own fights
        Drift.button(p, b);   // the 284th
        b.addAll(Quests.buttons(pl, p));   // TODO 94: what he found and keeps
        b.addAll(Bees.actions(pl, p));   // RULED 12-03 (2): the bees he carries, a colony founded
        b.addAll(Dream.actions(pl, p));   // RULED 12-04 (2): the dream frogs he carries, their sweat
        b.addAll(BeastGifts.actions(p, c));   // TODO 272: what his own body gives and drinks
        b.addAll(Geese.actions(pl, p));   // RULED 12-04 (2): the guard geese he carries, into the base's pens
        b.addAll(Taming.actions(pl, p));   // RULED 12-08 (7): the wild animals bound at the base, to tame
        Training.actions(pl, p, b);   // the 200th: the animals taught
        Programs.actions(pl, p, b);   // TODO 230: his robots and drones programmed
        if (ShelterPeople.open(pl, p, "groups")) b.add(btn("Groups", "the base's people: each group's level, its points to spend (any player levels them up), lessons", Menus::groups));
        String dg = Disguise.faction(c);
        b.add(btn("Disguise" + (dg.isEmpty() ? "" : " (as " + Reputation.name(dg) + ")"), "in another faction's marked pieces you pass as one of them (the 170th-171st)", Menus::disguise));
        if (!Dears.of(c).isEmpty()) b.add(btn("People you know (" + c.dears.size() + ")", "who they are, where they live, what they think of you", x -> Dears.all(pl, x)));   // 257
        int caps = Captives.of(pl.roster.pop).size(), stopped = Machines.of(pl.roster.pop).size();   // OPEN 22: the stopped machines there too
        if (caps + stopped > 0) b.add(btn("Captives (" + caps + ")" + (stopped > 0 ? ", machines (" + stopped + ")" : ""), "the base's captives (TODO 14): guard them, talk them round, put them to work, their blood, ransom, free them",
                CaptiveMenus::captives));
        if (Raids.open()) b.add(Raids.button(pl));   // TODO 280, 285
        b.add(btn("Production", "the base's buildings, their jobs and crews (part 7): any player runs them", Works::main));
        if (!pl.battle.inBattle(p)) b.add(btn((c.figure == null || c.figure.made ? "" : "! ") + "Your look", "hair, clothes, colours: made here, for a skin of your own is not worn in the game", x -> FigureMenus.mine(x, c)));   // 276
        b.add(btn("My sheet", "your character sheet", x -> SheetView.open(x, c, SheetView.Page.OVERVIEW)));
        boolean all = pl.hud.showAll.contains(p.getUniqueId());
        b.add(btn(all ? "Sidebar: all stats" : "Sidebar: only the stats past stage 0", "click to switch what the sidebar shows",
                x -> { if (!pl.hud.showAll.remove(x.getUniqueId())) pl.hud.showAll.add(x.getUniqueId()); actions(x); }));
        b.add(btn("New character…", "the creation form: when you finish it, it REPLACES this character (ask the GM first)", x -> newCharacter(x, c)));
        if (p.hasPermission("falloutak.gm")) b.add(btn("GM menu", "the game master's tools", Menus::gm));
        if (!cannot.isEmpty()) {
            lines.add(line("Not now:", NamedTextColor.DARK_GRAY));
            for (String s : cannot) lines.add(line(" " + s, NamedTextColor.DARK_GRAY));
        }
        lines.add(line("Game time passes only by the GM (or a fight's rounds); right-click someone to act on him.", NamedTextColor.DARK_GRAY));
        menu(p, "Actions", lines, b, null);
    }

    /**
     * The breath and the gear worn (03b §3c): hold your breath in a gas, put on the gas mask with the filters you carry, an air bottle
     * (an hour), earplugs or electronic muffs. Worn things are the character's; the items stay in the pack (an air bottle is used up).
     */
    static void gear(Player p, Character c, Map<String, Integer> carry, List<Ui.Btn> b, List<String> cannot) {
        if (c.holdingBreath) b.add(btn("Breathe again", "Oxygen refills (+5 a round in clean air); the gas gets in", x -> { c.holdingBreath = false; actions(x); }));
        else if (c.gasHere() != null && !c.noAir())
            b.add(btn("Hold your breath", "the " + c.gasHere().name() + " stays out; Oxygen −1 a round (" + Math.round(c.survival.getOrDefault(Rules.Stat.OXYGEN, 0.0))
                    + " left); you gasp at 0", x -> { c.holdingBreath = true; actions(x); }));
        if (c.wearing.contains("Gas mask"))
            b.add(btn("Take off the gas mask", "(4 AP in rounds)", x -> {
                if (!pl.battle.spend(x, 4, "the gas mask off")) { actions(x); return; }
                c.wearing.remove("Gas mask"); actions(x); }));
        else if (carry.containsKey("gear:Gas mask") && !c.wearing.contains("Small gas mask")) {
            if (!filter(carry)) cannot.add("Put on the gas mask: it needs a gas filter");
            else b.add(btn("Put on the gas mask", "with your gas filter: every gas but bad air; the eyes too (4 AP in rounds)", x -> {
                if (!pl.battle.spend(x, 4, "the gas mask")) { actions(x); return; }
                c.wearing.add("Gas mask");
                actions(x);
            }));
        }
        if (c.wearing.contains("Small gas mask") || (carry.containsKey("gear:Small gas mask") && !c.wearing.contains("Gas mask")))
            b.add(btn(c.wearing.contains("Small gas mask") ? "Take off the small gas mask" : "Put on the small gas mask",
                    "mouth and nose only: the breath, not the eyes (2 AP in rounds; or right click it in hand)", x -> { smallMask(x, c); actions(x); }));
        if (c.wearing.contains("Air bottle"))
            b.add(btn("Take off the air bottle", Math.round(c.bottleMinutes) + " minutes left (kept for the next time)", x -> { c.wearing.remove("Air bottle"); actions(x); }));
        else if (c.bottleMinutes > 0 || carry.containsKey("gear:Air bottle"))
            b.add(btn("Put on the air bottle", (c.bottleMinutes > 0 ? Math.round(c.bottleMinutes) + " minutes left in the open one" : "a new bottle: an hour of air")
                    + "; every gas and no air at all", x -> {
                if (!pl.battle.spend(x, 4, "the air bottle")) { actions(x); return; }
                if (c.bottleMinutes <= 0) { if (!Items.take(x, "gear:Air bottle")) return; c.bottleMinutes = 60; }
                c.wearing.add("Air bottle");
                actions(x);
            }));
        if (carry.containsKey("gear:Nut"))   // 09c §1.3 (round 9)
            b.add(btn("Throw a nut (" + carry.get("gear:Nut") + ")", "where you look, up to 10 blocks: it sets off the first anomaly on its way and shows its edge (2 AP in rounds)", x -> {
                if (!pl.battle.spend(x, 2, "a nut")) { actions(x); return; }
                if (!Items.take(x, "gear:Nut")) return;
                say(x, pl.anomalies.throwNut(x));
                actions(x);
            }));
        pl.anomalies.strange.button(p, c, b, Menus::actions);   // TODO 84: the stopped watch, the electronics off
        for (Player q : pl.anomalies.held(p))   // the 256th: the rope; 09c §1
            b.add(btn("Pull " + pl.character(q).name + " out by the rope", Anomalies.HAUL_AP + " AP in rounds; Strength × 10: " + Math.round(Anomalies.arm(c)) + " of " + pl.anomalies.haulNeed(q) + ", " + Try.odds(Anomalies.arm(c), pl.anomalies.haulNeed(q)),
                    x -> { say(x, pl.anomalies.haul(x, q)); actions(x); }));
        if (c.wearing.contains("Hazard suit")) b.add(btn("Take off the hazard suit", "", x -> { c.wearing.remove("Hazard suit"); actions(x); }));
        else if (carry.containsKey("gear:Hazard suit") && !pl.battle.inBattle(p))   // minutes to put on: not in rounds [mine]
            b.add(btn("Put on the hazard suit", Items.describe("gear:Hazard suit"), x -> { c.wearing.add("Hazard suit"); actions(x); }));
        for (String ear : List.of("Earplugs", "Electronic muffs")) {
            boolean plugs = ear.equals("Earplugs");
            if (c.wearing.contains(ear)) b.add(btn((plugs ? "Take out" : "Take off") + " the " + ear.toLowerCase(Locale.ROOT), "", x -> { c.wearing.remove(ear); actions(x); }));
            else if (carry.containsKey("gear:" + ear))
                b.add(btn((plugs ? "Put in" : "Put on") + " the " + ear.toLowerCase(Locale.ROOT), Items.describe("gear:" + ear), x -> {
                    if (!pl.battle.spend(x, 2, "the " + ear.toLowerCase(Locale.ROOT))) { actions(x); return; }
                    c.wearing.removeAll(List.of("Earplugs", "Electronic muffs"));
                    c.wearing.add(ear);
                    actions(x);
                }));
        }
        if (c.wearing.contains("Glasses")) b.add(btn("Take off the glasses", "", x -> { c.wearing.remove("Glasses"); Achievements.glassesSync(c); actions(x); }));
        else if (carry.containsKey("gear:Glasses"))   // 22nd: glasses an item
            b.add(btn("Put on the glasses", Items.describe("gear:Glasses"), x -> {
                if (!pl.battle.spend(x, 1, "the glasses")) { actions(x); return; }
                c.wearing.add("Glasses");
                Achievements.glassesSync(c);
                actions(x);
            }));
    }

    /** A filter for a mask in the pack (the 151st: one for every gas; an old CO filter counts). */
    static boolean filter(Map<String, Integer> carry) { return carry.containsKey("gear:Gas filter") || carry.containsKey("gear:CO filter"); }

    /**
     * The small gas mask (Marek 11-18: *"Small one I would use as active item, big one seems more like a helmet."*): right click it in
     * hand, or the Actions; 2 AP in rounds; mouth and nose only, so the eyes are not kept from a gas [mine].
     */
    static void smallMask(Player p, Character c) {
        if (c.dead || c.inArrest() || c.unconscious()) return;
        if (c.wearing.contains("Small gas mask")) {
            if (!pl.battle.spend(p, 2, "the small gas mask off")) return;
            c.wearing.remove("Small gas mask");
            say(p, "the small gas mask is off");
            return;
        }
        if (c.wearing.contains("Gas mask")) { say(p, "! you wear the big gas mask"); return; }
        Map<String, Integer> carry = Items.carried(p);
        if (!carry.containsKey("gear:Small gas mask")) return;
        if (!filter(carry)) { say(p, "! the small gas mask needs a gas filter"); return; }
        if (!pl.battle.spend(p, 2, "the small gas mask")) return;
        c.wearing.add("Small gas mask");
        say(p, "the small gas mask is on; the eyes stay bare");
    }

    /**
     * Armour repair (05c, New Vegas's: combine with a spare of the same piece, up to 100 % whatever the skill): the
     * better + 5 + 5 % of the other + 0.15 × the skill; the spare is used up. The skill: Crafting, or
     * Engineering for the powered and electric sets. Not in rounds [mine].
     */
    /** 162 (a), 96th (*"repair repairs what it is worth as well"*): an armour repair kit's points on a piece, at most the kit's worth of
     *  the piece's x the repairer's skill (97th, {@link Combat#repairFactor}: a master gets three times an unskilled hand's out of it);
     *  on leather its full points, on a power armour's piece a sliver: there the workbench's repair job by its parts. */
    static double kitGain(Character.Worn w, double skill, boolean fixit) {
        double full = Combat.kitRepair(w.condition(), skill, fixit) - w.condition();
        int piece = Talks.worth(Items.armourId(w.set(), w.slot()));
        return piece <= 0 ? full : Math.min(full, 100.0 * Talks.worth("gear:Armour repair kit") * Combat.repairFactor(skill, fixit) / piece);
    }

    static void armourRepair(Player p, Character c, Map<String, Integer> carry, List<Ui.Btn> b, List<String> cannot) {
        for (Character.Worn w : new ArrayList<>(c.armour.values())) {
            if (!c.fits(w) && !pl.battle.inBattle(p))   // 05c §9.5: made for another body, it gives nothing until refitted
                b.add(btn("Refit the " + w.set() + " (" + w.slot().toLowerCase(Locale.ROOT) + ")", "made for a " + w.fitName() + " body, yours is "
                        + c.fit() + ": it gives nothing until refitted (Crafting " + Character.craftingFor(Data.ARMOUR.containsKey(w.set())
                        ? Data.ARMOUR.get(w.set()).tier() : 1) + ", an hour a kg)", x -> { say(x, c.refit(w.slot())); Items.writeArmour(x, c); actions(x); }));
            if (w.condition() >= 100 - 1e-6) continue;
            Data.Armour a = Data.ARMOUR.get(w.set());
            if (a == null) continue;
            String id = Items.armourId(w.set(), w.slot()), piece = w.set() + " (" + w.slot().toLowerCase(Locale.ROOT) + ")";
            boolean kit = carry.containsKey("gear:Armour repair kit");
            if (!carry.containsKey(id) && !kit) { cannot.add("Repair the " + piece + ": no spare of it to take apart, no armour repair kit"); continue; }
            if (pl.battle.inBattle(p)) { cannot.add("Repair: not in rounds"); continue; }
            double skill = c.skill(a.repair());
            boolean fixit = c.perks.stream().anyMatch(f -> f.name().equals("Mr. Fixit"));
            if (kit) {
                double gain = kitGain(w, skill, fixit);
                b.add(btn("Repair the " + piece + " with a kit (" + carry.get("gear:Armour repair kit") + ")", Math.round(w.condition()) + " % +"
                        + Math.round(gain) + ": " + a.repair() + " " + Math.round(skill) + (fixit ? ", Mr. Fixit x2" : "") + " (05c §5; the kit is used up)", x -> {
                    if (!Items.take(x, "gear:Armour repair kit")) { say(x, "! no kit"); actions(x); return; }
                    double now = w.condition() + kitGain(w, skill, fixit);
                    c.armour.put(w.slot(), w.at(now));
                    Items.writeArmour(x, c);
                    say(x, "the " + piece + ": " + Math.round(w.condition()) + " → " + Math.round(now) + " % (an armour repair kit, " + a.repair() + " " + Math.round(skill) + ")");
                    actions(x);
                }));
            }
            if (!carry.containsKey(id)) continue;
            b.add(btn("Repair the " + piece, Math.round(w.condition()) + " % with a spare: "
                    + a.repair() + " " + Math.round(skill) + (fixit ? ", Mr. Fixit x2" : "") + " (05c; the spare is used up)", x -> {
                Double spare = null;
                for (org.bukkit.inventory.ItemStack it : x.getInventory().getStorageContents()) {
                    Character.Worn s = Items.worn(it);
                    if (s != null && Items.id(it).equals(id)) { spare = s.condition(); break; }
                }
                if (spare == null || !Items.take(x, id)) { say(x, "! no spare"); actions(x); return; }
                double now = Combat.combineRepair(w.condition(), spare, skill, fixit);
                c.armour.put(w.slot(), w.at(now));
                Items.writeArmour(x, c);
                say(x, "the " + w.set() + " (" + w.slot().toLowerCase(Locale.ROOT) + "): " + Math.round(w.condition()) + " % and a spare at " + Math.round(spare)
                        + " % → " + Math.round(now) + " % (" + a.repair() + " " + Math.round(skill) + ")");
                actions(x);
            }));
        }
    }

    static void expel(Player p, Character c) {
        int most = (int) Math.max(100, Math.min(500, 100 * Math.floor(c.survival.getOrDefault(Rules.Stat.RADS, 0.0) / 100)));
        ask(p, "Expel rads", "More rads out = a worse roll (−10 a 100 above the first). No Lucky Escape.",
                List.of(Ui.In.numberRange("rads", Component.text("Rads"), 100, most).step(100f).initial(100f).width(300).build()),
                form("Expel", "roll the mutation", (v, x) -> {
                    String out = c.mutate(Math.round(v.getFloat("rads")), pl.rnd);
                    if (out.startsWith("d100")) c.hold("mutation", 8760);
                    say(x, out);
                    tellGm(x.getName() + " expelled rads: " + out);
                }), Menus::actions);
    }

    // ------------------------------------------------------------------ actions on another character (a player or an NPC)
    /** His own open wounds (the 289th: until then only another's had a button): all of them at once, one litre or one dose each. */
    static void wounds(Player p, Character c, List<Component> lines, List<Ui.Btn> b, Consumer<Player> back) {
        int n = c.openWounds.size();
        if (n == 0) return;
        double worst = 0, left = 0;
        boolean wash = false, clean = false;
        for (Wounds.Wound w : c.openWounds) {
            worst = Math.max(worst, w.clean ? 0 : Wounds.pct(c, w));
            left = Math.max(left, Wounds.WINDOW - (c.now() - w.at));
            wash |= !w.irrigated;
            clean |= !w.antiseptic;
        }
        lines.add(line("You have " + n + (n == 1 ? " open wound" : " open wounds") + ": up to " + Txt.f(worst) + " % that one festers, settled within " + Math.round(Math.max(0, left) * 60) + " minutes. Clean them before that: a bite is the dirtiest there is.", NamedTextColor.RED));
        String water = Wounds.waterOf(p), anti = Wounds.antisepticOf(p);
        if (wash && water != null) b.add(btn("Wash your wounds out (" + n + ")", "clean water (" + water + "), a litre each: the infection roll one class better", x -> { say(x, Wounds.all(x, c, "irrigate", c.skill("Medicine"), pl.rnd)); back.accept(x); }));
        if (clean && anti != null) b.add(btn("Antiseptic on your wounds (" + n + ")", anti + " (" + Math.round(Wounds.ANTISEPTICS.get(anti)) + " %), one each: one class better; it stings", x -> { say(x, Wounds.all(x, c, "antiseptic", c.skill("Medicine"), pl.rnd)); back.accept(x); }));
        if (wash && water == null && anti == null) lines.add(line("Nothing to clean them with: boiled, chlorinated or purified water, saline, an antiseptic.", NamedTextColor.GRAY));
    }

    static void on(Player p, Who o) {
        if (o == null) return;
        Character me = pl.character(p), t = o.c();
        if (me.dead || me.inArrest()) { say(p, "! you cannot act"); return; }
        List<Ui.Btn> b = new ArrayList<>();
        List<Component> lines = new ArrayList<>();
        List<String> cannot = new ArrayList<>();
        Map<String, Integer> carry = Items.carried(p);
        double med = me.skill("Medicine");
        double[] am = t.arrestMinutes();
        lines.add(line(o.name() + (o.npc() ? " (NPC)" : "") + " · " + t.template + " · " + (t.dead ? "DEAD" : t.inArrest() ? "CLINICAL DEATH " + Hud.clock(am[0] + am[1])
                + (t.arrestCause.isEmpty() ? "" : " (" + t.arrestCause + ")") + (t.cprFrom >= 0 ? ", CPR running" : "")
                : "HP " + t.hp + "/" + t.hpMax() + (t.bleeding > 0 ? ", bleeding" : "") + (t.unconscious() ? ", UNCONSCIOUS" : "")), NamedTextColor.WHITE));
        for (String s : Hud.around(t)) lines.add(line(s, NamedTextColor.GOLD));
        if (t.inArrest()) {
            if (t.cprFrom < 0 && t.tpl().atDeath().isEmpty())
                b.add(btn("! Start CPR", "anyone can: the window ×2 (3 % a minute lost instead of 7)", x -> { t.cprFrom = t.now(); say(x, "CPR on " + o.name() + "."); on(x, whoOf(o.entity())); }));
            List<String> eq = new ArrayList<>(List.of("hands"));
            if (carry.containsKey("gear:Adrenaline")) eq.add("adrenaline");
            if (carry.containsKey("gear:Defibrillator")) eq.add("defibrillator");
            String block = t.arrestBlock();   // 03b §3c: "the cause dealt with first where it lasts"
            Character.Effect pump = Emp.pumpOff(t);   // TODO 39: an EMP stopped his Artificial Heart: restarting it IS the revival
            if (pump != null) {
                eq.clear();
                double eng = me.skill("Engineering");
                int need = Emp.need(Emp.tier(pump.name()));
                double ch = Rules.criticalChance(eng, need);
                if (pl.battle.inBattle(p)) cannot.add("Restart the " + Emp.base(pump.name()) + ": not in rounds");
                else b.add(btn("! Restart the " + Emp.base(pump.name()) + " " + (Rules.sure(ch) ? "(sure)" : pct(ch)), "your Engineering " + Math.round(eng) + " against " + need
                        + " (25 a tier): sure at it, below it a roll; one try a game minute", x -> restart(x, whoOf(o.entity()))));
            } else if (block != null) { cannot.add("Revive: " + block); eq.clear(); }
            for (String e : eq) {
                double ch = t.revivalChance(med, Rules.EQUIPMENT.get(e));
                b.add(btn("! Revive (" + e + ") " + (Rules.sure(ch) ? "(sure)" : pct(ch)), "Medicine " + Math.round(med) + " / 2 × " + Rules.EQUIPMENT.get(e) + " against the need "
                        + Math.round(t.revivalNeed()) + " (100 + 7 % a minute, 3 % with CPR): sure at it, below it a roll that may fumble; one try a game minute"
                        + (e.equals("adrenaline") ? "; the adrenaline is used up" : ""), x -> revive(x, whoOf(o.entity()), e)));
            }
            if (!carry.containsKey("gear:Defibrillator")) cannot.add("Revive with a defibrillator: you carry none");
        }
        if (t.synthetic() && !t.dead) b.add(btn("Put a cell in " + o.name(), "a unit of Power II or better from your pack; it has " + Math.round(100 * t.fraction(Rules.Stat.FOOD)) + " % of its Power",
                x -> { say(x, Company.cell(x, whoOf(o.entity()).c())); on(x, whoOf(o.entity())); }));   // the 217th: switched off at 0
        // 04b, 04c §7 (09e round 3: "the plugin doesn't simulate diseases - please add that."): the shown diseases and their actions
        if (!t.dead)
            for (Diseases.Case k : new ArrayList<>(t.diseases)) {
                Diseases.Disease d = Diseases.ALL.get(k.name);
                if (d == null || (k.incubation > 0 && !Works.gm(p))) continue;
                String st = k.incubation > 0 ? "incubating" : d.stages().get(Math.max(0, k.stage)).name();
                lines.add(line("Ill: " + d.name() + " (" + st + ")", NamedTextColor.RED));
                if (!Diseases.actions(d, k).isEmpty())
                    b.add(btn("Treat: " + d.name() + " (" + st + ")", d.real(), x -> treatDisease(x, whoOf(o.entity()), d.name())));
            }
        // 04d §1 (0.117.0): the poison, its depots and what holds them
        // 04c §2 (0.119.0): the wounds still open (their first hour): irrigate, an antiseptic, the stitches
        if (!t.dead && !t.openWounds.isEmpty()) {
            for (String s : Wounds.show(t).split("\n")) lines.add(line(s, NamedTextColor.RED));
            for (int k = 0; k < t.openWounds.size(); k++) {
                int wi = k;
                String wn = t.openWounds.size() > 1 ? " " + (k + 1) : "";
                String water = Wounds.waterOf(p), anti = Wounds.antisepticOf(p);
                if (water != null) b.add(btn("Irrigate the wound" + wn, "clean water (" + water + "): the infection roll one class better", x -> {
                    String r = Wounds.treat(t, wi, "irrigate", 0, me.skill("Medicine"), pl.rnd);
                    if (!r.startsWith("!")) Wounds.takeOne(x, water);
                    say(x, o.name() + ": " + r);
                    if (o.player() != x) o.tell(x.getName() + ": " + r, NamedTextColor.YELLOW);
                    on(x, whoOf(o.entity()));
                }));
                else cannot.add("Irrigate the wound: no clean water (boiled, chlorinated, purified, saline)");
                if (anti != null) b.add(btn("Antiseptic on the wound" + wn, anti + " (" + Math.round(Wounds.ANTISEPTICS.get(anti)) + " %): one class better;"
                        + " on an operation's cut no roll at all; it stings", x -> {
                    String r = Wounds.treat(t, wi, "antiseptic", Wounds.ANTISEPTICS.get(anti), me.skill("Medicine"), pl.rnd);
                    if (!r.startsWith("!")) Wounds.takeOne(x, anti);
                    say(x, o.name() + ": " + r);
                    if (o.player() != x) o.tell(x.getName() + ": " + r, NamedTextColor.YELLOW);
                    on(x, whoOf(o.entity()));
                }));
                else cannot.add("Antiseptic on the wound: none (povidone-iodine, antiseptic, spirit)");
                b.add(btn("Sew the wound" + wn, "your Medicine " + Math.round(me.skill("Medicine")) + " of " + Wounds.SEW_NEED + " (" + Try.odds(me.skill("Medicine"), Wounds.SEW_NEED) + "): a clean wound heals"
                        + " faster; a dirty one sewn shut at once gets worse", x -> {
                    String r = Feats.by(me, () -> Wounds.treat(t, wi, "sew", 0, me.skill("Medicine"), pl.rnd));
                    say(x, o.name() + ": " + r);
                    if (o.player() != x) o.tell(x.getName() + ": " + r, NamedTextColor.YELLOW);
                    on(x, whoOf(o.entity()));
                }));
            }
        }
        if (!t.dead && !Care.acts(t, careHere(p, t)).isEmpty())
            b.add(btn("Care (" + Care.acts(t, careHere(p, t)).size() + ")", "the cold and the heat, a frozen man, a broken leg, the rads, a habit, one who cannot swallow, ears and eyes (04e)",
                    x -> carePage(x, whoOf(o.entity()))));
        if (!t.dead && Poison.poisoned(t)) {
            for (String s : Poison.show(t).split("\n")) lines.add(line(s, NamedTextColor.DARK_GREEN));
            b.add(btn("Treat the poison", "keep the venom in the limb, take it out, help the body (04d)", x -> treatPoison(x, whoOf(o.entity()))));
        }
        // 04b §3c: the conditions with their own clocks
        String cond = Conditions.show(t);
        if (!t.dead && !cond.isEmpty()) lines.add(line("Condition: " + cond, NamedTextColor.RED));
        if (!t.dead && t.scabies)
            b.add(btn("Scabies: the ointment", "permethrin (pre-war) or sulphur ointment (made): the mites gone; treat everyone in contact at once",
                    x -> { String r = Conditions.ointment(t); say(x, o.name() + ": " + r); o.tell(r, NamedTextColor.YELLOW); on(x, whoOf(o.entity())); }));
        if (!t.dead && Works.gm(p))
            b.add(btn("GM: a disease", "infect " + o.name() + " with one (the incubation runs, the GM sees it), or vaccinate", x -> gmDisease(x, whoOf(o.entity()))));
        if (!t.dead && (t.bleeding > 0 || (t.hp < t.hpMax() && t.inSlot("treatment:dressing") == null)))
            b.add(btn(t.bleeding > 0 ? "First aid (stop the bleeding)" : "Dress the wounds", t.bleeding > 0 ? "the bleeding stops (Medicine)"
                    : "your Medicine of 20 (" + Try.odds(me.skill("Medicine"), 20) + "): his healing rate +1 for the next 24 hours", x -> {
                String r = firstAid(x, me, t, o.name() + "'s");
                say(x, r);
                o.tell(p.getName() + ": " + r, NamedTextColor.GREEN);
                on(x, whoOf(o.entity()));
            }));
        if (!t.dead && !t.inArrest())
            for (Map.Entry<String, Integer> e : Meds.injectors(p).entrySet()) {   // 04i §6a
                String in = e.getKey();
                if (!in.equals("Hypo") && t.hp >= t.hpMax() && t.bleeding <= 0) continue;
                b.add(btn(in + " (" + e.getValue() + ")", injectorText(in), x -> {
                    String r = inject(x, t, o.name(), in);
                    say(x, r);
                    o.tell(p.getName() + ": " + r, NamedTextColor.GREEN);
                    on(x, whoOf(o.entity()));
                }));
            }
        if (!t.dead && !t.inArrest() && Meds.count(p, "Trauma pack") > 0)
            b.add(btn("Trauma pack", "10 minutes, your Medicine " + Math.round(med) + " of 40 (" + Try.odds(med, 40) + (med < 40 ? "; failed, it is spent" : "") + "): every bleeding stopped, Blood +50 %, Pain −40", x -> {
                String r = trauma(x, me, t);
                say(x, r);
                o.tell(p.getName() + ": " + r, NamedTextColor.GREEN);
                on(x, whoOf(o.entity()));
            }));
        if (!t.dead && t.brokenLegs > t.splints.size() && Meds.count(p, "Splint") > 0)   // 0.108.0
            b.add(btn("Splint the broken leg", "your Medicine " + Math.round(med) + " of 20 (" + Try.odds(med, 20) + "): it knits in 6 weeks", x -> {
                String r = splintWith(x, me, t);
                say(x, r);
                o.tell(p.getName() + ": " + r, NamedTextColor.GREEN);
                on(x, whoOf(o.entity()));
            }));
        if (!t.dead && !t.inArrest() && Meds.count(p, "Atropine") > 0)
            b.add(btn("Atropine", "the pesticide antidote: Poison −30; your Medicine " + Math.round(med) + " of 50 (" + Try.odds(med, 50) + (med < 50 ? "; a fumble is an overdose" : "") + ")", x -> {
                String r = Feats.by(me, () -> Meds.atropine(me.skill("Medicine"), t, pl.rnd));
                if (!r.startsWith("!")) Meds.take(x, "Atropine", 1);
                say(x, r);
                o.tell(p.getName() + ": " + r, NamedTextColor.GREEN);
                on(x, whoOf(o.entity()));
            }));
        if (!t.dead && !t.inArrest())
            for (String mn : List.of("Blood bag", Meds.GOLD, "Blood Pack", "Antivenom", "Rehydration salts", "Home ORS", "Virex", "Antiretrovirals")) {   // 04i: given by the medic
                int n = Meds.count(p, mn);
                if (n <= 0) continue;
                b.add(btn("Give " + mn + " (" + n + ")", "a dose, on " + o.name(), x -> {
                    if (Meds.wrong(t, mn) != null) { say(x, "! " + o.name() + ": " + Meds.wrong(t, mn)); on(x, whoOf(o.entity())); return; }
                    if (Meds.take(x, mn, 1) < 1) return;
                    String r = Meds.useSelf(t, mn, pl.rnd);
                    say(x, o.name() + ": " + r);
                    o.tell(p.getName() + ": " + r, NamedTextColor.GREEN);
                    on(x, whoOf(o.entity()));
                }));
            }
        Bodies.on(p, o, b);   // TODO 51
        if (!t.dead && !t.inArrest() && t != me)
            b.add(btn("Give your blood", "fresh whole blood (04i §6c): your Blood −25 %, his +25 %; the groups must match (the GM's)", x -> {
                String r = Meds.transfuse(me, t), with = r.startsWith("!") ? null : Venereal.blood(me, t, pl.rnd);
                if (with != null) tellGm(p.getName() + "'s blood into " + o.name() + ": " + with);   // the 188th
                say(x, r);
                o.tell(p.getName() + ": " + r, NamedTextColor.GREEN);
                on(x, whoOf(o.entity()));
            }));
        if (!t.dead && t.breathingStage())
            b.add(btn("Breathe for him", "the breathing stage (an opioid and a second depressant): you keep his breath going until the drugs wear off "
                    + "(or give naloxone)", x -> {
                Poison.breathe(t, BREATH_HELP_HOURS);
                say(x, "you breathe for " + o.name() + ": his Oxygen holds while you stay with him");
                o.tell(p.getName() + " breathes for you", NamedTextColor.GREEN);
                on(x, whoOf(o.entity()));
            }));
        if (!t.dead && t.hp >= t.hpMax() && t.bleeding <= 0) cannot.add("First aid: " + o.name() + " is not hurt");
        if (!t.dead)
            for (String k : carry.keySet()) {
                if (!k.startsWith("chem:")) continue;
                Data.Chem ch = Data.CHEMS.get(k.substring(5));
                if (ch == null) continue;
                b.add(btn("Give " + ch.name(), chemText(ch), x -> {
                    if (!Items.take(x, k)) return;
                    String r = Part3.dose(t, new String[]{"dose", ch.name()}, pl.rnd);
                    say(x, o.name() + ": " + r);
                    o.tell(p.getName() + " gives you " + ch.name() + ": " + r, NamedTextColor.YELLOW);
                    on(x, whoOf(o.entity()));
                }));
            }
        if (!t.dead && !t.inArrest()) {
            for (String k : carry.keySet())
                if (k.startsWith("implant:")) {
                    String name = k.substring(8);
                    b.add(btn("Operate: " + name, "fit it into " + o.name() + " (your Medicine " + Math.round(med) + ")" + (o.npc() ? "" : "; he must agree"), x -> operate(x, whoOf(o.entity()), name)));
                }
            if (carry.keySet().stream().noneMatch(k -> k.startsWith("implant:"))) cannot.add("Operate: you carry no implant");
            for (String k : carry.keySet())   // 03e §4, 09e §6: a donor's organ from the field (Loot) as a T II graft
                if (k.startsWith("body:Donor ")) {
                    String what = k.substring("body:Donor ".length());
                    String organ = what.replaceAll("\\|.*", ""), donorBlood = what.contains("|") ? what.substring(what.indexOf('|') + 1) : "";
                    if (Character.graftOf(organ) == null) continue;
                    b.add(btn("Transplant: the donor " + organ + (donorBlood.isEmpty() ? "" : " (" + donorBlood + ")"),
                            "a T II graft into " + o.name() + " (your Medicine " + Math.round(med) + "); it keeps only its hours: the GM checks"
                                    + (o.npc() ? "" : "; he must agree"), x -> transplant(x, whoOf(o.entity()), k, organ, donorBlood)));
                }
            for (String gr : pl.base.graftsFor(o.name()))   // 23rd: a graft grown for him in an Infirmary IV
                b.add(btn("Graft: the grown " + gr, "his own cells: no rejection, no drugs (your Medicine " + Math.round(med) + ")"
                        + (o.npc() ? "" : "; he must agree"), x -> grownGraft(x, whoOf(o.entity()), gr)));
            for (String k : carry.keySet())
                if (k.startsWith("therapy:") || k.startsWith("geneset:")) {
                    String what = k.substring(k.indexOf(':') + 1);
                    b.add(btn("Gene therapy: " + what, "give it to " + o.name() + " (your Medicine " + Math.round(me.skill("Medicine")) + ", 03d §6)"
                            + (o.npc() ? "" : "; he must agree"), x -> therapyGive(x, whoOf(o.entity()), k)));
                }
        }
        for (Character.Effect e : t.implants())
            b.add(btn("Take out: " + e.name().replaceAll(" · Tier.*", ""), "costs it " + Math.round(Rules.salvageLoss(med)) + " % condition at your Medicine"
                    + (t.dead || o.npc() ? "" : "; he must agree"), x -> removeAsk(x, whoOf(o.entity()), e)));
        if (!t.dead && (!t.recipes().isEmpty() || extraction()))
            b.add(btn("Take a gene sample", sampleText(t), x -> {
                String r = sample(whoOf(o.entity()));
                say(x, r);
                o.tell(p.getName() + " took your gene sample: " + r, NamedTextColor.LIGHT_PURPLE);
                tellGm(p.getName() + " → " + o.name() + ": " + r);
                on(x, whoOf(o.entity()));
            }));
        boolean helpless = t.dead || t.inArrest() || t.unconscious();   // GMd-BODIES §8: only a strip search finds a pouch's items
        b.add(btn("Strip search", "what he hides on and in his body" + (helpless || o.npc() ? "" : "; he must agree"), x -> {
            Runnable go = () -> { String r = Evolution.stripSearch(x, t); say(x, r); o.tell(x.getName() + " strip-searched you: " + r, NamedTextColor.YELLOW); tellGm(r); };
            if (helpless || o.npc()) go.run(); else consent(o, x.getName() + " wants to strip-search you", "Everything you hide on your body.", go);
        }));
        b.add(btn("Their sheet", "sheets are open to all", x -> SheetView.open(x, t, SheetView.Page.OVERVIEW)));
        if (p.hasPermission("falloutak.gm")) b.add(btn("GM: " + o.name(), "the GM's tools on him", x -> gmOn(x, whoOf(o.entity()))));
        if (!cannot.isEmpty()) {
            lines.add(line("Not now:", NamedTextColor.DARK_GRAY));
            for (String s : cannot) lines.add(line(" " + s, NamedTextColor.DARK_GRAY));
        }
        menu(p, "Actions on " + o.name(), lines, b, Menus::actions);
    }

    static void revive(Player p, Who o, String eq) {
        if (o == null) return;
        Character me = pl.character(p), t = o.c();
        if (!t.inArrest()) { say(p, "! " + o.name() + " is not in clinical death"); return; }
        String block = t.arrestBlock();
        if (block != null) { say(p, "! the heart would stop again: " + block); return; }
        if (t.holds("revive")) { say(p, "! one try a game minute: the GM passes time (or a fight's rounds)"); return; }
        if (eq.equals("adrenaline") && !Items.take(p, "gear:Adrenaline")) return;
        t.hold("revive", 1.0 / 60);
        boolean none = !Meds.holds(p, t);   // TODO 16: golden blood
        String bag = none ? "" : Meds.spend(p, t);
        double ch = t.revivalChance(me.skill("Medicine"), Rules.EQUIPMENT.get(eq));
        boolean sure = Rules.sure(ch);   // TODO 36: a check, a roll below the need
        int d = sure ? 0 : 1 + pl.rnd.nextInt(100);
        String how = sure ? "sure (no roll)" : pct(ch) + ", rolled " + d;
        if (!sure && d > ch && Laurels.twice(t)) { d = 1 + pl.rnd.nextInt(100); how += ", again (Hopebringer) " + d; }
        if (!sure && d > ch && Feats.breaks(t)) { d = (int) Math.floor(ch); how += ", LUCKY BREAK"; }
        how += bag;
        if (none || (!sure && d > ch)) {
            String r = "Revival of " + o.name() + " (" + eq + "): " + how + ": " + (none ? "failed (golden blood: nobody can without an Rh-null blood bag)"
                    : t.reviveFailed(Rules.revivalFailure(1 + pl.rnd.nextInt(100), me.skill("Medicine"), ch))) + ".";
            say(p, "! " + r);
            o.tell(r, NamedTextColor.RED);
            tellGm(p.getName() + ": " + r);
            return;
        }
        double[] m = t.arrestMinutes();
        int price = t.tpl().atDeath().equals("torpor") ? 0 : Rules.brainPrice(m[0] + m[1] / 2, t.deathWindow());
        t.revived();
        if (price > 0) {
            int[] mods = new int[7];
            mods[Rules.I] = -price;
            t.add(new Character.Effect("Brain damage (clinical death)", "trait", "", true, mods, new LinkedHashMap<>(), 0, null, 100));
        }
        String r = "Revival of " + o.name() + " (" + eq + "): " + how + ": the heart beats again, HP " + t.hp
                + " (still dying: a doctor, or 8 hours of rest if nothing worsens)" + (price > 0 ? "; Intelligence −" + price : "") + ".";
        say(p, r);
        o.tell(r, NamedTextColor.GREEN);
        tellGm(p.getName() + ": " + r);
    }

    /** TODO 39: restarting the Artificial Heart an EMP stopped (Engineering, a critical action; one try a game minute). */
    static void restart(Player p, Who o) {
        if (o == null) return;
        Character me = pl.character(p), t = o.c();
        if (Emp.pumpOff(t) == null || !t.inArrest()) { say(p, "! " + o.name() + "'s heart is not stopped by an EMP"); return; }
        if (t.holds("revive")) { say(p, "! one try a game minute: the GM passes time (or a fight's rounds)"); return; }
        t.hold("revive", 1.0 / 60);
        String r = Emp.restart(t, me.skill("Engineering"), pl.rnd);
        say(p, o.name() + ": " + r);
        o.tell(r, r.startsWith("!") ? NamedTextColor.RED : NamedTextColor.GREEN);
        tellGm(p.getName() + ": " + r);
    }

    /**
     * First aid (no roll): it stops the bleeding; on a wound that no longer bleeds, a dressing (04c §4b, sutures: the healing rate +1)
     * at the medic's Medicine 20 [the 20 mine], below it a roll ({@link Try}): failed, the dressing is spoiled; a fumble, and it bleeds again.
     */
    static String firstAid(Character me, Character t, String whose) { return firstAid(null, me, t, whose); }

    /** The same by a player medic: the dressing takes one of his dressings (04i: the medicines used up); stopping the bleeding is free. */
    static String firstAid(Player medic, Character me, Character t, String whose) {
        if (t.bleeding > 0) { t.bleeding = 0; return "first aid: " + whose + " bleeding stops"; }
        String used = medic == null ? "a dressing" : Meds.dressing(medic);
        if (used == null) return "! a dressing needs hemostatic gauze, a bandage, wound powder or a rag dressing";
        Try.Roll roll = Try.at(me, me.skill("Medicine"), 20);
        if (!roll.ok()) {
            if (roll.fumble()) t.bleeding = roll.harm(1);
            return "! " + whose + " dressing (" + used.toLowerCase(java.util.Locale.ROOT) + ") does not hold and is spoiled" + roll.text("Medicine") + (roll.fumble() ? ": the wound bleeds again" : "");
        }
        t.add(new Character.Effect("Wounds dressed", "treatment", "treatment:dressing", false, new int[7],
                new LinkedHashMap<>(Map.of("healing_rate", Laurels.helped(t, me))), 24, null, 100));
        return whose + " wounds dressed (" + used.toLowerCase(java.util.Locale.ROOT) + "): the healing rate +" + Math.round(Laurels.helped(t, me)) + " for the next 24 hours (healing comes with 8 hours of rest)";
    }

    static String stimpak(Player user, Character t, String who) { return inject(user, t, who, "Stimpak"); }

    /** A medic stays with a man in the breathing stage this long (the opioids' hours) [mine]. */
    static final double BREATH_HELP_HOURS = 6;

    /** An injector from the user's pack on {@code t} (04i §6a). */
    static String inject(Player user, Character t, String who, String name) {
        if (t.dead || t.inArrest()) return "! " + who + ": " + (t.dead ? "dead" : "clinical death: revive first");
        Character by = pl.character(user);
        if (t == by && t.has("Mysophobic")) return Meds.inject(t, name, pl.rnd, by);
        if (!Meds.takeInjector(user, name)) return "! no " + name;
        return who + ": " + Meds.inject(t, name, pl.rnd, by);
    }

    /** A Splint from the user's pack on {@code t}'s broken leg, by the medic {@code me}'s Medicine; kept if it cannot. */
    static String splintWith(Player user, Character me, Character t) {
        if (Meds.count(user, "Splint") < 1) return "! no Splint";
        String r = Feats.by(me, () -> Meds.splint(me.skill("Medicine"), t, pl.rnd));
        if (!r.startsWith("!")) Meds.take(user, "Splint", 1);
        return r;
    }

    /** The Trauma pack from the user's pack, by the medic {@code me}'s Medicine; spent if his try fails. */
    static String trauma(Player user, Character me, Character t) {
        if (Meds.count(user, "Trauma pack") < 1) return "! no Trauma pack";
        String r = Feats.by(me, () -> Meds.traumaPack(me.skill("Medicine"), t, pl.rnd));
        if (!r.startsWith("!")) Meds.take(user, "Trauma pack", 1);
        return r;
    }

    static String injectorText(String name) {
        return switch (name) {
            case "Stimpak" -> "every bleeding stopped, +10 to +20 HP, the healing rate +1 for 3 days (04i §6a)";
            case "Super Stimpak" -> "bleeding stopped, Blood +25 %, +25 HP and 25 HELD for an hour, the healing rate +2; a heart check";
            default -> "a dying man stands up: +40 HP HELD for an hour, bleeding stopped, Pain −50; then he is where he was";
        };
    }

    /** Asks the patient (an NPC agrees by itself: the GM plays it and is told). */
    static void consent(Who o, String title, String text, Runnable yes) {
        if (o.npc()) { yes.run(); return; }
        ask(o.player(), title, text, List.of(), form("Agree", "go ahead", (v, y) -> yes.run()), z -> say(z, "You refuse."));
    }

    static void operate(Player p, Who o, String implant) {
        if (o == null) return;
        Data.Implant im = Data.IMPLANTS.get(Harvest.nameOf(implant));
        if (im == null) return;
        int tier = Harvest.tierOf(implant);
        Map<String, Integer> carry = Items.carried(p);
        List<String> sup = new ArrayList<>(List.of("none"));
        for (String s : Items.SUPPLIES) if (carry.containsKey("supplies:" + s)) sup.add(s);
        Character me = pl.character(p);
        Consumer<Player> back = x -> on(x, whoOf(o.entity()));
        pick(p, "Operate: the room", "Be honest: the GM sees it.", new ArrayList<>(Rules.ROOMS.keySet()), r -> r, r -> "× " + Rules.ROOMS.get(r),
                (x, room) -> pick(x, "Operate: the supplies", "Used up by the operation.", sup, s -> s, s -> "× " + (s.equals("none") ? 0.3 : Rules.SUPPLIES.get(s)),
                        (y, s) -> {
                            if (im.skillChoice() == 0) { operateConfirm(y, o, implant, im, tier, me, room, s, null); return; }
                            List<String> sk = new ArrayList<>();
                            for (Rules.Skill k : Rules.SKILLS) sk.add(k.name());
                            pick(y, "Operate: the chip's skill", "The memory chip's skill.", sk, k -> k, k -> "now " + Math.round(o.c().skill(k)) + " %",
                                    (z, k) -> operateConfirm(z, o, implant, im, tier, me, room, s, k), back);
                        }, back), back);
    }

    /** A disease's actions (04c §7): pick one; antibiotics take a carried Medicine III or IV and the family the medic picks. */
    /** Marek 11-24: eat a portion or drink a litre of what he carries; each item shows its harm (04 §3.9, 04b §5). */
    static void eat(Player p, Character c, boolean water) {
        List<String> ids = new ArrayList<>();
        Map<String, Integer> carry = Items.carried(p);
        for (String id : carry.keySet()) {
            String[] th = Items.thing(id);
            if (th != null && th[0].equals(water ? "Water" : "Food")) ids.add(id);
        }
        ids.sort(java.util.Comparator.comparingInt((String id) -> -Integer.parseInt(Items.thing(id)[1])));
        pick(p, water ? "Drink a litre" : "Eat a portion", water ? "Tier I: rads and the germs; II: one of them; III clean."
                        : "Tier I: rads and a roll; II: one harm (rads, or a stale portion's roll); III clean.", ids,
                id -> { String[] th = Items.thing(id); return (th[3].isEmpty() ? th[0] : th[3]) + " (" + Rules.roman(Integer.parseInt(th[1]))
                        + (th[2].equals("1") ? "" : " R" + th[2]) + ", " + carry.get(id) + ")"; },
                id -> { String[] th = Items.thing(id); return Meals.harmText(th[0], Integer.parseInt(th[1]), Integer.parseInt(th[2]), th[3]) + (water ? "" : Flesh.text(th[3])); },
                (x, id) -> {
                    if (!Items.take(x, id)) { say(x, "! it is gone"); actions(x); return; }
                    String[] th = Items.thing(id);
                    int tier = Integer.parseInt(th[1]), rarity = Integer.parseInt(th[2]);
                    String r = water ? Meals.drink(c, tier, th[3], pl.rnd) : Meals.eat(c, tier, rarity, th[3], pl.rnd);
                    say(x, r);
                    if (!water && Flesh.OF_MEN.contains(th[3]) && !r.startsWith("!")) { String w = Flesh.seen(x, c); if (!w.isEmpty()) say(x, w.trim()); }   // the 212th
                    if (r.contains("CAUGHT")) tellGm(c.name + ": " + r);
                    actions(x);
                }, Menus::actions);
    }

    /** What a poison act takes from the medic's pack (04d §1): "" nothing; "a|b" either; "a+b" both. */
    static String poisonNeeds(String act) {
        return switch (act) {
            case "bandage" -> "Bandage|Rag dressing";
            case "tq" -> "Tourniquet";
            case "fluids" -> "Saline";
            case "oxygen" -> "Oxygen cylinder";
            case "antivenom-im" -> "Antivenom";
            case "antivenom-iv" -> "Antivenom+Saline";
            case "varespladib" -> "Varespladib";
            default -> "";
        };
    }

    static boolean hasFor(Player p, String need) {
        if (need.isEmpty()) return true;
        if (need.contains("+")) { for (String n : need.split("\\+")) if (Meds.count(p, n) < 1) return false; return true; }
        for (String n : need.split("\\|")) if (Meds.count(p, n) > 0) return true;
        return false;
    }

    static String takeFor(Player p, String need) {
        if (need.isEmpty()) return "";
        if (need.contains("+")) { for (String n : need.split("\\+")) Meds.take(p, n, 1); return need.replace("+", ", "); }
        for (String n : need.split("\\|")) if (Meds.take(p, n, 1) == 1) return n;
        return "";
    }

    /** The poison's acts on {@code o} by the player (04d §1, 0.117.0): his Survival and Medicine, the items each takes; plasma exchange
     *  is the GM's (a pre-war hospital's machine: nothing in the plugin marks one). */
    static void treatPoison(Player p, Who o) {
        if (o == null) return;
        Character me = pl.character(p), t = o.c();
        List<String> acts = new ArrayList<>(Poison.acts(t));
        if (!Works.gm(p)) acts.remove("plasma");
        acts.removeIf(a -> !hasFor(p, poisonNeeds(a.split(" ")[0])));
        if (acts.isEmpty()) { say(p, "! nothing you can do for the poison with what you carry"); on(p, o); return; }
        pick(p, "The poison: " + o.name(), Poison.show(t), acts, a -> a.replace('_', ' '), a -> Poison.actText(a.split(" ")[0])
                + (poisonNeeds(a.split(" ")[0]).isEmpty() ? "" : "; takes " + poisonNeeds(a.split(" ")[0]).replace("|", " or ").replace("+", " and ")), (x, a) -> {
            String[] w = a.split(" ");
            String act = w[0], limb = w.length > 1 ? w[1] : null;
            String anaesthesia = null;
            boolean an = false;
            if (act.equals("amputate")) {
                if (Meds.take(x, "Ether", 1) == 1) { an = true; anaesthesia = "ether"; }
                else if (Meds.take(x, "Chloroform", 1) == 1) { an = true; anaesthesia = "chloroform"; }
                else if (Meds.takeChem(x, "Ketamine")) { an = true; anaesthesia = "ketamine"; }
            }
            boolean asleep = an;
            String r = Feats.by(me, () -> Poison.treat(t, act, limb, me.skill("Survival"), me.skill("Medicine"), asleep, pl.rnd));
            if (!r.startsWith("!")) {
                String used = takeFor(x, poisonNeeds(act));
                if (act.equals("breathing") && Meds.take(x, "Oxygen cylinder", 1) == 1) {
                    Poison.breathe(t, Meds.OXYGEN_HOURS);
                    Poison.oxygen(t);
                    used = "an oxygen cylinder (" + Math.round(Meds.OXYGEN_HOURS) + " hours)";
                }
                if (anaesthesia != null) used = (used.isEmpty() ? "" : used + ", ") + "anaesthesia (" + anaesthesia + ")";
                if ("chloroform".equals(anaesthesia) && me.skill("Medicine") < Meds.CHLOROFORM_NEED) {
                    t.arrestAt = t.now();
                    t.arrestCause = "chloroform";
                    r += "; THE CHLOROFORM STOPS THE HEART (Medicine " + Math.round(me.skill("Medicine")) + " of " + Math.round(Meds.CHLOROFORM_NEED) + ")";
                }
                if (!used.isEmpty()) r += " (used: " + used + ")";
            }
            say(x, o.name() + ": " + r);
            if (o.player() != x) o.tell(x.getName() + ": " + r, NamedTextColor.YELLOW);
            on(x, whoOf(o.entity()));
        }, x -> on(x, whoOf(o.entity())));
    }

    /** 04e (the 274th): what the place gives the carer here — a fire or a furnace and water within reach, something to wrap him in, sticks, the sun on him. */
    static Care.Place careHere(Player p, Character t) {
        Location l = p.getLocation();
        boolean heat = Travel.fire, water = false, sticks = false;
        Map<String, Integer> carry = Items.carried(p);
        for (String id : carry.keySet()) {
            String[] th = Items.thing(id);
            if (th == null) continue;
            if (th[0].equals("Water")) water = true;
            if (th[0].equals("Wood")) sticks = true;
        }
        boolean wrap = false;
        for (String id : carry.keySet()) {
            String[] th = Items.thing(id);
            if (th != null && th[0].equals("Textile")) wrap = true;
            if (id.startsWith("made:") || id.startsWith("gear:")) { Production.Design d = Items.made(id); if (d != null && d.armour()) wrap = true; }
        }
        for (int x = -4; x <= 4 && !(heat && water); x++)
            for (int y = -2; y <= 2 && !(heat && water); y++)
                for (int z = -4; z <= 4 && !(heat && water); z++) {
                    Material m = l.clone().add(x, y, z).getBlock().getType();
                    String n = m.name();
                    if (n.contains("CAMPFIRE") || n.contains("FURNACE") || n.equals("FIRE") || n.contains("LAVA") || n.contains("MAGMA") || n.contains("SMOKER")) heat = true;
                    if (n.contains("WATER") || n.contains("CAULDRON")) water = true;
                    if (n.contains("LOG") || n.contains("LEAVES") || n.contains("PLANKS")) sticks = true;
                }
        return new Care.Place(heat, water, wrap, sticks || t.outside, t.inSun);
    }

    /** 04e: the ways to help this body here (the acts that make sense; what each takes comes off the carer's pack). */
    static void carePage(Player p, Who o) {
        if (o == null) return;
        Character me = pl.character(p), t = o.c();
        Care.Place at = careHere(p, t);
        List<String> acts = Care.acts(t, at);
        if (acts.isEmpty()) { say(p, "! nothing of that kind to do for him here"); on(p, o); return; }
        pick(p, "Care: " + o.name(), Care.show(t), acts, a -> a, Care::actText, (x, a) -> {
            String need = careNeeds(a, at);
            if (!need.isEmpty() && !hasFor(x, need)) { say(x, "! that takes " + need.replace("|", " or ")); on(x, whoOf(o.entity())); return; }
            String r = Feats.by(me, () -> Care.treat(t, a, me.skill("Survival"), me.skill("Medicine"), me, at, pl.rnd));
            if (!r.startsWith("!")) {
                String used = takeFor(x, need);
                if (!used.isEmpty()) r += " (used: " + used + ")";
            }
            say(x, o.name() + ": " + r);
            if (o.player() != x) o.tell(x.getName() + ": " + r, NamedTextColor.YELLOW);
            on(x, whoOf(o.entity()));
        }, x -> on(x, whoOf(o.entity())));
    }

    /** What an act takes from the carer's pack ("" = nothing; the place gives the rest for free, the 274th). */
    static String careNeeds(String act, Care.Place at) {
        return switch (act) {
            case "warm drip" -> at.heat() ? "" : "Saline";
            case "cool drip" -> at.water() ? "" : "Saline";
            case "a drip" -> at.water() ? "" : "Saline";
            case "a cast" -> "Bandage|Rag dressing";
            case "hold him up" -> "Blood bag";
            case "bind the tremor" -> "Antidote|Antitoxin";
            default -> "";
        };
    }

    static void treatDisease(Player p, Who o, String name) {
        if (o == null) return;
        Diseases.Disease d = Diseases.ALL.get(name);
        Diseases.Case k = d == null ? null : Diseases.active(o.c(), name);
        if (k == null) { on(p, o); return; }
        Consumer<Player> back = x -> on(x, whoOf(o.entity()));
        pick(p, "Treat " + o.name() + ": " + d.name(), d.caught(), Diseases.actions(d, k), a -> a, a -> Diseases.actText(d, a), (x, act) -> {
            if (!act.equals("antibiotics")) {
                String used = Meds.forAct(x, d, k, act, o.c());   // 04i: the doses the action takes
                if (used != null && used.startsWith("!")) { say(x, used); on(x, whoOf(o.entity())); return; }
                double pain0 = o.c().survival.getOrDefault(Rules.Stat.PAIN, 0.0);
                String r = Diseases.treat(o.c(), name, act, "", 1, pl.character(x));
                if (used != null && used.startsWith("anaesthesia")) {
                    o.c().survival.put(Rules.Stat.PAIN, pain0 + Genes.anaesthetic(o.c()) * Math.max(0, o.c().survival.getOrDefault(Rules.Stat.PAIN, 0.0) - pain0));
                    if (used.contains("chloroform") && pl.character(x).skill("Medicine") < Meds.CHLOROFORM_NEED) {
                        o.c().arrestAt = o.c().now();
                        o.c().arrestCause = "chloroform";
                        r += "; THE CHLOROFORM STOPS THE HEART (Medicine " + Math.round(pl.character(x).skill("Medicine")) + " of " + Math.round(Meds.CHLOROFORM_NEED) + ")";
                    }
                }
                if (used != null && used.startsWith("an oxygen cylinder")) {
                    Diseases.Case kk = Diseases.active(o.c(), name);
                    if (kk != null && kk.acts.containsKey("support")) kk.acts.put("support", o.c().now() + Meds.OXYGEN_HOURS);
                }
                if (used != null) r += " (used: " + used + ")";
                say(x, o.name() + ": " + r);
                o.tell(x.getName() + ": " + r, NamedTextColor.YELLOW);
                on(x, whoOf(o.entity()));
                return;
            }
            Map<String, Integer> abx = Meds.antibiotics(x);   // 04i: a course = one antibiotic, a dose a day
            if (abx.isEmpty()) { say(x, "! you carry no antibiotics (a course: " + Meds.courseDoses(d) + " doses of one)"); on(x, whoOf(o.entity())); return; }
            int need = Meds.courseDoses(d);
            pick(x, "Which antibiotic", "Your Medicine (a check) or your own knowledge picks it (04c §4c): the wrong one does nothing. The course takes "
                    + need + " doses; fewer = a short course.", new ArrayList<>(abx.keySet()), n -> n + " (" + abx.get(n) + ")",
                    n -> Meds.ABX.get(n).family().replace("any", "phages: matched to the germ") + ", " + Math.round(100 * Meds.strength(n, Travel.years())) + " % now",
                    (y, n) -> {
                        String fam = Meds.family(n, d);
                        double str = Meds.strength(n, Travel.years());
                        if (!d.families().contains(fam)) { say(y, "! " + n + " does nothing for " + d.name() + " (it takes " + String.join(", ", d.families()) + ")"); return; }
                        if (str <= 0) { say(y, "! these " + n + " no longer work (over 10 years past day D)"); return; }
                        int took = Meds.take(y, n, need);
                        String r = Diseases.treat(o.c(), name, "antibiotics", fam, str);
                        double cost = Genes.bloodCost(o.c(), n);   // TODO 269: a blood gene that cannot bear this drug
                        if (cost > 0 && took > 0) {
                            o.c().survival.put(Rules.Stat.BLOOD, Math.max(0, o.c().survival.getOrDefault(Rules.Stat.BLOOD, 0.0) - cost));
                            r += "; his blood cannot bear " + n + ": Blood -" + Math.round(cost);
                        }
                        Diseases.Case kc = Diseases.active(o.c(), name);
                        if (kc != null && took < need) kc.abxDays = took;
                        r += " (" + took + " of the " + need + " doses" + (took < need ? ": a short course" : "") + ")";
                        say(y, o.name() + ": " + r);
                        o.tell(y.getName() + ": " + r, NamedTextColor.YELLOW);
                        on(y, whoOf(o.entity()));
                    }, back);
        }, back);
    }

    /** The GM gives a disease or a vaccine (04b §2b). */
    static void gmDisease(Player p, Who o) {
        if (o == null) return;
        Consumer<Player> back = x -> on(x, whoOf(o.entity()));
        pick(p, "GM: a disease for " + o.name(), Diseases.show(o.c()), List.of("infect", "vaccinate", "cure"), a -> a, a -> "", (x, what) ->
                pick(x, "GM: " + what, "", new ArrayList<>(Diseases.ALL.keySet()), n -> n, n -> Diseases.ALL.get(n).caught(), (y, n) -> {
                    String r = Diseases.command(o.c(), new String[]{"disease", what.equals("infect") ? "catch" : what.equals("vaccinate") ? "vaccine" : "cure",
                            n.replace(' ', '_')}, pl.rnd);
                    say(y, o.name() + ": " + r);
                    if (!what.equals("infect")) o.tell(r, NamedTextColor.YELLOW);
                    on(y, whoOf(o.entity()));
                }, back), back);
    }

    /** A donor's organ into a patient (03e §4, 09e §6): the room, the supplies, an arm's side, then his consent. */
    static void transplant(Player p, Who o, String item, String organ, String donorBlood) {
        if (o == null) return;
        Character.Graft g = Character.graftOf(organ);
        if (g == null) return;
        Map<String, Integer> carry = Items.carried(p);
        List<String> sup = new ArrayList<>(List.of("none"));
        for (String s : Items.SUPPLIES) if (carry.containsKey("supplies:" + s)) sup.add(s);
        Character me = pl.character(p);
        Consumer<Player> back = x -> on(x, whoOf(o.entity()));
        pick(p, "Transplant: the room", "Be honest: the GM sees it.", new ArrayList<>(Rules.ROOMS.keySet()), r -> r, r -> "× " + Rules.ROOMS.get(r),
                (x, room) -> pick(x, "Transplant: the supplies", "Used up by the operation.", sup, s -> s, s -> "× " + (s.equals("none") ? 0.3 : Rules.SUPPLIES.get(s)),
                        (y, s) -> {
                            if (!g.place().equals("limb")) { transplantConfirm(y, o, item, g, donorBlood, me, room, s, null); return; }
                            pick(y, "Transplant: which arm", "The missing arm it replaces.", List.of("left_arm", "right_arm"), k -> k.replace('_', ' '), k -> "",
                                    (z, k) -> transplantConfirm(z, o, item, g, donorBlood, me, room, s, k), back);
                        }, back), back);
    }

    /** 23rd (*"Grown grafts - agreed."*): a grown graft into its patient: the room, the supplies, his consent; the organ gene for good. */
    static void grownGraft(Player p, Who o, String gene) {
        if (o == null) return;
        Map<String, Integer> carry = Items.carried(p);
        List<String> sup = new ArrayList<>(List.of("none"));
        for (String s : Items.SUPPLIES) if (carry.containsKey("supplies:" + s)) sup.add(s);
        Character me = pl.character(p);
        Consumer<Player> back = x -> on(x, whoOf(o.entity()));
        pick(p, "Graft: the room", "Be honest: the GM sees it.", new ArrayList<>(Rules.ROOMS.keySet()), r -> r, r -> "× " + Rules.ROOMS.get(r),
                (x, room) -> pick(x, "Graft: the supplies", "Used up by the operation.", sup, s -> s, s -> "× " + Rules.SUPPLIES.get(s),
                        (y, s) -> {
                            double chance = Rules.surgeryChance(me.skill("Medicine"), Rules.ROOMS.get(room), Rules.SUPPLIES.get(s), Part3.GROWN_OP);
                            consent(o, y.getName() + " wants to graft", "The " + gene + " grown for you: " + pct(chance) + " (" + room + ", " + s
                                    + "); your own cells, no rejection.", () -> {
                                String key = o.name() + "|" + gene;
                                if (!pl.base.grafts.contains(key)) { say(y, "! the graft is gone"); return; }
                                if (!s.equals("none") && !Items.take(y, "supplies:" + s)) { say(y, "! the supplies are gone"); return; }
                                String r = Part3.grownGraft(o.c(), gene, me.skill("Medicine"), room, s, pl.rnd);
                                if (r.contains("SUCCESS") || r.contains("CATASTROPHIC")) pl.base.grafts.remove(key);
                                pl.base.save();
                                say(y, o.name() + ": " + r);
                                o.tell(r, NamedTextColor.YELLOW);
                                tellGm(y.getName() + " grafted into " + o.name() + ": " + r.split("\n")[0]);
                            });
                        }, back), back);
    }

    static void transplantConfirm(Player p, Who o, String item, Character.Graft g, String donorBlood, Character me, String room, String s, String limb) {
        double chance = Rules.surgeryChance(me.skill("Medicine"), Rules.ROOMS.get(room), s.equals("none") ? 0.3 : Rules.SUPPLIES.get(s), g.op());
        ask(p, "Transplant into " + o.name(), "The donor " + g.organ() + (donorBlood.isEmpty() ? "" : ", blood group " + donorBlood) + (limb == null ? "" : ", the " + limb.replace('_', ' '))
                        + ", in a " + room + " room with " + s + " supplies: " + (Rules.sure(chance) ? "sure, no roll" : pct(chance) + ", a roll") + " (your Medicine "
                        + Math.round(me.skill("Medicine")) + " × room × supplies × " + g.op() + " against 100). " + (g.drugs() ? "Then a month's anti-rejection course at a time." : "The corneas need no drugs."),
                List.of(),
                form(o.npc() ? "Operate" : "Ask him", "the transplant", (v, x) -> consent(o, x.getName() + " wants to transplant", "The donor's " + g.organ() + " into you: "
                        + pct(chance) + " (" + room + ", " + s + "). " + (g.drugs() ? "Then the anti-rejection drugs a month at a time, Immunity −30 %." : ""), () -> {
                    if (!Items.has(x, item)) { say(x, "! you no longer have it"); return; }
                    if (!s.equals("none") && !Items.take(x, "supplies:" + s)) { say(x, "! the supplies are gone"); return; }
                    List<String> args = new ArrayList<>(List.of("transplant", g.organ(), donorBlood, String.valueOf(me.skill("Medicine")), room, s));
                    if (limb != null) args.add(limb);
                    String r = Part3.transplant(o.c(), args.toArray(new String[0]), pl.rnd);
                    if (r.contains("SUCCESS") || r.contains("CATASTROPHIC")) Items.take(x, item);
                    say(x, o.name() + ": " + r);
                    o.tell(r, NamedTextColor.YELLOW);
                    tellGm(x.getName() + " transplanted into " + o.name() + ": " + r.split("\n")[0]);
                })), x -> on(x, whoOf(o.entity())));
    }

    static void operateConfirm(Player p, Who o, String implant, Data.Implant im, int tier, Character me, String room, String s, String skill) {
        ask(p, "Operate on " + o.name(), im.name() + " (" + Part3.numbers(im) + ") in a " + room + " room with " + s + " supplies" + (skill == null ? "" : ", the chip's skill " + skill)
                        + ". Sure at your Medicine " + Math.round(me.skill("Medicine")) + " × room × supplies × " + Rules.operationFactor(im.slot()) + " for the " + im.slot()
                        + " ≥ 100; below it a roll at that %, a failure may fumble.",
                List.of(),
                form(o.npc() ? "Operate" : "Ask him", "the operation", (v, x) -> {
                    double chance = Rules.surgeryChance(me.skill("Medicine"), Rules.ROOMS.get(room), s.equals("none") ? 0.3 : Rules.SUPPLIES.get(s), Rules.operationFactor(im.slot()));
                    consent(o, x.getName() + " wants to operate", "To fit " + im.name() + " into your " + im.slot() + ": " + pct(chance) + " (" + room + ", " + s
                            + ")" + (Rules.sure(chance) ? ", sure" : ". A failure: minor 70 %, catastrophic 25 %, ridiculous 5 %") + ".", () -> {
                        if (!Items.has(x, "implant:" + implant)) { say(x, "! you no longer have it"); return; }
                        if (!s.equals("none") && !Items.take(x, "supplies:" + s)) { say(x, "! the supplies are gone"); return; }
                        String[] args = {"surgery", im.name(), String.valueOf(me.skill("Medicine")), room, s,
                                tier == 4 ? "IV" : tier == 3 ? "III" : "II", skill == null ? "" : skill};
                        String r = Part3.surgery(o.c(), skill == null ? Arrays.copyOf(args, 6) : args, pl.rnd);
                        if (r.contains("SUCCESS") || r.contains("CATASTROPHIC")) Items.take(x, "implant:" + implant);
                        if (r.contains("SUCCESS, fitted")) {
                            Harvest.worn(o.c(), im.name(), Harvest.conditionOf(implant));   // the 214th: as worn as it came
                            salvageSeen(o.c());
                        }
                        say(x, o.name() + ": " + r);
                        o.tell(r, NamedTextColor.YELLOW);
                        tellGm(x.getName() + " operated on " + o.name() + ": " + r.split("\n")[0]);
                    });
                    if (!o.npc()) say(x, "Asked " + o.name() + ".");
                }), x -> on(x, whoOf(o.entity())));
    }

    /** TODO 21: an implant went into or came out of somebody in the base that has an infirmary. */
    private static void salvageSeen(Character c) {
        if (!c.outside && pl.production.buildings.stream().anyMatch(b -> "Infirmary".equals(b.kind) && b.condition > 0)) Research.deed("implant-salvage", 1);
    }

    static void removeAsk(Player p, Who o, Character.Effect e) {
        if (o == null) return;
        Character t = o.c();
        Runnable take = () -> {
            double med = pl.character(p).skill("Medicine");
            Character.Effect gone = t.removeImplant(e.slot().substring("implant:".length()));
            if (gone == null) return;
            salvageSeen(t);
            String base = gone.name().replaceAll(" \\(.*", "").replaceAll(" · Tier.*", "");
            int tier = Rules.tierOf(gone.name());
            int left = (int) Math.round(Math.max(0, gone.condition() - Rules.salvageLoss(med)));
            if (left > 0) Items.give(p, "implant:" + base + (left >= 100 ? tier == 4 ? "" : "|" + tier : "|" + tier + "|" + left), 1);
            String r = gone.name() + " taken out of " + o.name() + ": −" + Math.round(Rules.salvageLoss(med)) + " % condition, "
                    + Math.round(Math.max(0, gone.condition() - Rules.salvageLoss(med))) + " % left" + (t.dead ? "" : "; an operation: the GM may ask for the surgery's roll");
            say(p, r);
            o.tell(r, NamedTextColor.YELLOW);
            tellGm(p.getName() + ": " + r);
        };
        if (t.dead) { take.run(); return; }
        consent(o, p.getName() + " wants an implant", "To take out your " + e.name() + ".", take);
        if (!o.npc()) say(p, "Asked " + o.name() + ".");
    }

    // ------------------------------------------------------------------ the base's store (05c §7): its chests, set by the GM
    /**
     * The GM sets the store's chests (Marek 11-19: *"one chest per type, rows by tiers and rarities. And physical Mess Chest that players
     * can return items into."*), sees what the store holds, and unlocks items beyond the start's (Tier I-II at rarity 1).
     */
    static void gmBase(Player g) {
        Base base = pl.base;
        List<Ui.Btn> b = new ArrayList<>();
        List<Component> lines = new ArrayList<>();
        lines.add(line("The store's chests (look at a chest, then click what it becomes):", NamedTextColor.WHITE));
        int none = 0;
        for (String type : Base.types()) {
            List<Base.Spot> s = base.chests.get(type);
            if (s == null) { none++; continue; }
            lines.add(line(" " + type + ": " + s.get(0).text(), NamedTextColor.GRAY));
        }
        if (none > 0) lines.add(line(" " + none + " of the " + Base.types().size() + " types have no chest yet (part 7's catalogue).", NamedTextColor.DARK_GRAY));
        int cats = 0;
        for (String c : Base.categories()) {
            List<Base.Spot> s = base.chests.get(c);
            if (s == null) continue;
            cats++;
            lines.add(line(" " + c + " (assembled): " + s.get(0).text(), NamedTextColor.GRAY));
        }
        if (cats == 0) lines.add(line(" No item category has a chest yet: its items assemble from the parts on a click (round 5).", NamedTextColor.DARK_GRAY));
        List<Base.Spot> mess = base.chests.getOrDefault(Base.MESS, List.of());
        lines.add(line(" " + Base.MESS + ": " + (mess.isEmpty() ? "none yet" : String.join(", ", mess.stream().map(Base.Spot::text).toList())),
                mess.isEmpty() ? NamedTextColor.DARK_GRAY : NamedTextColor.GRAY));
        int n = 0, fresh = 0;
        for (Base.Pool q : base.pools.values()) { n += q.count; fresh += q.fresh; }
        lines.add(line("In the store: " + n + (n == 1 ? " item" : " items") + (n > 0 ? " (" + fresh + " undamaged)" : "")
                + "; unlocked beyond the start: " + base.unlocked.size() + ".", NamedTextColor.GRAY));
        b.add(btn("Mess Chest: the chest you look at", "players put items in; on closing, the store's items go to their rows (and are unlocked)",
                x -> say(x, setChest(x.getTargetBlockExact(6), Base.MESS))));
        b.add(btn("A type's chest: the chest you look at", "pick the type (" + Base.types().size() + "): it opens as that type's store, a row for each tier and rarity",
                x -> pick(x, "Which type's chest?", "Look at the chest while you pick.", Base.types(), t -> t,
                        t -> "opens as the store's " + t.toLowerCase(Locale.ROOT) + ": a row for each tier and rarity",
                        (y, t) -> { say(y, setChest(y.getTargetBlockExact(6), t)); gmBase(y); }, Menus::gmBase)));
        b.add(btn("An item category's chest: the chest you look at", "pick the category (" + Base.categories().size()
                        + "): its unlocked items assemble from the store's parts on a click (left: the worn parts first, right: the undamaged)",
                x -> pick(x, "Which category's chest?", "Look at the chest while you pick. Its items are assembled from the parts (round 5).", Base.categories(), t -> t,
                        t -> "opens as the " + t.toLowerCase(Locale.ROOT) + ": the unlocked items by tier and rarity, a click assembles one",
                        (y, t) -> { say(y, setChest(y.getTargetBlockExact(6), t)); gmBase(y); }, Menus::gmBase)));
        b.add(btn("A lock on the chest you look at", "picked by Sneak, forced or cut by Crafting, or its key found (09e §2)",
                x -> pick(x, "Which lock?", "Look at the chest while you pick.", List.of("wafer", "cylinder", "double-bit", "dial", "electronic", "off"), t -> t,
                        t -> t.equals("off") ? "open again" : Locks.Lock.of(t).text + (Locks.Lock.of(t).need > 0 ? ": Sneak " + Locks.Lock.of(t).need : ": it cannot be picked"),
                        (y, t) -> { say(y, pl.chests.lock(y.getTargetBlockExact(6), t)); gmBase(y); }, Menus::gmBase)));
        b.add(btn("No store chest: the chest you look at", "a plain chest again (what the store holds stays)", x -> say(x, setChest(x.getTargetBlockExact(6), null))));
        b.add(btn("Open and locked: assembled items", "every set and design: open (the start, research, brought in, the GM) or locked again", Menus::unlockMenu));
        b.add(btn("Open and locked: named items", "every named item and row: lock it again (an event, a quest) or open it (12-07 (3))", x -> lockTypes(x)));
        menu(g, "Base", lines, b, Menus::gm);
    }

    /** A chest block becomes a store chest (a type, the Mess Chest) or, with null, a plain chest again. Returns what happened. */
    static String setChest(org.bukkit.block.Block block, String what) {
        List<Base.Spot> s = Storage.spots(block);
        if (s.isEmpty()) return "! look at a chest first (within 6 blocks)";
        if (what == null) { pl.base.forget(s); return "That chest is a plain chest again."; }
        pl.base.setChest(what, s);
        return "That chest is now the " + (what.equals(Base.MESS) ? Base.MESS : what.toLowerCase(Locale.ROOT) + " chest") + " (" + s.get(0).text() + ").";
    }

    /** The GM opens a set or an item for the base, or locks it again (RULED 12-07 (3): a lock closes it whatever opened it). */
    static void unlockMenu(Player g) {
        List<String> l = new ArrayList<>();
        for (Data.Armour a : Data.ARMOUR.values()) l.add(a.name());
        for (Production.Design d : Production.DESIGNS.values()) if (!d.armour()) l.add(d.key());   // round 4
        pick(g, "Open and locked: assembled items", "Open from the start: every item of Tier I-II at rarity 1 (the base can make it); by "
                        + "research: what a design card done opens (OPEN 78); an item brought in through the Mess Chest opens itself. A click takes "
                        + "back your own opening; one open otherwise is LOCKED again (an event, a quest: only a find or the GM opens it); a "
                        + "closed or locked one opens.", l,
                n -> n.contains("|") ? Production.DESIGNS.get(n).label() + " · " + Production.DESIGNS.get(n).category + unlockedText(n)
                        : n + " (" + Rules.roman(Data.ARMOUR.get(n).tier()) + "/" + Data.ARMOUR.get(n).rarity() + ")" + unlockedText(n),
                n -> n.contains("|") ? "assembled from " + Production.partsText(Production.DESIGNS.get(n)) : Items.pieceText(n, Data.ARMOUR.get(n).pieces().get(0), 100),
                (x, n) -> { pl.base.toggleSet(n); unlockMenu(x); }, Menus::gmBase);
    }

    static String unlockedText(String set) {
        if (pl.base.locked.contains(set)) return " · LOCKED";
        if (pl.base.unlocked.contains(set)) return " · unlocked";
        if (Data.ARMOUR.get(set) == null) {   // an assembled item's key (round 4)
            Production.Design d = Production.DESIGNS.get(set);
            return d == null || !pl.base.unlocked(d) ? "" : Base.madeAtStart(d.tier, d.rarity) ? " · open (the start)" : " · open (research)";
        }
        if (Character.knownAtStart(Data.ARMOUR.get(set))) return " · open (the start)";
        if (pl.base.openNow(set) && Data.ARMOUR.get(set).pieces().stream().anyMatch(s -> pl.base.researched(Production.piece(set, s) == null ? "" : Production.piece(set, s).key())))
            return " · open (research)";
        List<String> in = new ArrayList<>();
        for (String s : Data.ARMOUR.get(set).pieces()) if (pl.base.unlocked.contains(Base.pieceId(set, s))) in.add(s.toLowerCase(Locale.ROOT));
        return in.isEmpty() ? "" : " · brought in: " + String.join(", ", in);
    }

    /** RULED 12-07 (3) (Marek: *"there should be the option to get some item locked again (through event or quest)"*): the types, then a
     *  type's named items and rows, each locked again or opened by a click. */
    static void lockTypes(Player g) {
        List<Ui.Btn> b = new ArrayList<>();
        for (Production.ItemType t : Production.TYPES.values()) {
            long locked = t.items.stream().filter(n -> pl.base.locked.contains(n.name)).count()
                    + java.util.stream.IntStream.rangeClosed(1, 4).filter(i -> pl.base.locked.contains(Base.rowKey(t.name, i))).count();
            b.add(btn(t.name + (locked > 0 ? " · " + locked + " locked" : ""), t.items.size() + " named items and its four rows", x -> lockMenu(x, t.name)));
        }
        menu(g, "Open and locked: named items", List.of(line("A locked name is not handed out and every recipe naming it waits, whatever opened it "
                + "(the start, a recipe, what was made or brought in); a locked row (a type and tier) stops the recipes' nameless inputs of it. "
                + "A find brought in through the Mess Chest opens its name again; so do the GM and a quest's stage.", NamedTextColor.GRAY)), b, Menus::gmBase);
    }

    static void lockMenu(Player g, String type) {
        Production.ItemType t = Production.TYPES.get(type);
        if (t == null) { lockTypes(g); return; }
        List<String> l = new ArrayList<>();
        for (int i = 1; i <= 4; i++) l.add(Base.rowKey(type, i));
        for (Production.Named n : t.items) l.add(n.name);
        pick(g, "Open and locked: " + type, "A click locks an open one again or opens a closed or locked one.", l,
                n -> n + (Base.isRow(n) ? " (the row's nameless inputs)" : "") + (pl.base.locked.contains(n) ? " · LOCKED" : pl.base.openNow(n) ? " · open" : " · closed"),
                n -> Base.isRow(n) ? "the recipes' inputs of " + n + " that name nothing" : "named by " + Production.namedBy(n) + " recipes' inputs",
                (x, n) -> { say(x, pl.base.openNow(n) ? pl.base.lock(n) : pl.base.open(n)); lockMenu(x, type); }, Menus::lockTypes);
    }

    // ------------------------------------------------------------------ the GM's menu
    static void gm(Player g) {
        if (!g.hasPermission("falloutak.gm")) { say(g, "! the GM's menu needs falloutak.gm (an operator has it: /op <name> in the server console)"); return; }
        List<Ui.Btn> b = new ArrayList<>();
        for (Player o : Bukkit.getOnlinePlayers()) {
            Character c = pl.character(o);
            b.add(btn(o.getName() + " · " + c.name, c.template + ", HP " + c.hp + "/" + c.hpMax(), x -> gmOn(x, of(o))));
        }
        for (org.bukkit.entity.Entity e : g.getWorld().getEntities()) {
            Who w = whoOf(e);
            if (w == null || w.player() != null) continue;
            b.add(btn(w.name() + " (NPC)", w.c().template + ", HP " + w.c().hp + "/" + w.c().hpMax(), x -> gmOn(x, whoOf(e))));
        }
        b.add(btn("Spawn a figurant", "an NPC to test on: a statblock (/npc) standing here", Menus::spawnForm));
        b.add(btn("Fight here", "the players and the figurants within " + (int) Npcs.RADIUS + " blocks, each figurant on its side (its menu: Side)",
                x -> pick(x, "Fight here", "Who acts first?", List.of("party", "them"), k -> k.equals("party") ? "The party first" : "They attack first",
                        k -> k.equals("party") ? "an ambush or the party starts it" : "they open fire", (y, k) -> say(y, Npcs.fightHere(pl, y, k.equals("them"))), Menus::gm)));
        b.add(btn("All characters", "for everyone at once: pass time, heal, stop bleeding, give an item", Menus::gmAll));
        b.add(btn("Pass time (everyone)", "the game clock for every character: survival, chems, bleeding, healing, clinical death", x -> passTime(x, null)));
        b.add(btn("Gas zones" + (pl.zones.list.isEmpty() ? "" : " (" + pl.zones.list.size() + ")"), "a gas over an area: a factory hall, an anomaly, a cloud (03b §3c)", Menus::zonesMenu));
        b.add(btn("Anomalies and the Black Rain", "place anomalies and fields, artifacts, nuts and detectors; the surge (09c, round 9)", Menus::anomalyMenu));
        b.add(btn("Ravens over a place" + (pl.ravens == null || pl.ravens.gm.isEmpty() ? "" : " (" + pl.ravens.gm.size() + ")"),
                "a sign seen from far (09d §1): a flock circles for an hour over the block you look at (a band, a fight or a dying man there); "
                        + "the button again on that place sends it off", x -> { say(x, pl.ravens.gmToggle(x)); gm(x); }));
        b.add(btn("Time of day (everyone)", "set the hour and minute on everyone's clock (the day stays)", x -> timeOfDay(x, null)));
        b.add(btn("Base", "the store's chests (one a type, the Mess Chest) and the unlocked items (05c §7)", Menus::gmBase));
        b.add(btn("Award XP", "kills, checks, a found area, research, a quest (part 6): into the PCs and their groups' pools", Menus::xpMenu));
        b.add(btn("The prologue" + (pl.production.prologue ? " (day " + Prologue.day(pl) + ")" : ""), "TODO 105, the shelter year: start it (day D), end it", x -> Prologue.gmMenu(pl, x)));
        b.add(btn("The last-minute hauls (" + pl.production.hauls.size() + ")", "the prologue: who grabbed what; a pick taken back while all of it is still there", Hauls::gmPage));
        b.add(btn("Raids on the base" + (Raids.st.event == null ? "" : " (!)"), "who comes, when, how many; put them off, call them off, send somebody", x -> Raids.gmPage(pl, x)));
        b.add(btn("What waits for you" + (Asks.open().isEmpty() ? "" : " (" + Asks.open().size() + ")"), "the wishes, the questions and the debts of the achievements: answer them, or strike them off", Asks::page));
        Battle.Fight settle = Settled.waiting(pl);
        if (settle != null) b.add(btn("! The fight to settle", "they all want it settled without playing it: what it cost them", x -> Settled.page(pl, x, settle)));
        b.add(btn("The casting call: who answers", "the radio answers to Výběrové řízení temných bohů, each at your word", x -> Capers.bids(pl, x)));
        b.add(btn("Change what has happened", "the fight going on: the last ten rolls made a hit, a miss or a critical one, their harm taken back or done; one player's turn from its start; the whole fight back at the start of a turn", Tape::page));
        b.add(btn("The log: what they did", "every button pressed, every roll and result, every item taken, by day and by words (a file a day: plugins/Falloutak/log)", Log::page));
        b.add(btn("Maps", "jump to another world (the 1:1 local maps, part 9) and back", Maps::page));
        b.add(btn("Hidden quests (" + Quests.kept.size() + " found)", "the GM's: the quests of the private quests.json, the creatures found, their stages (TODO 94)",
                x -> Quests.gmPage(pl, x)));
        if (Roads.loaded()) b.add(btn("The D1: " + (Roads.open() ? "open" : "shut"), Roads.open() ? "shut it again: the markets and the hubs go back to the old roads" : "open it by hand: the markets and the hubs take the new roads",
                x -> { say(x, Roads.set(!Roads.open())); gm(x); }));
        b.add(btn("Reputation (all factions)", "one number a faction toward the players, its ledger of deeds with their reasons (06 §6, TODO 53)",
                Reputation::gmPage));
        if (pl.possess != null) {
            Possess.Held h = Possess.of(g);
            if (h != null) b.add(btn("Leave " + h.name() + "'s body", "you are seen again, back where you stood; it stays where you left it",
                    x -> { say(x, pl.possess.leave(x)); gm(x); }));
            else b.add(btn("Take over the NPC you look at", "the others see only it: it goes, looks, crouches and swings with you, your chat is its (12-04)",
                    x -> {
                        org.bukkit.entity.LivingEntity npc = Possess.lookedAt(x);
                        say(x, npc == null ? "! look at a figure within " + (int) Possess.REACH + " blocks first" : pl.possess.take(x, npc));
                    }));
        }
        if (pl.gang != null)
            b.add(btn("The cellar gang", "Jihlava's underground: who is at their gates, let in for the day, their reputation", x -> pl.gang.gmPage(x)));
        menu(g, "GM menu", List.of(line("Game time moves only here (and by a fight's rounds). NPC statblocks: /npc.", NamedTextColor.GRAY)), b, null);
    }

    /** A template's details for a hover. */
    static String templateTip(String name) {
        Data.Template t = Data.TEMPLATES.get(name);
        if (t == null) return "";
        StringBuilder m = new StringBuilder();
        for (int i = 0; i < 7; i++)
            if (t.fixedAttr(i)) m.append(" ").append(Rules.SPECIAL[i].charAt(0)).append("=").append(t.fixed()[i]);
            else if (t.mods()[i] != 0) m.append(" ").append(t.mods()[i] > 0 ? "+" : "").append(t.mods()[i]).append(Rules.SPECIAL[i].charAt(0));
        return (t.premium() ? "premium, CoS " + t.cosPoints() + "\n" : "") + "HP +" + t.hp() + ", " + t.attributePoints() + " points"
                + (m.length() == 0 ? "" : ", " + m.toString().trim()) + ", " + t.perkText() + (t.notes().isEmpty() ? "" : "\n" + t.notes());
    }

    static void spawnForm(Player g) {
        ask(g, "Spawn a figurant", "An NPC with its own statblock (saved as /npc <name>), standing where you are; it agrees to anything (you play it). The template next.",
                List.of(Ui.In.text("n", Component.text("Name (letters, digits, spaces, _ -)")).initial("Figurant").maxLength(32).build()),
                form("Next", "pick its template", (v, x) -> {
                    String n = v.getText("n").trim();
                    if (!Store.validName(n)) { say(x, "! a name of letters, digits, spaces, ', _ and -"); return; }
                    pick(x, "Template of " + n, "", new ArrayList<>(Data.TEMPLATES.keySet()), t -> t, Menus::templateTip,
                            (y, t) -> say(y, pl.spawnFigurant(y.getLocation(), n, t)), Menus::spawnForm);
                }), Menus::gm);
    }

    // ------------------------------------------------------------------ perks (02c §2-§3, Marek 11-20: "please, add our perks")
    /** What the sheet applies for a perk, or "" when the GM does. */
    static String perkNumbers(Data.Perk p) {
        return Forms.traitNumbers(new Data.Trait(p.name(), "", "", "", "", "", p.mods(), p.other()));
    }

    /**
     * Picks a perk for {@code c} (a PC or a group's statblock): the perks whose gate he meets, not taken, not parked; a bound one asks
     * for the thing it is bound to (Tag! for the skill). {@code saved} runs after a pick (a statblock is written by it, and it opens
     * what follows when none is due); without it the sheet opens.
     */
    static void perkPick(Player p, Character c, Consumer<Player> saved) {
        List<String> open = new ArrayList<>();
        for (Data.Perk k : c.perksOpen()) open.add(k.name());
        if (open.isEmpty()) { say(p, "! no perk's gate is met yet (" + Data.PERKS.size() + " perks; their gates read the skills' permanent values)"); return; }
        pick(p, "Pick a perk · " + c.name, c.perksDue() + " to pick. Only the perks whose gate " + c.name + " meets; hover for the gate and the effect.",
                open, n -> n, n -> { Data.Perk k = Data.PERKS.get(n); String nums = perkNumbers(k);
                    return k.gate() + "\n" + k.effect() + (k.bound() ? "\nYou pick what it is bound to. It runs in " + BOUND_RUNS.getOrDefault(k.name(), "the GM's hands") + "."
                            : nums.isEmpty() ? "\nIt works by itself" + (Feats.GM.containsKey(k.name()) ? "; " + Feats.GM.get(k.name()) : "") + "." : "\nThe sheet applies: " + nums + "."); },
                (x, n) -> {
                    Data.Perk k = Data.PERKS.get(n);
                    if (!k.bound()) { perkDone(x, c, k, "", saved); return; }
                    List<String> l = boundChoices(c, k);
                    if (l.isEmpty()) { say(x, "! nothing to bind " + k.name() + " to yet (" + k.gate() + ")"); return; }
                    List<Ui.In> in = new ArrayList<>();
                    in.add(choice("b", BOUND_LABELS.getOrDefault(k.name(), "Bound to"), l));
                    ask(x, k.name(), k.effect() + "\nIt runs in " + BOUND_RUNS.getOrDefault(k.name(), "the GM's hands") + ".", in,
                            form("Take it", "the perk", (v, y) -> perkDone(y, c, k, v.getText("b"), saved)), z -> perkPick(z, c, saved));
                }, null);
    }

    /** Where each bound perk runs (02c; Marek 11-20: *"how will it work mechanically?"*). */
    static final Map<String, String> BOUND_RUNS = Map.of(
            "Tag!", "the sheet (the skill is tagged)",
            "Signature Weapon", "the battle (+15 to hit, one crit degree better, it never breaks)",
            "Weapon Master", "the battle (the family's attacks -1 AP, +25 % damage)",
            "Nemesis", "the battle (+15 to hit and +25 % damage against it)",
            "Old Friend", "every dose (its effect x1.5, never addicted)",
            "Home Turf", "the sheet, while you are there (+2 AP, +10 to every skill)");
    static final Map<String, String> BOUND_LABELS = Map.of(
            "Tag!", "The fourth tagged skill", "Signature Weapon", "Your weapon (its skill 100+)", "Weapon Master", "The family (its skill 150+)",
            "Home Turf", "The place", "Nemesis", "The foe or power", "Old Friend", "The chem");

    /**
     * A bound perk's choices (Marek 11-20: *"Should we not make it a selection?"*): what the plugin knows of the thing it binds to; the
     * pick becomes part of the perk's name on the sheet (*Nemesis: Raiders*), which is what the battle and the doses read.
     */
    static List<String> boundChoices(Character c, Data.Perk k) {
        double[] v = c.skills(true);
        List<String> l = new ArrayList<>();
        switch (k.name()) {
            case "Tag!" -> { for (Rules.Skill s : Rules.SKILLS) if (!c.tags.contains(s.name())) l.add(s.name()); }
            case "Signature Weapon" -> { for (Battle.Weapon w : Battle.weapons()) if (Rules.skillValue(v, w.skill) >= 100) l.add(w.name); }
            case "Weapon Master" -> { for (String f : Rules.weaponSkills()) if (Rules.skillValue(v, f) >= 150) l.add(f); }
            case "Home Turf" -> { l.add("The base"); l.addAll(pl.roster.pop.areas); }
            case "Nemesis" -> { for (Data.Foe f : Data.FOES) l.add(f.name()); }
            case "Old Friend" -> l.addAll(Data.CHEMS.keySet());
            default -> { }
        }
        return l;
    }

    static void perkDone(Player p, Character c, Data.Perk k, String bound, Consumer<Player> saved) {
        String r = c.takePerk(k, bound);
        say(p, r);
        if (r.startsWith("!")) return;
        if (saved != null) saved.accept(p);
        if (c.perksDue() > 0) perkPick(p, c, saved); else if (saved == null) SheetView.open(p, c, SheetView.Page.TRAITS);
    }

    // ------------------------------------------------------------------ part 6: the groups, for any player (Marek 11-20)
    static void groups(Player p) {
        Population pop = pl.roster.pop;
        List<Ui.Btn> b = new ArrayList<>();
        for (Population.Group g : pop.groups) {
            int n = pop.members(g.name);
            Character sb = pl.roster.statblock(g.name);
            double lv = Population.level(g.xp, pop.grown(g.name));
            int whole = (int) Math.floor(lv + 1e-9);
            int pts = sb == null ? 0 : sb.unspentSkillPoints;
            b.add(btn(g.name + " · level " + whole + (pts > 0 ? " · " + pts + " points" : ""), n + (n == 1 ? " person" : " people") + ", XP "
                    + Math.round(g.xp) + (n > 0 ? " (" + Math.round(g.xp / n) + " a member; level " + (whole + 1) + " at " + Rules.xpForLevel(whole + 1) + ")" : "")
                    + (sb == null ? "; no statblock yet (the GM: /npc edit " + g.name + ")" : ""), x -> group(x, g.name)));
        }
        b.add(btn("The faction", "its government, leader, offices, laws, shifts and each group's clout (06b)", Menus::faction));
        if (ShelterPeople.obeyed(pl, p)) b.add(btn("Lessons", "a teacher of a higher level (a character or an NPC) teaches a group: 1 + Leadership / 25 XP a student-hour instead of work's 1, 8 hours a week", Menus::lessonsForm));
        menu(p, "Groups", List.of(line("A group's level = its pool / its people, on the characters' table. Work in the base adds 1 XP a "
                + "member-hour when the GM passes time, and every character's XP goes into his group's pool too.", NamedTextColor.GRAY)), b, Menus::actions);
    }

    static void group(Player p, String name) {
        Population pop = pl.roster.pop;
        Population.Group g = pop.group(name);
        if (g == null) { groups(p); return; }
        Character sb = pl.roster.statblock(g.name);
        List<Component> lines = new ArrayList<>();
        int n = pop.members(g.name);
        lines.add(line(n + (n == 1 ? " person" : " people") + " · XP " + Math.round(g.xp) + " · level " + Txt.f(Math.round(Population.level(g.xp, pop.grown(g.name)) * 100) / 100.0)
                + (sb == null ? " · no statblock yet" : " · statblock level " + g.statLevel + ", " + sb.template), NamedTextColor.WHITE));
        if (n > 0) {   // the society's stage 2 (`06b` §2-§3): its mood and loyalty, each with its lines
            double now = pop.worldHours, loy = Society.loyalty(g, now);
            lines.add(line("Mood " + Math.round(g.mood) + " (heading to " + Math.round(Society.target(g, now)) + ") · work " + Society.pct(Society.output(g.mood))
                    + " · loyalty " + Math.round(loy) + " (" + Society.band(loy) + "), its dues " + Math.round(Society.dues(loy) * 100) + " %"
                    + (now < g.idleUntil ? " · IN A BREAK" : ""), g.mood < 35 || loy <= -20 ? NamedTextColor.RED : NamedTextColor.WHITE));
            String ml = Society.describe(g.moodLines, now), ll = Society.describe(g.loyaltyLines, now);
            if (!ml.isEmpty()) lines.add(line(" mood: " + ml, NamedTextColor.GRAY));
            lines.add(line(" loyalty: its mood " + Txt.f(Math.round((g.mood - Society.BASE) / 2 * 10) / 10.0) + (ll.isEmpty() ? "" : ", " + ll), NamedTextColor.GRAY));
            for (var e : g.toward.entrySet()) {   // stage 4b: swayed by another faction (06b §8)
                double v = Society.sum(e.getValue(), now);
                if (v != 0) lines.add(line(" with " + Reputation.name(e.getKey()) + ": " + (v > 0 ? "+" : "") + Math.round(v) + " (" + Society.describe(e.getValue(), now) + ")", NamedTextColor.GRAY));
            }
        }
        if (g.heads > 0) {   // TODO 65: the count, by what they do (`06` §7.1)
            java.util.Set<String> taken = pl.takenWorkers();
            int atWork = 0, away = 0;
            for (int k = 1; k <= g.heads; k++) {
                String id = Population.headId(g.name, k);
                if (!taken.contains(id)) continue;
                boolean inBuilding = pl.production.buildings.stream().anyMatch(bd -> bd.crew.contains(id));
                if (inBuilding) atWork++; else away++;
            }
            StringBuilder sbd = new StringBuilder(" " + g.heads + " in the count: " + atWork + " at the buildings, " + away + " out (crews, caravans)");
            for (var e : g.doing.entrySet()) sbd.append(", ").append(e.getValue()).append(" ").append(e.getKey().toLowerCase(java.util.Locale.ROOT));
            sbd.append(", ").append(pop.idleHeads(g.name, taken).size()).append(" idle");
            lines.add(line(sbd.toString(), NamedTextColor.GRAY));
        }
        if (n > 0 && g.faction.isEmpty()) lines.add(line(" They want " + Wants.text(pl, g) + ".", NamedTextColor.GRAY));   // the 197th
        String young = Children.line(pop, g, pop.worldHours);   // TODO 191
        if (!young.isEmpty()) lines.add(line(" " + young + ".", NamedTextColor.GRAY));
        for (Population.Person m : pop.membersOf(g.name))
            lines.add(line(" " + m.name + " · " + m.activity + " (" + Population.workXp(m.activity) + " XP an hour)" + (m.traits.isEmpty() ? "" : " · " + String.join(", ", m.traits)), NamedTextColor.GRAY));
        List<Ui.Btn> b = new ArrayList<>();
        boolean obeyed = ShelterPeople.obeyed(pl, p);   // the 194th: in the shelter only once one of them leads
        if (!obeyed) lines.add(line(ShelterPeople.NOT_YET, NamedTextColor.RED));
        if (g.heads > 0 && obeyed) {   // TODO 67 (RULED 11-29): the players set how many guard; the buildings, the labs, the crews and the lessons have their own pages
            int guards = 0;
            for (var e : g.doing.entrySet()) if (Population.guardActivity(e.getKey())) guards += e.getValue();
            int most = guards + pop.idleHeads(g.name, pl.takenWorkers()).size();
            final int now = guards;
            b.add(btn("Guards: " + guards, "how many of its count stand guard (the captives' watch, the base's sight); up to " + most + " (the idle and the guards)",
                    x -> ask(x, "Guards of " + g.name, "How many of " + g.name + "'s count guard the base.",
                            List.of(Ui.In.numberRange("n", Component.text("Guards"), 0, Math.max(1, most)).step(1f).initial(now).width(300).build()),
                            form("Set", "set the guards", (v, y) -> {
                                int gs = Math.max(0, Math.min(most, Math.round(v.getFloat("n"))));
                                g.doing.keySet().removeIf(Population::guardActivity);
                                if (gs > 0) g.doing.put("Guarding", gs);
                                Kit.tick(pop, pl.base);
                                pl.roster.save();
                                group(y, g.name);
                            }), y -> group(y, g.name))));
        }
        if (obeyed) Treats.buttons(pl, g, b, x -> group(x, g.name));   // the 283rd
        if (n > 0 && g.faction.isEmpty() && obeyed)   // TODO 65, the 168th: "group management should also manage equipment"
            b.add(btn("Equipment", "the guns and the armour of its guards, crews and caravans, out of the store", x -> Kit.page(pl, x, g.name)));
        if (n > 0 && rules(p)) {   // stage 4 (06b §7): the leader's answers to its demand, its strike, its promise
            double now = pop.worldHours;
            java.util.function.Consumer<List<String>> done = msgs -> { for (String m : msgs) { say(p, m); tellGm("society: " + m); } pl.roster.save(); };
            if (!g.demand.isEmpty()) {
                String speaker = pop.offices.getOrDefault("Speaker", pop.leader);
                double rh = pl.skillOf(speaker, "Rhetorics") + Bribe.held(pl.character(p), "group:" + g.name);
                Bribe.button(pl, p, "group:" + g.name, "its people", lines, b, x -> group(x, g.name));
                b.add(btn("Grant its demand: " + g.demand, "+10 loyalty for 30 days (then do it: a law, a building)", x -> { done.accept(Society.grant(g, now)); group(x, g.name); }));
                b.add(btn("Promise it", "+10 now; kept +10 for 60 days, broken −20 for 120 (the GM marks it)", x -> { done.accept(Society.promise(g, now)); group(x, g.name); }));
                b.add(btn("Refuse it", "−10 loyalty for 30 days", x -> { done.accept(Society.refuse(g, now)); group(x, g.name); }));
                b.add(btn("The Speaker talks it down", (speaker == null || speaker.isEmpty() ? "nobody speaks" : speaker) + "'s Rhetorics " + Math.round(rh)
                        + " against " + Math.round(50 + Math.abs(Society.loyalty(g, now))) + "; a failure −5", x -> { Bribe.spend(pl.character(x), "group:" + g.name); done.accept(Feats.by(pl.character(x), () -> Society.talkDown(g, rh, now, pl.rnd))); group(x, g.name); }));
            }
            if (g.striking) {
                b.add(btn("Concede the strike", "+10 loyalty for 30 days; it goes back to work", x -> { done.accept(Society.concede(g, now)); group(x, g.name); }));
                List<String> others = new ArrayList<>();
                for (Population.Group o : pop.groups) if (o != g && o.faction.isEmpty() && pop.members(o.name) > 0) others.add(o.name);
                b.add(btn("Break the strike by force", "another group at +20 or more; on it −20 for a year, every group −10 (a strongman −5)",
                        x -> pick(x, "Break the strike", "Who goes in.", others, s -> s, s -> "loyalty " + Math.round(Society.loyalty(pop.group(s), now)),
                                (y, s) -> { String why = Society.breakStrike(pop, g, pop.group(s), now); say(y, why == null ? g.name + "'s strike broken by " + s : "! " + why); pl.roster.save(); group(y, g.name); },
                                y -> group(y, g.name))));
            }
            if (Works.gm(p) && g.loyaltyLines.stream().anyMatch(l -> l.key.equals("promise") && l.reason.equals("a promise made"))) {
                double c = pl.cloutNow().getOrDefault(g.name, 0.0);
                b.add(btn("GM: the promise kept", "+10 for 60 days", x -> { Society.keep(g, c, true, now); pl.roster.save(); group(x, g.name); }));
                b.add(btn("GM: the promise broken", c >= 0.2 ? "a powerful group: −30 for 120 days" : "−20 for 120 days", x -> { Society.keep(g, c, false, now); pl.roster.save(); group(x, g.name); }));
            }
        }
        if (Works.gm(p) && n > 0)   // the society: the GM's lines (a promise, a gift, a feast, a grievance)
            b.add(btn("GM: a mood or loyalty line", "a reason, a value and its days (0 days: until removed by a new one of its reason)",
                    x -> ask(x, "A line for " + g.name, "A dated line on its mood or its loyalty (06b §2-§3).",
                            List.of(choice("s", "Sum", List.of("loyalty", "mood")), Ui.In.text("r", Component.text("Reason")).maxLength(60).build(),
                                    Ui.In.numberRange("v", Component.text("Value"), -100, 100).step(1f).initial(0).width(300).build(),
                                    Ui.In.numberRange("d", Component.text("Days"), 0, 365).step(1f).initial(30).width(300).build()),
                            form("Add", "add the line", (v, y) -> {
                                String r = v.getText("r").trim();
                                double val = Math.round(v.getFloat("v")), days = Math.round(v.getFloat("d"));
                                if (r.isEmpty() || val == 0) { say(y, "! a reason and a value"); group(y, g.name); return; }
                                List<Society.Line> to = v.getText("s").equals("mood") ? g.moodLines : g.loyaltyLines;
                                if (days <= 0) Society.live(to, "gm:" + r, r, val); else Society.add(to, "gm:" + r, r, val, days, pl.roster.pop.worldHours);
                                pl.roster.save();
                                group(y, g.name);
                            }), y -> group(y, g.name))));
        if (Works.gm(p)) {   // TODO 65: the GM sets the count (the recruits who join, `06` §3); never the players (RULED 11-29)
            int inUse = 0;
            java.util.Set<String> taken = pl.takenWorkers();
            for (int k = 1; k <= g.heads; k++) if (taken.contains(Population.headId(g.name, k))) inUse++;
            final int floor = inUse + g.busy();
            b.add(btn("GM: the count " + g.heads, "its unnamed members (at least " + floor + ": those at work, out or busy)",
                    x -> ask(x, "The count of " + g.name, "Its unnamed members, one statblock for all.",
                            List.of(Ui.In.numberRange("n", Component.text("Heads"), 0, Math.max(1000, 2 * g.heads)).step(1f).initial(g.heads).width(300).build()),
                            form("Set", "set the count", (v, y) -> {
                                int hn = Math.round(v.getFloat("n"));
                                if (hn < floor) { say(y, "! " + floor + " of them are at work, out or busy: free them first"); }
                                else { int more = hn - g.heads; g.heads = hn; Venereal.arrivals.accept(g, more); pl.roster.save(); }
                                group(y, g.name);
                            }), y -> group(y, g.name))));
        }
        if (Works.gm(p) && g.faction.isEmpty()) Children.gmButton(pl, g, b, y -> group(y, g.name));   // TODO 191
        if (sb != null && sb.unspentSkillPoints > 0 && obeyed)
            b.add(btn("Spend " + sb.unspentSkillPoints + " skill points", "the group's level-up: one statblock for all its people",
                    x -> Forms.spend(x, pl, sb, y -> { pl.roster.putStatblock(g.name, sb); group(y, g.name); })));
        if (sb != null && sb.perksDue() > 0 && obeyed)
            b.add(btn("Pick a perk (" + sb.perksDue() + ")", "the group's perk: the gates read its statblock", x -> perkPick(x, sb, y -> { pl.roster.putStatblock(g.name, sb); if (sb.perksDue() == 0) group(y, g.name); })));
        menu(p, "Group " + g.name, lines, b, Menus::groups);
    }

    // ------------------------------------------------------------------ the society's stage 3: the faction (06b §4-§6)
    /** May this player set the faction's offices, laws and shifts: the GM, or the faction's leader's own character. */
    static boolean rules(Player p) {
        if (Works.gm(p)) return true;
        String lead = pl.roster.pop.leader;
        return !lead.isEmpty() && lead.equalsIgnoreCase(pl.character(p).name);
    }

    static void faction(Player p) {
        ShelterPeople.tell(pl, ShelterPeople.sync(pl));   // TODO 118: the shelter's coach deposed here
        Population pop = pl.roster.pop;
        List<Component> lines = new ArrayList<>();
        lines.add(line("Government: " + pop.government + (pop.appointerGone ? " (its appointer gone)" : "") + " · leader: "
                + (pop.leader.isEmpty() ? "nobody" : pop.leader + " (Leadership " + Math.round(pl.skillOf(pop.leader, "Leadership")) + ")"), NamedTextColor.WHITE));
        Map<String, Integer> seats = new java.util.HashMap<>();
        for (String h : pop.offices.values()) { String g = pl.groupOf(h); if (!g.isEmpty()) seats.merge(g, 1, Integer::sum); }
        Map<String, Double> clout = Society.clout(pop, pl::armed, seats);
        StringBuilder cl = new StringBuilder("Clout:");
        for (var e : clout.entrySet()) cl.append(" ").append(e.getKey()).append(" ").append(Math.round(e.getValue() * 100)).append(" %")
                .append(e.getValue() >= 0.2 ? " (powerful)" : e.getValue() < 0.04 ? " (marginal)" : "").append(";");
        lines.add(line(cl.toString(), NamedTextColor.GRAY));
        StringBuilder of = new StringBuilder("Offices:");
        for (String o : Society.OFFICES.keySet()) if (pop.offices.containsKey(o)) of.append(" ").append(o).append(" ").append(pop.offices.get(o)).append(";");
        lines.add(line(of.length() > 9 ? of.toString() : "Offices: none filled", NamedTextColor.GRAY));
        StringBuilder lw = new StringBuilder("Laws:");
        for (String law : Society.LAWS.keySet()) lw.append(" ").append(law).append(" ").append(Society.law(pop, law)).append(";");
        lines.add(line(lw + " children: " + Children.laws(pop) + ".", NamedTextColor.GRAY));
        for (Society.Plot pt : pop.plots)   // stage 4: the plots against the leader
            lines.add(line("PLOT for " + Society.goalText(pt) + ": " + String.join(", ", pt.groups) + " · " + Math.round(Society.clout(pt, clout) * 100) + " % of the clout"
                    + (pt.backer.isEmpty() ? "" : " · backed by " + pt.backer)
                    + (pt.coupPending ? " · THE COUP: a battle to play (168th)" : pt.ultimatum >= 0 ? " · ULTIMATUM: answer within " + Math.max(0, Math.round((pt.ultimatum - pop.worldHours) / 24)) + " d"
                    : pt.countdown >= 0 ? " · its ultimatum in " + Math.max(0, Math.round((pt.countdown - pop.worldHours) / 24)) + " d" : ""), NamedTextColor.RED));
        String myName = pl.character(p).name;
        for (Society.Scheme s : pop.schemes) {   // stage 4b: the schemes (06b §8): the GM all, the schemer his, everyone those found against us
            boolean mine = myName != null && myName.equalsIgnoreCase(s.schemer);
            if (!(Works.gm(p) || mine || s.discovered && s.against.isEmpty())) continue;
            String odds = "";
            if (Works.gm(p) || mine) {
                double me = s.skill >= 0 ? s.skill : pl.skillOf(s.schemer, "Spycraft") + s.slip, def = s.defence >= 0 ? s.defence : s.against.isEmpty() ? pl.ourDefence() : Society.FOREIGN_DEFENCE;
                odds = " · " + Math.round(Society.success(me, s.agents, def) * 100) + " % a week, " + Math.round(Society.discovery(me, s.agents, def) * 100) + " % found";
            }
            lines.add(line("SCHEME: " + Society.describe(s) + (s.discovered ? " · FOUND OUT" : "") + odds, NamedTextColor.LIGHT_PURPLE));
        }
        StringBuilder sh = new StringBuilder("Shifts:");
        for (Population.Group g : pop.groups) if (g.faction.isEmpty() && pop.members(g.name) > 0) sh.append(" ").append(g.name).append(" ").append(pop.shift(g.name)).append(" h;");
        lines.add(line(sh.toString(), NamedTextColor.GRAY));
        List<Ui.Btn> b = new ArrayList<>();
        List<String> people = new ArrayList<>();
        for (Player o : Bukkit.getOnlinePlayers()) { String n = pl.character(o).name; if (n != null && !n.isBlank()) people.add(n); }
        for (Population.Person m : pop.people) if (!m.captive && !m.machine && (!m.group.isBlank() || !m.skills.isEmpty())) people.add(m.name);   // the shelter's coach is in no group
        if (Works.gm(p)) {
            b.add(btn("GM: the government (" + pop.government + ")", "appointed, council, assembly, strongman, prince, monarchy, theocracy, chiefdom, command, cyberocracy, company, households (06b §5)",
                    x -> pick(x, "Government", "The faction's government.", Society.GOVERNMENTS, s -> s, s -> "", (y, s) -> { pop.government = s; pl.roster.save(); faction(y); }, Menus::faction)));
            List<String> leaders = new ArrayList<>(people);
            leaders.add("nobody");
            b.add(btn("GM: the leader (" + (pop.leader.isEmpty() ? "nobody" : pop.leader) + ")", "a character or a named row; his Leadership ÷ 10 on every group's loyalty; "
                            + "a strongman's or a prince's replaced: his passing lines keep 75 % (the 180th)",
                    x -> pick(x, "Leader", "Who leads the faction.", leaders, s -> s, s -> "", (y, s) -> {
                        String was = pop.leader;
                        pop.leader = s.equals("nobody") ? "" : s;
                        if (was.isEmpty() && !pop.leader.isEmpty() && pop.laws.isEmpty()) Society.found(pop);
                        if (!was.isEmpty() && !was.equals(pop.leader) && Society.personal(pop.government))   // the 180th: the leader removed
                            Log.send(y, Component.text(Abroad.leaderGone(Diplomacy.US, pop, pop.worldHours), NamedTextColor.YELLOW));
                        pl.roster.save();
                        faction(y);
                    }, Menus::faction)));
            if (!pop.lawHours.isEmpty()) b.add(btn("GM: the laws may change now", "whatever was changed in the last " + Society.LAW_DAYS + " days", x -> { pop.lawHours.clear(); pl.roster.save(); faction(x); }));
            b.add(btn("GM: the appointer " + (pop.appointerGone ? "gone" : "there"), "an appointed government's every group −10, −30 once its appointer is gone (the office or the army that named him)",
                    x -> { pop.appointerGone = !pop.appointerGone; pl.roster.save(); faction(x); }));
        }
        if (Works.gm(p)) for (Society.Plot pt : pop.plots) if (pt.coupPending) {   // the 168th: the coup's battle, its result
            b.add(btn("GM: the coup's battle: the plotters WON", "its goal happens; a tenth of each side falls (until the fight's figures, TODO 65)",
                    x -> { for (String m : pl.coup(pt, true)) { say(x, m); tellGm("society: " + m); } faction(x); }));
            b.add(btn("GM: the coup's battle: the plotters CRUSHED", "force on its groups; a tenth of each side falls",
                    x -> { for (String m : pl.coup(pt, false)) { say(x, m); tellGm("society: " + m); } faction(x); }));
            b.add(btn("GM: the coup: roll it instead", "the plot's clout against the loyal groups'",
                    x -> { for (String m : pl.coup(pt)) { say(x, m); tellGm("society: " + m); } faction(x); }));
        }
        if (rules(p)) for (Society.Plot pt : pop.plots) {   // stage 4: the answers to a plot
            if (pt.coupPending) continue;
            double now = pop.worldHours;
            b.add(btn("Arrest the plot's ringleaders (" + pt.goal + ")", "it starts over; force on its groups (−20 for a year) and every group (−10)",
                    x -> { for (String m : Society.arrest(pop, pt, now)) { say(x, m); tellGm("society: " + m); } pl.roster.save(); faction(x); }));
            if (pt.ultimatum >= 0) {
                b.add(btn("Accept the ultimatum", Society.goalText(pt) + " (" + (pt.goal.equals("leader") ? "their choice: " + (pl.plotLeader(pt).isEmpty() ? "the GM names him" : pl.plotLeader(pt))
                        : pt.goal.equals("government") ? "the " + pl.plotGovernment(pt) : "their demands") + "); every other group −5 for 60 days",
                        x -> { for (String m : Society.accept(pop, pt, pl.plotLeader(pt), pl.plotGovernment(pt), now)) { say(x, m); tellGm("society: " + m); } pl.roster.save(); faction(x); }));
                b.add(btn("Refuse it: the coup", "a battle when players can be there (168th), else their clout against the loyal groups'; a tenth of each side falls",
                        x -> { for (String m : pl.coupOrBattle(pt)) { say(x, m); tellGm("society: " + m); } faction(x); }));
            }
        }
        if (ShelterPeople.open(pl, p, "outside") && !pop.gate.isEmpty()) b.add(btn("At the gate (" + pop.gate.stream().mapToInt(g -> g.n).sum() + ")", "who asks to be let in, and what taking them in costs with their people", x -> Joining.gate(pl, x)));
        if (ShelterPeople.open(pl, p, "outside")) RealmMenus.button(p, b);   // TODO 267
        if (ShelterPeople.open(pl, p, "outside")) b.add(btn("Diplomacy", "the other factions: their numbers for us, the danger they see in us, treaties, offers, coalitions (06c)", DiplomacyMenus::page));
        if (ShelterPeople.obeyed(pl, p)) schemes(p, b, Menus::faction);   // the 195th: in the shelter this page is only to read till a player leads
        else lines.add(line(ShelterPeople.NOT_YET, NamedTextColor.RED));
        if (Works.gm(p)) b.add(btn("GM: a scheme (an NPC's, another faction's)", "any schemer, his side and spycraft, the defence's", x -> schemeKind(x, true)));
        for (Society.Scheme s : new ArrayList<>(pop.schemes)) {
            boolean mine = myName != null && myName.equalsIgnoreCase(s.schemer);
            if (rules(p) && s.discovered && s.against.isEmpty() && !mine)
                b.add(btn("Arrest the schemer (" + s.kind + ", " + s.schemer + ")", "the scheme ends; force on his group when he is one of ours (−20 for a year, every group −10)",
                        x -> { for (String m : Society.arrestSchemer(pop, s, s.side.isEmpty() ? pl.groupOf(s.schemer) : null, pop.worldHours)) { say(x, m); tellGm("society: " + m); } pl.roster.save(); faction(x); }));
        }
        if (rules(p)) {
            List<String> holders = new ArrayList<>(people);
            holders.add("nobody");
            for (var o : Society.OFFICES.entrySet())
                b.add(btn(o.getKey() + ": " + pop.offices.getOrDefault(o.getKey(), "nobody"), "by " + o.getValue() + (o.getKey().equals("Spymaster") ? " and Rhetorics (spycraft)" : "") + "; its group +15, a powerful group with none −40",
                        x -> pick(x, o.getKey(), "Who holds it.", holders, s -> s, s -> s.equals("nobody") ? "" : Math.round(pl.skillOf(s, o.getValue())) + " " + o.getValue(),
                                (y, s) -> { if (s.equals("nobody")) pop.offices.remove(o.getKey()); else pop.offices.put(o.getKey(), s); pl.roster.save(); faction(y); }, Menus::faction)));
            lines.add(line(Society.founding(pop) ? "A new faction: on its first day every law may be set as you like; later each at most once in " + Society.LAW_DAYS + " days, the orders of the day at any time."
                    : "An order of the day (" + String.join(", ", Society.ORDERS) + ", the shifts) changes at any time, a law at most once in " + Society.LAW_DAYS + " days.", Society.founding(pop) ? NamedTextColor.GREEN : NamedTextColor.GRAY));
            for (var law : Society.ordersFirst())
                if (Society.lawWait(pop, law.getKey()) > 0) lines.add(line("· " + Society.lawShut(pop, law.getKey()), NamedTextColor.DARK_GRAY));
                else b.add(btn((Society.ORDERS.contains(law.getKey()) ? "Order: " : "Law: ") + law.getKey() + " · " + Society.law(pop, law.getKey()), "for or against each group's interest (06b §6)" + (Society.ORDERS.contains(law.getKey()) ? "; at any time" : "; once in " + Society.LAW_DAYS + " days"),
                        x -> pick(x, (Society.ORDERS.contains(law.getKey()) ? "Order: " : "Law: ") + law.getKey(), "The faction's " + (Society.ORDERS.contains(law.getKey()) ? "order" : "law") + " on " + law.getKey() + ".", law.getValue(), s -> s, s -> Joining.hint(law.getKey(), s),
                                (y, s) -> { String was = Society.law(pop, law.getKey()), said = Society.enact(pop, law.getKey(), s); say(y, said); if (!said.startsWith("!") && law.getKey().equals(Flesh.LAW)) for (String l : Flesh.law(pop, was, s)) tellGm("reputation: " + l); if (law.getKey().equals(Joining.SLAVERY)) { String t = Joining.changed(pop); if (!t.isEmpty()) say(y, t); } pl.roster.save(); faction(y); }, Menus::faction)));
            if (Society.lawWait(pop, Society.CHILDREN) > 0) lines.add(line("· " + Society.lawShut(pop, Society.CHILDREN), NamedTextColor.DARK_GRAY));
            else b.add(btn("Law: children · " + Children.laws(pop), "when they start and end school, how many hours a week they learn, and from which age they work", x -> Children.lawPage(pl, x, Menus::faction)));
            for (Population.Group g : pop.groups) {
                if (!g.faction.isEmpty() || pop.members(g.name) <= 0) continue;
                List<String> hs = new ArrayList<>();
                for (int h : Society.SHIFTS) hs.add(String.valueOf(h));
                b.add(btn("Shift of " + g.name + ": " + pop.shift(g.name) + " h", "its day's work on Pencavel's curve, its mood ±3 a 2 hours from 8 (06b §6); its nights "
                                + Txt.f(Shifts.night(pop.shift(g.name), 0)) + " h, its leisure " + Txt.f(Math.round(g.leisure * 10) / 10.0) + " h, its sleep debt " + Math.round(g.sleepDebt) + " h (the day, 06b §6)",
                        x -> pick(x, "Shift of " + g.name, "The hours a day its people work: longer days eat more and sleep less (TODO 73).", hs, s -> s + " h",
                                s -> { int h = Integer.parseInt(s); return Txt.f(Math.round(Shifts.night(h, 0) * 10) / 10.0) + " h nights, " + Txt.f(Math.round(Shifts.leisure(h, 0, Shifts.Services.BASE) * 10) / 10.0) + " h free; food " + Society.signPct(Shifts.points(h, Shifts.LIGHT) / 24)
                                        + " at light work, " + Society.signPct(Shifts.points(h, Shifts.HARD) / 24) + " in the fields"; },
                                (y, s) -> { pop.shifts.put(g.name, Integer.parseInt(s)); pl.roster.save(); faction(y); }, Menus::faction)));
                StringBuilder ln = new StringBuilder();
                for (String k : Shifts.LEANINGS.keySet()) ln.append(ln.length() == 0 ? "" : " · ").append(k).append(" ").append(g.leaning(k));
                List<String> lv = List.of("0 none", "1 some", "2 strong");
                List<Ui.In> ins = new ArrayList<>();
                for (String k : Shifts.LEANINGS.keySet()) ins.add(choice(k, k, lv));
                b.add(btn("Leanings of " + g.name + ": " + ln, "how religious, social, with children, given to gambling, drink, drugs and the brothel (the 183rd, 185th): the day's care and leisure, "
                        + "which recreation buildings serve it, its interests", x -> ask(x, "Leanings of " + g.name, "0 none, 1 some, 2 strong (Czechia: faith 0 by default)", ins,
                        form("Keep them", "", (v, y) -> { for (String k : Shifts.LEANINGS.keySet()) g.leanings.put(k, Integer.parseInt(v.getText(k).substring(0, 1))); pl.roster.save(); faction(y); }),
                        Menus::faction)));
            }
        }
        menu(p, "The faction", lines, b, Menus::groups);
    }

    // ------------------------------------------------------------------ the 170th-171st: a disguise (Lore `06b` §8b, {@link Disguise})
    static void disguise(Player p) {
        Character c = pl.character(p);
        int day = c.day();
        String f = Disguise.faction(c);
        double o = Disguise.outfit(c), sp = Disguise.spycraft(c) + Bribe.held(c, Bribe.WATCHER) + (f.isEmpty() ? 0 : Dears.away(c, f, false)), score = Disguise.score(sp, o);
        List<Component> lines = new ArrayList<>();
        if (f.isEmpty()) lines.add(line("You pass as nobody but yourself: the piece on your chest bears no faction's mark and is none's own.", NamedTextColor.WHITE));
        else {
            boolean sus = Disguise.suspicious(c, f, day);
            double big = Disguise.chance(c, day, false), small = Disguise.chance(c, day, true);
            lines.add(line("In the pieces of " + Reputation.name(f) + " (" + Math.round(o * 4) + " of your 4 slots), as " + (c.disguiseRole.isEmpty() ? Disguise.ROLES.get(0) : c.disguiseRole)
                    + ": your spycraft " + Math.round(sp) + " + " + Math.round(Disguise.OUTFIT * o) + " for the outfit = " + Math.round(score), NamedTextColor.WHITE));
            lines.add(line("An average watcher of theirs needs " + Math.round(Disguise.need(Disguise.AVERAGE_PE, false, false, sus)) + ": "
                    + (Rules.sure(big) ? "it holds, no roll" : "it holds at " + Math.round(big) + " % (spycraft " + Math.round(Disguise.needed(c, day, false)) + " to be sure)")
                    + "; where all know each other (150 or fewer) " + Math.round(Disguise.need(Disguise.AVERAGE_PE, true, false, sus)) + ": "
                    + (Rules.sure(small) ? "it holds" : Math.round(small) + " %") + (sus ? "; THEY ARE SUSPICIOUS of you (+50) until day " + c.seenThrough.get(f) : ""),
                    sus ? NamedTextColor.RED : Rules.sure(big) ? NamedTextColor.GREEN : NamedTextColor.GRAY));
        }
        lines.add(line("A faction's pieces are those bearing its mark (its people's trim, on all they wear) and its own sets: wear them and you pass as one of them; "
                + "their piece must be on your chest. Your spycraft + 50 × your outfit's share against a watcher's need: 20 × his Perception, + 60 if all know each other, "
                + "+ 20 for another species, + 50 once they caught you (a week). At or above it, it holds with no roll; below it, a roll at yours ÷ his need. "
                + "Their rank and file check when you draw attention, guards and officers always; a party all in their pieces passes their groups on the road as their own.", NamedTextColor.GRAY));
        List<Ui.Btn> b = new ArrayList<>();
        if (!f.isEmpty()) {
            Bribe.button(pl, p, Bribe.WATCHER, "a watcher", lines, b, Menus::disguise);
            if (Dears.away(c, f, false) > 0) lines.add(line("One of theirs looks the other way for you, once: +" + Dears.AWAY + ".", NamedTextColor.GREEN));
            b.add(btn("As: " + (c.disguiseRole.isEmpty() ? Disguise.ROLES.get(0) : c.disguiseRole), "one of them, or a part (a priest, a doctor, an official)",
                    x -> pick(x, "As", "Whom you pass as.", Disguise.ROLES, s -> s, s -> "", (y, s) -> {
                        c.disguiseRole = s.equals(Disguise.ROLES.get(0)) ? "" : s;
                        tellGm("disguise: " + c.name + " passes as " + s + " of " + Reputation.name(f));
                        disguise(y);
                    }, Menus::disguise)));
            if (Works.gm(p)) b.add(btn("GM: a watcher checks", "a watcher of yours against " + c.name + ": his Perception, all knowing each other, another species",
                    x -> ask(x, "A watcher checks", c.name + "'s score " + Math.round(score) + " against the watcher's need.", List.of(
                                    Ui.In.numberRange("pe", Component.text("His Perception"), 1, 10).step(1f).initial(5f).width(300).build(),
                                    Ui.In.bool("kn", Component.text("All know each other (150 or fewer)")).initial(false).build(),
                                    Ui.In.bool("sp", Component.text("Another species")).initial(false).build(),
                                    Ui.In.bool("tf", Component.text("True faces (the gene: +50)")).initial(false).build()),
                            form("Check", "the watcher's check", (v, y) -> {
                                double need = Disguise.need(v.getFloat("pe"), Boolean.TRUE.equals(v.getBoolean("kn")), Boolean.TRUE.equals(v.getBoolean("sp")), Disguise.suspicious(c, f, day),
                                        Boolean.TRUE.equals(v.getBoolean("tf")));
                                double ch = Disguise.holds(Disguise.score(Disguise.spycraft(c) + Bribe.spend(c, Bribe.WATCHER) + Dears.away(c, f, true), Disguise.outfit(c)), need, Disguise.outfit(c));
                                boolean held = Rules.sure(ch) || pl.rnd.nextDouble() * 100 < ch || Feats.breaks(c);
                                if (!held) Disguise.caught(c, f, day);
                                String m = c.name + "'s disguise: " + (held ? "holds" : "SEEN THROUGH") + " (score " + Math.round(score) + " against " + Math.round(need)
                                        + (Rules.sure(ch) ? ", no roll" : ", " + Math.round(ch) + " %") + ")";
                                say(y, m);
                                tellGm("disguise: " + m);
                                disguise(y);
                            }), Menus::disguise)));
        }
        menu(p, "Disguise", lines, b, Menus::actions);
    }

    // ------------------------------------------------------------------ the society's stage 4b: a scheme (06b §8)
    static final String SPYCRAFT = "Spycraft = ½ Sneak + ½ Rhetorics + 15. Each week its success (yours / 10 %, at most 30 %, + 10 % an agent, "
            + "− the defence's / 10 %, at most 90 %) and, a roll of its own, its discovery (5 % + 1 % an agent + (the defence's − yours) / 20 %).";

    /** Where a scheme's pages lead back to: the faction's; in the shelter, till a player leads, *Who leads* (the 195th). */
    static void schemed(Player p) { if (ShelterPeople.obeyed(pl, p)) faction(p); else ShelterPeople.page(pl, p); }

    /** A player's own schemes: a new one, and dropping one of his (the GM: anybody's). */
    static void schemes(Player p, List<Ui.Btn> b, Consumer<Player> back) {
        Population pop = pl.roster.pop;
        String me = pl.character(p).name;
        if (me != null && !me.isBlank()) Bribe.button(pl, p, Bribe.SCHEME, "whoever a scheme needs", new ArrayList<>(), b, back);
        if (me != null && !me.isBlank())
            b.add(btn("Start a scheme", "spycraft (½ Sneak + ½ Rhetorics + 15" + (Bribe.held(pl.character(p), Bribe.SCHEME) > 0 ? ", + " + Bribe.held(pl.character(p), Bribe.SCHEME) + " for what you slipped them" : "") + ") against the defence's; murder, incite, sway, back a plot, sabotage, steal, uncover (06b §8)", x -> schemeKind(x, false)));
        for (Society.Scheme s : new ArrayList<>(pop.schemes)) if (Works.gm(p) || me != null && me.equalsIgnoreCase(s.schemer))
            b.add(btn("Drop the scheme (" + s.kind + " " + s.target + ")", "its agents stand down", x -> { pop.schemes.remove(s); pl.roster.save(); back.accept(x); }));
    }

    /** A scheme, step 1: its kind; {@code gm}: the GM's, for any schemer. */
    static void schemeKind(Player p, boolean gm) {
        pick(p, "A scheme", SPYCRAFT, Society.SCHEMES, k -> k, Society::schemeText, (x, k) -> schemeAgainst(x, gm, k), Menus::schemed);
    }

    /** Step 2: against our own people or another faction (it needs an agent placed inside). */
    static void schemeAgainst(Player p, boolean gm, String kind) {
        if (kind.equals("uncover")) { schemeForm(p, gm, kind, "", ""); return; }
        if (!ShelterPeople.open(pl, p, "outside")) { schemeTarget(p, gm, kind, ""); return; }   // the shelter's door is shut: nobody else to scheme against
        List<String> where = new ArrayList<>();
        where.add("");
        for (Reputation.Faction f : Reputation.factions()) where.add(f.key());
        pick(p, "Against whom", "Our own people, or another faction (it needs one agent placed inside: a trader, a defector, a captive turned).",
                where, w -> w.isEmpty() ? "our own faction" : Reputation.name(w), w -> "", (x, w) -> schemeTarget(x, gm, kind, w), y -> schemeKind(y, gm));
    }

    /** Step 3: the target among our own (another faction's typed in the form). */
    static void schemeTarget(Player p, boolean gm, String kind, String against) {
        if (!against.isEmpty() && kind.equals("steal") && pl.production != null) {   // the 170th: their valuables, or a technology's records
            List<String> t = new ArrayList<>();
            t.add("");
            for (Research.Card c : Research.CARDS.values()) if (!Research.done(pl.production, c) && !c.parked) t.add(Society.TECH + c.id);
            pick(p, "What to steal", "Their valuables (the GM hands them over), or a technology's records: a find of 30 % on its research.", t,
                    s -> s.isEmpty() ? "their valuables (named in the form)" : Research.CARDS.get(s.substring(Society.TECH.length())).name,
                    s -> s.isEmpty() ? "" : "Tier " + Research.CARDS.get(s.substring(Society.TECH.length())).tier,
                    (x, s) -> schemeForm(x, gm, kind, against, s.isEmpty() ? null : s), y -> schemeAgainst(y, gm, kind));
            return;
        }
        if (!against.isEmpty() && Diplomacy.st.systems.containsKey(against) && List.of("murder", "incite", "sway", "back", "coup").contains(kind)) {   // stage 6b
            List<String> t = Abroad.targets(against, kind);
            if (t.isEmpty()) { say(p, "! " + Reputation.name(against) + " has nothing to aim it at (no plot to back)"); schemeAgainst(p, gm, kind); return; }
            pick(p, "Target in " + Reputation.name(against), Society.schemeText(kind), t, s -> s, s -> s.equals(Abroad.LEADER) ? "" : "loyalty " + Math.round(Abroad.loyalty(against, s)),
                    (x, s) -> schemeForm(x, gm, kind, against, s), y -> schemeAgainst(y, gm, kind));
            return;
        }
        if (!against.isEmpty() || kind.equals("own")) { schemeForm(p, gm, kind, against, null); return; }   // the 171st: its own target typed, if any
        Population pop = pl.roster.pop;
        List<String> t = new ArrayList<>();
        Map<String, String> lab = new java.util.HashMap<>();
        switch (kind) {
            case "murder" -> {
                if (!pop.leader.isEmpty()) { t.add(pop.leader); lab.put(pop.leader, pop.leader + " (the leader)"); }
                for (Player o : Bukkit.getOnlinePlayers()) { String n = pl.character(o).name; if (n != null && !n.isBlank() && !t.contains(n)) t.add(n); }
                for (Population.Person m : pop.people) if (!m.captive && !m.machine && !t.contains(m.name)) t.add(m.name);
            }
            case "incite", "sway" -> { for (Population.Group g : pop.groups) if (g.faction.isEmpty() && pop.members(g.name) > 0) t.add(g.name); }
            case "coup" -> {   // the 171st: the groups that would rise (in a plot, or at −20 or less)
                for (Population.Group g : pop.groups) if (g.faction.isEmpty() && pop.members(g.name) > 0) {
                    double l = Society.loyalty(g, pop.worldHours);
                    t.add(g.name);
                    lab.put(g.name, g.name + " (loyalty " + Math.round(l) + (g.plot.isEmpty() ? "" : ", in a plot") + (g.plot.isEmpty() && l > -20 ? ": will not rise" : "") + ")");
                }
            }
            case "back" -> { for (Society.Plot q : pop.plots) { t.add(q.id); lab.put(q.id, "the plot for " + Society.goalText(q) + ": " + String.join(", ", q.groups)); } }
            case "sabotage" -> { if (pl.production != null) for (Production.Building b : pl.production.buildings) { t.add(b.id); lab.put(b.id, b.name.isBlank() ? b.kind : b.name); } }
            case "steal" -> {
                if (pl.base != null) for (Base.Pool q : pl.base.pools.values()) if (q.count > 0) {
                    String k = FalloutakPlugin.storeRow(q.type, q.tier, q.rarity);
                    if (!t.contains(k)) { t.add(k); lab.put(k, Base.genericName(q.type, q.tier, q.rarity) + " (" + pl.base.count(q.type, q.tier, q.rarity) + ")"); }
                }
            }
            default -> { }
        }
        if (t.isEmpty()) { say(p, "! nothing of ours to aim it at"); schemed(p); return; }
        pick(p, "Target", Society.schemeText(kind), t, s -> lab.getOrDefault(s, s), s -> "", (x, s) -> schemeForm(x, gm, kind, "", s), y -> { if (ShelterPeople.open(pl, y, "outside")) schemeAgainst(y, gm, kind); else schemeKind(y, gm); });
    }

    /** Step 4: the agents, the placed agent, the fighters; the GM's schemer, side and spycraft. */
    static void schemeForm(Player p, boolean gm, String kind, String against, String target) {
        Population pop = pl.roster.pop;
        String me = pl.character(p).name;
        Society.Scheme probe = new Society.Scheme();
        probe.kind = kind;
        probe.against = against;
        int will = gm ? 50 : Math.min(50, Society.willing(pop, probe, pop.worldHours));
        List<Ui.In> in = new ArrayList<>();
        boolean tuned = kind.equals("own") || kind.equals("coup");   // the 171st: adjustable difficulty and severity
        if (kind.equals("own")) in.add(Ui.In.text("goal", Component.text("Your aim, in words (the GM plays it out)")).maxLength(120).build());
        if (target == null) in.add(Ui.In.text("t", Component.text(kind.equals("own") ? "Its target, if any (a name, a group, a place)"
                : "Target (a name, a group, a place in " + Reputation.name(against) + ")")).maxLength(60).build());
        if (tuned) {
            in.add(choice("dif", "Difficulty (the defence it schemes against)", new ArrayList<>(Society.DIFFICULTIES.keySet())));
            List<String> sev = new ArrayList<>(Society.SEVERITIES);
            String first = kind.equals("coup") ? "grave" : "serious";
            sev.remove(first);
            sev.add(0, first);
            in.add(choice("sev", "Severity (found out: minor −10, serious −30, grave −60 with them)", sev));
        }
        if (gm) {
            in.add(Ui.In.text("who", Component.text("Schemer")).initial(me == null ? "" : me).maxLength(40).build());
            in.add(Ui.In.text("side", Component.text("His faction (empty: ours)")).maxLength(40).build());
            in.add(Ui.In.numberRange("sk", Component.text("His spycraft (-1: his sheet's)"), -1, 300).step(1f).initial(-1f).width(300).build());
            in.add(Ui.In.numberRange("def", Component.text("The defence's spycraft (-1: ours, or " + Math.round(Society.FOREIGN_DEFENCE) + ")"), -1, 300).step(1f).initial(-1f).width(300).build());
        }
        in.add(Ui.In.numberRange("a", Component.text("Agents (willing: " + will + ")"), 0, Math.max(1, will)).step(1f).initial(0f).width(300).build());
        int eyes = gm || against.isEmpty() ? 0 : Dears.inside(pl.character(p), against).size();   // 257: who loves him there
        boolean inTheirColours = eyes > 0 || !gm && !against.isEmpty() && against.equals(Disguise.faction(pl.character(p)));   // the 170th: he is the agent inside
        if ((gm || !against.isEmpty()) && !inTheirColours) in.add(Ui.In.bool("pl", Component.text("An agent placed inside them")).initial(false).build());
        if (kind.equals("back")) in.add(Ui.In.numberRange("f", Component.text("Fighters committed"), 1, 200).step(1f).initial(10f).width(300).build());
        if (kind.equals("back") && gm) in.add(Ui.In.numberRange("lv", Component.text("Their level (-1: the schemer's group's)"), -1, 30).step(1f).initial(-1f).width(300).build());
        ask(p, "Scheme: " + kind, Society.schemeText(kind) + (target == null || target.isEmpty() ? "" : " · " + target) + ". " + SPYCRAFT, in,
                form("Start it", "the weekly rolls come with the pass of time", (v, x) -> {
                    Society.Scheme s = new Society.Scheme();
                    s.kind = kind;
                    s.against = against;
                    s.target = target != null ? target : v.getText("t") == null ? "" : v.getText("t").trim();
                    s.schemer = gm ? v.getText("who").trim() : me;
                    s.side = gm && v.getText("side") != null ? v.getText("side").trim() : "";
                    if (gm) { s.skill = Math.round(v.getFloat("sk")); s.defence = Math.round(v.getFloat("def")); }
                    if (tuned) {
                        Double d = Society.DIFFICULTIES.get(v.getText("dif"));
                        if (d != null && d >= 0) s.defence = d;   // the difficulty the defence it schemes against
                        s.severity = v.getText("sev") == null ? "" : v.getText("sev");
                        if (kind.equals("own")) s.goal = v.getText("goal") == null ? "" : v.getText("goal").trim();
                    }
                    s.agents = Math.round(v.getFloat("a"));
                    s.placed = inTheirColours || (gm || !against.isEmpty()) && Boolean.TRUE.equals(v.getBoolean("pl"));
                    if (kind.equals("back")) s.fighters = Math.round(v.getFloat("f"));
                    if (kind.equals("back") && gm) s.level = Math.round(v.getFloat("lv"));
                    Character by = pl.character(x);
                    if (by.name != null && by.name.equalsIgnoreCase(s.schemer)) s.slip = Bribe.held(by, Bribe.SCHEME) + Music.with(by, s.against);   // 206th: greased palms, a day's goodwill
                    String why = Society.start(pop, s, pop.worldHours);
                    if (why != null) { say(x, "! " + why); schemed(x); return; }
                    s.agents += eyes;
                    if (s.slip > 0) Bribe.spend(by, Bribe.SCHEME);
                    pl.roster.save();
                    double mine = s.skill >= 0 ? s.skill : pl.skillOf(s.schemer, "Spycraft") + s.slip,
                            def = s.defence >= 0 ? s.defence : s.against.isEmpty() ? pl.ourDefence() : Society.FOREIGN_DEFENCE;
                    say(x, "Scheme started: " + Society.describe(s) + " · each week " + Math.round(Society.success(mine, s.agents, def) * 100) + " % success, "
                            + Math.round(Society.discovery(mine, s.agents, def) * 100) + " % found out");
                    tellGm("society: scheme " + Society.describe(s));
                    schemed(x);
                }), Menus::schemed);
    }

    static void lessonsForm(Player p) {
        List<String> names = new ArrayList<>(), groups = new ArrayList<>();
        for (Player o : Bukkit.getOnlinePlayers()) names.add(o.getName());
        for (String n : pl.store.npcNames()) if (!names.contains(n)) names.add(n);
        for (Population.Group g : pl.roster.pop.groups) groups.add(g.name);
        if (groups.isEmpty()) { say(p, "! no groups"); return; }
        ask(p, "Lessons", "A teacher of a higher level than the group (a player's character, or an NPC statblock: a group's teaches at its "
                        + "group's level) teaches it. Each student (a class of 1 + Leadership / 10) gets 1 + Leadership / 25 XP an hour "
                        + "instead of his work's 1; at most " + Rules.LESSON_HOURS_A_WEEK + " lesson hours a group a week; the teacher earns his work's 1 XP an hour.",
                List.of(choice("t", "Teacher", names), choice("g", "Group", groups),
                        Ui.In.numberRange("h", Component.text("Hours"), 1, Rules.LESSON_HOURS_A_WEEK).step(1f).initial(Rules.LESSON_HOURS_A_WEEK).width(300).build()),
                form("Teach", "the lessons", (v, x) -> {
                    say(x, pl.roster.lessons(v.getText("t"), v.getText("g"), Math.round(v.getFloat("h"))));
                    groups(x);
                }), Menus::groups);
    }

    /** The dead PC's player picks the member he goes on as (06 §2.3). */
    static void takeOverPick(Player p, Character dead) {
        List<String> who = new ArrayList<>();
        for (Population.Person m : pl.roster.pop.membersOf(dead.group)) who.add(m.name);
        Population.Group dg = pl.roster.pop.group(dead.group);   // TODO 65: or one of the count (an idle one if any)
        if (dg != null && dg.heads > 0) {
            List<String> idle = pl.roster.pop.idleHeads(dg.name, pl.takenWorkers());
            who.add(idle.isEmpty() ? Population.headId(dg.name, dg.heads) : idle.get(0));
        }
        pick(p, "Who you become", "Your character is dead. Pick who of " + dead.group + " you become (he leaves the group's count with his share); "
                        + "then set his attributes and traits, his perks and the last 2 levels' skill points.",
                who, m -> Population.isHead(m) ? "one of the count" : m, m -> { Population.Person q = pl.roster.pop.person(m); return q == null ? (Population.isHead(m) ? "an unnamed member: you name him" : "") : q.activity + (q.traits.isEmpty() ? "" : " · " + String.join(", ", q.traits)); },
                (x, m) -> Forms.fromGroup(x, pl, m), Menus::actions);
    }

    // ------------------------------------------------------------------ part 6: the XP awards (06b §5.4, RULED 11-20)
    /** One toggle a player online: who is in the team (all ticked). */
    static List<Ui.In> teamInputs() {
        List<Ui.In> in = new ArrayList<>();
        int i = 0;
        for (Player o : Bukkit.getOnlinePlayers())
            in.add(Ui.In.bool("p" + i++, Component.text(o.getName() + " · " + pl.character(o).name)).initial(true).build());
        return in;
    }

    /** The players ticked in {@link #teamInputs}. */
    static List<Player> teamOf(DialogResponseView v) {
        List<Player> l = new ArrayList<>();
        int i = 0;
        for (Player o : Bukkit.getOnlinePlayers()) if (Boolean.TRUE.equals(v.getBoolean("p" + i++))) l.add(o);
        return l;
    }

    static void xpMenu(Player g) {
        List<Ui.Btn> b = new ArrayList<>();
        b.add(btn("Enemies beaten", "their kill XP each, by the harm they can do before they die, to the whole team, shared by the team leader's Leadership "
                + "(a peaceful end gives the same)", Menus::xpKill));
        b.add(btn("A passed check", "its difficulty in % (at least " + Rules.CHECK_XP_MIN + "), Doctor doubled, to the person", Menus::xpCheck));
        b.add(btn("An area found", "a non-generic area: 100 × the areas found before (" + pl.roster.pop.areasFound + " so far), to each", Menus::xpDiscover));
        b.add(btn("Research finished", "100 × tier × rarity to each researcher", Menus::xpResearch));
        b.add(btn("A quest or any XP", "a set amount to each", Menus::xpGive));
        menu(g, "GM · award XP", List.of(line("Every PC's XP also goes whole into his group's pool; levels and skill points come by themselves.", NamedTextColor.GRAY),
                line("The table: a level L → L+1 costs 250 × L × √L (level 2 at 250, 5 at 4 256, 10 at 27 762).", NamedTextColor.GRAY)), b, Menus::gm);
    }

    static void xpKill(Player g) {
        List<Ui.In> in = teamInputs();
        in.add(Ui.In.text("hp", Component.text("The enemies: a statblock each (raider, boar, security-robot ...) or its kill XP, commas")).initial("raider, raider, raider").maxLength(200).build());
        ask(g, "Enemies beaten", "Tick the team. Each gets the sum × his share: 1 / (1 + (n − 1) × max(0, 1 − Leadership / 250)), the best Leadership in the team.", in,
                form("Award", "the kill XP", (v, x) -> {
                    List<Long> hps = new ArrayList<>();
                    for (String t : v.getText("hp").split("[,; ]+")) {
                        if (t.isBlank()) continue;
                        long xp = Arena.xpOfKey(t.trim());
                        if (xp < 0) { say(x, "! no statblock or number: " + t); return; }
                        hps.add(xp);
                    }
                    say(x, pl.roster.killAward(teamOf(v), hps, "enemies beaten"));
                    xpMenu(x);
                }), Menus::xpMenu);
    }

    static void xpCheck(Player g) {
        List<String> names = new ArrayList<>();
        for (Player o : Bukkit.getOnlinePlayers()) names.add(o.getName());
        if (names.isEmpty()) { say(g, "! nobody online"); return; }
        List<String> skills = new ArrayList<>(List.of("—"));
        for (Rules.Skill s : Rules.SKILLS) skills.add(s.name());
        ask(g, "A passed check", "XP = the difficulty (the penalty in % points: a −40 % lock = 40), at least " + Rules.CHECK_XP_MIN + ", Doctor doubled. "
                        + "The skill: Hands-On Learner's +1 point when it mattered (up to " + Character.HANDS_ON_MAX + " skills a session).",
                List.of(choice("who", "Who", names), Ui.In.numberRange("d", Component.text("Difficulty (%)"), 0, 100).step(5f).initial(20f).width(300).build(),
                        Ui.In.bool("doc", Component.text("Doctor (doubled)")).initial(false).build(), choice("skill", "The skill (when it mattered)", skills)),
                form("Award", "the check's XP", (v, x) -> {
                    Player who = Bukkit.getPlayerExact(v.getText("who"));
                    if (who == null) { say(x, "! " + v.getText("who") + " is not online"); return; }
                    boolean doc = Boolean.TRUE.equals(v.getBoolean("doc"));
                    String r = pl.roster.award(who, Rules.checkXp(v.getFloat("d"), doc), doc ? "Doctor" : "a check");
                    String ho = pl.character(who).handsOn(v.getText("skill"), handsOnSession());
                    if (!ho.isEmpty()) { Log.send(who, Component.text(ho, NamedTextColor.GREEN)); pl.save(who.getUniqueId()); r += " · " + ho; }
                    say(x, r);
                    xpMenu(x);
                }), Menus::xpMenu);
    }

    /** The session Hands-On Learner counts in: the evening's date (a session after midnight still counts as that evening) [mine]. */
    static String handsOnSession() { return java.time.LocalDateTime.now().minusHours(6).toLocalDate().toString(); }

    static void xpDiscover(Player g) {
        List<Ui.In> in = teamInputs();
        in.add(Ui.In.text("n", Component.text("Its name (Home Turf can be bound to it)")).initial("").maxLength(60).build());
        ask(g, "An area found", "A non-generic area (not a random encounter's map): each ticked PC gets 100 × " + pl.roster.pop.areasFound + " = "
                        + Rules.discoveryXp(pl.roster.pop.areasFound) + " XP, and it counts as found.", in,
                form("Found", "award and count it", (v, x) -> { say(x, pl.roster.discover(teamOf(v), v.getText("n"))); xpMenu(x); }), Menus::xpMenu);
    }

    static void xpResearch(Player g) {
        List<Ui.In> in = teamInputs();
        in.add(Ui.In.numberRange("t", Component.text("Tier"), 1, 4).step(1f).initial(1f).width(300).build());
        in.add(Ui.In.numberRange("r", Component.text("Rarity"), 1, 5).step(1f).initial(1f).width(300).build());
        ask(g, "Research finished", "Each ticked researcher gets 100 × tier × rarity.", in,
                form("Award", "the research XP", (v, x) -> {
                    int t = Math.round(v.getFloat("t")), r = Math.round(v.getFloat("r"));
                    List<String> out = new ArrayList<>();
                    for (Player p : teamOf(v)) out.add(pl.roster.award(p, Rules.researchXp(t, r), "research, T" + t + " R" + r));
                    say(x, out.isEmpty() ? "! nobody ticked" : String.join(" · ", out));
                    xpMenu(x);
                }), Menus::xpMenu);
    }

    static void xpGive(Player g) {
        List<Ui.In> in = teamInputs();
        in.add(Ui.In.text("n", Component.text("XP each")).initial("100").maxLength(9).build());
        in.add(Ui.In.text("why", Component.text("For (shown to them)")).initial("a quest").maxLength(60).build());
        ask(g, "A quest or any XP", "The same amount to each ticked PC.", in,
                form("Award", "the XP", (v, x) -> {
                    long n;
                    try { n = Long.parseLong(v.getText("n").trim()); } catch (NumberFormatException e) { say(x, "! a whole number, please"); return; }
                    List<String> out = new ArrayList<>();
                    for (Player p : teamOf(v)) out.add(pl.roster.award(p, n, v.getText("why").trim()));
                    say(x, out.isEmpty() ? "! nobody ticked" : String.join(" · ", out));
                    xpMenu(x);
                }), Menus::xpMenu);
    }

    /** Everyone the clock moves for: the players online and the NPCs loaded. */
    static List<Who> everyone() {
        List<Who> l = new ArrayList<>();
        for (Player o : Bukkit.getOnlinePlayers()) if (!pl.character(o).away) l.add(of(o));   // out of the game: untouched (round 11)
        for (Map.Entry<String, Character> e : pl.npcs.entrySet()) l.add(new Who(e.getKey(), e.getValue(), null, null));
        return l;
    }

    /** Everything the GM does to every character at once (Marek 11-16: *"option menu that affects every player character at once"*). */
    static void gmAll(Player g) {
        List<Ui.Btn> b = new ArrayList<>();
        b.add(btn("Pass time", "the game clock for every character", x -> passTime(x, null)));
        b.add(btn("Heal everyone fully", "HP to the maximum, bleeding stopped, no arrest", x -> {
            for (Who w : everyone()) { Character c = w.c(); c.dead = false; c.revived(); c.hp = c.hpMax(); c.bleeding = 0; }
            say(x, "Everyone is healed."); gmAll(x); }));
        b.add(btn("Stop all bleeding", "first aid for everyone", x -> { for (Who w : everyone()) w.c().bleeding = 0; say(x, "No one bleeds."); gmAll(x); }));
        b.add(btn("Give every player an item", "the same item into every player's pack", x -> giveStart(x, null)));
        menu(g, "GM · all characters", List.of(line(everyone().size() + " characters: the players online and the NPCs loaded.", NamedTextColor.GRAY)), b, Menus::gm);
    }

    /**
     * The time of day (Marek 11-16: *"game clock has no time of day yet - add it please"*): sliders for the hour and the minute, one
     * character or everyone; the day stays. Passing time moves it on; Night Person reads it (18:00-06:00 = night).
     */
    static void timeOfDay(Player g, Who only) {
        Character ref = only != null ? only.c() : everyone().isEmpty() ? null : everyone().get(0).c();
        double h = ref == null ? 8 : ref.hourOfDay();
        List<Ui.In> in = new ArrayList<>(List.of(
                Ui.In.numberRange("h", Component.text("Hour"), 0, 23).step(1f).initial((float) Math.floor(h)).width(300).build(),
                Ui.In.numberRange("m", Component.text("Minute"), 0, 55).step(5f).initial((float) (5 * Math.floor((h % 1) * 12))).width(300).build()));
        if (only != null) in.add(Ui.In.bool("all", Component.text("For everyone, not only " + only.name())).initial(false).build());
        ask(g, "Time of day", (ref == null ? "" : "Now " + ref.timeText() + ". ") + "Night is 18:00-06:00.", in,
                form("Set", "set the clock", (v, x) -> {
                    double to = Math.round(v.getFloat("h")) + Math.round(v.getFloat("m")) / 60.0;
                    boolean all = only == null || Boolean.TRUE.equals(v.getBoolean("all"));
                    for (Who o : all ? everyone() : List.of(only)) { o.c().setTimeOfDay(to); o.tell("The time: " + o.c().timeText(), NamedTextColor.GRAY); }
                    say(x, "Time set" + (all ? " for everyone" : " for " + only.name()) + ".");
                }), only == null ? Menus::gm : x -> gmOn(x, only));
    }

    /** Sliders for the hours and minutes (Marek 11-16: *"Pass time should be slider"*), for one character or everyone. */
    /** What a wash outside means (round 9) [the numbers EXAMPLE, mine]. */
    static String washText() {
        return "2 l of your own water or a stream's: Tier I on the skin +4 rads (dirty) or +10 (irradiated); with a wound, water with "
                + "germs (Tier I, a filtered Tier II) means a wound-infection roll (2 % in Tier II, 15 % in Tier I)";
    }

    static void passTime(Player g, Who only) {
        List<Ui.In> in = new ArrayList<>(List.of(
                Ui.In.numberRange("h", Component.text("Hours"), 0, 168).step(1f).initial(only == null ? 1f : 0f).width(300).build(),
                Ui.In.numberRange("m", Component.text("Minutes"), 0, 59).step(1f).initial(only == null ? 0f : 1f).width(300).build()));
        if (only != null) in.add(Ui.In.bool("all", Component.text("For everyone, not only " + only.name())).initial(false).build());
        ask(g, "Pass time", only == null ? "For every character (players online and NPCs)." : "For " + only.name() + ", or tick for everyone.", in,
                form("Pass", "the time passes", (v, x) -> {
                    double min = Math.round(v.getFloat("h")) * 60.0 + Math.round(v.getFloat("m"));
                    if (min <= 0) { say(x, "! no time to pass"); return; }
                    boolean all = only == null || Boolean.TRUE.equals(v.getBoolean("all"));
                    if (all) {   // TODO 280: the time stops where a raid is seen, and at the gate
                        double most = Raids.until(pl, min / 60) * 60;
                        if (most <= 0) { say(x, "! a raid stands at the gate: the fight first (Actions, Raid), or call it off (GM, Raids)"); return; }
                        if (most < min - 1e-6) { min = Math.max(1, Math.round(most)); say(x, "The time stops earlier: a raid on the base."); }
                    }
                    String s = (min >= 60 ? (int) (min / 60) + " h " : "") + (min % 60 > 0 ? (int) (min % 60) + " min" : "");
                    for (Who o : all ? everyone() : List.of(only)) {
                        if (o.entity() != null) pl.zones.apply(o.c(), o.entity());   // the gas zone he stands in
                        // Marek 11-24: in the base he eats and drinks from its store by his own needs (Meals.baseDay at each day): his
                        // bars hold while the store had his meals last time; the base's soap covers him on a day it had soap
                        boolean inBase = all && !o.c().outside && !pl.production.buildings.isEmpty();
                        o.c().baseFood = inBase && !o.c().baseShortFood && !Bodies.bloodOnly(o.c());
                        o.c().baseWater = inBase && !o.c().baseShortWater && Meals.cannotDrink(o.c()) == null;
                        if (inBase && pl.production.washSoap && pl.production.soapToday) o.c().soap = true;
                        String r = Hud.pass(o.c(), min);
                        o.c().baseFood = o.c().baseWater = false;
                        if (o.player() != null && o.c().workedHours > 0) {   // downtime work (06b §5.4.7): 1 XP an hour
                            int wh = o.c().workedHours;
                            o.c().workedHours = 0;
                            pl.roster.award(o.player(), (long) wh * Rules.workXp(true), wh + " h of work");
                        }
                        o.tell(s.trim() + " pass: " + o.c().timeText() + ". " + Part3.timed(o.c()) + (r == null ? "" : " " + r), NamedTextColor.GRAY);
                        if (r != null) tellGm(o.name() + ": " + r);
                    }
                    if (all) pl.zones.rounds((int) Math.round(min * 10));   // the zones that count down: the world's time
                    say(x, s.trim() + " passed" + (all ? " for everyone" : " for " + only.name()) + ".");
                    double before = pl.roster.pop.worldHours;
                    if (all) for (String w : pl.roster.work(min / 60)) say(x, w + ".");   // the groups' people work (06 §2.1)
                    if (all) for (String w : Vehicles.advance(pl.production, min / 60)) say(x, w);   // the 222nd: what drives itself
                    if (all) for (String w : Crews.advance(pl, min / 60, pl.rnd)) { say(x, w); tellGm("crews: " + w); }   // TODO 95: the crews outside
                    if (all && Kit.tick(pl.roster.pop, pl.base)) pl.roster.save();   // TODO 65: the guards' kit
                    if (all) for (String w : Raids.advance(pl, before)) { say(x, w); tellGm("raids: " + w); }   // TODO 280
                    if (all) for (String w : pl.societyDays(before)) { say(x, w); tellGm("society: " + w); }   // the society's stage 2: the groups' mood
                    if (all) for (String w : Caravans.advance(pl, min / 60, pl.rnd)) { say(x, w); tellGm("caravans: " + w); }   // TODO 113: the trade routes
                    if (all) for (int k = Captives.weeksCrossed(before, pl.roster.pop.worldHours); k > 0; k--) {   // TODO 14: a week's escapes
                        Captives.Watch cw = Captives.watch(pl.roster.pop, pl.roster::statblock).harder(Laurels.guard(pl));   // Dead Evidence
                        for (Population.Person e : Captives.week(pl.roster.pop, cw, pl.rnd, pl.production::cellEscape)) {
                            Research.deed("lockups", 1);   // TODO 21
                            say(x, "! The captive " + e.name + " (" + e.from + ") escaped: unguarded (" + cw.guards() + " guards hold " + cw.holds() + ").");
                            for (Player o : Bukkit.getOnlinePlayers()) if (!o.equals(x)) Log.send(o, Component.text("The captive " + e.name + " has escaped.", NamedTextColor.RED));
                        }
                    }
                    if (all) {   // part 7: the buildings' jobs, power and water by the day, upkeep by the week
                        int hurt = (int) pl.roster.pop.people.stream().filter(p -> p.hpMax > 0 && p.hp < p.hpMax).count();
                        List<Who> inBase = pl.production.buildings.isEmpty() ? List.of()
                                : everyone().stream().filter(o -> !o.c().outside && !o.c().dead).toList();   // they eat and drink there too
                        java.util.Set<String> onTrips = new java.util.HashSet<>();   // TODO 65: the heads away with a caravan eat on the road
                        for (Caravans.Trip t : Caravans.trips) onTrips.addAll(t.members);
                        Meals.npcFactors(pl.production, pl.roster.pop, pl.roster::statblock, grp -> {   // by their species and their group's Survival
                            Character sb = pl.roster.statblock(grp);
                            return sb == null ? 0 : sb.skill("Survival");
                        }, onTrips);
                        pl.production.mealFactor *= Society.rations(pl.roster.pop);   // stage 3: the rations law (06b §6)
                        pl.production.soapPeople = inBase.size();
                        pl.production.dayHook = b -> {
                            for (Who o : inBase) {
                                String m = Meals.baseDay(o.c(), pl.production, b, pl.rnd);
                                if (m == null) continue;
                                o.tell(m, m.contains("CAUGHT") ? NamedTextColor.RED : NamedTextColor.GRAY);
                                if (m.contains("CAUGHT") || m.contains("short")) tellGm(o.name() + ": " + m);
                            }
                        };
                        try {
                            for (String w : pl.production.advance(min / 60, before, pl.base, pl.workforce(), (int) pl.roster.pop.people.stream().filter(q -> !Caravans.ACTIVITY.equals(q.activity)).count()
                                    + pl.roster.pop.total() - pl.roster.pop.people.size() - (int) onTrips.stream().filter(Population::isHead).count(), hurt)) say(x, w);
                        } finally { pl.production.dayHook = null; }
                        ShelterPeople.tell(pl, Vitamins.news(pl));   // TODO 2: the last potato, the first bleeding gums
                        if (min >= 1440 - 1e-9 || pl.production.unwashed > 0)   // round 9: in the base, the base's lot
                            for (Who o : everyone()) if (!o.c().outside) o.c().unwashedDays = pl.production.unwashed;
                        for (Who o : everyone()) o.c().baseBadAir = pl.production.badAir();   // 186: the base's air below ground
                        pl.production.save();
                        pl.roster.save();
                    }
                }), only == null ? Menus::gm : x -> gmOn(x, only));
    }

    static void gmOn(Player g, Who o) {
        if (o == null || !g.hasPermission("falloutak.gm")) return;
        Character c = o.c();
        List<Ui.Btn> b = new ArrayList<>();
        Consumer<Player> back = x -> gmOn(x, o);
        b.add(btn("Wound", "HP, Pain 3 a HP, bleeding on a crit", x -> ask(x, "Wound " + o.name(), "", List.of(
                        Ui.In.numberRange("n", Component.text("Damage"), 1, 50).step(1f).initial(5f).width(300).build(), choice("k", "Kind", List.of("normal", "crit", "stab"))),
                form("Wound", "apply", (v, y) -> { String r = Hud.hit(c, Math.round(v.getFloat("n")), v.getText("k")); say(y, o.name() + ": " + r); o.tell(r, NamedTextColor.RED); gmOn(y, o); }), back)));
        // 11-17 (Marek: "being fully healed does not seem to remove pain and other effects"): Pain and Blood too
        b.add(btn("Heal fully", "HP to the maximum, Pain 0, Blood full, bleeding stopped, no arrest (hunger, thirst, sleep, poison, "
                + "rads, cold and heat stay: Survival values)", x -> { c.dead = false; c.revived(); c.hp = c.hpMax(); c.bleeding = 0;
            c.survival.put(Rules.Stat.PAIN, 0.0); c.survival.put(Rules.Stat.BLOOD, c.max(Rules.Stat.BLOOD));
            c.survival.put(Rules.Stat.OXYGEN, c.max(Rules.Stat.OXYGEN)); c.oxygenZeroAt = -1; gmOn(x, o); }));
        b.add(btn("People he knows (" + Dears.of(c).size() + ")", "those he courts: their names, towns, what they think of him; one you play", x -> Dears.gm(x, o)));
        b.add(btn("Survival values", "set his water, food, sleep, poison, cold, heat, Blood and Pain by sliders (rads: Add rads)", x -> survivalForm(x, o)));
        b.add(btn("Effects", "his chems, hangovers, mutations and traits' effects: remove one", x -> effectsList(x, o)));
        if (!c.mutated.isEmpty()) b.add(btn("Mutated genes (" + c.mutated.size() + ")", "the genes his mutations changed (03b §7a): undo one", x -> mutatedList(x, o)));
        b.add(btn("Clinical death now", "HP below −Endurance: its clock runs with game time (an implanted defibrillator shocks)", x -> { c.hp = Rules.deathFloor(c.attrs(false)) - 1; c.arrestAt = c.now(); c.cprFrom = -1;
            String d = c.autoDefibrillate(pl.rnd); if (!d.isEmpty()) say(x, o.name() + ":" + d); gmOn(x, o); }));
        if (c.inArrest() || c.dead) b.add(btn("Revive now", "no roll: back at −Endurance", x -> { c.dead = false; c.revived(); gmOn(x, o); }));
        // 03b §3c (RULED 11-18): the air and the gases, the ears, the heart's causes
        b.add(btn("Air and gas", "no air, a gas and its strength; set off methane (03b §3c)"
                + (c.gasHere() != null ? "; now " + c.gasHere().name() + " " + Rules.roman(c.gasPower()) : "") + (c.air ? "" : "; NO AIR"), x -> airMenu(x, o)));
        b.add(btn("Ears", "a blast, a flashbang, lightning, a dive, ringing, a lasting loss; heal them (03b §3c)", x -> earsMenu(x, o)));
        b.add(btn("Heart", "a blow to the chest, an electric crit or hazard: the heart stops with HP kept (03b §3c)", x -> heartMenu(x, o)));
        b.add(btn("Power Armour Training", "05c §3c: " + c.paText(), x -> paMenu(x, o)));
        if (o.player() != null) b.add(btn("Give an item", "into his pack: a filter, the list, how many", x -> giveStart(x, o.player())));
        b.add(btn("Fit an implant", "the implant, then its tier (no operation, no roll)", x -> fitStart(x, o)));
        b.add(btn("Gene therapy" + (c.therapies.isEmpty() ? "" : " (" + c.therapies.size() + ")"),
                "give a gene or a shop set as a therapy, see his therapies, the gene pump (03d)", x -> therapies(x, o)));
        for (Character.Effect e : c.implants()) b.add(btn("Remove " + e.name().replaceAll(" · Tier.*", ""), "gone, no item", x -> { c.removeImplant(e.slot().substring(8)); gmOn(x, o); }));
        b.add(btn("Prosthesis", "a limb, then its kind", x -> pick(x, "Prosthesis for " + o.name(), "Which limb?",
                List.of("left_arm", "right_arm", "left_leg", "right_leg"), l -> l.replace('_', ' '), l -> "now: " + c.efficiency(l) + " %",
                (y, l) -> pick(y, "Prosthesis: " + l.replace('_', ' '), "Which kind?", List.of("hook", "peg", "mechanical", "powered", "bionic", "missing", "natural"),
                        k -> k, k -> switch (k) { case "hook", "peg" -> "50-60 %"; case "mechanical" -> "80 %"; case "powered" -> "100 %"; case "bionic" -> "120 %";
                            case "missing" -> "no limb: an arm −50 to hit, a leg as a broken one"; default -> "the natural limb back"; },
                        (z, k) -> { say(z, Part3.limb(c, new String[]{"limb", l, k})); gmOn(z, o); }, back), back)));
        b.add(btn("Mutation roll", "the yearly roll, now", x -> ask(x, "Mutation for " + o.name(), "",
                List.of(Ui.In.numberRange("r", Component.text("Rads expelled"), 100, 500).step(100f).initial(100f).width(300).build()),
                form("Roll", "roll", (v, y) -> { String r = c.mutate(Math.round(v.getFloat("r")), pl.rnd); say(y, r); o.tell(r, NamedTextColor.YELLOW); }), back)));
        // Marek 11-16: "I will likely need individual units. Maybe consider just adding rads with just 100 as a maximum?"
        b.add(btn("Add rads", "a dose of 1-100 rads (a slider), through his Rad resistance", x -> addRads(x, o)));
        if (o.player() != null) {
            List<String> prem = new ArrayList<>();
            for (Data.Template t : Data.TEMPLATES.values()) if (t.premium() || t.faction()) prem.add(t.name());
            b.add(btn("Grant a premium or faction template", "his CoS points, or he joined their faction: /sheet create offers it",
                    x -> pick(x, "Template for " + o.name(), "A premium one is paid from his CoS points; a people's one (the Mývaloid) opens when he joins their faction.",
                    prem, t -> "★ " + t, Menus::templateTip, (y, t) -> { if (!c.unlocked.contains(t)) c.unlocked.add(t); say(y, "granted: " + t); gmOn(y, o); }, back)));
        }
        b.add(btn("Pass time", "his clock, or everyone's (a tick in the form)", x -> passTime(x, o)));
        b.add(btn("Time of day", "now " + c.timeText() + ": set his hour and minute, or everyone's", x -> timeOfDay(x, o)));
        b.add(btn("His sheet", "", x -> SheetView.open(x, c, SheetView.Page.OVERVIEW)));
        if (o.npc() && o.entity() != null) {      // THE GM'S NPC TOOLS (Marek 11-24: follow, hostile, not hostile, join the faction)
            Npcs.Side sd = Npcs.side(o.entity());
            java.util.UUID ld = Npcs.leader(o.entity());
            Player lp = ld == null ? null : Bukkit.getPlayer(ld);
            List<String> names = new ArrayList<>();
            for (Player q : Bukkit.getOnlinePlayers()) names.add(q.getName());
            b.add(btn("Side: " + sd.label, "hostile fights the party; neutral holds until attacked; the party's fights with the party (in the GM's fight here)",
                    x -> pick(x, "Side of " + o.name(), "Its side in a fight where it stands (the GM menu: Fight here).",
                            List.of("HOSTILE", "NEUTRAL", "PARTY"), k -> Npcs.Side.valueOf(k).label, k -> Npcs.Side.valueOf(k).tip,
                            (y, k) -> { say(y, Npcs.setSide(o.entity(), o.name(), Npcs.Side.valueOf(k))); gmOn(y, o); }, back)));
            if (ld != null) b.add(btn("Stop following" + (lp == null ? "" : " " + lp.getName()), "it stays where it stands",
                    x -> { say(x, Npcs.unfollow(o.entity(), o.name())); gmOn(x, o); }));
            else b.add(btn("Follow a player", "it walks after him (a jump to him when he is far or in another world)",
                    x -> pick(x, o.name() + " follows", "Whom?", names, n -> n, n -> "", (y, n) -> {
                        Player q = Bukkit.getPlayerExact(n);
                        say(y, q == null ? "! " + n + " is not online" : Npcs.follow(o.entity(), o.name(), q)); gmOn(y, o); }, back)));
            b.add(btn("Join a player's faction", "the party's side, his faction on its statblock, and it follows him",
                    x -> pick(x, o.name() + " joins", "Whose faction?", names, n -> n, n -> pl.character(Bukkit.getPlayerExact(n)) == null ? "" : "faction: "
                            + (pl.character(Bukkit.getPlayerExact(n)).group.isEmpty() ? "none on his sheet" : pl.character(Bukkit.getPlayerExact(n)).group), (y, n) -> {
                        Player q = Bukkit.getPlayerExact(n);
                        say(y, q == null ? "! " + n + " is not online" : Npcs.join(pl, o.entity(), o.name(), q)); gmOn(y, o); }, back)));
        }
        if (o.npc() && o.entity() != null) b.add(btn("Remove the figurant", "the body goes; its statblock stays (/npc)", x -> { pl.saveNpc(o.name()); o.entity().remove(); pl.npcs.remove(o.name()); gm(x); }));
        double[] am = c.arrestMinutes();
        menu(g, "GM · " + o.name(), List.of(line(c.name + " · " + c.template + " · HP " + c.hp + "/" + c.hpMax() + (c.dead ? " · DEAD" : c.inArrest()
                ? " · CLINICAL DEATH " + Hud.clock(am[0] + am[1]) : "") + (c.bleeding > 0 ? " · bleeding " + Txt.f(c.bleeding) : ""), NamedTextColor.WHITE)), b, Menus::gm);
    }

    /** The survival values a GM sets by hand (11-17), in the order of the sheet; rads have their own form (a dose through resistance). */
    static final List<Rules.Stat> SETTABLE = List.of(Rules.Stat.WATER, Rules.Stat.FOOD, Rules.Stat.SLEEP, Rules.Stat.POISON,
            Rules.Stat.HYPOTHERMIA, Rules.Stat.HYPERTHERMIA, Rules.Stat.BLOOD, Rules.Stat.PAIN, Rules.Stat.OXYGEN);

    // ------------------------------------------------------------------ 03b §3c: the GM's air, ears and heart
    static int strengthOf(String roman) { return switch (roman) { case "III" -> 3; case "II" -> 2; default -> 1; }; }

    /** The place's air for one character (or everyone near him): no air, a gas at strength I-III, setting methane off. */
    static void airMenu(Player g, Who o) {
        Character c = o.c();
        List<Ui.Btn> b = new ArrayList<>();
        Consumer<Player> back = x -> airMenu(x, o);
        b.add(btn(c.air ? "No air here" : "Air again", c.air ? "buried, sealed, a flooded room: Oxygen −1 a round (under water is read from the world)"
                : "he breathes the place's air again", x -> { c.air = !c.air; o.tell(c.air ? "You can breathe here again." : "There is NO AIR here.", NamedTextColor.GOLD); airMenu(x, o); }));
        b.add(btn("Gas zones (the world)", "a gas over an area, for everyone in it: the usual way (Marek 11-18: localized)", Menus::zonesMenu));
        Rules.Gas here = c.gasHere();
        if (here != null && here.ignites())
            b.add(btn("! Set the " + here.name() + " off", "a spark or a flame: a blast as a grenade's (" + Combat.GRENADE_MIN + "-" + Combat.GRENADE_MAX
                    + ", DT and DR), the ears' roll; the gas burns away", x -> {
                int base = Combat.GRENADE_MIN + pl.rnd.nextInt(Combat.GRENADE_MAX - Combat.GRENADE_MIN + 1);
                int dmg = Combat.damage(base, 1, 0, 0, c.dt(), c.dr(), false);
                String r = "the " + here.name() + " goes off: " + Hud.hit(c, dmg, "normal");
                String e = c.blast(0, Combat.GRENADE_RADIUS, pl.rnd);
                if (!e.isEmpty()) r += "; " + e;
                if (o.entity() instanceof org.bukkit.entity.LivingEntity le) { Zones.Zone z = pl.zones.at(le.getEyeLocation()); if (z != null) pl.zones.remove(z); }
                c.zoneGas = "";
                say(x, o.name() + ": " + r);
                o.tell(r, NamedTextColor.RED);
                airMenu(x, o);
            }));
        if (o.entity() != null)
            b.add(btn("The same for everyone within 8 blocks", "copies " + o.name() + "'s air to everyone around him", x -> {
                List<String> who = new ArrayList<>();
                for (org.bukkit.entity.Entity e : o.entity().getNearbyEntities(8, 8, 8)) {
                    Who w = whoOf(e);
                    if (w == null) continue;
                    w.c().air = c.air;
                    who.add(w.name());
                }
                say(x, who.isEmpty() ? "nobody else within 8 blocks" : "the same air for " + String.join(", ", who));
                airMenu(x, o);
            }));
        String now = (c.air ? "" : "NO AIR · ") + (here == null ? "no gas" : here.name() + " " + Rules.roman(c.gasPower()) + (c.inZone() ? " (a zone)" : "")) + " · Oxygen "
                + Math.round(c.survival.getOrDefault(Rules.Stat.OXYGEN, 0.0)) + "/" + Math.round(c.max(Rules.Stat.OXYGEN));
        menu(g, "Air and gas · " + o.name(), List.of(line(now, NamedTextColor.WHITE),
                line("Each round inside unprotected (03b §3c, game numbers). Oxygen moves only with game time: a fight's rounds or Pass time.", NamedTextColor.GRAY)),
                b, x -> gmOn(x, o));
    }

    /** The two corners a GM has marked for a box zone (the blocks he looked at). */
    static final Map<UUID, Location[]> CORNERS = new HashMap<>();

    /**
     * Gas zones (Marek 11-18: *"I would like these effects localized to specific areas, like in the factory, or anomalies with the acid
     * rain and the gas granade also hits specific space."*): a ball around the GM, or a box between two marked corners (a factory
     * hall, an anomaly); lasting or counting down rounds; the list, nearest first, each removable.
     */
    static void zonesMenu(Player g) {
        if (!g.hasPermission("falloutak.gm")) return;
        List<Ui.Btn> b = new ArrayList<>();
        Location[] cs = CORNERS.computeIfAbsent(g.getUniqueId(), u -> new Location[2]);
        b.add(btn("A zone where you look", "a ball of gas centred on the block you look at (up to 64 blocks): the gas, its strength, the radius, how long", x -> {
            org.bukkit.block.Block t = x.getTargetBlockExact(64);
            if (t == null) { say(x, "! look at a block within 64 blocks"); zonesMenu(x); return; }
            Location at = t.getLocation().add(0.5, 1.5, 0.5);   // the air over the block, at breathing height
            zoneGas(x, (gas, s) -> pick(x, "Radius", "Blocks from " + t.getX() + " " + t.getY() + " " + t.getZ() + ", every way.", List.of("2", "3", "4", "8", "16"),
                    r -> r + " blocks", r -> "a ball of radius " + r, (y, r) -> zoneTime(y, rounds -> { Zones.Zone z = pl.zones.ball(at, Double.parseDouble(r), gas, s, rounds, "");
                        say(y, "zone " + z.id + ": " + z.describe()); zonesMenu(y); }), Menus::zonesMenu));
        }));
        b.add(btn("A zone around you", "a ball of gas centred where you stand: the gas, its strength, the radius, how long", x ->
                zoneGas(x, (gas, s) -> pick(x, "Radius", "Blocks from you, every way.", List.of("2", "3", "4", "8", "16"), r -> r + " blocks", r -> "a ball of radius " + r,
                        (y, r) -> zoneTime(y, rounds -> { Zones.Zone z = pl.zones.ball(y.getLocation().add(0, 1, 0), Double.parseDouble(r), gas, s, rounds, "");
                            say(y, "zone " + z.id + ": " + z.describe()); zonesMenu(y); }), Menus::zonesMenu))));
        for (int k = 0; k < 2; k++) {
            int i = k;
            b.add(btn("Corner " + (k + 1) + ": the block you look at" + (cs[k] == null ? "" : " (" + cs[k].getBlockX() + " " + cs[k].getBlockY() + " " + cs[k].getBlockZ() + ")"),
                    "up to 64 blocks away; the box takes both corners' blocks in", x -> {
                        org.bukkit.block.Block t = x.getTargetBlockExact(64);
                        if (t == null) { say(x, "! look at a block within 64 blocks"); zonesMenu(x); return; }
                        cs[i] = t.getLocation();
                        zonesMenu(x);
                    }));
        }
        if (cs[0] != null && cs[1] != null && cs[0].getWorld().equals(cs[1].getWorld()))
            b.add(btn("A zone between the corners", (Math.abs(cs[0].getBlockX() - cs[1].getBlockX()) + 1) + "×" + (Math.abs(cs[0].getBlockY() - cs[1].getBlockY()) + 1) + "×"
                    + (Math.abs(cs[0].getBlockZ() - cs[1].getBlockZ()) + 1) + " blocks: a factory hall, an anomaly's ground", x ->
                    zoneGas(x, (gas, s) -> zoneTime(x, rounds -> { Zones.Zone z = pl.zones.box(cs[0], cs[1], gas, s, rounds, "");
                        say(x, "zone " + z.id + ": " + z.describe()); zonesMenu(x); }))));
        List<Zones.Zone> zs = new ArrayList<>(pl.zones.list);
        zs.sort(Comparator.comparingDouble(z -> { org.bukkit.World w = Bukkit.getWorld(z.world);
            return w == null || !w.equals(g.getWorld()) ? 1e18 : z.centre(w).distanceSquared(g.getLocation()); }));
        for (Zones.Zone z : zs.subList(0, Math.min(12, zs.size())))
            b.add(btn("Remove zone " + z.id + ": " + (z.anomaly.isEmpty() ? z.gas + " " + Rules.roman(z.strength) : "anomaly " + z.anomaly), z.describe(), x -> { pl.zones.remove(z); zonesMenu(x); }));
        if (pl.zones.list.stream().anyMatch(z -> z.rounds >= 0))
            b.add(btn("Remove every zone that counts down", "the clouds; the lasting ones stay", x -> {
                for (Zones.Zone z : new ArrayList<>(pl.zones.list)) if (z.rounds >= 0) pl.zones.remove(z);
                zonesMenu(x); }));
        Location gl = g.getLocation();
        if (pl.zones.mapAir.containsKey(g.getWorld().getName()))   // 186: the underground's own bad air
            b.add(btn("Air the map's bad air here (8 blocks)", "the underground's floor beyond 15 m of every way in breathes bad air (09b §4); the players "
                    + "opened a shaft, ran a fan or propped a door: the cells within 8 blocks, 4 up or down, aired for good", x -> {
                int n = pl.anomalies.airHere(x.getWorld().getName(), gl.getBlockX(), gl.getBlockY(), gl.getBlockZ(), 8);
                say(x, n == 0 ? "No bad air of the map's within 8 blocks." : n + " cells aired."); zonesMenu(x); }));
        Zones.Zone here = pl.zones.at(g.getEyeLocation());
        menu(g, "Gas zones", List.of(line(pl.zones.list.size() + " zone(s)" + (here == null ? "; you stand in none" : "; you stand in zone " + here.id + ": " + here.describe()), NamedTextColor.WHITE),
                line("Whoever's eyes are inside breathes it (a zone wins over a character's own gas). Visible: smoke, riot gas, chlorine, acid fog, pollen. Smoke, the acid fog and the pollen HIDE: a ranged shot into, out of or through them −10 (the pollen is breathed only by the allergic); "
                        + "the rest only to the GM (purple). A countdown runs with a fight's rounds and Pass time for everyone.", NamedTextColor.GRAY)), b, Menus::gm);
    }

    // ------------------------------------------------------------------ the anomalies and the Black Rain (09c, `09b` round 9)
    /** The GM's page: an anomaly by kind where he stands, a field around him, the nearest removed, nuts, detectors, artifacts, the Black Rain. */
    static void anomalyMenu(Player g) {
        if (!g.hasPermission("falloutak.gm")) return;
        List<Ui.Btn> b = new ArrayList<>();
        b.add(btn("An anomaly where you stand", "pick the kind, then the radius", x -> pick(x, "The kind", "09c §2: its tell, its harm, its mitigation.",
                new ArrayList<>(Anomalies.KINDS.keySet()), k -> Anomalies.KINDS.get(k).name(), k -> Anomalies.KINDS.get(k).tell(),
                (y, k) -> pick(y, "Radius", "Blocks from you.", List.of("1", "2", "3", "4"), r -> r + " blocks", r -> "a ball of radius " + r,
                        (z, r) -> { say(z, anomalyCommand(z, new String[]{"place", k, r})); anomalyMenu(z); }, Menus::anomalyMenu), Menus::anomalyMenu)));
        b.add(btn("A field around you", "6 anomalies of mixed kinds within 30 blocks on the ground, 1-3 artifacts in them (09c §1.1)",
                x -> { say(x, anomalyCommand(x, new String[]{"field", "30", "6"})); anomalyMenu(x); }));
        b.add(btn("Remove the nearest anomaly", "", x -> { say(x, anomalyCommand(x, new String[]{"remove"})); anomalyMenu(x); }));
        b.add(btn("Give me 10 nuts", "", x -> { say(x, anomalyCommand(x, new String[]{"give", "nut", "10"})); anomalyMenu(x); }));
        for (int t = 1; t <= 4; t++) {
            int tt = t;
            b.add(btn("Give me a detector, Tier " + Rules.roman(t), Items.describe("gear:Anomaly detector " + Rules.roman(t)),
                    x -> { say(x, anomalyCommand(x, new String[]{"give", "detector", String.valueOf(tt)})); anomalyMenu(x); }));
        }
        b.add(btn("Give me an artifact", "the twelve of 09c §3", x -> pick(x, "The artifact", "It acts from the hotbar.", new ArrayList<>(Anomalies.ARTIFACTS.keySet()),
                n -> n, n -> Anomalies.ARTIFACTS.get(n).text(), (y, n) -> { say(y, anomalyCommand(y, new String[]{"give", n})); anomalyMenu(y); }, Menus::anomalyMenu)));
        b.add(btn("The Black Rain: " + Anomalies.WARN_SECONDS + " s of warning, then " + Anomalies.RAIN_ROUNDS + " rounds",
                "the signs and a countdown for the players to find a roof (round 10), then out under the sky rads and the acid each round; then the fields move",
                x -> { say(x, rainCommand(x, new String[]{"start"})); anomalyMenu(x); }));
        b.add(btn("The Black Rain: an open warning", "only the signs: the radios wake, the ravens flee, the sky darkens; you start it", x -> { say(x, rainCommand(x, new String[]{"warn"})); anomalyMenu(x); }));
        b.add(btn("The Black Rain: break it now", "no warning", x -> { say(x, rainCommand(x, new String[]{"start", String.valueOf(Anomalies.RAIN_ROUNDS), "0"})); anomalyMenu(x); }));
        b.add(btn("The Black Rain: stop it now", "the fields move, new artifacts in half of them", x -> { say(x, rainCommand(x, new String[]{"stop"})); anomalyMenu(x); }));
        long n = pl.zones.list.stream().filter(z -> !z.anomaly.isEmpty()).count();
        menu(g, "Anomalies", List.of(line(n + " anomal" + (n == 1 ? "y" : "ies") + " in the worlds; the Black Rain: "
                        + (pl.anomalies.rainPhase == 0 ? "none" : pl.anomalies.rainPhase == 1 ? "the warning" : "falling"), NamedTextColor.WHITE),
                line("Walking in: its first hit at once (Lucky Escape 2 × Luck %); inside, the rounds run. Their tells show to all, their outlines to the GMs.", NamedTextColor.GRAY)), b, Menus::gm);
    }

    /** /anomaly (GMs): kinds · place <kind> [radius] · field [radius] [count] · list · remove [id] · artifact <id> [name] · give <item> [count]. */
    static String anomalyCommand(Player g, String[] a) {
        if (!g.hasPermission("falloutak.gm")) return "GMs only.";
        String sub = a.length == 0 ? "list" : a[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "kinds" -> { StringBuilder s = new StringBuilder("The kinds:"); for (Anomalies.Kind k : Anomalies.KINDS.values()) s.append(" ").append(k.id()).append(" (").append(k.name()).append(");"); return s.toString(); }
            case "place" -> {
                if (a.length < 2 || !Anomalies.KINDS.containsKey(a[1])) return "/anomaly place <kind> [radius]: kinds " + String.join(", ", Anomalies.KINDS.keySet());
                double r = a.length > 2 ? Double.parseDouble(a[2]) : 2;
                Zones.Zone z = pl.zones.anomaly(g.getLocation().add(0, 1, 0), r, a[1]);
                return "anomaly " + z.id + ": " + z.describe();
            }
            case "field" -> {
                int radius = a.length > 1 ? Integer.parseInt(a[1]) : 30, n = a.length > 2 ? Integer.parseInt(a[2]) : 6;
                List<Zones.Zone> made = pl.anomalies.field(g, Math.max(6, radius), Math.max(1, Math.min(10, n)));
                long arts = made.stream().filter(z -> !z.artifact.isEmpty()).count();
                return "a field of " + made.size() + " anomalies within " + radius + " blocks, " + arts + " artifact" + (arts == 1 ? "" : "s") + " in them";
            }
            case "list" -> {
                StringBuilder s = new StringBuilder();
                for (Zones.Zone z : pl.zones.list) if (!z.anomaly.isEmpty()) s.append(s.isEmpty() ? "" : " · ").append(z.id).append(": ").append(z.describe());
                return s.isEmpty() ? "No anomalies." : s.toString();
            }
            case "remove" -> {
                Zones.Zone best = null;
                double bd = 1e18;
                for (Zones.Zone z : pl.zones.list) {
                    if (z.anomaly.isEmpty()) continue;
                    if (a.length > 1) { if (z.id.equals(a[1])) best = z; continue; }
                    if (!z.world.equals(g.getWorld().getName())) continue;
                    double d = z.centre(g.getWorld()).distanceSquared(g.getLocation());
                    if (d < bd) { bd = d; best = z; }
                }
                if (best == null) return "No such anomaly.";
                pl.zones.remove(best);
                return "removed " + best.id + ": " + best.describe();
            }
            case "artifact" -> {
                if (a.length < 2) return "/anomaly artifact <id> [name]: lays an artifact at its heart (its kind's by default)";
                for (Zones.Zone z : pl.zones.list)
                    if (z.id.equals(a[1]) && !z.anomaly.isEmpty()) {
                        String n = a.length > 2 ? String.join(" ", Arrays.copyOfRange(a, 2, a.length)) : Anomalies.KINDS.get(z.anomaly).artifact();
                        if (!Anomalies.ARTIFACTS.containsKey(n)) return "No artifact " + n + ".";
                        z.artifact = n;
                        pl.zones.save();
                        return "the " + n + " lies at the heart of anomaly " + z.id;
                    }
                return "No anomaly " + a[1] + ".";
            }
            case "give" -> {
                if (a.length < 2) return "/anomaly give nut [count] | detector <1-4> | <artifact>";
                if (a[1].equalsIgnoreCase("nut")) { int n = a.length > 2 ? Integer.parseInt(a[2]) : 10; Items.give(g, "gear:Nut", n); return n + " nuts"; }
                if (a[1].equalsIgnoreCase("detector")) { int t = a.length > 2 ? Math.max(1, Math.min(4, Integer.parseInt(a[2]))) : 1; Items.give(g, "gear:Anomaly detector " + Rules.roman(t), 1); return "an anomaly detector, Tier " + Rules.roman(t); }
                String n = String.join(" ", Arrays.copyOfRange(a, 1, a.length));
                for (String x : Anomalies.ARTIFACTS.keySet()) if (x.equalsIgnoreCase(n)) { Items.give(g, "artifact:" + x, 1); return "the " + x + ": " + Anomalies.ARTIFACTS.get(x).text(); }
                return "No artifact " + n + ".";
            }
            default -> { return "/anomaly kinds | place <kind> [radius] | field [radius] [count] | list | remove [id] | artifact <id> [name] | give <item> [count]"; }
        }
    }

    /** /blackrain (GMs): warn · start [rounds] [warning seconds] · stop (09c §5, round 9: the surge as the Black Rain; round 10: the
     *  storm comes after a warning, a minute by default, 0 = at once). */
    static String rainCommand(Player g, String[] a) {
        if (!g.hasPermission("falloutak.gm")) return "GMs only.";
        String sub = a.length == 0 ? "" : a[0].toLowerCase(Locale.ROOT);
        try {
            return switch (sub) {
                case "warn" -> pl.anomalies.warn(g.getWorld());
                case "start" -> pl.anomalies.start(g.getWorld(), a.length > 1 ? Integer.parseInt(a[1]) : Anomalies.RAIN_ROUNDS,
                        a.length > 2 ? Integer.parseInt(a[2]) : Anomalies.WARN_SECONDS);
                case "stop" -> pl.anomalies.stop();
                default -> "/blackrain warn | start [rounds] [warning seconds, 0 = at once] | stop";
            };
        } catch (NumberFormatException e) {
            return "/blackrain start [rounds] [warning seconds]: whole numbers";
        }
    }

    /** Picks a gas, then its strength. */
    static void zoneGas(Player g, BiConsumer<String, Integer> then) {
        pick(g, "The gas", "Each round inside unprotected (03b §3c).", new ArrayList<>(Rules.GASES.keySet()), Hud::cap, n -> Rules.GASES.get(n).where() + ": " + Rules.GASES.get(n).text(),
                (x, gas) -> pick(x, Hud.cap(gas) + ": the strength", "× the row.", List.of("I", "II", "III"), s -> "Strength " + s, s -> "× " + strengthOf(s),
                        (y, s) -> then.accept(gas, strengthOf(s)), Menus::zonesMenu), Menus::zonesMenu);
    }

    /** Picks how long a zone lasts: for good, or a number of game rounds (a round = 6 s). */
    static void zoneTime(Player g, Consumer<Integer> then) {
        pick(g, "How long", "Game time: a fight's rounds and Pass time for everyone count it down.", List.of("-1", "5", "10", "100", "600"),
                r -> switch (r) { case "-1" -> "for good (until removed)"; case "5" -> "5 rounds (30 s)"; case "10" -> "a minute"; case "100" -> "10 minutes"; default -> "an hour"; },
                r -> r.equals("-1") ? "a factory hall, an anomaly" : r + " rounds", (x, r) -> then.accept(Integer.parseInt(r)), Menus::zonesMenu);
    }

    /** The ears (03b §3c, RULED round 21): a blast, a flashbang, lightning, a dive, ringing, a lasting loss; heal. */
    static void earsMenu(Player g, Who o) {
        Character c = o.c();
        List<Ui.Btn> b = new ArrayList<>();
        Consumer<Player> back = x -> earsMenu(x, o);
        BiConsumer<Player, String> done = (x, r) -> { String s = r.isEmpty() ? "no harm" : r; say(x, o.name() + ": " + s); o.tell(s, NamedTextColor.GOLD); earsMenu(x, o); };
        b.add(btn("A blast", "an eardrum roll 50 % inside its damage radius, 15 % to twice it, ringing 1d6 h to three times", x -> pick(x, "A blast · " + o.name(), "How far?",
                List.of("1", "2", "3"), s -> switch (s) { case "1" -> "inside its radius"; case "2" -> "to twice its radius"; default -> "to three times"; },
                s -> switch (s) { case "1" -> "eardrums 50 %, ringing"; case "2" -> "eardrums 15 %, ringing"; default -> "ringing"; },
                (y, s) -> done.accept(y, c.blast(Integer.parseInt(s), 1, pl.rnd)), back)));
        b.add(btn("A flashbang", "ringing within 5 hexes, an eardrum roll 15 % within 2", x -> pick(x, "A flashbang · " + o.name(), "How far?",
                List.of("2", "5"), s -> s.equals("2") ? "within 2 hexes" : "3 to 5 hexes", s -> s.equals("2") ? "eardrums 15 %, ringing" : "ringing",
                (y, s) -> done.accept(y, c.flashbang(Integer.parseInt(s), pl.rnd)), back)));
        b.add(btn("Lightning close by", "an eardrum roll at 60 %", x -> done.accept(x, c.eardrumRoll(60, pl.rnd))));
        b.add(btn("A dive below 3 m", c.breathGene() ? "a Breath gene: no harm" : "10 %: one ear", x -> done.accept(x, c.breathGene() ? "" : c.oneEarRoll(10, pl.rnd))));
        b.add(btn("A gunfight indoors", "ringing for an hour (no ear protection)", x -> done.accept(x, c.ring(1))));
        b.add(btn("Meningitis or a streptomycin course", "5 %: one ear's lasting loss (P −1)", x -> done.accept(x, c.lastingRoll(5, pl.rnd))));
        b.add(btn("Heal the ears", "no ringing, both eardrums whole, no lasting loss", x -> { c.healEars(); done.accept(x, "the ears are whole"); }));
        String now = c.deafProof() ? "never deafened (the Audio Implant)" : (c.deaf() ? "DEAF" : c.burstEars() == 1 ? "one burst eardrum" : c.ringing() ? "ringing" : "hearing well")
                + (c.lastingEarLoss ? " · a lasting loss" : "") + " · P −" + c.hearingLoss() + (c.earProtection() > 0 ? " · ears protected" : "");
        menu(g, "Ears · " + o.name(), List.of(line(now, NamedTextColor.WHITE)), b, x -> gmOn(x, o));
    }

    /** Power Armour Training (05c §3c, RULED 11-18): taught by anyone trained (10 hours), or known from before; wearing the suit counts by itself. */
    static void paMenu(Player g, Who o) {
        Character c = o.c();
        List<Ui.Btn> b = new ArrayList<>();
        BiConsumer<Player, String> done = (x, r) -> { say(x, o.name() + ": " + r); o.tell(r, NamedTextColor.GOLD); paMenu(x, o); };
        if (!c.paTrained()) {
            b.add(btn("Taught for 10 hours", "by anyone trained: 10 hours teach it [EXAMPLE]", x -> done.accept(x, c.paTaught(10))));
            b.add(btn("Taught for 1 hour", "one hour of a lesson (= 10 hours worn)", x -> done.accept(x, c.paTaught(1))));
            b.add(btn("Known from before", "a soldier's past: trained at once", x -> { c.paHours = Character.PA_SELF_HOURS; done.accept(x, "Power Armour Training known"); }));
        } else b.add(btn("Take it away", "set by mistake", x -> { c.paHours = 0; done.accept(x, "Power Armour Training removed"); }));
        menu(g, "Power Armour Training · " + o.name(), List.of(line(c.paText(), NamedTextColor.WHITE),
                line("Untrained, a power armour is dead weight: no Strength, no cooling, its full weight to the class.", NamedTextColor.GRAY)), b, x -> gmOn(x, o));
    }

    /** The heart's causes with HP kept (03b §3c, RULED): a blow to the chest, an electric weapon's crit, an electric hazard. */
    static void heartMenu(Player g, Who o) {
        Character c = o.c();
        List<Ui.Btn> b = new ArrayList<>();
        Consumer<Player> back = x -> heartMenu(x, o);
        BiConsumer<Player, String> done = (x, r) -> { say(x, o.name() + ": " + r); o.tell(r, NamedTextColor.RED); gmOn(x, o); };
        b.add(btn("A blow to the chest", "the torso's highest crit of a blunt weapon or a fist", x -> done.accept(x, c.stopHeart("a blow to the chest", true, pl.rnd))));
        b.add(btn("An electric weapon's crit", "any crit to the torso of an electric weapon", x -> done.accept(x, c.stopHeart("electricity", true, pl.rnd))));
        b.add(btn("An electric hazard", "a live cable, lightning, the lightning anomaly: its damage; at 10 or more an Endurance roll (d10 ≤ E)",
                x -> ask(x, "Electric hazard · " + o.name(), "", List.of(Ui.In.numberRange("n", Component.text("Damage"), 1, 50).step(1f).initial(10f).width(300).build()),
                        form("Hit", "apply", (v, y) -> done.accept(y, c.electricHazard(Math.round(v.getFloat("n")), pl.rnd))), back)));
        menu(g, "Heart · " + o.name(), List.of(line(c.hasPump() ? "an Artificial Heart: it ignores electricity, a chest blow, E 0 and the cold" : "a natural heart", NamedTextColor.WHITE),
                line("Blood 0, Oxygen 0 (after E minutes), E 0 and the cold's or heat's end stop it by themselves.", NamedTextColor.GRAY)), b, x -> gmOn(x, o));
    }

    /**
     * Survival values (Marek 11-17: *"how do I change pain and other survival values?"*): one slider a value, from 0 to its maximum,
     * starting where it is, the stage it is in now named on it. Water, food, sleep and Blood fall as they run out; poison, cold, heat
     * and Pain rise. One button fills the first three and clears cold and heat.
     */
    static void survivalForm(Player g, Who o) {
        Character c = o.c();
        List<Ui.In> in = new ArrayList<>();
        for (Rules.Stat st : SETTABLE) {
            double max = c.max(st), v = Math.max(0, Math.min(max, c.survival.getOrDefault(st, 0.0)));
            String stage = c.stageOf(st, st == Rules.Stat.PAIN ? c.painFelt() : v, max);
            String n = st.name().charAt(0) + st.name().substring(1).toLowerCase(Locale.ROOT);
            in.add(Ui.In.numberRange(st.name(), Component.text(n + " (max " + Math.round(max) + (stage == null ? ", fine" : ", now " + stage) + ")"),
                    0, (float) Math.max(1, Math.round(max))).step(1f).initial((float) Math.round(v)).width(300).build());
        }
        List<Ui.Btn> b = new ArrayList<>();
        b.add(form("Apply", "set every value to its slider", (v, y) -> {
            for (Rules.Stat st : SETTABLE) { Float f = v.getFloat(st.name()); if (f != null) c.survival.put(st, Math.max(0, Math.min(c.max(st), (double) f))); }
            String r = "survival values set by the GM";
            say(y, o.name() + ": " + r);
            o.tell(r, NamedTextColor.YELLOW);
            gmOn(y, o);
        }));
        b.add(btn("Fed, watered, rested", "water, food and sleep to the maximum, cold and heat to 0", y -> {
            for (Rules.Stat st : List.of(Rules.Stat.WATER, Rules.Stat.FOOD, Rules.Stat.SLEEP)) c.survival.put(st, c.max(st));
            c.survival.put(Rules.Stat.HYPOTHERMIA, 0.0);
            c.survival.put(Rules.Stat.HYPERTHERMIA, 0.0);
            survivalForm(y, o);
        }));
        menu(g, "Survival · " + o.name(), List.of(line("Water, food, sleep and Blood: high is good. Poison, cold, heat and Pain: 0 is good. "
                + "Rads: Add rads.", NamedTextColor.GRAY)), in, b, x -> gmOn(x, o), 2);
    }

    /** His effects but the implants and limbs (their own buttons): each removable (11-17, Marek: "other effects"). */
    static void effectsList(Player g, Who o) {
        Character c = o.c();
        List<Ui.Btn> b = new ArrayList<>();
        for (Character.Effect e : new ArrayList<>(c.effects)) {
            if (e.source().equals("implant") || e.source().equals("prosthesis")) continue;
            b.add(btn("Remove " + e.name(), (e.source().isEmpty() ? "" : e.source() + ": ") + SheetView.effText(e)
                    + (e.permanent() ? "" : " (" + SheetView.hours(e.hoursLeft()) + " left)"), y -> {
                c.effects.remove(e);
                say(y, o.name() + ": " + e.name() + " removed");
                effectsList(y, o);
            }));
        }
        List<Component> lines = new ArrayList<>();
        lines.add(line(b.isEmpty() ? "No effects (implants and limbs have their own buttons)." : "Click one to remove it; hover for what it does.", NamedTextColor.GRAY));
        for (String st : c.stages()) lines.add(line("Now: " + st + " (a survival stage: change its value under Survival values)", NamedTextColor.YELLOW));
        menu(g, "Effects · " + o.name(), lines, List.of(), b, x -> gmOn(x, o), 2);
    }

    /**
     * Add rads (Marek 11-16: individual units, 100 at most a time): a dose cut by his Rad resistance as the hourly rads are (a tick
     * gives it whole), or taken away. 150 minor, 300 advanced, 450 critical, 600 deadly, 1000 fatal.
     */
    static void addRads(Player g, Who o) {
        Character c = o.c();
        double held = c.survival.getOrDefault(Rules.Stat.RADS, 0.0);
        double res = Math.max(0, Math.min(100, c.resistances()[1]));
        ask(g, "Rads for " + o.name(), "He holds " + Math.round(held) + " rads; his Rad resistance " + Math.round(res)
                        + " % cuts a dose. 150 minor, 300 advanced, 450 critical, 600 deadly, 1000 fatal.",
                List.of(Ui.In.numberRange("r", Component.text("Rads"), 1, 100).step(1f).initial(10f).width(300).build(),
                        Ui.In.bool("whole", Component.text("Ignore his Rad resistance")).initial(false).build(),
                        Ui.In.bool("out", Component.text("Take them away instead")).initial(false).build()),
                form("Apply", "apply the dose", (v, y) -> {
                    int dose = Math.round(v.getFloat("r"));
                    boolean out = Boolean.TRUE.equals(v.getBoolean("out"));
                    double got = out || Boolean.TRUE.equals(v.getBoolean("whole")) ? dose : dose * (1 - res / 100);
                    double now = Math.max(0, Math.min(2000, c.survival.getOrDefault(Rules.Stat.RADS, 0.0) + (out ? -got : got)));
                    double was = c.survival.getOrDefault(Rules.Stat.RADS, 0.0);
                    c.survival.put(Rules.Stat.RADS, now);
                    c.radiationRolls(was, now, pl.rnd);   // 03d §5: a stage crossed rolls for every therapy
                    String news = c.takeNews();
                    String r = (out ? "−" : "+") + Txt.f(got) + " rads (now " + Math.round(now) + ")" + (news == null ? "" : "; " + news);
                    say(y, o.name() + ": " + r);
                    o.tell(r, NamedTextColor.YELLOW);
                    addRads(y, o);
                }), x -> gmOn(x, o));
    }

    /** Every item the GM can give: chems, implants at each tier, gear, supplies. */
    static List<String> allItems() {
        List<String> ids = new ArrayList<>();
        for (String ch : Data.CHEMS.keySet()) ids.add("chem:" + ch);
        for (Data.Implant im : Data.IMPLANTS.values()) for (int t : im.tiers().descendingKeySet()) ids.add("implant:" + im.name() + (t == 4 ? "" : "|" + t));
        for (Data.Gene g : Data.GENES.values()) if (!g.slot().equals("ORGAN")) ids.add("therapy:" + g.name());
        if (pl.base != null) for (String n : pl.base.genePool.keySet()) ids.add("therapy:" + n);   // 03b §7a: the genes made in the game
        for (String s : Data.SETS.keySet()) ids.add("geneset:" + s);
        for (String gr : Items.GEAR) ids.add("gear:" + gr);
        for (Data.Armour a : Data.ARMOUR.values()) for (String s : a.pieces()) ids.add(Items.armourId(a.name(), s));   // 05c
        for (String s : Items.SUPPLIES) ids.add("supplies:" + s);
        return ids;
    }

    /** Give, step 1 (Marek 11-16: *"needs some way to select the item from list. Best would be with filter."*): a filter and a kind. */
    static void giveStart(Player g, Player to) {
        List<Ui.Btn> b = new ArrayList<>();
        for (String k : List.of("everything", "chem", "implant", "gear", "supplies"))
            b.add(form(k.equals("everything") ? "Search everything" : "Search " + k + (k.equals("supplies") ? "" : "s"), "list the matches",
                    (v, x) -> giveList(x, to, v.getText("f"), k)));
        menu(g, "Give " + (to == null ? "every player" : to.getName()), List.of(line("Type part of a name (or leave it empty), then search a kind.", NamedTextColor.GRAY)),
                List.of(Ui.In.text("f", Component.text("Filter")).initial("").maxLength(32).build()), b,
                to == null ? Menus::gmAll : x -> gmOn(x, of(to)), 2);
    }

    /** Give, step 2: the matches as buttons. */
    static void giveList(Player g, Player to, String filter, String kind) {
        String f = filter == null ? "" : filter.trim().toLowerCase(Locale.ROOT);
        List<Ui.Btn> b = new ArrayList<>();
        for (String id : allItems()) {
            if (!kind.equals("everything") && !id.startsWith(kind + ":")) continue;
            String title = Items.title(id);
            if (!f.isEmpty() && !title.toLowerCase(Locale.ROOT).contains(f)) continue;
            b.add(btn(title, Items.describe(id), x -> giveCount(x, to, id)));
        }
        menu(g, "Give: " + b.size() + " found", List.of(line(b.isEmpty() ? "Nothing matches: Back to change the filter." : "Pick one.", NamedTextColor.GRAY)), b, x -> giveStart(x, to));
    }

    /** Give, step 3: how many, a slider (Marek 11-16). */
    static void giveCount(Player g, Player to, String id) {
        ask(g, "Give " + Items.title(id), Items.describe(id), List.of(Ui.In.numberRange("n", Component.text("How many"), 1, 20).step(1f).initial(1f).width(300).build()),
                form("Give", "into the pack", (v, x) -> {
                    int n = Math.round(v.getFloat("n"));
                    for (Player p : to == null ? new ArrayList<>(Bukkit.getOnlinePlayers()) : List.of(to)) Items.give(p, id, n);
                    say(x, n + " × " + Items.title(id) + " given to " + (to == null ? "every player" : to.getName()) + ".");
                    if (to == null) gmAll(x); else gmOn(x, of(to));
                }), x -> giveStart(x, to));
    }

    /** Fit, step 1 (Marek 11-16: *"Implants seem to ignore tier selection and the third field makes no sense"*): the implant. */
    static void fitStart(Player g, Who o) {
        List<Ui.Btn> b = new ArrayList<>();
        for (Data.Implant im : Data.IMPLANTS.values()) {
            long used = o.c().implants().stream().filter(e -> e.slot().startsWith("implant:" + im.slot() + "#")).count();
            boolean full = used >= o.c().slots(im.slot());
            b.add(btn((full ? "(full) " : "") + im.name(), "the " + im.slot() + " slot" + (full ? " is full: remove one first" : "") + "; Tier " + Rules.roman(im.maxTier()) + ": " + Part3.numbersAt(im, im.maxTier())
                    + (im.needs().isEmpty() ? "" : "; needs the " + im.needs()), x -> fitTier(x, o, im)));
        }
        menu(g, "Fit into " + o.name(), List.of(line("Pick the implant, then its tier (directly, no operation, no roll).", NamedTextColor.GRAY)), b, x -> gmOn(x, o));
    }

    /** Fit, step 2: the tier, each with its numbers. */
    static void fitTier(Player g, Who o, Data.Implant im) {
        List<Ui.Btn> b = new ArrayList<>();
        for (int t : im.tiers().descendingKeySet()) {
            int tier = t;
            String n = Rules.roman(tier);
            b.add(btn("Tier " + n + ": " + Part3.numbersAt(im, tier), Rules.tierText(tier),
                    x -> { if (im.skillChoice() != 0) fitSkill(x, o, im, tier); else doFit(x, o, im, tier, null); }));
        }
        menu(g, im.name() + " into " + o.name(), List.of(line(im.notes(), NamedTextColor.GRAY)), b, x -> fitStart(x, o));
    }

    /** Fit, step 3 (the memory chip only): its skill. */
    static void fitSkill(Player g, Who o, Data.Implant im, int tier) {
        List<Ui.Btn> b = new ArrayList<>();
        for (Rules.Skill sk : Rules.SKILLS) b.add(btn(sk.name(), "+" + Rules.implantTier(im.skillChoice(), tier) + " %", x -> doFit(x, o, im, tier, sk.name())));
        menu(g, im.name() + ": which skill", List.of(), b, x -> fitTier(x, o, im));
    }

    static void doFit(Player g, Who o, Data.Implant im, int tier, String skill) {
        String why = o.c().fit(im, tier, skill);
        if (why != null) say(g, "! " + why);
        else {
            Character.Effect e = o.c().implants().get(o.c().implants().size() - 1);
            String r = e.name() + " fitted: " + SheetView.effText(e);
            say(g, r);
            o.tell(r, NamedTextColor.YELLOW);
        }
        gmOn(g, o);
    }

    // ------------------------------------------------------------------ gene therapies (03d, RULED 11-17)
    /** The GM's therapy menu for one character: his therapies (remove, pump), give a gene, give a shop set, refill the pump. */
    static void therapies(Player g, Who o) {
        Character c = o.c();
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        lines.add(line("A therapy lays one gene over the template's own in its slot for a while (03d): the tissue's years × the tier; "
                + "a course (a week to two months, with its fever) before it acts; half its numbers in its last quarter.", NamedTextColor.GRAY));
        b.add(btn("Give a gene", "the slot, the gene, then who gives it and where (03d §1-§6)", x -> therapySlot(x, o)));
        if (!c.recipes().isEmpty()) b.add(btn("Take a gene sample", sampleText(c), x -> { say(x, sample(o)); therapies(x, o); }));
        b.add(btn("Give a shop set", "Heavy Gravity, Witcher, Chlorofil, Tiefling: one 15-year course (03d §9)", x -> pick(x, "Gene set for " + o.name(),
                "One course, one roll at its highest tier; an adult gets no shape or organ genes.", new ArrayList<>(Data.SETS.keySet()), n -> n,
                n -> Data.SETS.get(n).shop() + "\ngenes: " + String.join(", ", Data.SETS.get(n).genes()), (y, n) -> therapyCourse(y, o, null, Data.SETS.get(n)),
                y -> therapies(y, o))));
        if (c.pumpSlots() > 0) b.add(btn("Refill the gene pump", "a refill a year at a T2 course's price (03d §10); "
                + (c.pumpFed() ? "fed, " + Math.round((8760 - (c.now() - c.pumpRefilled)) / 24) + " days left" : "EMPTY: the pumped therapies fade"),
                x -> { c.pumpRefilled = c.now(); say(x, o.name() + ": the gene pump refilled for a year."); therapies(x, o); }));
        for (Character.Therapy t : new ArrayList<>(c.therapies)) {
            lines.add(line(Part3.therapyText(c, t), NamedTextColor.WHITE));
            b.add(btn("Remove " + t.gene, "gone at once (the GM's)", x -> { c.therapies.remove(t); therapies(x, o); }));
            if (c.pumpSlots() > 0 && t.hours > 0)
                b.add(btn((t.pumped ? "Unpump " : "Pump ") + t.gene, "the gene pump holds it: no fading while fed (03d §10; T III one, T IV two)",
                        x -> { t.pumped = !t.pumped; therapies(x, o); }));
        }
        if (c.therapies.isEmpty()) lines.add(line("No therapies.", NamedTextColor.GRAY));
        menu(g, "Gene therapy: " + o.name(), lines, b, x -> gmOn(x, o));
    }

    /** What a sample takes (03b §7a): the body's changed genes, and which the pool lacks. */
    static String sampleText(Character c) {
        List<String> l = new ArrayList<>();
        for (Data.Recipe r : c.recipes()) {
            Data.Gene g = r.build();
            if (g != null) l.add(g.name() + (pl.base.knows(r) ? " (known)" : ""));
        }
        if (extraction()) for (String n : carried(c)) if (!pl.base.banks(n)) l.add(n);
        return "blood or a biopsy: " + (extraction() ? "every gene he carries" : "his changed genes") + " into the base's gene bank, for gene therapy (03b §7a, TODO 99): "
                + (l.isEmpty() ? "none new" : String.join(", ", l));
    }

    /**
     * A sample of a body's changed genes into the base's pool (03b §7a; 09b round 12); after the research Gene extraction every gene it
     * carries into the gene bank (TODO 99, Marek 12-11: *"we should have option to extract any genes into the pool"*).
     */
    static String sample(Who o) {
        if (o == null) return "! nobody";
        List<String> added = new ArrayList<>(pl.base.sample(o.c().recipes()));
        if (extraction()) added.addAll(pl.base.addToBank(carried(o.c())));
        return added.isEmpty() ? o.name() + "'s genes are all in the bank already"
                : o.name() + "'s sample: " + String.join(", ", added) + " into the gene bank (a course can be loaded with them, 03d)";
    }

    /** The research Gene extraction is done (TODO 99): a sample banks every gene of a body. */
    static boolean extraction() {
        Research.Card c = Research.CARDS.get("gene-extraction");
        return pl.production != null && c != null && Research.done(pl.production, c);
    }

    /** Every gene a body carries as born and by its therapies now (the data's; a made one goes by its recipe). */
    static List<String> carried(Character c) {
        List<String> l = new ArrayList<>();
        for (Data.Gene g : c.tpl().genes()) if (Data.GENES.containsKey(g.name()) && !l.contains(g.name())) l.add(g.name());
        return l;
    }

    /** A set's genes banked (TODO 99), as a line's tail. */
    static String banked(Data.GeneSet s) {
        List<String> n = pl.base == null ? List.of() : pl.base.bankSet(s);
        return n.isEmpty() ? "" : "; the gene bank keeps " + String.join(", ", n);
    }

    /** The GM undoes a mutation's change to a gene (03b §7a). */
    static void mutatedList(Player g, Who o) {
        Character c = o.c();
        List<String> idx = new ArrayList<>();
        for (int i = 0; i < c.mutated.size(); i++) idx.add(String.valueOf(i));
        pick(g, "Mutated genes: " + o.name(), "Each a mutation that changed the gene in its slot, in order. Undo one: the slot loses it.", idx,
                i -> { Character.Mutated m = c.mutated.get(Integer.parseInt(i)); return m.slot + ": " + m.text(); },
                i -> "undo it", (x, i) -> { say(x, o.name() + ": " + c.undoMutation(Integer.parseInt(i))); gmOn(x, o); }, x -> gmOn(x, o));
    }

    /** Give a gene, step 1: the slot (the ORGAN genes are grafts, never therapies). */
    static void therapySlot(Player g, Who o) {
        List<String> slots = new ArrayList<>();
        for (Data.Gene x : Data.GENES.values()) if (!x.slot().equals("ORGAN") && !slots.contains(x.slot())) slots.add(x.slot());
        pick(g, "Therapy for " + o.name(), "Which slot? (organs are grafts, 03e; a shape gene only in puberty)", slots, s -> {
                    Character.Therapy t = null;
                    for (Character.Therapy x : o.c().therapies) if (x.g() != null && x.g().slot().equals(s)) t = x;
                    Data.Gene own = null;
                    for (Data.Gene x : o.c().baseTpl().genes()) if (x.slot().equals(s)) own = x;
                    return s + (t != null ? " (therapy: " + t.gene + ")" : own != null ? " (" + own.name() + ")" : "");
                },
                s -> {
                    StringBuilder sb = new StringBuilder();
                    for (Data.Gene x : Data.GENES.values()) if (x.slot().equals(s)) sb.append(sb.isEmpty() ? "" : ", ").append(x.name());
                    for (Data.Gene x : pl.base.pooled(s)) sb.append(sb.isEmpty() ? "" : ", ").append(x.name()).append(" (the pool)");
                    return sb.toString();
                }, (x, s) -> therapyGene(x, o, s), x -> therapies(x, o));
    }

    /** Give a gene, step 2: the gene. */
    static void therapyGene(Player g, Who o, String slot) {
        List<String> names = new ArrayList<>();
        for (Data.Gene x : Data.GENES.values()) if (x.slot().equals(slot)) names.add(x.name());
        for (Data.Gene x : pl.base.pooled(slot)) names.add(x.name());   // 03b §7a: made in the game, sampled
        pick(g, slot + " for " + o.name(), "The gene: its tier sets the course and its years (" + Character.tissueYears(slot)
                        + " years × T1 1, T2 1.5, T3 2, T4 2.5).", names,
                n -> { Data.Gene x = Data.gene(n); return n + " (" + x.tier() + (x.adult() ? "" : ", puberty only") + ")"; },
                n -> Forms.geneTip(Data.gene(n)) + "\nlasts " + SheetView.hours(Character.therapyHours(Data.gene(n))),
                (x, n) -> therapyCourse(x, o, Data.gene(n), null), x -> therapySlot(x, o));
    }

    /** Give a gene or a set, step 3: who gives it and where; then the rolls (03d §6, §4). */
    static void therapyCourse(Player g, Who o, Data.Gene gene, Data.GeneSet set) {
        Character c = o.c();
        String what = gene != null ? gene.name() + " (" + gene.tier() + ")" : "the " + set.name() + " set";
        Character.Therapy old = gene == null ? null : c.therapyIn(gene.key());
        String text = "The course: the therapist's Medicine × the place × the tier (T1 1.2, T2 1, T3 0.8, T4 0.6) × 1.1 a point of ease; 100 or more is "
                + "sure, below it a roll at that %." + (old != null ? " Over his " + old.gene + " therapy: the conflict roll d6 + ease + 1 at Medicine 100, 2 at 150 (03d §4)." : "");
        ask(g, "Give " + what + " to " + o.name(), text, List.of(
                        Ui.In.numberRange("bio", Component.text("The therapist's Medicine"), 0, 300).step(1f).initial(80f).width(300).build(),
                        choice("place", "The place", List.of("a clinic (x1)", "a pre-war lab (x1.5)", "a field kit (x0.5)")),
                        Ui.In.bool("puberty", Component.text("In puberty: for good, the shape genes too (03d §8)")).initial(false).build(),
                        Ui.In.bool("noroll", Component.text("No rolls (the GM's own)")).initial(false).build()),
                form("Give", "start the course", (v, x) -> {
                    double bio = Math.round(v.getFloat("bio"));
                    String p = v.getText("place");
                    double place = p.startsWith("a pre") ? 1.5 : p.startsWith("a field") ? 0.5 : 1;
                    boolean puberty = Boolean.TRUE.equals(v.getBoolean("puberty")), roll = !Boolean.TRUE.equals(v.getBoolean("noroll"));
                    String r = gene != null ? c.giveTherapy(gene, bio, place, puberty, roll, pl.rnd) : c.giveSet(set, bio, place, puberty, roll, pl.rnd)
                            + banked(set);   // TODO 99: a set given here banks its genes
                    say(x, o.name() + ": " + r);
                    if (!r.startsWith("!")) o.tell("Gene therapy: " + r, NamedTextColor.LIGHT_PURPLE);
                    therapies(x, o);
                }), x -> therapies(x, o));
    }

    /** A medic gives a carried therapy or gene set to another from his Actions (Marek 11-18: without the GM): the place, his consent, the rolls. */
    static void therapyGive(Player p, Who o, String item) {
        if (o == null) return;
        Character me = pl.character(p), c = o.c();
        boolean set = item.startsWith("geneset:");
        String what = item.substring(item.indexOf(':') + 1);
        Data.Gene gene = set ? null : Data.gene(what);
        Data.GeneSet gs = set ? Data.SETS.get(what) : null;
        if (gene == null && gs == null) return;
        if (gene != null) { String bar = c.therapyBar(gene, false); if (bar != null) { say(p, "! " + bar); return; } }
        double bio = me.skill("Medicine");   // TODO 54: genetics on people by Medicine
        pick(p, "Gene therapy: the place", "Be honest: the GM sees it. The course: your Medicine " + Math.round(bio) + " × the place × the tier; 100 or more is sure.",
                List.of("a clinic (x1)", "a pre-war lab (x1.5)", "a field kit (x0.5)"), s -> s,
                s -> "× " + (s.startsWith("a pre") ? "1.5" : s.startsWith("a field") ? "0.5" : "1"),
                (x, s) -> {
                    double place = s.startsWith("a pre") ? 1.5 : s.startsWith("a field") ? 0.5 : 1;
                    consent(o, "Gene therapy from " + p.getName(), (set ? "The " + what + " set" : what) + ": a course with its fever, then it lasts years (03d).", () -> {
                        if (!Items.take(x, item)) { say(x, "! it is gone"); return; }
                        String r = set ? c.giveSet(gs, bio, place, false, true, pl.rnd) + banked(gs) : c.giveTherapy(gene, bio, place, false, true, pl.rnd);
                        say(x, o.name() + ": " + r);
                        o.tell(p.getName() + " gives you a gene therapy: " + r, NamedTextColor.LIGHT_PURPLE);
                        tellGm(p.getName() + " → " + o.name() + ": " + r);
                    });
                }, x -> on(x, whoOf(o.entity())));
    }
}
