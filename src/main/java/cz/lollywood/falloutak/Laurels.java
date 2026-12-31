package cz.lollywood.falloutak;

import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.ListIterator;
import java.util.Map;
import java.util.Random;
import java.util.function.IntSupplier;

/**
 * WHAT THE ACHIEVEMENTS OF THE OLDER GAMES DO HERE (RULED 11-12: *"every new started game needs to specify what each achivement does in its system"*; 11-12: *"for automatable things, this should
 * be there and players would only need to remember the things which need their active use"*; the 163rd: his and Spoke's are accepted, the others are asked again). The effects and their texts come
 * with {@code data/achievements.json} (LollyWood-Lore {@code _tools/fallout_achievements_json.py}, its table FALLOUT); here is what the plugin does with them, each by its id, called where its rule
 * acts. A bonus of an older game's d20 (+2) or d10 (+1) is 10 % here; the rest of the numbers [mine].
 * <ul>
 * <li><b>numbers on him</b> ({@link #FIXED}): HP, AC, poison, his name with people;</li>
 * <li><b>a fight</b>: {@link #toHit}, {@link #covered} (no crit behind cover), {@link #thrown} and {@link #strays} (what he throws), {@link #fire}, {@link #retreat};</li>
 * <li><b>the next roll</b> ({@link #roll}, {@link #talkRoll}): the best there is, the average, a fate point's +10, a miss or a critical failure rolled again;</li>
 * <li><b>the base and the road</b>: {@link #work} (research, production), {@link #boot} (his hunt), {@link #talk}, {@link #recruit}, {@link #guard}, {@link #quest};</li>
 * <li><b>what is counted</b>: once a session or a game ({@link #spent}), the XP of each session (Chronicler), XP frozen for three (Power Creep), fate points a level.</li>
 * </ul>
 */
final class Laurels {
    private Laurels() {}

    static final String QUIET = "quiet", MODES = "the-quiet-and-the-mad", MAD = MODES + ":Mad Morik", STILL = MODES + ":Quiet Morik";
    /** An older game's bonus here; the small ones. */
    static final int TEN = 10, FIVE = 5;
    /** No ally within this many blocks: alone [mine]. */
    static final double NEAR = 48;
    /** Real minutes of planning; sessions without XP; game hours his HP are pledged. */
    static final int PLANNING_MIN = 30, FROZEN = 3, PLEDGED_H = 24;

    static boolean has(Character c, String id) { return c != null && Achievements.find(c, id) != null; }

    static boolean on(Character c, String id) { Achievements.Fx f = c == null ? null : Achievements.find(c, id); return f != null && Achievements.isOn(c, f); }

    // ------------------------------------------------------------------ numbers on him
    static final Map<String, Map<String, Double>> FIXED = Map.of(
            "praise-the-sun", Map.of("hp_max", 2.0),
            "not-even-once", Map.of("ac", 10.0),
            "et-tu-brute", Map.of("poison_res", 10.0),
            "hopebringer", Map.of(Standing.ELITES, 5.0, Standing.UNDERWORLD, 5.0),
            "started-blasting", Map.of("sequence", 3.0),
            "whos-the-boss", Map.of());

    /** Does its number stand now: "until a character of his dies for the first time". */
    private static boolean stands(Character c, String id) { return has(c, id) && !(id.equals("not-even-once") && c.diedOnce); }

    static void sync(Character c) {
        c.effects.removeIf(e -> e.slot().startsWith(Achievements.A_SLOT) && FIXED.containsKey(e.slot().substring(Achievements.A_SLOT.length())) && !stands(c, e.slot().substring(Achievements.A_SLOT.length())));
        for (Map.Entry<String, Map<String, Double>> e : FIXED.entrySet())
            if (stands(c, e.getKey()) && c.effects.stream().noneMatch(x -> x.slot().equals(Achievements.A_SLOT + e.getKey())))
                c.add(new Character.Effect("Achievement: " + Achievements.find(c, e.getKey()).name(), "achievement", Achievements.A_SLOT + e.getKey(), true, e.getKey().equals("whos-the-boss") ? new int[]{0, 0, 1, 0, 0, 0, 0} : new int[7], new LinkedHashMap<>(e.getValue()), 0, null, 100));
    }

    /** His final death: the first one ends "Not Even Once" for every character after him. */
    static void died(Character c) { c.diedOnce = true; if (!Achievements.holder(c).isEmpty()) sync(c); }

