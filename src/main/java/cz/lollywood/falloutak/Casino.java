package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.line;

/**
 * THE CASINO (Marek 12-13, 28th: *"There could also be casino and maybe some of these analog gambling machines."*) [mine, EXAMPLE]: in
 * every hub (config trade.hubs) and every place of config trade.casinos, within {@value Barter#HUB_KM} km; the house's games for 9 mm
 * rounds (the currency, 28th): the wheel (red or black at even money, a number at 35 to 1), blackjack, craps and the old mechanical slot
 * machines. Luck counts in all of them and Gambling in blackjack; at Luck 5 the house keeps its edge; whoever has won
 * {@value #LIMIT} rounds from it in a game week is shown the door until the week turns (a trader-gambler's limit, the house's way).
 */
final class Casino {
    private Casino() {}

    /** The GM's casinos besides the hubs (config trade.casinos). */
    static final Set<String> PLACES = new LinkedHashSet<>();
    static final int LIMIT = 200;
    static final int[] BETS = {1, 5, 10, 50};

    /** A house game: its name, what counts in it, what a win pays (× the bet, the bet back besides; the slots pay by the reels). */
    record Game(String name, String by, int pays) {}

    static final List<Game> GAMES = List.of(new Game("The wheel: red or black", "Luck", 1), new Game("The wheel: a number", "Luck", 35),
            new Game("Blackjack", "Gambling and Luck", 1), new Game("Craps", "Luck", 1), new Game("The slot machine", "Luck", 0));

    /** Each player's bet in rounds (the menu's choice). */
    static final Map<java.util.UUID, Integer> bet = new LinkedHashMap<>();

    /** The casino the party stands at, or null. */
    static String here() {
        if (Travel.map == null || Double.isNaN(Travel.pi) || Double.isNaN(Travel.pj)) return null;
        Set<String> all = new LinkedHashSet<>(Barter.hubs().keySet());
        all.addAll(PLACES);
        for (String n : all) {
            WorldMap.Place q = Travel.map.place(n);
            if (q != null && Travel.map.km(Travel.pi, Travel.pj, q.i() + 0.5, q.j() + 0.5) <= Barter.HUB_KM) return n;
        }
        return null;
    }

    /**
     * His chance in a house game, %: red or black 47 + 1 a Luck point over 5; a number 100/37 × (1 + 0.1 a Luck point); blackjack 46 +
     * (Gambling − 60)/5 + half a Luck point; craps 48.5 + 1 a Luck point (the slots: {@link #reels}).
     */
    static double chance(int game, Character c) {
        int l = c.attr(Rules.L, false) - 5;
        double ch = switch (game) {
            case 0 -> 47 + l;
            case 1 -> 100 / 37.0 * (1 + 0.1 * l);
            case 2 -> 46 + (c.skill("Gambling") - 60) / 5 + l / 2.0;
            case 3 -> 48.5 + l;
            default -> 0;
        };
        return Math.max(1, Math.min(95, ch));
    }

    /** The reels: the jackpot (× 100) 0.2 %, three alike (× 10) 2.5 %, a pair (× 2) 22.5 %, each × (1 + 0.04 a Luck point over 5). */
    static final double JACKPOT = 0.002, THREE = 0.025, PAIR = 0.225;

    static double luckFactor(int luck) { return Math.max(0.5, 1 + 0.04 * (luck - 5)); }

    static int reels(double roll, int luck) {
        double f = luckFactor(luck);
        if (roll < JACKPOT * f) return 100;
        if (roll < (JACKPOT + THREE) * f) return 10;
        if (roll < (JACKPOT + THREE + PAIR) * f) return 2;
        return 0;
    }

    /** What the slots give back of a round on the long run (0.9 at Luck 5). */
    static double slotReturn(int luck) { return luckFactor(luck) * (100 * JACKPOT + 10 * THREE + 2 * PAIR); }

    // ------------------------------------------------------------------ the rounds in his pockets
    static int roundsWorth(Player p) {
        int w = 0;
        for (ItemStack it : p.getInventory().getContents()) {
            String id = Items.id(it);
            if (id != null && Barter.currency(id)) w += Barter.value(id) * it.getAmount();
        }
        return w;
    }

    /**
     * Takes rounds worth at least {@code worth}, the cheapest first, and gives the change; false (nothing taken) if he has too few. Change
     * the grades cannot make exactly (93: they are worth 10, 13 and 38 now) stays with the taker: less than a round.
     */
    static boolean takeRounds(Player p, int worth) {
        if (roundsWorth(p) < worth) return false;
        List<String> ids = new ArrayList<>();
        for (ItemStack it : p.getInventory().getContents()) {
            String id = Items.id(it);
            if (id != null && Barter.currency(id) && !ids.contains(id)) ids.add(id);
        }
        ids.sort((a, b) -> Barter.value(a) - Barter.value(b));
        int got = 0;
        for (String id : ids) while (got < worth && Talks.take(p, id)) got += Barter.value(id);
        giveRounds(p, got - worth);
        return true;
    }

    /** Pays out rounds, the biggest grades first, exactly where the grades can; returns what is left unpaid (less than a round). */
    static int giveRounds(Player p, int worth) {
        if (worth <= 0) return 0;
        int[] n = new int[Barter.NINE.size()];
        int left = change(worth, n.length - 1, n);
        for (int k = 0; k < n.length; k++) if (n[k] > 0) Barter.give(p, Barter.NINE.get(k), n[k]);
        return left;
    }

