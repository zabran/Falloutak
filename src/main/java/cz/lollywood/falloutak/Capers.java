package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.function.IntSupplier;

/**
 * WHAT THE ACHIEVEMENTS' USES DO, SIMPLIFIED BY MAREK (the 236th, 12-28: *"I think a lot of these could be simplified"*). {@link Laurels} holds those that are numbers and rolls; here are the ones
 * that do something in the world or in a fight:
 * <ul>
 * <li><b>Kulička</b> any animal tamed at once, by that name from then on; <b>Krump</b> through a wall with a pickaxe, one time in ten somebody on the other side; <b>Kayak for Two</b>;</li>
 * <li><b>a fight</b>: Unconscious fighter's Charisma ({@link #wakes}), the taunt, Damn Elevator's worst failures, Free Hand's frenzy, Broken Cinematic, the gun that goes off by itself, Bad News;</li>
 * <li><b>the dice</b>: Loaded Dice (the GM sets each result: {@link #loaded}), The Right Crit;</li>
 * <li><b>a page to pick from</b>: the forgotten supply, the rule brought back ({@link #RULES}), the dark past, the casting call.</li>
 * </ul>
 * The numbers he did not give are mine, EXAMPLE.
 */
final class Capers {
    private Capers() {}

    static final String BALL = "Kulička";
    /** How far he sees an animal to call; how far a wall may be, how thick; one time in how many somebody waits; how near misfortune spreads; one shot in how many seconds of aiming goes off, %. */
    static final double CALL = 24, WALL = 5;
    static final int THICK = 12, WAITS = 10, AURA = 30, REFLEX = 2;
    /** Free Hand's damage; Bad News's round that sticks, %; the ridicule's minutes and points; the least chance that is still a chance (The Right Crit). */
    static final double FRENZY = 1.25;
    static final int NEWS_JAM = 5, RIDICULE_MIN = 2, RIDICULE = 20, HOPELESS = 25;
    static final int FILM_AP = 99;

    private static boolean has(Character c, String id) { return Laurels.has(c, id); }

    // ------------------------------------------------------------------ Kulička
    /** Is this foe an animal: no man, no machine, nobody who speaks. */
    static boolean animal(Battle.Target t) {
        if (t == null || t.machine || t.wheels != null || Battle.machine(t) || Harvest.SAPIENT.contains(t.foe)) return false;
        Arena.Foe f = Arena.FOES.get(t.foe);
        return Taming.tamable(t.foe) || f != null && !f.creature().isEmpty();
    }

    /** The animals he could call now: the enemies' in his fight that he sees, else the meeting's, else those bound at the base. {what to say → what it does}. */
    static Map<String, java.util.function.Supplier<String>> calls(FalloutakPlugin pl, Player p, Character c) {
        Map<String, java.util.function.Supplier<String>> m = new LinkedHashMap<>();
        Battle.State s = pl.battle.state(p);
        if (s != null && s.fight != null) {
            for (Map.Entry<UUID, Battle.Target> t : s.fight.targets.entrySet()) {
                Battle.Target x = t.getValue();
                Entity e = Bukkit.getEntity(t.getKey());
                if (x.dead || x.escaped || x.ally || !animal(x) || !(e instanceof LivingEntity le) || !e.getWorld().equals(p.getWorld()) || e.getLocation().distance(p.getLocation()) > CALL) continue;
                m.putIfAbsent(x.name, () -> inFight(pl, p, c, s, le, x));
            }
            return m;
        }
        for (Travel.Met k : Travel.scene) { String f = Taming.meetingKey(k); if (f != null) m.putIfAbsent(Taming.name(f) + " (met on the road)", () -> { Travel.scene.remove(k); return ball(pl, p, f); }); }
        if (pl.production != null) for (Production.Bound b : new ArrayList<>(pl.production.bound)) m.putIfAbsent(b.name + " (bound at the base)", () -> { pl.production.bound.remove(b); return ball(pl, p, b.key); });
        return m;
    }

    private static String inFight(FalloutakPlugin pl, Player p, Character c, Battle.State s, LivingEntity le, Battle.Target t) {
        long xp = Battle.killXp(t);
        String was = t.name;
        t.ally = t.paid = t.tamed = true;
        t.talking = t.flees = false;
        t.group = Npcs.group(Npcs.Side.PARTY);
        t.name = BALL;
        t.ball = p.getUniqueId();
        pl.battle.label(le, t);
        if (pl.roster != null) pl.roster.killAward(List.of(p), List.of(xp), was + " tamed in the fight");
        pl.battle.tell(s.fight, c.name + " looks at " + was + " and says: “" + BALL + "!” It comes to his hand and turns on its own.", NamedTextColor.GREEN);
        pl.battle.checkOver(p, s, c);
        return was + " is " + BALL + " now";
    }

    /** It is his: a taught animal by that name that goes with him, when its kind can be taught; else a head in the store's row; a kind without a row stays the GM's. */
    static String ball(FalloutakPlugin pl, Player p, String foe) {
        Taming.Into in = Taming.into(foe);
        Training.Kind kd = null;
        for (Training.Kind k : Training.KINDS.values()) if (foe.equals(k.foe()) || in != null && k.name().equals(in.name())) kd = k;
        if (kd != null && pl.production != null && pl.base != null) {
            Production.Beast b = Training.give(pl.production, pl.base, kd, List.of(Training.Task.FIGHT, Training.Task.GUARD));
            b.name = BALL;
            b.with = p.getUniqueId().toString();
            pl.production.save();
            return kd.an() + " tamed at once: its name is " + BALL + (Training.knows(b, Training.Task.FIGHT) ? ", it goes with you and into your fights" : ", it goes with you") + " (Actions, the animals)";
        }
        if (in != null && pl.base != null) { pl.base.addUnits("Livestock", in.tier(), in.rarity(), 1, List.of(in.name())); return in.name() + ": one more at the base, and it answers to " + BALL; }
        Menus.tellGm(p.getName() + "'s " + BALL + " is of a kind the base keeps no row for (" + foe + "): where it lives is yours.");
        return "it follows you and answers to " + BALL;
    }

    // ------------------------------------------------------------------ Krump
    /** The wall he looks at: the first solid block of it, or null. */
    static Block wall(Player p) {
        Location eye = p.getEyeLocation();
        Vector d = eye.getDirection();
        for (double k = 0.5; k <= WALL; k += 0.25) { Block b = eye.clone().add(d.clone().multiply(k)).getBlock(); if (b.getType().isSolid()) return b; }
        return null;
    }

