package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.UUID;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.line;
import static cz.lollywood.falloutak.Menus.say;
import static cz.lollywood.falloutak.Menus.tellGm;

/**
 * 290, A CAMP ON THE ROAD (RULED 12-31, the 274th: *"Shall I add a Camp here button with watches and alarms?" - "yes."*; the 96th: *"Alarms protect
 * against being ambushed"*): the party sleeps where it stands and the road's roll goes on over it ({@link Travel#stay}, as foraging's). Who is awake
 * looks out ({@link Travel#meet}: the best Survival OF THOSE AWAKE); the night is shared out among those who take a watch, one after another; with
 * nobody awake nobody sees anything, unless an animal or a robot that keeps watch is with them. THE ALARMS they carry stand round the camp, none
 * spent: whoever comes unseen walks into one by the traps' own law ({@code 05e} §1), a noise wakes the camp (*One Eye Open*'s law: a plain fight, they in
 * cover, the quicker first), a silent alert is theirs alone: seen in time [the shape mine].
 */
final class Bivouac {
    private Bivouac() {}

    /** What each does with the night. */
    enum Part {
        WATCH("takes a watch"), SLEEP("sleeps through"), UP("sits up all night");
        final String word;
        Part(String w) { word = w; }
    }

    /** So many alarms close the ring round a camp; fewer leave gaps [mine, EXAMPLE]. */
    static final int RING = 4;
    static final int DAWN = 6, LONGEST = 12;
    /** What each chose for the evening ahead; not kept over a restart. */
    static final Map<UUID, Part> chosen = new HashMap<>();

    /** One alarm standing round the camp, laid by the best hand of the party. */
    record Alarm(Data.TrapDef def, double skill) {
        /** It tells only its owners. */
        boolean silent() { return def.effect().equals("alert"); }
    }

    static boolean able(Character c) { return !c.dead && !c.inArrest() && !c.unconscious(); }

    /** The parts of the night, in the party's order: as chosen, else a watch each (one alone sleeps); whoever cannot stand one sleeps. */
    static List<Part> parts(List<UUID> ids, List<Character> cs) {
        List<Part> l = new ArrayList<>();
        for (int i = 0; i < cs.size(); i++) l.add(able(cs.get(i)) ? chosen.getOrDefault(ids.get(i), cs.size() > 1 ? Part.WATCH : Part.SLEEP) : Part.SLEEP);
        return l;
    }

    /** Who is awake at the hour {@code t} of {@code hours}: those who sit up, and the one of the watch whose share of the night it is. */
    static List<Integer> awake(List<Part> parts, double t, double hours) {
        List<Integer> up = new ArrayList<>(), turns = new ArrayList<>();
        for (int i = 0; i < parts.size(); i++) if (parts.get(i) == Part.WATCH) turns.add(i); else if (parts.get(i) == Part.UP) up.add(i);
        if (!turns.isEmpty()) up.add(turns.get(Math.max(0, Math.min(turns.size() - 1, (int) Math.floor(t / hours * turns.size() + 1e-9)))));
        up.sort(null);
        return up;
    }

    /** The hours one of them sleeps. */
    static double sleeps(List<Part> parts, int who, double hours) {
        long n = parts.stream().filter(x -> x == Part.WATCH).count();
        return parts.get(who) == Part.UP ? 0 : parts.get(who) == Part.SLEEP ? hours : hours - hours / n;
    }

    /** From this hour of the day to the dawn. */
    static double tillDawn(double hour) { double h = DAWN - hour; return h <= 1e-6 ? h + 24 : h; }

    /** The alarms the party carries, by their count in the packs, laid by its best hand at them. */
    static List<Alarm> alarms(List<Player> ps, List<Character> cs) {
        List<Alarm> l = new ArrayList<>();
        for (Player q : ps) for (ItemStack it : q.getInventory().getContents()) {
            Production.Design d = it == null ? null : Items.made(Items.id(it));
            Data.TrapDef def = d == null ? null : Data.TRAPS.get(d.name);
            if (def == null || !def.kind().equals("Alarms") || Items.madeCondition(it) <= 0) continue;
            double best = 0;
            for (Character c : cs) if (able(c)) best = Math.max(best, Battle.trapSkill(c, def));
            for (int k = 0; k < it.getAmount(); k++) l.add(new Alarm(def, best));
        }
        return l;
    }

    static double closed(int alarms) { return Math.min(1, alarms / (double) RING); }

