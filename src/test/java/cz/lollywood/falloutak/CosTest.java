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
        assertTrue(Cos.load(dir).contains("24 options"));
    }

    @AfterEach
    void none() { Cos.OPTIONS.clear(); Cos.LISTS.clear(); }

    /** The made-up options with a players' list beside them (the server's private cos-lists.json). */
    private static String withLists(String json) throws Exception {
        Path dir = Files.createTempDirectory("cos");
        try (var in = CosTest.class.getResourceAsStream("/cos-test.json")) { Files.copy(in, dir.resolve("cos.json")); }
        Files.writeString(dir.resolve("cos-lists.json"), json);
        return Cos.load(dir);
    }

    private static Character made() {
        Character c = Character.sample("tester");
        c.created = true;
        return c;
    }

    @Test
    void aCosWeaponIsItsRowUnderItsNameHandedOverAndTakenBack() {   // TODO 98 (RULED 12-12, 15th: variants of rows)
        Character c = made();
        String r = Cos.grant(c, "x-blade", "");
        assertTrue(r.contains("Test blade (a Collector's sword of its own) into the pack"), r);
        assertTrue(r.contains("the GM hands over: a test cloak") && !r.contains("hands over: Test blade"), "the plugin hands the weapon over, the GM the rest");
        org.mockbukkit.mockbukkit.entity.PlayerMock p = player();
        assertEquals("handed over: Test blade", Cos.deliver(p, c));
        org.bukkit.inventory.ItemStack it = java.util.Arrays.stream(p.getInventory().getContents()).filter(x -> "x-blade".equals(Items.cosOf(x))).findFirst().orElseThrow();
        assertEquals("Collector's sword", Items.made(Items.id(it)).name, "its public row: the numbers are the row's");
        assertEquals("", Cos.deliver(p, c), "once");
        assertTrue(Cos.coldBlade(p), "a blade that turns cold near an anomaly");
        assertFalse(Cos.revoke(c, "x-blade").startsWith("!"));
        Cos.takeBack(p, c);
        assertTrue(java.util.Arrays.stream(p.getInventory().getContents()).noneMatch(x -> Items.cosOf(x) != null), "a revoke takes it back");
    }

    @Test
    void aCosWeaponsEffectsInTheFight() {   // TODO 98
        Cos.CosWeapon w = Cos.WEAPON_OF.get("x-blade");
        assertEquals(2, w.critDice()); assertEquals(6, w.critSides()); assertEquals(3, w.toHit()); assertEquals(1.5, w.night(), 1e-9);
        Battle.State s = new Battle.State();
        Battle.Weapon cs = Battle.GEAR.get("Collector's sword");
        assertFalse(Battle.unbreakable(s, cs), "a plain Collector's sword");
        s.cos.put(cs.tag, "x-blade");
        assertTrue(Battle.unbreakable(s, cs));
        assertEquals(4, Battle.cosAc(s), "AC while he holds it");
        Character c = made();
        assertTrue(Cos.useToday(c, "miss:x-blade", 1, 5));
        assertFalse(Cos.useToday(c, "miss:x-blade", 1, 5), "one a day");
        assertTrue(Cos.useToday(c, "miss:x-blade", 1, 6), "a new day");
        org.mockbukkit.mockbukkit.entity.PlayerMock p = player();
        p.getWorld().setTime(6000);
        assertEquals(1, Battle.cosNight(p, w), 1e-9, "by day: no night bonus");
    }

    private static org.bukkit.inventory.ItemStack first(org.mockbukkit.mockbukkit.entity.PlayerMock p, java.util.function.Predicate<org.bukkit.inventory.ItemStack> f) {
        return java.util.Arrays.stream(p.getInventory().getContents()).filter(x -> x != null && f.test(x)).findFirst().orElseThrow();
    }

    @Test
    void aCosAccessoryIsFittedOnItsWeaponAndItsEffectMovesWithIt() {   // TODO 98 (12-12, 15th: "detachable: the effect moves with it"; 16th)
        Character c = made();
        Cos.grant(c, "x-gun", "");
        org.mockbukkit.mockbukkit.entity.PlayerMock p = player();
        Cos.deliver(p, c);
        org.bukkit.inventory.ItemStack gun = first(p, x -> "x-gun".equals(Items.cosOf(x)));
        assertEquals(java.util.Map.of("Sights", "Test sight"), Accessories.fitted(gun), "handed over with its own sight on");
        assertEquals(5, Accessories.toHit(Accessories.fitted(gun)), "its to hit by its slot, as any sight's");
        p.getInventory().remove(gun);
        p.getInventory().setItemInMainHand(gun);
        String r = Accessories.command(p, c, new String[] {"fit", "off", "Sights"});
        assertTrue(r.startsWith("Took the Test sight off"), r);
        org.bukkit.inventory.ItemStack off = first(p, x -> Cos.accOf(x) != null);
        assertEquals("Test sight", Cos.accOf(off).name());
        assertNull(Items.made(Items.id(off)), "never a plain Red-dot sight (it never pools as one)");
        Production.Design nine = Production.DESIGNS.values().stream().filter(d -> d.name.equals("9mm pistol")).findFirst().orElseThrow();
        p.getInventory().setItemInMainHand(Items.made(nine, 1, 100));
        int slot = java.util.Arrays.asList(p.getInventory().getContents()).indexOf(off);
        c.points[Rules.skillIndex("Crafting")] += Accessories.FIT_CRAFTING;   // the fitting's Crafting
        r = Accessories.command(p, c, new String[] {"fit", String.valueOf(slot)});
        assertTrue(r.startsWith("Fitted the Test sight to the 9mm pistol"), r);
        Battle.State s = new Battle.State();
        Battle.Weapon w9 = Battle.GEAR.get("9mm pistol");
        s.acc.put(w9.tag, Accessories.fitted(p.getInventory().getItemInMainHand()));
        assertEquals("Test sight", Battle.cosAcc(s, w9).name(), "its re-roll and crit dice moved with it");
        assertEquals(5, Accessories.toHit(s.acc.get(w9.tag)));
        assertNull(Battle.cosW(s, w9), "the gun stays a plain one");
        Cos.revoke(c, "x-gun");
        Cos.takeBack(p, c);
        assertTrue(Accessories.fitted(p.getInventory().getItemInMainHand()).isEmpty(), "a revoke takes it off the other gun too");
    }

    @Test
    void aGripFitsABladeAndAScopeDoesNot() {   // TODO 98: a CoS grip on a melee weapon [mine]
        Accessories.EFFECTS.put("x grip", new Accessories.Effect("", 2, false, false, false, 1, false, "", "grip"));
        try {
            Production.Design axe = Production.DESIGNS.values().stream().filter(d -> d.name.equals("Felling axe")).findFirst().orElseThrow();
            assertTrue(Accessories.fits("x grip", Battle.GEAR.get("Felling axe"), axe));
            assertFalse(Accessories.fits("Telescopic sight", Battle.GEAR.get("Felling axe"), axe));
            Production.Design nine = Production.DESIGNS.values().stream().filter(d -> d.name.equals("9mm pistol")).findFirst().orElseThrow();
            assertFalse(Accessories.fits("x grip", Battle.GEAR.get("9mm pistol"), nine));
        } finally { Accessories.EFFECTS.remove("x grip"); }
    }

    @Test
    void theCreaturesMarksMultiplyItsDamage() {   // TODO 107 (Marek 12-12: "we must specify for each creature ...")
        Cos.CosWeapon w = Cos.WEAPON_OF.get("x-gun");
        Battle.Target wolf = Arena.target(Arena.FOES.get("wolves"), "Wolf", new java.util.Random(1));
        assertEquals(1, Battle.cosVersus(w, wolf), 1e-9, "a wolf of the pack");
        wolf.alpha = true;
        assertEquals(2, Battle.cosVersus(w, wolf), 1e-9, "the pack's sapient alpha");
        Battle.Target radmie = Arena.target(Arena.FOES.get("radmie"), "Radmie", new java.util.Random(1));
        assertTrue(radmie.radiation && !radmie.genes, "mutated by radiation (one category, 17th)");
        assertEquals(3, Battle.cosVersus(w, radmie), 1e-9, "the best x that applies");
        assertEquals("mutated by radiation", Battle.markSaid(w, radmie));
        Battle.Target spider = Arena.target(Arena.FOES.get("spider"), "Silk spider", new java.util.Random(1));
        assertTrue(spider.genes && !spider.radiation, "the Pirates' escapee");
        for (String k : java.util.List.of("ticks", "bees", "bee_queen", "bee_drones"))   // Marek 12-12, 17th: "created by Pirates"
            assertTrue(Arena.MARKS.get(k).genes() && !Arena.MARKS.get(k).radiation(), k);
        assertEquals(1, Battle.cosVersus(Cos.WEAPON_OF.get("x-blade"), radmie), 1e-9, "a weapon without marks to read");
        for (Arena.Foe f : Arena.FOES.values())
            assertTrue(f.machine() || Arena.MARKS.containsKey(f.key()), "every creature marked: " + f.key());
    }

    @Test
    void theRestOnlyWoundsIgnoreStimpaksAndHealByRest() {   // TODO 98 (Marek 12-12, 16th: "about stimpacks and similar having no effect")
        Character c = made();
        int max = c.hpMax();
        c.hp = max - 10;
        c.restOnly = 10;
        String r = Meds.inject(c, "Stimpak", new java.util.Random(1));
        assertEquals(max - 10, c.hp, r);
        c.hp = max - 15;   // a common wound on top
        Meds.inject(c, "Stimpak", new java.util.Random(1));
        assertEquals(max - 10, c.hp, "the common wound heals, the rest-only ones stay");
        assertEquals(4, c.healRest(4));
        assertEquals(6, c.restOnly, "rest heals them");
        Battle.Target t = Npcs.target("a figurant", c, Npcs.Side.HOSTILE);
        t.hp -= 3;
        t.restOnly = 3;
        Npcs.writeBack(t, c);
        assertEquals(9, c.restOnly, "a figurant's fight hands them on");
    }

    @Test
    void theMuzzleBlastClearsTheCloudsInFrontOfIt() throws Exception {   // TODO 98 (RULED 12-12: "in front of it")
        Zones zs = new Zones(Files.createTempDirectory("zones"));
        String wn = world.getName();
        Zones.Zone front = ball(wn, 3), behind = ball(wn, -3), far = ball(wn, 12), pollen = ball(wn, 2);
        pollen.gas = "pollen"; pollen.z1 = 1.5;   // the Trhač's cloud (Marek 12-12, 17th: "it should also remove Trhač pollen")
        Zones.Zone hall = new Zones.Zone();
        hall.world = wn; hall.gas = "smoke"; hall.x1 = 1; hall.x2 = 4; hall.y1 = 3; hall.y2 = 8; hall.z1 = -1; hall.z2 = 2;
        zs.list.addAll(java.util.List.of(front, behind, far, hall, pollen));
        assertEquals(2, Battle.clearSmoke(zs, new org.bukkit.Location(world, 0, 5, 0.5), new org.bukkit.Location(world, 20, 5, 0.5)));
        assertFalse(zs.list.contains(front) || zs.list.contains(pollen), "the smoke and the Trhač's pollen");
        assertTrue(zs.list.containsAll(java.util.List.of(behind, far, hall)), "behind it, beyond its reach, the GM's hall");
        assertTrue(Cos.WEAPON_OF.get("x-gun").clearsSmoke() && Cos.WEAPON_OF.get("x-gun").restOnly() && Cos.WEAPON_OF.get("x-gun").bleed() == 5);
    }

    private static Zones.Zone ball(String w, double x) {
        Zones.Zone z = new Zones.Zone();
        z.world = w; z.gas = "smoke"; z.ball = true; z.x1 = x; z.y1 = 5; z.z1 = 0.5; z.r = 1.5; z.rounds = 5;
        return z;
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
        assertTrue(plugin.roster.pop.unlocked.contains("Occultism"), "the whole faction may start with it (12-12), not only his group");
    }

    @Test
    void theFirstCharacterTakesHisListByItselfAndTheFormShowsItsPoints() throws Exception {   // TODO 97 (1), Marek 12-12
        assertTrue(withLists("{\"players\": {\"Tester\": [\"x-tag\", \"x-point\", \"x-sp\", \"x-sp\", \"x-tpl\"]}}").contains("1 players' lists"));
        Character sample = Character.sample("tester");
        int pool = sample.attributePoints();
        Cos.grant(sample, "x-sp", "");   // the GM granted one before the form: not a third
        Character draft = Character.sample("tester");
        assertEquals("", Cos.toForm(sample, draft, "tester", null));
        assertEquals(5, draft.cos.size(), "the skill points twice, the rest once");
        assertFalse(Cos.created(draft));
        assertTrue(draft.unlocked.contains("Orc"), "his template is on the form's list");
        assertTrue(Cos.freeTags(draft).contains("Rhetorics"), "his free tag on top of the three");
        assertEquals(pool + 1, draft.attributePoints(), "his point in the pool");
        String sum = Cos.summary(draft);
        assertTrue(sum.contains("13 points") && sum.contains("Skill points test \u00d7 2") && sum.contains("Template test"), sum);
        draft.unspentSkillPoints = 10;
        Cos.applyPending(draft);
        assertEquals(20, draft.unspentSkillPoints, "both +5 at the form's end");
    }

    @Test
    void aLaterCharacterTakesNoneOfThePcsPurchases() throws Exception {   // TODO 97 (2): "no, they should not, unless it is the open for everyone option"
        withLists("{\"players\": {\"tester\": [\"x-tag\"]}}");
        Character old = made();
        old.name = "Old Tester";
        Cos.grant(old, "x-tpl", "");
        Cos.grant(old, "x-trait", "");
        old.unlocked.add("M\u00fdvaloid");   // a people's own template: no purchase
        Character draft = Character.sample("tester");
        String r = Cos.toForm(old, draft, "tester", null);
        assertTrue(draft.cos.isEmpty(), "neither his purchases nor his list a second time");
        assertFalse(draft.unlocked.contains("Orc") || draft.unlocked.contains("Fast Shot"), "what they unlocked stays with the dead");
        assertTrue(draft.unlocked.contains("M\u00fdvaloid"), "his people's template follows him");
        assertTrue(r.contains("Old Tester"), r);
        assertEquals("", Cos.summary(draft));
    }

    @Test
    void aFactionOptionOnHisListOpensTheWholeFaction() throws Exception {   // Marek 12-12: "for the whole faction", not his group
        withLists("{\"players\": {\"tester\": [\"x-grp-occ\"]}}");
        String r = Cos.toForm(Character.sample("tester"), Character.sample("tester"), "tester", plugin.roster.pop);
        assertTrue(plugin.roster.pop.unlocked.contains("Occultism") && r.contains("whole faction"), r);
        assertTrue(Cos.toForm(Character.sample("tester"), Character.sample("tester"), "tester", null).contains("no faction loaded"));
    }

    @Test
    void aRepeatedPurchaseAppliesEachTime() {   // found 12-12: the second +5 skill points counted as applied already
        Character c = made();
        c.unspentSkillPoints = 0;
        Cos.grant(c, "x-sp", "");
        Cos.grant(c, "x-sp", "");
        Cos.grant(c, "x-point", "Strength");
        Cos.grant(c, "x-point", "Strength");
        assertEquals(10, c.unspentSkillPoints);
        assertTrue(c.cos.contains("x-sp#2") && c.cos.contains("x-point#2:Strength"), c.cos.toString());
        Character draft = Character.sample("tester");
        c.created = false;   // as if both were granted to the sample before its form
        Cos.carry(c, draft);
        assertTrue(draft.cos.contains("x-point") && draft.cos.contains("x-point#2"), "two free points again: " + draft.cos);
        Cos.revoke(c, "x-sp");
        assertTrue(c.cos.stream().noneMatch(e -> Cos.idOf(e).equals("x-sp")), "the GM takes them all back");
    }

    @Test
    void anUnknownOptionInAListIsRefusedWhenLoaded() throws Exception {
        assertTrue(withLists("{\"players\": {\"tester\": [\"no-such-option\"]}}").contains("cos-lists.json unreadable"));
        assertTrue(Cos.listOf("tester").isEmpty());
    }

    @Test
    void fastShotForTheGroupReachesTheTraitsPage() {   // TODO 97 (3): grp-fast-shot
        plugin.roster.pop.groupOrNew("Shooters");
        Character draft = Character.sample("tester");
        draft.group = "Shooters";
        java.util.function.Predicate<java.util.List<Data.Trait>> fast = l -> l.stream().anyMatch(t -> t.name().equals("Fast Shot"));
        assertFalse(fast.test(Forms.offeredTraits(plugin, draft)));
        plugin.roster.pop.unlocked.add("Fast Shot");
        assertTrue(fast.test(Forms.offeredTraits(plugin, draft)), "the faction's Fast Shot");
        Character other = Character.sample("tester2");
        other.group = "Diggers";
        assertTrue(fast.test(Forms.offeredTraits(plugin, other)), "the whole faction, whatever his group (12-12)");
        assertFalse(fast.test(Forms.offeredTraits(draft)), "not without the faction");
        plugin.roster.pop.unlocked.clear();
        plugin.roster.pop.group("Shooters").unlocked.add("Fast Shot");      // a group's older unlock counts for the whole faction
        assertTrue(fast.test(Forms.offeredTraits(plugin, other)));
    }
}
