package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.line;
import static cz.lollywood.falloutak.Menus.say;
import static cz.lollywood.falloutak.Menus.tellGm;

/**
 * 292, NOBODY OF THE PARTY IS UP (RULED 12-31, the 277th: *"animals will, if they eat them (they will just leave if they are herbivores), raiders will take them as slaves. Armies will want
 * information, so they take them captive as well."*): what each foe does then ({@link #fate}, {@link #turn}), and the party in their hands. They are kept as ours carried off in a raid are
 * (285, {@link Raids.Taken}): in the captors' nearest camp, which moves, which can be asked for, tracked and stormed. What a captive of ours can do ({@link Captives}) they can do: slip away once
 * a week, his Sneak against the guard's senses; be ransomed at a slave's price. Their things lie in the camp [the shape and the numbers mine, EXAMPLE].
 * <p>What comes of an ARMY'S QUESTIONS is the GM's (RULED 2027-01-01, the 278th: *"I think it is better to let this part be resolved by GM"*): the players say what they say ({@link #answer}), the GM has
 * a page with what each army wants of a prisoner and what can come of it ({@link #decide}).
 * <p>293 (the 278th: *"yes"*): a player still on his feet may GIVE UP to whoever takes prisoners ({@link #giveUp}): nobody of them shoots at him, and when none of the players fights any more they are taken as they are.
 */
final class Held {
    private Held() {}

    enum Fate { EAT, LEAVE, SLAVES, QUESTIONS }

    /** Within so many blocks of one on the ground he has them. */
    static final double AT_HAND = 1.9;
    /** They walk their captives at a cart's pace; a night's walk away from the camp, km. */
    static final double KMH = 3, NIGHT_KM = 12;
    /** What of his breath they give back to one who does not breathe. */
    static final double AIR = 0.2;
    /** They know all about our base (the GM's word): their own weekly chance to come against it times so many, for so many days. */
    static final double TOLD_TIMES = 2, TOLD_DAYS = 180;
    /** Who bleeds a prisoner for answers, keeps him while he may have more, and kills who has none (the 278th); the others ask whether he is a criminal. */
    static final java.util.Set<String> BLEED = java.util.Set.of("russia", "league");
    /** A guard of theirs who notices as a man does, where the world map says nothing. */
    static final int EYES = 60;

    /** One player's character in their hands: who he was, his things (their bytes; {@link #packs} while the server runs), and that he himself is out already. */
    static final class Own { String name = "", pack = ""; boolean free; }

    private static final Map<String, ItemStack[]> packs = new HashMap<>();

    // ------------------------------------------------------------------ in the fight
    /** What he does with people who no longer fight: by the kind he came as, a creature by what it eats. */
    static Fate fate(String kind, String foe) {
        if (Arena.raiderKind(kind)) return Fate.SLAVES;
        if (kind.startsWith("army:") || kind.startsWith("patrol:") || kind.startsWith("community:")) return Fate.QUESTIONS;
        if (kind.startsWith("traders") || kind.startsWith("robot:")) return Fate.LEAVE;
        return Arena.SPARES.contains(foe) ? Fate.LEAVE : Fate.EAT;
    }

    /** Every player still on the field is down, and nobody who fights for them stands; or none of them fights any more and one has given up: then theirs lay down their arms with him. */
    static boolean down(Battle b, Battle.Fight f) {
        List<Player> ps = b.players(f);
        boolean gave = false;
        for (Player p : ps) if (!Judge.harmless(b.state(p), b.pl.character(p))) return false; else gave |= b.state(p).gaveUp;
        if (gave) return true;
        for (Battle.Target t : f.targets.values()) if ((t.ally || t.owner != null) && t.inFight() && !Judge.harmless(t)) return false;
        return !ps.isEmpty();
    }

    // ------------------------------------------------------------------ giving up (293)
    /** Who of the foes still in the fight takes prisoners. */
    static Battle.Target taker(Battle.Fight f) {
        for (Battle.Target t : f.targets.values()) if (!t.ally && t.owner == null && t.inFight() && !t.flees && !t.escaped) { Fate x = fate(t.from, t.foe); if (x == Fate.SLAVES || x == Fate.QUESTIONS) return t; }
        return null;
    }

    static void button(Player p, Battle b, Battle.State s, List<Ui.Btn> l) {
        Battle.Target t = s.gaveUp || s.fight.over || s.fight.demo ? null : taker(s.fight);
        if (t == null) return;
        boolean slaves = fate(t.from, t.foe) == Fate.SLAVES;
        l.add(btn("Give up", "weapon down, hands raised, for the rest of this fight: " + (slaves ? "they take slaves" : "they take prisoners"), x -> Menus.ask(x, "Give up?",
                "There is no taking it back in this fight. None of them shoots at you any more; beasts do not care. When nobody of you fights any more, they take you as you stand: " + (slaves ? "slaves, for work or for a ransom."
                        : "prisoners, for what you know.") + " Those who fight for you lay down their arms with the last of you.",
                List.of(), btn("Give up", "", y -> say(y, giveUp(b, y))), Menus::fightActions)));
    }

