package cz.lollywood.falloutak;

import java.util.List;

import java.util.ArrayList;

import net.kyori.adventure.text.format.TextColor;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.*;

/**
 * The things the menus use, as real Minecraft items in the pack (Marek 11-16: *"all players will need some actions options"*): an
 * item carries its kind in its data ({@code chem:Buffout}, {@code implant:Cyber Eyes}, {@code gear:Adrenaline},
 * {@code supplies:tier3}, {@code pipboy}), so the Actions menu offers what the character actually carries.
 */
final class Items {
    private Items() {}

    static NamespacedKey KEY, NPC;

    /** An NPC figurant's statblock name, or null (Marek 11-16: *"It should be usable on NPCs as well, right?"*). */
    static String npcName(org.bukkit.entity.Entity e) {
        return e == null || NPC == null ? null : e.getPersistentDataContainer().get(NPC, PersistentDataType.STRING);
    }

    /** 03b §3c: the gas mask and its filters, the air bottle, ear protection (worn from the Actions). */
    static final List<String> GEAR = List.of("Stimpak", "Adrenaline", "Defibrillator", "Gas filter", "Air bottle",
            "Earplugs", "Electronic muffs", "Small gas mask", "Armour repair kit", "Nut", "Anomaly detector I", "Anomaly detector II",
            "Anomaly detector III", "Anomaly detector IV", "Glasses", "Climbing rope");   // 09c §1.3-§1.4 (round 9); the glasses (22nd)   // the big gas mask and the hazard suit are armour now (05c)
    static final List<String> SUPPLIES = List.of("improvised", "tier3", "tier4");

