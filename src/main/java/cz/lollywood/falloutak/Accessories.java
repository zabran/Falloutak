package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.*;

/**
 * THE ACCESSORIES (05d §5; RULED round 1 as their own item type, Marek 11-25: *"accessories may be a new item type that can be used
 * together with weapon"*; the list and effects RULED round 3: *"The accessories and their effects - yes. The numbers are good."*): part
 * 7's designs of the group "Accessories", a category a slot (sight, muzzle, magazine, under-barrel), every slot Tier I-IV. One a slot on
 * a weapon, kept on the weapon's item; fitted with {@code /sheet fit} (Crafting {@value #FIT_CRAFTING} [mine]), taken off freely. The
 * effects are Fallout 2's weapon perks where it has one (Scope Range, Long Range, Accurate +20, Night Sight, the expanded magazine, Fast
 * Reload) and mine for the rest (the suppressor's quiet, the bipod's +10, the bayonet and the launcher as their own attack). A CoS
 * weapon's own accessory ({@link Cos.CosAcc}, TODO 98) is one of them under its name; its "Grip" slot fits a melee weapon.
 */
final class Accessories {
    private Accessories() {}

    static NamespacedKey KEY;
    static final List<String> SLOTS = List.of("Sights", "Muzzle devices", "Magazines", "Under-barrel", "Grip");
    static final int FIT_CRAFTING = 20;

    /** What it does: the range perk, to hit, night vision, quiet, a 1-AP reload, the magazine x, a bipod's to hit on a burst unmoved,
     *  its own attack, and where it fits. */
    record Effect(String perk, int toHit, boolean night, boolean quiet, boolean fastReload, int magazine, int bipod, String attack, String fits) {}

    static final Map<String, Effect> EFFECTS = new LinkedHashMap<>();
    static {
        e("Peep sight", "", 10, false, false, false, 1, 0, "", "sight");                    // a drilled aperture [mine]
        e("Salvaged scope", "Scope Long Range", 0, false, false, false, 1, 0, "", "scope"); // a found scope remounted: Long Range from 8 blocks (171: no scope under 8)
        e("Telescopic sight", "Scope Range", 0, false, false, false, 1, 0, "", "scope");    // F2: Perception x5 (not used within 8: 171)
        e("Red-dot sight", "", 20, false, false, false, 1, 0, "", "sight");                 // F2's Accurate +20
        e("Night sight", "", 0, true, false, false, 1, 0, "", "sight");                     // F2's Night Sight
        e("Smart scope", "Scope Range", 10, false, false, false, 1, 0, "", "scope");        // today's ballistic computer (T III R3 since TODO 108) [mine]
        e("Fire-control sight", "Scope Range", 20, true, false, false, 1, 0, "", "scope");  // TODO 108: the XM157 (2022) grown up: rangefinder, computer, thermal [mine]
        e("Oil-filter suppressor", "", 0, false, true, false, 1, 0, "", "suppressor");
        e("Long barrel", "Long Range", 0, false, false, false, 1, 0, "", "barrel");          // F2's Long Range: Perception x4
        e("Suppressor", "", 0, false, true, false, 1, 0, "", "suppressor");
        e("Factory suppressor", "", 0, false, true, false, 1, 0, "", "suppressor");
        e("Flow-through suppressor", "", 5, false, true, false, 1, 0, "", "suppressor");     // TODO 108: quiet, less recoil and flash [mine]
        e("Taped magazines", "", 0, false, false, true, 1, 0, "", "magazine");             // two taped together: F2's Fast Reload
        e("Speed loader", "", 0, false, false, true, 1, 0, "", "loader");                  // revolvers: Fast Reload
        e("Extended magazine", "", 0, false, false, false, 2, 0, "", "magazine");          // F2's expanded magazine (x2, round 3)
        e("Drum magazine", "", 0, false, false, false, 3, 0, "", "magazine");              // [mine]
        e("Quad-stack smart magazine", "", 0, false, false, true, 2, 0, "", "magazine");   // TODO 108: x2 and a counter that times the reload [mine]
        e("Spike bayonet", "", 0, false, false, false, 1, 0, "Spike bayonet", "bayonet");   // a spear on the rifle (GURPS)
        e("Bipod", "", 0, false, false, false, 1, 10, "", "bipod");                            // T I: wood and scrap, 1.5 kg, +10 on a burst, unmoved [mine]
        e("Iron bipod", "", 0, false, false, false, 1, 15, "", "bipod");                       // T II: welded iron (the 113th), 0.9 kg, +15 (the 112th: higher tiers lighter, steadier) [mine]
        e("Factory bipod", "", 0, false, false, false, 1, 20, "", "bipod");
        // the 146th (*"We made bipods into accessory, so that could work with tripods as well. Also, higher tier version should probably be
        // lighter"*): a heavy gun's tripod, a bipod's +5 a tier steadier, lighter by tier (25, 22.8, 15.4, 8 kg) [the bonuses mine]
        e("Scrap tripod", "", 0, false, false, false, 1, 15, "", "tripod");
        e("Iron tripod", "", 0, false, false, false, 1, 20, "", "tripod");
        e("Factory tripod", "", 0, false, false, false, 1, 25, "", "tripod");
        e("Carbon tripod", "", 0, false, false, false, 1, 30, "", "tripod");                    // T III: a Harris-type, 0.37 kg, +20 [the bonus mine]                          // +10 on a burst, unmoved [mine]
        e("Bayonet", "", 0, false, false, false, 1, 0, "Bayonet", "bayonet");
        e("Under-barrel launcher", "", 0, false, false, false, 1, 0, "Under-barrel launcher", "launcher");
        e("Clamped flashlight", "", 0, false, false, false, 1, 0, "", "light");             // the 114th: T II, an old torch clamped on
        e("Weapon light", "", 0, false, false, false, 1, 0, "", "light");                   // the 114th: T III, today's LED weapon light
    }

