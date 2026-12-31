package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.line;
import static cz.lollywood.falloutak.Menus.pl;
import static cz.lollywood.falloutak.Menus.say;

/**
 * THE RAILWAY (TODO 82, Lore `09f` §1; RULED the 37th: *"Rail - unlike river, rail must be fixed and maintaned + you need at least minecraft [a
 * minecart] to go over rail. But it can scale up to locomotive and wagons, with massive capacity."*): the Czech main lines by their towns on
 * the map [real], a section between two neighbours.
 * <ul>
 * <li><b>A section</b> lies dead until it is mended: {@value #HOURS_KM} work hours a km (trees, wrecks on the crossings, gaps) with rails and
 * sleepers from the base's store ({@link #mend}); a crew sent from the base does it ({@link Crews}: its road, its danger). It carries trains
 * from {@value #OPEN} %, and loses {@value #WEAR} % a year: the crews come again.</li>
 * <li><b>The Narrow-Gauge</b> (`06d`: the railway's crews and owners) keeps its own line, Obrataň to Nová Bystřice: it always runs, and carries
 * anybody's goods for a fare, its trains armed.</li>
 * <li><b>On the rails</b> only what runs on them ({@link Production.Drive#rail}): a handcar, a horse's railcar, a steam train; with the party and with
 * the caravans whose whole way is by rail ({@link #way}).</li>
 * <li><b>Others' goods</b> ({@link #freight}, {@link #sent}): what a caravan's own train has room for beside its own cargo the towns' merchants fill, for the company's fare, paid where it arrives; as much a week as the
 * people of the other end buy from outside of what this end has more of ({@link Barter#lack}).</li>
 * <li><b>More trains on one line</b> ({@link #meets}): they pass each other at a station, {@value #PASS_H} hour for each that comes the other way.</li>
 * </ul>
 */
final class Rails {
    private Rails() {}

    /** A km's work and its rails and sleepers in kg; passable from; the wear a year; the company's fare a ton a km, in work hours [all mine, EXAMPLE]. */
    static final double HOURS_KM = 120, METAL_KM = 30, WOOD_KM = 150, OPEN = 60, WEAR = 12, COMPANY_KM = 100, FARE = 0.03, PASS_H = 1, LEAST_KG = 100;
    static final String WORK = "rail:";
    /** The lines by their towns [real: the Czech network's 220, 224, 225, 230, 238, 240, 241, 250, 260, 011]. */
    static final Map<String, List<String>> LINES = new LinkedHashMap<>();
    static final String COMPANY = "the Narrow-Gauge";
    static {
        LINES.put("Havlíčkův Brod - Veselí", List.of("Havlíčkův Brod", "Jihlava", "Batelov", "Počátky", "Jindřichův Hradec", "Kardašova Řečice", "Veselí nad Lužnicí"));
        LINES.put("Brno - Jihlava", List.of("Brno", "Zastávka", "Náměšť nad Oslavou", "Třebíč", "Okříšky", "Luka nad Jihlavou", "Jihlava"));
        LINES.put("Brno - Havlíčkův Brod", List.of("Brno", "Tišnov", "Žďár nad Sázavou", "Přibyslav", "Havlíčkův Brod"));
        LINES.put("Kolín - Havlíčkův Brod", List.of("Praha", "Kolín", "Kutná Hora", "Čáslav", "Světlá nad Sázavou", "Havlíčkův Brod"));
        LINES.put("Pardubice - Havlíčkův Brod", List.of("Pardubice", "Hlinsko", "Ždírec nad Doubravou", "Chotěboř", "Havlíčkův Brod"));
        LINES.put("Praha - České Budějovice", List.of("Praha", "Benešov", "Votice", "Tábor", "Planá nad Lužnicí", "Soběslav", "Veselí nad Lužnicí", "České Budějovice", "Linz"));
        LINES.put("Tábor - Počátky", List.of("Tábor", "Chýnov", "Pacov", "Pelhřimov", "Počátky"));
        LINES.put("Okříšky - Znojmo", List.of("Okříšky", "Moravské Budějovice", "Znojmo"));
        LINES.put("Kolín - Brno", List.of("Kolín", "Pardubice", "Česká Třebová", "Brno", "Břeclav", "Wien"));
        LINES.put(COMPANY, List.of("Obrataň", "Kamenice nad Lipou", "Jindřichův Hradec", "Nová Bystřice"));
    }

    /** A section: the line, its two towns. */
    record Section(String line, String a, String b) {
        String key() { return a + "|" + b; }

        boolean company() { return COMPANY.equals(line); }

        double km() {
            WorldMap.Place p = Travel.map.place(a), q = Travel.map.place(b);
            return p == null || q == null ? 0 : Travel.map.km(p.i() + 0.5, p.j() + 0.5, q.i() + 0.5, q.j() + 0.5) * 1.15;   // a line's bends [m]
        }
    }

