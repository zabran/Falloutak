package cz.lollywood.falloutak;

import com.google.gson.FieldNamingPolicy;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.line;
import static cz.lollywood.falloutak.Menus.say;
import static cz.lollywood.falloutak.Menus.tellGm;

/**
 * TODO 94, THE HIDDEN QUESTS' ENGINE: a creature a player finds, keeps and cares for through a quest's stages. Every quest's own names,
 * steps, texts and numbers live ONLY in the server's private {@code quests.json} (beside {@code worldmap.json}, never in the jar or this
 * public repository: the players must not read them); the tests use the made-up {@code src/test/resources/quests-test.json}.
 * <ul>
 *   <li><b>the find</b>: a forage's catch ({@link #onCatch}): each of the catch's kind a player (never a crew) brings in is the quest's
 *   creature at the quest's share; it is no food; the finder keeps it or lets it go;</li>
 *   <li><b>the care, a tamagotchi</b>: kept, it lives on its keeper's clock day by day ({@link #catchUp}): a day fed and in clean water
 *   it gains health, a day hungry or in foul water it loses it, at 0 it dies; food for a few days ahead at most, its water clean for a
 *   few days after a change (free where the party stands by water, else the keeper's own water);</li>
 *   <li><b>the stages</b>, one after another, each done by any one of its ways: a CHECK of a skill (sure at its need, below it a roll: {@link #tried}), TAMING
 *   (Biology against the creature's strength, {@link Rules#tameNeed}), CARE (days fed and clean, then well), GIVE (items handed over);
 *   any other way is the GM's call until built (his button on the keeper's page and on his own);</li>
 *   <li><b>errands</b> (12-04, no creature): given by the GM, in the party's journal, stage by stage; done, the giver's reputation;</li>
 *   <li><b>XP</b> (12-05): each stage's and the quest's own, to each of the party on line; <b>a generic skill check</b> at any time for
 *   what the quest does not list ({@link #genericCheck}: the player asks, the GM sets how hard).</li>
 * </ul>
 * Its state: {@code quest-state.json} in the plugin's folder.
 */
final class Quests {
    private Quests() {}

    // ------------------------------------------------------------------ the definitions (the private file)
    static final class Find { String catchKey = ""; double share; String text = ""; }

    static final class Care {
        double health0 = 25, rise = 5, fall = 10;
        int fedAhead = 3, cleanDays = 3, tub = 10;
        /** Food by item name → the days one unit feeds it. */
        Map<String, Integer> feeds = new LinkedHashMap<>();
        /** The waters its tub takes (item names). */
        List<String> waters = new ArrayList<>();
        /** TODO 94: from this step on it looks after itself ("" never); how long it is as it was found, when it has eaten what a step asks for, at the end (m; 0: not told). */
        String until = "";
        double small, grown, full;
    }

    static final class Way {
        String kind = "", skill = "", button = "", text = "";
        int need, days;
        double well;
        /** A "give" (or "deliver") way: {@code count} of the item named {@code give}, or of any item of the type {@code giveType}, handed
         *  over to the quest's giver in person, a part at a time (the party's trip to them), the count kept. */
        String give = "", giveType = "";
        int count;
        /** A "fight" way: done when a fight against this world-map kind is won (its figures all down or gone); a "track" way: when its trail is followed to the end ({@link Tracks}). */
        String foe = "";
        /** The 242nd: the town a way is taken in (the party there in person), "" anywhere; another quest that must be over. */
        String at = "", quest = "";
        /** What was done before must have left this mark (a "+name" among a way's {@code passes}); "-name": only while it has not. */
        String marked = "";
        /** The 243rd: a way that takes {@code hours} beside something that shines, {@code rads} an hour before the resistance of who stays ({@link Core#beside}); an hour at a time, whoever of the party stays, or {@code whole}: one of them, in one go. */
        double hours, rads;
        boolean whole;
        /** TODO 267: ... and the quest that puts that light out once it is over ("" none does); a "check" way pays them at each try. */
        String lit = "";
        /** A "hunt" way ({@link Core}): how it ends (dead, spent) -> what that way brings. */
        Map<String, Way> ends = new LinkedHashMap<>();
        /** The ground it makes better (or worse) from now on. */
        List<Clean> clean = new ArrayList<>();
        /** 255, an envoy's way: what leaves the base's store for it ("Machinery|2" -> how many), a law of ours it asks for ("rights:a vote"), so many who are served already ("+serves:" + whom) at the least and at the most (-1 any). */
        Map<String, Integer> pays = new LinkedHashMap<>();
        String law = "";
        int least, most = -1;
        /** TODO 94: taken by deep water ({@link Waters#here}), which becomes the creature's own ({@code home}), or at that water ({@code atHome}); so many times, so many days apart, what happens each time; at most so many of what it eats a day, of this tier at the best (0 any). */
        boolean deep, home, atHome;
        int times, apart, aDay, tierMost;
        List<String> each = new ArrayList<>();
        /** ... a "research" way's own card ({@link Research#own}: only while the quest asks), a "luck" way's find among what the party brings in. */
        Research.Card card;
        Find luck;
        /** What it brings: a chest where they stand ({@link Chests#spec}), hands of a people that join us ({@link Joining#arrive}), steps toward what a people wants ({@link Peoples#move}), what each one served thinks of it. */
        List<String> chest = new ArrayList<>();
        Hands hands;
        Map<String, Integer> steps = new LinkedHashMap<>();
        int served;
        /** Who comes to live with the players by it ({@link Training#own}); null: nobody. */
        Beast beast;
        /** What the Union becomes ({@link Union}). */
        String union = "";
        /** What becomes of the shelter's coach who left ({@link ShelterPeople#settled}): "back" with us, or "quiet". */
        String coach = "";
        /** The players' own state is founded by this way, under this name ({@link Realm#found}). */
        String realm = "";
        /** A "visit" way: done when the player stands within {@code r} blocks of x y z in the world. */
        String world = "";
        int x, y, z, r;
        /** An affair's "deal" ({@link Affairs}): with whom, what must be thought of us, somebody of theirs fond of him, their seats taken; what it settles, leaves and moves. */
        String with = "", dear = "", taken = "", owes = "", says = "";
        Map<String, Integer> standing = new LinkedHashMap<>(), rep = new LinkedHashMap<>();
        Map<String, Double> toll = new LinkedHashMap<>();
        List<String> passes = new ArrayList<>();
        List<Pair> pairs = new ArrayList<>();
        /** What is answered to it, word for word ({@link Speech}). */
        List<Speech.Line> speech = new ArrayList<>();
        /** What comes of it when its check fails (the 255th: a shaft that falls in stops the air): brought as a way's own; {@code closes}: the step is passed by it all the same. */
        Way fail;
        boolean closes;
        /** The people choose ({@link Election}): who votes, who stands beside the player who asks. */
        Election.Ballot vote;
        /** The 283rd, the shelter's side quests ({@link Def#when}): done over the shelter's own radio while the year runs (mended, and its account ours), else with them in person or by radio ({@code with}). */
        boolean radio;
        /** The 284th: a "works" way: done once this kind of room works again; another way's {@code mend}: it works again by it, at so many per cent. */
        String building = "";
        int mend;
        /** The 285th: pacts signed with a people by it ({@link Diplomacy#TERMS}), a book onto the base's shelf ({@link Hauls.Book}). */
        Pact treaty;
        Hauls.Book book;
        /** ... what it does to the groups' feelings, by days ({@link ShelterPeople#feel}: "his", the group it is about, "others", "all"); what comes into the store ("Medicine|2|Antiseptic" -> how many);
         *  a room it opens; a second way out of the shelter, as it is told ({@link ShelterAi.State#tunnel}). */
        Map<String, Integer> mood = new LinkedHashMap<>(), brings = new LinkedHashMap<>();
        int moodDays = 60;
        Room room;
        String out = "";
        /** ... a "work" way: this job of the base's ({@link Production#QUEST_JOBS}) run {@code count} times; a "fight" way's own place ({@link Drift}): {@code count} of its foe for each of the party. */
        String recipe = "", den = "";
        /** ... who owes us a favour by it ({@link Diplomacy#favour}: one proposal they would refuse). */
        String favour = "";
    }

    /** A room a way opens: one of the base's own that was walled up ({@code space}, {@link Production#unseal}), else a new one ({@link Production#addSpace}). */
    static final class Room { String space = "", name = ""; double m2; }

    /** The ground within {@code km} of a place gets a class better every so many days, from the day it was done; {@code worse}: a class worse, to heavy ground at last. */
    static final class Clean { String place = ""; double km; int days, from; boolean worse; }

    /** What two peoples think of each other moves. */
    static final class Pair { String a = "", b = ""; int by; }

    /**
     * A stage; done, its XP to each of the party on line (Marek 12-05: *"all quests and quest steps should have completition XP rewards"*):
     * by how hard and how complex (12-05 (2)): {@link Rules#questXp} of its {@code level} (0 = the quest's) and its {@code size}; a stage
     * with no size pays its fixed {@code xp}.
     */
    static final class Stage {
        /** The 231st: a world-map kind whose ways the party knows once this stage is passed (a keeper's diary read): {@link #knows}. */
        String knows = "";
        String name = "", text = "", done = "";
        /** So many days after the quest began it opens: somebody is on his way (255). */
        int wait;
        /** The 284th: ... or not before this day of the shelter's year (over, it is open). */
        int from;
        /** An affair's ({@link Affairs}): its own name, whose side it is, what it comes after, what makes it needless, after what it is too late. */
        String id = "", side = "", until = "";
        List<String> after = new ArrayList<>(), skip = new ArrayList<>();
        long xp;
        int level;
        double size;
        List<Way> ways = new ArrayList<>();
        /** RULED 12-07 (3) (Marek: *"there should be the option to get some item locked again (through event or quest)"*): done, these
         *  names, designs, sets or rows ("Chemicals III") are locked for the base, and these opened again ({@link Base#lock}). */
        List<String> locks = new ArrayList<>(), opens = new ArrayList<>();
        /** TODO 106/110 (Marek 12-12, 17th: *"put it directly into lootable chest"*): done, a chest by the quest's owner with these
         *  things ({@link Chests#spec}: "Type|tier|count", "made:Design|count", "rounds:tier|count"), a cache's. */
        List<String> chest = new ArrayList<>();
        /** What is said when it opens, and when it is done, whichever way ({@link Speech}). */
        List<Speech.Line> speech = new ArrayList<>(), answer = new ArrayList<>();
        /** An affair's: it is there only once this mark has been left ("+name"), else not needed; so many days after it opened it is too late, and that is what comes of it. */
        String only = "";
        int within;
        Way late;
    }

    /** So many of a people's hands of one job. */
    static final class Pact { String with = ""; List<String> kinds = new ArrayList<>(); }

    static final class Hands { String from = "", job = ""; int n; }

