package cz.lollywood.falloutak;

import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;

import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.UUID;

/**
 * WHAT A CHARACTER LOOKS LIKE, MADE IN THE GAME (276; the 255th, Marek 12-30: *"We will make all the skin parts a part of the system. The players will get to create their character's look during character creation (with the same look as last time
 * saved when creating every new character afterwards) using our system ... limited selection for clothes, hair, hat etc. types (i.e. sizes, colors do not matter and could be selectable from wide variety)"*; the 256th: *"this solution works. Please,
 * lets try it"*). So we know where his body is and where his clothes: {@link SkinPaint} lays the body on the skin's lower layer and the clothes, the hair and the hat on the upper, and a gene paints the body alone.
 * A skin of his own does not say which of its pixels are he and which his coat, so in the game nobody wears one (the 256th: *"I think I would rather restrict them and force them to create extra character in Fallout editor"*); its colours are where
 * the first figure begins ({@link #from}), and it comes back on leaving the game ({@link GeneSkins}). Pure Java; the kinds and the palettes mine.
 */
final class Figure {
    /** A part one chooses: its kinds, the plainest first; whether it has a colour of its own. */
    enum Part {
        HAIR("Hair", true, "short", "bald", "shaved", "side parting", "fringe", "long", "tied back", "bob", "curls", "mohawk"),
        BEARD("Beard", false, "none", "stubble", "moustache", "chin beard", "full beard"),
        HEAD("On the head", true, "nothing", "knitted cap", "peaked cap", "wide hat", "headscarf", "hood", "bandana", "goggles", "rag over the mouth"),
        TOP("Top", true, "shirt", "checked shirt", "jumper", "hooded jumper", "work jacket", "leather jacket", "camouflage jacket", "patched rags", "T-shirt", "undershirt"),
        OVER("Over it", true, "nothing", "long coat", "waistcoat", "poncho", "road vest", "scarf"),
        LEGS("Trousers", true, "trousers", "pocket trousers", "torn trousers", "camouflage trousers", "waders", "shorts", "skirt"),
        FEET("Shoes", true, "boots", "high boots", "shoes", "wrapped rags"),
        HANDS("Hands", true, "bare", "gloves", "fingerless gloves");

        final String title;
        final boolean coloured;
        final List<String> kinds;
        Part(String title, boolean coloured, String... kinds) { this.title = title; this.coloured = coloured; this.kinds = List.of(kinds); }
        boolean none(String kind) { return List.of("bald", "none", "nothing", "bare").contains(kind); }
    }

    /** Human skin, from pale to dark; everything else has any colour. */
    static final Map<String, String> TONES = named("porcelain F2D6C4, pale E8C4A8, rosy E0A890, fair D9A982, beige CF9F78, olive B98F62, tan B9825A, bronze A06B42, brown 8D5A3B, dark brown 6B4228, ebony 4A2D1E, ashen B8A89A");
    static final Map<String, String> COLOURS = named("black 1E1E22, charcoal 3A3A40, grey 77777A, silver B4B4B4, white E6E4DC, cream D8C8A0, blonde C8A868, straw B89A5A, sand A8905E, khaki 7E7450, olive 56683E, forest 2E4A2A, moss 6E8A3A, mint 7FBFA0, "
            + "teal 2A6A6A, sky 6FA0C8, blue 3A5A8A, navy 22304E, violet 5A3E78, plum 5A2E4A, pink C87A90, red 8E1C1C, brick A8502A, orange C8741E, yellow D0A828, ginger 8A3A1E, chestnut 5A3A1E, brown 6E4E2E, dark brown 3A2818, "
            + "leather 7A5230, rust 7A3E1E, wine 5A1A22");

    private static Map<String, String> named(String s) {
        Map<String, String> m = new java.util.LinkedHashMap<>();
        for (String x : s.split(", ")) m.put(x.substring(0, x.lastIndexOf(' ')), x.substring(x.lastIndexOf(' ') + 1));
        return m;
    }

