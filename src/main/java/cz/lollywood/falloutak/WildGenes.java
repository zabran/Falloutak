package cz.lollywood.falloutak;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.Set;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.line;
import static cz.lollywood.falloutak.Menus.pick;
import static cz.lollywood.falloutak.Menus.pl;
import static cz.lollywood.falloutak.Menus.say;
import static cz.lollywood.falloutak.Menus.tellGm;

/**
 * THE GENES OF ANIMALS AND PLANTS (TODO 116; Marek 12-13, the 23rd: *"extraction of genes from animals and updating animals should be some separate researches that use both Medical and Biology"*; the 244th: *"it could have a lot more genes,
 * depending and circumstances"*). The law is the people's (Lore `03b` §1): one gene a slot; the genes are the animals' own ({@link Data#WILD}, the 248th: *"It makes very little sense for them to have human genes."*) and the bank's older ones of a beast. `data/wildgenes.json` holds what is known of each kind, its {@link Pool}; ONE animal carries one gene in
 * each slot of it, and where it lived adds to it ({@link #mutations}).
 * <ul>
 * <li><b>{@link #ANIMALS}</b> (the first card): a tissue sample from the field ({@link Loot#sample}) is read at the gene bank, and so are the base's own herds and plants: their genes into the bank. A man's sample goes by the older card, Gene extraction.</li>
 * <li><b>{@link #HERDS}</b> (the second): in the gene pens a whole herd gets a gene of the bank, one a slot, by the course's own check ({@link Character#therapyChance}); what a gene does to a herd is read from its own numbers ({@link Line}).</li>
 * <li><b>You Are What You Eat</b>: once a game he takes a gene of a kind the base has had, and one of its drawbacks comes with it.</li>
 * </ul>
 * Both cards and the course go by *Animal genetics* ({@link Rules#GENETICS}).
 */
final class WildGenes {
    private WildGenes() {}

    static final String ANIMALS = "Genes of animals and plants", HERDS = "Genes for a whole herd", JOB = "change-a-herd-s-genes", HUMAN = "human";
    /** So many heads of a herd are looked at, no more [EXAMPLE]. */
    static final int HEADS = 20;

    /** What is known of a kind: its statblocks, the names in the store that show the base has had it, its genes. */
    record Pool(String key, String name, boolean plant, boolean designed, List<String> foes, List<String> had, List<String> genes) {
        List<Data.Gene> all() { return genes.stream().map(Data.GENES::get).filter(Objects::nonNull).toList(); }
        List<Data.Gene> gifts() { return all().stream().filter(g -> g.load() >= 0).toList(); }
        List<Data.Gene> drawbacks() { return all().stream().filter(g -> g.load() < 0).toList(); }
    }

    static final Map<String, Pool> POOLS = new LinkedHashMap<>();
    static {
        try (var in = new InputStreamReader(Objects.requireNonNull(WildGenes.class.getResourceAsStream("/data/wildgenes.json")), StandardCharsets.UTF_8)) {
            for (JsonElement e : JsonParser.parseReader(in).getAsJsonObject().getAsJsonArray("rows")) {
                JsonObject o = e.getAsJsonObject();
                add(new Pool(o.get("key").getAsString(), o.get("name").getAsString(), o.get("plant").getAsBoolean(), o.get("designed").getAsBoolean(), words(o, "foes"), words(o, "had"), words(o, "genes")));
            }
        } catch (Exception e) {
            throw new IllegalStateException("data/wildgenes.json: " + e.getMessage(), e);
        }
    }

    private static List<String> words(JsonObject o, String key) {
        List<String> l = new ArrayList<>();
        JsonArray a = o.has(key) ? o.getAsJsonArray(key) : new JsonArray();
        a.forEach(x -> l.add(x.getAsString()));
        return List.copyOf(l);
    }

    private static void add(Pool p) { POOLS.put(p.key(), p); }

    /** A hidden quest's own creature (its statblock's {@code genes}). */
    static void own(String foe, String name, JsonObject statblock) { if (statblock.has("genes")) add(new Pool(foe, name, false, true, List.of(foe), List.of(name), words(statblock, "genes"))); }

    static Pool ofFoe(String foe) { for (Pool p : POOLS.values()) if (p.foes().contains(foe)) return p; return null; }

