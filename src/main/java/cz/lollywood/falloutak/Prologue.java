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
 * what each does, its condition and crew, the plaques, the AI's notices) and the last-minute haul; the vitamin C and its rationing are
 * {@link Vitamins}' (TODO 2: only in the shelter prologue). The year's events are {@link ShelterYear}'s (TODO 120), the AI, its hacking and the door
 * {@link ShelterAi}'s (TODO 119), the people and who leads them {@link ShelterPeople}'s (TODO 118).
 */
final class Prologue {
    private Prologue() {}

    /** The „Financováno z fondů EU“ plaques (Marek 12-11) and where they hang [the places mine]. */
    static final String PLAQUES = "„Financováno z fondů EU“ on the door, the reactor, the water filtration and the food store";

    static boolean running(Production p) { return p.prologue; }

    /** The shelter's day (1 on the first), or 0 when the prologue is not running. */
    static int day(FalloutakPlugin pl) {
        Production p = pl.production;
        if (!p.prologue) return 0;
        return 1 + (int) Math.floor(Math.max(0, pl.roster.pop.worldHours - p.prologueStart) / 24);
    }

    /** The GM starts it with his own groups and leader. */
    static String start(FalloutakPlugin pl) { return start(pl, false); }

    /** The GM starts it: the twelve rooms, the first day; {@code gathering}: the groups choose who leads them, the coach among them (TODO 118). */
    static String start(FalloutakPlugin pl, boolean gathering) {
        Production p = pl.production;
        if (p.prologue) return "! the prologue runs already (day " + day(pl) + ")";
        int rooms = p.shelter();
        Vitamins.State was = p.vit;   // TODO 2: a fresh start, the bottles that are there
        p.vit = new Vitamins.State();
        p.vit.tablets = was.tablets;
        int stores = p.stockShelter(pl.base, gathering);   // the 144th: the base package's 200 t of food; the potatoes and tablets come with each group
        if (!p.vit.perHead && p.vit.tablets == 0) Vitamins.box(p, pl.base, true);
        p.prologue = true;
        p.prologueStart = pl.roster.pop.worldHours;
        Calendar.set((long) Math.floor(p.prologueStart / 24), Calendar.DAY_D);   // question 228: day D, 15 May 2046
        Travel.save();
        p.rubble = Production.DIG.way;            // TODO 119: day D brought the stairwell's top down
        p.lockDoors(true);                        // *"at the start, only some of the doors are unlocked"* (the 192nd)
        ShelterAi.reset();
        ShelterAi.save();
        BaseAi.reset();   // TODO 295: the regulation again
        BaseAi.save();
        ShelterYear.reset(pl.shelterWorld());   // TODO 120
        ShelterYear.save();
        ShelterStory.reset();   // TODO 288
        Lessons.reset();   // TODO 301
        Quests.fresh();   // the 283rd
        ShelterPeople.start(pl, gathering);   // TODO 118
        ShelterStory.save();
        ShelterPeople.save();
        pl.roster.save();
        p.save();
        return "The prologue starts: day D in the shelter under Jihlava" + (rooms > 0 ? " (" + rooms + " rooms put in place)" : "")
                + (stores > 0 ? " (the base package's 200 t of food in the store)" : "")
                + ". Everyone: make your character, then grab your last-minute haul" + (gathering ? ", then create your group. The shelter's page always says what comes next" : "") + ".";
    }

    /** The door opens (the players': {@link ShelterAi#agree}), or the GM ends it. */
    static String stop(FalloutakPlugin pl) {
        Production p = pl.production;
        if (!p.prologue) return "! the prologue is not running";
        int d = day(pl), people = pl.roster.pop.total();
        Quests.opened(pl);   // the 285th
        ShelterStory.close(pl, people, ShelterPeople.fate(pl));   // TODO 288: the closing page, out of what there is
        p.prologue = false;
        Lessons.opened(pl);   // TODO 301
        Vitamins.box(p, pl.base, false);
        p.ground();   // THE 188th: the door is open, the base has its grounds outside
        p.rubble = 0;
        for (Production.Space s : p.spaces) if (!s.locked.isEmpty()) p.unlock(s, pl.base);   // every door inside, and what lay behind it
        ShelterPeople.end(pl);
        pl.roster.save();
        ShelterAi.reset();
        ShelterAi.save();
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
        for (String n : ShelterAi.notices(pl)) l.add("Notice: " + n);
        return l;
    }

    /** The player's shelter page. */
    static void menu(FalloutakPlugin pl, Player p) {
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        for (String s : page(pl)) lines.add(line(s, s.startsWith("Day ") ? NamedTextColor.GOLD : s.startsWith("Notice") ? NamedTextColor.AQUA : NamedTextColor.GRAY));
        ShelterStory.button(pl, b);   // TODO 288
        Quests.shelter(pl);
        Quests.shelterButtons(pl, b);   // the 283rd
        Lessons.inside(pl, p, lines, b);   // TODO 301: under who leads
        ShelterPeople.buttons(pl, p, lines, b);   // TODO 118
        ShelterYear.buttons(pl, p, lines, b);   // TODO 120
        b.add(btn("The food store", "what there is to eat, how long it lasts and what is missing", x -> Vitamins.page(pl, x)));   // TODO 2
        ShelterAi.buttons(pl, b);                // TODO 119
        BaseAi.button(pl, b);                    // TODO 295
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
                + "none in the first 14), the network, its AI and the door the players open (§4).", NamedTextColor.GRAY));
        if (!on) b.add(btn("Start the prologue (day D)", "the shelter's rooms, its people, its first day; everyone is told to make a character and grab a haul", y -> Menus.ask(y, "Day D",
                "Everyone in the shelter is in a group: each player creates one, ten people. They obey nobody until they choose who leads, on day " + (ShelterPeople.GATHER + 1) + " at the latest, and the pages open one by one. Without the gathering you run the groups your own way and every page is open.",
                List.of(Ui.In.bool("g", Component.text("The gathering and the coach")).initial(true).build()), Menus.form("Start", "", (v, x) -> {
            String r = start(pl, Boolean.TRUE.equals(v.getBoolean("g")));
            say(x, r);
            if (!r.startsWith("!")) {
                tellGm("prologue: " + r);
                for (Player o : Bukkit.getOnlinePlayers()) if (!o.equals(x)) Log.send(o, Component.text(r, NamedTextColor.GOLD));
            }
            gmMenu(pl, x);
        }), x -> gmMenu(pl, x))));
        if (on) ShelterPeople.gmButtons(pl, lines, b);
        if (on) ShelterYear.gmButtons(pl, g, lines, b);
        if (on) Vitamins.gmButtons(pl, lines, b);
        if (on) ShelterAi.gmButtons(pl, lines, b);
        if (on) b.add(btn("End the prologue", "the GM's: the shelter's days stop counting, the door stands open (the players open it themselves on The way out)", x -> { say(x, stop(pl)); ShelterStory.show(pl); gmMenu(pl, x); }));
        Menus.menu(g, "The prologue", lines, b, Menus::gm);
    }
}
