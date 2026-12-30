package cz.lollywood.falloutak;

import io.papermc.paper.dialog.DialogResponseView;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.inventory.ItemStack;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * WHAT THE PLAYERS DID, WRITTEN DOWN (Marek 12-28, the 236th: *"it must be possible to find out what players did from the log. So that we do not have the same issue like in Roll20."*).
 * One file a day, {@code plugins/Falloutak/log/2048-12-28.txt}, a line a thing: the time, who, what. In it go every button a player presses (its page, what he typed), every line the
 * game told him (a hit's whole reckoning, a refusal), what the GM was told, what he took out of a chest or a body and put in, dropped or picked up, what he typed, who came and left.
 * Of a fight (the 237th: *"please, also log the actions in battle, if they do not count already"*): besides what it tells, what each action cost and where he stood, where he walked, what the action bar
 * said, how his turn ended, where the others went ({@link Battle}, {@link Tape}). Not in it: the way back, pages only looked at. The GM reads it in his menu (by day, by words) or opens the file.
 */
final class Log implements Listener {
    /** Where the files are; null (the tests): nothing is written, {@link #LAST} still keeps the lines. */
    static Path dir;
    static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");
    /** The newest lines, for the tests; lines a page of the GM's; the labels that are only the way back. */
    static final List<String> LAST = new ArrayList<>();
    static final int KEEP = 400, PAGE = 40, LONGEST = 900;
    private static final Set<String> WAYS = Set.of("Back", "Close", "Filter");
    private static final StringBuilder waiting = new StringBuilder();
    /** What was told last and to whom: the same words to a whole party are one line. */
    private static String told = "";
    private static final Set<String> hearers = new LinkedHashSet<>();
    /** What each player carried when he opened a chest. */
    private static final Map<UUID, Map<String, Integer>> before = new HashMap<>();

    static String who(Player p) {
        Character c = Menus.pl == null ? null : Menus.pl.characters.get(p.getUniqueId());
        return p.getName() + (c == null || c.name == null || c.name.isBlank() ? "" : " (" + c.name + ")");
    }

    static String plain(Component c) { return PlainTextComponentSerializer.plainText().serialize(c); }

    /** A line: who did or heard what. */
    static synchronized void write(String who, String what) { hush(); line(who, what); }

    private static void line(String who, String what) {
        String w = what.replace('\n', ' ').strip();
        if (w.isEmpty()) return;
        String l = LocalTime.now().format(TIME) + " | " + who + " | " + (w.length() > LONGEST ? w.substring(0, LONGEST) + " …" : w);
        LAST.add(l);
        if (LAST.size() > KEEP) LAST.remove(0);
        if (dir != null) waiting.append(l).append('\n');
    }

    /** The words told last go down, with everybody who heard them. */
    private static void hush() {
        if (told.isEmpty()) return;
        String t = told, h = String.join(", ", hearers);
        told = "";
        hearers.clear();
        line(h, "← " + t);
    }

    /** The words on the action bar in a fight: what was not told him in the chat at the same moment, and not twice the same. */
    static synchronized void bar(Player p, String text) {
        String w = who(p);
        if (toldAt == tick() || text.equals(bars.put(w, text))) return;
        write(w, "← (bar) " + text);
    }

    private static final Map<String, String> bars = new HashMap<>();
    private static int toldAt = -1;

    private static int tick() { return Battle.orElse(org.bukkit.Bukkit::getCurrentTick, () -> 0); }

    static synchronized void hears(String who, String text) {
        String t = text.replace('\n', ' ').strip();
        if (t.isEmpty()) return;
        toldAt = tick();
        if (!t.equals(told)) { hush(); told = t; }
        hearers.add(who);
    }

    /** A message to somebody, and into the log when he is a player. */
    static void send(CommandSender to, Component c) {
        if (to instanceof Player p) { hears(who(p), plain(c)); Tape.said(plain(c)); }
        to.sendMessage(c);
    }

    static void send(CommandSender to, String s) {
        if (to instanceof Player p) hears(who(p), s);
        to.sendMessage(s);
    }

    /** A button pressed, on which page, and what stood in the page's inputs. */
    static void press(Player p, Ui.Page pg, Ui.Btn b, DialogResponseView v) {
        if (WAYS.contains(b.label())) return;
        StringBuilder in = new StringBuilder();
        for (Ui.In i : pg.inputs()) {
            Object x = v == null ? null : switch (i.kind()) { case RANGE -> v.getFloat(i.key()); case BOOL -> v.getBoolean(i.key()); default -> v.getText(i.key()); };
            if (x != null && !x.toString().isBlank()) in.append(in.isEmpty() ? " [" : "; ").append(plain(i.label())).append(": ").append(x instanceof Float f ? Txt.f(f) : x);
        }
        write(who(p), "presses \"" + b.label() + "\" on \"" + pg.title() + "\"" + (in.isEmpty() ? "" : in + "]"));
    }

    // ------------------------------------------------------------------ the files
    /** Reading a day's file (12 MB after a day of bots) from a disk that slept held the whole server ten seconds (12-30): the page reads it off the game's own thread ({@code away}) and shows it back on it ({@code home}). The tests do both at once. */
    static java.util.function.Consumer<Runnable> away = Runnable::run, home = Runnable::run;
    private static final Object DISK = new Object();

    /** What waits goes to the day's file; the disk holds up only whoever writes to it, never {@link #write}. */
    static void flush() {
        synchronized (DISK) {
            String out;
            synchronized (Log.class) {
                hush();
                if (dir == null || waiting.isEmpty()) return;
                out = waiting.toString();
                waiting.setLength(0);
            }
            try {
                Files.createDirectories(dir);
                Files.writeString(dir.resolve(LocalDate.now() + ".txt"), out, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } catch (IOException e) {
                synchronized (Log.class) { if (waiting.length() + out.length() < 5_000_000) waiting.insert(0, out); }   // a full disk must not fill the memory too
            }
        }
    }

    /** The days there are, the newest first. */
    static List<String> days() {
        List<String> l = new ArrayList<>();
        if (dir == null || !Files.isDirectory(dir)) return l;
        try (var s = Files.list(dir)) { s.map(f -> f.getFileName().toString()).filter(f -> f.endsWith(".txt")).map(f -> f.substring(0, f.length() - 4)).sorted(java.util.Comparator.reverseOrder()).forEach(l::add); }
        catch (IOException ignored) { }
        return l;
    }

    /** The day's lines with every one of these words in them. */
    static List<String> read(String day, String words) {
        flush();
        List<String> all;
        try { all = dir == null ? new ArrayList<>(LAST) : Files.readAllLines(dir.resolve(day + ".txt"), StandardCharsets.UTF_8); }
        catch (IOException e) { return List.of(); }
        return find(all, words);
    }

    static List<String> find(List<String> lines, String words) {
        String[] w = words == null || words.isBlank() ? new String[0] : words.toLowerCase(Locale.ROOT).trim().split("\\s+");
        List<String> l = new ArrayList<>();
        for (String s : lines) {
            String t = s.toLowerCase(Locale.ROOT);
            boolean ok = true;
            for (String x : w) if (!t.contains(x)) { ok = false; break; }
            if (ok) l.add(s);
        }
        return l;
    }

    // ------------------------------------------------------------------ the GM's page
    static void page(Player g) { page(g, "", "", 0); }

    /** The newest first; {@code from}: how many of the newest are skipped. */
    static void page(Player g, String day, String words, int from) {
        if (!g.hasPermission("falloutak.gm")) return;
        away.accept(() -> {
            List<String> days = days();
            String d = !day.isEmpty() ? day : days.isEmpty() ? LocalDate.now().toString() : days.get(0);
            List<String> l = read(d, words);
            home.accept(() -> { if (g.isOnline()) show(g, d, words, from, l, days); });
        });
    }

    private static void show(Player g, String day, String words, int from, List<String> l, List<String> days) {
        int end = Math.max(0, l.size() - from), start = Math.max(0, end - PAGE);
        List<Component> body = new ArrayList<>();
        body.add(Menus.line(day + ": " + l.size() + " lines" + (words.isBlank() ? "" : " with \"" + words.trim() + "\"") + (l.isEmpty() ? "" : ", here " + (start + 1) + " to " + end), NamedTextColor.GOLD));
        for (String s : l.subList(start, end)) body.add(Menus.line(s, s.contains("| ← ") ? NamedTextColor.GRAY : NamedTextColor.WHITE));
        List<Ui.Btn> b = new ArrayList<>();
        b.add(Menus.form("Search", "only the lines with all these words: a name, a thing, a time", (v, x) -> page(x, day, v.getText("w") == null ? "" : v.getText("w"), 0)));
        if (start > 0) b.add(Menus.btn("Earlier", "the " + PAGE + " before these", x -> page(x, day, words, from + PAGE)));
        if (from > 0) b.add(Menus.btn("Later", "the " + PAGE + " after these", x -> page(x, day, words, Math.max(0, from - PAGE))));
        b.add(Menus.btn("Another day", "one file a day", x -> Menus.pick(x, "The log: which day?", "plugins/Falloutak/log, one file a day", days, d -> d, d -> d + ".txt", (y, d) -> page(y, d, words, 0), y -> page(y, day, words, from))));
        Menus.menu(g, "The log: what they did", body, List.of(Ui.In.text("w", Component.text("Words to look for")).initial(words).maxLength(60).build()), b, Menus::gm, 2);
    }

    // ------------------------------------------------------------------ what the pages do not see
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCommand(org.bukkit.event.player.PlayerCommandPreprocessEvent e) { write(who(e.getPlayer()), "types " + e.getMessage()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onChat(io.papermc.paper.event.player.AsyncChatEvent e) { write(who(e.getPlayer()), "says: " + plain(e.message())); }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(org.bukkit.event.player.PlayerJoinEvent e) { write(e.getPlayer().getName(), "comes in"); }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(org.bukkit.event.player.PlayerQuitEvent e) { write(who(e.getPlayer()), "leaves"); before.remove(e.getPlayer().getUniqueId()); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDrop(org.bukkit.event.player.PlayerDropItemEvent e) { write(who(e.getPlayer()), "drops " + of(e.getItemDrop().getItemStack()) + at(e.getPlayer())); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPickup(org.bukkit.event.entity.EntityPickupItemEvent e) { if (e.getEntity() instanceof Player p) write(who(p), "picks up " + of(e.getItem().getItemStack()) + at(p)); }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onOpen(org.bukkit.event.inventory.InventoryOpenEvent e) { if (e.getPlayer() instanceof Player p) before.put(p.getUniqueId(), carried(p)); }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClose(org.bukkit.event.inventory.InventoryCloseEvent e) {
        if (!(e.getPlayer() instanceof Player p)) return;
        Map<String, Integer> b = before.remove(p.getUniqueId());
        String d = b == null ? "" : difference(b, carried(p));
        if (!d.isEmpty()) write(who(p), "at " + plain(e.getView().title()) + ": " + d + at(p));
    }

    static String at(Player p) { return " (" + p.getWorld().getName() + " " + spot(p.getLocation()) + ")"; }

    static String spot(org.bukkit.Location l) { return l.getBlockX() + " " + l.getBlockY() + " " + l.getBlockZ(); }

    static String of(ItemStack it) { return it.getAmount() + " × " + name(it); }

    static String name(ItemStack it) {
        String id = Items.id(it);
        return id != null ? Items.title(id) : it.getType().name().toLowerCase(Locale.ROOT).replace('_', ' ');
    }

    static Map<String, Integer> carried(Player p) {
        Map<String, Integer> m = new TreeMap<>();
        for (ItemStack it : p.getInventory().getContents()) if (it != null && !it.getType().isAir()) m.merge(name(it), it.getAmount(), Integer::sum);
        ItemStack cur = p.getItemOnCursor();
        if (cur != null && !cur.getType().isAir()) m.merge(name(cur), cur.getAmount(), Integer::sum);
        return m;
    }

    /** "took 2 × Stimpak, left 1 × Knife"; "" when nothing changed hands. */
    static String difference(Map<String, Integer> was, Map<String, Integer> is) {
        List<String> took = new ArrayList<>(), left = new ArrayList<>();
        Set<String> all = new java.util.TreeSet<>(was.keySet());
        all.addAll(is.keySet());
        for (String k : all) {
            int d = is.getOrDefault(k, 0) - was.getOrDefault(k, 0);
            if (d > 0) took.add(d + " × " + k); else if (d < 0) left.add(-d + " × " + k);
        }
        return (took.isEmpty() ? "" : "took " + String.join(", ", took)) + (took.isEmpty() || left.isEmpty() ? "" : "; ") + (left.isEmpty() ? "" : "left " + String.join(", ", left));
    }
}
