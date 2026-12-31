package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.LivingEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 94, big waters and what lives in them ({@link Waters}), and a hidden quest whose creature outgrows its tub ({@link Quests}), on a MADE-UP quest: the lakes of the world map, the shore's
 * battle map, a beast that never leaves the water, the steps by a card of the quest's own, by luck, at deep water, by feeding, a hunt and visits; who it becomes; those nobody keeps.
 */
class WatersTest extends MockGame {
    static final String FOES = "{\"key\":\"newt\",\"name\":\"Odd newt\",\"mob\":\"AXOLOTL\",\"mass_kg\":2,\"a\":[2,4,2,1,2,6,5],\"ac\":5,\"dt\":0,\"dr\":0,\"skill\":20,\"dmg\":[1,2],\"reach\":1,\"attack\":\"nips\"},"
            + "{\"key\":\"eel\",\"name\":\"The old eel\",\"mob\":\"COD\",\"mass_kg\":120,\"a\":[8,6,8,1,2,6,5],\"ac\":5,\"dt\":0,\"dr\":0,\"skill\":90,\"dmg\":[2,4],\"reach\":2,\"attack_ap\":4,\"attack\":\"bite\",\"swims\":true},"
            + "{\"key\":\"bignewt\",\"name\":\"The big newt\",\"mob\":\"SALMON\",\"scale\":4,\"mass_kg\":3000,\"a\":[12,6,11,2,3,7,6],\"ac\":10,\"dt\":8,\"dr\":0.3,\"skill\":85,\"dmg\":[20,45],\"reach\":3,\"attack_ap\":5,\"attack\":\"bite\",\"swims\":true,\"drags\":true}";
    static final String CARD = "{\"id\":\"q-test\",\"name\":\"A newt's growth\",\"science\":\"Biology\",\"tier\":2,\"rarity\":1,\"points\":400,\"gate\":50,\"lab\":2,\"lines\":[\"genes\"],"
            + "\"eureka\":{\"kind\":\"stored\",\"type\":\"Food\",\"tier\":1,\"count\":30,\"text\":\"30 Food I\"},\"proto\":{\"building\":\"Infirmary\",\"skill\":\"Biology\",\"tier\":2,\"min\":50,\"hours\":8,\"inputs\":[{\"type\":\"Chemicals\",\"tier\":2,\"count\":2}]}}";
    static final String QUEST = "{\"key\":\"pond\",\"level\":3,\"name\":\"The newt (a test)\",\"creature\":\"newt\",\"called\":\"an odd newt\",\"named\":\"the Newt\","
            + "\"find\":{\"catch_key\":\"fish\",\"share\":0.5,\"text\":\"An odd newt\"},"
            + "\"care\":{\"health0\":25,\"rise\":5,\"fall\":10,\"fed_ahead\":3,\"clean_days\":3,\"tub\":4,\"feeds\":{\"Raw fish\":2},\"waters\":[\"River water\"],\"until\":\"water\",\"small\":0.5,\"grown\":4,\"full\":6},"
            + "\"wild\":{\"foe\":\"bignewt\",\"name\":\"the big newt\",\"years\":3,\"share\":0.1,\"km\":1},"
            + "\"stages\":["
            + "{\"id\":\"care\",\"side\":\"The newt\",\"name\":\"Care\",\"text\":\"Care for it.\",\"done\":\"It is well.\",\"size\":1,\"ways\":[{\"kind\":\"care\",\"days\":2,\"well\":30}]},"
            + "{\"id\":\"gene\",\"side\":\"The newt\",\"after\":[\"care\"],\"name\":\"Its gene\",\"text\":\"Wake it.\",\"done\":\"Awake.\",\"size\":1,\"ways\":["
            + "{\"kind\":\"deal\",\"pays\":{\"Food|3\":600},\"button\":\"Buy it\",\"text\":\"their price\"},"
            + "{\"kind\":\"research\",\"text\":\"wake it yourselves\",\"card\":" + CARD + "},"
            + "{\"kind\":\"luck\",\"text\":\"be lucky\",\"luck\":{\"catch_key\":\"household\",\"share\":0.5,\"text\":\"A cold vial\"}}]},"
            + "{\"id\":\"water\",\"side\":\"The newt\",\"after\":[\"gene\"],\"name\":\"Deep water\",\"text\":\"Bring it there.\",\"done\":\"Gone.\",\"size\":1,\"ways\":[{\"kind\":\"deal\",\"deep\":true,\"home\":true,\"button\":\"Let it in\",\"text\":\"here\"}]},"
            + "{\"id\":\"food\",\"side\":\"The newt\",\"after\":[\"water\"],\"name\":\"Food\",\"text\":\"Feed it.\",\"done\":\"Huge.\",\"size\":1,\"ways\":[{\"kind\":\"deliver\",\"at_home\":true,\"give_type\":\"Food\",\"tier_most\":2,\"count\":10,\"a_day\":6,\"button\":\"Feed it\"}]},"
            + "{\"id\":\"bully\",\"side\":\"The newt\",\"after\":[\"food\"],\"name\":\"The eel\",\"text\":\"An eel.\",\"done\":\"Dead.\",\"size\":1,\"ways\":[{\"kind\":\"hunt\",\"foe\":\"eel\",\"at_home\":true,\"button\":\"Go in\",\"text\":\"at the edge\"}]},"
            + "{\"id\":\"play\",\"side\":\"The newt\",\"after\":[\"bully\"],\"name\":\"Play\",\"text\":\"Play.\",\"done\":\"It knows you.\",\"size\":1,\"ways\":[{\"kind\":\"deal\",\"at_home\":true,\"times\":3,\"apart\":3,\"button\":\"Play\",\"text\":\"an afternoon\",\"each\":[\"A ball.\",\"A dive.\",\"A boat.\"]}]}],"
            + "\"end\":{\"size\":1,\"text\":\"The big newt.\",\"beast\":{\"foe\":\"bignewt\",\"name\":\"Nessie\",\"can\":[\"FIGHT\"],\"most\":1,\"water\":true}}}";

