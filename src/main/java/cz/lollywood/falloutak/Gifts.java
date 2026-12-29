package cz.lollywood.falloutak;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Function;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.line;
import static cz.lollywood.falloutak.Menus.say;
import static cz.lollywood.falloutak.Menus.tellGm;

/**
 * WHAT A PURCHASE HANDS OVER BY ITSELF (TODO 52, 66; the rules RULED 12-10 … 12-12, Lore `GM.md` §1): a page of the player's own Actions ("Your purchases") while
 * something waits for him, he picks what is his to pick. By the private cos.json's generic key {@code gift}: {@code {"kind": ..., ...}}
 * <ul>
 * <li><b>things</b>: one of the {@code designs} into his pack or one of the {@code beasts} into the herd, taught all it can hold;</li>
 * <li><b>vehicle</b>: one of the {@code kinds} (each its tier), whole and its tank full, at home (outside only: not before the shelter's door opens);</li>
 * <li><b>implant</b>: one of the {@code tier} drawn at random, and what it needs first at Tier II; a surgeon puts it in;</li>
 * <li><b>implants</b>: {@code count} of his choice of the {@code tier} in his body from the start, what one needs first at Tier II with it, then one of the {@code flaws} ({@link Flaws});</li>
 * <li><b>doses</b>: {@code count} of the {@code item} that raises the dead ({@link Risen});</li>
 * <li><b>genes</b>: a course on him: the first gene of the higher tier of a pack in {@code packs}, then the others;</li>
 * <li><b>rounds</b>: {@code units} of one calibre and load up to the {@code tier};</li>
 * <li><b>people</b>: a {@code share} of all who came down with the players joins his group;</li>
 * <li><b>group</b>: a second group of ten beside his own ({@link ShelterPeople}).</li>
 * </ul>
 * What is given is written into {@link Character#cosGiven} as "entry:gift" (a course's genes "entry:gene:name", the implants "entry:implant:name", their flaw "entry:flaw:name").
 */
final class Gifts {
    private Gifts() {}

    /** The gifts by the option's id. */
    static final Map<String, JsonObject> OF = new LinkedHashMap<>();

    record Choice(String label, String tip, Function<Player, String> give) {}

    private static String kind(JsonObject g) { return g.has("kind") ? g.get("kind").getAsString() : ""; }

    private static int num(JsonObject g, String k, int or) { return g.has(k) ? g.get(k).getAsInt() : or; }

    static String key(String entry) { return entry + ":gift"; }

    /** The grants of his that still have something to hand over. */
    static List<String> waiting(Character c) {
        List<String> l = new ArrayList<>();
        if (c != null && Cos.created(c)) for (String e : c.cosApplied) if (OF.containsKey(Cos.idOf(e)) && !c.cosGiven.contains(key(e))) l.add(e);
        return l;
    }

    static boolean waits(Character c, String kind) { return first(c, kind) != null; }

    private static String first(Character c, String kind) { for (String e : waiting(c)) if (kind(OF.get(Cos.idOf(e))).equals(kind)) return e; return null; }

    /** The first one waiting of a kind that something else hands over (the second group): given now. */
    static void took(Character c, String kind) { String e = first(c, kind); if (e != null) c.cosGiven.add(key(e)); }

    private static String done(Character c, String entry, String what) {
        c.cosGiven.add(key(entry));
        tellGm("CoS: " + c.name + " took " + what);
        return what;
    }

    private static List<String> list(JsonObject g, String k) {
        List<String> l = new ArrayList<>();
        if (g.has(k)) for (JsonElement e : g.getAsJsonArray(k)) l.add(e.getAsString());
        return l;
    }

    private static void pack(Player p, List<ItemStack> l) { for (ItemStack it : l) for (ItemStack rest : p.getInventory().addItem(it).values()) p.getWorld().dropItem(p.getLocation(), rest); }

    /** Vehicles and beasts bigger than a dog wait for the open door. */
    static boolean shut(FalloutakPlugin pl) { return pl.production.prologue; }

    static String roman(int t) { return Rules.roman(t); }

