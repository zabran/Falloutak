package cz.lollywood.falloutak;

import com.google.gson.Gson;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BiFunction;
import java.util.function.Consumer;

/**
 * THE SHELTER TEACHES THE GAME (Lore `12-PROLOGUE` §1b, TODO 301; Marek, the 289th: <i>"the whole shelter is a big tutorial, so we should use it teach the game mechanics"</i>; its table accepted in the 290th). Each part of the game is
 * told where it first comes up, one thing at a time, by what the shelter looks like now and never by a lecture:
 * <ul>
 *   <li>{@link #HANDS}: a second NEXT on the shelter's page, for the hands (something to fight with, the first fight, a room dug, a classroom in it, a bed under the lamps, the first card); who leads has its own ({@link ShelterPeople#next});</li>
 *   <li>{@link #OUTSIDE}: the first weeks behind the open door, on the Travel page (forage, set out, trade);</li>
 *   <li>{@link #check}: what a check is, until somebody has tried one.</li>
 * </ul>
 * The fight is {@link FightSchool}'s. Everybody's together: what one of them has done, or passed over, is told to nobody again. The texts mine, EXAMPLE.
 */
final class Lessons {
    private Lessons() {}

    static final class State {
        /** What has been done or passed over. */
        Set<String> past = new TreeSet<>();
        /** The world's hour the door opened (-1: not yet, or a base that never was in the shelter). */
        double out = -1;
    }

    static State st = new State();
    static Path file;

    static void load(Path folder) {
        file = folder.resolve("lessons.json");
        st = new State();
        if (!Files.isRegularFile(file)) return;
        try { State s = new Gson().fromJson(Store.readText(file), State.class); if (s != null && s.past != null) st = s; } catch (Exception e) { /* a broken file: from the start */ }
    }

    static void save() { if (file != null) Store.save(file, new Gson().toJsonTree(st).getAsJsonObject()); }

    /** A new year in the shelter: everything is new again. */
    static void reset() { st = new State(); save(); }

    /** The door stands open: what there is outside comes next. */
    static void opened(FalloutakPlugin pl) { st.out = pl.roster.pop.worldHours; save(); }

    /** One of them has done it. */
    static void did(String what) { if (st.past.add(what)) save(); }

    /** A hint: its key, and what it says to this player now ("" when it is not its time, or done). */
    record Hint(String key, BiFunction<FalloutakPlugin, Player, String> says) {}

    // ------------------------------------------------------------------ inside
    static final List<Hint> HANDS = List.of(
            new Hint("arm", (pl, p) -> armed(p) ? "" : takes(p) ? "take something to fight with out of the store: Production, Assemble items to take out. Then E: on hotbar 1 it is in your hand"
                    : "make yourselves something to fight with: Production, the workshop, Cold-hammer weapon parts; only you work till one of you leads (Actions, Work in the base). Then Production, Assemble items to take out"),
            new Hint("fight", (pl, p) -> { String q = fight(); return q.isEmpty() ? "" : "somebody lives where you want to go: get ready, and go in together (Side quest: " + q + ")"; }),
            new Hint("dig", (pl, p) -> !ShelterAi.in(ShelterAi.COMMUNICATION) && !ShelterPeople.obeyed(pl) || dug(pl) ? "" : "the shelter is as big as you make it: dig a first room (Production, Work anywhere in the base, Dig a room). Props are safer, and bare hands do it too"),
            new Hint("class", (pl, p) -> !dug(pl) || has(pl, "Nursery") ? "" : "an empty room is worth nothing: put something into it. A classroom teaches a whole group at once (Production, Work anywhere in the base, Fit out a classroom)"),
            new Hint("bed", (pl, p) -> !open(pl, "grow") || grows(pl) ? "" : !has(pl, "Grow room") ? "potatoes grow under lamps too: build a grow room (Production, Work anywhere in the base)" : "the grow room stands empty: sow its first bed (Production, the grow room)"),
            new Hint("card", (pl, p) -> !open(pl, "lab") || !pl.production.research.isEmpty() ? "" : !has(pl, "Laboratory") ? "what nobody here can make yet has to be found out: build a laboratory (Production, Work anywhere in the base)"
                    : "what nobody here can make yet has to be found out: the first card (Production, Research). Put your best heads on its theory"));

    private static boolean armed(Player p) {
        for (ItemStack it : p.getInventory().getContents()) if (Battle.beltWeapon(it) != null) return true;
        return false;
    }

