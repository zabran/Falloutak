package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static cz.lollywood.falloutak.Diplomacy.US;
import static cz.lollywood.falloutak.Diplomacy.name;
import static cz.lollywood.falloutak.Diplomacy.sign;
import static cz.lollywood.falloutak.Menus.btn;
import static cz.lollywood.falloutak.Menus.form;
import static cz.lollywood.falloutak.Menus.line;
import static cz.lollywood.falloutak.Menus.say;
import static cz.lollywood.falloutak.Menus.tellGm;

/** The pages of the society's stage 5 (`06c`, {@link Diplomacy}): the players' diplomacy (the leader or the GM acts) and the GM's world. */
final class DiplomacyMenus {
    private DiplomacyMenus() {}

    static String num(double v) { return Double.isNaN(v) ? "unknown" : Txt.f(Math.round(v)); }

    static void tell(Player p, List<String> lines) { for (String l : lines) if (!l.isEmpty()) { say(p, l); tellGm("diplomacy: " + l); } }

    /** The players' page: our strength, the offers, the coalitions, every faction with its number for us and the danger it sees in us. */
    static void page(Player p) {
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        boolean rules = Menus.rules(p);
        lines.add(line("Our strength " + num(Diplomacy.strength(US)) + " (clout without the seats); our radio " + (Diplomacy.radio(US) ? "works" : "is silent")
                + ". The danger a faction sees in us is a line off its reputation with us (06c §3).", NamedTextColor.GRAY));
        if (!Reputation.titleText().isEmpty()) lines.add(line(Reputation.titleText(), NamedTextColor.GOLD));   // TODO 53
        List<String> trades = Abroad.shadows();
        if (!trades.isEmpty()) lines.add(line("What the trades think of us, wherever they live: " + String.join(", ", trades) + ". Any group goes half by its faction, half by its trade.", NamedTextColor.WHITE));
        for (Diplomacy.Coalition c : Diplomacy.st.coalitions) {
            List<String> n = new ArrayList<>();
            for (String m : c.members) n.add(name(m));
            lines.add(line("A coalition against " + name(c.target) + ": " + String.join(", ", n), c.target.equals(US) ? NamedTextColor.RED : NamedTextColor.GOLD));
        }
        for (Diplomacy.Offer o : new ArrayList<>(Diplomacy.st.offers)) {
            if (!o.to.equals(US)) continue;
            lines.add(line(name(o.from) + " offers a " + o.kind + " treaty (" + Diplomacy.TERMS.get(o.kind).text() + "), until day " + o.until, NamedTextColor.YELLOW));
            if (rules) {
                b.add(btn("Sign " + name(o.from) + "'s " + o.kind, Diplomacy.TERMS.get(o.kind).text(), x -> { say(x, Diplomacy.answer(o, true, x.getName())); page(x); }));
                b.add(btn("Refuse " + name(o.from) + "'s " + o.kind, "no cost", x -> { say(x, Diplomacy.answer(o, false, x.getName())); page(x); }));
            }
        }
        for (Abroad.Lean w : new ArrayList<>(Diplomacy.st.wleans)) {   // stage 6b: a world group would join us
            lines.add(line(name(w.faction) + "'s " + w.job + " (" + Math.round(w.heads) + ") would join us: Rhetorics " + Math.round(Abroad.need(w)) + " wins them over", NamedTextColor.YELLOW));
            if (rules) Bribe.button(Menus.pl, p, "people:" + w.faction, name(w.faction) + "'s people", lines, b, DiplomacyMenus::page);
            if (rules) b.add(btn("Win over " + name(w.faction) + "'s " + w.job, "your Rhetorics against " + Math.round(Abroad.need(w)) + " (50 + their loyalty ÷ 5); a roll below it",
                    x -> { tell(x, Feats.by(Menus.pl.character(x), () -> Abroad.winOver(w, Menus.pl.character(x).skill("Rhetorics") + Achievements.recruitBonus(Menus.pl.character(x)) + Bribe.spend(Menus.pl.character(x), "people:" + w.faction) + Music.with(Menus.pl.character(x), w.faction), Menus.pl.rnd))); page(x); }));
        }
        for (Diplomacy.Subject s : Diplomacy.st.subjects)
            if (s.subject.equals(US) || s.overlord.equals(US))
                lines.add(line(name(s.subject) + ": " + name(s.overlord) + "'s " + s.kind + ", " + Math.round(s.share * 100) + " %, " + s.band
                        + " (loyalty " + Math.round(Diplomacy.loyalty(s)) + ")", NamedTextColor.WHITE));
        for (String f : Diplomacy.all()) {
            if (f.equals(US)) continue;
            int v = Reputation.of(f);
            double d = Diplomacy.seen(US, f);
            String t = String.join(", ", Diplomacy.treaties(US, f).stream().map(x -> x.kind).toList());
            b.add(btn(name(f) + ": " + sign(v) + (d >= 1 ? " (danger " + Math.round(d) + ")" : "") + (t.isEmpty() ? "" : " · " + t),
                    Reputation.band(v).text + (Diplomacy.afraid(f, US) ? "; afraid of us" : "") + (Diplomacy.bold(f, US) ? "; as strong, likelier to attack" : ""),
                    x -> faction(x, f)));
        }
        Menus.menu(p, "Diplomacy", lines, b, Menus::faction);
    }

