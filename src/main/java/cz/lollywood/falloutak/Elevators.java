package cz.lollywood.falloutak;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.line;
import static cz.lollywood.falloutak.Menus.say;

/**
 * THE ELEVATORS (TODO 256, the 236th: *"we need to check for any elevator in everylocation when we make it"*): every city house that has one (the server's own {@value #FILE}, written by the Lore tool
 * `mc_elevators.py`: a shaft through the floors, an iron door and a landing on each). [mine: how they work]
 * <ul>
 * <li>one that runs takes whoever stands at its door to any floor; a dead one (the EMP, no power) is a shaft to climb: Athletics {@link #CLIMB} a floor (below it a roll, {@link Climbing}), {@link #CLIMB_MIN} minutes each: in a ruin often the only way up;</li>
 * <li>the GM gives it power, takes it, mends it;</li>
 * <li>near somebody's misfortune ({@link Capers#elevator}) it goes wrong every time, each time its own way ({@link Mishap}), and even a dead one comes when it is called; two times in seven as the first one did (the
 * 244th: *"with some chance the original, i.e. crash or explode"*): down the whole shaft, or into the air, by the game's own falls and blasts.</li>
 * </ul>
 */
final class Elevators implements Listener {
    static final String FILE = "elevators.json", STATE = "elevators-state.json";
    static final int CLIMB = 20, CLIMB_MIN = 2;
    /** Who stands so near its door goes with it. */
    static final double REACH = 3;

    /** One: its shaft's column, the side its doors are on, the feet's heights of the floors that are left, each one's number in the whole house (0 the ground floor), whether it is dead (a ruin's). */
    record Lift(String world, String name, int x, int z, int dx, int dz, int[] floors, int[] no, boolean dead) {
        String key() { return world + " " + x + " " + z; }
        Location door(World w, int floor) { return new Location(w, x + dx + 0.5, floors[floor], z + dz + 0.5); }
        Location landing(World w, int floor) { Location l = new Location(w, x + 2 * dx + 0.5, floors[floor], z + 2 * dz + 0.5); l.setDirection(new org.bukkit.util.Vector(dx, 0, dz)); return l; }
    }

    /** Where somebody stands: at which one, on which of its floors. */
    record At(Lift lift, int floor) {}

    /** What goes wrong. */
    enum Mishap { STUCK, WRONG, DROP, WITHOUT, MUSIC, CRASH, BURST }

    final FalloutakPlugin pl;
    final List<Lift> lifts = new ArrayList<>();
    /** "on" (the GM gave a dead one power), "off", "broken"; none: as it was built. */
    final Map<String, String> state = new TreeMap<>();
    private Path folder;

    Elevators(FalloutakPlugin pl) { this.pl = pl; }

    String load(Path folder) {
        this.folder = folder;
        lifts.clear(); state.clear();
        Path f = folder.resolve(FILE);
        if (!Files.exists(f)) return "elevators: no " + FILE + " in the plugin's folder: none";
        try {
            lifts.addAll(parse(Files.readString(f, StandardCharsets.UTF_8)));
        } catch (Exception e) {
            return "elevators: " + FILE + " unreadable (" + e.getMessage() + "): none";
        }
        JsonObject s = Store.read(folder.resolve(STATE), JsonObject.class);
        if (s != null) s.entrySet().forEach(e -> state.put(e.getKey(), e.getValue().getAsString()));
        return "elevators: " + lifts.size() + " in " + lifts.stream().map(Lift::world).distinct().toList();
    }

    static List<Lift> parse(String json) {
        List<Lift> l = new ArrayList<>();
        for (JsonElement e : JsonParser.parseString(json).getAsJsonObject().getAsJsonArray("elevators")) {
            JsonObject o = e.getAsJsonObject();
            JsonArray a = o.getAsJsonArray("floors");
            JsonArray all = o.has("all") ? o.getAsJsonArray("all") : a;
            int[] f = new int[a.size()], no = new int[a.size()];
            for (int i = 0; i < f.length; i++) { f[i] = a.get(i).getAsInt(); for (int k = 0; k < all.size(); k++) if (all.get(k).getAsInt() == f[i]) no[i] = k; }
            l.add(new Lift(o.get("world").getAsString(), o.get("name").getAsString(), o.get("x").getAsInt(), o.get("z").getAsInt(), o.get("dx").getAsInt(), o.get("dz").getAsInt(), f, no, o.get("dead").getAsBoolean()));
        }
        return l;
    }

