package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.line;
import static cz.lollywood.falloutak.Menus.say;

/**
 * BRIBES (TODO 52, the key {@code bribe}; RULED 12-12: *"an item he has for +30 % to persuade"*, the 206th: *"should be possible to use everywhere"*): something of his worth
 * {@value #LEAST} and more [the least mine], slipped to whoever he means to persuade; it counts for the next word he has with them and is gone whatever they say. Every
 * persuasion of the game asks {@link #held} and {@link #spend} with its own addressee: a meeting on the road, a pack's alpha (meat only), a captive, a group of the shelter, the
 * coach, a town's leader, a power's post, a faction's treaty or its people who would join us, whoever a scheme needs, a watcher of a disguise; anybody else the GM plays ({@link #anybody}).
 */
final class Bribe {
    private Bribe() {}

    static final String KEY = "bribe", SCHEME = "scheme", WATCHER = "watcher";
    static final int LEAST = 10;

    /** Those of one meeting on the road: the next ones got nothing. */
    static String talk(Travel.Met m) { return "talk:" + Integer.toHexString(System.identityHashCode(m)); }

    /** What a bribe of his is worth, % (0 = he has no such way with people). */
    static int by(Character c) { return c == null ? 0 : (int) Math.round(c.other(KEY)); }

    /** What he slipped {@code who} and has not used yet. */
    static int held(Character c, String who) { return c == null ? 0 : c.featUses.getOrDefault(SLIP + who, 0); }

    /** The word is spoken: what he slipped them counts now and never again. */
    static int spend(Character c, String who) {
        int n = held(c, who);
        if (n > 0) slip(c, "", 0);
        return n;
    }

    static void slip(Character c, String who) { slip(c, who, by(c)); }

    private static final String SLIP = "slipped to ";
    /** What he slipped somebody and has not used (%): one at a time ({@code n} 0: none any more). */
    static void slip(Character c, String who, int n) { c.featUses.keySet().removeIf(k -> k.startsWith(SLIP)); if (n > 0) c.featUses.put(SLIP + who, n); }

    /** On a page where somebody is to be persuaded: what he slipped them already, or the button to do it. */
    static void button(FalloutakPlugin pl, Player p, String who, String whom, List<Component> lines, List<Ui.Btn> b, Consumer<Player> back) { button(pl, p, who, whom, false, lines, b, back); }

    static void button(FalloutakPlugin pl, Player p, String who, String whom, boolean food, List<Component> lines, List<Ui.Btn> b, Consumer<Player> back) {
        Character c = pl.character(p);
        int by = by(c), n = held(c, who);
        if (n > 0) lines.add(line("What you slipped " + whom + " helps: +" + n + " % to the next word.", NamedTextColor.GREEN));
        else if (by > 0) b.add(btn("Slip " + whom + " something", (food ? "meat" : "an item") + " of yours worth " + LEAST + " and more: +" + by + " % to persuade " + whom,
                x -> pick(pl, x, whom, food, (y, what) -> { slip(pl.character(y), who); pl.save(y.getUniqueId()); say(y, "The " + what + " changes hands: +" + by + " % to the next word with " + whom + "."); }, back)));
    }

    /** Whoever the GM plays: the thing is taken, the GM told; his table counts it. */
    static void anybody(FalloutakPlugin pl, Player p, List<Ui.Btn> b, Consumer<Player> back) {
        int by = by(pl.character(p));
        if (by > 0) b.add(btn("Slip somebody something", "whoever you talk to at the table: an item of yours worth " + LEAST + " and more, +" + by + " % to persuade him; the GM is told",
                x -> pick(pl, x, "him", false, (y, what) -> { Menus.tellGm("bribe: " + pl.character(y).name + " slips somebody a " + what + ": +" + by + " % to persuade him"); say(y, "The " + what + " changes hands; the GM knows (+" + by + " %)."); }, back)));
    }

    /** What he carries that is worth it, each thing once; the first of the kind he would give, at its condition. */
    static void pick(FalloutakPlugin pl, Player p, String whom, boolean food, java.util.function.BiConsumer<Player, String> then, Consumer<Player> back) {
        List<Ui.Btn> b = new ArrayList<>();
        for (Map.Entry<String, int[]> e : Talks.sellable(p).entrySet()) {
            int v = food ? Talks.meatWorth(e.getKey()) : Talks.takenAt(e.getKey(), pl.character(p), Talks.firstCond(p, e.getKey()));
            String what = Talks.name(e.getKey());
            if (v >= LEAST && (!food || Talks.MEAT.contains(what))) b.add(btn(what + " (" + v + ")", "one of " + e.getValue()[2] + " you carry", x -> { if (Talks.takeOne(x, e.getKey(), null) >= 0) then.accept(x, what); back.accept(x); }));
        }
        Menus.menu(p, "Slip " + whom + " something", List.of(line(b.isEmpty() ? "You carry " + (food ? "no meat" : "nothing") + " worth " + LEAST + "." : "Worth " + LEAST + " and more; it is gone whatever they say.", NamedTextColor.GRAY)), b, back);
    }
}
