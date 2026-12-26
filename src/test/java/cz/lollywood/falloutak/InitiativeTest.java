package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * THE ROUND'S ORDER (05-BATTLE §1, RULED 11-14: *"from round 2 everyone by Sequence"*; 11-13: the shared turn only where no enemy with
 * initiative stands between the players; Marek 11-30: Baldur's Gate 3's way, *"So yes."*): round 1 the sides, the one who starts
 * first; from round 2 every figure by its Initiative, neighbours of one side as one block (the party's at once), a tie to the party.
 */
class InitiativeTest extends MockGame {

    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); }

    /** Two players on one battle map with two raiders (Initiative 2 × PE 6 = 12): {@code fast}'s Perception 10, {@code slow}'s the given. */
    private Battle.Fight fight(PlayerMock fast, PlayerMock slow, int slowP, Arena.Mode mode) {
        plugin.character(fast).base[Rules.P] = 10;
        plugin.character(slow).base[Rules.P] = slowP;
        for (PlayerMock x : List.of(fast, slow)) plugin.character(x).points[Rules.skillIndex("Pilot")] -= plugin.character(x).skill("Pilot");   // no pilot's reflex here (the 214th: 1 for every 10)
        plugin.character(fast).hp = plugin.character(slow).hp = 1000;   // they live through the raiders' shots
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("raiders:pond"), "fight", 2), true));
        Travel.sceneTerrain = "road";
        String r = Travel.battleMap(plugin, fast, mode);
        assertFalse(r.startsWith("!"), r);
        Battle.Fight f = plugin.battle.fightOf(fast);
        assertSame(f, plugin.battle.fightOf(slow), "one fight for the party");
        f.forced = true;   // the raiders stay in it whatever the party's power
        return f;
    }

    private static List<Boolean> sides(List<Battle.TurnBlock> bs) { return bs.stream().map(Battle.TurnBlock::party).toList(); }

    private void enemies(Battle.Fight f) {
        for (int i = 0; i < 200 && f.enemyPhase && !f.over; i++) server.getScheduler().performTicks(20);
        server.getScheduler().performTicks(40);
    }

    @Test
    void roundOneIsTheSidesThenEveryoneByInitiative() {
        PlayerMock p = player(), q = player(2.5, 0.5, false);
        Battle.Fight f = fight(p, q, 2, Arena.Mode.AMBUSH);
        assertEquals(20, plugin.character(p).initiative());
        assertEquals(4, plugin.character(q).initiative());
        assertEquals(List.of(true, false), sides(plugin.battle.order(f)), "round 1: the party's ambush first, then the raiders");
        assertEquals(Set.of(p.getUniqueId(), q.getUniqueId()), Set.copyOf(plugin.battle.order(f).get(0).who()), "all of the party at once");
        f.round = 2;
        List<Battle.TurnBlock> bs = plugin.battle.order(f);
        assertEquals(List.of(true, false, true), sides(bs), "round 2: the fast one, the raiders (12), the slow one");
        assertEquals(List.of(p.getUniqueId()), bs.get(0).who());
        assertEquals(List.of(q.getUniqueId()), bs.get(2).who());
        assertEquals(2, bs.get(1).who().size(), "the raiders one block, one by one");
        plugin.character(q).base[Rules.P] = 6;   // 12: a tie with the raiders goes to the party
        assertEquals(List.of(true, false), sides(plugin.battle.order(f)), "no enemy between them: one block");
        assertEquals(2, plugin.battle.order(f).get(0).who().size());
        plugin.character(q).base[Rules.P] = 2;
        f.talk = new Battle.Talk(p.getUniqueId(), p.getName(), "the raiders", "Rhetorics", 0);
        assertEquals(List.of(true, false), sides(plugin.battle.order(f)), "while a talk is on: the sides");
        f.talk = null;
        plugin.battle.stop(p);
        plugin.battle.stop(q);
    }

    @Test
    void anAmbushedPartyLetsThemFirstInRoundOne() {
        PlayerMock p = player(), q = player(2.5, 0.5, false);
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("raiders:pond"), "fight", 2), false));
        Travel.sceneTerrain = "road";
        plugin.character(p).hp = plugin.character(q).hp = 1000;
        assertTrue(Travel.battleMap(plugin, p, Arena.Mode.AMBUSHED).startsWith("AMBUSHED"));
        Battle.Fight f = plugin.battle.fightOf(p);
        assertEquals(List.of(false, true), sides(f.blocks), "round 1: they started it");
        assertTrue(f.enemyPhase, "they act first");
        plugin.battle.stop(p);
        plugin.battle.stop(q);
    }

    @Test
    void eachBlockPlaysInTurnTheSlowOneWaitsForTheRaiders() {
        PlayerMock p = player(), q = player(2.5, 0.5, false);
        Battle.Fight f = fight(p, q, 2, Arena.Mode.AMBUSH);
        Battle.State sp = plugin.battle.state(p), sq = plugin.battle.state(q);
        assertFalse(sp.enemyTurn || sq.enemyTurn, "round 1: both at once");
        plugin.battle.endTurnFor(p);
        assertFalse(f.enemyPhase, "the shared turn ends when both have ended theirs");
        plugin.battle.endTurnFor(q);
        enemies(f);   // the raiders' round 1, then round 2: the fast one leads it
        assertFalse(f.over);
        assertEquals(2, f.round);
        assertFalse(sp.enemyTurn, "the fast one's turn");
        assertTrue(sq.enemyTurn, "the slow one waits: the raiders come between them");
        assertEquals(Set.of(p.getUniqueId()), f.turn);
        plugin.battle.endTurnFor(q);
        assertFalse(f.enemyPhase, "not his turn yet: nothing moves");
        said(q);
        plugin.battle.endTurnFor(p);
        enemies(f);   // the raiders, then the slow one
        assertFalse(f.over);
        assertEquals(2, f.round, "still round 2");
        assertFalse(sq.enemyTurn, "now the slow one's turn");
        assertTrue(sp.enemyTurn, "the fast one waits for round 3");
        plugin.battle.endTurnFor(q);
        server.getScheduler().performTicks(40);
        assertEquals(3, f.round, "round 3");
        assertFalse(sp.enemyTurn, "the fast one leads it again");
        plugin.battle.stop(p);
        plugin.battle.stop(q);
    }

    @Test
    void theFiguresInitiativeIsTwiceItsPerception() {
        Battle.Target t = new Battle.Target("x");
        assertEquals(2 * t.a[Rules.P], Battle.initiative(t));
        assertEquals(0, Battle.initiative(null));
    }
}
