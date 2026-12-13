package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The evolving organs at work (Marek 12-13, 26th: *"What the plugin does itself - why are the others not covered by plugin? Please add
 * them."*): each organ's gene carries a generic key the plugin reads, so it works in any body that has it (a grown graft too), the
 * augment or not.
 */
class OrgansAtWorkTest extends MockGame {

    private static Character with(String gene) {
        Character c = AirTest.human();
        assertNull(c.graftGene(gene), gene);   // a grafted organ, no augment: it works the same
        return c;
    }

    @Test
    void keratinPlatesGuardThePartsInOrderAndBaredCostCharisma() {
        Character c = with("Keratin plates II");
        Character plain = AirTest.human();
        assertEquals(plain.dtAt(Rules.Part.TORSO, "Normal") + 2, c.dtAt(Rules.Part.TORSO, "Normal"));
        assertEquals(plain.dtAt(Rules.Part.LEFT_ARM, "Normal") + 2, c.dtAt(Rules.Part.LEFT_ARM, "Normal"), "T2: the arms too");
        assertEquals(plain.dtAt(Rules.Part.LEFT_LEG, "Normal"), c.dtAt(Rules.Part.LEFT_LEG, "Normal"), "the legs at T3");
        assertEquals(plain.dtAt(Rules.Part.TORSO, "Fire"), c.dtAt(Rules.Part.TORSO, "Fire"), "Normal damage only");
        assertEquals(plain.attr(Rules.C, false) - 1, c.attr(Rules.C, false), "the torso bared: C -1");
        assertEquals(plain.attr(Rules.C, true), c.attr(Rules.C, true), "never on the permanent value");
    }

    @Test
    void forearmSpinesAddToEveryUnarmedBlow() {
        Character c = with("Forearm spines III"), plain = AirTest.human();
        Battle.Weapon fists = Battle.GEAR.get("Fists");
        assertEquals(Battle.handBonus(plain, plain.attrs(false), fists) + 6, Battle.handBonus(c, c.attrs(false), fists));
        Battle.Weapon club = Battle.GEAR.values().stream().filter(w -> w.melee() && !w.skill.equals("Unarmed")).findFirst().orElseThrow();
        assertEquals(Battle.handBonus(plain, plain.attrs(false), club), Battle.handBonus(c, c.attrs(false), club), "only unarmed");
        assertEquals(30, c.other("climb"), 1e-9, "Athletics +30 % to climb on the sheet (no climbing rule in the game: the GM's check)");
    }

    @Test
    void theWristStingThreeTimesADay() {
        Character c = with("Wrist sting II");
        assertEquals(20, Evolution.stingReady(c));
        for (int i = 0; i < 3; i++) Evolution.stingUsed(c);
        assertEquals(0, Evolution.stingReady(c), "three a day");
        c.clock += 24;
        assertEquals(20, Evolution.stingReady(c), "a new day");
        assertEquals(0, Evolution.stingReady(AirTest.human()));
        Battle.Target t = new Battle.Target("Raider", 30, 5, 2, 0.2, new int[]{5, 6, 3, 5, 5, 4, 5}, 50);
        StringBuilder log = new StringBuilder();
        Battle.poisonDart(t, 20, log, "sting");
        assertTrue(log.toString().contains("The sting's poison in him: Poison 20"), log.toString());
    }

    @Test
    void vampireMitochondriaHungerSoonerAndAFullDaysFoodHeals() {
        Character c = with("Vampire mitochondria II"), plain = AirTest.human();
        double max = c.max(Rules.Stat.FOOD);
        assertNull(plain.stageOf(Rules.Stat.FOOD, 0.9 * max, max));
        assertNotNull(c.stageOf(Rules.Stat.FOOD, 0.9 * max, max), "a stage sooner");
        assertNull(c.stageOf(Rules.Stat.FOOD, max, max), "full: none");
        c.survival.put(Rules.Stat.FOOD, max);
        c.hp = c.hpMax() - 10;
        c.clock = 48;
        c.evoFed = true;
        Evolution.organsHour(c);
        assertEquals(c.hpMax() - 4, c.hp, "6 HP at T2");
        c.survival.put(Rules.Stat.FOOD, 0.5 * max);
        c.clock = 50;
        Evolution.organsHour(c);
        c.clock = 72;
        int hp = c.hp;
        Evolution.organsHour(c);
        assertEquals(hp, c.hp, "a hungry day heals nothing");
    }

    @Test
    void theIsstiAntibodyAgainstItsChosenKind() {
        Character c = with("Issti antibody I");
        assertFalse(Evolution.venomous().isEmpty(), "the venomous creatures");
        String kind = Evolution.venomous().get(0);
        assertEquals(0, Evolution.antibody(c, kind), 1e-9, "no kind chosen yet");
        c.evoVenom = kind;
        assertEquals(0.5, Evolution.antibody(c, kind), 1e-9);
        assertEquals(0, Evolution.antibody(c, "Raider"), 1e-9, "only its kind");
        Character c4 = with("Issti antibody IV");
        c4.evoVenom = kind;
        assertEquals(0.95, Evolution.antibody(c4, kind), 1e-9);
    }

    @Test
    void regenerationRegrowsALimbAndKnitsFaster() {
        Character c = with("Regeneration II");
        assertNull(c.fitLimb("left_arm", "missing"));
        assertEquals(0, c.efficiency("left_arm"), 1e-9);
        c.survival.put(Rules.Stat.BLOOD, 0.5 * c.max(Rules.Stat.BLOOD));
        Evolution.organsHour(c);
        assertEquals(0, c.efficiency("left_arm"), 1e-9, "paused under Blood 75 %");
        c.survival.put(Rules.Stat.BLOOD, c.max(Rules.Stat.BLOOD));
        for (int h = 0; h < 2190; h++) Evolution.organsHour(c);   // a quarter of a year at T2 = half the arm
        assertEquals(50, c.efficiency("left_arm"), 1, "half grown: half its use");
        assertTrue(c.inSlot("limb:left_arm").name().startsWith("Regrowing"));
        for (int h = 0; h < 2200; h++) Evolution.organsHour(c);
        assertNull(c.inSlot("limb:left_arm"), "grown back in half a year at T2");
        assertEquals(2, Evolution.crippledHeal(c), 1e-9, "a splinted leg knits twice as fast");
    }

    @Test
    void thePouchHidesSmallItemsUntilAStripSearch() {
        PlayerMock owner = player(0.5, 0.5, false), other = player(2.5, 0.5, false);
        Character c = plugin.character(owner);
        assertNull(c.graftGene("Pouch I"));
        assertEquals(1, Evolution.pouchSize(c));
        c.pouch.add("gear:Glasses");
        assertTrue(Evolution.pouchKg(c) > 0);
        String r = Evolution.stripSearch(other, c);
        assertTrue(r.contains("pouch"), r);
        assertTrue(Items.has(other, "gear:Glasses"), "the searcher has it");
        assertTrue(c.pouch.isEmpty());
        assertTrue(Evolution.stripSearch(other, c).contains("nothing hidden"));
    }

    @Test
    void theSensingSenseReadsAFoe() {
        Battle.Target t = new Battle.Target("Raider", 30, 5, 2, 0.2, new int[]{5, 6, 3, 5, 5, 4, 5}, 50);
        t.hp = 12;
        t.bleeding = 2;
        String r = Evolution.sense(t);
        assertTrue(r.startsWith("Raider: HP 12/30, Pain bearable, Blood ") && r.contains("bleeding 2"), r);
        assertEquals(List.of(3, 5), List.of((int) Evolution.gene("Sensing sense", 2).other().get("sense").doubleValue(),
                (int) Evolution.gene("Sensing sense", 4).other().get("sense").doubleValue()), "T1 twice a fight, one more a tier");
    }
}
