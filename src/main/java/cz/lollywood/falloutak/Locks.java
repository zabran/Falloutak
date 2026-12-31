package cz.lollywood.falloutak;

import com.google.gson.Gson;
import com.google.gson.JsonParser;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.line;
import static cz.lollywood.falloutak.Menus.say;
import static cz.lollywood.falloutak.Menus.tellGm;

/**
 * TODO 136, OPENING LOCKS (Lore `09e` §2; Marek 12-16, the 68th: *"lock-picking is supposed to be part of sneak ... player either finds key/combination (mechanical combination lock), or need to lock pick it with high
 * enough sneak, or need to break in with hand tools and crafting (for cabinet), or need power cutter with power"*; the 69th: *"look up a few lock types and add different skill numbers for each. Also, there could be
 * another option of player finding the key/code, or guessing the code (for example birthdates are trivial to guess)"*; the 70th: *"Picking by lock type - agreed."*).
 * <ul>
 *   <li><b>the locks</b> ({@link Lock}): how hard to pick (Sneak) and how long; a dead electronic one never;</li>
 *   <li><b>the ways in</b>: the KEY looked for in the home (Survival {@value #SEARCH}, an hour, once: it lies there {@value #KEY} times in a hundred; else their papers), a dial's CODE tried from the family's dates
 *   (with their papers, once: a date {@value #DATE} times in a hundred), PICKED (each of the party once a day), a cabinet FORCED (Crafting {@value #FORCE}, a crowbar and a hammer, half an hour, loud), anything CUT
 *   (Crafting {@value #FORCE}, a powered blade, an hour, loud); each below its need by the common law ({@link Try}), and a fumble costs: a pick broken off in the lock shuts it to every key and pick, the bar and the
 *   blade slip and hurt him;</li>
 *   <li><b>the boxes</b> ({@link Box}): the law had every gun locked away, so who scavenges a town's houses comes on a gun cabinet now and then, seldom a safe ({@link #find}): the guns people had
 *   ({@link #GUNS}, the register's counts), dry and hardly worn, with some of their rounds; a crew only tells where it stands. It waits there until somebody opens it. The GM can put a lock on any owned chest
 *   ({@link Chests.Owned#lock}).</li>
 * </ul>
 * The real numbers behind it: the note; the rates here [mine, EXAMPLE].
 */
final class Locks {
    private Locks() {}

    static final String FILE = "locks.json";

    /** The needs and minutes AGREED in the 70th. */
    enum Lock {
        WAFER("wafer", "a wafer lock", 50, 5), CYLINDER("cylinder", "a cylinder lock", 75, 15), DOUBLE_BIT("double-bit", "a double-bit safe lock", 125, 60),
        DIAL("dial", "a dial lock", 150, 120), ELECTRONIC("electronic", "an electronic lock, dead since the pulse", 0, 0);

        final String key, text;
        final int need, minutes;

        Lock(String key, String text, int need, int minutes) { this.key = key; this.text = text; this.need = need; this.minutes = minutes; }

        static Lock of(String key) { for (Lock l : values()) if (l.key.equals(key)) return l; return null; }
    }

    static final double SEARCH = 40, FORCE = 50, KEY = 40, DATE = 23;
    /** A person's hour in a town's houses comes on a locked box so often on full ground (~2 000 of them in ~52 000 homes, a home four hours), this share of them a safe. */
    static final double RATE = 0.01, SAFES = 0.05;
    /** Of a hundred cabinets: old ones with a wafer lock, those with an electronic one (the rest double-bit); of a hundred safes: with a dial. */
    static final double WAFERS = 20, ELECTRONICS = 10, DIALS = 50;
    /** The danger of so many hours more is drawn when the whole street hears it. */
    static final double LOUD_H = 4;

    /** What people had at home, by the register's counts (`09e` §2, thousands of the district). */
    static final Map<String, Double> GUNS = new LinkedHashMap<>();
    static {
        Object[] g = {"9mm pistol", 5.2, "Hunting rifle", 4.0, "Double-barrel shotgun", 2.3, "Over-under shotgun", 2.2, ".22 rifle", 1.7, ".357 revolver", 1.0, "7.62 assault rifle", 0.6, "5.56 assault carbine", 0.4,
                "Pump shotgun", 0.73, "2040s pistol", 0.4, "2040s rifle", 0.2, "2040s auto-shotgun", 0.15, "Laser pistol", 0.05};
        for (int i = 0; i < g.length; i += 2) GUNS.put((String) g[i], (Double) g[i + 1]);
    }

