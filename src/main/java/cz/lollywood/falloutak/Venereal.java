package cz.lollywood.falloutak;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.StringJoiner;

/**
 * THE 186th (Marek 12-22, question 222: *"lets add them. Good idea. With rules+laws for prevention."*; Lore `04b` §7): the brothel's
 * diseases among the base's groups, a day at a time. Pure Java: the tests run it.
 * <ul>
 *   <li><b>the germs</b>: gonorrhoea a contact 0.4 worker to client, 0.2 back, ~105 days untreated, felt by 9 men in 10 and 4 women in 10
 *   (Hui et al. 2013 [R]); syphilis 0.365 (0.09-0.64), catching for 154 days, then ~5 years no new one takes [X]; its felt shares [mine];</li>
 *   <li><b>a day</b>: 2 clients a worker, drawn from the groups' adults by their taste for the house; who feels ill stays away; those out on
 *   the roads bring it home (a garrison's 11.89 cases a 1 000 men in four weeks, Hansard 1883 [R]);</li>
 *   <li><b>the house's rules</b> ({@link Production.Building#condoms}, {@link Production.Building#checks}): no condom, no service (a contact's
 *   chance × 0.2, fitted to Thailand's and Cambodia's programmes [inf]; a box of 100 is a Medicine III); a check every week (Nevada's law
 *   [R]): the laboratory of an Infirmary III finds 95 %, an Infirmary II only what shows (why the 19th century's inspections did so
 *   little), and who is found is off duty;</li>
 *   <li><b>the faction's laws</b>: "brothel" free, licensed (both rules always) or banned; "disease" voluntary, a duty to be treated, a duty
 *   and tracing (the Czechoslovak act of 1922, §§ 2, 5, 7 and 14 [R]);</li>
 *   <li><b>the cure</b>: a dose of Medicine III a case at a working Infirmary; the ill cost their group mood and work.</li>
 * </ul>
 */
final class Venereal {
    private Venereal() {}

    /** A contact's chance worker → client and back, the days it is carried untreated, the shares of clients and of workers who feel it, the days
     *  one it ran its course in cannot catch it again (a cured one can). */
    record Germ(String name, double toClient, double toWorker, double days, double feltClient, double feltWorker, double immune) { }

    static final List<Germ> GERMS = List.of(new Germ("Gonorrhoea", 0.4, 0.2, 105, 0.9, 0.4, 0), new Germ("Syphilis", 0.365, 0.365, 154, 0.6, 0.3, 5 * 365));
    /** Clients a worker a day; a condom's cut of the chance; condoms a box; a man's cases a day on the roads; a found worker's days off. */
    static final double VISITS = 2, CONDOM = 0.8, BOX = 100, AWAY = 0.01189 / 28, REST = 7;
    /** The chance a day that one who feels it goes to the doctor: on his own, by the duty [mine]; what a laboratory finds [mine]. */
    static final double SEEK = 1.0 / 7, DUTY = 1.0 / 3, LAB = 0.95;
    /** The ill: their share's work lost (20.7 days a case of ~105: the US Army 1917-18 [X/inf]) and the mood's line for a group all ill. */
    static final double LOST = 0.2, MOOD = -5;
    static final String HOUSE = "Brothel";

    // ------------------------------------------------------------------ the counts of a group or a house: {unknowing, felt, off duty (a house's), immune}
    static int[] of(Map<String, int[]> ill, String germ) { return ill.computeIfAbsent(germ, k -> new int[4]); }

