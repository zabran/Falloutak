package cz.lollywood.falloutak;

import com.google.gson.JsonObject;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * TRACKING ON THE WORLD MAP (the 231st, Marek 12-27: *"it should be possible to start tracking creatures, especially specific ones, with high
 * enough Survival. Without that, resolving quest to find some animal would be really hard."*).
 * <ul>
 *   <li><b>Look for tracks</b>: {@value #LOOK_H} hour round where the party stands (something may come upon them, as any hour there): the trails of
 *   what lives within its own range and {@value #CAST_KM} km of them. The best tracker's Survival against the trail's need, a check and no
 *   roll: {@link #need}: a sneaking animal leaves less than a herd, snow tells everything, rain and asphalt hide it, a hound's nose halves
 *   what the ground hides ({@link Training#hidden}). ONE particular animal (a lone beast, a quest's) is told from the others of its kind
 *   only by {@value #ONE} more. What nobody reads is said to be there, not what it is.</li>
 *   <li><b>Follow</b>: on foot at half the pace, the march's own hours and meetings; the day's weather may stop it; a trail keeps
 *   {@value #KEEP_DAYS} days. At its end the animals, seen first: go round, hunt, ambush, catch or talk to them, as any met on the road.</li>
 *   <li>The 265th: OURS CARRIED OFF ({@link Raids.Taken}: *"It should also be possible to track them and find them later"*) leave a trail too, from the lost base to the camp they are led to, read by
 *   the same need (so many people hide it badly); at its end the camp's raiders, seen first.</li>
 *   <li>What falls or is taken at its end is gone from that very lair, and a quest that asks for it is told ({@link Quests#onTrack}).</li>
 * </ul>
 * The numbers [mine, EXAMPLE]. A flier leaves no trail ({@link #FLIERS}).
 */
final class Tracks {
    static final int BASE = 30, ONE = 40, DETAIL = 30, KEEP_DAYS = 2, LOOK_H = 1;
    static final double CAST_KM = 1.5, PACE = 0.5, THERE_KM = 0.3;
    /** The ground and the weather [mine, EXAMPLE; fresh snow is what game is counted by [real]]. */
    static final int HARD_GROUND = 20, SNOW = -30, RAIN = 20, BLACK_RAIN = 30;
    /** They fly: no trail on the ground. */
    static final Set<String> FLIERS = Set.of("creature:hornets", "creature:swarms", "creature:bees", "creature:eagleowl", "creature:bats");

    private Tracks() {}

    /** One trail round the party: whose lair, how many, how far, what reading it takes, whether it is one particular animal's, a quest's. */
    record Sign(WorldMap.Src lair, WorldMap.Kind kind, int count, double km, int need, boolean one, boolean asked) {}

    /** The trail the party follows. */
    static final class Trail {
        String key;
        int i, j, until, need;
        /** Its first stretch is known: the look itself was the roll. */
        transient boolean held;
        boolean one;
    }

    static Trail trail;
    /** What the last look found, and where and when (it stays readable while they stand there). */
    static List<Sign> found = List.of();
    static int foundAt = -1, foundDay;
    /** The lair at the end of the trail, while its animals are in the scene; the lairs whose tracking was paid for. */
    static WorldMap.Src lair;
    static Battle.Fight fight;
    static final Set<String> paid = new HashSet<>();

    static void clear() { trail = null; found = List.of(); foundAt = -1; lair = null; fight = null; paid.clear(); }

    // ------------------------------------------------------------------ the rule
    /** What the ground and the weather add. */
    static int ground(String terrain, String weather) {
        int g = terrain.equals("road") || terrain.equals("town") ? HARD_GROUND : 0;
        return g + switch (weather) { case "snow" -> SNOW; case "rain" -> RAIN; case "black rain" -> BLACK_RAIN; default -> 0; };
    }

    /** The fainter trails of the last look that a roll made out ({@link Try}); the hours till a lost one is sought again [mine]. */
    static final java.util.Set<Sign> guessed = new java.util.HashSet<>();
    static final int LOST_H = 3;

    /** The Survival a trail takes: at least 5. */
    static int need(WorldMap.Kind k, int count, boolean one, String terrain, String weather, double hour, int nose) {
        int hides = ground(terrain, weather) + Travel.light(hour);
        if (hides > 0) hides = Training.hidden(hides, nose);
        return Math.max(5, BASE + k.sneak() / 3 + (one ? ONE : 0) - Math.min(30, 5 * Math.max(0, count - 4)) - k.loud() + hides);
    }

    static boolean leavesTracks(WorldMap.Kind k) { return k != null && k.key().startsWith("creature:") && !FLIERS.contains(k.key()); }

    static int size(WorldMap.Kind k, WorldMap.Src l) { return (int) Math.max(1, Math.min(Math.round(l.animals), Math.max(1, Math.round(k.group())))); }

    static double km(WorldMap m, double i, double j, WorldMap.Src l) { return m.km(i, j, l.i + 0.5, l.j + 0.5); }

    /** The trails round a point, the easiest first: a kind's nearest two, every particular animal's; {@code asked} = the kinds the party's quests look for. */
    static List<Sign> signs(WorldMap m, double i, double j, String weather, double hour, int nose, Set<String> asked) {
        int[] c = Travel.cell(i, j);
        String t = m.terrainAt(c[0], c[1]);
        List<Sign> all = new ArrayList<>();
        for (WorldMap.Src l : m.lairs) {
            if (l.animals < 0.5 || l.cleared) continue;
            WorldMap.Kind k = m.kinds.get(l.key);
            if (!leavesTracks(k)) continue;
            double d = km(m, i, j, l);
            if (d > l.reach + CAST_KM && d > k.range() + CAST_KM) continue;
            boolean q = asked.contains(l.key), one = l.boss || q;
            int n = size(k, l);
            all.add(new Sign(l, k, n, d, need(k, n, one && !Quests.knows(l.key), t, weather, hour, nose), one, q));
        }
        for (Raids.Taken k : Raids.st.taken) {   // 285: ours, led off this way
            WorldMap.Src b = Raids.camp(k);
            WorldMap.Kind who = b == null ? null : m.kinds.get(b.key);
            if (who == null || Travel.today > k.day + KEEP_DAYS || off(m, i, j, k) > CAST_KM) continue;
            int n = k.n() + k.players.size() + Raids.host(b);
            all.add(new Sign(b, who, n, km(m, i, j, b), need(who, n, false, t, weather, hour, nose), true, true));
        }
        all.sort(Comparator.comparingDouble(Sign::km));
        Map<String, Integer> of = new HashMap<>();
        List<Sign> out = new ArrayList<>();
        for (Sign s : all) if (s.one() || of.merge(s.lair().key, 1, Integer::sum) <= 2) out.add(s);
        out.sort(Comparator.comparing((Sign s) -> !s.asked()).thenComparingInt(Sign::need).thenComparingDouble(Sign::km));
        return out;
    }

    /** How far a point lies from the way they were led, from the lost base to the camp, km. */
    static double off(WorldMap m, double i, double j, Raids.Taken k) {
        double ax = (k.j - k.fj) * m.ex, ay = (k.i - k.fi) * m.ey, px = (j - 0.5 - k.fj) * m.ex, py = (i - 0.5 - k.fi) * m.ey, l = ax * ax + ay * ay;
        double s = l <= 0 ? 0 : Math.max(0, Math.min(1, (px * ax + py * ay) / l));
        return Math.hypot(px - s * ax, py - s * ay);
    }

    /** A camp of people's, not a lair. */
    static boolean people(WorldMap.Src l) { return !l.lair && l.fighters > 0; }

    /** How many wait at the end of the trail: the pack, or those who stand in a camp. */
    static int many(WorldMap.Kind k, WorldMap.Src l) { return people(l) ? Raids.host(l) : size(k, l); }

    /** Where to, in words ("north-west"). */
    static String way(WorldMap m, double i, double j, WorldMap.Src l) {
        double de = (l.j + 0.5 - j) * m.ex, dn = -(l.i + 0.5 - i) * m.ey;
        return Barter.DIRS[(int) Math.floorMod(Math.round(Math.toDegrees(Math.atan2(de, dn)) / 45), 8L)];
    }

    /** A trail as his Survival reads it: the kind and the way; {@value #DETAIL} over its need the number and the distance too. */
    static String text(Sign s, double skill, String way) {
        String much = s.count() == 1 ? "a lone one" : s.count() <= 3 ? "a few" : s.count() <= 7 ? "a group" : "a herd";
        if (skill >= s.need() + DETAIL) much = (s.count() == 1 ? "a lone one" : s.count() + " of them") + String.format(Locale.ROOT, ", %.1f km", s.km());
        return (people(s.lair()) ? "OURS, led off by " + s.kind().name() : s.kind().name()) + ": " + much + ", to the " + way;
    }

    // ------------------------------------------------------------------ the party's
    /** The party's best tracker now: his Survival as a scout's. */
    static double skill(FalloutakPlugin pl, Player p) {
        List<Character> cs = new ArrayList<>();
        double nose = 0;
        for (Player q : Travel.party(p)) { cs.add(pl.character(q)); nose = Math.max(nose, Genes.track(pl.character(q))); }
        return Travel.scouting(cs) + nose;   // TODO 269: a nose on the trail
    }

    private static int nose(FalloutakPlugin pl) { return pl.production == null ? 0 : Training.nose(pl.production, null); }

    private static boolean standing() {
        int[] c = Travel.cell(Travel.pi, Travel.pj);
        return foundAt == c[0] * Travel.map.w + c[1] && foundDay == Travel.today;
    }

    /** An hour round the place, everybody's; a meeting may come of it. */
    static String look(FalloutakPlugin pl, Player p, Random rnd) {
        if (Travel.map == null || Double.isNaN(Travel.pi)) return "! no world map is loaded";
        if (!Travel.scene.isEmpty()) return "! an encounter waits (" + Travel.sceneShort() + ")";
        List<Player> ps = Travel.party(p);
        List<Character> cs = new ArrayList<>();
        for (Player q : ps) cs.add(pl.character(q));
        Character lead = pl.character(p);
        Travel.dayWeather(lead);
        String stop = Travel.cover(cs);   // TODO 75
        if (!stop.isEmpty()) return stop;
        Travel.Walk wk = Travel.stay(LOOK_H, lead.hourOfDay(), Travel.geiger(pl, ps), rnd);
        for (Character c : cs) { c.outside = true; Hud.pass(c, wk.hours() * 60); }
        Travel.today = lead.day();
        Travel.dayWeather(lead);
        StringBuilder out = new StringBuilder();
        if (!wk.encs().isEmpty()) {
            found = List.of(); foundAt = -1;
            out.append("You look for tracks, and something comes: ");
            Travel.meet(wk.encs(), cs, lead, rnd, out);
            Travel.save();
            return out.toString();
        }
        int[] c = Travel.cell(Travel.pi, Travel.pj);
        found = signs(Travel.map, Travel.pi, Travel.pj, Travel.weather, lead.hourOfDay(), nose(pl), Quests.tracked(p));
        foundAt = c[0] * Travel.map.w + c[1]; foundDay = Travel.today;
        double s = Travel.scouting(cs);
        guessed.clear();
        for (Sign x : found) if (s < x.need() && Try.at(Travel.scout(cs), s, x.need(), rnd).ok()) guessed.add(x);   // 61: a fainter one is a roll
        long read = found.stream().filter(x -> s >= x.need() || guessed.contains(x)).count();
        Travel.save();
        return "An hour round here (" + Travel.map.terrainAt(c[0], c[1]) + ", " + Travel.weather + "): " + (found.isEmpty() ? "no animal's trail." : read + " of " + found.size() + " trails read (your best Survival " + Math.round(s) + ").");
    }

    /** Takes up a trail of the last look. */
    static String take(FalloutakPlugin pl, Player p, Sign s) {
        boolean guess = guessed.contains(s);
        if (skill(pl, p) < s.need() && !guess) return "! none of you could read this trail (Survival " + s.need() + ")";
        trail = new Trail();
        trail.key = s.lair().key; trail.i = s.lair().i; trail.j = s.lair().j; trail.until = Travel.today + KEEP_DAYS; trail.need = s.need(); trail.one = s.one(); trail.held = guess;
        return follow(pl, p, false, pl.rnd);
    }

    /** The lair the trail leads to: that kind's nearest to where it stood (the pack may have moved a little since), null when nothing lives there now. */
    static WorldMap.Src lairOf(WorldMap m, Trail t) {
        WorldMap.Src best = null;
        double bd = 3;
        for (Raids.Taken k : Raids.st.taken) if (k.key.equals(t.key) && k.i == t.i && k.j == t.j) return Raids.camp(k);
        for (WorldMap.Src l : m.lairs) if (l.key.equals(t.key) && l.animals >= 0.5) { double d = m.km(t.i, t.j, l.i, l.j); if (d < bd) { bd = d; best = l; } }
        return best;
    }

    /** On along the trail: half the pace, on foot; at its end the animals, seen first. */
    static String follow(FalloutakPlugin pl, Player p, boolean push, Random rnd) {
        if (trail == null) return "! no trail to follow: look for tracks first";
        if (!Travel.scene.isEmpty()) return "! an encounter waits (" + Travel.sceneShort() + ")";
        WorldMap m = Travel.map;
        Character lead = pl.character(p);
        List<Character> cs = new ArrayList<>();
        for (Player q : Travel.party(p)) cs.add(pl.character(q));
        if (Vehicles.ride(pl.production, cs) != null) return "! a trail is followed on foot: leave what you ride or drive here first (Travel)";
        WorldMap.Kind k = m.kinds.get(trail.key);
        WorldMap.Src l = k == null ? null : lairOf(m, trail);
        if (l == null || lead.day() > trail.until) { trail = null; Travel.save(); return "! the trail has gone cold"; }
        Travel.dayWeather(lead);
        int[] c = Travel.cell(Travel.pi, Travel.pj);
        int need = need(k, many(k, l), trail.one && !people(l) && !Quests.knows(k.key()), m.terrainAt(c[0], c[1]), Travel.weather, lead.hourOfDay(), nose(pl));
        double s = Travel.scouting(cs);
        if (s < need && !trail.held) {
            String no = Try.again(lead, "trail");
            if (!no.isEmpty()) return no;
            Try.Roll roll = Try.at(Travel.scout(cs), s, need, rnd);
            if (!roll.ok()) {
                for (Character x : cs) Try.wait(x, "trail", LOST_H);
                return "! you lose it in this (" + Travel.weather + ", " + String.format(Locale.ROOT, "%02d:%02d", (int) lead.hourOfDay(), (int) (lead.hourOfDay() * 60) % 60) + ")" + roll.text("Survival") + ": again in " + LOST_H + " h; it keeps till tomorrow night at most";
            }
        }
        trail.held = false;
        String out = "";
        if (km(m, Travel.pi, Travel.pj, l) > THERE_KM) {
            out = Travel.goTo(pl, p, "the trail of " + k.name(), l.i + 0.5, l.j + 0.5, PACE, push, rnd);
            if (out.startsWith("!")) return out;
            if (!Travel.scene.isEmpty() || km(m, Travel.pi, Travel.pj, l) > THERE_KM) return out;
        }
        trail = null;
        return before(pl, p, l, k, many(k, l), people(l) || rnd.nextDouble() < m.hostile(k, Travel.season), need, out, rnd);
    }

    /** At its end: they are before the party, seen first; the first time there the check's XP. */
    static String before(FalloutakPlugin pl, Player p, WorldMap.Src l, WorldMap.Kind k, int n, boolean hostile, int need, String out, Random rnd) {
        WorldMap m = Travel.map;
        lair = l;
        Travel.Met met = Travel.met(new WorldMap.Encounter(k, hostile ? "fight" : k.peace(), n), true, true, rnd);
        met.difficulty = need;
        int[] c = Travel.cell(Travel.pi, Travel.pj);
        Travel.sceneTerrain = m.terrainAt(c[0], c[1]);
        Travel.sceneDifficulty = need;
        Travel.scene.add(met);
        StringBuilder b = new StringBuilder(out.isEmpty() ? "" : out + "\n");
        b.append(people(l) ? "Their camp is before you, and they do not know of you: " + n + " come at you when it begins" + (l.fighters > n + 0.5 ? ", of " + Math.round(l.fighters) : "") + ". Ours are kept there: whoever beats the camp sets ours free.\n" : "The trail ends: they are before you, the wind in your face, and they do not know of you.\n").append(Travel.sceneText());
        if (paid.add(l.key + ":" + l.i + ":" + l.j)) {   // the check's XP, once a lair (06b §2: a skill check pays its difficulty)
            Player who = p;
            double bs = -1;
            for (Player q : Travel.party(p)) { double v = pl.character(q).skill("Survival"); if (v > bs) { bs = v; who = q; } }
            b.append("\n").append(pl.roster.award(who, Travel.dodgeXp(need), "a trail followed to its end (Survival " + need + ")"));
        }
        Quests.onTrack(p, k.key());   // it tells the party itself
        Menus.tellGm("travel: tracked " + k.key() + " (" + n + ", " + (hostile ? "hostile" : "peaceful") + ") to its lair, Survival " + need);
        Travel.save();
        return b.toString();
    }

    /** The fight at the trail's end is over: what fell or was taken there is gone from that lair. */
    static void afterFight() {
        if (lair == null || fight == null) return;
        int gone = 0;
        int fled = 0;
        for (Battle.Target t : fight.targets.values()) if (!t.ally && !t.machine && t.escaped) fled++; else if (!t.ally && !t.inFight()) gone++;
        if (people(lair)) { Raids.stormed(Menus.pl, lair, gone, fled, Travel.beaten(fight)); lair = null; fight = null; return; }
        lair.animals = Math.max(0, lair.animals - gone);
        if (lair.boss && gone >= 1 && Travel.beaten(fight)) lair.animals = 0;
        lair = null;
        fight = null;
        if (Travel.tick != null && Travel.tickFile != null) Travel.tick.save(Travel.tickFile);
    }

    /** One caught alive there leaves the lair too. */
    static void caught(int n) { if (lair != null) lair.animals = Math.max(0, lair.animals - n); }

    // ------------------------------------------------------------------ the pages
    static void buttons(FalloutakPlugin pl, Player p, List<Component> lines, List<Ui.Btn> b) {
        if (trail != null) {
            WorldMap.Kind k = Travel.map.kinds.get(trail.key);
            lines.add(Menus.line("You are on a trail: " + (k == null ? "?" : k.name()) + String.format(Locale.ROOT, ", about %.0f km on.", Math.ceil(Travel.map.km(Travel.pi, Travel.pj, trail.i + 0.5, trail.j + 0.5))), NamedTextColor.GOLD));
            b.add(Menus.btn("Follow the trail", "on foot at half the pace, reading the ground; the day's weather and the dark may hide it (Survival)",
                    x -> { Menus.say(x, follow(pl, x, false, pl.rnd)); Travel.menu(pl, x); }));
            b.add(Menus.btn("Let the trail go", "it keeps " + KEEP_DAYS + " days", x -> { trail = null; Travel.save(); Travel.menu(pl, x); }));
        }
        b.add(Menus.btn("Look for tracks", "an hour round here: which animals live near and which way (Survival " + Math.round(skill(pl, p)) + " your best); snow tells the most, rain, the dark and asphalt hide them; "
                + "one particular animal is the hardest to tell", x -> { Menus.say(x, look(pl, x, pl.rnd)); if (Travel.scene.isEmpty()) page(pl, x); else Travel.menu(pl, x); }));
        if (!found.isEmpty() && standing()) b.add(Menus.btn("The tracks round you (" + found.size() + ")", "what the last look found", x -> page(pl, x)));
    }

    static void page(FalloutakPlugin pl, Player p) {
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        double s = skill(pl, p);
        List<Integer> hard = new ArrayList<>();
        for (Sign x : found) {
            if (x.lair().animals < 0.5 && !people(x.lair())) continue;
            if (s < x.need() && !guessed.contains(x)) { hard.add(x.need()); continue; }
            String t = text(x, s, way(Travel.map, Travel.pi, Travel.pj, x.lair()));
            b.add(Menus.btn((x.asked() ? "★ " : "") + "Follow: " + t, (x.asked() ? "what your quest looks for; " : x.one() ? "one particular animal; " : "") + "Survival " + x.need() + " holds this trail here and now" + (s < x.need() ? " (you guessed right)" : ""),
                    y -> { Menus.say(y, take(pl, y, x)); Travel.menu(pl, y); }));
        }
        lines.add(Menus.line(b.isEmpty() ? "No trail you can read." : "The ground tells your best tracker (Survival " + Math.round(s) + "):", NamedTextColor.WHITE));
        if (!hard.isEmpty()) {
            hard.sort(null);
            lines.add(Menus.line((hard.size() == 1 ? "One more faint trail" : hard.size() + " more faint trails") + " none of you can read: Survival " + String.join(", ", hard.stream().distinct().limit(6).map(String::valueOf).toList())
                    + " would. Fresh snow, daylight or a hound's nose help.", NamedTextColor.GRAY));
        }
        Menus.menu(p, "Tracks", lines, b, y -> Travel.menu(pl, y));
    }

    // ------------------------------------------------------------------ the save (with the journey's)
    static void save(JsonObject o) {
        if (trail == null) return;
        JsonObject t = new JsonObject();
        t.addProperty("key", trail.key); t.addProperty("i", trail.i); t.addProperty("j", trail.j); t.addProperty("until", trail.until);
        t.addProperty("need", trail.need); t.addProperty("one", trail.one);
        o.add("trail", t);
    }

    /** Read back; {@code di}, {@code dj}: the save's box moved onto this map's. */
    static void load(JsonObject o, int di, int dj) {
        if (!o.has("trail")) return;
        JsonObject t = o.getAsJsonObject("trail");
        trail = new Trail();
        trail.key = t.get("key").getAsString(); trail.i = t.get("i").getAsInt() + di; trail.j = t.get("j").getAsInt() + dj; trail.until = t.get("until").getAsInt();
        trail.need = t.get("need").getAsInt(); trail.one = t.get("one").getAsBoolean();
    }
}