    /** The 114th (Marek 12-18: *"give enemies flashlights - that should be standard accessory"*): a lamp's beam, blocks: what it lights
     *  ({@link Battle#lit}); it shows its holder at any distance [the reaches mine, EXAMPLE: a ~100 lm incandescent torch lights a man at
     *  ~15 m, a ~1000 lm LED weapon light at ~50]. */
    static final Map<String, Integer> BEAM = Map.of("Clamped flashlight", 15, "Weapon light", 50);

    static int beam(Map<String, String> acc) {
        int b = 0;
        for (String n : acc == null ? List.<String>of() : acc.values()) b = Math.max(b, BEAM.getOrDefault(n, 0));
        return b;
    }

    private static void e(String n, String perk, int hit, boolean night, boolean quiet, boolean fast, int mag, int bipod, String attack, String fits) {
        EFFECTS.put(n, new Effect(perk, hit, night, quiet, fast, mag, bipod, attack, fits));
    }

    /** An accessory's design (the group "Accessories"), or null. */
    static Production.Design design(String id) {
        Production.Design d = Items.made(id);
        return d != null && d.group.equals("Accessories") ? d : null;
    }

    /** Whether this accessory fits this weapon (05d §5's "fits") [the reading mine]. */
    static boolean fits(String acc, Battle.Weapon w, Production.Design gun) {
        Effect e = EFFECTS.get(acc);
        if (e == null || w == null || gun == null || w.thrown) return false;
        if (e.fits().equals("grip")) return w.melee() && !w.name.equals("Fists");   // TODO 98: a CoS grip on a blade or an axe [mine]
        if (w.melee()) return false;
        String cat = gun.category, n = w.name.toLowerCase(Locale.ROOT);
        boolean gunCat = Set.of("Pistols", "Rifles", "Shotguns", "Heavy guns", "Energy weapons").contains(cat), bow = cat.equals("Bows");
        boolean revolver = n.contains("revolver");
        return switch (e.fits()) {
            case "sight" -> gunCat || bow;
            case "scope" -> cat.equals("Rifles") || cat.equals("Heavy guns") || bow;
            case "suppressor" -> (cat.equals("Pistols") && !revolver) || cat.equals("Rifles");
            case "barrel" -> cat.equals("Pistols") || cat.equals("Rifles");
            case "magazine" -> gunCat && !cat.equals("Energy weapons") && !Battle.byRound(w) && w.magazine >= 5;   // 174: no magazine on a tube
            case "loader" -> revolver;
            case "bayonet" -> cat.equals("Rifles") || cat.equals("Shotguns");
            case "bipod" -> cat.equals("Rifles") || cat.equals("Heavy guns");
            case "tripod" -> cat.equals("Heavy guns");   // the 146th: the machine guns
            case "light" -> gunCat;   // the 114th: any gun
            case "launcher" -> cat.equals("Rifles") && w.modes.stream().anyMatch(m -> m.name().startsWith("Burst"));
            default -> false;
        };
    }

