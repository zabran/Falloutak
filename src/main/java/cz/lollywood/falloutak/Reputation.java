package cz.lollywood.falloutak;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntSupplier;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.line;
import static cz.lollywood.falloutak.Menus.say;
import static cz.lollywood.falloutak.Menus.tellGm;

/**
 * TODO 53, REPUTATION INSTEAD OF KARMA (`06-PEOPLE` §6; RULED 11-18: *"just one number per faction and action of every PV affects
 * it"*, 11-29: *"per faction"*; Marek 12-04 (11): *"Trust - that is just reputation."*, *"the GM menu for reputation should contain all
 * factions"*):
 * <ul>
 *   <li><b>one number for each world faction toward the players' faction</b>; each deed one line with its reason in the GM's ledger
 *   ({@link #change}); a group that hears of it later gets its line later (the GM's call);</li>
 *   <li><b>the bands</b>: {@value #ENEMY} or less ENEMY (shot on sight: {@link Travel#feuds} follows it), {@value #HOSTILE} to −49
 *   HOSTILE (no trade, prices × 1.5), −19 to +19 NEUTRAL, {@value #FRIENDLY} to +49 FRIENDLY (× 0.9, help, small quests),
 *   {@value #ALLY} and more ALLY (× 0.8, its people join, big quests);</li>
 *   <li><b>the factions</b>: the world map's people (its kinds that talk) and the communities of `01b` that have no kind.</li>
 * </ul>
 * Not built yet (TODO 53): the shadow factions, Rhetorics' ±10 % a band, the karma perks on it. Its state: {@value #FILE}.
 */
final class Reputation {
    private Reputation() {}

    static final int ENEMY = -50, HOSTILE = -20, FRIENDLY = 20, ALLY = 50;
    static final String FILE = "reputation.json";

    enum Band {
        ENEMY("enemy: shot on sight", NamedTextColor.DARK_RED), HOSTILE("hostile: no trade", NamedTextColor.RED),
        NEUTRAL("neutral", NamedTextColor.GRAY), FRIENDLY("friendly: help, small quests", NamedTextColor.GREEN),
        ALLY("ally: its people join, big quests", NamedTextColor.DARK_GREEN);
        final String text; final NamedTextColor color;
        Band(String text, NamedTextColor color) { this.text = text; this.color = color; }
    }

    /** A line of the ledger: the day, the faction, by how much, why, who entered it. */
    record Deed(int day, String faction, int delta, String why, String by) {}

    record Faction(String key, String name) {}

    /** The communities of `01b` §2-§3 with no kind of their own on the world map. */
    static final List<Faction> COMMUNITIES = List.of(
            new Faction("community:villages", "the villages (Třešť, Luka, Batelov ...)"),
            new Faction("community:pickers", "the mushroom pickers"),
            new Faction("community:ironworks", "Žďár's ironworks"),
            new Faction("community:brewers", "Humpolec's brewers"),
            new Faction("community:telc", "Telč and the south-west pocket"),
            new Faction("community:pirates", "the Pirates (Pelhřimov)"),
            new Faction("community:template-kids", "the template kids (Třešť's castle)"),
            new Faction("community:vlasim", "Vlašim's ammunition works"),
            new Faction("community:rozna", "Rožná's uranium miners"));

    /** More of them, from the server's private start of the diplomacy (TODO 246: the big towns within ten days' way): {@link Diplomacy#further}. */
    static final List<Faction> MORE = new ArrayList<>();

    static final Map<String, Integer> values = new LinkedHashMap<>();
    /** The world's factions' reputations with each other (`06c` §1; the 177th: one reputation for every pair), by {@link #key}. */
    static final Map<String, Integer> pairs = new java.util.TreeMap<>();
    static final List<Deed> ledger = new ArrayList<>();
    static Path file;
    /** Today for a ledger line (the plugin sets it: the latest day among the characters on line). */
    static IntSupplier clock = () -> 0;

    static Band band(int v) {
        return v <= ENEMY ? Band.ENEMY : v <= HOSTILE ? Band.HOSTILE : v < FRIENDLY ? Band.NEUTRAL : v < ALLY ? Band.FRIENDLY : Band.ALLY;
    }

