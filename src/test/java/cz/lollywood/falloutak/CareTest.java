package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 04e, the ways to help (the 273rd and 274th): every condition that had one way or none now has what anyone can do, what a medic can
 * do, and what a thing does; each lasts as an effect with its hours, none is a stored value ({@link StoredValuesTest}).
 */
class CareTest {
    static final Care.Place BARE = new Care.Place(false, false, false, false, false);
    static final Care.Place ALL = new Care.Place(true, true, true, true, true);

    static Random fail() { return PoisonTest.fail(); }

    static Character cold(double share) {
        Character c = AirTest.human();
        c.survival.put(Rules.Stat.HYPOTHERMIA, share * c.max(Rules.Stat.HYPOTHERMIA));
        return c;
    }

    @Test
    void theColdHasFourWaysAndTheWarmthIsCountedByTheHour() {
        Character c = cold(0.5);   // Advanced Hypothermia
        assertTrue(Care.acts(c, BARE).contains("huddle"), Care.acts(c, BARE).toString());
        assertFalse(Care.acts(c, BARE).contains("wrap"), "nothing to wrap him in");
        assertTrue(Care.acts(c, ALL).containsAll(List.of("wrap", "huddle", "hot drink", "warm drip")));
        // a blanket halves what the cold adds; it is not spent, so the place alone decides
        Care.treat(c, "wrap", 50, 50, null, ALL, fail());
        assertEquals(-0.5, c.other("cold_gain"), 1e-9);
        // hands and a warm drip take points off the hour itself
        Character d = cold(0.5), helper = AirTest.human();
        Care.treat(d, "huddle", 50, 50, helper, BARE, fail());
        assertEquals(Care.HUDDLE_OFF, d.other("cold_off"), 1e-9);
        assertEquals(Care.CHILL_ON, helper.other("cold_per_hour"), 1e-9, "the one who lies beside him takes the cold");
        double before = d.survival.get(Rules.Stat.HYPOTHERMIA);
        d.outside = true;
        Travel.air = 20;   // comfortable: nothing comes in, so only the help shows
        double step = d.hourly(Rules.Stat.HYPOTHERMIA);
        Travel.air = Double.NaN;
        d.outside = false;
        assertTrue(step <= -Care.HUDDLE_OFF + 1e-9, "the hour takes " + Care.HUDDLE_OFF + " off: " + step);
        assertEquals(before, d.survival.get(Rules.Stat.HYPOTHERMIA), 1e-9, "the bar moves in the hour, not in the act");
        // a hot drink is a drink: only for one who can swallow
        Character e = cold(0.5);
        e.sleeping = true;
        assertTrue(Care.treat(e, "hot drink", 50, 50, null, ALL, fail()).startsWith("! he cannot drink"));
        e.sleeping = false;
        e.survival.put(Rules.Stat.WATER, 0.5 * e.max(Rules.Stat.WATER));
        double w = e.survival.get(Rules.Stat.WATER), h = e.survival.get(Rules.Stat.HYPOTHERMIA);
        Care.treat(e, "hot drink", 50, 50, null, ALL, fail());
        assertEquals(h - Care.DRINK, e.survival.get(Rules.Stat.HYPOTHERMIA), 1e-9);
        assertTrue(e.survival.get(Rules.Stat.WATER) > w, "and a litre in him");
    }

