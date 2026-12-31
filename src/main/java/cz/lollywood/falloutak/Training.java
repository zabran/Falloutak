package cz.lollywood.falloutak;

import cz.lollywood.falloutak.Production.Beast;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.line;
import static cz.lollywood.falloutak.Menus.pl;
import static cz.lollywood.falloutak.Menus.say;
import static cz.lollywood.falloutak.Menus.tellGm;

/**
 * THE ANIMALS' TRAINING (Lore `07c` §6; the 200th, Marek 12-23: *"There should be training animals to do various tasks (raiding, guarding, houling,
 * attacking, pulling vehicals, finding things... etc.)"*): one head of the herd becomes an animal with a name of its own that knows its tasks.
 * <ul>
 * <li><b>A check, no roll</b>: the trainer's Biology against the task's need, a wild kind's higher by half its taming's ({@link #need}); to
 *   fight, a wild one's taming need + {@link Taming#TRAIN_MARGIN} (12-08 (8)).</li>
 * <li><b>Time</b>: {@link Task#weeks} at {@value #HOURS} hours a day (Pathfinder's Handle Animal), faster by the skill over the need ({@link #speed}). It learns on the days
 *   its trainer is where it is: a player in the base or with it on the road, or the pens' keepers (their care grows by the hours). One trainer
 *   teaches {@value #AT_ONCE} at once, a skilled one more.</li>
 * <li><b>How much one learns</b>: {@link Kind#most} tasks by its kind (Pathfinder: three tricks or six by the animal's Intelligence).</li>
 * <li><b>Who leads them</b>: anybody, as many as he can feed on the road ({@link Company}, the 216th; until then 1 + Biology / {@value #LEAD_STEP}); a crew takes its own.</li>
 * <li><b>Levels</b> (the 201st, Marek 12-24: *"with significantly higher biology, someone could teach the animals faster. Please add some more bonuses from higher
 *   biology, like also giving the animals higher level."*): one to {@value #LEVELS}, each better at everything it does; its drill takes the trainer's Biology
 *   {@value #LEVEL_STEP} over its hardest task's need for each level, its weeks the level's number; a fight it lives through is a week of it
 *   ({@link #lived}). A great trainer teaches up to {@value #FASTEST} times as fast, more at once ({@link #atOnce}), and his word costs no AP
 *   from {@value #VOICE}.</li>
 * </ul>
 * A trained one stays a head of its row (it eats and needs its room as the others); the herd dies or is slaughtered from the untaught first.
 * [the numbers mine, EXAMPLE, but where a source is named]
 */
final class Training {
    private Training() {}

    /** What an animal can be taught: the word, the need, the weeks (Pathfinder: heavy labour 2, riding 3, guarding 4, hunting 6 weeks; fight and seek
     *  together 14 of the US military dogs' 17 (120 days) [real]; carrying and herding mine). */
    enum Task {
        PACK("carry", 15, 1, "carries a load on its back"),
        DRAW("pull", 20, 2, "pulls carts, wagons, ploughs and railcars"),
        RIDE("be ridden", 25, 3, "takes a saddle and a rider"),
        GUARD("guard", 30, 4, "guards the base as two untaught dogs do; with you, its nose and ears halve what the night, the forest and the weather hide"),
        HERD("herd", 35, 5, "keeps the big stock, the goats and the game together on the pasture: up to half the keepers' hours for them"),
        HUNT("hunt", 40, 6, "small game and hens half as many again for two hunters; finds a trail at half the need; warns as a guard does"),
        FIGHT("attack", 45, 6, "comes into your fights beside you, goes for whom you point at, stays at heel when called"),
        SEEK("find", 45, 8, "finds by its nose what you scavenge and the mushrooms you gather; warns as a guard does");
        final String word, does;
        final int need, weeks;
        Task(String word, int need, int weeks, String does) { this.word = word; this.need = need; this.weeks = weeks; this.does = does; }
        /** Kept in practice by its keeper every day (the draught, pack and saddle animals keep theirs at work). */
        boolean practised() { return ordinal() >= GUARD.ordinal(); }
    }

    /** A kind that can be taught: its name in Livestock, its row, its statblock, is it a wild one, how many tasks it can hold, which. */
    record Kind(String name, String foe, int tier, int rarity, boolean wild, int most, Set<Task> can, boolean water) {
        Kind(String name, String foe, int tier, int rarity, boolean wild, int most, Set<Task> can) { this(name, foe, tier, rarity, wild, most, can, false); }
        String an() { return own() ? name : ("aeio".indexOf(one().toLowerCase(Locale.ROOT).charAt(0)) >= 0 ? "an " : "a ") + one(); }
        /** A hidden quest's, one of a kind: called by its name. */
        boolean own() { return foe != null && Quests.foes.containsKey(foe); }
        String one() { return own() ? name : switch (name) { case "Wolves" -> "wolf"; case "Copper foxes" -> "copper fox"; case "Trhač", "Radmie" -> name;
            case "Two-headed deer", "Cattle", "Wild boar", "Krtek" -> name.toLowerCase(Locale.ROOT).replace("cattle", "ox"); default -> name.toLowerCase(Locale.ROOT).replaceFirst("s$", ""); }; }
    }

