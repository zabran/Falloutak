package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.line;
import static cz.lollywood.falloutak.Menus.say;
import static cz.lollywood.falloutak.Menus.tellGm;

/**
 * The wild animals tamed (RULED 12-08 (7), Marek: *"Please look for the wild animals, all of them should be possible to tame."*;
 * Biology's scope, RULED 11-29: taming; RULED 12-02 (4): *"Stronger creature being harder to tame."*).
 * <ul>
 *   <li><b>Taken alive</b>: caught at a meeting with a sight of it (Survival against its need, a check; one try, then it is gone), or on
 *   the battle field asleep from a dart or surrendered ({@link Loot#takeAlive}). It goes to the base bound ({@link Production#bound}).</li>
 *   <li><b>Tamed</b> there by Biology against the same need ({@link Rules#tameNeed}, by its strength: a check, no roll): into its row by
 *   its worth ({@link #INTO}, `07c` §1), its name opened; a feral horse into the big stock (the antivenom's horse), a wild boar into
 *   the pigs, the deer and mouflons into an enclosure, the dogs and wolves the guard ({@link #guard}), the big beasts kept caged, the
 *   Pirates' escapees Tier IV (their gene pens, {@link Production#geneWeek}).</li>
 *   <li><b>Never tamed</b>: people (captives), machines, the sapient (the Mývalové, a lucid Jóžin), a colony or a swarm (the bees' own
 *   way), a giant tick (a parasite: nothing to tame) and a lone hornet (its nest is a colony with no honey to take) [mine].</li>
 * </ul>
 * [the rows and the numbers mine, EXAMPLE]
 */
final class Taming {
    private Taming() {}

    /** A tamed animal's row: its name in Livestock at this tier and rarity. */
    record Into(String name, int tier, int rarity) { }

    /** The arena's statblock key → what it becomes tamed (07c §1: the tier by a head's worth, Tier IV only the genetically modified). */
    static final Map<String, Into> INTO = new LinkedHashMap<>();
    static {
        Into pigs = new Into("Pigs", 3, 2), deer = new Into("Deer", 3, 1), dogs = new Into("Dogs", 2, 2), krtek = new Into("Krtek", 3, 3),
                hounds = new Into("Templated dogs", 4, 1);
        INTO.put("cattle", new Into("Cattle", 3, 2));
        INTO.put("pigs", pigs);
        INTO.put("boar", pigs);   // the pig's wild form: a tamed sow farrows with the herd
        INTO.put("horses", new Into("Horses", 3, 2));
        INTO.put("roe", deer);
        INTO.put("deer", deer);
        INTO.put("mouflon", new Into("Mouflons", 3, 1));
        INTO.put("dogs", dogs);
        INTO.put("wolves", dogs);   // the pack's wolves; the sapient alphas talk instead (`09d` §1)
        INTO.put("radmie", new Into("Radmie", 3, 3));
        INTO.put("trhac", new Into("Trhač", 3, 3));
        INTO.put("krtek", krtek);
        INTO.put("krtek-old", krtek);
        INTO.put("ropak", new Into("Ropák", 3, 3));
        INTO.put("tigers", new Into("Tigers", 3, 3));
        INTO.put("deer2", new Into("Two-headed deer", 4, 1));
        INTO.put("copperfox", new Into("Copper foxes", 4, 1));
        INTO.put("lockraccoon", new Into("Lock raccoons", 4, 1));
        INTO.put("eagleowl", new Into("Eagle-owls", 4, 1));
        INTO.put("spider", new Into("Silk spiders", 4, 1));
        for (String k : List.of("hounds", "hound_taser", "hound_hell", "hound_ghost", "hound_howler", "hound_armoured")) INTO.put(k, hounds);
        INTO.put("guardgeese", new Into(Geese.NAME, Geese.TIER, Geese.RARITY));
    }