    private void set(Lift l, String s) {
        if (s.isEmpty()) state.remove(l.key()); else state.put(l.key(), s);
        if (folder != null) Store.save(folder.resolve(STATE), new Gson().toJsonTree(state).getAsJsonObject());
    }

    boolean runs(Lift l) { String s = state.getOrDefault(l.key(), ""); return s.isEmpty() ? !l.dead() : s.equals("on"); }

    /** Why it does not run. */
    String why(Lift l) {
        return switch (state.getOrDefault(l.key(), "")) {
            case "broken" -> "its cable hangs down the shaft";
            case "burst" -> "where it was there is a hole, black all round";
            case "off" -> "there is no power";
            default -> "dead since the EMP, and there is no power";
        };
    }

    /** The one somebody stands at, or null. */
    At at(Location p) {
        for (Lift l : lifts) {
            if (!l.world().equals(p.getWorld().getName()) || Math.abs(p.getX() - l.x()) > REACH + 2 || Math.abs(p.getZ() - l.z()) > REACH + 2) continue;
            for (int i = 0; i < l.floors().length; i++) if (Math.abs(p.getY() - l.floors()[i]) <= 1.5 && flat(p, l.door(p.getWorld(), i)) <= REACH) return new At(l, i);
        }
        return null;
    }

    private static double flat(Location a, Location b) { return Math.hypot(a.getX() - b.getX(), a.getZ() - b.getZ()); }

    /** Who goes with him: everybody with a character at the same door. */
    List<Player> cabin(Player p, At at) {
        List<Player> l = new ArrayList<>(List.of(p));
        for (Player q : p.getWorld().getPlayers()) if (q != p && pl.characters.containsKey(q.getUniqueId()) && at.equals(at(q.getLocation()))) l.add(q);
        return l;
    }

    // ------------------------------------------------------------------ the use
    /** To that floor, everybody at the door. */
    String ride(Player p, int to) {
        At at = at(p.getLocation());
        if (at == null || pl.battle.inBattle(p)) return "! not here";
        Lift l = at.lift();
        if (to == at.floor() || to < 0 || to >= l.floors().length) return "! you are there";
        boolean cursed = Capers.elevator(pl.battle, p.getLocation());
        if (!runs(l) && !cursed) return "! " + why(l);
        List<Player> in = cabin(p, at);
        if (cursed) return wrong(l, at.floor(), to, in, p, Mishap.values()[pl.rnd.nextInt(Mishap.values().length)], pl.rnd);
        move(l, to, in);
        return tell(in, "The elevator stops on floor " + l.no()[to] + ".");
    }

    /** It goes wrong, in one of its ways. */
    String wrong(Lift l, int from, int to, List<Player> in, Player who, Mishap how, Random rnd) {
        String first = runs(l) ? "" : "It has no power and no motor, and it comes. ";
        switch (how) {
            case STUCK -> {
                int h = 1 + rnd.nextInt(3);
                move(l, to, in);
                tell(in, first + "It stops between two floors, and the light goes out. " + h + " h later it moves again, as if nothing had happened.");
                for (Player q : in) { String r = Hud.pass(pl.character(q), h * 60); if (r != null) Log.send(q, Component.text(r, NamedTextColor.GRAY)); }
                return "Damn elevator.";
            }
            case WRONG -> {
                List<Integer> other = new ArrayList<>();
                for (int i = 0; i < l.floors().length; i++) if (i != to && i != from) other.add(i);
                int f = other.isEmpty() ? from : other.get(rnd.nextInt(other.size()));
                move(l, f, in);
                return tell(in, first + "You pressed " + l.no()[to] + ". The doors open on floor " + l.no()[f] + ", and they will not close again.");
            }
            case DROP -> {
                int down = Math.max(0, to - 1 - rnd.nextInt(3));
                double blocks = l.floors()[to] - l.floors()[down];
                move(l, down, in);
                set(l, "broken");
                tell(in, first + "Just under floor " + l.no()[to] + " something snaps. The brakes hold it on floor " + l.no()[down] + ", more or less.");
                for (Player q : in) { String r = Part3.fall(pl.character(q), blocks, rnd); if (r != null) Log.send(q, Component.text(r, NamedTextColor.RED)); }
                return "Damn elevator.";
            }
            case CRASH -> {   // nothing holds it: from the higher of the two floors down the whole shaft
                double blocks = l.floors()[Math.max(from, to)] - l.floors()[0];
                move(l, 0, in);
                set(l, "broken");
                tell(in, first + "Halfway up the cable goes, and then the brakes. It takes the whole shaft with it, down to the ground floor and a little further.");
                for (Player q : in) { String r = Part3.fall(pl.character(q), blocks, rnd); if (r != null) Log.send(q, Component.text(r, NamedTextColor.RED)); }
                return "Damn elevator.";
            }
            case BURST -> {
                move(l, to, in);
                set(l, "burst");
                tell(in, first + "Floor " + l.no()[to] + ". The doors open, you are out, something in the motor clicks three times, and the elevator EXPLODES.");
                burst(l.door(who.getWorld(), to), rnd);
                return "Damn elevator.";
            }
            case WITHOUT -> {
                List<Player> gone = new ArrayList<>(in);
                if (gone.size() > 1) gone.remove(who); else { return tell(in, first + "The doors open, wait till you are nearly in, close and go to floor " + l.no()[to] + " without you."); }
                move(l, to, gone);
                tell(gone, first + "The doors close before " + pl.character(who).name + " is in. Floor " + l.no()[to] + ".");
                return "The doors close in front of you, and the others are gone.";
            }
            default -> {
                move(l, to, in);
                return tell(in, first + "Floor " + l.no()[to] + ". All the way it plays a song from 2038, so loud that the whole house has heard it.");
            }
        }
    }