    /** What he may take for this grant now; empty with the reason in {@code why}. */
    static List<Choice> choices(FalloutakPlugin pl, Character c, String entry, StringBuilder why) {
        JsonObject g = OF.get(Cos.idOf(entry));
        List<Choice> l = new ArrayList<>();
        switch (kind(g)) {
            case "things" -> {
                for (String n : list(g, "designs")) {
                    Production.Design d = Loot.named(n);
                    if (d != null) l.add(new Choice(n, "Tier " + roman(d.tier) + ", into your pack", p -> { pack(p, List.of(d.drone != null ? Items.drone(d, 100, d.drone.minutes) : Items.made(d, 1, 100))); return done(c, entry, n); }));
                }
                for (String n : list(g, "beasts")) {
                    Training.Kind k = Training.KINDS.get(n);
                    if (k != null) l.add(new Choice(n.replaceFirst("s$", "") + ", taught", "Tier " + roman(k.tier()) + ", into the herd; it knows " + String.join(", ", k.can().stream().limit(k.most()).map(t -> "to " + t.word).toList()),
                            p -> { Production.Beast b = Training.give(pl.production, pl.base, k, k.can()); pl.production.save(); pl.base.save(); return done(c, entry, b.name + ", " + k.an() + " (Trained animals)"); }));
                }
            }
            case "vehicle" -> {
                if (shut(pl)) { why.append("it stands outside: when the door opens"); break; }
                for (var e : g.getAsJsonObject("kinds").entrySet()) {
                    Production.Kind k = Production.KINDS.get(e.getKey());
                    Production.Drive d = k == null ? null : k.vehicle;
                    if (d == null) continue;
                    l.add(new Choice(k.kind, d.seats + " seats, " + Math.round(d.load) + " kg, " + Math.round(100 * d.tank / Math.max(0.01, d.per100)) + " km on a full tank", p -> {
                        Production.Building b = pl.production.build(k.kind, e.getValue().getAsInt(), k.kind);
                        b.condition = 100;
                        b.fuel = d.tank;
                        pl.production.save();
                        return done(c, entry, k.kind + ", whole, its tank full (Vehicles)");
                    }));
                }
            }
            case "implant" -> l.add(new Choice("Draw it", "one of Tier " + roman(num(g, "tier", 4)) + " at random; a surgeon puts it in", p -> {
                Data.Implant im = draw(num(g, "tier", 4), pl.rnd);
                List<ItemStack> got = new ArrayList<>(List.of(Items.make("implant:" + im.name() + "|" + num(g, "tier", 4), 1)));
                boolean needs = !im.needs().isEmpty() && c.implants().stream().noneMatch(e -> e.name().startsWith(im.needs()));
                if (needs) got.add(Items.make("implant:" + im.needs() + "|2", 1));
                pack(p, got);
                return done(c, entry, im.name() + " · Tier " + roman(num(g, "tier", 4)) + (needs ? " and the " + im.needs() + " · Tier II it needs" : ""));
            }));
            case "doses" -> {
                String n = g.get("item").getAsString();
                l.add(new Choice(num(g, "count", 10) + " × " + n, "into your pack; a body on the field, a dose, an hour", p -> { pack(p, List.of(Risen.doses(n, num(g, "count", 10)))); return done(c, entry, num(g, "count", 10) + " × " + n); }));
            }
            case "implants" -> {
                List<String> in = marked(c, entry, "implant");
                int tier = num(g, "tier", 3), left = num(g, "count", 3) - in.size();
                if (left > 0) {
                    for (Data.Implant im : Data.IMPLANTS.values()) {
                        if (im.at(tier) == null || cannotFit(c, im)) continue;
                        l.add(new Choice(im.name(), im.at(tier).notes() + (needs(c, im) ? " (with the " + im.needs() + " · Tier II it needs)" : ""), p -> {
                            if (needs(c, im)) c.fit(Data.IMPLANTS.get(im.needs()), 2, null);
                            String no = c.fit(im, tier, null);
                            if (no != null) return "! " + no;
                            c.cosGiven.add(entry + ":implant:" + im.name());
                            return im.name() + " · Tier " + roman(tier) + " is in your body." + (left > 1 ? " " + (left - 1) + " more to pick." : " Now its price: one flaw.");
                        }));
                    }
                    break;
                }
                for (JsonElement e : g.getAsJsonArray("flaws")) {
                    JsonObject f = e.getAsJsonObject();
                    String n = f.get("name").getAsString();
                    l.add(new Choice(n, f.get("text").getAsString(), p -> {
                        int[] mods = new int[7];
                        if (f.has("mods")) for (var m : f.getAsJsonObject("mods").entrySet()) mods[Cos.attrIndex(m.getKey())] = m.getValue().getAsInt();
                        Map<String, Double> other = new LinkedHashMap<>();
                        if (f.has("other")) for (var m : f.getAsJsonObject("other").entrySet()) other.put(m.getKey(), m.getValue().getAsDouble());
                        c.effects.add(new Character.Effect(n, "cos", "cos-flaw:" + entry, true, mods, other, 0, null, 100));
                        c.cosGiven.add(entry + ":flaw:" + n);
                        return done(c, entry, String.join(", ", marked(c, entry, "implant")) + "; the flaw: " + n);
                    }));
                }
            }
            case "genes" -> {
                List<String> had = given(c, entry);
                String tier = next(g, had);
                for (Data.Gene x : Data.GENES.values()) {
                    if (had.isEmpty() ? packOf(g, x.tier()) == null : !x.tier().equals(tier)) continue;
                    if (had.contains(x.name()) || Data.WILD.contains(x.name()) || c.therapyBar(x, false) != null) continue;
                    l.add(new Choice(x.name() + " (" + x.tier() + ")", x.slot() + ": " + x.text(), p -> gene(c, entry, g, x)));
                }
            }
            case "rounds" -> {
                for (Production.Design d : Production.DESIGNS.values())
                    if (d.group.equals("Rounds") && d.tier <= num(g, "tier", 3))
                        l.add(new Choice(num(g, "units", 200) + " × " + d.name, d.category + ", Tier " + roman(d.tier), p -> {
                            List<ItemStack> got = new ArrayList<>();
                            for (int n = num(g, "units", 200); n > 0; n -= 64) got.add(Items.made(d, Math.min(64, n), 100));
                            pack(p, got);
                            return done(c, entry, num(g, "units", 200) + " × " + d.name);
                        }));
            }
            case "people" -> {
                Population pop = pl.roster.pop;
                Population.Group mine = c.group == null ? null : pop.group(c.group);
                if (mine == null) { why.append("when you have your group"); break; }
                int n = share(pop, g.has("share") ? g.get("share").getAsDouble() : 0.2);
                l.add(new Choice(n + " people more into " + mine.name, "a share of all who came down with you", p -> {
                    mine.heads += n;
                    Venereal.arrivals.accept(mine, n);
                    Vitamins.arrive(pl.production, pl.base, n);
                    pl.roster.save();
                    return done(c, entry, n + " people more in " + mine.name);
                }));
            }
            case "group" -> why.append(c.group == null || pl.roster.pop.group(c.group) == null ? "when you have your first group" : ShelterPeople.st.on ? "The shelter's page: Create your second group" : "the GM makes it");
            default -> why.append("the GM hands it over");
        }
        return l;
    }

