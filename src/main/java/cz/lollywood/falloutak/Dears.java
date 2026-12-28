package cz.lollywood.falloutak;

import com.google.gson.Gson;
import com.google.gson.JsonParser;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.Supplier;

import static cz.lollywood.falloutak.Diplomacy.US;
import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.line;
import static cz.lollywood.falloutak.Menus.say;
import static cz.lollywood.falloutak.Menus.tellGm;

/**
 * THOSE HE KNOWS (257, the 237th: *"it should be per person. Seduction is quite personal"*; the form told him and taken, the 238th: *"this sounds much better"*). Whoever speaks to him or trades
 * with him is somebody: a grown person with a name, a trade, a town, something they like, and what they think of HIM.
 * <ul>
 * <li><b>courted</b> one meeting a week: Rhetorics, {@value Hearts#LOOKS} for each point of Charisma over 5, a gift, music, against 50, 65 once they like him and 80 once they are fond of him, less a
 * quarter of what their people think of us; under it a roll. It works: +{@value #GAIN}; it fails: −{@value #LOSS};</li>
 * <li>an acquaintance → <b>likes him</b> ({@value #LIKES}: tells how it is among their own, brings him to whoever leads their trade) → <b>fond of him</b> ({@value #FOND}: does for him what their
 * work lets them, {@link #ask}) → <b>in love</b> ({@value #LOVES}: stays among their own as his eyes, the agent a scheme needs, or comes to live with us);</li>
 * <li>each thing asked costs {@value #ASKED} and may come out (5 %, twice that where all know each other): then their own people hold them, and it is known whose doing it was; bought free, or not;</li>
 * <li>unseen for {@value #MONTH} days they forget, {@value #FADE} a week; left, they hate him; another of the same town takes it ill.</li>
 * </ul>
 * What a whole people thinks of him no longer moves by it. Children are courted by nobody ({@link #CHILDREN}).
 * [the numbers mine, EXAMPLE; people say they love each other after three to four and a half months of meeting (a survey, 88 and 134 days), here six good evenings]
 */
final class Dears {
    private Dears() {}

    static final int LIKES = 20, FOND = 50, LOVES = 80, GAIN = 15, LOSS = 5, WEEK = 7, MONTH = 30, FADE = 5, ASKED = 5, JEALOUS = 15, LEFT = -50, SPREAD = 20,
            GIFT = 10, TASTE = 20, AWAY = 30, SPEAKS = 10, TURNS = 20, TURN_DAYS = 90, CAUGHT = -10, FREED = 20, FIND = 5, A_POINT = 4, GROWN = 20;
    static final double FOUND = 0.05, HEARS = 0.5;
    /** Peoples of children alone: nobody there is courted. */
    static final Set<String> CHILDREN = Set.of("community:template-kids");
    static final Set<String> ON_THE_ROAD = Set.of("fighters", "traders", "scavengers", "hunters", "gatherers", "people");

    /** One he knows. {@code town} "" = met on the road; {@code head}: leads that trade among their own; {@code inside}: his eyes there; {@code held}: found out; {@code home}: lives with us. */
    static final class Dear {
        String name = "", f = "", job = "", town = "", taste = "";
        boolean woman, head, inside, held, home, away;
        int age = 30, liking, met, seen, faded, favours, courted = Integer.MIN_VALUE, asked = Integer.MIN_VALUE;

        String he() { return woman ? "she" : "he"; }
        String him() { return woman ? "her" : "him"; }
        String his() { return woman ? "her" : "his"; }
        String He() { return woman ? "She" : "He"; }
        String His() { return woman ? "Her" : "His"; }
    }

    /** What they like to be brought: the words, and the things that are it. */
    static final Map<String, Set<String>> TASTES = new TreeMap<>(Map.of(
            "a good drink", Set.of("Alcohol", "Mead", "Absinthe", "Herbal bitters", "Beer"),
            "real coffee and tea", Set.of("Coffee", "Tea", "Ersatz coffee", "Caffeine"),
            "something sweet", Set.of("Honey", "Preserves", "Kofola"),
            "a smoke", Set.of("Nicotine", "Cannabis"),
            "soap", Set.of("Soap"),
            "good cloth", Set.of("Woven cloth", "Tanned leather"),
            "pre-war tins", Set.of("Pre-war tins", "Tinned food", "Home-canned meat"),
            "meat", Set.of("Smoked meat", "Jerky", "Salted meat", "Clean meat")));