    static String krump(FalloutakPlugin pl, Player p, Character c, Random rnd) {
        Battle.State s = pl.battle.state(p);
        if (s != null && s.enemyTurn) return "! their turn: wait";
        Block b = wall(p);
        if (b == null) return "! look at a wall within " + (int) WALL + " blocks";
        String had = "";
        if (!pickaxe(p)) { for (ItemStack left : p.getInventory().addItem(new ItemStack(Material.IRON_PICKAXE)).values()) p.getWorld().dropItem(p.getLocation(), left); had = "You reach behind you, and of course there is a pickaxe. "; }
        Vector d = p.getLocation().getDirection().setY(0);
        if (d.lengthSquared() < 1e-6) return "! look at a wall";
        boolean ew = Math.abs(d.getX()) >= Math.abs(d.getZ());
        int dx = ew ? (int) Math.signum(d.getX()) : 0, dz = ew ? 0 : (int) Math.signum(d.getZ()), y = p.getLocation().getBlockY(), n = 0, broken = 0;
        org.bukkit.World w = b.getWorld();
        int x = b.getX(), z = b.getZ();
        for (; n < THICK; n++, x += dx, z += dz) {
            Block lo = w.getBlockAt(x, y, z), hi = w.getBlockAt(x, y + 1, z);
            if (n > 0 && !lo.getType().isSolid() && !hi.getType().isSolid()) break;
            for (Block q : new Block[]{lo, hi}) if (q.getType().isSolid() && q.getType() != Material.BEDROCK && q.getType() != Material.BARRIER) { q.setType(Material.AIR); broken++; }
        }
        if (broken == 0) return "! this wall does not give way";
        Sfx.at(b.getLocation(), "explosion");
        Location end = new Location(w, x + 0.5, y, z + 0.5);
        String r = had + "Krump. The way is open: " + n + (n == 1 ? " block" : " blocks") + " through the wall" + (n >= THICK ? ", and still no end of it" : "");
        if (rnd.nextInt(WAITS) == 0) r += ". " + waits(pl, p, end, rnd);
        return r;
    }

    static boolean pickaxe(Player p) { for (ItemStack it : p.getInventory().getContents()) if (it != null && it.getType().name().endsWith("_PICKAXE")) return true; return false; }

    /** Who lives behind walls [mine]. */
    static final List<String> BEHIND = List.of("krtek", "spider", "dogs", "boar", "hornet");

    /** Somebody on the other side: he joins the fight there is, or one begins. */
    static String waits(FalloutakPlugin pl, Player p, Location at, Random rnd) {
        List<Arena.Foe> l = new ArrayList<>();
        for (String k : BEHIND) if (Arena.FOES.containsKey(k)) l.add(Arena.FOES.get(k));
        if (l.isEmpty()) return "";
        Arena.Foe foe = l.get(rnd.nextInt(l.size()));
        LivingEntity e = Arena.spawn(at.getWorld(), foe, at, foe.name());
        Battle.Target t = Arena.target(foe, foe.name(), rnd);
        t.group = Npcs.group(Npcs.Side.HOSTILE);
        Battle.State s = pl.battle.state(p);
        if (s != null && s.fight != null && !s.fight.over) {
            t.field = s.fight.field;
            s.fight.dummies.add(e.getUniqueId());
            s.fight.targets.put(e.getUniqueId(), t);
            pl.battle.label(e, t);
            pl.battle.tell(s.fight, "Behind the wall somebody was at home: " + foe.name() + " joins the fight.", NamedTextColor.RED);
        } else begin(pl, p, e, t, "Behind the wall somebody was at home: " + foe.name() + ".");
        return "Behind it: " + foe.name();
    }

    /** A fight where they stand, the party near him against one. */
    static void begin(FalloutakPlugin pl, Player p, LivingEntity e, Battle.Target t, String intro) {
        List<Player> party = new ArrayList<>();
        for (Player q : p.getWorld().getPlayers()) if (q.getLocation().distance(p.getLocation()) <= Npcs.RADIUS && q.getGameMode() != GameMode.SPECTATOR && !pl.battle.inBattle(q) && !pl.character(q).dead && (q.equals(p) || !q.hasPermission("falloutak.gm"))) party.add(q);
        Battle.Fight f = new Battle.Fight("the enemies");
        f.demo = false;
        f.field = org.bukkit.util.BoundingBox.of(p.getLocation(), Npcs.RADIUS + 16, 64, Npcs.RADIUS + 16);
        t.field = f.field;
        f.dummies.add(e.getUniqueId());
        f.targets.put(e.getUniqueId(), t);
        pl.battle.label(e, t);
        for (Player q : party) pl.battle.join(q, pl.character(q), f, true);
        f.started = true;
        pl.battle.tell(f, intro, NamedTextColor.RED);
        pl.battle.begin(f);
    }

    // ------------------------------------------------------------------ a fight
    /** UNCONSCIOUS FIGHTER: may he lie in the fight and roll for each turn, where another would be out of it? */
    static boolean fightsOn(Character c) { return c != null && !c.dead && has(c, "unconscious-fighter"); }

    /** What would keep him from this turn, in a word; "" when nothing does. */
    static String down(Character c, boolean lost) {
        return c.inArrest() ? "in clinical death" : c.unconscious() ? "unconscious" : lost ? "knocked out" : c.hp <= 0 ? "dying" : c.apMax() <= 0 ? "paralysed by pain" : "";
    }

    /** His turn comes and he is down: a d10 at most as high as his Charisma, and he fights on this turn. */
    static boolean wakes(Character c, boolean lost, IntSupplier d10, StringBuilder log) {
        if (!fightsOn(c)) return false;
        String why = down(c, lost);
        if (why.isEmpty()) return false;
        int ch = Math.max(1, c.attr(Rules.C, true)), d = d10.getAsInt();
        boolean ok = Rules.attributeRoll(ch, d) || Feats.breaks(c);   // the 212th: his Luck may mend it
        log.append("Unconscious fighter, ").append(why).append(": Charisma ").append(ch).append(", rolled ").append(d).append(ok ? ": he fights on as if nothing had happened." : ": this time he stays down.");
        return ok;
    }

