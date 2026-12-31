package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.line;
import static cz.lollywood.falloutak.Menus.say;

/**
 * TODO 65, THE KIT (Lore `06` §7.1, RULED 11-29; the 168th: *"another TODO, so group management should also manage equipment"*), and WHAT A MAN CARRIES (the 269th: *"seems like
 * seriously a lot compared to what I would expect. Also, the carry capacity should coontain the food, water, armor, guns, personal items etc."*).
 * <ul>
 *   <li><b>the kit</b>: what a group's people have at a job ({@link #JOBS}: its guards, its crews outside, its caravans) is chosen on the group's page, one gun and one armour a
 *   job ({@link Order}), out of the store's own parts ({@link Base#assemble}): the guards have theirs as long as they stand guard ({@link #tick}), a crew and a caravan draw it as
 *   they set out ({@link #draw}) and give it back at home ({@link #back}). As many have it as the store can arm, the rest their own pistol. It counts in every fight
 *   ({@link #harm}, {@link Crews#harm}), in the group's clout and on the wall ({@link Locals}); a fight costs rounds ({@link #fought}), the dead of a lost one leave theirs behind
 *   ({@link #lost});</li>
 *   <li><b>the load</b>: a man walks all day, day after day, under {@link Rules#marchKg} (not his limit, under which he only moves), and out of that come first his own things
 *   ({@value #THINGS} kg), {@value #FOOD_DAYS} days' food, a day's water and his arms ({@link #own}); what is left is for goods, finds or what he saves out of a lost base
 *   ({@link #room}). Well armed he brings less.</li>
 * </ul>
 */
final class Kit {
    private Kit() {}

    static final String GUARDS = "guards", CREWS = "crews", CARAVANS = "caravans", BEST = "best";
    static final List<String> JOBS = List.of(GUARDS, CREWS, CARAVANS);
    /**
     * A man's own things on the road, kg [inf: a pack 1.5, a blanket 1.6, a tarpaulin 0.8, spare clothes and socks 1.2, a mess tin, spoon and cup 0.4, bottles 0.3, a knife 0.2,
     * matches, a candle, soap and thread 0.4, bandages 0.2, a rain cape 0.4; hikers call up to 9 kg without food and water a light pack]; the pistol of his own with its rounds;
     * the days' food he has with him [mine: the next town or the way home].
     */
    static final double THINGS = 7, OWN_ARMS = 1;
    static final int FOOD_DAYS = 2;
    /** The rounds a man fires in a fight outside (of the {@link Locals#ROUNDS} he has), what the fight takes off his gun and armour, % [mine, EXAMPLE]. */
    static final int FIGHT_ROUNDS = 15;
    static final double FIGHT_WEAR = 2;

    /** What a job's people are to have: a gun's design key ("" their own, {@link #BEST} the store's best) and an armour set ("" their own clothes). */
    static final class Order {
        String gun = "", set = "";
    }

    /** What they do have, out of the store: so many guns with their rounds, so many sets of armour, at their condition. */
    static final class Held {
        String gun = "", load = "", set = "";
        int guns, rounds, sets;
        double gunCond, setCond;

        boolean empty() { return guns <= 0 && rounds <= 0 && sets <= 0; }

        /** Kilos of it all. */
        double kg() {
            Production.Design g = Production.DESIGNS.get(gun), r = Production.DESIGNS.get(load);
            return (g == null ? 0 : guns * Items.kg(Items.madeId(g))) + (r == null ? 0 : rounds * Items.kg(Items.madeId(r))) + sets * setKg(set);
        }

        /** The guns there are rounds for. */
        int loaded() { return Math.min(guns, rounds / FIGHT_ROUNDS); }

        Battle.Weapon weapon() { Production.Design g = Production.DESIGNS.get(gun); return g == null ? null : Battle.GEAR.get(g.name); }
    }

    static double setKg(String set) { Data.Armour a = set == null || set.isEmpty() ? null : Data.ARMOUR.get(set); return a == null ? 0 : a.weightKg(); }