    /** Its number without the danger it sees in us. */
    static int raw(String faction) { return values.getOrDefault(faction, 0); }

    /** Its number for us: the deeds' sum, the danger it sees in us off it (`06c` §3: a negative line, −1 a point). */
    static int of(String faction) {
        int v = raw(faction) - (int) Math.round(Diplomacy.seen(Diplomacy.US, faction)) + title(faction);
        return Diplomacy.enemyOf(faction, Diplomacy.US) ? Math.min(v, ENEMY) : v;   // in a coalition against us: an enemy (the 177th)
    }

    // ------------------------------------------------------------------ the titles (TODO 53, Fallout 2's: a standing with everyone, by what we are known for)
    /** So many factions that are friends make a champion, so many blows struck in peace within a year a berserker; what each is worth [mine, EXAMPLE]. */
    static final int FRIENDS = 8, CHAMPION = 5, BLOWS = 5, BERSERKER = -10, YEAR = 365;
    static final String AMBUSH = "ambushed by the players", IN_A_TALK = "struck in the middle of a talk";

    /** "Champion", "Berserker" or "" nothing. The worse is remembered first. */
    static String title() {
        int day = clock.getAsInt(), blows = 0, friends = 0;
        for (Deed d : ledger) if (!Standing.underworld(d.faction()) && (AMBUSH.equals(d.why()) || IN_A_TALK.equals(d.why())) && day - d.day() < YEAR) blows++;
        if (blows >= BLOWS) return "Berserker";
        for (int v : values.values()) if (v >= FRIENDLY) friends++;
        return friends >= FRIENDS ? "Champion" : "";
    }

    /** What the title does to one's number: a champion's name goes before him, a berserker's too; raiders and bands care for neither. */
    static int title(String faction) {
        if (Standing.underworld(faction)) return 0;
        return switch (title()) { case "Champion" -> CHAMPION; case "Berserker" -> BERSERKER; default -> 0; };
    }

    /** ... in words, for the page; "" none. */
    static String titleText() {
        return switch (title()) {
            case "Champion" -> "You are called Champions: " + FRIENDS + " peoples are your friends, and everybody but raiders begins with +" + CHAMPION + ".";
            case "Berserker" -> "You are called Berserkers: " + BLOWS + " times in a year you struck people who stood in peace. Everybody but raiders " + BERSERKER + ".";
            default -> "";
        };
    }

    /** *Karma Beacon* (Fallout 2): what he does to a faction's number counts twice, good or bad. */
    static final String BEACON = "Karma Beacon";

    private static boolean beacon(String why, String by) {
        if (Menus.pl == null || Menus.pl.getServer() == null) return false;
        for (var p : Menus.pl.getServer().getOnlinePlayers()) {
            Character c = Menus.pl.character(p);
            if (c == null || !c.hasPerk(BEACON)) continue;
            for (String n : new String[]{p.getName(), c.name}) if (n != null && !n.isBlank() && (n.equals(by) || why != null && why.startsWith(n + " "))) return true;
        }
        return false;
    }

    /** A pair of world factions' key, the two in order. */
    static String key(String a, String b) { return a.compareTo(b) <= 0 ? a + "|" + b : b + "|" + a; }

    /** Two world factions' reputation with each other (the deeds' sum; the danger each sees off it: {@link Diplomacy#view}). */
    static int pair(String a, String b) { return pairs.getOrDefault(key(a, b), 0); }

    /** A deed between two world factions: their reputation moves, −100 … +100, a ledger line with its reason. */
    static String changePair(String a, String b, int delta, String why, String by) {
        int v = (int) Math.max(-100, Math.min(100, pair(a, b) + delta));
        pairs.put(key(a, b), v);
        ledger.add(new Deed(clock.getAsInt(), key(a, b), delta, why, by));
        save();
        return name(a) + " and " + name(b) + ": " + (delta >= 0 ? "+" : "") + delta + " (" + why + "), now " + v;
    }

    static Band bandOf(String faction) { return band(of(faction)); }