    /** A creature that comes to live with the players by this way: its statblock, the name it is kept by, what it can be taught ({@link Training.Task}), how much of it. */
    static final class Beast { String foe = "", name = ""; List<String> can = new ArrayList<>(); int most = 1; /** TODO 94: it lives in the water it was brought to ({@link Waters}), no head of the herd. */ boolean water; }

    /** TODO 94: what becomes of those nobody keeps: from so many years after day D this creature in so many of the deep lakes (a share; two at least), and in the lake by which one was let go. */
    static final class Wild { String foe = "", name = ""; double years = 3, share = 0.08, km = 1, day = 0.1, night = 0.1; double[] season = {0.3, 1, 1, 1}; int sneak = 80; }

    /** The quest's end: its text and its own XP (beside its stages'), as a stage's; and what it locks or opens (12-07 (3)). */
    static final class End { String text = ""; List<Speech.Line> speech = new ArrayList<>(); List<Pair> pairs = new ArrayList<>(); long xp; int level; double size; List<String> locks = new ArrayList<>(), opens = new ArrayList<>(); /** TODO 94: who the creature has become, theirs from now on. */ Beast beast; }

    /** The base whose items a quest locks or opens (the plugin's; a test's own). */
    static Base base;

    /** RULED 12-07 (3): a stage's or the end's locks and opens on the base; told to the GM. */
    static void locks(Def d, List<String> locks, List<String> opens) {
        if (base == null) return;
        for (String n : locks == null ? List.<String>of() : locks) tellGm("the quest '" + d.name + "': " + base.lock(n));
        for (String n : opens == null ? List.<String>of() : opens) tellGm("the quest '" + d.name + "': " + base.open(n));
    }

    /** A stage's XP: by its level (or the quest's) and its size; with no size its fixed XP. */
    static long xpOf(Def d, Stage s) { return s.size > 0 ? Rules.questXp(s.level > 0 ? s.level : d.level, s.size, false) : s.xp; }

    /** The quest end's XP, as a stage's. */
    static long xpOf(Def d, End e) { return e.size > 0 ? Rules.questXp(e.level > 0 ? e.level : d.level, e.size, true) : e.xp; }

    static final class Def {
        String key = "", name = "", creature = "", called = "", named = "";
        /** AN ERRAND (no creature, Marek 12-04: *"the various quest should be prepared in advance"*): who gives it (a faction, e.g.
         *  {@link Gang#KEY}); done, the reputation it brings, faction → by how much ({@link Reputation}). */
        String giver = "";
        /** How hard the quest is: the level it is meant for (a stage may have its own). */
        int level;
        Map<String, Integer> reward = new LinkedHashMap<>();
        /** The achievement whose use begins it (255: the casting call), "" none. */
        String call = "";
        /** The 283rd: everybody's, begun by the shelter's year once this holds ({@link #begins}): "dug" a room of their own cut, "account:" + one of the network's ({@link ShelterAi#ACCOUNTS}); "" none. */
        String when = "";
        /** An event's first journal line instead of "the giver asked you" (a visit arrives: nobody asks). */
        String starts = "";
        /** A walled-up space of the base nobody knows of until this quest opens it ({@link #hidden}); "" none. */
        String hides = "";
        Find find = new Find();
        Care care = new Care();
        List<Stage> stages = new ArrayList<>();
        End end = new End();
        Wild wild;
    }

    /** The kinds of way built so far; any other is the GM's call. */
    static final List<String> BUILT = List.of("check", "tame", "care", "give", "deliver", "fight", "visit", "track", "hunt", "research", "luck", "work", "walk", "works");

    static boolean delivers(Way w) { return w.kind.equals("give") || w.kind.equals("deliver"); }

    /** Whether the game resolves this way itself (a fight needs its foe's kind, a visit its place); else the GM's call. */
    static boolean resolves(Way w) {
        return BUILT.contains(w.kind) && !((w.kind.equals("fight") || w.kind.equals("track") || w.kind.equals("hunt")) && w.foe.isEmpty()) && !(w.kind.equals("visit") && w.world.isEmpty());
    }

    /** An errand: a quest with no creature to keep (taken from its giver, no care). */
    static boolean errand(Def d) { return d != null && d.creature.isEmpty(); }

    static final Map<String, Def> defs = new LinkedHashMap<>();
    /** The quests' own creatures (their statblocks, {@link Arena#parseFoe}), apart from the battle map's {@link Arena#FOES}. */
    static final Map<String, Arena.Foe> foes = new LinkedHashMap<>();

    // ------------------------------------------------------------------ the state
    /** One creature found: its quest, its keeper, its stage, its health and care. */
    static final class Kept {
        String quest = "", owner = "", ownerName = "";
        /** The group of ours it is about (drawn as it begins: {@link #shelter}); "{group}" in its texts is its name. */
        String group = "";
        /** False: just caught, to keep or let go. */
        boolean kept;
        int stage;
        double health;
        /** The day it began (an affair's steps that wait for somebody's way here). */
        int since = Integer.MIN_VALUE;
        /** The last day judged; the last day it has food for; the last day its water is clean; the days of care in a care stage. */
        int day, fedUntil, cleanUntil, careDays;
        /** The session it began in (0: before 0.329.0). */
        int session = Achievements.sessions.count;
        /** WHAT HAS HAPPENED (the players' journal): a line a day's event, the GM's own lines too. */
        List<String> log = new ArrayList<>();
        /** What has been delivered toward the stage's deliveries: "stage:way" → how many. */
        Map<String, Integer> delivered = new LinkedHashMap<>();
        /** An affair's: the steps passed and how; what the party promised. */
        Map<String, String> passed = new LinkedHashMap<>();
        List<String> owed = new ArrayList<>();
        /** A hunted creature that burns ({@link Core}): what it has left (its key -> rads), the day of the last hunt. */
        Map<String, Double> core = new LinkedHashMap<>();
        int hunted = Integer.MIN_VALUE;
        /** A way that takes hours beside something: "step:way" -> the hours the party has stayed. */
        Map<String, Double> stayed = new LinkedHashMap<>();
        /** Who failed at which way's check, and the day he may try again ({@link #tried}). */
        Map<String, Integer> tried = new LinkedHashMap<>();
        /** The day a step with a term opened ({@link Stage#within}). */
        Map<String, Integer> opened = new LinkedHashMap<>();
        /** TODO 94: the sector of the water it lives in; a way's last day and how much of it that day ("step:way"). */
        int[] home;
        Map<String, int[]> lately = new LinkedHashMap<>();
        /** What was said to them, word for word ({@link Speech}); the last of it till whoever pressed the button has read it. */
        List<Speech.Said> heard = new ArrayList<>();
        transient Speech.Said fresh;
    }

    /** The steps that stand open: a straight quest's one, an affair's several. */
    static List<Stage> open(Kept k, Def d) { return d == null ? List.of() : Affairs.is(d) ? Affairs.open(k, d) : k.stage < d.stages.size() ? List.of(d.stages.get(k.stage)) : List.of(); }

    static boolean over(Kept k, Def d) { return Affairs.is(d) ? Affairs.over(k, d) : k.stage >= d.stages.size(); }

    /** The open step this way belongs to, or null. */
    static Stage of(Kept k, Way w) { for (Stage s : open(k, def(k))) for (Way x : s.ways) if (x == w) return s; return null; }

    /** His skill for a way. */
    static double skill(Character c, Way w) { return c.skill(w.skill); }

    static final List<Kept> kept = new ArrayList<>();
    /** TODO 94: the quests whose creatures run wild already, and those let go that will ("quest:i:j"). */
    static final List<String> wild = new ArrayList<>(), released = new ArrayList<>();
    static Path file, defsFile;
    private static final Gson GSON = new GsonBuilder().setFieldNamingPolicy(FieldNamingPolicy.LOWER_CASE_WITH_UNDERSCORES).create();

    static void load(Path dataFolder) {
        defsFile = dataFolder.resolve("quests.json");
        file = dataFolder.resolve("quest-state.json");
        loadDefs();
        kept.clear();
        wild.clear();
        released.clear();
        try {
            String t = Store.readText(file);
            if (t == null) return;
            JsonObject o = JsonParser.parseString(t).getAsJsonObject();
            Kept[] a = new Gson().fromJson(o.get("kept"), Kept[].class);
            if (a != null) kept.addAll(List.of(a));
            for (Kept k : kept) {   // TODO 94: one kept since before its quest's steps had names
                Def d = def(k);
                if (d != null && Affairs.is(d) && k.passed.isEmpty()) for (int i = 0; i < Math.min(k.stage, d.stages.size()); i++) k.passed.put(d.stages.get(i).id, "");
                cards(k);
            }
            if (o.has("wild")) o.getAsJsonArray("wild").forEach(e -> wild.add(e.getAsString()));
            if (o.has("released")) o.getAsJsonArray("released").forEach(e -> released.add(e.getAsString()));
            Core.LEFT.clear();
            for (Kept k : kept) if (k.core != null) Core.LEFT.putAll(k.core);
        } catch (Exception e) { /* a broken file: nothing kept */ }
    }

    /** (Re)reads the private file: the quests and their creatures. Absent: no hidden quests. Returns what it read. */
    static String loadDefs() {
        defs.clear();
        raw.clear();
        named.clear();
        foes.clear();
        try {
            String t = defsFile == null ? null : Store.readText(defsFile);
            if (t == null) return "no quests.json in the plugin's folder: no hidden quests";
            JsonObject o = JsonParser.parseString(t).getAsJsonObject();
            if (o.has("foes")) for (JsonElement e : o.getAsJsonArray("foes")) { Arena.Foe f = Arena.parseFoe(e.getAsJsonObject()); foes.put(f.key(), f); WildGenes.own(f.key(), f.name(), e.getAsJsonObject()); if (e.getAsJsonObject().has("model")) Creatures.own(f.name(), e.getAsJsonObject().getAsJsonObject("model")); }
            if (o.has("quests")) for (JsonElement e : o.getAsJsonArray("quests")) {
                Def d = GSON.fromJson(e, Def.class);
                defs.put(d.key, d);
                if (e.toString().contains("{group}")) raw.put(d.key, e.toString());
                for (Stage s : d.stages) for (Way w : s.ways) if (w.beast != null) Training.own(w.beast);
                if (d.end.beast != null) Training.own(d.end.beast);
            }
            return defs.size() + " hidden quests, " + foes.size() + " of their creatures";
        } catch (Exception e) {
            defs.clear();
            foes.clear();
            return "! quests.json unreadable: " + e.getMessage();
        }
    }

    static void save() {
        if (file == null) return;
        JsonObject o = new JsonObject();
        o.add("kept", new Gson().toJsonTree(kept));
        o.add("wild", new Gson().toJsonTree(wild));
        o.add("released", new Gson().toJsonTree(released));
        Store.save(file, o);
    }