    static Order order(Population.Group g, String job) { Order o = g == null || g.kit == null ? null : g.kit.get(job); return o == null ? new Order() : o; }

    private static Order make(Population.Group g, String job) {
        if (g.kit == null) g.kit = new LinkedHashMap<>();
        return g.kit.computeIfAbsent(job, k -> new Order());
    }

    // ------------------------------------------------------------------ out of the store and back
    /** The gun an order means now: the design chosen, or the best the store can arm a man with. */
    static Production.Design gun(Base b, Order o) { return o.gun.isEmpty() || b == null ? null : o.gun.equals(BEST) ? Locals.gun(b) : Production.DESIGNS.get(o.gun); }

    /** The set's pieces as designs, empty when one has none. */
    static List<Production.Design> pieces(String set) {
        List<Production.Design> l = new ArrayList<>();
        Data.Armour a = set == null || set.isEmpty() ? null : Data.ARMOUR.get(set);
        if (a != null) for (String slot : a.pieces()) { Production.Design d = Production.piece(set, slot); if (d == null) return List.of(); l.add(d); }
        return l;
    }

    /** How many whole sets of it the store's parts make: its pieces share their parts. */
    static int sets(Base b, String set) {
        List<Production.Design> l = pieces(set);
        if (l.isEmpty()) return 0;
        Map<String, Integer> need = new LinkedHashMap<>();
        for (Production.Design d : l) {
            if (b.canAssemble(d) < 1) return 0;
            for (Production.Part p : d.parts) need.merge(p.type + "|" + p.tier + "|" + p.rarity(d), p.count, Integer::sum);
        }
        int n = Integer.MAX_VALUE;
        for (var e : need.entrySet()) { String[] k = e.getKey().split("\\|"); n = Math.min(n, b.count(k[0], Integer.parseInt(k[1]), Integer.parseInt(k[2])) / Math.max(1, e.getValue())); }
        return n == Integer.MAX_VALUE ? 0 : n;
    }

    /** So many men are given what the order says, as far as the store goes. */
    static Held draw(Base b, Order o, int men) { return fill(b, o, new Held(), men); }

    /** What they hold brought to the order: another gun or armour chosen goes back first, what is over too, what is missing is drawn. */
    static Held fill(Base b, Order o, Held h, int men) {
        if (b == null) return h;
        boolean best = o.gun.equals(BEST);
        if (h.guns > 0 && (o.gun.isEmpty() || !best && !o.gun.equals(h.gun))) guns(b, h, h.guns, true);
        if (h.sets > 0 && !o.set.equals(h.set)) armour(b, h, h.sets);
        if (h.guns > men) guns(b, h, h.guns - men, false);
        if (h.sets > men) armour(b, h, h.sets - men);
        Production.Design g = h.guns > 0 ? Production.DESIGNS.get(h.gun) : gun(b, o);
        Battle.Weapon w = g == null ? null : Battle.GEAR.get(g.name);
        if (w != null && !o.gun.isEmpty()) {
            Production.Design r = h.rounds > 0 ? Production.DESIGNS.get(h.load) : Locals.rounds(b, w);
            int k = Math.min(men - h.guns, b.canAssemble(g));
            if (r != null) {   // a gun is given with its rounds, else not at all
                int makes = Math.max(1, r.makes), can = b.canAssemble(r) * makes, want = h.guns * Locals.ROUNDS - h.rounds;
                k = Math.max(0, Math.min(k, (can - Math.max(0, want)) / Locals.ROUNDS));
                double c = k > 0 ? b.assemble(g, k, true) : -1;
                if (c >= 0) { h.gunCond = (h.gunCond * h.guns + c * k) / (h.guns + k); h.guns += k; h.gun = g.key(); }
                int batches = Math.min(b.canAssemble(r), (int) Math.ceil(Math.max(0, h.guns * Locals.ROUNDS - h.rounds) / (double) makes));
                if (h.guns > 0 && batches > 0 && b.assemble(r, batches)) { h.rounds += batches * makes; h.load = r.key(); }
            }
        }
        int s = Math.min(men - h.sets, sets(b, o.set));
        if (s > 0) {
            double c = 0;
            List<Production.Design> l = pieces(o.set);
            for (Production.Design d : l) c += b.assemble(d, s, true);
            h.setCond = (h.setCond * h.sets + c / l.size() * s) / (h.sets + s);
            h.sets += s;
            h.set = o.set;
        }
        return h;
    }