    /** Two dogs guard what a flock of {@link Geese#FLOCK} geese does (a pair of livestock guardian dogs a flock, real) [EXAMPLE]. */
    static final int DOG_PAIR = 2;

    static Into into(String foeKey) { return foeKey == null ? null : INTO.get(foeKey); }

    static boolean tamable(String foeKey) { return into(foeKey) != null; }

    /** Its need to be caught and tamed: by its strength (its kill XP), {@link Rules#tameNeed}. */
    static int need(String foeKey) {
        long xp = Arena.xpOfKey(foeKey);
        return Rules.tameNeed(Math.max(0, xp));
    }

    static String name(String foeKey) {
        Arena.Foe f = Arena.FOES.get(foeKey);
        return f == null ? foeKey : f.name();
    }

    /** The dogs in the base (Livestock II R2: only they). */
    static int dogs(Base b) { return b == null ? 0 : b.count("Livestock", 2, 2); }

    /** The share of the night's predators and pests the base's guard keeps off: the geese (a flock of 10) and the dogs (a pair). */
    static double guard(Base b) { return Math.min(1, Geese.atBase(b) / (double) Geese.FLOCK + dogs(b) / (double) DOG_PAIR); }

    // ------------------------------------------------------------------ taken alive
    /** One taken alive goes to the base bound, waiting to be tamed. */
    static String bind(Production pr, String foeKey) {
        if (!tamable(foeKey) || pr == null) return "! it cannot be tamed";
        Production.Bound b = new Production.Bound();
        b.key = foeKey;
        b.name = name(foeKey);
        pr.bound.add(b);
        pr.save();
        return b.name + " goes to the base bound: tame it there (Actions: Wild animals, Biology " + need(foeKey) + ").";
    }

    /** The world-map kind's statblock key, if a single tamable animal (not one with its own way: the geese, the frogs, the bees). */
    static String meetingKey(Travel.Met m) {
        if (m == null || !m.e.type().equals("sight") || Geese.geese(m) || Dream.frogs(m) || Bees.colony(m)) return null;
        String k = m.e.kind().key();
        if (!k.startsWith("creature:")) return null;
        String f = k.substring(9);
        return tamable(f) ? f : null;
    }

    static void buttons(FalloutakPlugin pl, Player p, Travel.Met m, List<Ui.Btn> b) {
        String k = meetingKey(m);
        if (k == null) return;
        b.add(btn("Catch a " + name(k).toLowerCase(Locale.ROOT) + " alive", "Survival " + need(k) + " (a check, by its strength); one try: "
                + "caught or not, the rest run; caught, it goes to the base bound", x -> { say(x, katch(pl, x, m)); Travel.menu(pl, x); }));
    }

    static String katch(FalloutakPlugin pl, Player p, Travel.Met m) {
        String k = meetingKey(m);
        if (k == null) return "! nothing to catch";
        Character c = pl.character(p);
        long surv = Math.round(c.skill("Survival"));
        int need = need(k);
        Travel.scene.remove(m);   // one try a meeting: the rest run
        if (surv < need) {
            pl.save(p.getUniqueId());
            return "Survival " + surv + " < " + need + ": the " + name(k).toLowerCase(Locale.ROOT) + " breaks away, the rest run.";
        }
        tellGm("taming: " + p.getName() + " caught a " + name(k) + " alive at a meeting");
        pl.save(p.getUniqueId());
        return "Survival " + surv + " ≥ " + need + ": you have a " + name(k).toLowerCase(Locale.ROOT) + " roped, alive. " + bind(pl.production, k);
    }

