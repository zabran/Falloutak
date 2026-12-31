package cz.lollywood.falloutak;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The data store, step 2: the workbook's {@code Population} and {@code Factions} tabs (Marek 11-14: the plugin holds all data, *"I
 * would like to get into point that I can archive the Google sheet and never return to it."*). Population = the base's people, one
 * row each with the tab's columns; a group's statblock is an NPC sheet of the group's name ({@code npcs/<name>.json}, the
 * Factions tab's own note: *"výběr characteru viz character - load a save do NPC sheetu"*), so every member uses it (Marek's brief
 * for part 6: one statblock per group). Both live in {@code plugins/Falloutak/population.json}, written whole like a character.
 * Pure Java: the tests run it. **Part 6 (RULED 11-20, `06-GROUPS.md`):** a group's pool gains 1 XP a member-hour of work, 2 in
 * the base and 100 % of its PCs' XP; its level = the pool / the headcount on the PCs' own table; any player spends its points (Marek
 * 11-20: *"any player, it does not really matter who does faction management"*).
 */
final class Population {
    /** A person of the base: the workbook's Population columns. */
    static final class Person {
        @com.google.gson.annotations.SerializedName(value = "group", alternate = {"faction"}) String group = "";
        String name = "", state = "", species = "Human", armor = "", weapon1 = "", weapon2 = "", activity = "Idling";
        int hp, hpMax, born;
        List<String> traits = new ArrayList<>();
        /** A captive (TODO 14, {@link Captives}): outside any group, guarded; a slave works in the base. */
        boolean captive, slave;
        /** A stopped robot taken whole (OPEN 22, {@link Machines}): in no group, doing nothing until a character wakes it. */
        boolean machine;
        /** What he was (an arena-foes key), his loyalty to it, his attributes (his own sheet), his blood group. */
        String from = "", blood = "";
        /** A woken robot ({@link Programs}): the player it walks with, "" at home. */
        String with = "";
        /** Skills of his own over his group's statblock (TODO 118, the shelter's coach): {@link FalloutakPlugin#skillOf}. */
        java.util.Map<String, Integer> skills = new java.util.LinkedHashMap<>();
        int loyalty;
        int[] a;
        /** The implants in him ({@link Harvest}); *Snatcher*'s: he can be talked to the same day (the 214th). */
        List<Harvest.Metal> metal = new ArrayList<>();
        boolean spared;
        /** The world's hours: taken or last harmed (a week before talking), the last try at talking him round, his blood last taken. */
        double since, lastTalk = -1e9, bledAt = -1e9;
    }

    /** A group: the workbook's Factions columns that are not derived (its count comes from the people). */
    static final class Group {
        String name = "";
        double xp;
        /** Premium templates unlocked for every member at 2 x the CoS points (03b §2b, RULED 11-16). */
        List<String> unlocked = new ArrayList<>();
        /** The whole level its statblock has been given the skill points of (a diluted group earns its next level later). */
        int statLevel = 1;
        /** Lessons (06 §2.5): the game week (the world's hours / 168) and the lesson hours already given in it (at most 8). */
        long lessonWeek = -1;
        int lessonHours;
        /**
         * The statblock's skill points as they were when it reached each level, before that level's points were spent: a new PC from
         * the group keeps the points of all but his last 2 levels and spends those again (Marek 11-20).
         */
        java.util.Map<Integer, double[]> pointsAt = new java.util.TreeMap<>();
        /**
         * TODO 65, THE GROUP AS ONE ROW (`06` §7, RULED 11-29: *"groups are thre exactly so that every member can be resolved with one
         * row"*): its unnamed members, one statblock for all; a row of his own ({@link Person}) only for who matters. Each head is a
         * worker {@link #headId} to the buildings' crews, the crews out and the caravans, which hold the place's count (*"write what
         * group members and how many works what buildings"*); the rest of its heads by activity in {@link #doing}.
         */
        int heads;
        /** Its heads at what is not a building or a trip (guarding, lessons, the children, the old): the count by activity. */
        java.util.Map<String, Integer> doing = new java.util.LinkedHashMap<>();
        /** TODO 65, the kit ({@link Kit}): the gun and the armour of each job by the players' choice, what its guards hold now; null = never chosen. */
        java.util.Map<String, Kit.Order> kit;
        Kit.Held guardKit;
        /** TODO 191: the children among its heads, a row each, as many as {@link #doing} says ({@link Children}). */
        List<Children.Child> young = new ArrayList<>();
        /** Whose group (`06` §7.1): "" the players' faction, else a world faction's name (the society, `06b`). */
        String faction = "";

