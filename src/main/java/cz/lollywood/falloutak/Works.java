package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

import java.util.*;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import static cz.lollywood.falloutak.Menus.*;

/**
 * The production pages (part 7, `07-PRODUCTION.md`): the base's buildings, their jobs and crews, for every player (Marek 11-20: *"In
 * base, players are kings and own everything."*); the assembly of what is taken out (round 4); building, removing and unlocking recipes
 * for the GM.
 */
final class Works {
    private Works() {}

    static Production pr() { return pl.production; }

    static boolean gm(Player p) { return p.hasPermission("falloutak.gm"); }

    static String recipeTip(Production.Recipe r) { return recipeTip(r, null); }

    /** The same for a building: what its soil and the bees make of a crop. */
    static String recipeTip(Production.Recipe r, Production.Building at) {
        StringBuilder sb = new StringBuilder();
        sb.append(r.repairs.isEmpty() ? "makes " + Production.makesText(r) : "mends worn " + r.repairs + " " + Rules.roman(r.tier))
                .append(" from ").append(Production.inputsText(r)).append(" · ").append(r.building)
                .append(" ").append(Rules.roman(r.tier)).append("+ · ").append(r.skill).append(" ").append(r.min).append(" · ")
                .append(Txt.f(r.hours)).append(" h of work at the minimum")
                .append(r.repairs.isEmpty() && r.builds == null && r.tier < 4 ? " (a Tier " + Rules.roman(r.tier + 1) + " building's tools: "
                        + Txt.f(r.hours * Production.toolFactor(Production.TOOL_STEPS.get(Production.sector(r.makes.isEmpty() ? null
                        : r.makes.get(0).type)), r.tier, r.tier + 1)) + " h)" : "");
        if (r.days > 0) sb.append(" · at least ").append(Txt.f(r.days)).append(r.days == 1 ? " day" : " days");
        if (!r.sow.isEmpty()) sb.append(" · all of it a plot of 100 m2 · outdoors sown in ").append(Fields.seasons(r.sow));   // the 198th
        if (at != null && "Field".equals(at.kind) && !r.crop.isEmpty() && pr().grown(at, r, "", pl.base) != 1)
            sb.append(" · HERE ").append(Math.round(100 * pr().grown(at, r, "", pl.base))).append(" % (the soil, the bees)");   // TODO 96
        if (!r.note.isEmpty()) sb.append(" · ").append(r.note);
        if (!r.atStart()) sb.append(" · RESEARCHED: ").append(r.research).append(" (").append(r.better).append(")");
        sb.append(" · * = sets the rarity, tool = wears, extra = x1.5 faster");
        return sb.toString();
    }

    /** Whom this player may put to work (the 194th: in the shelter only themselves until one of them leads). */
    static Production.Workforce hands(Player p) { return ShelterPeople.hands(pl, p); }

    // ------------------------------------------------------------------ the page
    static void main(Player p) {
        Production pr = pr();
        List<Component> lines = new ArrayList<>();
        lines.add(line(pr.supply() + (pr.harvestText().isEmpty() ? "" : " · " + pr.harvestText())
                + (!"clean".equals(pr.ground) ? " · the fields on " + pr.ground + " ground" : ""), NamedTextColor.WHITE));
        lines.add(line("A job runs when the GM passes time for everyone: its crew works, the store gives the inputs and takes what is made.", NamedTextColor.GRAY));
        boolean obeyed = ShelterPeople.obeyed(pl, p);
        if (!obeyed) lines.add(line("The people take no orders from you yet: only you yourselves can work (Actions, Work in the base).", NamedTextColor.RED));
        if (pr.aside != null) for (Production.Aside a : pr.aside)   // 40th: tanning, seasoning, fermenting wait outside their room
            lines.add(line("Set aside: " + a.n + " " + a.type + " " + Rules.roman(a.tier) + " R" + a.rarity + " (" + a.from + "), ready in "
                    + Txt.f(Math.max(0, Math.ceil((a.ready - pr.clock) / 24.0))) + " days", NamedTextColor.AQUA));
        List<Ui.Btn> b = new ArrayList<>();
        if (!Fields.parts(pr).isEmpty()) b.add(btn("The fields (" + Fields.plotsText(Fields.total(pr)) + ")", "one land: the year's plan, its hands, what grows where and what grew there last", Works::fields));
        List<Production.Building> vs = Vehicles.all(pr);
        if (!vs.isEmpty() || Travel.map != null && !pr.prologue) b.add(btn("Vehicles (" + vs.size() + ")", "carts, cars and ploughs: where each is, its state, its tank", Vehicles::page));
        for (Production.Building x : pr.buildings) if (!Fields.is(x) && !Vehicles.is(x))   // the 198th: the fields have one page, TODO 82 the vehicles
            b.add(btn(x.name + (x.job == null ? "" : " · " + Production.recipe(x.job.recipe).name) + (x.job != null && !x.job.waiting.isEmpty() ? " · waits" : ""),
                    x.label() + ": " + pr.status(x), y -> building(y, x.id)));
        if (pr.buildings.isEmpty()) lines.add(line("No buildings yet" + (Raids.st.home != null ? ": the first go up by hand (Work anywhere in the base)." : gm(p) ? ": add the shelter's twelve rooms below." : ": the GM adds the shelter's rooms."), NamedTextColor.RED));
        b.add(btn("Assemble items to take out", "weapons, armour, rounds, grenades and traps out of the store's parts: instant (round 4)", Works::assemble));
        b.add(btn("The base's space (" + Txt.f(pr.freeFloor()) + " m2 of rooms free)", "the rooms and the ground a building can go into; the digging cuts new rooms", Works::spaces));
        if (!pr.prologue) b.add(btn("Defence", "the walls, the towers, the guards, the traps; who would come and why", x -> Raids.menu(pl, x)));   // TODO 280
        b.add(btn("Work anywhere in the base", "building projects and hand work that need no room", x -> site(x, "Base")));
        if (ShelterPeople.open(pl, p, "outside")) b.add(btn("Gathering outside", "wood, stone, water, herbs, hunting (0 XP until the local map, part 9)", x -> site(x, "Outside")));
        b.add(btn("All known recipes", pr.known.size() + " known beyond the start", Works::recipes));
        b.add(btn("Research", "the research cards (part 8): theory and experiments in a laboratory, the prototype and its test", Labs::main));
        BaseAi.button(pl, b);   // TODO 295
        if (obeyed) b.add(btn("Washing water", washing(pr), Works::washForm));
        b.add(btn("The gene bank (" + pl.base.banked().size() + ")", "the genes a course can be loaded with (TODO 99)", Works::bank));
        if (!pr.library.isEmpty()) b.add(btn("The base's books (" + pr.library.size() + ")", "XP books: each title read once a person, a group's members into its pool", Hauls::library));
        if (gm(p)) b.add(btn("GM: buildings and recipes", "add the shelter, build or remove a building, unlock a recipe, the harvest", Works::gmPage));
        if (gm(p)) b.add(btn("GM: the base's AI", "its version (295)", x -> BaseAi.gm(pl, x)));
        menu(p, "Production", lines, b, Menus::actions);
    }

    /** What the people wash with now (round 9: the players' choice). */
    static String washing(Production pr) {
        StringBuilder s = new StringBuilder("2 l a person a day: ");
        s.append(pr.washTier2 ? "the scrubbers' condensate and Tier II (as filtered water) first, " : "").append(pr.washTier1 ? "then Tier I, " : "")
                .append("the clean water (the filtration's, Tier III)").append(pr.washTier4 ? ", Tier IV last" : "")
                .append("; the wounded the clean water first, then Tier II as boiled water");
        String h = Production.hygiene(pr.unwashed);
        return s + (pr.washSoap ? " · with soap (a bar a person every " + Math.round(Diseases.SOAP_DAYS) + " days" + (pr.soapToday ? "" : ", none today") + ")" : "")
                + (h.isEmpty() ? "" : " · the base: " + h);
    }

    /** Any player picks the washing water (round 9, Marek 11-21: *"players can choose"*). */
    static void washForm(Player p) {
        Production pr = pr();
        Menus.ask(p, "Washing water", washing(pr) + ". Tier I puts its rads on the skin; water with germs is fine on whole skin, "
                        + "not on a wound; the clean water is always used.",
                List.of(Ui.In.bool("t2", Component.text("Tier II and the scrubbers' condensate")).initial(pr.washTier2).build(),
                        Ui.In.bool("t1", Component.text("Tier I (dirty or irradiated)")).initial(pr.washTier1).build(),
                        Ui.In.bool("t4", Component.text("Tier IV (mineral water, tea)")).initial(pr.washTier4).build(),
                        Ui.In.bool("soap", Component.text("With soap (a bar a person every 14 days; ×0.7 on catching from the sick)")).initial(pr.washSoap).build()),
                Menus.form("Set", "the people wash with this", (v, x) -> {
                    pr.washTier2 = Boolean.TRUE.equals(v.getBoolean("t2"));
                    pr.washTier1 = Boolean.TRUE.equals(v.getBoolean("t1"));
                    pr.washTier4 = Boolean.TRUE.equals(v.getBoolean("t4"));
                    pr.washSoap = Boolean.TRUE.equals(v.getBoolean("soap"));
                    pr.save();
                    main(x);
                }), Works::main);
    }

