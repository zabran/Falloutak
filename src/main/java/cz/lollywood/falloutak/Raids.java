package cz.lollywood.falloutak;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.line;
import static cz.lollywood.falloutak.Menus.say;
import static cz.lollywood.falloutak.Menus.tellGm;

/**
 * RAIDS ON THE PLAYERS' BASE (TODO 280-284; the 261st: *"yes, obviously. Why would we otherwise make all the work with defenses?"*; the form RULED in the 264th,
 * `05e-TRAPS` §3) [the numbers mine, EXAMPLE]:
 * <ul>
 *   <li><b>who</b>: a raider group in whose reach the base stands ({@link Tick}'s bases). *"any enemy can attack, but only if they have very low reputation. In other
 *   case, they will just come for a tribute ... and decrease their reputation if it is not paid, increase if it is paid. No one wants to fight if they can avoid it,
 *   except the brutal raiders and maybe Africans."* So an ENEMY attacks, anyone else asks; the brutal ({@link WorldMap#relentless}, the League) attack without a word;</li>
 *   <li><b>how often</b>: a week the towns' own chance of a raid in the trade news (0.05 of an event, one in four of them a raid), twice it when they are hungry, four times
 *   when they attack; a friend, a treaty partner and whoever was paid stay away;</li>
 *   <li><b>how many</b>: as many as make twice what they SEE of ours (the guards, who is at home, our best word, the walls: {@link Ground#worth}), from one party to a third of
 *   the group; if that is still fewer than ours they do not come;</li>
 *   <li><b>the demand</b>: the players' own tribute turned round ({@link Tribute#share}): 5 % of the store, or a quarter from twice our strength up;</li>
 *   <li><b>the warning</b>: the GM a day ahead (284); us from a watchtower's sight over a cart's pace on the road, half by night; without one the lamps, the geese and the dogs
 *   as they reach the wall; else they are in the yard first;</li>
 *   <li><b>the fight</b>: on the base as the players built it on the detailed map ({@link Yard}, the 265th), behind its walls ({@link Ground}); who is away plays one of our people ({@link Locals}, 282);</li>
 *   <li><b>the end</b>: 283: *"Shelter should not be attacked at all until it is opened. But once opened, raided and player base defeated, they will lost the base and what is in
 *   it. They may continue with part of their things and some members as survivors that run away - they can then join some community or make a new one in some place."* They take *"what they can
 *   carry. We have a system"* ({@link #load}), join a people *"as a groups directly"* ({@link #join}), and those carried off may be tracked, found and freed ({@link Taken}; all the 265th).</li>
 * </ul>
 */
final class Raids {
    private Raids() {}

    static final String FILE = "raids.json";
    /** A week's chance (`Barter.EVENT_SHARE` × one cause in four), hungry, attacking; the most of a group that comes, and on the map. */
    static final double WEEK = Barter.EVENT_SHARE / 4, HUNGRY = 2, ATTACK = 4;
    static final int THIRD = 3, MOST = 24, TWICE = 2;
    /** Paid (the toll, the quarter), refused (the same); how long the paid stay away, hours; how long an envoy waits. */
    static final int PAID = 5, PAID_MORE = 10, REFUSED = -10, REFUSED_MORE = -15;
    static final double QUIET = Tribute.WINDOW_DAYS_AT_5 * 24, QUIET_MORE = 3 * QUIET, WAITS = 24, BEATEN = 8 * 168;
    /** Between the decision and the gate: at least a day, for the GM. */
    static final double AHEAD = 24, SPREAD = 48;
    /** Those of ours nobody plays who stand on the wall: the guards, then others up to so many. */
    static final int WALL = 14;
    /** The base lost in the fight: one in two gets away, with a quarter of what he can carry; left in time: all, with all of it. A third of the caught are killed ({@link Crews#DEAD_SHARE}). */
    static final double AWAY = 0.5, GRABBED = 0.25;
    /** A people that chooses whom it takes in: friendly to us at once, else Rhetorics of 50 less what it likes us. A town asked after those carried off: Rhetorics 30 and one more a km. */
    static final int CHOOSE = 50, ASK = 30;
    /** The town's own guards beside us when we live in it: one in ten of its fighters, so many at the most. */
    static final int TOWNS_MEN = 8;
    /** The nearest towns that would take the survivors in, two days' march at the most. */
    static final int TOWNS = 8;
    static final double JOIN_KM = 60;

    /** What is open: a demand at the gate, or a raid on its way ({@code at}: the world's hour it comes; {@code gate}: it is here). */
    static final class Event {
        String key = "", name = "";
        boolean raid, night, seen, gate, unseen;
        int count;
        double share, said, at;
        /** Those of ours who left this fight alive: they do not go back to it. */
        List<String> out = new ArrayList<>();
    }

    /** Where the base is when it is not the shelter any more: a town that took us in, or a place of our own. */
    static final class Home {
        String name = "";
        int i, j;
        boolean town, camp;
        /** The people whose groups ours have become (265th: *"join it as a groups directly"*); "" our own faction. */
        String of = "";
    }

    /** Ours carried off (285: *"yes. It should also be possible to track them and find them later"*): whose, where they are kept, the day they were led off and from where, whether anybody told us. */
    static final class Taken {
        String key = "", name = "";
        int i, j, fi, fj, day;
        boolean known;
        List<Population.Person> people = new ArrayList<>();
        Map<String, Integer> heads = new LinkedHashMap<>();
        Map<String, List<Children.Child>> young = new LinkedHashMap<>();
        /** 292: the players' own characters among them, by the player ({@link Held}); an army's ask what they know ({@code asks}), a raider's work as slaves. */
        Map<String, Held.Own> players = new LinkedHashMap<>();
        boolean asks;
        int n() { return people.size() + heads.values().stream().mapToInt(x -> x).sum(); }
    }

    /** A trap laid before the walls by one of the players, where he stood on the detailed map ({@code world} "": just before the walls). */
    static final class Laid { String name = "", by = "", world = ""; double skill; int x, y, z; }

    static final class Saved {
        Event event;
        Home home;
        Map<String, Double> quiet = new LinkedHashMap<>();
        List<Laid> traps = new ArrayList<>();
        List<Taken> taken = new ArrayList<>();
        /** Who knows all about our base, and the world's hour till which it is news (the GM's word: {@link Held#decide}). */
        Map<String, Double> told = new LinkedHashMap<>();
        /** The base's middle on the detailed map, where the players said; null: before the shelter's steps, a new base's prepared site. */
        Yard.Middle middle;
        List<String> past = new ArrayList<>();
    }

    static Saved st = new Saved();
    static Path folder;
    /** Whom each player wants to play when his own is away. */
    static final Map<UUID, Locals.One> wish = new HashMap<>();

    // ------------------------------------------------------------------ the rules (pure)
    enum Will { STAY, ASK, ATTACK }

    /** What a group in whose reach we are does with us. */
    static Will will(boolean brutal, int reputation) {
        return brutal || reputation <= Reputation.ENEMY ? Will.ATTACK : reputation >= Reputation.FRIENDLY ? Will.STAY : Will.ASK;
    }

    /** ... by its key: raiders who live in peace never ({@link Peoples#calm}). */
    static Will will(String key) { return Peoples.calm(key) ? Will.STAY : will(brutal(key), Reputation.of(key)); }

    static double chance(Will w, boolean hungry) { return w == Will.STAY ? 0 : WEEK * (hungry ? HUNGRY : 1) * (w == Will.ATTACK ? ATTACK : 1); }

    /** How many come against {@code ours} (what they see of it), each worth {@code one}: enough to be twice us, from a party to a third of theirs; 0 = they think they would lose. */
    static int count(double ours, double one, double fighters, double party) {
        if (one <= 0 || fighters < 1) return 0;
        int most = Math.min(MOST, Math.max(1, (int) Math.floor(fighters / THIRD)));
        int least = Math.min(most, Math.max(1, (int) Math.round(party)));
        int n = Math.max(least, Math.min(most, (int) Math.ceil(TWICE * ours / one)));
        return n * one >= ours ? n : 0;
    }

    /** What they ask: a toll while they are under twice our strength, a quarter from there up (never all: nobody would open the gate for that) [mine]. */
    static double share(double r) { double s = Tribute.share(r); return s >= Tribute.QUARTER ? Tribute.QUARTER : Math.max(Tribute.TOLL_SHARE, s); }

    /** The hours of warning a tower's sight gives: its km over a cart's pace on the road, the night's share by night. */
    static double warned(double sightKm, double roadKmh, double night) { return roadKmh <= 0 ? 0 : sightKm * night / roadKmh; }

    // ------------------------------------------------------------------ where the base is
    static WorldMap.Place home() {
        if (st.home == null || Travel.map == null) return null;
        WorldMap.Place p = st.home.town ? Travel.map.place(st.home.name) : null;
        return p != null ? p : new WorldMap.Place(st.home.name, st.home.i, st.home.j, "base", "our base", 0);
    }

    /** The people whose groups ours are now ("" none: our own faction). */
    static String of() { return st.home == null || st.home.of == null ? "" : st.home.of; }

    /** On the run: the base lost, no new one yet. */
    static boolean onTheRun() { return st.home != null && st.home.camp; }

    /** The shelter shut: nobody comes (283). */
    static boolean shut(Production p) { return p == null || p.prologue; }

    private static double now(FalloutakPlugin pl) { return pl.roster.pop.worldHours; }

    /** The best sight of the towers standing, km. */
    static double sight(Production p) {
        double s = 0;
        for (Production.Building b : p.buildings) if (b.kind() != null && b.condition > 0) s = Math.max(s, Production.Kind.at(b.kind().sight_tiers, b.tier));
        return s;
    }

    static boolean lamps(Production p) {
        for (Production.Building b : p.buildings) if (b.kind.equals("Lights and alarms") && b.condition > 0 && p.chargedLately(b)) return true;
        return false;
    }

    // ------------------------------------------------------------------ what they see of us
    /** The characters who are at home and can stand. */
    static List<Player> athome(FalloutakPlugin pl) {
        List<Player> l = new ArrayList<>();
        for (Player q : pl.getServer().getOnlinePlayers()) if (here(pl, q)) l.add(q);
        return l;
    }

    static boolean here(FalloutakPlugin pl, Player q) { return !Held.is(pl, q) && here(pl.character(q)); }

