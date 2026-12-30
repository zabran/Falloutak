package cz.lollywood.falloutak;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

import static cz.lollywood.falloutak.Diplomacy.US;
import static cz.lollywood.falloutak.Diplomacy.name;

/**
 * THE STATE (TODO 267; Lore `GMb` §3, `06c` §4b; the 245th, Marek 12-29: *"once working, players essentially go from playing a tribe to playing a state"*; its form the 249th: *"communities becoming a group, but they still need to be made up of
 * their own groups, which also have their own loayality. So it turns into 2 level system."*). Two levels, each what it was before:
 * <ul>
 * <li><b>below</b>, every community keeps its groups (a row a job, {@link Diplomacy#groups}) and its own government; what a group thinks of ITS LEADER stays {@link Abroad#loyalty}, what it thinks of THE STATE are lines here ({@link #loyalty});
 *   the players' shelter keeps its government too, theirs (*"nothing stops them to hold more goverments at once"*);</li>
 * <li><b>above</b>, the community is one {@link Member}: its loyalty its groups' by their clout ({@link #mood}), and its CONTROL, Crusader Kings 3's: 0 to 100, what of the state's hand reaches it.</li>
 * </ul>
 * <b>Joining</b> (*"through reputation, dilomacy, threat or violence"*, {@link #WAYS}): the harder, the less control and the worse the mood. <b>Tax and service</b>: *"The unhappy people can only pay less if you do not have proper tax system in
 * place"*: under control everybody pays, beyond it only who likes to ({@link #paid}). <b>Another government or leader</b> for a member (*"it will not be liked"*, {@link #impose}). <b>Leaving is a rebellion</b> ({@link #month}); one put down,
 * its government falls *"without another penalities"*. <b>The state's laws</b> ({@link #LAWS}): what no tribe needed. The numbers mine, EXAMPLE, where no source is named [CK3: a point of control under 100 costs 1 % of the tax and half a percent of
 * the levies; its marshal raises it by about 0.5-1 a month, here faster: our months are few].
 */
final class Realm {
    private Realm() {}

    /** A community in the state. */
    static final class Member {
        String f = "", how = "";
        int since;
        double control;
        /** It rose: it pays and sends nothing until it is beaten or gone. */
        boolean rebel;
        /** Until this day its government may be changed for nothing (a rising put down). */
        int fallen = -1;
        /** Who was set over it by the state ("" its own). */
        String governor = "";
    }

    static final class St {
        String name = "", marshalAt = "";
        int founded = -1, month = Integer.MIN_VALUE;
        List<Member> members = new ArrayList<>();
        Map<String, String> laws = new TreeMap<>();
        /** The day each law was last changed: one changes at most once a month (06b §6). */
        Map<String, Integer> lawDays = new TreeMap<>();
        /** What each group of a member holds for or against the state, by "faction|job" ({@link Society.Line}). */
        Map<String, List<Society.Line>> lines = new TreeMap<>();
    }

    /** A way in: the control it starts with, every group's line to the state and its days, the armed groups' on top. */
    record WayIn(double control, int groups, int armed, int days, String text) {}
    static final Map<String, WayIn> WAYS = new LinkedHashMap<>();
    static {
        WAYS.put("reputation", new WayIn(60, 20, 0, 360, "they asked for it themselves"));
        WAYS.put("diplomacy", new WayIn(45, 5, 0, 180, "it was agreed"));
        WAYS.put("threat", new WayIn(25, -20, -10, 360, "they were made to"));
        WAYS.put("force", new WayIn(10, -40, -10, 720, "they were beaten"));
    }
    /** To give up being one's own is asked beyond an alliance ({@value #GIVE} off its sum); the envoy's Rhetorics count a fifth, on the reputation's scale, as his gifts and his music do. */
    static final int LIKED = 60, GIVE = 20, WORD = 5, THREAT_REP = -20, FORCE_REP = -40, LAW_DAYS = Society.LAW_DAYS;
    static final double THREAT_RATIO = 2, UNREST = -20, RISE = -50, RISE_LOW = -30, LOW = 30, RISE_CHANCE = 0.3, IMPOSED = -40, IMPOSED_CONTROL = -20, NEIGHBOURS = -5, FALLEN_CONTROL = 20;
    static final int IMPOSED_DAYS = 360, FALLEN_DAYS = 90;

