package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** TODO 272 (the 249th, Marek 12-29): what an animal's gene lets a body do, and the animals that fight by their own ({@link BeastGifts}, {@link WildGenes#live}). */
class BeastGiftsTest extends MockGame {
    private static Character with(String... genes) { return GenesWorkTest.with(genes); }

    @Test
    void whoHearsAHeartIsNotSneakedUpon() {
        assertEquals(100, BeastGifts.against(3, 0, 15), "five times as far as the heart is heard");
        assertEquals(0, BeastGifts.against(3, 0, 15.5));
        assertEquals(50, BeastGifts.against(0, 10, 10), "the hunch");
        assertEquals(100, BeastGifts.against(3, 10, 5), "the better of the two");
        assertEquals(0, BeastGifts.against(0, 0, 1));
        assertEquals(100, BeastGifts.ambush(List.of(with(), with("Echo-ear"))));
        assertEquals(50, BeastGifts.ambush(List.of(with("Rat's hunch"))));
        assertEquals(0, BeastGifts.ambush(List.of(with())));
    }

    @Test
    void theGroundAndTheWarmth() {
        Character mole = with("Ground-feel"), adder = with("Heat pits");
        assertTrue(BeastGifts.senses(mole, 12, true, false, true, false), "a machine that walks, through a wall");
        assertFalse(BeastGifts.senses(mole, 12, false, false, false, true), "who stands still");
        assertFalse(BeastGifts.senses(mole, 12, true, true, false, true), "who flies");
        assertFalse(BeastGifts.senses(mole, 13, true, false, false, true));
        assertTrue(BeastGifts.senses(adder, 20, false, false, false, true));
        assertFalse(BeastGifts.senses(adder, 20, false, false, true, true), "a machine is cold");
        assertFalse(BeastGifts.senses(adder, 20, false, false, false, false), "a wall");
        Combat.Shot sh = new Combat.Shot();
        sh.lightLevel = 0; sh.extra.put("smoke", -10);
        BeastGifts.echo(with("Echo-ear"), 11, sh);
        assertEquals(0, sh.lightLevel);
        BeastGifts.echo(with("Echo-ear"), 10, sh);
        assertEquals(15, sh.lightLevel);
        assertTrue(sh.extra.isEmpty());
    }

    @Test
    void theLegsHaveNotHeardOfIt() {
        Character hen = with("Headless run"), man = with();
        assertFalse(BeastGifts.runs(hen, false), "on his feet he needs no such thing");
        for (Character c : List.of(hen, man)) c.hp = -3;
        assertTrue(BeastGifts.runs(hen, false));
        assertFalse(BeastGifts.runs(man, false));
        hen.hp = 10; hen.survival.put(Rules.Stat.PAIN, 100.0);
        assertEquals(hen.apMax() <= 0, BeastGifts.runs(hen, false), "past bearing the Pain");
        hen.dead = true;
        assertFalse(BeastGifts.runs(hen, false));
    }

    @Test
    void theWingsAndTheFeet() {
        Character bat = with("Skin wings"), angel = with("Glide wings");
        assertEquals("winged", bat.fit());
        assertEquals("tailed", with("Balancing tail").fit());
        assertTrue(Part3.fall(bat, 60, new Random(1)).contains("glide it out"));
        assertEquals(0, BeastGifts.fall(angel, 20), 1e-9);
        assertEquals(10, BeastGifts.fall(angel, 30), 1e-9, "what is over twenty falls");
        bat.carriedKg = 80;
        assertEquals(60, BeastGifts.fall(bat, 60), 1e-9, "too heavy");
        assertEquals(99, Elevators.reach(with("Clinging feet")));
        assertTrue(Elevators.reach(with()) < 99);
    }

    @Test
    void theTable() {
        Character wolf = with("Bottomless hunger");
        assertEquals(0.5, BeastGifts.fed(wolf, "Potatoes"), 1e-9);
        assertEquals(1, BeastGifts.fed(wolf, "Clean meat"), 1e-9);
        assertEquals(1, BeastGifts.fed(with(), "Potatoes"), 1e-9);
        Set<String> food = new HashSet<>(), fuel = new HashSet<>();
        for (Production.Named n : Production.TYPES.get("Food").items) food.add(n.name);
        for (Production.Named n : Production.TYPES.get("Fuel").items) fuel.add(n.name);
        assertTrue(food.containsAll(BeastGifts.GROWN), "names of the catalogue");
        assertTrue(fuel.containsAll(BeastGifts.DRINKS));
        Character badger = with("Winter sleeper");
        assertEquals(1, BeastGifts.hibernates(badger), 1e-9);
        badger.sleeping = true;
        badger.outside = true;
        assertEquals(1, BeastGifts.hibernates(badger), 1e-9, "only in the base");
        badger.outside = false;
        assertEquals(0.25, BeastGifts.hibernates(badger), 1e-9);
        double h = badger.hourly(Rules.Stat.FOOD);
        badger.outside = true;
        if (h != 0) assertEquals(4, badger.hourly(Rules.Stat.FOOD) / h, 1e-6);
        badger.submerged = true;
        assertTrue(badger.noAir());
        Character carp = with("Gills");
        carp.submerged = true;
        assertFalse(carp.noAir());
    }

