package cz.lollywood.falloutak;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** TODO 64 (RULED 11-29: *"A hurt or sick animal - medical."*) and TODO 24 (a grain of venom a month). */
class VetTest extends MockGame {
    Production.Beast rex;

    @BeforeEach
    void dog() {
        plugin.production.beasts.clear();
        rex = TrainingTest.taught(plugin, "Dogs", Training.Task.FIGHT);
        rex.name = "Rex";
    }

    PlayerMock made(String name) {
        PlayerMock p = player();
        plugin.character(p).created = true;
        plugin.character(p).name = name;
        return p;
    }

    @Test
    void itsWoundsStayAndTheNightsCloseThem() {
        Battle.Target t = Training.figure(rex, "Rex", new Random(1));
        int max = t.hpMax;
        assertEquals(max, t.hp, "whole");
        t.hp = Math.max(1, max - 9);
        Vet.after(rex, t);
        int down = max - t.hp;
        assertEquals(down, rex.wounds);
        assertEquals(max - down, Training.figure(rex, "Rex", new Random(1)).hp, "it comes into the next fight as it left the last");
        assertTrue(Training.text(rex, "").contains("hurt (" + down + " HP down"), Training.text(rex, ""));
        int night = Vet.heals(rex);
        assertEquals(Math.max(1, Arena.statblock(Training.kind(rex).foe()).a()[Rules.E] / 3), night, "a third of its Endurance, as a man's");
        List<String> out = new ArrayList<>();
        Training.day(plugin.production, plugin.base, out);
        assertEquals(Math.max(0, down - night), rex.wounds);
        rex.dressed = 1;
        assertEquals(night + 1, Vet.heals(rex));
        rex.wounds = 1;
        Training.day(plugin.production, plugin.base, out);
        assertEquals(0, rex.wounds);
        assertEquals(0, rex.dressed);
        assertTrue(out.contains("Rex's wounds have healed."), out.toString());
    }

    @Test
    void aMedicDressesItAndGivesItAStimpak() {
        PlayerMock p = made("Eda");
        Character me = plugin.character(p);
        me.points[Rules.skillIndex("Medicine")] += 100;
        assertEquals("! Rex is not hurt", Vet.dress(p, me, rex));
        rex.wounds = 15;
        assertTrue(Vet.dress(p, me, rex).startsWith("! a dressing needs"));
        p.getInventory().addItem(Items.make(Meds.id("Bandage"), 2), Items.make("gear:Stimpak", 1));
        String s = Vet.dress(p, me, rex);
        assertTrue(s.startsWith("Rex's wounds dressed (bandage)"), s);
        assertTrue(Vet.dress(p, me, rex).startsWith("! its wounds are dressed"));
        assertEquals(1, Meds.count(p, "Bandage"));
        s = Vet.stimpak(p, rex, new Random(3));
        assertTrue(rex.wounds <= 5, s);
        assertEquals("! no Stimpak", rex.wounds > 0 ? Vet.stimpak(p, rex, new Random(3)) : "! no Stimpak");
        List<Ui.Btn> b = new ArrayList<>();
        rex.wounds = 4; rex.dressed = 0; rex.with = p.getUniqueId().toString();
        Vet.buttons(plugin, p, rex, b, x -> { });
        assertEquals(1, b.size(), "the dressing; no Stimpak left");
        rex.with = "somebody else";
        b.clear();
        Vet.buttons(plugin, p, rex, b, x -> { });
        assertTrue(b.isEmpty(), "another's");
    }

    @Test
    void theDyingOneIsKeptAliveByTheBestMedicWhoStands() {
        PlayerMock p = made("Eda");
        Character me = plugin.character(p);
        Battle.Target t = Training.figure(rex, "Rex", new Random(1));
        t.beastId = rex.id;
        t.hp = 0;
        assertEquals(30, Vet.need(t));
        t.hp = -t.a[Rules.E];
        assertEquals(50, Vet.need(t));
        me.points[Rules.skillIndex("Medicine")] += 150;
        String s = Vet.kept(plugin, t, List.of(p));
        assertNotNull(s);
        assertTrue(s.contains("keeps Rex alive"), s);
        assertEquals(t.hpMax - 1, rex.wounds);
        assertEquals(1, Training.figure(rex, "Rex", new Random(1)).hp);
        me.hp = 0;
        assertNull(Vet.kept(plugin, t, List.of(p)), "nobody stands");
    }

    @Test
    void aMedicSavesHalfOfASickHerdAtMost() {
        assertEquals(0, Vet.saves(0), 1e-9);
        assertEquals(0.25, Vet.saves(50), 1e-9);
        assertEquals(0.5, Vet.saves(100), 1e-9);
        assertEquals(0.5, Vet.saves(250), 1e-9);
    }

    /** RULED round 5: *+0.05 resistance to one venom a month up to +0.5*. */
    @Test
    void aGrainAMonthMakesHimProof() {
        PlayerMock p = made("Mitri");
        Character c = plugin.character(p);
        String id = Items.thingId("Chemicals", 2, 2, Poison.VENOM);
        assertTrue(Poison.grain(p, c, new Random(1)).startsWith("! no Radmie venom"));
        p.getInventory().addItem(Items.make(id, 12));
        double before = Poison.bar(c);
        String s = Poison.grain(p, c, new Random(1));
        assertFalse(s.startsWith("!"), s);
        assertEquals(0.05, c.venomProof, 1e-9);
        assertTrue(Poison.bar(c) == before || Math.abs(Poison.bar(c) - before - Poison.GRAIN) < 1e-9, s);
        assertTrue(Poison.grain(p, c, new Random(1)).startsWith("! the next grain in 30 days"));
        for (int k = 0; k < 12; k++) { c.tries.remove("grain"); Poison.grain(p, c, new Random(k)); }
        assertEquals(0.5, c.venomProof, 1e-9, "no more than half");
        assertEquals(0.5, Poison.proof(c, "Radmie (viper)"), 1e-9);
        assertEquals(0, Poison.proof(c, "Wasp"), 1e-9, "one venom");
        assertEquals(0, Poison.proof(c, null), 1e-9);
        assertTrue(Data.PERKS.containsKey(Poison.PROOF));
    }
}