    /** What a faction asks for its goods, by its band (hostile ones do not trade at all). */
    static double priceFactor(Band b) {
        return switch (b) { case ENEMY, HOSTILE -> 1.5; case NEUTRAL -> 1.0; case FRIENDLY -> 0.9; case ALLY -> 0.8; };
    }

    static boolean trades(Band b) { return b != Band.ENEMY && b != Band.HOSTILE; }

    /** Every faction: the world map's people, then the communities with no kind. */
    static List<Faction> factions() {
        List<Faction> l = new ArrayList<>();
        if (Travel.map != null)
            for (WorldMap.Kind k : Travel.map.kinds.values())
                if (Talks.talks(k) && (!k.key().startsWith("creature:") || k.people())) l.add(new Faction(k.key(), k.name()));
        for (Faction f : MORE) if (l.stream().noneMatch(x -> x.key().equals(f.key()))) l.add(f);
        for (Faction f : COMMUNITIES) if (l.stream().noneMatch(x -> x.key().equals(f.key()))) l.add(f);
        for (String k : values.keySet()) if (l.stream().noneMatch(x -> x.key().equals(k))) l.add(new Faction(k, k));
        return l;
    }

    static String name(String faction) {
        for (Faction f : factions()) if (f.key().equals(faction)) return f.name();
        return faction;
    }

    /**
     * A deed: the faction's number moves by {@code delta}, a line in the ledger with its reason; the band's change told to the GM; an
     * ENEMY is shot on sight on the world map (its feud), any other band not. Returns what happened.
     */
    static String change(String faction, int delta, String why, String by) {
        if (beacon(why, by)) delta *= 2;
        int before = of(faction);
        values.put(faction, raw(faction) + delta);
        int after = of(faction);
        ledger.add(new Deed(clock.getAsInt(), faction, delta, why, by));
        syncFeud(faction);
        save();
        String s = name(faction) + ": " + (delta >= 0 ? "+" : "") + delta + " (" + why + "), now " + after + ", " + band(after).text;
        if (band(before) != band(after)) tellGm("reputation: " + s);
        return s;
    }

    /** A feud (they were struck, forced, betrayed): the faction an ENEMY at once, its line in the ledger. */
    static void feud(String faction, String why) {
        int v = of(faction);
        if (v > ENEMY) change(faction, ENEMY - v, why, "the game");
        else syncFeud(faction);
    }

    /** The GM ends a feud: HOSTILE (no longer shot on sight). */
    static void endFeud(String faction, String by) {
        int v = of(faction);
        if (v <= ENEMY) change(faction, ENEMY + 1 - v, "the feud ended", by);
    }

    /** The world map's shoot-on-sight list follows the ENEMY band (its kinds only). */
    static void syncFeud(String faction) {
        boolean kind = Travel.map == null || Travel.map.kinds.containsKey(faction) || faction.startsWith("raiders:");
        if (!kind) return;
        boolean was = Travel.feuds.contains(faction);
        if (band(of(faction)) == Band.ENEMY) Travel.feuds.add(faction); else Travel.feuds.remove(faction);
        if (was != Travel.feuds.contains(faction)) Travel.save();
    }

    static void load(Path folder) {
        file = folder.resolve(FILE);
        values.clear();
        pairs.clear();
        ledger.clear();
        try {
            String t = Store.readText(file);
            if (t != null) {
                JsonObject o = JsonParser.parseString(t).getAsJsonObject();
                if (o.has("values")) for (var e : o.getAsJsonObject("values").entrySet()) values.put(e.getKey(), e.getValue().getAsInt());
                if (o.has("pairs")) for (var e : o.getAsJsonObject("pairs").entrySet()) pairs.put(e.getKey(), e.getValue().getAsInt());
                if (o.has("ledger")) {
                    Deed[] a = new Gson().fromJson(o.get("ledger"), Deed[].class);
                    if (a != null) ledger.addAll(List.of(a));
                }
            }
        } catch (Exception e) { values.clear(); pairs.clear(); ledger.clear(); }
        for (String f : new ArrayList<>(Travel.feuds))     // a feud from before the reputation: an enemy
            if (of(f) > ENEMY) { values.put(f, ENEMY + raw(f) - of(f)); ledger.add(new Deed(clock.getAsInt(), f, ENEMY, "a feud from before the reputation", "the game")); }
        save();
    }

