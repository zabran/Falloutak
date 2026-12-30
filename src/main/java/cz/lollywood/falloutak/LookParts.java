package cz.lollywood.falloutak;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import cz.lollywood.falloutak.Figure.Part;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * WHAT OF A FIGURE STANDS OUT FROM HIM (277; the 258th, Marek 12-30: *"3D models - yes, make it 3D. Players play in first person, so this is not issue, they only need to see it right in the character creation menu."*): the brims and crowns of his hats, a bun,
 * ponytails, twintails: small models in his colour ({@code data/lookparts.json}, painted by {@code tools/paint_looks.py}) that hang on him as a gene's horns do ({@link GeneLooks}) and stand in the menus' picture ({@link FigureView}).
 * Under a hat or a helmet the hair is tied lower; in a hood or a headscarf there is none of it to see; bark leaves neither hair nor hat; a helmet he wears takes the hat's place. Pure Java.
 */
final class LookParts {
    private LookParts() {}

    /** Whose it is, where it hangs (head: turns with it; hang: hangs down from its knot), its pivot in the man's pixels, how much lower under a hat. */
    record Row(String model, Part part, String kind, String where, double y, double z, double low) {}

    /** One model on him: its name in the pack, the colour laid on it (null = its own), where, its pivot, how much lower than drawn. */
    record Hung(String model, Integer colour, String where, double y, double z, double low) {}

    static final List<Row> ROWS = new ArrayList<>();
    /** On the head, and the crown stays free. */
    static final Set<String> OPEN = Set.of("nothing", "hair band with a bow", "goggles");
    /** The hair is inside. */
    static final Set<String> SWALLOWS = Set.of("hood", "headscarf");

    static {
        try (var in = new InputStreamReader(Objects.requireNonNull(LookParts.class.getResourceAsStream("/data/lookparts.json")), StandardCharsets.UTF_8)) {
            for (JsonElement e : JsonParser.parseReader(in).getAsJsonArray()) {
                JsonObject o = e.getAsJsonObject();
                ROWS.add(new Row(o.get("model").getAsString(), Part.valueOf(o.get("part").getAsString()), o.get("kind").getAsString(), o.get("where").getAsString(), o.get("y").getAsDouble(), o.get("z").getAsDouble(), o.get("low").getAsDouble()));
            }
        } catch (Exception e) { throw new IllegalStateException("data/lookparts.json: " + e.getMessage(), e); }
    }

    /** The models are painted in greys a little under white ({@code paint_looks.C}), so that a light can lie on them: the colour is that much stronger. */
    static int tint(int argb) { return SkinPaint.times(argb, 255 / 218.0) & 0xFFFFFF; }

    /** What stands out of this figure with these genes; {@code helmet}: he wears a real one. */
    static List<Hung> of(Figure f, GeneLooks.Shown s, boolean helmet) {
        List<Hung> l = new ArrayList<>();
        if (f == null || s.under().stream().anyMatch(SkinPaint.ALL::contains)) return l;
        String hat = f.kind(Part.HEAD);
        boolean covered = helmet || !OPEN.contains(hat);
        for (Row r : ROWS) {
            if (!r.kind().equals(f.kind(r.part()))) continue;
            if (r.part() == Part.HEAD ? helmet : SWALLOWS.contains(hat) || helmet && r.where().equals("head")) continue;      // no bun under a helmet
            l.add(new Hung("look/" + r.model(), tint(f.colour(r.part())), r.where(), r.y(), r.z(), covered ? r.low() : 0));
        }
        return l;
    }

    /** All that hangs on him: his genes' parts, then his own. */
    static List<Hung> all(Figure f, GeneLooks.Shown s, boolean helmet) {
        List<Hung> l = new ArrayList<>();
        for (String p : s.parts()) { String w = GeneLooks.WHERE.getOrDefault(p, "head"); l.add(new Hung("gene/" + p, null, w, w.equals("tail") ? 12 : 24, 0, 0)); }
        l.addAll(of(f, s, helmet));
        return l;
    }
}
