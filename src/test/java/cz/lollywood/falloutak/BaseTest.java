package cz.lollywood.falloutak;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The base's store (05c §7): rows by type, tier and rarity, the unlocked items, the chests (Marek 11-19: *"one chest per type, rows by
 * tiers and rarities. And physical Mess Chest"*); since part 7's round 4 the PARTS and the items assembled from them (Marek 11-20:
 * *"I think the armor slots could be simplified to just armor parts, with each slot made of several armor parts (could be another
 * recipe, but an instant one). It also simplifies repair."*).
 */
class BaseTest {
    static Production.Design d(String category, String name) {
        Production.Design d = Production.design(category, name);
        assertNotNull(d, category + "|" + name);
        return d;
    }

    @Test
    void unlockedFromTheStartBroughtInOrByTheGm() {
        Base b = new Base(null);
        assertTrue(b.unlocked(Data.ARMOUR.get("Metal Armor"), "Chest"));              // Tier II, rarity 1: the base can make it
        assertFalse(b.unlocked(Data.ARMOUR.get("Metal Armor"), "Feet"));              // no such piece
        assertFalse(b.unlocked(Data.ARMOUR.get("Leather Armor"), "Legs"));            // rarity 2
        assertTrue(b.disassemble(new Character.Worn("Leather Armor", "Legs", 70)) >= 0);   // brought in: that piece is unlocked
        assertTrue(b.unlocked(Data.ARMOUR.get("Leather Armor"), "Legs"));
        assertTrue(b.unlocked(Production.piece("Leather Armor", "Legs")));
        assertFalse(b.unlocked(Data.ARMOUR.get("Leather Armor"), "Chest"));
        assertTrue(b.toggleSet("Leather Armor"));                                    // the GM: the whole set
        assertTrue(b.unlocked(Data.ARMOUR.get("Leather Armor"), "Chest"));
        assertFalse(b.toggleSet("Leather Armor"));
        assertFalse(b.unlocked(Data.ARMOUR.get("Leather Armor"), "Chest"));
        assertTrue(b.unlocked(Data.ARMOUR.get("Leather Armor"), "Legs"));             // what was brought in stays
        // the other items the same way
        assertTrue(b.unlocked(d("Pistols", "Pipe pistol")));
        Production.Design ten = d("Pistols", "10mm Pistol");                          // Tier III R3 (the 209th)
        assertFalse(b.unlocked(ten));
        b.disassemble(ten, 1, 100);
        assertTrue(b.unlocked(ten));
        assertEquals(ten.parts.stream().filter(p -> p.type.equals("Firearm parts")).mapToInt(p -> p.count).sum(),
                b.count("Firearm parts", 3, 3));                                       // and its parts are in the store (99: by its work)
        Production.Design knife = d("Knives", "Combat knife");                       // Tier III: the GM unlocks it by its key
        assertFalse(b.unlocked(knife));
        assertTrue(b.toggleSet(knife.key()));
        assertTrue(b.unlocked(knife));
    }

    @Test
    void anItemIsAssembledFromItsPartsAtOnce() {
        Base b = new Base(null);
        Production.Design pipe = d("Pistols", "Pipe pistol");                          // gun parts I + light weapon parts I (161 (a): by its fighting worth)
        int fp = pipe.parts.get(0).count, lp = pipe.parts.get(1).count;
        assertEquals("Firearm parts", pipe.parts.get(0).type);
        assertEquals(0, b.canAssemble(pipe));
        assertEquals(fp + " Firearm parts I, " + lp + " Light weapon parts I", b.missing(pipe));
        b.addUnits("Firearm parts", 1, 1, fp + 3);
        b.addUnits("Light weapon parts", 1, 2, lp + 2);                                // rarity 2: not this item's
        assertEquals(0, b.canAssemble(pipe));
        b.addUnits("Light weapon parts", 1, 1, lp);
        assertEquals(1, b.canAssemble(pipe));
        assertEquals("", b.missing(pipe));
        assertFalse(b.assemble(pipe, 2));                                              // not enough: nothing taken
        assertEquals(fp + 3, b.count("Firearm parts", 1, 1));
        assertTrue(b.assemble(pipe, 1));
        assertEquals(3, b.count("Firearm parts", 1, 1));
        assertEquals(0, b.count("Light weapon parts", 1, 1));
        assertEquals(lp + 2, b.count("Light weapon parts", 1, 2));                     // the rarity 2 ones stay
        assertEquals(0, b.canAssemble(pipe));
        // a batch gives several: arrows by five
        Production.Design arrows = d("Arrows", "Metal-headed arrows");
        assertEquals(5, arrows.makes);
        for (Production.Part p : arrows.parts) b.addUnits(p.type, p.tier, 1, 2 * p.count + 1);   // two batches' parts and a spare (A9: by the data)
        assertEquals(2, b.canAssemble(arrows));
        // a locked item does not assemble, whatever the parts (Leather Armor is rarity 2)
        Production.Design leather = Production.piece("Leather Armor", "Chest");
        b.addUnits("Soft armour parts", 1, 2, count(leather, "Soft armour parts") + 1);   // A9: by the data
        assertEquals(0, b.canAssemble(leather));
        b.toggleSet("Leather Armor");
        assertTrue(b.canAssemble(leather) > 0);
    }