    /** One faction and us: the numbers, the treaties (end, break, a call refused), a proposal by kind with its acceptance sum. */
    static void faction(Player p, String f) {
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        boolean rules = Menus.rules(p);
        lines.add(line(name(f) + ": its reputation with us " + sign(Reputation.of(f)) + " (deeds " + sign(Reputation.raw(f)) + ", the danger it sees in us "
                + Math.round(Diplomacy.seen(US, f)) + "); the danger we see in it " + Math.round(Diplomacy.seen(f, US)) + ".", NamedTextColor.WHITE));
        lines.add(line("Its strength " + num(Diplomacy.strength(f)) + " against our " + num(Diplomacy.strength(US))
                + (Diplomacy.afraid(f, US) ? "; it is afraid of us (+25 to accept)" : "") + (Diplomacy.favours(f, US) > 0 ? "; it owes us " + Diplomacy.favours(f, US) + " favour(s)" : "")
                + (Diplomacy.favours(US, f) > 0 ? "; we owe it " + Diplomacy.favours(US, f) : ""), NamedTextColor.GRAY));
        lines.add(line("Its laws: " + Joining.lawsText(f) + (Joining.opposed(US, f) != 0 ? "; one of you keeps slaves and the other frees them: " + Joining.OPPOSED + " on every treaty" : "") + ".", NamedTextColor.GRAY));
        lines.addAll(Peoples.lines(Menus.pl.character(p), f));
        int envoy = envoy(p, f);
        String known = Standing.known(Menus.pl.character(p), f, true);
        if (!known.isEmpty()) lines.add(line(known, NamedTextColor.GREEN));
        Standing.button(b, Menus.pl, p, f, x -> faction(x, f));
        for (Diplomacy.Treaty t : Diplomacy.treaties(US, f)) {
            Diplomacy.Terms k = Diplomacy.TERMS.get(t.kind);
            lines.add(line("The " + t.kind + " treaty since day " + t.from + (t.until >= 0 ? ", until day " + t.until : "") + (t.endsAt >= 0 ? ", ends day " + t.endsAt : "")
                    + (t.note.isEmpty() ? "" : " (" + t.note + ")") + (t.kind.equals("trade") ? ", " + Diplomacy.terms(t) : "") + ". Broken: " + sign(k.victim()) + " / everyone who hears " + sign(k.heard()) + " / our danger +" + k.danger(), NamedTextColor.YELLOW));
            if (!rules) continue;
            if (t.endsAt < 0 && t.until < 0)
                b.add(btn("End the " + t.kind, k.notice() > 0 ? "at a month's notice" : k.endCost() != 0 ? "its reputation " + sign(k.endCost()) : "no cost",
                        x -> { say(x, Diplomacy.end(t, US)); faction(x, f); }));
            if (t.kind.equals("defensive") || t.kind.equals("alliance"))
                b.add(btn("Refuse its call to arms", t.kind.equals("defensive") ? "−30 and the pact ends, −10 with everyone who hears" : "a defensive call: −30, it ends",
                        x -> { tell(x, Diplomacy.refuseCall(t, US, false)); faction(x, f); }));
            if (t.kind.equals("alliance"))
                b.add(btn("Refuse its offensive call", "−10", x -> { tell(x, Diplomacy.refuseCall(t, US, true)); faction(x, f); }));
        }
        if (rules) {
            int word = Bribe.held(Menus.pl.character(p), "treaty:" + f) + Music.with(Menus.pl.character(p), f);
            Bribe.button(Menus.pl, p, "treaty:" + f, "their envoy", lines, b, x -> faction(x, f));
            if (Music.with(Menus.pl.character(p), f) > 0) lines.add(line("You played for their people today: +" + Music.BONUS + " to your word.", NamedTextColor.GREEN));
            for (String kind : Diplomacy.TERMS.keySet()) {
                if (kind.equals("truce")) continue;
                String why = Diplomacy.cannot(US, f, kind, envoy);
                double a = Diplomacy.acceptance(US, f, kind, true, envoy, word);
                if (why != null) continue;
                b.add(btn("Propose: " + kind + " (" + sign(a) + ")", Diplomacy.TERMS.get(kind).text() + "; it accepts at 0 or more (−20 + its reputation ÷ 2 + 10 × (our strength ÷ its − 1) + 20 a favour + 10 its interest + 25 afraid)",
                        x -> proposal(x, f, kind)));
            }
            Peoples.askButtons(p, f, b, x -> faction(x, f));   // TODO 115, the 270th
            b.add(btn("We attack it", "breaks every treaty that forbids it; our danger +5 (+10 if it likes us), seen by all", x -> {
                tell(x, Diplomacy.attack(US, f, "the players' attack"));
                faction(x, f);
            }));
        }
        if (Works.gm(p)) b.add(btn("GM: it attacks us", "it breaks its treaties with us; its danger +5", x -> { tell(x, Diplomacy.attack(f, US, "an attack on the players")); faction(x, f); }));
        Menus.menu(p, "Diplomacy: " + name(f), lines, b, DiplomacyMenus::page);
    }