    // ------------------------------------------------------------------ one body's genes
    /** One animal's: a gene in each slot its kind has any in, drawn; an organ each its own. */
    static List<String> draw(Pool p, Random r) {
        Map<String, List<String>> by = new LinkedHashMap<>();
        for (Data.Gene g : p.all()) by.computeIfAbsent(g.key(), k -> new ArrayList<>()).add(g.name());
        List<String> l = new ArrayList<>();
        for (List<String> v : by.values()) l.add(v.get(r.nextInt(v.size())));
        return l;
    }

    /** A man's, as born: one in most slots, the common ones (T1) four times as often as the uncommon (T2); no looks, no organs. */
    static List<String> human(Random r) {
        Map<String, List<Data.Gene>> by = new LinkedHashMap<>();
        for (Data.Gene g : Data.GENES.values()) if (g.tierNo() <= 2 && !Data.WILD.contains(g.name()) && !Set.of("ORGAN", "Look", "Aptitude", Data.NECROSIS).contains(g.slot()) && !g.real().isEmpty()) by.computeIfAbsent(g.key(), k -> new ArrayList<>()).add(g);
        List<String> l = new ArrayList<>();
        for (List<Data.Gene> v : by.values()) {
            int n = v.stream().mapToInt(g -> g.tierNo() == 1 ? 4 : 1).sum(), k = r.nextInt(n);
            for (Data.Gene g : v) { k -= g.tierNo() == 1 ? 4 : 1; if (k < 0) { l.add(g.name()); break; } }
        }
        return l;
    }

    /** What its life added: a mutation for each class of ground over light it lived on (medium 1, heavy 2), one more in a kind that radiation changed. */
    static int mutations(String foe, int ground) { Arena.Mutated m = Arena.MARKS.get(foe); return Math.max(0, ground - 1) + (m != null && m.radiation() ? 1 : 0); }

    /** So many of its genes changed as a man's are (Lore `03b` §3: the grades' steps on the dials, {@link Data#rollMutation}). */
    static List<Data.Recipe> changed(List<String> genes, int n, Random r) {
        List<Data.Recipe> l = new ArrayList<>();
        List<String> left = new ArrayList<>(genes.stream().filter(g -> !Data.GENES.get(g).slot().equals("ORGAN")).toList());
        for (int i = 0; i < n && !left.isEmpty(); i++) {
            Data.Rolled x = Data.rollMutation(Rules.mutationCategory(Rules.mutationScore(1 + r.nextInt(100), 5, 100)), r);
            if (x.bodyChange() != null || x.steps() == null || x.steps().isEmpty()) continue;
            String g = left.remove(r.nextInt(left.size()));
            l.add(new Data.Recipe(g, Data.GENES.get(g).slot(), 1, x.steps(), List.of(), false, false));
        }
        return l;
    }

    // ------------------------------------------------------------------ the samples
    /** The sample's own marks behind its name: whose kind, the class of the ground, the draw. */
    static String mark(String foe, boolean person, int ground, int seed) { return "|" + (person ? HUMAN : foe) + "|" + ground + "|" + seed; }

    static boolean done(String card) { return pl != null && pl.production != null && Research.done(pl.production, card); }

    /** Why this sample cannot be read, or "". */
    static String bar(String id) {
        String[] k = id.split("\\|");
        if (k.length < 5) return "an old sample: nobody wrote down whose it is";
        if (k[2].equals(HUMAN)) return Menus.extraction() ? "" : "the research Gene extraction first";
        return ofFoe(k[2]) == null ? "nothing in it that the bank could use" : done(ANIMALS) ? "" : "the research " + ANIMALS + " first";
    }

    /** What is in it: the genes, and the changed ones. */
    static List<String> bankIt(Base base, String id) {
        String[] k = id.split("\\|");
        Random r = new Random(Integer.parseInt(k[4]));
        List<String> genes = k[2].equals(HUMAN) ? human(r) : draw(ofFoe(k[2]), r);
        List<String> l = new ArrayList<>(base.addToBank(genes));
        l.addAll(base.sample(changed(genes, k[2].equals(HUMAN) ? 0 : mutations(k[2], Integer.parseInt(k[3])), r)));
        if (!k[2].equals(HUMAN)) had(base, k[2]);
        return l;
    }

    static String read(Player p, String id) {
        String no = bar(id);
        if (!no.isEmpty()) return "! " + no;
        if (!Items.take(p, id)) return "! it is gone";
        List<String> n = bankIt(pl.base, id);
        return Items.title(id) + ": " + (n.isEmpty() ? "nothing the bank did not have" : String.join(", ", n) + " into the gene bank");
    }

