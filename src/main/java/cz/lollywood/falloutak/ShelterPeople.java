package cz.lollywood.falloutak;

import com.google.gson.Gson;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.choice;
import static cz.lollywood.falloutak.Menus.form;
import static cz.lollywood.falloutak.Menus.line;
import static cz.lollywood.falloutak.Menus.say;
import static cz.lollywood.falloutak.Menus.tellGm;

/**
 * TODO 118, THE SHELTER'S PEOPLE AND WHO LEADS THEM (Lore `12-PROLOGUE` §3; Marek 12-13, the 30th: *"Then the first issues (getting
 * leadership) ... If they fail, they are ruled by someone incompetent until they get into power in any way needed."*; the 191st: nobody is
 * put there by the AI, the people let him). Every name and number mine, EXAMPLE.
 * <ul>
 *   <li><b>the people</b>: as many as the shelter has beds (the GM's number, 50-200 expected); each player's character has his ten (his file of
 *   2024: *"10 lidí/PC"*, a group each), the rest are whoever was in the shopping centre on day D: {@link #KINDS}, about a dozen a group;</li>
 *   <li><b>the first gathering</b>: strangers follow the one who talks the most and sounds the surest, able or not (MacLaren 2020, Anderson
 *   2012 [R]): a group of the crowd backs the candidate with the best Rhetorics + what it has with him; a player's ten back whom he says; more
 *   than half of the heads choose (the Copiapó miners' 17 of 33 [R]), else the two strongest again;</li>
 *   <li><b>the coach</b>, who talks superbly and can do nothing else: his followers' hands are wasted on his programme but for his Leadership's
 *   %, the leadership eats first, the rations are cut though the food lasts for years, their demands go unheard, the medicines are put aside;</li>
 *   <li><b>into power in any way needed</b>: the groups won one by one (a talk, a promise, an event met before their eyes), then another
 *   gathering; the store's record shown (the auditor's account); a deal (he is a good Speaker); a coup or a scheme (`06b` §7-§8); the GM's word.
 *   However he falls, {@link #sync} sees it: his orders end, what he put aside is found.</li>
 * </ul>
 */
final class ShelterPeople {
    private ShelterPeople() {}

    /** The beds, the most the GM may set, a player's own people, a group of the crowd's about (06b §1: 5-15) and the most groups. */
    static final int BEDS = 116, MOST = 200, TEN = 10, A_GROUP = 12;
    /** The first gathering comes by itself after so many days; another one a month after the last, called by a third of the heads (06b §5's recall). */
    static final int GATHER = 3, AGAIN = 30;
    static final double RECALL = 1 / 3.0;
    /** A talk's need, its worth and days; a week between one's talks; a promise's; an event met and unmet; the record shown. */
    static final double TALK = 50, WON = 10, WON_DAYS = 60, LOST = -5, LOST_DAYS = 14, DEED = 5, DEED_DAYS = 90, UNMET = -5, UNMET_DAYS = 60, SHOWN = -30, SHOWN_DAYS = 90;
    static final int WEEK = 7;
    /** Somebody took charge: what it is worth to him and for how long; a player's own people with him; his mornings' cheer. */
    static final double CHARGE = 10, CHARGE_DAYS = 15, OWN = 30, MORNINGS = 3;
    /** It fades: so many lines of it, each a half-month longer (gone at once it would be a blow, 06b §7's jump). */
    static final int FADES = 4;
    /** The days before he cuts the rations; the share of the medicines he puts aside a week, and in all. */
    static final int BELTS = 14;
    static final double ASIDE = 0.05, ASIDE_MOST = 0.25;
    /** What the leadership is worth in XP, as a hard event ({@link ShelterYear#xp}). */
    static final long XP = 200;

    static final String PROGRAMME = "the coach's programme", COACH = "Viktor Úspěšný";
    /** What he can do: talk. */
    static final Map<String, Integer> HIS = Map.of("Rhetorics", 75, "Leadership", 20, "Economy", 20);

    /** A group of the crowd: its name, who they are, its interest (06b §3), its trades, its leanings (06f), who of it cannot work and their share. */
    record Kind(String name, String who, String interest, List<String> trades, Map<String, Integer> leanings, String resting, double share) {}

    /** Who was in the shopping centre on day D, in the order they fill the shelter. */
    static final List<Kind> KINDS = List.of(
            new Kind("The centre's staff", "its guards, technicians and cleaners, on a team-building day with the coach", "safety",
                    List.of("Engineering", "Crafting", "Athletics"), Map.of("kids", 0), "", 0),
            new Kind("The family corner", "parents with their children, from the play corner", "families",
                    List.of("Economy", "Medicine", "Crafting"), Map.of("kids", 2, "gambling", 0, "brothel", 0), "children", 0.4),
            new Kind("The student crowd", "students and apprentices from the food court", "hours",
                    List.of("Computer Science", "Athletics", "Pilot"), Map.of("kids", 0, "social", 2, "drink", 2), "", 0),
            new Kind("The parish choir", "the faithful, who sang on the ground floor", "faith",
                    List.of("Medicine", "Survival", "Biology"), Map.of("faith", 2, "gambling", 0, "drink", 0, "brothel", 0), "", 0),
            new Kind("The shopkeepers' guild", "the shops' own people", "trade",
                    List.of("Economy", "Crafting", "Rhetorics"), Map.of("kids", 1), "", 0),
            new Kind("The seniors' club", "the pensioners, over a coffee as every day", "food",
                    List.of("Crafting", "Biology", "Survival"), Map.of("kids", 0, "faith", 1, "drink", 1, "brothel", 0), "the old", 0.5));

    static Kind kind(String group) { for (Kind k : KINDS) if (k.name().equalsIgnoreCase(group)) return k; return null; }

