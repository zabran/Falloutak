package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.Material;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 110 (Marek 12-12, 18th: *"it should be either part of that map, or some addable schematics with just a few variants of camp. For
 * bases, these could be prepared locations."*): the camps' layouts, a camp on the battle map, the bases' prepared sites.
 */
class CampsTest extends MockGame {

    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); plugin.chests.store.sites.clear(); }

    @Test
    void everyLayoutStandsOnTheGroundWithOneOwnedChest() {
        int cx = 200;
        for (String layout : Camps.LAYOUTS.keySet()) {
            List<Location> c = Camps.pitch(plugin, world, cx, 3, 0, layout, 2, "the raiders");
            assertEquals(1, c.size(), layout + ": one chest");
            assertEquals(Material.CHEST, c.get(0).getBlock().getType());
            assertEquals(4, c.get(0).getBlockY(), layout + ": on the ground (stone to y 3)");
            Chests.Owned o = plugin.chests.store.chests.get(Chests.key(c.get(0)));
            assertNotNull(o, layout + ": owned");
            assertEquals("camp", o.kind);
            assertEquals("the raiders", o.owner);
            assertEquals(Material.CAMPFIRE, world.getBlockAt(cx, 4, 0).getType(), layout + ": its fire in the middle");
            cx += 40;
        }
    }

    @Test
    void theMapsTerrainPicksTheCamp() {
        assertEquals("tents", Camps.layoutFor("field"));
        assertEquals("lean-to", Camps.layoutFor("forest"));
        assertEquals("ruin", Camps.layoutFor("town"));
        assertEquals("wreck", Camps.layoutFor("road"));
        assertEquals("tents", Camps.layoutFor(null));
    }

    @Test
    void aCampOnTheMapLeavesTheEnemiesSpotsTheyCanStandOn() {
        List<Arena.Spot> far = new ArrayList<>();
        for (int x = 290; x <= 310; x++) for (int z = -10; z <= 10; z += 2) far.add(new Arena.Spot(x, 4, z));
        Arena.Layout lay = new Arena.Layout("field", 250, -64, 128, List.of(), List.of(), far, List.of(), 3, 40);
        plugin.chests.store.chests.put(Chests.key(world.getName(), 300, 4, 30), new Chests.Owned());   // the last fight's chest on this map
        plugin.chests.store.chests.get(Chests.key(world.getName(), 300, 4, 30)).world = world.getName();
        plugin.chests.store.chests.get(Chests.key(world.getName(), 300, 4, 30)).x = 300;
        plugin.chests.store.chests.get(Chests.key(world.getName(), 300, 4, 30)).y = 4;
        plugin.chests.store.chests.get(Chests.key(world.getName(), 300, 4, 30)).z = 30;
        Arena.Layout after = Camps.onMap(plugin, world, lay, "tents", 2, "the raiders");
        assertFalse(plugin.chests.store.chests.containsKey(Chests.key(world.getName(), 300, 4, 30)), "the old map's chest forgotten");
        assertTrue(after.far().size() < far.size() && !after.far().isEmpty(), "the tents took some spots: " + after.far().size());
        for (Arena.Spot s : after.far()) assertTrue(Arena.standing(world, s.x(), s.y(), s.z()), s.toString());
        assertEquals(1, plugin.chests.store.chests.values().stream().filter(o -> o.kind.equals("camp")).count(), "its chest");
    }

    @Test
    void aFightAtTheirCampHasTheCampOnTheMap() {   // the party's sector holds a camp of the group met
        PlayerMock a = player();
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("raiders:pond"), "fight", 2), true));
        Travel.sceneTerrain = "forest";
        assertNull(Travel.campHere(), "no camp here yet");
        WorldMap.Src camp = new WorldMap.Src("raiders:pond", "camp", "pond", "raiders", (int) Math.floor(Travel.pi), (int) Math.floor(Travel.pj), 6, 0, 3, 4, true, false);
        Travel.map.bases.add(camp);
        try {
            Arena.Camp c = Travel.campHere();
            assertNotNull(c);
            assertEquals("lean-to", c.layout(), "a forest's");
            assertEquals(Travel.map.kinds.get("raiders:pond").name(), c.owner(), "its kind's name: its faction for a caught theft");
            camp.kind = "patrol";
            assertNull(Travel.campHere(), "a patrol has no camp");
            camp.kind = "camp";
            String r = Travel.battleMap(plugin, a, Arena.Mode.AMBUSH);
            assertTrue(r.startsWith("AMBUSH") && r.contains("their camp"), r);
            assertTrue(plugin.chests.store.chests.values().stream().anyMatch(o -> o.kind.equals("camp") && o.faction.equals("raiders:pond")), "the camp's chest owned");
        } finally {
            Travel.map.bases.remove(camp);
            for (PlayerMock q : List.of(a)) if (plugin.battle.inBattle(q)) plugin.battle.stop(q);
        }
    }

    @Test
    void aPreparedSiteIsItsSectorsMapWithNoBounds() {
        Camps.Site s = new Camps.Site();
        s.name = "the pond seat"; s.world = world.getName(); s.x = -500; s.y = 4; s.z = -700; s.i = 12; s.j = 34;
        plugin.chests.store.sites.put("the pond seat", s);
        assertNull(Camps.site(plugin.chests.store.sites, 13.5, 34.5, 0.5), "another sector");
        WorldMap.OnUnique on = Camps.site(plugin.chests.store.sites, 12.4, 34.9, 0.5);
        assertNotNull(on);
        assertEquals(-500, on.x());
        assertEquals(-700, on.z());
        assertEquals("the pond seat", on.u().name());
        Arena.Layout lay = Arena.survey(world, "field", on.x(), on.z(), on.u().size(), 64, 20, false);
        assertEquals(-532, lay.x0(), "round its middle, below zero too");
        assertEquals(-700 - Arena.ESCAPE, lay.z0());
    }

    @Test
    void theGmsCommands() {
        PlayerMock gm = player();
        assertTrue(Camps.command(plugin, gm, new String[] {"pitch", "castle"}).startsWith("!"), "a layout's name");
        assertTrue(Camps.command(plugin, gm, new String[] {"pitch", "wreck", "3", "the", "scrappers"}).contains("pitched"));
        assertTrue(plugin.chests.store.chests.values().stream().anyMatch(o -> o.owner.equals("the scrappers") && o.tier == 3));
        String r = Camps.command(plugin, gm, new String[] {"site", "Pond", "seat"});
        assertTrue(r.contains("the site 'Pond seat'"), r);
        assertTrue(Camps.command(plugin, gm, new String[] {"sites"}).contains("Pond seat"));
        assertEquals("the site is gone", Camps.command(plugin, gm, new String[] {"unsite", "pond", "seat"}));
        assertEquals("no prepared sites", Camps.command(plugin, gm, new String[] {"sites"}));
    }
}
