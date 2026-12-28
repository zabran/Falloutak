package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * NÁROĎÁK PTSD: A FIGHT SETTLED WITHOUT PLAYING IT (the 236th, 12-28: *"players should have button for this and if they all vote, GM gets screen with possible results and has option to tweek it,
 * add effects/injuries, remove equipment, add/remove loses etc."*). One who holds the achievement proposes it, everybody in the fight must want it. The GM's page then opens with what the two sides'
 * strength makes likely (the crews' own measure: {@link Crews#harm}, Lanchester's square law): each player's HP, bleeding, legs and pain after it, what each of theirs came to. He changes what he
 * likes and lets it happen. They do not lose it: nobody of the players dies by it.
 */
final class Settled {
    private Settled() {}

    /** What it cost one of the players: his HP after it, bleeding, broken legs, pain, a line of the GM's, the items he lost (id → how many). */
    static final class Cost { int hp, legs; double bleeding, pain; String line = ""; final Map<String, Integer> lost = new LinkedHashMap<>(); }

    static final String DEAD = "dead", FLED = "fled", CAUGHT = "gave up";
    static final List<String> ENDS = List.of(DEAD, FLED, CAUGHT);

    static final class Plan { final Map<UUID, Cost> costs = new LinkedHashMap<>(); final Map<UUID, String> ends = new LinkedHashMap<>(); double ours, theirs; }

    /** What he still owes to a settled fight, taken from his pack once he has it back. */
    static final Map<UUID, Map<String, Integer>> OWED = new HashMap<>();

    // ------------------------------------------------------------------ the vote
    static void button(FalloutakPlugin pl, Player p, Character c, Battle.Fight f, Runnable reopen, List<Ui.Btn> b) {
        if (f.over || f.settle.contains(p.getUniqueId())) return;
        int n = f.settle.size(), of = pl.battle.players(f).size();
        b.add(Menus.btn("Settle the fight without playing it (" + n + " of " + of + ")", "all of you must want it: you do not lose it, and the GM sets what it cost you (Nároďák PTSD)", x -> { if (!x.equals(vote(pl, x, f))) reopen.run(); }));   // the GM who tries it alone keeps his page
    }

    /** His yes; the GM whose page opened by it, or null. */
    static Player vote(FalloutakPlugin pl, Player p, Battle.Fight f) {
        if (!f.settle.add(p.getUniqueId())) return null;
        List<Player> all = pl.battle.players(f);
        long yes = all.stream().filter(q -> f.settle.contains(q.getUniqueId())).count();
        pl.battle.tell(f, pl.character(p).name + " would rather not play this fight out: " + yes + " of " + all.size() + (yes < all.size() ? " (Q: Settle the fight)." : ". The GM settles it."), NamedTextColor.GOLD);
        if (yes < all.size()) return null;
        f.plan = plan(pl, f);
        for (Player g : Bukkit.getOnlinePlayers()) if (g.hasPermission("falloutak.gm")) { page(pl, g, f); return g; }
        pl.battle.tell(f, "No GM is here to settle it: play on, or wait for one (his menu: The fight to settle).", NamedTextColor.GRAY);
        return null;
    }

    // ------------------------------------------------------------------ what is likely
    static Plan plan(FalloutakPlugin pl, Battle.Fight f) {
        Plan q = new Plan();
        List<Player> ps = pl.battle.players(f);
        for (Player p : ps) q.ours += Crews.harm(pl.character(p), null);
        for (Battle.Target t : f.targets.values()) if (!t.outOfIt()) { double h = Battle.killXp(t) / (double) Rules.KILL_XP * Math.max(0, t.hp) / Math.max(1, t.hpMax); if (t.ally) q.ours += h; else q.theirs += h; }
        double r = q.ours <= 0 ? 99 : q.theirs / q.ours, lost = Math.min(0.95, Crews.casualties(r));
        for (Player p : ps) {
            Character c = pl.character(p);
            Cost k = new Cost();
            k.hp = Math.max(1, (int) Math.round(Math.max(1, c.hp) * (1 - lost)));
            k.legs = c.brokenLegs;
            k.bleeding = lost > 0.5 ? Math.max(1, c.bleeding) : c.bleeding;
            k.pain = Math.min(75, c.survival.getOrDefault(Rules.Stat.PAIN, 0.0) + 3.0 * Math.max(0, c.hp - k.hp));   // three times the HP lost, as a hit's; never the paralysing stage
            q.costs.put(p.getUniqueId(), k);
        }
        int n = 0;
        for (Map.Entry<UUID, Battle.Target> t : f.targets.entrySet()) if (!t.getValue().ally && !t.getValue().outOfIt()) q.ends.put(t.getKey(), ++n % 4 == 0 && !t.getValue().machine ? FLED : DEAD);
        return q;
    }

    // ------------------------------------------------------------------ the GM's page
    /** The fight that waits to be settled, or null. */
    static Battle.Fight waiting(FalloutakPlugin pl) {
        for (Player p : Bukkit.getOnlinePlayers()) { Battle.State s = pl.battle.state(p); if (s != null && s.fight != null && s.fight.plan != null && !s.fight.over) return s.fight; }
        return null;
    }

    static void page(FalloutakPlugin pl, Player g, Battle.Fight f) {
        if (!g.hasPermission("falloutak.gm") || f.plan == null || f.over) return;
        Plan q = f.plan;
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        double r = q.ours <= 0 ? 99 : q.theirs / q.ours;
        lines.add(Menus.line("They all want this fight settled. Their strength is " + Txt.f(Math.round(r * 100) / 100.0) + " of the party's" + (r >= 1 ? ": played out, the party would lose it; it is not to end defeated, but dearly." : ".") + " Change what you like, then let it happen.", NamedTextColor.GOLD));
        for (Map.Entry<UUID, Cost> e : q.costs.entrySet()) {
            Player p = Bukkit.getPlayer(e.getKey());
            if (p == null) continue;
            Character c = pl.character(p);
            Cost k = e.getValue();
            lines.add(Menus.line(c.name + ": HP " + c.hp + " → " + k.hp + (k.bleeding > 0 ? ", bleeding " + Txt.f(k.bleeding) : "") + (k.legs > 0 ? ", " + k.legs + (k.legs == 1 ? " broken leg" : " broken legs") : "") + ", Pain " + Math.round(k.pain)
                    + (k.lost.isEmpty() ? "" : "; loses " + items(k.lost)) + (k.line.isBlank() ? "" : "; “" + k.line + "”"), NamedTextColor.WHITE));
            b.add(Menus.btn(c.name + ": what it cost", "his HP, bleeding, legs, pain, a line of yours", x -> cost(pl, x, f, p, c, k)));
            b.add(Menus.btn(c.name + ": take a thing from", "out of his pack, once the fight is over", x -> take(pl, x, f, p, c, k)));
        }
        Map<String, Integer> n = new LinkedHashMap<>();
        for (String s : q.ends.values()) n.merge(s, 1, Integer::sum);
        lines.add(Menus.line("Theirs: " + (n.isEmpty() ? "nobody" : String.join(", ", n.entrySet().stream().map(x -> x.getValue() + " " + x.getKey()).toList())) + ".", NamedTextColor.WHITE));
        for (String end : ENDS) b.add(Menus.btn("All of theirs: " + end, "", x -> { q.ends.replaceAll((u, s) -> end); page(pl, x, f); }));
        for (Map.Entry<UUID, String> e : new ArrayList<>(q.ends.entrySet())) {
            Battle.Target t = f.targets.get(e.getKey());
            if (t != null) b.add(Menus.btn(t.name + ": " + e.getValue(), "press: " + next(e.getValue()), x -> { q.ends.put(e.getKey(), next(e.getValue())); page(pl, x, f); }));
        }
        b.add(Menus.btn("Let it happen", "the fight ends as it stands here", x -> { done(pl, f); Menus.say(x, "The fight is settled."); }));
        b.add(Menus.btn("No: they play it out", "", x -> { f.plan = null; f.settle.clear(); pl.battle.tell(f, "The GM: this one you play out.", NamedTextColor.RED); }));
        Menus.menu(g, "A fight to settle", lines, b, Menus::gm);
    }

    static String next(String end) { return ENDS.get((ENDS.indexOf(end) + 1) % ENDS.size()); }

    private static String items(Map<String, Integer> m) { return String.join(", ", m.entrySet().stream().map(e -> e.getValue() + " × " + Items.title(e.getKey())).toList()); }

    private static void cost(FalloutakPlugin pl, Player g, Battle.Fight f, Player p, Character c, Cost k) {
        Menus.ask(g, c.name + ": what it cost", "After the fight he has:", List.of(
                Ui.In.numberRange("h", Component.text("HP"), 1, Math.max(2, c.hpMax())).step(1f).initial(Math.max(1, Math.min(c.hpMax(), k.hp))).width(300).build(),
                Ui.In.numberRange("b", Component.text("Bleeding (Blood a round)"), 0, 10).step(1f).initial((float) Math.min(10, Math.round(k.bleeding))).width(300).build(),
                Ui.In.numberRange("l", Component.text("Broken legs"), 0, 2).step(1f).initial(k.legs).width(300).build(),
                Ui.In.numberRange("p", Component.text("Pain"), 0, 100).step(5f).initial((float) Math.min(100, 5 * Math.round(k.pain / 5))).width(300).build(),
                Ui.In.text("t", Component.text("What happened to him (he reads it)")).initial(k.line).maxLength(200).build()),
                Menus.form("So be it", "", (v, x) -> {
                    k.hp = Math.round(v.getFloat("h")); k.bleeding = Math.round(v.getFloat("b")); k.legs = Math.round(v.getFloat("l")); k.pain = Math.round(v.getFloat("p"));
                    k.line = v.getText("t") == null ? "" : v.getText("t").strip();
                    page(pl, x, f);
                }), x -> page(pl, x, f));
    }

    private static void take(FalloutakPlugin pl, Player g, Battle.Fight f, Player p, Character c, Cost k) {
        Battle.State s = pl.battle.state(p);
        Map<String, Integer> has = new LinkedHashMap<>();
        for (ItemStack it : s != null && s.saved != null ? s.saved : p.getInventory().getContents()) { String id = Items.id(it); if (id != null && !Items.title(id).equals("Pip-Boy")) has.merge(id, it.getAmount(), Integer::sum); }
        k.lost.forEach((id, n) -> has.computeIfPresent(id, (i, h) -> h - n <= 0 ? null : h - n));
        List<String> ids = new ArrayList<>(has.keySet());
        Menus.pick(g, c.name + ": what does he lose?", ids.isEmpty() ? "He carries nothing of ours." : "One a press.", ids, i -> Items.title(i) + " (" + has.get(i) + ")", i -> "", (x, i) -> { k.lost.merge(i, 1, Integer::sum); take(pl, x, f, p, c, k); }, x -> page(pl, x, f));
    }

    // ------------------------------------------------------------------ it happens
    static void done(FalloutakPlugin pl, Battle.Fight f) {
        Plan q = f.plan;
        if (q == null || f.over) return;
        f.plan = null;
        List<Player> ps = pl.battle.players(f);
        if (ps.isEmpty()) return;
        List<Long> xp = new ArrayList<>();
        for (Map.Entry<UUID, String> e : q.ends.entrySet()) {
            Battle.Target t = f.targets.get(e.getKey());
            Entity en = Bukkit.getEntity(e.getKey());
            if (t == null || t.outOfIt()) continue;
            if (!t.paid) { xp.add(Battle.killXp(t)); t.paid = true; }
            switch (e.getValue()) {
                case DEAD -> { t.hp = 0; t.dead = true; }
                case CAUGHT -> t.gaveUp = true;
                default -> { t.escaped = true; if (en != null) en.remove(); }
            }
            if (en instanceof LivingEntity le && !t.escaped) pl.battle.label(le, t);
        }
        for (Map.Entry<UUID, Cost> e : q.costs.entrySet()) {
            Player p = Bukkit.getPlayer(e.getKey());
            if (p == null) continue;
            Character c = pl.character(p);
            Cost k = e.getValue();
            c.hp = Math.max(1, Math.min(c.hpMax(), k.hp));
            c.bleeding = k.bleeding;
            c.brokenLegs = Math.max(0, Math.min(2, k.legs));
            c.survival.put(Rules.Stat.PAIN, Math.max(0, Math.min(c.max(Rules.Stat.PAIN), k.pain)));
            if (!k.lost.isEmpty()) OWED.computeIfAbsent(p.getUniqueId(), u -> new LinkedHashMap<>()).putAll(k.lost);
            Log.send(p, Component.text("The fight is settled: HP " + c.hp + (c.bleeding > 0 ? ", bleeding" : "") + (c.brokenLegs > 0 ? ", " + c.brokenLegs + " broken leg(s)" : "") + (k.lost.isEmpty() ? "" : "; lost: " + items(k.lost)) + "." + (k.line.isBlank() ? "" : " " + k.line), NamedTextColor.GOLD));
        }
        if (!xp.isEmpty() && pl.roster != null) { String a = pl.roster.killAward(ps, xp, "a fight settled"); if (a != null && !a.isEmpty()) pl.battle.tell(f, a, NamedTextColor.GREEN); }
        Player p0 = ps.get(0);
        pl.battle.checkOver(p0, pl.battle.state(p0), pl.character(p0));
    }

    /** The things lost, taken once he has his own pack again. */
    static void collect(FalloutakPlugin pl) {
        if (OWED.isEmpty()) return;
        for (UUID u : new ArrayList<>(OWED.keySet())) {
            Player p = Bukkit.getPlayer(u);
            if (p == null || pl.battle.inBattle(p)) continue;
            for (Map.Entry<String, Integer> e : OWED.remove(u).entrySet()) for (int i = 0; i < e.getValue(); i++) Items.take(p, e.getKey());
        }
    }
}
