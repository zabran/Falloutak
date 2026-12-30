package cz.lollywood.falloutak;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * HIS OWN SKIN CHANGED BY A GENE (TODO 273; the 252nd, Marek 12-29: *"the lower layer should be skin and clothes should be above that"*). The client draws another player's skin only when Mojang's servers have signed it, so {@link SkinDye}'s picture goes to a signing service
 * (MineSkin's queue: {@code POST /v2/queue}, then its job asked until it is done), once for each skin and set of genes; the answer stays in {@value #FILE} for good. Only the picture is sent: no name of his, no account, unlisted.
 * <b>Only in the game</b> (the 253rd, Marek 12-30: *"yes, but it must only happen in fallouťák mode and on leaving it, the old skin must be returned"*): {@link #back} at {@code /game off}, when the gene is gone, when the server stops; the skin he came with is remembered from the
 * moment ours goes on, and whoever joins again comes with his own from Mojang. The settings ({@code gene-skins.sign}, {@code gene-skins.key-file}: a key in a file outside the plugin, read and never shown) can switch the signing off; what is signed already is worn either way.
 * Never put on in a fight: the change makes the clients load him anew.
 */
final class GeneSkins {
    private GeneSkins() {}

    static final String FILE = "gene-skins.json", SERVICE = "https://api.mineskin.org/v2/queue";
    /** A picture as the client takes it: its value and Mojang's signature. */
    record Signed(String value, String signature) {}

    /** Gets a picture signed: (the PNG, its arms three wide) -> the answer, or an exception. The tests put their own here. */
    interface Signer { Signed sign(byte[] png, boolean slim) throws Exception; }

    static Map<String, Signed> made = new TreeMap<>();
    static boolean on;
    static Signer signer;
    private static Path file;
    /** The skin he came with, by player; what he wears now ("" his own). */
    private static final Map<UUID, Signed> OWN = new HashMap<>();
    private static final Map<UUID, String> WEARS = new HashMap<>();
    /** Pictures under way, and those refused with the time they may be tried again. */
    private static final Set<String> AWAY = ConcurrentHashMap.newKeySet();
    private static final Map<String, Long> LATER = new ConcurrentHashMap<>();

    static void load(Path folder, FileConfiguration cfg) {
        file = folder.resolve(FILE);
        on = cfg.getBoolean("gene-skins.sign");      // the plugin's own settings say true
        String key = cfg.getString("gene-skins.key-file", "");
        signer = (png, slim) -> service(png, slim, key);
        made = new TreeMap<>();
        try {
            if (Files.exists(file)) made.putAll(new Gson().fromJson(Files.readString(file), new TypeToken<TreeMap<String, Signed>>() {}.getType()));
        } catch (Exception e) { Menus.tellGm(FILE + " cannot be read: " + e.getMessage()); }
    }

    private static void save() {
        if (file == null) return;
        try { Files.writeString(file, new GsonBuilder().setPrettyPrinting().create().toJson(made)); } catch (Exception e) { Menus.tellGm(FILE + " not written: " + e.getMessage()); }
    }

    // ------------------------------------------------------------------ the picture's address, its key
    /** The address of a skin in its property's value, and whether its arms are three wide; null = none. */
    record Where(String url, boolean slim) {}
    static Where where(String value) {
        try {
            JsonObject s = JsonParser.parseString(new String(Base64.getDecoder().decode(value), StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject("textures").getAsJsonObject("SKIN");
            String url = s.get("url").getAsString().replaceFirst("^http:", "https:");
            if (!url.startsWith("https://textures.minecraft.net/texture/")) return null;      // nowhere else do we fetch from
            return new Where(url, s.has("metadata") && s.getAsJsonObject("metadata").has("model") && s.getAsJsonObject("metadata").get("model").getAsString().equals("slim"));
        } catch (Exception e) { return null; }
    }

    /** One skin with one set of genes: the picture's own name (a hash) and the covers with what they look like today, so that a cover painted anew is made anew. */
    static String key(Where w, List<String> under) {
        try {
            MessageDigest d = MessageDigest.getInstance("SHA-1");
            for (String u : under) { try (var in = GeneSkins.class.getResourceAsStream("/data/skins/" + u + ".png")) { if (in != null) d.update(in.readAllBytes()); } }
            return w.url().substring(w.url().lastIndexOf('/') + 1) + "|" + String.join(",", under) + "|" + HexFormat.of().formatHex(d.digest()).substring(0, 8);
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    // ------------------------------------------------------------------ on him
    /** Once a second for every player: {@code under} the covers his genes ask for, the lowest first. */
    static void wear(FalloutakPlugin pl, Player p, List<String> under) {
        UUID id = p.getUniqueId();
        String now = WEARS.getOrDefault(id, "");
        if (under.isEmpty() && now.isEmpty()) return;
        if (pl.battle.inBattle(p)) return;      // (nobody leaves the game in rounds: Saves)
        if (under.isEmpty()) { back(p); return; }
        if (now.isEmpty()) { Signed s = reads.apply(p); if (s == null || made.containsValue(s)) return; OWN.put(id, s); }      // never one of ours for his own
        Signed own = OWN.get(id);
        Where w = own == null ? null : where(own.value());
        if (w == null) return;
        String key = key(w, under);
        if (key.equals(now)) return;
        Signed is = made.get(key);
        if (is != null) { puts.accept(p, is); WEARS.put(id, key); return; }
        if (!now.isEmpty()) { puts.accept(p, own); WEARS.remove(id); }      // another gene now: his own skin until the new picture is there
        if (!on || LATER.getOrDefault(key, 0L) > System.currentTimeMillis() || !AWAY.add(key)) return;
        List<String> covers = List.copyOf(under);
        pl.getServer().getScheduler().runTaskAsynchronously(pl, () -> {
            try {
                Signed s = make(fetch(w.url()), w.slim(), covers);
                pl.getServer().getScheduler().runTask(pl, () -> { made.put(key, s); save(); });
            } catch (Exception e) {
                LATER.put(key, System.currentTimeMillis() + 10 * 60_000L);
                String why = e.getMessage();
                pl.getServer().getScheduler().runTask(pl, () -> Menus.tellGm("a gene's skin was not signed (again in ten minutes): " + why));
            } finally { AWAY.remove(key); }
        });
    }

    static Signed make(BufferedImage own, boolean slim, List<String> under) throws Exception {
        List<SkinDye.Cover> c = new ArrayList<>();
        for (String u : under) { SkinDye.Cover k = SkinDye.cover(u); if (k != null) c.add(k); }
        BufferedImage o = SkinDye.dye(own, slim, c);
        if (o == null) throw new IllegalStateException("no skin picture");
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        ImageIO.write(o, "png", b);
        return signer.sign(b.toByteArray(), slim);
    }

    /** His own skin again, if he wears one of ours. */
    static void back(Player p) {
        UUID id = p.getUniqueId();
        if (WEARS.remove(id) != null) puts.accept(p, OWN.get(id));
        OWN.remove(id);
    }

    /** How his skin is read and put on: the game's way; the tests' own. */
    static java.util.function.Function<Player, Signed> reads = GeneSkins::own;
    static java.util.function.BiConsumer<Player, Signed> puts = GeneSkins::put;

    private static Signed own(Player p) {
        return Battle.orElse(() -> { for (ProfileProperty x : p.getPlayerProfile().getProperties()) if (x.getName().equals("textures")) return new Signed(x.getValue(), x.getSignature()); return null; }, () -> null);
    }

    private static void put(Player p, Signed s) {
        if (s == null) return;
        Battle.cosmetic(() -> {
            PlayerProfile f = p.getPlayerProfile();
            f.setProperty(new ProfileProperty("textures", s.value(), s.signature()));
            p.setPlayerProfile(f);
        });
    }

    static void left(UUID id) { OWN.remove(id); WEARS.remove(id); }
    static String wears(UUID id) { return WEARS.getOrDefault(id, ""); }

    // ------------------------------------------------------------------ outside
    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).followRedirects(HttpClient.Redirect.NORMAL).build();

    private static BufferedImage fetch(String url) throws Exception {
        HttpResponse<byte[]> r = HTTP.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(20)).header("User-Agent", "minecraft-server-skins/1.0").build(), HttpResponse.BodyHandlers.ofByteArray());
        if (r.statusCode() != 200) throw new IllegalStateException("his skin: HTTP " + r.statusCode());
        return ImageIO.read(new ByteArrayInputStream(r.body()));
    }

    static String body(byte[] png, boolean slim) {
        JsonObject o = new JsonObject();
        o.addProperty("url", "data:image/png;base64," + Base64.getEncoder().encodeToString(png));
        o.addProperty("variant", slim ? "slim" : "classic");
        o.addProperty("visibility", "unlisted");
        return o.toString();
    }

    /** The answer's skin once the job is done; null = not yet. */
    static Signed answer(String json) {
        JsonObject o = JsonParser.parseString(json).getAsJsonObject();
        if (o.has("skin") && o.get("skin").isJsonObject()) {
            JsonObject d = o.getAsJsonObject("skin").getAsJsonObject("texture").getAsJsonObject("data");
            return new Signed(d.get("value").getAsString(), d.get("signature").getAsString());
        }
        String status = o.has("job") ? o.getAsJsonObject("job").get("status").getAsString() : "failed";
        if (status.equals("failed")) throw new IllegalStateException("the service: " + (o.has("errors") ? o.get("errors") : "failed"));
        return null;
    }

    private static Signed service(byte[] png, boolean slim, String keyFile) throws Exception {
        String key = keyFile.isBlank() || !Files.exists(Path.of(keyFile)) ? "" : Files.readString(Path.of(keyFile)).strip();
        HttpResponse<String> r = HTTP.send(ask(SERVICE, key).header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body(png, slim))).build(), HttpResponse.BodyHandlers.ofString());
        if (r.statusCode() / 100 != 2) throw new IllegalStateException("the service: HTTP " + r.statusCode());
        Signed s = answer(r.body());
        if (s != null) return s;
        String job = JsonParser.parseString(r.body()).getAsJsonObject().getAsJsonObject("job").get("id").getAsString();
        for (int i = 0; i < 40; i++) {
            Thread.sleep(3000);
            r = HTTP.send(ask(SERVICE + "/" + job, key).GET().build(), HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() / 100 != 2) throw new IllegalStateException("the service: HTTP " + r.statusCode());
            s = answer(r.body());
            if (s != null) return s;
        }
        throw new IllegalStateException("the service: no answer in two minutes");
    }

    private static HttpRequest.Builder ask(String url, String key) {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30)).header("User-Agent", "minecraft-server-skins/1.0").header("Accept", "application/json");
        return key.isEmpty() ? b : b.header("Authorization", "Bearer " + key);
    }
}
