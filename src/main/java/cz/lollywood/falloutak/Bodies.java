package cz.lollywood.falloutak;

import cz.lollywood.falloutak.Rules.Stat;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.say;

/**
 * WHAT A BODY CAN DO BY ITSELF (TODO 51; Lore `GMd-BODIES.md` §2, §6, RULED 11-16 and 11-18): each by a generic key of its gene ({@code genes.json}), as the evolving organs'
 * ({@link Evolution}), so a grown graft works in any body.
 * <ul>
 * <li>{@code discharge}: an electric organ, an unarmed mode at touch: 1d6 Electrical past the Isolation and the shock's roll, 2d6 on a machine, {@value #ZAPS} a day, each an hour of food.</li>
 * <li>{@code blood_food}: 2 = blood only, half a litre a portion, three a day (*"he cannot eat food at all and instead directly uses blood"*); 1 = blood at most half of what he eats
 * (*"mostly eats just normal food"*): an ordinary portion between two of blood. From a blood bag, somebody who gives it, a fresh body, at home the herd ({@link #herdWeek}).
 * Fed within a day the template's own healing counts ({@link Data.Template#healingRateFed}).</li>
 * <li>{@code rooting}: he takes root and rests like a plant (*"it should have the option to enroot, becoming plant-like to regenerate/rest without food"*): a tenth of the food, none in the warm
 * half of the year once his leaves have grown ({@value #LEAF_DAYS} days), the water from the ground; an hour to come out, or torn loose in a fight.</li>
 * <li>{@code bare}: no clothes and no armour fit him.</li>
 * <li>{@code fly}: wings that fly so many blocks a turn, {@value #FLY_TURNS} turns, then one on the ground; {@code awe}: the display that puts to flight; {@code smite}: the light that
 * blinds; {@code healing_touch}: the palms.</li>
 * </ul>
 * [the numbers the notes do not give are mine, EXAMPLE]
 */
final class Bodies {
    private Bodies() {}

    static final String DISCHARGE = "Discharge";
    static final int ZAPS = 3, LEAF_DAYS = 30, FLY_TURNS = 3, FLY_AP = 4, TOUCH_AP = 6, SMITE_AP = 2, SMITE_REACH = 3, AWE_AP = 3, AWE_REACH = 10, AWE_HIT = 10, TEAR_AP = 5;
    static final double BLOOD_L = 0.5, BLOOD_WATER = 0.8, FED_H = 24, ROOT_FOOD = 0.1, OUT_H = 1, FLY_KG = 10, FLY_ARMOUR_KG = 10, TOUCH_BLOOD = 0.1;
    /** A body bleeds out half its blood, 7 % of its live weight, twice its meat; a man's five litres so too [real, rounded]. */
    static final double BODY_BLOOD = 0.07, MAN_BLOOD_L = 2.5;

    // ------------------------------------------------------------------ the electric organ
    static int zapsLeft(Character c) { return c == null || c.other("discharge") <= 0 ? 0 : c.zapDay != Evolution.day(c) ? ZAPS : Math.max(0, ZAPS - c.zaps); }

    static void zapUsed(Character c) {
        if (c.zapDay != Evolution.day(c)) { c.zapDay = Evolution.day(c); c.zaps = 0; }
        c.zaps++;
        anHourOfFood(c);
    }

    static int zap(boolean machine, Random rnd) { return 1 + rnd.nextInt(6) + (machine ? 1 + rnd.nextInt(6) : 0); }

    private static void anHourOfFood(Character c) {
        double max = c.max(Stat.FOOD);
        c.survival.put(Stat.FOOD, Math.max(0, c.survival.getOrDefault(Stat.FOOD, max) - Meals.dayNeed(c, Stat.FOOD) / 24));
    }

    // ------------------------------------------------------------------ blood for food
    static boolean bloodOnly(Character c) { return c.other("blood_food") >= 2; }

    static boolean takesBlood(Character c) { return c.other("blood_food") > 0; }

    /** The healing rate he has while fed: his template's, or its gene's in another body. */
    static int fedHealing(Character c) { return Math.max(0, c.tpl().healingRateFed() + (int) Math.round(c.other("healing_rate_fed"))); }

    static boolean fed(Character c) { return takesBlood(c) && c.timeAbs() - c.bloodAt <= FED_H; }

