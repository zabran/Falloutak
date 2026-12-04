package cz.lollywood.falloutak;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import static cz.lollywood.falloutak.Menus.tellGm;

/**
 * TODO 77, THE BATS UNDERGROUND (`09d` §1; RULED 12-02: *"Yes, lets use bats underground."*): colonies in Jihlava's medieval passages
 * (`09b` §4, cut into the Jihlava worlds by the Lore tool `_tools/mc_underground.py`, which writes their roosts into
 * {@value #FILE} in the plugin's folder; never into the public repo).
 * <ul>
 *   <li><b>a roost</b> is a deep vault on level 3, far from the cellar gang; whoever walks within its reach at its level wakes the
 *   colony <b>by day from spring to autumn</b>: a fight where they stand ({@link Arena#fightHere}), the colony a swarm (`arena-foes.json`
 *   "bats") that finds them by echo (smoke does not drive it off, the dark does not hinder it; a flame does), bites (rabies at its %) and
 *   streams past and out after a few rounds;</li>
 *   <li><b>once a day:</b> a colony that flew is not back before the next day;</li>
 *   <li><b>at night</b> the roost is nearly empty: the colony is out hunting insects [real: bats leave their roosts at dusk];</li>
 *   <li><b>in winter</b> it hibernates [real: Czech bats hibernate in cellars, mines and caves from about November to March]: clusters
 *   hang from the vault, harmless; waking takes them 15-60 minutes [real], so the party passes them quietly.</li>
 * </ul>
 * Game time: the season is the world map's ({@link Travel#season}), the night each character's own clock. The roosts and colonies are
 * the generator's [mine, EXAMPLE]; the fight's form mine (`09d` §1).
 */
final class Bats {
    /** The plugin folder's file of the roosts (written by `_tools/mc_underground.py plan`). */
    static final String FILE = "underground.json";
    /** Within so many blocks of a roost's level it is the roost's (a cellar's levels lie 4 apart). */
    static final int LEVEL = 3;
    /** The world map's kind the colony fights as (its statblock: `arena-foes.json` "bats"). */
    static final WorldMap.Kind KIND = new WorldMap.Kind("creature:bats", "Bat colony", 0, 0, 1, new double[]{0, 1, 1, 1}, "sight", 1, 0, 0, 0);

    /** A roost: its floor's middle (the feet's y), its reach in blocks, its colony's size. */
    record Roost(int x, int y, int z, double r, int colony) {}

    /** What the colony is doing. */
    enum State { HOME, OUT, HIBERNATING }

    /** A fallen bat's meat, kg (a 20-35 g bat dressed) [mine, EXAMPLE]: 50 bats a portion of Raw meat. */
    static final double MEAT_KG = 0.01;
    /** Bat guano (Marek 12-04: *"They could also produce guano which I think is used for gunpowder."*; Chemicals I R1, the nitre of the
     *  black powder: the 19th century's saltpetre came from bat caves [real]): the roost's old deposit, units a bat of its colony; what
     *  the colony adds a day, units a bat; what an hour's scraping takes at most [mine, EXAMPLE]. */
    static final double GUANO_START = 1.0 / 50, GUANO_DAY = 1.0 / 1000;
    static final int GUANO_HOUR = 10;
    /** The sleeping bats an hour's picking takes off the vault in winter: this many and half his Survival [mine, EXAMPLE]. */
    static final int GATHER_BASE = 30;
    /** The saved state's file (each roost's colony left and its guano). */
    static final String STATE = "bats-state.json";

    final FalloutakPlugin pl;
    final List<Roost> roosts = new ArrayList<>();
    final Set<String> worlds = new HashSet<>();
    /** The game day each roost's colony last flew (none again that day; lost on a restart). */
    final Map<Integer, Integer> flew = new HashMap<>();
    /** The game day a player was last told of a roost asleep or empty (once a day each). */
    final Map<String, Integer> told = new HashMap<>();
    /** Each roost's colony left (picked off in winter, fallen in a fight), its guano and the game day that was counted on. */
    Saved saved = new Saved();
    private Path folder;

    /** What is saved: per roost (the file's order). */
    static final class Saved {
        List<Integer> colony = new ArrayList<>();
        List<Double> guano = new ArrayList<>();
        List<Integer> guanoDay = new ArrayList<>();
    }

    Bats(FalloutakPlugin pl) { this.pl = pl; }