    static boolean here(Character c) { return c != null && !c.dead && !Boolean.FALSE.equals(c.created) && c.hp > 0 && (Travel.map == null || Places.home()); }

    /** Our strength as a stranger reckons it: the guards on watch, the characters at home, the robots and beasts that fight, our best word, the walls. */
    static double ours(FalloutakPlugin pl) {
        double s = 0;
        Population pop = pl.roster.pop;
        Map<String, List<String>> of = new LinkedHashMap<>();
        for (Locals.One o : Locals.free(pop)) {
            if (!o.guard()) break;   // the guards come first
            of.computeIfAbsent(o.group(), k -> new ArrayList<>()).add(o.id());
        }
        for (var e : of.entrySet()) { Population.Group g = pop.group(e.getKey()); s += Kit.harm(pop, Locals.statblock(pl, e.getKey()), e.getValue(), g == null ? null : g.guardKit); }   // with their kit (TODO 65)
        List<Player> in = athome(pl);
        s += Tribute.strength(pl, in);
        for (Population.Person r : Programs.running(pop, Programs.Task.FIGHT, "")) s += Programs.figure(pop, r, new Random(1)).xp / Rules.KILL_XP;
        for (Production.Beast a : beasts(pl.production)) s += Training.figure(a, a.name, new Random(1)).xp / Rules.KILL_XP;
        if (!of().isEmpty()) { double f = Diplomacy.fighters(of()); if (!Double.isNaN(f)) s += f * Crews.harm(Locals.statblock(pl, of()), null); }   // the town's own beside us
        return s * Tribute.bluff(Tribute.rhetorics(pl, in)) * Ground.worth(Ground.plan(pl.production, Yard.there()));
    }

    static List<Production.Beast> beasts(Production p) {
        List<Production.Beast> l = new ArrayList<>();
        for (Production.Beast b : p.beasts) if (b.with.isEmpty() && b.home == null && Training.knows(b, Training.Task.FIGHT)) l.add(b);
        return l;
    }

    /** A group in whose reach the base stands: its kind, its fighters there, a party of it, whether it goes hungry. */
    record Near(String key, double fighters, double party, boolean hungry) {}

    static boolean brutal(String key) { return Travel.map != null && Travel.map.relentless.contains(key) || key.startsWith("army:league"); }

    static List<Near> near() {
        Map<String, double[]> by = new LinkedHashMap<>();
        WorldMap.Place h = Travel.map == null ? null : Crews.home();
        if (h == null) return List.of();
        List<Integer> in = new ArrayList<>();
        for (int k = 0; k < Travel.map.bases.size(); k++) {
            WorldMap.Src b = Travel.map.bases.get(k);
            if (b.cleared || b.gone || b.fighters < 1 || !(b.type.equals("raiders") || brutal(b.key)) || !Travel.map.kinds.containsKey(b.key)) continue;
            if (Travel.map.km(b.i + 0.5, b.j + 0.5, h.i() + 0.5, h.j() + 0.5) <= b.reach) in.add(k);
        }
        double[] got = in.isEmpty() || Travel.tick == null ? null : Travel.tick.supply().got();
        for (int k : in) {
            WorldMap.Src b = Travel.map.bases.get(k);
            double[] v = by.computeIfAbsent(b.key, x -> new double[3]);
            v[0] += b.fighters;
            v[1] = Math.max(v[1], b.party);
            double need = Travel.tick == null ? Double.NaN : Travel.tick.needOf(b);
            if (got != null && need > 0 && got[k] < b.fighters * need) v[2] += b.fighters;
        }
        List<Near> l = new ArrayList<>();
        by.forEach((k, v) -> l.add(new Near(k, v[0], v[1], v[2] * 2 > v[0])));
        return l;
    }

    /** Bound to leave us alone: a treaty that says so, our subject or our lord, or paid not long ago. */
    static boolean bound(String key, double now) {
        if (st.quiet.getOrDefault(key, -1.0) > now) return true;
        for (String t : List.of("truce", "non-aggression", "passage", "defensive", "alliance", "peace bond")) if (Diplomacy.has(key, Diplomacy.US, t)) return true;
        return Diplomacy.subjectOf(key, Diplomacy.US) || Diplomacy.subjectOf(Diplomacy.US, key);
    }

    // ------------------------------------------------------------------ the weeks
    /** Pass time stops where something happens: at a tower's sight of them, at the gate; 0 = they are here and nothing passes before that is settled. */
    static double until(FalloutakPlugin pl, double hours) {
        Event e = st.event;
        if (e == null || !e.raid || shut(pl.production)) return hours;
        if (e.gate) return 0;
        double left = e.at - now(pl), see = left - sees(pl, e);
        double stop = !e.seen && see > 1e-6 && see < left ? see : left;
        return Math.max(1.0 / 60, Math.min(hours, stop));
    }

    static double sees(FalloutakPlugin pl, Event e) {
        double road = Travel.map == null ? 3.75 : Travel.map.speed.getOrDefault("road", 3.75);
        return warned(sight(pl.production), road, e.night ? Travel.map == null ? 0.5 : Travel.map.nightSight : 1);
    }

    /** The world's hours passed: the weeks' draws, who was not answered, who comes into sight, who stands at the gate. */
    static List<String> advance(FalloutakPlugin pl, double before) {
        List<String> out = new ArrayList<>();
        double now = now(pl);
        if (Captives.weeksCrossed(before, now) > 0) out.addAll(kept(pl));
        if (shut(pl.production) || Travel.map == null || pl.production.buildings.isEmpty()) return out;
        Event e = st.event;
        if (e != null && !e.raid && now >= e.said + WAITS) { out.add(refuse(pl, "nobody", "left without an answer")); e = null; }
        if (e != null && e.raid && !e.gate) {
            if (!e.seen && now >= e.at - sees(pl, e) - 1e-6 && now < e.at - 1e-6) { e.seen = true; save(); all("The watchtower: " + who(e) + " on the road, " + Hud.hours(e.at - now) + " away. Actions, Raid: who stands where, or leave the base to them.", NamedTextColor.RED); }
            if (now >= e.at - 1e-6) { gate(pl, e); out.add("! " + who(e) + " at the gate" + (e.unseen ? ", and nobody saw them come" : "")); }
        }
        int weeks = Captives.weeksCrossed(before, now);
        for (int k = weeks; k > 0 && st.event == null; k--) draw(pl, near(), pl.rnd);
        return out;
    }

    /** A week's draw: each group near by itself, the first that comes is the one. */
    static Event draw(FalloutakPlugin pl, List<Near> near, Random rnd) {
        double now = now(pl);
        for (Near n : near) {
            Will w = will(n.key());
            if (w == Will.ASK && !of().isEmpty()) w = Will.STAY;   // they ask the town, not a group of it
            if (rnd.nextDouble() >= chance(w, n.hungry()) * (st.told.getOrDefault(n.key(), -1.0) > now ? Held.TOLD_TIMES : 1) || bound(n.key(), now)) continue;
            double ours = ours(pl), one = Crews.harm(new WorldMap.Encounter(Travel.map.kinds.get(n.key()), "fight", 1), rnd);
            int c = count(ours, one, n.fighters(), n.party());
            if (c == 0) { tellGm("raids: " + Travel.map.kinds.get(n.key()).name() + " looked the base over and went by: it is too strong for them (" + Txt.f(Math.round(ours)) + ")"); continue; }
            return come(pl, n.key(), c, w == Will.ATTACK, share(c * one / Math.max(1e-9, ours)), rnd);
        }
        return null;
    }

    /** They come: an envoy at the gate now, or a raid a day or more ahead, which only the GM hears of. */
    static Event come(FalloutakPlugin pl, String key, int count, boolean raid, double share, Random rnd) {
        Event e = new Event();
        e.key = key;
        e.name = Travel.map != null && Travel.map.kinds.containsKey(key) ? Travel.map.kinds.get(key).name() : Reputation.name(key);
        e.count = Math.max(1, count);
        e.raid = raid;
        e.share = share;
        e.said = now(pl);
        e.at = e.said + AHEAD + rnd.nextDouble() * SPREAD;
        e.night = rnd.nextInt(2) == 0;
        st.event = e;
        save();
        if (raid) tellGm("RAID: " + who(e) + " come " + (e.night ? "by night" : "by day") + " in " + Hud.hours(e.at - e.said) + ". The GM page, Raids: put them off, call them off, or now.");
        else {
            all(Hud.cap(e.name) + " stand at the gate, " + e.count + " of them: they want " + Math.round(100 * share) + " % of what the base has. Actions, Raid: pay or refuse, within a day.", NamedTextColor.GOLD);
            tellGm("raids: " + who(e) + " ask for " + Math.round(100 * share) + " % of the store");
        }
        return e;
    }

    static String who(Event e) { return e.count + " of " + e.name; }

    /** At the gate: seen from a tower, or heard by the lamps, the geese, the dogs and the robots on watch as they reach the wall; by day the guards see them; else they are in first. */
    static void gate(FalloutakPlugin pl, Event e) {
        e.gate = true;
        boolean guards = Locals.free(pl.roster.pop).stream().anyMatch(Locals.One::guard);
        boolean heard = e.seen || lamps(pl.production) || pl.rnd.nextDouble() < Taming.guard(pl.base, pl.production) || !e.night && guards || neverSurprised(pl);
        e.unseen = !heard;
        if (e.unseen) Research.deed("timber-towers", 1);   // TODO 21: the raiders reached the base unseen
        save();
        all(e.unseen ? "ALARM: " + who(e) + " are in the yard! Nobody saw them come." : "ALARM: " + who(e) + " are at the walls.", NamedTextColor.DARK_RED);
        for (Player q : pl.getServer().getOnlinePlayers()) { Sfx.to(q, "combat.start"); menu(pl, q); }
    }

    /** One of ours keeps the watch so that a raid never surprises the base (the GM's grant). */
    private static boolean neverSurprised(FalloutakPlugin pl) {
        for (Player q : pl.getServer().getOnlinePlayers()) if (here(pl, q) && pl.character(q).other("base_watch") > 0) return true;
        return false;
    }

    private static void all(String s, NamedTextColor c) { for (Player q : org.bukkit.Bukkit.getOnlinePlayers()) Log.send(q, Component.text(s, c)); }