    static String giveUp(Battle b, Player p) {
        Battle.State s = b.state(p);
        if (s == null || s.fight == null || s.fight.over) return "! there is no fight";
        if (s.gaveUp) return "! you have given up already";
        if (s.fight.talk != null) return "! you are still talking: nobody has to give up yet";
        if (s.fight.demo || taker(s.fight) == null) return "! nobody here takes prisoners";
        s.gaveUp = true;
        s.sneaking = false;
        b.tell(s.fight, p.getName() + " GIVES UP: weapon down, hands raised.", NamedTextColor.YELLOW);
        if (!s.enemyTurn) b.endTurnFor(p);
        return down(b, s.fight) ? "Nobody of you fights any more: they come for you." : "They let you be. The others of you fight on.";
    }

    /** His turns go by of themselves. */
    static void wait(Battle b, Player p, Battle.State s) {
        b.show(p, s, b.pl.character(p), "you gave up: hands raised");
        b.pl.getServer().getScheduler().runTask(b.pl, () -> { if (b.state(p) == s && !s.enemyTurn && !s.fight.over) b.endTurnFor(p); });
    }

    /** One of the party's side: a player, or a figure that fights for them. */
    static boolean ours(Battle.Fight f, Object prey) {
        if (prey instanceof Player) return true;
        Battle.Target t = prey instanceof UUID u ? f.targets.get(u) : null;
        return t != null && (t.ally || t.owner != null);
    }

    /** He fights for players who have all given up or are down. */
    static boolean standsDown(Battle b, Battle.Fight f, Battle.Target t) {
        if (t == null || !(t.ally || t.owner != null) || !t.inFight()) return false;
        List<Player> ps = b.players(f);
        return ps.stream().anyMatch(p -> b.state(p).gaveUp) && down(b, f);
    }

    /** He does nothing to one who does not fight: people who take prisoners, and whoever would leave him lying (a beast of prey eats). */
    static boolean spares(Battle b, Battle.Target t, Player p) { return t != null && !t.ally && t.owner == null && !t.flees && fate(t.from, t.foe) != Fate.EAT && Judge.harmless(b.state(p), b.pl.character(p)); }

    /** His turn when nobody of the party is up: a plant-eater and a machine go, people come and take them; false: he does as he would (it eats). */
    static boolean turn(Raiders r, Battle.Fight f, UUID u, Battle.Target t) {
        Battle b = r.b;
        if (f.demo || t == null || t.ally || t.owner != null || t.flees || !t.inFight() || t.out || t.lostTurn || t.entangled > 0) return false;
        Fate x = fate(t.from, t.foe);
        if (x == Fate.EAT || !(b.pl.getServer().getEntity(u) instanceof LivingEntity le) || !down(b, f)) return false;
        Player near = null;
        for (Player q : b.players(f)) if (q.getWorld().equals(le.getWorld()) && (near == null || q.getLocation().distance(le.getLocation()) < near.getLocation().distance(le.getLocation()))) near = q;
        if (near == null) return false;
        Player p = near;
        if (x == Fate.LEAVE) {
            f.pending.add(() -> {
                t.escaped = f.leftLying = true;
                b.tell(f, t.name + (t.machine ? " finds nobody up any more and goes back to its post." : t.from.startsWith("traders") ? " has no quarrel with who lies on the ground: he goes his way."
                        : " sniffs at " + p.getName() + " and goes its way."), NamedTextColor.YELLOW);
                le.remove();
                b.checkOver(p, b.state(p), b.pl.character(p));
            });
            return true;
        }
        t.ap = Rules.ap(t.a) - t.apLoss - (t.drowsy ? 1 : 0) + t.rally - (t.down ? 3 : 0);
        t.rally = t.apLoss = 0;
        t.down = false;
        Location at = le.getLocation();
        List<Path.P> way = at.distance(p.getLocation()) <= AT_HAND || t.fixed || t.legsOff || t.flying() ? List.of() : Path.find(Raiders.ground(at.getWorld(), r.taken(b.state(p), u, p)),
                new Path.P(at.getBlockX(), at.getBlockY(), at.getBlockZ()), (i, j, k) -> new Location(at.getWorld(), i + 0.5, j, k + 0.5).distance(p.getLocation()) <= AT_HAND, 3 * Raiders.SEARCH);
        if (way != null && !way.isEmpty()) {
            int n = Math.min(way.size(), (int) Math.floor(t.ap / Rules.stepAp(t.stance, t.legCrippled ? 1 : 0, false) + 1e-9));
            for (int i = 0; i < n; i++) {
                Path.P to = way.get(i);
                f.pending.add(() -> {
                    Location l = new Location(at.getWorld(), to.x() + 0.5, to.y(), to.z() + 0.5);
                    l.setDirection(p.getLocation().toVector().subtract(l.toVector()).setY(0));
                    le.teleport(l);
                    Sfx.at(l, "step");
                });
            }
            t.moved = true;
            if (n < way.size()) { f.pending.add(() -> b.tell(f, t.name + " comes to take you, " + (way.size() - n) + " block(s) away." + (gave(b, f) ? "" : " Whoever gets up now can still fight."), NamedTextColor.RED)); return true; }
        }
        f.pending.add(() -> take(b, f, t, x));   // he stands over them, or nothing he could reach stands between them and his gun
        return true;
    }

