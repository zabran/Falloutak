package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 28 (RULED 11-30, OPEN 46 and 49-54, `05d-MACHINES` §2): the players' own drones. The designs (the kite at Tier I, the home-built
 * FPV at Tier II, most at Tier III, Tier IV thinking for itself); a drone on the belt is its controller: right click launches it (2 AP),
 * again he flies it as the drone, on its own AP (his 5, none with Drone Jockey); its attacks by his Pilot (its gun with his rounds, the
 * FPV's dive, the bomber's drop of his grenades); the home-built's link and the kite's line; the battery by the rounds; back in his gear
 * after the fight at its condition and battery, or gone.
 */
class PlayerDronesTest extends MockGame {

    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); }

    private static Production.Design design(String name) {
        Production.Design d = Production.design("Drones", name);
        assertNotNull(d, name);
        return d;
    }

    /** A battle map with two raiders, the drone on his belt (hotbar key 3) before it, his other gear in his pack. */
    private Battle.State fight(PlayerMock p, ItemStack drone, ItemStack... gear) {
        p.getInventory().setItem(2, drone);
        for (ItemStack g : gear) p.getInventory().addItem(g);
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("raiders:pond"), "fight", 2), true));
        Travel.sceneTerrain = "road";
        String r = Travel.battleMap(plugin, p, Arena.Mode.AMBUSH);
        assertTrue(r.startsWith("AMBUSH"), r);
        Battle.State s = plugin.battle.state(p);
        assertTrue(s.own);
        assertNotNull(Items.made(Items.id(p.getInventory().getItem(2))), "the drone stays on his belt");
        return s;
    }

    private static UUID first(Battle.State s) { assertEquals(1, s.launched.size(), "one drone up"); return s.launched.keySet().iterator().next(); }

    private Battle.Target up(Battle.State s) { return s.fight.targets.get(first(s)); }

    private LivingEntity body(UUID u) { return (LivingEntity) server.getEntity(u); }

    /** An enemy raider of the fight. */
    private LivingEntity enemy(Battle.State s) {
        for (UUID u : s.fight.dummies) if (!s.fight.targets.get(u).ally) return body(u);
        throw new AssertionError("no enemy");
    }

    /** Air round a spot (the road map's cover out of the line). */
    private void clear(Location at, int r) {
        for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) for (int y = 0; y <= 6; y++)
            world.getBlockAt(at.getBlockX() + x, at.getBlockY() + y, at.getBlockZ() + z).setType(Material.AIR);
    }

    /** +1 or −1: along x toward the battle map's middle (a few blocks that way never reach its edge). */
    private static int inward(Battle.State s, Location from) { return from.getX() < s.fight.field.getCenterX() ? 1 : -1; }

    /** His eyes turned on the enemy's chest. */
    private void look(PlayerMock p, LivingEntity at) {
        Location l = p.getLocation();
        l.setDirection(at.getLocation().add(0, at.getHeight() / 2, 0).toVector().subtract(p.getEyeLocation().toVector()));
        p.teleport(l);
    }

    @Test
    void theDesignsAreTheRuledOnes() {
        Production.Design kite = design("Spotter kite"), fpv = design("Home-built FPV");
        assertEquals(1, kite.tier, "the kite is THE GATE's Tier I");
        assertEquals(30, kite.drone.link, "its line");
        assertEquals(0, kite.drone.minutes, 1e-9, "the wind, no battery");
        assertEquals(2, fpv.tier, "the home-built FPV at Tier II");
        assertEquals(100, fpv.drone.link, "the link only for the cheap one (*\"only for T2\"*)");
        assertTrue(fpv.drone.once && fpv.drone.falls);
        for (String n : new String[]{"FPV strike drone", "Recon quadcopter", "Bomber hexacopter", "Rifle drone", "Wheeled combat robot",
                "Tracked combat robot", "Fusion recon drone", "Fusion bomber"}) {
            Production.Design d = design(n);
            assertEquals(3, d.tier, n + ": most at Tier III, the fusion ones too");
            assertEquals(0, d.drone.link, n + ": kilometres of range");
            assertNotNull(Arena.FOES.get(d.drone.foe), n + "'s statblock");
        }
        assertEquals(5 * design("Bomber hexacopter").drone.load, design("Fusion bomber").drone.load, "× 5 the load on a fusion cell");
        assertEquals(3 * 24 * 60, design("Fusion recon drone").drone.minutes, 1e-9, "a fusion cell's 3 days of use");
        Production.Design hunter = design("Autonomous hunter drone");
        assertEquals(4, hunter.tier);
        assertTrue(hunter.drone.thinks, "Tier IV thinks for itself");
        assertNotNull(Arena.FOES.get(hunter.drone.foe));
        Production.Design jammer = Production.design("Alarms", "Drone jammer");
        assertNotNull(jammer);
        assertEquals(3, jammer.tier);
        assertTrue(Data.PERKS.get("Drone Jockey").effect().contains("none of your AP"), "Drone Jockey as ruled");
    }

    @Test
    void launchItThenFlyItOnItsOwnAp() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        Battle.State s = fight(p, Items.made(design("Recon quadcopter"), 1, 100));
        int ap0 = s.ap;
        String m = plugin.battle.useBelt(p, s, c, 2);
        assertNotNull(m);
        assertEquals(ap0 - PlayerDrones.LAUNCH_AP, s.ap, "launched: 2 AP");
        Battle.Target t = up(s);
        assertNotNull(t);
        assertTrue(t.ally && t.paid, "the party's, no kill XP");
        assertEquals(p.getUniqueId(), t.owner);
        assertEquals((int) Math.round(c.skill("Pilot")), t.skill, "its attacks by his Pilot");
        Location bodyAt = p.getLocation().clone();
        plugin.battle.useBelt(p, s, c, 2);   // again: he flies it
        assertNotNull(s.flight, m);
        assertEquals(Rules.ap(t.a), s.ap, "the drone's own AP");
        LivingEntity drone = body(first(s));
        assertEquals(drone.getLocation().getY(), p.getLocation().getY(), 1e-6, "his eyes are the drone's (it hovers)");
        assertTrue(drone.getLocation().getY() > bodyAt.getY() + 1, "a flyer up at its hover height");
        assertEquals("droneback", plugin.battle.id(p.getInventory().getItem(8)));
        plugin.battle.drones.click(p, s, c, "droneback", true, false);
        assertNull(s.flight);
        assertEquals(ap0 - PlayerDrones.LAUNCH_AP - PlayerDrones.TAKE_AP, s.ap, "his turn goes on: 5 of his AP for flying it");
        assertEquals(bodyAt.getBlockX(), p.getLocation().getBlockX());
        assertEquals(bodyAt.getBlockZ(), p.getLocation().getBlockZ(), "back where his body stood");
        plugin.battle.stop(p);
    }

    @Test
    void droneJockeyFliesItForNoneOfHisAp() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        c.perks.add(new Character.Feat("Drone Jockey", "", ""));
        Battle.State s = fight(p, Items.made(design("Recon quadcopter"), 1, 100));
        int ap0 = s.ap;
        plugin.battle.useBelt(p, s, c, 2);
        plugin.battle.useBelt(p, s, c, 2);
        assertNotNull(s.flight);
        plugin.battle.drones.click(p, s, c, "droneback", true, false);
        assertEquals(ap0 - PlayerDrones.LAUNCH_AP, s.ap, "*\"the dron uses his own AP, unrelated to yours\"*");
        plugin.battle.stop(p);
    }

    @Test
    void eachBlockFlownCostsTheDronesAp() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        Battle.State s = fight(p, Items.made(design("Recon quadcopter"), 1, 100));
        plugin.battle.useBelt(p, s, c, 2);
        plugin.battle.useBelt(p, s, c, 2);
        Battle.Target t = up(s);
        int ap = Rules.ap(t.a);
        double per = PlayerDrones.perBlock(ap, t.drone.move());
        assertEquals((double) ap / 25, per, 1e-9, "the recon's 25 blocks a turn");
        Location from = p.getLocation().clone();
        clear(from.clone().add(0, -1, 0), 6);
        Location to = from.clone().add(inward(s, from) * 4, 1, 0);   // 4 along and 1 up: a flyer pays the height too
        plugin.battle.onMove(new PlayerMoveEvent(p, from, to));
        assertEquals((int) Math.floor(ap - 5 * per + 1e-9), s.ap, "5 blocks of flight");
        LivingEntity drone = body(first(s));
        assertEquals(to.getBlockX(), drone.getLocation().getBlockX(), "the drone flies with his eyes");
        assertEquals(to.getBlockY(), drone.getLocation().getBlockY());
        plugin.battle.stop(p);
    }

    @Test
    void theHomeBuiltsLinkAndTheKitesLineHoldThem() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        Battle.State s = fight(p, Items.made(design("Home-built FPV"), 1, 100));
        plugin.battle.useBelt(p, s, c, 2);
        plugin.battle.useBelt(p, s, c, 2);
        Location body = s.flight.body;
        assertEquals("its link reaches 100 blocks from you", plugin.battle.drones.beyond(p, s, body.clone().add(101, 0, 0)));
        assertNull(plugin.battle.drones.beyond(p, s, body.clone().add(inward(s, body) * 10, 2, 0)), "near: free");
        plugin.battle.stop(p);
        PlayerMock q = player();
        Battle.State k = fight(q, Items.made(design("Spotter kite"), 1, 100));
        plugin.battle.useBelt(q, k, plugin.character(q), 2);
        plugin.battle.useBelt(q, k, plugin.character(q), 2);
        assertEquals("its line reaches 30 blocks from you", plugin.battle.drones.beyond(q, k, k.flight.body.clone().add(0, 0, 31)));
        plugin.battle.stop(q);
    }

    @Test
    void theRifleDroneFiresHisRoundsByPilotAndItIsThePartysDoing() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        Production.Design ball = Production.design("5.56x45 rounds", "5.56 ball");
        assertNotNull(ball);
        Battle.State s = fight(p, Items.made(design("Rifle drone"), 1, 100), Items.made(ball, 30, 100));
        plugin.battle.useBelt(p, s, c, 2);
        Battle.Target t = up(s);
        assertTrue(t.gun.ammoKind.startsWith("5.56"), t.gun.name);
        assertEquals(Math.min(t.gun.magazine, 30), t.ammo, "its magazine from his own rounds");
        assertEquals(30 - t.ammo, Battle.reserveOf(s, "5.56x45 rounds"));
        plugin.battle.useBelt(p, s, c, 2);
        LivingEntity drone = body(first(s)), foe = enemy(s);
        Battle.Target o = s.fight.targets.get(foe.getUniqueId());
        clear(drone.getLocation().clone().add(0, -4, 0), 5);
        foe.teleport(drone.getLocation().clone().add(0, -3, 3));
        look(p, foe);
        o.touched = false;
        int hp = o.hp, before = t.ammo;
        plugin.battle.d100 = () -> 2;   // every roll hits
        said(p);
        plugin.battle.drones.click(p, s, c, "dronegun", true, false);
        String heard = said(p);
        assertTrue(heard.contains(t.name + " fires at " + o.name) || heard.contains(t.name + " fires a burst of"), heard);
        assertTrue(o.hp < hp, heard);
        assertTrue(o.touched && o.byParty, "the party's doing: its kill XP the party's");
        int spent = before - t.ammo;
        assertTrue(spent > 0);
        assertEquals(spent, (int) s.used.getOrDefault(t.loadKey, 0), "his rounds spent, taken from his gear after the fight");
        plugin.battle.stop(p);
    }

    @Test
    void theFpvDivesBurstsAndIsSpent() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        Battle.State s = fight(p, Items.made(design("FPV strike drone"), 1, 100));
        plugin.battle.useBelt(p, s, c, 2);
        plugin.battle.useBelt(p, s, c, 2);
        Battle.Target t = up(s);
        LivingEntity foe = enemy(s);
        Battle.Target o = s.fight.targets.get(foe.getUniqueId());
        o.hp = 1000;   // it stands through the blast
        clear(p.getLocation().clone().add(0, -4, 0), 4);
        Location over = foe.getLocation().clone().add(1, 1, 0);
        p.teleport(over);
        body(first(s)).teleport(over);
        look(p, foe);
        plugin.battle.d100 = () -> 2;
        said(p);
        plugin.battle.drones.click(p, s, c, "dronedive", true, false);
        String heard = said(p);
        assertTrue(heard.contains(t.name + " dives at " + o.name) && heard.contains("HIT"), heard);
        assertTrue(o.hp < 1000, "the blast on it: " + heard);
        assertTrue(o.byParty, "the party's doing");
        assertTrue(t.dead, "spent in its own blast");
        assertNull(s.flight, "back in his body");
        plugin.battle.stop(p);
        int left = 0;
        for (ItemStack it : p.getInventory().getContents()) if (it != null && String.valueOf(Items.id(it)).contains("FPV strike drone")) left += it.getAmount();
        assertEquals(0, left, "spent: gone from his gear");
    }

    @Test
    void theBomberDropsHisGrenadesFromStraightAbove() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        Production.Design frag = Production.design("Grenades", "Frag grenade");
        Battle.State s = fight(p, Items.made(design("Bomber hexacopter"), 1, 100), Items.made(frag, 2, 100));
        assertEquals(2, s.quick.get("grenade"));
        plugin.battle.useBelt(p, s, c, 2);
        Battle.Target t = up(s);
        assertEquals(2, t.bombs, "his 2 grenades, it carries up to 3");
        assertEquals(0, s.quick.get("grenade"));
        plugin.battle.useBelt(p, s, c, 2);
        LivingEntity foe = enemy(s);
        Battle.Target o = s.fight.targets.get(foe.getUniqueId());
        o.hp = 1000;
        clear(foe.getLocation(), 2);
        Location aside = foe.getLocation().clone().add(4, 4, 0);
        p.teleport(aside);
        look(p, foe);
        said(p);
        plugin.battle.drones.click(p, s, c, "dronedrop", true, false);
        String aside0 = said(p) + " | bar: " + s.lastEvent;
        assertTrue(aside0.contains("fly straight over it"), "only from straight above: " + aside0);
        assertEquals(2, t.bombs);
        Location over = foe.getLocation().clone().add(0, 4, 0);
        over.setPitch(90);
        p.teleport(over);
        plugin.battle.d100 = () -> 2;
        plugin.battle.drones.click(p, s, c, "dronedrop", true, false);
        String heard = said(p);
        assertTrue(heard.contains(t.name + " drops a grenade on " + o.name), heard);
        assertEquals(1, t.bombs);
        assertTrue(o.hp < 1000, heard);
        assertEquals(1, (int) s.used.getOrDefault("grenade", 0), "one of his grenades used");
        plugin.battle.stop(p);
    }

    @Test
    void itsBatteryRunsByTheRoundsAndAFlatOneCannotGoUp() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        Battle.State s = fight(p, Items.made(design("Recon quadcopter"), 1, 100));
        plugin.battle.useBelt(p, s, c, 2);
        Battle.Target t = up(s);
        assertEquals(30, t.charge, 1e-9, "a full battery");
        plugin.battle.drones.roundOver(s.fight);
        assertEquals(30 - PlayerDrones.ROUND_MIN, t.charge, 1e-9, "a round = 6 s of it");
        t.charge = PlayerDrones.ROUND_MIN;
        said(p);
        plugin.battle.drones.roundOver(s.fight);
        assertTrue(t.stopped, "flat: it lands");
        assertTrue(said(p).contains("battery is flat"));
        assertTrue(plugin.battle.useBelt(p, s, c, 2).contains("battery is flat"), "a flat one cannot be flown");
        plugin.battle.stop(p);
        PlayerMock q = player();
        Battle.State k = fight(q, Items.drone(design("Recon quadcopter"), 100, 0));
        int ap = k.ap;
        assertTrue(plugin.battle.useBelt(q, k, plugin.character(q), 2).contains("is flat"));
        assertTrue(k.launched.isEmpty());
        assertEquals(ap, k.ap, "no AP for a launch that cannot happen");
        plugin.battle.stop(q);
    }

    @Test
    void afterTheFightItComesBackAtItsConditionAndBattery() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        Production.Design d = design("Recon quadcopter");
        Battle.State s = fight(p, Items.made(d, 1, 100));
        plugin.battle.useBelt(p, s, c, 2);
        Battle.Target t = up(s);
        t.hp = Math.max(1, t.hpMax / 2);
        t.charge = 12.3;
        plugin.battle.stop(p);
        ItemStack back = null;
        for (ItemStack it : p.getInventory().getContents()) if (it != null && String.valueOf(Items.id(it)).contains("Recon quadcopter")) back = it;
        assertNotNull(back);
        assertEquals(100.0 * t.hp / t.hpMax, Items.madeCondition(back), 0.01, "its condition by its HP");
        assertEquals(12.3, Items.charge(back, d.drone), 1e-9, "its battery as it was");
    }

    @Test
    void theEnemiesGoForHisDrone() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        Battle.State s = fight(p, Items.made(design("Wheeled combat robot"), 1, 100));
        UUID drone = first(s);   // it came along with the company: up from the start
        LivingEntity foe = enemy(s);
        clear(foe.getLocation(), 3);
        body(drone).teleport(foe.getLocation().clone().add(1, 0, 0));   // beside the raider, the player far off
        Object prey = plugin.battle.raiders.prey(s.fight, foe.getUniqueId(), plugin.battle.players(s.fight));
        assertEquals(drone, prey, "the raider goes for the drone beside him");
        plugin.battle.stop(p);
    }

    @Test
    void inThePackADroneWeighsItsMassAndTheLargeOnesGoWithTheCompany() {   // Marek 11-30: *"it has its full weight"*
        for (String n : new String[]{"Spotter kite", "Home-built FPV", "FPV strike drone", "Recon quadcopter", "Bomber hexacopter", "Rifle drone"}) {
            Production.Design d = design(n);
            assertFalse(PlayerDrones.company(d), n + ": baggage");
            assertEquals(Arena.FOES.get(d.drone.foe).massKg(), Items.kg(Items.madeId(d)), 1e-9, n + ": its own mass in the pack");
        }
        assertEquals(50, Items.kg(Items.madeId(design("Rifle drone"))), 1e-9, "the TIKAD's 50 kg: heavy baggage");
        for (String n : new String[]{"Wheeled combat robot", "Tracked combat robot", "Fusion recon drone", "Fusion bomber", "Autonomous hunter drone"}) {
            Production.Design d = design(n);
            assertTrue(PlayerDrones.company(d), n + ": too heavy to carry, or the power to keep up");
            assertEquals(PlayerDrones.CONTROLLER_KG, Items.kg(Items.madeId(d)), 1e-9, n + ": only its controller in the pack");
        }
        assertTrue(Items.kg(Items.madeId(design("Wheeled combat robot"))) < 1, "never 330 kg in a pack");
    }

    @Test
    void theCompanysDroneIsUpBesideHimFromTheStart() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        Battle.State s = fight(p, Items.made(design("Tracked combat robot"), 1, 100));
        assertEquals(c.apMax(), s.ap, "no AP: it came along");
        UUID drone = first(s);
        assertEquals(drone, Items.up(p.getInventory().getItem(2)), "the controller on his belt names it");
        assertTrue(body(drone).getLocation().distance(p.getLocation()) <= 4, "beside him");
        Battle.Target t = up(s);
        assertTrue(t.ally && t.owner.equals(p.getUniqueId()));
        assertEquals("12.7 heavy machine gun", t.gun.name, "its statblock's first gun");
        plugin.battle.useBelt(p, s, c, 2);   // the controller: he flies it at once
        assertNotNull(s.flight);
        assertEquals(drone, s.flight.drone);
        plugin.battle.stop(p);
    }

    @Test
    void theHighGroundGivesASlightAdvantage() {   // Marek 11-30: *"height should give some slight advantage"*
        assertEquals(0, Combat.heightTerm(1.9));
        assertEquals(5, Combat.heightTerm(2));
        assertEquals(5, Combat.heightTerm(3.9));
        assertEquals(10, Combat.heightTerm(4));
        assertEquals(10, Combat.heightTerm(30));
        assertEquals(0, Combat.heightTerm(-6), "from below: nothing");
        Combat.Shot sh = new Combat.Shot();
        sh.skill = 50;
        sh.blocks = 5;
        sh.range = 30;
        sh.perception = 5;
        int level = Combat.toHit(sh).chance();
        sh.above = 4;
        Combat.ToHit up = Combat.toHit(sh);
        assertEquals(level + 10, up.chance());
        assertEquals(10, up.terms().get("from above"));
        sh.melee = true;
        assertFalse(Combat.toHit(sh).terms().containsKey("from above"), "a blow: the high ground is no help");
    }
}
