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
 *   should also be just check and not a roll when skill level allows it."*): the need ({@link #need}) by the watcher's Perception,
 *   how near he is and the kilograms taken, lower from behind; at or above it the theft is sure, below it a roll at Sneak / need
 *   ({@link #chance}, the critical checks' form); no 5-95 bounds; caught, the theft fails, he turns hostile and the GM is told; no
 *   watcher, no check; a passed theft pays its need in XP once a chest or a victim ({@link Rules#checkXp}, at most {@link #XP_CAP});</li>
 *   <li><b>pickpocketing</b>: crouching, a click on a figurant opens his pockets (a few things by the "pockets" table, kept
 *   between tries) and, in the row below, what he holds and wears (18th: *"it should be possible but even harder to steal what they
 *   hold in hand and stealing clothes/armor they wear should be almost impossible (but only almost ...)"*): the held thing's need
 *   x{@value #HELD}, a worn piece's x{@value #WORN}; he is the watcher who feels it, seen or not.</li>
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
        boolean filled;
        List<String> loot = new ArrayList<>();
    }

    static final class Store {
        Map<String, Owned> chests = new LinkedHashMap<>();
        /** A figurant's pockets by his name: what is left in them ("id*count"). */
        Map<String, List<String>> pockets = new LinkedHashMap<>();
        /** The thefts that paid their XP: "thief's uuid|chest key" or "thief's uuid|pockets:name" (once a problem, 02 §3). */
        List<String> paid = new ArrayList<>();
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
            "camp", List.of(t("Raw meat", "forest", 3, 1, 3), t("Cooked meat", "", 2, 1, 2), t("Jerky", "", 2, 1, 3), t("Smoked meat", "forest", 1, 1, 2),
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
                    t("Penicillin", "urban", 1, 1, 1), t("Saline", "", 1, 1, 1),
                    t("Alcohol", "", 2, 1, 2), t("Aspirin", "urban", 1, 1, 2), t("Paracetamol", "urban", 1, 1, 1), t("Pervitin", "", 1, 1, 1),
                    t("Scrap metal", "", 2, 2, 5), t("Recast metal", "", 1, 1, 3), t("Copper", "urban", 1, 1, 2), t("Planks", "", 2, 2, 4),
                    t("Appliances", "urban", 1, 1, 2), t("Machine wreck", "wrecks", 1, 1, 1),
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
    static List<ItemStack> roll(String kind, int tier, Map<String, Double> land, Random r) {
        List<Thing> t = THINGS.get(kind);
        int[] n = STACKS.get(kind);
        List<ItemStack> l = new ArrayList<>();
        if (t == null || n == null) return l;
        List<Thing> left = new ArrayList<>(t);
        int stacks = n[0] + r.nextInt(n[1] - n[0] + 1);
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
            if (g.tierNo() != tier || g.slot().equals("ORGAN") || !g.adult()) continue;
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

    /** The need's parts [mine, EXAMPLE, after F2's steal]: a base, a point of the watcher's Perception, a block nearer than {@link #SEE}, a kg taken, from behind. */
    static final double NEED_BASE = 50, NEED_P = 10, NEED_NEAR = 6, NEED_KG = 5, NEED_BEHIND = 40;
    /** The held thing's need x, a worn piece's x (18th: "even harder", "almost impossible (but only almost ...)") [mine, EXAMPLE]. */
    static final double HELD = 2, WORN = 20;
    /** A theft's XP at most (its need may run far past any skill) [mine, EXAMPLE]. */
    static final double XP_CAP = 200;

    /**
     * The theft's need against one watcher (18th: *"a bit harder sneak check (proximity and the kg difference), so it should possibly out of
     * bounts"*): 50 + 10 a point of his Perception + 6 a block nearer than 12 + 5 a kg taken, -40 from behind; x2 held, x20 worn; no
     * upper bound (Perception 5, 6 blocks off, 1 kg, facing: 141; a pocket at arm's length ~165, from behind ~125; his weapon in hand
     * ~330; his trousers ~3 300: Sneak 100 takes them 3 % of the time).
     */
    static double need(int perception, double dist, double kg, boolean behind, Hold h) {
        double n = Math.max(0, NEED_BASE + NEED_P * perception + NEED_NEAR * Math.max(0, SEE - dist) + NEED_KG * kg - (behind ? NEED_BEHIND : 0));
        return n * (h == Hold.HAND ? HELD : h == Hold.WORN ? WORN : 1);
    }

    /** The thief's chance (%): at or above the need 100, a check with no roll; below it a roll at Sneak / need (the critical checks' form, 04c §8). */
    static double chance(double sneak, double need) { return Rules.criticalChance(sneak, need); }

    // ------------------------------------------------------------------ the chests
    static String key(String world, int x, int y, int z) { return world + ":" + x + ":" + y + ":" + z; }

    static String key(Location l) { return key(l.getWorld().getName(), l.getBlockX(), l.getBlockY(), l.getBlockZ()); }

    /** Marks a chest block as an NPC place's. */
    String own(Block b, String kind, int tier, String owner) {
        if (b == null || b.getType() != Material.CHEST && b.getType() != Material.TRAPPED_CHEST) return "! look at a chest (within 5 blocks)";
        if (!THINGS.containsKey(kind) || kind.equals("pockets")) return "! a kind: camp, base or home";
        Owned o = new Owned();
        o.world = b.getWorld().getName(); o.x = b.getX(); o.y = b.getY(); o.z = b.getZ();
        o.kind = kind; o.tier = Math.max(1, Math.min(4, tier)); o.owner = owner;
        sector(o);
        store.chests.put(key(b.getLocation()), o);
        save();
        return "the chest is " + (owner.isEmpty() ? "a " + kind + "'s" : owner + "'s (a " + kind + ")") + ", Tier " + Rules.roman(o.tier)
                + ": it fills at its first opening; taking from it while one of them sees is stealing";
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
        o.kind = kind; o.tier = Math.max(1, Math.min(4, tier)); o.owner = owner;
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
    void fill(Inventory inv, Owned o) {
        List<ItemStack> l = o.loot.isEmpty() ? roll(o.kind, o.tier, land(o), rnd) : spec(o.loot, pl.base == null ? null : pl.base.genePool.keySet(), rnd);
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
        if (!o.filled) fill(e.getInventory(), o);
        List<Watcher> ws = watchers(p, new Location(p.getWorld(), o.x + 0.5, o.y, o.z + 0.5), null);
        if (!ws.isEmpty()) p.sendMessage(Component.text("Theirs" + (o.owner.isEmpty() ? "" : " (" + o.owner + ")") + ": " + ws.get(0).name()
                + (ws.size() > 1 ? " and " + (ws.size() - 1) + " more" : "") + " can see you. Each thing you take is a Sneak check (nearer and heavier: harder).", NamedTextColor.GOLD));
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
        Watcher best = null;
        double need = -1;
        for (Watcher w : ws) {
            double n = need(w.c().attrs(false)[Rules.P], w.e().getLocation().distance(p.getLocation()), kg, behind(w.e(), p), h);
            if (n > need) { need = n; best = w; }
        }
        double sneak = pl.character(p).skill("Sneak");
        double ch = chance(sneak, need);
        String what = "Sneak " + Math.round(sneak) + " against " + Math.round(need);
        boolean sure = Rules.sure(ch);
        int d = sure ? 0 : 1 + rnd.nextInt(100);
        if (sure || d <= ch) {
            p.sendActionBar(Component.text("unseen: " + what + (sure ? "" : " (" + Math.round(ch) + " %, d100 " + d + ")"), NamedTextColor.GREEN));
            String paid = p.getUniqueId() + "|" + (pk != null ? "pockets:" + pk.name : key(o.world, o.x, o.y, o.z));
            if (!store.paid.contains(paid) && pl.roster != null) {
                store.paid.add(paid);
                save();
                pl.roster.award(p, Rules.checkXp(Math.min(need, XP_CAP), false), "a theft (" + what + ")");
            }
            if (body != null) { int slot = e.getRawSlot(); Bukkit.getScheduler().runTask(pl, () -> stripped(pk, slot, body)); }
            return;
        }
        e.setCancelled(true);
        Npcs.setSide(best.e(), best.name(), Npcs.Side.HOSTILE);
        p.sendMessage(Component.text(best.name() + " catches you stealing (" + what + ": " + Math.round(ch) + " %, d100 " + d + ")! He turns hostile.", NamedTextColor.RED));
        Menus.tellGm(p.getName() + " was caught stealing by " + best.name() + " (now hostile)");
        Bukkit.getScheduler().runTask(pl, () -> p.closeInventory());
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
            ItemStack it = Items.make(star < 0 ? s : s.substring(0, star), star < 0 ? 1 : Integer.parseInt(s.substring(star + 1)));
            if (it != null && k < 9) h.inv.setItem(k++, it);
        }
        body(h, x, c);
        p.openInventory(h.inv);
        if (!h.body.isEmpty()) p.sendMessage(Component.text("Below his pockets: what he holds (twice as hard) and wears (almost impossible).", NamedTextColor.GRAY));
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
        if (!r.isEmpty()) e.getPlayer().sendMessage(Component.text(r, NamedTextColor.GRAY));
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getInventory().getHolder() instanceof Pockets h)) return;
        List<String> l = new ArrayList<>();
        ItemStack[] all = h.inv.getContents();
        for (int k = 0; k < all.length; k++) {   // his pockets, and whatever was put into the row below (still held or worn: his, not pockets)
            ItemStack it = all[k];
            if (it != null && !it.getType().isAir() && Items.id(it) != null && !h.body.containsKey(k)) l.add(Items.id(it) + "*" + it.getAmount());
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
            case "refill" -> {
                Block b = p.getTargetBlockExact(5);
                Owned o = b == null ? null : store.chests.get(key(b.getLocation()));
                if (o == null) yield "! no owned chest there";
                o.filled = false;
                save();
                yield "it fills again at its next opening";
            }
            default -> "/chest own <camp|base|home> [tier] [owner] (the chest you look at) · place <kind> [tier] [owner] · free · refill; "
                    + store.chests.size() + " owned chests; crouch and click a figurant to try his pockets";
        };
    }

    private String save0() { save(); return ""; }

    private static int parse(String s) { try { return Integer.parseInt(s); } catch (NumberFormatException e) { return 1; } }
}