    private static boolean gave(Battle b, Battle.Fight f) { return b.players(f).stream().anyMatch(p -> b.state(p).gaveUp); }

    /** They have them: the fight is over, and who lies there is led off. */
    private static void take(Battle b, Battle.Fight f, Battle.Target t, Fate x) {
        if (f.over) return;
        FalloutakPlugin pl = b.pl;
        List<Player> ps = b.players(f);
        String who = name(t.from), how = gave(b, f) ? "None of you fights any more. " + Hud.cap(t.name) + " takes your weapons: " : "Nobody of you is up. " + Hud.cap(t.name) + " stands over you: ";
        f.over = true;
        b.drones.spot(f);
        for (Battle.Target o : f.targets.values()) b.giveBack(o);
        List<UUID> own = new ArrayList<>();
        for (Player q : ps) {
            Battle.State s = b.state(q);
            s.enemyTurn = s.over = true;
            if (!Locals.is(q.getUniqueId())) own.add(q.getUniqueId());   // one of the base's people a player lent his hands to gets away as before
            Sfx.to(q, "combat.end");
            Log.send(q, Component.text(how + (x == Fate.SLAVES ? who + " take you for slaves." : who + " take you with them: they have questions."), NamedTextColor.DARK_RED));
        }
        Runnable end = f.onEnd;
        boolean others = f.fled.stream().anyMatch(q -> !own.contains(q));   // whoever got away keeps the party's place on the map
        f.onEnd = () -> { end.run(); off(pl, own, t.from, x, others); };
        pl.getServer().getScheduler().runTaskLater(pl, () -> { for (Player q : ps) if (b.inBattle(q) && b.fightOf(q) == f) b.stop(q); }, 40L);
    }

    static String name(String key) { return Travel.map != null && Travel.map.kinds.containsKey(key) ? Travel.map.kinds.get(key).name() : Reputation.name(key); }

    /** Led off: their wounds bound, their things taken but the clothes on them, and the way to the captors' nearest camp behind them. */
    static Raids.Taken off(FalloutakPlugin pl, List<UUID> own, String key, Fate x, boolean others) {
        if (Travel.map == null || Double.isNaN(Travel.pi) || own.isEmpty()) return null;
        Raids.Taken t = new Raids.Taken();
        t.asks = x == Fate.QUESTIONS;
        List<Player> ps = new ArrayList<>();
        for (UUID u : own) {
            Player q = pl.getServer().getPlayer(u);
            Character c = q == null ? null : pl.character(q);
            if (c == null || c.dead || c.inArrest()) continue;   // the dead they leave
            Own o = new Own();
            o.name = c.name;
            strip(u, q, o);
            t.players.put(u.toString(), o);
            c.bleeding = 0;
            c.hp = Math.max(1, c.hp);
            double air = AIR * c.max(Rules.Stat.OXYGEN);   // they breathe for him: a dead one is worth nothing to them
            if (c.survival.getOrDefault(Rules.Stat.OXYGEN, air) < air) c.survival.put(Rules.Stat.OXYGEN, air);
            ps.add(q);
        }
        if (ps.isEmpty()) return null;
        Player any = ps.get(0);
        double hour = pl.character(any).hourOfDay();
        Raids.lead(pl, t, key, name(key), (int) Math.floor(Travel.pi), (int) Math.floor(Travel.pj));
        double km = Travel.map.km(t.fi, t.fj, t.i, t.j);
        if (!others) place(t.i + 0.5, t.j + 0.5);
        String s = names(t) + " " + (ps.size() == 1 ? "is" : "are") + " led off by " + t.name + (km < 0.5 ? "" : ", " + Math.round(km) + " km, " + Hud.hours(km / KMH)) + ".";
        pass(pl, t, km / KMH);
        Raids.save();
        tellGm("held: " + s + " From " + String.format(java.util.Locale.ROOT, "%02d:00", (int) hour) + ", for " + (t.asks ? "their answers" : "slaves") + ". The GM lets them go on their page, or on Raids.");
        if (t.asks) Asks.add(any, pl.character(any), PRISONERS + t.name, names(t) + ": what they are asked, and what comes of it, is yours (GM: raids on the base, What " + t.name + " decide)");
        for (Player q : ps) menu(pl, q);
        return t;
    }

    private static final String PRISONERS = "prisoners of ";

    private static void place(double i, double j) { Travel.pi = i; Travel.pj = j; Travel.save(); }

