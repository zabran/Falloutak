package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.line;
import static cz.lollywood.falloutak.Menus.menu;
import static cz.lollywood.falloutak.Menus.say;
import static cz.lollywood.falloutak.Menus.tellGm;

/**
 * The captives' pages (TODO 14, {@link Captives}): every player action a button (Marek 11-28: *"make sure that all plugin player actions
 * can be done without using console"*). Actions → Captives: the watch, each captive, the guards set and relieved.
 */
final class CaptiveMenus {
    private CaptiveMenus() { }

    private static FalloutakPlugin pl() { return Menus.pl; }

    static void captives(Player p) {
        Population pop = pl().roster.pop;
        List<Population.Person> caps = Captives.of(pop);
        Captives.Watch w = Captives.watch(pop, pl().roster::statblock);
        double now = pop.worldHours;
        List<Component> lines = new ArrayList<>();
        int free = caps.size() - w.holds();
        lines.add(line(caps.size() + (caps.size() == 1 ? " captive" : " captives") + "; " + w.guards() + (w.guards() == 1 ? " guard" : " guards")
                + " on duty hold " + w.holds() + " (each 1 + Survival / 25)." + (free > 0 ? " " + free + " UNGUARDED: each may escape this week ("
                + (w.guards() == 0 ? "nobody watches them" : "his Sneak against the best guard's Survival " + Math.round(w.survival())) + ")." : ""),
                free > 0 ? NamedTextColor.RED : NamedTextColor.WHITE));
        lines.add(line("A slave works at " + Math.round(Captives.slaveShare(w.leadership()) * 100) + " % of his own skill (25 % + the best guard's Leadership "
                + Math.round(w.leadership()) + " / 4, at most all). The captives eat and drink with the base's people.", NamedTextColor.GRAY));
        List<Ui.Btn> b = new ArrayList<>();
        for (Population.Person c : caps) b.add(btn(c.name + (c.slave ? " · a slave" : ""), Captives.describe(c, now), x -> captive(x, c.name)));
        List<Population.Person> ms = Machines.of(pop);   // OPEN 22: the stopped robots taken whole
        if (!ms.isEmpty()) lines.add(line(ms.size() + (ms.size() == 1 ? " stopped machine waits" : " stopped machines wait") + " to be woken or stripped.", NamedTextColor.GRAY));
        for (Population.Person m : ms) b.add(btn(m.name + " · stopped", Machines.describe(m), x -> machine(x, m.name)));
        b.add(btn("Set a guard", "a group member on guard duty over the captives: he holds 1 + Survival / 25 of them, his group's Leadership sets the slaves' work", CaptiveMenus::guardPick));
        if (w.guards() > 0) b.add(btn("Relieve a guard", "one of the guards back to the base's work", CaptiveMenus::guardRelieve));
        menu(p, "Captives", lines, b, Menus::actions);
    }

    static void guardPick(Player p) {
        Population pop = pl().roster.pop;
        List<Ui.Btn> b = new ArrayList<>();
        for (Population.Person m : pop.people) {
            if (m.captive || m.group.isBlank() || Captives.guarding(m)) continue;
            Character sb = pl().roster.statblock(m.group);
            double sv = sb == null ? 0 : sb.skill("Survival");
            b.add(btn(m.name + " (" + m.group + ")", "now: " + m.activity + "; Survival " + Math.round(sv) + ": holds " + Captives.holds(sv) + " captives",
                    x -> { m.activity = Captives.GUARDING; pl().roster.save(); say(x, m.name + " stands guard over the captives."); captives(x); }));
        }
        menu(p, "Set a guard", List.of(line(b.isEmpty() ? "Nobody in the groups is free to guard." : "Who guards the captives?", NamedTextColor.GRAY)), b, CaptiveMenus::captives);
    }

    static void guardRelieve(Player p) {
        List<Ui.Btn> b = new ArrayList<>();
        for (Population.Person m : pl().roster.pop.people)
            if (Captives.guarding(m))
                b.add(btn(m.name + " (" + m.group + ")", "back to the base's work (idling until a job takes him)",
                        x -> { m.activity = "Idling"; pl().roster.save(); say(x, m.name + " leaves the guard."); captives(x); }));
        menu(p, "Relieve a guard", List.of(), b, CaptiveMenus::captives);
    }