    Map<Part, String> kind = new EnumMap<>(Part.class), colour = new EnumMap<>(Part.class);
    String tone = "D9A982", eyes = "3A5A8A";
    /** Arms three wide. */
    boolean narrow;
    /** Chosen by the player; false: put together for him, until he chooses. */
    boolean made;

    String kind(Part p) { String k = kind == null ? null : kind.get(p); return k == null || !p.kinds.contains(k) ? p.kinds.getFirst() : k; }

    int colour(Part p) { return rgb(colour == null ? null : colour.get(p == Part.BEARD ? Part.HAIR : p), 0xFF5A3A1E); }

    static int rgb(String hex, int other) { try { return 0xFF << 24 | Integer.parseInt(hex, 16); } catch (Exception e) { return other; } }

    static String hex(int argb) { return String.format("%06X", argb & 0xFFFFFF); }

    /** What somebody calls this colour: the nearest of the palette. */
    static String name(Map<String, String> palette, String hex) {
        double[] a = SkinPaint.lab(rgb(hex, 0));
        return palette.entrySet().stream().min(java.util.Comparator.comparingDouble(e -> SkinPaint.far(a, SkinPaint.lab(rgb(e.getValue(), 0))))).orElseThrow().getKey();
    }

    Figure set(Part p, String k, String hex) { if (k != null) kind.put(p, k); if (hex != null) colour.put(p, hex); return this; }

    Figure copy() {
        Figure f = new Figure();
        for (Part p : Part.values()) { f.kind.put(p, kind(p)); if (p.coloured) f.colour.put(p, hex(colour(p))); }
        f.tone = tone; f.eyes = eyes; f.narrow = narrow; f.made = made;
        return f;
    }

    /** One part in words: "short, brown". */
    String text(Part p) { return kind(p) + (p.coloured && !p.none(kind(p)) ? ", " + name(COLOURS, hex(colour(p))) : ""); }

    /** What anybody sees of him, in words. */
    String text() {
        StringBuilder s = new StringBuilder(name(TONES, tone) + " skin, " + name(COLOURS, eyes) + " eyes");
        for (Part p : Part.values()) if (!p.none(kind(p))) s.append("; ").append(text(p)).append(p == Part.HAIR ? " hair" : "");
        return s.toString();
    }

