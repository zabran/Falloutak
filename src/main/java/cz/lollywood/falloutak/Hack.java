package cz.lollywood.falloutak;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.function.IntSupplier;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

/**
 * A MACHINE TAKEN OVER (TODO 230 and the skills audit, 214). The 211th (Marek 12-25): *"I would use a bit different rules than the taming, since here you need access point.
 * So, if the robots/drons are comunicating with outside or controlled, you are instead being man in the middle, decrypting it and forcing it to do you work. We should reuse
 * the terminal hacking rules for that."* Machines alone, never people. The terminals' rules are {@link ShelterAi}'s (the 191st-192nd):
 * <ul>
 *   <li><b>the access point</b>: a link, for a machine that speaks with somebody (flown by an operator, one of a commanded net, or two and more of a group together): with a
 *       <b>link radio</b> on him (the 212th: *"it needs some device - what are they most likely to use with satalites likely out of order? Radio?"*: radio it is, the satellites are dead; the reach
 *       by the set, {@link #RADIOS}); the port on its body, with the Pip-Boy's own cable, from {@value #PORT}: the only way into one alone with its last order, which speaks with nobody;</li>
 *   <li><b>looked over</b>: what it is and which version runs in it, Computer Science {@value #LOOK} (a roll below it), {@value #LOOK_AP} AP; a model once looked over is known for good, by all;</li>
 *   <li><b>decrypted</b>: its key has a character for every {@value #STEP} of its strength ({@link #length}: a rifle drone 8, a security robot 9, a heavy humanoid 12) and never changes; a go
 *       of {@value #GO_AP} AP tells which characters were right (Computer Science {@value #READ}, as on a terminal): one a {@value #READ} of the skill, twice as many with <i>Power User</i>,
 *       under {@value #READ} a roll for one; what one has read, all have;</li>
 *   <li><b>forced</b>: the emergency stop answers to half the key, everything to the whole of it, {@value #FORCE_AP} AP: switched off it stands whole; taken over it fights its own side when he
 *       orders it ({@link #ORDER_AP} AP, none from {@value #VOICE}), with <i>Daemon</i> by itself with his Computer Science for its skill; after the fight it stands stopped, whole;</li>
 *   <li><i>Backdoor</i>: a model he has once got into, and every machine on a net he has a machine of, stay open to him: no key;</li>
 *   <li><b>a written hack</b> (*"these can be used and works perfectly with no skill, but only for the exact model and it takes a lot of high skill work to make them"*): anybody within reach of a
 *       machine of that very model has it at once, {@value #FORCE_AP} AP. Written at the base from a stopped one: the strength a gate, {@link #days} of evenings, fewer above it; from the hack
 *       for a sister model {@value #ADAPT_PCT} % of the need and half the days, as from the version before.</li>
 * </ul>
 * [the form his; the reach, AP, lengths and days mine, EXAMPLE]
 */
final class Hack {
    private Hack() {}

    static final double RADIO = 20, PORT = 2;

    /** The link radios (Alarms, `designs.json`) and how far each reaches [mine, EXAMPLE]: a rewired handset, a soldier's software radio, a cognitive radio (it also reads a character more a go). */
    static final Map<String, Double> RADIOS = new java.util.LinkedHashMap<>(Map.of("Rewired handset", 10.0, "Software radio", RADIO, "Cognitive radio", 40.0));
    static final String BEST = "Cognitive radio";

    /** The best radio he carries into the fight; "" none. */
    static String radio(Battle.State s) {
        String best = "";
        if (s != null && s.saved != null) for (org.bukkit.inventory.ItemStack it : s.saved) {
            Production.Design d = it == null ? null : Items.made(Items.id(it));
            if (d != null && RADIOS.containsKey(d.name) && RADIOS.get(d.name) > RADIOS.getOrDefault(best, 0.0)) best = d.name;
        }
        return best;
    }

