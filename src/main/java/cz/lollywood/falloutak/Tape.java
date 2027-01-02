package cz.lollywood.falloutak;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.math.BigDecimal;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * A FIGHT AS IT WAS, SO THAT THE GM CAN CHANGE WHAT HAS HAPPENED (the 236th and 237th, 12-28: *"I need as GM some tools as to change what has happened"*; *"yes, these sound like good idea. And also
 * a button to return player's current turn at start"*). Three tools on one page of the GM's:
 * <ul>
 * <li><b>the last {@value #KEEP} deeds</b>, each with its roll: turned into a critical hit, a hit, a miss or a critical failure; its harm is taken back from whom it struck, and a new hit is reckoned
 * by the game's own code with the GM's dice; the AP and the rounds stay paid;</li>
 * <li><b>one player's turn from its start</b>: his place, AP, ammunition, pack and wounds, and everything he did to others this turn; what the others did meanwhile stays;</li>
 * <li><b>the whole fight back at the start of a turn</b> (the last {@value #TURNS}): everybody's places, wounds, AP, packs, the clouds, the things on the ground, the dead stand up.</li>
 * </ul>
 * How: a {@link Moment} is every field of the fight, its figures and its players at one time (read by reflection, so a new field is in it by itself); a deed keeps the moment before it and after it;
 * taking a deed back adds their difference to what is now, so what came later stays. What it cannot put back: blocks broken, a ride somebody got on or off since, a fight that is over.
 */
final class Tape {
    static final int KEEP = 10, TURNS = 6;

    // ------------------------------------------------------------------ the copy of an object's fields
    /** Not copied: what ties the objects together and what is only the screen's. */
    private static final Set<String> SKIP = Set.of("Fight.tape", "Fight.task", "Fight.pending", "Fight.onLeave", "Fight.onEnd", "Fight.settle", "Fight.plan", "State.fight", "State.targets", "State.dummies",
            "State.pending", "State.then", "State.dual", "State.struck", "State.bar", "State.task", "State.lastLeft", "State.lastRight", "State.lastShown", "State.lastEventAt", "State.lastBarText", "State.lastEvent", "State.seat", "State.flight", "State.clouds", "Work.cells");
    /** What an attack spends or wears out: it stays paid when the GM changes its roll. */
    private static final Set<String> PAID = Set.of("State.ap", "State.apAtAnchor", "State.legs", "State.ammo", "State.reserve", "State.used", "State.heat", "State.health", "State.fired", "State.mode", "State.steadyFirst", "State.free",
            "State.fusionShots", "State.landed", "State.quick", "State.held", "State.steadied", "State.smokeRound", "Target.ap", "Target.ammo", "Target.reserve", "Target.gunHealth", "Target.secondCond", "Target.secondAmmo", "Target.heat", "Target.stance");
    /** The changing things inside the lists: the same object stays, its fields go back. */
    private static final Set<Class<?>> PARTS = Set.of(Combat.Heat.class, Zones.Zone.class, Battle.Trap.class, Battle.Wall.class, Battle.Talk.class, Production.Building.class, Production.Drone.class, Chase.Land.class, Ground.Work.class);
    /** The same for everybody, or never changed inside a fight: the reference is enough ({@code TapeTest} names whatever is in neither list). */
    static final Set<Class<?>> SHARED = Set.of(Battle.Weapon.class, Data.TrapDef.class, Battle.Target.class);

    static boolean known(Class<?> k) { return PARTS.contains(k) || SHARED.contains(k) || k.isRecord() || k.isEnum() || !k.getName().startsWith("cz.lollywood"); }

    private static final Map<Class<?>, List<Field>> FIELDS = new HashMap<>();

    static List<Field> fields(Class<?> k) {
        return FIELDS.computeIfAbsent(k, x -> {
            List<Field> l = new ArrayList<>();
            for (Field f : x.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) || f.isSynthetic() || SKIP.contains(key(f))) continue;
                f.setAccessible(true);
                l.add(f);
            }
            return l;
        });
    }

    private static String key(Field f) { return f.getDeclaringClass().getSimpleName() + "." + f.getName(); }

    private record Part(Object of, Map<Field, Object> is) {}

    static Map<Field, Object> take(Object o) {
        Map<Field, Object> m = new LinkedHashMap<>();
        try { for (Field f : fields(o.getClass())) m.put(f, copy(f.get(o))); } catch (IllegalAccessException e) { throw new IllegalStateException(e); }
        return m;
    }

    private static Object copy(Object v) {
        if (v == null) return null;
        if (PARTS.contains(v.getClass())) return new Part(v, take(v));
        if (v instanceof ItemStack i) return i.clone();
        if (v instanceof Location l) return l.clone();
        if (v instanceof int[] a) return a.clone();
        if (v instanceof double[] a) return a.clone();
        if (v instanceof ItemStack[] a) { ItemStack[] b = a.clone(); for (int i = 0; i < b.length; i++) if (b[i] != null) b[i] = b[i].clone(); return b; }
        if (v instanceof Map<?, ?> m) { Map<Object, Object> n = new LinkedHashMap<>(); m.forEach((k, x) -> n.put(k, copy(x))); return n; }
        if (v instanceof Set<?> s) return new LinkedHashSet<>(s);
        if (v instanceof Collection<?> s) { List<Object> n = new ArrayList<>(); for (Object x : s) n.add(copy(x)); return n; }
        return v;
    }

    /** The copy's own copy, ready to be put into the fight; {@code id}: a figure that stood up again has a new number. */
    private static Object out(Object v, Map<UUID, UUID> id) {
        if (v == null) return null;
        if (v instanceof UUID u) return now(u, id);
        if (v instanceof Part p) { put(p.of(), p.is(), id, Set.of()); return p.of(); }
        if (v instanceof Battle.TurnBlock t) return new Battle.TurnBlock(t.party(), new ArrayList<>(t.who().stream().map(u -> now(u, id)).toList()));
        if (v instanceof Battle.Landed l) return new Battle.Landed(l.name(), l.at(), l.in() == null ? null : now(l.in(), id), l.tag(), l.mark());
        if (v instanceof Map<?, ?> m) { Map<Object, Object> n = new LinkedHashMap<>(); m.forEach((k, x) -> n.put(out(k, id), out(x, id))); return n; }
        if (v instanceof Set<?> s) { Set<Object> n = new LinkedHashSet<>(); for (Object x : s) n.add(out(x, id)); return n; }
        if (v instanceof List<?> s) { List<Object> n = new ArrayList<>(); for (Object x : s) n.add(out(x, id)); return n; }
        return copy(v);
    }

    static UUID now(UUID u, Map<UUID, UUID> id) { for (int i = 0; i < 50 && id.containsKey(u); i++) u = id.get(u); return u; }

    /** The object as the copy says. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    static void put(Object o, Map<Field, Object> m, Map<UUID, UUID> id, Set<String> not) {
        try {
            for (Map.Entry<Field, Object> e : m.entrySet()) {
                Field f = e.getKey();
                if (not.contains(key(f))) continue;
                Object v = out(e.getValue(), id), is = f.get(o);
                if (is == v) continue;
                if (is instanceof Map a && v instanceof Map b && open(a)) { a.clear(); a.putAll(b); }
                else if (is instanceof Collection a && v instanceof Collection b && open(a)) { a.clear(); a.addAll(b); }
                else if (!Modifier.isFinal(f.getModifiers())) f.set(o, v instanceof Collection<?> c && Deque.class.isAssignableFrom(f.getType()) ? new ArrayDeque<>(c) : v);
            }
        } catch (IllegalAccessException e) { throw new IllegalStateException(e); }
    }

    /** Can this one be written to: the constant lists ({@code List.of()}) are replaced, not filled. */
    private static boolean open(Object c) { String n = c.getClass().getName(); return !n.contains("Immutable") && !n.contains("Unmodifiable") && !n.contains("Collections$"); }

    /** What went from {@code from} to {@code to}, done to {@code o} as it is now: numbers by the difference, lists and sets by what came and went, anything else as {@code to} says. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    static void change(Object o, Map<Field, Object> from, Map<Field, Object> to, Map<UUID, UUID> id, Set<String> not) {
        try {
            for (Field f : from.keySet()) {
                if (not.contains(key(f))) continue;
                Object a = from.get(f), b = to.get(f);
                if (same(a, b)) continue;
                Object is = f.get(o);
                if (a instanceof Part pa && b instanceof Part pb && pa.of() == pb.of()) { change(pa.of(), pa.is(), pb.is(), id, Set.of()); continue; }
                if (is instanceof Map m && a instanceof Map ma && b instanceof Map mb && open(m)) {
                    Set<Object> keys = new LinkedHashSet<>(ma.keySet());
                    keys.addAll(mb.keySet());
                    for (Object k : keys) {
                        Object x = ma.get(k), y = mb.get(k), kn = out(k, id);
                        if (same(x, y)) continue;
                        if (x instanceof Part px && y instanceof Part py && px.of() == py.of()) change(px.of(), px.is(), py.is(), id, Set.of());
                        else if (!mb.containsKey(k)) m.remove(kn);
                        else m.put(kn, m.get(kn) instanceof Number n && x instanceof Number p && y instanceof Number q ? sum(n, p, q) : out(y, id));
                    }
                } else if (is instanceof Collection c && a instanceof Collection ca && b instanceof Collection cb && open(c)) {
                    for (Object x : ca) if (cb.stream().noneMatch(y -> same(x, y))) c.remove(out(x, id));
                    for (Object y : cb) if (ca.stream().noneMatch(x -> same(x, y))) c.add(out(y, id));
                } else if (Modifier.isFinal(f.getModifiers())) continue;
                else if (is instanceof Number n && a instanceof Number p && b instanceof Number q) f.set(o, sum(n, p, q));
                else f.set(o, out(b, id));
            }
        } catch (IllegalAccessException e) { throw new IllegalStateException(e); }
    }

    private static Object sum(Number is, Number from, Number to) {
        if (is instanceof Integer) return is.intValue() + to.intValue() - from.intValue();
        if (is instanceof Long) return is.longValue() + to.longValue() - from.longValue();
        return is.doubleValue() + to.doubleValue() - from.doubleValue();
    }

    private static boolean same(Object a, Object b) {
        if (a instanceof Part x && b instanceof Part y) {
            if (x.of() != y.of()) return false;
            for (Field f : x.is().keySet()) if (!same(x.is().get(f), y.is().get(f))) return false;
            return true;
        }
        return Objects.deepEquals(a, b);
    }

    // ------------------------------------------------------------------ a character, by what is saved of him
    static JsonElement sheet(Character c) { return Store.GSON.toJsonTree(c); }

    /** The same difference on a saved sheet. */
    static JsonElement change(JsonElement from, JsonElement to, JsonElement is) {
        if (Objects.equals(from, to)) return is;
        if (is == null || Objects.equals(is, from)) return to;
        if (number(from) && number(to) && number(is)) return new JsonPrimitive(is.getAsBigDecimal().add(to.getAsBigDecimal()).subtract(from.getAsBigDecimal()));
        if (from instanceof JsonObject a && to instanceof JsonObject b && is instanceof JsonObject c) {
            JsonObject r = new JsonObject();
            Set<String> keys = new LinkedHashSet<>(c.keySet());
            keys.addAll(b.keySet());
            for (String k : keys) {
                if (a.has(k) && !b.has(k)) continue;
                JsonElement v = !a.has(k) && b.has(k) ? b.get(k) : a.has(k) ? change(a.get(k), b.get(k), c.get(k)) : c.get(k);
                if (v != null) r.add(k, v);
            }
            return r;
        }
        if (from instanceof JsonArray a && to instanceof JsonArray b && is instanceof JsonArray c) {
            JsonArray r = new JsonArray();
            if (a.size() == b.size() && b.size() == c.size()) { for (int i = 0; i < a.size(); i++) r.add(change(a.get(i), b.get(i), c.get(i))); return r; }
            for (JsonElement x : c) if (!a.contains(x) || b.contains(x)) r.add(x);
            for (JsonElement y : b) if (!a.contains(y)) r.add(y);
            return r;
        }
        return to;
    }

    private static boolean number(JsonElement e) {
        if (!(e instanceof JsonPrimitive p) || !p.isNumber()) return false;
        try { return new BigDecimal(p.getAsString()) != null; } catch (NumberFormatException x) { return false; }   // NaN, Infinity
    }

    /** The character is what the sheet says; what is not saved of him stays as it is. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    static void wear(Character c, JsonElement sheet) {
        Character d = Store.GSON.fromJson(sheet, Character.class);
        try {
            for (Field f : Character.class.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) || Modifier.isTransient(f.getModifiers()) || f.isSynthetic()) continue;
                f.setAccessible(true);
                Object v = f.get(d), is = f.get(c);
                if (!Modifier.isFinal(f.getModifiers())) f.set(c, v);
                else if (is instanceof Map a && v instanceof Map b) { a.clear(); a.putAll(b); }
                else if (is instanceof Collection a && v instanceof Collection b) { a.clear(); a.addAll(b); }
                else if (is instanceof int[] a && v instanceof int[] b) System.arraycopy(b, 0, a, 0, Math.min(a.length, b.length));
                else if (is instanceof double[] a && v instanceof double[] b) System.arraycopy(b, 0, a, 0, Math.min(a.length, b.length));
            }
        } catch (IllegalAccessException e) { throw new IllegalStateException(e); }
    }

    // ------------------------------------------------------------------ a moment of the fight
    static final class One { Battle.State state; Map<Field, Object> is; Character of; JsonElement sheet; ItemStack[] pack; Location at; Object seat, flight; }

    static final class Moment {
        int round;
        String what = "";
        Map<Field, Object> fight;
        final Map<Battle.Target, Map<Field, Object>> figures = new IdentityHashMap<>();
        final Map<Battle.Target, Location> places = new IdentityHashMap<>();
        final Map<UUID, One> players = new LinkedHashMap<>();
        List<Object> zones = List.of();
        final Map<UUID, Map.Entry<ItemStack, Location>> ground = new LinkedHashMap<>();
        /** How many deeds the tape had heard by then. */
        int deeds;
    }

    /** One deed: somebody's action or one of a figure's steps with a roll. {@code again}: the same attack once more, by the game's own code. */
    static final class Deed {
        int no, round;
        UUID player;
        Battle.Target figure;
        String who = "", what = "", said = "", changed = "";
        Moment before, after;
        Combat.Roll roll;
        Runnable again;
        /** The HP it took from everybody together (a burst's rounds hit on a roll that missed, too). */
        int harm;
        String line() { return no + ". round " + round + ": " + who + ", " + what + (roll == null ? "" : " (" + roll.chance() + " %, rolled " + roll.d100() + ": " + result(roll) + (harm > 0 ? "; " + harm + " HP of harm" : "") + ")") + (changed.isEmpty() ? "" : " → " + changed); }
    }

    /** The four results as a fight calls them. */
    static String name(String r) { return r.equals(Capers.HIT) ? "a hit" : r.equals(Capers.MISS) ? "a miss" : r; }

    static String result(Combat.Roll r) { return r.crit() ? "a critical hit" : r.hit() ? "a hit" : r.critFail() ? "a critical failure" : "a miss"; }

    final List<Deed> deeds = new ArrayList<>();
    final List<Moment> turns = new ArrayList<>();
    /** Who stood up again: his old number → his new one. */
    final Map<UUID, UUID> id = new HashMap<>();
    private final Map<Battle.Target, Object> bodies = new IdentityHashMap<>();
    int heard;
    private Deed open;
    /** The deed under way, for the dice and the log (one fight acts at a time: everything runs on the server's one thread). */
    private static Tape live;

    static Moment moment(Battle b, Battle.Fight f, String what) {
        Moment m = new Moment();
        m.round = f.round;
        m.what = what;
        m.fight = take(f);
        m.deeds = f.tape.heard;
        for (Map.Entry<UUID, Battle.Target> e : f.targets.entrySet()) {
            m.figures.put(e.getValue(), take(e.getValue()));
            Entity le = Bukkit.getEntity(e.getKey());
            if (le != null) { m.places.put(e.getValue(), le.getLocation()); if (!e.getValue().dead) f.tape.bodies.computeIfAbsent(e.getValue(), k -> picture(le)); }
        }
        for (Player p : b.players(f)) {
            One o = new One();
            o.state = b.state(p);
            o.is = take(o.state);
            o.of = b.pl.character(p);
            o.sheet = sheet(o.of);
            o.pack = (ItemStack[]) copy(p.getInventory().getContents());
            o.at = p.getLocation();
            o.seat = o.state.seat;
            o.flight = o.state.flight;
            m.players.put(p.getUniqueId(), o);
        }
        List<Object> z = new ArrayList<>();
        for (Zones.Zone x : b.pl.zones.list) z.add(copy(x));
        m.zones = z;
        return m;
    }

    /** His body as it is, to be made again; the world keeps no such thing of who is not to be saved, so for this moment he is. */
    private static Object picture(Entity e) {
        return Battle.orElse(() -> {
            boolean kept = e.isPersistent();
            e.setPersistent(true);
            try { return e.createSnapshot(); } finally { e.setPersistent(kept); }
        }, () -> null);
    }

    /** The things lying about: only a turn's start needs them. */
    private static void ground(Battle b, Battle.Fight f, Moment m) {
        List<Player> ps = b.players(f);
        if (!ps.isEmpty()) Battle.cosmetic(() -> { for (Item i : ps.get(0).getWorld().getEntitiesByClass(Item.class)) m.ground.put(i.getUniqueId(), Map.entry(i.getItemStack().clone(), i.getLocation())); });
    }

    // ------------------------------------------------------------------ what the fight tells it
    /** The start of a turn: kept. */
    static void turn(Battle b, Battle.Fight f, String what) {
        if (f == null || f.over) return;
        f.tape.close(b, f);
        Moment m = moment(b, f, what);
        ground(b, f, m);
        f.tape.turns.add(m);
        while (f.tape.turns.size() > TURNS) f.tape.turns.remove(0);
    }

    /** A deed begins: a player's (he pays for it) or a figure's next step. */
    static void begins(Battle b, Battle.Fight f, UUID player, Battle.Target figure, String who, String what) {
        if (f == null || f.over) return;
        Tape t = f.tape;
        t.close(b, f);
        if (t.turns.isEmpty()) turn(b, f, "the players' turn");
        Deed d = new Deed();
        d.round = f.round;
        d.player = player;
        d.figure = figure;
        d.who = who;
        d.what = what;
        d.before = moment(b, f, what);
        t.open = d;
        live = t;
        t.b = b;
        t.f = f;
        if (b.pl.isEnabled()) b.pl.getServer().getScheduler().runTask(b.pl, () -> { if (t.open == d) t.close(b, f); });   // what somebody does later is not its doing
    }

    private Battle b;
    private Battle.Fight f;

    /** The deed is done: kept when it had a roll or changed somebody. */
    void close(Battle b, Battle.Fight f) {
        Deed d = open;
        open = null;
        if (live == this) live = null;
        if (d == null) return;
        d.after = moment(b, f, d.what);
        if (d.roll == null && (d.player == null || !told(d))) return;
        d.harm = harm(d);
        d.no = ++heard;
        d.after.deeds = heard;
        deeds.add(d);
        while (deeds.size() > 4 * KEEP) deeds.remove(0);
    }

    private static int harm(Deed d) {
        int n = 0;
        for (Battle.Target t : d.before.figures.keySet()) if (d.after.figures.containsKey(t)) n += Math.max(0, (int) of(d.before.figures.get(t), "hp") - (int) of(d.after.figures.get(t), "hp"));
        for (UUID u : d.before.players.keySet()) if (d.after.players.containsKey(u))
            n += Math.max(0, d.before.players.get(u).sheet.getAsJsonObject().get("hp").getAsInt() - d.after.players.get(u).sheet.getAsJsonObject().get("hp").getAsInt());
        return n;
    }

    /** Did it do anything but cost him AP. */
    private static boolean told(Deed d) {
        for (Battle.Target t : d.before.figures.keySet()) if (d.after.figures.containsKey(t) && !d.before.figures.get(t).equals(d.after.figures.get(t))) return true;
        for (UUID u : d.before.players.keySet()) if (d.after.players.containsKey(u) && !d.before.players.get(u).sheet.equals(d.after.players.get(u).sheet)) return true;
        return !d.said.isEmpty();
    }

    /** The dice fell. A second roll inside one step is a deed of its own. */
    static void rolled(Combat.Roll r) {
        Tape t = live;
        if (t == null || t.open == null) return;
        Deed d = t.open;
        if (d.roll == null || d.player != null) { d.roll = r; return; }   // his second roll is the same deed (a weapon that rolls again)
        begins(t.b, t.f, d.player, d.figure, d.who, d.what);
        t.open.roll = r;
    }

    /** ... and what luck made of it. */
    static void fell(Combat.Roll r) { if (live != null && live.open != null) live.open.roll = r; }

    /** How the same attack is made once more: said before its roll; a figure's second attack in one step is a deed of its own. */
    static void again(Runnable r) {
        Tape t = live;
        if (t == null || t.open == null) return;
        Deed d = t.open;
        if (d.player == null && d.roll != null) begins(t.b, t.f, null, d.figure, d.who, d.what);
        t.open.again = r;
    }

    /** What the players read of it. */
    static void said(String text) {
        if (live == null || live.open == null) return;
        Deed d = live.open;
        if (d.said.length() < 400 && !d.said.contains(text)) d.said += (d.said.isEmpty() ? "" : " / ") + text;
    }

    /** The newest first. */
    List<Deed> last() { List<Deed> l = new ArrayList<>(); for (int i = deeds.size() - 1; i >= 0 && l.size() < KEEP; i--) l.add(deeds.get(i)); return l; }

    // ------------------------------------------------------------------ the figure's body
    static UUID number(Battle.Fight f, Battle.Target t) { for (Map.Entry<UUID, Battle.Target> e : f.targets.entrySet()) if (e.getValue() == t) return e.getKey(); return null; }

    static LivingEntity body(Battle.Fight f, Battle.Target t) { UUID u = number(f, t); return u != null && Bukkit.getEntity(u) instanceof LivingEntity le ? le : null; }

    /** He stands where he should and shows how he is; a body already gone is made again (and has a new number). */
    private static void stand(Battle b, Battle.Fight f, Battle.Target t, Location at) {
        UUID u = number(f, t);
        if (u == null) return;
        Entity e = Bukkit.getEntity(u);
        if (!t.dead && !t.escaped && (e == null || e.isDead()) && f.tape.bodies.get(t) instanceof org.bukkit.entity.EntitySnapshot s && at != null) {
            if (e != null) e.remove();
            Entity n = Battle.orElse(() -> s.createEntity(at), () -> null);
            if (n != null) {
                n.setPersistent(false);
                if (!n.getUniqueId().equals(u)) swap(b, f, u, n.getUniqueId());
                e = n;
            }
        }
        if (!(e instanceof LivingEntity le) || le.isDead()) return;
        if (at != null && at.getWorld() != null && !le.getLocation().equals(at)) le.teleport(at);
        b.label(le, t);
    }

    /** Everything in the fight that knew him by his old number. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void swap(Battle b, Battle.Fight f, UUID old, UUID u) {
        f.tape.id.put(old, u);
        List<Object> all = new ArrayList<>(f.targets.values());
        all.add(f);
        for (Player p : b.players(f)) all.add(b.state(p));
        try {
            for (Object o : all) for (Field x : fields(o.getClass())) {
                Object v = x.get(o);
                if (v instanceof UUID w && w.equals(old)) { if (!Modifier.isFinal(x.getModifiers())) x.set(o, u); }
                else if (v instanceof Map m && m.containsKey(old)) m.put(u, m.remove(old));
                else if (v instanceof List l && !l.isEmpty() && l.get(0) instanceof Battle.TurnBlock) l.replaceAll(k -> out(k, f.tape.id));
                else if (v instanceof List l && l.contains(old)) l.replaceAll(k -> old.equals(k) ? u : k);
                else if (v instanceof Set s && s.remove(old)) s.add(u);
            }
        } catch (IllegalAccessException e) { throw new IllegalStateException(e); }
    }

    // ------------------------------------------------------------------ 1. a deed changed
    /** Why the GM may not touch this fight now, or "". */
    static String not(Battle b, Battle.Fight f) {
        if (f == null) return "no fight is going on";
        return f.over || f.settled || b.players(f).isEmpty() ? "the fight is over" : "";
    }

    /** What the deed did is undone; {@code but}: not to him; {@code not}: these fields stay as they are. */
    static void back(Battle b, Battle.Fight f, Deed d, UUID but, Set<String> not) {
        for (Battle.Target t : d.before.figures.keySet()) {
            Map<Field, Object> was = d.before.figures.get(t), is = d.after.figures.get(t);
            if (is == null || !f.targets.containsValue(t) || was.equals(is) && !moved(d, t)) continue;
            change(t, is, was, f.tape.id, not);
            if (t.dead && (t.machine || t.cloud ? t.hp > 0 : t.hp >= -t.a[Rules.E]) && fellByWounds(f, t)) t.dead = false;   // dying is not dead
            Location at = moved(d, t) || body(f, t) == null || body(f, t).isDead() ? d.before.places.get(t) : body(f, t).getLocation();
            stand(b, f, t, d.figure == t ? body(f, t) == null ? at : body(f, t).getLocation() : at);
        }
        for (UUID u : d.before.players.keySet()) {
            One was = d.before.players.get(u), is = d.after.players.get(u);
            Player p = Bukkit.getPlayer(u);
            if (u.equals(but) || is == null || p == null || b.state(p) != was.state) continue;
            change(was.state, is.is, was.is, f.tape.id, not);
            if (!was.sheet.equals(is.sheet)) { wear(was.of, change(is.sheet, was.sheet, sheet(was.of))); b.pl.save(u); }
        }
        Set<Object> had = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        for (Object z : d.before.zones) had.add(((Part) z).of());
        for (Object z : d.after.zones) if (!had.contains(((Part) z).of())) b.pl.zones.list.remove(((Part) z).of());
    }

    private static boolean moved(Deed d, Battle.Target t) {
        Location a = d.before.places.get(t), z = d.after.places.get(t);
        return a != null && z != null && !Log.spot(a).equals(Log.spot(z));
    }

    /** Did his wounds kill him (then with fewer of them he lives), or a hit that kills outright. */
    private static boolean fellByWounds(Battle.Fight f, Battle.Target t) {
        for (Deed d : f.tape.deeds) {
            Map<Field, Object> a = d.before.figures.get(t), z = d.after.figures.get(t);
            if (a != null && z != null && !(boolean) of(a, "dead") && (boolean) of(z, "dead")) return (int) of(z, "hp") <= 0;
        }
        return true;
    }

    private static Object of(Map<Field, Object> m, String name) { for (Map.Entry<Field, Object> e : m.entrySet()) if (e.getKey().getName().equals(name)) return e.getValue(); return null; }

    /** The deed with another result; what the GM reads of it. */
    static String set(Battle b, Battle.Fight f, Deed d, String result) {
        String no = not(b, f);
        if (!no.isEmpty()) return "! " + no;
        if (!f.tape.deeds.contains(d)) return "! it is no longer on the tape";
        if (d.roll == null) return "! it had no roll";
        f.tape.close(b, f);
        boolean strike = !result.equals(Capers.MISS);
        if (strike && d.again == null) return "! this one can only be taken back";
        back(b, f, d, null, PAID);
        String said = "";
        if (strike) {
            int was = f.tape.heard;
            String why = once(b, f, d, result);
            if (!why.isEmpty()) said = "its harm is taken back, but the attack cannot be made again: " + why;
            else {
                List<Deed> l = f.tape.deeds;
                for (int i = l.size() - 1; i >= 0 && l.get(i).no > was; i--) if (l.get(i).roll != null) { d.after = l.get(i).after; d.before = l.get(i).before; said = l.get(i).said; }
                l.removeIf(x -> x.no > was);   // the same deed, not another one
                f.tape.heard = was;
            }
        } else d.after = d.before;
        d.harm = harm(d);
        d.changed = name(result);
        b.tell(f, "The GM: " + d.who + "'s " + d.what + " in round " + d.round + " was " + d.changed + ".", NamedTextColor.GOLD);
        List<Player> ps = b.players(f);
        if (!ps.isEmpty()) { Player q = ps.get(0); b.checkOver(q, b.state(q), b.pl.character(q)); }
        return d.line() + (said.isEmpty() ? "" : ": " + said);
    }

    /** The same attack from the same places, by the GM's dice; the attacker pays nothing again. "" or why it could not be. */
    private static String once(Battle b, Battle.Fight f, Deed d, String result) {
        Moment m = moment(b, f, "now");
        Map<Object, Map<Field, Object>> at = new IdentityHashMap<>();
        for (Battle.Target t : f.targets.values()) { LivingEntity le = body(f, t); Location l = d.before.places.get(t); if (le != null && !le.isDead() && l != null) le.teleport(l); }
        for (UUID u : d.before.players.keySet()) { Player p = Bukkit.getPlayer(u); if (p != null && b.fightOf(p) == f) p.teleport(d.before.players.get(u).at); }
        Object attacker = d.figure != null ? d.figure : d.before.players.containsKey(d.player) ? d.before.players.get(d.player).state : null;
        if (attacker == null) return "he is not in the fight any more";
        put(attacker, d.figure != null ? d.before.figures.get(d.figure) : d.before.players.get(d.player).is, f.tape.id, Set.of());
        at.put(attacker, take(attacker));
        int was = f.tape.heard;
        Combat.fate = result;
        try {
            if (d.figure != null) begins(b, f, null, d.figure, d.who, d.what);
            d.again.run();
        } finally { Combat.fate = ""; Combat.sure = false; f.tape.close(b, f); }
        boolean done = f.tape.heard > was && f.tape.deeds.stream().anyMatch(x -> x.no > was && x.roll != null);
        Map<Field, Object> then = take(attacker);
        put(attacker, attacker == d.figure ? m.figures.get(d.figure) : m.players.get(d.player).is, f.tape.id, Set.of());
        change(attacker, at.get(attacker), then, f.tape.id, PAID);
        for (Battle.Target t : f.targets.values()) { LivingEntity le = body(f, t); Location l = m.places.get(t); if (le != null && !le.isDead() && l != null) le.teleport(l); }
        for (UUID u : m.players.keySet()) { Player p = Bukkit.getPlayer(u); if (p != null && b.fightOf(p) == f) p.teleport(m.players.get(u).at); }
        return done ? "" : "whom it struck is no longer there, or out of sight from where they stood";
    }

    /** The deed as if it had not been: its AP and rounds too. */
    static String undo(Battle b, Battle.Fight f, Deed d) {
        String no = not(b, f);
        if (!no.isEmpty()) return "! " + no;
        if (!f.tape.deeds.contains(d)) return "! it is no longer on the tape";
        f.tape.close(b, f);
        back(b, f, d, null, Set.of("State.legs"));
        One was = d.player == null ? null : d.before.players.get(d.player), is = was == null ? null : d.after.players.get(d.player);
        Player p = d.player == null ? null : Bukkit.getPlayer(d.player);
        String pack = "";
        if (p != null && is != null && !Objects.deepEquals(was.pack, is.pack)) {
            if (Objects.deepEquals(is.pack, p.getInventory().getContents())) p.getInventory().setContents((ItemStack[]) copy(was.pack));
            else pack = " (his pack has changed since: give him back by hand what he used)";
        }
        f.tape.deeds.remove(d);
        b.tell(f, "The GM: " + d.who + "'s " + d.what + " in round " + d.round + " never happened.", NamedTextColor.GOLD);
        return d.line() + ": taken back" + pack;
    }

    // ------------------------------------------------------------------ 2. one player's turn from its start
    static String notTurn(Battle b, Battle.Fight f, Player p) {
        String no = not(b, f);
        if (!no.isEmpty()) return no;
        if (f.tape.turns.isEmpty()) return "no turn is kept yet";
        Moment m = f.tape.turns.get(f.tape.turns.size() - 1);
        One o = m.players.get(p.getUniqueId());
        if (f.enemyPhase) return "their turn has begun: take the whole fight back instead";
        if (o == null || b.state(p) != o.state || !f.turn.isEmpty() && !f.turn.contains(p.getUniqueId())) return "it is not his turn";
        return o.seat != o.state.seat || o.flight != o.state.flight ? "he got on or off a ride, or began to fly a drone, since" : "";
    }

    static String again(Battle b, Battle.Fight f, Player p) {
        if (f != null) f.tape.close(b, f);
        String no = notTurn(b, f, p);
        if (!no.isEmpty()) return "! " + no;
        Moment m = f.tape.turns.get(f.tape.turns.size() - 1);
        UUID u = p.getUniqueId();
        One o = m.players.get(u);
        List<Deed> since = new ArrayList<>(f.tape.deeds.stream().filter(d -> d.no > m.deeds).toList());
        int n = 0;
        for (int i = since.size() - 1; i >= 0; i--) if (u.equals(since.get(i).player)) { back(b, f, since.get(i), u, Set.of()); n++; }
        JsonElement sheet = o.sheet;
        put(o.state, o.is, f.tape.id, Set.of());
        for (Deed d : since) {   // what the others did to him meanwhile stays
            One x = d.before.players.get(u), y = d.after.players.get(u);
            if (u.equals(d.player) || x == null || y == null) continue;
            sheet = change(x.sheet, y.sheet, sheet);
            change(o.state, x.is, y.is, f.tape.id, Set.of());
        }
        dress(b, p, o, sheet);
        f.done.remove(u);
        f.tape.deeds.removeIf(d -> d.no > m.deeds && u.equals(d.player));
        b.tell(f, "The GM: " + p.getName() + "'s turn begins again.", NamedTextColor.GOLD);
        b.show(p, o.state, o.of, "your turn from its start: " + o.state.ap + " AP");
        return p.getName() + "'s turn from its start: " + (n == 0 ? "his place and AP" : n + (n == 1 ? " deed" : " deeds") + " of his taken back");
    }

    private static void dress(Battle b, Player p, One o, JsonElement sheet) {
        wear(o.of, sheet);
        p.getInventory().setContents((ItemStack[]) copy(o.pack));
        p.teleport(o.at);
        Battle.cosmetic(() -> p.setVisualFire(o.state.burning));
        b.pl.save(p.getUniqueId());
    }

    // ------------------------------------------------------------------ 3. the whole fight at the start of a turn
    static String notAll(Battle b, Battle.Fight f, Moment m) {
        String no = not(b, f);
        if (!no.isEmpty()) return no;
        for (Map.Entry<UUID, One> e : m.players.entrySet()) {
            Player p = Bukkit.getPlayer(e.getKey());
            if (p == null) return "one of the players is not here any more";
            Battle.State s = b.state(p);
            if (s != null && s != e.getValue().state) return p.getName() + " is in another fight";
            if (e.getValue().state.seat != e.getValue().seat || e.getValue().state.flight != e.getValue().flight) return p.getName() + " got on or off a ride, or a drone, since";
        }
        return "";
    }

    static String all(Battle b, Battle.Fight f, Moment m) {
        if (f != null) f.tape.close(b, f);
        String no = notAll(b, f, m);
        if (!no.isEmpty()) return "! " + no;
        if (f.task != null) { f.task.cancel(); f.task = null; }
        f.pending.clear();
        Map<UUID, Battle.Target> were = new HashMap<>(f.targets);
        put(f, m.fight, f.tape.id, Set.of());
        for (Map.Entry<UUID, Battle.Target> e : were.entrySet()) if (!f.targets.containsValue(e.getValue())) { Entity x = Bukkit.getEntity(e.getKey()); if (x != null) x.remove(); }   // who came later
        for (Battle.Target t : new ArrayList<>(f.targets.values())) {
            if (!m.figures.containsKey(t)) continue;
            put(t, m.figures.get(t), f.tape.id, Set.of());
            stand(b, f, t, m.places.get(t));
        }
        for (Map.Entry<UUID, One> e : m.players.entrySet()) {
            Player p = Bukkit.getPlayer(e.getKey());
            One o = e.getValue();
            put(o.state, o.is, f.tape.id, Set.of());
            b.rejoin(p, o.state);
            dress(b, p, o, o.sheet);
        }
        b.pl.zones.list.clear();
        for (Object z : m.zones) b.pl.zones.list.add((Zones.Zone) out(z, f.tape.id));
        laid(b, f, m);
        f.tape.deeds.removeIf(d -> d.no > m.deeds);
        f.tape.turns.removeIf(x -> x.deeds > m.deeds || x.round > m.round);
        b.tell(f, "The GM turns time back: round " + f.round + ", " + m.what + ", as it began.", NamedTextColor.GOLD);
        for (Player p : b.players(f)) b.show(p, b.state(p), b.pl.character(p), b.state(p).enemyTurn ? "wait" : "your turn: " + b.state(p).ap + " AP");
        return "the fight stands at round " + f.round + ", " + m.what;
    }

    private static void laid(Battle b, Battle.Fight f, Moment m) {
        List<Player> ps = b.players(f);
        if (ps.isEmpty()) return;
        Battle.cosmetic(() -> {
            Set<UUID> is = new LinkedHashSet<>();
            for (Item i : ps.get(0).getWorld().getEntitiesByClass(Item.class)) if (m.ground.containsKey(i.getUniqueId())) is.add(i.getUniqueId()); else i.remove();
            m.ground.forEach((u, e) -> { if (!is.contains(u)) e.getValue().getWorld().dropItem(e.getValue(), e.getKey().clone()).setVelocity(new org.bukkit.util.Vector()); });
        });
    }

    // ------------------------------------------------------------------ the GM's page
    static void page(Player g) { page(g, Menus.pl.battle.fightOf(g)); }

    static void page(Player g, Battle.Fight mine) {
        if (!g.hasPermission("falloutak.gm")) return;
        Battle b = Menus.pl.battle;
        Battle.Fight f = mine != null ? mine : b.fights().stream().filter(x -> not(b, x).isEmpty()).findFirst().orElse(null);
        String no = not(b, f);
        if (!no.isEmpty()) { Menus.menu(g, "Change what has happened", List.of(Menus.line("Nothing to change: " + no + ".", NamedTextColor.GRAY)), List.of(), Menus::gm); return; }
        f.tape.close(b, f);
        List<Component> body = new ArrayList<>();
        List<Ui.Btn> bt = new ArrayList<>();
        List<Deed> l = f.tape.last();
        body.add(Menus.line("Round " + f.round + ". The last deeds, the newest first" + (l.isEmpty() ? ": none yet" : "") + ".", NamedTextColor.GOLD));
        for (Deed d : l) { body.add(Menus.line(d.line(), NamedTextColor.WHITE)); bt.add(Menus.btn(d.no + ". " + d.who + ", " + d.what, d.said.isEmpty() ? d.line() : d.said, x -> one(x, f, d))); }
        for (Player p : b.players(f)) {
            String why = notTurn(b, f, p);
            if (why.isEmpty()) bt.add(Menus.btn(p.getName() + "'s turn from its start", "his place, AP, ammunition, pack and wounds, and all he did to others this turn; what the others did stays", x -> { Menus.say(x, again(b, f, p)); page(x, f); }));
            else body.add(Menus.line(p.getName() + "'s turn from its start: " + why, NamedTextColor.GRAY));
        }
        for (int i = f.tape.turns.size() - 1; i >= 0; i--) {
            Moment m = f.tape.turns.get(i);
            String why = notAll(b, f, m), name = "Everything back: round " + m.round + ", " + m.what;
            if (why.isEmpty()) bt.add(Menus.btn(name, "the whole fight as it stood when that turn began: places, wounds, AP, packs, clouds; the dead stand up (broken blocks stay broken)", x -> { Menus.say(x, all(b, f, m)); page(x, f); }));
            else body.add(Menus.line(name + ": " + why, NamedTextColor.GRAY));
        }
        Menus.menu(g, "Change what has happened", body, List.of(), bt, Menus::gm, 2);
    }

    static void one(Player g, Battle.Fight f, Deed d) {
        Battle b = Menus.pl.battle;
        List<Component> body = new ArrayList<>(List.of(Menus.line(d.line(), NamedTextColor.GOLD), Menus.line(d.said, NamedTextColor.GRAY)));
        List<Ui.Btn> bt = new ArrayList<>();
        for (String r : List.of(Capers.CRIT, Capers.HIT, Capers.MISS, Capers.FAIL)) {
            String name = "It was " + name(r);
            String why = d.roll == null ? "it had no roll" : !r.equals(Capers.MISS) && d.again == null ? "a throw, a blast or a dive: it can only be taken back" : "";
            if (!why.isEmpty()) { body.add(Menus.line(name + ": " + why, NamedTextColor.GRAY)); continue; }
            bt.add(Menus.btn(name, r.equals(Capers.MISS) ? "its harm is taken back; the AP and the rounds stay paid" : "its harm is taken back and reckoned anew from where they stood, by this result; the AP and the rounds stay paid",
                    x -> { Menus.say(x, set(b, f, d, r)); page(x, f); }));
        }
        bt.add(Menus.btn("It never happened", "its harm, its AP, its rounds and what was used, all back", x -> { Menus.say(x, undo(b, f, d)); page(x, f); }));
        Menus.menu(g, d.who + ": " + d.what, body, List.of(), bt, x -> page(x, f), 2);
    }
}