    // ------------------------------------------------------------------ the demand
    /** What a share of the store is: each row's own (a herd and what a row has too little of stay). */
    static Map<Base.Pool, Integer> asked(Base b, double share) {
        Map<Base.Pool, Integer> m = new LinkedHashMap<>();
        for (Base.Pool p : b.pools.values()) { int n = p.type.equals("Livestock") ? 0 : (int) Math.round(p.count * share); if (n > 0) m.put(p, n); }
        return m;
    }

    static String pay(FalloutakPlugin pl, String by) {
        Event e = st.event;
        if (e == null || e.raid) return "! nobody asks for anything";
        int n = 0;
        for (var x : asked(pl.base, e.share).entrySet()) if (pl.base.takeUnits(x.getKey().type, x.getKey().tier, x.getKey().rarity, x.getValue()) > 0) n += x.getValue();
        boolean toll = e.share <= Tribute.TOLL_SHARE;
        st.quiet.put(e.key, now(pl) + (toll ? QUIET : QUIET_MORE));
        st.event = null;
        past(pl, e.name + " were paid " + n + " units");
        String s = Reputation.change(e.key, toll ? PAID : PAID_MORE, "tribute paid at our gate", by);
        tellGm("raids: " + by + " paid " + e.name + " " + n + " units of the store");
        return Hud.cap(e.name) + " take " + n + " units and go; they stay away " + Math.round((toll ? QUIET : QUIET_MORE) / 24) + " days. " + s;
    }

    /** Refused: they go, and like us less for it; hated enough, they come back to fight (the 264th). */
    static String refuse(FalloutakPlugin pl, String by, String why) {
        Event e = st.event;
        if (e == null || e.raid) return "! nobody asks for anything";
        st.event = null;
        past(pl, e.name + " were refused");
        String s = Reputation.change(e.key, e.share <= Tribute.TOLL_SHARE ? REFUSED : REFUSED_MORE, "their demand " + why, by);
        return Hud.cap(e.name) + " leave with nothing. " + s + (Reputation.of(e.key) <= Reputation.ENEMY ? " Next time they will not ask." : "");
    }

    private static void past(FalloutakPlugin pl, String s) {
        st.past.add("day " + (long) Math.floor(now(pl) / 24) + ": " + s);
        while (st.past.size() > 12) st.past.remove(0);
        save();
    }

    // ------------------------------------------------------------------ the fight
    /** To the walls: who is home as himself, who is away as one of ours; the rest of ours beside them. */
    static String fight(FalloutakPlugin pl) { return fight(pl, null); }

    /** {@code by} sent them to the walls: everyone who is on goes with him, a GM only when he says it himself. */
    static String fight(FalloutakPlugin pl, Player by) {
        Event e = st.event;
        if (e == null || !e.gate) return "! nobody is at the gate";
        if (Arena.current != null && !Arena.current.over && !pl.battle.players(Arena.current).isEmpty()) return "! the fight goes on already";
        WorldMap.Kind kind = Travel.map == null ? null : Travel.map.kinds.get(e.key);
        if (kind == null) return "! no such people on the world map: " + e.key;
        List<Player> party = new ArrayList<>();
        List<Locals.One> free = free(pl);
        for (Player q : pl.getServer().getOnlinePlayers()) {
            if (pl.battle.inBattle(q) || by != null && !q.equals(by) && q.hasPermission("falloutak.gm")) continue;
            Character c = pl.character(q);
            if (here(pl, q)) { party.add(q); continue; }
            Locals.One w = wish.remove(q.getUniqueId()), o = null;
            for (Locals.One f : free) if (w != null && f.id().equals(w.id())) o = f;
            if (o == null && !free.isEmpty()) o = free.get(0);
            if (o == null) continue;
            String r = Locals.take(pl, q, o);
            say(q, r);
            if (!r.startsWith("!")) { free.remove(o); party.add(q); }
        }
        if (party.isEmpty()) return "! nobody is left to stand on the wall: leave the base, or lose it";
        List<Arena.Group> them = List.of(new Arena.Group(kind, e.count, false));
        Location mid = Yard.middle();
        double[] dir = Yard.from(e.key);
        List<Ground.Work> works = mid == null ? new ArrayList<>() : Yard.works(pl.production, mid.getWorld().getName());
        Arena.Layout lay = mid == null ? null : Yard.survey(mid, dir, Arena.startDistance(Arena.reach(party, them)), Yard.tops(pl.production, mid.getWorld().getName()), works, e.unseen);
        boolean real = lay != null;
        org.bukkit.World w = real ? mid.getWorld() : Arena.world();
        if (real) lay = Yard.own(lay, party, w, e.unseen);
        else { works = new ArrayList<>(); lay = Ground.lay(w, Ground.plan(pl.production, Yard.there()), pl.rnd.nextLong(), works); }
        Arena.Mode mode = e.unseen ? Arena.Mode.AMBUSHED : e.seen ? Arena.Mode.DEFEND : Arena.Mode.PARLEY;
        Arena.Spot them0 = lay.far().isEmpty() ? lay.ring().get(0) : lay.far().get(0);
        boolean gate = real && !e.unseen && Yard.ram(w, works, them0.x(), them0.z());
        String r = Arena.inside(pl, party, them, mode, pl.rnd.nextLong(), () -> { }, lay, w, real ? "the base itself" : "the base's own ground");
        if (r.startsWith("!")) { for (Player q : party) Locals.back(pl, q, false); return r; }
        Battle.Fight f = Arena.current;
        f.works.addAll(works);
        f.aim = !real ? new double[]{lay.x0() + lay.size() / 2.0, lay.z0() + Arena.ESCAPE - 4.0}   // the yard behind the gate
                : new double[]{Math.max(lay.x0() + 6, Math.min(lay.x0() + lay.size() - 6, mid.getX())), Math.max(lay.z0() + 6, Math.min(lay.z0() + lay.size() - 6, mid.getZ()))};
        if (gate) for (Player q : party) Log.send(q, Component.text("They ram the gate open.", NamedTextColor.RED));
        Map<UUID, Locals.One> stood = new LinkedHashMap<>();
        Battle.Weapon gun = weapon(pl.base);
        Map<String, Integer> armed = new HashMap<>();
        List<Arena.Spot> at = e.unseen ? lay.open() : lay.cover();
        int k = party.size();
        for (Locals.One o : free) {
            if (stood.size() >= WALL || k >= at.size()) break;
            if (!o.guard() && stood.size() >= Math.max(4, free.size() / 2)) break;   // half of those who are no guards stay with the children [mine]
            Location l = at.get(k++).at(w);
            Set<UUID> was = new HashSet<>(f.targets.keySet());
            Kit.Given kit = o.guard() ? Kit.given(pl.roster.pop.group(o.group()), armed.merge(o.group(), 1, Integer::sum) - 1) : new Kit.Given(null, "", 0);
            if (Locals.stand(pl, f, o, l, gun, kit) != null) for (UUID u : f.targets.keySet()) if (!was.contains(u)) stood.put(u, o);
        }
        for (Population.Person p : Programs.running(pl.roster.pop, Programs.Task.FIGHT, "")) if (k < at.size()) robot(pl, f, p, at.get(k++).at(w));
        for (Production.Beast b : beasts(pl.production)) if (k < at.size()) beast(pl, f, b, at.get(k++).at(w));
        if (!of().isEmpty()) {   // the town's own beside us
            double n = Diplomacy.fighters(of());
            Arena.Foe body = Arena.FOES.get("patrol");
            for (int x = 0; body != null && x < Math.min(TOWNS_MEN, Double.isNaN(n) ? 0 : Math.ceil(n / 10)) && k < at.size(); x++) ally(pl, f, Arena.target(body, "a guard of " + st.home.name, pl.rnd, body.skill(), null), body, "a guard of " + st.home.name, at.get(k++).at(w));
        }
        List<Battle.Trap> mine = traps(lay, real ? w : null, real ? mid : null, dir, f, pl.rnd);
        java.util.function.Consumer<Player> leave = f.onLeave;
        f.onLeave = q -> {
            leave.accept(q);
            Locals.Kept kq = Locals.kept.get(q.getUniqueId());
            if (kq != null) { if (st.event != null) st.event.out.add(kq.one.id()); Locals.back(pl, q, false); }
        };
        Runnable end = f.onEnd;
        f.onEnd = () -> { end.run(); after(pl, f, stood, mine); };
        tellGm("raids: the fight for the base: " + who(e) + " against " + party.size() + " player(s) and " + stood.size() + " of the base's people" + (mine.isEmpty() ? "" : ", " + mine.size() + " traps"));
        save();
        return "";
    }

    /** Those of ours who have not left this fight. */
    static List<Locals.One> free(FalloutakPlugin pl) {
        List<Locals.One> l = new ArrayList<>(Locals.free(pl.roster.pop));
        if (st.event != null) l.removeIf(o -> st.event.out.contains(o.id()));
        return l;
    }

    /** What the store can arm our people with: the gun it would give a player, else a pipe pistol of their own. */
    static Battle.Weapon weapon(Base b) {
        Production.Design d = b == null ? null : Locals.gun(b);
        return Battle.GEAR.get(d == null ? Locals.OWN : d.name);
    }

    private static void robot(FalloutakPlugin pl, Battle.Fight f, Population.Person r, Location at) {
        ally(pl, f, Programs.figure(pl.roster.pop, r, pl.rnd), Arena.FOES.get(r.from), r.name, at);
    }

    private static void beast(FalloutakPlugin pl, Battle.Fight f, Production.Beast b, Location at) {
        Training.Kind k = Training.kind(b);
        Battle.Target t = Training.figure(b, b.name + " (" + k.one() + ")", pl.rnd);
        t.beastId = b.id;
        ally(pl, f, t, Arena.statblock(k.foe()), t.name, at);
    }

    private static void ally(FalloutakPlugin pl, Battle.Fight f, Battle.Target t, Arena.Foe body, String name, Location at) {
        org.bukkit.entity.LivingEntity e = Arena.spawn(at.getWorld(), body, at, name);
        t.ally = true;
        t.paid = true;
        t.group = Npcs.group(Npcs.Side.PARTY);
        t.field = f.field;
        f.dummies.add(e.getUniqueId());
        f.targets.put(e.getUniqueId(), t);
        pl.battle.label(e, t);
    }

