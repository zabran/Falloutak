package cz.lollywood.falloutak;

import cz.lollywood.falloutak.Production.Building;
import cz.lollywood.falloutak.Production.Recipe;
import cz.lollywood.falloutak.Production.Worker;
import cz.lollywood.falloutak.Production.Workforce;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.function.Consumer;

/**
 * PRODUCTION LINES (TODO 52, RULED 12-12): whoever has the key {@code lines} sets one up for one recipe in a workshop, a day of his work; a crew making
 * it there works at HIS skill, not its own; so many at once: Engineering ÷ {@value #PER}, at least one. He must be set to work in the base while he sets
 * it up (his other work there goes on [mine]); the line keeps his skill when he is away and learns with him when he is there. A line stands until it is
 * taken down or the workshop is torn down; it serves its recipe only.
 */
final class Lines {
    private Lines() {}

    static final String KEY = "lines";
    static final int PER = 50;
    /** The day of his work, in hours at work [the hours mine]. */
    static final double HOURS = 8;

    static int most(Character c) { return c.other(KEY) <= 0 ? 0 : Math.max(1, (int) Math.floor(c.skill("Engineering") / PER)); }

    static List<Building> his(Production pr, String worker) { return pr.buildings.stream().filter(b -> !b.line.isEmpty() && b.lineBy.equals(worker)).toList(); }

    /** The skill this work is done at: the line's where it runs, if it is the better. */
    static double at(Building b, Recipe r, double own) { return b != null && r != null && b.line.equals(r.id) && b.lineLeft <= 0 ? Math.max(own, b.lineSkill) : own; }

    /** Why no line for what this building makes now ("" = he may set one up). */
    static String refused(Production pr, Building b, Character c, String worker) {
        Recipe r = b.job == null ? null : Production.recipe(b.job.recipe);
        if (most(c) == 0) return "you know no such thing";
        if (r == null) return "start the job first: a line is for what is made here";
        if (b.site || !r.repairs.isEmpty() || Research.isJob(r) || r.builds != null || r.harvest || r.makes.isEmpty()) return "no line for " + r.name;
        if (r.id.equals(b.line)) return "it has one";
        if (his(pr, worker).stream().filter(x -> x != b).count() >= most(c)) return "you keep " + most(c) + (most(c) == 1 ? " line" : " lines") + " at most (Engineering ÷ " + PER + ")";
        return "";
    }

    static String set(Production pr, Building b, Character c, String worker) {
        String no = refused(pr, b, c, worker);
        if (!no.isEmpty()) return "! " + no;
        Recipe r = Production.recipe(b.job.recipe);
        b.line = r.id;
        b.lineBy = worker;
        b.lineSkill = c.skill(r.skill);
        b.lineLeft = HOURS;
        return "A production line for " + r.name + " in " + b.name + ": " + Txt.f(HOURS) + " hours of your work in the base, then its crew works at your " + r.skill + " (" + Math.round(b.lineSkill) + ").";
    }

    static String down(Building b) {
        Recipe r = Production.recipe(b.line);
        b.line = b.lineBy = "";
        b.lineSkill = b.lineLeft = 0;
        return "The line" + (r == null ? "" : " for " + r.name) + " in " + b.name + " is taken down.";
    }

    /** So many hours of the base's time pass: he sets it up, or it learns from him. */
    static void pass(Building b, Worker by, double dt, Workforce wf, List<String> out) {
        if (b.line.isEmpty() || by == null || by.sheet() == null) return;
        Recipe r = Production.recipe(b.line);
        if (r == null) return;
        b.lineSkill = by.skill(r.skill);
        if (b.lineLeft <= 0) return;
        b.lineLeft -= dt * Production.dayWork(wf.hours(by.id()));
        if (b.lineLeft <= 0) { b.lineLeft = 0; out.add(b.name + ": the production line for " + r.name + " runs: whoever works it works at " + r.skill + " " + Math.round(b.lineSkill)); }
    }

    static String text(Building b) {
        Recipe r = Production.recipe(b.line);
        return r == null ? "" : b.lineLeft > 0 ? "A production line for " + r.name + " is being set up: " + Txt.f(Math.ceil(b.lineLeft * 10) / 10) + " h of its master's work left."
                : "A production line for " + r.name + ": its crew works at " + r.skill + " " + Math.round(b.lineSkill) + ".";
    }

    /** The building's page. */
    static void page(FalloutakPlugin pl, Player p, Building b, List<Component> lines, List<Ui.Btn> l, Consumer<Player> again) {
        Character c = pl.character(p);
        String me = "pc:" + p.getUniqueId();
        if (!b.line.isEmpty()) lines.add(Menus.line(text(b), NamedTextColor.GREEN));
        if (most(c) == 0) return;
        if (b.lineBy.equals(me)) l.add(Menus.btn("Take the production line down", "you keep " + his(pl.production, me).size() + " of " + most(c), y -> { Menus.say(y, down(b)); pl.production.save(); again.accept(y); }));
        if (refused(pl.production, b, c, me).isEmpty()) {
            Recipe r = Production.recipe(b.job.recipe);
            l.add(Menus.btn("Set up a production line", r.name + ": " + Txt.f(HOURS) + " hours of your work in the base (you must be set to work), then any crew here works at your " + r.skill + ", "
                    + Math.round(c.skill(r.skill)) + "; you keep " + his(pl.production, me).size() + " of " + most(c), y -> { Menus.say(y, set(pl.production, b, pl.character(y), me)); pl.production.save(); again.accept(y); }));
        }
    }
}