    // ------------------------------------------------------------------ the state
    static final class State {
        /** Everyone in the shelter (0 = the GM sets the groups by hand); the players he expects (their tens kept free until the gathering). */
        int beds, players;
        /** A player's group → his character's name; whom it backs, when he says so. */
        Map<String, String> founders = new LinkedHashMap<>(), voice = new LinkedHashMap<>();
        List<String> crowd = new ArrayList<>(), standing = new ArrayList<>();
        String coach = "";
        /** They have gathered once (the day of the last time); he leads (since), has cut the rations, his record was shown; the XP paid. */
        boolean met, ruled, cut, shown, paid;
        long metAt, since, offered = -1000;
        Map<String, Long> talked = new LinkedHashMap<>();
        /** What he put aside of the medicines, and what there was at first, by the store's row. */
        Map<String, Integer> aside = new LinkedHashMap<>(), first = new LinkedHashMap<>();
    }

    static State st = new State();
    static Path file;

    static void load(Path folder) {
        file = folder.resolve("shelter-people.json");
        st = new State();
        if (!Files.isRegularFile(file)) return;
        try { State s = new Gson().fromJson(Store.readText(file), State.class); if (s != null) st = s; } catch (Exception e) { /* a broken file: nobody has gathered yet */ }
    }

    static void save() { if (file != null) Store.save(file, new Gson().toJsonTree(st).getAsJsonObject()); }

    static void reset() { st = new State(); }

    private static void keep(FalloutakPlugin pl) { save(); pl.roster.save(); pl.production.save(); }

    private static Population pop(FalloutakPlugin pl) { return pl.roster.pop; }

    private static double now(FalloutakPlugin pl) { return pl.roster.pop.worldHours; }

    // ------------------------------------------------------------------ the people
    /** The prologue begins: so many people in all (0: the GM's own groups), the players expected among them; nobody leads yet. */
    static void start(FalloutakPlugin pl, int beds, int players) {
        reset();
        st.beds = Math.max(0, Math.min(MOST, beds));
        st.players = Math.max(0, players);
        if (st.beds == 0) return;
        Population pop = pop(pl);
        pop.government = "assembly";   // strangers with nobody's order over them
        pop.leader = "";
        settle(pl, false);
        if (!st.crowd.isEmpty()) {
            st.coach = COACH;
            Population.Group g = pop.group(st.crowd.get(0));
            Population.Person c = new Population.Person();
            c.name = COACH;
            c.group = g.name;
            c.born = 2002;
            c.skills.putAll(HIS);
            Character sb = pl.roster.statblock(g.name);
            if (sb != null) c.hp = c.hpMax = sb.hpMax();
            pop.people.removeIf(x -> x.name.equalsIgnoreCase(COACH));
            pop.people.add(c);
            g.heads = Math.max(1, g.heads - 1);   // he is one of them
        }
    }

    /** The players' own groups → their characters: founded here, or the GM's with a character in them. */
    static Map<String, String> tens(FalloutakPlugin pl) {
        Map<String, String> m = new LinkedHashMap<>();
        Population pop = pop(pl);
        for (Map.Entry<String, String> e : st.founders.entrySet()) if (ours(pop.group(e.getKey()))) m.put(pop.group(e.getKey()).name, e.getValue());
        for (Character c : pl.characters.values()) {
            Population.Group g = c.group == null || c.group.isBlank() || c.name.isBlank() ? null : pop.group(c.group);
            if (ours(g) && !st.crowd.contains(g.name)) m.putIfAbsent(g.name, c.name);
        }
        return m;
    }

    private static boolean ours(Population.Group g) { return g != null && g.faction.isEmpty(); }

    /** How many of the beds are the crowd's: all but the players' and their people's; until they gather, the expected players' too. */
    static int crowd(FalloutakPlugin pl, boolean gathering) {
        Map<String, String> tens = tens(pl);
        int own = tens.size();
        for (Population.Group g : pop(pl).groups) if (ours(g) && !st.crowd.contains(g.name)) own += pop(pl).members(g.name);
        return Math.max(0, st.beds - (gathering ? own : Math.max(own, st.players * (TEN + 1))));
    }

    /** The heads of each group of the crowd: about {@link #A_GROUP} in as many of the {@link #KINDS} as there are people for, the odd ones to the first. */
    static List<Integer> share(int people) {
        int n = Math.max(people > 0 ? 1 : 0, Math.min(KINDS.size(), (int) Math.round(people / (double) A_GROUP)));
        List<Integer> l = new ArrayList<>();
        for (int i = 0; i < n; i++) l.add(people / n + (i < people % n ? 1 : 0));
        return l;
    }

    /** The crowd fills the beds the players' people leave (until they have gathered): made once, then only grown or thinned. */
    static void settle(FalloutakPlugin pl, boolean gathering) {
        if (st.met || st.beds == 0) return;
        Population pop = pop(pl);
        int people = crowd(pl, gathering);
        if (st.crowd.isEmpty()) {
            List<Integer> heads = share(people);
            for (int i = 0; i < heads.size(); i++) {
                Kind k = KINDS.get(i);
                if (pop.group(k.name()) != null) continue;   // the GM's own of that name stays his
                Population.Group g = pop.groupOrNew(k.name());
                st.crowd.add(g.name);
                g.interest = k.interest();
                g.leanings.putAll(k.leanings());
                if (pl.roster.statblock(g.name) == null) pl.roster.putStatblock(g.name, block(g.name, "Human", k.trades(), true));
                size(pl, g, heads.get(i));
            }
            return;
        }
        List<Integer> heads = new ArrayList<>();
        for (int i = 0; i < st.crowd.size(); i++) heads.add(people / st.crowd.size() + (i < people % st.crowd.size() ? 1 : 0));
        for (int i = 0; i < st.crowd.size(); i++) {
            Population.Group g = pop.group(st.crowd.get(i));
            if (g != null) size(pl, g, Math.max(0, heads.get(i) - pop.membersOf(g.name).size()));
        }
    }