    // ------------------------------------------------------------------ Arag's (accepted 12-28; the effects told him, the 235th: "Rest written achievements seem fine")
    /** His creatures killed a percent of damage here [mine]; the most, his own number (the 235th: the original's cap *"based on the exact number"*). */
    static final int A_PERCENT = 100, MEGA = 6678;
    /** Foes that make a great battle; km a march that are "large distances"; the chance of a stranger's gift a session, %; of one more stack in what he opens, % (a tenth of four) [mine]. */
    static final int GREAT = 10, GIFT = 25, STACK = 40;
    static final double FAR_KM = 10;

    /** BEST GAMEPLAY EVER: +10 to every skill while he is tired; SAVING THE RP: +10 Rhetorics drunk. */
    static double skill(Character c, String skill) {
        if (c.person == null || c.person.isEmpty() || Rules.HIDDEN.contains(skill)) return 0;
        return (has(c, "best-gameplay-ever") && c.stageNow(Rules.Stat.SLEEP) != null ? TEN : 0) + (skill.equals("Rhetorics") && has(c, "saving-the-rp") && Feats.drunk(c) ? TEN : 0)
                + (skill.equals("Rhetorics") && c.ridiculous > System.currentTimeMillis() ? Capers.RIDICULE : 0) + (skill.equals("Rhetorics") ? Hearts.sweet(c) : 0);
    }

    static int kills(Character c) { return Achievements.sessions.kills.getOrDefault(Achievements.holder(c), 0); }

    /** MEGAKILLS: whom he laid low, in this game, whatever character he played. */
    static void killed(Character c, int n) { if (n > 0 && has(c, "megakills")) Achievements.sessions.kills.merge(Achievements.holder(c), n, Integer::sum); }

    static int megaPercent(Character c) { return has(c, "megakills") ? Math.min(MEGA, kills(c) / A_PERCENT) : 0; }

    static double mega(Character c) { return 1 + megaPercent(c) / 100.0; }

    /** THE UNIVERSITY WON'T DIE: AC in the first round of a boss fight or a great battle. */
    static int university(Character c, Battle.State s) { return s != null && s.fight != null && s.fight.round == 1 && has(c, "the-university-wont-die") && great(s.fight) ? TEN : 0; }

    /** Ten foes and more, or one of them as strong as the whole party (the crews' measure: the harm he does before he falls). */
    static boolean great(Battle.Fight f) {
        if (f.great != null) return f.great;
        double best = 0, ours = 0;
        int n = 0;
        for (Battle.Target t : f.targets.values()) if (!t.ally && !t.dead && t.wheels == null) { n++; best = Math.max(best, Battle.killXp(t) / (double) Rules.KILL_XP); }
        if (n < GREAT && Menus.pl != null) for (java.util.UUID u : f.players) { Player q = Bukkit.getPlayer(u); if (q != null) ours += Crews.harm(Menus.pl.character(q), null); }
        return f.great = n >= GREAT || ours > 0 && best >= ours;
    }

    /** CARTOGRAPHER: the party with him marches in a tenth less time. */
    static double pace(List<Character> cs) { return cs.stream().anyMatch(c -> !c.dead && has(c, "cartographer")) ? 1 / 0.9 : 1; }

    /** A DUNGEON IS NOT THE PLACE TO GET FREE MONEY: a tenth more of what he finds: a stack more now and then, a tenth of a scavenge. */
    static int stack(Character c, Random rnd) { return has(c, "a-dungeon-is-not-the-place-to-get-free-money") && rnd.nextInt(100) < STACK ? 1 : 0; }

    static double finds(Character c) { return has(c, "a-dungeon-is-not-the-place-to-get-free-money") ? 1.1 : 1; }

    /** MASTER BUILDER on the crew: a building takes a tenth less work. */
    static double builds(Production.Recipe r, java.util.Collection<Production.Worker> crew) {
        return r.builds != null && crew.stream().anyMatch(w -> w.id().startsWith("pc:") && w.sheet() != null && has(w.sheet(), "master-builder")) ? 0.9 : 1;
    }

    /** DIVINE SUPPORT: what the others' hands heal in him is doubled. */
    static double helped(Character c, Character by) { return by != null && by != c && has(c, "divine-support") ? 2 : 1; }

    /** ... and a stranger's gift now and then: one of these, a session in four. */
    static final List<String> GIFTS = List.of("gear:Stimpak", "gear:Stimpak", "chem:Rad-X", "chem:RadAway", "chem:Morphine", "gear:Adrenaline");

