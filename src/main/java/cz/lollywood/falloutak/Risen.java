package cz.lollywood.falloutak;

import com.google.gson.JsonParser;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.line;
import static cz.lollywood.falloutak.Menus.say;

/**
 * THE DEAD THAT WALK FOR HIM (TODO 47, RULED 11-17: an item, its control by skills; 12-12: Medicine, more doses can be cloned; a gift of kind {@code doses}, {@link Gifts}: the
 * item's name is the private cos.json's). A dose raises a person's body on the field in an hour; he holds at most Medicine / {@value #A_HEAD} of them; they come into his fights
 * beside him as his animals do ({@link Battle#deployBeasts}) and every order is a Medicine roll, {@value #MORE} % less for each past the first: failed, that one goes wild and
 * attacks whoever is near. They feel nothing, never flee and never learn. More doses: one of them, a unit of Chemicals III and a week in an Infirmary make {@value #BATCH}
 * (Medicine {@value #NEED}, below it a roll) [the statblock, the AP and the culture's numbers mine].
 */
final class Risen {
    private Risen() {}

    static final int A_HEAD = 20, MORE = 10, ORDER_AP = 1, NEED = 100, BATCH = 3;
    static final double WAKES = 1, WEEK = 168;
    static final String ID = "risen:";
    /** The names a dose goes by (the private option's own; filled as the gifts are read). */
    static final Set<String> DOSES = new HashSet<>();

    /** One of his: who it was, its HP, the world hour it stands up. */
    static final class One {
        String id = "", name = "";
        int hp = 1;
        double wakes;
    }

    /** What stands up: slow, strong, deaf to pain; hands and teeth. */
    static final Arena.Foe FOE = Arena.parseFoe(JsonParser.parseString("{\"key\":\"risen\",\"run_away\":0,\"name\":\"Risen dead\",\"mob\":\"HUSK\",\"ac\":2,\"dt\":1,\"dr\":0.05,\"a\":[7,3,8,1,1,3,5],"
            + "\"skill\":45,\"dmg\":[2,9],\"reach\":1,\"attack_ap\":4,\"attack\":\"hands and teeth\",\"mass_kg\":70}").getAsJsonObject());

    static int most(double medicine) { return (int) (Math.max(0, medicine) / A_HEAD); }

    /** The chance of an order when he holds {@code n} of them. */
    static int chance(double medicine, int n) { return Math.max(5, Math.min(95, (int) Math.round(medicine) - MORE * Math.max(0, n - 1))); }

    static double now(FalloutakPlugin pl) { return pl.roster.pop.worldHours; }

    static boolean isDose(String id) { String[] t = Items.thing(id); return t != null && DOSES.contains(t[3]); }

    static ItemStack doses(String name, int n) { return Items.make(Items.thingId("Medicine", 4, 1, name), n); }

    static int carried(Player p) { int n = 0; for (ItemStack it : p.getInventory().getContents()) if (it != null && isDose(Items.id(it))) n += it.getAmount(); return n; }

    // ------------------------------------------------------------------ on the field
    static boolean fits(Loot.Body x) { return x.person && x.dead && !x.machine; }

    static String raise(FalloutakPlugin pl, Player p, Loot.Body x) {
        Character c = pl.character(p);
        int most = most(c.skill("Medicine"));
        if (!fits(x)) return "! only a dead person's body";
        if (c.risen.size() >= most) return "! you can hold " + most + " (Medicine ÷ " + A_HEAD + ")";
        if (Battle.removeIds(p, Risen::isDose, 1) == 0) return "! no dose";
        One o = new One();
        o.id = ID + java.util.UUID.randomUUID();
        o.name = x.name;
        o.hp = Math.max(1, x.hpMax);
        o.wakes = now(pl) + WAKES;
        c.risen.add(o);
        Loot.bodies.remove(x);
        pl.save(p.getUniqueId());
        Menus.tellGm("risen: " + c.name + " gave a dose to the body of " + x.name + " (" + c.risen.size() + " of " + most + ")");
        return "The needle goes in under the jaw. In an hour " + x.name + " will stand up.";
    }

    // ------------------------------------------------------------------ in a fight
    /** Those who stand come into the fight beside him. */
    static void deploy(Battle b, Player p, Battle.State s, Random rnd) {
        Character c = b.pl.character(p);
        int k = 9;
        for (One o : c.risen) {
            if (now(b.pl) < o.wakes) continue;
            String name = o.name + " (risen)";
            LivingEntity e = Arena.spawn(p.getWorld(), FOE, PlayerDrones.beside(p, k++), name);
            Battle.Target t = Arena.target(FOE, name, rnd);
            t.hp = t.hpMax = o.hp;
            t.ally = true;
            t.paid = true;   // the party's own: no kill XP for it
            t.beastOf = p.getUniqueId();
            t.beastId = o.id;
            t.group = Npcs.group(Npcs.Side.PARTY);
            t.field = s.fight.field;
            s.fight.dummies.add(e.getUniqueId());
            s.fight.targets.put(e.getUniqueId(), t);
            b.label(e, t);
        }
    }

