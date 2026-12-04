package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 77, the Pirates' eagle-owl (a candidate, Marek 12-02: *"eagle-owl - could be."*; my pitch, OPEN 59 (3): a big night raptor,
 * silent in flight, a stoop from above at the head (blinds or knocks down), snatches a small thing from a pack; rare, a boss in the
 * Javořice hills): its statblock, its kind on the world map, the stoop at the head, the snatch and its flight off with the thing.
 */
class EagleOwlTest extends MockGame {

    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); }

    private UUID owl(PlayerMock a) {
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("creature:eagleowl"), "fight", 1), true));
        Travel.sceneTerrain = "field";
        String r = Travel.battleMap(plugin, a, Arena.Mode.TALK);
        assertFalse(r.startsWith("!"), r);
        assertFalse(plugin.battle.state(a).fight.enemiesFirst, "a talk gone wrong: his turn first");
        Location here = a.getLocation();
        for (int x = -3; x <= 3; x++) for (int z = -10; z <= 120; z++) for (int y = 0; y <= 6; y++)
            world.getBlockAt(here.getBlockX() + x, here.getBlockY() + y, here.getBlockZ() + z).setType(Material.AIR);
        UUID u = plugin.battle.state(a).fight.targets.keySet().iterator().next();
        Location at = here.clone().add(0, Drones.HOVER, 8);
        at.setDirection(here.toVector().subtract(at.toVector()).setY(0));
        server.getEntity(u).teleport(at);
        return u;
    }

    private void enemies(Battle.Fight f) { for (int i = 0; i < 200 && f.enemyPhase && !f.over; i++) server.getScheduler().performTicks(20); }

    private String turn(PlayerMock a) {
        said(a);
        plugin.battle.endTurnFor(a);
        enemies(plugin.battle.state(a).fight);
        return said(a);
    }

    /** No small thing in his pack (the storage's rows above the hotbar), and his head bare or under a hard hat. */
    private void kit(PlayerMock a, boolean hardHat) {
        for (int i = 9; i < 36; i++) a.getInventory().setItem(i, null);
        a.getInventory().setHelmet(hardHat ? Items.piece(new Character.Worn("Hard hat", "Head", 80)) : null);
    }

    private int count(PlayerMock a, String id, int from, int to) {
        int n = 0;
        for (int i = from; i < to; i++) { ItemStack it = a.getInventory().getItem(i); if (id.equals(Items.id(it))) n += it.getAmount(); }
        return n;
    }

    @Test
    void itsStatblockIsTheLargestWildFemaleScaledUp() {
        Arena.Foe f = Arena.FOES.get("eagleowl");
        assertNotNull(f);
        assertEquals(4.6 * Math.pow(1.2 / 0.75, 3), f.massKg(), 0.05, "the largest female's 4.6 kg at 75 cm, by its length cubed to 1.2 m");
        assertEquals(Rules.bodyHp(f.massKg(), f.a(), Rules.BODY_TEMPLATE_HP), f.hp());
        assertTrue(f.drone().flying() && !f.machine() && f.fromAbove() && f.stoop() && f.snatch() && f.watchful());
        assertEquals(15, f.drone().move());
        assertEquals("eagleowl", f.creature(), "our own model (Marek 12-04: \"just as always, please create the model\")");
        assertEquals(org.bukkit.entity.Parrot.class, Creatures.KINDS.get("eagleowl").base(), "Minecraft has no owl: a grey parrot under it");
        Arena.Part talons = f.parts().get(0);
        assertEquals(java.util.List.of("Eagle-owl talons", "Hard weapon parts", 1, 2), java.util.List.of(talons.name(), talons.row(), talons.tier(), talons.rarity()),
                "with the claws: Hard weapon parts I R2 (the claw knuckles' row)");
        Battle.Target t = Arena.target(f, "Eagle-owl", new Random(1));
        assertTrue(t.flying() && t.melee && t.stoop && t.snatch);
        assertFalse(Arena.FOES.get("hornets").stoop() || Arena.FOES.get("hornets").snatch(), "the others keep their own strikes");
        assertTrue(t.xp > 0);
    }

    @Test
    void itsModelHasEveryAnimationTheGamePlays() throws Exception {
        // tools/models/eagleowl.py: met in the air, its idle a hover; the stoop played on every strike (Raiders: Creatures.play)
        com.google.gson.JsonObject m = com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(
                java.nio.file.Path.of("models/eagleowl.bbmodel"))).getAsJsonObject();
        java.util.Set<String> names = new java.util.HashSet<>();
        for (var a : m.getAsJsonArray("animations")) names.add(a.getAsJsonObject().get("name").getAsString());
        for (String a : Creatures.KINDS.get("eagleowl").animations()) assertTrue(names.contains(a), a);
        assertTrue(names.containsAll(java.util.List.of("idle_fly", "walk_fly")), "BetterModel's own names for a flyer: " + names);
        assertTrue(Creatures.KINDS.get("eagleowl").cries().contains("stoop"));
    }

    @Test
    void theGmSpawnsItAsAGreyParrotWithoutTheModel() {
        PlayerMock gm = player();
        gm.setOp(true);
        assertTrue(Creatures.command(gm, new String[]{"spawn", "eagleowl"}).startsWith("Eagle-owl spawned as the stand-in"));
        org.bukkit.entity.LivingEntity o = Creatures.nearest(gm);
        assertInstanceOf(org.bukkit.entity.Parrot.class, o);
        assertEquals("eagleowl", Creatures.kindOf(o).name());
        assertTrue(Creatures.command(gm, new String[]{"play", "stoop"}).startsWith("Playing stoop."));
        o.remove();
    }

    @Test
    void theWorldMapHasItAsANightKind() {
        WorldMap.Kind k = Travel.map.kinds.get("creature:eagleowl");
        assertNotNull(k, "the sim's boss row reaches the export");
        assertEquals("eagleowl", Arena.foe("creature:eagleowl").key());
        assertEquals(1.0, k.night(), 1e-9);
        assertTrue(k.day() < 0.1, "out at night");
    }

    @Test
    void theStoopBlindsABareHeadAndThrowsDownACoveredOne() {
        Combat.CritEffects none = Combat.critEffects(Rules.Part.HEAD, 0, new int[]{5, 5, 5, 5, 5, 5, 5});
        Combat.CritEffects bare = Raiders.stoop(none, false, 0), hat = Raiders.stoop(none, true, 0), lying = Raiders.stoop(none, true, 2);
        assertTrue(bare.blinded() && !bare.knockedDown(), "its talons in the eyes");
        assertTrue(hat.knockedDown() && !hat.blinded(), "the headgear takes the talons, the blow throws him down");
        assertFalse(lying.knockedDown() || lying.blinded(), "lying already: no further down");
        assertTrue(Raiders.stoop(Raiders.stoop(none, true, 1), false, 0).blinded(), "a crouch is thrown down too; the crit's own effects kept");
        Combat.CritEffects crit = new Combat.CritEffects(false, false, true, false, false, false, false, false, false);
        assertTrue(Raiders.stoop(crit, true, 0).knockedOut(), "a crit's knockout stays");
    }

    @Test
    void itsStoopLandsOnTheHeadAndRakesABareHeadsEyes() {
        PlayerMock a = player();
        Character c = plugin.character(a);
        kit(a, false);
        UUID u = owl(a);
        plugin.battle.d100 = () -> 30;   // a plain hit, no crit
        int hp = c.hp;
        String heard = turn(a);
        assertTrue(heard.contains("Eagle-owl attacks you (talons"), heard);
        assertTrue(heard.contains("HIT on your head"), heard);
        assertTrue(heard.contains("talons rake your eyes") && heard.contains("You are blinded"), heard);
        assertTrue(plugin.battle.state(a).blind);
        assertTrue(c.hp < hp);
        assertFalse(plugin.battle.state(a).fight.targets.get(u).flees, "nothing small in his pack: it stays to fight");
        plugin.battle.stop(a);
    }

    @Test
    void headgearTakesTheTalonsAndTheBlowThrowsHimDown() {
        PlayerMock a = player();
        Character c = plugin.character(a);
        kit(a, true);
        owl(a);
        assertFalse(c.has("Stonewall") || c.other("no_knockdown") > 0, "nothing keeps him on his feet");
        plugin.battle.d100 = () -> 30;
        String heard = turn(a);
        assertTrue(heard.contains("HIT on your head"), heard);
        assertTrue(heard.contains("talons strike your headgear: the blow throws you down") && heard.contains("You are knocked down: prone"), heard);
        assertFalse(plugin.battle.state(a).blind, "the hat kept the eyes");
        assertEquals(2, plugin.battle.state(a).stance(), "prone");
        plugin.battle.stop(a);
    }

    @Test
    void itSnatchesOnlyASmallThingFromThePack() {
        PlayerMock a = player();
        kit(a, false);
        a.getInventory().setItem(0, Items.make("chem:Aspirin", 3));   // the hotbar: in his hands, never snatched
        a.getInventory().setItem(20, Items.make("gear:Air bottle", 1));   // 3 kg: too big
        a.getInventory().setItem(22, Items.make("gear:Stimpak", 2));   // the fight counts his Stimpaks on the belt: not this
        assertNull(Raiders.snatch(a, new Random(1)), "nothing small in the pack that the fight does not count");
        a.getInventory().setItem(21, Items.make("chem:Aspirin", 2));
        ItemStack took = Raiders.snatch(a, new Random(1));
        assertNotNull(took);
        assertEquals("chem:Aspirin", Items.id(took));
        assertEquals(1, took.getAmount(), "one unit");
        assertEquals(1, count(a, "chem:Aspirin", 9, 36), "one left in the pack");
        assertEquals(3, count(a, "chem:Aspirin", 0, 9), "the hotbar's untouched");
        assertEquals(1, count(a, "gear:Air bottle", 9, 36));
        assertEquals(2, count(a, "gear:Stimpak", 9, 36));
    }

    @Test
    void itFliesOffWithWhatItSnatchedAndItIsLost() {
        PlayerMock a = player();
        kit(a, true);
        a.getInventory().setItem(21, Items.make("chem:Aspirin", 2));   // in his pack before the fight
        UUID u = owl(a);
        plugin.battle.d100 = () -> 30;
        String heard = turn(a);
        Battle.Target t = plugin.battle.state(a).fight.targets.get(u);
        assertTrue(heard.contains("It tears your Aspirin from your pack and makes off with it"), heard);
        assertEquals(1, heard.split("Eagle-owl attacks you", -1).length - 1, "the thing in its talons: no second strike: " + heard);
        assertNotNull(t.snatched);
        assertTrue(t.flees);
        assertEquals(1, count(a, "chem:Aspirin", 9, 36));
        String flew = "";
        for (int i = 0; i < 8 && !t.escaped; i++) {
            String h = turn(a);
            assertFalse(h.contains("attacks you"), "fleeing, it strikes no more: " + h);
            flew += h;
        }
        assertTrue(t.escaped, flew);
        assertTrue(flew.contains("Eagle-owl flies off with your Aspirin: GONE, and your thing with it."), flew);
        server.getScheduler().performTicks(100);
        assertNull(plugin.battle.state(a), "the fight over, his own gear back");
        assertEquals(1, count(a, "chem:Aspirin", 0, 41), "the one it took is lost with it");
    }

    @Test
    void broughtDownItGivesTheThingBack() {
        PlayerMock a = player();
        Character c = plugin.character(a);
        kit(a, true);
        a.getInventory().setItem(21, Items.make("chem:Aspirin", 1));
        UUID u = owl(a);
        plugin.battle.d100 = () -> 30;
        turn(a);
        Battle.State s = plugin.battle.state(a);
        Battle.Target t = s.fight.targets.get(u);
        assertNotNull(t.snatched);
        assertEquals(0, count(a, "chem:Aspirin", 0, 41));
        t.hp = -20;   // shot down before it got away
        t.dead = true;
        said(a);
        assertTrue(plugin.battle.checkOver(a, s, c));
        assertNull(t.snatched);
        assertEquals(1, count(a, "chem:Aspirin", 0, 41), "back from its talons");
        assertTrue(said(a).contains("You take your Aspirin back from the Eagle-owl's talons."));
        server.getScheduler().performTicks(100);
        assertNull(plugin.battle.state(a), "the fight over, his own gear back");
        assertEquals(1, count(a, "chem:Aspirin", 0, 41), "and kept in it");
    }

    @Test
    void aBreakingFlyerFliesOffInsteadOfStriking() {
        // found with the eagle-owl: a giant hornet under its run-away level had kept stinging
        PlayerMock a = player();
        Character c = plugin.character(a);
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("creature:hornets"), "fight", 1), true));
        Travel.sceneTerrain = "field";
        assertFalse(Travel.battleMap(plugin, a, Arena.Mode.AMBUSH).startsWith("!"));
        Location here = a.getLocation();
        for (int x = -3; x <= 3; x++) for (int z = -10; z <= 120; z++) for (int y = 0; y <= 6; y++)
            world.getBlockAt(here.getBlockX() + x, here.getBlockY() + y, here.getBlockZ() + z).setType(Material.AIR);
        UUID u = plugin.battle.state(a).fight.targets.keySet().iterator().next();
        server.getEntity(u).teleport(here.clone().add(0, Raiders.STING_HEIGHT, 1));
        Battle.Target h = plugin.battle.state(a).fight.targets.get(u);
        h.hp = 1;   // under its 20 %
        int hp = c.hp;
        String heard = turn(a);
        assertTrue(heard.contains("Giant hornet breaks and runs"), heard);
        assertTrue(heard.contains("Giant hornet flies") && heard.contains("away") || heard.contains("GONE"), heard);
        assertFalse(heard.contains("attacks you"), heard);
        assertEquals(hp, c.hp);
        plugin.battle.stop(a);
    }
}
