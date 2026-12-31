package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 15, the medic's doses in a fight (RULED 11-28, Marek: *"yes, all of them seem fine. Add them. It would be best if the medic could
 * switch the dart content on spot from the drug, so that it can be still used on melee without shooting."*): a Plain dart filled on the
 * spot with a dose he carries, or the dose by hand within reach. The AP, the reach and the rounds EXAMPLE.
 */
class MedDartsTest extends MockGame {

    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); plugin.battle.d100 = () -> new Random().nextInt(100) + 1; }

    private static Random calm() { return new Random() { @Override public double nextDouble() { return 0.99; } @Override public int nextInt(int b) { return 0; } }; }

    private static Data.Chem chem(String n) { Data.Chem c = Data.CHEMS.get(n); assertNotNull(c, n); return c; }

    @Test
    void eachDoseDoesWhatItDoesByHand() {
        Character s = AirTest.human();
        s.hp = 10;
        s.bleeding = 2;
        String r = MedDarts.give(s, "Stimpak", 0, calm());
        assertTrue(s.hp > 10 && s.bleeding == 0, r);
        Character n = AirTest.human();
        n.dose(chem("Codeine"), calm());
        n.dose(chem("Alcohol"), calm());
        assertTrue(n.breathingStage(), "the test is not empty: codeine and a drink stop the breathing");
        MedDarts.give(n, "Naloxone", 0, calm());
        assertFalse(n.breathingStage(), "naloxone ends it");
        Character a = AirTest.human();
        a.survival.put(Rules.Stat.POISON, 30.0);
        MedDarts.give(a, "Antidote", 0, calm());
        assertEquals(0, a.survival.get(Rules.Stat.POISON), 1e-9, "the antidote soaks up the poison (75 at once)");
        Character v1 = AirTest.human(), v2 = AirTest.human();
        Poison.bite(v1, "left leg", 5, new Random(4));
        Poison.bite(v2, "left leg", 5, new Random(4));
        assertEquals(Meds.useSelf(v2, "Antivenom", new Random(5)), MedDarts.give(v1, "Antivenom", 0, new Random(5)), "the antivenom into a muscle, as by oneself");
        assertTrue(Poison.on(v1, Poison.MUSCLE), "it works on him");
        Character t = AirTest.human();
        t.survival.put(Rules.Stat.POISON, 50.0);
        assertNull(MedDarts.refuse(t, "Atropine", 49), "under Medicine 50 the dose is a roll");
        assertNull(MedDarts.refuse(t, "Atropine", 50));
        MedDarts.give(t, "Atropine", 50, calm());
        assertEquals(50 - Meds.ATROPINE, t.survival.get(Rules.Stat.POISON), 1e-9);
        Character dead = AirTest.human();
        dead.dead = true;
        for (String d : MedDarts.DRUGS) assertNotNull(MedDarts.refuse(dead, d, 100), d + " on the dead");
    }

    @Test
    void adrenalineHoldsADyingManAtOneHpForThreeRounds() {
        Character c = AirTest.human();
        c.hp = 5;
        assertNotNull(MedDarts.refuse(c, "Adrenaline", 0), "not dying");
        c.hp = -3;
        assertNull(MedDarts.refuse(c, "Adrenaline", 0));
        String r = MedDarts.give(c, "Adrenaline", 0, calm());
        assertEquals(1, c.hp, r);
        assertTrue(c.holding());
        assertNotNull(MedDarts.refuse(c, "Adrenaline", 0), "held already");
        Hud.round(c, new Random(1));
        Hud.round(c, new Random(1));
        assertEquals(1, c.hp, "two rounds: still held");
        Hud.round(c, new Random(1));
        assertFalse(c.holding());
        assertEquals(-3, c.hp, "the third round ends it: where he was");
        assertTrue(String.join("; ", c.news).contains("the adrenaline wears off"), c.news.toString());
        Character h = AirTest.human();
        h.hp = -2;
        MedDarts.give(h, "Adrenaline", 0, calm());
        h.hp -= 1;   // a hit while held comes off the hold
        for (int k = 0; k < MedDarts.ADRENALINE_ROUNDS; k++) Hud.round(h, new Random(1));
        assertEquals(-2, h.hp, "never below what was real");
        Character m = AirTest.human();
        m.hp = -2;
        m.traits.add(new Character.Feat("Medical Marvel", "trait", ""));
        assertTrue(m.has("Medical Marvel"), "the test is not empty");
        assertNotNull(MedDarts.refuse(m, "Adrenaline", 0), "Medical Marvel: nobody stabilises him");
    }

    @Test
    void whereTheDartLandsAndWhetherItGetsThrough() {
        assertTrue(MedDarts.isDose("gear:Stimpak", "Stimpak"));
        assertTrue(MedDarts.isDose("gear:Adrenaline", "Adrenaline"));
        assertTrue(MedDarts.isDose("chem:Naloxone", "Naloxone"));
        assertTrue(MedDarts.isDose(Meds.id("Atropine"), "Atropine"));
        assertFalse(MedDarts.isDose("chem:Naloxone", "Antidote"));
        assertFalse(MedDarts.through(3, 0, 3), "the blow must beat the DT");
        assertTrue(MedDarts.through(3, 0, 2));
        assertTrue(MedDarts.through(1, 3, 3), "TODO 38: a dart gun's penetration +3 through an elephant's hide (DT 3) even on its weakest blow");
        assertFalse(MedDarts.through(6, 3, MedDarts.PLATE), "a plate stops every needle");
        assertEquals(Rules.Part.TORSO, MedDarts.aim(p -> 0), "bare everywhere: the easiest to hit");
        Map<Rules.Part, Integer> vest = Map.of(Rules.Part.TORSO, 4, Rules.Part.LEFT_ARM, 4, Rules.Part.RIGHT_ARM, 4, Rules.Part.LEFT_LEG, 1, Rules.Part.RIGHT_LEG, 1);
        assertEquals(Rules.Part.LEFT_LEG, MedDarts.aim(vest::get), "a vest and light trousers: the leg");
        assertEquals(2.0 / 3, MedDarts.odds(1, 3, 0, 1), 1e-9, "a blow of 1-3 alone beats DT 1 on a 2 or a 3");
        assertEquals(0.5, MedDarts.odds(1, 2, 0, 1), 1e-9, "the Blowgun's 1-2 only on a 2");
        // TODO 38 (RULED 11-29: the Tier II and IV dart guns, the damage up only for penetration): each tier further, a plate stops all
        Battle.Weapon blow = Battle.GEAR.get("Blowgun"), air = Battle.GEAR.get("Air dart rifle"), gun = Battle.GEAR.get("Dart gun"), smart = Battle.GEAR.get("Smart dart rifle");
        assertNotNull(air, "the Tier II dart gun");
        assertNotNull(smart, "the Tier IV dart gun");
        assertEquals("Darts", air.ammoKind);
        assertEquals("Darts", smart.ammoKind);
        assertEquals(0, blow.dartPen);
        assertEquals(0.5, MedDarts.odds(blow.minDmg, blow.maxDmg, blow.dartPen, 1), 1e-9, "the Blowgun: DT 1 half the time, as before");
        assertEquals(2.0 / 3, MedDarts.odds(air.minDmg, air.maxDmg, air.dartPen, 2), 1e-9, "the air dart rifle: leather (DT 2) two times in three");
        assertEquals(1.0, MedDarts.odds(gun.minDmg, gun.maxDmg, gun.dartPen, 3), 1e-9, "the Dart gun: an elephant's hide (DT 3) always");
        assertEquals(1.0, MedDarts.odds(smart.minDmg, smart.maxDmg, smart.dartPen, 3), 1e-9);
        assertTrue(smart.range > gun.range && gun.range > air.range && air.range > blow.range, "the reach grows by the tier");
        assertEquals(1, gun.minDmg, "the harm stays the dart's 1-3: only its penetration grew");
        assertEquals(3, gun.maxDmg);
        for (Battle.Weapon w : List.of(blow, air, gun, smart)) assertEquals(0, MedDarts.odds(w.minDmg, w.maxDmg, w.dartPen, MedDarts.PLATE), 1e-9, w.name + " at a plate");
    }

    private static String labelStarting(Ui.Page pg, String start) {
        for (String l : pg.labels()) if (l.startsWith(start)) return l;
        fail("no button \"" + start + "…\" in " + pg.labels());
        return null;
    }

    @Test
    void inAFightTheMedicHelpsByHandAndByDartAllByButtons() {
        PlayerMock a = player(0.5, 0.5, true), b = player(1.5, 0.5, false);
        a.getInventory().setItem(10, Items.make("gear:Stimpak", 2));
        a.getInventory().setItem(11, Items.make("chem:Naloxone", 1));
        a.getInventory().setItem(12, Items.made(Production.design("Darts", "Plain darts"), 3, 100));
        a.getInventory().setItem(13, Items.made(Production.design("Bows", "Blowgun"), 1, 100));
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("raiders:pond"), "fight", 2), true));
        Travel.sceneTerrain = "road";
        String start = Travel.battleMap(plugin, a, Arena.Mode.AMBUSH);
        assertTrue(start.startsWith("AMBUSH"), start);
        Battle.State s = plugin.battle.state(a);
        assertNotNull(plugin.battle.state(b), "the ally is in the fight");
        assertEquals(2, s.quick.get("stim"));
        assertEquals(3, Battle.plainDarts(s, Battle.GEAR.get("Blowgun")));
        Character me = plugin.character(a), him = plugin.character(b);
        Location at = a.getLocation().clone().add(0, 120, 0);   // clear air: the random map's cover never stands between them
        a.teleport(at);
        b.teleport(at.clone().add(1, 0, 0));
        him.hp = 10;
        him.bleeding = 1;
        s.ap = s.apAtAnchor = 20;
        Menus.fightActions(a);
        Ui.Page who = click("Help another (a medic's dose)");
        assertEquals("Help whom?", who.title());
        Ui.Page on = click(labelStarting(who, b.getName() + " · "));
        assertEquals("Help " + b.getName(), on.title());
        click("Stimpak by hand (2)");
        assertTrue(him.hp > 10 && him.bleeding == 0, "the Stimpak by hand: " + said(a));
        assertEquals(20 - MedDarts.HAND_AP, s.ap);
        assertEquals(1, s.quick.get("stim"));
        // by dart: the ally three blocks off, the breathing stopped; the blowgun in hand
        him.dose(chem("Codeine"), calm());
        him.dose(chem("Alcohol"), calm());
        assertTrue(him.breathingStage());
        b.teleport(at.clone().add(3, 0, 0));
        Battle.Weapon bg = null;
        for (int i = 0; i < 2 && bg == null; i++) { a.getInventory().setHeldItemSlot(i); bg = plugin.battle.dartWeapon(a); }
        assertNotNull(bg, "the blowgun in his hand");
        assertTrue(plugin.battle.dartChance(a, s, me, bg, b, plugin.battle.dartPart(plugin.battle.patient(a, s, b.getUniqueId()))) > 0, "in range and sight");
        assertNotNull(plugin.battle.patient(a, s, b.getUniqueId()));
        Menus.helpOn(a, b.getUniqueId());
        assertNull(page().button("Naloxone by hand (1)"), "three blocks: not by hand");
        plugin.battle.d100 = () -> 1;
        int ap = s.ap;
        click("Naloxone by dart (1)");
        assertFalse(him.breathingStage(), "the naloxone dart got in: " + said(a));
        assertEquals(ap - Battle.dartAp(me, bg), s.ap, "a plain dart filled and loaded, the shot");
        assertEquals(1, s.used.get(MedDarts.PLAIN));
        assertEquals(1, s.used.get("item:chem:Naloxone"));
        assertEquals(0, plugin.battle.doses(a, s, "Naloxone"));
        // an enemy the double dose left not breathing: naloxone takes him alive, by hand; a miss by dart loses the dose
        UUID[] ids = s.fight.targets.keySet().toArray(new UUID[0]);
        assertTrue(ids.length >= 2, "two raiders");
        Battle.Target t1 = s.fight.targets.get(ids[0]), t2 = s.fight.targets.get(ids[1]);
        for (Battle.Target t : new Battle.Target[]{t1, t2}) { t.asleep = true; t.out = true; t.breathStopAt = s.fight.round + Battle.BREATH_ROUNDS; }
        a.getInventory().setItem(20, Items.make("chem:Naloxone", 2));
        server.getEntity(ids[0]).teleport(at.clone().add(20, 0, 0));
        a.teleport(at.clone().add(21, 0, 0));
        Menus.helpPick(a);
        Ui.Page who2 = page();
        Ui.Page on1 = click(labelStarting(who2, t1.name + " · "));
        assertNotNull(on1.button("Naloxone by hand (2)"), on1.labels().toString());
        assertNull(on1.button("Stimpak by hand (1)"), "an enemy takes only naloxone");
        click("Naloxone by hand (2)");
        assertEquals(-1, t1.breathStopAt, "he breathes again and sleeps on");
        assertNull(plugin.battle.patient(a, s, ids[0]), "no longer to help");
        plugin.battle.d100 = () -> 100;   // a roll of 100 always misses
        int used = s.used.get("item:chem:Naloxone");
        server.getEntity(ids[1]).teleport(at.clone().add(40, 0, 0));
        a.teleport(at.clone().add(43, 0, 0));
        String miss = plugin.battle.helpDart(a, s, me, plugin.battle.patient(a, s, ids[1]), "Naloxone");
        assertTrue(miss.contains("MISSED"), miss);
        assertTrue(t2.breathStopAt >= 0, "still not breathing");
        assertEquals(used + 1, s.used.get("item:chem:Naloxone"), "the dose is lost");
        plugin.battle.stop(a);
        assertEquals(1, Items.carried(a).getOrDefault("gear:Stimpak", 0), "one Stimpak used");
        int darts = 0;
        for (Map.Entry<String, Integer> e : Items.carried(a).entrySet()) {
            Production.Design d = Items.made(e.getKey());
            if (d != null && d.key().equals(MedDarts.PLAIN)) darts += e.getValue();
        }
        assertEquals(1, darts, "two plain darts filled and shot");
    }
}
