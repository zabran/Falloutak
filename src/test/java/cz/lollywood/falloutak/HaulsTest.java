package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;

import java.util.List;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The last-minute hauls (07 §16, RULED 11-21: *"Are the hauls' contents and numbers in the table right? - yes, now it seems fine."* ·
 * *"Should I build the hauls into the plugin now - yes, it will be part of prologue."*): one haul a player, clicked through the pages.
 */
class HaulsTest extends MockGame {
    /** What an average character runs with: 45 % of (25 + 25 × Strength 5 + Athletics 15) × 0.5 kg; a weak and a strong one's. */
    static final double AVERAGE = 37.125, WEAK = 25.9, STRONG = 65.2;

    /** The 279th: *"just use reasonable amount of what they could bring. The only max should be carry weight, so some characters can
     *  actually bring more things."*; the 280th: *"count carry capacity until their movement gets slowed on the world map in this case."* */
    @Test
    void aHaulIsWhatHeRunsWith() {
        assertEquals(9, Hauls.HAULS.size());   // the 282nd: the gun shop, the clothes shop; the 283rd: the car park dropped
        // a unit weighs what it weighs (A9's finer units): half a laptop is boards, a jacket is cloth
        for (Hauls.Haul h : Hauls.HAULS.values()) for (Hauls.Item i : h.items()) if (List.of("Electronics", "Textile").contains(i.type()) && i.share() > 0)
            assertTrue(i.kg() <= 2 * Items.unitKg(i.type(), i.tier(), i.rarity()), h.name() + ": " + i.kg() + " kg for a unit of " + Items.unitKg(i.type(), i.tier(), i.rarity()));
        // the gun shop's two guns can be put together out of what it holds, and a run of rounds loaded
        for (String[] g : new String[][]{{"Rifles", "Hunting rifle"}, {"Shotguns", "Double-barrel shotgun"}}) for (Production.Part p : Production.design(g[0], g[1]).parts)
            assertTrue(Hauls.HAULS.get("gunshop").items().stream().anyMatch(i -> i.type().equals(p.type) && i.tier() == p.tier && i.rarity() == p.rarity(Production.design(g[0], g[1])) && i.count() >= p.count), g[1] + ": " + p.type);
        assertEquals("15 Electronics III (a grow lamp) + 4 Seeds III (seed potatoes) + 8 Seeds III (racks of seed packets) + 10 Stone and glass I (pressed bricks of soil) + 18 Gear and tools II (spades, hoes, rakes, shears, watering cans)",
                Hauls.HAULS.get("flowerpots").contents(AVERAGE));
        assertEquals("3 Gear and tools III (power tools) + 2 Gear and tools III (respirators) + 3 Gear and tools II (a saw, an axe, a crowbar) + 1 Gear and tools III (a welding set)"
                + " + 11 Machinery III (small motors, bearings, screws) + 4 Metal III (pipe, sheet, wire)", Hauls.HAULS.get("hardware").contents(AVERAGE));
        assertEquals("3 XP books of Tier III (300 XP to each reader, once a title)", Hauls.HAULS.get("bookshop").contents(AVERAGE));
        for (Hauls.Haul h : Hauls.HAULS.values()) {
            double before = -1;
            for (double cap : new double[]{1, 12, WEAK, AVERAGE, STRONG, 140}) {   // never more than he runs with; the stronger bring more
                double kg = h.brings(cap).stream().mapToDouble(i -> i.count() * i.kg()).sum() + h.books(cap) * h.bookKg();
                int n = h.brings(cap).stream().mapToInt(Hauls.Item::count).sum() + h.books(cap);
                if (cap >= 12) assertTrue(kg <= cap + 1e-9, h.name() + ": " + kg + " of " + cap + " kg");
                assertTrue(h.bookKg() > 0 ? n >= Math.max(1, before) : cap <= WEAK ? n >= before : n > before, h.name() + " at " + cap + " kg: " + n);
                before = n;
                if (cap == AVERAGE && h.bookKg() == 0) assertTrue(kg > cap - 3, h.name() + " leaves " + (cap - kg) + " kg");
            }
            for (Hauls.Item i : h.items()) {   // every type is one of the store's; whatever it names there is
                assertTrue(Production.TYPES.containsKey(i.type()), i.type());
                for (String n : i.names()) if (n.contains("|")) assertNotNull(Production.DESIGNS.get(n), n);
            }
        }
        // at his full pace: over the marching load he would be slower
        Character c = plugin.character(player());
        assertEquals(1, Rules.loadPace(Hauls.carries(c), c.capacityKg(), false), 1e-9);
        assertTrue(Rules.loadPace(Hauls.carries(c) + 1, c.capacityKg(), false) < 1);
    }

