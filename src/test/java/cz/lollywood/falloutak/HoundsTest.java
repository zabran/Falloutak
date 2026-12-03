package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.LivingEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 77, the Pirates' templated dogs (round 7, Marek: *"lets give them some really crazy T4 templates, like the teaser for one, or fire
 * breath for hell dog"*; `09d` §1, *"great, I agree"*): a pack of five, one of each template in turn: the taser dog (an Electrical bite:
 * the shock), the hell dog (a Fire breath at 3 blocks), the ghost dog (unseen until it bites), the howler (a howl like a flashbang), the
 * armoured dog (DT 3).
 */
class HoundsTest extends MockGame {

    static final List<String> V = List.of("hound_taser", "hound_hell", "hound_ghost", "hound_howler", "hound_armoured");

    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); }

    /** The pack on the battle map: its figures by name. */
    private Map<String, UUID> pack(PlayerMock a) {
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("creature:hounds"), "fight", 5), true));
        Travel.sceneTerrain = "field";
        String r = Travel.battleMap(plugin, a, Arena.Mode.AMBUSH);
        assertFalse(r.startsWith("!"), r);
        Location here = a.getLocation();
        for (int x = -4; x <= 4; x++) for (int z = -30; z <= 30; z++) for (int y = 0; y <= 4; y++)
            world.getBlockAt(here.getBlockX() + x, here.getBlockY() + y, here.getBlockZ() + z).setType(Material.AIR);
        Map<String, UUID> m = new LinkedHashMap<>();
        plugin.battle.state(a).fight.targets.forEach((u, t) -> m.put(t.name, u));
        return m;
    }

    /** Only the one named stays in the fight, {@code dz} blocks in front of him. */
    private UUID only(PlayerMock a, Map<String, UUID> m, String name, double dz) {
        UUID keep = null;
        for (Map.Entry<String, UUID> e : m.entrySet()) {
            Battle.Target t = plugin.battle.state(a).fight.targets.get(e.getValue());
            if (e.getKey().startsWith(name)) keep = e.getValue();
            else { t.hp = 0; t.dead = true; }
        }
        assertNotNull(keep, name + " in " + m.keySet());
        Location at = a.getLocation().clone().add(0, 0, dz);
        at.setDirection(a.getLocation().toVector().subtract(at.toVector()).setY(0));
        server.getEntity(keep).teleport(at);
        return keep;
    }

    private String turn(PlayerMock a) {
        said(a);
        plugin.battle.d100 = () -> 30;   // a plain hit, no crit
        plugin.battle.endTurnFor(a);
        Battle.Fight f = plugin.battle.state(a).fight;
        for (int i = 0; i < 200 && f.enemyPhase && !f.over; i++) server.getScheduler().performTicks(20);
        return said(a);
    }

    @Test
    void fiveTemplatesOverAFeralDog() {
        Arena.Foe base = Arena.FOES.get("hounds"), dog = Arena.FOES.get("dogs");
        assertEquals(V, base.variants(), "the pack's five");
        long dogXp = Arena.xpOfKey("dogs");
        for (String k : V) {
            Arena.Foe f = Arena.FOES.get(k);
            assertNotNull(f, k);
            assertTrue(Arena.xpOfKey(k) >= dogXp, k + ": " + Arena.xpOfKey(k) + " against a feral dog's " + dogXp);
            assertTrue(f.runAway() < dog.runAway(), k + ": bred to fight");
        }
        assertEquals("Electrical", Arena.FOES.get("hound_taser").attackType());
        Arena.Foe hell = Arena.FOES.get("hound_hell");
        assertEquals("Fire", hell.attackType());
        assertEquals(3, hell.reach(), "a breath at 3 blocks");
        assertTrue(hell.fire() != null && hell.fire()[0] > 0, "its own hide does not burn");
        assertTrue(Arena.FOES.get("hound_ghost").unseen());
        assertEquals(5, Arena.FOES.get("hound_howler").howl(), 1e-9, "a flashbang's ringing reach");
        assertEquals(dog.dt() + 3, Arena.FOES.get("hound_armoured").dt(), "scales: DT +3");
    }

    @Test
    void thePackIsOneOfEachInTurn() {
        for (int n = 0; n < 7; n++)
            assertEquals(V.get(n % 5), Arena.kitFor("creature:hounds", 2, new Random(1), n).key(), "figure " + n);
        assertEquals(5, Arena.mix("creature:hounds").size());
        assertTrue(Arena.mix("creature:dogs").isEmpty(), "a feral pack is plain dogs");
        PlayerMock a = player();
        Map<String, UUID> m = pack(a);
        for (String name : List.of("Taser dog", "Hell dog", "Ghost dog", "Howler", "Armoured dog"))
            assertTrue(m.keySet().stream().anyMatch(s -> s.startsWith(name)), name + " in " + m.keySet());
        plugin.battle.stop(a);
    }

    @Test
    void theWorldMapHasThePacks() {
        WorldMap.Kind k = Travel.map.kinds.get("creature:hounds");
        assertNotNull(k, "the sim's row reaches the export");
        for (double s : k.season()) assertEquals(1, s, 1e-9, "all year");
        assertTrue(k.hostile() >= 0.8, "bred to fight");
        assertEquals("hounds", Arena.foe("creature:hounds").key());
    }

    @Test
    void theTaserDogsBiteShocks() {
        PlayerMock a = player();
        only(a, pack(a), "Taser dog", 1);
        String heard = turn(a);
        assertTrue(heard.contains("Taser dog") && heard.contains("attacks you (bite"), heard);
        assertTrue(heard.contains("Electrical") && heard.contains("The shock:"), heard);
        plugin.battle.stop(a);
    }

    @Test
    void theHellDogBreathesFireFromThreeBlocks() {
        PlayerMock a = player();
        Character c = plugin.character(a);
        only(a, pack(a), "Hell dog", 3);
        int hp = c.hp;
        String heard = turn(a);
        assertTrue(heard.contains("Hell dog") && heard.contains("attacks you (breath"), heard);
        assertTrue(heard.contains(" Fire;") && heard.contains("your Fire DT"), heard);
        assertTrue(heard.contains("you are on fire"), heard);
        assertTrue(c.hp < hp);
        plugin.battle.stop(a);
    }

    @Test
    void theGhostDogIsUnseenUntilItBites() {
        PlayerMock a = player();
        Map<String, UUID> m = pack(a);
        UUID u = only(a, m, "Ghost dog", 1);
        Battle.Target t = plugin.battle.state(a).fight.targets.get(u);
        assertTrue(t.unseen && ((LivingEntity) server.getEntity(u)).isInvisible(), "its chameleon skin");
        assertNotNull(Battle.unaimable(t, false), "nothing to aim at");
        String heard = turn(a);
        assertTrue(heard.contains("appears at your side"), heard);
        assertFalse(t.unseen);
        assertFalse(((LivingEntity) server.getEntity(u)).isInvisible(), "seen once it bit");
        assertNull(Battle.unaimable(t, false), "now it can be shot");
        plugin.battle.stop(a);
    }

    @Test
    void theHowlStunsLikeAFlashbangUnlessTheEarsAreCovered() {
        PlayerMock a = player();
        Character c = plugin.character(a);
        only(a, pack(a), "Howler", 3);
        assertTrue(c.deafProof(), "the demo character's Audio Implant IV (a howl does not stun him: the earplugs test's case)");
        c.effects.removeIf(e -> e.other().getOrDefault("deaf_proof", 0.0) > 0);
        assertEquals(0, c.earProtection(), "worn: " + c.wearing);
        assertFalse(c.deafProof());
        String heard = turn(a);
        assertTrue(heard.contains("Howler") && heard.contains("howls (" + Raiders.HOWL_AP + " AP)"), heard);
        assertTrue(heard.contains("stunned: AP -" + Raiders.HOWL_LOSS + " next turn"), heard);
        assertTrue(c.ringingUntil > c.now(), "the flashbang's ringing");
        heard = turn(a);
        assertFalse(heard.contains("howls"), "again only after " + Raiders.HOWL_EVERY + " rounds: " + heard);
        plugin.battle.stop(a);
    }

    @Test
    void earplugsKeepTheStunOut() {
        PlayerMock a = player();
        Character c = plugin.character(a);
        c.effects.removeIf(e -> e.other().getOrDefault("deaf_proof", 0.0) > 0);   // not the demo's implant: the earplugs alone
        assertFalse(c.deafProof());
        c.wearing.add("Earplugs");
        only(a, pack(a), "Howler", 3);
        String heard = turn(a);
        assertTrue(heard.contains("howls") && heard.contains("your ears are covered"), heard);
        assertFalse(heard.contains("stunned: AP"), heard);
        plugin.battle.stop(a);
    }

    @Test
    void unaimableIsTheSwarmOrTheUnseen() {
        Battle.Target t = Arena.target(Arena.FOES.get("dogs"), "Feral dog", new Random(1));
        assertNull(Battle.unaimable(t, false));
        t.swarm = 2;
        assertTrue(Battle.unaimable(t, true).contains("nothing to strike"));
        t.swarm = 0;
        t.unseen = true;
        assertTrue(Battle.unaimable(t, false).contains("cannot see it"));
    }
}
