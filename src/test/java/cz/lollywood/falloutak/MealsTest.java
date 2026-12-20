package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** Marek 11-24: eating and drinking from the pack and in the base (04 §3.9's tiers by harm, 04b §5's rolls), soap as a setting. */
class MealsTest {

    /** AirTest's human without luck procs (Luck 0): the scripted rolls stay the catching's (Lucky Escape: PoisonTest). */
    static Character human() { Character c = AirTest.human(); c.base[Rules.L] = 0; return c; }
    /** A Random whose every double is {@code v}. */
    static Random always(double v) {
        return new Random() { @Override public double nextDouble() { return v; } };
    }

    static double rads(Character c) { return c.survival.getOrDefault(Rules.Stat.RADS, 0.0); }
    /** What a rad taken becomes after his rad resistance. */
    static double rr(Character c) { return 1 - Math.min(100, c.resistances()[1]) / 100; }

    @Test
    void aPortionFeedsAlikeAndItsTierIsTheHarm() {
        Character c = human();
        c.vaccinesSet = true;
        c.survival.put(Rules.Stat.FOOD, 10.0);
        double surv = c.skill("Survival");
        String r = Meals.eat(c, 3, 1, "Potatoes", always(0.99));
        assertEquals(10 + 8 * (1 + surv / 100), c.survival.get(Rules.Stat.FOOD), 1e-6, r);
        assertEquals(0, rads(c), 1e-9, "Tier III is clean");
        Meals.eat(c, 2, 1, "Field potatoes", always(0.99));
        assertEquals(3 * rr(c), rads(c), 1e-6, "Tier II field crops: +3 rads, no roll");
        // a stale potato (made Tier III, now Tier II): the roll only, 10 % (rolled 5)
        r = Meals.eat(c, 2, 1, "Potatoes", always(0.05));
        assertEquals(3 * rr(c), rads(c), 1e-6, "no rads from a stale clean portion");
        assertNotNull(Diseases.active(c, "Food poisoning"), r);
        // raw meat: +3 and 3 % (rolled 5: not caught)
        Character d = human();
        d.vaccinesSet = true;
        Meals.eat(d, 1, 1, "Raw meat", always(0.05));
        assertEquals(3 * rr(d), rads(d), 1e-6);
        assertNull(Diseases.active(d, "Food poisoning"), "raw meat 3 %: a roll of 5 misses");
        // kept food: clean, botulism 0.1 %
        assertTrue(Meals.harmText("Food", 3, 2, "Jerky").contains("botulism"));
        assertTrue(Meals.harmText("Food", 2, 1, "Potatoes").startsWith("stale"));
    }

    @Test
    void waterByItsTierAndNameAndTheStagesThatStopIt() {
        Character c = human();
        c.vaccinesSet = true;
        c.survival.put(Rules.Stat.WATER, 20.0);
        Meals.drink(c, 2, "Boiled water", always(0.0));
        assertEquals(5 * rr(c), rads(c), 1e-6, "boiled: settled first, a little of the rads stays, the germs gone");
        assertTrue(c.diseases.isEmpty(), "no roll for boiled water");
        c.clock += 1;   // 04 §3 (0.119.0): by mouth a litre every 48 minutes
        Meals.drink(c, 2, "Filtered water", always(0.0));
        assertEquals(5 * rr(c), rads(c), 1e-6, "filtered: no rads");
        assertFalse(c.diseases.isEmpty(), "the germs' roll, failed at 0: a disease of the spring's two");
        Character d = human();
        d.vaccinesSet = true;
        Meals.drink(d, 1, "Dirty water", always(0.99));
        assertEquals(18 * rr(d), rads(d), 1e-6);
        assertEquals(1.0 - Math.pow(0.9, 0.5), Meals.chance(10, 0.5) / 100, 1e-9, "a litre = half the day's 2 l roll");
        // Deadly Dehydration: plain water counts a tenth (04 §3.2)
        Character e = human();
        e.survival.put(Rules.Stat.WATER, 0.5);
        assertEquals(0.1, Meals.plainWaterShare(e), 1e-9);
        // a stage that keeps water down
        Character f = human();
        f.add(new Character.Effect("Cholera: test", "disease", "disease:Cholera", false, new int[7], Map.of("no_drink", 1.0), 1e6, null, 100));
        assertNotNull(Meals.cannotDrink(f));
        assertTrue(Meals.drink(f, 3, "Purified water", always(0.5)).startsWith("!"));
    }