    /** Why he drinks no blood now, or null. */
    static String noBlood(Character c) {
        if (c.dead || !takesBlood(c)) return "his body makes nothing of blood";
        if (!bloodOnly(c) && c.bloodMeal) return "blood is at most half of what he eats: an ordinary portion first";
        if (c.survival.getOrDefault(Stat.FOOD, c.max(Stat.FOOD)) >= c.max(Stat.FOOD) - 1e-9) return "he is full";
        return null;
    }

    /** Half a litre drunk: a portion of food and its water. */
    static String drink(Character c, String from) {
        String no = noBlood(c);
        if (no != null) return "! " + no;
        double surv = 1 + c.skill("Survival") / 100, food = Meals.PORTION * surv, water = BLOOD_L * BLOOD_WATER * Meals.LITRE * surv;
        Meals.bump(c, Stat.FOOD, food);
        Meals.bump(c, Stat.WATER, water);
        c.bloodAt = c.timeAbs();
        c.bloodMeal = true;
        return "Half a litre of blood (" + from + "): Food +" + Math.round(food) + ", Water +" + Math.round(water) + (fedHealing(c) > 0 ? "; fed: healing +" + fedHealing(c) + " for a day" : "");
    }

    /** Somebody lets him drink: the donor's quarter as for a bag ({@link Meds#transfuse}). */
    static String gives(Character donor, Character to) {
        String no = noBlood(to);
        if (no != null) return "! " + no;
        double max = donor.max(Stat.BLOOD), b = donor.survival.getOrDefault(Stat.BLOOD, max);
        if (b < 0.5 * max) return "! too little blood to give (Blood under half)";
        donor.survival.put(Stat.BLOOD, b - Meds.DONOR * max);
        return drink(to, donor.name + "'s, Blood " + Math.round(b) + " → " + Math.round(b - Meds.DONOR * max));
    }

    /** The half litres a fresh body still holds. */
    static int left(Loot.Body x) {
        if (x.machine) return 0;
        double l = x.person ? MAN_BLOOD_L : BODY_BLOOD * x.meatKg;
        return Math.max(0, (int) Math.floor(l / BLOOD_L + 1e-9) - x.drunk);
    }

    static String from(Character c, Loot.Body x) {
        if (left(x) <= 0) return "! nothing left in it";
        String r = drink(c, x.name);
        if (!r.startsWith("!")) x.drunk++;
        return r;
    }

    /** The half litres a week the base's herd gives without harm: a litre from a big head, a quarter from a goat or a deer (the Maasai bleed their oxen some litres a month [memory]). */
    static double herdWeek(Base base) {
        return 2 * (base.count("Livestock", 3, 2) + base.count("Livestock", 3, 3) + base.count("Livestock", 3, 4)) + 0.5 * base.count("Livestock", 3, 1);
    }

    /** A day of the herd's blood ripens, never more than a week's. */
    static void herdDay(Production pr, Base base) { double w = herdWeek(base); pr.herdBlood = Math.min(w, pr.herdBlood + w / 7); }

    static String fromHerd(Character c, Production pr) {
        if (pr.herdBlood < 1 - 1e-9) return "! the herd has none to give now";
        String r = drink(c, "the herd");
        if (!r.startsWith("!")) pr.herdBlood -= 1;
        return r;
    }

    /** A day at home of one who lives on blood alone: the herd's, as long as there is any. */
    static String homeDay(Character c, Production pr) {
        int n = 0;
        while (pr.herdBlood >= 1 - 1e-9 && !fromHerd(c, pr).startsWith("!")) n++;
        return n > 0 ? "you drank " + Txt.f(n * BLOOD_L) + " l of the herd's blood" : c.stageOf(Stat.FOOD, c.survival.getOrDefault(Stat.FOOD, 0.0), c.max(Stat.FOOD)) != null ? "you are hungry: the herd has no blood to give" : null;
    }

    // ------------------------------------------------------------------ taking root
    static boolean rooted(Character c) { return c.rootedAt >= 0; }

    /** His food against a moving body's while he stands rooted. */
    static double rootFood(Character c) { return c.leafDays >= LEAF_DAYS && Travel.season >= 1 && Travel.season <= 2 ? 0 : ROOT_FOOD; }

    static String root(Character c, boolean fight) {
        if (c.other("rooting") <= 0) return "! no roots of yours";
        if (rooted(c)) return "! you stand rooted already";
        if (fight) return "! ten quiet minutes, not in a fight";
        c.rootedAt = c.timeAbs();
        c.rootsOut = -1;
        c.sleeping = true;
        return "Your roots go down: you rest and heal like a plant, " + (rootFood(c) == 0 ? "the leaves feed you" : "on a tenth of the food") + ", the ground gives the water; an hour to come out";
    }

