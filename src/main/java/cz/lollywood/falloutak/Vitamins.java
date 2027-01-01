package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.line;
import static cz.lollywood.falloutak.Menus.say;
import static cz.lollywood.falloutak.Menus.tellGm;

/**
 * TODO 2, THE SHELTER'S VITAMIN C AND ITS RATIONING (Lore `04b` §5, `12-PROLOGUE` §3b; only in the prologue, RULED 11-28). Marek 11-15:
 * *"scurvy - perfect test here. I would add some potatos and maybe some vitamins, but in small quantities to make sure they do not need to
 * get away too early (give them at least a year)."*; 12-23, the 196th: *"the pills+potatoes should last at least a year ... so that should not
 * be an issue"*; the 197th: *"lets only make this happen optimally once players win. So that there is penality - aka slightly suboptimal
 * usage."* RULED: 45 portions of potatoes (they keep half a year) and 55 tablets a person, one every 4th day enough; the beans
 * sprouted the knowledge test, by a Survival or Medicine check or a player's own knowledge. Mine: the page, the need, what scurvy does to
 * the groups.
 * <ul>
 *   <li><b>the kitchen's ration</b>: a portion of potatoes, then a tablet for everybody, the dry food else. Until a player leads nobody counts it:
 *   every 3rd day ({@link #UNCOUNTED}), a quarter of it wasted, ~300 days in all; from the day one leads every 4th ({@link #counted}), which is
 *   enough: a year and more when they win in the first two months; who leads may give it out more often;</li>
 *   <li><b>when it runs low</b> ({@link #LOW} days left) the beans: a check, or the GM's word for what a player knows; nobody has to obey for that;</li>
 *   <li><b>past the end of it</b> the people sicken together, stage by stage ({@link #STAGE_WORK}); the sprouts cure it.</li>
 * </ul>
 */
final class Vitamins {
    private Vitamins() {}

    /** The need of the check (Survival or Medicine; under it a chance, once a week each). */
    static final double SPROUT = 50;
    /** So many days before the end everybody hears that it runs low, and the page asks where more comes from. */
    static final int LOW = 60;
    /** The potatoes of day D keep half a year in the food store (RULED, round 9). */
    static final int KEEPS = 180;
    /** What it does to a group at each stage (Minor, Advanced, Critical, Deadly): its work, its mood. */
    static final double[] STAGE_WORK = {0.95, 0.8, 0.5, 0.3}, STAGE_MOOD = {-3, -8, -15, -20};
    /** What the sprouts are worth to a leader. */
    static final double THANKS = 5, DAYS = 60;
    /** The bunks the base package was counted for ({@code shelter_stores}). */
    static final int BUNKS = 116;
    static final List<Integer> PLANS = List.of(4, 2, 1);
    /** Before a player leads the kitchen gives it out this often, and nobody asks how long it lasts. */
    static final int UNCOUNTED = 3;
    static final String BEANS = "Beans kept wet in a cloth sprout in four days, and a sprout has the vitamin C that the dry bean has not.";

    static final class State {
        /** The people's days without vitamin C (04b §5: +1 a day without, −3 with). */
        double days;
        /** The plan: a portion or a tablet each every so many days. */
        int every = 4;
        /** The beans sprout. */
        boolean sprouts;
        /** The potatoes and the bottles come with each group that comes down (else all of the bunks' are in the store). */
        boolean perHead;
        /** The kitchen's tablets: its own box, not the store's medicines (their row is one for all of them: a fever would be treated with these). */
        int tablets;
        /** The last check of each player; the news told once. */
        Map<String, Long> tried = new LinkedHashMap<>();
        Set<String> said = new LinkedHashSet<>();
        int stage = -1;

        /** Does the kitchen give it out on this day. */
        boolean due(long day) { return every <= 1 || Math.floorMod(day, (long) every) == 0; }

        /** The kitchen keeps the fresh food for its days, and cooks the dry. */
        boolean keeps() { return !sprouts; }

        /** The beans give it: they sprout, and there are some. */
        boolean sprouting(Base base) { return sprouts && base != null && base.count("Food", 3, 4) > 0; }

        /** So many tablets given out, at most what there is. */
        int give(int n) { int k = Math.min(tablets, n); tablets -= k; return k; }

        /** The people's day: so many of them, so many portions with vitamin C among what they ate. */
        void day(Base base, int people, int fresh, boolean due) {
            if (people <= 0) return;
            double share = sprouting(base) ? 1 : Math.min(people, fresh + (due ? give(Math.max(0, people - fresh)) : 0)) / (double) people;
            days = Math.max(0, days + (1 - share) - 3 * share);
        }
    }

