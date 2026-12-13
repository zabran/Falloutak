package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 99, the gene bank (Marek 12-11: *"we should have option to extract any genes into the pool. But it should probably need
 * research."*; *"Chlorofil with gen set that can be added to gene bank"*; 12-13, 22nd: *"Please continue with TODO 99."*).
 */
class GeneBankTest extends MockGame {

    @BeforeEach
    void empty() { plugin.base.bank.clear(); plugin.production.research.remove("gene-extraction"); }

    @AfterEach
    void clean() { plugin.base.bank.clear(); plugin.production.research.remove("gene-extraction"); }

    private static String course(int tier) { return Items.storeId("Gene therapy", tier, 1, "Gene therapy (a T" + tier + " gene)"); }

    @Test
    void theStartsGenes() {
        assertTrue(plugin.base.banks("Fashion: elf ears"), "the fashion looks of T1-T2");
        assertTrue(Data.GENES.values().stream().filter(Data.Gene::free).allMatch(g -> plugin.base.banks(g.name())), "the free genes");
        assertFalse(plugin.base.banks("Glamour"), "a T4 look: not at the start");
        assertFalse(plugin.base.banks("Fashion: charming look"), "the T3 look: not at the start");
        assertEquals(List.of("Glamour"), plugin.base.addToBank(List.of("Glamour", "Fashion: hair", "no such gene")), "only what is new");
        assertTrue(plugin.base.banks("Glamour"));
        assertTrue(plugin.base.addToBank(List.of("Glamour")).isEmpty(), "once");
    }

    @Test
    void aGeneSetIsBanked() {
        Data.GeneSet set = Data.SETS.values().stream().filter(s -> s.genes().stream().anyMatch(n -> !plugin.base.banks(n))).findFirst().orElseThrow();
        List<String> added = plugin.base.bankSet(set);
        assertFalse(added.isEmpty());
        assertTrue(set.genes().stream().filter(Data.GENES::containsKey).allMatch(plugin.base::banks), set.name() + ": every gene in the bank");
        assertTrue(Menus.banked(set).isEmpty(), "a second time: nothing new");
    }

    @Test
    void loadingACourse() {
        PlayerMock p = player(0.5, 0.5, false);
        assertTrue(Works.load(p, "Fashion: hair").startsWith("! no Gene therapy course"), "no course");
        p.getInventory().addItem(Items.make(course(1), 1));
        assertFalse(Works.load(p, "Fashion: hair").startsWith("!"));
        assertTrue(Items.has(p, "therapy:Fashion: hair"), "the gene's therapy in the pack");
        assertFalse(Items.has(p, course(1)), "the course used");
        plugin.base.addUnits("Gene therapy", 2, 1, 1);
        assertTrue(Works.load(p, "Fashion: elf ears").contains("from the store"), "a T2 gene: a T2 course from the store");
        assertEquals(0, plugin.base.count("Gene therapy", 2, 1));
        assertTrue(Works.load(p, "Glamour").startsWith("!"), "not banked");
        plugin.base.addToBank(List.of("Glamour"));
        assertTrue(Works.load(p, "Glamour").contains("no Gene therapy course of Tier IV"), "a T4 gene: no course of its tier yet");
        plugin.base.addUnits("Gene therapy", 4, 1, 1);   // 12-13, 24th: *"T3+T4 courses - they should get the researches."*
        assertTrue(Works.load(p, "Glamour").contains("a Tier IV course from the store"), "a T4 gene: a T4 course");
        assertTrue(Items.has(p, "therapy:Glamour"));
        p.getInventory().addItem(Items.make(course(4), 1));
        assertTrue(Works.load(p, "Fashion: charming look").startsWith("!"), "the T3 look: not banked");
        plugin.base.addToBank(List.of("Fashion: charming look"));
        assertTrue(Works.load(p, "Fashion: charming look").contains("a Tier IV course from your pack"), "a T3 gene: a better course serves");
        String organ = Data.GENES.values().stream().filter(g -> g.slot().equals("ORGAN")).findFirst().orElseThrow().name();
        plugin.base.addToBank(List.of(organ));
        assertTrue(Works.load(p, organ).contains("an organ"), "an organ is a graft");
    }

    @Test
    void extractionBanksEveryGene() {
        Data.Template tiefling = Data.TEMPLATES.values().stream().filter(t -> t.genes().stream().anyMatch(g -> !Base.atStart(g) && Data.GENES.containsKey(g.name()))).findFirst().orElseThrow();
        Character d = Character.sample("Tess");
        d.applyTemplate(tiefling.name());
        assertFalse(Menus.extraction());
        List<String> genes = Menus.carried(d);
        assertTrue(genes.stream().anyMatch(n -> !plugin.base.banks(n)), "his template carries genes the bank lacks");
        Research.Project done = new Research.Project();
        done.status = "done";
        plugin.production.research.put("gene-extraction", done);
        assertTrue(Menus.extraction(), "TODO 99: the research opens the whole sample");
        plugin.base.addToBank(genes);
        assertTrue(genes.stream().allMatch(plugin.base::banks));
    }

    @Test
    void theMenu() {
        PlayerMock p = player();
        Works.bank(p);
        assertTrue(page().title().contains("The gene bank"), page().title());
        assertTrue(page().buttons().stream().anyMatch(b -> b.label().startsWith("Look (")), "the fashion looks' slot");
        assertTrue(page().buttons().stream().anyMatch(b -> b.label().startsWith("GM: put a gene")), "the GM's add");
        p.getInventory().addItem(Items.make("geneset:" + Data.SETS.keySet().iterator().next(), 1));
        Works.bank(p);
        Ui.Page after = click("Bank the set: " + Data.SETS.keySet().iterator().next());
        assertTrue(after.title().contains("The gene bank"));
        assertFalse(Items.has(p, "geneset:" + Data.SETS.keySet().iterator().next()), "the set used up");
    }
}
