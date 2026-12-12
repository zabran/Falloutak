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
 *   the GM ({@code /chest own}) or placed by the game (a quest's cache, {@code /chest place}); at its FIRST opening it fills from its
 *   kind's table of the item rows ({@link #roll}) or from its own list (a cache's, {@link #spec}); later it holds what is left;</li>
 *   <li><b>stealing</b>: taking from it while a figurant not of the party is near and sees the thief is a Sneak check against the
 *   best-placed watcher ({@link #chance}); caught, the theft fails, he turns hostile and the GM is told; no watcher, no check;</li>
 *   <li><b>pickpocketing</b>: crouching, a click on a figurant opens his pockets (a few things by the "pockets" table, kept
 *   between tries); each take the same check, he the watcher who feels it (from behind easier).</li>
 * </ul>
 * The tables, the counts and the check's numbers are mine [EXAMPLE], after Fallout 2's steal (the victim's Perception, the
 * item's size, facing him). The state: {@code chests.json} in the plugin's folder.
 */
final class Chests implements Listener {
    final FalloutakPlugin pl;
    private final Path file;
    private final Random rnd = new Random();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /** A chest of an NPC place: where, its kind and tier, whose, whether it was filled, a cache's own loot ("Type|tier|count" ...). */
    static final class Owned {
        String world = "", kind = "", owner = "";
        int x, y, z, tier = 1;
        boolean filled;
        List<String> loot = new ArrayList<>();
    }

    static final class Store {
        Map<String, Owned> chests = new LinkedHashMap<>();
        /** A figurant's pockets by his name: what is left in them ("id*count"). */
        Map<String, List<String>> pockets = new LinkedHashMap<>();
    }

    Store store = new Store();

    /** How far a watcher sees a theft (blocks) [mine]. */
    static final double SEE = 12;

    Chests(FalloutakPlugin pl) {
        this.pl = pl;
        this.file = pl.getDataFolder().toPath().resolve("chests.json");
        try { if (Files.exists(file)) store = GSON.fromJson(Files.readString(file), Store.class); } catch (Exception e) { pl.getLogger().warning("chests.json: " + e); }
        if (store == null) store = new Store();
    }

    void save() {
        try { Files.createDirectories(file.getParent()); Files.writeString(file, GSON.toJson(store)); } catch (Exception e) { pl.getLogger().warning("chests.json: " + e); }
    }

    // ------------------------------------------------------------------ the tables (pure)
    record Pick(String what, int weight, int min, int max) {}

    private static Pick p(String what, int weight, int min, int max) { return new Pick(what, weight, min, max); }

    /** What a place keeps: an item row's type, "rounds" or "weapon", by weight [mine, EXAMPLE]. */
    static final Map<String, List<Pick>> TABLES = Map.of(
            "camp", List.of(p("Food", 4, 1, 3), p("Water", 2, 1, 2), p("Chems", 3, 1, 2), p("Medicine", 2, 1, 2), p("Salvage", 2, 1, 3),
                    p("Fuel", 1, 1, 2), p("Explosives", 1, 1, 1), p("rounds", 3, 5, 20)),
            "base", List.of(p("Food", 4, 1, 4), p("Water", 2, 1, 3), p("Chems", 3, 1, 2), p("Medicine", 3, 1, 2), p("Salvage", 2, 1, 3),
                    p("Gear and tools", 2, 1, 1), p("Metal", 2, 1, 3), p("rounds", 3, 5, 20), p("weapon", 1, 1, 1)),
            "home", List.of(p("Food", 4, 1, 3), p("Water", 3, 1, 2), p("Textile", 2, 1, 2), p("Gear and tools", 2, 1, 1), p("Medicine", 2, 1, 1),
                    p("Seeds", 1, 1, 2), p("Chemicals", 1, 1, 1)),
            "pockets", List.of(p("Food", 3, 1, 1), p("Chems", 2, 1, 1), p("Medicine", 2, 1, 1), p("Salvage", 2, 1, 2), p("rounds", 2, 3, 10)));
    /** How many stacks a place keeps, at least and at most [mine, EXAMPLE]. */
    static final Map<String, int[]> STACKS = Map.of("camp", new int[] {3, 5}, "base", new int[] {4, 7}, "home", new int[] {2, 4}, "pockets", new int[] {1, 3});

    /** A place's things at its tier, drawn from its kind's table. */
    static List<ItemStack> roll(String kind, int tier, Random r) {
        List<Pick> t = TABLES.get(kind);
        int[] n = STACKS.get(kind);
        List<ItemStack> l = new ArrayList<>();
        if (t == null || n == null) return l;
        int total = 0;
        for (Pick x : t) total += x.weight();
        int stacks = n[0] + r.nextInt(n[1] - n[0] + 1);
        for (int k = 0; k < stacks; k++) {
            int w = r.nextInt(total);
            Pick pick = t.get(0);
            for (Pick x : t) { if (w < x.weight()) { pick = x; break; } w -= x.weight(); }
            ItemStack it = draw(pick.what(), tier, pick.min() + r.nextInt(pick.max() - pick.min() + 1), r);
            if (it != null) l.add(it);
        }
        return l;
    }

    /** One stack: rounds of a calibre, a worn weapon, or a thing of the type's row at the tier (a named one, else the row's own). */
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
        Production.ItemType ty = Production.TYPES.get(what);
        if (ty == null) return null;
        List<Production.Named> named = new ArrayList<>();
        for (Production.Named x : ty.items) if (x.tier == tier && x.rarity == 1) named.add(x);
        String name = named.isEmpty() ? Base.genericName(what, tier, 1) : named.get(r.nextInt(named.size())).name;
        return Items.make(Items.storeId(what, tier, 1, name), count);
    }

    /** A cache's own list: "Type|tier|count" (a thing of that row), "made:Design name|count", "rounds:tier|count". */
    static List<ItemStack> spec(List<String> specs, Random r) {
        List<ItemStack> l = new ArrayList<>();
        for (String s : specs) {
            String[] k = s.split("\\|");
            ItemStack it;
            if (s.startsWith("made:")) {
                String name = k[0].substring(5);
                Production.Design d = Production.DESIGNS.values().stream().filter(x -> x.name.equals(name) && !x.armour()).findFirst().orElse(null);
                it = d == null ? null : Items.made(d, k.length > 1 ? Integer.parseInt(k[1]) : 1, 100);
            } else if (s.startsWith("rounds:")) it = draw("rounds", Integer.parseInt(k[0].substring(7)), k.length > 1 ? Integer.parseInt(k[1]) : 10, r);
            else it = draw(k[0], Integer.parseInt(k[1]), k.length > 2 ? Integer.parseInt(k[2]) : 1, r);
            if (it != null) l.add(it);
        }
        return l;
    }

    /** The thief's chance (%): Sneak, +20 from behind, −5 a point of the watcher's Perception, −2 a kg taken; 5 to 95 [mine, after F2]. */
    static int chance(double sneak, int perception, boolean behind, double kg) {
        return (int) Math.max(5, Math.min(95, Math.round(sneak + (behind ? 20 : 0) - 5 * perception - 2 * kg)));
    }

    // ------------------------------------------------------------------ the chests
    static String key(String world, int x, int y, int z) { return world + ":" + x + ":" + y + ":" + z; }

    static String key(Location l) { return key(l.getWorld().getName(), l.getBlockX(), l.getBlockY(), l.getBlockZ()); }

    /** Marks a chest block as an NPC place's. */
    String own(Block b, String kind, int tier, String owner) {
        if (b == null || b.getType() != Material.CHEST && b.getType() != Material.TRAPPED_CHEST) return "! look at a chest (within 5 blocks)";
        if (!TABLES.containsKey(kind) || kind.equals("pockets")) return "! a kind: camp, base or home";
        Owned o = new Owned();
        o.world = b.getWorld().getName(); o.x = b.getX(); o.y = b.getY(); o.z = b.getZ();
        o.kind = kind; o.tier = Math.max(1, Math.min(4, tier)); o.owner = owner;
        store.chests.put(key(b.getLocation()), o);
        save();
        return "the chest is " + (owner.isEmpty() ? "a " + kind + "'s" : owner + "'s (a " + kind + ")") + ", Tier " + Rules.roman(o.tier)
                + ": it fills at its first opening; taking from it while one of them sees is stealing";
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
        if (loot != null) o.loot.addAll(loot);
        store.chests.put(key(c), o);
        save();
        return c;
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
        List<ItemStack> l = o.loot.isEmpty() ? roll(o.kind, o.tier, rnd) : spec(o.loot, rnd);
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
                + (ws.size() > 1 ? " and " + (ws.size() - 1) + " more" : "") + " can see you. Each thing you take is a Sneak check.", NamedTextColor.GOLD));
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
        Watcher best = ws.get(0);
        for (Watcher w : ws) if (w.c().attrs(false)[Rules.P] > best.c().attrs(false)[Rules.P]) best = w;
        if (pk != null) for (Watcher w : ws) if (w.e() == pk.victim) best = w;   // the victim feels his own pocket
        int amount = e.getAction().name().equals("PICKUP_HALF") ? (it.getAmount() + 1) / 2 : e.getAction().name().startsWith("PICKUP_ONE") || e.getAction().name().startsWith("DROP_ONE") ? 1 : it.getAmount();
        double kg = Items.kg(Items.id(it)) * amount;
        int ch = chance(pl.character(p).skill("Sneak"), best.c().attrs(false)[Rules.P], behind(best.e(), p), kg);
        int d = 1 + rnd.nextInt(100);
        if (d <= ch) { p.sendActionBar(Component.text("unseen: Sneak " + ch + " %, d100 " + d, NamedTextColor.GREEN)); return; }
        e.setCancelled(true);
        Npcs.setSide(best.e(), best.name(), Npcs.Side.HOSTILE);
        p.sendMessage(Component.text(best.name() + " catches you stealing (Sneak " + ch + " %, d100 " + d + ")! He turns hostile.", NamedTextColor.RED));
        Menus.tellGm(p.getName() + " was caught stealing by " + best.name() + " (now hostile)");
        Bukkit.getScheduler().runTask(pl, () -> p.closeInventory());
    }

    // ------------------------------------------------------------------ the pockets
    /** A figurant's pockets, open. */
    static final class Pockets implements InventoryHolder {
        final Entity victim;
        final String name;
        Inventory inv;
        Pockets(Entity victim, String name) { this.victim = victim; this.name = name; }
        @Override public Inventory getInventory() { return inv; }
    }

    /** His pockets' things ("id*count"): drawn the first time from the "pockets" table at his level's tier, kept after. */
    List<String> pocketsOf(String name, Character c) {
        return store.pockets.computeIfAbsent(name, k -> {
            List<String> l = new ArrayList<>();
            for (ItemStack it : roll("pockets", Math.max(1, Math.min(3, 1 + c.level / 6)), rnd)) l.add(Items.id(it) + "*" + it.getAmount());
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
        h.inv = Bukkit.createInventory(h, 9, Component.text(nm + "'s pockets"));
        for (String s : pocketsOf(nm, c)) {
            int star = s.lastIndexOf('*');
            ItemStack it = Items.make(star < 0 ? s : s.substring(0, star), star < 0 ? 1 : Integer.parseInt(s.substring(star + 1)));
            if (it != null) h.inv.addItem(it);
        }
        p.openInventory(h.inv);
        return "";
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
        for (ItemStack it : h.inv.getContents()) if (it != null && !it.getType().isAir() && Items.id(it) != null) l.add(Items.id(it) + "*" + it.getAmount());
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
                if (a.length < 2 || !TABLES.containsKey(a[1].toLowerCase(Locale.ROOT)) || a[1].equalsIgnoreCase("pockets")) yield "! /chest place <camp|base|home> [tier] [owner]";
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
