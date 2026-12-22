package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The mood run (Lore `07e` §1h; the 182nd's day, the 185th's brothel): the rooms serve their share of the base, by its groups' leanings. */
class MoodRunTest {
    private static Production base(int people) { Production pr = new Production(); pr.people = people; return pr; }

    private static Shifts.Services with(List<Shifts.Room> rooms, boolean drink) { return new Shifts.Services(true, 1, true, 0, 0, 0, rooms, drink); }

    @Test
    void aCommonRoomServesItsShareOfTheBaseAndEachTierAddsAPoint() {
        Production pr = base(100);
        Production.Building b = pr.build("Common room", 1, "Common room");
        assertEquals(List.of(new Shifts.Room("Common room", 1, 0.5)), pr.moodRooms(), "25 seats x 2 sittings of 100 people");
        Population.Group g = new Population.Group();
        assertArrayEquals(new double[]{0.75, 2}, Shifts.recreation(with(pr.moodRooms(), false), g), 1e-9, "half the people at Tier I's +4, the rest with none");
        b.units = 2;
        assertArrayEquals(new double[]{1, 4}, Shifts.recreation(with(pr.moodRooms(), false), g), 1e-9, "two rooms serve everyone");
        Production.Building screen = pr.build("Common room", 3, "Screen room");
        assertEquals(2, pr.moodRooms().get(0).tier(), "the screen without its power yesterday: a tier down");
        screen.chargedDay = 5;
        assertEquals(3, pr.moodRooms().get(0).tier(), "with its power: the best tier counts");
        assertEquals(1, pr.moodRooms().get(0).share(), 1e-9);
    }

    @Test
    void aPubPoursOnlyWithAPublicanAndTheDrinkInTheStore() {
        Production pr = base(100);
        Production.Building pub = pr.build("Pub", 2, "Pub");
        assertEquals(List.of(new Shifts.Room("Common room", 2, 0.6)), pr.moodRooms(), "nobody behind its bar: a common room for its 60");
        Base store = new Base(null);
        store.addUnits("Chems", 1, 1, 20);
        assertFalse(pr.pour(store), "no publican, nothing poured");
        pub.crew.add("w1");
        assertEquals(60, pr.pubGuests(), 1e-9);
        assertFalse(pr.pour(store), "30 wanted, 20 in the store: a dry day");
        assertEquals(20, store.count("Chems", 1, 1));
        store.addUnits("Chems", 1, 1, 20);
        assertTrue(pr.pour(store));
        assertTrue(pr.dayPoured);
        assertEquals(10, store.count("Chems", 1, 1), "half a unit a guest");
        Population.Group g = new Population.Group();
        assertArrayEquals(new double[]{0.5 + 1.0 * 0.6, 8 * 0.6}, Shifts.recreation(with(pr.moodRooms(), true), g), 1e-9);
        g.leanings.put("drink", 0);
        assertArrayEquals(new double[]{0.5 + 0.5 * 0.6, 5 * 0.6}, Shifts.recreation(with(pr.moodRooms(), true), g), 1e-9, "a teetotal group: a common room");
    }

    @Test
    void aChapelsPriestRaisesItATierAndAtheistsIgnoreIt() {
        Production pr = base(80);
        Production.Building ch = pr.build("Chapel", 2, "Chapel");
        Population.Group g = new Population.Group();
        assertArrayEquals(new double[]{0.5, 0}, Shifts.recreation(with(pr.moodRooms(), false), g), 1e-9, "Czechia's default: faith 0");
        g.leanings.put("faith", 2);
        assertArrayEquals(new double[]{1.5, 8}, Shifts.recreation(with(pr.moodRooms(), false), g), 1e-9);
        ch.crew.add("priest");
        assertEquals(3, pr.moodRooms().get(0).tier());
        assertArrayEquals(new double[]{1.5, 9}, Shifts.recreation(with(pr.moodRooms(), false), g), 1e-9, "a priest: a tier up");
    }

    @Test
    void theBrothelServesFourteenAWorkerAndNothingToAGroupThatShunsIt() {   // the 185th
        Production pr = base(100);
        Production.Building h = pr.build("Brothel", 1, "Brothel");
        assertTrue(pr.moodRooms().isEmpty(), "no workers: nobody served");
        h.crew.add("a");
        h.crew.add("b");
        assertEquals(List.of(new Shifts.Room("Brothel", 1, 0.28)), pr.moodRooms());
        Population.Group g = new Population.Group();
        assertArrayEquals(new double[]{0.5 + 1.0 * 0.28, 7 * 0.28}, Shifts.recreation(with(pr.moodRooms(), false), g), 1e-9, "the default taste: some");
        g.leanings.put("brothel", 2);
        assertArrayEquals(new double[]{0.5 + 1.25 * 0.28, 9 * 0.28}, Shifts.recreation(with(pr.moodRooms(), false), g), 1e-9);
        g.leanings.put("brothel", 0);
        assertArrayEquals(new double[]{0.5, 0}, Shifts.recreation(with(pr.moodRooms(), false), g), 1e-9);
        assertEquals(1, Shifts.LEANINGS.get("brothel"));
    }

