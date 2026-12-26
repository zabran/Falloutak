package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * THE PLAYERS' OWN DRONES in a fight (TODO 28, RULED 11-30, OPEN 46 and 49-54, `05d-MACHINES` §2). A drone item on the belt (hotbar
 * keys 3-6) is its controller (Marek: *"the player controlling the dron will have the controller for each dron in the inventory as
 * abstraction for real controller. Clicking it right will make him control the dron."*): right click LAUNCHES it ({@value #LAUNCH_AP}
 * AP: a figure of the party's side, its kind's statblock, its attacks by his Pilot); again he FLIES it (*"your perspective switches to
 * that of the drone (your body replaced with NPC looking like you). They you can just move like in MC, using the same system. Also,
 * doing so, you should use the dron AP instead of yours."*): his eyes are the drone's and his body a stand-in; he moves it as he walks,
 * on the drone's own AP; his clicks are its attacks (its gun, the FPV's dive, the bomber's drop); the hotbar's last slot takes him back
 * and his turn goes on: taking it costs {@value #TAKE_AP} of his AP (*"at least more than 4"*), none with Drone Jockey (*"the dron uses
 * his own AP, unrelated to yours"*). The home-built's link (*"only for T2"*) and the kite's line hold it near his body. Its battery runs
 * by the rounds it is up; after the fight it goes back into his gear at its condition and battery, or is gone (spent, wrecked).
 * [the AP, the dive's reach mine, EXAMPLE]
 */
final class PlayerDrones {
    /** Launching it from the belt; taking it (you fly it) [mine, EXAMPLE; Marek: *"more than 4"*]. */
    static final int LAUNCH_AP = 2, TAKE_AP = 5;
    /** A round it is up takes 6 s of its battery (the battle's round). */
    static final double ROUND_MIN = 0.1;
    /** The FPV dives on one within this many blocks of it [mine, EXAMPLE]. */
    static final double DIVE_REACH = 2.0;
    /** How far he can aim from the drone. */
    static final double SIGHT = 100;
    /** TODO 28 (05d §2: *"a Power III cell from the pack recharges it (2 AP)"*): the swap in a fight, within this reach of it
     *  [the reach mine, EXAMPLE]. */
    static final int SWAP_AP = 2;
    static final double SWAP_REACH = 3;
    /** TODO 28 (05d §2, OPEN 54: *"agreed with the idea"*): the wheeled robot loads a knocked-out comrade beside it (2 AP), two at most
     *  (the table's *"two wounded"*) [the AP and the reach mine, EXAMPLE]. */
    static final int LOAD_AP = 2, CARRIES = 2;
    static final double LOAD_REACH = 2.5;

    /** The one that carries the wounded: the wheeled combat robot's statblock (the table's). */
    static boolean carrier(Battle.Target t) { return t != null && "drone-wheeled".equals(t.foe); }

    /** OPEN 55 (Marek 11-30: *"just add the ammunition, it should be assembled just like the others."*): the tracked robot's mortar
     *  fires his own bombs of this calibre. */
    static final String BOMBS = "60 mm mortar bombs";

    final Battle b;

    PlayerDrones(Battle b) { this.b = b; }

    /** A drone design's flight from an item id, or null (not a drone). */
    static Production.Drone drone(String iid) {
        Production.Design d = Items.made(iid);
        return d == null || d.drone == null || !d.category.equals("Drones") ? null : d.drone;
    }

    /** The cell its battery takes: a Power III, a fusion one's a Power IV (05d §2). */
    static int cellTier(Production.Drone spec) { return spec != null && spec.fusion ? 4 : 3; }

    /** A power cell of this tier (a store thing of type Power). */
    static boolean isCell(String iid, int tier) {
        String[] th = Items.thing(iid);
        return th != null && th[0].equals("Power") && th[1].equals(String.valueOf(tier));
    }

    /**
     * Outside a fight, a right click on a drone in his hand: a cell from his pack swapped in, the battery full (05d §2: *"a Power III
     * cell from the pack recharges it"*; a fusion one a Power IV). What happened, or why not.
     */
    static String recharge(Player p, int slot) {
        ItemStack it = p.getInventory().getItem(slot);
        Production.Design d = it == null ? null : Items.made(Items.id(it));
        if (d == null || d.drone == null) return null;
        Production.Drone spec = d.drone;
        if (spec.minutes <= 0) return "your " + d.name + " needs no battery: the wind keeps it up";
        double now = Items.charge(it, spec);
        if (now >= spec.minutes - 1e-9) return "your " + d.name + " is full (" + Items.chargeText(now, spec) + ")";
        int tier = cellTier(spec);
        if (Battle.removeIds(p, id -> isCell(id, tier), 1) <= 0) return "no Power " + Rules.roman(tier) + " cell in your pack to swap into your " + d.name;
        ItemStack full = Items.drone(d, Items.madeCondition(it), spec.minutes);
        if (it.getAmount() > 1) {   // one of a stack: the rest stays as it was
            it.setAmount(it.getAmount() - 1);
            p.getInventory().setItem(slot, it);
            for (ItemStack rest : p.getInventory().addItem(full).values()) p.getWorld().dropItem(p.getLocation(), rest);
        } else p.getInventory().setItem(slot, full);
        return "a Power " + Rules.roman(tier) + " cell from your pack swapped into your " + d.name + ": " + Items.chargeText(spec.minutes, spec);
    }

    /** Its AP a block: its AP ÷ its blocks a turn (the FPV its 9 AP for 30 blocks, the tracked 7 for 8). */
    static double perBlock(int ap, int move) { return move <= 0 ? ap : (double) ap / move; }

    /**
     * His flight: the drone he flies, where his body stands (and his stance there), his hotbar and his AP to give back, its AP a block,
     * whether it flies (a block up or down counts then), the stand-in, his own flying before, the gun's mode.
     */
    static final class Flight {
        final UUID drone;
        final Location body;
        final int stance, ownAp;
        final ItemStack[] hotbar;
        final double perBlock;
        final boolean flies;
        UUID standIn;
        boolean allowed, wasFlying;
        int mode;

        Flight(UUID drone, Location body, int stance, int ownAp, ItemStack[] hotbar, double perBlock, boolean flies) {
            this.drone = drone; this.body = body; this.stance = stance; this.ownAp = ownAp; this.hotbar = hotbar; this.perBlock = perBlock; this.flies = flies;
        }

        /** The AP of flying (driving) from {@code a} to {@code c}: its blocks, up and down too when it flies, × its AP a block. */
        double cost(Location a, Location c) {
            int n = Math.abs(a.getBlockX() - c.getBlockX()) + Math.abs(a.getBlockZ() - c.getBlockZ()) + (flies ? Math.abs(a.getBlockY() - c.getBlockY()) : 0);
            return n * perBlock;
        }
    }

    // ------------------------------------------------------------------ baggage or the company (Marek 11-30: *"if the dron is in player
    // inventory, it has its full weight. Not possible with the large ones."* · 11-30: *"Dron will otherwise will either be part of baggage,
    // or NPC going with the company (if they have power for that)."*)
    /** A controller's weight in the pack: the company's drone leaves only this in it [mine, EXAMPLE]. */
    static final double CONTROLLER_KG = 0.5;

    /** It goes with the company (a figure beside the party; in his inventory only its controller): a ground robot (too heavy to carry),
     *  or one on a fusion cell or with a mind of its own (the power to keep up); else it is baggage at its own mass [the split mine]. */
    static boolean company(Production.Design d) {
        if (d == null || d.drone == null) return false;
        Arena.Foe foe = Arena.FOES.get(d.drone.foe);
        boolean flies = foe != null && foe.drone() != null && foe.drone().flying();
        return !flies || d.drone.fusion || d.drone.thinks;
    }

    /** What a drone item weighs in his inventory: its statblock's mass as baggage, its controller's with the company. */
    static double carryKg(Production.Design d) {
        if (company(d)) return CONTROLLER_KG;
        Arena.Foe foe = Arena.FOES.get(d.drone.foe);
        return foe == null ? 1 : foe.massKg();
    }

    /** The drone item's line: baggage at its mass, or the company's (this its controller). */
    static String carryText(Production.Design d) {
        if (d == null || d.drone == null) return "";
        if (company(d)) return "\ngoes with the company: in your pack only its controller (" + Txt.f(CONTROLLER_KG) + " kg); in a fight it is up beside you"
                + "\non your belt, right click flies it";
        return "\nbaggage, " + Txt.f(carryKg(d)) + " kg: on your belt, right click launches it in a fight (" + LAUNCH_AP + " AP), again flies it"
                + (d.drone.minutes > 0 ? "\nits battery flat: right click it in your hand swaps in a Power " + Rules.roman(cellTier(d.drone))
                + " cell from your pack; in a fight, beside it, its controller does (" + SWAP_AP + " AP)" : "");
    }

    // ------------------------------------------------------------------ the belt: launch it, or fly it
    /** A right click on a drone on his belt: up (its item names its figure) = he flies it, else it is launched. */
    String use(Player p, Battle.State s, Character c, int slot) {
        ItemStack it = p.getInventory().getItem(slot);
        Production.Design d = Items.made(Items.id(it));
        Battle.Fight f = s.fight;
        if (d == null || d.drone == null || f == null) { b.show(p, s, c, null); return null; }
        UUID up = Items.up(it);
        Battle.Target t = up == null ? null : f.targets.get(up);
        if (t == null) return launch(p, s, c, it, d);
        Jammer.sweep(b, f);   // the links now
        if (t.stopped && !t.dead && !t.linkLost && t.own != null && t.own.minutes > 0 && t.charge <= 1e-9) return swap(p, s, c, up, t, d);   // its battery flat
        if (t.dead || t.stopped) {
            String m = "your " + d.name + (t.dead ? (t.linkLost ? " fell when its link was cut" : " is gone") : " is down (its battery is flat)");
            b.show(p, s, c, m);
            return m;
        }
        if (t.linkLost) {   // a jammer near it: it hovers until the jammer is off or out of reach
            String m = "your " + d.name + " has lost its link (a jammer within " + Jammer.RANGE + " blocks): it " + (t.flying() ? "hovers" : "stops")
                    + " where it is until the jammer is off or out of reach";
            b.show(p, s, c, m);
            return m;
        }
        return take(p, s, c, up, t, d);
    }

    private String launch(Player p, Battle.State s, Character c, ItemStack it, Production.Design d) {
        Production.Drone spec = d.drone;
        if (Arena.FOES.get(spec.foe) == null) { b.show(p, s, c, "no statblock for " + d.name); return null; }
        if (spec.minutes > 0 && Items.charge(it, spec) <= 0) {
            String m = "your " + d.name + "'s " + (spec.fusion ? "fusion cell" : "battery") + " is flat (outside the fight a right click on it in your hand swaps in a Power "
                    + Rules.roman(cellTier(spec)) + " cell from your pack)";
            b.show(p, s, c, m);
            return m;
        }
        if (Jammer.radio(spec) && Jammer.jammedAt(Jammer.on(b, s.fight), p.getLocation())) {   // TODO 28: it would not keep its link
            String m = "a jammer within " + Jammer.RANGE + " blocks: your " + d.name + " would not keep its link";
            b.show(p, s, c, m);
            return m;
        }
        if (!b.pay(p, s, c, LAUNCH_AP, "launching your " + d.name)) return null;
        StringBuilder more = new StringBuilder();
        raise(p, s, c, it, d, p.getLocation().clone(), more);
        String m = "Your " + d.name + " is up (" + LAUNCH_AP + " AP)." + more + " Right click it again to fly it ("
                + (c.hasPerk("Drone Jockey") ? "Drone Jockey: none of your AP" : TAKE_AP + " of your AP") + ").";
        p.sendMessage(Component.text(m, NamedTextColor.GREEN));
        for (Player q : b.players(s.fight)) if (!q.equals(p)) q.sendMessage(Component.text(p.getName() + " launches " + d.name + ".", NamedTextColor.GREEN));
        b.show(p, s, c, "your " + d.name + " is up");
        return m;
    }

    /**
     * The fight's start with his own gear: each drone going with the company that he carries the controller of is up beside him (no AP:
     * it came along), its controller tagged with it; a flat one stays down.
     */
    void deploy(Player p, Battle.State s, Character c) {
        var inv = p.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {   // one controller a drone: a stack of them split into singles first
            ItemStack it = inv.getItem(i);
            if (it == null || it.getAmount() <= 1 || !company(Items.made(Items.id(it)))) continue;
            while (it.getAmount() > 1) {
                int free = inv.firstEmpty();
                if (free < 0) break;
                ItemStack one = it.clone();
                one.setAmount(1);
                inv.setItem(free, one);
                it.setAmount(it.getAmount() - 1);
            }
            inv.setItem(i, it);
        }
        int k = 0;
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack it = inv.getItem(i);
            Production.Design d = Items.made(Items.id(it));
            if (!company(d) || Items.up(it) != null || Arena.FOES.get(d.drone.foe) == null) continue;
            if (d.drone.minutes > 0 && Items.charge(it, d.drone) <= 0) {
                p.sendMessage(Component.text("Your " + d.name + "'s cell is flat: it stays down.", NamedTextColor.GRAY));
                continue;
            }
            StringBuilder more = new StringBuilder();
            raise(p, s, c, it, d, beside(p, k++), more);
            inv.setItem(i, it);
            p.sendMessage(Component.text("Your " + d.name + " came along: it is up beside you." + more + " Its controller on your belt, right click flies it.", NamedTextColor.GREEN));
        }
    }

    /** A spot beside him for the n-th drone of the company: two blocks to either side, then behind, where it can stand [mine]. */
    static Location beside(Player p, int n) {
        Location me = p.getLocation();
        Vector fwd = me.getDirection().setY(0);
        if (fwd.lengthSquared() < 1e-9) fwd = new Vector(0, 0, 1);
        fwd.normalize();
        Vector right = new Vector(-fwd.getZ(), 0, fwd.getX());
        Vector[] ways = {right.clone().multiply(2), right.clone().multiply(-2), fwd.clone().multiply(-2), right.clone().multiply(3), right.clone().multiply(-3)};
        for (int j = 0; j < ways.length; j++) {
            Location at = me.clone().add(ways[(n + j) % ways.length]);
            org.bukkit.block.Block f = at.getBlock();
            if (f.isPassable() && f.getRelative(0, 1, 0).isPassable() && f.getRelative(0, -1, 0).getType().isSolid())
                return at.getBlock().getLocation().add(0.5, 0, 0.5).setDirection(fwd);
        }
        return me.clone();
    }

    /** Its figure on the field, on the party's side, its attacks by his Pilot, its gun loaded with his rounds, the bomber his grenades. */
    private Battle.Target raise(Player p, Battle.State s, Character c, ItemStack it, Production.Design d, Location at, StringBuilder more) {
        Battle.Fight f = s.fight;
        Production.Drone spec = d.drone;
        Arena.Foe foe = Arena.FOES.get(spec.foe);
        World w = p.getWorld();
        Vector look = p.getLocation().getDirection().setY(0);
        if (look.lengthSquared() > 1e-9) at.setDirection(look);
        String name = p.getName() + "'s " + d.name;
        LivingEntity e = Arena.spawn(w, foe, at, name);   // a flyer rises to its hover height
        int skill = (int) Math.round(c.skill("Pilot"));
        if (Programs.alone(spec)) skill = Programs.aim(spec, foe, skill);   // it thinks for itself or runs a program: its own aim, or his when better [mine]
        Battle.Target t = Arena.target(foe, name, b.rnd, skill);
        t.owner = p.getUniqueId();
        t.item = Items.id(it);
        t.own = spec;
        t.charge = Items.charge(it, spec);
        t.ally = true;
        t.paid = true;   // the party's own: no kill XP for it
        t.byParty = false;
        t.group = Npcs.group(Npcs.Side.PARTY);
        t.field = f.field;
        t.hp = (int) Math.max(1, Math.round(t.hpMax * Items.madeCondition(it) / 100.0));
        Battle.Weapon first = foe.weapons().isEmpty() ? null : Battle.GEAR.get(foe.weapons().get(0));
        if (first != null && !first.melee()) {   // his design is one drone: its statblock's first gun, never a draw among them [mine]
            t.gun = first;
            t.melee = false;
            t.shooter = true;
            t.weaponName = first.name;
            t.gunHealth = first.maxHealth;
        }
        if (!t.melee && t.gun != null) {
            int n = load(s, t);
            more.append(" Its ").append(t.gun.name).append(": ").append(n).append(" round(s) from your gear.");
        }
        if (spec.load > 0) {   // the bomber's grenades: his own frag grenades, as many as it carries
            int n = Math.min(spec.load, s.quick.getOrDefault("grenade", 0));
            s.quick.merge("grenade", -n, Integer::sum);
            t.bombs = n;
            b.requick(p, s, "grenade");
            more.append(" It carries ").append(n).append(" of your grenades (at most ").append(spec.load).append(").");
        }
        int[] mo = foe.drone() == null ? null : foe.drone().mortar();
        if (mo != null) {   // OPEN 55: the tracked robot's mortar, his own 60 mm bombs
            int n = loadBombs(s, t, mo[2]);
            more.append(" Its mortar: ").append(n).append(" of your 60 mm bombs (at most ").append(mo[2]).append(").");
        }
        f.dummies.add(e.getUniqueId());
        f.targets.put(e.getUniqueId(), t);
        s.launched.put(e.getUniqueId(), t.item);
        Items.up(it, e.getUniqueId());
        b.label(e, t);
        Sfx.at(at, "robot.hurt");
        return t;
    }

    /** Its gun loaded from his own rounds of its calibre (the demo: a full magazine); the load named for the rounds it fires. */
    static int load(Battle.State s, Battle.Target t) {
        Battle.Weapon w = t.gun;
        t.reserve = 0;
        if (!s.own) { t.ammo = w.magazine; return t.ammo; }
        String key = s.reserve.getOrDefault(w.ammoKind, 0) > 0 ? w.ammoKind : null;
        int most = 0;
        if (key == null) for (Map.Entry<String, Integer> e : s.reserve.entrySet())
            if (e.getKey().startsWith(w.ammoKind + "|") && e.getValue() > most) { most = e.getValue(); key = e.getKey(); }
        int per = Battle.drawOf(w), have = key == null ? 0 : s.reserve.getOrDefault(key, 0), n = Math.min(w.magazine, have / per);
        if (key != null && n > 0) s.reserve.put(key, have - n * per);
        t.ammo = n;
        t.loadKey = key;
        return n;
    }

    /** Its mortar loaded with his own 60 mm bombs, as many as it holds (the demo: full); the load named for the bombs it fires. */
    static int loadBombs(Battle.State s, Battle.Target t, int most) {
        t.mortarKey = null;
        if (!s.own) { t.mortar = most; return most; }
        String key = null;
        int have = 0;
        for (Map.Entry<String, Integer> e : s.reserve.entrySet())
            if (e.getKey().startsWith(BOMBS + "|") && e.getValue() > have) { have = e.getValue(); key = e.getKey(); }
        int n = Math.min(most, have);
        if (key != null && n > 0) s.reserve.put(key, have - n);
        t.mortar = n;
        t.mortarKey = key;
        return n;
    }

    // ------------------------------------------------------------------ flying it
    private String take(Player p, Battle.State s, Character c, UUID up, Battle.Target t, Production.Design d) {
        Battle.Fight f = s.fight;
        Entity e = b.pl.getServer().getEntity(up);
        if (!(e instanceof LivingEntity le) || le.isDead()) { b.show(p, s, c, "your " + d.name + " is gone"); return null; }
        int cost = c.hasPerk("Drone Jockey") ? 0 : TAKE_AP;
        if (t.apRound != f.round) { t.ap = Rules.ap(t.a); t.apRound = f.round; }
        if (t.ap <= 0) { b.show(p, s, c, "your " + d.name + " has no AP left this round"); return null; }
        if (s.ap < cost) { Sfx.to(p, "ap.lacking"); b.show(p, s, c, "not enough AP to fly your " + d.name + " (" + cost + ")"); return null; }
        s.ap -= cost;
        var inv = p.getInventory();
        ItemStack[] hotbar = new ItemStack[9];
        for (int i = 0; i < 9; i++) { ItemStack x = inv.getItem(i); hotbar[i] = x == null ? null : x.clone(); }
        Flight fl = new Flight(up, p.getLocation().clone(), s.stance(), s.ap, hotbar, perBlock(Rules.ap(t.a), t.drone == null ? 10 : t.drone.move()), t.flying());
        fl.allowed = Battle.orElse(p::getAllowFlight, () -> false);
        fl.wasFlying = Battle.orElse(p::isFlying, () -> false);
        fl.standIn = standIn(p, fl.body);
        s.flight = fl;
        Location at = le.getLocation().clone();
        at.setYaw(fl.body.getYaw());
        at.setPitch(fl.body.getPitch());
        p.teleport(at);
        if (fl.flies) { Battle.cosmetic(() -> p.setAllowFlight(true)); Battle.cosmetic(() -> p.setFlying(true)); }
        Battle.cosmetic(() -> p.setInvisible(true));   // the others see the drone, not him in the air
        bar(p, s, t, d);
        s.ap = s.apAtAnchor = t.ap;
        s.legs.clear();
        s.legs.add(new Battle.Leg(0, at.toBlockLocation()));
        String m = "You fly your " + d.name + (cost > 0 ? " (" + cost + " of your AP)" : " (Drone Jockey: none of your AP)") + ": its own " + t.ap
                + " AP, " + Txt.f(Math.round(fl.perBlock * 100) / 100.0) + " AP a block" + (fl.flies ? " (fly up and down as in creative)" : "")
                + (t.own != null && t.own.link > 0 ? ", within " + t.own.link + " blocks of you" : "") + "; the last hotbar slot takes you back.";
        p.sendMessage(Component.text(m, NamedTextColor.GREEN));
        b.show(p, s, c, "flying your " + d.name);
        return m;
    }

    /** The drone's hotbar while he flies it: its attack (its gun in a mode, the dive, the drop, or nothing), and the way back. */
    private void bar(Player p, Battle.State s, Battle.Target t, Production.Design d) {
        var inv = p.getInventory();
        for (int i = 0; i < 9; i++) inv.setItem(i, null);
        Flight fl = s.flight;
        if (!t.melee && t.gun != null) {
            Battle.Mode m = t.gun.modes.get(Math.floorMod(fl.mode, t.gun.modes.size()));
            inv.setItem(0, b.tagged(Material.IRON_HORSE_ARMOR, "dronegun", d.name + ": " + t.gun.name + " · " + m.name(),
                    m.ap() + " AP of the drone's · Pilot " + t.skill + " · " + t.ammo + " round(s)", "left click at an enemy: fire · right click: next mode"));
        } else if (t.attack.equals("dive")) {
            inv.setItem(0, b.tagged(Material.FIRE_CHARGE, "dronedive", d.name + ": dive", "left click at an enemy within " + Txt.f(DIVE_REACH)
                    + " blocks: it dives and bursts (" + t.minDmg + "-" + t.maxDmg + "), spent · Pilot " + t.skill, "all the AP it has left"));
        } else if (t.attack.equals("drop")) {
            inv.setItem(0, b.tagged(Material.FIRE_CHARGE, "dronedrop", d.name + ": drop a grenade (" + t.bombs + " left)", t.attackAp
                    + " AP of the drone's · fly straight over an enemy, then left click at it · Pilot " + t.skill));
        } else inv.setItem(0, b.tagged(Material.SPYGLASS, "dronewatch", d.name + ": it watches", "no weapon: you see what it sees"));
        if (t.drone != null && t.drone.mortar() != null) inv.setItem(1, b.tagged(Material.FIREWORK_STAR, "dronemortar", d.name + ": mortar (" + t.mortar + " bomb(s))",
                Raiders.MORTAR_AP + " AP of the robot's · Pilot " + t.skill + " · " + Drones.MORTAR_RANGE + " blocks",
                "left click at an enemy you see: fire · right click: the nearest one your spotters see (over any cover)"));
        if (carrier(t)) inv.setItem(1, b.tagged(Material.MINECART, "droneload", d.name + ": load a comrade (" + t.carried.size() + " of " + CARRIES + ")",
                LOAD_AP + " AP: one knocked out within " + Txt.f(LOAD_REACH) + " blocks of it", "drive off the map at its edge: they get away"));
        inv.setItem(8, b.tagged(Material.RECOVERY_COMPASS, "droneback", "Back to your body", "any click: the drone stays where it is, your turn goes on"));
        inv.setHeldItemSlot(0);
    }

    /** His body while he flies: a figure that looks like him where he stood (Marek: *"your body replaced with NPC looking like you"*). */
    private UUID standIn(Player p, Location body) {
        try {
            org.bukkit.entity.Mannequin m = body.getWorld().spawn(body, org.bukkit.entity.Mannequin.class, x -> {
                x.setProfile(io.papermc.paper.datacomponent.item.ResolvableProfile.resolvableProfile(p.getPlayerProfile()));
                x.setImmovable(true);
                x.setInvulnerable(true);
                x.customName(Component.text(p.getName() + " (flying a drone)", NamedTextColor.GREEN));
                x.setCustomNameVisible(true);
                for (EquipmentSlot es : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET})
                    x.getEquipment().setItem(es, p.getInventory().getItem(es));
            });
            return m.getUniqueId();
        } catch (RuntimeException | LinkageError ex) {   // the mock server has no mannequin: the stand-in is only the look
            return null;
        }
    }

    /** Why he cannot fly (drive) it to {@code to}, or null: its link from his body, the map's edge. */
    String beyond(Player p, Battle.State s, Location to) {
        Flight fl = s.flight;
        Battle.Target t = s.fight == null ? null : s.fight.targets.get(fl.drone);
        if (t == null) return null;
        if (t.own != null && t.own.link > 0 && to.distance(fl.body) > t.own.link)
            return (t.own.minutes <= 0 ? "its line reaches " : "its link reaches ") + t.own.link + " blocks from you";
        if (Jammer.jammable(t) && Jammer.jammedAt(Jammer.on(b, s.fight), to)) return "a jammer within " + Jammer.RANGE + " blocks would cut its link there";
        if (s.fight.field != null && Battle.atEdge(s.fight.field, to) && t.carried.isEmpty()) return "the map's edge";   // with the wounded: off the map
        return null;
    }

    /** The drone where he is now (it flies with his eyes); what the party's spotters see from there. */
    void follow(Player p, Battle.State s, Location to) {
        Entity e = b.pl.getServer().getEntity(s.flight.drone);
        if (e != null) e.teleport(to.clone());
        Battle.Target t = s.fight == null ? null : s.fight.targets.get(s.flight.drone);
        if (t != null && !t.carried.isEmpty()) {   // the wounded ride with it; at the map's edge they get away
            for (UUID u : t.carried) { Player q = b.pl.getServer().getPlayer(u); if (q != null) q.teleport(to.clone().add(0, 1, 0)); }
            if (s.fight.field != null && Battle.atEdge(s.fight.field, to.toBlockLocation())) { away(p, s, e, t); return; }
        }
        if (s.fight != null) spot(s.fight);
    }

    /**
     * The tracked robot's mortar (05d §2: the table's 60 mm, 20-45; OPEN 55): at an enemy he aims at, or (a right click) the nearest one
     * his side's spotters see, over any cover, within {@link Drones#MORTAR_RANGE}; his Pilot at that distance with the spotted bonus; a miss
     * lands 1 to distance / 2 off; one of his bombs, its load's damage modifier; the party's doing.
     */
    private void mortar(Player p, Battle.State s, Character c, LivingEntity le, Battle.Target t, Production.Design d, boolean bySpotters) {
        Battle.Fight f = s.fight;
        if (t.mortar <= 0) { b.show(p, s, c, "no bombs left in its mortar"); return; }
        LivingEntity ol = null;
        if (bySpotters) {
            double best = Double.MAX_VALUE;
            for (UUID u : f.spotted) {
                Battle.Target o = f.targets.get(u);
                if (o == null || o.dead || !(b.pl.getServer().getEntity(u) instanceof LivingEntity x) || !x.getWorld().equals(le.getWorld())) continue;
                double dd = x.getLocation().distance(le.getLocation());
                if (dd <= Drones.MORTAR_RANGE && dd < best) { best = dd; ol = x; }
            }
            if (ol == null) { b.show(p, s, c, "your spotters see none of them within " + Drones.MORTAR_RANGE + " blocks"); return; }
        } else if ((ol = aimed(p, s, le)) == null) { b.show(p, s, c, "aim at an enemy (a right click: the nearest one your spotters see)"); return; }
        Battle.Target o = f.targets.get(ol.getUniqueId());
        int dist = (int) Math.max(1, Math.round(le.getLocation().distance(ol.getLocation())));
        if (dist > Drones.MORTAR_RANGE) { b.show(p, s, c, "beyond its mortar's " + Drones.MORTAR_RANGE + " blocks"); return; }
        if (!b.pay(p, s, c, Raiders.MORTAR_AP, d.name + "'s mortar")) return;
        Combat.Shot sh = terms(t, ol, o, dist, Drones.MORTAR_RANGE);
        sh.spotted = f.spotted.contains(ol.getUniqueId());
        Combat.ToHit th = Combat.toHit(sh);
        Combat.Roll r = Combat.roll(th.chance(), Rules.critChance(t.a, 0), 0, t.a[Rules.L], 0, false, b.d100);
        boolean hit = r.hit() && !r.critFail() || Feats.breaks(c);
        t.mortar--;
        if (s.own && t.mortarKey != null) s.used.merge(t.mortarKey, 1, Integer::sum);   // taken from his gear after the fight
        double mod = bombMod(t.mortarKey);
        int[] m = t.drone.mortar();
        int lo = (int) Math.max(1, Math.round(m[0] * (1 + mod))), hi = (int) Math.max(lo, Math.round(m[1] * (1 + mod)));
        StringBuilder log = new StringBuilder(t.name).append(" fires its mortar at ").append(o.name).append(", ").append(dist).append(" blocks (")
                .append(Raiders.MORTAR_AP).append(" AP").append(sh.spotted ? "; spotted +" + Combat.SPOTTED : "").append("; to hit ").append(th.chance())
                .append(" %, rolled ").append(r.d100()).append(hit ? "): HIT: it bursts on " + o.name + "." : "): MISS: it bursts nearby.");
        Sfx.at(le.getLocation(), "explosion");
        b.explode(null, s, null, landing(ol, hit, Combat.grenadeScatter(dist, (x, y) -> x + b.rnd.nextInt(y - x + 1))), hit ? ol : null, 0, log, lo, hi);
        if (t.mortar == 0) log.append(" Its last bomb.");
        b.tell(f, log.toString(), NamedTextColor.GREEN);
        t.ap = s.ap;
        bar(p, s, t, d);
        b.show(p, s, c, "its mortar fired (" + Raiders.MORTAR_AP + " AP)");
        b.checkOver(p, s, c);
    }

    /** A bomb load's damage modifier (the scrap bomb's −50 %), 0 for the demo's. */
    private static double bombMod(String key) {
        if (key == null || key.indexOf('|') < 0) return 0;
        Production.Design d = Production.design(key.substring(0, key.indexOf('|')), key.substring(key.indexOf('|') + 1));
        return d == null || d.dmg == null ? 0 : d.dmg;
    }

    /** A knocked-out comrade within reach loaded onto the wheeled robot ({@value #LOAD_AP} AP of the robot's), two at most. */
    private void load(Player p, Battle.State s, Character c, LivingEntity le, Battle.Target t, Production.Design d) {
        if (t.carried.size() >= CARRIES) { b.show(p, s, c, "it carries " + CARRIES + " already"); return; }
        Player q = null;
        for (Player o : b.players(s.fight))
            if (!o.equals(p) && !t.carried.contains(o.getUniqueId()) && b.pl.character(o).unconscious() && o.getWorld().equals(le.getWorld())
                    && o.getLocation().distance(le.getLocation()) <= LOAD_REACH + Drones.HOVER) { q = o; break; }
        if (q == null) { b.show(p, s, c, "no knocked-out comrade within " + Txt.f(LOAD_REACH) + " blocks of it"); return; }
        if (!b.pay(p, s, c, LOAD_AP, "loading " + q.getName())) return;
        t.carried.add(q.getUniqueId());
        t.ap = s.ap;
        q.teleport(le.getLocation().clone().add(0, 1, 0));
        b.tell(s.fight, p.getName() + "'s " + d.name + " loads " + q.getName() + " (knocked out): drive it off the map at its edge and they get away.", NamedTextColor.GREEN);
        bar(p, s, t, d);
        b.show(p, s, c, q.getName() + " loaded (" + LOAD_AP + " AP)");
    }

    /** Off the map at its edge with the wounded: they get away, so does the robot (back in his gear after the fight); he is back in his body. */
    private void away(Player p, Battle.State s, Entity e, Battle.Target t) {
        Battle.Fight f = s.fight;
        java.util.List<String> names = new java.util.ArrayList<>();
        for (UUID u : t.carried) {
            Player q = b.pl.getServer().getPlayer(u);
            if (q == null) continue;
            names.add(q.getName());
            f.fled.add(u);
            b.pl.getServer().getScheduler().runTask(b.pl, () -> { if (b.inBattle(q) && b.state(q).fight == f) b.stop(q); });
        }
        t.carried.clear();
        t.escaped = true;
        b.tell(f, t.name + " drives off the map with " + String.join(" and ", names) + ": they get away.", NamedTextColor.YELLOW);
        back(p, s, b.pl.character(p), "it is off the map");
        if (e != null) e.remove();
    }

    // ------------------------------------------------------------------ the cell swapped in a fight, the hunter's own turn, the spotters
    /** In a fight, a right click on the controller of his drone down flat: within {@value #SWAP_REACH} blocks of it a cell from his pack
     *  swapped in ({@value #SWAP_AP} AP), it goes up again. */
    private String swap(Player p, Battle.State s, Character c, UUID up, Battle.Target t, Production.Design d) {
        Entity e = b.pl.getServer().getEntity(up);
        if (!(e instanceof LivingEntity le)) { b.show(p, s, c, "your " + d.name + " is gone"); return null; }
        int tier = cellTier(t.own);
        String m;
        double dist = le.getLocation().distance(p.getLocation());
        if (dist > SWAP_REACH + 0.5) m = "your " + d.name + " is down (its battery is flat) " + Math.round(dist) + " blocks off: go within " + Txt.f(SWAP_REACH) + " to swap in a cell";
        else {
            String cell = cell(s, tier);
            if (cell == null) m = "your " + d.name + " is down (its battery is flat): no Power " + Rules.roman(tier) + " cell left in your pack";
            else {
                if (!b.pay(p, s, c, SWAP_AP, "swapping its cell")) return null;
                s.used.merge("item:" + cell, 1, Integer::sum);   // taken from his gear after the fight
                s.reserve.merge("Power", -Battle.CELL_UNITS, Integer::sum);   // not the energy weapons' any more
                t.charge = t.own.minutes;
                t.stopped = false;
                if (t.flying()) { Battle.cosmetic(() -> le.setGravity(false)); le.teleport(le.getLocation().add(0, Drones.HOVER, 0)); }
                b.label(le, t);
                m = "A Power " + Rules.roman(tier) + " cell from your pack swapped into your " + d.name + " (" + SWAP_AP + " AP): "
                        + Items.chargeText(t.charge, t.own) + ", it is up again.";
                p.sendMessage(Component.text(m, NamedTextColor.GREEN));
            }
        }
        b.show(p, s, c, m);
        return m;
    }

    /** A whole cell of this tier in his gear not yet taken (less those swapped in; the energy weapons' draw left a whole one), or null. */
    static String cell(Battle.State s, int tier) {
        if (!s.own || s.reserve.getOrDefault("Power", 0) < Battle.CELL_UNITS) return null;
        Map<String, Integer> have = new HashMap<>();
        for (ItemStack it : s.saved) { String id = Items.id(it); if (id != null && isCell(id, tier)) have.merge(id, it.getAmount(), Integer::sum); }
        for (Map.Entry<String, Integer> e : have.entrySet()) if (e.getValue() > s.used.getOrDefault("item:" + e.getKey(), 0)) return e.getKey();
        return null;
    }

    /**
     * The thinking drone's own turn (05d §2, 11-29: *"the controller is not needed and hence they can play in their own turn"*): in
     * the enemies' turn it goes for them as an ally does, unless he flew it this round.
     */
    static boolean ownTurn(Battle.Fight f, Battle.Target t) {
        return Programs.alone(t.own) && !t.dead && !t.stopped && !t.linkLost && t.apRound != f.round;
    }

    /**
     * The party's spotters (05d §2: the kite *"spots for his side as the recon"*, a recon of his own): each enemy one of them up and
     * linked perceives glows for the party while it does; said when the set changes; all off when the fight is over.
     */
    void spot(Battle.Fight f) {
        Set<UUID> now = new HashSet<>();
        if (!f.over) for (Map.Entry<UUID, Battle.Target> en : f.targets.entrySet()) {
            Battle.Target t = en.getValue();
            if (t.owner == null || t.dead || t.stopped || t.linkLost || t.drone == null || !t.drone.spotter()) continue;
            if (!(b.pl.getServer().getEntity(en.getKey()) instanceof LivingEntity le)) continue;
            for (Map.Entry<UUID, Battle.Target> on : f.targets.entrySet()) {
                Battle.Target o = on.getValue();
                if (o.ally || o.dead || o.escaped || Battle.neutral(f, o) || now.contains(on.getKey())) continue;
                if (b.pl.getServer().getEntity(on.getKey()) instanceof LivingEntity ol && b.perceives(t, le, ol)) now.add(on.getKey());
            }
        }
        if (now.equals(f.spotted)) return;
        for (UUID u : f.spotted) if (!now.contains(u)) glow(u, false);
        for (UUID u : now) if (!f.spotted.contains(u)) glow(u, true);
        f.spotted.clear();
        f.spotted.addAll(now);
        if (!f.over) b.tell(f, now.isEmpty() ? "Your spotters see none of them now." : "Your spotters see " + now.size() + " of them: they glow for you.", NamedTextColor.GRAY);
    }

    private void glow(UUID u, boolean on) {
        Entity e = b.pl.getServer().getEntity(u);
        if (e != null) Battle.cosmetic(() -> e.setGlowing(on));
    }

    /** A click while he flies it: its attack, its gun's next mode, or back to his body. */
    void click(Player p, Battle.State s, Character c, String id, boolean left, boolean right) {
        Flight fl = s.flight;
        Battle.Fight f = s.fight;
        Battle.Target t = f == null ? null : f.targets.get(fl.drone);
        Entity e = b.pl.getServer().getEntity(fl.drone);
        if (t == null || t.dead || !(e instanceof LivingEntity le)) { back(p, s, c, "your drone is gone"); return; }
        Production.Design d = Items.made(t.item);
        switch (id) {
            case "droneback" -> back(p, s, c, null);
            case "dronegun" -> {
                if (right) { fl.mode++; bar(p, s, t, d); b.show(p, s, c, "mode: " + t.gun.modes.get(Math.floorMod(fl.mode, t.gun.modes.size())).name()); }
                else if (left) gun(p, s, c, le, t, d);
            }
            case "dronedive" -> { if (left) dive(p, s, c, le, t); }
            case "dronedrop" -> { if (left) drop(p, s, c, le, t, d); }
            case "droneload" -> load(p, s, c, le, t, d);
            case "dronemortar" -> mortar(p, s, c, le, t, d, right);
            default -> b.show(p, s, c, null);
        }
    }

    /** The enemy under his crosshair as the drone sees it (the drone itself, the players and his allies never), or null. */
    LivingEntity aimed(Player p, Battle.State s, LivingEntity drone) {
        Location eye = p.getEyeLocation();
        RayTraceResult r = p.getWorld().rayTrace(eye, eye.getDirection(), SIGHT, FluidCollisionMode.NEVER, true, 0.3,
                x -> x instanceof LivingEntity le && !le.equals(drone) && !(x instanceof Player) && !le.isDead()
                        && s.fight.targets.containsKey(x.getUniqueId()) && !s.fight.targets.get(x.getUniqueId()).ally);
        return r != null && r.getHitEntity() instanceof LivingEntity t ? t : null;
    }

    private void gun(Player p, Battle.State s, Character c, LivingEntity le, Battle.Target t, Production.Design d) {
        Battle.Fight f = s.fight;
        Battle.Mode m = t.gun.modes.get(Math.floorMod(s.flight.mode, t.gun.modes.size()));
        LivingEntity ol = aimed(p, s, le);
        Battle.Target o = ol == null ? null : f.targets.get(ol.getUniqueId());
        if (o == null) { b.show(p, s, c, "aim at an enemy"); return; }
        if (t.ammo <= 0) { b.show(p, s, c, "its magazine is empty"); return; }
        if (!b.pay(p, s, c, m.ap(), d.name + "'s " + m.name())) return;
        int before = t.ammo;
        b.raiders.fireAt(f, p, le, t, ol, o, m, true);   // the party's doing
        int spent = before - t.ammo;
        if (s.own && t.loadKey != null && spent > 0) s.used.merge(t.loadKey, spent * Battle.drawOf(t.gun), Integer::sum);
        t.ap = s.ap;
        s.gunfire = true;
        bar(p, s, t, d);
        b.show(p, s, c, t.name + " fired (" + m.ap() + " AP)");
        b.checkOver(p, s, c);
    }

    /** The shot's terms of its own attack at a figure: its skill (his Pilot), the distance, the light at it, its AC and whether it lies. */
    private static Combat.Shot terms(Battle.Target t, LivingEntity ol, Battle.Target o, int blocks, int range) {
        Combat.Shot sh = new Combat.Shot();
        sh.skill = t.skill;
        sh.blocks = Math.max(1, blocks);
        sh.perception = t.a[Rules.P];
        sh.strength = t.a[Rules.S];
        sh.part = Rules.Part.TORSO;
        sh.lightLevel = ol.getEyeLocation().getBlock().getLightLevel();
        sh.targetAc = o.ac + (o.stance == 1 ? 2 : 0);
        sh.targetDown = o.lying();
        sh.range = range;
        return sh;
    }

    /** Where a blast lands: on it when it hit, else {@code off} blocks away in a random direction. */
    private Location landing(LivingEntity ol, boolean hit, int off) {
        Location at = ol.getLocation().toBlockLocation();
        if (hit || off <= 0) return at;
        double a = b.rnd.nextDouble() * 2 * Math.PI;
        return at.add(Math.round(Math.cos(a) * off), 0, Math.round(Math.sin(a) * off));
    }

    /** The FPV's dive (the table: *"flies into the target and explodes (one use)"*): his Pilot at point-blank, on all the AP it has left; spent. */
    private void dive(Player p, Battle.State s, Character c, LivingEntity le, Battle.Target t) {
        Battle.Fight f = s.fight;
        LivingEntity ol = aimed(p, s, le);
        Battle.Target o = ol == null ? null : f.targets.get(ol.getUniqueId());
        if (o == null) { b.show(p, s, c, "aim at an enemy"); return; }
        double dist = p.getEyeLocation().distance(ol.getLocation().add(0, ol.getHeight() / 2, 0));
        if (dist > DIVE_REACH + 0.5) { b.show(p, s, c, "fly within " + Txt.f(DIVE_REACH) + " blocks of it to dive (" + Txt.f(Math.round(dist * 10) / 10.0) + " now)"); return; }
        if (s.ap < 1) { b.show(p, s, c, "no AP left to dive"); return; }
        Combat.ToHit th = Combat.toHit(terms(t, ol, o, 1, 2));
        Combat.Roll r = Combat.roll(th.chance(), Rules.critChance(t.a, 0), 0, t.a[Rules.L], 0, false, b.d100);
        boolean hit = r.hit() && !r.critFail() || Feats.breaks(b.pl.character(p));
        StringBuilder log = new StringBuilder(t.name).append(" dives at ").append(o.name).append(" (to hit ").append(th.chance()).append(" %, rolled ")
                .append(r.d100()).append(hit ? "): HIT: it bursts on " + o.name + "." : "): MISS: it bursts beside " + o.name + ".");
        t.dead = true;   // spent in its own blast
        s.ap = 0;
        b.explode(null, s, null, landing(ol, hit, 1 + b.rnd.nextInt(2)), hit ? ol : null, hit && r.crit() ? r.degree() : 0, log, t.minDmg, t.maxDmg);
        b.label(le, t);
        b.tell(f, log.toString(), NamedTextColor.GREEN);
        back(p, s, c, "your " + Items.made(t.item).name + " is spent");
        b.checkOver(p, s, c);
    }

    /** The bomber's drop: straight over an enemy, one of his grenades from its height; a miss lands Fallout 2's 1 to distance / 2 off. */
    private void drop(Player p, Battle.State s, Character c, LivingEntity le, Battle.Target t, Production.Design d) {
        Battle.Fight f = s.fight;
        LivingEntity ol = aimed(p, s, le);
        Battle.Target o = ol == null ? null : f.targets.get(ol.getUniqueId());
        if (o == null) { b.show(p, s, c, "aim at an enemy below it"); return; }
        if (t.bombs <= 0) { b.show(p, s, c, "it has no grenades left"); return; }
        Location me = p.getLocation(), them = ol.getLocation();
        double flat = Math.hypot(me.getX() - them.getX(), me.getZ() - them.getZ());
        if (flat > Drones.OVERHEAD + 0.5 || me.getY() <= them.getY() + 1) { b.show(p, s, c, "fly straight over it to drop (" + Txt.f(Math.round(flat * 10) / 10.0) + " blocks off)"); return; }
        if (!b.pay(p, s, c, t.attackAp, "a drop")) return;
        int height = (int) Math.max(1, Math.round(me.getY() - them.getY()));
        Combat.Shot sh = terms(t, ol, o, height, 10);
        sh.spotted = f.spotted.contains(ol.getUniqueId());   // spotting (Marek 11-30)
        Combat.ToHit th = Combat.toHit(sh);
        Combat.Roll r = Combat.roll(th.chance(), Rules.critChance(t.a, 0), 0, t.a[Rules.L], 0, false, b.d100);
        boolean hit = r.hit() && !r.critFail() || Feats.breaks(b.pl.character(p));
        t.bombs--;
        if (s.own) s.used.merge("grenade", 1, Integer::sum);
        StringBuilder log = new StringBuilder(t.name).append(" drops a grenade on ").append(o.name).append(" from ").append(height).append(" blocks (to hit ")
                .append(th.chance()).append(" %, rolled ").append(r.d100()).append(hit ? "): HIT: it bursts on " + o.name + "." : "): MISS: it bursts beside " + o.name + ".");
        b.explode(null, s, null, landing(ol, hit, Combat.grenadeScatter(height, (lo, hi) -> lo + b.rnd.nextInt(hi - lo + 1))), hit ? ol : null, 0, log, t.minDmg, t.maxDmg);
        if (t.bombs == 0) log.append(" It has dropped its last grenade.");
        b.tell(f, log.toString(), NamedTextColor.GREEN);
        t.ap = s.ap;
        bar(p, s, t, d);
        b.show(p, s, c, "a grenade dropped (" + t.attackAp + " AP)");
        b.checkOver(p, s, c);
    }

    // ------------------------------------------------------------------ back in his body
    /** Back in his body: the drone keeps the AP it has left this round, and his own turn goes on with his. */
    void back(Player p, Battle.State s, Character c, String why) {
        Flight fl = s.flight;
        if (fl == null) return;
        Battle.Target t = s.fight == null ? null : s.fight.targets.get(fl.drone);
        if (t != null && !t.dead) t.ap = Math.max(0, s.ap);
        land(p, s);
        s.ap = s.apAtAnchor = fl.ownAp;
        s.legs.clear();
        s.legs.add(new Battle.Leg(fl.stance, p.getLocation().toBlockLocation()));
        b.show(p, s, c, (why == null ? "" : why + ": ") + "back in your body (" + s.ap + " AP)");
    }

    /** His eyes back in his body: his hotbar, where he stood, the stand-in gone, his own flying again. */
    void land(Player p, Battle.State s) {
        Flight fl = s.flight;
        s.flight = null;
        if (fl == null) return;
        var inv = p.getInventory();
        for (int i = 0; i < 9; i++) inv.setItem(i, fl.hotbar[i]);
        p.teleport(fl.body);
        Battle.cosmetic(() -> p.setFlying(fl.wasFlying));
        Battle.cosmetic(() -> p.setAllowFlight(fl.allowed));
        Battle.cosmetic(() -> p.setInvisible(false));
        if (fl.standIn != null) { Entity e = b.pl.getServer().getEntity(fl.standIn); if (e != null) e.remove(); }
    }

    // ------------------------------------------------------------------ the battery, and after the fight
    /** A round over: each player's drone up uses 6 s of its battery; a flat one comes down where it is (a flyer lands, a ground one stops). */
    void roundOver(Battle.Fight f) {
        for (Map.Entry<UUID, Battle.Target> en : f.targets.entrySet()) {
            Battle.Target t = en.getValue();
            if (t.owner == null || t.dead || t.stopped || t.own == null || t.own.minutes <= 0) continue;
            t.charge = Math.max(0, t.charge - ROUND_MIN);
            if (t.charge > 1e-9) continue;
            t.stopped = true;
            Entity e = b.pl.getServer().getEntity(en.getKey());
            if (e instanceof LivingEntity le) {
                if (t.flying()) { Battle.cosmetic(() -> le.setGravity(true)); le.teleport(le.getWorld().getHighestBlockAt(le.getLocation()).getLocation().add(0.5, 1, 0.5)); }
                b.label(le, t);
            }
            b.tell(f, t.name + "'s battery is flat: it " + (t.flying() ? "lands where it is." : "stops."), NamedTextColor.GRAY);
        }
    }

    /** After a fight with his own gear: each drone he launched back into it at its condition and battery, or gone (spent, wrecked). */
    void settle(Player p, Battle.State s) {
        Battle.Fight f = s.fight;
        if (f == null) return;
        for (UUID u : s.launched.keySet()) {
            Battle.Target t = f.targets.get(u);
            if (t == null || t.item.isEmpty()) continue;
            Production.Design d = Items.made(t.item);
            if (d == null) continue;
            String want = t.item;
            if (Battle.removeIds(p, id -> id.equals(want), 1) <= 0) continue;
            if (t.dead) {
                p.sendMessage(Component.text("Your " + d.name + (t.linkLost ? " fell when its link was cut: lost." : t.own != null && t.own.once ? " is spent." : " is wrecked: lost."), NamedTextColor.RED));
                continue;
            }
            ItemStack back = Items.drone(d, Math.max(1, Math.min(100, 100.0 * t.hp / t.hpMax)), t.charge);
            for (ItemStack rest : p.getInventory().addItem(back).values()) p.getWorld().dropItem(p.getLocation(), rest);
        }
    }
}
