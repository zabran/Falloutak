package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** A line of clones ({@link Clones}); TODO 52, RULED 12-12. */
class ClonesTest extends MockGame {
    private PlayerMock p;
    private Character c;
    private Population pop;
    private Population.Group g;

    @BeforeEach
    void him() {
        p = server.addPlayer("Line");
        c = plugin.character(p);
        c.created = true;
        c.name = "Line";
        c.effects.clear();
        pop = plugin.roster.pop;
        pop.groups.clear();
        pop.people.clear();
        g = new Population.Group();
        g.name = "Ours";
        g.heads = 3;
        pop.groups.add(g);
        c.group = "Ours";
        c.effects.add(new Character.Effect("CoS: a test", "cos", "cos:x", true, new int[7], new LinkedHashMap<>(Map.of(Clones.KEY, 3.0)), 0, null, 100));
    }

    @AfterEach
    void none() { pop.groups.clear(); pop.people.clear(); }

    private boolean has(String label) { return page().buttons().stream().anyMatch(b -> b.label().equals(label)); }

    @Test
    void aPersonBecomesHimInAWeekThreeTimes() {
        assertEquals("", Clones.infect(plugin, c, null));
        assertEquals(2, g.heads, "he is gone for good");
        assertFalse(Clones.ready(plugin, c));
        pop.worldHours += 167;
        assertFalse(Clones.ready(plugin, c));
        pop.worldHours += 1;
        assertTrue(Clones.ready(plugin, c));
        Population.Person q = new Population.Person();
        q.name = "Raider";
        q.captive = true;
        pop.people.add(q);
        assertTrue(Clones.infect(plugin, c, "Nobody").startsWith("!"));
        assertEquals("", Clones.infect(plugin, c, "Raider"));
        assertNull(pop.person("Raider"));
        assertEquals("", Clones.infect(plugin, c, null));
        assertEquals(0, Clones.left(c));
        assertTrue(Clones.infect(plugin, c, null).startsWith("!"), "three");
        assertEquals(1, g.heads);
    }

    @Test
    void onHisDeathHeGoesOnWholeATenthOfHisXpPoorer() {
        c.level = 5;
        c.xp = Rules.xpForLevel(5) + 1000;
        long xp = c.xp;
        int perks = c.perks.size(), traits = c.traits.size();
        List<String> genes = List.copyOf(c.genes);
        assertNull(c.fit(Data.IMPLANTS.get("Bone Lacing"), 3, null));
        c.outside = true;
        c.bleeding = 4;
        c.brokenLegs = 1;
        c.survival.put(Rules.Stat.PAIN, 90.0);
        c.survival.put(Rules.Stat.RADS, 600.0);
        c.survival.put(Rules.Stat.WATER, 1.0);
        p.getInventory().addItem(Items.make("thing:Power|2|1|Car battery", 2));
        assertTrue(Clones.goOn(plugin, p, c).startsWith("! you live"));
        c.dead = true;
        assertTrue(Clones.goOn(plugin, p, c).startsWith("! none is ready"));
        c.dead = false;
        Clones.infect(plugin, c, null);
        pop.worldHours += 200;
        c.dead = true;
        c.hp = -40;
        c.arrestAt = 3;
        Menus.actions(p);
        assertTrue(has("! Go on as your clone"));
        String r = Clones.goOn(plugin, p, c);
        assertTrue(r.contains("Bone Lacing"), r);
        assertFalse(c.dead);
        assertFalse(c.inArrest());
        assertEquals(c.hpMax(), c.hp);
        assertEquals(Math.max(Rules.xpForLevel(5), xp - xp / 10), c.xp);
        assertEquals(5, c.level);
        assertEquals(perks, c.perks.size());
        assertEquals(traits, c.traits.size());
        assertEquals(genes, c.genes);
        assertTrue(c.implants().isEmpty());
        assertEquals(0, c.bleeding);
        assertEquals(0, c.brokenLegs);
        assertEquals(0.0, c.survival.get(Rules.Stat.PAIN));
        assertEquals(0.0, c.survival.get(Rules.Stat.RADS));
        assertEquals(c.max(Rules.Stat.WATER), c.survival.get(Rules.Stat.WATER), 1e-9);
        assertTrue(c.armour.isEmpty());
        assertFalse(c.outside, "at home");
        assertEquals(0, java.util.Arrays.stream(p.getInventory().getContents()).filter(x -> x != null && "thing:Power|2|1|Car battery".equals(Items.id(x))).count(), "what he carried lies where he fell");
        assertEquals(2, Clones.left(c));
        assertFalse(Clones.ready(plugin, c), "he is that one now");
        assertEquals(3, Clones.most(c), "his purchase is himself");
    }

    @Test
    void everyFieldNamedAsHarmExists() {
        for (String n : Clones.HARM) assertDoesNotThrow(() -> Character.class.getDeclaredField(n), n);
    }
}