    static String gift(Character c, Random rnd) { return has(c, "divine-support") && rnd.nextInt(100) < GIFT ? GIFTS.get(rnd.nextInt(GIFTS.size())) : ""; }

    /** TRIP TO THE WEST: alone, a long march mostly to the west: until he turns back he cannot die for good; when he turns back, something terrible happens in the west (the GM's). */
    static void marches(Character c, boolean alone, double di, double dj, double km) {
        if (!has(c, "trip-to-the-west")) return;
        if (alone && dj < 0 && -dj >= Math.abs(di) && (km >= FAR_KM || c.west)) { c.west = true; return; }
        if (!c.west) return;
        c.west = false;
        Menus.tellGm("Trip to the West: " + c.name + " comes back from the west: a catastrophe happens there now (yours to play).");
    }

    /** His final death on that way: it does not take him. */
    static boolean spared(Character c) {
        if (!c.west || !has(c, "trip-to-the-west")) return false;
        c.revived();
        c.hp = 1;
        c.bleeding = 0;
        if (c.survival.getOrDefault(Rules.Stat.BLOOD, 100.0) < c.max(Rules.Stat.BLOOD) / 2) c.survival.put(Rules.Stat.BLOOD, c.max(Rules.Stat.BLOOD) / 2);
        Menus.tellGm("Trip to the West: " + c.name + " would have died for good, alone on his way west: he lives.");
        return true;
    }

    /** Mad Morik or Quiet Morik: the one he turns on turns the other off. */
    static void only(Character c, Achievements.Fx f) { if (f.id().startsWith(MODES)) c.effects.removeIf(e -> e.slot().startsWith("achievement:" + MODES) && !e.slot().equals(f.slot())); }

    // ------------------------------------------------------------------ a fight
    /** The terms his achievements add to an attack's chance. */
    static void toHit(Player p, Battle.State s, Character c, Map<String, Integer> extra) {
        Battle.Fight f = s == null ? null : s.fight;
        if (has(c, "give-it-5-minutes") && f != null && opener(f)) extra.put("Give It 5 Minutes", TEN);
        if (has(c, "forever-alone") && alone(p, f)) extra.put("Forever Alone", FIVE);
    }

    /** The first round of a fight his side began: an ambush, an attack out of a talk. */
    static boolean opener(Battle.Fight f) { return f.round == 1 && !f.enemiesFirst && (f.ambush || f.forced); }

    /** Nobody of his near: no other player's character, no ally in the fight. */
    static boolean alone(Player p, Battle.Fight f) {
        if (p == null) return true;
        for (Player q : Bukkit.getOnlinePlayers())
            if (!q.equals(p) && q.getWorld().equals(p.getWorld()) && q.getLocation().distance(p.getLocation()) <= NEAR && Menus.pl != null && Menus.pl.characters.containsKey(q.getUniqueId()) && !Menus.pl.character(q).dead) return false;
        if (f != null) for (Battle.Target t : f.targets.values()) if (t.ally && !t.dead && !t.escaped) return false;
        return true;
    }

    /** Quiet Morik attacks nobody. */
    static String refuses(Character c) { return on(c, STILL) ? "Quiet Morik does not attack (the sheet, Achievements: switch him off)" : ""; }

    /** Mad Morik takes no cover: neither a shield nor his stance. */
    static boolean open(Character c) { return on(c, MAD); }

    /** The AC of his stance: none for Mad Morik; The University Won't Die's first round. */
    static int stanceAc(Character c, Battle.State s) { return (open(c) ? 0 : Rules.STANCE_AC[s.stance()]) + university(c, s) + (Capers.rule("dodge") ? Math.max(0, s.carry) : 0); }

    /** What Mad Morik and MacGyver add to hit, for the attacks that do not count {@code to_hit} themselves. */
    static int edge(Character c) { return (int) Math.round(c.effects.stream().filter(e -> e.slot().startsWith("achievement:")).mapToDouble(e -> e.other().getOrDefault("to_hit", 0.0)).sum()); }

    /** A critical shot at him: its degree, 0 behind cover. */
    static int shielded(Player p, Character c, Location eye, int degree, StringBuilder log) {
        if (!covered(p, c, eye)) return degree;
        log.append(" Behind the Tree: the crit is a plain hit.");
        return 0;
    }

