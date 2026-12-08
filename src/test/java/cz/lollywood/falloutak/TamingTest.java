package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * RULED 12-08 (7), Marek: *"Please look for the wild animals, all of them should be possible to tame."* · *"they may need genetic checks
 * to stay balanced ... or maybe they are actually made to not live long in case they get away from researchers (so self-destruct unless
 * treated properly). I would say their building need electronics to make and maintanance requires electricity + some amount of T4
 * medicine."*
 */
class TamingTest extends MockGame {

    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); }

    /** Every animal of the arena is tamable, but people, machines, the sapient, a colony or swarm, the tick and the lone hornet. */
    @Test
    void everyWildAnimalHasItsRowAndItsNameIsALivestockName() {
        List<String> never = List.of("ticks", "hornets", "swarms", "bats", "bees", "bee_queen", "bee_drones", "jozin", "myvalove", "dreamfrog");
        List<String> missing = new ArrayList<>();
        for (Arena.Foe f : Arena.FOES.values()) {
            if (Loot.PEOPLE.contains(f.key()) || f.machine() || f.drone() != null || never.contains(f.key()) || f.key().startsWith("jozin")) continue;
            if (!Taming.tamable(f.key())) missing.add(f.key());
        }
        assertTrue(missing.isEmpty(), "every wild animal can be tamed: " + missing);
        for (String k : never) assertFalse(Taming.tamable(k), k);
        for (Taming.Into in : Taming.INTO.values()) {
            Production.Named n = Production.TYPES.get("Livestock").items.stream().filter(x -> x.name.equals(in.name())).findFirst().orElse(null);
            assertNotNull(n, in.name() + " is a Livestock name");
            assertEquals(in.tier(), n.tier, in.name());
            assertEquals(in.rarity(), n.rarity, in.name());
        }
        // the farm kinds into their stock; the genetically modified only at Tier IV (07c §1)
        assertEquals(new Taming.Into("Horses", 3, 2), Taming.into("horses"));
        assertEquals(new Taming.Into("Wild boar", 3, 1), Taming.into("boar"), "12-08 (8): taming is not domestication: never pigs");
        assertEquals("Deer", Taming.into("roe").name());
        assertEquals(new Taming.Into("Wolves", 2, 2), Taming.into("wolves"), "wolves beside the dogs, the same guard's row");
        assertEquals("Pigs", Taming.into("pigs").name(), "a feral pig is a pig gone wild: tamed back");
        for (String k : List.of("deer2", "copperfox", "lockraccoon", "eagleowl", "spider", "hound_hell", "guardgeese"))
            assertEquals(4, Taming.into(k).tier(), k);
        for (String k : List.of("radmie", "tigers", "trhac", "krtek", "ropak")) assertEquals(3, Taming.into(k).tier(), k);
    }

    /** RULED 12-02 (4): the stronger, the harder: caught and tamed by its kill XP's need. */
    @Test
    void theStrongerTheHarderToCatchAndTame() {
        assertEquals(Rules.tameNeed(Arena.xpOfKey("horses")), Taming.need("horses"));
        assertTrue(Taming.need("tigers") > Taming.need("horses"), "a tiger harder than a horse");
        assertTrue(Taming.need("horses") > Taming.need("roe"), "a horse harder than a roe deer");
        assertTrue(Taming.need("trhac") > Taming.need("wolves"));
    }

    @Test
    void aFeralHorseCaughtAtAMeetingTamedIntoTheBigStock() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        plugin.production.bound.clear();
        int need = Taming.need("horses");
        int k = Rules.skillIndex("Survival");
        while (Math.round(c.skill("Survival")) >= need) c.points[k]--;
        Travel.Met m = new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("creature:horses"), "sight", 6), true);
        assertEquals("horses", Taming.meetingKey(m));
        List<Ui.Btn> b = new ArrayList<>();
        Taming.buttons(plugin, p, m, b);
        assertEquals(1, b.size(), "its button at the meeting");
        Travel.scene.add(m);
        String r = Taming.katch(plugin, p, m);
        assertTrue(r.contains("< " + need), r);
        assertTrue(plugin.production.bound.isEmpty());
        assertFalse(Travel.scene.contains(m), "one try: the rest run");
        while (Math.round(c.skill("Survival")) < need) c.points[k]++;
        Travel.scene.add(m);
        r = Taming.katch(plugin, p, m);
        assertEquals(1, plugin.production.bound.size(), r);
        assertEquals("Feral horse", plugin.production.bound.get(0).name);
        assertEquals(1, Taming.actions(plugin, p).size(), "its button in the Actions menu");
        // tamed: Biology against the same need, a check
        int before = plugin.base.count("Livestock", 3, 2);
        r = Taming.tame(plugin.production, plugin.base, 0, need - 1);
        assertTrue(r.contains("will not take to you"), r);
        assertEquals(1, plugin.production.bound.size(), "still bound");
        r = Taming.tame(plugin.production, plugin.base, 0, need);
        assertTrue(r.contains("Horses"), r);
        assertEquals(before + 1, plugin.base.count("Livestock", 3, 2));
        assertTrue(plugin.base.unlockedName("Horses"), "the horse's name opened by the taming");
        assertTrue(plugin.production.bound.isEmpty());
        assertTrue(Taming.actions(plugin, p).isEmpty());
    }

    /** RULED 12-08 (8): the big beasts are the big prizes: the Trhač's pollen, bristles and rapeseed oil, the Ropák's diesel. */
    @Test
    void theBigBeastsAreTheBigPrizes() {
        Production.Recipe tr = ProductionTest.recipe("harvest-a-trha");
        assertEquals("Harvest a Trhač", tr.name);
        assertEquals(List.of("Trhač"), tr.inputs.get(0).items);
        assertTrue(tr.inputs.get(0).tool, "it lives and grows them again");
        assertEquals(List.of("Trhač pollen", "Trhač bristles", "Rapeseed oil"), tr.makes.stream().map(m -> m.items.get(0)).toList());
        Production.Recipe ro = ProductionTest.recipe("feed-a-rop-k-scrap-plastics");
        assertEquals(List.of("Ropák"), ro.inputs.get(0).items);
        assertEquals("Fuel", ro.makes.get(0).type);
        assertEquals(3, ro.makes.get(0).tier, "advanced fuel: Tier III, as biodiesel");
        assertEquals(List.of("Ropák diesel"), ro.makes.get(0).items);
        Production.Recipe bd = ProductionTest.recipe("make-biodiesel-from-rapeseed-oil");
        assertEquals("Biodiesel", bd.research);
        assertEquals(List.of("Rapeseed oil"), bd.inputs.get(0).items);
        assertEquals(List.of("Biodiesel"), bd.makes.get(0).items);
    }

    /** RULED 12-08 (8): bare-handed the catch is really hard; a lasso, a net or bolas make it 60 % (Throwing or Survival). */
    @Test
    void aLassoANetOrBolasMakeTheCatchPossible() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        plugin.production.bound.clear();
        int bare = Taming.catchNeed("horses", false), gear = Taming.catchNeed("horses", true);
        assertEquals(Taming.need("horses"), bare);
        assertEquals(Math.round(bare * 0.6), gear);
        assertNotNull(Arena.FOES.get("horses"));
        for (String w : List.of("Lasso", "Boomerang")) assertNotNull(Battle.GEAR.get(w), w + " is a weapon");
        assertEquals("body", Battle.GEAR.get("Lasso").entangle, "it holds the body, as the net");
        assertTrue(Battle.GEAR.get("Lasso").range > Battle.GEAR.get("Net").range, "farther than a net");
        int s = Rules.skillIndex("Survival"), th = Rules.skillIndex("Athletics");   // Throwing = Athletics (a combo)
        while (Math.round(c.skill("Survival")) >= gear) c.points[s]--;
        while (Math.round(Battle.weaponSkill(c, "Throwing")) < gear) c.points[th]++;
        Travel.Met m = new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("creature:horses"), "sight", 6), true);
        Travel.scene.add(m);
        assertNull(Taming.gear(p));
        String r = Taming.katch(plugin, p, m);
        assertTrue(r.contains("bare-handed") && r.contains("breaks away"), r);
        Production.Design lasso = Production.design("Throwing weapons", "Lasso");
        assertNotNull(lasso);
        p.getInventory().addItem(Items.make(Items.madeId(lasso), 1));
        assertEquals("Lasso", Taming.gear(p));
        Travel.scene.add(m);
        r = Taming.katch(plugin, p, m);
        assertTrue(r.startsWith("Throwing") && r.contains("with your lasso"), r);
        assertEquals(1, plugin.production.bound.size(), r);
    }

    /** RULED 12-08 (8): a very high Biology tames an animal in the fight: it turns on its own, then goes to the base. */
    @Test
    void aVeryHighBiologyTamesAnAnimalInTheFight() {
        PlayerMock a = player();
        Character c = plugin.character(a);
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("creature:wolves"), "fight", 1), true));
        Travel.sceneTerrain = "field";
        String r = Travel.battleMap(plugin, a, Arena.Mode.TALK);
        assertFalse(r.startsWith("!"), r);
        Battle.State s = plugin.battle.state(a);
        java.util.UUID u = s.fight.targets.keySet().iterator().next();
        Battle.Target t = s.fight.targets.get(u);
        assertEquals("wolves", t.foe);
        server.getEntity(u).teleport(a.getLocation().clone().add(2, 0, 0));
        assertEquals(List.of(u), plugin.battle.tamableNear(a, s));
        int need = Taming.fightNeed("wolves");
        assertEquals(Taming.need("wolves") + Taming.FIGHT_MARGIN, need);
        int k = Rules.skillIndex("Biology");
        while (Math.round(c.skill("Biology")) >= need) c.points[k]--;
        int ap = s.ap;
        r = plugin.battle.tameInFight(a, u);
        assertTrue(r.startsWith("!") && r.contains("too wild in a fight"), r);
        assertEquals(ap, s.ap, "no AP for a try beyond him");
        assertFalse(t.ally);
        while (Math.round(c.skill("Biology")) < need) c.points[k]++;
        int before = plugin.base.count("Livestock", 2, 2);
        r = plugin.battle.tameInFight(a, u);
        assertTrue(r.contains("turns on its own"), r);
        assertTrue(t.ally && t.tamed && t.paid);
        assertEquals(Npcs.group(Npcs.Side.PARTY), t.group, "it fights for the party, against its own");
        assertTrue(s.fight.over, "the last enemy tamed: the fight is over");
        assertEquals(before + 1, plugin.base.count("Livestock", 2, 2), "it went to the base");
        assertTrue(plugin.base.unlockedName("Wolves"));
    }

    /** RULED 12-08 (8): a big beast trained to fight walks beside its trainer and comes into each fight on his side; fallen, it is gone. */
    @Test
    void aTrainedWarBeastFightsBesideItsTrainer() {
        PlayerMock a = player();
        Character c = plugin.character(a);
        assertTrue(Taming.trainable(plugin.base).isEmpty(), "none tamed yet");
        plugin.base.addUnits("Livestock", 3, 3, 1, List.of("Trhač"));
        assertEquals(List.of("Trhač"), Taming.trainable(plugin.base));
        int need = Taming.trainNeed("Trhač");
        assertEquals(Taming.need("trhac") + Taming.TRAIN_MARGIN, need);
        assertEquals(Integer.MAX_VALUE, Taming.trainNeed("Ropák"), "the Ropák makes diesel, not war");
        int k = Rules.skillIndex("Biology");
        while (Math.round(c.skill("Biology")) >= need) c.points[k]--;
        assertTrue(Taming.trainAndTake(plugin.base, a, "Trhač", c.skill("Biology")).startsWith("!"));
        while (Math.round(c.skill("Biology")) < need) c.points[k]++;
        String r = Taming.trainAndTake(plugin.base, a, "Trhač", c.skill("Biology"));
        assertTrue(r.contains("walks beside you"), r);
        assertEquals(List.of("Trhač"), Taming.leads(a));
        assertEquals(0, plugin.base.count("Livestock", 3, 3), "out of the base, with him");
        assertEquals("War Trhač (alive)", Items.title(Taming.BEAST + "Trhač"));
        // a fight: it comes along on his side
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("creature:wolves"), "fight", 1), true));
        Travel.sceneTerrain = "field";
        r = Travel.battleMap(plugin, a, Arena.Mode.TALK);
        assertFalse(r.startsWith("!"), r);
        Battle.State s = plugin.battle.state(a);
        Battle.Target beast = s.fight.targets.values().stream().filter(x -> a.getUniqueId().equals(x.beastOf)).findFirst().orElseThrow();
        assertEquals("trhac", beast.foe);
        assertTrue(beast.ally && beast.paid);
        assertEquals(Npcs.group(Npcs.Side.PARTY), beast.group);
        // it falls, the wolves are beaten: its lead is gone
        beast.dead = true;
        for (Battle.Target x : s.fight.targets.values()) if (!x.ally) { x.dead = true; x.hp = -20; }
        assertTrue(plugin.battle.checkOver(a, s, c));
        assertTrue(Taming.leads(s.saved).isEmpty(), "fallen: gone from his gear");
        server.getScheduler().performTicks(100);
        assertNull(plugin.battle.state(a), "the fight over, his own gear back");
        assertTrue(Taming.leads(a).isEmpty(), "fallen: gone");
        // sent home: back into the base
        plugin.base.addUnits("Livestock", 3, 3, 1, List.of("Trhač"));
        Taming.trainAndTake(plugin.base, a, "Trhač", c.skill("Biology"));
        assertEquals("Your war trhač goes back to the base.", Taming.sendHome(plugin.base, a, "Trhač"));
        assertEquals(1, plugin.base.count("Livestock", 3, 3));
    }

    /** The geese, frogs and bees keep their own ways; a hostile meeting is fought, not caught. */
    @Test
    void theirOwnWaysAndTheFightsKeepTheirButtons() {
        for (String kind : List.of(Geese.KIND, Dream.KIND, "creature:bees")) {
            Travel.Met m = new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get(kind), "sight", 3), true);
            assertNull(Taming.meetingKey(m), kind);
        }
        Travel.Met fight = new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("creature:wolves"), "hostile", 3), true);
        assertNull(Taming.meetingKey(fight), "a hostile pack is fought (a dart, a surrender: taken alive on the field)");
    }

    /** The field: one asleep from a dart goes to the base bound. */
    @Test
    void takenAliveOnTheFieldItGoesToTheBaseBound() {
        PlayerMock p = player();
        plugin.production.bound.clear();
        String r = Taming.bind(plugin.production, "wolves");
        assertTrue(r.contains("Biology " + Taming.need("wolves")), r);
        assertEquals("Wolf", plugin.production.bound.get(0).name);
        assertTrue(Taming.bind(plugin.production, "myvalove").startsWith("!"), "the sapient are never tamed");
        assertEquals("You let the wolf go.", Taming.letGo(plugin.production, 0));
        assertTrue(plugin.production.bound.isEmpty());
        assertNotNull(p);
    }

    /** Two dogs guard what a flock of ten geese does; the night's predators take only the small stock, never the dogs. */
    @Test
    void dogsGuardAndThePredatorsTakeOnlyTheSmallStock() {
        Base base = new Base(null);
        assertEquals(0, Taming.guard(base), 1e-9);
        base.addUnits("Livestock", 2, 2, 1, List.of("Dogs"));
        assertEquals(0.5, Taming.guard(base), 1e-9, "one dog half a guard");
        base.addUnits("Livestock", Geese.TIER, Geese.RARITY, 5, List.of(Geese.NAME));
        assertEquals(1, Taming.guard(base), 1e-9, "a dog and five geese");
        Production open = new Production();
        open.aboveGround = true;
        Base hens = new Base(null);
        hens.addUnits("Livestock", 2, 1, 100);
        hens.addUnits("Livestock", 2, 2, 1, List.of("Dogs"));
        open.advance(24 * 6, 0, hens, new ProductionTest.Crew(), 0);
        assertEquals(99, hens.count("Livestock", 2, 1), "half guarded: one taken in six nights (0.2 a night of 100)");
        assertEquals(1, hens.count("Livestock", 2, 2), "the dog is never prey");
    }

    @Test
    void theTamedKindsRecipes() {
        Production.Recipe big = ProductionTest.recipe("breed-the-big-stock");
        assertSame(big, Production.recipe("breed-pigs-and-cattle"), "an old save's job runs the renamed way");
        assertTrue(big.inputs.get(0).items.contains("Horses"), "the horses breed with the big stock");
        assertFalse(big.makes.get(0).items.contains("Horses"), "the horse's name opens by the taming, not the breeding");
        assertTrue(ProductionTest.recipe("slaughter-big-stock").inputs.get(0).items.contains("Horses"));
        Production.Recipe horse = ProductionTest.recipe("raise-antivenom-in-a-horse");
        Production.Recipe cow = ProductionTest.recipe("raise-antivenom-in-cattle");
        assertEquals("Purified antisera", horse.research);
        assertTrue(horse.inputs.stream().anyMatch(t -> t.tool && t.items.contains("Horses")), "the horse is kept");
        assertTrue(horse.makes.get(0).count > cow.makes.get(0).count, "the world's way: the most a head");
        Production.Recipe deer = ProductionTest.recipe("breed-game-in-an-enclosure");
        assertSame(deer, Production.recipe("breed-deer-in-an-enclosure"), "the old id runs the renamed way");
        assertEquals(List.of("Deer", "Mouflons", "Wild boar"), deer.inputs.get(0).items);
        assertEquals(1, deer.inputs.get(0).rarity, "the enclosure's row, never the big stock");
        assertEquals(30, ProductionTest.recipe("slaughter-enclosure-game").makes.get(0).count, "about a goat (the TTR)");
        assertSame(ProductionTest.recipe("slaughter-enclosure-game"), Production.recipe("slaughter-a-deer"));
        assertEquals(List.of("Dogs", "Wolves"), ProductionTest.recipe("breed-dogs").inputs.get(0).items);
        assertEquals(2, ProductionTest.recipe("breed-dogs").makes.get(0).rarity);
        Production.Recipe milk = ProductionTest.recipe("milk-a-radmie");
        assertEquals(List.of("Radmie venom"), milk.makes.get(0).items);
        assertEquals(4, milk.makes.get(0).count, "12-08 (8): a tonne of snake gives a lot every three weeks");
        assertEquals(6, Arena.FOES.get("radmie").parts().get(0).count(), "its full glands when butchered");
        assertTrue(milk.inputs.get(0).tool, "the Radmie lives");
        assertEquals(List.of("Spider silk"), ProductionTest.recipe("draw-spider-silk").makes.get(0).items);
        // the small stock's runs take only the small stock (R1), never the dogs (R2)
        assertEquals(1, ProductionTest.recipe("slaughter-small-stock").inputs.get(0).rarity);
        assertEquals(1, ProductionTest.recipe("breed-rabbits").inputs.get(0).rarity);
    }

    /** Marek: the gene pens built with electronics; their upkeep power and Tier IV medicine. */
    @Test
    void theGenePensAreBuiltWithElectronicsAndDrawPower() {
        Production.Recipe b = ProductionTest.recipe("build-gene-pens");
        assertEquals("Gene pens", b.builds.kind);
        assertTrue(b.inputs.stream().anyMatch(t -> t.type.equals("Electronics") && t.tier == 3), "electronics to make");
        Production.Kind k = Production.KINDS.get("Gene pens");
        assertTrue(k.power > 0, "electricity");
        assertTrue(k.daily && k.automatic, "every day, whatever runs");
        assertEquals(Production.GENE_PENS, Production.careKind(4));
        assertEquals("Pens", Production.careKind(3));
    }

    /** Undosed (no gene pens, no Tier IV medicine) a genetically modified head lives half a year; dosed it lives. */
    @Test
    void undosedTheyLiveShortDosedTheyLive() {
        Base base = new Base(null);
        base.addUnits("Livestock", Geese.TIER, Geese.RARITY, 26, List.of(Geese.NAME));
        Production pr = new Production();
        List<String> out = new ArrayList<>();
        pr.geneWeek(base, out);
        assertEquals(25, Geese.atBase(base), "no gene pens: 26 × 1/26 a week");
        assertTrue(out.stream().anyMatch(x -> x.contains("no gene pens") && x.contains("1 died")), out.toString());
        // the gene pens and the medicine: 25 heads, 3 doses (10 a dose)
        pr.build("Gene pens", 3, "G");
        base.addUnits("Medicine", 4, 1, 3, List.of("Stimpak"));
        out.clear();
        pr.leashCarry = 0;
        pr.geneWeek(base, out);
        assertEquals(25, Geese.atBase(base), "all dosed: none died");
        assertEquals(0, base.count("Medicine", 4, 0), "three doses taken");
        // the medicine gone: undosed again, under the gene pens
        for (int w = 0; w < 2; w++) pr.geneWeek(base, out);
        assertEquals(24, Geese.atBase(base), "two undosed weeks: 50/26 → one died");
        assertTrue(out.stream().anyMatch(x -> x.contains("no Tier IV medicine")), out.toString());
    }

    /** The genetic checks (the gene pens' care, its power): missed, fewer sound young; none standing, half the young lost. */
    @Test
    void theGeneticChecksKeepTheirYoungSound() {
        Production pr = new Production();
        assertEquals(Production.DRIFT_BARE, pr.geneShort(), 1e-9, "no gene pens: the genes unchecked");
        Production.Building g = pr.build("Gene pens", 3, "G");
        assertEquals(0, pr.geneShort(), 1e-9);
        Base base = new Base(null);
        base.addUnits("Livestock", Geese.TIER, Geese.RARITY, 20, List.of(Geese.NAME));
        base.addUnits("Livestock", 3, 1, 10, List.of("Goats"));
        assertEquals(2.0, Production.careDay(base, "Gene pens"), 1e-9, "an hour for 10 heads");
        assertEquals(2.0, Production.careDay(base, "Pens"), 1e-9, "the goats only");
        g.careNeed = 14;
        g.upkeepDone = pr.upkeep(g);
        List<String> out = new ArrayList<>();
        g.darkDays = 7;
        pr.careWeek(g, base, out);
        assertEquals(1, g.careShort, 1e-9, "a week without power: the checks undone");
        assertTrue(out.get(0).contains("genetic checks missed"), out.toString());
        assertEquals(0, g.darkDays, "counted anew");
        pr.careWeek(g, base, out);
        assertEquals(0, g.careShort, 1e-9, "done and powered");
        assertEquals(10, base.count("Livestock", 3, 1), "the goats are the pens' care, never the gene pens'");
        // the young bred: the guard geese's breeding loses the unchecked share
        g.careShort = 0.5;
        assertEquals(0.5, pr.geneShort(), 1e-9);
    }
}
