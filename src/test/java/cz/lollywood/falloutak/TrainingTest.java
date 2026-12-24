package cz.lollywood.falloutak;

import cz.lollywood.falloutak.Production.Beast;
import cz.lollywood.falloutak.Production.Building;
import cz.lollywood.falloutak.Training.Kind;
import cz.lollywood.falloutak.Training.Task;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** The 200th, Marek 12-23: *"There should be training animals to do various tasks (raiding, guarding, houling, attacking, pulling vehicals, finding things...
 *  etc.) - please, that one needs some game rules."* ({@link Training}, Lore `07c` §6) */
class TrainingTest extends MockGame {
    private java.util.function.Predicate<String> here;

    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); here = Training.atHome; }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); Travel.season = 0; Training.atHome = here; }

    /** A trained one for any test: a head more in the herd, or ({@code base} null) one of those there. */
    static Beast taught(Production p, Base base, String kind, Task... tasks) {
        Beast b;
        if (base != null) b = Training.give(p, base, Training.KINDS.get(kind), List.of(tasks));
        else { b = Training.add(p, Training.KINDS.get(kind)); for (Task t : tasks) b.tasks.add(t.name()); }
        return b;
    }

    static final Task[] WORK = {Task.PACK, Task.DRAW, Task.RIDE};

    static Beast taught(FalloutakPlugin pl, String kind, Task... tasks) { return taught(pl.production, pl.base, kind, tasks); }

    @Test
    void everyKindIsALivestockNameWithAFigureOfItsOwn() {
        for (Kind k : Training.KINDS.values()) {
            assertTrue(Production.TYPES.get("Livestock").items.stream().anyMatch(x -> x.name.equals(k.name())), k.name());
            assertTrue(k.most() >= 1 && k.most() <= k.can().size(), k.name());
            if (k.foe() != null) assertNotNull(Arena.FOES.get(k.foe()), k.name());
            if (k.can().contains(Task.FIGHT)) assertNotNull(k.foe(), "what fights has a statblock: " + k.name());
            Taming.Into in = k.foe() == null ? null : Taming.into(k.foe());
            if (in != null) { assertEquals(k.tier(), in.tier(), k.name()); assertEquals(k.rarity(), in.rarity(), k.name()); }
        }
        // each of Marek's tasks has somebody to do it
        for (Task t : Task.values()) assertTrue(Training.KINDS.values().stream().anyMatch(k -> k.can().contains(t)), t.name());
    }

    @Test
    void aTamedKindAsksForItsTaskAWildOneForItsWildnessToo() {
        Kind dog = Training.KINDS.get("Dogs"), wolf = Training.KINDS.get("Wolves"), trhac = Training.KINDS.get("Trhač");
        assertEquals(30, Training.need(dog, Task.GUARD));
        assertEquals(45, Training.need(dog, Task.FIGHT));
        assertEquals(30 + Taming.need("wolves") / 2, Training.need(wolf, Task.GUARD));
        assertEquals(Taming.need("wolves") + Taming.TRAIN_MARGIN, Training.need(wolf, Task.FIGHT));
        assertEquals(Taming.need("trhac") + 20, Training.need(trhac, Task.FIGHT), "12-08 (8): its taming and 20");
        assertTrue(Training.need(trhac, Task.DRAW) < Taming.need("trhac"), "who tamed it can put it before a wagon");
        for (Task t : dog.can()) assertTrue(Training.need(dog, t) <= 55, "within a new specialist's reach: " + t);
        // Pathfinder's weeks at three hours a day, up to twice as fast
        assertEquals(4 * 7 * 3, Training.hours(dog, Task.GUARD, 30), 1e-9);
        assertEquals(4 * 7 * 3 / 1.5, Training.hours(dog, Task.GUARD, 55), 1e-9);
        assertEquals(4 * 7 * 3 / 2.0, Training.hours(dog, Task.GUARD, 80), 1e-9, "twice as fast at 50 over");
        assertEquals(4 * 7 * 3 / 3.0, Training.hours(dog, Task.GUARD, 130), 1e-9);
        assertEquals(4 * 7 * 3 / 4.0, Training.hours(dog, Task.GUARD, 300), 1e-9, "no faster than four times");
        assertTrue(Training.days(Training.hours(dog, Task.FIGHT, 45)) + Training.days(Training.hours(dog, Task.SEEK, 45)) < 120, "a military dog's school: 120 days");
    }

    @Test
    void itLearnsOnTheDaysItsTrainerIsThere() {
        Production p = new Production();
        Base base = new Base(null);
        Kind dog = Training.KINDS.get("Dogs");
        String me = UUID.randomUUID().toString();
        boolean[] in = {true};
        Training.atHome = id -> in[0];
        assertEquals("! no dog in the herd to teach", Training.begin(p, base, dog, null, Task.GUARD, me, 60));
        base.addUnits("Livestock", 2, 2, 2, List.of("Dogs"));
        assertEquals("! Biology 29 < 30", Training.begin(p, base, dog, null, Task.GUARD, me, 29));
        String r = Training.begin(p, base, dog, null, Task.GUARD, me, 30);
        assertTrue(r.contains("28 days"), r);
        Beast b = p.beasts.get(0);
        assertEquals("Rex", b.name);
        assertEquals(1, Training.untaught(p, base, dog));
        List<String> out = new ArrayList<>();
        for (int d = 0; d < 10; d++) Training.day(p, base, out);
        in[0] = false;
        for (int d = 0; d < 50; d++) Training.day(p, base, out);
        assertEquals(30, b.hours, 1e-9, "its trainer away: nothing learned, nothing lost");
        b.with = me;   // on the road together
        for (int d = 0; d < 17; d++) Training.day(p, base, out);
        assertFalse(Training.knows(b, Task.GUARD));
        Training.day(p, base, out);
        assertTrue(Training.knows(b, Task.GUARD), out.toString());
        assertEquals("", b.learning);
        assertTrue(out.contains("Rex the dog has learned to guard."), out.toString());
        assertTrue(Training.begin(p, base, dog, b, Task.GUARD, me, 60).contains("knows it"));
        // three at once a trainer, four from Biology 50; three tasks a dog
        base.addUnits("Livestock", 2, 2, 4, List.of("Dogs"));
        for (int k = 0; k < 4; k++) assertFalse(Training.begin(p, base, dog, null, Task.PACK, me, 60).startsWith("!"));
        assertEquals("! you teach 4 at once", Training.begin(p, base, dog, b, Task.HUNT, me, 60));
        assertFalse(Training.begin(p, base, dog, b, Task.HUNT, "", 60).startsWith("!"), "the keepers");
        b.learning = "";
        b.tasks.addAll(List.of("HUNT", "HERD"));
        assertEquals("! a dog holds no more than 3 tasks", Training.begin(p, base, dog, b, Task.SEEK, "", 90));
        assertEquals("! an ox cannot learn to guard", Training.begin(p, base, Training.KINDS.get("Cattle"), null, Task.GUARD, me, 90));
    }

    @Test
    void thePensKeepersTeachWithTheirCare() {
        Production p = new Production();
        Base base = new Base(null);
        base.addUnits("Livestock", 3, 2, 1, List.of("Horses"));
        Kind horse = Training.KINDS.get("Horses");
        assertFalse(Training.begin(p, base, horse, null, Task.DRAW, "", 20).startsWith("!"));
        Beast b = p.beasts.get(0);
        assertEquals("Šemík", b.name);
        Training.day(p, base, new ArrayList<>());
        assertEquals(0, b.hours, 1e-9, "no pens, no keepers");
        Production.Building pens = p.build("Pens", 2, "Pens");
        assertEquals(3, Training.care(p), 1e-9, "three hours a day more for them");
        pens.careShort = 0.5;
        Training.day(p, base, new ArrayList<>());
        assertEquals(1.5, b.hours, 1e-9, "half their care done, half a lesson");
        pens.careShort = 0;
        for (int d = 0; d < 14; d++) Training.day(p, base, new ArrayList<>());
        assertTrue(Training.knows(b, Task.DRAW));
        assertEquals(0, Training.care(p), 1e-9, "a draught horse keeps its practice at work");
        taught(p, base, "Dogs", Task.GUARD);
        assertEquals(0.5, Training.care(p), 1e-9, "a guard dog is practised every day");
        assertEquals(1, Vehicles.horses(p, base));
    }

    @Test
    void theHerdDiesFromTheUntaughtFirst() {
        Production p = new Production();
        Base base = new Base(null);
        base.addUnits("Livestock", 2, 2, 2, List.of("Dogs"));
        Beast a = taught(p, null, "Dogs", Task.GUARD, Task.HUNT), b = taught(p, null, "Dogs", Task.PACK);
        base.addUnits("Livestock", 2, 2, 1, List.of("Dogs"));
        List<String> out = new ArrayList<>();
        base.takeUnits("Livestock", 2, 2, 1);
        Training.settle(p, base, out);
        assertEquals(2, p.beasts.size(), "the untaught one went");
        base.takeUnits("Livestock", 2, 2, 1);
        Training.settle(p, base, out);
        assertEquals(List.of(a), p.beasts, "then who knows the least");
        assertEquals(1, out.size());
        assertNotEquals(a.name, b.name);
        Training.fell(p, base, a.id);
        assertEquals(0, base.count("Livestock", 2, 2), "a fallen one leaves the herd too");
    }

    @Test
    void aGuardDogIsWorthTwoAndAHerdingDogSavesTheKeepers() {
        Production p = new Production();
        Base base = new Base(null);
        base.addUnits("Livestock", 2, 2, 1, List.of("Dogs"));
        assertEquals(0.5, Taming.guard(base, p), 1e-9);
        taught(p, null, "Dogs", Task.GUARD);
        assertEquals(1, Taming.guard(base, p), 1e-9, "one taught does what a pair does");
        base.addUnits("Livestock", 3, 2, 10, List.of("Cattle"));
        base.addUnits("Livestock", 3, 1, 10, List.of("Goats"));
        double all = 10 * 0.5 + 10 * 0.2;
        assertEquals(0, Training.herded(p, base, 2), 1e-9);
        taught(p, base, "Dogs", Task.HERD);
        assertEquals(all * 0.5, Training.herded(p, base, 2), 1e-9, "summer, all on the pasture");
        assertEquals(0, Training.herded(p, base, 0), 1e-9, "winter, all in the stalls");
        base.addUnits("Livestock", 3, 1, 20, List.of("Goats"));
        assertEquals((all + 4) * 0.5 * 20 / 40, Training.herded(p, base, 2), 1e-9, "a dog keeps twenty");
    }

    @Test
    void aNoseBesideThemHalvesWhatTheNightHides() {
        assertEquals(List.of(40, 20, 20, 13, 13, 10), java.util.stream.IntStream.rangeClosed(0, 5).mapToObj(k -> Training.hidden(40, k)).toList(), "a half, a third from level 3, a quarter at 5");
        PlayerMock a = player();
        Beast owl = taught(plugin, "Eagle-owls", Task.HUNT);
        assertEquals(0, Training.nose(plugin.production, null), "at home it smells nothing for them");
        assertTrue(Training.take(plugin.production, owl, a.getUniqueId().toString(), 10).contains("goes with you"));
        assertEquals(1, Training.nose(plugin.production, null));
        assertEquals(Loot.TRAIL_NEED / 2, Loot.trailNeed(plugin));
        owl.level = 5;
        assertEquals(Loot.TRAIL_NEED / 4, Loot.trailNeed(plugin));
        owl.level = 1;
        assertEquals(1, Training.most(49));
        assertEquals(3, Training.most(100));
        Beast rex = taught(plugin, "Dogs", Task.PACK);
        assertTrue(Training.take(plugin.production, rex, a.getUniqueId().toString(), 10).startsWith("! you lead 1"));
        assertTrue(Training.take(plugin.production, rex, a.getUniqueId().toString(), 50).contains("goes with you"));
        assertEquals(Training.DOG_KG, Training.packs(plugin.production, null), 1e-9);
        assertTrue(Training.home(plugin.production, rex).contains("goes home"));
        assertEquals("", rex.with);
    }

    @Test
    void theyFindWhatTheyAreAfter() {
        Production p = new Production();
        assertNull(Training.boost(p, "", 4));
        taught(p, null, "Dogs", Task.HUNT);
        double[] r = Training.boost(p, "", 2);
        assertEquals(1.5, r[Forage.idx("small")], 1e-9);
        assertEquals(1, r[Forage.idx("fish")], 1e-9, "no dog fishes");
        assertEquals(1, r[Forage.idx("mushrooms")], 1e-9);
        assertEquals(1.25, Training.boost(p, "", 4)[Forage.idx("hens")], 1e-9, "one dog for two hunters");
        taught(p, null, "Pigs", Task.SEEK);
        assertEquals(1.5, Training.boost(p, "", 2)[Forage.idx("mushrooms")], 1e-9);
        assertEquals(1, Training.boost(p, "", 2)[Forage.idx("junk")], 1e-9, "a pig in the rubble is no use");
        taught(p, null, "Copper foxes", Task.SEEK);
        assertEquals(1.5, Training.boost(p, "", 2)[Forage.idx("motors")], 1e-9);
        taught(p, null, "Lock raccoons", Task.SEEK);
        assertEquals(1.5, Training.boost(p, "", 2)[Forage.idx("household")], 1e-9);
        // and the finds come out by it
        Character c = plugin.character(player());
        c.points[Rules.skillIndex("Survival")] += 100;
        double[] g = new double[Forage.CATCHES.size()];
        g[Forage.idx("small")] = 1;
        double[] b = new double[g.length];
        java.util.Arrays.fill(b, 1.5);
        long bare = 0, with = 0;
        for (int k = 0; k < 200; k++) {
            bare += Forage.haul(c, g, "hunt", 2, 10, 8, "clear", 1, new Random(k), false, 1).n()[Forage.idx("small")];
            with += Forage.haul(c, g, "hunt", 2, 10, 8, "clear", 1, new Random(k), false, 1, b).n()[Forage.idx("small")];
        }
        assertEquals(1.5, with / (double) bare, 0.08);
    }

    @Test
    void aTaughtOneFightsBesideItsMasterAndGoesWhereHePoints() {
        PlayerMock a = player();
        Character c = plugin.character(a);
        Beast trhac = taught(plugin, "Trhač", Task.FIGHT), guard = taught(plugin, "Dogs", Task.GUARD);
        String me = a.getUniqueId().toString();
        Training.take(plugin.production, trhac, me, 100);
        Training.take(plugin.production, guard, me, 100);
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("creature:wolves"), "fight", 2), true));
        Travel.sceneTerrain = "field";
        String r = Travel.battleMap(plugin, a, Arena.Mode.TALK);
        assertFalse(r.startsWith("!"), r);
        Battle.State s = plugin.battle.state(a);
        List<Battle.Target> own = s.fight.targets.values().stream().filter(x -> a.getUniqueId().equals(x.beastOf)).toList();
        assertEquals(1, own.size(), "the guard dog was not taught to attack: it stays back");
        Battle.Target beast = own.get(0);
        assertEquals("trhac", beast.foe);
        assertTrue(beast.ally && beast.paid);
        assertEquals(Npcs.group(Npcs.Side.PARTY), beast.group);
        assertEquals(trhac.id, beast.beastId);
        // whom he points at
        UUID it = s.fight.targets.entrySet().stream().filter(e -> e.getValue() == beast).findFirst().orElseThrow().getKey();
        List<UUID> wolves = s.fight.targets.entrySet().stream().filter(e -> !e.getValue().ally).map(java.util.Map.Entry::getKey).toList();
        s.enemyTurn = false;
        s.ap = 5;
        for (UUID w : wolves) {
            assertTrue(plugin.battle.orderBeast(a, it, w, false).contains("goes for"));
            assertEquals(w, plugin.battle.raiders.prey(s.fight, it, List.of(a)), "the one he pointed at, near or far");
        }
        assertEquals(3, s.ap, "a word is an AP");
        s.fight.targets.get(wolves.get(1)).dead = true;
        server.getEntity(wolves.get(0)).teleport(server.getEntity(it).getLocation().clone().add(2, 0, 0));
        assertEquals(wolves.get(0), plugin.battle.raiders.prey(s.fight, it, List.of(a)), "he is down: the other");
        assertTrue(plugin.battle.orderBeast(a, it, null, true).contains("heel"));
        server.getEntity(wolves.get(0)).teleport(a.getLocation().clone().add(20, 0, 0));
        assertNull(plugin.battle.raiders.prey(s.fight, it, List.of(a)), "at heel nobody far off is its business");
        server.getEntity(wolves.get(0)).teleport(a.getLocation().clone().add(2, 0, 0));
        assertEquals(wolves.get(0), plugin.battle.raiders.prey(s.fight, it, List.of(a)));
        assertTrue(plugin.battle.orderBeast(a, wolves.get(0), null, true).startsWith("! it is not there"), "nobody else's animal");
        // it falls, the wolves are beaten: it is gone, its row one less
        beast.dead = true;
        for (Battle.Target x : s.fight.targets.values()) if (!x.ally) { x.dead = true; x.hp = -20; }
        assertTrue(plugin.battle.checkOver(a, s, c));
        assertNull(Training.byId(plugin.production, trhac.id));
        assertEquals(0, plugin.base.count("Livestock", 3, 3));
        assertNotNull(Training.byId(plugin.production, guard.id));
        server.getScheduler().performTicks(100);
        assertNull(plugin.battle.state(a));
    }

    /** The 201st, Marek 12-24: *"with significantly higher biology, someone could teach the animals faster. Please add some more bonuses from higher biology, like also
     *  giving the animals higher level."* */
    @Test
    void aGreatTrainerBringsThemToHigherLevels() {
        Production p = plugin.production;
        Beast dog = taught(plugin, "Dogs", Task.GUARD, Task.FIGHT);
        assertEquals(45, Training.hardest(dog), "to attack is the hardest it knows");
        assertEquals(List.of(75, 105, 135, 165), List.of(2, 3, 4, 5).stream().map(l -> Training.levelNeed(dog, l)).toList());
        assertEquals("Biology 74 < 75 for level 2", Training.undrilled(p, dog, "", 74));
        assertTrue(Training.drill(p, dog, "", 74).startsWith("! Biology 74"));
        // two weeks at 3 hours a day, twice as fast at 50 over
        assertEquals(2 * 7 * 3, Training.drill(dog, 2, 75), 1e-9);
        assertEquals(2 * 7 * 3 / 2.0, Training.drill(dog, 2, 125), 1e-9);
        assertTrue(Training.drill(p, dog, "", 75).contains("is drilled to level 2: 14 days"));
        assertTrue(Training.text(dog, "").contains("learning to reach level 2"), Training.text(dog, ""));
        assertTrue(Training.undrilled(p, dog, "", 300).contains("is learning already"));
        Building pens = p.build("Pens", 2, "Pens");
        List<String> out = new ArrayList<>();
        for (int k = 0; k < 13; k++) Training.day(p, plugin.base, out);
        assertEquals(1, dog.level, out.toString());
        Training.day(p, plugin.base, out);
        assertEquals(2, dog.level, out.toString());
        assertTrue(out.stream().anyMatch(x -> x.contains("has reached level 2")), out.toString());
        assertEquals("", dog.learning);
        p.buildings.remove(pens);
        // a level holds one more task from 3, two at 5; never more than its kind can learn
        Beast wolf = taught(plugin, "Wolves", Task.GUARD, Task.FIGHT);
        Kind w = Training.kind(wolf);
        assertTrue(Training.refused(p, plugin.base, w, wolf, Task.HUNT, "", 300).contains("no more than 2"));
        wolf.level = 3;
        assertNull(Training.refused(p, plugin.base, w, wolf, Task.HUNT, "", 300));
        assertEquals(3, Training.holds(w, wolf));
        wolf.level = 5;
        assertEquals(3, Training.holds(w, wolf), "it can learn no more than three");
        assertTrue(Training.undrilled(p, wolf, "", 999).contains("as good as it gets"));
        // how many at once, whose word is free
        assertEquals(List.of(3, 4, 5, 6), List.of(49, 50, 100, 150).stream().map(Training::atOnce).toList());
        assertEquals(1, Training.orderAp(99));
        assertEquals(0, Training.orderAp(100));
    }

    @Test
    void aHigherLevelIsBetterAtAllItDoes() {
        Production p = new Production();
        Base base = new Base(null);
        base.addUnits("Livestock", 2, 2, 1, List.of("Dogs"));
        Beast dog = taught(p, null, "Dogs", Task.GUARD, Task.FIGHT, Task.PACK, Task.HERD);
        Battle.Target one = Training.figure(dog, "Rex", new Random(4));
        double guard = Training.guards(p), kg = Training.packs(p, "");
        dog.level = 5;
        Battle.Target five = Training.figure(dog, "Rex", new Random(4));
        assertEquals(Math.round(one.hpMax * 1.6), five.hpMax);
        assertEquals(five.hpMax, five.hp);
        assertEquals(one.skill + 40, five.skill);
        assertEquals(Math.round(one.maxDmg * 1.4), five.maxDmg);
        assertTrue(five.xp > one.xp, "a stronger one: it counts for more beside a crew");
        assertEquals(2 * guard, Training.guards(p), 1e-9);
        assertEquals(1.4 * kg, Training.packs(p, ""), 1e-9);
        base.addUnits("Livestock", 3, 1, 80, List.of("Goats"));
        assertEquals(80 * 0.2 * 0.5 * 40 / 80, Training.herded(p, base, 2), 1e-9, "forty heads, not twenty");
        assertTrue(Training.gains(dog, 5).contains("+60 % HP, +40 to hit, +40 % damage"), Training.gains(dog, 5));
        Beast hunter = taught(p, null, "Dogs", Task.HUNT);
        hunter.level = 3;
        assertEquals(1 + 0.5 * 1.4, Training.boost(p, "", 2)[Forage.idx("small")], 1e-9);
        // in harness: two for a wagon, the slower of them; one untaught team is nobody's
        Production.Drive cart = Production.KINDS.get("Covered wagon").vehicle;
        assertEquals(2, cart.draught);
        assertEquals(1, Training.pace(p, cart), 1e-9);
        taught(p, null, "Horses", Task.DRAW).level = 5;
        assertEquals(1, Training.pace(p, cart), 1e-9, "one horse is no team");
        taught(p, null, "Horses", Task.DRAW).level = 3;
        assertEquals(1.1, Training.pace(p, cart), 1e-9);
        assertEquals(1, Training.pace(p, Production.KINDS.get("Car").vehicle), 1e-9);
    }

    @Test
    void whatItLivesThroughTeachesItAsFarAsItsMasterCould() {
        Production p = new Production();
        Beast dog = taught(p, null, "Dogs", Task.FIGHT);
        assertNull(Training.lived(p, dog, 74));
        assertEquals(0, dog.deeds, 1e-9, "he could teach it no more: nor does the fight");
        assertNull(Training.lived(p, dog, 75));
        assertEquals("Rex has learned from its fights: level 2.", Training.lived(p, dog, 75));
        assertEquals(2, dog.level);
        for (int k = 0; k < 9; k++) Training.lived(p, dog, 75);
        assertEquals(2, dog.level);
        assertNull(Training.lived(p, dog, 105));
        // its fights shorten the drill
        assertTrue(Training.drill(p, dog, "", 105).contains("14 days"), "three weeks less one");
        assertNull(Training.lived(p, dog, 105));
        assertEquals(2 * 21, dog.hours, 1e-9);
    }

    @Test
    void aBeastCompanionActsRightAfterItsMaster() {
        PlayerMock a = player();
        Character c = plugin.character(a);
        Beast dog = taught(plugin, "Dogs", Task.FIGHT);
        Training.take(plugin.production, dog, a.getUniqueId().toString(), 100);
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("creature:wolves"), "fight", 1), true));
        Travel.sceneTerrain = "field";
        Travel.battleMap(plugin, a, Arena.Mode.TALK);
        Battle.Fight f = plugin.battle.state(a).fight;
        UUID it = f.targets.entrySet().stream().filter(e -> a.getUniqueId().equals(e.getValue().beastOf)).findFirst().orElseThrow().getKey();
        f.round = 2;
        f.talk = null;
        for (Battle.Target t : f.targets.values()) t.a[Rules.P] = t.beastOf != null ? 1 : 10;   // the wolf quick, the dog slow
        c.perks.add(new Character.Feat("Beast Companion", "", ""));
        List<UUID> order = new ArrayList<>();
        for (Battle.TurnBlock b : plugin.battle.order(f)) order.addAll(b.who());
        assertEquals(order.indexOf(a.getUniqueId()) + 1, order.indexOf(it), order.toString());
    }

    @Test
    void aCrewTakesItsAnimalsAndTheyComeHome() {
        Beast rex = taught(plugin, "Dogs", Task.HUNT, Task.GUARD), goat = taught(plugin, "Goats", Task.PACK), horse = taught(plugin, "Horses", WORK);
        assertEquals(Set.of(rex, goat), Set.copyOf(Crews.useful(plugin.production)), "a horse goes with its saddle, a vehicle's");
        rex.with = goat.with = Crews.CREW + "crew7";
        Crews.Crew c = new Crews.Crew();
        c.id = "crew7";
        c.members.addAll(List.of("A", "B"));
        assertEquals(2, Crews.beasts(c).size());
        assertEquals(2 * Caravans.PERSON_KG + Training.GOAT_KG, Crews.canBring(c, 20), 1e-9);
        assertEquals(1, Training.nose(plugin.production, Crews.CREW + "crew7"));
        assertEquals(0, Training.nose(plugin.production, null), "not with the players");
        assertEquals(1, Vehicles.horses(plugin.production, plugin.base));
        assertTrue(Training.text(horse, "").contains("carry, pull, be ridden"));
    }

    @Test
    void thePagesOpen() {
        PlayerMock a = player();
        List<Ui.Btn> b = new ArrayList<>();
        Training.actions(plugin, a, b);
        assertTrue(b.isEmpty(), "no kind that could learn");
        plugin.base.addUnits("Livestock", 2, 2, 2, List.of("Dogs"));
        Training.actions(plugin, a, b);
        assertEquals(1, b.size());
        Training.page(plugin, a);
        Training.lessons(plugin, a, "Dogs", null);
        Beast d = taught(plugin, "Dogs", Task.GUARD);
        Training.one(plugin, a, d.id);
        Training.lessons(plugin, a, "Dogs", d.id);
        Training.gm(plugin, a);
    }
}