    static final class Box {
        int id, sector = -1;
        String lock = "", chest = "";
        boolean safe, searched, papers, tried, jammed;
        long seed;
        /** Who worked at it on which day ({@code character's name → day}). */
        Map<String, Integer> day = new LinkedHashMap<>();

        Lock lock() { return Lock.of(lock); }

        String name() { return chest.isEmpty() ? safe ? "a safe" : "a gun cabinet" : "the chest"; }
    }

    static final class St { List<Box> boxes = new ArrayList<>(); int next = 1; }

    static St st = new St();
    static Path file;

    static void load(Path folder) {
        file = folder.resolve(FILE);
        st = new St();
        try {
            String t = Store.readText(file);
            if (t != null) { St s = new Gson().fromJson(JsonParser.parseString(t), St.class); if (s != null) st = s; }
        } catch (Exception e) { st = new St(); }
        if (st.boxes == null) st.boxes = new ArrayList<>();
    }

    static void save() { if (file != null) Store.save(file, new Gson().toJsonTree(st).getAsJsonObject()); }

    // ------------------------------------------------------------------ the finds
    /** {@code hours} (all their hours together) in the houses of a sector: the boxes come on. {@code urban}: its share of built ground; {@code stock}: what is left unsearched. */
    static List<Box> find(int sector, double hours, double urban, double stock, Random rnd) {
        List<Box> l = new ArrayList<>();
        double mean = RATE * hours * urban * stock;
        for (double left = mean; left > 0; left--) if (rnd.nextDouble() < Math.min(1, left)) {
            Box b = new Box();
            b.id = st.next++;
            b.sector = sector;
            b.safe = rnd.nextDouble() < SAFES;
            double u = 100 * rnd.nextDouble();
            b.lock = (b.safe ? u < DIALS ? Lock.DIAL : Lock.DOUBLE_BIT : u < WAFERS ? Lock.WAFER : u < WAFERS + ELECTRONICS ? Lock.ELECTRONIC : Lock.DOUBLE_BIT).key;
            b.seed = rnd.nextLong();
            st.boxes.add(b);
            l.add(b);
        }
        if (!l.isEmpty()) save();
        return l;
    }

    /** " In a house stands a gun cabinet, shut by a double-bit safe lock." */
    static String told(List<Box> l) {
        StringBuilder s = new StringBuilder();
        for (Box b : l) s.append(" In one of the houses stands ").append(b.name()).append(", shut by ").append(b.lock().text).append(".");
        return s.toString();
    }

    static List<Box> here(int sector) { List<Box> l = new ArrayList<>(); for (Box b : st.boxes) if (b.sector == sector && b.chest.isEmpty()) l.add(b); return l; }

    /** Those one knows of, by the nearest place: "a gun cabinet at Telč (a double-bit safe lock)". */
    static List<String> known() {
        List<String> l = new ArrayList<>();
        if (Travel.map != null) for (Box b : st.boxes) if (b.chest.isEmpty()) {
            WorldMap.Place q = Travel.map.nearest(b.sector / Travel.map.w + 0.5, b.sector % Travel.map.w + 0.5);
            l.add(b.name() + " near " + (q == null ? "nowhere" : q.name()) + " (" + b.lock().text + ")");
        }
        return l;
    }

    // ------------------------------------------------------------------ what is in them
    record Gun(String name, double cond, int rounds) {}

    /** One to four guns in a cabinet (1.6 the mean), ten to twenty in a safe, each with some of its rounds. */
    static List<Gun> guns(Box b) {
        Random r = new Random(b.seed);
        double u = r.nextDouble();
        int n = b.safe ? 10 + r.nextInt(11) : u < 0.6 ? 1 : u < 0.85 ? 2 : u < 0.95 ? 3 : 4;
        double all = GUNS.values().stream().mapToDouble(x -> x).sum();
        List<Gun> l = new ArrayList<>();
        for (int k = 0; k < n; k++) {
            double v = r.nextDouble() * all;
            String name = "";
            for (var e : GUNS.entrySet()) { v -= e.getValue(); name = e.getKey(); if (v <= 0) break; }
            l.add(new Gun(name, 60 + r.nextInt(36), 5 + r.nextInt(36)));
        }
        return l;
    }