    /** A group of the crowd at so many heads, those who cannot work among them. */
    private static void size(FalloutakPlugin pl, Population.Group g, int heads) {
        if (heads > g.heads) { int n = heads - g.heads; g.heads = heads; Venereal.arrivals.accept(g, n); }
        else if (heads < g.heads) {
            List<String> ids = new ArrayList<>();
            for (int k = g.heads; k > heads; k--) ids.add(Population.headId(g.name, k));
            pl.removeHeads(ids);
        }
        Kind k = kind(g.name);
        if (k == null || k.resting().isEmpty()) return;
        int n = (int) Math.round(g.heads * k.share());
        if (n > 0) g.doing.put(k.resting(), n); else g.doing.remove(k.resting());
    }

    /** A group's statblock at level 1: average people of the template, three trades, the points in them or left to spend. */
    static Character block(String name, String template, List<String> trades, boolean spend) {
        Character c = Character.blank(name, template);
        c.tags.addAll(trades);
        int points = c.skillRate();
        if (!spend) { c.unspentSkillPoints = points; return c; }
        for (int i = 0; i < points; i++) c.points[Rules.skillIndex(trades.get(i % trades.size()))] += 2;   // a tagged skill's point is worth two
        return c;
    }

    /** A player's ten people (06 §5, the start package): their group, its name and template and three trades his. "" when done, else "! why". */
    static String found(FalloutakPlugin pl, Character c, String name, String template, List<String> trades) {
        String n = name == null ? "" : name.trim();
        if (!Store.validName(n)) return "! they need a name: letters, digits, spaces, ', _ and -";
        if (pop(pl).group(n) != null) return "! there is a group " + n + " already";
        if (trades.size() != 3 || trades.stream().distinct().count() != 3) return "! three different trades";
        if (c.name == null || c.name.isBlank()) return "! make your character first";
        if (c.group != null && pop(pl).group(c.group) != null) return "! you have your people: " + c.group;
        Population.Group g = pop(pl).groupOrNew(n);
        g.heads = TEN;
        c.group = g.name;
        st.founders.put(g.name, c.name);
        if (pl.roster.statblock(g.name) == null) pl.roster.putStatblock(g.name, block(g.name, template, trades, false));
        Venereal.arrivals.accept(g, TEN);
        if (st.ruled) Society.live(g.loyaltyLines, "own", "they follow " + c.name, OWN);
        settle(pl, false);
        return "";
    }

    // ------------------------------------------------------------------ whom they follow
    /** The coach is among them and may still be followed: he leads, or nobody has yet. */
    static boolean coach(FalloutakPlugin pl) { return !st.coach.isEmpty() && (st.ruled || !st.met) && pop(pl).person(st.coach) != null; }

    /** Those they may follow: the coach, then the players' characters who stand. */
    static List<String> candidates(FalloutakPlugin pl) {
        List<String> l = new ArrayList<>();
        if (coach(pl)) l.add(st.coach);
        l.addAll(st.standing);
        return l;
    }

    /** What a candidate is to a group of the crowd: his Rhetorics, and its loyalty (the leader's) or its lines with the players. */
    static double appeal(FalloutakPlugin pl, Population.Group g, String who) {
        double talk = pl.skillOf(who, "Rhetorics");
        return talk + (who.equals(st.coach) ? st.ruled ? Society.loyalty(g, now(pl)) : 0 : Society.sum(g.players, now(pl)));
    }

    /** Whom a group backs among these: a player's own as he says (himself when he stands, else the first who does), the crowd's the greatest appeal; a tie the first's, the coach's. */
    static String backs(FalloutakPlugin pl, Population.Group g, List<String> who) {
        if (who.isEmpty()) return "";
        String own = tens(pl).get(g.name);
        if (own != null) {
            String v = st.voice.get(g.name);
            if (v != null && who.contains(v)) return v;
            if (who.contains(own)) return own;
            for (String w : who) if (!w.equals(st.coach)) return w;
            return who.get(0);
        }
        String best = "";
        double top = Double.NEGATIVE_INFINITY;
        for (String w : who) { double a = appeal(pl, g, w); if (a > top + 1e-9) { top = a; best = w; } }
        return best;
    }

    /** Our groups with people, the crowd's and the players'. */
    static List<Population.Group> groups(FalloutakPlugin pl) {
        List<Population.Group> l = new ArrayList<>();
        for (Population.Group g : pop(pl).groups) if (ours(g) && pop(pl).members(g.name) > 0) l.add(g);
        return l;
    }

    /** The heads behind each: a group's all as one (06b §1: flat inside), its player's character with them. */
    static Map<String, Integer> tally(FalloutakPlugin pl, List<String> who) {
        Map<String, Integer> m = new LinkedHashMap<>();
        for (String w : who) m.put(w, 0);
        Map<String, String> tens = tens(pl);
        for (Population.Group g : groups(pl)) {
            String b = backs(pl, g, who);
            if (!b.isEmpty()) m.merge(b, pop(pl).members(g.name) + (tens.containsKey(g.name) ? 1 : 0), Integer::sum);
        }
        return m;
    }

    private static int sum(Map<String, Integer> m) { int n = 0; for (int v : m.values()) n += v; return n; }

    /** The one with more than half of the heads, "" when nobody has. */
    static String majority(Map<String, Integer> tally) {
        int all = sum(tally);
        for (Map.Entry<String, Integer> e : tally.entrySet()) if (2 * e.getValue() > all) return e.getKey();
        return "";
    }

