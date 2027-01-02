package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.function.ToDoubleFunction;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.line;
import static cz.lollywood.falloutak.Menus.say;
import static cz.lollywood.falloutak.Menus.tellGm;

/**
 * TODO 94, THE FORAGE ACTION (`09d` §4; RULED 12-02: *"hens, rats, pigeons and fish - agreed."*, then *"forage should also for for plants,
 * herbs etc. + scavanging"*): hours where the party stands on the world map, on the land round it (its sector and the eight round it, ~0.7
 * km), at one of three things:
 * <ul>
 *   <li><b>hunt and fish</b>: rats and pigeons in towns and ruins (round 6: *"The rats could have rabies."*), feral hens and their eggs in
 *   villages, carp and pike by rivers and ponds (Arag's River layer);</li>
 *   <li><b>gather plants</b>: wild greens, herbs and seeds (the base's own gathering recipes' needs and rates), mushrooms in the forest,
 *   aconite (07 §4, RULED 11-28: *"it should possible to scavange"*);</li>
 *   <li><b>scavenge</b> (`09-MAPS` §8): junk, household goods, machine wrecks; a sector's stock runs out with the hours searched.</li>
 * </ul>
 * <b>A check, never a roll</b> (Marek 11-28): each forager's skill against each find's need, raised hour by hour by the light and the
 * weather; the hour is shared among what he can find there by its ground; how many he then finds is the land's luck (a Poisson draw).
 * <b>Survival lowers the bites and the like</b> (RULED 12-02: *"survival should decrease the chance of bites and similar bad effects"*):
 * a rat's bite (rabies), a bad mushroom tasted, a cut on rusted metal. The animals are dressed as raw food by the field butcher's share
 * ({@link Loot#meatShare}; the Hunter doubles it). Time passes for the whole party and the march's roll goes on ({@link Travel#stay}).
 * XP: the hardest need passed. {@link #haul} is one forager's hours, whoever he is (the base's crews next: `TODO.md` 95).
 * Every rate, need and share here is [mine, EXAMPLE].
 */
final class Forage {
    private Forage() {}

    static final List<String> ACTIVITIES = List.of("hunt", "gather", "scavenge");

    static String activityName(String a) {
        return switch (a) { case "hunt" -> "Hunt and fish"; case "gather" -> "Gather plants"; default -> "Scavenge"; };
    }

    /**
     * A find: its key, what it is, its activity, the ground it is on, the skill and the need before the light and the weather, how many one
     * forager finds in an hour on full ground (the animals as animals, the rest as units), by season (winter .. autumn), the meat each
     * animal gives (kg; 0 = the find is the item itself), the item it becomes.
     */
    record Catch(String key, String name, String activity, String ground, String skill, int need, double perHour, double[] season, double meatKg,
                 String type, int tier, int rarity, String item) {
        boolean dressed() { return meatKg > 0; }
    }

    private static final double[] YEAR = {1, 1, 1, 1};