    // ------------------------------------------------------------------ who is held
    /** In whose hands he is, null: nobody's (a new character of a player whose old one is held is his own man). */
    static Raids.Taken of(FalloutakPlugin pl, Player p) {
        for (Raids.Taken t : Raids.st.taken) {
            Own o = t.players.get(p.getUniqueId().toString());
            if (o != null && !o.free && o.name.equals(pl.character(p).name)) return t;
        }
        return null;
    }

    static boolean is(FalloutakPlugin pl, Player p) { return !Raids.st.taken.isEmpty() && of(pl, p) != null; }

    /** Those of the players with them, and of whom they have only the things. */
    static String names(Raids.Taken t) {
        List<String> in = new ArrayList<>(), things = new ArrayList<>();
        for (Own o : t.players.values()) (o.free ? things : in).add(o.name);
        return String.join(" and ", in) + (things.isEmpty() ? "" : (in.isEmpty() ? "" : ", ") + "the things of " + String.join(" and ", things));
    }

    private static List<Player> with(FalloutakPlugin pl, Raids.Taken t) {
        List<Player> l = new ArrayList<>();
        for (Player q : pl.getServer().getOnlinePlayers()) if (of(pl, q) == t && !pl.character(q).dead) l.add(q);
        return l;
    }

    // ------------------------------------------------------------------ their things
    private static void strip(UUID u, Player q, Own o) {
        ItemStack[] all = q.getInventory().getContents(), gone = new ItemStack[all.length], left = new ItemStack[all.length];
        for (int i = 0; i < all.length; i++) {
            ItemStack it = all[i];
            if (it == null) continue;
            Character.Worn w = i >= 36 ? Items.worn(it) : null;
            boolean clothes = w != null && Data.ARMOUR.containsKey(w.set()) && Data.ARMOUR.get(w.set()).dt().getOrDefault("Normal", 0.0) <= 0;
            if ("pipboy".equals(Items.id(it)) || clothes) left[i] = it; else gone[i] = it.clone();
        }
        q.getInventory().setContents(left);
        packs.put(u.toString(), gone);
        byte[] b = Battle.orElse(() -> ItemStack.serializeItemsAsBytes(gone), () -> null);
        o.pack = b == null ? "" : Base64.getEncoder().encodeToString(b);
    }

    private static ItemStack[] pack(String u, Own o) {
        if (packs.containsKey(u)) return packs.get(u);
        return o.pack.isEmpty() ? new ItemStack[0] : Battle.orElse(() -> ItemStack.deserializeItemsFromBytes(Base64.getDecoder().decode(o.pack)), () -> new ItemStack[0]);
    }

    /** His things back where they were, or beside. */
    private static void back(Player q, String u, Own o) {
        ItemStack[] was = pack(u, o);
        for (int i = 0; i < was.length; i++) {
            if (was[i] == null) continue;
            if (i < q.getInventory().getSize() && q.getInventory().getItem(i) == null) q.getInventory().setItem(i, was[i]);
            else for (ItemStack rest : q.getInventory().addItem(was[i]).values()) q.getWorld().dropItemNaturally(q.getLocation(), rest);
        }
        packs.remove(u);
        Items.redraw(q);
    }

    /** What all of it would bring on a market. */
    static long worth(Raids.Taken t) {
        double w = 0;
        for (var e : t.players.entrySet()) for (ItemStack it : pack(e.getKey(), e.getValue())) if (it != null) w += Talks.worthAtD(Items.id(it), Items.madeCondition(it)) * it.getAmount();
        return Math.round(w);
    }

    // ------------------------------------------------------------------ out of it
    /** These are free, with their things or without (then those lie in the camp until somebody comes for them). */
    private static void out(FalloutakPlugin pl, Raids.Taken t, List<Player> ps, boolean things) {
        for (Player q : ps) {
            String u = q.getUniqueId().toString();
            Own o = t.players.get(u);
            if (things || java.util.Arrays.stream(pack(u, o)).allMatch(java.util.Objects::isNull)) { back(q, u, o); t.players.remove(u); }
            else o.free = true;
        }
        if (t.n() == 0 && t.players.isEmpty()) Raids.st.taken.remove(t); else t.known = true;   // they have seen where it is
        if (t.asks && t.players.values().stream().allMatch(o -> o.free)) for (Asks.Ask a : Asks.open()) if (a.what.equals(PRISONERS + t.name)) Asks.answer(a, "");
        Raids.save();
        for (Player q : ps) pl.save(q.getUniqueId());
    }