    static String unroot(Character c) {
        if (!rooted(c)) return "! you stand on no roots";
        if (c.rootsOut < 0) c.rootsOut = c.timeAbs() + OUT_H;
        return "You draw your roots in: free in " + Math.max(1, Math.round(60 * (c.rootsOut - c.timeAbs()))) + " minutes";
    }

    private static void free(Character c) { c.rootedAt = c.rootsOut = -1; c.sleeping = false; }

    /** Torn out in a fight: 1d10. */
    static String tear(Player p, Battle b) {
        Battle.State s = b.state(p);
        Character c = b.pl.character(p);
        if (s == null || !rooted(c)) return "! no roots to tear";
        if (!b.pay(p, s, c, TEAR_AP, "tearing loose")) return "! " + TEAR_AP + " AP";
        int d = 1 + b.rnd.nextInt(10);
        free(c);
        String end = c.drain(d);
        b.anchor(p, s);
        return "You tear your roots out of the ground: " + d + " HP" + end;
    }

    /** One game hour: the leaves grow, the roots let go, a march pulls them out. */
    static void hour(Character c) {
        if (c.other("rooting") <= 0) return;
        c.leafDays = Math.min(LEAF_DAYS, c.leafDays + (c.hasPerk("Canopy") ? 2 : 1) / 24.0);
        if (rooted(c) && (c.walking || c.rootsOut >= 0 && c.timeAbs() >= c.rootsOut - 1e-9)) { free(c); c.news.add("your roots are in: you can walk"); }
    }

    // ------------------------------------------------------------------ nothing fits him
    /** Clothes and armour off a body they do not fit, back into his pack. Returns how many. */
    static int strip(Player p, Character c) {
        if (c.other("bare") <= 0) return 0;
        var inv = p.getInventory();
        ItemStack[] worn = inv.getArmorContents();
        int n = 0;
        for (int i = 0; i < worn.length; i++) {
            if (worn[i] == null || Items.worn(worn[i]) == null) continue;
            ItemStack it = worn[i];
            worn[i] = null;
            n++;
            Loot.give(p, List.of(it));
        }
        if (n > 0) { inv.setArmorContents(worn); say(p, "! no clothes and no armour fit your body"); }
        return n;
    }

    // ------------------------------------------------------------------ the palms
    /** What the touch would do for him, or "! why not". */
    static String touch(Character me, Character t, Random rnd) {
        double max = me.max(Stat.BLOOD), b = me.survival.getOrDefault(Stat.BLOOD, max);
        if (me.other("healing_touch") <= 0) return "! your hands heal nobody";
        if (t.dead || t.inArrest()) return "! his heart stands: the touch does not start it";
        if (t.synthetic()) return "! no flesh to heal";
        if (b < 0.5 * max) return "! too little of your own Blood (under half)";
        if (t.bleeding <= 0 && t.hp >= t.hpMax()) return "! he is whole";
        me.survival.put(Stat.BLOOD, b - TOUCH_BLOOD * max);
        anHourOfFood(me);
        boolean bled = t.bleeding > 0;
        t.bleeding = 0;
        String cost = "; it costs you " + Math.round(TOUCH_BLOOD * max) + " Blood and an hour of food";
        if (t.hp <= 0) { t.hp = 1; return "the dying one is back at 1 HP" + (bled ? ", the bleeding stopped" : "") + cost; }
        int hp0 = t.hp;
        t.hp = Math.min(t.hpMax(), t.hp + 2 + rnd.nextInt(10) + rnd.nextInt(10));
        return (bled ? "the bleeding stops, " : "") + "HP +" + (t.hp - hp0) + cost;
    }

    // ------------------------------------------------------------------ in a fight
    /** Their turn begins: what blinded or frightened them for a while wears off. */
    static void wearsOff(Battle.Target t) {
        if (t.dazzled && t.dazzle-- <= 0) { t.blind = false; t.dazzled = false; }
        if (t.scared && t.scare-- <= 0) { t.flees = false; t.scared = false; }
    }

    static String refused(Battle.State s, int ap) {
        return s == null || s.fight == null ? "! only in a fight" : s.enemyTurn ? "! not your turn" : s.ap < ap ? "! " + ap + " AP (you have " + s.ap + ")" : null;
    }