    static final Map<String, Kind> KINDS = new LinkedHashMap<>();
    private static void kind(String name, String foe, int tier, int rarity, boolean wild, int most, Task first, Task... rest) { KINDS.put(name, new Kind(name, foe, tier, rarity, wild, most, EnumSet.of(first, rest))); }
    static {
        kind("Dogs", "dogs", 2, 2, false, 3, Task.PACK, Task.GUARD, Task.HERD, Task.HUNT, Task.FIGHT, Task.SEEK);
        kind("Wolves", "wolves", 2, 2, true, 2, Task.GUARD, Task.HUNT, Task.FIGHT);
        kind("Horses", "horses", 3, 2, false, 3, Task.PACK, Task.DRAW, Task.RIDE);
        kind("Cattle", "cattle", 3, 2, false, 3, Task.PACK, Task.DRAW, Task.RIDE);
        kind("Goats", null, 3, 1, false, 1, Task.PACK);
        kind("Pigs", "pigs", 3, 2, false, 1, Task.SEEK);
        kind("Wild boar", "boar", 3, 1, true, 1, Task.FIGHT);
        kind("Trhač", "trhac", 3, 3, true, 3, Task.PACK, Task.DRAW, Task.RIDE, Task.FIGHT);
        kind("Tigers", "tigers", 3, 3, true, 2, Task.GUARD, Task.FIGHT);
        kind("Krtek", "krtek", 3, 3, true, 1, Task.FIGHT);
        kind("Radmie", "radmie", 3, 3, true, 1, Task.FIGHT);
        kind("Templated dogs", "hounds", 4, 1, false, 3, Task.GUARD, Task.HUNT, Task.FIGHT, Task.SEEK);
        kind("Two-headed deer", "deer2", 4, 1, true, 1, Task.GUARD);
        kind("Copper foxes", "copperfox", 4, 1, true, 1, Task.SEEK);
        kind("Lock raccoons", "lockraccoon", 4, 1, true, 1, Task.SEEK);
        kind("Eagle-owls", "eagleowl", 4, 1, true, 1, Task.HUNT);
    }

    /** A hidden quest's creature that comes to live with the players ({@link Quests.Beast}): a head of the big beasts' row (its stall, its fodder, its care) that can be taught as any of them; its kind is known again after a restart. */
    static Kind own(Quests.Beast q) {
        Set<Task> can = EnumSet.noneOf(Task.class);
        for (String t : q.can) can.add(Task.valueOf(t));
        Kind k = new Kind(q.name, q.foe, 3, 3, true, q.most, can, q.water);
        KINDS.put(k.name(), k);
        return k;
    }

    /** The trainer's hours a day with one animal (Pathfinder: 3 a day an animal), how many he teaches at once. */
    static final double HOURS = 3;
    static final int AT_ONCE = 3, LEAD_STEP = 50, LEVELS = 5, LEVEL_STEP = 30, FASTEST = 4, VOICE = 100;
    /** What a level over the first adds: HP, to-hit points, damage, the finds' gain, the guard's worth, the load, the pace in harness and under a saddle, the heads herded. */
    static final double L_HP = 0.15, L_HIT = 10, L_DAMAGE = 0.1, L_FIND = 0.2, L_GUARD = 0.25, L_LOAD = 0.1, L_PACE = 0.05, L_HERD = 5;
    static final String DRILL = "LEVEL";
    /** The daily practice of a working dog and the like (US police dogs ~16 h a month [X]). */
    static final double PRACTICE = 0.5;
    /** A herding dog's reach in heads, and the share of the keepers' hours it saves on the pasture. */
    static final int HERD_HEADS = 20;
    static final double HERD_SAVES = 0.5;
    /** What a dog and a goat carry, kg (a quarter of the body: a goat's 25 % at most, a mule's 20 % in the US Army [real]). */
    static final double DOG_KG = 8, GOAT_KG = 15;
    /** The finds' gain: a hunting animal, a nose for mushrooms, a nose in the rubble; the escapees' own talents; one animal serves two people. */
    static final double HUNT_GAIN = 0.5, MUSHROOM_GAIN = 0.5, RUBBLE_GAIN = 0.25, TALENT_GAIN = 0.5;
    static final int SERVES = 2;
    /** The AP to point it at somebody or call it to heel; at heel it goes only for who comes this near its master. */
    static final int ORDER_AP = 1;
    static final double HEEL = 4;

    /** A word to it: none from Biology {@value #VOICE} (the 201st). */
    static int orderAp(double biology) { return Math.round(biology) >= VOICE ? 0 : ORDER_AP; }

    /** What a word to one of his costs: the risen their own, a robot by his Computer Science (TODO 230), an animal by his Biology. */
    static int wordAp(Character c, Battle.Target t) { return Risen.is(t) ? Risen.ORDER_AP : Programs.is(t) ? Hack.orderAp(c) : orderAp(c.skill("Biology")); }

    private static final Map<String, List<String>> NAMES = Map.of(
            "Dogs", List.of("Rex", "Asta", "Brok", "Bára", "Azor", "Ben", "Alík", "Cita", "Bak", "Dora", "Vořech", "Punťa"),
            "Horses", List.of("Šemík", "Bělka", "Líza", "Fuksa", "Vraník", "Rozina", "Hnědák", "Lucka"),
            "Cattle", List.of("Stračena", "Malina", "Strakoš", "Červenka", "Bouřlivák", "Jahoda"),
            "Wolves", List.of("Šedák", "Vlčice", "Mráz", "Luna", "Stín", "Popel"));

    // ------------------------------------------------------------------ who there is
    static Kind kind(Beast b) { return KINDS.get(b.kind); }

    static boolean knows(Beast b, Task t) { return b.tasks.contains(t.name()); }

    static Beast byId(Production p, String id) { if (p != null) for (Beast b : p.beasts) if (b.id.equals(id)) return b; return null; }

    /** The trained of a row, whatever its kind. */
    static int ofRow(Production p, int tier, int rarity) { int n = 0; for (Beast b : p.beasts) { Kind k = kind(b); if (k != null && !k.water && k.tier == tier && k.rarity == rarity) n++; } return n; }

    /** The heads of its row nobody has taught anything yet. */
    static int untaught(Production p, Base base, Kind k) { return base == null || !base.unlockedName(k.name) ? 0 : Math.max(0, base.count("Livestock", k.tier, k.rarity) - ofRow(p, k.tier, k.rarity)); }

    /** Those that know a task and are there: "" at home, a player's id, a crew's; null = with any of the players. */
    static List<Beast> knowing(Production p, Task t, String with) {
        List<Beast> l = new ArrayList<>();
        if (p != null) for (Beast b : p.beasts) if (knows(b, t) && (with == null ? led(b) : b.with.equals(with))) l.add(b);
        return l;
    }

