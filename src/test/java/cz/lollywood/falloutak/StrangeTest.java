package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** TODO 84 (Marek 11-30: *"Other smaller gaps go onto TODO."*): what the anomalies only told: the tell's look, the throw's landing, the heat's cooking-off, the torn weapon, the echo's walk, the radio ghost, five artifacts. */
class StrangeTest extends MockGame {
    /** Rolls these d100 (a call for nextInt(100) gives roll - 1), and the middle of everything else. */
    static Random d100(int... rolls) {
        return new Random(1) {
            int k;
            @Override public int nextInt(int n) { return n == 100 ? rolls[Math.min(k++, rolls.length - 1)] - 1 : super.nextInt(n); }
        };
    }

    private String weather;

    @BeforeEach
    void clear() { weather = Travel.weather; Travel.weather = "clear"; }

    @AfterEach
    void back() { Travel.weather = weather; Feats.dice = Feats.SILENT; }

    private Zones.Zone put(PlayerMock p, String kind, double r) {
        Location at = p.getLocation().add(0, 0.5, 0);
        return plugin.zones.anomaly(at, r, kind);
    }

    private static String made(String name) { return Items.madeId(Production.DESIGNS.values().stream().filter(d -> d.name.equals(name)).findFirst().orElseThrow()); }

    @Test
    void theNightTheFogRunningAndAFightHideTheTell() {
        assertEquals(0, Strange.murk(12, "clear", false, false, false));
        assertEquals(0, Strange.murk(12, "rain", false, false, false), "rain hides nothing of it");
        assertEquals(20, Strange.murk(1, "clear", false, false, false));
        assertEquals(0, Strange.murk(1, "clear", true, false, false), "a lamp");
        assertEquals(60, Strange.murk(1, "fog", false, true, false));
        assertEquals(0, Strange.need(0));
        assertEquals(60, Strange.need(20));
        assertEquals(140, Strange.need(60));
        Character c = AnomaliesTest.human();
        assertEquals(c.skill("Survival") + 10, Strange.eye(c, false), 1e-9);
        assertEquals(Strange.eye(c, false) + 30, Strange.eye(c, true), 1e-9, "stooped and slow");
    }