    /** Over everything to where he looks. */
    static String fly(Player p, Battle b) {
        Battle.State s = b.state(p);
        Character c = b.pl.character(p);
        int reach = (int) Math.round(c.other("fly"));
        if (reach <= 0) return "! no wings that fly";
        String no = refused(s, FLY_AP);
        if (no != null) return no;
        if (s.seat != null) return "! get off first";
        if (s.flewRound == s.fight.round) return "! once a turn";
        int row = s.flewRound == s.fight.round - 1 ? s.flights : 0;
        if (row >= FLY_TURNS) return "! " + FLY_TURNS + " turns in the air: this one on the ground";
        double pack = c.carriedKg - c.wornKg();
        if (pack > FLY_KG || c.wornKg() > FLY_ARMOUR_KG) return "! too heavy: " + Txt.f(FLY_KG) + " kg in the pack and " + Txt.f(FLY_ARMOUR_KG) + " kg worn at most (you have " + Txt.f(Math.round(pack)) + " and " + Txt.f(Math.round(c.wornKg())) + ")";
        Location to = landing(p, reach);
        if (to == null) return "! look at open ground within " + reach + " blocks";
        if (s.fight.field != null && !s.fight.field.contains(to.toVector())) return "! that is over the edge of the map";
        if (!b.pay(p, s, c, FLY_AP, "flying")) return "! " + FLY_AP + " AP";
        int n = (int) Math.round(p.getLocation().distance(to));
        p.teleport(to);
        b.anchor(p, s);
        s.flights = row + 1;
        s.flewRound = s.fight.round;
        b.show(p, s, c, "you fly " + n + " blocks");
        return "You fly " + n + " blocks" + (s.flights >= FLY_TURNS ? "; the next turn the wings must rest" : "");
    }

    /** The ground he looks at within reach, with room to stand, or the last such under his gaze. */
    static Location landing(Player p, int reach) {
        Location eye = p.getEyeLocation();
        Vector d = eye.getDirection().normalize();
        Location best = null;
        for (double k = 1; k <= reach + 0.01; k += 0.5) {
            Location q = eye.clone().add(d.clone().multiply(k));
            Block g = q.getBlock();
            for (int i = 0; i < reach && g.isPassable(); i++) g = g.getRelative(0, -1, 0);
            if (g.isPassable() || !g.getRelative(0, 1, 0).isPassable() || !g.getRelative(0, 2, 0).isPassable()) continue;
            Location to = new Location(p.getWorld(), g.getX() + 0.5, g.getY() + 1, g.getZ() + 0.5, eye.getYaw(), eye.getPitch());
            if (to.distance(p.getLocation()) <= reach + 0.5 && to.distance(p.getLocation()) >= 1.5) best = to;
            if (!q.getBlock().isPassable()) break;
        }
        return best;
    }

    /** Those of them near her: a clear line, within the reach. */
    static List<Map.Entry<LivingEntity, Battle.Target>> near(Player p, Battle b, Battle.State s, double reach) {
        List<Map.Entry<LivingEntity, Battle.Target>> l = new ArrayList<>();
        for (UUID u : s.fight.dummies) {
            Battle.Target t = s.fight.targets.get(u);
            Entity e = b.pl.getServer().getEntity(u);
            if (t == null || t.dead || t.escaped || t.ally || Battle.neutral(s.fight, t) || !(e instanceof LivingEntity le) || !le.getWorld().equals(p.getWorld())) continue;
            if (le.getLocation().distance(p.getLocation()) <= reach + 0.5 && Raiders.sees(le, p, (int) reach + 1)) l.add(Map.entry(le, t));
        }
        return l;
    }

    /** The light: everybody before her who looks her way endures it (d100 against ten times his Endurance) or is blinded for his next turn, a machine for 1d4. */
    static String smite(Player p, Battle b) {
        Battle.State s = b.state(p);
        Character c = b.pl.character(p);
        if (c.other("smite") <= 0) return "! no light of yours";
        String no = refused(s, SMITE_AP);
        if (no != null) return no;
        if (s.smitten) return "! once a fight";
        if (!b.pay(p, s, c, SMITE_AP, "the light")) return "! " + SMITE_AP + " AP";
        s.smitten = true;
        Vector look = p.getLocation().getDirection().setY(0).normalize();
        List<String> out = new ArrayList<>();
        for (var en : near(p, b, s, SMITE_REACH)) {
            LivingEntity e = en.getKey();
            Battle.Target t = en.getValue();
            Vector to = e.getLocation().toVector().subtract(p.getLocation().toVector()).setY(0);
            if (to.lengthSquared() > 0.25 && to.clone().normalize().dot(look) < 0.5) continue;
            if (to.lengthSquared() > 0.25 && e.getLocation().getDirection().setY(0).dot(to) > 0) { out.add(t.name + " looks away"); continue; }
            int roll = b.d100.getAsInt(), need = 10 * t.a[Rules.E];
            if (!t.machine && roll <= need) { out.add(t.name + " endures it (d100 " + roll + " <= " + need + ")"); continue; }
            t.dazzle = t.machine ? 1 + b.rnd.nextInt(4) : 1;
            if (!t.blind) t.dazzled = t.blind = true;
            out.add(t.name + " is BLINDED for " + t.dazzle + (t.dazzle == 1 ? " turn" : " turns"));
        }
        return "A flash of white light: " + (out.isEmpty() ? "nobody stands in it" : String.join(", ", out)) + ".";
    }

