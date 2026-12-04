package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.line;
import static cz.lollywood.falloutak.Menus.say;
import static cz.lollywood.falloutak.Menus.tellGm;

/**
 * TODO 77, the Pirates' escapees: the guard geese (round 7: *"steel-hard beaks; a farm's alarm if caught"*; RULED 12-04 (1), Marek:
 * *"they can be bred for eggs, meat, fat, steel beaks and maybe other materials as well. The only issue is to have enough of them to
 * guard the base."*; 12-04 (2): the rows as proposed).
 * <ul>
 *   <li><b>Wild flocks</b> on the fishponds (the world map's {@link #KIND}), fierce at their nests in spring (the export's hostile
 *   share by season), watchful (never ambushed), the beak halving light armour's DT ({@link Raiders#beakDt}).</li>
 *   <li><b>Caught</b> one a meeting by Survival against {@link #CATCH_NEED} (a check), carried alive ({@link #GOOSE}), then put into the
 *   base's pens: Livestock IV R3 {@link #NAME}, a row of its own; bred, their eggs, meat and fat by the base's recipes (by name).</li>
 *   <li><b>The guard</b>: a flock of {@link #FLOCK} at the base keeps the copper foxes and the lock raccoons off; fewer keep off their
 *   share ({@link #guard}). Their warning of a raid waits for raids on the base (the region run, TODO 90).</li>
 * </ul>
 * [the numbers mine, EXAMPLE]
 */
final class Geese {
    private Geese() {}

    static final String KIND = "creature:guardgeese", GOOSE = "live:Guard goose", NAME = "Guard geese";
    static final int TIER = 4, RARITY = 3, FLOCK = 10, CATCH_NEED = 40;

    static boolean geese(Travel.Met m) { return m != null && m.e.kind().key().equals(KIND); }

    /** The geese in the base's pens (their row holds only them). */
    static int atBase(Base b) { return b == null ? 0 : b.count("Livestock", TIER, RARITY); }

    /** The share of the pests' harm the base's geese keep off: all of it from a flock of {@link #FLOCK}, a share below. */
    static double guard(Base b) { return Math.min(1, atBase(b) / (double) FLOCK); }

    // ------------------------------------------------------------------ the world map
    static void buttons(FalloutakPlugin pl, Player p, Travel.Met m, List<Ui.Btn> b) {
        b.add(btn("Guard geese: catch one", "Survival " + CATCH_NEED + " (a check); one a meeting: caught or not, the flock takes off",
                x -> { say(x, katch(pl, x, m)); Travel.menu(pl, x); }));
    }

    static String katch(FalloutakPlugin pl, Player p, Travel.Met m) {
        Character c = pl.character(p);
        long surv = Math.round(c.skill("Survival"));
        Travel.scene.remove(m);   // the flock takes off honking: one try a meeting
        if (surv < CATCH_NEED) {
            pl.save(p.getUniqueId());
            return "Survival " + surv + " < " + CATCH_NEED + ": the flock takes off honking.";
        }
        Items.give(p, GOOSE, 1);
        pl.save(p.getUniqueId());
        return "Survival " + surv + " ≥ " + CATCH_NEED + ": you have a guard goose, alive (the rest take off); put it in the base's pens "
                + "(Actions: Your guard geese).";
    }

    // ------------------------------------------------------------------ the base
    /** The Actions menu's button while he carries geese. */
    static List<Ui.Btn> actions(FalloutakPlugin pl, Player p) {
        int n = Items.carried(p).getOrDefault(GOOSE, 0);
        List<Ui.Btn> b = new ArrayList<>();
        if (n <= 0) return b;
        b.add(btn("Your guard geese (" + n + ")", "put them in the base's pens: a flock of " + FLOCK + " keeps the copper foxes and the lock "
                + "raccoons off", x -> page(pl, x)));
        return b;
    }

    static void page(FalloutakPlugin pl, Player p) {
        int n = Items.carried(p).getOrDefault(GOOSE, 0);
        List<Component> lines = new ArrayList<>();
        lines.add(line("You carry " + n + " guard " + (n == 1 ? "goose" : "geese") + "; the base keeps " + atBase(pl.base) + ".", NamedTextColor.WHITE));
        lines.add(line("A flock of " + FLOCK + " keeps the copper foxes and the lock raccoons off the base, fewer their share; the base "
                + "breeds them and takes their eggs, meat and fat.", NamedTextColor.GRAY));
        List<Ui.Btn> b = new ArrayList<>();
        b.add(btn("Put them in the base's pens", NAME + " (Livestock IV R3) in the store", x -> { say(x, pen(pl, x)); Menus.actions(x); }));
        b.add(btn("Let one go", "it flies off", x -> { say(x, letGo(pl, x)); Menus.actions(x); }));
        Menus.menu(p, "Your guard geese", lines, b, Menus::actions);
    }

    static String pen(FalloutakPlugin pl, Player p) {
        int n = Items.carried(p).getOrDefault(GOOSE, 0);
        if (n <= 0) return "! you carry no guard goose";
        if (pl.base == null) return "! no base";
        for (int i = 0; i < n; i++) Items.take(p, GOOSE);
        pl.base.addUnits("Livestock", TIER, RARITY, n, List.of(NAME));
        pl.save(p.getUniqueId());
        tellGm(String.format(Locale.ROOT, "geese: %s put %d guard geese into the base's pens (%d there)", p.getName(), n, atBase(pl.base)));
        int at = atBase(pl.base);
        return n + " guard " + (n == 1 ? "goose" : "geese") + " in the base's pens: " + at + " there" + (at >= FLOCK ? ", a flock that keeps the pests off."
                : ", " + Math.round(guard(pl.base) * 100) + " % of a guard (" + FLOCK + " keep the pests off).");
    }

    static String letGo(FalloutakPlugin pl, Player p) {
        if (!Items.take(p, GOOSE)) return "! you carry no guard goose";
        pl.save(p.getUniqueId());
        return "Your guard goose flies off.";
    }
}
