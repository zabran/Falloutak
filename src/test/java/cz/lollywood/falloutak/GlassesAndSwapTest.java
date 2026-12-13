package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Marek 12-13, 22nd: *"it makes sense to make glasses an item that characters could bring and craft"*, *"yes, it should be an item"*;
 * Research Swap *"should count to checks as well ... every research part should count here."*
 */
class GlassesAndSwapTest extends MockGame {

    private static Character myopic() {
        Character c = Character.sample("Kit");
        Forms.setSlot(c, "Eyes", "Myopic");
        return c;
    }

    @Test
    void glassesAreAGearItemMadeAtAWorkbench() {
        assertTrue(Items.GEAR.contains("Glasses"));
        Production.Recipe r = Production.RECIPES.values().stream().filter(x -> x.name.equals("Grind glasses")).findFirst().orElseThrow();
        assertEquals("Workbench", r.building);
        assertEquals(2, r.tier, "hand-ground lenses: Tier II");
        String[] t = Items.ttrOf("gear:Glasses");
        assertNotNull(t, "a name of a row (the TTR)");
        assertEquals("Gear and tools", t[0]);
        assertEquals("2", t[1]);
        assertEquals("1", t[2]);
    }

    @Test
    void shortSightNeedsThem() {
        Character c = myopic();
        assertTrue(c.myopic());
        assertTrue(c.nearSightedNow(), "no glasses on: -10 beyond " + Character.MYOPIA_RANGE + " blocks");
        c.wearing.add("Glasses");
        assertFalse(c.nearSightedNow());
        assertFalse(Character.sample("Kit").myopic(), "a Human sees far");
    }

    @Test
    void theActionsPutThemOn() {
        PlayerMock p = player(0.5, 0.5, false);
        Character c = plugin.character(p);
        p.getInventory().addItem(Items.make("gear:Glasses", 1));
        Menus.actions(p);
        click("Put on the glasses");
        assertTrue(c.wearing.contains("Glasses"));
        click("Take off the glasses");
        assertFalse(c.wearing.contains("Glasses"));
    }

    @Test
    void spokeBringsHisPair() {
        PlayerMock p = player(0.5, 0.5, false);
        Character c = plugin.character(p);
        double guns = c.skill("Guns");
        Achievements.command(plugin, new String[]{"link", p.getName(), "spokesman"});
        assertTrue(c.wearing.contains("Glasses"), "linked: his pair on");
        assertTrue(Items.has(p, "gear:Glasses"));
        assertTrue(c.effects.stream().noneMatch(e -> e.slot().equals(Achievements.GLASSES)), "no -15 while worn");
        c.wearing.remove("Glasses");
        Achievements.glassesSync(c);
        assertTrue(c.skill("Guns") < guns, "off: the -15");
    }

    @Test
    void researchSwapCountsInEveryPart() {
        Character spoke = Character.sample("Spoke");
        spoke.person = "spokesman";
        Production.Worker him = new Production.Worker("pc:x:Spoke", "Spoke", spoke, 1, ""),
                mate = new Production.Worker("pc:y:Other", "Other", Character.sample("Other"), 1, "");
        Production.Recipe research = Research.JOBS.values().stream().filter(Research::isJob).findFirst().orElseThrow();
        Production.Recipe plain = Production.RECIPES.values().stream().filter(x -> !Research.isJob(x)).findFirst().orElseThrow();
        assertEquals(him.skill(research.skill) + 10, Production.at(him, research, List.of(mate)), 1e-9, "shared: +10 toward the gate and the hours");
        assertEquals(him.skill(research.skill), Production.at(him, research, List.of()), 1e-9, "alone: nothing");
        assertEquals(him.skill(plain.skill), Production.at(him, plain, List.of(mate)), 1e-9, "only research");
        assertEquals(mate.skill(research.skill), Production.at(mate, research, List.of(him)), 1e-9, "only his own");
        assertEquals(10, Achievements.swapBonus(him, List.of(him, mate)), 1e-9);
        assertEquals(0, Achievements.swapBonus(him, List.of(him)), 1e-9, "himself is no partner");
    }
}