    @Test
    void roundsTakeLoadsByTheirCalibre() {
        // Marek 11-20: "Pistol, rifle and shotgun ammo, I would simplify all to just ammo (with possible some types needing more than 1 piece per ammo piece)"
        Base b = new Base(null);
        b.addUnits("Ammo", 1, 1, 10);
        assertEquals(10, b.canAssemble(d("Pistol rounds", "Remanufactured pistol rounds")));
        assertEquals(5, b.canAssemble(d("Rifle rounds", "Remanufactured rifle rounds")));
        assertEquals(5, b.canAssemble(d("Shotgun shells", "Scrap-shot shells")));
        assertEquals(50, d("Heavy rounds", "Nails and bolts").makes);                  // 82nd: from a Metal II, two nails a load
    }

    @Test
    void backThroughTheMessChestAnItemComesApartAtItsCondition() {
        // round 5 (Marek 11-20): ""loses the damaged share" - this trivialises repair. ... we could use that average condition for
        // parts + the undamaged parts."
        Base b = new Base(null);
        Production.Design chest = Production.piece("Metal Armor", "Chest");           // soft + hard, Tier II (the counts by its fighting worth, 161 (a))
        int S = count(chest, "Soft armour parts"), H = count(chest, "Hard armour parts"), all = S + H;
        assertEquals(all, chest.parts.stream().mapToInt(p -> p.count).sum());
        assertEquals(all, b.disassemble(new Character.Worn("Metal Armor", "Chest", 100)));
        assertEquals(all, b.disassemble(new Character.Worn("Metal Armor", "Chest", 60)));   // ALL its parts, at 60 %
        Base.Pool hard = b.pools.get(Base.key("Hard armour parts", 2, 1));
        assertEquals(2 * H, hard.count);
        assertEquals(H, hard.fresh);                                                  // the undamaged apart
        assertEquals(60, hard.average(), 1e-9);                                       // the worn at their average
        assertEquals(-1, b.disassemble(new Character.Worn("Nonsense", "Chest", 90)));    // nothing the data knows
        // assembled: the worn parts first (it comes out at their average) or the undamaged
        assertEquals(60, b.conditionOf(chest, false), 1e-9);
        assertEquals(100, b.conditionOf(chest, true), 1e-9);
        assertEquals(1, b.canAssembleFresh(chest));
        assertEquals(60, b.assemble(chest, 1, false), 1e-9);
        assertEquals(0, b.worn("Hard armour parts", 2, 1));
        assertEquals(100, b.assemble(chest, 1, true), 1e-9);
        assertEquals(-1, b.assemble(chest, 1, true), 1e-9);                            // none left: nothing taken
        // a mix: the chest's hard and soft undamaged, the legs' hard and soft worn at 40 %: the worn first, then the undamaged
        Production.Design legs = Production.piece("Metal Armor", "Legs");
        int ls = count(legs, "Soft armour parts"), lh = count(legs, "Hard armour parts");
        assertTrue(ls <= S && lh <= H && ls + lh > 0, "the legs take fewer of each");
        b.addUnits("Hard armour parts", 2, 1, H);
        b.addUnits("Soft armour parts", 2, 1, S);
        b.disassemble(legs, 1, 40);
        assertEquals((lh * 40 + (H - lh) * 100 + ls * 40 + (S - ls) * 100) / (double) all, b.conditionOf(chest, false), 1e-9);
        // a broken item's parts come back at 0 %: they still count, and the repair job mends them
        Base z = new Base(null);
        assertEquals(all, z.disassemble(new Character.Worn("Metal Armor", "Chest", 0)));
        assertEquals(all, z.worn("Hard armour parts", 2, 1) + z.worn("Soft armour parts", 2, 1));
        // a batch comes apart only whole: seven arrows give one batch's parts, four give nothing
        Production.Design arrows = d("Arrows", "Stone-headed arrows");
        Base c = new Base(null);
        assertEquals(arrows.parts.stream().mapToInt(p -> p.count).sum(), c.disassemble(arrows, 7, 100));
        assertEquals(0, c.disassemble(arrows, 4, 100));
        assertEquals(count(arrows, "Light weapon parts"), c.count("Light weapon parts", 1, 1));
    }