    /** Does this row's food hold vitamin C (Tier III-IV, but the sealed dry stores R4: the 144th). */
    static boolean holds(int tier, int rarity) { return tier >= 3 && !(tier == 3 && rarity == 4); }

    /** Why a job cannot take the sealed dry stores (Food III R4) for what its recipe names: rice is no potato, and sauerkraut of flour has no vitamin C. */
    static String refusal(Production.Recipe r, int rarity) {
        if (rarity == 4) for (Production.Ttr i : r.inputs) if (i.sets_rarity && i.type.equals("Food") && i.tier == 3 && i.items != null && !i.items.isEmpty())
            for (Production.Stock s : Production.SHELTER_STORES) if (s.type.equals("Food") && !holds(s.tier, s.rarity) && s.names.stream().noneMatch(i.items::contains))
                return r.name + " takes " + String.join(" or ", i.items).toLowerCase(java.util.Locale.ROOT) + ": the sealed stores are rice, flour, beans, grain and tins (pick another rarity)";
        return null;
    }

    /** The kitchen's order: the best tier first; while it keeps the fresh ({@code keep}), a hot meal, then the sealed dry stores before everything. */
    static List<int[]> rows(boolean keep) {
        List<int[]> l = new ArrayList<>();
        if (keep) { l.add(new int[]{3, 3}); l.add(new int[]{3, 4}); }
        for (int t : new int[]{4, 3, 2, 1}) for (int r = 1; r <= 4; r++) if (!keep || t != 3 || r < 3) l.add(new int[]{t, r});
        return l;
    }

    /** The day's portion with vitamin C: a hot meal, the potatoes (they rot), the kept food, the 2040s rations last. */
    static final List<int[]> FRESH = List.of(new int[]{3, 3}, new int[]{3, 1}, new int[]{3, 2}, new int[]{4, 1}, new int[]{4, 2}, new int[]{4, 3}, new int[]{4, 4});

    static int fresh(Base base) {
        int n = 0;
        if (base != null) for (int[] x : FRESH) n += base.count("Food", x[0], x[1]);
        return n;
    }

    /** The shelter's first half year: the potatoes in its food store are all of one age and do not rot yet. */
    static boolean keeping(Production pr) { return pr.prologue && pr.day - pr.prologueStart / 24 <= KEEPS; }

    /** What of the shelter's stores is counted by the head (the potatoes, the tablets); the rest stands there on day D whoever comes. */
    static boolean share(Production.Stock s) { return s.type.equals("Medicine") || s.type.equals("Food") && holds(s.tier, s.rarity); }

    /** The people who come down bring their share of the bunks' potatoes and tablets (RULED: 45 and 55 a person). */
    static void arrive(Production pr, Base base, int heads) {
        if (!pr.vit.perHead || base == null) return;
        for (Production.Stock s : Production.SHELTER_STORES) {
            if (!share(s)) continue;
            int n = (int) Math.ceil(s.count * heads / (double) BUNKS - 1e-9);   // a bottle begun is a bottle
            if (s.type.equals("Medicine")) pr.vit.tablets += n * Meds.VITAMIN_C_DAYS; else base.addUnits(s.type, s.tier, s.rarity, n, s.names);
        }
    }

    /** The prologue begins in a shelter stocked before it: the bottles go from the medicines into the kitchen's box; it ends: what is left goes back. */
    static void box(Production pr, Base base, boolean in) {
        Production.Stock s = Production.SHELTER_STORES.stream().filter(x -> x.type.equals("Medicine")).findFirst().orElse(null);
        if (s == null || base == null) return;
        int n = in ? Math.min(s.count, base.count(s.type, s.tier, s.rarity)) : pr.vit.tablets / Meds.VITAMIN_C_DAYS;
        if (n <= 0) return;
        if (in) base.takeUnits(s.type, s.tier, s.rarity, n); else base.addUnits(s.type, s.tier, s.rarity, n, s.names);
        pr.vit.tablets = in ? pr.vit.tablets + n * Meds.VITAMIN_C_DAYS : 0;
    }

    // ------------------------------------------------------------------ what it does
    static int stage(Production pr) { return pr == null ? -1 : Conditions.stage(pr.vit.days, Conditions.SCURVY_AT); }

    /** The people's work with it (the whole shelter eats from one kitchen). */
    static double work(Production pr) { int s = stage(pr); return s < 0 ? 1 : STAGE_WORK[s]; }

    /** The groups' mood line, live. */
    static void mood(Production pr, List<Population.Group> ours) {
        int s = stage(pr);
        for (Population.Group g : ours) Society.live(g.moodLines, "scurvy", s < 0 ? "" : Conditions.SCURVY[s].toLowerCase(java.util.Locale.ROOT), s < 0 ? 0 : STAGE_MOOD[s]);
    }