    /** All of it back into the store as its parts, at its condition. */
    static void back(Base b, Held h) { if (b != null && h != null) { guns(b, h, h.guns, true); armour(b, h, h.sets); } }

    private static void guns(Base b, Held h, int n, boolean all) {
        Production.Design g = Production.DESIGNS.get(h.gun), r = Production.DESIGNS.get(h.load);
        int rounds = all ? h.rounds : Math.min(h.rounds, n * Locals.ROUNDS);
        if (g != null && n > 0) b.disassemble(g, n, h.gunCond);
        if (r != null && rounds >= Math.max(1, r.makes)) b.disassemble(r, rounds, 100);
        h.guns -= n; h.rounds -= rounds;
        if (h.guns <= 0) { h.gun = h.load = ""; h.gunCond = 0; }
    }

    private static void armour(Base b, Held h, int n) {
        if (n > 0) for (Production.Design d : pieces(h.set)) b.disassemble(d, n, h.setCond);
        h.sets -= n;
        if (h.sets <= 0) { h.set = ""; h.setCond = 0; }
    }

    /** A fight outside: rounds fired, everything a little worn. */
    static void fought(Held h) {
        if (h == null) return;
        h.rounds = Math.max(0, h.rounds - h.loaded() * FIGHT_ROUNDS);
        h.gunCond = Math.max(0, h.gunCond - FIGHT_WEAR);
        h.setCond = Math.max(0, h.setCond - FIGHT_WEAR);
    }

    /** {@code dead} of {@code men} left where they fell with what they had. */
    static void lost(Held h, int dead, int men) {
        if (h == null || dead <= 0 || men <= 0) return;
        double left = Math.max(0, 1 - dead / (double) men);
        h.guns = (int) Math.round(h.guns * left); h.rounds = (int) Math.round(h.rounds * left); h.sets = (int) Math.round(h.sets * left);
    }

    // ------------------------------------------------------------------ the guards
    /** How many of a group stand guard: of its count and of its rows. */
    static int guards(Population pop, Population.Group g) {
        int n = 0;
        for (var e : g.doing.entrySet()) if (Population.guardActivity(e.getKey())) n += Math.max(0, e.getValue());
        for (Population.Person p : pop.membersOf(g.name)) if (Captives.guarding(p)) n++;
        return n;
    }

    /** The guards of our groups have what they are to have, as the store and their number are now; {@code true} when anything moved. */
    static boolean tick(Population pop, Base b) {
        boolean moved = false;
        for (Population.Group g : pop.groups) {
            if (!g.faction.isEmpty() || g.kit == null && g.guardKit == null) continue;
            Held h = g.guardKit == null ? new Held() : g.guardKit;
            int guns = h.guns, rounds = h.rounds, sets = h.sets;
            String was = h.gun + h.set;
            fill(b, order(g, GUARDS), h, guards(pop, g));
            g.guardKit = h.empty() ? null : h;
            moved |= guns != h.guns || rounds != h.rounds || sets != h.sets || !was.equals(h.gun + h.set);
        }
        return moved;
    }