    /** With one of the players (the party's). */
    static boolean led(Beast b) { return !b.with.isEmpty() && !b.with.startsWith(Crews.CREW); }

    static List<Beast> with(Production p, String who) { List<Beast> l = new ArrayList<>(); if (p != null) for (Beast b : p.beasts) if (b.with.equals(who)) l.add(b); return l; }

    // ------------------------------------------------------------------ the pack (the 214th)
    /** *Alpha*: each other of his on the same prey, {@value #ALPHA_MOST} at most (more have no room round it), gives every one of them so much to hit, so much more harm. */
    static final int ALPHA_MOST = 4, ALPHA_HIT = 10;
    static final double ALPHA_HARM = 0.2;

    /** All that follow him in this fight and can hear a word. */
    static List<UUID> pack(Battle.Fight f, UUID master) {
        List<UUID> l = new ArrayList<>();
        for (Map.Entry<UUID, Battle.Target> e : f.targets.entrySet()) if (master.equals(e.getValue().beastOf) && !e.getValue().dead && !e.getValue().escaped) l.add(e.getKey());
        return l;
    }

    /** How many others of its master's animals are on this prey: his only if he is their *Alpha*. */
    static int pack(Battle.Fight f, Battle.Target t, UUID prey) {
        if (t.beastOf == null || t.beastId == null || pl == null) return 0;
        Player m = pl.getServer().getPlayer(t.beastOf);
        if (m == null || !Feats.is(pl.character(m), "Alpha")) return 0;
        int n = 0;
        for (Battle.Target o : f.targets.values()) if (o != t && t.beastOf.equals(o.beastOf) && o.beastId != null && !o.dead && !o.escaped && prey.equals(o.setOn != null ? o.setOn : o.prey)) n++;
        return Math.min(ALPHA_MOST, n);
    }

    // ------------------------------------------------------------------ teaching
    /** The trainer's Biology a task takes with this kind. */
    static int need(Kind k, Task t) {
        if (!k.wild) return t.need;
        return t == Task.FIGHT ? Taming.need(k.foe) + Taming.TRAIN_MARGIN : t.need + Taming.need(k.foe) / 2;
    }

    /** How many times as fast he teaches at so much over the need: twice at 50, four times from 150. */
    static double speed(double over) { return Math.min(FASTEST, 1 + Math.max(0, over) / 50); }

    /** The trainer's hours a task takes him: its weeks, faster by his skill. */
    static double hours(Kind k, Task t, double biology) { return t.weeks * 7 * HOURS / speed(biology - need(k, t)); }

    /** How many he teaches at once. */
    static int atOnce(double biology) { return AT_ONCE + (int) (Math.max(0, biology) / LEAD_STEP); }

    // ------------------------------------------------------------------ the levels (the 201st)
    /** The hardest thing it knows, by the trainer's need; 0 for one that knows nothing. */
    static int hardest(Beast b) { int n = 0; for (String t : b.tasks) n = Math.max(n, need(kind(b), Task.valueOf(t))); return n; }

    /** The Biology that brings it to this level. */
    static int levelNeed(Beast b, int level) { return hardest(b) + LEVEL_STEP * (level - 1); }

    /** The hours of drill to this level: as many weeks as its number, faster by his skill. */
    static double drill(Beast b, int level, double biology) { return level * 7 * HOURS / speed(biology - levelNeed(b, level)); }

    /** The tasks this one holds: its kind's, one more from level 3 and from 5, never more than its kind can learn. */
    static int holds(Kind k, Beast b) { return Math.min(k.can.size(), k.most + (b == null ? 0 : b.level >= 5 ? 2 : b.level >= 3 ? 1 : 0)); }

    /** Why it cannot be drilled to its next level, or null. */
    static String undrilled(Production p, Beast b, String trainer, double biology) {
        if (b.home != null) return b.name + " learns from its fights only";
        if (b.tasks.isEmpty()) return b.name + " knows nothing yet";
        if (b.level >= LEVELS) return b.name + " is as good as it gets";
        if (!b.learning.isEmpty()) return b.name + " is learning already";
        if (Math.round(biology) < levelNeed(b, b.level + 1)) return "Biology " + Math.round(biology) + " < " + levelNeed(b, b.level + 1) + " for level " + (b.level + 1);
        return busy(p, trainer) >= atOnce(biology) ? (trainer.isEmpty() ? "the keepers teach " : "you teach ") + atOnce(biology) + " at once" : null;
    }

    static String drill(Production p, Beast b, String trainer, double biology) {
        String no = undrilled(p, b, trainer, biology);
        if (no != null) return "! " + no;
        b.learning = DRILL;
        b.trainer = trainer;
        b.lesson = drill(b, b.level + 1, biology);
        b.hours = Math.min(b.lesson, b.deeds / speed(biology - levelNeed(b, b.level + 1)));   // what its fights taught it already
        b.deeds = 0;
        p.save();
        return "Biology " + Math.round(biology) + " ≥ " + levelNeed(b, b.level + 1) + ": " + b.name + " is drilled to level " + (b.level + 1) + ": " + days(b.lesson - b.hours) + " days at " + Txt.f(HOURS) + " hours a day.";
    }

    /** It lived through a fight at somebody's side: a week of drill, as far as he could have taught it; the news, or null. */
    static String lived(Production p, Beast b, double biology) {
        if (b == null || b.tasks.isEmpty() || b.level >= LEVELS || Math.round(biology) < levelNeed(b, b.level + 1)) return null;
        if (DRILL.equals(b.learning)) { b.hours += 7 * HOURS / speed(biology - levelNeed(b, b.level + 1)); return null; }
        b.deeds += 7 * HOURS;
        if (b.deeds < (b.level + 1) * 7 * HOURS - 1e-9) return null;
        b.deeds = 0;
        b.level++;
        return b.name + " has learned from its fights: level " + b.level + ".";
    }

    /** How much better by its level: 1 + {@code step} for each over the first. */
    static double by(Beast b, double step) { return 1 + step * (Math.max(1, Math.min(LEVELS, b.level)) - 1); }

