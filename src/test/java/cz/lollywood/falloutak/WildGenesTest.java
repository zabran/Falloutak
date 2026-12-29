package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** TODO 116: the genes of animals and plants, read, put into a herd, eaten ({@link WildGenes}). */
class WildGenesTest extends MockGame {
    @BeforeEach
    void up2() { down2(); }

    @AfterEach
    void down2() {
        plugin.base.bank.clear(); plugin.base.genePool.clear(); plugin.base.tasted.clear(); plugin.production.herdGenes.clear();
        for (String c : List.of("gene-extraction", "genes-of-animals-and-plants", "genes-for-a-whole-herd")) plugin.production.research.remove(c);
        for (int t = 1; t <= 4; t++) for (int r = 1; r <= 4; r++) plugin.base.takeUnits("Livestock", t, r, plugin.base.count("Livestock", t, r));
    }

    private void research(String card) { Research.Card c = Research.CARDS.values().stream().filter(x -> x.name.equals(card)).findFirst().orElseThrow(); Research.project(plugin.production, c).status = "done"; }

    @Test
    void theKindsKeepTheLawOfTheGenes() {
        assertTrue(WildGenes.POOLS.size() > 40);
        for (WildGenes.Pool p : WildGenes.POOLS.values()) {
            assertEquals(p.genes().size(), p.all().size(), p.key() + ": every gene is one of the bank's");
            if (!p.designed()) assertTrue(p.all().stream().allMatch(g -> g.tierNo() <= 3), p.key() + ": T4 only designed before the war");
            assertFalse(p.gifts().isEmpty(), p.key());
            assertFalse(p.drawbacks().isEmpty(), p.key() + ": the good and the bad");
            for (int i = 0; i < 20; i++) {
                List<String> one = WildGenes.draw(p, new Random(i));
                Set<String> slots = new HashSet<>();
                for (String g : one) assertTrue(slots.add(Data.GENES.get(g).key()), p.key() + ": one gene a slot");
                assertTrue(one.size() >= 5 && one.size() <= 14, p.key() + ": " + one.size());
            }
        }
        for (String f : Taming.INTO.keySet()) assertNotNull(WildGenes.ofFoe(f), f + " can be tamed, so it has genes");
    }

    /** The 248th: *"It makes very little sense for them to have human genes. I would recommand about 100 of them or more."* */
    @Test
    void theirGenesAreTheirOwn() {
        assertTrue(Data.WILD.size() >= 100, "" + Data.WILD.size());
        Set<String> had = new HashSet<>();
        for (WildGenes.Pool p : WildGenes.POOLS.values()) {
            long own = p.genes().stream().filter(Data.WILD::contains).count();
            assertTrue(own >= 4, p.key() + ": " + own + " of its own, the rest the bank's older ones of a beast");
            for (String person : List.of("Red-haired", "Myopic", "Milk-intolerant", "Bright", "Tall", "Mild FAAH", "Heavy muscle", "Calm")) assertFalse(p.genes().contains(person), p.key() + ": " + person);
            had.addAll(p.genes());
        }
        for (String g : Data.WILD) {
            assertTrue(had.contains(g) || Data.GENES.get(g).real().equals("the white lion's"), g + ": from somebody");
            assertFalse(plugin.base.banks(g), g + ": not in the bank at the start");
        }
        for (int i = 0; i < 200; i++) for (String g : WildGenes.human(new Random(i))) assertFalse(Data.WILD.contains(g), "a man with " + g);
        for (int i = 0; i < 300; i++) assertFalse(Data.WILD.contains(Chests.gene(2 + i % 3, List.of(), new Random(i))), "a pre-war therapy");
    }

    @Test
    void whereItLivedAddsToItsGenes() {
        assertEquals(0, WildGenes.mutations("boar", 0));
        assertEquals(0, WildGenes.mutations("boar", 1));
        assertEquals(1, WildGenes.mutations("boar", 2));
        assertEquals(2, WildGenes.mutations("boar", 3));
        assertEquals(3, WildGenes.mutations("trhac", 3), "a kind radiation has changed");
        List<String> one = WildGenes.draw(WildGenes.POOLS.get("boar"), new Random(3));
        int n = 0;
        for (int i = 0; i < 50; i++) for (Data.Recipe r : WildGenes.changed(one, 2, new Random(i))) { n++; assertNotNull(r.build()); assertTrue(one.contains(r.base)); assertTrue(r.build().name().contains(" M1")); }
        assertTrue(n > 60 && n <= 100, "nearly all of them take: " + n);
    }

