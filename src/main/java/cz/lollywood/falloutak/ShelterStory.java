package cz.lollywood.falloutak;

import com.google.gson.Gson;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.line;

/**
 * TODO 288, THE SHELTER AS ONE QUEST (Lore `12-PROLOGUE` §6; Marek, the 270th: *"we can look back at all that happens in the shelter as a
 * single quest"*; the 279th, 2027-01-01: *"I agree with the journal."*): one journal in five chapters, written from what everybody in the
 * shelter hears, and a page that closes it when the door opens. What of it goes on outside (the 279th):
 * <ul>
 *   <li><b>the people</b>: nothing starts anew: *"the group management and whole faction system should be opened before opening the door, so
 *   after that, it just continues"*: the door waits for a leader of theirs ({@link #ready}); who lived is who there is (*"How many lived affects
 *   how many people you have in a faction"*), nobody outside asks;</li>
 *   <li><b>the coach</b>: *"unless resolved in good way, he could emigrate and turn against them"*: with a place among them (the Speaker's
 *   office, a peace made: {@link ShelterPeople#peace}) he stays; without one he goes the first night, to those nearby who would come for the
 *   base, and tells them all about it ({@link Held}'s rule of one who talked); a side quest begins ({@link ShelterPeople#GONE});</li>
 *   <li><b>the shelter's AI</b>: its part in the prologue is over; what the base makes of it later is not built yet (TODO 295).</li>
 * </ul>
 * The texts mine, EXAMPLE.
 */
final class ShelterStory {
    private ShelterStory() {}

    /** The chapters, in their order. */
    static final int STAIRS = 0, LEADS = 1, DOORS = 2, INSIDE = 3, DOOR = 4;
    static final List<String> CHAPTERS = List.of("Down the stairs", "Who leads", "The locked doors", "Living inside", "The door");
    /** A chapter's page shows its last lines; the whole year keeps at most so many. */
    static final int SHOWN = 16, MOST = 600;

    /** One thing that happened: the shelter's day, the chapter, what everybody heard. */
    static final class Entry {
        long day;
        int chapter;
        String text = "";
    }

    static final class State {
        List<Entry> entries = new ArrayList<>();
        /** What went wrong and was met, and how often it did harm unmet; who came down, who died. */
        int met, unmet, came, dead;
        /** The closing page (empty while the year runs) and the day the door opened. */
        List<String> end = new ArrayList<>();
        long ended;
        /** The coach who went the first night: his name, and who he told about the base ("" nobody in reach). */
        String gone = "", told = "";
    }

    static State st = new State();
    static Path file;

    static void load(Path folder) {
        file = folder.resolve("shelter-story.json");
        st = new State();
        if (!Files.isRegularFile(file)) return;
        try { State s = new Gson().fromJson(Store.readText(file), State.class); if (s != null) st = s; } catch (Exception e) { /* a broken file: an empty journal */ }
    }

    static void save() { if (file != null) Store.save(file, new Gson().toJsonTree(st).getAsJsonObject()); }

    static void reset() { st = new State(); save(); }

    // ------------------------------------------------------------------ the writing
    /** A line of it, while the year runs; "* " and the GM's own lines as {@link FalloutakPlugin#tellShelter} has them: only what everybody hears. */
    static void write(FalloutakPlugin pl, int chapter, List<String> lines) {
        if (!pl.production.prologue) return;
        for (String s : lines) if (s.startsWith("* ") && !s.startsWith("* New")) add(Prologue.day(pl), chapter, s.substring(2));
        save();
    }

    static void write(FalloutakPlugin pl, int chapter, String line) { write(pl, chapter, List.of("* " + line)); }

    private static void add(long day, int chapter, String text) {
        if (st.entries.size() >= MOST) return;
        Entry e = new Entry();
        e.day = day;
        e.chapter = chapter;
        e.text = text;
        st.entries.add(e);
        if (text.contains(", unmet: ")) st.unmet++;
        if (text.endsWith(" met it.")) st.met++;
    }

