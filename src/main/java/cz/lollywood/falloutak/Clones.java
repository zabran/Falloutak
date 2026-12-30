package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.line;
import static cz.lollywood.falloutak.Menus.say;
import static cz.lollywood.falloutak.Menus.tellGm;

/**
 * A LINE OF CLONES (TODO 52, the key {@code clones} = how many; RULED 12-12): a virus of his rewrites a person into him over {@value #WEEK} hours; on his final death he goes on as the one
 * that is ready: his body whole and new, his template, genes, traits and perks, a tenth of his XP gone (never below his level's start, as the self-mending dead). What he carried and
 * wore lies where he fell, and so do his implants: the old body keeps them for a surgeon (`03c` §1, salvage). Whom it takes: one of his own group's count, or a captive.
 * A body is made new by its harm alone ({@link #HARM}): whatever else a character is or knows stays.
 */
final class Clones {
    private Clones() {}

    static final String KEY = "clones";
    static final double WEEK = 168;

    /** What death leaves in the old body: every field of {@link Character} that is harm, hunger, an hour's state or a thing worn. */
    static final List<String> HARM = List.of("diseases", "diseaseHp", "lifetimeRads", "radsSeen", "scurvy", "trench", "scabies", "tbLatent", "mealCarry", "drinkCarry", "sleeping", "working", "workedHours", "sleepDebt",
            "sleptToday", "splints", "brokenLegs", "holding", "heldReal", "heldRounds", "flashUntil", "smokerCold", "breathHelpUntil", "doses", "addictions", "depots", "holds", "ischemia", "openWounds", "cooledLimbs", "venom",
            "bittenAt", "poisonTendedUntil", "antivenomHours", "antivenomGuardUntil", "varesHours", "oxygenUntil", "plasmaExchange", "poisonBreathing", "ivFluids", "arrestAt", "cprFrom", "lastReviveTry", "tries", "lyingSince", "lastPeck",
            "vitaminAt", "dead", "restHours", "mendHours", "crisisRolled", "sunHours", "sickHours", "arrestCause", "air", "gas", "gasStrength", "holdingBreath", "bottleMinutes", "badAirRounds", "oxygenZeroAt", "riotUntil",
            "coUntil", "mercuryHours", "riotStrength", "bleeding", "restOnly", "necrosis", "implantsOff", "implantsStarved", "implantsFed", "armour", "armourOff", "wearing", "maskFilters", "unwashedDays", "rageSince",
            "rageRound", "slip", "slipTo", "locationRads");
    /** The sources of effects that are himself, not his body's luck: the rest stays behind. */
    static final Set<String> HIMSELF = Set.of("", "trait", "perk", "cos", "achievement", "mutation", "gene");

    static int most(Character c) { return c == null ? 0 : (int) Math.round(c.other(KEY)); }

    /** Those he may still make: a grown one counts until he has gone on as it, and after. */
    static int left(Character c) { return Math.max(0, most(c) - c.clonesMade); }

    static double now(FalloutakPlugin pl) { return pl.roster.pop.worldHours; }

    static boolean ready(FalloutakPlugin pl, Character c) { return c.clonesGrowing.stream().anyMatch(t -> now(pl) >= t); }

    /** The virus given to one of his group's count, or to a captive by name; "" or why not. */
    static String infect(FalloutakPlugin pl, Character c, String captive) {
        if (left(c) <= 0) return "! your line is spent";
        Population pop = pl.roster.pop;
        if (captive == null) {
            Population.Group g = c.group == null ? null : pop.group(c.group);
            if (g == null || g.heads <= 0) return "! nobody of your group's count";
            g.heads--;
        } else {
            Population.Person q = pop.person(captive);
            if (q == null || !q.captive || q.machine) return "! no such captive";
            pop.people.remove(q);
        }
        c.clonesMade++;
        c.clonesGrowing.add(now(pl) + WEEK);
        pl.roster.save();
        tellGm("clones: " + c.name + " gave his virus to " + (captive == null ? "one of " + c.group : "the captive " + captive) + "; his clone is ready in a week");
        return "";
    }