    /** THE 188th (TODO 207): the base's spaces, what stands in each and what is free. */
    static void spaces(Player p) {
        Production pr = pr();
        List<Component> lines = new ArrayList<>();
        lines.add(line("Every building takes floor in the space it stands in; the digging (Work anywhere in the base → Dig a room) cuts "
                + Txt.f(Production.DIG.m2) + " m2 of new room out of the rock a run.", NamedTextColor.GRAY));
        lines.add(line("The rooms: " + Txt.f(pr.freeFloor()) + " m2 free of " + Txt.f(pr.spaces.stream().filter(s -> !s.outdoors && !Quests.hidden(pr, s)).mapToDouble(s -> s.floor).sum())
                + " m2." + (pr.prologue ? " No open ground while the shelter's door is shut." : ""), NamedTextColor.WHITE));
        List<Ui.Btn> open = new ArrayList<>();
        for (Production.Space s : pr.spaces) if (s.sealed && !Quests.hidden(pr, s)) open.add(btn("Break open: " + s.name, "its wall comes down: " + Txt.f(s.floor) + " m2 more", x -> {
            String m = pr().unseal(pr().space(s.id));
            pr().save();
            say(x, m);
            Menus.tellGm(m);
            spaces(x);
        }));
        if (pr.spaces.isEmpty()) lines.add(line("No spaces yet: the GM puts the shelter in place, or the base stands on open ground.", NamedTextColor.RED));
        for (Production.Space s : pr.spaces) {
            if (Quests.hidden(pr, s)) continue;
            StringJoiner in = new StringJoiner(", ");
            if (!s.use.isEmpty()) in.add(s.use);
            for (Production.Building x : pr.buildings) if (s.id.equals(x.space)) in.add(x.name + " (" + Txt.f(Production.floorOf(x)) + " m2)");
            for (Production.Building x : pr.buildings) if (x.job != null && s.id.equals(x.job.space)) in.add(Production.recipe(x.job.recipe).name + " under way");
            lines.add(line(" · " + s.name + ": " + Production.floorText(s.floor) + (s.sealed ? ", WALLED UP" : !s.locked.isEmpty() ? ", LOCKED (the " + s.locked + " account)" : ", " + Production.floorText(pr.free(s)) + " free")
                    + (s.dug ? ", dug by us" : s.outdoors ? ", open ground" : "") + (in.length() == 0 ? "" : " — " + in), NamedTextColor.GRAY));
        }
        menu(p, "The base's space", lines, open, Works::main);
    }

    /** THE 188th: which space a build goes into, or which room the digging makes bigger (the 163rd: *"allow players to select the space"*). */
    static void spacePick(Player p, String buildingId, String siteKind, String recipeId) {
        Production pr = pr();
        Production.Recipe r = Production.RECIPES.get(recipeId);
        if (r == null) { main(p); return; }
        boolean dig = Production.DIG_ID.equals(r.id);
        List<String> keys = new ArrayList<>();
        if (dig) {
            keys.add("");
            for (Production.Space s : pr.spaces) if (!s.outdoors && !s.sealed && s.locked.isEmpty()) keys.add(s.id);
        } else {
            // a raise stays where its building stands: the start says what its room lacks
            if (Production.raises(r)) { jobForm(p, buildingId, siteKind, recipeId, "", ""); return; }
            if (pr.spaces.isEmpty() && !pr.prologue) pr.ground();
            for (Production.Space s : pr.spacesFor(r.builds.kind, r.builds.tier, 0)) { if (s.outdoors && Yard.shows(p, r.builds.kind, r.builds.tier)) keys.add(s.id + Yard.look(p)); keys.add(s.id); }
        }
        String text = dig ? "A run cuts " + Txt.f(Production.DIG.m2) + " m2 more. Start a new room, or make one of ours bigger."
                : r.name + " takes " + Txt.f(Production.floorOf(r.builds.kind, r.builds.tier, Production.piece(r.builds.kind))) + " m2 of floor.";
        if (keys.isEmpty()) {
            Production.Kind kd = Production.KINDS.get(r.builds.kind);
            say(p, kd != null && kd.outdoors ? "! " + r.builds.kind + " needs open ground: nothing outdoors can be built while the shelter's door is shut"
                    : "! " + pr.spaceRefusal(r.builds.kind, r.builds.tier, null, 0) + " — dig one (Work anywhere in the base → Dig a room)");
            spaces(p);
            return;
        }
        pick(p, dig ? "Where to dig" : "Where to build: " + r.name, text, keys,
                k -> k.isEmpty() ? "A new room" : k.indexOf('@') >= 0 ? "Here on the map, from where I stand the way I look" : pr.space(k).name + " · " + Production.floorText(pr.free(pr.space(k))) + " free of " + Production.floorText(pr.space(k).floor),
                k -> k.isEmpty() ? "the digging starts a room of its own; you name it" : k.indexOf('@') >= 0 ? "when it is done the crew has put it up there" + (Yard.COLUMNS > 1 ? ", each run going on from the last" : "") : dig ? "the digging makes " + pr.space(k).name + " bigger" : "it stands in " + pr.space(k).name,
                (x, k) -> {
                    if (!k.isEmpty()) { jobForm(x, buildingId, siteKind, recipeId, k, ""); return; }
                    ask(x, "A new room", "The digging cuts it out of the rock, " + Txt.f(Production.DIG.m2) + " m2 a run.",
                            List.of(Ui.In.text("n", Component.text("Its name")).initial("A dug room").maxLength(32).build()),
                            form("Dig", "the job starts; the pick fills the crew", (v, y) -> jobForm(y, buildingId, siteKind, recipeId, "", v.getText("n"))),
                            y -> spacePick(y, buildingId, siteKind, recipeId));
                },
                x -> { if (buildingId != null) recipePick(x, buildingId); else site(x, siteKind); });
    }

