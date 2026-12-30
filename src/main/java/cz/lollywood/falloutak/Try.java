package cz.lollywood.falloutak;

import java.util.Random;

/**
 * AN ACTION TRIED WITH LESS THAN IT NEEDS (TODO 61, `02-CHARACTER` §3, RULED 11-29: *"for most player actions, players should have chance to try if they need to"*; *"make them into roll below the check"*): at the need it
 * is sure and nothing is rolled ({@link Rules#criticalChance}); below it a d100 at score ÷ need, with the hand's luck in it ({@link Feats#passes}: *Lucky Break*). A failure costs what the action uses or the time it takes; three
 * failures in ten are a FUMBLE, by the revival's own table ({@link Rules#revivalFailure}), whose harm the action names [mine, EXAMPLE]. Never for a recipe's or a project's need, nor for a passive comparison (an ear, an eye, a
 * fall): those stay as they are.
 */
final class Try {
    private Try() {}

    /** The dice of an action whose rule has none of its own (a test may fix them). */
    static Random dice = new Random();

    /** A failed talk, leave, quest's check: the same one may try again after so many days (as a long talk with a group, {@link ShelterPeople#WEEK}). */
    static final int WEEK = 7;
    /** A fumble's harm where it hurts him: the revival's Pain, a vein's blood in % of the whole. */
    static final double PAIN = 30, VEIN = 5;

    record Roll(double score, double need, double chance, int d100, boolean ok, boolean fumble) {
        boolean sure() { return d100 == 0; }
        /** " (Medicine 15 of 20: a roll at 75 %, rolled 82)" */
        String text(String skill) { return " (" + skill + " " + Math.round(score) + " of " + Txt.f(need) + (sure() ? "" : ": a roll at " + Math.round(chance) + " %, rolled " + d100 + (ok && d100 > chance ? ", and luck" : "")) + ")"; }
    }

    static Roll at(Character by, double score, double need, Random rnd) {
        double ch = Rules.criticalChance(score, need);
        if (Rules.sure(ch)) return new Roll(score, need, 100, 0, true, false);
        int d = 1 + rnd.nextInt(100);
        boolean ok = Feats.passes(by == null ? Feats.hand : by, d, ch);
        return new Roll(score, need, ch, d, ok, !ok && !Rules.revivalFailure(1 + rnd.nextInt(100), score).equals("minor"));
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

    static void wait(Character on, String what, double hours) { on.tries.values().removeIf(t -> t <= on.now()); on.tries.put(what, on.now() + hours); }

    // ------------------------------------------------------------------ the harms
    static String pain(Character t) {
        t.survival.put(Rules.Stat.PAIN, Math.min(100, t.survival.getOrDefault(Rules.Stat.PAIN, 0.0) + PAIN));
        return "Pain +" + Txt.f(PAIN);
    }

    static String vein(Character t) {
        double max = t.max(Rules.Stat.BLOOD);
        t.survival.put(Rules.Stat.BLOOD, Math.max(0, t.survival.getOrDefault(Rules.Stat.BLOOD, max) - VEIN / 100 * max));
        return "the vein torn, Blood −" + Txt.f(VEIN) + " %";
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
