package cz.lollywood.falloutak;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * TODO 102, THE ACHIEVEMENTS' EFFECTS ON THE SHEET (Marek 12-11: *"Overall, these PJ/player applied things, I like the idea that I/player
 * could switch them on and off as temp skill bonuses/maluses. Would it be possible (based on the selection) add something like that?
 * Also, in many cases there could at least be given a reminder that these effects could apply in that situation."*; 12-13, 19th:
 * *"Please continue with TODO 102, the achievement switches."*). The data, {@code data/achievements.json}, is written by LollyWood-Lore
 * {@code _tools/fallout_achievements_json.py} from the achievements' canon: each holder's accepted and given achievements and the
 * Always a Mortel picks (12-11, once and for good). A character is a holder's when the GM links him ({@code /achievement link}).
 * <ul>
 *   <li><b>a switch</b>: an effect that is a number on skills ([P] the player's, [GM] the GM's): switched on, it is an effect on him
 *   (a skill bonus or malus, the whole list, or one skill the GM picks halved), for its hours or until switched off;</li>
 *   <li><b>a use</b>: an effect the player invokes that is no number (the GM's to play out): the button tells the GM;</li>
 *   <li><b>the plugin's</b> ([A]): applied by itself once built (TODO 114); until then the GM's, and reminded like the others;</li>
 *   <li><b>a reminder</b>: where an effect could apply (a fight's start, a trade, a talk), its holder is told, once a minute at most.</li>
 * </ul>
 */
final class Achievements {
    private Achievements() {}

    /** A switch's numbers: skills ±, every skill ±, one skill halved (the GM's pick); its hours (0: until switched off). */
    record Switch(Map<String, Double> skills, double all, boolean halve, double hours) {}

    /** One effect of a holder: its id, name, where it comes from, + or −, A / P / GM, its text, where it could apply, its switch, built. */
    record Fx(String id, String name, String from, String sign, String use, String text, List<String> remind, Switch sw, boolean built) {
        boolean isSwitch() { return sw != null; }
        String slot() { return "achievement:" + id; }
        String whose() {
            return switch (use) {
                case "GM" -> isSwitch() ? "the GM's switch" : "the GM's";
                case "A" -> built ? "applied by itself" : "the GM's until automatic";
                default -> isSwitch() ? "yours to switch" : "yours to use";
            };
        }
    }

    /** The holders' display names by key; each holder's effects. */
    static final Map<String, String> PEOPLE = new LinkedHashMap<>();
    static final Map<String, List<Fx>> BY = new LinkedHashMap<>();
    /** A switch with no hours lasts until switched off. */
    static final double UNTIL_OFF = 1e9;
    /** A reminder of one situation at most this often a player [mine]. */
    static final long REMIND_MS = 60_000;
    static final Map<String, Long> reminded = new HashMap<>();
    /** The skills a "non-combat" halving may hit (The Death Spell: all but Guns and the hidden one). */
    static final List<String> NON_COMBAT = new ArrayList<>();

    static {
        for (Rules.Skill s : Rules.SKILLS) if (!s.name().equals("Guns") && !Rules.HIDDEN.contains(s.name())) NON_COMBAT.add(s.name());
        try (InputStream in = Achievements.class.getResourceAsStream("/data/achievements.json")) {
            if (in != null) load(JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject());
        } catch (Exception e) {
            throw new IllegalStateException("data/achievements.json: " + e.getMessage(), e);
        }
    }

    static void load(JsonObject o) {
        PEOPLE.clear();
        BY.clear();
        for (Map.Entry<String, JsonElement> p : o.getAsJsonObject("people").entrySet()) PEOPLE.put(p.getKey(), p.getValue().getAsString());
        for (Map.Entry<String, JsonElement> h : o.getAsJsonObject("effects").entrySet()) {
            List<Fx> l = new ArrayList<>();
            for (JsonElement x : h.getValue().getAsJsonArray()) {
                JsonObject e = x.getAsJsonObject();
                Switch sw = null;
                if (e.has("switch")) {
                    JsonObject s = e.getAsJsonObject("switch");
                    Map<String, Double> sk = new LinkedHashMap<>();
                    if (s.has("skills")) for (Map.Entry<String, JsonElement> k : s.getAsJsonObject("skills").entrySet()) sk.put(k.getKey(), k.getValue().getAsDouble());
                    sw = new Switch(sk, s.has("all") ? s.get("all").getAsDouble() : 0, s.has("halve") && s.get("halve").getAsBoolean(), s.has("hours") ? s.get("hours").getAsDouble() : 0);
                }
                List<String> rem = new ArrayList<>();
                e.getAsJsonArray("remind").forEach(r -> rem.add(r.getAsString()));
                l.add(new Fx(e.get("id").getAsString(), e.get("name").getAsString(), e.get("from").getAsString(), e.get("sign").getAsString(),
                        e.get("use").getAsString(), e.get("text").getAsString(), List.copyOf(rem), sw, !e.has("built") || e.get("built").getAsBoolean()));
            }
            BY.put(h.getKey(), List.copyOf(l));
        }
    }

    /** His holder's effects (none until the GM links him). */
    static List<Fx> of(Character c) { return holder(c).isEmpty() ? List.of() : BY.getOrDefault(c.person, List.of()); }

    static Fx find(Character c, String id) { for (Fx f : of(c)) if (f.id().equals(id)) return f; return null; }

    static boolean isOn(Character c, Fx f) { for (Character.Effect e : c.effects) if (e.slot().equals(f.slot())) return true; return false; }

    /** Who may flip it: a [GM] switch only the GM, a [P] one its holder's player or the GM. */
    static boolean mayFlip(Fx f, boolean gm) { return f.isSwitch() && (gm || !f.use().equals("GM")); }

    /** Its numbers as a line: "Rhetorics +15, Sneak +15", "every skill −10", "one skill halved". */
    static String numbers(Fx f) {
        if (!f.isSwitch()) return "";
        List<String> l = new ArrayList<>();
        for (Map.Entry<String, Double> e : f.sw().skills().entrySet()) l.add(e.getKey() + " " + Battle.sign((int) Math.round(e.getValue())));
        if (f.sw().all() != 0) l.add("every skill " + Battle.sign((int) Math.round(f.sw().all())));
        if (f.sw().halve()) l.add("one non-combat skill halved (the GM picks)");
        return String.join(", ", l) + (f.sw().hours() > 0 ? " for " + Math.round(f.sw().hours()) + " h" : ", until switched off");
    }

    /** Switched on: its numbers an effect on him; a halved skill's half taken now as a malus. */
    static String switchOn(Character c, Fx f, String skill) {
        if (!f.isSwitch()) return "! " + f.name() + " is no switch";
        if (f.sw().halve() && (skill == null || !NON_COMBAT.contains(skill))) return "! which non-combat skill?";
        Map<String, Double> other = new LinkedHashMap<>();
        for (Map.Entry<String, Double> e : f.sw().skills().entrySet()) other.merge("skill:" + e.getKey(), e.getValue(), Double::sum);
        if (f.sw().all() != 0) for (Rules.Skill s : Rules.SKILLS) other.merge("skill:" + s.name(), f.sw().all(), Double::sum);
        if (f.sw().halve()) other.merge("skill:" + skill, -Math.floor(c.skill(skill) / 2), Double::sum);
        c.add(new Character.Effect("Achievement: " + f.name() + (f.sw().halve() ? " (" + skill + ")" : ""), "achievement", f.slot(), false, new int[7], other,
                f.sw().hours() > 0 ? f.sw().hours() : UNTIL_OFF, null, 100));
        return f.name() + " is ON: " + (f.sw().halve() ? skill + " halved" + (f.sw().hours() > 0 ? " for " + Math.round(f.sw().hours()) + " h" : "") : numbers(f)) + ".";
    }

    static String switchOff(Character c, Fx f) {
        boolean was = c.effects.removeIf(e -> e.slot().equals(f.slot()));
        return was ? f.name() + " is off." : "! " + f.name() + " was not on";
    }

    /** A use: the GM is told what he invokes (no number of its own). */
    static String use(Player p, Character c, Fx f) {
        Menus.tellGm(p.getName() + " (" + c.name + ") invokes " + f.name() + " [" + f.from() + "]: " + f.text());
        return "You invoke " + f.name() + ": the GM is told.";
    }

    /** Where it could apply now: each of his effects for this situation not already on, once a minute at most. */
    static List<String> reminders(Character c, String situation) {
        List<String> l = new ArrayList<>();
        for (Fx f : of(c)) if (f.remind().contains(situation) && !(f.isSwitch() && isOn(c, f)))
            l.add(f.sign() + (f.sign().isEmpty() ? "" : " ") + f.name() + " (" + f.whose() + "): " + f.text());
        return l;
    }

    static void remind(FalloutakPlugin pl, Player p, String situation) {
        if (pl == null || p == null) return;
        Character c = pl.character(p);
        List<String> l = reminders(c, situation);
        if (l.isEmpty()) return;
        String key = p.getUniqueId() + "|" + situation;
        long now = System.currentTimeMillis();
        Long last = reminded.get(key);
        if (last != null && now - last < REMIND_MS) return;
        reminded.put(key, now);
        p.sendMessage(Component.text("Your achievements could apply here (sheet, Achievements):", NamedTextColor.LIGHT_PURPLE));
        for (String s : l) p.sendMessage(Component.text("  " + s, NamedTextColor.LIGHT_PURPLE));
    }

    // ------------------------------------------------------------------ the sheet's page
    /** His holder's key ("" none; a save from before 0.244.0 has none). */
    static String holder(Character c) { return c == null || c.person == null ? "" : c.person; }

    static Txt.Table table(Character c, int width) {
        Txt.Table t = new Txt.Table(width).title("Achievements", holder(c).isEmpty() ? null : "of " + PEOPLE.getOrDefault(c.person, c.person));
        if (holder(c).isEmpty()) return t.note("No achievements linked to this character (the GM: /achievement link <player> <holder>).");
        for (Fx f : of(c)) {
            boolean on = f.isSwitch() && isOn(c, f);
            String state = f.isSwitch() ? (on ? "ON" : "off") : f.use().equals("A") ? (f.built() ? "auto" : "GM") : "use";
            t.row(Txt.tip(f.from() + "\n" + f.text() + (f.isSwitch() ? "\n" + numbers(f) : ""), f.whose()),
                    Txt.c((f.sign().isEmpty() ? "  " : f.sign() + " ") + f.name(), f.sign().equals("-") ? NamedTextColor.RED : f.sign().equals("+") ? NamedTextColor.GREEN : NamedTextColor.WHITE),
                    Txt.c(f.whose(), NamedTextColor.GRAY), Txt.r(state, on ? NamedTextColor.GOLD : NamedTextColor.WHITE));
        }
        return t.note("Hover a row for its text. Switches and uses are the buttons below; [A] ones the plugin applies by itself once built, until then the GM.");
    }

    /** The page's buttons: a switch per [P] (and for the GM per [GM]) effect, a use per [P] effect that is no number. */
    static List<Ui.Btn> buttons(Player viewer, Character c, Runnable reopen) {
        boolean gm = viewer.hasPermission("falloutak.gm");
        List<Ui.Btn> b = new ArrayList<>();
        for (Fx f : of(c)) {
            if (mayFlip(f, gm)) {
                boolean on = isOn(c, f);
                b.add(Menus.btn((on ? "Off: " : "On: ") + f.name(), numbers(f), x -> {
                    if (on) Menus.say(x, switchOff(c, f));
                    else if (f.sw().halve()) { halvePick(x, c, f, reopen); return; }
                    else Menus.say(x, switchOn(c, f, null));
                    Menus.tellGm(x.getName() + ": " + c.name + "'s " + f.name() + (on ? " off" : " on"));
                    reopen.run();
                }));
            } else if (f.use().equals("P") && !f.isSwitch()) b.add(Menus.btn("Use: " + f.name(), f.text(), x -> { Menus.say(x, use(x, c, f)); reopen.run(); }));
        }
        return b;
    }

    /** The GM picks the skill a halving hits. */
    static void halvePick(Player gm, Character c, Fx f, Runnable reopen) {
        List<Ui.Btn> b = new ArrayList<>();
        for (String s : NON_COMBAT)
            b.add(Menus.btn(s + " (" + Math.round(c.skill(s)) + ")", "halved for " + Math.round(f.sw().hours()) + " h", x -> {
                Menus.say(x, switchOn(c, f, s));
                Menus.tellGm(x.getName() + ": " + c.name + "'s " + f.name() + " on (" + s + ")");
                reopen.run();
            }));
        Menus.menu(gm, f.name() + ": which skill?", List.of(Menus.line(f.text(), NamedTextColor.GOLD)), b, x -> reopen.run());
    }

    // ------------------------------------------------------------------ /achievement (the GM)
    static String command(FalloutakPlugin pl, String[] a) {
        String sub = a.length > 0 ? a[0].toLowerCase(Locale.ROOT) : "";
        switch (sub) {
            case "link" -> {
                if (a.length < 3) return "! /achievement link <player> <holder: " + String.join(", ", PEOPLE.keySet()) + ">";
                Player p = Bukkit.getPlayerExact(a[1]);
                if (p == null) return "! " + a[1] + " is not on line";
                String h = a[2].toLowerCase(Locale.ROOT);
                if (!BY.containsKey(h)) return "! no holder " + h + " (" + String.join(", ", PEOPLE.keySet()) + ")";
                Character c = pl.character(p);
                c.person = h;
                pl.save(p.getUniqueId());
                return c.name + " (" + p.getName() + ") holds " + PEOPLE.get(h) + "'s achievements: " + of(c).size() + " effects";
            }
            case "unlink" -> {
                Player p = a.length > 1 ? Bukkit.getPlayerExact(a[1]) : null;
                if (p == null) return "! /achievement unlink <player on line>";
                Character c = pl.character(p);
                for (Fx f : of(c)) c.effects.removeIf(e -> e.slot().equals(f.slot()));
                c.person = "";
                pl.save(p.getUniqueId());
                return c.name + " holds no achievements now";
            }
            default -> {
                List<String> l = new ArrayList<>();
                for (Player p : Bukkit.getOnlinePlayers()) { Character c = pl.character(p); if (!holder(c).isEmpty()) l.add(p.getName() + " = " + PEOPLE.getOrDefault(c.person, c.person)); }
                return "/achievement link <player> <holder> · unlink <player>; holders: " + String.join(", ", PEOPLE.keySet())
                        + (l.isEmpty() ? "; nobody linked on line" : "; linked: " + String.join(", ", l));
            }
        }
    }

    static void forget(UUID player) { reminded.keySet().removeIf(k -> k.startsWith(player + "|")); }
}
