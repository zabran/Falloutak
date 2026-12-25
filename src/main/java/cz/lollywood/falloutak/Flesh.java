package cz.lollywood.falloutak;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.StringJoiner;
import java.util.function.BooleanSupplier;
import org.bukkit.entity.Player;

/**
 * MEN EATEN (the 212th, Marek 12-25: *"we have a gap here. Please, add cannibal meals (T1-T4)."*), for *Garrakg Returnz* and for whoever is hungry enough.
 * Each is a name of its food row with the row's worth (THE TTR); what it brings beside its neighbours pays for what it costs:
 * <ul>
 *   <li>{@link #RAW} (Food I) and {@link #CLEAN} (Food III, off one who ate clean: a raider), butchered from the dead; {@link #STEW} (II) and {@link #DISH} (III R3), cooked; {@link #CULTURED}
 *       (IV), grown from a pinch of somebody's cells: nobody died of it;</li>
 *   <li><b>the boost</b>: Strength +1 for {@value #RAW_H} hours raw, {@value #COOKED_H} cooked (cooked meat 2); the dish Endurance +1 with it; the cultured steak Strength +1 for the ration's 8;</li>
 *   <li><b>the shakes</b>: {@value #SICK} % a portion, not of the cultured one: Agility and Perception −1 for good, again and again; never for *Garrakg Returnz* and the gene Prion-proof;</li>
 *   <li><b>who saw it</b>: Charisma {@value #SEEN_C} for {@value #SEEN_DAYS} days since somebody last saw him eat or butcher a man (within {@value #SIGHT} blocks);</li>
 *   <li><b>the law on the dead</b> ({@link Society#LAWS}): buried, and the base's store takes no flesh of men and its kitchen cooks none; eaten, and it does; its groups' loyalty then
 *       {@value #LOYALTY} (a faith's {@value #FAITH}), and everybody who trades with us hears of it once: {@value #WORD} with each.</li>
 * </ul>
 * [the names, the numbers and the law mine, EXAMPLE; RimWorld's moods the pattern: raw worse than cooked, nothing under its precept]
 */
final class Flesh {
    private Flesh() {}

    static final String RAW = "Human flesh", CLEAN = "Clean human flesh", STEW = "Strange goulash", DISH = "Soused na smetaně", CULTURED = "Cultured human steak";
    /** Somebody died for these. */
    static final Set<String> OF_MEN = Set.of(RAW, CLEAN, STEW, DISH);
    /** They eat Tier III food, so their flesh is clean: the raiders (`01b` §1: *the only way to stay human*). */
    static final Set<String> CLEAN_FED = Set.of("raider", "raider-bow", "raider-melee");

    static final double KG = 20, SICK = 1, RAW_H = 2, COOKED_H = 4;
    static final int SEEN_DAYS = 30, SEEN_C = -2, SIGHT = 10, LOYALTY = -15, FAITH = -30, WORD = -20;
    static final String LAW = "the dead", BURIED = "buried", EATEN = "eaten", SHAKES = "The shakes";

    /** Whether the base's law lets the dead be eaten (a test sets it). */
    static final BooleanSupplier LAWFUL = () -> Menus.pl != null && Menus.pl.roster != null && Society.law(Menus.pl.roster.pop, LAW).equals(EATEN);
    static BooleanSupplier lawful = LAWFUL;

    /** He eats it as any other meat. */
    static boolean immune(Character c) { return c.has("Garrakg Returnz") || c.hasGene("Prion-proof"); }

    /** A portion eaten from his pack: what it brings and costs beside its row's. */
    static void eaten(Character c, String name, StringJoiner j, Random rnd) {
        boolean man = OF_MEN.contains(name);
        if (!man && !CULTURED.equals(name)) return;
        double h = !man ? Meals.RATION_HOURS : name.equals(RAW) || name.equals(CLEAN) ? RAW_H : COOKED_H;
        int[] m = new int[7];
        m[Rules.S] = 1;
        if (name.equals(DISH)) m[Rules.E] = 1;
        c.add(new Character.Effect("A meal of a man: Strength +1" + (name.equals(DISH) ? ", Endurance +1" : ""), "food", "food:man", false, m, new LinkedHashMap<>(), h, null, 100));
        j.add("Strength +1" + (name.equals(DISH) ? " and Endurance +1" : "") + " for " + Txt.f(h) + " h");
        if (!man || immune(c) || 100 * rnd.nextDouble() >= SICK || Feats.escapes(c)) return;
        shake(c);
        j.add("something in it stays with you: your hands will not be still (" + SHAKES + ": Agility and Perception −1 for good)");
    }