    /** The AP of his body without what lies on it now (the pain, the poison): Unconscious fighter's "normal AP". */
    static int fullAp(Character c) { return Math.max(c.apMax(), Rules.ap(c.attrs(true)) + (int) Math.round(c.other("ap"))); }

    /** Does somebody's misfortune reach this place. */
    static boolean elevator(Battle b, Location at) {
        for (Player q : at.getWorld().getPlayers()) if (q.getLocation().distance(at) <= AURA && b.pl.characters.containsKey(q.getUniqueId()) && b.pl.character(q).jinx && has(b.pl.character(q), "damn-elevator")) return true;
        return false;
    }

    static final int WORST = 5;

    /** DAMN ELEVATOR: a critical failure near him is the worst there is. */
    static int misfortune(Battle b, Location at, int degree) { return elevator(b, at) ? Math.max(degree, WORST) : degree; }

    /** ... an animal's strike too: it hits itself, a quarter of its HP. What to say. */
    static String curse(Battle b, Location at, Battle.Target t) {
        if (!elevator(b, at)) return "";
        int d = Math.max(1, t.hpMax / 4);
        t.hp -= d;
        return " The most impossible thing happens: it hits itself for " + d + " HP.";
    }

    /** JSEM NEVINNÝ: whom he looks at, else the nearest enemy, goes for him on its next turn. */
    static String taunt(FalloutakPlugin pl, Player p, Character c) {
        Battle.State s = pl.battle.state(p);
        if (s == null || s.fight == null) return "! in a fight";
        if (s.enemyTurn) return "! their turn: wait";
        Battle.Target best = null;
        double bd = Double.MAX_VALUE;
        Vector look = p.getEyeLocation().getDirection();
        for (Map.Entry<UUID, Battle.Target> t : s.fight.targets.entrySet()) {
            Battle.Target x = t.getValue();
            Entity e = Bukkit.getEntity(t.getKey());
            if (x.ally || x.outOfIt() || x.machine || e == null || !e.getWorld().equals(p.getWorld())) continue;
            Vector to = e.getLocation().toVector().subtract(p.getLocation().toVector());
            double d = to.length(), k = d > 0.1 && look.angle(to) < Math.toRadians(12) ? d - 1000 : d;   // whom he looks at first
            if (k < bd) { bd = k; best = x; }
        }
        if (best == null) return "! nobody to hear you";
        best.taunted = p.getUniqueId();
        best.tauntRound = s.fight.round;
        pl.battle.tell(s.fight, c.name + ": “Jsem nevinný!” " + best.name + " will not let that stand.", NamedTextColor.GOLD);
        return best.name + " goes for you on its next turn";
    }

    /** Whom a taunted one goes for: him who taunted it, this round or the next; null: his own choice. */
    static Player taunted(Battle.Fight f, Battle.Target t, List<Player> ps) {
        if (t.taunted == null || f.round > t.tauntRound + 1) return null;
        for (Player q : ps) if (q.getUniqueId().equals(t.taunted) && !Menus.pl.character(q).dead) return q;
        return null;
    }

    /** FREE HAND: the frenzy begins. */
    static String frenzy(FalloutakPlugin pl, Player p, Character c) {
        Battle.State s = pl.battle.state(p);
        if (s == null || s.fight == null) return "! in a fight";
        if (s.frenzy) return "! he has his free hand already";
        s.frenzy = true;
        c.nextRoll = Laurels.BEST;
        pl.battle.tell(s.fight, "The party gives " + c.name + " a free hand. He no longer tells friend from foe.", NamedTextColor.DARK_RED);
        return "your next attack is a critical hit, a quarter more damage, no Pain; each turn's first attack goes to the nearest, whoever it is";
    }

    static double frenzy(Battle.State s) { return s != null && s.frenzy ? FRENZY : 1; }

    /** In a frenzy his turn's first attack goes to whoever stands nearest: why this one is not the one; "" when it is. */
    static String blind(Player p, Battle.State s, LivingEntity at) {
        if (s == null || !s.frenzy || s.attacked || s.fight == null) return "";
        LivingEntity near = null;
        double bd = Double.MAX_VALUE;
        for (Map.Entry<UUID, Battle.Target> t : s.fight.targets.entrySet()) {
            Entity e = Bukkit.getEntity(t.getKey());
            if (t.getValue().dead || t.getValue().escaped || !(e instanceof LivingEntity le) || !e.getWorld().equals(p.getWorld())) continue;
            double d = e.getLocation().distance(p.getLocation());
            if (d < bd) { bd = d; near = le; }
        }
        return near == null || near.equals(at) || at.getLocation().distance(p.getLocation()) <= bd + 0.5 ? "" : "in his frenzy he sees only the nearest: " + s.fight.targets.get(near.getUniqueId()).name;
    }

    /** BROKEN CINEMATIC: on. */
    static String film(FalloutakPlugin pl, Player p, Character c) {
        Battle.State s = pl.battle.state(p);
        if (s == null || s.fight == null) return "! in a fight";
        if (s.film) return "! the film runs already";
        s.film = true;
        rolls(s);
        pl.battle.tell(s.fight, "FILM: " + c.name + " walks through the fight as if it were a film.", NamedTextColor.GOLD);
        Menus.tellGm("Broken Cinematic: " + c.name + " pays no AP and acts whenever he likes. Cut it on his Achievements page (his AP go for this turn and the next).");
        pl.battle.show(p, s, c, "the film runs: nothing costs you AP");
        return "nothing costs you AP and you act whenever you like, till the GM cuts it";
    }

    /** The film goes on: his AP never fall, his steps are free, their turn is no matter. */
    static void rolls(Battle.State s) { if (s == null || !s.film) return; s.ap = s.apAtAnchor = FILM_AP; s.enemyTurn = false; }

    /** The GM cuts it: his AP for this turn and the next. */
    static String cut(FalloutakPlugin pl, Player p, Character c) {
        Battle.State s = p == null ? null : pl.battle.state(p);
        if (s == null || !s.film) return "! no film runs";
        s.film = false;
        s.ap = s.apAtAnchor = 0;
        s.lostTurns = Math.max(s.lostTurns, 1);
        if (s.fight != null) { s.enemyTurn = !s.fight.turn.contains(p.getUniqueId()) || s.fight.done.contains(p.getUniqueId()); pl.battle.tell(s.fight, "CUT! " + c.name + " has no AP this turn, nor the next.", NamedTextColor.RED); }
        pl.battle.show(p, s, c, "cut: no AP");
        return c.name + "'s film is cut: no AP this turn and the next";
    }

