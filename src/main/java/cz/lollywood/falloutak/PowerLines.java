package cz.lollywood.falloutak;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.ToDoubleFunction;

/**
 * TODO 77, the Pirates' escapees: the pests round the base. The animals of a kind denned within {@link #REACH_KM} of the base
 * ({@link Crews#home}) reach it each night, only once the base stands above ground ({@link Production#aboveGround}, the GM's: Marek
 * 12-03, *"they should not be able to get inside shelter"*; 12-04 (1), the lock raccoon: *"only above ground"*):
 * <ul>
 *   <li>the copper fox *eats wire, cells, batteries: the base's power lines*: a statblock's {@code chews} is the share of the day's
 *   power one of them cuts, the sum at most {@link #MAX} (the crews splice what they can by day). Real: weaned fox kits "may become
 *   destructive to ... electric cables" (Wikipedia, Red fox);</li>
 *   <li>the lock raccoon *opens any latch, steals food*: a statblock's {@code steals} is the portions of the store's food one of them
 *   takes a night, the cheapest first. Real: raccoons opened 11 of 13 complex locks in under 10 tries (Davis 1908; Wikipedia,
 *   Raccoon).</li>
 * </ul>
 * [the reach, the shares and the cap mine, EXAMPLE]. Clearing the area round the base takes their lairs (`09g-FORAGE`).
 */
final class PowerLines {
    private PowerLines() {}

    static final double REACH_KM = 3, MAX = 0.5;

    /** Tonight's pests of one kind of harm: its sum (capped by the caller) and the kinds that did it. */
    record Chew(double share, String who) {}

    static final Chew NONE = new Chew(0, "");

    /** What the chewers round the base take today: the share of the day's power (none without a map or a base place). */
    static Chew today() {
        Chew c = scan(Arena.Foe::chews);
        return c.share() <= 0 ? NONE : new Chew(Math.min(MAX, c.share()), c.who());
    }

    /** What the thieves round the base take tonight: portions of the store's food. */
    static Chew food() { return scan(Arena.Foe::steals); }

    private static Chew scan(ToDoubleFunction<Arena.Foe> field) {
        WorldMap m = Travel.map;
        WorldMap.Place h = Crews.home();
        if (m == null || h == null) return NONE;
        double s = 0;
        Set<String> who = new LinkedHashSet<>();
        for (WorldMap.Src l : m.lairs) {
            if (l.cleared || !l.key.startsWith("creature:")) continue;
            Arena.Foe f = Arena.FOES.get(l.kind);
            if (f == null || field.applyAsDouble(f) <= 0 || l.animals <= 0) continue;
            if (m.km(h.i() + 0.5, h.j() + 0.5, l.i + 0.5, l.j + 0.5) > REACH_KM) continue;
            s += field.applyAsDouble(f) * l.animals;
            who.add(f.name());
        }
        return s <= 0 ? NONE : new Chew(s, String.join(", ", who));
    }
}