    /** BEHIND THE TREE: a block near him hides his legs from the shooter while his head shows: no crit on him. */
    static boolean covered(Player p, Character c, Location eye) { return has(c, "behind-the-tree") && !open(c) && behind(p, eye); }

    static boolean behind(Player p, Location eye) {
        if (eye == null || !eye.getWorld().equals(p.getWorld())) return false;
        double dx = eye.getX() - p.getLocation().getX(), dz = eye.getZ() - p.getLocation().getZ(), d = Math.hypot(dx, dz);
        if (d < 2.5) return false;   // hand to hand there is no tree between them
        for (double k = 0.6; k <= 1.9; k += 0.4) {
            Location at = p.getLocation().clone().add(dx / d * k, 0.4, dz / d * k);
            if (at.getBlock().getType().isSolid() && !at.getBlock().equals(p.getLocation().getBlock())) return true;
        }
        return false;
    }

    /** EZ: what he throws strikes harder: 1d6. */
    static int thrown(Character c, boolean thrown, Random rnd) { return thrown && has(c, "ez") ? 1 + rnd.nextInt(6) : 0; }

    /** EZ: a throw that missed strikes the ally nearest to its target (another player's character or one who fights for them), or nobody. */
    static LivingEntity strays(Player p, Battle.State s, Character c, boolean thrown, LivingEntity target, double reach) {
        if (!thrown || !has(c, "ez") || s.fight == null) return null;
        List<LivingEntity> l = new ArrayList<>();
        for (java.util.UUID u : s.fight.players) { Player q = Bukkit.getPlayer(u); if (q != null && !q.equals(p) && !q.isDead()) l.add(q); }
        for (Map.Entry<java.util.UUID, Battle.Target> t : s.fight.targets.entrySet())
            if (t.getValue().ally && !t.getValue().dead && !t.getValue().escaped && Bukkit.getEntity(t.getKey()) instanceof LivingEntity le && !le.equals(target)) l.add(le);
        l.removeIf(x -> !x.getWorld().equals(p.getWorld()) || x.getLocation().distance(p.getLocation()) > reach);
        return l.stream().min(java.util.Comparator.comparingDouble(x -> x.getLocation().distance(target.getLocation()))).orElse(null);
    }

    /** HOŘÍ LES, UŽ ZASE: double damage by his fire; the GM hears that it spreads. */
    static int fire(Character c, boolean fire, int dmg) { return fire && has(c, "hori-les-uz-zase") ? 2 * dmg : dmg; }

    static void spreads(Character c, boolean fire) { if (fire && has(c, "hori-les-uz-zase")) Menus.tellGm(c.name + "'s fire spreads to one more (Hoří les, už zase): you pick: an ally, the loot, the forest."); }

    /** EXPLOSIVE RETREAT: he set something that explodes: two steps more. */
    static int retreat(Character c, Data.TrapDef def) { return has(c, "explosive-retreat") && def.kind().equals("Mines") ? 2 : 0; }

    /** ET TU, BRUTE?: a stray shot of his own side finds him harder. */
    static int brute(Character c, boolean ownSide) { return ownSide && has(c, "et-tu-brute") ? -TEN : 0; }

    // ------------------------------------------------------------------ his next roll
    static final String BEST = "best", AVERAGE = "average", FATE = "fate", AGAIN = "again", RECRIT = "recrit";

    /** What the next roll of his is, in words, or "". */
    static String armed(Character c) {
        if (planned(c)) return "your next attack or talk rolls the best there is";
        return switch (c.nextRoll) {
            case BEST -> "your next attack is a sure critical hit";
            case AVERAGE -> "your next attack or talk takes the average: 50";
            case FATE -> "+" + TEN + " to your next attack or talk";
            case AGAIN -> "your next miss is rolled again";
            case RECRIT -> "your next critical failure is rolled again";
            default -> "";
        };
    }

    private static boolean planned(Character c) { return c.planningSince > 0 && System.currentTimeMillis() - c.planningSince >= PLANNING_MIN * 60_000L; }