    /** Does any of the group hold a gun of the base's (06b §4: its clout doubled while its kit holds weapons). */
    static boolean armed(Population.Group g) {
        if (g.guardKit != null && g.guardKit.guns > 0) return true;
        for (Crews.Crew c : Crews.crews) if (c.group.equals(g.name) && c.kit != null && c.kit.guns > 0) return true;
        for (Caravans.Trip t : Caravans.trips) if (t.group.equals(g.name) && t.leader.isEmpty() && t.kit != null && t.kit.guns > 0) return true;
        return false;
    }

    /** What one on the wall has: the {@code k}-th guard of his group (from 0) his kit's, or null where the kit does not reach. */
    record Given(Battle.Weapon gun, String set, double setCond) {}

    static Given given(Population.Group g, int k) {
        Held h = g == null ? null : g.guardKit;
        return h == null ? new Given(null, "", 0) : new Given(k < h.loaded() ? h.weapon() : null, k < h.sets ? h.set : "", h.setCond);
    }

    // ------------------------------------------------------------------ in a fight
    /** The statblock in the kit's armour (a copy), the same one without. */
    static Character dressed(Character sb, String set, double cond) {
        if (sb == null || pieces(set).isEmpty()) return sb;
        Character c = Store.fromJson(Store.toJson(sb));
        c.armour.clear();
        for (Production.Design d : pieces(set)) c.armour.put(d.slot, new Character.Worn(set, d.slot, cond, c.fit()));
        return c;
    }

    /** What these people of one group do in a fight ({@link Crews#harm}), the first of them with the kit. */
    static double harm(Population pop, Character sb, List<String> members, Held h) {
        if (sb == null) return 0;
        Character on = h == null || h.sets <= 0 ? sb : dressed(sb, h.set, h.setCond);
        Battle.Weapon gun = h == null ? null : h.weapon();
        Map<Integer, Double> head = new LinkedHashMap<>();   // one of the count is like another with the same things
        double s = 0;
        int k = 0;
        for (String id : members) {
            boolean g = gun != null && k < h.loaded(), a = h != null && k < h.sets;
            k++;
            Population.Person p = Population.isHead(id) ? null : pop.person(id);
            s += p != null ? Crews.harm(a ? on : sb, p, g ? gun : null) : head.computeIfAbsent((g ? 1 : 0) + (a ? 2 : 0), x -> Crews.harm(a ? on : sb, null, g ? gun : null));
        }
        return s;
    }

    // ------------------------------------------------------------------ the load
    /** A body that runs on power has no food or water with it. */
    private static boolean eats(Character sb) { return !"power".equals(sb.tpl().needs()); }

    /** What a man of this statblock has on him before any goods, kg, with {@code arms} kg of arms and armour. */
    static double own(Character sb, double arms) {
        return THINGS + (eats(sb) ? FOOD_DAYS * Caravans.KEEP_FOOD * Items.unitKg("Food", 3) + Caravans.KEEP_WATER * Items.unitKg("Water", 3) : 0) + arms;
    }

    /** His arms, kg, by an order: the gun with its rounds and the set, else his own pistol and what his statblock wears. */
    static double arms(Base b, Character sb, Order o) {
        Production.Design g = gun(b, o);
        Battle.Weapon w = g == null ? null : Battle.GEAR.get(g.name);
        Production.Design r = w == null ? null : Locals.rounds(b, w);
        return (g == null ? OWN_ARMS : Items.kg(Items.madeId(g)) + (r == null ? 0 : Locals.ROUNDS * Items.kg(Items.madeId(r)))) + (o.set.isEmpty() ? sb.wornKg() : setKg(o.set));
    }

    /** The mean man's arms, kg, by what {@code men} hold: who has none of the kit has his own. */
    static double arms(Character sb, Held h, int men) {
        if (men <= 0) return 0;
        return h == null ? OWN_ARMS + sb.wornKg() : (h.kg() + Math.max(0, men - h.guns) * OWN_ARMS + Math.max(0, men - h.sets) * sb.wornKg()) / men;
    }

    /** The goods a man of this statblock can bring on foot, kg, over what is his own. */
    static double room(Character sb, double arms) { return Math.max(0, Rules.marchKg(sb.capacityKg()) - own(sb, arms)); }

