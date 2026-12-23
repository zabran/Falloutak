package cz.lollywood.falloutak;

import com.google.gson.Gson;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ObjIntConsumer;
import java.util.Random;
import java.util.StringJoiner;

/**
 * THE 186th (Marek 12-22, question 222: *"lets add them. Good idea. With rules+laws for prevention."*; Lore `04b` §7): the brothel's
 * diseases among the base's groups, a day at a time. Pure Java: the tests run it.
 * <ul>
 *   <li><b>the germs</b>: gonorrhoea a contact 0.4 worker to client, 0.2 back, ~105 days untreated, felt by 9 men in 10 and 4 women in 10
 *   (Hui et al. 2013 [R]); syphilis 0.365 (0.09-0.64), catching for 154 days, then ~5 years no new one takes [X]; its felt shares [mine];</li>
 *   <li><b>a day</b>: 2 clients a worker, drawn from the groups' adults by their taste for the house; who feels ill stays away;</li>
 *   <li><b>nobody catches it from nothing</b> (the 187th: *"there must be someone to catch it from first"*): a case comes from a worker or a
 *   client who has it, here or in a town our people stop at ({@link Town}: its people and its house run by the same rules since day D, from
 *   Europe's share before the war), or with those who join us ({@link #join});</li>
 *   <li><b>the resistance</b> (the 187th): each contact × (1 − his poison and disease resistance), the found chances an average body's
 *   ({@link #takes});</li>
 *   <li><b>the house's rules</b> ({@link Production.Building#condoms}, {@link Production.Building#checks}): no condom, no service (a contact's
 *   chance × 0.2, fitted to Thailand's and Cambodia's programmes [inf]; a box of 100 is a Medicine III); a check every week (Nevada's law
 *   [R]): the laboratory of an Infirmary III finds 95 %, an Infirmary II only what shows (why the 19th century's inspections did so
 *   little), and who is found is off duty; an Infirmary IV finds every case and removes it on the spot, no dose and no rest (the 187th);</li>
 *   <li><b>the faction's laws</b>: "brothel" free, licensed (both rules always) or banned; "disease" voluntary, a duty to be treated, a duty
 *   and tracing (the Czechoslovak act of 1922, §§ 2, 5, 7 and 14 [R]);</li>
 *   <li><b>the cure</b>: a dose of Medicine III a case at a working Infirmary; the ill cost their group mood and work;</li>
 *   <li><b>HIV</b> (the 188th, Marek 12-23: *"please add HIV as well"*; {@link #HIV}): a contact 0.04 % to the client, 0.08 % back, × 5.3 with
 *   a syphilis on either (Boily et al. 2009 [R]); ~10 years unknown, ~1.5 of AIDS, then death; antiretrovirals hold it and stop it passing on,
 *   a box a case a month; only an Infirmary IV removes it; who is found with it leaves the house.</li>
 * </ul>
 * A worker's cases move with him: into the house when he starts there, back to his group when he leaves ({@link #moves}).
 */
final class Venereal {
    private Venereal() {}

    /** A contact's chance worker → client and back, the days it is carried untreated, the shares of clients and of workers who feel it, the days
     *  one it ran its course in cannot catch it again (a cured one can). */
    record Germ(String name, double toClient, double toWorker, double days, double feltClient, double feltWorker, double immune) { }

    /** HIV: its days the ~10.3 years to AIDS of the 11.8 to death (infected at 30: the CASCADE cohorts [X]); nobody feels it before. */
    static final Germ HIV = new Germ("HIV", 0.0004, 0.0008, 3760, 0, 0, 0);
    static final List<Germ> GERMS = List.of(new Germ("Gonorrhoea", 0.4, 0.2, 105, 0.9, 0.4, 0), new Germ("Syphilis", 0.365, 0.365, 154, 0.6, 0.3, 5 * 365), HIV);
    /** HIV: a contact × this with a syphilis's sores on either; AIDS's days to death [m]; a box's days; a transfusion's chance [m]. */
    static final double SORES = 5.3, AIDS = 550, BLOOD = 0.925;
    static final int MONTH = 30;
    /** Clients a worker a day; a condom's cut of the chance; condoms a box; a found worker's days off. */
    static final double VISITS = 2, CONDOM = 0.8, BOX = 100, REST = 7;
    /** An average body's poison and disease resistance (every attribute 5, Survival untrained): the germs' found chances are its own. */
    static final double AVERAGE = 0.29;
    /** The chance a day that one who feels it goes to the doctor: on his own, by the duty [mine]; what a laboratory finds [mine]. */
    static final double SEEK = 1.0 / 7, DUTY = 1.0 / 3, LAB = 0.95;
    /** The ill: their share's work lost (20.7 days a case of ~105: the US Army 1917-18 [X/inf]) and the mood's line for a group all ill. */
    static final double LOST = 0.2, MOOD = -5;
    static final String HOUSE = "Brothel";