    /**
     * [mine, EXAMPLE]. Hunting: the rats and pigeons at the base's Hunt and trap's need (Survival 20) and about its rate; a rat or a pigeon
     * ~0.15 kg of meat, a feral hen ~1 kg, a carp or a pike of ~1.5 kg half of it flesh; the hens lay little in winter, ice on the ponds.
     * Gathering: the greens, herbs and seeds at the base's Gather recipes' needs and rates (the seeds by Biology, as there); mushrooms
     * late in the year; aconite rare, known by Biology. Scavenging: the commoner, the easier.
     */
    static final List<Catch> CATCHES = List.of(
            new Catch("small", "rats and pigeons", "hunt", "urban", "Survival", 20, 4, YEAR, 0.15, "Food", 1, 1, "Raw meat"),
            new Catch("hens", "feral hens", "hunt", "village", "Survival", 25, 0.3, YEAR, 1.0, "Food", 1, 1, "Raw meat"),
            new Catch("eggs", "portions of eggs", "hunt", "village", "Survival", 15, 0.5, new double[]{0.2, 1, 0.8, 0.4}, 0, "Food", 1, 1, "Eggs"),
            new Catch("fish", "carp and pike", "hunt", "water", "Survival", 20, 0.5, new double[]{0.3, 1, 1, 1}, 0.75, "Food", 1, 1, "Raw fish"),
            // A7, TODO 1: the greens at their energy rate, as the base's Gather wild greens (2 portions in 6 h; 1.56 kg fresh a portion)
            new Catch("greens", "portions of wild greens", "gather", "field", "Survival", 15, 0.33, new double[]{0.1, 1, 1, 0.6}, 0, "Food", 1, 1, "Wild greens"),
            new Catch("herbs", "doses of herbs", "gather", "wild", "Survival", 20, 0.67, new double[]{0.1, 0.8, 1, 0.6}, 0, "Medicine", 1, 1, "Herbs"),
            new Catch("seeds", "lots of wild seeds", "gather", "field", "Biology", 15, 1, new double[]{0.2, 0.2, 0.8, 1}, 0, "Seeds", 1, 1, "Wild seeds"),
            new Catch("mushrooms", "portions of mushrooms", "gather", "forest", "Survival", 25, 0.5, new double[]{0, 0.2, 0.8, 1}, 0, "Food", 1, 1, "Wild mushrooms"),
            new Catch("aconite", "aconite", "gather", "forest", "Biology", 40, 0.05, new double[]{0, 0.5, 1, 0.5}, 0, "Chemicals", 1, 2, "Aconite"),
            // 72nd (Marek 12-16: *"The plugin's Forage hands out wrecks at placeholder rates - another fix here plese."*): the scavenging
            // in KILOS an hour on full ground, one forager on foot, the danger apart (the encounters and the mishaps are it), by Lore
            // `_tools/fallout_find_costs.py`: junk and household goods picked at ~4 kg an hour [real: waste pickers, Morais et al. 2022];
            // a big find freed and carried (a car pushed) ~0.5 km home, its share of the party's hours; {@link #PARTY} the people it needs
            new Catch("junk", "junk", "scavenge", "urban", "Survival", 10, 4.0, YEAR, 0, "Salvage", 1, 1, "Junk"),
            new Catch("household", "household goods", "scavenge", "urban", "Survival", 25, 4.0, YEAR, 0, "Salvage", 2, 1, "Household goods"),
            // question 118 (Marek 12-16, 61st: *"make them into categories of not just tier, but also type"*): the wrecks by kind, each
            // stripped by its bill of materials (07-ITEMS §8); white goods in the ruins, cars on the roads, motors and pumps in industry
            // [the rates mine, EXAMPLE]
            // the 62nd (Marek 12-16): the cars and appliances by age, the 20th century's Tier II, today's III, 2026-2046's IV; each
            // kind's rate split by what stands in 2046 (Lore `_tools/fallout_wreck_ages.py`: cars 5 / 25 / 70 %, appliances
            // 10 / 90 %, the 20th century's appliances gone: {@link #SHARE}); the old car R2, the prize (it can run again)
            new Catch("whitegoods", "white goods", "scavenge", "urban", "Survival", 25, 63.5, YEAR, 0, "Salvage", 3, 1, "Appliances"),
            new Catch("smartgoods", "smart appliances", "scavenge", "urban", "Survival", 25, 63.5, YEAR, 0, "Salvage", 4, 1, "Smart appliances"),
            new Catch("oldcars", "old cars to strip", "scavenge", "wrecks", "Survival", 25, 326.5, YEAR, 0, "Salvage", 2, 2, "Old car"),
            new Catch("cars", "cars to strip", "scavenge", "wrecks", "Survival", 25, 350.0, YEAR, 0, "Salvage", 3, 1, "Car"),
            new Catch("ecars", "electric cars to strip", "scavenge", "wrecks", "Survival", 25, 327.3, YEAR, 0, "Salvage", 4, 1, "Electric car"),
            new Catch("motors", "motors and pumps", "scavenge", "wrecks", "Survival", 40, 30.5, YEAR, 0, "Salvage", 3, 2, "Motors and pumps"),
            new Catch("wrecks", "robot salvage", "scavenge", "wrecks", "Survival", 40, 64.8, YEAR, 0, "Salvage", 3, 2, "Robot salvage"),
            // TODO 77, the 231st: the puffballs of the hot forests, picked whole and dried over the fire (Spores)
            new Catch("puffballs", "doses of Dream (dried puffballs)", "gather", "spores", "Survival", Spores.DRY_NEED, Spores.DRY_HOUR, new double[]{0, 0.2, 0.8, 1}, 0, "Chems", 4, 1, Dream.CHEM),
            // TODO 77: a wet year's Spanish slugs, a hand's length and ten grams each; cooked through they are meat (raw as any raw meat)
            new Catch("slugs", "Spanish slugs", "gather", "slugs", "Survival", 10, 60, new double[]{0, 1, 1, 0.5}, 0.01, "Food", 1, 1, "Raw meat"));

