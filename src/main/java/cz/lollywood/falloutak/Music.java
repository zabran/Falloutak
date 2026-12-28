package cz.lollywood.falloutak;

import org.bukkit.entity.Player;

import java.util.List;
import java.util.Random;

/**
 * MUSIC (TODO 52, RULED 12-12, redone by the 206th: *"it is also free money when used, + inns may give free rest + food. It also should give bonus when using diplomacy/spycraft in the
 * area that day and have chance to slightly (+1) increase reputation with the faction."*; the key {@code music}; the numbers mine). An evening's playing
 * <ul>
 * <li><b>at home</b> lifts his own group for a day ({@value #CHEER} to its mood);</li>
 * <li><b>in a settlement</b> (a town's market is within reach), once a day: always money, a hired hand's day there x his Rhetorics / {@value #A_DAYS_WORK} ({@link #money}); a
 * Rhetorics roll besides: they like it, so the inn feeds him and his companions and gives them its beds, and half his chance again somebody there who counts thinks a point better of
 * him ({@link #faction}, at most once a week with one faction, as before);</li>
 * <li>for that day, within reach of that town, whoever he talks to has heard him: {@value #BONUS} to his Rhetorics in a talk, a treaty, a deal, and to his spycraft.</li>
 * </ul>
 */
final class Music {
    private Music() {}

    static final String KEY = "music";
    static final int CHEER = 5, WEEK = 7, BONUS = 10, A_DAYS_WORK = 50, NIGHT = 8;

    static boolean plays(Character c) { return c.other(KEY) > 0; }

    static String home(FalloutakPlugin pl, Character c, long day) {
        Population.Group g = pl.roster.pop.group(c.group);
        if (!plays(c)) return "! you play nothing";
        if (g == null) return "! you have no group to play for";
        if (c.musicHome == day) return "! once an evening";
        c.musicHome = day;
        Society.add(g.moodLines, "music", "an evening's music", CHEER, 1, Abroad.now());
        pl.roster.save();
        return "You play the evening for " + g.name + ": +" + CHEER + " to their mood for a day.";
    }

    /** The settlement the party stands at, or null ({@link Barter#town}). */
    static String settlement() { WorldMap.Place q = Barter.town(); return q == null ? null : q.name(); }

    /** Who thinks better of him there: the community named after the town, else the villages. */
    static String faction(String town) {
        String seated = Diplomacy.seated(town);
        if (seated != null) return seated;
        for (Reputation.Faction f : Reputation.COMMUNITIES) if (town.length() > 3 && f.name().contains(town)) return f.key();
        return "community:villages";
    }

    /** What an evening puts in his hat: a hired hand's day in that town at Rhetorics {@value #A_DAYS_WORK}, twice that at 100, a quarter at the least. */
    static int money(Character c, String where) { return (int) Math.max(1, Math.round(Talks.wageDay(where) * Math.max(0.25, c.skill("Rhetorics") / A_DAYS_WORK))); }

    /** Today, within reach of the town he played in: what it adds to his Rhetorics and his spycraft. */
    static int bonus(Character c) { return c != null && c.musicTown >= 0 && c.musicTown == Diplomacy.day() && c.musicAt.equals(settlement()) ? BONUS : 0; }

    /** With a faction, wherever he speaks to it today: he played for its people, or he is still in that town's reach. */
    static int with(Character c, String faction) { return c != null && c.musicTown >= 0 && c.musicTown == Diplomacy.day() && !c.musicWith.isEmpty() && c.musicWith.equals(faction) ? BONUS : bonus(c); }

    /** The inn's table and its beds for the night: a day's food, eight hours' sleep. */
    private static void inn(Character x) {
        double max = x.max(Rules.Stat.FOOD);
        x.survival.put(Rules.Stat.FOOD, Math.min(max, x.survival.getOrDefault(Rules.Stat.FOOD, max) + Meals.dayNeed(x, Rules.Stat.FOOD)));
        double top = Math.max(0, x.max(Rules.Stat.SLEEP) - x.sleepDebt), now = x.survival.getOrDefault(Rules.Stat.SLEEP, x.max(Rules.Stat.SLEEP));
        x.survival.put(Rules.Stat.SLEEP, Math.max(now, Math.min(top, now + 4.0 * NIGHT)));   // + 4 an hour asleep, to the maximum minus the debt (04 §3.4)
        x.sleptToday = Math.max(x.sleptToday, NIGHT);
    }

    /** What an evening brought: the words, and the money to hand over. */
    record Evening(String text, int money) {}

    static Evening town(Character c, List<Character> party, String faction, String where, long day, Random rnd) {
        if (!plays(c)) return new Evening("! you play nothing", 0);
        if (where == null) return new Evening("! only in a settlement", 0);
        if (c.musicTown == day) return new Evening("! once an evening", 0);
        c.musicTown = day;
        c.musicAt = where;
        c.musicWith = faction;
        int money = money(c, where);
        String hat = "You play the evening in " + where + ": " + Barter.money(money) + " in your hat, and people know your face here today (+" + BONUS + " to your word and your spycraft). ";
        Talks.Check k = Talks.check(c, 0, rnd);
        if (!k.ok()) return new Evening(hat + "The inn wants its beds paid (" + k.text() + ").", money);
        for (Character x : party) inn(x);
        String out = hat + "The inn feeds " + (party.size() == 1 ? "you" : "the " + party.size() + " of you") + " and gives you its beds (" + k.text() + ").";
        if (day - c.musicLiked.getOrDefault(faction, (long) -WEEK) >= WEEK && rnd.nextInt(100) < k.chance() / 2) {
            c.musicLiked.put(faction, day);
            out += " " + Reputation.change(faction, 1, "music in " + where, c.name) + ".";
        }
        return new Evening(out, money);
    }

    static void homeButton(FalloutakPlugin pl, Character c, List<Ui.Btn> b) {
        if (plays(c) && !c.outside && !c.group.isEmpty() && c.musicHome != Diplomacy.day())
            b.add(Menus.btn("Play for your group", "an evening's music: +" + CHEER + " to its mood for a day", x -> { Menus.say(x, home(pl, c, Diplomacy.day())); pl.save(x.getUniqueId()); Menus.actions(x); }));
    }

    static void townButton(FalloutakPlugin pl, Player p, List<Ui.Btn> b, java.util.function.Consumer<Player> again) {
        Character c = pl.character(p);
        String where = settlement();
        if (plays(c) && where != null && c.musicTown != Diplomacy.day())
            b.add(Menus.btn("Play an evening in " + where, "about " + Barter.money(money(c, where)) + "; Rhetorics " + Math.round(c.skill("Rhetorics")) + " %: the inn's food and beds for the party, maybe +1 with them; +"
                    + BONUS + " to your word and your spycraft here today", x -> {
                Evening e = town(c, Travel.party(x).stream().map(pl::character).toList(), faction(where), where, Diplomacy.day(), pl.rnd);
                if (e.money() > 0) Casino.giveRounds(x, e.money());
                Menus.say(x, e.text());
                pl.save(x.getUniqueId());
                again.accept(x);
            }));
    }
}
