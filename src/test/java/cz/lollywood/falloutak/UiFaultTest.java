package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** What a real client refuses in a page ({@link Ui#fault}): the rules of Paper's own dialog builders, which the mock server does not have. */
class UiFaultTest {
    static Ui.Btn b(String l, int w) { return new Ui.Btn(l, "tip", w, (v, p) -> {}); }

    static String page(Ui.Type t, List<Ui.In> in, List<Ui.Btn> bs, Ui.Btn exit, int width, int columns) {
        return Ui.fault(new Ui.Page(null, "Title", List.of(Component.text("a line")), width, in, t, bs, exit, columns, true));
    }

    static String input(Ui.In... in) { return page(Ui.Type.MULTI, List.of(in), List.of(b("Go", 0)), null, 0, 2); }

    static Ui.RangeB range(float a, float z) { return Ui.In.numberRange("n", Component.text("N"), a, z); }

    @Test void aPageInOrderPasses() {
        assertNull(input(Ui.In.text("name_1", Component.text("N")).initial("Honza").maxLength(5).build(), range(0, 10).initial(10).build(),
                Ui.In.bool("ok", Component.text("OK")).build(), Ui.In.choice("c", "C", List.of("a", "b"))));
        assertNull(input(range(3, 3).build()), "a slider with one value");
        assertNull(page(Ui.Type.CONFIRM, List.of(), List.of(b("Yes", 1024)), b("No", 0), 1024, 0));
    }

    @Test void aPageWithNothingButItsWayOutIsANotice() {
        Ui.Page p = new Ui.Page(null, "The railway", List.of(Component.text("nothing runs")), 0, List.of(), Ui.Type.MULTI, List.of(), b("Back", 0), 2, true);
        assertEquals("no button", Ui.fault(p), "Paper refuses a menu of no buttons");
        assertNull(Ui.fault(p.real()));
        assertEquals(Ui.Type.NOTICE, p.real().type());
        assertEquals("Back", p.real().buttons().get(0).label(), "its one button leads back");
        Ui.Page q = new Ui.Page(null, "T", List.of(), 0, List.of(), Ui.Type.MULTI, List.of(b("Go", 0)), b("Back", 0), 2, true);
        assertSame(q, q.real(), "any other page as it is");
    }

    @Test void theButtons() {
        assertEquals("no button", page(Ui.Type.MULTI, List.of(), List.of(), b("Back", 0), 0, 2));
        assertTrue(page(Ui.Type.MULTI, List.of(), List.of(b("Wide", 1025)), null, 0, 2).contains("1025 wide"));
        assertTrue(page(Ui.Type.MULTI, List.of(), List.of(b("Go", 0)), b("Back", 2000), 0, 2).contains("Back"), "the exit too");
        assertEquals("0 columns", page(Ui.Type.MULTI, List.of(), List.of(b("Go", 0)), null, 0, 0));
        assertTrue(page(Ui.Type.CONFIRM, List.of(), List.of(b("Yes", 0)), null, 0, 2).contains("no way out"));
        assertTrue(page(Ui.Type.MULTI, List.of(), List.of(b("Go", 0)), null, 1025, 2).contains("1025 wide"));
        assertTrue(page(Ui.Type.MULTI, List.of(), List.of(new Ui.Btn("Go", "x".repeat(65536), 0, (v, p) -> {})), null, 0, 2).contains("too much"));
    }

    @Test void theInputs() {
        assertTrue(input(range(1, 10).initial(0).build()).contains("outside 1.0 to 10.0"));
        assertTrue(input(range(5, 1).initial(3).build()).contains("outside"), "a slider turned round");
        assertTrue(input(range(0, 10).step(0).build()).contains("step"));
        assertTrue(input(Ui.In.choice("c", "C", List.of())).contains("offers nothing"));
        assertTrue(input(Ui.In.choice("c", "C", List.of("a", "a"))).contains("twice"));
        assertTrue(input(Ui.In.text("t", Component.text("T")).initial("abcdef").maxLength(5).build()).contains("6 letters of 5"));
        assertTrue(input(Ui.In.bool("two-words", Component.text("B")).build()).contains("letters, digits"));
        assertTrue(input(Ui.In.bool("a", Component.text("A")).build(), Ui.In.bool("a", Component.text("B")).build()).contains("there twice"));
    }

    /** The Body page broke on a real server (0.341.0): a long title left its small print a line of no width. */
    @Test void aLineOfNoWidthBreaksNothing() {
        assertEquals(List.of("a", "b", "c"), Txt.wrap("abc", 0, false));
        assertEquals(List.of("a", "b", "c", "d"), Txt.wrap("ab cd", -20, true));
        Txt.Table t = new Txt.Table(200).title("A title much longer than the table it stands over is wide", "its small print goes under it").row(new Txt.Table.Cell("x", net.kyori.adventure.text.format.NamedTextColor.WHITE, false, false));
        assertTrue(t.render().size() >= 3, "the title, its small print under it, the row");
    }
}