    /** The cabin's blast, a grenade's: every part of him by its share seen from it, through his armour; the ears further out. */
    private void burst(Location at, Random rnd) {
        World w = at.getWorld();
        Location c = at.clone().add(0, 0.5, 0);
        Battle.cosmetic(() -> w.spawnParticle(org.bukkit.Particle.EXPLOSION, c, 3, 0.6, 0.6, 0.6));
        Sfx.at(c, "explosion");
        for (Player q : w.getPlayers()) {
            Character k = pl.characters.containsKey(q.getUniqueId()) ? pl.character(q) : null;
            double d = q.getLocation().add(0, 1, 0).distance(c);
            if (k == null || d > 3 * Combat.GRENADE_RADIUS + 0.5) continue;
            StringBuilder s = new StringBuilder("The blast: ");
            if (d <= Combat.GRENADE_RADIUS + 0.5) {
                Character.BlastHit h = k.blastHit(Rules.bearing(q.getLocation().getYaw(), q.getLocation().getX(), q.getLocation().getZ(), c.getX(), c.getZ()),
                        Combat.GRENADE_MIN + rnd.nextInt(Combat.GRENADE_MAX - Combat.GRENADE_MIN + 1), 0, "Normal");
                if (!h.log().isEmpty()) Items.writeArmour(q, k);
                s.append(Hud.hit(k, h.dmg(), "normal")).append(h.log()).append(". ");
            }
            String ears = k.blast(d, Combat.GRENADE_RADIUS, rnd);
            Log.send(q, Component.text(s + (ears.isEmpty() ? "" : "Your ears: " + ears + "."), NamedTextColor.RED));
        }
    }

    /** Up or down the dead shaft, alone: so many floors at once as his Athletics lets him. */
    String climb(Player p, int to) {
        At at = at(p.getLocation());
        if (at == null || pl.battle.inBattle(p)) return "! not here";
        Lift l = at.lift();
        Character c = pl.character(p);
        int n = Math.abs(to - at.floor());
        if (n == 0 || to < 0 || to >= l.floors().length) return "! you are there";
        String no = Climbing.cannot(c);
        if (!no.isEmpty()) return "! " + no;
        Try.Roll roll = Climbing.clings(c) ? Try.at(c, 1, 0) : Try.at(c, Climbing.hand(c), need(p, n));   // 117: below the need a roll
        if (!roll.ok()) {
            String t = Hud.pass(c, CLIMB_MIN * n), fell = null;
            if (roll.fumble()) fell = Part3.fall(c, Math.abs(l.floors()[to] - l.floors()[at.floor()]), Try.dice);
            return "! " + (roll.fumble() ? "the cable slips out of your hands" : "your strength leaves you half way, and you climb back") + roll.text("Athletics") + "." + (fell == null ? "" : " " + fell) + (t == null ? "" : " " + t);
        }
        move(l, to, List.of(p));
        String r = Hud.pass(c, CLIMB_MIN * n);
        return (Items.has(p, Climbing.ROPE) ? "On your rope along the cable" : "Hand over hand along the cable") + (Climbing.clings(c) ? "" : roll.text("Athletics")) + ": floor " + l.no()[to] + ", " + CLIMB_MIN * n + " min." + (r == null ? "" : " " + r);
    }