    /** Machines that speak near him while he has nothing to answer them with: said, not hidden. */
    static String mute(Player p, Battle b, Battle.State s) {
        if (s == null || s.fight == null || !radio(s).isEmpty()) return "";
        for (Map.Entry<UUID, Battle.Target> e : s.fight.targets.entrySet()) {
            Entity x = open(e.getValue()) && linked(s.fight, e.getValue()) ? b.pl.getServer().getEntity(e.getKey()) : null;
            if (x != null && x.getWorld().equals(p.getWorld()) && x.getLocation().distance(p.getLocation()) <= RADIO) return e.getValue().name + " speaks over the radio. With a link radio (Alarms: a rewired handset, a software radio) you could get into it from here; without one only by its port, within " + Txt.f(PORT) + " blocks.";
        }
        return "";
    }
    static final int LOOK_AP = 2, GO_AP = 3, FORCE_AP = 2, ORDER_AP = 1, VOICE = 100, STEP = 15, LEAST = 20, LOOK = 40, READ = 50, ADAPT_PCT = 60;

    /** The makes whose models differ by a part only: what was written for one helps with the next. */
    static final List<java.util.Set<String>> SISTERS = List.of(java.util.Set.of("security-robot", "security-robot-laser"), java.util.Set.of("humanoid-light", "humanoid-medium", "humanoid-heavy"));

    static java.util.Set<String> sisters(String foe) { for (java.util.Set<String> s : SISTERS) if (s.contains(foe)) return s; return java.util.Set.of(foe); }

    static String name(String foe) { Arena.Foe f = Arena.FOES.get(foe); return f == null ? foe : f.name(); }

    /** How strong it is (the law of taming, by its kill XP): what its key's length, its hack's gate and days come from. */
    static int strength(String foe) { return Math.max(LEAST, Rules.tameNeed(Math.max(0, Arena.xpOfKey(foe)))); }

    /** Its key's characters. */
    static int length(String foe) { return (int) Math.ceil(strength(foe) / (double) STEP); }

    /** What the emergency stop answers to: half the key. */
    static int half(String foe) { return (length(foe) + 1) / 2; }

    /** The characters a go tells him: one a 50 of Computer Science, twice with Power User; under 50 none is sure. */
    static int reads(Character c) { return (int) Math.floor(c.skill("Computer Science") / READ) * (c.hasPerk("Power User") ? 2 : 1); }

    static boolean written(Population pop, String foe) { return pop.hacks.getOrDefault(foe, Double.POSITIVE_INFINITY) <= pop.worldHours; }

    /** A machine somebody could get into: it runs, it is not ours. */
    static boolean open(Battle.Target t) { return t != null && t.machine && !t.dead && !t.stopped && !t.escaped && !t.ally && t.owner == null && t.wheels == null && t.foe != null; }

    /** It speaks with somebody: its operator over the radio, the net it is commanded on, or another of its group; not on a wire (the kite), not while a jammer cuts it. */
    static boolean linked(Battle.Fight f, Battle.Target t) {
        if (t.linkLost || "drone-kite".equals(t.foe)) return false;
        if (t.operator != null || t.net) return true;
        if (f != null) for (Battle.Target o : f.targets.values()) if (o != t && o.group == t.group && open(o)) return true;
        return false;
    }

    static double reach(Battle.Fight f, Battle.Target t, String radio) { return reach(f, t, radio, null); }

    static double reach(Battle.Fight f, Battle.Target t, String radio, Character c) { return linked(f, t) ? Math.max(PORT, RADIOS.getOrDefault(radio, 0.0) * (Feats.is(c, "Radio Ham") ? Feats.HAM : 1)) : PORT; }

    // ------------------------------------------------------------------ what Computer Science does by itself, and Radio Ham's ear (the 214th: *"Pilot and CS seem still a bit weaker"*)
    /** % to hit with a smart weapon, a smart sight or a guided round: he has set it for his own hand: 1 for every 10 points. */
    static int tuned(Character c) { return (int) Math.floor(Math.max(0, c.skill("Computer Science")) / 10); }

    /** What a computer does for any theory, whatever its science: 1 % faster for every 10 points of the best Computer Science at the table. */
    static double models(List<Production.Worker> crew) {
        double best = 0;
        for (Production.Worker w : crew) best = Math.max(best, w.skill("Computer Science"));
        return 1 + Math.max(0, best) / 1000;
    }