    /** By the fixture's pond of 0.8 km² (sectors 22-23, 10-11), and far from any water. */
    static final double[] POND = {22.5, 12.5}, DRY = {5.5, 35.5};
    private Battle.Fight fight;

    @BeforeEach
    void up2() throws Exception {
        Diplomacy.st = new Diplomacy.State();
        Diplomacy.clock = () -> 10;
        Arena.use = world;
        Travel.use(WorldMapTest.fixture());
        Travel.weather = "clear"; Travel.weatherSet = true;
        load(null);
    }

    private Path load(String state) throws Exception {
        Path dir = Files.createTempDirectory("pond");
        Files.writeString(dir.resolve("quests.json"), "{\"foes\":[" + FOES + "],\"quests\":[" + QUEST + "]}");
        if (state != null) Files.writeString(dir.resolve("quest-state.json"), state);
        Quests.load(dir);
        return dir;
    }

    @AfterEach
    void down2() {
        Quests.defs.clear(); Quests.foes.clear(); Quests.kept.clear(); Quests.wild.clear(); Quests.released.clear(); Quests.file = null; Quests.defsFile = null; Training.KINDS.remove("Nessie");
        Research.CARDS.remove("q-test"); Research.JOBS.keySet().removeIf(k -> k.startsWith("research|q-test"));
        Travel.map = null; Travel.file = null; Travel.scene.clear(); Travel.weatherSet = false; Travel.foraged.clear(); Travel.safe.clear(); Arena.use = null; Arena.current = null; Diplomacy.st = new Diplomacy.State();
    }

    private static void at(double[] x) { Travel.pi = x[0]; Travel.pj = x[1]; }

    private Quests.Kept newt(PlayerMock p) {
        assertNotNull(Quests.onCatch(p, plugin.character(p), "fish", 1, WorldMapTest.fixed(0.0)));
        Quests.Kept k = Quests.of(p).get(0);
        Quests.keep(k);
        return k;
    }