    /** The traps laid before the walls: on the detailed map ({@code w}) where he laid each, else on their way: 6 to 20 blocks before the line, the gate's side thickest. */
    static List<Battle.Trap> traps(Arena.Layout lay, org.bukkit.World w, Location at, double[] dir, Battle.Fight f, Random rnd) {
        List<Battle.Trap> l = new ArrayList<>();
        int z = lay.z0() + Arena.ESCAPE + 2, mid = lay.x0() + lay.size() / 2;
        double tx = 0, tz = 0;
        for (Arena.Spot s : lay.far()) { tx += s.x() / (double) lay.far().size(); tz += s.z() / (double) lay.far().size(); }
        for (Laid t : st.traps) {
            Data.TrapDef d = Data.TRAPS.get(t.name);
            if (d == null) continue;
            UUID by = null;
            try { by = UUID.fromString(t.by); } catch (IllegalArgumentException ignored) { }
            Battle.Trap x;
            if (w == null) x = new Battle.Trap(d, mid + (int) Math.round(rnd.nextGaussian() * 12), Arena.Y, z + 6 + rnd.nextInt(15), by, t.skill, 180f);
            else if (w.getName().equals(t.world)) x = new Battle.Trap(d, t.x, t.y, t.z, by, t.skill, 180f);
            else {
                double back = 8 + rnd.nextInt(10), side = rnd.nextGaussian() * 12;
                int[] c = Arena.standNear(w, lay, tx - dir[0] * back - dir[1] * side, tz - dir[1] * back + dir[0] * side, at.getBlockY(), new HashSet<>());
                if (c == null) continue;
                x = new Battle.Trap(d, c[0], c[1], c[2], by, t.skill, 180f);
            }
            l.add(x);
            f.traps.add(x);
        }
        return l;
    }

    /** The fight is over: what it cost; won, they are gone for a long while; else they hold what they hold, and ours may go in again, or it is lost. */
    static void after(FalloutakPlugin pl, Battle.Fight f, Map<UUID, Locals.One> stood, List<Battle.Trap> mine) {
        Event e = st.event;
        if (e == null) return;
        boolean won = Travel.beaten(f);
        List<String> worn = Ground.wear(pl.production, f.works);
        List<String> fell = new ArrayList<>();
        List<String[]> fates = new ArrayList<>();
        for (var x : stood.entrySet()) {
            Battle.Target t = f.targets.get(x.getKey());
            if (t == null) continue;
            boolean dead = t.dead || t.dying() && !won;   // held, the fallen are seen to
            if (dead) fell.add(x.getValue().id()); else Locals.fate(pl, x.getValue(), false, t.hp / (double) Math.max(1, t.hpMax));
        }
        List<String> heads = new ArrayList<>();
        for (Locals.One o : stood.values()) if (fell.contains(o.id())) { if (Population.isHead(o.id())) { heads.add(o.id()); Society.death(pl.roster.pop, o.group(), now(pl)); } else Locals.fate(pl, o, true, 0); }
        pl.removeHeads(heads);   // the highest first, so the ids stay true
        for (Battle.Target t : f.targets.values()) if (t.beastId != null && !t.beastId.isEmpty() && Training.byId(pl.production, t.beastId) != null) {
            if (t.dead || t.dying() && !won) Training.fell(pl.production, pl.base, t.beastId); else Vet.after(Training.byId(pl.production, t.beastId), t);   // TODO 64
        }
        st.traps.clear();
        String map = f.works.isEmpty() && !Yard.there() || mine.isEmpty() ? "" : Yard.middle() == null ? "" : Yard.middle().getWorld().getName();
        for (Battle.Trap t : mine) if (!t.sprung) { Laid l = new Laid(); l.name = t.def.name(); l.skill = t.setterSkill; l.by = t.setter == null ? "" : t.setter.toString(); l.world = map; l.x = t.x; l.y = t.y; l.z = t.z; st.traps.add(l); }
        pl.production.save();
        int left = 0, dead = 0;
        for (Battle.Target t : f.targets.values()) if (!t.ally && !t.machine) { if (t.dead) dead++; if (t.inFight()) left++; }   // their men: a drone of theirs is no man
        losses(e.key, dead);
        String cost = (fell.isEmpty() ? "Nobody of ours fell." : fell.size() + " of ours fell.") + (worn.isEmpty() ? "" : " The walls took it: " + String.join(", ", worn) + ".");
        if (won) {
            st.event = null;
            st.quiet.put(e.key, now(pl) + BEATEN);
            past(pl, "a raid of " + e.name + " beaten off");
            all("THE BASE HOLDS: " + e.name + " are beaten off. " + cost, NamedTextColor.GREEN);
            tellGm("raids: beaten off: " + e.name + ". " + cost);
            return;
        }
        e.count = Math.max(1, left);
        e.unseen = false;
        e.seen = true;
        save();
        boolean any = !free(pl).isEmpty() || !athome(pl).isEmpty();
        if (any) {
            all("They hold the yard, " + e.count + " of them left. " + cost + " Actions, Raid: go in again, or give the base up.", NamedTextColor.RED);
            for (Player q : pl.getServer().getOnlinePlayers()) menu(pl, q);
        } else lose(pl, false);
    }

    /** What a group lost here comes off its nearest base. */
    static void losses(String key, int dead) {
        WorldMap.Place h = Travel.map == null || dead <= 0 ? null : Crews.home();
        if (h == null) return;
        WorldMap.Src b = null;
        double best = Double.MAX_VALUE;
        for (WorldMap.Src x : Travel.map.bases) {
            if (!x.key.equals(key) || x.cleared || x.gone) continue;
            double d = Travel.map.km(x.i + 0.5, x.j + 0.5, h.i() + 0.5, h.j() + 0.5);
            if (d < best) { best = d; b = x; }
        }
        if (b != null) b.fighters = Math.max(0, b.fighters - dead);
        if (Travel.tick != null && Travel.tickFile != null) Travel.tick.save(Travel.tickFile);
    }

    // ------------------------------------------------------------------ the base lost (283)
    /**
     * The base and what is in it are theirs. {@code inTime}: left before the fight, everyone gets away with all he can carry, the herd, the carts and what drives with them; else half do, with
     * what they could grab; of the rest a third are dead, the others carried off ({@link Taken}). The state before it is kept in a folder of its own for the GM.
     */
    static String lose(FalloutakPlugin pl, boolean inTime) {
        Event e = st.event;
        if (e == null) return "! nobody is taking the base";
        backup(pl);
        Population pop = pl.roster.pop;
        Set<String> away = Locals.away();
        int home = 0, fell = 0, taken = 0;
        List<String> heads = new ArrayList<>(), names = new ArrayList<>();
        Taken held = new Taken();
        Random rnd = pl.rnd;
        for (Population.Person p : new ArrayList<>(pop.people)) {
            if (p.captive) { pop.people.remove(p); continue; }   // they walk out with the others
            if (away.contains(p.name) || !p.with.isEmpty()) continue;
            home++;
            if (inTime || rnd.nextDouble() < AWAY) continue;
            pop.people.remove(p);
            names.add(p.name);
            if (rnd.nextDouble() < Crews.DEAD_SHARE) fell++; else { taken++; held.people.add(p); }
        }
        for (Population.Group g : pop.groups) if (g.faction.isEmpty()) for (int k = 1; k <= g.heads; k++) {
            String id = Population.headId(g.name, k);
            if (away.contains(id)) continue;
            home++;
            if (inTime || rnd.nextDouble() < AWAY) continue;
            heads.add(id);
            if (rnd.nextDouble() < Crews.DEAD_SHARE) fell++; else { taken++; held.heads.merge(g.name, 1, Integer::sum); }
        }
        Set<String> mourned = new HashSet<>();
        for (String id : heads) if (mourned.add(Population.headGroup(id))) Society.death(pop, Population.headGroup(id), now(pl));   // one mourning a group, however many
        pl.removeHeads(heads);
        for (Population.Group g : pop.groups) {
            g.doing.keySet().removeIf(Population::guardActivity);
            while (g.young.size() > g.heads) {
                Children.Child c = g.young.remove(g.young.size() - 1);
                if (held.young.computeIfAbsent(g.name, x -> new ArrayList<>()).size() < held.heads.getOrDefault(g.name, 0)) held.young.get(g.name).add(c);
            }
        }
        int saved = home - fell - taken;
        Production pr = pl.production;
        List<Production.Building> drive = inTime ? driven(pr, pl.base) : List.of();
        double kg = load(pl) * (inTime ? 1 : GRABBED);
        if (inTime) { kg += Training.packs(pr, ""); for (Production.Building b : drive) kg += Vehicles.drive(b).load; }
        List<String> carried = carry(pl.base, kg, saved, inTime);
        int gone = 0;
        for (Production.Building b : new ArrayList<>(pr.buildings)) if (!Vehicles.is(b) || b.parked == null && b.with.isEmpty() && !drive.contains(b)) { pr.buildings.remove(b); gone++; }
        if (!inTime) pr.beasts.removeIf(b -> b.with.isEmpty() && b.home == null);
        pr.bound.clear();
        pr.library.clear();
        pr.aboveGround = true;
        pr.spaces.clear();   // the rooms dug and the fields were the place's
        for (Map<?, ?> m : List.of(pr.fieldPlan, pr.fieldSown, pr.bloom, pr.tilled)) m.clear();
        st.traps.clear();
        WorldMap.Place old = Crews.home();
        Home h = new Home();
        h.name = "the survivors' camp";
        h.camp = true;
        if (Travel.map != null && old != null) {
            boolean by = !Double.isNaN(Travel.pi) && Travel.map.km(Travel.pi, Travel.pj, old.i() + 0.5, old.j() + 0.5) > Vehicles.NEAR_KM && Travel.map.km(Travel.pi, Travel.pj, old.i() + 0.5, old.j() + 0.5) <= Crews.DAY_KM;
            h.i = by ? (int) Math.floor(Travel.pi) : Math.min(Travel.map.h - 1, old.i() + (int) Math.ceil(3 / Travel.map.ey));   // they run to the party when it is within a day, else 3 km off
            h.j = by ? (int) Math.floor(Travel.pj) : old.j();
            if (!by && !Double.isNaN(Travel.pi) && Travel.map.km(Travel.pi, Travel.pj, old.i() + 0.5, old.j() + 0.5) <= Vehicles.NEAR_KM) { Travel.pi = h.i + 0.5; Travel.pj = h.j + 0.5; Travel.save(); }   // whoever was home runs with them
            WorldMap.Src camp = new WorldMap.Src(e.key, "camp", Travel.map.bases.stream().filter(x -> x.key.equals(e.key)).map(x -> x.group).findFirst().orElse(""), "raiders", old.i(), old.j(), e.count, 0, 8, 8, false, false);
            if (taken > 0) lead(pl, held, e.key, e.name, old.i(), old.j());
            Travel.map.bases.add(camp);   // they sit in it now
            if (Travel.tick != null && Travel.tickFile != null) Travel.tick.save(Travel.tickFile);
        }
        st.home = h;
        st.event = null;
        st.middle = null;
        past(pl, "the base lost to " + e.name + ": " + saved + " got away, " + fell + " killed, " + taken + " carried off");
        pl.roster.save();
        pr.save();
        String s = "THE BASE IS LOST to " + e.name + ". " + saved + " of ours got away" + (fell + taken == 0 ? "" : ", " + fell + " were killed, " + taken + " carried off")
                + ". They carry " + (carried.isEmpty() ? "nothing" : String.join(", ", carried)) + (drive.isEmpty() ? "" : "; " + drive.size() + " carts and vehicles with them")
                + ". Actions, The survivors: a community may take you in, or make a new base where you stand." + (taken == 0 ? "" : " Ours can be followed: their trail leads out of the lost base for " + Tracks.KEEP_DAYS + " days.");
        all(s, NamedTextColor.DARK_RED);
        tellGm("raids: " + s + (names.isEmpty() ? "" : " Named: " + String.join(", ", names)) + " (" + gone + " buildings gone; the state before it is in the folder lost-" + (long) now(pl) + ")");
        for (Player q : pl.getServer().getOnlinePlayers()) menu(pl, q);
        return s;
    }

