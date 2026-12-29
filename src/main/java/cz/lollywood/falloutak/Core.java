package cz.lollywood.falloutak;

import com.google.gson.JsonObject;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * A BODY THAT BURNS WHAT RADIATION IT HAS TAKEN IN (the 242nd). A statblock's {@code core} ({@link Spec}); only the private quests' creatures have one. At the start of its turn:
 * <ul>
 * <li>hurt, it mends a share of its body, as far as its store reaches (so many rads a point), a crippled limb, blinded eyes, a drug and a net burnt off with it, and RUNS, {@code speed} times as far as others: only what is taken
 * from it between two of its turns counts;</li>
 * <li>its light falls on everyone near it: rads through their resistance, the more the nearer and the fuller its store; a glowing one only fills up;</li>
 * <li>away from the fight it mends the rest at the same price. Its store is remembered from fight to fight ({@link #LEFT}, kept with the quest), and grows back day by day while it lives on its ground. Empty, it is a tired animal: it lies
 * down where it is ({@link #SPENT}).</li>
 * </ul>
 */
final class Core {
    private Core() {}

    /** {@code rads} it holds when full; {@code mend} of its HP a turn; {@code cost} rads a point; its light's {@code reach} in blocks and {@code glow} rads a round beside it when full; {@code speed} times the steps when it runs;
     *  {@code day} of its store back a day; {@code out} the mark a quest leaves when its light is out for good ("" none): then it is an animal like others ({@link #out}). */
    record Spec(double rads, double mend, double cost, double reach, double glow, double speed, double day, String out) {
        static Spec of(JsonObject o) {
            return new Spec(o.get("rads").getAsDouble(), o.get("mend").getAsDouble(), o.get("cost").getAsDouble(), o.get("reach").getAsDouble(), o.get("glow").getAsDouble(), o.get("speed").getAsDouble(), o.get("day").getAsDouble(), o.has("out") ? o.get("out").getAsString() : "");
        }
    }

    static final String DEAD = "dead", SPENT = "spent", AWAY = "away", TAMED = "tamed";
    /** Its model without the light, beside its own (its name + this). */
    static final String DARK = "-dark";

    /** Its light is out for good: a quest has left its mark. */
    static boolean out(Spec s) { return !s.out().isEmpty() && Quests.kept.stream().anyMatch(k -> k.passed.containsKey(s.out())); }

    /** What each such creature has left (its statblock's key; none = full). */
    static final Map<String, Double> LEFT = new TreeMap<>();
    /** The one in the fight now or the last. */
    static Battle.Target last;

    static void meet(Battle.Target t, Spec s) {
        t.core = s;
        t.left = LEFT.getOrDefault(t.foe, s.rads());
        last = t;
    }

    /** Its store after so many days on its own ground. */
    static void rest(String key, Spec s, int days) {
        if (days > 0 && LEFT.containsKey(key)) LEFT.put(key, Math.min(s.rads(), LEFT.get(key) + days * s.day() * s.rads()));
    }

    /** So much of a wound mended out of the store; what is left of the wound. */
    private static int mend(Battle.Target t, int most) {
        int n = (int) Math.min(Math.min(most, t.hpMax - t.hp), Math.floor(t.left / t.core.cost()));
        if (n > 0) { t.hp += n; t.left -= n * t.core.cost(); }
        if (t.left < t.core.cost()) t.left = 0;
        LEFT.put(t.foe, t.left);
        return t.hpMax - t.hp;
    }

    /** The start of its turn: what is said, and whether the turn is over (it lies down). */
    static List<String> turn(Battle.Target t) {
        List<String> l = new ArrayList<>();
        if (t.left <= 0) {
            t.out = true; t.asleep = true; t.outRounds = 9999; t.flees = false;
            l.add("THE LIGHT IN " + t.name.toUpperCase(java.util.Locale.ROOT) + " GOES OUT. It turns round once, lies down and looks at you, a big tired animal.");
            return l;
        }
        boolean hurt = t.hp < t.hpMax || t.legCrippled || t.armCrippled || t.blind || t.out || t.sedatedAt >= 0 || t.entangled > 0 || t.bleeding > 0;
        if (!hurt) return l;
        int was = t.hp;
        mend(t, (int) Math.ceil(t.core.mend() * t.hpMax));
        t.legCrippled = t.armCrippled = t.blind = t.dazzled = t.out = t.asleep = t.down = false;
        t.outRounds = 0; t.entangled = 0; t.hold = 0; t.sedatedAt = -1; t.bleeding = 0;
        t.flees = !t.ally;
        l.add(t.name + " BURNS: the light runs under its skin and the wounds close (HP " + was + " → " + t.hp + " of " + t.hpMax + "). It is a little dimmer (" + dim(t) + ").");
        return l;
    }

    static String dim(Battle.Target t) {
        double x = t.left / t.core.rads();
        return x > 0.85 ? "blinding" : x > 0.6 ? "bright" : x > 0.35 ? "a lamp" : x > 0.1 ? "a candle" : "an ember";
    }

    /** What falls on somebody at this distance in a round, before his resistance. */
    static double glow(Battle.Target t, double blocks) {
        return blocks >= t.core.reach() ? 0 : t.core.glow() * (0.2 + 0.8 * t.left / t.core.rads()) * (1 - blocks / t.core.reach());
    }

    /** Its light on one of the party; "" none. */
    static String shine(Battle.Target t, Character c, double blocks) {
        double g = t.left <= 0 || c.dead ? 0 : glow(t, blocks);
        if (g < 1) return "";
        double res = Math.max(0, Math.min(100, c.resistances()[1])) / 100, rads = g * (1 - res), now = c.survival.getOrDefault(Rules.Stat.RADS, 0.0);
        c.survival.put(Rules.Stat.RADS, Math.min(c.glowing() ? Math.max(now, Rules.GLOW_CAP) : 2000, now + rads));
        return c.name + ": its light, +" + Txt.f(rads) + " rads";
    }

    /** The 243rd: hours beside what shines so many {@code rads} an hour, his time passing with it: the body's own hours take the rads in (his resistance, the crisis, the genes' rolls); a glowing one only fills up. The news, or null. */
    static String beside(Character c, double hours, double rads) {
        double was = c.nearRads;
        c.nearRads = was + rads;
        try { return Hud.pass(c, hours * 60); } finally { c.nearRads = was; }
    }

    /** What that would leave him with: the rads it adds, for the button. */
    static double dose(Character c, double hours, double rads) { return hours * rads * (1 - Math.max(0, Math.min(100, c.resistances()[1])) / 100); }

    /** The round's light, at its turn. */
    static List<String> shine(FalloutakPlugin pl, Battle.Fight f, Battle.Target t, LivingEntity le) {
        List<String> l = new ArrayList<>();
        for (Player q : pl.battle.players(f)) {
            if (q.getWorld() != le.getWorld()) continue;
            String s = shine(t, pl.character(q), q.getLocation().distance(le.getLocation()));
            if (!s.isEmpty()) l.add(s);
        }
        return l;
    }

    /** The fight is over: {@link #DEAD}, {@link #TAMED} in the fight ({@link Taming#tameInFight}), {@link #SPENT} (nothing left to burn) or {@link #AWAY} (it mends in peace, at the same price); null no such creature was in it. */
    static String after() {
        Battle.Target t = last;
        last = null;
        if (t == null || t.core == null) return null;
        if (t.dead || t.dying()) return DEAD;
        if (t.tamed) return TAMED;
        if (t.left > 0) mend(t, t.hpMax);
        return t.left <= 0 ? SPENT : AWAY;
    }
}
