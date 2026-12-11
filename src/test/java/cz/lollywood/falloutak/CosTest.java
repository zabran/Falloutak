package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 97, 100 (RULED 12-11: *"we will add these starting perks as starting parks and we will give it to the players directly based on
 * what they select"*; 12-12: *"The plugin side of the shop - please continue with that."*): the CoS shop's options granted by the GM.
 * The real options are the GM's (the server's private cos.json); these tests use MADE-UP ones (`cos-test.json`).
 */
class CosTest extends MockGame {

    @BeforeEach
    void options() throws Exception {
        Path dir = Files.createTempDirectory("cos");
        try (var in = CosTest.class.getResourceAsStream("/cos-test.json")) { Files.copy(in, dir.resolve("cos.json")); }
        assertTrue(Cos.load(dir).contains("16 options"));
    }

    @AfterEach
    void none() { Cos.OPTIONS.clear(); }

    private static Character made() {
        Character c = Character.sample("tester");
        c.created = true;
        return c;
    }

    @Test
    void withoutTheFileTheGrantsAreOff() throws Exception {
        assertTrue(Cos.load(Files.createTempDirectory("none")).startsWith("no cos.json"));
        assertTrue(Cos.grant(made(), "x-tag", "").startsWith("!"));
    }

    @Test
    void aFreeTagIsOnTopOfTheThreeAndGoesBackWithTheGrant() {
        Character c = made();
        int tags = c.tags.size();
        String r = Cos.grant(c, "x-tag", "");
        assertFalse(r.startsWith("!"), r);
        assertTrue(c.tags.contains("Rhetorics"));
        assertEquals(tags + 1, c.tags.size());
        assertTrue(c.perks.stream().anyMatch(f -> f.name().equals("CoS: Tag test") && f.text().contains("a made-up rule")),
                "a line on the sheet with what the GM runs");
        assertTrue(Cos.grant(c, "x-tag", "").startsWith("!"), "bought once");
        Cos.revoke(c, "x-tag");
        assertFalse(c.tags.contains("Rhetorics"));
        assertTrue(c.cos.isEmpty() && c.cosApplied.isEmpty() && c.perks.stream().noneMatch(f -> f.name().startsWith("CoS")));
    }

    @Test
    void twoGrantsOfOneTagKeepItWhileEitherStays() {
        Character c = made();
        c.tags.remove("Sneak");   // the sample's own tag out of the way
        Cos.grant(c, "x-tag-a", "");
        Cos.grant(c, "x-tag-b", "");
        Cos.revoke(c, "x-tag-a");
        assertTrue(c.tags.contains("Sneak"), "B gave it too");
    }

    @Test
    void hisOwnTagIsNeverTakenBack() {
        Character c = made();
        assertTrue(c.tags.contains("Medicine"), "the sample's own tag");
        Cos.grant(c, "x-med", "");
        Cos.revoke(c, "x-med");
        assertTrue(c.tags.contains("Medicine"), "he tagged it himself");
    }

    @Test
    void aPerkWithoutItsGateAndNotTheLevels() {
        Character c = made();
        int due = c.perksDue(), lvl = c.levelPerks();
        String r = Cos.grant(c, "x-perk", "");
        assertFalse(r.startsWith("!"), r);
        assertTrue(c.hasPerk("Demolition Expert"), "no Chemistry 100 needed");
        assertTrue(c.tags.contains("Chemistry"));
        assertEquals(lvl, c.levelPerks());
        assertEquals(due, c.perksDue());
        Cos.revoke(c, "x-perk");
        assertFalse(c.hasPerk("Demolition Expert"));
    }

    @Test
    void numbersAreAPermanentEffect() {
        Character c = made();
        int s = c.attrs(true)[0], e = c.attrs(true)[2];
        Cos.grant(c, "x-mods", "");
        assertEquals(s + 1, c.attrs(true)[0]);
        assertEquals(e + 1, c.attrs(true)[2]);
        double cr = c.skill("Crafting");
        Cos.grant(c, "x-skill", "");
        assertEquals(cr + 15, c.skill("Crafting"), 1e-9);
        double dt = c.dt();
        Cos.grant(c, "x-dt", "");
        assertEquals(dt + 2, c.dt(), 1e-9);
        Cos.revoke(c, "x-mods");
        assertEquals(s, c.attrs(true)[0]);
    }

