package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * A PLAYER PLAYS ONE OF THE BASE'S PEOPLE (TODO 282, the 264th: *"I would rather let players play as people from local groups."*): when the base is raided and his own
 * character is away (or down), he takes one of ours for the fight, by his group's statblock, a named one with his own wounds [the kit and the order mine]: whoever is
 * on guard first, then the rest who can fight. His own character, his pack and his place are kept aside, in memory and in a file, and come back when he leaves
 * the fight, quits, or joins again after a crash. What the man earns goes to his GROUP's pool (as every PC's does); if he dies, he is dead: the player may take the next.
 * <p>His arms come out of the store: the best gun its parts and rounds allow now, and go back into it as the fight left them; with nothing there he brings his own
 * pipe pistol, which is nobody's stock.</p>
 */
final class Locals {
    private Locals() {}

    /** One who can fight: his group, his name or his head's id, and whether he is on guard. */
    record One(String group, String id, String label, boolean guard) {}

    /** What is kept aside of the player: his character, his pack; whom he plays, and what the store lent (a design's key → how many). */
    static final class Kept {
        Character own;
        ItemStack[] pack;
        One one;
        final Map<String, Integer> lent = new LinkedHashMap<>();
        /** A guard's armour out of his kit, its pieces lent. */
        String set = "";
    }

    static final Map<UUID, Kept> kept = new HashMap<>();
    /** The rounds he takes along, and his own when the store has no gun [mine]. */
    static final int ROUNDS = 45, OWN_ROUNDS = 24;
    static final String OWN = "Pipe pistol";
    static Path folder;

    static boolean is(UUID u) { return kept.containsKey(u); }

    static Character own(UUID u) { Kept k = kept.get(u); return k == null ? null : k.own; }

    // ------------------------------------------------------------------ who can fight
    /** Those away from the base: the crews out and the caravans' people. */
    static Set<String> away() {
        Set<String> s = new HashSet<>();
        for (Crews.Crew c : Crews.crews) s.addAll(c.members);
        for (Caravans.Trip t : Caravans.trips) s.addAll(t.members);
        return s;
    }

    /** Counted among a group's heads, and no fighters (`06` §7.1: the children and the old eat, no work). */
    static final Set<String> UNFIT = Set.of("children", "old", "the old", "elderly", "dependants", "sick");

    private static boolean not(String activity) { String a = activity == null ? "" : activity.trim().toLowerCase(java.util.Locale.ROOT); return UNFIT.contains(a) || Population.OUTSIDE.contains(a); }

    /** Everyone at home who can fight, the guards first: no captive, robot, child, old, sick or badly hurt one, nobody at work outside, none played already. */
    static List<One> free(Population pop) {
        Set<String> out = away();
        for (Kept k : kept.values()) out.add(k.one.id());
        List<One> guards = new ArrayList<>(), rest = new ArrayList<>();
        for (Population.Person p : pop.people) {
            if (p.captive || p.machine || p.group.isBlank() || out.contains(p.name) || p.hpMax > 0 && p.hp * 2 < p.hpMax || not(p.activity) || "dead".equalsIgnoreCase(p.state)) continue;
            boolean g = Captives.guarding(p);
            (g ? guards : rest).add(new One(p.group, p.name, p.name, g));
        }
        for (Population.Group g : pop.groups) {
            if (!g.faction.isEmpty()) continue;
            int on = 0, able = g.heads;
            for (var e : g.doing.entrySet()) { if (Population.guardActivity(e.getKey())) on += Math.max(0, e.getValue()); if (not(e.getKey())) able -= Math.max(0, e.getValue()); }
            for (int k = 1, n = 0; k <= g.heads && n < able; k++) {
                String id = Population.headId(g.name, k);
                if (out.contains(id)) continue;
                n++;
                One o = new One(g.name, id, "one of " + g.name, n <= on);
                (o.guard() ? guards : rest).add(o);
            }
        }
        guards.addAll(rest);
        return guards;
    }

