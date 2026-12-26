package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/** The 214th: one way to take any body apart, everything on it of use, the implants with it ({@link Harvest}). */
class HarvestTest extends MockGame {
    private static Loot.Body dead(String foe) {
        Loot.Body x = new Loot.Body(Arena.target(Arena.FOES.get(foe), foe, new Random(1)), new Random(1));
        x.dead = true;
        return x;
    }

    private static List<Flesh.Piece> all(Harvest.Carcass x, double skill, Loot.Focus f, boolean whole, List<String> lost) {
        List<Flesh.Piece> l = new ArrayList<>();
        Harvest.take(x, k -> skill, f, whole, 1, l, lost);
        return l;
    }

    private static int of(List<Flesh.Piece> l, String name) { return l.stream().filter(p -> p.name().equals(name)).mapToInt(Flesh.Piece::count).sum(); }

    private static void set(Character c, String skill, double to) { c.points[Rules.skillIndex(skill)] += to - c.skill(skill); }

    private static int have(PlayerMock p, String id) { return Arrays.stream(p.getInventory().getContents()).filter(i -> i != null && id.equals(Items.id(i))).mapToInt(i -> i.getAmount()).sum(); }

    @Test
    void everyCreatureOfFleshGivesSomethingAndEveryPieceIsACatalogueRow() {
        for (Arena.Foe f : Arena.FOES.values()) {
            if (f.machine() || f.massKg() < 1) continue;   // a swarm, a bat, a frog: nothing worth a knife, or its own way
            Loot.Body x = dead(f.key());
            List<String> lost = new ArrayList<>();
            List<Flesh.Piece> l = all(Harvest.Carcass.of(x), 200, null, false, lost);
            assertFalse(l.isEmpty(), f.key() + " gives nothing");
            assertTrue(lost.isEmpty(), f.key() + ": " + lost);
            for (Flesh.Piece p : l) assertDoesNotThrow(() -> Flesh.piece(p.type(), p.name(), 1), f.key() + ": " + p);
        }
    }

    @Test
    void aManAndABeastOfOneWeightGiveByOneLaw() {
        List<Arena.Part> none = List.of();
        for (double skill : new double[]{0, 18, 22, 60, 120}) for (Loot.Focus f : new Loot.Focus[]{null, Loot.Focus.MEAT, Loot.Focus.HIDE, Loot.Focus.PARTS}) {
            List<String> a = new ArrayList<>(), b = new ArrayList<>();
            List<Flesh.Piece> man = all(new Harvest.Carcass("trader", true, 20, 1, none, true), skill, f, false, a), deer = all(new Harvest.Carcass("boar", false, 20, 1, none, true), skill, f, false, b);
            assertEquals(of(man, Flesh.RAW), of(deer, "Raw meat"));
            for (String n : List.of("Raw fat", "Raw hide", "Sinew", "Bones")) assertEquals(of(man, n), of(deer, n), n);
            assertEquals(a.size(), b.size());
        }
        assertEquals("Clean fat", Harvest.fat(Harvest.Carcass.of(dead("deer"))));
        assertEquals(Flesh.CLEAN, Harvest.meat(Harvest.Carcass.of(dead("raider"))));
    }

    @Test
    void theInnardsAndTheKnife() {
        List<String> lost = new ArrayList<>();
        Harvest.Carcass boar = Harvest.Carcass.of(dead("boar"));
        int without = of(all(boar, 19, null, false, lost), "Raw meat");
        assertTrue(lost.toString().contains("innards"), lost.toString());
        lost.clear();
        int with = of(all(boar, 20, null, false, lost), "Raw meat");
        assertTrue(with - without >= Math.round(2 * boar.kg() * Harvest.INNARDS), without + " to " + with);
        Loot.Body man = dead("raider");
        assertTrue(Harvest.Carcass.of(man).innards());
        man.organs.add("liver");
        assertFalse(Harvest.Carcass.of(man).innards(), "what went to the living is not in the pot");
        Character c = plugin.character(player());
        set(c, "Survival", 10);
        set(c, "Biology", 80);
        assertEquals(80, Harvest.knife(c), 1e-9, "a breeder knows where to cut");
    }

    @Test
    void nothingWasted() {
        List<String> lost = new ArrayList<>();
        Harvest.Carcass r = Harvest.Carcass.of(dead("radmie")), b = Harvest.Carcass.of(dead("boar"));
        List<Flesh.Piece> plain = all(r, 60, Loot.Focus.PARTS, false, lost), whole = all(r, 60, null, true, lost);
        assertEquals(2 * of(plain, "Radmie venom"), of(whole, "Radmie venom"), "twice the glands");
        assertTrue(of(whole, "Raw meat") > of(plain, "Raw meat"));
        List<Flesh.Piece> at100 = all(b, 300, Loot.Focus.MEAT, false, lost), perk = all(b, 300, null, true, lost);
        assertTrue(of(perk, "Raw meat") > of(at100, "Raw meat") && of(perk, "Tusks") > of(at100, "Tusks"), "what no skill gives");
        assertTrue(all(b, 10, null, true, lost).stream().anyMatch(p -> p.name().equals("Raw hide")), "all of it as if put first");
        assertTrue(Harvest.minutes(b, null, true) * 2 <= Harvest.minutes(b, null, false));
        Loot.Body man = dead("trader");
        Character c = plugin.character(player());
        assertEquals(Flesh.BAGS, Flesh.bags(man, c));
        c.perks.add(new Character.Feat(Harvest.PERK, "", ""));
        assertEquals(2 * Flesh.BAGS, Flesh.bags(man, c));
        assertTrue(Harvest.preview(c, Harvest.Carcass.of(man)).contains(Flesh.RAW));
    }

