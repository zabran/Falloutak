package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** The 214th's eight perks, what a word to all of one's animals costs, and what Pilot and Computer Science give by themselves (*Nothing Wasted*: {@link HarvestTest}). */
class EightPerksTest extends MockGame {
    private final java.util.function.BooleanSupplier grey = Feats.grey;

    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); Travel.season = 1; Snares.next = null; Feats.grey = grey; }

    private static void perk(Character c, String n) { c.perks.add(new Character.Feat(n, "", "")); }

    private static void set(Character c, String skill, double to) { c.points[Rules.skillIndex(skill)] += to - c.skill(skill); }

    private Battle.State fight(PlayerMock p, String kind, int n, Arena.Mode mode) {
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get(kind), "fight", n), mode != Arena.Mode.AMBUSHED));
        Travel.sceneTerrain = "field";
        String r = Travel.battleMap(plugin, p, mode);
        assertFalse(r.startsWith("!"), r);
        Battle.State s = plugin.battle.state(p);
        s.ap = s.apAtAnchor = 40;
        s.enemyTurn = false;
        return s;
    }

    @Test
    void theyAreInTheBookAtTheirGates() {
        for (String[] x : new String[][]{{"Sapper", "75"}, {"Nothing Wasted", "75"}, {"Radio Ham", "75"}, {"Alpha", "125"}, {"Getaway Driver", "75"}, {"Snatcher", "75"}, {"Grey Eminence", "125"}, {"One Eye Open", "75"}})
            assertEquals(Integer.parseInt(x[1]), Data.PERKS.get(x[0]).alts().get(0).value(), x[0]);
    }

    @Test
    void sapper() {
        Character c = new Character();
        for (Data.TrapDef d : Data.TRAPS.values()) assertEquals(d.ap(), Feats.setAp(c, d), d.name());
        assertEquals(Snares.DISARM_AP, Feats.apartAp(c));
        perk(c, "Sapper");
        for (Data.TrapDef d : Data.TRAPS.values()) if (d.ap() >= 0) assertTrue(Feats.setAp(c, d) <= 2, d.name());
        assertEquals(2, Feats.apartAp(c));
        // one of theirs, taken apart, laid again in the same fight: anybody's
        PlayerMock p = player();
        Battle.State s = fight(p, "raiders:pond", 2, Arena.Mode.AMBUSH);
        Character me = plugin.character(p);
        set(me, "Survival", 200);
        set(me, "Crafting", 200);
        s.fight.traps.clear();
        Location l = p.getLocation();
        Battle.Trap t = new Battle.Trap(Data.TRAPS.get("Bear trap"), l.getBlockX() + 1, l.getBlockY(), l.getBlockZ(), null, 40, 0);
        t.owner = "the Pond raiders";
        t.known = true;
        s.fight.traps.add(t);
        assertTrue(Snares.disarm(p, plugin.battle, t).contains("Q lays it again"));
        assertTrue(java.util.Arrays.stream(s.saved).anyMatch(i -> i != null && Items.made(Items.id(i)) != null && Items.made(Items.id(i)).name.equals("Bear trap")));
        Menus.fightActions(p);
        assertTrue(page().toString().contains("Set a Bear trap") && page().toString().contains(Data.TRAPS.get("Bear trap").ap() + " AP"), "it stands among what he may set, with its price");
        plugin.battle.stop(p);
    }

    @Test
    void radioHam() {
        Character c = new Character();
        Battle.Fight f = new Battle.Fight("them");
        Battle.Target drone = Arena.target(Arena.FOES.get("drone-rifle"), "a drone", new Random(1));
        drone.net = true;
        assertEquals(20, Hack.reach(f, drone, "Software radio", c), 1e-9);
        perk(c, "Radio Ham");
        assertEquals(40, Hack.reach(f, drone, "Software radio", c), 1e-9);
        assertEquals(Hack.PORT, Hack.reach(f, drone, "", c), 1e-9, "no radio, no reach");
        assertTrue(Hack.onAir("patrol:count") && Hack.onAir("traders") && Hack.onAir("army:russia-pl") && !Hack.onAir("raiders:pond") && !Hack.onAir("bands") && !Hack.onAir("creature:boar"));
        // the road: who is on the air, and which way
        int i = (int) Math.floor(Travel.pi), j = (int) Math.floor(Travel.pj);
        Travel.map.bases.clear();
        Travel.map.bases.add(new WorldMap.Src("army:russia-pl", "camp", "russia", "army", i + 2, j, 50, 0, 8, 6, false, false));
        Travel.map.bases.add(new WorldMap.Src("raiders:pond", "camp", "pond", "raiders", i, j + 1, 50, 0, 8, 6, false, false));
        String air = Hack.heard(Travel.map, i + 0.5, j + 0.5);
        assertTrue(air.startsWith("On the air: ") && air.contains("to the south") && !air.contains(Travel.map.kinds.get("raiders:pond").name()), air);
        assertEquals("to the north-west", Hack.way(-3, -3));
        assertEquals("from here", Hack.way(0.2, 0));
        // nobody with a radio ambushes him
        for (boolean ham : new boolean[]{false, true}) {
            Character w = new Character();
            if (ham) perk(w, "Radio Ham");
            w.base[Rules.P] = 1;
            Travel.scene.clear();
            Travel.meet(List.of(new WorldMap.Encounter(Travel.map.kinds.get("patrol:union"), "fight", 3), new WorldMap.Encounter(Travel.map.kinds.get("raiders:pond"), "fight", 3)), List.of(w), w, new Random(3), new StringBuilder());
            for (Travel.Met m : Travel.scene) if (m.e.kind().key().equals("patrol:union")) assertTrue(!ham || m.seen, "heard before seen");
            if (ham) assertTrue(Travel.scene.stream().anyMatch(m -> m.e.kind().key().equals("patrol:union") && m.seen));
        }
        Travel.scene.clear();
        // the false order
        PlayerMock p = player();
        Battle.State s = fight(p, "patrol:count", 2, Arena.Mode.AMBUSH);
        assertTrue(s.fight.targets.values().stream().allMatch(t -> t.radio));
        assertTrue(Feats.falseOrder(plugin.battle, p).startsWith("!"));
        perk(plugin.character(p), "Radio Ham");
        assertTrue(Feats.falseOrder(plugin.battle, p).contains("2 heard it"));
        for (Battle.Target t : s.fight.targets.values()) assertEquals((Rules.ap(t.a) + 1) / 2, t.apLoss);
        assertTrue(Feats.falseOrder(plugin.battle, p).startsWith("!"), "once");
        plugin.battle.stop(p);
        Travel.scene.clear();
        s = fight(p, "raiders:pond", 2, Arena.Mode.AMBUSH);
        assertTrue(Feats.falseOrder(plugin.battle, p).contains("nobody here has a radio"));
        plugin.battle.stop(p);
    }

    @Test
    void oneWordToAllAndTheAlphasPack() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        String me = p.getUniqueId().toString();
        set(c, "Biology", 50);
        Production.Beast[] dogs = new Production.Beast[4];
        for (int k = 0; k < 4; k++) dogs[k] = TrainingTest.taught(plugin, "Dogs", Training.Task.FIGHT);
        int with = 0;
        for (Production.Beast b : dogs) if (!Training.take(plugin.production, b, me).startsWith("!")) with++;
        assertEquals(4, with, "the 216th: no count, only their needs ({@link CompanyTest})");
        perk(c, "Alpha");
        Battle.State s = fight(p, "creature:wolves", 2, Arena.Mode.AMBUSH);
        List<UUID> all = Training.pack(s.fight, p.getUniqueId());
        assertEquals(4, all.size());
        List<UUID> wolves = s.fight.targets.entrySet().stream().filter(e -> !e.getValue().ally).map(java.util.Map.Entry::getKey).toList();
        double ap = s.ap;
        String r = plugin.battle.orderAll(p, wolves.get(0), false);
        assertFalse(r.startsWith("!"), r);
        assertEquals(ap - 1, s.ap, "one word for all four");
        for (UUID u : all) assertEquals(wolves.get(0), s.fight.targets.get(u).setOn);
        Battle.Target one = s.fight.targets.get(all.get(0));
        assertEquals(3, Training.pack(s.fight, one, wolves.get(0)));
        assertEquals(0, Training.pack(s.fight, one, wolves.get(1)), "nobody of his is on that one");
        for (int k = 0; k < 3; k++) {   // seven on one prey: four count, more have no room round it
            Battle.Target more = Training.figure(dogs[0], "Rex " + k, new Random(k));
            more.beastOf = p.getUniqueId();
            more.beastId = "more" + k;
            more.setOn = wolves.get(0);
            s.fight.targets.put(UUID.randomUUID(), more);
        }
        assertEquals(Training.ALPHA_MOST, Training.pack(s.fight, one, wolves.get(0)));
        s.fight.targets.values().removeIf(t -> t.beastId != null && t.beastId.startsWith("more"));
        c.perks.removeIf(x -> x.name().equals("Alpha"));
        assertEquals(0, Training.pack(s.fight, one, wolves.get(0)), "only with their Alpha");
        set(c, "Biology", 100);
        ap = s.ap;
        assertTrue(plugin.battle.orderAll(p, null, true).contains("to heel"));
        assertEquals(ap, s.ap, "from Biology 100 no AP");
        for (UUID u : all) assertTrue(s.fight.targets.get(u).heel);
        Menus.fightActions(p);
        assertTrue(page().toString().contains("All 4 of yours: go"));
        plugin.battle.stop(p);
    }

    @Test
    void getawayDriver() {
        Character c = new Character();
        set(c, "Pilot", 75);
        assertEquals(1, Feats.getaway(c), 1e-9);
        assertEquals(Driving.CATCH, Feats.lostAt(c));
        perk(c, "Getaway Driver");
        assertEquals(0.5, Feats.getaway(c), 1e-9);
        assertEquals(15, Feats.lostAt(c));
        double last = 1;
        for (int k = 75; k <= 300; k += 25) { set(c, "Pilot", k); double x = Driving.takes(k) * Feats.getaway(c); assertTrue(x < last, k + ": " + x); last = x; }
        assertEquals(0, last, 1e-9, "nothing at the best");
    }

    @Test
    void snatcher() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        set(c, "Athletics", 300);
        perk(c, "Snatcher");
        Battle.State s = fight(p, "raiders:pond", 1, Arena.Mode.AMBUSH);
        UUID u = s.fight.dummies.get(0);
        Battle.Target t = s.fight.targets.get(u);
        t.surprised = true;
        LivingEntity e = (LivingEntity) server.getEntity(u);
        Location l = p.getLocation().clone().add(0, 0, 1.2);
        l.setYaw(0);
        l.setPitch(0);
        e.teleport(l);
        assertTrue(Subdue.choke(p, plugin.battle, u).contains("out cold, alive"));
        assertEquals(40 - Subdue.CHOKE_AP / 2, s.ap);
        assertTrue(t.spared);
        s.guns = 0;
        s.gentle = true;
        Battle.Weapon club = Battle.GEAR.get("Club");
        assertEquals((club.modes.get(0).ap() + 1) / 2, plugin.battle.modes(s, club, p.getLocation()).stream().filter(m -> m.name().equals(Subdue.MODE)).findFirst().orElseThrow().ap());
        // he is talked round the same day, a step easier
        Loot.Body x = new Loot.Body(t, new Random(1));
        plugin.battle.stop(p);
        plugin.roster.pop.people.removeIf(m -> m.captive);
        Loot.captive(plugin, x);
        Population.Person m = Captives.of(plugin.roster.pop).get(0);
        assertEquals(Captives.LOYALTY.get("raider") - 1, m.loyalty);
        assertNull(Captives.notYet(m, m.since + 1, -1_000_000));
        assertFalse(Captives.talk(m, 49, m.since + 1).ok());
        assertNotNull(Captives.notYet(m, m.since + 2, -1_000_000), "one try, then the week as with anybody");
    }

    @Test
    void greyEminence() {
        Population pop = new Population();
        Population.Group g = new Population.Group();
        g.name = "Diggers";
        pop.groups.add(g);
        pop.laws.put("rations", "hunger");
        Feats.grey = () -> false;
        Society.politics(pop, g, 0, 0.1, false, "food", false);
        double hard = Society.lawsFavour(pop, "Diggers", "food", false, false), sum = Society.sum(g.loyaltyLines, 0);
        assertTrue(hard < 0);
        Feats.grey = () -> true;
        Society.politics(pop, g, 0, 0.1, false, "food", false);
        assertEquals(sum - hard / 2, Society.sum(g.loyaltyLines, 0), 1e-9);
        // a scheme that would succeed this very week is heard of first
        Random sure = new Random() { @Override public double nextDouble() { return 0; } };
        for (boolean on : new boolean[]{false, true}) {
            Society.Scheme s = new Society.Scheme();
            s.kind = "incite"; s.schemer = "Krutor"; s.side = "Raiders"; s.target = "Diggers"; s.skill = 300; s.defence = 0;
            pop.schemes.clear();
            pop.schemes.add(s);
            Feats.grey = () -> on;
            Society.Roll r = Society.roll(pop, sure, n -> 0, 0).get(0);
            assertEquals(!on, r.done());
            if (on) { assertTrue(r.found() && s.discovered); assertTrue(Society.roll(pop, sure, n -> 0, 0).get(0).done(), "a week's warning, no more"); }
        }
    }

    @Test
    void oneEyeOpen() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        c.base[Rules.P] = 10;
        Battle.State s = fight(p, "raiders:pond", 2, Arena.Mode.AMBUSHED);
        assertTrue(s.fight.enemiesFirst && !s.fight.awake);
        double near = nearest(p, s);
        plugin.battle.stop(p);
        Travel.scene.clear();
        perk(c, "One Eye Open");
        s = fight(p, "raiders:pond", 2, Arena.Mode.AMBUSHED);
        assertTrue(!s.fight.enemiesFirst && s.fight.awake);
        List<Battle.TurnBlock> bs = plugin.battle.order(s.fight);
        assertTrue(bs.get(0).party(), "the quicker one first");
        assertTrue(nearest(p, s) > near, "in cover at the edge, not in their ring");
        c.base[Rules.P] = 1;
        assertFalse(plugin.battle.order(s.fight).get(0).party(), "and a slow one is a slow one");
        plugin.battle.stop(p);
    }

    private double nearest(PlayerMock p, Battle.State s) {
        return s.fight.targets.keySet().stream().mapToDouble(u -> server.getEntity(u).getLocation().distance(p.getLocation())).min().orElseThrow();
    }

    // ------------------------------------------------------------------ what the two skills give by themselves
    @Test
    void pilotIsAReflexAndDrivesThePowerArmour() {
        Character c = new Character();
        set(c, "Pilot", 0);
        int i = c.initiative();
        set(c, "Pilot", 100);
        assertEquals(i + 10, c.initiative());
        for (String s : Data.ARMOUR.get("Power Armor").pieces()) c.armour.put(s, new Character.Worn("Power Armor", s, 100));
        double whole = Data.ARMOUR.get("Power Armor").weightKg();
        assertEquals(whole, c.wornKg(), 1e-6, "untrained: dead weight");
        assertNull(c.paHour());
        assertEquals(1, c.paHours, 1e-9, "Pilot over 50 learns it too");
        c.paHours = Character.PA_SELF_HOURS;
        assertEquals(whole / 4, c.wornKg(), 1e-6);
        set(c, "Pilot", 0);
        assertEquals(whole / 2, c.wornKg(), 1e-6, "as it was before the 214th");
        set(c, "Pilot", 250);
        assertEquals(0, c.wornKg(), 1e-6);
        assertEquals(0, c.armourClass());
    }

    @Test
    void computerScienceTunesWhatIsSmartAndComputesFirst() {
        Character c = new Character();
        set(c, "Computer Science", 0);
        assertEquals(0, Hack.tuned(c));
        assertEquals(1, Hack.models(List.of(new Production.Worker("a", "a", c))), 1e-9);
        set(c, "Computer Science", 105);
        assertEquals(10, Hack.tuned(c));
        assertEquals(1.105, Hack.models(List.of(new Production.Worker("b", "b", new Character()), new Production.Worker("a", "a", c))), 1e-9);
        assertEquals(1, Hack.models(List.of()), 1e-9);
    }
}