    /** The Guns of a plain guard whose group nobody has given a sheet yet (a patrol's man shoots as well) [mine]. */
    static final double PLAIN = 60;

    /** A group's statblock, or a plain guard's while the GM has made it none. */
    static Character statblock(FalloutakPlugin pl, String group) {
        Character sb = pl.roster.statblock(group);
        if (sb != null) return sb;
        Character c = Character.sample(group);
        c.created = true;
        c.name = group;
        c.effects.clear();
        int k = Rules.skillIndex("Guns");
        c.points[k] += Math.max(0, PLAIN - c.skill("Guns"));
        c.hp = c.hpMax();
        return c;
    }

    /** His sheet: his group's statblock, a copy of his own; a named one's wounds. */
    static Character sheet(FalloutakPlugin pl, One o) { return sheet(pl, o, "", 0); }

    /** The same in his kit's armour ({@link Kit}). */
    static Character sheet(FalloutakPlugin pl, One o, String set, double cond) {
        Character c = Store.fromJson(Store.toJson(Kit.dressed(statblock(pl, o.group()), set, cond)));
        c.name = o.label();
        c.group = o.group();
        c.dead = false;
        Population.Person p = Population.isHead(o.id()) ? null : pl.roster.pop.person(o.id());
        c.hp = p != null && p.hpMax > 0 ? Math.max(1, Math.min(c.hpMax(), (int) Math.round(c.hpMax() * (double) p.hp / p.hpMax))) : c.hpMax();
        return c;
    }

    // ------------------------------------------------------------------ the arms
    /** The best gun the store can arm a man with now (its parts, its rounds), or null. */
    static Production.Design gun(Base b) {
        Production.Design best = null;
        double w = 0;
        for (Production.Design d : Production.DESIGNS.values()) {
            Battle.Weapon g = Battle.GEAR.get(d.name);
            if (g == null || !(g.skill.equals("Guns") || g.skill.equals("Bows")) || g.blastMax > 0 || g.maxDmg <= 1 || d.armour() || b.canAssemble(d) < 1 || rounds(b, g) == null) continue;
            double v = (g.minDmg + g.maxDmg) * (g.skill.equals("Guns") ? 1 : 0.7);
            if (v > w) { w = v; best = d; }
        }
        return best;
    }

    /** The plainest load of a gun's calibre the store can make. */
    static Production.Design rounds(Base b, Battle.Weapon g) {
        Production.Design best = null;
        for (Production.Design d : Production.DESIGNS.values())
            if (d.category.equals(g.ammoKind) && d.needs.isEmpty() && b.canAssemble(d) > 0 && (best == null || d.tier < best.tier)) best = d;
        return best;
    }

    /** A guard's own kit (TODO 65): his gun, its rounds and his armour on him, taken out of what his group's guards hold; false when it does not reach him. */
    private static boolean kitted(FalloutakPlugin pl, Player p, Kept k) {
        Population.Group g = k.one.guard() ? pl.roster.pop.group(k.one.group()) : null;
        Kit.Held h = g == null ? null : g.guardKit;
        if (h == null) return false;
        if (h.sets > 0) {
            for (Production.Design d : Kit.pieces(h.set)) {
                ItemStack it = Items.piece(new Character.Worn(h.set, d.slot, h.setCond));
                switch (d.slot) {
                    case "Head" -> p.getInventory().setHelmet(it);
                    case "Legs" -> p.getInventory().setLeggings(it);
                    case "Feet" -> p.getInventory().setBoots(it);
                    default -> p.getInventory().setChestplate(it);
                }
            }
            k.set = h.set;
            h.sets--;
        }
        Production.Design gun = Production.DESIGNS.get(h.gun), load = Production.DESIGNS.get(h.load);
        if (h.loaded() < 1 || gun == null || load == null) return false;
        int n = Math.min(h.rounds, ROUNDS);
        p.getInventory().addItem(Items.made(gun, 1, h.gunCond), Items.made(load, n, 100));
        k.lent.merge(gun.key(), 1, Integer::sum);
        k.lent.merge(load.key(), n, Integer::sum);
        h.guns--; h.rounds -= n;
        return true;
    }