    /** 72nd: a kind's finds by age, the hour shared among the KINDS (Lore `_tools/fallout_wreck_ages.py`: what stands in 2046). */
    static final Map<String, Double> SHARE = Map.of("whitegoods", 0.10, "smartgoods", 0.90, "oldcars", 0.05, "cars", 0.25, "ecars", 0.70);
    /** 72nd: the people a find needs, its kilos over a person's carry of 25 kg (a car's over 250 kg each pushing it): a smaller party
     *  finds none of it (Lore `_tools/fallout_find_costs.py`: an appliance 68 kg, a car 1 400, an electric car 1 800, a motor 50, a
     *  robot's wreck 190). */
    static final Map<String, Integer> PARTY = Map.of("whitegoods", 3, "smartgoods", 3, "oldcars", 6, "cars", 6, "ecars", 8, "motors", 2, "wrecks", 8);

    /** A find's units an hour on full ground: the scavenged kilos in its name's own unit (98: an appliance's may be lighter). */
    static double perHourUnits(Catch c) {
        if (!c.activity().equals("scavenge")) return c.perHour();
        double own = Production.nameKg(c.type(), c.item());
        return c.perHour() / (own > 0 ? own : Items.unitKg(c.type(), c.tier()));
    }

    static int idx(String key) {
        for (int k = 0; k < CATCHES.size(); k++) if (CATCHES.get(k).key().equals(key)) return k;
        throw new IllegalArgumentException(key);
    }

    /** How much of the land within ~0.7 km makes full ground [mine, EXAMPLE]: a town's sector is ruins enough; a village or a stream near is enough. */
    static final double URBAN_K = 4, VILLAGE_K = 10, WATER_K = 10, LAND_K = 1.5, WRECK_K = 4;
    /** The rats among the small game; a bite: 2 % a rat caught, at most 30 % a forage; a bite carries rabies at 2 % [mine, EXAMPLE]. */
    static final double RAT_SHARE = 0.5, BITE_A_RAT = 0.02, BITE_MAX = 0.3, RABID = 2.0;
    /** A bad mushroom tasted: 10 % a forage that found mushrooms; food poisoning at 60 % [mine, EXAMPLE]. */
    static final double BAD_MUSHROOM = 0.1, MUSHROOM_SICK = 60;
    /** A cut on rusted metal and glass: 3 % an hour scavenged, at most 30 %; tetanus 5 %, a wound's infection 20 % [mine, EXAMPLE]. */
    static final double CUT_AN_HOUR = 0.03, CUT_MAX = 0.3, CUT_TETANUS = 5, CUT_INFECTION = 20;
    /** TODO 123: the share of a scavenger's cuts that wait underfoot (nails, glass): a sole stops them ({@link Character#soles}) [mine, EXAMPLE]. */
    static final double UNDERFOOT = 0.5;
    /** A sector's stock: e^(−forager-hours searched / this) of it left [mine, EXAMPLE]. */
    static final double STOCK_H = 60;
    /** The land's game or plants: e^(−forager-hours / this) of it left, renewing day by day (RULED 12-02 (7)) [mine, EXAMPLE]. */
    static final double FORAGE_H = 40;
    /** Moving about while foraging, for the body's food (Pandolf, as the march) [mine, EXAMPLE]. */
    static final double KMH = 1.5;
    static final int MAX_HOURS = 12;
    static final int[] HOURS = {2, 4, 8};
    /** A base person's mishap: no disease model of his own, the GM's call (TODO 95). */
    static final String GM_CALL = "a base person: the GM's call";

