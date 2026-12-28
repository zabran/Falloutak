package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * A FIRST LOVE, A HAPPY ENDING AND WHAT THE NEXT ONE KEEPS (the 236th, 12-28: a *"button to remove current character"* and, when the next is made, *"a new menu to pick the gift"*); whom he courts:
 * {@link Dears}.
 * <ul>
 * <li><b>True Happy End's love</b>: the first one he has a good evening with is his love; with her +10 to talk (his button, five minutes) and in the evenings, with anybody else −10 as long as she
 * lives;</li>
 * <li><b>An heir</b>: a character who goes to his happy ending leaves the next one a gift; one who died leaves him one thing (One More Restart), and the GM is reminded of the price: one perk, or
 * the points of one skill.</li>
 * </ul>
 * [the numbers mine, EXAMPLE]
 */
final class Hearts {
    private Hearts() {}

    static final int LOOKS = 5, LOVE = 10, SWEET_MIN = 5;

    // ------------------------------------------------------------------ the love
    /** Till when his words are sweeter: +10 with his love. */
    static int sweet(Character c) { return c.sweet > System.currentTimeMillis() ? LOVE : 0; }

    /** True Happy End's buttons: his love's name, a sweet word; the happy ending. */
    static void buttons(FalloutakPlugin pl, Character c, Achievements.Fx f, Runnable reopen, List<Ui.Btn> b) {
        if (!c.love.isEmpty() && !c.widowed) {
            if (sweet(c) == 0) b.add(Laurels.btn("With " + c.love + ": +" + LOVE, "your first love stands before you: +" + LOVE + " Rhetorics for " + SWEET_MIN + " minutes", c, f, reopen, () -> { c.sweet = System.currentTimeMillis() + SWEET_MIN * 60_000L; return "+" + LOVE + " Rhetorics with " + c.love + " for " + SWEET_MIN + " minutes"; }));
        }
        if (!c.widowed) b.add(Menus.btn(c.love.isEmpty() ? "My first love is..." : "My love's name", "who it is: a name", x -> Menus.ask(x, f.name(), "Your first love: +" + LOVE + " with them, −" + LOVE + " to charm anybody else as long as they live.",
                List.of(Ui.In.text("n", Component.text("The name")).initial(c.love).maxLength(40).build()), Menus.form("So it is", "", (v, y) -> { String n = v.getText("n"); if (n != null && !n.isBlank()) { Dears.Dear d = c.dears.stream().filter(k -> Dears.loves(c, k)).findFirst().orElse(null); if (d != null) Dears.rename(c, d, n.strip()); else c.love = n.strip(); Menus.tellGm(c.name + "'s first love: " + c.love); } reopen.run(); }), y -> reopen.run())));
        b.add(Menus.btn("A happy ending for " + c.name, "he leaves for good, of his own accord; you make a new character, and he brings a gift from this one", x -> Menus.menu(x, "A happy ending?", List.of(
                Menus.line(c.name + " goes away and lives happily. It stays so: nobody brings him back.", NamedTextColor.GOLD), Menus.line("You make a new character now; at the end you pick his gift.", NamedTextColor.WHITE)),
                List.of(Menus.btn("Yes: he goes, and he is happy", "", y -> retire(pl, y, c))), y -> reopen.run())));
    }

    /** She is dead: nobody is jealous any more. */
    static void widow(Character c) {
        Menus.tellGm(c.name + "'s first love (" + c.love + ") is dead.");
        c.love = "the late " + c.love;
        c.loveOf = "";
        c.widowed = true;
    }

    static void retire(FalloutakPlugin pl, Player p, Character c) {
        if (pl.battle.inBattle(p)) { Menus.say(p, "! not in the middle of a fight"); return; }
        c.retired = true;
        pl.save(p.getUniqueId());
        for (Player q : org.bukkit.Bukkit.getOnlinePlayers()) Log.send(q, Component.text(c.name + " takes his things" + (c.love.isEmpty() ? "" : " and " + c.love) + " and goes. He has found his happy ending.", NamedTextColor.GOLD));
        Menus.startCreation(p, c);
    }

    // ------------------------------------------------------------------ the heir
    /** What stays the player's when he goes on as somebody else, by whichever form. */
    static void carry(Character old, Character c) {
        if (old == null || old == c) return;
        c.person = old.person;
        c.deathSpellAt = old.deathSpellAt;
        c.diedOnce |= old.diedOnce;
        c.xpFrozenUntil = old.xpFrozenUntil;
        c.sessionXp.putAll(old.sessionXp);
        Achievements.sync(c);
    }

    /** Which of the two brings something along: "true-happy-end", "one-more-restart" or "". */
    static String brings(Character old, Character c) {
        if (old == null) return "";
        if (old.retired && Laurels.has(c, "true-happy-end")) return "true-happy-end";
        Achievements.Fx f = Achievements.find(c, "one-more-restart");
        return old.dead && f != null && Laurels.spent(c, f).isEmpty() ? f.id() : "";
    }

    /** The menu at the end of the next character's making; {@code then} opens what follows. */
    static void heir(FalloutakPlugin pl, Player p, Character old, Character c, Consumer<Player> then) {
        String by = brings(old, c);
        if (by.isEmpty()) { then.accept(p); return; }
        boolean happy = by.equals("true-happy-end");
        List<Ui.Btn> b = new ArrayList<>();
        for (Character.Feat k : old.perks) if (!c.hasPerk(k.name())) b.add(Menus.btn("The perk " + k.name(), k.text() == null ? "" : k.text(), x -> given(pl, x, old, c, by, perk(c, old, k), then)));
        for (int i = 0; i < Rules.SKILLS.size(); i++) {
            int k = i;
            if (i < old.points.length && old.points[i] >= 1 && !Rules.HIDDEN.contains(Rules.SKILLS.get(i).name()))
                b.add(Menus.btn(Rules.SKILLS.get(i).name() + " +" + Math.round(old.points[i]), "what he had learned of it", x -> given(pl, x, old, c, by, skill(c, old, k), then)));
        }
        b.add(Menus.btn(happy ? "No gift" : "Nothing", "you start clean", then));
        Menus.menu(p, happy ? "The gift from " + old.name : "What do you keep of " + old.name + "?", List.of(Menus.line(happy ? old.name + " is happy where he is, and he has not forgotten you. One gift:"
                : old.name + " is dead. One thing of his is yours, once a game; the GM sets what it costs you.", NamedTextColor.GOLD)), b, null);
    }

    static String perk(Character c, Character old, Character.Feat k) { c.perks.add(new Character.Feat(k.name(), "from " + old.name, k.text())); return "the perk " + k.name(); }

    static String skill(Character c, Character old, int i) { c.points[i] += old.points[i]; return Rules.SKILLS.get(i).name() + " +" + Math.round(old.points[i]); }

    private static void given(FalloutakPlugin pl, Player p, Character old, Character c, String by, String what, Consumer<Player> then) {
        Achievements.Fx f = Achievements.find(c, by);
        if (f != null) Laurels.count(c, f);
        Menus.say(p, "From " + old.name + ": " + what + ".");
        if (by.equals("one-more-restart")) Asks.add(p, c, "One More Restart", "he kept " + what + " of the dead " + old.name + ": which penalty does he carry?");
        else Menus.tellGm("True Happy End: " + c.name + " got a gift from " + old.name + ": " + what + ".");
        pl.save(p.getUniqueId());
        then.accept(p);
    }
}