    static void building(Player p, String id) {
        Production pr = pr();
        Production.Building x = pr.building(id);
        if (x == null) { main(p); return; }
        List<Component> lines = new ArrayList<>();
        Production.Kind k = x.kind();
        lines.add(line(x.label() + (k == null ? "" : " · " + k.makes), NamedTextColor.WHITE));
        lines.add(line(pr.status(x), NamedTextColor.GRAY));
        Production.Space sp = pr.space(x.space);   // THE 188th (TODO 207)
        if (sp != null) lines.add(line("It stands in " + sp.name + ", on " + Txt.f(Production.floorOf(x)) + " m2 of its " + Production.floorText(sp.floor)
                + " (" + Production.floorText(pr.free(sp)) + " free)", NamedTextColor.GRAY));
        if (k != null) lines.add(line("Power " + Math.round(k.power(x.tier)) + ", water " + Math.round(k.water(x.tier)) + " l " + (k.daily ? "every day" : "a working day")
                + Production.yields(k, x.tier) + " · " + x.slots() + (x.slots() == 1 ? " slot" : " slots"), NamedTextColor.GRAY));
        if (Vehicles.is(x)) lines.add(line(Vehicles.text(x), NamedTextColor.GOLD));   // TODO 82
        if (BaseAi.ROOM.equals(x.kind)) lines.add(line("Compute " + BaseAi.compute(pr) + ", " + BaseAi.used() + " of it held by " + ShelterAi.NAME + " (version " + BaseAi.st.version + ").", NamedTextColor.GOLD));   // TODO 295
        if (Vehicles.GARAGE.equals(x.kind)) lines.add(line(Vehicles.shopText(x.tier), NamedTextColor.GOLD));   // the 199th
        if (Fields.is(x)) {   // TODO 96, the 198th
            lines.add(line(Fields.line(pr, x), NamedTextColor.GOLD));
            lines.add(line(pr.soilText(x, pl.base), NamedTextColor.GRAY));
            String grows = Fields.growingText(pr, pl.base, x);
            if (!grows.isEmpty()) lines.add(line("Expected: " + grows + ".", NamedTextColor.GREEN));
            lines.add(line("All of it sown now would give: " + Fields.expectText(pr, pl.base, x) + ".", NamedTextColor.GRAY));
            if (!x.turn.isEmpty()) lines.add(line("Its own rotation: " + rotationText(x) + "; next: " + Fields.turnText(x) + ". The year's plan leaves it alone.", NamedTextColor.GRAY));
        }
        if (k != null && k.keepsFood(x.tier) && pl.base != null)   // the 142nd: the rooms' food today
            lines.add(line("The store's food: " + Spoil.where(pr, pl.base) + " (the coldest room first, the best food first)", NamedTextColor.GRAY));
        boolean house = Venereal.HOUSE.equals(x.kind);
        if (house) lines.add(line("The house's rules: condoms " + (Venereal.condoms(x, pl.roster.pop) ? "always (a box of 100 a Medicine III)" : "not asked for") + ", a check every week "
                + (Venereal.checks(x, pl.roster.pop) ? "yes" : "no") + " · the law: " + Society.law(pl.roster.pop, "brothel") + (x.shut ? " · SHUT" : "") + " · off duty " + Venereal.off(x), NamedTextColor.GRAY));
        Production.Workforce wf = pl.workforce();
        for (String w : x.crew) {
            Production.Worker wk = pr.worker(w, wf);
            Production.Recipe r = x.job == null ? null : Production.recipe(x.job.recipe);
            lines.add(line(" · " + (wk == null ? w : wk.label() + (r == null ? "" : ", " + r.skill + " " + Math.round(wk.skill(r.skill)))), NamedTextColor.GRAY));
        }
        if (x.job != null && !x.job.lead.isEmpty()) {   // part 8 round 4: the prototype's lead researcher (no slot)
            Production.Worker wk = pr.worker(x.job.lead, wf);
            Research.Card c = Research.cardOf(Production.recipe(x.job.recipe));
            lines.add(line(" · led by " + (wk == null ? x.job.lead : wk.label()) + (wk == null || c == null ? "" : ", " + c.science + " " + Math.round(wk.skill(c.science))) + " (the researcher)", NamedTextColor.GRAY));
        }
        List<Ui.Btn> b = new ArrayList<>();
        boolean ours = ShelterPeople.obeyed(pl, p) || x.crew.stream().allMatch(w -> w.startsWith("pc:"));   // the 194th: the people's own work is not theirs to stop
        if (x.job == null) {
            b.add(btn("Start a job", "the recipes this building can run, the best first", y -> recipePick(y, x.id)));
            if (Production.fits(x, Production.repairRecipe("Hard armour parts", 1)))
                b.add(btn("Repair worn parts", "a row of worn parts in the store: the repair kit's points by the crew's skill (round 5)", y -> repairPick(y, x.id)));
        } else if (ours) b.add(btn("Stop the job", "the run's inputs go back to the store; the crew is free again", y -> { say(y, pr.stop(x, pl.workforce(), pl.base)); pr.save(); main(y); }));
        if (Fields.is(x)) b.add(btn("Its own rotation", "up to " + Fields.TURNS + " years of crops in your own order, sown by itself every spring; the plan leaves this part alone", y -> rotation(y, x.id)));
        Reworks.buttons(p, x, b);   // the 200th
        Lines.page(pl, p, x, lines, b, y -> building(y, x.id));   // TODO 52
        b.add(btn("Pick the crew again", "the best free workers fill the free slots (the automatic pick)", y -> {
            List<String> got = pr.pick(x, hands(y));
            say(y, got.isEmpty() ? "Nobody free fits." : "Joined: " + String.join(", ", got));
            pr.save(); building(y, x.id);
        }));
        b.add(btn("Add a worker", "choose one of the free workers (the players may change the pick)", y -> addWorker(y, x.id)));
        if (!x.crew.isEmpty() && ours) b.add(btn("Remove a worker", "back to idling", y -> removeWorker(y, x.id)));
        if (house) {   // the 186th: the house's rules, a character's evening there (what passed is the GM's to know)
            b.add(btn("Rule: condoms " + (x.condoms ? "always" : "not asked for"), "always: no condom, no service; a night's risk × 0.2, a box of 100 (a Medicine III) from the store; with none it is shut",
                    y -> { x.condoms = !x.condoms; pr.save(); building(y, x.id); }));
            b.add(btn("Rule: a check every week " + (x.checks ? "yes" : "no"), "the doctor sees the workers: an Infirmary II finds what shows, a III's laboratory the unknowing too (cured by a Medicine III, a week off; without one off duty), a IV finds every case and removes it at once",
                    y -> { x.checks = !x.checks; pr.save(); building(y, x.id); }));
            if (!x.shut && Venereal.serving(x) > 0) {
                b.add(btn("Spend the evening here", "as the house's rules have it", y -> evening(y, x, Venereal.condoms(x, pl.roster.pop))));
                if (!Venereal.condoms(x, pl.roster.pop) && (Meds.opened(p, "Condoms") > 0 || Meds.count(p, "Condoms") > 0))
                    b.add(btn("Spend the evening here, with a condom of your own", "one of the box", y -> evening(y, x, Meds.take(y, "Condoms", 1) == 1)));
            }
        }
        if (x.kind.equals("Infirmary") && x.tier >= 3 && x.condition > 0)   // the 187th
            b.add(btn("Have yourself checked for venereal disease", x.tier >= 4 ? "it finds every case and removes it, whatever its stage" : "its laboratory finds 95 % of the cases, hidden ones too; each is cured with a Medicine III, but HIV only held (a box of antiretrovirals a month)", y -> {
                String r = Venereal.checkUp(pl.character(y), pl.base, x.tier, pl.rnd);
                say(y, r);
                Menus.tellGm(y.getName() + " checked at " + x.name + ": " + r);
                building(y, x.id);
            }));
        if (x.kind() != null && x.kind().radioKm(x.tier) > 0)
            b.add(btn("Listen to the radio", "the towns short of something and the raiders others warn of, within its reach (your Economy hears the market's news)",
                    y -> { for (String s : pr.radio(pl.barter, pl.character(y).skill("Economy"))) say(y, s); building(y, x.id); }));
        if (gm(p) && !x.site) b.add(btn("GM: an event damages it", "a burst pipe, a fire, a quake: its condition falls (round 6: the prologue's events)", y -> gmDamage(y, x.id)));
        if (gm(p) && !x.site) b.add(btn("GM: remove the building", "gone, its job stopped", y -> { pr.remove(x, pl.workforce(), pl.base); pr.save(); main(y); }));
        menu(p, x.name, lines, b, Fields.is(x) ? Works::fields : Vehicles.is(x) ? Vehicles::page : Works::main);
    }

    /** A character's evening at a brothel (the 186th): he hears nothing of what passed, the GM all of it. */
    private static void evening(Player p, Production.Building x, boolean safe) {
        String r = Venereal.visit(x, pl.roster.pop, pl.character(p), safe, java.util.concurrent.ThreadLocalRandom.current());
        pr().save();
        say(p, "You spend the evening at " + x.name + ".");
        Menus.tellGm(p.getName() + " at " + x.name + (safe ? " (a condom)" : " (no condom)") + ": " + r);
        building(p, x.id);
    }

    // ------------------------------------------------------------------ the fields as one land (the 198th)
    /** "potatoes, beans, fallow". */
    private static String rotationText(Production.Building x) {
        List<String> l = new ArrayList<>();
        for (String id : x.turn) { Production.Recipe r = Production.recipe(id); l.add(r == null ? "fallow" : Fields.name(r)); }
        return String.join(", ", l);
    }

    /** The fields' page: the date, the land, the plan, the hands and every part with its last crop. */
    static void fields(Player p) {
        Production pr = pr();
        List<Production.Building> parts = Fields.parts(pr);
        if (parts.isEmpty()) { main(p); return; }
        long day = Diplomacy.day();
        int plots = Fields.total(pr), left = Calendar.toWinter(day), crew = 0;
        for (Production.Building x : parts) crew += x.crew.size();
        List<Component> lines = new ArrayList<>();
        lines.add(line(Calendar.text(day) + (left <= 0 ? ": the fields sleep until the spring" : left < 400 ? ", " + left + " days to the winter" : "") + ". The land: " + Fields.plotsText(plots) + " of 100 m2 ("
                + Production.floorText(plots * Fields.PLOT) + ") in " + parts.size() + (parts.size() == 1 ? " part." : " parts."), NamedTextColor.WHITE));
        List<String> now = new ArrayList<>();
        Fields.growing(pr).forEach((k, n) -> now.add(k + " " + n));
        lines.add(line("On it: " + String.join(", ", now) + ". The ground is " + pr.ground + (pr.harvestText().isEmpty() ? "" : ", " + pr.harvestText() + " of a normal one") + "; "
                + (pr.bees(pl.base) ? "your bees pollinate it." : "no bees."), NamedTextColor.GRAY));
        String slugs = Slugs.text(pr, pl.base);   // TODO 77
        if (!slugs.isEmpty()) lines.add(line("A wet year: the Spanish slugs are out. " + slugs, NamedTextColor.RED));
        String plan = Fields.planText(pr);
        lines.add(line(plan.isEmpty() ? "No plan: every part is sown by hand." : "Every spring: " + plan + ".", NamedTextColor.GRAY));
        String year = Fields.yearText(pr, pl.base);   // the 199th: *"show in that page expected results based on soil+bee use"*
        if (!year.isEmpty()) lines.add(line("Expected of a year of it: " + year + ".", NamedTextColor.GREEN));
        lines.add(line(pr.fieldHands <= 0 ? "Its crews are picked by hand, a part at a time." : "Up to " + pr.fieldHands + " free people are called to the fields while there is work; " + crew + " work there now.", NamedTextColor.GRAY));
        for (Production.Building x : parts) {
            lines.add(line(Fields.line(pr, x), x.job != null && !x.job.waiting.isEmpty() ? NamedTextColor.RED : NamedTextColor.GOLD));
            String grows = Fields.growingText(pr, pl.base, x);
            lines.add(line(grows.isEmpty() ? "   Sown now it would give: " + Fields.expectText(pr, pl.base, x) + "." : "   Expected: " + grows + ".", grows.isEmpty() ? NamedTextColor.GRAY : NamedTextColor.GREEN));
        }
        boolean obeyed = ShelterPeople.obeyed(pl, p);
        List<Ui.Btn> b = new ArrayList<>();
        if (obeyed) {
            b.add(btn("The year's plan", "how many plots of each crop; the base sows them by itself every spring, each crop where the soil gives it most", Works::fieldPlan));
            b.add(btn("Hands: " + (pr.fieldHands <= 0 ? "by hand" : "up to " + pr.fieldHands), "how many free people may be called to the fields while there is work", Works::fieldHands));
            b.add(btn(Slugs.guardLabel(pr), "in a wet year the Spanish slugs eat the young crops: your small stock guards " + Slugs.PLOTS_A_HEAD + " plots a head by itself; for the rest rings of ash (" + Txt.f(Slugs.ASH)
                    + " Chemicals I a plot a week) or beer traps (" + Txt.f(Slugs.BEER) + " beer); in other years nothing is spent", x -> { Slugs.turn(pr); pr.save(); fields(x); }));
            b.add(btn("Make the fields bigger", "ten plots more a run: 40 hours by hand", x -> jobForm(x, null, "Outside", Fields.PREPARE)));
        }
        for (Production.Building x : parts) b.add(btn(x.name + " (" + Fields.plotsText(Fields.plots(x)) + ")", Fields.line(pr, x), y -> building(y, x.id)));
        if (gm(p)) b.add(btn("GM: " + (Slugs.wet(pr) ? "a dry year, no slugs" : "a wet year: the slugs"), "your word on this year's rain, for the fields alone", x -> { Slugs.set(pr, !Slugs.wet(pr)); pr.save(); fields(x); }));
        menu(p, "The fields", lines, b, Works::main);
    }

