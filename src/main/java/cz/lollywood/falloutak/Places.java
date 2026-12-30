package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.line;
import static cz.lollywood.falloutak.Menus.say;

/**
 * TODO 74, THE JUMPS BETWEEN THE MAP LEVELS (`09` §1, RULED 11-21 and 11-30: *"Going to the map edge should get you to world map"*): a local map (a 1:1 world:
 * {@link WorldMap.Unique}, Jihlava) and the world map the party's banner walks on ({@link MapView}).
 * <ul>
 * <li><b>In:</b> the banner arrives, and the whole party stands in the place's streets where it came (at home before the shelter's steps); or a click on the place
 * from above, or the Travel page's button.</li>
 * <li><b>Out:</b> the local map's edge asks, then the party is over its banner; a march begun from inside lifts it there too, so they see their way.</li>
 * <li><b>On the road</b> ({@link #road}, saved) they stay above the map, one party however far they fly apart; a fight takes them down to its battle map and back.</li>
 * <li><b>A roof and a cellar</b> ({@link #shelter}; TODO 23, Marek 11-28: *"any inside should be more iolated"*): what stands over a man on a local map, for his air
 * ({@link Weather#air}) and his feet.</li>
 * </ul>
 * A server without the worlds plays as before: everybody stays where he stands.
 */
final class Places implements Listener {
    /** The blocks from the edge that ask; how far a refusal steps back; how far round the point a street is looked for; how far a click from above reaches. */
    static final int EDGE = 4, BACK = 6, STREET = 32, REACH = 200;
    /** A click on the map means a place no farther than this from it, km [mine]. */
    static final double CLICK_KM = 1;
    /** Whoever is over the world map because the party is on the road, not only looking. */
    static final Set<UUID> road = new LinkedHashSet<>();
    private static final Map<UUID, Long> asked = new HashMap<>();
    private final FalloutakPlugin pl;

    Places(FalloutakPlugin pl) { this.pl = pl; }

    // ------------------------------------------------------------------ where
    /** The local map this world is, null for any other world. */
    static WorldMap.Unique of(World w) {
        if (w != null && Travel.map != null) for (WorldMap.Unique u : Travel.map.uniques) if (u.world().equals(w.getName())) return u;
        return null;
    }

    /** The local map the party's banner stands on, null in the open land. */
    static WorldMap.Unique under() { return Travel.map == null || Double.isNaN(Travel.pi) ? null : under(Travel.pi, Travel.pj); }

    static WorldMap.Unique under(double i, double j) {
        for (WorldMap.Unique u : Travel.map.uniques) if (u.x(i, j) >= 0 && u.x(i, j) <= u.size() && u.z(i, j) >= 0 && u.z(i, j) <= u.size()) return u;
        return null;
    }

    /** The sector (i, j) of a block of a local map: the export's fit the other way round. */
    static double[] sector(WorldMap.Unique u, double x, double z) {
        double a = x - u.x0(), b = z - u.z0(), det = u.xi() * u.zj() - u.xj() * u.zi();
        return new double[]{(a * u.zj() - u.xj() * b) / det, (u.xi() * b - a * u.zi()) / det};
    }