    /** The name of whoever proposes with those who rule there ({@link Standing}). */
    static int envoy(Player p, String f) { return Reputation.of(f) <= Reputation.ENEMY ? 0 : Standing.own(Menus.pl.character(p), f, true); }

    /** What the proposer brings besides his name; a bribe is gone with it. */
    /** The same, shown before he speaks: nothing is spent. */
    static int brings(Player p, String f) { Character c = Menus.pl.character(p); return Bribe.held(c, "treaty:" + f) + Music.with(c, f) - (Laurels.has(c, "little-putin") ? Laurels.TEN : 0); }

    static int word(Player p, String f) { Character c = Menus.pl.character(p); return Bribe.spend(c, "treaty:" + f) + Music.with(c, f) - (Laurels.has(c, "little-putin") ? Laurels.TEN : 0); }

    static void proposal(Player p, String f, String kind) {
        if (kind.equals("trade")) {   // the 177th: the tolls adjustable
            Menus.ask(p, "Propose: trade", "What each side still pays the other on the road: a share of the tolls, or a tax of the goods' worth instead (as a customs post).",
                    List.of(Menus.choice("t", "The terms", List.of("tolls: half", "tolls: none", "tolls: all", "a tax of the goods' worth")),
                            Ui.In.numberRange("x", Component.text("The tax (% of the goods' worth)"), 0, 25).step(1f).initial(2f).width(300).build()),
                    form("Propose it", "its sum decides", (v, x) -> {
                        String c = v.getText("t");
                        double t = c.endsWith("none") ? 0 : c.endsWith("all") ? 1 : 0.5;
                        double tax = c.startsWith("a tax") ? v.getFloat("x") / 100.0 : -1;
                        say(x, Diplomacy.propose(US, f, kind, "", "(" + x.getName() + ")", t, tax, envoy(x, f), word(x, f)));
                        faction(x, f);
                    }), x -> faction(x, f));
            return;
        }
        boolean note = kind.equals("peace bond") || kind.equals("hostages") || kind.equals("promise");
        if (!note) { say(p, Diplomacy.propose(US, f, kind, "", "(" + p.getName() + ")", 0.5, -1, envoy(p, f), word(p, f))); faction(p, f); return; }
        Menus.ask(p, "Propose: " + kind, Diplomacy.TERMS.get(kind).text(), List.of(Ui.In.text("n", Component.text(kind.equals("hostages") ? "The hostages (each side's)"
                        : kind.equals("promise") ? "What it promises" : "The pledges, who holds them")).initial("").maxLength(120).build()),
                form("Propose it", "its sum decides", (v, x) -> { say(x, Diplomacy.propose(US, f, kind, v.getText("n").trim(), "(" + x.getName() + ")", 0.5, -1, envoy(x, f), word(x, f))); faction(x, f); }),
                x -> faction(x, f));
    }

