package cz.lollywood.falloutak;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The Curse of Strahd point shop's options in the game (TODO 97, 100, 52; `GM.md` §1-§8). Marek 12-11 (RULED): *"we will add these
 * starting perks as starting parks and we will give it to the players directly based on what they select"* · 12-12: *"The plugin side
 * of the shop - please continue with that."*
 *
 * <p>The GM grants an option ({@code /cos grant <player> <id> [bound]}, the ids of the quiz app's catalogue). THE OPTIONS ARE THE GM'S:
 * they live only in the server's private {@code cos.json} (beside {@code quests.json}, written by LollyWood-Lore
 * `_tools/cos_plugin_json.py`), never in the jar or this public repository; the tests use made-up options. Before the character is created a grant WAITS: the creation form offers its free tags
 * on top of the three, its attribute points in the pool, its unlocked templates and Occultism, and the finished form applies the rest.
 * After creation it applies at once. What it applies: the free tags (never counted in the three), a perk without its gate and outside
 * the level's perks, attribute and skill numbers as a permanent effect "CoS: name", unlocks, the free attribute point (after creation
 * the GM names the attribute; never above 10 points), +5 skill points, a gene for good, a gene set (an adult's 15 years), and on the
 * sheet a line "CoS: name" with what the GM runs. A purchase is final for the player; only the GM undoes it ({@code /cos revoke}).
 */
final class Cos {
    private Cos() {}

    record Option(String id, String name, String kind, Integer price, List<String> owners, boolean repeat, List<String> tags, String perk,
                  int[] mods, Map<String, Double> other, List<String> unlocks, List<String> groupUnlocks, int attrPoints, int skillPoints,
                  String gene, String set, String template, String groupTemplate, List<String> items, String gm) {
        boolean hasNumbers() {
            for (int m : mods) if (m != 0) return true;
            return !other.isEmpty();
        }
    }

    static final Map<String, Option> OPTIONS = new LinkedHashMap<>();

    /** Reads the server's private cos.json (the plugin's data folder); returns the log line. */
    static String load(java.nio.file.Path dataFolder) {
        java.nio.file.Path f = dataFolder.resolve("cos.json");
        OPTIONS.clear();
        if (!java.nio.file.Files.exists(f)) return "no cos.json: the CoS shop's grants are off (/cos)";
        try (var in = java.nio.file.Files.newInputStream(f)) {
            OPTIONS.putAll(read(in));
            return "CoS shop: " + OPTIONS.size() + " options (the private cos.json)";
        } catch (Exception ex) {
            return "cos.json unreadable: " + ex.getMessage();
        }
    }

    private static List<String> strs(JsonObject o, String k) {
        List<String> l = new ArrayList<>();
        if (o.has(k) && o.get(k).isJsonArray()) for (JsonElement e : o.getAsJsonArray(k)) l.add(e.getAsString());
        return l;
    }

    private static String str(JsonObject o, String k) { return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : ""; }

    static Map<String, Option> read(InputStream in) {
        Map<String, Option> m = new LinkedHashMap<>();
        try {
            JsonArray rows = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("rows");
            for (JsonElement e : rows) {
                JsonObject o = e.getAsJsonObject();
                int[] mods = new int[7];
                if (o.has("mods"))
                    for (var x : o.getAsJsonObject("mods").entrySet()) mods[java.util.Arrays.asList(Data.ATTR_KEYS).indexOf(x.getKey())] = x.getValue().getAsInt();
                Map<String, Double> other = new LinkedHashMap<>();
                if (o.has("other")) for (var x : o.getAsJsonObject("other").entrySet()) other.put(x.getKey(), x.getValue().getAsDouble());
                m.put(str(o, "id"), new Option(str(o, "id"), str(o, "name"), str(o, "kind"), o.has("price") && !o.get("price").isJsonNull() ? o.get("price").getAsInt() : null,
                        strs(o, "owners"), o.has("repeat") && o.get("repeat").getAsBoolean(), strs(o, "tags"), str(o, "perk"), mods, other,
                        strs(o, "unlocks"), strs(o, "group_unlocks"), o.has("attr_points") ? o.get("attr_points").getAsInt() : 0,
                        o.has("skill_points") ? o.get("skill_points").getAsInt() : 0, str(o, "gene"), str(o, "set"), str(o, "template"),
                        str(o, "group_template"), strs(o, "items"), str(o, "gm")));
            }
        } catch (Exception ex) {
            throw new IllegalStateException("cos.json: " + ex.getMessage(), ex);
        }
        return m;
    }

    static String idOf(String entry) { int i = entry.indexOf(':'); return i < 0 ? entry : entry.substring(0, i); }

    static String boundOf(String entry) { int i = entry.indexOf(':'); return i < 0 ? "" : entry.substring(i + 1); }

    /** A finished character (null = a save from before the shop's grants: a finished one). */
    static boolean created(Character c) { return c.created == null || c.created; }

    /** The free tags his grants give (on top of the three). */
    static List<String> freeTags(Character c) {
        List<String> l = new ArrayList<>();
        for (String e : c.cos) { Option o = OPTIONS.get(idOf(e)); if (o != null) for (String t : o.tags()) if (!l.contains(t)) l.add(t); }
        return l;
    }

    /** The attribute points his grants add to the creation pool. */
    static int attrPoints(Character c) {
        int n = 0;
        for (String e : c.cos) { Option o = OPTIONS.get(idOf(e)); if (o != null) n += o.attrPoints(); }
        return n;
    }

    /** A new character's form takes the player's grants (a point once placed on an attribute is a free point again). */
    static void carry(Character from, Character draft) {
        for (String e : from.cos) { Option o = OPTIONS.get(idOf(e)); draft.cos.add(o != null && o.attrPoints() > 0 ? idOf(e) : e); }
        draft.created = false;
    }

    /** What a grant opens before the form (premium templates, Occultism, Fast Shot), so the creation form offers it. */
    private static void opens(Character c, Option o) {
        for (String u : o.unlocks()) if (!c.unlocked.contains(u)) c.unlocked.add(u);
        if (!o.template().isEmpty() && !c.unlocked.contains(o.template())) c.unlocked.add(o.template());
    }

    /**
     * The GM grants an option ({@code bound}: the attribute for a point given after creation, else ""). Returns what happened, "!" when
     * refused.
     */
    static String grant(Character c, String id, String bound) {
        Option o = OPTIONS.get(id);
        if (o == null) return "! no CoS option " + id + " (/cos options)";
        if (!o.repeat() && c.cos.stream().anyMatch(e -> idOf(e).equals(id))) return "! " + o.name() + " is granted already";
        String b = bound == null ? "" : bound.trim();
        if (o.attrPoints() > 0 && created(c)) {
            int i = attrIndex(b);
            if (i < 0) return "! name the attribute for the point (the character exists): /cos grant <player> " + id + " <Strength|...|Luck>";
            if (c.base[i] >= 10) return "! " + Rules.SPECIAL[i] + " has 10 points: never above the usual limit";
            b = Rules.SPECIAL[i];
        }
        String entry = b.isEmpty() ? id : id + ":" + b;
        c.cos.add(entry);
        opens(c, o);
        if (!created(c)) return o.name() + " granted: the creation form offers it" + (o.tags().isEmpty() ? "" : " (a free tag: " + String.join(", ", o.tags()) + ")")
                + (o.attrPoints() > 0 ? " (+" + o.attrPoints() + " attribute point)" : "") + "; the rest when the form is finished.";
        return apply(c, entry);
    }

    static int attrIndex(String s) {
        for (int i = 0; i < 7; i++)
            if (Rules.SPECIAL[i].equalsIgnoreCase(s) || Rules.SPECIAL[i].substring(0, 1).equalsIgnoreCase(s)) return i;
        return -1;
    }

    /** Applies every grant not yet applied (the creation form's end). */
    static String applyPending(Character c) {
        StringBuilder sb = new StringBuilder();
        for (String e : new ArrayList<>(c.cos)) if (!c.cosApplied.contains(e)) sb.append(apply(c, e)).append(' ');
        c.created = true;
        return sb.toString().trim();
    }

    /** Applies one grant to the body (after creation at once, before it at the form's end). */
    static String apply(Character c, String entry) {
        Option o = OPTIONS.get(idOf(entry));
        if (o == null || c.cosApplied.contains(entry)) return "";
        List<String> did = new ArrayList<>(), mine = new ArrayList<>();
        boolean atForm = !created(c);   // the form gave the free tags on top of the three: they are the grant's
        for (String t : o.tags()) if (c.tags.add(t) || atForm) { mine.add(t); did.add("a free " + t + " tag"); }
        if (!mine.isEmpty()) c.cosTags.put(entry, mine);
        if (!o.perk().isEmpty()) {
            Data.Perk p = Data.PERKS.get(o.perk());
            if (p != null && !c.hasPerk(p.name())) {
                c.perks.add(new Character.Feat(p.name(), "CoS: " + o.name(), p.effect()));   // outside the level's perks (levelPerks)
                if (p.hasNumbers())
                    c.effects.add(new Character.Effect(p.name(), "perk", "perk:" + p.name(), true, p.mods().clone(), new LinkedHashMap<>(p.other()), 0, null, 100));
                did.add("the perk " + p.name());
            }
        }
        if (o.hasNumbers()) {
            c.effects.add(new Character.Effect("CoS: " + o.name(), "cos", "cos:" + entry, true, o.mods().clone(), new LinkedHashMap<>(o.other()), 0, null, 100));
            did.add(numbers(o));
        }
        opens(c, o);
        if (o.attrPoints() > 0) {
            int i = attrIndex(boundOf(entry));
            if (i >= 0 && c.base[i] < 10) { c.base[i] += o.attrPoints(); did.add("+" + o.attrPoints() + " " + Rules.SPECIAL[i]); }
            else did.add("+" + o.attrPoints() + " attribute point in the creation");   // placed in the form
        }
        if (o.skillPoints() > 0) { c.unspentSkillPoints += o.skillPoints(); did.add("+" + o.skillPoints() + " skill points to spend"); }
        if (!o.gene().isEmpty()) {
            Data.Gene g = Data.gene(o.gene());
            if (g != null) did.add(c.giveTherapy(g, 1000, 1.5, true, false, new java.util.Random(0)).replaceFirst("^! ", "not given: "));
        }
        if (!o.set().isEmpty()) {
            Data.GeneSet s = Data.SETS.get(o.set());
            if (s != null) did.add(c.giveSet(s, 1000, 1.5, false, false, new java.util.Random(0)).replaceFirst("^! ", "not given: "));
        }
        String gm = o.gm() + (o.items().isEmpty() ? "" : (o.gm().isEmpty() ? "" : "; ") + "the GM hands over: " + String.join(", ", o.items()));
        c.perks.add(new Character.Feat("CoS: " + o.name(), "CoS shop" + (o.price() == null ? "" : " (" + o.price() + " points)"),
                (did.isEmpty() ? "" : String.join(", ", did)) + (gm.isEmpty() ? "" : (did.isEmpty() ? "" : "; ") + "the GM: " + gm)));
        c.cosApplied.add(entry);
        return o.name() + ": " + (did.isEmpty() ? "on the sheet" : String.join(", ", did)) + (gm.isEmpty() ? "" : " · the GM: " + gm) + ".";
    }

    static String numbers(Option o) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 7; i++) if (o.mods()[i] != 0) sb.append(sb.isEmpty() ? "" : ", ").append(o.mods()[i] > 0 ? "+" : "").append(o.mods()[i]).append(" ").append(Rules.SPECIAL[i]);
        for (var e : o.other().entrySet())
            sb.append(sb.isEmpty() ? "" : ", ").append(e.getValue() > 0 ? "+" : "").append(Txt.f(e.getValue())).append(" ")
                    .append(e.getKey().replace("skill:", "").replace("poison_res", "poison resistance %").replace("dt", "DT"));
        return sb.toString();
    }

    /** The GM undoes a grant: its effect, its sheet lines, its tags and unlocks (unless another grant gives them), its numbers. */
    static String revoke(Character c, String id) {
        Option o = OPTIONS.get(id);
        if (o == null) return "! no CoS option " + id;
        List<String> gone = new ArrayList<>();
        for (String e : new ArrayList<>(c.cos)) if (idOf(e).equals(id)) gone.add(e);
        if (gone.isEmpty()) return "! " + o.name() + " was not granted";
        StringBuilder sb = new StringBuilder(o.name() + " taken back");
        for (String e : gone) {
            boolean was = c.cosApplied.remove(e);
            c.cos.remove(e);
            c.effects.removeIf(x -> ("cos:" + e).equals(x.slot()));
            c.perks.removeIf(f -> f.name().equals("CoS: " + o.name()) || f.gate().equals("CoS: " + o.name()));
            if (!o.perk().isEmpty() && c.perks.stream().noneMatch(f -> f.name().equals(o.perk())))
                c.effects.removeIf(x -> ("perk:" + o.perk()).equals(x.slot()));
            if (was && o.attrPoints() > 0) { int i = attrIndex(boundOf(e)); if (i >= 0) c.base[i] -= o.attrPoints(); }
            if (was && o.skillPoints() > 0) {
                int back = Math.min(c.unspentSkillPoints, o.skillPoints());
                c.unspentSkillPoints -= back;
                if (back < o.skillPoints()) sb.append(" (").append(o.skillPoints() - back).append(" skill points spent already: the GM's)");
            }
            if (was && (!o.gene().isEmpty() || !o.set().isEmpty())) sb.append(" (the therapy stays: the GM ends it)");
        }
        List<String> still = new ArrayList<>(), open = new ArrayList<>(), added = new ArrayList<>();
        for (String e : gone) { List<String> l = c.cosTags.remove(e); if (l != null) added.addAll(l); }
        for (String e : c.cos) {
            Option x = OPTIONS.get(idOf(e));
            if (x != null) { still.addAll(x.tags()); open.addAll(x.unlocks()); if (!x.template().isEmpty()) open.add(x.template()); }
        }
        for (String t : added) if (!still.contains(t)) c.tags.remove(t);
        for (String u : o.unlocks()) if (!open.contains(u)) c.unlocked.remove(u);
        if (!o.template().isEmpty() && !open.contains(o.template())) c.unlocked.remove(o.template());
        return sb.append('.').toString();
    }

    // ------------------------------------------------------------------ /cos (the GM)
    static String command(FalloutakPlugin pl, CommandSender s, String[] a) {
        if (!s.hasPermission("falloutak.gm")) return "Only the GM grants the CoS shop's options (falloutak.gm).";
        String sub = a.length > 0 ? a[0].toLowerCase(Locale.ROOT) : "help";
        switch (sub) {
            case "options" -> {
                String f = a.length > 1 ? String.join(" ", java.util.Arrays.copyOfRange(a, 1, a.length)).toLowerCase(Locale.ROOT) : "";
                StringBuilder sb = new StringBuilder();
                for (Option o : OPTIONS.values())
                    if (f.isEmpty() || o.id().contains(f) || o.name().toLowerCase(Locale.ROOT).contains(f) || String.join(",", o.owners()).toLowerCase(Locale.ROOT).contains(f))
                        sb.append(o.id()).append(" (").append(o.price() == null ? "?" : o.price()).append(") ");
                return sb.isEmpty() ? "No option matches." : sb.toString().trim();
            }
            case "grant", "revoke", "list" -> {
                if (a.length < 2) return "/cos grant <player> <id> [attribute] · revoke <player> <id> · list <player> · options [filter]";
                Player who = Bukkit.getPlayerExact(a[1]);
                if (who == null) return a[1] + " is not online.";
                Character c = pl.character(who);
                if (sub.equals("list"))
                    return who.getName() + (created(c) ? "" : " (not created yet)") + ": " + (c.cos.isEmpty() ? "no CoS options" : String.join(", ", c.cos.stream().map(e ->
                            (OPTIONS.containsKey(idOf(e)) ? OPTIONS.get(idOf(e)).name() : e) + (boundOf(e).isEmpty() ? "" : " (" + boundOf(e) + ")")
                                    + (created(c) && !c.cosApplied.contains(e) ? " [waiting]" : "")).toList()));
                if (a.length < 3) return "/cos " + sub + " <player> <id>";
                String id = a[2];
                String r = sub.equals("grant") ? grant(c, id, a.length > 3 ? a[3] : "") : revoke(c, id);
                Option o = OPTIONS.get(id);
                if (o != null && !r.startsWith("!") && (!o.groupUnlocks().isEmpty() || !o.groupTemplate().isEmpty())) {
                    Population.Group g = pl.roster.pop.group(c.group);
                    if (g == null) r += " · his group is not set (/group join): the group's unlock waits for the GM";
                    else {
                        List<String> u = new ArrayList<>(o.groupUnlocks());
                        if (!o.groupTemplate().isEmpty()) u.add(o.groupTemplate());
                        for (String x : u) {
                            if (sub.equals("grant") && !g.unlocked.contains(x)) g.unlocked.add(x);
                            if (sub.equals("revoke")) g.unlocked.remove(x);
                        }
                        pl.roster.save();
                        r += " · " + g.name + (sub.equals("grant") ? " may start with " : " no longer starts with ") + String.join(", ", u);
                    }
                }
                pl.save(who.getUniqueId());
                return r;
            }
            default -> {
                return "/cos grant <player> <id> [attribute] · revoke <player> <id> · list <player> · options [filter]: the CoS shop's options (GM.md §1-§8)";
            }
        }
    }
}