    /** STARTED BLASTING: a second of aiming at somebody he did not mean to shoot, or not yet: does the gun go off? */
    static boolean goesOff(Character c, Random rnd) { return has(c, "started-blasting") && rnd.nextInt(100) < REFLEX; }

    /** BAD NEWS: the big rifles. */
    static boolean news(Character c, Battle.Weapon w) { return w != null && has(c, "bad-fucking-news") && (w.name.contains("sniper rifle") || w.name.contains("anti-materiel rifle")); }

    /** ... each critical hit doubles what it does till the round's end, this hit too. */
    static double news(Character c, Battle.State s, Battle.Weapon w, boolean crit) {
        if (!news(c, w)) return 1;
        int r = s.fight == null ? s.round : s.fight.round;
        if (s.newsRound != r) { s.newsRound = r; s.news = 0; }
        if (crit) s.news++;
        return Math.pow(2, s.news);
    }

    // ------------------------------------------------------------------ who leads by force, who wins the votes
    /** LITTLE PUTIN: his Rhetorics where strength talks. */
    static final int IRON = 20;

    /** Does the one of this name lead by an iron hand. */
    static boolean iron(String leader) {
        if (leader == null || leader.isBlank() || Menus.pl == null) return false;
        Character c = Menus.pl.characterNamed(leader);
        return c != null && has(c, "little-putin");
    }

    /** MAXIE FOR EMPRESS: a tenth more in every election for him, or for the one he backs. */
    static double votes(String name) {
        if (name == null || name.isBlank() || Menus.pl == null) return 1;
        for (Character c : Menus.pl.characters.values())
            if (has(c, "maxie-for-empress") && (name.equalsIgnoreCase(c.name) || name.equalsIgnoreCase(Achievements.sessions.backs.getOrDefault(Achievements.holder(c), "")))) return 1.1;
        return 1;
    }

    // ------------------------------------------------------------------ Planet Dirt
    /** He knows how it was before (the 237th): this much with whatever comes from before day D. */
    static final int BEFORE = 10;

    static int before(Character c) { return has(c, "planet-dirt") ? BEFORE : 0; }

    /** What stood where the party is, and what may still lie there: by the land round the sector. */
    static String stood() {
        if (Travel.map == null || Double.isNaN(Travel.pi)) return "! the party is nowhere on the world map";
        int[] at = Travel.cell(Travel.pi, Travel.pj);
        return stood(Travel.where(), Forage.grounds(Travel.map, at[0], at[1]));
    }

    static String stood(String where, Map<String, Double> land) {
        List<String> was = new ArrayList<>();
        for (Map.Entry<String, String> e : List.of(Map.entry("urban", "streets of flats, shops and offices"), Map.entry("wrecks", "works, halls and a busy road"), Map.entry("village", "houses with barns and workshops"),
                Map.entry("field", "big fields and their machines"), Map.entry("forest", "a managed forest"), Map.entry("water", "ponds or a river"))) if (land.getOrDefault(e.getKey(), 0.0) >= 0.3) was.add(e.getValue());
        Map<String, Double> lies = new HashMap<>();
        for (String place : List.of("home", "base")) for (Chests.Thing t : Chests.THINGS.get(place))
            if (t.ground().equals("urban") || t.ground().equals("wrecks")) lies.merge(t.name(), Chests.weight(t, 2, land), Math::max);
        List<String> best = lies.entrySet().stream().filter(e -> e.getValue() >= 0.3).sorted((a, b) -> a.getValue().equals(b.getValue()) ? a.getKey().compareTo(b.getKey()) : Double.compare(b.getValue(), a.getValue())).limit(5).map(Map.Entry::getKey).toList();
        return "you are " + where + ". Before day D: " + (was.isEmpty() ? "nothing anybody would remember" : String.join("; ", was)) + ". " + (best.isEmpty() ? "Nothing from those days is left worth digging for" : "What may still lie here: " + String.join(", ", best)) + ".";
    }

    // ------------------------------------------------------------------ the dice in the GM's hands
    static final String CRIT = "a critical hit", HIT = "a success", MISS = "a failure", FAIL = "a critical failure";

    /** LOADED DICE: the GM is asked for this roll; {@code again} runs it once he has said ({@link Character#forced}). True: it waits. */
    static boolean loaded(Player p, Character c, String what, int chance, Runnable again) {
        if (c == null || !c.loaded || !c.forced.isEmpty() || !has(c, "loaded-dice")) return false;
        Player gm = null;
        for (Player g : Bukkit.getOnlinePlayers()) if (g.hasPermission("falloutak.gm") && !g.equals(p)) { gm = g; break; }
        if (gm == null) return false;   // nobody to ask: the dice fall as always
        if (c.asked) { Log.send(p, Component.text("The GM is still deciding.", NamedTextColor.GRAY)); return true; }
        c.asked = true;
        Log.send(p, Component.text("Loaded Dice: the GM sets this roll.", NamedTextColor.GRAY));
        List<Ui.Btn> b = new ArrayList<>();
        for (String r : List.of(CRIT, HIT, MISS, FAIL)) b.add(Menus.btn(r.substring(0, 1).toUpperCase() + r.substring(1), "", x -> said(c, r, again)));
        b.add(Menus.form("This number", "a d100: a hit up to the chance", (v, x) -> said(c, String.valueOf(Math.round(v.getFloat("n"))), again)));
        b.add(Menus.btn("Let the dice fall", "an ordinary roll", x -> { c.asked = false; c.forced = "dice"; again.run(); c.forced = ""; }));
        Ui.show(new Ui.Page(gm, "Loaded Dice: " + c.name, List.of(Menus.line(what + ": " + chance + " %", NamedTextColor.GOLD), Menus.line("What does he roll?", NamedTextColor.WHITE)), 300,
                List.of(Ui.In.numberRange("n", Component.text("The number"), 1, 100).step(1f).initial(50).width(300).build()), Ui.Type.MULTI, b, null, 2, false));
        return true;
    }

    private static void said(Character c, String r, Runnable again) {
        c.asked = false;
        c.forced = r;
        try { again.run(); } finally { c.forced = ""; }
    }