    /** Its ill, the unknowing with them. */
    static int sum(Map<String, int[]> ill) { int n = 0; for (int[] a : ill.values()) n += a[0] + a[1] + a[2]; return n; }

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
    /** {@code away}: a group's heads out of the base today; what the GM hears. */
    static List<String> day(Production pr, Population pop, List<Population.Group> ours, Base base, Map<String, Integer> away, long day, Random rnd) {
        List<String> out = new ArrayList<>();
        int doctor = infirmary(pr);
        boolean traced = false;
        int[] adults = new int[ours.size()];
        for (int i = 0; i < adults.length; i++) adults[i] = adults(pop, ours.get(i));
        for (Production.Building b : pr.buildings) {
            if (!HOUSE.equals(b.kind)) continue;
            b.rest.removeIf(d -> d <= day);
            fit(b);
            b.shut = Society.law(pop, "brothel").equals("banned") || b.condition <= 0;
            double visits = b.shut ? 0 : Math.min(VISITS * serving(b), demand(ours, adults));
            boolean safe = condoms(b, pop);
            if (safe && visits > 0 && !box(b, base, visits)) {
                b.shut = true;
                visits = 0;
                out.add(b.name + ": no condoms in the store (a box is a Medicine III), shut by its own rule");
            }
            visits(b, ours, adults, visits, safe, rnd);
        }
        for (int k = 0; k < adults.length; k++) {
            Population.Group g = ours.get(k);
            int gone = away.getOrDefault(g.name, 0);
            for (Germ m : GERMS) {
                int[] a = of(g.ill, m.name());
                int caught = binomial(gone * g.leaning("brothel"), AWAY * (m == GERMS.get(0) ? 0.75 : 0.25), rnd);   // three cases in four the first [mine]
                for (int i = 0; i < caught && a[0] + a[1] + a[3] < adults[k]; i++) a[rnd.nextDouble() < m.feltClient() ? 1 : 0]++;
                course(a, m, rnd);
                int seek = doctor > 0 ? binomial(a[1], law(pop) > 0 ? DUTY : SEEK, rnd) : 0;
                for (int i = 0; i < seek && cure(base); i++) { a[1]--; traced |= law(pop) == 2; }
            }
        }
        for (Production.Building b : pr.buildings) {
            if (!HOUSE.equals(b.kind)) continue;
            for (Germ m : GERMS) {
                int[] a = of(b.ill, m.name());
                course(a, m, rnd);
                int seek = doctor > 0 ? binomial(a[1], law(pop) > 0 ? DUTY : SEEK, rnd) : 0;
                for (int i = 0; i < seek && cure(base); i++) { a[1]--; b.rest.add(day + (long) REST); traced |= law(pop) == 2; }
                while (a[2] > 0 && doctor > 0 && cure(base)) { a[2]--; b.rest.add(day + (long) REST); }
            }
            if ((checks(b, pop) && Math.floorMod(day, 7L) == 0) || traced) {
                int found = check(b, base, doctor, day, rnd);
                if (found > 0) out.add(b.name + ": the doctor found " + found + " of its workers ill; off duty");
                else if (doctor < 2 && checks(b, pop)) out.add(b.name + ": its weekly check needs an Infirmary II (what shows) or III (the laboratory)");
            }
        }
        for (Population.Group g : ours) {
            g.illShare = Math.min(1, felt(g.ill) / (double) Math.max(1, pop.members(g.name)));
            Society.live(g.moodLines, "ill", "venereal disease (" + felt(g.ill) + " ill)", Math.round(MOOD * g.illShare * 10) / 10.0);
        }
        if (Math.floorMod(day, 7L) == 0) { String r = report(pr, ours); if (r != null) out.add(r); }
        return out;
    }

    /** The visits the groups want a day: an adult who feels well once a week at a taste of 1, twice at 2. */
    static double demand(List<Population.Group> ours, int[] adults) {
        double d = 0;
        for (int i = 0; i < adults.length; i++) d += Math.max(0, adults[i] - felt(ours.get(i).ill)) * ours.get(i).leaning("brothel") / 7.0;
        return d;
    }