    /** What each trade can put into his hands: the rows' things and how many. */
    static final Map<String, Map<String, Integer>> GOODS = Map.of(
            "healers", Map.of("Antiseptic", 2, "Sulfa", 1, "Penicillin", 1, "Saline", 1, "Splint", 1, "Bandage", 4, "Paracetamol", 2),
            "farmers", Map.of("Potatoes", 8, "Clean eggs", 6, "Cheese and butter", 3, "Sauerkraut", 4, "Honey", 1, "Milled flour", 4),
            "hunters", Map.of("Smoked meat", 3, "Jerky", 4, "Clean meat", 4, "Tanned leather", 2),
            "gatherers", Map.of("Honey", 1, "Mushrooms", 4, "Herbs", 6, "Dried roots", 4),
            "crafters", Map.of("Hand tools", 1, "Armour repair kit", 1, "Copper", 2, "Recast metal", 4, "Mechanical parts", 3),
            "builders", Map.of("Planks", 6, "Hand tools", 1, "Scrap metal", 6, "Quicklime", 3),
            "scavengers", Map.of("Appliances", 2, "Car battery", 1, "Gas filter", 1, "Copper", 2, "Scrap metal", 5));

    /** The characters whose eyes inside count: everybody's on line (the plugin sets it). */
    static Supplier<Collection<Character>> all = List::of;

    // ------------------------------------------------------------------ names
    /** names.json: {@code of} which people's faction keys (by their beginning, the longest wins), {@code names} m, f, s. */
    static final class Names { Map<String, List<String>> of = Map.of(); Map<String, Map<String, List<String>>> names = Map.of(); }

    static final Names NAMES = load();