    @Test
    void aSampleIsReadAtTheBankOnceTheResearchIsDone() {
        PlayerMock p = player(0.5, 0.5, false);
        String id = "body:Tissue sample|Wild boar" + WildGenes.mark("boar", false, 3, 77), man = "body:Tissue sample|Raider" + WildGenes.mark("raider", true, 0, 5), old = "body:Tissue sample|Wild boar";
        assertEquals("Tissue sample (Wild boar)", Items.title(id), "its marks are not for people");
        for (String s : List.of(id, man, old)) p.getInventory().addItem(Items.make(s, 1));
        assertTrue(WildGenes.read(p, id).contains(WildGenes.ANIMALS));
        assertTrue(WildGenes.read(p, man).contains("Gene extraction"));
        assertTrue(WildGenes.read(p, old).startsWith("!"));
        Works.bank(p);
        research(WildGenes.ANIMALS);
        research("Gene extraction");
        String r = WildGenes.read(p, id);
        assertFalse(r.startsWith("!"), r);
        assertFalse(Items.has(p, id));
        assertFalse(plugin.base.bank.isEmpty());
        assertFalse(plugin.base.genePool.isEmpty(), "it lived on heavy ground: " + r);
        assertTrue(plugin.base.tasted.contains("boar"));
        assertFalse(WildGenes.read(p, man).startsWith("!"));
        assertTrue(WildGenes.human(new Random(1)).size() > 10, "a man has one in most slots");
    }

    @Test
    void theMoreHeadsTheMoreIsFound() {
        WildGenes.Pool dog = WildGenes.POOLS.get("dog");
        plugin.base.addUnits("Livestock", 2, 2, 1, List.of("Dogs"));
        assertEquals(1, WildGenes.heads(plugin.base, dog));
        int one = WildGenes.herd(plugin.base, dog, 1).size();
        assertTrue(WildGenes.herd(plugin.base, dog, 1).isEmpty(), "the same head has the same genes");
        assertFalse(WildGenes.herd(plugin.base, dog, 20).isEmpty(), "others have others");
        assertTrue(one > 0);
        assertTrue(WildGenes.had(plugin.base, dog));
        assertFalse(WildGenes.had(plugin.base, WildGenes.POOLS.get("tiger")));
        WildGenes.had(plugin.base, "tigers");
        assertTrue(WildGenes.had(plugin.base, WildGenes.POOLS.get("tiger")));
    }

    @Test
    void aGeneDoesToAHerdWhatItsNumbersSay() {
        WildGenes.Line m = WildGenes.Line.of(List.of(Data.gene("Double muscle"))), t = WildGenes.Line.of(List.of(Data.gene("Thrifty"))), b = WildGenes.Line.of(List.of(Data.gene("Booroola"))), h = WildGenes.Line.of(List.of(Data.gene("Strong immunity")));
        assertEquals(1.2, m.meat(), 1e-9);
        assertTrue(m.feed() > 1, "its load is eaten");
        assertTrue(t.feed() < 0.7, "" + t.feed());
        assertEquals(1.5, b.young(), 1e-9);
        assertEquals(0.3, h.proof(), 1e-9);
        assertTrue(WildGenes.Line.of(List.of()).plain());
        assertTrue(m.text().contains("meat +20 %"), m.text());
        plugin.base.addUnits("Livestock", 3, 2, 10, List.of("Cattle"));
        double feed = Production.herdFeed(plugin.base, "Pens", 3), water = Production.herdWater(plugin.base, "Pens");
        String r = WildGenes.finish(plugin.production, plugin.base, "3|2", "Thrifty", 300, null, new Random(1));
        assertTrue(r.contains("sure"), r);
        assertEquals(feed * t.feed(), Production.herdFeed(plugin.base, "Pens", 3), 1e-6);
        assertEquals(water * t.water(), Production.herdWater(plugin.base, "Pens"), 1e-6);
        assertTrue(WildGenes.finish(plugin.production, plugin.base, "3|2", "Double muscle", 300, null, new Random(1)).contains("sure"));
        assertEquals(2, plugin.production.herdGenes.get("3|2").size());
        WildGenes.finish(plugin.production, plugin.base, "3|2", "Lean muscle", 300, null, new Random(1));
        assertEquals(List.of("Thrifty", "Lean muscle"), plugin.production.herdGenes.get("3|2"), "one gene a slot");
        assertFalse(WildGenes.lines(plugin.production, plugin.base).isEmpty());
        assertEquals("no herd named: nothing changed", WildGenes.finish(plugin.production, plugin.base, "", "", 300, null, new Random(1)));
    }

