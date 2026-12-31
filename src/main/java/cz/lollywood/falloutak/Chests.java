package cz.lollywood.falloutak;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.block.DoubleChest;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * TODO 110 and 111 (Marek 12-12, 17th: *"There should be chests that players can loot in NPC bases, homes and camps. Also,
 * pickpocketing and trading should work on opening some inventory as well."*; a quest's cache, 106: *"put it directly into lootable
 * chest (MC feature)"*):
 * <ul>
 *   <li><b>an owned chest</b>: a real Minecraft chest of an NPC place (a camp, a base, a home; a cache), its kind and tier marked by
 *   the GM ({@code /chest own}) or placed by the game (a quest's cache, {@code /chest place}), with the world map's sector the party
 *   stands in; at its FIRST opening it fills with what such a place THERE could have ({@link #roll}; 18th: *"I would like the shest
 *   content to be realistic by what they could have in the area"*): its kind's things, each weighed by the land round the sector
 *   ({@link Forage#grounds}: fields, a village, forest, water, a town's ruins, wrecks) and by its tier; or from its own list (a
 *   cache's, {@link #spec}); later it holds what is left;</li>
 *   <li><b>stealing</b>: taking from it while a figurant not of the party is near and sees the thief is a Sneak CHECK (18th: *"It
 *   should also be just check and not a roll when skill level allows it."*): the need ({@link #need}, 19th) by the watcher's Survival,
 *   the kilograms taken, lower from behind, when he is busy and (a bystander) the farther he is; at or above it the theft is sure, below
 *   it a roll at Sneak / need ({@link #chance}, the critical checks' form); the first click on a thing SHOWS that it is stealing and the
 *   chance, the second tries it (19th); no watcher, no check; a passed theft pays its need in XP once a chest or a victim
 *   ({@link Rules#checkXp}, at most {@link #XP_CAP}); CAUGHT (19th: *"reputation removal + generic dialog where players are asked to
 *   return stolen items and pay fine, or go in prison (if there is any), or fight"*): the owner's faction's reputation falls and the thief
 *   is asked to give back what he took there and pay a fine in goods, or go to their prison (the GM's), or fight ({@link #caughtMenu});</li>
 *   <li><b>pickpocketing</b>: crouching, a click on a figurant opens his pockets (a few things by the "pockets" table, kept
 *   between tries) and, in the row below, what he holds and wears (18th: *"it should be possible but even harder to steal what they
 *   hold in hand and stealing clothes/armor they wear should be almost impossible (but only almost ...)"*): the held thing's need
 *   +{@value #HELD}, a worn piece's +{@value #WORN} (19th); he is the watcher who feels it, seen or not.</li>
 * </ul>
 * The tables, the counts and the check's numbers are mine [EXAMPLE], after Fallout 2's steal (the victim's Perception, the
 * item's size, facing him). The state: {@code chests.json} in the plugin's folder.
 */
final class Chests implements Listener {
    final FalloutakPlugin pl;
    private final Path file;
    private final Random rnd = new Random();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /** A chest of an NPC place: where, its kind and tier, whose, its world-map sector (-1: unknown), whether it was filled, a cache's own loot. */
    static final class Owned {
        String world = "", kind = "", owner = "";
        int x, y, z, tier = 1, i = -1, j = -1;
        /** The faction whose reputation a caught theft costs (a key of {@link Reputation}; "" none). */
        String faction = "";
        boolean filled;
        /** TODO 136: what it is shut by ({@link Locks.Lock#key}), "" open. */
        String lock = "";
        List<String> loot = new ArrayList<>();
    }

    static final class Store {
        Map<String, Owned> chests = new LinkedHashMap<>();
        /** A figurant's pockets by his name: what is left in them ("id*count"). */
        Map<String, List<String>> pockets = new LinkedHashMap<>();
        /** The thefts that paid their XP: "thief's uuid|chest key" or "thief's uuid|pockets:name" (once a problem, 02 §3). */
        List<String> paid = new ArrayList<>();
        /** What each thief took from each place ("thief's uuid|place" -> "id*count"): what he is asked to give back when caught. */
        Map<String, List<String>> stolen = new LinkedHashMap<>();
        /** The prepared locations (the bases' battle maps, {@link Camps}) by their names in lower case. */
        Map<String, Camps.Site> sites = new LinkedHashMap<>();
    }

    Store store = new Store();

    /** How far a watcher sees a theft (blocks) [mine]. */
    static final double SEE = 12;

    Chests(FalloutakPlugin pl) {
        this.pl = pl;
        this.file = pl.getDataFolder().toPath().resolve("chests.json");
        try { if (Files.exists(file)) store = GSON.fromJson(Files.readString(file), Store.class); } catch (Exception e) { pl.getLogger().warning("chests.json: " + e); }
        if (store == null) store = new Store();
        if (store.paid == null) store.paid = new ArrayList<>();
        if (store.sites == null) store.sites = new LinkedHashMap<>();
        if (store.stolen == null) store.stolen = new LinkedHashMap<>();
    }

    void save() {
        try { Files.createDirectories(file.getParent()); Files.writeString(file, GSON.toJson(store)); } catch (Exception e) { pl.getLogger().warning("chests.json: " + e); }
    }

    // ------------------------------------------------------------------ the things (pure)
    /**
     * A thing a place keeps: a name of the item rows ({@code itemtypes.json}), or "rounds" (its guns' load) or "weapon" (a kept one); the
     * land it comes from ({@code ""}: anywhere; else a ground of {@link Forage#grounds}); its weight; how many.
     */
    record Thing(String name, String ground, int weight, int min, int max) {}

    private static Thing t(String name, String ground, int weight, int min, int max) { return new Thing(name, ground, weight, min, max); }

    /**
     * What such a place could have [mine, EXAMPLE; 18th]: a HOME lives off its land (a farmstead's potatoes, eggs, milk and seed by fields
     * and a village; fish by water; mushrooms and firewood by forest; old tins and junk in a town) and keeps a household's medicine and
     * tools; a CAMP of people on the move has game, rounds, firewood, a bottle and a dressing; a BASE keeps stores, a workshop's metal
     * and tools, an armoury's rounds and a gun; POCKETS what a person carries. The land and the tier weigh each ({@link #weight}).
     */
    static final Map<String, List<Thing>> THINGS = Map.of(
            "home", List.of(t("Field potatoes", "field", 4, 2, 6), t("Eggs", "village", 3, 2, 6), t("Cow milk", "village", 1, 1, 2),
                    t("Goat milk", "village", 1, 1, 2), t("Cheese and butter", "village", 1, 1, 2), t("Sauerkraut", "field", 2, 1, 3),
                    t("Dried roots", "wild", 1, 1, 2), t("Honey", "field", 1, 1, 1), t("Wild mushrooms", "forest", 2, 1, 3),
                    t("Raw fish", "water", 2, 1, 3), t("Cooked meat", "", 2, 1, 2), t("Pre-war tins", "urban", 1, 1, 2),
                    t("Boiled water", "", 3, 1, 3), t("River water", "water", 1, 1, 2), t("Cellar water", "urban", 1, 1, 2),
                    t("Herbs", "wild", 2, 1, 3), t("Rag dressing", "", 2, 1, 2), t("Propolis", "village", 1, 1, 1), t("Medical honey", "village", 1, 1, 1),
                    t("Alcohol", "", 2, 1, 1), t("Valerian", "wild", 1, 1, 2), t("Nicotine", "", 1, 1, 3), t("Willow bark", "water", 1, 1, 2),
                    t("Rags", "", 2, 1, 3), t("Woven cloth", "", 1, 1, 1), t("Tanned leather", "village", 1, 1, 1),
                    t("Firewood", "forest", 3, 2, 6), t("Sticks and deadwood", "wild", 1, 2, 4), t("Rendered fat", "village", 1, 1, 1),
                    t("Beeswax", "field", 1, 1, 1), t("Saved seed", "field", 2, 1, 3), t("Seed potatoes", "field", 1, 1, 2),
                    t("Hand tools", "", 1, 1, 1), t("Stone tools", "", 1, 1, 1), t("Soap", "", 1, 1, 1), t("Vinegar", "", 1, 1, 1),
                    t("Salt", "", 1, 1, 1), t("Junk", "urban", 2, 1, 3), t("Appliances", "urban", 1, 1, 1)),
            "camp", List.of(t("Raw meat", "forest", 3, 1, 3), t("Cooked meat", "", 2, 1, 2), t("Strange goulash", "", 1, 1, 2), t("Jerky", "", 2, 1, 3), t("Smoked meat", "forest", 1, 1, 2),
                    t("Raw fish", "water", 2, 1, 2), t("Wild greens", "field", 1, 1, 2), t("Pre-war tins", "urban", 1, 1, 1),
                    t("Dirty water", "", 2, 1, 2), t("Boiled water", "", 2, 1, 2), t("River water", "water", 2, 1, 2),
                    t("Rag dressing", "", 2, 1, 2), t("Herbs", "wild", 1, 1, 2), t("Bandage", "", 1, 1, 1),
                    t("Alcohol", "", 2, 1, 1), t("Nicotine", "", 2, 1, 3), t("Pervitin", "", 1, 1, 1), t("Cannabis", "field", 1, 1, 1),
                    t("Firewood", "forest", 3, 2, 5), t("Charcoal", "", 1, 1, 2), t("rounds", "", 3, 5, 20), t("Fire pot", "", 1, 1, 1),
                    t("Junk", "urban", 2, 1, 2), t("Scrap metal", "", 1, 1, 2), t("Stone tools", "", 1, 1, 1), t("Hand tools", "", 1, 1, 1),
                    t("Raw hide", "forest", 1, 1, 1), t("Rags", "", 1, 1, 2)),
            "base", List.of(t("Potatoes", "field", 3, 3, 8), t("Field potatoes", "field", 3, 3, 8), t("Salted meat", "", 2, 1, 3),
                    t("Smoked meat", "forest", 2, 1, 3), t("Sauerkraut", "field", 2, 1, 3), t("Cheese and butter", "village", 1, 1, 2),
                    t("Pre-war tins", "urban", 2, 1, 4), t("Raw fish", "water", 1, 2, 4),
                    t("Filtered water", "", 2, 2, 4), t("Boiled water", "", 2, 2, 4), t("Chlorinated water", "urban", 1, 1, 3),
                    t("Bandage", "", 2, 1, 3), t("Antiseptic", "", 1, 1, 2), t("Splint", "", 1, 1, 1), t("Sulfa", "", 1, 1, 1),
                    t("Penicillin", "urban", 1, 1, 1), t("Saline", "", 1, 1, 1), t("Condoms", "urban", 1, 1, 1), t("Antiretrovirals", "urban", 1, 1, 1),
                    t("Alcohol", "", 2, 1, 2), t("Aspirin", "urban", 1, 1, 2), t("Paracetamol", "urban", 1, 1, 1), t("Pervitin", "", 1, 1, 1),
                    t("Scrap metal", "", 2, 2, 5), t("Recast metal", "", 1, 1, 3), t("Copper", "urban", 1, 1, 2), t("Planks", "", 2, 2, 4),
                    t("Appliances", "urban", 1, 1, 2), t("Robot salvage", "wrecks", 1, 1, 1),
                    t("Charcoal", "forest", 1, 2, 4), t("Rendered fat", "village", 1, 1, 2), t("Biodiesel", "field", 1, 1, 1),
                    t("Hand tools", "", 2, 1, 1), t("Gas filter", "", 1, 1, 1), t("Armour repair kit", "", 1, 1, 1),
                    t("Lead battery", "", 1, 1, 1), t("Car battery", "urban", 1, 1, 1), t("rounds", "", 3, 10, 30), t("weapon", "", 1, 1, 1),
                    t("Fire pot", "", 1, 1, 1), t("Demolition charge", "wrecks", 1, 1, 1), t("Powder", "", 1, 1, 1), t("Soap", "", 1, 1, 2),
                    t("Salt", "", 1, 1, 2)),
            "pockets", List.of(t("Cooked meat", "", 2, 1, 1), t("Jerky", "", 2, 1, 1), t("Eggs", "village", 1, 1, 2), t("Nicotine", "", 3, 1, 3),
                    t("Alcohol", "", 1, 1, 1), t("Pervitin", "", 1, 1, 1), t("Rag dressing", "", 2, 1, 1), t("Herbs", "wild", 1, 1, 1),
                    t("Bandage", "", 1, 1, 1), t("Junk", "urban", 1, 1, 1), t("rounds", "", 2, 3, 10), t("Rags", "", 1, 1, 1)));
    /** How many stacks a place keeps, at least and at most [mine, EXAMPLE]. */
    static final Map<String, int[]> STACKS = Map.of("camp", new int[] {3, 5}, "base", new int[] {4, 7}, "home", new int[] {2, 4}, "pockets", new int[] {1, 3});
    /** A thing of the land counts this much with none of its land round [mine, EXAMPLE]; a tier above the place's a quarter, two above none. */
    static final double NO_LAND = 0.1, TIER_ABOVE = 0.25;
    /** The land's share when the sector is unknown (no world map) [mine]. */
    static final double LAND_UNKNOWN = 0.5;

    /** A row's thing by its name: {type, tier, rarity} (the first row holding it), or null. */
    static Object[] row(String name) {
        for (Production.ItemType ty : Production.TYPES.values())
            for (Production.Named x : ty.items) if (x.name.equals(name)) return new Object[] {ty.name, x.tier, x.rarity};
        return null;
    }

    /** A thing's tier: its row's; the rounds' and a weapon's 1 (the draw takes those of the place's tier and below). */
    static int tierOf(Thing x) { Object[] r = row(x.name()); return r == null ? 1 : (int) r[1]; }

    /** Its weight at a place of this tier on this land (null: unknown land). */
    static double weight(Thing x, int tier, Map<String, Double> land) {
        int over = tierOf(x) - tier;
        if (over > 1) return 0;
        double w = x.weight() * (over == 1 ? TIER_ABOVE : 1);
        if (!x.ground().isEmpty()) w *= NO_LAND + (land == null ? LAND_UNKNOWN : land.getOrDefault(x.ground(), 0.0));
        return w;
    }

    /** A place's things at its tier on its land: its kind's things drawn by weight, none twice. */
    static List<ItemStack> roll(String kind, int tier, Map<String, Double> land, Random r) { return roll(kind, tier, land, r, 0); }

    static List<ItemStack> roll(String kind, int tier, Map<String, Double> land, Random r, int more) {
        List<Thing> t = THINGS.get(kind);
        int[] n = STACKS.get(kind);
        List<ItemStack> l = new ArrayList<>();
        if (t == null || n == null) return l;
        List<Thing> left = new ArrayList<>(t);
        int stacks = n[0] + r.nextInt(n[1] - n[0] + 1) + more;
        for (int k = 0; k < stacks && !left.isEmpty(); k++) {
            double total = 0;
            for (Thing x : left) total += weight(x, tier, land);
            if (total <= 0) break;
            double w = r.nextDouble() * total;
            Thing pick = null;
            for (Thing x : left) { double y = weight(x, tier, land); if (y > 0 && w < y) { pick = x; break; } w -= y; }
            if (pick == null) for (int q = left.size() - 1; q >= 0 && pick == null; q--) if (weight(left.get(q), tier, land) > 0) pick = left.get(q);
            left.remove(pick);
            ItemStack it = draw(pick.name(), tier, pick.min() + r.nextInt(pick.max() - pick.min() + 1), r);
            if (it != null) l.add(it);
        }
        return l;
    }

    /** One stack: rounds of a calibre, a worn weapon, a named thing of the rows, or a thing of a type's row at the tier. */
    static ItemStack draw(String what, int tier, int count, Random r) {
        if (what.equals("rounds") || what.equals("weapon")) {
            List<Production.Design> ds = new ArrayList<>();
            for (Production.Design d : Production.DESIGNS.values()) {
                boolean kind = what.equals("rounds") ? d.group.equals("Rounds") : (d.group.equals("Melee weapons") || d.group.equals("Ranged weapons"));
                if (kind && d.tier <= tier && d.rarity == 1 && !d.armour()) ds.add(d);
            }
            if (ds.isEmpty()) return null;
            Production.Design d = ds.get(r.nextInt(ds.size()));
            return what.equals("rounds") ? Items.make(Items.madeId(d), count) : Items.made(d, 1, 40 + r.nextInt(51));   // a weapon kept, worn
        }
        Object[] named = row(what);
        if (named != null) return Items.make(Items.storeId((String) named[0], (int) named[1], (int) named[2], what), count);
        Production.ItemType ty = Production.TYPES.get(what);
        if (ty == null) return null;
        List<Production.Named> l = new ArrayList<>();
        for (Production.Named x : ty.items) if (x.tier == tier && x.rarity == 1) l.add(x);
        String name = l.isEmpty() ? Base.genericName(what, tier, 1) : l.get(r.nextInt(l.size())).name;
        return Items.make(Items.storeId(what, tier, 1, name), count);
    }

    /**
     * A gene therapy of a random gene of this tier that the base's bank ({@code bank}: its pool's names) lacks (18th: *"Could this special
     * chest bring random gene that is not yet in the bank?"*): an adult's (no organ, nothing only a growing body takes); any of the tier
     * if the bank has them all.
     */
    static String gene(int tier, java.util.Collection<String> bank, Random r) {
        List<String> all = new ArrayList<>(), lacking = new ArrayList<>();
        for (Data.Gene g : Data.GENES.values()) {
            if (g.tierNo() != tier || g.slot().equals("ORGAN") || !g.adult() || Data.WILD.contains(g.name())) continue;
            all.add(g.name());
            if (bank == null || !bank.contains(g.name())) lacking.add(g.name());
        }
        List<String> from = lacking.isEmpty() ? all : lacking;
        return from.isEmpty() ? null : from.get(r.nextInt(from.size()));
    }

    /**
     * A cache's own list: "Type|tier|count" (a thing of that row), "item:Name|count" (a named thing of the rows), "made:Design name|count",
     * "rounds:tier|count", "gene:tier|count" (each a therapy of a gene the base's bank lacks, {@link #gene}).
     */
    static List<ItemStack> spec(List<String> specs, java.util.Collection<String> bank, Random r) {
        List<ItemStack> l = new ArrayList<>();
        for (String s : specs) {
            String[] k = s.split("\\|");
            ItemStack it;
            if (s.startsWith("gene:")) {
                List<String> had = new ArrayList<>(bank == null ? List.of() : bank);
                for (int n = k.length > 1 ? Integer.parseInt(k[1]) : 1; n > 0; n--) {
                    String g = gene(Integer.parseInt(k[0].substring(5)), had, r);
                    if (g == null) break;
                    had.add(g);   // two of a tier: two genes
                    ItemStack x = Items.make("therapy:" + g, 1);
                    if (x != null) l.add(x);
                }
                continue;
            }
            if (s.startsWith("item:")) it = draw(k[0].substring(5), 1, k.length > 1 ? Integer.parseInt(k[1]) : 1, r);
            else if (s.startsWith("made:")) {
                String name = k[0].substring(5);
                Production.Design d = Production.DESIGNS.values().stream().filter(x -> x.name.equals(name) && !x.armour()).findFirst().orElse(null);
                it = d == null ? null : Items.made(d, k.length > 1 ? Integer.parseInt(k[1]) : 1, 100);
            } else if (s.startsWith("rounds:")) it = draw("rounds", Integer.parseInt(k[0].substring(7)), k.length > 1 ? Integer.parseInt(k[1]) : 10, r);
            else it = draw(k[0], Integer.parseInt(k[1]), k.length > 2 ? Integer.parseInt(k[2]) : 1, r);
            if (it != null) l.add(it);
        }
        return l;
    }

    /** What is taken (18th): a loose thing (a chest's, a pocket's), what he holds in his hand, a piece he wears. */
    enum Hold { LOOSE, HAND, WORN }

    /**
     * The need's parts (Marek 12-13, 19th: *"a difference between Sneak of thief and Survival of the target +50 +5*kg. With bonus from
     * behind and when the target is doing something (like speaking with other player). And another +50 thing in hand and +150 worn
     * armor/clothes."*): his Survival + {@value #NEED_BASE} + {@value #NEED_KG} a kg; from behind −{@value #NEED_BEHIND}, he busy
     * −{@value #NEED_BUSY} [the two mine, EXAMPLE]; a bystander (not the victim) −{@value #NEED_FAR} a block beyond {@value #NEAR} [mine:
     * the 18th's nearness, EXAMPLE].
     */
    static final double NEED_BASE = 50, NEED_KG = 5, NEED_BEHIND = 25, NEED_BUSY = 25, NEED_FAR = 4, NEAR = 2;
    /** What he holds in his hand +, a piece he wears + (19th). */
    static final double HELD = 50, WORN = 150;
    /** A theft's XP at most (19th: *"Max should be 300, as is max skill level."*). */
    static final double XP_CAP = 300;
    /** Another player within this of him keeps him busy (19th: *"speaking with other player"*) [mine]. */
    static final double BUSY_R = 4;

    /**
     * The theft's need against one watcher (19th): his Survival + 50 + 5 a kg, +50 held, +150 worn, −25 from behind, −25 busy, a
     * bystander −4 a block beyond 2; at least 0 (Survival 40, a 0.2 kg thing from his pocket, facing him: 91; his knife in hand 141;
     * his trousers 241).
     */
    static double need(double survival, double dist, double kg, boolean behind, boolean busy, Hold h) {
        double n = survival + NEED_BASE + NEED_KG * kg + (h == Hold.HAND ? HELD : h == Hold.WORN ? WORN : 0)
                - (behind ? NEED_BEHIND : 0) - (busy ? NEED_BUSY : 0) - NEED_FAR * Math.max(0, dist - NEAR);
        return Math.max(0, n);
    }

    /** The thief's chance (%): at or above the need 100, a check with no roll; below it a roll at Sneak / need (the critical checks' form, 04c §8). */
    static double chance(double sneak, double need) { return Rules.criticalChance(sneak, need); }

    /** A caught theft costs the owner's faction this much reputation [mine, EXAMPLE]. */
    static final int REP_CAUGHT = 10;
    /** The fine: this + twice the worth of what he took there and tried to take, paid in goods at what they would pay [mine, EXAMPLE]. */
    static final int FINE_BASE = 10;

    /** A faction by its key or its name (case and a leading "the" ignored), else "". */
    static String factionOf(String owner) {
        if (owner == null || owner.isBlank()) return "";
        String o = owner.trim().toLowerCase(java.util.Locale.ROOT).replaceFirst("^the ", "");
        for (Reputation.Faction f : Reputation.factions())
            if (f.key().equalsIgnoreCase(owner.trim()) || f.name().toLowerCase(java.util.Locale.ROOT).replaceFirst("^the ", "").equals(o)) return f.key();
        return "";
    }

    // ------------------------------------------------------------------ the chests
    static String key(String world, int x, int y, int z) { return world + ":" + x + ":" + y + ":" + z; }

    static String key(Location l) { return key(l.getWorld().getName(), l.getBlockX(), l.getBlockY(), l.getBlockZ()); }

    /** Marks a chest block as an NPC place's. */
    String own(Block b, String kind, int tier, String owner) {
        if (b == null || b.getType() != Material.CHEST && b.getType() != Material.TRAPPED_CHEST) return "! look at a chest (within 5 blocks)";
        if (!THINGS.containsKey(kind) || kind.equals("pockets")) return "! a kind: camp, base or home";
        Owned o = new Owned();
        o.world = b.getWorld().getName(); o.x = b.getX(); o.y = b.getY(); o.z = b.getZ();
        o.kind = kind; o.tier = Math.max(1, Math.min(4, tier)); o.owner = owner; o.faction = factionOf(owner);
        sector(o);
        store.chests.put(key(b.getLocation()), o);
        save();
        return "the chest is " + (owner.isEmpty() ? "a " + kind + "'s" : owner + "'s (a " + kind + ")") + ", Tier " + Rules.roman(o.tier)
                + ": it fills at its first opening; taking from it while one of them sees is stealing"
                + (o.faction.isEmpty() ? " (no faction named: a caught theft costs no reputation)" : " (caught: " + Reputation.name(o.faction) + "'s reputation)");
    }

    /** The world map's sector the party stands in (the land round the place), if there is a map. */
    static void sector(Owned o) {
        if (Travel.map == null || Double.isNaN(Travel.pi) || Double.isNaN(Travel.pj)) return;
        o.i = (int) Math.floor(Travel.pi); o.j = (int) Math.floor(Travel.pj);
    }

    /** The land round a chest's sector ({@link Forage#grounds}), or null if unknown. */
    static Map<String, Double> land(Owned o) {
        if (o.i < 0 || o.j < 0 || Travel.map == null) return null;
        try { return Forage.grounds(Travel.map, o.i, o.j); } catch (RuntimeException e) { return null; }
    }

    /** Places an owned chest by {@code at} (a free block beside it), with a cache's own list or its kind's table. */
    Location place(Location at, String kind, int tier, String owner, List<String> loot) {
        World w = at.getWorld();
        Location c = null;
        int[][] around = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}, {1, 1}, {-1, -1}, {0, 0}};
        for (int[] d : around) {
            Block b = w.getBlockAt(at.getBlockX() + d[0], at.getBlockY(), at.getBlockZ() + d[1]);
            if (b.getType().isAir()) { c = b.getLocation(); break; }
        }
        if (c == null) c = at.getBlock().getLocation().add(0, 1, 0);
        w.getBlockAt(c).setType(Material.CHEST);
        Owned o = new Owned();
        o.world = w.getName(); o.x = c.getBlockX(); o.y = c.getBlockY(); o.z = c.getBlockZ();
        o.kind = kind; o.tier = Math.max(1, Math.min(4, tier)); o.owner = owner; o.faction = factionOf(owner);
        sector(o);
        if (loot != null) o.loot.addAll(loot);
        store.chests.put(key(c), o);
        save();
        return c;
    }

    /** The owned chests of a world inside a box forgotten (a battle map built anew). */
    void forget(String world, org.bukkit.util.BoundingBox box) {
        if (store.chests.values().removeIf(o -> o.world.equals(world) && box.contains(o.x + 0.5, o.y + 0.5, o.z + 0.5))) save();
    }

    /** The owned chest an inventory is (a single chest, either half of a double one), or null. */
    Owned ownedOf(Inventory inv) {
        InventoryHolder h = inv.getHolder();
        List<Location> at = new ArrayList<>();
        if (h instanceof Chest c) at.add(c.getLocation());
        else if (h instanceof DoubleChest d) {
            if (d.getLeftSide() instanceof Chest a) at.add(a.getLocation());
            if (d.getRightSide() instanceof Chest b) at.add(b.getLocation());
        }
        for (Location l : at) { Owned o = store.chests.get(key(l)); if (o != null) return o; }
        return null;
    }

    /** Its first opening fills it (a cache with its own list, else its kind's table), each thing in a random free slot. */
    void fill(Inventory inv, Owned o) { fill(inv, o, 0); }

    /** {@code more}: further rolls of the place's table (Scrounger, TODO 59). */
    void fill(Inventory inv, Owned o, int more) {
        List<ItemStack> l = o.loot.isEmpty() ? roll(o.kind, o.tier, land(o), rnd, more) : spec(o.loot, pl.base == null ? null : pl.base.genePool.keySet(), rnd);
        for (ItemStack it : l) {
            List<Integer> free = new ArrayList<>();
            for (int i = 0; i < inv.getSize(); i++) if (inv.getItem(i) == null || inv.getItem(i).getType().isAir()) free.add(i);
            if (free.isEmpty()) break;
            inv.setItem(free.get(rnd.nextInt(free.size())), it);
        }
        o.filled = true;
        save();
    }

    @EventHandler
    public void onOpen(InventoryOpenEvent e) {
        if (!(e.getPlayer() instanceof Player p)) return;
        Owned o = ownedOf(e.getInventory());
        if (o == null) return;
        if (o.lock != null && !o.lock.isEmpty()) {   // TODO 136: shut: the ways in instead
            e.setCancelled(true);
            Locks.Box shut = Locks.ofChest(key(o.world, o.x, o.y, o.z), o.lock);
            pl.getServer().getScheduler().runTask(pl, () -> Locks.page(pl, p, shut, x -> { }));
            return;
        }
        if (!o.filled) {
            Character finder = pl.character(p);
            fill(e.getInventory(), o, (Feats.is(finder, "Scrounger") ? 1 : 0) + Laurels.stack(finder, rnd));
        }
        List<Watcher> ws = watchers(p, new Location(p.getWorld(), o.x + 0.5, o.y, o.z + 0.5), null);
        if (!ws.isEmpty()) Log.send(p, Component.text("Theirs" + (o.owner.isEmpty() ? "" : " (" + o.owner + ")") + ": " + ws.get(0).name()
                + (ws.size() > 1 ? " and " + (ws.size() - 1) + " more" : "") + " can see you: TAKING IS STEALING. A click on a thing shows your chance, a second click tries it.", NamedTextColor.GOLD));
    }

    // ------------------------------------------------------------------ the theft
    record Watcher(LivingEntity e, String name, Character c) {}

    /** The figurants not of the party that are alive near {@code at} and see the thief (the victim feels it, seen or not). */
    List<Watcher> watchers(Player thief, Location at, Entity victim) {
        List<Watcher> l = new ArrayList<>();
        if (at.getWorld() == null) return l;
        for (Entity x : at.getWorld().getNearbyEntities(at, SEE, SEE / 2, SEE)) {
            String nm = Items.npcName(x);
            if (nm == null || !(x instanceof LivingEntity le) || Npcs.side(x) == Npcs.Side.PARTY) continue;
            Character c = pl.npc(nm);
            if (c == null || c.dead || c.hp <= 0) continue;
            if (x != victim && !le.hasLineOfSight(thief)) continue;
            l.add(new Watcher(le, nm, c));
        }
        return l;
    }

    /** Is the thief behind him (out of the half he faces)? */
    static boolean behind(LivingEntity watcher, Player thief) {
        org.bukkit.util.Vector face = watcher.getLocation().getDirection().setY(0), to = thief.getLocation().toVector().subtract(watcher.getLocation().toVector()).setY(0);
        return face.lengthSquared() > 1e-9 && to.lengthSquared() > 1e-9 && face.normalize().dot(to.normalize()) < 0;
    }

    private static final Set<String> TAKES = Set.of("PICKUP_ALL", "PICKUP_HALF", "PICKUP_ONE", "PICKUP_SOME", "MOVE_TO_OTHER_INVENTORY",
            "HOTBAR_SWAP", "HOTBAR_MOVE_AND_READD", "DROP_ALL_SLOT", "DROP_ONE_SLOT", "SWAP_WITH_CURSOR", "COLLECT_TO_CURSOR");

    /** Is he busy (19th: *"when the target is doing something (like speaking with other player)"*): the GM speaks through him, or another player is by him. */
    static boolean busy(LivingEntity watcher, Player thief) {
        if (Possess.held(watcher.getUniqueId())) return true;
        if (watcher.getWorld() == null) return false;
        for (Player q : watcher.getWorld().getPlayers())
            if (q != thief && q.getLocation().distanceSquared(watcher.getLocation()) <= BUSY_R * BUSY_R) return true;
        return false;
    }

    /** A theft's numbers: the watcher it is against (the hardest), its need, the chance, the text. */
    record Try(Watcher w, double need, double chance, String what) {}

    Try attempt(Player p, List<Watcher> ws, Entity victim, double kg, Hold h) {
        Watcher best = null;
        double need = -1;
        Character thief = pl.character(p);
        boolean light = Feats.is(thief, "Pickpocket");   // TODO 59: neither the size nor the side counts
        for (Watcher w : ws) {
            double dist = w.e() == victim ? 0 : w.e().getLocation().distance(p.getLocation());
            double n = need(w.c().skill("Survival"), dist, light ? 0 : kg, light || behind(w.e(), p), busy(w.e(), p), h);
            if (n > need) { need = n; best = w; }
        }
        double sneak = thief.skill("Sneak") + Feats.fingers(thief);
        return new Try(best, need, chance(sneak, need), "Sneak " + Math.round(sneak) + " against " + Math.round(need) + ", " + best.name() + "'s");
    }

    /** A theft waiting for its second click on the same slot (19th: *"every stealing ... should show that it is stealing and chance to succeed"*). */
    record Pending(int slot, long at) {}
    final Map<java.util.UUID, Pending> pending = new java.util.HashMap<>();
    /** How long the shown chance waits for the second click [mine]. */
    static final long CONFIRM_MS = 10_000;

    static String label(ItemStack it) {
        String id = Items.id(it);
        return (id != null ? Talks.name(id) : it.getType().name().toLowerCase(Locale.ROOT).replace('_', ' '));
    }

    @EventHandler
    public void onTake(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        Inventory top = e.getView().getTopInventory();
        Pockets pk = top.getHolder() instanceof Pockets x ? x : null;
        Owned o = pk == null ? ownedOf(top) : null;
        if (pk == null && o == null) return;
        boolean fromTop = e.getRawSlot() >= 0 && e.getRawSlot() < top.getSize();
        ItemStack it = e.getCurrentItem();
        if (!fromTop || it == null || it.getType().isAir() || !TAKES.contains(e.getAction().name())) return;
        Location at = pk != null ? pk.victim.getLocation() : new Location(p.getWorld(), o.x + 0.5, o.y, o.z + 0.5);
        List<Watcher> ws = watchers(p, at, pk == null ? null : pk.victim);
        if (ws.isEmpty()) return;   // nobody sees: free
        String a = e.getAction().name();
        int amount = a.equals("PICKUP_HALF") ? (it.getAmount() + 1) / 2 : a.startsWith("PICKUP_ONE") || a.startsWith("DROP_ONE") ? 1 : it.getAmount();
        String id = Items.id(it);
        double kg = (id == null ? 1 : Items.kg(id)) * amount;
        String body = pk == null ? null : pk.body.get(e.getRawSlot());
        Hold h = body == null ? Hold.LOOSE : body.equals("hand") ? Hold.HAND : Hold.WORN;
        Try t = attempt(p, ws, pk == null ? null : pk.victim, kg, h);
        boolean sure = Rules.sure(t.chance());
        long now = System.currentTimeMillis();
        Pending q = pending.get(p.getUniqueId());
        if (q == null || q.slot() != e.getRawSlot() || now - q.at() > CONFIRM_MS) {   // the first click: what it is and the chance
            e.setCancelled(true);
            pending.put(p.getUniqueId(), new Pending(e.getRawSlot(), now));
            Log.send(p, Component.text("STEALING " + amount + " x " + label(it) + (h == Hold.HAND ? " (from his hand)" : h == Hold.WORN ? " (off his body)" : "") + ": "
                    + (sure ? "sure" : Math.round(t.chance()) + " %") + " (" + t.what() + "). Click it again to try.", NamedTextColor.GOLD));
            return;
        }
        pending.remove(p.getUniqueId());
        String place = pk != null ? "pockets:" + pk.name : key(o.world, o.x, o.y, o.z);
        int d = sure ? 0 : 1 + rnd.nextInt(100);
        if (sure || Feats.passes(pl.character(p), d, t.chance())) {
            p.sendActionBar(Component.text("stolen unseen: " + t.what() + (sure ? "" : " (" + Math.round(t.chance()) + " %, d100 " + d + ")"), NamedTextColor.GREEN));
            if (id != null) store.stolen.computeIfAbsent(p.getUniqueId() + "|" + place, k -> new ArrayList<>()).add(Barter.key(id, Items.madeCondition(it)) + "*" + amount);   // 162 (a)
            String paid = p.getUniqueId() + "|" + place;
            if (!store.paid.contains(paid) && pl.roster != null) {
                store.paid.add(paid);
                pl.roster.award(p, Rules.checkXp(Math.min(t.need(), XP_CAP), false), "a theft (" + t.what() + ")");
            }
            save();
            if (body != null) { int slot = e.getRawSlot(); Bukkit.getScheduler().runTask(pl, () -> stripped(pk, slot, body)); }
            return;
        }
        e.setCancelled(true);
        String faction = pk != null ? factionOf(t.w().c().group) : o.faction;
        if (pk != null && faction.isEmpty()) { Character v = pl.npc(pk.name); if (v != null) faction = factionOf(v.group); }
        int tried = id == null ? 0 : worth(id) * amount;
        caught(p, t.w(), place, faction, pk == null ? null : pk.name, pk == null ? new Location(p.getWorld(), o.x, o.y, o.z) : null, tried,
                t.what() + ": " + Math.round(t.chance()) + " %, d100 " + d);
        Bukkit.getScheduler().runTask(pl, () -> { p.closeInventory(); caughtMenu(p); });
    }

    /** A thing's worth (Talks' value of its tier and rarity), 0 for one with none. */
    static int worth(String id) { return Talks.worth(id); }

    // ------------------------------------------------------------------ caught (19th)
    /** One caught theft: where (a chest's block or a figurant's pockets), whose, who caught him, the fine and what is paid, given back or not. */
    static final class Caught {
        String place = "", faction = "", watcher = "", pockets;
        java.util.UUID watcherId;
        Location chest;
        int fine, paid;
        boolean returned;
    }

    final Map<java.util.UUID, Caught> caught = new java.util.HashMap<>();

    /** Caught: the faction's reputation falls, the GM is told, and the thief owes back what he took there and a fine. */
    Caught caught(Player p, Watcher w, String place, String faction, String pockets, Location chest, int tried, String how) {
        Caught c = new Caught();
        c.place = place; c.faction = faction == null ? "" : faction; c.watcher = w.name(); c.watcherId = w.e().getUniqueId();
        c.pockets = pockets; c.chest = chest;
        int took = 0;
        for (String s : store.stolen.getOrDefault(p.getUniqueId() + "|" + place, List.of())) took += Barter.value(s.substring(0, s.lastIndexOf('*'))) * Integer.parseInt(s.substring(s.lastIndexOf('*') + 1));
        c.fine = FINE_BASE + 2 * (took + tried);
        c.returned = store.stolen.getOrDefault(p.getUniqueId() + "|" + place, List.of()).isEmpty();
        caught.put(p.getUniqueId(), c);
        String once = p.getUniqueId() + "|harmless:" + w.name();
        if (Feats.is(pl.character(p), "Harmless") && !store.paid.contains(once)) {   // TODO 59: the first time, each one lets it go
            store.paid.add(once);
            c.fine = 0;
            save();
            Log.send(p, Component.text(w.name() + " catches you (" + how + "), looks at you, and decides it must be a mistake: put it back and nobody was here.", NamedTextColor.YELLOW));
            return c;
        }
        String rep = c.faction.isEmpty() ? "" : " " + Reputation.change(c.faction, -REP_CAUGHT, p.getName() + " caught stealing by " + w.name(), "the game");
        Log.send(p, Component.text(w.name() + " catches you stealing (" + how + ")!" + rep, NamedTextColor.RED));
        Menus.tellGm(p.getName() + " was caught stealing by " + w.name() + " (" + how + "); asked to give it back and pay " + c.fine
                + ", or their prison, or a fight" + (c.faction.isEmpty() ? " (no faction named: no reputation lost)" : ""));
        return c;
    }

    /** The caught thief's choice: give back and pay the fine in goods, their prison (if any: the GM's), or a fight. */
    void caughtMenu(Player p) {
        Caught c = caught.get(p.getUniqueId());
        if (c == null) return;
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        lines.add(Menus.line(c.watcher + " caught you stealing. They want " + (c.returned ? "" : "what you took back and ") + "a fine of goods worth " + c.fine
                + " (paid " + c.paid + "); or their prison, if they have one; or you fight.", NamedTextColor.GOLD));
        if (!c.returned) b.add(Menus.btn("Give back what you took", "what you took from them goes back; what you no longer have adds its worth to the fine",
                x -> { Menus.say(x, giveBack(x, c)); settleOrAsk(x); }));
        for (Map.Entry<String, int[]> e : Talks.sellable(p).entrySet()) {
            int v = Talks.takenAt(e.getKey(), pl.character(p), Talks.firstCond(p, e.getKey()));   // they ask it: random people's price (20th); 162 (a): at its condition
            if (v <= 0) continue;
            b.add(Menus.btn("Pay: " + Talks.name(e.getKey()) + " (" + v + ")", "one of " + e.getValue()[2] + " you carry, toward the fine", x -> {
                double got = Talks.takeOne(x, e.getKey(), null);
                if (got >= 0) c.paid += Talks.takenAt(e.getKey(), pl.character(x), got);
                settleOrAsk(x);
            }));
        }
        b.add(Menus.btn("Go to their prison", "if they have one: the GM's call (where, how long)", x -> {
            caught.remove(x.getUniqueId());
            Menus.say(x, "You go with them. Whether they have a prison, and for how long, is the GM's.");
            Menus.tellGm(x.getName() + " chose " + c.watcher + "'s prison (if they have one: yours to say)");
        }));
        b.add(Menus.btn("Fight", c.watcher + " and his people turn hostile; the fight where you stand, they first", x -> {
            caught.remove(x.getUniqueId());
            org.bukkit.entity.Entity we = Bukkit.getEntity(c.watcherId);
            if (we != null) Npcs.setSide(we, c.watcher, Npcs.Side.HOSTILE);
            Menus.tellGm(x.getName() + " fights " + c.watcher + " over the theft");
            Menus.say(x, Npcs.fightHere(pl, x, true));
        }));
        Menus.menu(p, "Caught stealing", lines, b, x -> Menus.tellGm(x.getName() + " left the caught-stealing choice open (" + c.watcher + "): yours"));
    }

    /** Given back and paid: they let it go; else the choice again. */
    private void settleOrAsk(Player p) {
        Caught c = caught.get(p.getUniqueId());
        if (c == null) return;
        if (c.returned && c.paid >= c.fine) {
            caught.remove(p.getUniqueId());
            Menus.say(p, "They take it back and the fine (" + c.paid + "), and let it go.");
            Menus.tellGm(p.getName() + " gave back what he stole from " + c.watcher + "'s and paid " + c.paid);
            return;
        }
        caughtMenu(p);
    }

    /** What he took from the place goes back (into the chest or the pockets); what he no longer has adds twice its worth to the fine. */
    String giveBack(Player p, Caught c) {
        List<String> took = store.stolen.remove(p.getUniqueId() + "|" + c.place);
        c.returned = true;
        if (took == null || took.isEmpty()) return "You took nothing yet.";
        int back = 0, missing = 0;
        Inventory chest = c.chest != null && c.chest.getBlock().getState() instanceof Chest ch ? ch.getInventory() : null;
        for (String s : took) {
            String key = s.substring(0, s.lastIndexOf('*')), id = Barter.idOf(key);
            int n = Integer.parseInt(s.substring(s.lastIndexOf('*') + 1)), k = 0;
            for (double got; k < n && (got = Talks.takeOne(p, id, null)) >= 0; k++) {   // 162 (a): each back at its own condition; a worse one adds its want
                String back1 = Barter.key(id, got);
                if (chest != null) for (ItemStack rest : chest.addItem(Items.atCondition(Items.make(id, 1), got)).values()) p.getWorld().dropItem(c.chest, rest);
                else if (c.pockets != null) store.pockets.computeIfAbsent(c.pockets, q -> new ArrayList<>()).add(back1 + "*1");
                c.fine += 2 * Math.max(0, Barter.value(key) - Barter.value(back1));
            }
            back += k;
            if (k < n) { missing += n - k; c.fine += 2 * Barter.value(key) * (n - k); }
        }
        save();
        return back + " things given back" + (missing > 0 ? "; " + missing + " you no longer have: the fine is now " + c.fine : "") + ".";
    }

    /** A held thing or a worn piece taken off him: gone from his hand, or from his statblock and his body. */
    void stripped(Pockets pk, int slot, String body) {
        pk.body.remove(slot);
        if (!body.equals("hand")) {
            Character c = pl.npc(pk.name);
            if (c != null && c.armour.remove(body) != null) pl.saveNpc(pk.name);
        }
        if (!(pk.victim instanceof LivingEntity le) || le.getEquipment() == null) return;
        if (body.equals("hand")) le.getEquipment().setItemInMainHand(null);
        else le.getEquipment().setItem(equipSlot(body), null);
    }

    static org.bukkit.inventory.EquipmentSlot equipSlot(String slot) {
        return switch (slot) {
            case "Head" -> org.bukkit.inventory.EquipmentSlot.HEAD;
            case "Legs" -> org.bukkit.inventory.EquipmentSlot.LEGS;
            case "Feet" -> org.bukkit.inventory.EquipmentSlot.FEET;
            default -> org.bukkit.inventory.EquipmentSlot.CHEST;
        };
    }

    // ------------------------------------------------------------------ the pockets
    /** A figurant's pockets, open: the top row his pockets, the row below what he holds and wears. */
    static final class Pockets implements InventoryHolder {
        final Entity victim;
        final String name;
        Inventory inv;
        /** The second row's slots: "hand", or a worn piece's slot ("Chest" ...). */
        final Map<Integer, String> body = new LinkedHashMap<>();
        Pockets(Entity victim, String name) { this.victim = victim; this.name = name; }
        @Override public Inventory getInventory() { return inv; }
    }

    /** His pockets' things ("id*count"): drawn the first time from the "pockets" table at his level's tier, kept after. */
    List<String> pocketsOf(String name, Character c) {
        return store.pockets.computeIfAbsent(name, k -> {
            List<String> l = new ArrayList<>();
            for (ItemStack it : roll("pockets", Math.max(1, Math.min(3, 1 + c.level / 6)), null, rnd)) l.add(Items.id(it) + "*" + it.getAmount());
            return l;
        });
    }

    /** Opens his pockets to a crouching player (TODO 111). */
    String pickpocket(Player p, Entity x) {
        String nm = Items.npcName(x);
        if (nm == null || Npcs.side(x) == Npcs.Side.PARTY) return "! nobody's pockets to try";
        Character c = pl.npc(nm);
        if (c == null || c.dead) return "! nothing to take";
        if (pl.battle.inBattle(p)) return "! not in a fight";
        Pockets h = new Pockets(x, nm);
        h.inv = Bukkit.createInventory(h, 18, Component.text(nm + "'s pockets; below: held, worn"));
        int k = 0;
        for (String s : pocketsOf(nm, c)) {
            int star = s.lastIndexOf('*');
            String key = star < 0 ? s : s.substring(0, star);
            ItemStack it = Items.atCondition(Items.make(Barter.idOf(key), star < 0 ? 1 : Integer.parseInt(s.substring(star + 1))), Barter.condOf(key));   // 162 (a)
            if (it != null && k < 9) h.inv.setItem(k++, it);
        }
        body(h, x, c);
        p.openInventory(h.inv);
        if (!h.body.isEmpty()) Log.send(p, Component.text("Below his pockets: what he holds (twice as hard) and wears (almost impossible).", NamedTextColor.GRAY));
        return "";
    }

    /** The row below his pockets: what he holds in his main hand, then each piece of his statblock's armour. */
    static void body(Pockets h, Entity x, Character c) {
        int slot = 9;
        ItemStack held = x instanceof LivingEntity le && le.getEquipment() != null ? le.getEquipment().getItemInMainHand() : null;
        if (held != null && !held.getType().isAir()) { h.inv.setItem(slot, held.clone()); h.body.put(slot++, "hand"); }
        for (Map.Entry<String, Character.Worn> w : c.armour.entrySet()) {
            if (slot >= 18) break;
            h.inv.setItem(slot, Items.piece(w.getValue()));
            h.body.put(slot++, w.getKey());
        }
    }

    @EventHandler
    public void onInteract(PlayerInteractEntityEvent e) {
        if (e.getHand() != org.bukkit.inventory.EquipmentSlot.HAND || !e.getPlayer().isSneaking() || Items.npcName(e.getRightClicked()) == null) return;
        e.setCancelled(true);
        String r = pickpocket(e.getPlayer(), e.getRightClicked());
        if (!r.isEmpty()) Log.send(e.getPlayer(), Component.text(r, NamedTextColor.GRAY));
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getInventory().getHolder() instanceof Pockets h)) return;
        List<String> l = new ArrayList<>();
        ItemStack[] all = h.inv.getContents();
        for (int k = 0; k < all.length; k++) {   // his pockets, and whatever was put into the row below (still held or worn: his, not pockets)
            ItemStack it = all[k];
            if (it != null && !it.getType().isAir() && Items.id(it) != null && !h.body.containsKey(k)) l.add(Barter.key(Items.id(it), Items.madeCondition(it)) + "*" + it.getAmount());
        }
        store.pockets.put(h.name, l);
        save();
    }

    // ------------------------------------------------------------------ /chest (the GM)
    String command(Player p, String[] a) {
        String sub = a.length > 0 ? a[0].toLowerCase(Locale.ROOT) : "";
        int tier = a.length > 2 ? parse(a[2]) : 1;
        String owner = a.length > 3 ? String.join(" ", java.util.Arrays.copyOfRange(a, 3, a.length)) : "";
        return switch (sub) {
            case "own" -> a.length < 2 ? "! /chest own <camp|base|home> [tier] [owner]" : own(p.getTargetBlockExact(5), a[1].toLowerCase(Locale.ROOT), tier, owner);
            case "place" -> {
                if (a.length < 2 || !THINGS.containsKey(a[1].toLowerCase(Locale.ROOT)) || a[1].equalsIgnoreCase("pockets")) yield "! /chest place <camp|base|home> [tier] [owner]";
                Location c = place(p.getLocation(), a[1].toLowerCase(Locale.ROOT), tier, owner, null);
                yield "a " + a[1] + "'s chest at " + c.getBlockX() + " " + c.getBlockY() + " " + c.getBlockZ() + ": it fills at its first opening";
            }
            case "free" -> {
                Block b = p.getTargetBlockExact(5);
                yield b != null && store.chests.remove(key(b.getLocation())) != null ? (save0() + "the chest is nobody's now") : "! no owned chest there";
            }
            case "lock" -> lock(p.getTargetBlockExact(5), a.length > 1 ? a[1].toLowerCase(Locale.ROOT) : "");
            case "refill" -> {
                Block b = p.getTargetBlockExact(5);
                Owned o = b == null ? null : store.chests.get(key(b.getLocation()));
                if (o == null) yield "! no owned chest there";
                o.filled = false;
                save();
                yield "it fills again at its next opening";
            }
            default -> "/chest own <camp|base|home> [tier] [owner] (the chest you look at) · place <kind> [tier] [owner] · lock <wafer|cylinder|double-bit|dial|electronic|off> · free · refill; "
                    + store.chests.size() + " owned chests; crouch and click a figurant to try his pockets";
        };
    }

    /** The GM's lock on a chest: an owned one, or any other, with what lies in it. */
    String lock(Block b, String lock) {
        if (b == null || b.getType() != Material.CHEST && b.getType() != Material.TRAPPED_CHEST) return "! look at a chest (within 5 blocks)";
        Locks.Lock k = Locks.Lock.of(lock);
        if (k == null && !lock.equals("off")) return "! a lock: wafer, cylinder, double-bit, dial, electronic, or off";
        String key = key(b.getLocation());
        Owned o = store.chests.get(key);
        if (o == null) {
            if (k == null) return "! it has no lock";
            o = new Owned();
            o.world = b.getWorld().getName(); o.x = b.getX(); o.y = b.getY(); o.z = b.getZ(); o.kind = "home"; o.filled = true;
            store.chests.put(key, o);
        }
        o.lock = k == null ? "" : k.key;
        Locks.st.boxes.removeIf(x -> x.chest.equals(key));
        Locks.save();
        save();
        return k == null ? "the chest is open" : "the chest is shut by " + k.text;
    }

    private String save0() { save(); return ""; }

    private static int parse(String s) { try { return Integer.parseInt(s); } catch (NumberFormatException e) { return 1; } }
}