    /** The ground of each kind round the sector (i, j): 0 to 1. */
    static Map<String, Double> grounds(WorldMap m, int i, int j) {
        Map<String, Double> g = new HashMap<>();
        g.put("urban", Math.min(1, URBAN_K * m.around(i, j, m::urban)));
        g.put("village", Math.min(1, VILLAGE_K * m.around(i, j, m::village)));
        g.put("water", Overgrowth.pond(m, i, j) ? 1 : Math.min(1, WATER_K * m.around(i, j, m::river)));   // TODO 77: a beavers' pond is full of fish
        double field = Math.min(1, LAND_K * m.around(i, j, (a, b) -> m.hab("field", a, b)));
        double forest = Math.min(1, LAND_K * m.around(i, j, (a, b) -> m.hab("forest", a, b))) * Overgrowth.forest(m, i + 0.5, j + 0.5);   // TODO 77: eaten bare
        g.put("field", field);
        g.put("forest", forest);
        g.put("wild", Math.max(field, forest));
        g.put("spores", Spores.land(m, i, j));   // TODO 77
        g.put("slugs", Menus.pl != null && Menus.pl.production != null && Slugs.wet(Menus.pl.production) ? Math.max(field, g.get("village")) : 0);   // TODO 77
        g.put("wrecks", Math.min(1, WRECK_K * m.around(i, j, (a, b) -> m.hab("industry", a, b) + 0.25 * m.hab("road", a, b))));
        return g;
    }

    /** Each find's ground round the sector (i, j), in {@link #CATCHES}' order. */
    static double[] ground(WorldMap m, int i, int j) {
        Map<String, Double> g = grounds(m, i, j);
        double[] r = new double[CATCHES.size()];
        for (int k = 0; k < r.length; k++) r[k] = g.getOrDefault(CATCHES.get(k).ground(), 0.0);
        return r;
    }

    /** The light and the weather at an hour: what they add to every need (the spotting's terms, at most {@link Travel#CONDITIONS_MAX}). */
    static int conditions(double hour, String weather) {
        return Math.min(Travel.CONDITIONS_MAX, Travel.light(hour) + Travel.weatherTerm(weather));
    }

    /** Survival lowers the bites and the like (RULED 12-02): their chance × this, 1 at Survival 0, a tenth at 135 and over [mine, EXAMPLE]. */
    static double harm(double survival) { return 1 - Math.min(0.9, Math.max(0, survival) / 150); }

    /** A sector's stock left to scavenge (1 = untouched): finite, it never renews (RULED 12-02 (7)). */
    static double stock(int sector) { return Math.exp(-Travel.searched.getOrDefault(sector, 0.0) / STOCK_H); }

    /** The land's game or plants left at a sector (1 = untouched): depleted by the forager-hours, renewing day by day ({@link Travel#renew}). */
    static double forageStock(String activity, int sector) {
        return Math.exp(-Travel.foraged.getOrDefault(activity + ":" + sector, 0.0) / FORAGE_H);
    }

    /** The stock an activity takes from at a sector. */
    static double stockFor(String activity, int sector) { return activity.equals("scavenge") ? stock(sector) : forageStock(activity, sector); }

    /** The work done there: the scavenging for good, the hunting and gathering till the land renews. */
    static void spend(String activity, int sector, double foragerHours) {
        if (foragerHours <= 0) return;
        if (activity.equals("scavenge")) Travel.searched.merge(sector, foragerHours, Double::sum);
        else Travel.foraged.merge(activity + ":" + sector, foragerHours, Double::sum);
    }

    /** One forager's hours: what he could expect of each find, and the hardest need he passed (0 = none). */
    record Expect(double[] count, int hardest) {}

    /**
     * A forager with these skills at {@code activity} for {@code hours} from {@code hour0} on that ground in that season and weather, the
     * scavenging at {@code stock}: each hour's checks (a comparison), the hour shared among the finds he passed by their ground.
     */
    static Expect expect(ToDoubleFunction<String> skill, double[] ground, String activity, int season, double hour0, int hours, String weather, double stock) {
        return expect(skill, ground, activity, season, hour0, hours, weather, stock, 1);
    }