    /** An attack's roll with what he armed: Too Much Prep's best (a 1, then a critical at its worst degree for the target), The Calculator's 50, a fate point, a second roll. {@code log} hears of it. */
    static Combat.Roll roll(Character c, int chance, double cc, int part, int luck, int better, boolean jinxed, IntSupplier d100, StringBuilder log) {
        if (c == null || !Combat.fate.isEmpty()) return Combat.roll(chance, cc, part, luck, better, jinxed, d100);
        Combat.Roll said = Capers.forced(c, chance, cc, part, luck, better, d100, log);   // the 236th: Loaded Dice
        if (said != null) return said;
        if (Capers.right(c, chance)) { int[] k = {0}; log.append(" (the right crit at the right time)"); return Combat.roll(Math.max(1, chance), 100, part, luck, better, false, () -> k[0]++ < 2 ? 1 : 100); }
        if (c.nextRoll.equals(BEST)) { c.nextRoll = ""; int[] k = {0}; log.append(" (a free hand: a sure critical hit)"); return Combat.roll(Math.max(1, chance), 100, part, luck, better, false, () -> k[0]++ < 2 ? 1 : d100.getAsInt()); }
        if (planned(c)) {
            c.planningSince = 0;
            log.append(" (Too Much Prep: the best there is)");
            int[] k = {0};
            return Combat.roll(chance, cc, part, luck, better, false, () -> k[0]++ < 2 ? 1 : 100);
        }
        if (c.nextRoll.equals(AVERAGE)) { c.nextRoll = ""; log.append(" (The Calculator: the average)"); return Combat.roll(chance, cc, part, luck, better, false, () -> 50); }
        if (c.nextRoll.equals(FATE)) { c.nextRoll = ""; log.append(" (a fate point: +" + TEN + ")"); return Combat.roll(chance + TEN, cc, part, luck, better, jinxed, d100); }
        Combat.Roll r = Combat.roll(chance, cc, part, luck, better, jinxed, d100);
        if (c.nextRoll.equals(AGAIN) && !r.hit() || c.nextRoll.equals(RECRIT) && r.critFail()) {
            log.append(c.nextRoll.equals(AGAIN) ? " (a soul for it: rolled again after " : " (two fate points: rolled again after ").append(r.d100()).append(")");
            c.nextRoll = "";
            return Combat.roll(chance, cc, part, luck, better, jinxed, d100);
        }
        return r;
    }

    /** A talk's d100 the same way: {the chance's bonus, the roll, 0 = the dice's own}. */
    static int[] talkRoll(Character c) {
        if (c == null) return new int[]{0, 0};
        if (planned(c)) { c.planningSince = 0; return new int[]{0, 1}; }
        int said = Capers.forced(c, 0);
        if (said > 0) return new int[]{0, said};
        if (c.nextRoll.equals(AVERAGE)) { c.nextRoll = ""; return new int[]{0, 50}; }
        if (c.nextRoll.equals(FATE)) { c.nextRoll = ""; return new int[]{TEN, 0}; }
        return new int[]{0, 0};
    }

    // ------------------------------------------------------------------ the base and the road
    /** Research and production: Quiet Morik, Elfské národní obrození's subjects, Five Centimetres' double up to the average of those he works with. */
    static double work(Production.Worker w, Production.Recipe r, java.util.Collection<Production.Worker> with) {
        if (w == null || !w.id().startsWith("pc:") || w.sheet() == null) return 0;
        Character c = w.sheet();
        double b = c.other(QUIET);
        if (r != null && r.inputs.stream().anyMatch(i -> i.type.equals("Salvage") && !i.tool)) b += Capers.before(c);   // Planet Dirt (the 237th): what is left of the old world taken apart
        if (!Research.isJob(r)) return b;
        if (Research.cardOf(r) != null && Menus.pl != null && Menus.pl.production != null && Menus.pl.production.research.containsKey(Research.cardOf(r).id) && Menus.pl.production.research.get(Research.cardOf(r).id).find > 0) b += Capers.before(c);   // ... a find studied
        if (has(c, "suplik-plny-prototypu")) b += TEN;   // Šuplík plný prototypů: to invent anything new
        Research.Card card = Research.cardOf(r);
        if (has(c, "elfske-narodni-obrozeni") && card != null && card.lines.stream().anyMatch(GREEN::contains)) b += TEN;
        if (has(c, "five-centimetres") && with != null) {
            double own = w.skill(r.skill), avg = with.stream().filter(o -> o != null && !o.id().equals(w.id())).mapToDouble(o -> o.skill(r.skill)).average().orElse(0);
            if (avg > own) b += Math.min(own, avg - own);
        }
        return b;
    }

    /** The research of plants and of people [mine: the cards' lines]. */
    static final java.util.Set<String> GREEN = java.util.Set.of("plants", "food", "captives");

    /** TRAP WORKS: what is in his empty trap. */
    static final List<String> BOOTS = List.of("an old boot", "a rusty tin", "half an umbrella", "a doll's head", "a parking ticket of 2019", "a garden gnome", "someone else's trap");
    static final String BOOT = "Salvage|1|1|Junk";

