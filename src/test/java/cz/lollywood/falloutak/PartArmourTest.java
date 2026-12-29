package cz.lollywood.falloutak;

import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TODO 34 (RULED 11-28 night: *"Creatures and raiders still have one armour value for the whole body" - add different armor values
 * on TODO when we will do creature run.*): a person wears his own pieces of the catalogue (an outfit drawn, each piece at its
 * condition), a creature its hide or scales by part; a hit reads the armour where it lands; the kill XP stays the kind's.
 */
class PartArmourTest extends MockGame {

    private static final Set<String> PEOPLE = Set.of("raider", "raider-bow", "raider-melee", "patrol", "trader", "league");

    @Test
    void aPersonsArmourByPartIsHisOwnCataloguePieces() {
        Random r = new Random(5);
        int helmets = 0, bare = 0;
        for (String k : PEOPLE) {
            Arena.Foe f = Arena.FOES.get(k);
            assertFalse(f.wears().isEmpty(), k + ": an outfit to draw");
            for (int i = 0; i < 60; i++) {
                Arena.Armour ar = Arena.armour(f, r);
                assertNotNull(ar);
                Map<String, Character.Worn> bySlot = new HashMap<>();
                for (Character.Worn w : ar.worn()) {
                    assertNotNull(Data.ARMOUR.get(w.set()), w.set());
                    assertTrue(w.condition() >= Arena.WORN_MIN && w.condition() <= Arena.WORN_MAX, "scavenged: " + w.condition());
                    bySlot.put(w.slot(), w);
                }
                for (Rules.Part q : Rules.Part.values()) {
                    Character.Worn w = bySlot.get(Character.slotOf(q));
                    if (w == null) {
                        assertEquals(0, ar.partDt()[q.ordinal()], k + " " + q + ": bare");
                        assertEquals(0, ar.partDr()[q.ordinal()], 1e-9);
                        continue;
                    }
                    Data.Armour a = Data.ARMOUR.get(w.set());
                    double share = Character.conditionShare(w.condition());
                    assertEquals((int) Math.round(a.dt("Normal") * share), ar.partDt()[q.ordinal()], k + " " + q + " " + w.set());
                    assertEquals(a.dr("Normal") * share / 100, ar.partDr()[q.ordinal()], 1e-9, k + " " + q + " " + w.set());
                }
                if (bySlot.containsKey("Head")) helmets++; else bare++;
                // the whole body = the parts' mean by a man's front areas (04d §1)
                Map<Rules.Part, Double> s = Rules.strikeShares(0, false, false, 1, 0);
                double sum = 0, mdr = 0;
                for (Map.Entry<Rules.Part, Double> e : s.entrySet()) { sum += e.getValue(); mdr += e.getValue() * ar.partDr()[e.getKey().ordinal()]; }
                assertEquals(mdr / sum, ar.dr(), 0.001);
            }
        }
        assertTrue(helmets > 0 && bare > 0, "some wear a helmet, some go bare-headed: " + helmets + " / " + bare);
    }

    @Test
    void aCreaturesHideByPartKeepsItsWholeBodyValueAsTheMean() {
        Arena.Armour boar = Arena.armour(Arena.FOES.get("boar"), new Random(1));
        assertEquals(3, boar.partDt()[Rules.Part.TORSO.ordinal()], "the boar's shoulder shield");
        assertEquals(2, boar.partDt()[Rules.Part.HEAD.ordinal()]);
        assertEquals(0, boar.partDt()[Rules.Part.LEFT_LEG.ordinal()], "its legs bare");
        assertEquals(0, boar.partDt()[Rules.Part.RIGHT_ARM.ordinal()], "ARMS = both forelegs");
        assertTrue(boar.worn().isEmpty(), "a creature wears nothing to take");
        for (String k : List.of("boar", "trhac", "radmie", "krtek", "krtek-old", "ticks")) {
            Arena.Foe f = Arena.FOES.get(k);
            Arena.Armour ar = Arena.armour(f, new Random(1));
            assertNotNull(ar, k);
            assertEquals(f.dt(), ar.dt(), k + ": its mean is its old single DT");
            assertEquals(f.dr(), ar.dr(), 0.03, k);
        }
        assertEquals(6, Arena.armour(Arena.FOES.get("radmie"), new Random(1)).partDt()[Rules.Part.HEAD.ordinal()], "its head plates");
        assertEquals(4, Arena.armour(Arena.FOES.get("radmie"), new Random(1)).partDt()[Rules.Part.TORSO.ordinal()], "the rest: its statblock's");
        assertNull(Arena.armour(Arena.FOES.get("wolves"), new Random(1)), "a wolf: one value everywhere");
        for (String k : List.of("radmie", "trhac", "boar", "wolves", "drone-recon"))
            assertFalse(Arena.humanoid(Arena.FOES.get(k)), k + ": no man's shape (a modelled creature names no mob)");
        for (String k : List.of("raider", "patrol", "jozin", "humanoid-light"))
            assertTrue(Arena.humanoid(Arena.FOES.get(k)), k + ": a man's shape");
    }

