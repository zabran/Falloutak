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
        INTO.put("boar", new Into("Wild boar", 3, 1));   // 12-08 (8): taming is not domestication: game in the enclosure, never pigs
        INTO.put("horses", new Into("Horses", 3, 2));
        INTO.put("roe", deer);
        INTO.put("deer", deer);
        INTO.put("mouflon", new Into("Mouflons", 3, 1));
        INTO.put("dogs", dogs);
        INTO.put("wolves", new Into("Wolves", 2, 2));   // 12-08 (8): wolves, beside the dogs; the sapient alphas talk instead (`09d` §1)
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

    /**
     * RULED 12-08 (8) (*"Catching them without equipment should be really hard"* · *"The nets or lasso could also be used."*): with a
     * lasso, a net or bolas in his pack he throws (the better of Survival and Throwing) against this share of the need [EXAMPLE].
     */
    static final double GEAR = 0.6;
    static final java.util.Set<String> CATCH_GEAR = java.util.Set.of("Lasso", "Net", "Bolas");

    /** RULED 12-08 (8) (*"one more riddiculous option for people with very high biology - taming animals during fight"*): its need in a
     *  fight, far over the calm one, and the AP it takes, within this reach [EXAMPLE]. */
    static final int FIGHT_MARGIN = 50, FIGHT_AP = 6;
    static final double FIGHT_REACH = 3;

    /** RULED 12-08 (8) (*"others are a real beasts when trained to fight"*): the big beasts a tamer trains to fight beside him, and the
     *  need over its taming's [EXAMPLE]; the Ropák makes diesel instead. */
    static final Map<String, String> WAR = new LinkedHashMap<>();
    static {
        WAR.put("Trhač", "trhac");
        WAR.put("Krtek", "krtek");
        WAR.put("Tigers", "tigers");
        WAR.put("Radmie", "radmie");
    }
    static final int TRAIN_MARGIN = 20;
    /** The lead he carries for a war beast: it walks beside him and comes into each fight. */
    static final String BEAST = "live:War ";

    static int fightNeed(String foeKey) { return need(foeKey) + FIGHT_MARGIN; }

    static int trainNeed(String name) { String k = WAR.get(name); return k == null ? Integer.MAX_VALUE : need(k) + TRAIN_MARGIN; }

    /** The catch gear he carries (a lasso, a net, bolas), or null. */
    static String gear(Player p) {
        for (String id : Items.carried(p).keySet()) {
            Production.Design d = Items.made(id);
            if (d != null && CATCH_GEAR.contains(d.name)) return d.name;
        }
        return null;
    }

    /** The catch's need and skill: bare-handed Survival against the whole need, with gear the better of Survival and Throwing
     *  against {@link #GEAR} of it. */
    static int catchNeed(String foeKey, boolean gear) { return gear ? (int) Math.round(need(foeKey) * GEAR) : need(foeKey); }

    /** The dogs and the wolves in the base (Livestock II R2: only they). */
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
        String g = gear(p);
        b.add(btn("Catch a " + name(k).toLowerCase(Locale.ROOT) + " alive", (g == null ? "Survival " + catchNeed(k, false) + " bare-handed (a lasso, "
                + "a net or bolas: " + catchNeed(k, true) + ")" : "your " + g.toLowerCase(Locale.ROOT) + ": Survival or Throwing " + catchNeed(k, true))
                + " (a check, by its strength); one try: caught or not, the rest run; caught, it goes to the base bound",
                x -> { say(x, katch(pl, x, m)); Travel.menu(pl, x); }));
    }

    static String katch(FalloutakPlugin pl, Player p, Travel.Met m) {
        String k = meetingKey(m);
        if (k == null) return "! nothing to catch";
        Character c = pl.character(p);
        String g = gear(p);
        double throwing = Battle.weaponSkill(c, "Throwing");   // a combo: Athletics
        boolean thr = g != null && throwing > c.skill("Survival");
        String skill = thr ? "Throwing" : "Survival";
        long sk = Math.round(thr ? throwing : c.skill("Survival"));
        int need = catchNeed(k, g != null);
        Travel.scene.remove(m);   // one try a meeting: the rest run
        String with = g == null ? " bare-handed" : " with your " + g.toLowerCase(Locale.ROOT);
        if (sk < need) {
            pl.save(p.getUniqueId());
            return skill + " " + sk + " < " + need + with + ": the " + name(k).toLowerCase(Locale.ROOT) + " breaks away, the rest run.";
        }
        tellGm("taming: " + p.getName() + " caught a " + name(k) + " alive at a meeting" + with);
        pl.save(p.getUniqueId());
        return skill + " " + sk + " ≥ " + need + with + ": you have a " + name(k).toLowerCase(Locale.ROOT) + " held, alive. " + bind(pl.production, k);
    }

    // ------------------------------------------------------------------ tamed in a fight (12-08 (8))
    /**
     * Tames an enemy animal in the fight by Biology against {@link #fightNeed} (a check): it turns, fights for the party against its own
     * (an ally its group's AI drives), pays its kill XP, and after the fight goes to the base tamed into its row. Returns its text, or a
     * refusal ("!").
     */
    static String tameInFight(Battle.Target t, double biology) {
        if (t == null || t.dead || t.escaped || t.ally) return "! nothing to tame there";
        if (!tamable(t.foe)) return "! it cannot be tamed";
        int need = fightNeed(t.foe);
        long bio = Math.round(biology);
        if (bio < need) return "! Biology " + bio + " < " + need + ": too wild in a fight (" + need(t.foe) + " when calm, taken alive)";
        t.ally = true;
        t.paid = true;
        t.tamed = true;
        t.talking = false;
        t.flees = false;
        t.group = Npcs.group(Npcs.Side.PARTY);
        return "Biology " + bio + " ≥ " + need + ": in the middle of the fight " + t.name + " comes to your hand and turns on its own. Tamed: "
                + "after the fight it goes to the base (" + into(t.foe).name() + ").";
    }

    /** After a fight: the tamed ones alive go to the base into their rows (a fallen war beast: `Battle.checkOver`, from his saved gear). */
    static List<String> afterFight(Base base, Battle.Fight f) {
        List<String> out = new ArrayList<>();
        if (f == null) return out;
        for (Battle.Target t : f.targets.values()) {
            if (t.tamed && !t.dead && base != null && into(t.foe) != null) {
                Into in = into(t.foe);
                base.addUnits("Livestock", in.tier(), in.rarity(), 1, List.of(in.name()));
                out.add(t.name + " (tamed in the fight) goes to the base: " + in.name());
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ the war beasts (12-08 (8))
    static String beastName(String foeKey) {
        for (Map.Entry<String, String> e : WAR.entrySet()) if (e.getValue().equals(foeKey) || ("krtek".equals(e.getValue()) && "krtek-old".equals(foeKey))) return e.getKey();
        return null;
    }

    /** The war beasts the base holds that he could train and take along: a name tamed (open) and a unit of its row. */
    static List<String> trainable(Base base) {
        List<String> l = new ArrayList<>();
        if (base == null || base.count("Livestock", 3, 3) <= 0) return l;
        for (String n : WAR.keySet()) if (base.unlockedName(n)) l.add(n);
        return l;
    }

    /** Trains one of the base's tamed big beasts to fight and takes it along: Biology against {@link #trainNeed} (a check). */
    static String trainAndTake(Base base, Player p, String name, double biology) {
        if (!WAR.containsKey(name)) return "! not a beast to fight";
        if (base == null || !base.unlockedName(name) || base.count("Livestock", 3, 3) <= 0) return "! no tamed " + name.toLowerCase(Locale.ROOT) + " in the base";
        int need = trainNeed(name);
        long bio = Math.round(biology);
        if (bio < need) return "! Biology " + bio + " < " + need + ": it will not fight at your word";
        base.takeUnits("Livestock", 3, 3, 1);
        Items.give(p, BEAST + name, 1);
        return "Biology " + bio + " ≥ " + need + ": your war " + name.toLowerCase(Locale.ROOT) + " walks beside you and comes into each fight on your "
                + "side (its lead in your pack); send it home from the Actions menu.";
    }

    static String sendHome(Base base, Player p, String name) {
        if (base == null) return "! no base";
        if (!Items.take(p, BEAST + name)) return "! no war " + name.toLowerCase(Locale.ROOT) + " with you";
        Into in = into(WAR.get(name));
        base.addUnits("Livestock", in.tier(), in.rarity(), 1, List.of(in.name()));
        return "Your war " + name.toLowerCase(Locale.ROOT) + " goes back to the base.";
    }

    /** The war beasts he leads (their names). */
    static List<String> leads(Player p) { return leads(p.getInventory().getContents()); }

    /** ... in these items (in a fight: his saved gear). */
    static List<String> leads(org.bukkit.inventory.ItemStack[] items) {
        List<String> l = new ArrayList<>();
        for (org.bukkit.inventory.ItemStack it : items) {
            String id = Items.id(it);
            if (id != null && id.startsWith(BEAST)) for (int i = 0; i < it.getAmount(); i++) l.add(id.substring(BEAST.length()));
        }
        return l;
    }

    /** A fallen war beast's lead out of these items (his saved gear); false if none. */
    static boolean dropLead(org.bukkit.inventory.ItemStack[] items, String name) {
        for (int i = 0; i < items.length; i++)
            if ((BEAST + name).equals(Items.id(items[i]))) {
                if (items[i].getAmount() > 1) items[i].setAmount(items[i].getAmount() - 1);
                else items[i] = null;
                return true;
            }
        return false;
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
            case "Deer", "Mouflons", "Wild boar" -> ": the enclosure (Breed game in an enclosure)";
            case "Dogs", "Wolves" -> ": the guard (" + DOG_PAIR + " keep the night's predators and pests off)";
            case "Radmie" -> ": a lot of venom every three weeks (Milk a Radmie); trained, it fights for you";
            case "Trhač" -> ": its pollen, bristles and rapeseed oil (Harvest a Trhač); trained, it fights for you";
            case "Krtek", "Tigers" -> ": trained, it fights for you";
            case "Ropák" -> ": diesel from scrap plastics (Feed a Ropák scrap plastics)";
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

    /** The Actions menu's buttons: the animals bound, the war beasts to train or led. */
    static List<Ui.Btn> actions(FalloutakPlugin pl, Player p) {
        List<Ui.Btn> b = new ArrayList<>();
        if (pl.production != null && !pl.production.bound.isEmpty())
            b.add(btn("Wild animals, bound (" + pl.production.bound.size() + ")", "tame them (Biology by their strength) or let them go",
                    x -> page(pl, x)));
        if (!trainable(pl.base).isEmpty() || !leads(p).isEmpty())
            b.add(btn("War beasts" + (leads(p).isEmpty() ? "" : " (" + leads(p).size() + " with you)"), "train a tamed big beast to fight beside you, "
                    + "or send yours home", x -> beastsPage(pl, x)));
        return b;
    }

    static void beastsPage(FalloutakPlugin pl, Player p) {
        long bio = Math.round(pl.character(p).skill("Biology"));
        List<Component> lines = new ArrayList<>();
        lines.add(line("The big beasts tamed in the base fight beside their trainer; your Biology " + bio + ".", NamedTextColor.WHITE));
        lines.add(line("Trained, it walks with you and comes into each fight on your side; fallen, it is gone.", NamedTextColor.GRAY));
        List<Ui.Btn> b = new ArrayList<>();
        for (String n : trainable(pl.base))
            b.add(btn("Train a " + n.toLowerCase(Locale.ROOT) + " and take it along (Biology " + trainNeed(n) + ")", bio >= trainNeed(n) ? "you can" : "beyond you",
                    x -> { say(x, trainAndTake(pl.base, x, n, pl.character(x).skill("Biology"))); pl.save(x.getUniqueId()); beastsPage(pl, x); }));
        for (String n : new java.util.LinkedHashSet<>(leads(p)))
            b.add(btn("Send your war " + n.toLowerCase(Locale.ROOT) + " home", "back into the base", x -> { say(x, sendHome(pl.base, x, n)); pl.save(x.getUniqueId()); beastsPage(pl, x); }));
        Menus.menu(p, "War beasts", lines, b, Menus::actions);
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