    private static Quests.Way way(Quests.Kept k, String kind) { for (Quests.Stage s : Quests.open(k, Quests.def(k))) for (Quests.Way w : s.ways) if (w.kind.equals(kind)) return w; return null; }
    private static Quests.Stage step(Quests.Kept k) { return Quests.open(k, Quests.def(k)).get(0); }

    // ------------------------------------------------------------------ the map's lakes
    @Test
    void aLakeIsOpenWaterTogetherAndDeepFromItsSize() {
        WorldMap m = Travel.map;
        int pond = Waters.deep(m, POND[0], POND[1]), river = Waters.deep(m, 13.5, 20.5);
        assertTrue(pond >= 0 && river >= 0 && pond != river, "the pond, and a river 200 m wide");
        assertEquals(4 * m.area, Waters.lakes(m).km2()[pond], 1e-9);
        assertEquals(-1, Waters.deep(m, DRY[0], DRY[1]));
        at(DRY);
        assertFalse(Waters.here());
        at(POND);
        assertTrue(Waters.here());
        assertEquals(2, Waters.all(m).size());
        assertArrayEquals(new int[]{23, 11}, Waters.nearest(m, 25, 12));
        assertTrue(Waters.name(m, 13, 20).endsWith("Roadside"));
    }

    @Test
    void itSwimsAsFarAsTheWaterGoesOnAndNoFurther() {
        WorldMap m = Travel.map;
        assertTrue(Waters.comes(m, new int[]{22, 10}, POND[0], POND[1]));
        assertFalse(Waters.comes(m, new int[]{22, 10}, 13.5, 20.5), "the pond has no way to the river");
        assertTrue(Waters.comes(m, new int[]{0, 20}, 29.5, 20.5), "thirteen kilometres down the river");
        assertTrue(Waters.at(m, new int[]{0, 20}, 29.5, 20.5));
        assertFalse(Waters.comes(m, null, POND[0], POND[1]) || Waters.comes(m, new int[]{0, 20}, DRY[0], DRY[1]) || Waters.comes(m, new int[]{5, 35}, POND[0], POND[1]));
    }

    // ------------------------------------------------------------------ the fight at the shore
    private UUID hunt(PlayerMock a, Quests.Kept k) {
        plugin.battle.d100 = () -> 30;   // a plain hit, no crit
        String r = Affairs.hunt(plugin, a, k, step(k), way(k, "hunt"));
        assertFalse(r.startsWith("!"), r);
        assertTrue(r.contains("the shore map"), r);
        fight = plugin.battle.state(a).fight;
        return fight.targets.entrySet().stream().filter(e -> e.getValue().foe.equals("eel")).findFirst().orElseThrow().getKey();
    }

    private String turn(PlayerMock a) {
        said(a);
        Battle.State s = plugin.battle.state(a);
        s.attacked = false; s.loud = true; s.sneaking = false;
        s.turnFrom = a.getLocation().toBlockLocation().add(3, 0, 0);
        plugin.battle.endTurnFor(a);
        for (int i = 0; i < 200 && fight.enemyPhase && !fight.over; i++) server.getScheduler().performTicks(20);
        return said(a);
    }

    /** One at the step of the eel. */
    private Quests.Kept grown(PlayerMock p) {
        at(POND);
        Quests.Kept k = newt(p);
        k.health = 100;
        for (String id : List.of("care", "gene", "water", "food")) k.passed.put(id, "");
        k.stage = 4;
        k.home = new int[]{22, 10};
        return k;
    }

    /** The last land before the water, and the first ten blocks from it, on his row. */
    private static Location bank(PlayerMock a, int back) { return bank(a.getLocation(), back); }

    private static Location bank(Location at, int back) {
        Location l = at.toBlockLocation();
        while (l.getBlock().getRelative(0, -1, 0).getType() != Material.WATER) l.add(-1, 0, 0);
        return l.add(1.5 + back, 0, 0.5);
    }