    static Def def(Kept k) {
        if (k.group == null || k.group.isEmpty() || !raw.containsKey(k.quest)) return defs.get(k.quest);
        String g = new Gson().toJson(k.group);
        return named.computeIfAbsent(k.quest + "|" + k.group, x -> GSON.fromJson(raw.get(k.quest).replace("{group}", g.substring(1, g.length() - 1)), Def.class));
    }

    /** The quests whose texts name a group, as they are written; and as read for the one it is about. */
    private static final Map<String, String> raw = new LinkedHashMap<>();
    private static final Map<String, Def> named = new LinkedHashMap<>();

    /** It is everybody's: who began it only keeps its page (the shelter's side quests). */
    static boolean shared(Def d) { return d != null && !d.when.isEmpty(); }

    private static boolean shared(Kept k) { return shared(defs.get(k.quest)); }

    /** Does what begins it hold now? */
    static boolean begins(FalloutakPlugin pl, String when) {
        if (when.equals("dug")) return pl.production.spaces.stream().anyMatch(s -> s.dug);
        if (when.startsWith("day:")) return Prologue.day(pl) >= Integer.parseInt(when.substring(4));
        return when.startsWith("account:") && ShelterAi.in(when.substring(8));
    }

    /** The shelter's year: what begins by itself does (each day, and as the shelter's page is opened), once somebody is there to hear of it. */
    static void shelter(FalloutakPlugin pl) {
        works(pl);
        if (!pl.production.prologue) return;
        Player who = null;
        for (Player p : ShelterAi.voters()) if (Cos.created(pl.character(p))) { who = p; break; }
        if (who == null) return;
        for (Def d : List.copyOf(defs.values())) if (shared(d) && !live(d.key) && begins(pl, d.when)) {
            Kept k = take(who, pl.character(who), d);
            tellParty(k, "A side quest, \"" + d.name + "\" (the shelter's page): " + d.starts);
            ShelterStory.write(pl, ShelterStory.INSIDE, d.starts);
        }
    }

    /** Somebody of ours has left this mark in a quest that is everybody's ("+swept"). */
    static boolean marked(String mark) { return kept.stream().anyMatch(k -> shared(k) && k.passed.containsKey(mark)); }

    /** A walled-up room nobody of the base knows of: a side quest opens it, and that one is not over (or can still begin: the shelter's year runs). */
    static boolean hidden(Production pr, Production.Space s) {
        if (s == null || !s.sealed) return false;
        for (Def d : defs.values()) if (s.id.equals(d.hides)) {
            for (Kept k : kept) if (k.quest.equals(d.key)) return !over(k, d);
            return pr.prologue;
        }
        return false;
    }

    /** A room of this kind works. */
    static boolean working(FalloutakPlugin pl, String kind) { return pl.production.buildings.stream().anyMatch(b -> b.kind.equals(kind) && !b.site && b.condition > 0); }

    /** The door opens: what they once told the whole air ("+told") the nearest who would come for it know, as from one who left them in anger ({@link ShelterPeople#fate}). */
    static void opened(FalloutakPlugin pl) {
        if (!marked("+told")) return;
        for (Raids.Near n : Raids.near()) if (Raids.will(n.key()) != Raids.Will.STAY) {
            Raids.st.told.merge(n.key(), pl.roster.pop.worldHours + Held.TOLD_DAYS * 24, Math::max);
            Raids.save();
            tellGm("what they told over the radio in the open was heard: " + Reputation.name(n.key()) + " know all about the base for " + Math.round(Held.TOLD_DAYS / 30) + " months");
            return;
        }
    }

    /** The steps that only wait for a room to work again. */
    static void works(FalloutakPlugin pl) {
        for (Kept k : List.copyOf(kept)) {
            Def d = def(k);
            if (!Affairs.is(d)) continue;
            for (Stage s : open(k, d)) for (Way w : s.ways) if (w.kind.equals("works") && working(pl, w.building)) { stageDone(k, d, s, w, label(d, w)); break; }
        }
    }

    /** The quest that has an old drift, if one goes on. */
    static Kept den() {
        for (Kept k : kept) { Def d = def(k); if (d != null) for (Stage s : d.stages) for (Way w : s.ways) if (!w.den.isEmpty()) return k; }
        return null;
    }

    /** The old drift's gap seen ({@link Drift}): its step is passed; seen in the fight before it, it is passed by the fight won. */
    static void gap(Kept k) {
        if (k == null || !kept.contains(k)) return;
        k.passed.putIfAbsent(Drift.MARK, Drift.HOW);
        Def d = def(k);
        for (Stage s : open(k, d)) for (Way w : s.ways) if (w.kind.equals("walk")) { stageDone(k, d, s, w, Drift.HOW); return; }
        save();
    }

    /** A new prologue: its side quests begin anew, and the room one of them opens is walled up again (a building that stands in it stays, and so does the way in). */
    static void fresh() {
        if (kept.removeIf(Quests::shared)) save();
        Production pr = Menus.pl == null ? null : Menus.pl.production;
        if (pr != null) for (Def d : defs.values()) for (Production.Plan p : Production.PLAN) {
            Production.Space s = d.hides.isEmpty() || !p.key.equals(d.hides) || !p.sealed ? null : pr.space(p.key);
            if (s == null || s.sealed || pr.buildings.stream().anyMatch(b -> p.key.equals(b.space))) continue;
            s.sealed = true;
            s.name = p.name;
        }
        Drift.shape();
    }

    /** The shelter page's buttons. */
    static void shelterButtons(FalloutakPlugin pl, List<Ui.Btn> b) {
        for (Kept k : kept) if (shared(k)) {
            Def d = def(k);
            b.add(btn("Side quest: " + d.name + (over(k, d) ? " (done)" : ""), over(k, d) ? "how it went" : String.join(", ", open(k, d).stream().map(s -> s.name).toList()), x -> page(pl, x, k)));
        }
    }

    // ------------------------------------------------------------------ a job of the base's as a step
    private static Way job(Kept k, String recipe) { Def d = def(k); if (d != null) for (Stage s : open(k, d)) for (Way w : s.ways) if (w.kind.equals("work") && w.recipe.equals(recipe)) return w; return null; }

    /** Does an open step ask for this job ({@link Production#QUEST_JOBS}: known only while one does)? */
    static boolean asked(String recipe) { return kept.stream().anyMatch(k -> job(k, recipe) != null); }

    /** A run of it done: counted to the step, which is passed by the last. */
    static String ran(String recipe) {
        for (Kept k : List.copyOf(kept)) {
            Way w = job(k, recipe);
            if (w == null) continue;
            int n = k.delivered.merge(dkey(k, w), 1, Integer::sum);
            save();
            Drift.shape();   // the metres dug, on the real map
            if (n >= w.count) return stageDone(k, def(k), of(k, w), w, label(def(k), w));
            return n + " of " + w.count;
        }
        return "";
    }

    /** The quest's creature: its statblock (the quest's own, else the battle map's). */
    static Arena.Foe creature(Def d) { return d == null ? null : foes.containsKey(d.creature) ? foes.get(d.creature) : Arena.FOES.get(d.creature); }

    /** Its strength, the kill XP (the harm it does before it falls). */
    static double xp(Def d) {
        Arena.Foe f = creature(d);
        return f == null ? 0 : Arena.target(f, f.name(), new Random(1)).xp;
    }

    /** What the players call it: before its first stage is done, what it seems; then its name. */
    static String called(Kept k) {
        Def d = def(k);
        if (d == null) return "a creature";
        if (errand(d) && d.called.isEmpty()) return d.name;
        return k.stage > 0 && !d.named.isEmpty() ? d.named : d.called;
    }

    /** The live creatures of a quest (one at a time on the server). */
    static boolean live(String quest) { return kept.stream().anyMatch(k -> k.quest.equals(quest)); }

    static List<Kept> of(Player p) {
        List<Kept> l = new ArrayList<>();
        for (Kept k : kept) if ((k.owner.equals(p.getUniqueId().toString()) || shared(k)) && def(k) != null) l.add(k);
        return l;
    }

    // ------------------------------------------------------------------ the find
    /** The chance that one of {@code n} of the catch is the quest's creature: 1 − (1 − share)^n. */
    static double chance(double share, int n) { return n <= 0 || share <= 0 ? 0 : 1 - Math.pow(1 - Math.min(1, share), n); }

    /**
     * A player brought in {@code n} of the forage's catch {@code catchKey}: is one of them a quest's creature (a quest with none live)?
     * Returns its text (it is no food: the caller counts one fewer) or null.
     */
    static String onCatch(Player p, Character c, String catchKey, int n, Random rnd) {
        for (Def d : defs.values()) {
            if (!d.find.catchKey.equals(catchKey) || live(d.key)) continue;
            if (rnd.nextDouble() >= chance(d.find.share, n)) continue;
            Kept k = new Kept();
            k.quest = d.key;
            k.owner = p.getUniqueId().toString();
            k.ownerName = p.getName();
            k.health = d.care.health0;
            int today = c.day();
            k.day = today - 1;
            k.fedUntil = today - 1;
            k.cleanUntil = today + d.care.cleanDays - 1;   // caught by water: its tub filled fresh
            k.log.add("day " + today + ": caught by " + c.name);
            kept.add(k);
            save();
            tellGm("hidden quest '" + d.name + "': " + c.name + " caught " + d.called + " (keep it or let it go: his Actions menu)");
            return d.find.text + " (the Actions menu: keep it or let it go)";
        }
        for (Kept k : ofParty(p)) {   // TODO 94: what a step waits for, by luck, among what they bring in
            Def d = def(k);
            for (Stage s : open(k, d)) for (Way w : s.ways) {
                if (!w.kind.equals("luck") || w.luck == null || !w.luck.catchKey.equals(catchKey) || rnd.nextDouble() >= chance(w.luck.share, n)) continue;
                stageDone(k, d, s, w, "luck");
                return w.luck.text;
            }
        }
        return null;
    }

    static String keep(Kept k) {
        k.kept = true;
        k.log.add("kept");
        save();
        tellGm("hidden quest '" + def(k).name + "': " + k.ownerName + " keeps " + called(k));
        return "You keep " + called(k) + " in a tub of water. Feed it and keep its water clean: its page in the Actions menu.";
    }

    static String letGo(Kept k) {
        kept.remove(k);
        Def of = def(k);
        if (of != null && of.wild != null && !over(k, of)) { int[] at = k.home != null ? k.home : Double.isNaN(Travel.pi) ? null : new int[]{(int) Travel.pi, (int) Travel.pj}; if (at != null) released.add(k.quest + ":" + at[0] + ":" + at[1]); }   // TODO 94: "let be, it will just evolve in time"
        save();
        boolean er = errand(def(k));
        tellGm("hidden quest '" + (def(k) == null ? k.quest : def(k).name) + "': " + k.ownerName + (er ? " gave up " : " let ") + called(k)
                + (er ? "" : " go") + " (stage " + k.stage + ")");
        return er ? "You give up " + called(k) + "." : "You let " + called(k) + " go. It is gone.";
    }

