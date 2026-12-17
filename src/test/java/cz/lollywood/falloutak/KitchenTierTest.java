package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 153 (Marek 12-17, 88th: *"I agree with what you found, lets work with that."*): a better kitchen's advantages over a lower recipe. */
class KitchenTierTest {

    private static Production.Building kitchen(int tier) {
        Production.Building b = new Production.Building();
        b.kind = "Kitchen";
        b.tier = tier;
        return b;
    }

    private static Production.Recipe recipe(int tier) {
        Production.Recipe r = new Production.Recipe();
        r.building = "Kitchen";
        r.tier = tier;
        return r;
    }

    private static Production.Ttr input(String type, int count) {
        Production.Ttr t = new Production.Ttr();
        t.type = type;
        t.tier = 1;
        t.count = count;
        return t;
    }

    @Test
    void aBetterKitchenBurnsLessFuel() {
        Production.Ttr wood = input("Fuel", 10);
        assertEquals(1.0, Production.kitchenFuel(kitchen(1), recipe(1), wood), 1e-9, "the open fire: all of it");
        assertEquals(0.67, Production.kitchenFuel(kitchen(2), recipe(1), wood), 1e-9, "a closed stove: a third less");
        assertEquals(0.2, Production.kitchenFuel(kitchen(3), recipe(1), wood), 1e-9, "gas or electric: a fifth");
        assertEquals(0.2 / 0.67, Production.kitchenFuel(kitchen(3), recipe(2), wood), 1e-9, "a stove's recipe on power");
        assertEquals(1.0, Production.kitchenFuel(kitchen(2), recipe(2), wood), 1e-9, "its own tier: as written");
        assertEquals(7, Production.need(kitchen(2), recipe(1), wood, List.of()), "10 x 0.67, rounded up");
        assertEquals(2, Production.need(kitchen(3), recipe(1), wood, List.of()));
    }

    @Test
    void aLowerKitchenMakesMorePeopleIll() {
        // 88th: T1 the worst; the research's rates a person a year (`consumption.md` round 4)
        assertTrue(Production.KITCHEN_SICK[1] > Production.KITCHEN_SICK[2] && Production.KITCHEN_SICK[2] > Production.KITCHEN_SICK[3]
                && Production.KITCHEN_SICK[3] > Production.KITCHEN_SICK[4]);
        assertEquals(0, Production.KITCHEN_SICK[4], 1e-12, "89th: Kitchen IV makes nobody ill");
        assertEquals(0, Production.kitchenSick(4, 1000, new java.util.Random(1)));
        assertEquals(Production.KITCHEN_SICK[1], Production.KITCHEN_SICK[0], 1e-12, "no kitchen = the open fire");
        java.util.Random rnd = new java.util.Random(7);
        int days = 3650, fed = 100, ill1 = 0, ill3 = 0;
        for (int d = 0; d < days; d++) { ill1 += Production.kitchenSick(1, fed, rnd); ill3 += Production.kitchenSick(3, fed, rnd); }
        assertEquals(0.11 * fed * 10, ill1, 25, "~110 cases in ten years for a hundred at an open fire");
        assertEquals(0.025 * fed * 10, ill3, 12, "~25 with today's kitchen");
        assertTrue(ill1 > 2 * ill3);
        assertEquals(0, Production.kitchenSick(3, 0, rnd), "nobody fed, nobody ill");
    }

    @Test
    void onlyAKitchensFuelShrinks() {
        assertEquals(1.0, Production.kitchenFuel(kitchen(3), recipe(1), input("Food", 10)), 1e-9, "the food it cooks stays");
        Production.Building w = kitchen(3);
        w.kind = "Workshop";
        assertEquals(1.0, Production.kitchenFuel(w, recipe(1), input("Fuel", 10)), 1e-9, "a workshop's forge is not a stove");
        assertEquals(1, Production.need(kitchen(3), recipe(1), input("Fuel", 1), List.of()), "at least one unit");
    }
}
