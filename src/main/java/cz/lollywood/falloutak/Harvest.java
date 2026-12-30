package cz.lollywood.falloutak;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.StringJoiner;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.IntSupplier;
import org.bukkit.entity.Player;

/**
 * ONE WAY TO TAKE A BODY APART (the 214th, Marek 12-26: *"We should just use one extraction system for every creature, all with useble harvestable products. Also, implants should be recoverable."*).
 * Whatever lies on the field and is of flesh, a man, a deer or a giant tick, gives by the same rules; what it holds is its statblock's ({@link Arena.Foe}: kilograms of meat, hides, parts):
 * <ul>
 *   <li><b>by the knife</b> ({@link #knife}: Survival or Biology, whichever is better), one cut a body, with a priority ({@link Loot.Focus}): the meat and its fat by the share the skill
 *       reaches; the innards and the blood of it ({@value #INNARDS} of the meat's weight, from {@value #INNARDS_NEED}); the hide, the sinew, the bones and the kind's own parts, each at its need;</li>
 *   <li><b>by a surgeon's hand</b> (Medicine): the tissue sample; of a man his blood in bags, his organs in cold boxes, and <b>his implants</b> ({@link #implant}): no need to reach, but a
 *       poor hand spoils them ({@link Rules#salvageLoss}, the players' own rule since 11-18);</li>
 *   <li><b>who has metal in him</b>: {@link #odds} of a hundred of his kind, most of it today's ({@link #METAL}); what gives armour or eyes gives it to him in the fight too;</li>
 *   <li><i>Nothing Wasted</i>: nothing is put first, all of it is; {@value #MORE} times as much of everything, twice the glands and the blood, in half the time; <i>Hunter</i> and a lucky
 *       <i>Double Loot</i> twice the lot.</li>
 * </ul>
 * [the innards' share, the odds and the mix mine, EXAMPLE; a pig of 120 kg gives some 5 kg of innards and 4 litres of blood beside 55 kg of meat [real]]
 */
final class Harvest {
    private Harvest() {}

    static final double INNARDS = 0.17, MORE = 1.25;
    static final int INNARDS_NEED = 20;
    static final String PERK = "Nothing Wasted";

    /** The knife's skill: who hunts and who breeds both know where to cut. */
    static double knife(Character c) { return Math.max(c.skill("Survival"), c.skill("Biology")); }

    /** What a body holds, a man's or a beast's. */
    record Carcass(String foe, boolean person, double kg, int hides, List<Arena.Part> parts, boolean innards) {
        static Carcass of(Loot.Body x) {
            return x.person ? man(x.foe, java.util.Collections.disjoint(x.organs, INSIDE)) : new Carcass(x.foe, false, x.meatKg, x.hides, Loot.parts(x), true);
        }
        static Carcass man(String foe, boolean innards) { return new Carcass(foe, true, Flesh.KG, 1, List.of(), innards); }
        boolean anything() { return kg > 0 || hides > 0 || !parts.isEmpty(); }
    }

    /** Taken for the living, they are not among the innards. */
    static final List<String> INSIDE = List.of("kidney", "liver", "heart", "lungs");

    static String meat(Carcass x) {
        if (x.person) return Flesh.CLEAN_FED.contains(x.foe) ? Flesh.CLEAN : Flesh.RAW;
        Arena.Foe f = Arena.FOES.get(x.foe);
        return f == null ? "Raw meat" : f.meat();
    }

    /** Clean meat's fat is clean (87th), the rest raw. */
    static String fat(Carcass x) { String m = meat(x); return m.equals("Clean meat") || m.equals(Flesh.CLEAN) ? "Clean fat" : "Raw fat"; }

    static int need(int base, Loot.Focus own, Loot.Focus focus, boolean whole) { return whole ? base - Loot.FOCUS : Loot.need(base, own, focus); }

    /**
     * The one law of what comes off a body. {@code skill} the knife's (a part names its own; Survival or Biology is the knife's), {@code times} Hunter's and the luck's; {@code lost} says
     * what the hand did not reach. Returns the hardest need met.
     */
    static int take(Carcass x, java.util.function.ToDoubleFunction<String> skill, Loot.Focus focus, boolean whole, int times, List<Flesh.Piece> out, List<String> lost) { return take(x, skill, focus, whole, times, out, lost, null); }