    @Test
    void theAttributePointAfterCreationNamesItsAttributeAndKeepsTheLimit() {
        Character c = made();
        assertTrue(Cos.grant(c, "x-point", "").startsWith("!"), "the GM names the attribute");
        String before = c.checkPoints();
        int s = c.base[0];
        assertFalse(Cos.grant(c, "x-point", "Strength").startsWith("!"));
        assertEquals(s + 1, c.base[0]);
        assertEquals(before, c.checkPoints(), "the pool grew with the point");
        c.base[0] = 10;
        assertTrue(Cos.grant(c, "x-point", "S").startsWith("!"), "never above the usual limit");
        assertFalse(Cos.grant(c, "x-point", "Luck").startsWith("!"), "bought again");
        Cos.revoke(c, "x-point");
        assertEquals(10 - 1, c.base[0]);
    }

    @Test
    void beforeCreationAGrantWaitsAndTheFormOffersIt() {
        Character sample = Character.sample("tester");
        assertFalse(Cos.created(sample));
        int pool = sample.attributePoints();
        Cos.grant(sample, "x-point", "");
        Cos.grant(sample, "x-tag", "");
        Cos.grant(sample, "x-sp", "");
        assertEquals(pool + 1, sample.attributePoints(), "a free point in the pool");
        assertTrue(sample.cosApplied.isEmpty(), "nothing applied before the form");
        Character draft = Character.sample("tester");
        Cos.carry(sample, draft);
        assertTrue(Cos.freeTags(draft).contains("Rhetorics"));
        assertFalse(Forms.taggable(draft).contains("Rhetorics"), "the free tag is not one of the three");
        draft.tags.add("Rhetorics");   // the form gives it on top
        draft.unspentSkillPoints = 10;
        Cos.applyPending(draft);
        assertTrue(Cos.created(draft));
        assertEquals(15, draft.unspentSkillPoints);
        assertEquals(3, draft.cosApplied.size());
        Cos.revoke(draft, "x-tag");
        assertFalse(draft.tags.contains("Rhetorics"), "the form's free tag was the grant's");
    }

    @Test
    void occultismIsHiddenUntilTheShopOpensIt() {
        Character c = made();
        assertTrue(c.hidden("Occultism"));
        assertFalse(Forms.taggable(c).contains("Occultism"), "nobody tags it at creation (TODO 100)");
        Cos.grant(c, "x-occ", "");
        assertFalse(c.hidden("Occultism"), "a normal skill for him");
        assertTrue(c.tags.contains("Occultism"));
        Cos.revoke(c, "x-occ");
        assertTrue(c.hidden("Occultism"));
    }

    @Test
    void aTemplateAndATraitAreUnlocked() {
        Character c = Character.sample("tester");
        Cos.grant(c, "x-tpl", "");
        Cos.grant(c, "x-trait", "");
        assertTrue(c.unlocked.contains("Orc") && c.unlocked.contains("Fast Shot"));
        assertTrue(Forms.offeredTraits(c).stream().anyMatch(t -> t.name().equals("Fast Shot")));
    }

    @Test
    void aGeneForGoodAndASet() {
        Character c = made();
        Cos.grant(c, "x-gene", "");
        assertTrue(c.therapies.stream().anyMatch(t -> t.gene.equals("Racing metabolism") && t.hours <= 0), "for good");
        Cos.grant(c, "x-set", "");
        assertTrue(c.therapies.stream().anyMatch(t -> "Witcher".equals(t.set)), "the set as a long therapy");
    }

    @Test
    void theCommandIsTheGmsAndOpensTheGroup() {
        var p = player();
        p.setOp(false);
        assertTrue(Cos.command(plugin, p, new String[]{"options"}).contains("GM"));
        p.setOp(true);
        assertTrue(Cos.command(plugin, p, new String[]{"options", "toughness"}).contains("x-dt"));
        Character c = plugin.character(p);
        c.created = true;
        String r = Cos.command(plugin, p, new String[]{"grant", p.getName(), "x-dt"});
        assertTrue(r.startsWith("Toughness test") && r.contains("a made-up item"), r);
        assertTrue(Cos.command(plugin, p, new String[]{"list", p.getName()}).contains("Toughness test"));
        plugin.roster.pop.groupOrNew("Testers");
        c.group = "Testers";
        Cos.command(plugin, p, new String[]{"grant", p.getName(), "x-grp-occ"});
        assertTrue(plugin.roster.pop.group("Testers").unlocked.contains("Occultism"), "his group may start with it");
    }
}