    /** Whose people speak by radio: the towns' and the communities' patrols, the traders, the armies, the machines; not the raiders and not the beasts. */
    static boolean onAir(String kind) { return kind != null && (kind.startsWith("patrol:") || kind.startsWith("army:") || kind.startsWith("robot:") || kind.equals("traders")); }

    /** *Radio Ham* on the road: who is on the air within {@link Feats#HEARS_KM} km, the nearest first, and which way. */
    static String heard(WorldMap map, double i, double j) {
        if (map == null || Double.isNaN(i) || Double.isNaN(j)) return "";
        Map<String, String> l = new java.util.LinkedHashMap<>();
        List<WorldMap.Src> near = new ArrayList<>();
        for (WorldMap.Src x : map.bases) if (!x.cleared && !x.gone && onAir(x.key) && map.km(i, j, x.i + 0.5, x.j + 0.5) <= Feats.HEARS_KM) near.add(x);
        near.sort(java.util.Comparator.comparingDouble(x -> map.km(i, j, x.i + 0.5, x.j + 0.5)));
        for (WorldMap.Src x : near) {
            WorldMap.Kind k = map.kinds.get(x.key);
            l.putIfAbsent(x.key, (k == null ? x.group : k.name()) + ", " + Txt.f(Math.round(map.km(i, j, x.i + 0.5, x.j + 0.5))) + " km " + way(x.i + 0.5 - i, x.j + 0.5 - j));
        }
        return l.isEmpty() ? "" : "On the air: " + String.join("; ", l.values().stream().limit(5).toList()) + ".";
    }

    /** The world map's rows go south, its columns east. */
    static String way(double di, double dj) {
        if (Math.hypot(di, dj) < 1) return "from here";
        String[] w = {"to the east", "to the south-east", "to the south", "to the south-west", "to the west", "to the north-west", "to the north", "to the north-east"};
        return w[(int) Math.floorMod(Math.round(Math.toDegrees(Math.atan2(di, dj)) / 45), 8L)];
    }

    static List<UUID> near(Player p, Battle b, Battle.State s) {
        List<UUID> l = new ArrayList<>();
        if (s == null || s.fight == null) return l;
        String radio = radio(s);
        for (Map.Entry<UUID, Battle.Target> e : s.fight.targets.entrySet()) {
            if (!open(e.getValue())) continue;
            Entity x = b.pl.getServer().getEntity(e.getKey());
            if (x != null && x.getWorld().equals(p.getWorld()) && x.getLocation().distance(p.getLocation()) <= reach(s.fight, e.getValue(), radio, b.pl.character(p)) + 0.5) l.add(e.getKey());
        }
        return l;
    }

    /** The machines he has turned and may order now. */
    static List<UUID> mine(Player p, Battle.State s) {
        List<UUID> l = new ArrayList<>();
        if (s != null && s.fight != null) for (Map.Entry<UUID, Battle.Target> e : s.fight.targets.entrySet()) {
            Battle.Target t = e.getValue();
            if (p.getUniqueId().equals(t.hacker) && !t.daemon && !t.ordered && !t.dead && !t.stopped) l.add(e.getKey());
        }
        return l;
    }

    /** His Backdoor into it: the model once got into, or a machine of its net that is his. */
    static boolean back(Battle.Fight f, Character c, UUID who, Battle.Target t) {
        if (!c.hasPerk("Backdoor")) return false;
        if (c.hacked.contains(t.foe)) return true;
        if (f != null && linked(f, t)) for (Battle.Target o : f.targets.values()) if (who.equals(o.hacker) && o.netWas == t.group) return true;
        return false;
    }