        /** The society (`06b` §2-§3, {@link Society}): its mood's bar and lines, its loyalty's lines, a break's end and its catharsis due. */
        double mood = Society.BASE;
        List<Society.Line> moodLines = new ArrayList<>(), loyaltyLines = new ArrayList<>();
        double idleUntil = -1;
        boolean catharsisDue;
        /** Stage 3 (`06b` §3, §6): its interest by the GM's word ("" = {@link Wants}) and its laws' pace (the common store's −10 %). */
        String interest = "";
        /** What it wants ({@link Wants}: from what its people are and do), the strongest first; null before the first look. */
        List<String> wants;
        transient double lawPace = 1;
        /** The 197th: its children's help at its work ({@link Children#help}: the law lets them), a share on top of the grown ones' own. */
        transient double helpPace = 1;
        /** Stage 4 (`06b` §7, the ladder): its open demand and its end, a strike, last week's loyalty (the jump), the plot it is in. */
        String demand = "";
        double demandUntil = -1;
        boolean striking;
        double lastLoyalty = Double.NaN;
        String plot = "";
        /** Stage 4b (06b §8 sway; `06c`'s group-faction layer): its standing with other factions, as lines by the faction's key. */
        java.util.Map<String, List<Society.Line>> toward = new java.util.LinkedHashMap<>();
        /** TODO 118: a group in the shelter: what it has with the players who would lead ({@link ShelterPeople}). */
        List<Society.Line> players = new ArrayList<>();
        /** Stage 5 (`06c` §5): the faction it leans to (its standing 50 over its loyalty) and the hour the lean ends in a defection or a plot. */
        String defectTo = "";
        double defectAt = -1;
        /** TODO 73's rest ({@link Shifts}): the hours of sleep it owes, and its Sleep bar the day step last read (50 + 10 E). */
        double sleepDebt;
        /** The 186th ({@link Venereal}): its ill by germ {unknowing, felt}; the share of it that feels ill today. */
        java.util.Map<String, int[]> ill = new java.util.LinkedHashMap<>();
        transient double illShare;
        /** The 187th: its poison and disease resistance (its statblock's, set each day), an average body's without one. */
        transient double resistance = Venereal.AVERAGE;
        transient double sleepBar = 100;
        /** The 182nd: its leisure today, the day model's ({@link Shifts#leisure}). */
        transient double leisure;
        /** The 183rd (*"how they are religious, how social they are, if they even have kids, their relation to gambling, alkohol and other
         *  drugs"*): 0 none, 1 some, 2 strong, by {@link Shifts#LEANINGS}; unset = {@link Shifts#leaning}'s default. */
        java.util.Map<String, Integer> leanings = new java.util.LinkedHashMap<>();

        int leaning(String k) { return Shifts.leaning(this, k); }

        /** Its heads busy at {@link #doing}, at most its heads. */
        int busy() { int n = 0; for (int v : doing.values()) n += Math.max(0, v); return Math.min(heads, n); }
    }

    // ------------------------------------------------------------------ TODO 65: the heads
    static final String HEAD = "head:";

    /** The k-th unnamed head of a group as a worker's id (k from 1). */
    static String headId(String group, int k) { return HEAD + group + ":" + k; }

    static boolean isHead(String id) { return id != null && id.startsWith(HEAD) && id.lastIndexOf(':') > HEAD.length(); }

