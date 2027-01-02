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
 * put there by the AI, the people let him). REDONE by the 194th (12-23): *"there is no crowd. The only people in the shelter are these in
 * groups and players cannot manage them until they get leadership - only after that they are obeyed. Prologue is supposed to work like
 * tutorial in these things, so players are forced to learn them and they open organically."* Every text and number mine, EXAMPLE.
 * <ul>
 *   <li><b>the people</b>: the groups, ten people for each player, who names them and picks their template and trades (`06` §5): nobody's to
 *   order before a player leads ({@link #obeyed}); the pages open as they are needed ({@link #open}), each with its line; {@link #next} says
 *   what comes now;</li>
 *   <li><b>the first issues</b>: each group has a trouble of its own ({@link #TROUBLES}); who solves it has done something for them;</li>
 *   <li><b>the first gathering</b>: strangers follow the one who talks the most and sounds the surest, able or not (MacLaren 2020, Anderson
 *   2012 [R]): a group backs the greatest Rhetorics + what it has with him; more than half of the heads choose (the Copiapó miners' 17 of 33
 *   [R]), else the two strongest again. The coach talks better (75; the 196th) than an ordinary new character (35-50): only deeds outweigh him;</li>
 *   <li><b>the coach</b>, who talks superbly and can do nothing else: his followers' hands are wasted on his programme but for his Leadership's
 *   %, the leadership eats first, the rations are cut though the food lasts for years, their demands go unheard, tins and medicines are put aside;</li>
 *   <li><b>into power in any way needed</b>: the groups won one by one (a trouble solved, a talk, a promise, an event met before their eyes),
 *   then another gathering; the store's record shown (the auditor's account); a deal (he is a good Speaker); a coup or a scheme (`06b` §7-§8);
 *   the GM's word. However he falls, {@link #sync} sees it: his orders end, what he put aside is found.</li>
 * </ul>
 */
final class ShelterPeople {
    private ShelterPeople() {}

    /** A player's group: ten people (06 §5, the start package). */
    static final int TEN = 10;
    /** The first gathering comes by itself after so many days; another one a month after the last, called by a third of the heads (06b §5's recall). */
    static final int GATHER = 3, AGAIN = 30;
    /** The days a new leader from among the players has before a powerful group (06b §4: a fifth of the clout) minds that it holds no office. */
    static final int SETTLE = 30;
    static final double RECALL = 1 / 3.0;
    /** A group's trouble: what the skill must reach (a check, no roll), what it is worth with them. */
    static final double NEED = 40, HELPED = 40;
    /** A talk's need, its worth and days; a week between one's talks; a promise's; an event met and unmet; the record shown. */
    static final double TALK = 50, WON = 10, WON_DAYS = 60, LOST = -5, LOST_DAYS = 14, DEED = 5, DEED_DAYS = 90, UNMET = -5, UNMET_DAYS = 60, SHOWN = -30, SHOWN_DAYS = 90;
    static final int WEEK = 7;
    /** Somebody took charge: what it is worth to him and for how long; his mornings' cheer; the most of what the players did that stays with the one who leads. */
    static final double CHARGE = 10, CHARGE_DAYS = 15, MORNINGS = 3, GOODWILL = 20;
    /** It fades: so many lines of it, each a half-month longer (gone at once it would be a blow, 06b §7's jump). */
    static final int FADES = 4;
    /** The days before he cuts the rations; the tins he puts aside a week, and in all; the share of the medicines (the vitamin C is
     *  the kitchen's, the 196th: it lasts the year whoever leads). */
    static final int BELTS = 14, TINS_WEEK = 40, TINS_MOST = 400;
    static final double ASIDE = 0.05, ASIDE_MOST = 0.25;
    /** What the leadership is worth in XP, as a hard event ({@link ShelterYear#xp}). */
    static final long XP = 200;

    static final String PROGRAMME = "the coach's programme", COACH = "Viktor Úspěšný";
    /** What he can do: talk (75, RULED by the 196th: *"100 would put him at ridiculously high level"*). A new character with Charisma 5-8 and a
     *  third of his points in it has 35-50, with every point 55-75 (`ShelterPeopleTest`). */
    static final Map<String, Integer> HIS = Map.of("Rhetorics", 75, "Leadership", 20, "Economy", 20);

    /** A group's first trouble: the skill that solves it, what is wrong, what one does about it. */
    record Trouble(String skill, String says, String done) {}

    /** The first issues, one a group, each for another trade. */
    static final List<Trouble> TROUBLES = List.of(
            new Trouble("Crafting", "half of their bunks fell apart on the first night", "mend the bunks with them"),
            new Trouble("Engineering", "it is pitch dark where they sleep", "find the fuse and move two lamps"),
            new Trouble("Medicine", "two of them fell on the stairs on day D", "set an ankle and clean the cuts"),
            new Trouble("Economy", "they are sure the food will not last the week", "count the store with them"),
            new Trouble("Survival", "one of them has not been seen since the door shut", "search the shelter: he sleeps behind the water tanks"),
            new Trouble("Athletics", "a fallen locker blocks their door", "lift it away"),
            new Trouble("Computer Science", "their phones are locked, with every picture of home they have left", "get the pictures out"),
            new Trouble("Leadership", "two families want the same corner", "settle who sleeps where"),
            new Trouble("Biology", "they itch and sneeze all night", "find the mouldy mats and throw them out"));

    // ------------------------------------------------------------------ the state
    static final class State {
        /** The gathering, the coach and the pages that open one by one (false: the GM runs the groups his own way, everything open). */
        boolean on;
        List<String> standing = new ArrayList<>();
        /** Each group's trouble by its row in {@link #TROUBLES} (−1 solved); the day a player last solved one. */
        Map<String, Integer> trouble = new LinkedHashMap<>();
        Map<String, Long> helped = new LinkedHashMap<>();
        String coach = "";
        /** They have gathered once (the day of the last time); he leads (since), has cut the rations, his record was shown; the XP paid. */
        boolean met, ruled, cut, shown, paid;
        /** The players have been told that they are obeyed. */
        boolean told;
        /** The coach has a place among them again (a peace made); he was brought down the hard way: his record shown, or by force. */
        boolean place, hurt;
        /** Who killed him, and on which day ("" he lives, or went). */
        String killer = "";
        long killed;
        long metAt, since, offered = -1000, leadSince;
        Map<String, Long> talked = new LinkedHashMap<>();
        /** What he put aside, the {@code tins} and the medicines by the store's row, and what of these there was at first. */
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
    /** The prologue begins: with the gathering and the coach, or the GM's own way (false); nobody leads yet. */
    static void start(FalloutakPlugin pl, boolean on) {
        reset();
        st.on = on;
        if (!on) return;
        pl.production.vit.every = Vitamins.UNCOUNTED;   // the 197th: nobody counts it before the players lead
        Population pop = pop(pl);
        pop.government = "assembly";   // strangers with nobody's order over them
        pop.leader = "";
        st.coach = COACH;
        ShelterStory.st.came = 1;
        pop.people.removeIf(x -> x.name.equalsIgnoreCase(COACH));
        pop.people.add(row(COACH));   // he came alone
    }

    private static boolean ours(Population.Group g) { return g != null && g.faction.isEmpty(); }

    /** A group's statblock at level 1: average people of the template, three trades, the points left to spend. */
    static Character block(String name, String template, List<String> trades) {
        Character c = Character.blank(name, template);
        c.tags.addAll(trades);
        c.unspentSkillPoints = c.skillRate();
        return c;
    }

    /**
     * The group a player creates (06 §5, the start package): ten of those who came down, their name, template, three trades, how many of them
     * are children and how many believe; what they want comes from that ({@link Wants}, the 197th). His character is one of them; they are
     * not his to order. "" when done, else "! why".
     */
    static String found(FalloutakPlugin pl, Character c, String name, String template, List<String> trades, int children, int believers) {
        String n = name == null ? "" : name.trim();
        if (!Store.validName(n)) return "! they need a name: letters, digits, spaces, ', _ and -";
        if (pop(pl).group(n) != null) return "! there is a group " + n + " already";
        if (trades.size() != 3 || trades.stream().distinct().count() != 3) return "! three different trades";
        if (c.name == null || c.name.isBlank()) return "! make your character first";
        boolean second = c.group != null && pop(pl).group(c.group) != null;   // TODO 66: the start package's second group
        if (second && !Gifts.waits(c, "group")) return "! you have your group: " + c.group;
        Population.Group g = pop(pl).groupOrNew(n);
        g.heads = TEN;
        if (pl.production.prologue) ShelterStory.st.came += TEN;
        if (second) Gifts.took(c, "group"); else c.group = g.name;
        g.leanings.put("kids", 0);
        Children.among(g, children, now(pl), pl.rnd);   // TODO 191: among its ten, nobody added
        g.leanings.put("faith", believers >= Wants.GAINS * TEN ? 2 : believers > 0 ? 1 : 0);
        if (pl.roster.statblock(g.name) == null) pl.roster.putStatblock(g.name, block(g.name, template, trades));
        Venereal.arrivals.accept(g, TEN);
        Vitamins.arrive(pl.production, pl.base, TEN);   // TODO 2: their potatoes and tablets
        Wants.look(pl, g);
        trouble(pl, g);
        return "";
    }

    /** A group's trouble, drawn on day D among those nobody has yet; null once it is solved or for one that came later. */
    static Trouble trouble(FalloutakPlugin pl, Population.Group g) {
        if (!st.trouble.containsKey(g.name)) {
            if (!st.on || st.met) return null;
            List<Integer> free = new ArrayList<>();
            for (int i = 0; i < TROUBLES.size(); i++) if (!st.trouble.containsValue(i)) free.add(i);
            st.trouble.put(g.name, free.isEmpty() ? pl.rnd.nextInt(TROUBLES.size()) : free.get(pl.rnd.nextInt(free.size())));
        }
        int i = st.trouble.get(g.name);
        return i < 0 ? null : TROUBLES.get(i);
    }

    /** A player solves it by his skill, a day's work: "" when done, else "! why". */
    static String solve(FalloutakPlugin pl, String id, String who, double skill, Population.Group g, long day) {
        Trouble t = trouble(pl, g);
        if (t == null) return "! nothing troubles them now";
        if (day <= st.helped.getOrDefault(id, -1000L)) return "! enough for today: one group's trouble a day";
        Try.Roll roll = Try.at(null, skill, NEED, pl.rnd);
        st.helped.put(id, day);
        Lessons.did(Lessons.CHECK);
        if (!roll.ok()) return "! a day's work, and it is no better" + roll.text(t.skill()) + ": one of you may know more";
        solved(pl, g, who);
        return "";
    }

    /** It is solved, by a skill or by the players' own way (the GM's word). */
    static void solved(FalloutakPlugin pl, Population.Group g, String who) {
        st.trouble.put(g.name, -1);
        Society.add(g.players, "trouble", who + " helped them when it was bad", HELPED, WON_DAYS, now(pl));
    }

    // ------------------------------------------------------------------ what opens when
    /** The people take the players' orders: one of them leads (the 194th: *"only after that they are obeyed"*); out of the prologue as ever. */
    static boolean obeyed(FalloutakPlugin pl) { return !pl.production.prologue || !st.on || pl.characterNamed(pop(pl).leader) != null; }

    /** The same for one player: the GM's orders always go. */
    static boolean obeyed(FalloutakPlugin pl, Player p) { return obeyed(pl) || p.hasPermission("falloutak.gm"); }

    /** A part of the game is open: "groups" (to read) once they have gathered, "outside" once the door is; the orders: {@link #obeyed}. */
    static boolean open(FalloutakPlugin pl, Player p, String what) {
        if (!pl.production.prologue || !st.on || p.hasPermission("falloutak.gm")) return true;
        return switch (what) { case "groups" -> st.met; default -> false; };
    }

    /** Whom a player may pick for a job: everybody once they obey; till then only the characters who work (Actions, Work in the base). */
    static Production.Workforce hands(FalloutakPlugin pl, Player p) {
        Production.Workforce all = pl.workforce();
        if (obeyed(pl, p)) return all;
        return new Production.Workforce() {
            @Override public List<Production.Worker> all() { return all.all().stream().filter(w -> w.id().startsWith("pc:") || pl.production.busyAt(w.id()) != null).toList(); }
            @Override public void assign(String id, String activity) { all.assign(id, activity); }
            @Override public void award(String id, long xp, String why) { all.award(id, xp, why); }
            @Override public double pace(String id) { return all.pace(id); }
            @Override public double hours(String id) { return all.hours(id); }
        };
    }

    static final String NOT_YET = "The people take no orders from you: lead the shelter first (The shelter, Who leads).";
    static final List<String> MET = List.of("* New on your Actions page: Groups. Every group's mood and loyalty and the reason for each point; The faction there shows the laws, the offices and who plots. Only to read, until one of you leads.");
    static final List<String> LED = List.of("* The people obey you now. New in Production: crews out of the groups; a room nobody keeps only wears out.",
            "* New in Groups: their guards, their skill points, their lessons, the answer to what they demand.",
            "* New in The faction: the leader fills the offices and sets the laws and each group's shift.");
    static final List<String> OUT = List.of("* New: Travel on your Actions page, Gathering outside in Production, Diplomacy in The faction.");

    /** The first time a player leads, everybody hears what has opened. */
    private static List<String> opened(FalloutakPlugin pl) {
        if (!st.on || st.told || !obeyed(pl)) return List.of();
        st.told = true;
        st.leadSince = Prologue.day(pl);
        List<String> out = new ArrayList<>(LED);
        out.addAll(Vitamins.counted(pl));   // the 197th: only now somebody counts the vitamin C
        return out;
    }

    /** No group asks for an office yet: nobody of the players leads, or not for {@link #SETTLE} days. */
    static boolean calm(FalloutakPlugin pl) { return pl.production.prologue && st.on && (!st.told || Prologue.day(pl) < st.leadSince + SETTLE); }

    /** The tutorial's line on the shelter's page: what this player's next step is, "" when he knows his way. */
    static String next(FalloutakPlugin pl, Character c, boolean haul) {
        if (!st.on) return "";
        Population pop = pop(pl);
        if (!Cos.created(c) || c.name.isBlank()) return "make your character (Actions, New character…)";
        if (!haul) return "grab your last-minute haul";
        if (c.group == null || pop.group(c.group) == null) return "create your group, ten of the people who came down with you";
        String food = Vitamins.next(pl);
        if (!food.isEmpty()) return food;
        if (!st.met) return "the groups choose a leader on day " + (GATHER + 1) + " at the latest: solve what troubles them, talk with them (Who leads)";
        if (st.ruled) return "win the groups over from " + st.coach + ", or find another way to power (Who leads)";
        if (!obeyed(pl)) return pop.leader.isEmpty() ? "nobody leads: call a gathering (Who leads)" : pop.leader + " leads, none of you: The faction shows how that changes";
        for (Population.Group g : groups(pl)) if (!g.demand.isEmpty()) return pop.leader + " answers what " + g.name + " demand: " + g.demand + " (Groups)";
        if (pl.production.buildings.stream().allMatch(b -> b.crew.isEmpty())) return "put a crew into a room (Production)";
        List<String> seated = new ArrayList<>();
        for (String h : pop.offices.values()) seated.add(pl.groupOf(h));
        for (Map.Entry<String, Double> e : pl.cloutNow().entrySet()) if (e.getValue() >= 0.2 - 1e-9 && !seated.contains(e.getKey()))
            return pop.leader + " gives one of " + e.getKey() + " an office (Groups, The faction): a powerful group without one turns on you" + (calm(pl) ? " from day " + (st.leadSince + SETTLE) : "");
        if (pop.offices.isEmpty()) return pop.leader + " fills the first office (Groups, The faction)";
        if (adrift(pl)) return st.coach + " has no place among you: make peace with him (Who leads) or give him an office, or he goes when the door opens, and not as a friend";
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

    /** What a candidate is to a group: his Rhetorics, and its loyalty (the leader's) or its lines with the players. */
    static double appeal(FalloutakPlugin pl, Population.Group g, String who) {
        double talk = pl.skillOf(who, "Rhetorics");
        return talk + (who.equals(st.coach) ? st.ruled ? Society.loyalty(g, now(pl)) : 0 : Society.sum(g.players, now(pl)));
    }

    /** Whom a group backs among these: the greatest appeal; a tie the first's, the coach's. */
    static String backs(FalloutakPlugin pl, Population.Group g, List<String> who) {
        String best = "";
        double top = Double.NEGATIVE_INFINITY;
        for (String w : who) { double a = appeal(pl, g, w); if (a > top + 1e-9) { top = a; best = w; } }
        return best;
    }

    /** Our groups with people: everybody in the shelter but the coach and the players. */
    static List<Population.Group> groups(FalloutakPlugin pl) {
        List<Population.Group> l = new ArrayList<>();
        for (Population.Group g : pop(pl).groups) if (ours(g) && pop(pl).members(g.name) > 0) l.add(g);
        return l;
    }

    /** The heads behind each: a group's all as one (06b §1: flat inside). */
    static Map<String, Integer> tally(FalloutakPlugin pl, List<String> who) {
        Map<String, Integer> m = new LinkedHashMap<>();
        for (String w : who) m.put(w, 0);
        for (Population.Group g : groups(pl)) { String b = backs(pl, g, who); if (!b.isEmpty()) m.merge(b, pop(pl).grown(g.name), Integer::sum); }
        int all = sum(m);
        for (String w : who) if (Capers.votes(w) > 1) m.merge(w, (int) Math.ceil(all / 10.0), Integer::sum);   // the 236th: Maxie for Empress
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
        if (!st.met) out.addAll(MET);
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
        for (Population.Group g : groups(pl))
            for (int i = 1; i <= FADES; i++) Society.add(g.loyaltyLines, "coach" + i, i == 1 ? "somebody took charge at last" : "and he sounds so sure", CHARGE, CHARGE_DAYS * i, now(pl));
        programme(pl);
        return List.of("* " + st.coach + " leads the shelter. His first orders: the leadership eats first, and everybody who believes in him meets for the programme every morning, after lunch and before dinner.");
    }

    /**
     * His programme: of each group that follows him only his Leadership's % of its able hands are left for work, the rest meet; hands over
     * that leave the crews. A group won over, or everyone once he is gone, is free of it.
     */
    static void programme(FalloutakPlugin pl) {
        List<String> who = candidates(pl);
        for (Population.Group g : groups(pl)) {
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
        if (!st.on) return out;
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
                String got = aside(pl);
                if (!got.isEmpty()) out.add(st.coach + " put " + got + " aside for the leadership (" + hoard() + " in all; the store's record has it)");
            }
            programme(pl);
        }
        return out;
    }

    /** A week's tins, and of each row of the medicines a share, at most a quarter of what there was. What it was. */
    private static String aside(FalloutakPlugin pl) {
        int tins = Math.min(Math.min(TINS_WEEK, TINS_MOST - st.aside.getOrDefault("tins", 0)), pl.base.count("Food", 3, 4)), all = 0;
        if (tins > 0) { pl.base.takeUnits("Food", 3, 4, tins); st.aside.merge("tins", tins, Integer::sum); }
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
        return told(Math.max(0, tins), all);
    }

    private static String told(int tins, int medicine) { return (tins > 0 ? tins + " tins" : "") + (tins > 0 && medicine > 0 ? " and " : "") + (medicine > 0 ? medicine + " Medicine" : ""); }

    /** All he has put aside: "120 tins and 3 Medicine", "" for nothing. */
    static String hoard() {
        int m = 0;
        for (Map.Entry<String, Integer> e : st.aside.entrySet()) if (!e.getKey().equals("tins")) m += e.getValue();
        return told(st.aside.getOrDefault("tins", 0), m);
    }

    // ------------------------------------------------------------------ into power
    /** A player's character leads: by the gathering, a deal, a coup, the GM's word. */
    static List<String> power(FalloutakPlugin pl, String who, String how) {
        pop(pl).leader = who;
        Society.found(pop(pl));      // their own faction from now on: its laws all open for a day (the 253rd)
        st.met = true;
        List<String> out = new ArrayList<>(List.of("* " + who + " leads the shelter: " + how + "."));
        if (st.ruled) out.addAll(fell(pl)); else after(pl, who);
        out.addAll(opened(pl));
        return out;
    }

    /** However the leader changed (the gathering, a coup, a murder, the GM on the faction's page): his time is over. */
    static List<String> sync(FalloutakPlugin pl) {
        String lead = pop(pl).leader;
        if (st.ruled && lead.equalsIgnoreCase(st.coach)) return List.of();
        if (!st.ruled) {   // the GM's word (the faction's page) before they ever met, or a plot's while nobody led
            if (!st.on || st.told || lead.isEmpty() || st.met && !obeyed(pl)) return List.of();
            List<String> out = new ArrayList<>(List.of("* " + lead + " leads the shelter."));
            if (!st.met) { st.met = true; st.metAt = Prologue.day(pl); out.addAll(MET); }
            after(pl, lead);
            out.addAll(opened(pl));
            keep(pl);
            return out;
        }
        st.hurt = true;   // a coup, a murder, the GM's word: nobody asked the people
        List<String> out = new ArrayList<>(List.of("* " + st.coach + " leads no more" + (lead.isEmpty() ? ": nobody does, call a gathering." : ": " + lead + " does.")));
        out.addAll(fell(pl));
        out.addAll(opened(pl));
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
        for (Population.Group g : groups(pl)) g.loyaltyLines.removeIf(l -> l.key.startsWith("coach") || List.of("unmet", "record").contains(l.key));
        programme(pl);
        String found = hoard();
        for (Map.Entry<String, Integer> e : st.aside.entrySet()) {
            if (e.getKey().equals("tins")) { pl.base.addUnits("Food", 3, 4, e.getValue()); continue; }
            String[] a = e.getKey().split(" ");
            pl.base.addUnits("Medicine", Integer.parseInt(a[0]), Integer.parseInt(a[1]), e.getValue());
        }
        st.aside.clear();
        out.add("* His programme and his orders end: everybody is free to work, all eat alike" + (st.cut ? ", full rations" : "") + "." + (found.isEmpty() ? "" : " Behind his bed they find " + found + "."));
        st.cut = false;
        if (!pop.leader.isEmpty()) after(pl, pop.leader, backed);
        return out;
    }

    private static void after(FalloutakPlugin pl, String who) {
        Map<String, String> backed = new LinkedHashMap<>();
        List<String> all = new ArrayList<>(st.standing);
        if (!st.coach.isEmpty()) all.add(0, st.coach);
        for (Population.Group g : groups(pl)) backed.put(g.name, backs(pl, g, all));
        after(pl, who, backed);
    }

    /**
     * The new leader's start: those who wanted him +10 for 60 days, the others −10 for 30; a quarter of what the players did for a group
     * stays with a player who leads (at most {@link #GOODWILL}); a promise made is now his to keep; the XP once.
     */
    private static void after(FalloutakPlugin pl, String who, Map<String, String> backed) {
        double now = now(pl);
        boolean player = pl.characterNamed(who) != null;
        for (Population.Group g : groups(pl)) {
            boolean his = backed.getOrDefault(g.name, "").equalsIgnoreCase(who);
            Society.add(g.loyaltyLines, "choice", his ? "our choice" : "not our choice", his ? 10 : -10, his ? 60 : 30, now);
            if (player) {
                if (g.players.removeIf(l -> l.key.equals("promise"))) Society.add(g.loyaltyLines, "promise", "a promise made", WON, WON_DAYS, now);
                double done = Math.min(GOODWILL, Math.round(Society.sum(g.players, now) / 4));
                if (done > 0) Society.add(g.loyaltyLines, "goodwill", "what you did for them", done, WON_DAYS, now);
            }
            g.players.clear();
            g.lastLoyalty = Double.NaN;   // a new leader is judged from today: his predecessor's credit gone is no blow of his (06b §7's jump)
        }
        st.standing.clear();
        if (!st.paid && player) {
            st.paid = true;
            for (Player p : Bukkit.getOnlinePlayers()) { Character c = pl.character(p); if (!c.away && Cos.created(c) && !p.hasPermission("falloutak.gm")) pl.roster.award(p, XP, "the shelter's leadership"); }
        }
    }

    /** A plot against him wins: the players' candidate leads, when one stands (the rest: the plotters' own, 06b §7). */
    static String plotLeader(FalloutakPlugin pl) { return st.ruled ? challenger(pl) : ""; }

    /** An event of the year met by a player, before everybody's eyes. */
    static void deed(FalloutakPlugin pl, String who, String what) {
        ShelterStory.write(pl, ShelterStory.INSIDE, what + ": " + who + " met it.");
        if (st.on && !obeyed(pl)) for (Population.Group g : groups(pl)) Society.add(g.players, "", who + ": " + what, DEED, DEED_DAYS, now(pl));
    }

    /** The 283rd: what a side quest's way makes the groups feel: "his" the group it is about, "others" the rest, "all" each; with the players before one of them leads, toward the leader after. */
    static void feel(FalloutakPlugin pl, String his, java.util.Map<String, Integer> by, int days, String what) {
        for (Population.Group g : groups(pl)) {
            int v = by.getOrDefault("all", 0) + by.getOrDefault(g.name.equals(his) ? "his" : "others", 0);
            if (v != 0) Society.add(obeyed(pl) ? g.loyaltyLines : g.players, what, what, v, days, now(pl));
        }
    }

    /** One came and nobody met it: his to answer for. */
    static void unmet(FalloutakPlugin pl, String what) {
        if (st.ruled) for (Population.Group g : groups(pl)) Society.add(g.loyaltyLines, "unmet", "he did nothing: " + what, UNMET, UNMET_DAYS, now(pl));
    }

    /** A talk with a group (one a player a week): Rhetorics against 50, under it a roll (TODO 61). "" when it went well, else the line ("! …" when it did not take place). */
    static String talk(FalloutakPlugin pl, String id, String who, double rhetorics, Population.Group g, long day) {
        long last = st.talked.getOrDefault(id, -1000L);
        if (day < last + WEEK) return "! one long talk a week: again in " + (last + WEEK - day) + " days";
        st.talked.put(id, day);
        boolean ok = pl.rnd.nextDouble() * 100 < Rules.criticalChance(rhetorics, TALK) || Feats.breaks(Feats.hand);
        Society.add(g.players, "talk:" + who, who + (ok ? " listened to them" : " talked, nobody listened"), ok ? WON : LOST, ok ? WON_DAYS : LOST_DAYS, now(pl));
        return ok ? "" : g.name + " did not listen.";
    }

    /** What a group is promised: what it asks for by its interest (06b §7). */
    static String wish(FalloutakPlugin pl, Population.Group g) { return Society.demandOf(Wants.first(pl, g)); }

    static boolean promised(Population.Group g) { return g.players.stream().anyMatch(l -> l.key.equals("promise")); }

    /** What he answers a deal by: 50, and a point for each % of the people still behind him. He listens once a third of them would have another ({@link #RECALL}). */
    static double deal(FalloutakPlugin pl) { return 50 + 100 * (1 - against(pl)); }

    /** The store's record can be shown: somebody reads it (the auditor's account), and there is something in it. */
    static boolean record() { return st.ruled && !st.shown && !st.aside.isEmpty() && ShelterAi.in(ShelterAi.AUDITOR); }

    static List<String> show(FalloutakPlugin pl) {
        st.shown = st.hurt = true;
        for (Population.Group g : groups(pl)) Society.add(g.loyaltyLines, "record", "what he put aside", SHOWN, SHOWN_DAYS, now(pl));
        programme(pl);
        return List.of("* The store's record is on every wall: " + hoard() + " signed out \"for the leadership\", the rations cut while the food lasts " + Math.round(ShelterYear.days(pl.shelterWorld()) / 365) + " years.");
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

    // ------------------------------------------------------------------ the coach afterwards
    /** What a peace with him takes: as any talk, more when he was shamed or thrown down; a week between two tries. */
    static final double PEACE = 50, PEACE_HURT = 70;

    /** The 279th (Marek: *"unless resolved in good way, he could emigrate and turn against them"*): he leads no more, or never did, and has neither an office nor a peace. */
    static boolean adrift(FalloutakPlugin pl) {
        return st.on && !st.place && !st.coach.isEmpty() && obeyed(pl) && pop(pl).person(st.coach) != null && !holds(pl);
    }

    private static boolean holds(FalloutakPlugin pl) { return pop(pl).offices.values().stream().anyMatch(st.coach::equalsIgnoreCase); }

    /** A player makes peace with him, by the better of Rhetorics and Leadership: "" when done, else "! why". */
    static String peace(FalloutakPlugin pl, Character c) {
        if (!adrift(pl)) return "! there is nothing to settle with him";
        String again = Try.again(c, "coach");
        if (!again.isEmpty()) return again;
        Try.Roll roll = Feats.by(c, () -> Try.at(c, Math.max(c.skill("Rhetorics"), c.skill("Leadership")), st.hurt ? PEACE_HURT : PEACE, pl.rnd));
        if (!roll.ok()) { Try.wait(c, "coach", WEEK * 24); return "! he does not want to hear it" + roll.text("Rhetorics or Leadership"); }
        st.place = true;
        return "";
    }

    /**
     * The 281st (Marek: *"they can also just kill him. The most natural solution in the wastelands."*): before everybody's eyes, on any day, whatever he is then. No roll: he has a
     * microphone. Those behind him take it as a murder found out ({@link Society#FOUND_LOSS}, a scheme's own): against who leads once a player does, before it
     * against the players; his orders and his hoard end as when he falls. In secret it is a scheme (Lore `06e` §2).
     */
    static List<String> kill(FalloutakPlugin pl, String who) {
        Population pop = pop(pl);
        Population.Person him = st.on && !st.coach.isEmpty() ? pop.person(st.coach) : null;
        if (him == null) return List.of("! he is not here");
        List<String> all = new ArrayList<>(List.of(st.coach));
        all.addAll(st.standing);
        boolean behind = !obeyed(pl), led = st.ruled;
        List<Population.Group> his = groups(pl).stream().filter(g -> behind && backs(pl, g, all).equals(st.coach)).toList();
        st.killer = who;
        st.killed = Prologue.day(pl);
        List<String> out = new ArrayList<>(List.of("* " + who + " has killed " + st.coach + (his.isEmpty() ? ". Nobody asks why." : " before everybody's eyes. "
                + String.join(", ", his.stream().map(g -> g.name).toList()) + (his.size() == 1 ? " was" : " were") + " behind him, and will not forget it soon.")));
        pop.people.remove(him);
        pop.offices.values().removeIf(st.coach::equalsIgnoreCase);
        ShelterStory.st.dead++;
        ShelterStory.save();
        if (led) { pop.leader = ""; out.addAll(sync(pl)); }
        for (Population.Group g : his) Society.add(g.players, "killed", "you killed " + st.coach, -Society.FOUND_LOSS, Society.SWAY_DAYS, now(pl));
        programme(pl);
        keep(pl);
        return out;
    }

    /** The side quest of the coach who left, by its key in the server's private quests. */
    static final String GONE = "coach";

    /** It is settled: he is back among us, or has nothing more to tell; either way nobody knows the base from him any more. Its line in the journal. */
    static String settled(FalloutakPlugin pl, String how) {
        ShelterStory.State s = ShelterStory.st;
        if (!s.told.isEmpty()) { Raids.st.told.remove(s.told); Raids.save(); }
        String name = s.gone.isEmpty() ? COACH : s.gone;
        if (how.equals("back") && pop(pl).person(name) == null) { pop(pl).people.add(row(name)); pl.roster.save(); }
        s.gone = s.told = "";
        ShelterStory.save();
        return how.equals("back") ? name + " lives with you again." : "They have nothing more to hear from " + name + ".";
    }

    /** His row: a man of his own, in no group. */
    private static Population.Person row(String name) {
        Population.Person c = new Population.Person();
        c.name = name;
        c.born = 2002;
        c.skills.putAll(HIS);
        c.hp = c.hpMax = Character.blank(name, "Human").hpMax();
        return c;
    }

    /**
     * The door opens: what becomes of him, in a line ("" when there is none). With an office or a peace he stays. Else he goes the first
     * night, to those in reach who would come for the base, and they know all about it ({@link Held#TOLD_DAYS}); where he is only the GM hears.
     */
    static String fate(FalloutakPlugin pl) {
        Population pop = pop(pl);
        if (st.ruled) { pop.leader = ""; fell(pl); }   // with the door open nobody has to follow him
        Population.Person c = st.on && !st.coach.isEmpty() ? pop.person(st.coach) : null;
        if (c == null) return st.killer.isEmpty() ? "" : st.coach + " stays under the rubble of the stairwell. " + st.killer + " killed him on day " + st.killed + ", and nobody outside will hear of your doors from him.";
        if (holds(pl)) return st.coach + " keeps his office: he has found what he is good for.";
        if (st.place) return st.coach + " stays: he has a place among you.";
        pop.people.remove(c);
        String to = "";
        for (Raids.Near n : Raids.near()) if (to.isEmpty() && Raids.will(n.key()) != Raids.Will.STAY) to = n.key();
        if (!to.isEmpty()) { Raids.st.told.put(to, now(pl) + Held.TOLD_DAYS * 24); Raids.save(); }
        ShelterStory.st.gone = st.coach;
        ShelterStory.st.told = to;
        Quests.Def d = Quests.defs.get(GONE);   // the 280th: *"if he leaves, turn it into a trivial side quest"*, in the server's private file
        Player who = ShelterAi.voters().stream().findFirst().orElse(null);
        if (d != null && who != null && !Quests.live(GONE)) Quests.take(who, pl.character(who), d);
        tellGm("the coach: " + st.coach + " has left the base" + (to.isEmpty() ? "; nobody hostile lives in reach, so he is on the road" : " and gone to " + Reputation.name(to) + ": they know all about the base, for "
                + Math.round(Held.TOLD_DAYS / 30) + " months their raids on it are twice as likely") + ". He talks well and bears you a grudge" + (d != null && who != null ? "; the side quest about him has begun." : ": yours to play."));
        return st.coach + " had no place among you. The first night outside he took his things and went, and he knows every door, every store and all your names.";
    }

    // ------------------------------------------------------------------ the pages
    /** What everyone hears, and the GM. */
    static void tell(FalloutakPlugin pl, List<String> lines) {
        for (String s : lines) ShelterStory.write(pl, !st.met && s.contains(" helped") ? ShelterStory.STAIRS : ShelterStory.LEADS, List.of(s));
        pl.tellShelter(lines);
        for (String s : lines) tellGm("shelter: " + s); }

    static void buttons(FalloutakPlugin pl, Player p, List<Component> lines, List<Ui.Btn> b) {
        if (!st.on) return;
        Character c = pl.character(p);
        String lead = pop(pl).leader, next = next(pl, c, pl.production.hauls.containsKey(p.getUniqueId().toString()));
        lines.add(line(lead.isEmpty() ? "Nobody leads the shelter." : lead + " leads the shelter.", obeyed(pl) ? NamedTextColor.GREEN : NamedTextColor.RED));
        if (!next.isEmpty()) lines.add(0, line("NEXT: " + next + ".", NamedTextColor.YELLOW));
        if (Cos.created(c) && !c.name.isBlank() && (c.group == null || pop(pl).group(c.group) == null))
            b.add(btn("Create your group", "ten of the people who came down with you: their name, template, three trades, the children and the believers among them", x -> foundTemplate(pl, x)));
        else if (Cos.created(c) && Gifts.waits(c, "group")) b.add(btn("Create your second group", "ten people more: their name, template, three trades", x -> foundTemplate(pl, x)));
        b.add(btn("Who leads", "the groups in the shelter, whom each of them follows, and what you can do about it", x -> page(pl, x)));
    }

    private static void foundTemplate(FalloutakPlugin pl, Player p) {
        List<String> names = new ArrayList<>();
        for (Data.Template t : Forms.choices(p, pl, pl.character(p))) names.add(t.name());
        Menus.pick(p, "Your group · the template", "Ten people, one statblock for all of them.", names, n -> n, Menus::templateTip, (x, t) -> {
            List<String> skills = new ArrayList<>();
            for (Rules.Skill s : Rules.SKILLS) if (!Rules.HIDDEN.contains(s.name()) && !Rules.DERIVED.containsKey(s.name())) skills.add(s.name());
            Menus.ask(x, "Your group", "Ten " + t + "s of the people who came down with you. You create them, but they are not yours to order: that takes the shelter's leadership. "
                            + "What they want comes from who they are: from 3 children the children fed first, from 3 believers a place to pray, else what their trades are for (guards and arms, food, the lab, trade, shorter shifts). Children eat less, learn at a school and do no work before the law lets them.",
                    List.of(Ui.In.text("n", Component.text("Their name")).maxLength(32).build(), choice("a", "A trade", skills), choice("b", "Another trade", skills), choice("c", "The third trade", skills),
                            Ui.In.numberRange("k", Component.text("Children among them"), 0, Children.MOST_OF_TEN).step(1f).initial(Children.AMONG_TEN).width(300).build(),
                            Ui.In.numberRange("f", Component.text("Believers among them"), 0, TEN).step(1f).initial(0).width(300).build()),
                    form("There they are", "", (v, y) -> {
                        String r = found(pl, pl.character(y), v.getText("n"), t, List.of(v.getText("a"), v.getText("b"), v.getText("c")), Math.round(v.getFloat("k")), Math.round(v.getFloat("f")));
                        if (r.isEmpty()) { keep(pl); tellGm("shelter: " + y.getName() + "'s group: " + v.getText("n").trim()); }
                        say(y, r.isEmpty() ? v.getText("n").trim() + ": ten of the people in the shelter." : r);
                        Prologue.menu(pl, y);
                    }), y -> Prologue.menu(pl, y));
        }, x -> Prologue.menu(pl, x));
    }

    /** Nobody of the players leads and the groups may still choose: the talks, the troubles and the candidates are open. */
    private static boolean choosing(FalloutakPlugin pl) { return !st.met || st.ruled || pop(pl).leader.isEmpty(); }

    static void page(FalloutakPlugin pl, Player p) {
        tell(pl, sync(pl));
        Population pop = pop(pl);
        long day = Prologue.day(pl);
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        Character c = pl.character(p);
        String me = c.name;
        List<String> who = candidates(pl);
        boolean open = choosing(pl), mine = Cos.created(c) && !me.isBlank();
        lines.add(line(st.ruled ? pop.leader + " leads: he talks well, and that is all he does well." : !pop.leader.isEmpty() ? pop.leader + " leads the shelter."
                : st.met ? "Nobody leads the shelter." : "Nobody leads yet. They gather when one of you calls them, on day " + (GATHER + 1) + " by themselves.", NamedTextColor.GOLD));
        if (coach(pl) && !st.met) lines.add(line(st.coach + ", a motivational coach, already has a microphone: Rhetorics " + Math.round(pl.skillOf(st.coach, "Rhetorics"))
                + ", more than most of you. Do more for them than he does.", NamedTextColor.GRAY));
        if (open) {
            Map<String, Integer> t = tally(pl, who);
            if (!t.isEmpty()) lines.add(line("Behind them today: " + told(t) + ".", NamedTextColor.WHITE));
        }
        for (Population.Group g : groups(pl)) {
            Trouble t = trouble(pl, g);
            int at = g.doing.getOrDefault(PROGRAMME, 0);
            lines.add(line(g.name + ", " + pop.members(g.name) + (open && !who.isEmpty() ? ": back " + backs(pl, g, who) + " " + weighed(pl, g, who) : "") + (at > 0 ? "; " + at + " of them in the programme" : "") + ".", NamedTextColor.GRAY));
            if (open && mine) b.add(btn(g.name + (t == null ? "" : " · in trouble"), t == null ? "talk with them, promise them what they want" : t.says(), x -> group(pl, x, g.name)));
        }
        Consumer<Player> again = x -> page(pl, x);
        if (open && mine) {
            if (st.standing.contains(me)) b.add(btn("Step back", "you stand no more", x -> { st.standing.remove(me); programme(pl); keep(pl); again.accept(x); }));
            else b.add(btn("Stand for leader", "your Rhetorics " + Math.round(pl.skillOf(me, "Rhetorics")) + " and what each group has with you all, against the others'; the best talker of you is the best candidate", x -> {
                st.standing.add(me); programme(pl); keep(pl); tell(pl, List.of("* " + me + " would lead.")); again.accept(x); }));
        }
        String no = notNow(pl, day);
        if (no.isEmpty()) b.add(btn(st.met ? "Call another gathering" : "Call the gathering", "everybody chooses, now: more than half of the heads", x -> { List<String> r = gather(pl, Prologue.day(pl)); if (r.get(0).startsWith("!")) say(x, r.get(0)); else tell(pl, r); again.accept(x); }));
        if (st.ruled && mine) {
            if (!no.isEmpty()) lines.add(line("Another gathering: " + no + ".", NamedTextColor.GRAY));
            if (record()) b.add(btn("Show everybody the store's record", "the auditor's account has it: what the coach put aside; " + Txt.f(SHOWN) + " to him in every group", x -> { tell(pl, show(pl)); keep(pl); again.accept(x); }));
            double s = Math.max(c.skill("Rhetorics"), c.skill("Economy")) + Bribe.held(c, "coach");
            if (against(pl) >= RECALL - 1e-9) Bribe.button(pl, p, "coach", st.coach, lines, b, again);
            if (against(pl) < RECALL - 1e-9) lines.add(line("A deal: he laughs at it while more than two thirds of the people follow him.", NamedTextColor.GRAY));
            else b.add(btn("A deal: he stays the Speaker, you lead", "the better of your Rhetorics and Economy " + Math.round(s) + " against " + Math.round(deal(pl)) + " (50 and the share still behind him), under it a chance; once a week; he is a good Speaker", x -> {
                long d = Prologue.day(pl);
                if (d < st.offered + WEEK) { say(x, "! he thinks it over: again in " + (st.offered + WEEK - d) + " days"); again.accept(x); return; }
                st.offered = d;
                Bribe.spend(pl.character(x), "coach");
                double need = deal(pl);
                if (pl.rnd.nextDouble() * 100 < Rules.criticalChance(s, need) || Feats.breaks(pl.character(x))) {
                    pop.offices.put("Speaker", st.coach);
                    tell(pl, power(pl, st.standing.isEmpty() ? me : challenger(pl), "a deal, " + st.coach + " speaks for the shelter"));
                    pl.roster.award(x, Rules.checkXp(need, false), "a deal with the coach");
                } else say(x, st.coach + " will not hear of it.");
                keep(pl);
                again.accept(x);
            }));
            if (!st.standing.isEmpty() && against(pl) > 0) b.add(btn("Rise against him", "a coup: everyone who backs " + challenger(pl) + ", " + Math.round(100 * against(pl)) + " % of the people; a battle the GM runs, a tenth of each side falls",
                    x -> Menus.ask(x, "Rise against him", "Everyone who backs " + challenger(pl) + " takes the shelter by force. People will die, a tenth of each side, and those who lose are punished.", List.of(),
                            form("Rise now", "", (v, y) -> { List<String> r = rise(pl); for (String l : r) Menus.say(y, l); for (String l : r) tellGm("society: " + l); keep(pl); again.accept(y); }), again)));
            lines.add(line("Or your own way: tell the GM.", NamedTextColor.GRAY));
        }
        if (adrift(pl)) {
            lines.add(line(st.coach + " has no place among you. He still talks well, and nobody listens. When the door opens he will go, and not as a friend.", NamedTextColor.YELLOW));
            double s = Math.max(c.skill("Rhetorics"), c.skill("Leadership")), need = st.hurt ? PEACE_HURT : PEACE;
            if (mine) b.add(btn("Make peace with " + st.coach, "the better of your Rhetorics and Leadership " + Math.round(s) + " against " + Txt.f(need) + (st.hurt ? " (he was shamed before everybody)" : "") + ", " + Try.odds(s, need)
                    + "; once a week each. An office (Groups, The faction) settles it too", x -> {
                String r = peace(pl, pl.character(x));
                if (r.isEmpty()) { pl.roster.award(x, Rules.checkXp(need, false), "peace with the coach"); tell(pl, List.of("* " + pl.character(x).name + " made peace with " + st.coach + ": he has a place among you.")); } else say(x, r);
                keep(pl);
                again.accept(x);
            }));
        }
        if (mine && st.on && !st.coach.isEmpty() && pop.person(st.coach) != null)
            b.add(btn("Kill " + st.coach, "before everybody's eyes; he has a microphone, no roll. Whoever is behind him holds it against you: −" + Txt.f(Society.FOUND_LOSS) + " for " + Txt.f(Society.SWAY_DAYS) + " days" + (st.met ? " (in secret: Start a scheme)" : ""),
                    x -> Menus.ask(x, "Kill " + st.coach, "He is in the middle of a sentence. He will not be there for its end.", List.of(),
                            form("Kill him", "", (v, y) -> { tell(pl, kill(pl, pl.character(y).name)); again.accept(y); }), again)));
        if (st.met && !obeyed(pl) && mine) Menus.schemes(p, b, again);   // the 195th: Groups and The faction only to read till one of them leads
        Menus.menu(p, "Who leads", lines, b, x -> Prologue.menu(pl, x));
    }

    /** What each candidate is to it: "Viktor Úspěšný 75, Jana 82". */
    private static String weighed(FalloutakPlugin pl, Population.Group g, List<String> who) {
        StringBuilder s = new StringBuilder("(");
        for (String w : who) s.append(s.length() == 1 ? "" : ", ").append(w).append(' ').append(Math.round(appeal(pl, g, w)));
        return s.append(')').toString();
    }

    /** One group before a player leads: its trouble, a talk, a promise. */
    static void group(FalloutakPlugin pl, Player p, String name) {
        Population pop = pop(pl);
        Population.Group g = pop.group(name);
        Character c = pl.character(p);
        if (g == null || !choosing(pl) || !Cos.created(c) || c.name.isBlank()) { page(pl, p); return; }
        String me = c.name, id = p.getUniqueId().toString();
        long day = Prologue.day(pl);
        List<String> who = candidates(pl);
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        Character sb = pl.roster.statblock(g.name);
        lines.add(line(pop.members(g.name) + " people" + (sb == null || sb.tags.isEmpty() ? "" : ": " + String.join(", ", sb.tags)) + ". They want " + Wants.text(pl, g) + ".", NamedTextColor.WHITE));
        if (!who.isEmpty()) lines.add(line("They back " + backs(pl, g, who) + " " + weighed(pl, g, who) + ".", NamedTextColor.GRAY));
        String with = Society.describe(g.players, now(pl));
        if (!with.isEmpty()) lines.add(line("With you: " + with + ".", NamedTextColor.AQUA));
        Consumer<Player> again = x -> group(pl, x, name);
        Trouble t = trouble(pl, g);
        if (t != null) {
            lines.add(line("In trouble: " + t.says() + ".", NamedTextColor.RED));
            Lessons.check(lines);   // TODO 301
            b.add(btn("Help them: " + t.done(), t.skill() + " " + Txt.f(NEED) + " (yours " + Math.round(c.skill(t.skill())) + ": " + Try.odds(c.skill(t.skill()), NEED) + "), a day's work: +" + Txt.f(HELPED) + " with them for " + Txt.f(WON_DAYS) + " days", x -> {
                String r = solve(pl, id, me, pl.character(x).skill(t.skill()), g, day);
                if (r.isEmpty()) { pl.roster.award(x, Rules.checkXp(NEED, false), "helping " + g.name); programme(pl); tell(pl, List.of("* " + me + " helped " + g.name + ".")); }
                else say(x, r);
                keep(pl);
                again.accept(x);
            }));
            b.add(btn("Help them another way", "your own idea: the GM rules what comes of it", x -> Menus.ask(x, "Another way: " + g.name, "They are in trouble: " + t.says() + ". What do you do? The GM decides.",
                    List.of(Ui.In.text("i", Component.text("Your idea")).maxLength(200).build()),
                    form("Tell the GM", "", (v, y) -> { tellGm("shelter: " + y.getName() + " for " + g.name + " (" + t.says() + "): " + v.getText("i")); say(y, "The GM has it."); again.accept(y); }), again)));
        }
        Bribe.button(pl, p, "group:" + g.name, "them", lines, b, again);
        b.add(btn("Talk with them", "your Rhetorics " + Math.round(c.skill("Rhetorics")) + " against " + Txt.f(TALK) + ", under it a chance: +" + Txt.f(WON) + " with them for " + Txt.f(WON_DAYS) + " days; one long talk a week", x -> {
            String r = Feats.by(pl.character(x), () -> talk(pl, id, me, pl.character(x).skill("Rhetorics") + Bribe.held(pl.character(x), "group:" + g.name), g, day));
            if (!r.startsWith("!")) Bribe.spend(pl.character(x), "group:" + g.name);
            if (r.isEmpty()) { pl.roster.award(x, Rules.checkXp(TALK, false), "a talk with " + g.name); programme(pl); }
            say(x, r.isEmpty() ? g.name + " listened: +" + Txt.f(WON) + "." : r);
            keep(pl);
            again.accept(x);
        }));
        Treats.buttons(pl, g, b, again);   // the 283rd
        if (st.standing.contains(me) && !promised(g)) b.add(btn("Promise them " + wish(pl, g), "+" + Txt.f(WON) + " with them now; once you lead it is a promise to keep (kept +10, broken −20)", x -> {
            Society.add(g.players, "promise", "promised " + wish(pl, g), WON, WON_DAYS, now(pl)); programme(pl); keep(pl); tellGm("shelter: " + me + " promised " + g.name + " " + wish(pl, g)); again.accept(x); }));
        Menus.menu(p, g.name, lines, b, x -> page(pl, x));
    }

    /** The GM's part of the prologue's page. */
    static void gmButtons(FalloutakPlugin pl, List<Component> lines, List<Ui.Btn> b) {
        if (!st.on) { lines.add(line("The people: the groups and who leads them are the GM's own.", NamedTextColor.GRAY)); return; }
        Consumer<Player> back = x -> Prologue.gmMenu(pl, x);
        List<Population.Group> all = groups(pl);
        int n = 0;
        for (Population.Group g : all) n += pop(pl).members(g.name);
        lines.add(line("The people: " + n + " in " + all.size() + " groups; " + (st.ruled ? st.coach + " leads since day " + st.since + ", " + Math.round(100 * against(pl)) + " % against him"
                : pop(pl).leader.isEmpty() ? "nobody leads" : pop(pl).leader + " leads") + ".", NamedTextColor.GRAY));
        if (notNow(pl, Prologue.day(pl)).isEmpty()) b.add(btn("The gathering now", "they choose who leads", x -> { tell(pl, gather(pl, Prologue.day(pl))); back.accept(x); }));
        if (choosing(pl)) {
            for (Population.Group g : all) { Trouble t = trouble(pl, g); if (t != null) b.add(btn("Helped their own way: " + g.name, t.says() + ": +" + Txt.f(HELPED) + " with the players", x -> {
                solved(pl, g, "you"); programme(pl); tell(pl, List.of("* " + g.name + " have been helped.")); keep(pl); back.accept(x); })); }
            if (!all.isEmpty()) b.add(btn("What the players did", "anything else a group will remember: with the players, 60 days", x -> {
                List<String> names = new ArrayList<>(List.of("everybody"));
                for (Population.Group g : all) names.add(g.name);
                Menus.ask(x, "What the players did", "It counts when the groups choose who leads.",
                        List.of(choice("g", "Who saw it", names), Ui.In.text("r", Component.text("What")).maxLength(60).build(), Ui.In.numberRange("v", Component.text("Worth"), -50, 50).step(5f).initial(20).width(300).build()),
                        form("Set", "", (v, y) -> {
                            String g = v.getText("g"), r = v.getText("r").isBlank() ? "what you did" : v.getText("r").trim();
                            for (Population.Group q : all) if (g.equals("everybody") || g.equals(q.name)) Society.add(q.players, "", r, Math.round(v.getFloat("v")), WON_DAYS, now(pl));
                            programme(pl); keep(pl); back.accept(y);
                        }), back);
            }));
            List<String> pcs = new ArrayList<>();
            for (Player o : Bukkit.getOnlinePlayers()) { Character c = pl.character(o); if (Cos.created(c) && !c.name.isBlank() && !o.hasPermission("falloutak.gm")) pcs.add(c.name); }
            if (!pcs.isEmpty()) b.add(btn("The players take power their own way", "whatever they thought of: who leads now", x -> Menus.pick(x, "Who leads now?", "", pcs, s -> s, s -> "", (y, s) -> { tell(pl, power(pl, s, "their own way")); keep(pl); back.accept(y); }, back)));
        }
        if (adrift(pl)) b.add(btn("The coach has his place", "settled the players' own way: he stays when the door opens", x -> { st.place = true; tell(pl, List.of("* " + st.coach + " has a place among you.")); keep(pl); back.accept(x); }));
        if (coach(pl)) b.add(btn("The coach: " + st.coach + ", Rhetorics " + Math.round(pl.skillOf(st.coach, "Rhetorics")), "his name and how well he talks, yours to change", x -> Menus.ask(x, "The coach", "", List.of(
                Ui.In.text("n", Component.text("Name")).initial(st.coach).maxLength(40).build(), Ui.In.numberRange("r", Component.text("Rhetorics"), 30, 200).step(5f).initial(Math.clamp(Math.round(pl.skillOf(st.coach, "Rhetorics")), 30, 200)).width(300).build()),
                form("Set", "", (v, y) -> { pop(pl).person(st.coach).skills.put("Rhetorics", Math.round(v.getFloat("r"))); rename(pl, v.getText("n").trim()); keep(pl); back.accept(y); }), back)));
    }

    /** The prologue ends ({@link #fate} before it): the groups stay what they are. */
    static void end(FalloutakPlugin pl) {
        if (st.on) tell(pl, OUT);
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