    /**
     * The alarm a group coming in unseen sets off, or null: each of them crosses the ring somewhere, through a gap or at an alarm, and walks round
     * one he spots (the traps' law, {@link Battle#spots}); a silent one is reported first.
     */
    static Alarm rung(List<Alarm> ring, int heads, int perception, double skill, Random rnd) {
        Alarm loud = null;
        for (int h = 0; h < heads; h++) {
            int k = rnd.nextInt(Math.max(RING, ring.size()));
            if (k >= ring.size()) continue;
            Alarm a = ring.get(k);
            if (Battle.spots(perception, skill, a.skill, a.def.spot(), 1 + rnd.nextInt(100))) continue;
            if (a.silent()) return a;
            loud = a;
        }
        return loud;
    }

    /** The night itself: the hours pass for the party, each asleep but in his watch; an encounter ends it in the hour it fell, all of them up. */
    static String camp(FalloutakPlugin pl, Player p, double hours, Random rnd) {
        if (Travel.map == null || Double.isNaN(Travel.pi)) return "! no world map is loaded";
        if (!Travel.scene.isEmpty()) return "! an encounter waits (" + Travel.sceneShort() + ")";
        if (pl.battle.inBattle(p)) return "! not in a fight";
        if (Held.is(pl, p)) return "! " + Held.of(pl, p).name + " hold you";
        hours = Math.max(1, Math.min(LONGEST + 12, hours));
        List<Player> ps = Travel.party(p);
        List<Character> cs = new ArrayList<>();
        List<UUID> ids = new ArrayList<>();
        for (Player q : ps) { cs.add(pl.character(q)); ids.add(q.getUniqueId()); }
        Character lead = pl.character(p);
        Travel.dayWeather(lead);
        boolean counter = Travel.geiger(pl, ps);
        List<Part> parts = parts(ids, cs);
        List<Alarm> ring = alarms(ps, cs);
        Travel.Walk wk = Travel.stay(hours, lead.hourOfDay(), counter, rnd);
        double spent = wk.hours(), rads = Travel.hereRads(counter);
        double[] slept = new double[cs.size()];
        List<String> news = new ArrayList<>();
        double dt;
        for (double t = 0; t < spent - 1e-9; t += dt) {
            dt = Math.min(1, spent - t);
            List<Integer> up = awake(parts, t + dt / 2, hours);
            for (int i = 0; i < cs.size(); i++) {
                Character c = cs.get(i);
                if (c.dead) continue;
                c.outside = true;
                c.working = false;
                c.locationRads = rads;
                c.sleeping = !up.contains(i);
                if (c.sleeping) slept[i] += dt;
                String r = Hud.pass(c, dt * 60);
                if (r != null) news.add(c.name + ": " + r);
            }
        }
        for (Character c : cs) c.sleeping = false;
        if (lead.day() != Travel.marchDay) { Travel.marchDay = lead.day(); Travel.marched = 0; }
        String weeks = Travel.catchUp(lead.day());
        Travel.renew(lead.day());
        if (!weeks.isEmpty()) tellGm("travel: " + weeks);
        StringBuilder out = new StringBuilder("You camp ").append(Travel.where()).append(": ");
        List<Character> up = new ArrayList<>();
        for (int i : awake(parts, Math.max(0, spent - 0.01), hours)) if (able(cs.get(i))) up.add(cs.get(i));
        if (wk.encs().isEmpty()) out.append(Hud.hours(spent)).append(" go by and nobody comes. ").append(lead.timeText()).append(".");
        else {
            out.append("after ").append(Hud.hours(spent)).append(", ").append(up.isEmpty() ? "with nobody on watch" : "with " + names(up) + " on watch").append(", something comes. ").append(lead.timeText()).append(".");
            Travel.meet(wk.encs(), cs, up, ring, lead, rnd, out);
        }
        List<String> l = new ArrayList<>();
        for (int i = 0; i < cs.size(); i++) if (!cs.get(i).dead) l.add(cs.get(i).name + (slept[i] < 0.05 ? " did not sleep" : " slept " + Hud.hours(slept[i])));
        out.append("\n").append(String.join(", ", l)).append(".");
        if (!news.isEmpty()) out.append("\n").append(String.join("\n", news));
        tellGm("camp: " + Hud.hours(spent) + " " + Travel.where() + ", " + ring.size() + " alarm(s)" + (wk.encs().isEmpty() ? ", nobody came" : ""));
        Travel.save();
        for (Player q : ps) if (q != p) say(q, out.toString());
        return out.toString();
    }

    private static String names(List<Character> l) { return String.join(" and ", l.stream().map(c -> c.name).toList()); }

