package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * WHO SEES AN ANOMALY IN TIME, AND WHAT IT DOES TO WHAT HE CARRIES AND WHERE HE STEPS (TODO 84, `09c-ANOMALIES` §1-§3; Marek 11-30: *"Other smaller gaps go onto TODO."*): the parts the plugin only told.
 * <ul>
 * <li><b>the tell</b> ({@link #sees}): by day, walking, anybody sees it. The night, dusk, fog, running and a fight each make it harder ({@link #murk}, the travel's own terms), and then he sees it only from {@value #LOOK} blocks and by one
 * look: Survival + Perception × 2, stooped and slow (sneaking) +{@value #CAREFUL}, a lamp takes the dark away; he looks again once he can see better. Whoever sees it shows it to the rest, as a trap ({@link Snares}).</li>
 * <li><b>heat</b> ({@link #cook}): explosives and fuel in the pack go off in the {@value #COOK}rd round in it; two rounds warn him.</li>
 * <li><b>the magnet</b> ({@link #torn}): each round Strength × 10 against {@value Anomalies#HAUL} and {@value Anomalies#HAUL_BLOCK} a block he is in, or the steel in his hand flies to its heart; titanium, brass, bone, stone, bows and what is worn on the
 * hand stay; a Lodestone holds everything; a power armour and the growth's vines cost double the AP a step ({@link #mire}).</li>
 * <li><b>the echo</b> ({@link #wander}): Survival, or the Leadership of who leads him, against {@value #VOICES} (half with ear plugs), or he walks up to {@value #ASTRAY} blocks wherever it calls.</li>
 * <li><b>the radio ghost</b> ({@link #ghost}): each round a shot out of every fusion gun (out of a fight one time in ten a whole cell), one time in six a powered implant off as by an EMP ({@link Emp}); a chest with {@value #SHIELD} % Isolation keeps it out, or
 * everything switched off, and then no fusion gun fires.</li>
 * </ul>
 * [the numbers mine, EXAMPLE, but 09c's own]
 */
final class Strange {
    static final int NEED = 20, HASTE = 20, CAREFUL = 30, LOOK = 10, COOK = 3, VOICES = 50, ASTRAY = 4, SHIELD = 50, BITE = 5, NUMB = 4, SLIP = 10, OFF_AP = 2, FLOATS = 3, MAP_DAYS = 6;
    static final String WATCH = "stopped-watch";

    private final FalloutakPlugin pl;
    /** Each player's anomalies whose tell he sees; and how well he stood at his last look at the ones he missed. */
    private final Map<UUID, Set<String>> seen = new HashMap<>();
    private final Map<UUID, Map<String, Double>> looked = new HashMap<>();

    Strange(FalloutakPlugin pl) { this.pl = pl; }

    /** An artifact on his belt. */
    static boolean has(Character c, String artifact) { return c != null && c.inSlot("artifact:" + artifact) != null; }

    // ------------------------------------------------------------------ the tell
    /** What hides a tell: the light and the fog as on the road ({@link Travel#light}, {@link Travel#weatherTerm}), running, a fight; 0 = whoever looks sees it. */
    static int murk(double hour, String weather, boolean lamp, boolean runs, boolean fights) {
        return (lamp ? 0 : Travel.light(hour)) + (weather.equals("fog") ? Travel.weatherTerm(weather) : 0) + (runs ? HASTE : 0) + (fights ? HASTE : 0);
    }

    static double need(int murk) { return murk <= 0 ? 0 : NEED + 2 * murk; }

    static double eye(Character c, boolean careful) { return c.skill("Survival") + 2 * c.attr(Rules.P, false) + (careful ? CAREFUL : 0) + Genes.spot(c); }

    /** Does he see this one's tell now. */
    boolean sees(Player p, Character c, Zones.Zone z, Random rnd) {
        Battle.State s = pl.battle.state(p);
        boolean fights = s != null && !s.env, careful = fights ? s.sneaking : p.isSneaking();
        int murk = murk(c.hourOfDay(), Travel.weather, Battle.lamp(p) >= LOOK, !fights && p.isSprinting(), fights);
        Set<String> mine = seen.computeIfAbsent(p.getUniqueId(), u -> new HashSet<>());
        if (murk == 0) mine.add(z.id);
        if (mine.contains(z.id)) return true;
        if (Anomalies.surfaceDistance(z, p.getLocation()) > LOOK) return false;
        double margin = eye(c, careful) - need(murk);
        Map<String, Double> last = looked.computeIfAbsent(p.getUniqueId(), u -> new HashMap<>());
        if (margin < last.getOrDefault(z.id, Double.NEGATIVE_INFINITY) + SLIP) return false;
        last.put(z.id, margin);
        if (!Try.at(c, eye(c, careful), need(murk), rnd).ok()) return false;
        for (Player q : Travel.party(p)) if (pl.characters.containsKey(q.getUniqueId())) {
            seen.computeIfAbsent(q.getUniqueId(), u -> new HashSet<>()).add(z.id);
            Log.send(q, Component.text((q == p ? "You see it in time: " : c.name + " shows you: ") + Anomalies.KINDS.get(z.anomaly).tell() + ", " + Math.round(Anomalies.surfaceDistance(z, q.getLocation())) + " blocks off.", NamedTextColor.LIGHT_PURPLE));
        }
        return true;
    }

    /** He is far from it: the next time he looks anew. */
    void far(Player p, Zones.Zone z) {
        Set<String> a = seen.get(p.getUniqueId());
        if (a != null) a.remove(z.id);
        Map<String, Double> b = looked.get(p.getUniqueId());
        if (b != null) b.remove(z.id);
    }

    // ------------------------------------------------------------------ a round in one
    /** What a round in it does besides its harm ({@link Anomalies#hit}); "" nothing. {@code p} null: nobody plays him now. */
    String round(Player p, Character c, Zones.Zone z, Random rnd) {
        if (!z.anomaly.equals("heat")) c.heatRounds = 0;
        if (p == null || c.dead) return "";
        return switch (z.anomaly) {
            case "heat" -> cook(p, c, rnd);
            case "cold" -> freezes(p, c);
            case "magnet" -> torn(p, c, z, rnd);
            case "echo" -> wander(p, c, rnd);
            case "radio" -> ghost(p, c, rnd);
            default -> "";
        };
    }

    /** The fight he is in with his own gear laid aside, or null. */
    private Battle.State kit(Player p) { Battle.State s = pl.battle.state(p); return s != null && s.own && s.saved != null ? s : null; }

    // ------------------------------------------------------------------ the heat: what cooks off
    /** 1 explosives, 2 fuel, 0 neither: the stores' own units, and what is built of explosives; a fire bottle is fuel. */
    static int cooks(String id) {
        String[] t = Items.thing(id);
        if (t != null) return t[0].equals("Explosives") ? 1 : t[0].equals("Fuel") ? 2 : 0;
        Production.Design d = Items.made(id);
        if (d == null) return 0;
        if (d.name.equals(Battle.FIRE_BOTTLE)) return 2;
        for (Production.Part x : d.parts) if (x.type.equals("Explosives")) return 1;
        return 0;
    }

    /** What of it he has with him now: id → how many (in a fight what he has used is gone). */
    private Map<String, Integer> hot(Player p) {
        Battle.State s = kit(p);
        Map<String, Integer> m = new LinkedHashMap<>();
        if (s == null) Items.carried(p).forEach((id, n) -> { if (n > 0 && cooks(id) > 0) m.put(id, n); });
        else {
            for (ItemStack it : s.saved) if (it != null && Items.id(it) != null && cooks(Items.id(it)) > 0 && (Battle.beltKind(it) == null || Battle.beltKind(it).startsWith("item:"))) m.merge(Items.id(it), it.getAmount(), Integer::sum);
            m.replaceAll((id, n) -> n - s.used.getOrDefault("item:" + id, 0));
            for (String k : List.of("grenade", "firegren", "empgren", "flashgren")) if (s.quick.getOrDefault(k, 0) > 0) m.put(k, s.quick.get(k));
            m.values().removeIf(n -> n <= 0);
        }
        return m;
    }

    private String cook(Player p, Character c, Random rnd) {
        Map<String, Integer> m = hot(p);
        if (m.isEmpty()) { c.heatRounds = 0; return ""; }
        int k = ++c.heatRounds;
        if (k < COOK) return "The explosives and the fuel you carry are getting hot: " + (COOK - k == 1 ? "one round more" : COOK - k + " rounds more") + " and they go off. Out of it, or throw them away";
        c.heatRounds = 0;
        boolean bang = false, fire = false;
        Battle.State s = kit(p);
        for (var e : m.entrySet()) {
            boolean quick = s != null && s.quick.containsKey(e.getKey());
            int what = quick ? e.getKey().equals("firegren") ? 2 : 1 : cooks(e.getKey());
            bang |= what == 1;
            fire |= what == 2;
            if (quick) { s.quick.put(e.getKey(), 0); s.used.merge(e.getKey(), e.getValue(), Integer::sum); }
            else if (s != null) s.used.merge("item:" + e.getKey(), e.getValue(), Integer::sum);
            else Battle.removeIds(p, id -> id.equals(e.getKey()), e.getValue());
        }
        StringBuilder out = new StringBuilder("WHAT YOU CARRY GOES OFF:");
        Battle.State st = pl.battle.state(p);
        int stance = st == null ? 0 : st.stance();
        if (bang) out.append(" the explosives ").append(burst(c, Combat.GRENADE_MIN + rnd.nextInt(Combat.GRENADE_MAX - Combat.GRENADE_MIN + 1), stance, "Normal"));
        if (fire) out.append(bang ? ";" : "").append(" the fuel ").append(burst(c, Combat.FIRE_BOTTLE_MIN + rnd.nextInt(Combat.FIRE_BOTTLE_MAX - Combat.FIRE_BOTTLE_MIN + 1), stance, "Fire"));
        Sfx.at(p.getLocation(), bang ? "explosion" : "burning");
        return out.toString();
    }

    /** It bursts at his back: every part by a blast's law ({@link Character#blastHit}). */
    private static String burst(Character c, int raw, int stance, String type) {
        Character.BlastHit h = c.blastHit(180, raw, stance, type);
        return Hud.hit(c, h.dmg(), "") + h.log();
    }

    // ------------------------------------------------------------------ the magnet and the cold: the steel in his hand
    /** What no magnet pulls and no frost burns through: no steel in it, or it is worn on the hand. */
    private static final java.util.regex.Pattern NO_STEEL = java.util.regex.Pattern.compile("Stone|Bone|Titanium|Brass|Tungsten|Carbon|Ceramic|Monomolecular|stick\\b|^Club$|Boomerang|Bolas|Net$|Lasso|Sling|Javelin|Spear-thrower");

    static boolean steel(String name, String skill) {
        return name != null && !name.isEmpty() && !skill.equals("Unarmed") && !skill.equals("Bows") && !NO_STEEL.matcher(name).find();
    }

    /** The steel weapon in his hand: its name, or "". */
    private String held(Player p) {
        Battle.State s = pl.battle.state(p);
        Weaponry w = weapon(p, s);
        return w == null || !steel(w.name(), w.skill()) || s != null && s.dropped.contains(w.kept()) ? "" : w.name();
    }

    private record Weaponry(String name, String skill, String kept) { }

    private Weaponry weapon(Player p, Battle.State s) {
        if (s != null && !s.env) { Battle.Weapon w = pl.battle.heldWeapon(p); return w == null ? null : new Weaponry(w.name, w.skill, w.kept); }
        Battle.Weapon w = Battle.beltWeapon(p.getInventory().getItemInMainHand());
        return w == null ? null : new Weaponry(w.name, w.skill, w.kept);
    }

    private String freezes(Player p, Character c) {
        String w = held(p);
        if (w.isEmpty() || c.resistances()[5] >= Anomalies.INSULATED) return "";
        c.survival.put(Rules.Stat.PAIN, Math.min(100, c.survival.getOrDefault(Rules.Stat.PAIN, 0.0) + BITE));
        return "the " + w + " burns your bare hands with frost: Pain +" + BITE;
    }

    private String torn(Player p, Character c, Zones.Zone z, Random rnd) {
        String w = held(p);
        if (w.isEmpty() || has(c, "Lodestone")) return "";
        Try.Roll r = Try.at(c, Anomalies.arm(c), Anomalies.deep(z, p.getLocation()), rnd);
        if (r.ok()) return r.sure() ? "" : "the magnet pulls at the " + w + ": you hold it" + r.text("Strength");
        Battle.State s = pl.battle.state(p);
        Sfx.at(p.getLocation(), "weapon.drop");
        if (s != null && !s.env) { s.dropped.add(pl.battle.heldWeapon(p).kept); return "the magnet tears the " + w + " from your hand" + r.text("Strength") + ": left click picks it up again (2 AP)"; }
        ItemStack it = p.getInventory().getItemInMainHand();
        p.getInventory().setItemInMainHand(null);
        p.getWorld().dropItem(z.centre(p.getWorld()), it);
        return "the magnet tears the " + w + " from your hand" + r.text("Strength") + ": it hangs at its heart";
    }

    /** How many times the AP a step costs him where he stands: the growth holds the feet, the magnet a power armour. */
    static double mire(Character c) {
        return "growth".equals(c.anomaly) || "magnet".equals(c.anomaly) && c.completeSets().stream().anyMatch(Data.Armour::powerArmour) ? 2 : 1;
    }

    // ------------------------------------------------------------------ the echo
    private String wander(Player p, Character c, Random rnd) {
        if (c.deaf()) return "";
        double need = c.wearing.contains("Earplugs") || c.wearing.contains("Electronic muffs") ? VOICES / 2.0 : VOICES, own = c.skill("Survival"), best = own;
        String who = "";
        for (Player q : Travel.party(p)) {   // a leader steadies him ({@link Lead})
            Character k = q == p ? null : pl.characters.get(q.getUniqueId());
            if (k == null || k.dead || k.unconscious() || !Lead.follows(c) || !Lead.within(q.getLocation(), p.getLocation(), Lead.range(k))) continue;
            double l = k.unled()[Rules.skillIndex("Leadership")];
            if (l > best) { best = l; who = k.name; }
        }
        Try.Roll r = Try.at(c, best, need, rnd);
        String by = r.text(who.isEmpty() ? "Survival" : who + "'s Leadership");
        if (r.ok()) return r.sure() ? "" : "the voices call: you stay where you are" + by;
        double a = rnd.nextDouble() * 2 * Math.PI;
        int n = pl.battle.slide(p, new Vector(Math.cos(a), 0, Math.sin(a)), 1 + rnd.nextInt(ASTRAY));
        Battle.State s = pl.battle.state(p);
        if (s != null) pl.battle.anchor(p, s);
        return "the voices call and you go" + by + (n == 0 ? ", into a wall" : ": " + n + (n == 1 ? " block" : " blocks") + " the wrong way");
    }

    // ------------------------------------------------------------------ the radio ghost
    static boolean shielded(Character c) { return c.electronicsOff || c.drAt(Rules.Part.TORSO, "Isolation") * 100 >= SHIELD - 1e-9; }

    private String ghost(Player p, Character c, Random rnd) {
        if (shielded(c)) return "";
        List<String> l = new ArrayList<>();
        Battle.State s = kit(p);
        if (s != null) { String g = pl.battle.drains(s); if (!g.isEmpty()) l.add("a shot out of " + g); }
        else if (rnd.nextInt(10) == 0 && Battle.removeIds(p, id -> { String[] t = Items.thing(id); return t != null && t[0].equals("Power") && t[1].equals("4"); }, 1) > 0) l.add("a fusion microcell is empty");
        if (rnd.nextInt(6) == 0) {
            List<Character.Effect> on = c.implants().stream().filter(e -> Emp.off(e, Emp.POWER_OFF)).toList();
            if (!on.isEmpty()) l.add("your " + Emp.base(Emp.out(c, on.get(rnd.nextInt(on.size()))).name()) + " goes off until mended (Engineering)");
        }
        return l.isEmpty() ? "" : "the radio ghost: " + String.join("; ", l);
    }

    /** Everything he has switched off, or on again; the button of the Pip-Boy while he is in a radio ghost. */
    void button(Player p, Character c, List<Ui.Btn> b, java.util.function.Consumer<Player> back) {
        if (has(c, "Stopped watch")) {
            Integer at = Achievements.sessions.used.get(Laurels.key(c, WATCH));
            if (at == null || at < Achievements.sessions.count)
                b.add(Menus.btn("The stopped watch: a moment again", "your next miss is rolled again, once a session", x -> {
                    String r = Laurels.arm(c, Laurels.AGAIN);
                    if (!r.startsWith("!")) Achievements.sessions.used.put(Laurels.key(c, WATCH), Achievements.sessions.count);
                    Menus.say(x, r.startsWith("!") ? r : "The watch ticks once: " + r + ".");
                    back.accept(x);
                }));
        }
        if (!"radio".equals(c.anomaly)) return;
        b.add(Menus.btn(c.electronicsOff ? "Switch your electronics on" : "Switch your electronics off, the cells out", (c.electronicsOff ? "" : "nothing plays, nothing drains, no implant goes; no fusion gun fires; ") + OFF_AP + " AP in rounds; on again by itself once you are out", x -> {
            if (pl.battle.spend(x, OFF_AP, "the electronics")) c.electronicsOff = !c.electronicsOff;
            back.accept(x);
        }));
    }

    // ------------------------------------------------------------------ the artifacts' rest
    /** The crystal's price: one day in {@value #MAP_DAYS} the Pip-Boy shows no map. */
    static boolean dark(Character c) { return has(c, "Crystal") && Math.floorMod(new Random(31L * c.day() + c.name.hashCode()).nextInt(), MAP_DAYS) == 0; }

    /** The lodestone's nut: the nearest one within reach of the hand, wherever he threw; never a blind spot. */
    Zones.Zone drawn(Location eye) {
        Zones.Zone best = null;
        double bd = Anomalies.NUT_REACH;
        for (Zones.Zone z : pl.zones.list) {
            if (z.anomaly.isEmpty() || z.anomaly.equals("blind") || !z.world.equals(eye.getWorld().getName())) continue;
            double d = Anomalies.surfaceDistance(z, eye);
            if (d <= bd) { bd = d; best = z; }
        }
        return best;
    }

    /** The spark coil gives one spent cell a day its charge back: how many of these {@code cells} are really gone. */
    static int recharged(Character c, int cells) {
        if (cells <= 0 || !has(c, "Spark coil") || c.holds("spark coil")) return cells;
        c.hold("spark coil", c.tomorrow());
        return cells - 1;
    }
}