    /** The roll the GM set, or null: the dice's own. Used once. */
    static Combat.Roll forced(Character c, int chance, double cc, int part, int luck, int better, IntSupplier d100, StringBuilder log) {
        String f = c.forced;
        if (f.isEmpty() || f.equals("dice")) return null;
        c.forced = "dice";
        log.append(" (Loaded Dice: the GM's word)");
        return said(f, chance, cc, part, luck, better, d100);
    }

    /** A roll by the GM's word: one of the four results, or the number itself. */
    static Combat.Roll said(String f, int chance, double cc, int part, int luck, int better, IntSupplier d100) {
        int[] k = {0};
        return switch (f) {
            case CRIT -> Combat.roll(Math.max(chance, 1), 100, part, luck, better, false, () -> k[0]++ < 2 ? 1 : d100.getAsInt());
            case HIT -> Combat.roll(Math.max(chance, 1), cc, part, luck, better, false, () -> k[0]++ == 0 ? 1 : 100);
            case MISS -> Combat.roll(chance, cc, part, luck, better, false, () -> 100);
            case FAIL -> Combat.roll(Math.min(chance, 80), cc, part, luck, better, false, () -> k[0]++ == 0 ? 100 : k[0] == 2 ? 1 : d100.getAsInt());
            default -> { int n = Integer.parseInt(f); yield Combat.roll(chance, cc, part, luck, better, false, () -> k[0]++ == 0 ? n : d100.getAsInt()); }
        };
    }

    /** ... a talk's d100: 0 = the dice's own. */
    static int forced(Character c, int chance) {
        String f = c.forced;
        if (f.isEmpty() || f.equals("dice")) return 0;
        c.forced = "dice";
        return switch (f) { case CRIT, HIT -> 1; case MISS, FAIL -> 100; default -> Integer.parseInt(f); };
    }

    /** THE RIGHT CRIT AT THE RIGHT TIME: a hopeless chance is a sure critical success, and the GM is reminded of the price. */
    static boolean right(Character c, int chance) {
        if (!c.rightCrit || chance >= HOPELESS || !has(c, "right-crit")) return false;
        Asks.add(null, c, "The Right Crit at the Right Time", "a sure critical success at " + Math.max(0, chance) + " %: what will it cost him?");
        return true;
    }

    // ------------------------------------------------------------------ Kayak for Two
    static final class Kayak { Entity boat; UUID driver, under; Kayak(Entity boat, UUID driver, UUID under) { this.boat = boat; this.driver = driver; this.under = under; } }
    static final Map<UUID, Kayak> KAYAKS = new HashMap<>();
    static final double REACH = 4;

    static LivingEntity swimmer(Player p) {
        LivingEntity best = null;
        double bd = REACH;
        for (Entity e : p.getNearbyEntities(REACH, REACH, REACH)) {
            if (!(e instanceof LivingEntity le) || e.isDead() || !Battle.orElse(e::isInWater, () -> false)) continue;
            if (!(e instanceof Player) && Items.npcName(e) == null && !(Menus.pl != null && Menus.pl.battle.state(p) != null && Menus.pl.battle.state(p).targets.containsKey(e.getUniqueId()))) continue;
            double d = e.getLocation().distance(p.getLocation());
            if (d < bd) { bd = d; best = le; }
        }
        return best;
    }

    /** Does he sit in a kayak, or is he one. */
    static boolean aboard(Player p) { for (Kayak k : KAYAKS.values()) if (k.driver.equals(p.getUniqueId()) || k.under.equals(p.getUniqueId())) return true; return false; }

    static String kayak(FalloutakPlugin pl, Player p, Character c) {
        if (KAYAKS.containsKey(p.getUniqueId())) return "! you sit in one";
        LivingEntity v = swimmer(p);
        if (v == null) return "! nobody in the water within " + (int) REACH + " blocks";
        String who = v instanceof Player q ? pl.character(q).name : name(v);
        Location top = v.getLocation();   // on the water, not in it: whoever paddles keeps his head out
        for (int i = 0; i < 24 && !top.getBlock().getType().isAir(); i++) top.add(0, 1, 0);
        top.setY(Math.floor(top.getY()) - 0.1);
        Entity boat = p.getWorld().spawnEntity(top, org.bukkit.entity.EntityType.OAK_BOAT);
        boat.customName(Component.text("Kayak: " + who));
        boat.setCustomNameVisible(true);
        boat.setPersistent(false);
        boat.addPassenger(p);
        KAYAKS.put(p.getUniqueId(), new Kayak(boat, p.getUniqueId(), v.getUniqueId()));
        if (v instanceof Player q) Log.send(q, Component.text(c.name + " makes a kayak of you. You are under water: you lose Oxygen until he dies, climbs out or somebody stops him.", NamedTextColor.RED));
        Battle.State s = pl.battle.state(p);
        Battle.Target t = s == null || s.fight == null ? null : s.fight.targets.get(v.getUniqueId());
        if (t != null && t.ally && t.owner == null) pl.battle.betray(s.fight, t.group, p);   // a hostile act
        Menus.tellGm("Kayak for Two: " + p.getName() + " paddles in " + who + " (a hostile act: he drowns in him).");
        return who + " is your kayak";
    }

    private static String name(Entity e) { String n = Items.npcName(e); return n != null ? n : e.customName() != null ? Log.plain(e.customName()) : e.getType().name().toLowerCase(); }

    /** Each second: the one below is under the boat and out of air; out of a fight a round's Oxygen every six seconds; dead or left, the boat is gone. */
    static void paddles(FalloutakPlugin pl, long second) {
        for (Kayak k : new ArrayList<>(KAYAKS.values())) {
            Player p = Bukkit.getPlayer(k.driver);
            Entity v = Bukkit.getEntity(k.under);
            Character vc = v instanceof Player q ? pl.character(q) : v == null || Items.npcName(v) == null ? null : pl.npc(Items.npcName(v));
            boolean dead = v == null || v.isDead() || vc != null && (vc.dead || vc.inArrest());
            if (p == null || !p.isOnline() || k.boat.isDead() || dead || !k.boat.getPassengers().contains(p)) {
                KAYAKS.remove(k.driver);
                k.boat.remove();
                if (p != null) Log.send(p, Component.text(dead ? "Your kayak is dead: it sinks under you." : "You are out of your kayak.", NamedTextColor.GRAY));
                continue;
            }
            Location deep = k.boat.getLocation().clone().add(0, -1.9, 0);   // his head under the water, his feet not in the ground
            v.teleport(deep.getBlock().getType().isSolid() ? k.boat.getLocation().clone().add(0, -1.2, 0) : deep);
            if (vc != null) vc.submerged = true;
            if (vc != null && second % 6 == 0) {
                Double o = vc.survival.getOrDefault(Rules.Stat.OXYGEN, vc.max(Rules.Stat.OXYGEN));
                vc.survival.put(Rules.Stat.OXYGEN, Math.max(0, o - 1));
                if (v instanceof Player q && o > 1) q.sendActionBar(Component.text("You are a kayak. Oxygen " + Math.round(o - 1), NamedTextColor.RED));
                if (o <= 1 && o > 0 && v instanceof Player q) Log.send(q, Component.text("No air left.", NamedTextColor.DARK_RED));
                if (o <= 0) vc.hp -= 1 + pl.rnd.nextInt(6);   // out of air: the body gives way, d6 a round [mine]
            }
        }
    }

