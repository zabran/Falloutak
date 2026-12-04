package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 77, the Mývalové people (round 8: *"the Mývalové - accepted"*, *"The Mývalové as an NPC people - yes. They will be locked to
 * players unless they join their faction."*; round 9: *"Set P +3 and A +4 - these 2 are all they are about."*; `09d` §1: the Pirates'
 * uplift of raccoons, ~30 in burrows round Křemešník, child-sized, night eyes, a little speech, scavengers and traders, negotiable):
 * their kind on the world map (fixed dens, met at night, in peace a trade), their talk, their figures on the battle map.
 */
class MyvaloveTest extends MockGame {

    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); }

    private WorldMap.Kind kind() { return Travel.map.kinds.get("creature:myvalove"); }

    private double kindHp() { return kind().hp(); }

    @Test
    void theirFigureIsAChildSizedMyvaloidWithAScavengersKnife() {
        Arena.Foe f = Arena.FOES.get("myvalove");
        assertNotNull(f);
        assertEquals(5 + 3, f.a()[Rules.P], "the template's P +3 on a 5 (round 9: all they are about)");
        assertEquals(5 + 4, f.a()[Rules.A], "and its A +4");
        assertEquals(Data.TEMPLATES.get("Mývaloid").hp(), f.templateHp(), "the template's HP");
        // OPEN 69, RULED 12-04 (9): "the figures get the player's 18 HP - yes, exactly." (its 23 kg is its template's own body)
        assertEquals(Rules.hpMax(f.a(), f.templateHp()), f.hp(), "a player's HP: S + 2 E + the template's");
        assertEquals(18, f.hp());
        assertTrue(Rules.bodyHp(f.massKg(), f.a(), f.templateHp()) < f.hp(), "the human's 70 kg would shrink it twice");
        assertEquals(18, kindHp(), "the world map's kind carries it too");
        assertTrue(f.scale() < 0.7, "child-sized");
        assertFalse(f.wears().isEmpty(), "a Mannequin, so the kind's skins show");
        assertTrue(f.watchful(), "night eyes and big ears: never ambushed");
        for (String w : f.weapons()) {
            Battle.Weapon x = Battle.GEAR.get(w);
            assertNotNull(x, w);
            assertTrue(x.melee() && x.minStrength <= f.a()[Rules.S], w + ": light enough for its Strength " + f.a()[Rules.S]);
        }
        Battle.Target t = Arena.target(f, "Mýval", new Random(2));
        assertTrue(t.xp > 0);
    }

    @Test
    void theirDensAreFixedAndMetAtNightAsTraders() {
        WorldMap.Kind k = kind();
        assertNotNull(k, "the sim's DENS reach the export");
        assertEquals("trade", k.peace(), "met in peace they trade");
        assertTrue(k.people());
        assertEquals(1.0, k.night(), 1e-9);
        assertTrue(k.day() < 0.2, "out at night");
        assertTrue(k.hostile() <= 0.05, "rarely hostile: negotiable");
        assertEquals(List.of("myvalove_1", "myvalove_2", "myvalove_3"), Travel.map.looks.get("creature:myvalove").skins());
        assertEquals("myvalove", Arena.foe("creature:myvalove").key());
        assertTrue(Arena.watchful(Arena.Mode.AMBUSH, List.of(new Arena.Group(k, 3, true))));
    }

    @Test
    void theyTalkAsPeopleTheCreaturesStillDoNot() {
        assertTrue(Talks.talks(kind()), "an NPC people, negotiable");
        assertFalse(Talks.talks(Travel.map.kinds.get("creature:hornets")), "a creature kind met as a sight");
        assertFalse(Talks.talks(Travel.map.kinds.get("creature:eagleowl")));
        assertTrue(Talks.talks(Travel.map.kinds.get("traders")));
        Travel.Met m = new Travel.Met(new WorldMap.Encounter(kind(), "trade", 3), true);
        assertTrue(Talks.talks(m));
        assertEquals("trade", m.e.type());
    }

    @Test
    void aHostileGroupIsThreeOfThemOnTheBattleMap() {
        PlayerMock a = player();
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(kind(), "fight", 3), true));
        Travel.sceneTerrain = "forest";
        String r = Travel.battleMap(plugin, a, Arena.Mode.TALK);
        assertFalse(r.startsWith("!"), r);
        var targets = plugin.battle.state(a).fight.targets.values();
        assertEquals(3, targets.size());
        for (Battle.Target t : targets) {
            assertTrue(t.name.startsWith("Mýval"), t.name);
            assertTrue(t.melee && Arena.FOES.get("myvalove").weapons().contains(t.weaponName), t.name + ": a scavenger's knife, " + t.weaponName);
        }
        plugin.battle.stop(a);
    }

    @Test
    void theirCleverPawsAreASneakBonusNotLocks() {
        // Marek 12-04 (8): "Opening locks - just sneak bonus seem enough for that." (the +20 EXAMPLE, as the Cat frame's)
        Character m = Part3Test.of("Mývaloid", 5, 5, 5, 5, 5, 5, 5);
        Character h = Part3Test.of("Human", 5, 5, 5, 5, 5, 5, 5);
        int a = m.attrs(false)[Rules.A];
        assertEquals(9, a, "A +4 on a 5");
        assertEquals(3 * a + 20, m.skill("Sneak"), 1e-9, "Sneak = 3 A + the Clever paws' 20");
        assertEquals(15, h.skill("Sneak"), 1e-9, "a human of fives: 3 A");
        assertEquals(20.0, Data.gene("Clever paws").skills().get("Sneak"), 1e-9, "the gene itself, for a therapy");
        assertTrue(Data.gene("Clever paws").text().contains("Sneak +20"), Data.gene("Clever paws").text());
        assertFalse(Data.gene("Clever paws").text().contains("opening locks"), "no lock-opening of its own");
    }

    @Test
    void theirSkinsAreRaccoons() throws Exception {
        for (int i = 1; i <= 3; i++) {
            BufferedImage im = ImageIO.read(new File("pack/assets/falloutak/textures/entity/people/myvalove_" + i + ".png"));
            assertEquals(64, im.getWidth());
            assertEquals(64, im.getHeight());
            // the head's front face is (8, 8)-(16, 16): the mask over its rows 2-4 darker than the fur of row 0, the muzzle row 6 paler
            assertTrue(lum(im, 8, 8 + 3) < lum(im, 11, 8 + 0) / 2, "the mask, myvalove_" + i);
            assertTrue(lum(im, 11, 8 + 6) > lum(im, 11, 8 + 0), "the white muzzle, myvalove_" + i);
            assertTrue(lum(im, 8 + 2, 8 + 3) > lum(im, 8, 8 + 3) * 2, "the eyes' glint in the mask, myvalove_" + i);
        }
    }

    private static double lum(BufferedImage im, int x, int y) {
        int c = im.getRGB(x, y);
        return 0.3 * ((c >> 16) & 255) + 0.59 * ((c >> 8) & 255) + 0.11 * (c & 255);
    }
}
