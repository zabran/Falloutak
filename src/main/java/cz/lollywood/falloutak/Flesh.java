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
 *   <li><b>the shakes</b>: {@value #SICK} % a portion, not of the cultured one: Agility and Perception −1 for good, again and again; never for *Garrakg Returnz*, the gene Prion-proof and the achievement *Cannibal*;</li>
 *   <li><b>all else a dead man is good for</b> (the 213th): {@link #apart} his fat, skin, sinew and bones, {@link #bleed} his blood, {@link Loot#organ} his organs; {@link #harvest} a captive;</li>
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

    /** He eats it as any other meat; the achievement *Cannibal* too (the 213th: *"people with Cannibal achievements should be immune to the hand shaking effect"*). */
    static boolean immune(Character c) { return c.has("Garrakg Returnz") || c.hasGene("Prion-proof") || Achievements.has(c, "Cannibal"); }

    /** What a meal of a man brings: Strength +1, to a *Cannibal* one more (his own words: *"+1 with things made from the remains of his own kind"*). */
    static int boost(Character c, String name) { return OF_MEN.contains(name) && Achievements.has(c, "Cannibal") ? 2 : 1; }

    /** A portion eaten from his pack: what it brings and costs beside its row's. */
    static void eaten(Character c, String name, StringJoiner j, Random rnd) {
        boolean man = OF_MEN.contains(name);
        if (!man && !CULTURED.equals(name)) return;
        double h = !man ? Meals.RATION_HOURS : name.equals(RAW) || name.equals(CLEAN) ? RAW_H : COOKED_H;
        int[] m = new int[7];
        int up = boost(c, name);
        m[Rules.S] = up;
        if (name.equals(DISH)) m[Rules.E] = 1;
        c.add(new Character.Effect("A meal of a man: Strength +" + up + (name.equals(DISH) ? ", Endurance +1" : ""), "food", "food:man", false, m, new LinkedHashMap<>(), h, null, 100));
        j.add("Strength +" + up + (name.equals(DISH) ? " and Endurance +1" : "") + " for " + Txt.f(h) + " h");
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

    static int portions(double survival) { return portions(survival, null); }

    static int portions(double survival, Loot.Focus focus) { return (int) Math.round(KG * 2 * Loot.meatShare(survival, focus, false)); }

    /** One thing off a body: its store row by the catalogue's own name, and how many. */
    record Piece(String type, int tier, int rarity, String name, int count) {}

    static Piece piece(String type, String name, int count) {
        for (Production.Named n : Production.TYPES.get(type).items) if (n.name.equals(name)) return new Piece(type, n.tier, n.rarity, name, count);
        throw new IllegalArgumentException(type + ": " + name);
    }

    /**
     * What a dead man gives (the 213th: *"organs, blood, bones, skin, meat - anything that can be used, just like with animals"*), by the animals' own law ({@link Loot#butcher}): the flesh
     * and a fat of its kind by the share, the skin, the sinew and the bones each at its need, the priority's own easier. {@code lost}: what his Survival did not reach. Returns the hardest need met last.
     */
    static int apart(String foe, double survival, Loot.Focus focus, List<Piece> out, List<String> lost) {
        boolean clean = CLEAN_FED.contains(foe);
        int n = portions(survival, focus), hardest = 0, k = Units.k("Textile", 1);
        out.add(piece("Food", clean ? CLEAN : RAW, n));
        out.add(piece("Food", clean ? "Clean fat" : "Raw fat", (int) Math.round(n * Loot.FAT_SHARE)));
        Object[][] rest = {{"the skin", Loot.HIDE_NEED, Loot.Focus.HIDE, "Textile", "Raw hide", k}, {"the sinew", Loot.SINEW_NEED, Loot.Focus.HIDE, "Textile", "Sinew", k}, {"the bones", Loot.BONES_NEED, Loot.Focus.PARTS, "Chemicals", "Bones", 1}};
        for (Object[] r : rest) {
            int need = Loot.need((int) r[1], (Loot.Focus) r[2], focus);
            if (survival >= need) { out.add(piece((String) r[3], (String) r[4], (int) r[5])); hardest = Math.max(hardest, need); }
            else lost.add(r[0] + " (Survival " + need + ")");
        }
        return hardest;
    }

    static String list(List<Piece> l) {
        StringJoiner j = new StringJoiner(", ");
        for (Piece x : l) j.add(x.count + " × " + x.name);
        return j.toString();
    }

    static String butcher(FalloutakPlugin pl, Player p, Loot.Body x) { return butcher(pl, p, x, null); }

    static String butcher(FalloutakPlugin pl, Player p, Loot.Body x, Loot.Focus focus) {
        if (!x.person || !x.dead || x.butchered) return "! nobody to cut up";
        x.butchered = true;
        Character c = pl.character(p);
        List<Piece> got = new java.util.ArrayList<>();
        List<String> lost = new java.util.ArrayList<>();
        int hardest = Math.max(10, apart(x.foe, c.skill("Survival"), focus, got, lost));
        for (Piece g : got) Loot.give(p, Arena.stacks(Items.storeId(g.type, g.tier, g.rarity, g.name), g.count));
        String r = Hud.pass(c, focus == Loot.Focus.MEAT ? 30 : focus == Loot.Focus.HIDE ? 60 : focus == Loot.Focus.PARTS ? 55 : 40);
        return "You do it quickly, and you do not look at the face: " + list(got) + "." + (lost.isEmpty() ? "" : " Lost: " + String.join(", ", lost) + ".") + " "
                + pl.roster.award(p, hardest, "a dead man taken apart (the Survival check, difficulty " + hardest + ")") + seen(p, c) + (r == null ? "" : " " + r);
    }

    // ------------------------------------------------------------------ his blood
    /** The Medicine a bag of a dead man's blood needs; the bags one of the fallen still holds: the rest is on the ground or has clotted; a man killed for it holds twice that [mine, EXAMPLE; the
     *  first hours' blood of the dead was given to the living in Moscow in the 1930s [R]]. */
    static final int BLOOD_NEED = 40, BAGS = 2;

    static int bags(Loot.Body x) { return !x.person || !x.dead || x.bled ? 0 : Math.min(BAGS, Bodies.left(x)); }

    static String bleed(FalloutakPlugin pl, Player p, Loot.Body x) {
        int n = bags(x);
        if (n <= 0) return "! no blood left to take";
        Character c = pl.character(p);
        long med = Math.round(c.skill("Medicine"));
        if (med < BLOOD_NEED) return "! his blood is beyond you (Medicine " + med + " of " + BLOOD_NEED + ")";
        x.bled = true;
        x.drunk += n;
        Piece b = piece("Medicine", "Blood bag", n);
        Loot.give(p, Arena.stacks(Items.storeId(b.type, b.tier, b.rarity, b.name), n));
        String r = Hud.pass(c, 20);
        return "You draw what has not clotted yet: " + n + " blood bag" + (n == 1 ? "" : "s") + ". " + pl.roster.award(p, BLOOD_NEED, "a dead man's blood (the Medicine check)") + (r == null ? "" : " " + r);
    }

    // ------------------------------------------------------------------ a captive killed for what he is made of
    /** His organs by the surgeon's Medicine, in cold boxes; his blood and the rest by his Survival into the base's store, the flesh only where the law lets it. */
    static String harvest(FalloutakPlugin pl, Player p, Population.Person m) {
        Character c = pl.character(p);
        long med = Math.round(c.skill("Medicine"));
        List<String> organs = new java.util.ArrayList<>(), lost = new java.util.ArrayList<>();
        if (m.blood == null || m.blood.isBlank()) m.blood = Loot.bloodGroup(new Random(m.name.hashCode()));
        for (Loot.Organ o : Loot.ORGANS) {
            if (med < o.need()) { lost.add("the " + o.name() + " (Medicine " + o.need() + ")"); continue; }
            Loot.give(p, List.of(Items.make("body:Donor " + o.name() + "|" + m.blood, o.count())));
            organs.add((o.count() > 1 ? o.count() + " × " : "") + o.name());
        }
        List<Piece> got = new java.util.ArrayList<>();
        if (med >= BLOOD_NEED) got.add(piece("Medicine", "Blood bag", 2 * BAGS)); else lost.add("the blood (Medicine " + BLOOD_NEED + ")");
        apart(m.from, c.skill("Survival"), null, got, lost);
        if (!lawful.getAsBoolean()) got.removeIf(g -> OF_MEN.contains(g.name));
        for (Piece g : got) pl.base.putThing(g.type, g.tier, g.rarity, g.name, g.count);
        return (organs.isEmpty() ? "no organ" : String.join(", ", organs) + " in cold boxes, blood group " + m.blood) + "; into the store " + list(got) + (lost.isEmpty() ? "" : "; lost: " + String.join(", ", lost));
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
