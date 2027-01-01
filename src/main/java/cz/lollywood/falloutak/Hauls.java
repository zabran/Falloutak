package cz.lollywood.falloutak;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

import static cz.lollywood.falloutak.Menus.*;

/**
 * The last-minute hauls, part of the prologue (`07-PRODUCTION.md` §16, RULED 11-21; the data generated into {@code data/hauls.json}
 * by LollyWood-Lore `_tools/fallout_catalogue.py`, `07b` §8). Marek 11-21 (verbatim): *"Are the hauls' contents and numbers in the
 * table right? - yes, now it seems fine."* · *"Should I build the hauls into the plugin now - yes, it will be part of prologue."* On
 * day D each player grabs ONE haul for the base on the way down from the Jihlava shopping centre into the shelter: its items go into
 * the base's store once, the bookshop's XP books onto the base's shelf. **How much** (the 279th, 2027-01-01): *"they can have different
 * value, just use reasonable amount of what they could bring. The only max should be carry weight, so some characters can actually
 * bring more things."*; the 280th: *"count carry capacity until their movement gets slowed on the world map ... Any slowdown could cause
 * them to not get inside the shelter in time"*: the first things whole, then as much of the rest as he carries at his full pace
 * ({@link #carries}). Books are knowledge, not items (07 §2): the shelf keeps each
 * title and who has read it; an XP book gives 100 × tier × rarity XP to each reader, once a title a person, and a group's members each
 * add that much to its pool (07 §4.11, RULED round 3).
 */
final class Hauls {
    private Hauls() {}

    /** A thing of a haul: {@code count} of it, each {@code kg} as carried (its box, bottle or can with it); or, with a {@code share}, that
     *  part of what he can still carry once the counted things are on his back; the {@code names} it opens, things and designs. */
    record Item(String type, int tier, int rarity, int count, String what, double kg, double share, List<String> names) {
        Item of(int n) { return new Item(type, tier, rarity, n, what, kg, 0, names); }
        String key() { return type + "|" + tier + "|" + rarity; }
        String text() { return count + " " + type + " " + Rules.roman(tier) + (rarity > 1 ? " R" + rarity : "") + (what.isEmpty() ? "" : " (" + what + ")"); }
    }

    record Haul(String id, String name, String shop, String note, double bookKg, List<Item> items) {
        /** What a character who can carry {@code cap} kg brings: the counted things in their order while they fit, then the shares. */
        List<Item> brings(double cap) {
            List<Item> out = new ArrayList<>();
            double room = cap;
            for (Item i : items) if (i.share == 0) {
                int n = Math.min(i.count, (int) Math.floor(room / i.kg + 1e-9));
                if (n > 0) { out.add(i.of(n)); room -= n * i.kg; }
            }
            for (Item i : items) if (i.share > 0) {
                int n = (int) Math.floor(room * i.share / i.kg + 1e-9);
                if (n > 0) out.add(i.of(n));
            }
            return out;
        }

        /** The bookshop's titles: a title is a set of volumes of {@code bookKg}; at least one. */
        int books(double cap) { return bookKg <= 0 ? 0 : Math.max(1, (int) Math.floor(cap / bookKg + 1e-9)); }

        String contents(double cap) {
            StringJoiner j = new StringJoiner(" + ");
            for (Item i : brings(cap)) j.add(i.text());
            int b = books(cap);
            if (b > 0) j.add(b + (b == 1 ? " XP book" : " XP books") + " of Tier " + Rules.roman(BOOK_TIER) + " (" + 100 * BOOK_TIER + " XP to each reader, once a title)");
            return j.toString();
        }
    }

    /** A player's pick: who grabbed it (his name then), which haul, what it put into the store (type|tier|rarity → units), its titles. */
    static final class Pick {
        String player = "";
        String haul = "";
        final Map<String, Integer> brought = new LinkedHashMap<>();
        final List<String> books = new ArrayList<>();
    }

    /** A book on the base's shelf: its title, tier and rarity, who brought it, who has read it ("pc:<uuid>:<name>", "group:<name>");
     *  TODO 68 (`07b` §7, RULED rounds 1-3): its kind (an XP book, a skill book of {@code skill}, a perk book of {@code perk}) and
     *  whether it is a file on a working device ({@code digital}: copied, so a group reads it at once). */
    static final class Book {
        String title = "";
        int tier = 3, rarity = 1;
        String from = "";
        String kind = XP, skill = "", perk = "";
        boolean digital;
        final Set<String> readBy = new TreeSet<>();