    @Test
    void theShoreHasDeepWaterOnOneSideAndThePartyNearIt() {
        PlayerMock a = player();
        UUID u = hunt(a, grown(a));
        LivingEntity eel = (LivingEntity) server.getEntity(u);
        Location l = eel.getLocation();
        assertTrue(Waters.top(world, l.getBlockX(), l.getBlockY(), l.getBlockZ()), "it lies in the water");
        assertTrue(a.getLocation().distance(l) < 40, "not far: " + a.getLocation().distance(l));
        assertFalse(a.getLocation().getBlock().getRelative(0, -1, 0).getType() == Material.WATER);
        assertTrue(fight.targets.get(u).swims && !fight.targets.get(u).drags);
        int z = a.getLocation().getBlockZ(), bank = bank(a, 0).getBlockX();
        assertEquals(Material.WATER, world.getBlockAt(bank - 12, Arena.Y - Waters.DEPTH, z).getType(), "deep out there");
        assertEquals(Material.SAND, world.getBlockAt(bank - 2, Arena.Y - 2, z).getType(), "shallow by the bank");
    }

    @Test
    void itGoesUnderAndComesUpAtWhoStandsAtTheEdge() {
        PlayerMock a = player();
        Quests.Kept k = grown(a);
        UUID u = hunt(a, k);
        Battle.Target t = fight.targets.get(u);
        LivingEntity eel = (LivingEntity) server.getEntity(u);
        a.teleport(bank(a, 0));
        eel.teleport(new Location(world, a.getLocation().getBlockX() - 9.5, Arena.Y - 1, a.getLocation().getBlockZ() + 0.5));
        double hp = plugin.character(a).hp;
        String said = "";
        for (int i = 0; i < 3 && !said.contains("comes up beside you"); i++) said = turn(a);
        assertTrue(said.contains("The water bursts open: The old eel comes up beside you!"), said);
        assertTrue(plugin.character(a).hp < hp, said);
        assertFalse(t.under, "up till its next turn");
        assertNull(Battle.unaimable(t, false));
        assertTrue(Waters.top(world, eel.getLocation().getBlockX(), eel.getLocation().getBlockY(), eel.getLocation().getBlockZ()), "never out of the water");
        // it never comes ashore: he steps back, it circles, and then it turns on the one it was after
        a.teleport(a.getLocation().add(12, 0, 0));
        said = turn(a);
        assertTrue(said.contains("nobody is within its reach"), said);
        assertTrue(t.under && eel.isInvisible());
        assertTrue(Battle.unaimable(t, false).contains("under the water"));
        turn(a);
        said = turn(a);
        assertTrue(said.contains("turns on the Newt") && said.contains("Step to the edge"), said);
        assertEquals(90, k.health);
        assertTrue(Burrow.shaken(eel, t).contains("brings it up, stunned"));
        assertTrue(!t.under && t.apLoss >= Burrow.STUN_AP);
    }

    @Test
    void theOneItWasAfterCanDieOfIt() {
        PlayerMock a = player();
        Quests.Kept k = grown(a);
        k.health = 10;
        String s = Quests.harried("eel");
        assertTrue(s.contains("is dead"), s);
        assertTrue(Quests.of(a).isEmpty());
        assertNull(Quests.harried("eel"), "nobody of ours is there any more");
        assertNull(Quests.harried("boar"));
    }

    @Test
    void theHuntWonIsTheStepDone() {
        PlayerMock a = player();
        Quests.Kept k = grown(a);
        UUID u = hunt(a, k);
        fight.targets.get(u).dead = true;
        plugin.battle.checkOver(a, plugin.battle.state(a), plugin.character(a));
        for (int i = 0; i < 40 && !Affairs.passed(k, "bully"); i++) server.getScheduler().performTicks(20);
        assertTrue(Affairs.passed(k, "bully"), k.log.toString());
    }

