package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** The 170th-171st's disguises ({@link Disguise}, Lore `06b` §8b): a faction's pieces by their mark or its own sets, the check and the roll below it. */
class DisguiseTest {
    static final String RAIDERS = "raiders:kostelec", CAMP = "raiders:testcamp";
    static final Map<String, WorldMap.Look> LOOKS = Map.of(
            RAIDERS, new WorldMap.Look("rib", "iron", List.of(), List.of()),
            CAMP, new WorldMap.Look("eye", "quartz", List.of(), List.of(), List.of("Test camp's flight suit")));

    /** A spy in Leather Armor everywhere, the slots named bearing the raiders' mark. */
    private static Character dressed(String... marked) {
        Character c = Character.sample("Spy");
        for (String s : Character.ARMOUR_SLOTS) c.armour.put(s, new Character.Worn("Leather Armor", s, 100, "", "", 1));
        for (String s : marked) c.armour.put(s, c.armour.get(s).marked("rib:iron"));
        return c;
    }

    @Test
    void spycraftIsAPermittedCombinationShape() {   // the 171st: *"the half and half for spycraft is not one of the permitted combinations"*
        assertEquals(15 + 20 + 30, Rules.spycraft(40, 60), 1e-9, "½ Sneak + ½ Rhetorics + 15: Energy Weapons' and Alarms' shape");
        assertEquals("½ Sneak + ½ Rhetorics + 15", Rules.SPYCRAFT.formula());
        assertFalse(Rules.weaponSkills().contains("Spycraft"), "not a weapon skill");
        Character c = Character.sample("Spy");
        assertEquals(Rules.spycraft(c.skill("Sneak"), c.skill("Rhetorics")), Rules.skillValue(c.skills(), "Spycraft"), 1e-9);
    }

    @Test
    void aPieceIsAFactionsByItsMarkOrItsOwnSet() {   // the 171st: *"the armor already is faction specific"*
        assertEquals(RAIDERS, Disguise.factionOf(new Character.Worn("Leather Armor", "Chest", 100).marked("rib:iron"), LOOKS));
        assertEquals(CAMP, Disguise.factionOf(new Character.Worn("Test camp's flight suit", "Chest", 100), LOOKS), "their own set, unmarked");
        assertEquals("", Disguise.factionOf(new Character.Worn("Leather Armor", "Chest", 100), LOOKS), "nobody's");
        assertEquals("", Disguise.factionOf(new Character.Worn("Leather Armor", "Chest", 100).marked("tide:lapis"), LOOKS), "a mark of nobody we know");
    }

    @Test
    void theOutfitNeedsTheirChestAndCountsTheirPieces() {
        assertEquals("", Disguise.faction(dressed("Head", "Legs"), LOOKS), "their helmet and trousers, his own coat: not one of them");
        assertEquals(0, Disguise.outfit(dressed("Head", "Legs"), LOOKS), 1e-9);
        assertEquals(RAIDERS, Disguise.faction(dressed("Chest", "Head"), LOOKS), "set up by nothing but what he wears");
        assertEquals(0.5, Disguise.outfit(dressed("Chest", "Head"), LOOKS), 1e-9);
        assertEquals(1, Disguise.outfit(dressed("Chest", "Head", "Legs", "Feet"), LOOKS), 1e-9);
        Character c = dressed("Chest", "Head");
        c.armour.remove("Head");
        assertEquals(0.25, Disguise.outfit(c, LOOKS), 1e-9, "only what he wears counts");
        c.armour.put("Legs", new Character.Worn("Leather Armor", "Legs", 100).marked("eye:quartz"));
        assertEquals(0.25, Disguise.outfit(c, LOOKS), 1e-9, "another faction's trousers are not theirs");
    }

    @Test
    void aWatcherIsACheckAndARollOnlyBelowHisNeed() {   // the 171st: *"We generally do not use rolls, we use checks, unless the skill is too low."*
        assertEquals(100, Disguise.need(5, false, false, false), 1e-9, "an average watcher: 20 × Perception 5");
        assertEquals(100 + 60 + 20 + 50, Disguise.need(5, true, true, true), 1e-9, "all know each other, another species, suspicious");
        assertEquals(100, Disguise.holds(Disguise.score(50, 1), 100, 1), 1e-9, "spycraft 50 in their full outfit: sure, no roll");
        assertEquals(100, Disguise.holds(Disguise.score(100, 0.25), 100, 0.25), 1e-9, "spycraft 100 holds with their coat alone");
        assertEquals(80, Disguise.holds(Disguise.score(55, 0.5), 100, 0.5), 1e-9, "80 against 100: a roll at 80 %");
        assertEquals(0, Disguise.holds(300, 100, 0), 1e-9, "not in their pieces: no disguise at all (New Vegas)");
        // the old opposed roll's zero is the need: 10 × Pe + 30 − spycraft/2 − 25 × outfit = 0 ⇔ score = need
        double sp = 2 * (50 + 30 - 25 * 0.75);
        assertEquals(100, Disguise.holds(Disguise.score(sp, 0.75), Disguise.need(5, true, false, false), 0.75), 1e-9);
        assertTrue(Disguise.holds(Disguise.score(sp - 1, 0.75), Disguise.need(5, true, false, false), 0.75) < 100);
    }

    @Test
    void caughtOnceTheyAreSuspiciousAWeek() {
        Character c = dressed("Chest");
        assertFalse(Disguise.suspicious(c, RAIDERS, 10));
        Disguise.caught(c, RAIDERS, 10);
        assertTrue(Disguise.suspicious(c, RAIDERS, 17));
        assertFalse(Disguise.suspicious(c, RAIDERS, 18));
    }

    @Test
    void aPiecesMarkSurvivesWearAndARefit() {
        Character.Worn w = new Character.Worn("Raider Armor", "Chest", 60, "standard", "", 1.2).marked(LOOKS.get(RAIDERS).mark());
        assertEquals(RAIDERS, Disguise.factionOf(w, LOOKS));
        assertEquals("rib:iron", w.at(30).mark(), "wear keeps the mark");
        assertEquals("rib:iron", w.fitFor("large").mark(), "a refit keeps the mark");
        assertEquals(1.2, w.fitFor("large").quality(), 1e-9, "and the quality (lost before the 171st)");
        assertEquals("", new WorldMap.Look(null, null, List.of(), List.of()).mark(), "a kind without a trim marks nothing");
    }
}