    /** {@code by}: who cuts now: each part beyond his hand is a roll of its own ({@link Try}), spoiled when it fails; null: only looked at, {@code lost} tells the odds. */
    static int take(Carcass x, java.util.function.ToDoubleFunction<String> skill, Loot.Focus focus, boolean whole, int times, List<Flesh.Piece> out, List<String> lost, Character by) {
        double k = skill.applyAsDouble("knife"), more = times * (whole ? MORE : 1);
        boolean fragile = x.parts.stream().anyMatch(Arena.Part::fragile);
        double share = Loot.meatShare(k, whole ? Loot.Focus.MEAT : focus, fragile);
        int hardest = 0, tk = Units.k("Textile", 1);
        int meat = (int) Math.round(x.kg * 2 * share * more), fat = (int) Math.round(x.kg * Loot.FAT_SHARE * 2 * share * more);
        if (x.kg > 0 && x.innards) {
            int n = need(INNARDS_NEED, Loot.Focus.PARTS, focus, whole);
            if (reached(by, k, n, "the innards and the blood", lost)) { meat += (int) Math.round(x.kg * 2 * INNARDS * more); hardest = Math.max(hardest, n); }
        }
        if (meat > 0) out.add(Flesh.piece("Food", meat(x), meat));
        if (fat > 0) out.add(Flesh.piece("Food", fat(x), fat));
        String skin = x.person ? "the skin" : "the hide";
        if (x.hides > 0) {
            hardest = Math.max(hardest, one(k, need(Loot.HIDE_NEED, Loot.Focus.HIDE, focus, whole), skin, Flesh.piece("Textile", "Raw hide", (int) Math.round(x.hides * tk * more)), out, lost, by));
            hardest = Math.max(hardest, one(k, need(Loot.SINEW_NEED, Loot.Focus.HIDE, focus, whole), "the sinew", Flesh.piece("Textile", "Sinew", (int) Math.round(x.hides * tk * more)), out, lost, by));
        }
        if (x.kg > 0) hardest = Math.max(hardest, one(k, need(Loot.BONES_NEED, Loot.Focus.PARTS, focus, whole), "the bones", Flesh.piece("Chemicals", "Bones", Math.max(1, (int) Math.round(x.kg / 20 * more))), out, lost, by));
        for (Arena.Part pt : x.parts) {
            double lv = skillOf(pt, skill);
            int n = need(pt.need(), Loot.Focus.PARTS, focus, whole), first = pt.need() + 2 * Loot.OFF_FOCUS;
            if (pt.fragile() && !whole && focus != Loot.Focus.PARTS && lv < first) { lost.add(pt.name() + " (ruptured: put it first, or " + first + ")"); continue; }
            boolean gland = whole && (pt.row().equals("Chemicals") || pt.row().equals("Fuel"));
            hardest = Math.max(hardest, one(lv, n, pt.name(), new Flesh.Piece(pt.row(), pt.tier(), pt.rarity(), pt.name(), (int) Math.round(pt.count() * times * (gland ? 2 : whole ? MORE : 1))), out, lost, by));
        }
        return hardest;
    }

    private static double skillOf(Arena.Part pt, java.util.function.ToDoubleFunction<String> skill) {
        return skill.applyAsDouble(pt.skill().equals("Survival") || pt.skill().equals("Biology") ? "knife" : pt.skill());
    }

    /** Does this hand get it: at its need surely, below it by a roll. */
    private static boolean reached(Character by, double have, int need, String what, List<String> lost) {
        if (have >= need) return true;
        if (by == null) { lost.add(what + " (" + need + ": " + Try.odds(have, need) + ")"); return false; }
        Try.Roll r = Try.at(by, have, need);
        if (!r.ok()) lost.add(what + " (" + need + ": rolled " + r.d100() + " at " + Math.round(r.chance()) + " %)");
        return r.ok();
    }

    private static int one(double have, int need, String what, Flesh.Piece p, List<Flesh.Piece> out, List<String> lost, Character by) {
        if (!reached(by, have, need, what, lost)) return 0;
        if (p.count() > 0) out.add(p);
        return need;
    }