    /** A7, TODO 4 and 10 (RULED 11-28): the drinks are rarer water, a litre a dose of their chem; mineral and electrolyte water heal faster. */
    @Test
    void theDrinksAreRarerWaterALitreADoseAndTheMineralsHealFaster() {
        assertEquals("Caffeine", Meals.brew("Coffee").name());
        assertEquals("Caffeine", Meals.brew("Tea").name());
        assertEquals("Caffeine", Meals.brew("Kofola").name());
        assertEquals("Alcohol", Meals.brew("Beer").name());
        assertEquals("Ersatz coffee", Meals.brew("Ersatz coffee").name(), "its own: a hot drink");
        assertEquals(-0.25, Meals.brew("Ersatz coffee").effect().other().get("cold_gain"), 1e-9);
        assertNull(Meals.brew("Purified water"));
        assertTrue(Meals.harmText("Water", 3, 3, "Coffee").contains("a dose of Caffeine"));
        assertTrue(Meals.harmText("Water", 2, 2, "Kofola").contains("a dose of Caffeine"), "Water II R2: boiled, the rads stay");
        assertTrue(Meals.harmText("Water", 3, 3, "Mineral water").contains("healing x1.1"));
        assertTrue(Meals.harmText("Water", 4, 1, "Electrolyte water").contains("healing x1.2"));
        Character c = human();
        c.survival.put(Rules.Stat.WATER, 20.0);
        String r = Meals.drink(c, 3, "Mineral water", always(0.5));
        assertTrue(r.contains("half a dose of rehydration salts"), r);
        assertEquals(0.1, c.other("heal_factor"), 1e-9);
        assertEquals(-0.25, c.other("runs"), 1e-9);
        c.clock += 1;
        Meals.drink(c, 4, "Electrolyte water", always(0.5));
        assertEquals(0.2, c.other("heal_factor"), 1e-9, "a litre refreshes, never stacks");
        assertEquals(-0.5, c.other("runs"), 1e-9);
        Character d = human();
        d.survival.put(Rules.Stat.WATER, 20.0);
        Meals.drink(d, 3, "Purified water", always(0.5));
        assertEquals(0.0, d.other("heal_factor"), 1e-9, "plain clean water: nothing more");
        // the rest heals faster while it lasts (Hud.heal counts a timed share since A7)
        Character e = human();
        e.survival.put(Rules.Stat.WATER, 20.0);
        Meals.drink(e, 4, "Electrolyte water", always(0.5));
        int rate = e.healingRate();
        e.hp = 10;
        e.sleeping = true;
        for (int h = 0; h < 8; h++) Hud.heal(e);
        assertEquals(10 + Math.max(1, Math.round(rate * 1.2)), e.hp, "rate " + rate + " x1.2");
    }

    /** A7, TODO 8-9 (RULED 11-28): the hot meal's HP, warmth and dish boost; the 2040s rations' bonuses. */
    @Test
    void theHotMealWarmsAndBoostsByItsDishAndTheRationsDoMore() {
        Character c = human();
        c.survival.put(Rules.Stat.FOOD, 10.0);
        c.hp = 10;
        c.survival.put(Rules.Stat.HYPOTHERMIA, 0.05 * c.max(Rules.Stat.HYPOTHERMIA));   // a little cold, no stage
        int s0 = c.attr(Rules.S, false);
        String r = Meals.eat(c, 3, 3, "Vepřo knedlo zelo", always(0.99));
        assertEquals(15, c.hp, r);
        assertEquals(0.0, c.survival.get(Rules.Stat.HYPOTHERMIA), 1e-6, "the cold bar -10 % of its max, never below 0");
        Character w = human();
        w.survival.put(Rules.Stat.HYPOTHERMIA, 0.5 * w.max(Rules.Stat.HYPOTHERMIA));
        Meals.eat(w, 3, 3, "Bramboráky", always(0.99));
        assertEquals(0.4 * w.max(Rules.Stat.HYPOTHERMIA), w.survival.get(Rules.Stat.HYPOTHERMIA), 1e-6, "warmer by a tenth of the bar");
        assertEquals(s0 + 1, c.attr(Rules.S, false), "the dish's own: Strength");
        int e0 = c.attr(Rules.E, false);
        Meals.eat(c, 3, 3, "Bramboračka", always(0.99));
        assertEquals(s0, c.attr(Rules.S, false), "one hot meal's boost at a time");
        assertEquals(e0 + 1, c.attr(Rules.E, false));
        assertTrue(Meals.harmText("Food", 3, 3, "Bramboráky").contains("Agility +1"));
        Character d = human();
        d.survival.put(Rules.Stat.FOOD, 10.0);
        d.survival.put(Rules.Stat.RADS, 50.0);
        double f0 = d.survival.get(Rules.Stat.FOOD), surv = d.skill("Survival");   // before the ration's Endurance raises it
        Meals.eat(d, 4, 2, "Rad-binding ration", always(0.99));
        assertEquals(f0 + Meals.PORTION * 1.5 * (1 + surv / 100), d.survival.get(Rules.Stat.FOOD), 1e-6, "Food x1.5");
        assertEquals(30.0, d.survival.get(Rules.Stat.RADS), 1e-6, "rads -20");
        assertEquals(0.5, d.other("heal_factor"), 1e-9);
        Character e = human();
        int ap0 = e.apMax();
        Meals.eat(e, 4, 3, "Combat ration", always(0.99));
        assertEquals(ap0 + 1, e.apMax(), "AP +1");
        assertEquals(-10.0, e.other("pain_felt"), 1e-9);
        assertTrue(Meals.harmText("Food", 4, 1, "2040s ration").contains("keeps indefinitely"));
    }