    // ------------------------------------------------------------------ the forgotten supply, the dark past
    record Supply(String name, String id, int n) {}
    static final List<Supply> PACK = List.of(new Supply("Sauerkraut", "thing:Food|3|2|Sauerkraut", 6), new Supply("Filtered water", "thing:Water|2|1|Filtered water", 4), new Supply("Salted meat", "thing:Food|3|2|Salted meat", 4),
            new Supply("Bandages", "thing:Medicine|2|1|Bandage", 4), new Supply("Rehydration salts", "thing:Medicine|2|1|Rehydration salts", 2), new Supply("Salt", "thing:Chemicals|1|2|Salt", 2), new Supply("Soap", "thing:Chemicals|2|1|Soap", 2),
            new Supply("Gas filters", "gear:Gas filter", 2), new Supply("An armour repair kit", "gear:Armour repair kit", 1), new Supply("A lead battery", "thing:Power|2|1|Lead battery", 1), new Supply("A stimpak", "gear:Stimpak", 1));

    static final List<String> PASTS = List.of("a soldier of an army that no longer exists", "a deserter somebody still looks for", "a thief with a finished job and unfinished partners", "a healer who let somebody die", "a smuggler of the border roads",
            "a messenger who read what he carried", "a gunsmith whose guns shot the wrong people", "a preacher who lost his flock", "a gambler in debt", "a prisoner who walked out", "a scientist of a place that burned down", "a rich man's child");
    static final List<String> BROUGHT = List.of("a skill he once had", "somebody he once knew", "a thing he once owned");

    // ------------------------------------------------------------------ Rules First
    /** One rule brought back: its key, its name, what holds while it is on. */
    record Rule(String key, String from, String name, String says) {}
    static final List<Rule> RULES = List.of(
            new Rule("cap", "Fallout 2", "Nobody hits for sure", "every chance to hit is at most 95 %, yours and theirs"),
            new Rule("dodge", "Fallout 2", "What you do not spend protects you", "each AP left at your turn's end is +1 AC till your next turn; none are carried over"),
            new Rule("luck", "Fallout 2", "Luck alone makes a critical hit", "the chance of a critical hit is your Luck; Sneak adds nothing"),
            new Rule("jam", "Fallout 2", "Guns never jam or wear out", "yours and theirs"),
            new Rule("fifth", "New Vegas", "Something always gets through", "armour stops at most four fifths of a hit"),
            new Rule("light", "New Vegas", "Ammunition weighs nothing", "rounds and shells are left out of what you carry"),
            new Rule("meal", "New Vegas", "Food heals", "every meal gives back 5 HP at once"));
    static final int MEAL_HP = 5;

    static Rule ruled() {
        if (Achievements.sessions.ruleSession != Achievements.sessions.count) return null;
        for (Rule r : RULES) if (r.key.equals(Achievements.sessions.rule)) return r;
        return null;
    }

    /** Does this old rule hold today. */
    static boolean rule(String key) { return Achievements.sessions.ruleSession == Achievements.sessions.count && key.equals(Achievements.sessions.rule); }

    static String bring(Rule r) {
        Achievements.sessions.rule = r.key;
        Achievements.sessions.ruleSession = Achievements.sessions.count;
        for (Player q : Bukkit.getOnlinePlayers()) Log.send(q, Component.text("RULES FIRST: till the next session " + r.from + "'s old rule holds for everybody. " + r.name + ": " + r.says + ".", NamedTextColor.GOLD));
        return r.name + " (" + r.from + "): " + r.says;
    }

    // ------------------------------------------------------------------ the casting call
    /** Who may answer it, and what it says over the radio [mine; the GM sends each when he likes, or none]. */
    static final Map<String, String> BIDDERS = new LinkedHashMap<>();
    static {
        BIDDERS.put("The Tsar's headquarters", "“This is headquarters. You will have a rank, a flat and a medal. The flat is somebody's now. Come to the front and say who sent you.”");
        BIDDERS.put("The League", "“You offer service. We do not hire, we adopt. Bring water for a month and a name you will not need again.”");
        BIDDERS.put("The Pond raiders", "“Hey, you with the radio! We share everything, half and half. We take the bigger half. Come to the pond, alone.”");
        BIDDERS.put("The Dukovanites", "“The light has heard you. It asks for nothing. It only wants you to come nearer. Nearer.”");
        BIDDERS.put("The cellar gang", "“Who gave you this frequency? ... Good. Then you can keep a secret. We need somebody who does not ask what is in the crates.”");
        BIDDERS.put("A voice that gives no name", "“Your application has been received. You have been selected. You were selected before you applied.”");
    }

    static void bids(FalloutakPlugin pl, Player g) {
        if (!g.hasPermission("falloutak.gm")) return;
        List<Ui.Btn> b = new ArrayList<>();
        for (Map.Entry<String, String> e : BIDDERS.entrySet()) b.add(Menus.btn(e.getKey(), e.getValue(), x -> { radio(e.getKey(), e.getValue()); bids(pl, x); }));
        b.add(Menus.form("Your own words", "over the radio, from whom you write", (v, x) -> { radio(v.getText("w"), v.getText("t")); bids(pl, x); }));
        Menus.menu(g, "The casting call: who answers", List.of(Menus.line("Each answer goes out over the radio to every player. Who comes in person is in his quest, where the server has one; else yours.", NamedTextColor.GOLD)),
                List.of(Ui.In.text("w", Component.text("From")).maxLength(40).build(), Ui.In.text("t", Component.text("What it says")).maxLength(200).build()), b, Menus::gm, 2);
    }

