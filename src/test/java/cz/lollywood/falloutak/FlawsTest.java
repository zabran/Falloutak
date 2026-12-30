package cz.lollywood.falloutak;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** A gift of implants in the body and the flaw it costs ({@link Gifts}, {@link Flaws}); TODO 52, RULED 12-12. */
class FlawsTest extends MockGame {
    private PlayerMock p;
    private Character c;

    @BeforeEach
    void him() {
        p = server.addPlayer("Buyer");
        c = plugin.character(p);
        c.created = true;
        c.name = "Buyer";
        c.outside = true;
        c.effects.clear();   // the example body has an implant of its own
        Gifts.OF.put("g-metal", JsonParser.parseString("{\"kind\":\"implants\",\"tier\":3,\"count\":3,\"flaws\":[{\"name\":\"hot\",\"text\":\"t\",\"other\":{\"flaw_heat\":5}},{\"name\":\"hungry\",\"text\":\"t\",\"other\":{\"flaw_power\":3}},"
                + "{\"name\":\"odd\",\"text\":\"t\",\"mods\":{\"charisma\":-2}},{\"name\":\"rusty\",\"text\":\"t\",\"other\":{\"flaw_metal\":1}}]}").getAsJsonObject());
    }

    @AfterEach
    void none() { Gifts.OF.clear(); Cos.OPTIONS.clear(); }

    private List<Gifts.Choice> of() { return Gifts.choices(plugin, c, "g-metal", new StringBuilder()); }

    private String take(String part) { return of().stream().filter(x -> x.label().equals(part)).findFirst().orElseThrow(() -> new AssertionError(part + " in " + of())).give().apply(p); }

    private void flaw(String key, double v) { c.effects.add(new Character.Effect("a flaw", "cos", "cos-flaw:x", true, new int[7], new LinkedHashMap<>(Map.of(key, v)), 0, null, 100)); }

    private void implant(String name, int tier) { assertNull(c.fit(Data.IMPLANTS.get(name), tier, null)); }

    private Character.Effect has(String name) { return c.implants().stream().filter(e -> e.name().startsWith(name)).findFirst().orElse(null); }

    @Test
    void threeOfHisChoiceInTheBodyThenOneFlaw() {
        c.cosApplied.add("g-metal");
        assertTrue(of().stream().anyMatch(x -> x.label().equals("Reflex Chip")));
        assertTrue(of().stream().noneMatch(x -> x.label().equals("Fingertip Magnet")), "it exists at Tier II only");
        assertTrue(take("Reflex Chip").contains("2 more to pick"));
        assertNotNull(has("Neural Link · Tier II"), "what it needs comes with it");
        assertTrue(of().stream().noneMatch(x -> x.label().equals("Pain Editor") || x.label().equals("Reflex Chip") || x.label().equals("Neural Link")), "the brain is full");
        take("Subdermal Plating");
        assertTrue(of().stream().noneMatch(x -> x.label().equals("Dermal Weave")), "one skin");
        assertTrue(take("Bone Lacing").contains("one flaw"));
        assertEquals(4, c.implants().size());
        assertEquals(List.of("hot", "hungry", "odd", "rusty"), of().stream().map(Gifts.Choice::label).toList());
        int ch = c.attrs(false)[Rules.C];
        take("odd");
        assertEquals(ch - 2, c.attrs(false)[Rules.C]);
        assertTrue(Gifts.waiting(c).isEmpty());
        assertEquals("g-metal", Cos.entryOf("g-metal:implant:Bone Lacing"));
        Gifts.back(c, "g-metal");
        assertEquals(ch, c.attrs(false)[Rules.C]);
        assertEquals(1, c.implants().size(), "the link stays: it was no pick of his");
    }

    @Test
    void aHardTurnHeatsTheMetal() {
        flaw(Flaws.HEAT, 5);
        assertEquals("", Flaws.turn(c, 0), "no metal in him");
        implant("Bone Lacing", 3);
        c.survival.put(Rules.Stat.PAIN, 0.0);
        assertEquals("", Flaws.turn(c, 2), "he spared himself");
        assertEquals(0.0, c.survival.get(Rules.Stat.PAIN));
        assertFalse(Flaws.turn(c, 1).isEmpty());
        assertEquals(5 * c.painGain(), c.survival.get(Rules.Stat.PAIN), 1e-9);
    }

    @Test
    void theyEatACellEveryThreeDaysAndGoDarkWithoutOne() {
        flaw(Flaws.POWER, 3);
        implant("Low-Light Eyes", 3);
        implant("Subdermal Plating", 3);
        implant("Artificial Heart", 3);
        c.clock = 100;
        assertNull(Flaws.hour(plugin, p, c), "the first cell came with them");
        c.clock = 171;
        assertNull(Flaws.hour(plugin, p, c));
        p.getInventory().addItem(Items.make("thing:Power|2|1|Car battery", 2));
        c.clock = 172;
        assertNull(Flaws.hour(plugin, null, c), "nobody at the keyboard: they wait");
        assertTrue(Flaws.hour(plugin, p, c).contains("took a unit of Power"));
        assertEquals(1, p.getInventory().getItem(0).getAmount());
        c.clock += 72;
        assertNotNull(Flaws.hour(plugin, p, c));
        c.clock += 72;
        assertTrue(Flaws.hour(plugin, p, c).startsWith("NO POWER"));
        assertNull(has("Low-Light Eyes"));
        assertNotNull(has("Subdermal Plating"), "a plate needs none");
        assertNotNull(has("Artificial Heart"), "the hardened heart has its own");
        assertTrue(Emp.mend(c, 300, PoisonTest.fail()).startsWith("!"), "no Engineering helps an empty cell");
        assertTrue(Flaws.feed(plugin, p, c).startsWith("!"));
        p.getInventory().addItem(Items.make("thing:Power|1|1|Torch battery", 1));
        assertTrue(Flaws.feed(plugin, p, c).startsWith("!"), "Tier I is too weak");
        p.getInventory().addItem(Items.make("thing:Power|3|1|Cell", 1));
        assertTrue(Flaws.feed(plugin, p, c).startsWith("Your implants wake"));
        assertNotNull(has("Low-Light Eyes"));
        assertTrue(Flaws.starved(c).isEmpty());
        assertNull(Flaws.hour(plugin, p, c), "three days again");
    }

    @Test
    void waterAndLightningEatTheMetal() {
        implant("Bone Lacing", 3);
        assertEquals("", Flaws.current(c, 20));
        flaw(Flaws.METAL, 1);
        assertTrue(Flaws.current(c, 20).contains("80 %"));
        assertTrue(Flaws.water(c).contains("70 %"));
        assertEquals(70, has("Bone Lacing").condition(), 1e-9);
        Flaws.current(c, 90);
        assertEquals(0, has("Bone Lacing").condition(), 1e-9);
        assertEquals("", Flaws.water(c), "nothing left to hurt");
    }
}
