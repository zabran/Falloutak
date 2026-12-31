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
 *   <li><b>the plugin's</b> ([A]): applied by itself (TODO 114: the hooks below, each where its rule acts; what the plugin cannot see,
 *   the GM's: the skill books Photographic Memory's +7 waits for);</li>
 *   <li><b>the sessions</b> (Marek 12-13, 21st: *"could we base it on us getting into the fallouťák mode that day?"*): a real day counts
 *   once the GM opens /gm with a player's character on line; The Death Spell is ready every {@value #DEATH_SPELL_EVERY} (the GM told);</li>
 *   <li><b>a reminder</b>: where an effect could apply (a fight's start, a trade, a talk; a party member down; a fight among bystanders),
 *   its holder AND the GM are told (Marek 12-13, 20th: *"could you add some notification for me and Spoke when it could be situation that
 *   I/he could use them?"*), once a minute at most a situation.</li>
 * </ul>
 */
final class Achievements {
    private Achievements() {}

    /** A switch's numbers: skills ±, every skill ±, one skill halved (the GM's pick); its hours (0: until switched off); an effect's other keys ("to_hit"). */
    record Switch(Map<String, Double> skills, double all, boolean halve, double hours, Map<String, Double> other) {}

    /** One effect of a holder: its id, name, where it comes from, + or −, A / P / GM, its text, where it could apply, its switch, built, how often ("session", "game", ""). */
    record Fx(String id, String name, String from, String sign, String use, String text, List<String> remind, Switch sw, boolean built, String limit) {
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
    /** The situations the plugin sees, in words. */
    static final Map<String, String> SITUATIONS = Map.of("fight", "a fight starts", "trade", "a trade", "talk", "a talk",
            "ally-down", "one of the party is down", "civilians", "a fight among bystanders");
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
                    Map<String, Double> ot = new LinkedHashMap<>();
                    if (s.has("other")) for (Map.Entry<String, JsonElement> k : s.getAsJsonObject("other").entrySet()) ot.put(k.getKey(), k.getValue().getAsDouble());
                    sw = new Switch(sk, s.has("all") ? s.get("all").getAsDouble() : 0, s.has("halve") && s.get("halve").getAsBoolean(), s.has("hours") ? s.get("hours").getAsDouble() : 0, ot);
                }
                List<String> rem = new ArrayList<>();
                e.getAsJsonArray("remind").forEach(r -> rem.add(r.getAsString()));
                l.add(new Fx(e.get("id").getAsString(), e.get("name").getAsString(), e.get("from").getAsString(), e.get("sign").getAsString(),
                        e.get("use").getAsString(), e.get("text").getAsString(), List.copyOf(rem), sw, !e.has("built") || e.get("built").getAsBoolean(), e.has("limit") ? e.get("limit").getAsString() : ""));
            }
            BY.put(h.getKey(), List.copyOf(l));
        }
    }

    /** His holder's effects (none until the GM links him). */
    static List<Fx> of(Character c) { return holder(c).isEmpty() ? List.of() : BY.getOrDefault(c.person, List.of()); }

    /** Does he hold this effect (by its name): the hooks of the [A] ones (TODO 114). */
    static boolean has(Character c, String name) { for (Fx f : of(c)) if (f.name().equals(name)) return true; return false; }

    static Fx find(Character c, String id) { for (Fx f : of(c)) if (f.id().equals(id)) return f; return null; }

    static boolean isOn(Character c, Fx f) { for (Character.Effect e : c.effects) if (e.slot().equals(f.slot())) return true; return false; }

    /** Who may flip it: a [GM] switch only the GM, a [P] one its holder's player or the GM. */
    static boolean mayFlip(Fx f, boolean gm) { return f.isSwitch() && (gm || !f.use().equals("GM")); }

    /** Its numbers as a line: "Rhetorics +15, Sneak +15", "every skill −10", "one skill halved". */
    static String numbers(Fx f) {
        if (!f.isSwitch()) return "";
        List<String> l = new ArrayList<>();
        for (Map.Entry<String, Double> e : f.sw().skills().entrySet()) l.add(e.getKey() + " " + Battle.sign((int) Math.round(e.getValue())));
        for (Map.Entry<String, Double> e : f.sw().other().entrySet()) l.add(OTHER.getOrDefault(e.getKey(), e.getKey()) + " " + Battle.sign((int) Math.round(e.getValue())));
        if (f.sw().all() != 0) l.add("every skill " + Battle.sign((int) Math.round(f.sw().all())));
        if (f.sw().halve()) l.add("one non-combat skill halved (the GM picks)");
        return String.join(", ", l) + (f.sw().hours() > 0 ? " for " + Math.round(f.sw().hours()) + " h" : ", until switched off");
    }

    /** An effect's other keys in words. */
    static final Map<String, String> OTHER = Map.of("to_hit", "to hit", Laurels.QUIET, "research and production");

    /** Switched on: its numbers an effect on him; a halved skill's half taken now as a malus. */
    static String switchOn(Character c, Fx f, String skill) {
        if (!f.isSwitch()) return "! " + f.name() + " is no switch";
        if (f.sw().halve() && (skill == null || !NON_COMBAT.contains(skill))) return "! which non-combat skill?";
        if (f.name().equals(DEATH_SPELL)) c.deathSpellAt = sessions.count;   // its ten sessions count from here
        Laurels.only(c, f);   // Mad Morik or Quiet Morik, never both
        Map<String, Double> other = new LinkedHashMap<>(f.sw().other());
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

    /** A use: the GM is told what he invokes (no number of its own, or its own by {@link Laurels#use}); one a session or a game counted. */
    static String use(Player p, Character c, Fx f) {
        String spent = Laurels.spent(c, f);
        if (!spent.isEmpty()) return "! " + spent;
        String did = Laurels.use(c, f);
        if (did.startsWith("!")) return did;
        Laurels.count(c, f);
        Menus.tellGm(p.getName() + " (" + c.name + ") invokes " + f.name() + " [" + f.from() + "]: " + f.text() + (did.isEmpty() ? "" : " → " + did));
        return did.isEmpty() ? "You invoke " + f.name() + ": the GM is told." : f.name() + ": " + did;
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
        Log.send(p, Component.text("Your achievements could apply here (sheet, Achievements):", NamedTextColor.LIGHT_PURPLE));
        for (String s : l) Log.send(p, Component.text("  " + s, NamedTextColor.LIGHT_PURPLE));
        List<String> names = new ArrayList<>();
        for (Fx f : of(c)) if (f.remind().contains(situation) && !(f.isSwitch() && isOn(c, f))) names.add(f.name() + (f.use().equals("GM") ? " (your switch)" : f.use().equals("A") ? (f.built() ? " (applied by itself)" : " (yours until automatic)") : ""));
        Menus.tellGm(p.getName() + " (" + c.name + "): " + SITUATIONS.getOrDefault(situation, situation) + ", could apply: " + String.join(", ", names));
    }

    // ------------------------------------------------------------------ TODO 114: the [A] picks applied by the plugin
    /** The [A] picks that are numbers on him: a permanent effect while he holds them. */
    static final Map<String, Map<String, Double>> FIXED = Map.of(
            "Poisoned at Nine", Map.of("poison_res", -10.0),   // −10 % poison resistance
            "Dreamer", Map.of("sequence", -3.0),               // −3 Initiative
            "Shock", Map.of("pain_felt", 10.0));               // his Pain counts 10 higher
    static final String A_SLOT = "achievement-a:";

    /** His fixed [A] picks as permanent effects, and none he no longer holds (a link, an unlink, a load). */
    static void sync(Character c) {
        if (c == null) return;
        c.effects.removeIf(e -> e.slot().startsWith(A_SLOT) && FIXED.containsKey(e.slot().substring(A_SLOT.length())) && !has(c, e.slot().substring(A_SLOT.length())));
        for (Map.Entry<String, Map<String, Double>> e : FIXED.entrySet())
            if (has(c, e.getKey()) && c.effects.stream().noneMatch(x -> x.slot().equals(A_SLOT + e.getKey())))
                c.add(new Character.Effect("Achievement: " + e.getKey(), "achievement", A_SLOT + e.getKey(), true, new int[7], new LinkedHashMap<>(e.getValue()), 0, null, 100));
        glassesSync(c);
        Laurels.sync(c);
    }

    /** Charismatic: +10 Rhetorics at a first meeting with a kind of people; The Orc Question: +15 with a hostile faction (−20 to −49); for everybody
     *  10 a band of their reputation as he meets it (RULED 11-29, TODO 53: {@link Standing#rhetorics}). */
    static int talkBonus(Character c, String kind) {
        int b = Standing.rhetorics(c, kind) + Music.bonus(c) + Laurels.talk(c, kind) + Feats.appeal(c, kind) + Peoples.taste(c, kind) + Peoples.bluff(c, kind) + Peoples.eased(kind);
        if (has(c, "Charismatic") && !c.metKinds.contains(kind)) b += 10;
        if (has(c, "The Orc Question") && Reputation.bandOf(kind) == Reputation.Band.HOSTILE) b += 15;
        return b;
    }

    /** After a talk: he has met them (Charismatic's first meeting is over). */
    static void met(Character c, String kind) { if (c != null && !c.metKinds.contains(kind)) c.metKinds.add(kind); }

    /** Twelve Villages: +10 Rhetorics and Leadership to recruit people into his group. */
    static int recruitBonus(Character c) { return (has(c, "Twelve Villages") ? 10 : 0) + (c.hasPerk("Magnetic Personality") ? 20 : 0) + Laurels.recruit(c); }

    /** Genius Child: +2 skill points a level up to level 5. */
    static int levelPoints(Character c, int level) { return level <= 5 && has(c, "Genius Child") ? 2 : 0; }

    /** Burning Trousers: fire and explosions deal him 10 % more. */
    static int burning(Character c, int dmg) { return dmg > 0 && has(c, "Burning Trousers") ? (int) Math.round(dmg * 1.1) : dmg; }

    /** Out of Toilet Paper: away from the base, +5 % to catch dysentery or food poisoning. */
    static double gut(Character c, String disease, double pct) {
        return has(c, "Out of Toilet Paper") && (disease.equals("Dysentery") || disease.equals("Food poisoning")) && awayFromBase() ? pct + 5 : pct;
    }

    /** Is the party away from its base (more than a kilometre from its place on the world map)? Unknown: no. */
    static boolean awayFromBase() {
        if (Travel.map == null || Double.isNaN(Travel.pi) || Double.isNaN(Travel.pj)) return false;
        WorldMap.Place h = Crews.home();
        return h != null && Travel.map.km(Travel.pi, Travel.pj, h.i() + 0.5, h.j() + 0.5) > 1.0;
    }

    /** Does he not perceive an attacker at {@code from}: behind him (over 120° off his facing), in the dark, or an ambush's first round. */
    static boolean unperceived(Player p, Battle.State s, org.bukkit.Location from) {
        if (Math.abs(Rules.bearing(s.faceYaw, p.getLocation().getX(), p.getLocation().getZ(), from.getX(), from.getZ())) > 120) return true;
        if (s.fight != null && s.fight.enemiesFirst && s.fight.round == 1) return true;
        return Battle.orElse(() -> from.getBlock().getLightLevel() <= 3, () -> false);
    }

    /**
     * A crit on him: Dragon-Blood Tattoo makes the first in each fight a plain hit; Axe in the Back makes one from an attacker he does not
     * perceive one degree worse. Returns the degree (0: a plain hit).
     */
    static int critOn(Character c, Battle.State s, int deg, boolean unseen, StringBuilder log) {
        if (deg <= 0 || c == null) return deg;
        if (has(c, "Dragon-Blood Tattoo") && !s.tattooUsed) {
            s.tattooUsed = true;
            log.append(" The dragon-blood tattoo: the crit is a plain hit.");
            return 0;
        }
        if (unseen && has(c, "Axe in the Back")) { log.append(" Axe in the Back: from where you did not see it, one degree worse."); return Math.min(CRIT_MAX, deg + 1); }
        return deg;
    }

    /** The crits' highest degree. */
    static final int CRIT_MAX = 6;
    static final String GLASSES = A_SLOT + "glasses-broken";

    /**
     * Glasses: a crit to his head breaks the pair he wears (the item is gone); without a pair on, −15 to shoot and to spot (Marek 12-13,
     * 22nd: *"it makes sense to make glasses an item that characters could bring and craft"*; *"yes, it should be an item"*).
     */
    static String glasses(Player p, Character c, boolean crit, Rules.Part part) {
        if (!crit || part != Rules.Part.HEAD || !has(c, "Glasses") || !c.wearing.contains(GLASSES_ITEM)) return "";
        c.wearing.remove(GLASSES_ITEM);
        if (p != null) Items.take(p, "gear:" + GLASSES_ITEM);
        glassesSync(c);
        return " Your glasses break: Guns and Survival (spotting) −15 until you put on another pair (Actions; Grind glasses at a Workbench II).";
    }

    static final String GLASSES_ITEM = "Glasses";

    /** The Glasses pick's −15 while he wears no pair (a link, a load, putting them on or off, a break). */
    static void glassesSync(Character c) {
        if (c == null) return;
        boolean need = has(c, "Glasses") && !c.wearing.contains(GLASSES_ITEM), on = c.effects.stream().anyMatch(e -> e.slot().equals(GLASSES));
        if (need && !on) c.add(new Character.Effect("No glasses", "achievement", GLASSES, false, new int[7],
                new LinkedHashMap<>(Map.of("skill:Guns", -15.0, "skill:Survival", -15.0)), UNTIL_OFF, null, 100));
        if (!need && on) c.effects.removeIf(e -> e.slot().equals(GLASSES));
    }

    /** Stun Gun up the Sleeve: a small weapon (a made one of 1.5 kg or less) drawn from the pack, 0 AP once a fight. */
    static boolean smallWeapon(org.bukkit.inventory.ItemStack it) {
        String id = Items.id(it);
        Production.Design d = id == null ? null : Items.made(id);
        return d != null && (d.group.equals("Melee weapons") || d.group.equals("Ranged weapons")) && Items.kg(id) <= 1.5;
    }

    static final String ALL_TOO_EASY = A_SLOT + "all-too-easy";

    /** All Too Easy: while his side has more dead than the enemy in a fight, −5 to every skill; off when it is not so or the fight ends. */
    static void allTooEasy(Character c, int oursDead, int theirsDead) {
        if (c == null || !has(c, "All Too Easy")) return;
        boolean on = c.effects.stream().anyMatch(e -> e.slot().equals(ALL_TOO_EASY));
        if (oursDead > theirsDead && !on) {
            Map<String, Double> other = new LinkedHashMap<>();
            for (Rules.Skill s : Rules.SKILLS) other.put("skill:" + s.name(), -5.0);
            c.add(new Character.Effect("All Too Easy (more of his side dead)", "achievement", ALL_TOO_EASY, false, new int[7], other, UNTIL_OFF, null, 100));
        } else if (oursDead <= theirsDead && on) c.effects.removeIf(e -> e.slot().equals(ALL_TOO_EASY));
    }

    static void fightOver(Character c) {
        if (c == null) return;
        c.effects.removeIf(e -> e.slot().equals(ALL_TOO_EASY));
        if (Menus.pl != null && has(c, "Megakills: 6678")) saveSessions(Menus.pl);
    }

    /** Students in Temptation: half XP from a random encounter's fight with people he could talk to or a creature that did not attack. */
    static boolean halfXp(Character c, boolean negotiable) { return negotiable && has(c, "Students in Temptation"); }

    /** Photographic Memory: a book read in half the time (+7 instead of +5 a skill book when they are built, TODO 68). */
    static int readingHours(Character c, int hours) { return has(c, "Photographic Memory") ? (hours + 1) / 2 : hours; }

    /**
     * Research Swap: +10 to his science on a research job he shares with another (a PC or a group's person), in EVERY part (Marek 12-13,
     * 22nd: *"it should count to checks as well. I mean, all the the achievements we already estabilished count towards both checks and
     * rolls. And yes, every research part should count here."*): the gates, the theory's and the experiments' hours, the weekly
     * inspiration roll, the prototype's test.
     */
    static double swapBonus(Production.Worker w, java.util.Collection<Production.Worker> with) {
        if (w == null || !w.id().startsWith("pc:") || w.sheet() == null || !has(w.sheet(), "Research Swap")) return 0;
        for (Production.Worker o : with) if (o != null && !o.id().equals(w.id())) return 10;
        return 0;
    }

    /** The crew's Research Swap: +10 when one of them holds it and shares the job. */
    static double researchBonus(List<Production.Worker> crew) {
        for (Production.Worker w : crew) if (swapBonus(w, crew) > 0) return 10;
        return 0;
    }

    // ------------------------------------------------------------------ the sheet's page
    /** His holder's key ("" none; a save from before 0.244.0 has none). */
    static String holder(Character c) { return c == null || c.person == null ? "" : c.person; }

    static Txt.Table table(Character c, int width) {
        Txt.Table t = new Txt.Table(width).title("Achievements", holder(c).isEmpty() ? null : "of " + PEOPLE.getOrDefault(c.person, c.person));
        if (holder(c).isEmpty()) return t.note("No achievements linked to this character (the GM: /achievement link <player> <holder>).");
        for (Fx f : of(c)) {
            boolean on = f.isSwitch() && isOn(c, f);
            String state = !Laurels.state(c, f).isEmpty() ? Laurels.state(c, f) : f.isSwitch() ? (on ? "ON" : f.name().equals(DEATH_SPELL) ? (deathSpellReady(c) ? "ready" : "in " + (DEATH_SPELL_EVERY - since(c))) : "off")
                    : f.use().equals("A") ? (f.built() ? "auto" : "GM") : "use";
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
            } else if (Laurels.buttons(viewer, c, f, reopen, b)) continue;
            else if (f.use().equals("P") && !f.isSwitch() && Laurels.spent(c, f).isEmpty()) b.add(Menus.btn("Use: " + f.name(), f.text(), x -> { Menus.say(x, use(x, c, f)); reopen.run(); }));
        }
        if (gm) Laurels.gmButtons(c, reopen, b);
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
        List<net.kyori.adventure.text.Component> lines = new ArrayList<>(List.of(Menus.line(f.text(), NamedTextColor.GOLD)));
        if (f.name().equals(DEATH_SPELL)) lines.add(Menus.line("Sessions since its last use: " + since(c) + " of " + DEATH_SPELL_EVERY
                + (deathSpellReady(c) ? " (ready)" : " (not yet)"), deathSpellReady(c) ? NamedTextColor.GREEN : NamedTextColor.YELLOW));
        Menus.menu(gm, f.name() + ": which skill?", lines, b, x -> reopen.run());
    }

    // ------------------------------------------------------------------ the sessions (the Death Spell's count)
    /** The sessions played so far and the day the last one was counted (the server's {@code sessions.json}). */
    static final class Sessions {
        int count;
        String day = "";
        /** What was used, "holder|id" → the session it was in (once a session, once a game: {@link Laurels#spent}). */
        Map<String, Integer> used = new HashMap<>();
        /** Whom each holder laid low in this game (Megakills). */
        Map<String, Integer> kills = new HashMap<>();
        /** The 236th: what waits for the GM ({@link Asks}); the old rule that holds and its session ({@link Capers#RULES}); whom Maxie's holder backs. */
        List<Asks.Ask> asks = new ArrayList<>();
        int askNext, ruleSession = -1;
        String rule = "";
        Map<String, String> backs = new HashMap<>();
    }
    static Sessions sessions = new Sessions();
    static final int DEATH_SPELL_EVERY = 10;
    static final String DEATH_SPELL = "The Death Spell";
    private static final com.google.gson.Gson GSON = new com.google.gson.GsonBuilder().setPrettyPrinting().create();
    /** The Death Spell's readiness told once a session a holder. */
    static final java.util.Set<String> deathTold = new java.util.HashSet<>();

    static java.nio.file.Path sessionsFile(FalloutakPlugin pl) { return pl.getDataFolder().toPath().resolve("sessions.json"); }

    static void loadSessions(FalloutakPlugin pl) {
        sessions = new Sessions();
        try { java.nio.file.Path f = sessionsFile(pl); if (java.nio.file.Files.exists(f)) sessions = GSON.fromJson(java.nio.file.Files.readString(f), Sessions.class); }
        catch (Exception e) { pl.getLogger().warning("sessions.json: " + e); }
        if (sessions == null) sessions = new Sessions();
    }

    static void saveSessions(FalloutakPlugin pl) {
        try { java.nio.file.Path f = sessionsFile(pl); java.nio.file.Files.createDirectories(f.getParent()); java.nio.file.Files.writeString(f, GSON.toJson(sessions)); }
        catch (Exception e) { pl.getLogger().warning("sessions.json: " + e); }
    }

    /** Sessions since his Death Spell was last used (from the first session when never). */
    static int since(Character c) { return sessions.count - c.deathSpellAt; }

    static boolean deathSpellReady(Character c) { return since(c) >= DEATH_SPELL_EVERY; }

    /**
     * The GM opens /gm (Marek 12-13, 21st: the day we get into Fallouťák): today counts as a session, once a day, when a player's
     * character is on line; then each holder on line whose Death Spell is ready is named to the GM, once a session. Returns the GM's line.
     */
    static String session(FalloutakPlugin pl, Player gm, java.time.LocalDate today) {
        if (!gm.hasPermission("falloutak.gm")) return "";
        List<Player> players = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) if (!p.equals(gm) && pl.characters.containsKey(p.getUniqueId())) players.add(p);
        if (players.isEmpty()) return "";
        String d = today.toString(), out = "";
        if (!d.equals(sessions.day)) {
            sessions.day = d;
            sessions.count++;
            saveSessions(pl);
            for (Player p : players) {   // Divine Support: a stranger came by
                String g = Laurels.gift(pl.character(p), pl.rnd);
                if (g.isEmpty()) continue;
                Items.give(p, g, 1);
                Log.send(p, Component.text("A stranger you have never seen puts something into your hand and is gone (Divine Support).", NamedTextColor.GOLD));
                Menus.tellGm("Divine Support: a mysterious stranger gave " + p.getName() + " " + g + ".");
            }
            out = "Fallouťák session " + sessions.count + " counted today.";
        }
        for (Player p : players) {
            Character c = pl.character(p);
            Fx f = null;
            for (Fx x : of(c)) if (x.name().equals(DEATH_SPELL)) f = x;
            if (f == null || isOn(c, f) || !deathSpellReady(c) || !deathTold.add(d + "|" + p.getUniqueId())) continue;
            out += (out.isEmpty() ? "" : " ") + "The Death Spell (" + c.name + "): ready, " + since(c) + " sessions since its last use"
                    + " (his sheet, Achievements: halve one non-combat skill for a week).";
        }
        return out;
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
                if (has(c, "Glasses") && !c.wearing.contains(GLASSES_ITEM)) {   // 22nd: he brings his pair
                    if (!Items.has(p, "gear:" + GLASSES_ITEM)) p.getInventory().addItem(Items.make("gear:" + GLASSES_ITEM, 1));
                    c.wearing.add(GLASSES_ITEM);
                }
                sync(c);
                pl.save(p.getUniqueId());
                return c.name + " (" + p.getName() + ") holds " + PEOPLE.get(h) + "'s achievements: " + of(c).size() + " effects";
            }
            case "unlink" -> {
                Player p = a.length > 1 ? Bukkit.getPlayerExact(a[1]) : null;
                if (p == null) return "! /achievement unlink <player on line>";
                Character c = pl.character(p);
                for (Fx f : of(c)) c.effects.removeIf(e -> e.slot().equals(f.slot()));
                c.person = "";
                sync(c);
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
