package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.LivingEntity;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** 292 (RULED 12-31, the 277th): nobody of the party is up: beasts of prey eat, plant-eaters leave, raiders take slaves, armies take prisoners for what they know; and the ways out. */
class HeldTest extends MockGame {

    @BeforeEach
    void map() {
        Arena.use = world;
        Travel.use(WorldMapTest.fixture());
        Travel.here("Roadside");
        Raids.st = new Raids.Saved();
        plugin.production.prologue = false;
    }

    @AfterEach
    void noMap() { Raids.st = new Raids.Saved(); Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); Try.dice = new Random(); }

    private PlayerMock a, b;
    private Battle.Fight f;
    private UUID u;
    private Battle.Target t;
    private LivingEntity le;

    /** One foe, the party 6 and 12 blocks from it on bare ground. */
    private void meet(String kind) {
        a = player();
        b = player(2.5, 0.5, false);
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get(kind), "fight", 1), true));
        Travel.sceneTerrain = "road";
        String r = Travel.battleMap(plugin, a, Arena.Mode.AMBUSH);
        assertTrue(r.startsWith("AMBUSH"), r);
        f = plugin.battle.fightOf(a);
        u = f.dummies.stream().filter(x -> f.targets.get(x).operator == null).findFirst().orElseThrow();
        for (UUID x : new ArrayList<>(f.dummies)) if (!x.equals(u)) { f.dummies.remove(x); f.targets.remove(x); }
        t = f.targets.get(u);
        le = (LivingEntity) server.getEntity(u);
        Location c = new Location(world, f.field.getCenterX(), a.getLocation().getY(), f.field.getCenterZ()).toBlockLocation().add(0.5, 0, 0.5);
        for (int x = -16; x <= 16; x++) for (int z = -16; z <= 16; z++) for (int y = 0; y <= 6; y++) world.getBlockAt(c.getBlockX() + x, c.getBlockY() + y, c.getBlockZ() + z).setType(Material.AIR);
        le.teleport(c);
        a.teleport(c.clone().add(6, 0, 0));
        b.teleport(c.clone().add(0, 0, 12));
        t.a[Rules.P] = 10;
        t.flees = false;   // drawn with a bow alone he had judged the two of them the stronger and backed off before they fell (1 in 30)
    }

    private void faint(PlayerMock p) { plugin.character(p).survival.put(Rules.Stat.OXYGEN, 0.0); }

    /** The enemies' turns until somebody's fight is over, at most so many. */
    private void theirs(int turns) {
        for (int k = 0; k < turns && !f.over; k++) {
            boolean[] done = {false};
            plugin.battle.raiders.run(f, null, true, () -> done[0] = true);
            for (int i = 0; i < 80 && !done[0] && !f.over; i++) server.getScheduler().performTicks(Raiders.TICKS);
            if (f.task != null) { f.task.cancel(); f.task = null; }
        }
        server.getScheduler().performTicks(60);
    }

    private Raids.Taken held() { assertEquals(1, Raids.st.taken.size(), "one party, in one pair of hands"); return Raids.st.taken.get(0); }

    /** Both of them led off without a fight. */
    private Raids.Taken led(String key) {
        a = player();
        b = player(2.5, 0.5, false);
        a.getInventory().setItem(3, new ItemStack(Material.IRON_SWORD));
        Raids.Taken k = Held.off(plugin, List.of(a.getUniqueId(), b.getUniqueId()), key, Held.fate(key, "raider"), false);
        assertNotNull(k);
        return k;
    }

    @Test
    void eachDoesWhatItIsAfter() {
        assertEquals(Held.Fate.SLAVES, Held.fate("raiders:pond", "raider"));
        assertEquals(Held.Fate.SLAVES, Held.fate("bands", "raider-melee"));
        assertEquals(Held.Fate.QUESTIONS, Held.fate("army:league-hu", "league"));
        assertEquals(Held.Fate.QUESTIONS, Held.fate("army:union-hu", "drone-rifle"), "an army's machine brings them in as its men do");
        assertEquals(Held.Fate.QUESTIONS, Held.fate("patrol:count", "patrol"));
        assertEquals(Held.Fate.LEAVE, Held.fate("traders", "trader"));
        assertEquals(Held.Fate.LEAVE, Held.fate("robot:lifter-robot@testplant", "lifter-robot"));
        for (String eats : List.of("wolves", "dogs", "boar", "pigs", "tigers", "leopards", "jozin", "ticks", "radmie", "hounds")) assertEquals(Held.Fate.EAT, Held.fate("creature:" + eats, eats), eats);
        for (String grass : List.of("roe", "deer", "deer2", "mouflon", "cattle", "horses", "trhac", "dambeaver", "bees", "guardgeese")) assertEquals(Held.Fate.LEAVE, Held.fate("creature:" + grass, grass), grass);
        for (String k : Arena.SPARES) assertTrue(Arena.FOES.containsKey(k), k);
        assertEquals(Held.Fate.EAT, Held.fate("", "raider"), "the GM's own figures do as before");
    }

    @Test
    void whileOneIsUpNobodyIsTaken() {
        meet("raiders:pond");
        faint(a);
        assertFalse(Held.down(plugin.battle, f));
        assertFalse(Held.turn(plugin.battle.raiders, f, u, t));
        faint(b);
        assertTrue(Held.down(plugin.battle, f));
        Battle.Target dog = Arena.target(Arena.FOES.get("dogs"), "our dog", new Random(1));
        dog.ally = true;
        f.targets.put(UUID.randomUUID(), dog);
        assertFalse(Held.down(plugin.battle, f), "their dog still stands over them");
        dog.hp = -1;
        assertTrue(Held.down(plugin.battle, f));
        plugin.battle.stop(a);
        plugin.battle.stop(b);
    }

    @Test
    void raidersComeAndTakeThemForSlaves() {
        meet("raiders:pond");
        a.getInventory().setItem(3, new ItemStack(Material.IRON_SWORD));
        plugin.battle.state(a).saved = a.getInventory().getContents();
        faint(a); faint(b);
        plugin.character(a).bleeding = 2;
        int hp = plugin.character(a).hp;
        theirs(6);
        assertTrue(f.over, "he came and stood over them");
        assertFalse(plugin.battle.inBattle(a) || plugin.battle.inBattle(b));
        Raids.Taken k = held();
        assertFalse(k.asks);
        assertTrue(Held.is(plugin, a) && Held.is(plugin, b));
        assertTrue(plugin.character(a).hp >= Math.min(1, hp) && plugin.character(a).bleeding == 0 && !plugin.character(a).unconscious(), "alive and bound up");
        WorldMap.Src camp = Raids.camp(k);
        assertNotNull(camp, "in a camp of theirs");
        assertEquals(camp.i + 0.5, Travel.pi, 1e-9);
        assertEquals(camp.j + 0.5, Travel.pj, 1e-9);
        assertEquals("Slaves", page().title());
        assertTrue(Travel.goTo(plugin, a, "home", 3, 3, 1, false, new Random(1)).startsWith("! you go nowhere"));
        assertTrue(Bivouac.camp(plugin, a, 8, new Random(1)).startsWith("!"));
    }

    @Test
    void anArmyTakesThemForWhatTheyKnow() {
        meet("patrol:count");
        faint(a); faint(b);
        theirs(6);
        assertTrue(held().asks);
        assertEquals("Prisoners", page().title());
        assertTrue(page().labels().contains("Answer them..."));
        assertFalse(page().labels().stream().anyMatch(l -> l.startsWith("Be ransomed") || l.startsWith("GM")), "an army's price is a deal, and the deal is the GM's");
        assertTrue(Asks.open().stream().anyMatch(x -> x.what.startsWith("prisoners of")), "it waits for the GM");
    }

    @Test
    void aBullGoesItsWayAndABoarEats() {
        meet("creature:cattle");
        faint(a); faint(b);
        theirs(3);
        assertTrue(f.over && t.escaped, "nobody left who would hurt them");
        assertFalse(Travel.beaten(f), "and nobody's victory: no quest's step, no cleared area");
        assertTrue(Raids.st.taken.isEmpty() && !plugin.character(a).dead && !plugin.character(a).inArrest());
        Travel.scene.clear();
        meet("creature:boar");
        faint(a); faint(b);
        assertFalse(Held.turn(plugin.battle.raiders, f, u, t), "it goes on as before");
        plugin.battle.stop(a);
        plugin.battle.stop(b);
    }

    @Test
    void theirThingsAreTakenAndTheClothesLeft() {
        a = player();
        a.getInventory().setItem(3, new ItemStack(Material.IRON_SWORD, 1));
        a.getInventory().setItem(39, Items.make(Items.armourId("Hard hat", "Head"), 1));
        a.getInventory().setItem(36, Items.make(Items.armourId("Rubber boots", "Feet"), 1));
        assertNotNull(Items.worn(a.getInventory().getItem(39)));
        Raids.Taken k = Held.off(plugin, List.of(a.getUniqueId()), "raiders:pond", Held.Fate.SLAVES, false);
        assertNull(a.getInventory().getItem(3));
        assertNull(a.getInventory().getItem(39), "a hard hat is armour");
        assertNotNull(a.getInventory().getItem(36), "the boots are not");
        assertTrue(Items.has(a, "pipboy"));
        Raids.home(plugin, k, "freed");
        assertEquals(Material.IRON_SWORD, a.getInventory().getItem(3).getType());
        assertNotNull(a.getInventory().getItem(39));
        assertTrue(Raids.st.taken.isEmpty() && !Held.is(plugin, a));
    }

    @Test
    void theySlipAwayByTheCaptivesOwnLaw() {
        Raids.Taken k = led("raiders:pond");
        double worst = Math.min(plugin.character(a).skill("Sneak"), plugin.character(b).skill("Sneak")), one = Held.chance(plugin, k, List.of(a, b), false);
        assertEquals(Captives.escape(Math.max(0, Math.round(worst) - 3), Held.eyes("raiders:pond")), one, 1e-9, "the worst of two, three less for the second pair of feet");
        assertEquals(one * one, Held.chance(plugin, k, List.of(a, b), true), 1e-9);
        double pain = plugin.character(b).survival.getOrDefault(Rules.Stat.PAIN, 0.0);
        String s = Held.slip(plugin, a, false, always(0.999));
        assertTrue(s.startsWith("! caught"), s);
        assertTrue(plugin.character(b).survival.get(Rules.Stat.PAIN) > pain && Held.is(plugin, a));
        assertTrue(Held.slip(plugin, b, false, always(0)).startsWith("! it was just tried"), "a week for all of them");
        Held.pass(plugin, k, 7 * 24);
        double ci = Travel.pi, cj = Travel.pj;
        s = Held.slip(plugin, b, false, always(0));
        assertTrue(s.startsWith("Out past the guard"), s);
        assertFalse(Held.is(plugin, a) || Held.is(plugin, b));
        assertTrue(ci != Travel.pi || cj != Travel.pj, "a night's walk away");
        assertNull(a.getInventory().getItem(3));
        assertEquals(1, Raids.st.taken.size(), "the sword is still in the camp");
        assertTrue(k.known && Raids.whom(k).startsWith("the things of"));
        Raids.stormed(plugin, Raids.camp(k), 999, 0, true);
        assertEquals(Material.IRON_SWORD, a.getInventory().getItem(3).getType(), "the camp beaten, it is his again");
        assertTrue(Raids.st.taken.isEmpty());
    }

    @Test
    void pastTheGuardTwiceTheyHaveTheirThings() {
        led("raiders:pond");
        String s = Held.slip(plugin, a, true, always(0));
        assertTrue(s.startsWith("Out past the guard"), s);
        assertEquals(Material.IRON_SWORD, a.getInventory().getItem(3).getType());
        assertTrue(Raids.st.taken.isEmpty());
    }

    @Test
    void oneWhoCannotWalkIsNotLeftBehind() {
        led("raiders:pond");
        plugin.character(b).hp = -1;
        assertTrue(Held.slip(plugin, a, false, always(0)).contains("cannot walk yet"));
        assertTrue(Held.is(plugin, a));
    }

    @Test
    void theStorePaysASlavesPriceAHead() {
        Raids.Taken k = led("raiders:pond");
        assertEquals(2L * Joining.price(), Held.price(plugin, k, false));
        plugin.base.pools.clear();
        assertTrue(Held.ransom(plugin, a, false).startsWith("! the base's store is worth"));
        assertTrue(Held.is(plugin, a));
        int one = Talks.value("Food", 3, 1), n = (int) Math.ceil(4.0 * Joining.price() / one);
        plugin.base.putThing("Food", 3, 1, null, n, 100.0);
        double before = plugin.character(a).now();
        String s = Held.ransom(plugin, a, false);
        assertTrue(s.startsWith("The word went home"), s);
        double left = Held.store(plugin.base);
        assertEquals(2.0 * Joining.price(), n * (double) one - left, one + 1e-6, "what it cost, to the last piece");
        assertFalse(Held.is(plugin, a) || Held.is(plugin, b));
        assertTrue(plugin.character(a).now() >= before);
        assertNull(a.getInventory().getItem(3), "raiders keep the things");
    }

    @Test
    void whatTheySayIsForTheGmToWeigh() {
        Raids.Taken k = led("army:league-hu");
        String s = Held.answer(plugin, a, " We come from Brno. ");
        assertTrue(s.contains("We come from Brno.") && Held.is(plugin, a), "words alone free nobody: " + s);
        assertTrue(Held.answer(plugin, a, " ").startsWith("!"));
        a.setOp(true);
        Held.decide(plugin, a, k);
        String all = page().toString();
        assertEquals("They decide", page().title());
        assertTrue(Held.wants("army:league-hu").contains("bleed") && Held.wants("army:russia-front").contains("agent") && Held.wants("army:union-hu").contains("criminal") && Held.wants("patrol:count").contains("criminal"));
        assertTrue(page().labels().contains("They know all about the base: NO"), all);
        click("They know all about the base: NO");
        assertTrue(Raids.st.told.get("army:league-hu") > plugin.roster.pop.worldHours);
        click("They know all about the base: YES");
        assertTrue(Raids.st.told.isEmpty());
        double pain = plugin.character(b).survival.getOrDefault(Rules.Stat.PAIN, 0.0);
        click("They hurt them");
        assertTrue(plugin.character(b).survival.get(Rules.Stat.PAIN) > pain);
        int day = plugin.character(b).day();
        Held.decide(plugin, a, k);
        click("They go on asking a week");
        assertEquals(day + 7, plugin.character(b).day());
        Held.decide(plugin, a, k);
        click("Let go as their agents");
        assertFalse(Held.is(plugin, a) || Held.is(plugin, b));
        assertEquals(Material.IRON_SWORD, a.getInventory().getItem(3).getType());
        assertEquals(2, Asks.open().stream().filter(x -> x.what.startsWith("an agent of")).count(), "each of them a debt the GM remembers");
        assertTrue(Asks.open().stream().noneMatch(x -> x.what.startsWith("prisoners of")), "and nobody waits in a cell any more");
        assertTrue(Held.answer(plugin, a, "more").startsWith("! nobody asks"));
    }

    @Test
    void theGmHasHisWayWithEachOfThem() {
        Raids.Taken k = led("army:league-hu");
        a.setOp(true);
        String s = Held.kill(plugin, k, b);
        assertTrue(s.endsWith("is dead.") && plugin.character(b).dead);
        assertFalse(Held.is(plugin, b), "nobody holds the dead");
        assertTrue(Held.is(plugin, a) && Raids.whom(k).contains("the things of"));
        Held.decide(plugin, a, k);
        click("Let go, without their things");
        assertFalse(Held.is(plugin, a));
        assertNull(a.getInventory().getItem(3));
        assertEquals(1, Raids.st.taken.size(), "the things of both lie in the camp");
        PlayerMock c = player(4.5, 0.5, false);
        String was = page() == null ? "" : page().title();
        Held.decide(plugin, c, k);
        assertEquals(was, page() == null ? "" : page().title(), "a player has no such page");
    }

    // ------------------------------------------------------------------ 293: giving up
    @Test
    void whoGivesUpIsLetBeWhileTheOtherFights() {
        meet("raiders:pond");
        Battle.State s = plugin.battle.state(a);
        a.teleport(le.getLocation().add(2, 0, 0));
        Menus.fightActions(a);
        assertTrue(page().labels().contains("Give up"));
        String r = Held.giveUp(plugin.battle, a);
        assertTrue(r.startsWith("They let you be"), r);
        assertTrue(s.gaveUp && s.enemyTurn, "and his turn is over");
        assertTrue(Held.giveUp(plugin.battle, a).startsWith("! you have given up"));
        assertFalse(Held.down(plugin.battle, f), "the other stands");
        assertTrue(Held.spares(plugin.battle, t, a) && !Held.spares(plugin.battle, t, b));
        int hp = plugin.character(a).hp;
        theirs(2);
        assertEquals(hp, plugin.character(a).hp, "two blocks from him, hands raised: not a scratch");
        assertFalse(f.over);
        Menus.fightActions(a);
        assertFalse(page().labels().contains("Give up"));
        plugin.battle.stop(a);
        plugin.battle.stop(b);
    }

    @Test
    void whenNoneFightsTheyAreTakenAsTheyStand() {
        meet("patrol:count");
        faint(b);
        Battle.Target ours = Arena.target(Arena.FOES.get("patrol"), "our guard", new Random(1));
        ours.ally = true;
        f.targets.put(UUID.randomUUID(), ours);
        int hp = plugin.character(a).hp;
        assertTrue(Held.giveUp(plugin.battle, a).startsWith("Nobody of you fights"), "the other lies there already");
        assertTrue(Held.down(plugin.battle, f) && Held.standsDown(plugin.battle, f, ours), "their guard lays down his weapon with them");
        assertFalse(Held.standsDown(plugin.battle, f, t));
        theirs(6);
        assertTrue(f.over);
        assertTrue(held().asks && Held.is(plugin, a) && Held.is(plugin, b));
        assertEquals(hp, plugin.character(a).hp, "whole");
    }

    @Test
    void aBoarTakesNoPrisoners() {
        meet("creature:boar");
        assertNull(Held.taker(f));
        Menus.fightActions(a);
        assertFalse(page().labels().contains("Give up"));
        assertTrue(Held.giveUp(plugin.battle, a).startsWith("! nobody here takes prisoners"));
        assertFalse(plugin.battle.state(a).gaveUp || Held.spares(plugin.battle, t, a));
        plugin.battle.stop(a);
        plugin.battle.stop(b);
    }

    @Test
    void hisTurnsGoByAndNobodyYieldsToHim() {
        meet("raiders:pond");
        Held.giveUp(plugin.battle, a);
        Battle.State s = plugin.battle.state(a);
        plugin.battle.partyPhase(f);
        assertEquals(0, s.ap, "no AP for one who gave up");
        server.getScheduler().performTicks(2);
        assertTrue(s.enemyTurn || f.done.contains(a.getUniqueId()), "his turn passed by itself");
        plugin.character(b).hp = -1;
        assertFalse(plugin.battle.raiders.weigh(f), "they do not give up to one with his hands raised");
        assertFalse(t.gaveUp || t.flees);
        plugin.battle.stop(a);
        plugin.battle.stop(b);
    }

    @Test
    void theyAreFedAndTheirPagesWork() {
        Raids.Taken k = led("raiders:pond");
        plugin.production.prologue = false;
        double food = plugin.character(a).survival.getOrDefault(Rules.Stat.FOOD, 0.0);
        int day = plugin.character(a).day();
        Travel.menu(plugin, a);
        assertEquals("Slaves", page().title(), "the journey's page is this one now");
        click("A week goes by");
        assertEquals(day + 7, plugin.character(a).day());
        assertTrue(plugin.character(a).survival.getOrDefault(Rules.Stat.FOOD, 0.0) >= food, "they feed who works for them");
        assertTrue(plugin.character(a).hp > 0);
        a.setOp(true);
        Raids.menu(plugin, a);
        click("GM: they go free");
        assertFalse(Held.is(plugin, a));
        assertTrue(Raids.st.taken.isEmpty(), "and their things with them: " + Raids.whom(k));
    }

    @Test
    void aNewCharacterIsNobodysCaptive() {
        led("raiders:pond");
        assertEquals(List.of(a, b).size(), Travel.party(a).size());
        plugin.character(b).name = "Somebody else";
        assertFalse(Held.is(plugin, b));
        assertEquals(1, Travel.party(b).size(), "he is his own party, and may come for the other");
        assertEquals(1, Travel.party(a).size());
    }

    @Test
    void heStandsOnNoWallOfOurs() {
        led("raiders:pond");
        WorldMap.Place h = Crews.home();
        Travel.pi = h.i() + 0.5; Travel.pj = h.j() + 0.5;   // their camp right by the base
        assertFalse(Raids.here(plugin, a), "held, however near");
        assertTrue(Raids.athome(plugin).isEmpty());
    }

    @Test
    void whoKnowsWhereWeAreComesSooner() {
        plugin.roster.pop.worldHours = 100;
        Reputation.feud("raiders:pond", "a test");
        Raids.Near n = new Raids.Near("raiders:pond", 120, 8, false);
        double once = Raids.chance(Raids.will("raiders:pond"), false);
        Random dice = new Random() { @Override public double nextDouble() { return once * 1.5; } };
        assertNull(Raids.draw(plugin, List.of(n), dice), "one and a half times their weekly chance: they stay at home");
        Raids.st.told.put("raiders:pond", 200.0);
        assertNotNull(Raids.draw(plugin, List.of(n), dice), "told all about us: twice as likely");
    }

    @Test
    void whoIsNotOnGetsHisThingsLater() {
        Raids.Taken k = led("raiders:pond");
        Raids.home(plugin, k, "freed");
        assertTrue(Raids.st.taken.isEmpty());
        k = led("raiders:pond");
        k.players.put(UUID.randomUUID().toString(), new Held.Own());
        Raids.home(plugin, k, "freed");
        assertEquals(1, Raids.st.taken.size());
        assertTrue(Raids.st.taken.get(0).key.isEmpty(), "in nobody's hands");
    }

    private static Random always(double d) { return new Random() { @Override public double nextDouble() { return d; } }; }
}