    static void captive(Player p, String name) {
        Population pop = pl().roster.pop;
        Population.Person c = pop.person(name);
        if (c == null || !c.captive) { captives(p); return; }
        double now = pop.worldHours;
        Character pc = pl().character(p);
        List<Component> lines = new ArrayList<>();
        lines.add(line(Captives.describe(c, now), NamedTextColor.WHITE));
        List<Ui.Btn> b = new ArrayList<>();
        String why = Captives.notYet(c, now, pl().production.shortDay);
        int need = Captives.recruitNeed(c.loyalty);
        if (why == null) Bribe.button(pl(), p, "captive:" + name, "him", lines, b, x -> captive(x, name));
        if (why == null)
            b.add(btn("Talk him into joining", "your Rhetorics " + Math.round(pc.skill("Rhetorics")) + " against " + need + " (50 + 10 x his loyalty " + c.loyalty
                    + "): " + Try.odds(Math.round(pc.skill("Rhetorics")) + Achievements.recruitBonus(pc) + Bribe.held(pc, "captive:" + name), need) + "; a failed try waits a week", x -> talk(x, c)));
        else lines.add(line("Talk him round: not yet, " + why + ".", NamedTextColor.DARK_GRAY));
        String slavery = Society.law(pop, Joining.SLAVERY);   // the 232nd
        if (!c.slave && !slavery.equals(Joining.PERMITTED)) lines.add(line("Put him to work: your law on slavery (" + slavery + ") does not permit it.", NamedTextColor.DARK_GRAY));
        else b.add(btn(c.slave ? "Take him off work" : "Put him to work (a slave)", c.slave ? "bound again, idle"
                : "he works in the base as its people do, still guarded, at 25 % + the guard's Leadership / 4 % of his skill", x -> {
            c.slave = !c.slave;
            c.activity = c.slave ? "Idling" : "Bound";
            pl().roster.save();
            say(x, c.name + (c.slave ? " is put to work." : " is bound again."));
            captive(x, c.name);
        }));
        b.add(btn("Draw his blood (a bag)", "a Blood bag into the base's store (a quarter of his Blood, a week between bags); it harms him: his week before "
                + "talking starts again", x -> {
            String r = Captives.bleed(c, pop.worldHours);
            if (r != null) { say(x, "! " + r); captive(x, c.name); return; }
            Flesh.Piece bag = Flesh.piece("Medicine", "Blood bag", 1);
            pl().base.putThing(bag.type(), bag.tier(), bag.rarity(), bag.name(), 1);
            pl().roster.save();
            say(x, "You draw a bag of " + c.name + "'s blood" + (c.blood.isBlank() ? "" : " (" + c.blood + ")") + ": a Blood bag in the base's store.");
            captive(x, c.name);
        }));
        b.add(btn("Hand him over for ransom", "he goes back to his own; the GM settles what you get for him", x -> confirm(x, c,
                "Hand " + c.name + " over?", "ransomed: the GM settles the price", "handed over for ransom (the GM settles the price)")));
        String buyer = slavery.equals(Joining.FORBIDDEN) ? null : Joining.buyer();
        if (buyer == null) lines.add(line("Sell him as a slave: " + (slavery.equals(Joining.FORBIDDEN) ? "your law forbids it" : "nobody within two days' march who trades with you buys slaves") + ".", NamedTextColor.DARK_GRAY));
        else b.add(btn("Sell him as a slave (" + Barter.money(Joining.price()) + ")", "to " + Diplomacy.name(buyer) + "; those who forbid slavery hear of it", x -> confirm(x, c, "Sell " + c.name + "?",
                "sold to " + Diplomacy.name(buyer) + " for " + Barter.money(Joining.price()), "sold as a slave", () -> Joining.sold(x, buyer))));
        Raids.prisoner(pl(), p, c, b, x -> captive(x, c.name));   // 285
        b.add(btn("Set him free", "he walks away", x -> confirm(x, c, "Set " + c.name + " free?", "he walks away", "set free")));
        b.add(btn("Harvest him (he dies)", "every organ your Medicine reaches, in cold boxes; his blood, skin, sinew, bones and fat into the store" + (Flesh.lawful.getAsBoolean() ? ", his flesh too" : " (the law buries his flesh)") + "; blood group " + (c.blood.isBlank() ? "?" : c.blood),
                x -> confirm(x, c, "Harvest " + c.name + "?", "HE DIES: his organs into cold boxes, the rest of him into the store", "killed for what he is made of", () -> Flesh.harvest(pl(), x, c))));
        menu(p, "Captive " + c.name, lines, b, CaptiveMenus::captives);
    }

