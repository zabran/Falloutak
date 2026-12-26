package cz.lollywood.falloutak;

import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * TAKING A MAN ALIVE WITH THE HANDS (TODO 124; Marek 12-16: *"we need rules for non-leathel takedown, I think we have no on melee"*) and
 * THE FLASHBANG (TODO 175; the 114th: *"flashbangs should probably have double effect against anyone with active nightvision"*).
 * <ul>
 *   <li><b>Subdue</b>, a way to strike with the bare hands, a blunt weapon or a stun baton: a quarter of the blow is harm, the whole of it
 *   goes into his stun (Jagged Alliance 2's punches: a quarter off the life, all of it off the breath); when the stun reaches the HP he
 *   has left he is out cold, alive (New Vegas's fatigue: *"works like hit points"*, but knocks out). It never kills outright: a
 *   crit that would, knocks him out. The stun fades by {@value #FADE} at each of his turns.</li>
 *   <li><b>The choke</b>, from behind on one who is not aware of him: a critical action of Unarmed against 5 x (his Strength + Endurance)
 *   + 10: at the need sure, below it a roll; quiet; failed, he is torn free of and on his guard.</li>
 *   <li><b>The flashbang</b>: whoever faces the burst within {@value #REACH} blocks with a clear line to it is blind for his next turn, two
 *   turns through night vision; the bang takes {@value #BANG_AP} AP of the next turn unless the ears are covered, and rings in them
 *   ({@link Character#flashbang}); no blast.</li>
 * </ul>
 * [the numbers mine, EXAMPLE]
 */
final class Subdue {
    private Subdue() {}

    static final String MODE = "Subdue";
    /** JA2's PUNCH_REAL_DAMAGE_PORTION: one part in four of a subduing blow is harm. */
    static final int HARM = 4;
    static final int FADE = 1;
    /** Out cold for ten minutes: past the fight's end, so he is taken alive on the field. */
    static final int OUT_ROUNDS = 100;
    static final int CHOKE_AP = 6;
    static final double CHOKE_REACH = 1.8;
    static final int REACH = 5, BANG_AP = 3;
    static final String FLASHBANG = "Flashbang";

    /** What can subdue: the hands, a blunt weapon, a stun baton; no blade, no point. */
    static boolean blunt(Battle.Weapon w) {
        return w.melee() && w.blunt;
    }

    /** Whom it works on: flesh with a head to strike (no machine, no swarm, no vehicle). */
    static boolean works(Battle.Target t) { return t != null && !t.machine && !t.cloud && t.swarm <= 0 && t.wheels == null; }

    /** The crit's effects of a blow meant to spare him: what would kill knocks him out. */
    static Combat.CritEffects soft(Combat.CritEffects fx) {
        if (!fx.dies() && !fx.heartStops()) return fx;
        return new Combat.CritEffects(fx.bypass(), fx.knockedDown(), true, fx.crippledArm(), fx.crippledLeg(), fx.blinded(), fx.losesTurn(), fx.dropsWeapon(), false);
    }

    /** The harm in a subduing blow of that damage. */
    static int harm(int dmg) { return Math.max(0, dmg) / HARM; }

    /** The blow's stun on him: out cold when it reaches the HP he has left (or the crit knocked him out). Returns the log's words. */
    static String stun(Battle.Target t, int dmg, boolean knockedOut) {
        if (t.dead || t.dying()) return "";
        t.stun += Math.max(0, dmg);
        if (t.stun < t.hp && !knockedOut) return " Stun " + t.stun + " of " + t.hp + ".";
        out(t);
        return knockedOut ? " OUT COLD, alive." : " Stun " + t.stun + " of " + t.hp + ": OUT COLD, alive.";
    }

    static void out(Battle.Target t) {
        t.out = true;
        t.outRounds = OUT_ROUNDS;
        t.down = true;
    }

    /** His turn begins: his head clears a little. */
    static void fades(Battle.Target t) { if (t.stun > 0 && !t.out) t.stun = Math.max(0, t.stun - FADE); }

    // ------------------------------------------------------------------ the choke
    static int chokeNeed(Battle.Target t) { return 5 * (t.a[Rules.S] + t.a[Rules.E]) + 10; }

    /** Behind him: neither before him nor at his side. */
    static boolean behind(LivingEntity le, Location from) {
        Location at = le.getLocation();
        return Math.abs(Rules.octant(Rules.bearing(at.getYaw(), at.getX(), at.getZ(), from.getX(), from.getZ()))) >= 135 - 1e-9;
    }

    /** Those he can choke out now: a man's shape within reach, his back to him, not aware of him. */
    static List<UUID> near(Player p, Battle b, Battle.State s) {
        List<UUID> l = new ArrayList<>();
        if (s == null || s.fight == null) return l;
        for (var en : s.fight.targets.entrySet()) {
            Battle.Target t = en.getValue();
            Entity e = b.pl.getServer().getEntity(en.getKey());
            if (!works(t) || !t.humanoid || !t.inFight() || t.out || t.ally || Battle.neutral(s.fight, t) || !(e instanceof LivingEntity le) || !le.getWorld().equals(p.getWorld())) continue;
            if (le.getLocation().distance(p.getLocation()) > CHOKE_REACH || !behind(le, p.getLocation())) continue;
            if (Battle.unaware(s.fight, t) || b.unseen(s, le, p)) l.add(en.getKey());
        }
        return l;
    }

    static String choke(Player p, Battle b, UUID id) {
        Battle.State s = b.state(p);
        if (s == null || s.fight == null) return "! choking a man out is one of the fight's actions";
        if (s.enemyTurn) return "! their turn: wait";
        if (!near(p, b, s).contains(id)) return "! only from behind, within a step, on one who is not aware of you";
        Battle.Target t = s.fight.targets.get(id);
        Character c = b.pl.character(p);
        int ap = Feats.gentle(c, CHOKE_AP);
        if (!b.pay(p, s, c, ap, "the choke")) return "! not enough AP (" + ap + ")";
        double skill = Battle.weaponSkill(c, "Unarmed"), chance = Rules.criticalChance(skill, chokeNeed(t));
        int roll = Rules.sure(chance) ? 0 : b.d100.getAsInt();
        LivingEntity le = b.pl.getServer().getEntity(id) instanceof LivingEntity x ? x : null;
        String how = "Unarmed " + Math.round(skill) + (Rules.sure(chance) ? " ≥ " : " < ") + chokeNeed(t) + (Rules.sure(chance) ? ", no roll" : ": d100 " + roll + " against " + Math.round(chance));
        String r;
        t.touched = true;
        t.byParty = true;
        t.surprised = false;
        if (Rules.sure(chance) || Feats.passes(c, roll, chance)) {
            out(t);
            t.spared = Feats.is(c, "Snatcher");   // the 214th
            r = p.getName() + " chokes " + t.name + " out from behind (" + how + "): out cold, alive, not a sound.";
        } else r = t.name + " tears free of " + p.getName() + "'s arm (" + how + "): he knows of you now.";
        if (le != null) b.label(le, t);
        b.tell(s.fight, r, net.kyori.adventure.text.format.NamedTextColor.GOLD);
        b.checkOver(p, s, c);
        return r;
    }

    // ------------------------------------------------------------------ the flashbang
    /** How many of his turns the flash blinds: none when he looks away or feels rather than sees, two through night vision. */
    static int blinds(boolean faces, boolean clear, boolean night) { return !faces || !clear ? 0 : night ? 2 : 1; }

    /** It bursts at {@code boom}: everybody of the fight within reach, the thrower's side too. */
    static String burst(Battle b, Battle.State s, Location boom, double wider) {
        double reach = REACH + wider + 0.5;
        Location mid = boom.clone().add(0, 0.5, 0);
        List<String> l = new ArrayList<>();
        for (var en : (s.fight != null ? s.fight.targets : s.targets).entrySet()) {
            Battle.Target t = en.getValue();
            if (t.dead || t.escaped || t.wheels != null || !(b.pl.getServer().getEntity(en.getKey()) instanceof LivingEntity le) || !le.getWorld().equals(boom.getWorld())) continue;
            if (le.getLocation().distance(boom) > reach) continue;
            Location at = le.getLocation();
            boolean faces = Battle.frontal(at.getYaw(), at.getX(), at.getZ(), boom.getX(), boom.getZ()) && !t.tremor && !t.echo && !t.out;
            int n = blinds(faces, clear(mid, le.getEyeLocation()), t.night);
            if (n > 0) {
                if (!t.blind || t.dazzled) { t.dazzled = t.blind = true; t.dazzle = Math.max(t.dazzle, n); }
                t.touched = true;
            }
            if (!t.machine) t.apLoss = Math.max(t.apLoss, BANG_AP);
            l.add(t.name + (n > 0 ? " blind for " + (n == 1 ? "his next turn" : n + " turns (night vision)") : " looked away") + (t.machine ? "" : ", AP −" + BANG_AP));
            b.label(le, t);
        }
        for (Player q : s.fight != null ? b.players(s.fight) : List.<Player>of()) {
            Battle.State qs = b.state(q);
            if (qs == null || !q.getWorld().equals(boom.getWorld()) || q.getLocation().distance(boom) > reach) continue;
            Character qc = b.pl.character(q);
            Location at = q.getLocation();
            int n = blinds(Battle.frontal(at.getYaw(), at.getX(), at.getZ(), boom.getX(), boom.getZ()), clear(mid, q.getEyeLocation()), qc.senses() >= 2);
            if (n > 0 && (!qs.blind || qs.dazzle > 0)) { qs.blind = true; qs.dazzle = Math.max(qs.dazzle, n + (qs.enemyTurn ? 0 : 1)); }   // on his own turn this one does not count
            boolean covered = qc.earProtection() > 0 || qc.deafProof();
            if (!covered) qs.apLoss = Math.max(qs.apLoss, BANG_AP);
            String ears = qc.flashbang(at.distance(boom), b.rnd);
            l.add(q.getName() + (n > 0 ? " blind for " + (n == 1 ? "a turn" : n + " turns (night vision)") : " looked away") + (covered ? ", the ears covered" : ", AP −" + BANG_AP) + (ears.isEmpty() ? "" : " (" + ears + ")"));
        }
        return " A white flash and a bang: " + (l.isEmpty() ? "nobody near enough" : String.join("; ", l)) + ".";
    }

    /** No block between the burst and his eyes. */
    static boolean clear(Location from, Location eyes) {
        org.bukkit.util.Vector d = eyes.toVector().subtract(from.toVector());
        double len = d.length();
        if (len < 0.3) return true;
        return from.getWorld().rayTraceBlocks(from, d.normalize(), len, org.bukkit.FluidCollisionMode.NEVER, true) == null;
    }

    /** The end of his own turn: the dazzle wears off him. */
    static void wearsOff(Battle.State s) { if (s.dazzle > 0 && --s.dazzle == 0) s.blind = false; }
}
