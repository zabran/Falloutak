package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 104 (Marek 12-12, RULED; 12-13, 21st: *"Please continue with TODO 104."*): the fashion looks at creation. Born with = for good;
 * an adult's non-standard gene = a one-gene set, 15 years; the one Look slot is the price; T1 a colour, T2 a shape that only looks,
 * T3 a look that works on everyone (not at the start); a tail takes the tailed armour fit.
 */
class FashionLookTest extends MockGame {

    private static Character.Therapy look(Character c) { return c.therapyIn("Look"); }

    @Test
    void theStartOffersColoursAndShapes() {
        List<Data.Gene> l = Forms.startLooks();
        assertEquals(10, l.size(), "four colours (T1) and six shapes (T2)");
        assertTrue(l.stream().allMatch(g -> g.slot().equals("Look") && g.tierNo() <= 2));
        assertEquals(6, l.stream().filter(g -> g.tierNo() == 2).count());
        Data.Gene charm = Data.GENES.get("Fashion: charming look");
        assertNotNull(charm, "the ladder's T3: a look that works on everyone");
        assertEquals(3, charm.tierNo());
        assertEquals(1, charm.mods()[3], "C +1 with everyone");
        assertFalse(l.contains(charm), "T3 not at the start");
        assertTrue(l.stream().allMatch(g -> g.load() == 0), "a look that only looks costs no food");
    }

    @Test
    void bornWithItStaysForGood() {
        Character c = Character.sample("Kit");
        Forms.setLook(c, "Fashion: animal ears", " fox, red ", true);
        Forms.applyLook(c);
        Character.Therapy t = look(c);
        assertNotNull(t);
        assertEquals(0, t.hours, 1e-9, "for good");
        assertTrue(t.active(), "already in place at D");
        assertTrue(t.set.contains("born with it: fox, red"), t.set);
        assertTrue(c.tpl().genes().stream().anyMatch(g -> g.name().equals("Fashion: animal ears")));
        for (int seed = 0; seed < 30; seed++) c.radiationRolls(0, 700, new Random(seed));
        assertNotNull(look(c), "radiation never switches a born-with look off");
        assertEquals("on", look(c).state);
    }

    @Test
    void anAdultsSetLastsFifteenYears() {
        Character c = Character.sample("Kit");
        Forms.setLook(c, "Fashion: hair", "moss green", false);
        Forms.applyLook(c);
        Character.Therapy t = look(c);
        assertEquals(15 * 8760, t.hours, 1e-9, "a gene set: 15 years");
        assertTrue(t.set.startsWith("a gene set before D"), t.set);
        assertTrue(t.active());
        t.elapsed = 15 * 8760;
        assertFalse(t.active(), "gone after its 15 years");
    }

    @Test
    void oneLookABody() {
        Character c = Character.sample("Kit");
        Forms.setLook(c, "Fashion: fangs", "", true);
        Forms.applyLook(c);
        Forms.setLook(c, "Fashion: elf ears", "", false);
        Forms.applyLook(c);
        assertEquals(1, c.therapies.stream().filter(t -> t.g().slot().equals("Look")).count(), "the one Look slot");
        assertEquals("Fashion: elf ears", look(c).gene);
        Data.Template withLook = Data.TEMPLATES.values().stream().filter(t -> t.genes().stream().anyMatch(g -> g.slot().equals("Look"))).findFirst().orElseThrow();
        Character d = Character.sample("Kit");
        d.applyTemplate(withLook.name());
        Data.Gene own = Forms.templateLook(d);
        assertNotNull(own);
        Forms.setLook(d, "Fashion: horn buds", "", false);
        Forms.applyLook(d);
        assertTrue(d.tpl().genes().stream().noneMatch(g -> g.name().equals(own.name())), "the template's look gives way while it lasts");
        Forms.setLook(d, null, "", false);
        d.therapies.clear();
        Forms.applyLook(d);
        assertTrue(d.therapies.isEmpty(), "no look picked: nothing laid on");
    }

    @Test
    void aTailTakesTheTailedFit() {
        Character c = Character.sample("Kit");
        assertEquals(Character.STANDARD, c.fit());
        Forms.setLook(c, Character.TAIL_LOOK, "a fox", true);
        Forms.applyLook(c);
        assertEquals("tailed", c.fit(), "12-12: a tail takes the tailed armour fit");
        Forms.setLook(c, "Fashion: animal ears", "a fox", true);
        Forms.applyLook(c);
        assertEquals(Character.STANDARD, c.fit(), "ears alone: the human shape");
        Character orc = Character.sample("Grom");
        orc.applyTemplate("Orc");
        Forms.setLook(orc, Character.TAIL_LOOK, "", false);
        Forms.applyLook(orc);
        assertEquals("large", orc.fit(), "a large body stays large");
    }

    @Test
    void theCreationAsksForIt() {
        PlayerMock p = player(0.5, 0.5, false);
        p.performCommand("sheet create");
        click("Human");
        Ui.Page pick = click("A look gene: none", "name", "Tester");
        assertTrue(pick.title().contains("your look"), pick.title());
        assertTrue(pick.text().contains("One look gene a body"), pick.text());
        Ui.Page form = click("animal ears and a tail (T2)");
        assertTrue(form.text().contains("Born with it"), form.text());
        Ui.Page back = click("Born with it (for good)", "what", "fox, red");
        assertTrue(back.title().startsWith("New character · 2"), back.title());
        assertTrue(back.buttons().stream().anyMatch(b -> b.label().equals("A look gene: animal ears and a tail, born with it")), back.text());
    }
}