    /** "day N: " for a journal line (the latest day among the characters on line), or nothing. */
    static String dayTag() {
        int d = Reputation.clock.getAsInt();
        return d > 0 ? "day " + d + ": " : "";
    }

    /** A line to the quest's owner and his party, those on line. */
    static void tellParty(Kept k, String msg) {
        if (shared(k)) { for (Player q : Bukkit.getOnlinePlayers()) Log.send(q, Component.text(msg, NamedTextColor.GOLD)); return; }
        Player o;
        try { o = Bukkit.getPlayer(java.util.UUID.fromString(k.owner)); } catch (IllegalArgumentException e) { o = null; }
        if (o == null) return;
        for (Player q : Travel.party(o)) Log.send(q, Component.text(msg, NamedTextColor.GOLD));
        if (!Travel.party(o).contains(o)) Log.send(o, Component.text(msg, NamedTextColor.GOLD));
    }

    /** The players of a quest's owner's party on line (himself among them). */
    static List<Player> partyOf(Kept k) {
        if (shared(k)) return ShelterAi.voters();
        List<Player> l = new ArrayList<>();
        Player o;
        try { o = Bukkit.getPlayer(java.util.UUID.fromString(k.owner)); } catch (IllegalArgumentException e) { o = null; }
        if (o == null) return l;
        l.add(o);
        for (Player q : Travel.party(o)) if (!l.contains(q)) l.add(q);
        return l;
    }

    /** A stage's or a quest's XP, the same to each of the party on line (the GM's "A quest or any XP", given by the game). */
    static void awardParty(Kept k, long xp, String why) {
        if (xp <= 0 || Menus.pl == null || Menus.pl.roster == null) return;
        for (Player q : partyOf(k)) Menus.pl.roster.award(q, xp, why);
    }

    /**
     * A GENERIC SKILL CHECK at any time (Marek 12-05: *"there should be the option to make generic skill check any time, if players
     * choose to diverge the quest or start something unexpected"*): the GM names what is tried, by whom, the skill and how hard; a
     * comparison, no roll; its line in the journal; passed, the check's XP.
     */
    static String genericCheck(Kept k, Player who, Character c, String skill, int need, String what) {
        if (what == null || what.isBlank()) return "! what is tried?";
        double sk = c.skill(skill) + Laurels.quest(c, k.session);
        boolean ok = sk >= need;
        String line = c.name + " tried " + what.trim() + " (" + skill + " " + Math.round(sk) + " against " + need + "): " + (ok ? "it worked." : "it did not.");
        k.log.add(dayTag() + line);
        save();
        tellParty(k, "Quest '" + def(k).name + "': " + line);
        if (ok && Menus.pl != null && Menus.pl.roster != null) Menus.pl.roster.award(who, Rules.checkXp(need, false), "a check (" + skill + " " + need + ")");
        return line;
    }

    static void checkForm(FalloutakPlugin pl, Player gm, Kept k) {
        List<String> who = partyOf(k).stream().map(Player::getName).toList();
        if (who.isEmpty()) { say(gm, "! nobody of the party on line"); return; }
        List<String> skills = Rules.SKILLS.stream().map(Rules.Skill::name).filter(n -> !n.equals("Occultism")).toList();
        Menus.ask(gm, "A skill check: " + def(k).name, "What they try, who, the skill and how hard (a comparison, no roll; passed: the check's XP).",
                List.of(Ui.In.choice("who", "Who", who), Ui.In.choice("skill", "The skill", skills),
                        Ui.In.numberRange("need", Component.text("How hard (the skill needed)"), 0, 150).step(5f).initial(50f).width(300).build(),
                        Ui.In.text("what", Component.text("What they try")).initial("").maxLength(120).build()),
                Menus.form("Check it", "into their journal", (v, x) -> {
                    Player p = Bukkit.getPlayerExact(v.getText("who"));
                    if (p == null) { say(x, "! " + v.getText("who") + " is not on line"); return; }
                    say(x, genericCheck(k, p, pl.character(p), v.getText("skill"), Math.round(v.getFloat("need")), v.getText("what")));
                    page(pl, x, k);
                }), x -> page(pl, x, k));
    }

    /** A player asks to try something the quest does not list: the GM is told, he decides how hard. */
    static void tryForm(FalloutakPlugin pl, Player p, Kept k) {
        List<String> skills = Rules.SKILLS.stream().map(Rules.Skill::name).filter(n -> !n.equals("Occultism")).toList();
        Menus.ask(p, "Try something else", "Say what you try and with which skill: the GM decides how hard it is.",
                List.of(Ui.In.choice("skill", "The skill", skills), Ui.In.text("what", Component.text("What you try")).initial("").maxLength(120).build()),
                Menus.form("Ask the GM", "he sets how hard", (v, x) -> {
                    String what = v.getText("what").trim();
                    if (what.isEmpty()) { say(x, "! say what you try"); return; }
                    String sk = v.getText("skill");
                    tellGm("quest '" + def(k).name + "': " + x.getName() + " wants to try " + what + " (" + sk + " " + Math.round(pl.character(x).skill(sk))
                            + "): his journal, GM: a skill check");
                    say(x, "The GM decides how hard it is.");
                    page(pl, x, k);
                }), x -> page(pl, x, k));
    }

    /** The quests of a player's party (his own and his comrades'), errands and creatures alike. */
    static List<Kept> ofParty(Player p) {
        java.util.Set<String> ids = new java.util.HashSet<>();
        ids.add(p.getUniqueId().toString());
        for (Player q : Travel.party(p)) ids.add(q.getUniqueId().toString());
        List<Kept> l = new ArrayList<>();
        for (Kept k : kept) if ((ids.contains(k.owner) || shared(k)) && def(k) != null) l.add(k);
        return l;
    }

    // ------------------------------------------------------------------ errands
    /** A giver's errands a player may take: not taken by anyone now, nor done. */
    static List<Def> errands(String giver) {
        List<Def> l = new ArrayList<>();
        for (Def d : defs.values()) if (errand(d) && d.giver.equals(giver) && !live(d.key)) l.add(d);
        return l;
    }

    /** He takes an errand: it is his from its first stage (one taker at a time on the server). */
    static Kept take(Player p, Character c, Def d) {
        Kept k = new Kept();
        k.quest = d.key;
        k.owner = p.getUniqueId().toString();
        k.ownerName = p.getName();
        k.kept = true;
        k.health = 100;
        k.day = k.since = c.day();
        if (shared(d) && Menus.pl != null) {
            List<Population.Group> ours = ShelterPeople.groups(Menus.pl);
            k.group = ours.isEmpty() ? "one of the groups" : ours.get(Menus.pl.rnd.nextInt(ours.size())).name;
        }
        k.log.add("day " + c.day() + ": " + (!d.starts.isEmpty() ? d.starts
                : (d.giver.isEmpty() ? "" : cap(Reputation.name(d.giver)) + " asked you: ") + d.name + "."));
        if (d.giver.equals(Gang.KEY)) Gang.met(c.day());
        kept.add(k);
        List<Speech.Line> words = new ArrayList<>();
        for (Stage s : open(k, d)) words.addAll(Speech.keep(k, s.name, s.speech));
        save();
        Speech.aloud(k, words, () -> { });
        tellGm("hidden quest '" + d.name + "': " + c.name + " has it");
        return k;
    }

    /** Whether the player is with the quest's giver now: met on the world map, or among the cellar gang's people below Jihlava. */
    static boolean withGiver(Player p, Def d) {
        if (d.giver.isEmpty()) return true;
        for (Travel.Met m : Travel.scene) if (m.e.kind().key().equals(d.giver)) return true;
        Gang g = Menus.pl == null ? null : Menus.pl.gang;
        if (g != null && d.giver.equals(Gang.KEY) && g.worlds.contains(p.getWorld().getName())) {
            org.bukkit.Location l = p.getLocation();
            for (List<Gang.Spot> part : List.of(g.gates, g.people))
                for (Gang.Spot s : part)
                    if (Math.hypot(l.getX() - s.x() - 0.5, l.getZ() - s.z() - 0.5) <= Gang.NEAR && Math.abs(l.getY() - s.y()) <= 8) return true;
        }
        return false;
    }

    static String dkey(Kept k, Way w) {
        Stage o = Affairs.is(def(k)) ? of(k, w) : null;
        if (o != null) return o.id + ":" + o.ways.indexOf(w);
        Stage s = def(k).stages.get(Math.min(k.stage, def(k).stages.size() - 1));
        return k.stage + ":" + s.ways.indexOf(w);
    }

    static int deliveredOf(Kept k, Way w) { return k.delivered.getOrDefault(dkey(k, w), 0); }

    /** What a "give" way takes: carried items of its name or its type. */
    static boolean gives(Way w, String id) {
        String[] t = Items.thing(id);
        if (t == null || w.tierMost > 0 && Integer.parseInt(t[1]) > w.tierMost) return false;
        return !w.give.isEmpty() ? w.give.equals(t[3]) : !w.giveType.isEmpty() && w.giveType.equals(t[0]);
    }

    static int countGiven(Player p, Way w) {
        int n = 0;
        for (var e : Items.carried(p).entrySet()) if (gives(w, e.getKey())) n += e.getValue();
        return n;
    }

    /** "Hand over" (Marek 12-04 (11): *"some way for them to give the medicine/vaccines (I think best would be to resolve this as part of
     *  trade run) and add how to track these things"*): in person, with the giver (the party's trip to them); what he carries of it, up to
     *  what is still owed; the count kept; all of it delivered, the stage done. */
    static String give(Player p, Kept k, Way w) {
        Def d = def(k);
        if (!delivers(w)) return "! not a delivery";
        Stage s = of(k, w);
        if (s == null) return "! not this stage's";
        int day = Menus.pl == null ? k.day : Menus.pl.character(p).day();
        if (w.atHome) { if (!atHome(k)) return "! at " + homeText(k); }
        else if (w.with.isEmpty() ? !withGiver(p, d) : !Affairs.with(w.with)) return "! hand it over to " + Reputation.name(w.with.isEmpty() ? d.giver : w.with) + " in person: where they are";
        int owed = Math.min(w.count - deliveredOf(k, w), left(k, w, day)), has = countGiven(p, w);
        if (owed <= 0) return "! it has eaten its fill today (" + w.aDay + " a day)";
        if (has <= 0) return "! you carry no " + what(w) + " (" + deliveredOf(k, w) + " of " + w.count + " delivered)";
        int n = Battle.removeIds(p, id -> gives(w, id), Math.min(owed, has));
        int now = deliveredOf(k, w) + n;
        k.delivered.put(dkey(k, w), now);
        if (w.aDay > 0) {
            k.lately.put(dkey(k, w), new int[]{day, w.aDay - left(k, w, day) + n});
            k.log.add(dayTag() + "It ate " + n + " " + what(w) + " (" + now + " of " + w.count + ")" + sizeText(k, d) + ".");
            save();
            return now < w.count ? "It takes " + n + " " + what(w) + ": " + now + " of " + w.count + sizeText(k, d) + "." : stageDone(k, d, s, w, "feeding it " + w.count + " " + what(w));
        }
        k.log.add(dayTag() + "You delivered " + n + " " + what(w) + " (" + now + " of " + w.count + ").");
        save();
        if (now < w.count) return "You hand over " + n + " " + what(w) + ": " + now + " of " + w.count + " delivered.";
        return stageDone(k, d, s, w, "delivering " + w.count + " " + what(w));
    }