    /** A design's count of one parts type (the counts by its fighting worth change with the sim: 161 (a), 96th). */
    static int count(Production.Design d, String type) {
        return d.parts.stream().filter(p -> p.type.equals(type)).mapToInt(p -> p.count).sum();
    }

    @Test
    void theRepairMendsAWornRow() {
        // round 5 [mine, EXAMPLE]: points to up to 3 worn parts; a part that reaches 100 joins the undamaged
        Base b = new Base(null);
        int H = count(Production.piece("Metal Armor", "Chest"), "Hard armour parts");
        b.disassemble(Production.piece("Metal Armor", "Chest"), 1, 60);              // its H hard at 60 %
        assertEquals(3, b.repair("Hard armour parts", 2, 1, 30, 3));                   // 60 + 30 < 100: the average rises
        Base.Pool hard = b.pools.get(Base.key("Hard armour parts", 2, 1));
        assertEquals(0, hard.fresh);
        assertEquals((H * 60 + 90) / (double) H, hard.average(), 1e-9);
        assertEquals(3, b.repair("Hard armour parts", 2, 1, 60, 3));                   // Mr. Fixit's 60: three to full
        assertEquals(3, hard.fresh);
        assertEquals(H - 3, b.worn("Hard armour parts", 2, 1));
        assertEquals(0, b.repair("Firearm parts", 1, 1, 30, 3));                       // nothing worn there
        assertTrue(b.wornRows().stream().anyMatch(p -> p.type.equals("Hard armour parts")));
    }

    @Test
    void theChests() {
        Base b = new Base(null);
        Base.Spot a = new Base.Spot("world", 1, 4, 1), a2 = new Base.Spot("world", 2, 4, 1), m = new Base.Spot("world", 5, 4, 5);
        b.setChest("Hard armour parts", List.of(a, a2));                              // a double chest
        assertEquals("Hard armour parts", b.chestAt("world", 2, 4, 1));
        assertNull(b.chestAt("world_nether", 2, 4, 1));
        b.setChest("Soft armour parts", List.of(a, a2));                              // the same chest made another type's
        assertEquals("Soft armour parts", b.chestAt("world", 1, 4, 1));
        assertFalse(b.chests.containsKey("Hard armour parts"));
        b.setChest(Base.MESS, List.of(m));
        b.setChest(Base.MESS, List.of(new Base.Spot("world", 9, 4, 9)));               // several Mess Chests
        assertEquals(2, b.chests.get(Base.MESS).size());
        b.forget(List.of(m));
        assertNull(b.chestAt("world", 5, 4, 5));
        assertEquals(List.of("Soft armour parts", "Hard armour parts"), Base.types().subList(0, 2));
        assertEquals(26, Base.types().size());                                         // part 7's catalogue: a chest a type
        assertTrue(Base.category("Body armour"));                                      // round 5: a chest of an item category too
        assertEquals(55, Base.categories().size());   // 0.155.0: the 60 mm mortar bombs (OPEN 55); 0.151.0: the drones (TODO 28); 0.126.0: the armour upgrades' two slots; 0.104.0: mines, alarms; 0.103.0: sling stones, darts; 0.102.0: the shields; 0.100.0: the two black-powder ammunitions; 0.96.0: + the accessories' four slots;                                 // 0.94.0: a rounds category a calibre (05d)
    }