    /** Looked over: known for good; "" = he sees what it is, else what he is told. */
    static String look(Population pop, Character c, Battle.Target t, IntSupplier d100) {
        double ch = Rules.criticalChance(c.skill("Computer Science"), LOOK);
        if (!Rules.sure(ch)) { int d = d100.getAsInt(); if (d > ch && !Feats.breaks(c)) return "Computer Science " + Math.round(c.skill("Computer Science")) + " against " + LOOK + " (d100 " + d + " vs " + Math.round(ch) + " %): noise, nothing you know."; }
        pop.models.add(t.foe);
        return "";
    }

    /** A go at the key: how many characters it told. */
    static int go(Character c, Battle.Target t, IntSupplier d100) { return go(c, t, false, d100); }

    static int go(Character c, Battle.Target t, boolean best, IntSupplier d100) {
        int n = reads(c);
        if (n == 0) n = Feats.passes(c, d100.getAsInt(), Rules.criticalChance(c.skill("Computer Science"), READ)) ? 1 : 0;
        if (n > 0 && best) n++;
        n = Math.min(n, length(t.foe) - t.key);
        t.key += n;
        return n;
    }

    /** The key as his screen shows it: the characters read, a blank for each still hidden (the same all through the fight). */
    static String key(Battle.Target t) {
        Random r = new Random(t.name.hashCode() * 31L + t.foe.hashCode());
        List<Integer> order = new ArrayList<>();
        int n = length(t.foe);
        char[] k = new char[n];
        for (int i = 0; i < n; i++) { k[i] = "0123456789ABCDEF".charAt(r.nextInt(16)); order.add(i); }
        java.util.Collections.shuffle(order, r);
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < n; i++) s.append(i > 0 && i % 4 == 0 ? " " : "").append(order.indexOf(i) < t.key ? k[i] : '_');
        return s.toString();
    }

    /** In: it stops, or it is his. */
    static void force(Character c, UUID who, Battle.Target t, boolean off) {
        c.hacked.add(t.foe);
        t.netWas = t.group;
        if (off) { t.stopped = true; return; }
        t.ally = t.paid = true;
        t.talking = t.flees = false;
        t.group = Npcs.group(Npcs.Side.PARTY);
        t.operator = null;   // a flown one: his link is yours now
        t.linkLost = false;
        t.hacker = who;
        t.daemon = c.hasPerk("Daemon");
        t.ordered = false;
        if (t.daemon) t.skill = (int) Math.round(c.skill("Computer Science"));
    }

    /** The steps, one of the fight's actions each (Q): "look", "go", "off", "take". */
    static String act(Player p, Battle b, UUID id, String step) {
        Battle.State s = b.state(p);
        if (s == null || s.fight == null) return "! a hack is one of the fight's actions";
        if (s.enemyTurn) return "! their turn: wait";
        if (!near(p, b, s).contains(id)) return "! no machine to get into: its link with a link radio (a rewired handset 10 blocks, a software radio " + Txt.f(RADIO) + "), its port from " + Txt.f(PORT);
        Battle.Target t = s.fight.targets.get(id);
        Character c = b.pl.character(p);
        Population pop = b.pl.roster.pop;
        boolean sure = written(pop, t.foe) || back(s.fight, c, p.getUniqueId(), t);
        if (step.equals("look")) {
            if (pop.models.contains(t.foe)) return "! you know what it is";
            if (!b.pay(p, s, c, LOOK_AP, "listening to " + t.name)) return "! not enough AP (" + LOOK_AP + ")";
            String no = look(pop, c, t, b.d100);
            b.pl.roster.save();
            b.show(p, s, c, no.isEmpty() ? t.name + ": known" : "nothing you know");
            return no.isEmpty() ? model(s.fight, t) : no;
        }
        if (step.equals("go")) {
            if (!pop.models.contains(t.foe)) return "! look it over first: what it is, which version runs in it";
            if (t.key >= length(t.foe)) return "! you have its key";
            if (!b.pay(p, s, c, GO_AP, "decrypting " + t.name)) return "! not enough AP (" + GO_AP + ")";
            int n = go(c, t, linked(s.fight, t) && radio(s).equals(BEST), b.d100);
            b.show(p, s, c, key(t));
            b.tell(s.fight, p.getName() + " on " + t.name + "'s " + (linked(s.fight, t) ? "link" : "port") + ": " + key(t) + " (" + t.key + " of " + length(t.foe) + ")", NamedTextColor.AQUA);
            return n == 0 ? "Nothing right this time: " + key(t) : n + " more: " + key(t);
        }
        boolean off = step.equals("off");
        if (!sure && t.key < (off ? half(t.foe) : length(t.foe))) return "! its key first: " + key(t) + (off ? " (the emergency stop answers to half of it)" : "");
        if (!b.pay(p, s, c, FORCE_AP, (off ? "stopping " : "taking over ") + t.name)) return "! not enough AP (" + FORCE_AP + ")";
        long xp = Battle.xpOf(t);
        force(c, p.getUniqueId(), t, off);
        if (b.pl.getServer().getEntity(id) instanceof LivingEntity le) b.label(le, t);
        String award = off ? "" : " " + b.pl.roster.killAward(List.of(p), List.of(xp), t.name + " turned in the fight");
        b.tell(s.fight, p.getName() + (off ? " stops " + t.name + ": it stands where it is, whole." : (sure ? " has " + t.name + " at once" : " speaks to " + t.name + " in its master's voice") + ": it is yours now"
                + (t.daemon ? ", his program fights it by itself." : ", it waits for his orders.") + award), NamedTextColor.GREEN);
        b.show(p, s, c, t.name + (off ? " off" : " turned") + " (" + FORCE_AP + " AP)");
        b.checkOver(p, s, c);
        return off ? t.name + " is off." : t.name + " is yours" + (t.daemon ? "." : ": order it when it should shoot.");
    }

    /** What a look tells. */
    static String model(Battle.Fight f, Battle.Target t) {
        int v = 1 + Math.floorMod(t.foe.hashCode(), 9), w = Math.floorMod(t.foe.hashCode() / 9, 10);
        return name(t.foe) + ", software " + v + "." + w + "; its key has " + length(t.foe) + " characters, its emergency stop answers to " + half(t.foe) + ". "
                + (linked(f, t) ? "It speaks with " + (t.operator != null ? "its operator" : "the others of its net") + ": sit in the middle and listen." : "It speaks with nobody: only the port on its body.");
    }

    static int orderAp(Character c) { return Math.round(c.skill("Computer Science")) >= VOICE ? 0 : ORDER_AP; }

    /** His word to one he has turned: it fights in its next slot of the order. */
    static String order(Player p, Battle b, UUID id) {
        Battle.State s = b.state(p);
        if (s == null || s.enemyTurn || !mine(p, s).contains(id)) return "! nothing of yours to order now";
        Battle.Target t = s.fight.targets.get(id);
        int ap = orderAp(b.pl.character(p));
        if (ap > 0 && !b.pay(p, s, b.pl.character(p), ap, "ordering " + t.name)) return "! not enough AP (" + ap + ")";
        t.ordered = true;
        return t.name + " will go for them in its turn.";
    }

    /** Its turn: true = it stands and waits (turned, without a Daemon and without an order). */
    static boolean waits(Battle.Target t) {
        if (t == null || t.hacker == null || t.daemon) return false;
        if (t.ordered) { t.ordered = false; return false; }
        return true;
    }

    /** After the fight: the turned ones stand stopped, whole (stripped twice as rich, or taken to the base). */
    static List<String> afterFight(Battle.Fight f) {
        List<String> l = new ArrayList<>();
        if (f != null) for (Battle.Target t : f.targets.values()) if (t.hacker != null && !t.dead && !t.stopped) { t.stopped = true; t.ally = false; l.add(t.name + " stands still, whole: strip it, or take it to the base."); }
        return l;
    }

    // ------------------------------------------------------------------ at the base
    /** Whether a hack for a sister model is there to start from. */
    static boolean adapts(Population pop, String foe) { for (String x : sisters(foe)) if (!x.equals(foe) && written(pop, x)) return true; return false; }

    /** The gate to write it: how strong it is, {@value #ADAPT_PCT} % of that from a sister's (production's needs are never rolled). */
    static int writeNeed(Population pop, String foe) { return (int) Math.ceil(strength(foe) * (adapts(pop, foe) ? ADAPT_PCT / 100.0 : 1)); }

    /** The days of evenings it takes him: a fifth of its strength (a security robot 26), fewer by how far he is above the need, half with Power User, half from a sister's. */
    static double days(Population pop, String foe, Character c) {
        double d = strength(foe) / 5.0 * (adapts(pop, foe) ? 0.5 : 1) / Math.max(1, Math.min(4, c.skill("Computer Science") / writeNeed(pop, foe)));
        return Math.max(1, Math.ceil(d * (c.hasPerk("Power User") ? 0.5 : 1)));
    }

    static String write(Population pop, Character c, String foe) {
        long cs = Math.round(c.skill("Computer Science"));
        if (pop.hacks.containsKey(foe)) return "! a hack for that model is " + (written(pop, foe) ? "written" : "being written");
        if (cs < writeNeed(pop, foe)) return "! Computer Science " + cs + " of " + writeNeed(pop, foe);
        double d = days(pop, foe, c);
        pop.models.add(foe);
        pop.hacks.put(foe, pop.worldHours + 24 * d);
        return "You start on a hack for this very model (" + name(foe) + "): " + Txt.f(d) + " days of evenings. Then anybody of you takes one over at once in a fight, whatever he knows of computers.";
    }

    /** The line of a stopped machine's page. */
    static String state(Population pop, String foe) {
        Double at = pop.hacks.get(foe);
        return at == null ? null : written(pop, foe) ? "A hack for this very model is written: anybody of you takes one over at once in a fight."
                : "A hack for this very model is being written: " + Txt.f(Math.ceil((at - pop.worldHours) / 24)) + " more days.";
    }

    static void buttons(Player p, Battle b, Battle.State s, List<Ui.Btn> l) {
        Character c = b.pl.character(p);
        Population pop = b.pl.roster.pop;
        for (UUID id : mine(p, s)) l.add(Menus.btn("Order " + s.fight.targets.get(id).name + " to fight", (orderAp(c) == 0 ? "no AP" : orderAp(c) + " AP") + ": in its next turn it goes for its own side", x -> { Menus.say(x, order(x, b, id)); Menus.fightActions(x); }));
        for (UUID id : near(p, b, s)) {
            Battle.Target t = s.fight.targets.get(id);
            boolean sure = written(pop, t.foe) || back(s.fight, c, p.getUniqueId(), t), known = pop.models.contains(t.foe);
            String way = linked(s.fight, t) ? "its link" : "the port on its body";
            int cs = (int) Math.round(c.skill("Computer Science"));
            if (sure || t.key >= length(t.foe)) step(l, b, id, "take", "Take over " + t.name, FORCE_AP + " AP, " + (written(pop, t.foe) ? "with the hack written for this very model" : sure ? "by your back door" : "you have its key") + (c.hasPerk("Daemon") ? ": your program fights it by itself" : ": it fights its own side on your order"));
            if (sure || t.key >= half(t.foe)) step(l, b, id, "off", "Stop " + t.name, FORCE_AP + " AP: it stands where it is, whole");
            if (sure) continue;
            if (!known) step(l, b, id, "look", "Listen to " + t.name, LOOK_AP + " AP: what it is and which version runs in it, by " + way + "; your Computer Science " + cs + " against " + LOOK);
            else if (t.key < length(t.foe)) step(l, b, id, "go", "Decrypt " + t.name + ": " + key(t), GO_AP + " AP a go, by " + way + ": your Computer Science " + cs + " tells " + (reads(c) > 0 ? reads(c) + " of its characters"
                    : "one on a roll at " + Math.round(Rules.criticalChance(cs, READ)) + " %") + "; it never changes, and what one of you has read you all have; half of it stops it, all of it makes it yours");
        }
    }

    private static void step(List<Ui.Btn> l, Battle b, UUID id, String step, String name, String tip) { l.add(Menus.btn(name, tip, x -> { Menus.say(x, act(x, b, id, step)); Menus.fightActions(x); })); }
}