    /** A contact's chance × this for a body of this resistance: 1 for the average one, 0 for one that cannot fall ill. */
    static double takes(double resistance) { return Math.max(0, 1 - resistance) / (1 - AVERAGE); }

    /** A group's resistance by its statblock (its body, Endurance, Survival, genes); a body running on power catches nothing. */
    static double resistance(Character statblock) {
        return statblock == null ? AVERAGE : "power".equals(statblock.tpl().needs()) ? 1 : Diseases.resistance(statblock);
    }

    /** A house's workers' resistance: their groups', the mean. */
    static double resistance(Production.Building b, Population pop) {
        double s = 0;
        for (String id : b.crew) { Population.Group g = groupOf(id, pop); s += g == null ? AVERAGE : g.resistance; }
        return b.crew.isEmpty() ? AVERAGE : s / b.crew.size();
    }

    /** A worker's group, null for one there is no more. */
    private static Population.Group groupOf(String id, Population pop) {
        if (pop == null) return null;
        if (!Population.isHead(id)) { Population.Person q = pop.person(id); return q == null ? null : pop.group(q.group); }
        Population.Group g = pop.group(Population.headGroup(id));
        return g == null || Population.headIndex(id) > g.heads ? null : g;
    }

    // ------------------------------------------------------------------ the counts of a group or a house: {unknowing, felt, off duty (a house's), immune};
    // HIV's in a group: {unknowing, AIDS, known (he keeps away from the house), held by the drugs}, in a house the unknowing alone
    static int[] of(Map<String, int[]> ill, String germ) { return ill.computeIfAbsent(germ, k -> new int[4]); }

    /** Its ill, the unknowing with them. */
    static int sum(Map<String, int[]> ill) { int n = 0; for (int[] a : ill.values()) n += a[0] + a[1] + a[2]; return n + of(ill, HIV.name())[3]; }

    /** Those who stay away from the house: who feel ill, and who know of their HIV. */
    static int away(Map<String, int[]> ill) { return felt(ill) + of(ill, HIV.name())[2]; }

    /** A germ's name inside a sentence. */
    static String say(String germ) { return germ.equals(HIV.name()) ? germ : germ.toLowerCase(java.util.Locale.ROOT); }

    static int felt(Map<String, int[]> ill) { int n = 0; for (int[] a : ill.values()) n += a[1]; return n; }

    /** A day of the course: each case ends one day in its length (then immune a while), the immunity too. */
    private static void course(int[] a, Germ m, Random rnd) {
        for (int i = 0; i < 3; i++) {
            int n = binomial(a[i], 1 / m.days(), rnd);
            a[i] -= n;
            if (m.immune() > 0) a[3] += n;
        }
        if (a[3] > 0) a[3] -= binomial(a[3], 1 / m.immune(), rnd);
    }

    /** A house's workers off duty: found ill with no cure yet, or resting after it. */
    static int off(Production.Building b) {
        int n = b.rest.size();
        for (int[] a : b.ill.values()) n += a[2];
        return Math.min(n, b.crew.size());
    }

    static int serving(Production.Building b) { return b.crew.size() - off(b); }

    static boolean condoms(Production.Building b, Population pop) { return b.condoms || Society.law(pop, "brothel").equals("licensed"); }

    static boolean checks(Production.Building b, Population pop) { return b.checks || Society.law(pop, "brothel").equals("licensed"); }

    /** A group's adults: its members less its children (the GM's count, else Czechia's share × its kids). */
    static int adults(Population pop, Population.Group g) {
        return Math.max(0, (int) Math.floor(pop.members(g.name) - Shifts.children(pop, List.of(g))));
    }

    /** The group's work with its ill ({@link #LOST} of a sick man's day). */
    static double work(Population.Group g) { return 1 - LOST * Math.max(0, Math.min(1, g.illShare)); }