        String kind() { return kind == null || kind.isEmpty() ? XP : kind; }
    }

    static final String XP = "xp", SKILL = "skill", PERK = "perk";
    /** A skill book teaches only below its tier's cap (`07b` §7: I 25 %, II 50 %, III 75 %, IV 100 %). */
    static final int[] SKILL_CAP = {0, 25, 50, 75, 100};
    /** A skill book's points: +5 to its skill, +10 with Comprehension (`07b` §7). */
    static final int SKILL_BOOK = 5, SKILL_BOOK_COMPREHENSION = 10;

    static final Map<String, Haul> HAULS = new LinkedHashMap<>();
    static final List<String> TITLES = new ArrayList<>();
    static int BOOK_TIER = 3;

    static {
        try (InputStream in = Hauls.class.getResourceAsStream("/data/hauls.json")) {
            if (in != null) {
                JsonObject o = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
                BOOK_TIER = o.get("book_tier").getAsInt();
                o.getAsJsonArray("titles").forEach(t -> TITLES.add(t.getAsString()));
                for (JsonElement e : o.getAsJsonArray("rows")) {
                    JsonObject h = e.getAsJsonObject();
                    List<Item> items = new ArrayList<>();
                    for (JsonElement x : h.getAsJsonArray("items")) {
                        JsonObject i = x.getAsJsonObject();
                        items.add(new Item(i.get("type").getAsString(), i.get("tier").getAsInt(), i.get("rarity").getAsInt(), i.get("count").getAsInt(),
                                i.get("what").getAsString(), i.get("kg").getAsDouble(), i.get("share").getAsDouble(), i.getAsJsonArray("names").asList().stream().map(JsonElement::getAsString).toList()));
                    }
                    HAULS.put(h.get("id").getAsString(), new Haul(h.get("id").getAsString(), h.get("name").getAsString(), h.get("shop").getAsString(),
                            h.get("note").getAsString(), h.get("book_kg").getAsDouble(), List.copyOf(items)));
                }
            }
        } catch (Exception e) {
            throw new IllegalStateException("data/hauls.json: " + e.getMessage(), e);
        }
    }

    /** An XP book's XP (07 §4.11, RULED round 3: 100 × tier × rarity). */
    static long xp(Book b) { return 100L * b.tier * b.rarity; }

    /** Its reading time: 12 h × the tier (07 §4.11, ruled for skill books: *"increase the time to at least tripple"*; the XP book's too [mine]). */
    static int hours(Book b) { return 12 * b.tier; }

    static Book book(Production pr, String title) {
        for (Book b : pr.library) if (b.title.equals(title)) return b;
        return null;
    }

    /** The bookshop's next title not yet on the shelf (new ones for each player who picks it). */
    static String nextTitle(Production pr) {
        for (String t : TITLES) if (book(pr, t) == null) return t;
        return null;
    }

    /** A character as a reader: the player and the character's name (a new character from the group is a new person). */
    static String reader(Player p, Character c) { return "pc:" + p.getUniqueId() + ":" + c.name; }

    // ------------------------------------------------------------------ the rules
    /** What he brings down at a run: his marching load ({@link Rules#marchKg}), over it he would be too slow for the door. */
    static double carries(Character c) { return Rules.marchKg(c.capacityKg()); }

    /** The player grabs a haul: once a player; its items into the store, its books onto the shelf. Returns what to tell him. */
    static String pick(Production pr, Base base, Player p, String id) {
        Haul h = HAULS.get(id);
        if (h == null) return "! no such haul: " + id;
        Pick had = pr.hauls.get(p.getUniqueId().toString());
        if (had != null) return "! you have grabbed your haul already: " + name(had.haul) + " (the GM can take a pick back)";
        Pick k = new Pick();
        k.player = p.getName();
        k.haul = id;
        double cap = carries(pl.character(p));
        for (Item i : h.brings(cap)) { base.addUnits(i.type, i.tier, i.rarity, i.count, i.names); k.brought.merge(i.key(), i.count, Integer::sum); }
        for (int n = h.books(cap); n > 0; n--) {
            String t = nextTitle(pr);
            if (t == null) break;
            Book b = new Book();
            b.title = t;
            b.tier = BOOK_TIER;
            b.from = p.getName();
            pr.library.add(b);
            k.books.add(t);
        }
        pr.hauls.put(p.getUniqueId().toString(), k);
        pr.save();
        return "You grab " + h.name + " in " + h.shop + " on the way down, all you can carry at a run: " + h.contents(cap)
                + (k.books.isEmpty() ? "" : ". On the base's shelf: " + String.join("; ", k.books)) + ".";
    }

