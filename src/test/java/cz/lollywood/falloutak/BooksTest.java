package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 68, the skill and perk books (`07b` §7, RULED rounds 1-3): a skill book +5 to its skill (+10 with Comprehension), once a title
 * a person, only below its tier's cap (I 25, II 50, III 75, IV 100), 12 h x the tier; a group's statblock gains once every member has
 * read it; found, not made. A perk book Tier IV R3-4, found only: one weak perk as an extra, its gate still met. Any book can be a file
 * on a working device, copied, so a group reads it at once.
 */
class BooksTest extends MockGame {

    @Test
    void aSkillBookTeachesBelowItsTiersCapOnceAPerson() {
        Production pr = plugin.production;
        PlayerMock a = player();
        Character c = plugin.character(a);
        int i = Rules.skillIndex("Biology");
        c.points[i] = 0;
        double before = c.skills(true)[i];
        assertTrue(before < 50, "a fresh character's Biology under the Tier II cap: " + before);
        assertTrue(Hauls.found(pr, "Field botany", Hauls.SKILL, "Biology", 2, 1, false).contains("skill book"));
        assertEquals(24, Hauls.hours(Hauls.book(pr, "Field botany")), "12 h x Tier II");
        String r = Hauls.read(pr, a, c, "Field botany");
        assertTrue(r.contains("Biology +5"), r);
        assertEquals(before + 5, c.skills(true)[i], 1e-9);
        assertTrue(Hauls.read(pr, a, c, "Field botany").startsWith("! " + c.name + " has read"), "once a title");
        // past the cap the book teaches nothing and stays unread by him
        Hauls.found(pr, "A primer", Hauls.SKILL, "Biology", 1, 1, false);
        c.points[i] = 26 - before;   // his Biology now past Tier I's 25
        assertTrue(c.skills(true)[i] >= 25);
        assertTrue(Hauls.read(pr, a, c, "A primer").startsWith("! "), "past Tier I's cap");
        assertFalse(Hauls.book(pr, "A primer").readBy.contains(Hauls.reader(a, c)));
        // never made: the catalogue has no way that makes a book
        assertTrue(Production.RECIPES.values().stream().noneMatch(x -> x.makes.stream().anyMatch(m -> m.type.equals("Books"))));
    }

    @Test
    void aPerkBookGivesAnExtraPerkAndComprehensionDoublesASkillBook() {
        Production pr = plugin.production;
        PlayerMock a = player();
        Character c = plugin.character(a);
        assertTrue(Hauls.found(pr, "The art of reading", Hauls.PERK, "Comprehension", 1, 1, false).contains("Tier IV R3"),
                "a perk book is Tier IV R3-4 whatever is asked");
        int due = c.perksDue();
        assertTrue(Hauls.read(pr, a, c, "The art of reading").startsWith("! "), "the gate (Computer Science or Rhetorics 50) not met");
        c.points[Rules.skillIndex("Rhetorics")] += 60;
        String r = Hauls.read(pr, a, c, "The art of reading");
        assertTrue(r.contains("Comprehension learnt"), r);
        assertTrue(c.hasPerk("Comprehension"));
        assertEquals(due, c.perksDue(), "an extra: the level's picks untouched");
        Hauls.found(pr, "Engines", Hauls.SKILL, "Engineering", 4, 1, false);
        double e0 = c.skills(true)[Rules.skillIndex("Engineering")];
        assertTrue(Hauls.read(pr, a, c, "Engines").contains("+10 (Comprehension)"));
        assertEquals(e0 + 10, c.skills(true)[Rules.skillIndex("Engineering")], 1e-9);
    }

    @Test
    void aGroupsStatblockGainsOnceAllHaveReadAndAFileIsReadAtOnce() throws Exception {
        Production pr = plugin.production;
        Population.Group g = plugin.roster.pop.groups.stream().filter(x -> plugin.roster.pop.members(x.name) > 0).findFirst().orElseThrow();
        Character sb = Character.sample(g.name);
        sb.name = g.name;
        plugin.store.saveNpc(g.name, sb);
        int i = Rules.skillIndex("Survival");
        sb.points[i] = 0;
        plugin.roster.putStatblock(g.name, sb);
        double before = plugin.roster.statblock(g.name).skills(true)[i];
        Hauls.found(pr, "Wild food", Hauls.SKILL, "Survival", 4, 1, true);
        String r = Hauls.groupRead(pr, g.name, "Wild food");
        assertTrue(r.contains("every member at once"), r);
        assertTrue(r.contains("Survival +5"), r);
        assertEquals(before + 5, plugin.roster.statblock(g.name).skills(true)[i], 1e-9);
        Hauls.found(pr, "Lucky", Hauls.PERK, "Comprehension", 4, 3, false);
        assertTrue(Hauls.groupRead(pr, g.name, "Lucky").contains("a person reads it"));
    }
}
