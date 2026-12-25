package cz.lollywood.falloutak;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** The dead that walk for him ({@link Risen}); TODO 47, RULED 12-12. */
class RisenTest extends MockGame {
    private PlayerMock p;
    private Character c;

    @BeforeEach
    void him() {
        Arena.use = world;
        Travel.use(WorldMapTest.fixture());
        Travel.here("Roadside");
        p = player();
        c = plugin.character(p);
        c.created = true;
        Risen.DOSES.add("Test dose");
        p.getInventory().addItem(Risen.doses("Test dose", 10));
        plugin.production.buildings.clear();
        Loot.bodies.clear();
        medicine(60);
    }

    @AfterEach
    void none() { Arena.use = null; Arena.current = null; Risen.DOSES.clear(); Loot.bodies.clear(); Travel.scene.clear(); Travel.map = null; Travel.file = null; plugin.production.buildings.clear(); Gifts.OF.clear(); }

    private void medicine(int v) { c.points[Rules.skillIndex("Medicine")] += (int) Math.round(v - c.skill("Medicine")); assertEquals(v, c.skill("Medicine"), 1); }

    private Loot.Body body(boolean dead) {
        Battle.Target t = new Battle.Target("Raider", 30, 5, 2, 0.2, new int[]{5, 6, 3, 5, 5, 4, 5}, 50);
        t.foe = "raider";
        t.dead = dead;
        Loot.Body x = new Loot.Body(t, new Random(3));
        x.dead = dead;
        Loot.bodies.add(x);
        return x;
    }

    @Test
    void aDoseRaisesABodyAndHeHoldsATwentiethOfHisMedicine() {
        assertTrue(Risen.raise(plugin, p, body(false)).startsWith("!"), "he is not dead");
        for (int k = 0; k < 3; k++) assertFalse(Risen.raise(plugin, p, body(true)).startsWith("!"));
        assertEquals(3, c.risen.size());
        assertEquals(7, Risen.carried(p));
        assertTrue(Risen.raise(plugin, p, body(true)).startsWith("! you can hold 3"));
        assertEquals(7, Risen.carried(p), "no dose wasted");
        assertEquals(2, Loot.bodies.size(), "the living one and the one too many");
    }

    @Test
    void anOrderIsAMedicineRollWorseForEachPastTheFirst() {
        assertEquals(60, Risen.chance(60, 1));
        assertEquals(40, Risen.chance(60, 3));
        assertEquals(95, Risen.chance(200, 2));
        assertEquals(5, Risen.chance(20, 6));
        assertEquals(0, Risen.most(19));
        assertEquals(5, Risen.most(100));
    }

    @Test
    void theyFightBesideHimUntilOneForgetsItsMaster() {
        for (int k = 0; k < 2; k++) Risen.raise(plugin, p, body(true));
        c.risen.get(1).wakes = Risen.now(plugin) + 5;   // not up yet
        c.risen.get(0).wakes = Risen.now(plugin);
        c.risen.get(0).hp = 21;
        Loot.bodies.clear();
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("raiders:pond"), "fight", 2), true));
        Travel.sceneTerrain = "field";
        String r = Travel.battleMap(plugin, p, Arena.Mode.AMBUSH);
        assertFalse(r.startsWith("!"), r);
        Battle.State s = plugin.battle.state(p);
        List<UUID> mine = s.fight.targets.entrySet().stream().filter(e -> p.getUniqueId().equals(e.getValue().beastOf)).map(java.util.Map.Entry::getKey).toList();
        assertEquals(1, mine.size());
        Battle.Target t = s.fight.targets.get(mine.get(0));
        assertEquals(21, t.hp);
        assertTrue(t.ally && t.paid && t.runAway == 0);
        UUID foe = s.fight.targets.entrySet().stream().filter(e -> !e.getValue().ally).findFirst().orElseThrow().getKey();
        s.enemyTurn = false;
        s.ap = 30;
        int obeyed = 0;
        String said = "";
        for (int k = 0; k < 25 && t.ally; k++) { said = plugin.battle.orderBeast(p, mine.get(0), foe, false); if (t.ally) { obeyed++; assertTrue(said.contains("goes for"), said); } }
        assertFalse(t.ally, "at 50 % it forgets him within 25 orders; it obeyed " + obeyed);
        assertTrue(said.contains("does not know its master"), said);
        assertNull(t.beastOf);
        assertEquals(Npcs.group(Npcs.Side.HOSTILE), t.group);
        assertEquals(1, c.risen.size(), "the other still lies there");
        assertEquals(30 - obeyed - 1, s.ap, "an AP an order");
        plugin.battle.stop(p);
    }

    @Test
    void itsSecondDeathIsTheLastAndItsWoundsStay() {
        for (int k = 0; k < 2; k++) Risen.raise(plugin, p, body(true));
        for (Risen.One o : c.risen) { o.wakes = Risen.now(plugin); o.hp = 20; }
        Loot.bodies.clear();
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("raiders:pond"), "fight", 1), true));
        Travel.sceneTerrain = "field";
        assertFalse(Travel.battleMap(plugin, p, Arena.Mode.AMBUSH).startsWith("!"));
        Battle.State s = plugin.battle.state(p);
        List<Battle.Target> mine = s.fight.targets.values().stream().filter(Risen::is).toList();
        assertEquals(2, mine.size());
        mine.get(0).dead = true;
        mine.get(1).hp = 6;
        for (Battle.Target x : s.fight.targets.values()) if (!x.ally) { x.dead = true; x.hp = -20; }
        assertTrue(plugin.battle.checkOver(p, s, c));
        assertEquals(1, c.risen.size());
        assertEquals(mine.get(1).beastId, c.risen.get(0).id);
        assertEquals(6, c.risen.get(0).hp);
        server.getScheduler().performTicks(100);
    }

    @Test
    void oneDoseGrowsThreeInAWeekInAClinic() {
        c.outside = false;
        medicine(100);
        assertTrue(Risen.culture(plugin, p, new Random(1)).startsWith("! no working"));
        Production.Building b = new Production.Building();
        b.kind = "Infirmary";
        b.condition = 100;
        plugin.production.buildings.add(b);
        while (plugin.base.takeUnits("Chemicals", 3, 0, 1) > 0) { }
        assertTrue(Risen.culture(plugin, p, new Random(1)).startsWith("! no unit"));
        plugin.base.putThing("Chemicals", 3, 1, "Test solvent", 2);
        assertFalse(Risen.culture(plugin, p, new Random(1)).startsWith("!"));
        assertEquals(9, Risen.carried(p));
        assertTrue(Risen.culture(plugin, p, new Random(1)).startsWith("! one culture"));
        assertTrue(Risen.open(plugin, p).startsWith("! not yet"));
        plugin.roster.pop.worldHours += 168;
        assertEquals("3 doses.", Risen.open(plugin, p));
        assertEquals(12, Risen.carried(p));
        assertTrue(Risen.open(plugin, p).startsWith("!"), "once");
    }

    @Test
    void tenDosesAreAPurchaseToTake() {
        Gifts.OF.put("g-doses", JsonParser.parseString("{\"kind\":\"doses\",\"item\":\"Test dose\",\"count\":10}").getAsJsonObject());
        c.cosApplied.add("g-doses");
        List<Gifts.Choice> l = Gifts.choices(plugin, c, "g-doses", new StringBuilder());
        assertEquals("10 × Test dose", l.get(0).label());
        l.get(0).give().apply(p);
        assertEquals(20, Risen.carried(p));
        assertTrue(Gifts.waiting(c).isEmpty());
    }
}
