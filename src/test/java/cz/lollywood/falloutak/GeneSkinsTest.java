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

    @Test
    void offUnlessTheSettingsSaySo() {
        GeneSkins.load(plugin.getDataFolder().toPath(), plugin.getConfig());
        assertFalse(GeneSkins.on);
        assertFalse(new org.bukkit.configuration.file.YamlConfiguration().getBoolean("gene-skins.sign", false));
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