    /** The year's plan: a crop a button, its plots by a slider. */
    static void fieldPlan(Player p) {
        Production pr = pr();
        int all = Fields.total(pr), own = 0, planned = 0;
        for (Production.Building x : Fields.parts(pr)) if (!x.turn.isEmpty()) own += Fields.plots(x);
        for (int n : pr.fieldPlan.values()) planned += n;
        double[] y = Fields.year(pr, pl.base);
        List<Component> lines = new ArrayList<>();
        lines.add(line("Planned: " + planned + " of " + (all - own) + " plots" + (own > 0 ? " (" + own + " more have their own rotation)" : "") + ".", planned > all - own ? NamedTextColor.RED : NamedTextColor.WHITE));
        if (y[1] > 0) {
            int hands = Fields.handsFor(y[1]);
            lines.add(line("Expected of a year of it, on the ground each crop would get: " + Fields.yearText(pr, pl.base) + ". The work: about " + Math.round(y[1]) + " hours, " + hands + (hands == 1 ? " person" : " people") + " at 8 hours a day.", NamedTextColor.GRAY));
        }
        lines.add(line("The seed is taken from the store in the spring and set aside again at the harvest. A plot remembers its crops: the same one a third year running gives less, one after beans or clover more.", NamedTextColor.GRAY));
        List<Ui.Btn> b = new ArrayList<>();
        for (Production.Recipe r : Fields.crops(pr)) {
            int n = pr.fieldPlan.getOrDefault(r.id, 0);
            b.add(btn((n > 0 ? "" + n + " × " : "") + Fields.name(r), recipeTip(r), x -> planCrop(x, r.id)));
        }
        b.add(btn("Clover after the harvest: " + (pr.fieldClover ? "yes" : "no"), "sown into the stubble with the seed the spring will not need: hay, and the next crop +20 %; without bees it gives no seed back",
                x -> { pr.fieldClover = !pr.fieldClover; pr.save(); fieldPlan(x); }));
        if (!pr.fieldPlan.isEmpty()) b.add(btn("No plan", "every part is sown by hand again", x -> { pr.fieldPlan.clear(); pr.fieldClover = false; pr.save(); fieldPlan(x); }));
        menu(p, "The year's plan", lines, b, Works::fields);
    }

    private static void planCrop(Player p, String id) {
        Production.Recipe r = Production.recipe(id);
        int all = Math.max(1, Fields.total(pr()));
        ask(p, r.name, recipeTip(r), List.of(Ui.In.numberRange("n", Component.text("Plots of 100 m2 every year"), 0, all).step(all > 200 ? 5f : 1f)
                        .initial((float) Math.min(all, pr().fieldPlan.getOrDefault(id, 0))).width(300).build()),
                form("Plan it", "sown by itself every year in its season", (v, y) -> {
                    int n = Math.round(v.getFloat("n"));
                    if (n > 0) pr().fieldPlan.put(id, n); else pr().fieldPlan.remove(id);
                    pr().save(); fieldPlan(y);
                }), Works::fieldPlan);
    }

    static void fieldHands(Player p) {
        double[] y = Fields.year(pr(), pl.base);
        ask(p, "The fields' hands", (y[1] > 0 ? "The plan's work asks for about " + Fields.handsFor(y[1]) + ". " : "") + "While there is work in the fields the free people best at Biology go there, from part to part; when it is done they are free again. 0: "
                        + "you pick each part's crew yourselves.",
                List.of(Ui.In.numberRange("n", Component.text("People at most"), 0, 100).step(1f).initial((float) Math.min(100, pr().fieldHands)).width(300).build()),
                form("Set", "from the next hour", (v, x) -> { pr().fieldHands = Math.round(v.getFloat("n")); pr().handsDay = Long.MIN_VALUE; pr().save(); fields(x); }), Works::fields);
    }

    /** A part's own rotation: up to {@link Fields#TURNS} years, each a crop or fallow; the first "the plan" ends the row. */
    static void rotation(Player p, String id) {
        Production pr = pr();
        Production.Building x = pr.building(id);
        if (x == null) { fields(p); return; }
        List<Production.Recipe> crops = Fields.crops(pr);
        List<Ui.In> in = new ArrayList<>();
        for (int i = 0; i < Fields.TURNS; i++) {
            List<String> o = new ArrayList<>(List.of("the year's plan", "fallow"));
            for (Production.Recipe r : crops) o.add(Fields.name(r));
            if (i < x.turn.size()) {   // the choice it has stands first
                Production.Recipe r = Production.recipe(x.turn.get(i));
                String cur = r == null ? "fallow" : Fields.name(r);
                o.remove(cur);
                o.add(0, cur);
            }
            in.add(Menus.choice("y" + i, "Year " + (i + 1), o));
        }
        ask(p, "The rotation of " + x.name, "Up to " + Fields.TURNS + " crops in your own order, one a year, over and over. \"The year's plan\" ends the row; in year 1 it gives the part back to the plan. " + pr.soilText(x, pl.base), in,
                form("Set", "from the next sowing", (v, y) -> {
                    List<String> turn = new ArrayList<>();
                    for (int i = 0; i < Fields.TURNS; i++) {
                        String c = v.getText("y" + i);
                        if (c == null || c.equals("the year's plan")) break;
                        String rid = Fields.FALLOW;
                        for (Production.Recipe r : crops) if (Fields.name(r).equals(c)) rid = r.id;
                        turn.add(rid);
                    }
                    x.turn = turn;
                    x.turnAt = 0;
                    pr.save();
                    building(y, x.id);
                }), y -> building(y, x.id));
    }

    /** The GM's event on a building: its condition falls by the points chosen (round 6) [mine]. */
    static void gmDamage(Player p, String id) {
        Production.Building x = pr().building(id);
        if (x == null) { main(p); return; }
        ask(p, "An event damages " + x.name, "Now " + Production.pct(x.condition) + " %. Below 75 % it works less, at 0 it stops until its crew repairs it with "
                        + Production.UPKEEP_TOOL + " of Tier " + Rules.roman(x.tier) + " or better, "
                        + Txt.f(Production.repairPerHour(x.tier)) + " % a crew hour (10 points = " + Txt.f(10 / Production.repairPerHour(x.tier)) + " crew hours).",
                List.of(Ui.In.numberRange("d", Component.text("Condition lost (% points)"), 0, 100).step(5f).initial(20f).width(300).build()),
                form("Damage", "the condition falls", (v, y) -> { say(y, pr().damage(x, v.getFloat("d"))); pr().save(); building(y, x.id); }),
                y -> building(y, x.id));
    }

    static void recipePick(Player p, String id) {
        Production.Building x = pr().building(id);
        if (x == null) { main(p); return; }
        List<Production.Recipe> rs = pr().recipesFor(x);
        recipeList(p, "Start a job: " + x.name, rs.isEmpty() ? "Nothing known fits this building." : "Hover for what it takes." + ("Field".equals(x.kind) ? " " + pr().soilText(x, pl.base) : ""), rs,
                (y, r) -> jobForm(y, x.id, null, r), y -> building(y, x.id), y -> recipePick(y, x.id), x);
    }

    static void site(Player p, String kind) {
        recipeList(p, "Base".equals(kind) ? "Anywhere in the base" : "Gathering outside", "Each job gets its own site; the pick takes up to 4 workers.",
                pr().siteRecipes(kind), (y, r) -> jobForm(y, null, kind, r), Works::main, y -> site(y, kind));
    }