    /** The two with the most heads, the first of a tie first. */
    static List<String> two(Map<String, Integer> tally) {
        List<String> l = new ArrayList<>(tally.keySet());
        l.sort((a, b) -> tally.get(b) - tally.get(a));
        return new ArrayList<>(l.subList(0, Math.min(2, l.size())));
    }

    /** The players' candidate with the most heads behind him, "" when none stands. */
    static String challenger(FalloutakPlugin pl) {
        String best = "";
        int top = -1;
        for (Map.Entry<String, Integer> e : tally(pl, candidates(pl)).entrySet()) if (st.standing.contains(e.getKey()) && e.getValue() > top) { top = e.getValue(); best = e.getKey(); }
        return best;
    }

    /** The share of the heads that would not follow the coach. */
    static double against(FalloutakPlugin pl) {
        Map<String, Integer> t = tally(pl, candidates(pl));
        int all = sum(t);
        return all == 0 ? 0 : 1 - t.getOrDefault(st.coach, 0) / (double) all;
    }

    /** Is this group with the players: a player's own that does not back the coach, or one won over. */
    static boolean withUs(FalloutakPlugin pl, Population.Group g) { return !st.ruled || !backs(pl, g, candidates(pl)).equals(st.coach); }

    // ------------------------------------------------------------------ the gathering
    /** Why they do not gather now, "" when they do. */
    static String notNow(FalloutakPlugin pl, long day) {
        if (groups(pl).isEmpty()) return "there is nobody to gather";
        if (st.met && !st.ruled && !pop(pl).leader.isEmpty()) return pop(pl).leader + " leads: a new leader comes by the faction's own ways (The faction)";
        if (candidates(pl).isEmpty()) return "nobody stands";
        if (!st.met || !st.ruled) return "";
        if (st.standing.isEmpty()) return "nobody stands against " + st.coach;
        if (day < st.metAt + AGAIN) return "they gathered " + (day - st.metAt) + " days ago: again in " + (st.metAt + AGAIN - day);
        if (against(pl) < RECALL - 1e-9) return "a third of the people must want it, " + Math.round(100 * against(pl)) + " % do";
        return "";
    }

    /** They gather and choose; the lines for everyone. */
    static List<String> gather(FalloutakPlugin pl, long day) {
        List<String> out = new ArrayList<>();
        String no = notNow(pl, day);
        if (!no.isEmpty()) return new ArrayList<>(List.of("! " + no));
        settle(pl, true);
        List<String> who = candidates(pl);
        Map<String, Integer> t = tally(pl, who);
        out.add("* THE GATHERING, day " + day + ": " + told(t) + ".");
        String won = majority(t);
        if (won.isEmpty() && who.size() > 1) {
            t = tally(pl, two(t));
            out.add("* Nobody has more than half: again between the two strongest. " + told(t) + ".");
            won = majority(t);
            if (won.isEmpty()) won = two(t).get(0);
        }
        st.met = true;
        st.metAt = day;
        if (won.isEmpty()) return out;
        if (won.equals(st.coach)) {
            if (st.ruled) { out.add("* " + won + " stays."); keep(pl); return out; }
            out.addAll(rule(pl, day));
        } else out.addAll(power(pl, won, "the people's vote"));
        keep(pl);
        return out;
    }

    private static String told(Map<String, Integer> t) {
        StringBuilder s = new StringBuilder();
        for (Map.Entry<String, Integer> e : t.entrySet()) s.append(s.length() == 0 ? "" : ", ").append(e.getKey()).append(' ').append(e.getValue());
        return s + " of " + sum(t);
    }

    // ------------------------------------------------------------------ the coach leads
    /** The people let him lead. */
    private static List<String> rule(FalloutakPlugin pl, long day) {
        Population pop = pop(pl);
        st.ruled = true;
        st.since = day;
        pop.leader = st.coach;
        pop.laws.put("food", "leaders first");
        Map<String, String> tens = tens(pl);
        for (Population.Group g : groups(pl)) {
            if (tens.containsKey(g.name)) Society.live(g.loyaltyLines, "own", "they follow " + tens.get(g.name), OWN);
            else for (int i = 1; i <= FADES; i++) Society.add(g.loyaltyLines, "coach" + i, i == 1 ? "somebody took charge at last" : "and he sounds so sure", CHARGE, CHARGE_DAYS * i, now(pl));
        }
        programme(pl);
        return List.of("* " + st.coach + " leads the shelter. His first orders: the leadership eats first, and everybody who believes in him meets for the programme every morning, after lunch and before dinner.");
    }

    /**
     * His programme: of each group that follows him only his Leadership's % of its able hands are left for work, the rest meet; hands over
     * that leave the crews. A group won over, or everyone once he is gone, is free of it.
     */
    static void programme(FalloutakPlugin pl) {
        Population pop = pop(pl);
        List<String> who = candidates(pl);
        for (String n : st.crowd) {
            Population.Group g = pop.group(n);
            if (g == null) continue;
            boolean his = st.ruled && backs(pl, g, who).equals(st.coach);
            g.doing.remove(PROGRAMME);
            int able = Math.max(0, g.heads - g.busy()), wasted = his ? (int) Math.round(able * (1 - pl.skillOf(st.coach, "Leadership") / 100)) : 0;
            Society.live(g.moodLines, "programme", "the coach's mornings", his ? MORNINGS : 0);
            if (wasted <= 0) continue;
            List<String> at = new ArrayList<>();
            for (Production.Building b : pl.production.buildings) for (String id : b.crew) if (Population.isHead(id) && Population.headGroup(id).equalsIgnoreCase(g.name)) at.add(id);
            while (at.size() > able - wasted) pl.renameWorker(at.remove(at.size() - 1), "");
            g.doing.put(PROGRAMME, wasted);
        }
    }