    @Test
    void aBeastThatDragsPullsHimUnderUnlessHeIsStrongEnough() {
        PlayerMock a = player();
        UUID u = hunt(a, grown(a));
        Battle.Target t = fight.targets.get(u);
        t.a[Rules.S] = 12;
        assertEquals(120, Waters.pull(t));
        LivingEntity eel = (LivingEntity) server.getEntity(u);
        a.teleport(bank(a, 20));
        eel.teleport(a.getLocation().add(-60, 0, 0));
        assertEquals("", Waters.drags(plugin.battle, a, plugin.battle.state(a), plugin.character(a), eel, t), "twenty blocks inland there is nothing to be dragged into");
        a.teleport(bank(a, 0));
        eel.teleport(new Location(world, a.getLocation().getBlockX() - 1.5, Arena.Y - 1, a.getLocation().getBlockZ() + 0.5));
        java.util.Random was = Try.dice;
        String s;
        try {
            Try.dice = TryTest.at(100, 1);
            s = Waters.drags(plugin.battle, a, plugin.battle.state(a), plugin.character(a), eel, t);
        } finally { Try.dice = was; }
        assertTrue(s.contains("DRAGS YOU UNDER (Athletics"), s);
        assertTrue(Hud.headInWater(a), "his breath counts there");
        // an Athletics as great as its pull needs no roll
        a.teleport(bank(new Location(world, a.getLocation().getX() + 30, Arena.Y, a.getLocation().getZ()), 0));
        t.a[Rules.S] = 1;
        s = Waters.drags(plugin.battle, a, plugin.battle.state(a), plugin.character(a), eel, t);
        assertTrue(s.contains("you hold on to the bank"), s);
    }

    // ------------------------------------------------------------------ the creature that outgrows its tub
    @Test
    void theDefinitionHoldsTogether() {
        Quests.Def d = Quests.defs.get("pond");
        assertEquals(List.of(), Affairs.errors(d));
        assertTrue(Affairs.is(d) && !Quests.errand(d));
        d.end.beast.foe = "nobody";
        d.care.until = "never";
        d.stages.get(1).ways.get(1).card = null;
        d.stages.get(1).ways.get(2).luck = null;
        assertEquals(4, Affairs.errors(d).size(), Affairs.errors(d).toString());
    }

    /** The server's own file, where it lies on this computer (never in the repository): it holds together. */
    @Test
    void thePrivateFileHoldsTogetherWhereThereIsOne() throws Exception {
        Path real = Path.of(System.getProperty("user.home"), "Documents", "LollyWood-Lore", "_work", "fallout", "quests", "quests.json");
        org.junit.jupiter.api.Assumptions.assumeTrue(Files.isRegularFile(real));
        Path dir = Files.createTempDirectory("real");
        Files.copy(real, dir.resolve("quests.json"));
        java.util.Set<String> kinds = Set.copyOf(Training.KINDS.keySet()), cards = Set.copyOf(Research.CARDS.keySet());
        Quests.load(dir);
        try {
            for (Quests.Def d : Quests.defs.values()) if (Affairs.is(d)) assertEquals(List.of(), Affairs.errors(d), d.key);
            assertTrue(Quests.defs.values().stream().anyMatch(d -> !Quests.errand(d) && d.end.beast != null && d.wild != null));
        } finally { Training.KINDS.keySet().retainAll(kinds); Research.CARDS.keySet().retainAll(cards); }
    }

    @Test
    void theCareIsTheOpenStepsAndTheRestOpensAfterIt() {
        PlayerMock p = player();
        at(POND);
        Quests.Kept k = newt(p);
        int day = plugin.character(p).day();
        k.fedUntil = k.cleanUntil = day + 10;
        Quests.catchUp(k, day + 2);
        assertEquals("Its gene", step(k).name, k.log.toString());
        assertEquals(1, k.stage);
        assertEquals("the Newt", Quests.called(k));
    }