    /** A fight ended (12-04 (11)): a fight step against one of its kinds, won, is done for the party's quests. */
    static void onFight(List<Player> party, List<String> kinds, boolean won) {
        if (!won) return;
        Set<Kept> all = new LinkedHashSet<>();
        for (Player p : party) all.addAll(of(p));
            for (Kept k : all) {
                Def d = def(k);
                for (Stage s : open(k, d)) for (Way w : s.ways)
                    if (w.kind.equals("fight") && kinds.contains(w.foe) || w.kind.equals("hunt") && kinds.contains("quest:" + w.foe) && foes.get(w.foe) != null && foes.get(w.foe).core() == null) { stageDone(k, d, s, w, "the fight won"); break; }   // TODO 94: a hunt that ends as any fight
                if (k.passed.containsKey(Drift.MARK)) gap(k);
            }
    }

    /** The party has learnt this kind's ways in a quest: seen in time whenever met, and its trail told from any other. */
    static boolean knows(String kind) {
        for (Kept k : kept) {
            Def d = def(k);
            if (Affairs.is(d)) { for (Stage s : d.stages) if (Affairs.passed(k, s.id) && kind.equals(s.knows)) return true; }
            else if (d != null) for (int i = 0; i < Math.min(k.stage, d.stages.size()); i++) if (kind.equals(d.stages.get(i).knows)) return true;
        }
        return false;
    }

    /** The kinds the party's quests ask to track down now (the 231st). */
    static java.util.Set<String> tracked(Player p) {
        java.util.Set<String> l = new java.util.HashSet<>();
        for (Kept k : of(p)) {
            Def d = def(k);
            for (Stage s : open(k, d)) for (Way w : s.ways) if (w.kind.equals("track")) l.add(w.foe);
        }
        return l;
    }

    /** The party followed a trail of this kind to its end: a track step of its quests is done; what the journal says, "" when none asked. */
    static String onTrack(Player p, String kind) {
        List<String> said = new ArrayList<>();
        for (Kept k : new ArrayList<>(of(p))) {
            Def d = def(k);
            for (Stage s : open(k, d)) for (Way w : s.ways) if (w.kind.equals("track") && w.foe.equals(kind)) { said.add(stageDone(k, d, s, w, "the trail followed to its end")); break; }
        }
        return String.join("\n", said);
    }

    /** Each second: a visit step done where the player stands at its place. */
    static void second(Player p) {
        for (Kept k : new ArrayList<>(of(p))) {
            Def d = def(k);
            for (Stage s : open(k, d)) for (Way w : s.ways) {
                if (w.kind.equals("research") && w.card != null && Menus.pl != null && Menus.pl.production != null) {   // TODO 94: the creature itself is what shows how: studied whole, as any find (08 §2)
                    Research.own(w.card);
                    Research.Project r = Research.project(Menus.pl.production, w.card);
                    if (r.status.isEmpty() && r.find <= 0) r.find = STUDIED;
                    if (Research.done(Menus.pl.production, w.card)) { stageDone(k, d, s, w, "research"); break; }
                }
                if (!w.kind.equals("visit") || !p.getWorld().getName().equals(w.world)) continue;
                org.bukkit.Location l = p.getLocation();
                if (Math.hypot(l.getX() - w.x - 0.5, l.getZ() - w.z - 0.5) <= w.r && Math.abs(l.getY() - w.y) <= Math.max(4, w.r)) {
                    stageDone(k, d, s, w, "the place reached");
                    break;
                }
            }
        }
    }

    static String what(Way w) { return !w.give.isEmpty() ? w.give : w.giveType + (w.tierMost > 0 ? " I-" + Rules.roman(w.tierMost) : "") + " (any)"; }

    // ------------------------------------------------------------------ the care, day by day
    /**
     * Judges every day that has fully passed since the last time, up to yesterday (today is still the keeper's to tend): a day fed and in
     * clean water +rise (to 100), else −fall for each lack; a care stage counts its days of care. At 0 it dies (it leaves the list).
     * Returns what happened, or an empty list.
     */
    static List<String> catchUp(Kept k, int today) {
        List<String> news = new ArrayList<>();
        Def d = def(k);
        if (d == null || !k.kept || errand(d)) return news;
        if (grown(k, d)) {   // TODO 94: it feeds itself, and mends
            if (today - 1 > k.day) { k.health = Math.min(100, k.health + d.care.rise * (today - 1 - k.day)); k.day = today - 1; save(); }
            return news;
        }
        int hungry = 0, foul = 0;
        for (int day = k.day + 1; day <= today - 1; day++) {
            boolean fed = k.fedUntil >= day, clean = k.cleanUntil >= day;
            if (!fed) hungry++;
            if (!clean) foul++;
            if (fed && clean) {
                k.health = Math.min(100, k.health + d.care.rise);
                if (careWay(k, d) != null) k.careDays++;
            } else k.health -= d.care.fall * ((fed ? 0 : 1) + (clean ? 0 : 1));
            if (k.health <= 0) {
                k.health = 0;
                k.day = day;
                kept.remove(k);
                k.log.add("day " + day + ": died");
                tellGm("hidden quest '" + d.name + "': " + k.ownerName + "'s " + called(k) + " DIED (day " + day + ", stage " + k.stage + ")");
                news.add(cap(called(k)) + " died on day " + day + (hungry > 0 ? ", hungry" : "") + (foul > 0 ? (hungry > 0 ? " and" : ",") + " in foul water" : "") + ".");
                save();
                return news;
            }
        }
        if (today - 1 > k.day) k.day = today - 1;
        if (hungry > 0) news.add(cap(called(k)) + " went hungry " + hungry + (hungry == 1 ? " day" : " days") + ".");
        if (foul > 0) news.add("Its water was foul " + foul + (foul == 1 ? " day" : " days") + ".");
        String s = careDone(k, d);
        if (s != null) news.add(s);
        save();
        return news;
    }

    private static String cap(String s) { return s.isEmpty() ? s : s.substring(0, 1).toUpperCase(Locale.ROOT) + s.substring(1); }

    /** The care way of the step that stands open, if it has one. */
    static Way careWay(Kept k, Def d) {
        for (Stage s : open(k, d)) for (Way w : s.ways) if (w.kind.equals("care")) return w;
        return null;
    }

    /** A care stage is done after its days of care with its health at least well. */
    static String careDone(Kept k, Def d) {
        Way w = careWay(k, d);
        if (w == null || k.careDays < w.days || k.health < w.well) return null;
        return stageDone(k, d, of(k, w), w, "its care");
    }

    // ------------------------------------------------------------------ TODO 94: a creature that outgrows its tub
    /** What the creature itself is worth to a card that studies it: a working item of the kind studied whole (08 §2). */
    static final double STUDIED = 30;
    /** What its tormentor takes of its health in a round nobody draws it off. */
    static final double HARRY = 10;

    /** It looks after itself: the step it waited for is passed. */
    static boolean grown(Kept k, Def d) { return d != null && !d.care.until.isEmpty() && Affairs.passed(k, d.care.until); }

    /** The cards its open and passed steps brought (a restart finds their work in the buildings again). */
    static void cards(Kept k) {
        Def d = def(k);
        if (d == null) return;
        List<Stage> open = open(k, d);
        for (Stage s : d.stages) if (open.contains(s) || Affairs.passed(k, s.id)) for (Way w : s.ways) if (w.card != null) Research.own(w.card);
    }

    static boolean atHome(Kept k) { return Waters.at(Travel.map, k.home, Travel.pi, Travel.pj); }
    static String homeText(Kept k) { return k.home == null ? "its water" : Waters.name(Travel.map, k.home[0], k.home[1]); }

    /** Where, and when again, a way can be taken; "" here and now. */
    static String where(Kept k, Character c, Way w) {
        if (w.deep && !Waters.here()) return "by deep water: a lake of " + Txt.f(Waters.DEEP_KM2) + " km² and more (the nearest is " + Waters.nearest() + ")";
        if (w.atHome && !atHome(k)) return "at " + homeText(k);
        int[] l = w.apart > 0 ? k.lately.get(dkey(k, w)) : null;
        int left = l == null ? 0 : l[0] + w.apart - c.day();
        return left <= 0 ? "" : "again in " + left + (left == 1 ? " day" : " days");
    }

    /** What it still takes today. */
    static int left(Kept k, Way w, int day) {
        int[] l = k.lately.get(dkey(k, w));
        return w.aDay <= 0 ? Integer.MAX_VALUE : l == null || l[0] != day ? w.aDay : Math.max(0, w.aDay - l[1]);
    }

    /** One of several times: what happened; "" when it was the last. */
    static String once(Kept k, Way w, int day) {
        int n = deliveredOf(k, w) + 1;
        k.delivered.put(dkey(k, w), n);
        k.lately.put(dkey(k, w), new int[]{day, 1});
        String said = n <= w.each.size() ? w.each.get(n - 1) : "";
        if (!said.isEmpty()) k.log.add(dayTag() + said);
        save();
        return n >= w.times ? "" : said + " (" + n + " of " + w.times + (w.apart > 0 ? "; again in " + w.apart + " days" : "") + ")";
    }

    static String times(Kept k, Way w) { return w.times > 1 ? " (" + deliveredOf(k, w) + " of " + w.times + ")" : ""; }

    /** How long it is, m: its mass by what it has eaten, so its length by the cube root; 0: not told. */
    static double length(Kept k, Def d) {
        Care c = d.care;
        if (c.full <= 0 || over(k, d)) return c.full;
        double f = 0;
        for (Stage s : d.stages) for (Way w : s.ways) if (w.aDay > 0) f = Affairs.passed(k, s.id) ? 1 : Math.min(1, k.delivered.getOrDefault(s.id + ":" + s.ways.indexOf(w), 0) / (double) w.count);
        return Math.cbrt(Math.pow(c.small, 3) + f * (Math.pow(c.grown, 3) - Math.pow(c.small, 3)));
    }

    static String sizeText(Kept k, Def d) { double l = length(k, d); return l <= 0 ? "" : ", about " + Txt.f(Math.round(l * 10) / 10.0) + " m long"; }