    /** The heads of a herd are not alike: each its own draw, always the same one; the more heads, the more is found. */
    static List<String> herd(Base base, Pool p, int heads) {
        Set<String> l = new LinkedHashSet<>();
        for (int i = 0; i < Math.min(HEADS, heads); i++) l.addAll(draw(p, new Random(p.key().hashCode() * 31L + i)));
        return base.addToBank(l);
    }

    /** The heads of this kind in the base (its row's: Lore `07c` §1, a row's names are one). */
    static int heads(Base base, Pool p) {
        int n = 0;
        for (String h : p.had()) for (Production.Named x : Production.TYPES.get("Livestock").items) if (x.name.equals(h) && base.unlockedName(h)) n = Math.max(n, base.count("Livestock", x.tier, x.rarity));
        return n;
    }

    /** The base has had it: butchered, caught, eaten, kept or grown (*"based on what base had access to"*). */
    static void had(Base base, String foe) { Pool p = ofFoe(foe); if (p != null && base != null && base.tasted.add(p.key())) base.save(); }

    static boolean had(Base base, Pool p) { return base.tasted.contains(p.key()) || p.had().stream().anyMatch(base::unlockedName); }

    /** The gene bank's own buttons for them. */
    static void buttons(Player p, List<Component> lines, List<Ui.Btn> b, java.util.function.Consumer<Player> back) {
        for (String id : new ArrayList<>(Items.carried(p).keySet())) {
            if (!id.startsWith("body:Tissue sample")) continue;
            String no = bar(id);
            if (no.isEmpty()) b.add(btn("Read: " + Items.title(id), "its genes into the bank; the sample is used up", x -> { say(x, read(x, id)); back.accept(x); }));
            else lines.add(line("· " + Items.title(id) + ": " + no + ".", NamedTextColor.DARK_GRAY));
        }
        if (!done(ANIMALS)) { lines.add(line("· The genes of animals and plants: the research " + ANIMALS + " first.", NamedTextColor.DARK_GRAY)); return; }
        b.add(btn("From our own herds and fields", "each head carries its own: the more of them, the more is found; a plant all it has", x -> {
            List<String> l = new ArrayList<>();
            for (Pool q : POOLS.values()) if (q.plant() ? had(pl.base, q) : heads(pl.base, q) > 0) l.add(q.key());
            pick(x, "Whose genes", l.isEmpty() ? "Nothing in the pens and nothing in the fields." : "Taken from the living, nothing is used up.", l,
                    k -> POOLS.get(k).name() + (POOLS.get(k).plant() ? "" : " (" + heads(pl.base, POOLS.get(k)) + ")"), k -> String.join(", ", POOLS.get(k).genes()), (y, k) -> {
                        Pool q = POOLS.get(k);
                        List<String> n = q.plant() ? pl.base.addToBank(q.genes()) : herd(pl.base, q, heads(pl.base, q));
                        say(y, q.name() + ": " + (n.isEmpty() ? "nothing the bank did not have" : String.join(", ", n) + " into the gene bank"));
                        back.accept(y);
                    }, back);
        }));
    }

    // ------------------------------------------------------------------ a herd's own genes
    /** What its genes do to a herd, each read from its own numbers: the feed (its food, and its load as a man's: a hundredth a point) and the water, the share of the uncared that live on (its proof against disease), the meat (a tenth a
     *  point of Strength), the young; and to one of them taught to fight: HP (two more a point of Endurance), damage, DT, DR %. */
    record Line(double feed, double water, double proof, double meat, double young, int hp, int damage, int dt, double dr) {
        static final Line PLAIN = new Line(1, 1, 0, 1, 1, 0, 0, 0, 0);

        static Line of(List<Data.Gene> genes) {
            double feed = 1, water = 1, proof = 0, meat = 1, young = 1, dr = 0;
            int load = 0, hp = 0, dmg = 0, dt = 0;
            for (Data.Gene g : genes) {
                feed *= g.food(); water *= g.water(); load += g.load(); proof += g.poison(); meat += 0.1 * g.mods()[Rules.S]; young += g.other().getOrDefault("young", 0.0);
                hp += g.hp() + 2 * g.mods()[Rules.E]; dmg += g.mods()[Rules.S]; dt += g.dt(); dr += g.dr();
            }
            return new Line(Math.max(0.2, feed * (1 + 0.01 * load)), water, Math.max(-1, Math.min(0.9, proof)), Math.max(0.3, meat), Math.max(0, young), hp, dmg, dt, dr);
        }

        boolean plain() { return equals(PLAIN); }

