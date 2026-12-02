package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.line;
import static cz.lollywood.falloutak.Menus.say;
import static cz.lollywood.falloutak.Menus.tellGm;

/**
 * TODO 94, THE FORAGE ACTION (`09d` §1, RULED 12-02: *"hens, rats, pigeons and fish - agreed."*): the party spends hours where it stands on
 * the world map and lives off the land round it (its sector and the eight round it, ~0.7 km): <b>rats and pigeons</b> in towns and ruins
 * (round 6: *"The rats could have rabies."*), <b>feral hens and their eggs</b> in villages, <b>carp and pike</b> by rivers and ponds (Arag's
 * River layer; round 6: *"carp, pike and herons - safe food source."*).
 * <ul>
 *   <li><b>A check, never a roll</b> (Marek 11-28): each forager's Survival against each catch's need, raised hour by hour by the light
 *   and the weather (the spotting's terms, {@link Travel#light}, {@link Travel#weatherTerm}); an hour he passes, he finds that catch at its
 *   rate on that ground; how many he then finds is the land's luck (a Poisson draw on what he could expect).</li>
 *   <li><b>The catch as food</b>, dressed where it was caught: the meat by the field butcher's share of it ({@link Loot#meatShare}: half
 *   at Survival 0, all at 100; the Hunter doubles it), raw (Food I: +3 rads, food poisoning 3 %): Raw meat, Raw fish, Eggs (07 §1, the TTR:
 *   a raw portion each, as Raw meat).</li>
 *   <li><b>The rats bite</b>: a bitten forager knows it (the vaccine in the incubation saves, 04c §7); the bite carries rabies at
 *   {@link #RABID}.</li>
 *   <li><b>Time passes</b> for the whole party (moving about, outside), and the world goes on: the march's roll every 4 hours on the
 *   sector's hazard ({@link Travel#stay}); a meeting ends the forage in its hour, the catch so far kept.</li>
 *   <li>XP: the hardest check a forager passed (its need, at least 10: Marek 11-24, *"basic skill check XP, i.e. as much as was
 *   difficulty"*).</li>
 * </ul>
 * Every rate, need and share here is [mine, EXAMPLE]; the Magicarp and its Megacarp (the rest of TODO 94) are not built.
 */
final class Forage {
    private Forage() {}

    /**
     * A catch: its key, what it is, where it lives, the Survival it needs before the light and the weather, how many one forager finds in
     * an hour on full ground (the eggs in portions), by season (winter .. autumn), the meat each gives (kg), the item it becomes.
     */
    record Catch(String key, String name, String ground, int need, double perHour, double[] season, double meatKg, String item) {}

    /**
     * [mine, EXAMPLE]: the rats and pigeons at the base's Hunt and trap's need (Survival 20) and about its rate; a rat or a pigeon ~0.15 kg of
     * meat, a feral hen ~1 kg, a carp or a pike of ~1.5 kg half of it flesh; the hens lay little in winter, the ice covers the ponds.
     */
    static final List<Catch> CATCHES = List.of(
            new Catch("small", "rats and pigeons", "ruins and towns", 20, 4, new double[]{1, 1, 1, 1}, 0.15, "Raw meat"),
            new Catch("hens", "feral hens", "villages", 25, 0.3, new double[]{1, 1, 1, 1}, 1.0, "Raw meat"),
            new Catch("eggs", "eggs", "villages", 15, 0.5, new double[]{0.2, 1, 0.8, 0.4}, 0, "Eggs"),
            new Catch("fish", "carp and pike", "rivers and ponds", 20, 0.5, new double[]{0.3, 1, 1, 1}, 0.75, "Raw fish"));