    static String headGroup(String id) { return id.substring(HEAD.length(), id.lastIndexOf(':')); }

    static int headIndex(String id) {
        try { return Integer.parseInt(id.substring(id.lastIndexOf(':') + 1)); } catch (NumberFormatException e) { return -1; }
    }

    /** A worker's name to show: a head as one of his group. */
    static String label(String id) { return isHead(id) ? "one of " + headGroup(id) + " (#" + headIndex(id) + ")" : id; }

    /**
     * THE SOCIETY'S STAGE 3 (`06b` §5-§6): the players' faction's government, its leader (a character's or a named row's name), its
     * offices (office → holder), its laws (law → option; the rights a comma list) and each group's shift (hours a day, 8 when unset).
     */
    String government = "appointed", leader = "";
    boolean appointerGone;
    final java.util.Map<String, String> offices = new java.util.LinkedHashMap<>(), laws = new java.util.LinkedHashMap<>();
    /** The world hour each law was last changed, and the hour the faction was founded (−1 not yet, or before anybody counted): {@link Society#enact}. */
    final java.util.Map<String, Double> lawHours = new java.util.LinkedHashMap<>();
    double founded = -1;
    final java.util.Map<String, Integer> shifts = new java.util.LinkedHashMap<>();
    /** A school teaches (a Nursery II-III with a carer): the law on lessons is more than paper ({@link Children#day}). */
    transient boolean schooled;
    /** Stage 4: the plots against the leader (`06b` §7). */
    final List<Society.Plot> plots = new ArrayList<>();
    /** Stage 4b: the schemes by and against the faction (`06b` §8). */
    final List<Society.Scheme> schemes = new ArrayList<>();

    /** A group's shift: the hours a day its people work (06b §6, TODO 73), 8 unset. */
    int shift(String group) {
        Group g = group(group);
        return g == null ? 8 : shifts.getOrDefault(g.name, 8);
    }

    /** The save's version: 0 before TODO 65 (every member a row), 1 with the heads ({@link #foldHeads}). */
    int version;

    /** The world's clock: the game hours the GM has passed for everyone (the lesson week counts on it). */
    double worldHours;
    /** Who asks to be let in ({@link Joining}, the 232nd). */
    final List<Joining.Guest> gate = new ArrayList<>();
    /** The non-generic areas the players have found (06b §5.4.5: the next one gives each PC 100 × this). */
    int areasFound;
    /** The names the GM gave the areas found (Home Turf's places, besides the base). */
    final List<String> areas = new ArrayList<>();
    /** TODO 230 ({@link Hack}): the hacks written at the base, by the machine's kind: the world hour each is ready. */
    final java.util.Map<String, Double> hacks = new java.util.LinkedHashMap<>();
    /** The 217th ({@link Company}): the shares left of the Food and Water bars of the animals, robots and teams that come along (absent = full). */
    final java.util.Map<String, Double> bars = new java.util.LinkedHashMap<>();
    /** TODO 230 ({@link Programs}): the programs written for a model of ours, "model|task". */
    final java.util.Map<String, Programs.Program> programs = new java.util.LinkedHashMap<>();
    /** ... and the models once looked over: known for good. */
    final java.util.Set<String> models = new java.util.LinkedHashSet<>();

    final List<Person> people = new ArrayList<>();
    @com.google.gson.annotations.SerializedName(value = "groups", alternate = {"factions"}) final List<Group> groups = new ArrayList<>();
    /**
     * The players' faction's unlocks (this population IS the players' faction, every group of it): what a "for the whole faction" CoS
     * option or {@code /group unlock} opens for everyone (Marek 12-12: *"these are not supposed to open for the group, but for the
     * whole faction"*). A group's own {@code unlocked} (before 12-12) counts for the whole faction too ({@link #factionUnlocked()}).
     */
    final List<String> unlocked = new ArrayList<>();