    /** What torments it leaves the party alone and goes for it; what happened, or null: nobody of ours is there. */
    static String harried(String foe) {
        for (Kept k : new ArrayList<>(kept)) {
            Def d = def(k);
            if (d == null || errand(d)) continue;
            for (Stage s : open(k, d)) for (Way w : s.ways) {
                if (!w.kind.equals("hunt") || !w.foe.equals(foe)) continue;
                k.health = Math.max(0, k.health - HARRY);
                String it = foes.get(foe).name();
                if (k.health <= 0) { kept.remove(k); tellGm("hidden quest '" + d.name + "': " + k.ownerName + "'s " + called(k) + " was KILLED by " + it); }
                save();
                return it + " has had enough of waiting and turns on " + called(k) + (k.health <= 0 ? ". There is a swirl, and then nothing. " + cap(called(k)) + " is dead." : " (its health " + Math.round(k.health) + " %). Step to the edge and it comes for you instead.");
            }
        }
        return null;
    }

    /** The end of it: who the creature has become is theirs, and lives where it was brought. */
    private static void theirs(Kept k, Def d) {
        if (d.end.beast == null || Menus.pl == null || Menus.pl.production == null) return;
        Production p = Menus.pl.production;
        Training.Kind kind = Training.own(d.end.beast);
        Production.Beast b = kind.water() ? Training.add(p, kind) : Training.give(p, Menus.pl.base, kind, List.of());
        b.name = d.end.beast.name;
        if (kind.water()) { b.home = k.home; for (Training.Task t : kind.can()) b.tasks.add(t.name()); }
        p.save();
    }

    /** Those nobody keeps ({@link Wild}): the kind known to the map, and its lairs once the years are there. */
    static void wild(WorldMap m) {
        if (m == null) return;
        for (Def d : defs.values()) {
            if (d.wild == null || !foes.containsKey(d.wild.foe) || Travel.years() < d.wild.years) continue;
            String key = "quest:" + d.wild.foe;
            m.kinds.put(key, new WorldMap.Kind(key, d.wild.name, d.wild.day, d.wild.night, 1, d.wild.season, "sight", 1, d.wild.km, foes.get(d.wild.foe).hp(), 1, d.wild.sneak, 1, 0, 100));
            List<int[]> at = new ArrayList<>();
            if (!wild.contains(d.key)) {
                List<int[]> all = Waters.all(m);
                java.util.Collections.shuffle(all, new Random(m.seed * 31 + 94));
                at.addAll(all.subList(0, Math.min(all.size(), Math.max(2, (int) Math.round(all.size() * d.wild.share)))));
                wild.add(d.key);
            }
            for (String s : new ArrayList<>(released)) {
                String[] x = s.split(":");
                if (!x[0].equals(d.key)) continue;
                released.remove(s);
                int[] n = Waters.nearest(m, Integer.parseInt(x[1]) + 0.5, Integer.parseInt(x[2]) + 0.5);
                if (n != null) at.add(n);
            }
            for (int[] x : at) {
                WorldMap.Src l = new WorldMap.Src(key, d.wild.foe, "", "quest", x[0], x[1], 0, 1, 1, d.wild.km, true, true);
                l.boss = true;
                m.lairs.add(l);
            }
            if (!at.isEmpty()) { save(); if (Travel.tick != null && Travel.tickFile != null) Travel.tick.save(Travel.tickFile); tellGm("hidden quest '" + d.name + "': " + d.wild.name + " in " + at.size() + " lakes now"); }
        }
    }

    /** A chest with these things beside the quest's owner. */
    static void chest(Kept k, Def d, List<String> things) {
        Player o = null;
        try { o = Bukkit.getPlayer(java.util.UUID.fromString(k.owner)); } catch (IllegalArgumentException ignored) { }
        if (o != null && Menus.pl != null && Menus.pl.chests != null) {
            Location at = Menus.pl.chests.place(o.getLocation(), "cache", d.level > 0 ? Math.min(4, d.level) : 2, k.ownerName, things);
            tellGm("the quest '" + d.name + "': its chest at " + at.getBlockX() + " " + at.getBlockY() + " " + at.getBlockZ());
        } else tellGm("the quest '" + d.name + "': its chest waits for " + k.ownerName + " (offline): " + String.join(", ", things));
    }

    /** The quests an achievement's use begins (255). */
    static void called(Player p, Character c, String achievement) { for (Def d : List.copyOf(defs.values())) if (d.call.equals(achievement) && !live(d.key)) take(p, c, d); }

    static String stageDone(Kept k, Def d, String how) { return stageDone(k, d, Affairs.is(d) ? open(k, d).get(0) : d.stages.get(k.stage), null, how); }

    /** What waits for them now; nothing while the next step only comes with the days. */
    static String now(List<Stage> open) { return open.isEmpty() ? "" : "What now: " + String.join(", ", open.stream().map(x -> x.name).toList()) + "."; }

    static String stageDone(Kept k, Def d, Stage s, Way w, String how) {
        List<Stage> before = open(k, d);
        boolean ill = w != null && (w.closes || w == s.late);   // over, but not as they wished: what came of it is told instead
        String done = ill ? w.says : s.done;
        if (!ill) k.log.add(dayTag() + done);
        if (shared(d) && Menus.pl != null) ShelterStory.write(Menus.pl, ShelterStory.INSIDE, done);
        if (Affairs.is(d)) { Affairs.pass(k, d, s, w, how); k.stage = Affairs.count(k, d); }
        else k.stage++;
        k.careDays = 0;
        tellGm("hidden quest '" + d.name + "': " + k.ownerName + " passed stage " + k.stage + "/" + d.stages.size() + " (" + s.name + ") by " + how);
        String next = over(k, d) ? d.end.text : Affairs.is(d) ? now(open(k, d)) : "Next: " + d.stages.get(k.stage).text;
        awardParty(k, xpOf(d, s), "the quest '" + d.name + "': " + s.name);
        locks(d, s.locks, s.opens);                                        // 12-07 (3): what the stage locks or opens
        if (s.chest != null && !s.chest.isEmpty()) chest(k, d, s.chest);   // TODO 106/110: a cache's chest where he found it
        if (k.stage >= d.stages.size()) { locks(d, d.end.locks, d.end.opens); for (Pair q : d.end.pairs) Diplomacy.relate(q.a, q.b, q.by, "the quest '" + d.name + "' done", "the game"); }
        if (k.stage >= d.stages.size()) awardParty(k, xpOf(d, d.end), "the quest '" + d.name + "' done");
        if (k.stage >= d.stages.size()) theirs(k, d);   // TODO 94
        cards(k);
        if (k.stage >= d.stages.size())     // done: the reputation it brings (12-04 (11): *"Trust - that is just reputation."*)
            for (var r : d.reward.entrySet()) {
                Reputation.change(r.getKey(), r.getValue(), "the quest '" + d.name + "' done", "the game");
                k.log.add(dayTag() + cap(Reputation.name(r.getKey())) + (r.getValue() >= 0 ? " think better of you." : " think worse of you."));
            }
        List<Speech.Line> words = new ArrayList<>(w == null ? List.of() : w.speech);
        if (!ill) words.addAll(s.answer);
        if (over(k, d)) words.addAll(d.end.speech);
        words = Speech.keep(k, s.name + ": the answer", words);
        k.fresh = words.isEmpty() ? null : k.heard.get(k.heard.size() - 1);
        for (Stage n : open(k, d)) if (!before.contains(n)) Speech.keep(k, n.name, n.speech);   // what opens now waits in the journal
        Speech.aloud(k, words, () -> tellParty(k, ("Quest '" + d.name + "': " + done + " " + next).trim()));
        Affairs.terms(k);
        save();
        Drift.shape();
        return done;
    }

    /** Feeds it one of {@code food}: its days ahead, at most {@code fedAhead} days from today (more would foul its water). */
    static String feed(Player p, Kept k, String food, int today) {
        Def d = def(k);
        Integer days = d.care.feeds.get(food);
        if (days == null) return "! it does not eat " + food;
        int max = today + d.care.fedAhead - 1;
        int from = Math.max(k.fedUntil, today - 1);
        if (from >= max) return "! it has food for " + (k.fedUntil - today + 1) + " days; more would foul its water";
        if (takeNamed(p, food, 1) < 1) return "! you carry no " + food;
        k.fedUntil = Math.min(max, from + days);
        save();
        return "Fed " + food + ": it has food till day " + k.fedUntil + ".";
    }

    /** Changes its water: free where the party stands by water, else {@code tub} litres of the waters it takes from the keeper. */
    static String water(Player p, Kept k, int today, boolean byWater) {
        Def d = def(k);
        String how = "from the water here";
        if (!byWater) {
            if (carriedWater(p, d) < d.care.tub) return "! its tub takes " + d.care.tub + " l (" + String.join(", ", d.care.waters) + "): you carry "
                    + carriedWater(p, d);
            int left = d.care.tub;
            for (String w : d.care.waters) if (left > 0) left -= takeNamed(p, w, left);
            how = d.care.tub + " l of your water";
        }
        k.cleanUntil = today + d.care.cleanDays - 1;
        save();
        return "Its water changed (" + how + "): clean till day " + k.cleanUntil + ".";
    }

    static int carriedWater(Player p, Def d) {
        int n = 0;
        for (String w : d.care.waters) n += countNamed(p, w);
        return n;
    }

    /** The party stands by water (the world map's water round its place), or no map is loaded (a test place, the GM's call). */
    static boolean byWater() {
        WorldMap m = Travel.map;
        if (m == null || Double.isNaN(Travel.pi)) return false;
        int[] c = Travel.cell(Travel.pi, Travel.pj);
        return Forage.grounds(m, c[0], c[1]).getOrDefault("water", 0.0) > 0;
    }

    // ------------------------------------------------------------------ the ways
    /** A way's need: a check's own, taming's by the creature's strength. */
    static int need(Def d, Way w) { return !w.kind.equals("tame") ? w.need : w.foe.isEmpty() ? Rules.tameNeed(xp(d)) : Taming.need(w.foe); }

    /** A quest's own creature that a way of it tames: in a fight it can be tamed too ({@link Taming#tamable}). */
    static boolean tames(String foe) {
        if (!foes.containsKey(foe)) return false;
        for (Def d : defs.values()) for (Stage s : d.stages) for (Way w : s.ways) if (w.kind.equals("tame") && w.foe.equals(foe)) return true;
        return false;
    }

    // ------------------------------------------------------------------ a way's check (02 §3: sure at its need, below it a roll)
    private static String triedKey(Kept k, Way w, Character c) { Stage s = of(k, w); return (s == null ? "" : s.id + s.name + ":" + s.ways.indexOf(w)) + ":" + c.name; }

    /** Why this one does not try it again yet: he failed at it less than a week ago; "" when he may. */
    static String tired(Kept k, Way w, Character c) {
        int left = k.tried.getOrDefault(triedKey(k, w, c), Integer.MIN_VALUE / 2) - c.day();
        return w.skill.isEmpty() || left <= 0 ? "" : "you tried: again in " + left + (left == 1 ? " day" : " days") + ", or another of you";
    }