    /** As above for a forager in a party of {@code party} (the finds that need more people are out of reach). */
    static Expect expect(ToDoubleFunction<String> skill, double[] ground, String activity, int season, double hour0, int hours, String weather, double stock,
                         int party) {
        double[] e = new double[CATCHES.size()];
        int hardest = 0;
        int s = Math.max(0, Math.min(3, season));
        for (int h = 0; h < hours; h++) {
            int cond = conditions(hour0 + h + 0.5, weather);
            List<Integer> passed = new ArrayList<>();
            double sum = 0;
            for (int k = 0; k < e.length; k++) {
                Catch c = CATCHES.get(k);
                if (!c.activity().equals(activity) || ground[k] <= 0 || c.season()[s] <= 0 || party < PARTY.getOrDefault(c.key(), 1)) continue;
                int need = c.need() + cond;
                if (skill.applyAsDouble(c.skill()) < need) continue;   // the check: a comparison, no roll
                passed.add(k);
                sum += ground[k] * SHARE.getOrDefault(c.key(), 1.0);
                hardest = Math.max(hardest, need);
            }
            for (int k : passed) {
                Catch c = CATCHES.get(k);
                e[k] += perHourUnits(c) * ground[k] * SHARE.getOrDefault(c.key(), 1.0) / Math.max(1, sum) * c.season()[s] * stock;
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

    /** The rats among {@code small} rats and pigeons caught. */
    static int rats(int small, Random rnd) {
        int r = 0;
        for (int k = 0; k < small; k++) if (rnd.nextDouble() < RAT_SHARE) r++;
        return r;
    }

    /** The chance one of {@code rats} caught bit a forager of no Survival. */
    static double biteChance(int rats) { return Math.min(BITE_MAX, BITE_A_RAT * rats); }

    /**
     * What one forager carries home of {@code n} of each find: item id → units (the animals dressed: 1 kg of meat = 2 portions, as the
     * butcher's, by his Survival's share; the Hunter × 2).
     */
    static Map<String, Integer> items(int[] n, double survival, boolean hunter) {
        Map<String, Integer> r = new LinkedHashMap<>();
        for (var e : units(n, survival, hunter).entrySet()) {
            int v = (int) Math.round(e.getValue());
            String[] k = e.getKey().split("\\|");
            if (v > 0) r.merge(k[0].equals("Chems") ? "chem:" + k[3] : Items.storeId(k[0], Integer.parseInt(k[1]), Integer.parseInt(k[2]), k[3]), v, Integer::sum);
        }
        return r;
    }

    /** A find's row and name: "type|tier|rarity|name" (the base's store takes it so: a crew's haul, TODO 95). */
    static String key(Catch c) { return c.type() + "|" + c.tier() + "|" + c.rarity() + "|" + c.item(); }

    /** {@link #items} unrounded, by {@link #key}: a crew carries the parts of a portion from day to day. */
    static Map<String, Double> units(int[] n, double survival, boolean hunter) {
        double share = Loot.meatShare(survival, null, false) * (hunter ? 2 : 1);
        Map<String, Double> q = new LinkedHashMap<>();
        for (int k = 0; k < n.length; k++) {
            if (n[k] <= 0) continue;
            Catch c = CATCHES.get(k);
            q.merge(key(c), c.dressed() ? n[k] * c.meatKg() * 2 * share : n[k], Double::sum);
        }
        return q;
    }

    /** One forager's hours: what he found (each find's count), what he carries (item id → units), what befell him, the XP's difficulty. */
    record Haul(int[] n, Map<String, Integer> items, List<String> harms, List<String> gm, int hardest) {}

    /**
     * {@code c} at {@code activity} for {@code hours}: the checks, the land's luck, the mishaps (lowered by his Survival); {@code expose}:
     * a mishap's disease rolls on him (a character); a group's statblock is not one person, so its crew's mishaps go to the GM (TODO 95).
     */
    static Haul haul(Character c, double[] ground, String activity, int season, double hour0, int hours, String weather, double stock, Random rnd,
                     boolean expose) {
        return haul(c, ground, activity, season, hour0, hours, weather, stock, rnd, expose, 1);
    }

    /** As above, a forager in a party of {@code party} (the people with him or the crew's members). */
    static Haul haul(Character c, double[] ground, String activity, int season, double hour0, int hours, String weather, double stock, Random rnd,
                     boolean expose, int party) {
        return haul(c, ground, activity, season, hour0, hours, weather, stock, rnd, expose, party, null);
    }

    /** As above with the animals beside them: what they multiply of each find ({@link Training#boost}), null = none. */
    static Haul haul(Character c, double[] ground, String activity, int season, double hour0, int hours, String weather, double stock, Random rnd,
                     boolean expose, int party, double[] boost) {
        double sv = c.skill("Survival");
        Expect ex = expect(c::skill, ground, activity, season, hour0, hours, weather, stock, party);
        int[] n = new int[CATCHES.size()];
        boolean scav = activity.equals("scavenge");
        double more = scav ? (Feats.is(c, "Scrounger") ? 1.25 : 1) * (c.has("Prospector") ? 1.25 : 1) * Laurels.finds(c) : 1;   // TODO 59: one more roll, as one more stack of a place's four
        for (int k = 0; k < n.length; k++) n[k] = draw(ex.count()[k] * more * (boost == null ? 1 : boost[k]), rnd);
        if (scav && Feats.doubleLoot(c)) for (int k = 0; k < n.length; k++) n[k] *= 2;   // TODO 58: Double Loot
        Map<String, Integer> items = items(n, sv, c.hasPerk("Hunter"));
        List<String> harms = new ArrayList<>(), gm = new ArrayList<>();
        double hf = harm(sv);
        switch (activity) {
            case "hunt" -> {
                int rats = rats(n[idx("small")], rnd);
                if (rats > 0 && rnd.nextDouble() < biteChance(rats) * hf && !Feats.escapes(c)) {
                    gm.add(c.name + " bitten by a rat: " + (expose ? Diseases.expose(c, "Rabies", RABID, false, false, rnd) : GM_CALL));
                    harms.add("a rat bit you as you caught them (rats may carry rabies: a vaccine within the weeks before it shows saves)");
                }
            }
            case "gather" -> {
                if (n[idx("mushrooms")] > 0 && rnd.nextDouble() < BAD_MUSHROOM * hf && !Feats.escapes(c)) {
                    gm.add(c.name + " tasted a bad mushroom: " + (expose ? Diseases.expose(c, "Food poisoning", MUSHROOM_SICK, false, false, rnd) : GM_CALL));
                    harms.add("you tasted a mushroom that was not what you took it for");
                }
            }
            default -> {
                double foot = UNDERFOOT * (1 - c.soles()), hand = 1 - UNDERFOOT, u = rnd.nextDouble();   // TODO 123: half of it lies underfoot, his boots stop that
                if (ex.hardest() > 0 && u < Math.min(CUT_MAX, CUT_AN_HOUR * hours) * hf * (foot + hand) && !Feats.escapes(c)) {
                    boolean sole = u < Math.min(CUT_MAX, CUT_AN_HOUR * hours) * hf * foot;
                    gm.add(c.name + (sole ? " stepped on a nail: " : " cut on rusted metal: ") + (expose ? Diseases.expose(c, "Tetanus", CUT_TETANUS, false, false, rnd) + "; "
                            + Diseases.expose(c, "Wound infection", CUT_INFECTION, false, false, rnd) : GM_CALL));
                    harms.add(sole ? "a nail in the rubble went through your sole (tetanus, an infection; sturdier boots stop it)"
                            : "you cut yourself on rusted metal and glass (tetanus, an infection)");
                }
            }
        }
        return new Haul(n, items, harms, gm, ex.hardest());
    }

    /** The share of a town's houses round here (the ground of the household goods). */
    static double built(double[] ground) { for (int k = 0; k < CATCHES.size(); k++) if (CATCHES.get(k).key().equals("household")) return ground[k]; return 0; }

    // ------------------------------------------------------------------ the action
    /** The party spends {@code hours} at {@code activity} where it stands. Returns what happened. */
    static String forage(FalloutakPlugin pl, Player p, String activity, int hours, Random rnd) {
        WorldMap m = Travel.map;
        if (m == null || Double.isNaN(Travel.pi)) return "! no world map is loaded";
        if (!ACTIVITIES.contains(activity)) return "! hunt, gather or scavenge";
        if (!Travel.scene.isEmpty()) return "! an encounter waits (" + Travel.sceneShort() + "): the Travel menu";
        if (Arena.current != null && !Arena.current.over) return "! a fight is on";
        if (hours < 1 || hours > MAX_HOURS) return "! 1 to " + MAX_HOURS + " hours";
        int[] c0 = Travel.cell(Travel.pi, Travel.pj);
        int sector = c0[0] * m.w + c0[1];
        double[] ground = ground(m, c0[0], c0[1]);
        Travel.renew(pl.character(p).day());   // the land renewed since it was last foraged
        double stock = stockFor(activity, sector);
        List<Player> ps = Travel.party(p);
        List<Character> cs = new ArrayList<>();
        for (Player q : ps) cs.add(pl.character(q));
        Character lead = pl.character(p);
        Travel.dayWeather(lead);
        String stop = Travel.cover(cs);   // TODO 75
        if (!stop.isEmpty()) return stop;
        double soot = Travel.soot(lead);
        double hour0 = lead.hourOfDay();
        Travel.Walk wk = Travel.stay(hours, hour0, Travel.geiger(pl, ps), rnd);   // the world goes on: something may come; 77th: the hot patch
        Lessons.did("forage");   // TODO 301
        int spent = (int) Math.max(1, Math.round(wk.hours()));
        StringBuilder out = new StringBuilder(String.format(Locale.ROOT, "%s, %d h %s (%s, %s):", activityName(activity), spent, Travel.where(),
                WorldMap.SEASONS[Travel.season], Travel.weather));
        List<String> gm = new ArrayList<>();
        int foragers = 0, party = (int) cs.stream().filter(x -> !x.dead).count() + Vehicles.hands(Vehicles.with(pl.production, Vehicles.PARTY));   // 72nd: the people who can carry or push a find home; the 199th: their cart
        int alive = (int) cs.stream().filter(x -> !x.dead).count();
        double[] boost = Programs.boost(pl.roster.pop, ps, alive, Training.boost(pl.production, null, alive));   // the 200th: their animals' noses; TODO 230: their robots' eyes
        for (int x = 0; x < ps.size(); x++) {
            Player q = ps.get(x);
            Character c = cs.get(x);
            if (c.dead) continue;
            foragers++;
            Haul h = haul(c, ground, activity, Travel.season, hour0, spent, Travel.weather, stock, rnd, true, party, boost);
            int[] got = h.n();
            Map<String, Integer> its = h.items();
            List<String> odd = new ArrayList<>();
            for (int k = 0; k < got.length; k++) {   // TODO 94: a hidden quest's creature among a player's catch (never a crew's): no food
                String t = got[k] > 0 ? Quests.onCatch(q, c, CATCHES.get(k).key(), got[k], rnd) : null;
                if (t == null) continue;
                odd.add(t);
                got = got.clone();
                got[k]--;
                its = items(got, c.skill("Survival"), c.hasPerk("Hunter"));
            }
            List<ItemStack> all = new ArrayList<>();
            for (var e : its.entrySet()) all.addAll(Arena.stacks(e.getKey(), e.getValue()));
            List<String> found = new ArrayList<>();
            for (int k = 0; k < got.length; k++) if (got[k] > 0) found.add(got[k] + " " + CATCHES.get(k).name());
            String boot = Laurels.boot(c, activity, found.isEmpty(), rnd);   // Trap Works
            if (!boot.isEmpty()) { all.addAll(Arena.stacks(Laurels.BOOT, 1)); found.add("only " + boot + " in the trap"); }
            Loot.give(q, all);
            StringBuilder l = new StringBuilder(c.name + " (Survival " + Math.round(c.skill("Survival")) + "): ");
            if (h.hardest() == 0) l.append("nothing within your skill here at this hour and weather");
            else l.append(found.isEmpty() ? "nothing found" : String.join(", ", found)).append(all.isEmpty() ? "" : ": " + Arena.spoilsText(all));
            for (String hm : h.harms()) l.append(". ").append(hm.substring(0, 1).toUpperCase(Locale.ROOT)).append(hm.substring(1));
            for (String t : odd) l.append(". ").append(t);
            if (h.hardest() > 0) l.append(". ").append(pl.roster.award(q, Math.max(10, h.hardest()), activityName(activity).toLowerCase(Locale.ROOT)
                    + " (the check, difficulty " + h.hardest() + ")"));
            out.append("\n").append(l);
            gm.addAll(h.gm());
            gm.add(c.name + ": " + (found.isEmpty() ? "nothing" : String.join(", ", found)));
        }
        if (activity.equals("scavenge")) out.append(Locks.told(Locks.find(sector, (double) foragers * spent, built(ground), stock, rnd)));   // TODO 136
        spend(activity, sector, (double) foragers * spent);
        List<String> news = new ArrayList<>();
        for (Character c : cs) {   // time passes for the whole party, moving about outside
            c.outside = true;
            c.walking = true;
            c.walkKmh = KMH;
            c.locationRads = (wk.hours() > 0 ? wk.rads() / wk.hours() : 0) + soot;   // 77th: the hot patch where they forage; the black rain's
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
        tellGm("forage (" + activity + "): " + spent + " h " + Travel.where() + ": " + String.join("; ", gm));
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
        Travel.dayWeather(c);
        int[] c0 = Travel.cell(Travel.pi, Travel.pj);
        double[] ground = ground(m, c0[0], c0[1]);
        int cond = conditions(c.hourOfDay(), Travel.weather);
        int s = Math.max(0, Math.min(3, Travel.season));
        lines.add(line("The party is " + Travel.where() + "; " + c.timeText() + " · " + WorldMap.SEASONS[s] + ", " + Travel.weather
                + (cond > 0 ? " (every need +" + cond + " now: the light and the weather)" : "") + ". The land within ~0.7 km:", NamedTextColor.WHITE));
        for (String a : ACTIVITIES) {
            List<String> none = new ArrayList<>();
            boolean any = false;
            lines.add(line(activityName(a) + String.format(Locale.ROOT, a.equals("scavenge") ? " (the stock here: %d %% left)" : " (the land here: %d %% left, renewing)",
                    Math.round(100 * stockFor(a, c0[0] * m.w + c0[1]))) + ":", NamedTextColor.GOLD));
            for (int k = 0; k < CATCHES.size(); k++) {
                Catch ct = CATCHES.get(k);
                if (!ct.activity().equals(a)) continue;
                if (ground[k] <= 0 || ct.season()[s] <= 0) { none.add(ct.name().replaceFirst("^(portions|doses|lots) of ", "")); continue; }
                any = true;
                int need = ct.need() + cond;
                double sk = c.skill(ct.skill());
                lines.add(line(String.format(Locale.ROOT, " %s: %d %%%s · %s %d (you %d: %s)", ct.name().replaceFirst("^(portions|doses|lots) of ", ""),
                        Math.round(100 * ground[k]), ct.season()[s] < 1 ? String.format(Locale.ROOT, ", %s × %s", WorldMap.SEASONS[s], Txt.f(ct.season()[s])) : "",
                        ct.skill(), need, Math.round(sk), sk >= need ? "yes" : "no"), sk >= need ? NamedTextColor.GREEN : NamedTextColor.YELLOW));
            }
            if (!none.isEmpty()) lines.add(line(" none near" + (any ? "" : " or out of season") + ": " + String.join(", ", none), NamedTextColor.DARK_GRAY));
            if (any && Travel.scene.isEmpty())
                for (int h : HOURS)
                    b.add(btn(activityName(a) + ": " + h + " h", "every one of the party checked each hour (the night and the weather raise the needs); "
                            + "the hour shared among what he can find", x -> { say(x, forage(pl, x, a, h, pl.rnd)); Travel.menu(pl, x); }));
        }
        lines.add(line("The animals are dressed as raw food, the meat by your Survival. Survival lowers the mishaps: rats bite (rabies), a bad "
                + "mushroom, cuts on rusted metal. Time passes for the whole party, and something may come upon you.", NamedTextColor.GRAY));
        List<String> shut = Locks.known();
        if (!shut.isEmpty()) lines.add(line("Locked, for somebody to open: " + String.join("; ", shut) + ".", NamedTextColor.GOLD));
        Locks.buttons(pl, b, x -> menu(pl, x));
        Menus.menu(p, "Forage here", lines, List.of(), b, x -> Travel.menu(pl, x), 3);
    }
}