    /** The same of one of a group as it stands: {@code h} what {@code men} of it hold; "" = a plain human for hire. */
    static double room(FalloutakPlugin pl, String group, Held h, int men) { Character sb = Locals.statblock(pl, group); return room(sb, arms(sb, h, men)); }

    /** ... and as it would set out to this job now. */
    static double room(FalloutakPlugin pl, String group, String job) { Character sb = Locals.statblock(pl, group); return room(sb, arms(pl.base, sb, order(pl.roster.pop.group(group), job))); }

    /** A plain man with his own things, for the pages. */
    static String plain(FalloutakPlugin pl) {
        Character sb = Locals.statblock(pl, "");
        double all = Rules.marchKg(sb.capacityKg()), own = own(sb, arms(sb, null, 1));
        return "a plain man walks all day under " + Math.round(all) + " kg, " + Math.round(own) + " of it his own things, food, water and arms: " + Math.round(all - own) + " kg are left";
    }

    // ------------------------------------------------------------------ the page
    static String jobName(String job) { return switch (job) { case GUARDS -> "Guards"; case CREWS -> "Crews outside"; default -> "Caravans"; }; }

    /** What an order says, in words. */
    static String text(Order o) {
        Production.Design g = Production.DESIGNS.get(o.gun);
        return (o.gun.isEmpty() ? "their own pistols" : o.gun.equals(BEST) ? "the best gun in the store" : g == null ? o.gun : g.name) + ", " + (o.set.isEmpty() ? "their own clothes" : o.set);
    }

    /** The guns with rounds the store can arm somebody with, by their damage; those chosen stay in the list. */
    static List<String> choices(Base b, String now) {
        List<String> l = new ArrayList<>();
        for (Production.Design d : Production.DESIGNS.values()) {
            Battle.Weapon g = Battle.GEAR.get(d.name);
            if (g == null || d.armour() || !(g.skill.equals("Guns") || g.skill.equals("Bows")) || g.blastMax > 0 || g.maxDmg <= 1) continue;
            if (d.key().equals(now) || b.canAssemble(d) > 0 && Locals.rounds(b, g) != null) l.add(d.key());
        }
        l.sort(java.util.Comparator.comparingDouble(k -> { Battle.Weapon g = Battle.GEAR.get(Production.DESIGNS.get(k).name); return -(g.minDmg + g.maxDmg); }));
        return l;
    }

    /** The armour the store can put on somebody, the best class first; no power armour (it needs its training). */
    static List<String> suits(Base b, String now) {
        List<String> l = new ArrayList<>();
        for (Data.Armour a : Data.ARMOUR.values()) if (!a.powerArmour() && !l.contains(a.name()) && (a.name().equals(now) || sets(b, a.name()) > 0)) l.add(a.name());
        l.sort(java.util.Comparator.comparingDouble(k -> -Data.ARMOUR.get(k).dt("Normal")));
        return l;
    }

    static String gunTip(Base b, String key) {
        if (key.isEmpty()) return "what they came with";
        if (key.equals(BEST)) { Production.Design d = Locals.gun(b); return d == null ? "none now" : "now: " + d.name; }
        Production.Design d = Production.DESIGNS.get(key);
        Battle.Weapon g = Battle.GEAR.get(d.name);
        return "damage " + g.minDmg + "-" + g.maxDmg + ", " + Txt.f(Math.round(10 * Items.kg(Items.madeId(d))) / 10.0) + " kg; the store's parts make " + b.canAssemble(d);
    }

    static String suitTip(Base b, String set) {
        if (set.isEmpty()) return "what they came in";
        Data.Armour a = Data.ARMOUR.get(set);
        return "DT " + a.dt("Normal") + ", DR " + Math.round(a.dr("Normal")) + " %, " + Txt.f(a.weightKg()) + " kg; the store's parts make " + sets(b, set);
    }

