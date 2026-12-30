package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.function.IntSupplier;

import static org.junit.jupiter.api.Assertions.*;

/** The older games' achievements at work ({@link Laurels}): RULED 11-12 (each game says what they do in its system), the 163rd (his and Spoke's accepted). */
class LaurelsTest extends MockGame {
    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); Achievements.sessions = new Achievements.Sessions(); Achievements.sessions.count = 7; }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); Travel.season = 1; Achievements.sessions = new Achievements.Sessions(); Talks.dice = null; }

    private static Character of(String holder) { Character c = Character.sample("He"); c.person = holder; c.effects.clear(); Achievements.sync(c); return c; }

    private static Achievements.Fx fx(Character c, String id) { Achievements.Fx f = Achievements.find(c, id); assertNotNull(f, id); return f; }

    private static IntSupplier dice(int... r) { int[] k = {0}; return () -> r[Math.min(k[0]++, r.length - 1)]; }

    private Battle.State fight(PlayerMock p, int raiders) {
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("raiders:pond"), "fight", raiders), true));
        Travel.sceneTerrain = "field";
        String r = Travel.battleMap(plugin, p, Arena.Mode.AMBUSH);
        assertFalse(r.startsWith("!"), r);
        Battle.State s = plugin.battle.state(p);
        s.ap = s.apAtAnchor = 40;
        s.enemyTurn = false;
        Location at = p.getLocation();
        for (int x = -14; x <= 14; x++) for (int z = -14; z <= 14; z++) {
            world.getBlockAt(at.getBlockX() + x, at.getBlockY() - 1, at.getBlockZ() + z).setType(Material.STONE);
            for (int k = 0; k < 5; k++) world.getBlockAt(at.getBlockX() + x, at.getBlockY() + k, at.getBlockZ() + z).setType(Material.AIR);
        }
        for (UUID u : s.fight.dummies) server.getEntity(u).teleport(at.clone().add(60, 0, 60));
        return s;
    }

    @Test
    void everyAcceptedOneOfHisAndSpokesHasItsEffectHere() {
        for (String h : List.of("mark", "spokesman", "arag")) for (Achievements.Fx f : Achievements.BY.get(h)) {
            assertTrue(f.text().length() > 10, f.id());
            assertTrue(List.of("", "session", "game").contains(f.limit()), f.id());
        }
        Character m = of("mark"), s = of("spokesman");
        for (String id : List.of("not-even-once", "five-centimetres", "trap-works", "chronicler", "behind-the-tree", "et-tu-brute", "trust-no-one", "forever-alone", "elfske-narodni-obrozeni",
                "konec-dobry-vsechno-dobre", "hori-les-uz-zase")) assertEquals("A", fx(m, id).use(), id);
        for (String id : List.of("praise-the-sun", "hopebringer", "ez", "give-it-5-minutes", "join-the-dark-side", "if-you-cant-beat-them-join-them", "dead-evidence", "explosive-retreat"))
            assertEquals("A", fx(s, id).use(), id);
        assertTrue(fx(m, "because-i-can").isSwitch() && fx(s, "because-i-can").isSwitch());
    }

    @Test
    void theNumbersOnHimAndNotEvenOnceUntilTheFirstDeath() {
        Character s = of("spokesman"), m = of("mark"), n = of("");
        assertEquals(n.hpMax() + 2, s.hpMax());
        assertEquals(n.armourAc() + 10, m.armourAc());
        assertEquals(10, m.other("poison_res"), 1e-9);
        assertEquals(5, Standing.own(s, "raiders:pond", false), "his name with the underworld");
        assertEquals(5, Standing.own(s, "traders", true));
        int k = m.effects.size();
        Achievements.sync(m);
        assertEquals(k, m.effects.size(), "once each");
        m.dead = true;
        Laurels.died(m);
        assertEquals(n.armourAc(), m.armourAc(), "once is enough");
        m.person = "";
        Achievements.sync(m);
        assertEquals(0, m.other("poison_res"), 1e-9, "none he no longer holds");
    }

    @Test
    void theNextRollIsTheBestTheAverageAFatePointOrRolledAgain() {
        Character m = of("mark"), s = of("spokesman");
        StringBuilder log = new StringBuilder();
        assertFalse(Laurels.roll(m, 40, 5, 0, 5, 0, false, dice(90, 90), log).hit());
        assertEquals("", log.toString());
        // The Calculator: 50, once a session
        assertTrue(Achievements.use(player(), m, fx(m, "the-calculator")).contains("50"));
        assertTrue(Laurels.roll(m, 50, 5, 0, 5, 0, false, dice(90, 90), log).hit(), "50 against 50");
        assertTrue(Achievements.use(player(), m, fx(m, "the-calculator")).startsWith("! used this session"));
        Achievements.sessions.count++;
        assertFalse(Achievements.use(player(), m, fx(m, "the-calculator")).startsWith("!"));
        assertFalse(Laurels.roll(m, 49, 5, 0, 5, 0, false, dice(1, 1), log).hit());
        // a fate point: +10, a point a level
        m.level = 3;
        assertEquals(3, Laurels.fate(m));
        assertFalse(Laurels.points(m, 1, Laurels.FATE).startsWith("!"));
        assertTrue(Laurels.points(m, 1, Laurels.FATE).startsWith("! first"), "one at a time");
        assertEquals(2, Laurels.fate(m));
        assertTrue(Laurels.roll(m, 40, 5, 0, 5, 0, false, dice(50, 90), log).hit(), "50 against 40 + 10");
        assertFalse(Laurels.roll(m, 40, 5, 0, 5, 0, false, dice(50, 90), log).hit(), "spent");
        // two: a critical failure again, not a plain miss
        assertFalse(Laurels.points(m, 2, Laurels.RECRIT).startsWith("!"));
        assertTrue(Laurels.points(m, 1, Laurels.FATE).startsWith("! 0 fate points"));
        assertFalse(Laurels.roll(m, 40, 5, 0, 5, 0, false, dice(90, 90), log).hit(), "a plain miss stays");
        assertEquals(Laurels.RECRIT, m.nextRoll);
        assertTrue(Laurels.roll(m, 40, 5, 0, 5, 0, false, dice(99, 1, 10, 10, 90), log).hit(), "the critical failure is rolled again: " + log);
        assertEquals("", m.nextRoll);
        // a soul: the next miss again, for half his HP
        int hp = s.hpMax();
        s.hp = hp;
        assertFalse(Laurels.sell(s, () -> { s.nextRoll = Laurels.AGAIN; return "x"; }).startsWith("!"));
        assertEquals(hp - hp / 2, s.hpMax());
        assertEquals(s.hpMax(), s.hp);
        assertTrue(Laurels.sell(s, () -> "x").startsWith("!"), "pledged already");
        assertTrue(Laurels.roll(s, 40, 5, 0, 5, 0, false, dice(90, 90, 10, 90), log).hit());
    }

    @Test
    void tooMuchPrepIsHalfAnHourThenTheBestThereIs() {
        Character m = of("mark");
        assertFalse(Achievements.use(player(), m, fx(m, "too-much-prep")).startsWith("!"));
        assertTrue(Achievements.use(player(), m, fx(m, "too-much-prep")).startsWith("! you are planning"));
        assertTrue(Laurels.state(m, fx(m, "too-much-prep")).startsWith("in "));
        assertFalse(Laurels.roll(m, 40, 5, 0, 5, 0, false, dice(90, 90), new StringBuilder()).hit(), "too soon");
        m.planningSince = System.currentTimeMillis() - 31 * 60_000L;
        assertEquals("READY", Laurels.state(m, fx(m, "too-much-prep")));
        Combat.Roll r = Laurels.roll(m, 5, 5, 0, 5, 0, false, dice(90, 90), new StringBuilder());
        assertTrue(r.hit() && r.crit(), "a 1 and a critical");
        assertTrue(r.degree() >= 5, "the best there is: " + r.degree());
        assertEquals(0, m.planningSince);
        // a talk takes it too
        m.planningSince = 1;
        Talks.Check k = Talks.check(m, Talks.ASK, 0, new Random(1));
        assertTrue(k.ok() && k.roll() == 1);
        m.nextRoll = Laurels.FATE;
        int plain = Talks.check(of("mark"), Talks.ASK, 0, new Random(1)).chance();
        assertEquals(Math.min(100, plain * 50 / 40.0), Talks.check(m, Talks.ASK, 0, new Random(1)).chance(), 1.2, "ten off its difficulty");
    }

    @Test
    void inTheFightHisTermsHisThrowsAndHisCover() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        c.effects.clear();
        c.person = "spokesman";
        Battle.State s = fight(p, 1);
        assertTrue(Laurels.opener(s.fight), "an ambush, the first round");
        Map<String, Integer> x = new LinkedHashMap<>();
        Laurels.toHit(p, s, c, x);
        assertEquals(Map.of("Give It 5 Minutes", 10), x);
        s.fight.round = 2;
        x.clear();
        Laurels.toHit(p, s, c, x);
        assertTrue(x.isEmpty());
        for (int k = 0; k < 40; k++) { int d = Laurels.thrown(c, true, new Random(k)); assertTrue(d >= 1 && d <= 6); }
        assertEquals(0, Laurels.thrown(c, false, new Random(1)));
        assertEquals(2, Laurels.retreat(c, Data.TRAPS.get("Fused mine")));
        assertEquals(0, Laurels.retreat(c, Data.TRAPS.get("Snare")));
        c.person = "mark";
        Laurels.toHit(p, s, c, x);
        assertEquals(Map.of("Forever Alone", 5), x);
        assertEquals(40, Laurels.fire(c, true, 20));
        assertEquals(20, Laurels.fire(c, false, 20));
        // behind the tree: a block at his feet toward the shooter
        Location eye = p.getEyeLocation().clone().add(0, 0, 8);
        assertFalse(Laurels.covered(p, c, eye));
        world.getBlockAt(p.getLocation().getBlockX(), p.getLocation().getBlockY(), p.getLocation().getBlockZ() + 1).setType(Material.OAK_LOG);
        assertTrue(Laurels.covered(p, c, eye));
        assertFalse(Laurels.covered(p, c, p.getEyeLocation().clone().add(0, 0, -8)), "from the other side");
        StringBuilder log = new StringBuilder();
        assertEquals(0, Laurels.shielded(p, c, eye, 3, log));
        assertTrue(log.toString().contains("plain hit"));
        // Mad Morik: +10, no cover; Quiet Morik switches him off and attacks nobody
        Achievements.switchOn(c, fx(c, Laurels.MAD), null);
        assertEquals(10, Laurels.edge(c));
        assertFalse(Laurels.covered(p, c, eye));
        assertEquals("", Laurels.refuses(c));
        Achievements.switchOn(c, fx(c, Laurels.STILL), null);
        assertFalse(Laurels.on(c, Laurels.MAD));
        assertEquals(0, Laurels.edge(c));
        int ap = s.ap;
        server.getPluginManager().callEvent(new PlayerInteractEvent(p, Action.LEFT_CLICK_AIR, p.getInventory().getItemInMainHand(), null, BlockFace.SELF, EquipmentSlot.HAND));
        assertEquals(ap, s.ap, "he does not attack");
    }

    @Test
    void aThrowThatMissedFindsTheNearestAlly() {
        PlayerMock p = player(), q = player(3.5, 0.5, false);
        Character c = plugin.character(p);
        c.person = "spokesman";
        Battle.State s = fight(p, 1);
        UUID u = s.fight.dummies.get(0);
        server.getEntity(u).teleport(p.getLocation().clone().add(0, 0, 8));
        q.teleport(p.getLocation().clone().add(2, 0, 5));
        if (!s.fight.players.contains(q.getUniqueId())) s.fight.players.add(q.getUniqueId());
        var at = (org.bukkit.entity.LivingEntity) server.getEntity(u);
        assertEquals(q, Laurels.strays(p, s, c, true, at, 20));
        assertNull(Laurels.strays(p, s, c, false, at, 20), "a gun's miss flies on as before");
        assertNull(Laurels.strays(p, s, c, true, at, 3), "out of his reach");
        c.person = "";
        assertNull(Laurels.strays(p, s, c, true, at, 20));
    }

    @Test
    void aJavelinThrownForRealMissesItsManAndHitsTheFriend() {
        PlayerMock p = player(), q = player(2.5, 0.5, false);
        Character c = plugin.character(p), o = plugin.character(q);
        c.person = "spokesman";
        Production.Design d = Production.DESIGNS.values().stream().filter(x -> x.name.equals("Javelin")).findFirst().orElseThrow();
        p.getInventory().addItem(Items.made(d, 3, 100));
        Battle.State s = fight(p, 1);
        assertTrue(plugin.battle.inBattle(q), "the friend is in it");
        Location l = p.getLocation();
        l.setYaw(0);
        l.setPitch(0);
        p.teleport(l);
        UUID u = s.fight.dummies.get(0);
        server.getEntity(u).teleport(p.getLocation().clone().add(0, 0, 4));
        q.teleport(p.getLocation().clone().add(2, 0, 5));
        int slot = -1;
        for (int i = 0; i < 9; i++) { p.getInventory().setHeldItemSlot(i); Battle.Weapon w = plugin.battle.heldWeapon(p); if (w != null && w.name.equals("Javelin")) slot = i; }
        assertTrue(slot >= 0, "the javelin in his belt");
        p.getInventory().setHeldItemSlot(slot);
        s.lastLeft = s.lastRight = 0;
        plugin.battle.d100 = () -> 99;
        int hp = o.hp;
        said(p);
        server.getPluginManager().callEvent(new PlayerInteractEvent(p, Action.LEFT_CLICK_AIR, p.getInventory().getItemInMainHand(), null, BlockFace.SELF, EquipmentSlot.HAND));
        String log = said(p);
        assertTrue(log.contains("goes astray"), log);
        assertTrue(o.hp < hp, "he hit his friend: " + hp + " → " + o.hp + " " + log);
    }

    @Test
    void theRefillOfASoldSoulIsForHisTurnOnly() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        assertTrue(plugin.battle.refill(p).startsWith("!"), "no fight");
        Battle.State s = fight(p, 1);
        s.fight.turn.add(p.getUniqueId());
        s.ap = 1;
        s.apAtAnchor = 1;
        assertTrue(plugin.battle.refill(p).startsWith("your AP"));
        assertEquals(c.apMax(), s.ap);
        assertTrue(plugin.battle.refill(p).startsWith("! your AP are full"));
    }

    @Test
    void talksRecruitsQuestsAndTheEmptyTrap() {
        Character m = of("mark"), s = of("spokesman"), n = of("");
        assertEquals(-10, Laurels.talk(m, "raiders:pond"));
        assertEquals(10, Laurels.talk(s, "creature:wolves"));
        assertEquals(0, Laurels.talk(s, "raiders:pond"));
        assertEquals(-10, Laurels.recruit(m));
        assertEquals(15, Achievements.recruitBonus(s), "Twelve Villages and the beaten ones");
        assertEquals(10, Laurels.quest(m, 6));
        assertEquals(0, Laurels.quest(m, 7), "begun today");
        assertEquals(0, Laurels.quest(n, 6));
        assertFalse(Laurels.boot(m, "hunt", true, new Random(1)).isEmpty());
        assertEquals("", Laurels.boot(m, "hunt", false, new Random(1)));
        assertEquals("", Laurels.boot(m, "gather", true, new Random(1)));
        assertEquals("", Laurels.boot(n, "hunt", true, new Random(1)));
        assertEquals(60, new Captives.Watch(1, 2, 50, 20).harder(10).survival(), 1e-9);
        PlayerMock p = player();
        Character c = plugin.character(p);
        c.person = "spokesman";
        c.outside = false;
        assertEquals(10, Laurels.guard(plugin));
        c.outside = true;
        assertEquals(0, Laurels.guard(plugin));
        assertTrue(Laurels.twice(s) && !Laurels.twice(m));
    }

    @Test
    void researchDoubleUpToTheAverageAndTheQuietOne() {
        Character m = of("mark"), other = of(""), third = of("");
        Production.Recipe job = null, craft = null, apart = null;
        for (Production.Recipe r : Research.JOBS.values()) { Research.Card k = Research.cardOf(r); if (k != null && k.lines.stream().noneMatch(Laurels.GREEN::contains)) job = r; }
        for (Production.Recipe r : Production.RECIPES.values()) if (!Research.isJob(r)) { if (r.inputs.stream().anyMatch(i -> i.type.equals("Salvage") && !i.tool)) apart = apart == null ? r : apart; else if (craft == null) craft = r; }
        assertNotNull(job);
        final String sk = job.skill;
        Production.Worker a = new Production.Worker("pc:a", "a", m), b = new Production.Worker("g#1", "b", other), c = new Production.Worker("g#2", "c", third);
        double own = a.skill(sk);
        other.add(new Character.Effect("x", "test", "x", true, new int[7], new LinkedHashMap<>(Map.of("skill:" + sk, 2 * own + 10)), 0, null, 100));
        assertEquals(own, Laurels.work(a, job, List.of(a, b)), 1e-6, "twice as fast");
        assertEquals(0, Laurels.work(a, job, List.of(a)), 1e-9, "alone there is no average");
        Achievements.switchOn(m, fx(m, Laurels.STILL), null);
        assertEquals(10, Laurels.work(a, craft, List.of(a)), 1e-9);
        assertEquals(10 + Capers.BEFORE, Laurels.work(a, apart, List.of(a)), 1e-9, "Planet Dirt (the 237th): what is left of the old world taken apart");
        assertEquals(0, Laurels.work(new Production.Worker("g#1", "b", m), craft, List.of()), 1e-9, "the sheet of a player's character only");
        assertEquals(0, Laurels.work(a, job, List.of(a, c)), Math.max(own, 1), "no more than the average");
        assertEquals(10, Laurels.work(new Production.Worker("pc:g", "g", of("arag")), job, List.of()), 1e-9, "Šuplík plný prototypů");
    }

    @Test
    void theChroniclersTenthAndTheFrozenXp() {
        Character m = of("mark");
        m.gainXp(200);
        assertEquals(200L, m.sessionXp.get(7));
        Achievements.sessions.count = 8;
        long before = m.xp;
        assertTrue(Laurels.chronicle(m, 7).contains("+20 XP"));
        assertEquals(before + 20, m.xp);
        assertTrue(m.sessionXp.isEmpty(), "the reward is no session's XP: " + m.sessionXp);
        assertTrue(Laurels.chronicle(m, 7).startsWith("!"), "once");
        assertFalse(Achievements.use(player(), m, fx(m, "power-creep")).startsWith("!"));
        assertTrue(m.gainXp(50).contains("frozen"));
        assertEquals(before + 20, m.xp);
        Achievements.sessions.count = 11;
        m.gainXp(50);
        assertEquals(before + 70, m.xp, "three sessions later");
    }

    @Test
    void anEffectUpsideDownAndADeathSurvived() {
        Character m = of("mark"), s = of("spokesman");
        int st = m.attrs(false)[Rules.S];
        m.effects.add(new Character.Effect("Hangover", "chem", "hang", false, new int[]{-2, 0, 0, 0, 0, 0, 0}, new LinkedHashMap<>(Map.of("skill:Guns", -10.0)), 5, null, 100));
        assertEquals(1, Laurels.passing(m).size());
        assertFalse(Laurels.flip(m, Laurels.passing(m).get(0)).startsWith("!"));
        assertEquals(st + 2, m.attrs(false)[Rules.S]);
        assertEquals(10, m.other("skill:Guns"), 1e-9);
        assertTrue(Laurels.survives(s, Rules.E).startsWith("!"));
        int e = s.attrs(false)[Rules.E];
        s.dead = true;
        Laurels.survives(s, Rules.E);
        s.dead = true;
        Laurels.survives(s, Rules.E);
        assertEquals(e - 2, s.attrs(false)[Rules.E], "the penalties stack");
        assertFalse(s.dead);
    }

    @Test
    void thePagesButtonsAndTheOnceAGameUse() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        c.person = "mark";
        c.level = 2;
        List<String> l = names(Achievements.buttons(p, c, () -> { }));
        assertTrue(l.stream().anyMatch(x -> x.startsWith("Fate Point: +10")) && !l.contains("Use: EvGen") && l.stream().anyMatch(x -> x.contains("Mad Morik")), l.toString());
        assertEquals("GM", fx(c, "evgen").use(), "the GM's own (the 236th)");
        assertFalse(Achievements.use(p, c, fx(c, "upside-down-society")).startsWith("!"));
        Achievements.sessions.count = 40;
        assertTrue(Achievements.use(p, c, fx(c, "upside-down-society")).startsWith("! used this game"));
        c.person = "spokesman";
        c.dead = true;
        l = names(Achievements.buttons(p, c, () -> { }));
        assertEquals(7, l.stream().filter(x -> x.startsWith("GM: he survives")).count(), l.toString());
        assertTrue(l.stream().anyMatch(x -> x.startsWith("Sell your soul")));
    }

    private static List<String> names(List<Ui.Btn> b) { List<String> l = new ArrayList<>(); for (Ui.Btn x : b) l.add(x.label()); return l; }

    // ------------------------------------------------------------------ Arag's (accepted 12-28; the 235th)
    @Test
    void tiredAndDrunkHeIsBetterAndHisKillsCountForEver() {
        Character a = of("arag"), n = of("");
        a.survival.put(Rules.Stat.SLEEP, a.max(Rules.Stat.SLEEP));
        double guns = a.skill("Guns"), rh = a.skill("Rhetorics"), occ = a.skill("Occultism");
        a.survival.put(Rules.Stat.SLEEP, 1.0);
        n.survival.put(Rules.Stat.SLEEP, 1.0);
        assertNotNull(a.stageNow(Rules.Stat.SLEEP));
        assertEquals(10, Laurels.skill(a, "Guns"));
        assertEquals(0, Laurels.skill(n, "Guns"));
        assertEquals(0, Laurels.skill(a, "Occultism"), "never the hidden one");
        a.survival.put(Rules.Stat.SLEEP, a.max(Rules.Stat.SLEEP));
        assertEquals(guns, a.skill("Guns"), 1e-9);
        assertEquals(occ, a.skill("Occultism"), 1e-9);
        a.doses.computeIfAbsent("Mead", k -> new ArrayList<>()).add(a.now());
        assertEquals(rh + 10, a.skill("Rhetorics"), 1e-9);
        assertEquals(guns, a.skill("Guns"), 1e-9);

        assertEquals(1, Laurels.mega(a), 1e-9);
        Laurels.killed(a, 99);
        assertEquals(1, Laurels.mega(a), 1e-9);
        Laurels.killed(a, 151);
        assertEquals(1.02, Laurels.mega(a), 1e-9);
        assertEquals(1.02, Laurels.mega(of("arag")), 1e-9, "his next character too");
        assertEquals(1.02 * Battle.perkDamage(n, Battle.GEAR.values().iterator().next(), null), Battle.perkDamage(a, Battle.GEAR.values().iterator().next(), null), 1e-9);
        Laurels.killed(n, 500);
        assertEquals(1, Laurels.mega(n), 1e-9);
        Laurels.killed(a, 10_000_000);
        assertEquals(6678, Laurels.megaPercent(a), "his own number is the cap");
        assertTrue(Laurels.state(a, fx(a, "megakills")).endsWith("+6678 %"));
    }

    @Test
    void whomHeLaysLowIsCountedInTheFight() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        c.person = "arag";
        Battle.State s = fight(p, 3);
        int before = Feats.down(s);
        assertEquals("", Feats.after(s, c, before, true));
        assertEquals(0, Laurels.kills(c));
        s.targets.values().stream().filter(t -> !t.ally).limit(2).forEach(t -> t.dead = true);
        Feats.after(s, c, before, true);
        assertEquals(2, Laurels.kills(c));
    }

    @Test
    void theUniversityStandsInTheFirstRoundOfAGreatBattle() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        c.person = "arag";
        Battle.State s = fight(p, 11);
        s.fight.round = 1;
        assertTrue(Laurels.great(s.fight));
        assertEquals(10, Laurels.university(c, s));
        assertEquals(Rules.STANCE_AC[s.stance()] + 10, Laurels.stanceAc(c, s));
        s.fight.round = 2;
        assertEquals(0, Laurels.university(c, s));
        s.fight.round = 1;
        assertEquals(0, Laurels.university(of("mark"), s));
        s.fight.great = null;
        int k = 0;
        for (Battle.Target t : s.fight.targets.values()) if (!t.ally && k++ > 0) t.dead = true;
        assertEquals(Battle.killXp(s.fight.targets.values().stream().filter(t -> !t.ally && !t.dead).findFirst().orElseThrow()) / Rules.KILL_XP >= Crews.harm(c, null), Laurels.great(s.fight), "one left: great only when he is worth the party");
        s.fight.great = null;
        for (Battle.Target t : s.fight.targets.values()) if (!t.dead) t.hpMax = 100_000;
        assertTrue(Laurels.great(s.fight), "a boss");
    }

    @Test
    void buildingInventingJoiningMarchingAndLooting() {
        Character a = of("arag"), n = of("");
        assertEquals(0, Laurels.recruit(a), "Founder +10, Little Putin -10");
        assertEquals(1 / 0.9, Laurels.pace(List.of(n, a)), 1e-9);
        assertEquals(1, Laurels.pace(List.of(n)), 1e-9);
        assertEquals(1 / 0.9, Feats.pace(List.of(a)), 1e-9);
        assertEquals(1.1, Laurels.finds(a), 1e-9);
        assertEquals(1, Laurels.finds(n), 1e-9);
        Random r = new Random(3);
        int more = 0;
        for (int i = 0; i < 4000; i++) more += Laurels.stack(a, r);
        assertEquals(0.4, more / 4000.0, 0.03, "a tenth of a place's four stacks");
        assertEquals(0, Laurels.stack(n, r));
        assertTrue(fx(a, "the-editor").isSwitch());
        Production.Recipe house = Production.RECIPES.values().stream().filter(x -> x.builds != null).findFirst().orElseThrow(), craft = Production.RECIPES.values().stream().filter(x -> x.builds == null).findFirst().orElseThrow();
        Production.Worker him = new Production.Worker("pc:a", "a", a), other = new Production.Worker("pc:n", "n", n);
        assertEquals(0.9, Laurels.builds(house, List.of(other, him)), 1e-9);
        assertEquals(1, Laurels.builds(house, List.of(other)), 1e-9);
        assertEquals(1, Laurels.builds(craft, List.of(him)), 1e-9);
        for (String id : List.of("kulicka", "vyberove-rizeni-temnych-bohu", "dark-past", "one-more-restart")) assertEquals("game", fx(a, id).limit(), id);
        assertEquals("session", fx(a, "rules-first").limit());
    }

    @Test
    void othersHealHimTwiceAndAStrangerBringsGifts() {
        Character a = of("arag"), n = of("");
        assertEquals(2, Meds.hands(a, n), 1e-9);
        assertEquals(1, Meds.hands(a, a), 1e-9);
        assertEquals(1, Meds.hands(n, a), 1e-9);
        Random r = new Random(5);
        int gifts = 0;
        for (int i = 0; i < 4000; i++) {
            String g = Laurels.gift(a, r);
            if (g.isEmpty()) continue;
            gifts++;
            assertNotNull(Items.make(g, 1), g);
        }
        assertEquals(0.25, gifts / 4000.0, 0.03);
        for (String g : Laurels.GIFTS) assertEquals(g, Items.id(Items.make(g, 1)));
        assertEquals("", Laurels.gift(n, r));
    }

    @Test
    void aloneOnHisWayWestHeCannotDie() {
        Character a = of("arag"), n = of("");
        Laurels.marches(a, false, 0, -12, 24);
        assertFalse(a.west, "not in company");
        Laurels.marches(a, true, 0, 12, 24);
        assertFalse(a.west, "not to the east");
        Laurels.marches(a, true, 1, -2, 4);
        assertFalse(a.west, "not a walk round the corner");
        Laurels.marches(a, true, 3, -12, 24);
        assertTrue(a.west);
        Laurels.marches(a, true, 0, -1, 2);
        assertTrue(a.west, "the end of the way west is still the way west");
        a.hp = -50;
        assertTrue(Laurels.spared(a));
        assertEquals(1, a.hp);
        assertFalse(a.inArrest());
        Laurels.marches(a, true, 0, 12, 24);
        assertFalse(a.west, "he turned back");
        assertFalse(Laurels.spared(a));
        Laurels.marches(n, true, 0, -12, 24);
        assertFalse(n.west);
    }
}
