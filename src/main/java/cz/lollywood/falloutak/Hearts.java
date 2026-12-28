package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Consumer;

/**
 * CHARMING PEOPLE, A FIRST LOVE, A HAPPY ENDING AND WHAT THE NEXT ONE KEEPS (the 236th, 12-28, translated: *"we should add seduction, so that it is good for something: like recruiting, only it raises how much
 * they like you"*; a *"button to remove current character"* and, when the next is made, *"a new menu to pick the gift"*).
 * <ul>
 * <li><b>Charm</b>: anybody may charm one of a people met in peace, on the road or in a town, once a week a people: Rhetorics and {@value #LOOKS} for each point of Charisma over 5 against
 * {@value #BASE} less half of what they think of us; under it a roll. It works: that people likes HIM {@value #GAIN} more ({@link Standing#own}: his talks, his trade, whom he asks to join), at most
 * {@value #MOST}. It fails: {@value #LOSS} less.</li>
 * <li><b>True Happy End's love</b>: the first one he wins with +10 is his love; with her +10 to talk (his button, five minutes), with anybody else −10 to charm as long as she lives.</li>
 * <li><b>An heir</b>: a character who goes to his happy ending leaves the next one a gift; one who died leaves him one thing (One More Restart), and the GM is reminded of the price: one perk, or
 * the points of one skill.</li>
 * </ul>
 * [the numbers mine, EXAMPLE]
 */
final class Hearts {
    private Hearts() {}

    static final int BASE = 50, GAIN = 5, MOST = 20, LOSS = 2, LOOKS = 5, LOVE = 10, WEEK = 7, SWEET_MIN = 5;

    // ------------------------------------------------------------------ charm
    static int liked(Character c, String f) { return c == null || f == null ? 0 : c.charms.getOrDefault(f, 0); }

    static int word(Character c, String f) {
        return (int) Math.round(c.skill("Rhetorics")) + LOOKS * (c.attr(Rules.C, false) - 5) + Music.with(c, f)
                + (!Laurels.has(c, "true-happy-end") ? 0 : c.widowed ? 0 : c.love.isEmpty() || c.loveOf.equals(f) ? LOVE : -LOVE);
    }

    static double need(String f) { return Society.clamp(BASE - Reputation.of(f) / 2.0, 10, 150); }

    /** Why he may not try it with them now; "" when he may. */
    static String not(Character c, String f) {
        if (Reputation.bandOf(f) == Reputation.Band.ENEMY) return "they shoot at you on sight";
        Integer at = c.charmDay.get(f);
        return at != null && Diplomacy.day() < at + WEEK ? "they still talk of the last time: again in " + (at + WEEK - Diplomacy.day()) + " days" : "";
    }

    static void button(FalloutakPlugin pl, Player p, String f, Consumer<Player> back, List<Ui.Btn> b) {
        Character c = pl.character(p);
        String no = not(c, f);
        double ch = Rules.criticalChance(word(c, f), need(f));
        if (no.isEmpty()) b.add(Menus.btn("Charm one of them", "Rhetorics and your Charisma, " + word(c, f) + " against " + Math.round(need(f)) + (Rules.sure(ch) ? ": sure" : ": " + Math.round(ch) + " %") + "; it works: they like you " + GAIN
                + " more (now " + liked(c, f) + ", at most " + MOST + "): in your talks, your trade, when you ask them to join; it fails: " + LOSS + " less; once a week", x -> {
            for (String s : charm(pl.character(x), f, pl.rnd)) Menus.say(x, s);
            Menus.tellGm("charm: " + x.getName() + " and " + Diplomacy.name(f) + ": their liking of him " + liked(pl.character(x), f));
            back.accept(x);
        }));
    }

    static List<String> charm(Character c, String f, Random rnd) {
        String no = not(c, f);
        if (!no.isEmpty()) return List.of("! " + no);
        List<String> out = new ArrayList<>();
        c.charmDay.put(f, Diplomacy.day());
        int said = Capers.forced(c, 0);
        double ch = Rules.criticalChance(word(c, f), need(f));
        boolean ok = said > 0 ? said <= ch : Rules.sure(ch) || rnd.nextDouble() * 100 < ch;
        if (!ok) ok = Feats.breaks(c);   // the 212th: no roll of his is without his Luck
        int was = liked(c, f);
        c.charms.put(f, Math.max(-MOST, Math.min(MOST, was + (ok ? GAIN : -LOSS))));
        out.add(ok ? "It works. " + Diplomacy.name(f) + " likes you more: " + Diplomacy.sign(was) + " → " + Diplomacy.sign(liked(c, f)) + "." : "! It does not work, and by tomorrow everybody knows: " + Diplomacy.sign(was) + " → " + Diplomacy.sign(liked(c, f)) + ".");
        if (ok && Laurels.has(c, "true-happy-end") && c.love.isEmpty()) {
            c.love = "one of " + Diplomacy.name(f);
            c.loveOf = f;
            out.add("And this one is different. Your first love: " + c.love + " (your Achievements: give the name, and +" + LOVE + " with them).");
        }
        return out;
    }

    // ------------------------------------------------------------------ the love
    /** Till when his words are sweeter: +10 with his love. */
    static int sweet(Character c) { return c.sweet > System.currentTimeMillis() ? LOVE : 0; }

    /** True Happy End's buttons: his love's name, a sweet word; the happy ending. */
    static void buttons(FalloutakPlugin pl, Character c, Achievements.Fx f, Runnable reopen, List<Ui.Btn> b) {
        if (!c.love.isEmpty() && !c.widowed) {
            if (sweet(c) == 0) b.add(Laurels.btn("With " + c.love + ": +" + LOVE, "your first love stands before you: +" + LOVE + " Rhetorics for " + SWEET_MIN + " minutes", c, f, reopen, () -> { c.sweet = System.currentTimeMillis() + SWEET_MIN * 60_000L; return "+" + LOVE + " Rhetorics with " + c.love + " for " + SWEET_MIN + " minutes"; }));
        }
        if (!c.widowed) b.add(Menus.btn(c.love.isEmpty() ? "My first love is..." : "My love's name", "who it is: a name", x -> Menus.ask(x, f.name(), "Your first love: +" + LOVE + " with them, −" + LOVE + " to charm anybody else as long as they live.",
                List.of(Ui.In.text("n", Component.text("The name")).initial(c.love).maxLength(40).build()), Menus.form("So it is", "", (v, y) -> { String n = v.getText("n"); if (n != null && !n.isBlank()) { c.love = n.strip(); Menus.tellGm(c.name + "'s first love: " + c.love); } reopen.run(); }), y -> reopen.run())));
        b.add(Menus.btn("A happy ending for " + c.name, "he leaves for good, of his own accord; you make a new character, and he brings a gift from this one", x -> Menus.menu(x, "A happy ending?", List.of(
                Menus.line(c.name + " goes away and lives happily. It stays so: nobody brings him back.", NamedTextColor.GOLD), Menus.line("You make a new character now; at the end you pick his gift.", NamedTextColor.WHITE)),
                List.of(Menus.btn("Yes: he goes, and he is happy", "", y -> retire(pl, y, c))), y -> reopen.run())));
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