    /** A player's recipe filter (round 5): a part of what it makes, of what it uses, and whether the fully outdated show. */
    record Query(String makes, String uses, boolean old) {}

    static final Map<UUID, Query> QUERIES = new HashMap<>();

    static Query query(Player p) { return QUERIES.getOrDefault(p.getUniqueId(), new Query("", "", false)); }

    /**
     * A list of recipes (round 5, Marek 11-20, verbatim: *"please make sure that in game, it is possible to filter both by input and
     * output and that the best recipes are shown on top, and probably hide these fully outdated."*): a filter by what it makes and by
     * what it uses, the best first ({@link Production#rank}), the fully outdated ({@link Production#outdatedBy}) hidden unless ticked.
     */
    static void recipeList(Player p, String title, String text, Collection<Production.Recipe> pool, BiConsumer<Player, String> then,
                           Consumer<Player> back, Consumer<Player> again) { recipeList(p, title, text, pool, then, back, again, null); }

    static void recipeList(Player p, String title, String text, Collection<Production.Recipe> pool, BiConsumer<Player, String> then,
                           Consumer<Player> back, Consumer<Player> again, Production.Building at) {
        Query q = query(p);
        Production pr = pr();
        List<Production.Recipe> cur = new ArrayList<>(), old = new ArrayList<>();
        for (Production.Recipe r : Production.rank(pool, q.makes(), q.uses())) (pr.outdatedBy(r) == null ? cur : old).add(r);
        List<Ui.In> in = List.of(
                Ui.In.text("m", Component.text("Makes (a part of a type, e.g. metal ii)")).initial(q.makes()).maxLength(32).build(),
                Ui.In.text("u", Component.text("Uses (e.g. salvage)")).initial(q.uses()).maxLength(32).build(),
                Ui.In.bool("o", Component.text("Show the fully outdated")).initial(q.old()).build());
        List<Ui.Btn> b = new ArrayList<>();
        b.add(form("Filter", "what it makes and what it uses; the best first", (v, x) -> {
            QUERIES.put(x.getUniqueId(), new Query(v.getText("m"), v.getText("u"), Boolean.TRUE.equals(v.getBoolean("o"))));
            again.accept(x);
        }));
        for (Production.Recipe r : cur) b.add(btn(r.name + " → " + Production.makesText(r), recipeTip(r, at), x -> then.accept(x, r.id)));
        if (q.old()) for (Production.Recipe r : old) {
            Production.Recipe by = pr.outdatedBy(r);
            b.add(btn("(outdated) " + r.name + " → " + Production.makesText(r), recipeTip(r) + " · OUTDATED: " + by.name + " (" + by.building + " "
                    + Rules.roman(by.tier) + ") does it with no more of anything", x -> then.accept(x, r.id)));
        }
        List<Component> lines = new ArrayList<>();
        if (!text.isEmpty()) lines.add(line(text, NamedTextColor.GRAY));
        lines.add(line("The best first: the highest tier made, then the fewest inputs and work hours a unit made.", NamedTextColor.GRAY));
        if (!old.isEmpty() && !q.old())
            lines.add(line(old.size() + " fully outdated hidden (a known recipe the base can run does the same with no more of anything).", NamedTextColor.DARK_GRAY));
        if (cur.isEmpty() && (old.isEmpty() || !q.old())) lines.add(line("Nothing matches: change the filter.", NamedTextColor.RED));
        menu(p, title, lines, in, b, back, 2);
    }

    /** The repair job (round 5): a row of worn parts this building can mend, then how many runs. */
    static void repairPick(Player p, String id) {
        Production.Building x = pr().building(id);
        if (x == null) { main(p); return; }
        List<String> keys = new ArrayList<>();
        for (Base.Pool q : pl.base.wornRows()) {
            Production.Recipe r = Production.repairRecipe(q.type, q.tier);
            if (r != null && Production.fits(x, r)) keys.add(q.key());
        }
        pick(p, "Repair worn parts: " + x.name, keys.isEmpty() ? "No worn parts this building can mend (a Workbench or Workshop of at least the parts' tier)."
                        : "A run: 1 unit of the material and " + Txt.f(Production.REPAIR.hours) + " h of work at the minimum " + Production.REPAIR.min
                        + "; the repair kit's points by the best skill (Mr. Fixit x2) to each of up to " + Production.REPAIR.parts + " worn parts.", keys,
                k -> { Base.Pool q = pl.base.pools.get(k); return q.type + " " + Rules.roman(q.tier) + (q.rarity > 1 ? " R" + q.rarity : "") + " · " + q.worn() + " worn at " + Math.round(q.average()) + " %"; },
                k -> { Base.Pool q = pl.base.pools.get(k); return recipeTip(Production.repairRecipe(q.type, q.tier)); },
                (y, k) -> {
                    Base.Pool q = pl.base.pools.get(k);
                    Production.Recipe r = Production.repairRecipe(q.type, q.tier);
                    ask(y, r.name, recipeTip(r), List.of(Ui.In.numberRange("n", Component.text("Runs (0 = until none is worn)"), 0, 50).step(1f).initial(0f).width(300).build()),
                            form("Start", "the repair starts; the pick fills the crew", (v, z) -> {
                                say(z, pr().start(x, r, Math.round(v.getFloat("n")), q.rarity, hands(z)));
                                pr().save();
                                building(z, x.id);
                            }), w -> repairPick(w, x.id));
                }, y -> building(y, x.id));
    }

    /** How many times and at which rarity (the marked inputs'), then the job starts and the pick fills the crew. */
    static void jobForm(Player p, String buildingId, String siteKind, String recipeId) {
        Production.Recipe r = Production.RECIPES.get(recipeId);
        if (r != null && r.id.equals(Production.GRAFT) && buildingId != null) { graftForm(p, buildingId); return; }
        if (r != null && r.id.equals(WildGenes.JOB) && buildingId != null) { WildGenes.form(p, buildingId); return; }
        // THE 188th (TODO 207): a build needs a space with the floor free, the digging a room to cut or drive on
        if (r != null && (r.builds != null || Production.DIG_ID.equals(r.id))) { spacePick(p, buildingId, siteKind, recipeId); return; }
        jobForm(p, buildingId, siteKind, recipeId, "", "");
    }

    /** THE 188th: the same with the space already picked ({@link #spacePick}). */
    static void jobForm(Player p, String buildingId, String siteKind, String recipeId, String space, String newSpace) {
        Production.Recipe r = Production.RECIPES.get(recipeId);
        Production.Building at = pr().building(buildingId);
        boolean land = Fields.outdoors(at, r);
        int plots = Fields.plots(at);
        List<Ui.In> in = new ArrayList<>();
        if (land && plots > 1) in.add(Ui.In.numberRange("p", Component.text("Plots of 100 m2 (the rest stays free)"), 1, plots).step(1f).initial((float) plots).width(300).build());
        in.addAll(List.of(
                Ui.In.numberRange("n", Component.text(land ? "Years (0 = every year until stopped)" : "Runs (0 = until stopped)"), 0, 50).step(1f).initial(1f).width(300).build(),
                Ui.In.numberRange("r", Component.text("Rarity of the marked inputs"), 1, 4).step(1f).initial(1f).width(300).build(),
                Ui.In.bool("t", Component.text("A better tier where short (metal, parts, wood, cloth, fuel, food...): the output unchanged"))
                        .initial(false).build()));
        ask(p, r.name, recipeTip(r, at), in, form("Start", "the job starts; the pick fills the crew", (v, y) -> {
            int runs = Math.round(v.getFloat("n")), rar = Math.round(v.getFloat("r"));
            boolean better = v.getBoolean("t");   // 183: the player's choice
            Production pr = pr();
            if (siteKind != null) {
                Production.Building s = pr.startAt(siteKind, r, runs, rar, hands(y), space, newSpace);
                if (s != null && s.job != null) s.job.betterTiers = better;
                say(y, s == null ? pr.refused : s.name + ": started; " + pr.status(s));
                pr.save();
                if (s != null) building(y, s.id); else main(y);
                return;
            }
            Production.Building x = pr.building(buildingId);
            if (land && x != null && x.job == null && plots > 1) {   // the 198th: a part of the land alone
                int sown = Math.round(v.getFloat("p"));
                if (sown < Fields.plots(x)) x = Fields.split(pr, x, sown);
            }
            say(y, pr.start(x, r, runs, rar, hands(y), space, newSpace));
            if (x != null && x.job != null) x.job.betterTiers = better;
            pr.save();
            building(y, x == null ? buildingId : x.id);
        }), y -> { if (buildingId != null) recipePick(y, buildingId); else site(y, siteKind); });
    }

