package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.LivingEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntSupplier;

import static org.junit.jupiter.api.Assertions.*;

/** The perks and the traits at work (TODO 58, 59; Marek 12-25, the 211th: *""perks are only text" - please fix that."*). */
class FeatsTest extends MockGame {
    @BeforeEach
    void map() { Arena.use = world; Travel.use(WorldMapTest.fixture()); Travel.here("Roadside"); }

    @AfterEach
    void noMap() { Arena.use = null; Arena.current = null; Travel.map = null; Travel.file = null; Travel.scene.clear(); Travel.season = 1; }

    private static Character sheet(String... feats) { return with(new Character(), feats); }

    private static Character with(Character c, String... feats) {
        for (String n : feats) {
            Data.Perk k = Data.PERKS.get(n.contains(": ") ? n.substring(0, n.indexOf(": ")) : n);
            Data.Trait t = Data.TRAITS.get(n);
            assertTrue(k != null || t != null, n);
            (k != null ? c.perks : c.traits).add(new Character.Feat(n, "", ""));
            boolean nums = k != null ? k.hasNumbers() : t.hasNumbers();
            if (nums) c.effects.add(new Character.Effect(n, k != null ? "perk" : "trait", (k != null ? "perk:" : "trait:") + n, true, k != null ? k.mods().clone() : t.mods().clone(), k != null ? k.other() : t.other(), 0, null, 100));
        }
        c.hp = c.hpMax();
        return c;
    }

    private static Battle.Target raider() { return Arena.target(Arena.FOES.get("raider"), "Raider", new Random(1)); }

    private static Battle.Target robot() { return Arena.target(Arena.FOES.get("security-robot"), "Robot", new Random(1)); }

    private static IntSupplier dice(int... r) { int[] k = {0}; return () -> r[Math.min(k[0]++, r.length - 1)]; }

    private static double factor(Character c, String weapon, Battle.Target t, boolean unseen) { return Feats.factor(c, Battle.GEAR.get(weapon), t, unseen, null); }