    /** Their captors are beaten or gone ({@link Raids#home}): all of them free, everything theirs again. */
    static String freed(FalloutakPlugin pl, Raids.Taken t, String why) {
        if (t.players.isEmpty()) return "";
        String s = names(t) + ": " + why;
        for (var e : new ArrayList<>(t.players.entrySet())) {
            Player q = pl.getServer().getPlayer(UUID.fromString(e.getKey()));
            if (q == null) continue;   // not on: his things wait for him ({@link #menu})
            back(q, e.getKey(), e.getValue());
            t.players.remove(e.getKey());
            Log.send(q, Component.text(Hud.cap(s) + ". What was yours is yours again.", NamedTextColor.GREEN));
            pl.save(q.getUniqueId());
        }
        if (!t.players.isEmpty()) {
            Raids.Taken rest = new Raids.Taken();
            rest.name = t.name; rest.i = rest.fi = t.i; rest.j = rest.fj = t.j; rest.day = t.day; rest.known = true;
            rest.players.putAll(t.players);
            t.players.clear();
            Raids.st.taken.add(rest);   // nobody's captives: free as soon as they are on
        }
        return Hud.cap(s);
    }

    /** The chance to slip past the guard: the captives' own law, the worst of them by his Sneak, more of them heard sooner; back for their things: past him twice. */
    static double chance(FalloutakPlugin pl, Raids.Taken t, List<Player> ps, boolean things) {
        double worst = Double.MAX_VALUE;
        for (Player q : ps) worst = Math.min(worst, pl.character(q).skill("Sneak"));
        double c = Captives.escape(Travel.worstSneak((int) Math.round(ps.isEmpty() ? 0 : worst), ps.size()), eyes(t.key));
        return things ? c * c : c;
    }

    static int eyes(String key) { WorldMap.Kind k = Travel.map == null ? null : Travel.map.kinds.get(key); return k == null || k.notice() >= 100 ? EYES : k.notice(); }

    private static final String SLIP = "slip away";

    static String slip(FalloutakPlugin pl, Player p, boolean things, Random rnd) {
        Raids.Taken t = of(pl, p);
        if (t == null) return "! nobody holds you";
        String no = Try.again(pl.character(p), SLIP);
        if (!no.isEmpty()) return no;
        List<Player> ps = with(pl, t);
        for (Player q : ps) if (!Bivouac.able(pl.character(q)) || pl.character(q).hp <= 0) return "! " + pl.character(q).name + " cannot walk yet: nobody leaves without the others";
        double ch = chance(pl, t, ps, things);
        double night = 26 - pl.character(p).hourOfDay();
        pass(pl, t, night >= 24 ? night - 24 : night);
        if (rnd.nextDouble() >= ch) {
            for (Player q : ps) {
                Character c = pl.character(q);
                hurt(c);
                Try.wait(c, SLIP, Try.WEEK * 24);
            }
            String s = "! caught (" + Math.round(100 * ch) + " % it was): they beat you (Pain +" + Txt.f(Try.PAIN) + ") and watch you closely for a week";
            for (Player q : ps) if (q != p) say(q, s);
            return s;
        }
        boolean others = Places.road.stream().map(u -> pl.getServer().getPlayer(u)).anyMatch(q -> q != null && !ps.contains(q) && !is(pl, q) && !pl.character(q).dead);
        double bi = t.i + 0.5, bj = t.j + 0.5;
        out(pl, t, ps, things);
        if (!others) {   // a night's walk toward home, or away from the camp
            WorldMap.Place h = Crews.home();
            double di = (h == null ? bi - 1 : h.i() + 0.5) - bi, dj = (h == null ? bj : h.j() + 0.5) - bj, km = Travel.map.km(bi, bj, bi + di, bj + dj), k = km < 1e-6 ? 0 : Math.min(1, NIGHT_KM / km);
            place(Math.max(0, Math.min(Travel.map.h - 1, bi + di * k)), Math.max(0, Math.min(Travel.map.w - 1, bj + dj * k)));
        }
        String s = "Out past the guard at two in the morning" + (things ? ", with everything they took from you" : "; your things are still in the camp of " + t.name + " (Actions, Carried off)") + ". You walk till the light: you are " + Travel.where() + ".";
        tellGm("held: " + String.join(", ", ps.stream().map(q -> pl.character(q).name).toList()) + " slipped away from " + t.name + (things ? " with their things" : ""));
        for (Player q : ps) if (q != p) say(q, s);
        return s;
    }

    // ------------------------------------------------------------------ the ransom
    /** A slave's price a head, and for raiders what the things are worth if they are to come too; an army gives a prisoner his things back. */
    static long price(FalloutakPlugin pl, Raids.Taken t, boolean things) { return (long) with(pl, t).size() * Joining.price() + (things && !t.asks ? worth(t) : 0); }

    /** The hours till the word is home and the goods are here. */
    static double hours(Raids.Taken t) { WorldMap.Place h = Crews.home(); return h == null ? 0 : 2 * Travel.map.km(h.i(), h.j(), t.i, t.j) / Crews.DAY_KM * 24; }

    static double store(Base b) { double w = 0; for (Base.Pool x : b.pools.values()) if (!x.type.equals("Livestock")) w += x.count * Talks.valueD(x.type, x.tier, x.rarity); return w; }