    /** How many days the fresh food and the tablets last so many mouths by a plan. */
    static int lasts(int fresh, int tablets, int mouths, int every) { return mouths <= 0 ? 0 : (int) Math.floor((fresh + tablets) * (double) every / mouths); }

    static int lasts(FalloutakPlugin pl, int every) { return lasts(fresh(pl.base), pl.production.vit.tablets, mouths(pl), every); }

    /** A player leads and has it counted: every 4th day is enough; how much longer it lasts. */
    static List<String> counted(FalloutakPlugin pl) {
        State v = pl.production.vit;
        if (v.every != UNCOUNTED || v.sprouts) return List.of();
        int was = lasts(pl, UNCOUNTED);
        v.every = PLANS.get(0);
        return List.of("* The vitamin C is counted at last: every 4th day is enough for everybody, so it lasts " + lasts(pl, v.every) + " days more instead of " + was + ".");
    }

    /** The people, and the characters who eat with them. */
    private static int mouths(FalloutakPlugin pl) { return Math.max(1, pl.roster.pop.total() + pl.shelterWorld().here().size()); }

    static String plan(int every) { return switch (every) { case 1 -> "every day"; case 2 -> "every 2nd day"; case 3 -> "every 3rd day"; default -> "every " + every + "th day"; }; }

    // ------------------------------------------------------------------ the news
    /** What changed since the last look: the "* " lines everybody hears. */
    static List<String> news(FalloutakPlugin pl) {
        State v = pl.production.vit;
        List<String> l = new ArrayList<>();
        if (!pl.production.prologue) return l;
        if (fresh(pl.base) > 0 || v.tablets > 0) v.said.add("came");
        if (v.said.contains("came") && !v.sprouts) {
            int left = lasts(pl, v.every);
            if (fresh(pl.base) == 0 && v.said.add("fresh")) l.add("* The last of the potatoes is eaten: from now on a vitamin C tablet for everybody " + plan(v.every) + ".");
            if (left <= LOW && left > 0 && v.said.add("low")) l.add("* The vitamin C lasts " + left + " days more (The shelter, The food store).");
            if (left == 0 && v.said.add("tablets")) l.add("* The last vitamin C tablet is gone.");
        }
        int s = stage(pl.production);
        if (s != v.stage) {
            if (s > v.stage) l.add("* " + Conditions.SCURVY[s] + " in the shelter: " + switch (s) {
                case 0 -> "everybody is tired and sore, gums bleed at breakfast"; case 1 -> "teeth are loose, bruises come from nothing, no wound heals";
                case 2 -> "old wounds open, half of the people cannot get up"; default -> "people begin to die (the GM's)"; } + " (" + (v.sprouts ? "it will pass" : "The shelter, The food store") + ").");
            else if (s < 0) l.add("* The scurvy is over: everybody is well again.");
            v.stage = s;
        }
        return l;
    }

    /** The tutorial's line, "" when nothing presses. */
    static String next(FalloutakPlugin pl) {
        State v = pl.production.vit;
        if (v.sprouts) return "";
        if (stage(pl.production) >= 0) return "the people have scurvy: The food store";
        if (v.said.contains("low")) return "the vitamin C runs out: where could more of it come from? (The food store)";
        return "";
    }

    // ------------------------------------------------------------------ the page
    private static void keep(FalloutakPlugin pl) { pl.production.save(); pl.roster.save(); pl.base.save(); ShelterPeople.save(); }

    static double skill(Character c) { return Math.max(c.skill("Survival"), c.skill("Medicine")); }

    /** The check, by the better of Survival and Medicine: "" when it went well, else why not. */
    static String check(FalloutakPlugin pl, String id, double skill, double need, long day) {
        State v = pl.production.vit;
        long last = v.tried.getOrDefault(id, -1000L);
        if (day < last + ShelterPeople.WEEK) return "! you have thought about it: again in " + (last + ShelterPeople.WEEK - day) + " days, or somebody else";
        double ch = Rules.criticalChance(skill, need);
        if (!Rules.sure(ch)) {
            v.tried.put(id, day);   // a sure one costs nothing
            if (pl.rnd.nextDouble() * 100 >= ch && !Feats.breaks(Feats.hand)) return "You find nothing. Somebody else may.";
        }
        return "";
    }