    /** He tries: "" when it is done, else "! ...": the same one may try it again in a week. */
    static String tried(Kept k, Way w, Character c, double need) {
        if (w.skill.isEmpty()) return "";
        Try.Roll r = Try.at(c, skill(c, w), need);
        if (r.ok()) return "";
        k.tried.put(triedKey(k, w, c), c.day() + Try.WEEK);
        k.log.add(dayTag() + c.name + " tried and failed: " + (w.button.isEmpty() ? w.text : w.button) + ".");
        String more = "";
        if (w.fail != null) {
            Def d = def(k);
            Stage s = of(k, w);
            if (w.fail.closes) return "! it did not work" + r.text(w.skill) + ". " + stageDone(k, d, s, w.fail, "it went wrong: " + w.button);
            Affairs.bring(k, d, w.fail, "it went wrong: " + w.button);
            List<Speech.Line> words = Speech.keep(k, s.name + ": it went wrong", w.fail.speech);
            if (!words.isEmpty()) k.fresh = k.heard.get(k.heard.size() - 1);
            Speech.aloud(k, words, () -> { if (!w.fail.says.isEmpty()) tellParty(k, "Quest '" + d.name + "': " + w.fail.says); });
            more = w.fail.says.isEmpty() ? "" : " " + w.fail.says;
        }
        Affairs.terms(k);
        save();
        return "! it did not work" + r.text(w.skill) + "." + more + " You may try again in a week, another of you at once";
    }

    /** What the button says of its check. */
    static String odds(Character c, Way w, double need) { return w.skill.isEmpty() ? "" : " (your " + w.skill + " " + Math.round(skill(c, w)) + ": " + Try.odds(skill(c, w), need) + (Rules.sure(Rules.criticalChance(skill(c, w), need)) ? "" : "; failed, you wait a week") + ")"; }

    /** A check or taming tried by {@code c}. Returns the stage's done text, or a refusal ("!"). */
    static String attempt(Kept k, Way w, Character c) {
        Def d = def(k);
        if (!w.kind.equals("check") && !w.kind.equals("tame")) return "! not a check";
        Stage s = of(k, w);
        if (s == null) return "! not this stage's";
        int need = need(d, w);
        double sk = c.skill(w.skill);
        String no = tired(k, w, c);
        if (!no.isEmpty()) return "! " + no;
        String light = "";
        if (shines(w)) {   // TODO 267: whether he finds it or not
            String news = Core.beside(c, w.hours, w.rads);
            light = news == null ? "" : " " + news;
            if (c.dead) { k.log.add(dayTag() + c.name + " stayed too long."); save(); return "! too long." + light; }
        }
        no = tried(k, w, c, need);
        if (!no.isEmpty()) return no + (w.kind.equals("tame") ? "; it shies away from you" : "") + light;
        return stageDone(k, d, s, w, w.kind + " (" + w.skill + " " + Math.round(sk) + " against " + need + ")") + light;
    }

    /** Something beside it still shines. */
    static boolean shines(Way w) { return w.hours > 0 && w.rads > 0 && (w.lit.isEmpty() || !Affairs.ended(w.lit)); }

    /** ... its price, for the button. */
    static String shine(Character c, Way w) { return shines(w) ? (w.text.isEmpty() ? "" : "; ") + Txt.f(w.hours) + " h beside what shines, each try: " + Affairs.price(c, w, w.hours) : ""; }

    static String label(Def d, Way w) {
        return switch (w.kind) {
            case "check" -> (w.button.isEmpty() ? "Look closely" : w.button) + " (" + w.skill + " " + w.need + ")";
            case "tame" -> (w.button.isEmpty() ? "Tame it" : w.button) + " (" + w.skill + " " + need(d, w) + ", by its strength)";
            case "care" -> "care: " + w.days + " days fed and in clean water, then well (health " + Math.round(w.well) + " %)";
            case "give", "deliver" -> (w.button.isEmpty() ? "Hand over" : w.button) + " (" + w.count + " " + what(w) + ")";
            case "fight" -> (w.text.isEmpty() ? "a fight" : w.text) + (w.foe.isEmpty() ? "" : " (done when it is won)");
            case "visit" -> w.text.isEmpty() ? "go there" : w.text;
            case "research" -> (w.text.isEmpty() ? "research it" : w.text) + (w.card == null ? "" : ": the card *" + w.card.name + "* in a Laboratory " + Rules.roman(w.card.lab) + study(w));
            case "track" -> (w.text.isEmpty() ? "track it down" : w.text) + " (Travel, Look for tracks: near where it lives)";
            default -> w.text.isEmpty() ? w.kind : w.text;
        };
    }

    /** How far a "research" way's card has come. */
    private static String study(Way w) { return Menus.pl == null || Menus.pl.production == null || !Research.CARDS.containsKey(w.card.id) ? "" : ", " + Math.round(Research.progress(Menus.pl.production, w.card)) + " %"; }

    // ------------------------------------------------------------------ the pages
    /** The Actions menu's buttons: one for each creature the player found. */
    static List<Ui.Btn> buttons(FalloutakPlugin pl, Player p) {
        List<Ui.Btn> b = new ArrayList<>();
        Character c = pl.character(p);
        for (Kept k : ofParty(p)) {       // the party's quests: the journal (12-04 (11))
            if (!errand(def(k))) continue;
            Def d = def(k);
            b.add(btn("Quest: " + cap(called(k)) + (over(k, d) ? " (done)" : Affairs.is(d) ? " (" + k.stage + " of " + d.stages.size() + " settled)" : " (" + d.stages.get(k.stage).name + ")"),
                    "the journal: what has happened, what you can do now", x -> page(pl, x, k)));
        }
        for (Kept k : of(p)) {
            if (errand(def(k))) continue;
            if (k.kept) catchUp(k, c.day());
            if (!kept.contains(k)) continue;
            boolean grown = grown(k, def(k)), lacks = k.kept && !grown && (k.fedUntil < c.day() || k.cleanUntil < c.day());
            String tag = !k.kept ? ": keep it or let it go" : grown ? sizeText(k, def(k)) : " (health " + Math.round(k.health) + " %" + (k.fedUntil < c.day() ? ", hungry" : "")
                    + (k.cleanUntil < c.day() ? ", foul water" : "") + ")";
            b.add(btn((lacks ? "! " : "") + cap(called(k)) + tag, "what you found: its care and what it needs",
                    x -> page(pl, x, k)));
        }
        return b;
    }

    static void page(FalloutakPlugin pl, Player p, Kept k) {
        Def d = def(k);
        Character c = pl.character(p);
        int today = c.day();
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        if (d == null || !kept.contains(k)) { Menus.actions(p); return; }
        if (errand(d)) { errandPage(pl, p, k); return; }
        if (!k.kept) {
            lines.add(line(cap(d.find.text), NamedTextColor.WHITE));
            b.add(btn("Keep it (a tub of water)", "it is weak: feed it and keep its water clean every few days", x -> { say(x, keep(k)); page(pl, x, k); }));
            b.add(btn("Let it go", "it swims away", x -> { say(x, letGo(k)); Menus.actions(x); }));
            Menus.menu(p, cap(called(k)), lines, b, Menus::actions);
            return;
        }
        for (String s : catchUp(k, today)) lines.add(line(s, NamedTextColor.RED));
        if (!kept.contains(k)) { Menus.menu(p, cap(called(k)), lines, b, Menus::actions); return; }
        lines.add(line(cap(called(k)) + ": health " + Math.round(k.health) + " %" + sizeText(k, d) + "; " + c.timeText(), k.health < 30 ? NamedTextColor.RED : NamedTextColor.WHITE));
        if (grown(k, d)) lines.add(line("It lives in " + homeText(k) + " and feeds itself" + (over(k, d) ? "; fight by its water, and it is there." : "."), NamedTextColor.GREEN));
        else lines.add(line(k.fedUntil >= today ? "Food till day " + k.fedUntil + (k.fedUntil > today ? " (" + (k.fedUntil - today + 1) + " days)" : " (today)")
                : "HUNGRY: it has nothing to eat today", k.fedUntil >= today ? NamedTextColor.GREEN : NamedTextColor.RED));
        if (!grown(k, d)) lines.add(line(k.cleanUntil >= today ? "Its water clean till day " + k.cleanUntil : "ITS WATER IS FOUL: change it", k.cleanUntil >= today ? NamedTextColor.GREEN : NamedTextColor.RED));
        for (int i = 0; i < Math.min(k.stage, d.stages.size()); i++) lines.add(line("✔ " + d.stages.get(i).name + ": " + d.stages.get(i).done, NamedTextColor.DARK_GREEN));
        if (Affairs.is(d)) { Affairs.steps(pl, p, k, d, c, lines, b); if (over(k, d)) lines.add(line(d.end.text, NamedTextColor.GOLD)); }   // TODO 94
        else if (k.stage < d.stages.size()) {
            Stage s = d.stages.get(k.stage);
            lines.add(line(s.name + ": " + s.text, NamedTextColor.GOLD));
            for (Way w : s.ways) {
                lines.add(line(" · " + label(d, w) + (w.kind.equals("care") ? " (so far " + k.careDays + ")" : resolves(w) ? "" : " (the GM's call)"),
                        NamedTextColor.YELLOW));
                if (w.kind.equals("check") || w.kind.equals("tame"))
                    b.add(btn(label(d, w), w.text + shine(c, w) + odds(c, w, need(d, w)), x -> {
                        String r = attempt(k, w, pl.character(x));
                        say(x, r.startsWith("!") ? r : r + " " + pl.roster.award(x, Rules.checkXp(need(d, w), false), d.called + " (a check, " + need(d, w) + ")"));
                        page(pl, x, k);
                    }));
            }
        } else lines.add(line(d.end.text + " (what follows is the GM's)", NamedTextColor.GOLD));
        if (!grown(k, d)) for (var e : d.care.feeds.entrySet()) {
            int n = countNamed(p, e.getKey());
            if (n > 0) b.add(btn("Feed it " + e.getKey() + " (" + n + ")", "food for " + e.getValue() + (e.getValue() == 1 ? " day" : " days")
                    + ", at most " + d.care.fedAhead + " days ahead", x -> { say(x, feed(x, k, e.getKey(), pl.character(x).day())); page(pl, x, k); }));
        }
        boolean here = byWater();
        if (!grown(k, d)) b.add(btn("Change its water" + (here ? " (from the water here)" : " (" + d.care.tub + " l of yours)"), "clean for " + d.care.cleanDays + " days",
                x -> { say(x, water(x, k, pl.character(x).day(), byWater())); page(pl, x, k); }));
        if (Affairs.is(d) && Works.gm(p)) Affairs.gm(pl, k, d, b);
        else if (Works.gm(p) && k.stage < d.stages.size())
            b.add(btn("GM: this stage done", "the GM's call: the stage's ways not built yet, or his ruling", x -> { say(x, stageDone(k, d, "the GM")); page(pl, x, k); }));
        if (!over(k, d)) b.add(btn("Let it go", "it swims away: what it was for ends", x -> letGoAsk(pl, x, k)));
        Menus.menu(p, cap(called(k)), lines, b, Menus::actions);
    }