    static String ransom(FalloutakPlugin pl, Player p, boolean things) {
        Raids.Taken t = of(pl, p);
        if (t == null) return "! nobody holds you";
        long price = price(pl, t, things);
        double has = store(pl.base);
        if (has < price) return "! the base's store is worth " + Barter.money((int) Math.round(has)) + ": they want " + Barter.money((int) price);
        double sent = 0;
        int n = 0;
        Map<Base.Pool, Integer> m = new java.util.LinkedHashMap<>(Raids.asked(pl.base, price / has));
        for (Base.Pool x : pl.base.pools.values()) if (!x.type.equals("Livestock")) m.putIfAbsent(x, 0);
        for (var e : m.entrySet()) { sent += e.getValue() * Talks.valueD(e.getKey().type, e.getKey().tier, e.getKey().rarity); }
        for (var e : m.entrySet()) while (sent < price && e.getValue() < e.getKey().count) { e.setValue(e.getValue() + 1); sent += Talks.valueD(e.getKey().type, e.getKey().tier, e.getKey().rarity); }
        for (var e : m.entrySet()) if (e.getValue() > 0 && pl.base.takeUnits(e.getKey().type, e.getKey().tier, e.getKey().rarity, e.getValue()) > 0) n += e.getValue();
        pl.base.save();
        double wait = hours(t);
        pass(pl, t, wait);
        List<Player> ps = with(pl, t);
        out(pl, t, ps, things || t.asks);
        String s = "The word went home and the goods came: " + n + " units of the store for you, " + Hud.hours(wait) + " later. " + Hud.cap(t.name) + " let you go"
                + (things || t.asks ? " with your things." : "; your things they keep.");
        tellGm("held: " + n + " units (" + price + ") paid to " + t.name + " for " + ps.size() + " of the party");
        for (Player q : ps) if (q != p) say(q, s);
        return s;
    }

    // ------------------------------------------------------------------ an army's questions: the GM's
    /** What the players say to them goes to the GM. */
    static String answer(FalloutakPlugin pl, Player p, String text) {
        Raids.Taken t = of(pl, p);
        if (t == null || !t.asks) return "! nobody asks you anything";
        if (text == null || text.isBlank()) return "! you say nothing";
        Asks.add(p, pl.character(p), "an answer to " + t.name, text.strip());
        String s = pl.character(p).name + " answers them: \u201c" + text.strip() + "\u201d";
        for (Player q : with(pl, t)) if (q != p) say(q, s);
        return s + ". What they make of it, the GM tells.";
    }

    /** What this army wants of a prisoner (the 278th), for the GM. */
    static String wants(String key) {
        String side = Arena.faction(key);
        return side != null && BLEED.contains(side) ? "They bleed a prisoner for answers: they keep him while they think he has any left, and kill who seems worth nothing. He walks free only as their agent or by another deal."
                : "They want to know whether he is a criminal: if not they may let him go, if he is they lock him up.";
    }

    /** The GM's page: what they decide over them. */
    static void decide(FalloutakPlugin pl, Player g, Raids.Taken t) {
        if (!g.hasPermission("falloutak.gm")) return;
        java.util.function.Consumer<Player> back = x -> Raids.gmPage(pl, x), again = x -> { if (Raids.st.taken.contains(t)) decide(pl, x, t); else Raids.gmPage(pl, x); };
        List<Player> ps = with(pl, t);
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        double now = pl.roster.pop.worldHours;
        boolean know = Raids.st.told.getOrDefault(t.key, -1.0) > now;
        lines.add(line(Hud.cap(t.name) + " hold " + names(t) + (ps.isEmpty() ? "" : ", " + Math.max(0, pl.character(ps.get(0)).day() - t.day) + " days now") + ". " + wants(t.key), NamedTextColor.GOLD));
        lines.add(line("Their opinion of the party: " + Reputation.of(t.key) + ". What they hold for or against it: " + record(t.key), NamedTextColor.WHITE));
        for (Asks.Ask a : Asks.open()) if (a.what.equals("an answer to " + t.name)) lines.add(line(a.character + " said: \u201c" + a.text + "\u201d", NamedTextColor.WHITE));
        if (ps.isEmpty()) { lines.add(line("None of them is on the server now.", NamedTextColor.GRAY)); Menus.menu(g, "They decide", lines, b, back); return; }
        b.add(btn("Let go, with their things", "where they are now", x -> { free(pl, t, true, "let you go, with your things"); again.accept(x); }));
        b.add(btn("Let go, without their things", "those stay in the camp", x -> { free(pl, t, false, "let you go; your things they keep"); again.accept(x); }));
        b.add(btn("Let go as their agents", "with their things; a note for you that each of them works for " + t.name, x -> {
            for (Player q : ps) Asks.add(q, pl.character(q), "an agent of " + t.name, "let go on a deal: his orders, and what follows if he breaks it, are yours");
            free(pl, t, true, "let you go, with your things. You work for them now");
            again.accept(x);
        }));
        b.add(btn("Ransomed out of the base's store (" + Barter.money((int) price(pl, t, false)) + ")", "a slave's price a head, their things with them", x -> { say(x, ransom(pl, ps.get(0), true)); again.accept(x); }));
        b.add(btn("They go on asking a week", "the week goes by", x -> { spend(pl, t, 7, "The same questions, the same cell."); again.accept(x); }));
        b.add(btn("Locked up...", "so many weeks, then free with their things", x -> Menus.ask(x, "Locked up", "The time goes by for them at once.",
                List.of(Ui.In.numberRange("w", Component.text("Weeks"), 1, 52).step(1f).initial(4f).width(300).build()),
                Menus.form("Lock them up", "", (v, y) -> { int w = Math.round(v.getFloat("w")); spend(pl, t, 7 * w, w + " weeks behind their bars."); free(pl, t, true, "let you go after " + w + " weeks, with your things"); again.accept(y); }), again)));
        b.add(btn("They hurt them", "Pain +" + Txt.f(Try.PAIN), x -> {
            for (Player q : ps) { hurt(pl.character(q)); say(q, "! they beat you for an answer (Pain +" + Txt.f(Try.PAIN) + ")"); pl.save(q.getUniqueId()); }
            again.accept(x);
        }));
        b.add(btn("They know all about the base: " + (know ? "YES" : "NO"), "for " + Math.round(TOLD_DAYS / 30) + " months their own raids on it are twice as likely, if they are enemies", x -> {
            if (know) Raids.st.told.remove(t.key); else Raids.st.told.put(t.key, now + TOLD_DAYS * 24);
            Raids.save();
            again.accept(x);
        }));
        for (Player q : ps) b.add(btn("They kill " + pl.character(q).name, "for good", x -> Menus.ask(x, "They kill " + pl.character(q).name + "?", "His final death: nobody brings him back.", List.of(),
                btn("Kill him", "", y -> { say(y, kill(pl, t, q)); again.accept(y); }), again)));
        Menus.menu(g, "They decide", lines, b, back);
    }

