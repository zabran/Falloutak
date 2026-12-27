package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * APPRAISAL (Marek 12-13, 28th: *"players do not know the exact stats of what exactly they are buying without right skill level in either
 * the skill related to the item (that is easier) or in Economy. I think not all shops will do this (it may depend on reputation, on how
 * well the business is going and on how frequented the shop is) ... During trade, appraisel is rolled/checked automatically and if player
 * succeed, they know the exact stats and this entire mechanics is ignored, if not, they may be presented different item and buy overpriced
 * handgun thinking it is a plasma cannon."*) [mine, EXAMPLE]: a meeting's traders pass off one or two of their wares as a better thing
 * of the same type (worth at most nine times as much) {@value #CHEAT} of the time, more when his reputation with them is below 0
 * (+{@value #BAD_REP}) or their business goes badly (their faction's barter losses past {@value Barter#WEAKEN}, +{@value #BAD_BUSINESS}),
 * less where many come (a town's market −{@value #FREQUENTED}, a hub −{@value #HUB}); a producer never. Whoever opens the barter looks
 * each such ware over once: the better of the item's own skill (30 + it − 20 a tier) and Economy (30 + it − 30 a tier), 5-95 %; seen
 * through, the ware is shown as it is, for everyone at the meeting; missed, he pays for the better thing and gets the worse one, looking
 * like the better one until he uses it, sells it or reads his sheet (the game reads the real one).
 */
final class Appraisal {
    private Appraisal() {}

    static final double CHEAT = 0.15, BAD_REP = 0.15, BAD_BUSINESS = 0.1, FREQUENTED = 0.05, HUB = 0.1;
    /** The base share of meetings that cheat: {@value #CHEAT}, the GM's config trade.cheat (0: every trader honest). */
    static double base = CHEAT;
    /** What a passed-off item was sold as (its look). */
    static final NamespacedKey CLAIMED = NamespacedKey.fromString("falloutak:claimed");

    /** Each type's own skill for looking a thing over [mine]. */
    static final Map<String, String> TYPE_SKILL = Map.ofEntries(Map.entry("Food", "Survival"), Map.entry("Water", "Survival"),
            Map.entry("Seeds", "Biology"), Map.entry("Livestock", "Biology"), Map.entry("Gene therapy", "Biology"), Map.entry("Medicine", "Medicine"),
            Map.entry("Implants", "Medicine"), Map.entry("Chems", "Chemistry"), Map.entry("Chemicals", "Chemistry"), Map.entry("Explosives", "Chemistry"),
            Map.entry("Fuel", "Chemistry"), Map.entry("Electronics", "Engineering"), Map.entry("Power", "Engineering"), Map.entry("Machinery", "Engineering"),
            Map.entry("Firearm parts", "Guns"), Map.entry("Light weapon parts", "Guns"), Map.entry("Ammo", "Guns"), Map.entry("Hard weapon parts", "Crafting"),
            Map.entry("Metal", "Crafting"), Map.entry("Wood", "Crafting"), Map.entry("Textile", "Crafting"), Map.entry("Stone and glass", "Crafting"),
            Map.entry("Salvage", "Crafting"), Map.entry("Soft armour parts", "Crafting"), Map.entry("Hard armour parts", "Crafting"),
            Map.entry("Gear and tools", "Crafting"));

    /** The skill that knows a thing (a made thing's own, else its type's), or null. */
    static String skillOf(String id) {
        Production.Design d = Items.made(id);
        if (d != null) return d.skill == null || d.skill.isEmpty() ? null : d.skill;
        String[] t = Items.ttrOf(id);
        return t == null ? null : TYPE_SKILL.get(t[0]);
    }

    /** A skill's value, a combination skill's too (0 for none). */
    static double value(Character c, String skill) {
        if (skill == null) return 0;
        for (Rules.Skill s : Rules.SKILLS) if (s.name().equals(skill)) return c.skill(skill);
        for (Rules.Combo co : Rules.COMBOS) if (co.name().equals(skill)) return co.value().applyAsDouble(c.skills());
        return 0;
    }

    /** His chance to see through a ware shown as {@code shown}, %. */
    static double chance(Character c, String shown) {
        int[] t = Talks.tr(shown);
        int tier = t == null ? 1 : t[0];
        String sk = skillOf(shown);
        double own = sk == null ? 0 : 30 + value(c, sk) - 20 * tier, eco = 30 + c.skill("Economy") - 30 * tier;
        return Math.max(5, Math.min(95, Math.max(own, eco)));
    }

    /** How likely this meeting's traders pass something off. */
    static double cheatChance(Barter b, Barter.Screen s) {
        if (Talks.producer != null) return 0;
        String f = s.m.e.kind().key();
        return Math.max(0, base + (Reputation.of(f) < 0 ? BAD_REP : 0) + (b.store.losses.getOrDefault(f, 0) >= Barter.WEAKEN ? BAD_BUSINESS : 0)
                - (s.town != null ? FREQUENTED : 0) - (Barter.theirEconomy() > Talks.TRADERS ? HUB : 0));
    }

    /** A better thing of the same type to pass {@code real} off as (worth more, at most nine times as much), or null. */
    static String better(String real, Random rnd) {
        int v = Barter.value(real);
        if (v <= 0 || Barter.absolute(real)) return null;
        List<String> l = new ArrayList<>();
        Production.Design d = Items.made(real);
        if (d != null) {
            for (Production.Design o : Production.DESIGNS.values()) {
                String id = Items.madeId(o);
                if (o.group.equals(d.group) && !Barter.absolute(id) && Barter.value(id) > v && Barter.value(id) <= 9 * v) l.add(id);
            }
        } else {
            String[] t = Items.ttrOf(real);
            Production.ItemType ty = t == null ? null : Production.TYPES.get(t[0]);
            if (ty != null) for (Production.Named n : ty.items) {
                String id = Items.storeId(ty.name, n.tier, n.rarity, n.name);
                if (Barter.value(id) > v && Barter.value(id) <= 9 * v) l.add(id);
            }
        }
        return l.isEmpty() ? null : l.get(rnd.nextInt(l.size()));
    }

    /** A new meeting: they may pass one or two wares off. */
    static void passOff(Barter b, Barter.Screen s, Random rnd) {
        if (rnd.nextDouble() >= cheatChance(b, s) || Minds.trades(s.m)) return;   // TODO 77: a robot trader passes nothing off
        List<String> ids = new ArrayList<>();
        for (String id : Talks.wares.keySet()) if (!Barter.absolute(id) && Talks.tr(id) != null) ids.add(id);
        java.util.Collections.shuffle(ids, rnd);
        int n = 1 + rnd.nextInt(2);
        for (String a : ids) {
            if (n <= 0) break;
            String shown = better(a, rnd);
            if (shown != null && passOff(a, shown)) n--;
        }
    }

    /** Their {@code real} ware shown as {@code shown}; false if they hold that already. */
    static boolean passOff(String real, String shown) {
        if (Talks.wares.containsKey(shown) || !Talks.wares.containsKey(real)) return false;
        Talks.wares.put(shown, Talks.wares.remove(real));
        Talks.passedOff.put(shown, real);
        return true;
    }

    /** He looks the passed-off wares over (once each); returns what he saw through. */
    static List<String> appraise(Barter.Screen s, Character c, Random rnd) {
        List<String> seen = new ArrayList<>();
        for (String shown : new ArrayList<>(Talks.passedOff.keySet())) {
            String key = s.p.getUniqueId() + "|" + shown;
            if (!Talks.appraisedBy.add(key)) continue;
            String real = Talks.passedOff.get(shown);
            if (100 * rnd.nextDouble() < chance(c, shown) || Feats.breaks(c)) {
                Integer n = Talks.wares.remove(shown);
                if (n != null) Talks.wares.merge(real, n, Integer::sum);
                Talks.passedOff.remove(shown);
                seen.add("You look their wares over: the " + Talks.name(shown) + " they offer is only a " + Talks.name(real) + ".");
                Menus.tellGm("trade: " + s.p.getName() + " saw through " + s.m.e.kind().name() + ": a " + Talks.name(real) + " passed off as a " + Talks.name(shown));
            } else Menus.tellGm("trade: " + s.m.e.kind().name() + " pass off a " + Talks.name(real) + " as a " + Talks.name(shown) + " to " + s.p.getName() + " (his appraisal missed)");
        }
        return seen;
    }

    /** The real thing behind a ware (itself if honest). */
    static String real(String id) { return Talks.passedOff.getOrDefault(id, id); }

    /** A side of a deal with each ware as it really is. */
    static Map<String, Integer> real(Map<String, Integer> side) {
        Map<String, Integer> m = new java.util.LinkedHashMap<>();
        for (Map.Entry<String, Integer> e : side.entrySet()) m.merge(real(e.getKey()), e.getValue(), Integer::sum);
        return m;
    }

    /** Their ware handed over: a passed-off one is the real thing in the better one's look. */
    static void give(Player p, String id, int n) {
        String real = Talks.passedOff.get(id);
        if (real == null) { Barter.give(p, id, n); return; }
        while (n > 0) {
            int k = Math.min(64, n);
            ItemStack it = Items.make(id, k);
            ItemMeta im = it.getItemMeta();
            im.getPersistentDataContainer().set(Items.KEY, PersistentDataType.STRING, real);
            im.getPersistentDataContainer().set(CLAIMED, PersistentDataType.STRING, id);
            it.setItemMeta(im);
            for (ItemStack rest : p.getInventory().addItem(it).values()) p.getWorld().dropItem(p.getLocation(), rest);
            n -= k;
        }
    }

    /** What a bought item was passed off as, or null. */
    static String claimed(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return null;
        return it.getItemMeta().getPersistentDataContainer().get(CLAIMED, PersistentDataType.STRING);
    }

    static Component told(String s) { return Component.text(s, NamedTextColor.YELLOW); }
}