    /** Everything opened for the whole faction: its own list and every group's older one. */
    java.util.Set<String> factionUnlocked() {
        java.util.Set<String> out = new java.util.LinkedHashSet<>(unlocked);
        for (Group g : groups) out.addAll(g.unlocked);
        return out;
    }

    /**
     * A group's level = the pool / the headcount on the PCs' own table (06 §2.1, RULED 11-20: *"it is usable and simple"* and *"yes,
     * leader players can optimize the groups just like player characters"*; it replaced the workbook's Fallout 2 formula).
     * Fractional (the part above the whole level is the way to the next); 1 with no XP or no members.
     */
    static double level(double xp, int count) {
        if (count <= 0 || xp <= 0) return 1;
        return Rules.levelExact(xp / count);
    }

    /** The XP a member needs for level n: the PCs' table. */
    static double xpForLevel(int n) { return Rules.xpForLevel(n); }

    /** Activities that are not work (06 §2.1: *"Idling, sleep, sickness add nothing"*). [the list mine] */
    static final java.util.Set<String> RESTING = java.util.Set.of("", "idling", "idle", "healing", "sleeping", "sleep", "sick", "resting", "rest",
            "children", "old", "the old", "elderly", "dependants", ShelterPeople.PROGRAMME);   // TODO 65: the children and the old eat, no work (`06` §7.1)
    /**
     * Work OUTSIDE the base (Marek 11-20: *"these are all outside of base and most likely on local map. We still have no rules for
     * that at all."*): nothing from the base's clock until the local map has its rules (part 9). [the list mine]
     */
    static final java.util.Set<String> OUTSIDE = java.util.Set.of("scavenging", "scavenge", "patrol", "patrolling", "wasteland", "expedition", "scouting", "hunting", "gathering");

    /** A member-hour of this activity in the base: 1 XP, or 0 resting or outside. */
    static int workXp(String activity) {
        String a = activity == null ? "" : activity.trim().toLowerCase(Locale.ROOT);
        return Rules.workXp(!RESTING.contains(a) && !OUTSIDE.contains(a));
    }

    /** The members of a group. */
    List<Person> membersOf(String group) {
        List<Person> l = new ArrayList<>();
        for (Person p : people) if (p.group.equalsIgnoreCase(group)) l.add(p);
        return l;
    }

    /**
     * Hours of work pass (the GM's *Pass time* for everyone): each member adds his activity's XP an hour to his group's pool.
     * Returns the XP each group gained (only those that gained).
     */
    java.util.Map<String, Double> work(double hours) { return work(hours, java.util.Map.of()); }

    /**
     * The same with the heads (TODO 65): {@code producing} = each group's heads in the buildings' crews (1 XP an hour each, as a
     * row at production), and its heads at {@link Group#doing} by their activity's XP.
     */
    java.util.Map<String, Double> work(double hours, java.util.Map<String, Integer> producing) { return work(hours, producing, 1); }

    /** The same, {@code mentor} times as fast (the perk Mentor, TODO 57). */
    java.util.Map<String, Double> work(double hours, java.util.Map<String, Integer> producing, double mentor) {
        java.util.Map<String, Double> got = new java.util.LinkedHashMap<>();
        if (hours <= 0) return got;
        // stage 3 (TODO 73, RULED 11-30): the work XP only for the hours worked, the group's shift ÷ 24 (8 h unset)
        java.util.function.ToDoubleFunction<String> part = gr -> shift(gr) / 24.0;
        for (Group g : groups) {
            double x = workXp("production") * producing.getOrDefault(g.name, 0);
            for (var e : g.doing.entrySet()) x += workXp(e.getKey()) * Math.max(0, e.getValue());
            x *= part.applyAsDouble(g.name) * mentor;
            if (x <= 0) continue;
            g.xp += x * hours;
            got.merge(g.name, x * hours, Double::sum);
        }
        for (Person p : people) {
            int x = workXp(p.activity);
            Group g = group(p.group);
            if (x == 0 || g == null) continue;
            double y = x * hours * part.applyAsDouble(g.name) * mentor;
            g.xp += y;
            got.merge(g.name, y, Double::sum);
        }
        return got;
    }