    @Test
    void byDayAnybodySeesItByNightByOneLook() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        Zones.Zone z = put(p, "heat", 2);
        p.teleport(p.getLocation().add(8, 0, 0));
        Strange s = plugin.anomalies.strange;
        c.setTimeOfDay(12);
        assertTrue(s.sees(p, c, z, d100(100)), "by day, walking");
        s.far(p, z);
        Travel.weather = "fog";
        p.setSprinting(true);
        assertFalse(s.sees(p, c, z, d100(100)), "missed");
        assertFalse(s.sees(p, c, z, d100(1)), "one look");
        p.setSprinting(false);
        assertTrue(s.sees(p, c, z, d100(1)), "he slows down and looks again");
        assertTrue(s.sees(p, c, z, d100(100)), "seen is seen");
        s.far(p, z);
        p.teleport(p.getLocation().add(20, 0, 0));
        assertFalse(s.sees(p, c, z, d100(1)), "too far in the fog");
        Travel.weather = "clear";
    }

    @Test
    void theThrowLandsByTheFallsLaw() {
        Character c = AnomaliesTest.human();
        c.hp = c.hpMax();
        String r = Anomalies.hit(c, Anomalies.KINDS.get("throw"), new Random(4));
        assertTrue(r.matches("(?s).*thrown \\d+ blocks.*"), r);
        int far = Integer.parseInt(c.anomalyFx.substring(6));
        assertTrue(far >= 2 && far <= 12);
        assertEquals(Rules.fallDice(far) > 0, r.contains("A fall of " + far + " blocks"), r);
        PlayerMock p = player();
        Location was = p.getLocation().clone();
        plugin.battle.thrown(p, was.clone().add(-1, 0, 0), 5);
        assertEquals(5, p.getLocation().getX() - was.getX(), 1e-6);
    }

    @Test
    void whatHeCarriesCooksOffInTheThirdRound() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        Zones.Zone z = put(p, "heat", 3);
        String frag = made("Frag grenade");
        ItemStack it = Items.make(frag, 2);
        assertNotNull(it, frag);
        p.getInventory().addItem(it);
        assertEquals(1, Strange.cooks(Items.id(it)));
        assertEquals(2, Strange.cooks(Items.storeId("Fuel", 2, 1, "Fuel")));
        assertEquals(0, Strange.cooks("gear:Stimpak"));
        Strange s = plugin.anomalies.strange;
        assertTrue(s.round(p, c, z, d100(50)).contains("2 rounds more"));
        assertTrue(s.round(p, c, z, d100(50)).contains("one round more"));
        int hp = c.hp;
        String r = s.round(p, c, z, d100(50));
        assertTrue(r.startsWith("WHAT YOU CARRY GOES OFF: the explosives hit for"), r);
        assertTrue(c.hp < hp);
        assertEquals(0, Items.carried(p).getOrDefault(Items.id(it), 0));
        assertEquals("", s.round(p, c, z, d100(50)), "nothing left to burn");
        assertEquals(0, c.heatRounds);
    }

    @Test
    void theMagnetTearsSteelNotTitaniumNorTheLodestones() {
        assertTrue(Strange.steel("Machete", "Swords") && Strange.steel("9mm pistol", "Guns"));
        for (String[] x : new String[][]{{"Titanium knife", "Knives"}, {"Crossbow", "Bows"}, {"Brass knuckles", "Unarmed"}, {"Bone knife", "Knives"}, {"Sharpened stick", "Spears"}, {"Club", "Hammers"}}) assertFalse(Strange.steel(x[0], x[1]), x[0]);
        PlayerMock p = player();
        Character c = plugin.character(p);
        Zones.Zone z = put(p, "magnet", 5);
        ItemStack it = Items.make(made("Machete"), 1);
        p.getInventory().setItemInMainHand(it);
        assertEquals(Anomalies.HAUL + 10 * 5, Anomalies.deep(z, p.getLocation()), "at its heart");
        Strange s = plugin.anomalies.strange;
        c.effects.add(new Character.Effect("Artifact", "artifact", "artifact:Lodestone", false, new int[7], new java.util.HashMap<>(), 1e6, null, 100));
        assertEquals("", s.round(p, c, z, d100(100)));
        c.effects.removeIf(e -> e.slot().equals("artifact:Lodestone"));
        String r = s.round(p, c, z, d100(100));
        assertTrue(r.startsWith("the magnet tears the Machete from your hand"), r);
        assertTrue(p.getInventory().getItemInMainHand().getType().isAir());
        assertTrue(p.getWorld().getEntities().stream().anyMatch(e -> e instanceof org.bukkit.entity.Item), "it hangs at its heart");
        c.anomaly = "growth";
        assertEquals(2, Strange.mire(c));
        c.anomaly = "magnet";
        assertEquals(1, Strange.mire(c), "no power armour on him");
        c.anomaly = "";
    }

    @Test
    void theFrostBitesBareHandsOnSteel() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        Zones.Zone z = put(p, "cold", 3);
        assertEquals("", plugin.anomalies.strange.round(p, c, z, d100(50)), "nothing in the hand");
        p.getInventory().setItemInMainHand(Items.make(made("Machete"), 1));
        double pain = c.survival.getOrDefault(Rules.Stat.PAIN, 0.0);
        assertTrue(plugin.anomalies.strange.round(p, c, z, d100(50)).contains("frost"));
        assertEquals(pain + Strange.BITE, c.survival.get(Rules.Stat.PAIN), 1e-9);
    }

    @Test
    void theEchoWalksHimAstrayUnlessHeIsLedOrDeaf() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        Zones.Zone z = put(p, "echo", 4);
        Strange s = plugin.anomalies.strange;
        Location was = p.getLocation().clone();
        if (c.skill("Survival") < Strange.VOICES) {
            String r = s.round(p, c, z, d100(100));
            assertTrue(r.contains("the wrong way") || r.contains("into a wall"), r);
            assertTrue(p.getLocation().distance(was) <= Strange.ASTRAY + 0.01);
        }
        c.effects.add(new Character.Effect("sure", "test", "test", false, new int[7], new java.util.HashMap<>(java.util.Map.of("skill:Survival", 200.0)), 1e6, null, 100));
        assertEquals("", s.round(p, c, z, d100(100)), "sure of himself");
    }

    @Test
    void theRadioGhostDrainsAndIsolationOrTheSwitchKeepsItOut() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        Zones.Zone z = put(p, "radio", 4);
        Character.Effect eye = new Character.Effect("Cyber Eyes · Tier III", "implant", "implant:eyes#1", true, new int[7], new java.util.HashMap<>(), 0, null, 100);
        c.effects.removeIf(e -> e.source().equals("implant"));
        c.effects.add(eye);
        Random one = new Random(1) { @Override public int nextInt(int n) { return 0; } };
        String r = plugin.anomalies.strange.round(p, c, z, one);
        assertTrue(r.contains("Cyber Eyes goes off until mended"), r);
        assertTrue(c.implantsOff.contains(eye) && !c.effects.contains(eye));
        c.electronicsOff = true;
        assertTrue(Strange.shielded(c));
        assertEquals("", plugin.anomalies.strange.round(p, c, z, one));
        assertNull(Anomalies.insideEffect(c, "radio"), "nothing plays");
        c.electronicsOff = false;
        assertNotNull(Anomalies.insideEffect(c, "radio"));
    }

    private static Character with(String artifact) {
        Character c = AnomaliesTest.human();
        c.belt(java.util.Set.of(artifact), true);
        return c;
    }

    @Test
    void theArtifactsDoWhatTheySay() {
        Character f = with("Float"), plain = AnomaliesTest.human();
        assertTrue(Part3.fall(f, 6, new Random(1)).contains("the float carries you down"));
        assertTrue(Part3.fall(plain, 6, new Random(1)).contains("1d6"));
        assertTrue(Part3.fall(f, 9, new Random(1)).contains("A fall of 6 blocks"));
        Character shell = with("Shell");
        double d0 = plain.sleepDebt, d1 = shell.sleepDebt;
        plain.sleptToday = shell.sleptToday = 0;
        plain.sleepDay(); shell.sleepDay();
        assertEquals(1, (shell.sleepDebt - d1) - (plain.sleepDebt - d0), 1e-9, "nightmares");
        assertEquals(0.5, with("Glass slug").other("armour_wear"), 1e-9);
        Character coil = with("Spark coil");
        assertEquals(1, Strange.recharged(coil, 2));
        assertEquals(2, Strange.recharged(coil, 2), "one a day");
        coil.clock += 24;
        assertEquals(0, Strange.recharged(coil, 1));
        assertEquals(1, Strange.recharged(plain, 1));
        Character crystal = with("Crystal");
        int dark = 0;
        for (int i = 0; i < 600; i++) { if (Strange.dark(crystal)) dark++; crystal.clock += 24; }
        assertEquals(100, dark, 30, "one day in six");
        assertFalse(Strange.dark(plain));
    }

    @Test
    void theLodestonesNutFindsTheNearest() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        Location at = p.getLocation().add(0, 0.5, 6);
        Zones.Zone z = plugin.zones.anomaly(at, 2, "lift");
        p.setRotation(180, 0);   // he looks the other way
        assertTrue(plugin.anomalies.throwNut(p).contains("nothing there"));
        c.effects.add(new Character.Effect("Artifact", "artifact", "artifact:Lodestone", false, new int[7], new java.util.HashMap<>(), 1e6, null, 100));
        String r = plugin.anomalies.throwNut(p);
        assertTrue(r.contains("sets off"), r);
        assertTrue(z.spentUntil > 0);
    }
}
