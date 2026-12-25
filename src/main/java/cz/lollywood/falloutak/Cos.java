package cz.lollywood.falloutak;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;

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
 *
 * <p>EACH PLAYER'S LIST (Marek 12-12, RULED: *"give it to each player automatically during the first character creation creation. I will
 * give you each list in advance, but the player needs to see the totals during character creation and have access to all his
 * templates/genes."*): the server's private {@code cos-lists.json} beside cos.json, {@code {"players": {"<Minecraft name>": ["<id>", ...]}}}
 * (an id as often as it was bought), granted by itself when his FIRST character's form opens ({@link #toForm}); the form shows the
 * purchases and their points ({@link #summary}). A LATER character (the first one dead or replaced) takes none of them (Marek 12-12: *"no,
 * they should not, unless it is the open for everyone option. At most they can loot the body."*): only his group's unlocks reach its form.
 */
final class Cos {
    private Cos() {}

    record Option(String id, String name, String kind, Integer price, List<String> owners, boolean repeat, List<String> tags, String perk,
                  int[] mods, Map<String, Double> other, List<String> unlocks, List<String> groupUnlocks, int attrPoints, int skillPoints,
                  String gene, String set, String template, String groupTemplate, List<String> items, String gm, int[] stateMods,
                  Map<String, Double> stateOther, Rage rage) {
        boolean hasNumbers() {
            for (int m : mods) if (m != 0) return true;
            return !other.isEmpty();
        }

        /** A state the GM switches on and off ({@code /cos switch}): its numbers act only while it is on. */
        boolean hasState() {
            for (int m : stateMods) if (m != 0) return true;
            return !stateOther.isEmpty();
        }
    }

    /**
     * A rage the player starts in a fight (Berserk, RULED 12-12: *"1 AP, once an in-game hour, never in the crash, until no foe is in
     * sight or 10 rounds"*): its AP, its rounds at most, the hours between two, its numbers while it lasts, then the crash's for its hours.
     */
    record Rage(int ap, int rounds, double everyHours, int[] onMods, Map<String, Double> onOther, double crashHours, int[] crashMods,
                Map<String, Double> crashOther, double crashPain) {}

    static final Map<String, Option> OPTIONS = new LinkedHashMap<>();

    /**
     * TODO 98 (RULED 12-12, 15th: *"The CoS weapons as variants - yes, this is much more based in reality"*): the weapon an option hands
     * over is an existing public row ({@code base}, its numbers) under its own name, its effects on top, read from the private cos.json's
     * generic keys: to hit, a damage factor under the open night sky, unbreakable, never jams, AC while held, re-rolls a day of a critical
     * failure or of a miss, extra dice on a critical hit, a blade that turns cold near an anomaly; and (Marek 12-12, 16th: *"Left - I would
     * like these added to the plugin."*) damage x against the creatures' marks (TODO 107: {@code versus}), wounds that heal only by rest
     * ({@code rest_only}: *"about stimpacks and similar having no effect"*), a hit's bleeding ({@code bleed}, Blood a round), a muzzle blast
     * that clears smoke and gas in front of it ({@code clears_smoke}); its own accessory ({@link CosAcc}) fitted on it.
     */
    record CosWeapon(String base, String name, int toHit, double night, boolean unbreakable, boolean noJam, int ac, int fumbleRerolls,
                     int missRerolls, int critDice, int critSides, boolean cold, Map<String, Double> versus, boolean restOnly, int bleed,
                     boolean clearsSmoke, CosAcc accessory) {}

    /**
     * A CoS weapon's own accessory (TODO 98, RULED 12-12, 15th: *"some from an accessory of its own (detachable: the effect moves with
     * it)"*; 16th: *"The accessories do not need separate items if it is possible to add them to weapons in some other way in game."*):
     * fitted on the weapon when it is handed over, an accessory of {@link Accessories} under its own name (its slot, what it fits: a grip
     * fits a melee weapon), taken off and fitted to another weapon by {@code /sheet fit} as any; its to hit, its re-rolls of a miss a day
     * and its crit dice go with it. Its item when off: the look's material, never the look's design (it never pools as a plain one).
     */
    record CosAcc(String option, String name, String slot, String fits, String look, int toHit, int missRerolls, int critDice, int critSides) {}

    static final Map<String, CosWeapon> WEAPON_OF = new LinkedHashMap<>();
    /** TODO 106: the hidden quest an option starts at its handover (its key in the private quests.json), by the option's id. */
    static final Map<String, String> QUEST_OF = new LinkedHashMap<>();
    /** The CoS accessories by their names (as {@link Accessories#fitted} keeps them on a weapon). */
    static final Map<String, CosAcc> ACC_OF = new LinkedHashMap<>();
    static org.bukkit.NamespacedKey ACC_KEY;

    static CosWeapon weapon(JsonObject w) { return weapon(w, ""); }

    static CosWeapon weapon(JsonObject w, String option) {
        int[] dice = dice(w);
        Map<String, Double> versus = new LinkedHashMap<>();
        if (w.has("versus")) for (var e : w.getAsJsonObject("versus").entrySet()) versus.put(e.getKey(), e.getValue().getAsDouble());
        CosAcc acc = null;
        if (w.has("accessory")) {
            JsonObject a = w.getAsJsonObject("accessory");
            int[] ad = dice(a);
            acc = new CosAcc(option, str(a, "name"), str(a, "slot"), str(a, "fits"), str(a, "look"), a.has("to_hit") ? a.get("to_hit").getAsInt() : 0,
                    a.has("miss_rerolls") ? a.get("miss_rerolls").getAsInt() : 0, ad[0], ad[1]);
        }
        return new CosWeapon(str(w, "base"), str(w, "name"), w.has("to_hit") ? w.get("to_hit").getAsInt() : 0,
                w.has("night") ? w.get("night").getAsDouble() : 1, w.has("unbreakable") && w.get("unbreakable").getAsBoolean(),
                w.has("no_jam") && w.get("no_jam").getAsBoolean(), w.has("ac") ? w.get("ac").getAsInt() : 0,
                w.has("fumble_rerolls") ? w.get("fumble_rerolls").getAsInt() : 0, w.has("miss_rerolls") ? w.get("miss_rerolls").getAsInt() : 0,
                dice[0], dice[1], w.has("cold") && w.get("cold").getAsBoolean(), versus, w.has("rest_only") && w.get("rest_only").getAsBoolean(),
                w.has("bleed") ? w.get("bleed").getAsInt() : 0, w.has("clears_smoke") && w.get("clears_smoke").getAsBoolean(), acc);
    }

    private static int[] dice(JsonObject o) {
        String[] d = (o.has("crit_dice") ? o.get("crit_dice").getAsString() : "0d0").split("d");
        return new int[] {Integer.parseInt(d[0]), Integer.parseInt(d[1])};
    }

    /** A CoS accessory taken off: an item of the look's material under its name, the accessory's name on it. */
    static ItemStack accessoryItem(CosAcc a) {
        org.bukkit.Material m = org.bukkit.Material.LEATHER;
        for (Production.Design x : Production.DESIGNS.values())
            if (x.group.equals("Accessories") && x.name.equals(a.look())) { m = Items.made(x, 1, 100).getType(); break; }
        ItemStack it = new ItemStack(m);
        ItemMeta im = it.getItemMeta();
        im.displayName(Component.text(a.name(), NamedTextColor.GOLD).decoration(TextDecoration.ITALIC, false));
        im.lore(List.of(Component.text("an accessory of its own (the CoS shop): " + a.slot().toLowerCase(Locale.ROOT), NamedTextColor.GOLD).decoration(TextDecoration.ITALIC, false),
                Component.text("/sheet fit with the weapon in hand", NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false)));
        if (ACC_KEY != null) im.getPersistentDataContainer().set(ACC_KEY, PersistentDataType.STRING, a.name());
        it.setItemMeta(im);
        return it;
    }

    /** The CoS accessory an item is (taken off a weapon), or null. */
    static CosAcc accOf(ItemStack it) {
        if (ACC_KEY == null || it == null || !it.hasItemMeta()) return null;
        String n = it.getItemMeta().getPersistentDataContainer().get(ACC_KEY, PersistentDataType.STRING);
        return n == null ? null : ACC_OF.get(n);
    }

    /** A CoS weapon's item: its base row's design under its name, the option on it (never stacks with the plain row). */
    static ItemStack item(CosWeapon w, String id) {
        Production.Design d = null;
        for (Production.Design x : Production.DESIGNS.values()) if (x.name.equals(w.base()) && !x.armour()) { d = x; break; }
        if (d == null) return null;
        ItemStack it = Items.made(d, 1, 100);
        ItemMeta im = it.getItemMeta();
        im.displayName(Component.text(w.name(), NamedTextColor.GOLD).decoration(TextDecoration.ITALIC, false));
        List<Component> lore = new ArrayList<>(im.lore() == null ? List.of() : im.lore());
        lore.add(0, Component.text("a " + w.base() + " of its own (the CoS shop)", NamedTextColor.GOLD).decoration(TextDecoration.ITALIC, false));
        im.lore(lore);
        if (Items.COS != null) im.getPersistentDataContainer().set(Items.COS, PersistentDataType.STRING, id);
        it.setItemMeta(im);
        if (w.accessory() != null && Accessories.KEY != null) Accessories.set(it, new LinkedHashMap<>(Map.of(w.accessory().slot(), w.accessory().name())));   // its own, fitted
        return it;
    }

    /** Hands over the weapons of his applied grants not handed yet (into his pack; what does not fit drops at his feet). */
    static String deliver(Player p, Character c) {
        List<String> got = new ArrayList<>();
        for (String e : c.cosApplied) {
            String q = QUEST_OF.get(idOf(e));   // TODO 106: its quest, once (one taker at a time on the server)
            Quests.Def qd = q == null ? null : Quests.defs.get(q);
            if (qd != null && !c.cosGiven.contains(e + ":quest") && !Quests.live(q)) {
                Quests.take(p, c, qd);
                c.cosGiven.add(e + ":quest");
                got.add("the quest '" + qd.name + "' (your journal)");
            }
            CosWeapon w = WEAPON_OF.get(idOf(e));
            if (w == null || c.cosGiven.contains(e)) continue;
            ItemStack it = item(w, idOf(e));
            if (it == null) continue;
            for (ItemStack left : p.getInventory().addItem(it).values()) p.getWorld().dropItem(p.getLocation(), left);
            c.cosGiven.add(e);
            got.add(w.name());
        }
        got.addAll(CosWear.deliver(p, c));   // TODO 52: what he wears
        return got.isEmpty() ? "" : "handed over: " + String.join(", ", got);
    }

    /** The grant's entry a mark of {@link Character#cosGiven} belongs to: the entry itself, or it with ":quest", ":gift", ":gene:name", ":wear:name". */
    static String entryOf(String given) {
        for (String k : List.of(":quest", ":gift")) if (given.endsWith(k)) return given.substring(0, given.length() - k.length());
        for (String k : List.of(":gene:", ":wear:", ":implant:", ":flaw:")) { int i = given.indexOf(k); if (i > 0) return given.substring(0, i); }
        return given;
    }

    /** A revoke takes the weapon and the worn things back: every item of an option he no longer has, its accessory too (off, or on another weapon). */
    static void takeBack(Player p, Character c) {
        c.cosGiven.removeIf(e -> !c.cos.contains(entryOf(e)));   // until 0.326.0 any revoke forgot every gift taken: it could be taken again
        var inv = p.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack it = inv.getItem(i);
            String id = Items.cosOf(it);
            CosAcc off = accOf(it);
            if (off != null && c.cos.stream().noneMatch(e -> idOf(e).equals(off.option()))) { inv.setItem(i, null); continue; }
            if (id != null && c.cos.stream().noneMatch(e -> idOf(e).equals(id))) { inv.setItem(i, null); continue; }
            Map<String, String> fit = Accessories.fitted(it);
            if (fit.values().removeIf(n -> ACC_OF.containsKey(n) && c.cos.stream().noneMatch(e -> idOf(e).equals(ACC_OF.get(n).option())))) {
                Accessories.set(it, fit);
                inv.setItem(i, it);
            }
        }
    }

    /** His CoS weapon's use of a day (a re-roll): true and counted while the day's allowance lasts. */
    static boolean useToday(Character c, String key, int perDay, long day) {
        if (perDay <= 0) return false;
        if (c.cosDay != day) { c.cosDay = day; c.cosUses.clear(); }
        int n = c.cosUses.getOrDefault(key, 0);
        if (n >= perDay) return false;
        c.cosUses.put(key, n + 1);
        return true;
    }

    /** Does he carry a blade that turns cold near an anomaly (a CoS option's "cold")? */
    static boolean coldBlade(Player p) {
        for (ItemStack it : p.getInventory().getContents()) {
            String id = Items.cosOf(it);
            if (id != null && WEAPON_OF.containsKey(id) && WEAPON_OF.get(id).cold()) return true;
        }
        return false;
    }
    /** Each player's purchases by his Minecraft name in lower case (the private cos-lists.json). */
    static final Map<String, List<String>> LISTS = new LinkedHashMap<>();

    /** Reads the server's private cos.json and cos-lists.json (the plugin's data folder); returns the log line. */
    static String load(java.nio.file.Path dataFolder) {
        java.nio.file.Path f = dataFolder.resolve("cos.json"), lists = dataFolder.resolve("cos-lists.json");
        OPTIONS.clear();
        LISTS.clear();
        if (!java.nio.file.Files.exists(f)) return "no cos.json: the CoS shop's grants are off (/cos)";
        try (var in = java.nio.file.Files.newInputStream(f)) {
            OPTIONS.putAll(read(in));
        } catch (Exception ex) {
            return "cos.json unreadable: " + ex.getMessage();
        }
        String l = "no players' lists (cos-lists.json)";
        if (java.nio.file.Files.exists(lists))
            try (var in = java.nio.file.Files.newInputStream(lists)) {
                LISTS.putAll(readLists(in));
                l = LISTS.size() + " players' lists";
            } catch (Exception ex) {
                l = "cos-lists.json unreadable: " + ex.getMessage();
            }
        return "CoS shop: " + OPTIONS.size() + " options (the private cos.json), " + l;
    }

    /** The players' lists: {"players": {"name": ["id", ...]}}; an unknown id is refused here, not at the form. */
    static Map<String, List<String>> readLists(InputStream in) {
        Map<String, List<String>> m = new LinkedHashMap<>();
        JsonObject o = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject("players");
        for (var e : o.entrySet()) {
            List<String> ids = new ArrayList<>();
            for (JsonElement x : e.getValue().getAsJsonArray()) {
                String id = x.getAsString();
                if (!OPTIONS.containsKey(id)) throw new IllegalStateException(e.getKey() + ": no option " + id);
                ids.add(id);
            }
            m.put(e.getKey().toLowerCase(Locale.ROOT), ids);
        }
        return m;
    }

    /** His list (empty when he has none). */
    static List<String> listOf(String player) { return LISTS.getOrDefault(player == null ? "" : player.toLowerCase(Locale.ROOT), List.of()); }

    private static List<String> strs(JsonObject o, String k) {
        List<String> l = new ArrayList<>();
        if (o.has(k) && o.get(k).isJsonArray()) for (JsonElement e : o.getAsJsonArray(k)) l.add(e.getAsString());
        return l;
    }

    static String str(JsonObject o, String k) { return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : ""; }

    static Map<String, Option> read(InputStream in) {
        Map<String, Option> m = new LinkedHashMap<>();
        WEAPON_OF.clear();
        QUEST_OF.clear();
        Gifts.OF.clear();
        CosWear.clear();
        for (String n : ACC_OF.keySet()) Accessories.EFFECTS.remove(n);
        ACC_OF.clear();
        try {
            JsonArray rows = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("rows");
            for (JsonElement e : rows) {
                JsonObject o = e.getAsJsonObject();
                int[] mods = mods(o), stateMods = new int[7];
                Map<String, Double> other = other(o), stateOther = new LinkedHashMap<>();
                if (o.has("state")) { stateMods = mods(o.getAsJsonObject("state")); stateOther = other(o.getAsJsonObject("state")); }
                Rage rage = null;
                if (o.has("rage")) {
                    JsonObject r = o.getAsJsonObject("rage"), on = r.getAsJsonObject("on"), cr = r.getAsJsonObject("crash");
                    rage = new Rage(r.get("ap").getAsInt(), r.get("rounds").getAsInt(), r.get("every_hours").getAsDouble(), mods(on), other(on),
                            cr.get("hours").getAsDouble(), mods(cr), other(cr), cr.has("pain") ? cr.get("pain").getAsDouble() : 0);
                }
                m.put(str(o, "id"), new Option(str(o, "id"), str(o, "name"), str(o, "kind"), o.has("price") && !o.get("price").isJsonNull() ? o.get("price").getAsInt() : null,
                        strs(o, "owners"), o.has("repeat") && o.get("repeat").getAsBoolean(), strs(o, "tags"), str(o, "perk"), mods, other,
                        strs(o, "unlocks"), strs(o, "group_unlocks"), o.has("attr_points") ? o.get("attr_points").getAsInt() : 0,
                        o.has("skill_points") ? o.get("skill_points").getAsInt() : 0, str(o, "gene"), str(o, "set"), str(o, "template"),
                        str(o, "group_template"), strs(o, "items"), str(o, "gm"), stateMods, stateOther, rage));
                if (o.has("gift")) Gifts.OF.put(str(o, "id"), o.getAsJsonObject("gift"));   // TODO 52, 66: the common list
                if (o.has("gift") && o.getAsJsonObject("gift").has("item")) Risen.DOSES.add(o.getAsJsonObject("gift").get("item").getAsString());   // TODO 47
                if (o.has("wear")) CosWear.read(str(o, "id"), o.getAsJsonObject("wear"));   // TODO 52: what it gives to wear
                if (o.has("quest")) QUEST_OF.put(str(o, "id"), str(o, "quest"));   // TODO 106
                if (o.has("weapon")) {   // TODO 98
                    CosWeapon w = weapon(o.getAsJsonObject("weapon"), str(o, "id"));
                    WEAPON_OF.put(str(o, "id"), w);
                    if (w.accessory() != null) {   // an accessory of the fight's: its to hit by its slot, what it fits
                        ACC_OF.put(w.accessory().name(), w.accessory());
                        Accessories.EFFECTS.put(w.accessory().name(), new Accessories.Effect("", w.accessory().toHit(), false, false, false, 1, 0, "", w.accessory().fits()));
                    }
                }
            }
        } catch (Exception ex) {
            throw new IllegalStateException("cos.json: " + ex.getMessage(), ex);
        }
        return m;
    }

    /**
     * A grant's entry: {@code id[#n][:bound]}; a repeat of a repeatable option is numbered ({@code x-sp#2}), else the second +5 skill
     * points or attribute point counted as the first one applied (found 12-12 by the lists' test).
     */
    static int[] mods(JsonObject o) {
        int[] m = new int[7];
        if (o.has("mods"))
            for (var x : o.getAsJsonObject("mods").entrySet()) m[java.util.Arrays.asList(Data.ATTR_KEYS).indexOf(x.getKey())] = x.getValue().getAsInt();
        return m;
    }

    static Map<String, Double> other(JsonObject o) {
        Map<String, Double> m = new LinkedHashMap<>();
        if (o.has("other")) for (var x : o.getAsJsonObject("other").entrySet()) m.put(x.getKey(), x.getValue().getAsDouble());
        return m;
    }

    static String idOf(String entry) { String u = unbound(entry); int i = u.indexOf('#'); return i < 0 ? u : u.substring(0, i); }

    /** The entry without its bound attribute ({@code x-point#2}). */
    static String unbound(String entry) { int i = entry.indexOf(':'); return i < 0 ? entry : entry.substring(0, i); }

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

    /** The form of his FIRST character takes the grants the GM made before it (a point once placed is a free point again). */
    static void carry(Character from, Character draft) {
        for (String e : from.cos) { Option o = OPTIONS.get(idOf(e)); draft.cos.add(o != null && o.attrPoints() > 0 ? unbound(e) : e); }
        draft.created = false;
    }

    /**
     * What a new character's form starts with ({@code Menus.startCreation}). His FIRST character (the unfinished sample): the GM's grants
     * made before it and every purchase of his list not granted yet, waiting for the form's end; the group's options of the list open
     * his group ({@code g}, null = no group yet: the GM's then). A LATER character: none of the PC's purchases; the unlocks that are no
     * purchase (a people's own template) follow him. Returns what the player is told ("" = nothing).
     */
    static String toForm(Character from, Character draft, String player, Population faction) {
        draft.created = false;
        if (created(from)) {
            java.util.Set<String> bought = new java.util.HashSet<>();
            for (String e : from.cos) {
                Option o = OPTIONS.get(idOf(e));
                if (o != null) { bought.addAll(o.unlocks()); if (!o.template().isEmpty()) bought.add(o.template()); }
            }
            for (String u : from.unlocked) {
                Data.Template t = Data.TEMPLATES.get(u);
                if (bought.contains(u) || t != null && t.premium() || draft.unlocked.contains(u)) continue;   // a premium template is bought
                draft.unlocked.add(u);
            }
            return from.cos.isEmpty() ? "" : "Your CoS purchases stayed with " + from.name + " (Marek 12-12: none carry to a new character but "
                    + "your faction's); what he had is on his body.";
        }
        for (String u : from.unlocked) if (!draft.unlocked.contains(u)) draft.unlocked.add(u);
        carry(from, draft);
        List<String> said = new ArrayList<>();
        Map<String, Integer> want = new LinkedHashMap<>();
        for (String id : listOf(player)) want.merge(id, 1, Integer::sum);
        for (var w : want.entrySet()) {
            long have = draft.cos.stream().filter(e -> idOf(e).equals(w.getKey())).count();
            for (long i = have; i < w.getValue(); i++) {
                String r = grant(draft, w.getKey(), "");
                if (r.startsWith("!")) { said.add(r.substring(2)); break; }
                Option o = OPTIONS.get(w.getKey());
                if (!o.groupUnlocks().isEmpty() || !o.groupTemplate().isEmpty())
                    said.add(faction == null ? o.name() + ": no faction loaded, so the GM opens it for the faction" : factionUnlock(faction, o, true));
            }
        }
        return said.isEmpty() ? "" : String.join(" · ", said);
    }

    /** What a group option opens or closes for his group (a grant or a revoke). */
    /** A "for the whole faction" option: opened for everyone of the players' faction (Marek 12-12), whatever his group. */
    static String factionUnlock(Population faction, Option o, boolean grant) {
        List<String> u = new ArrayList<>(o.groupUnlocks());
        if (!o.groupTemplate().isEmpty()) u.add(o.groupTemplate());
        for (String x : u) {
            if (grant && !faction.unlocked.contains(x)) faction.unlocked.add(x);
            if (!grant) { faction.unlocked.remove(x); for (Population.Group g : faction.groups) g.unlocked.remove(x); }
        }
        return "the whole faction" + (grant ? " may start with " : " no longer starts with ") + String.join(", ", u);
    }

    /**
     * The form's line of his purchases and their points (Marek 12-12: *"the player needs to see the totals during character
     * creation"*), "" when he has none.
     */
    static String summary(Character draft) {
        if (draft.cos.isEmpty()) return "";
        Map<String, Integer> n = new LinkedHashMap<>();
        int pts = 0;
        for (String e : draft.cos) {
            Option o = OPTIONS.get(idOf(e));
            n.merge(o == null ? idOf(e) : o.name(), 1, Integer::sum);
            if (o != null && o.price() != null) pts += o.price();
        }
        List<String> l = new ArrayList<>();
        for (var e : n.entrySet()) l.add(e.getKey() + (e.getValue() > 1 ? " × " + e.getValue() : ""));
        return "Your CoS purchases, " + pts + " points: " + String.join(", ", l) + ". Their templates are on the list, their free tags and "
                + "points in the form, the rest applies when you finish it.";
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
        long n = c.cos.stream().filter(e -> idOf(e).equals(id)).count();
        String entry = (n == 0 ? id : id + "#" + (n + 1)) + (b.isEmpty() ? "" : ":" + b);
        while (c.cos.contains(entry)) entry = id + "#" + (++n + 1) + (b.isEmpty() ? "" : ":" + b);   // after a revoke left a gap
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
        if (o.other().getOrDefault(Evolution.KEY, 0.0) > 0) {   // GMd-BODIES §8 (12-11): the ten evolving organs at T1, into the gene bank
            List<String> laid = Evolution.start(c);
            if (!laid.isEmpty()) did.add(laid.size() + " evolving organs at T1");
            if (Menus.pl != null && Menus.pl.base != null && !Menus.pl.base.addToBank(laid).isEmpty()) did.add("their genes into the gene bank");
        }
        if (o.attrPoints() > 0) {
            int i = attrIndex(boundOf(entry));
            if (i >= 0 && c.base[i] < 10) { c.base[i] += o.attrPoints(); did.add("+" + o.attrPoints() + " " + Rules.SPECIAL[i]); }
            else did.add("+" + o.attrPoints() + " attribute point in the creation");   // placed in the form
        }
        if (o.skillPoints() > 0) { c.unspentSkillPoints += o.skillPoints(); did.add("+" + o.skillPoints() + " skill points to spend"); }
        if (!o.gene().isEmpty()) {
            Data.Gene g = Data.gene(o.gene());
            if (g != null) {
                did.add(c.giveTherapy(g, 1000, 1.5, true, false, new java.util.Random(0)).replaceFirst("^! ", "not given: "));
                if (Menus.pl != null && Menus.pl.base != null && !Menus.pl.base.addToBank(List.of(g.name())).isEmpty()) did.add(g.name() + " into the gene bank");   // TODO 99
            }
        }
        if (!o.set().isEmpty()) {
            Data.GeneSet s = Data.SETS.get(o.set());
            if (s != null) did.add(c.giveSet(s, 1000, 1.5, false, false, new java.util.Random(0)).replaceFirst("^! ", "not given: ") + Menus.banked(s));   // TODO 99
        }
        CosWeapon cw = WEAPON_OF.get(o.id());   // TODO 98: the weapon is handed over by the plugin, the rest by the GM
        List<String> wear = CosWear.OF.getOrDefault(o.id(), List.of()).stream().map(CosWear.Thing::name).toList();   // TODO 52: worn, handed over too
        List<String> byHand = o.items().stream().filter(n -> (cw == null || !n.equals(cw.name())) && !wear.contains(n)).toList();
        if (cw != null) did.add(cw.name() + " (a " + cw.base() + " of its own) into the pack");
        if (!wear.isEmpty()) did.add(String.join(", ", wear) + " to wear, into the pack");
        if (Gifts.OF.containsKey(o.id())) did.add("to take on his Actions: Your purchases");
        String gm = o.gm() + (byHand.isEmpty() ? "" : (o.gm().isEmpty() ? "" : "; ") + "the GM hands over: " + String.join(", ", byHand));
        c.perks.add(new Character.Feat("CoS: " + o.name(), "CoS shop" + (o.price() == null ? "" : " (" + o.price() + " points)"),
                (did.isEmpty() ? "" : String.join(", ", did)) + (gm.isEmpty() ? "" : (did.isEmpty() ? "" : "; ") + "the GM: " + gm)));
        c.cosApplied.add(entry);
        return o.name() + ": " + (did.isEmpty() ? "on the sheet" : String.join(", ", did)) + (gm.isEmpty() ? "" : " · the GM: " + gm) + ".";
    }

    static String numbers(Option o) { return numbers(o.mods(), o.other()); }

    /** Numbers in words: the attributes, the skills, and the gifts' own keys (a built-in device, a danger sense, Haste...). */
    static String numbers(int[] mods, Map<String, Double> other) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 7; i++) if (mods[i] != 0) sb.append(sb.isEmpty() ? "" : ", ").append(mods[i] > 0 ? "+" : "").append(mods[i]).append(" ").append(Rules.SPECIAL[i]);
        int every = 0;
        for (Rules.Skill sk : Rules.SKILLS) if (other.getOrDefault("skill:" + sk.name(), 0.0) != 0) every++;
        boolean all = every == Rules.SKILLS.size();
        if (all) { double v = other.get("skill:" + Rules.SKILLS.get(0).name()); sb.append(sb.isEmpty() ? "" : ", ").append(v > 0 ? "+" : "").append(Txt.f(v)).append(" to every skill"); }
        for (var e : other.entrySet()) {
            String k = e.getKey();
            double v = e.getValue();
            if (all && k.startsWith("skill:")) continue;
            String w = k.startsWith("gear:") ? "a built-in " + k.substring(5)
                    : switch (k) {
                        case "danger_sense" -> "senses a hidden danger within " + Math.round(v) + " blocks";
                        case "evolution" -> "his body evolves organs as an adult (evolution points: his Actions)";
                        case "xp" -> (v > 0 ? "+" : "") + Math.round(v * 100) + " % XP";
                        case "haste_shovel" -> "Haste " + Rules.roman((int) Math.round(v)) + " with a shovel in hand";
                        case "ap_shovel" -> Math.round(v) + " AP a blow with a shovel";
                        case "harvest_lead" -> "+" + Math.round(v * 100) + " % the harvest of every field and grow room his group works while he works at the base";
                        case "reload_ap" -> Math.round(v) + " AP a reload";
                        case "ac" -> "AC +" + Math.round(v);
                        case "ac_bare" -> "AC +" + Math.round(v) + " while he wears no armour";
                        case "ap_unarmed" -> Math.round(v) + " AP an unarmed blow";
                        case "melee_dmg" -> "+" + Math.round(v) + " damage a melee blow";
                        case "sneak_dark" -> "Sneak +" + Math.round(v) + " % in the dark";
                        case "sneak_below" -> "Sneak +" + Math.round(v) + " % below ground";
                        case "dark_step" -> "from shadow to shadow at " + Math.round(100 * v) + " % of the AP";
                        case "lesson" -> "his lessons teach x" + Txt.f(v);
                        case "research" -> "research x" + Txt.f(v) + " faster where he works on it";
                        case "insect_biology" -> "Biology +" + Math.round(v) + " % with bees and insects";
                        case Standing.ELITES -> Diplomacy.sign(v) + " reputation of his own with those who rule and the merchants of a town's market";
                        case Standing.UNDERWORLD -> Diplomacy.sign(v) + " reputation of his own with raiders and bands";
                        case Standing.READ_ELITES -> "reads whoever rules: who they are among their own, who stands behind them";
                        case Standing.READ_UNDERWORLD -> "reads raiders and bands: who they are among their own, who stands behind their leader";
                        case "charge" -> "+" + Math.round(v) + " melee damage a block run at the foe that turn (at most +" + CHARGE_MOST + ")";
                        case Makes.KEY -> "every weapon, piece of armour, shield, grenade and batch of rounds he assembles has something of its own (by the day), and what a crew with him makes for the store is " + Math.round((Makes.STORE - 1) * 100) + " % more";
                        case Lines.KEY -> "sets up production lines: a crew there works at his skill (Engineering ÷ " + Lines.PER + " at once)";
                        case Music.KEY -> "music: an evening's playing lifts his group (+" + Music.CHEER + " mood for a day); in a settlement it brings money, by Rhetorics the inn's food and beds and now and then +1 with them, and +" + Music.BONUS + " to his word and spycraft there that day";
                        case Clones.KEY -> "a virus that rewrites a person into his clone in a week: " + Math.round(v) + " lives more";
                        case Flaws.HEAT -> "Pain +" + Txt.f(v) + " after a turn he ends with at most " + Flaws.LEFT + " AP unspent (his implants run hot)";
                        case Flaws.POWER -> "his implants eat a unit of Power II or better every " + Txt.f(v) + " days";
                        case Flaws.METAL -> "water and lightning hurt his implants";
                        case "bribe" -> "+" + Math.round(v) + " % to persuade whoever he slips something worth " + Bribe.LEAST;
                        case "stare" -> "a stare: once a fight, " + CosWear.STARE_AP + " AP, a foe within " + CosWear.STARE_REACH + " blocks rolls at −" + CosWear.STARE_LESS + " for an hour";
                        case "stare_free" -> "the stare as often as he likes";
                        case "unbent" -> "the anomalies of time and gravity pass him by";
                        case "near_to_hit" -> "foes within " + Txt.f(CosWear.NEAR) + " blocks " + Math.round(v) + " % to hit him";
                        case "no_knockout" -> "never knocked out";
                        case "no_aim" -> "cannot aim";
                        case "restrain_bonus" -> "+" + Math.round(v) + " % with a trap that holds and to hit with a net, bolas or lasso";
                        case "to_hit" -> (v > 0 ? "+" : "") + Math.round(v) + " % to hit";
                        case "pain_felt" -> v <= -100 ? "feels no Pain (nor its paralysis)" : null;
                        default -> null;
                    };
            if (w == null) w = (v > 0 ? "+" : "") + Txt.f(v) + " " + k.replace("skill:", "").replace("poison_res", "poison resistance %")
                    .replace("ambush_survival", "Survival against an ambush").replace("dig_speed", "digging speed (share)").replace("dt", "DT");
            sb.append(sb.isEmpty() ? "" : ", ").append(w);
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ the gifts' small rules (TODO 52, RULED 11-18 and 12-12), by their generic keys
    /** A place is dark to this light and under. The most a charge adds. */
    static final int DARK = 4, CHARGE_MOST = 8, COVER = 4;

    /** The dark: the light where his head is. */
    static boolean dark(org.bukkit.Location l) { return l.getWorld() != null && l.clone().add(0, 1, 0).getBlock().getLightLevel() <= DARK; }

    /** Below ground: {@value #COVER} blocks and more of the land over his head. */
    static boolean below(org.bukkit.Location l) { return l.getWorld() != null && l.getWorld().getHighestBlockYAt(l) - l.getBlockY() - 1 >= COVER && Battle.orElse(() -> (int) l.getBlock().getLightFromSky(), () -> 0) == 0; }

    /** What the dark and the ground over him add to his Sneak. */
    static double sneak(Character c, org.bukkit.Location l) {
        double d = c.other("sneak_dark"), b = c.other("sneak_below");
        return (d != 0 && dark(l) ? d : 0) + (b != 0 && below(l) ? b : 0);
    }

    /** His AP share for a way that begins and ends in the dark. */
    static double darkStep(Character c, org.bukkit.Location from, org.bukkit.Location to) { double k = c.other("dark_step"); return k > 0 && dark(from) && dark(to) ? k : 1; }

    /** A charge's damage: so much for each block he came nearer to this foe since his turn began. */
    static int charge(Character c, Battle.Weapon w, org.bukkit.Location began, org.bukkit.Location now, org.bukkit.Location foe) {
        double k = c.other("charge");
        if (k <= 0 || !w.melee() || began == null || !began.getWorld().equals(foe.getWorld())) return 0;
        return (int) Math.max(0, Math.min(CHARGE_MOST, Math.round(k * Math.floor(began.distance(foe) - now.distance(foe) + 0.5))));
    }

    /** The best researcher's gift in this crew, 1 without. */
    static double research(java.util.Collection<Production.Worker> crew) {
        double k = 1;
        for (Production.Worker w : crew) if (w != null && w.sheet() != null) k = Math.max(k, w.sheet().other("research"));
        return k;
    }

    // ------------------------------------------------------------------ a rage (TODO 52, Berserk RULED 12-12)
    /** His option with a rage, or null. */
    static Option rager(Character c) {
        for (String e : c.cos) { Option o = OPTIONS.get(idOf(e)); if (o != null && o.rage() != null) return o; }
        return null;
    }

    static boolean raging(Character c) { return c.effects.stream().anyMatch(x -> x.slot().startsWith("cos-rage:")); }

    static boolean crashing(Character c) { return c.effects.stream().anyMatch(x -> x.slot().startsWith("cos-crash:")); }

    /** Why he cannot start his rage now ("" = he can): none, one already, the crash, not yet an hour since the last. */
    static String rageRefused(Character c) {
        Option o = rager(c);
        if (o == null) return "no rage of his";
        if (raging(c)) return o.name() + " already";
        if (crashing(c)) return "still in the crash after " + o.name();
        double left = o.rage().everyHours() - (c.timeAbs() - c.rageSince);
        if (left > 1e-9) return o.name() + " again in " + Math.max(1, Math.round(left * 60)) + " game minutes (once an hour)";
        return "";
    }

    /** Starts his rage in a fight's round (the AP are the fight's to take). Returns what happens, "!" when refused. */
    static String rageStart(Character c, int round) {
        String no = rageRefused(c);
        if (!no.isEmpty()) return "! " + no;
        Option o = rager(c);
        Rage r = o.rage();
        c.effects.add(new Character.Effect(o.name(), "cos", "cos-rage:" + o.id(), true, r.onMods().clone(), new LinkedHashMap<>(r.onOther()), 0, null, 100));
        c.rageSince = c.timeAbs();
        c.rageRound = round;
        return o.name().toUpperCase(Locale.ROOT) + ": " + numbers(r.onMods(), r.onOther()) + "; until no foe is in sight or " + r.rounds() + " rounds.";
    }

    /** The rounds his rage has lasted at a fight's round (0 in its first). */
    static int rageRounds(Character c, int round) { return c.rageRound < 0 ? 0 : round - c.rageRound; }

    /** Ends his rage: its numbers go, the crash's come for its hours (the Pain it held off is felt again). */
    static String rageEnd(Character c, String why) {
        Option o = rager(c);
        if (o == null || !raging(c)) return "";
        c.effects.removeIf(x -> x.slot().startsWith("cos-rage:"));
        c.rageRound = -1;
        Rage r = o.rage();
        c.effects.add(new Character.Effect(o.name() + ": the crash", "cos", "cos-crash:" + o.id(), false, r.crashMods().clone(),
                new LinkedHashMap<>(r.crashOther()), r.crashHours(), null, 100));
        if (r.crashPain() > 0) c.survival.merge(Rules.Stat.PAIN, r.crashPain(), Double::sum);   // RULED 12-12: "all the Pain it held off at once (+25)"
        return o.name() + " ends (" + why + "): the crash, " + numbers(r.crashMods(), r.crashOther()) + " for " + Txt.f(r.crashHours())
                + " h, and the Pain it held off" + (r.crashPain() > 0 ? " (+" + Txt.f(r.crashPain()) + ")" : "") + ".";
    }

    /**
     * The GM switches an option's state on or off ({@code /cos switch <player> <id>}; the CoS shop's 12-12: *"the GM turns him
     * 'possessed' when it suits"*): an effect with the state's numbers while on. Returns what happened, "!" when refused.
     */
    static String toggle(Character c, String id) {
        Option o = OPTIONS.get(id);
        if (o == null) return "! no CoS option " + id;
        if (!o.hasState()) return "! " + o.name() + " has nothing the GM switches";
        if (c.cos.stream().noneMatch(e -> idOf(e).equals(id))) return "! " + o.name() + " is not his";
        String slot = "cos-state:" + id;
        if (c.effects.removeIf(x -> slot.equals(x.slot()))) return o.name() + ": OFF.";
        c.effects.add(new Character.Effect("CoS: " + o.name() + " (on)", "cos", slot, true, o.stateMods().clone(), new LinkedHashMap<>(o.stateOther()), 0, null, 100));
        return o.name() + ": ON (" + numbers(o.stateMods(), o.stateOther()) + ").";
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
            c.effects.removeIf(x -> ("cos:" + e).equals(x.slot()) || ("cos-state:" + idOf(e)).equals(x.slot()));
            Gifts.back(c, e);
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
            case "switch" -> {
                if (a.length < 3) return "/cos switch <player> <id>: the GM turns an option's state on or off";
                Player who = Bukkit.getPlayerExact(a[1]);
                if (who == null) return a[1] + " is not online.";
                String r = toggle(pl.character(who), a[2]);
                if (!r.startsWith("!")) { who.sendMessage(net.kyori.adventure.text.Component.text(r, net.kyori.adventure.text.format.NamedTextColor.DARK_PURPLE)); pl.save(who.getUniqueId()); }
                return r;
            }
            case "grant", "revoke", "list" -> {
                if (a.length < 2) return "/cos grant <player> <id> [attribute] · revoke <player> <id> · list <player> · options [filter]";
                if (sub.equals("list") && !listOf(a[1]).isEmpty() && Bukkit.getPlayerExact(a[1]) == null)
                    return a[1] + "'s list (offline): " + String.join(", ", listOf(a[1]));
                Player who = Bukkit.getPlayerExact(a[1]);
                if (who == null) return a[1] + " is not online.";
                Character c = pl.character(who);
                if (sub.equals("list"))
                    return who.getName() + (created(c) ? "" : " (not created yet)") + ": " + (c.cos.isEmpty() ? "no CoS options" : String.join(", ", c.cos.stream().map(e ->
                            (OPTIONS.containsKey(idOf(e)) ? OPTIONS.get(idOf(e)).name() : e) + (boundOf(e).isEmpty() ? "" : " (" + boundOf(e) + ")")
                                    + (created(c) && !c.cosApplied.contains(e) ? " [waiting]" : "")).toList()))
                            + (listOf(who.getName()).isEmpty() ? "" : " · his list (granted at his first creation): " + String.join(", ", listOf(who.getName())));
                if (a.length < 3) return "/cos " + sub + " <player> <id>";
                String id = a[2];
                String r = sub.equals("grant") ? grant(c, id, a.length > 3 ? a[3] : "") : revoke(c, id);
                if (!r.startsWith("!")) {   // TODO 98: the weapon into his pack, or back from it
                    if (sub.equals("grant")) { String h = deliver(who, c); if (!h.isEmpty()) r += " · " + h; }
                    else takeBack(who, c);
                }
                Option o = OPTIONS.get(id);
                if (o != null && !r.startsWith("!") && (!o.groupUnlocks().isEmpty() || !o.groupTemplate().isEmpty())) {
                    r += " · " + factionUnlock(pl.roster.pop, o, sub.equals("grant"));
                    pl.roster.save();
                }
                pl.save(who.getUniqueId());
                return r;
            }
            default -> {
                return "/cos grant <player> <id> [attribute] · revoke <player> <id> · list <player> · switch <player> <id> · options [filter]: the CoS shop's options";
            }
        }
    }
}