    /** The last deeds of the party this people remembers. */
    static String record(String key) {
        List<String> l = new ArrayList<>();
        for (int i = Reputation.ledger.size() - 1; i >= 0 && l.size() < 5; i--) { Reputation.Deed d = Reputation.ledger.get(i); if (d.faction().equals(key)) l.add(d.why() + " (" + (d.delta() > 0 ? "+" : "") + d.delta() + ")"); }
        return l.isEmpty() ? "nothing." : String.join("; ", l) + ".";
    }

    private static void free(FalloutakPlugin pl, Raids.Taken t, boolean things, String how) {
        List<Player> ps = with(pl, t);
        out(pl, t, ps, things);
        for (Player q : ps) { say(q, Hud.cap(t.name) + " " + how + "."); on(pl, q); }
    }

    private static void spend(FalloutakPlugin pl, Raids.Taken t, int days, String how) {
        String r = pass(pl, t, days * 24);
        for (Player q : with(pl, t)) { say(q, how + (r.isEmpty() ? "" : "\n" + r)); menu(pl, q); }
    }

    private static void hurt(Character c) { c.survival.put(Rules.Stat.PAIN, Math.min(100, c.survival.getOrDefault(Rules.Stat.PAIN, 0.0) + Try.PAIN)); }

    static String kill(FalloutakPlugin pl, Raids.Taken t, Player q) {
        Character c = pl.character(q);
        c.hp = Math.min(c.hp, -c.hpMax());
        c.dead = true;
        Laurels.died(c);
        Own o = t.players.get(q.getUniqueId().toString());
        if (o != null) o.free = true;   // his things lie in their camp
        Raids.save();
        pl.save(q.getUniqueId());
        for (Player x : pl.getServer().getOnlinePlayers()) if (x == q || of(pl, x) == t) say(x, "! " + Hud.cap(t.name) + " shoot " + c.name + ". He is dead for good.");
        return c.name + " is dead.";
    }

    // ------------------------------------------------------------------ the days there
    /** The hours go by for all who are held there: under a roof, fed for the work, asleep by night. */
    static String pass(FalloutakPlugin pl, Raids.Taken t, double hours) {
        List<String> news = new ArrayList<>();
        Character lead = null;
        for (Player q : with(pl, t)) {
            Character c = pl.character(q);
            if (lead == null) lead = c;
            boolean outside = c.outside, food = c.baseFood, water = c.baseWater;
            double dt;
            for (double h = 0; h < hours - 1e-9 && !c.dead; h += dt) {
                dt = Math.min(1, hours - h);
                double at = c.hourOfDay();
                c.outside = c.working = false;
                c.locationRads = 0;
                c.baseFood = c.baseWater = true;
                c.sleeping = at >= 22 || at < Bivouac.DAWN;
                String r = Hud.pass(c, dt * 60);
                if (r != null) news.add(c.name + ": " + r);
            }
            c.sleeping = false;
            c.outside = outside; c.baseFood = food; c.baseWater = water;
        }
        if (lead != null) {
            if (lead.day() != Travel.marchDay) { Travel.marchDay = lead.day(); Travel.marched = 0; }
            String weeks = Travel.catchUp(lead.day());
            Travel.renew(lead.day());
            if (!weeks.isEmpty()) tellGm("travel: " + weeks);
            Travel.save();
        }
        return String.join("\n", news);
    }