    /** How much of the land within ~0.7 km makes full ground [mine, EXAMPLE]: a town's sector is ruins enough; a village or a stream near is enough. */
    static final double URBAN_K = 4, VILLAGE_K = 10, WATER_K = 10;
    /** The rats among the small game; a bite: 2 % a rat caught, at most 30 % a forage; a bite carries rabies at 2 % [mine, EXAMPLE]. */
    static final double RAT_SHARE = 0.5, BITE_A_RAT = 0.02, BITE_MAX = 0.3, RABID = 2.0;
    /** Moving about while foraging, for the body's food (Pandolf, as the march) [mine, EXAMPLE]. */
    static final double KMH = 1.5;
    static final int MAX_HOURS = 12;
    static final int[] HOURS = {2, 4, 8};

    /** The ground of each catch round the sector (i, j): 0 to 1. */
    static double[] ground(WorldMap m, int i, int j) {
        double urban = Math.min(1, URBAN_K * m.around(i, j, m::urban));
        double village = Math.min(1, VILLAGE_K * m.around(i, j, m::village));
        double water = Math.min(1, WATER_K * m.around(i, j, m::river));
        double[] g = new double[CATCHES.size()];
        for (int k = 0; k < g.length; k++)
            g[k] = switch (CATCHES.get(k).key()) { case "small" -> urban; case "fish" -> water; default -> village; };
        return g;
    }

    /** The light and the weather at an hour: what they add to every need (the spotting's terms, at most {@link Travel#CONDITIONS_MAX}). */
    static int conditions(double hour, String weather) {
        return Math.min(Travel.CONDITIONS_MAX, Travel.light(hour) + Travel.weatherTerm(weather));
    }

    /** One forager's hours: what he could expect of each catch, and the hardest need he passed (0 = none). */
    record Expect(double[] count, int hardest) {}

    /** {@code survival} foraging {@code hours} from {@code hour0} on that ground in that season and weather: each hour's check, its finds. */
    static Expect expect(double survival, double[] ground, int season, double hour0, int hours, String weather) {
        double[] e = new double[CATCHES.size()];
        int hardest = 0;
        for (int h = 0; h < hours; h++) {
            int cond = conditions(hour0 + h + 0.5, weather);
            for (int k = 0; k < e.length; k++) {
                Catch c = CATCHES.get(k);
                if (ground[k] <= 0) continue;
                int need = c.need() + cond;
                if (survival < need) continue;   // the check: a comparison, no roll
                e[k] += c.perHour() * ground[k] * c.season()[Math.max(0, Math.min(3, season))];
                hardest = Math.max(hardest, need);
            }
        }
        return new Expect(e, hardest);
    }

    /** The land's luck: how many he finds of what he could expect (Poisson; a normal draw past 50). */
    static int draw(double mean, Random rnd) {
        if (mean <= 0) return 0;
        if (mean > 50) return Math.max(0, (int) Math.round(mean + Math.sqrt(mean) * rnd.nextGaussian()));
        double l = Math.exp(-mean), p = 1;
        int k = 0;
        do { k++; p *= rnd.nextDouble(); } while (p > l);
        return k - 1;
    }

    /** What one forager carries home of {@code n} of each catch: Raw meat, Eggs, Raw fish (portions; 1 kg of meat = 2, as the butcher's). */
    static int[] portions(int[] n, double survival, boolean hunter) {
        double share = Loot.meatShare(survival, null, false) * (hunter ? 2 : 1);
        double meat = 0, eggs = 0, fish = 0;
        for (int k = 0; k < n.length; k++) {
            Catch c = CATCHES.get(k);
            switch (c.item()) {
                case "Raw meat" -> meat += n[k] * c.meatKg() * 2 * share;
                case "Raw fish" -> fish += n[k] * c.meatKg() * 2 * share;
                default -> eggs += n[k];
            }
        }
        return new int[]{(int) Math.round(meat), (int) Math.round(eggs), (int) Math.round(fish)};
    }

    static final String[] ITEMS = {"Raw meat", "Eggs", "Raw fish"};

    /** The rats among {@code small} rats and pigeons caught. */
    static int rats(int small, Random rnd) {
        int r = 0;
        for (int k = 0; k < small; k++) if (rnd.nextDouble() < RAT_SHARE) r++;
        return r;
    }

    /** The chance one of {@code rats} caught bit the forager. */
    static double biteChance(int rats) { return Math.min(BITE_MAX, BITE_A_RAT * rats); }