    @Test
    void theFileAndTheOldStores(@TempDir Path dir) throws Exception {
        // 0.25.0 kept every armour piece apart: read once into parts (Body armour = 3 hard + 3 soft a piece, at its condition)
        Files.writeString(dir.resolve("base.json"), "{\"units\": [{\"type\": \"Body armour\", \"tier\": 2, \"rarity\": 1, \"condition\": 80},"
                + " {\"type\": \"Body armour\", \"tier\": 2, \"rarity\": 1, \"condition\": 40}], \"place\": {\"world\": \"world\"}}");
        Base b = new Base(dir);
        int hk = Units.k("Hard armour parts", 2), sk = Units.k("Soft armour parts", 2);   // A9: the old pieces' parts in today's units
        assertEquals(6 * hk, b.count("Hard armour parts", 2, 1));                     // 3 at 80 %, 3 at 40 %
        assertEquals(6 * sk, b.count("Soft armour parts", 2, 1));
        assertEquals(60, b.pools.get(Base.key("Hard armour parts", 2, 1)).average(), 1e-9);
        b.setChest(Base.MESS, List.of(new Base.Spot("world", 0, 4, 0)));
        b.disassemble(new Character.Worn("Leather Armor", "Legs", 70));
        Base again = new Base(dir);
        assertEquals(6 * hk, again.count("Hard armour parts", 2, 1));
        assertEquals(Base.MESS, again.chestAt("world", 0, 4, 0));
        assertTrue(again.unlocked(Data.ARMOUR.get("Leather Armor"), "Legs"));
        // 0.42.0's rows of the 46 types: into parts too; the current types stay; an old type's chest that is a category now stays
        Files.writeString(dir.resolve("base.json"), "{\"pools\": [{\"type\": \"Body armour\", \"tier\": 2, \"rarity\": 1, \"count\": 2, \"condition\": 200},"
                + " {\"type\": \"Head armour\", \"tier\": 2, \"rarity\": 1, \"count\": 2, \"condition\": 150},"
                + " {\"type\": \"Pistols\", \"tier\": 1, \"rarity\": 1, \"count\": 3, \"fresh\": 3},"
                + " {\"type\": \"Rifle ammo\", \"tier\": 2, \"rarity\": 1, \"count\": 20, \"fresh\": 20},"
                + " {\"type\": \"Metal\", \"tier\": 2, \"rarity\": 1, \"count\": 4, \"condition\": 400}],"
                + " \"chests\": {\"Body armour\": [{\"world\": \"world\", \"x\": 1, \"y\": 4, \"z\": 1}], \"Metal\": [{\"world\": \"world\", \"x\": 2, \"y\": 4, \"z\": 1}]}}");
        Base read = new Base(dir);
        assertEquals((6 + 2) * hk, read.count("Hard armour parts", 2, 1));            // 2 bodies at 100 %, 2 heads at 75 %
        assertEquals(6 * Units.k("Firearm parts", 1), read.count("Firearm parts", 1, 1));   // 3 pistols: 2 firearm parts + 1 light each
        assertEquals(3 * Units.k("Light weapon parts", 1), read.count("Light weapon parts", 1, 1));
        assertEquals(40, read.count("Ammo", 2, 1));                                    // a rifle round = 2 loads
        assertEquals(4, read.pools.get("Metal, Tier II, rarity 1").fresh);             // 0.26.0's sum: all undamaged
        assertEquals("Body armour", read.chestAt("world", 1, 4, 1));                  // round 5: the category's chest
        assertEquals("Metal", read.chestAt("world", 2, 4, 1));
        assertEquals((6 + 2) * hk, new Base(dir).count("Hard armour parts", 2, 1));   // written back once, converted
        Files.writeString(dir.resolve("base.json"), "{ not json");
        assertTrue(new Base(dir).pools.isEmpty());                                    // a bad file is set aside, not lost
        try (var s = Files.list(dir)) { assertTrue(s.anyMatch(f -> f.getFileName().toString().startsWith("base.bad-"))); }
    }
}
