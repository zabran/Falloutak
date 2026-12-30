package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** TODO 44: the families' own perks: who may take them and what each does. */
class FamilyPerksTest extends MockGame {
    static final Map<String, List<String>> OF = Map.of("elvish", List.of("Keen Senses", "Long Watch"), "beast", List.of("Predator", "Scent"), "plant", List.of("Deep Roots", "Canopy"),
            "undead", List.of("Cold Blood", "Slow Burn"), "synthetic", List.of("Upgrade Port", "Self-Diagnosis"));
    static final Map<String, String> BODY = Map.of("elvish", "Elf", "beast", "Orc", "plant", "Ent", "undead", "Vampire", "synthetic", "Android");

    Character of(String template) {
        Character c = Character.sample("x");
        c.applyTemplate(template);
        return c;
    }

    void take(Character c, String perk) {
        c.level = 30;
        String s = c.takePerk(Data.PERKS.get(perk), "");
        assertFalse(s.startsWith("!"), perk + ": " + s);
        assertTrue(c.hasPerk(perk));
    }

    void at(Character c, double hour) { for (int k = 0; k < 24 && Math.abs(c.hourOfDay() - hour) > 0.6; k++) c.clock++; assertEquals(hour, c.hourOfDay(), 0.61); }

    @Test
    void onlyABodyOfTheFamilyMayTakeThem() {
        for (var e : OF.entrySet()) for (var f : BODY.entrySet()) {
            Character c = of(f.getValue());
            assertEquals(f.getKey(), c.tpl().family());
            for (String p : e.getValue()) assertEquals(e.getKey().equals(f.getKey()), c.perksOpen().stream().anyMatch(x -> x.name().equals(p)), p + " of a " + f.getValue());
        }
        Character human = of("Human");
        human.level = 30;
        assertTrue(human.takePerk(Data.PERKS.get("Scent"), "").contains("a beast body") || human.takePerk(Data.PERKS.get("Scent"), "").contains("beast body"));
        assertTrue(human.perksOpen().stream().noneMatch(p -> p.kind().equals("family")), "the human's gift is its perk rate");
    }

    @Test
    void whatTheyDo() {
        Character elf = of("Elf");
        double need = elf.sleepNeed(), dark;
        at(elf, 23); dark = Genes.spot(elf);
        take(elf, "Long Watch"); take(elf, "Keen Senses");
        assertEquals(need * 0.5, elf.sleepNeed(), 0.02 * need, "four hours do for eight");
        assertTrue(elf.night());
        assertEquals(dark + 20, Genes.spot(elf), 1e-9);
        at(elf, 12);
        assertEquals(dark, Genes.spot(elf), 1e-9, "by day as before");

        Character orc = of("Orc");
        double trail = Genes.track(orc), beat = Genes.heartbeat(orc);
        take(orc, "Scent"); take(orc, "Predator");
        assertEquals(trail + 30, Genes.track(orc), 1e-9);
        assertEquals(beat + 5, Genes.heartbeat(orc), 1e-9);
        Battle.Weapon fist = Battle.GEAR.values().stream().filter(Battle.Weapon::melee).findFirst().orElseThrow(), gun = Battle.GEAR.values().stream().filter(w -> !w.melee()).findFirst().orElseThrow();
        Battle.State s = new Battle.State();
        assertEquals(10, Feats.crit(s, orc, fist) - Feats.crit(s, orc, gun), 1e-9);

        Character ent = of("Ent");
        assertEquals(0, Feats.roots(ent, s, new org.bukkit.Location(world, 0, 4, 0)));
        take(ent, "Deep Roots"); take(ent, "Canopy");
        assertTrue(Genes.stands(ent), "nothing knocks it down");
        s.turnAt = new org.bukkit.Location(world, 0, 4, 0);
        assertEquals(2, Feats.roots(ent, s, new org.bukkit.Location(world, 0.2, 4, 0)));
        assertEquals(0, Feats.roots(ent, s, new org.bukkit.Location(world, 3, 4, 0)), "it walked");

        Character v = of("Vampire");
        double pain = v.painGain(), window = v.deathWindow();
        take(v, "Slow Burn"); take(v, "Cold Blood");
        assertEquals(pain / 2, v.painGain(), 1e-9);
        assertEquals(window * 2, v.deathWindow(), 1e-9);

        Character a = of("Android");
        int slots = a.slots("brain");
        take(a, "Upgrade Port");
        assertEquals(slots + 1, a.slots("brain"));
    }

    @Test
    void aMachineMendsItselfOnceADay() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        c.applyTemplate("Android");
        c.created = true;
        take(c, "Self-Diagnosis");
        c.points[Rules.skillIndex("Engineering")] += 60;
        c.hp = 1;
        int was = c.hp;
        Menus.actions(p);
        click("Mend yourself");
        assertTrue(c.hp > was, "" + c.hp);
        assertTrue(page().text().contains("once a day"));
    }
}