    /** A7, TODO 3 (RULED 11-28): a portion's water, its row's staple's less its salt's thirst; the base drinks the less. */
    @Test
    void aPortionBringsItsRowsWater() {
        Character c = human();
        c.survival.put(Rules.Stat.WATER, 20.0);
        double surv = 1 + c.skill("Survival") / 100;
        String r = Meals.eat(c, 3, 1, "Potatoes", always(0.99));
        assertEquals(20 + 0.62 * Meals.LITRE * surv, c.survival.get(Rules.Stat.WATER), 1e-6, r);
        assertTrue(r.contains("Water +"), r);
        Meals.eat(c, 3, 2, "Salted meat", always(0.99));
        assertEquals(20 + 0.64 * Meals.LITRE * surv, c.survival.get(Rules.Stat.WATER), 0.05, "the kept row: the jerky's 0.02 l (eating trains Survival a little)");
        Meals.eat(c, 3, 3, "Bramboráky", always(0.99));
        assertTrue(Meals.foodWater(4, 1) < 0, "a ration bar's salt costs more than its water");
        assertEquals(Meals.foodWater(1, 1), Meals.foodWater(1, 2), 1e-9, "the venison is raw meat");
        assertEquals(0.62, Meals.foodWater(2, 1), 1e-9, "Food II's staple: the field potatoes");
        // TODO 1: the watery foods made at their energy rate (a portion = 1.56 kg of fresh greens), the forage at the base's rate
        Production.Recipe g = ProductionTest.recipe("gather-wild-greens");
        assertEquals(2, g.makes.get(0).count);
        assertEquals(6, g.hours, 1e-9, "2 portions in 6 h (was 2 h: a portion a kilo)");
        Forage.Catch greens = Forage.CATCHES.stream().filter(x -> x.key().equals("greens")).findFirst().orElseThrow();
        assertEquals(2.0 / 6, greens.perHour(), 0.01);
    }

    @Test
    void theBaseEatsTheBestFirstAndEachCharacterByHisOwnNeeds() {
        Production pr = new Production();
        pr.build("Reactor", 4, "Reactor");
        pr.build("Kitchen", 3, "K");
        Base base = new Base(null);
        base.addUnits("Water", 1, 1, 40);
        base.addUnits("Food", 1, 1, 10);
        base.addUnits("Food", 3, 2, 4);
        base.addUnits("Food", 3, 1, 2);
        List<String> out = pr.advance(1, 0, base, new ProductionTest.Crew(), 2);   // 2 people: 6 portions
        assertTrue(out.stream().anyMatch(s -> s.startsWith("Food: the people ate 2 Food III, 4 Food III R2")), out.toString());
        assertEquals(10, base.count("Food", 1, 1), "Tier I last: nothing else was short");
        // Marek 11-24: each character by his own body: a day's loss in portions of HIS size (Survival's bonus), the store's harm
        Character avg = human();
        avg.vaccinesSet = true;
        base.addUnits("Food", 3, 1, 40);
        double needA = Meals.dayNeed(avg, Rules.Stat.FOOD) / (Meals.PORTION * (1 + avg.skill("Survival") / 100));
        int before = base.count("Food", 3, 1);
        Meals.baseDay(avg, pr, base, always(0.99));
        assertEquals((int) Math.floor(needA + 1e-9), before - base.count("Food", 3, 1), "his portions: his loss over what one gives him");
        assertEquals(needA - Math.floor(needA + 1e-9), avg.mealCarry, 1e-9, "the part carried to tomorrow");
        // hungry when he came in: he eats more until his bar is full
        avg.survival.put(Rules.Stat.FOOD, avg.max(Rules.Stat.FOOD) - 40);
        avg.survival.put(Rules.Stat.WATER, avg.max(Rules.Stat.WATER) - 40);   // A7: thirsty too (the potatoes' water covers a day's loss)
        before = base.count("Food", 3, 1);
        Meals.baseDay(avg, pr, base, always(0.99));
        assertTrue(before - base.count("Food", 3, 1) >= 5, "40 points lacking: at least 5 more portions");
        // his water: the filtration's spare clean water first, else the store's best (here only Tier I: +18 rads a litre)
        assertTrue(avg.survival.getOrDefault(Rules.Stat.RADS, 0.0) > 0, "no filtration here: the store's Tier I water");
        // the store empty: short, and his bar falls from then on
        Base empty = new Base(null);
        Character d = human();
        String m = Meals.baseDay(d, pr, empty, always(0.99));
        assertTrue(d.baseShortFood && m.contains("short"), m);
        // fed by the base, his own bars do not fall during the pass
        d.baseFood = d.baseWater = true;
        assertEquals(0, d.hourly(Rules.Stat.FOOD), 1e-9);
        assertEquals(0, d.hourly(Rules.Stat.WATER), 1e-9);
        // the base's people by their species
        Population.Person orc = new Population.Person();
        orc.species = "Orc";
        Meals.npcFactors(pr, List.of(orc));
        assertEquals(Data.TEMPLATES.getOrDefault("Orc", Data.TEMPLATES.get("Human")).foodFactor(), pr.mealFactor, 1e-9);
    }