    /** Round 8: *"needing 2 players with flowerpots to get grow room"*: two of them have all it takes, one never does, and it can be begun inside. */
    @Test
    void twoFlowerpotsHaulsHaveTheWholeGrowRoom() {
        Production.Recipe build = Production.RECIPES.get("build-a-grow-room");
        for (double cap : new double[]{WEAK, AVERAGE, 140}) for (Production.Ttr in : build.inputs) {
            if (in.type.equals("Wood")) continue;   // the 283rd: no boards any more, the shelter's pallets are boards (ShelterMonthTest)
            int one = Hauls.HAULS.get("flowerpots").brings(cap).stream().filter(x -> x.type().equals(in.type) && x.tier() >= in.tier).mapToInt(Hauls.Item::count).sum();
            assertTrue(2 * one >= in.count, "two at " + cap + " kg: " + 2 * one + " of " + in.count + " " + in.type);
        }
        int lamps = Hauls.HAULS.get("flowerpots").brings(140).stream().filter(x -> x.type().equals("Electronics")).mapToInt(Hauls.Item::count).sum();
        assertTrue(lamps < 30, "one alone never");
    }

    @Test
    void theStrongerBringMore() {
        Production pr = plugin.production;
        Base base = plugin.base;
        PlayerMock a = player(), b = player();
        plugin.character(b).base[Rules.S] = 8;
        double ca = Hauls.carries(plugin.character(a)), cb = Hauls.carries(plugin.character(b));
        assertTrue(cb > ca + 15, ca + " and " + cb);
        Hauls.pick(pr, base, a, "electronics");
        int one = base.count("Electronics", 3, 1);
        assertEquals((int) Math.floor((ca - 4.8) / 0.11 + 1e-9), one);
        Hauls.pick(pr, base, b, "electronics");
        assertEquals((int) Math.floor((cb - 4.8) / 0.11 + 1e-9), base.count("Electronics", 3, 1) - one);
        Hauls.page(b);
        assertTrue(page().text().contains("runs with " + Math.round(cb) + " kg at full pace"), page().text());
    }

    @Test
    void eachPlayerGrabsOneHaulAndTwoFlowerpotsBuildAGrowRoom() {
        Production pr = plugin.production;
        Base base = plugin.base;
        PlayerMock a = player(), b = player();
        Menus.actions(a);
        click("The last-minute haul");
        assertTrue(page().text().contains("You have not grabbed yours yet."), page().text());
        click("Flowerpots and seeds");
        click("Grab it");
        assertTrue(said(a).contains("You grab Flowerpots and seeds in the garden shop on the way down, all you can carry at a run: 15 Electronics III"), "the pick told");
        assertTrue(page().text().contains("You grabbed: Flowerpots and seeds."), page().text());
        assertTrue(base.count("Stone and glass", 1, 1) >= 10, "the soil");
        assertEquals(15, base.count("Electronics", 3, 1));
        assertEquals(12, base.count("Seeds", 3, 1));
        // once a player: the Actions page drops the button, a second pick is refused
        Menus.actions(a);
        assertFalse(page().labels().contains("The last-minute haul"), page().labels().toString());
        assertTrue(Hauls.pick(pr, base, a, "pharmacy").startsWith("! you have grabbed your haul already: Flowerpots and seeds"));
        assertEquals(0, base.count("Medicine", 3, 1));
        // round 8: "needing 2 players with flowerpots to get grow room": the second one makes the soil and the lamps of Build a grow room
        Hauls.pick(pr, base, b, "flowerpots");
        Production.Recipe build = Production.RECIPES.get("build-a-grow-room");
        base.addUnits("Wood", 2, 1, 4);   // a pallet's boards
        for (Production.Ttr in : build.inputs) assertTrue(base.count(in.type, in.tier, 0) >= in.count, in.type + " " + in.tier);
        assertEquals(2, pr.hauls.size());
        // the GM sees both, and the haul page counts them
        Menus.actions(a);
        click("GM menu");
        click("The last-minute hauls (2)");
        assertTrue(page().labels().contains("Take back: " + a.getName() + " · Flowerpots and seeds"), page().labels().toString());
    }

