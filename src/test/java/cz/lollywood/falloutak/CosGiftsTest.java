package cz.lollywood.falloutak;

import org.bukkit.Material;
import org.bukkit.entity.EntityType;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffectType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 52 (the CoS shop's 12-12 rulings the plugin can run), on MADE-UP options (`cos-test.json`; the real ones are the GM's): the
 * gifts are numbers in the private cos.json read by generic keys: a built-in device ({@code gear:<item>}), a danger sense and its
 * Survival against an ambush, a digger's speed and Haste with a shovel, and a state the GM switches on and off (no Pain, +20, never
 * knocked out).
 */
class CosGiftsTest extends MockGame {

    @BeforeEach
    void options() throws Exception {
        Path dir = Files.createTempDirectory("cos");
        try (var in = CosGiftsTest.class.getResourceAsStream("/cos-test.json")) { Files.copy(in, dir.resolve("cos.json")); }
        assertTrue(Cos.load(dir).contains("24 options"));
    }

    @AfterEach
    void none() { Cos.OPTIONS.clear(); Cos.LISTS.clear(); Travel.scene.clear(); }

    private static Character made() {
        Character c = Character.sample("tester");
        c.created = true;
        return c;
    }

    /** A gift by its generic key, as an option's numbers give it. */
    private static Character gifted(Object... kv) {
        Character c = made();
        java.util.Map<String, Double> o = new java.util.LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) o.put((String) kv[i], ((Number) kv[i + 1]).doubleValue());
        c.effects.add(new Character.Effect("CoS: a test", "cos", "cos:t", true, new int[7], o, 0, null, 100));
        return c;
    }

    @Test
    void theFightersGifts() {   // TODO 52: a reload −1 AP, AC, AC without armour, an unarmed blow −1 AP, melee damage
        Character plain = made(), c = gifted("reload_ap", -1, "ac", 5, "ac_bare", 10, "ap_unarmed", -1, "melee_dmg", 2);
        Battle.Weapon rifle = Battle.GEAR.values().stream().filter(w -> !w.melee() && w.magazine > 5 && w.reload == 0 && Battle.reloadAp(plain, w, false) >= 2 && Battle.reloadAp(plain, w, false) < 20).findFirst().orElseThrow();
        assertEquals(Battle.reloadAp(plain, rifle, false) - 1, Battle.reloadAp(c, rifle, false), rifle.name);
        for (Battle.Weapon w : Battle.GEAR.values()) if (!w.melee()) assertTrue(Battle.reloadAp(c, w, true) >= 1, w.name);
        Battle.Weapon bow = Battle.GEAR.values().stream().filter(w -> w.crossbow && w.cockSt >= 6).findFirst().orElseThrow();
        assertEquals(Battle.NO_COCK, Battle.reloadAp(gifted("reload_ap", -1), 1, bow, false, false), "too strong a draw stays too strong");
        assertEquals(plain.armourAc() + 15, c.armourAc());
        c.armour.put("Chest", new Character.Worn("Metal Armor", "Chest", 80));
        plain.armour.put("Chest", new Character.Worn("Metal Armor", "Chest", 80));
        assertEquals(plain.armourAc() + 5, c.armourAc(), "in armour only the plain one");
        Battle.Weapon fists = Battle.GEAR.get("Fists"), knife = Battle.GEAR.get("Combat knife");
        assertEquals(fists.modes.get(0).ap() - 1, Battle.apOf(c, fists, fists.modes.get(0)));
        assertEquals(Battle.apOf(plain, knife, knife.modes.get(0)), Battle.apOf(c, knife, knife.modes.get(0)));
        assertEquals(Battle.handBonus(plain, plain.attrs(false), knife) + 2, Battle.handBonus(c, c.attrs(false), knife));
        assertEquals(Battle.handBonus(plain, plain.attrs(false), rifle), Battle.handBonus(c, c.attrs(false), rifle), "no gun");
    }

    @Test
    void aChargeGrowsWithTheWayRunAtTheFoe() {
        Character c = gifted("charge", 2);
        Battle.Weapon axe = Battle.GEAR.get("Felling axe");
        org.bukkit.Location foe = new org.bukkit.Location(world, 10.5, 5, 0.5), at = new org.bukkit.Location(world, 9.5, 5, 0.5);
        java.util.function.DoubleFunction<Integer> from = x -> Cos.charge(c, axe, new org.bukkit.Location(world, x, 5, 0.5), at, foe);
        assertEquals(java.util.List.of(0, 2, 6, 8, 8), java.util.List.of(from.apply(9.5), from.apply(8.5), from.apply(6.5), from.apply(5.5), from.apply(-9.5)), "+2 a block, 8 at most");
        assertEquals(0, Cos.charge(c, axe, new org.bukkit.Location(world, 11.5, 5, 0.5), at, foe), "not when he ran round it");
        assertEquals(0, Cos.charge(c, Battle.GEAR.values().stream().filter(w -> !w.melee()).findFirst().orElseThrow(), new org.bukkit.Location(world, 0, 5, 0.5), at, foe));
        assertEquals(0, Cos.charge(made(), axe, new org.bukkit.Location(world, 0, 5, 0.5), at, foe));
    }

    @Test
    void theDarkAndTheGroundOverHimHelpWhoIsGiftedForThem() {
        Character c = gifted("sneak_dark", 30, "sneak_below", 20, "dark_step", 0.5);
        org.bukkit.Location l = new org.bukkit.Location(world, 40.5, 5, 40.5), k = l.clone().add(3, 0, 0);
        org.mockbukkit.mockbukkit.block.BlockMock head = world.getBlockAt(40, 6, 40), end = world.getBlockAt(43, 6, 40);
        boolean dark = Cos.dark(l);
        assertEquals(dark ? 30 : 0, Cos.sneak(c, l), 1e-9);
        assertEquals(dark && Cos.dark(k) ? 0.5 : 1, Cos.darkStep(c, l, k), 1e-9);
        assertEquals(1, Cos.darkStep(made(), l, k), 1e-9);
        assertEquals(0, Cos.sneak(made(), l), 1e-9);
        assertNotNull(head);
        assertNotNull(end);
    }

    @Test
    void theGiftsForLessonsResearchAndInsects() {
        Character muse = gifted("research", 1.25);
        Production.Worker a = new Production.Worker("pc:x", "x", muse, 1, "A"), b = new Production.Worker("person:b", "b", made(), 1, "B");
        assertEquals(1.25, Cos.research(List.of(b, a)), 1e-9);
        assertEquals(1, Cos.research(List.of(b)), 1e-9);
        assertTrue(Cos.numbers(new int[7], java.util.Map.of("lesson", 2.0)).contains("his lessons teach x2"));
        assertTrue(Cos.numbers(new int[7], java.util.Map.of("insect_biology", 40.0)).contains("Biology +40 % with bees and insects"));
        assertTrue(Cos.numbers(new int[7], java.util.Map.of("dark_step", 0.5)).contains("50 % of the AP"));
    }

    @Test
    void aShovelBlowCostsOneApLessWithTheGift() {   // TODO 52 (Marek 12-12: "fighting with specifically shovels should also use -1 AP")
        Character c = made();
        Battle.Weapon sh = Battle.GEAR.get("Steel shovel");
        assertEquals(5, Battle.apOf(c, sh, sh.modes.get(0)), "a shovel is a poor weapon: slow");
        Cos.grant(c, "x-dig", "");
        assertEquals(4, Battle.apOf(c, sh, sh.modes.get(0)));
        Battle.Weapon axe = Battle.GEAR.get("Felling axe");
        assertEquals(axe.modes.get(0).ap(), Battle.apOf(c, axe, axe.modes.get(0)), "only a shovel's blow");
        Production.Design d = Production.DESIGNS.values().stream().filter(x -> x.name.equals("Steel shovel")).findFirst().orElseThrow();
        assertEquals(Material.IRON_SHOVEL, Items.made(d, 1, 100).getType(), "its item digs, and takes the gift's Haste");
    }

    @Test
    void greenThumbRaisesTheHarvestOfEveryFieldHisGroupWorks() {   // TODO 52 (RULED 12-12: "+25 % ... while he leads it")
        Character lead = made();
        lead.group = "Farmers";
        Cos.grant(lead, "x-dig", "");
        Production.Worker pc = new Production.Worker("pc:x", "lead", lead, 1, "Farmers");
        Production.Worker member = new Production.Worker("person:a", "a (Farmers)", Character.sample("a"), 1, "Farmers");
        Production.Worker other = new Production.Worker("person:b", "b (Others)", Character.sample("b"), 1, "Others");
        Production.Workforce atWork = () -> List.of(pc, member, other);
        Production.Building field = new Production.Building();
        field.kind = "Field";
        assertEquals(1.25, Production.greenThumb(field, atWork, List.of(member)), 1e-9, "a field his group works, he at work in the base");
        assertEquals(1.25, Production.greenThumb(field, atWork, List.of(pc)), 1e-9, "a field he works himself");
        assertEquals(1, Production.greenThumb(field, atWork, List.of(other)), 1e-9, "another group's");
        assertEquals(1, Production.greenThumb(field, () -> List.of(member, other), List.of(member)), 1e-9, "he is not at work");
        field.kind = "Grow room";
        assertEquals(1.25, Production.greenThumb(field, atWork, List.of(member)), 1e-9, "a greenhouse under lamps too");
        field.kind = "Apiary";
        assertEquals(1, Production.greenThumb(field, atWork, List.of(member)), 1e-9, "honey is no crop");
    }

    @Test
    void aBuiltInDetectorAndGeigerCountAsCarried() {   // the Stalker (RULED 12-12): a built-in anomaly detector II and a Geiger counter
        Character c = made();
        assertTrue(c.builtInGear().isEmpty());
        assertTrue(Cos.grant(c, "x-gear", "").contains("a built-in Anomaly detector II"));
        assertEquals(List.of("gear:Anomaly detector II", "gear:Geiger counter"), c.builtInGear());
        Map<String, Integer> carry = new TreeMap<>();
        for (String g : c.builtInGear()) carry.putIfAbsent(g, 1);
        assertEquals(2, Anomalies.detectorTier(carry), "the detector of tier II, with no gear");
        Cos.revoke(c, "x-gear");
        assertTrue(c.builtInGear().isEmpty(), "taken back with the grant");
    }

    @Test
    void theDangerSenseAddsToTheAmbushCheckAndWarnsOfAnUnseenGroup() {   // the 6th sense (RULED 12-12)
        Character c = made();
        assertEquals(c.skill("Survival"), Travel.scouting(List.of(c)), 1e-9);
        Cos.grant(c, "x-sense", "");
        assertEquals(c.skill("Survival") + 10, Travel.scouting(List.of(c)), 1e-9, "Survival +10 against an ambush (on top of his Perception +1)");
        c.name = "Sensitive";
        Travel.use(WorldMapTest.fixture());
        try {
            assertEquals("", Travel.dangerSensed(List.of(c)), "nothing in the scene");
            Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("raiders:pond"), "fight", 2), true));
            assertEquals("", Travel.dangerSensed(List.of(c)), "a spotted group needs no sense");
            Travel.scene.clear();
            Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("raiders:pond"), "fight", 2), false));
            assertTrue(Travel.dangerSensed(List.of(c)).contains("Sensitive: something is wrong"));
            assertEquals("", Travel.dangerSensed(List.of(made())), "only who has it");
        } finally { Travel.map = null; Travel.file = null; }
    }

    @Test
    void theDangerSenseWarnsOfAHostileCreatureNearOnceAMinute() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        c.created = true;
        Cos.grant(c, "x-sense", "");
        plugin.hud.gifts(p, c);
        assertNull(p.nextComponentMessage(), "nothing near");
        p.getWorld().spawnEntity(p.getLocation().add(40, 0, 0), EntityType.ZOMBIE);
        plugin.hud.gifts(p, c);
        var m = p.nextComponentMessage();
        assertNotNull(m);
        assertTrue(net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(m).contains("Something is wrong"));
        plugin.hud.gifts(p, c);
        assertNull(p.nextComponentMessage(), "not again within the minute");
    }

    @Test
    void aDiggerDigsTwiceAsFastAndHasHasteWithAShovel() {   // Shovel proficiency (RULED 12-12)
        PlayerMock p = player();
        Character c = plugin.character(p);
        c.created = true;
        assertEquals(30, Travel.digMinutes("Spike pit", c));
        Cos.grant(c, "x-dig", "");
        assertEquals(15, Travel.digMinutes("Spike pit", c), "a spike pit in 15 minutes");
        assertEquals(10, Travel.digMinutes("Deadfall", c));
        plugin.hud.gifts(p, c);
        assertFalse(p.hasPotionEffect(PotionEffectType.HASTE), "not with an empty hand");
        p.getInventory().setItemInMainHand(new ItemStack(Material.IRON_SHOVEL));
        plugin.hud.gifts(p, c);
        assertEquals(1, p.getPotionEffect(PotionEffectType.HASTE).getAmplifier(), "Haste II");
    }

    @Test
    void theGmSwitchesAStateOnAndOff() {   // Possessed (RULED 12-12): immune to Pain and its paralysis, +20, the GM's switch
        Character c = made();
        c.survival.put(Rules.Stat.PAIN, 0.0);
        double guns = c.skill("Guns");   // without the Pain stage's own penalty
        c.survival.put(Rules.Stat.PAIN, 80.0);
        assertTrue(Cos.toggle(c, "x-state").startsWith("!"), "not his");
        Cos.grant(c, "x-state", "");
        assertTrue(c.painFelt() > 0, "nothing before the switch");
        String on = Cos.toggle(c, "x-state");
        assertTrue(on.contains("ON") && on.contains("feels no Pain"), on);
        assertEquals(0, c.painFelt(), 1e-9);
        assertTrue(c.stages().stream().noneMatch(Character::isPainStage), "no Pain stage, no paralysis by it");
        assertEquals(guns + 20, c.skill("Guns"), 1e-9);
        assertEquals(1, c.other("no_knockout"), 1e-9);
        assertTrue(Cos.toggle(c, "x-state").contains("OFF"));
        assertTrue(c.painFelt() > 0, "the Pain is felt again");
        assertTrue(c.skill("Guns") < guns, "the Pain's penalty is back too");
        assertTrue(Cos.toggle(c, "x-tag").startsWith("!"), "an option with nothing to switch");
    }

    @Test
    void aStateNeverKnockedOutStaysConscious() {
        Arena.use = world;
        Travel.use(WorldMapTest.fixture());
        Travel.here("Roadside");
        try {
            PlayerMock a = player();
            Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("raiders:pond"), "fight", 1), true));
            Travel.sceneTerrain = "field";
            assertFalse(Travel.battleMap(plugin, a, Arena.Mode.AMBUSH).startsWith("!"));
            Battle.State s = plugin.battle.state(a);
            Character c = plugin.character(a);
            c.cos.add("x-state");
            Cos.toggle(c, "x-state");
            Combat.CritEffects fx = new Combat.CritEffects(false, false, true, false, false, false, false, false, false);
            StringBuilder log = new StringBuilder();
            plugin.battle.hitPlayer(a, s, c, a.getLocation(), 1, fx, true, 3, log);
            assertTrue(log.toString().contains("You stay conscious"), log.toString());
            assertEquals(0, s.lostTurns, "no turn lost");
        } finally { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); }
    }

    @Test
    void aRageOnceAnHourNeverInTheCrashThenThePainItHeldOff() {   // Berserk (RULED 12-12)
        Character c = made();
        assertTrue(Cos.rageStart(c, 1).startsWith("!"), "no rage of his");
        Cos.grant(c, "x-rage", "");
        int ap = c.apMax();
        c.survival.put(Rules.Stat.PAIN, 40.0);
        double felt = c.painFelt();
        String on = Cos.rageStart(c, 3);
        assertTrue(on.startsWith("RAGE TEST") && on.contains("cannot aim") && on.contains("-20 % to hit") && on.contains("10 rounds"), on);
        assertEquals(ap + 2, c.apMax());
        assertEquals(0, c.painFelt(), 1e-9, "no Pain felt");
        assertEquals(1, c.other("no_knockout"), 1e-9);
        assertTrue(Cos.rageStart(c, 3).startsWith("!"), "one at a time");
        assertEquals(4, Cos.rageRounds(c, 7));
        String end = Cos.rageEnd(c, "a test");
        assertTrue(end.contains("the crash") && end.contains("+25"), end);
        assertFalse(Cos.raging(c));
        assertTrue(c.apMax() <= ap - 2, "AP -2 (and A -2) in the crash");
        assertEquals(felt + 25, c.painFelt(), 1e-9, "the Pain it held off, +25 at once");
        assertTrue(Cos.rageRefused(c).contains("crash"), "never during the crash");
        Hud.pass(c, 61);
        assertFalse(Cos.crashing(c), "the crash lasts an hour");
        assertEquals("", Cos.rageRefused(c), "an hour after it began: again");
    }

    @Test
    void aRageInAFightTakesItsApGivesItsOwnAndEndsWithNoFoeInSight() {
        Arena.use = world;
        Travel.use(WorldMapTest.fixture());
        Travel.here("Roadside");
        try {
            PlayerMock a = player();
            Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("raiders:pond"), "fight", 1), true));
            Travel.sceneTerrain = "field";
            assertFalse(Travel.battleMap(plugin, a, Arena.Mode.AMBUSH).startsWith("!"));
            Battle.State s = plugin.battle.state(a);
            Character c = plugin.character(a);
            assertTrue(plugin.battle.rage(a, c).startsWith("!"), "no rage of his");
            c.cos.add("x-rage");
            int ap = s.ap;
            String r = plugin.battle.rage(a, c);
            assertFalse(r.startsWith("!"), r);
            assertEquals(ap - 1 + 2, s.ap, "1 AP for it, its +2 at once");
            assertTrue(s.noAim, "no aimed modes");
            assertTrue(plugin.battle.rage(a, c).startsWith("!"), "not twice");
            s.fight.round += 10;
            assertEquals("10 rounds", plugin.battle.rageOver(a, s, c));
            s.fight.round -= 10;
            for (Battle.Target t : s.targets.values()) t.dead = true;
            assertEquals("no foe in sight", plugin.battle.rageOver(a, s, c));
        } finally { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); }
    }

    @Test
    void aRageEndsWithItsFight() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        c.created = true;
        Cos.grant(c, "x-rage", "");
        Cos.rageStart(c, 1);
        plugin.hud.gifts(p, c);
        assertFalse(Cos.raging(c), "out of a fight it ends");
        assertTrue(Cos.crashing(c));
    }

    @Test
    void aWebMasterSetsAHoldingTrapAndThrowsANetBetter() {   // Web master (RULED 12-12): +70 % with a restrictive trap, a thrown net or bolas
        Character c = made();
        Data.TrapDef bear = Data.TRAPS.get("Bear trap"), pit = Data.TRAPS.get("Spike pit");
        double base = Battle.trapSkill(c, bear);
        assertEquals(0, Battle.restrainToHit(c, Battle.GEAR.get("Net")));
        Cos.grant(c, "x-web", "");
        assertEquals(base + 70, Battle.trapSkill(c, bear), 1e-9, "a trap that holds");
        assertEquals(Battle.weaponSkill(c, pit.kind()), Battle.trapSkill(c, pit), 1e-9, "not a pit");
        assertEquals(70, Battle.restrainToHit(c, Battle.GEAR.get("Net")));
        assertEquals(70, Battle.restrainToHit(c, Battle.GEAR.get("Bolas")));
        assertEquals(0, Battle.restrainToHit(c, Battle.GEAR.get("Javelin")), "not a plain throw");
    }
}
