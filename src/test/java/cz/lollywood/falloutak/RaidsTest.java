package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 280-284, the raids on the base (the 264th: *"any enemy can attack, but only if they have very low reputation. In other case, they will just come for a tribute"*;
 * *"I would rather let players play as people from local groups"*; *"once opened, raided and player base defeated, they will lost the base and what is in it"*).
 */
class RaidsTest extends MockGame {
    static final String POND = "raiders:pond";
    Population pop;
    Population.Group g;

    @BeforeEach
    void base() throws Exception {
        Arena.use = world;
        Arena.current = null;
        Travel.use(WorldMapTest.fixture());
        Raids.st = new Raids.Saved();
        Raids.folder = null;
        Raids.wish.clear();
        Locals.kept.clear();
        Locals.folder = null;
        Crews.crews.clear();
        Caravans.trips.clear();
        pop = plugin.roster.pop;
        pop.people.clear();
        pop.groups.clear();
        g = new Population.Group();
        g.name = "Watch";
        g.heads = 12;
        g.doing.put("guarding", 5);
        pop.groups.add(g);
        Character sb = Character.sample("Watch");
        sb.name = "Watch";
        sb.points[Rules.skillIndex("Guns")] += 100;
        plugin.store.saveNpc("Watch", sb);
        plugin.production.buildings.clear();
        plugin.production.prologue = false;
        plugin.production.perimeter = 400;
        build("Workshop", 2, 1);
    }