    /** Its figure in a fight: its kind's, by its level. */
    static Battle.Target figure(Beast b, String name, java.util.Random r) { return figure(b, name, r, 1); }

    /** {@code k}: how many times over what its levels bring counts (*Animal Husbandry* twice, TODO 59). */
    static Battle.Target figure(Beast b, String name, java.util.Random r, int k) {
        Battle.Target t = WildGenes.live(Arena.target(Arena.statblock(kind(b).foe), name, r), b.kind + "|" + name);   // the 249th: always the same one
        WildGenes.Line l = WildGenes.herd(WildGenes.ours(), kind(b).tier, kind(b).rarity);   // TODO 116: what its herd was given
        if (!l.plain()) {
            t.hpMax = t.hp = Math.max(1, t.hpMax + l.hp());
            t.minDmg = Math.max(0, t.minDmg + l.damage());
            t.maxDmg = Math.max(1, t.maxDmg + l.damage());
            t.harden(l.dt(), l.dr());
        }
        if (b.level <= 1) { t.hp = Vet.left(b, t.hpMax); return t; }
        t.hpMax = (int) Math.round(t.hpMax * by(b, k * L_HP));
        t.hp = t.hpMax;
        t.skill += (int) Math.round(k * L_HIT * (b.level - 1));
        t.minDmg = (int) Math.round(t.minDmg * by(b, k * L_DAMAGE));
        t.maxDmg = (int) Math.round(t.maxDmg * by(b, k * L_DAMAGE));
        t.xp = Battle.killXp(t);
        t.hp = Vet.left(b, t.hpMax);
        return t;
    }

    /** The pace of what is drawn by or saddled on the taught ones: the best of them that are free for it, the last one's level. */
    static double pace(Production p, Production.Drive d) {
        if (p == null || d.draught <= 0) return 1;
        List<Beast> l = new ArrayList<>();
        for (Beast b : knowing(p, Vehicles.task(d), "")) if (d.beast.isEmpty() ? "Horses".equals(b.kind) || "Cattle".equals(b.kind) : d.beast.equals(b.kind)) l.add(b);
        l.sort(java.util.Comparator.comparingInt((Beast b) -> -b.level));
        return l.size() < d.draught ? 1 : by(l.get(d.draught - 1), L_PACE);
    }

    /** How much of what hides they still suffer with the best nose beside them: a half, a third from level 3, a quarter at 5. */
    static int nose(int level) { return level <= 0 ? 1 : level >= 5 ? 4 : level >= 3 ? 3 : 2; }

    private static int busy(Production p, String trainer) { int n = 0; for (Beast x : p.beasts) if (!x.learning.isEmpty() && x.trainer.equals(trainer)) n++; return n; }

    /** What it is learning, in words. */
    static String lesson(Beast b) { return DRILL.equals(b.learning) ? "reach level " + (b.level + 1) : Task.valueOf(b.learning).word; }

    /** Why this one cannot be taught that, or null. {@code b} null = a head never taught. */
    static String refused(Production p, Base base, Kind k, Beast b, Task t, String trainer, double biology) {
        if (!k.can.contains(t)) return k.an() + " cannot learn to " + t.word;
        if (b == null && untaught(p, base, k) <= 0) return "no " + k.one() + " in the herd to teach";
        if (b != null && knows(b, t)) return b.name + " knows it";
        if (b != null && !b.learning.isEmpty()) return b.name + " is learning to " + lesson(b);
        if (b != null && b.tasks.size() >= holds(k, b)) return (b.level > 1 ? b.name : k.an()) + " holds no more than " + holds(k, b) + (holds(k, b) == 1 ? " task" : " tasks");
        if (Math.round(biology) < need(k, t)) return "Biology " + Math.round(biology) + " < " + need(k, t);
        return busy(p, trainer) >= atOnce(biology) ? (trainer.isEmpty() ? "the keepers teach " : "you teach ") + atOnce(biology) + " at once" : null;
    }

    /** Begins: a head out of the herd gets its name ({@code b} null), or one that knows something learns more. {@code trainer} a player's id, "" the pens' keepers. */
    static String begin(Production p, Base base, Kind k, Beast b, Task t, String trainer, double biology) {
        String no = refused(p, base, k, b, t, trainer, biology);
        if (no != null) return "! " + no;
        if (b == null) b = add(p, k);
        b.learning = t.name();
        b.trainer = trainer;
        b.hours = 0;
        b.lesson = hours(k, t, biology);
        p.save();
        return "Biology " + Math.round(biology) + " ≥ " + need(k, t) + ": " + b.name + " the " + k.one() + " starts to learn to " + t.word + ": " + days(b.lesson) + " days at " + Txt.f(HOURS)
                + " hours a day" + (trainer.isEmpty() ? " of the pens' keepers." : ", on the days you are both in the base or on the road together.");
    }

    static int days(double hours) { return (int) Math.ceil(hours / HOURS - 1e-9); }

    /** A new one with its record and a name nobody has. */
    static Beast add(Production p, Kind k) {
        Beast b = new Beast();
        b.id = "beast" + p.beastNext++;
        b.kind = k.name;
        for (String n : NAMES.getOrDefault(k.name, List.of())) if (p.beasts.stream().noneMatch(x -> x.name.equals(n))) { b.name = n; break; }
        for (int i = 1; b.name.isEmpty(); i++) { String n = k.one().substring(0, 1).toUpperCase(Locale.ROOT) + k.one().substring(1) + " " + i; if (p.beasts.stream().noneMatch(x -> x.name.equals(n))) b.name = n; }
        p.beasts.add(b);
        return b;
    }

    /** The GM's gift (a lottery's *trained animal*, one bought): a head more and what it knows. */
    static Beast give(Production p, Base base, Kind k, Collection<Task> tasks) {
        base.addUnits("Livestock", k.tier, k.rarity, 1, List.of(k.name));
        Beast b = add(p, k);
        for (Task t : tasks) if (k.can.contains(t) && b.tasks.size() < k.most) b.tasks.add(t.name());
        return b;
    }