    /** The laws of a state, the first the one it starts with. */
    static final Map<String, List<String>> LAWS = new LinkedHashMap<>();
    static {
        LAWS.put("tax", List.of("none", "a tenth", "a fifth", "a third"));
        LAWS.put("service", List.of("volunteers", "one in twenty", "one in ten"));
        LAWS.put("roads", List.of("each its own tolls", "free within the state"));
        LAWS.put("courts", List.of("each its own", "one law"));
        LAWS.put("money", List.of("barter", "the state's money"));
        LAWS.put("arms", List.of("free", "the army's alone"));
        LAWS.put("granary", List.of("each for itself", "the state feeds the hungry"));
        LAWS.put("rights", List.of("as each likes", "ghouls and robots equal", "people only"));
        LAWS.put("schools", List.of("each its own", "the state's"));
    }
    static final Map<String, Double> TAX = Map.of("none", 0.0, "a tenth", 0.1, "a fifth", 0.2, "a third", 1 / 3.0), SERVICE = Map.of("volunteers", 0.02, "one in twenty", 0.05, "one in ten", 0.1);
    /** For or against, by a law's option: the interests ({@link Abroad#JOB_INTEREST}) and the jobs by name; "all" everybody. */
    static final Map<String, Map<String, Integer>> VIEWS = new LinkedHashMap<>();
    static {
        VIEWS.put("a tenth", Map.of("all", -5));
        VIEWS.put("a fifth", Map.of("all", -12, "trade", -3));
        VIEWS.put("a third", Map.of("all", -25, "trade", -5));
        VIEWS.put("one in twenty", Map.of("families", -5, "food", -3, "safety", 5));
        VIEWS.put("one in ten", Map.of("families", -10, "food", -8, "safety", 5));
        VIEWS.put("free within the state", Map.of("trade", 12, "safety", -3));
        VIEWS.put("one law", Map.of("trade", 5, "hours", 5, "leaders", -10));
        VIEWS.put("the state's money", Map.of("trade", 8, "food", -3));
        VIEWS.put("the army's alone", Map.of("fighters", -8, "hunters", -15, "families", 5));
        VIEWS.put("the state feeds the hungry", Map.of("dependants", 10, "unskilled", 15, "families", 8));
        VIEWS.put("ghouls and robots equal", Map.of("ghouls", 25, "research", 5));
        VIEWS.put("people only", Map.of("ghouls", -40, "research", -5));
        VIEWS.put("the state's", Map.of("research", 10, "families", 8));
    }
    /** What a law costs of the state's income, and what one law of the courts and the state's money give the hand of the state. */
    static final double GRANARY = 0.10, SCHOOLS = 0.05, MONEY_PAID = 0.10, COURTS = 1, GROWS = 2, MARSHAL = 20;

    static St st() { if (Diplomacy.st.realm == null) Diplomacy.st.realm = new St(); return Diplomacy.st.realm; }

    static boolean stands() { return st().founded >= 0; }

    static Member member(String f) { for (Member m : st().members) if (m.f.equals(f)) return m; return null; }

    static String law(String law) { return st().laws.getOrDefault(law, LAWS.get(law).get(0)); }

    /** The state is there (a quest's way, or the GM): its members come one by one. */
    static String found(String called) {
        if (stands()) return "! " + st().name + " stands already";
        st().name = called;
        st().founded = Diplomacy.day();
        Diplomacy.save();
        return called + " is founded: other communities may join it (the faction's page, The state)";
    }

    // ------------------------------------------------------------------ the two levels' moods
    private static double now() { return Diplomacy.day() * 24.0; }

    static List<Society.Line> lines(String f, String job) { return st().lines.computeIfAbsent(Abroad.key(f, job), k -> new ArrayList<>()); }