    @Test
    void theHeatHasItsOwnFourAndTheBathChillsHimAfter() {
        Character c = AirTest.human();
        c.survival.put(Rules.Stat.HYPERTHERMIA, 0.5 * c.max(Rules.Stat.HYPERTHERMIA));
        assertTrue(Care.acts(c, ALL).containsAll(List.of("shade", "wet cloths", "fan him", "cold bath", "cool drip")));
        assertFalse(Care.acts(c, BARE).contains("shade"), "he is out of the sun already");
        Care.treat(c, "shade", 50, 50, null, ALL, fail());
        assertEquals(-0.5, c.other("heat_gain"), 1e-9);
        Care.treat(c, "wet cloths", 50, 50, null, ALL, fail());
        Care.treat(c, "fan him", 50, 50, null, ALL, fail());
        assertEquals(Care.WET_OFF + Care.FAN_OFF, c.other("heat_off"), 1e-9, "they add up: each is its own effect");
        double hot = c.survival.get(Rules.Stat.HYPERTHERMIA);
        Care.treat(c, "cold bath", 50, 50, null, ALL, fail());
        assertEquals(hot - Care.BATH, c.survival.get(Rules.Stat.HYPERTHERMIA), 1e-9);
        assertEquals(Care.CHILL_ON, c.other("cold_per_hour"), 1e-9, "and he chills for an hour after");
        // the drip is the medic's: under the need it is a roll
        Character d = AirTest.human();
        d.survival.put(Rules.Stat.HYPERTHERMIA, 0.5 * d.max(Rules.Stat.HYPERTHERMIA));
        assertTrue(Care.treat(d, "cool drip", 99, 20, null, ALL, TryTest.at(100, 1)).startsWith("! the needle misses"));
        d.tries.clear();
        Care.treat(d, "cool drip", 0, Care.DRIP_NEED, null, ALL, fail());
        assertEquals(Care.COOL_OFF, d.other("heat_off"), 1e-9);
    }

    @Test
    void aFreshlyFrozenManCanBeThawedInHisFirstHour() {
        Character c = AirTest.human();
        String s = c.frostbite();
        assertTrue(Care.frozen(c), "the hour to thaw him: " + s);
        double full = c.other("hp_max");
        assertTrue(full < 0, "the frost costs HP Max: " + full);
        assertTrue(Care.treat(c, "thaw", 50, 0, null, BARE, fail()).startsWith("! thawing takes warm water"));
        String r = Care.treat(c, "thaw", 50, 0, null, ALL, fail());
        assertEquals(Math.round(full / 2), Math.round(c.other("hp_max")), "thawed by any hand: half the mark stays (" + r + ")");
        assertFalse(Care.frozen(c), "the hour is used up");
        assertEquals(40, c.survival.get(Rules.Stat.PAIN), 1e-9);
        // a medic's hands at the same moment leave a quarter
        Character d = AirTest.human();
        d.frostbite();
        Care.treat(d, "thaw", 0, Care.TRIM_NEED, null, ALL, fail());
        assertEquals(Math.round(full / 4), Math.round(d.other("hp_max")), "under a medic: a quarter");
        // and the dead part off takes the rest
        Character e = AirTest.human();
        e.frostbite();
        String t = Care.treat(e, "trim the dead part", 0, Care.TRIM_NEED, null, BARE, fail());
        assertEquals(0, Math.round(e.other("hp_max")), t);
        assertTrue(e.effects.stream().noneMatch(x -> x.name().equals(Character.FROSTBITE)), "no mark at all");
    }

    @Test
    void aBrokenLegHasSticksACrutchTheBoneSetAndACast() {
        Character c = AirTest.human();
        c.brokenLegs = 1;
        assertTrue(Care.acts(c, ALL).containsAll(List.of("sticks and rags", "a crutch", "a cast")));
        assertFalse(Care.acts(c, BARE).contains("sticks and rags"), "nothing to cut it from");
        Care.treat(c, "sticks and rags", 50, 50, null, ALL, fail());
        assertEquals(1, c.splints.size());
        assertEquals(Care.ROUGH_SLOW, c.other("bones_slow"), 1e-9, "a rough splint knits half again as slowly");
        assertTrue(Care.acts(c, ALL).contains("set the bone"));
        // it takes longer than the splint's own six weeks
        c.clock += Character.SPLINT_HOURS + 1;
        assertNull(c.splintHour(), "not yet knit");
        assertTrue(Care.treat(c, "set the bone", 10, 10, null, ALL, TryTest.at(100, 1)).startsWith("! the bone slips"));
        c.tries.clear();
        Care.treat(c, "set the bone", Care.SET_NEED, 0, null, ALL, fail());
        assertEquals(0, c.other("bones_slow"), 1e-9);
        assertNotNull(c.splintHour(), "set, it has knit by now");
        // a crutch: one broken leg fewer on the road
        Character d = AirTest.human();
        d.brokenLegs = 1;
        double lame = Travel.feet(d);
        Care.treat(d, "a crutch", 50, 50, null, BARE, fail());
        assertTrue(Travel.feet(d) > lame, "a crutch walks better: " + lame + " -> " + Travel.feet(d));
        // a cast is faster than a plain splint
        Character e = AirTest.human();
        e.brokenLegs = 1;
        Care.treat(e, "a cast", Care.SET_NEED, 0, null, ALL, fail());
        assertEquals(Care.CAST_FAST, e.other("bones_slow"), 1e-9);
    }