    static void addWorker(Player p, String id) {
        Production pr = pr();
        Production.Building x = pr.building(id);
        if (x == null) { main(p); return; }
        Production.Recipe r = x.job == null ? null : Production.recipe(x.job.recipe);
        Production.Workforce wf = hands(p);
        List<Production.Worker> c = r != null ? pr.candidates(x, r, wf, List.of()) : pr.upkeepCandidates(x, wf);
        List<String> ids = new ArrayList<>();
        Map<String, Production.Worker> by = new HashMap<>();   // each looked up once, not everybody again for every line (12-29)
        for (Production.Worker w : c) { ids.add(w.id()); by.put(w.id(), w); }
        String sk = r != null ? r.skill : x.kind() == null ? "Crafting" : x.kind().upkeep_skill;
        pick(p, "Add a worker: " + x.name, ids.isEmpty() ? "Nobody free fits." : "The free workers, the best at " + sk + " first.", ids,
                w -> by.get(w).label() + " · " + sk + " " + Math.round(by.get(w).skill(sk)),
                w -> "into the crew of " + x.name, (y, w) -> {
                    Production.Worker k = pr.worker(w, hands(y));
                    String m = k == null ? "! gone" : pr.add(x, k, hands(y));
                    say(y, m == null ? k.label() + " joins." : "! " + m);
                    pr.save(); building(y, x.id);
                }, y -> building(y, x.id));
    }

    static void removeWorker(Player p, String id) {
        Production pr = pr();
        Production.Building x = pr.building(id);
        if (x == null) { main(p); return; }
        Production.Workforce wf = pl.workforce();
        pick(p, "Remove a worker: " + x.name, "", new ArrayList<>(x.crew), w -> { Production.Worker k = pr.worker(w, wf); return k == null ? w : k.label(); },
                w -> "back to idling", (y, w) -> { pr.drop(x, w, pl.workforce()); pr.save(); building(y, x.id); }, y -> building(y, x.id));
    }

    static void recipes(Player p) {
        List<Production.Recipe> rs = new ArrayList<>();
        for (Production.Recipe r : Production.RECIPES.values()) if (pr().known(r)) rs.add(r);
        recipeList(p, "Known recipes", rs.size() + " known (Tier I-II of every type from the start; research, part 8, opens more).", rs,
                (y, r) -> recipes(y), Works::main, Works::recipes);
    }

    // ------------------------------------------------------------------ the assembly (round 4)
    /**
     * What is assembled from the store's parts when going out (Marek 11-20, verbatim: *"I think creating just the parts and the item
     * assembled out of them when going out would work better."*): the categories, then their items; instant [mine].
     */
    static void assemble(Player p) {
        List<String> cats = new ArrayList<>();
        for (Production.Category c : Production.CATEGORIES) cats.add(c.name);
        pick(p, "Assemble to take out", "Instant: the parts come out of the store as the item, at the parts' condition. Back through the Mess "
                        + "Chest it comes apart into all its parts again, at its condition.", cats,
                c -> c + " · " + ready(c, pl.character(p).fit()) + " ready", Works::about, Works::category, Works::main);
    }

    /** How many of a category's items the store's parts make now, for this body (TODO 18: a large one's pieces take twice the parts). */
    static int ready(String cat, String fit) {
        int n = 0;
        for (Production.Design d : Production.DESIGNS.values()) if (d.category.equals(cat) && can(d, fit) > 0) n++;
        return n;
    }

    /** The batches of {@code d} the store makes for this body (a large or huge body's piece: twice the parts). */
    static int can(Production.Design d, String fit) { return pl.base.canAssemble(d) / (d.armour() ? Character.fitMaterial(fit, d.slot) : 1); }

    static String about(String cat) {
        for (Production.Category c : Production.CATEGORIES)
            if (c.name.equals(cat)) return c.group + (c.skill.isEmpty() ? "" : " · used with " + c.skill) + (c.note.isEmpty() ? "" : " · " + c.note);
        return cat;
    }

    static void category(Player p, String cat) {
        List<Production.Design> ds = new ArrayList<>();
        for (Production.Design d : Production.DESIGNS.values()) if (d.category.equals(cat)) ds.add(d);
        ds.sort(Comparator.comparing((Production.Design d) -> !pl.base.unlocked(d)).thenComparingInt(d -> d.tier).thenComparingInt(d -> d.rarity));
        List<String> keys = new ArrayList<>();
        for (Production.Design d : ds) keys.add(d.key());
        pick(p, cat, "Unlocked first; the number = how many the store's parts make now. Hover for the parts.", keys,
                k -> label(Production.DESIGNS.get(k), pl.character(p).fit()), k -> tip(Production.DESIGNS.get(k)), Works::assembleForm, y -> assemble(y));
    }

    static String label(Production.Design d, String fit) {
        if (!pl.base.unlocked(d)) return d.label() + " · locked";
        int m = d.armour() ? Character.fitMaterial(fit, d.slot) : 1;
        int can = pl.base.canAssemble(d) / m, fresh = pl.base.canAssembleFresh(d) / m;
        return (can > 0 ? "✔ " : "") + d.label() + " · " + can * d.makes + " ready" + (can > fresh ? " (" + fresh * d.makes + " undamaged)" : "");
    }

    static String tip(Production.Design d) {
        String miss = pl.base.missing(d);
        double worn = pl.base.conditionOf(d, false);
        return "takes " + Production.partsText(d) + (d.armour() ? " (made for your body)" : "")
                + (worn >= 0 && worn < Base.UNDAMAGED ? " · from the worn parts first it comes out at " + Math.round(worn) + " %" : "")
                + (!pl.base.unlocked(d) ? " · LOCKED: Tier I-II at rarity 1 from the start, else brought in through the Mess Chest or the GM's"
                : miss.isEmpty() ? "" : " · missing for one: " + miss);
    }

    /**
     * One item, or a form for how many when the parts make more (armour: one a click); where worn parts are among them, the worn first
     * (the item at their average) or the undamaged (round 5: the parts keep their condition).
     */
    static void assembleForm(Player p, String key) {
        Production.Design d = Production.DESIGNS.get(key);
        if (d == null) { assemble(p); return; }
        if (!pl.base.unlocked(d)) { say(p, "! " + d.name + " is locked: bring one in through the Mess Chest, or the GM unlocks it"); category(p, d.category); return; }
        int own = pl.base.canAssemble(d), fresh = pl.base.canAssembleFresh(d);
        boolean better = pl.base.betterParts(d);   // RULED 12-04 (4): a higher rarity always usable, a little better
        int can = Math.max(own, better ? pl.base.canAssemble(d, true) : 0);
        if (can == 0) { say(p, "! not enough parts in the store: " + pl.base.missing(d)); category(p, d.category); return; }
        double worn = own > 0 ? pl.base.conditionOf(d, false) : 100;
        boolean choice = worn < Base.UNDAMAGED;
        if ((can == 1 || d.armour()) && !choice && !better) { say(p, give(p, d, 1, false)); category(p, d.category); return; }
        List<Ui.In> in = new ArrayList<>();
        if (can > 1 && !d.armour())
            in.add(Ui.In.numberRange("n", Component.text(d.makes > 1 ? "Batches (" + d.makes + " each)" : "How many"), 1, Math.min(64, can)).step(1f).initial(1f).width(300).build());
        if (choice) in.add(Ui.In.bool("f", Component.text("The undamaged parts first (" + fresh * d.makes + " from them alone)")).initial(false).build());
        if (better) in.add(Ui.In.bool("b", Component.text("The better parts first (a higher rarity): +" + Math.round(Production.STEP_UP * 100)
                + " % a rarity step, " + (betterItem(d) ? "a better " + (d.armour() ? "piece" : "weapon") : "more of them"))).initial(own == 0).build());
        ask(p, d.name, "Each " + (d.makes > 1 ? "batch of " + d.makes : "one") + " takes " + Production.partsText(d) + "; the store's parts make " + can + "."
                        + (choice ? " From the worn parts first it comes out at " + Math.round(worn) + " %." : "")
                        + (better ? " Better parts stand in (RULED 12-04 (4)): only when you tick them." : ""), in,
                form("Assemble", "out of the store's parts, into your inventory", (v, y) -> {
                    int n = can > 1 && !d.armour() ? Math.round(v.getFloat("n")) : 1;
                    boolean f = choice && Boolean.TRUE.equals(v.getBoolean("f")), b = better && Boolean.TRUE.equals(v.getBoolean("b"));
                    say(y, b ? giveBetter(y, d, n, f) : give(y, d, n, f));
                    category(y, d.category);
                }), y -> category(y, d.category));
    }

    /** RULED 12-04 (4): a weapon or an armour piece made from better parts is itself better; the other assembled things come more. */
    static boolean betterItem(Production.Design d) { return d.armour() || Battle.GEAR.containsKey(d.name) && !Battle.ROUNDS.contains(d.category); }