    static void radio(String who, String says) {
        if (says == null || says.isBlank()) return;
        for (Player q : Bukkit.getOnlinePlayers()) Log.send(q, Component.text("[radio] " + (who == null || who.isBlank() ? "" : who + ": ") + says, NamedTextColor.AQUA));
    }

    // ------------------------------------------------------------------ the buttons
    private static Battle.State fighting(Player p) { Battle.State s = Menus.pl == null ? null : Menus.pl.battle.state(p); return s == null || s.fight == null || s.fight.over ? null : s; }

    /** The buttons of the uses here, on his page and in a fight's actions; true when this one is set here. */
    static boolean buttons(Player viewer, Character c, Achievements.Fx f, Runnable reopen, List<Ui.Btn> b) {
        FalloutakPlugin pl = Menus.pl;
        boolean fresh = Laurels.spent(c, f).isEmpty();
        Battle.State s = fighting(viewer);
        switch (f.id()) {
            case "kulicka" -> {
                if (fresh) b.add(Menus.btn("Kulička!", f.text(), x -> {
                    Map<String, java.util.function.Supplier<String>> m = calls(pl, x, c);
                    List<Ui.Btn> l = new ArrayList<>();
                    m.forEach((n, does) -> l.add(Laurels.btn(n, "it is Kulička from now on", c, f, reopen, () -> { String r = does.get(); if (!r.startsWith("!")) Laurels.count(c, f); return r; })));
                    Menus.menu(x, "Kulička: which one?", List.of(Menus.line(m.isEmpty() ? "No animal here: an enemy's in a fight (" + (int) CALL + " blocks), one met on the road, one bound at the base." : f.text(), NamedTextColor.GOLD)), l, y -> reopen.run());
                }));
            }
            case "you-are-what-you-eat" -> { if (fresh) b.add(Menus.btn("You are what you eat", f.text(), x -> WildGenes.meal(x, c, f, reopen))); }   // TODO 116
            case "krump" -> b.add(Laurels.btn("Krump: through the wall you look at", f.text(), c, f, reopen, () -> krump(pl, viewer, c, pl.rnd)));
            case "jsem-nevinny" -> { if (s != null) b.add(Laurels.btn("“Jsem nevinný!”", f.text(), c, f, reopen, () -> taunt(pl, viewer, c))); }
            case "free-hand" -> { if (s != null && !s.frenzy) b.add(Laurels.btn("A free hand", f.text(), c, f, reopen, () -> frenzy(pl, viewer, c))); }
            case "broken-cinematic" -> { if (s != null && !s.film) b.add(Laurels.btn("Film: on", f.text(), c, f, reopen, () -> film(pl, viewer, c))); }
            case "kayak-for-two" -> b.add(Laurels.btn("A kayak of whoever swims beside you", f.text(), c, f, reopen, () -> kayak(pl, viewer, c)));
            case "damn-elevator" -> b.add(Laurels.btn((c.jinx ? "Off: " : "On: ") + "misfortune round you", f.text(), c, f, reopen, () -> { c.jinx = !c.jinx; return c.jinx ? "the aura of misfortune is on, " + AURA + " blocks round you" : "off"; }));
            case "loaded-dice" -> b.add(Laurels.btn((c.loaded ? "Off: " : "On: ") + "the GM sets your rolls", f.text(), c, f, reopen, () -> { c.loaded = !c.loaded; return c.loaded ? "on: the GM sets every roll you make" : "off: the dice fall again"; }));
            case "right-crit" -> b.add(Laurels.btn((c.rightCrit ? "Off: " : "On: ") + "The Right Crit", f.text(), c, f, reopen, () -> { c.rightCrit = !c.rightCrit; return c.rightCrit ? "on: a roll under " + HOPELESS + " % is a sure critical success, at a price" : "off"; }));
            case "otocit-na-vzhuru-nohama" -> { if (c.ridiculous <= System.currentTimeMillis()) b.add(Laurels.btn("Otočit na...", f.text(), c, f, reopen, () -> { c.ridiculous = System.currentTimeMillis() + RIDICULE_MIN * 60_000L; return "+" + RIDICULE + " Rhetorics for " + RIDICULE_MIN + " minutes: quickly, before they think about it"; })); }
            case "still-a-tree" -> b.add(wish(c, f, reopen, "Still a Tree: I would change...", "What do you give up, and what for?"));
            case "the-only-argument-he-won" -> b.add(wish(c, f, reopen, "This makes no sense!", "What happened, and what would really have happened?"));
            case "planet-dirt" -> b.add(Laurels.btn("What stood here?", f.text(), c, f, reopen, Capers::stood));
            case "nobody-expects-npc-spies" -> { if (fresh) b.add(wish(c, f, reopen, "Ask the GM: whose man is he?", "Of whom, or of what, do you ask?")); }
            case "nobody-packed-sauerkraut" -> {
                if (fresh) b.add(Menus.btn("It was packed after all...", f.text(), x -> {
                    List<Ui.Btn> l = new ArrayList<>();
                    for (Supply u : PACK) l.add(Laurels.btn(u.name() + (u.n() > 1 ? " × " + u.n() : ""), "once a game", c, f, reopen, () -> { Items.give(x, u.id(), u.n()); Laurels.count(c, f); return "at the bottom of the bag all the time: " + u.name() + (u.n() > 1 ? " × " + u.n() : ""); }));
                    Menus.menu(x, "What did you forget?", List.of(Menus.line(f.text(), NamedTextColor.GOLD)), l, y -> reopen.run());
                }));
            }
            case "rules-first" -> {
                if (fresh) b.add(Menus.btn("An old rule for today", f.text(), x -> {
                    List<Ui.Btn> l = new ArrayList<>();
                    List<Component> lines = new ArrayList<>(List.of(Menus.line(f.text(), NamedTextColor.GOLD)));
                    for (Rule r : RULES) {
                        lines.add(Menus.line(r.from() + ": " + r.name() + ": " + r.says() + ".", NamedTextColor.WHITE));
                        l.add(Laurels.btn(r.name(), r.says(), c, f, reopen, () -> { Laurels.count(c, f); return bring(r); }));
                    }
                    Menus.menu(x, "Rules First: which one?", lines, l, y -> reopen.run());
                }));
            }
            case "dark-past" -> {
                if (fresh) b.add(Menus.btn("Remember your past", f.text(), x -> Menus.pick(x, "What were you?", "Before all this. The GM decides what comes back with it.", PASTS, n -> n.substring(0, 1).toUpperCase() + n.substring(1), n -> "",
                        (y, was) -> Menus.pick(y, "What do you remember?", "You were " + was + ".", BROUGHT, n -> n.substring(0, 1).toUpperCase() + n.substring(1), n -> "", (z, back) -> {
                            Laurels.count(c, f);
                            Asks.add(z, c, f.name(), "he was " + was + "; what comes back: " + back);
                            Menus.say(z, "You remember: you were " + was + ". The GM is told.");
                            reopen.run();
                        }, z -> reopen.run()), y -> reopen.run())));
            }
            case "vyberove-rizeni-temnych-bohu" -> {
                if (fresh) b.add(Laurels.btn("Hold the casting call over the radio", f.text(), c, f, reopen, () -> {
                    Laurels.count(c, f);
                    radio(c.name, "“Attention, all powers! I am holding a selection procedure for my services. Applications by radio. Only serious bidders.”");
                    Quests.called(viewer, c, f.id());   // 255: who comes in person
                    Asks.add(viewer, c, f.name(), "his casting call went out over the radio; the answers are ready in your menu (The casting call)");
                    return "the whole band has heard you. Now wait who answers";
                }));
            }
            case "true-happy-end" -> Hearts.buttons(pl, c, f, reopen, b);
            case "one-more-restart" -> { }   // the menu comes by itself at the end of the next one's making
            case "narodak-ptsd" -> { if (s != null) Settled.button(pl, viewer, c, s.fight, reopen, b); }
            case "maxie-for-empress" -> b.add(Menus.btn("Whom you back in an election", "+10 % for him; now: " + Achievements.sessions.backs.getOrDefault(Achievements.holder(c), "yourself alone"), x -> {
                List<String> who = new ArrayList<>(List.of("nobody but me"));
                for (Character q : pl.characters.values()) if (q != c && q.name != null && !q.name.isBlank()) who.add(q.name);
                for (Population.Person q : pl.roster.pop.people) if (!q.captive && !q.machine && !who.contains(q.name)) who.add(q.name);
                Menus.pick(x, "Whom do you back?", f.text(), who, n -> n, n -> "", (y, n) -> { if (n.equals(who.get(0))) Achievements.sessions.backs.remove(Achievements.holder(c)); else Achievements.sessions.backs.put(Achievements.holder(c), n); Achievements.saveSessions(pl); Menus.say(y, "You back " + (n.equals(who.get(0)) ? "nobody but yourself." : n + ".")); reopen.run(); }, y -> reopen.run());
            }));
            default -> { return false; }
        }
        return true;
    }

