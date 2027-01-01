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
 *   <li><b>A hidden quest's creature</b> with a "tame" way (the 244th: *"we already have rules for taming ... just reuse it"*): the same need calm (the quest's way) and in a fight; what comes of it is the quest's, no row of the store.</li>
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
        INTO.put("rats", new Into("Rats", 1, 1));   // the 283rd: one caught alive is the cage's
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
        INTO.put("leopards", new Into("Snow leopards", 3, 3));   // the 231st's two
        INTO.put("dambeaver", new Into("Dam beavers", 3, 3));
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

    /** What a tamed one becomes; null: not to be tamed (the sapient, a colony, the rabid: dead in days). */
    static Into into(String foeKey) { return foeKey == null ? null : INTO.get(foeKey); }

    static boolean tamable(String foeKey) { return into(foeKey) != null || Quests.tames(foeKey); }

    /** Its need to be caught and tamed: by its strength (its kill XP), {@link Rules#tameNeed}. */
    static int need(String foeKey) {
        long xp = Arena.xpOfKey(foeKey);
        return Rules.tameNeed(Math.max(0, xp));
    }

    static String name(String foeKey) {
        Arena.Foe f = Arena.statblock(foeKey);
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
    /** A fumble in the fight, at half its need: its to-hit from then on, the AP of its next turn [mine, EXAMPLE]. */
    static final int FURY = 20, FURY_AP = 4;
    static final double FIGHT_REACH = 3;

    /** RULED 12-08 (8) (*"others are a real beasts when trained to fight"*): what a wild one's training to fight takes over its taming ({@link Training}). */
    static final int TRAIN_MARGIN = 20;

    static int fightNeed(String foeKey) { return need(foeKey) + FIGHT_MARGIN; }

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

    /** The share of the night's predators and pests the base's guard keeps off: the geese (a flock of 10), the dogs (a pair), one taught to guard as two. */
    static double guard(Base b, Production p) { return Math.min(1, Geese.atBase(b) / (double) Geese.FLOCK + (dogs(b) + (p == null ? 0 : Training.guards(p)) + Programs.guards()) / DOG_PAIR); }

    // ------------------------------------------------------------------ taken alive
    /** One taken alive goes to the base bound, waiting to be tamed. */
    static String bind(Production pr, String foeKey) {
        if (into(foeKey) == null || pr == null) return "! it cannot be tamed";
        Production.Bound b = new Production.Bound();
        b.key = foeKey;
        b.name = name(foeKey);
        pr.bound.add(b);
        pr.save();
        return b.name + " goes to the base bound: tame it there (Actions: Wild animals, Biology " + need(foeKey) + ").";
    }

    /** A world-map kind's wild animal (its statblock key), or null: no person, robot or horror. */
    static String animal(String kind) { String f = kind != null && kind.startsWith("creature:") ? kind.substring(9) : null; return into(f) != null ? f : null; }

    /** The world-map kind's statblock key, if a single tamable animal (not one with its own way: the geese, the frogs, the bees). */
    static String meetingKey(Travel.Met m) {
        if (m == null || !m.e.type().equals("sight") || Geese.geese(m) || Dream.frogs(m) || Bees.colony(m)) return null;
        String k = m.e.kind().key();
        if (!k.startsWith("creature:")) return null;
        String f = k.substring(9);
        return into(f) != null ? f : null;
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
        Try.Roll roll = Try.at(c, sk, need);
        if (!roll.ok()) {
            pl.save(p.getUniqueId());
            return "The " + name(k).toLowerCase(Locale.ROOT) + " breaks away" + with + roll.text(skill) + ", the rest run.";
        }
        tellGm("taming: " + p.getName() + " caught a " + name(k) + " alive at a meeting" + with);
        Tracks.caught(1);   // the 231st: at a trail's end, one the fewer in that lair
        pl.save(p.getUniqueId());
        return "You have a " + name(k).toLowerCase(Locale.ROOT) + " held" + with + ", alive" + roll.text(skill) + ". " + bind(pl.production, k);
    }

    // ------------------------------------------------------------------ tamed in a fight (12-08 (8))
    /**
     * Tames an enemy animal in the fight by Biology against {@link #fightNeed} (below it a roll, the 255th: *"I would allow the taming for the players. Failing it always wastes at least the AP, and should have some critical failure penalities"*): it turns, fights for the party against its own
     * (an ally its group's AI drives), pays its kill XP, and after the fight goes to the base tamed into its row. Returns its text, or a
     * refusal ("!").
     */
    static String tameInFight(Battle.Target t, double biology, Character by, java.util.Random rnd) {
        if (t == null || t.dead || t.escaped || t.ally) return "! nothing to tame there";
        if (!tamable(t.foe)) return "! it cannot be tamed";
        int need = fightNeed(t.foe);
        long bio = Math.round(biology);
        if (t.maddened) return "! " + t.name + " sees nothing but red: not in this fight any more";
        Try.Roll roll = Try.at(by, bio, need, rnd);
        if (roll.fumble()) {   // it turns on him: the further beyond him, the worse
            t.maddened = true;
            int fury = (int) Math.round(roll.harm(FURY));
            t.skill += fury;
            t.rally += roll.steps(FURY_AP);
            return "! " + t.name + " goes mad at you" + roll.text("Biology") + ": +" + fury + " to hit for the rest of the fight, +" + roll.steps(FURY_AP) + " AP on its next turn, and nobody tames it here any more";
        }
        if (!roll.ok()) return "! " + t.name + " is too wild" + roll.text("Biology") + "; when calm, taken alive, it needs " + need(t.foe);
        t.ally = true;
        t.paid = true;
        t.tamed = true;
        t.talking = false;
        t.flees = false;
        t.group = Npcs.group(Npcs.Side.PARTY);
        return "In the middle of the fight" + roll.text("Biology") + " " + t.name + " comes to your hand and turns on its own. Tamed"
                + (into(t.foe) == null ? "." : ": after the fight it goes to the base (" + into(t.foe).name() + ").");
    }

    /** After a fight: the tamed ones alive go to the base into their rows (a fallen trained one: `Battle.checkOver`). */
    static List<String> afterFight(Base base, Battle.Fight f) {
        List<String> out = new ArrayList<>();
        if (f == null) return out;
        for (Battle.Target t : f.targets.values()) {
            if (t.ball != null) {   // the 236th: Kulička goes home with who called it
                Player m = org.bukkit.Bukkit.getPlayer(t.ball);
                if (!t.dead && m != null && Menus.pl != null) out.add(m.getName() + "'s: " + Capers.ball(Menus.pl, m, t.foe));
                continue;
            }
            if (t.tamed && !t.dead && base != null && into(t.foe) != null) {
                Into in = into(t.foe);
                base.addUnits("Livestock", in.tier(), in.rarity(), 1, List.of(in.name()));
                out.add(t.name + " (tamed in the fight) goes to the base: " + in.name());
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ tamed at the base
    /** Taming one bound animal by Biology {@code biology}: sure at its need, below it a roll ({@link Try}): failed, it wants a day's peace from him; a fumble, and it breaks loose and is gone. */
    static String tame(Production pr, Base base, int i, double biology, Character by) {
        if (pr == null || i < 0 || i >= pr.bound.size()) return "! no such animal";
        if (base == null) return "! no base";
        Production.Bound b = pr.bound.get(i);
        Into in = into(b.key);
        if (in == null) return "! it cannot be tamed";
        int need = need(b.key);
        long bio = Math.round(biology);
        String no = by == null ? "" : Try.again(by, "tame:" + b.key);
        if (!no.isEmpty()) return no;
        Try.Roll roll = Try.at(by, bio, need);
        if (!roll.ok()) {
            if (roll.fumble()) { pr.bound.remove(i); pr.save(); return "! the " + b.name.toLowerCase(Locale.ROOT) + " breaks loose and is gone" + roll.text("Biology") + "."; }
            if (by != null) Try.wait(by, "tame:" + b.key, 24);
            return "! the " + b.name.toLowerCase(Locale.ROOT) + " will not take to you" + roll.text("Biology") + ": again tomorrow, or a better tamer.";
        }
        pr.bound.remove(i);
        base.addUnits("Livestock", in.tier(), in.rarity(), 1, List.of(in.name()));
        pr.save();
        return "The " + b.name.toLowerCase(Locale.ROOT) + " is tamed" + roll.text("Biology") + ": " + in.name() + " (Livestock "
                + Rules.roman(in.tier()) + (in.rarity() > 1 ? " R" + in.rarity() : "") + ") in the base" + use(in) + ".";
    }

    /** What a tamed one is for, in a few words. */
    static String use(Into in) {
        return switch (in.name()) {
            case "Horses" -> ": the big stock, the antivenom's horse; taught, it pulls, carries or is ridden";
            case "Pigs", "Cattle" -> ": the big stock";
            case "Deer", "Mouflons", "Wild boar" -> ": the enclosure (Breed game in an enclosure)";
            case "Dogs", "Wolves" -> ": the guard (" + DOG_PAIR + " keep the night's predators and pests off)";
            case "Radmie" -> ": a lot of venom every three weeks (Milk a Radmie); taught, it fights for you";
            case "Trhač" -> ": its pollen, bristles and rapeseed oil (Harvest a Trhač); taught, it fights for you";
            case "Krtek", "Tigers" -> ": taught, it fights for you";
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

    /** The Actions menu's buttons: the animals bound. */
    static List<Ui.Btn> actions(FalloutakPlugin pl, Player p) {
        List<Ui.Btn> b = new ArrayList<>();
        if (pl.production != null && !pl.production.bound.isEmpty())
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
        lines.add(line("Tamed, each goes into its row (the stronger, the harder to tame: sure at its need, below it a roll; a fumble, and it is gone).", NamedTextColor.GRAY));
        List<Ui.Btn> b = new ArrayList<>();
        for (int i = 0; i < pr.bound.size() && i < 12; i++) {
            Production.Bound a = pr.bound.get(i);
            Into in = into(a.key);
            int idx = i, need = need(a.key);
            b.add(btn("Tame the " + a.name.toLowerCase(Locale.ROOT) + " (Biology " + need + ")", Try.odds(bio, need)
                    + (in == null ? "" : ": into " + in.name() + use(in)), x -> { say(x, tame(pl.production, pl.base, idx, pl.character(x).skill("Biology"), pl.character(x))); actionsBack(pl, x); }));
            b.add(btn("Let the " + a.name.toLowerCase(Locale.ROOT) + " go", "it runs off", x -> { say(x, letGo(pl.production, idx)); actionsBack(pl, x); }));
        }
        Menus.menu(p, "Wild animals, bound", lines, b, Menus::actions);
    }

    private static void actionsBack(FalloutakPlugin pl, Player p) {
        if (pl.production != null && !pl.production.bound.isEmpty()) page(pl, p);
        else Menus.actions(p);
    }
}
