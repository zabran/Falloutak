package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** The 212th: the traps round their camps, on the fronts, in the bases, and on the march. */
class SnaresTest extends MockGame {
    /** A d100's and a double's worst for him: nothing seen, everything met. */
    private static Random fixed(double d, int n) {
        return new Random() {
            @Override public double nextDouble() { return d; }
            @Override public int nextInt(int b) { return Math.min(b - 1, n); }
        };
    }

    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); Travel.season = 1; Snares.next = null; }

    private static Character walker(int perception, String... perks) {
        Character c = new Character();
        c.base[Rules.P] = perception;
        c.survival.put(Rules.Stat.PAIN, 0.0);
        for (String p : perks) c.perks.add(new Character.Feat(p, "", ""));
        return c;
    }

    @Test
    void whoLaysWhatAndEveryKitIsReal() {
        assertEquals(Snares.Post.BAND, Snares.post("bands", "band"));
        assertEquals(Snares.Post.CAMP, Snares.post("raiders:pond", "camp"));
        assertEquals(Snares.Post.SEAT, Snares.post("raiders:pond", "seat"));
        assertEquals(Snares.Post.FRONT, Snares.post("army:russia-pl", "camp"));
        assertEquals(Snares.Post.GARRISON, Snares.post("army:union-base", "camp"));
        assertNull(Snares.post("patrol:count", "patrol"), "a village lays none on its own road");
        assertNull(Snares.post("traders", "camp"));
        for (Snares.Post p : Snares.Post.values()) for (String k : List.of("bands", "raiders:pond", "army:union-pl", "army:league-hu", "army:russia-pl")) {
            Snares.Nest n = new Snares.Nest(p, k, k);
            assertTrue(Snares.count(p) >= 3 && Snares.skill(n) >= 30 && Snares.onWay(p) > 0 && Snares.onWay(p) <= 0.2);
            for (String t : Snares.kit(n)) assertTrue(Data.TRAPS.containsKey(t), t);
        }
        for (String t : Snares.kit(new Snares.Nest(Snares.Post.BAND, "bands", ""))) assertEquals(1, Data.TRAPS.get(t).tier(), "a band has what a wood gives: " + t);
        assertTrue(Snares.kit(new Snares.Nest(Snares.Post.FRONT, "army:league-hu", "")).stream().allMatch(t -> Data.TRAPS.get(t).tier() <= 2), "the League is poor");
        assertTrue(Snares.theirs("army:league-hu", "patrol:league") && Snares.theirs("bands", "bands") && !Snares.theirs("bands", "raiders:pond"));
    }

    @Test
    void theBeltLiesBetweenThePartyAndTheirCampAndItsOwnersKnowIt() {
        PlayerMock p = player();
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("raiders:pond"), "fight", 3), true));
        Travel.sceneTerrain = "field";
        Snares.next = null;
        WorldMap.Src home = new WorldMap.Src("raiders:pond", "seat", "pond", "raiders", (int) Math.floor(Travel.pi), (int) Math.floor(Travel.pj), 20, 0, 8, 6, false, false);
        Travel.map.bases.add(home);
        assertEquals(Snares.Post.SEAT, Snares.nest(Travel.map, Travel.pi, Travel.pj).post());
        assertNull(Snares.forFight(Travel.map, Travel.pi, Travel.pj, Set.of("creature:boar")), "a boar in their woods: their traps are not its");
        String r = Travel.battleMap(plugin, p, Arena.Mode.AMBUSH);
        assertFalse(r.startsWith("!"), r);
        Battle.State s = plugin.battle.state(p);
        List<Battle.Trap> laid = s.fight.traps;
        assertTrue(laid.size() >= 5 && laid.size() <= 8, "a seat's belt: " + laid.size());
        for (Battle.Trap t : laid) {
            assertNull(t.setter);
            assertFalse(t.known);
            double d = Math.hypot(t.x + 0.5 - p.getLocation().getX(), t.z + 0.5 - p.getLocation().getZ());
            assertTrue(d > 3, "not under the party's feet: " + d);
            for (Battle.Target x : s.fight.targets.values()) assertTrue(Snares.knows(t, x), "his own people's");
        }
        Battle.Target wolf = Arena.target(Arena.FOES.get("wolves"), "a wolf", new Random(1));
        wolf.group = 99;
        assertFalse(Snares.knows(laid.get(0), wolf));
        plugin.battle.stop(p);
        home.cleared = true;
        assertNull(Snares.nest(Travel.map, Travel.pi, Travel.pj), "a cleared camp has nobody to lay them");
        Travel.map.bases.remove(home);
        // a front three kilometres off reaches here, a camp does not
        Travel.map.bases.add(new WorldMap.Src("army:russia-pl", "camp", "russia", "army", home.i + 1, home.j, 50, 0, 8, 6, false, false));
        Snares.Nest f = Snares.forFight(Travel.map, Travel.pi, Travel.pj, Set.of("creature:boar"));
        assertTrue(f != null && f.post() == Snares.Post.FRONT, "mines ask nobody");
    }

    /** A fight with one trap of theirs three blocks from him. */
    private Battle.Trap one(PlayerMock p, String name) {
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("raiders:pond"), "fight", 2), true));
        Travel.sceneTerrain = "field";
        assertFalse(Travel.battleMap(plugin, p, Arena.Mode.AMBUSH).startsWith("!"));
        Battle.State s = plugin.battle.state(p);
        s.fight.traps.clear();
        s.ap = s.apAtAnchor = 30;
        s.enemyTurn = false;
        Location l = p.getLocation();
        Battle.Trap t = new Battle.Trap(Data.TRAPS.get(name), l.getBlockX() + 3, l.getBlockY(), l.getBlockZ(), null, 40, 0);
        t.owner = "the Pond raiders";
        s.fight.traps.add(t);
        return t;
    }

    private static Location at(PlayerMock p, Battle.Trap t) { return new Location(p.getWorld(), t.x + 0.5, t.y, t.z + 0.5); }

    @Test
    void seenItIsMarkedAndNobodyStepsOnIt() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        Battle.Trap t = one(p, "Bear trap");
        Battle.State s = plugin.battle.state(p);
        assertTrue(Snares.felt(plugin.battle, p, 100) && !Snares.felt(plugin.battle, p, 2), "a danger sense feels it");
        plugin.battle.d100 = () -> 1;
        Location near = at(p, t).add(-2, 0, 0);
        assertNull(Snares.stops(s, p.getLocation(), at(p, t)), "unknown: nothing holds him back");
        Snares.stepped(plugin.battle, p, s, c, near);
        assertTrue(t.known && !t.sprung);
        assertFalse(Snares.felt(plugin.battle, p, 100), "seen, it is no feeling any more");
        assertNotNull(Snares.stops(s, near, at(p, t)));
        assertNull(Snares.stops(s, near, near.clone().add(-1, 0, 0)));
        // taken apart: his skill of its kind against the setter's 40
        p.teleport(at(p, t).add(-1, 0, 0));
        assertEquals(List.of(t), Snares.near(p, s));
        plugin.battle.d100 = () -> 90;
        double ch = Snares.chance(c, t);
        String r = Snares.disarm(p, plugin.battle, t);
        if (!Rules.sure(ch)) {
            assertFalse(t.sprung, r);
            plugin.battle.d100 = () -> 1;
            r = Snares.disarm(p, plugin.battle, t);
        }
        assertTrue(t.sprung && r.contains("is yours"), r);
        assertTrue(java.util.Arrays.stream(s.saved).anyMatch(i -> i != null && Items.made(Items.id(i)) != null && Items.made(Items.id(i)).name.equals("Bear trap")), "his at once, to lay again (the 214th)");
        assertNull(Snares.stops(s, near, at(p, t)));
        plugin.battle.stop(p);
    }

    @Test
    void unseenTheJawsHoldHisLegTillHeIsOut() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        Battle.Trap t = one(p, "Bear trap");
        Battle.State s = plugin.battle.state(p);
        plugin.battle.d100 = () -> 100;
        int hp = c.hp;
        Snares.stepped(plugin.battle, p, s, c, at(p, t).add(-2, 0, 0));
        assertFalse(t.known, "he looked and saw nothing");
        plugin.battle.d100 = () -> 1;
        Snares.stepped(plugin.battle, p, s, c, at(p, t).add(-1, 0, 0));
        assertFalse(t.known, "one look a man");
        Snares.stepped(plugin.battle, p, s, c, at(p, t));
        assertTrue(t.sprung);
        assertTrue(c.hp < hp, "through his shoe");
        assertEquals(20, s.jaws);
        assertNotNull(Snares.stops(s, at(p, t), at(p, t).add(1, 0, 0)));
        plugin.battle.d100 = () -> 100;
        assertTrue(Snares.pull(p, plugin.battle).startsWith("It holds"));
        plugin.battle.d100 = () -> 1;
        assertFalse(Snares.pull(p, plugin.battle).startsWith("!"));
        assertEquals(-1, s.jaws);
        assertEquals(30 - 2 * Snares.FREE_AP, s.ap);
        plugin.battle.stop(p);
    }

    @Test
    void lightStepADudAndAnAlarm() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        Battle.State s;
        Battle.Trap t = one(p, "Fused mine");
        s = plugin.battle.state(p);
        plugin.battle.d100 = () -> 100;
        int hp = c.hp;
        c.perks.add(new Character.Feat("Light Step", "", ""));
        Snares.stepped(plugin.battle, p, s, c, at(p, t));
        assertTrue(t.known && !t.sprung && c.hp == hp, "a light foot");
        c.perks.clear();
        t.known = false;
        Feats.dice = () -> 1;
        c.base[Rules.L] = 5;
        t.looked.add(p.getUniqueId());
        Snares.stepped(plugin.battle, p, s, c, at(p, t));
        assertTrue(t.sprung && c.hp == hp, "Lucky Escape: a dud");
        Feats.dice = Feats.SILENT;
        Battle.Trap bell = new Battle.Trap(Data.TRAPS.get("Tin-can line"), t.x + 1, t.y, t.z, null, 40, 0);
        bell.owner = "the Pond raiders";
        s.fight.traps.add(bell);
        for (Battle.Target x : s.fight.targets.values()) x.touched = false;
        Snares.stepped(plugin.battle, p, s, c, at(p, bell));
        assertTrue(c.hp == hp && s.loud && s.fight.targets.values().stream().allMatch(x -> x.touched), "they all know");
        Battle.Trap mine = new Battle.Trap(Data.TRAPS.get("Fused mine"), t.x + 2, t.y, t.z, null, 40, 0);
        mine.owner = "the Pond raiders";
        s.fight.traps.add(mine);
        p.teleport(at(p, mine));
        plugin.battle.rnd.setSeed(7);   // a strong blast: one time in forty its weakest rolls all stopped in his armour
        Snares.stepped(plugin.battle, p, s, c, at(p, mine));
        assertTrue(mine.sprung && c.hp < hp, "the mine");
        if (plugin.battle.inBattle(p)) plugin.battle.stop(p);
    }

    @Test
    void onTheMarchTheBestEyeFindsItOrSomebodyTreadsOnItAndLives() {
        Character a = walker(5), b = walker(1);
        a.hp = b.hp = 9;
        int i = (int) Math.floor(Travel.pi), j = (int) Math.floor(Travel.pj);
        Travel.map.bases.clear();
        assertEquals("", Snares.march(Travel.map, List.of(a, b), List.of(new int[]{i, j}), fixed(0, 0)), "nobody's ground");
        Travel.map.bases.add(new WorldMap.Src("bands", "band", "bands", "raiders", i, j, 8, 0, 5, 3, false, false));
        assertEquals("", Snares.march(Travel.map, List.of(a, b), List.of(new int[]{i, j}), fixed(0.06, 0)), "a band's sector: 1 in 20");
        assertTrue(Snares.march(Travel.map, List.of(a, b), List.of(new int[]{i, j}), fixed(0, 0)).contains("stops you all"));
        String r = Snares.march(Travel.map, List.of(a, b), List.of(new int[]{i, j}), fixed(0, 99));
        assertTrue(r.contains("treads on a"), r);
        assertTrue(a.hp + b.hp < 18 && a.hp >= 1 && b.hp >= 1, a.hp + " " + b.hp);
        b.hp = 1;
        Snares.march(Travel.map, List.of(b), List.of(new int[]{i, j}), fixed(0, 99));
        assertEquals(1, b.hp, "nobody dies of one unseen roll on the road");
        Reputation.values.put("bands", 100);
        try { assertEquals("", Snares.march(Travel.map, List.of(a, b), List.of(new int[]{i, j}), fixed(0, 99)), "friends show the way"); }
        finally { Reputation.values.remove("bands"); }
        assertEquals(4, Snares.sectors(0.5, 0.5, 3.5, 0.5).size());
        assertEquals(1, Snares.sectors(0.5, 0.5, 0.5, 0.5).size());
    }
}