    /** What all who got away can save out of the store, kg: each what he walks under beside his own things ({@link Kit#room}); the children nothing. */
    static double load(FalloutakPlugin pl) {
        Population pop = pl.roster.pop;
        Set<String> away = Locals.away();
        double kg = 0;
        for (Population.Group g : pop.groups) {
            if (!g.faction.isEmpty() || pop.members(g.name) <= 0) continue;
            int n = g.heads - g.young.size();
            for (String id : away) if (Population.isHead(id) && Population.headGroup(id).equals(g.name)) n--;
            for (Population.Person p : pop.people) if (p.group.equals(g.name) && !p.captive && !p.machine && p.with.isEmpty() && !away.contains(p.name)) n++;
            kg += Math.max(0, n) * Kit.room(pl, g.name, null, 1);
        }
        return kg;
    }

    /** The carts and vehicles at home that can leave now: whole, fuelled for the first day or with their horses, none on rails. */
    static List<Production.Building> driven(Production p, Base base) {
        List<Production.Building> l = new ArrayList<>();
        Map<String, Integer> used = new HashMap<>();
        for (Production.Building b : p.buildings) {
            if (!Vehicles.is(b) || !Vehicles.home(b) || b.condition <= 0) continue;
            Production.Drive d = Vehicles.drive(b);
            if (d.rail > 0 || d.motor && Vehicles.range(b) < Crews.DAY_KM) continue;
            if (!d.motor && d.draught > 0) {
                String k = d.beast + Vehicles.task(d);
                if (Vehicles.free(p, base, d) - used.getOrDefault(k, 0) < d.draught) continue;
                used.merge(k, d.draught, Integer::sum);
            }
            l.add(b);
        }
        return l;
    }

    /** What the survivors carry of the store: two weeks' food for them up to half the load, then the dearest by tier and rarity ({@code herd}: the animals walk with them); everything else is gone,
     *  the gene bank and the grafts with it. */
    static List<String> carry(Base b, double kg, int people, boolean herd) {
        List<Base.Pool> all = new ArrayList<>(b.pools.values());
        Map<Base.Pool, Integer> take = new LinkedHashMap<>();
        double left = kg;
        int food = (int) Math.round(people * Tribute.FOOD_HEAD_WEEK * 2);
        all.sort(java.util.Comparator.comparingInt((Base.Pool p) -> p.type.equals("Food") ? 0 : 1).thenComparing(p -> p.type.equals("Food") ? Math.abs(p.tier - 3) : -p.tier * 10 - p.rarity));
        for (int pass = 0; pass < 2; pass++) for (Base.Pool p : all) {
            boolean f = p.type.equals("Food");
            if (pass == 0 && !f || p.type.equals("Livestock") || p.type.equals("Water")) continue;
            double one = Math.max(0.01, Items.unitKg(p.type, p.tier, p.rarity));
            int have = p.count - take.getOrDefault(p, 0), n = (int) Math.min(have, Math.floor((pass == 0 ? Math.min(left, left - kg / 2) : left) / one));
            if (f && pass == 0) { n = Math.min(n, food); food -= Math.max(0, n); }
            if (n <= 0) continue;
            take.merge(p, n, Integer::sum);
            left -= n * one;
        }
        if (herd) for (Base.Pool p : all) if (p.type.equals("Livestock") && p.count > 0) take.put(p, p.count);
        List<String> out = new ArrayList<>();
        Map<String, Integer> kept = new LinkedHashMap<>();
        Map<Base.Pool, Double> at = new HashMap<>();
        for (Base.Pool p : take.keySet()) at.put(p, p.count == 0 ? 100 : (p.fresh * 100.0 + p.condition) / p.count);
        b.pools.clear();
        b.bank.clear();
        b.grafts.clear();
        b.chests.clear();
        take.forEach((p, n) -> { b.putThing(p.type, p.tier, p.rarity, null, n, at.get(p)); kept.merge(p.type, n, Integer::sum); });
        b.save();
        kept.forEach((t, n) -> out.add(n + " " + t));
        return out;
    }

    // ------------------------------------------------------------------ those carried off (285)
    /** They lead them off to their nearest camp, or keep them in the base they took. */
    static void lead(FalloutakPlugin pl, Taken t, String key, String name, int i, int j) {
        t.key = key; t.name = name;
        t.fi = t.i = i; t.fj = t.j = j;
        t.day = Travel.dayNow(pl);
        WorldMap.Src b = nearest(key, i, j);
        if (b != null) { t.i = b.i; t.j = b.j; }
        st.taken.add(t);
    }

    /** The nearest standing camp of theirs, null: none. */
    static WorldMap.Src nearest(String key, int i, int j) {
        WorldMap.Src best = null;
        double bd = Double.MAX_VALUE;
        for (WorldMap.Src b : Travel.map.bases) {
            if (!b.key.equals(key) || b.cleared || b.gone || b.fighters < 1) continue;
            double d = Travel.map.km(b.i, b.j, i, j);
            if (d < bd) { bd = d; best = b; }
        }
        return best;
    }

    private static WorldMap.Src nearestBut(WorldMap.Src b) {
        WorldMap.Src best = null;
        double bd = Double.MAX_VALUE;
        for (WorldMap.Src x : Travel.map.bases) {
            if (x == b || !x.key.equals(b.key) || x.cleared || x.gone) continue;
            double d = Travel.map.km(b.i, b.j, x.i, x.j);
            if (d < bd) { bd = d; best = x; }
        }
        return best;
    }

    /** The camp where these are kept, null when it stands no more. */
    static WorldMap.Src camp(Taken t) {
        if (Travel.map != null) for (WorldMap.Src b : Travel.map.bases) if (b.key.equals(t.key) && b.i == t.i && b.j == t.j && !b.cleared && !b.gone && b.fighters >= 1) return b;
        return null;
    }

    /** How many stand there against whoever comes for them: all of them (`09` §4: *the whole camp only where they attack it*), {@link #MOST} on the map at a time. */
    static int host(WorldMap.Src b) { return Math.max(1, Math.min(MOST, (int) Math.ceil(b.fighters))); }

    /** A week: their camp moved, and ours with it (nobody knows where any more); it fell to somebody else, and they walk home. */
    static List<String> kept(FalloutakPlugin pl) {
        List<String> out = new ArrayList<>();
        for (Taken t : new ArrayList<>(st.taken)) {
            if (Travel.map == null || camp(t) != null) continue;
            WorldMap.Src b = nearest(t.key, t.i, t.j);
            if (b == null) { out.add(home(pl, t, "their captors are gone")); continue; }
            t.i = b.i; t.j = b.j;
            if (t.known) { t.known = false; out.add(Hud.cap(t.name) + " have moved, and ours with them: somebody has to find them again"); }
            save();
        }
        return out;
    }

    /** They are back among us, wherever we live now. */
    static String home(FalloutakPlugin pl, Taken t, String why) {
        Population pop = pl.roster.pop;
        st.taken.remove(t);
        String own = Held.freed(pl, t, why);   // 292
        if (t.n() == 0) { save(); return own; }
        for (Population.Person p : t.people) { if (pop.person(p.name) != null) p.name += " (back)"; pop.people.add(p); }
        t.heads.forEach((g, n) -> pop.groupOrNew(g).heads += n);
        t.young.forEach((g, l) -> pop.groupOrNew(g).young.addAll(l));
        if (!of().isEmpty()) people(of(), t.n());
        pl.roster.save();
        save();
        String s = t.n() + " of ours are home again: " + why;
        past(pl, s);
        all(Hud.cap(s) + ".", NamedTextColor.GREEN);
        return s;
    }

    /** The camp stormed ({@link Tracks#afterFight}): {@code gone} of its men fell or were taken, {@code fled} ran; won, the runaways are with their next camp, and with nobody left ours are free. */
    static void stormed(FalloutakPlugin pl, WorldMap.Src b, int gone, int fled, boolean won) {
        b.fighters = Math.max(0, b.fighters - gone - (won ? fled : 0));
        if (won) {
            if (b.fighters < 1) {
                for (Taken t : new ArrayList<>(st.taken)) if (t.key.equals(b.key) && t.i == b.i && t.j == b.j) home(pl, t, "freed from " + t.name);
                b.cleared = true;
                tellGm("raids: that camp of " + Reputation.name(b.key) + " is no more");
            } else all("They give ground, but " + Math.round(b.fighters) + " more hold the camp, and ours in it. Actions, Carried off: at them again.", NamedTextColor.GOLD);
            WorldMap.Src next = fled > 0 ? nearestBut(b) : null;
            if (next != null) next.fighters += fled;
        }
        if (Travel.tick != null && Travel.tickFile != null) Travel.tick.save(Travel.tickFile);
    }