    static String boot(Character c, String activity, boolean empty, Random rnd) { return activity.equals("hunt") && empty && has(c, "trap-works") ? BOOTS.get(rnd.nextInt(BOOTS.size())) : ""; }

    /** A talk with people of this kind. */
    static int talk(Character c, String kind) {
        return (has(c, "trust-no-one") ? -TEN : 0) + (kind != null && kind.startsWith("creature:") && has(c, "join-the-dark-side") ? TEN : 0)
                - (has(c, "little-putin") && kind != null && !c.metKinds.contains(kind) ? TEN : 0);
    }

    /** Talking a captive into joining: he was beaten or gave up; Founder: anybody. */
    static int recruit(Character c) { return (has(c, "if-you-cant-beat-them-join-them") ? FIVE : 0) + (has(c, "founder") ? TEN : 0) - (has(c, "trust-no-one") ? TEN : 0) - (has(c, "little-putin") ? TEN : 0); }

    /** DEAD EVIDENCE: the guards' Survival while a holder of it is in the base. */
    static double guard(FalloutakPlugin pl) {
        if (pl == null) return 0;
        for (Character c : pl.characters.values()) if (!c.dead && !c.outside && has(c, "dead-evidence")) return TEN;
        return 0;
    }

    static void avenged(Character c, String who) { if (has(c, "dead-evidence")) Menus.tellGm("Dead Evidence: " + who + " died by " + c.name + "'s hand: his kin will avenge him (yours to play)."); }

    /** KONEC DOBRÝ, VŠECHNO DOBRÉ: a check of a quest begun in an earlier session. */
    static int quest(Character c, int begun) { return has(c, "konec-dobry-vsechno-dobre") && begun < Achievements.sessions.count ? TEN : 0; }

    /** HOPEBRINGER: the roll that brings him back is made twice. */
    static boolean twice(Character c) { return has(c, "hopebringer"); }

    // ------------------------------------------------------------------ what is counted
    static String key(Character c, String id) { return Achievements.holder(c) + "|" + id; }

    /** Why it cannot be used now: its session's or its game's use is gone; "" when it can. */
    static String spent(Character c, Achievements.Fx f) {
        Integer at = f.limit().isEmpty() ? null : Achievements.sessions.used.get(key(c, f.id()));
        return at == null || f.limit().equals("session") && at < Achievements.sessions.count ? "" : "used this " + f.limit();
    }

    static void count(Character c, Achievements.Fx f) {
        if (f.limit().isEmpty()) return;
        Achievements.sessions.used.put(key(c, f.id()), Achievements.sessions.count);
        if (Menus.pl != null) Achievements.saveSessions(Menus.pl);
    }

    /** XP he gains: none while Power Creep froze it; a session's sum kept for the Chronicler (the last five). */
    static long xp(Character c, long n) {
        if (n <= 0) return n;
        if (c.xpFrozenUntil > Achievements.sessions.count) return 0;
        if (has(c, "chronicler")) {
            c.sessionXp.merge(Achievements.sessions.count, n, Long::sum);
            c.sessionXp.keySet().removeIf(k -> k < Achievements.sessions.count - 4);
        }
        return n;
    }

    /** The GM took his chronicle of a session: a tenth of its XP. */
    static String chronicle(Character c, int session) {
        Long n = c.sessionXp.remove(session);
        if (n == null) return "! no XP of session " + session;
        long tenth = Math.max(1, Math.round(n * 0.1));
        String up = c.gainXp(tenth);
        c.sessionXp.computeIfPresent(Achievements.sessions.count, (k, v) -> v - tenth <= 0 ? null : v - tenth);   // the reward itself is no session's XP
        return c.name + "'s chronicle of session " + session + ": +" + tenth + " XP" + (up.isEmpty() ? "." : ". " + up);
    }

    static int fate(Character c) { return Math.max(0, c.level - c.fateSpent); }

