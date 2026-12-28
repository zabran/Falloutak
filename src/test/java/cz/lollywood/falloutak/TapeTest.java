package cz.lollywood.falloutak;

import com.google.gson.JsonParser;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.lang.reflect.Field;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** The GM changes what has happened in a fight ({@link Tape}) and the log hears every action of it ({@link Log}) (the 237th, 12-28). */
class TapeTest extends MockGame {
    private java.util.function.IntSupplier dice;

    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); dice = plugin.battle.d100; Log.LAST.clear(); }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); plugin.battle.d100 = dice; Combat.fate = ""; Combat.sure = false; }

    /** A fight with raiders, one 4 blocks ahead in the open, the others far off. */
    private Battle.State fight(PlayerMock p, int raiders) { return fight(p, "raiders:pond", raiders); }

    /** A security robot: it neither gives up nor runs. */
    private Battle.State robot(PlayerMock p) {
        String key = "robot:security-robot@test";
        Travel.map.kinds.put(key, new WorldMap.Kind(key, "the test robot [made up]", 1, 1, 1.0, new double[]{1, 1, 1, 1}, "sight", 1, 1, 46, 1));
        return fight(p, key, 1);
    }

    private Battle.State fight(PlayerMock p, String kind, int raiders) {
        p.getInventory().addItem(Items.made(Production.design("Energy weapons", "Laser rifle"), 1, 100));
        p.getInventory().addItem(Items.make(Items.thingId("Power", 4, 1, "Fusion microcell"), 3));
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get(kind), "fight", raiders), true));
        Travel.sceneTerrain = "road";
        String r = Travel.battleMap(plugin, p, Arena.Mode.AMBUSH);
        assertTrue(r.startsWith("AMBUSH"), r);
        Battle.State s = plugin.battle.state(p);
        Location here = p.getLocation();
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 6; z++) for (int y = 0; y <= 2; y++) world.getBlockAt(here.getBlockX() + x, here.getBlockY() + y, here.getBlockZ() + z).setType(Material.AIR);
        List<UUID> ids = new ArrayList<>(s.targets.keySet());
        Location ahead = here.clone().add(0, 0, 4);
        ahead.setDirection(here.toVector().subtract(ahead.toVector()));
        server.getEntity(ids.get(0)).teleport(ahead);
        for (int k = 1; k < ids.size(); k++) server.getEntity(ids.get(k)).teleport(here.clone().add(30, 0, 0));
        { Character k = plugin.character(p); k.points[Rules.skillIndex("Guns")] += 100; k.points[Rules.skillIndex("Computer Science")] += 100; }
        s.fight.forced = true;   // they attack even a stronger party
        s.fight.tape.turns.clear();
        Tape.turn(plugin.battle, s.fight, "the players' turn");
        return s;
    }

    private Battle.Target near(PlayerMock p, Battle.State s) {
        Battle.Target best = null;
        double d = 1e9;
        for (Map.Entry<UUID, Battle.Target> e : s.targets.entrySet()) { double x = server.getEntity(e.getKey()).getLocation().distance(p.getLocation()); if (x < d) { d = x; best = e.getValue(); } }
        return best;
    }

    private void shoot(PlayerMock p, Battle.State s, Battle.Target t) {
        Location l = Tape.body(s.fight, t).getLocation().add(0, 1.0, 0), me = p.getLocation();
        me.setDirection(l.toVector().subtract(p.getEyeLocation().toVector()));
        p.teleport(me);
        p.getInventory().setHeldItemSlot(0);
        s.lastLeft = 0;
        server.getPluginManager().callEvent(new PlayerInteractEvent(p, Action.LEFT_CLICK_AIR, p.getInventory().getItemInMainHand(), null, BlockFace.SELF, EquipmentSlot.HAND));
    }

    private static int ammo(Battle.State s) { return Battle.ammoOf(s, Battle.GEAR.get("Laser rifle")); }

    @Test
    void aMissIsMadeAHitAndACriticalOneAndAMissAgain() {
        PlayerMock p = player();
        Battle.State s = fight(p, 2);
        Battle.Target t = near(p, s);
        t.hpMax = t.hp = 400;
        t.blood = 1600;
        plugin.battle.d100 = () -> 100;
        shoot(p, s, t);
        int ap = s.ap, ammo = ammo(s), hp = t.hp;
        plugin.battle.d100 = dice;
        s.fight.tape.close(plugin.battle, s.fight);
        assertEquals(1, s.fight.tape.last().size(), Log.LAST.toString());
        Tape.Deed d = s.fight.tape.last().get(0);
        assertTrue(d.line().contains("a miss") && d.line().contains("Laser rifle"), d.line());
        String r = Tape.set(plugin.battle, s.fight, d, Capers.HIT);
        assertFalse(r.startsWith("!"), r);
        assertTrue(t.hp < hp, "the new hit's harm: " + r);
        int hit = t.hp;
        assertEquals(ap, s.ap, "the AP were paid once");
        assertEquals(ammo, ammo(s), "and the shot");
        assertEquals(1, s.fight.tape.last().size(), "the same deed, not another one");
        assertTrue(d.line().contains("→ a hit"), d.line());
        r = Tape.set(plugin.battle, s.fight, d, Capers.CRIT);
        assertTrue(t.hp < hp && r.contains("CRITICAL"), r);
        Tape.set(plugin.battle, s.fight, d, Capers.MISS);
        assertEquals(hp, t.hp, "all of it taken back (a hit left him " + hit + ")");
        assertEquals(1600, t.blood, 1e-9);
        assertEquals(0, t.bleeding, 1e-9);
        assertEquals(ap, s.ap);
        assertEquals(ammo, ammo(s));
        Log.flush();
        assertTrue(Log.LAST.stream().anyMatch(x -> x.contains("The GM:") && x.contains("was a miss")), Log.LAST.toString());
    }

    @Test
    void whatCameLaterStaysAndADeadManStandsUp() {
        PlayerMock p = player();
        Battle.State s = fight(p, 2);
        Battle.Target t = near(p, s);
        t.hpMax = t.hp = 400;
        plugin.battle.d100 = () -> 40;   // plain hits
        s.ap = 99;
        shoot(p, s, t);
        int one = t.hp;
        s.ap = 99;
        shoot(p, s, t);
        int two = t.hp;
        assertTrue(two < one && one < 400, one + " " + two);
        s.fight.tape.close(plugin.battle, s.fight);
        List<Tape.Deed> l = s.fight.tape.last();
        Tape.set(plugin.battle, s.fight, l.get(1), Capers.MISS);
        assertEquals(400 - (one - two), t.hp, "the second hit's harm stays");
        t.hp = 400;
        s.ap = 99;
        shoot(p, s, t);
        s.fight.tape.close(plugin.battle, s.fight);
        int harm = 400 - t.hp;
        assertTrue(harm > 0 && s.fight.tape.last().get(0).line().contains(harm + " HP of harm"), s.fight.tape.last().get(0).line());
        t.hp = -t.a[Rules.E] - 1;   // dead of his wounds; with this hit's harm back he only lies dying, or stands
        t.dead = true;
        Tape.set(plugin.battle, s.fight, s.fight.tape.last().get(0), Capers.MISS);
        assertFalse(t.dead, t.label());
        t.hp = 1;
        s.ap = 99;
        shoot(p, s, t);
        s.fight.tape.close(plugin.battle, s.fight);
        assertTrue(t.dead || t.dying(), t.label());
        Tape.set(plugin.battle, s.fight, s.fight.tape.last().get(0), Capers.MISS);
        assertEquals(1, t.hp);
        assertFalse(t.dead);
        assertFalse(s.fight.over);
    }

    @Test
    void itNeverHappenedGivesTheApAndTheRoundsBack() {
        PlayerMock p = player();
        Battle.State s = fight(p, 2);
        Battle.Target t = near(p, s);
        t.hpMax = t.hp = 400;
        int ap = s.ap, ammo = ammo(s);
        plugin.battle.d100 = () -> 40;
        shoot(p, s, t);
        assertTrue(s.ap < ap && ammo(s) < ammo);
        String r = Tape.undo(plugin.battle, s.fight, last(s));
        assertTrue(r.contains("taken back"), r);
        assertEquals(400, t.hp);
        assertEquals(ap, s.ap);
        assertEquals(ammo, ammo(s));
        assertTrue(s.fight.tape.last().isEmpty());
    }

    private Tape.Deed last(Battle.State s) { s.fight.tape.close(plugin.battle, s.fight); return s.fight.tape.last().get(0); }

    private void theirs(Battle.Fight f) { for (int i = 0; i < 200 && f.enemyPhase && !f.over; i++) server.getScheduler().performTicks(20); }

    @Test
    void theirHitOnAPlayerIsTakenBackAndTheirMissMadeOne() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        Battle.State s = robot(p);
        Battle.Target t = near(p, s);
        t.hpMax = t.hp = 400;
        t.gunHealth = t.gun.maxHealth;
        c.hp = c.hpMax();
        plugin.battle.d100 = () -> 100;   // they all miss
        plugin.battle.endTurnFor(p);
        theirs(s.fight);
        int hp = c.hp;
        Tape.Deed d = null;
        for (Tape.Deed x : s.fight.tape.last()) if (x.figure == t && x.roll != null && x.again != null) d = x;
        assertNotNull(d, "an attack of his: " + s.fight.tape.last().stream().map(Tape.Deed::line).toList() + Log.LAST);
        plugin.battle.d100 = dice;
        int rounds = t.ammo, ap = s.ap;
        String r = Tape.set(plugin.battle, s.fight, d, Capers.HIT);
        assertTrue(c.hp < hp, r);
        assertEquals(rounds, t.ammo, "his round was spent once");
        assertEquals(ap, s.ap, "the player's own turn is as it was");
        Tape.set(plugin.battle, s.fight, d, Capers.MISS);
        assertEquals(hp, c.hp);
    }

    @Test
    void onePlayersTurnBeginsAgainAndTheOthersStays() {
        PlayerMock p = player(), q = player(2.5, 0.5, true);
        q.getInventory().addItem(Items.made(Production.design("Energy weapons", "Laser rifle"), 1, 100));
        q.getInventory().addItem(Items.make(Items.thingId("Power", 4, 1, "Fusion microcell"), 3));
        Battle.State s = fight(p, 2), z = plugin.battle.state(q);
        assertNotNull(z, "both are in it");
        { Character k = plugin.character(q); k.points[Rules.skillIndex("Guns")] += 100; k.points[Rules.skillIndex("Computer Science")] += 100; }
        Battle.Target t = near(p, s);
        t.hpMax = t.hp = 400;
        s.fight.tape.turns.clear();
        Tape.turn(plugin.battle, s.fight, "the players' turn");
        int ap = s.ap, ammo = ammo(s);
        Location at = p.getLocation();
        plugin.battle.d100 = () -> 40;
        shoot(p, s, t);
        int mine = 400 - t.hp;
        z.ap = 99;
        Location l = q.getLocation();
        for (int i = 0; i < 12 && 400 - mine == t.hp; i++) {   // the knock back may have put him where this one cannot see him
            LivingEntity le = Tape.body(s.fight, t);
            le.teleport(q.getLocation().clone().add(0, 0, 3));
            z.ap = 99;
            shoot(q, z, t);
        }
        int his = 400 - mine - t.hp;
        server.getScheduler().performTicks(1);
        s.ap = 99;
        shoot(p, s, t);
        assertTrue(mine > 0 && his > 0, mine + " " + his + Log.LAST);
        p.teleport(p.getLocation().add(1, 0, 0));
        String r = Tape.again(plugin.battle, s.fight, p);
        assertFalse(r.startsWith("!"), r);
        assertEquals(400 - his, t.hp, "the other's hit stays: " + r);
        assertEquals(ap, s.ap);
        assertEquals(ammo, ammo(s));
        assertEquals(at.getBlockX(), p.getLocation().getBlockX());
        assertTrue(s.fight.tape.last().stream().allMatch(d -> q.getUniqueId().equals(d.player)) && !s.fight.tape.last().isEmpty(), "his two deeds are gone, the other's are there");
    }

    @Test
    void theWholeFightStandsAsATurnBegan() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        Battle.State s = robot(p);
        Battle.Target t = near(p, s);
        t.hpMax = t.hp = 400;
        c.survival.put(Rules.Stat.PAIN, 0.0);
        c.hp = c.hpMax();
        s.fight.tape.turns.clear();
        Tape.turn(plugin.battle, s.fight, "the players' turn");
        int ap = s.ap, ammo = ammo(s), hp = c.hp, round = s.fight.round;
        Location was = Tape.body(s.fight, t).getLocation();
        plugin.battle.d100 = () -> 40;
        shoot(p, s, t);
        plugin.battle.d100 = () -> 100;   // it misses him: he must live to see round 2
        plugin.battle.endTurnFor(p);
        theirs(s.fight);
        assertTrue(s.fight.round > round, "their turn is over: " + s.fight.round);
        c.hp = 3;
        assertTrue(s.fight.tape.turns.size() >= 2, s.fight.over + " " + Log.LAST);
        String r = Tape.all(plugin.battle, s.fight, s.fight.tape.turns.get(0));
        assertFalse(r.startsWith("!"), r);
        assertEquals(round, s.fight.round);
        assertEquals(400, t.hp);
        assertEquals(hp, c.hp);
        assertEquals(ap, s.ap);
        assertEquals(ammo, ammo(s));
        assertFalse(s.enemyTurn);
        assertEquals(Log.spot(was), Log.spot(Tape.body(s.fight, t).getLocation()));
        assertEquals(1, s.fight.tape.turns.size(), "the later turns never were");
        plugin.battle.endTurnFor(p);   // and the fight goes on from there
        theirs(s.fight);
        assertTrue(s.fight.round > round, "round " + s.fight.round);
    }

    @Test
    void theGmsPageOpensAndPressesAndOthersMayNot() {
        PlayerMock p = player();
        Tape.page(p);
        assertTrue(pages.get(pages.size() - 1).title().startsWith("Change what has happened"));
        Battle.State s = fight(p, 2);
        Battle.Target t = near(p, s);
        t.hpMax = t.hp = 400;
        plugin.battle.d100 = () -> 40;
        shoot(p, s, t);
        Tape.page(p);
        click("1. ");
        click("It was a miss");
        assertEquals(400, t.hp);
        PlayerMock q = player(9.5, 0.5, false);
        int n = pages.size();
        Tape.page(q);
        assertEquals(n, pages.size(), "the GM's alone");
    }

    @Test
    void theLogHearsEveryActionOfAFight() {
        PlayerMock p = player();
        Battle.State s = robot(p);
        Battle.Target t = near(p, s);
        t.hpMax = t.hp = 400;
        Log.LAST.clear();
        shoot(p, s, t);
        plugin.battle.endTurnFor(p);
        theirs(s.fight);
        Log.flush();
        String log = String.join("\n", Log.LAST);
        assertTrue(log.contains("→ Laser rifle") && log.contains(" AP (") && log.contains("standing at"), log);
        assertTrue(log.contains("ends his turn (round 1): ") && log.contains("HP "), log);
        assertTrue(log.contains("Fired at"), log);
    }

    @Test
    void theDifferenceOfTwoSheetsIsDoneToAThird() {
        String from = "{\"hp\":10,\"a\":[1,2,3],\"l\":[\"x\",\"y\"],\"m\":{\"k\":2.5},\"s\":\"old\",\"gone\":1}", to = "{\"hp\":4,\"a\":[1,5,3],\"l\":[\"y\",\"z\"],\"m\":{\"k\":3.5,\"n\":7},\"s\":\"new\"}",
                is = "{\"hp\":20,\"a\":[9,9,9],\"l\":[\"x\",\"y\",\"w\"],\"m\":{\"k\":1.0},\"s\":\"old\",\"gone\":1,\"own\":true}";
        assertEquals(JsonParser.parseString("{\"hp\":14,\"a\":[9,12,9],\"l\":[\"y\",\"w\",\"z\"],\"m\":{\"k\":2.0,\"n\":7},\"s\":\"new\",\"own\":true}"),
                Tape.change(JsonParser.parseString(from), JsonParser.parseString(to), JsonParser.parseString(is)));
    }

    /** A field of a kind the copy does not know would be shared between now and then without a word. */
    @Test
    void everyFieldOfAFightIsOfAKindTheTapeKnows() {
        List<String> bad = new ArrayList<>();
        for (Class<?> k : List.of(Battle.Fight.class, Battle.State.class, Battle.Target.class)) for (Field f : Tape.fields(k)) {
            List<Type> ts = new ArrayList<>(List.of(f.getGenericType()));
            for (int i = 0; i < ts.size(); i++) if (ts.get(i) instanceof ParameterizedType pt) ts.addAll(List.of(pt.getActualTypeArguments()));
            for (Type x : ts) if (x instanceof Class<?> c && !Tape.known(c.isArray() ? c.getComponentType() : c)) bad.add(k.getSimpleName() + "." + f.getName() + ": " + c.getSimpleName());
        }
        assertEquals(List.of(), bad);
    }

    @Test
    void whatStoodHereIsKnownToPlanetDirtAlone() {
        Character c = plugin.character(player());
        c.person = "mark";
        c.effects.clear();
        Achievements.sync(c);
        if (Achievements.find(c, "planet-dirt") != null) assertEquals(Capers.BEFORE, Capers.before(c));
        assertEquals(0, Capers.before(plugin.character(player(3.5, 0.5, true))));
        String town = Capers.stood("at Jihlava (urban)", Map.of("urban", 0.9, "wrecks", 0.6)), wood = Capers.stood("in a wood", Map.of("forest", 1.0));
        assertTrue(town.contains("streets of flats") && town.contains("What may still lie here: "), town);
        assertTrue(wood.contains("a managed forest") && wood.contains("Nothing from those days"), wood);
    }
}
