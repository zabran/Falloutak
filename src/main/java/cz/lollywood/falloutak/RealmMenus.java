package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static cz.lollywood.falloutak.Diplomacy.US;
import static cz.lollywood.falloutak.Diplomacy.name;
import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.line;
import static cz.lollywood.falloutak.Menus.pick;
import static cz.lollywood.falloutak.Menus.say;
import static cz.lollywood.falloutak.Menus.tellGm;

/** THE STATE's pages ({@link Realm}, TODO 267): the state, a member with its groups, whom to take in and how, the laws. Everybody reads them; who rules the shelter rules them; a battle's outcome is the GM's. */
final class RealmMenus {
    private RealmMenus() {}

    static void tell(Player p, List<String> l) { for (String s : l) if (!s.isEmpty()) { say(p, s); tellGm("the state: " + s); } }

    /** The faction's page shows it once there is one (the GM: to found it). */
    static void button(Player p, List<Ui.Btn> b) {
        if (Realm.stands()) b.add(btn("The state: " + Realm.st().name, "its communities, their groups, its laws, tax and army", RealmMenus::page));
        else if (Works.gm(p)) b.add(btn("GM: found the state", "the Czech Republic: communities may join the players', each with its own groups (a quest does it too)", x -> { say(x, Realm.found("the Czech Republic")); page(x); }));
    }

    static void page(Player p) {
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        Realm.St st = Realm.st();
        if (!Realm.stands()) { Menus.faction(p); return; }
        boolean rules = Menus.rules(p);
        int food = 0, men = 0;
        for (Realm.Member m : st.members) { food += Math.max(0, Realm.tax(m)); men += Realm.levy(m); }
        lines.add(line(st.name + ": the shelter, whose government stays your own, and " + st.members.size() + " more", NamedTextColor.WHITE));
        lines.add(line("Tax " + Realm.law("tax") + ": " + food + " Food III a week · the army: " + men + " of theirs beside yours", NamedTextColor.GRAY));
        StringBuilder lw = new StringBuilder("Laws:");
        for (String l : Realm.LAWS.keySet()) if (!l.equals("tax")) lw.append(" ").append(l).append(" ").append(Realm.law(l)).append(";");
        lines.add(line(lw.toString(), NamedTextColor.GRAY));
        for (Realm.Member m : st.members) {
            lines.add(line("· " + Realm.text(m), m.rebel ? NamedTextColor.RED : Realm.mood(m.f) <= Realm.UNREST ? NamedTextColor.GOLD : NamedTextColor.WHITE));
            b.add(btn(name(m.f), "its groups and what they think of the state, its government" + (m.rebel ? "; IN ARMS" : ""), x -> member(x, m.f)));
        }
        if (rules) {
            b.add(btn("Take a community in", "by its liking, by talk, by a threat; one beaten is the GM's", RealmMenus::outside));
            for (var law : Realm.LAWS.entrySet()) if (Realm.lawWait(law.getKey()) > 0) lines.add(line("· the law on " + law.getKey() + " may change again in " + Realm.lawWait(law.getKey()) + " days", NamedTextColor.DARK_GRAY));
                else b.add(btn((Realm.ORDERS.contains(law.getKey()) ? "Order of the state: " : "Law of the state: ") + law.getKey() + " · " + Realm.law(law.getKey()), "for or against each group of every member" + (Realm.ORDERS.contains(law.getKey()) ? "; at any time" : "; once in " + Realm.LAW_DAYS + " days"), x -> pick(x, "The state's law: " + law.getKey(), "Every group of every member judges it by what it is.", law.getValue(), s -> s, RealmMenus::hint,
                        (y, s) -> { tell(y, List.of(Realm.enact(law.getKey(), s))); page(y); }, RealmMenus::page)));
            List<String> at = new ArrayList<>();
            for (Realm.Member m : st.members) at.add(m.f);
            at.add("");
            if (!st.members.isEmpty()) b.add(btn("The Guard Captain is at: " + (st.marshalAt.isEmpty() ? "home" : name(st.marshalAt)), "the state's hand grows there faster, by his Leadership (he is your shelter's office)",
                    x -> pick(x, "The Guard Captain", "Where he makes the state's word count.", at, s -> s.isEmpty() ? "home" : name(s), s -> "", (y, s) -> { Realm.st().marshalAt = s; Diplomacy.save(); page(y); }, RealmMenus::page)));
        }
        Menus.menu(p, "The state", lines, b, Menus::faction);
    }

    /** Whom a law pleases and whom not. */
    static String hint(String option) {
        List<String> l = new ArrayList<>();
        Realm.VIEWS.getOrDefault(option, java.util.Map.of()).entrySet().stream().sorted(java.util.Map.Entry.comparingByValue()).forEach(e -> l.add((e.getKey().equals("all") ? "everybody" : e.getKey()) + " " + Diplomacy.sign(e.getValue())));
        return l.isEmpty() ? "nobody minds" : String.join(", ", l);
    }

    static void outside(Player p) {
        double r = Menus.pl.character(p).skill("Rhetorics");
        pick(p, "Take in whom", "What they think of us, and how strong they see us beside them.", Realm.outside(), f -> name(f) + " (" + Diplomacy.sign(Reputation.of(f)) + ")",
                f -> { double t = Realm.threat(f, r); return "likes us " + Reputation.of(f) + " · by talk " + Diplomacy.sign(Realm.sum(f, r, DiplomacyMenus.envoy(p, f), DiplomacyMenus.brings(p, f), true)) + " (0 agrees) · we look " + Txt.f(Math.round(t * 10) / 10.0) + " times as strong"; }, RealmMenus::ways, RealmMenus::page);
    }