    /** So many floors of a shaft: along the cable alone, or on a rope hooked to it. */
    static int need(Player p, int floors) { return Climbing.need(floors, Items.has(p, Climbing.ROPE)); }

    static int reach(Character c) { return c.other("wall_climb") > 0 ? 99 : (int) Math.floor(c.skill("Athletics") / CLIMB); }   // TODO 272: feet that cling

    private static void move(Lift l, int floor, List<Player> in) {
        for (Player q : in) {
            q.teleport(l.landing(q.getWorld(), floor));
            Battle.cosmetic(() -> q.playSound(q.getLocation(), Sound.BLOCK_IRON_DOOR_OPEN, 1f, 0.6f));
        }
    }

    private static String tell(List<Player> in, String s) {
        for (int i = 1; i < in.size(); i++) Log.send(in.get(i), Component.text(s, NamedTextColor.GOLD));
        return s;
    }

    // ------------------------------------------------------------------ its page
    /** Its button among the actions, when somebody stands at one. */
    void button(Player p, List<Ui.Btn> b) {
        At at = pl.battle.inBattle(p) ? null : at(p.getLocation());
        if (at != null) b.add(btn("The elevator", at.lift().name() + ", floor " + at.lift().no()[at.floor()] + (runs(at.lift()) ? "" : "; " + why(at.lift())), x -> page(x)));
    }

    void page(Player p) {
        At at = at(p.getLocation());
        if (at == null || pl.battle.inBattle(p)) { say(p, "! no elevator here"); return; }
        Lift l = at.lift();
        Character c = pl.character(p);
        boolean runs = runs(l);
        List<Component> lines = new ArrayList<>(List.of(line("You stand on floor " + l.no()[at.floor()] + (l.floors().length < 2 ? "; there is no other floor left to stop at." : "."), NamedTextColor.WHITE)));
        if (!runs) lines.add(line("It does not run: " + why(l) + ".", NamedTextColor.RED));
        List<Ui.Btn> b = new ArrayList<>();
        for (int i = 0; i < l.floors().length; i++) {
            if (i == at.floor()) continue;
            int f = i, n = Math.abs(i - at.floor());
            if (runs) b.add(btn("Floor " + l.no()[i], "everybody at the door goes with you", x -> say(x, ride(x, f))));
            else b.add(btn("Climb the shaft to floor " + l.no()[i], CLIMB_MIN * n + " min; " + Climbing.odds(c, need(p, n)) + (Rules.sure(Rules.criticalChance(Climbing.hand(c), need(p, n))) ? "" : "; failed, you climb back or fall"), x -> say(x, climb(x, f))));
        }
        if (!runs && l.floors().length > 1) b.add(btn("Press the button", "one never knows", x -> { int f = at.floor() == l.floors().length - 1 ? 0 : l.floors().length - 1; String r = ride(x, f); say(x, r.startsWith("!") ? "Nothing happens." : r); }));
        if (Works.gm(p)) {
            b.add(btn(runs ? "GM: no power" : "GM: it runs", "this one only; kept", x -> { set(l, runs ? "off" : "on"); page(x); }));
            if (!state.getOrDefault(l.key(), "").isEmpty()) b.add(btn("GM: as it was built", "", x -> { set(l, ""); page(x); }));
        }
        Menus.menu(p, l.name().isEmpty() ? "The elevator" : "The elevator: " + l.name(), lines, b, Menus::actions);
    }

    /** A right click on one of its doors opens its page. */
    @EventHandler
    public void onDoor(PlayerInteractEvent e) {
        Block k = e.getClickedBlock();
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || k == null || e.getHand() == EquipmentSlot.OFF_HAND || lifts.isEmpty() || k.getType() != org.bukkit.Material.IRON_DOOR || !pl.characters.containsKey(e.getPlayer().getUniqueId())) return;
        for (Lift l : lifts) if (l.world().equals(k.getWorld().getName()) && k.getX() == l.x() + l.dx() && k.getZ() == l.z() + l.dz() && Arrays.stream(l.floors()).anyMatch(y -> k.getY() == y || k.getY() == y + 1)) {
            if (at(e.getPlayer().getLocation()) == null || pl.battle.inBattle(e.getPlayer())) return;
            e.setCancelled(true);
            page(e.getPlayer());
            return;
        }
    }
}
