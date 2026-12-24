package cz.lollywood.falloutak;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** What a purchase hands over by itself ({@link Gifts}; TODO 52, 66; RULED 12-10 … 12-12). */
class GiftsTest extends MockGame {
    private PlayerMock p;
    private Character c;

    @BeforeEach
    void him() {
        p = server.addPlayer("Buyer");
        c = plugin.character(p);
        c.created = true;
        c.name = "Buyer";
        plugin.production.buildings.clear();
        plugin.production.beasts.clear();
        plugin.production.prologue = false;
        plugin.roster.pop.groups.clear();
        gift("g-things", "{\"kind\":\"things\",\"designs\":[\"FPV strike drone\",\"Rifle drone\"],\"beasts\":[\"Templated dogs\"]}");
        gift("g-car", "{\"kind\":\"vehicle\",\"kinds\":{\"Car\":2,\"Truck\":3}}");
        gift("g-implant", "{\"kind\":\"implant\",\"tier\":4}");
        gift("g-genes", "{\"kind\":\"genes\",\"packs\":[[\"T3\",\"T3\"],[\"T4\",\"T2\"]]}");
        gift("g-rounds", "{\"kind\":\"rounds\",\"units\":200,\"tier\":3}");
        gift("g-people", "{\"kind\":\"people\",\"share\":0.2}");
        gift("g-group", "{\"kind\":\"group\"}");
    }

    @AfterEach
    void none() { Gifts.OF.clear(); Cos.OPTIONS.clear(); plugin.production.prologue = false; ShelterPeople.reset(); plugin.roster.pop.groups.clear(); }

    private static void gift(String id, String json) { Gifts.OF.put(id, JsonParser.parseString(json).getAsJsonObject()); }

    private List<Gifts.Choice> of(String entry) { return Gifts.choices(plugin, c, entry, new StringBuilder()); }

    private static Gifts.Choice named(List<Gifts.Choice> l, String part) { return l.stream().filter(x -> x.label().contains(part)).findFirst().orElseThrow(() -> new AssertionError(part + " in " + l)); }

    private int carried(String name) { int n = 0; for (var it : p.getInventory().getContents()) if (it != null && Items.title(Items.id(it)).contains(name)) n += it.getAmount(); return n; }

    private void bought(String... ids) { c.cosApplied.addAll(List.of(ids)); }

    @Test
    void aThingOrABeastOfHisChoiceOnce() {
        bought("g-things", "g-things#2");
        assertEquals(2, Gifts.waiting(c).size());
        List<Gifts.Choice> l = of("g-things");
        assertEquals(List.of("FPV strike drone", "Rifle drone", "Templated dog, taught"), l.stream().map(Gifts.Choice::label).toList());
        assertTrue(named(l, "Rifle").give().apply(p).contains("Rifle drone"));
        assertEquals(1, carried("Rifle drone"));
        assertEquals(List.of("g-things#2"), Gifts.waiting(c), "the first one is taken");
        assertTrue(named(of("g-things#2"), "Templated").give().apply(p).contains("Trained animals"));
        assertEquals(1, plugin.production.beasts.size());
        Production.Beast b = plugin.production.beasts.get(0);
        assertEquals("Templated dogs", b.kind);
        assertEquals(3, b.tasks.size(), "taught all it can hold");
        assertTrue(Gifts.waiting(c).isEmpty());
        assertFalse(Gifts.waits(c, "things"));
    }

    @Test
    void aVehicleWaitsForTheOpenDoor() {
        bought("g-car");
        plugin.production.prologue = true;
        StringBuilder why = new StringBuilder();
        assertTrue(Gifts.choices(plugin, c, "g-car", why).isEmpty());
        assertTrue(why.toString().contains("when the door opens"));
        plugin.production.prologue = false;
        List<Gifts.Choice> l = of("g-car");
        assertEquals(2, l.size());
        assertTrue(named(l, "Truck").tip().contains("full tank"), named(l, "Truck").tip());
        named(l, "Truck").give().apply(p);
        Production.Building b = plugin.production.buildings.get(0);
        assertEquals("Truck", b.kind);
        assertEquals(3, b.tier);
        assertEquals(160, b.fuel, 1e-9);
        assertEquals(100, b.condition, 1e-9);
        assertTrue(Vehicles.home(b), "it stands at home");
    }

    @Test
    void anImplantIsDrawnWithWhatItNeeds() {
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (int s = 0; s < 400; s++) { Data.Implant im = Gifts.draw(4, new Random(s)); assertNotNull(im.at(4)); seen.add(im.name()); }
        assertEquals(Data.IMPLANTS.values().stream().filter(x -> x.at(4) != null).count(), seen.size(), "every one of the tier can come");
        for (int k = 0; k < 30; k++) {
            p.getInventory().clear();
            String e = "g-implant#" + (k + 2);
            bought(e);
            String r = of(e).get(0).give().apply(p);
            Data.Implant im = Data.IMPLANTS.values().stream().filter(x -> r.startsWith(x.name() + " ·")).findFirst().orElseThrow(() -> new AssertionError(r));
            assertEquals(im.needs().isEmpty() ? 1 : 2, java.util.Arrays.stream(p.getInventory().getContents()).filter(java.util.Objects::nonNull).mapToInt(org.bukkit.inventory.ItemStack::getAmount).sum(), r);
            if (!im.needs().isEmpty()) assertEquals(1, carried(im.needs() + " (Tier II)"), r);
        }
    }