    // ------------------------------------------------------------------ the day
    /** A day of the base's groups and its houses; what the GM hears. */
    static List<String> day(Production pr, Population pop, List<Population.Group> ours, Base base, long day, Random rnd) {
        List<String> out = new ArrayList<>();
        int doctor = infirmary(pr);
        boolean traced = false, contacts = false;
        int[] adults = new int[ours.size()];
        for (int i = 0; i < adults.length; i++) adults[i] = adults(pop, ours.get(i));
        for (Production.Building b : pr.buildings) {
            if (!HOUSE.equals(b.kind)) continue;
            b.rest.removeIf(d -> d <= day);
            moves(b, pop, rnd);
            fit(b);
            b.shut = Society.law(pop, "brothel").equals("banned") || b.condition <= 0;
            double visits = b.shut ? 0 : Math.min(VISITS * serving(b), demand(ours, adults));
            boolean safe = condoms(b, pop);
            if (safe && visits > 0 && !box(b, base, visits)) {
                b.shut = true;
                visits = 0;
                out.add(b.name + ": no condoms in the store (a box is a Medicine III), shut by its own rule");
            }
            visits(b, ours, adults, visits, safe, resistance(b, pop), rnd);
        }
        for (Population.Group g : ours) {
            for (Germ m : GERMS) {
                if (m == HIV) continue;
                int[] a = of(g.ill, m.name());
                course(a, m, rnd);
                int seek = doctor > 0 ? binomial(a[1], law(pop) > 0 ? DUTY : SEEK, rnd) : 0;
                for (int i = 0; i < seek && cure(base, doctor); i++) { a[1]--; traced |= law(pop) == 2; }
            }
        }
        for (Production.Building b : pr.buildings) {
            if (!HOUSE.equals(b.kind)) continue;
            for (Germ m : GERMS) {
                if (m == HIV) { sicken(b, pop, ours, rnd); continue; }
                int[] a = of(b.ill, m.name());
                course(a, m, rnd);
                int seek = doctor > 0 ? binomial(a[1], law(pop) > 0 ? DUTY : SEEK, rnd) : 0;
                for (int i = 0; i < seek && cure(base, doctor); i++) { a[1]--; rest(b, doctor, day); traced |= law(pop) == 2; }
                while (a[2] > 0 && doctor > 0 && cure(base, doctor)) { a[2]--; rest(b, doctor, day); }
            }
            if ((checks(b, pop) && Math.floorMod(day, 7L) == 0) || traced) {
                int hiv = of(b.ill, HIV.name())[0], found = check(b, pop, ours, base, doctor, day, rnd);
                hiv -= of(b.ill, HIV.name())[0];
                if (found > 0) out.add(b.name + ": the doctor found " + found + " of its workers ill; " + (doctor >= 4 ? "removed" : "off duty"
                        + (hiv > 0 ? ", " + hiv + " with HIV: back to their groups, others in their place" : "")));
                else if (doctor < 2 && checks(b, pop)) out.add(b.name + ": its weekly check needs an Infirmary II (what shows) or III-IV (the laboratory)");
                contacts |= hiv > 0 && law(pop) == 2;
            }
        }
        for (Population.Group g : ours) {
            int dead = hiv(g.ill, base, doctor, contacts, day, rnd);
            if (dead > 0) { out.add("! " + g.name + ": " + (dead == 1 ? "one of them dies" : dead + " of them die") + " of AIDS"); deaths.accept(g, dead); }
        }
        for (Population.Group g : ours) {
            g.illShare = Math.min(1, felt(g.ill) / (double) Math.max(1, pop.members(g.name)));
            Society.live(g.moodLines, "ill", "venereal disease (" + felt(g.ill) + " ill)", Math.round(MOOD * g.illShare * 10) / 10.0);
        }
        if (Math.floorMod(day, 7L) == 0) { String r = report(pr, ours); if (r != null) out.add(r); }
        return out;
    }

    /** HIV's day in a group ({@link #GERMS}' last): the unknowing and the known fall ill with AIDS, who die of it (how many today); an Infirmary IV
     *  removes the known cases, below it the drugs hold them: a box a case now and each {@link #MONTH} days, without one it grows again;
     *  {@code contacts}: the law's tracing after a worker was found, the laboratory finds the clients too. */
    static int hiv(Map<String, int[]> ill, Base base, int doctor, boolean contacts, long day, Random rnd) {
        int[] a = of(ill, HIV.name());
        if (a[0] + a[1] + a[2] + a[3] == 0) return 0;
        int dead = binomial(a[1], 1 / AIDS, rnd);
        a[1] -= dead;
        for (int i = 0; i < 3; i += 2) { int n = binomial(a[i], 1 / HIV.days(), rnd); a[i] -= n; a[1] += n; }
        if (contacts && doctor >= 3) { int n = doctor >= 4 ? a[0] : binomial(a[0], LAB, rnd); a[0] -= n; a[2] += n; }
        int seek = doctor > 0 ? binomial(a[1], SEEK, rnd) : 0;
        if (doctor >= 4) { a[1] -= seek; a[2] = a[3] = 0; return dead; }
        if (Math.floorMod(day, (long) MONTH) == 0) for (int n = a[3]; n > 0; n--) if (doctor == 0 || !dose(base)) { a[3]--; a[2]++; }
        while (seek-- > 0 && dose(base)) { a[1]--; a[3]++; }
        while (a[2] > 0 && doctor > 0 && dose(base)) { a[2]--; a[3]++; }
        return dead;
    }

