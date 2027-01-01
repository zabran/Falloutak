package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * WHAT SOMEBODY SAYS IN A QUEST, in his own words (Marek 12-30, of a quest's voice that was only told about: *"please, make it a real speach. It is seriously useless in any other way"*). The words stand in
 * the private {@code quests.json}: a step's {@code speech} (heard when it opens), a way's {@code speech} (the reply to it), a step's {@code answer} (when it is done, whichever way), the end's {@code speech}.
 * <ul>
 * <li>the whole party hears them in the chat, one line after another at a reader's pace ({@link #pause}); whoever pressed the button reads them on a page;</li>
 * <li>they are kept with the quest as they were said ({@link Quests.Kept#heard}): the journal's "What was said" reads any of them again, the GM's too, who may rather speak them himself;</li>
 * <li>a line may hang on what has been done before ({@code when}: "+mark" or "-mark", as a way's; "quest:+mark": how another one ended); one with nobody's name is what happens meanwhile.</li>
 * </ul>
 * Only for a voice the game itself plays (a machine, a radio); people are the GM's to play (12-04: *"Dialogs should not be scripted (except the generic ones)"*).
 */
final class Speech {
    private Speech() {}

    static final class Line { String who = "", says = "", when = ""; }

    /** What was said at one time, under the name it is found by. */
    static final class Said { String name = ""; List<Line> lines = new ArrayList<>(); }

    /** Runs a line later (a test: at once). */
    interface Later { void in(long ticks, Runnable r); }
    static Later later = (t, r) -> { if (Menus.pl != null && Menus.pl.isEnabled()) Menus.pl.getServer().getScheduler().runTaskLater(Menus.pl, r, t); };

    /** The lines that hold now. */
    static List<Line> now(Quests.Kept k, List<Line> all) {
        List<Line> l = new ArrayList<>();
        for (Line x : all) if (x.when.isEmpty() || (x.when.contains(":") ? Affairs.ended(x.when) : Affairs.passed(k, "+" + x.when.substring(1)) == x.when.startsWith("+"))) l.add(x);
        return l;
    }

    /** Till the next line: a second and one more for each twenty letters just heard [mine: a quick reader's pace]. */
    static long pause(Line l) { return Math.min(200, 20 + l.says.length()); }

    static Component text(Line l) {
        return l.who.isEmpty() ? Component.text(l.says, NamedTextColor.GRAY, TextDecoration.ITALIC)
                : Component.text(l.who + ": ", NamedTextColor.GOLD).append(Component.text("“" + l.says + "”", NamedTextColor.WHITE));
    }

    /** It is said: kept with the quest (the same name again replaces it). What holds now, empty when nobody says a word. */
    static List<Line> keep(Quests.Kept k, String name, List<Line> all) {
        List<Line> l = now(k, all);
        if (l.isEmpty()) return l;
        k.heard.removeIf(s -> s.name.equals(name));
        Said s = new Said();
        s.name = name;
        s.lines = l;
        k.heard.add(s);
        return l;
    }

    /** The party hears it, line after line, and then {@code after} (what the journal says of it). */
    static void aloud(Quests.Kept k, List<Line> lines, Runnable after) {
        long at = 1;
        for (Line l : lines) {
            later.in(at, () -> { for (Player q : hearers(k)) Log.send(q, text(l)); });
            at += pause(l);
        }
        if (lines.isEmpty()) after.run(); else later.in(at, after);
    }

    static Set<Player> hearers(Quests.Kept k) {
        Set<Player> s = new LinkedHashSet<>();
        if (Quests.shared(Quests.def(k))) { s.addAll(Bukkit.getOnlinePlayers()); return s; }
        Player o;
        try { o = Bukkit.getPlayer(java.util.UUID.fromString(k.owner)); } catch (IllegalArgumentException e) { o = null; }
        if (o != null) { s.addAll(Travel.party(o)); s.add(o); }
        return s;
    }

    /** After a button of the journal: what was just said to him, then back to the journal; nothing said, the journal at once. */
    static void after(FalloutakPlugin pl, Player p, Quests.Kept k) {
        Said s = k.fresh;
        k.fresh = null;
        if (s == null) Quests.page(pl, p, k); else page(p, s, x -> Quests.page(pl, x, k));
    }

    static void page(Player p, Said s, Consumer<Player> back) {
        List<Component> lines = new ArrayList<>();
        for (Line l : s.lines) lines.add(text(l));
        Menus.menu(p, s.name, lines, List.of(), back);
    }

    /** An open step's own words: a button of theirs in the journal. */
    static void listen(FalloutakPlugin pl, Quests.Kept k, String name, List<Ui.Btn> b) {
        for (Said s : k.heard) if (s.name.equals(name)) b.add(Menus.btn("Listen: " + name, "what " + (s.lines.stream().map(l -> l.who).filter(w -> !w.isEmpty()).findFirst().orElse("somebody")) + " says", x -> page(x, s, y -> Quests.page(pl, y, k))));
    }

    /** The journal's button: everything anybody said in this quest, the latest first. */
    static void button(FalloutakPlugin pl, Quests.Kept k, List<Ui.Btn> b) {
        if (k.heard.isEmpty()) return;
        b.add(Menus.btn("What was said (" + k.heard.size() + ")", "word for word, as you heard it", x -> {
            List<String> l = new ArrayList<>();
            for (Said s : k.heard) l.add(0, s.name);
            Menus.pick(x, "What was said", "The latest first.", l, i -> i, i -> "", (y, i) -> { for (Said s : List.copyOf(k.heard)) if (s.name.equals(i)) page(y, s, z -> Quests.page(pl, z, k)); }, y -> Quests.page(pl, y, k));
        }));
    }

    /** What is wrong with a quest's spoken lines. */
    static void errors(String where, List<Line> lines, Set<String> marks, List<String> out) {
        for (Line l : lines) {
            if (l.says.isBlank()) out.add(where + ": a line with no words");
            if (!l.when.isEmpty() && !l.when.contains(":") && !marks.contains("+" + l.when.substring(1))) out.add(where + ": nothing leaves the mark " + l.when);
        }
    }
}