    // ------------------------------------------------------------------ the uses that do something by themselves
    /** What a use does at once; "" = the GM's to play out; "! why not". */
    static String use(Character c, Achievements.Fx f) {
        switch (f.id()) {
            case "too-much-prep" -> {
                if (c.planningSince > 0) return "! you are planning already: " + state(c, f);
                c.planningSince = System.currentTimeMillis();
                return "the planning begins; after " + PLANNING_MIN + " minutes your next attack or talk rolls the best there is";
            }
            case "the-calculator" -> { return arm(c, AVERAGE); }
            case "power-creep" -> {
                if (c.xpFrozenUntil > Achievements.sessions.count) return "! your XP is frozen already";
                c.xpFrozenUntil = Achievements.sessions.count + FROZEN;
                return "no XP for " + FROZEN + " sessions; one event of the story changes: tell the GM which";
            }
            default -> { return ""; }
        }
    }

    static String arm(Character c, String what) {
        if (!armed(c).isEmpty()) return "! first: " + armed(c);
        c.nextRoll = what;
        return armed(c);
    }

    /** I'VE SOLD MY SOUL: half his maximum HP for a day; what for is up to him. */
    static String pledge(Character c) {
        if (c.effects.stream().anyMatch(e -> e.slot().equals(PLEDGE))) return "! your HP are pledged already";
        int half = c.hpMax() / 2;
        if (half < 1 || c.hp < 1) return "! nothing left to give";
        c.add(new Character.Effect("Achievement: a sold soul", "achievement", PLEDGE, false, new int[7], new LinkedHashMap<>(Map.of(PLEDGED, (double) -half)), PLEDGED_H, null, 100));
        c.hp = Math.min(c.hp, c.hpMax());
        return "HP −" + half + " at most for " + PLEDGED_H + " h";
    }

    static final String PLEDGE = Achievements.A_SLOT + "pledge", PLEDGED = "hp_pledged";   // hp_max counts the permanent effects alone

    /** UPSIDE-DOWN SOCIETY: every number of a passing effect changes its sign. */
    static String flip(Character c, Character.Effect e) {
        for (ListIterator<Character.Effect> it = c.effects.listIterator(); it.hasNext(); ) {
            if (it.next() != e) continue;
            int[] m = e.mods().clone();
            for (int i = 0; i < m.length; i++) m[i] = -m[i];
            Map<String, Double> o = new LinkedHashMap<>();
            e.other().forEach((k, v) -> o.put(k, -v));
            it.set(new Character.Effect(e.name() + " (upside down)", e.source(), e.slot(), e.permanent(), m, o, e.hoursLeft(), e.next(), e.condition()));
            return e.name() + " turns upside down";
        }
        return "! that effect is gone";
    }

    static List<Character.Effect> passing(Character c) {
        return c.effects.stream().filter(e -> !e.permanent() && !e.worn() && !e.source().equals("achievement") && (e.other().values().stream().anyMatch(v -> v != 0) || java.util.Arrays.stream(e.mods()).anyMatch(v -> v != 0))).toList();
    }

    /** KURVA KDE JE DĚDA: he lives, an attribute lower for good. */
    static String survives(Character c, int attr) {
        if (!c.dead) return "! he is not dead";
        c.dead = false;
        c.revived();
        c.hp = 1;
        c.bleeding = 0;
        int[] m = new int[7];
        m[attr] = -1;
        c.add(new Character.Effect("Survived his own death", "achievement", "achievement-death:" + System.nanoTime(), true, m, new LinkedHashMap<>(), 0, null, 100));
        return c.name + " survives his own death: " + Rules.SPECIAL[attr] + " −1 for good.";
    }

    // ------------------------------------------------------------------ the sheet
    /** What its row says in place of "use", or "". */
    static String state(Character c, Achievements.Fx f) {
        if (f.isSwitch()) return "";
        if (!spent(c, f).isEmpty()) return "used";
        return switch (f.id()) {
            case "too-much-prep" -> c.planningSince <= 0 ? "" : planned(c) ? "READY" : "in " + Math.max(1, PLANNING_MIN - (System.currentTimeMillis() - c.planningSince) / 60_000L) + " min";
            case "fate-point" -> fate(c) + " left";
            case "megakills" -> kills(c) + " laid low: +" + megaPercent(c) + " %";
            case "trip-to-the-west" -> c.west ? "on his way west" : "";
            case "loaded-dice" -> c.on("loaded") ? "ON" : "off";
            case "right-crit" -> c.on("rightCrit") ? "ON" : "off";
            case "damn-elevator" -> c.on("jinx") ? "ON" : "off";
            case "rules-first" -> Capers.ruled() == null ? "" : Capers.ruled().name();
            case "maxie-for-empress" -> Achievements.sessions.backs.containsKey(Achievements.holder(c)) ? "backs " + Achievements.sessions.backs.get(Achievements.holder(c)) : "auto";
            case "power-creep" -> c.xpFrozenUntil > Achievements.sessions.count ? "XP frozen: " + (c.xpFrozenUntil - Achievements.sessions.count) : "";
            default -> "";
        };
    }

