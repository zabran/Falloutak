package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.function.IntSupplier;

import static org.junit.jupiter.api.Assertions.*;

/** The achievements' uses as Marek simplified them (the 236th, 12-28): {@link Capers}, {@link Asks}, {@link Settled}, {@link Hearts}. */
class CapersTest extends MockGame {
    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); Achievements.sessions = new Achievements.Sessions(); Achievements.sessions.count = 7; Capers.KAYAKS.clear(); Settled.OWED.clear(); }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); Travel.season = 1; Achievements.sessions = new Achievements.Sessions(); Capers.KAYAKS.clear(); Settled.OWED.clear(); }

    static Character hold(Character c, String holder) { c.person = holder; c.effects.clear(); Achievements.sync(c); return c; }

    private static Achievements.Fx fx(Character c, String id) { Achievements.Fx f = Achievements.find(c, id); assertNotNull(f, id); return f; }

    private static IntSupplier dice(int... r) { int[] k = {0}; return () -> r[Math.min(k[0]++, r.length - 1)]; }

    /** Always this number. */
    private static Random fixed(int n) { return new Random() { @Override public int nextInt(int b) { return Math.min(n, b - 1); } @Override public double nextDouble() { return 0.99; } }; }

    private Battle.State fight(PlayerMock p, int raiders) {
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("raiders:pond"), "fight", raiders), true));
        Travel.sceneTerrain = "field";
        String r = Travel.battleMap(plugin, p, Arena.Mode.AMBUSH);
        assertFalse(r.startsWith("!"), r);
        Battle.State s = plugin.battle.state(p);
        s.ap = s.apAtAnchor = 40;
        s.enemyTurn = false;
        return s;
    }

    private Ui.Page last(String title) { for (int i = pages.size() - 1; i >= 0; i--) if (pages.get(i).title().startsWith(title)) return pages.get(i); throw new AssertionError("no page " + title + " among " + pages.stream().map(Ui.Page::title).toList()); }

    // ------------------------------------------------------------------ who is up again
    @Test
    void unconsciousFighterRollsHisCharismaWhateverKeepsHimDown() {
        Character a = hold(plugin.character(player()), "arag");
        a.hp = a.hpMax();
        int ch = a.attr(Rules.C, true);
        StringBuilder log = new StringBuilder();
        assertFalse(Capers.wakes(a, false, () -> 1, log), "on his feet there is nothing to roll");
        assertEquals("", log.toString());
        assertTrue(Capers.wakes(a, true, () -> ch, log), "knocked out, a " + ch + " against " + ch);
        assertFalse(Capers.wakes(a, true, () -> ch + 1, log));
        assertTrue(log.toString().contains("knocked out"));
        a.hp = 0;
        assertEquals("dying", Capers.down(a, false));
        a.arrestAt = 0; a.arrestCause = "test";
        assertEquals("in clinical death", Capers.down(a, false));
        assertTrue(Capers.wakes(a, false, () -> 1, log));
        a.dead = true;
        assertFalse(Capers.wakes(a, false, () -> 1, log), "the dead stay down");
        Character o = Character.sample("Other");
        o.hp = 0;
        assertFalse(Capers.wakes(o, true, () -> 1, log), "only his");
        Character q = hold(Character.sample("Pain"), "arag");
        int ap = q.apMax();
        q.survival.put(Rules.Stat.PAIN, 100.0);
        assertEquals("paralysed by pain", Capers.down(q, false));
        assertTrue(Capers.fullAp(q) >= ap - 2 && Capers.fullAp(q) > 0, "his AP as if nothing hurt: " + Capers.fullAp(q));
    }

    // ------------------------------------------------------------------ the fight's
    @Test
    void theFilmCostsNothingUntilTheGmCutsIt() {
        PlayerMock p = player(0.5, 0.5, false);
        Battle.State s = fight(p, 2);
        Character c = hold(plugin.character(p), "faiden");
        assertEquals(1, c.effects.stream().filter(e -> e.slot().endsWith("whos-the-boss")).count());
        assertFalse(Capers.film(plugin, p, c).startsWith("!"));
        assertEquals(Capers.FILM_AP, s.ap);
        assertTrue(plugin.battle.pay(p, s, c, 30, "anything"));
        assertEquals(Capers.FILM_AP, s.ap, "nothing costs him AP");
        s.enemyTurn = true;
        Capers.rolls(s);
        assertFalse(s.enemyTurn, "their turn is his too");
        assertTrue(Capers.film(plugin, p, c).startsWith("!"));
        assertFalse(Capers.cut(plugin, p, c).startsWith("!"));
        assertEquals(0, s.ap);
        assertEquals(1, s.lostTurns, "the next turn too");
        assertFalse(plugin.battle.pay(p, s, c, 1, "a step"));
        assertTrue(Capers.cut(plugin, p, c).startsWith("!"));
    }

    @Test
    void theInnocentOneIsGoneForAndTheFreeHandSeesOnlyTheNearest() {
        PlayerMock p = player(0.5, 0.5, false);
        Battle.State s = fight(p, 2);
        Character c = hold(plugin.character(p), "arag");
        List<UUID> foes = List.copyOf(s.fight.dummies);
        Location at = p.getLocation();
        server.getEntity(foes.get(0)).teleport(at.clone().add(3, 0, 0));
        server.getEntity(foes.get(1)).teleport(at.clone().add(9, 0, 0));
        String r = Capers.taunt(plugin, p, c);
        assertFalse(r.startsWith("!"), r);
        Battle.Target t = s.fight.targets.values().stream().filter(x -> p.getUniqueId().equals(x.taunted)).findFirst().orElseThrow();
        assertEquals(p, Capers.taunted(s.fight, t, List.of(p)));
        s.fight.round += 2;
        assertNull(Capers.taunted(s.fight, t, List.of(p)), "he gets over it");
        hold(c, "spokesman");
        assertFalse(Capers.frenzy(plugin, p, c).startsWith("!"));
        assertEquals(Capers.FRENZY, Capers.frenzy(s), 1e-9);
        s.attacked = false;
        assertEquals("", Capers.blind(p, s, (org.bukkit.entity.LivingEntity) server.getEntity(foes.get(0))));
        assertTrue(Capers.blind(p, s, (org.bukkit.entity.LivingEntity) server.getEntity(foes.get(1))).contains("nearest"));
        s.attacked = true;
        assertEquals("", Capers.blind(p, s, (org.bukkit.entity.LivingEntity) server.getEntity(foes.get(1))), "after the first blow he chooses");
        assertTrue(Laurels.roll(c, 5, 0, 0, 5, 0, false, dice(90, 90, 50), new StringBuilder()).crit(), "his next attack is a sure critical hit");
        assertFalse(Laurels.roll(c, 5, 0, 0, 5, 0, false, dice(90, 90, 50), new StringBuilder()).hit(), "once");
    }

    @Test
    void misfortuneMakesEveryCriticalFailureTheWorst() {
        PlayerMock p = player();
        Character c = hold(plugin.character(p), "arag");
        assertEquals(1, Capers.misfortune(plugin.battle, p.getLocation(), 1));
        c.switched.add("jinx");
        assertEquals(Capers.WORST, Capers.misfortune(plugin.battle, p.getLocation(), 1));
        assertEquals(1, Capers.misfortune(plugin.battle, p.getLocation().clone().add(Capers.AURA + 5, 0, 0), 1), "only near him");
        Battle.Target t = Arena.target(Arena.FOES.get("dogs"), "a dog", new Random(1));
        int hp = t.hp;
        assertTrue(Capers.curse(plugin.battle, p.getLocation(), t).contains("itself"));
        assertTrue(t.hp < hp);
        c.switched.clear();
        assertEquals("", Capers.curse(plugin.battle, p.getLocation(), t));
    }

    @Test
    void badNewsDoublesWithEachCriticalHitTillTheRoundEnds() {
        PlayerMock p = player(0.5, 0.5, false);
        Battle.State s = fight(p, 1);
        Character g = hold(plugin.character(p), "genkar");
        Battle.Weapon big = Battle.GEAR.get("12.7 anti-materiel rifle"), small = Battle.GEAR.get("9mm pistol");
        assertNotNull(big);
        assertTrue(Capers.news(g, big) && Capers.news(g, Battle.GEAR.get(".338 sniper rifle")));
        assertFalse(Capers.news(g, small));
        assertEquals(1, Capers.news(g, s, big, false), 1e-9);
        assertEquals(2, Capers.news(g, s, big, true), 1e-9, "this hit too");
        assertEquals(2, Capers.news(g, s, big, false), 1e-9);
        assertEquals(4, Capers.news(g, s, big, true), 1e-9, "stackable");
        assertEquals(1, Capers.news(g, s, small, true), 1e-9);
        s.fight.round++;
        assertEquals(1, Capers.news(g, s, big, false), 1e-9, "a new round");
        assertEquals(3, g.other("sequence"), 1e-9, "Started blasting");
        assertTrue(Capers.goesOff(g, fixed(0)));
        assertFalse(Capers.goesOff(g, fixed(50)));
        assertFalse(Capers.goesOff(Character.sample("x"), fixed(0)));
    }

    // ------------------------------------------------------------------ the dice
    @Test
    void theGmSetsTheRollOfLoadedDice() {
        PlayerMock p = player(0.5, 0.5, false);
        Character c = hold(plugin.character(p), "spokesman");
        int[] ran = {0};
        assertFalse(Capers.loaded(p, c, "x", 40, () -> ran[0]++), "off");
        c.switched.add("loaded");
        assertFalse(Capers.loaded(p, c, "x", 40, () -> ran[0]++), "no GM: the dice fall");
        PlayerMock gm = player(3, 3, true);
        assertTrue(Capers.loaded(p, c, "a raider, SMG", 40, () -> { ran[0]++; assertTrue(Laurels.roll(c, 40, 5, 0, 5, 0, false, dice(99, 99, 50), new StringBuilder()).crit()); }));
        assertEquals(0, ran[0], "it waits for him");
        assertTrue(Capers.loaded(p, c, "again", 40, () -> ran[0]++), "one at a time");
        Ui.Page q = last("Loaded Dice");
        assertEquals(gm, q.player());
        q.click("A critical hit");
        assertEquals(1, ran[0]);
        assertEquals("", c.forced);
        for (Map.Entry<String, boolean[]> e : Map.of("A success", new boolean[]{true, false, false}, "A failure", new boolean[]{false, false, false}, "A critical failure", new boolean[]{false, false, true}).entrySet()) {
            Capers.loaded(p, c, "x", 95, () -> {
                Combat.Roll r = Laurels.roll(c, 95, 5, 0, 5, 0, false, dice(50, 50, 50), new StringBuilder());
                assertEquals(e.getValue()[0], r.hit(), e.getKey());
                assertEquals(e.getValue()[1], r.crit(), e.getKey());
                assertEquals(e.getValue()[2], r.critFail(), e.getKey());
            });
            last("Loaded Dice").click(e.getKey());
        }
        Capers.loaded(p, c, "x", 40, () -> assertEquals(33, Laurels.roll(c, 40, 5, 0, 5, 0, false, dice(99), new StringBuilder()).d100()));
        last("Loaded Dice").click("This number", "n", 33);
        Capers.loaded(p, c, "x", 40, () -> assertEquals(77, Laurels.roll(c, 40, 5, 0, 5, 0, false, dice(77, 99), new StringBuilder()).d100()));
        last("Loaded Dice").click("Let the dice fall");
        assertEquals("", c.forced);
        c.forced = Capers.HIT;
        assertEquals(1, Laurels.talkRoll(c)[1], "a talk too");
        assertEquals(0, Laurels.talkRoll(c)[1], "used up");
        c.forced = "";
    }

    @Test
    void theRightCritIsSureUnderAQuarterAndTheGmIsReminded() {
        Character g = hold(Character.sample("Gun"), "genkar");
        IntSupplier bad = dice(95, 95, 50);
        assertFalse(Laurels.roll(g, 10, 5, 0, 5, 0, false, bad, new StringBuilder()).hit());
        g.switched.add("rightCrit");
        assertTrue(Laurels.roll(g, 10, 5, 0, 5, 0, false, dice(95, 95, 50), new StringBuilder()).crit());
        assertEquals(1, Asks.open().size());
        assertTrue(Asks.open().get(0).text.contains("10 %"));
        assertFalse(Laurels.roll(g, 25, 5, 0, 5, 0, false, dice(95, 95, 50), new StringBuilder()).hit(), "25 % is a chance");
        assertEquals(1, Asks.open().size());
    }

    // ------------------------------------------------------------------ the world
    @Test
    void krumpOpensTheWallAndSometimesSomebodyWaits() {
        PlayerMock p = player(0.5, 0.5, false);
        hold(plugin.character(p), "arag");
        Location at = p.getLocation();
        at.setYaw(-90);   // east
        at.setPitch(0);
        p.teleport(at);
        for (int x = 2; x <= 4; x++) for (int y = 4; y <= 8; y++) for (int z = -3; z <= 3; z++) world.getBlockAt(x, y, z).setType(Material.STONE);
        String r = Capers.krump(plugin, p, plugin.character(p), fixed(5));
        assertTrue(r.contains("3 blocks"), r);
        assertTrue(r.contains("pickaxe"), "he has one from now on: " + r);
        assertTrue(Capers.pickaxe(p));
        for (int x = 2; x <= 4; x++) { assertEquals(Material.AIR, world.getBlockAt(x, 4, 0).getType()); assertEquals(Material.AIR, world.getBlockAt(x, 5, 0).getType()); assertEquals(Material.STONE, world.getBlockAt(x, 6, 0).getType()); }
        assertTrue(Capers.krump(plugin, p, plugin.character(p), fixed(5)).startsWith("!"), "nothing left to break");
        world.getBlockAt(3, 5, 0).setType(Material.STONE);
        String w = Capers.krump(plugin, p, plugin.character(p), fixed(0));
        assertTrue(w.contains("Behind it: "), w);
        assertNotNull(plugin.battle.state(p).fight, "and it is a fight");
    }

    @Test
    void kulickaIsAnyAnimalAndItsNameStays() {
        PlayerMock p = player(0.5, 0.5, false);
        Character c = hold(plugin.character(p), "arag");
        Production.Bound b = new Production.Bound();
        b.key = "tigers"; b.name = "Tiger";
        plugin.production.bound.add(b);
        int beasts = plugin.production.beasts.size();
        List<Ui.Btn> l = new java.util.ArrayList<>();
        assertTrue(Capers.buttons(p, c, fx(c, "kulicka"), () -> {}, l));
        l.get(0).click(p, null);
        last("Kulička").click("Tiger");
        assertEquals(beasts + 1, plugin.production.beasts.size());
        Production.Beast k = plugin.production.beasts.get(beasts);
        assertEquals("Kulička", k.name);
        assertEquals(p.getUniqueId().toString(), k.with);
        assertTrue(Training.knows(k, Training.Task.FIGHT));
        assertTrue(plugin.production.bound.isEmpty());
        l.clear();
        Capers.buttons(p, c, fx(c, "kulicka"), () -> {}, l);
        assertTrue(l.isEmpty(), "once a game");
        assertTrue(Capers.animal(Arena.target(Arena.FOES.get("dogs"), "d", new Random(1))));
        assertFalse(Capers.animal(Arena.target(Arena.FOES.get("raider"), "r", new Random(1))), "a man is no animal");
    }

    // ------------------------------------------------------------------ the pages
    @Test
    void theForgottenSupplyTheOldRuleAndTheWishes() {
        PlayerMock gm = player(3, 3, true), p = player(0.5, 0.5, false);
        Character c = hold(plugin.character(p), "arag");
        for (Capers.Supply u : Capers.PACK) { ItemStack it = Items.make(u.id(), 1); assertNotNull(it, u.name()); assertEquals(u.id(), Items.id(it)); assertTrue(Items.kg(u.id()) > 0, u.name()); }
        List<Ui.Btn> l = new java.util.ArrayList<>();
        Capers.buttons(p, c, fx(c, "nobody-packed-sauerkraut"), () -> {}, l);
        l.get(0).click(p, null);
        last("What did you forget").click("Sauerkraut");
        assertEquals(6, Items.carried(p).get("thing:Food|3|2|Sauerkraut"));
        // Rules First: every rule changes what it says, till the next session
        Combat.Shot sh = new Combat.Shot();
        sh.skill = 200; sh.range = 50; sh.blocks = 1; sh.perception = 5; sh.lightLevel = 15; sh.melee = true;
        int free = Combat.toHit(sh).chance();
        assertTrue(free > 95);
        Capers.bring(Capers.RULES.get(0));
        assertEquals(95, Combat.toHit(sh).chance());
        assertEquals("Nobody hits for sure", Laurels.state(c, fx(c, "rules-first")));
        Capers.bring(rule("fifth"));
        assertEquals(free, Combat.toHit(sh).chance(), "one rule at a time");
        assertEquals(4, Combat.damage(20, 1, 0, 0, 30, 0.5, false));
        Capers.bring(rule("jam"));
        assertEquals(0, Combat.damage(20, 1, 0, 0, 30, 0.5, false));
        assertEquals(-1, Combat.jamAt(0.01, 30, () -> 1, 6));
        Capers.bring(rule("light"));
        ItemStack[] ammo = {Items.make("made:9 mm ball", 1)};
        if (Items.id(ammo[0]) != null) assertEquals(0, Items.weight(ammo), 1e-9);
        Achievements.sessions.count++;
        assertNull(Capers.ruled(), "till the next session");
        // a wish waits for the GM and his answer reaches the player
        l.clear();
        Capers.buttons(p, c, fx(c, "still-a-tree"), () -> {}, l);
        l.get(0).click(p, null);
        last("Still a Tree").click("Send it", "t", "my swimming for seeing in the dark");
        assertEquals(1, Asks.open().size());
        said(p);
        Asks.page(gm);
        page().click("1. Still a Tree");
        page().click("Send the answer", "a", "yes, +2 at night");
        assertTrue(said(p).contains("+2 at night"));
        assertTrue(Asks.all().isEmpty());
        // the dark past, the casting call
        l.clear();
        Capers.buttons(p, c, fx(c, "dark-past"), () -> {}, l);
        l.get(0).click(p, null);
        page().click("A gambler");
        page().click("A thing");
        assertTrue(Asks.open().get(0).text.contains("gambler"));
        said(p);
        Capers.bids(plugin, gm);
        page().click("The Dukovanites");
        assertTrue(said(p).contains("The light has heard you"));
    }

    private static Capers.Rule rule(String key) { return Capers.RULES.stream().filter(r -> r.key().equals(key)).findFirst().orElseThrow(); }

    // ------------------------------------------------------------------ a fight settled
    @Test
    void aFightSettledByAllAndTheGmSetsItsPrice() {
        PlayerMock p = player(0.5, 0.5, false);
        Battle.State s = fight(p, 4);
        PlayerMock gm = player(40, 40, true);
        Character c = hold(plugin.character(p), "arag");
        c.hp = c.hpMax();
        Settled.vote(plugin, p, s.fight);
        assertNotNull(s.fight.plan, "all of them (he is alone) want it");
        Ui.Page q = last("A fight to settle");
        assertEquals(gm, q.player());
        assertEquals(4, s.fight.plan.ends.keySet().stream().filter(u -> s.fight.targets.get(u).drone == null).count(), "the four of them (their operator may have a drone up: TODO 91)");
        q.click(c.name + ": what it cost", (Object[]) new Object[0]);
        last(c.name + ": what it cost").click("So be it", "h", 7, "b", 1, "l", 1, "p", 40, "t", "a brick on the head");
        last("A fight to settle").click("All of theirs: fled");
        assertTrue(s.fight.plan.ends.values().stream().allMatch(Settled.FLED::equals));
        said(p);
        last("A fight to settle").click("Let it happen");
        assertEquals(7, c.hp);
        assertEquals(1, c.brokenLegs);
        assertEquals(40, c.survival.get(Rules.Stat.PAIN), 1e-9);
        assertTrue(said(p).contains("a brick on the head"));
        assertTrue(s.fight.over, "nobody of theirs is left");
    }

    // ------------------------------------------------------------------ hearts
    @Test
    void theFirstOneHeWinsIsHisLoveAndNobodyElseWillDo() {
        Character s = hold(Character.sample("Spoke"), "spokesman"), o = Character.sample("Other");
        String f = "patrol:towns", g = "traders";
        s.points[Rules.skillIndex("Rhetorics")] = 300;
        Dears.Dear a = Dears.make(s, f, "Telč", "healers", false, new Random(1)), b = Dears.make(s, g, "", "traders", false, new Random(2));
        a.courted = b.courted = Integer.MIN_VALUE;
        Dears.court(s, a, new Random(1));
        assertEquals(a.name, s.love, "the first one is his love");
        assertEquals(2 * Hearts.LOVE, Dears.word(s, a) - Dears.word(s, b) + Music.with(s, g) - Music.with(s, f));
        Dears.rename(s, a, "Eva Malá");
        assertTrue(Dears.loves(s, a) && s.love.equals("Eva Malá"));
        Dears.dead(s, a);
        assertTrue(s.widowed && s.love.equals("the late Eva Malá"));
        assertEquals(Hearts.LOOKS * (s.attr(Rules.C, false) - 5) + Math.round(s.skill("Rhetorics")) + Music.with(s, g), Dears.word(s, b));
        Dears.Dear c = Dears.make(o, g, "", "traders", false, new Random(3));
        o.points[Rules.skillIndex("Rhetorics")] = 300;
        Dears.court(o, c, new Random(1));
        assertTrue(o.love.isEmpty(), "only who holds True Happy End");
    }

    @Test
    void theNextOneBringsAGiftOrKeepsAThingOfTheDead() {
        PlayerMock p = player(0.5, 0.5, false);
        Character old = hold(plugin.character(p), "spokesman"), c = Character.sample("New");
        old.perks.add(new Character.Feat("Toughness", "x", "y"));
        old.points[Rules.skillIndex("Guns")] = 44;
        Hearts.carry(old, c);
        assertEquals("spokesman", c.person, "his achievements stay");
        assertEquals("", Hearts.brings(old, c));
        old.retired = true;
        assertEquals("true-happy-end", Hearts.brings(old, c));
        int[] then = {0};
        Hearts.heir(plugin, p, old, c, x -> then[0]++);
        last("The gift from").click("The perk Toughness");
        assertTrue(c.hasPerk("Toughness"));
        assertEquals(1, then[0]);
        Character dead = hold(Character.sample("Dead"), "arag"), next = hold(Character.sample("Next"), "arag");
        dead.dead = true;
        dead.points[Rules.skillIndex("Guns")] = 44;
        double was = next.points[Rules.skillIndex("Guns")];
        Hearts.heir(plugin, p, dead, next, x -> then[0]++);
        last("What do you keep").click("Guns");
        assertEquals(was + 44, next.points[Rules.skillIndex("Guns")], 1e-9);
        assertTrue(Asks.open().stream().anyMatch(a -> a.what.equals("One More Restart")), "the GM owes a penalty");
        assertEquals("", Hearts.brings(dead, next), "once a game");
    }

    // ------------------------------------------------------------------ force and votes
    @Test
    void anIronHandAndAnEmpress() {
        PlayerMock p = player(0.5, 0.5, false);
        Character a = hold(plugin.character(p), "arag");
        a.name = "Ragnar";
        Population pop = new Population();
        Population.Group w = new Population.Group(), g = new Population.Group();
        w.name = "Workers"; g.name = "Guards";
        pop.groups.add(w); pop.groups.add(g);
        pop.leader = "Somebody";
        g.mood = 60;
        w.striking = true;
        assertNotNull(Society.breakStrike(pop, w, g, 0), "at +5 they will not");
        pop.leader = "Ragnar";
        assertTrue(Capers.iron("Ragnar"));
        assertNull(Society.breakStrike(pop, w, g, 0), "for him they will");
        assertEquals(-15, Society.sum(w.loyaltyLines, 0), 1e-9, "half of −20 and of −10");
        assertEquals(0, Laurels.recruit(a), "Founder's +10 less his 10");
        assertEquals(1, Capers.votes("Ragnar"), 1e-9);
        PlayerMock q = player(2.5, 0.5, false);
        Character s = hold(plugin.character(q), "spokesman");
        s.name = "Maxie";
        assertEquals(1.1, Capers.votes("Maxie"), 1e-9);
        Achievements.sessions.backs.put("spokesman", "Ragnar");
        assertEquals(1.1, Capers.votes("ragnar"), 1e-9);
    }

    // ------------------------------------------------------------------ the log
    @Test
    void theLogHoldsWhatWasPressedAndWhatWasTold() {
        Log.LAST.clear();
        PlayerMock p = player(0.5, 0.5, false), q = player(1.5, 0.5, false);
        plugin.character(p).name = "Vault Boy";
        Menus.menu(p, "A page", List.of(), List.of(Ui.In.text("n", net.kyori.adventure.text.Component.text("Name")).initial("Bob").maxLength(20).build()), List.of(Menus.btn("Do it", "", x -> { Log.send(x, "done"); Log.send(q, "done"); })), null, 2);
        page().click("Do it");
        Log.flush();
        assertTrue(Log.LAST.stream().anyMatch(l -> l.contains("(Vault Boy)") && l.contains("presses \"Do it\" on \"A page\" [Name: Bob]")), Log.LAST.toString());
        assertEquals(1, Log.LAST.stream().filter(l -> l.contains("← done")).count(), "the same words to two are one line");
        assertTrue(Log.LAST.stream().anyMatch(l -> l.contains("← done") && l.contains(p.getName()) && l.contains(q.getName())));
        assertEquals("took 2 × Knife; left 1 × Rope", Log.difference(Map.of("Rope", 3, "Tin", 1), Map.of("Rope", 2, "Tin", 1, "Knife", 2)));
        assertEquals(1, Log.find(List.of("16:00 | Bob | fires", "16:01 | Ann | fires", "16:02 | Bob | sleeps"), "bob FIRES").size());
        assertFalse(Log.days().isEmpty(), "a file a day");
        assertFalse(Log.read(Log.days().get(0), "do it").isEmpty());
        PlayerMock gm = player(3, 3, true);
        List<Runnable> later = new java.util.ArrayList<>();
        Log.away = later::add;
        var before = page();
        Log.page(gm);
        assertSame(before, page(), "a sleeping disk never holds the game (12-30: ten seconds)");
        assertEquals(1, later.size());
        Log.away = Runnable::run;
        Log.page(gm);
        assertTrue(page().text().contains("lines"));
    }
}