    /** The page: the night's parts, a button each; what stands round the camp; how long. */
    static void menu(FalloutakPlugin pl, Player p) {
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        if (Travel.map == null || Double.isNaN(Travel.pi)) { Travel.menu(pl, p); return; }
        List<Player> ps = Travel.party(p);
        List<Character> cs = new ArrayList<>();
        List<UUID> ids = new ArrayList<>();
        for (Player q : ps) { cs.add(pl.character(q)); ids.add(q.getUniqueId()); }
        Character lead = pl.character(p);
        double hour = lead.hourOfDay(), dawn = tillDawn(hour), night = dawn <= LONGEST + 1e-9 ? dawn : 8;
        List<Part> parts = parts(ids, cs);
        lines.add(line("The party is " + Travel.where() + "; " + lead.timeText() + ". While you sleep the road goes on: something may come, by night as by day.", NamedTextColor.WHITE));
        for (int i = 0; i < cs.size(); i++) {
            Part x = parts.get(i);
            double z = sleeps(parts, i, night);
            lines.add(line(cs.get(i).name + " " + x.word + (x == Part.SLEEP ? "" : ": " + Hud.hours(night - z) + " awake, " + (z < 0.05 ? "no sleep" : Hud.hours(z) + " asleep")) + ".", x == Part.SLEEP ? NamedTextColor.GRAY : NamedTextColor.GREEN));
        }
        if (parts.stream().allMatch(x -> x == Part.SLEEP)) lines.add(line("Nobody keeps watch: whoever comes unheard has you in your blankets.", NamedTextColor.RED));
        List<Alarm> ring = alarms(ps, cs);
        if (ring.isEmpty()) lines.add(line("No alarms with you. A tin-can line, a battery bell or a motion sensor round the camp wakes you before they are on you (Traps, Alarms).", NamedTextColor.GRAY));
        else {
            Map<String, Integer> n = new TreeMap<>();
            for (Alarm a : ring) n.merge(a.def.name(), 1, Integer::sum);
            List<String> l = new ArrayList<>();
            n.forEach((k, v) -> l.add(k + (v > 1 ? " x " + v : "")));
            lines.add(line("Round the camp: " + String.join(", ", l) + " (Alarms " + Math.round(ring.get(0).skill) + "); " + (closed(ring.size()) >= 1 ? "the ring is closed"
                    : Math.round(100 * closed(ring.size())) + " % of the ring, " + RING + " close it") + ". You take them up again in the morning.", NamedTextColor.GREEN));
        }
        lines.add(line(Travel.fire ? "Your fire burns." : "No fire burns: a cold night is on you as it is.", Travel.fire ? NamedTextColor.GREEN : NamedTextColor.GRAY));
        if (dawn <= LONGEST + 1e-9) b.add(btn("Camp till the morning (" + Hud.hours(dawn) + ")", String.format(Locale.ROOT, "till %02d:00", DAWN), x -> { say(x, camp(pl, x, dawn, pl.rnd)); Travel.menu(pl, x); }));
        b.add(btn("Camp 8 h", "a full rest for whoever sleeps it through: the healing rate counts 8 hours unbroken", x -> { say(x, camp(pl, x, 8, pl.rnd)); Travel.menu(pl, x); }));
        b.add(btn("Another length", "1 to " + LONGEST + " hours", x -> Menus.ask(x, "Camp here", "How many hours?",
                List.of(Ui.In.numberRange("h", Component.text("Hours"), 1, LONGEST).step(1).initial(4).build()),
                Menus.form("Camp", "the hours pass", (v, y) -> { say(y, camp(pl, y, Math.round(v.getFloat("h")), pl.rnd)); Travel.menu(pl, y); }), y -> menu(pl, y))));
        for (int i = 0; i < cs.size(); i++) {
            if (!able(cs.get(i))) continue;
            Part next = Part.values()[(parts.get(i).ordinal() + 1) % Part.values().length];
            UUID id = ids.get(i);
            b.add(btn(cs.get(i).name + ": " + parts.get(i).word, "click: " + next.word, x -> { chosen.put(id, next); menu(pl, x); }));
        }
        if (!Travel.fire) b.add(btn("Make a fire", "an hour to gather wood", x -> { say(x, Travel.light(pl, x, pl.rnd)); if (Travel.scene.isEmpty()) menu(pl, x); else Travel.menu(pl, x); }));
        Menus.menu(p, "Camp here", lines, b, x -> Travel.menu(pl, x));
    }
}
