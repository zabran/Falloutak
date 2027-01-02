package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** TODO 301 (the 289th, 290th): the shelter teaches the game, each part where it first comes up ({@link Lessons}). */
class LessonsTest extends MockGame {
    PlayerMock a;

    @BeforeEach
    void dayD() throws Exception {
        clear();
        Path dir = Files.createTempDirectory("lessons");
        Files.writeString(dir.resolve("quests.json"), ShelterQuestsTest.WELL);
        Quests.load(dir);
        assertTrue(Prologue.start(plugin, true).startsWith("The prologue starts"));
        a = player(0.5, 0.5, false);
        Character c = plugin.character(a);
        c.name = "Hero1";
        c.created = true;
        c.group = "";
    }

    @AfterEach
    void clear() {
        Quests.defs.clear(); Quests.foes.clear(); Quests.kept.clear(); Quests.file = null; Quests.defsFile = null;
        Production p = plugin.production;
        p.prologue = false; p.buildings.clear(); p.spaces.clear(); p.research.clear(); p.hauls.clear(); p.shelterStocked = false; p.save();
        plugin.base.pools.clear();
        Population q = plugin.roster.pop;
        q.groups.clear(); q.people.clear(); q.laws.clear(); q.offices.clear(); q.plots.clear(); q.leader = ""; q.worldHours = 0;
        plugin.roster.save();
        ShelterAi.reset(); ShelterStory.reset(); ShelterPeople.reset(); ShelterYear.st = new ShelterYear.State();
        Lessons.reset();
        Arena.current = null;
    }

    /** The hands' NEXT on the shelter's page, "" none. */
    private String next() {
        Prologue.menu(plugin, a);
        for (String l : page().text().split("\n")) if (l.contains("NEXT, with your hands: ")) return l.substring(l.indexOf("hands: ") + 7);
        return "";
    }

    private void settle() {
        plugin.production.hauls.put(a.getUniqueId().toString(), new Hauls.Pick());
        assertEquals("", ShelterPeople.found(plugin, plugin.character(a), "G1", "Human", List.of("Guns", "Crafting", "Survival"), 0, 0));
        a.getInventory().clear();
    }

    @Test
    void oneThingAtATimeByWhatTheShelterLooksLike() {
        assertEquals("", next(), "first who he is and what he brings");
        settle();
        Production p = plugin.production;
        // something to fight with: made, taken out of the store, in his hands
        for (Production.Design d : Production.DESIGNS.values()) assertFalse(Battle.GEAR.containsKey(d.name) && !d.category.equals("Shields") && plugin.base.unlocked(d) && plugin.base.canAssemble(d) > 0, "day D's store makes " + d.name);
        assertTrue(next().startsWith("make yourselves something to fight with"), next());
        plugin.base.addUnits("Hard weapon parts", 1, 1, 60);
        plugin.base.addUnits("Wood", 1, 1, 60);
        assertTrue(next().startsWith("take something to fight with out of the store"), next());
        a.getInventory().setItem(20, Items.made(Production.design("Knives", "Combat knife"), 1, 90));
        assertEquals("", next(), "armed, and nothing else waits");
        // the first fight of a side quest
        p.addSpace("dug1", "New room", 10, false, true);
        assertTrue(next().startsWith("an empty room is worth nothing"), next());
        Quests.Kept k = Quests.kept.get(0);
        Affairs.deal(k, Quests.def(k).stages.get(0), Quests.def(k).stages.get(0).ways.get(0), plugin.character(a));
        assertTrue(next().contains("get ready, and go in together (Side quest: The well)"), next());
        k.passed.put("rats", "x");
        assertTrue(next().startsWith("an empty room is worth nothing"), next());
        // passed over: nobody hears of it again
        click("Pass over the hint");
        assertEquals("", next());
        // the locked doors open
        p.space("grow").locked = "";
        assertTrue(next().startsWith("potatoes grow under lamps too: build a grow room"), next());
        Lessons.did("bed");
        p.space("lab").locked = "";
        assertTrue(next().contains("build a laboratory"), next());
        p.research.put("x", new Research.Project());
        assertEquals("", next());
    }

    @Test
    void theFirstRoomIsDugOnceTheStoreRoomOpensOrSomebodyLeads() {
        settle();
        Lessons.did("arm");
        assertEquals("", next());
        plugin.roster.pop.leader = "Hero1";
        ShelterPeople.st.met = true; ShelterPeople.st.ruled = false;
        assertEquals(ShelterPeople.obeyed(plugin), next().startsWith("the shelter is as big as you make it"), next());
        plugin.roster.pop.leader = "";
        ShelterAi.st.in.add(ShelterAi.COMMUNICATION);
        assertTrue(next().startsWith("the shelter is as big as you make it"), next());
    }

    @Test
    void whatACheckIsIsToldUntilSomebodyHasTriedOne() {
        settle();
        plugin.roster.pop.worldHours += 1;
        ShelterPeople.group(plugin, a, "G1");
        assertTrue(page().text().contains("The number is the skill it takes"), page().text());
        String help = page().labels().stream().filter(l -> l.startsWith("Help them: ")).findFirst().orElseThrow();
        click(help);
        assertFalse(page().text().contains("The number is the skill it takes"), "one of them has tried");
        assertTrue(Lessons.st.past.contains(Lessons.CHECK));
    }

    @Test
    void whatGoesWrongShowsTheRoomItGoesWrongIn() {
        settle();
        ShelterYear.Event e = ShelterYear.DECK.stream().filter(x -> x.check() && !x.room.isEmpty() && ShelterYear.room(plugin.shelterWorld(), x.room) != null).findFirst().orElseThrow();
        ShelterYear.start(plugin.shelterWorld(), e, 20, plugin.rnd);
        Prologue.menu(plugin, a);
        assertTrue(page().text().contains("Unmet: " + e.name) && page().text().contains("The number is the skill it takes"), page().text());
        String room = page().labels().stream().filter(l -> l.startsWith("The room: ")).findFirst().orElseThrow();
        click(room);
        assertTrue(page().text().contains("%"), page().text());
    }

    @Test
    void theWayOutAsksForThePracticeAndTheRoadHasItsOwn() {
        settle();
        ShelterAi.wayOut(plugin, a);
        assertTrue(page().labels().contains("Practise a fight"));
        List<net.kyori.adventure.text.Component> lines = new java.util.ArrayList<>();
        List<Ui.Btn> b = new java.util.ArrayList<>();
        Lessons.travel(plugin, a, lines, b);
        assertTrue(lines.isEmpty(), "the door is shut");
        Prologue.stop(plugin);
        assertEquals("forage", Lessons.due(plugin, a, Lessons.OUTSIDE).key());
        Lessons.travel(plugin, a, lines, b);
        assertEquals(1, lines.size());
        assertEquals("Pass over the hint", b.get(0).label());
        Lessons.did("forage"); Lessons.did("go");
        assertEquals("trade", Lessons.due(plugin, a, Lessons.OUTSIDE).key());
        lines.clear();
        plugin.roster.pop.worldHours += (Lessons.WEEKS + 1) * 24;
        Lessons.travel(plugin, a, lines, b);
        assertTrue(lines.isEmpty(), "two months: they know their way");
    }

    @Test
    void itIsKept() throws Exception {
        Path dir = Files.createTempDirectory("lessons-kept");
        Path was = Lessons.file;
        Lessons.load(dir);
        Lessons.did("dig");
        Lessons.load(dir);
        assertEquals(java.util.Set.of("dig"), Lessons.st.past);
        Lessons.file = was;
    }
}