    /** The buttons of those that need more than "use"; true when they are set here. */
    static boolean buttons(Player viewer, Character c, Achievements.Fx f, Runnable reopen, List<Ui.Btn> b) {
        switch (f.id()) {
            case "fate-point" -> {
                if (fate(c) >= 1) b.add(btn("Fate Point: +10 to the next roll", "one of your " + fate(c) + ": your next attack or talk", c, f, reopen, () -> points(c, 1, FATE)));
                if (fate(c) >= 2) b.add(btn("Fate Point: roll a critical failure again", "two of your " + fate(c), c, f, reopen, () -> points(c, 2, RECRIT)));
                return true;
            }
            case "sold-my-soul" -> {
                if (c.effects.stream().anyMatch(e -> e.slot().equals(PLEDGE))) return true;
                String price = "for half your maximum HP, " + PLEDGED_H + " h";
                b.add(btn("Sell your soul: AP full again", price + " (in a fight)", c, f, reopen, () -> sell(c, () -> Menus.pl.battle.refill(viewer))));
                b.add(btn("Sell your soul: no Pain", price, c, f, reopen, () -> sell(c, () -> { c.survival.put(Rules.Stat.PAIN, 0.0); return "your Pain is gone"; })));
                b.add(btn("Sell your soul: the next miss again", price, c, f, reopen, () -> sell(c, () -> arm(c, AGAIN))));
                return true;
            }
            case "upside-down-society" -> {
                if (!spent(c, f).isEmpty() || passing(c).isEmpty()) return true;
                b.add(Menus.btn("Use: " + f.name(), f.text(), x -> {
                    List<Ui.Btn> l = new ArrayList<>();
                    for (Character.Effect e : passing(c)) l.add(btn(e.name(), "its opposite for " + Txt.f(e.hoursLeft()) + " h", c, f, reopen, () -> { String r = flip(c, e); if (!r.startsWith("!")) count(c, f); return r; }));
                    Menus.menu(x, f.name() + ": which effect?", List.of(Menus.line(f.text(), NamedTextColor.GOLD)), l, y -> reopen.run());
                }));
                return true;
            }
            default -> { return Capers.buttons(viewer, c, f, reopen, b); }
        }
    }

    static Ui.Btn btn(String name, String tip, Character c, Achievements.Fx f, Runnable reopen, java.util.function.Supplier<String> does) {
        return Menus.btn(name, tip, x -> {
            String r = does.get();
            Menus.say(x, r.startsWith("!") ? r : f.name() + ": " + r);
            if (!r.startsWith("!")) Menus.tellGm(c.name + " uses " + f.name() + ": " + r);
            reopen.run();
        });
    }

    static String points(Character c, int n, String what) {
        if (fate(c) < n) return "! " + fate(c) + " fate points left";
        String r = arm(c, what);
        if (!r.startsWith("!")) c.fateSpent += n;
        return r;
    }

    /** The price is paid only for something: {@code gets} says what, or "! why not". */
    static String sell(Character c, java.util.function.Supplier<String> gets) {
        if (c.effects.stream().anyMatch(e -> e.slot().equals(PLEDGE))) return "! your HP are pledged already";
        String got = gets.get();
        return got.startsWith("!") ? got : pledge(c) + "; " + got;
    }

    /** The GM's own on a player's page: a chronicle taken, a dead man who survives. */
    static void gmButtons(Character c, Runnable reopen, List<Ui.Btn> b) {
        Achievements.Fx ch = Achievements.find(c, "chronicler"), de = Achievements.find(c, "kurva-kde-je-deda");
        Capers.gmButtons(c, reopen, b);
        if (ch != null) for (Map.Entry<Integer, Long> e : c.sessionXp.entrySet())
            b.add(btn("GM: his chronicle of session " + e.getKey(), "he wrote it up: +10 % of its " + e.getValue() + " XP", c, ch, reopen, () -> chronicle(c, e.getKey())));
        if (de != null && c.dead) for (int i = 0; i < 7; i++) {
            int k = i;
            b.add(btn("GM: he survives, " + Rules.SPECIAL[i] + " −1", "his own death survived for a permanent penalty", c, de, reopen, () -> survives(c, k)));
        }
    }
}
