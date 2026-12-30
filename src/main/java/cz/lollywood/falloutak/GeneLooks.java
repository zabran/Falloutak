package cz.lollywood.falloutak;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.DyedItemColor;
import net.kyori.adventure.key.Key;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.Light;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.Pose;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * HOW A GENE LOOKS ON HIM (TODO 273; the 249th, Marek 12-29: *"at least the look/feshion genes + the parts should change how character looks in game. Is that possible?"*). What a gene shows stands in {@code data/genelooks.json} (the Lore's
 * {@code fallout_animal_genes.LOOKS}), painted by {@code tools/paint_genes.py}; the looks mine, EXAMPLE.
 * <ul>
 * <li><b>a skin</b> (fur, green, stripes, a mask) lies on the BODY of the figure he made in the game ({@link Figure}, painted by {@link SkinPaint}, signed by {@link GeneSkins}), under his clothes and his hat (the 252nd: *"the lower layer should be
 *   skin and clothes should be above that (with a few exceptions)"*; the 255th); the slots' order {@link #ORDER}, the outermost last on; the face's looks over them;</li>
 * <li><b>thick skin</b> ({@link SkinPaint#THICK}: a beetle's plates, bark) fills his second layer, and his clothes go over it as armour of our pack in his colours, in the slots he has empty (the 255th: *"it would be made to armor layer"*); the bark's gene lets him wear
 *   none;</li>
 * <li><b>the exceptions</b> ({@link #WORN_OVER}: leaves, straw: what grows out through the clothes): a worn layer of our pack sent to whoever sees him in the armour slots he has EMPTY ({@link Player#sendEquipmentChange}: nothing in his inventory changes, he
 *   himself is sent nothing); what he wears covers it. One a body.</li>
 * <li><b>parts</b> (horns, ears, a tail, wings, a second head): small models on item displays that follow his head, his back or his hips every tick. They never ride him: a player with passengers cannot be teleported, and a fight teleports
 *   him all the time. He does not see his own (they would hang before his eyes). Hair is a part: locks from under his hat.</li>
 * <li><b>his own figure's parts</b> (277: a hat's brim, a ponytail) hang on him the same way ({@link LookParts}).</li>
 * <li><b>a glow</b> (the 251st: *"they would work best as a particle or light"*): a light in the air he stands in, sent to those who see him and to himself (the client's own light block, nothing in the world changes), and in the dark sparks off him.</li>
 * </ul>
 * Only while the pack is required ({@link Items#drawingsOn}), as every drawing of ours.
 */
final class GeneLooks {
    private GeneLooks() {}

    /** A gene's look: its skin ("" none), its parts, its glow ("" none). */
    record Look(String skin, List<String> parts, String glow) {}

    /** What each skin worn over the clothes is painted on: h the head, c the trunk and the arms, l the trousers' layer, f the feet. */
    static final Map<String, String> WORN_OVER = new LinkedHashMap<>();
    /** The skins that are covers of his own ({@link SkinPaint#cover}); some are both. */
    static final Set<String> UNDER = new LinkedHashSet<>();
    /** The light each glow gives, of Minecraft's 15. */
    static final Map<String, Integer> GLOWS = new LinkedHashMap<>();

    /** A part: where it hangs (head, back, tail). */
    static final Map<String, String> WHERE = new LinkedHashMap<>();
    static final Map<String, Look> OF = new LinkedHashMap<>();
    /** Whose skin shows when several would: the slots, the outermost first. */
    static final List<String> ORDER = List.of("Skin", "Cold", "Metabolism", "Frame", "Look", "Necrosis");
    /** The face's own looks, over whatever skin he has: a mask, red cheeks, at last the eyes. */
    static final List<String> FACE = List.of("mask", "cheeks", "slit");
    /** The player model is drawn at 15/16; the neck and the shoulders at 24 of its pixels, the hips at 12; crouching lowers them [the client's own model]. */
    static final double SCALE = 0.9375, NECK = 24 / 16.0 * SCALE, HIPS = 12 / 16.0 * SCALE, CROUCH_NECK = 0.2, CROUCH_HIPS = 0.12;

    static {
        try (var in = new InputStreamReader(Objects.requireNonNull(GeneLooks.class.getResourceAsStream("/data/genelooks.json")), StandardCharsets.UTF_8)) {
            JsonObject o = JsonParser.parseReader(in).getAsJsonObject();
            for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("parts").entrySet()) WHERE.put(e.getKey(), e.getValue().getAsString());
            for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("worn").entrySet()) WORN_OVER.put(e.getKey(), e.getValue().getAsString());
            o.getAsJsonArray("under").forEach(x -> UNDER.add(x.getAsString()));
            for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("glows").entrySet()) GLOWS.put(e.getKey(), e.getValue().getAsInt());
            for (JsonElement e : o.getAsJsonArray("rows")) {
                JsonObject r = e.getAsJsonObject();
                List<String> parts = new ArrayList<>();
                if (r.has("parts")) r.getAsJsonArray("parts").forEach(x -> parts.add(x.getAsString()));
                String skin = r.has("skin") ? r.get("skin").getAsString() : "";
                OF.put(r.get("gene").getAsString(), new Look(skin, List.copyOf(parts), r.has("glow") ? r.get("glow").getAsString() : ""));
            }
        } catch (Exception e) {
            throw new IllegalStateException("data/genelooks.json: " + e.getMessage(), e);
        }
    }

    /** What of him is seen: the covers of his own skin, the lowest first; what is worn over his clothes; the parts; the glow. */
    record Shown(List<String> under, String over, Set<String> parts, String glow) {
        static final Shown NONE = new Shown(List.of(), "", Set.of(), "");
        boolean nothing() { return equals(NONE); }
    }

    static Shown of(Character c) {
        if (c == null) return Shown.NONE;
        String over = "", glow = "";
        int overAt = 99;
        java.util.TreeMap<Integer, String> under = new java.util.TreeMap<>(java.util.Comparator.reverseOrder());      // the outermost slot goes on last
        List<String> face = new ArrayList<>();
        Set<String> parts = new LinkedHashSet<>();
        for (Data.Gene g : c.tpl().genes()) {
            Look l = OF.get(g.name());
            if (l == null && !g.name().contains(" M")) continue;
            if (l == null) l = OF.get(g.name().substring(0, g.name().indexOf(" M")));   // a changed gene looks as the one it came from
            if (l == null) continue;
            parts.addAll(l.parts());
            if (GLOWS.getOrDefault(l.glow(), 0) > GLOWS.getOrDefault(glow, 0)) glow = l.glow();
            if (l.skin().isEmpty()) continue;
            int at = ORDER.indexOf(g.slot()) < 0 ? ORDER.size() : ORDER.indexOf(g.slot());
            if (WORN_OVER.containsKey(l.skin()) && at < overAt) { over = l.skin(); overAt = at; }
            if (!UNDER.contains(l.skin())) continue;
            if (FACE.contains(l.skin())) { if (!face.contains(l.skin())) face.add(l.skin()); }
            else under.putIfAbsent(at, l.skin());
        }
        face.sort(java.util.Comparator.comparingInt(FACE::indexOf));
        List<String> all = new ArrayList<>(new LinkedHashSet<>(under.values()));
        all.addAll(face);
        return all.isEmpty() && over.isEmpty() && parts.isEmpty() && glow.isEmpty() ? Shown.NONE : new Shown(List.copyOf(all), over, parts, glow);
    }

    // ------------------------------------------------------------------ on the player
    private static final class Worn { Shown shown = Shown.NONE; Figure figure; final Map<LookParts.Hung, ItemDisplay> parts = new HashMap<>(); boolean dressed; Location lit; }
    private static final Map<UUID, Worn> WORN = new HashMap<>();
    private static final Map<EquipmentSlot, Material> BASE = Map.of(EquipmentSlot.HEAD, Material.LEATHER_HELMET, EquipmentSlot.CHEST, Material.LEATHER_CHESTPLATE, EquipmentSlot.LEGS, Material.LEATHER_LEGGINGS, EquipmentSlot.FEET, Material.LEATHER_BOOTS);
    private static int ticks;

    static boolean thick(Shown s) { return s.under().stream().anyMatch(SkinPaint.THICK::containsKey); }

    static ItemStack layer(EquipmentSlot slot, String asset, Integer colour) {
        ItemStack it = new ItemStack(BASE.get(slot));
        Battle.cosmetic(() -> {
            if (colour != null) it.setData(DataComponentTypes.DYED_COLOR, DyedItemColor.dyedItemColor(Color.fromRGB(colour & 0xFFFFFF)));
            var eq = it.getData(DataComponentTypes.EQUIPPABLE);
            if (eq != null) it.setData(DataComponentTypes.EQUIPPABLE, eq.toBuilder().assetId(Key.key("falloutak", asset)).build());
        });
        return it;
    }

    /** Which slots show a skin now: the empty ones of those it is painted on. */
    static Map<EquipmentSlot, String> slots(Shown s, java.util.function.Predicate<EquipmentSlot> empty) {
        Map<EquipmentSlot, String> m = new LinkedHashMap<>();
        String on = WORN_OVER.getOrDefault(s.over(), "");
        if (on.contains("h") && empty.test(EquipmentSlot.HEAD)) m.put(EquipmentSlot.HEAD, s.over());
        if (on.contains("c") && empty.test(EquipmentSlot.CHEST)) m.put(EquipmentSlot.CHEST, s.over());
        if (on.contains("l") && empty.test(EquipmentSlot.LEGS)) m.put(EquipmentSlot.LEGS, s.over());
        if (on.contains("f") && empty.test(EquipmentSlot.FEET)) m.put(EquipmentSlot.FEET, s.over());
        return m;
    }

    /** His clothes over thick skin: which of them in which slot. */
    static Map<EquipmentSlot, Figure.Part> clothes(Shown s, Figure f, java.util.function.Predicate<EquipmentSlot> empty) {
        Map<EquipmentSlot, Figure.Part> m = new LinkedHashMap<>();
        if (f == null || s.under().stream().noneMatch(u -> SkinPaint.THICK.getOrDefault(u, false)) || s.under().stream().anyMatch(u -> !SkinPaint.THICK.getOrDefault(u, true))) return m;
        if (empty.test(EquipmentSlot.CHEST) && !SkinPaint.asset(f, Figure.Part.TOP).isEmpty()) m.put(EquipmentSlot.CHEST, Figure.Part.TOP);
        if (empty.test(EquipmentSlot.LEGS) && !SkinPaint.asset(f, Figure.Part.LEGS).isEmpty()) m.put(EquipmentSlot.LEGS, Figure.Part.LEGS);
        if (empty.test(EquipmentSlot.FEET)) m.put(EquipmentSlot.FEET, Figure.Part.FEET);
        return m;
    }

    /** Every tick from the plugin: the parts follow; once a second what he shows is looked at anew, his skins sent again (whoever came near has not had them). */
    static void tick(FalloutakPlugin pl) {
        if (!Items.drawingsOn) return;
        boolean second = ++ticks % 20 == 0;
        for (Player p : pl.getServer().getOnlinePlayers()) {
            Worn w = WORN.computeIfAbsent(p.getUniqueId(), k -> new Worn());
            if (second) {
                Character c = pl.characters.get(p.getUniqueId());
                boolean in = c != null && !c.away;      // away = /game off: the other Minecraft knows no gene and no figure of ours (the 253rd)
                w.shown = !in || c.dead ? Shown.NONE : of(c);
                if (in && c.figure == null) GeneSkins.begin(pl, p, c);
                w.figure = in ? c.figure : null;
                dress(p, w);
                GeneSkins.wear(pl, p, w.figure, w.shown);
            }
            follow(pl, p, w);
            if (ticks % 2 == 0) shine(p, w, second);
        }
        if (second) WORN.entrySet().removeIf(e -> { if (pl.getServer().getPlayer(e.getKey()) != null) return false; drop(e.getValue()); return true; });
    }

    private static void dress(Player p, Worn w) {
        java.util.function.Predicate<EquipmentSlot> empty = s -> p.getInventory().getItem(s).isEmpty();
        if (w.shown.over().isEmpty() && !thick(w.shown) && !w.dressed) return;
        Battle.cosmetic(() -> {
            Map<EquipmentSlot, String> m = slots(w.shown, empty);
            Map<EquipmentSlot, Figure.Part> cloth = clothes(w.shown, w.figure, empty);
            Map<EquipmentSlot, ItemStack> all = new HashMap<>();
            for (EquipmentSlot s : BASE.keySet()) all.put(s, m.containsKey(s) ? layer(s, "gene_" + m.get(s), null) : cloth.containsKey(s) ? layer(s, SkinPaint.asset(w.figure, cloth.get(s)), SkinPaint.assetColour(w.figure, cloth.get(s))) : p.getInventory().getItem(s));
            for (Player v : p.getTrackedBy()) if (!v.equals(p)) v.sendEquipmentChange(p, all);
            w.dressed = !m.isEmpty() || !cloth.isEmpty();
        });
    }

    /** Where a part hangs now: its own pivot, turned with his head round the neck, or on his back or his hips; what hangs from a knot (a ponytail) hangs down and never into his back when he looks up. */
    static Location at(Player p, LookParts.Hung h) {
        Location l = p.getLocation();
        boolean low = p.isSneaking(), back = h.where().equals("back") || h.where().equals("tail");
        if (back) {
            l.setYaw(Battle.orElse(p::getBodyYaw, l::getYaw));
            l.setPitch(0);
            return l.add(0, h.where().equals("tail") ? HIPS - (low ? CROUCH_HIPS : 0) : NECK - (low ? CROUCH_NECK : 0), 0);
        }
        float yaw = p.getEyeLocation().getYaw(), pitch = p.getEyeLocation().getPitch();
        double up = (h.y() + h.low() - 24) / 16 * SCALE, on = h.z() / 16 * SCALE, a = Math.toRadians(pitch), b = Math.toRadians(yaw), flat = up * Math.sin(a) + on * Math.cos(a);
        l.setYaw(yaw);
        l.setPitch(h.where().equals("hang") ? Math.max(0, pitch) : pitch);
        return l.add(-Math.sin(b) * flat, NECK - (low ? CROUCH_NECK : 0) + up * Math.cos(a) - on * Math.sin(a), Math.cos(b) * flat);
    }

    static boolean upright(Player p) {
        Pose o = Battle.orElse(p::getPose, () -> Pose.STANDING);
        return (o == Pose.STANDING || o == Pose.SNEAKING) && p.getGameMode() != GameMode.SPECTATOR && !p.isInvisible() && !p.isDead();
    }

    private static void follow(FalloutakPlugin pl, Player p, Worn w) {
        List<LookParts.Hung> want = upright(p) ? LookParts.all(w.figure, w.shown, !Battle.orElse(() -> p.getInventory().getItem(EquipmentSlot.HEAD).isEmpty(), () -> true)) : List.of();
        w.parts.entrySet().removeIf(e -> { if (want.contains(e.getKey()) && e.getValue().isValid() && e.getValue().getWorld().equals(p.getWorld())) return false; e.getValue().remove(); return true; });
        for (LookParts.Hung part : want) {
            Location to = at(p, part);
            ItemDisplay d = w.parts.get(part);
            if (d != null) { d.teleport(to); continue; }
            Battle.cosmetic(() -> w.parts.put(part, p.getWorld().spawn(to, ItemDisplay.class, x -> {
                ItemStack it = new ItemStack(Material.PAPER);
                it.setData(DataComponentTypes.ITEM_MODEL, Key.key("falloutak", part.model()));
                if (part.colour() != null) it.setData(DataComponentTypes.DYED_COLOR, DyedItemColor.dyedItemColor(Color.fromRGB(part.colour())));
                x.setItemStack(it);
                x.setPersistent(false);
                x.setTeleportDuration(1);
                x.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f((float) SCALE), new AxisAngle4f()));
                p.hideEntity(pl, x);
            })));
        }
    }

    // ------------------------------------------------------------------ the glow
    /** Where the light of a glow stands now: the air at his chest, where it is darker than his own light; null = nowhere (daylight, a lamp, water, a wall). */
    static Location light(Player p, String glow) {
        int own = GLOWS.getOrDefault(glow, 0);
        if (own == 0 || !upright(p)) return null;
        Block b = p.getLocation().add(0, 1, 0).getBlock();
        return b.getType().isAir() && Battle.orElse(b::getLightLevel, () -> (byte) 0) < own ? b.getLocation() : null;
    }

    private static List<Player> seeing(Player p) {
        List<Player> l = new ArrayList<>(Battle.orElse(p::getTrackedBy, Set::<Player>of));
        l.remove(p);
        l.add(p);
        return l;
    }

    /** The light goes with him: the new place lit before the old one is put back, so that nothing blinks; every second again, for whoever has come near. And a spark now and then for the others (before his own eyes they would only be in the way). */
    private static void shine(Player p, Worn w, boolean again) {
        Location to = light(p, w.shown.glow()), was = w.lit;
        if (to == null && was == null) return;
        boolean moved = !Objects.equals(to, was);
        if (to != null && (moved || again)) Battle.cosmetic(() -> {
            Light l = (Light) Material.LIGHT.createBlockData();
            l.setLevel(GLOWS.get(w.shown.glow()));
            for (Player v : seeing(p)) v.sendBlockChange(to, l);
        });
        if (was != null && moved) dim(seeing(p), was);
        w.lit = to;
        if (to != null && ticks % 8 == 0) Battle.cosmetic(() -> {
            for (Player v : seeing(p)) if (!v.equals(p)) v.spawnParticle(w.shown.glow().equals("gold") ? Particle.END_ROD : Particle.GLOW, p.getLocation().add(0, 1, 0), 1, 0.35, 0.5, 0.35, 0);
        });
    }

    /** What truly stands there, for those who were shown the light (only in that world: elsewhere the same place is another block). */
    private static void dim(List<Player> seen, Location at) {
        Battle.cosmetic(() -> { for (Player v : seen) if (v.getWorld().equals(at.getWorld())) v.sendBlockChange(at, at.getBlock().getBlockData()); });
    }

    private static void drop(Worn w) {
        for (ItemDisplay d : w.parts.values()) d.remove();
        w.parts.clear();
        if (w.lit != null && w.lit.getWorld() != null) dim(List.copyOf(w.lit.getWorld().getPlayers()), w.lit);
        w.lit = null;
    }

    /** The server stops, or he leaves. */
    static void clear(FalloutakPlugin pl) {
        for (Worn w : WORN.values()) drop(w);
        WORN.clear();
        for (Player p : pl.getServer().getOnlinePlayers()) GeneSkins.back(p);
    }

    /** He leaves the game ({@code /game off}): nothing of a gene stays on him, his own skin comes back at once. */
    static void off(Player p) {
        Worn w = WORN.get(p.getUniqueId());
        if (w != null) { w.shown = Shown.NONE; w.figure = null; dress(p, w); drop(w); }
        GeneSkins.back(p);
    }
    static void left(UUID id) { GeneSkins.left(id); Worn w = WORN.remove(id); if (w != null) drop(w); }

    private static final Map<String, String> NAMES = Map.ofEntries(Map.entry("green", "green skin"), Map.entry("red", "red skin"), Map.entry("pink", "pink skin"), Map.entry("pale", "a deadly pale skin"), Map.entry("slime", "slimy skin"), Map.entry("nettle", "nettle skin"),
            Map.entry("hide", "thick grey hide"), Map.entry("greasy", "oil that never dries"), Map.entry("dappled", "a dappled coat"), Map.entry("necrosis", "a ghoul's sores"), Map.entry("pattern", "blue stripes"), Map.entry("mask", "a raccoon's mask"), Map.entry("cheeks", "red cheeks"),
            Map.entry("slit", "yellow slit eyes"), Map.entry("white_hide", "white fur"));

    /** For the sheet: what of him anybody sees. */
    static String text(Character c) {
        Shown s = of(c);
        List<String> l = new ArrayList<>();
        if (!s.over().isEmpty()) l.add(s.over() + (WORN_OVER.get(s.over()).contains("l") ? " all over" : " on the arms"));
        for (String u : s.under()) if (!u.equals(s.over())) l.add(NAMES.getOrDefault(u, u.replace('_', ' ')));
        for (String p : s.parts()) l.add(p.startsWith("locks_") ? p.substring(6) + " hair" : p.replace('_', ' ').replace("head2", "a second head"));
        if (!s.glow().isEmpty()) l.add("a glow in the dark");
        return String.join(", ", l);
    }
}