    @Test
    void theVarietyCountsEachOtherKindForTheShareItServes() {
        Population.Group g = new Population.Group();
        g.leanings.put("faith", 1);
        List<Shifts.Room> rooms = List.of(new Shifts.Room("Common room", 2, 1), new Shifts.Room("Chapel", 2, 0.5));
        assertArrayEquals(new double[]{1, 5 + 2 * 0.5}, Shifts.recreation(with(rooms, false), g), 1e-9, "the chapel's half adds half the +2");
        List<Shifts.Room> casino = List.of(new Shifts.Room("Common room", 2, 1), new Shifts.Room("Casino", 3, 0.14));
        assertArrayEquals(new double[]{1, 5 + 2 * 0.14}, Shifts.recreation(with(casino, false), g), 1e-9, "a casino for 14 of 100: its +9 x 0.14 under the room's +5");
    }

    @Test
    void theNurseryMindsElevenChildrenACarerAndTakesTheirCareOffTheParents() {
        Production pr = base(100);
        Production.Building n = pr.build("Nursery", 1, "Nursery");
        assertEquals(0, pr.nurseryShare(44), 1e-9, "no carers");
        n.crew.add("c1");
        n.crew.add("c2");
        assertEquals(0.5, pr.nurseryShare(44), 1e-9, "22 of 44");
        assertEquals(1, pr.nurseryShare(10), 1e-9);
        Population pop = new Population();
        Population.Group diggers = pop.groupOrNew("Diggers"), cooks = pop.groupOrNew("Cooks");
        diggers.heads = 100;
        cooks.heads = 40;
        cooks.leanings.put("kids", 0);
        assertEquals(100 * 0.155 / 0.845, Shifts.children(pop, List.of(diggers, cooks)), 1e-9, "Czechia's 15.5 % aged 0-14; the childless none");
        diggers.doing.put("children", 30);
        assertEquals(30, Shifts.children(pop, List.of(diggers, cooks)), 1e-9, "the GM's own count first");
        Shifts.Services half = new Shifts.Services(true, 1, true, 0.5, 0, 0, List.of(), false);
        assertEquals(Shifts.upkeep(Shifts.Services.BASE, diggers) - 0.5 * (Shifts.CARE_HOME - Shifts.CARE), Shifts.upkeep(half, diggers), 1e-9);
    }

    @Test
    void theirUpkeepIsWhatWearsInThem() {   // the 186th (Lore `leisure-rooms.md`): lives by trade, never the building's 0.6 %
        assertEquals(40, Production.UPKEEP.get("Pub").get(2).parts().get("Stone and glass|2|1"), 1e-3, "its 90 glasses a year");
        assertEquals(20 / 4.0, Production.UPKEEP.get("Pub").get(1).parts().get("Metal|1|1"), 1e-3, "tin mugs");
        assertEquals(27, Production.UPKEEP.get("Chapel").get(1).parts().get("Wood|1|1"), 1e-3, "540 kg of pews over 20 years");
        assertEquals(3.65, Production.UPKEEP.get("Chapel").get(1).parts().get("Fuel|2|1"), 1e-3, "two candles an hour a day");
        assertTrue(Production.UPKEEP.get("Common room").get(1).hours() > 130, "nobody runs it: its cleaning");
        assertTrue(Production.UPKEEP.get("Brothel").get(2).parts().get("Textile|2|1") > 5 * Production.UPKEEP.get("Nursery").get(2).parts().get("Textile|2|1"), "a sheet and a towel a client");
    }

    @Test
    void cleanClothesAndAVillaRaiseTheMoodForTheShareTheyServe() {   // the 138th's laundry, the villa's own house
        Production pr = base(100);
        pr.build("Villa", 2, "Villa");
        assertEquals(0.04, pr.villaShare(), 1e-9, "a family of four of 100");
        Population.Group g = new Population.Group();
        Society.liveMood(g, new Society.State(3, 0, 3, 1, false, false, 0, 0, -1, 40, 0.5, pr.villaShare()));
        double clothes = 0, villa = 0;
        for (Society.Line l : g.moodLines) { if (l.key.equals("clothes")) clothes = l.value; if (l.key.equals("villa")) villa = l.value; }
        assertEquals(1, clothes, 1e-9, "+2 for the half it washes for");
        assertEquals(0.2, villa, 1e-9, "+4 x 0.04, rounded to a tenth");
    }
}