    @Test
    void theBookshopsXpBooksAreReadOnceAPersonAndByAGroup() {
        Production pr = plugin.production;
        Base base = plugin.base;
        PlayerMock a = player(), b = player();
        Hauls.pick(pr, base, a, "bookshop");
        int each = Hauls.HAULS.get("bookshop").books(Hauls.carries(plugin.character(a)));
        assertEquals(each, pr.library.size());
        Hauls.pick(pr, base, b, "bookshop");
        // new titles for each player who picks the bookshop
        assertEquals(2 * each, pr.library.size());
        assertEquals(Hauls.TITLES.subList(0, 2 * each), pr.library.stream().map(x -> x.title).toList());
        assertEquals(a.getName(), pr.library.get(0).from);
        String t = Hauls.TITLES.get(0);
        Character c = plugin.character(a);
        long xp0 = c.xp;
        Menus.actions(a);
        click("Production");
        click("The base's books (" + 2 * each + ")");
        click(t + " · 300 XP");
        click("Read it (" + c.name + ")");
        assertEquals(xp0 + 300, c.xp);                                                   // 100 × tier III × rarity 1
        assertTrue(page().labels().contains(t + " · read"), page().labels().toString());
        assertTrue(Hauls.read(pr, a, c, t).startsWith("! " + c.name + " has read " + t + " already"));
        assertEquals(xp0 + 300, c.xp);
        // a group: each member adds the book's XP to the pool, once a title a group
        Population.Group g = plugin.roster.pop.groups.stream().filter(x -> plugin.roster.pop.members(x.name) > 0).findFirst().orElseThrow();
        int n = plugin.roster.pop.members(g.name);
        double pool = g.xp;
        assertTrue(Hauls.groupRead(pr, g.name, t).startsWith(g.name + ": " + n), "the group reads");
        assertEquals(pool + 300.0 * n, g.xp, 1e-9);
        assertTrue(Hauls.groupRead(pr, g.name, t).startsWith("! " + g.name + " has read"));
        // the GM takes back the second bookshop (unread); the first stays (read)
        assertTrue(Hauls.undo(pr, base, b.getUniqueId().toString()).contains("may pick again"));
        assertEquals(each, pr.library.size());
        assertTrue(Hauls.undo(pr, base, a.getUniqueId().toString()).contains("has been read: the pick stays"));
        // b picks again: the shelf's next free titles
        Hauls.pick(pr, base, b, "bookshop");
        assertEquals(Hauls.TITLES.subList(0, 2 * each), pr.library.stream().map(x -> x.title).toList());
    }

    @Test
    void aPickIsTakenBackOnlyWhileAllOfItIsInTheStore() {
        Production pr = plugin.production;
        Base base = plugin.base;
        PlayerMock a = player();
        Hauls.pick(pr, base, a, "supermarket");
        int sweet = base.count("Food", 3, 2), dose = base.count("Chems", 1, 1);   // the 283rd: the honey and the chocolate one row, the drinks and the smokes another
        assertTrue(sweet > 28 && dose > 88, sweet + " sweet portions, " + dose + " doses");
        assertTrue(base.unlocked.containsAll(List.of("Chocolate", "Nicotine", "Alcohol")), base.unlocked.toString());
        base.takeUnits("Chems", 1, 1, 1);                                                 // a drink drunk
        assertTrue(Hauls.undo(pr, base, a.getUniqueId().toString()).startsWith("! the store no longer holds "));
        base.addUnits("Chems", 1, 1, 1);
        assertTrue(Hauls.undo(pr, base, a.getUniqueId().toString()).contains("taken back"));
        assertEquals(0, base.count("Food", 3, 2));
        assertEquals(0, base.count("Chems", 1, 1));
        assertTrue(pr.hauls.isEmpty());
        // saved with the base's production state and read back
        Hauls.pick(pr, base, a, "pharmacy");
        Production back = Store.GSON.fromJson(Store.GSON.toJson(pr), Production.class);
        assertEquals("pharmacy", back.hauls.get(a.getUniqueId().toString()).haul);
    }
}