    /** OPEN 22: a stopped machine: woken (power, Engineering, Computer Science: sure at the need) into a group, or stripped. */
    static void machine(Player p, String name) {
        Population pop = pl().roster.pop;
        Population.Person m = pop.person(name);
        if (m == null || !m.machine) { captives(p); return; }
        Character pc = pl().character(p);
        int tier = Machines.tier(m.from), need = Machines.need(tier), n = Machines.salvage(Machines.mass(m.from), true);
        String why = Machines.cannotWake(power() > 0);
        List<Component> lines = new ArrayList<>();
        lines.add(line(Machines.describe(m) + ".", NamedTextColor.WHITE));
        if (why != null) lines.add(line("Waking it: " + why + ".", NamedTextColor.DARK_GRAY));
        List<Ui.Btn> b = new ArrayList<>();
        if (why == null)
            b.add(btn("Wake it (a battery from the store)", "your Engineering " + Math.round(pc.skill("Engineering")) + " mends it, your Computer Science "
                    + Math.round(pc.skill("Computer Science")) + " changes its order (each " + need + ": " + Try.odds(pc.skill("Engineering"), need) + ", " + Try.odds(pc.skill("Computer Science"), need) + "; failed, the battery is spent): a Basic Robot for a group, it needs power, not food",
                    x -> wakePick(x, m, need)));
        String hack = Hack.state(pop, m.from);   // TODO 230
        if (hack != null) lines.add(line(hack, NamedTextColor.GRAY));
        else b.add(btn("Write a hack for this very model", "your Computer Science " + Math.round(pc.skill("Computer Science")) + " against " + Hack.writeNeed(pop, m.from) + (Hack.adapts(pop, m.from) ? " (from the one for its sister model)" : "") + "; " + Txt.f(Hack.days(pop, m.from, pc)) + " days of evenings: "
                + "then anybody of you takes one over at once in a fight, whatever he knows of computers", x -> { say(x, Hack.write(pop, pl().character(x), m.from)); pl().roster.save(); machine(x, name); }));
        b.add(btn("Strip it for salvage", n + " " + Machines.salvageName(tier) + " (Salvage " + (tier >= 4 ? "IV" : "III") + " R2) into the store; it is gone", x -> {
            pl().base.putThing(Machines.SALVAGE, tier, Machines.RARITY, Machines.salvageName(tier), n);
            pop.people.remove(m);
            pl().roster.save();
            say(x, "You strip " + m.name + ": " + n + " " + Machines.salvageName(tier) + " in the base's store.");
            captives(x);
        }));
        menu(p, "Machine " + m.name, lines, b, CaptiveMenus::captives);
    }

    /** The power units in the store a waking may take (Power II or better). */
    private static int power() {
        int n = 0;
        for (int t = Machines.POWER_TIER; t <= 4; t++) n += pl().base.count("Power", t, 0);
        return n;
    }

