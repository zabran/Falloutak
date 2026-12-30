package cz.lollywood.falloutak;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Marek 12-30: *"please, make it a real speach"*: what a quest's voice says is heard word for word ({@link Speech}), on a made-up lighthouse. */
class SpeechTest extends MockGame {
    static final String LIGHT = """
            {"quests": [{"key": "light", "level": 1, "name": "The lighthouse", "starts": "It talks.", "stages": [
              {"id": "hail", "side": "The light", "name": "It hails you", "size": 1, "text": "A loudspeaker.", "done": "It is a machine.",
               "speech": [{"who": "", "says": "Something crackles."}, {"who": "The keeper", "says": "Good evening, ships."}],
               "answer": [{"who": "The keeper", "says": "I have not looked into that yet."}],
               "ways": [{"kind": "deal", "button": "Tell it the truth", "text": "x", "passes": ["+truth"], "speech": [{"who": "The keeper", "says": "I see."}]},
                        {"kind": "deal", "button": "Say nothing", "text": "x"}]},
              {"id": "dark", "side": "The light", "after": ["hail"], "name": "The dark", "size": 1, "text": "Night.", "done": "Morning.",
               "speech": [{"who": "The keeper", "says": "Now I know.", "when": "+truth"}, {"who": "The keeper", "says": "All is well.", "when": "-truth"}],
               "ways": [{"kind": "deal", "button": "Wait", "text": "x"}]}],
             "end": {"size": 1, "text": "Ships come.", "speech": [{"who": "The keeper", "says": "Good night, ships."}]}}]}""";

    private final java.util.Set<String> pools = new java.util.HashSet<>(WildGenes.POOLS.keySet());   // a quest's own beasts leave with the test

    private Speech.Later was;
    private final List<Long> times = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception { was = Speech.later; Speech.later = (t, r) -> { times.add(t); r.run(); }; load(LIGHT); }

    @AfterEach
    void after() { WildGenes.POOLS.keySet().retainAll(pools); Speech.later = was; Quests.defs.clear(); Quests.foes.clear(); Quests.kept.clear(); Quests.file = null; Quests.defsFile = null; }

    private static Path load(String json) throws Exception {
        Path dir = Files.createTempDirectory("speech");
        Files.writeString(dir.resolve("quests.json"), json);
        Quests.load(dir);
        return dir;
    }

    private static List<String> heard(PlayerMock p) {
        List<String> l = new ArrayList<>();
        for (net.kyori.adventure.text.Component c; (c = p.nextComponentMessage()) != null; ) l.add(Log.plain(c));
        return l;
    }

    @Test
    void aVoiceIsHeardLineAfterLineAndCanBeReadAgain() {
        PlayerMock p = player();
        heard(p);
        Quests.Kept k = Quests.take(p, plugin.character(p), Quests.defs.get("light"));
        assertEquals(List.of("Something crackles.", "The keeper: “Good evening, ships.”"), heard(p).stream().filter(s -> s.contains("ships") || s.contains("crackles")).toList(), "it speaks when the quest begins");
        assertEquals(1L, times.get(0));
        assertEquals(1 + 20 + "Something crackles.".length(), times.get(1), "each line waits till the one before it can be read");
        Quests.page(plugin, p, k);
        click("Listen: It hails you");
        assertTrue(page().text().contains("“Good evening, ships.”"), page().text());
        click("Back");
        click("Tell it the truth");
        assertEquals("It hails you: the answer", page().title());
        assertTrue(page().text().contains("“I see.”") && page().text().contains("“I have not looked into that yet.”"), "the way's reply, then the step's: " + page().text());
        List<String> chat = heard(p);
        int see = chat.indexOf("The keeper: “I see.”"), done = -1;
        for (int i = 0; i < chat.size(); i++) if (chat.get(i).startsWith("Quest 'The lighthouse'")) done = i;
        assertTrue(see >= 0 && see < done, "what the journal says of it comes after the words: " + chat);
        click("Back");
        assertNotNull(page().button("Wait"), "then back to the journal");
        click("Listen: The dark");
        assertTrue(page().text().contains("Now I know.") && !page().text().contains("All is well."), "a line may hang on what was done before");
        click("Back");
        click("Wait");
        assertTrue(page().text().contains("Good night, ships."), "the end has its words: " + page().text());
        click("Back");
        click("What was said (4)");
        click("It hails you: the answer");
        assertTrue(page().text().contains("I see."));
    }

    @Test
    void itIsKeptWithTheQuestAndSilenceChangesNothing() throws Exception {
        PlayerMock p = player();
        Path dir = load(LIGHT);
        Quests.Kept k = Quests.take(p, plugin.character(p), Quests.defs.get("light"));
        Quests.page(plugin, p, k);
        click("Say nothing");
        assertFalse(page().text().contains("I see."));
        Quests.load(dir);
        k = Quests.kept.get(0);
        assertEquals(List.of("It hails you", "It hails you: the answer", "The dark"), k.heard.stream().map(s -> s.name).toList(), "word for word after a restart");
        assertEquals("All is well.", k.heard.get(2).lines.get(0).says);
        Quests.Def d = Quests.def(k);
        for (Quests.Stage s : d.stages) { s.speech.clear(); s.answer.clear(); }
        d.end.speech.clear();
        int n = times.size();
        Quests.page(plugin, p, k);
        click("Wait");
        assertEquals(n, times.size(), "nobody speaks: nothing waits");
        assertEquals("The lighthouse", page().title(), "and the journal opens at once");
    }

    @Test
    void aLineWithNoWordsOrAnUnknownMarkIsAnError() {
        Quests.Def d = Quests.defs.get("light");
        assertEquals(List.of(), Affairs.errors(d));
        d.stages.get(0).speech.get(0).says = " ";
        d.end.speech.get(0).when = "+nothing";
        assertEquals(List.of("light/the end: nothing leaves the mark +nothing", "light/hail: a line with no words"), Affairs.errors(d));
    }

    /** The server's own file, where there is one: whoever is only told about in a quest that gives him words speaks them himself. */
    @Test
    void theServersOwnVoicesSpeak() throws Exception {
        String f = System.getenv("FALLOUTAK_QUESTS");
        assumeTrue(f != null && Files.exists(Path.of(f)));
        load(Files.readString(Path.of(f)));
        int lines = 0;
        for (Quests.Def d : Quests.defs.values()) for (Quests.Stage s : d.stages) { lines += s.speech.size() + s.answer.size(); for (Quests.Way w : s.ways) lines += w.speech.size(); }
        assertTrue(lines > 50, "spoken lines: " + lines);
    }
}