    /** The picture's own name: the same figure, the same picture (it is signed once). */
    String code() {
        StringBuilder s = new StringBuilder(SkinPaint.VERSION + tone + eyes + narrow);
        for (Part p : Part.values()) s.append('|').append(kind(p)).append(p.coloured && !p.none(kind(p)) || p == Part.HAIR ? hex(colour(p)) : "");
        try { return "f" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(s.toString().getBytes(StandardCharsets.UTF_8))).substring(0, 16); } catch (Exception e) { throw new IllegalStateException(e); }
    }

    // ------------------------------------------------------------------ where a figure begins
    private static <T> T any(Random r, List<T> l) { return l.get(r.nextInt(l.size())); }

    /** Anybody, in the wasteland's colours. */
    static Figure random(Random r) {
        Figure f = new Figure();
        List<String> all = List.copyOf(COLOURS.values()), hair = pick("black", "dark brown", "chestnut", "brown", "blonde", "straw", "ginger", "grey"), cloth = pick("charcoal", "grey", "khaki", "olive", "sand", "navy", "blue", "brick", "brown", "rust", "wine", "forest", "cream");
        for (Part p : Part.values()) {
            f.kind.put(p, r.nextInt(3) == 0 && p.none(p.kinds.getFirst()) ? p.kinds.getFirst() : any(r, p.kinds));
            if (p.coloured) f.colour.put(p, any(r, p == Part.HAIR ? hair : r.nextInt(8) == 0 ? all : cloth));
        }
        f.tone = any(r, List.copyOf(TONES.values()));
        f.eyes = any(r, pick("blue", "forest", "brown", "dark brown", "grey", "teal"));
        f.narrow = r.nextBoolean();
        return f;
    }

    private static List<String> pick(String... names) { return Arrays.stream(names).map(COLOURS::get).toList(); }

    /** Plain clothes, somebody's own by his name: for who has no picture of his own to begin with. */
    static Figure plain(String name) {
        Figure f = random(new Random(name.hashCode()));
        f.kind.put(Part.HAIR, "short"); f.kind.put(Part.HEAD, "nothing"); f.kind.put(Part.TOP, "shirt"); f.kind.put(Part.OVER, "nothing"); f.kind.put(Part.LEGS, "trousers"); f.kind.put(Part.FEET, "boots"); f.kind.put(Part.HANDS, "bare");
        f.kind.put(Part.BEARD, "none");
        return f;
    }

    /** The first figure of who comes with a skin of his own: its colours, plain clothes; null = it is no skin picture. */
    static Figure from(BufferedImage own, boolean narrow) {
        BufferedImage s = SkinPaint.whole(own);
        if (s == null) return null;
        Figure f = new Figure();
        f.narrow = narrow;
        double[] t = SkinPaint.tone(s, narrow);
        if (t != null) f.tone = TONES.values().stream().min(java.util.Comparator.comparingDouble(h -> SkinPaint.far(t, SkinPaint.lab(rgb(h, 0))))).orElse(f.tone);
        double[] skin = SkinPaint.lab(rgb(f.tone, 0));
        String crown = SkinPaint.most(s, SkinPaint.Limb.HEAD, 0, 0, 8), nape = SkinPaint.most(s, SkinPaint.Limb.HEAD, 5, 5, 8);
        boolean bald = crown == null || SkinPaint.far(SkinPaint.lab(rgb(crown, 0)), skin) < 12;
        f.set(Part.HAIR, bald ? "shaved" : nape != null && SkinPaint.far(SkinPaint.lab(rgb(nape, 0)), SkinPaint.lab(rgb(crown, 0))) < 14 ? "long" : "short", bald ? "3A2818" : crown);
        for (Object[] o : new Object[][]{{Part.TOP, SkinPaint.Limb.BODY, 2, 11, "56683E"}, {Part.LEGS, SkinPaint.Limb.RLEG, 0, 8, "3A3A40"}, {Part.FEET, SkinPaint.Limb.RLEG, 10, 12, "3A2818"}}) {
            String c = SkinPaint.most(s, (SkinPaint.Limb) o[1], 3, (int) o[2], (int) o[3]);
            f.set((Part) o[0], null, c == null ? (String) o[4] : c);
        }
        for (Part p : Part.values()) if (p.coloured) f.colour.putIfAbsent(p, "6E4E2E");
        return f;
    }

    // ------------------------------------------------------------------ the last one he made
    static final String FILE = "figures.json";
    private static Map<String, Figure> last = new TreeMap<>();
    private static Path file;

    static void load(Path folder) {
        file = folder.resolve(FILE);
        last = new TreeMap<>();
        try {
            if (Files.exists(file)) last.putAll(new com.google.gson.Gson().fromJson(Files.readString(file), new TypeToken<TreeMap<String, Figure>>() {}.getType()));
        } catch (Exception e) { Menus.tellGm(FILE + " cannot be read: " + e.getMessage()); }
    }

    /** *"with the same look as last time saved when creating every new character afterwards"*; null = he has made none yet. */
    static Figure last(UUID id) { Figure f = last.get(id.toString()); return f == null ? null : f.copy(); }

    static void keep(UUID id, Figure f) {
        last.put(id.toString(), f.copy());
        if (file == null) return;
        try { Files.createDirectories(file.getParent()); Files.writeString(file, new GsonBuilder().setPrettyPrinting().create().toJson(last)); } catch (Exception e) { Menus.tellGm(FILE + " not written: " + e.getMessage()); }
    }
}