    private static void arm(FalloutakPlugin pl, Player p, Kept k) {
        if (kitted(pl, p, k)) return;
        Base b = pl.base;
        Production.Design g = b == null ? null : gun(b), r = g == null ? null : rounds(b, Battle.GEAR.get(g.name));
        if (g != null && r != null) {
            double c = b.assemble(g, 1, true);
            int n = Math.min(b.canAssemble(r), Math.max(1, (int) Math.ceil(ROUNDS / (double) Math.max(1, r.makes))));
            if (c >= 0 && n > 0 && b.assemble(r, n)) {
                p.getInventory().addItem(Items.made(g, 1, c), Items.made(r, n * Math.max(1, r.makes), 100));
                k.lent.merge(g.key(), 1, Integer::sum);
                k.lent.merge(r.key(), n * Math.max(1, r.makes), Integer::sum);
                return;
            }
        }
        Production.Design own = null, load = null;
        for (Production.Design d : Production.DESIGNS.values()) if (d.name.equals(OWN)) own = d;
        if (own != null) for (Production.Design d : Production.DESIGNS.values())
            if (d.category.equals(Battle.GEAR.get(OWN).ammoKind) && d.needs.isEmpty() && (load == null || d.tier < load.tier)) load = d;
        if (own != null && load != null) p.getInventory().addItem(Items.made(own, 1, 70), Items.made(load, OWN_ROUNDS, 100));
    }

    // ------------------------------------------------------------------ in and out of him
    /** The player becomes this one: his own character and pack aside. "!" when he cannot. */
    static String take(FalloutakPlugin pl, Player p, One o) {
        UUID u = p.getUniqueId();
        if (is(u)) return "! you play " + kept.get(u).one.label() + " already";
        if (pl.battle.inBattle(p)) return "! you are in a fight";
        Character c = sheet(pl, o);
        pl.save(u);
        Kept k = new Kept();
        k.own = pl.character(p);
        k.one = o;
        ItemStack[] was = p.getInventory().getContents();
        k.pack = new ItemStack[was.length];
        for (int i = 0; i < was.length; i++) k.pack[i] = was[i] == null ? null : was[i].clone();
        write(u, k.pack);
        kept.put(u, k);
        pl.characters.put(u, c);
        p.getInventory().clear();
        arm(pl, p, k);
        return "You play " + o.label() + (o.guard() ? ", who has the watch" : "") + " for this fight. Your own character is where you left him.";
    }

    /**
     * The player is himself again: the man's fate written to the base's people (dead: gone, and mourned; hurt: a named one's wounds), the lent arms back into the store
     * unless the base is {@code lost}. Returns what became of him, or null when he played nobody.
     */
    static String back(FalloutakPlugin pl, Player p, boolean lost) {
        UUID u = p.getUniqueId();
        Kept k = kept.remove(u);
        if (k == null) return null;
        Character c = pl.characters.get(u);
        boolean dead = c == null || c.dead || c.arrestAt >= 0 || c.hp <= -c.attrs(false)[Rules.E];
        if (!lost && pl.base != null) for (ItemStack it : p.getInventory().getContents()) {
            String id = Items.id(it);
            Production.Design d = id == null ? null : Items.made(id);
            int n = d == null ? 0 : Math.min(it.getAmount(), k.lent.getOrDefault(d.key(), 0));
            if (n <= 0) continue;
            k.lent.merge(d.key(), -n, Integer::sum);
            pl.base.disassemble(d, n, Items.madeCondition(it));
        }
        if (!lost && pl.base != null && !k.set.isEmpty()) for (ItemStack it : p.getInventory().getContents()) {
            Character.Worn w = it == null ? null : Items.worn(it);
            if (w != null && w.set().equals(k.set)) pl.base.disassemble(w);
        }
        p.getInventory().setContents(k.pack);
        pl.characters.put(u, k.own);
        forget(u);
        Items.redraw(p);
        String what = fate(pl, k.one, dead, c == null ? 0 : c.hp / (double) Math.max(1, c.hpMax()));
        pl.save(u);
        Log.send(p, Component.text(what + " You are yourself again.", dead ? NamedTextColor.RED : NamedTextColor.GRAY));
        return what;
    }

