package cz.lollywood.falloutak;

import io.papermc.paper.chat.ChatRenderer;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.HashSet;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The GM in an NPC's body (Marek 12-04 (11): *"could you add some system where GM can exchange body with NPC, to make it clear who is
 * talking (to be able to add a bit of a body language into the game as GM)?"*): he takes over the figure he looks at; the others do not
 * see him; it goes and looks where he does; his chat is its; he leaves it and is himself where he stood.
 */
class PossessTest extends MockGame {

    @AfterEach
    void clean() { Possess.byGm.clear(); }

    /** A still figure 5 blocks in front of the GM (he looks east, along +x). */
    private LivingEntity figureBefore(PlayerMock g) {
        Location l = g.getLocation().clone();
        l.setYaw(-90);
        l.setPitch(0);
        g.teleport(l);
        LivingEntity e = (LivingEntity) world.spawnEntity(l.clone().add(5, 0, 0), EntityType.PILLAGER);
        e.customName(Component.text("Cellar gang guard"));
        return e;
    }

    @Test
    void heTakesOverTheFigureHeLooksAtTheOthersSeeOnlyItAndHeLeavesIt() {
        PlayerMock g = player();
        PlayerMock a = player(0.5, 3.5, false);
        LivingEntity npc = figureBefore(g);
        Location was = g.getLocation().clone();
        assertSame(npc, Possess.lookedAt(g));
        Menus.gm(g);
        clickAndClose("Take over the NPC you look at");
        assertTrue(said(g).contains("You are Cellar gang guard now"), said(g));
        assertTrue(Possess.held(npc.getUniqueId()));
        assertFalse(a.canSee(g), "the others do not see him");
        assertEquals(npc.getLocation().getX(), g.getLocation().getX(), 1e-9, "he stands in its place");
        Location moved = g.getLocation().clone().add(2, 0, 1);
        moved.setYaw(45);
        g.teleport(moved);
        plugin.possess.tick();
        assertEquals(moved.getX(), npc.getLocation().getX(), 1e-9, "it goes where he goes");
        assertEquals(45, npc.getLocation().getYaw(), 1e-6, "it looks where he looks");
        assertEquals("! you hold Cellar gang guard: leave it first", plugin.possess.take(g, npc));
        Menus.gm(g);
        clickAndClose("Leave Cellar gang guard's body");
        assertTrue(a.canSee(g), "seen again");
        assertEquals(was.getX(), g.getLocation().getX(), 1e-9, "back where he stood");
        assertEquals(moved.getX(), npc.getLocation().getX(), 1e-9, "it stays where he left it");
        assertFalse(Possess.held(npc.getUniqueId()));
        assertEquals("! you hold no figure", plugin.possess.leave(g));
    }

    @Test
    void whatHeSaysIsTheFigures() {
        PlayerMock g = player();
        PlayerMock a = player(0.5, 3.5, false);
        LivingEntity npc = figureBefore(g);
        plugin.possess.take(g, npc);
        AsyncChatEvent ev = new AsyncChatEvent(false, g, new HashSet<>(), ChatRenderer.defaultRenderer(), Component.text("Who are you?"),
                Component.text("Who are you?"), null);
        plugin.possess.onChat(ev);
        assertTrue(ev.isCancelled(), "not his own line");
        server.getScheduler().performOneTick();
        assertTrue(said(a).contains("<Cellar gang guard> Who are you?"), said(a));
        PlayerMock b = player(3.5, 3.5, false);
        plugin.possess.onJoin(new org.bukkit.event.player.PlayerJoinEvent(b, Component.empty()));
        assertFalse(b.canSee(g), "who comes on line does not see him either");
    }

    @Test
    void lookingAtNothingTakesNothing() {
        PlayerMock g = player();
        Menus.gm(g);
        clickAndClose("Take over the NPC you look at");
        assertTrue(said(g).contains("! look at a figure within 40 blocks first"));
        assertTrue(Possess.byGm.isEmpty());
    }
}