    static void ways(Player p, String f) {
        double r = Menus.pl.character(p).skill("Rhetorics");
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        lines.add(line(name(f) + " keeps its own groups and its government whatever way it comes; the harder the way, the less they obey and the more they hate it.", NamedTextColor.GRAY));
        for (var w : Realm.WAYS.entrySet()) {
            String no = Realm.shut(f, w.getKey(), r, DiplomacyMenus.envoy(p, f), DiplomacyMenus.brings(p, f));
            boolean gm = w.getKey().equals("force");
            String what = "control " + Math.round(w.getValue().control()) + ", every group " + Diplomacy.sign(w.getValue().groups()) + " for " + w.getValue().days() + " days";
            if (gm && !Works.gm(p)) { lines.add(line("· by force: beat them first; the GM then takes them in (" + what + ")", NamedTextColor.DARK_GRAY)); continue; }
            if (!no.isEmpty()) { lines.add(line("· by " + w.getKey() + ": " + no, NamedTextColor.DARK_GRAY)); continue; }
            b.add(btn((gm ? "GM: they are beaten: " : "") + "By " + w.getKey(), w.getValue().text() + ": " + what, x -> {
                if (w.getKey().equals("diplomacy")) {   // a favour is spent when only it made the yes, a bribe is gone with the word (as a treaty's)
                    if (Realm.sum(f, r, DiplomacyMenus.envoy(x, f), DiplomacyMenus.word(x, f), false) < 0) Diplomacy.favour(f, US, -1);
                }
                tell(x, Realm.join(f, w.getKey()));
                page(x);
            }));
        }
        Bribe.button(Menus.pl, p, "treaty:" + f, "their envoy", lines, b, x -> ways(x, f));
        Menus.menu(p, name(f), lines, b, RealmMenus::outside);
    }

    static void member(Player p, String f) {
        Realm.Member m = Realm.member(f);
        if (m == null) { page(p); return; }
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        Diplomacy.FactionSystem sy = Diplomacy.st.systems.get(f);
        lines.add(line(Realm.text(m), m.rebel ? NamedTextColor.RED : NamedTextColor.WHITE));
        lines.add(line("Government: " + (sy == null || sy.government.isEmpty() ? "its own ways" : sy.government) + " · joined by " + m.how + " on day " + m.since
                + (m.fallen >= Diplomacy.day() ? " · it rose and lost: until day " + m.fallen + " its government may be changed for nothing" : ""), NamedTextColor.GRAY));
        for (String g : Realm.groupsText(f)) lines.add(line("· " + g, NamedTextColor.GRAY));
        if (Menus.rules(p) && !m.rebel) {
            Consumer<Player> back = x -> member(x, f);
            boolean free = m.fallen >= Diplomacy.day();
            b.add(btn("Another government", free ? "they rose and lost: it costs nothing" : "every group of it " + (int) Realm.IMPOSED + " for a year, control " + (int) Realm.IMPOSED_CONTROL + ", every other member's " + (int) Realm.NEIGHBOURS,
                    x -> pick(x, "The government of " + name(f), "It will not be liked.", Society.GOVERNMENTS, s -> s, s -> "", (y, s) -> { tell(y, Realm.impose(f, s, m.governor)); member(y, f); }, back)));
            List<String> who = new ArrayList<>();
            for (Player o : p.getServer().getOnlinePlayers()) { String n = Menus.pl.character(o).name; if (n != null && !n.isBlank()) who.add(n); }
            for (Population.Person o : Menus.pl.roster.pop.people) if (!o.name.isBlank() && !o.captive) who.add(o.name);
            b.add(btn("Set somebody over it" + (m.governor.isEmpty() ? "" : " (now " + m.governor + ")"), free ? "they rose and lost: it costs nothing" : "as another government: it will not be liked; one may rule several places at once",
                    x -> pick(x, "Who rules " + name(f), "One person may hold several governments at once.", who, s -> s, s -> "Leadership " + Math.round(Menus.pl.skillOf(s, "Leadership")), (y, s) -> { tell(y, Realm.impose(f, "", s)); member(y, f); }, back)));
        }
        if (m.rebel) {
            if (Menus.rules(p)) b.add(btn("Let it go", "it leaves the state, a truce holds", x -> { tell(x, List.of(Realm.ends(f, false))); page(x); }));
            if (Works.gm(p)) {
                b.add(btn("GM: the rising is BEATEN", "the battle was won: it stays, its government ours to change for " + Realm.FALLEN_DAYS + " days", x -> { tell(x, List.of(Realm.ends(f, true))); member(x, f); }));
                b.add(btn("GM: the rising WON", "the battle was lost: it is gone", x -> { tell(x, List.of(Realm.ends(f, false))); page(x); }));
                b.add(btn("GM: roll it instead (" + Math.round(100 * Realm.odds(f)) + " %)", "our strength with the state's army against theirs", x -> { tell(x, List.of(Realm.ends(f, Menus.pl.rnd.nextDouble() < Realm.odds(f)))); page(x); }));
            }
        }
        Menus.menu(p, name(f), lines, b, RealmMenus::page);
    }
}