    /** A day of it; the lines from "* " on are the players' too. */
    static List<String> day(FalloutakPlugin pl, long day) {
        List<String> out = new ArrayList<>();
        if (st.beds == 0) return out;
        out.addAll(sync(pl));
        for (Population.Group g : groups(pl)) Society.expire(g.players, now(pl));
        if (!st.met && day > GATHER && !groups(pl).isEmpty()) out.addAll(gather(pl, day));   // people do not wait for ever
        if (st.ruled) {
            if (!st.cut && day >= st.since + BELTS) {
                st.cut = true;
                pop(pl).laws.put("rations", "reduced");
                out.add("* " + st.coach + ": \"We all tighten our belts!\" The rations are cut. Nobody has counted the store.");
            }
            if (day > st.since && (day - st.since) % WEEK == 0) {
                int n = aside(pl);
                if (n > 0) out.add(st.coach + " put " + n + " Medicine aside for the leadership (" + st.aside.values().stream().mapToInt(Integer::intValue).sum() + " in all; the store's record has it)");
            }
            programme(pl);
        }
        return out;
    }

    /** A week's share of each row of the medicines goes aside, at most a quarter of what there was. */
    private static int aside(FalloutakPlugin pl) {
        int all = 0;
        for (int t = 1; t <= 4; t++) for (int r = 1; r <= 4; r++) {
            int n = pl.base.count("Medicine", t, r);
            if (n <= 0) continue;
            String key = t + " " + r;
            st.first.putIfAbsent(key, n);
            int most = (int) Math.floor(st.first.get(key) * ASIDE_MOST) - st.aside.getOrDefault(key, 0), k = Math.min(n, Math.min(most, (int) Math.ceil(st.first.get(key) * ASIDE)));
            if (k <= 0) continue;
            pl.base.takeUnits("Medicine", t, r, k);
            st.aside.merge(key, k, Integer::sum);
            all += k;
        }
        return all;
    }

    // ------------------------------------------------------------------ into power
    /** A player's character leads: by the gathering, a deal, a coup, the GM's word. */
    static List<String> power(FalloutakPlugin pl, String who, String how) {
        pop(pl).leader = who;
        st.met = true;
        List<String> out = new ArrayList<>(List.of("* " + who + " leads the shelter: " + how + "."));
        out.addAll(st.ruled ? fell(pl) : after(pl, who));
        return out;
    }

    /** However the leader changed (the gathering, a coup, a murder, the GM on the faction's page): his time is over. */
    static List<String> sync(FalloutakPlugin pl) {
        if (!st.ruled || pop(pl).leader.equalsIgnoreCase(st.coach)) return List.of();
        List<String> out = new ArrayList<>(List.of("* " + st.coach + " leads no more" + (pop(pl).leader.isEmpty() ? ": nobody does, call a gathering." : ": " + pop(pl).leader + " does.")));
        out.addAll(fell(pl));
        keep(pl);
        return out;
    }

    /** His orders end with him: the programme, the laws; what he put aside is found. */
    private static List<String> fell(FalloutakPlugin pl) {
        Population pop = pop(pl);
        List<String> who = candidates(pl), out = new ArrayList<>();
        Map<String, String> backed = new LinkedHashMap<>();
        for (Population.Group g : groups(pl)) backed.put(g.name, backs(pl, g, who));
        st.ruled = false;
        if (Society.law(pop, "food").equals("leaders first")) pop.laws.put("food", "equal");
        if (st.cut && Society.law(pop, "rations").equals("reduced")) pop.laws.put("rations", "full");
        for (Population.Group g : groups(pl)) g.loyaltyLines.removeIf(l -> l.key.startsWith("coach") || List.of("own", "unmet", "record").contains(l.key));
        programme(pl);
        int n = 0;
        for (Map.Entry<String, Integer> e : st.aside.entrySet()) {
            String[] a = e.getKey().split(" ");
            pl.base.addUnits("Medicine", Integer.parseInt(a[0]), Integer.parseInt(a[1]), e.getValue());
            n += e.getValue();
        }
        st.aside.clear();
        out.add("* His programme and his orders end: everybody is free to work, all eat alike" + (st.cut ? ", full rations" : "") + "." + (n > 0 ? " Behind his bed they find " + n + " Medicine." : ""));
        st.cut = false;
        if (!pop.leader.isEmpty()) out.addAll(after(pl, pop.leader, backed));
        return out;
    }

    private static List<String> after(FalloutakPlugin pl, String who) {
        Map<String, String> backed = new LinkedHashMap<>();
        List<String> all = new ArrayList<>(st.standing);
        if (!st.coach.isEmpty()) all.add(0, st.coach);
        for (Population.Group g : groups(pl)) backed.put(g.name, backs(pl, g, all));
        return after(pl, who, backed);
    }

    /** The new leader's start: those who wanted him +10 for 60 days, the others −10 for 30; a promise made is now his to keep; the XP once. */
    private static List<String> after(FalloutakPlugin pl, String who, Map<String, String> backed) {
        double now = now(pl);
        for (Population.Group g : groups(pl)) {
            boolean his = backed.getOrDefault(g.name, "").equalsIgnoreCase(who);
            Society.add(g.loyaltyLines, "choice", his ? "our choice" : "not our choice", his ? 10 : -10, his ? 60 : 30, now);
            if (g.players.removeIf(l -> l.key.equals("promise"))) Society.add(g.loyaltyLines, "promise", "a promise made", WON, WON_DAYS, now);
            g.players.clear();
        }
        st.standing.clear();
        st.voice.clear();
        if (!st.paid && pl.characterNamed(who) != null) {
            st.paid = true;
            for (Player p : Bukkit.getOnlinePlayers()) { Character c = pl.character(p); if (!c.away && tens(pl).containsKey(c.group)) pl.roster.award(p, XP, "the shelter's leadership"); }
        }
        return List.of();
    }