    @Test
    void theRadsThemselvesStayHardButTheManCanBeHeldUp() {
        Character c = AirTest.human();
        c.survival.put(Rules.Stat.RADS, 500.0);   // Critical Radiation Poisoning
        double rads = c.survival.get(Rules.Stat.RADS);
        List<String> acts = Care.acts(c, ALL);
        assertTrue(acts.containsAll(List.of("nurse him", "hold him up")), acts.toString());
        assertTrue(acts.stream().noneMatch(a -> a.contains("wash")), "nothing here takes rads away (the 274th)");
        Care.treat(c, "nurse him", 50, 50, null, ALL, fail());
        assertEquals(1, c.other("healing_rate"), 1e-9);
        assertEquals(rads, c.survival.get(Rules.Stat.RADS), 1e-9, "the rads do not move");
        // the radiation stages take their HP ONCE, as the stage begins (04d §2): a man held up pays half of it
        Character plainMan = AirTest.human();
        List<String> clean = plainMan.stages();
        plainMan.survival.put(Rules.Stat.RADS, 500.0);
        int hp = plainMan.hp;
        plainMan.stageHour(clean);
        int plain = hp - plainMan.hp;
        assertTrue(plain > 0, "Critical radiation costs HP as it begins");
        Character d = AirTest.human();
        List<String> clean2 = d.stages();
        d.survival.put(Rules.Stat.RADS, 500.0);
        Care.treat(d, "hold him up", 0, Care.DRIP_NEED, null, ALL, fail());
        assertEquals(1, d.other("rad_half"), 1e-9);
        int hp2 = d.hp;
        d.stageHour(clean2);
        assertEquals(plain / 2, hp2 - d.hp, 1, "held up: half the HP, the rads untouched");
        assertEquals(500, d.survival.get(Rules.Stat.RADS), 1e-9);
    }

    @Test
    void aHabitIsWatchedOrTaperedAndTheWithdrawalBitesAtAThird() {
        Character c = AirTest.human();
        Data.Chem ch = Data.CHEMS.values().stream().filter(x -> x.withdrawal() != null && x.withdrawal().mods()[Rules.E] != 0).findFirst().orElse(null);
        if (ch == null) return;   // no such chem in this data
        c.addictions.add(ch.name());
        assertTrue(Care.acts(c, BARE).containsAll(List.of("watch him", "a taper")));
        assertNull(Care.watched(c, ch.name()), "nobody sits with him yet");
        Care.treat(c, "watch him", 50, 50, null, BARE, fail());
        assertNotNull(Care.watched(c, ch.name()), "watched: no dose behind their back");
        assertNull(Care.watched(c, "something else"), "only what he is hooked on");
        // the withdrawal's penalties at a third
        Character d = AirTest.human();
        d.addictions.add(ch.name());
        d.add(d.stageEffect(ch, 2));
        int bit = d.attrs(false)[Rules.E];
        Care.treat(d, "a taper", 0, Care.TAPER_NEED, null, BARE, fail());
        assertTrue(d.attrs(false)[Rules.E] >= bit, "a taper softens it: " + bit + " -> " + d.attrs(false)[Rules.E]);
    }