    /** Is this trainer in the base now (a player online and not outside)? The tests put their own. */
    static java.util.function.Predicate<String> atHome = id -> {
        Player q = pl == null ? null : pl.getServer().getPlayer(UUID.fromString(id));
        return q != null && !pl.character(q).outside;
    };

    /** A day: the lessons of those whose trainer is where they are; the taught ones the herd lost are gone. */
    static void day(Production p, Base base, List<String> out) {
        settle(p, base, out);
        for (Beast b : p.beasts) {
            Vet.night(b, out);
            if (b.learning.isEmpty()) continue;
            Kind k = kind(b);
            double share = b.trainer.isEmpty() ? b.with.isEmpty() ? keepers(p) : 0 : b.with.equals(b.trainer) || b.with.isEmpty() && atHome.test(b.trainer) ? 1 : 0;
            b.hours += HOURS * share;
            if (b.hours < b.lesson - 1e-9) continue;
            if (DRILL.equals(b.learning)) {   // the 201st
                b.level++;
                b.learning = "";
                b.hours = b.lesson = 0;
                out.add(b.name + " the " + k.one() + " has reached level " + b.level + ".");
                award(b, levelNeed(b, b.level), "reached level " + b.level);
                continue;
            }
            Task t = Task.valueOf(b.learning);
            b.tasks.add(b.learning);
            b.learning = "";
            b.hours = b.lesson = 0;
            out.add(b.name + " the " + k.one() + " has learned to " + t.word + ".");
            award(b, need(k, t), "learned to " + t.word);
        }
    }

    /** The trainer's XP: a check of its need (06b §2), once the animal has learned it. */
    private static void award(Beast b, int need, String what) {
        if (pl == null || pl.roster == null || b.trainer.isEmpty()) return;
        Player q = pl.getServer().getPlayer(UUID.fromString(b.trainer));
        if (q != null) say(q, b.name + " has " + what + ". " + pl.roster.award(q, Math.max(10, need), "an animal taught (the Biology check, difficulty " + need + ")"));
    }

    /** The share of the keepers' care done last week (their lessons with it), 0 with no pens standing. */
    static double keepers(Production p) {
        double best = 0;
        for (Production.Building b : p.buildings) if ("Pens".equals(b.kind) && b.condition > 0) best = Math.max(best, 1 - Math.min(1, b.careShort));
        return best;
    }

    /** The keepers' hours a day for the trained: the lessons they give, the practice of those at home. */
    static double care(Production p) {
        double h = 0;
        for (Beast b : p.beasts) {
            if (!b.learning.isEmpty() && b.trainer.isEmpty() && b.with.isEmpty()) h += HOURS;
            if (b.with.isEmpty() && b.home == null && b.tasks.stream().anyMatch(t -> Task.valueOf(t).practised())) h += PRACTICE;
        }
        return h;
    }

    /** The hours a day the herding dogs save the keepers: on the pasture only (nothing in winter), so many heads a dog. */
    static double herded(Production p, Base base, int season) {
        double reach = 0;
        for (Beast b : knowing(p, Task.HERD, "")) reach += HERD_HEADS + L_HERD * (b.level - 1);
        if (base == null || reach == 0) return 0;
        int goats = base.count("Livestock", 3, 1), big = base.count("Livestock", 3, 2);
        double hours = goats * Production.careHours(3, 1) + big * Production.careHours(3, 2);
        return goats + big == 0 ? 0 : hours * HERD_SAVES * (1 - Production.FED_SHARE[Math.floorMod(season, 4)]) * Math.min(1, reach / (goats + big));
    }

    /** The herd smaller than its taught ones (slaughter, a plague, a fight): those who know the least go first, the ones at home before those away. */
    static void settle(Production p, Base base, List<String> out) {
        if (base == null || p.beasts.isEmpty()) return;
        Set<List<Integer>> rows = new LinkedHashSet<>();
        for (Beast b : p.beasts) if (kind(b) != null) rows.add(List.of(kind(b).tier, kind(b).rarity));
        for (List<Integer> r : rows)
            while (ofRow(p, r.get(0), r.get(1)) > base.count("Livestock", r.get(0), r.get(1))) {
                Beast worst = null;
                for (Beast b : p.beasts) {
                    if (kind(b).water || kind(b).tier != r.get(0) || kind(b).rarity != r.get(1)) continue;
                    if (worst == null || (b.with.isEmpty() ? 0 : 1) * 10 + b.tasks.size() + b.level < (worst.with.isEmpty() ? 0 : 1) * 10 + worst.tasks.size() + worst.level) worst = b;
                }
                p.beasts.remove(worst);
                if (out != null) out.add(worst.name + " the " + kind(worst).one() + " is gone with the herd's losses.");
            }
    }

    /** The one under this saddle or in this harness: of its kind, taught to it, the one that knows the least. */
    static Beast under(Production p, Production.Drive d) {
        Beast r = null;
        if (p != null) for (Beast b : knowing(p, Vehicles.task(d), ""))
            if (d.beast.isEmpty() ? "Horses".equals(b.kind) || "Cattle".equals(b.kind) : d.beast.equals(b.kind)) if (r == null || b.tasks.size() < r.tasks.size()) r = b;
        return r;
    }

    /** It fell: out of the herd and the list. */
    static void fell(Production p, Base base, String id) {
        Beast b = byId(p, id);
        if (b == null) return;
        p.beasts.remove(b);
        Kind k = kind(b);
        if (base != null && k != null) base.takeUnits("Livestock", k.tier, k.rarity, 1);
        p.save();
    }

    // ------------------------------------------------------------------ what they do
    /** The guard's worth of the taught ones at home, in untaught dogs, over what they count as heads. */
    static double guards(Production p) {
        double n = 0;
        for (Beast b : knowing(p, Task.GUARD, "")) n += (kind(b).tier == 2 ? 1 : 2) * by(b, L_GUARD);
        return n;
    }