    static java.util.function.ToDoubleFunction<String> hand(Character c) { return s -> s.equals("knife") ? knife(c) : c.skill(s); }

    /** The menu's line before the first cut: everything it holds and what this hand reaches. */
    static String preview(Character c, Carcass x) {
        List<Flesh.Piece> got = new ArrayList<>();
        List<String> lost = new ArrayList<>();
        take(x, hand(c), null, c.hasPerk(PERK), c.hasPerk("Hunter") && !x.person ? 2 : 1, got, lost);
        return "Taking " + (x.person ? "him" : "it") + " apart (your knife " + Math.round(knife(c)) + ", the better of Survival and Biology): " + (got.isEmpty() ? "nothing" : Flesh.list(got))
                + (lost.isEmpty() ? "" : "; beyond you, by luck only: " + String.join(", ", lost)) + ".";
    }

    /** One cut, once a body. */
    static String cut(FalloutakPlugin pl, Player p, Loot.Body x, Loot.Focus focus) {
        Carcass k = Carcass.of(x);
        if (x.machine || x.butchered || !k.anything() || x.person && !x.dead) return x.person ? "! nobody to cut up" : "! nothing to butcher";
        x.butchered = x.dead = true;
        if (!x.person) WildGenes.had(pl.base, x.foe);
        Character c = pl.character(p);
        boolean whole = c.hasPerk(PERK);
        int times = (c.hasPerk("Hunter") && !x.person ? 2 : 1) * (Feats.doubleLoot(c) ? 2 : 1);   // TODO 58: Double Loot
        List<Flesh.Piece> got = new ArrayList<>();
        List<String> lost = new ArrayList<>();
        int hardest = Math.max(10, take(k, hand(c), focus, whole, times, got, lost, c));
        for (Flesh.Piece g : got) Loot.give(p, Arena.stacks(Items.storeId(g.type(), g.tier(), g.rarity(), g.name()), g.count()));
        String xp = got.isEmpty() ? "" : " " + pl.roster.award(p, hardest, (x.person ? "a dead man taken apart" : "butchered " + x.name) + " (the knife's check, difficulty " + hardest + ")");
        String passed = Hud.pass(c, minutes(k, focus, whole));
        return (x.person ? "You do it quickly, and you do not look at the face: " : "You butcher " + x.name + (whole || focus == null ? "" : " (" + focus.name().toLowerCase(java.util.Locale.ROOT) + " first)")
                + ", your knife " + Math.round(knife(c)) + ": ") + (got.isEmpty() ? "nothing usable" : Flesh.list(got)) + "." + (lost.isEmpty() ? "" : " Lost: " + String.join(", ", lost) + ".") + xp
                + (x.person || SAPIENT.contains(x.foe) ? Flesh.seen(p, c) : "") + (passed == null ? "" : " " + passed);
    }

    /** They speak and think: whoever sees one cut up does not forget it either. */
    static final java.util.Set<String> SAPIENT = java.util.Set.of("myvalove");

    static double minutes(Carcass x, Loot.Focus focus, boolean whole) {
        return whole ? (20 + x.kg) / 2 : 20 + x.kg * (focus == Loot.Focus.MEAT ? 0.5 : 1) + (focus == Loot.Focus.HIDE ? 20 : focus == Loot.Focus.PARTS ? 15 : 0);
    }

    // ------------------------------------------------------------------ the implants
    /** One in a body: its name, its tier, how worn it is. */
    record Metal(String name, int tier, int condition) {
        String text() { return name + " " + Rules.roman(tier) + " (" + condition + " %)"; }
    }

    /** What people carry in them after 2046, by how common it is: today's mature devices and the fashion, a few of the 2040s'. */
    static final List<Metal> METAL = List.of(new Metal("RFID Chip", 2, 20), new Metal("Subdermal Studs", 2, 12), new Metal("Light under the Skin", 2, 8), new Metal("Bone-Conduction Earpiece", 2, 6),
            new Metal("Bone Lacing", 2, 14), new Metal("Defibrillator", 2, 10), new Metal("Audio Implant", 2, 10), new Metal("Cyber Eyes", 3, 5), new Metal("Dermal Weave", 3, 5), new Metal("Subdermal Plating", 3, 4),
            new Metal("Lung Filter", 3, 2), new Metal("Blood Scrubber", 3, 2), new Metal("Dermal Weave", 4, 1), new Metal("Subdermal Plating", 4, 1));