    Person person(String name) {
        for (Person p : people) if (p.name.equalsIgnoreCase(name)) return p;
        return null;
    }

    Group group(String name) {
        for (Group f : groups) if (f.name.equalsIgnoreCase(name)) return f;
        return null;
    }

    /** The group, made if new. */
    Group groupOrNew(String name) {
        Group f = group(name);
        if (f == null) { f = new Group(); f.name = name; groups.add(f); }
        return f;
    }

    /** A group's people: its rows of their own and its heads (TODO 65). */
    int members(String group) {
        int n = 0;
        for (Person p : people) if (p.group.equalsIgnoreCase(group)) n++;
        Group g = group(group);
        return n + (g == null ? 0 : Math.max(0, g.heads));
    }

    /** A group's grown people: who work, choose and have the group's level (TODO 191). */
    int grown(String group) { Group g = group(group); return Math.max(0, members(group) - (g == null ? 0 : g.young.size())); }

    /** Everyone of the base: every row (captives and stopped robots too) and every group's heads. */
    int total() {
        int n = people.size();
        for (Group g : groups) n += Math.max(0, g.heads);
        return n;
    }

    /**
     * A group's idle heads as workers' ids: of its heads, those at {@link Group#doing} are busy, and {@code taken} holds the ids already
     * in a building's crew, a crew out or a caravan; the lowest free ids are the idle.
     */
    List<String> idleHeads(String group, java.util.Set<String> taken) {
        List<String> l = new ArrayList<>();
        Group g = group(group);
        if (g == null || g.heads <= 0) return l;
        int inUse = 0;
        for (int k = 1; k <= g.heads; k++) if (taken.contains(headId(g.name, k))) inUse++;
        int free = g.heads - g.busy() - inUse;
        for (int k = 1; k <= g.heads && l.size() < free; k++) { String id = headId(g.name, k); if (!taken.contains(id)) l.add(id); }
        return l;
    }

    /**
     * A head leaves the count (killed, made a PC, given a row of his own): the group's last head takes his id, so the ids stay 1 … heads;
     * {@code rename} moves the last id to his wherever it is held (old, new). False if no such head.
     */
    boolean removeHead(String id, java.util.function.BiConsumer<String, String> rename) {
        if (!isHead(id)) return false;
        Group g = group(headGroup(id));
        int k = headIndex(id);
        if (g == null || k < 1 || k > g.heads) return false;
        String last = headId(g.name, g.heads);
        if (!last.equals(id)) { rename.accept(id, ""); rename.accept(last, id); } else rename.accept(id, "");
        g.heads--;
        int sum = 0;
        for (int v : g.doing.values()) sum += Math.max(0, v);
        int over = sum - g.heads;   // fewer heads than its activities hold: the activities lose them, the first first
        if (over > 0) for (String a : new ArrayList<>(g.doing.keySet())) {
            int v = g.doing.get(a), cut = Math.min(v, over);
            g.doing.put(a, v - cut);
            over -= cut;
            if (over <= 0) break;
        }
        g.doing.values().removeIf(v -> v <= 0);
        return true;
    }

    /** The activities a head may be set to besides a building or a trip (`06` §7.2), and the guards' (the captives' watch). */
    static boolean guardActivity(String a) { return a != null && (a.equalsIgnoreCase("guarding") || a.equalsIgnoreCase("guard")); }

    private static boolean has(String s) { return s != null && !s.isBlank(); }

    /** A plain row: one of a group with nothing of his own (no gear, unhurt, no state, no traits): he folds into the count. */
    static boolean plain(Person p) {
        if (p.group == null || p.group.isBlank() || p.captive || p.slave || p.machine) return false;
        if (has(p.armor) || has(p.weapon1) || has(p.weapon2) || p.traits != null && !p.traits.isEmpty()) return false;
        if (p.hpMax > 0 && p.hp < p.hpMax) return false;
        String s = p.state == null ? "" : p.state.trim().toLowerCase(Locale.ROOT);
        return s.isEmpty() || s.equals("ok") || s.equals("healthy") || s.equals("fine");
    }

