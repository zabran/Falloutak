package cz.lollywood.falloutak;

import com.google.gson.Gson;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

/**
 * WHAT EACH LEVEL IS GOOD FOR (Marek 12-25, the 211th: *"both skills and attributes should show description that clearly says also what each levels are good for (so that people
 * for example do not dump S only to find out they cannot use guns like that)"*). The texts are {@code data/guide.json}, written by Lore's `_tools/fallout_guide.py` from the
 * plugin's own numbers (GuideTest holds them to it); the wiki's page comes from the same rows. Shown on the sheet, at creation and in the + and − buttons' own words.
 */
final class Guide {
    private Guide() {}

    static final class Line { int at; String en = "", cs = ""; boolean work, perk; }

    static final class Weapons { String en = "", cs = ""; }

    static final class Row { String name = "", cs_name = "", kind = "", en = "", cs = ""; Map<String, Integer> skills; Weapons weapons, passive; List<Line> levels = new ArrayList<>(); }

    private static final class File { List<Row> rows = new ArrayList<>(); }

    static final Map<String, Row> ROWS = new LinkedHashMap<>();

    static {
        try (var in = Guide.class.getResourceAsStream("/data/guide.json")) {
            for (Row r : new Gson().fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), File.class).rows) ROWS.put(r.name, r);
        } catch (Exception e) { throw new IllegalStateException("data/guide.json: " + e.getMessage(), e); }
    }

    static boolean has(String name) { return ROWS.containsKey(name); }

    /** An attribute's own line at a level (1 to 10, the nearest beyond). */
    static String at(String attribute, int level) {
        Row r = ROWS.get(attribute);
        if (r == null || r.levels.isEmpty()) return "";
        return r.levels.get(Math.max(1, Math.min(r.levels.size(), level)) - 1).en;
    }

    /** The skill's next thing over a value, "" past the last. */
    static String next(String skill, double value) {
        Row r = ROWS.get(skill);
        if (r != null) for (Line l : r.levels) if (l.at > value && !l.work) return l.at + ": " + l.en;
        return "";
    }

    /** The passive and the weapons, for a list's row (the 214th: *"I do not see passive bonuses mentioned in the list and the weapons they affect"*). */
    static String still(Row r) { return r == null ? "" : (r.passive == null ? "" : "\nall the time: " + r.passive.en) + (r.weapons == null ? "" : "\nweapons: " + r.weapons.en); }

    /** What an attribute adds to the skills a point: "Sneak 3, Guns 2". */
    static String feeds(Row r) {
        List<String> l = new ArrayList<>();
        if (r.skills != null) r.skills.forEach((k, v) -> l.add(k + " +" + v));
        return String.join(", ", l);
    }

    /** One row as lines: what it is, then each level, the ones he has in green, the next in white, the rest grey. */
    static List<Component> text(Row r, double value) {
        List<Component> l = new ArrayList<>();
        l.add(Component.text(r.en, NamedTextColor.WHITE));
        if (r.skills != null) l.add(Component.text("Each point also starts higher: " + feeds(r) + ".", NamedTextColor.GRAY));
        if (r.passive != null) l.add(Component.text("All the time: " + r.passive.en + ".", NamedTextColor.GREEN));   // the 214th
        if (r.weapons != null) l.add(Component.text("Weapon skills it is a part of: " + r.weapons.en + ".", NamedTextColor.GRAY));
        boolean attribute = r.kind.equals("attribute"), told = false;
        for (Line x : r.levels) {
            boolean mine = attribute ? x.at == Math.round(value) : x.at <= value;
            boolean next = !mine && !told && x.at > value;
            if (next && !attribute) told = true;
            l.add(Component.text((mine && attribute ? "» " : "") + (attribute || x.at > 0 ? x.at + ": " : "from the start: ") + x.en, mine ? NamedTextColor.GREEN : next && !attribute ? NamedTextColor.YELLOW : NamedTextColor.GRAY));
        }
        return l;
    }

    /** The two lists: the seven attributes, the skills; a click opens its page. */
    static void menu(Player p, Character c, String kind, Consumer<Player> back) {
        List<Ui.Btn> b = new ArrayList<>();
        for (Row r : ROWS.values()) {
            if (!r.kind.equals(kind)) continue;
            double v = value(c, r);
            b.add(Menus.btn(r.name + " " + Math.round(v), r.en + still(r), x -> page(x, c, r, back)));
        }
        Menus.menu(p, kind.equals("attribute") ? "What the attributes do" : "What the skills do", List.of(Component.text(kind.equals("attribute")
                ? "A click shows every level from 1 to 10. They never grow with your level: only a therapy, an implant or a perk raises one."
                : "A click shows what each level opens. A new character is good at 35 to 50, a specialist has 55 to 75; the most is 300. Under a need most things may still be tried, as a roll at your skill ÷ the need.",
                NamedTextColor.GRAY)), b, back);
    }

    private static double value(Character c, Row r) {
        if (c == null) return 0;
        if (r.kind.equals("attribute")) { for (int i = 0; i < 7; i++) if (Rules.SPECIAL[i].equals(r.name)) return c.attr(i, true); return 0; }
        return c.skill(r.name);
    }

    static void page(Player p, Character c, Row r, Consumer<Player> back) {
        double v = value(c, r);
        Menus.menu(p, r.name + (c == null ? "" : ": yours " + Math.round(v)), text(r, v), new ArrayList<>(), x -> menu(x, c, r.kind, back));
    }

    /** The two buttons (the sheet, the creation). */
    static Ui.Btn button(Character c, String kind, Consumer<Player> back) {
        return Menus.btn(kind.equals("attribute") ? "What does each attribute do?" : "What does each skill do?", "every level and what it is good for", x -> menu(x, c, kind, back));
    }
}