    private static void wait(FalloutakPlugin pl, Player p, int days) {
        Raids.Taken t = of(pl, p);
        if (t == null) { Travel.menu(pl, p); return; }
        String r = pass(pl, t, days * 24);
        String s = (days == 1 ? "A day" : days + " days") + " go by: " + (t.asks ? "the same questions, the same cell." : "carrying, digging, a bowl of what they leave.") + (r.isEmpty() ? "" : "\n" + r);
        for (Player q : with(pl, t)) if (q != p) say(q, s);
        say(p, s);
        menu(pl, p);
    }

    static void menu(FalloutakPlugin pl, Player p) {
        Raids.Taken t = of(pl, p);
        if (t != null && t.key.isEmpty()) { Raids.home(pl, t, "freed from " + t.name); t = null; }
        if (t == null) { Travel.menu(pl, p); return; }
        page(pl, p, t);
    }

    private static void page(FalloutakPlugin pl, Player p, Raids.Taken t) {
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        List<Player> ps = with(pl, t);
        Character c = pl.character(p);
        lines.add(line(Hud.cap(t.name) + (t.asks ? " hold you: they want to know where your base is, who guards it and what is in it." : " keep you as slaves."), NamedTextColor.RED));
        WorldMap.Place h = Crews.home();
        lines.add(line("With you: " + String.join(", ", ps.stream().map(q -> pl.character(q).name).toList()) + ". " + c.timeText() + (h == null ? "" : ", " + Math.round(Travel.map.km(h.i(), h.j(), t.i, t.j)) + " km from home")
                + ". Your things lie in their camp; the clothes they left you.", NamedTextColor.WHITE));
        String no = Try.again(c, SLIP);
        double one = chance(pl, t, ps, false), two = chance(pl, t, ps, true);
        lines.add(line("The guard: " + eyes(t.key) + " against the worst Sneak of you. " + (no.isEmpty() ? "One try a week; caught, they beat you." : "After the last try they watch you closely" + no.replace("! it was just tried", "") + "."), NamedTextColor.GRAY));
        if (no.isEmpty()) {
            b.add(btn("Slip away by night (" + Math.round(100 * one) + " %)", "all of you together, without your things: those stay in the camp until somebody comes for them", x -> { say(x, slip(pl, x, false, pl.rnd)); on(pl, x); }));
            b.add(btn("Your things first, then away (" + Math.round(100 * two) + " %)", "past the guard twice: out with everything", x -> { say(x, slip(pl, x, true, pl.rnd)); on(pl, x); }));
        }
        if (t.asks) b.add(btn("Answer them...", "what you say, true or not; what comes of it the GM tells", x -> Menus.ask(x, "They ask", "Where your base is, who guards it, what is in it, what you have done.",
                List.of(Ui.In.text("a", Component.text("You say")).maxLength(250).build()), Menus.form("Say it", "", (v, y) -> { say(y, answer(pl, y, v.getText("a"))); on(pl, y); }), y -> on(pl, y))));
        if (!t.asks && !Raids.shut(pl.production) && !Raids.onTheRun() && h != null) {   // an army's price is a deal: the GM's
            long heads = price(pl, t, false), all = price(pl, t, true);
            String when = "the word home and the goods back take " + Hud.hours(hours(t)) + "; out of the base's store";
            b.add(btn("Be ransomed (" + Barter.money((int) heads) + ")", when + "; your things they keep", x -> { say(x, ransom(pl, x, false)); on(pl, x); }));
            if (all > heads) b.add(btn("... and your things (" + Barter.money((int) all) + ")", when, x -> { say(x, ransom(pl, x, true)); on(pl, x); }));
        }
        b.add(btn("A day goes by", t.asks ? "they ask, you say nothing" : "a slave's day", x -> wait(pl, x, 1)));
        b.add(btn("A week goes by", "", x -> wait(pl, x, 7)));
        if (t.asks && p.hasPermission("falloutak.gm")) b.add(btn("GM: what they decide", "free, a deal, a prison, or worse", x -> decide(pl, x, t)));
        if (p.hasPermission("falloutak.gm")) b.add(btn("GM: they go free", "with everything they had", x -> { List<Player> l = with(pl, t); out(pl, t, l, true); for (Player q : l) say(q, Hud.cap(t.name) + " let you go, with your things."); on(pl, x); }));
        Menus.menu(p, t.asks ? "Prisoners" : "Slaves", lines, b, null);
    }

    /** The page after a try: this one, or the road again. */
    private static void on(FalloutakPlugin pl, Player p) { if (is(pl, p)) menu(pl, p); else Travel.menu(pl, p); }
}
