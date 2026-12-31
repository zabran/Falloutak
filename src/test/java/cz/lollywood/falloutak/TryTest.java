package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** TODO 61 and 62 (RULED 11-29): *"for most player actions, players should have chance to try if they need to"*; the talk *"should be check with difficulty. Roll just under that."* ({@link Try}, {@link Talks#check}). */
class TryTest extends MockGame {
    /** Dice that show these d100 one after another, over and over. */
    static Random at(int... d100) {
        return new Random(1) {
            int i;
            @Override public int nextInt(int bound) { return Math.min(bound - 1, d100[i++ % d100.length] - 1); }
        };
    }

    private Character pc(PlayerMock p, String skill, int to) {
        Character c = plugin.character(p);
        int i = Rules.skillIndex(skill);
        c.points[i] += (int) Math.round(to - c.skill(skill));
        while (Math.round(c.skill(skill)) > to) c.points[i]--;
        while (Math.round(c.skill(skill)) < to) c.points[i]++;
        return c;
    }

    @Test
    void sureAtTheNeedARollBelowItAndTheFurtherUnderItTheWorse() {
        Random never = new Random() { @Override public int nextInt(int b) { throw new AssertionError("a roll at the need"); } };
        assertTrue(Try.at(null, 40, 40, never).ok());
        assertEquals("sure, no roll", Try.odds(40, 40));
        assertEquals("a roll at 50 %", Try.odds(20, 40));
        assertTrue(Try.at(null, 20, 40, at(50)).ok(), "50 of 50 %");
        Try.Roll r = Try.at(null, 20, 40, at(51, 70));
        assertFalse(r.ok());
        assertFalse(r.fumble(), "1-70 only fails");
        assertTrue(Try.at(null, 20, 40, at(51, 71)).fumble());
        assertEquals(" (Medicine 20 of 40: a roll at 50 %, rolled 51)", r.text("Medicine"));
        assertEquals(" (Medicine 60 of 40)", Try.at(null, 60, 40, never).text("Medicine"));
        assertEquals("a roll at 0 %", Try.odds(0, 40));
        int ok = 0, fumbles = 0, n = 20000;
        Random real = new Random(7);
        for (int i = 0; i < n; i++) { Try.Roll x = Try.at(null, 30, 100, real); if (x.ok()) ok++; else if (x.fumble()) fumbles++; }
        assertEquals(0.30, ok / (double) n, 0.02);
        assertEquals(0.60 * 0.70, fumbles / (double) (n - ok), 0.02, "70 % under the need: 42 of a hundred failures go wrong");
        assertEquals(30, Try.at(null, 20, 40, at(100)).harm(30), 1e-9, "at half the need");
        assertEquals(6, Try.at(null, 36, 40, at(100)).harm(30), 1e-9, "just under it");
        assertEquals(60, Try.at(null, 0, 40, at(100)).harm(30), 1e-9, "knowing nothing");
        assertEquals(1, Try.at(null, 39, 40, at(100)).steps(1), "never nothing at all");
        Feats.dice = () -> 1;   // Lucky Break
        try { assertTrue(Try.at(Character.sample("Lucky"), 20, 40, at(99)).ok(), "his luck saves a failed roll"); } finally { Feats.dice = Feats.SILENT; }
    }

    @Test
    void aFailedTryWaitsByItsOwnClock() {
        Character c = Character.sample("X");
        assertEquals("", Try.again(c, "sew"));
        Try.wait(c, "sew", 0.25);
        assertEquals("! it was just tried: again in 15 minutes", Try.again(c, "sew"));
        assertEquals("", Try.again(c, "tend"), "each thing its own");
        c.clock += 1;
        assertEquals("", Try.again(c, "sew"));
        Try.wait(c, "leave", 24 * 7);
        assertEquals("! it was just tried: again in 7 days", Try.again(c, "leave"));
        assertEquals(1, c.tries.size(), "what is over is forgotten");
    }

    @Test
    void theMedicsHandBelowItsNeed() {
        PlayerMock p = player();
        Character me = pc(p, "Medicine", 10), t = Character.sample("Hurt");
        t.brokenLegs = 1;
        double pain = t.survival.getOrDefault(Rules.Stat.PAIN, 0.0);
        assertTrue(Meds.splint(10, t, at(51, 71)).contains("Pain +30"), "a fumble moves the bone");
        assertEquals(Math.min(100, pain + 30), t.survival.get(Rules.Stat.PAIN));
        assertEquals(0, t.splints.size());
        assertTrue(Meds.splint(10, t, at(50)).startsWith("the broken leg splinted"), "half the need, half the chance");
        assertTrue(Meds.splint(10, t, PoisonTest.fail()).startsWith("! every broken leg"), "nothing to splint: no roll");
        t.bleeding = 2;
        assertTrue(Meds.traumaPack(20, t, at(50)).startsWith("the Trauma pack (10 minutes)"));
        assertEquals(0, t.bleeding);
        // the dressing: spoiled, or the wound bleeds again
        t.hp = 1;
        Items.give(p, "chem:Bandage", 3);
        if (Meds.dressing(p) == null) return;   // no such dressing in this data: the rest is DressingTest's
        Try.dice = at(51, 71);
        String r = Menus.firstAid(p, me, t, "his");
        assertTrue(r.startsWith("! his dressing") && r.contains("bleeds again"), r);
        assertEquals(1, t.bleeding);
        assertTrue(Menus.firstAid(p, me, t, "his").contains("bleeding stops"), "first aid itself needs no skill");
    }

    @Test
    void poisonAndNeedles() {
        Character c = Character.sample("Bitten");
        c.venom = 40;
        c.survival.put(Rules.Stat.POISON, 40.0);
        double blood = c.max(Rules.Stat.BLOOD);
        c.survival.put(Rules.Stat.BLOOD, blood);
        String r = Poison.treat(c, "antivenom-iv", null, 0, 20, false, at(51, 71));
        assertTrue(r.contains("as in a muscle") && r.contains("the vein torn"), r);
        assertEquals(40, c.venom, "not at once");
        assertTrue(Poison.on(c, Poison.MUSCLE));
        assertEquals(0.95 * blood, c.survival.get(Rules.Stat.BLOOD), 1e-9);
        assertTrue(Poison.treat(c, "tend", null, 10, 0, false, at(50)).startsWith("tended"), "half the need, half the chance");
        assertTrue(Poison.treat(c, "breathing", null, 0, 15, false, at(51, 71)).contains("a rib cracks"));
        assertTrue(Poison.treat(c, "breathing", null, 0, 100, false, PoisonTest.fail()).contains("again in 1 minute"));
        c.clock += 1.0 / 60;
        assertTrue(Poison.treat(c, "breathing", null, 0, 100, false, PoisonTest.fail()).startsWith("breathing kept up"));
    }

    @Test
    void aBodysPartsBeyondTheKnifeAreARollEach() {
        List<Flesh.Piece> got = new ArrayList<>();
        List<String> lost = new ArrayList<>();
        Harvest.take(Harvest.Carcass.man("raider", true), k -> 1, null, false, 1, got, lost);
        assertTrue(lost.stream().anyMatch(x -> x.contains("a roll at")), "looked at: the odds. " + lost);
        int before = got.size();
        got.clear(); lost.clear();
        Try.dice = at(1);
        Harvest.take(Harvest.Carcass.man("raider", true), k -> 5, null, false, 1, got, lost, Character.sample("Cutter"));
        assertEquals(List.of(), lost, "every roll a 1");
        assertTrue(got.size() > before);
        got.clear();
        Try.dice = at(100, 1);
        Harvest.take(Harvest.Carcass.man("raider", true), k -> 5, null, false, 1, got, lost, Character.sample("Cutter"));
        assertTrue(lost.size() >= 3 && lost.get(0).contains("rolled 100"), String.valueOf(lost));
    }

    /** 62 on the 255th's scale: *"25 is trivial check, 50 in normal, 75 is expert, 100 is human maximum"*. */
    @Test
    void aTalkHasItsDifficulty() {
        PlayerMock p = player();
        Character c = pc(p, "Rhetorics", 40);
        assertEquals("Rhetorics 40 against 50: a roll at 80 %", Talks.odds(c, Talks.ASK, 0), "a word for word's sake");
        assertEquals("Rhetorics 40 against 75: a roll at 53 %", Talks.odds(c, Talks.COSTLY, 0), "a toll let go, a fight called off");
        assertEquals("Rhetorics 40 against 65: a roll at 62 %", Talks.odds(c, Talks.COSTLY, 10), "a bribe eases it");
        assertTrue(Talks.check(c, Talks.ASK, 0, at(80)).ok());
        Talks.Check k = Talks.check(c, Talks.ASK, 0, at(81));
        assertFalse(k.ok());
        assertEquals("Rhetorics 40 against 50: a roll at 80 %, rolled 81: failure", k.text());
        assertEquals(75, Talks.check(c, Talks.COSTLY, 0, at(1)).xp(), "a passed check pays its difficulty");
        c = pc(p, "Rhetorics", 75);
        k = Talks.check(c, Talks.COSTLY, 0, new Random() { @Override public int nextInt(int b) { throw new AssertionError("no roll at the need"); } });
        assertTrue(k.ok() && k.text().endsWith("sure: success"), k.text());
        assertEquals(5, Talks.need(Talks.ASK, 300), "never for nothing");
    }

    @Test
    void whoIsOnlyGlimpsedMayBeSurprisedOrTheyActFirst() {
        PlayerMock p = player();
        Character c = pc(p, "Survival", 40);
        Travel.use(WorldMapTest.fixture());
        Travel.here("Roadside");
        try {
            Travel.scene.clear();
            Travel.Met m = new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("raiders:pond"), "fight", 3), false, true);
            m.difficulty = 80;
            Travel.scene.add(m);
            assertTrue(Travel.glimpsedOnly());
            double hand = Travel.scouting(List.of(c));
            assertEquals(Math.min(100, 100 * hand / 80), Travel.jumpChance(hand), 1e-9);
            Travel.menu(plugin, p);
            assertNotNull(page().button("Get the jump on them (" + Math.round(Travel.jumpChance(hand)) + " %)"), page().labels().toString());
            assertTrue(Travel.jump(plugin, p, at(1)).startsWith("You are round them"));
            assertTrue(Travel.allSeen(), "now they may be talked to or ambushed");
            Travel.Met n = new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("raiders:pond"), "fight", 3), false, true);
            n.difficulty = 80;
            Travel.scene.clear();
            Travel.scene.add(n);
            assertTrue(Travel.jump(plugin, p, at(100, 1)).startsWith("! A twig"));
            assertTrue(Travel.ambushed(), "they act first");
            assertTrue(Travel.goRound(plugin, p).startsWith("!"), "and cannot be gone round any more");
        } finally { Travel.scene.clear(); Travel.map = null; }
    }
}