    private static void wakePick(Player p, Population.Person m, int need) {
        List<Ui.Btn> b = new ArrayList<>();
        for (Population.Group g : pl().roster.pop.groups)
            b.add(btn(g.name, pl().roster.pop.members(g.name) + " people", x -> {
                boolean took = false;
                for (int t = Machines.POWER_TIER; t <= 4 && !took; t++) took = pl().base.takeUnits("Power", t, 0, 1) > 0;
                if (!took) { say(x, "! no power in the store (Power II or better)"); machine(x, m.name); return; }
                Character me = pl().character(x);
                Try.Roll e = Try.at(me, me.skill("Engineering"), need), cs = Try.at(me, me.skill("Computer Science"), need);
                if (!e.ok() || !cs.ok()) {
                    say(x, "! " + m.name + " does not wake" + (e.ok() ? "; it runs, and will not take the new order" + cs.text("Computer Science") : e.text("Engineering")) + ": the battery is spent.");
                    machine(x, m.name);
                    return;
                }
                Machines.wake(m, g.name);
                pl().roster.save();
                tellGm(x.getName() + " woke the stopped " + m.name + " (" + m.from + "): a Basic Robot of " + g.name);
                say(x, m.name + " wakes: a Basic Robot of " + g.name + " now (it needs power, not food). "
                        + pl().roster.award(x, need, "a machine mended (Engineering, difficulty " + need + ")") + " "
                        + pl().roster.award(x, need, "a machine's order changed (Computer Science, difficulty " + need + ")"));
                captives(x);
            }));
        menu(p, "Which group does " + m.name + " work for?", List.of(line("Its new order: that group's work.", NamedTextColor.GRAY)), b,
                x -> machine(x, m.name));
    }

    private static void talk(Player p, Population.Person c) {
        Character pc = pl().character(p);
        int need = Captives.recruitNeed(c.loyalty);
        long rh = Math.round(pc.skill("Rhetorics")) + Achievements.recruitBonus(pc) + Bribe.spend(pc, "captive:" + c.name);   // TODO 114: Twelve Villages
        Try.Roll roll = Feats.by(pc, () -> Captives.talk(c, rh, pl().roster.pop.worldHours));
        if (!roll.ok()) {
            pl().roster.save();
            say(p, "! " + c.name + " will not join you" + roll.text("Rhetorics") + ": try again in a week.");
            captive(p, c.name);
            return;
        }
        say(p, c.name + " agrees to join you" + roll.text("Rhetorics") + ". " + pl().roster.award(p, need, "a captive talked into joining (Rhetorics, difficulty " + need + ")"));
        joinPick(p, c);
    }

    private static void joinPick(Player p, Population.Person c) {
        List<Ui.Btn> b = new ArrayList<>();
        for (Population.Group g : pl().roster.pop.groups)
            b.add(btn(g.name, pl().roster.pop.members(g.name) + " people", x -> {
                Captives.join(c, g.name);
                Venereal.arrivals.accept(g, 1);   // the 187th
                pl().roster.save();
                tellGm(x.getName() + " talked " + c.name + " (" + c.from + ") into joining: now one of " + g.name);
                say(x, c.name + " is one of " + g.name + " now.");
                captives(x);
            }));
        menu(p, "Which group does " + c.name + " join?", List.of(line("He has agreed; he stays bound until he is placed.", NamedTextColor.GRAY)), b, CaptiveMenus::captives);
    }

    /** What a captive's fate is worth to his trade [mine, EXAMPLE]. */
    static final int FREED = 2, BUTCHERED = -10;

    private static void confirm(Player p, Population.Person c, String title, String what, String done) { confirm(p, c, title, what, done, null); }

    /** {@code act}: what is done to him first, and what came of it. */
    private static void confirm(Player p, Population.Person c, String title, String what, String done, java.util.function.Supplier<String> act) {
        List<Ui.Btn> b = new ArrayList<>();
        b.add(btn("Yes", what, x -> {
            String got = act == null ? "" : ": " + act.get();
            pl().roster.pop.people.remove(c);
            pl().roster.save();
            tellGm(x.getName() + ": the captive " + c.name + " (" + c.from + ") " + done + got);
            String job = c.from != null && c.from.startsWith("trader") ? "traders" : "fighters";   // TODO 53: his own trade hears of it
            String heard = done.equals("set free") ? Abroad.shadowDeed(job, FREED, "a captive set free", x.getName()) : done.startsWith("killed") ? Abroad.shadowDeed(job, BUTCHERED, "a captive cut up", x.getName()) : "";
            if (!heard.isEmpty()) say(x, heard + ".");
            if (done.startsWith("killed")) Laurels.avenged(pl().character(x), c.name + " (" + c.from + ")");
            say(x, c.name + ": " + done + got + ".");
            captives(x);
        }));
        menu(p, title, List.of(line(what, NamedTextColor.RED)), b, x -> captive(x, c.name));
    }
}