    /** The GM cleared the camps round the party ({@link Travel#clear}). */
    static void cleared(FalloutakPlugin pl, WorldMap.Src b) { for (Taken t : new ArrayList<>(st.taken)) if (t.key.equals(b.key) && t.i == b.i && t.j == b.j) home(pl, t, "freed from " + t.name); }

    /** Somebody tells where they are. */
    static String told(Taken t) {
        t.known = true;
        save();
        return "Ours are with " + t.name + ", " + place(t) + ".";
    }

    /** Whom and what they have of ours. */
    static String whom(Taken t) {
        String own = Held.names(t);
        return t.n() == 0 ? own : t.n() + " of ours" + (own.isEmpty() ? "" : ", " + own);
    }

    static String place(Taken t) {
        double i = Travel.pi, j = Travel.pj;
        if (Double.isNaN(i)) return "on the map";
        double km = Travel.map.km(i, j, t.i + 0.5, t.j + 0.5), de = (t.j + 0.5 - j) * Travel.map.ex, dn = -(t.i + 0.5 - i) * Travel.map.ey;
        return km < 0.5 ? "here" : Txt.f(Math.round(km)) + " km to the " + Barter.DIRS[(int) Math.floorMod(Math.round(Math.toDegrees(Math.atan2(de, dn)) / 45), 8L)];
    }

    /** A town asked after them, once a week: the farther from their camp, the harder to hear of it. */
    static int asked(Taken t, WorldMap.Place town) { return ASK + (int) Math.min(70, Math.round(Travel.map.km(town.i(), town.j(), t.i, t.j))); }

    static void town(FalloutakPlugin pl, Player p, WorldMap.Place town, List<Ui.Btn> b) {
        for (Taken t : st.taken) {
            if (t.known || !Reputation.trades(Reputation.bandOf(lord(town.name())))) continue;
            b.add(btn("Ask after ours, carried off by " + t.name, "an evening among those who trade and travel (Rhetorics " + asked(t, town) + "): where they keep them", x -> {
                Character c = pl.character(x);
                String no = Try.again(c, "ours:" + town.name());
                if (!no.isEmpty()) { say(x, no); return; }
                Try.Roll r = Try.at(c, c.skill("Rhetorics"), asked(t, town));
                if (!r.ok()) Try.wait(c, "ours:" + town.name(), Try.WEEK * 24);
                say(x, r.ok() ? told(t) + r.text("Rhetorics") : "! nobody in " + town.name() + " has seen them" + r.text("Rhetorics") + ": ask elsewhere, or here again in a week");
                Travel.menu(pl, x);
            }));
        }
    }

    /** One of their kind bound in our base is asked: a week between tries, as with joining. */
    static void prisoner(FalloutakPlugin pl, Player p, Population.Person c, List<Ui.Btn> b, java.util.function.Consumer<Player> then) {
        List<Taken> l = st.taken.stream().filter(t -> !t.known).toList();
        if (l.isEmpty() || c.from == null || !c.from.startsWith("raider")) return;
        int need = Captives.recruitNeed(c.loyalty);
        b.add(btn("Ask him where they keep ours", "raiders know of each other's camps (Rhetorics " + need + ", once a week)", x -> {
            Character me = pl.character(x);
            String no = Try.again(me, "ours of " + c.name);
            if (!no.isEmpty()) { say(x, no); then.accept(x); return; }
            Try.Roll r = Try.at(me, me.skill("Rhetorics"), need);
            if (!r.ok()) Try.wait(me, "ours of " + c.name, Try.WEEK * 24);
            say(x, r.ok() ? told(l.get(0)) + r.text("Rhetorics") : "! he says nothing" + r.text("Rhetorics") + ": again in a week");
            then.accept(x);
        }));
    }

    /** To their camp, once somebody told us where it is; there they are seen first, and it is the party's to say how it begins. */
    static String march(FalloutakPlugin pl, Player p, Taken t, boolean push) {
        WorldMap.Src b = camp(t);
        if (!t.known) return "! nobody knows where they are";
        if (b == null) return "! their camp stands there no more";
        if (!Travel.scene.isEmpty()) return "! an encounter waits (" + Travel.sceneShort() + ")";
        String out = "";
        if (Travel.map.km(Travel.pi, Travel.pj, t.i + 0.5, t.j + 0.5) > Tracks.THERE_KM) {
            out = Travel.goTo(pl, p, "the camp of " + t.name, t.i + 0.5, t.j + 0.5, 1, push, pl.rnd);
            if (out.startsWith("!") || !Travel.scene.isEmpty() || Travel.map.km(Travel.pi, Travel.pj, t.i + 0.5, t.j + 0.5) > Tracks.THERE_KM) return out;
        }
        return Tracks.before(pl, p, b, Travel.map.kinds.get(b.key), host(b), true, Tracks.BASE, out, pl.rnd);
    }