    /** The sections somebody mended, in %, by their key; saved with the travel state. */
    static final Map<String, Double> mended = new LinkedHashMap<>();
    /** The tests' own lines (a made-up map); null = {@link #LINES}. */
    static Map<String, List<String>> lines;

    /** The sections whose towns lie on this map, neighbours joined over those that do not. */
    static List<Section> sections() {
        List<Section> l = new ArrayList<>();
        if (Travel.map == null) return l;
        for (Map.Entry<String, List<String>> e : (lines == null ? LINES : lines).entrySet()) {
            String last = null;
            for (String t : e.getValue()) {
                if (Travel.map.place(t) == null) continue;
                if (last != null) l.add(new Section(e.getKey(), last, t));
                last = t;
            }
        }
        return l;
    }

    static double state(Section s) { return s.company() ? 100 : mended.getOrDefault(s.key(), 0.0); }

    static boolean open(Section s) { return state(s) >= OPEN - 1e-9; }

    /** The sections from town to town by the shortest open way, empty when no train gets there. */
    static List<Section> way(String from, String to) {
        List<Section> all = sections();
        all.removeIf(s -> !open(s));
        Map<String, Double> best = new HashMap<>();
        Map<String, Section> by = new HashMap<>();
        best.put(from, 0.0);
        for (int k = 0; k <= all.size(); k++)
            for (Section s : all)
                for (int d = 0; d < 2; d++) {
                    String a = d == 0 ? s.a() : s.b(), b = d == 0 ? s.b() : s.a();
                    double v = best.getOrDefault(a, Double.MAX_VALUE / 4) + s.km();
                    if (v < best.getOrDefault(b, Double.MAX_VALUE / 4) - 1e-9) { best.put(b, v); by.put(b, s); }
                }
        List<Section> l = new ArrayList<>();
        if (!best.containsKey(to) || from.equals(to)) return l;
        for (String t = to; !t.equals(from); ) { Section s = by.get(t); l.add(s); t = s.a().equals(t) ? s.b() : s.a(); }
        Collections.reverse(l);
        return l;
    }

    static double km(List<Section> way) { double k = 0; for (Section s : way) k += s.km(); return k; }

    static Section section(String key) { for (Section s : sections()) if (s.key().equals(key)) return s; return null; }

    /** Work on a section: the store gives a km's share of rails and sleepers with every hour; the hours done (0 = no material, or whole again). */
    static double mend(Section s, double hours, Base base) {
        double at = state(s), all = HOURS_KM * s.km();
        if (s.company() || at >= 100 - 1e-9 || all <= 0 || hours <= 0) return 0;
        double h = Math.min(hours, (100 - at) / 100 * all), km = h / HOURS_KM;
        carryMetal += km * METAL_KM;
        carryWood += km * WOOD_KM;
        int m = (int) Math.floor(carryMetal), w = (int) Math.floor(carryWood);
        if (base.count("Metal", 2, 0) < m || base.count("Wood", 2, 0) < w) { carryMetal -= km * METAL_KM; carryWood -= km * WOOD_KM; return 0; }
        if (m > 0) base.takeUnits("Metal", 2, 0, m);
        if (w > 0) base.takeUnits("Wood", 2, 0, w);
        carryMetal -= m;
        carryWood -= w;
        mended.put(s.key(), at + 100 * h / all);
        return h;
    }
    private static double carryMetal, carryWood;

    /** The days' wear on what was mended. */
    static void wear(double days) {
        for (Map.Entry<String, Double> e : mended.entrySet()) e.setValue(Math.max(0, e.getValue() - WEAR * days / 365));
    }

    /** The goods, in kg, that a week the people of {@code to} buy from outside and {@code from} has more of: every kind's bought volume by how much their land lacks it, at the weight of its Tier II. */
    static double freight(String from, String to) {
        double kg = 0;
        Map<String, Double> here = Barter.landOf(from);
        if (here == null) return 0;
        for (String kind : Barter.PER_HEAD.keySet()) {
            double lack = Barter.lack(to, kind);
            if (lack <= 0 || Barter.plenty(kind, here) <= -lack) continue;
            double worth = Talks.valueD(kind, 2, 1), w = Items.unitKg(kind, 2);
            if (worth > 0 && w > 0) kg += lack * Barter.size(to, kind) / Barter.MARKET_WEEKS / worth * w;
        }
        return kg;
    }

    /** "from>to" → {the week, the kg already sent that week}; saved with the travel state. */
    static final Map<String, double[]> sent = new LinkedHashMap<>();

    /** The goods of others a train with this much room takes along: what is left of the week's; under {@value #LEAST_KG} kg nobody loads. */
    static double load(String from, String to, double room) {
        double week = Math.floor(Barter.week());
        double[] s = sent.computeIfAbsent(from + ">" + to, k -> new double[]{week, 0});
        if (s[0] != week) { s[0] = week; s[1] = 0; }
        double kg = Math.min(room, freight(from, to) - s[1]);
        if (kg < LEAST_KG) return 0;
        s[1] += kg;
        return kg;
    }