    /**
     * TODO 65's save: today's rows folded into counts once, the named kept (`06` §7.4): every plain row ({@link #plain}) becomes a head
     * of its group; {@code rename} moves his ids ("person:" + name in the buildings' crews, the bare name in a crew out or a caravan) to
     * his head's; a guard stays a guard (in {@link Group#doing}). Returns how many folded; the version becomes 1.
     */
    int foldHeads(java.util.function.BiConsumer<String, String> rename) {
        int n = 0;
        for (Person p : new ArrayList<>(people)) {
            if (!plain(p)) continue;
            Group g = groupOrNew(p.group);
            g.heads++;
            String id = headId(g.name, g.heads);
            rename.accept("person:" + p.name, id);
            rename.accept(p.name, id);
            if (guardActivity(p.activity)) g.doing.merge("Guarding", 1, Integer::sum);
            people.remove(p);
            n++;
        }
        version = 1;
        return n;
    }

    /**
     * Sets one field of a person from text (/pop set). Returns null when done, else what was wrong.
     * Fields: hp, hpmax, state, species, group, armor, weapon1, weapon2, activity, traits (comma list), born.
     */
    String set(Person p, String field, String value) {
        try {
            switch (field.toLowerCase(Locale.ROOT)) {
                case "hp" -> p.hp = Integer.parseInt(value);
                case "hpmax" -> p.hpMax = Integer.parseInt(value);
                case "born" -> p.born = Integer.parseInt(value);
                case "state" -> p.state = value;
                case "species" -> p.species = value;
                case "group" -> { p.group = value; groupOrNew(value); }
                case "armor", "armour" -> p.armor = value;
                case "weapon1" -> p.weapon1 = value;
                case "weapon2" -> p.weapon2 = value;
                case "activity" -> p.activity = value;
                case "traits" -> { p.traits.clear(); for (String t : value.split(",")) if (!t.isBlank()) p.traits.add(t.trim()); }
                default -> { return "no field " + field + " (hp, hpmax, state, species, group, armor, weapon1, weapon2, activity, traits, born)"; }
            }
        } catch (NumberFormatException e) {
            return field + " takes a whole number, not " + value;
        }
        return null;
    }

    /** The workbook's own two rows and its two groups, as the first file holds them. */
    static Population example() {
        Population pop = new Population();
        Person a = new Person();
        a.name = "Honza"; a.hp = 25; a.hpMax = 25; a.state = "Poisoned"; a.species = "Human"; a.group = "Smugler";
        a.armor = "Death Tusk Armor"; a.weapon1 = "Death Tusk Spear II"; a.weapon2 = "AK 47"; a.activity = "Idling";
        a.traits.add("Skilled"); a.born = 2048;
        Person b = new Person();
        b.name = "Faiden"; b.hp = 15; b.hpMax = 50; b.state = "Tired"; b.species = "Human"; b.group = "Smugler";
        b.armor = "Leather Scraps"; b.weapon1 = "Knife"; b.weapon2 = "Hand Nuke"; b.activity = "Healing";
        b.traits.add("Genius"); b.born = 2042;
        pop.people.add(a);
        pop.people.add(b);
        pop.groupOrNew("Smugler").xp = 2000;
        pop.groupOrNew("kkti");
        return pop;
    }

    // ------------------------------------------------------------------ the file
    static Population load(Path file) throws IOException {
        String s = Store.readText(file);
        if (s == null) return null;
        Population p = Store.GSON.fromJson(s, Population.class);
        return p != null ? p : new Population();
    }

    void save(Path file) throws IOException {
        Store.write(file, Store.GSON.toJson(this));
    }
}
