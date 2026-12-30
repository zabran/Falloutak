package cz.lollywood.falloutak;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * THE PEOPLES CHOOSE (Marek 12-30: *"The elections, if it uses the people, should use the same election system like last time + take into consideration how much people hate or like the previous candidate"*): the shelter's gathering
 * ({@link ShelterPeople#gather}) held among peoples. Each votes as one, by its heads, for whom it finds the greatest appeal: his Rhetorics and what it thinks of him (a player by the players' reputation with it, {@link Reputation};
 * whoever else stands by the quest's own word). More than half of the heads wins; else again between the two strongest. No check and no roll: it is won before, among the people.
 */
final class Election {
    private Election() {}

    /** Somebody else who stands: how well he talks, what each people thinks of him. */
    static final class Rival { String name = ""; int talk; Map<String, Integer> likes = new LinkedHashMap<>(); }

    /** Who votes → how many they are, where the world does not know it ({@link Diplomacy#heads}); {@code as}: a people that is no faction thinks of the players as this one does; who stands. */
    static final class Ballot { Map<String, Integer> voters = new LinkedHashMap<>(); Map<String, String> as = new LinkedHashMap<>(); List<Rival> rivals = new ArrayList<>(); }

    static int heads(Ballot b, String people) { double h = Diplomacy.heads(people); return Double.isNaN(h) || h <= 0 ? b.voters.get(people) : (int) Math.round(h); }

    static double appeal(Ballot b, String people, Character c, String who) {
        for (Rival r : b.rivals) if (r.name.equals(who)) return r.talk + r.likes.getOrDefault(people, 0);
        return c.skill("Rhetorics") + Reputation.of(b.as.getOrDefault(people, people));
    }

    /** The heads behind each of these; a tie goes to who stands first, the others before him. */
    static Map<String, Integer> tally(Ballot b, Character c, List<String> who) {
        Map<String, Integer> m = new LinkedHashMap<>();
        for (String w : who) m.put(w, 0);
        for (String people : b.voters.keySet()) {
            String best = who.get(0);
            for (String w : who) if (appeal(b, people, c, w) > appeal(b, people, c, best) + 1e-9) best = w;
            m.merge(best, heads(b, people), Integer::sum);
        }
        return m;
    }

    static List<String> standing(Ballot b, Character c) {
        List<String> l = new ArrayList<>();
        for (Rival r : b.rivals) l.add(r.name);
        l.add(c.name);
        return l;
    }

    static String told(Map<String, Integer> t) { return String.join(", ", t.entrySet().stream().sorted((x, y) -> y.getValue() - x.getValue()).map(e -> e.getKey() + " " + e.getValue()).toList()); }

    static String poll(Ballot b, Character c) { return told(tally(b, c, standing(b, c))); }

    /** The rounds as they were counted, and who won (the last line's name alone). */
    static String winner(Ballot b, Character c, List<String> out) {
        Map<String, Integer> t = tally(b, c, standing(b, c));
        out.add("The votes: " + told(t) + ".");
        String won = ShelterPeople.majority(t);
        if (!won.isEmpty()) return won;
        List<String> two = ShelterPeople.two(t);
        t = tally(b, c, two);
        out.add("Nobody had more than half: again between the two strongest. " + told(t) + ".");
        won = ShelterPeople.majority(t);
        return won.isEmpty() ? two.get(0) : won;
    }

    /** A quest's way is this: he stands. Won, the step is passed by the way; lost, by what its {@code fail} says. */
    static String asked(Quests.Kept k, Quests.Def d, Quests.Stage s, Quests.Way w, Character c) {
        List<String> out = new ArrayList<>();
        String won = winner(w.vote, c, out);
        for (String l : out) k.log.add(Quests.dayTag() + l);
        boolean his = won.equals(c.name);
        k.log.add(Quests.dayTag() + won + " is elected.");
        String how = his ? c.name + " was elected" : won + " was elected";
        return (his ? "" : "! ") + String.join(" ", out) + " " + won + " is elected. " + Quests.stageDone(k, d, s, his || w.fail == null ? w : w.fail, how);
    }
}