    private static int top(World w, int x, int z) { return Battle.orElse(() -> w.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING_NO_LEAVES), () -> w.getHighestBlockYAt(x, z)); }

    /** The lowest open ground round a point: a street or a yard, never a roof. */
    static Location street(World w, double x, double z, int size) {
        int bx = 0, bz = 0, by = Integer.MAX_VALUE;
        for (int r = 0; r <= STREET; r += 4) for (int dx = -r; dx <= r; dx += 4) for (int dz = -r; dz <= r; dz += 4) {
            if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
            int cx = (int) Math.max(EDGE + BACK, Math.min(size - EDGE - BACK, x + dx)), cz = (int) Math.max(EDGE + BACK, Math.min(size - EDGE - BACK, z + dz)), y = top(w, cx, cz);
            Block on = w.getBlockAt(cx, y, cz);
            if (y <= w.getMinHeight() || !on.getType().isSolid()) continue;
            if (y < by) { by = y; bx = cx; bz = cz; }
        }
        return by == Integer.MAX_VALUE ? Maps.arrival(w) : new Location(w, bx + 0.5, by + 1, bz + 0.5);
    }

    // ------------------------------------------------------------------ in
    /** Is the banner at the base's own town. */
    static boolean home() {
        WorldMap.Place h = Crews.home();
        return h != null && !Double.isNaN(Travel.pi) && Travel.map.km(Travel.pi, Travel.pj, h.i() + 0.5, h.j() + 0.5) <= Vehicles.NEAR_KM;
    }

    /** He walked through the local map the banner stands on: it stands where he does. */
    static void follow(Player p) {
        WorldMap.Unique u = of(p.getWorld());
        if (u == null || under() != u || !Travel.scene.isEmpty()) return;
        double[] at = sector(u, Math.max(0, Math.min(u.size(), p.getX())), Math.max(0, Math.min(u.size(), p.getZ())));
        Travel.pi = at[0]; Travel.pj = at[1];
    }

    /** The party into the place its banner stands on; "" when there is no local map here, or this server has not its world. */
    static String enter(FalloutakPlugin pl, Player p) {
        WorldMap.Unique u = under();
        World w = u == null ? null : Maps.world(u.world());
        if (w == null) return "";
        Location at = home() ? Maps.arrival(w) : street(w, u.x(Travel.pi, Travel.pj), u.z(Travel.pi, Travel.pj), u.size());
        int n = 0;
        for (Player q : Travel.party(p)) {
            if (pl.battle.inBattle(q)) continue;
            boolean was = road.remove(q.getUniqueId());
            MapView.land(q);
            if (w.equals(q.getWorld())) continue;
            q.teleport(at);
            if (!q.equals(p)) say(q, entered(u));
            n++;
        }
        Travel.save();
        return n == 0 ? "" : entered(u);
    }

    private static String entered(WorldMap.Unique u) { return (home() ? "Home: before the shelter's steps in " : "You walk into ") + u.name() + ". Its edge leads back to the world map."; }

    // ------------------------------------------------------------------ out
    static boolean edge(WorldMap.Unique u, double x, double z) { return x < EDGE || z < EDGE || x > u.size() - EDGE || z > u.size() - EDGE; }

    /** A march begins: whoever stands in a local map goes up over the banner, to see the way. */
    static void lift(FalloutakPlugin pl, List<Player> ps) {
        for (Player q : ps) {
            if (road.contains(q.getUniqueId()) || of(q.getWorld()) == null && !MapView.viewing(q)) continue;
            if (!MapView.look(pl, q).startsWith("!")) road.add(q.getUniqueId());
        }
    }

    /** The party out over the edge of a local map: its banner stands where he walked out. */
    static String out(FalloutakPlugin pl, Player p) {
        WorldMap.Unique u = of(p.getWorld());
        if (u == null) return "! you are on no local map";
        if (under() != u) return "! the party's banner is away (" + Travel.where() + "): wait for it here";
        double[] at = sector(u, Math.max(0, Math.min(u.size(), p.getX())), Math.max(0, Math.min(u.size(), p.getZ())));
        List<Player> ps = Travel.party(p);
        double wi = Travel.pi, wj = Travel.pj;
        Travel.pi = at[0]; Travel.pj = at[1];
        lift(pl, ps);
        if (!road.contains(p.getUniqueId())) { Travel.pi = wi; Travel.pj = wj; return "! the world map's world is not on this server: set out from the Travel page"; }
        Travel.save();
        return "Out of " + u.name() + ", over the world map: click a place to go there, or " + u.name() + " to go back in.";
    }

    static void ask(FalloutakPlugin pl, Player p, WorldMap.Unique u) {
        List<Ui.Btn> b = new ArrayList<>();
        b.add(btn("Out to the world map", "you and the players within " + (int) Travel.PARTY_BLOCKS + " blocks; from there you set out", x -> { String r = out(pl, x); say(x, r); if (!r.startsWith("!")) Travel.menu(pl, x); }));
        b.add(btn("Stay in " + u.name(), "a few steps back", x -> x.teleport(back(u, x.getLocation()))));
        Menus.menu(p, "The edge of " + u.name(), List.of(line("The place ends here. Beyond it lies the world map.", NamedTextColor.WHITE)), b, null);
    }

    private static Location back(WorldMap.Unique u, Location l) {
        double x = Math.max(EDGE + BACK, Math.min(u.size() - EDGE - BACK, l.getX())), z = Math.max(EDGE + BACK, Math.min(u.size() - EDGE - BACK, l.getZ()));
        return new Location(l.getWorld(), x, top(l.getWorld(), (int) Math.floor(x), (int) Math.floor(z)) + 1, z, l.getYaw(), l.getPitch());
    }

    // ------------------------------------------------------------------ the events
    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        Location a = e.getFrom(), b = e.getTo();
        if (b == null || a.getBlockX() == b.getBlockX() && a.getBlockZ() == b.getBlockZ()) return;
        WorldMap.Unique u = of(b.getWorld());
        Player p = e.getPlayer();
        if (u == null || !edge(u, b.getX(), b.getZ()) || pl.battle.inBattle(p) || p.isFlying()) return;
        long now = System.currentTimeMillis();
        if (now - asked.getOrDefault(p.getUniqueId(), 0L) < 5000) return;
        asked.put(p.getUniqueId(), now);
        ask(pl, p, u);
    }

    /** A click from above the world map: the place under the banner takes them in, another place offers the way. Nothing on the map can be broken or used. */
    @EventHandler
    public void onClick(PlayerInteractEvent e) {
        Player p = e.getPlayer();
        if (e.getAction() == Action.PHYSICAL || !MapView.viewing(p) || !p.getWorld().getName().equals(MapView.WORLD)) return;
        e.setCancelled(true);
        boolean right = e.getAction() == Action.RIGHT_CLICK_AIR || e.getAction() == Action.RIGHT_CLICK_BLOCK;
        if (e.getHand() == org.bukkit.inventory.EquipmentSlot.OFF_HAND || right && Items.id(e.getItem()) != null) return;   // the Pip-Boy in his hand opens his actions
        Block b = Battle.orElse(() -> p.getTargetBlockExact(REACH), () -> null);
        if (b != null) clicked(pl, p, b.getZ() / 16.0 - Travel.map.by0, b.getX() / 16.0 - Travel.map.bx0);
    }

    static void clicked(FalloutakPlugin pl, Player p, double i, double j) {
        WorldMap.Unique here = under();
        if (here != null && under(i, j) == here) { String r = enter(pl, p); if (!r.isEmpty()) { say(p, r); return; } }
        WorldMap.Place at = null;
        double best = CLICK_KM;
        for (WorldMap.Place q : Travel.map.places) { double d = Travel.map.km(i, j, q.i() + 0.5, q.j() + 0.5); if (d <= best) { best = d; at = q; } }
        if (at == null) return;
        WorldMap.Place to = at;
        double d = Travel.map.km(Travel.pi, Travel.pj, to.i() + 0.5, to.j() + 0.5);
        if (d < 0.5) { Travel.menu(pl, p); return; }
        List<Ui.Btn> bs = List.of(btn(String.format(Locale.ROOT, "To %s (%.1f km)", to.name(), d), "set out: a roll every 4 hours; at most 8 hours a day",
                x -> { say(x, Travel.go(pl, x, to.name(), false, pl.rnd)); Travel.menu(pl, x); }), btn("The Travel page", "everything else", x -> Travel.menu(pl, x)));
        Menus.menu(p, to.name(), List.of(line(String.format(Locale.ROOT, "%.1f km from your banner.", d), NamedTextColor.WHITE)), bs, null);
    }

    /** Whoever left the game on the road comes back over the banner. */
    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (road.contains(p.getUniqueId())) Bukkit.getScheduler().runTaskLater(pl, () -> { if (p.isOnline() && road.contains(p.getUniqueId())) say(p, MapView.look(pl, p)); }, 10L);
    }

    // ------------------------------------------------------------------ a roof and a cellar
    static final int OPEN = 0, ROOF = 1, CELLAR = 2;

    /** What is over him on a local map: the open sky, a roof, or the ground itself (he stands under the street's level round him). */
    static int shelter(Player p) {
        World w = p.getWorld();
        if (of(w) == null) return OPEN;
        Location l = p.getEyeLocation();
        int x = l.getBlockX(), y = l.getBlockY(), z = l.getBlockZ(), t = top(w, x, z);
        if (t <= y) return OPEN;
        for (int d = 0; d < 8; d++) t = Math.min(t, top(w, x + (int) Math.round(16 * Math.cos(d * Math.PI / 4)), z + (int) Math.round(16 * Math.sin(d * Math.PI / 4))));
        return y <= t ? CELLAR : ROOF;
    }

    static String shelterText(int s) { return s == ROOF ? "under a roof" : s == CELLAR ? "below the ground" : ""; }
}