    static String name(String id) { Haul h = HAULS.get(id); return h == null ? id : h.name; }

    /**
     * The GM takes a pick back (a wrong click, a test): only while all of it is still there, every item in the store and every
     * book unread; then the player may pick again [mine].
     */
    static String undo(Production pr, Base base, String who) {
        Pick k = pr.hauls.get(who);
        if (k == null) return "! no pick";
        for (Map.Entry<String, Integer> e : k.brought.entrySet()) {
            String[] t = e.getKey().split("\\|");
            if (base.count(t[0], Integer.parseInt(t[1]), Integer.parseInt(t[2])) < e.getValue())
                return "! the store no longer holds " + units(e) + ": part of " + name(k.haul) + " is used, so it stays";
        }
        for (String t : k.books) { Book b = book(pr, t); if (b != null && !b.readBy.isEmpty()) return "! " + t + " has been read: the pick stays"; }
        StringJoiner out = new StringJoiner(" + ");
        for (Map.Entry<String, Integer> e : k.brought.entrySet()) {
            String[] t = e.getKey().split("\\|");
            base.takeUnits(t[0], Integer.parseInt(t[1]), Integer.parseInt(t[2]), e.getValue());
            out.add(units(e));
        }
        pr.library.removeIf(b -> k.books.contains(b.title));
        pr.hauls.remove(who);
        pr.save();
        return k.player + "'s " + name(k.haul) + " taken back" + (out.length() == 0 ? "" : ": " + out + " out of the store") + "; " + k.player + " may pick again.";
    }

    private static String units(Map.Entry<String, Integer> e) {
        String[] t = e.getKey().split("\\|");
        return new Item(t[0], Integer.parseInt(t[1]), Integer.parseInt(t[2]), e.getValue(), "", 0, 0, List.of()).text();
    }

    /** A character reads a book: once a title a person; an XP book 100 × tier × rarity XP (into his group's pool too, part 6), a skill
     *  book its points, a perk book its perk. */
    static String read(Production pr, Player p, Character c, String title) {
        Book b = book(pr, title);
        if (b == null) return "! no such book on the shelf: " + title;
        String key = reader(p, c);
        if (b.readBy.contains(key)) return "! " + c.name + " has read " + title + " already (once a title)";
        String h = Achievements.readingHours(c, hours(b)) + " h of reading";   // TODO 114: Photographic Memory
        if (!b.kind().equals(XP)) {
            String got = b.kind().equals(SKILL) ? learnSkill(c, b) : learnPerk(c, b);
            if (got.startsWith("!")) return got;
            b.readBy.add(key);
            pr.save();
            Research.deed("libraries", 1);   // TODO 21
            return c.name + " reads " + title + " (" + h + "): " + got;
        }
        b.readBy.add(key);
        pr.save();
        String got = pl.roster.award(p, xp(b), title);
        Research.deed("libraries", 1);
        return c.name + " reads " + title + " (" + h + "): " + got;
    }

    /** A skill book's points into a sheet (a PC's or a group's statblock): only below the tier's cap; "!" when it teaches nothing. */
    static String learnSkill(Character c, Book b) {
        int i = Rules.skillIndex(b.skill);
        if (c.has("Doomsday Prepper")) return "! " + c.name + " trusts no book (Doomsday Prepper)";   // TODO 59
        if (i < 0 || Rules.DERIVED.containsKey(b.skill)) return "! " + b.title + " teaches no skill a sheet keeps (" + b.skill + ")";
        int cap = SKILL_CAP[Math.max(1, Math.min(4, b.tier))];
        double now = c.skills(true)[i];
        if (now >= cap) return "! " + c.name + "'s " + b.skill + " " + Math.round(now) + " is past what a Tier " + Rules.roman(b.tier) + " book teaches (" + cap + ")";
        int pts = c.hasPerk("Comprehension") ? SKILL_BOOK_COMPREHENSION : SKILL_BOOK;
        c.points[i] += pts;
        return b.skill + " +" + pts + (pts == SKILL_BOOK_COMPREHENSION ? " (Comprehension)" : "");
    }