    /** Fills {@code n[0..k]} to pay as much of {@code w} as grades 0..k can, the biggest first; returns what is left unpaid. */
    static int change(int w, int k, int[] n) {
        int v = Math.max(1, Barter.value(Barter.NINE.get(k)));
        if (k == 0) { n[0] = w / v; return w - n[0] * v; }
        int best = Integer.MAX_VALUE, max = w / v;
        int[] keep = null;
        for (int c = max; c >= Math.max(0, max - 12); c--) {   // a dozen fewer of this grade reach every remainder of the smaller ones
            int[] m = new int[n.length];
            m[k] = c;
            int left = change(w - c * v, k - 1, m);
            if (left < best) { best = left; keep = m; }
            if (left == 0) break;
        }
        System.arraycopy(keep, 0, n, 0, k + 1);
        return best;
    }

    // ------------------------------------------------------------------ the play
    /** What he has won from the house this game week (rounds, net). */
    static double wonThisWeek(Barter b, Player p) {
        double[] v = b.store.casinoWon.get(p.getUniqueId().toString());
        return v == null || v[1] != Math.floor(Barter.week()) ? 0 : v[0];
    }

    /** One play of a house game for {@code rounds} 9 mm rounds. */
    static String play(FalloutakPlugin pl, Player p, int game, int rounds, Random rnd) {
        Character c = pl.character(p);
        if (wonThisWeek(pl.barter, p) >= LIMIT) return "! the casino's men show you to the door: you have won enough here this week";
        int r1 = Barter.round(), worth = rounds * r1;   // 160: a round's worth by the year
        if (!takeRounds(p, worth)) return "! you carry too few 9 mm rounds for a bet of " + rounds + " (" + Barter.money(roundsWorth(p)) + ")";
        Game g = GAMES.get(game);
        int back;
        String how;
        if (g.pays() == 0) {
            int x = reels(rnd.nextDouble(), c.attr(Rules.L, false));
            back = worth * x;
            how = x == 100 ? "THE JACKPOT" : x == 10 ? "three alike" : x == 2 ? "a pair" : "nothing";
        } else {
            double ch = chance(game, c), roll = 100 * rnd.nextDouble();
            boolean won = roll < ch;
            back = won ? worth * (g.pays() + 1) : 0;
            how = String.format(java.util.Locale.ROOT, "%.1f %%, rolled %.1f: %s", ch, roll, won ? "YOU WIN" : "the house wins");
        }
        giveRounds(p, back);
        String key = p.getUniqueId().toString();
        double wk = Math.floor(Barter.week());
        pl.barter.store.casinoWon.put(key, new double[]{wonThisWeek(pl.barter, p) + (back - worth) / (double) r1, wk});
        pl.barter.save();
        Menus.tellGm("casino: " + p.getName() + " bet " + rounds + " rounds on " + g.name() + ": " + (back - worth >= 0 ? "won " : "lost ") + Math.abs(back - worth) / r1);
        return g.name() + " (" + rounds + " rounds): " + how + (back > 0 ? "; paid " + back / r1 + " rounds" : "");
    }

    static void menu(FalloutakPlugin pl, Player p) { menu(pl, p, ""); }

    static void menu(FalloutakPlugin pl, Player p, String last) {
        String at = here();
        Character c = pl.character(p);
        int b = bet.getOrDefault(p.getUniqueId(), 1);
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> bs = new ArrayList<>();
        if (at == null) {
            lines.add(line("No casino here.", NamedTextColor.GRAY));
            Menus.menu(p, "The casino", lines, bs, x -> Travel.menu(pl, x));
            return;
        }
        lines.add(line("The casino at " + at + ": the house's games for 9 mm rounds. You carry " + Barter.money(roundsWorth(p)) + "; your bet "
                + b + " round" + (b == 1 ? "" : "s") + "; won here this week " + Txt.f(Math.round(wonThisWeek(pl.barter, p) * 10) / 10.0) + " of " + LIMIT + ".", NamedTextColor.GOLD));
        if (!last.isEmpty()) lines.add(line(last, last.startsWith("!") ? NamedTextColor.GRAY : NamedTextColor.GREEN));
        for (int v : BETS) bs.add(btn((v == b ? "» " : "") + "Bet " + v, v + " rounds a play", x -> { bet.put(x.getUniqueId(), v); menu(pl, x, ""); }));
        for (int k = 0; k < GAMES.size(); k++) {
            int gk = k;
            Game g = GAMES.get(k);
            String tip = g.pays() == 0 ? "by Luck: the jackpot x100, three alike x10, a pair x2; " + Math.round(100 * slotReturn(c.attr(Rules.L, false))) + " % back on the long run"
                    : "by " + g.by() + ": " + String.format(java.util.Locale.ROOT, "%.1f", chance(k, c)) + " % to win, pays " + g.pays() + " to 1";
            bs.add(btn(g.name(), tip, x -> menu(pl, x, play(pl, x, gk, bet.getOrDefault(x.getUniqueId(), 1), pl.rnd))));
        }
        Menus.menu(p, "The casino at " + at, lines, bs, x -> Travel.menu(pl, x));
    }
}