        String text() {
            List<String> l = new ArrayList<>();
            part(l, "feed", feed); part(l, "water", water); part(l, "meat", meat); part(l, "young", young);
            if (Math.abs(proof) > 0.004) l.add((proof > 0 ? "" : "−") + Math.round(Math.abs(proof) * 100) + " % " + (proof > 0 ? "fewer die uncared for" : "more die uncared for"));
            if (hp != 0) l.add("HP " + Diplomacy.sign(hp));
            if (damage != 0) l.add("damage " + Diplomacy.sign(damage));
            if (dt != 0) l.add("DT " + Diplomacy.sign(dt));
            if (dr != 0) l.add("DR " + Diplomacy.sign((int) Math.round(100 * dr)) + " %");
            return l.isEmpty() ? "nothing a herd would show" : String.join(", ", l);
        }

        private static void part(List<String> l, String what, double x) { if (Math.abs(x - 1) > 0.004) l.add(what + " " + (x > 1 ? "+" : "−") + Math.round(Math.abs(x - 1) * 100) + " %"); }
    }

    /** The base's production, or null (the tests of a bare base). */
    static Production ours() { return pl == null ? null : pl.production; }

    static String row(int tier, int rarity) { return tier + "|" + rarity; }

    static List<Data.Gene> genes(Production pr, int tier, int rarity) {
        List<String> l = pr == null ? null : pr.herdGenes.get(row(tier, rarity));
        return l == null ? List.of() : l.stream().map(Data::gene).filter(Objects::nonNull).toList();
    }

    static Line herd(Production pr, int tier, int rarity) { List<Data.Gene> g = genes(pr, tier, rarity); return g.isEmpty() ? Line.PLAIN : Line.of(g); }

    /** The herd's names that are open, for people. */
    static String called(Base base, String row) {
        String[] k = row.split("\\|");
        List<String> l = new ArrayList<>();
        for (Production.Named x : Production.TYPES.get("Livestock").items) if (x.tier == Integer.parseInt(k[0]) && x.rarity == Integer.parseInt(k[1]) && base.unlockedName(x.name)) l.add(x.name.toLowerCase(java.util.Locale.ROOT));
        return l.isEmpty() ? "Livestock " + Rules.roman(Integer.parseInt(k[0])) : String.join(", ", l);
    }

    /** A run with nobody and nothing named changes nothing: which herd, which gene. */
    static void form(Player p, String building) {
        List<String> rows = new ArrayList<>();
        for (int t = 2; t <= 4; t++) for (int r = 1; r <= 4; r++) if (pl.base.count("Livestock", t, r) >= 2) rows.add(row(t, r));
        if (rows.isEmpty()) { say(p, "! no herd: a pair at the least"); Works.recipePick(p, building); return; }
        pick(p, "Whose genes to change", "The herd's young are born with it, and all of them in a generation. One gene a slot; another in the same slot replaces it.", rows,
                k -> called(pl.base, k), k -> { List<Data.Gene> g = genes(pl.production, Integer.parseInt(k.split("\\|")[0]), Integer.parseInt(k.split("\\|")[1])); return g.isEmpty() ? "nothing changed in them yet" : String.join(", ", g.stream().map(Data.Gene::name).toList()) + ": " + Line.of(g).text(); },
                (x, k) -> {
                    List<String> l = new ArrayList<>();
                    for (Data.Gene g : pl.base.banked()) if (g.tierNo() <= 3 && !Line.of(List.of(g)).plain()) l.add(g.name());
                    pick(x, "A gene for " + called(pl.base, k), "What of the bank a herd would show, up to Tier III.", l, n -> n + ": " + Line.of(List.of(Data.gene(n))).text(), n -> Forms.geneTip(Data.gene(n)), (y, n) -> {
                        String m = pl.production.start(pl.production.building(building), Production.RECIPES.get(JOB), 1, 1, Works.hands(y));
                        if (!m.startsWith("!")) { Production.Job j = pl.production.building(building).job; j.patient = k; j.gene = n; m += "; " + n + " for " + called(pl.base, k); }
                        say(y, m);
                        pl.production.save();
                        Works.building(y, building);
                    }, z -> form(z, building));
                }, y -> Works.recipePick(y, building));
    }