    /** A plot against him wins: the players' candidate leads, when one stands (the rest: the plotters' own, 06b §7). */
    static String plotLeader(FalloutakPlugin pl) { return st.ruled ? challenger(pl) : ""; }

    /** An event of the year met by a player, before everybody's eyes. */
    static void deed(FalloutakPlugin pl, String who, String what) {
        for (String n : st.crowd) { Population.Group g = pop(pl).group(n); if (g != null && !pop(pl).leader.equalsIgnoreCase(who)) Society.add(g.players, "", who + ": " + what, DEED, DEED_DAYS, now(pl)); }
    }

    /** One came and nobody met it: his to answer for. */
    static void unmet(FalloutakPlugin pl, String what) {
        if (!st.ruled) return;
        for (String n : st.crowd) { Population.Group g = pop(pl).group(n); if (g != null) Society.add(g.loyaltyLines, "unmet", "he did nothing: " + what, UNMET, UNMET_DAYS, now(pl)); }
    }

    /** A talk with a group (one a player a week): Rhetorics against 50, under it a roll (TODO 61). "" when it went well, else the line ("! …" when it did not take place). */
    static String talk(FalloutakPlugin pl, String id, String who, double rhetorics, Population.Group g, long day) {
        long last = st.talked.getOrDefault(id, -1000L);
        if (day < last + WEEK) return "! one long talk a week: again in " + (last + WEEK - day) + " days";
        st.talked.put(id, day);
        boolean ok = pl.rnd.nextDouble() * 100 < Rules.criticalChance(rhetorics, TALK);
        Society.add(g.players, "talk:" + who, who + (ok ? " listened to them" : " talked, nobody listened"), ok ? WON : LOST, ok ? WON_DAYS : LOST_DAYS, now(pl));
        return ok ? "" : g.name + " did not listen.";
    }

    /** What the crowd is promised: what each group asks for by its interest (06b §7). */
    static String wish(Population.Group g) { return Society.demandOf(g.interest); }

    static boolean promised(Population.Group g) { return g.players.stream().anyMatch(l -> l.key.equals("promise")); }

    /** What he answers a deal by: 50, and a point for each % of the people still behind him. */
    static double deal(FalloutakPlugin pl) { return 50 + 100 * (1 - against(pl)); }

    /** The store's record can be shown: somebody reads it (the auditor's account), and there is something in it. */
    static boolean record() { return st.ruled && !st.shown && !st.aside.isEmpty() && ShelterAi.in(ShelterAi.AUDITOR); }

    static List<String> show(FalloutakPlugin pl) {
        st.shown = true;
        int n = 0;
        for (int v : st.aside.values()) n += v;
        for (String c : st.crowd) { Population.Group g = pop(pl).group(c); if (g != null) Society.add(g.loyaltyLines, "record", "what he put aside", SHOWN, SHOWN_DAYS, now(pl)); }
        programme(pl);
        return List.of("* The store's record is on every wall: " + n + " Medicine signed out \"for the leadership\", the rations cut while the food lasts " + Math.round(ShelterYear.days(pl.shelterWorld()) / 365) + " years.");
    }

    /** Everyone who backs the players' candidate rises: one plot for a new leader, at once (06b §7: a battle with the players there). */
    static List<String> rise(FalloutakPlugin pl) {
        Population pop = pop(pl);
        List<String> who = candidates(pl);
        Society.Plot p = Society.plotFor(pop, "leader");
        for (Population.Group g : groups(pl)) {
            if (backs(pl, g, who).equals(st.coach) || p.groups.contains(g.name)) continue;
            Society.Plot was = Society.plotOf(pop, g);
            if (was != null) was.groups.remove(g.name);
            p.groups.add(g.name);
            g.plot = p.id;
        }
        pop.plots.removeIf(x -> x.groups.isEmpty());
        return pl.coupOrBattle(p);
    }

    // ------------------------------------------------------------------ the pages
    /** What everyone hears, and the GM. */
    static void tell(FalloutakPlugin pl, List<String> lines) { pl.tellShelter(lines); for (String s : lines) tellGm("shelter: " + s); }

    static void buttons(FalloutakPlugin pl, Player p, List<Component> lines, List<Ui.Btn> b) {
        if (st.beds == 0) return;
        Character c = pl.character(p);
        String lead = pop(pl).leader;
        lines.add(line(lead.isEmpty() ? "Nobody leads the shelter." : lead + " leads the shelter.", lead.isEmpty() || st.ruled ? NamedTextColor.RED : NamedTextColor.GREEN));
        if (Cos.created(c) && !c.name.isBlank() && (c.group == null || pop(pl).group(c.group) == null))
            b.add(btn("Your people", "the ten who came down with you: their name, their template and their three trades", x -> foundTemplate(pl, x)));
        b.add(btn("Who leads", "the groups in the shelter, whom each of them follows, and what you can do about it", x -> page(pl, x)));
    }

    private static void foundTemplate(FalloutakPlugin pl, Player p) {
        List<String> names = new ArrayList<>();
        for (Data.Template t : Forms.choices(p, pl, pl.character(p))) names.add(t.name());
        Menus.pick(p, "Your people · the template", "Ten people, one statblock for all of them.", names, n -> n, Menus::templateTip, (x, t) -> {
            List<String> skills = new ArrayList<>();
            for (Rules.Skill s : Rules.SKILLS) if (!Rules.HIDDEN.contains(s.name()) && !Rules.DERIVED.containsKey(s.name())) skills.add(s.name());
            Menus.ask(x, "Your people", "Ten " + t + "s who follow you. The points of their trades are spent on their page (Actions, Groups).",
                    List.of(Ui.In.text("n", Component.text("Their name")).maxLength(32).build(), choice("a", "A trade", skills), choice("b", "Another trade", skills), choice("c", "The third trade", skills)),
                    form("They are with you", "", (v, y) -> {
                        String r = found(pl, pl.character(y), v.getText("n"), t, List.of(v.getText("a"), v.getText("b"), v.getText("c")));
                        if (r.isEmpty()) { keep(pl); tellGm("shelter: " + y.getName() + "'s people: " + pl.character(y).group); }
                        say(y, r.isEmpty() ? pl.character(y).group + ": ten people who follow you." : r);
                        Prologue.menu(pl, y);
                    }), y -> Prologue.menu(pl, y));
        }, x -> Prologue.menu(pl, x));
    }