    @Test
    void theQuestsOwnCardIsAProjectWhileItIsAsked() {
        PlayerMock p = player();
        at(POND);
        Quests.Kept k = newt(p);
        assertFalse(Research.CARDS.containsKey("q-test"), "nobody asks for it yet");
        Quests.stageDone(k, Quests.def(k), "the GM");
        Research.Card c = Research.CARDS.get("q-test");
        assertNotNull(c, "on the table from now on");
        assertTrue(Research.JOBS.containsKey("research|q-test|theory") && Research.JOBS.containsKey("research|q-test|prototype"));
        Quests.second(p);
        assertEquals(Quests.STUDIED, Research.project(plugin.production, c).find, "the creature itself shows how");
        assertTrue(Quests.label(Quests.def(k), way(k, "research")).contains("A newt's growth"));
        assertTrue(Quests.label(Quests.def(k), way(k, "research")).contains("30 %"), Quests.label(Quests.def(k), way(k, "research")));
        Research.project(plugin.production, c).status = "done";
        Quests.second(p);
        assertEquals("Deep water", step(k).name);
    }

    @Test
    void orLuckAmongWhatTheyBringIn() {
        PlayerMock p = player();
        at(POND);
        Quests.Kept k = newt(p);
        Quests.stageDone(k, Quests.def(k), "the GM");
        assertNull(Quests.onCatch(p, plugin.character(p), "junk", 50, new QuestsTest.NoDraw()), "not among the junk");
        assertNull(Quests.onCatch(p, plugin.character(p), "household", 1, WorldMapTest.fixed(0.9)));
        assertEquals("A cold vial", Quests.onCatch(p, plugin.character(p), "household", 1, WorldMapTest.fixed(0.1)));
        assertEquals("Deep water", step(k).name);
        assertNull(Quests.onCatch(p, plugin.character(p), "household", 50, new QuestsTest.NoDraw()), "once");
    }

    @Test
    void carriedToDeepWaterFedThereVisitedAndTheirs() {
        PlayerMock p = player();
        at(POND);
        Character c = plugin.character(p);
        Quests.Kept k = newt(p);
        Quests.Def d = Quests.def(k);
        k.passed.put("care", ""); k.passed.put("gene", ""); k.stage = 2;
        assertEquals(0.5, Quests.length(k, d), 1e-9);
        at(DRY);
        Quests.Stage s = step(k);
        assertTrue(Affairs.deal(k, s, s.ways.get(0), c).contains("by deep water"));
        assertFalse(Quests.grown(k, d));
        at(POND);
        assertEquals("Gone.", Affairs.deal(k, s, s.ways.get(0), c));
        assertEquals(22, k.home[0]);
        assertTrue(Quests.grown(k, d));
        // the lake feeds it: no day without its keeper hurts it, and it mends
        k.health = 50;
        assertEquals(List.of(), Quests.catchUp(k, c.day() + 4));
        assertTrue(k.health > 50);
        // food in bulk, so much a day, nothing too good for a fish
        s = step(k);
        Quests.Way feed = s.ways.get(0);
        assertEquals("! you carry no Food I-II (any) (0 of 10 delivered)", Quests.give(p, k, feed));
        p.getInventory().addItem(Items.make(Items.storeId("Food", 3, 1, "Goat's milk"), 5));
        assertTrue(Quests.give(p, k, feed).startsWith("! you carry no"));
        p.getInventory().addItem(Items.make(QuestsTest.fish, 16));
        at(DRY);
        assertTrue(Quests.give(p, k, feed).startsWith("! at the lake near"));
        at(POND);
        assertTrue(Quests.give(p, k, feed).startsWith("It takes 6 Food I-II (any): 6 of 10, about 3.4 m long"), k.log.toString());
        assertTrue(Quests.give(p, k, feed).contains("eaten its fill today"));
        k.lately.clear();   // the next day
        assertEquals("Huge.", Quests.give(p, k, feed));
        assertEquals(4, Quests.length(k, d), 1e-9);
        // the eel is dead; an afternoon by the water, days apart
        Quests.stageDone(k, d, "the GM");
        s = step(k);
        Quests.Way play = s.ways.get(0);
        assertEquals("A ball. (1 of 3; again in 3 days)", Affairs.deal(k, s, play, c));
        assertEquals("! again in 3 days", Affairs.deal(k, s, play, c));
        k.lately.values().forEach(x -> x[0] -= 3);
        assertTrue(Affairs.deal(k, s, play, c).startsWith("A dive. (2 of 3"));
        k.lately.values().forEach(x -> x[0] -= 3);
        assertEquals("It knows you.", Affairs.deal(k, s, play, c));
        assertTrue(k.log.stream().anyMatch(x -> x.endsWith("A boat.")));
        // theirs, in its lake: no head of the herd, nobody's to lead away
        assertTrue(Quests.over(k, d));
        assertEquals(6, Quests.length(k, d));
        Production.Beast b = plugin.production.beasts.get(0);
        assertEquals("Nessie", b.name);
        assertTrue(Training.knows(b, Training.Task.FIGHT));
        assertEquals(0, Training.ofRow(plugin.production, 3, 3));
        Training.settle(plugin.production, plugin.base, null);
        assertEquals(1, plugin.production.beasts.size(), "the herd's losses are not its");
        assertEquals(0, Training.care(plugin.production), "no keeper's work");
        assertTrue(Training.take(plugin.production, b, p.getUniqueId().toString()).contains("leaves the water for nobody"));
        assertTrue(Raids.beasts(plugin.production).isEmpty(), "the base is not by its lake");
        assertEquals("Nessie", Waters.guarded());
        assertEquals(1, Waters.friends().size());
        at(DRY);
        assertEquals("", Waters.guarded());
        assertTrue(Waters.friends().isEmpty());
        Quests.page(plugin, p, k);
        k.fedUntil = k.cleanUntil = -5;   // what a tub would have wanted long ago is nobody's care any more
        assertTrue(Quests.buttons(plugin, p).stream().noneMatch(x -> x.toString().contains("hungry")));
        Quests.letGo(k);
        assertTrue(Quests.released.isEmpty(), "it is theirs, not loose");
    }

