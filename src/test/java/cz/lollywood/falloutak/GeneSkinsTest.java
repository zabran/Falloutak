package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The signing of a dyed skin (the 252nd): what is sent, what comes back, and that it is off unless the server's settings say so. */
class GeneSkinsTest extends MockGame {
    static String value(String url, boolean slim) {
        return Base64.getEncoder().encodeToString(("{\"textures\":{\"SKIN\":{\"url\":\"" + url + "\"" + (slim ? ",\"metadata\":{\"model\":\"slim\"}" : "") + "}}}").getBytes(StandardCharsets.UTF_8));
    }

    /** RULED 12-30: *"yes"*; an owner may switch it off. */
    @Test
    void onByTheSettingsAndCanBeSwitchedOff() {
        var own = org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(new java.io.File("src/main/resources/config.yml"));
        GeneSkins.load(plugin.getDataFolder().toPath(), own);
        assertTrue(GeneSkins.on);
        own.set("gene-skins.sign", false);
        GeneSkins.load(plugin.getDataFolder().toPath(), own);
        assertFalse(GeneSkins.on);
    }

    /** RULED 12-30: *"it must only happen in fallouťák mode and on leaving it, the old skin must be returned"*; the 256th: his own skin is not worn in the game at all. */
    @Test
    void onlyInTheGameAndHisOwnComesBack() {
        var p = player(0.5, 0.5, false);
        var reads = GeneSkins.reads; var puts = GeneSkins.puts; boolean was = Items.drawingsOn;
        GeneSkins.Signed own = new GeneSkins.Signed(value("http://textures.minecraft.net/texture/his", false), "mojang"), plain = new GeneSkins.Signed("plain", "signed"), green = new GeneSkins.Signed("green", "signed");
        GeneSkins.Signed[] wears = {own};
        GeneSkins.reads = q -> wears[0];
        GeneSkins.puts = (q, s) -> wears[0] = s;
        Items.drawingsOn = true;
        try {
            GeneSkins.on = false;
            Character c = plugin.character(p);
            c.figure = Figure.plain("a test");
            GeneSkins.made = new java.util.TreeMap<>(java.util.Map.of(GeneSkins.key(c.figure, List.of()), plain, GeneSkins.key(c.figure, List.of("green")), green));
            for (int i = 0; i < 40; i++) GeneLooks.tick(plugin);
            assertEquals(plain, wears[0], "in the game the look he made");
            c.therapies.add(new Character.Therapy("Green skin", 0, 0, "on", "a test"));
            for (int i = 0; i < 40; i++) GeneLooks.tick(plugin);
            assertEquals(green, wears[0], "with his gene on it");
            c.figure.narrow = !c.figure.narrow;
            for (int i = 0; i < 40; i++) GeneLooks.tick(plugin);
            assertEquals(green, wears[0], "until another is signed he keeps what he wears");
            plugin.saves.command(p, new String[]{"off"});
            assertEquals(own, wears[0], "/game off: his own at once");
            for (int i = 0; i < 40; i++) GeneLooks.tick(plugin);
            assertEquals(own, wears[0], "and it stays his");
            plugin.saves.command(p, new String[]{"on"});
            plugin.character(p).figure = Figure.plain("a test");
            for (int i = 0; i < 40; i++) GeneLooks.tick(plugin);
            assertNotEquals(own, wears[0], "back in the game");
            GeneLooks.clear(plugin);
            assertEquals(own, wears[0], "the server stops");
            wears[0] = green;
            GeneSkins.wear(plugin, p, plugin.character(p).figure, GeneLooks.Shown.NONE);
            GeneSkins.back(p);
            assertEquals(green, wears[0], "one of ours is never taken for his own");
        } finally { GeneSkins.reads = reads; GeneSkins.puts = puts; GeneSkins.made = new java.util.TreeMap<>(); GeneLooks.clear(plugin); Items.drawingsOn = was; }
    }

    @Test
    void aSkinIsFetchedFromMojangAlone() {
        GeneSkins.Where w = GeneSkins.where(value("http://textures.minecraft.net/texture/abc123", true));
        assertEquals("https://textures.minecraft.net/texture/abc123", w.url());
        assertTrue(w.slim());
        assertFalse(GeneSkins.where(value("http://textures.minecraft.net/texture/abc123", false)).slim());
        assertNull(GeneSkins.where(value("http://evil.example/texture/abc123", false)));
        assertNull(GeneSkins.where("rubbish"));
        Figure f = Figure.plain("x");
        String k = GeneSkins.key(f, List.of("fur", "slit"));
        assertTrue(k.startsWith(f.code() + "|fur,slit|"), k);
        assertNotEquals(k, GeneSkins.key(f, List.of("fur")), "other genes, another picture");
    }

    /** Only the picture goes out, and what comes back is read as the service answered on 12-29. */
    @Test
    void onlyThePictureGoesOut() throws Exception {
        String b = GeneSkins.body(new byte[]{1, 2, 3}, true);
        assertEquals("{\"url\":\"data:image/png;base64,AQID\",\"variant\":\"slim\",\"visibility\":\"unlisted\"}", b);
        assertNull(GeneSkins.answer("{\"success\":true,\"job\":{\"id\":\"1\",\"status\":\"waiting\"}}"));
        assertEquals(new GeneSkins.Signed("v", "s"), GeneSkins.answer("{\"success\":true,\"job\":{\"id\":\"1\",\"status\":\"completed\"},\"skin\":{\"texture\":{\"data\":{\"value\":\"v\",\"signature\":\"s\"}}}}"));
        assertThrows(IllegalStateException.class, () -> GeneSkins.answer("{\"success\":false,\"errors\":[{\"code\":\"x\"}]}"));
        int[] sent = {0};
        GeneSkins.signer = (png, slim) -> { sent[0] = png.length; return new GeneSkins.Signed("v", slim ? "slim" : "wide"); };
        Figure f = Figure.plain("x");
        f.narrow = false;
        assertEquals("wide", GeneSkins.make(f, new GeneLooks.Shown(List.of("fur", "slit"), "", java.util.Set.of(), "")).signature());
        assertTrue(sent[0] > 500);
    }
}