    /** A perk book's perk as an extra (not a level's pick), its gate still met; "!" when refused. */
    static String learnPerk(Character c, Book b) {
        Data.Perk k = Data.PERKS.get(b.perk);
        if (k == null) return "! " + b.title + " names no perk we have (" + b.perk + ")";
        if (c.hasPerk(k.name())) return "! " + c.name + " has " + k.name() + " already";
        if (!Rules.gateMet(c.skills(true), k)) return "! " + c.name + " cannot take it in yet: " + k.gate();
        return c.takeBookPerk(k, b.title);
    }

    /** A group reads a book: each member adds the book's XP to the pool, once a title a group (07 §4.11); a skill book's points go to
     *  its statblock once every member has read it (`07b` §7); a perk book is a person's. */
    static String groupRead(Production pr, String group, String title) {
        Book b = book(pr, title);
        if (b == null) return "! no such book on the shelf: " + title;
        Population.Group g = pl.roster.pop.group(group);
        if (g == null) return "! no group " + group;
        int n = pl.roster.pop.grown(g.name);
        if (n <= 0) return "! " + g.name + " has nobody to read";
        String key = "group:" + g.name;
        if (b.readBy.contains(key)) return "! " + g.name + " has read " + title + " already";
        if (b.kind().equals(PERK)) return "! " + title + " is a perk book: a person reads it, not a group";
        String time = b.digital ? hours(b) + " h, every member at once (a file, copied)"
                : hours(b) + " h each, " + n * hours(b) + " reading hours; one copy, so one reader at a time";
        if (b.kind().equals(SKILL)) {
            Character sb = pl.roster.statblock(g.name);
            if (sb == null) return "! " + g.name + " has no statblock";
            String got = learnSkill(sb, b);
            if (got.startsWith("!")) return got;
            b.readBy.add(key);
            pl.roster.putStatblock(g.name, sb);
            pr.save();
            return g.name + ": all " + n + " read " + title + " (" + time + "): the statblock's " + got;
        }
        b.readBy.add(key);
        pr.save();
        String r = pl.roster.pool(g.name, (double) n * xp(b));
        return g.name + ": " + n + (n == 1 ? " member reads " : " members read ") + title + " (" + time + "): +" + n * xp(b) + " XP into the pool"
                + (r.isEmpty() ? "" : "; " + r);
    }

    /**
     * The GM puts a found book on the shelf (TODO 68: the skill and perk books are found, never made; a perk book Tier IV R3-4, 1-3 in
     * the whole game, *"the perks should not be strong from them"*: the GM picks a weak one). Returns what to tell him.
     */
    static String found(Production pr, String title, String kind, String what, int tier, int rarity, boolean digital) {
        String t = title == null ? "" : title.trim();
        if (t.isEmpty()) return "! a book needs a title";
        if (book(pr, t) != null) return "! " + t + " is on the shelf already";
        if (kind.equals(SKILL) && Rules.skillIndex(what) < 0) return "! no skill " + what;
        if (kind.equals(PERK) && !Data.PERKS.containsKey(what)) return "! no perk " + what;
        Book b = new Book();
        b.title = t;
        b.kind = kind;
        if (kind.equals(SKILL)) b.skill = what;
        if (kind.equals(PERK)) b.perk = what;
        b.tier = kind.equals(PERK) ? 4 : Math.max(1, Math.min(4, tier));
        b.rarity = kind.equals(PERK) ? Math.max(3, Math.min(4, rarity)) : Math.max(1, Math.min(4, rarity));
        b.digital = digital;
        b.from = "found";
        pr.library.add(b);
        pr.save();
        return t + " on the base's shelf: " + describe(b);
    }

    /** What a book teaches, for its button. */
    static String describe(Book b) {
        String what = switch (b.kind()) {
            case SKILL -> "a skill book: " + b.skill + " +" + SKILL_BOOK + " (+" + SKILL_BOOK_COMPREHENSION + " with Comprehension) below " + SKILL_CAP[Math.max(1, Math.min(4, b.tier))];
            case PERK -> "a perk book: " + b.perk + " as an extra, its gate met";
            default -> "an XP book: " + xp(b) + " XP to each reader";
        };
        return what + " · Tier " + Rules.roman(b.tier) + (b.rarity > 1 ? " R" + b.rarity : "") + " · " + hours(b) + " h of reading" + (b.digital ? " · a file (a group at once)" : "");
    }

    // ------------------------------------------------------------------ the pages
    static Production pr() { return pl.production; }

