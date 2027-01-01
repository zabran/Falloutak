package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/** TODO 21 (RULED 11-28; round 5: *"I hope these will be later automated as well."*): the eurekas that are deeds, seen where they happen. */
class DeedsTest extends MockGame {
    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.weather = "clear"; Travel.weatherSet = true; plugin.production.research.clear(); }

    @AfterEach
    void off() {
        Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); Travel.weatherSet = false;
        plugin.production.research.clear();
    }

    private double eureka(String card) { Research.Project p = plugin.production.research.get(card); return p == null ? 0 : p.eureka; }

    @Test
    void theDeedsArePreparedInTheData() {
        Set<String> deeds = Research.CARDS.values().stream().filter(c -> c.eureka != null && c.eureka.kind.equals("deed")).map(c -> c.id).collect(Collectors.toSet());
        assertEquals(Set.of("plate-press", "stock-removal", "bullet-moulds", "implant-salvage", "immunosuppressants", "electric-fences", "floodlights-and-sensors", "hedgerows",
                "filter-ventilation", "lockups", "libraries", "radio", "timber-towers",   // the last: a raid nobody saw (TODO 280)
                "control-systems", "the-fleet", "machine-vision", "forecasts", "work-robots", "a-mind-of-its-own"), deeds);   // TODO 295
        Production pr = new Production();
        List<String> out = new ArrayList<>();
        Research.deed(pr, "stock-removal", 2, out);
        assertTrue(out.isEmpty());
        assertTrue(Research.eurekaLine(pr, Research.CARDS.get("stock-removal"), null).contains("2 of 3"));
        Research.deed(pr, "stock-removal", 1, out);
        assertTrue(out.get(0).startsWith("Research: Stock removal: its eureka met"), out.toString());
        Research.deed(pr, "stock-removal", 1, out);
        assertEquals(1, out.size(), "once");
        Research.deed(pr, "water-wheel", 1, out);
        assertEquals(1, out.size(), "the GM's own stays his");
    }

    /** A fight: the first shot, the plate that saved him, three beaten by hand. */
    @Test
    void whatAFightTeaches() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("raiders:pond"), "fight", 1), true));
        Travel.sceneTerrain = "field";
        String said = Travel.battleMap(plugin, p, Arena.Mode.AMBUSH);
        assertFalse(said.startsWith("!"), said);
        Battle.State s = plugin.battle.state(p);
        Location from = p.getLocation().clone().add(0, 0, 5);
        s.legs.clear(); s.legs.add(new Battle.Leg(0, p.getLocation().toBlockLocation()));
        Battle.Weapon rifle = Battle.GEAR.get("Hunting rifle");
        c.armour.clear();
        for (int k = 0; k < 30; k++) { c.hp = 8; c.dead = false; plugin.battle.roundsOnPlayer(p, s, c, from, rifle, 1, 1, Rules.Part.TORSO, false, 0, new StringBuilder()); }
        assertEquals(0, eureka("plate-press"), "no plate, no lesson");
        for (String slot : List.of("Chest", "Head", "Legs")) c.armour.put(slot, new Character.Worn("Combat Armor 2040s", slot, 100));
        assertTrue(Research.plated(c, Rules.Part.TORSO), c.armour.toString());
        for (int k = 0; k < 200 && eureka("plate-press") == 0; k++) { c.hp = 8; c.dead = false; plugin.battle.roundsOnPlayer(p, s, c, from, rifle, 1, 1, Rules.Part.TORSO, false, 0, new StringBuilder()); }
        assertEquals(20, eureka("plate-press"));
    }

    @Test
    void aBookReadAndAGraftsFirstMonth() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        Production pr = plugin.production;
        assertTrue(Hauls.found(pr, "Rivers of Moravia", Hauls.XP, "", 1, 1, false).contains("book"));
        assertFalse(Hauls.read(pr, p, c, "Rivers of Moravia").startsWith("!"));
        assertEquals(20, eureka("libraries"));
        c.effects.removeIf(e -> e.slot().equals("limb:left_arm"));
        c.fitLimb("left_arm", "missing");
        assertNull(c.graft("arm", c.bloodGroup(new Random(1)), "left_arm", new Random(1)));
        c.dose(Data.CHEMS.get("Tacrolimus"), new Random(2));
        int at = 0;
        for (int h = 1; h <= 800 && at == 0; h++) {
            c.graftHour(new Random() { @Override public int nextInt(int n) { return n - 1; } });
            if (c.graftMonth()) at = h;
        }
        assertEquals(720, at, "its first month");
    }
}