    @Test
    void aCourseIsTwoOfTheThirdOrOneOfTheFourthAndOneOfTheSecond() {
        bought("g-genes", "g-genes#2");
        List<Gifts.Choice> l = of("g-genes");
        assertTrue(l.size() > 20);
        assertTrue(l.stream().allMatch(x -> x.label().endsWith("(T3)") || x.label().endsWith("(T4)")), "it starts with the higher one");
        assertTrue(l.stream().noneMatch(x -> Data.gene(x.label().replaceAll(" \\(T\\d\\)$", "")).slot().equals("ORGAN")), "no organ by a therapy");
        String r = named(l, "(T4)").give().apply(p);
        assertTrue(r.contains("One more of T2"), r);
        assertTrue(Gifts.waiting(c).contains("g-genes"));
        l = of("g-genes");
        assertTrue(l.stream().allMatch(x -> x.label().endsWith("(T2)")));
        l.get(0).give().apply(p);
        assertFalse(Gifts.waiting(c).contains("g-genes"));
        assertEquals(2, c.therapies.size());
        l = of("g-genes#2");
        Gifts.Choice first = l.stream().filter(x -> x.label().endsWith("(T3)")).filter(x -> c.therapyIn(Data.gene(x.label().replaceAll(" \\(T\\d\\)$", "")).key()) == null).findFirst().orElseThrow();
        assertTrue(first.give().apply(p).contains("One more of T3"));
        List<Gifts.Choice> second = of("g-genes#2");
        assertTrue(second.stream().allMatch(x -> x.label().endsWith("(T3)")) && second.stream().noneMatch(x -> x.label().equals(first.label())), "another one");
    }

    @Test
    void aCrateOfOneLoad() {
        bought("g-rounds");
        List<Gifts.Choice> l = of("g-rounds");
        assertTrue(l.size() > 60);
        p.getInventory().clear();
        Production.Design d = Production.DESIGNS.values().stream().filter(x -> x.group.equals("Rounds") && x.tier == 3).findFirst().orElseThrow();
        assertTrue(l.stream().noneMatch(x -> x.tip().endsWith("Tier IV")));
        l.stream().filter(x -> x.label().equals("200 × " + d.name)).findFirst().orElseThrow().give().apply(p);
        int n = 0;
        for (var it : p.getInventory().getContents()) if (it != null) n += it.getAmount();
        assertEquals(200, n);
        assertTrue(Gifts.waiting(c).isEmpty());
    }

    @Test
    void aFifthOfAllThePeopleAndASecondGroup() {
        bought("g-people", "g-group");
        StringBuilder why = new StringBuilder();
        assertTrue(Gifts.choices(plugin, c, "g-people", why).isEmpty());
        assertEquals("when you have your group", why.toString());
        ShelterPeople.st.on = true;
        List<String> trades = List.of("Guns", "Medicine", "Crafting");
        assertEquals("", ShelterPeople.found(plugin, c, "His ten", "Human", trades, 0, 0));
        for (int k = 0; k < 5; k++) plugin.roster.pop.groupOrNew("Others " + k).heads = 10;
        Population.Group mine = plugin.roster.pop.group("His ten");
        double was = mine.heads;
        List<Gifts.Choice> l = of("g-people");
        assertTrue(l.get(0).label().startsWith("12 people more"), "six groups of ten: a fifth is twelve, " + l);
        l.get(0).give().apply(p);
        assertEquals(was + 12, mine.heads, 1e-9);
        // the second group
        why = new StringBuilder();
        assertTrue(Gifts.choices(plugin, c, "g-group", why).isEmpty() && why.toString().contains("Create your second group"), why.toString());
        assertEquals("", ShelterPeople.found(plugin, c, "His other ten", "Human", trades, 0, 0));
        assertEquals("His ten", c.group, "he stays in his first one");
        assertEquals(10, plugin.roster.pop.group("His other ten").heads, 1e-9);
        assertTrue(Gifts.waiting(c).isEmpty());
        assertTrue(ShelterPeople.found(plugin, c, "A third", "Human", trades, 0, 0).startsWith("! you have your group"));
    }

    @Test
    void thePageShowsWhatWaits() {
        List<Ui.Btn> b = new ArrayList<>();
        Gifts.button(plugin, p, c, b);
        assertTrue(b.isEmpty(), "nothing bought, no button");
        bought("g-rounds");
        Gifts.button(plugin, p, c, b);
        assertEquals(1, b.size());
        c.created = false;
        assertTrue(Gifts.waiting(c).isEmpty(), "not before the character is made");
    }
}