    private Battle.State fight(PlayerMock p, int raiders, Arena.Mode mode) {
        Travel.scene.add(new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("raiders:pond"), "fight", raiders), mode != Arena.Mode.AMBUSHED));
        Travel.sceneTerrain = "field";
        String r = Travel.battleMap(plugin, p, mode);
        assertFalse(r.startsWith("!"), r);
        Battle.State s = plugin.battle.state(p);
        Location at = p.getLocation();
        for (int x = -14; x <= 14; x++) for (int z = -14; z <= 14; z++) {
            world.getBlockAt(at.getBlockX() + x, at.getBlockY() - 1, at.getBlockZ() + z).setType(Material.STONE);
            for (int k = 0; k < 5; k++) world.getBlockAt(at.getBlockX() + x, at.getBlockY() + k, at.getBlockZ() + z).setType(Material.AIR);
        }
        for (UUID u : s.fight.dummies) server.getEntity(u).teleport(at.clone().add(60, 0, 60));
        return s;
    }

    /** What the GM still plays, and why: nothing else may be only text. */
    private static final Set<String> WAITS = Set.of("Garrakg Returnz");   // no human flesh is an item

    @Test
    void noPerkAndNoTraitIsOnlyText() throws Exception {
        StringBuilder code = new StringBuilder();
        try (var l = Files.list(Path.of("src/main/java/cz/lollywood/falloutak"))) {
            for (Path f : l.toList()) for (String line : Files.readAllLines(f)) {
                String t = line.strip();
                if (!t.startsWith("*") && !t.startsWith("/*") && !t.startsWith("//") && !t.startsWith("new Feat(")) code.append(line).append('\n');   // the sample sheet's list is no rule
            }
        }
        List<String> text = new ArrayList<>();
        for (Data.Perk k : Data.PERKS.values()) if (!k.hasNumbers() && code.indexOf("\"" + k.name() + "\"") < 0 && code.indexOf("\"" + k.name() + ": ") < 0) text.add(k.name());
        for (Data.Trait t : Data.TRAITS.values()) if (!t.hasNumbers() && code.indexOf("\"" + t.name() + "\"") < 0 && !WAITS.contains(t.name())) text.add(t.name());
        assertTrue(text.isEmpty(), "only text: " + text);
    }

    @Test
    void theAttackCostsWhatThePerksSay() {
        Battle.Weapon pistol = Battle.GEAR.get("9mm pistol"), knife = Battle.GEAR.get("Combat knife");
        Battle.Mode shot = pistol.modes.get(0), swing = knife.modes.get(0);
        int gun = Battle.apOf(sheet(), pistol, shot), blow = Battle.apOf(sheet(), knife, swing);
        assertEquals(gun - 1, Battle.apOf(sheet("Bonus Rate of Fire"), pistol, shot));
        assertEquals(blow, Battle.apOf(sheet("Bonus Rate of Fire"), knife, swing));
        assertEquals(blow - 1, Battle.apOf(sheet("Bonus HtH Attacks"), knife, swing));
        assertEquals(gun + 1, Battle.apOf(sheet("Trigger Discipline"), pistol, shot));
        assertEquals(gun - 1, Battle.apOf(sheet("Fast Shot"), pistol, shot));
        assertEquals(1, Battle.apOf(sheet("Trigger Discipline"), pistol, new Battle.Mode("Steady yourself", 1, 0, 0, false)), "steadying is no attack");
        int load = Battle.reloadAp(sheet(), pistol, false);
        assertEquals((load + 1) / 2, Battle.reloadAp(sheet("Quick Draw"), pistol, false));
        assertEquals(4, Feats.packAp(sheet()));
        assertEquals(3, Feats.packAp(sheet("Quick Pockets")));
        assertEquals(1, Feats.stanceAp(sheet("Quick Recovery"), 2, 0));
        assertEquals(4, Feats.stanceAp(sheet(), 2, 0));
        assertEquals(4, Feats.stanceAp(sheet("Quick Recovery"), 0, 2), "lying down costs as ever");
        assertEquals(0, Feats.gait(sheet("Tunnel Rat"), 2));
        assertEquals(30, Feats.throwRange(sheet("Heave Ho!"), 15));
        assertEquals(11, Feats.throwRange(sheet("Mime"), 15));
        assertEquals(4, Feats.minStrength(sheet("Weapon Handling"), 6));
        Data.TrapDef mine = Data.TRAPS.values().stream().filter(d -> d.effect().equals("blast") && d.ap() > 1).findFirst().orElseThrow();
        assertEquals((mine.ap() + 1) / 2, Feats.setAp(sheet("Demolition Expert"), mine));
    }

    @Test
    void theHarmGrowsAsTheyPromise() {
        Battle.Target man = raider(), bot = robot();
        assertEquals(1, factor(sheet(), "9mm pistol", man, false), 1e-9);
        assertEquals(0.75, factor(sheet("Finesse"), "9mm pistol", man, false), 1e-9);
        assertEquals(1.33, factor(sheet("Sadomasochist"), "9mm pistol", man, false), 1e-9);
        assertEquals(2, factor(sheet("Silent Death"), "Combat knife", man, true), 1e-9);
        assertEquals(1, factor(sheet("Silent Death"), "Combat knife", man, false), 1e-9);
        assertEquals(1.15, factor(sheet("Grease Monkey"), "9mm pistol", bot, false), 1e-9);
        assertEquals(1, factor(sheet("Grease Monkey"), "9mm pistol", man, false), 1e-9);
        assertEquals(0.75, factor(sheet("Opportunist"), "9mm pistol", man, false), 1e-9);
        man.hp = 1;
        assertEquals(1.5, factor(sheet("Opportunist"), "9mm pistol", man, false), 1e-9);
        Character hot = sheet("Hot Blooded");
        assertEquals(1, factor(hot, "9mm pistol", man, false), 1e-9);
        hot.hp = hot.hpMax() / 2 - 1;
        assertEquals(1.15, factor(hot, "9mm pistol", man, false), 1e-9);
        Battle.Weapon energy = Battle.GEAR.values().stream().filter(w -> w.skill.equals("Energy Weapons") && !w.damageType.equals("Fire")).findFirst().orElseThrow();
        assertEquals(1.25, Feats.factor(sheet("Overclock"), energy, man, false, null), 1e-9);
        assertEquals(4, Feats.flat(sheet("Bonus Ranged Damage"), Battle.GEAR.get("9mm pistol")));
        assertEquals(0, Feats.flat(sheet("Bonus Ranged Damage"), Battle.GEAR.get("Combat knife")));
        assertEquals(8, Feats.flat(sheet("Bonus HtH Damage", "Heavy Handed"), Battle.GEAR.get("Combat knife")));
        assertEquals(5, Feats.anatomy(sheet("Living Anatomy"), raider(), 3));
        assertEquals(0, Feats.anatomy(sheet("Living Anatomy"), raider(), 0), "a blow the armour stopped");
        assertEquals(0, Feats.anatomy(sheet("Living Anatomy"), bot, 3));
        assertEquals(1.5, Feats.blast(sheet("Demolition Expert"), false, false), 1e-9);
        assertEquals(1, Feats.blast(sheet("Demolition Expert"), true, false), 1e-9, "a fire bottle does not burst");
        assertEquals(1.25 * 1.25, Feats.blast(sheet("Pyromaniac", "Heave Ho!"), true, true), 1e-9);
        assertEquals(1.25, Feats.blast(sheet("Firebug"), false, false), 1e-9);
        assertEquals(27, Feats.taken(sheet("Sadomasochist"), 20));
    }

    private static Map<String, Integer> hit(Character c, String weapon, boolean aimed, Battle.Target t, int turn) {
        Battle.State s = new Battle.State();
        s.ownTurns = turn;
        Combat.Shot sh = new Combat.Shot();
        Feats.toHit(s, c, Battle.GEAR.get(weapon), aimed, aimed, t, sh);
        return sh.extra;
    }

    @Test
    void theAimAndTheCritsDoToo() {
        assertEquals(Map.of("Grease Monkey", 15), hit(sheet("Grease Monkey"), "9mm pistol", false, robot(), 1));
        assertEquals(Map.of("Living Anatomy", 15), hit(sheet("Living Anatomy"), "9mm pistol", true, raider(), 1));
        assertEquals(Map.of("One Hander", 20), hit(sheet("One Hander"), "9mm pistol", false, raider(), 1));
        assertEquals(Map.of("One Hander", -40), hit(sheet("One Hander"), "Hunting rifle", false, raider(), 1));
        assertEquals(Map.of("Good Natured", -10), hit(sheet("Good Natured"), "9mm pistol", false, raider(), 1));
        assertEquals(25, hit(sheet("Two-Pump Chump"), "9mm pistol", false, raider(), 2).get("Two-Pump Chump"));
        assertEquals(-15, hit(sheet("Two-Pump Chump"), "9mm pistol", false, raider(), 3).get("Two-Pump Chump"));
        Character d = sheet("Drunken Master");
        assertTrue(hit(d, "Combat knife", false, raider(), 1).isEmpty());
        d.doses.put("Alcohol", new ArrayList<>(List.of(d.now() - 1)));
        assertEquals(20, hit(d, "Combat knife", false, raider(), 1).get("Drunken Master"));
        d.doses.put("Alcohol", new ArrayList<>(List.of(d.now() - 5)));
        assertTrue(hit(d, "Combat knife", false, raider(), 1).isEmpty(), "sober after 4 hours");
        // Sniper: no penalty by distance within the range
        Combat.Shot sh = new Combat.Shot();
        sh.blocks = 25; sh.perception = 5; sh.range = 40; sh.skill = 80;
        int far = Combat.toHit(sh).chance();
        Feats.toHit(new Battle.State(), sheet("Sniper"), Battle.GEAR.get("Hunting rifle"), false, false, raider(), sh);
        assertEquals(80, Combat.toHit(sh).chance());
        assertTrue(far < 80);
        // the crits
        Battle.State s = new Battle.State();
        assertEquals(20, Feats.crit(s, sheet("More Criticals", "Finesse"), null), 1e-9);
        s.streak = 5;
        assertEquals(5, Feats.crit(s, sheet("Psychopath"), null), 1e-9);
        assertEquals(-10, Feats.better(sheet("Better Criticals", "Heavy Handed"), true));
        assertEquals(20, Feats.better(sheet("Better Criticals", "Heavy Handed"), false));
        Combat.Roll plain = new Combat.Roll(80, 50, 30, true, false, false, 0, 5), miss = new Combat.Roll(80, 90, -10, false, false, false, 0, 0);
        assertTrue(Feats.lucky(sheet("Slayer"), plain, true, dice(50), new StringBuilder()).crit(), "every blow a crit");
        assertFalse(Feats.lucky(sheet("Slayer"), plain, false, dice(50), new StringBuilder()).crit(), "never a shot");
        assertFalse(Feats.lucky(sheet("Slayer"), miss, true, dice(50), new StringBuilder()).crit());
    }

    @Test
    void theLuckProcsComeByLuckAndNeverUnasked() {
        Character c = sheet();
        c.base[Rules.L] = 5;
        int l = c.attr(Rules.L, false);
        Combat.Roll plain = new Combat.Roll(80, 50, 30, true, false, false, 0, 5), crit = new Combat.Roll(80, 10, 70, true, true, false, 3, 5);
        Battle.State s = new Battle.State();
        assertFalse(Feats.proc(c, 1), "silent unless asked for");
        Feats.dice = () -> l;
        assertTrue(Feats.proc(c, 1));
        assertTrue(Feats.lucky(c, plain, false, dice(50), new StringBuilder()).crit(), "Lucky Crit");
        assertEquals(4, Feats.lucky(c, crit, false, dice(50), new StringBuilder()).degree(), "Mega Crit");
        assertFalse(Feats.against(s, c, plain, dice(50), new StringBuilder()).hit(), "Lucky Evade");
        Feats.dice = () -> l + 1;
        assertFalse(Feats.proc(c, 1));
        assertTrue(Feats.proc(c, 2));
        assertFalse(Feats.doubleLoot(c));
        c.perks.add(new Character.Feat("Fortune Finder", "", ""));
        assertTrue(Feats.doubleLoot(c), "four times as likely");
        Character streak = sheet("Lucky Streak");
        streak.base[Rules.L] = 4;
        int sl = streak.attr(Rules.L, false);
        Feats.dice = () -> (int) Math.floor(1.5 * sl);
        assertTrue(Feats.proc(streak, 1));
        c.base[Rules.L] = -20;
        Feats.dice = () -> 1;
        assertFalse(Feats.proc(c, 2), "no luck, no proc");
        // a crit on him is a plain hit: the evasion missed, the resistance came
        Character r = sheet();
        r.base[Rules.L] = 5;
        int[] rolls = {100, 1};
        int[] k = {0};
        Feats.dice = () -> rolls[Math.min(k[0]++, 1)];
        Combat.Roll soft = Feats.against(s, r, crit, dice(50), new StringBuilder());
        assertTrue(soft.hit() && !soft.crit());
    }

    @Test
    void deadMansHandAndTheOddOnesOnACritAtHim() {
        Battle.State s = new Battle.State();
        Character c = sheet("Dead Man's Hand");
        Combat.Roll crit = new Combat.Roll(60, 10, 50, true, true, false, 3, 5);
        Combat.Roll again = Feats.against(s, c, crit, dice(61), new StringBuilder());
        assertFalse(again.hit(), "rolled again: a miss");
        assertTrue(Feats.against(s, c, crit, dice(61), new StringBuilder()).crit(), "once a battle");
        Battle.State k = new Battle.State();
        Feats.against(k, c, new Combat.Roll(60, 30, 30, true, false, false, 0, 5), dice(1), new StringBuilder());
        assertFalse(Feats.cheats(k, c, 3, false, dice(99)), "no killing blow");
        assertTrue(Feats.cheats(k, c, 500, false, dice(61)));
        assertFalse(Feats.cheats(k, c, 500, false, dice(61)), "once");
        Battle.State f = new Battle.State();
        Feats.dice = () -> 35;
        Combat.Roll goat = Feats.against(f, sheet("Fainting Goat"), crit, dice(50), new StringBuilder());
        assertTrue(goat.hit() && !goat.crit() && f.faints);
        Feats.dice = () -> 25;
        assertFalse(Feats.against(f, sheet("Circus Freak"), crit, dice(50), new StringBuilder()).crit());
        Feats.dice = () -> 26;
        assertTrue(Feats.against(f, sheet("Circus Freak"), crit, dice(50), new StringBuilder()).crit());
    }

    @Test
    void hurtDrunkAtHomeOrUnderARoof() {
        Character c = sheet("Nerd Rage!", "Die Hard");
        int dt = c.dt(), str = c.attr(Rules.S, false);
        double dr = c.dr();
        Feats.state(c, false, false);
        assertEquals(dt, c.dt());
        c.hp = 1;
        Feats.state(c, false, false);
        Feats.state(c, false, false);
        assertEquals(dt + 15, c.dt());
        assertEquals(str + 3, c.attr(Rules.S, false));
        assertEquals(dr + 0.2, c.dr(), 0.021, "his Athletics may move a point with him");
        Character d = sheet("Die Hard");
        double dr0 = d.dr();
        d.hp = (int) (d.hpMax() * 0.45);
        Feats.state(d, false, false);
        assertEquals(dr0 + 0.2, d.dr(), 0.011, "the 213th: from under half his HP");
        c.hp = c.hpMax();
        Feats.state(c, false, false);
        assertEquals(dt, c.dt());
        assertEquals(str, c.attr(Rules.S, true));
        Character w = sheet("Claustrophobia");
        int per = w.attr(Rules.P, false);
        Feats.state(w, true, false);
        assertEquals(per - 1, w.attr(Rules.P, false));
        Feats.state(w, false, false);
        assertEquals(per + 1, w.attr(Rules.P, false));
        assertEquals(per, w.attr(Rules.P, true), "a level-up never reads it");
        Character n = sheet("Disparnumerophobia");
        n.level = 4;
        Feats.state(n, false, false);
        assertEquals(n.attr(Rules.S, true) + 1, n.attr(Rules.S, false));
        n.level = 5;
        Feats.state(n, false, false);
        assertEquals(n.attr(Rules.S, true) - 1, n.attr(Rules.S, false));
        Character m = sheet("Manic Depressive");
        Feats.state(m, false, false);
        int day = m.attr(Rules.C, false);
        assertEquals(1, Math.abs(day - m.attr(Rules.C, true)));
        Feats.state(m, false, false);
        assertEquals(day, m.attr(Rules.C, false), "the same all day");
        Character sq = sheet("Way of the Squeezins");
        int ap = sq.apMax();
        double eco = sq.skill("Economy");
        Feats.state(sq, false, false);
        assertEquals(ap - 1, sq.apMax(), "sober");
        sq.doses.put("Mead", new ArrayList<>(List.of(sq.now())));
        Feats.state(sq, false, false);
        assertEquals(ap + 2, sq.apMax());
        assertTrue(sq.skill("Economy") <= eco - 20);
        Character home = sheet("Home Turf: The base");
        assertTrue(Feats.home(home));
        home.outside = true;
        assertFalse(Feats.home(home));
        double gu = home.skill("Guns");
        int hap = home.apMax();
        Feats.state(home, false, true);
        assertEquals(gu + 10, home.skill("Guns"), 1e-9);
        assertEquals(hap + 2, home.apMax());
        assertTrue(Feats.home(at("Home Turf: Roadside")), "an area, while the party stands there");
        assertFalse(Feats.home(at("Home Turf: Elsewhere")));
        assertEquals(1, sheet("Night Vision").senses());
    }

    private static Character at(String perk) { Character c = sheet(perk); c.outside = true; return c; }

    @Test
    void whatTheSheetsNumbersSay() {
        assertEquals(sheet().armourAc() + 10, sheet("Dodger").armourAc());
        assertEquals(sheet().skillRate() + 5, sheet("Skilled").skillRate());
        assertEquals(sheet().perkRate() + 1, sheet("Skilled").perkRate());
        assertEquals(sheet().skillRate() + 3, sheet("Poindexter").skillRate());
        Character d = sheet("Delayed Gratification");
        assertEquals(sheet().skillRate() - 2, d.skillRate());
        d.level = 11;
        assertEquals(sheet().skillRate() + 4, d.skillRate());
        Character q = sheet("Swift Learner"), r = sheet("Waste Roamer");
        long x = q.xp, y = r.xp;
        q.gainXp(100);
        r.gainXp(100);
        assertEquals(x + 115, q.xp);
        assertEquals(y + 85, r.xp);
        assertEquals(0.5 * sheet().hourly(Rules.Stat.FOOD), sheet("Survivalist").hourly(Rules.Stat.FOOD), 1e-9);
        Character chem = sheet("Pharmacist");
        Data.Chem mentats = Data.CHEMS.get("Mentats");
        assertEquals(2 * sheet().stageEffect(mentats, 0).hoursLeft(), chem.stageEffect(mentats, 0).hoursLeft(), 1e-9);
        Hauls.Book book = new Hauls.Book();
        book.skill = "Guns";
        Character d0 = sheet();
        d0.points[Rules.skillIndex("Guns")] = -d0.skill("Guns");
        assertFalse(Hauls.learnSkill(d0, book).startsWith("!"));
        assertTrue(Hauls.learnSkill(with(d0, "Doomsday Prepper"), book).startsWith("!"));
        assertFalse(Feats.freeMove(sheet("Bonus Move")) != 3 || Feats.freeMove(sheet("Circus Freak")) != 2);
    }

    @Test
    void movementAndTheKillsPayBack() {
        PlayerMock p = player();
        Character c = with(plugin.character(p), "Bonus Move", "Grim Reaper's Sprint", "Serial Killer");
        Battle.State s = fight(p, 2, Arena.Mode.AMBUSH);
        assertEquals(3, s.free, 1e-9);
        int before = Feats.down(s);
        assertEquals("", Feats.after(s, c, before, true));
        assertEquals(1, s.streak);
        s.targets.get(s.dummies.get(0)).dead = true;
        int ap = s.ap;
        assertTrue(Feats.after(s, c, before, true).contains("5 AP"));
        assertEquals(ap + 5, s.ap);
        s.targets.get(s.dummies.get(1)).dead = true;
        assertEquals("", Feats.after(s, c, 1, false), "each once a turn");
        assertEquals(0, s.streak, "a miss ends it");
        plugin.battle.stop(p);
        assertTrue(c.effects.stream().noneMatch(e -> e.slot().equals(Feats.SLOT + "pump")));
    }

    @Test
    void theFuryOfAFallenFriendAndTheFirstTwoTurns() {
        Character c = sheet("Varangian Blood", "Two-Pump Chump");
        Battle.State s = new Battle.State();
        int ap = c.apMax();
        Feats.turn(s, c, 0);
        assertEquals(ap + 2, c.apMax());
        Feats.turn(s, c, 1);
        assertEquals(ap + 2 + 3, c.apMax());
        assertEquals(2, Feats.critTimes(s), 1e-9);
        Feats.turn(s, c, 1);
        assertEquals(ap - 1 + 3, c.apMax());
        Feats.turn(s, c, 1);
        assertEquals(ap - 1 - 4, Math.max(ap - 5, c.apMax()));
        assertEquals(1, Feats.critTimes(s), 1e-9);
        Feats.turn(s, c, 1);
        Feats.turn(s, c, 1);
        assertEquals(ap - 1, c.apMax(), "two turns up, two turns down");
        Feats.fightOver(c);
        assertEquals(ap, c.apMax());
    }

    @Test
    void aCautiousManActsBeforeTheAmbush() {
        PlayerMock p = player(), q = player();
        q.teleport(p.getLocation().add(2, 0, 0));
        with(plugin.character(p), "Cautious Nature");
        Battle.State s = fight(p, 2, Arena.Mode.AMBUSHED);
        assertTrue(s.fight.enemiesFirst);
        List<Battle.TurnBlock> o = plugin.battle.order(s.fight);
        assertEquals(List.of(p.getUniqueId()), o.get(0).who());
        assertFalse(o.get(1).party());
        assertEquals(List.of(q.getUniqueId()), o.get(2).who());
        plugin.battle.stop(p);
        plugin.battle.stop(q);
    }

    @Test
    void aWordThatEndsAFight() {
        PlayerMock p = player();
        Character c = with(plugin.character(p), "Silver Tongue");
        Battle.State s = fight(p, 2, Arena.Mode.AMBUSH);
        s.ap = s.apAtAnchor = 20;
        s.enemyTurn = false;
        int need = Feats.wordNeed(s);
        assertEquals(s.dummies.stream().mapToInt(u -> Feats.nerve(s.targets.get(u))).max().orElseThrow(), need, 15, "the hardest of them to turn (their kits are drawn)");
        c.points[Rules.skillIndex("Rhetorics")] = 0;
        c.points[Rules.skillIndex("Rhetorics")] = need - c.skill("Rhetorics");
        c.traits.add(new Character.Feat("Asshole", "", ""));
        assertTrue(Feats.word(plugin.battle, p).startsWith("!"), "nobody was ever persuaded by him");
        c.traits.clear();
        long xp = c.xp;
        assertTrue(Feats.word(plugin.battle, p).startsWith("They listen"));
        assertEquals(16, s.ap);
        assertTrue(s.fight.over && c.xp > xp, "their kill XP, and the fight is over");
        plugin.battle.stop(p);
    }

    @Test
    void presenceAndTheFriendOfAnimals() {
        Battle.Target t = raider();
        Character c = sheet("Presence");
        c.level = Feats.levelOf(t) + 1;
        assertTrue(Feats.holdsBack(c, t, dice(100)));
        assertFalse(Feats.holdsBack(c, t, dice(1)));
        assertFalse(Feats.holdsBack(c, t, dice(100)), "past it once, past it for the fight");
        Battle.Target u = raider();
        c.level = 1;
        assertFalse(Feats.holdsBack(c, u, dice(100)), "not one of his level");
        Battle.Target wolf = Arena.target(Arena.FOES.get("wolves"), "Wolf", new Random(1));
        assertTrue(Feats.spares(sheet("Animal Friend"), wolf));
        wolf.touched = true;
        assertFalse(Feats.spares(sheet("Animal Friend"), wolf), "provoked");
        assertFalse(Feats.spares(sheet("Animal Friend"), raider()));
    }

    @Test
    void theStrangerComesOnceASession() {
        PlayerMock p = player();
        Character c = with(plugin.character(p), Feats.STRANGER);
        Battle.State s = fight(p, 2, Arena.Mode.AMBUSH);
        int n = s.fight.dummies.size();
        Feats.stranger(plugin.battle, p, s, c);
        assertEquals(n, s.fight.dummies.size(), "he is well");
        c.hp = 1;
        Feats.stranger(plugin.battle, p, s, c);
        assertEquals(n + 1, s.fight.dummies.size());
        Battle.Target t = s.fight.targets.get(s.fight.dummies.get(n));
        assertTrue(t.ally && t.name.equals(Feats.STRANGER));
        Feats.stranger(plugin.battle, p, s, c);
        assertEquals(n + 1, s.fight.dummies.size(), "once a session");
        plugin.battle.stop(p);
    }

    @Test
    void aFieldSurgeonBringsADyingFriendBackOnce() {
        PlayerMock p = player(), q = player();
        q.teleport(p.getLocation().add(1, 0, 0));
        Character c = with(plugin.character(p), "Field Surgeon", "Medic!"), d = plugin.character(q);
        assertEquals((MedDarts.HAND_AP + 1) / 2, Battle.handAp(c));
        assertEquals(MedDarts.HAND_AP, Battle.handAp(d));
        assertEquals(1.5, Meds.hands(d, c), 1e-9);
        assertEquals(1, Meds.hands(c, c), 1e-9);
        assertEquals(1.25, Meds.hands(sheet("Mysophobic"), d), 1e-9);
        Character my = sheet("Mysophobic");
        assertTrue(Meds.inject(my, "Stimpak", new Random(1), my).startsWith("!"));
        Battle.State s = fight(p, 2, Arena.Mode.AMBUSH);
        q.teleport(p.getLocation().add(1, 0, 0));
        s.ap = s.apAtAnchor = 20;
        s.enemyTurn = false;
        Battle.Patient o = plugin.battle.patient(p, s, q.getUniqueId());
        assertEquals("! only one who lies dying", plugin.battle.surgeon(p, s, c, o));
        d.hp = 0;
        d.bleeding = 2;
        assertTrue(plugin.battle.surgeon(p, s, c, o).contains("golden blood"), "the sample man's own trait");
        d.traits.clear();
        String said = plugin.battle.surgeon(p, s, c, o);
        assertFalse(said.startsWith("!"), said);
        assertEquals(1, d.hp);
        assertEquals(0, d.bleeding, 1e-9);
        d.hp = -1;
        assertTrue(plugin.battle.surgeon(p, s, c, o).startsWith("!"), "once each a fight");
        plugin.battle.stop(q);
        plugin.battle.stop(p);
    }

    @Test
    void theRoadIsShorterAndEmptier() {
        List<Character> cs = List.of(sheet(), sheet("Pathfinder"));
        assertEquals(Travel.speedFactor(List.of(sheet(), sheet())) / 0.75, Travel.speedFactor(cs), 1e-9);
        Character s = sheet("Scout");
        assertEquals(1.2 * s.skill("Survival"), Travel.scouting(List.of(s)), 1e-9);
        assertTrue(Feats.scout(List.of(s)).contains("Roadside"));
        assertEquals("", Feats.scout(List.of(sheet())));
        assertTrue(Travel.generic(Travel.map.kinds.get("raiders:pond")));
        assertFalse(Travel.generic(Travel.map.kinds.get("traders")));
        PlayerMock p = player();
        Character c = with(plugin.character(p), "Explorer");
        WorldMap.Encounter e = new WorldMap.Encounter(Travel.map.kinds.get("raiders:pond"), "fight", 3), t = new WorldMap.Encounter(Travel.map.kinds.get("traders"), "trade", 1);
        StringBuilder out = new StringBuilder();
        Travel.meet(List.of(e, t), List.of(c), c, new Random(1), out);
        assertEquals(1, Travel.scene.size());
        assertEquals("trade", Travel.scene.get(0).e.type());
        assertTrue(out.toString().contains("way round"));
    }

    @Test
    void lightFingers() {
        double plain = Chests.need(40, 0, 3, false, false, Chests.Hold.LOOSE);
        assertTrue(Chests.need(40, 0, 0, true, false, Chests.Hold.LOOSE) < plain);
        assertEquals(50, Feats.fingers(sheet("Master Thief")), 1e-9);
        Character thief = sheet("Thief"), none = sheet();
        assertEquals(none.skill("Sneak") + 25, thief.skill("Sneak"), 1e-9, "the 213th");
        assertEquals(none.hpMax() + 15, sheet("Lifegiver").hpMax(), "the 213th: more HP, the same gate");
        assertEquals(75, Data.PERKS.get("Strong Back").alts().get(0).value());
        assertEquals(150, Data.PERKS.get("Second Wind").alts().get(0).value());
        Random r = new Random(7);
        int few = 0, more = 0;
        for (int i = 0; i < 60; i++) { few += Chests.roll("camp", 2, null, new Random(i)).size(); more += Chests.roll("camp", 2, null, new Random(i), 1).size(); }
        assertTrue(more > few + 30, few + " " + more);
        PlayerMock p = player();
        with(plugin.character(p), "Harmless");
        Chests.Watcher w = new Chests.Watcher(world.spawn(p.getLocation(), org.bukkit.entity.Villager.class), "Old Woman", Character.sample("Old Woman"));
        assertEquals(0, plugin.chests.caught(p, w, "a chest", "", null, null, 100, "a test").fine);
        assertTrue(plugin.chests.caught(p, w, "a chest", "", null, null, 100, "a test").fine > 0, "the second time they are angry");
    }

    @Test
    void theTraderAsksLessAndTheFixerFindsIt() {
        PlayerMock p = player();
        Travel.Met m = new Travel.Met(new WorldMap.Encounter(Travel.map.kinds.get("traders"), "trade", 3), true);
        Character c = plugin.character(p);
        Barter.Screen s = plugin.barter.open(p, m);
        String ware = Talks.wares.keySet().stream().filter(x -> !Barter.absolute(x) && plugin.barter.price(s, x) > 40).findFirst().orElseThrow();
        int ask = plugin.barter.price(s, ware);
        c.perks.add(new Character.Feat("Master Trader", "", ""));
        assertEquals(0.75 * ask, plugin.barter.price(s, ware), 2);
        assertTrue(plugin.barter.price(s, ware) >= plugin.barter.worth(s, ware), "never under what they pay for it");
        String want = Items.madeId(Production.DESIGNS.values().stream().filter(d -> d.name.equals("Hunting rifle")).findFirst().orElseThrow());
        assertTrue(Feats.wishes().contains(want));
        c.wanted = want;
        int had = Talks.wares.getOrDefault(want, 0);
        plugin.barter.open(p, m);
        assertEquals(had + 1, Talks.wares.get(want));
        assertEquals("", c.wanted);
    }

    @Test
    void mutateSwapsATraitOnceForGood() {
        Character c = sheet("Mutate!", "Bruiser");
        int str = c.attr(Rules.S, true);
        assertFalse(Feats.swap(c, "Bruiser", "Small Frame").startsWith("!"));
        assertEquals(str - 2, c.attr(Rules.S, true));
        assertTrue(c.has("Small Frame") && !c.has("Bruiser"));
        assertTrue(Feats.swap(c, "Small Frame", "Bruiser").startsWith("!"), "once");
        Feats.use(c, "Fixer");
        assertTrue(c.featUses.containsKey("Mutate!"), "a new session does not give it back");
        assertFalse(Feats.onceASession(c, "Fixer", 1));
    }

    @Test
    void theDarkHidesAGhost() {
        assertTrue(Feats.ghost(sheet("Ghost"), 11, 4, false));
        assertFalse(Feats.ghost(sheet("Ghost"), 9, 4, false));
        assertFalse(Feats.ghost(sheet("Ghost"), 11, 12, false));
        assertFalse(Feats.ghost(sheet("Ghost"), 11, 4, true), "a shot is heard");
        assertTrue(Feats.aware(sheet("Awareness"), raider()).contains("9mm pistol"));
        assertEquals("", Feats.aware(sheet(), raider()));
    }

    @Test
    void aHandLoaderSavesTheCases() {
        Production.Recipe r = Production.RECIPES.get("reload-ammo");
        Production.Ttr metal = r.inputs.stream().filter(i -> i.type.equals("Metal")).findFirst().orElseThrow(), powder = r.inputs.stream().filter(i -> i.type.equals("Chemicals")).findFirst().orElseThrow();
        Production.Worker w = new Production.Worker("a", "A", sheet("Hand Loader")), x = new Production.Worker("b", "B", sheet());
        assertTrue(Production.cases(r, metal, List.of(w)));
        assertFalse(Production.cases(r, powder, List.of(w)));
        assertFalse(Production.cases(r, metal, List.of(x)));
    }

    @Test
    void whatIsTakenApartTeachesAReverseEngineer() {
        PlayerMock p = player();
        Character c = plugin.character(p);
        Research.Card card = Research.CARDS.values().stream().filter(x -> !x.parked && x.target() != null && !x.target().makes.isEmpty() && !Research.done(plugin.production, x)).findFirst().orElseThrow();
        String row = card.target().makes.get(0).type + "|" + card.target().makes.get(0).tier;
        assertEquals("", Feats.reverse(plugin, p, List.of(row)));
        with(c, "Reverse Engineer");
        String said = Feats.reverse(plugin, p, List.of(row));
        assertTrue(said.contains("a find") && said.contains("Reverse Engineer"), said);
    }

    // ------------------------------------------------------------------ the 212th: luck behind every roll
    @Test
    void aLuckyBreakAndALuckyEscape() {
        Character c = sheet();
        int l = c.attr(Rules.L, false);
        assertTrue(l >= 1);
        Feats.dice = () -> l;
        assertTrue(Feats.breaks(c) && Feats.passes(c, 99, 1), "at Luck %");
        Feats.dice = () -> l + 1;
        assertFalse(Feats.breaks(c));
        assertTrue(Feats.passes(c, 30, 30), "a roll that came out needs no luck");
        Feats.dice = () -> 2 * l;
        assertTrue(Feats.escapes(c), "at twice Luck %");
        Feats.dice = () -> 2 * l + 1;
        assertFalse(Feats.escapes(c));
        assertFalse(Feats.breaks(null) || Feats.escapes(null), "nobody's hand, nobody's luck");
        Feats.dice = () -> 1;
        assertTrue(Feats.by(c, () -> Feats.breaks(Feats.hand)));
        assertNull(Feats.hand);
        // a shot: a miss is a hit, a critical failure only a miss, a 100 always misses, and what cannot hit does not
        StringBuilder log = new StringBuilder();
        Combat.Roll miss = new Combat.Roll(60, 80, -20, false, false, false, 0, 5), fumble = new Combat.Roll(60, 90, -30, false, false, true, 3, 5);
        assertTrue(Feats.lucky(c, miss, false, dice(50), log).hit());
        assertTrue(log.toString().contains("LUCKY BREAK"));
        Combat.Roll soft = Feats.lucky(c, fumble, false, dice(50), log);
        assertFalse(soft.hit() || soft.critFail());
        assertFalse(Feats.lucky(c, new Combat.Roll(60, 100, -40, false, false, false, 0, 5), false, dice(50), log).hit());
        assertFalse(Feats.lucky(c, new Combat.Roll(0, 50, -50, false, false, false, 0, 5), false, dice(50), log).hit());
        assertEquals(12, Feats.harm(c, 4, 12, new java.util.Random(1)), "the most it can be");
        Feats.dice = Feats.SILENT;
        for (int i = 0; i < 50; i++) { int h = Feats.harm(c, 4, 12, new java.util.Random(i)); assertTrue(h >= 4 && h <= 12); }
    }

    /** Every class where a character rolls asks his luck; the ones that do not are named here with the reason (the 212th's audit). */
    @Test
    void noRollOfACharacterIsWithoutLuck() throws java.io.IOException {
        java.util.Set<String> world = java.util.Set.of(
                "Arena", "Raiders", "WorldMap", "Tick", "ShelterYear", "Children", "Music", "Motors", "Bees", "Loot", "Zones", "Captives", "Bivouac",   // the enemies', the world's and the look's dice
                "Barter", "Casino",                          // Luck is in the game's own chance
                "Caravans", "Crews", "Diplomacy", "Quests", "Production", "Bodies",   // groups, peoples and what others endure
                "Locks",                                     // what lies in the house; his own checks go through Try
                "Laurels", "Hud", "Diseases", "Venereal", "Poison");   // his achievements' own dice; the hour's, through Character.luck
        List<String> bare = new java.util.ArrayList<>();
        try (var files = java.nio.file.Files.list(java.nio.file.Path.of("src/main/java/cz/lollywood/falloutak"))) {
            for (java.nio.file.Path f : files.toList()) {
                String n = f.getFileName().toString().replace(".java", "");
                if (world.contains(n) || n.equals("Feats") || n.equals("Combat")) continue;
                String s = java.nio.file.Files.readString(f);
                boolean rolls = s.contains("nextInt(100)") || s.contains("d100.getAsInt()") || s.contains("nextDouble() * 100") || s.contains("100 * rnd.nextDouble()");
                if (rolls && !s.contains("Feats.") ) bare.add(n);
                else if (rolls && !java.util.regex.Pattern.compile("Feats\\.(passes|breaks|escapes|proc|lucky|by|harm)\\(").matcher(s).find()) bare.add(n);
            }
        }
        assertEquals(List.of(), bare);
    }
}