    /** One of theirs in the pond. */
    private void nessie() {
        Production.Beast b = Training.add(plugin.production, Training.KINDS.get("Nessie"));
        b.name = "Nessie";
        b.home = new int[]{22, 10};
        b.tasks.add("FIGHT");
    }

    @Test
    void itFightsBesideThemByItsWater() {
        PlayerMock a = player();
        nessie();
        at(POND);
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("creature:boar"), "fight", 2), true));
        Travel.sceneTerrain = "field";
        String r = Travel.battleMap(plugin, a, Arena.Mode.AMBUSH);
        assertTrue(r.contains("the shore map"), r);
        fight = plugin.battle.state(a).fight;
        Battle.Target n = fight.targets.values().stream().filter(t -> t.name.equals("Nessie")).findFirst().orElseThrow();
        assertTrue(n.ally && n.swims && n.paid);
        assertEquals(1, fight.targets.values().stream().filter(t -> t.name.equals("Nessie")).count());
        UUID boar = fight.targets.entrySet().stream().filter(e -> !e.getValue().ally).findFirst().orElseThrow().getKey(), nu = fight.targets.entrySet().stream().filter(e -> e.getValue() == n).findFirst().orElseThrow().getKey();
        LivingEntity it = (LivingEntity) server.getEntity(nu);
        Location in = it.getLocation();
        assertTrue(Waters.top(world, in.getBlockX(), in.getBlockY(), in.getBlockZ()));
        // at a boar by the water: it swims to it on the surface and strikes
        Location by = bank(a, 0);
        LivingEntity bo = (LivingEntity) server.getEntity(boar);
        bo.teleport(by);
        it.teleport(new Location(world, by.getBlockX() - 3.5, Arena.Y - 1, by.getBlockZ() + 0.5));
        n.ap = 12;
        plugin.battle.d100 = () -> 30;
        int hp = fight.targets.get(boar).hp;
        Waters.cross(plugin.battle.raiders, fight, it, n, Set.of(), bo, fight.targets.get(boar), () -> { });
        while (!fight.pending.isEmpty()) fight.pending.poll().run();
        assertFalse(n.under, "nobody of its side loses sight of it");
        assertTrue(fight.targets.get(boar).hp < hp || fight.targets.get(boar).dead, "it bites");
    }

    @Test
    void nothingHostileComesNearItsLake() {
        PlayerMock a = player();
        nessie();
        Character c = plugin.character(a);
        WorldMap.Encounter boars = new WorldMap.Encounter(Travel.map.kinds.get("creature:boar"), "fight", 2);
        at(POND);
        StringBuilder out = new StringBuilder();
        Travel.meet(List.of(boars), List.of(c), c, WorldMapTest.fixed(0.5), out);
        assertTrue(Travel.scene.isEmpty(), out.toString());
        assertTrue(out.toString().contains("Nessie keeps this lake"), out.toString());
        at(DRY);
        Travel.meet(List.of(boars), List.of(c), c, WorldMapTest.fixed(0.5), new StringBuilder());
        assertFalse(Travel.scene.isEmpty() && out.toString().isEmpty());
    }

    // ------------------------------------------------------------------ those nobody keeps
    @Test
    void letBeItRunsWildFromTheThirdYear() {
        WorldMap m = Travel.map;
        int before = m.lairs.size();
        double start = m.tick == null ? 2 : m.tick.startYear;
        Quests.Def d = Quests.defs.get("pond");
        d.wild.years = start + 1;
        Quests.wild(m);
        assertEquals(before, m.lairs.size(), "not yet");
        PlayerMock p = player();
        at(new double[]{25.5, 12.5});
        Quests.letGo(newt(p));
        assertEquals(1, Quests.released.size());
        d.wild.years = start;
        Quests.wild(m);
        List<WorldMap.Src> l = m.lairs.stream().filter(x -> x.key.equals("quest:bignewt")).toList();
        assertEquals(3, l.size(), "two lakes at least, and the one it was let into");
        for (WorldMap.Src x : l) assertTrue(x.boss && Waters.deep(m, x.i + 0.5, x.j + 0.5) >= 0);
        assertTrue(Quests.released.isEmpty());
        Quests.wild(m);
        assertEquals(before + 3, m.lairs.size(), "once");
        assertTrue(m.table(l.get(0).i, l.get(0).j, 2, true).stream().anyMatch(r -> r.kind().key().equals("quest:bignewt") && r.fight() > 0), "met by its lake");
        assertTrue(Arena.foe("quest:bignewt").swims());
        assertTrue(Waters.wanted(List.of(new Arena.Group(m.kinds.get("quest:bignewt"), 1, false))));
        assertFalse(Waters.wanted(List.of(new Arena.Group(m.kinds.get("creature:boar"), 1, false))));
    }

    @Test
    void oneKeptSinceBeforeItsStepsHadNamesGoesOn() throws Exception {
        Path dir = load("{\"kept\":[{\"quest\":\"pond\",\"owner\":\"" + UUID.randomUUID() + "\",\"ownerName\":\"Bob\",\"kept\":true,\"stage\":2,\"health\":80,\"day\":1}],\"wild\":[\"pond\"],\"released\":[\"pond:1:2\"]}");
        Quests.Kept k = Quests.kept.get(0);
        assertEquals(Set.of("care", "gene"), k.passed.keySet());
        assertEquals("Deep water", step(k).name);
        assertEquals(List.of("pond"), Quests.wild);
        k.home = new int[]{22, 10};
        k.lately.put("food:0", new int[]{3, 4});
        Quests.save();
        Quests.load(dir);
        assertArrayEquals(new int[]{22, 10}, Quests.kept.get(0).home);
        assertArrayEquals(new int[]{3, 4}, Quests.kept.get(0).lately.get("food:0"));
        assertEquals(List.of("pond:1:2"), Quests.released);
    }
}