    static ItemStack make(String id, int count) {
        String[] k = id.split(":", 2);
        Material m = switch (k[0]) {
            case "chem" -> Material.GLASS_BOTTLE;
            case "implant" -> Material.IRON_NUGGET;
            case "therapy", "geneset" -> Material.AMETHYST_SHARD;
            case "armour" -> armourMaterial(Data.ARMOUR.get(k[1].replaceAll("\\|.*", "")), k[1].replaceAll(".*\\|", ""));
            case "gear" -> switch (k[1]) {   // items that do nothing on a right click in Minecraft (no armour, no block, no drink)
                case "Defibrillator" -> Material.COPPER_INGOT;
                case "Stimpak" -> Material.HONEY_BOTTLE;
                case "Gas mask" -> Material.PHANTOM_MEMBRANE;
                case "Gas filter" -> Material.CHARCOAL;
                case "Air bottle" -> Material.NAUTILUS_SHELL;
                case "Earplugs" -> Material.RABBIT_HIDE;
                case "Glasses" -> Material.GLASS_PANE;
                case "Climbing rope" -> Material.STRING;
                case "Electronic muffs" -> Material.ECHO_SHARD;
                case "Hazard suit" -> Material.SHULKER_SHELL;
                case "Small gas mask" -> Material.FIREWORK_STAR;
                case "Armour repair kit", "Nut" -> Material.IRON_NUGGET;
                case "Anomaly detector I", "Anomaly detector II", "Anomaly detector III", "Anomaly detector IV" -> Material.COMPASS;
                default -> Material.GLASS_BOTTLE;
            };
            case "artifact" -> switch (k[1]) {   // 09c §3: nothing that places or throws
                case "Feather stone" -> Material.PRISMARINE_SHARD;
                case "Spark coil" -> Material.BREEZE_ROD;
                case "Ember" -> Material.BLAZE_POWDER;
                case "Glass slug" -> Material.SLIME_BALL;
                case "Stopped watch" -> Material.DISC_FRAGMENT_5;
                case "Frost pearl" -> Material.PRISMARINE_CRYSTALS;
                case "Lodestone" -> Material.RAW_IRON;
                case "Shell" -> Material.ARMADILLO_SCUTE;
                case "Green heart" -> Material.HEART_OF_THE_SEA;
                case "Crystal" -> Material.QUARTZ;
                case "Black glass" -> Material.NETHERITE_SCRAP;
                default -> Material.FEATHER;   // the float
            };
            case "supplies" -> Material.PAPER;
            case "body" -> k[1].startsWith("Donor") ? Material.RABBIT_FOOT : Material.GHAST_TEAR;   // the field's samples (09d round 4)
            case "live" -> id.equals(Geese.GOOSE) ? Material.FEATHER : Material.SLIME_BALL;   // TODO 77: a creature carried alive (the dream frog, a guard goose): no use on a right click
            case "thing" -> thingMaterial(k[1]);
            case "made" -> madeMaterial(k[1]);
            default -> Material.CLOCK;   // the Pip-Boy
        };
        ItemStack it = new ItemStack(m, Math.max(1, count));
        ItemMeta im = it.getItemMeta();
        im.getPersistentDataContainer().set(KEY, PersistentDataType.STRING, id);
        if (id.equals("gear:Stimpak")) try { im.setMaxStackSize(64); } catch (RuntimeException | NoSuchMethodError ignored) { }   // 04i: easy to stack
        im.displayName(Component.text(title(id), color(k[0])).decoration(TextDecoration.ITALIC, false));
        if (k[0].equals("armour")) {   // its condition in the item and on its durability bar (TODO 22); no vanilla wear; dyed leather [mine]
            im.getPersistentDataContainer().set(COND, PersistentDataType.DOUBLE, 100.0);
            bar(im, 100);
            im.addItemFlags(org.bukkit.inventory.ItemFlag.HIDE_ATTRIBUTES, org.bukkit.inventory.ItemFlag.HIDE_UNBREAKABLE, org.bukkit.inventory.ItemFlag.HIDE_DYE);
            Data.Armour a = Data.ARMOUR.get(k[1].replaceAll("\\|.*", ""));
            if (a != null && !a.colour().isEmpty() && im instanceof org.bukkit.inventory.meta.LeatherArmorMeta lm)
                lm.setColor(org.bukkit.Color.fromRGB(Integer.parseInt(a.colour(), 16)));
        }
        List<Component> lore = new ArrayList<>();
        for (String line : describe(id).split("\n"))
            if (!line.isBlank()) lore.add(Component.text(line, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        im.lore(lore);
        Icons.model(im, Icons.slug(id), k[0]);   // our own picture with the resource pack, the vanilla one without it
        it.setItemMeta(im);
        if (k[0].equals("armour")) draw(it, k[1].replaceAll("\\|.*", ""));   // TODO 93: our own drawing on the body
        if (k[0].equals("thing")) Units.tag(it, id);   // A9: the split it is made in
        return it;
    }

    // ------------------------------------------------------------------ TODO 93: our own drawings of the pieces on the body
    /** The sets our pack draws (tools/paint_armour.py: `equipment/<slug>.json` and its two layers); every other set keeps the vanilla
     *  look of its material, dyed. Round Jihlava's raiders first (Marek 11-30), each set judged by Marek: the raider's five, then the
     *  archer's, the brawler's and the guard's six, Hide armour (the Leather Armor's first drawing, Marek 12-01), the Airmen's four,
     *  then the shelter's Tier I-II: its work clothes and boots, its improvised armours, the rest (every Tier I-II set drawn). */
    static final Set<String> DRAWN = Set.of("Raider Armor", "Hard hat", "Leather Jacket", "Work trousers with knee pads", "Leather Armor",
            "Robes", "Gambeson", "Motorbike helmet", "Vandal Armor", "Forged helmet", "Metal Armor", "Hide armour",
            "Combat Armor", "Army boots", "Ballistic helmet", "Combat Leather Jacket",
            "Winter clothes", "Welding leathers", "Work boots", "Rubber boots", "Hiking boots", "Safety boots",
            "Mail", "Brigandine", "Workshop steel plates", "Forged plate harness", "Leather Armor Mk II", "Metal Armor Mk II",
            "Desert robe", "Ice-hockey gear", "Arctic gear", "Ghillie suit", "Chainsaw trousers", "Motocross pants", "Reaver Banding",
            "Greater Banding", "Silk vest", "Down jacket");   // RULED 12-04 (4): the R2 pieces of the creature parts

    /** Our drawings only while the server requires our pack (as the people's skins, {@link Arena#skinsOn}): a player without it would
     *  see a drawn piece's wearer with nothing on. */
    static boolean drawingsOn = false;

    /** The equipment asset a set's pieces show on the body ({@code falloutak:<slug>}), or null: not drawn, or the pack not required. */
    static String equipmentAsset(String set) {
        Data.Armour a = set == null ? null : Data.ARMOUR.get(set);   // a piece under a renamed set's old name: its set's drawing
        String name = a == null ? set : a.name();
        return drawingsOn && name != null && DRAWN.contains(name) ? "falloutak:" + Icons.slug(name) : null;
    }

    /** The set's drawing on a piece: its material's own equippable (the slot, the sound) with our asset. */
    static void draw(ItemStack it, String set) {
        String asset = equipmentAsset(set);
        if (asset == null || it == null) return;
        Battle.cosmetic(() -> {
            var type = io.papermc.paper.datacomponent.DataComponentTypes.EQUIPPABLE;
            var eq = it.getData(type);
            if (eq != null && !net.kyori.adventure.key.Key.key(asset).equals(eq.assetId()))
                it.setData(type, eq.toBuilder().assetId(net.kyori.adventure.key.Key.key(asset)).build());
        });
    }

    /** A joining player's pieces made before a set was drawn get its drawing (worn or carried). */
    static void redraw(Player p) {
        if (!drawingsOn) return;
        var inv = p.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack it = inv.getItem(i);
            String id = id(it);
            if (id == null || !id.startsWith("armour:")) continue;
            draw(it, id.substring(7).replaceAll("\\|.*", ""));
            inv.setItem(i, it);
        }
    }

    static String title(String id) {
        String[] k = id.split(":", 2);
        return switch (k[0]) {
            case "chem" -> k[1];
            case "implant" -> "Implant: " + Harvest.nameOf(k[1]) + " (Tier " + Rules.roman(Harvest.tierOf(k[1])) + (Harvest.conditionOf(k[1]) < 100 ? ", " + Harvest.conditionOf(k[1]) + " %" : "") + ")";
            case "therapy" -> "Gene therapy: " + k[1] + (Data.gene(k[1]) != null ? " (" + Data.gene(k[1]).tier() + ")" : "");
            case "geneset" -> "Gene set: " + k[1];
            case "armour" -> k[1].replaceAll("\\|.*", "") + " (" + k[1].replaceAll(".*\\|", "").toLowerCase(Locale.ROOT) + ")";
            case "gear" -> k[1];
            case "artifact" -> "Artifact: " + k[1];
            case "body" -> { String[] w = k[1].split("\\|"); yield w[0] + (w.length > 1 ? " (" + w[1] + ")" : ""); }   // the marks behind a sample's name are not for people
            case "live" -> k[1] + " (alive)";
            case "supplies" -> "Surgical supplies (" + switch (k[1]) { case "tier3" -> "Tier III"; case "tier4" -> "Tier IV"; default -> "improvised"; } + ")";
            case "thing", "made" -> k[1].replaceAll(".*\\|", "");
            default -> "Pip-Boy";
        };
    }

    // ------------------------------------------------------------------ part 7's things: thing:<type>|<tier>|<rarity>|<name>
    static String thingId(String type, int tier, int rarity, String name) { return "thing:" + type + "|" + tier + "|" + rarity + "|" + name; }

    /** Things renamed since a save was made: what lies in a chest or a pack under the old name is the new one. */
    private static final Map<String, String> WAS = Map.of("Machine wreck", "Robot salvage", "Military wreck", "Military robot salvage");   // TODO 56

    /** A thing's type, tier, rarity and name, or null. */
    static String[] thing(String id) {
        if (id == null || !id.startsWith("thing:")) return null;
        String[] k = id.substring(6).split("\\|", 4);
        if (k.length != 4) return null;
        k[3] = WAS.getOrDefault(k[3], k[3]);
        return k;
    }

    /** What an item of the store is as a row: {type, tier, rarity, name} for a thing, a chem or a gear item the catalogue knows; else null. */
    static String[] ttrOf(String id) {
        String[] t = thing(id);
        if (t != null) return t;
        if (id == null || !(id.startsWith("chem:") || id.startsWith("gear:"))) return null;
        for (Production.ItemType ty : Production.TYPES.values())
            for (Production.Named n : ty.items)
                if (id.equals(n.id)) return new String[]{ty.name, String.valueOf(n.tier), String.valueOf(n.rarity), n.name};
        return null;
    }

    /** The item a store row hands out: the plugin's own (a chem, a gear item) where it has one, else a thing. */
    static String storeId(String type, int tier, int rarity, String name) {
        Production.ItemType ty = Production.TYPES.get(type);
        if (ty != null) for (Production.Named n : ty.items)
            if (n.name.equals(name) && n.tier == tier && n.rarity == rarity && !n.id.isEmpty()) return n.id;
        return thingId(type, tier, rarity, name);
    }

    // ------------------------------------------------------------------ round 4's assembled items: made:<category>|<tier>|<rarity>|<name>
    static String madeId(Production.Design d) { return "made:" + d.category + "|" + d.tier + "|" + d.rarity + "|" + d.name; }

    /** An assembled item's design, or null (the data no longer has it). */
    static Production.Design made(String id) {
        if (id == null || !id.startsWith("made:")) return null;
        String[] k = id.substring(5).split("\\|", 4);
        return k.length == 4 ? Production.design(k[0], k[3]) : null;
    }

    /** An assembled item (round 4) with its condition (round 5: from worn parts it comes out at their average; undamaged = no mark). */
    static ItemStack made(Production.Design d, int n, double cond) {
        ItemStack it = make(madeId(d), n);
        if (COND == null || cond >= Base.UNDAMAGED) return it;
        ItemMeta im = it.getItemMeta();
        im.getPersistentDataContainer().set(COND, PersistentDataType.DOUBLE, Math.max(0, Math.min(100, cond)));
        bar(im, cond);
        List<Component> lore = new ArrayList<>(im.lore() == null ? List.of() : im.lore());
        lore.add(0, Component.text("condition " + Math.round(cond) + " % (assembled from worn parts)", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        im.lore(lore);
        it.setItemMeta(im);
        return it;
    }

    /** The same item at another condition: its name, its quality, its accessories and its marks stay ({@link Battle#recondition}). */
    static ItemStack recondition(ItemStack it, double cond) {
        if (COND == null) return it;
        ItemMeta im = it.getItemMeta();
        List<Component> lore = new ArrayList<>(im.lore() == null ? List.of() : im.lore());
        lore.removeIf(l -> net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(l).startsWith("condition "));
        double k = Math.max(0, Math.min(100, cond));
        if (cond >= Base.UNDAMAGED) im.getPersistentDataContainer().remove(COND);
        else {
            im.getPersistentDataContainer().set(COND, PersistentDataType.DOUBLE, k);
            lore.add(0, Component.text("condition " + Math.round(cond) + " %", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        }
        im.lore(lore);
        bar(im, k);
        it.setItemMeta(im);
        return it;
    }

    /** RULED 12-04 (4): the item's quality (×1 or more, assembled from better parts: a weapon's damage, a piece's DT and DR). */
    static NamespacedKey QUALITY;

    /** An assembled item with its condition and its quality ({@code q} > 1: from better parts, its mark in the lore). */
    static ItemStack made(Production.Design d, int n, double cond, double q) {
        ItemStack it = made(d, n, cond);
        return q > 1 + 1e-9 ? withQuality(it, q) : it;
    }

    /** 161 (a), THE MONEY PUMP (12-17): a worn part taken out of the store keeps its condition in the item (a worn unit came back
     *  through the Mess Chest undamaged: a free repair); none = undamaged. */
    static ItemStack wornThing(ItemStack it, double cond) {
        if (COND == null || it == null || cond >= Base.UNDAMAGED) return it;
        ItemMeta im = it.getItemMeta();
        im.getPersistentDataContainer().set(COND, PersistentDataType.DOUBLE, Math.max(0, Math.min(100, cond)));
        List<Component> lore = new ArrayList<>(im.lore() == null ? List.of() : im.lore());
        lore.add(0, Component.text("condition " + Math.round(cond) + " % (worn)", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        im.lore(lore);
        it.setItemMeta(im);
        return it;
    }

    static ItemStack withQuality(ItemStack it, double q) {
        if (QUALITY == null || it == null || q <= 1 + 1e-9) return it;
        ItemMeta im = it.getItemMeta();
        im.getPersistentDataContainer().set(QUALITY, PersistentDataType.DOUBLE, q);
        List<Component> lore = new ArrayList<>(im.lore() == null ? List.of() : im.lore());
        lore.add(0, Component.text("+" + Math.round((q - 1) * 100) + " % (assembled from better parts)", NamedTextColor.GREEN).decoration(TextDecoration.ITALIC, false));
        im.lore(lore);
        it.setItemMeta(im);
        return it;
    }

    /** An item's quality (1 without a mark). */
    static double quality(ItemStack it) {
        if (QUALITY == null || it == null || !it.hasItemMeta()) return 1;
        Double q = it.getItemMeta().getPersistentDataContainer().get(QUALITY, PersistentDataType.DOUBLE);
        return q == null || q < 1 ? 1 : q;
    }

    /** The durability bar's scale: an item's health shown as Minecraft's own damage out of this (TODO 22) [the scale mine]. */
    static final int BAR = 1000;

    /** The bar's damage for a condition in % (never the whole scale: vanilla would count the item broken). */
    static int barDamage(double cond) {
        return (int) Math.min(BAR - 1, Math.round((1 - Math.max(0, Math.min(100, cond)) / 100.0) * BAR));
    }

    /**
     * The item's health on its durability bar (RULED 11-28, Marek: *"best would be to use MC condition of the item"*; TODO 22,
     * 0.121.0): its own max damage and damage, so the bar shows the condition (full = no bar); breakable, one to a stack (Minecraft
     * draws no bar on an unbreakable item, and a damageable one does not stack); vanilla wear is cancelled ({@code onItemWear}).
     */
    static void bar(ItemMeta im, double cond) {
        if (!(im instanceof org.bukkit.inventory.meta.Damageable d)) return;
        try {
            im.setUnbreakable(false);
            im.setMaxStackSize(1);
            d.setMaxDamage(BAR);
            d.setDamage(barDamage(cond));
        } catch (RuntimeException | NoSuchMethodError ignored) { }   // the mock server and old clients: the condition stays in the item
    }

    /** An assembled item's condition (100 without a mark). */
    static double madeCondition(ItemStack it) {
        if (COND == null || it == null || !it.hasItemMeta()) return 100;
        Double c = it.getItemMeta().getPersistentDataContainer().get(COND, PersistentDataType.DOUBLE);
        return c == null ? 100 : c;
    }

    /** 162 (a), 96th: an assembled item's or an armour piece's design (the piece by its set and slot), or null. */
    static Production.Design design(String id) {
        Production.Design d = made(id);
        if (d != null || id == null || !id.startsWith("armour:") || !id.contains("|")) return d;
        return Production.piece(id.substring(7, id.indexOf('|')), id.substring(id.indexOf('|') + 1));
    }

    /** 162 (a), 96th: an item at a condition (undamaged: as it is): in the item, on an assembled item's or a piece's bar, in its lore. */
    static ItemStack atCondition(ItemStack it, double cond) {
        if (COND == null || it == null || cond >= Base.UNDAMAGED) return it;
        String id = id(it);
        if (id == null || !(id.startsWith("made:") || id.startsWith("armour:"))) return wornThing(it, cond);
        ItemMeta im = it.getItemMeta();
        im.getPersistentDataContainer().set(COND, PersistentDataType.DOUBLE, Math.max(0, Math.min(100, cond)));
        bar(im, cond);
        List<Component> lore = new ArrayList<>(im.lore() == null ? List.of() : im.lore());
        lore.add(0, Component.text("condition " + Math.round(cond) + " % (worn)", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        im.lore(lore);
        it.setItemMeta(im);
        return it;
    }

    // ------------------------------------------------------------------ TODO 28: a drone's battery (05d §2, OPEN 51: *"Power - agreed."*)
    /** A drone's battery in minutes, in its item (none = full); the figure it is up as in this fight (its controller). */
    static NamespacedKey CHARGE, UP;

    /** The figure a drone item (its controller) is up as in this fight, or null. */
    static java.util.UUID up(ItemStack it) {
        if (UP == null || it == null || !it.hasItemMeta()) return null;
        String u = it.getItemMeta().getPersistentDataContainer().get(UP, PersistentDataType.STRING);
        try { return u == null ? null : java.util.UUID.fromString(u); } catch (IllegalArgumentException e) { return null; }
    }

    /** Marks the item (one drone) as the controller of that figure. */
    static void up(ItemStack it, java.util.UUID u) {
        if (UP == null || it == null) return;
        ItemMeta im = it.getItemMeta();
        if (im == null) return;
        im.getPersistentDataContainer().set(UP, PersistentDataType.STRING, u.toString());
        it.setItemMeta(im);
    }

    /** A drone item's battery now in minutes: its mark, else its design's full charge (0 = the kite: no battery). */
    static double charge(ItemStack it, Production.Drone spec) {
        double full = spec == null ? 0 : spec.minutes;
        if (CHARGE == null || it == null || !it.hasItemMeta()) return full;
        Double c = it.getItemMeta().getPersistentDataContainer().get(CHARGE, PersistentDataType.DOUBLE);
        return c == null ? full : Math.max(0, Math.min(full, c));
    }

    /** "battery 18.4 of 20 min" / "fusion cell 3 days" / "" (the kite). */
    static String chargeText(double minutes, Production.Drone spec) {
        if (spec == null || spec.minutes <= 0) return "";
        if (spec.fusion) return "fusion cell " + Txt.f(Math.round(minutes / 60.0 / 24 * 10) / 10.0) + " of " + Txt.f(spec.minutes / 60.0 / 24) + " days";
        return "battery " + Txt.f(Math.round(minutes * 10) / 10.0) + " of " + Txt.f(spec.minutes) + " min";
    }

    /** A drone item at its condition and its battery's minutes (one, never stacked with another). */
    static ItemStack drone(Production.Design d, double cond, double minutes) {
        ItemStack it = made(d, 1, cond);
        if (CHARGE == null || d.drone == null || d.drone.minutes <= 0) return it;
        ItemMeta im = it.getItemMeta();
        im.getPersistentDataContainer().set(CHARGE, PersistentDataType.DOUBLE, Math.max(0, Math.min(d.drone.minutes, minutes)));
        List<Component> lore = new ArrayList<>(im.lore() == null ? List.of() : im.lore());
        lore.add(0, Component.text(chargeText(minutes, d.drone), NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        im.lore(lore);
        try { im.setMaxStackSize(1); } catch (RuntimeException | NoSuchMethodError ignored) { }
        it.setItemMeta(im);
        return it;
    }

    private static Material madeMaterial(String body) {
        String cat = body.replaceAll("\\|.*", "");
        for (Production.Category c : Production.CATEGORIES) if (c.name.equals(cat)) return switch (c.group) {
            case "Drones" -> cat.equals("Drones") && body.contains("robot") ? Material.MINECART : Material.PHANTOM_MEMBRANE;
            case "Rounds" -> cat.equals("Arrows") ? Material.ARROW : cat.equals("Rockets") ? Material.FIREWORK_ROCKET : Material.IRON_NUGGET;
            case "Melee weapons" -> body.toLowerCase(java.util.Locale.ROOT).contains("shovel") ? Material.IRON_SHOVEL : Material.IRON_SWORD;   // TODO 52: a shovel digs
            case "Ranged weapons" -> cat.equals("Bows") ? Material.BOW : Material.CROSSBOW;
            case "Grenades and traps" -> cat.equals("Traps") ? Material.TRIPWIRE_HOOK : Material.FIRE_CHARGE;
            case "Shields" -> Material.SHIELD;
            default -> Material.PAPER;
        };
        return Material.PAPER;
    }

    private static Material thingMaterial(String body) {
        String type = body.replaceAll("\\|.*", "");
        Production.ItemType t = Production.TYPES.get(type);
        String g = t == null ? "" : t.group;
        return switch (type) {
            case "Metal" -> Material.IRON_NUGGET;
            case "Wood" -> Material.STICK;
            case "Textile" -> Material.LEATHER;
            case "Stone and glass" -> Material.BRICK;
            case "Chemicals" -> Material.SUGAR;
            case "Fuel" -> Material.CHARCOAL;
            case "Machinery" -> Material.TRIPWIRE_HOOK;
            case "Electronics" -> Material.REDSTONE_TORCH;
            case "Soft armour parts" -> Material.RABBIT_HIDE;
            case "Hard armour parts" -> Material.IRON_INGOT;
            case "Hard weapon parts" -> Material.IRON_NUGGET;
            case "Light weapon parts" -> Material.STICK;
            case "Firearm parts" -> Material.LEVER;
            case "Ammo" -> Material.GUNPOWDER;
            case "Explosives" -> Material.FIRE_CHARGE;
            case "Salvage" -> Material.FLINT;
            case "Food" -> Material.BAKED_POTATO;
            case "Water" -> Material.POTION;
            case "Medicine" -> Material.PAPER;
            case "Power" -> Material.REDSTONE;
            case "Seeds" -> Material.WHEAT_SEEDS;
            case "Livestock" -> Material.RABBIT_HIDE;
            case "Gene therapy", "Implants" -> Material.AMETHYST_SHARD;
            default -> switch (g) {
                case "Ammunition" -> Material.ARROW;
                case "Melee weapons" -> Material.IRON_SWORD;
                case "Ranged weapons" -> Material.CROSSBOW;
                case "Explosives and traps" -> Material.FIRE_CHARGE;
                default -> Material.PAPER;
            };
        };
    }

    private static NamedTextColor color(String kind) {
        return switch (kind) { case "chem", "therapy", "geneset" -> NamedTextColor.LIGHT_PURPLE; case "implant" -> NamedTextColor.AQUA; case "artifact" -> NamedTextColor.YELLOW; case "armour" -> NamedTextColor.GOLD; case "pipboy" -> NamedTextColor.GREEN; default -> NamedTextColor.WHITE; };
    }

    static String describe(String id) {
        String[] k = id.split(":", 2);
        return switch (k[0]) {
            case "live" -> id.equals(Geese.GOOSE) ? "carried alive; put it in the base's pens (the Actions menu: Your guard geese): a flock of "
                    + Geese.FLOCK + " keeps the copper foxes and the lock raccoons off the base"
                    : "carried alive; its fumes go on: the Dream (the echo's fear, confusion, left and right swapped)\n"
                    + "unless a gas mask with a gas filter, an air bottle or a held breath keeps them out; no place in the base's store\n"
                    + "its sweat: a dose of Dream a week (the Actions menu: Your dream frogs)";
            case "chem" -> {
                Data.Chem ch = Data.CHEMS.get(k[1]);
                yield ch == null ? "" : Menus.chemText(ch);
            }
            case "implant" -> {
                Data.Implant im = Data.IMPLANTS.get(Harvest.nameOf(k[1]));
                int tier = Harvest.tierOf(k[1]);
                yield im == null ? "" : "the " + im.slot() + " slot: " + Part3.numbersAt(im, tier) + "\nfitted by an operation (a medic's Actions, on you)";
            }
            case "therapy" -> {
                Data.Gene g = Data.gene(k[1]);
                yield g == null ? "" : "the " + g.slot() + " slot: " + g.text() + "\nlasts " + SheetView.hours(Character.therapyHours(g))
                        + "\ngiven by a medic's Actions, on you (his Medicine; used up)";
            }
            case "armour" -> pieceText(k[1].replaceAll("\\|.*", ""), k[1].replaceAll(".*\\|", ""), 100);
            case "geneset" -> {
                Data.GeneSet s = Data.SETS.get(k[1]);
                yield s == null ? "" : s.shop() + "\none 15-year course; given by a medic's Actions, on you (his Medicine; used up)";
            }
            case "gear" -> switch (k[1]) {
                case "Stimpak" -> "a sealant and a growth factor (04i): every bleeding stopped, +10 to +20 HP, the healing rate +1 for 3 days,\n"
                        + "Pain −10 for an hour; healing costs food and water (+25 % for a day) (used up)";
                case "Adrenaline" -> "a revival: the chance × 0.4 instead of 0.2 (used up)";
                case "Gas mask" -> "the big one, like a helmet (a Head piece): worn from your Actions with the filters you carry,\nthe breath and the eyes; a gas filter keeps out every gas but bad air (03b §3c)";
                case "Small gas mask" -> "an active item: right click it in hand to put it on or off (2 AP in rounds);\nmouth and nose only, the eyes stay bare; your filters as the big one's";
                case "Gas filter" -> "for the gas mask: every gas of 03b §3c but bad air, CO too";
                case "Armour repair kit" -> "the worn piece +10 to +30 % condition by the repair skill (Crafting, Engineering for powered sets);\nfrom your Actions, not in rounds; Mr. Fixit doubles it (05c §5; used up)";
                case "Air bottle" -> "worn from your Actions: an hour of air, every gas and no air at all (under water too);\nbottled oxygen against CO (used up)";
                case "Earplugs" -> "worn from your Actions: the eardrum roll halved, no ringing; P −1 while worn";
                case "Glasses" -> "worn from your Actions: short sight sees far again (no −10 to hit beyond " + Character.MYOPIA_RANGE + " blocks);\nground at a Workbench II (Grind glasses)";
                case "Climbing rope" -> "with a hook, from your pack: a wall or a drop at Athletics " + Climbing.ROPE_BLOCK + " a block (bare hands " + Climbing.BLOCK + "),\nas high as you throw it (by your Strength and Athletics); let down to the others\nwhen you stand at the top, at any height; pulls one of you out of an anomaly;\nstays yours (Twist a climbing rope, Workshop II)";
                case "Electronic muffs" -> "Tier III, worn from your Actions: the eardrum roll halved, no ringing, no P −1";
                case "Hazard suit" -> "worn from your Actions: the skin sealed, so the acid fog's burns stay out (03b §3c);\nthe breath still needs a mask or a bottle; the Black Rain runs off it";
                case "Nut" -> "anything metal: thrown from your Actions (2 AP in rounds) up to 10 blocks where you look,\nit sets off the first anomaly on its way and shows its edge; the throw, the pull, the lift\nare then safe for a round, the lightning two; the blind spot swallows it (09c §1.3; used up)";
                case "Anomaly detector I" -> "Electronics, Tier I: beeps faster the nearer an anomaly within 10 blocks, the blind spot too (09c §1.4)";
                case "Anomaly detector II" -> "Electronics, Tier II: beeps, and the direction";
                case "Anomaly detector III" -> "Electronics, Tier III: beeps, the direction and the kind";
                case "Anomaly detector IV" -> "Electronics, Tier IV: beeps, the direction, the kind, and an artifact inside (it glints for you)";
                default -> "a revival: the chance × 1.0 (kept)";
            };
            case "supplies" -> "an operation: × " + Rules.SUPPLIES.getOrDefault(k[1], 0.6) + " (used up)";
            case "made" -> {
                Production.Design d = made(id);
                Battle.Weapon bw = d == null ? null : Battle.GEAR.get(d.name);   // 05d round 3: the real models in the description
                yield d == null ? "" : d.category + " · Tier " + Rules.roman(d.tier) + ", rarity " + d.rarity + (d.skill.isEmpty() ? "" : " · " + d.skill)
                        + (bw != null && !bw.models.isEmpty() ? "\nsuch as: " + bw.models : "")
                        + PlayerDrones.carryText(d)   // TODO 28: baggage at its mass, or with the company (this its controller)
                        + Jammer.text(d)   // TODO 28: the jammer on the belt
                        + "\nassembled in the base from " + Production.partsText(d)
                        + "\nback through the Mess Chest it comes apart into its parts, at its condition" + (d.makes > 1 ? " (" + d.makes + " a batch)" : "");
            }
            case "thing" -> {
                String[] t = thing(id);
                Production.ItemType ty = t == null ? null : Production.TYPES.get(t[0]);
                String what = t == null ? null : Meds.text(t[3]);
                yield t == null ? "" : t[0] + " · Tier " + Rules.roman(Integer.parseInt(t[1])) + ", rarity " + t[2]
                        + (what == null ? "" : "\n" + what)
                        + (ty == null ? "" : "\n" + ty.use + (ty.tiers.containsKey(Rules.roman(Integer.parseInt(t[1]))) ? "\nthis tier: " + ty.tiers.get(Rules.roman(Integer.parseInt(t[1]))) : ""))
                        + "\nback into the store through the Mess Chest";
            }
            default -> "right click: your actions · sneak + right click: your sheet";
        };
    }

    // ------------------------------------------------------------------ armour (05c-ARMOUR.md)
    /** The piece's condition in its item (0-100 %). */
    static NamespacedKey COND;
    /** TODO 98: a CoS weapon's option id (the private cos.json's), on the one item the GM's grant handed over. */
    static NamespacedKey COS;

    static String cosOf(ItemStack it) {
        if (COS == null || it == null || !it.hasItemMeta()) return null;
        return it.getItemMeta().getPersistentDataContainer().get(COS, PersistentDataType.STRING);
    }
    /** The body a piece is made for (05c §9.5; none = standard). */
    static NamespacedKey FIT;
    /** The 171st: the faction's mark a piece bears ("pattern:material", its armour trim; none = unmarked): a disguise reads it. */
    static NamespacedKey MARK;

    /** An armour piece's id: {@code armour:<set>|<slot>}. */
    static String armourId(String set, String slot) { return "armour:" + set + "|" + slot; }

    /** The vanilla look of a piece [mine]: the set's material for the slot (leather dyed). */
    static Material armourMaterial(Data.Armour a, String slot) {
        String m = a == null ? "leather" : a.material();
        String s = switch (slot) { case "Head" -> "HELMET"; case "Legs" -> "LEGGINGS"; case "Feet" -> "BOOTS"; default -> "CHESTPLATE"; };
        String base = switch (m) { case "iron" -> "IRON"; case "golden" -> "GOLDEN"; case "chainmail" -> "CHAINMAIL"; case "diamond" -> "DIAMOND";
            case "netherite" -> "NETHERITE"; default -> "LEATHER"; };
        Material x = Material.matchMaterial(base + "_" + s);
        return x == null ? Material.LEATHER_CHESTPLATE : x;
    }

    /** The piece in an item, or null. */
    static Character.Worn worn(ItemStack it) {
        String id = id(it);
        if (id == null || !id.startsWith("armour:") || !id.contains("|")) return null;
        String set = id.substring(7, id.indexOf('|')), slot = id.substring(id.indexOf('|') + 1);
        var pdc = it.getItemMeta().getPersistentDataContainer();
        Double c = pdc.get(COND, PersistentDataType.DOUBLE);
        String f = FIT == null ? null : pdc.get(FIT, PersistentDataType.STRING);
        String mk = MARK == null ? null : pdc.get(MARK, PersistentDataType.STRING);
        return new Character.Worn(set, slot, c == null ? 100 : c, f == null ? Character.STANDARD : f, Upgrades.encode(Accessories.fitted(it)),
                quality(it), mk == null ? "" : mk);   // 05b §3; RULED 12-04 (4): from better parts; the 171st: its mark
    }

    /** What the player wears, slot by slot (a piece only counts in its own slot). */
    static Map<String, Character.Worn> readArmour(Player p) {
        Map<String, Character.Worn> m = new LinkedHashMap<>();
        var inv = p.getInventory();
        ItemStack[] it = {inv.getHelmet(), inv.getChestplate(), inv.getLeggings(), inv.getBoots()};
        for (int i = 0; i < 4; i++) {
            Character.Worn w = worn(it[i]);
            if (w != null && w.slot().equals(Character.ARMOUR_SLOTS.get(i))) m.put(w.slot(), w);
        }
        return m;
    }

    /** The character's piece conditions back into the worn items (after a hit or a repair). */
    static void writeArmour(Player p, Character c) {
        var inv = p.getInventory();
        ItemStack[] it = {inv.getHelmet(), inv.getChestplate(), inv.getLeggings(), inv.getBoots()};
        for (int i = 0; i < 4; i++) {
            Character.Worn w = worn(it[i]), now = c.armour.get(Character.ARMOUR_SLOTS.get(i));
            if (w == null || now == null || !now.set().equals(w.set())) continue;
            if (!now.fitName().equals(w.fitName())) {
                ItemMeta im = it[i].getItemMeta();
                im.getPersistentDataContainer().set(FIT, PersistentDataType.STRING, now.fitName());
                it[i].setItemMeta(im);
            }
            double to = Makes.worn(Upgrades.decode(w.upgrades()), w.condition(), now.condition());   // TODO 52: a tough make
            if (to != now.condition()) c.armour.put(now.slot(), now.at(to));
            if (Math.abs(to - w.condition()) >= 1e-6) setCondition(it[i], to);
        }
    }

    static void setCondition(ItemStack it, double cond) {
        Character.Worn w = worn(it);
        if (w == null) return;
        ItemMeta im = it.getItemMeta();
        im.getPersistentDataContainer().set(COND, PersistentDataType.DOUBLE, Math.max(0, Math.min(100, cond)));
        bar(im, cond);
        List<Component> lore = new ArrayList<>();
        String text = pieceText(w.set(), w.slot(), cond) + (w.fitName().equals(Character.STANDARD) ? "" : "\nmade for a " + w.fitName() + " body")
                + (w.upgrades().isEmpty() ? "" : "\nfitted: " + String.join(", ", Upgrades.decode(w.upgrades()).values()));   // 05b §3
        for (String line : text.split("\n"))
            if (!line.isBlank()) lore.add(Component.text(line, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false));
        im.lore(lore);
        it.setItemMeta(im);
    }

    /** A piece as an item, with its condition and the body it was made for (taken from the base's store, 05c §7). */
    static ItemStack piece(Character.Worn w) {
        ItemStack it = make(armourId(w.set(), w.slot()), 1);
        if (FIT != null && !w.fitName().equals(Character.STANDARD)) {
            ItemMeta im = it.getItemMeta();
            im.getPersistentDataContainer().set(FIT, PersistentDataType.STRING, w.fitName());
            it.setItemMeta(im);
        }
        if (!w.upgrades().isEmpty()) Accessories.set(it, Upgrades.decode(w.upgrades()));   // 05b §3: its upgrades stay on it
        if (!w.mark().isEmpty()) mark(it, w.mark());   // the 171st: a faction's mark, seen as its trim
        setCondition(it, w.condition());
        return withQuality(it, w.quality());   // RULED 12-04 (4)
    }

    /**
     * TODO 93: Minecraft's armour trim on a piece (a kind's mark: {@link WorldMap.Look}), by the pattern's and the material's names
     * (sentry, emerald). False when the piece takes none or a name is unknown (the piece stays as it was).
     */
    static boolean trim(ItemStack it, String pattern, String material) {
        if (it == null || pattern == null || material == null) return false;
        if (!(it.getItemMeta() instanceof org.bukkit.inventory.meta.ArmorMeta am)) return false;
        try {
            var access = io.papermc.paper.registry.RegistryAccess.registryAccess();
            var tp = access.getRegistry(io.papermc.paper.registry.RegistryKey.TRIM_PATTERN).get(NamespacedKey.minecraft(pattern));
            var tm = access.getRegistry(io.papermc.paper.registry.RegistryKey.TRIM_MATERIAL).get(NamespacedKey.minecraft(material));
            if (tp == null || tm == null) return false;
            am.setTrim(new org.bukkit.inventory.meta.trim.ArmorTrim(tm, tp));
            it.setItemMeta(am);
            return true;
        } catch (RuntimeException | NoSuchMethodError e) { return false; }
    }

    /** The 171st: a piece bears a faction's mark ("pattern:material"): kept in the item and shown as its armour trim. */
    static void mark(ItemStack it, String mark) {
        if (it == null || mark == null || mark.isEmpty()) return;
        if (MARK != null) {
            ItemMeta im = it.getItemMeta();
            im.getPersistentDataContainer().set(MARK, PersistentDataType.STRING, mark);
            it.setItemMeta(im);
        }
        int c = mark.indexOf(':');
        if (c > 0) trim(it, mark.substring(0, c), mark.substring(c + 1));
    }

    static void giveStack(Player p, ItemStack it) {
        for (ItemStack left : p.getInventory().addItem(it).values()) p.getWorld().dropItem(p.getLocation(), left);
    }

    /** A piece's text: its share of the set's AC, the set's DT/DR by type, its condition, weight, the set and what mends it. */
    static String pieceText(String set, String slot, double cond) {
        Data.Armour a = Data.ARMOUR.get(set);
        if (a == null) return "";
        StringBuilder sb = new StringBuilder("AC +" + a.pieceAc(slot) + " · condition " + Math.round(cond) + " % (protects "
                + Math.round(Character.conditionShare(cond) * 100) + " %)\n");
        List<String> t = new ArrayList<>();
        for (String type : List.of("Normal", "Heat", "Fire", "Isolation"))
            if (a.dt(type) != 0 || a.dr(type) != 0) t.add(type + " " + a.dt(type) + "/" + Math.round(a.dr(type)) + " %");
        sb.append(t.isEmpty() ? "no DT or DR" : "DT/DR " + String.join(", ", t)).append("\n");
        sb.append(switch (slot) { case "Head" -> "covers the head and the eyes"; case "Chest" -> "covers the torso, the arms and the hands";
            case "Legs" -> "covers the groin and the legs"; default -> "the feet"; }).append(" · ").append(a.pieceWeight(slot)).append(" kg\n");
        List<String> whole = new ArrayList<>();
        for (int i = 0; i < 7; i++) if (a.mods()[i] != 0) whole.add(Rules.SPECIAL[i] + " " + (a.mods()[i] > 0 ? "+" : "") + a.mods()[i]);
        if (a.radRes() != 0) whole.add("Rad res +" + Math.round(a.radRes()) + " %");
        if (a.poisonRes() != 0) whole.add("Poison res +" + Math.round(a.poisonRes()) + " %");
        a.skills().forEach((k, v) -> whole.add(k + " " + Math.round(v) + " %"));
        if (a.sealed()) whole.add("sealed: the acid fog's burns stay out" + (a.gasDr() > 0 ? ", a gas filter built in" : ""));
        if (a.powerArmour()) whole.add("runs only with Power Armour Training");
        if (a.cooled()) whole.add("cooled");
        if (a.pieces().size() > 1) sb.append("the set: ").append(String.join(", ", a.pieces()).toLowerCase(Locale.ROOT))
                .append(whole.isEmpty() ? "" : "; all worn: " + String.join(", ", whole)).append("\n");
        else if (!whole.isEmpty()) sb.append(String.join(", ", whole)).append("\n");
        sb.append("Tier ").append(Rules.roman(a.tier())).append(", rarity ").append(a.rarity()).append(" · ").append(a.weightKg()).append(" kg the set · ")
                .append(a.source()).append("\nmended with a spare or an armour repair kit (").append(a.repair()).append(")");
        return sb.toString();
    }

    /** The item's kind, or null. */
    static String id(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return null;
        return it.getItemMeta().getPersistentDataContainer().get(KEY, PersistentDataType.STRING);
    }

    // ------------------------------------------------------------------ weights (`09b` round 11: "It should work with inventory.")
    /**
     * An item's weight in kg [what is not ruled mine, EXAMPLE]: part 7's units of a material 1 kg (RULED: Metal *"1 = about a kg"*),
     * water a litre = 1 kg, a dose (medicine, chem, gene therapy, implant) 0.1, gear and tools 1, power cells 0.5, seeds 0.1, explosives
     * 0.5, livestock by its tier (0.5, 2, 50, 500); A2 (the 145th: *"the parts weight are supposed to be median of what the assembled
     * items weight"*): an assembled item its REAL mass (designs.json's kg), a weapons', armour's or rounds' parts row the median of a unit
     * in its designs, a food name its portion's kilos and a food row its names' median (itemtypes.json's kg); an armour piece = its
     * set's kg × the piece's share (05c); the gear by the table; an artifact 0.5; the Pip-Boy and anything of Minecraft's own nothing.
     */
    static final Map<String, Double> GEAR_KG = Map.ofEntries(Map.entry("Stimpak", 0.1), Map.entry("Adrenaline", 0.1),
            Map.entry("Defibrillator", 2.5), Map.entry("Gas filter", 0.3), Map.entry("Air bottle", 3.0),
            Map.entry("Earplugs", 0.0), Map.entry("Glasses", 0.05), Map.entry("Climbing rope", 1.1), Map.entry("Electronic muffs", 0.3), Map.entry("Small gas mask", 0.3), Map.entry("Armour repair kit", 0.9),
            Map.entry("Nut", 0.01), Map.entry("Anomaly detector I", 0.3), Map.entry("Anomaly detector II", 0.4),
            Map.entry("Anomaly detector III", 0.5), Map.entry("Anomaly detector IV", 0.6), Map.entry("Gas mask", 1.2), Map.entry("Hazard suit", 3.0));

    static double kg(String id) {
        if (id == null) return 0;
        String[] k = id.split(":", 2);
        String body = k.length > 1 ? k[1] : "";
        switch (k[0]) {
            case "thing" -> {
                String[] t = thing(id);
                if (t != null && t[0].equals(Meds.TYPE) && Meds.BULKY.containsKey(t[3])) return Meds.BULKY.get(t[3]);   // 04i: a blood bag, a cylinder
                double own = t == null ? 0 : Production.nameKg(t[0], t[3]);   // 98: a name's own unit
                return t == null ? 0 : own > 0 ? own : unitKg(t[0], parse(t[1]), parse(t[2]));
            }
            case "made" -> {
                Production.Design d = made(id);
                if (d == null) return 0;
                if (d.drone != null) return PlayerDrones.carryKg(d);   // TODO 28 (Marek 11-30: *"it has its full weight"*)
                if (d.kg > 0) return d.kg;   // 99: its own weight, not its parts' (161 (a): the parts by its fighting worth)
                double s = 0;
                for (Production.Part p : d.parts) s += p.count * unitKg(p.type, p.tier);
                return s / Math.max(1, d.makes);
            }
            case "armour" -> {
                Data.Armour a = Data.ARMOUR.get(body.replaceAll("\\|.*", ""));
                return a == null ? 0 : a.weightKg() * a.shares().getOrDefault(body.replaceAll(".*\\|", ""), 0.0);
            }
            case "gear" -> { return GEAR_KG.getOrDefault(body, 0.5); }
            case "chem", "implant", "therapy", "geneset" -> { return 0.1; }
            case "artifact" -> { return 0.5; }
            case "live" -> { return id.equals(Geese.GOOSE) ? 6 : 0.3; }   // TODO 77: a guard goose, a dream frog [EXAMPLE]
            case "supplies" -> { return 1; }
            default -> { return 0; }
        }
    }

    private static int parse(String s) { try { return Integer.parseInt(s); } catch (NumberFormatException e) { return 1; } }

    /** A2 (the 145th): a row's unit in kg, its own where the data gives one (a parts row's median in its designs, a food row's
     *  portion), else its tier's. */
    static double unitKg(String type, int tier, int rarity) {
        Production.ItemType t = Production.TYPES.get(type);
        Double own = t == null ? null : t.kg.get(tier + "|" + rarity);
        return own != null ? own : unitKg(type, tier);
    }

    /** A unit of a part-7 type (07b §1) [the non-ruled ones mine, EXAMPLE]; A2: a tier's kilos from the data first. */
    static double unitKg(String type, int tier) {
        Production.ItemType ty = Production.TYPES.get(type);
        Double own = ty == null ? null : ty.kg.get(String.valueOf(tier));
        if (own != null) return own;
        return switch (type) {
            case "Water" -> 1;
            case "Food" -> 0.5;
            case "Medicine", "Chems", "Gene therapy", "Implants" -> 0.1;
            case "Gear and tools" -> 1;
            case "Power" -> 0.5;
            case "Seeds" -> 0.1;
            case "Ammo" -> 0.02;
            case "Explosives" -> 0.5;
            case "Livestock" -> switch (tier) { case 1 -> 0.5; case 2 -> 2; case 3 -> 50; default -> 500; };
            default -> 1;   // the materials and the parts: a unit is a kg
        };
    }

    /** What these items weigh, in kg (the Minecraft items of the game; the rest weigh nothing). */
    static boolean rounds(String id) { String[] t = thing(id); Production.Design d = made(id); return t != null && t[0].equals("Rounds") || d != null && "Rounds".equals(d.group); }

    static double weight(ItemStack[] items) {
        double s = 0;
        if (items == null) return 0;
        for (ItemStack it : items) { String id = id(it); if (id != null && !(Capers.rule("light") && rounds(id))) s += Meds.stackKg(id, kg(id), it.getAmount()); }   // 04i: a dose's vessel
        return s;
    }

    /** What the player carries in kg: his inventory and his off hand, the armour he wears by its own weight (05c's, {@link Character#wornKg}). */
    static double weight(Player p, Character c) {
        ItemStack[] inv = p.getInventory().getStorageContents();
        return weight(inv) + weight(new ItemStack[]{p.getInventory().getItemInOffHand()}) + c.wornKg() + Evolution.pouchKg(c);
    }

    /** What the player carries: id → count. */
    static Map<String, Integer> carried(Player p) {
        Map<String, Integer> m = new TreeMap<>();
        for (ItemStack it : p.getInventory().getContents()) {
            String id = id(it);
            if (id != null) m.merge(id, it.getAmount(), Integer::sum);
        }
        return m;
    }

    static boolean has(Player p, String id) { return carried(p).getOrDefault(id, 0) > 0; }

    /** Takes one; false if he has none. */
    static boolean take(Player p, String id) {
        ItemStack[] c = p.getInventory().getContents();
        for (int i = 0; i < c.length; i++)
            if (id.equals(id(c[i]))) {
                if (c[i].getAmount() > 1) c[i].setAmount(c[i].getAmount() - 1);
                else p.getInventory().setItem(i, null);
                return true;
            }
        return false;
    }

    static void give(Player p, String id, int n) {
        for (ItemStack left : p.getInventory().addItem(make(id, n)).values()) p.getWorld().dropItem(p.getLocation(), left);
    }

    /** Every player gets a Pip-Boy (once, in the last hotbar slot if it is free). */
    static void ensurePipBoy(Player p) {
        if (has(p, "pipboy")) return;
        if (p.getInventory().getItem(8) == null) p.getInventory().setItem(8, make("pipboy", 1));
        else give(p, "pipboy", 1);
    }

    // ------------------------------------------------------------------ item stacks for menus (from the removed chest sheet)
    static Component t(String s, TextColor col) { return Component.text(s, col).decoration(TextDecoration.ITALIC, false); }
    static Component t(String s) { return t(s, NamedTextColor.GRAY); }

    static ItemStack item(Material m, int amount, Component name, List<Component> lore, boolean glow) {
        ItemStack it = new ItemStack(m, Math.max(1, Math.min(99, amount)));
        ItemMeta meta = it.getItemMeta();
        if (amount > 64) meta.setMaxStackSize(99);
        meta.displayName(name.decoration(TextDecoration.ITALIC, false));
        meta.lore(lore);
        if (glow) meta.setEnchantmentGlintOverride(true);
        meta.addItemFlags(org.bukkit.inventory.ItemFlag.values());
        it.setItemMeta(meta);
        return it;
    }

    static ItemStack item(Material m, String name, String... lore) {
        List<Component> l = new ArrayList<>();
        for (String s : lore) l.add(t(s));
        return item(m, 1, t(name, NamedTextColor.WHITE), l, false);
    }
}