    /** The accessories on a weapon's item: slot -> name (none = empty). */
    static Map<String, String> fitted(ItemStack it) {
        Map<String, String> m = new LinkedHashMap<>();
        if (KEY == null || it == null || !it.hasItemMeta()) return m;
        String v = it.getItemMeta().getPersistentDataContainer().get(KEY, PersistentDataType.STRING);
        if (v == null || v.isEmpty()) return m;
        for (String part : v.split(";")) {
            int i = part.indexOf('=');
            if (i > 0) m.put(part.substring(0, i), part.substring(i + 1));
        }
        return m;
    }

    /** The weapon's item with these accessories (kept in its data and shown in its description). */
    static void set(ItemStack it, Map<String, String> acc) {
        ItemMeta im = it.getItemMeta();
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, String> e : acc.entrySet()) b.append(b.length() > 0 ? ";" : "").append(e.getKey()).append('=').append(e.getValue());
        if (b.length() == 0) im.getPersistentDataContainer().remove(KEY);
        else im.getPersistentDataContainer().set(KEY, PersistentDataType.STRING, b.toString());
        List<Component> lore = new ArrayList<>(im.lore() == null ? List.of() : im.lore());
        lore.removeIf(c -> net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(c).startsWith("fitted: "));
        if (!acc.isEmpty()) lore.add(0, Component.text("fitted: " + String.join(", ", acc.values()), NamedTextColor.AQUA).decoration(TextDecoration.ITALIC, false));
        im.lore(lore);
        it.setItemMeta(im);
    }

    // ------------------------------------------------------------------ the effects, for the battle
    /** The weapon's own perk and its accessories' perks, all kept ("+" between them): the distance term takes the best that applies at
     *  the distance ({@link Combat#distanceTerm}; a long barrel's Long Range under 8 blocks, a scope's from 8: 171), Accurate stays. */
    static String perk(String own, Map<String, String> acc) {
        Set<String> all = new LinkedHashSet<>();
        if (own != null && !own.isEmpty()) all.add(own);
        for (String n : acc == null ? List.<String>of() : acc.values()) {
            Effect e = EFFECTS.get(n);
            if (e != null && !e.perk().isEmpty()) all.add(e.perk());
        }
        return String.join("+", all);
    }

    /** To hit from the sights (and only those: a sight a slot, so they never add up). */
    static int toHit(Map<String, String> acc) { int t = 0; for (Effect e : effects(acc)) t += e.toHit(); return t; }

    static boolean night(Map<String, String> acc) { return effects(acc).stream().anyMatch(Effect::night); }

    static boolean quiet(Map<String, String> acc) { return effects(acc).stream().anyMatch(Effect::quiet); }

    static boolean fastReload(Map<String, String> acc) { return effects(acc).stream().anyMatch(Effect::fastReload); }

    static int magazine(Map<String, String> acc) { int m = 1; for (Effect e : effects(acc)) m = Math.max(m, e.magazine()); return m; }

    /** A bipod's to hit on a burst when he has not moved (the steadiest fitted; 0 none). */
    static int bipod(Map<String, String> acc) { int b = 0; for (Effect e : effects(acc)) b = Math.max(b, e.bipod()); return b; }

    /** The accessories' own attacks (a bayonet, the launcher): their rows in data/weapons.json. */
    static List<String> attacks(Map<String, String> acc) {
        List<String> l = new ArrayList<>();
        for (Effect e : effects(acc)) if (!e.attack().isEmpty()) l.add(e.attack());
        return l;
    }

    private static List<Effect> effects(Map<String, String> acc) {
        List<Effect> l = new ArrayList<>();
        if (acc != null) for (String n : acc.values()) { Effect e = EFFECTS.getOrDefault(n, Makes.ON_WEAPON.get(n)); if (e != null) l.add(e); }
        return l;
    }

    // ------------------------------------------------------------------ /sheet fit
    /** The weapon in his main hand as a design (a gun or a bow; a melee weapon with a grip on it or one of his to fit), or null. */
    static Production.Design held(Player p) {
        ItemStack hand = p.getInventory().getItemInMainHand();
        Production.Design d = Items.made(Items.id(hand));
        if (d == null || !Battle.GEAR.containsKey(d.name)) return null;
        if (d.group.equals("Ranged weapons")) return d;
        if (!d.group.equals("Melee weapons")) return null;
        if (!fitted(hand).isEmpty()) return d;
        Battle.Weapon w = Battle.GEAR.get(d.name);
        for (ItemStack it : p.getInventory().getContents()) { String[] a = of(it); if (a != null && fits(a[0], w, d)) return d; }
        return null;
    }

    /** What accessory an item of his is: its name and its slot (a design's category; a CoS accessory's own), or null. */
    static String[] of(ItemStack it) {
        Cos.CosAcc ca = Cos.accOf(it);
        if (ca != null) return new String[] {ca.name(), ca.slot()};
        Production.Design a = it == null ? null : design(Items.id(it));
        return a == null ? null : new String[] {a.name, a.category};
    }

    /** {@code /sheet fit}: what is on the gun in hand and what of his fits it, as clickable lines; {@code /sheet fit <slot>} fits the
     *  accessory in that inventory slot; {@code /sheet fit off <slot name>} takes one off. */
    static String command(Player p, Character c, String[] args) {
        Character.Worn piece = Items.worn(p.getInventory().getItemInMainHand());
        if (piece != null) return armour(p, c, args, piece);   // 05b §3 (TODO 30): an armour piece in hand takes its upgrades
        Production.Design gun = held(p);
        if (gun == null) return "! hold the gun or bow (a blade or an axe with a grip to fit, or an armour piece) in your main hand";
        Battle.Weapon w = Battle.GEAR.get(gun.name);
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (args.length >= 3 && args[1].equals("off")) {
            String slot = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
            if (slot.equals(Makes.SLOT)) return "! that is how it was made: nobody takes it off";
            Map<String, String> acc = fitted(hand);
            if (Makes.builtIn(acc, slot)) return "! it was made into it: nobody takes it off";
            String name = acc.remove(slot);
            if (name == null) return "! nothing on its " + slot;
            apply(p, acc);
            give(p, back(name));
            return "Took the " + name + " off the " + gun.name + ".";
        }
        if (args.length >= 2) {
            int slot;
            try { slot = Integer.parseInt(args[1]); } catch (NumberFormatException ex) { return "! /sheet fit [inventory slot | off <slot>]"; }
            ItemStack it = p.getInventory().getItem(slot);
            String[] a = of(it);
            if (a == null) return "! no accessory in that slot";
            if (!fits(a[0], w, gun)) return "! the " + a[0] + " does not fit the " + gun.name;
            if (c.skill("Crafting") < FIT_CRAFTING) return "! fitting needs Crafting " + FIT_CRAFTING + " (you have " + Math.round(c.skill("Crafting")) + ")";
            Map<String, String> acc = fitted(p.getInventory().getItemInMainHand());
            if (Makes.builtIn(acc, a[1])) return "! its " + a[1].toLowerCase(Locale.ROOT) + " were made into it";
            String old = acc.put(a[1], a[0]);
            it.setAmount(it.getAmount() - 1);
            apply(p, acc);
            if (old != null) give(p, back(old));
            return "Fitted the " + a[0] + " to the " + gun.name + (old != null ? " (the " + old + " came off)" : "") + ".";
        }
        Map<String, String> acc = fitted(hand);
        p.sendMessage(Component.text("The " + gun.name + ": " + (acc.isEmpty() ? "nothing fitted" : String.join(", ", acc.values())), NamedTextColor.GOLD));
        for (Map.Entry<String, String> e : acc.entrySet()) if (!e.getKey().equals(Makes.SLOT))
            p.sendMessage(Component.text("  [take off] " + e.getValue() + " (" + e.getKey() + ")", NamedTextColor.YELLOW)
                    .clickEvent(ClickEvent.runCommand("/sheet fit off " + e.getKey())));
        int n = 0;
        for (int i = 0; i < p.getInventory().getSize(); i++) {
            ItemStack it = p.getInventory().getItem(i);
            String[] a = of(it);
            if (a == null || !fits(a[0], w, gun)) continue;
            n++;
            p.sendMessage(Component.text("  [fit] " + a[0] + " (" + a[1] + ")" + (acc.containsKey(a[1]) ? ", replacing the " + acc.get(a[1]) : ""), NamedTextColor.GREEN)
                    .clickEvent(ClickEvent.runCommand("/sheet fit " + i)));
        }
        return n == 0 ? "none of your accessories fits it" : "click one to fit it (Crafting " + FIT_CRAFTING + ")";
    }

    /**
     * THE ARMOUR UPGRADES (05b §3, TODO 30, RULED 11-28; {@link Upgrades}): {@code /sheet fit} with an armour piece in the main hand,
     * as for a gun: what is on it and the upgrades of his that fit it; {@code /sheet fit <slot>} fits one (Crafting
     * {@value #FIT_CRAFTING}), {@code /sheet fit off <slot name>} takes one off. A piece is a stack of one (its durability bar).
     */
    static String armour(Player p, Character c, String[] args, Character.Worn piece) {
        ItemStack hand = p.getInventory().getItemInMainHand();
        String what = "the " + piece.set() + " (" + piece.slot().toLowerCase(Locale.ROOT) + ")";
        Map<String, String> on = Upgrades.decode(piece.upgrades());
        if (args.length >= 3 && args[1].equals("off")) {
            String slot = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
            if (slot.equals(Makes.SLOT)) return "! that is how it was made: nobody takes it off";
            String name = on.remove(slot);
            if (name == null) return "! nothing in its " + slot;
            rewrite(hand, piece, on);
            give(p, back(name));
            return "Took the " + name + " off " + what + ".";
        }
        if (args.length >= 2) {
            int slot;
            try { slot = Integer.parseInt(args[1]); } catch (NumberFormatException ex) { return "! /sheet fit [inventory slot | off <slot>]"; }
            ItemStack it = p.getInventory().getItem(slot);
            Production.Design a = it == null ? null : Upgrades.design(Items.id(it));
            if (a == null) return "! no armour upgrade in that slot";
            if (c.skill("Crafting") < FIT_CRAFTING) return "! fitting needs Crafting " + FIT_CRAFTING + " (you have " + Math.round(c.skill("Crafting")) + ")";
            String old = on.put(a.category, a.name);
            it.setAmount(it.getAmount() - 1);
            rewrite(hand, piece, on);
            if (old != null) give(p, back(old));
            return "Fitted the " + a.name + " to " + what + (old != null ? " (the " + old + " came off)" : "") + ".";
        }
        p.sendMessage(Component.text(cap(what) + ": " + (on.isEmpty() ? "no upgrade" : String.join(", ", on.values())), NamedTextColor.GOLD));
        for (Map.Entry<String, String> e : on.entrySet()) if (!e.getKey().equals(Makes.SLOT))
            p.sendMessage(Component.text("  [take off] " + e.getValue() + " (" + e.getKey() + ")", NamedTextColor.YELLOW)
                    .clickEvent(ClickEvent.runCommand("/sheet fit off " + e.getKey())));
        int n = 0;
        for (int i = 0; i < p.getInventory().getSize(); i++) {
            ItemStack it = p.getInventory().getItem(i);
            Production.Design a = it == null ? null : Upgrades.design(Items.id(it));
            if (a == null) continue;
            n++;
            p.sendMessage(Component.text("  [fit] " + a.name + " (" + a.category + ")" + (on.containsKey(a.category) ? ", replacing the " + on.get(a.category) : ""), NamedTextColor.GREEN)
                    .clickEvent(ClickEvent.runCommand("/sheet fit " + i)));
        }
        return n == 0 ? "none of your armour upgrades is in your pack" : "click one to fit it (Crafting " + FIT_CRAFTING + ")";
    }

    /** The piece's item with these upgrades: kept in its data, shown in its description. */
    private static void rewrite(ItemStack hand, Character.Worn piece, Map<String, String> on) {
        set(hand, on);
        Items.setCondition(hand, piece.condition());
    }

    private static String cap(String s) { return s.isEmpty() ? s : java.lang.Character.toUpperCase(s.charAt(0)) + s.substring(1); }

    /** The accessories onto ONE weapon of the stack in the main hand; the others of the stack go back to the pack as they were. */
    private static void apply(Player p, Map<String, String> acc) {
        ItemStack hand = p.getInventory().getItemInMainHand();
        int n = hand.getAmount();
        ItemStack one = hand.clone();
        one.setAmount(1);
        set(one, acc);
        ItemStack rest = hand.clone();
        p.getInventory().setItemInMainHand(one);
        if (n > 1) { rest.setAmount(n - 1); give(p, rest); }
    }

    static ItemStack back(String name) {
        if (Cos.ACC_OF.containsKey(name)) return Cos.accessoryItem(Cos.ACC_OF.get(name));   // TODO 98: a CoS accessory keeps its name
        for (Production.Design d : Production.DESIGNS.values()) if (d.group.equals("Accessories") && d.name.equals(name)) return Items.made(d, 1, 100);
        return null;
    }

    private static void give(Player p, ItemStack it) {
        if (it == null) return;
        for (ItemStack rest : p.getInventory().addItem(it).values()) p.getWorld().dropItem(p.getLocation(), rest);
    }
}