    static void save() {
        if (file == null) return;
        JsonObject o = new JsonObject(), v = new JsonObject();
        for (var e : values.entrySet()) v.addProperty(e.getKey(), e.getValue());
        o.add("values", v);
        JsonObject pr = new JsonObject();
        for (var e : pairs.entrySet()) pr.addProperty(e.getKey(), e.getValue());
        o.add("pairs", pr);
        o.add("ledger", new Gson().toJsonTree(ledger));
        Store.save(file, o);
    }

    // ------------------------------------------------------------------ the GM's pages
    /** Every faction with its number and band. */
    static void gmPage(Player p) {
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        lines.add(line("One number for each faction toward the players' (06 §6): ≤ " + ENEMY + " enemy, ≤ " + HOSTILE + " hostile, neutral, ≥ "
                + FRIENDLY + " friendly, ≥ " + ALLY + " ally. A faction's page: its ledger and a deed with its reason.", NamedTextColor.GRAY));
        for (Faction f : factions()) {
            int v = of(f.key());
            Band bd = band(v);
            b.add(btn(f.name() + ": " + (v > 0 ? "+" : "") + v, bd.text, x -> factionPage(x, f.key())));
        }
        b.add(btn("Diplomacy (the world's factions)", "their numbers with each other, treaties, danger, coalitions, subjects (06c)", DiplomacyMenus::gm));
        Menus.menu(p, "Reputation (all factions)", lines, b, Menus::gm);
    }

    /** A faction: its number, its ledger's last lines, a deed. */
    static void factionPage(Player p, String faction) {
        List<Component> lines = new ArrayList<>();
        int v = of(faction);
        lines.add(line(name(faction) + ": " + v + ", " + band(v).text, band(v).color));
        List<Deed> mine = ledger.stream().filter(d -> d.faction().equals(faction)).toList();
        for (Deed d : mine.subList(Math.max(0, mine.size() - 12), mine.size()))
            lines.add(line("day " + d.day() + ": " + (d.delta() >= 0 ? "+" : "") + d.delta() + " " + d.why() + " (" + d.by() + ")", NamedTextColor.WHITE));
        if (mine.isEmpty()) lines.add(line("No deeds yet.", NamedTextColor.GRAY));
        List<Ui.Btn> b = new ArrayList<>();
        for (int d : new int[]{5, 20, -5, -20}) b.add(btn((d > 0 ? "+" : "") + d, "a deed: its reason next", x -> deedForm(x, faction, d)));
        b.add(btn("Another amount", "any number, with its reason", x -> deedForm(x, faction, 0)));
        b.add(btn("Its reputation with the other factions", "theirs with each other, its treaties, danger, subject (06c)", x -> DiplomacyMenus.gmFaction(x, faction)));
        Menus.menu(p, "Reputation: " + name(faction), lines, b, Reputation::gmPage);
    }

    static void deedForm(Player p, String faction, int delta) {
        List<Ui.In> in = new ArrayList<>();
        if (delta == 0) in.add(Ui.In.text("d", Component.text("By how much (−100 to +100)")).initial("10").maxLength(5).build());
        in.add(Ui.In.text("why", Component.text("Why (the deed, one line)")).initial("").maxLength(120).build());
        Menus.ask(p, (delta == 0 ? "A deed" : (delta > 0 ? "+" : "") + delta) + ": " + name(faction), "One line in the ledger, with its reason.", in,
                Menus.form("Enter it", "into the ledger", (v, x) -> {
                    int d = delta;
                    if (d == 0) {
                        try { d = Integer.parseInt(v.getText("d").trim()); } catch (NumberFormatException e) { say(x, "! a whole number"); return; }
                    }
                    String why = v.getText("why").trim();
                    if (why.isEmpty()) { say(x, "! a deed needs its reason"); return; }
                    say(x, change(faction, d, why, x.getName()));
                    factionPage(x, faction);
                }), x -> factionPage(x, faction));
    }
}