    /** A house's HIV: a worker who falls ill with AIDS goes back to his group, another takes his place. */
    private static void sicken(Production.Building b, Population pop, List<Population.Group> ours, Random rnd) {
        int[] a = of(b.ill, HIV.name());
        for (int n = binomial(a[0], 1 / HIV.days(), rnd); n > 0; n--) { a[0]--; back(b, pop, ours, 1, rnd); }
    }

    /** A worker with HIV leaves the house for his group, as one of its {@code as} (1 AIDS, 2 known). */
    private static void back(Production.Building b, Population pop, List<Population.Group> ours, int as, Random rnd) {
        Population.Group g = b.crew.isEmpty() ? null : groupOf(b.crew.get(rnd.nextInt(b.crew.size())), pop);
        if (g == null && !ours.isEmpty()) g = ours.get(0);
        if (g != null) of(g.ill, HIV.name())[as]++;
    }

    /** The workers who came since yesterday bring what they have from their groups, those who left take theirs back. */
    static void moves(Production.Building b, Population pop, Random rnd) {
        int crew = b.crewWas.size();
        for (String id : b.crewWas) {
            if (b.crew.contains(id)) continue;
            Population.Group g = groupOf(id, pop);
            if (g != null) for (Germ m : GERMS) {
                int[] h = of(b.ill, m.name()), a = of(g.ill, m.name());
                double r = rnd.nextDouble() * crew;
                for (int i = 0; i < 4; i++) { if (r < h[i]) { h[i]--; a[i == 2 ? 1 : i]++; break; } r -= h[i]; }
            }
            crew--;
        }
        for (String id : b.crew) {
            if (b.crewWas.contains(id)) continue;
            Population.Group g = groupOf(id, pop);
            if (g == null) continue;
            int adults = Math.max(1, adults(pop, g));
            for (Germ m : GERMS) {
                int[] h = of(b.ill, m.name()), a = of(g.ill, m.name());
                double r = rnd.nextDouble() * Math.max(adults, a[0] + a[1] + a[3]);
                if (r < a[0]) { a[0]--; h[0]++; }
                else if (m != HIV && r < a[0] + a[1]) { a[1]--; h[1]++; }
                else if (m != HIV && r < a[0] + a[1] + a[3]) { a[3]--; h[3]++; }
            }
        }
        b.crewWas = new ArrayList<>(b.crew);
    }

    /** The visits the groups want a day: an adult who feels well once a week at a taste of 1, twice at 2. */
    static double demand(List<Population.Group> ours, int[] adults) {
        double d = 0;
        for (int i = 0; i < adults.length; i++) d += Math.max(0, adults[i] - away(ours.get(i).ill)) * ours.get(i).leaning("brothel") / 7.0;
        return d;
    }

    private static void visits(Production.Building b, List<Population.Group> ours, int[] adults, double visits, boolean safe, double house, Random rnd) {
        int n = (int) Math.floor(visits) + (rnd.nextDouble() < visits - Math.floor(visits) ? 1 : 0), serving = serving(b);
        double[] w = new double[ours.size()];
        for (int v = 0; v < n && serving > 0; v++) {
            double all = 0;
            for (int i = 0; i < w.length; i++) all += w[i] = Math.max(0, adults[i] - away(ours.get(i).ill)) * ours.get(i).leaning("brothel");
            if (all <= 0) return;
            double r = rnd.nextDouble() * all;
            int k = 0;
            while (k < w.length - 1 && r >= w[k]) r -= w[k++];
            Population.Group g = ours.get(k);
            double well = Math.max(1, adults[k] - away(g.ill)), safer = safe ? 1 - CONDOM : 1;
            boolean sores = false;
            for (Germ m : GERMS) {
                int[] c = of(g.ill, m.name()), x = of(b.ill, m.name());
                double him = rnd.nextDouble() * well, her = rnd.nextDouble() * serving;   // the ill first, then the immune, the rest can catch it
                boolean hisIll = him < c[0], herIll = her < x[0] + x[1];
                double cut = safer * (m == HIV && sores ? SORES : 1);
                sores |= m.name().equals("Syphilis") && (hisIll || herIll);
                if (herIll && him >= c[0] + c[3] && rnd.nextDouble() < m.toClient() * cut * takes(g.resistance)) c[rnd.nextDouble() < m.feltClient() ? 1 : 0]++;
                else if (hisIll && her >= x[0] + x[1] + x[3] && rnd.nextDouble() < m.toWorker() * cut * takes(house)) x[rnd.nextDouble() < m.feltWorker() ? 1 : 0]++;
            }
        }
    }

