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
 * get away too early (give them at least a year)."*; the knowledge test: the beans sprouted, by a Survival or Medicine check or a player's
 * own knowledge (RULED); 45 portions of potatoes and 55 tablets a person, one every 4th day enough (RULED). Mine: the pages, the needs, what
 * scurvy does to the groups, and that the people help themselves in the end.
 * <ul>
 *   <li><b>as it comes</b> (nobody rations): the kitchen cooks the best food first, so the potatoes are gone in two weeks; then a tablet a day
 *   each, gone in two months more;</li>
 *   <li><b>counted</b> (a check): how long it lasts, and the plan of the one who leads: a portion or a tablet for everybody every day, every 2nd
 *   or every 4th, the potatoes first (they rot in half a year), the dry food else;</li>
 *   <li><b>sprouted</b> (a check once the fresh food is gone, or the GM's word for a player's own knowledge): the dry beans give it from then
 *   on, nobody has to obey for that;</li>
 *   <li><b>nobody acts</b>: the people sicken slowly together ({@link #STAGE_WORK}), and at {@link #FOLK} days an old woman remembers the beans:
 *   nobody dies of it, but it costs months of work, the mood, and the leader's name.</li>
 * </ul>
 */
final class Vitamins {
    private Vitamins() {}

    /** The needs of the two checks (Survival or Medicine; under them a chance, once a week each). */
    static final double COUNT = 40, SPROUT = 50;
    /** The people's scurvy days at which they help themselves (Advanced since 60, Critical would be 90). */
    static final double FOLK = 80;
    /** The potatoes keep half a year in the food store ({@link Spoil}). */
    static final double KEEPS = 180;
    /** What it does to a group at each stage (Minor, Advanced, Critical, Deadly): its work, its mood. */
    static final double[] STAGE_WORK = {0.95, 0.8, 0.5, 0.3}, STAGE_MOOD = {-3, -8, -15, -20};
    /** The leader's name for it: they sickened and he did nothing; they were told in time. */
    static final double BLAME = -10, THANKS = 5, DAYS = 60;
    /** The bunks the base package was counted for ({@code shelter_stores}). */
    static final int BUNKS = 116;
    static final List<Integer> PLANS = List.of(0, 1, 2, 4);
    static final String BEANS = "Beans kept wet in a cloth sprout in four days, and a sprout has the vitamin C that the dry bean has not.";

    static final class State {
        /** The people's days without vitamin C (04b §5: +1 a day without, −3 with). */
        double days;
        /** The plan: 0 as it comes, else a portion or a tablet each every so many days. */
        int every;
        /** The store was counted; the beans sprout; the people came to it by themselves. */
        boolean counted, sprouts, folk;
        /** The potatoes and the bottles come with each group that comes down (else all of the bunks' are in the store). */
        boolean perHead;
        /** The bottles in the store that are vitamin C (their row holds other medicines too), and the tablets of the opened one. */
        int bottles, loose;
        /** The last check of each player; the news told once. */
        Map<String, Long> tried = new LinkedHashMap<>();
        Set<String> said = new LinkedHashSet<>();
        int stage = -1;

        /** Does the kitchen give it out on this day. */
        boolean due(long day) { return every <= 1 || Math.floorMod(day, (long) every) == 0; }

        /** The kitchen keeps the fresh food for its days, and cooks the dry. */
        boolean keeps() { return every > 0 && !sprouts; }

        /** The beans give it: they sprout, and there are some. */
        boolean sprouting(Base base) { return sprouts && base != null && base.count("Food", 3, 4) > 0; }

        int tablets(Base base) { return base == null ? loose : loose + Meds.VITAMIN_C_DAYS * Math.min(bottles, base.count("Medicine", 3, 1)); }

        /** So many tablets given out, at most what there is. */
        int give(Base base, int n) {
            int got = 0;
            while (got < n) {
                if (loose == 0) {
                    if (bottles <= 0 || base == null || base.count("Medicine", 3, 1) <= 0) break;
                    base.takeUnits("Medicine", 3, 1, 1);
                    bottles--;
                    loose = Meds.VITAMIN_C_DAYS;
                }
                int k = Math.min(loose, n - got);
                loose -= k;
                got += k;
            }
            return got;
        }

        /** The people's day: so many of them, so many portions with vitamin C among what they ate; true when the beans had to come from them. */
        boolean day(Base base, int people, int fresh, boolean due) {
            if (people <= 0) return false;
            double share = sprouting(base) ? 1 : !due ? 0 : Math.min(people, fresh + give(base, Math.max(0, people - fresh))) / (double) people;
            days = Math.max(0, days + (1 - share) - 3 * share);
            if (days < FOLK || sprouts || base.count("Food", 3, 4) <= 0) return false;
            return sprouts = folk = true;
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

    /** The kitchen's order: the best tier first; when it keeps the fresh, the sealed dry stores before everything. */
    static List<int[]> rows(boolean keep) {
        List<int[]> l = new ArrayList<>();
        if (keep) l.add(new int[]{3, 4});
        for (int t : new int[]{4, 3, 2, 1}) for (int r = 1; r <= 4; r++) if (!keep || t != 3 || r != 4) l.add(new int[]{t, r});
        return l;
    }

    static int fresh(Base base) {
        int n = 0;
        if (base != null) for (int[] x : rows(false)) if (holds(x[0], x[1])) n += base.count("Food", x[0], x[1]);
        return n;
    }

    /** The people who come down bring their share of the bunks' potatoes and tablets (RULED: 45 and 55 a person). */
    static void arrive(Production pr, Base base, int heads) {
        if (!pr.vit.perHead || base == null) return;
        for (Production.Stock s : Production.SHELTER_STORES) {
            if (s.type.equals("Food") && !holds(s.tier, s.rarity)) continue;
            int n = Math.round(s.count * heads / (float) BUNKS);
            base.addUnits(s.type, s.tier, s.rarity, n, s.names);
            if (s.type.equals("Medicine")) pr.vit.bottles += n;
        }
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

    /** How many days the fresh food and the tablets last so many mouths by a plan, the potatoes rotting as they lie. */
    static int lasts(double fresh, double tablets, int mouths, int every) {
        if (mouths <= 0) return 0;
        double meals = every == 0 ? Production.MEALS : 1.0 / every, tab = every == 0 ? 1 : 1.0 / every;
        int d = 0;
        for (; d < 5000 && fresh > mouths * meals; d++) fresh -= fresh / KEEPS + mouths * meals;
        return d + (int) Math.floor(tablets / (mouths * tab));
    }

    private static int lasts(FalloutakPlugin pl, int every) { return lasts(fresh(pl.base), pl.production.vit.tablets(pl.base), mouths(pl), every); }

    private static int mouths(FalloutakPlugin pl) { return Math.max(1, pl.roster.pop.total()); }

    static String plan(int every) {
        return switch (every) { case 0 -> "as it comes"; case 1 -> "every day"; case 2 -> "every 2nd day"; default -> "every " + every + "th day"; };
    }

    // ------------------------------------------------------------------ the news
    /** What changed since the last look: the "* " lines everybody hears. */
    static List<String> news(FalloutakPlugin pl) {
        State v = pl.production.vit;
        List<String> l = new ArrayList<>();
        if (!pl.production.prologue) return l;
        boolean came = v.bottles > 0 || v.loose > 0 || v.said.contains("came") || fresh(pl.base) > 0;
        if (came) v.said.add("came");
        if (came && !v.sprouts && fresh(pl.base) == 0 && v.said.add("fresh"))
            l.add("* The last of the potatoes is eaten: rice, flour, beans and tins from now on" + (v.tablets(pl.base) > 0 ? ", and the vitamin C tablets" : "") + ".");
        if (came && !v.sprouts && fresh(pl.base) == 0 && v.tablets(pl.base) == 0 && v.said.add("tablets")) l.add("* The last vitamin C tablet is gone.");
        if (v.folk && v.said.add("folk")) {
            for (Population.Group g : ShelterPeople.groups(pl)) Society.add(g.loyaltyLines, "scurvy", "our gums bled and nobody did a thing", BLAME, DAYS, pl.roster.pop.worldHours);
            l.add("* An old woman remembers what her grandmother did in winter. " + BEANS + " She has set out the first jars; nobody had asked her.");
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
        if (v.said.contains("fresh") && !v.counted) return "the fresh food is gone: count what is left (The food store)";
        if (v.counted && v.every == 0 && ShelterPeople.obeyed(pl) && v.tablets(pl.base) + fresh(pl.base) > 0) return "the vitamin C needs a plan (The food store)";
        return "";
    }

    // ------------------------------------------------------------------ the page
    private static void keep(FalloutakPlugin pl) { pl.production.save(); pl.roster.save(); pl.base.save(); ShelterPeople.save(); }

    static double skill(Character c) { return Math.max(c.skill("Survival"), c.skill("Medicine")); }

    /** One of the two checks, by the better of Survival and Medicine: "" when it went well, else why not. */
    static String check(FalloutakPlugin pl, String id, double skill, double need, long day) {
        State v = pl.production.vit;
        long last = v.tried.getOrDefault(id, -1000L);
        if (day < last + ShelterPeople.WEEK) return "! you have thought about it: again in " + (last + ShelterPeople.WEEK - day) + " days, or somebody else";
        double ch = Rules.criticalChance(skill, need);
        if (!Rules.sure(ch)) {
            v.tried.put(id, day);   // a sure one costs nothing
            if (pl.rnd.nextDouble() * 100 >= ch) return "You find nothing. Somebody else may.";
        }
        return "";
    }

    /** The beans sprout, by a player ("" = the GM's word for what the players knew). */
    static void sprout(FalloutakPlugin pl, String who) {
        State v = pl.production.vit;
        v.counted = v.sprouts = true;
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
        int fresh = fresh(pl.base), tablets = v.tablets(pl.base), s = stage(pl.production);
        boolean mine = Cos.created(c) && !c.name.isBlank();
        lines.add(line("The food lasts everybody " + Math.round(ShelterYear.days(pl.shelterWorld())) + " days by today's rations.", NamedTextColor.WHITE));
        lines.add(line("Sealed dry food: " + pl.base.count("Food", 3, 4) + " portions of rice, flour, beans, grain and tins. Fresh and kept: " + fresh + ". Vitamin C tablets: " + tablets + ".", NamedTextColor.GRAY));
        if (s >= 0) lines.add(line(Conditions.SCURVY[s] + " in the shelter, day " + Math.round(v.days) + " without vitamin C: the people work at " + Math.round(100 * STAGE_WORK[s]) + " %.", NamedTextColor.RED));
        double sk = skill(c);
        String your = " (the better of yours " + Math.round(sk) + "), under it a chance, once a week";
        if (v.sprouting(pl.base)) lines.add(line("The beans sprout: everybody has vitamin C every day" + (v.days > 0 ? ", and the scurvy passes by three days a day" : "") + ". The tablets keep for years.", NamedTextColor.GREEN));
        else if (!v.counted) {
            if (mine) b.add(btn("Count it: what is missing here?", "Survival or Medicine " + Txt.f(COUNT) + your, x -> {
                String r = check(pl, id, skill(pl.character(x)), COUNT, day);
                if (r.isEmpty()) {
                    v.counted = true;
                    pl.roster.award(x, Rules.checkXp(COUNT, false), "the food store counted");
                    ShelterPeople.tell(pl, List.of("* " + c.name + " has counted the food. The dry food lasts for years and has no vitamin C; the potatoes and the tablets have it, and as they are eaten now they are gone in "
                            + lasts(pl, 0) + " days. One portion or tablet every 4th day keeps scurvy away: that way they last " + lasts(pl, 4) + "."));
                } else say(x, r);
                keep(pl);
                page(pl, x);
            }));
        } else {
            lines.add(line("Vitamin C is given out " + plan(v.every) + ": it lasts " + lasts(pl, v.every) + " days more. One portion or tablet every 4th day keeps scurvy away.", NamedTextColor.YELLOW));
            if (!ShelterPeople.obeyed(pl, p)) lines.add(line("The kitchen cooks what it likes. " + ShelterPeople.NOT_YET, NamedTextColor.RED));
            else for (int e : PLANS) if (e != v.every) b.add(btn("Give it out " + plan(e), (e == 0 ? "the potatoes with every meal, then a tablet a day" : "the potatoes first, they rot; then the tablets; the dry food for the rest")
                    + ": " + lasts(pl, e) + " days", x -> { v.every = e; ShelterPeople.tell(pl, List.of("* Vitamin C is given out " + plan(e) + " from today.")); keep(pl); page(pl, x); }));
            if (fresh == 0 || s >= 0) {
                if (mine) b.add(btn("Where could more of it come from?", "Survival or Medicine " + Txt.f(SPROUT) + your, x -> {
                    String r = check(pl, id, skill(pl.character(x)), SPROUT, day);
                    if (r.isEmpty()) { pl.roster.award(x, Rules.checkXp(SPROUT, false), "vitamin C out of nothing"); sprout(pl, c.name); } else say(x, r);
                    keep(pl);
                    page(pl, x);
                }));
            }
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
