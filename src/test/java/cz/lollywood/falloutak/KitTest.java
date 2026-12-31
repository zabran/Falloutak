package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 65, the kit (the 168th: *"group management should also manage equipment"*) and what a man carries (the 269th: *"seems like seriously a lot compared to what I would expect.
 * Also, the carry capacity should coontain the food, water, armor, guns, personal items etc."*).
 */
class KitTest extends MockGame {
    Population pop;
    Population.Group g;
    Character sb;

    @BeforeEach
    void base() throws Exception {
        Travel.use(WorldMapTest.fixture());
        Raids.st = new Raids.Saved();
        Locals.kept.clear();
        Locals.folder = null;
        Crews.crews.clear();
        Caravans.trips.clear();
        Caravans.routes.clear();
        pop = plugin.roster.pop;
        pop.people.clear();
        pop.groups.clear();
        g = group("Watch", 12);
        g.doing.put("Guarding", 5);
        sb = plugin.roster.statblock("Watch");
        plugin.production.buildings.clear();
        plugin.production.prologue = false;
        plugin.base.pools.clear();
    }

    @AfterEach
    void off() { Travel.map = null; Travel.file = null; Raids.st = new Raids.Saved(); Locals.kept.clear(); Crews.crews.clear(); Caravans.trips.clear(); Caravans.routes.clear(); }

    private Population.Group group(String name, int heads) throws Exception {
        Population.Group x = new Population.Group();
        x.name = name; x.heads = heads;
        pop.groups.add(x);
        Character c = Character.sample(name);
        c.name = name;
        c.points[Rules.skillIndex("Guns")] += 60;
        plugin.store.saveNpc(name, c);
        return x;
    }

    static final String GUN = "Hunting rifle", SUIT = "Combat Armor";

    private Production.Design design(String name) { return Production.DESIGNS.values().stream().filter(x -> x.name.equals(name)).findFirst().orElseThrow(); }

    PlayerMock made(String name) {
        PlayerMock p = player();
        plugin.character(p).created = true;
        plugin.character(p).name = name;
        plugin.character(p).hp = plugin.character(p).hpMax();
        return p;
    }

    /** The parts of so many of a design, in the store. */
    private void stock(Production.Design d, int n) {
        plugin.base.unlocked.add(d.armour() ? Base.pieceId(d.set, d.slot) : d.key());
        for (Production.Part q : d.parts) plugin.base.putThing(q.type, q.tier, q.rarity(d), null, q.count * n);
    }

    private void arsenal(int guns, int suits) {
        Production.Design d = design(GUN);
        stock(d, guns);
        Production.Design r = Production.DESIGNS.values().stream().filter(x -> x.category.equals(Battle.GEAR.get(GUN).ammoKind) && x.needs.isEmpty()).min(java.util.Comparator.comparingInt(x -> x.tier)).orElseThrow();
        stock(r, 1 + guns * Locals.ROUNDS / Math.max(1, r.makes) + 1);
        for (Production.Design q : Kit.pieces(SUIT)) stock(q, suits);
    }

    private int parts() { return plugin.base.pools.values().stream().mapToInt(x -> x.count).sum(); }

    // ------------------------------------------------------------------ the load
    @Test
    void aManWalksAllDayUnderFortyKilosAndHisOwnThingsAreInThem() {
        assertEquals(40.6, Rules.marchLoad(20), 0.1, "FAO's 2.4, the walk's own law");
        assertTrue(Rules.marchLoad(25) < 31 && Rules.marchLoad(15) > 45, "the farther a day, the less");
        double day = (16 + 8 * Rules.walkFood(Rules.BODY_KG, Rules.marchLoad(20), 2.5, Rules.TERRAIN)) * Rules.REST_PAL / 24;
        assertEquals(Rules.KEPT_PAL, day, 1e-6);
        assertEquals(40.6, Rules.marchKg(Rules.PLAIN_KG), 0.1);
        Character plain = Locals.statblock(plugin, "");
        double own = Kit.own(plain, Kit.arms(plain, null, 1)), room = Kit.room(plugin, "", null, 1);
        assertEquals(7 + 3 + 1 + 8 * Items.unitKg("Food", 3), own, 0.01, "his things, water, a pistol, two days' food");
        assertEquals(Rules.marchKg(plain.capacityKg()), own + room, 1e-9);
        assertTrue(room > 22 && room < 32, "a plain man's goods: " + room);   // the wiki says about 27
        Character strong = Character.sample("Ox");
        strong.base[Rules.S] = 10;
        assertTrue(Kit.room(strong, 1) > 1.7 * room, "a strong one brings more: " + Kit.room(strong, 1));
        assertTrue(Rules.marchKg(plain.capacityKg()) < plain.capacityKg() / 2, "his limit is what he moves under, not walks all day");
    }

    @Test
    void whoCarriesMoreEatsMore() {
        assertEquals(Caravans.KEEP_FOOD, Caravans.keepFood(0), 1e-9);
        assertEquals(Caravans.KEEP_FOOD, Caravans.keepFood(25), 1e-9);
        double full = Caravans.keepFood(Rules.marchLoad(20));
        assertTrue(full > 1.1 * Caravans.KEEP_FOOD && full < 1.3 * Caravans.KEEP_FOOD, "" + full);
        assertEquals(30, Caravans.pack(160, 100, 2), 1e-9, "the animals first");
        double each = Kit.room(plugin, "Watch", null, 1), plain = Kit.room(plugin, "", null, 1);
        assertEquals(2 * each + plain, Caravans.backs("Watch", 2, 1, null), 1e-9, "the hired man is a plain one");
        assertEquals(Kit.own(sb, 1), Caravans.own("Watch", 1, 0, null), 1e-9);
    }

    @Test
    void theArmsAreInTheLoad() {
        arsenal(4, 4);
        Kit.Order o = new Kit.Order();
        double bare = Kit.room(sb, Kit.arms(plugin.base, sb, o));
        o.gun = design(GUN).key(); o.set = SUIT;
        double heavy = Kit.room(sb, Kit.arms(plugin.base, sb, o));
        double kg = Items.kg(Items.madeId(design(GUN))) + 10;
        assertTrue(bare - heavy > kg - 1 && bare - heavy < kg + 2, "a rifle, its rounds and 10 kg of armour less: " + bare + " " + heavy);
        Kit.Held h = Kit.draw(plugin.base, o, 2);
        assertEquals(heavy, Kit.room(sb, Kit.arms(sb, h, 2)), 0.3, "what they hold weighs what the order said");
        assertEquals((bare + heavy) / 2, Kit.room(sb, Kit.arms(sb, h, 4)), 0.3, "two of four with it");
    }

    // ------------------------------------------------------------------ the store
    @Test
    void theGuardsHaveTheirKitWhileTheyStandGuard() {
        arsenal(3, 2);
        int all = parts();
        double before = Raids.ours(plugin);
        assertTrue(plugin.armed(g), "they stand guard");
        assertTrue(Kit.set(plugin, g, Kit.GUARDS, design(GUN).key(), SUIT).startsWith("Guards of Watch: Hunting rifle, Combat Armor"));
        assertEquals(3, g.guardKit.guns, "as many as the store arms");
        assertEquals(2, g.guardKit.sets);
        assertTrue(g.guardKit.rounds >= 3 * Locals.ROUNDS);
        assertTrue(parts() < all);
        assertTrue(Raids.ours(plugin) > 1.3 * before, "the raiders see it: " + before + " " + Raids.ours(plugin));
        assertFalse(Kit.tick(pop, plugin.base), "nothing moves by itself");
        g.doing.put("Guarding", 1);
        assertTrue(Kit.tick(pop, plugin.base));
        assertEquals(1, g.guardKit.guns);
        assertEquals(1, g.guardKit.sets);
        Kit.set(plugin, g, Kit.GUARDS, "", "");
        assertNull(g.guardKit);
        assertEquals(all, parts(), "all of it back");
        // saved with the group
        Kit.set(plugin, g, Kit.GUARDS, Kit.BEST, null);
        com.google.gson.Gson js = new com.google.gson.GsonBuilder().serializeSpecialFloatingPointValues().create();
        Population.Group again = js.fromJson(js.toJson(g), Population.Group.class);
        assertEquals(GUN, again.guardKit.weapon().name);
        assertEquals(Kit.BEST, Kit.order(again, Kit.GUARDS).gun);
        assertEquals("", Kit.order(again, Kit.CREWS).gun);
    }

    @Test
    void aGunWithoutRoundsIsNotGiven() {
        stock(design(GUN), 3);
        Kit.set(plugin, g, Kit.GUARDS, design(GUN).key(), null);
        assertNull(g.guardKit);
        assertEquals(0, new Kit.Held().loaded());
    }

    @Test
    void aCrewDrawsItsKitAndBringsItHome() throws Exception {
        Travel.map.kinds.clear();
        arsenal(4, 4);
        int all = parts();
        Kit.set(plugin, g, Kit.CREWS, design(GUN).key(), SUIT);
        assertEquals(all, parts(), "drawn when they set out");
        WorldMap.Place far = Crews.places().stream().filter(q -> Crews.km(q) > 5).findFirst().orElseThrow();
        assertFalse(Crews.send(plugin, "Watch", 3, far.name(), "scavenge", 1).startsWith("!"));
        Crews.Crew c = Crews.crews.get(0);
        assertEquals(3, c.kit.guns);
        assertEquals(3, c.kit.sets);
        assertTrue(parts() < all);
        assertTrue(Kit.armed(g));
        double strong = Kit.harm(pop, sb, c.members, c.kit), bare = Kit.harm(pop, sb, c.members, null);
        assertEquals(3 * Crews.harm(sb, null), bare, 1e-9);
        assertTrue(strong > 1.5 * bare, strong + " against " + bare);
        assertTrue(Crews.canBring(c, 20) < 3 * Kit.room(plugin, "Watch", null, 1), "they bring less for it");
        c.out = c.work = c.back = 0;
        c.carried.clear();
        Crews.advance(plugin, 1, new Random(1));
        assertTrue(Crews.crews.isEmpty());
        assertEquals(all, parts(), "home, and its things in the store");
    }

    @Test
    void aLostFightLeavesTheDeadMensThings() {
        Kit.Held h = new Kit.Held();
        h.gun = design(GUN).key(); h.guns = 4; h.rounds = 180; h.gunCond = 90; h.set = SUIT; h.sets = 4; h.setCond = 90;
        Kit.fought(h);
        assertEquals(180 - 4 * Kit.FIGHT_ROUNDS, h.rounds);
        assertEquals(88, h.gunCond, 1e-9);
        Kit.lost(h, 1, 4);
        assertEquals(3, h.guns);
        assertEquals(3, h.sets);
        assertEquals(90, h.rounds);
        h.rounds = 20;
        assertEquals(1, h.loaded(), "three guns, rounds for one");
        assertEquals(GUN, Kit.given(with(h), 0).gun().name);
        assertNull(Kit.given(with(h), 1).gun());
        assertEquals(SUIT, Kit.given(with(h), 1).set());
        Kit.lost(h, 4, 4);
        assertTrue(h.empty());
    }

    private Population.Group with(Kit.Held h) { Population.Group x = new Population.Group(); x.guardKit = h; return x; }

    @Test
    void aCaravanTakesItsKitToo() {
        Travel.map.kinds.clear();
        arsenal(2, 0);
        int all = parts();
        Kit.set(plugin, g, Kit.CARAVANS, design(GUN).key(), null);
        Caravans.create(plugin, "Short", "Watch", List.of("Roadside"), 2, 0, 1);
        Caravans.advance(plugin, 1, new Random(1));
        Caravans.Trip t = Caravans.tripOf(Caravans.route("Short"));
        assertEquals(2, t.kit.guns);
        assertTrue(Caravans.capacity(t) < 2 * Kit.room(plugin, "Watch", null, 1));
        assertTrue(Caravans.strength(plugin, t, new Random(1)) > 2 * Crews.harm(sb, null));
        Caravans.home(plugin, t);
        assertEquals(all, parts());
    }

    // ------------------------------------------------------------------ who plays a guard, the page
    @Test
    void whoPlaysAGuardHasHisKit() {
        arsenal(5, 5);
        int all = parts();
        Kit.set(plugin, g, Kit.GUARDS, design(GUN).key(), SUIT);
        PlayerMock p = made("Eda");
        Locals.One o = Locals.free(pop).get(0);
        assertTrue(o.guard());
        assertTrue(Locals.take(plugin, p, o).startsWith("You play"));
        assertTrue(java.util.Arrays.stream(p.getInventory().getContents()).anyMatch(i -> i != null && Items.made(Items.id(i)) != null && Items.made(Items.id(i)).name.equals(GUN)), "his own rifle");
        assertEquals(SUIT, Items.worn(p.getInventory().getChestplate()).set());
        assertEquals(4, g.guardKit.guns);
        assertEquals(4, g.guardKit.sets);
        Locals.back(plugin, p, false);
        Kit.tick(pop, plugin.base);
        assertEquals(5, g.guardKit.guns, "given out again");
        assertEquals(5, g.guardKit.sets);
        Kit.set(plugin, g, Kit.GUARDS, "", "");
        assertEquals(all, parts());
    }

    @Test
    void thePageChoosesFromTheStore() {
        arsenal(3, 3);
        PlayerMock p = player(0, 0, true);
        Menus.group(p, "Watch");
        click("Equipment");
        String text = page().text();
        assertTrue(text.contains("a plain man walks all day under 4"), text);
        assertTrue(text.contains("Guards: their own pistols, their own clothes. 5 on guard"), text);
        click("Guards: the gun");
        click(GUN);
        assertEquals(3, g.guardKit.guns);
        assertTrue(page().text().contains("3 have the gun, "), page().text());
        click("Crews outside: the armour");
        click(SUIT);
        assertEquals(SUIT, Kit.order(g, Kit.CREWS).set);
        assertTrue(Kit.suits(plugin.base, "").contains(SUIT));
        assertFalse(Kit.suits(plugin.base, "").stream().anyMatch(s -> Data.ARMOUR.get(s).powerArmour()));
        assertEquals("none now", Kit.gunTip(plugin.base, Kit.BEST), "all three are out");
    }
}
