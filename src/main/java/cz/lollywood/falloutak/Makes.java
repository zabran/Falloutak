package cz.lollywood.falloutak;

import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;

/**
 * WHAT A MASTER'S HANDS GIVE AN ITEM (TODO 52, RULED 12-12: *"I think we implemented items having traits/perks. I would just extend it to other
 * items as well. All that is needed is just few random option for each item type."*; the options *"checked, they are all fine"*). Whoever has the
 * key {@code maker} puts one of these into every weapon, piece of armour, shield and batch of rounds he assembles:
 * <ul><li>a weapon: an accessory of its tier fitted for nothing · a fifth less wear (its health +25 %) · +5 to hit · +10 % damage;
 * <li>armour: DT +1 on its part · a fifth less wear · Isolation +10 % · a quarter lighter; a shield: a fifth less wear;
 * <li>a grenade: its blast a fifth stronger (frag, fire) · it reaches a block further · it never fails him (no dud, never at his feet);
 * <li>rounds: a better load of the calibre at no cost (hollow point, armour-piercing) · a fifth more of them.</ul>
 * The option is kept on the item like an accessory, in a place of its own ({@link #SLOT}) nobody takes it out of. Which one a design gets holds
 * for the day [mine]: assembling is instant and an item comes apart into all its parts, so a draw an item would be drawn again until it is the best.
 * <b>No pump:</b> an accessory made into a weapon never comes off it and rounds of his never come apart in the store ({@link Storage#sortMess}): else the free part came back
 * with every turn through it.
 * What he makes as one of a workshop's crew goes into the store, where every thing is only its type, tier and rarity: there it comes out as
 * {@link #STORE} more of it [the number mine, EXAMPLE], raw materials not.
 */
final class Makes {
    private Makes() {}

    static final String KEY = "maker", SLOT = "Make";
    static final String TRUE = "True make", KEEN = "Keen make", TOUGH = "Tough make", PLATED = "Plated make", LINED = "Lined make", LIGHT = "Light make",
            STRONG = "Strong make", WIDE = "Wide make", SURE = "Sure make", ACCESSORY = "accessory", LOAD = "load", MORE = "more", BUILT_IN = "Built in: ", OWN = "Own batch";
    static final double KEEN_DAMAGE = 1.1, TOUGH_WEAR = 1 / 1.25, MORE_ROUNDS = 1.2, STORE = 1.1, STRONG_BLAST = 1.2;
    static final int WIDER = 1;

    /** What each does, in words. */
    static final Map<String, String> SAYS = new LinkedHashMap<>();
    static {
        SAYS.put(TRUE, "+5 to hit"); SAYS.put(KEEN, "+10 % damage"); SAYS.put(TOUGH, "a fifth less wear"); SAYS.put(PLATED, "DT +1"); SAYS.put(LINED, "Isolation +10 %");
        SAYS.put(LIGHT, "a quarter lighter"); SAYS.put(STRONG, "a fifth stronger"); SAYS.put(WIDE, "it reaches a block further"); SAYS.put(SURE, "it never fails");
    }
    /** What {@link Accessories} and {@link Upgrades} read for a make they have no design of (their own lists stay the designs' alone). */
    static final Map<String, Accessories.Effect> ON_WEAPON = Map.of(TRUE, new Accessories.Effect("", 5, false, false, false, 1, 0, "", "none"));
    static final Map<String, Upgrades.Effect> ON_PIECE = Map.of(PLATED, new Upgrades.Effect(Map.of("Normal", 1), Map.of(), 1, 0),
            LINED, new Upgrades.Effect(Map.of(), Map.of("Isolation", 10), 1, 0), LIGHT, new Upgrades.Effect(Map.of(), Map.of(), 0.75, 0));

    static boolean maker(Character c) { return c != null && c.other(KEY) > 0; }

    /** The options this design can take (empty: none, a thing of another kind). */
    static List<String> options(Production.Design d) {
        List<String> l = new ArrayList<>();
        if (d.armour()) l.addAll(List.of(PLATED, TOUGH, LINED, LIGHT));
        else if (d.group.equals("Shields")) l.add(TOUGH);
        else if (THROWN.containsKey(d.name)) { if (List.of("frag", "fire").contains(THROWN.get(d.name))) l.add(STRONG); l.addAll(List.of(WIDE, SURE)); }
        else if (d.group.equals("Rounds")) { if (!loads(d).isEmpty()) l.add(LOAD); if (d.makes > 1 || d.tier > 0) l.add(MORE); }
        else if ((d.group.equals("Melee weapons") || d.group.equals("Ranged weapons")) && Battle.GEAR.containsKey(d.name)) {
            if (!accessories(d).isEmpty()) l.add(ACCESSORY);
            if (Battle.GEAR.get(d.name).wears) l.add(TOUGH);
            l.addAll(List.of(TRUE, KEEN));
        }
        return l;
    }

    /** The better loads of its calibre at its tier: the next rarity's, for the same guns. */
    static List<Production.Design> loads(Production.Design d) {
        return Production.DESIGNS.values().stream().filter(x -> x.category.equals(d.category) && x.tier == d.tier && x.rarity == d.rarity + 1 && x.needs.equals(d.needs)).toList();
    }

    /** The accessories of its tier that fit it. */
    static List<Production.Design> accessories(Production.Design d) {
        Battle.Weapon w = Battle.GEAR.get(d.name);
        return Production.DESIGNS.values().stream().filter(x -> x.group.equals("Accessories") && !Upgrades.SLOTS.contains(x.category) && x.tier == d.tier && Accessories.fits(x.name, w, d)).toList();
    }