    private static void visits(Production.Building b, List<Population.Group> ours, int[] adults, double visits, boolean safe, Random rnd) {
        int n = (int) Math.floor(visits) + (rnd.nextDouble() < visits - Math.floor(visits) ? 1 : 0), serving = serving(b);
        double[] w = new double[ours.size()];
        for (int v = 0; v < n && serving > 0; v++) {
            double all = 0;
            for (int i = 0; i < w.length; i++) all += w[i] = Math.max(0, adults[i] - felt(ours.get(i).ill)) * ours.get(i).leaning("brothel");
            if (all <= 0) return;
            double r = rnd.nextDouble() * all;
            int k = 0;
            while (k < w.length - 1 && r >= w[k]) r -= w[k++];
            Population.Group g = ours.get(k);
            double well = Math.max(1, adults[k] - felt(g.ill)), cut = safe ? 1 - CONDOM : 1;
            for (Germ m : GERMS) {
                int[] c = of(g.ill, m.name()), x = of(b.ill, m.name());
                double him = rnd.nextDouble() * well, her = rnd.nextDouble() * serving;   // the ill first, then the immune, the rest can catch it
                boolean hisIll = him < c[0], herIll = her < x[0] + x[1];
                if (herIll && him >= c[0] + c[3] && rnd.nextDouble() < m.toClient() * cut) c[rnd.nextDouble() < m.feltClient() ? 1 : 0]++;
                else if (hisIll && her >= x[0] + x[1] + x[3] && rnd.nextDouble() < m.toWorker() * cut) x[rnd.nextDouble() < m.feltWorker() ? 1 : 0]++;
            }
        }
    }

    /** A check of a house's workers: an Infirmary III's laboratory finds {@link #LAB} of the ill, a II what shows; cured they rest a week,
     *  uncured they stay off duty; how many it found. */
    static int check(Production.Building b, Base base, int doctor, long day, Random rnd) {
        int found = 0;
        if (doctor < 2) return 0;
        for (Germ m : GERMS) {
            int[] a = of(b.ill, m.name());
            int f0 = doctor >= 3 ? binomial(a[0], LAB, rnd) : 0, f1 = doctor >= 3 ? binomial(a[1], LAB, rnd) : a[1];
            a[0] -= f0;
            a[1] -= f1;
            for (int i = 0; i < f0 + f1; i++) if (cure(base)) b.rest.add(day + (long) REST); else a[2]++;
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

    /** A dose of today's antibiotics from the store: the case is cured (one dose does it early, WHO [X]). */
    private static boolean cure(Base base) { return base != null && base.count("Medicine", 3, 1) > 0 && base.takeUnits("Medicine", 3, 1, 1) > 0; }

    /** The day's condoms from the house's open box, a new one (a Medicine III) when it is empty. */
    private static boolean box(Production.Building b, Base base, double visits) {
        while (b.condomsLeft < visits) {
            if (!cure(base)) return false;
            b.condomsLeft += BOX;
        }
        b.condomsLeft -= visits;
        return true;
    }

    /** The counts never pass the crew there is (workers moved to other work take theirs along). */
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
            if (n > 0) s.add(n + " " + e.getKey().toLowerCase(java.util.Locale.ROOT) + (e.getValue()[0] > 0 ? " (" + e.getValue()[0] + " unknowing)" : ""));
        }
        return s.toString();
    }

    // ------------------------------------------------------------------ a character's evening there
    /** A character's evening at a house: what he may catch and what he may leave behind, for the GM alone (he learns it by the signs);
     *  {@code safe}: the house's condoms or his own. */
    static String visit(Production.Building b, Character c, boolean safe, Random rnd) {
        StringJoiner s = new StringJoiner("; ");
        int serving = serving(b);
        double cut = safe ? 1 - CONDOM : 1;
        for (Germ m : GERMS) {
            int[] x = of(b.ill, m.name());
            Diseases.Case k = Diseases.active(c, m.name());
            boolean her = serving > 0 && rnd.nextDouble() < (x[0] + x[1]) / (double) serving;
            if (her && k == null) s.add(Diseases.expose(c, m.name(), 100 * m.toClient() * cut, false, false, rnd));
            else if (!her && serving > x[0] + x[1] + x[3] && catching(k) && rnd.nextDouble() < m.toWorker() * cut) { x[rnd.nextDouble() < m.feltWorker() ? 1 : 0]++; s.add("a worker catches " + m.name()); }
        }
        return s.length() == 0 ? "nothing passed" : s.toString();
    }

    /** Can this case be caught from: gonorrhoea all its time, syphilis until it goes latent (its third stage). */
    static boolean catching(Diseases.Case k) { return k != null && k.incubation <= 0 && !(k.name.equals("Syphilis") && k.stage >= 2); }
}