    /** The factory load a gun of the old world lay with, or null (an energy gun's cells ran flat). */
    static Production.Design load(Battle.Weapon w) {
        Production.Design best = null;
        for (Production.Design d : Production.DESIGNS.values())
            if (d.category.equals(w.ammoKind) && d.needs.isEmpty() && d.tier >= 3 && (best == null || d.tier < best.tier || d.tier == best.tier && d.rarity < best.rarity)) best = d;
        return best;
    }

    static List<ItemStack> loot(Box b) {
        List<ItemStack> l = new ArrayList<>();
        for (Gun g : guns(b)) {
            Production.Design d = null;
            for (Production.Design x : Production.DESIGNS.values()) if (x.name.equals(g.name()) && Battle.GEAR.containsKey(x.name)) d = x;
            Battle.Weapon w = Battle.GEAR.get(g.name());
            if (d == null || w == null) continue;
            l.add(Items.made(d, 1, g.cond()));
            Production.Design r = load(w);
            if (r != null) l.add(Items.made(r, g.rounds(), 100));
        }
        return l;
    }

    // ------------------------------------------------------------------ the ways in ("! why" = cannot; "" = open; else what came of it)
    /** One of them has such a thing with him: a named thing or an assembled one. */
    static boolean has(List<Player> ps, java.util.function.Predicate<String> name) {
        for (Player p : ps) for (Map.Entry<String, Integer> e : Items.carried(p).entrySet()) {
            String[] t = Items.thing(e.getKey());
            Production.Design d = Items.made(e.getKey());
            if (e.getValue() > 0 && (t != null && name.test(t[3]) || d != null && name.test(d.name))) return true;
        }
        return false;
    }

    static boolean bar(String n) { Battle.Weapon w = Battle.GEAR.get(n); return n.equals("Hand tools") || w != null && w.skill.equals("Hammers") && !n.equals("Club") && !n.equals("Stone hammer") && !n.equals("War flail"); }

    static boolean blade(String n) { return n.equals("Ripper") || n.equals("Cutter laser") || n.equals("Plasma saber"); }

    /** The lock a character may work at today: each once a day (a failed try tells him nothing new until he has slept on it). */
    static boolean free(Box b, String who, int day) { return b.day.getOrDefault(who, Integer.MIN_VALUE) < day; }

    static String search(Box b, Character c, double survival, Random rnd) {
        if (b.searched) return "! the house has been searched";
        b.searched = true;
        if (!Try.at(c, survival, SEARCH, rnd).ok()) return "Drawers, tins, behind the pictures: nothing.";
        Random r = new Random(b.seed ^ 0x4B4559L);
        if (b.lock() != Lock.ELECTRONIC && !b.jammed && 100 * r.nextDouble() < KEY) return "";
        b.papers = true;
        return b.lock() == Lock.DIAL ? "No note with the code, but their papers are here: names, birthdays, a wedding." : "The key is not here.";
    }

    static String guess(Box b) {
        if (b.lock() != Lock.DIAL) return "! no code opens it";
        if (!b.papers) return "! whose birthday? Search the house first";
        if (b.tried) return "! you have tried every date of theirs";
        b.tried = true;
        return 100 * new Random(b.seed ^ 0x44415445L).nextDouble() < DATE ? "" : "Every birthday, the wedding, the dog's: it does not turn.";
    }

    static String pick(Box b, Character c, double sneak, int day, Random rnd) {
        if (b.lock().need <= 0) return "! no pick opens it: its power is gone";
        if (b.jammed) return "! a pick is broken off in it";
        if (!free(b, c.name, day)) return "! " + c.name + " has tried it today";
        b.day.put(c.name, day);
        Try.Roll r = Try.at(c, sneak, b.lock().need, rnd);
        if (r.ok()) return "";
        if (r.fumble()) b.jammed = true;
        return (r.fumble() ? "The pick snaps and stays in the lock: no key and no pick will open it now." : "The lock does not give.") + r.text("Sneak");
    }