    /**
     * An errand in the JOURNAL (Marek 12-04 (11): *"some quest system, with notes for players (in what has happened and what they can
     * logically do) + the game (or manualy GM through menu) reacting to resolving parts in the quest"*): what has happened (its lines,
     * the GM's too), what they can do now (the stage and its ways, a button for each the game resolves: a check, a delivery; a fight or a
     * place resolve themselves; the rest the GM's), and the GM's own buttons.
     */
    static void errandPage(FalloutakPlugin pl, Player p, Kept k) {
        Def d = def(k);
        if (Affairs.is(d)) { Affairs.page(pl, p, k); return; }
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        lines.add(line("What has happened:", NamedTextColor.GRAY));
        for (String s : k.log.subList(Math.max(0, k.log.size() - 10), k.log.size())) lines.add(line(" " + s, NamedTextColor.WHITE));
        if (k.stage < d.stages.size()) {
            Stage s = d.stages.get(k.stage);
            lines.add(line("What you can do now (" + s.name + "): " + s.text, NamedTextColor.GOLD));
            for (Way w : s.ways) {
                lines.add(line(" · " + label(d, w) + progress(k, w) + (resolves(w) ? "" : " (the GM's call)"), NamedTextColor.YELLOW));
                wayButton(pl, p, k, w, b);
            }
        } else lines.add(line(d.end.text + " (what follows is the GM's)", NamedTextColor.GOLD));
        if (Works.gm(p)) {
            if (k.stage < d.stages.size())
                b.add(btn("GM: this stage done", "the GM's call: what the game does not resolve, or his ruling", x -> { say(x, stageDone(k, d, "the GM")); Speech.after(pl, x, k); }));
            if (k.stage > 0) b.add(btn("GM: a stage back", "undo the last stage done", x -> { say(x, stageBack(k)); page(pl, x, k); }));
        }
        common(pl, p, k, b);
        Menus.menu(p, cap(called(k)), lines, b, Menus::actions);
    }

    static String progress(Kept k, Way w) { return delivers(w) ? " (" + deliveredOf(k, w) + " of " + w.count + (w.aDay > 0 ? " eaten, at most " + w.aDay + " a day)" : " delivered)") : w.kind.equals("care") ? " (so far " + k.careDays + ")"
            : w.kind.equals("work") ? " (" + deliveredOf(k, w) + " of " + w.count + " runs: Production, Work anywhere in the base, " + Production.nameOf(w.recipe) + ")" : ""; }

    /** The button of a way the game resolves by one: a check, a delivery. */
    static void wayButton(FalloutakPlugin pl, Player p, Kept k, Way w, List<Ui.Btn> b) {
        Def d = def(k);
        if (w.kind.equals("check"))
            b.add(btn(label(d, w), w.text + shine(pl.character(p), w) + odds(pl.character(p), w, need(d, w)), x -> {
                String r = attempt(k, w, pl.character(x));
                say(x, r.startsWith("!") ? r : r + " " + pl.roster.award(x, Rules.checkXp(w.need, false), d.name + " (a check, " + w.need + ")"));
                Speech.after(pl, x, k);
            }));
        if (w.kind.equals("fight") && !w.den.isEmpty())
            b.add(btn(w.button, w.text + "; whoever of you stands near comes along", x -> { String r = Drift.enter(pl, x, k, w); say(x, r); if (r.startsWith("!")) page(pl, x, k); }));
        if (w.kind.equals("walk")) b.add(btn(w.button, w.text + "; whoever of you stands near comes along", x -> { String r = Drift.walk(pl, x, k); say(x, r); if (r.startsWith("!")) page(pl, x, k); }));
        if (delivers(w))
            b.add(btn(label(d, w) + progress(k, w), (w.atHome ? "at " + homeText(k) : "in person, where " + Reputation.name(w.with.isEmpty() ? d.giver : w.with) + " are") + "; you carry " + countGiven(p, w),
                    x -> { say(x, give(x, k, w)); Speech.after(pl, x, k); }));
    }

    /** Every journal's last buttons. */
    static void common(FalloutakPlugin pl, Player p, Kept k, List<Ui.Btn> b) {
        if (Works.gm(p)) {
            b.add(btn("GM: a line in their journal", "what has happened, in your words", x -> noteForm(pl, x, k)));
            b.add(btn("GM: a skill check", "anything they try: who, the skill, how hard (a comparison)", x -> checkForm(pl, x, k)));
        }
        Speech.button(pl, k, b);
        b.add(btn("Try something else (a skill check)", "what you try and with which skill: the GM decides how hard", x -> tryForm(pl, x, k)));
        if (!over(k, def(k)) && !shared(k)) b.add(btn("Give it up", "someone else may take it", x -> { say(x, letGo(k)); Menus.actions(x); }));
    }

    /** The GM undoes the last stage done (its line in the journal stays, marked). */
    static String stageBack(Kept k) {
        if (k.stage <= 0) return "! no stage done";
        k.stage--;
        k.log.add(dayTag() + "(the GM took back: " + def(k).stages.get(k.stage).name + ")");
        save();
        return "Back to the stage '" + def(k).stages.get(k.stage).name + "'.";
    }

    /** The GM's own line in a quest's journal. */
    static String note(Kept k, String text) {
        if (text == null || text.isBlank()) return "! an empty line";
        k.log.add(dayTag() + text.trim());
        save();
        tellParty(k, "Quest '" + def(k).name + "': " + text.trim());
        return "Written in their journal.";
    }

    static void noteForm(FalloutakPlugin pl, Player gm, Kept k) {
        Menus.ask(gm, "A line in their journal: " + def(k).name, "What has happened, as the players will read it.",
                List.of(Ui.In.text("t", Component.text("The line")).initial("").maxLength(200).build()),
                Menus.form("Write it", "into their journal", (v, x) -> { say(x, note(k, v.getText("t"))); page(pl, x, k); }), x -> page(pl, x, k));
    }

    static void letGoAsk(FalloutakPlugin pl, Player p, Kept k) {
        List<Ui.Btn> b = new ArrayList<>();
        b.add(btn("Yes, let it go", "it is gone for good", x -> { say(x, letGo(k)); Menus.actions(x); }));
        b.add(btn("No, keep it", "back", x -> page(pl, x, k)));
        Menus.menu(p, "Let " + called(k) + " go?", List.of(line("It swims away and is gone.", NamedTextColor.WHITE)), b, x -> page(pl, x, k));
    }

    /** The GM's page: the quests the private file holds, the creatures found. */
    static void gmPage(FalloutakPlugin pl, Player p) {
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        if (defs.isEmpty()) lines.add(line("No hidden quests: quests.json (private, the GM's) belongs in the plugin's folder.", NamedTextColor.RED));
        for (Def d : defs.values()) {
            if (errand(d)) {
                lines.add(line(d.name + ": " + d.stages.size() + " stages; " + (d.giver.isEmpty() ? "" : Reputation.name(d.giver) + "'s")
                        + (d.reward.isEmpty() ? "" : "; done: " + d.reward.entrySet().stream().map(e -> Reputation.name(e.getKey()) + " "
                        + (e.getValue() >= 0 ? "+" : "") + e.getValue()).collect(java.util.stream.Collectors.joining(", "))), NamedTextColor.GOLD));
                if (!live(d.key))
                    for (Player q : Bukkit.getOnlinePlayers())
                        b.add(btn("Give '" + d.name + "' to " + q.getName(), "they asked him (you played it): it is in his party's journal",
                                x -> { take(q, pl.character(q), d); say(x, "Given to " + q.getName() + "."); gmPage(pl, x); }));
                continue;
            }
            lines.add(line(d.name + ": " + d.stages.size() + " stages; found as one in " + Math.round(1 / Math.max(1e-9, d.find.share)) + " of a player's "
                    + d.find.catchKey + " (" + d.called + ")", NamedTextColor.GOLD));
            if (!live(d.key)) b.add(btn("Give me " + d.called, "as if you caught it now (to test, or the GM's hand)", x -> {
                Kept k = new Kept();
                Character c = pl.character(x);
                k.quest = d.key; k.owner = x.getUniqueId().toString(); k.ownerName = x.getName(); k.health = d.care.health0;
                k.day = c.day() - 1; k.fedUntil = c.day() - 1; k.cleanUntil = c.day() + d.care.cleanDays - 1;
                k.log.add("given by the GM");
                kept.add(k);
                save();
                page(pl, x, k);
            }));
        }
        for (Kept k : new ArrayList<>(kept)) {
            Def d = def(k);
            if (errand(d)) {
                lines.add(line(" " + k.ownerName + ": " + called(k) + ", stage " + k.stage + "/" + d.stages.size(), NamedTextColor.WHITE));
                if (Affairs.is(d)) b.add(btn(k.ownerName + ": the journal", "its steps, the GM's buttons", x -> page(pl, x, k)));
                else if (k.stage < d.stages.size())
                    b.add(btn(k.ownerName + ": stage done", d.stages.get(k.stage).name, x -> { say(x, stageDone(k, d, "the GM")); gmPage(pl, x); }));
                continue;
            }
            lines.add(line(" " + k.ownerName + ": " + called(k) + (k.kept ? "" : " (just caught)") + ", stage " + k.stage + "/" + (d == null ? "?" : d.stages.size())
                    + ", health " + Math.round(k.health) + " %, food till day " + k.fedUntil + ", clean till day " + k.cleanUntil, NamedTextColor.WHITE));
            if (d != null && k.stage < d.stages.size())
                b.add(btn(k.ownerName + ": stage done", d.stages.get(k.stage).name, x -> { say(x, stageDone(k, d, "the GM")); gmPage(pl, x); }));
            b.add(btn(k.ownerName + ": heal it", "health 100", x -> { k.health = 100; save(); gmPage(pl, x); }));
        }
        b.add(btn("Reload quests.json", "after the file changed on the server", x -> { say(x, loadDefs()); gmPage(pl, x); }));
        Menus.menu(p, "Hidden quests (GM)", lines, b, Menus::gm);
    }

    // ------------------------------------------------------------------ items by name, any type
    static String nameOf(String id) {
        String[] t = Items.thing(id);
        return t == null ? null : t[3];
    }

    static int countNamed(Player p, String name) {
        int n = 0;
        for (var e : Items.carried(p).entrySet()) if (name.equals(nameOf(e.getKey()))) n += e.getValue();
        return n;
    }

    static int takeNamed(Player p, String name, int n) { return n <= 0 ? 0 : Battle.removeIds(p, id -> name.equals(nameOf(id)), n); }
}