    /** What the fight did to one of ours. */
    static String fate(FalloutakPlugin pl, One o, boolean dead, double hp) {
        Population pop = pl.roster.pop;
        if (dead) {
            Population.Person p = Population.isHead(o.id()) ? null : pop.person(o.id());
            if (p != null) pop.people.remove(p); else if (Population.isHead(o.id())) pl.removeHead(o.id());
            Society.death(pop, o.group(), pop.worldHours);
        } else {
            Population.Person p = Population.isHead(o.id()) ? null : pop.person(o.id());
            if (p != null && p.hpMax > 0) { p.hp = Math.max(1, (int) Math.round(p.hpMax * Math.max(0, Math.min(1, hp)))); if (p.hp < p.hpMax) p.state = "wounded"; }
        }
        pl.roster.save();
        return o.label().substring(0, 1).toUpperCase(java.util.Locale.ROOT) + o.label().substring(1) + (dead ? " fell." : " lives.");
    }

    // ------------------------------------------------------------------ those nobody plays
    /** One of ours on the wall by himself: his group's figure with his kit, else the store's gun class in his hands, on the party's side. */
    static Battle.Target stand(FalloutakPlugin pl, Battle.Fight f, One o, Location at, Battle.Weapon store, Kit.Given kit) {
        Character sb = sheet(pl, o, kit.set(), kit.setCond());
        Battle.Weapon gun = kit.gun() != null ? kit.gun() : store;
        Arena.Foe body = Arena.FOES.get("patrol");
        if (body == null) return null;
        Battle.Target t = Npcs.target(o.label(), sb, Npcs.Side.PARTY);
        if (gun != null) { t.gun = gun; t.gunHealth = gun.maxHealth * 0.8; t.ammo = gun.magazine; }
        t.field = f.field;
        LivingEntity e = Arena.spawn(at.getWorld(), body, at, o.label());
        Npcs.setSide(e, o.label(), Npcs.Side.PARTY);
        f.dummies.add(e.getUniqueId());
        f.targets.put(e.getUniqueId(), t);
        pl.battle.label(e, t);
        return t;
    }

    // ------------------------------------------------------------------ his pack in a file, for a crash
    private static Path file(UUID u) { return folder == null ? null : folder.resolve(u + ".pack"); }

    private static void write(UUID u, ItemStack[] pack) {
        Path f = file(u);
        if (f == null) return;
        byte[] b = Battle.orElse(() -> ItemStack.serializeItemsAsBytes(pack), () -> null);
        if (b == null) return;
        try { Files.createDirectories(folder); Files.write(f, b); } catch (java.io.IOException e) { Menus.tellGm("! could not keep a pack aside: " + e); }
    }

    private static void forget(UUID u) {
        Path f = file(u);
        if (f != null) try { Files.deleteIfExists(f); } catch (java.io.IOException ignored) { }
    }

    /** He joins again after the server fell while he played another: his own pack back (his character was never overwritten). */
    static boolean recover(Player p) {
        Path f = file(p.getUniqueId());
        if (f == null || is(p.getUniqueId()) || !Files.exists(f)) return false;
        try {
            byte[] b = Files.readAllBytes(f);
            ItemStack[] pack = Battle.orElse(() -> ItemStack.deserializeItemsFromBytes(b), () -> null);
            if (pack == null) return false;
            p.getInventory().setContents(pack);
            forget(p.getUniqueId());
            Log.send(p, Component.text("The server fell while you played one of the base's people: your own pack is back.", NamedTextColor.AQUA));
            return true;
        } catch (java.io.IOException e) { return false; }
    }
}