    /** A check of a house's workers: an Infirmary IV finds and removes every case, a III's laboratory finds {@link #LAB} of the ill, a II what
     *  shows; cured they rest a week, uncured they stay off duty, with HIV they leave for their groups; how many it found. */
    static int check(Production.Building b, Population pop, List<Population.Group> ours, Base base, int doctor, long day, Random rnd) {
        int found = 0;
        if (doctor < 2) return 0;
        for (Germ m : GERMS) {
            int[] a = of(b.ill, m.name());
            int f0 = doctor >= 4 ? a[0] : doctor >= 3 ? binomial(a[0], LAB, rnd) : 0, f1 = doctor == 3 ? binomial(a[1], LAB, rnd) : a[1];
            a[0] -= f0;
            a[1] -= f1;
            if (m == HIV) for (int i = 0; i < f0 && doctor < 4; i++) back(b, pop, ours, 2, rnd);
            else for (int i = 0; i < f0 + f1; i++) if (cure(base, doctor)) rest(b, doctor, day); else a[2]++;
            found += f0 + f1;
        }
        return found;
    }

    /** The best working Infirmary's tier, 0 none. */
    static int infirmary(Production pr) {
        int t = 0;
        for (Production.Building b : pr.buildings) if (b.kind.equals("Infirmary") && b.condition > 0) t = Math.max(t, b.tier);
        return t;
    }

    private static int law(Population pop) { return Society.LAWS.get("disease").indexOf(Society.law(pop, "disease")); }

    /** The case cured: a dose of today's antibiotics from the store (one does it early, WHO [X]); an Infirmary IV needs none. */
    private static boolean cure(Base base, int doctor) { return doctor >= 4 || dose(base); }

    static boolean dose(Base base) { return base != null && base.count("Medicine", 3, 1) > 0 && base.takeUnits("Medicine", 3, 1, 1) > 0; }

    /** A cured worker's week off; none after an Infirmary IV. */
    private static void rest(Production.Building b, int doctor, long day) { if (doctor < 4) b.rest.add(day + (long) REST); }

    /** The day's condoms from the house's open box, a new one (a Medicine III) when it is empty. */
    private static boolean box(Production.Building b, Base base, double visits) {
        while (b.condomsLeft < visits) {
            if (!dose(base)) return false;
            b.condomsLeft += BOX;
        }
        b.condomsLeft -= visits;
        return true;
    }

    /** The counts never pass the crew there is (a worker who died took his along). */
    private static void fit(Production.Building b) {
        for (int[] a : b.ill.values()) for (int i : new int[]{3, 0, 1, 2}) while (a[i] > 0 && a[0] + a[1] + a[2] + a[3] > b.crew.size()) a[i]--;
        while (b.rest.size() > b.crew.size()) b.rest.remove(b.rest.size() - 1);
    }

    static int binomial(int n, double p, Random rnd) { int k = 0; for (int i = 0; i < n; i++) if (rnd.nextDouble() < p) k++; return k; }

    /** The GM's weekly line, null with nobody ill. */
    static String report(Production pr, List<Population.Group> ours) {
        StringJoiner s = new StringJoiner("; ");
        for (Production.Building b : pr.buildings) if (HOUSE.equals(b.kind) && sum(b.ill) > 0) s.add(b.name + " " + text(b.ill) + " of " + b.crew.size() + " workers");
        for (Population.Group g : ours) if (sum(g.ill) > 0) s.add(g.name + " " + text(g.ill));
        return s.length() == 0 ? null : "Venereal disease: " + s;
    }