    @Test
    void aPoorGeneticistWastesItOrSpoilsTheHerd() {
        int took = 0, wasted = 0, astray = 0;
        for (int i = 0; i < 400; i++) {
            plugin.production.herdGenes.clear();
            String r = WildGenes.finish(plugin.production, plugin.base, "3|1", "Thrifty", 100, null, new Random(i));
            if (r.contains("astray")) { astray++; assertTrue(plugin.production.herdGenes.get("3|1").get(0).startsWith("Thrifty M1"), r); }
            else if (r.contains("wasted")) { wasted++; assertTrue(plugin.production.herdGenes.isEmpty()); }
            else took++;
        }
        assertEquals(Character.therapyChance(100, 1, 2, 0) * 4, took, 45);
        if (took < 400) assertTrue(wasted > astray, wasted + " " + astray);
        int hard = 0;
        for (int i = 0; i < 400; i++) if (WildGenes.finish(plugin.production, plugin.base, "3|1", "Double muscle", 60, null, new Random(i)).contains("astray")) hard++;
        assertTrue(hard > 20, "a T3 gene by a beginner: " + hard);
    }

    @Test
    void itsYoungAndItsMeatComeOutOfTheRuns() {
        Production.Building pens = plugin.production.place("Pens", 3, new java.util.StringJoiner(""));
        pens.careShort = 0;
        assertEquals(WildGenes.Line.PLAIN, WildGenes.herd(plugin.production, 3, 1));
        plugin.production.herdGenes.put("3|1", new java.util.ArrayList<>(List.of("Booroola", "Double muscle")));
        WildGenes.Line l = WildGenes.herd(plugin.production, 3, 1);
        assertEquals(1.5, l.young(), 1e-9);
        assertEquals(1.2, l.meat(), 1e-9);
        plugin.production.herdGenes.put("2|2", new java.util.ArrayList<>(List.of("Thick hide", "Double muscle")));
        Production.Beast b = new Production.Beast();
        b.kind = "Dogs";
        Battle.Target t = Training.figure(b, "Rex", new Random(1)), plain;
        plugin.production.herdGenes.clear();
        plain = Training.figure(b, "Rex", new Random(1));
        assertTrue(t.maxDmg > plain.maxDmg);
        assertTrue(t.dr > plain.dr, t.dr + " " + plain.dr);
        plugin.production.buildings.remove(pens);
    }

    @Test
    void heIsWhatHeEats() {
        PlayerMock p = player(0.5, 0.5, false);
        Character c = plugin.character(p);
        WildGenes.Pool tiger = WildGenes.POOLS.get("tiger");
        int s = c.attr(Rules.S, true);
        String r = WildGenes.eat(c, tiger, "Pounce", new Random(2));
        assertTrue(r.contains("for good, and with it"), r);
        assertEquals(s + 1, c.attr(Rules.S, true));
        assertEquals(2, c.therapies.stream().filter(t -> t.hours == 0).count());
        assertTrue(tiger.drawbacks().stream().anyMatch(g -> c.therapies.stream().anyMatch(t -> t.gene.equals(g.name()))));
        assertTrue(WildGenes.eat(c, tiger, "Fur", new Random(2)).startsWith("!"));
        CapersTest.hold(c, "arag");
        plugin.base.tasted.add("tiger");
        WildGenes.meal(p, c, Achievements.find(c, "you-are-what-you-eat"), () -> Works.bank(p));
        click("tiger");
        click("Claws (T3)");
        assertTrue(c.therapies.stream().anyMatch(t -> t.gene.equals("Claws")));
    }

    @Test
    void theCardsGoByBothSciences() {
        for (String n : List.of(WildGenes.ANIMALS, WildGenes.HERDS)) {
            Research.Card c = Research.CARDS.values().stream().filter(x -> x.name.equals(n)).findFirst().orElseThrow();
            assertEquals("Animal genetics", c.science);
        }
        Character c = Character.sample("Both");
        assertEquals(c.skill("Medicine") / 2 + c.skill("Biology") / 2 + 15, c.skill("Animal genetics"), 1e-9);
        assertEquals("Animal genetics", Production.RECIPES.get(WildGenes.JOB).skill);
        assertThrows(IllegalArgumentException.class, () -> c.skill("no such skill"));
    }
}