    // ------------------------------------------------------------------ the action
    /** The party forages {@code hours} where it stands. Returns what happened. */
    static String forage(FalloutakPlugin pl, Player p, int hours, Random rnd) {
        WorldMap m = Travel.map;
        if (m == null || Double.isNaN(Travel.pi)) return "! no world map is loaded";
        if (!Travel.scene.isEmpty()) return "! an encounter waits (" + Travel.sceneShort() + "): the Travel menu";
        if (Arena.current != null && !Arena.current.over) return "! a fight is on";
        if (hours < 1 || hours > MAX_HOURS) return "! forage 1 to " + MAX_HOURS + " hours";
        int[] c0 = Travel.cell(Travel.pi, Travel.pj);
        double[] ground = ground(m, c0[0], c0[1]);
        List<Player> ps = Travel.party(p);
        List<Character> cs = new ArrayList<>();
        for (Player q : ps) cs.add(pl.character(q));
        Character lead = pl.character(p);
        Travel.dayWeather(lead.day(), rnd);
        double hour0 = lead.hourOfDay();
        Travel.Walk wk = Travel.stay(hours, hour0, rnd);   // the world goes on: something may come
        int spent = (int) Math.max(1, Math.round(wk.hours()));
        StringBuilder out = new StringBuilder(String.format(Locale.ROOT, "You forage %d h %s (%s, %s):", spent, Travel.where(),
                WorldMap.SEASONS[Travel.season], Travel.weather));
        List<String> gm = new ArrayList<>();
        for (int x = 0; x < ps.size(); x++) {
            Player q = ps.get(x);
            Character c = cs.get(x);
            if (c.dead) continue;
            double sv = c.skill("Survival");
            Expect ex = expect(sv, ground, Travel.season, hour0, spent, Travel.weather);
            int[] n = new int[CATCHES.size()];
            for (int k = 0; k < n.length; k++) n[k] = draw(ex.count()[k], rnd);
            int[] got = portions(n, sv, c.hasPerk("Hunter"));
            List<ItemStack> all = new ArrayList<>();
            for (int k = 0; k < ITEMS.length; k++) if (got[k] > 0) all.addAll(Arena.stacks(Items.storeId("Food", 1, 1, ITEMS[k]), got[k]));
            Loot.give(q, all);
            List<String> found = new ArrayList<>();
            for (int k = 0; k < n.length; k++) if (n[k] > 0) found.add(n[k] + (CATCHES.get(k).key().equals("eggs") ? " portion(s) of eggs" : " " + CATCHES.get(k).name()));
            StringBuilder l = new StringBuilder(c.name + " (Survival " + Math.round(sv) + "): ");
            if (ex.hardest() == 0) l.append("nothing within your skill here at this hour and weather");
            else l.append(found.isEmpty() ? "nothing found" : String.join(", ", found)).append(all.isEmpty() ? "" : ": " + Arena.spoilsText(all));
            int rats = rats(n[0], rnd);
            if (rats > 0 && rnd.nextDouble() < biteChance(rats)) {
                String r = Diseases.expose(c, "Rabies", RABID, false, false, rnd);
                l.append(". A rat bit you as you caught them (rats may carry rabies: a vaccine within the weeks before it shows saves)");
                gm.add(c.name + " bitten by a rat: " + r);
            }
            if (ex.hardest() > 0) l.append(". ").append(pl.roster.award(q, Math.max(10, ex.hardest()), "foraged (the Survival check, difficulty " + ex.hardest() + ")"));
            out.append("\n").append(l);
            gm.add(c.name + " " + String.join(", ", found));
        }
        List<String> news = new ArrayList<>();
        for (Character c : cs) {   // time passes for the whole party, moving about outside
            c.outside = true;
            c.walking = true;
            c.walkKmh = KMH;
            String r = Hud.pass(c, spent * 60);
            c.walking = false;
            c.walkKmh = 0;
            if (r != null) news.add(c.name + ": " + r);
        }
        if (lead.day() != Travel.marchDay) { Travel.marchDay = lead.day(); Travel.marched = 0; }
        String weeks = Travel.catchUp(lead.day());
        if (!weeks.isEmpty()) tellGm("travel: " + weeks);
        if (!wk.encs().isEmpty()) {
            out.append("\n").append(spent < hours ? "After " + spent + " h something came upon you, " + lead.timeText() + "." : "As you finish, something comes, " + lead.timeText() + ".");
            Travel.meet(wk.encs(), cs, lead, rnd, out);
        } else out.append("\n").append("Done, ").append(lead.timeText()).append(".");
        if (!news.isEmpty()) out.append("\n").append(String.join("\n", news));
        tellGm("forage: " + spent + " h " + Travel.where() + ": " + String.join("; ", gm));
        Travel.save();
        String msg = out.toString();
        for (Player q : ps) if (q != p) say(q, msg);
        return msg;
    }