    static String force(Box b, Character c, double crafting, boolean tools, int day, Random rnd) {
        if (b.safe) return "! a safe laughs at a crowbar: it must be cut";
        if (!tools) return "! a crowbar and a heavy hammer first (hand tools)";
        if (!free(b, c.name, day)) return "! " + c.name + " has tried it today";
        b.day.put(c.name, day);
        Try.Roll r = Try.at(c, crafting, FORCE, rnd);
        return r.ok() ? "" : "The whole street has heard it, and the door still holds" + (r.fumble() ? "; the bar slips and takes his hand with it: " + Try.pain(c, r) : "") + "." + r.text("Crafting");
    }

    static String cut(Box b, Character c, double crafting, boolean blade, int day, Random rnd) {
        if (!blade) return "! a powered blade first (a Ripper, a Cutter laser)";
        if (!free(b, c.name, day)) return "! " + c.name + " has tried it today";
        b.day.put(c.name, day);
        Try.Roll r = Try.at(c, crafting, FORCE, rnd);
        return r.ok() ? "" : "Sparks and a groove, not through yet" + (r.fumble() ? "; the blade jumps at him: " + Try.pain(c, r) : "") + "." + r.text("Crafting");
    }

    // ------------------------------------------------------------------ in play
    /** {@code hours} of the party's time at it; on the world map something may come, the likelier after a noise. */
    static String spend(FalloutakPlugin pl, Player p, Box b, double hours, boolean loud, Random rnd) {
        StringBuilder out = new StringBuilder();
        List<Player> ps = Travel.party(p);
        List<Character> cs = new ArrayList<>();
        for (Player q : ps) cs.add(pl.character(q));
        Character lead = pl.character(p);
        boolean road = b.chest.isEmpty() && Travel.map != null && !Double.isNaN(Travel.pi);
        Travel.Walk wk = road ? Travel.stay(hours + (loud ? LOUD_H : 0), lead.hourOfDay(), Travel.geiger(pl, ps), rnd) : null;
        for (Character c : cs) {
            String r = Hud.pass(c, (int) Math.max(1, Math.round(hours * 60)));
            if (r != null) out.append(" ").append(c.name).append(": ").append(r).append(".");
        }
        if (wk != null && !wk.encs().isEmpty()) {
            out.append(" ").append(loud ? "Somebody heard you." : "Something comes.");
            Travel.meet(wk.encs(), cs, lead, rnd, out);
        }
        Travel.save();
        return out.toString();
    }

    /** What a try came to: open, its things to him who opened it and the check's XP. */
    static String done(FalloutakPlugin pl, Player p, Box b, String r, int need, String how) {
        save();
        if (r.startsWith("!")) return r;
        if (!r.isEmpty()) return r;
        st.boxes.remove(b);
        save();
        String xp = need <= 0 ? "" : " " + pl.roster.award(p, need, "a lock " + how + " (the check, difficulty " + need + ")");
        if (!b.chest.isEmpty()) {
            Chests.Owned o = pl.chests.store.chests.get(b.chest);
            if (o != null) { o.lock = ""; pl.chests.save(); }
            return "It is open." + xp;
        }
        List<ItemStack> l = loot(b);
        Loot.give(p, l);
        tellGm("locks: " + pl.character(p).name + " opened " + b.name() + " " + Travel.where() + " (" + how + "): " + guns(b).stream().map(g -> g.name() + " " + Math.round(g.cond()) + " %").toList());
        return "It is open: " + Arena.spoilsText(l) + "." + xp;
    }

    static Box ofChest(String key, String lock) {
        for (Box b : st.boxes) if (b.chest.equals(key)) return b;
        Box b = new Box();
        b.id = st.next++; b.chest = key; b.lock = lock; b.seed = new Random(key.hashCode()).nextLong();
        st.boxes.add(b);
        save();
        return b;
    }