    private static String text(Map<String, int[]> ill) {
        StringJoiner s = new StringJoiner(", ");
        for (Map.Entry<String, int[]> e : ill.entrySet()) {
            int n = e.getValue()[0] + e.getValue()[1] + e.getValue()[2];
            int held = e.getKey().equals(HIV.name()) ? e.getValue()[3] : 0;
            StringJoiner how = new StringJoiner(", ", " (", ")").setEmptyValue("");
            if (e.getValue()[0] > 0) how.add(e.getValue()[0] + " unknowing");
            if (held > 0) how.add(held + " held by the drugs");
            if (n + held > 0) s.add(n + held + " " + say(e.getKey()) + how);
        }
        return s.toString();
    }

    // ------------------------------------------------------------------ a character's evening there
    /** A character's evening at a house: what he may catch and what he may leave behind, for the GM alone (he learns it by the signs);
     *  {@code safe}: the house's condoms or his own. He catches it only from a worker who has it, by his own resistance. */
    static String visit(Production.Building b, Population pop, Character c, boolean safe, Random rnd) {
        StringJoiner s = new StringJoiner("; ");
        int serving = serving(b);
        boolean sores = false;
        for (Germ m : GERMS) {
            int[] x = of(b.ill, m.name());
            Diseases.Case k = Diseases.active(c, m.name());
            boolean her = serving > 0 && rnd.nextDouble() < (x[0] + x[1]) / (double) serving;
            double cut = (safe ? 1 - CONDOM : 1) * (m == HIV && sores ? SORES : 1);
            sores |= m.name().equals("Syphilis") && (her || catching(k));
            if (her && k == null) s.add("with an ill worker: " + Diseases.expose(c, m.name(), 100 * m.toClient() * cut / (1 - AVERAGE), false, false, rnd));
            else if (!her && serving > x[0] + x[1] + x[3] && catching(k) && rnd.nextDouble() < m.toWorker() * cut * takes(resistance(b, pop))) { x[rnd.nextDouble() < m.feltWorker() ? 1 : 0]++; s.add("a worker catches " + m.name()); }
        }
        return s.length() == 0 ? "nothing passed" : s.toString();
    }

    /** A character's check at the infirmary (the 187th): an Infirmary IV finds every case and removes it, whatever its stage or strain; a III's
     *  laboratory finds {@link #LAB} of them and cures each with a Medicine III (it types the strain first), HIV it can only hold; "! …" below a III. */
    static String checkUp(Character c, Base base, int doctor, Random rnd) {
        if (doctor < 3) return "! it takes a laboratory: an Infirmary III or IV";
        StringJoiner s = new StringJoiner("; ");
        for (Germ m : GERMS) {
            Diseases.Case k = Diseases.active(c, m.name());
            if (k == null || doctor == 3 && rnd.nextDouble() >= LAB) continue;
            if (m == HIV && doctor == 3) {
                k.known = true;
                if (k.incubation <= 0) Diseases.setEffect(c, Diseases.ALL.get(m.name()), Math.max(0, k.stage));
                s.add("HIV: found; no medicine removes it, an Infirmary IV does. " + (k.heldUntil > c.now() ? "The drugs hold it"
                        : dose(base) ? Diseases.hold(c) + ", the next boxes from your pack or the Infirmary" : "The store has no Medicine III to hold it (a box of antiretrovirals a month)"));
                continue;
            }
            if (!cure(base, doctor)) { s.add(m.name() + ": found, but the store has no Medicine III to cure it"); continue; }
            c.diseases.remove(k);
            c.effects.removeIf(e -> e.slot().equals("disease:" + m.name()));
            s.add(m.name() + (doctor >= 4 ? ": found and removed" : ": found and cured (a Medicine III)"));
        }
        return s.length() == 0 ? "nothing found" : s.toString();
    }

    /** Fresh blood from one body into another carries what the donor has (the 188th): the GM's line, null when it is clean. */
    static String blood(Character donor, Character c, Random rnd) {
        StringJoiner s = new StringJoiner("; ");
        for (Germ m : GERMS)
            if (m != GERMS.get(0) && catching(Diseases.active(donor, m.name())) && Diseases.active(c, m.name()) == null)
                s.add(Diseases.expose(c, m.name(), 100 * BLOOD / (1 - AVERAGE), false, false, rnd));
        return s.length() == 0 ? null : s.toString();
    }

