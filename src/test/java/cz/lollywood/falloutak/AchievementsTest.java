package cz.lollywood.falloutak;

import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 102 (Marek 12-11: *"I/player could switch them on and off as temp skill bonuses/maluses ... a reminder that these effects could
 * apply in that situation"*; 12-13: *"Please continue with TODO 102, the achievement switches."*): the holders' effects, the switches,
 * the uses, the reminders, the sheet's page, the GM's link.
 */
class AchievementsTest extends MockGame {

    @AfterEach
    void clean() { Achievements.reminded.clear(); }

    private static Character spoke() {
        Character c = Character.sample("Spoke");
        c.person = "spokesman";
        return c;
    }

    private static Achievements.Fx fx(Character c, String name) {
        return Achievements.of(c).stream().filter(f -> f.name().equals(name)).findFirst().orElseThrow(() -> new AssertionError(name));
    }

    @Test
    void theDataIsTheCanonsAcceptedOnesAndTheMortelPicks() {
        assertEquals("Spokesman", Achievements.PEOPLE.get("spokesman"));
        List<Achievements.Fx> l = Achievements.BY.get("spokesman");
        assertEquals(24, l.stream().filter(f -> f.id().startsWith("always-a-mortel:")).count(), "the 24 picks of 12-11");
        assertEquals(9, l.stream().filter(Achievements.Fx::isSwitch).count(), "the picks' six and the older games' three");
        assertEquals(18, l.stream().filter(f -> f.id().startsWith("always-a-mortel:") && f.use().equals("A")).count(), "18 the plugin's");
        assertEquals(12, l.stream().filter(f -> f.id().startsWith("always-a-mortel:") && f.sign().equals("+")).count(), "one + and one − a game");
        for (List<Achievements.Fx> fs : Achievements.BY.values())
            for (Achievements.Fx f : fs) assertTrue(f.text().length() > 10 && List.of("A", "P", "GM").contains(f.use()), f.id());
    }

    @Test
    void aCharacterWithNoHolderHasNone() {
        Character c = Character.sample("Nobody");
        assertTrue(Achievements.of(c).isEmpty());
        c.person = null;   // a save from before the field
        assertTrue(Achievements.of(c).isEmpty());
        assertTrue(String.join("\n", lines(c)).contains("No achievements linked"));
    }

    @Test
    void aSwitchIsATemporarySkillBonusOnAndOff() {
        Character c = spoke();
        Achievements.Fx coat = fx(c, "The Lieutenant's Coat");
        double rh = c.skill("Rhetorics"), sn = c.skill("Sneak");
        assertTrue(Achievements.switchOn(c, coat, null).contains("ON"));
        assertTrue(Achievements.isOn(c, coat));
        assertEquals(rh + 15, c.skill("Rhetorics"), 1e-9);
        assertEquals(sn + 15, c.skill("Sneak"), 1e-9);
        Achievements.switchOn(c, fx(c, "Passes for a Priest"), null);
        assertEquals(rh + 30, c.skill("Rhetorics"), 1e-9, "the two Rhetorics bonuses stack (Marek 12-12)");
        assertTrue(Achievements.switchOff(c, coat).contains("off"));
        assertEquals(rh + 15, c.skill("Rhetorics"), 1e-9);
        assertEquals(sn, c.skill("Sneak"), 1e-9);
        assertTrue(Achievements.switchOff(c, coat).startsWith("!"), "not on");
    }

    @Test
    void theGmsSwitchesEveryAndOneHalvedSkill() {
        Character c = spoke();
        Achievements.Fx revenge = fx(c, "We Simply Want Revenge"), spell = fx(c, "The Death Spell");
        assertFalse(Achievements.mayFlip(revenge, false), "a [GM] switch is not the player's");
        assertTrue(Achievements.mayFlip(revenge, true));
        assertTrue(Achievements.mayFlip(fx(c, "Every Word True"), false), "a [P] one is");
        assertFalse(Achievements.mayFlip(fx(c, "Dreamer"), true), "an [A] one is no switch");
        double med = c.skill("Medicine"), guns = c.skill("Guns");
        Achievements.switchOn(c, revenge, null);
        assertEquals(med - 10, c.skill("Medicine"), 1e-9, "every skill −10");
        assertEquals(guns - 10, c.skill("Guns"), 1e-9);
        assertEquals(168, c.effects.stream().filter(e -> e.slot().equals(revenge.slot())).findFirst().orElseThrow().hoursLeft(), 1e-9, "a week at most");
        Achievements.switchOff(c, revenge);
        assertTrue(Achievements.switchOn(c, spell, null).startsWith("!"), "the GM picks the skill");
        assertTrue(Achievements.switchOn(c, spell, "Guns").startsWith("!"), "a non-combat one");
        Achievements.switchOn(c, spell, "Medicine");
        assertEquals(med - Math.floor(med / 2), c.skill("Medicine"), 1e-9, "halved");
    }

    @Test
    void remindersWhereAnEffectCouldApply() {
        Character c = spoke();
        List<String> talk = Achievements.reminders(c, "talk");
        assertTrue(talk.stream().anyMatch(s -> s.contains("The Lieutenant's Coat")), String.join("\n", talk));
        assertTrue(talk.stream().anyMatch(s -> s.contains("Charismatic")), "an [A] one the GM applies for now");
        Achievements.switchOn(c, fx(c, "The Lieutenant's Coat"), null);
        assertTrue(Achievements.reminders(c, "talk").stream().noneMatch(s -> s.contains("The Lieutenant's Coat")), "on already: no reminder");
        assertTrue(Achievements.reminders(c, "civilians").stream().anyMatch(s -> s.contains("Let the City Burn")), "a fight among bystanders (20th)");
        assertTrue(Achievements.reminders(c, "ally-down").stream().anyMatch(s -> s.contains("We Simply Want Revenge")), "one of the party down (20th)");
        assertTrue(Achievements.reminders(c, "trade").stream().anyMatch(s -> s.contains("The Market's First Hour")));
        assertTrue(Achievements.reminders(Character.sample("Nobody"), "fight").isEmpty());
    }

    @Test
    void theGmLinksAPlayerAndTheSheetShowsAndSwitches() {
        PlayerMock p = player();
        assertTrue(Achievements.command(plugin, new String[] {"link", p.getName(), "nobody"}).startsWith("!"));
        String r = Achievements.command(plugin, new String[] {"link", p.getName(), "spokesman"});
        assertTrue(r.contains("Spokesman's achievements"), r);
        Character c = plugin.character(p);
        assertEquals("spokesman", c.person);
        String page = String.join("\n", lines(c));
        assertTrue(page.contains("The Lieutenant's Coat") && page.contains("yours to switch") && page.contains("the GM's switch"), page);
        // the switch from the sheet's button (the player: his own [P] ones only, no [GM] one; the GM all)
        assertTrue(Achievements.buttons(p, c, () -> {}).stream().anyMatch(x -> x.label().contains("Revenge")), "the GM: his [GM] switches too");
        p.setOp(false);
        List<Ui.Btn> b = Achievements.buttons(p, c, () -> {});
        assertTrue(b.stream().anyMatch(x -> x.label().equals("On: The Lieutenant's Coat")));
        assertTrue(b.stream().anyMatch(x -> x.label().equals("Use: Free Hand")), "a use");
        assertTrue(b.stream().noneMatch(x -> x.label().contains("Revenge")), "a [GM] switch is not his");
        Achievements.switchOn(c, fx(c, "Let the City Burn"), null);
        assertTrue(Achievements.command(plugin, new String[] {"unlink", p.getName()}).contains("no achievements"));
        assertTrue(c.effects.stream().noneMatch(e -> e.slot().startsWith("achievement:")), "unlinked: his switches off");
    }

    @Test
    void theGmIsToldToo() {   // 20th: "some notification for me and Spoke"
        PlayerMock gm = player(), spoke = player(2.5, 0.5, false);
        plugin.character(spoke).person = "spokesman";
        Achievements.remind(plugin, spoke, "talk");
        assertTrue(said(spoke).contains("The Lieutenant's Coat"), said(spoke));
        String g = said(gm);
        assertTrue(g.contains("a talk, could apply") && g.contains("The Lieutenant's Coat"), g);
        Achievements.remind(plugin, spoke, "talk");
        assertFalse(said(spoke).contains("The Lieutenant's Coat"), "once a minute at most");
    }

    @Test
    void aUseTellsTheGm() {
        PlayerMock p = player();
        Character c = spoke();
        assertTrue(Achievements.use(p, c, fx(c, "Ez")).contains("the GM is told"));
    }

    private static List<String> lines(Character c) {
        List<String> out = new java.util.ArrayList<>();
        for (List<net.kyori.adventure.text.Component> block : SheetView.page(c, SheetView.Page.ACHIEVEMENTS))
            for (net.kyori.adventure.text.Component x : block) out.add(PlainTextComponentSerializer.plainText().serialize(x));
        return out;
    }
}