    /** The display: every foe who sees her runs for 1d4 turns, but for the machines and those who never run; she stands still, easy to hit, until her next turn. */
    static String awe(Player p, Battle b) {
        Battle.State s = b.state(p);
        Character c = b.pl.character(p);
        if (c.other("awe") <= 0) return "! no such display of yours";
        String no = refused(s, AWE_AP);
        if (no != null) return no;
        if (s.awed) return "! once a fight";
        if (!b.pay(p, s, c, AWE_AP, "the display")) return "! " + AWE_AP + " AP";
        s.awed = true;
        s.aweRound = s.fight.round;
        s.ap = s.apAtAnchor = 0;
        List<String> run = new ArrayList<>(), stay = new ArrayList<>();
        for (var en : near(p, b, s, AWE_REACH)) {
            Battle.Target t = en.getValue();
            if (t.machine || t.runAway <= 0) { stay.add(t.name); continue; }
            if (!t.flees) { t.scare = 1 + b.rnd.nextInt(4); t.scared = t.flees = true; }
            run.add(t.name);
        }
        b.show(p, s, c, "you stand spread and still");
        return "BE NOT AFRAID: " + (run.isEmpty() ? "nobody runs" : String.join(", ", run) + (run.size() == 1 ? " runs" : " run")) + (stay.isEmpty() ? "" : "; " + String.join(", ", stay) + " untouched")
                + ". You stand spread and still until your next turn (+" + AWE_HIT + " to be hit).";
    }

    /** Her own armour class while she stands spread. */
    static int spread(Battle.State s) { return s != null && s.fight != null && s.aweRound >= 0 && s.fight.round <= s.aweRound + 1 && s.ap <= 0 ? -AWE_HIT : 0; }

    /** The fight's page (Q). */
    static void buttons(Player p, Battle.State s, List<Ui.Btn> l) {
        Battle b = Menus.pl.battle;
        Character c = Menus.pl.character(p);
        if (rooted(c)) l.add(btn("Tear your roots loose", TEAR_AP + " AP, 1d10 HP: rooted you cannot take a step", x -> { say(x, tear(x, b)); Menus.fightActions(x); }));
        BeastGifts.buttons(p, s, l);   // TODO 272
        if (c.other("fly") > 0) l.add(btn("Fly", FLY_AP + " AP: over everything to the ground you look at within " + Math.round(c.other("fly")) + " blocks; once a turn, " + FLY_TURNS + " turns, then one on the ground; "
                + Txt.f(FLY_KG) + " kg in the pack, light armour", x -> { say(x, fly(x, b)); Menus.fightActions(x); }));
        if (c.other("smite") > 0 && !s.smitten) l.add(btn("The smite of light", SMITE_AP + " AP, once a fight: those before you within " + SMITE_REACH + " blocks who look your way endure it or are blinded for a turn (a machine 1d4)",
                x -> { say(x, smite(x, b)); Menus.fightActions(x); }));
        if (c.other("awe") > 0 && !s.awed) l.add(btn("Be not afraid", AWE_AP + " AP and the rest of your turn, once a fight: every foe within " + AWE_REACH + " blocks who sees you runs for 1d4 turns; not the machines nor those who never run; you are "
                + AWE_HIT + " % easier to hit until your next turn", x -> { say(x, awe(x, b)); Menus.fightActions(x); }));
        if (c.other("healing_touch") > 0) {
            List<Player> all = new ArrayList<>(List.of(p));
            for (Player q : b.players(s.fight)) if (!q.equals(p) && q.getWorld().equals(p.getWorld()) && q.getLocation().distance(p.getLocation()) <= MedDarts.HAND_REACH) all.add(q);
            for (Player q : all) {
                Character t = Menus.pl.character(q);
                if (t.dead || t.bleeding <= 0 && t.hp >= t.hpMax()) continue;
                l.add(btn("The healing touch: " + (q.equals(p) ? "yourself" : q.getName()), TOUCH_AP + " AP: the bleeding stops and 2d10 HP, a dying one back at 1 HP; a tenth of your Blood and an hour of food",
                        x -> { say(x, touchInFight(x, b, q)); Menus.fightActions(x); }));
            }
        }
    }

