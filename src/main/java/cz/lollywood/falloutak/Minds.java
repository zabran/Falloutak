package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * TODO 77, THE THINKING ROBOTS (`09h` §1; Marek 11-23: *"some newer models contain AI and can think for themselves"*; their place RULED in the 231st: *"I think they are
 * more likely to join existing communites that have cheap power and have acceptable ideology and that they already joined them. In local
 * area, it is mostly Vir and Dukovany. On bigger map, they are mostly with Regulators. They are unlikely to just go around alone ... But
 * some may be part of trader caravans, possibly as guards, cheap labour or the traders themselves."*):
 * <ul>
 *   <li><b>at home</b>: one of a patrol of the Vír dam keepers' or the Dukovanites' is one ({@link #HOMES}); the Regulators' patrols are robots and androids anyway;</li>
 *   <li><b>with traders</b>: {@value #SHARE} of their meetings bring one: a GUARD (one of their figures in a fight), a PORTER (they carry more wares), or
 *   THE TRADER: it knows what everything is worth (little to haggle, nothing passed off as better) and gives {@value #POWER} times the price for power, its food;</li>
 *   <li>never met alone: nobody travels alone, and people would not let it pass.</li>
 * </ul>
 * The numbers [mine, EXAMPLE].
 */
final class Minds {
    static final double SHARE = 0.15, POWER = 1.25;
    static final int PORTER_GOODS = 5;
    static final String NAME = "Thinking robot", BODY = "humanoid-light";
    static Random dice = new Random();

    enum Part { NONE, GUARD, PORTER, TRADER }

    /** Where they live, in their own words: a people's kind → what one says of it. */
    static final Map<String, String> HOMES = Map.of(
            "patrol:vir", "The dam gives current day and night, and a machine speaks for all of us there. Nobody asks me when I will be switched off.",
            "patrol:dukovany", "The Dukovanites count my vote as one. The reactor feeds their lamps and me. They pray to it; I only thank it.");
    static final String UNION = "patrol:union", REGULATORS = "In the Regulators' country half the offices are like me. The rules are strange, but they are the same for everybody.";

    private Minds() {}

    /** Who comes with these traders. */
    static Part drawn(WorldMap.Encounter e, Random r) {
        if (!e.kind().key().equals("traders") || r.nextDouble() >= SHARE) return Part.NONE;
        return Part.values()[1 + r.nextInt(3)];
    }

    static String text(Part m) {
        return switch (m) {
            case NONE -> "";
            case GUARD -> ", a thinking robot their guard";
            case PORTER -> ", a thinking robot under their heaviest packs";
            case TRADER -> ", and the one who trades is a thinking robot";
        };
    }

    /** One of a group's figures is it: a home patrol's first, and a guard's (any robot of theirs stands with them in a fight). */
    static boolean figure(String kind, int n) {
        if (n != 0) return false;
        if (HOMES.containsKey(kind)) return true;
        if (kind.equals("traders")) for (Travel.Met m : Travel.scene) if (m.mind != Part.NONE && m.e.kind().key().equals(kind)) return true;
        return false;
    }

    /** The trade's robot now: whom the party deals with. */
    static boolean trades(Travel.Met m) { return m != null && m.mind == Part.TRADER; }

    /** Their wares and their ways with one among them. */
    static void stock(Travel.Met m, Random rnd) {
        if (m == null || m.mind == Part.NONE || m.mind == Part.GUARD) return;
        if (m.mind == Part.TRADER) { Talks.slack = Barter.SLACK_MIN; Talks.patience += 2; return; }
        List<String> goods = new java.util.ArrayList<>();
        for (Production.ItemType ty : Production.TYPES.values()) for (Production.Named n : ty.items) if (n.tier <= 2 && n.rarity <= 2) goods.add(Items.storeId(ty.name, n.tier, n.rarity, n.name));
        java.util.Collections.shuffle(goods, rnd);
        for (String id : goods.subList(0, Math.min(PORTER_GOODS, goods.size()))) {
            int n = 2 + rnd.nextInt(9);
            Talks.wares.merge(id, n, Integer::sum);
            Talks.stockWorth += Talks.worth(id) * n;
        }
    }

    /** What it gives more for a thing: power is what it lives on. */
    static double wants(Travel.Met m, String id) { return trades(m) && "Power".equals(Barter.typeOf(id)) ? POWER : 1; }

    /** What the one with this patrol, or with these traders, says of its home; "" where there is none. */
    static String says(Travel.Met m) {
        String k = m.e.kind().key();
        if (HOMES.containsKey(k)) return HOMES.get(k);
        if (k.equals(UNION)) return REGULATORS;
        if (m.mind == Part.NONE) return "";
        return switch (Math.floorMod(m.e.count() + m.mind.ordinal(), 3)) { case 0 -> HOMES.get("patrol:vir"); case 1 -> HOMES.get("patrol:dukovany"); default -> REGULATORS; };
    }

    /** The scene's button: a word with it. */
    static void button(FalloutakPlugin pl, Player p, Travel.Met m, List<Component> lines, List<Ui.Btn> b) {
        String s = says(m);
        if (s.isEmpty() || m.hostile()) return;
        b.add(Menus.btn("A word with their robot", "one that thinks for itself: where it lives, and why there", x -> {
            Research.deed("a-mind-of-its-own", 1);   // TODO 295
            Menus.say(x, "The robot turns its lamps on you. \"" + s + (m.mind == Part.NONE ? "" : " Between the towns I go with people. Alone I would not get far: some see only parts.") + "\"");
            Travel.menu(pl, x);
        }));
    }
}
