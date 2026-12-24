package cz.lollywood.falloutak;

import org.bukkit.entity.Player;

import java.util.List;
import java.util.Random;

/**
 * MUSIC (TODO 52, RULED 12-12; the key {@code music}): an evening's playing at home lifts his own group for a day ({@value #CHEER} to its mood); busking an
 * evening in a settlement (a town's market is within reach) is a Rhetorics roll: it feeds him and his
 * companions for a day and their faction thinks a point better of him, once a week.
 */
final class Music {
    private Music() {}

    static final String KEY = "music";
    static final int CHEER = 5, WEEK = 7;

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
        for (Reputation.Faction f : Reputation.COMMUNITIES) if (town.length() > 3 && f.name().contains(town)) return f.key();
        return "community:villages";
    }

    static String town(Character c, List<Character> party, String faction, String where, long day, Random rnd) {
        if (!plays(c)) return "! you play nothing";
        if (where == null) return "! only in a settlement";
        if (c.musicTown >= 0 && day - c.musicTown < WEEK) return "! once a week (in " + (WEEK - (day - c.musicTown)) + " days)";
        c.musicTown = day;
        Talks.Check k = Talks.check(c, 0, rnd);
        if (!k.ok()) return "You play the evening in " + where + " and nobody stops (" + k.text() + ").";
        for (Character x : party) {
            double max = x.max(Rules.Stat.FOOD);
            x.survival.put(Rules.Stat.FOOD, Math.min(max, x.survival.getOrDefault(Rules.Stat.FOOD, max) + Meals.dayNeed(x, Rules.Stat.FOOD)));
        }
        return "They like it in " + where + " (" + k.text() + "): a day's food for " + (party.size() == 1 ? "you" : "the " + party.size() + " of you") + ". " + Reputation.change(faction, 1, "music in " + where, c.name) + ".";
    }

    static void homeButton(FalloutakPlugin pl, Character c, List<Ui.Btn> b) {
        if (plays(c) && !c.outside && !c.group.isEmpty() && c.musicHome != Diplomacy.day())
            b.add(Menus.btn("Play for your group", "an evening's music: +" + CHEER + " to its mood for a day", x -> { Menus.say(x, home(pl, c, Diplomacy.day())); pl.save(x.getUniqueId()); Menus.actions(x); }));
    }

    static void townButton(FalloutakPlugin pl, Player p, List<Ui.Btn> b, java.util.function.Consumer<Player> again) {
        Character c = pl.character(p);
        String where = settlement();
        if (plays(c) && where != null && (c.musicTown < 0 || Diplomacy.day() - c.musicTown >= WEEK))
            b.add(Menus.btn("Busk an evening in " + where, "Rhetorics " + Math.round(c.skill("Rhetorics")) + " %, once a week: a day's food for the party and +1 with them", x -> {
                Menus.say(x, town(c, Travel.party(x).stream().map(pl::character).toList(), faction(where), where, Diplomacy.day(), pl.rnd));
                pl.save(x.getUniqueId());
                again.accept(x);
            }));
    }
}