    static void page(FalloutakPlugin pl, Player p) {
        tell(pl, sync(pl));
        Population pop = pop(pl);
        long day = Prologue.day(pl);
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        Character c = pl.character(p);
        String me = c.name;
        List<String> who = candidates(pl);
        Map<String, String> tens = tens(pl);
        boolean mine = tens.containsKey(c.group) && me.equals(tens.get(c.group)), open = !st.met || st.ruled || pop.leader.isEmpty();
        lines.add(line(st.ruled ? pop.leader + " leads: he talks well, and that is all he does well." : !pop.leader.isEmpty() ? pop.leader + " leads the shelter."
                : st.met ? "Nobody leads the shelter." : "Nobody leads yet. They gather when somebody calls them, on day " + (GATHER + 1) + " by themselves.", NamedTextColor.GOLD));
        if (coach(pl) && !st.met) lines.add(line(st.coach + ", a motivational coach, already has a microphone: Rhetorics " + Math.round(pl.skillOf(st.coach, "Rhetorics")) + ".", NamedTextColor.GRAY));
        if (open) {
            Map<String, Integer> t = tally(pl, who);
            if (!t.isEmpty()) lines.add(line("Behind them today: " + told(t) + ".", NamedTextColor.WHITE));
        }
        for (Population.Group g : groups(pl)) {
            Kind k = kind(g.name);
            StringBuilder s = new StringBuilder(g.name + ", " + pop.members(g.name) + (tens.containsKey(g.name) ? ", with " + tens.get(g.name) : k == null ? "" : ": " + k.who()));
            if (open && !who.isEmpty()) {
                s.append("; back ").append(backs(pl, g, who));
                if (!tens.containsKey(g.name)) {
                    s.append(" (");
                    for (int i = 0; i < who.size(); i++) s.append(i == 0 ? "" : ", ").append(who.get(i)).append(' ').append(Math.round(appeal(pl, g, who.get(i))));
                    s.append(')');
                }
            }
            if (g.doing.getOrDefault(PROGRAMME, 0) > 0) s.append("; ").append(g.doing.get(PROGRAMME)).append(" of them in the programme");
            lines.add(line(s.append('.').toString(), NamedTextColor.GRAY));
            String with = Society.describe(g.players, now(pl));
            if (!with.isEmpty()) lines.add(line("  with you: " + with, NamedTextColor.AQUA));
        }
        Consumer<Player> again = x -> page(pl, x);
        if (open && mine) {
            if (st.standing.contains(me)) b.add(btn("Step back", "you stand no more", x -> { st.standing.remove(me); programme(pl); keep(pl); again.accept(x); }));
            else b.add(btn("Stand for leader", "your Rhetorics " + Math.round(pl.skillOf(me, "Rhetorics")) + " and what each group has with you, against the others'; two of you split your people", x -> {
                st.standing.add(me); programme(pl); keep(pl); tell(pl, List.of("* " + me + " would lead.")); again.accept(x); }));
            if (who.size() > 1) b.add(btn("Your people back: " + backs(pl, pop.group(c.group), who), c.group + " do as you say", x ->
                    Menus.pick(x, "Whom do your people back?", "", who, s -> s, s -> "Rhetorics " + Math.round(pl.skillOf(s, "Rhetorics")), (y, s) -> { st.voice.put(tens(pl).containsKey(c.group) ? c.group : "", s); keep(pl); again.accept(y); }, again)));
        }
        if (open && mine) for (String n : st.crowd) {
            Population.Group g = pop.group(n);
            if (g == null || pop.members(n) <= 0) continue;
            b.add(btn("Talk with " + n, "your Rhetorics " + Math.round(c.skill("Rhetorics")) + " against " + Txt.f(TALK) + ", under it a chance: +" + Txt.f(WON) + " with them for " + Txt.f(WON_DAYS) + " days; one long talk a week", x -> {
                String r = talk(pl, x.getUniqueId().toString(), me, pl.character(x).skill("Rhetorics"), g, day);
                if (r.isEmpty()) { pl.roster.award(x, Rules.checkXp(TALK, false), "a talk with " + n); programme(pl); }
                say(x, r.isEmpty() ? n + " listened: +" + Txt.f(WON) + "." : r);
                keep(pl);
                again.accept(x);
            }));
            if (st.standing.contains(me) && !promised(g)) b.add(btn("Promise " + n + " " + wish(g), "+" + Txt.f(WON) + " with them now; once you lead it is a promise to keep (kept +10, broken −20)", x -> {
                Society.add(g.players, "promise", "promised " + wish(g), WON, WON_DAYS, now(pl)); programme(pl); keep(pl); tellGm("shelter: " + me + " promised " + n + " " + wish(g)); again.accept(x); }));
        }
        String no = notNow(pl, day);
        if (no.isEmpty()) b.add(btn(st.met ? "Call another gathering" : "Call the gathering", "everybody chooses, now: more than half of the heads", x -> { List<String> r = gather(pl, Prologue.day(pl)); if (r.get(0).startsWith("!")) say(x, r.get(0)); else tell(pl, r); again.accept(x); }));
        if (st.ruled && mine) {
            if (!no.isEmpty()) lines.add(line("Another gathering: " + no + ".", NamedTextColor.GRAY));
            if (record()) b.add(btn("Show everybody the store's record", "the auditor's account has it: what the coach put aside; " + Txt.f(SHOWN) + " to him in every group", x -> { tell(pl, show(pl)); keep(pl); again.accept(x); }));
            double s = Math.max(c.skill("Rhetorics"), c.skill("Economy"));
            b.add(btn("A deal: he stays the Speaker, you lead", "the better of your Rhetorics and Economy " + Math.round(s) + " against " + Math.round(deal(pl)) + " (50 and the share still behind him), under it a chance; once a week; he is a good Speaker", x -> {
                long d = Prologue.day(pl);
                if (d < st.offered + WEEK) { say(x, "! he thinks it over: again in " + (st.offered + WEEK - d) + " days"); again.accept(x); return; }
                st.offered = d;
                double need = deal(pl);
                if (pl.rnd.nextDouble() * 100 < Rules.criticalChance(s, need)) {
                    pop.offices.put("Speaker", st.coach);
                    tell(pl, power(pl, st.standing.isEmpty() ? me : challenger(pl), "a deal, " + st.coach + " speaks for the shelter"));
                    pl.roster.award(x, Rules.checkXp(need, false), "a deal with the coach");
                } else say(x, st.coach + " will not hear of it.");
                keep(pl);
                again.accept(x);
            }));
            if (!st.standing.isEmpty()) b.add(btn("Rise against him", "a coup: everyone who backs " + challenger(pl) + ", " + Math.round(100 * against(pl)) + " % of the people; a battle the GM runs, a tenth of each side falls",
                    x -> Menus.ask(x, "Rise against him", "Everyone who backs " + challenger(pl) + " takes the shelter by force. People will die, a tenth of each side, and those who lose are punished.", List.of(),
                            form("Rise now", "", (v, y) -> { List<String> r = rise(pl); for (String l : r) Menus.say(y, l); for (String l : r) tellGm("society: " + l); keep(pl); again.accept(y); }), again)));
            lines.add(line("Or a scheme (Actions, Groups, The faction), or your own way: tell the GM.", NamedTextColor.GRAY));
        }
        Menus.menu(p, "Who leads", lines, b, x -> Prologue.menu(pl, x));
    }