    // ------------------------------------------------------------------ the page
    static void menu(FalloutakPlugin pl, Player p) {
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        WorldMap m = Travel.map;
        if (m == null || Double.isNaN(Travel.pi)) {
            lines.add(line("No world map is loaded.", NamedTextColor.RED));
            Menus.menu(p, "Forage here", lines, b, x -> Travel.menu(pl, x));
            return;
        }
        Character c = pl.character(p);
        Travel.dayWeather(c.day(), pl.rnd);
        int[] c0 = Travel.cell(Travel.pi, Travel.pj);
        double[] ground = ground(m, c0[0], c0[1]);
        int cond = conditions(c.hourOfDay(), Travel.weather);
        List<Character> cs = new ArrayList<>();
        for (Player q : Travel.party(p)) cs.add(pl.character(q));
        double best = Travel.best(cs, "Survival"), sv = c.skill("Survival");
        lines.add(line("The party is " + Travel.where() + "; " + c.timeText() + " · " + WorldMap.SEASONS[Travel.season] + ", " + Travel.weather
                + (cond > 0 ? " (every need +" + cond + " now: the light and the weather)" : "") + ".", NamedTextColor.WHITE));
        lines.add(line("The land within ~0.7 km:", NamedTextColor.GRAY));
        boolean any = false;
        for (int k = 0; k < CATCHES.size(); k++) {
            Catch ct = CATCHES.get(k);
            double s = ct.season()[Math.max(0, Math.min(3, Travel.season))];
            int need = ct.need() + cond;
            if (ground[k] <= 0) { lines.add(line(" " + ct.name() + ": no " + ct.ground() + " near", NamedTextColor.DARK_GRAY)); continue; }
            any = true;
            lines.add(line(String.format(Locale.ROOT, " %s (%s): %d %%%s · Survival %d (you %d: %s; the party's best %d)", ct.name(), ct.ground(),
                    Math.round(100 * ground[k]), s < 1 ? String.format(Locale.ROOT, ", %s × %s", WorldMap.SEASONS[Travel.season], Txt.f(s)) : "",
                    need, Math.round(sv), sv >= need ? "yes" : "no", Math.round(best)), sv >= need ? NamedTextColor.GREEN : NamedTextColor.YELLOW));
        }
        lines.add(line("The catch is dressed as you go: raw food (Raw meat, Eggs, Raw fish), the meat by your Survival. The rats bite (rabies).",
                NamedTextColor.GRAY));
        lines.add(line("Time passes for the whole party, and something may come upon you (the march's roll every 4 hours).", NamedTextColor.GRAY));
        if (!any) lines.add(line("Nothing to forage here: no ruins, villages or water within ~0.7 km.", NamedTextColor.RED));
        else if (Travel.scene.isEmpty()) for (int h : HOURS)
            b.add(btn("Forage " + h + " hours", "every forager's Survival checked each hour against the needs above (the night and the weather raise them)",
                    x -> { say(x, forage(pl, x, h, pl.rnd)); Travel.menu(pl, x); }));
        Menus.menu(p, "Forage here", lines, b, x -> Travel.menu(pl, x));
    }
}
