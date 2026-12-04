package cz.lollywood.falloutak;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.say;

/**
 * TODO 77, the Pirates' escapees: the dream frog sweats the Pirates' hallucinogen (round 7; `OPEN.md` 63, RULED 12-04 (1), Marek,
 * verbatim: *"I would make the hallucinogen also work in gasseous form - it evaporates and thus work around the frog without touch. In
 * this form, it should also make the frog hard to get - also the fear effect should also work as MC confusion and switch left and
 * right. The effect should also continue while the frog is in inventory."*).
 * <ul>
 *   <li><b>The fumes</b>: within a statblock's {@code fumes} blocks of a live frog in a fight, or with one carried, whoever breathes
 *   them unshielded ({@link Character#shielded}: a gas mask with a gas filter, an air bottle, a held breath) DREAMS for
 *   {@link #HOURS} after the last breath [EXAMPLE].</li>
 *   <li><b>The Dream</b>: the echo anomaly's fear (−10 to every check, its sounds to him alone; `09c`), Minecraft's confusion (nausea)
 *   and left and right swapped (a step to the side goes to the other side, {@link #mirror}).</li>
 *   <li><b>Hard to get</b>: a frog met in peace on the world map is caught by Survival against {@link #CATCH_NEED} (a check, no roll),
 *   made while breathing its fumes, so the fear's −10 counts unless shielded; failed, it slips into the water. Caught, it is carried
 *   alive ({@link #FROG}) and its fumes go on.</li>
 * </ul>
 */
final class Dream implements Listener {
    private final FalloutakPlugin pl;

    Dream(FalloutakPlugin pl) { this.pl = pl; }

    static final String KIND = "creature:dreamfrog", SLOT = "dream", FROG = "live:Dream frog";
    /** The Dream lasts this long after the last breath (game hours) [EXAMPLE]; the fear's checks; the catch's Survival [EXAMPLE]. */
    static final double HOURS = 1, FEAR = -10;
    static final int CATCH_NEED = 30;
    /** The fumes as a gas for the masks' rule: any gas filter holds them (no Oxygen, Poison or P of their own). */
    static final Rules.Gas FUMES = new Rules.Gas("dream fumes", "round a dream frog", 0, 0, 0, 0, 0, 0, 0, false, false, 0, false, false,
            "the Dream: the echo's fear, confusion, left and right swapped");

    static boolean frogs(Travel.Met m) { return m != null && m.e.kind().key().equals(KIND); }

    static boolean dreaming(Character c) { return c != null && c.inSlot(SLOT) != null; }

    /** He breathes the fumes: the Dream for {@link #HOURS} from now (one slot: refreshed, never stacked). False when shielded. */
    static boolean breathe(Character c) {
        if (c == null || c.dead || c.shielded(FUMES)) return false;
        Map<String, Double> o = new LinkedHashMap<>();
        for (Rules.Skill s : Rules.SKILLS) o.put("skill:" + s.name(), FEAR);
        c.add(new Character.Effect("The Dream (a dream frog's fumes): " + (int) FEAR + " to every check, confusion, left and right swapped",
                "dream", SLOT, false, new int[7], o, HOURS, null, 100));
        return true;
    }

    /**
     * Left and right swapped: the step's part to his side (by his facing) goes to the other side; forward and back stay. Minecraft's
     * yaw 0 faces south (+Z), his right hand then west (−X).
     */
    static Location mirror(Location from, Location to) {
        double yaw = Math.toRadians(to.getYaw());
        double rx = -Math.cos(yaw), rz = -Math.sin(yaw);   // his right
        double dx = to.getX() - from.getX(), dz = to.getZ() - from.getZ();
        double side = dx * rx + dz * rz;
        Location m = to.clone();
        m.setX(to.getX() - 2 * side * rx);
        m.setZ(to.getZ() - 2 * side * rz);
        return m;
    }

    /** A step's mirror lands where he can stand (feet and head free), else he stays. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (!dreaming(pl.characters.get(e.getPlayer().getUniqueId()))) return;
        Location from = e.getFrom(), to = e.getTo();
        if (Math.abs(to.getX() - from.getX()) < 1e-6 && Math.abs(to.getZ() - from.getZ()) < 1e-6) return;   // turning or jumping only
        Location m = mirror(from, to);
        if (!m.getBlock().isPassable() || !m.clone().add(0, 1, 0).getBlock().isPassable()) { e.setCancelled(true); return; }
        e.setTo(m);
    }

    /** Each second (the HUD's tick): a live frog's fumes in his fight, a carried frog's; then the Dream's world part while it lasts. */
    void second(Player p, Character c, Map<String, Integer> carried) {
        if (carried.getOrDefault(FROG, 0) > 0) breathe(c);
        Battle.Fight f = pl.battle.fightOf(p);
        if (f != null && !f.over)
            for (Map.Entry<UUID, Battle.Target> t : f.targets.entrySet()) {
                Battle.Target x = t.getValue();
                if (x.fumes <= 0 || x.dead || x.escaped) continue;
                Entity en = Bukkit.getEntity(t.getKey());
                if (en != null && en.getWorld() == p.getWorld() && en.getLocation().distance(p.getLocation()) <= x.fumes) breathe(c);
            }
        if (!dreaming(c)) return;
        Battle.cosmetic(() -> p.addPotionEffect(new PotionEffect(PotionEffectType.NAUSEA, 100, 0, false, false)));
        pl.anomalies.echo(p, c);
    }

    // ------------------------------------------------------------------ the world map
    /** The world map's button at dream frogs met in peace. */
    static void buttons(FalloutakPlugin pl, Player p, Travel.Met m, List<Ui.Btn> b) {
        b.add(btn("Dream frogs: catch one", "Survival " + CATCH_NEED + ", made in their fumes (the Dream's −10 unless a gas mask, an air bottle "
                + "or a held breath keeps them out); failed, they slip into the water", x -> { say(x, katch(pl, x, m)); Travel.menu(pl, x); }));
    }

    static String katch(FalloutakPlugin pl, Player p, Travel.Met m) {
        Character c = pl.character(p);
        boolean dreams = breathe(c);
        long surv = Math.round(c.skill("Survival"));
        String air = dreams ? "their fumes reach you: the Dream (" + (int) FEAR + " to every check, confusion, left and right swapped). "
                : "your mask keeps their fumes out. ";
        if (surv < CATCH_NEED) {
            Travel.scene.remove(m);
            pl.save(p.getUniqueId());
            return air + "Survival " + surv + " < " + CATCH_NEED + ": they slip into the water.";
        }
        Items.give(p, FROG, 1);
        pl.save(p.getUniqueId());
        return air + "Survival " + surv + " ≥ " + CATCH_NEED + ": you have a dream frog, alive; its fumes go on while you carry it.";
    }
}
