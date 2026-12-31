package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;

/**
 * TODO 64 (RULED 11-29, Marek: *"A hurt or sick animal - medical."*): the trained animals keep their wounds as the robots do, and Medicine, never Biology, closes them. The laws are a man's
 * own: a night heals what his does (a third of its Endurance), a dressing is the same Medicine 20 and one point more a night, a Stimpak its 10-20 HP; a dying one is kept alive as a beaten
 * enemy is ({@link Loot#treatNeed}: 30 to 50 by how badly it is hurt), once, by the best medic who stands on the field when it is won. In the pens the sick of a herd left without care die
 * the fewer the better the base's best medic is, half of them at Medicine {@value #WHOLE} [the half mine, EXAMPLE].
 */
final class Vet {
    private Vet() {}

    static final int DRESS = 20, WHOLE = 100, HOLDS = 1;

    /** The HP it goes into a fight with. */
    static int left(Production.Beast b, int max) { return Math.max(1, max - Math.max(0, b.wounds)); }

    /** What the fight took off it stays. */
    static void after(Production.Beast b, Battle.Target t) { if (b != null && t != null) b.wounds = Math.max(0, t.hpMax - Math.max(1, t.hp)); }

    /** What a night gives back: a third of its Endurance as everybody's, one more under a dressing. */
    static int heals(Production.Beast b) {
        Training.Kind k = Training.kind(b);
        Arena.Foe f = k == null ? null : Arena.statblock(k.foe());
        return Math.max(1, (f == null ? 5 : f.a()[Rules.E]) / 3) + (b.dressed > 0 ? 1 : 0);
    }

    static void night(Production.Beast b, List<String> out) {
        if (b.wounds <= 0) { b.dressed = 0; return; }
        b.wounds = Math.max(0, b.wounds - heals(b));
        if (b.dressed > 0) b.dressed--;
        if (b.wounds == 0 && out != null) out.add(b.name + "'s wounds have healed.");
    }

    static String text(Production.Beast b) { return b.wounds <= 0 ? "" : ", hurt (" + b.wounds + " HP down, " + heals(b) + " a night" + (b.dressed > 0 ? ", dressed" : "") + ")"; }

    /** A medic's dressing: his Medicine of {@value #DRESS}, under it a roll; it takes one of his dressings. */
    static String dress(Player medic, Character me, Production.Beast b) {
        if (b.wounds <= 0) return "! " + b.name + " is not hurt";
        if (b.dressed > 0) return "! its wounds are dressed for today";
        String used = Meds.dressing(medic);
        if (used == null) return "! a dressing needs hemostatic gauze, a bandage, wound powder or a rag dressing";
        Try.Roll roll = Try.at(me, me.skill("Medicine"), DRESS);
        if (!roll.ok()) return "! " + b.name + "'s dressing does not hold and is spoiled" + roll.text("Medicine");
        b.dressed = HOLDS;
        return b.name + "'s wounds dressed (" + used.toLowerCase(java.util.Locale.ROOT) + ")" + roll.text("Medicine") + ": it heals " + heals(b) + " HP tonight.";
    }

    static String stimpak(Player medic, Production.Beast b, java.util.Random r) {
        if (b.wounds <= 0) return "! " + b.name + " is not hurt";
        if (!Meds.takeInjector(medic, "Stimpak")) return "! no Stimpak";
        int was = b.wounds;
        b.wounds = was - (Combat.stimpak(1, 1 + was, (lo, hi) -> lo + r.nextInt(hi - lo + 1)) - 1);
        return "Stimpak into " + b.name + ": +" + (was - b.wounds) + " HP" + (b.wounds == 0 ? ", whole again." : ", " + b.wounds + " still down.");
    }

    /** Dying on a field that is ours: the best medic of those who stand tries once to keep it alive; the news, or null: it is gone. */
    static String kept(FalloutakPlugin pl, Battle.Target t, Collection<Player> there) {
        Production.Beast b = Training.byId(pl.production, t.beastId);
        Player best = null;
        for (Player q : there) {
            Character c = pl.character(q);
            if (c.dead || c.inArrest() || c.unconscious() || c.hp <= 0) continue;
            if (best == null || c.skill("Medicine") > pl.character(best).skill("Medicine")) best = q;
        }
        if (b == null || best == null) return null;
        Character me = pl.character(best);
        int need = need(t);
        Try.Roll roll = Try.at(me, me.skill("Medicine"), need);
        if (!roll.ok()) return null;
        b.wounds = Math.max(0, t.hpMax - 1);
        pl.production.save();
        return best.getName() + " keeps " + b.name + " alive" + roll.text("Medicine") + ": it lives, badly hurt.";
    }

    /** 30 to 50 by how deep under 0 HP it lies, as a beaten enemy's ({@link Loot#treatNeed}). */
    static int need(Battle.Target t) { return 30 + (int) Math.round(20 * Math.max(0, Math.min(1, -t.hp / (double) Math.max(1, t.a[Rules.E])))); }

    /** The best Medicine of the base's people. */
    static double best() {
        double s = 0;
        if (Menus.pl == null || Menus.pl.production == null) return s;
        for (Production.Worker w : Menus.pl.workforce().all()) s = Math.max(s, w.skill("Medicine"));
        return s;
    }

    /** The share of a sickening herd a medic saves: half of it at {@value #WHOLE}. */
    static double saves(double medicine) { return 0.5 * Math.max(0, Math.min(1, medicine / WHOLE)); }

    /** On its page: what a medic can do for it now, if it goes with him or he is at home with it. */
    static void buttons(FalloutakPlugin pl, Player p, Production.Beast a, List<Ui.Btn> b, Consumer<Player> back) {
        String id = p.getUniqueId().toString();
        if (a.wounds <= 0 || !(a.with.equals(id) || a.with.isEmpty() && Training.atHome.test(id))) return;
        Character me = pl.character(p);
        if (a.dressed <= 0) b.add(Menus.btn("Dress its wounds", "your Medicine of " + DRESS + " (" + Try.odds(me.skill("Medicine"), DRESS) + ") and a dressing: it heals 1 HP more tonight", x -> { Menus.say(x, dress(x, me, a)); pl.production.save(); back.accept(x); }));
        int n = Meds.injectors(p).getOrDefault("Stimpak", 0);
        if (n > 0) b.add(Menus.btn("Stimpak (" + n + ")", "10 to 20 of the " + a.wounds + " HP it is down", x -> { Menus.say(x, stimpak(x, a, pl.rnd)); pl.production.save(); back.accept(x); }));
    }
}