    /** The sections from town to town in the way they are run: its key → from its first town to its second. */
    private static Map<String, Boolean> run(String from, String to) {
        Map<String, Boolean> m = new HashMap<>();
        String at = from;
        for (Section s : way(from, to)) { m.put(s.key(), s.a().equals(at)); at = s.a().equals(at) ? s.b() : s.a(); }
        return m;
    }

    /** How many of our trains it meets on the way: those under way on one of its sections the other way. */
    static int meets(Caravans.Trip t, String from, String to) {
        Map<String, Boolean> mine = run(from, to);
        int n = 0;
        for (Caravans.Trip x : Caravans.trips) {
            if (x == t || x.railFrom.isEmpty() || x.leg >= x.path.size()) continue;
            Map<String, Boolean> his = run(x.railFrom, x.path.get(x.leg));
            if (his.entrySet().stream().anyMatch(e -> mine.containsKey(e.getKey()) && mine.get(e.getKey()) != e.getValue().booleanValue())) n++;
        }
        return n;
    }

    /** The company's fare for so many kg over so many km, in 9 mm. */
    static int fare(double kg, double km) { return (int) Math.ceil(Talks.hours(1) * FARE * Math.max(0.1, kg / 1000) * km - 1e-9); }

    // ------------------------------------------------------------------ the page
    static String text(Section s) {
        double st = state(s);
        return s.a() + " - " + s.b() + ", " + Math.round(s.km()) + " km: " + (s.company() ? "the Narrow-Gauge's, its trains run" : st <= 0 ? "dead: trees, wrecks and gaps, " + Math.round(HOURS_KM * s.km()) + " hours of work"
                : Math.round(st) + " %" + (open(s) ? ", trains run" : ", no train before " + Math.round(OPEN) + " %") + (st < 99.5 ? ", " + Math.round((100 - st) / 100 * HOURS_KM * s.km()) + " hours to make it whole" : ""));
    }

    /** Within a crew's reach: one of its towns no farther than {@link Crews#RANGE_KM}; the nearer one, or null. */
    static WorldMap.Place end(Section s) {
        WorldMap.Place a = Travel.map.place(s.a()), b = Travel.map.place(s.b()), h = Crews.home();
        if (h == null) return null;
        WorldMap.Place p = Crews.km(a) <= Crews.km(b) ? a : b;
        return Crews.km(p) <= Crews.RANGE_KM ? p : null;
    }

    static void page(Player p) {
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        lines.add(line("A section lies dead until a crew mends it: " + Math.round(HOURS_KM) + " hours a km, with " + Math.round(METAL_KM) + " Metal II and " + Math.round(WOOD_KM) + " Wood II a km out of the store. Trains run from "
                + Math.round(OPEN) + " %; it loses " + Math.round(WEAR) + " % a year. On it runs only a handcar, a horse's railcar or a steam train. What room a caravan's own train has left the merchants of the towns fill, for a fare.", NamedTextColor.GRAY));
        for (Section s : sections()) {
            WorldMap.Place e = end(s);
            boolean known = e != null || state(s) > 0;
            if (known) lines.add(line(text(s), open(s) ? NamedTextColor.GREEN : NamedTextColor.YELLOW));
            if (e != null && !s.company() && state(s) < 99.5) b.add(btn("Mend " + s.a() + " - " + s.b(), "a crew walks to " + e.name() + " and works there 8 hours a day", x -> crew(x, s)));
        }
        if (b.isEmpty()) lines.add(line("No line in a crew's reach (" + Math.round(Crews.RANGE_KM) + " km) needs mending.", NamedTextColor.GRAY));
        Menus.menu(p, "The railway", lines, b, Vehicles::page);
    }

    private static void crew(Player p, Section s) {
        List<String> groups = new ArrayList<>();
        int most = 0;
        for (Population.Group g : pl.roster.pop.groups) {
            int n = pl.roster.statblock(g.name) == null ? 0 : Crews.idleIds(pl.roster.pop, g.name, pl.takenWorkers()).size();
            if (n > 0) { groups.add(g.name); most = Math.max(most, n); }
        }
        if (groups.isEmpty()) { say(p, "! no group has idle people to send"); page(p); return; }
        Menus.ask(p, "Mend " + s.a() + " - " + s.b(), text(s), List.of(Menus.choice("group", "Group", groups),
                        Ui.In.numberRange("n", Component.text("How many"), 1, Math.max(2, most)).step(1f).initial(1f).width(300).build(),
                        Ui.In.numberRange("days", Component.text("Days there"), 1, Crews.MAX_DAYS).step(1f).initial(7f).width(300).build()),
                Menus.form("Send", "they set out", (v, y) -> {
                    String r = Crews.send(pl, v.getText("group"), Math.round(v.getFloat("n")), end(s).name(), WORK + s.key(), Math.round(v.getFloat("days")));
                    say(y, r);
                    if (!r.startsWith("!")) Menus.tellGm("crews: " + r);
                    page(y);
                }), Rails::page);
    }
}