    /** The groups of a member that count in it: not those it holds captive. */
    static List<Diplomacy.WorldGroup> groups(String f) { return Diplomacy.groups(f).stream().filter(g -> !Diplomacy.held(g.job())).toList(); }

    /** What the state's laws are to a group: by its interest, by its job, for the ghouls' own. */
    static int laws(String f, String job) {
        String interest = Abroad.JOB_INTEREST.getOrDefault(job, "");
        Diplomacy.FactionSystem sy = Diplomacy.st.systems.get(f);
        boolean ghouls = sy != null && sy.jobs.containsKey("ghouls") || Diplomacy.kinOf(f).equals("ghouls");
        int v = 0;
        for (String l : LAWS.keySet()) {
            Map<String, Integer> w = VIEWS.getOrDefault(law(l), Map.of());
            v += w.getOrDefault("all", 0) + w.getOrDefault(interest, 0) + w.getOrDefault(job, 0) + (ghouls ? w.getOrDefault("ghouls", 0) : 0);
        }
        return v;
    }

    /** The same for a group of the players' own shelter, by its interests ({@link Wants}): the state's laws are its laws too; its tax is its own store. */
    static int ours(String interests) {
        if (!stands()) return 0;
        int v = 0;
        for (String l : LAWS.keySet()) if (!l.equals("tax")) for (String i : interests.split(",")) if (!i.isBlank()) v += VIEWS.getOrDefault(law(l), Map.of()).getOrDefault(i.trim(), 0);
        return v;
    }

    /** A group's loyalty to the state: its lines, the laws. */
    static double loyalty(String f, String job) { return Society.clamp(Society.sum(st().lines.getOrDefault(Abroad.key(f, job), List.of()), now()) + laws(f, job), -100, 100); }

    /** The community's: its groups' by their clout; one whose people nobody has counted: its reputation with us. */
    static double mood(String f) {
        double all = 0, sum = 0;
        for (Diplomacy.WorldGroup g : groups(f)) { double c = Abroad.clout(g); all += c; sum += c * loyalty(f, g.job()); }
        return all <= 0 ? Reputation.of(f) : sum / all;
    }

    private static void all(String f, String key, String why, int v, int armed, int days) {
        for (Diplomacy.WorldGroup g : groups(f)) Society.add(lines(f, g.job()), key, why, v + (g.armed() ? armed : 0), days, now());
    }

    // ------------------------------------------------------------------ joining
    /** Does it agree (≥ 0): the sum of every proposal ({@link Diplomacy#acceptance}, 06c §6: what they think of us, our strength beside theirs, a favour owed, what they fear), an alliance's, less {@value #GIVE}. {@code envoy}, {@code word} as a treaty's. */
    static double sum(String f, double rhetorics, int envoy, int word, boolean favours) { return Diplomacy.acceptance(US, f, "alliance", favours, envoy, word + (int) Math.round(rhetorics / WORD)) - GIVE; }

    /** A law of the state changed, or why not. */
    static String enact(String law, String option) {
        if (option.equals(law(law))) return "The law on " + law + " says so already.";
        int wait = lawWait(law);
        if (wait > 0) return "! that law was changed lately: " + wait + " days more";
        st().laws.put(law, option);
        st().lawDays.put(law, Diplomacy.day());
        Diplomacy.save();
        return "The state's " + law + ": " + option;
    }

    /** The state's order of the day ({@link Society#ORDERS}): whether its granary feeds the hungry [mine]. */
    static final List<String> ORDERS = List.of("granary");

    /** The state's first day: every law as they like, as a faction's ({@link Society#founding}). */
    static boolean founding() { return stands() && Diplomacy.day() <= st().founded + 1; }

    static int lawWait(String law) { if (founding() || ORDERS.contains(law)) return 0; Integer d = st().lawDays.get(law); return d == null ? 0 : Math.max(0, d + LAW_DAYS - Diplomacy.day()); }

    /** Our strongman or prince is gone and has named no heir (06b §5): every member, as every vassal, {@code v} toward the state. */
    static void heirless(int v) { if (stands()) for (Member m : st().members) all(m.f, "heirless", "its strongman gone, no heir", v, 0, IMPOSED_DAYS); }

