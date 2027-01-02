package cz.lollywood.falloutak;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * WHAT A PURCHASE GIVES TO WEAR (TODO 52, RULED 11-18 … 12-12; the options themselves are the GM's, in the private cos.json's generic key
 * {@code wear}: {things: [{name, as, base, slot, look, mods, other, others}], all: {other}}). A thing's numbers act only WHILE HE WEARS IT:
 * <ul><li>{@code circlet}: in the helmet's place (no armour of its own); <li>{@code piece}: a variant of a public armour row, worn in its slot,
 * its numbers on top of the row's; <li>{@code ring}: on a finger, so while it is on him anywhere; <li>{@code shield}: a variant of a public
 * shield's row, in the off hand as any ({@code 05c} §11).</ul>
 * {@code others} = its numbers on anybody but its owner (a thing bound to him). {@code all} = what the whole set does in a fight: every thing of
 * the option on him and its weapon among the two in his hands. Its own keys: {@code sneak_dark} (Cos), {@code unbent} (the anomalies of time and
 * gravity pass him by), {@code stare} (a foe stared down rolls worse, once a fight), {@code stare_free} (as often as he likes),
 * {@code near_to_hit} (what a foe close to him has to hit him).
 */
final class CosWear {
    private CosWear() {}

    record Thing(String option, String name, String as, String base, String slot, String look, int[] mods, Map<String, Double> other,
                 int[] othersMods, Map<String, Double> othersOther) {
        String effect(boolean own) { return SLOT + option + "|" + name + (own ? "" : "!"); }
    }

    /** By the option's id: its things, and what all of them do together. */
    static final Map<String, List<Thing>> OF = new LinkedHashMap<>();
    static final Map<String, Map<String, Double>> ALL = new LinkedHashMap<>();
    /** The thing's name on its item (its option is {@link Items#COS}). */
    static NamespacedKey KEY;
    static final String SLOT = "cos-wear:";

    /** The anomalies that bend time and gravity (`09c` §2: the throw, the pull, the lift, the time) [the pick mine]. */
    static final java.util.Set<String> BENT = java.util.Set.of("throw", "pull", "lift", "time");

    static void clear() { OF.clear(); ALL.clear(); }

    static void read(String option, JsonObject w) {
        List<Thing> l = new ArrayList<>();
        for (JsonElement e : w.getAsJsonArray("things")) {
            JsonObject t = e.getAsJsonObject(), o = t.has("others") ? t.getAsJsonObject("others") : new JsonObject();
            l.add(new Thing(option, Cos.str(t, "name"), Cos.str(t, "as"), Cos.str(t, "base"), Cos.str(t, "slot"), Cos.str(t, "look"),
                    Cos.mods(t), Cos.other(t), Cos.mods(o), Cos.other(o)));
        }
        OF.put(option, l);
        if (w.has("all")) ALL.put(option, Cos.other(w.getAsJsonObject("all")));
    }

    // ------------------------------------------------------------------ the items
    static ItemStack item(Thing t) {
        ItemStack it = switch (t.as()) {
            case "piece" -> Items.make(Items.armourId(t.base(), t.slot()), 1);
            case "shield" -> Items.made(Objects.requireNonNull(Production.design("Shields", t.base()), t.base()), 1, 100);
            default -> new ItemStack(Objects.requireNonNullElse(Material.matchMaterial(t.look()), Material.GOLD_NUGGET));
        };
        ItemMeta im = it.getItemMeta();
        im.displayName(Component.text(t.name(), NamedTextColor.GOLD).decoration(TextDecoration.ITALIC, false));
        List<Component> lore = new ArrayList<>(im.lore() == null ? List.of() : im.lore());
        String what = Cos.numbers(t.mods(), t.other());
        lore.add(0, Component.text((t.base().isEmpty() ? "" : "a " + t.base() + " of its own") + (what.isEmpty() ? "" : (t.base().isEmpty() ? "" : "; ")
                + (t.as().equals("ring") ? "on your finger: " : "while worn: ") + what), NamedTextColor.GOLD).decoration(TextDecoration.ITALIC, false));
        im.lore(lore);
        if (t.as().equals("circlet")) im.setUnbreakable(true);
        if (Items.COS != null) im.getPersistentDataContainer().set(Items.COS, PersistentDataType.STRING, t.option());
        if (KEY != null) im.getPersistentDataContainer().set(KEY, PersistentDataType.STRING, t.name());
        it.setItemMeta(im);
        return it;
    }

