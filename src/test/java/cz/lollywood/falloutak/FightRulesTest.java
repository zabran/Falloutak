package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.LivingEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.function.IntSupplier;

import static org.junit.jupiter.api.Assertions.*;

/** The fight rules of TODO 122 (fast fire, weapons on the belt), 123 (feet and boots), 124 (taking a man alive) and 175 (the flashbang). */
class FightRulesTest extends MockGame {
    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); Travel.season = 1; }

    private Battle.State fight(PlayerMock p, int raiders) {
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("raiders:pond"), "fight", raiders), true));
        Travel.sceneTerrain = "field";
        String r = Travel.battleMap(plugin, p, Arena.Mode.AMBUSH);
        assertFalse(r.startsWith("!"), r);
        Battle.State s = plugin.battle.state(p);
        s.ap = s.apAtAnchor = 40;
        s.enemyTurn = false;
        Location at = p.getLocation();
        for (int x = -14; x <= 14; x++) for (int z = -14; z <= 14; z++) {
            world.getBlockAt(at.getBlockX() + x, at.getBlockY() - 1, at.getBlockZ() + z).setType(Material.STONE);
            for (int k = 0; k < 5; k++) world.getBlockAt(at.getBlockX() + x, at.getBlockY() + k, at.getBlockZ() + z).setType(Material.AIR);
        }
        for (UUID u : s.fight.dummies) server.getEntity(u).teleport(at.clone().add(60, 0, 60));
        return s;
    }

    private static UUID first(Battle.State s) { return s.fight.dummies.get(0); }

    /** Sets a figure {@code dx, dz} blocks from him, looking at {@code yaw} (0 = to +z). */
    private LivingEntity put(PlayerMock p, UUID u, double dx, double dz, float yaw) {
        LivingEntity e = (LivingEntity) server.getEntity(u);
        Location l = p.getLocation().clone().add(dx, 0, dz);
        l.setYaw(yaw);
        l.setPitch(0);
        e.teleport(l);
        return e;
    }

    private static IntSupplier dice(int... r) { int[] k = {0}; return () -> r[Math.min(k[0]++, r.length - 1)]; }

    private static String item(String name) { return Items.madeId(Production.DESIGNS.values().stream().filter(d -> d.name.equals(name)).findFirst().orElseThrow()); }

    // ------------------------------------------------------------------ 123: the feet
    @Test
    void theFootTakesItsShareOfTheLegFromEverySide() {
        for (int stance = 0; stance < 3; stance++) for (int phi = 0; phi < 360; phi += 45) {
            Map<Rules.Part, Double> a = Rules.strikeShares(phi, false, false, 1, stance);
            assertEquals(1, a.values().stream().mapToDouble(x -> x).sum(), 1e-9);
            double foot = a.get(Rules.Part.LEFT_FOOT) + a.get(Rules.Part.RIGHT_FOOT), leg = a.get(Rules.Part.LEFT_LEG) + a.get(Rules.Part.RIGHT_LEG), of = foot / (foot + leg);
            if (stance != 1) assertTrue(of > 0.10 && of < 0.30, "about his 1/5: " + of + " at " + phi + ", stance " + stance);
            assertTrue(foot > 0 && leg > 0);
        }
        Map<Rules.Part, Double> f = Rules.strikeShares(0, false, false), s = Rules.strikeShares(90, false, false);
        assertTrue(s.get(Rules.Part.RIGHT_FOOT) / s.get(Rules.Part.RIGHT_LEG) > f.get(Rules.Part.RIGHT_FOOT) / f.get(Rules.Part.RIGHT_LEG), "a foot is longer than it is wide");
        assertEquals(Rules.Part.RIGHT_FOOT, Rules.part(0.05, 0.05, true));
        assertEquals(Rules.Part.LEFT_LEG, Rules.part(0.2, -0.05, true));
        assertEquals(Rules.Part.LEFT_LEG, Rules.Part.LEFT_FOOT.limb());
        assertEquals(Combat.critMultiplier(Rules.Part.LEFT_LEG, 4), Combat.critMultiplier(Rules.Part.LEFT_FOOT, 4), 1e-9, "a foot's crit is a leg's");
    }

    @Test
    void theBootsStopAHitOnTheFootAndTheTrousersOneOnTheLeg() {
        Character c = Character.sample("Boots");
        c.armour.clear();
        int foot0 = c.dtAt(Rules.Part.LEFT_FOOT, "Normal"), leg0 = c.dtAt(Rules.Part.LEFT_LEG, "Normal");
        assertEquals(leg0, foot0, "bare");
        c.armour.put("Feet", new Character.Worn("Army boots", "Feet", 100));
        assertEquals(foot0 + 2, c.dtAt(Rules.Part.LEFT_FOOT, "Normal"));
        assertEquals(leg0, c.dtAt(Rules.Part.LEFT_LEG, "Normal"), "the boots do nothing for the thigh");
        double before = c.armour.get("Feet").condition();
        c.blastHit(0, 60);
        assertTrue(c.armour.get("Feet").condition() < before, "a blast wears the boots by their share");
        assertEquals(Rules.Part.LEFT_FOOT, Battle.trapPart("held"));
        assertEquals(Rules.Part.LEFT_FOOT, Battle.trapPart("fall"));
        assertEquals(Rules.Part.LEFT_LEG, Battle.trapPart("cut"));
    }

    @Test
    void aSturdySoleStopsWhatLiesOnTheGround() {
        Character c = Character.sample("Soles");
        c.armour.clear();
        assertEquals(Character.SHOE_SOLE, c.soles(), 1e-9);
        double last = c.soles();
        for (String b : List.of("Rubber boots", "Work boots", "Safety boots", "Motocross boots")) {
            c.armour.put("Feet", new Character.Worn(b, "Feet", 100));
            assertTrue(c.soles() > last, b + " " + c.soles());
            last = c.soles();
        }
        assertEquals(1, last, 1e-9);
        double[] ground = new double[]{1};
        int bare = cuts(null), shod = cuts("Motocross boots");
        assertTrue(shod < bare * 0.8 && shod > bare * 0.45, "half the cuts wait underfoot, a third of those a shoe stops: " + shod + " of " + bare);
    }

    /** How often 4 000 scavengers cut themselves in 8 hours, with these boots. */
    private int cuts(String boots) {
        Character c = Character.sample("Scavenger");
        c.armour.clear();
        if (boots != null) c.armour.put("Feet", new Character.Worn(boots, "Feet", 100));
        double[] full = Forage.ground(Travel.map, 0, 0).clone();
        java.util.Arrays.fill(full, 1);
        Random r = new Random(5);
        int n = 0;
        for (int k = 0; k < 4000; k++) n += Forage.haul(c, full, "scavenge", 1, 8, 8, "clear", 1, r, false).harms().size();
        return n;
    }

    // ------------------------------------------------------------------ 124: taken alive
    @Test
    void aBluntBlowToSubdueIsAQuarterHarmAndKnocksOutAtHisHp() {
        assertTrue(Subdue.blunt(Battle.GEAR.get("Fists")) && Subdue.blunt(Battle.GEAR.get("Club")) && Subdue.blunt(Battle.GEAR.get("Police stun baton")));
        assertFalse(Subdue.blunt(Battle.GEAR.get("Combat knife")) || Subdue.blunt(Battle.GEAR.get("Spiked glove")) || Subdue.blunt(Battle.GEAR.get("9mm pistol")));
        Battle.Target t = Arena.target(Arena.FOES.get("raider"), "Raider", new Random(1));
        int hp = t.hp;
        assertEquals(2, Subdue.harm(11));
        assertTrue(Subdue.stun(t, hp - 1, false).contains("Stun " + (hp - 1) + " of " + hp));
        assertFalse(t.out);
        Subdue.fades(t);
        assertEquals(hp - 2, t.stun);
        assertTrue(Subdue.stun(t, 2, false).contains("OUT COLD, alive"));
        assertTrue(t.out && t.outOfIt() && !t.dead && t.outRounds >= 99);
        Combat.CritEffects kills = new Combat.CritEffects(false, false, false, false, false, false, false, false, true, "a blow");
        assertTrue(Subdue.soft(kills).knockedOut() && !Subdue.soft(kills).dies() && !Subdue.soft(kills).heartStops());
        Battle.Target m = Arena.target(Arena.FOES.values().stream().filter(Arena.Foe::machine).findFirst().orElseThrow(), "Robot", new Random(1));
        assertFalse(Subdue.works(m));
    }

    @Test
    void subdueAndFastFireAreWaysToAttackOfTheRightWeapons() {
        PlayerMock p = player();
        Battle.State s = fight(p, 1);
        Location at = p.getLocation().toBlockLocation();
        assertTrue(names(s, "Club", at).contains(Subdue.MODE));
        assertFalse(names(s, "Combat knife", at).contains(Subdue.MODE));
        s.guns = 49;
        assertFalse(names(s, "9mm pistol", at).stream().anyMatch(n -> n.startsWith(Battle.FAST)), "under Guns 50 no fast fire");
        s.guns = 50;   // the 209th (12-25): *"should come from the skill Gun at 50"*
        for (String w : List.of("9mm pistol", "Workshop pistol", "10mm Pistol")) assertTrue(names(s, w, at).contains(Battle.FAST + " (3)"), w);
        assertFalse(names(s, "10mm Pistol", at).stream().anyMatch(n -> n.startsWith("Burst")), "the workbook's burst is the finger's");
        for (String no : List.of("Hunting rifle", "Pump shotgun", "Pipe revolver", "7.62 assault rifle"))
            assertFalse(names(s, no, at).stream().anyMatch(n -> n.startsWith(Battle.FAST)), no);
        Battle.Mode f = plugin.battle.modes(s, Battle.GEAR.get("9mm pistol"), at).stream().filter(m -> m.name().startsWith(Battle.FAST)).findFirst().orElseThrow();
        assertEquals(3, f.ammo());
        assertEquals(Battle.GEAR.get("9mm pistol").modes.get(0).ap() + 1, f.ap());
        Character c = plugin.character(p);
        c.points[Rules.skillIndex("Guns")] += 80;
        plugin.battle.show(p, s, c, null);
        assertTrue(s.guns >= 50);
        plugin.battle.stop(p);
    }

    /** 235 (Marek 12-25): *"They should have the 9 mm and ... the finger-burst should come from the skill Gun at 50"*. */
    @Test
    void raidersPatrolsAndTradersCarryTheNineMillimetre() {
        for (String k : List.of("raider", "patrol", "trader")) {
            Battle.Target t = Arena.target(Arena.FOES.get(k), k, new Random(3));
            assertEquals("9mm pistol", t.gun.name, k);
            assertEquals("9mm pistol", t.weaponName, k);
            assertEquals(t.gun.magazine, t.ammo, k);
            assertTrue(t.gunHealth >= .25 * t.gun.maxHealth - 1e-9 && t.gunHealth <= .6 * t.gun.maxHealth + 1e-9, k + ": a used gun, " + t.gunHealth);
            Battle.Mode m = Raiders.burstMode(t);
            assertTrue(m != null && m.name().startsWith(Battle.FAST) && m.ammo() == 3 && m.ap() == Raiders.shotAp(t) + 1, k + ": Guns " + t.skill);
            t.skill = 49;
            assertNull(Raiders.burstMode(t), k + " under Guns 50: one shot at a time");
        }
        Battle.Target sec = Arena.target(Arena.FOES.get("security-robot"), "x", new Random(1));
        sec.skill = 10;
        assertEquals(10, Raiders.burstMode(sec).ammo(), "a gun's own burst needs no skill");
        assertEquals("9x19 rounds", Loot.roundsFor("9mm pistol").category);
        Production.Design ten = Loot.named("10mm Pistol"), nine = Loot.named("9mm pistol"), shop = Loot.named("Workshop pistol");
        assertTrue(ten.tier == 3 && nine.tier == 3 && shop.tier == 3 && ten.rarity > nine.rarity && nine.rarity > shop.rarity, "the 10 mm the rarest, the workshop's the commonest");
    }

    private List<String> names(Battle.State s, String w, Location at) { return plugin.battle.modes(s, Battle.GEAR.get(w), at).stream().map(Battle.Mode::name).toList(); }

    @Test
    void theChokeNeedsHisBackAndHisIgnorance() {
        PlayerMock p = player();
        Battle.State s = fight(p, 2);
        UUID u = first(s);
        Battle.Target t = s.fight.targets.get(u);
        Character c = plugin.character(p);
        c.points[Rules.skillIndex("Athletics")] += 300;
        t.surprised = true;
        put(p, u, 0, 1.2, 180);   // he stands before him and looks at him
        assertFalse(Subdue.near(p, plugin.battle, s).contains(u));
        put(p, u, 0, 1.2, 0);     // his back to him
        assertTrue(Subdue.near(p, plugin.battle, s).contains(u));
        put(p, u, 0, 4, 0);
        assertFalse(Subdue.near(p, plugin.battle, s).contains(u), "out of reach");
        put(p, u, 0, 1.2, 0);
        int ap = s.ap;
        String r = Subdue.choke(p, plugin.battle, u);
        assertTrue(r.contains("out cold, alive"), r);
        assertEquals(ap - Subdue.CHOKE_AP, s.ap);
        assertTrue(t.out && !t.dead);
        assertEquals(t.hpMax, t.hp, "no harm to him");
        // below the need a roll: failed, he knows of him
        UUID v = s.fight.dummies.get(1);
        Battle.Target w = s.fight.targets.get(v);
        w.surprised = true;
        w.a[Rules.S] = w.a[Rules.E] = 60;   // a giant: past his skill
        put(p, v, 0, 1.2, 0);
        plugin.battle.d100 = dice(99);
        s.ap = s.apAtAnchor = 40;
        r = Subdue.choke(p, plugin.battle, v);
        assertTrue(r.contains("tears free"), r);
        assertFalse(w.out);
        assertFalse(Subdue.near(p, plugin.battle, s).contains(v) && w.surprised, "he is on his guard");
        plugin.battle.stop(p);
    }

    // ------------------------------------------------------------------ 175: the flashbang
    @Test
    void theFlashBlindsWhoFacesItAndTwiceAsLongThroughNightVision() {
        PlayerMock p = player();
        Battle.State s = fight(p, 3);
        List<UUID> us = s.fight.dummies;
        Location boom = p.getLocation().clone().add(0, 0, 8);
        Battle.Target faces = s.fight.targets.get(us.get(0)), away = s.fight.targets.get(us.get(1)), night = s.fight.targets.get(us.get(2));
        night.night = true;
        put(p, us.get(0), 0, 11, 180);
        put(p, us.get(1), 2, 11, 0);
        put(p, us.get(2), -2, 11, 180);
        String r = Subdue.burst(plugin.battle, s, boom, 0);
        assertTrue(faces.blind && faces.dazzled && faces.dazzle == 1, r);
        assertFalse(away.blind, r);
        assertEquals(2, night.dazzle, r);
        assertEquals(Subdue.BANG_AP, faces.apLoss);
        assertEquals(Subdue.BANG_AP, away.apLoss, "the bang needs no eyes");
        Bodies.wearsOff(faces);
        assertTrue(faces.blind, "his next turn");
        Bodies.wearsOff(faces);
        assertFalse(faces.blind);
        Bodies.wearsOff(night); Bodies.wearsOff(night);
        assertTrue(night.blind);
        Bodies.wearsOff(night);
        assertFalse(night.blind);
        assertFalse(s.blind, "8 blocks off, the thrower is out of its reach");
        assertEquals(0, Subdue.blinds(true, false, true), "a wall between");
        plugin.battle.stop(p);
    }

    @Test
    void theThrowerWhoLooksAtItIsBlindToo() {
        PlayerMock p = player();
        Battle.State s = fight(p, 1);
        Location l = p.getLocation(); l.setYaw(0); l.setPitch(0); p.teleport(l);
        String r = Subdue.burst(plugin.battle, s, p.getLocation().clone().add(0, 0, 3), 0);
        assertTrue(s.blind, r);
        s.enemyTurn = false;
        Subdue.wearsOff(s);
        assertTrue(s.blind, "the turn he threw it in does not count");
        Subdue.wearsOff(s);
        assertFalse(s.blind);
        plugin.battle.stop(p);
    }

    @Test
    void theFlashbangIsAnItemOfTheBelt() {
        Production.Design d = Items.made(item(Subdue.FLASHBANG));
        assertEquals("Grenades", d.category);
        assertEquals(3, d.tier);
        assertEquals("flashgren", Battle.beltKind(Items.make(item(Subdue.FLASHBANG), 2)));
        assertEquals("flash", Makes.THROWN.get(Subdue.FLASHBANG));
    }

    // ------------------------------------------------------------------ 122: a weapon on the belt
    @Test
    void aWeaponPutOnTheBeltIsInTheFightLoaded() {
        assertEquals("9mm pistol", Battle.beltWeapon(Items.make(item("9mm pistol"), 1)).name);
        assertEquals("Hand cannon", Battle.beltWeapon(Items.make(item("Hand cannon"), 1)).name, "a long gun on its sling (the 60th: his loaded cannons)");
        assertNull(Battle.beltWeapon(Items.make("gear:Stimpak", 1)));
        assertNull(Battle.beltWeapon(null));
    }

    private static String heard(PlayerMock p) { StringBuilder b = new StringBuilder(); for (String m; (m = p.nextMessage()) != null; ) b.append(m).append('\n'); return b.toString(); }

    private static org.bukkit.inventory.ItemStack made(String category, String name, int n) { return Items.made(Production.design(category, name), n, 100); }

    @Test
    void theThirdPistolComesFromTheBeltLoadedForNothing() {
        PlayerMock p = player();
        var inv = p.getInventory();
        inv.clear();
        inv.setItem(0, made("Pistols", "9mm pistol", 1));
        inv.setItem(1, made("Rifles", "Hand cannon", 1));
        inv.setItem(3, made("Pistols", ".357 revolver", 1));
        inv.setItem(20, made("9x19 rounds", "9x19 ball", 30));
        inv.setItem(21, made(".357 rounds", Production.DESIGNS.values().stream().filter(d -> d.category.equals(".357 rounds")).findFirst().orElseThrow().name, 12));
        Battle.State s = fight(p, 1);
        Battle.Weapon rev = Battle.GEAR.get(".357 revolver");
        assertEquals(rev.tag, plugin.battle.id(inv.getItem(3)), "it hangs where he put it");
        assertEquals(6, s.ammo.get(rev.tag), "loaded");
        assertNotNull(s.source.get(rev.tag));
        int ap = s.ap;
        inv.setHeldItemSlot(3);
        assertEquals(ap, s.ap, "drawn for nothing");
        plugin.battle.stop(p);
        assertEquals(1, java.util.Arrays.stream(inv.getContents()).filter(it -> it != null && String.valueOf(Items.id(it)).contains(".357 revolver")).count(), "and it is his again after the fight");
    }

    @Test
    void aRaiderIsBeatenOutColdAliveWithAClub() {
        PlayerMock p = player();
        p.getInventory().clear();
        p.getInventory().setItem(0, made("Hammers", "Club", 1));
        Battle.State s = fight(p, 1);
        UUID u = first(s);
        Battle.Target t = s.fight.targets.get(u);
        Location l = p.getLocation(); l.setYaw(0); l.setPitch(10); p.teleport(l);
        put(p, u, 0, 1.3, 180);
        p.getInventory().setHeldItemSlot(0);
        Battle.Weapon club = Battle.GEAR.get("Club");
        List<Battle.Mode> ms = plugin.battle.modes(s, club, p.getLocation().toBlockLocation());
        int k = 0;
        while (!ms.get(k).name().equals(Subdue.MODE)) k++;
        s.mode.put("Club", k);
        plugin.battle.d100 = dice(1, 60);   // a hit, no crit
        int hits = 0;
        while (!t.out && !t.dead && hits < 40 && plugin.battle.state(p) != null) {
            s.ap = s.apAtAnchor = 40;
            s.lastLeft = 0;   // the held button counts once: a new click
            put(p, u, 0, 1.3, 180);
            plugin.battle.d100 = dice(1, 60);
            server.getPluginManager().callEvent(new org.bukkit.event.player.PlayerInteractEvent(p, org.bukkit.event.block.Action.LEFT_CLICK_AIR, p.getInventory().getItemInMainHand(), null,
                    org.bukkit.block.BlockFace.SELF, org.bukkit.inventory.EquipmentSlot.HAND));
            hits++;
        }
        assertTrue(t.out && !t.dead && t.hp > 0, "HP " + t.hp + ", stun " + t.stun + " after " + hits + "\n" + heard(p));
        assertTrue(t.hp >= t.hpMax * 0.6, "a quarter of the harm: " + t.hp + " of " + t.hpMax);
    }
}
