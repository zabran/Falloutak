package cz.lollywood.falloutak;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.entity.Pose;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.util.RayTraceResult;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * THE GM IN AN NPC'S BODY (Marek 12-04 (11): *"could you add some system where GM can exchange body with NPC, to make it clear who is
 * talking (to be able to add a bit of a body language into the game as GM)?"*): the GM takes over the figure he looks at (a gang's
 * guard, a figurant, a raider standing); while he holds it:
 * <ul>
 *   <li>the other players do not see him, only the figure: it stands where he stands and looks where he looks, every tick (its body
 *   and head), crouches when he crouches, swings its arm when he swings his;</li>
 *   <li>what he says in chat is the figure's, under its name;</li>
 *   <li>he leaves it (the GM menu again, or he goes off line) and is himself again where he stood before; the figure stays where he
 *   left it.</li>
 * </ul>
 */
final class Possess implements Listener {
    /** How far he can take over a figure he looks at, blocks. */
    static final double REACH = 40;

    record Held(UUID npc, String name, Location was) {}

    /** The GM's UUID → the figure he holds. */
    static final Map<UUID, Held> byGm = new HashMap<>();

    final FalloutakPlugin pl;

    Possess(FalloutakPlugin pl) { this.pl = pl; }

    static boolean held(UUID npc) {
        if (npc == null) return false;
        for (Held h : byGm.values()) if (h.npc().equals(npc)) return true;
        return false;
    }

    static Held of(Player gm) { return byGm.get(gm.getUniqueId()); }

    /** A figure's name: its custom name, else its kind. */
    static String nameOf(Entity e) {
        Component n = e.customName();
        return n != null ? PlainTextComponentSerializer.plainText().serialize(n) : e.getName();
    }

    /** The figure he looks at within {@value #REACH} blocks, or null. */
    static LivingEntity lookedAt(Player gm) {
        RayTraceResult r = gm.getWorld().rayTrace(gm.getEyeLocation(), gm.getEyeLocation().getDirection(), REACH, org.bukkit.FluidCollisionMode.NEVER,
                true, 0.3, e -> e instanceof LivingEntity && !(e instanceof Player));
        return r != null && r.getHitEntity() instanceof LivingEntity le ? le : null;
    }

    /** He takes the figure over: hidden from the others, standing in its place. */
    String take(Player gm, LivingEntity npc) {
        if (byGm.containsKey(gm.getUniqueId())) return "! you hold " + byGm.get(gm.getUniqueId()).name() + ": leave it first";
        if (held(npc.getUniqueId())) return "! another GM holds it";
        Held h = new Held(npc.getUniqueId(), nameOf(npc), gm.getLocation().clone());
        byGm.put(gm.getUniqueId(), h);
        if (npc instanceof Mob m) Battle.cosmetic(() -> m.setAI(false));
        for (Player q : Bukkit.getOnlinePlayers()) if (!q.equals(gm)) q.hidePlayer(pl, gm);
        Location at = npc.getLocation().clone();
        gm.teleport(at);
        Menus.tellGm("possess: " + gm.getName() + " plays " + h.name());
        return "You are " + h.name() + " now: it goes where you go, looks where you look, crouches and swings with you; what you say is its. "
                + "Leave it: the GM menu.";
    }

    /** He leaves the figure: seen again, back where he stood. */
    String leave(Player gm) {
        Held h = byGm.remove(gm.getUniqueId());
        if (h == null) return "! you hold no figure";
        for (Player q : Bukkit.getOnlinePlayers()) if (!q.equals(gm)) q.showPlayer(pl, gm);
        Entity e = Bukkit.getEntity(h.npc());
        if (e instanceof LivingEntity le) Battle.cosmetic(() -> le.setPose(Pose.STANDING, false));
        gm.teleport(h.was());
        return "You leave " + h.name() + "; it stays where you left it.";
    }

    /** Each tick: every held figure where its GM is, looking where he looks, crouching with him. */
    void tick() {
        for (Map.Entry<UUID, Held> en : byGm.entrySet()) {
            Player gm = Bukkit.getPlayer(en.getKey());
            Entity e = Bukkit.getEntity(en.getValue().npc());
            if (gm == null || e == null || e.isDead()) continue;
            follow(gm, e);
        }
    }

    static void follow(Player gm, Entity e) {
        Location l = gm.getLocation();
        e.teleport(l);
        Battle.cosmetic(() -> e.setRotation(l.getYaw(), l.getPitch()));
        if (e instanceof LivingEntity le) {
            Battle.cosmetic(() -> le.setBodyYaw(l.getYaw()));
            Pose want = gm.isSneaking() ? Pose.SNEAKING : Pose.STANDING;
            if (le.getPose() != want) Battle.cosmetic(() -> le.setPose(want, true));
        }
    }

    @EventHandler
    public void onSwing(PlayerAnimationEvent e) {
        Held h = of(e.getPlayer());
        if (h != null && Bukkit.getEntity(h.npc()) instanceof LivingEntity le) Battle.cosmetic(le::swingMainHand);
    }

    /** What he says is the figure's. */
    @EventHandler(priority = EventPriority.LOW)
    public void onChat(AsyncChatEvent e) {
        Held h = of(e.getPlayer());
        if (h == null) return;
        String said = PlainTextComponentSerializer.plainText().serialize(e.message());
        e.setCancelled(true);
        Component line = Component.text("<" + h.name() + "> " + said, NamedTextColor.GOLD);
        Bukkit.getScheduler().runTask(pl, () -> { for (Player q : Bukkit.getOnlinePlayers()) q.sendMessage(line); });
    }

    /** A player who comes on line does not see a GM in a body. */
    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        for (UUID g : byGm.keySet()) { Player gm = Bukkit.getPlayer(g); if (gm != null && !gm.equals(e.getPlayer())) e.getPlayer().hidePlayer(pl, gm); }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) { if (byGm.containsKey(e.getPlayer().getUniqueId())) leave(e.getPlayer()); }
}
