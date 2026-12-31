package cz.lollywood.falloutak;

import java.util.Random;

/**
 * AN ACTION TRIED WITH LESS THAN IT NEEDS (TODO 61, `02-CHARACTER` §3, RULED 11-29: *"for most player actions, players should have chance to try if they need to"*; *"make them into roll below the check"*): at the need it
 * is sure and nothing is rolled ({@link Rules#criticalChance}); below it a d100 at score ÷ need, with the hand's luck in it ({@link Feats#passes}: *Lucky Break*). A failure costs what the action uses or the time it takes; the
 * further under the need, the more of the failures are a FUMBLE and the worse it is (12-30: *"The less competent, the worse consequences"*; {@link Rules#fumbled}, {@link Roll#harm}), its harm named by the action [mine, EXAMPLE]. Never for a recipe's or a project's need, nor for a passive comparison (an ear, an eye, a
 * fall): those stay as they are.
 */
final class Try {
    private Try() {}

    /** The dice of an action whose rule has none of its own (a test may fix them). */
    static Random dice = new Random();

    /** A failed talk, leave, quest's check: the same one may try again after so many days (as a long talk with a group, {@link ShelterPeople#WEEK}). */
    static final int WEEK = 7;
    /** A fumble's harm at half the need: the revival's Pain, a vein's blood in % of the whole. */
    static final double PAIN = 30, VEIN = 5;

    record Roll(double score, double need, double chance, int d100, boolean ok, boolean fumble) {
        boolean sure() { return d100 == 0; }
        /** A fumble's harm, {@code half} at half the need: next to nothing just under it, twice as much from who knows nothing. */
        double harm(double half) { return 2 * half * Rules.depth(chance); }
        /** The same in whole steps, at least one. */
        int steps(int half) { return Math.max(1, (int) Math.round(harm(half))); }
        /** " (Medicine 15 of 20: a roll at 75 %, rolled 82)" */
        String text(String skill) { return " (" + skill + " " + Math.round(score) + " of " + Txt.f(need) + (sure() ? "" : ": a roll at " + Math.round(chance) + " %, rolled " + d100 + (ok && d100 > chance ? ", and luck" : "")) + ")"; }
    }

    static Roll at(Character by, double score, double need, Random rnd) {
        double ch = Rules.criticalChance(score, need);
        if (Rules.sure(ch)) return new Roll(score, need, 100, 0, true, false);
        int d = 1 + rnd.nextInt(100);
        boolean ok = Feats.passes(by == null ? Feats.hand : by, d, ch);
        return new Roll(score, need, ch, d, ok, !ok && Rules.fumbled(1 + rnd.nextInt(100), ch));
    }

    static Roll at(Character by, double score, double need) { return at(by, score, need, dice); }

    /** What a button promises: "sure", or its chance. */
    static String odds(double score, double need) {
        double ch = Rules.criticalChance(score, need);
        return Rules.sure(ch) ? "sure, no roll" : "a roll at " + Math.round(ch) + " %";
    }

    // ------------------------------------------------------------------ a try that uses nothing up takes its time
    /** Why this is not tried again yet on him: "" or "! ...". */
    static String again(Character on, String what) {
        double left = on.tries.getOrDefault(what, -1e9) - on.now();
        return left <= 1e-9 ? "" : "! it was just tried: again in " + (left >= 48 ? Txt.f(Math.ceil(left / 24)) + " days" : left >= 1 ? Txt.f(Math.ceil(left)) + " h" : Txt.f(Math.ceil(left * 60)) + (left * 60 <= 1 ? " minute" : " minutes"));
    }

    static void wait(Character on, String what, double hours) { on.tries.entrySet().removeIf(t -> t.getValue() <= on.now() && !t.getKey().startsWith("gift:")); on.tries.put(what, on.now() + hours); }

    // ------------------------------------------------------------------ the harms
    static String pain(Character t, Roll r) {
        double p = Math.round(r.harm(PAIN));
        t.survival.put(Rules.Stat.PAIN, Math.min(100, t.survival.getOrDefault(Rules.Stat.PAIN, 0.0) + p));
        return "Pain +" + Txt.f(p);
    }

    static String vein(Character t, Roll r) {
        double max = t.max(Rules.Stat.BLOOD), v = Math.round(10 * r.harm(VEIN)) / 10.0;
        t.survival.put(Rules.Stat.BLOOD, Math.max(0, t.survival.getOrDefault(Rules.Stat.BLOOD, max) - v / 100 * max));
        return "the vein torn, Blood −" + Txt.f(v) + " %";
    }

    /** A carer's day beside a sick man, tried under its need: "" when it is done well, else why it is not. */
    static String tending(Character sick, Character carer, double medicine, double need) {
        String no = again(sick, "tending");
        if (!no.isEmpty()) return no;
        Roll r = at(carer, medicine, need);
        if (r.ok()) return "";
        wait(sick, "tending", 6);
        return "! " + (carer == null ? "the carer" : carer.name) + " does it badly" + r.text("Medicine") + ": nothing is helped; again in 6 h";
    }
}