    // ------------------------------------------------------------------ tamed at the base
    /** Taming one bound animal by Biology {@code biology}: a check against its need. */
    static String tame(Production pr, Base base, int i, double biology) {
        if (pr == null || i < 0 || i >= pr.bound.size()) return "! no such animal";
        if (base == null) return "! no base";
        Production.Bound b = pr.bound.get(i);
        Into in = into(b.key);
        if (in == null) return "! it cannot be tamed";
        int need = need(b.key);
        long bio = Math.round(biology);
        if (bio < need) return "Biology " + bio + " < " + need + ": the " + b.name.toLowerCase(Locale.ROOT) + " will not take to you (a better tamer may).";
        pr.bound.remove(i);
        base.addUnits("Livestock", in.tier(), in.rarity(), 1, List.of(in.name()));
        pr.save();
        return "Biology " + bio + " ≥ " + need + ": the " + b.name.toLowerCase(Locale.ROOT) + " is tamed: " + in.name() + " (Livestock "
                + Rules.roman(in.tier()) + (in.rarity() > 1 ? " R" + in.rarity() : "") + ") in the base" + use(in) + ".";
    }

    /** What a tamed one is for, in a few words. */
    static String use(Into in) {
        return switch (in.name()) {
            case "Horses" -> ": the big stock, the antivenom's horse";
            case "Pigs", "Cattle" -> ": the big stock";
            case "Deer", "Mouflons" -> ": the enclosure (Breed deer in an enclosure)";
            case "Dogs" -> ": the guard (" + DOG_PAIR + " keep the night's predators and pests off)";
            case "Radmie" -> ": its venom drawn every three weeks (Milk a Radmie)";
            case "Silk spiders" -> ": its silk (Draw spider silk)";
            default -> in.tier() == 4 ? ": genetically modified, it needs the gene pens (its checks and its dose)" : ": kept caged";
        };
    }

    static String letGo(Production pr, int i) {
        if (pr == null || i < 0 || i >= pr.bound.size()) return "! no such animal";
        Production.Bound b = pr.bound.remove(i);
        pr.save();
        return "You let the " + b.name.toLowerCase(Locale.ROOT) + " go.";
    }

    /** The Actions menu's button while animals wait bound. */
    static List<Ui.Btn> actions(FalloutakPlugin pl, Player p) {
        List<Ui.Btn> b = new ArrayList<>();
        if (pl.production == null || pl.production.bound.isEmpty()) return b;
        b.add(btn("Wild animals, bound (" + pl.production.bound.size() + ")", "tame them (Biology by their strength) or let them go",
                x -> page(pl, x)));
        return b;
    }

    static void page(FalloutakPlugin pl, Player p) {
        Production pr = pl.production;
        Character c = pl.character(p);
        long bio = Math.round(c.skill("Biology"));
        List<Component> lines = new ArrayList<>();
        lines.add(line("Wild animals bound at the base, waiting to be tamed; your Biology " + bio + ".", NamedTextColor.WHITE));
        lines.add(line("Tamed, each goes into its row (the stronger, the harder to tame: a check, no roll).", NamedTextColor.GRAY));
        List<Ui.Btn> b = new ArrayList<>();
        for (int i = 0; i < pr.bound.size() && i < 12; i++) {
            Production.Bound a = pr.bound.get(i);
            Into in = into(a.key);
            int idx = i, need = need(a.key);
            b.add(btn("Tame the " + a.name.toLowerCase(Locale.ROOT) + " (Biology " + need + ")", (bio >= need ? "you can" : "beyond you")
                    + (in == null ? "" : ": into " + in.name() + use(in)), x -> { say(x, tame(pl.production, pl.base, idx, pl.character(x).skill("Biology"))); actionsBack(pl, x); }));
            b.add(btn("Let the " + a.name.toLowerCase(Locale.ROOT) + " go", "it runs off", x -> { say(x, letGo(pl.production, idx)); actionsBack(pl, x); }));
        }
        Menus.menu(p, "Wild animals, bound", lines, b, Menus::actions);
    }

    private static void actionsBack(FalloutakPlugin pl, Player p) {
        if (pl.production != null && !pl.production.bound.isEmpty()) page(pl, p);
        else Menus.actions(p);
    }
}