    /** He goes on as the first clone that is ready: what the player is told. */
    static String goOn(FalloutakPlugin pl, Player p, Character c) {
        if (!c.dead) return "! you live";
        Double t = c.clonesGrowing.stream().filter(x -> now(pl) >= x).min(Double::compare).orElse(null);
        if (t == null) return "! none is ready";
        c.clonesGrowing.remove(t);
        List<String> metal = new ArrayList<>();
        for (Character.Effect e : c.implants()) metal.add(e.name());
        for (Character.Effect e : c.implantsOff) metal.add(e.name());
        if (p != null) leave(p, c);
        long lost = c.xp;
        renew(c);
        lost -= c.xp;
        tellGm("clones: " + c.name + " died and goes on as his clone at home (" + lost + " XP lost)" + (metal.isEmpty() ? "" : "; in the old body, for a surgeon: " + String.join(", ", metal)));
        return "You wake at home in a body of your own that never was yours: whole, naked, " + lost + " XP the poorer." + (metal.isEmpty() ? "" : " Your implants stayed in the old one: " + String.join(", ", metal) + ".");
    }

    /** The old body keeps what he had on him: it falls where he lies. */
    private static void leave(Player p, Character c) {
        for (Character.Worn w : c.armour.values()) if (w != null) p.getWorld().dropItem(p.getLocation(), Items.piece(w));
        var inv = p.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack it = inv.getItem(i);
            if (it == null || Items.id(it) == null || Items.cosOf(it) != null) continue;   // the game's own tools and what is bound to him come along
            p.getWorld().dropItem(p.getLocation(), it);
            inv.setItem(i, null);
        }
    }

    /** The body as it was grown: whole and rested, nothing of the old one's harm; a tenth of the XP gone. */
    static void renew(Character c) {
        Character fresh = new Character();
        for (String n : HARM) {
            try {
                Field f = Character.class.getDeclaredField(n);
                f.setAccessible(true);
                Object v = f.get(c);
                if (v instanceof Collection<?> l) l.clear();
                else if (v instanceof Map<?, ?> m) m.clear();
                else f.set(c, f.get(fresh));
            } catch (ReflectiveOperationException x) { throw new IllegalStateException(n, x); }
        }
        c.effects.removeIf(e -> !e.permanent() || !HIMSELF.contains(e.source()) || e.slot().startsWith("cos-rage:") || e.slot().startsWith("cos-crash:"));
        c.healEars();
        c.outside = false;
        c.survival.clear();
        for (Rules.Stat st : Rules.Stat.values()) c.survival.put(st, FULL.contains(st) ? c.max(st) : 0.0);
        c.hp = c.hpMax();
        c.xp = Math.max(Rules.xpForLevel(c.level), c.xp - c.xp / 10);
        c.readAttributes();
    }

    /** The bars that are good when full; the rest are harm. */
    private static final Set<Rules.Stat> FULL = Set.of(Rules.Stat.WATER, Rules.Stat.FOOD, Rules.Stat.SLEEP, Rules.Stat.BLOOD, Rules.Stat.OXYGEN);

    // ------------------------------------------------------------------ the pages
    static void button(FalloutakPlugin pl, Player p, Character c, List<Ui.Btn> b) {
        if (c.dead && ready(pl, c)) b.add(btn("! Go on as your clone", "your own body, grown anew: your template, genes, traits and perks; a tenth of your XP is gone; implants and what you carried stay behind",
                x -> { say(x, goOn(pl, x, pl.character(x))); pl.save(x.getUniqueId()); Menus.actions(x); }));
        else if (!c.dead && most(c) > 0) b.add(btn("Your clones (" + left(c) + " left)", c.clonesGrowing.size() + " of them ready or growing", x -> menu(pl, x)));
    }

    static void menu(FalloutakPlugin pl, Player p) {
        Character c = pl.character(p);
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        lines.add(line("Your virus rewrites a person into you in a week: he is gone, you have one more life. Of " + most(c) + " you have made " + c.clonesMade + ".", NamedTextColor.WHITE));
        for (double t : c.clonesGrowing) lines.add(line(now(pl) >= t ? "One is ready." : "One is ready in " + Txt.f(Math.ceil((t - now(pl)) / 24)) + " days.", now(pl) >= t ? NamedTextColor.GREEN : NamedTextColor.GRAY));
        if (left(c) > 0) {
            Population.Group g = c.group == null ? null : pl.roster.pop.group(c.group);
            if (g != null && g.heads > 0) b.add(btn("One of " + g.name, g.heads + " in its count: one fewer, for good", x -> done(pl, x, infect(pl, pl.character(x), null))));
            for (Population.Person q : pl.roster.pop.people) if (q.captive && !q.machine) b.add(btn("The captive " + q.name, "he is gone for good", x -> done(pl, x, infect(pl, pl.character(x), q.name))));
        }
        Menus.menu(p, "Your clones", lines, b, Menus::actions);
    }

    private static void done(FalloutakPlugin pl, Player p, String why) {
        say(p, why.isEmpty() ? "He has the fever already; in a week he will have your face." : why);
        pl.save(p.getUniqueId());
        menu(pl, p);
    }
}