    @Test
    void whatTheBodyGivesOnceAWeekAndTheFuel() {
        var p = player(0.5, 0.5, false);
        Character c = plugin.character(p);
        c.therapies.add(new Character.Therapy("Spinnerets", 0, 0, "on", "a test"));
        c.therapies.add(new Character.Therapy("Dream sweat", 0, 0, "on", "a test"));
        c.therapies.add(new Character.Therapy("Oil drinker", 0, 0, "on", "a test"));
        assertTrue(BeastGifts.silk(p, c).startsWith("!"), "the first a week after");
        c.weekly.put("silk", c.now() - BeastGifts.WEEK);
        c.weekly.put("dream_sweat", c.now() - BeastGifts.WEEK);
        assertFalse(BeastGifts.silk(p, c).startsWith("!"));
        assertTrue(BeastGifts.silk(p, c).startsWith("!"), "once a week");
        assertFalse(BeastGifts.sweat(p, c).startsWith("!"));
        Map<String, Integer> has = Items.carried(p);
        assertEquals(BeastGifts.THREADS, has.get(Items.thingId("Textile", 1, 2, BeastGifts.SILK)));
        assertEquals(1, has.get(Dream.DOSE));
        assertTrue(Production.TYPES.get("Textile").items.stream().anyMatch(n -> n.name.equals(BeastGifts.SILK) && n.tier == 1 && n.rarity == 2));
        String diesel = Items.thingId("Fuel", 3, 1, "Biodiesel"), wood = Items.thingId("Fuel", 1, 1, "Firewood");
        Items.give(p, diesel, 1); Items.give(p, wood, 1);
        c.survival.put(Rules.Stat.FOOD, 10.0);
        assertTrue(BeastGifts.fuel(p, c, wood).startsWith("!"));
        assertFalse(BeastGifts.fuel(p, c, diesel).startsWith("!"));
        assertTrue(c.survival.get(Rules.Stat.FOOD) > 17);
        assertEquals(3, BeastGifts.actions(p, c).size() + (Items.carried(p).containsKey(diesel) ? 0 : 1), "silk, dream, and fuel while he has any");
    }

    @Test
    void theRoadHome() {
        assertEquals(1.25, BeastGifts.homing(List.of(with(), with("The way home"))), 1e-9);
        assertEquals(1, BeastGifts.homing(List.of(with())), 1e-9);
        assertEquals(2, BeastGifts.scent(List.of(with(), with("Musky"))), 1e-9);
        assertEquals(0.5, BeastGifts.scent(List.of(with("Odourless"))), 1e-9);
        assertEquals(1, BeastGifts.scent(List.of(with("Odourless"), with())), 1e-9);
    }

    /** One of a kind differs from another, their mean is the statblock, and the sample tells which it was. */
    @Test
    void theAnimalsFightByTheirOwnGenes() {
        for (String key : List.of("boar", "wolves", "tigers", "badgers", "bats")) {
            Arena.Foe foe = Arena.FOES.get(key);
            double hp = 0, dmg = 0, plainHp = 0, plainDmg = 0;
            Set<String> kinds = new HashSet<>();
            int n = 600;
            for (int i = 0; i < n; i++) {
                Battle.Target plain = Arena.target(foe, "x", new Random(1)), t = WildGenes.live(Arena.target(foe, "x", new Random(1)), i);
                hp += t.hpMax; dmg += t.maxDmg; plainHp += plain.hpMax; plainDmg += plain.maxDmg;
                kinds.add(t.hpMax + "|" + t.maxDmg + "|" + t.dt + "|" + t.ac + "|" + java.util.Arrays.toString(t.a));
                assertTrue(t.hp == t.hpMax && t.hpMax > 0 && t.minDmg <= t.maxDmg);
                assertEquals(WildGenes.draw(WildGenes.ofFoe(key), WildGenes.born(i)), t.born);
            }
            assertTrue(kinds.size() >= 4, key + ": " + kinds.size() + " different ones");
            assertEquals(1, hp / plainHp, 0.06, key + ": as many HP as its kind on the whole");
            assertEquals(1, dmg / plainDmg, 0.08, key + ": as hard");
            System.out.println(key + ": " + kinds.size() + " different ones; HP x" + hp / plainHp + ", damage x" + dmg / plainDmg);
        }
        assertTrue(WildGenes.live(Arena.target(Arena.FOES.get("bats"), "x", new Random(1)), 3).heartbeat > 0 || WildGenes.ofFoe("bats").genes().contains("Big ears"));
        Battle.Target raider = Arena.target(Arena.FOES.get("raider"), "x", new Random(1));
        int was = raider.hpMax;
        assertEquals(-1, WildGenes.live(raider, 5).geneSeed, "a man is no animal");
        assertEquals(was, raider.hpMax);
        Battle.Target t = WildGenes.live(Arena.target(Arena.FOES.get("boar"), "x", new Random(1)), 77);
        Loot.Body b = new Loot.Body(t, new Random(1));
        assertEquals(77, b.seed);
        plugin.production.research.clear();
        List<String> read = new ArrayList<>(WildGenes.draw(WildGenes.ofFoe("boar"), WildGenes.born(b.seed)));
        assertEquals(t.born, read, "what it fought with is what the bank reads");
    }
}