    /**
     * RULED 12-04 (4) (*"it should be always possible to use higher R for lower R recipes as well with the effect being slightly
     * increased"*): n batches from the better parts first; a weapon or a piece gets {@link Production#stepUp} of the mean steps as its
     * quality, the rest that much more units (the fraction carried to the next such assembly).
     */
    static String giveBetter(Player p, Production.Design d, int n, boolean fresh) {
        String fit = pl.character(p).fit();
        int mult = d.armour() ? Character.fitMaterial(fit, d.slot) : 1;
        double[] got = pl.base.assembleBetter(d, n * mult, fresh);
        if (got == null) return "! not enough parts in the store, the better ones too";
        double cond = got[0], q = Production.stepUp(got[1]);
        int units = n * d.makes;
        StringBuilder hands = new StringBuilder();   // TODO 52: a master's own touch
        Character me = pl.character(p);
        if (d.armour()) for (int i = 0; i < n; i++) Items.giveStack(p, Items.piece(Makes.piece(me, d, new Character.Worn(d.set, d.slot, cond, fit, "", q), Diplomacy.day(), i == 0 ? hands : new StringBuilder())));
        else if (betterItem(d)) Items.giveStack(p, Makes.made(me, d, units, cond, q, Diplomacy.day(), hands));
        else {
            double total = units * q + pl.base.extraCarry.getOrDefault(d.key(), 0.0);
            units = (int) Math.floor(total + 1e-9);
            pl.base.extraCarry.put(d.key(), total - units);
            pl.base.save();
            Items.giveStack(p, Makes.made(me, d, units, cond, 1, Diplomacy.day(), hands));
        }
        Sfx.to(p, "store.take");
        List<String> research = new ArrayList<>();
        Research.assembled(pl.production, d, units, research);
        if (!research.isEmpty()) { pl.production.save(); research.forEach(m -> say(p, m)); }
        return "Assembled from the better parts: " + units + " × " + d.name + (d.armour() ? " (" + d.slot.toLowerCase(java.util.Locale.ROOT) + ")" : "")
                + (q > 1 + 1e-9 ? (betterItem(d) ? ", +" + Math.round((q - 1) * 100) + " % (" + (d.armour() ? "its DT and DR" : "its damage") + ")"
                : " (+" + Math.round((q - 1) * 100) + " % of a batch, the rest carried)") : "")
                + (cond < Base.UNDAMAGED ? ", at " + Math.round(cond) + " % (worn parts)" : "") + "." + hands;
    }

    /** n batches out of the store's parts, the worn first. */
    static String give(Player p, Production.Design d, int n) { return give(p, d, n, false); }

    /**
     * n batches out of the store's parts into the player's inventory (armour made for his body), the worn parts first or
     * ({@code fresh}) the undamaged: the items come out at the parts' average (round 5). Returns what he is told.
     */
    static String give(Player p, Production.Design d, int n, boolean fresh) {
        String fit = pl.character(p).fit();
        int mult = d.armour() ? Character.fitMaterial(fit, d.slot) : 1;   // TODO 18: a large body's piece, twice the parts
        double cond = pl.base.assemble(d, n * mult, fresh);
        if (cond < 0) return "! not enough parts in the store" + (mult > 1 ? " (a " + fit + " body: twice the parts)" : "") + ": " + pl.base.missing(d);
        StringBuilder hands = new StringBuilder();   // TODO 52: a master's own touch
        Character me = pl.character(p);
        if (d.armour()) for (int i = 0; i < n; i++) Items.giveStack(p, Items.piece(Makes.piece(me, d, new Character.Worn(d.set, d.slot, cond, fit), Diplomacy.day(), i == 0 ? hands : new StringBuilder())));
        else Items.giveStack(p, Makes.made(me, d, n * d.makes, cond, 1, Diplomacy.day(), hands));
        Sfx.to(p, "store.take");
        List<String> research = new ArrayList<>();
        Research.assembled(pl.production, d, n * d.makes, research);   // part 8 round 4: items assembled for going out count
        if (!research.isEmpty()) { pl.production.save(); research.forEach(m -> say(p, m)); }
        return "Assembled: " + n * d.makes + " × " + d.name + (d.armour() ? " (" + d.slot.toLowerCase(java.util.Locale.ROOT) + ")"
                + (Character.STANDARD.equals(fit) ? "" : ", made for a " + fit + " body" + (mult > 1 ? " from twice the parts" : "")) : "")
                + (cond < Base.UNDAMAGED ? ", at " + Math.round(cond) + " % (worn parts)" : "") + "." + hands;
    }

    // ------------------------------------------------------------------ the GM
    // ------------------------------------------------------------------ TODO 99: the gene bank
    /**
     * The gene bank (Marek 12-11): the genes the base can load a gene therapy course with; a course is made in the Infirmary (Gene
     * therapy, T1 / T2 gene; T3 and T4 by their research, 12-13: *"T3+T4 courses - they should get the researches."*) and loaded here with one of them, from the pack or the store; a set from the pack can be banked.
     */
    static void bank(Player p) {
        List<Data.Gene> all = pl.base.banked();
        Map<String, Integer> bySlot = new LinkedHashMap<>();
        for (Data.Gene g : all) bySlot.merge(g.slot(), 1, Integer::sum);
        List<Component> lines = new ArrayList<>();
        lines.add(line(all.size() + " genes. At the start the free genes and the fashion looks; a gene set given here adds its genes, a sample a body's changed "
                + "genes" + (Menus.extraction() ? ", and since Gene extraction every gene it carries" : " (every gene after the research Gene extraction)") + ".", NamedTextColor.WHITE));
        lines.add(line("Load a course: one Gene therapy course of the gene's tier or better (the Infirmary makes them; T3 and T4 after their research) "
                + "from your pack or the store becomes that gene's therapy in your pack; an organ is a graft, never a course.", NamedTextColor.GRAY));
        List<Ui.Btn> b = new ArrayList<>();
        for (Map.Entry<String, Integer> e : bySlot.entrySet())
            b.add(btn(e.getKey() + " (" + e.getValue() + ")", "its genes in the bank", y -> bankSlot(y, e.getKey())));
        for (String k : Items.carried(p).keySet())
            if (k.startsWith("geneset:") && Data.SETS.containsKey(k.substring(8)))
                b.add(btn("Bank the set: " + k.substring(8), "the set is used up; its genes stay in the bank", y -> {
                    if (!Items.take(y, k)) { say(y, "! it is gone"); bank(y); return; }
                    List<String> n = pl.base.bankSet(Data.SETS.get(k.substring(8)));
                    say(y, k.substring(8) + ": " + (n.isEmpty() ? "its genes were all in the bank" : String.join(", ", n) + " into the bank"));
                    tellGm(y.getName() + " banked the " + k.substring(8) + " set" + (n.isEmpty() ? "" : ": " + String.join(", ", n)));
                    bank(y);
                }));
        WildGenes.buttons(p, lines, b, Works::bank);
        lines.addAll(WildGenes.lines(pl.production, pl.base));
        if (gm(p)) b.add(btn("GM: put a gene in the bank", "any gene of the data (a creature's, a find's)", Works::gmBank));
        menu(p, "The gene bank", lines, b, Works::main);
    }

    static void bankSlot(Player p, String slot) {
        List<String> names = new ArrayList<>();
        for (Data.Gene g : pl.base.banked()) if (g.slot().equals(slot)) names.add(g.name());
        pick(p, "The gene bank: " + slot, "Click a gene to load a course with it.", names,
                n -> n + " (" + Data.gene(n).tier() + ")", n -> Forms.geneTip(Data.gene(n)),
                (y, n) -> { say(y, load(y, n)); bankSlot(y, slot); }, Works::bank);
    }

    /** One course of the gene's tier or better, from the pack or the store, becomes the gene's therapy in the pack. */
    static String load(Player p, String gene) {
        Data.Gene g = Data.gene(gene);
        if (g == null || !pl.base.banks(gene)) return "! " + gene + " is not in the bank";
        if (g.slot().equals("ORGAN")) return "! " + gene + " is an organ: a graft, never a course";
        for (int t = g.tierNo(); t <= 4; t++) {
            String from = null;
            if (Talks.take(p, Items.storeId("Gene therapy", t, 1, "Gene therapy (a T" + t + " gene)"))) from = "a Tier " + Rules.roman(t) + " course from your pack";
            else if (pl.base.takeUnits("Gene therapy", t, 0, 1) > 0) from = "a Tier " + Rules.roman(t) + " course from the store";
            if (from == null) continue;
            p.getInventory().addItem(Items.make("therapy:" + gene, 1));
            tellGm(p.getName() + " loads a course with " + gene + " (" + from + ")");
            return gene + ": loaded (" + from + "); the therapy is in your pack (a medic gives it from his Actions)";
        }
        return "! no Gene therapy course of Tier " + Rules.roman(g.tierNo()) + " or better in your pack or the store (the Infirmary makes them)";
    }

    /**
     * The grown graft (Marek 12-13, 23rd: *"Grown grafts - agreed."*): it grows for ONE patient from his blood's cells and a banked
     * organ gene, never a stored item; when ready a surgeon puts it in from his Actions.
     */
    static void graftForm(Player p, String buildingId) {
        List<String> organs = new ArrayList<>();
        for (Data.Gene g : pl.base.banked()) if (g.slot().equals("ORGAN")) organs.add(g.name());
        if (organs.isEmpty()) { say(p, "! no organ gene in the bank (a sample after Gene extraction, a gene set banked, the GM)"); recipePick(p, buildingId); return; }
        List<String> who = new ArrayList<>();
        for (Character c : pl.characters.values()) if (!c.dead) who.add(c.name);
        pick(p, "Grow a graft: the patient", "It grows from his own blood's cells, so it fits only him (no rejection, no drugs).", who, n -> n, n -> "",
                (x, n) -> pick(x, "Grow a graft for " + n, "The organ gene from the bank.", organs, g -> g + " (" + Data.gene(g).tier() + ")",
                        g -> Forms.geneTip(Data.gene(g)), (y, g) -> {
                            say(y, pr().startGraft(pr().building(buildingId), n, g, hands(y)));
                            pr().save();
                            building(y, buildingId);
                        }, z -> recipePick(z, buildingId)), y -> recipePick(y, buildingId));
    }

