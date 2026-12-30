package cz.lollywood.falloutak;

import cz.lollywood.falloutak.Figure.Part;
import io.papermc.paper.dialog.DialogResponseView;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.ShadowColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.entity.Player;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.form;
import static cz.lollywood.falloutak.Menus.line;

/**
 * THE PAGES WHERE A LOOK IS MADE (276; the 255th: *"The players will get to create their character's look during character creation (with the same look as last time saved when creating every new character afterwards)"*): one page with every part, a page
 * of its kinds, a page of its colours (a palette, or three sliders), and on each of them the figure itself as the game shows it, from the front and behind ({@link FigureView}; the head's parts nearer), drawn in the text by a font of our pack whose letters are pixels ({@link #picture}). A look is signed only when it is
 * done, never while one tries. {@code who}: whose genes it is shown with.
 */
final class FigureMenus {
    private FigureMenus() {}

    // ------------------------------------------------------------------ the picture
    static final Key FONT = Key.key("falloutak", "pixels");
    /** The font's letters: a stroke 1, 2, 4 or 8 pixels long in each of a text line's nine rows (from {@code PIXEL} on, four a row); a step on and a step back of 1, 2, 4 ... 256. */
    static final char PIXEL = '\ue100', ON = '\ue140', BACK = '\ue150';
    /** A letter's own width is a pixel more than what is drawn of it: a step back after each. */
    private static void step(StringBuilder s, int n) { char from = n < 0 ? BACK : ON; for (int i = 0, k = Math.abs(n); k > 0; i++, k >>= 1) if ((k & 1) == 1) s.append((char) (from + i)); }
    private static void stroke(StringBuilder s, int row, int n) { for (int i = 3; i >= 0; i--) while (n >= 1 << i) { s.append((char) (PIXEL + 4 * row + i)).append(BACK); n -= 1 << i; } }

    /** Nine rows of the picture on each line of text, one of the client's pixels a pixel; each row begins again at the line's start; a stroke of one colour is one piece of text, with the way to it before it. */
    static Component picture(BufferedImage v) {
        TextComponent.Builder all = Component.text().font(FONT).shadowColor(ShadowColor.none());
        int w = v.getWidth();
        for (int y0 = 0; y0 < v.getHeight(); y0 += 9) {
            StringBuilder s = new StringBuilder(y0 > 0 ? "\n" : "");
            int at = 0;
            for (int r = 0; r < 9 && y0 + r < v.getHeight(); r++) for (int x = 0; x < w; ) {
                int c = v.getRGB(x, y0 + r), n = 1;
                while (x + n < w && v.getRGB(x + n, y0 + r) == c) n++;
                if (SkinPaint.seen(c)) {
                    step(s, x - at);
                    stroke(s, r, n);
                    all.append(Component.text(s.toString(), TextColor.color(c & 0xFFFFFF)));
                    s.setLength(0);
                    at = x + n;
                }
                x += n;
            }
            step(s, w - at);      // every line as wide as the others, or they would be centred apart
            all.append(Component.text(s.toString()));
        }
        return all.build();
    }

    private static List<Component> shown(Figure f, Character who, boolean near, Component... more) {
        List<Component> l = new ArrayList<>();
        if (Items.drawingsOn) l.add(picture(FigureView.view(f, GeneLooks.of(who), near)));
        else l.add(line("Without the server's resource pack you cannot see it here: " + f.text() + ".", NamedTextColor.GRAY));
        l.addAll(List.of(more));
        return l;
    }

    /** The head's parts are shown nearer. */
    private static boolean near(String title) { return List.of(Part.HAIR.title, Part.BEARD.title, Part.HEAD.title, Part.MASK.title, "Eyes").contains(title); }

    // ------------------------------------------------------------------ the pages
    /** Where one makes it: {@code title}, what the last button says and does, the way back. */
    record Desk(String title, Figure f, Character who, String done, Consumer<Player> then, Consumer<Player> back) {}

    static void page(Player p, Desk d) {
        Figure f = d.f();
        List<Ui.Btn> b = new ArrayList<>();
        b.add(btn(d.done(), "this is how the others see you; you can change it later among your actions", d.then()));
        Figure last = Figure.last(p.getUniqueId());
        if (last != null && !last.code().equals(f.code())) b.add(btn("As last time", last.text(), x -> page(x, with(d, last))));
        b.add(btn("Skin: " + Figure.name(Figure.TONES, f.tone), "from pale to dark; a gene may still change it", x -> tones(x, d)));
        b.add(btn("Eyes: " + Figure.name(Figure.COLOURS, f.eyes), "", x -> colour(x, d, "Eyes", f.eyes, (y, hex) -> { f.eyes = hex; page(y, d); }, y -> page(y, d))));
        for (Part part : Part.values()) b.add(btn(part.title + ": " + f.text(part), "", x -> kinds(x, d, part)));
        b.add(btn("Arms: " + (f.narrow ? "narrow" : "broad"), "click for the other", x -> { f.narrow = !f.narrow; page(x, d); }));
        b.add(btn("Somebody else", "all of it by chance", x -> { Figure n = Figure.random(new Random()); page(x, with(d, n)); }));
        Menus.menu(p, d.title(), shown(f, d.who(), false, line("The clothes only look: armour you put on is worn over them.", NamedTextColor.GRAY)), List.of(), b, d.back(), 2);
    }