    @Test
    void anUnaimedHitLandsByTheBodysAreas() {
        Battle.Target boar = Arena.target(Arena.FOES.get("boar"), "boar", new Random(1));
        assertFalse(boar.humanoid);
        Random r = new Random(9);
        Map<Rules.Part, Integer> n = new EnumMap<>(Rules.Part.class);
        int N = 40_000;
        for (int i = 0; i < N; i++) n.merge(Battle.lands(boar, null, null, r), 1, Integer::sum);
        assertEquals(0.55, n.get(Rules.Part.TORSO) / (double) N, 0.01, "a creature's body");
        assertEquals(0.15, n.get(Rules.Part.HEAD) / (double) N, 0.01);
        assertEquals(0.075, n.get(Rules.Part.LEFT_LEG) / (double) N, 0.008);
        assertNull(n.get(Rules.Part.GROIN));
        Battle.Target raider = Arena.target(Arena.FOES.get("raider"), "raider", new Random(1));
        assertTrue(raider.humanoid);
        Map<Rules.Part, Integer> m = new EnumMap<>(Rules.Part.class);
        for (int i = 0; i < N; i++) m.merge(Battle.lands(raider, null, null, r), 1, Integer::sum);
        Map<Rules.Part, Double> front = Rules.strikeShares(0, false, false, 1, 0);
        for (Rules.Part q : List.of(Rules.Part.TORSO, Rules.Part.LEFT_LEG, Rules.Part.HEAD))
            assertEquals(front.get(q), m.getOrDefault(q, 0) / (double) N, 0.01, q + ": a man's real front areas");
        Battle.Target wolf = Arena.target(Arena.FOES.get("wolves"), "wolf", new Random(1));
        java.util.Set<Rules.Part> struck = new java.util.HashSet<>();
        Random many = new Random(5);
        for (int i = 0; i < 300; i++) struck.add(Battle.lands(wolf, null, null, many));
        assertTrue(struck.size() > 3, "one value everywhere: the armour is the same, but a crit is its part's (the 247th)");
    }

    @Test
    void theHitReadsTheArmourWhereItLandsAndSaysSo() {
        Battle.Target boar = Arena.target(Arena.FOES.get("boar"), "boar", new Random(1));
        assertEquals(3, boar.dtAt(Rules.Part.TORSO));
        assertEquals(0, boar.dtAt(Rules.Part.LEFT_LEG));
        assertEquals(boar.dt, boar.dtAt(null), "no part: the whole body's");
        int torso = Combat.damage(10, 1, 0, 0, boar.dtAt(Rules.Part.TORSO), boar.drAt(Rules.Part.TORSO), false);
        int leg = Combat.damage(10, 1, 0, 0, boar.dtAt(Rules.Part.LEFT_LEG), boar.drAt(Rules.Part.LEFT_LEG), false);
        assertTrue(leg > torso, "a leg bleeds more than the shield: " + leg + " / " + torso);
        Map<Rules.Part, Integer> landed = new LinkedHashMap<>();
        landed.put(Rules.Part.TORSO, 1);
        landed.put(Rules.Part.HEAD, 2);
        assertEquals("; his torso DT 3, DR 15 %, head DT 2, DR 10 %", Battle.armourSaid(boar, landed));
        Battle.Target wolf = Arena.target(Arena.FOES.get("wolves"), "wolf", new Random(1));
        assertEquals("; DT " + wolf.dt + ", DR " + Math.round(wolf.dr * 100) + " %", Battle.armourSaid(wolf, landed), "one value: as before");
    }