    @Test
    void theFieldOffersOneWayForEveryBody() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        set(c, "Survival", 100);
        for (String foe : List.of("raider", "ticks", "wolves")) {
            Loot.Body x = dead(foe);
            Loot.bodies.clear();
            Loot.bodies.add(x);
            Loot.body(plugin, p, x);
            String page = page().toString();
            assertTrue(page.contains("meat first") && page.contains("the inside first") && page.contains("Taking "), foe + ": " + page);
            Loot.body(plugin, p, x);
            click((foe.equals("raider") ? "Cut him up" : "Butcher it") + ": meat first");
            assertTrue(x.butchered);
            assertFalse(page().toString().contains("meat first"), "once a body");
        }
        assertTrue(have(p, Items.storeId("Textile", 1, 1, "Raw hide")) > 0);
        Loot.Body robot = dead("work-robot");
        assertTrue(Harvest.cut(plugin, p, robot, null).startsWith("!"), "a machine is stripped, not butchered");
        Loot.bodies.clear();
    }

    // ------------------------------------------------------------------ the implants
    @Test
    void whoHasOneAndWhatItDoesForHim() {
        for (Harvest.Metal m : Harvest.METAL) assertNotNull(Data.IMPLANTS.get(m.name()).at(m.tier()), m.name() + " " + m.tier());
        Harvest.dice = () -> 1;
        Battle.Target t = Arena.target(Arena.FOES.get("trader"), "a trader", new Random(1));
        assertEquals(1, t.metal.size());
        assertTrue(t.metal.get(0).condition() >= 40 && t.metal.get(0).condition() <= 90);
        assertTrue(Arena.target(Arena.FOES.get("wolves"), "a wolf", new Random(1)).metal.isEmpty() && Arena.target(Arena.FOES.get("work-robot"), "r", new Random(1)).metal.isEmpty());
        Harvest.dice = () -> Harvest.odds("league") + 1;
        assertTrue(Arena.target(Arena.FOES.get("league"), "a fighter", new Random(1)).metal.isEmpty(), "past the odds: none");
        Battle.Target plain = Arena.target(Arena.FOES.get("raider"), "one", new Random(1));
        int dt = plain.dtAt(Rules.Part.TORSO);
        double dr = plain.drAt(Rules.Part.HEAD);
        Harvest.fit(plain, new Harvest.Metal("Subdermal Plating", 4, 80));
        assertEquals(dt + 2, plain.dtAt(Rules.Part.TORSO));
        Harvest.fit(plain, new Harvest.Metal("Dermal Weave", 3, 80));
        assertEquals(dr + 0.07, plain.drAt(Rules.Part.HEAD), 1e-9);
    }

    @Test
    void itComesOutAsWornAsTheHandLeavesItAndGoesInSo() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        Loot.Body x = dead("raider");
        Harvest.Metal m = new Harvest.Metal("Cyber Eyes", 3, 80);
        x.metal.add(m);
        x.metal.add(new Harvest.Metal("RFID Chip", 2, 45));
        set(c, "Medicine", 150);
        Loot.body(plugin, p, x);
        assertTrue(page().toString().contains("Take out his Cyber Eyes III (80 %)"), page().toString());
        click("Take out his Cyber Eyes III (80 %)");
        assertEquals(1, have(p, "implant:Cyber Eyes|3|80"), "a master spoils nothing");
        assertTrue(Harvest.implant(plugin, p, x, m).startsWith("!"), "once");
        set(c, "Medicine", 0);
        String r = Harvest.implant(plugin, p, x, x.metal.get(0));
        assertTrue(r.contains("in pieces"), r);   // 45 - 50
        assertEquals("Implant: Cyber Eyes (Tier III, 80 %)", net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(Items.make("implant:Cyber Eyes|3|80", 1).displayName()).replaceAll("[\\[\\]]", ""));
        assertEquals("Cyber Eyes", Harvest.nameOf("Cyber Eyes|3|80"));
        assertEquals(3, Harvest.tierOf("Cyber Eyes|3|80"));
        assertEquals(80, Harvest.conditionOf("Cyber Eyes|3|80"));
        assertEquals(4, Harvest.tierOf("Cyber Eyes"));
        assertEquals(100, Harvest.conditionOf("Cyber Eyes|3"));
        assertNull(c.fit(Data.IMPLANTS.get("Cyber Eyes"), 3, null));
        Harvest.worn(c, "Cyber Eyes", 80);
        assertEquals(80, c.inSlot("implant:eyes#1").condition(), 1e-9);
    }

    @Test
    void aCaptiveKeepsHisUntilHeIsHarvested() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        set(c, "Medicine", 150);
        Loot.Body x = new Loot.Body(Arena.target(Arena.FOES.get("raider"), "a raider", new Random(1)), new Random(1));
        x.metal.add(new Harvest.Metal("Defibrillator", 2, 60));
        Loot.captive(plugin, x);
        Population.Person m = Captives.of(plugin.roster.pop).get(0);
        assertEquals("Defibrillator", m.metal.get(0).name());
        assertTrue(Flesh.harvest(plugin, p, m).contains("Defibrillator II is out, at 60 %"));
        assertEquals(1, have(p, "implant:Defibrillator|2|60"));
    }
}