    /** The grenades a player throws, by what bursts ({@link Battle}'s kinds). */
    static final Map<String, String> THROWN = Map.of("Frag grenade", "frag", "Military frag grenade", "frag", "Pipe grenade", "frag", Battle.FIRE_BOTTLE, "fire", Battle.SMOKE_POT, "smoke", "Riot gas grenade", "gas", Battle.EMP_GRENADE, "emp", Subdue.FLASHBANG, "flash");

    /** What a master's hands gave an item, or null. */
    static String of(ItemStack it) { return it == null ? null : Accessories.fitted(it).get(SLOT); }

    /** A fight begins: the master's own grenades in the pack, by kind. */
    static void count(Map<String, java.util.Deque<String>> masters, String name, ItemStack it) {
        String kind = THROWN.get(name), make = kind == null ? null : of(it);
        if (make != null) for (int i = 0; i < it.getAmount(); i++) masters.computeIfAbsent(kind, x -> new java.util.ArrayDeque<>()).add(make);
    }

    /** One is thrown: a master's own first; its make, or null for a common one. */
    static String thrown(Map<String, java.util.Deque<String>> masters, String kind) { java.util.Deque<String> d = masters.get(kind); return d == null ? null : d.poll(); }

    private static Random day(Character c, Production.Design d, long day) { return new Random(Objects.hash(c.name, d.key(), day) * 0x9E3779B97F4A7C15L); }

    /** The option this design gets from him today, or null. */
    static String today(Character c, Production.Design d, long day) {
        List<String> l = maker(c) ? options(d) : List.of();
        return l.isEmpty() ? null : l.get(day(c, d, day).nextInt(l.size()));
    }

    /** What comes out of his hands: the design's items ({@code units} of them), better by today's option. {@code said} gets its words. */
    static ItemStack made(Character c, Production.Design d, int units, double cond, double q, long day, StringBuilder said) {
        String o = today(c, d, day);
        if (o == null) return Items.made(d, units, cond, q);
        Random r = day(c, d, day);
        r.nextInt();
        if (o.equals(LOAD)) { List<Production.Design> l = loads(d); Production.Design b = l.get(r.nextInt(l.size())); said.append(" Your hands: they came out ").append(b.name).append('.'); return own(Items.made(b, units, cond)); }
        if (o.equals(MORE)) { int n = Math.max(units + 1, (int) Math.floor(units * MORE_ROUNDS + 1e-9)); said.append(" Your hands: ").append(n - units).append(" more."); return own(Items.made(d, n, cond)); }
        ItemStack it = Items.made(d, units, cond, q);
        if (o.equals(ACCESSORY)) {
            List<Production.Design> l = accessories(d);
            Production.Design a = l.get(r.nextInt(l.size()));
            Map<String, String> m = new LinkedHashMap<>();
            m.put(a.category, a.name);
            m.put(SLOT, BUILT_IN + a.category);
            Accessories.set(it, m);
            said.append(" Your hands: with a ").append(a.name).append(" on it.");
        } else { mark(it, o); said.append(" Your hands: ").append(SAYS.get(o)).append('.'); }
        return it;
    }

    /** The same for an armour piece. */
    static Character.Worn piece(Character c, Production.Design d, Character.Worn w, long day, StringBuilder said) {
        String o = today(c, d, day);
        if (o == null) return w;
        Map<String, String> up = Upgrades.decode(w.upgrades());
        up.put(SLOT, o);
        said.append(" Your hands: ").append(SAYS.get(o)).append('.');
        return new Character.Worn(w.set(), w.slot(), w.condition(), w.fit(), Upgrades.encode(up), w.quality(), w.mark());
    }

    /** Rounds of his: a mark of their own, no word of an accessory. */
    private static ItemStack own(ItemStack it) {
        var im = it.getItemMeta();
        if (Accessories.KEY != null) im.getPersistentDataContainer().set(Accessories.KEY, org.bukkit.persistence.PersistentDataType.STRING, SLOT + "=" + OWN);
        it.setItemMeta(im);
        return it;
    }

    /** Rounds of a master's hands: they stay rounds. */
    static boolean ownRounds(ItemStack it) { return is(Accessories.fitted(it), OWN); }

    /** The accessory in this place was made into the weapon. */
    static boolean builtIn(Map<String, String> fitted, String slot) { return is(fitted, BUILT_IN + slot); }

    private static void mark(ItemStack it, String o) { Map<String, String> m = Accessories.fitted(it); m.put(SLOT, o); Accessories.set(it, m); }

    static boolean is(Map<String, String> fitted, String make) { return fitted != null && make.equals(fitted.get(SLOT)); }

    /** The wear an item really takes: from this condition to that, a tough one's a fifth less. */
    static double worn(Map<String, String> fitted, double from, double to) { return to < from && is(fitted, TOUGH) ? from - (from - to) * TOUGH_WEAR : to; }

    /** What a crew with him among it makes more of, into the store. */
    static double store(List<Production.Worker> crew, String type) {
        Production.ItemType t = Production.TYPES.get(type);
        return t == null || t.group.equals("Materials") || List.of("Water", "Seeds", "Livestock").contains(type) || crew.stream().noneMatch(w -> maker(w.sheet())) ? 1 : STORE;
    }
}
