package cz.lollywood.falloutak;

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

import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** What the premium bodies do by themselves ({@link Bodies}, TODO 51; Lore `GMd-BODIES.md` §2, §6: RULED 11-16, 11-18), by their genes' generic keys: a graft works in any body. */
class BodiesTest extends MockGame {
    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); Travel.season = 1; }

    private static Character with(String gene) { Character c = AirTest.human(); assertNull(c.graftGene(gene), gene); return c; }

    private static Character of(String template) { Character c = AirTest.human(); c.template = template; return c; }

    private static double food(Character c) { return c.survival.getOrDefault(Rules.Stat.FOOD, c.max(Rules.Stat.FOOD)); }

    private Battle.State fight(PlayerMock p, int raiders) {
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("raiders:pond"), "fight", raiders), true));
        Travel.sceneTerrain = "field";
        String r = Travel.battleMap(plugin, p, Arena.Mode.AMBUSH);
        assertFalse(r.startsWith("!"), r);
        Battle.State s = plugin.battle.state(p);
        s.ap = s.apAtAnchor = 40;
        s.enemyTurn = false;
        // flat ground round him
        Location at = p.getLocation();
        for (int x = -14; x <= 14; x++) for (int z = -14; z <= 14; z++) {
            world.getBlockAt(at.getBlockX() + x, at.getBlockY() - 1, at.getBlockZ() + z).setType(Material.STONE);
            for (int k = 0; k < 5; k++) world.getBlockAt(at.getBlockX() + x, at.getBlockY() + k, at.getBlockZ() + z).setType(Material.AIR);
        }
        for (UUID u : s.fight.dummies) server.getEntity(u).teleport(at.clone().add(60, 0, 60));
        return s;
    }

    /** The k-th of them so many blocks before him, looking at him. */
    private Battle.Target before(PlayerMock p, Battle.State s, int k, double blocks) {
        UUID u = s.fight.dummies.get(k);
        Location l = p.getLocation().clone().add(p.getLocation().getDirection().setY(0).normalize().multiply(blocks));
        l.setDirection(p.getLocation().toVector().subtract(l.toVector()));
        server.getEntity(u).teleport(l);
        return s.fight.targets.get(u);
    }

    private static void look(PlayerMock p, float yaw, float pitch) { Location l = p.getLocation(); l.setYaw(yaw); l.setPitch(pitch); p.teleport(l); }

    @Test
    void theTemplatesHaveTheirOrgansKeys() {
        assertEquals(3, of("Catfolk").other("unarmed_dmg"), 1e-9, "the claws");
        assertEquals(1, of("Pikachu").other("discharge"), 1e-9);
        assertEquals(2, of("Vampire").other("blood_food"), 1e-9);
        assertEquals(1, of("Dhampir").other("blood_food"), 1e-9);
        Character ent = of("Ent");
        assertEquals(1, ent.other("rooting"), 1e-9);
        assertEquals(1, ent.other("bare"), 1e-9);
        assertEquals(-1, ent.drAt(Rules.Part.TORSO, "Fire"), 1e-9);
        assertEquals(20, Combat.damage(10, 1, 0, 0, ent.dtAt(Rules.Part.TORSO, "Fire"), ent.drAt(Rules.Part.TORSO, "Fire"), false), 1, "fire hurts it twice");
        Character angel = of("Fallen Angel (graced)");
        assertEquals(List.of(10.0, 1.0, 1.0, 1.0), List.of(angel.other("fly"), angel.other("awe"), angel.other("smite"), angel.other("healing_touch")));
        assertEquals(0, of("Fallen Angel").other("fly"), 1e-9, "the fallen form only glides");
    }

    @Test
    void theDischargeThreeADayThroughTheArmourAtTheCostOfFood() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        assertNull(c.graftGene("Electric organ"));
        assertEquals(3, Bodies.zapsLeft(c));
        Battle.State s = fight(p, 1);
        look(p, 0, 0);
        Battle.Target t = before(p, s, 0, 1.2);
        t.hp = t.hpMax = 60;
        plugin.battle.d100 = () -> 2;
        int slot = -1;
        for (int i = 0; i < 9; i++) { p.getInventory().setHeldItemSlot(i); Battle.Weapon w = plugin.battle.heldWeapon(p); if (w != null && w.name.equals("Fists")) slot = i; }
        assertTrue(slot >= 0, "his fists");
        p.getInventory().setHeldItemSlot(slot);
        // turn the fists' modes to the discharge
        boolean found = false;
        for (int k = 0; k < 12 && !found; k++) {
            s.mode.put("Fists", k);
            s.lastLeft = s.lastRight = 0;
            s.ap = s.apAtAnchor = 40;
            double f = food(c);
            int left = Bodies.zapsLeft(c), hp = t.hp;
            server.getPluginManager().callEvent(new PlayerInteractEvent(p, Action.LEFT_CLICK_AIR, p.getInventory().getItemInMainHand(), null, BlockFace.SELF, EquipmentSlot.HAND));
            if (Bodies.zapsLeft(c) == left - 1) {
                found = true;
                assertTrue(food(c) < f, "an hour of food");
                assertTrue(t.hp < hp && t.hp >= hp - 9, "1d6 (a critical hit's more): " + hp + " → " + t.hp);
            }
        }
        assertTrue(found, "the mode is there: " + said(p));
        Bodies.zapUsed(c);
        Bodies.zapUsed(c);
        assertEquals(0, Bodies.zapsLeft(c), "three a day");
        c.clock += 24;
        assertEquals(3, Bodies.zapsLeft(c));
        for (int k = 0; k < 60; k++) { int z = Bodies.zap(false, new Random(k)), m = Bodies.zap(true, new Random(k)); assertTrue(z >= 1 && z <= 6 && m >= 2 && m <= 12, z + " " + m); }
        assertEquals(0, Bodies.zapsLeft(AirTest.human()));
    }

    @Test
    void aVampireLivesOnBloodAloneAndHealsWhileFed() {
        Character v = of("Vampire"), man = AirTest.human();
        v.survival.put(Rules.Stat.FOOD, 0.5 * v.max(Rules.Stat.FOOD));
        assertTrue(Meals.eat(v, 3, 1, "", new Random(1)).startsWith("! your body takes only blood"));
        int rate = v.healingRate();
        double f = food(v);
        String r = Bodies.drink(v, "a bag");
        assertTrue(r.contains("healing +3"), r);
        assertEquals(f + Meals.PORTION * (1 + v.skill("Survival") / 100), food(v), 1e-6, "half a litre is a portion: 1.5 l a day");
        assertEquals(rate + 3, v.healingRate(), "fed within a day");
        v.clock += 25;
        assertEquals(rate, v.healingRate());
        assertTrue(Bodies.drink(man, "a bag").startsWith("!"));
        // somebody gives him his
        double b = man.survival.getOrDefault(Rules.Stat.BLOOD, man.max(Rules.Stat.BLOOD));
        assertFalse(Bodies.gives(man, v).startsWith("!"));
        assertEquals(b - 0.25 * man.max(Rules.Stat.BLOOD), man.survival.get(Rules.Stat.BLOOD), 1e-6);
        v.survival.put(Rules.Stat.FOOD, 0.0);
        Bodies.gives(man, v);
        Bodies.gives(man, v);
        assertTrue(Bodies.gives(man, v).contains("too little blood"), "under half he gives no more");
        v.survival.put(Rules.Stat.FOOD, v.max(Rules.Stat.FOOD));
        assertTrue(Bodies.drink(v, "a bag").contains("full"));
    }

    @Test
    void aDhampirsBloodIsAtMostHalfOfWhatHeEats() {
        Character d = of("Dhampir");
        d.survival.put(Rules.Stat.FOOD, 0.2 * d.max(Rules.Stat.FOOD));
        assertFalse(Bodies.drink(d, "a bag").startsWith("!"));
        assertTrue(Bodies.drink(d, "a bag").contains("an ordinary portion first"));
        assertFalse(Meals.eat(d, 3, 1, "", new Random(1)).startsWith("!"), "he eats as anybody");
        assertFalse(Bodies.drink(d, "a bag").startsWith("!"));
    }

    @Test
    void theHerdGivesAWeeksBloodWithoutHarmAndFeedsHimAtHome() {
        Production pr = plugin.production;
        Base base = plugin.base;
        base.pools.clear();
        base.putThing("Livestock", 3, 2, "Cattle", 14);
        double week = Bodies.herdWeek(base);
        assertEquals(28, week, 1e-9, "a litre a big head");
        pr.herdBlood = 0;
        Bodies.herdDay(pr, base);
        assertEquals(4, pr.herdBlood, 1e-9);
        for (int k = 0; k < 20; k++) Bodies.herdDay(pr, base);
        assertEquals(week, pr.herdBlood, 1e-9, "never more than a week's");
        Character v = of("Vampire");
        v.survival.put(Rules.Stat.FOOD, 0.4 * v.max(Rules.Stat.FOOD));
        String day = Meals.baseDay(v, pr, base, new Random(1));
        assertTrue(day.contains("l of the herd's blood"), day);
        assertTrue(food(v) > v.max(Rules.Stat.FOOD) - 1e-6 || pr.herdBlood < 1, food(v) + " of " + v.max(Rules.Stat.FOOD) + ", left " + pr.herdBlood);
        assertEquals(14, base.count("Livestock", 3, 2), "the beasts whole");
        v.baseFood = true;
        assertTrue(pr.herdBlood < week);
        pr.herdBlood = 0;
        v.survival.put(Rules.Stat.FOOD, 1.0);
        assertTrue(Meals.baseDay(v, pr, base, new Random(1)).contains("the herd has no blood to give"));
        base.pools.clear();
    }

    @Test
    void takingRootRestsOnATenthOfTheFoodAndOnNoneWithLeavesInSummer() {
        Character e = of("Ent");
        Travel.season = 1;
        double hour = -e.hourly(Rules.Stat.FOOD);
        assertTrue(hour > 0);
        assertTrue(Bodies.root(AirTest.human(), false).startsWith("!"));
        assertTrue(Bodies.root(e, true).startsWith("!"), "not in a fight");
        assertFalse(Bodies.root(e, false).startsWith("!"));
        assertTrue(Bodies.rooted(e) && e.sleeping, "it rests");
        assertEquals(0, e.hourly(Rules.Stat.WATER), 1e-9, "the ground gives it");
        double rest = -e.hourly(Rules.Stat.FOOD);
        assertTrue(rest > 0 && rest <= 0.1 * hour + 1e-9, rest + " of " + hour);
        for (int h = 0; h < 24 * 30; h++) Bodies.hour(e);
        assertEquals(30, e.leafDays, 1e-6);
        assertEquals(0, e.hourly(Rules.Stat.FOOD), 1e-9, "the leaves feed it");
        Travel.season = 0;
        assertTrue(e.hourly(Rules.Stat.FOOD) < 0, "not in winter");
        assertTrue(Bodies.unroot(e).contains("60 minutes"));
        Bodies.hour(e);
        assertTrue(Bodies.rooted(e), "an hour");
        e.clock += 1;
        Bodies.hour(e);
        assertFalse(Bodies.rooted(e) || e.sleeping);
        Bodies.root(e, false);
        e.walking = true;
        Bodies.hour(e);
        assertFalse(Bodies.rooted(e), "a march pulls them out");
    }

    @Test
    void rootedInAFightItTearsLoose() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        assertNull(c.graftGene("Leaves"));
        Bodies.root(c, false);
        Battle.State s = fight(p, 1);
        int hp = c.hp, ap = s.ap;
        Menus.fightActions(p);
        clickAndStay("Tear your roots loose");
        assertFalse(Bodies.rooted(c));
        assertTrue(c.hp < hp && c.hp >= hp - 10);
        assertEquals(ap - 5, s.ap);
    }

    private void clickAndStay(String label) { page().click(label); }

    @Test
    void clothesDoNotFitTheBark() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        p.getInventory().setChestplate(Items.piece(new Character.Worn("Metal Armor", "Chest", 80)));
        assertEquals(0, Bodies.strip(p, c));
        c.template = "Ent";
        assertEquals(1, Bodies.strip(p, c));
        assertTrue(Items.readArmour(p).isEmpty());
        assertTrue(java.util.Arrays.stream(p.getInventory().getStorageContents()).anyMatch(i -> i != null && Items.worn(i) != null), "in his pack");
    }

    @Test
    void theTouchStopsAWoundOrBringsADyingOneBackForHerBlood() {
        Character a = of("Fallen Angel (graced)"), t = AirTest.human();
        assertTrue(Bodies.touch(t, a, new Random(1)).startsWith("!"));
        assertTrue(Bodies.touch(a, t, new Random(1)).contains("whole"));
        double b = a.survival.getOrDefault(Rules.Stat.BLOOD, a.max(Rules.Stat.BLOOD)), f = food(a);
        t.hp = 3;
        t.bleeding = 4;
        String r = Bodies.touch(a, t, new Random(1));
        assertTrue(r.startsWith("the bleeding stops, HP +"), r);
        assertTrue(t.bleeding == 0 && t.hp >= 5 && t.hp <= 23);
        assertEquals(b - 0.1 * a.max(Rules.Stat.BLOOD), a.survival.get(Rules.Stat.BLOOD), 1e-6);
        assertTrue(food(a) < f);
        t.hp = -2;
        assertTrue(Bodies.touch(a, t, new Random(1)).contains("back at 1 HP"));
        assertEquals(1, t.hp);
        a.survival.put(Rules.Stat.BLOOD, 0.4 * a.max(Rules.Stat.BLOOD));
        assertTrue(Bodies.touch(a, t, new Random(1)).startsWith("! too little"));
    }

    @Test
    void theWingsCarryHerThreeTurnsThenRest() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        Battle.State s = fight(p, 1);
        assertTrue(Bodies.fly(p, plugin.battle).startsWith("! no wings"));
        assertNull(c.graftGene("Seraph wings"));
        c.carriedKg = 5;
        for (int turn = 0; turn < 3; turn++) {
            look(p, turn % 2 == 0 ? 0 : 180, 14);
            s.ap = s.apAtAnchor = 10;
            Location from = p.getLocation();
            String r = Bodies.fly(p, plugin.battle);
            assertFalse(r.startsWith("!"), r);
            double d = p.getLocation().distance(from);
            assertTrue(d >= 4 && d <= 10.6, "flown " + d);
            assertEquals(6, s.ap);
            assertTrue(Bodies.fly(p, plugin.battle).startsWith("! once a turn"));
            s.fight.round++;
        }
        assertTrue(Bodies.fly(p, plugin.battle).contains("this one on the ground"));
        s.fight.round++;
        c.carriedKg = 40;
        assertTrue(Bodies.fly(p, plugin.battle).contains("too heavy"));
        c.carriedKg = 5;
        assertFalse(Bodies.fly(p, plugin.battle).startsWith("!"), "rested");
    }

    @Test
    void theLightBlindsWhoLooksAndWearsOff() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        assertNull(c.graftGene("Photophores"));
        Battle.State s = fight(p, 3);
        look(p, 0, 0);
        Battle.Target a = before(p, s, 0, 2), b = before(p, s, 1, 3), far = before(p, s, 2, 8);
        LivingEntity be = (LivingEntity) server.getEntity(s.fight.dummies.get(1));
        Location away = be.getLocation();
        away.setYaw(0);
        be.teleport(away);
        plugin.battle.d100 = () -> 99;
        String r = Bodies.smite(p, plugin.battle);
        assertTrue(a.blind && a.dazzled, r);
        assertFalse(b.blind, "he looks away: " + r);
        assertFalse(far.blind, "out of its reach");
        assertNull(Raiders.morale(a), "a flash breaks nobody");
        Bodies.wearsOff(a);
        assertTrue(a.blind, "his next turn");
        Bodies.wearsOff(a);
        assertFalse(a.blind || a.dazzled);
        assertTrue(Bodies.smite(p, plugin.battle).contains("once a fight"));
    }

    @Test
    void theDisplayPutsThemToFlightForAWhileAndSheStandsStill() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        assertNull(c.graftGene("Seraph wings"));
        Battle.State s = fight(p, 3);
        look(p, 0, 0);
        Battle.Target a = before(p, s, 0, 5), robot = before(p, s, 1, 7), mad = before(p, s, 2, 9);
        a.runAway = 40;
        robot.machine = true;
        mad.runAway = 0;
        int ac = Battle.cosAc(s);
        String r = Bodies.awe(p, plugin.battle);
        assertTrue(a.flees && a.scared && a.scare >= 1 && a.scare <= 4, r);
        assertFalse(robot.flees || mad.flees, r);
        assertEquals(0, s.ap, "she stands still");
        assertEquals(ac - 10, Battle.cosAc(s), "easier to hit");
        int n = a.scare;
        for (int k = 0; k < n; k++) { Bodies.wearsOff(a); assertTrue(a.flees); }
        Bodies.wearsOff(a);
        assertFalse(a.flees, "it wears off");
        s.fight.round += 1;
        s.ap = 10;
        assertEquals(ac, Battle.cosAc(s), "her next turn");
        assertTrue(Bodies.awe(p, plugin.battle).contains("once a fight"));
    }
}
