package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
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

import java.util.ArrayList;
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
 *   alive ({@link #FROG}) and its fumes go on. One frog a meeting: caught or not, the rest slip into the water.</li>
 *   <li><b>Its sweat as Dream</b> (RULED 12-04 (2): Chems IV R1, *"production should not be high"*): a frog carried gives a dose a
 *   week ({@link #SWEAT_HOURS}), its skin holding one dose at most [EXAMPLE]; taken by a button ({@link #takeSweat}). A dose swallowed
 *   is the Dream (no mask keeps it out); its darts ({@link #DART}: one dose loads three) make a figure flee (the fear).</li>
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

    /** The chem (Chems IV R1 by `fallout_catalogue.py`'s CHEM_TIER), its item, its darts' design. */
    static final String CHEM = "Dream", DOSE = "chem:" + CHEM, DART = "Dream darts";
    /** A frog carried sweats a dose in this many game hours (a week); its skin holds one dose at most [EXAMPLE]. */
    static final double SWEAT_HOURS = 168;
    /** What the dose does, for its item and its button. */
    static final String TEXT = "the Dream for " + (int) HOURS + " h: " + (int) FEAR + " to every check, confusion, left and right swapped "
            + "(swallowed: no mask keeps it out)";

    /** He breathes the fumes: the Dream for {@link #HOURS} from now (one slot: refreshed, never stacked). False when shielded. */
    static boolean breathe(Character c) {
        if (c == null || c.dead || c.shielded(FUMES)) return false;
        dream(c, "a dream frog's fumes");
        return true;
    }

    private static void dream(Character c, String from) {
        Map<String, Double> o = new LinkedHashMap<>();
        for (Rules.Skill s : Rules.SKILLS) o.put("skill:" + s.name(), FEAR);
        c.add(new Character.Effect("The Dream (" + from + "): " + (int) FEAR + " to every check, confusion, left and right swapped",
                "dream", SLOT, false, new int[7], o, HOURS, null, 100));
    }

    /** A dose of Dream swallowed ({@link Character#dose}): the Dream, whatever he wears. */
    static String swallow(Character c) {
        if (c == null || c.dead) return "";
        if (c.other("mind_free") > 0) return "it does nothing: nobody holds this mind.";   // the graced one's
        dream(c, "a dose of Dream");
        return "the Dream for " + (int) HOURS + " h: " + (int) FEAR + " to every check, confusion, left and right swapped.";
    }

    // ------------------------------------------------------------------ the sweat
    /** The sweat gathers on the frogs he carries (game time): a dose a frog each {@link #SWEAT_HOURS}, one a frog at most. */
    static void sweat(Character c, int frogs) {
        double now = c.now();
        if (c.frogSweatAt >= 0 && now > c.frogSweatAt) c.frogSweat += Math.max(0, frogs) * (now - c.frogSweatAt) / SWEAT_HOURS;
        c.frogSweat = Math.min(c.frogSweat, Math.max(0, frogs));   // a frog's skin holds one dose; let go, its sweat goes with it
        c.frogSweatAt = now;
    }

    /** Whole doses ready on his frogs now. */
    static int ready(Character c, int frogs) {
        sweat(c, frogs);
        return (int) Math.floor(c.frogSweat + 1e-9);
    }

    /** He scrapes the sweat off his frogs: the whole doses as Dream; the rest stays on their skin. */
    static String takeSweat(FalloutakPlugin pl, Player p) {
        Character c = pl.character(p);
        int frogs = Items.carried(p).getOrDefault(FROG, 0);
        if (frogs <= 0) return "! you carry no dream frog";
        int n = ready(c, frogs);
        if (n < 1) {
            double h = (1 - c.frogSweat) * SWEAT_HOURS / frogs;
            return "! not a dose yet on " + (frogs == 1 ? "your frog" : "your " + frogs + " frogs") + ": about " + Math.round(Math.ceil(h)) + " h more";
        }
        c.frogSweat -= n;
        Items.give(p, DOSE, n);
        pl.save(p.getUniqueId());
        return "You scrape the sweat off " + (frogs == 1 ? "your frog" : "your " + frogs + " frogs") + ": " + n + " × Dream (Chems IV).";
    }

    /** The Actions menu's button while he carries dream frogs. */
    static List<Ui.Btn> actions(FalloutakPlugin pl, Player p) {
        int frogs = Items.carried(p).getOrDefault(FROG, 0);
        List<Ui.Btn> b = new ArrayList<>();
        if (frogs <= 0) return b;
        int n = ready(pl.character(p), frogs);
        b.add(btn("Your dream frogs (" + frogs + "): " + (n > 0 ? n + " × Dream ready" : "their sweat"),
                "a frog carried sweats a dose of Dream a week; its fumes reach you unless a mask keeps them out", x -> page(pl, x)));
        return b;
    }

    static void page(FalloutakPlugin pl, Player p) {
        Character c = pl.character(p);
        int frogs = Items.carried(p).getOrDefault(FROG, 0);
        int n = ready(c, frogs);
        List<Component> lines = new ArrayList<>();
        lines.add(Menus.line("You carry " + frogs + " dream frog" + (frogs == 1 ? "" : "s") + ": " + n + " dose" + (n == 1 ? "" : "s")
                + " of Dream on their skin.", NamedTextColor.WHITE));
        lines.add(Menus.line("A frog sweats a dose a week and holds one at most; " + TEXT + ".", NamedTextColor.GRAY));
        List<Ui.Btn> b = new ArrayList<>();
        b.add(btn("Take their sweat", "the whole doses as Dream (Chems IV): a trade good, darts (" + DART + ": one dose loads three)",
                x -> { say(x, takeSweat(pl, x)); Menus.actions(x); }));
        b.add(btn("Let one go", "it hops off; its sweat goes with it", x -> { say(x, letGo(pl, x)); Menus.actions(x); }));
        Menus.menu(p, "Your dream frogs", lines, b, Menus::actions);
    }

    static String letGo(FalloutakPlugin pl, Player p) {
        if (!Items.take(p, FROG)) return "! you carry no dream frog";
        Character c = pl.character(p);
        sweat(c, Items.carried(p).getOrDefault(FROG, 0));
        pl.save(p.getUniqueId());
        return "Your dream frog hops off.";
    }

    // ------------------------------------------------------------------ the darts
    /** A Dream dart's dose got into a figure (through its armour; no machine): the fear, it runs. True when it took. */
    static boolean dart(Battle.Target t, String load, StringBuilder log) {
        if (t == null || t.dead || t.machine || load == null || !load.endsWith("|" + DART)) return false;
        boolean was = t.flees;
        t.flees = true;
        log.append(was ? " The Dream: it runs on, from what is not there." : " The Dream gets in: " + (t.melee ? "it sees" : "he sees")
                + " what is not there and RUNS.");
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
        int frogs = carried.getOrDefault(FROG, 0);
        sweat(c, frogs);
        if (frogs > 0) breathe(c);
        Battle.Fight f = pl.battle.fightOf(p);
        if (f != null && !f.over && !f.spores.isEmpty()) {   // TODO 77: the puffballs' spores
            Spores.draw(f);
            if (Spores.near(f, p.getLocation()) && !c.dead && !c.shielded(FUMES)) dream(c, "a puffball's spores");
        }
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
                + "or a held breath keeps them out); one a meeting: caught or not, the rest slip into the water", x -> { say(x, katch(pl, x, m)); Travel.menu(pl, x); }));
    }

    static String katch(FalloutakPlugin pl, Player p, Travel.Met m) {
        Character c = pl.character(p);
        boolean dreams = breathe(c);
        long surv = Math.round(c.skill("Survival"));
        String air = dreams ? "their fumes reach you: the Dream (" + (int) FEAR + " to every check, confusion, left and right swapped). "
                : "their fumes are kept out (your mask, air bottle or held breath). ";
        Travel.scene.remove(m);   // RULED 12-04 (2): "The frogs should be also hard to get": one a meeting at most
        if (surv < CATCH_NEED) {
            pl.save(p.getUniqueId());
            return air + "Survival " + surv + " < " + CATCH_NEED + ": they slip into the water.";
        }
        sweat(c, Items.carried(p).getOrDefault(FROG, 0));
        Items.give(p, FROG, 1);
        pl.save(p.getUniqueId());
        return air + "Survival " + surv + " ≥ " + CATCH_NEED + ": you have a dream frog, alive (the rest slip into the water); its fumes go "
                + "on while you carry it, its sweat a dose of Dream a week.";
    }
}