    /** The beans sprout, by a player ("" = the GM's word for what the players knew). */
    static void sprout(FalloutakPlugin pl, String who) {
        State v = pl.production.vit;
        v.sprouts = true;
        if (!who.isEmpty() && !ShelterPeople.obeyed(pl)) ShelterPeople.deed(pl, who, "sprouts on every plate");
        else for (Population.Group g : ShelterPeople.groups(pl)) Society.add(g.loyaltyLines, "scurvy", "sprouts on every plate", THANKS, DAYS, pl.roster.pop.worldHours);
        ShelterPeople.tell(pl, List.of("* " + (who.isEmpty() ? "Somebody" : who) + " knew it. " + BEANS + " There is enough for everybody, for years."));
        keep(pl);
    }

    static void page(FalloutakPlugin pl, Player p) {
        State v = pl.production.vit;
        Character c = pl.character(p);
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        long day = Prologue.day(pl);
        String id = p.getUniqueId().toString();
        int fresh = fresh(pl.base), tablets = v.tablets, s = stage(pl.production);
        boolean mine = Cos.created(c) && !c.name.isBlank();
        lines.add(line("The food lasts everybody " + Math.round(ShelterYear.days(pl.shelterWorld())) + " days by today's rations.", NamedTextColor.WHITE));
        lines.add(line("Sealed dry food: " + pl.base.count("Food", 3, 4) + " portions of rice, flour, beans, grain and tins. Fresh and kept: " + fresh + ". Vitamin C tablets: " + tablets + ".", NamedTextColor.GRAY));
        if (s >= 0) lines.add(line(Conditions.SCURVY[s] + " in the shelter, day " + Math.round(v.days) + " without vitamin C: the people work at " + Math.round(100 * STAGE_WORK[s]) + " %.", NamedTextColor.RED));
        if (v.sprouting(pl.base)) lines.add(line("The beans sprout: everybody has vitamin C every day" + (v.days > 0 ? ", and the scurvy passes by three days a day" : "") + ". The tablets keep for years.", NamedTextColor.GREEN));
        else {
            int left = lasts(pl, v.every);
            lines.add(line("The dry food has no vitamin C: the kitchen gives everybody a portion of potatoes " + plan(v.every) + ", then a tablet. That lasts " + left + " days more" + (v.every < 4 ? "; every 4th day would be enough and last " + lasts(pl, 4)
                    + (ShelterPeople.obeyed(pl) ? "" : ": whoever leads must order it") : "") + ".", NamedTextColor.YELLOW));
            if (ShelterPeople.obeyed(pl, p)) for (int e : PLANS) if (e != v.every) b.add(btn("Give it out " + plan(e), "it lasts " + lasts(pl, e) + " days" + (e < 4 ? "; more than anybody needs, but who has scurvy recovers faster" : ""),
                    x -> { v.every = e; ShelterPeople.tell(pl, List.of("* Vitamin C is given out " + plan(e) + " from today.")); keep(pl); page(pl, x); }));
            if (mine && (left <= LOW || s >= 0)) b.add(btn("Where could more of it come from?", "Survival or Medicine " + Txt.f(SPROUT) + " (the better of yours " + Math.round(skill(c)) + "), under it a chance, once a week", x -> {
                String r = Feats.by(pl.character(x), () -> check(pl, id, skill(pl.character(x)), SPROUT, day));
                if (r.isEmpty()) { pl.roster.award(x, Rules.checkXp(SPROUT, false), "vitamin C out of nothing"); sprout(pl, c.name); } else say(x, r);
                keep(pl);
                page(pl, x);
            }));
        }
        if (!v.sprouts) b.add(btn("I know what to do", "what you know yourself counts: tell the GM", x -> Menus.ask(x, "The food store", "What do you do? The GM decides.",
                List.of(Ui.In.text("i", Component.text("Your idea")).maxLength(200).build()),
                Menus.form("Tell the GM", "", (t, y) -> { tellGm("shelter: " + y.getName() + " on the food: " + t.getText("i")); say(y, "The GM has it."); page(pl, y); }), y -> page(pl, y))));
        Menus.menu(p, "The food store", lines, b, x -> Prologue.menu(pl, x));
    }

    /** The GM's part of the prologue's page. */
    static void gmButtons(FalloutakPlugin pl, List<Component> lines, List<Ui.Btn> b) {
        State v = pl.production.vit;
        lines.add(line("Vitamin C: " + (v.sprouts ? "the beans sprout" : plan(v.every) + ", " + lasts(pl, v.every) + " days more") + "; the people's scurvy day " + Math.round(v.days) + ".", NamedTextColor.GRAY));
        if (!v.sprouts) b.add(btn("They know to sprout the beans", "a player's own knowledge, a book: the scurvy test is passed", x -> { sprout(pl, ""); Prologue.gmMenu(pl, x); }));
    }
}