    /** The GM's part of the prologue's page. */
    static void gmButtons(FalloutakPlugin pl, List<Component> lines, List<Ui.Btn> b) {
        if (st.beds == 0) { lines.add(line("The people: the groups are the GM's own.", NamedTextColor.GRAY)); return; }
        Consumer<Player> back = x -> Prologue.gmMenu(pl, x);
        int n = 0;
        for (Population.Group g : groups(pl)) n += pop(pl).members(g.name);
        lines.add(line("The people: " + n + " and " + tens(pl).size() + " characters of " + st.beds + "; " + (st.ruled ? st.coach + " leads since day " + st.since + ", " + Math.round(100 * against(pl)) + " % against him"
                : pop(pl).leader.isEmpty() ? "nobody leads" : pop(pl).leader + " leads") + ".", NamedTextColor.GRAY));
        if (!st.met) b.add(btn("The people: " + st.beds, "everyone in the shelter: the players' tens and the crowd (50-200 expected, " + BEDS + " beds)", x -> Menus.ask(x, "The people", "Until they gather the crowd fills what the players' people leave.",
                List.of(Ui.In.numberRange("n", Component.text("In all"), 50, MOST).step(1f).initial(st.beds).width(300).build(), Ui.In.numberRange("p", Component.text("Players expected"), 0, 10).step(1f).initial(st.players).width(300).build()),
                form("Set", "", (v, y) -> { st.beds = Math.round(v.getFloat("n")); st.players = Math.round(v.getFloat("p")); settle(pl, false); keep(pl); back.accept(y); }), back)));
        if (notNow(pl, Prologue.day(pl)).isEmpty()) b.add(btn("The gathering now", "they choose who leads", x -> { tell(pl, gather(pl, Prologue.day(pl))); back.accept(x); }));
        if (!st.met || st.ruled) {
            List<String> pcs = new ArrayList<>(tens(pl).values());
            if (!pcs.isEmpty()) b.add(btn("The players take power their own way", "whatever they thought of: who leads now", x -> Menus.pick(x, "Who leads now?", "", pcs, s -> s, s -> "", (y, s) -> { tell(pl, power(pl, s, "their own way")); keep(pl); back.accept(y); }, back)));
        }
        if (coach(pl)) b.add(btn("The coach's name: " + st.coach, "yours to change", x -> Menus.ask(x, "The coach's name", "", List.of(Ui.In.text("n", Component.text("Name")).initial(st.coach).maxLength(40).build()),
                form("Rename", "", (v, y) -> { rename(pl, v.getText("n").trim()); keep(pl); back.accept(y); }), back)));
    }

    /** The prologue ends: with the door open nobody has to follow the coach; the crowd's groups stay what they are. */
    static void end(FalloutakPlugin pl) {
        if (st.ruled) { pop(pl).leader = ""; fell(pl); }
        reset();
        save();
    }

    static void rename(FalloutakPlugin pl, String name) {
        Population pop = pop(pl);
        Population.Person c = pop.person(st.coach);
        if (c == null || name.isEmpty() || pop.person(name) != null || pl.characterNamed(name) != null) return;
        if (pop.leader.equalsIgnoreCase(st.coach)) pop.leader = name;
        pop.offices.replaceAll((o, h) -> h.equalsIgnoreCase(st.coach) ? name : h);
        c.name = name;
        st.coach = name;
    }
}