    /** The player's page: grab one haul (Actions → The last-minute haul). */
    static void page(Player p) {
        Production pr = pr();
        Pick mine = pr.hauls.get(p.getUniqueId().toString());
        Character c = pl.character(p);
        double cap = carries(c);
        List<Component> lines = new ArrayList<>();
        lines.add(line("Day D: on the way down from the Jihlava shopping centre into the shelter, each player grabs ONE haul for the base"
                + " (once), as much as he carries without slowing down. Its items go into the base's store, the bookshop's XP books onto the base's shelf.", NamedTextColor.GRAY));
        lines.add(line(c.name + " runs with " + Math.round(cap) + " kg at full pace (the marching load: Strength, Athletics, Strong Back); any slower and the door is shut. The first things whole, then as much of the rest as still fits: the amounts below are yours.", NamedTextColor.WHITE));
        lines.add(line(mine == null ? "You have not grabbed yours yet." : "You grabbed: " + name(mine.haul) + ".",
                mine == null ? NamedTextColor.YELLOW : NamedTextColor.GREEN));
        StringJoiner others = new StringJoiner("; ");
        for (Pick k : pr.hauls.values()) others.add(k.player + ": " + name(k.haul));
        if (others.length() > 0) lines.add(line("Grabbed so far: " + others, NamedTextColor.WHITE));
        List<Ui.Btn> b = new ArrayList<>();
        for (Haul h : HAULS.values()) {
            long n = pr.hauls.values().stream().filter(k -> k.haul.equals(h.id)).count();
            b.add(btn(h.name + (n > 0 ? " (" + n + ")" : ""), h.shop + ": " + h.contents(cap) + (h.note.isEmpty() ? "" : " · " + h.note),
                    x -> confirm(x, h.id)));
        }
        if (!pr.library.isEmpty()) b.add(btn("The base's books (" + pr.library.size() + ")", "XP books: read each title once", Hauls::library));
        menu(p, "The last-minute haul", lines, b, Menus::actions);
    }

    static void confirm(Player p, String id) {
        Haul h = HAULS.get(id);
        if (pr().hauls.containsKey(p.getUniqueId().toString())) { say(p, pick(pr(), pl.base, p, id)); page(p); return; }
        ask(p, h.name, h.shop + ": " + h.contents(carries(pl.character(p))) + (h.note.isEmpty() ? "" : ". " + h.note) + ". One haul a player: this is yours?", List.of(),
                btn("Grab it", "into the base's store, once", x -> { say(x, pick(pr(), pl.base, x, id)); page(x); }), Hauls::page);
    }

    /** The base's shelf: each book, who has read it; read it yourself or with a group. */
    static void library(Player p) {
        Production pr = pr();
        Character c = pl.character(p);
        List<Component> lines = new ArrayList<>();
        lines.add(line("Books are knowledge, not items (07 §2): an XP book gives 100 × tier × rarity XP to each reader, once a title a person; "
                + "a group's members each add that much to its pool. A skill book: +5 to its skill (+10 with Comprehension) below its tier's "
                + "cap (I 25, II 50, III 75, IV 100), a group's statblock once all have read it; a perk book: its perk as an extra. "
                + "Reading takes 12 h × the tier.", NamedTextColor.GRAY));
        List<Ui.Btn> b = new ArrayList<>();
        for (Book k : pr.library) {
            boolean read = k.readBy.contains(reader(p, c));
            String gives = switch (k.kind()) { case SKILL -> k.skill + " +" + SKILL_BOOK; case PERK -> k.perk; default -> xp(k) + " XP"; };
            b.add(btn(k.title + (read ? " · read" : " · " + gives), describe(k) + " · brought by " + k.from + " · read by "
                    + (k.readBy.isEmpty() ? "nobody yet" : readers(k)), x -> book(x, k.title)));
        }
        ShelterStory.kept(pl, b);   // TODO 288: the year in the shelter, once it is over
        if (pr.library.isEmpty()) lines.add(line("No books yet.", NamedTextColor.RED));
        menu(p, "The base's books", lines, b, Works::main);
    }

    static String readers(Book k) {
        StringJoiner j = new StringJoiner(", ");
        for (String r : k.readBy) j.add(r.startsWith("group:") ? r.substring(6) + " (a group)" : r.substring(r.lastIndexOf(':') + 1));
        return j.toString();
    }