    /** The thing an item is, or null. */
    static Thing thing(ItemStack it) {
        String id = Items.cosOf(it);
        List<Thing> l = id == null ? null : OF.get(id);
        if (l == null || KEY == null) return null;
        String n = it.getItemMeta().getPersistentDataContainer().get(KEY, PersistentDataType.STRING);
        for (Thing t : l) if (t.name().equals(n)) return t;
        return null;
    }

    /** Hands over the things of his applied grants not handed yet. Their names. */
    static List<String> deliver(Player p, Character c) {
        List<String> got = new ArrayList<>();
        for (String e : c.cosApplied)
            for (Thing t : OF.getOrDefault(Cos.idOf(e), List.of())) {
                String key = e + ":wear:" + t.name();
                if (c.cosGiven.contains(key)) continue;
                for (ItemStack left : p.getInventory().addItem(item(t)).values()) p.getWorld().dropItem(p.getLocation(), left);
                c.cosGiven.add(key);
                got.add(t.name());
            }
        return got;
    }

    // ------------------------------------------------------------------ worn
    /** What he wears of them now, each thing once: a circlet and a piece in their places, a ring anywhere on him (in a fight his hotbar's own things lie aside). */
    static List<Thing> worn(Player p, Battle.State s) {
        Map<String, Thing> on = new LinkedHashMap<>();
        var inv = p.getInventory();
        ItemStack[] in = {inv.getHelmet(), inv.getChestplate(), inv.getLeggings(), inv.getBoots()};
        for (int i = 0; i < in.length; i++) {
            Thing t = thing(in[i]);
            if (t != null && (t.as().equals("circlet") && i == 0 || t.as().equals("piece") && t.slot().equals(Character.ARMOUR_SLOTS.get(i)))) on.put(t.effect(true), t);
        }
        List<ItemStack> all = new ArrayList<>(Arrays.asList(inv.getContents()));
        if (s != null && s.saved != null) all.addAll(Arrays.asList(s.saved));
        for (ItemStack it : all) { Thing t = thing(it); if (t != null && t.as().equals("ring")) on.put(t.effect(true), t); }
        return new ArrayList<>(on.values());
    }

    static boolean his(Character c, String option) { return c.cos.stream().anyMatch(e -> Cos.idOf(e).equals(option)); }

    /** Each second: the numbers of what he put on come, of what he took off go. What changed, for him. */
    static List<String> second(Player p, Character c, Battle.State s) {
        List<String> said = new ArrayList<>();
        if (OF.isEmpty() && c.effects.stream().noneMatch(e -> e.slot().startsWith(SLOT))) return said;
        Map<String, Thing> on = new LinkedHashMap<>();
        for (Thing t : worn(p, s)) on.put(t.effect(his(c, t.option())), t);
        for (Character.Effect e : new ArrayList<>(c.effects))
            if (e.slot().startsWith(SLOT) && !on.containsKey(e.slot())) { c.effects.remove(e); said.add("Off: " + e.name() + "."); }
        for (Map.Entry<String, Thing> e : on.entrySet()) {
            if (c.effects.stream().anyMatch(x -> x.slot().equals(e.getKey()))) continue;
            Thing t = e.getValue();
            boolean own = !e.getKey().endsWith("!");
            int[] m = own || bare(t) ? t.mods() : t.othersMods();
            Map<String, Double> o = own || bare(t) ? t.other() : t.othersOther();
            c.effects.add(new Character.Effect(t.name(), "cos-wear", e.getKey(), false, m.clone(), new LinkedHashMap<>(o), 1e6, null, 100));
            String n = Cos.numbers(m, o);
            said.add("On: " + t.name() + (n.isEmpty() ? "" : " (" + n + ")") + (own || bare(t) ? "" : ": it is bound to another") + ".");
        }
        return said;
    }

    /** Not bound: it serves whoever wears it. */
    private static boolean bare(Thing t) { return t.othersOther().isEmpty() && Arrays.stream(t.othersMods()).allMatch(x -> x == 0); }

    /** The anomaly passes him by. */
    static boolean unbent(Character c, String anomaly) { return BENT.contains(anomaly) && c.other("unbent") > 0; }