    /** The run is over: the course's own check by the crew's best (the gene pens as a clinic), then the herd has it; failed, it is wasted, or it lands astray: one of its genes changed for the worse. */
    static String finish(Production pr, Base base, String herd, String gene, double skill, Character by, Random r) {
        Data.Gene g = Data.gene(gene);
        if (g == null || herd.isEmpty()) return "no herd named: nothing changed";
        double ch = Character.therapyChance(skill, 1, g.tierNo(), 0);
        int d = 1 + r.nextInt(100);
        String who = called(base, herd), how = Rules.sure(ch) ? "sure" : Math.round(ch) + " %, rolled " + d;
        if (Rules.sure(ch) || by != null && Feats.passes(by, d, ch) || d <= ch) { put(pr, herd, g); return who + ": born with " + gene + " from now on (" + how + "): " + Line.of(List.of(g)).text(); }
        int f = 1 + r.nextInt(100);
        if (f <= 70) return who + ": FAILED (" + how + "), the course wasted";
        Data.Rolled x = Data.rollMutation("bad", r);
        Data.Recipe c = x.steps() == null || x.steps().isEmpty() ? null : new Data.Recipe(g.name(), g.slot(), 1, x.steps(), List.of(), false, false);
        if (c == null || c.build() == null) return who + ": FAILED (" + how + "), the course wasted";
        base.sample(List.of(c));
        String name = base.genePool.values().stream().filter(q -> q.key().equals(c.key())).map(q -> q.name).findFirst().orElse(c.build().name());
        put(pr, herd, Data.gene(name));
        return who + ": FAILED (" + how + "), it landed astray: they are born with " + name + " (" + Line.of(List.of(Data.gene(name))).text() + ") till another gene takes its place";
    }

    private static void put(Production pr, String herd, Data.Gene g) {
        List<String> l = pr.herdGenes.computeIfAbsent(herd, k -> new ArrayList<>());
        l.removeIf(n -> Data.gene(n) == null || Data.gene(n).key().equals(g.key()));
        l.add(g.name());
    }

    // ------------------------------------------------------------------ You Are What You Eat
    static void meal(Player p, Character c, Achievements.Fx f, Runnable reopen) {
        List<String> l = new ArrayList<>();
        for (Pool q : POOLS.values()) if (had(pl.base, q) && !q.gifts().isEmpty()) l.add(q.key());
        pick(p, "You are what you eat", l.isEmpty() ? "The base has had nothing yet that lives." : "Once a game: a gene of what you have eaten, for good; one of its drawbacks comes with it.", l, k -> POOLS.get(k).name(),
                k -> String.join(", ", POOLS.get(k).genes()), (x, k) -> pick(x, POOLS.get(k).name() + ": what do you take of it?", "One of its drawbacks comes with it: " + String.join(", ", POOLS.get(k).drawbacks().stream().map(Data.Gene::name).toList()) + ".",
                        POOLS.get(k).gifts().stream().map(Data.Gene::name).toList(), n -> n + " (" + Data.gene(n).tier() + ")", n -> Forms.geneTip(Data.gene(n)), (y, n) -> {
                            if (!Laurels.spent(c, f).isEmpty()) { reopen.run(); return; }
                            String r = eat(c, POOLS.get(k), n, pl.rnd);
                            if (!r.startsWith("!")) { Laurels.count(c, f); tellGm(c.name + ": you are what you eat: " + r); pl.save(y.getUniqueId()); }
                            say(y, r);
                            reopen.run();
                        }, y -> meal(y, c, f, reopen)), y -> reopen.run());
    }

    /** The gene and one of its kind's drawbacks in another slot, both for good. */
    static String eat(Character c, Pool p, String gene, Random r) {
        Data.Gene g = Data.gene(gene);
        if (c.synthetic()) return "! a machine is not what it eats";
        if (g == null || !p.genes().contains(gene)) return "! not of a " + p.name();
        List<Data.Gene> bad = p.drawbacks().stream().filter(x -> !x.key().equals(g.key())).toList();
        c.born(g);
        if (bad.isEmpty()) return p.name() + ": " + gene + " for good";
        Data.Gene b = bad.get(r.nextInt(bad.size()));
        c.born(b);
        return p.name() + ": " + gene + " (" + g.text() + ") for good, and with it " + b.name() + " (" + b.text() + ")";
    }

    /** A herd's page among the production's (the genes changed so far). */
    static List<Component> lines(Production pr, Base base) {
        List<Component> l = new ArrayList<>();
        for (Map.Entry<String, List<String>> e : pr.herdGenes.entrySet()) if (!e.getValue().isEmpty()) {
            String[] k = e.getKey().split("\\|");
            l.add(line("Our " + called(base, e.getKey()) + ": " + String.join(", ", e.getValue()) + " (" + herd(pr, Integer.parseInt(k[0]), Integer.parseInt(k[1])).text() + ").", NamedTextColor.GRAY));
        }
        return l;
    }
}
