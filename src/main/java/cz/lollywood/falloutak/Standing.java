package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.line;

/**
 * ONE PERSON'S STANDING with the world's factions (TODO 52, 53; Lore `06` §6). The faction's number is common ({@link Reputation}); some people have a name of their own:
 * <ul>
 * <li><b>a circle</b> knows him: his own points over the faction's number (RULED 11-18: he *"starts friendly"*, +20) with the criminal world, that is the raiders and the bands, wherever
 * he speaks or trades with them; or with the elites, that is whoever rules (an envoy's treaty) and the merchants of a town's market, not every farmer on the road [the reading mine].
 * An ENEMY shoots at him as at everybody;</li>
 * <li><b>he reads them</b> (RULED 12-12: *"their standing in their society and status, not just toward player faction"*): in a talk, a trade or a treaty with his circle, who they are in
 * their own society ({@link #read});</li>
 * <li><b>Rhetorics by the band</b> (RULED 11-29, TODO 53): {@value #BAND} % a band, friendly + , hostile −.</li>
 * </ul>
 */
final class Standing {
    private Standing() {}

    static final String ELITES = "rep_elites", UNDERWORLD = "rep_underworld", READ_ELITES = "assess_elites", READ_UNDERWORLD = "assess_underworld";
    static final int BAND = 10;

    static boolean underworld(String f) { return f.startsWith("raiders:") || f.equals("bands"); }

    /** His own points with them; {@code rulers} = he deals with those who rule or own there. */
    static int own(Character c, String f, boolean rulers) { return c == null || f == null ? 0 : (int) Math.round(underworld(f) ? c.other(UNDERWORLD) : rulers ? c.other(ELITES) : 0) + Hearts.liked(c, f); }

    /** Their reputation as he meets it. */
    static int with(Character c, String f, boolean rulers) { int v = Reputation.of(f); return v <= Reputation.ENEMY ? v : v + own(c, f, rulers); }

    static Reputation.Band band(Character c, String f, boolean rulers) { return Reputation.band(with(c, f, rulers)); }

    /** What their band does to a talk: −20 an enemy … +20 an ally. */
    static int rhetorics(Character c, String f) { return BAND * (band(c, f, false).ordinal() - Reputation.Band.NEUTRAL.ordinal()); }

    // ------------------------------------------------------------------ who they are among their own
    static boolean reads(Character c, String f) { return c != null && f != null && c.other(underworld(f) ? READ_UNDERWORLD : READ_ELITES) > 0; }

    /** The job of whoever is met, by the kind's key ("" = he cannot say). */
    static String job(String f) { return f.equals("traders") || f.startsWith("traders:") ? "traders" : underworld(f) || f.startsWith("patrol:") || f.startsWith("army:") ? "fighters" : ""; }

    /** What he sees in them: their rule, who stands behind the leader and who does not, a plot, whom they bow to; those he talks to first. */
    static List<String> read(String f) {
        List<String> l = new ArrayList<>();
        Diplomacy.FactionSystem s = Diplomacy.st.systems.get(f);
        List<Diplomacy.WorldGroup> gs = new ArrayList<>(s == null ? List.of() : Diplomacy.groups(f));
        if (gs.isEmpty()) { l.add(Reputation.name(f) + ": nobody's people, no leader over them."); return l; }
        double all = 0, behind = 0;
        for (Diplomacy.WorldGroup g : gs) if (!Diplomacy.held(g.job())) { double k = Abroad.clout(g); all += k; if (Abroad.loyalty(f, g.job()) >= 0) behind += k; }
        double sum = Math.max(1e-9, all);
        String mine = job(f);
        for (Diplomacy.WorldGroup g : gs) if (g.job().equals(mine)) l.add("Those before you, its " + words(f, g, sum) + ".");
        l.add(Reputation.name(f) + ": " + rule(s.government) + (s.offices.isEmpty() ? "" : "; offices: " + String.join(", ", s.offices)) + (s.laws.isEmpty() ? "" : "; its laws: " + laws(s.laws)) + ".");
        l.add("Behind its leader stand " + Math.round(100 * behind / sum) + " % of the clout.");
        gs.sort(Comparator.comparingDouble(g -> Diplomacy.held(((Diplomacy.WorldGroup) g).job()) ? 0 : -Abroad.clout((Diplomacy.WorldGroup) g)));
        for (Diplomacy.WorldGroup g : gs) if (!g.job().equals(mine)) l.add(words(f, g, sum));
        Abroad.WorldPlot p = Abroad.plot(f);
        if (p != null && !p.jobs.isEmpty()) l.add("They plot against the leader: " + String.join(", ", p.jobs) + ", " + Math.round(100 * Abroad.share(p)) + " % of the clout (a third is enough).");
        Diplomacy.Subject sub = Diplomacy.subject(f);
        if (sub != null) l.add("It is the " + sub.kind + " of " + Diplomacy.name(sub.overlord) + " and pays " + Math.round(100 * sub.share) + " %.");
        int v = Diplomacy.vassals(f);
        if (v > 0) l.add(v + (v == 1 ? " vassal bows" : " vassals bow") + " to it.");
        return l;
    }

    private static String rule(String government) { return government.isEmpty() ? "no government" : "government: " + government; }

    private static String laws(Map<String, String> laws) { return String.join(", ", laws.entrySet().stream().map(e -> e.getKey() + " " + e.getValue()).toList()); }

    private static String words(String f, Diplomacy.WorldGroup g, double all) {
        if (Diplomacy.held(g.job())) return g.job() + ": " + Math.round(g.heads()) + " people kept by force, no say";
        double y = Abroad.loyalty(f, g.job());
        return g.job() + ": " + Math.round(g.heads()) + " people, " + Math.round(100 * Abroad.clout(g) / all) + " % of the clout, loyalty " + Diplomacy.sign(y)
                + (y <= -30 ? " (ready to rise)" : y < 0 ? " (they grumble)" : y >= 30 ? " (devoted)" : "");
    }

    /** The button on a talk's, a trade's or a treaty's page, for who can read them; {@code back} is that page. */
    static void button(List<Ui.Btn> b, FalloutakPlugin pl, Player p, String f, java.util.function.Consumer<Player> back) {
        if (!reads(pl.character(p), f)) return;
        b.add(btn("Read them", "who they are among their own: their rule, who stands behind the leader, who plots", x -> {
            List<Component> lines = new ArrayList<>();
            for (String s : read(f)) lines.add(line(s, lines.isEmpty() ? NamedTextColor.GOLD : NamedTextColor.WHITE));
            Menus.menu(x, "Among their own", lines, new ArrayList<>(), back);
        }));
    }

    /** The words on a page when his own name counts with them, or "". */
    static String known(Character c, String f, boolean rulers) { int n = own(c, f, rulers); return n == 0 || Reputation.of(f) <= Reputation.ENEMY ? "" : "They know your name: " + (n > 0 ? "+" : "") + n + " with you."; }
}