    /** One of the tier's implants: only one a body can wear (its need comes with it). */
    static Data.Implant draw(int tier, Random rnd) {
        List<Data.Implant> l = Data.IMPLANTS.values().stream().filter(x -> x.at(tier) != null).toList();
        return l.get(rnd.nextInt(l.size()));
    }

    /** That share of ten people a group of ours (RULED 12-10: *"of ALL the starting people"*). */
    static int share(Population pop, double share) {
        int groups = 0;
        for (Population.Group x : pop.groups) if (x.faction.isEmpty()) groups++;
        return (int) Math.max(1, Math.round(share * ShelterPeople.TEN * Math.max(1, groups)));
    }

    // ------------------------------------------------------------------ implants in the body
    /** What it needs first and he has not. */
    private static boolean needs(Character c, Data.Implant im) { return !im.needs().isEmpty() && c.implants().stream().noneMatch(e -> e.name().startsWith(im.needs())); }

    /** Its slot is full, counting what it brings along (a brain module and the link it needs are two). */
    private static boolean cannotFit(Character c, Data.Implant im) {
        if (c.tpl().name().equals("Basic Robot") || c.tpl().family().equals("animal")) return true;
        Data.Implant first = needs(c, im) ? Data.IMPLANTS.get(im.needs()) : null;
        int free = 0;
        for (int k = 1; k <= c.slots(im.slot()); k++) if (c.inSlot("implant:" + im.slot() + "#" + k) == null) free++;
        return free < (first != null && first.slot().equals(im.slot()) ? 2 : 1);
    }