    private static Names load() {
        try (InputStream in = Dears.class.getResourceAsStream("/data/names.json")) {
            return new Gson().fromJson(JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)), Names.class);
        } catch (Exception e) { throw new IllegalStateException("names.json", e); }
    }

    static String people(String f) {
        String best = "cs";
        int n = -1;
        for (var e : NAMES.of.entrySet()) for (String k : e.getValue()) if (f.startsWith(k) && k.length() > n) { n = k.length(); best = e.getKey(); }
        return best;
    }

    /** A woman's surname by her people's grammar. */
    static String hers(String people, String s) {
        return switch (people) {
            case "cs", "sk" -> s.endsWith("ý") ? s.substring(0, s.length() - 1) + "á" : s.endsWith("í") ? s : (s.endsWith("a") ? s.substring(0, s.length() - 1)
                    : s.endsWith("ek") || s.endsWith("ec") || s.endsWith("ěk") ? soft(s) : s) + "ová";
            case "pl" -> s.endsWith("ski") ? s.substring(0, s.length() - 1) + "a" : s;
            case "ru" -> s + "a";
            default -> s;
        };
    }

    /** Hájek → Hájk-, Němec → Němc-, Vaněk → Vaňk-. */
    private static String soft(String s) { return s.endsWith("něk") ? s.substring(0, s.length() - 3) + "ňk" : s.substring(0, s.length() - 2) + s.charAt(s.length() - 1); }

    static String name(String f, boolean woman, Random r) {
        String q = people(f);
        Map<String, List<String>> n = NAMES.names.get(q);
        String first = pick(n.get(woman ? "f" : "m"), r), last = pick(n.get("s"), r);
        if (woman) last = hers(q, last);
        return q.equals("hu") ? last + " " + first : first + " " + last;
    }

    private static String pick(List<String> l, Random r) { return l.get(r.nextInt(l.size())); }

    // ------------------------------------------------------------------ whom he knows
    /** All he knows, as they stand today: who has not seen him for a month forgets him a little each week. */
    static List<Dear> of(Character c) {
        if (c == null) return List.of();
        old(c);
        int day = Diplomacy.day();
        for (Dear d : c.dears) {
            if (d.home || d.held || d.liking <= 0) continue;
            int from = Math.max(d.seen + MONTH, d.faded), weeks = (day - from) / WEEK;
            if (weeks <= 0) continue;
            d.liking = Math.max(0, d.liking - FADE * weeks);
            d.faded = from + WEEK * weeks;
            if (d.liking < LOVES) d.inside = false;
        }
        return c.dears;
    }

    /** 0.346.0's charm was a whole people's: whoever it was among them becomes somebody. */
    private static void old(Character c) {
        if (c.charms.isEmpty() && c.charmDay.isEmpty()) return;
        for (var e : c.charms.entrySet()) if (e.getValue() > 0 && !CHILDREN.contains(e.getKey())) {
            Dear d = make(c, e.getKey(), "", job(e.getKey()), false, new Random(e.getKey().hashCode()));
            d.liking = Math.min(LOVES, 4 * e.getValue());
            if (e.getKey().equals(c.loveOf) && !c.love.isEmpty() && c.dears.stream().noneMatch(x -> loves(c, x))) { if (c.love.startsWith("one of ")) c.love = d.name; else d.name = c.love; }
        }
        c.charms.clear();
        c.charmDay.clear();
    }

    static Dear make(Character c, String f, String town, String job, boolean head, Random r) {
        Dear d = new Dear();
        d.f = f; d.town = town == null ? "" : town; d.job = job; d.head = head;
        d.woman = r.nextBoolean();
        d.age = (head ? 32 : GROWN + 2) + r.nextInt(30);
        do d.name = name(f, d.woman, r); while (c.dears.stream().anyMatch(x -> x.name.equals(d.name)));
        d.taste = pick(new ArrayList<>(TASTES.keySet()), r);
        d.liking = (int) Math.round(Society.clamp((Diplomacy.st.systems.containsKey(f) ? Abroad.standing(f, job, US) : Reputation.of(f)) / 2 + SPREAD * (2 * r.nextDouble() - 1), -LIKES, LIKES - 1));
        d.met = d.seen = d.faded = Diplomacy.day();
        c.dears.add(d);
        return d;
    }

    /** The work of whoever speaks for a party of theirs on the road. */
    static String job(String f) { String j = Standing.job(f); return j.isEmpty() ? "people" : j; }

    /** What works among them: those one may ask after in their town. */
    static List<String> jobs(String f) {
        Diplomacy.FactionSystem s = Diplomacy.st.systems.get(f);
        List<String> l = new ArrayList<>(List.of("traders"));
        if (s == null) l.addAll(List.of("farmers", "crafters", "fighters"));
        else for (String j : s.jobs.keySet()) if (!j.equals("dependants") && !j.equals("leaders") && !Diplomacy.held(j) && !l.contains(j)) l.add(j);
        return l;
    }

    static String trade(String job) {
        return switch (job) {
            case "fighters" -> "a guard"; case "traders" -> "a trader"; case "healers" -> "a healer"; case "farmers" -> "a farmer"; case "hunters" -> "a hunter"; case "gatherers" -> "a gatherer";
            case "crafters" -> "a craftsman"; case "builders" -> "a builder"; case "scavengers" -> "a scavenger"; case "researchers" -> "a researcher"; case "teachers" -> "a teacher";
            case "unskilled" -> "a hand"; default -> "one of them";
        };
    }

    /** Their people's name without what a map says of them in brackets or after a colon. */
    static String folk(String f) {
        String n = Diplomacy.name(f).replaceAll(" \\([^)]*\\)", "").replaceAll(":.*", "").replaceAll("'s (occupation patrol|patrol|army|garrison)$", "").strip();
        return n.equals("raiders") ? "the raiders" : n;
    }

    static String who(Dear d) {
        return d.name + ", " + (d.f.equals("traders") && !d.head ? "a travelling trader" : (d.head ? "who leads the " + d.job : trade(d.job)) + " of " + folk(d.f))
                + (d.town.isEmpty() ? ", met on the road" : folk(d.f).contains(d.town) ? "" : ", " + d.town);
    }

    static String stage(Dear d) {
        return d.home ? "lives with you" : d.held ? "held by " + d.his() + " own people" : d.liking >= LOVES ? "in love with you" : d.liking >= FOND ? "fond of you" : d.liking >= LIKES ? "likes you"
                : d.liking <= -LIKES ? "cannot stand you" : "an acquaintance";
    }

    /** Whom he knows where he stands: in a town those who live there, on the road those of that people whose work takes them out. */
    static List<Dear> here(Character c, String f, String town) {
        List<Dear> l = new ArrayList<>();
        for (Dear d : of(c)) if (!d.home && (town.isEmpty() ? d.f.equals(f) && (d.town.isEmpty() || ON_THE_ROAD.contains(d.job) && !d.held) : d.town.equals(town))) l.add(d);
        return l;
    }

    // ------------------------------------------------------------------ an evening together
    static boolean loves(Character c, Dear d) { return !c.widowed && c.loveOf.equals(d.f) && c.love.equals(d.name); }

    static String key(Dear d) { return "dear:" + d.name; }

    static int word(Character c, Dear d) {
        return (int) Math.round(c.skill("Rhetorics")) + Hearts.LOOKS * (c.attr(Rules.C, false) - 5) + Music.with(c, d.f) + Bribe.held(c, key(d))
                + (!Laurels.has(c, "true-happy-end") || c.widowed || c.love.isEmpty() ? 0 : loves(c, d) ? Hearts.LOVE : -Hearts.LOVE);
    }

    static double need(Dear d) { return Society.clamp((d.liking >= FOND ? 80 : d.liking >= LIKES ? 65 : 50) - Reputation.of(d.f) / 4.0, 10, 150); }

    /** Why not this evening; "" when it may be. */
    static String not(Dear d) {
        if (d.held) return d.name + " is held by " + d.his() + " own people";
        if (Reputation.bandOf(d.f) == Reputation.Band.ENEMY) return "they shoot at you on sight";
        int day = Diplomacy.day();
        return d.courted != Integer.MIN_VALUE && day < d.courted + WEEK ? "you had an evening together: the next in " + days(d.courted + WEEK - day) : "";
    }

    private static String days(int n) { return n + (n == 1 ? " day" : " days"); }

    static List<String> court(Character c, Dear d, Random rnd) {
        String no = not(d);
        if (!no.isEmpty()) return List.of("! " + no);
        List<String> out = new ArrayList<>();
        int day = Diplomacy.day(), said = Capers.forced(c, 0), was = d.liking;
        String before = stage(d);
        double ch = Rules.criticalChance(word(c, d), need(d));
        Bribe.spend(c, key(d));
        d.courted = d.seen = d.faded = day;
        boolean ok = said > 0 ? said <= ch : Rules.sure(ch) || rnd.nextDouble() * 100 < ch;
        if (!ok) ok = Feats.breaks(c);   // the 212th: no roll of his is without his Luck
        d.liking = Math.max(-100, Math.min(100, was + (ok ? GAIN : -LOSS)));
        out.add((ok ? "A good evening with " + d.name + ": " : "! An evening that " + d.name + " would rather forget: ") + Diplomacy.sign(was) + " → " + Diplomacy.sign(d.liking) + (stage(d).equals(before) ? "." : ": " + stage(d) + "."));
        if (ok && Laurels.has(c, "true-happy-end") && c.love.isEmpty()) {
            c.love = d.name;
            c.loveOf = d.f;
            out.add("And this one is different: " + d.name + " is your first love (your Achievements: +" + Hearts.LOVE + " with " + d.him() + ", −" + Hearts.LOVE + " with anybody else).");
        }
        if (ok) for (Dear o : c.dears) if (o != d && !o.home && !o.held && o.liking >= FOND && o.f.equals(d.f) && o.town.equals(d.town) && rnd.nextDouble() < HEARS && !Feats.escapes(c)) {
            o.liking -= JEALOUS;
            if (o.liking < LOVES) o.inside = false;
            out.add("! " + o.name + " has heard of it: " + Diplomacy.sign(o.liking) + ".");
        }
        return out;
    }

    /** He goes: they hate him; whoever did things for him tells their people. */
    static List<String> leave(Character c, Dear d) {
        List<String> out = new ArrayList<>(List.of("You have left " + d.name + ". " + d.He() + " will not forget it."));
        if (d.liking >= FOND && d.favours > 0) out.add(Reputation.change(d.f, -ASKED, d.name + " told them what " + c.name + " asked of " + d.him(), c.name));
        d.liking = LEFT;
        d.inside = d.away = false;
        return out;
    }

    // ------------------------------------------------------------------ what they do for him
    /** What a trader of theirs who likes him is worth in that market (or in their party on the road), as reputation. */
    static int market(Character c, String f, String town) {
        Dear d = trader(c, f, town);
        return d == null ? 0 : d.liking / A_POINT;
    }

    static Dear trader(Character c, String f, String town) {
        if (Reputation.of(f) <= Reputation.ENEMY) return null;
        Dear best = null;
        for (Dear d : here(c, f, town == null ? "" : town)) if (d.job.equals("traders") && !d.held && d.liking >= LIKES && (best == null || d.liking > best.liking)) best = d;
        return best;
    }

    /** Is it known in a day what one does there: 5 %, twice that where all know each other, three times for turning a group. */
    static double risk(Dear d, String what) {
        double h = Diplomacy.heads(d.f);
        return FOUND * (!Double.isNaN(h) && h > 0 && h <= Disguise.SMALL ? 2 : 1) * (what.equals("turn") ? 3 : 1);
    }

    /** What may be asked of one fond of him: {key, the button, what it does}. */
    static List<String[]> favours(Dear d) {
        List<String[]> l = new ArrayList<>();
        if (d.head) {
            l.add(new String[]{"speak", "Speak for us among your " + d.job, "+" + SPEAKS + " of theirs toward us for three months"});
            l.add(new String[]{"turn", "Turn them against your leader", "−" + TURNS + " loyalty for three months; at −30 they plot"});
        } else if (d.job.equals("fighters")) l.add(new String[]{"away", "Look away when I come", "a watcher of theirs needs " + AWAY + " less, once, when you pass as one of them"});
        else if (d.job.equals("researchers") || d.job.equals("teachers")) l.add(new String[]{"find", "Tell me what you work on", "a find of " + FIND + " % on what your base studies"});
        else if (GOODS.containsKey(d.job)) l.add(new String[]{"goods", "Find me something", "what comes through " + d.his() + " hands: " + String.join(", ", new java.util.TreeSet<>(GOODS.get(d.job).keySet())).toLowerCase(java.util.Locale.ROOT)});
        return l;
    }

    /** Why nothing may be asked today; "" when it may. */
    static String cannot(Dear d) {
        if (d.held) return d.name + " is held by " + d.his() + " own people";
        if (d.liking < FOND) return d.He() + " is not fond enough of you (" + Diplomacy.sign(d.liking) + " of +" + FOND + ")";
        int day = Diplomacy.day();
        return d.asked != Integer.MIN_VALUE && day < d.asked + WEEK ? "asked this week: again in " + days(d.asked + WEEK - day) : "";
    }

    /** One thing asked: it costs a little of what they feel, and it may come out. {@code goods} takes what is handed over. */
    static List<String> ask(Character c, Dear d, String what, Random rnd, Consumer<ItemStack> goods, Production pr, Production.Workforce wf) {
        String no = cannot(d);
        if (!no.isEmpty()) return List.of("! " + no);
        List<String> out = new ArrayList<>();
        double now = Abroad.now();
        switch (what) {
            case "speak" -> { Society.add(Abroad.towardLines(d.f, d.job, US), "", d.name + " speaks for us", SPEAKS, TURN_DAYS, now); out.add(d.name + " speaks for you: the " + d.job + " of " + folk(d.f) + " like us " + SPEAKS + " more for three months."); }
            case "turn" -> { Society.add(Abroad.loyaltyLines(d.f, d.job), "", d.name + " turns them", -TURNS, TURN_DAYS, now); out.add("The " + d.job + " of " + folk(d.f) + " stand " + Diplomacy.sign(Abroad.loyalty(d.f, d.job)) + " to their leader now."); }
            case "away" -> { d.away = true; out.add(d.name + " will look the other way, once, when you come as one of them."); }
            case "find" -> {
                Research.Card k = studied(pr);
                if (k == null) return List.of("! your base studies nothing " + d.he() + " could help with");
                out.add(d.name + " shows you notes. " + Research.find(pr, k, FIND, false, wf));
            }
            case "goods" -> {
                List<String> l = new ArrayList<>(new java.util.TreeSet<>(GOODS.getOrDefault(d.job, Map.of()).keySet()));
                if (l.isEmpty()) return List.of("! " + d.he() + " has nothing to give");
                String thing = pick(l, rnd);
                int n = GOODS.get(d.job).get(thing);
                ItemStack it = Chests.draw(thing, 1, n, rnd);
                if (it != null) goods.accept(it);
                out.add(d.name + " brings you " + n + " × " + thing.toLowerCase(java.util.Locale.ROOT) + ".");
            }
            default -> { return List.of("! " + d.he() + " does not know what you mean"); }
        }
        d.asked = d.seen = d.faded = Diplomacy.day();
        d.favours++;
        d.liking -= ASKED;
        if (d.liking < LOVES) d.inside = false;
        if (rnd.nextDouble() < risk(d, what) && !Feats.escapes(c)) out.addAll(caught(c, d, "what " + d.he() + " did for " + c.name));
        return out;
    }

    /** What the base studies the farthest from done by a find. */
    static Research.Card studied(Production pr) {
        Research.Card best = null;
        double least = Double.MAX_VALUE;
        if (pr != null) for (var e : pr.research.entrySet()) {
            Research.Card k = Research.CARDS.get(e.getKey());
            if (k != null && "theory".equals(e.getValue().status) && !Research.done(pr, k) && e.getValue().find < Society.FIND_MAX && e.getValue().find < least) { least = e.getValue().find; best = k; }
        }
        return best;
    }

    /** Found out: their own people hold them, and know whose doing it was. */
    static List<String> caught(Character c, Dear d, String why) {
        d.held = true;
        d.inside = d.away = false;
        return List.of("! It came out, " + why + ": " + d.name + " is held by " + folk(d.f) + ". " + Reputation.change(d.f, CAUGHT, d.name + " found out: " + why, c.name));
    }

    /** What their people take for one held. */
    static int price() { return Joining.price(); }

    static List<String> freed(Dear d) {
        d.held = false;
        d.seen = d.faded = Diplomacy.day();
        d.liking = Math.min(100, d.liking + FREED);
        return List.of(d.name + " is free, and knows who paid: " + Diplomacy.sign(d.liking) + ".");
    }

    // ------------------------------------------------------------------ in love
    /** His eyes among them. */
    static List<Dear> inside(Character c, String f) { List<Dear> l = new ArrayList<>(); for (Dear d : of(c)) if (d.inside && !d.held && !d.home && d.f.equals(f)) l.add(d); return l; }

    /** Anybody of ours with eyes among them ({@link Diplomacy#agentsIn}). */
    static boolean eyes(String f) { for (Character c : all.get()) if (!inside(c, f).isEmpty()) return true; return false; }

    /** A scheme of his against them came out: the one who helped it is held. */
    static List<String> schemeFound(Character c, String f) {
        List<Dear> l = c == null ? List.of() : inside(c, f);
        return l.isEmpty() ? List.of() : caught(c, l.get(0), "the scheme of " + c.name);
    }

    /** A watcher of theirs looks away, once: what his need falls by. */
    static int away(Character c, String f, boolean spend) {
        for (Dear d : of(c)) if (d.away && d.f.equals(f)) { if (spend) d.away = false; return AWAY; }
        return 0;
    }

    /** Why they cannot come to live with us; "" when they can. */
    static String notHome(Dear d) {
        return Joining.law(US, Joining.COMING).equals(Joining.CLOSED) ? "your own law takes nobody in" : !Joining.door.getAsBoolean() ? "your door is shut yet" : "";
    }

    /** They come: a row of their own in the base's people; what their law says of leaving is answered as for anybody. */
    static List<String> home(Population pop, Dear d) {
        String no = notHome(d);
        if (!no.isEmpty()) return List.of("! " + no);
        Population.Person q = new Population.Person();
        q.group = pop.groupOrNew("From " + Diplomacy.name(d.f)).name;
        q.name = d.name;
        for (int k = 2; pop.person(q.name) != null; k++) q.name = d.name + " (" + k + ")";
        q.a = new int[]{5, 5, 5, 5, 5, 5, 5};
        q.hp = q.hpMax = 30;
        pop.people.add(q);
        pop.group(q.group).xp += Diplomacy.workedXp(d.f);
        d.home = true;
        d.inside = d.away = false;
        List<String> out = new ArrayList<>(List.of("! " + d.name + " leaves everything and comes to live with you (" + q.group + ")."));
        out.addAll(Joining.left(d.f, 1, Joining.HANDS.contains(d.job), false));
        return out;
    }

    // ------------------------------------------------------------------ the pages
    /** Grown people alone: no children, no beasts that talk. */
    static boolean grown(String f) { return !CHILDREN.contains(f) && !f.startsWith("creature:"); }

    /** A party of machines on the road: nobody there to know (in their towns there are people). */
    static boolean machines(String f) { WorldMap.Kind k = Travel.map == null ? null : Travel.map.kinds.get(f); return k != null && k.name().contains("robot"); }

    /** In a town, or among those met on the road ({@code town} ""): whom he knows there, or somebody new. */
    static void button(FalloutakPlugin pl, Player p, String f, String town, Consumer<Player> back, List<Ui.Btn> b) {
        if (!grown(f) || town.isEmpty() && machines(f)) return;
        int n = here(pl.character(p), f, town).size();
        b.add(btn(town.isEmpty() ? "Somebody of theirs" + (n > 0 ? " (you know " + n + ")" : "") : "People of " + town + (n > 0 ? " (you know " + n + ")" : ""),
                "get to know one of them: a name, a trade, what " + "they think of you; an evening a week, and in time they do things for you", x -> page(pl, x, f, town, back)));
    }

    static void page(FalloutakPlugin pl, Player p, String f, String town, Consumer<Player> back) {
        Character c = pl.character(p);
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        Consumer<Player> again = x -> page(pl, x, f, town, back);
        lines.add(line("Somebody who likes you (+" + LIKES + ") tells you how it is among their own; one fond of you (+" + FOND + ") does what their work lets them; one in love (+" + LOVES + ") stays there as your eyes, or comes to you.", NamedTextColor.GRAY));
        for (Dear d : here(c, f, town)) {
            lines.add(line(who(d) + ": " + stage(d) + " (" + Diplomacy.sign(d.liking) + ")", colour(d)));
            b.add(btn(d.name, stage(d), x -> person(pl, x, d, again)));
        }
        String no = newOne(c, f, town);
        if (!no.isEmpty()) lines.add(line("Get to know somebody else: " + no + ".", NamedTextColor.DARK_GRAY));
        else if (town.isEmpty()) b.add(btn("Get to know the one who speaks for them", trade(job(f)), x -> met(pl, x, f, town, job(f), again)));
        else for (String j : jobs(f)) b.add(btn("Get to know " + trade(j), "one new face a day", x -> met(pl, x, f, town, j, again)));
        Menus.menu(p, town.isEmpty() ? "Somebody of theirs" : "People of " + town, lines, b, back);
    }

    static NamedTextColor colour(Dear d) { return d.held ? NamedTextColor.RED : d.liking >= LOVES ? NamedTextColor.LIGHT_PURPLE : d.liking >= LIKES ? NamedTextColor.GREEN : d.liking <= -LIKES ? NamedTextColor.RED : NamedTextColor.WHITE; }

    /** Why nobody new today, or "". */
    static String newOne(Character c, String f, String town) {
        if (Reputation.bandOf(f) == Reputation.Band.ENEMY) return "their people shoot at you on sight";
        for (Dear d : c.dears) if (d.f.equals(f) && d.town.equals(town) && !d.head && d.met == Diplomacy.day()) return "one new face a day (" + d.name + ")";
        return "";
    }

    private static void met(FalloutakPlugin pl, Player p, String f, String town, String job, Consumer<Player> back) {
        Character c = pl.character(p);
        if (!newOne(c, f, town).isEmpty()) { back.accept(p); return; }
        Dear d = make(c, f, town, job, false, pl.rnd);
        pl.save(p.getUniqueId());
        tellGm("known: " + c.name + " got to know " + who(d));
        person(pl, p, d, back);
    }

    static void person(FalloutakPlugin pl, Player p, Dear d, Consumer<Player> back) {
        Character c = pl.character(p);
        of(c);
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        Consumer<Player> again = x -> person(pl, x, d, back);
        lines.add(line(who(d) + ", about " + 5 * Math.round(d.age / 5.0) + ".", NamedTextColor.GOLD));
        lines.add(line(d.He() + ": " + stage(d) + " (" + Diplomacy.sign(d.liking) + ")." + (d.liking >= LIKES ? " " + d.He() + " likes " + d.taste + "." : ""), colour(d)));
        if (d.held) {
            int price = price();
            lines.add(line(d.His() + " people found out what " + d.he() + " did for you.", NamedTextColor.RED));
            if (Casino.roundsWorth(p) >= price) b.add(btn("Pay for " + d.him() + " (" + Barter.money(price) + ")", "they let " + d.him() + " go", x -> { if (Casino.takeRounds(x, price)) done(pl, x, freed(d), again); else say(x, "! you have too few rounds"); }));
            else lines.add(line("They would let " + d.him() + " go for " + Barter.money(price) + ": you carry " + Barter.money(Casino.roundsWorth(p)) + ".", NamedTextColor.DARK_GRAY));
            Menus.menu(p, d.name, lines, b, back);
            return;
        }
        String no = not(d);
        if (no.isEmpty()) {
            double ch = Rules.criticalChance(word(c, d), need(d));
            b.add(btn("An evening with " + d.him(), "Rhetorics and your Charisma, " + word(c, d) + " against " + Math.round(need(d)) + (Rules.sure(ch) ? ": sure" : ": " + Math.round(ch) + " %") + "; a good one +" + GAIN + ", a bad one −" + LOSS + "; once a week",
                    x -> done(pl, x, court(pl.character(x), d, pl.rnd), again)));
            int held = Bribe.held(c, key(d));
            if (held > 0) lines.add(line("Your gift: +" + held + " this evening.", NamedTextColor.GREEN));
            else b.add(btn("Bring " + d.him() + " something", "a thing of yours worth " + Bribe.LEAST + " and more: +" + GIFT + " this evening, +" + TASTE + " if it is what " + d.he() + " likes",
                    x -> Bribe.pick(pl, x, d.him(), false, (y, what) -> { int n = TASTES.get(d.taste).contains(what) ? TASTE : GIFT; Character k = pl.character(y); k.slip = n; k.slipTo = key(d); pl.save(y.getUniqueId()); say(y, d.name + " takes the " + what.toLowerCase(java.util.Locale.ROOT) + (n == TASTE ? " and lights up" : "") + ": +" + n + "."); }, again)));
        } else lines.add(line("An evening with " + d.him() + ": " + no + ".", NamedTextColor.DARK_GRAY));
        if (d.liking >= LIKES) {
            b.add(btn("How is it among your people?", "their rule, who stands behind the leader, who plots", x -> { List<Component> l = new ArrayList<>(); for (String s : Standing.read(d.f)) l.add(line(s, l.isEmpty() ? NamedTextColor.GOLD : NamedTextColor.WHITE)); Menus.menu(x, d.name + " tells you", l, new ArrayList<>(), again); }));
            Diplomacy.WorldGroup theirs = Diplomacy.st.systems.containsKey(d.f) ? Abroad.group(d.f, d.job) : null;
            if (!d.head && theirs != null && theirs.heads() >= 2 && of(c).stream().noneMatch(x -> x.head && x.f.equals(d.f) && x.job.equals(d.job)))
                b.add(btn("Meet whoever leads your " + d.job, d.he() + " brings you to them", x -> { Dear h = make(pl.character(x), d.f, d.town, d.job, true, pl.rnd); pl.save(x.getUniqueId()); tellGm("known: " + c.name + " was brought to " + who(h)); person(pl, x, h, back); }));
        }
        String nothing = cannot(d);
        for (String[] w : favours(d)) {
            if (nothing.isEmpty()) b.add(btn(w[1], w[2] + "; it costs " + ASKED + " of what " + d.he() + " feels, and comes out at " + Math.round(100 * risk(d, w[0])) + " %",
                    x -> done(pl, x, ask(pl.character(x), d, w[0], pl.rnd, it -> Loot.give(x, List.of(it)), pl.production, pl.workforce()), again)));
            else lines.add(line(w[1] + ": " + nothing + ".", NamedTextColor.DARK_GRAY));
        }
        if (d.job.equals("traders")) lines.add(line(d.liking >= LIKES ? (d.town.isEmpty() ? "With " + d.his() + " party" : "On the market of " + d.town) + " you deal as if they liked you " + d.liking / A_POINT + " more." : "Likes you: " + d.his() + " market gets cheaper for you.", d.liking >= LIKES ? NamedTextColor.GREEN : NamedTextColor.DARK_GRAY));
        if (d.away) lines.add(line(d.He() + " will look the other way once.", NamedTextColor.GREEN));
        String far = d.liking >= LOVES ? "" : d.he() + " is not in love with you (" + Diplomacy.sign(d.liking) + " of +" + LOVES + ")";
        if (!far.isEmpty()) lines.add(line("Be my eyes there, or come and live with us: " + far + ".", NamedTextColor.DARK_GRAY));
        else {
            b.add(btn(d.inside ? "Enough: be my eyes no more" : "Stay, and be my eyes there", "the agent placed inside that a scheme against them needs, one agent more in it; a scheme found out is found with " + d.him(), x -> { d.inside = !d.inside; done(pl, x, List.of(d.name + (d.inside ? " stays among them as your eyes." : " lives only " + d.his() + " own life there again.")), again); }));
            String shut = notHome(d);
            if (shut.isEmpty()) b.add(btn("Come and live with us", "one of your people from today; their law on leaving: " + Joining.law(d.f, Joining.LEAVING), x -> { List<String> l = home(pl.roster.pop, d); pl.roster.save(); done(pl, x, l, back); }));
            else lines.add(line("Come and live with us: " + shut + ".", NamedTextColor.DARK_GRAY));
        }
        if (d.liking >= LIKES) b.add(btn("Leave " + d.him() + " for good", d.he() + " will hate you" + (d.liking >= FOND && d.favours > 0 ? ", and tell what you asked of " + d.him() : ""), x -> done(pl, x, leave(pl.character(x), d), again)));
        Menus.menu(p, d.name, lines, b, back);
    }

    private static void done(FalloutakPlugin pl, Player p, List<String> said, Consumer<Player> then) {
        for (String s : said) if (!s.isEmpty()) { say(p, s); tellGm(pl.character(p).name + ": " + s); }
        pl.save(p.getUniqueId());
        then.accept(p);
    }

    /** His own Actions: everybody he knows, where they live, when he saw them last. */
    static void all(FalloutakPlugin pl, Player p) {
        List<Component> lines = new ArrayList<>();
        for (Dear d : of(pl.character(p))) lines.add(line(who(d) + ": " + stage(d) + " (" + Diplomacy.sign(d.liking) + ")" + (d.inside ? ", your eyes there" : "") + (d.home ? "" : "; last seen " + (Diplomacy.day() == d.seen ? "today" : days(Diplomacy.day() - d.seen) + " ago")) + ".", colour(d)));
        lines.add(line("You meet them where they live, or on the road; unseen for a month they begin to forget you.", NamedTextColor.GRAY));
        Menus.menu(p, "People you know", lines, new ArrayList<>(), Menus::actions);
    }

    // ------------------------------------------------------------------ the GM's
    static void gm(Player g, Menus.Who o) {
        Character c = o.c();
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        for (Dear d : of(c)) {
            lines.add(line(who(d) + ": " + stage(d) + " (" + Diplomacy.sign(d.liking) + "), likes " + d.taste + (d.inside ? ", his eyes there" : ""), colour(d)));
            b.add(btn(d.name, "name, town, liking, held, dead", x -> Menus.ask(x, d.name, who(d), List.of(
                    Ui.In.text("n", Component.text("Name")).initial(d.name).maxLength(40).build(), Ui.In.text("t", Component.text("Town (empty: the road)")).initial(d.town).maxLength(40).build(),
                    Ui.In.numberRange("l", Component.text("Liking"), -100, 100).step(1f).initial((float) d.liking).width(300).build(),
                    Ui.In.bool("h", Component.text("Held by their own")).initial(d.held).build(), Ui.In.bool("x", Component.text("Dead")).initial(false).build()), Menus.form("Keep", "", (v, y) -> {
                String n = v.getText("n"), t = v.getText("t");
                if (n != null && !n.isBlank()) rename(c, d, n.strip());
                d.town = t == null ? "" : t.strip();
                d.liking = Math.round(v.getFloat("l"));
                d.held = Boolean.TRUE.equals(v.getBoolean("h"));
                if (d.liking < LOVES || d.held) d.inside = false;
                if (Boolean.TRUE.equals(v.getBoolean("x"))) dead(c, d);
                gm(y, o);
            }), y -> gm(y, o))));
        }
        if (lines.isEmpty()) lines.add(line(o.name() + " knows nobody yet.", NamedTextColor.GRAY));
        List<String> fs = new ArrayList<>();
        for (Reputation.Faction f : Reputation.factions()) if (grown(f.key())) fs.add(f.key());
        b.add(btn("Somebody of yours", "one you play: whose, a trade, a name; courted like the others", x -> Menus.pick(x, "Whose", "", fs, Reputation::name, s -> "", (y, f) -> Menus.pick(y, "Trade", "", jobs(f), Dears::trade, s -> "", (z, j) -> {
            Dear d = make(c, f, "", j, false, Menus.pl.rnd);
            tellGm("known: " + c.name + " knows " + who(d) + " (the GM's: set the name and the town)");
            gm(z, o);
        }, z -> gm(z, o)), y -> gm(y, o))));
        Menus.menu(g, "People " + o.name() + " knows", lines, b, x -> Menus.gmOn(x, o));
    }

    static void rename(Character c, Dear d, String n) { if (loves(c, d)) c.love = n; d.name = n; }

    static void dead(Character c, Dear d) {
        if (loves(c, d)) Hearts.widow(c);
        c.dears.remove(d);
    }
}