    /** The best nose with them (null = the players), a guard's, a hunter's or a finder's: its level, 0 none. */
    static int nose(Production p, String with) {
        int n = 0;
        for (Task t : List.of(Task.GUARD, Task.HUNT, Task.SEEK)) for (Beast b : knowing(p, t, with)) n = Math.max(n, b.level);
        return n;
    }

    /** What the light, the ground and the weather hide from them with a nose of this level beside them ({@link #nose(int)}). */
    static int hidden(int conditions, int nose) { return conditions / nose(nose); }

    /** The kg the dogs and goats with them carry (the horses' and oxen's saddles are vehicles of their own). */
    static double packs(Production p, String with) {
        double kg = 0;
        for (Beast b : knowing(p, Task.PACK, with)) kg += ("Dogs".equals(b.kind) ? DOG_KG : "Goats".equals(b.kind) ? GOAT_KG : 0) * by(b, L_LOAD);
        return kg;
    }

    /** What the animals with so many foragers multiply of each find ({@link Forage#CATCHES}' order), or null without any. */
    static double[] boost(Production p, String with, int people) {
        List<Beast> hunt = knowing(p, Task.HUNT, with), seek = knowing(p, Task.SEEK, with);
        if (hunt.isEmpty() && seek.isEmpty()) return null;
        double[] r = new double[Forage.CATCHES.size()];
        for (int i = 0; i < r.length; i++) {
            String key = Forage.CATCHES.get(i).key();
            double g = 0;
            if (key.equals("small") || key.equals("hens")) g = HUNT_GAIN * serves(hunt.size(), people) * hunt.stream().mapToDouble(b -> by(b, L_FIND)).average().orElse(1);
            else for (Beast b : seek) g = Math.max(g, gain(b.kind, key) * serves((int) seek.stream().filter(x -> x.kind.equals(b.kind)).count(), people)
                    * seek.stream().filter(x -> x.kind.equals(b.kind)).mapToDouble(x -> by(x, L_FIND)).average().orElse(1));
            r[i] = 1 + g;
        }
        return r;
    }

    private static double serves(int n, int people) { return Math.min(1, n * (double) SERVES / Math.max(1, people)); }

    /** What a finder's nose is worth at a find: the escapees by what they are after. */
    static double gain(String kind, String find) {
        return switch (kind) {
            case "Copper foxes" -> find.equals("motors") || find.equals("smartgoods") || find.equals("whitegoods") ? TALENT_GAIN : 0;
            case "Lock raccoons" -> find.equals("household") ? TALENT_GAIN : 0;
            default -> find.equals("mushrooms") ? MUSHROOM_GAIN : !"Pigs".equals(kind) && (find.equals("junk") || find.equals("household")) ? RUBBLE_GAIN : 0;
        };
    }

    // ------------------------------------------------------------------ taken along
    static String take(Production p, Beast b, String who) {
        if (b == null) return "! no such animal";
        if (b.home != null) return "! " + b.name + " lives in " + Waters.name(Travel.map, b.home[0], b.home[1]) + " and leaves the water for nobody: it comes by itself when you fight by it";
        if (!b.with.isEmpty()) return b.with.equals(who) ? "! it is with you" : "! somebody else has it";
        b.with = who;
        p.save();
        return b.name + " the " + kind(b).one() + " goes with you" + (knows(b, Task.FIGHT) ? " and into your fights" : "") + (who.startsWith(Crews.CREW) ? "." : ". Its day on the road: " + Company.needs(List.of(Company.of(b))) + ".");
    }

    static String home(Production p, Beast b) {
        if (b == null || b.with.isEmpty()) return "! it is at home";
        b.with = "";
        p.save();
        return b.name + " goes home to the pens.";
    }

    /** What it is and knows, on one line. */
    static String text(Beast b, String me) {
        List<String> l = new ArrayList<>();
        for (String t : b.tasks) l.add(Task.valueOf(t).word);
        Kind k = kind(b);
        return b.name + ", " + k.an() + (b.level > 1 ? " of level " + b.level : "") + Vet.text(b) + ": " + (l.isEmpty() ? "nothing yet" : String.join(", ", l))
                + (b.learning.isEmpty() ? "" : "; learning to " + lesson(b) + " (" + days(b.lesson - b.hours) + " more days"
                + (b.trainer.isEmpty() ? ", the keepers" : b.trainer.equals(me) ? ", you" : ", its trainer") + ")")
                + (b.with.isEmpty() ? "" : b.with.equals(me) ? " · with you" : b.with.startsWith(Crews.CREW) ? " · with a crew" : " · with another");
    }

    // ------------------------------------------------------------------ the pages
    /** The Actions menu's button, once the base has a kind that can learn. */
    static void actions(FalloutakPlugin pl, Player p, List<Ui.Btn> b) {
        if (pl.production == null || pl.base == null) return;
        boolean any = !pl.production.beasts.isEmpty();
        for (Kind k : KINDS.values()) any |= untaught(pl.production, pl.base, k) > 0;
        if (any) b.add(btn("Trained animals (" + pl.production.beasts.size() + ")", "teach an animal of the herd to guard, attack, hunt, find, herd, pull, carry or be ridden (Biology); take yours along",
                x -> page(pl, x)));
    }

    static void page(FalloutakPlugin pl, Player p) {
        Production pr = pl.production;
        settle(pr, pl.base, null);
        String me = p.getUniqueId().toString();
        long bio = Math.round(pl.character(p).skill("Biology"));
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        lines.add(line("Your Biology " + bio + ": you teach " + atOnce(bio) + " at once" + (bio >= VOICE ? ", your word to them costs no AP" : "") + ". A lesson is " + Txt.f(HOURS) + " hours a day for its weeks; you or the pens' keepers give it.", NamedTextColor.WHITE));
        Company.lines(pl, p, lines);   // the 216th
        for (Beast a : pr.beasts) {
            lines.add(line(text(a, me), a.with.equals(me) ? NamedTextColor.GREEN : a.learning.isEmpty() ? NamedTextColor.YELLOW : NamedTextColor.AQUA));
            if (b.size() < 30) b.add(btn(a.name, "take it along, send it home, dress its wounds, teach it more, drill it to a higher level, give it another name", x -> one(pl, x, a.id)));
        }
        if (pr.beasts.isEmpty()) lines.add(line("None has been taught anything yet.", NamedTextColor.GRAY));
        for (Kind k : KINDS.values()) {
            int n = untaught(pr, pl.base, k);
            if (n > 0) b.add(btn("Teach " + k.an(), n + " in the herd never taught; it holds " + k.most + (k.most == 1 ? " task" : " tasks"), x -> lessons(pl, x, k.name, null)));
        }
        Menus.menu(p, "Trained animals", lines, b, Menus::actions);
    }