    // ------------------------------------------------------------------ the whole set, in a fight
    /** Is all of the option on him: every thing worn, the shield in his off hand, its weapon among the two in his hands? */
    static boolean whole(Battle.State s, Character c, String option) {
        if (s == null || !his(c, option) || Cos.WEAPON_OF.containsKey(option) && !s.cos.containsValue(option)) return false;
        for (Thing t : OF.getOrDefault(option, List.of()))
            if (t.as().equals("shield") ? !option.equals(s.shieldCos) || !Battle.shieldUp(s) || s.shieldHealth <= 0 : c.effects.stream().noneMatch(e -> e.slot().equals(t.effect(true)))) return false;
        return true;
    }

    /** A number of the whole sets he has on now. */
    static double all(Battle.State s, Character c, String key) {
        double v = 0;
        for (Map.Entry<String, Map<String, Double>> e : ALL.entrySet()) if (e.getValue().containsKey(key) && whole(s, c, e.getKey())) v += e.getValue().get(key);
        return v;
    }

    /** "Within two hexes": this near, blocks. */
    static final double NEAR = 2;

    /** What a foe this near him has to hit him, into his shot's or blow's terms. */
    static void near(Combat.Shot sh, Battle.State s, Character c, double blocks) {
        double v = blocks <= NEAR + 0.5 ? all(s, c, "near_to_hit") : 0;
        if (v != 0) sh.extra.put("the dark about you", (int) Math.round(v));
    }

    // ------------------------------------------------------------------ the stare
    /** RULED 11-18: *"once a fight, 2 AP, a target he stares down rolls at −10 for an hour"*; its reach mine. */
    static final int STARE_AP = 2, STARE_LESS = 10, STARE_REACH = 10;

    /** Whom he could stare down now: a foe who sees him near, with eyes of flesh, not stared down yet. */
    static List<Map.Entry<LivingEntity, Battle.Target>> starable(Player p, Battle b, Battle.State s) {
        return Bodies.near(p, b, s, STARE_REACH).stream().filter(e -> !e.getValue().machine && !e.getValue().blind && !e.getValue().out && !e.getValue().stared
                        && e.getValue().swarm <= 0 && !e.getValue().cloud)
                .sorted(java.util.Comparator.comparingDouble(e -> e.getKey().getLocation().distanceSquared(p.getLocation()))).toList();
    }

    static String stare(Player p, Battle b, UUID who) {
        Battle.State s = b.state(p);
        Character c = b.pl.character(p);
        if (c.other("stare") <= 0) return "! no such eye of yours";
        String no = Bodies.refused(s, STARE_AP);
        if (no != null) return no;
        if (s.stared && all(s, c, "stare_free") <= 0) return "! once a fight (as often as you like with all of the set on you)";
        Entity x = b.pl.getServer().getEntity(who);
        var t = starable(p, b, s).stream().filter(e -> e.getKey().equals(x)).findFirst().orElse(null);
        if (t == null) return "! he does not meet your eyes";
        if (!b.pay(p, s, c, STARE_AP, "the stare")) return "! " + STARE_AP + " AP";
        s.stared = true;
        t.getValue().stared = true;
        t.getValue().skill = Math.max(0, t.getValue().skill - STARE_LESS);
        b.show(p, s, c, "the stare: " + s.ap + " AP");
        return "You stare the " + t.getValue().name + " down: −" + STARE_LESS + " to all it rolls for an hour.";
    }

    /** The fight's page (Q): the nearest he can stare down. */
    static void buttons(Player p, Battle.State s, List<Ui.Btn> l) {
        Battle b = Menus.pl.battle;
        Character c = Menus.pl.character(p);
        if (c.other("stare") <= 0 || s.stared && all(s, c, "stare_free") <= 0) return;
        starable(p, b, s).stream().limit(4).forEach(e -> l.add(Menus.btn("Stare down: " + e.getValue().name + " (" + Math.round(e.getKey().getLocation().distance(p.getLocation())) + " blocks)",
                STARE_AP + " AP, " + (all(s, c, "stare_free") > 0 ? "as often as you like" : "once a fight") + ": −" + STARE_LESS + " to all it rolls for an hour; nobody can prove a thing",
                x -> { Menus.say(x, stare(x, b, e.getKey().getUniqueId())); Menus.fightActions(x); })));
    }
}