    // ------------------------------------------------------------------ the towns (the 187th): someone to catch it from
    /** Adults ill before the war: gonorrhoea 0.3 %, syphilis 0.11 % (the WHO European Region, 2020: PMC10625005 [R]), HIV 0.05 % (Czechia: 5 629
     *  found by July 2025, the dead among them [R/inf]); of a house's workers 1 % (over 1 % in 22 of Europe's countries: ECDC [R]). */
    static final double[] PREWAR = {0.003, 0.0011, 0.0005};
    static final double HOUSE_HIV = 0.01;
    /** A town's houses: a quarter of at most so many people, so many of them its workers (fitted, 120 towns a share: after six years 20-35 % of
     *  the workers have gonorrhoea and 7-8 % syphilis, surveyed in Cambodia 24 and 14 [R/X]); the longest catching up, days. */
    static final int QUARTER = 2000, CATCH_UP = 6 * 365;
    static final double WORKERS = 0.013;
    /** Of a town's people on the roads, and a man's cases a day there: the region's millions always have it somewhere (a garrison's 11.89 a
     *  1 000 men in four weeks, Hansard 1883 [R], three in four of them gonorrhoea [mine], HIV too rare to count). For the towns alone: ours need an ill one. */
    static final double TRAVEL = 0.03, AWAY = 0.01189 / 28;
    private static final double[] AWAY_SHARE = {0.75, 0.25, 0};

    /** A town our people stopped at: the ill among its people and its house's workers, kept from visit to visit. */
    static final class Town {
        int people;
        long day;
        Map<String, int[]> ill = new LinkedHashMap<>(), house = new LinkedHashMap<>();
        transient Population pop;
        transient Population.Group g;
        transient Production.Building b;
        transient double workers = WORKERS;

        private void open(String law) {
            if (g == null) {
                pop = new Population();
                g = pop.groupOrNew("Townsfolk");
                g.heads = people;
                g.ill = ill;
                b = new Production.Building();
                b.kind = HOUSE;
                b.condition = 100;
                b.ill = house;
                for (int i = 1; i <= Math.max(1, Math.round(people * workers)); i++) b.crew.add("w" + i);
            }
            pop.laws.put("brothel", law);
        }
    }

    static Map<String, Town> towns = new LinkedHashMap<>();
    static Path file;
    /** People who join us from outside (the plugin's: {@link #join} by where they come from). */
    static ObjIntConsumer<Population.Group> arrivals = (g, n) -> { };
    /** So many of a group died of it (the plugin's: they leave the count, mourned). */
    static ObjIntConsumer<Population.Group> deaths = (g, n) -> { };

    static final class Towns { Map<String, Town> towns = new LinkedHashMap<>(); }

    static void load(Path folder) {
        file = folder.resolve("venereal.json");
        towns = new LinkedHashMap<>();
        if (!Files.isRegularFile(file)) return;
        try { Towns t = new Gson().fromJson(Store.readText(file), Towns.class); if (t != null && t.towns != null) towns = t.towns; } catch (Exception e) { /* a broken file: the towns drawn anew */ }
    }

    static void save() {
        if (file == null) return;
        Towns t = new Towns();
        t.towns = towns;
        Store.save(file, new Gson().toJsonTree(t).getAsJsonObject());
    }

    /** A town's law on brothels: its power's, a theocracy's a ban unless it says otherwise [mine]; free with no power by it. */
    static String townLaw(Diplomacy.FactionSystem sy) {
        return sy == null ? "free" : sy.laws.getOrDefault("brothel", sy.government.equals("theocracy") ? "banned" : "free");
    }

    /** A town of {@code towns} as it is on this day: the first time from the war's day D ({@code sinceD} days ago) with Europe's share of ill people, later from
     *  our last stop, a day at a time by the same visits; {@code law}: its power's on brothels. */
    static Town town(Map<String, Town> towns, String name, double people, String law, long day, long sinceD, Random rnd) {
        Town t = towns.get(name);
        if (t == null) {
            t = new Town();
            t.people = (int) Math.max(1, Math.min(QUARTER, people));
            t.day = day - Math.max(0, sinceD);
            t.open(law);
            join(t.g, t.people, PREWAR, rnd);
            of(t.house, HIV.name())[0] = binomial(t.b.crew.size(), HOUSE_HIV, rnd);
            towns.put(name, t);
        }
        t.open(law);
        t.day = Math.max(t.day, day - CATCH_UP);
        int[] adults = {adults(t.pop, t.g)};
        boolean licensed = law.equals("licensed");
        for (; t.day < day; t.day++) {
            if (!law.equals("banned")) visits(t.b, List.of(t.g), adults, Math.min(VISITS * serving(t.b), demand(List.of(t.g), adults)), licensed || t.day % 2 == 0, AVERAGE, rnd);
            hiv(t.ill, null, 0, false, t.day, rnd);
            sicken(t.b, t.pop, List.of(t.g), rnd);
            for (int j = 0; j < 2; j++) {
                Germ m = GERMS.get(j);
                int back = binomial((int) Math.round(TRAVEL * adults[0]), AWAY * AWAY_SHARE[j], rnd);
                for (int i = 0; i < back; i++) of(t.ill, m.name())[rnd.nextDouble() < m.feltClient() ? 1 : 0]++;
                course(of(t.ill, m.name()), m, rnd);
                course(of(t.house, m.name()), m, rnd);
            }
            if (licensed && t.day % 7 == 0) check(t.b, t.pop, List.of(t.g), null, 3, t.day, rnd);
        }
        return t;
    }