    /** The GM puts any gene of the data in the bank, by its slot. */
    static void gmBank(Player g) {
        Set<String> slots = new LinkedHashSet<>();
        for (Data.Gene x : Data.GENES.values()) if (!pl.base.banks(x.name())) slots.add(x.slot());
        pick(g, "GM: a gene into the bank", "Its slot first.", new ArrayList<>(slots), s -> s, s -> "", (y, s) -> {
            List<String> names = new ArrayList<>();
            for (Data.Gene x : Data.GENES.values()) if (x.slot().equals(s) && !pl.base.banks(x.name())) names.add(x.name());
            pick(y, "GM: " + s, "Into the bank.", names, n -> n + " (" + Data.gene(n).tier() + ")", n -> Forms.geneTip(Data.gene(n)),
                    (z, n) -> { say(z, pl.base.addToBank(List.of(n)).isEmpty() ? "! " + n + " is in the bank" : n + " is in the bank"); gmBank(z); }, Works::gmBank);
        }, Works::bank);
    }

    /** The years to come, for the GM. */
    private static String harvestTip() {
        if (!Calendar.on()) return "the fields' yield, % of a normal harvest";
        StringBuilder s = new StringBuilder("what the fields give under the nuclear autumn, % of a normal harvest: ");
        int y0 = pr().harvestYear(true);
        for (int y = y0; y < y0 + 6; y++) s.append(y > y0 ? ", " : "").append(y).append(" ").append(Math.round(Weather.harvest(y))).append(" %");
        return s.append(" ...; or your own word").toString();
    }

    static void gmPage(Player g) {
        if (!gm(g)) return;
        Production pr = pr();
        List<Ui.Btn> b = new ArrayList<>();
        b.add(btn("The shelter's twelve rooms", "the reactor, water filtration, air scrubbers, kitchen, infirmary, maintenance workshop, dormitories, toilets, staff quarters, the radio (broken), laundry, the food store (once)",
                x -> { int n = pr.shelter(), u = pr.stockShelter(pl.base);   // the 144th: and the base package's stores, once
                       say(x, (n == 0 ? "The shelter's rooms are there already." : n + " rooms added.")
                               + (u > 0 ? " The base package's 200 t of food and the vitamin C tablets put in the store." : "")); pr.save(); gmPage(x); }));
        b.add(btn("Give a trained animal", "a head more in the herd that knows its tasks (a lottery's prize, one bought)", x -> Training.gm(Menus.pl, x)));
        b.add(btn("Give a program", "for a model of theirs (found, bought, won): every one of theirs runs it", x -> Programs.gm(Menus.pl, x)));
        b.add(btn("Build a building", "a kind and its tier (by hand: a recipe of the Base makes one too)", Works::gmBuild));
        b.add(btn("Unlock a recipe", "research (part 8), a found schematic: the researched ways", Works::gmUnlock));
        b.add(btn("The harvest: " + Math.round(pr.harvest(true)) + " %" + (pr.harvestSet != null ? " (your word)" : Calendar.on() ? " (" + pr.harvestYear(true) + "'s own)" : ""), harvestTip(), x -> ask(x, "The harvest", harvestTip(),
                List.of(Ui.In.bool("y", Component.text("By the years, as the sky clears")).initial(pr.harvestSet == null).build(),
                        Ui.In.numberRange("h", Component.text("Else % of a normal harvest, every year"), 0, 150).step(5f).initial((float) (Math.round(pr.harvest(true) / 5) * 5)).width(300).build()),
                form("Set", "set it", (v, y) -> { pr.harvestSet = Boolean.TRUE.equals(v.getBoolean("y")) ? null : (double) Math.round(v.getFloat("h")); pr.save(); gmPage(y); }), Works::gmPage)));
        b.add(btn("Fields' ground: " + pr.ground, "the strikes map's class where the fields lie (09e round 4): on medium and heavy ground the fields grow only Tier I food, "
                + "and the skim and potash are refused; click for the next class", x -> {
            pr.ground = Production.GROUNDS.get((Production.groundIndex(pr.ground) + 1) % Production.GROUNDS.size());
            pr.save(); gmPage(x); }));
        b.add(btn(aboveGroundLabel(pr), aboveGroundHint(PowerLines.today(), PowerLines.food()), x -> { toggleAboveGround(pr); pr.save(); gmPage(x); }));
        b.add(btn(perimeterLabel(pr), "A1b: the length the base's walls must enclose; its fox- and raccoon-proof walls (" + Math.round(100 * pr.proofed())
                + " % now) keep the copper foxes off its lines and the lock raccoons out of its store; click for the next",
                x -> { nextPerimeter(pr); pr.save(); gmPage(x); }));
        menu(g, "GM · production", List.of(line(pr.buildings.size() + " buildings · " + pr.known.size() + " recipes unlocked beyond the start", NamedTextColor.GRAY)), b, Works::main);
    }

    /** TODO 77 (Marek 12-03): the GM's switch, the base still the shelter below or standing above ground (the copper foxes' reach). */
    /** A1b: the base's perimeter the GM sets, in steps [mine]. */
    static final double[] PERIMETERS = {100, 200, 400, 800, 1600, 3200};

    static String perimeterLabel(Production pr) { return "The base's perimeter: " + Math.round(pr.perimeter) + " m"; }

    static void nextPerimeter(Production pr) {
        double next = PERIMETERS[0];
        for (double v : PERIMETERS) if (v > pr.perimeter + 1e-9) { next = v; break; }
        pr.perimeter = next;
    }

    static String aboveGroundLabel(Production pr) { return "The base: " + (pr.aboveGround ? "above ground" : "the shelter, below ground"); }

    static String aboveGroundHint(PowerLines.Chew now) { return aboveGroundHint(now, PowerLines.NONE); }

    /** The switch's hint: the pests round the base now and what they would take once it stands above ground (12-03, 12-04 (1)). */
    static String aboveGroundHint(PowerLines.Chew now, PowerLines.Chew food) {
        List<String> l = new ArrayList<>();
        if (now.share() > 0) l.add(now.who() + ", power −" + Math.round(now.share() * 100) + " % a day once above ground");
        if (food.share() > 0) l.add(food.who() + ", " + Txt.f(food.share()) + " portions of food a night once above ground");
        return "click to switch; above ground its power lines and its store lie on the surface, where animals reach them (the copper "
                + "foxes chew the lines, the lock raccoons open the store, denned within " + Txt.f(PowerLines.REACH_KM) + " km; clearing "
                + "the area drives them off). Round the base now: " + (l.isEmpty() ? "none" : String.join("; ", l));
    }

    /** Switches it; back below ground, today's chewed share goes at once. */
    static void toggleAboveGround(Production pr) {
        pr.aboveGround = !pr.aboveGround;
        if (!pr.aboveGround) pr.chewed = 0;
        else if (!pr.prologue) pr.ground();   // the 188th: it has its grounds
    }

    static void gmBuild(Player g) {
        List<String> kinds = new ArrayList<>();
        for (Production.Kind k : Production.KINDS.values()) if (!Production.SITES.contains(k.kind)) kinds.add(k.kind);
        pick(g, "Build a building", "Its kind, then its tier.", kinds, k -> k, k -> Production.KINDS.get(k).makes + " · " + Production.KINDS.get(k).note,
                (x, k) -> ask(x, "Build: " + k, "", List.of(Ui.In.numberRange("t", Component.text("Tier"), 1, 4).step(1f).initial(2f).width(300).build()),
                        form("Build", "it stands", (v, y) -> { Production.Building nb = pr().build(k, Math.round(v.getFloat("t")), Fields.KIND.equals(k) ? Fields.freeName(pr()) : Production.KINDS.get(k).vehicle != null ? Vehicles.freeName(pr(), k) : k); nb.units = Production.piece(k); pr().house(nb, ""); pr().save();
                            Production.Space in = pr().space(nb.space); say(y, nb.label() + " built" + (in == null ? ": no room has the floor for it" : " in " + in.name) + "."); gmPage(y); }),
                        Works::gmBuild), Works::gmPage);
    }

    static void gmUnlock(Player g) {
        List<String> ids = new ArrayList<>();
        for (Production.Recipe r : Production.RECIPES.values()) if (!r.atStart()) ids.add(r.id);
        pick(g, "Unlock a recipe", "Researched or found: a tick = known now (click again to forget it).", ids,
                r -> (pr().known.contains(r) ? "✔ " : "") + Production.RECIPES.get(r).name, r -> recipeTip(Production.RECIPES.get(r)),
                (x, r) -> { if (!pr().known.remove(r)) pr().known.add(r); pr().save(); gmUnlock(x); }, Works::gmPage);
    }

}