    static boolean is(Battle.Target t) { return t.beastId != null && t.beastId.startsWith(ID); }

    /** An order: his Medicine against how many he holds. Null = it obeys; else it is wild now: what the fight is told. */
    static String order(Character c, Battle.Target t, Random rnd) {
        int ch = chance(c.skill("Medicine"), c.risen.size()), r = 1 + rnd.nextInt(100);
        if (Feats.passes(c, r, ch)) return null;
        lose(c, t.beastId);
        t.ally = false;
        t.beastOf = null;
        t.setOn = null;
        t.heel = false;
        t.group = Npcs.group(Npcs.Side.HOSTILE);
        return t.name + " does not know its master any more (Medicine " + ch + " %, rolled " + r + "): it goes for whoever is near!";
    }

    static void lose(Character c, String id) { c.risen.removeIf(o -> o.id.equals(id)); }

    // ------------------------------------------------------------------ at home
    static boolean clinic(FalloutakPlugin pl) { return pl.production.buildings.stream().anyMatch(b -> b.kind.equals("Infirmary") && b.condition > 0); }

    static String culture(FalloutakPlugin pl, Player p, Random rnd) {
        Character c = pl.character(p);
        if (c.risenReady > 0) return "! one culture at a time";
        if (!clinic(pl)) return "! no working Infirmary";
        if (carried(p) == 0) return "! no dose to grow it from";
        if (pl.base.takeUnits("Chemicals", 3, 0, 1) == 0) return "! no unit of Chemicals III in the store";
        pl.base.save();
        Battle.removeIds(p, Risen::isDose, 1);
        double ch = Rules.criticalChance(c.skill("Medicine"), NEED);
        boolean ok = Rules.sure(ch) || rnd.nextDouble() * 100 < ch || Feats.breaks(c);
        c.risenReady = now(pl) + WEEK;
        c.risenGood = ok;   // he sees it when he opens the dish
        return "The dose is in the dish. In a week you will know.";
    }

    static String open(FalloutakPlugin pl, Player p) {
        Character c = pl.character(p);
        if (c.risenReady <= 0 || now(pl) < c.risenReady) return "! not yet";
        c.risenReady = 0;
        if (!c.risenGood) return "The culture is dead, and the dose with it.";
        ItemStack it = doses(DOSES.iterator().next(), BATCH);
        for (ItemStack rest : p.getInventory().addItem(it).values()) p.getWorld().dropItem(p.getLocation(), rest);
        return BATCH + " doses.";
    }

    // ------------------------------------------------------------------ the pages
    static void bodyButton(FalloutakPlugin pl, Player p, Loot.Body x, List<Ui.Btn> b) {
        if (fits(x) && carried(p) > 0) {
            Character c = pl.character(p);
            b.add(btn("Raise " + x.name, "a dose of yours (" + carried(p) + "): it stands up in an hour and walks for you; you hold " + c.risen.size() + " of " + most(c.skill("Medicine")),
                    q -> { say(q, raise(pl, q, x)); Loot.menu(pl, q); }));
        }
    }

    static void button(FalloutakPlugin pl, Player p, Character c, List<Ui.Btn> b) {
        if (!c.risen.isEmpty() || c.risenReady > 0 || !DOSES.isEmpty() && carried(p) > 0) b.add(btn("Your dead (" + c.risen.size() + ")", "who walks for you, and the culture in the Infirmary", x -> menu(pl, x)));
    }

    static void menu(FalloutakPlugin pl, Player p) {
        Character c = pl.character(p);
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        int n = c.risen.size();
        lines.add(line("You hold " + n + " of " + most(c.skill("Medicine")) + " (Medicine ÷ " + A_HEAD + "); an order now " + chance(c.skill("Medicine"), n) + " %, " + ORDER_AP + " AP; failed, that one goes wild. Doses: " + carried(p) + ".", NamedTextColor.WHITE));
        for (One o : c.risen) {
            lines.add(line(o.name + ": " + o.hp + " HP" + (now(pl) < o.wakes ? ", not up yet" : ""), NamedTextColor.GRAY));
            b.add(btn("Lay " + o.name + " to rest", "for good", x -> { lose(pl.character(x), o.id); pl.save(x.getUniqueId()); say(x, o.name + " lies down."); menu(pl, x); }));
        }
        if (c.risenReady > 0) {
            if (now(pl) >= c.risenReady) b.add(btn("Open the culture", "what grew in a week", x -> { say(x, open(pl, x)); pl.save(x.getUniqueId()); menu(pl, x); }));
            else lines.add(line("A culture grows: " + Txt.f(Math.ceil((c.risenReady - now(pl)) / 24)) + " days.", NamedTextColor.GRAY));
        } else if (!c.outside && carried(p) > 0)
            b.add(btn("Grow more", "a dose and a unit of Chemicals III, a week in the Infirmary: " + BATCH + " doses; Medicine " + NEED + ", yours " + Math.round(c.skill("Medicine")) + " (below it a chance)",
                    x -> { say(x, culture(pl, x, pl.rnd)); pl.save(x.getUniqueId()); menu(pl, x); }));
        Menus.menu(p, "Your dead", lines, b, Menus::actions);
    }
}
