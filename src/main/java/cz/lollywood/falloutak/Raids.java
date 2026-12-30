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
 *   <li><b>the fight</b>: on the base's own ground ({@link Ground}); who is away plays one of our people ({@link Locals}, 282);</li>
 *   <li><b>the end</b>: 283: *"Shelter should not be attacked at all until it is opened. But once opened, raided and player base defeated, they will lost the base and what is in
 *   it. They may continue with part of their things and some members as survivors that run away - they can then join some community or make a new one in some place."*</li>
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
    /** The base lost in the fight: one in two gets away, with 10 kg; the base left in time: all, with a caravan man's 25. A third of the caught are killed ({@link Crews#DEAD_SHARE}). */
    static final double AWAY = 0.5, KG_FLED = 10, KG_LEFT = Caravans.PERSON_KG;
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
    }

    /** A trap laid before the walls by one of the players. */
    static final class Laid { String name = "", by = ""; double skill; }

    static final class Saved {
        Event event;
        Home home;
        Map<String, Double> quiet = new LinkedHashMap<>();
        List<Laid> traps = new ArrayList<>();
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
        for (Player q : pl.getServer().getOnlinePlayers()) if (here(pl.character(q))) l.add(q);
        return l;
    }

    static boolean here(Character c) { return c != null && !c.dead && !Boolean.FALSE.equals(c.created) && c.hp > 0 && (Travel.map == null || Places.home()); }

    /** Our strength as a stranger reckons it: the guards on watch, the characters at home, the robots and beasts that fight, our best word, the walls. */
    static double ours(FalloutakPlugin pl) {
        double s = 0;
        Population pop = pl.roster.pop;
        Map<String, Character> of = new HashMap<>();
        Map<String, Double> head = new HashMap<>();   // a head is like any other of his group: reckoned once
        for (Locals.One o : Locals.free(pop)) {
            if (!o.guard()) break;   // the guards come first
            Character sb = of.computeIfAbsent(o.group(), k -> Locals.statblock(pl, k));
            s += Population.isHead(o.id()) ? head.computeIfAbsent(o.group(), k -> Crews.harm(sb, null)) : Crews.harm(sb, pop.person(o.id()));
        }
        List<Player> in = athome(pl);
        s += Tribute.strength(pl, in);
        for (Population.Person r : Programs.running(pop, Programs.Task.FIGHT, "")) s += Programs.figure(pop, r, new Random(1)).xp / Rules.KILL_XP;
        for (Production.Beast a : beasts(pl.production)) s += Training.figure(a, a.name, new Random(1)).xp / Rules.KILL_XP;
        return s * Tribute.bluff(Tribute.rhetorics(pl, in)) * Ground.worth(Ground.plan(pl.production));
    }

    static List<Production.Beast> beasts(Production p) {
        List<Production.Beast> l = new ArrayList<>();
        for (Production.Beast b : p.beasts) if (b.with.isEmpty() && Training.knows(b, Training.Task.FIGHT)) l.add(b);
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
        if (shut(pl.production) || Travel.map == null || pl.production.buildings.isEmpty()) return out;
        double now = now(pl);
        Event e = st.event;
        if (e != null && !e.raid && now >= e.said + WAITS) { out.add(refuse(pl, "nobody", "left without an answer")); e = null; }
        if (e != null && e.raid && !e.gate) {
            if (!e.seen && now >= e.at - sees(pl, e) - 1e-6 && now < e.at - 1e-6) { e.seen = true; save(); all("The watchtower: " + who(e) + " on the road, " + Hud.hours(e.at - now) + " away. Actions, Raid: who stands where, or leave the base to them.", NamedTextColor.RED); }
            if (now >= e.at - 1e-6) { gate(pl, e); out.add("! " + who(e) + " at the gate" + (e.unseen ? ", and nobody saw them come" : "")); }
        }
        for (int k = Captives.weeksCrossed(before, now); k > 0 && st.event == null; k--) draw(pl, near(), pl.rnd);
        return out;
    }

    /** A week's draw: each group near by itself, the first that comes is the one. */
    static Event draw(FalloutakPlugin pl, List<Near> near, Random rnd) {
        double now = now(pl);
        for (Near n : near) {
            Will w = will(brutal(n.key()), Reputation.of(n.key()));
            if (rnd.nextDouble() >= chance(w, n.hungry()) || bound(n.key(), now)) continue;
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
        for (Player q : pl.getServer().getOnlinePlayers()) { Character c = pl.character(q); if (here(c) && c.other("base_watch") > 0) return true; }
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
            if (here(c)) { party.add(q); continue; }
            Locals.One w = wish.remove(q.getUniqueId()), o = null;
            for (Locals.One f : free) if (w != null && f.id().equals(w.id())) o = f;
            if (o == null && !free.isEmpty()) o = free.get(0);
            if (o == null) continue;
            String r = Locals.take(pl, q, o);
            say(q, r);
            if (!r.startsWith("!")) { free.remove(o); party.add(q); }
        }
        if (party.isEmpty()) return "! nobody is left to stand on the wall: leave the base, or lose it";
        org.bukkit.World w = Arena.world();
        List<Ground.Work> works = new ArrayList<>();
        Arena.Layout lay = Ground.lay(w, Ground.plan(pl.production), pl.rnd.nextLong(), works);
        Arena.Mode mode = e.unseen ? Arena.Mode.AMBUSHED : e.seen ? Arena.Mode.DEFEND : Arena.Mode.PARLEY;
        String r = Arena.inside(pl, party, List.of(new Arena.Group(kind, e.count, false)), mode, pl.rnd.nextLong(), () -> { }, lay, "the base's own ground");
        if (r.startsWith("!")) { for (Player q : party) Locals.back(pl, q, false); return r; }
        Battle.Fight f = Arena.current;
        f.works.addAll(works);
        f.aim = new double[]{lay.x0() + lay.size() / 2.0, lay.z0() + Arena.ESCAPE - 4.0};   // the yard behind the gate
        Map<UUID, Locals.One> stood = new LinkedHashMap<>();
        Battle.Weapon gun = weapon(pl.base);
        List<Arena.Spot> at = e.unseen ? lay.open() : lay.cover();
        int k = party.size();
        for (Locals.One o : free) {
            if (stood.size() >= WALL || k >= at.size()) break;
            if (!o.guard() && stood.size() >= Math.max(4, free.size() / 2)) break;   // half of those who are no guards stay with the children [mine]
            Location l = at.get(k++).at(w);
            Set<UUID> was = new HashSet<>(f.targets.keySet());
            if (Locals.stand(pl, f, o, l, gun) != null) for (UUID u : f.targets.keySet()) if (!was.contains(u)) stood.put(u, o);
        }
        for (Population.Person p : Programs.running(pl.roster.pop, Programs.Task.FIGHT, "")) if (k < at.size()) robot(pl, f, p, at.get(k++).at(w));
        for (Production.Beast b : beasts(pl.production)) if (k < at.size()) beast(pl, f, b, at.get(k++).at(w));
        int laid = f.traps.size();
        List<Battle.Trap> mine = traps(lay, works, f, pl.rnd);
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

    /** The traps laid before the walls stand on their way: 6 to 20 blocks before the line, the gate's side thickest. */
    static List<Battle.Trap> traps(Arena.Layout lay, List<Ground.Work> works, Battle.Fight f, Random rnd) {
        List<Battle.Trap> l = new ArrayList<>();
        int z = lay.z0() + Arena.ESCAPE + 2, mid = lay.x0() + lay.size() / 2;
        for (Laid t : st.traps) {
            Data.TrapDef d = Data.TRAPS.get(t.name);
            if (d == null) continue;
            UUID by = null;
            try { by = UUID.fromString(t.by); } catch (IllegalArgumentException ignored) { }
            Battle.Trap x = new Battle.Trap(d, mid + (int) Math.round(rnd.nextGaussian() * 12), Arena.Y, z + 6 + rnd.nextInt(15), by, t.skill, 180f);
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
        for (Battle.Target t : f.targets.values()) if (t.dead && t.beastId != null && !t.beastId.isEmpty() && Training.byId(pl.production, t.beastId) != null) Training.fell(pl.production, pl.base, t.beastId);
        st.traps.clear();
        for (Battle.Trap t : mine) if (!t.sprung) { Laid l = new Laid(); l.name = t.def.name(); l.skill = t.setterSkill; l.by = t.setter == null ? "" : t.setter.toString(); st.traps.add(l); }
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
     * The base and what is in it are theirs. {@code inTime}: left before the fight, everyone gets away with a caravan man's load; else half do, with what they could grab;
     * of the rest a third are dead, the others carried off. The state before it is kept in a folder of its own for the GM.
     */
    static String lose(FalloutakPlugin pl, boolean inTime) {
        Event e = st.event;
        if (e == null) return "! nobody is taking the base";
        backup(pl);
        Population pop = pl.roster.pop;
        Set<String> away = Locals.away();
        int home = 0, fell = 0, taken = 0;
        List<String> heads = new ArrayList<>(), names = new ArrayList<>();
        Random rnd = pl.rnd;
        for (Population.Person p : new ArrayList<>(pop.people)) {
            if (p.captive) { pop.people.remove(p); continue; }   // they walk out with the others
            if (away.contains(p.name) || !p.with.isEmpty()) continue;
            home++;
            if (inTime || rnd.nextDouble() < AWAY) continue;
            pop.people.remove(p);
            names.add(p.name);
            if (rnd.nextDouble() < Crews.DEAD_SHARE) fell++; else taken++;
        }
        for (Population.Group g : pop.groups) if (g.faction.isEmpty()) for (int k = 1; k <= g.heads; k++) {
            String id = Population.headId(g.name, k);
            if (away.contains(id)) continue;
            home++;
            if (inTime || rnd.nextDouble() < AWAY) continue;
            heads.add(id);
            if (rnd.nextDouble() < Crews.DEAD_SHARE) fell++; else taken++;
        }
        Set<String> mourned = new HashSet<>();
        for (String id : heads) if (mourned.add(Population.headGroup(id))) Society.death(pop, Population.headGroup(id), now(pl));   // one mourning a group, however many
        pl.removeHeads(heads);
        for (Population.Group g : pop.groups) { g.doing.keySet().removeIf(Population::guardActivity); while (g.young.size() > g.heads) g.young.remove(g.young.size() - 1); }
        int saved = home - fell - taken;
        List<String> carried = carry(pl.base, saved * (inTime ? KG_LEFT : KG_FLED), saved);
        Production pr = pl.production;
        int gone = 0;
        for (Production.Building b : new ArrayList<>(pr.buildings)) if (!Vehicles.is(b) || b.parked == null && b.with.isEmpty()) { pr.buildings.remove(b); gone++; }
        pr.beasts.removeIf(b -> b.with.isEmpty());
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
            Travel.map.bases.add(camp);   // they sit in it now
            if (Travel.tick != null && Travel.tickFile != null) Travel.tick.save(Travel.tickFile);
        }
        st.home = h;
        st.event = null;
        past(pl, "the base lost to " + e.name + ": " + saved + " got away, " + fell + " killed, " + taken + " carried off");
        pl.roster.save();
        pr.save();
        String s = "THE BASE IS LOST to " + e.name + ". " + saved + " of ours got away" + (fell + taken == 0 ? "" : ", " + fell + " were killed, " + taken + " carried off")
                + ". They carry " + (carried.isEmpty() ? "nothing" : String.join(", ", carried)) + ". Actions, Raid: a community may take you in, or make a new base where you stand.";
        all(s, NamedTextColor.DARK_RED);
        tellGm("raids: " + s + (names.isEmpty() ? "" : " Named: " + String.join(", ", names)) + " (" + gone + " buildings gone; the state before it is in the folder lost-" + (long) now(pl) + ")");
        for (Player q : pl.getServer().getOnlinePlayers()) menu(pl, q);
        return s;
    }

    /** What the survivors carry of the store: two weeks' food for them up to half the load, then the dearest by tier and rarity; everything else is gone, the gene bank and the grafts with it. */
    static List<String> carry(Base b, double kg, int people) {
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

    /** A community takes us in: the base is there now, and we are its people's vassals where it has a faction (a tenth of what we make). */
    static String join(FalloutakPlugin pl, String town) {
        if (!onTheRun()) return "! you have a base";
        WorldMap.Place p = Travel.map == null ? null : Travel.map.place(town);
        if (p == null) return "! no such town";
        String f = Diplomacy.seated(town);
        settle(pl, town, p.i(), p.j(), true);
        String s = f == null ? "" : " " + Diplomacy.makeSubject(Diplomacy.US, f, "vassal", 0.10) + ".";
        return town + " takes you in: your base is there now." + s;
    }

    /** A new base of our own where the party stands. */
    static String found(FalloutakPlugin pl, String name) {
        if (!onTheRun()) return "! you have a base";
        if (Travel.map == null || Double.isNaN(Travel.pi)) return "! no world map";
        int i = (int) Math.floor(Travel.pi), j = (int) Math.floor(Travel.pj);
        for (WorldMap.Src b : Travel.map.bases) if (!b.cleared && !b.gone && b.i == i && b.j == j) return "! somebody lives here: " + Reputation.name(b.key);
        settle(pl, name == null || name.isBlank() ? "Our base" : name.trim(), i, j, false);
        return st.home.name + ": your new base. Nothing stands here yet: what the survivors carried is its store.";
    }

    private static void settle(FalloutakPlugin pl, String name, int i, int j, boolean town) {
        Home h = new Home();
        h.name = name; h.i = i; h.j = j; h.town = town;
        st.home = h;
        Production pr = pl.production;
        pr.spaces.clear();
        pr.ground();   // the open ground round the new place, and what the strikes left on it
        if (Travel.map != null && Travel.map.inside(i, j)) pr.ground = Production.GROUNDS.get(Math.max(0, Math.min(3, Travel.map.groundAt(i, j))));
        pr.save();
        past(pl, "a new base: " + name);
        tellGm("raids: the players' base is now " + name);
    }

    // ------------------------------------------------------------------ the pages
    static boolean open() { return st.event != null && (!st.event.raid || st.event.seen || st.event.gate) || onTheRun(); }

    static void menu(FalloutakPlugin pl, Player p) {
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        Event e = st.event;
        Production pr = pl.production;
        boolean obeyed = ShelterPeople.obeyed(pl, p);
        if (shut(pr)) lines.add(line("The shelter is shut: nobody can come at you before you open it.", NamedTextColor.GRAY));
        else if (onTheRun()) {
            lines.add(line("The base is lost. The survivors camp with what they could carry; there is no wall round them.", NamedTextColor.RED));
            for (WorldMap.Place t : towns()) b.add(btn("Ask " + t.name() + " to take you in", Math.round(Travel.map.km(t.i() + 0.5, t.j() + 0.5, Crews.home().i() + 0.5, Crews.home().j() + 0.5)) + " km, "
                    + t.people() + " people; " + (Diplomacy.seated(t.name()) == null ? "its own town" : "under " + Reputation.name(Diplomacy.seated(t.name())) + ": you become their vassals, a tenth of what you make"),
                    x -> { say(x, join(pl, t.name())); menu(pl, x); }));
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
            boolean in = here(c);
            List<Locals.One> free = free(pl);
            Locals.One w = wish.get(p.getUniqueId());
            lines.add(line(in ? "You are here and stand on the wall yourself." : free.isEmpty() ? "Your own character is not here, and nobody is left whom you could play."
                    : "Your own character is not here: you play " + (w == null ? free.get(0) : w).label() + (w == null && free.get(0).guard() ? ", who has the watch" : "") + ".", NamedTextColor.WHITE));
            if (!in && free.size() > 1) b.add(btn("Play somebody else", "one of the base's people for this fight; what he earns is his group's, and his death is real", x -> whom(pl, x)));
            if (e.gate) b.add(btn("To the walls", "the fight for the base, everyone who is on", x -> { String r = fight(pl, x); if (!r.isEmpty()) say(x, r); if (r.startsWith("!")) menu(pl, x); }));
            if (obeyed) b.add(btn(e.gate ? "Give the base up" : "Leave the base to them", e.gate ? "half of our people get away, with what they can grab" : "there is time: everyone goes, each with " + Math.round(KG_LEFT) + " kg", x -> sure(pl, x)));
        } else lines.add(line("Nobody is at the gate.", NamedTextColor.GRAY));
        if (!shut(pr) && !onTheRun()) {
            Ground.Plan g = Ground.plan(pr);
            double km = sight(pr);
            lines.add(line("Walls and trenches: " + Math.round(100 * g.share()) + " % of " + Math.round(pr.perimeter) + " m" + (g.lengths().isEmpty() ? "" : "; whoever stands behind them lasts " + Txt.f(Math.round(10 * Ground.worth(g)) / 10.0) + " times as long")
                    + ". Watchtowers: " + g.towers() + (km > 0 ? ", they see " + Txt.f(km) + " km (" + Txt.f(Math.round(10 * warned(km, 3.75, 1)) / 10.0) + " hours of warning, half by night)" : "") + ".", NamedTextColor.WHITE));
            lines.add(line("By night " + (lamps(pr) ? "the lamps and alarms wake you" : "the geese and dogs wake you " + Math.round(100 * Taming.guard(pl.base, pr)) + " times in a hundred") + ". On guard: "
                    + Locals.free(pl.roster.pop).stream().filter(Locals.One::guard).count() + ". Traps before the walls: " + st.traps.size() + ".", NamedTextColor.WHITE));
            for (Near n : near()) {
                Will w = will(brutal(n.key()), Reputation.of(n.key()));
                lines.add(line(Reputation.name(n.key()) + " reach us: " + (w == Will.ATTACK ? "they would come to fight" : w == Will.ASK ? "they would come for tribute" : "they leave us alone")
                        + (bound(n.key(), now(pl)) ? ", but not now" : "") + ".", w == Will.ATTACK ? NamedTextColor.RED : NamedTextColor.GRAY));
            }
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
                Menus.form("Settle here", "the party's place on the world map", (v, x) -> { say(x, found(pl, v.getText("n"))); menu(pl, x); }), x -> menu(pl, x));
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
        Menus.menu(p, "Traps before the walls", List.of(line(st.traps.size() + " lie there. Ours know where; whoever comes does not.", NamedTextColor.WHITE)), b, x -> menu(pl, x));
    }

    static String lay(FalloutakPlugin pl, Player p, String name, String id) {
        if (!here(pl.character(p))) return "! you are not at the base";
        if (Battle.removeIds(p, x -> x.equals(id), 1) < 1) return "! no " + name + " with you";
        Laid l = new Laid();
        l.name = name;
        l.by = p.getUniqueId().toString();
        l.skill = pl.character(p).skill(Data.TRAPS.get(name).kind());
        st.traps.add(l);
        save();
        return "The " + name + " lies before the walls (" + st.traps.size() + " there now).";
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
        lines.add(line("What a stranger sees of the base's strength: " + Txt.f(Math.round(ours(pl))) + ".", NamedTextColor.WHITE));
        for (Near n : near()) {
            Will w = will(brutal(n.key()), Reputation.of(n.key()));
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