    private static void backup(FalloutakPlugin pl) {
        if (folder == null) return;
        try {
            pl.base.save(); pl.production.save(); pl.roster.save(); save();
            Path to = folder.resolve("lost-" + (long) now(pl));
            Files.createDirectories(to);
            for (String f : List.of("base.json", "production.json", "population.json", FILE, "worldmap-state.json", "travel.json"))
                if (Files.exists(folder.resolve(f))) Files.copy(folder.resolve(f), to.resolve(f), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (java.io.IOException e) { tellGm("! the state before the loss could not be kept: " + e.getMessage()); }
    }

    /** Why this people does not take so many of us in, null: it does ({@link #word}: whether they have to be talked round first). */
    static String shut(String f, int n) {
        return Joining.law(f, Joining.COMING).equals(Joining.CLOSED) ? "its law takes nobody in" : !Diplomacy.room(f, n) ? "no room for " + n + " of us" : null;
    }

    /** The Rhetorics that opens their gate: none where it stands open or they are fond of us, else {@link #CHOOSE} less what they think of us. */
    static int word(String f) { return Joining.law(f, Joining.COMING).equals(Joining.OPEN) || Reputation.of(f) >= Joining.LIKES ? 0 : CHOOSE - Reputation.of(f); }

    /** All of ours, the named and the heads. */
    static int people(Population pop) { int n = 0; for (Population.Group g : pop.groups) if (g.faction.isEmpty()) n += Math.max(0, pop.members(g.name)); return n; }

    /** So many more of them (fewer, below nought). */
    private static void people(String f, int n) { double h = Diplomacy.heads(f); if (!Double.isNaN(h)) { Diplomacy.st.heads.put(f, Math.max(0, h + n)); Diplomacy.save(); } }

    /** The towns that would take the survivors in: near, not hostile to us, the nearest first. */
    static List<WorldMap.Place> towns() {
        WorldMap.Place h = Crews.home();
        List<WorldMap.Place> l = new ArrayList<>();
        if (Travel.map == null || h == null) return l;
        for (WorldMap.Place p : Travel.map.places)
            if (p.kind().equals("town") && p.people() > 0 && !p.name().startsWith("camp ") && Travel.map.km(p.i() + 0.5, p.j() + 0.5, h.i() + 0.5, h.j() + 0.5) <= JOIN_KM && Reputation.trades(Reputation.bandOf(lord(p.name())))) l.add(p);
        l.sort(java.util.Comparator.comparingDouble(p -> Travel.map.km(p.i() + 0.5, p.j() + 0.5, h.i() + 0.5, h.j() + 0.5)));
        return l.size() > TOWNS ? new ArrayList<>(l.subList(0, TOWNS)) : l;
    }

    /** Whose a town is: the faction seated there, else the town itself. */
    static String lord(String town) { String f = Diplomacy.seated(town); return f == null ? Tribute.townKey(town) : f; }

    /** A player asks at their gate: talked round where they choose whom they take. */
    static String ask(FalloutakPlugin pl, Player p, String town) {
        String f = lord(town);
        int need = word(f);
        if (need > 0) {
            Character c = pl.character(p);
            String no = Try.again(c, "in:" + f);
            if (!no.isEmpty()) return no;
            Try.Roll r = Try.at(c, c.skill("Rhetorics"), need);
            if (!r.ok()) { Try.wait(c, "in:" + f, Try.WEEK * 24); return "! " + town + " will not have you" + r.text("Rhetorics") + ": again in a week, or somebody else"; }
        }
        return join(pl, town);
    }

    /**
     * A community takes us in: the base is there now, and our groups are groups of its people (the 265th: *"I think it makes more sense to join it as a groups directly"*; no vassals, nothing to
     * pay). Its laws on leaving, newcomers and slavery are ours, its treaties hold for us and its leader signs them, its tolls are none, its fighters stand beside us; our groups weigh in its
     * politics ({@link #clout}), and keep who leads them [the last mine]. A member of our own state only houses us.
     */
    static String join(FalloutakPlugin pl, String town) {
        if (!onTheRun()) return "! you have a base";
        WorldMap.Place p = Travel.map == null ? null : Travel.map.place(town);
        if (p == null) return "! no such town";
        String f = lord(town);
        int n = people(pl.roster.pop);
        String no = shut(f, n);
        if (no != null) return "! " + town + " does not take you in: " + no;
        settle(pl, town, p.i(), p.j(), true);
        if (Realm.stands() && Realm.member(f) != null) return town + " takes you in, a member of your own state: your base is there now.";
        st.home.of = f;
        for (Diplomacy.Subject s : new ArrayList<>(Diplomacy.st.subjects)) if (s.overlord.equals(Diplomacy.US) || s.subject.equals(Diplomacy.US)) tellGm("raids: " + Diplomacy.free(s, "our faction is a part of " + Diplomacy.name(f) + " now"));
        Diplomacy.st.treaties.removeIf(t -> t.a.equals(Diplomacy.US) || t.b.equals(Diplomacy.US));
        people(f, n);
        save();
        return town + " takes you in: your base is there now, and your groups are groups of " + Diplomacy.name(f) + ". Its laws are yours (" + Joining.lawsText(f) + "), its treaties and its enemies too.";
    }

    /** What part of the people we live in our groups are, by what they weigh there (`06b` §4): 0 when we live in none. */
    static double clout(FalloutakPlugin pl) {
        double all = 0, ours = pl == null || pl.roster == null || of().isEmpty() ? 0 : Society.power(pl.roster.pop, pl::armed);
        if (ours <= 0) return 0;
        for (Diplomacy.WorldGroup g : Diplomacy.groups(of())) if (!Diplomacy.held(g.job())) all += Abroad.clout(g);
        return ours / (all + ours);
    }

    /** A new base of our own where the party stands (on a detailed map its middle is where {@code by} stands); whoever lives in a people leaves it by its law ({@link Joining#left}). */
    static String found(FalloutakPlugin pl, String name, Player by) {
        String was = of();
        if (!onTheRun() && was.isEmpty()) return "! you have a base";
        if (Travel.map == null || Double.isNaN(Travel.pi)) return "! no world map";
        int i = (int) Math.floor(Travel.pi), j = (int) Math.floor(Travel.pj);
        if (!was.isEmpty() && st.home.i == i && st.home.j == j) return "! not in the middle of " + st.home.name + ": go where the new base shall stand";
        for (WorldMap.Src b : Travel.map.bases) if (!b.cleared && !b.gone && b.i == i && b.j == j) return "! somebody lives here: " + Reputation.name(b.key);
        List<String> left = List.of();
        if (!was.isEmpty()) {
            left = Joining.left(was, people(pl.roster.pop), false, false);
            pl.production.buildings.removeIf(b -> !Vehicles.is(b));   // what we built there stays there
        }
        settle(pl, name == null || name.isBlank() ? "Our base" : name.trim(), i, j, false);
        if (by != null && Places.of(by.getWorld()) != null) Yard.here(by);
        return st.home.name + ": your new base. Nothing stands here yet: what you carried is its store." + (left.isEmpty() ? "" : " " + Diplomacy.name(was) + ": " + String.join("; ", left) + ".");
    }

    private static void settle(FalloutakPlugin pl, String name, int i, int j, boolean town) {
        Home h = new Home();
        h.name = name; h.i = i; h.j = j; h.town = town;
        st.home = h;
        st.middle = null;
        Production pr = pl.production;
        pr.spaces.clear();
        pr.ground();   // the open ground round the new place, and what the strikes left on it
        if (Travel.map != null && Travel.map.inside(i, j)) pr.ground = Production.GROUNDS.get(Math.max(0, Math.min(3, Travel.map.groundAt(i, j))));
        pr.save();
        past(pl, "a new base: " + name);
        tellGm("raids: the players' base is now " + name);
    }

    // ------------------------------------------------------------------ the pages
    static boolean open() { return st.event != null && (!st.event.raid || st.event.seen || st.event.gate) || onTheRun() || !st.taken.isEmpty(); }

    /** The button of the actions page. */
    static Ui.Btn button(FalloutakPlugin pl) {
        boolean raid = st.event != null && (!st.event.raid || st.event.seen || st.event.gate);
        return btn(raid ? "! Raid" : onTheRun() ? "! The survivors" : "! Carried off", raid ? "who stands at the gate: pay, refuse, or to the walls" : onTheRun() ? "the base is lost: who takes you in, or a new one"
                : "ours in the raiders' hands: their trail, who could tell, their camp", x -> menu(pl, x));
    }

    static void menu(FalloutakPlugin pl, Player p) {
        if (Held.is(pl, p)) { Held.menu(pl, p); return; }
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        Event e = st.event;
        Production pr = pl.production;
        boolean obeyed = ShelterPeople.obeyed(pl, p);
        if (shut(pr)) lines.add(line("The shelter is shut: nobody can come at you before you open it.", NamedTextColor.GRAY));
        else if (onTheRun()) {
            lines.add(line("The base is lost. The survivors camp with what they could carry; there is no wall round them.", NamedTextColor.RED));
            int n = people(pl.roster.pop);
            for (WorldMap.Place t : towns()) {
                String f = lord(t.name()), no = shut(f, n), who = Diplomacy.seated(t.name()) == null ? "its own town" : "under " + Reputation.name(f);
                double km = Travel.map.km(t.i() + 0.5, t.j() + 0.5, Crews.home().i() + 0.5, Crews.home().j() + 0.5);
                if (no != null) { lines.add(line(t.name() + " (" + who + "): " + no + ".", NamedTextColor.DARK_GRAY)); continue; }
                b.add(btn("Ask " + t.name() + " to take you in", Math.round(km) + " km, " + t.people() + " people, " + who + ": your groups become groups of it, under its laws (" + Joining.lawsText(f) + ")"
                        + (word(f) > 0 ? "; they choose whom they take: Rhetorics " + word(f) : ""), x -> { say(x, ask(pl, x, t.name())); menu(pl, x); }));
            }
            b.add(btn("A new base where you stand", "the party's place on the world map becomes your base; everything on it is still to be built", x -> name(pl, x)));
        } else if (e != null && !e.raid) {
            Map<Base.Pool, Integer> m = asked(pl.base, e.share);
            int n = m.values().stream().mapToInt(v -> v).sum();
            lines.add(line(Hud.cap(e.name) + " stand at the gate, " + e.count + " of them: they want " + Math.round(100 * e.share) + " % of what the base has (" + n + " units). They wait "
                    + Hud.hours(Math.max(0, e.said + WAITS - now(pl))) + ".", NamedTextColor.GOLD));
            lines.add(line("Paid, they like you better and stay away " + Math.round((e.share <= Tribute.TOLL_SHARE ? QUIET : QUIET_MORE) / 24) + " days; refused, worse (" + Reputation.of(e.key) + " now; at " + Reputation.ENEMY + " they come to fight).", NamedTextColor.GRAY));
            if (obeyed) {
                b.add(btn("Pay them", n + " units out of the store", x -> { say(x, pay(pl, x.getName())); menu(pl, x); }));
                b.add(btn("Refuse", "they go, and remember it", x -> { say(x, refuse(pl, x.getName(), "refused")); menu(pl, x); }));
            }
        } else if (e != null && (e.seen || e.gate)) {
            lines.add(line(e.gate ? "ALARM: " + who(e) + (e.unseen ? " are in the yard." : " are at the walls.") : who(e) + " are on the road, " + Hud.hours(Math.max(0, e.at - now(pl))) + " away.", NamedTextColor.RED));
            Character c = pl.character(p);
            boolean in = here(pl, p);
            List<Locals.One> free = free(pl);
            Locals.One w = wish.get(p.getUniqueId());
            lines.add(line(in ? "You are here and stand on the wall yourself." : free.isEmpty() ? "Your own character is not here, and nobody is left whom you could play."
                    : "Your own character is not here: you play " + (w == null ? free.get(0) : w).label() + (w == null && free.get(0).guard() ? ", who has the watch" : "") + ".", NamedTextColor.WHITE));
            if (!in && free.size() > 1) b.add(btn("Play somebody else", "one of the base's people for this fight; what he earns is his group's, and his death is real", x -> whom(pl, x)));
            if (e.gate) b.add(btn("To the walls", "the fight for the base, everyone who is on", x -> { String r = fight(pl, x); if (!r.isEmpty()) say(x, r); if (r.startsWith("!")) menu(pl, x); }));
            if (obeyed) b.add(btn(e.gate ? "Give the base up" : "Leave the base to them", e.gate ? "half of our people get away, with what they can grab" : "there is time: everyone goes with what he can carry (" + Math.round(load(pl)) + " kg together), the herd and the carts too", x -> sure(pl, x)));
        } else lines.add(line("Nobody is at the gate.", NamedTextColor.GRAY));
        for (Taken t : st.taken) {
            lines.add(line(Hud.cap(whom(t)) + " in the hands of " + t.name + (t.known ? ": " + place(t) + ". Beat the whole camp, and " + (whom(t).startsWith("the things") ? "they are yours again" : "they are free") + (camp(t) == null ? "" : " (" + Math.round(camp(t).fighters) + " fighters)") + "." : Travel.dayNow(pl) <= t.day + Tracks.KEEP_DAYS
                    ? ". Their trail leads off from where they were taken: look for tracks there (Travel), until day " + (t.day + Tracks.KEEP_DAYS) + "." : ". The trail is cold: a town may have heard, a patrol knows of hidden camps, or a raider you hold tells."), NamedTextColor.GOLD));
            boolean push = Travel.marched >= Travel.MARCH_H - 1e-9;   // the day's march is behind them
            if (t.known) b.add(btn((push ? "Push on to them (" : "To them (") + place(t) + ")", "the march to the camp of " + t.name + "; there you see them first" + (push ? ". You have marched 8 hours today: it costs sleep" : ""),
                    x -> { say(x, march(pl, x, t, push)); if (Travel.scene.isEmpty()) menu(pl, x); else Travel.menu(pl, x); }));
        }
        if (!of().isEmpty()) {
            lines.add(line("You live in " + st.home.name + ": your groups are groups of " + Diplomacy.name(of()) + ", " + Math.round(100 * clout(pl)) + " % of what counts there. Its laws: " + Joining.lawsText(of()) + ".", NamedTextColor.WHITE));
            if (obeyed && !Double.isNaN(Travel.pi) && !Places.home()) b.add(btn("Leave them: a new base where you stand", "their law on leaving: " + Joining.law(of(), Joining.LEAVING) + "; what you built there stays there", x -> name(pl, x)));
        }
        if (!shut(pr) && !onTheRun()) {
            Ground.Plan g = Ground.plan(pr, Yard.there());
            double km = sight(pr);
            if (Yard.there()) {
                int built = 0, on = 0;
                for (Production.Building d : Yard.defences(pr)) { built += Math.max(1, d.units); on += Yard.tower(d) ? d.at.size() : Yard.lengths(d); }
                if (on < built) lines.add(line((built - on) + " of the " + built + " wall lengths and towers built stand nowhere on the map: put them up (The base on the map), or they guard nothing.", NamedTextColor.GOLD));
            }
            lines.add(line("Walls and trenches: " + Math.round(100 * g.share()) + " % of " + Math.round(pr.perimeter) + " m" + (g.lengths().isEmpty() ? "" : "; whoever stands behind them lasts " + Txt.f(Math.round(10 * Ground.worth(g)) / 10.0) + " times as long")
                    + ". Watchtowers with a man on them in a fight: " + g.towers() + (km > 0 ? "; the best sees " + Txt.f(km) + " km (" + Txt.f(Math.round(10 * warned(km, 3.75, 1)) / 10.0) + " hours of warning, half by night)" : "") + ".", NamedTextColor.WHITE));
            lines.add(line("By night " + (lamps(pr) ? "the lamps and alarms wake you" : "the geese and dogs wake you " + Math.round(100 * Taming.guard(pl.base, pr)) + " times in a hundred") + ". On guard: "
                    + Locals.free(pl.roster.pop).stream().filter(Locals.One::guard).count() + ". Traps before the walls: " + st.traps.size() + ".", NamedTextColor.WHITE));
            for (Near n : near()) {
                Will w = will(n.key());
                if (w == Will.ASK && !of().isEmpty()) w = Will.STAY;
                lines.add(line(Reputation.name(n.key()) + " reach us: " + (w == Will.ATTACK ? "they would come to fight" : w == Will.ASK ? "they would come for tribute" : "they leave us alone")
                        + (bound(n.key(), now(pl)) ? ", but not now" : "") + ".", w == Will.ATTACK ? NamedTextColor.RED : NamedTextColor.GRAY));
            }
            b.add(btn("The base on the map", "where its walls and towers stand, as you built them: a raid is fought there", x -> Yard.page(pl, x)));
            if (!Travel.diggable(p).isEmpty() || !layable(p).isEmpty()) b.add(btn("Lay a trap before the walls", "one from your pack: it waits there for whoever comes", x -> lay(pl, x)));
        }
        for (int k = st.past.size() - 1, n = 0; k >= 0 && n < 4; k--, n++) lines.add(line(st.past.get(k), NamedTextColor.DARK_GRAY));
        Menus.menu(p, "The base's defence", lines, b, x -> Menus.actions(x));
    }

    private static void whom(FalloutakPlugin pl, Player p) {
        List<Component> lines = new ArrayList<>(List.of(line("Whom will you play in this fight?", NamedTextColor.WHITE)));
        List<Ui.Btn> b = new ArrayList<>();
        Map<String, Locals.One> kinds = new LinkedHashMap<>();
        for (Locals.One o : free(pl)) kinds.putIfAbsent(Population.isHead(o.id()) ? o.group() + o.guard() : o.id(), o);   // a head is like any other of his group
        for (Locals.One o : kinds.values()) {
            Character c = Locals.sheet(pl, o);
            b.add(btn(o.label() + (o.guard() ? " (on guard)" : ""), "HP " + c.hp + "/" + c.hpMax() + ", Guns " + Math.round(c.skill("Guns")) + ", Perception " + c.attrs(false)[Rules.P], x -> { wish.put(x.getUniqueId(), o); menu(pl, x); }));
        }
        Menus.menu(p, "Play one of ours", lines, b, x -> menu(pl, x));
    }

    private static void sure(FalloutakPlugin pl, Player p) {
        Event e = st.event;
        if (e == null) { menu(pl, p); return; }
        boolean inTime = !e.gate;
        Menus.menu(p, "Give up the base?", List.of(line("Everything built here and everything in the store but what our people carry is theirs. This cannot be taken back.", NamedTextColor.RED)),
                List.of(btn("Yes, we go", inTime ? "all of us, loaded" : "half of us will not make it", x -> { if (st.event == e) lose(pl, inTime); }), btn("No", "we stay", x -> menu(pl, x))), x -> menu(pl, x));
    }

    private static void name(FalloutakPlugin pl, Player p) {
        Menus.ask(p, "A new base", "How will you call it?", List.of(Ui.In.text("n", Component.text("Its name")).initial("Our base").maxLength(30).build()),
                Menus.form("Settle here", "the party's place on the world map", (v, x) -> { say(x, found(pl, v.getText("n"), x)); menu(pl, x); }), x -> menu(pl, x));
    }

    /** The traps he carries that are set on the ground, by name, with an item's id. */
    static Map<String, String> layable(Player p) {
        Map<String, String> l = new LinkedHashMap<>();
        for (org.bukkit.inventory.ItemStack it : p.getInventory().getContents()) {
            String id = Items.id(it);
            Production.Design d = id == null ? null : Items.made(id);
            if (d != null && Data.TRAPS.containsKey(d.name)) l.putIfAbsent(d.name, id);
        }
        return l;
    }

    private static void lay(FalloutakPlugin pl, Player p) {
        List<Ui.Btn> b = new ArrayList<>();
        for (var t : layable(p).entrySet()) b.add(btn(t.getKey(), "it is laid before the walls", x -> { say(x, lay(pl, x, t.getKey(), t.getValue())); menu(pl, x); }));
        Menus.menu(p, "Traps before the walls", List.of(line(st.traps.size() + " lie there. Ours know where; whoever comes does not." + (Yard.there() ? " On the base's own map a trap lies where you stand." : ""), NamedTextColor.WHITE)), b, x -> menu(pl, x));
    }

    static String lay(FalloutakPlugin pl, Player p, String name, String id) {
        if (!here(pl, p)) return "! you are not at the base";
        if (Battle.removeIds(p, x -> x.equals(id), 1) < 1) return "! no " + name + " with you";
        Laid l = new Laid();
        l.name = name;
        l.by = p.getUniqueId().toString();
        l.skill = pl.character(p).skill(Data.TRAPS.get(name).kind());
        Location mid = Yard.middle();
        boolean there = mid != null && mid.getWorld().equals(p.getWorld()) && mid.distance(p.getLocation()) <= Yard.FAR;
        if (there) { l.world = p.getWorld().getName(); l.x = p.getLocation().getBlockX(); l.y = p.getLocation().getBlockY(); l.z = p.getLocation().getBlockZ(); }
        st.traps.add(l);
        save();
        return "The " + name + " lies " + (there ? "where you stand" : "before the walls") + " (" + st.traps.size() + " there now).";
    }

    // ------------------------------------------------------------------ the GM's
    static void gmPage(FalloutakPlugin pl, Player p) {
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        Event e = st.event;
        if (e == null) lines.add(line("Nobody is coming." + (shut(pl.production) ? " The shelter is shut: nobody will." : ""), NamedTextColor.GRAY));
        else {
            lines.add(line(who(e) + (e.raid ? e.gate ? " are at the gate." : " attack " + (e.night ? "by night" : "by day") + " in " + Hud.hours(Math.max(0, e.at - now(pl))) + (e.seen ? ", seen." : ", nobody of the players knows yet.")
                    : " ask for " + Math.round(100 * e.share) + " % of the store."), NamedTextColor.GOLD));
            if (e.raid && !e.gate) {
                b.add(btn("Put them off a day", "they come a day later", x -> { e.at += 24; e.seen = false; save(); gmPage(pl, x); }));
                b.add(btn("Now", "they are at the gate this hour", x -> { e.at = now(pl); gate(pl, e); }));
            }
            b.add(btn("Call it off", "they turn back; nobody minds", x -> { st.event = null; past(pl, e.name + " turned back"); gmPage(pl, x); }));
        }
        for (Taken t : st.taken) {
            lines.add(line(Hud.cap(whom(t)) + " carried off by " + t.name + ", kept " + place(t) + (t.known ? ", the players know it." : "."), NamedTextColor.GOLD));
            if (!t.known) b.add(btn("Tell the players where " + t.name + " keep theirs", place(t), x -> { all(told(t), NamedTextColor.GOLD); gmPage(pl, x); }));
            if (t.asks && !t.players.isEmpty()) b.add(btn("What " + t.name + " decide", "over " + Held.names(t), x -> Held.decide(pl, x, t)));
            b.add(btn(t.players.isEmpty() ? "Bring those " + t.n() + " home" : "Bring home: " + whom(t), "they come back by themselves", x -> { home(pl, t, "they got away by themselves"); gmPage(pl, x); }));
        }
        lines.add(line("What a stranger sees of the base's strength: " + Txt.f(Math.round(ours(pl))) + ".", NamedTextColor.WHITE));
        for (Near n : near()) {
            Will w = will(n.key());
            lines.add(line(Reputation.name(n.key()) + ": " + Math.round(n.fighters()) + " in reach" + (n.hungry() ? ", hungry" : "") + ", " + w.name().toLowerCase(java.util.Locale.ROOT) + ", " + Txt.f(Math.round(1000 * chance(w, n.hungry())) / 10.0) + " % a week"
                    + (bound(n.key(), now(pl)) ? " (bound now)" : ""), NamedTextColor.WHITE));
        }
        if (e == null && Travel.map != null && !shut(pl.production)) b.add(btn("Send somebody", "a raid or a demand of your own", x -> send(pl, x)));
        Menus.menu(p, "GM: raids on the base", lines, b, Menus::gm);
    }

    private static void send(FalloutakPlugin pl, Player p) {
        List<String> keys = new ArrayList<>();
        for (Near n : near()) keys.add(n.key());
        Set<String> named = new HashSet<>();   // the League's fronts are one people to whoever reads the list
        for (String k : keys) named.add(Travel.map.kinds.get(k).name());
        for (String k : Travel.map.kinds.keySet()) if ((k.startsWith("raiders:") || brutal(k)) && !keys.contains(k) && named.add(Travel.map.kinds.get(k).name())) keys.add(k);
        Menus.pick(p, "Who comes", "Those in reach first.", keys, k -> Travel.map.kinds.get(k).name(), k -> "reputation " + Reputation.of(k), (x, k) ->
                Menus.ask(x, "How many of " + Travel.map.kinds.get(k).name(), "", List.of(Ui.In.numberRange("n", Component.text("How many"), 1, MOST).step(1f).initial(8f).width(300).build(),
                        Ui.In.bool("raid", Component.text("They attack (else they ask for tribute)")).initial(true).build()),
                        Menus.form("Send them", "a raid a day or more ahead; a demand now", (v, y) -> {
                            come(pl, k, Math.round(v.getFloat("n")), Boolean.TRUE.equals(v.getBoolean("raid")), Tribute.TOLL_SHARE, pl.rnd);
                            gmPage(pl, y);
                        }), z -> gmPage(pl, z)), x -> gmPage(pl, x));
    }

    // ------------------------------------------------------------------ the file
    static void load(Path to) {
        folder = to;
        Locals.folder = to == null ? null : to.resolve("aside");
        st = new Saved();
        Path f = to == null ? null : to.resolve(FILE);
        if (f == null || !Files.exists(f)) return;
        try { Saved s = new Gson().fromJson(Files.readString(f, StandardCharsets.UTF_8), Saved.class); if (s != null) st = s; } catch (Exception e) { tellGm("raids: " + FILE + " unreadable: " + e.getMessage()); }
    }

    static void save() {
        if (folder == null) return;
        try { Files.writeString(folder.resolve(FILE), new GsonBuilder().setPrettyPrinting().create().toJson(st), StandardCharsets.UTF_8); } catch (java.io.IOException e) { tellGm("raids: " + e.getMessage()); }
    }
}