    static void book(Player p, String title) {
        Production pr = pr();
        Book k = book(pr, title);
        if (k == null) { library(p); return; }
        Character c = pl.character(p);
        List<Component> lines = new ArrayList<>();
        lines.add(line(title + ": " + describe(k) + ".", NamedTextColor.WHITE));
        lines.add(line("Read by " + (k.readBy.isEmpty() ? "nobody yet" : readers(k)) + ".", NamedTextColor.GRAY));
        List<Ui.Btn> b = new ArrayList<>();
        if (!k.readBy.contains(reader(p, c))) b.add(btn("Read it (" + c.name + ")", describe(k), x -> { say(x, read(pr(), x, pl.character(x), title)); library(x); }));
        if (!k.kind().equals(PERK) && ShelterPeople.obeyed(pl, p)) for (Population.Group g : pl.roster.pop.groups)
            if (!k.readBy.contains("group:" + g.name) && pl.roster.pop.members(g.name) > 0)
                b.add(btn(g.name + " reads it", pl.roster.pop.members(g.name) + " members × " + xp(k) + " XP into the pool", x -> { say(x, groupRead(pr(), g.name, title)); library(x); }));
        menu(p, title, lines, b, Hauls::library);
    }

    /** The GM's page: who grabbed what; a pick taken back while all of it is still there. */
    static void gmPage(Player p) {
        Production pr = pr();
        List<Component> lines = new ArrayList<>();
        lines.add(line(pr.hauls.size() + " hauls grabbed · " + pr.library.size() + " books on the shelf", NamedTextColor.WHITE));
        List<Ui.Btn> b = new ArrayList<>();
        for (Map.Entry<String, Pick> e : new ArrayList<>(pr.hauls.entrySet()))
            b.add(btn("Take back: " + e.getValue().player + " · " + name(e.getValue().haul), "only while every item is still in the store and every book unread",
                    x -> { say(x, undo(pr(), pl.base, e.getKey())); gmPage(x); }));
        if (pr.hauls.isEmpty()) lines.add(line("Nobody has grabbed a haul yet (each player: Actions → The last-minute haul).", NamedTextColor.GRAY));
        b.add(btn("A found book onto the shelf", "TODO 68: a skill or perk book the players found (never made), or an XP book", Hauls::foundKind));
        menu(p, "GM · the last-minute hauls", lines, b, Menus::gm);
    }

    /** The GM's found book, step 1: its kind; 2: its skill or perk; 3: its title, tier, rarity and form. */
    static void foundKind(Player p) {
        List<Ui.Btn> b = new ArrayList<>();
        b.add(btn("A skill book", "+5 to one skill below its tier's cap", x -> Menus.pick(x, "The skill book's skill", "Which skill does it teach?",
                Rules.SKILLS.stream().map(Rules.Skill::name).filter(s -> !Rules.DERIVED.containsKey(s)).toList(), s -> s, s -> s,
                (y, s) -> foundForm(y, SKILL, s), Hauls::foundKind)));
        b.add(btn("A perk book", "Tier IV R3-4, 1-3 in the whole game: a weak perk as an extra", x -> Menus.pick(x, "The perk book's perk",
                "A weak one (the perks should not be strong from books)", new ArrayList<>(Data.PERKS.keySet()), s -> s,
                s -> Data.PERKS.get(s).gate(), (y, s) -> foundForm(y, PERK, s), Hauls::foundKind)));
        b.add(btn("An XP book", "100 × tier × rarity XP to each reader", x -> foundForm(x, XP, "")));
        menu(p, "GM · a found book", List.of(line("What kind of book did they find?", NamedTextColor.GRAY)), b, Hauls::gmPage);
    }

    static void foundForm(Player p, String kind, String what) {
        boolean perk = kind.equals(PERK);
        List<Ui.In> in = new ArrayList<>();
        in.add(Ui.In.text("title", Component.text("Title")).maxLength(60).build());
        if (!perk) in.add(Ui.In.numberRange("tier", Component.text("Tier"), 1, 4).step(1).initial(3).build());
        in.add(Ui.In.numberRange("rarity", Component.text("Rarity"), perk ? 3 : 1, 4).step(1).initial(perk ? 3 : 1).build());
        in.add(Ui.In.bool("digital", Component.text("A file on a working device (copied: a group reads it at once)")).initial(false).build());
        ask(p, "GM · a found book" + (what.isEmpty() ? "" : ": " + what), "Its title, tier and rarity" + (perk ? " (a perk book is Tier IV)" : ""), in,
                form("Put it on the shelf", "the base's books", (v, x) -> {
                    int tier = perk ? 4 : Math.round(v.getFloat("tier"));
                    say(x, found(pr(), v.getText("title"), kind, what, tier, Math.round(v.getFloat("rarity")), Boolean.TRUE.equals(v.getBoolean("digital"))));
                    gmPage(x);
                }), Hauls::foundKind);
    }
}