    @Test
    void oneWhoCannotSwallowIsStillFedAndWatered() {
        Character c = AirTest.human();
        c.sleeping = true;
        assertTrue(Care.cannotSwallow(c));
        assertTrue(Care.acts(c, ALL).containsAll(List.of("wet his lips", "a feeding tube", "a drip")));
        c.survival.put(Rules.Stat.WATER, 0.5 * c.max(Rules.Stat.WATER));
        c.survival.put(Rules.Stat.FOOD, 0.5 * c.max(Rules.Stat.FOOD));
        double w = c.survival.get(Rules.Stat.WATER), f = c.survival.get(Rules.Stat.FOOD);
        Care.treat(c, "wet his lips", 50, 50, null, ALL, fail());
        assertEquals(Math.min(c.max(Rules.Stat.WATER), w + Meals.LITRE / 10), c.survival.get(Rules.Stat.WATER), 1e-9);
        Care.treat(c, "a feeding tube", 0, Care.TUBE_NEED, null, ALL, fail());
        assertTrue(c.survival.get(Rules.Stat.FOOD) > f, "a portion into him");
        assertTrue(Care.treat(c, "a drip", 0, 10, null, ALL, TryTest.at(100, 1)).startsWith("! the needle misses"));
    }

    @Test
    void theEarsTheEyesAndTheTremor() {
        Character c = AirTest.human();
        c.eardrumRoll(100, new Random(1));
        double left = c.eardrumHealsAt[0] - c.now();
        assertTrue(Care.acts(c, BARE).contains("an ear patch"));
        Care.treat(c, "an ear patch", 0, 0, null, BARE, fail());
        assertEquals(left / 2, c.eardrumHealsAt[0] - c.now(), 1e-6, "a patch costs nothing and halves the time");
        Character d = AirTest.human();
        d.lastingEarLoss = true;
        Care.treat(d, "an ear patch", 0, Care.EAR_NEED, null, BARE, fail());
        assertFalse(d.lastingEarLoss, "a medic saves the hearing for good");
        // the eyes
        Character e = AirTest.human();
        Try.wait(e, Character.RIOT, 1);
        assertTrue(e.riotSore());
        assertTrue(Care.treat(e, "rinse his eyes", 50, 50, null, BARE, fail()).startsWith("! no water"));
        Care.treat(e, "rinse his eyes", 50, 50, null, ALL, fail());
        assertFalse(e.riotSore(), "a litre over his eyes");
        // the tremor: it fades out of the vapour, and a drug binds it sooner
        Character g = AirTest.human();
        g.add(new Character.Effect("Mercury poisoning (tremor)", "disease", "disease:mercury", false, new int[7],
                new java.util.LinkedHashMap<>(), Character.UNTIL_TREATED, null, 100));
        assertNotNull(Care.mercuryHour(g));
        assertEquals(Care.MERCURY_FADE, g.inSlot("disease:mercury").hoursLeft(), 1e-9, "three months out of the vapour");
        assertNull(Care.mercuryHour(g), "said once");
        Character k = AirTest.human();
        k.add(new Character.Effect("Mercury poisoning (tremor)", "disease", "disease:mercury", false, new int[7],
                new java.util.LinkedHashMap<>(), Character.UNTIL_TREATED, null, 100));
        Care.treat(k, "bind the tremor", 0, Care.BIND_NEED, null, BARE, fail());
        assertEquals(Care.MERCURY_BOUND, k.inSlot("disease:mercury").hoursLeft(), 1e-9, "two weeks with the drug");
    }

    @Test
    void everyActSaysWhatItDoesAndNoneIsAStoredValue() {
        Character c = AirTest.human();
        c.survival.put(Rules.Stat.HYPOTHERMIA, 0.5 * c.max(Rules.Stat.HYPOTHERMIA));
        c.survival.put(Rules.Stat.HYPERTHERMIA, 0.5 * c.max(Rules.Stat.HYPERTHERMIA));
        c.brokenLegs = 1;
        for (String a : Care.acts(c, ALL)) assertNotEquals(a, Care.actText(a), a + " has no word of its own");
        assertTrue(Care.treat(c, "no such thing", 50, 50, null, ALL, fail()).startsWith("! no such act"));
        Care.treat(c, "wrap", 50, 50, null, ALL, fail());
        Care.treat(c, "fan him", 50, 50, null, ALL, fail());
        assertTrue(Care.show(c).contains("Dry and wrapped") && Care.show(c).contains("Fanned"), Care.show(c));
        Character same = Store.fromJson(Store.toJson(c));
        assertEquals(-0.5, same.other("cold_gain"), 1e-9, "kept with the effects, no value of its own");
        assertEquals(Care.FAN_OFF, same.other("heat_off"), 1e-9);
    }
}