    /** The grant is taken back: the implants it put in and their flaw go with it (a course's genes stay, the GM ends them). */
    static void back(Character c, String entry) {
        c.effects.removeIf(x -> ("cos-flaw:" + entry).equals(x.slot()));
        for (String n : marked(c, entry, "implant")) { c.removeImplant(n); c.implantsOff.removeIf(e -> e.name().startsWith(n)); c.implantsStarved.removeIf(e -> e.startsWith(n)); }
    }

    /** What of a grant he has picked already of a sort ("gene", "implant", "flaw"). */
    static List<String> marked(Character c, String entry, String sort) {
        List<String> l = new ArrayList<>();
        String at = entry + ":" + sort + ":";
        for (String s : c.cosGiven) if (s.startsWith(at)) l.add(s.substring(at.length()));
        return l;
    }

    // ------------------------------------------------------------------ a course of genes
    static List<String> given(Character c, String entry) { return marked(c, entry, "gene"); }

    /** The pack whose highest gene is of this tier, or null. */
    private static List<String> packOf(JsonObject g, String tier) {
        for (JsonElement e : g.getAsJsonArray("packs")) {
            List<String> l = new ArrayList<>();
            for (JsonElement x : (JsonArray) e) l.add(x.getAsString());
            if (l.get(0).equals(tier)) return l;
        }
        return null;
    }

    /** The tier of the next gene of the pack he began, "" when it is whole or none is begun. */
    private static String next(JsonObject g, List<String> had) {
        if (had.isEmpty()) return "";
        List<String> pack = packOf(g, Data.gene(had.get(0)).tier());
        return pack == null || had.size() >= pack.size() ? "" : pack.get(had.size());
    }

    private static String gene(Character c, String entry, JsonObject g, Data.Gene x) {
        String r = c.giveTherapy(x, 1000, 1.5, false, false, new Random(0));
        if (r.startsWith("!")) return r;
        c.cosGiven.add(entry + ":gene:" + x.name());
        if (next(g, given(c, entry)).isEmpty()) return done(c, entry, "a course of " + String.join(" and ", given(c, entry)));
        return r + " One more of " + next(g, given(c, entry)) + " to pick.";
    }

    // ------------------------------------------------------------------ the page
    /** The button on his Actions while something waits. */
    static void button(FalloutakPlugin pl, Player p, Character c, List<Ui.Btn> b) {
        int n = waiting(c).size();
        if (n > 0) b.add(btn("Your purchases (" + n + ")", "what you bought and have not taken yet", x -> menu(pl, x)));
    }

    static void menu(FalloutakPlugin pl, Player p) {
        Character c = pl.character(p);
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        for (String e : waiting(c)) {
            Cos.Option o = Cos.OPTIONS.get(Cos.idOf(e));
            String name = o == null ? e : o.name();
            StringBuilder why = new StringBuilder();
            List<Choice> l = choices(pl, c, e, why);
            if (l.isEmpty()) { lines.add(line(name + ": " + (why.isEmpty() ? "nothing of it fits you" : why), NamedTextColor.GRAY)); continue; }
            List<String> has = new ArrayList<>(given(c, e));
            has.addAll(marked(c, e, "implant"));
            lines.add(line(name + (has.isEmpty() ? "" : ": you have " + String.join(", ", has)), NamedTextColor.WHITE));
            b.add(btn(name, l.size() == 1 ? l.get(0).label() + ": " + l.get(0).tip() : "choose from " + l.size(), x -> pick(pl, x, e, name)));
        }
        Menus.menu(p, "Your purchases", lines, b, Menus::actions);
    }

    private static void pick(FalloutakPlugin pl, Player p, String entry, String name) {
        Character c = pl.character(p);
        List<Choice> l = waiting(c).contains(entry) ? choices(pl, c, entry, new StringBuilder()) : List.of();
        if (l.isEmpty()) { menu(pl, p); return; }
        Menus.pick(p, name, "What you take now is yours; it cannot be changed.", l.stream().map(Choice::label).toList(), n -> n,
                n -> l.stream().filter(x -> x.label().equals(n)).map(Choice::tip).findFirst().orElse(""), (x, n) -> {
                    if (waiting(c).contains(entry)) say(x, l.stream().filter(q -> q.label().equals(n)).findFirst().orElseThrow().give().apply(x));
                    if (waiting(c).contains(entry)) pick(pl, x, entry, name); else if (waiting(c).isEmpty()) Menus.actions(x); else menu(pl, x);
                }, x -> menu(pl, x));
    }
}