    /** The same desk with another figure's parts on it (the figure itself stays the one its owner holds). */
    private static Desk with(Desk d, Figure other) {
        Figure n = other.copy(), f = d.f();
        f.kind = n.kind; f.colour = n.colour; f.tone = n.tone; f.eyes = n.eyes; f.narrow = n.narrow;
        return d;
    }

    private static void tones(Player p, Desk d) {
        List<Ui.Btn> b = new ArrayList<>();
        for (Map.Entry<String, String> e : Figure.TONES.entrySet()) b.add(btn((e.getValue().equals(d.f().tone) ? "✓ " : "") + e.getKey(), "", x -> { d.f().tone = e.getValue(); page(x, d); }));
        Menus.menu(p, d.title() + ": the skin", shown(d.f(), d.who(), false), List.of(), b, x -> page(x, d), 3);
    }

    static void kinds(Player p, Desk d, Part part) {
        Figure f = d.f();
        List<Ui.Btn> b = new ArrayList<>();
        if (part.coloured && !part.none(f.kind(part))) b.add(btn("Colour: " + Figure.name(Figure.COLOURS, Figure.hex(f.colour(part))), "a palette, or any colour you make yourself", x -> colour(x, d, part.title, Figure.hex(f.colour(part)),
                (y, hex) -> { f.colour.put(part, hex); kinds(y, d, part); }, y -> kinds(y, d, part))));
        if (part == Part.BEARD && f.colour.containsKey(part)) b.add(btn("As the hair", "the beard's colour follows the hair's again", x -> { f.colour.remove(part); kinds(x, d, part); }));
        for (String k : part.kinds) b.add(btn((k.equals(f.kind(part)) ? "✓ " : "") + k, "", x -> { f.set(part, k, null); kinds(x, d, part); }));
        Menus.menu(p, d.title() + ": " + part.title.toLowerCase(java.util.Locale.ROOT), shown(f, d.who(), near(part.title)), List.of(), b, x -> page(x, d), 3);
    }

    /** A colour: one of the palette, or made: by its hue, its strength and its light, or by its code. */
    static void colour(Player p, Desk d, String what, String now, BiConsumer<Player, String> take, Consumer<Player> back) {
        int c = Figure.rgb(now, 0xFF808080);
        float[] h = java.awt.Color.RGBtoHSB(c >> 16 & 255, c >> 8 & 255, c & 255, null);
        List<Ui.In> in = List.of(slider("hue", "Hue", 360, h[0] * 360), slider("strength", "Strength", 100, h[1] * 100), slider("light", "Light", 100, h[2] * 100),
                Ui.In.text("code", Component.text("Or its code, as #3A5A8A")).initial("").maxLength(7).build());
        List<Ui.Btn> b = new ArrayList<>();
        b.add(form("Take my own colour", "the sliders' (hue 0 is red, 60 yellow, 120 green, 240 blue), or the code's when you wrote one", (v, x) -> {
            String code = v.getText("code") == null ? "" : v.getText("code").strip().replace("#", "");
            take.accept(x, code.matches("[0-9a-fA-F]{6}") ? code.toUpperCase(java.util.Locale.ROOT) : Figure.hex(java.awt.Color.HSBtoRGB(read(v, "hue") / 360, read(v, "strength") / 100, read(v, "light") / 100)));
        }));
        for (Map.Entry<String, String> e : Figure.COLOURS.entrySet()) b.add(btn(e.getKey(), "", x -> take.accept(x, e.getValue())));
        Menus.menu(p, d.title() + ": " + what.toLowerCase(java.util.Locale.ROOT) + ", the colour", shown(d.f(), d.who(), near(what), Component.text("Now: " + Figure.name(Figure.COLOURS, now) + " ■", TextColor.color(c & 0xFFFFFF))), in, b, back, 4);
    }

    private static Ui.In slider(String key, String label, int max, float now) { return Ui.In.numberRange(key, Component.text(label), 0, max).step(1).initial(Math.max(0, Math.min(max, Math.round(now)))).build(); }

    private static float read(DialogResponseView v, String key) { Float f = v.getFloat(key); return f == null ? 0 : f; }

    // ------------------------------------------------------------------ at the creation, and later
    /** The figure a new character begins with: his player's last one, else what stands for him already, else one of his own skin's colours. */
    static void begin(Player p, Character draft) {
        if (draft.figure != null) return;
        Figure last = Figure.last(p.getUniqueId());
        Character old = Menus.pl == null ? null : Menus.pl.characters.get(p.getUniqueId());
        draft.figure = last != null ? last : old != null && old.figure != null ? old.figure.copy() : Figure.plain(draft.name + p.getName());
    }

    /** Done: kept for his next character too. */
    static void done(Player p, Character c) {
        c.figure.made = true;
        Figure.keep(p.getUniqueId(), c.figure);
    }

    /** Among his actions: the same page on the character he plays; nothing changes until he is done. */
    static void mine(Player p, Character c) {
        if (c.figure == null) begin(p, c);
        Figure f = c.figure.copy();
        page(p, new Desk("Your look", f, c, "Done: this is me", x -> { c.figure = f; done(x, c); Menus.say(x, "Your look is kept" + (GeneSkins.on ? "; the others see it in a minute at most." : ".")); Menus.actions(x); }, Menus::actions));
    }
}