    // ------------------------------------------------------------------ the GM's world
    /** The world's factions, each with its strength, its seat and its subjects; the month run by hand. */
    static void gm(Player p) {
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        lines.add(line("The world's factions (06c): their reputations with each other, treaties, danger, coalitions, subjects. Each month they act by the rules; "
                + "you enter their deeds. Strength = fighters × 2 × √level (the GM's level, 1 until stage 6) or your number.", NamedTextColor.GRAY));
        for (Diplomacy.Treaty t : Diplomacy.st.treaties)
            if (!t.a.equals(US) && !t.b.equals(US)) lines.add(line(name(t.a) + " – " + name(t.b) + ": " + t.kind + (t.until >= 0 ? " until day " + t.until : ""), NamedTextColor.YELLOW));
        for (Diplomacy.Subject s : Diplomacy.st.subjects)
            lines.add(line(name(s.subject) + ": " + name(s.overlord) + "'s " + s.kind + ", " + s.band + (s.rising ? " (RISING)" : ""), NamedTextColor.WHITE));
        for (Diplomacy.Coalition c : Diplomacy.st.coalitions)
            lines.add(line("A coalition against " + name(c.target) + ": " + String.join(", ", c.members.stream().map(Diplomacy::name).toList()), NamedTextColor.GOLD));
        for (String f : Diplomacy.all())
            if (!f.equals(US)) b.add(btn(name(f) + ": " + num(Diplomacy.strength(f)), "its numbers, deeds, treaties, subject, level, seat, kin", x -> gmFaction(x, f)));
        if (!Diplomacy.st.gone.isEmpty()) b.add(btn("Eliminated: " + Diplomacy.st.gone.size(), String.join(", ", Diplomacy.st.gone.stream().map(Diplomacy::name).toList()), x -> {
            Diplomacy.st.gone.clear(); Diplomacy.save(); say(x, "Every faction counted again (an eliminated one comes back if its bases do)"); gm(x);
        }));
        lines.add(line("The Union: " + (Union.NAME.containsKey(Diplomacy.st.union) ? Union.NAME.get(Diplomacy.st.union) + ", its order " + Math.round(Union.km()) + " km farther than at first" : "no government (its patrols hold what they held)") + ".", NamedTextColor.AQUA));
        b.add(btn("The Union's government", "none, one country, a federation, the old loose one: its order spreads from its lands, the tolls there by the book, the raiders' camps cleared",
                x -> Menus.pick(x, "The Union", "", List.of("", "central", "federation", "loose"), u -> u.isEmpty() ? "no government" : Union.NAME.get(u), u -> u.isEmpty() ? "as now" : Math.round(Union.KM.get(u)) + " km a month", (y, u) -> { say(y, Union.found(u)); gm(y); }, DiplomacyMenus::gm)));
        b.add(btn("Run the month now", "fading, growth, treaties, the bold, coalitions, subjects, proposals", x -> {
            tell(x, Diplomacy.month(new java.util.Random()));
            gm(x);
        }));
        Menus.menu(p, "Diplomacy (the world's factions)", lines, b, Reputation::gmPage);
    }

    /** The choice of another faction: its name to its key. */
    static Map<String, String> others(String f) {
        Map<String, String> m = new LinkedHashMap<>();
        for (String o : Diplomacy.all()) if (!o.equals(f)) m.put(name(o), o);
        return m;
    }