    /** What the guards have and what a crew or a caravan would leave with: the page's lines. */
    static List<String> lines(FalloutakPlugin pl, Population.Group g) {
        List<String> l = new ArrayList<>();
        for (String job : JOBS) {
            Order o = order(g, job);
            String s = jobName(job) + ": " + text(o) + ".";
            if (job.equals(GUARDS)) {
                int n = guards(pl.roster.pop, g);
                Held h = g.guardKit;
                s += " " + n + " on guard" + (n > 0 && !(o.gun.isEmpty() && o.set.isEmpty()) ? ": " + (o.gun.isEmpty() ? "" : (h == null ? 0 : h.guns) + " have the gun" + (h == null || h.guns == 0 ? "" : ", " + h.rounds + " rounds"))
                        + (o.gun.isEmpty() || o.set.isEmpty() ? "" : ", ") + (o.set.isEmpty() ? "" : (h == null ? 0 : h.sets) + " the armour") : "") + ".";
            } else s += " Each then has " + Math.round(room(pl, g.name, job)) + " kg left for " + (job.equals(CREWS) ? "what they bring home" : "goods") + ".";
            l.add(s);
        }
        return l;
    }

    static void page(FalloutakPlugin pl, Player p, String group) {
        Population.Group g = pl.roster.pop.group(group);
        if (g == null) { Menus.groups(p); return; }
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        lines.add(line("What " + g.name + "'s people have at each job, out of the base's store. The guards keep theirs while they stand guard; crews and caravans take theirs as they set out and give it back at home. "
                + "Who gets none has a pistol of his own.", NamedTextColor.GRAY));
        lines.add(line("What a man carries: " + plain(pl) + " for goods. The heavier his arms, the less he brings.", NamedTextColor.GRAY));
        for (String s : lines(pl, g)) lines.add(line(s, NamedTextColor.WHITE));
        for (String job : JOBS) {
            Order o = order(g, job);
            List<String> guns = new ArrayList<>(List.of("", BEST));
            guns.addAll(choices(pl.base, o.gun));
            b.add(btn(jobName(job) + ": the gun", text(o), x -> Menus.pick(x, jobName(job) + " of " + g.name + ": the gun", "Each gets " + Locals.ROUNDS + " rounds with it.", guns,
                    k -> (k.equals(o.gun) ? "✔ " : "") + (k.isEmpty() ? "Their own" : k.equals(BEST) ? "The best there is" : Production.DESIGNS.get(k).name), k -> gunTip(pl.base, k),
                    (y, k) -> { say(y, set(pl, g, job, k, null)); page(pl, y, g.name); }, y -> page(pl, y, g.name))));
            List<String> suits = new ArrayList<>(List.of(""));
            suits.addAll(suits(pl.base, o.set));
            b.add(btn(jobName(job) + ": the armour", text(o), x -> Menus.pick(x, jobName(job) + " of " + g.name + ": the armour", "Its weight comes out of what they can bring.", suits,
                    k -> (k.equals(o.set) ? "✔ " : "") + (k.isEmpty() ? "Their own clothes" : k), k -> suitTip(pl.base, k),
                    (y, k) -> { say(y, set(pl, g, job, null, k)); page(pl, y, g.name); }, y -> page(pl, y, g.name))));
        }
        Menus.menu(p, "Equipment of " + g.name, lines, b, x -> Menus.group(x, g.name));
    }

    /** Chooses a job's gun or armour (null = as it is); the guards change at once. */
    static String set(FalloutakPlugin pl, Population.Group g, String job, String gun, String set) {
        Order o = make(g, job);
        if (gun != null) o.gun = gun;
        if (set != null) o.set = set;
        if (job.equals(GUARDS)) tick(pl.roster.pop, pl.base);
        pl.roster.save();
        return jobName(job) + " of " + g.name + ": " + text(o) + (job.equals(GUARDS) ? "." : ", from the next time they set out.");
    }
}