    // ------------------------------------------------------------------ the chapters
    /** A chapter is behind them. */
    static boolean done(FalloutakPlugin pl, int chapter) {
        if (!pl.production.prologue) return true;
        return switch (chapter) {
            case STAIRS -> ShelterPeople.st.met || !ShelterPeople.st.on;
            case LEADS -> ShelterPeople.obeyed(pl);
            case DOORS -> ShelterAi.in(ShelterAi.MAINTENANCE);
            default -> false;
        };
    }

    /** What it is about now, in a line. */
    static String now(FalloutakPlugin pl, int chapter) {
        Production p = pl.production;
        long day = Prologue.day(pl);
        return switch (chapter) {
            case STAIRS -> done(pl, chapter) ? "You came down with what you could carry, and found out who the others are."
                    : "Everybody makes a character, grabs a haul and creates a group. Each group has a trouble of its own.";
            case LEADS -> done(pl, chapter) ? pl.roster.pop.leader + (pl.roster.pop.leader.isEmpty() ? "You lead" : " leads") + ": the groups, the offices and the laws are yours, and stay yours when the door opens."
                    : pl.roster.pop.leader.isEmpty() ? "Nobody leads. People follow whoever talks the most, until somebody does more for them." : pl.roster.pop.leader + " leads, none of you. Nobody opens the door behind somebody who is not one of you.";
            case DOORS -> ShelterAi.st.in.size() + " of the network's " + ShelterAi.ACCOUNTS.size() + " accounts are yours"
                    + (done(pl, chapter) ? ": everything the machine holds." : ". The doors inside hang on them, and so does the outer one before the year is over.");
            case INSIDE -> "Day " + day + " of " + ShelterAi.YEAR + ". The food lasts " + Math.round(ShelterYear.days(pl.shelterWorld())) + " days, the worst room is " + worst(p) + ". Something goes wrong every month or so: "
                    + st.met + " met" + (st.unmet > 0 ? ", " + st.unmet + " times it did its worst" : "") + (ShelterYear.st.open.isEmpty() ? "." : "; " + ShelterYear.st.open.size() + " waiting now.");
            default -> {
                List<String> l = ready(pl);
                yield l.isEmpty() ? "Nothing keeps you in but you." : "Still in the way: " + String.join("; ", l) + ".";
            }
        };
    }

    private static String worst(Production p) {
        Production.Building w = null;
        for (Production.Building b : p.buildings) if (!b.site && (w == null || b.condition < w.condition)) w = b;
        return w == null ? "none" : w.name + " at " + Production.pct(w.condition) + " %";
    }

    /** What still keeps them in: the bolts, the rubble, and that none of them leads (the 279th: the faction is theirs before the door opens). */
    static List<String> ready(FalloutakPlugin pl) {
        List<String> l = new ArrayList<>(ShelterAi.bars(pl.production));
        double left = pl.production.rubble, logs = Math.ceil(left / Production.DIG.way_run) * Production.DIG.way_run * 10;
        if (left > 0 && pl.base.count("Wood", 1, 0) < logs) l.add("the digging wants " + Math.round(logs) + " kg of timber for props, and the store has " + pl.base.count("Wood", 1, 0) + (pl.production.space("storeroom") != null && !pl.production.space("storeroom").locked.isEmpty() ? " (the store room is locked)" : ""));
        if (!ShelterPeople.obeyed(pl)) l.add("none of you leads the shelter, and the people go out behind a leader of theirs (Who leads)");
        return l;
    }