    static void page(FalloutakPlugin pl, Player p, Box b, java.util.function.Consumer<Player> back) {
        if (!st.boxes.contains(b)) { back.accept(p); return; }
        Character c = pl.character(p);
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> bs = new ArrayList<>();
        Lock k = b.lock();
        List<Player> ps = Travel.party(p);
        String it = b.name().replaceFirst("^(a|the) ", "");
        lines.add(line("The " + it + ": " + k.text + (b.jammed ? " with a pick broken off in it" : "") + (b.safe ? ", steel a hand's breadth thick" : "") + ".", NamedTextColor.WHITE));
        if (!free(b, c.name, c.day())) lines.add(line("You have worked at it today: another of you, or tomorrow.", NamedTextColor.GRAY));
        java.util.function.BiConsumer<Player, String> go = (x, s) -> { say(x, s); if (Travel.scene.isEmpty()) { if (st.boxes.contains(b)) page(pl, x, b, back); else back.accept(x); } };
        if (!b.searched) bs.add(btn("Look for the key", "an hour through the house, once: Survival " + Math.round(c.skill("Survival")) + " against " + Math.round(SEARCH) + ", " + Try.odds(c.skill("Survival"), SEARCH) + "; it may not be there", x -> {
            String r = search(b, c, c.skill("Survival"), pl.rnd);
            go.accept(x, r.startsWith("!") ? r : (r.isEmpty() ? "You have it! " : "") + done(pl, x, b, r, 0, "with its key") + spend(pl, x, b, 1, false, pl.rnd));
        }));
        if (k == Lock.DIAL && b.papers && !b.tried) bs.add(btn("Try their birthdays", "an hour at the dial: people choose dates", x -> { String r = guess(b); go.accept(x, r.startsWith("!") ? r : done(pl, x, b, r, 0, "by its code") + spend(pl, x, b, 1, false, pl.rnd)); }));
        if (k.need > 0 && !b.jammed) {
            double sk = c.skill("Sneak") + Feats.fingers(c);
            bs.add(btn("Pick it", "Sneak " + Math.round(sk) + " against " + k.need + ", " + Try.odds(sk, k.need) + "; " + Hud.hours(k.minutes / 60.0) + ", quiet", x -> {
                String r = pick(b, c, sk, c.day(), pl.rnd);
                go.accept(x, r.startsWith("!") ? r : done(pl, x, b, r, k.need, "picked") + spend(pl, x, b, k.minutes / 60.0, false, pl.rnd));
            }));
        }
        double cr = c.skill("Crafting");
        if (!b.safe) bs.add(btn("Force it", "Crafting " + Math.round(cr) + " against " + Math.round(FORCE) + ", " + Try.odds(cr, FORCE) + "; a crowbar and a hammer, half an hour, everybody hears it", x -> {
            String r = force(b, c, cr, has(ps, Locks::bar), c.day(), pl.rnd);
            go.accept(x, r.startsWith("!") ? r : done(pl, x, b, r, (int) FORCE, "forced") + spend(pl, x, b, 0.5, true, pl.rnd));
        }));
        bs.add(btn("Cut it open", "Crafting " + Math.round(cr) + " against " + Math.round(FORCE) + ", " + Try.odds(cr, FORCE) + "; a powered blade (a Ripper, a Cutter laser), an hour, everybody hears it", x -> {
            String r = cut(b, c, cr, has(ps, Locks::blade), c.day(), pl.rnd);
            go.accept(x, r.startsWith("!") ? r : done(pl, x, b, r, (int) FORCE, "cut open") + spend(pl, x, b, 1, true, pl.rnd));
        }));
        Menus.menu(p, "A locked " + it, lines, bs, back);
    }

    /** The locked boxes in the houses where the party stands: a button each. */
    static void buttons(FalloutakPlugin pl, List<Ui.Btn> b, java.util.function.Consumer<Player> back) {
        if (Travel.map == null || Double.isNaN(Travel.pi)) return;
        int[] c = Travel.cell(Travel.pi, Travel.pj);
        for (Box x : here(c[0] * Travel.map.w + c[1])) b.add(btn("The locked " + x.name().substring(2), x.lock().text + ", in one of the houses here", y -> page(pl, y, x, back)));
    }
}