    /** Whom the state may take in: a community or a group with a seat, not the great powers' and nobody who talks to nobody. */
    static List<String> outside() {
        List<String> l = new ArrayList<>();
        for (String f : Diplomacy.all()) {
            if (f.equals(US) || member(f) != null || f.equals("bands") || f.startsWith("army:") || POWERS.contains(f) || Diplomacy.eliminated(f)) continue;
            if (Travel.map != null && Travel.map.relentless.contains(f)) continue;
            if (Diplomacy.st.systems.containsKey(f)) l.add(f);
        }
        return l;
    }
    static final java.util.Set<String> POWERS = java.util.Set.of("patrol:union", "patrol:russia", "patrol:league", "patrol:ukraine", "patrol:hungary", "patrol:serbia");

    /** Why this way is shut now, or "". {@code rhetorics} the envoy's (the bluff of a threat too). */
    static String shut(String f, String way, double rhetorics) { return shut(f, way, rhetorics, 0, 0); }

    static String shut(String f, String way, double rhetorics, int envoy, int word) {
        if (!stands()) return "there is no state yet";
        if (f.equals(US)) return "you are in it";
        if (member(f) != null) return "it is in it";
        if (Diplomacy.eliminated(f)) return "nobody is left there";
        return switch (way) {
            case "reputation" -> Reputation.of(f) >= LIKED ? "" : "they like us " + Reputation.of(f) + " of " + LIKED;
            case "diplomacy" -> { double a = sum(f, rhetorics, envoy, word, true); yield a >= 0 ? "" : "they would refuse (" + Math.round(a) + "; what they think of you, your strength, your Rhetorics, gifts and favours must make 0)"; }
            case "threat" -> threat(f, rhetorics) >= THREAT_RATIO ? "" : "they see us " + Txt.f(Math.round(threat(f, rhetorics) * 10) / 10.0) + " times as strong, " + Txt.f(THREAT_RATIO) + " needed";
            default -> "";
        };
    }

    /** How strong they see us against them. */
    static double threat(String f, double rhetorics) { return Diplomacy.ratio(US, f, 0, 100) * Tribute.bluff(rhetorics); }

    /** In it comes. The world hears of a threat and of a conquest. */
    static List<String> join(String f, String way) {
        List<String> out = new ArrayList<>();
        WayIn w = WAYS.get(way);
        if (w == null || !stands() || member(f) != null || f.equals(US)) return List.of("! not so");
        Member m = new Member();
        m.f = f; m.how = way; m.since = Diplomacy.day(); m.control = w.control();
        st().members.add(m);
        Diplomacy.st.subjects.removeIf(s -> s.subject.equals(f) && s.overlord.equals(US));   // a tributary of ours becomes one of us
        all(f, "joined", "how it joined: " + w.text(), w.groups(), w.armed(), w.days());
        out.add(name(f) + " joins " + st().name + ": " + w.text() + " (control " + Math.round(w.control()) + ")");
        if (way.equals("threat")) { out.add(Diplomacy.relate(f, US, THREAT_REP, "made to join", "the state")); out.addAll(Diplomacy.taken(US, f, 0.25, name(f) + " by a threat")); }
        if (way.equals("force")) { out.add(Diplomacy.relate(f, US, FORCE_REP, "conquered", "the state")); out.addAll(Diplomacy.taken(US, f, 1, name(f) + " by force")); }
        Diplomacy.save();
        return out;
    }

    // ------------------------------------------------------------------ the state's hand
    /** Who likes the state pays all he owes, who does not half, who hates it nothing ({@link Diplomacy#paying}'s bands). */
    static double willing(double mood) { return Diplomacy.paying(mood); }

    /** The share of what it owes that comes in: under control everybody's, beyond it the willing's; the state's own money is easier to count. */
    static double paid(Member m) {
        if (m.rebel) return 0;
        double c = Math.min(1, m.control / 100 + (law("money").equals("the state's money") ? MONEY_PAID : 0));
        return c + (1 - c) * willing(mood(m.f));
    }

