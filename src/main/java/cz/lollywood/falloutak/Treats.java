package cz.lollywood.falloutak;

import org.bukkit.entity.Player;

import java.util.List;
import java.util.function.Consumer;

import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.say;
import static cz.lollywood.falloutak.Menus.tellGm;

/**
 * The 283rd (2027-01-01, the supermarket's haul: cigarettes, spirits and chocolate, *"Lets add all 3"*): a group TREATED out of the store, a unit a head: the drinks and the smokes (Chems I, the row the
 * pubs pour), or something sweet (Food III R2, the row of the chocolate and the honey). What it does is the society's own rule for a gift (Lore `06b` §3: +10 for 30 days, CK's and King of Dragon Pass's):
 * toward the players before one of them leads, in the group's loyalty after; one at a time, so once a month.
 */
enum Treats {
    DRINK("a drink and a smoke", "Chems", 1, 1), SWEET("something sweet", "Food", 3, 2);

    final String what, type;
    final int tier, rarity;

    Treats(String what, String type, int tier, int rarity) { this.what = what; this.type = type; this.tier = tier; this.rarity = rarity; }

    static final String KEY = "treat";
    /** `06b` §3, "gifts, a feast". */
    static final double GIFT = 10, DAYS = 30;

    /** The days till it may be treated again; 0: now. */
    static int again(Population.Group g, double now) {
        double until = 0;
        for (List<Society.Line> l : List.of(g.players, g.loyaltyLines)) for (Society.Line x : l) if (x.key.equals(KEY)) until = Math.max(until, x.until);
        return (int) Math.ceil(Math.max(0, until - now) / 24);
    }

    /** "" when it went round, else why not. */
    String give(FalloutakPlugin pl, String who, Population.Group g) {
        double now = pl.roster.pop.worldHours;
        int n = pl.roster.pop.members(g.name), left = again(g, now);
        if (left > 0) return "! they had something from you lately: again in " + left + (left == 1 ? " day" : " days");
        if (pl.base.count(type, tier, rarity) < n) return "! the store holds " + pl.base.count(type, tier, rarity) + ", there are " + n + " of them";
        pl.base.takeUnits(type, tier, rarity, n);
        Society.add(ShelterPeople.obeyed(pl) ? g.loyaltyLines : g.players, KEY, who + " brought " + what, GIFT, DAYS, now);
        pl.roster.save();
        return "";
    }

    static void buttons(FalloutakPlugin pl, Population.Group g, List<Ui.Btn> b, Consumer<Player> back) {
        int n = pl.roster.pop.members(g.name);
        if (n == 0 || !g.faction.isEmpty() || again(g, pl.roster.pop.worldHours) > 0) return;
        for (Treats t : values()) {
            int have = pl.base.count(t.type, t.tier, t.rarity);
            if (have >= n) b.add(btn("Bring them " + t.what, n + " of the store's " + have + " " + Base.genericName(t.type, t.tier, t.rarity) + ", one each: +" + Txt.f(GIFT) + (ShelterPeople.obeyed(pl) ? " loyalty" : " with them") + " for " + Txt.f(DAYS) + " days, once a month", x -> {
                String r = t.give(pl, ShelterAi.name(pl, x), g);
                if (r.isEmpty()) tellGm("treat: " + ShelterAi.name(pl, x) + " brings " + g.name + " " + t.what);
                say(x, r.isEmpty() ? g.name + ": +" + Txt.f(GIFT) + "." : r);
                back.accept(x);
            }));
        }
    }
}