    static void gmFaction(Player p, String f) {
        List<Component> lines = new ArrayList<>();
        List<Ui.Btn> b = new ArrayList<>();
        double[] seat = Diplomacy.seat(f);
        lines.add(line(name(f) + ": fighters " + num(Diplomacy.fighters(f)) + ", heads " + num(Diplomacy.heads(f)) + ", level " + Txt.f(Diplomacy.level(f)) + ", strength " + num(Diplomacy.strength(f))
                + (Diplomacy.st.strengths.containsKey(f) ? " (set)" : "") + "; seat " + (seat == null ? "unknown" : Diplomacy.st.seats.getOrDefault(f, "its strongest base"))
                + "; kin " + (Diplomacy.kinOf(f).isEmpty() ? "none" : Diplomacy.kinOf(f)) + "; radio " + (Diplomacy.radio(f) ? "yes" : "no"), NamedTextColor.WHITE));
        Peoples.gm(p, f, lines, b, x -> gmFaction(x, f));
        Diplomacy.FactionSystem sy = Diplomacy.st.systems.get(f);
        if (sy != null) {
            lines.add(line("Its system (06d): " + sy.government + "; offices: " + (sy.offices.isEmpty() ? "none" : String.join(", ", sy.offices)) + "; laws: "
                    + (sy.laws.isEmpty() ? "the defaults" : sy.laws.entrySet().stream().map(e -> e.getKey() + " " + e.getValue()).collect(java.util.stream.Collectors.joining(", "))), NamedTextColor.WHITE));
            StringBuilder gl = new StringBuilder("Its groups (people · level · loyalty):");
            for (Diplomacy.WorldGroup g : Diplomacy.groups(f)) gl.append(" ").append(g.job()).append(" ").append(Math.round(g.heads())).append(" · ").append(Txt.f(Math.round(g.level() * 10) / 10.0))
                    .append(" · ").append(Math.round(Abroad.loyalty(f, g.job()))).append(";");
            Abroad.WorldPlot wp = Abroad.plot(f);
            if (wp != null) gl.append(" A plot: ").append(String.join(", ", wp.jobs)).append(" (").append(Math.round(100 * Abroad.share(wp))).append(" % of its clout, rises at 33 %)");
            lines.add(line(gl.toString(), NamedTextColor.GRAY));
            b.add(btn("Its government (" + sy.government + ")", "after a coup or a change (06b §5)", x -> Menus.ask(x, "A government: " + name(f), "", List.of(Menus.choice("g", "The government", Society.GOVERNMENTS)),
                    form("Keep it", "", (v, y) -> { sy.government = v.getText("g"); Diplomacy.save(); gmFaction(y, f); }), y -> gmFaction(y, f))));
            b.add(btn("Its laws on people (" + Joining.lawsText(f) + ")", "leaving, newcomers and slavery (06b §6)", x -> Menus.ask(x, "Laws: " + name(f), "",
                    Joining.LAWS.entrySet().stream().map(e -> Menus.choice(e.getKey(), "On " + e.getKey(), Joining.nowFirst(e.getValue(), Joining.law(f, e.getKey())))).toList(),
                    form("Keep them", "", (v, y) -> { for (String l : Joining.LAWS.keySet()) sy.laws.put(l, v.getText(l)); Diplomacy.save(); gmFaction(y, f); }), y -> gmFaction(y, f))));
            if (Joining.slaves(f) >= 1) b.add(btn("The players freed slaves of its", "about " + Math.round(Joining.slaves(f)) + " kept; its number, everybody's who hears", x -> Menus.ask(x, "Slaves freed: " + name(f), "",
                    List.of(Ui.In.numberRange("n", Component.text("How many"), 1, Math.max(1, Math.round(Joining.slaves(f)))).step(1f).initial(1f).width(300).build()),
                    form("Enter it", "", (v, y) -> { tell(y, Joining.freed(f, Math.round(v.getFloat("n")), "freed by us")); gmFaction(y, f); }), y -> gmFaction(y, f))));
            b.add(btn("Its leader dies", "a successor by its government (you name him), its groups −10 for a month; a strongman's or a prince's: "
                    + "his passing lines keep 75 % and his subjects −30 (06b §5, the 180th)", x -> { tell(x, Abroad.leaderDies(f, "dead")); gmFaction(x, f); }));
        }
        StringBuilder rel = new StringBuilder("Reputations (its with them / the danger it sees in them):");
        for (String o : Diplomacy.all()) if (!o.equals(f)) {
            int v = Diplomacy.view(f, o);
            double d = Diplomacy.seen(o, f);
            if (v != 0 || d >= 1) rel.append(" ").append(name(o)).append(" ").append(sign(v)).append(d >= 1 ? "/" + Math.round(d) : "").append(";");
        }
        lines.add(line(rel.toString(), NamedTextColor.GRAY));
        Diplomacy.Subject s = Diplomacy.subject(f);
        if (s != null) {
            lines.add(line(name(s.overlord) + "'s " + s.kind + " (" + Math.round(s.share * 100) + " %): " + s.band + ", loyalty " + Math.round(Diplomacy.loyalty(s)), NamedTextColor.YELLOW));
            b.add(btn("Free it", "its subjection ends", x -> { say(x, Diplomacy.free(s, "the GM")); gmFaction(x, f); }));
        }
        Map<String, String> o = others(f);
        List<String> names = new ArrayList<>(o.keySet());
        b.add(btn("Set its reputation with another", "the start the region gives, or a change of heart", x -> Menus.ask(x, "A reputation: " + name(f), "−100 … +100",
                List.of(Menus.choice("o", "With", names), Ui.In.numberRange("v", Component.text("The reputation"), -100, 100).step(5f).initial(0f).width(300).build()),
                form("Set it", "", (v, y) -> { say(y, Diplomacy.set(f, o.get(v.getText("o")), Math.round(v.getFloat("v")), y.getName())); gmFaction(y, f); }), y -> gmFaction(y, f))));
        b.add(btn(Diplomacy.st.gone.contains(f) ? "It is back" : "It is eliminated", "eliminated: out of every count; a coalition against it ends", x -> {
            if (!Diplomacy.st.gone.remove(f)) Diplomacy.st.gone.add(f);
            Diplomacy.save();
            gmFaction(x, f);
        }));
        b.add(btn("A deed of its", "an attack, a place taken, a murder known, a favour done: danger and reputations by 06c §3", x -> Menus.ask(x, "A deed: " + name(f), "Against whom and what",
                List.of(Menus.choice("o", "Against / for", names), Menus.choice("k", "The deed", List.of("attacks", "takes a place", "a murder known", "does a favour")),
                        Ui.In.numberRange("s", Component.text("A place's share of its heads (%)"), 1, 100).step(1f).initial(20f).width(300).build(),
                        Ui.In.text("why", Component.text("Why (one line)")).initial("").maxLength(120).build()),
                form("Enter it", "", (v, y) -> {
                    String t = o.get(v.getText("o")), why = v.getText("why").trim();
                    switch (v.getText("k")) {
                        case "attacks" -> tell(y, Diplomacy.attack(f, t, why));
                        case "takes a place" -> tell(y, Diplomacy.taken(f, t, v.getFloat("s") / 100.0, why.isEmpty() ? "a place" : why));
                        case "a murder known" -> tell(y, Diplomacy.murder(f, t, why));
                        default -> { Diplomacy.favour(t, f, 1); say(y, name(t) + " owes " + name(f) + " a favour"); }
                    }
                    gmFaction(y, f);
                }), y -> gmFaction(y, f))));
        if (sy != null) b.add(btn("A deed of its to a class", "that job's groups in every faction that hears: a line at half toward it (06c §1)", x -> Menus.ask(x, "A deed to a class: " + name(f), "",
                List.of(Menus.choice("j", "The class", new ArrayList<>(Abroad.JOB_INTEREST.keySet())), Ui.In.numberRange("d", Component.text("The deed (−50 … +50)"), -50, 50).step(5f).initial(-20f).width(300).build(),
                        Ui.In.text("why", Component.text("What it did")).initial("").maxLength(120).build()),
                form("Enter it", "", (v, y) -> { tell(y, Abroad.classDeed(f, v.getText("j"), Math.round(v.getFloat("d")), v.getText("why").trim())); gmFaction(y, f); }), y -> gmFaction(y, f))));
        b.add(btn("It proposes a treaty", "the other's sum decides (to the players: an offer)", x -> Menus.ask(x, "A proposal: " + name(f), "",
                List.of(Menus.choice("o", "To", names), Menus.choice("k", "The treaty", new ArrayList<>(Diplomacy.TERMS.keySet()))),
                form("Propose", "", (v, y) -> { say(y, Diplomacy.propose(f, o.get(v.getText("o")), v.getText("k"), "", "(the GM)")); gmFaction(y, f); }), y -> gmFaction(y, f))));
        b.add(btn("A truce after a fight", "3 months + 1 a 10 % of the war's balance", x -> Menus.ask(x, "A truce: " + name(f), "",
                List.of(Menus.choice("o", "With", names), Ui.In.numberRange("w", Component.text("The war's balance (%)"), 0, 100).step(10f).initial(0f).width(300).build()),
                form("Sign it", "", (v, y) -> { Diplomacy.Treaty t = Diplomacy.truce(f, o.get(v.getText("o")), v.getFloat("w") / 100.0); say(y, "A truce until day " + t.until); gmFaction(y, f); }),
                y -> gmFaction(y, f))));
        for (Diplomacy.Treaty t : new ArrayList<>(Diplomacy.st.treaties)) {
            if (!t.a.equals(f) && !t.b.equals(f)) continue;
            String w = Diplomacy.other(t, f);
            b.add(btn("It breaks the " + t.kind + " with " + name(w), "the victim, everyone who hears, its danger", x -> { tell(x, Diplomacy.breakTreaty(t, f, "")); gmFaction(x, f); }));
            b.add(btn("It ends the " + t.kind + " with " + name(w), "in peace", x -> { say(x, Diplomacy.end(t, f)); gmFaction(x, f); }));
        }
        b.add(btn("Make it a subject", "a tributary (15 %) or a vassal (10-25 %)", x -> Menus.ask(x, "A subject: " + name(f), "",
                List.of(Menus.choice("o", "Its overlord", names), Menus.choice("k", "As", List.of("tributary", "vassal")),
                        Ui.In.numberRange("s", Component.text("A vassal's share (%)"), 10, 25).step(1f).initial(15f).width(300).build()),
                form("Make it so", "", (v, y) -> { say(y, Diplomacy.makeSubject(f, o.get(v.getText("o")), v.getText("k"), v.getFloat("s") / 100.0)); gmFaction(y, f); }),
                y -> gmFaction(y, f))));
        b.add(btn("Its level, strength, heads, seat, kin, radio", "the level of its fighters; a strength of your own (empty = by its fighters); its heads; its seat's place; its kin (faith or class); a working radio",
                x -> Menus.ask(x, "Settings: " + name(f), "", List.of(
                        Ui.In.numberRange("l", Component.text("Its fighters' level"), 1, 30).step(1f).initial((float) Math.clamp(Diplomacy.level(f), 1, 30)).width(300).build(),
                        Ui.In.text("s", Component.text("Its strength (empty: by its fighters)")).initial(Diplomacy.st.strengths.containsKey(f) ? Txt.f(Diplomacy.st.strengths.get(f)) : "").maxLength(10).build(),
                        Ui.In.text("p", Component.text("Its seat (a place's name, empty: its strongest base)")).initial(Diplomacy.st.seats.getOrDefault(f, "")).maxLength(40).build(),
                        Ui.In.text("k", Component.text("Its kin (empty: by its kind; - for none)")).initial(Diplomacy.st.kin.getOrDefault(f, "")).maxLength(40).build(),
                        Ui.In.text("h", Component.text("Its heads (empty: its fighters × 2.4)")).initial(Diplomacy.st.heads.containsKey(f) ? Txt.f(Diplomacy.st.heads.get(f)) : "").maxLength(10).build(),
                        Ui.In.bool("r", Component.text("A working radio")).initial(Diplomacy.radio(f)).build()),
                        form("Keep it", "", (v, y) -> {
                            Diplomacy.st.levels.put(f, (double) Math.round(v.getFloat("l")));
                            String s1 = v.getText("s").trim(), p1 = v.getText("p").trim(), k1 = v.getText("k").trim();
                            try { if (s1.isEmpty() || Double.parseDouble(s1) <= 0) Diplomacy.st.strengths.remove(f); else Diplomacy.st.strengths.put(f, Double.parseDouble(s1)); }
                            catch (NumberFormatException e) { say(y, "! the strength: a number"); }
                            if (p1.isEmpty()) Diplomacy.st.seats.remove(f); else Diplomacy.st.seats.put(f, p1);
                            if (k1.isEmpty()) Diplomacy.st.kin.remove(f); else Diplomacy.st.kin.put(f, k1.equals("-") ? "" : k1);
                            String h1 = v.getText("h").trim();
                            try { if (h1.isEmpty()) Diplomacy.st.heads.remove(f); else Diplomacy.st.heads.put(f, Double.parseDouble(h1)); }
                            catch (NumberFormatException e) { say(y, "! the heads: a number"); }
                            if (Boolean.TRUE.equals(v.getBoolean("r"))) Diplomacy.st.radios.add(f); else Diplomacy.st.radios.remove(f);
                            Diplomacy.save();
                            gmFaction(y, f);
                        }), y -> gmFaction(y, f))));
        Menus.menu(p, "The world: " + name(f), lines, b, DiplomacyMenus::gm);
    }
}
