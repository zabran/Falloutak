package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.line;
import static cz.lollywood.falloutak.Menus.say;
import static cz.lollywood.falloutak.Menus.tellGm;

/**
 * TODO 105, THE PROLOGUE: the shelter year (`12-PROLOGUE`; Marek 12-13, 30th: *"First players create their characters and select the
 * "last-minute-things". Then there will be mostly RP part where they look into the shelter itself to get to understand it (few
 * minutes)."*; *"we may do the start here and then postpone it to after society+hacking part"*). THE START [mine, EXAMPLE]: the GM's
 * switch puts the shelter's twelve rooms in place and counts its days; while it runs, every player has the shelter page (the rooms,
 * what each does, its condition and crew, the plaques, the AI's notices) and the last-minute haul; scurvy counts only then (TODO 2:
 * *vitamin C only in the shelter prologue*). The leadership (the society system), the AI (hacking), the year's events and the door
 * come later (`TODO.md` 118-120).
 */
final class Prologue {
    private Prologue() {}

    /** The „Financováno z fondů EU“ plaques (Marek 12-11) and where they hang [the places mine]. */
    static final String PLAQUES = "„Financováno z fondů EU“ on the door, the reactor, the water filtration and the food store";

    /** The shelter AI's notices until its system is built (`TODO.md` 119) [mine]. */
    static final List<String> NOTICES = List.of("Rations are issued by the shelter's management system, by the regulation.",
            "The door opens by the regulation's schedule; it is locked until then.",
            "Report every fault to the maintenance workshop.");

    static boolean running(Production p) { return p.prologue; }

    /** The shelter's day (1 on the first), or 0 when the prologue is not running. */
    static int day(FalloutakPlugin pl) {
        Production p = pl.production;
        if (!p.prologue) return 0;
        return 1 + (int) Math.floor(Math.max(0, pl.roster.pop.worldHours - p.prologueStart) / 24);
    }

    /** The GM starts it: the twelve rooms, the first day. */
    static String start(FalloutakPlugin pl) {
        Production p = pl.production;
        if (p.prologue) return "! the prologue runs already (day " + day(pl) + ")";
        int rooms = p.shelter();
        int stores = p.stockShelter(pl.base);   // the 144th: the base package's 200 t of food
        p.prologue = true;
        p.prologueStart = pl.roster.pop.worldHours;
        ShelterYear.reset(pl.shelterWorld());   // TODO 120
        ShelterYear.save();
        p.save();
        return "The prologue starts: day D in the shelter under Jihlava" + (rooms > 0 ? " (" + rooms + " rooms put in place)" : "")
                + (stores > 0 ? " (the base package's 200 t of food and the vitamin C tablets in the store)" : "")
                + ". Everyone: make your character, then grab your last-minute haul.";
    }

    /** The GM ends it (the door is the players' later: `TODO.md` 119). */
    static String stop(FalloutakPlugin pl) {
        Production p = pl.production;
        if (!p.prologue) return "! the prologue is not running";
        int d = day(pl);
        p.prologue = false;
        p.ground();   // THE 188th: the door is open, the base has its grounds outside
        ShelterYear.reset(pl.shelterWorld());
        ShelterYear.save();
        p.save();
        return "The prologue ends after " + d + " day" + (d == 1 ? "" : "s") + " in the shelter.";
    }

    /** What the shelter page lists: its day, each of the twelve rooms, the plaques, the AI's notices. */
    static List<String> page(FalloutakPlugin pl) {
        Production p = pl.production;
        List<String> l = new ArrayList<>();
        l.add("Day " + day(pl) + " in the shelter under Jihlava; " + pl.roster.pop.total() + " people besides you.");
        for (Production.Room r : Production.SHELTER) {
            Production.Building b = null;
            for (Production.Building x : p.buildings) if (x.name.equals(r.name)) b = x;
            Production.Kind k = Production.KINDS.get(r.kind);
            String makes = k == null || k.makes.isBlank() ? "" : ": " + k.makes;
            l.add(r.name + makes + (b == null ? " (not there)" : ", condition " + Production.pct(b.condition) + " %"));
        }
        l.add("The plaques: " + PLAQUES + ".");
        for (String n : NOTICES) l.add("Notice: " + n);
        return l;
    }

    /** The player's shelter page. */
    static void menu(FalloutakPlugin pl, Player p) {
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        for (String s : page(pl)) lines.add(line(s, s.startsWith("Day ") ? NamedTextColor.GOLD : s.startsWith("Notice") ? NamedTextColor.AQUA : NamedTextColor.GRAY));
        ShelterYear.buttons(pl, p, lines, b);   // TODO 120
        if (!pl.production.hauls.containsKey(p.getUniqueId().toString()))
            b.add(btn("The last-minute haul", "day D: grab ONE haul for the base on the way down into the shelter (once)", Hauls::page));
        b.add(btn("Production", "the rooms' jobs, crews, upkeep and repairs", Works::main));
        Menus.menu(p, "The shelter", lines, b, Menus::actions);
    }

    /** The GM's button. */
    static void gmMenu(FalloutakPlugin pl, Player g) {
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        boolean on = pl.production.prologue;
        lines.add(line(on ? "The prologue runs: day " + day(pl) + " in the shelter." : "The prologue is not running.", NamedTextColor.GOLD));
        lines.add(line("Its start (12-PROLOGUE §2): the twelve rooms, the shelter's days (scurvy counts only then), the year's events (§5: one day in 30, "
                + "none in the first 14); the AI and the door come later.", NamedTextColor.GRAY));
        if (!on) b.add(btn("Start the prologue (day D)", "the shelter's rooms, its first day; everyone is told to make a character and grab a haul", x -> {
            String r = start(pl);
            say(x, r);
            if (!r.startsWith("!")) {
                tellGm("prologue: " + r);
                for (Player o : Bukkit.getOnlinePlayers()) if (!o.equals(x)) o.sendMessage(Component.text(r, NamedTextColor.GOLD));
            }
            gmMenu(pl, x);
        }));
        if (on) ShelterYear.gmButtons(pl, g, lines, b);
        if (on) b.add(btn("End the prologue", "the GM's: the shelter's days stop counting (the players' door comes with TODO 119)", x -> { say(x, stop(pl)); gmMenu(pl, x); }));
        Menus.menu(g, "The prologue", lines, b, Menus::gm);
    }
}