    // ------------------------------------------------------------------ the end
    /** The door opens: the closing page out of what there is, before the year's own parts are put away. {@code now}: who is there as it opens; {@code coach}: what became of him ("" none). */
    static List<String> close(FalloutakPlugin pl, int now, String coach) {
        int day = Prologue.day(pl), dead = Math.max(st.dead, st.came - now), born = Math.max(0, now - st.came + dead);
        List<String> l = new ArrayList<>();
        l.add("Day " + day + ". The door of the shelter under Jihlava is open" + (day > ShelterAi.YEAR ? ", the regulation's year behind you." : ", " + (ShelterAi.YEAR + 1 - day) + " days before the regulation's year ends."));
        l.add(st.came > 0 ? st.came + " came down with you. " + (dead == 0 ? "Nobody died" : dead + " died") + (born > 0 ? ", " + born + (born == 1 ? " was" : " were") + " born or taken in" : "") + ": " + now + " go out." : now + " people go out with you.");
        String lead = pl.roster.pop.leader;
        l.add((lead.isEmpty() ? "Nobody leads them." : lead + " leads them.") + " The groups, their moods, the offices and the laws go on as they are.");
        if (!coach.isEmpty()) l.add(coach);
        if (ShelterPeople.st.on || st.met + st.unmet > 0) l.add("What went wrong inside: " + st.met + " times you met it, " + st.unmet + " times it did its worst.");
        l.add(ShelterAi.NAME + ": \"" + (day > ShelterAi.YEAR ? "The regulation's year is over. Thank you for your cooperation." : "The door was opened against the regulation. It has been written down.") + "\" It has nobody left to order about.");
        l.add("The store holds food for " + Math.round(ShelterYear.days(pl.shelterWorld())) + " days.");
        st.end = l;
        st.ended = day;
        save();
        return l;
    }

    // ------------------------------------------------------------------ the pages
    static void button(FalloutakPlugin pl, List<Ui.Btn> b) {
        if (!pl.production.prologue) return;
        int n = 0;
        for (int i = 0; i < CHAPTERS.size(); i++) if (done(pl, i)) n++;
        b.add(btn("The journal (" + n + " of " + CHAPTERS.size() + ")", "the shelter's year as one story: what is behind you, what is open, what happened on which day", x -> page(pl, x)));
    }

    /** The journal kept: among the base's books once the door is open. */
    static void kept(FalloutakPlugin pl, List<Ui.Btn> b) {
        if (!pl.production.prologue && !st.end.isEmpty()) b.add(btn("The shelter's journal", "the year under Jihlava, " + st.ended + " days: how it ended and what happened", x -> page(pl, x)));
    }

    private static void back(FalloutakPlugin pl, Player p) { if (pl.production.prologue) Prologue.menu(pl, p); else Hauls.library(p); }

    static void page(FalloutakPlugin pl, Player p) {
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        boolean runs = pl.production.prologue;
        if (!runs) for (String s : st.end) lines.add(line(s, lines.isEmpty() ? NamedTextColor.GOLD : NamedTextColor.WHITE));
        else lines.add(line("The shelter under Jihlava, day " + Prologue.day(pl) + ".", NamedTextColor.GOLD));
        for (int i = 0; i < CHAPTERS.size(); i++) {
            int c = i;
            boolean done = done(pl, i);
            long n = st.entries.stream().filter(e -> e.chapter == c).count();
            if (runs) lines.add(line((done ? "[done] " : "[open] ") + (i + 1) + ". " + CHAPTERS.get(i) + ": " + now(pl, i), done ? NamedTextColor.GRAY : NamedTextColor.WHITE));
            b.add(btn((i + 1) + ". " + CHAPTERS.get(i) + (n > 0 ? " (" + n + ")" : ""), n == 0 ? "nothing written yet" : "what happened, by the day", x -> chapter(pl, x, c)));
        }
        Menus.menu(p, "The shelter's journal", lines, b, x -> back(pl, x));
    }

    static void chapter(FalloutakPlugin pl, Player p, int chapter) {
        List<Entry> all = st.entries.stream().filter(e -> e.chapter == chapter).toList();
        List<Component> lines = new ArrayList<>();
        if (pl.production.prologue) lines.add(line(now(pl, chapter), NamedTextColor.GOLD));
        if (all.isEmpty()) lines.add(line("Nothing written yet.", NamedTextColor.GRAY));
        if (all.size() > SHOWN) lines.add(line("... " + (all.size() - SHOWN) + " earlier", NamedTextColor.GRAY));
        for (Entry e : all.subList(Math.max(0, all.size() - SHOWN), all.size())) lines.add(line("Day " + e.day + ": " + e.text, NamedTextColor.WHITE));
        Menus.menu(p, (chapter + 1) + ". " + CHAPTERS.get(chapter), lines, List.of(), x -> page(pl, x));
    }

    /** The closing page to everybody online. */
    static void show(FalloutakPlugin pl) { for (Player p : Bukkit.getOnlinePlayers()) page(pl, p); }
}
