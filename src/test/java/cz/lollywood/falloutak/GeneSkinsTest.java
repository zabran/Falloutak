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

    /** RULED 12-30: *"it must only happen in fallouťák mode and on leaving it, the old skin must be returned"*. */
    @Test
    void onlyInTheGameAndHisOwnComesBack() {
        var p = player(0.5, 0.5, false);
        var reads = GeneSkins.reads; var puts = GeneSkins.puts; boolean was = Items.drawingsOn;
        GeneSkins.Signed own = new GeneSkins.Signed(value("http://textures.minecraft.net/texture/his", false), "mojang"), ours = new GeneSkins.Signed("green", "signed");
        GeneSkins.Signed[] wears = {own};
        GeneSkins.reads = q -> wears[0];
        GeneSkins.puts = (q, s) -> wears[0] = s;
        Items.drawingsOn = true;
        try {
            GeneSkins.on = false;
            GeneSkins.made = new java.util.TreeMap<>(java.util.Map.of(GeneSkins.key(GeneSkins.where(own.value()), List.of("green")), ours));
            Character c = plugin.character(p);
            c.therapies.add(new Character.Therapy("Green skin", 0, 0, "on", "a test"));
            for (int i = 0; i < 40; i++) GeneLooks.tick(plugin);
            assertEquals(ours, wears[0], "in the game");
            plugin.saves.command(p, new String[]{"off"});
            assertEquals(own, wears[0], "/game off: his own at once");
            for (int i = 0; i < 40; i++) GeneLooks.tick(plugin);
            assertEquals(own, wears[0], "and it stays his");
            plugin.saves.command(p, new String[]{"on"});
            plugin.character(p).therapies.add(new Character.Therapy("Green skin", 0, 0, "on", "a test"));
            for (int i = 0; i < 40; i++) GeneLooks.tick(plugin);
            assertEquals(ours, wears[0], "back in the game");
            GeneLooks.clear(plugin);
            assertEquals(own, wears[0], "the server stops");
            wears[0] = ours;
            GeneSkins.wear(plugin, p, List.of("fur"));
            GeneSkins.back(p);
            assertEquals(ours, wears[0], "one of ours is never taken for his own");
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
        String k = GeneSkins.key(w, List.of("fur", "slit"));
        assertTrue(k.startsWith("abc123|fur,slit|"), k);
        assertNotEquals(k, GeneSkins.key(w, List.of("fur")), "other genes, another picture");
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
        assertEquals("wide", GeneSkins.make(SkinDyeTest.man("pond_1"), false, List.of("fur", "slit")).signature());
        assertTrue(sent[0] > 500);
    }
}
