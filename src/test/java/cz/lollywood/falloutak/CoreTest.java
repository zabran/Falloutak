package cz.lollywood.falloutak;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** A creature that burns the radiation it has stored (the 242nd), a made-up one; and the hunt of it ({@link Affairs#hunt}). */
class CoreTest extends MockGame {
    static final String BEAST = "{\"key\":\"burner\",\"name\":\"The burner\",\"mob\":\"OCELOT\",\"mass_kg\":70,\"a\":[5,5,5,5,5,8,5],\"ac\":5,\"dt\":2,\"dr\":0.1,\"skill\":50,\"dmg\":[5,9],\"reach\":1,\"attack_ap\":4,\"attack\":\"claws\",\"run_away\":0,"
            + "\"core\":{\"rads\":1000,\"mend\":0.5,\"cost\":10,\"reach\":10,\"glow\":100,\"speed\":4,\"day\":0.1,\"out\":\"+mild\"}}";
    static final String QUEST = "{\"foes\":[" + BEAST + "],\"quests\":[{\"key\":\"hunt\",\"name\":\"The hunt\",\"level\":2,\"starts\":\"It is there.\",\"stages\":["
            + "{\"id\":\"beast\",\"side\":\"It\",\"name\":\"The beast\",\"text\":\"Find it.\",\"done\":\"Quiet.\",\"size\":1,\"ways\":["
            + "{\"kind\":\"hunt\",\"foe\":\"burner\",\"at\":\"Roadside\",\"button\":\"Hunt it\",\"text\":\"down in one go\",\"ends\":{\"dead\":{\"kind\":\"deal\",\"says\":\"Dead.\",\"passes\":[\"home\"]},\"spent\":{\"kind\":\"deal\",\"says\":\"Tame.\",\"passes\":[\"+mild\"]}}},"
            + "{\"kind\":\"deal\",\"hours\":3,\"rads\":100,\"button\":\"Sit by it\",\"text\":\"till it sleeps\"},"
            + "{\"kind\":\"deal\",\"hours\":2,\"rads\":100,\"whole\":true,\"button\":\"Cut it\",\"text\":\"one of you\"},"
            + "{\"kind\":\"tame\",\"foe\":\"burner\",\"at\":\"Roadside\",\"skill\":\"Biology\",\"button\":\"Tame it\",\"text\":\"as any wild animal\"}]},"
            + "{\"id\":\"home\",\"side\":\"It\",\"after\":[\"beast\"],\"name\":\"A home\",\"text\":\"Where?\",\"done\":\"There.\",\"size\":1,\"ways\":["
            + "{\"kind\":\"deal\",\"marked\":\"+mild\",\"button\":\"Here\",\"text\":\"it is mild\",\"beast\":{\"foe\":\"burner\",\"name\":\"The burner\",\"can\":[\"GUARD\",\"FIGHT\"],\"most\":2},\"clean\":[{\"place\":\"Roadside\",\"km\":2,\"days\":10}]},{\"kind\":\"deal\",\"marked\":\"-mild\",\"at\":\"Westtown\",\"button\":\"There\",\"text\":\"as it is\",\"clean\":[{\"place\":\"Westtown\",\"km\":2,\"days\":10,\"worse\":true}]}]}],"
            + "\"end\":{\"text\":\"Over.\",\"size\":1}}]}";

    @BeforeEach
    void up2() throws Exception {
        Diplomacy.st = new Diplomacy.State();
        Diplomacy.clock = () -> 10;
        Arena.use = world;
        Travel.use(WorldMapTest.fixture());
        Travel.here("Roadside");
        Core.LEFT.clear();
        Path dir = Files.createTempDirectory("hunt");
        Files.writeString(dir.resolve("quests.json"), QUEST);
        Quests.load(dir);
    }

    @AfterEach
    void down2() {
        Quests.defs.clear(); Quests.foes.clear(); Quests.kept.clear(); Quests.file = null; Quests.defsFile = null; Training.KINDS.remove("The burner"); Core.LEFT.clear(); Core.last = null;
        Travel.map = null; Travel.scene.clear(); Arena.use = null; Arena.current = null; Diplomacy.st = new Diplomacy.State();
    }

    static Battle.Target beast() { return Arena.target(Arena.parseFoe(JsonParser.parseString(BEAST).getAsJsonObject()), "The burner", new Random(1)); }

    @Test
    void hurtItMendsOutOfItsStoreAndRuns() {
        Battle.Target t = beast();
        assertEquals(1000, t.left);
        assertEquals(List.of(), Core.turn(t), "whole, it does nothing of the kind");
        assertFalse(t.flees);
        int full = t.hpMax;
        t.hp = 1;
        t.legCrippled = true;
        t.sedatedAt = 3;
        t.out = true;
        assertTrue(Core.turn(t).get(0).contains("BURNS"));
        assertEquals(1 + (int) Math.ceil(full / 2.0), t.hp, "half its body a turn");
        assertEquals(1000 - 10 * Math.ceil(full / 2.0), t.left, 1e-9, "at ten rads a point");
        assertTrue(t.flees && !t.legCrippled && !t.out && t.sedatedAt < 0, "and it runs, whatever held it");
        assertEquals(t.left, Core.LEFT.get("burner"));
        Battle.Target again = beast();
        assertEquals(t.left, again.left, "remembered to the next fight");
    }

    /** The 243rd: a private creature may bring a model of its own. */
    @Test
    void itMayHaveAModelOfItsOwn() {
        Creatures.Kind k = Creatures.own("The burner", JsonParser.parseString("{\"name\":\"burner\",\"animations\":[\"idle\",\"walk\",\"pounce\",\"burn\",\"lie\"],\"base\":\"HORSE\",\"hitbox\":1.2,\"stand_in\":1.5,\"sound\":\"leopard\",\"cries\":[\"pounce\"]}").getAsJsonObject());
        try {
            assertEquals(org.bukkit.entity.Horse.class, k.base());
            Arena.Foe f = Arena.parseFoe(JsonParser.parseString(BEAST.replace("\"mob\":", "\"creature\":\"burner\",\"mob\":")).getAsJsonObject());
            org.bukkit.entity.LivingEntity e = Arena.spawn(world, f, new org.bukkit.Location(world, 0.5, 4, 0.5), "The burner");
            assertSame(k, Creatures.kindOf(e));
            assertTrue(e instanceof org.bukkit.entity.Horse);
            assertFalse(Creatures.play(e, "burn"), "no models on the mock server: only its sound");
        } finally { Creatures.KINDS.remove("burner"); }
    }

    @Test
    void onlyDownedBetweenTwoTurnsItDies() {
        Battle.Target t = beast();
        t.hp = 0;
        assertEquals(Core.DEAD, Core.after());
        t = beast();
        t.hp = 5;
        assertEquals(Core.AWAY, Core.after());
        assertEquals(t.hpMax, t.hp, "away, it mends the rest");
        assertEquals(1000 - 10.0 * (t.hpMax - 5), Core.LEFT.get("burner"), 1e-9);
        assertNull(Core.after(), "no such creature in this fight");
    }

    @Test
    void drivenLongEnoughItsLightGoesOut() {
        int hunts = 0;
        String how = Core.AWAY;
        while (how.equals(Core.AWAY) && hunts < 100) { Battle.Target t = beast(); t.hp = t.hpMax / 2; how = Core.after(); hunts++; }
        assertEquals(Core.SPENT, how);
        Battle.Target t = beast();
        assertEquals((int) Math.ceil(1000.0 / (10 * (t.hpMax - t.hpMax / 2))), hunts, 1);
        assertTrue(Core.turn(t).get(0).contains("GOES OUT"));
        assertTrue(t.asleep && !t.inFight());
        Core.LEFT.put("burner", 100.0);
        Core.rest("burner", t.core, 3);
        assertEquals(400, Core.LEFT.get("burner"), 1e-9, "left alone it eats: a tenth of a full store a day");
        Core.rest("burner", t.core, 100);
        assertEquals(1000, Core.LEFT.get("burner"), 1e-9);
    }

    @Test
    void itsLightFallsOnWhoStandsNear() {
        Battle.Target t = beast();
        assertEquals(100, Core.glow(t, 0), 1e-9);
        assertEquals(50, Core.glow(t, 5), 1e-9);
        assertEquals(0, Core.glow(t, 10), 1e-9);
        t.left = 500;
        assertEquals(60, Core.glow(t, 0), 1e-9, "a dimmer one");
        Character c = Character.sample("Near");
        c.survival.put(Rules.Stat.RADS, 0.0);
        double res = Math.max(0, c.resistances()[1]) / 100;
        assertTrue(Core.shine(t, c, 0).contains("rads"));
        assertEquals(60 * (1 - res), c.survival.get(Rules.Stat.RADS), 1e-9);
        assertEquals("", Core.shine(t, c, 11));
        t.left = 0;
        assertEquals("", Core.shine(t, c, 0), "spent, it is dark");
    }

    @Test
    void theHuntIsInPersonOnceADayAndEndsItsOwnWay() {
        PlayerMock p = player();
        Quests.Kept k = Quests.take(p, plugin.character(p), Quests.defs.get("hunt"));
        Quests.Def d = Quests.def(k);
        assertEquals(List.of(), Affairs.errors(d));
        Quests.Stage s = d.stages.get(0);
        Quests.Way w = s.ways.get(0);
        Travel.here("Westtown");
        assertTrue(Affairs.huntWants(k, plugin.character(p), w).contains("in Roadside"));
        Travel.here("Roadside");
        assertEquals("", Affairs.huntWants(k, plugin.character(p), w));
        String r = Affairs.hunt(plugin, p, k, s, w);
        assertFalse(r.startsWith("!"), r);
        assertNotNull(Core.last);
        assertEquals("quest:burner", "quest:" + Core.last.foe);
        assertTrue(Affairs.huntWants(k, plugin.character(p), w).contains("cold"));
        plugin.battle.stop(p);
        Core.last = beast();
        Core.last.hp = 5;
        assertEquals(Core.AWAY, Affairs.hunted(k, s, w));
        assertTrue(k.log.get(k.log.size() - 1).contains("got away"));
        assertTrue(k.core.get("burner") < 1000);
        assertTrue(Affairs.open(k, d).contains(s), "the step stands open");
        Core.LEFT.put("burner", 20.0);
        Core.last = beast();
        Core.last.hp = 5;
        assertEquals(Core.SPENT, Affairs.hunted(k, s, w));
        assertTrue(Affairs.passed(k, "beast") && Affairs.passed(k, "+mild"));
        assertEquals("", Affairs.wants(k, plugin.character(p), d.stages.get(1).ways.get(0)), "what was done left its mark");
        assertTrue(Affairs.past(k, d.stages.get(1).ways.get(1)), "and what was for the wild one only is gone");
        assertTrue(Affairs.deal(k, d.stages.get(1), d.stages.get(1).ways.get(1), plugin.character(p)).startsWith("!"));
        Affairs.deal(k, d.stages.get(1), d.stages.get(1).ways.get(0), plugin.character(p));
        assertTrue(Affairs.over(k, d));
        assertEquals(1, Diplomacy.st.cleaned.size());
    }

    /** The 244th (*"we already have rules for taming ... just reuse it"*): the need is its strength's, calm and in a fight, and a number of the quest's own is an error. */
    @Test
    void itIsTamedByTheRulesOfEveryWildAnimal() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        Quests.Kept k = Quests.take(p, c, Quests.defs.get("hunt"));
        Quests.Def d = Quests.def(k);
        Quests.Stage s = d.stages.get(0);
        Quests.Way hunt = s.ways.get(0), tame = s.ways.get(3);
        int need = Rules.tameNeed(beast().xp);
        assertEquals(need, Taming.need("burner"));
        assertEquals(need, Affairs.need(tame));
        assertEquals(need, Quests.need(d, tame));
        assertTrue(Taming.tamable("burner"), "in a fight too");
        assertNull(Taming.into("burner"), "but no row of the store");
        assertTrue(Taming.bind(plugin.production, "burner").startsWith("!"));
        int bio = Rules.skillIndex("Biology");
        c.points[bio] -= (int) Math.ceil(c.skill("Biology") - need) + 1;
        assertTrue(Affairs.deal(k, s, tame, c).contains(" of " + need + ": a roll at"), "below its need a roll");
        k.tried.clear();
        c.points[bio] += 60;
        Affairs.page(plugin, p, k);
        assertTrue(Affairs.label(c, tame).contains("by its strength"));
        Battle.Target t = beast();
        assertTrue(Taming.tameInFight(t, need + Taming.FIGHT_MARGIN - 1, null, TryTest.at(100, 1)).startsWith("!"), "wilder in a fight");
        assertFalse(Taming.tameInFight(t, need + Taming.FIGHT_MARGIN, null, PoisonTest.fail()).startsWith("!"));
        assertTrue(t.ally && t.tamed);
        t.hp = 1;
        Core.turn(t);
        assertFalse(t.flees, "it burns beside you, it does not run from you");
        assertEquals(List.of(), Taming.afterFight(plugin.base, null));
        Core.last = t;
        assertEquals(Core.TAMED, Affairs.hunted(k, s, hunt), "tamed in the fight: the quest's own way");
        assertTrue(Affairs.passed(k, "beast"));
        tame.need = 50;
        assertTrue(Affairs.errors(d).stream().anyMatch(x -> x.contains("strength")), "a number of the quest's own is refused");
    }

    /** 265: healed, it lives with the players as one of the big beasts: its stall, its fodder, taught as any; its light is out. */
    @Test
    void healedItLivesWithThePlayers() {
        PlayerMock p = player();
        Quests.Kept k = Quests.take(p, plugin.character(p), Quests.defs.get("hunt"));
        Quests.Def d = Quests.def(k);
        assertNotNull(beast().core);
        k.passed.put("beast", "x");
        k.passed.put("+mild", "x");
        assertNull(beast().core, "its light is out: an animal like others");
        int was = plugin.base.count("Livestock", 3, 3), n = plugin.production.beasts.size();
        assertFalse(Affairs.deal(k, d.stages.get(1), d.stages.get(1).ways.get(0), plugin.character(p)).startsWith("!"));
        assertEquals(was + 1, plugin.base.count("Livestock", 3, 3));
        assertEquals(n + 1, plugin.production.beasts.size());
        Production.Beast b = plugin.production.beasts.get(n);
        assertEquals("The burner", b.name);
        Training.Kind kd = Training.kind(b);
        assertEquals("The burner", kd.an());
        assertEquals(Taming.need("burner") + Taming.TRAIN_MARGIN, Training.need(kd, Training.Task.FIGHT));
        assertEquals(1, Diplomacy.st.cleaned.size(), "and the ground round them");
        b.tasks.add(Training.Task.FIGHT.name());
        assertTrue(Training.figure(b, "The burner", new Random(1)).hpMax > 0, "it comes into their fights");
        Training.KINDS.remove("The burner");
        Quests.loadDefs();
        assertNotNull(Training.kind(b), "known again after a restart");
    }

    /** The 243rd: anybody may stay by it, and takes its light; a glowing one only fills up. */
    @Test
    void hoursBesideItAreTakenInTurnsAndCostTheirRads() {
        PlayerMock p = player();
        Quests.Kept k = Quests.take(p, plugin.character(p), Quests.defs.get("hunt"));
        Quests.Def d = Quests.def(k);
        Quests.Stage s = d.stages.get(0);
        Quests.Way sit = s.ways.get(1), cut = s.ways.get(2);
        Character a = Character.sample("First"), b = Character.sample("Second");
        for (Character c : List.of(a, b)) c.survival.put(Rules.Stat.RADS, 0.0);
        double dose = Core.dose(a, 1, 100), clock = a.clock;
        assertTrue(dose > 0 && dose <= 100, "his resistance counted: " + dose);
        assertTrue(Affairs.price(a, sit, 1).contains("+" + Math.round(dose) + " rads"), Affairs.price(a, sit, 1));
        assertTrue(Affairs.stay(k, s, sit, a, 1).contains("2 h more"));
        assertEquals(dose, a.survival.get(Rules.Stat.RADS), 5, "his own body took them in");
        assertEquals(clock + 1, a.clock, 1e-9, "an hour of his went by");
        assertEquals(0, a.nearRads, 1e-9, "and he is out of it again");
        assertEquals(2, Affairs.hoursLeft(k, s, sit), 1e-9);
        assertEquals(2, Affairs.hoursLeft(k, s, cut), 1e-9, "each way its own hours");
        assertTrue(Affairs.open(k, d).contains(s));
        assertFalse(Affairs.stay(k, s, sit, b, 5).startsWith("!"));
        assertEquals(2 * Core.dose(b, 1, 100), b.survival.get(Rules.Stat.RADS), 10, "the second one stayed what was left, no more");
        assertTrue(Affairs.passed(k, "beast"));

        Quests.Kept n = Quests.take(p, plugin.character(p), Quests.defs.get("hunt"));
        Character g = Character.sample("Hand");
        g.survival.put(Rules.Stat.RADS, 0.0);
        assertFalse(Affairs.stay(n, s, cut, g, 1).startsWith("!"));
        assertEquals(2 * Core.dose(g, 1, 100), g.survival.get(Rules.Stat.RADS), 10, "in one go, whatever was asked");
        assertTrue(Affairs.passed(n, "beast"));
    }

    @Test
    void theGroundRoundItGetsWorseWhereItLivesAsItIs() {
        WorldMap m = Travel.map;
        WorldMap.Place q = m.place("Westtown");
        int i = q.i(), j = q.j(), was = m.groundAt(i, j);
        Quests.Clean c = new Quests.Clean();
        c.place = "Westtown"; c.km = 2; c.days = 10; c.from = 10; c.worse = true;
        Diplomacy.st.cleaned.add(c);
        assertEquals(was, m.groundAt(i, j));
        Diplomacy.clock = () -> 20;
        assertEquals(Math.min(3, was + 1), m.groundAt(i, j));
        Diplomacy.clock = () -> 400;
        assertEquals(3, m.groundAt(i, j), "heavy ground at last");
        Quests.Clean e = new Quests.Clean();
        e.place = "Westtown"; e.km = 2; e.days = 10; e.from = 10;
        Diplomacy.st.cleaned.add(e);
        assertEquals(was, m.groundAt(i, j), "one eats what the other leaves");
    }

    @Test
    void theGroundGetsAClassBetterEverySoManyDays() {
        WorldMap m = Travel.map;
        WorldMap.Place q = m.place("Roadside");
        int hot = -1;
        for (int i = 0; i < m.h && hot < 0; i++) for (int j = 0; j < m.w; j++) if (m.groundAt(i, j) >= 2) { hot = i * m.w + j; break; }
        assertTrue(hot >= 0, "the test's map has hot ground");
        int i = hot / m.w, j = hot % m.w, was = m.groundAt(i, j);
        Quests.Clean c = new Quests.Clean();
        c.place = "Roadside"; c.km = m.km(i + 0.5, j + 0.5, q.i() + 0.5, q.j() + 0.5) + 0.1; c.days = 10; c.from = 10;
        Diplomacy.st.cleaned.add(c);
        assertEquals(was, m.groundAt(i, j), "not at once");
        Diplomacy.clock = () -> 20;
        assertEquals(was - 1, m.groundAt(i, j));
        Diplomacy.clock = () -> 200;
        assertEquals(0, m.groundAt(i, j));
        c.km = 0.01;
        assertEquals(was, m.groundAt(i, j), "elsewhere as it was");
    }
}