    @Test
    void hisBlowsOnABoarReadItsShieldOrItsBareLeg() {   // the player's own attack, end to end
        Arena.use = world;
        Travel.use(WorldMapTest.fixture());
        Travel.here("Roadside");
        try {
            PlayerMock p = player();
            plugin.character(p).hp = 1000;
            p.getInventory().setItem(0, Items.made(Production.design("Swords", "Machete"), 1, 100));
            Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("creature:boar"), "fight", 1), true));
            Travel.sceneTerrain = "road";
            String r = Travel.battleMap(plugin, p, Arena.Mode.AMBUSH);
            assertTrue(r.startsWith("AMBUSH"), r);
            Battle.State s = plugin.battle.state(p);
            UUID u = s.targets.keySet().iterator().next();
            Battle.Target boar = s.targets.get(u);
            assertNotNull(boar.partDt, "the boar's hide by part");
            org.bukkit.Location here = p.getLocation(), ahead = here.clone().add(0, 0, 1.5);
            for (int x = -1; x <= 1; x++) for (int z = 0; z <= 3; z++) for (int y = 0; y <= 2; y++)
                world.getBlockAt(here.getBlockX() + x, here.getBlockY() + y, here.getBlockZ() + z).setType(org.bukkit.Material.AIR);
            ahead.setDirection(here.toVector().subtract(ahead.toVector()));
            server.getEntity(u).teleport(ahead);
            plugin.battle.d100 = () -> 30;   // a plain hit, no crit
            boolean torso = false, leg = false;
            said(p);
            for (int i = 0; i < 80 && !(torso && leg); i++) {
                boar.hp = 100_000;
                server.getEntity(u).teleport(ahead);   // his blows knock it back out of the machete's reach
                s.ap = 99; s.lastLeft = 0; s.lastRight = 0;
                org.bukkit.Location me = p.getLocation();
                me.setDirection(server.getEntity(u).getLocation().add(0, 0.5, 0).toVector().subtract(p.getEyeLocation().toVector()));
                p.teleport(me);
                p.getInventory().setHeldItemSlot(0);
                server.getPluginManager().callEvent(new org.bukkit.event.player.PlayerInteractEvent(p, org.bukkit.event.block.Action.LEFT_CLICK_AIR,
                        p.getInventory().getItemInMainHand(), null, org.bukkit.block.BlockFace.SELF, org.bukkit.inventory.EquipmentSlot.HAND));
                String h = said(p);
                if (h.contains("his torso DT 3, DR 15 %")) torso = true;
                if (h.contains("left leg DT 0, DR 3 %") || h.contains("right leg DT 0, DR 3 %")) leg = true;
                if (i == 0) assertTrue(h.contains("HIT") && h.contains("; his "), "his blow lands by part: " + h);
            }
            assertTrue(torso, "some blows on its shoulder shield");
            assertTrue(leg, "some on a bare leg");
            plugin.battle.stop(p);
        } finally {
            Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear();
            plugin.battle.d100 = () -> new Random().nextInt(100) + 1;
        }
    }

    @Test
    void aRaidersKillXpCountsWhatHeWears() {   // Marek 12-01: *"XP should include the equipment in the calculation"*
        assertEquals(122, Arena.xpOfKey("raider"), "the statblock named: its own whole-body armour, the yardstick's anchor");
        Battle.Target t = Arena.target(Arena.FOES.get("raider"), "raider", new Random(1));
        assertFalse(t.worn.isEmpty());
        long dressed = Battle.killXp(t);
        assertEquals(t.xp, dressed, "set as he is made");
        int[] keep = t.partDt.clone();
        double[] keepDr = t.partDr.clone();
        Arrays.fill(t.partDt, 0);
        Arrays.fill(t.partDr, 0);
        long bare = Battle.killXp(t);
        assertTrue(bare < dressed, "his pieces make him dearer: " + bare + " / " + dressed);
        // the yardstick's hit where it lands: a helmet that stops all of it takes the head's front share off the hit
        double open = Battle.yardstickHit(t);
        t.partDt[Rules.Part.HEAD.ordinal()] = 100;
        assertEquals(open * (1 - Rules.strikeShares(0, false, false).get(Rules.Part.HEAD)), Battle.yardstickHit(t), 1e-9);
        System.arraycopy(keep, 0, t.partDt, 0, keep.length);
        System.arraycopy(keepDr, 0, t.partDr, 0, keepDr.length);
        assertEquals(dressed, Battle.killXp(t));
        Set<Long> xps = new HashSet<>();
        for (int i = 0; i < 80; i++) xps.add(Arena.target(Arena.FOES.get("raider"), "raider", new Random(i)).xp);
        assertTrue(xps.size() > 1, "the men of one kind pay by what each wears: " + xps);
    }

    @Test
    void aSearchTakesThePiecesHeWore() {
        PlayerMock p = player();
        Battle.Target t = Arena.target(Arena.FOES.get("raider-melee"), "Raider brawler", new Random(2));
        t.hp = -1;
        assertFalse(t.worn.isEmpty());
        Loot.Body x = new Loot.Body(t, new Random(1));
        assertEquals(t.worn, x.worn);
        String s = Loot.search(plugin, p, x);
        for (Character.Worn w : t.worn) assertTrue(s.contains(w.set()) && s.contains(w.slot().toLowerCase(Locale.ROOT) + " " + Math.round(w.condition()) + " %"), s);
        int pieces = 0;
        for (ItemStack it : p.getInventory().getContents()) {
            if (it == null) continue;
            String id = Items.id(it);
            for (Character.Worn w : t.worn) if (id != null && id.equals(Items.armourId(w.set(), w.slot()))) pieces++;
        }
        assertEquals(t.worn.size(), pieces, "each piece into his pack");
        Battle.Target boar = Arena.target(Arena.FOES.get("boar"), "boar", new Random(1));
        assertTrue(new Loot.Body(boar, new Random(1)).worn.isEmpty(), "a creature: nothing worn");
    }
}