    @AfterEach
    void off() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); Raids.st = new Raids.Saved(); Locals.kept.clear(); }

    Production.Building build(String kind, int tier, int units) {
        Production.Building b = new Production.Building();
        b.id = kind + tier; b.kind = kind; b.name = kind; b.tier = tier; b.units = units;
        plugin.production.buildings.add(b);
        return b;
    }

    PlayerMock made(String name) {
        PlayerMock p = player();
        plugin.character(p).created = true;
        plugin.character(p).name = name;
        plugin.character(p).hp = plugin.character(p).hpMax();
        return p;
    }

    // ------------------------------------------------------------------ the rules
    @Test
    void onlyAnEnemyOrTheBrutalAttackAndAFriendStaysAway() {
        assertEquals(Raids.Will.ASK, Raids.will(false, 0));
        assertEquals(Raids.Will.ASK, Raids.will(false, -49));
        assertEquals(Raids.Will.ATTACK, Raids.will(false, -50));
        assertEquals(Raids.Will.STAY, Raids.will(false, 20));
        assertEquals(Raids.Will.ATTACK, Raids.will(true, 60), "the riders and the League ask nobody");
        assertEquals(0.0125, Raids.chance(Raids.Will.ASK, false), 1e-9, "the towns' own rate");
        assertEquals(0.1, Raids.chance(Raids.Will.ATTACK, true), 1e-9);
        assertEquals(0, Raids.chance(Raids.Will.STAY, true), 1e-9);
    }

    @Test
    void theyComeWithTwiceWhatTheySeeUpToAThirdAndNotAtAllAgainstTooMuch() {
        assertEquals(8, Raids.count(10, 12, 143, 8), "a party at the least");
        assertEquals(17, Raids.count(100, 12, 143, 8), "200 / 12");
        assertEquals(24, Raids.count(200, 12, 143, 8), "the most on the map");
        assertEquals(0, Raids.count(400, 12, 143, 8), "24 are worth 288: they go by");
        assertEquals(0, Raids.count(100, 12, 20, 8), "six of twenty");
        assertEquals(0.05, Raids.share(1.2), 1e-9);
        assertEquals(0.25, Raids.share(2.5), 1e-9);
        assertEquals(0.25, Raids.share(50), 1e-9, "never all");
        assertEquals(9.5 / 3.75, Raids.warned(9.5, 3.75, 1), 1e-9);
        assertEquals(9.5 / 7.5, Raids.warned(9.5, 3.75, 0.5), 1e-9, "half by night");
    }

    // ------------------------------------------------------------------ the walls
    @Test
    void theWallsCountByWhatTheyStopAndHowMuchTheyEnclose() {
        assertEquals(1, Ground.worth(Ground.plan(plugin.production)), 1e-9, "nothing built");
        build("Palisade", 1, 20);
        Ground.Plan half = Ground.plan(plugin.production);
        assertEquals(0.5, half.share(), 1e-9, "200 of 400 m");
        assertEquals(1 / (1 - 0.5 * (1 - 19 * 0.7 / 26)), Ground.worth(half), 1e-9, "DT 7, DR 30 % against a round of 26");
        build("Stone wall", 2, 20);
        Ground.Plan all = Ground.plan(plugin.production);
        assertEquals(1, all.share(), 1e-9);
        assertEquals("Stone wall", all.lengths().get(0).kind, "the best in the middle");
        assertTrue(Ground.worth(all) > Ground.worth(half));
        List<Ground.Work> front = Ground.place(all, 0, 40, 64);
        assertEquals(14, front.size());
        assertEquals(7, front.stream().filter(x -> x.kind.equals("Stone wall")).count(), "half of the perimeter in stone, half of the front");
        assertEquals("Stone wall", front.get(0).kind, "at the gate");
        assertEquals(7, Ground.place(half, 0, 40, 64).size(), "half of it open");
        plugin.production.buildings.get(1).condition = 0;
        assertEquals(0.5, Ground.plan(plugin.production).share(), 1e-9, "a fallen palisade is none");
    }

    @Test
    void whoStandsBehindAWallIsCoveredFromItsFrontHisHeadIsNot() {
        build("Stone wall", 2, 40);
        List<Ground.Work> works = new ArrayList<>();
        Arena.Layout lay = Ground.lay(world, Ground.plan(plugin.production), 3, works);
        assertEquals(14, works.size(), "the front's ten and two on each flank");
        Arena.Spot s = lay.cover().get(0);
        Location at = s.at(world), from = at.clone().add(0, 0, 30), behind = at.clone().add(0, 0, -20);
        Battle.Fight f = new Battle.Fight();
        f.works.addAll(works);
        StringBuilder log = new StringBuilder();
        assertEquals(0, Ground.take(f, at, from, Rules.Part.TORSO, 0, 20, 0, "", log), 1e-9, "26 stop a 20");
        assertTrue(log.toString().contains("The stone wall takes it all."), log.toString());
        assertEquals(20, Ground.take(f, at, from, Rules.Part.HEAD, 0, 20, 0, "", log), 1e-9, "over the wall");
        assertEquals(0, Ground.take(f, at, from, Rules.Part.HEAD, 1, 20, 0, "", log), 1e-9, "crouched");
        assertEquals(20, Ground.take(f, at, behind, Rules.Part.TORSO, 0, 20, 0, "", log), 1e-9, "from the yard");
        assertEquals(20, Ground.take(f, at.clone().add(0, 0, -6), from, Rules.Part.TORSO, 0, 20, 0, "", log), 1e-9, "in the open yard");
        assertTrue(world.getBlockAt(s.x(), s.y(), s.z() + 1).getType().isSolid() || world.getBlockAt(s.x(), s.y() - 1, s.z() + 1).getType().isSolid(), "a real wall before him");
        Production.Building w = plugin.production.buildings.get(1);
        assertEquals(1, Ground.wear(plugin.production, works).size());
        assertEquals(99, w.condition, 1e-6, "a raid takes a point at the least");
    }

    // ------------------------------------------------------------------ who comes
    @Test
    void aNeutralGroupAsksAnEnemyComesAndNobodyWhileTheShelterIsShut() {
        List<Raids.Near> near = List.of(new Raids.Near(POND, 90, 8, false));
        assertNull(Raids.draw(plugin, near, WorldMapTest.fixed(0.5)), "one week in eighty");
        Raids.Event e = Raids.draw(plugin, near, new Random(4) { @Override public double nextDouble() { return 0.001; } });
        assertNotNull(e);
        assertFalse(e.raid, "they ask");
        assertTrue(e.count >= 8 && e.count <= 24, "" + e.count);
        Raids.st = new Raids.Saved();
        Reputation.values.put(POND, -60);
        e = Raids.draw(plugin, near, new Random(4) { @Override public double nextDouble() { return 0.001; } });
        assertTrue(e.raid);
        assertTrue(e.at >= pop.worldHours + 24, "the GM knows a day ahead");
        assertFalse(e.seen);
        Raids.st = new Raids.Saved();
        Reputation.values.put(POND, 30);
        assertNull(Raids.draw(plugin, near, new Random(4) { @Override public double nextDouble() { return 0.001; } }), "friends");
        plugin.production.prologue = true;
        Reputation.values.put(POND, -60);
        pop.worldHours = 168 * 200;
        assertTrue(Raids.advance(plugin, 0).isEmpty());
        assertNull(Raids.st.event, "283: the shelter is not attacked until it is opened");
    }

    @Test
    void aDemandPaidRaisesTheirMindOfUsAndRefusedLowersIt() {
        plugin.base.putThing("Food", 3, 1, null, 200);
        plugin.base.putThing("Metal", 2, 1, null, 40);
        plugin.base.putThing("Livestock", 2, 1, null, 40);
        Raids.come(plugin, POND, 8, false, 0.05, new Random(1));
        assertTrue(Raids.pay(plugin, "Eda").contains("12 units"), "10 food and 2 metal");
        assertEquals(190, plugin.base.count("Food", 3, 1));
        assertEquals(40, plugin.base.count("Livestock", 2, 1), "the herd stays");
        assertEquals(5, Reputation.of(POND));
        assertTrue(Raids.bound(POND, pop.worldHours + 27 * 24));
        assertFalse(Raids.bound(POND, pop.worldHours + 29 * 24));
        Raids.come(plugin, POND, 8, false, 0.25, new Random(1));
        Raids.refuse(plugin, "Eda", "refused");
        assertEquals(-10, Reputation.of(POND));
        assertNull(Raids.st.event, "they leave; nobody wants to fight");
        Raids.come(plugin, POND, 8, false, 0.25, new Random(1));
        pop.worldHours += 25;
        Raids.advance(plugin, pop.worldHours - 25);
        assertNull(Raids.st.event);
        assertEquals(-25, Reputation.of(POND), "no answer is a refusal");
    }

    @Test
    void theTimeStopsAtTheTowersSightAndAtTheGate() {
        PlayerMock p = made("Eda");
        build("Watchtower", 1, 1);
        Raids.Event e = Raids.come(plugin, POND, 8, true, 0.05, new Random(1));
        e.night = false;
        e.at = pop.worldHours + 30;
        double see = 9.5 / Travel.map.speed.getOrDefault("road", 3.75);
        assertEquals(10, Raids.until(plugin, 10), 1e-9);
        assertEquals(30 - see, Raids.until(plugin, 100), 1e-6, "seen from the tower");
        double before = pop.worldHours;
        pop.worldHours += 30 - see;
        said(p);
        Raids.advance(plugin, before);
        assertTrue(e.seen);
        assertTrue(said(p).contains("The watchtower: 8 of"));
        assertEquals(see, Raids.until(plugin, 100), 1e-6, "then to the gate");
        before = pop.worldHours;
        pop.worldHours += see;
        Raids.advance(plugin, before);
        assertTrue(e.gate);
        assertFalse(e.unseen);
        assertEquals(0, Raids.until(plugin, 1), 1e-9, "nothing passes before the fight");
        assertEquals("The base's defence", page().title());
    }

    @Test
    void withNoTowerByNightTheyAreInTheYardFirst() {
        Raids.Event e = Raids.come(plugin, POND, 8, true, 0.05, new Random(1));
        e.night = true;
        Raids.gate(plugin, e);
        assertTrue(e.unseen);
        e.gate = e.unseen = false;
        e.night = false;
        Raids.gate(plugin, e);
        assertFalse(e.unseen, "by day the guards see them");
        e.night = true;
        build("Lights and alarms", 3, 40).chargedDay = plugin.production.day;
        Raids.gate(plugin, e);
        assertFalse(e.unseen, "the lamps");
    }

    // ------------------------------------------------------------------ playing one of ours
    @Test
    void whoIsAwayPlaysOneOfTheBasesPeopleAndIsHimselfAgainAfter() {
        PlayerMock p = made("Eda");
        Character own = plugin.character(p);
        ItemStack bread = new ItemStack(org.bukkit.Material.BREAD, 3);
        p.getInventory().setItem(20, bread);
        List<Locals.One> free = Locals.free(pop);
        assertEquals(12, free.size());
        assertEquals(5, free.stream().filter(Locals.One::guard).count());
        assertTrue(free.get(0).guard(), "the watch first");
        g.doing.put("children", 3); g.doing.put("the old", 2); g.doing.put("hunting", 1);
        assertEquals(6, Locals.free(pop).size(), "no child, nobody old, nobody away hunting");
        g.doing.remove("children"); g.doing.remove("the old"); g.doing.remove("hunting");
        assertFalse(Locals.take(plugin, p, free.get(0)).startsWith("!"));
        assertNotSame(own, plugin.character(p));
        assertEquals("Watch", plugin.character(p).group);
        assertNull(p.getInventory().getItem(20), "his own pack is aside");
        assertTrue(java.util.Arrays.stream(p.getInventory().getContents()).anyMatch(i -> i != null && Items.made(Items.id(i)) != null && Items.made(Items.id(i)).name.equals("Pipe pistol")), "armed");
        plugin.character(p).hp = 3;
        plugin.save(p.getUniqueId());
        assertEquals(own.name, plugin.store.load(p.getUniqueId()).name, "only his own character is his file");
        assertEquals(11, Locals.free(pop).size(), "nobody else plays the same one");
        Locals.back(plugin, p, false);
        assertSame(own, plugin.character(p));
        assertEquals(3, p.getInventory().getItem(20).getAmount());
        assertEquals(12, g.heads, "he lives");
        Locals.take(plugin, p, free.get(0));
        plugin.character(p).dead = true;
        assertTrue(Locals.back(plugin, p, false).contains("fell"));
        assertEquals(11, g.heads, "his death is real");
        assertFalse(own.dead, "the player's own is not touched");
    }

    @Test
    void aGroupWithNoSheetFightsAsPlainGuards() {
        Population.Group h = new Population.Group();
        h.name = "Newcomers"; h.heads = 4; h.doing.put("guarding", 4);
        double before = Raids.ours(plugin);
        pop.groups.add(h);
        assertNull(plugin.roster.statblock("Newcomers"));
        assertTrue(Raids.ours(plugin) > before + 4 * 5, "four men with guns are not nothing: " + before + ", " + Raids.ours(plugin));
        assertEquals(Locals.PLAIN, Locals.statblock(plugin, "Newcomers").skill("Guns"), 1);
        PlayerMock p = made("Eda");
        Locals.One o = Locals.free(pop).stream().filter(x -> x.group().equals("Newcomers")).findFirst().orElseThrow();
        assertTrue(Locals.take(plugin, p, o).startsWith("You play one of Newcomers"));
    }

    @Test
    void theStoreArmsHimAndTakesTheArmsBack() {
        Production.Design d = Production.DESIGNS.values().stream().filter(x -> x.name.equals("9mm pistol")).findFirst().orElseThrow();
        Battle.Weapon w = Battle.GEAR.get(d.name);
        plugin.base.unlocked.add(d.key());
        for (Production.Part q : d.parts) plugin.base.putThing(q.type, q.tier, q.rarity(d), null, q.count);
        Production.Design r = Production.DESIGNS.values().stream().filter(x -> x.category.equals(w.ammoKind) && x.needs.isEmpty() && x.tier <= 2).findFirst().orElseThrow();
        plugin.base.unlocked.add(r.key());
        for (Production.Part q : r.parts) plugin.base.putThing(q.type, q.tier, q.rarity(r), null, q.count * 60);
        assertNotNull(Locals.gun(plugin.base));
        int before = plugin.base.pools.values().stream().mapToInt(x -> x.count).sum();
        PlayerMock p = made("Eda");
        Locals.take(plugin, p, Locals.free(pop).get(0));
        assertTrue(plugin.base.pools.values().stream().mapToInt(x -> x.count).sum() < before, "out of the store");
        Locals.back(plugin, p, false);
        assertEquals(before, plugin.base.pools.values().stream().mapToInt(x -> x.count).sum(), "and back into it");
    }

    // ------------------------------------------------------------------ the fight
    private Raids.Event atTheGate(int n) {
        Raids.Event e = Raids.come(plugin, POND, n, true, 0.05, new Random(1));
        e.night = false; e.seen = true; e.at = pop.worldHours;
        Raids.gate(plugin, e);
        return e;
    }

    private void beat(Battle.Fight f, boolean all) {
        int k = 0;
        for (Battle.Target t : f.targets.values()) if (!t.ally && (all || !t.machine && k++ < 3)) { t.dead = true; t.hp = -30; }
    }

    @Test
    void theBaseHoldsAndTheirDeadAreGone() {
        PlayerMock p = made("Eda");
        Travel.pi = Crews.home().i() + 0.5; Travel.pj = Crews.home().j() + 0.5;
        build("Palisade", 1, 40);
        atTheGate(6);
        double had = Travel.map.bases.stream().filter(b -> b.key.equals(POND)).mapToDouble(b -> b.fighters).sum();
        assertEquals("", Raids.fight(plugin));
        Battle.Fight f = Arena.current;
        assertTrue(plugin.battle.inBattle(p));
        assertFalse(Locals.is(p.getUniqueId()), "he is home: himself");
        assertFalse(f.works.isEmpty());
        assertEquals(6, f.targets.values().stream().filter(t -> !t.ally && !t.machine).count(), "and perhaps a drone of theirs");
        assertTrue(f.targets.values().stream().filter(t -> t.ally).count() >= 5, "the watch beside him");
        beat(f, true);
        plugin.battle.checkOver(p, plugin.battle.state(p), plugin.character(p));
        server.getScheduler().performTicks(80);
        assertNull(Raids.st.event);
        assertTrue(said(p).contains("THE BASE HOLDS"));
        assertTrue(Raids.bound(POND, pop.worldHours + 24), "they lick their wounds");
        assertEquals(had - 6, Travel.map.bases.stream().filter(b -> b.key.equals(POND)).mapToDouble(b -> b.fighters).sum(), 1e-6);
        assertEquals(12, g.heads);
    }

    @Test
    void whoSeesNobodyComesOnTowardTheBase() {
        PlayerMock p = made("Eda");
        Travel.pi = Crews.home().i() + 0.5; Travel.pj = Crews.home().j() + 0.5;
        build("Palisade", 1, 40);
        g.doing.clear();
        g.heads = 0;
        atTheGate(6);
        assertEquals("", Raids.fight(plugin));
        Battle.Fight f = Arena.current;
        java.util.Map<java.util.UUID, Double> was = new java.util.HashMap<>();
        for (var e : f.targets.entrySet()) if (!e.getValue().machine) { e.getValue().a[Rules.P] = 1; was.put(e.getKey(), server.getEntity(e.getKey()).getLocation().getZ()); }   // half blind: they see nobody from there
        StringBuilder all = new StringBuilder();
        for (int r = 0; r < 2 && !f.over; r++) {
            plugin.battle.endTurnFor(p);
            for (int i = 0; i < 200 && f.enemyPhase && !f.over; i++) server.getScheduler().performTicks(20);
            all.append(said(p));
        }
        long nearer = was.entrySet().stream().filter(e -> server.getEntity(e.getKey()).getLocation().getZ() < e.getValue() - 3).count();
        assertTrue(nearer >= 4 && all.toString().contains("comes on"), nearer + " of " + was.size() + " came on: " + all);
    }

    @Test
    void anotherOfOursMayGoInAfterTheFirstFellAndGivingUpLosesTheBase() {
        PlayerMock p = made("Eda");
        Travel.pi = Crews.home().i() + 12.5; Travel.pj = Crews.home().j() + 0.5;   // on the road
        Raids.Event e = atTheGate(6);
        assertEquals("", Raids.fight(plugin));
        assertTrue(Locals.is(p.getUniqueId()));
        String who = Locals.kept.get(p.getUniqueId()).one.id();
        beat(Arena.current, false);
        plugin.battle.stop(p);   // he ran for it
        assertFalse(Locals.is(p.getUniqueId()));
        assertNotNull(Raids.st.event, "not lost yet");
        assertEquals(3, e.count, "three of six left");
        assertTrue(e.out.contains(who), "who ran does not go back");
        assertTrue(Raids.free(plugin).stream().noneMatch(o -> o.id().equals(who)));
        plugin.base.putThing("Food", 3, 1, null, 5000);
        plugin.base.putThing("Metal", 3, 2, null, 5000);
        String s = Raids.lose(plugin, false);
        assertTrue(s.startsWith("THE BASE IS LOST"), s);
        assertTrue(Raids.onTheRun());
        assertTrue(plugin.production.buildings.isEmpty());
        assertTrue(g.heads < 12 && g.heads > 0, "some got away: " + g.heads);
        int kg = plugin.base.count("Food", 3, 1) + plugin.base.count("Metal", 3, 2);
        assertTrue(kg > 0 && kg < 1000, "what they could carry: " + kg);
        assertEquals("the survivors' camp", Crews.home().name());
        assertTrue(Travel.map.bases.stream().anyMatch(b -> b.key.equals(POND) && b.i == 0 + b.i && b.fighters == 3), "they sit in it now");
    }

    @Test
    void aBaseOfThousandsIsLostInAMoment() {
        g.heads = 8000;
        plugin.base.putThing("Food", 3, 1, null, 5000);
        Raids.come(plugin, POND, 8, true, 0.05, new Random(1));
        long t = System.nanoTime();
        Raids.lose(plugin, false);
        double s = (System.nanoTime() - t) / 1e9;
        assertTrue(g.heads > 3000 && g.heads < 5000, "" + g.heads);
        assertTrue(s < 5, s + " s");
        assertTrue(g.moodLines.size() < 10, "one mourning: " + g.moodLines.size());
    }

    @Test
    void leftInTimeEveryoneGetsAwayAndANewBaseIsMade() {
        PlayerMock p = made("Eda");
        Raids.come(plugin, POND, 8, true, 0.05, new Random(1)).seen = true;
        plugin.base.putThing("Food", 3, 1, null, 5000);
        Raids.lose(plugin, true);
        assertEquals(12, g.heads, "nobody is caught");
        assertTrue(plugin.base.count("Food", 3, 1) >= 200, "" + plugin.base.count("Food", 3, 1));
        Travel.pi = 20.5; Travel.pj = 25.5;
        Raids.menu(plugin, p);
        click("A new base where you stand");
        click("Settle here", "n", "New Hope");
        assertFalse(Raids.onTheRun());
        assertEquals("New Hope", Crews.home().name());
        assertEquals(20, Crews.home().i());
        assertTrue(Places.home(), "the party stands there");
        assertEquals(1, plugin.production.spaces.size(), "the old rooms stayed behind: only the open ground");
        assertEquals(Production.GROUNDS.get(Travel.map.groundAt(20, 25)), plugin.production.ground);
    }

    @Test
    void aTownTakesTheSurvivorsIn() {
        Raids.come(plugin, POND, 8, true, 0.05, new Random(1)).seen = true;
        Raids.lose(plugin, true);
        List<WorldMap.Place> t = Raids.towns();
        if (t.isEmpty()) { Travel.map.places.add(new WorldMap.Place("Goodtown", 14, 20, "town", "", 900)); t = Raids.towns(); }
        assertFalse(t.isEmpty());
        Travel.map.places.add(0, new WorldMap.Place("camp Pond", 14, 20, "town", "", 267));
        assertTrue(Raids.towns().stream().noneMatch(x -> x.name().startsWith("camp ")), "raiders take nobody in");
        String s = Raids.join(plugin, t.get(0).name());
        assertTrue(s.contains("takes you in"), s);
        assertEquals(t.get(0).name(), Crews.home().name());
        assertTrue(Raids.join(plugin, t.get(0).name()).startsWith("!"), "once");
    }

    @Test
    void theGmPutsThemOffCallsThemOffAndSendsHisOwn() {
        PlayerMock gm = made("Marek");
        Raids.Event e = Raids.come(plugin, POND, 8, true, 0.05, new Random(1));
        double at = e.at;
        Raids.gmPage(plugin, gm);
        click("Put them off a day");
        assertEquals(at + 24, e.at, 1e-9);
        click("Call it off");
        assertNull(Raids.st.event);
        click("Send somebody");
    }

    @Test
    void whatIsKeptComesBackFromItsFile(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) {
        Raids.load(dir);
        Raids.come(plugin, POND, 9, true, 0.05, new Random(1));
        Raids.st.quiet.put(POND, 77.0);
        Raids.save();
        Raids.load(dir);
        assertEquals(9, Raids.st.event.count);
        assertEquals(77, Raids.st.quiet.get(POND), 1e-9);
        Raids.folder = null;
        Locals.folder = null;
    }
}