    @Test
    void theBaseWashesWithSoapWhenItIsChosenAndKnown() {
        Production pr = new Production();
        pr.build("Reactor", 4, "Reactor");
        Base base = new Base(null);
        base.addUnits("Water", 3, 1, 200);
        pr.washSoap = true;
        List<String> out = pr.advance(1, 0, base, new ProductionTest.Crew(), 28);   // 28 people: 2 bars a day
        assertFalse(pr.soapToday);
        assertTrue(out.stream().anyMatch(s -> s.startsWith("Soap: none in the store")), out.toString());
        base.putThing("Chemicals", 2, 1, "Soap", 5);
        pr.advance(24, 1, base, new ProductionTest.Crew(), 28);
        assertTrue(pr.soapToday);
        assertEquals(3, base.count("Chemicals", 2, 1), "28 people / 14 days: 2 bars");
    }

    @Test
    void theBrineOnTheSaltSimulationsNumbersAndMushroomsByTheirBed() {
        Production.Recipe soak = ProductionTest.recipe("brine-and-soak"), cure = ProductionTest.recipe("brine-and-cure");
        // 07 §19 round 3: the soak ~0.03 kg of salt a kg of food, the soak and the cure ~0.10 (a Salt 1 kg, a portion 0.5 kg)
        assertEquals(60, soak.makes.get(0).count);
        assertEquals(20, cure.makes.get(0).count);
        for (Production.Recipe r : List.of(soak, cure))
            assertTrue(r.inputs.stream().anyMatch(t -> t.items != null && t.items.contains("Salt") && t.count == 1), r.id);
        assertEquals(1.0 / 30, 1.0 / (soak.makes.get(0).count * 0.5), 1e-9, "~0.03 kg a kg");
        assertEquals(0.1, 1.0 / (cure.makes.get(0).count * 0.5), 1e-9);
        Production.Recipe beds = ProductionTest.recipe("mushroom-beds");
        assertEquals("Field", beds.building, "outside: the fields' ground decides its tier");
        assertEquals(2, beds.makes.get(0).tier);
        assertEquals(3, ProductionTest.recipe("mushroom-cellar").makes.get(0).tier, "in-house: all Tier III");
    }

    @Test
    void soapIsASettingAndTheBarWearsDown() {
        Character c = human();
        assertFalse(c.washSoap);
        c.washSoap = true;
        c.soapDays = 1;
        for (int h = 0; h < 12; h++) Hud.hour(c);
        assertEquals(0.5, c.soapDays, 1e-9);
        c.washSoap = false;
        for (int h = 0; h < 12; h++) Hud.hour(c);
        assertEquals(0.5, c.soapDays, 1e-9, "off: the bar rests");
    }

    @Test
    void aFilthyWoundDoublesItsInfection() {
        Character c = human();
        c.unwashedDays = 8;
        assertNotNull(Diseases.wound(c, "gunshot", always(0.25)), "15 % × 2: a roll of 25 catches it");
        Character d = human();
        assertNull(Diseases.wound(d, "gunshot", always(0.25)), "washed: 15 %, a roll of 25 misses");
    }
}
