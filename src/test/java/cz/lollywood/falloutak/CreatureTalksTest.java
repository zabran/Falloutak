package cz.lollywood.falloutak;

import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 77, the creatures that talk (`09d` §1): the wolf packs through their sapient alpha (Marek 11-22: *"you can actually negotiate
 * with them"*), a Jóžin group only when one of it is not feral (Marek 11-23: *"some of them may not be feral, but most are insane"*);
 * never the robots, never the other beasts.
 */
class CreatureTalksTest extends MockGame {

    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() {
        Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); Talks.dice = null;
        Talks.jozinWith = null; Talks.meatPaid = 0; Loot.clear();
    }

    private Travel.Met scene(String key, String type, int count, boolean seen) {
        Travel.Met m = new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get(key), type, count), seen);
        Travel.scene.add(m);
        Travel.sceneTerrain = "field";
        return m;
    }

    private static Random d100(int roll) { return WorldMapTest.fixed((roll - 1) / 100.0 + 1e-9); }

    @Test
    void theAlphasPacksTalkAJozinGroupOnlyWhenOneIsNotFeral() {
        Travel.Met wolves = new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("creature:wolves"), "sight", 6), true);
        Travel.Met boar = new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("creature:boar"), "fight", 4), true);
        Travel.Met robot = new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("robot:lifter-robot@testplant"), "fight", 1), true);
        Travel.Met raiders = new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("raiders:pond"), "fight", 3), true);
        Travel.Met jozin = new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("creature:jozin"), "fight", 2), true);
        assertTrue(Talks.talks(wolves), "every pack is led by its alpha");
        assertTrue(Talks.talks(raiders));
        assertFalse(Talks.talks(boar));
        assertFalse(Talks.talks(robot), "never the robots");
        assertFalse(Talks.talks(jozin), "most are insane");
        jozin.lucid = true;
        assertTrue(Talks.talks(jozin), "one of them not feral");
        // the walk's meeting: a Jóžin group lucid in a fifth of the meetings [EXAMPLE], the others never
        Random r = new Random(7);
        int lucid = 0, n = 4000;
        for (int k = 0; k < n; k++) if (Travel.met(jozin.e, true, true, r).lucid) lucid++;
        assertEquals(Talks.LUCID_SHARE, lucid / (double) n, 0.02);
        for (int k = 0; k < 200; k++) assertFalse(Travel.met(wolves.e, true, true, r).lucid);
        assertTrue(Travel.met(new WorldMap.Encounter(Travel.map.kinds.get("creature:jozin2"), "sight", 3), true, true, new Random(1) {
            @Override public double nextDouble() { return 0; }
        }).lucid, "Dalešice's Jóžins too");
    }

    @Test
    void theAlphaWarnsOfTheDensRoundItsGroundTheOldOnesOnlyForMeatOrAGoodWordNeverTheRobots() {
        WorldMap.Src tigers = null, robots = null;
        for (WorldMap.Src l : Travel.map.lairs) { if (l.kind.equals("tigers")) tigers = l; if (l.type.equals("robot")) robots = l; }
        assertNotNull(tigers);
        assertNotNull(robots);
        assertTrue(tigers.boss, "the zoo's tigers: an old one's den");
        String tigerName = Travel.map.kinds.get("creature:tigers").name();
        Travel.pi = tigers.i + 0.5; Travel.pj = tigers.j + 0.5;
        assertTrue(Talks.dens(true).contains(tigerName), "paid: the old ones' den: " + Talks.dens(true));
        assertFalse(Talks.dens(false).contains(tigerName), "free: never the old ones': " + Talks.dens(false));
        Travel.pi = robots.i + 0.5; Travel.pj = robots.j + 0.5;
        for (boolean b : new boolean[]{false, true}) {
            String d = Talks.dens(b);
            assertFalse(d.contains("lifter") || d.contains("robot"), "never the robots (the GM's places): " + d);
        }
        for (WorldMap.Src l : Travel.map.lairs) if (!l.kind.equals("wolves")) l.cleared = true;
        assertTrue(Talks.dens(true).contains("Nothing"), "no den left round here: " + Talks.dens(true));
    }

    @Test
    void aHostilePackSeenFirstIsTalkedDownThroughItsAlphaOnTheBattleMap() {
        PlayerMock a = player();
        Travel.Met m = scene("creature:wolves", "fight", 3, true);
        Travel.menu(plugin, a);
        assertTrue(page().buttons().stream().anyMatch(x -> x.label().equals("Talk to " + m.e.kind().name())), "the talk is offered: " + page().text());
        Talks.dice = d100(1);
        Talks.parley(plugin, a, m);
        Battle.Fight f = plugin.battle.fightOf(a);
        assertNotNull(f.talk, "the alpha talks");
        assertTrue(f.talk.beasts);
        long talking = f.targets.values().stream().filter(t -> t.talking).count();
        assertTrue(talking >= 1, "the pack holds");
        f.round = Battle.TALK_ROUNDS;
        plugin.battle.talkStep(f);
        assertNull(f.talk);
        assertTrue(said(a).contains("back off and go their way"), said(a));
        for (Battle.Target t : f.targets.values()) assertTrue(t.escaped, "the pack is gone");
        if (plugin.battle.inBattle(a)) plugin.battle.stop(a);
    }

    @Test
    void aTalkWithTheAlphaThatGoesWrongTheyAttackFirst() {
        PlayerMock a = player();
        Travel.Met m = scene("creature:wolves", "fight", 3, true);
        Talks.dice = d100(100);
        Talks.parley(plugin, a, m);
        Battle.Fight f = plugin.battle.fightOf(a);
        assertTrue(f.talk.failAt > 0, "a failed check");
        f.round = f.talk.failAt;
        plugin.battle.talkStep(f);
        assertTrue(said(a).contains("bare their teeth. They attack first."), said(a));
        if (plugin.battle.inBattle(a)) plugin.battle.stop(a);
    }

    @Test
    void aBoarOrAFeralJozinGroupCannotBeTalkedTo() {
        PlayerMock a = player();
        Travel.Met m = scene("creature:boar", "fight", 3, true);
        assertTrue(Talks.parley(plugin, a, m).startsWith("!"));
        Travel.Met j = scene("creature:jozin", "fight", 2, true);
        assertTrue(Talks.parley(plugin, a, j).startsWith("!"), "an insane group");
        Travel.menu(plugin, a);
        assertTrue(page().buttons().stream().noneMatch(x -> x.label().startsWith("Talk to ")), page().text());
    }

    @Test
    void aPeacefulPacksAlphaTellsOfTheOldOnesDenForMeat() {
        PlayerMock a = player();
        WorldMap.Src tigers = null;
        for (WorldMap.Src l : Travel.map.lairs) if (l.kind.equals("tigers")) tigers = l;
        Travel.pi = tigers.i + 0.5; Travel.pj = tigers.j + 0.5;
        Travel.Met m = scene("creature:wolves", "sight", 6, true);
        a.getInventory().addItem(Items.make(Items.storeId("Food", 1, 1, "Raw meat"), 10));
        a.getInventory().addItem(Items.make(Items.storeId("Textile", 2, 1, "Tanned leather"), 3));
        Travel.menu(plugin, a);
        clickAndClose("Talk with the alpha: " + m.e.kind().name());
        assertTrue(page().text().contains("old ones' dens"), page().text());
        assertTrue(page().buttons().stream().anyMatch(x -> x.label().startsWith("Give: Raw meat")), "meat it takes");
        assertTrue(page().buttons().stream().noneMatch(x -> x.label().startsWith("Give: Tanned leather")), "not leather");
        for (int k = 0; k < 10 && !Travel.scene.isEmpty(); k++)
            clickAndClose(page().buttons().stream().filter(x -> x.label().startsWith("Give: Raw meat")).findFirst().orElseThrow().label());
        assertTrue(Travel.scene.isEmpty(), "fed: it tells");
        assertTrue(said(a).contains(Travel.map.kinds.get("creature:tigers").name()), "the old ones' den named: " + said(a));
        int meat = 0;
        for (ItemStack it : a.getInventory().getContents()) { String id = Items.id(it); if (id != null && id.contains("Raw meat")) meat += it.getAmount(); }
        assertTrue(meat < 10 && meat > 0, "it ate what the price took: " + meat + " left");
    }

    @Test
    void aLucidJozinSwapsItsFindForAnythingAndKeepsNothing() {
        PlayerMock a = player();
        Travel.Met j = scene("creature:jozin", "sight", 2, true);
        Travel.menu(plugin, a);
        assertTrue(page().buttons().stream().noneMatch(x -> x.label().startsWith("Bargain with a Jóžin")), "a feral group: no bargain");
        j.lucid = true;
        a.getInventory().addItem(Items.make(Items.storeId("Textile", 2, 1, "Tanned leather"), 1));
        Travel.menu(plugin, a);
        clickAndClose("Bargain with a Jóžin: " + j.e.kind().name());
        assertTrue(page().text().contains("is not feral") && page().text().contains("anything will do"), page().text());
        String find = Talks.jozinFind;
        assertNotNull(find);
        String leather = Items.storeId("Textile", 2, 1, "Tanned leather");
        int before = Items.carried(a).getOrDefault(find, 0) - (find.equals(leather) ? 1 : 0);   // the leather given, if its find is leather too
        clickAndClose(page().buttons().stream().filter(x -> x.label().startsWith("Give: Tanned leather")).findFirst().orElseThrow().label());
        assertTrue(Travel.scene.isEmpty(), "it sinks back: the meeting is over");
        assertEquals(before + 1, Items.carried(a).getOrDefault(find, 0), "its find is his: " + Talks.name(find));
        assertTrue(said(a).contains("It takes the Tanned leather"), said(a));
        assertNull(Talks.jozinWith, "nothing kept: tomorrow it will not remember");
    }
}