    /** Our people's evening in a town: each goes to its house at his taste (once a week at 1) as far as its workers have the time for him among
     *  the townsfolk, to a worker who is ill or not. What they catch goes into {@code carried} until they are home; the GM's lines. */
    static List<String> evening(String name, Town t, Population pop, Map<Population.Group, Integer> there, Map<String, Map<String, int[]>> carried, Random rnd) {
        List<String> out = new ArrayList<>();
        if (t.pop.laws.getOrDefault("brothel", "free").equals("banned")) return out;
        double room = Math.min(1, VISITS * serving(t.b) / Math.max(1e-9, demand(List.of(t.g), new int[]{adults(t.pop, t.g)})));
        for (Map.Entry<Population.Group, Integer> e : there.entrySet()) {
            Population.Group g = e.getKey();
            int n = binomial(e.getValue(), Math.min(1, room * g.leaning("brothel") / 7.0), rnd);
            if (n == 0) continue;
            Map<String, int[]> was = new LinkedHashMap<>();
            for (Germ m : GERMS) was.put(m.name(), of(g.ill, m.name()).clone());
            visits(t.b, List.of(g), new int[]{Math.max(1, adults(pop, g))}, n, false, AVERAGE, rnd);
            for (Germ m : GERMS) {
                int[] a = of(g.ill, m.name()), w = was.get(m.name()), c = of(carried.computeIfAbsent(g.name, k -> new LinkedHashMap<>()), m.name());
                int got = a[0] + a[1] - w[0] - w[1];
                for (int i = 0; i < 2; i++) { c[i] += a[i] - w[i]; a[i] = w[i]; }
                if (got > 0) out.add(name + ": " + got + " of the " + g.name + " caught " + say(m.name()) + " from a worker of its house");
            }
        }
        return out;
    }

    /** Those who were out are home, what they caught with them. */
    static void home(Population pop, Map<String, Map<String, int[]>> carried) {
        carried.forEach((name, ill) -> {
            Population.Group g = pop.group(name);
            if (g != null) ill.forEach((germ, c) -> { int[] a = of(g.ill, germ); a[0] += c[0]; a[1] += c[1]; });
        });
        carried.clear();
    }

    /** So many people join a group from a place where this share of the adults is ill: how many of them are, by the germs' order. */
    static int[] join(Population.Group g, int n, double[] share, Random rnd) {
        int[] got = new int[GERMS.size()];
        for (int k = 0; k < got.length; k++) {
            Germ m = GERMS.get(k);
            got[k] = binomial((int) Math.round(n * (1 - Shifts.CHILDREN)), share[k], rnd);
            for (int i = 0; i < got[k]; i++) of(g.ill, m.name())[rnd.nextDouble() < (m == HIV ? AIDS / (AIDS + HIV.days()) : m.feltClient()) ? 1 : 0]++;
        }
        return got;
    }

    /** A town's share of ill adults, by the germs' order. */
    static double[] share(Town t) {
        double[] s = new double[GERMS.size()];
        for (int k = 0; k < s.length; k++) { int[] a = of(t.ill, GERMS.get(k).name()); s[k] = Math.min(1, (a[0] + a[1] + a[2]) / (double) Math.max(1, adults(t.pop, t.g))); }
        return s;
    }

    /** Can this case be caught from: gonorrhoea all its time, syphilis until it goes latent (its third stage), HIV but for a day its drugs hold it. */
    static boolean catching(Diseases.Case k) { return k != null && k.incubation <= 0 && !(k.name.equals("Syphilis") && k.stage >= 2) && !k.held; }
}