    /** What one could learn: each task with its need, its weeks, who can teach it. */
    static void lessons(FalloutakPlugin pl, Player p, String kind, String id) {
        Production pr = pl.production;
        Kind k = KINDS.get(kind);
        Beast a = id == null ? null : byId(pr, id);
        String me = p.getUniqueId().toString();
        double mine = pl.character(p).skill("Biology"), theirs = keepersSkill(pl);
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        lines.add(line((a == null ? "One of the herd (" + k.one() + ")" : text(a, me)) + ". Your Biology " + Math.round(mine) + ", the pens' keepers' " + Math.round(theirs) + ".", NamedTextColor.WHITE));
        for (Task t : k.can) {
            if (a != null && knows(a, t)) continue;
            lines.add(line("To " + t.word + " (Biology " + need(k, t) + ", " + t.weeks + (t.weeks == 1 ? " week): " : " weeks): ") + t.does + ".", NamedTextColor.GRAY));
            for (boolean you : new boolean[]{true, false}) {
                double bio = you ? mine : theirs;
                String who = you ? me : "", no = refused(pr, pl.base, k, a, t, who, bio);
                if (no != null) continue;
                b.add(btn("To " + t.word + (you ? ", by you" : ", by the keepers"), days(hours(k, t, bio)) + " days at " + Txt.f(HOURS) + " hours a day" + (you ? "" : " of the pens' care"),
                        x -> { say(x, begin(pr, pl.base, k, a, t, who, bio)); page(pl, x); }));
            }
        }
        if (b.isEmpty()) lines.add(line("Nobody here can teach it more now: " + why(pr, pl.base, k, a, me, mine) + ".", NamedTextColor.YELLOW));
        Menus.menu(p, a == null ? "Teach " + k.an() : "Teach " + a.name, lines, b, x -> page(pl, x));
    }

    private static String why(Production p, Base base, Kind k, Beast a, String me, double bio) {
        for (Task t : k.can) { String no = refused(p, base, k, a, t, me, bio); if (no != null && (a == null || !knows(a, t))) return no; }
        return "it knows all it can";
    }

    /** The best Biology among the pens' keepers now. */
    static double keepersSkill(FalloutakPlugin pl) {
        double s = 0;
        Set<String> ids = new LinkedHashSet<>();
        for (Production.Building b : pl.production.buildings) if ("Pens".equals(b.kind) && b.condition > 0) ids.addAll(b.crew);
        if (!ids.isEmpty()) for (Production.Worker w : pl.workforce().all()) if (ids.contains(w.id())) s = Math.max(s, w.skill("Biology"));
        return s;
    }

    static void one(FalloutakPlugin pl, Player p, String id) {
        Production pr = pl.production;
        Beast a = byId(pr, id);
        if (a == null) { page(pl, p); return; }
        Kind k = kind(a);
        String me = p.getUniqueId().toString();
        List<Ui.Btn> b = new ArrayList<>();
        if (a.with.isEmpty()) b.add(btn("Take it along", "it goes where you go", x -> { say(x, take(pr, a, x.getUniqueId().toString())); one(pl, x, id); }));
        else if (a.with.equals(me)) b.add(btn("Send it home", "back to the pens", x -> { say(x, home(pr, a)); one(pl, x, id); }));
        if (a.learning.isEmpty() && a.tasks.size() < holds(k, a)) b.add(btn("Teach it more", a.tasks.size() + " of " + holds(k, a) + " tasks", x -> lessons(pl, x, k.name, id)));
        String no = null;
        for (boolean you : new boolean[]{true, false}) {   // the 201st: its next level
            double bio = you ? pl.character(p).skill("Biology") : keepersSkill(pl);
            String who = you ? me : "", why = undrilled(pr, a, who, bio);
            if (why == null) b.add(btn("Drill it to level " + (a.level + 1) + (you ? ", by you" : ", by the keepers"), days(drill(a, a.level + 1, bio)) + " days: " + gains(a, a.level + 1), x -> { say(x, drill(pr, a, who, bio)); one(pl, x, id); }));
            else if (you) no = why;
        }
        Vet.buttons(pl, p, a, b, x -> one(pl, x, id));   // TODO 64
        if (!a.learning.isEmpty()) b.add(btn("Stop the lessons", "what it has learned of it is lost", x -> { a.learning = ""; a.hours = a.lesson = 0; pr.save(); one(pl, x, id); }));
        b.add(btn("Another name", "what you call it", x -> Menus.ask(x, "A name for " + a.name, "", List.of(Ui.In.text("n", Component.text("Its name")).initial(a.name).maxLength(20).build()),
                Menus.form("Call it so", "", (v, y) -> { String n = v.getText("n") == null ? "" : v.getText("n").replaceAll("[^\\p{L}\\p{N} .'-]", "").trim(); if (!n.isEmpty()) { a.name = n; pr.save(); } one(pl, y, id); }), y -> one(pl, y, id))));
        List<Component> lines = new ArrayList<>(List.of(line(text(a, me) + ".", NamedTextColor.WHITE)));
        if (a.level > 1) lines.add(line("Level " + a.level + ": " + gains(a, a.level) + ".", NamedTextColor.AQUA));
        if (no != null && a.learning.isEmpty() && a.level < LEVELS && !a.tasks.isEmpty()) lines.add(line("Its next level: " + no + ".", NamedTextColor.YELLOW));
        for (String t : a.tasks) lines.add(line("It can " + Task.valueOf(t).word + ": " + Task.valueOf(t).does + ".", NamedTextColor.GRAY));
        Menus.menu(p, a.name, lines, b, x -> page(pl, x));
    }