    /** The store's parts make him a weapon now. */
    private static boolean takes(Player p) {
        for (Production.Design d : Production.DESIGNS.values()) if (Battle.GEAR.containsKey(d.name) && !d.category.equals("Shields") && Menus.pl.base.unlocked(d) && Menus.pl.base.canAssemble(d) > 0) return true;
        return false;
    }

    /** The side quest whose first fight waits now, "" none. */
    static String fight() {
        for (Quests.Kept k : Quests.kept) {
            Quests.Def d = Quests.def(k);
            if (d != null && !Quests.over(k, d)) for (Quests.Stage s : Quests.open(k, d)) for (Quests.Way w : s.ways) if (w.kind.equals("fight") && !w.den.isEmpty()) return d.name;
        }
        return "";
    }

    private static boolean dug(FalloutakPlugin pl) { return pl.production.spaces.stream().anyMatch(s -> s.dug); }

    private static boolean open(FalloutakPlugin pl, String space) { Production.Space s = pl.production.space(space); return s != null && s.locked.isEmpty(); }

    private static boolean has(FalloutakPlugin pl, String kind) { return pl.production.buildings.stream().anyMatch(b -> b.kind.equals(kind)); }

    private static boolean grows(FalloutakPlugin pl) { return pl.production.buildings.stream().anyMatch(b -> b.kind.equals("Grow room") && b.job != null); }

    /** The first hint of a list that is due, or null. */
    static Hint due(FalloutakPlugin pl, Player p, List<Hint> l) {
        for (Hint h : l) if (!st.past.contains(h.key) && !h.says.apply(pl, p).isEmpty()) return h;
        return null;
    }

    /** The shelter's page: the hands' NEXT, once he is somebody, has his haul and his group. */
    static void inside(FalloutakPlugin pl, Player p, List<Component> lines, List<Ui.Btn> b) {
        Character c = pl.character(p);
        if (!pl.production.prologue || !Cos.created(c) || c.name.isBlank() || !pl.production.hauls.containsKey(p.getUniqueId().toString())) return;
        if (ShelterPeople.st.on && (c.group == null || pl.roster.pop.group(c.group) == null)) return;
        show(pl, p, HANDS, lines, b, x -> Prologue.menu(pl, x));
    }

    private static void show(FalloutakPlugin pl, Player p, List<Hint> l, List<Component> lines, List<Ui.Btn> b, Consumer<Player> back) {
        Hint h = due(pl, p, l);
        if (h == null) return;
        lines.add(0, Menus.line("NEXT, with your hands: " + h.says.apply(pl, p) + ".", NamedTextColor.YELLOW));
        b.add(Menus.btn("Pass over the hint", "\"" + h.says.apply(pl, p) + "\": nobody is told it again, the next one comes", x -> { did(h.key); back.accept(x); }));
    }

    // ------------------------------------------------------------------ outside
    /** So long after the door has opened the Travel page still says what comes next (days) [mine]. */
    static final double WEEKS = 60;

    static final List<Hint> OUTSIDE = List.of(
            new Hint("forage", (pl, p) -> "the store no longer fills itself: spend some hours where you stand (Forage here). Look at what you bring: the tier is the harm, and what grows out here has rads in it"),
            new Hint("go", (pl, p) -> "choose a place near you, below, and set out. A day is eight hours on the road, and every four something may meet you: first Actions, Learn to fight, Ready for a fight?"),
            new Hint("trade", (pl, p) -> "find a town and trade. 9 mm rounds are the money; what you have too much of is worth the most where they have none of it. Stay under what they ask and haggle, or pay and be gone"));

    static void travel(FalloutakPlugin pl, Player p, List<Component> lines, List<Ui.Btn> b) {
        if (st.out < 0 || pl.production.prologue || pl.roster.pop.worldHours - st.out > WEEKS * 24) return;
        Hint h = due(pl, p, OUTSIDE);
        if (h == null) return;
        lines.add(0, Menus.line("NEXT: " + h.says.apply(pl, p) + ".", NamedTextColor.YELLOW));
        b.add(Menus.btn("Pass over the hint", "nobody is told it again, the next one comes", x -> { did(h.key); Travel.menu(pl, x); }));
    }

    // ------------------------------------------------------------------ what a check is
    static final String CHECK = "check";

    /** Until one of them has tried one: what the numbers on such a button say. */
    static void check(List<Component> lines) {
        if (!Menus.pl.production.prologue || st.past.contains(CHECK)) return;
        lines.add(Menus.line("The number is the skill it takes. With that much you always manage; with less there is a chance, the smaller the further off you are, and a failure costs the day. So let the best of you try: whoever does it learns from it.", NamedTextColor.YELLOW));
    }
}