    /** Reads {@value #FILE} from the plugin's folder; none = no bats anywhere. Returns a line for the log. */
    String load(Path folder) {
        this.folder = folder;
        roosts.clear(); worlds.clear(); flew.clear(); told.clear();
        Path f = folder.resolve(FILE);
        if (!Files.exists(f)) return "bats: no " + FILE + " (the underground's roosts) in the plugin's folder: no bats";
        try {
            JsonObject o = JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8)).getAsJsonObject();
            roosts.addAll(parse(o, worlds));
        } catch (Exception e) {
            return "bats: " + FILE + " unreadable (" + e.getMessage() + "): no bats";
        }
        Saved s = Store.read(folder.resolve(STATE), Saved.class);
        saved = s != null && s.colony.size() == roosts.size() ? s : fresh(roosts);
        return "bats: " + roosts.size() + " roosts in " + worlds;
    }

    /** Each roost as the generator left it: its whole colony, its old deposit of guano, counted from day 1. */
    static Saved fresh(List<Roost> roosts) {
        Saved s = new Saved();
        for (Roost r : roosts) { s.colony.add(r.colony()); s.guano.add(r.colony() * GUANO_START); s.guanoDay.add(1); }
        return s;
    }

    void save() { if (folder != null) Store.save(folder.resolve(STATE), saved); }

    /** The guano on a roost's floor on game day {@code day}: what lay there on {@code fromDay} and what its colony added since. */
    static double guanoNow(double stock, int colony, int fromDay, int day) { return stock + colony * GUANO_DAY * Math.max(0, day - fromDay); }

    /** The roost (its index) a player stands in, or -1. */
    int at(Player p) {
        if (!worlds.contains(p.getWorld().getName())) return -1;
        Location l = p.getLocation();
        for (int i = 0; i < roosts.size(); i++) if (near(roosts.get(i), l.getX(), l.getY(), l.getZ())) return i;
        return -1;
    }

    /** The bats an hour's picking takes off the vault in winter: {@value #GATHER_BASE} and half his Survival, at most what is left. */
    static int gatherable(double survival, int left) { return Math.max(0, Math.min(left, GATHER_BASE + (int) Math.floor(survival / 2))); }

    /** The Raw meat portions so many bats give (a portion 0.5 kg). */
    static int portions(int bats) { return (int) Math.floor(bats * MEAT_KG * 2 + 1e-9); }

    /** "Collect guano" (an hour): the roost's floor scraped, at most {@value #GUANO_HOUR} units of Bat guano; not while the colony hangs
     *  there awake (it would wake: walking in already does). */
    String collectGuano(Player p, Character c) {
        int i = at(p);
        if (i < 0) return "! you are not in a bat roost";
        int day = c.day();
        if (decide(state(Travel.season, c.night()), flew.get(i), day) == null) return "! the colony hangs overhead: scraping under it would wake it";
        double stock = guanoNow(saved.guano.get(i), saved.colony.get(i), saved.guanoDay.get(i), day);
        int n = (int) Math.floor(Math.min(stock, GUANO_HOUR) + 1e-9);
        if (n < 1) return "! the floor is scraped bare: the colony adds about " + Txt.f(saved.colony.get(i) * GUANO_DAY * 7) + " units a week";
        Hud.pass(c, 60);
        saved.guano.set(i, stock - n);
        saved.guanoDay.set(i, day);
        save();
        Items.give(p, Items.storeId("Chemicals", 1, 1, "Bat guano"), n);
        return "An hour's scraping: " + n + " units of Bat guano (Chemicals I, the nitre of black powder: Mix powder takes it); "
                + Txt.f(stock - n) + " left on the floor.";
    }

    /** "Gather the sleeping bats" (winter, an hour): {@link #gatherable} torpid bats picked off the vault, their meat as Raw meat; the
     *  colony is that much smaller for good. */
    String gatherBats(Player p, Character c) {
        int i = at(p);
        if (i < 0) return "! you are not in a bat roost";
        if (state(Travel.season, c.night()) != State.HIBERNATING) return "! only in winter: awake, the colony would not let itself be picked";
        int n = gatherable(c.skill("Survival"), saved.colony.get(i));
        if (n < 1) return "! no bats are left in this roost";
        Hud.pass(c, 60);
        saved.colony.set(i, saved.colony.get(i) - n);
        save();
        int portions = portions(n);
        if (portions > 0) Items.give(p, Items.storeId("Food", 1, 1, "Raw meat"), portions);
        return "An hour's picking: " + n + " torpid bats off the vault, " + Txt.f(n * MEAT_KG) + " kg of meat (" + portions + " × Raw meat); "
                + saved.colony.get(i) + " bats are left in the roost.";
    }

    /** The roosts of {@value #FILE}'s form; its worlds into {@code worlds}. */
    static List<Roost> parse(JsonObject o, Set<String> worlds) {
        List<Roost> l = new ArrayList<>();
        if (o.has("worlds")) for (JsonElement w : o.getAsJsonArray("worlds")) worlds.add(w.getAsString());
        JsonArray a = o.has("roosts") ? o.getAsJsonArray("roosts") : new JsonArray();
        for (JsonElement e : a) {
            JsonObject r = e.getAsJsonObject();
            l.add(new Roost(r.get("x").getAsInt(), r.get("y").getAsInt(), r.get("z").getAsInt(), r.has("r") ? r.get("r").getAsDouble() : 6,
                    r.has("colony") ? r.get("colony").getAsInt() : 300));
        }
        return l;
    }

    /** Winter: they hibernate; at night: out hunting; else at home in the roost. */
    static State state(int season, boolean night) { return season == 0 ? State.HIBERNATING : night ? State.OUT : State.HOME; }

    /** Within the roost's reach (horizontally from its middle) and at its level. */
    static boolean near(Roost r, double x, double y, double z) {
        return Math.hypot(x - (r.x() + 0.5), z - (r.z() + 0.5)) <= r.r() && Math.abs(y - r.y()) <= LEVEL;
    }

    /** What a roost does when someone comes on game day {@code day}: null = the colony wakes and flies (the fight), else the line to tell. */
    static String decide(State st, Integer flewDay, int day) {
        if (flewDay != null && flewDay == day) return "Guano on the floor and the roost empty: the colony flew today and will not be back before tomorrow.";
        return switch (st) {
            case HIBERNATING -> "Bats hang in clusters from the vault, asleep for the winter: they would need an hour to wake. You pass them quietly.";
            case OUT -> "Guano on the floor and only a few bats in the vault: the colony is out hunting in the night.";
            case HOME -> null;
        };
    }

    /** After a fight with a roost's colony: the bats that fell are gone from it for good. */
    void fallen(int i, Battle.Fight f) {
        if (f == null || i < 0 || i >= saved.colony.size()) return;
        int n = 0;
        for (Battle.Target t : f.targets.values()) if (t.cloud) n += t.fallen;
        if (n > 0) { saved.colony.set(i, Math.max(0, saved.colony.get(i) - n)); save(); }
    }

    /** Each second, each player in one of the underground's worlds: whoever comes to a roost wakes its colony, or is told why not. */
    void second(Player p, Character c, boolean inFight) {
        if (inFight || roosts.isEmpty() || !worlds.contains(p.getWorld().getName())) return;
        if (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR) return;   // the GM walks through
        Location l = p.getLocation();
        for (int i = 0; i < roosts.size(); i++) {
            Roost r = roosts.get(i);
            if (!near(r, l.getX(), l.getY(), l.getZ())) continue;
            int day = c.day();
            String why = saved.colony.size() > i && saved.colony.get(i) <= 0 ? "Old guano and an empty vault: this roost's colony is gone."
                    : decide(state(Travel.season, c.night()), flew.get(i), day);
            if (why == null) {
                List<Player> party = new ArrayList<>();
                for (Player q : Travel.party(p)) if (q.getWorld().equals(p.getWorld()) && !party.contains(q)) party.add(q);
                Location from = new Location(p.getWorld(), r.x() + 0.5, r.y(), r.z() + 0.5);
                int colony = saved.colony.size() > i ? saved.colony.get(i) : r.colony();
                if (colony <= 0) return;
                Battle.Fight[] held = new Battle.Fight[1];
                final int ri = i;
                String res = Arena.fightHere(pl, party, List.of(new Arena.Group(KIND, 1, false)), Arena.Mode.AMBUSHED, pl.rnd.nextLong(),
                        () -> fallen(ri, held[0]), from, "Jihlava's underground (a roost of ~" + colony + " bats)");
                if (res.startsWith("!")) return;   // another fight is on: the colony sleeps on
                held[0] = Arena.current;
                flew.put(i, day);
                tellGm("bats: the colony of ~" + r.colony() + " at " + r.x() + " " + r.y() + " " + r.z() + " woke round " + p.getName());
                return;
            }
            String key = p.getUniqueId() + ":" + i;
            if (!Objects.equals(told.get(key), day)) {
                told.put(key, day);
                p.sendMessage(Component.text(why, NamedTextColor.GRAY));
            }
            return;
        }
    }
}