    /** What this level is against the first, for what it knows. */
    static String gains(Beast b, int level) {
        List<String> l = new ArrayList<>();
        int n = level - 1;
        if (knows(b, Task.FIGHT)) l.add("+" + Math.round(100 * L_HP * n) + " % HP, +" + Math.round(L_HIT * n) + " to hit, +" + Math.round(100 * L_DAMAGE * n) + " % damage");
        if (knows(b, Task.GUARD)) l.add("guards the base as " + Txt.f((kind(b).tier == 2 ? 1 : 2) * (1 + L_GUARD * n) + 1) + " dogs");
        if (knows(b, Task.GUARD) || knows(b, Task.HUNT) || knows(b, Task.SEEK)) l.add("with it you suffer a " + new String[]{"", "", "half", "third", "quarter"}[nose(level)] + " of what hides an enemy");
        if (knows(b, Task.HUNT) || knows(b, Task.SEEK)) l.add("finds +" + Math.round(100 * L_FIND * n) + " % of its gain");
        if (knows(b, Task.HERD)) l.add("herds " + Math.round(HERD_HEADS + L_HERD * n) + " heads");
        if (knows(b, Task.PACK)) l.add("carries +" + Math.round(100 * L_LOAD * n) + " %");
        if (knows(b, Task.DRAW) || knows(b, Task.RIDE)) l.add("+" + Math.round(100 * L_PACE * n) + " % pace");
        if (level >= 3) l.add("room for " + (level >= 5 ? "two more tasks" : "one more task"));
        return String.join("; ", l);
    }

    /** The GM's page: a trained animal given to the base. */
    static void gm(FalloutakPlugin pl, Player g) {
        List<Ui.Btn> b = new ArrayList<>();
        for (Kind k : KINDS.values())
            b.add(btn(k.name, "a head more, knowing what you tick (up to " + k.most + ")", x -> {
                List<Ui.In> in = new ArrayList<>();
                for (Task t : k.can) in.add(Ui.In.bool(t.name(), Component.text("It can " + t.word)).initial(false).build());
                in.add(Ui.In.numberRange("level", Component.text("Its level"), 1, LEVELS).step(1f).initial(1f).build());
                Menus.ask(x, "A trained " + k.one(), "", in, Menus.form("Give", "to the base", (v, y) -> {
                    List<Task> ts = new ArrayList<>();
                    for (Task t : k.can) if (Boolean.TRUE.equals(v.getBoolean(t.name()))) ts.add(t);
                    Beast a = give(pl.production, pl.base, k, ts);
                    if (v.getFloat("level") != null) a.level = Math.max(1, Math.min(LEVELS, Math.round(v.getFloat("level"))));
                    pl.production.save();
                    say(y, text(a, "") + ": in the base.");
                    tellGm("a trained animal for the base: " + text(a, ""));
                }), y -> gm(pl, y));
            }));
        Menus.menu(g, "Give a trained animal", List.of(line("It joins the herd and the trained ones.", NamedTextColor.GRAY)), b, Menus::gm);
    }

    // ------------------------------------------------------------------ in the fight
    /** Q in a fight: a beast of his on the field sent at somebody, called to heel, or let go its own way. */
    static void fightButtons(Player p, Battle.State s, List<Ui.Btn> b) {
        if (s == null || s.fight == null) return;
        List<UUID> all = pack(s.fight, p.getUniqueId());
        if (all.size() > 1) {   // the 214th: *"I have expected this to be already default"*
            int ap = 0;
            boolean heel = true;
            for (UUID u : all) { ap = Math.max(ap, wordAp(pl.character(p), s.fight.targets.get(u))); heel &= s.fight.targets.get(u).heel; }
            boolean held = heel;
            b.add(btn("All " + all.size() + " of yours: attack ...", ap + " AP for all: they go for the one you point at until he is down", x -> targets(x, null)));
            b.add(btn("All " + all.size() + " of yours: " + (held ? "go" : "heel"), ap + " AP for all", x -> { say(x, pl.battle.orderAll(x, null, !held)); Menus.fightActions(x); }));
        }
        for (Map.Entry<UUID, Battle.Target> e : s.fight.targets.entrySet()) {
            Battle.Target t = e.getValue();
            if (!p.getUniqueId().equals(t.beastOf) || t.dead || t.escaped) continue;
            int ap = wordAp(pl.character(p), t);
            b.add(btn(t.name + ": attack ...", ap + " AP: it goes for the one you point at until he is down", x -> targets(x, e.getKey())));
            b.add(btn(t.name + (t.heel ? ": go" : ": heel"), ap + " AP: " + (t.heel ? "it picks its own prey again" : "it stays by you and goes only for who comes within " + Txt.f(HEEL) + " blocks"),
                    x -> { say(x, pl.battle.orderBeast(x, e.getKey(), null, !t.heel)); Menus.fightActions(x); }));
        }
    }

    private static void targets(Player p, UUID beast) {
        Battle.State s = pl.battle.state(p);
        if (s == null || s.fight == null) { Menus.actions(p); return; }
        List<Ui.Btn> b = new ArrayList<>();
        for (Map.Entry<UUID, Battle.Target> e : s.fight.targets.entrySet()) {
            Battle.Target t = e.getValue();
            if (t.ally || !t.inFight() || t.wheels != null) continue;
            b.add(btn(t.name, "attack it", x -> { say(x, beast == null ? pl.battle.orderAll(x, e.getKey(), false) : pl.battle.orderBeast(x, beast, e.getKey(), false)); Menus.fightActions(x); }));
        }
        Menus.menu(p, "Attack whom?", List.of(line("It goes for that one until he is down.", NamedTextColor.GRAY)), b, Menus::fightActions);
    }
}