    /** A week's tax in Food III, as a subject's payment is reckoned; −1 when nobody has counted its heads. What the granary and the schools eat is off it. */
    static int tax(Member m) {
        double h = Diplomacy.heads(m.f);
        if (Double.isNaN(h)) return -1;
        double keep = 1 - (law("granary").equals("each for itself") ? 0 : GRANARY) - (law("schools").equals("each its own") ? 0 : SCHOOLS);
        return (int) Math.round(h * Tribute.FOOD_HEAD_WEEK * TAX.get(law("tax")) * paid(m) * keep);
    }

    /** Those it sends to the state's army: half of the levy comes however weak the state's hand [CK3]. */
    static int levy(Member m) {
        double h = Diplomacy.heads(m.f);
        return m.rebel || Double.isNaN(h) ? 0 : (int) Math.round(h * SERVICE.get(law("service")) * (0.5 + 0.5 * paid(m)));
    }

    /** The state's army in the measure of a faction's strength ({@link Diplomacy#strength}). */
    static double strength() {
        double s = 0;
        if (stands()) for (Member m : st().members) { double l = Diplomacy.level(m.f); s += levy(m) * 2 * Math.sqrt(Math.max(1, Double.isNaN(l) ? 1 : l)); }
        return s;
    }

    /** The road through a member's ground: free by the law of the roads. */
    static boolean free(String f) { Member m = member(f); return stands() && m != null && !m.rebel && law("roads").equals("free within the state"); }

    /** A month's change of the control: it grows by itself, by the marshal where he is ({@code leadership} ÷ {@value #MARSHAL}), by one law of the courts; the farther the slower; it falls where they are against us. */
    static double grows(Member m, double leadership, double km) {
        double g = GROWS + (law("courts").equals("one law") ? COURTS : 0) + (m.f.equals(st().marshalAt) ? Math.max(0, leadership) / MARSHAL : 0);
        g *= Double.isNaN(km) ? 1 : Math.max(0.4, 1 - km / 400);
        double l = mood(m.f);
        return l <= UNREST ? g - 5 : g;
    }

    // ------------------------------------------------------------------ another government
    /** Another government or leader over a member. Its people do not like it, the others fear for theirs; a rebel beaten lately has lost the right to complain (*"without another penalities"*). */
    static List<String> impose(String f, String government, String governor) {
        Member m = member(f);
        List<String> out = new ArrayList<>();
        if (m == null || m.rebel) return List.of(m == null ? "! not in the state" : "! it is in arms: beat it first");
        Diplomacy.FactionSystem sy = Diplomacy.st.systems.computeIfAbsent(f, k -> new Diplomacy.FactionSystem());
        String was = sy.government;
        if (!government.isEmpty()) sy.government = government;
        m.governor = governor;
        boolean free = m.fallen >= Diplomacy.day();
        if (!free) {
            all(f, "imposed", "a government they did not choose", (int) IMPOSED, 0, IMPOSED_DAYS);
            m.control = Math.max(0, m.control + IMPOSED_CONTROL);
            for (Member o : st().members) if (o != m) all(o.f, "imposed on " + f, "what was done to " + name(f), (int) NEIGHBOURS, 0, IMPOSED_DAYS / 2);
        }
        Abroad.politics(f);
        out.add(name(f) + ": " + (sy.government.equals(was) ? "" : "from " + (was.isEmpty() ? "its own ways" : was) + " to " + sy.government) + (governor.isEmpty() ? "" : (sy.government.equals(was) ? "" : ", ") + governor + " over it")
                + (free ? "; it rose and lost, nobody may complain" : "; every group of it " + (int) IMPOSED + " for a year, the other members' " + (int) NEIGHBOURS));
        Diplomacy.save();
        return out;
    }

