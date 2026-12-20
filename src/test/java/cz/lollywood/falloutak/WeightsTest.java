package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A2 (Marek's 145th-146th: *"Each item weighs its real mass, Each parts row weighs the median of one unit across the designs that use it -
 * this was already supposed to be normal state. Please be sure to write it down and fix in notes so that it does not get broken again."*):
 * the guard. An assembled item weighs its OWN mass (designs.json's kg, the Lore's sourced table), never its parts' sum; a weapons',
 * armour's or rounds' parts row weighs the median of a unit across the designs that take it, recomputed here from the data.
 */
class WeightsTest extends MockGame {
    static final Set<String> PART_TYPES = Set.of("Soft armour parts", "Hard armour parts", "Hard weapon parts", "Light weapon parts",
            "Firearm parts", "Ammo");

    static double designKg(Production.Design d) {
        if (!d.set.isEmpty()) {
            Data.Armour a = Data.ARMOUR.get(d.set);
            return a == null ? 0 : a.weightKg() * a.shares().getOrDefault(d.slot, 0.0);
        }
        return d.kg;
    }

    @Test
    void everyAssembledItemWeighsItsOwnRealMassNeverItsParts() {
        int n = 0;
        for (Production.Design d : Production.DESIGNS.values()) {
            if (d.drone != null || !d.set.isEmpty()) continue;   // a drone its statblock, an armour piece its set's share
            assertTrue(d.kg > 0, d.name + ": no real mass (A2: the Lore's fallout_design_kg.tsv)");
            n++;
        }
        assertTrue(n > 200, n + " designs weighed");
        assertEquals(0.55, Production.design("Swords", "Machete").kg, 1e-9, "a machete, not its parts' 10 kg");
        assertEquals(0.0127, Production.design("9x19 rounds", "9x19 ball").kg, 1e-9, "one cartridge");
        assertEquals(16, Production.design("Mines", "Smart anti-tank mine").kg, 1e-9, "the M93 Hornet's kind");
        assertTrue(Production.design("Under-barrel", "Carbon tripod").kg < Production.design("Under-barrel", "Factory tripod").kg
                && Production.design("Under-barrel", "Factory tripod").kg < Production.design("Under-barrel", "Iron tripod").kg,
                "the 146th: a tripod lighter by tier");
    }

    @Test
    void aPartsRowWeighsTheMedianOfAUnitInItsDesigns() {
        Map<String, List<Double>> per = new HashMap<>();
        for (Production.Design d : Production.DESIGNS.values()) {
            double kg = designKg(d);
            int units = d.parts.stream().mapToInt(p -> p.count).sum();
            if (d.drone != null || kg <= 0 || units == 0) continue;
            double unit = kg * Math.max(1, d.makes) / units;   // a design's batch over all its units
            for (Production.Part p : d.parts)
                if (PART_TYPES.contains(p.type)) per.computeIfAbsent(p.type + "|" + p.tier + "|" + p.rarity(d), k -> new ArrayList<>()).add(unit);
        }
        assertTrue(per.size() > 40, per.size() + " parts rows");
        for (Map.Entry<String, List<Double>> e : per.entrySet()) {
            List<Double> v = new ArrayList<>(e.getValue());
            v.sort(null);
            int m = v.size();
            double median = m % 2 == 1 ? v.get(m / 2) : (v.get(m / 2 - 1) + v.get(m / 2)) / 2;
            String[] k = e.getKey().split("\\|");
            assertEquals(median, Items.unitKg(k[0], Integer.parseInt(k[1]), Integer.parseInt(k[2])), 1e-3, e.getKey());
        }
        assertTrue(Items.unitKg("Ammo", 3, 1) < 0.02, "a load weighs grams, its rounds' median");
    }

    /** The 146th: tripods beside the bipods (a heavy gun's, steadier and lighter by tier); the smart mine split, anti-personnel and
     *  anti-tank (*"anti-tank mine having more power and penetration and anti-infantry being just essentially bigger granade"*). */
    @Test
    void theTripodsAndTheTwoSmartMines() {
        assertEquals(List.of(15, 20, 25, 30), List.of("Scrap tripod", "Iron tripod", "Factory tripod", "Carbon tripod").stream()
                .map(n -> Accessories.EFFECTS.get(n).bipod()).toList());
        Production.Design hmg = Production.design("Heavy guns", "12.7 heavy machine gun"), rifle = Production.design("Rifles", "SVD");
        assertTrue(Accessories.fits("Factory tripod", Battle.GEAR.get("12.7 heavy machine gun"), hmg));
        assertFalse(Accessories.fits("Factory tripod", Battle.GEAR.get("SVD"), rifle), "a rifle takes a bipod");
        Data.TrapDef at = Data.TRAPS.get("Smart anti-tank mine"), ap = Data.TRAPS.get("Smart mine");
        assertEquals("charge", at.effect());
        assertTrue(at.min() > ap.max() - 1 && at.pen() > ap.pen(), "more power and penetration");
        assertEquals(0.9, Production.design("Mines", "Smart mine").kg, 1e-9, "a bigger grenade");
        assertEquals(11, Battle.GEAR.get("Tungsten maul").minStrength, "10 kg: a power armour's weapon");
    }

    /** The 147th: *"smart mines and other smart weapons should never do any friendly fire. That should be their main advantage."* */
    @Test
    void smartWeaponsNeverHitTheirOwnSide() {
        for (String n : List.of("Smart dart rifle", "Guided rocket launcher", "Guided under-barrel grenade", "Networked directional mine"))
            assertTrue(Battle.smartName(n), n);
        assertFalse(Battle.smartName("Rocket launcher"));
        for (Data.TrapDef d : Data.TRAPS.values())
            if (Battle.smartName(d.name())) assertTrue(d.friendSafe(), d.name() + " spares the party");
        assertTrue(Data.TRAPS.get("Smart anti-tank mine").friendSafe());
    }

    @Test
    void aFoodNameWeighsItsPortionARowItsNamesMedian() {
        assertEquals(0.198, Items.kg(Items.thingId("Food", 2, 1, "Field grain")), 1e-9);
        assertEquals(0.805, Items.kg(Items.thingId("Food", 3, 1, "Potatoes")), 1e-9);
        List<Double> v = new ArrayList<>();
        for (Production.Named n : Production.TYPES.get("Food").items) if (n.tier == 3 && n.rarity == 4) v.add(n.kg);
        v.sort(null);
        double median = v.size() % 2 == 1 ? v.get(v.size() / 2) : (v.get(v.size() / 2 - 1) + v.get(v.size() / 2)) / 2;
        assertEquals(median, Items.unitKg("Food", 3, 4), 1e-3, "the sealed stores' row");
    }
}