    /** One step more of the shakes: one lasting effect that grows. */
    static void shake(Character c) {
        int n = 1;
        for (Character.Effect e : c.effects) if (e.slot().equals("flesh:shakes")) n = 1 - e.mods()[Rules.A];
        c.effects.removeIf(e -> e.slot().equals("flesh:shakes"));
        int[] m = new int[7];
        m[Rules.A] = m[Rules.P] = -n;
        c.effects.add(new Character.Effect(SHAKES + (n > 1 ? " (" + n + ")" : ""), "scar", "flesh:shakes", true, m, new LinkedHashMap<>(), 0, null, 100));
    }

    /** What its tooltip adds. */
    static String text(String name) {
        if (CULTURED.equals(name)) return "; Strength +1 for " + Txt.f(Meals.RATION_HOURS) + " h; nobody died of it";
        if (!OF_MEN.contains(name)) return "";
        return "; Strength +1" + (name.equals(DISH) ? " and Endurance +1" : "") + " for " + Txt.f(name.equals(RAW) || name.equals(CLEAN) ? RAW_H : COOKED_H) + " h; it was a man: " + Txt.f(SICK)
                + " % that your hands never stop shaking, and whoever sees you eat it remembers";
    }

    // ------------------------------------------------------------------ who saw it
    static boolean known(Character c) { return c.fleshSeen >= 0 && c.now() - c.fleshSeen < 24 * SEEN_DAYS; }

    /** Somebody else's eyes on him: another player or one of the people within {@value #SIGHT} blocks. */
    static boolean watched(Player p) {
        return Battle.orElse(() -> p.getWorld().getNearbyEntities(p.getLocation(), SIGHT, SIGHT, SIGHT, x -> x != p && (x instanceof Player || Items.npcName(x) != null)).stream().findAny().isPresent(), () -> false);
    }

    static String seen(Player p, Character c) {
        if (!watched(p)) return "";
        boolean before = known(c);
        c.fleshSeen = c.now();
        return before ? "" : " Somebody saw you. They will not say it aloud, but they know (Charisma " + SEEN_C + " for " + SEEN_DAYS + " days).";
    }

    // ------------------------------------------------------------------ the field
    static String fleshOf(Loot.Body x) { return CLEAN_FED.contains(x.foe) ? CLEAN : RAW; }

    static int portions(double survival) { return (int) Math.round(KG * 2 * Loot.meatShare(survival, null, false)); }

    static String butcher(FalloutakPlugin pl, Player p, Loot.Body x) {
        if (!x.person || !x.dead || x.butchered) return "! nobody to cut up";
        x.butchered = true;
        Character c = pl.character(p);
        String name = fleshOf(x);
        int n = portions(c.skill("Survival"));
        Loot.give(p, Arena.stacks(Items.storeId("Food", name.equals(CLEAN) ? 3 : 1, 1, name), n));
        String r = Hud.pass(c, 40);
        return "You do it quickly, and you do not look at the face: " + n + " portions of " + name.toLowerCase(java.util.Locale.ROOT) + "." + seen(p, c) + (r == null ? "" : " " + r);
    }

    // ------------------------------------------------------------------ the base
    static String nameOf(String itemId) { String[] th = Items.ttrOf(itemId); return th == null || !th[0].equals("Food") ? "" : th[3]; }

    /** The store does not take it: the dead are buried here. */
    static boolean refused(String itemId) { return OF_MEN.contains(nameOf(itemId)) && !lawful.getAsBoolean(); }

    /** Why the kitchen will not cook it, or null. */
    static String refusal(Production.Recipe r) {
        for (Production.Ttr m : r.makes) for (String n : m.items) if (OF_MEN.contains(n) && !lawful.getAsBoolean()) return "nobody here will cook that: the law on the dead says they are buried";
        return null;
    }

    /** The law changed: once they are eaten here, everybody who knows us hears of it. */
    static List<String> law(Population pop, String was, String now) {
        if (!now.equals(EATEN) || was.equals(EATEN) || pop.laws.put("the dead: heard", "yes") != null) return List.of();
        List<String> out = new java.util.ArrayList<>();
        for (String f : new java.util.ArrayList<>(Reputation.values.keySet())) out.add(Reputation.change(f, WORD, "they eat their dead", "the faction"));
        return out;
    }

    static final Map<String, Integer> FAVOUR = Map.of("faith", FAITH);
}