    /** A button that asks him for words and puts them on the GM's list. */
    private static Ui.Btn wish(Character c, Achievements.Fx f, Runnable reopen, String label, String ask) {
        return Menus.btn(label, f.text(), x -> Menus.ask(x, f.name(), ask, List.of(Ui.In.text("t", Component.text(ask)).maxLength(250).build()), Menus.form("Send it to the GM", "", (v, y) -> {
            String t = v.getText("t");
            if (t == null || t.isBlank()) Menus.say(y, "! write what you want");
            else { Laurels.count(c, f); Asks.add(y, c, f.name(), t.strip()); Menus.say(y, "The GM has it: he answers you here, now or before the next session."); }
            reopen.run();
        }), y -> reopen.run()));
    }

    /** Which of them belong among a fight's own actions. */
    static final java.util.Set<String> IN_FIGHT = java.util.Set.of("kulicka", "krump", "jsem-nevinny", "free-hand", "broken-cinematic", "kayak-for-two", "damn-elevator", "loaded-dice", "right-crit", "narodak-ptsd");

    static void inFight(Player p, Character c, List<Ui.Btn> b) { for (Achievements.Fx f : Achievements.of(c)) if (IN_FIGHT.contains(f.id())) buttons(p, c, f, () -> Menus.fightActions(p), b);
        Battle.State s = fighting(p);
        if (s != null && !s.fight.settle.isEmpty() && !has(c, "narodak-ptsd")) Settled.button(Menus.pl, p, c, s.fight, () -> Menus.fightActions(p), b);   // proposed by one who holds it: the others say yes here
    }

    /** The GM's on a player's page: his film cut. */
    static void gmButtons(Character c, Runnable reopen, List<Ui.Btn> b) {
        Achievements.Fx f = Achievements.find(c, "broken-cinematic");
        Player p = null;
        if (f != null) for (Map.Entry<UUID, Character> e : Menus.pl.characters.entrySet()) if (e.getValue() == c) p = Bukkit.getPlayer(e.getKey());
        Battle.State s = p == null ? null : Menus.pl.battle.state(p);
        final Player q = p;
        if (!c.love.isEmpty() && !c.widowed) b.add(Menus.btn("GM: " + c.name + "'s love is dead", c.love + ": no more −" + Hearts.LOVE + " with anybody else", x -> { Dears.Dear d = c.dears.stream().filter(k -> Dears.loves(c, k)).findFirst().orElse(null); if (d != null) Dears.dead(c, d); else Hearts.widow(c); reopen.run(); }));
        if (s != null && s.film) b.add(Laurels.btn("GM: CUT his film", "his AP go for this turn and the next", c, f, reopen, () -> cut(Menus.pl, q, c)));
    }

    /** Each second of real time: the kayaks; a gun that goes off by itself. */
    private static long seconds;
    static void second(FalloutakPlugin pl) {
        seconds++;
        Settled.collect(pl);
        if (!KAYAKS.isEmpty()) paddles(pl, seconds);
        for (Player p : Bukkit.getOnlinePlayers()) {
            Battle.State s = pl.battle.state(p);
            Character c = s == null || s.fight == null || s.enemyTurn || s.fight.over ? null : pl.characters.get(p.getUniqueId());
            if (c != null && has(c, "started-blasting") && pl.battle.aiming(p, s, c) && goesOff(c, pl.rnd)) {
                pl.battle.tell(s.fight, "Anyway, " + c.name + " has started blasting: the gun goes off in his hand.", NamedTextColor.GOLD);
                pl.battle.fires(p, s, c);
            }
        }
    }
}