    /** The d100 behind it; a test that does not ask for it sets {@link Feats#SILENT}. */
    static IntSupplier dice = Feats.REAL;

    /** How many of a hundred have one: the League's army is poor, the road's traders are not. */
    static int odds(String foe) { return switch (foe) { case "trader" -> 20; case "patrol" -> 15; case "league" -> 8; default -> 12; }; }

    /** Drawn for a person as he steps on the field; its armour is his too. */
    static void fit(Battle.Target t) {
        if (t == null || !Loot.PEOPLE.contains(t.foe) || dice.getAsInt() > odds(t.foe)) return;
        fit(t, draw(ThreadLocalRandom.current()));
    }

    static Metal draw(Random r) {
        int sum = 0;
        for (Metal m : METAL) sum += m.condition;   // here: how common it is
        int u = r.nextInt(sum);
        for (Metal m : METAL) { u -= m.condition; if (u < 0) return new Metal(m.name, m.tier, 40 + r.nextInt(51)); }
        return METAL.get(0);
    }

    static void fit(Battle.Target t, Metal m) {
        t.metal = List.of(m);
        Data.Implant im = Data.IMPLANTS.get(m.name);
        Data.Implant.At at = im == null ? null : im.at(m.tier);
        if (at == null || t.partDt == null) return;
        int dt = at.other().getOrDefault("dt", 0.0).intValue();
        double dr = at.other().getOrDefault("dr", 0.0) / 100;
        t.partDt = t.partDt.clone();
        t.partDr = t.partDr.clone();
        for (int i = 0; i < t.partDt.length; i++) { t.partDt[i] += dt; t.partDr[i] = Math.min(0.9, t.partDr[i] + dr); }
    }

    /** What is left of it after this surgeon's hand. */
    static int left(Metal m, double medicine) { return (int) Math.max(0, Math.round(m.condition - Rules.salvageLoss(medicine))); }

    static String itemId(Metal m, int condition) { return "implant:" + m.name + "|" + m.tier + "|" + condition; }

    static final int MINUTES = 40;

    static String implant(FalloutakPlugin pl, Player p, Loot.Body x, Metal m) {
        if (!x.metal.contains(m) || !x.dead) return "! nothing of the kind to take out";
        x.metal.remove(m);
        Character c = pl.character(p);
        String s = out(p, c, m);
        String passed = Hud.pass(c, MINUTES);
        return s + (passed == null ? "" : " " + passed);
    }

    private static String out(Player p, Character c, Metal m) {
        long med = Math.round(c.skill("Medicine"));
        int left = left(m, med);
        if (left <= 0) return "The " + m.name + " " + Rules.roman(m.tier) + " comes out in pieces (Medicine " + med + ").";
        Loot.give(p, List.of(Items.make(itemId(m, left), 1)));
        return "The " + m.name + " " + Rules.roman(m.tier) + " is out, at " + left + " % (it was at " + m.condition + ", your Medicine " + med + ").";
    }

    /** A captive's: on the operating table, with the rest of him ({@link Flesh#harvest}). */
    static String all(Player p, Character c, List<Metal> l) {
        StringJoiner j = new StringJoiner(" ");
        for (Metal m : l) j.add(out(p, c, m));
        return j.toString();
    }

    // ------------------------------------------------------------------ an implant's item: implant:<name>[|tier[|condition]]
    static String nameOf(String key) { return key.replaceAll("\\|.*", ""); }

    static int tierOf(String key) { String[] s = key.split("\\|"); return s.length > 1 ? Integer.parseInt(s[1]) : 4; }

    static int conditionOf(String key) { String[] s = key.split("\\|"); return s.length > 2 ? Integer.parseInt(s[2]) : 100; }

    /** An operation fitted it: it is in him as worn as it came. */
    static void worn(Character c, String name, int condition) {
        if (condition >= 100) return;
        for (int i = c.effects.size() - 1; i >= 0; i--) {
            Character.Effect e = c.effects.get(i);
            if (e.source().equals("implant") && e.name().startsWith(name)) { c.effects.set(i, e.withCondition(condition)); return; }
        }
    }
}