    static String touchInFight(Player p, Battle b, Player q) {
        Battle.State s = b.state(p);
        String no = refused(s, TOUCH_AP);
        if (no != null) return no;
        Character me = b.pl.character(p);
        String r = touch(me, b.pl.character(q), b.rnd);
        if (!r.startsWith("!")) b.pay(p, s, me, TOUCH_AP, "the healing touch");
        return r;
    }

    /** His own actions out of a fight. */
    static void actions(Player p, Character c, boolean able, List<Ui.Btn> l, List<String> cannot) {
        FalloutakPlugin pl = Menus.pl;
        boolean fight = pl.battle.inBattle(p);
        if (able && takesBlood(c)) {
            String no = noBlood(c);
            int bags = Meds.count(p, "Blood bag");
            if (no != null) cannot.add("Drink blood: " + no);
            else {
                if (bags > 0) l.add(btn("Drink a blood bag (" + bags + ")", "half a litre: a portion of food and its water", x -> { say(x, Meds.take(x, "Blood bag", 1) == 1 ? drink(c, "a bag") : "! none left"); Menus.actions(x); }));
                if (!c.outside && pl.production.herdBlood >= 1 && !fight) l.add(btn("Drink from the herd", "half a litre, no harm to the beast: " + (int) Math.floor(pl.production.herdBlood + 1e-9) + " left this week", x -> { say(x, fromHerd(c, pl.production)); Menus.actions(x); }));
                if (bags == 0 && pl.production.herdBlood < 1) cannot.add("Drink blood: a blood bag, somebody who gives you his, a fresh body, or a herd at home");
            }
        }
        if (able && c.other("rooting") > 0) {
            if (fight) cannot.add("Take root: not in a fight");
            else if (!rooted(c)) l.add(btn("Take root", "ten minutes: you rest and heal like a plant on " + (rootFood(c) == 0 ? "no food (your leaves are grown, the sun is high)" : "a tenth of the food") + ", water from the ground; leaves "
                    + Math.round(100 * c.leafDays / LEAF_DAYS) + " % grown; an hour to come out", x -> { say(x, root(c, false)); Menus.actions(x); }));
            else l.add(btn(c.rootsOut < 0 ? "Draw your roots in" : "Your roots come out", "an hour, then you can walk", x -> { say(x, unroot(c)); Menus.actions(x); }));
        }
        if (able && !fight && c.other("healing_touch") > 0 && (c.bleeding > 0 || c.hp < c.hpMax()))
            l.add(btn("The healing touch: yourself", "a minute: the bleeding stops, 2d10 HP; a tenth of your Blood and an hour of food", x -> { say(x, touch(c, c, pl.rnd)); Menus.actions(x); }));
    }

    /** On another. */
    static void on(Player p, Menus.Who o, List<Ui.Btn> l) {
        Character me = Menus.pl.character(p), t = o.c();
        if (me == t || t.dead) return;
        boolean fight = Menus.pl.battle.inBattle(p);
        if (!fight && me.other("healing_touch") > 0 && !t.inArrest() && (t.bleeding > 0 || t.hp < t.hpMax()))
            l.add(btn("The healing touch", "a minute: the bleeding stops and 2d10 HP, a dying one back at 1 HP; a tenth of your Blood and an hour of food", x -> { String r = touch(me, t, Menus.pl.rnd); say(x, r); if (!r.startsWith("!")) o.tell(p.getName() + "'s hands: " + r.split(";")[0], NamedTextColor.GREEN); Menus.on(x, o); }));
        if (!fight && takesBlood(t) && noBlood(t) == null)
            l.add(btn("Let him drink your blood", "half a litre: your Blood −" + Math.round(100 * Meds.DONOR) + " %, a portion of food for him", x -> { String r = gives(me, t); say(x, r); if (!r.startsWith("!")) o.tell(r, NamedTextColor.GREEN); Menus.on(x, o); }));
    }
}
