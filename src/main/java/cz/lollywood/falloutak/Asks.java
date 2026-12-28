package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * WHAT WAITS FOR THE GM (the 236th, 12-28: *"button that notifies me that I must answer it"*; *"lets him write what change he want and we will resolve it next time"*; *"it also reminds me to
 * penalize it later in some way"*): the wishes, the questions and the debts of the achievements, one list in the GM's menu, kept with the sessions until he answers or strikes them. An answer
 * reaches the player at once, or when he next comes.
 */
final class Asks {
    private Asks() {}

    /** One thing that waits: who asked, by which achievement, what; the GM's answer; {@code done}: off the GM's list (an answer not yet heard stays till he comes). */
    static final class Ask {
        int id, session;
        String uuid = "", player = "", character = "", what = "", text = "", answer = "";
        boolean done;
    }

    static List<Ask> all() { return Achievements.sessions.asks; }

    static List<Ask> open() { return all().stream().filter(a -> !a.done).toList(); }

    static Ask add(Player p, Character c, String what, String text) {
        Ask a = new Ask();
        a.id = ++Achievements.sessions.askNext;
        a.session = Achievements.sessions.count;
        if (p != null) { a.uuid = p.getUniqueId().toString(); a.player = p.getName(); }
        a.character = c.name;
        a.what = what;
        a.text = text;
        all().add(a);
        keep();
        Menus.tellGm("WAITS FOR YOU: " + a.what + " (" + a.character + "): " + a.text + " [the GM menu: What waits for you]");
        return a;
    }

    private static void keep() { if (Menus.pl != null) Achievements.saveSessions(Menus.pl); }

    /** The GM's word: "" only strikes it off. */
    static void answer(Ask a, String text) {
        a.done = true;
        a.answer = text == null ? "" : text.strip();
        if (a.answer.isEmpty()) all().remove(a);
        else { Player p = a.uuid.isEmpty() ? null : Bukkit.getPlayer(UUID.fromString(a.uuid)); if (p != null) deliver(p); }
        keep();
    }

    /** The answers he has not heard. */
    static void deliver(Player p) {
        List<Ask> l = all().stream().filter(a -> a.done && a.uuid.equals(p.getUniqueId().toString())).toList();
        for (Ask a : l) Log.send(p, Component.text("The GM answers " + a.what + " (“" + a.text + "”): " + a.answer, NamedTextColor.GOLD));
        if (all().removeAll(l)) keep();
    }

    // ------------------------------------------------------------------ the GM's page
    static void page(Player g) {
        if (!g.hasPermission("falloutak.gm")) return;
        List<Ask> l = open();
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        lines.add(Menus.line(l.isEmpty() ? "Nothing waits for you." : l.size() + " waiting, the oldest first.", NamedTextColor.GOLD));
        for (Ask a : l) {
            lines.add(Menus.line(a.id + ". " + a.what + " · " + a.character + (a.player.isEmpty() ? "" : " (" + a.player + ")") + ", session " + a.session + ": " + a.text, NamedTextColor.WHITE));
            b.add(Menus.btn(a.id + ". " + a.what + ", " + a.character, a.text, x -> one(x, a)));
        }
        Menus.menu(g, "What waits for you", lines, b, Menus::gm);
    }

    static void one(Player g, Ask a) {
        List<Ui.Btn> b = new ArrayList<>();
        b.add(Menus.form("Send the answer", "he reads it now, or when he next comes", (v, x) -> { answer(a, v.getText("a")); page(x); }));
        b.add(Menus.btn("Done, no answer", "off the list", x -> { answer(a, ""); page(x); }));
        b.add(Menus.btn("Change what has happened", "the fight's last rolls, his turn, the whole fight back", Tape::page));
        Menus.menu(g, a.what + ": " + a.character, List.of(Menus.line(a.text, NamedTextColor.GOLD)), List.of(Ui.In.text("a", Component.text("Your answer")).maxLength(200).build()), b, Asks::page, 2);
    }
}
