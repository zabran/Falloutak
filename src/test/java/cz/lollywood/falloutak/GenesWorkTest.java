package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 269 (found 12-29, as the 211th's *"perks are only text"*): NO GENE IS ONLY WORDS. Thirty-three of the 241 carried no number and
 * no key, so a therapy, a template, a herd's gene or *You Are What You Eat* handed the body nothing at all; others carried half of
 * their text. Every gene now carries what it does ({@link Genes}), and the first test here is the guard: a new gene without a number
 * or a key fails the build. With it TODO 45 (the interactions) and TODO 46 (the nerves that grow into what is fitted).
 */
class GenesWorkTest extends MockGame {

    /** A gene laid on as a therapy that has taken hold. */
    static Character with(String... genes) {
        Character c = Character.sample("Kit");
        for (String g : genes) {
            assertNotNull(Data.GENES.get(g), g);
            c.therapies.add(new Character.Therapy(g, 0, 0, "on", "a test"));
        }
        return c;
    }

    /** Everything a gene may carry: a number on the sheet, a key the code reads, or a rule of its own. */
    static boolean works(Data.Gene g) {
        boolean mods = false;
        for (int m : g.mods()) mods |= m != 0;
        return mods || g.hp() != 0 || g.dt() != 0 || g.dr() != 0 || g.melee() != 0 || g.poison() != 0 || g.rad() != 0 || g.iso() != 0
                || g.senses() != 0 || !g.skills().isEmpty() || !g.other().isEmpty() || !g.rule().isEmpty() || !g.sun().isEmpty()
                || !g.atDeath().isEmpty() || !g.aptitude().isEmpty() || g.huge()
                || g.food() != 1 || g.water() != 1 || g.sleep() != 1 || g.pain() != 1 || g.heal() != 1 || g.bleed() != 1
                || g.window() != 1 || g.fall() != 1;
    }

    @Test
    void noGeneIsOnlyWords() {
        List<String> idle = new ArrayList<>();
        for (Data.Gene g : Data.GENES.values()) if (!works(g)) idle.add(g.name() + " (" + g.slot() + " " + g.tier() + ")");
        assertEquals(List.of(), idle, "a gene that does nothing: give it a number or a key in the Lore's fallout_part3_json.py (TODO 269)");
        assertEquals(398, Data.GENES.size(), "the gene count: raise it here when one is added");
    }

    /** A key is only a word too, if no rule asks for it (12-29: four keys stood on the sheet and in no law, *Unstoppable*'s among them): every one is read somewhere outside the sheet. */
    @Test
    void everyKeyOfAGeneIsReadBySomeRule() throws Exception {
        StringBuilder code = new StringBuilder();
        try (var files = java.nio.file.Files.list(java.nio.file.Path.of("src/main/java/cz/lollywood/falloutak"))) {
            for (java.nio.file.Path f : files.sorted().toList()) if (!List.of("SheetView.java", "Data.java").contains(f.getFileName().toString())) code.append(java.nio.file.Files.readString(f));
        }
        java.util.Set<String> unread = new java.util.TreeSet<>();
        for (Data.Gene g : Data.GENES.values()) for (String k : g.other().keySet()) if (code.indexOf("\"" + (k.contains(":") ? k.substring(0, k.indexOf(':') + 1) : k + "\"")) < 0) unread.add(k);
        assertEquals(java.util.Set.of(), unread, "no gene is only a word: climbing was the last (TODO 117)");
    }

    /** The bots, 12-29: a month passed round by round for one with seven therapies in bad air held the server 14 s. */
    @Test
    void aMonthInBadAirIsSoonOver() {
        Character c = with("Fur", "Chitin", "Echo-ear", "Tusks", "Horns", "Winter sleeper", "Deep chest");
        c.air = true;
        c.baseBadAir = false;
        c.holdingBreath = false;
        long t0 = System.nanoTime();
        double s = 0;
        for (int i = 0; i < 400_000; i++) s += c.other("ap") + c.tpl().hp();
        long ms = (System.nanoTime() - t0) / 1_000_000;
        System.out.println("400 000 looks at a body with seven therapies: " + ms + " ms");
        assertTrue(ms < 1500, ms + " ms");
        assertNotEquals(0, s);
        double hp = c.tpl().hp();
        c.therapies.removeIf(x -> x.gene.equals("Deep chest"));
        assertNotEquals(hp, c.tpl().hp(), "a therapy gone is seen at once");
    }

    @Test
    void theFeetTheKnifeTheHungerAndTheColdAskTheGenes() {
        assertTrue(Genes.stands(with("Unstoppable")));
        assertTrue(Genes.stands(with("Deep roots")));
        assertFalse(Genes.stands(with()));
        Character red = with("Red-haired"), any = with();
        for (Character c : List.of(red, any)) { c.survival.put(Rules.Stat.PAIN, 0.0); Poison.loseLimb(c, "left arm", true, new Random(1)); }
        assertEquals(12, red.survival.get(Rules.Stat.PAIN), 1e-9, "a fifth of the 60 gets through");
        assertEquals(0, any.survival.get(Rules.Stat.PAIN), 1e-9);
        Character fed = with("Designer muscle"), thin = with("Designer muscle"), plain = with(), poor = with();
        for (Character c : List.of(thin, poor)) c.survival.put(Rules.Stat.FOOD, 0.3 * c.max(Rules.Stat.FOOD));
        for (Character c : List.of(fed, plain)) c.survival.put(Rules.Stat.FOOD, (double) c.max(Rules.Stat.FOOD));
        assertEquals(3, plain.attr(Rules.S, false) - poor.attr(Rules.S, false), "Critical Starvation");
        assertEquals(1, fed.attr(Rules.S, false) - thin.attr(Rules.S, false), "half of it, down");
        Character quick = with("Racing metabolism");
        for (Character c : List.of(quick, any)) c.survival.put(Rules.Stat.WATER, 0.1 * c.max(Rules.Stat.WATER));
        assertNotNull(any.slowStage());
        assertNull(quick.slowStage());
    }

    /** The Perception the fitted ear implant costs or gives. */
    static int earPenalty(Character c) {
        return c.effects.stream().filter(e -> e.name().startsWith("Audio Implant")).mapToInt(e -> e.mod(Rules.P)).findFirst().orElse(-99);
    }

    /** The lowest degree of a crit that cripples the part (7 = none does). */
    static int first(Rules.Part part, int[] a, int frame) {
        for (int d = 1; d <= 6; d++) {
            Combat.CritEffects fx = Combat.critEffects(part, d, a, frame);
            if (fx.crippledArm() || fx.crippledLeg()) return d;
        }
        return 7;
    }

    @Test
    void theFrameHoldsOrGivesWay() {
        Character dense = with("Dense bones");
        Character light = with("Light frame");
        assertEquals(3, Genes.frame(dense) - Genes.frame(with()));
        assertEquals(-1, Genes.frame(light) - Genes.frame(with()));
        assertEquals(5, Genes.frame(with("Unbreakable")) - Genes.frame(with()));
        assertEquals(8, Genes.frame(with("Bone lattice")) - Genes.frame(with()));
        // the lowest degree that cripples an arm and a leg of an average man (Endurance 5), by his frame: a comparison, never a roll
        int[][] want = {{0, 4, 4}, {3, 5, 5}, {5, 6, 5}, {8, 7, 6}, {-1, 3, 3}};
        int[] five = {5, 5, 5, 5, 5, 5, 5};
        for (int[] w : want) {
            assertEquals(w[1], first(Rules.Part.LEFT_ARM, five, w[0]), "the arm, frame " + w[0]);
            assertEquals(w[2], first(Rules.Part.RIGHT_LEG, five, w[0]), "the leg, frame " + w[0]);
        }
        for (int d = 1; d <= 6; d++) {   // the bones answer for the limb only: he is knocked down and out, and drops his gun, as anyone
            Combat.CritEffects plain = Combat.critEffects(Rules.Part.LEFT_ARM, d, five), hard = Combat.critEffects(Rules.Part.LEFT_ARM, d, five, 8);
            assertEquals(plain.knockedDown(), hard.knockedDown());
            assertEquals(plain.knockedOut(), hard.knockedOut());
            assertEquals(plain.dropsWeapon(), hard.dropsWeapon());
        }
    }

    @Test
    void theHeatAndTheColdComeSoonerOrLater() {
        Character sweaty = with("Sweaty"), furry = with("Fur");
        double max = sweaty.max(Rules.Stat.HYPERTHERMIA);
        assertEquals(1, Genes.heatShift(sweaty), 1e-9);
        assertEquals(-1, Genes.heatShift(furry), 1e-9);
        assertNull(sweaty.stageOf(Rules.Stat.HYPERTHERMIA, 0.3 * max, max), "a stage later: still nothing at 30 %");
        assertEquals("Minor Hyperthermia", furry.stageOf(Rules.Stat.HYPERTHERMIA, 0.1 * max, max), "a stage sooner");
        // TODO 45: a Heat gene cancels the Cold gene's heat drawback (the shifts are summed)
        assertEquals(0, Genes.heatShift(with("Fur", "Sweaty")), 1e-9);
        assertEquals(1, Genes.heatShift(with("Fur", "Heat tolerant")), 1e-9, "tolerance over fur");
        assertEquals(1, Genes.coldShift(with("Brown fat")), 1e-9);
    }

    @Test
    void theHuskDoesNotSweat() {   // TODO 48
        Data.Part heat = Data.ghoulParts(List.of("ghoul", "leathered", "husk"), true).get("Heat");
        assertNotNull(heat, "the husk's dry skin is a part of the Heat slot");
        assertEquals(1, heat.other().getOrDefault("heat_sooner", 0.0), 1e-9);
    }

    @Test
    void aNoseAndATongueFindWhatIsWrong() {
        Character nose = with("Keen nose");
        assertTrue(Genes.tasted(nose, new Random() { @Override public double nextDouble() { return 0.05; } }), "1 in 10 is left alone");
        assertFalse(Genes.tasted(nose, new Random() { @Override public double nextDouble() { return 0.5; } }));
        assertFalse(Genes.tasted(with(), new Random() { @Override public double nextDouble() { return 0.0; } }), "no gene, no warning");
        assertEquals(30, Genes.track(with("Scent")), 1e-9);
        assertEquals(8, Genes.heartbeat(with("Hunter's senses")), 1e-9);
        assertTrue(Genes.noScent(with("Odourless")));
        assertEquals(10, Genes.spot(with("Colour-blind")), 1e-9);
        assertEquals(-10, Genes.wires(with("Colour-blind")), 1e-9, "red and green are one colour when a trap is taken apart");
    }

    @Test
    void theChemGenesChangeTheirChem() {
        Character slow = with("Slow caffeine"), poor = with("CYP2D6 poor"), quick = with("CYP2D6 ultrarapid");
        assertEquals(2, Genes.hours(slow, "Caffeine"), 1e-9);
        assertEquals(1, Genes.hours(slow, "Alcohol"), 1e-9, "its own chem only");
        assertEquals(0, Genes.power(poor, "Codeine"), 1e-9, "it does nothing at all");
        assertEquals(2, Genes.power(quick, "Codeine"), 1e-9);
        assertEquals(2, Genes.addiction(quick, "Codeine"), 1e-9);
        assertEquals(0.2, Genes.addiction(with("Flusher"), "Alcohol"), 1e-9);
        assertEquals(0.75, Genes.chemHours(with("Big liver"), 0, "Pervitin"), 1e-9);
        assertEquals(0.75, Genes.chemHours(with("Racing metabolism"), 1, "Pervitin"), 1e-9, "the after-effect, not the effect");
        assertEquals(0.75, Genes.chemHours(with("Healthy liver"), 1, "Alcohol"), 1e-9, "a drink's own after-effect");
        assertEquals(1, Genes.chemHours(with("Healthy liver"), 1, "Pervitin"), 1e-9, "a drink's only");
        assertEquals(0.5, Genes.chemHours(with("Chem resistant"), 0, "Pervitin"), 1e-9, "chems last half as long");
        assertEquals(0.5, Genes.chemHours(with("Chem reliant"), 2, "Pervitin"), 1e-9, "an addiction wears off twice as fast");
        assertTrue(with("Mäntyranta").max(Rules.Stat.BLOOD) > with().max(Rules.Stat.BLOOD), "a bigger store of blood");
        Character drinker = with("Flusher");
        assertTrue(drinker.dose(Data.CHEMS.get("Alcohol"), new Random(1)).contains("face goes red"));
        assertEquals(-1, drinker.effects.stream().filter(e -> e.name().equals("Red face")).mapToInt(e -> e.mod(Rules.C)).findFirst().orElse(0));
    }

    @Test
    void nervesGrowIntoWhatIsFitted() {   // TODO 46
        Character n = with("Nerve growth");
        assertTrue(Genes.nerves(n));
        n.removeImplant("ears");   // the sample body wears one already
        assertNull(n.fit(Data.IMPLANTS.get("Audio Implant"), 1, null));
        assertEquals(0, earPenalty(n), "Tier I works as Tier II does: natural hearing, no Perception lost");
        Character plain = with();
        plain.removeImplant("ears");
        assertNull(plain.fit(Data.IMPLANTS.get("Audio Implant"), 1, null));
        assertEquals(-1, earPenalty(plain), "Tier I of its own: P -1 against natural hearing");
        assertNull(n.fit(Data.IMPLANTS.get("Neural Link"), 1, null));
        assertEquals(1, n.other("skill_points_level"), 1e-9, "the Link's memory is Tier II's");
        assertNull(n.fitLimb("right_arm", "powered"));
        assertEquals(110, n.efficiency("right_arm"), 1e-9, "a powered hand +10 %");
        assertNull(plain.fitLimb("right_arm", "powered"));
        assertEquals(100, plain.efficiency("right_arm"), 1e-9);
        assertNull(n.fitLimb("right_arm", "mechanical"));
        assertEquals(-5, n.armToHit(false), "80 %: the loss of 10 halved");
    }

    @Test
    void theCancerAndTheHeartAndTheRest() {
        assertEquals(0.25, Genes.cancer(with("Elephant p53")), 1e-9);
        assertEquals(0.1, Genes.cancer(with("Mole-rat")), 1e-9);
        assertEquals(1, Genes.cancer(with()), 1e-9);
        assertEquals(0.1, Genes.cancer(with("Mole-rat", "Rad shield")), 1e-9, "the strongest of them holds, never a sum (0.1 and 0.5 are not 0.05)");
        Random never = new Random() { @Override public double nextDouble() { return 0.99; } };
        assertTrue(Genes.heartHolds(with("PCSK9 off"), never), "clean arteries hold");
        assertFalse(Genes.heartHolds(with(), never), "a plain heart stops");
        assertEquals(0.5, Genes.gut(with("Non-secretor")), 1e-9);
        assertEquals(0.75, Genes.foodHarm(with("Healthy liver")), 1e-9);
        assertEquals(0.5, Genes.foodGerms(with("Scavenger")), 1e-9);
        assertEquals(10, Genes.milkWater(with("Milk-intolerant")), 1e-9);
        assertEquals(0, Genes.poisonShare(with("Venom-proof"), "nerve"), 1e-9);
        assertEquals(0.5, Genes.poisonShare(with("PON1 fast"), "nerve"), 1e-9);
        assertEquals(0.5, Genes.poisonShare(with("Arsenic-proof"), "mouth"), 1e-9);
        assertEquals(1, Genes.poisonShare(with("Arsenic-proof"), "venom"), 1e-9, "its own way in only");
        assertEquals(1, Genes.freeTags(with("Watchers' arts")));
        assertTrue(Genes.spark(with("Spark fingers")));
        assertEquals(10, Genes.threaten(with("Infernal look")));
        assertEquals(25, Genes.trueFaces(List.of(with("Watcher's eyes"), with())), 1e-9);
    }

    @Test
    void thePainTheWoundAndTheSun() {
        Character warrior = with("Warrior");
        assertEquals(10, Genes.painIgnored(warrior), 1e-9);
        assertEquals(0, Genes.painIgnored(with("Warrior", "Marsili")), 1e-9, "TODO 45: with a Pain gene of Tier III, nothing more");
        Character none = with("No pain");
        assertEquals(1, none.other("wound_worse"), 1e-9, "harm nobody feels is tended late");
        assertEquals(1, none.other("unseen_bleeding"), 1e-9);
        Character fair = with("Fair");
        fair.inSun = true;
        assertNull(fair.sunHour(), "the first hour does nothing");
        String burn = fair.sunHour();
        assertNotNull(burn);
        assertTrue(burn.contains("sunburn"), burn);
        Character dark = with("Dark");
        dark.inSun = true;
        assertNull(dark.sunHour(), "no sun harms it");
        assertEquals(0.25, dark.other("bones_slow"), 1e-9, "the grey years: a broken leg knits slower");
    }

    @Test
    void theBodysOwnPartOfItsResistances() {
        Character fast = with("Fast metabolism"), plain = with();
        assertTrue(plain.resistances()[1] > fast.resistances()[1], "the Endurance and Survival parts are lost");
        assertTrue(plain.resistances()[2] > fast.resistances()[2]);
        assertEquals(0, with("Reckless").agilityAc(), "no AC from Agility");
        assertTrue(plain.agilityAc() > 0);
    }
}
