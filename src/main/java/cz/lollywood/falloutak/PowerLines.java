package cz.lollywood.falloutak;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * TODO 77, the Pirates' escapees (round 7: *"accepted"*; `09d` §1): the copper fox *eats wire, cells, batteries: the base's power
 * lines*. The animals of a kind whose statblock {@code chews} (the share of a day's power one of them cuts) denned within
 * {@link #REACH_KM} of the base ({@link Crews#home}) chew its lines each night: the day's power falls by their sum, at most
 * {@link #MAX} (the crews splice what they can by day) [the reach, the share and the cap mine, EXAMPLE]; only once the base stands
 * above ground ({@link Production#aboveGround}, the GM's: Marek 12-03, *"they should not be able to get inside shelter"*). Clearing the area round the
 * base takes their lairs (`09g-FORAGE`). Real: weaned fox kits "may become destructive to ... electric cables" (Wikipedia, Red fox).
 */
final class PowerLines {
    private PowerLines() {}

    static final double REACH_KM = 3, MAX = 0.5;

    /** Today's chewing: the share of the base's power lost and the kinds that did it. */
    record Chew(double share, String who) {}

    static final Chew NONE = new Chew(0, "");

    /** What the chewers round the base take today (none without a map or a base place). */
    static Chew today() {
        WorldMap m = Travel.map;
        WorldMap.Place h = Crews.home();
        if (m == null || h == null) return NONE;
        double s = 0;
        Set<String> who = new LinkedHashSet<>();
        for (WorldMap.Src l : m.lairs) {
            if (l.cleared || !l.key.startsWith("creature:")) continue;
            Arena.Foe f = Arena.FOES.get(l.kind);
            if (f == null || f.chews() <= 0 || l.animals <= 0) continue;
            if (m.km(h.i() + 0.5, h.j() + 0.5, l.i + 0.5, l.j + 0.5) > REACH_KM) continue;
            s += f.chews() * l.animals;
            who.add(f.name());
        }
        return s <= 0 ? NONE : new Chew(Math.min(MAX, s), String.join(", ", who));
    }
}