    // ------------------------------------------------------------------ the month
    /** Each game month: the control, whoever has had enough rises. {@code leadership} the marshal's. */
    static List<String> month(double leadership, Random rnd) {
        List<String> out = new ArrayList<>();
        if (!stands()) return out;
        for (Member m : new ArrayList<>(st().members)) {
            if (m.rebel || Diplomacy.eliminated(m.f)) continue;
            m.control = Society.clamp(m.control + grows(m, leadership, Diplomacy.km(US, m.f)), 0, 100);
            double l = mood(m.f);
            if ((l <= RISE || l <= RISE_LOW && m.control < LOW) && rnd.nextDouble() < RISE_CHANCE) {
                m.rebel = true;
                out.add("! " + name(m.f) + " LEAVES " + st().name + ": a rebellion (its mood " + Math.round(l) + ", control " + Math.round(m.control) + "). It pays and sends nothing until it is beaten: a battle, or let it go");
            } else if (l <= UNREST) out.add("! " + name(m.f) + " grumbles against " + st().name + " (its mood " + Math.round(l) + ", control " + Math.round(m.control) + ")");
        }
        Diplomacy.save();
        return out;
    }

    /** Our odds against its rising, the state's army with us; arms in the army's hands alone halve what it can raise. */
    static double odds(String f) {
        double a = Diplomacy.strength(US), b = Diplomacy.strength(f);
        if (Double.isNaN(a) || Double.isNaN(b)) return 0.5;
        if (law("arms").equals("the army's alone")) b /= 2;
        return a / Math.max(1e-9, a + b);
    }

    /** The rising ends: beaten (a battle the GM saw, or the odds), its government is ours to change for {@value #FALLEN_DAYS} days and nobody blames us; or it is gone. */
    static String ends(String f, boolean beaten) {
        Member m = member(f);
        if (m == null || !m.rebel) return "! it is not in arms";
        if (!beaten) {
            st().members.remove(m);
            st().lines.keySet().removeIf(k -> k.startsWith(f + "|"));
            Diplomacy.truce(US, f, 0.5);
            Diplomacy.save();
            return name(f) + " is gone from " + st().name + "; a truce holds";
        }
        m.rebel = false;
        m.control = FALLEN_CONTROL;
        m.fallen = Diplomacy.day() + FALLEN_DAYS;
        for (Diplomacy.WorldGroup g : groups(f)) lines(f, g.job()).removeIf(l -> l.value < 0 && !l.live());     // what drove them out is fought out
        Diplomacy.save();
        return name(f) + " is beaten and stays: for " + FALLEN_DAYS + " days its government may be changed and nobody will hold it against us";
    }

    /** What the Speaker and the page say of a member. */
    static String text(Member m) {
        if (m.rebel) return name(m.f) + ": IN ARMS against the state (our odds " + Math.round(100 * odds(m.f)) + " %)";
        double l = mood(m.f);
        int t = tax(m);
        return name(m.f) + ": mood " + Math.round(l) + ", control " + Math.round(m.control) + " · pays " + Math.round(100 * paid(m)) + " % of what it owes" + (t > 0 ? " (" + t + " Food III a week)" : t < 0 ? " (nobody has counted its heads)" : "")
                + " · sends " + levy(m) + (m.governor.isEmpty() ? "" : " · " + m.governor + " over it");
    }

    /** Its groups, the angriest first, each with why. */
    static List<String> groupsText(String f) {
        List<Diplomacy.WorldGroup> l = new ArrayList<>(groups(f));
        l.sort(java.util.Comparator.comparingDouble(g -> loyalty(f, g.job())));
        List<String> out = new ArrayList<>();
        for (Diplomacy.WorldGroup g : l) {
            StringBuilder why = new StringBuilder();
            for (Society.Line x : st().lines.getOrDefault(Abroad.key(f, g.job()), List.of())) if (x.live() || x.until > now()) why.append(why.isEmpty() ? "" : ", ").append(x.reason).append(" ").append(Diplomacy.sign(x.value));
            int laws = laws(f, g.job());
            if (laws != 0) why.append(why.isEmpty() ? "" : ", ").append("the state's laws ").append(Diplomacy.sign(laws));
            out.add(g.job() + " (" + Math.round(g.heads()) + "): " + Diplomacy.sign(loyalty(f, g.job())) + " to the state" + (why.isEmpty() ? "" : " (" + why + ")") + ", " + Diplomacy.sign(Abroad.loyalty(f, g.job())) + " to its own leader");
        }
        return out;
    }
}
