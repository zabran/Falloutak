package cz.lollywood.falloutak;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.*;

/**
 * Fallouťák in Minecraft, 0.1: the EXAMPLE Marek asked for (2026-11-14: *"I think I would have to see an example to know for
 * sure."*): the sheet's pages, the creation and level-up forms, the survival sidebar with a demo clock, the battle controls.
 */
public class FalloutakPlugin extends JavaPlugin implements Listener {
    final Map<UUID, Character> characters = new HashMap<>();
    /** NPC figurants' statblocks by name (loaded from the store when first met; saved with the rest). */
    final Map<String, Character> npcs = new LinkedHashMap<>();
    Hud hud;
    Battle battle;
    Store store;
    Roster roster;
    /** Gas zones in the world (03b §3c, Marek 11-18: localized). */
    Zones zones;
    Anomalies anomalies;
    /** TODO 77: the dream frog's fumes and the Dream (RULED 12-04 (1)). */
    Dream dream;
    /** TODO 77: the raven flocks, the dying's sign (RULED 12-02). */
    Ravens ravens;
    Bats bats;
    Elevators elevators;
    Gang gang;
    /** 12-04 (11): the GM in an NPC's body. */
    Possess possess;
    /** Saved games (round 11): a character with its inventory; /game off and on. */
    Saves saves;
    /** The base's store of generic items (05c §7, Marek 11-18: chosen in the base before going out). */
    Base base;
    /** The store's chests (Marek 11-19: one chest per type, the Mess Chest). */
    Storage storage;
    /** TODO 110-111: the NPC places' chests, the pockets. */
    Chests chests;
    /** TODO 112: the barter screen. */
    Barter barter;
    /** Part 7: the base's buildings, jobs and crews (`07-PRODUCTION.md`). */
    Production production;

    /**
     * Who can work in the base (part 7, round 2: *"your idea works"*): the groups' members who idle or already produce (each at his
     * group's statblock, part 6) and the characters online set to *Work in the base*.
     */
    Production.Workforce workforce() {
        return new Production.Workforce() {
            @Override public List<Production.Worker> all() {
                List<Production.Worker> l = new ArrayList<>();
                Map<String, Character> sheets = new HashMap<>();
                for (Population.Person p : roster.pop.people) {
                    String a = p.activity == null ? "" : p.activity.trim().toLowerCase(java.util.Locale.ROOT);
                    if (!(a.isEmpty() || a.equals("idling") || a.equals("idle") || a.equals("production") || a.equals("gathering")) || p.group.isBlank()) continue;
                    Character sb = sheet(sheets, p.group);
                    if (BaseAi.runs(production, p.name)) { l.add(new Production.Worker("person:" + p.name, p.name + " (run by the AI)", BaseAi.sheet(sb), 1, p.group)); continue; }   // TODO 295
                    l.add(new Production.Worker("person:" + p.name, p.name + " (" + p.group + ")", sb, 1, p.group));
                }
                // TODO 14: a slave works as the base's people do, still guarded, at 25 % + the best guard's Leadership / 4 % of his skill
                double share = Captives.slaveShare(Captives.watch(roster.pop, roster::statblock).leadership());
                for (Population.Person p : roster.pop.people) {
                    if (!p.captive || !p.slave) continue;
                    String a = p.activity == null ? "" : p.activity.trim().toLowerCase(java.util.Locale.ROOT);
                    if (!(a.isEmpty() || a.equals("idling") || a.equals("bound") || a.equals("production") || a.equals("gathering"))) continue;
                    l.add(new Production.Worker("person:" + p.name, p.name + " (a slave, " + Math.round(share * 100) + " %)", Captives.sheet(p), share));
                }
                // TODO 65: the groups' heads, each a worker of his group's statblock: those in a building's crew and the idle
                java.util.Set<String> taken = takenWorkers();
                for (Population.Group g : roster.pop.groups) {
                    if (g.heads <= 0) continue;
                    Character sb = sheet(sheets, g.name);
                    List<String> ids = new ArrayList<>();
                    for (Production.Building b : production.buildings) for (String id : b.crew) if (Population.isHead(id) && Population.headGroup(id).equalsIgnoreCase(g.name)) ids.add(id);
                    ids.addAll(roster.pop.idleHeads(g.name, taken));
                    for (String id : ids) l.add(new Production.Worker(id, Population.label(id), sb, 1, g.name));
                }
                for (Player pl : getServer().getOnlinePlayers()) {
                    Character c = character(pl);
                    if (c.working && !c.dead) l.add(new Production.Worker("pc:" + pl.getUniqueId(), c.name.isBlank() ? pl.getName() : c.name, c, 1, c.group));
                }
                l.addAll(BaseAi.workers(production));   // TODO 295
                return l;
            }

            /** A group's statblock, looked for once a call: a group that has none is remembered too (12-29: its folder was read again for each of its people). */
            private Character sheet(java.util.Map<String, Character> sheets, String group) {
                String k = group.toLowerCase(java.util.Locale.ROOT);
                if (!sheets.containsKey(k)) sheets.put(k, roster.statblock(group));
                return sheets.get(k);
            }

            @Override public void award(String id, long xp, String why) {
                if (id.startsWith("pc:")) {
                    Player p = getServer().getPlayer(java.util.UUID.fromString(id.substring(3)));
                    if (p != null) roster.award(p, xp, why);
                } else if (id.startsWith("person:")) {
                    Population.Person p = roster.pop.person(id.substring(7));
                    if (p != null && !p.group.isBlank()) roster.pool(p.group, xp);
                } else if (Population.isHead(id) && roster.pop.group(Population.headGroup(id)) != null) {
                    roster.pool(Population.headGroup(id), xp);   // TODO 65: a head's XP into his group's pool
                }
            }

            @Override public double hours(String id) {   // the society's stage 3: his group's shift (06b §6); a PC or a slave the whole day
                if (id.startsWith("person:") && BaseAi.runs(production, id.substring(7))) return 24;   // TODO 295
                String group = id.startsWith("person:") ? (roster.pop.person(id.substring(7)) == null ? "" : roster.pop.person(id.substring(7)).group)
                        : Population.isHead(id) ? Population.headGroup(id) : "";
                if (group == null || group.isBlank() || roster.pop.group(group) == null) return 24;
                return roster.pop.shift(group);
            }

            @Override public double pace(String id) {   // the society's stage 2: his group's mood and dues
                if (BaseAi.is(id) || id.startsWith("person:") && BaseAi.runs(production, id.substring(7))) return BaseAi.pace();   // TODO 295
                String group = id.startsWith("person:") ? (roster.pop.person(id.substring(7)) == null ? "" : roster.pop.person(id.substring(7)).group)
                        : Population.isHead(id) ? Population.headGroup(id) : "";
                if (group == null || group.isBlank()) return 1;
                return Society.pace(roster.pop.group(group), roster.pop.worldHours) * Vitamins.work(production);   // TODO 2: the shelter's scurvy
            }

            @Override public void assign(String id, String activity) {
                if (!id.startsWith("person:")) return;
                Population.Person p = roster.pop.person(id.substring(7));
                if (p != null) { p.activity = activity.isEmpty() ? "Idling" : activity; roster.save(); }
            }
        };
    }

    @Override
    public void onEnable() {
        store = new Store(getDataFolder().toPath());
        zones = new Zones(getDataFolder().toPath());
        anomalies = new Anomalies(this);
        saves = new Saves(this);
        base = new Base(getDataFolder().toPath());
        Travel.load(getDataFolder().toPath());   // part 9d: the world map's travel and its encounter roll
        Reputation.clock = () -> getServer().getOnlinePlayers().stream().mapToInt(q -> character(q).day()).max().orElse(0);
        Log.away = r -> getServer().getScheduler().runTaskAsynchronously(this, r);
        Log.home = r -> getServer().getScheduler().runTask(this, r);
        Log.dir = getDataFolder().toPath().resolve("log");   // the 236th: what the players did, a file a day
        Reputation.load(getDataFolder().toPath());   // TODO 53: one number a faction toward the players (12-04 (11))
        Diplomacy.load(getDataFolder().toPath());    // the society's stage 5: between factions (`06c`)
        Diplomacy.clock = () -> (int) Math.floor(roster.pop.worldHours / 24);
        Diplomacy.us = () -> Society.power(roster.pop, this::armed);
        Diplomacy.marshal = () -> skillOf(roster.pop.offices.get("Guard Captain"), "Leadership");
        Diplomacy.ourRadio = () -> production != null && production.radioKm() > 0;   // the 138th's station working: our radio hears and tells
        Diplomacy.schemes = () -> roster.pop.schemes;
        Abroad.population = () -> roster.pop;          // stage 6b: a world group won over, a deed to a class
        Abroad.ourInterest = this::interests;
        Dears.all = () -> org.bukkit.Bukkit.getOnlinePlayers().stream().map(this::character).toList();
        Joining.door = () -> production != null && !production.prologue;
        Joining.spare = () -> production == null ? 0 : production.powerCap() - production.powerUsed;
        Joining.draw = () -> Menus.everyone().stream().anyMatch(w -> w.c().hasPerk("Magnetic Personality")) ? 1.25 : 1;
        Joining.goes = (g, n) -> { List<String> ids = new ArrayList<>(); for (int k = g.heads; k > g.heads - n && k >= 1; k--) ids.add(Population.headId(g.name, k)); removeHeads(ids); };
        Diplomacy.ourLoyalty = (d, why) -> {
            for (Population.Group g : roster.pop.groups) if (g.faction.isEmpty()) Society.add(g.loyaltyLines, "", why, d, Society.SWAY_DAYS, roster.pop.worldHours);
            roster.save();
            return "our groups " + Diplomacy.sign(d) + " loyalty for 3 months (" + why + ")";
        };
        ShelterYear.load(getDataFolder().toPath());   // TODO 120: the prologue's events
        ShelterAi.load(getDataFolder().toPath());     // TODO 119: the shelter's AI
        BaseAi.load(getDataFolder().toPath());        // TODO 295: the base's own
        ShelterPeople.load(getDataFolder().toPath()); // TODO 118: who leads the shelter
        Lessons.load(getDataFolder().toPath());   // TODO 301
        ShelterStory.load(getDataFolder().toPath());  // TODO 288: its year as one story
        Venereal.load(getDataFolder().toPath());      // the 187th: the towns our people stopped at
        Venereal.arrivals = this::arrivals;
        Venereal.deaths = this::diseaseDeaths;
        Crews.load(getDataFolder().toPath());    // TODO 95: the crews sent out from the base
        Caravans.load(getDataFolder().toPath()); // TODO 113: the trade routes
        Tribute.load(getDataFolder().toPath()); // 34th: tribute, threats, protection
        Locks.load(getDataFolder().toPath());   // TODO 136: the locked gun cabinets found
        Raids.load(getDataFolder().toPath());   // TODO 280: who comes at the base, and where it is
        Quests.load(getDataFolder().toPath());   // TODO 94: the hidden quests (their private quests.json)
        Drift.load(getDataFolder().toPath());   // the 285th
        getLogger().info(Cos.load(getDataFolder().toPath()));   // TODO 97: the CoS shop's options (the private cos.json)
        production = Production.load(getDataFolder().toPath());
        Diseases.home = production;   // A1b: the latrines and beds in the household chances
        base.knownMaker = production::makesNamed;   // 0.60.0: a named item is open when a recipe the base knows makes it
        base.researched = k -> Research.opensDesign(production, k);   // OPEN 78 (RULED 12-07 (3)): a design card done opens its designs
        Quests.base = base;                                            // 12-07 (3): a quest's stage locks or opens the base's items
        Items.KEY = new org.bukkit.NamespacedKey(this, "fo_thing");
        Units.KEY = new org.bukkit.NamespacedKey(this, "fo_units");   // A9: the split a carried thing was made in
        migrateUnits();   // A9: the base, the production, the caravans, the warehouses and the crews, once into today's units
        Items.NPC = new org.bukkit.NamespacedKey(this, "fo_npc");
        Npcs.SIDE = new org.bukkit.NamespacedKey(this, "fo_side");     // the GM's NPC tools (Marek 11-24)
        Npcs.FOLLOW = new org.bukkit.NamespacedKey(this, "fo_follow");
        Items.COND = new org.bukkit.NamespacedKey(this, "fo_cond");
        Items.COS = new org.bukkit.NamespacedKey(this, "fo_cos");   // TODO 98: a CoS weapon's option
        CosWear.KEY = new org.bukkit.NamespacedKey(this, "fo_coswear");   // TODO 52: a worn thing's name
        Cos.ACC_KEY = new org.bukkit.NamespacedKey(this, "fo_cosacc");   // TODO 98: a CoS accessory taken off its weapon
        Items.QUALITY = new org.bukkit.NamespacedKey(this, "fo_quality");   // RULED 12-04 (4): assembled from better parts
        Items.CHARGE = new org.bukkit.NamespacedKey(this, "fo_charge");   // TODO 28: a drone's battery
        Items.UP = new org.bukkit.NamespacedKey(this, "fo_droneup");      // TODO 28: the figure its controller flies, in a fight
        Accessories.KEY = new org.bukkit.NamespacedKey(this, "fo_acc");   // 05d §5: the accessories on a weapon
        Items.FIT = new org.bukkit.NamespacedKey(this, "fo_fit");
        Items.MARK = new org.bukkit.NamespacedKey(this, "fo_mark");   // the 171st: a faction's mark on a piece (its trim)
        Menus.pl = this;
        FightSchool.pl = this;
        hud = new Hud(this);
        battle = new Battle(this);
        ravens = new Ravens(this);
        getServer().getScheduler().runTaskTimer(this, ravens::draw, 20L, 2L);   // TODO 77: the flocks circling (the look: real time)
        bats = new Bats(this);
        getLogger().info(bats.load(getDataFolder().toPath()));   // TODO 77: the bats' roosts under Jihlava (underground.json)
        elevators = new Elevators(this);
        getLogger().info(elevators.load(getDataFolder().toPath()));   // TODO 256: the city houses' elevators (elevators.json)
        getServer().getPluginManager().registerEvents(elevators, this);
        gang = new Gang(this);
        getLogger().info(gang.load(getDataFolder().toPath()));   // 12-04: the cellar gang's gates and people under Jihlava
        getLogger().info(anomalies.loadFields(getDataFolder().toPath()));   // 12-05 (2): the map's own anomaly fields
        getServer().getScheduler().runTaskTimer(this, gang::draw, 40L, 20L);   // their figures where a player is near
        getServer().getScheduler().runTaskTimer(this, Drift::tick, 20L, 10L);   // the 284th: the gap in the old drift
        getServer().getScheduler().runTaskLater(this, Drift::shape, 40L);
        getServer().getScheduler().runTaskTimer(this, () -> Npcs.tick(this), 20L, 10L);   // the GM's followers walk after their leader
        roster = new Roster(this);
        Joining.oldSaves(roster.pop);   // the 232nd: slaves at work from before the law on them
        if (!Calendar.on()) {   // question 228: a new game's date, an older save's by the season its GM had set
            Calendar.begin((long) Math.floor(roster.pop.worldHours / 24), java.nio.file.Files.isRegularFile(getDataFolder().toPath().resolve("travel.json")));
            Travel.save();
        }
        Weather.begin();   // TODO 23
        Calendar.tick((long) Math.floor(roster.pop.worldHours / 24));
        foldHeads();   // TODO 65: the groups as one row each, once
        for (String n : List.of("npc", "pop", "group", "xp")) { var cmd = getCommand(n); if (cmd != null) cmd.setExecutor(roster); }
        var cosCmd = getCommand("cos");   // TODO 97: the GM grants the CoS shop's options
        if (cosCmd != null) cosCmd.setExecutor((s, c, l, a) -> { Log.send(s, Cos.command(this, s, a)); return true; });
        var chestCmd = getCommand("chest");   // TODO 110: the NPC places' chests (GM)
        if (chestCmd != null) chestCmd.setExecutor((s, c, l, a) -> { Log.send(s, s instanceof Player p ? chests.command(p, a) : "Players only."); return true; });
        var achCmd = getCommand("achievement");   // TODO 102: a character linked to his player's achievements (GM)
        if (achCmd != null) achCmd.setExecutor((s, c, l, a) -> { Log.send(s, Achievements.command(this, a)); return true; });
        var campCmd = getCommand("camp");   // TODO 110 (18th): the camps and the bases' prepared sites (GM)
        if (campCmd != null) campCmd.setExecutor((s, c, l, a) -> { Log.send(s, s instanceof Player p ? Camps.command(this, p, a) : "Players only."); return true; });
        var gmCmd = getCommand("gm");
        if (gmCmd != null) gmCmd.setExecutor((s, c, l, a) -> {
            if (!(s instanceof Player p)) { Log.send(s, "Players only."); return true; }
            String ses = Achievements.session(this, p, java.time.LocalDate.now(java.time.ZoneId.of("Europe/Prague")));   // 21st: the day we play
            if (!ses.isEmpty()) Log.send(p, net.kyori.adventure.text.Component.text(ses, net.kyori.adventure.text.format.NamedTextColor.LIGHT_PURPLE));
            Menus.gm(p);
            return true;
        });
        var sndCmd = getCommand("sounds");
        if (sndCmd != null) sndCmd.setExecutor((s, c, l, a) -> { Log.send(s, s instanceof Player p ? soundsCommand(p, a) : "Players only."); return true; });
        var creCmd = getCommand("creature");
        if (creCmd != null) creCmd.setExecutor((s, c, l, a) -> { Log.send(s, s instanceof Player p ? Creatures.command(p, a) : "Players only."); return true; });
        var anCmd = getCommand("anomaly");   // 09c (round 9): the anomalies, their artifacts, the nut and the detector (GMs)
        if (anCmd != null) anCmd.setExecutor((s, c, l, a) -> { Log.send(s, s instanceof Player p ? Menus.anomalyCommand(p, a) : "Players only."); return true; });
        var rainCmd = getCommand("blackrain");   // the Black Rain, the surge (round 9; GMs)
        if (rainCmd != null) rainCmd.setExecutor((s, c, l, a) -> { Log.send(s, s instanceof Player p ? Menus.rainCommand(p, a) : "Players only."); return true; });
        var travelCmd = getCommand("travel");   // part 9d (11-23): the party's journey on the world map, a roll every 4 hours
        if (travelCmd != null) travelCmd.setExecutor((s, c, l, a) -> {
            if (!(s instanceof Player p)) { Log.send(s, "Players only."); return true; }
            String r = Travel.command(this, p, a);
            if (r != null) Menus.say(p, r);
            return true;
        });
        var mapsCmd = getCommand("maps");
        if (mapsCmd != null) mapsCmd.setExecutor((s, c, l, a) -> { Log.send(s, Maps.command(s, a)); return true; });
        var gameCmd = getCommand("game");   // round 11: save and load a character with its inventory, leave the game and come back
        if (gameCmd != null) gameCmd.setExecutor((s, c, l, a) -> { Log.send(s, s instanceof Player p ? saves.command(p, a) : "Players only."); return true; });
        var packCmd = getCommand("pack");
        if (packCmd != null) packCmd.setExecutor((s, c, l, a) -> { Log.send(s, s instanceof Player p ? packCommand(p, a) : "Players only."); return true; });
        saveDefaultConfig();
        // TODO 93: the people's skins only while every player must have our pack (a url set and required)
        Arena.skinsOn = packRequired(getConfig());
        GeneSkins.load(getDataFolder().toPath(), getConfig());   // TODO 273, 276: the look he made, with his genes on it
        Figure.load(getDataFolder().toPath());
        Items.drawingsOn = Arena.skinsOn;   // TODO 93: our drawings of the pieces, the same condition
        for (Player p : getServer().getOnlinePlayers()) Items.ensurePipBoy(p);
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getPluginManager().registerEvents(battle, this);
        getServer().getPluginManager().registerEvents(new Places(this), this);   // TODO 74: the jumps between the map levels
        dream = new Dream(this);
        getServer().getPluginManager().registerEvents(dream, this);
        storage = new Storage(this);
        getServer().getPluginManager().registerEvents(storage, this);
        chests = new Chests(this);
        getServer().getPluginManager().registerEvents(chests, this);
        getServer().getPluginManager().registerEvents(new ShelterAi(this), this);   // TODO 119: the shelter's locked doors
        barter = new Barter(this);
        Achievements.loadSessions(this);   // the sessions played (the Death Spell's count, 21st)
        getServer().getPluginManager().registerEvents(barter, this);
        possess = new Possess(this);
        getServer().getPluginManager().registerEvents(possess, this);
        getServer().getScheduler().runTaskTimer(this, possess::tick, 1L, 1L);   // the held figure goes where the GM goes
        getServer().getScheduler().runTaskTimer(this, hud::tick, 20L, 20L);
        getServer().getScheduler().runTaskTimer(this, () -> GeneLooks.tick(this), 20L, 1L);   // TODO 273: what of a gene is seen
        getServer().getPluginManager().registerEvents(new Log(), this);
        getServer().getScheduler().runTaskTimer(this, Log::flush, 100L, 100L);
        getServer().getScheduler().runTaskTimer(this, () -> Capers.second(this), 40L, 20L);   // the 236th: the kayaks, the gun that goes off by itself
        Arena.warm(this);   // 0.342.0: the first fight waits for no ground; made before anybody can join (0.343.0: a world made later works through everybody's messages first)
        Union.clear(Travel.map);   // the 242nd: the land its order has reached, as the map file knows nothing of it; last, for it asks what day it is
        getServer().getScheduler().runTaskTimer(this, this::saveAll, 1200L, 1200L);   // every minute
    }

    @Override
    public void onDisable() {
        GeneLooks.clear(this);
        if (possess != null) for (java.util.UUID g : new java.util.ArrayList<>(Possess.byGm.keySet())) { Player gm = getServer().getPlayer(g); if (gm != null) possess.leave(gm); }
        for (Player q : getServer().getOnlinePlayers()) Drift.back(q);
        battle.stopAll(); anomalies.clearAllFigures(); if (ravens != null) ravens.clear(); if (gang != null) gang.clear(); saveAll(); Log.flush(); }

    /** /sounds: Fallout 2's sounds (the player's own private pack) or Minecraft's, a man's or a woman's body, a test, the list. */
    String soundsCommand(Player p, String[] a) {
        Character c = character(p);
        String arg = a.length == 0 ? "" : a[0].toLowerCase(java.util.Locale.ROOT);
        switch (arg) {
            case "fallout2" -> { c.fallout2Sounds = true; Sfx.to(p, "combat.start");
                return "Fallout 2's sounds (they need the Fallout 2 sound pack in your resource packs; silence means it is missing: /sounds minecraft)."; }
            case "minecraft" -> { c.fallout2Sounds = false; Sfx.f2Loaded.remove(p.getUniqueId()); Sfx.to(p, "combat.start"); return "Minecraft's own sounds."; }
            case "female", "male" -> { c.female = arg.equals("female"); Sfx.to(p, Sfx.body("hurt", c.female)); return "Your body's sounds: a " + (c.female ? "woman" : "man") + "'s."; }
            case "test" -> {
                if (a.length < 2 || !Sfx.ROWS.containsKey(a[1])) return "/sounds test <key>: /sounds list";
                Sfx.to(p, a[1]);
                return a[1] + ": " + Sfx.row(a[1]).what() + " (" + Sfx.name(p, a[1]) + ")";
            }
            case "list" -> { return "Sounds: " + String.join(", ", Sfx.ROWS.keySet()); }
            case "narrator" -> {
                if (a.length > 1) c.narrator = !a[1].equalsIgnoreCase("off");
                if (Narrator.on(p) && a.length > 1) Narrator.say(p.getLocation(), "crit.groin", c.female);
                return "The narrator's comments on crits and fumbles: " + (Narrator.on(p) ? "ON (heard with the Falloutak pack, read by everyone)" : "OFF")
                        + ". /sounds narrator on | off";
            }
            default -> { return "Your sounds: " + (Sfx.f2(p) ? "Fallout 2's" : "Minecraft's") + ", a " + (c.female ? "woman" : "man") + "'s body, the narrator "
                    + (Narrator.on(p) ? "on" : "off") + ". /sounds fallout2 | minecraft | female | male | narrator on|off | test <key> | list"; }
        }
    }

    static final UUID PACK_ID = UUID.nameUUIDFromBytes("falloutak:public-pack".getBytes(java.nio.charset.StandardCharsets.UTF_8));
    static final UUID F2_PACK_ID = UUID.nameUUIDFromBytes("falloutak:fallout2-pack".getBytes(java.nio.charset.StandardCharsets.UTF_8));

    /** Every player must have our pack: its url set and `resource-pack.required` (TODO 93: the people's skins are in it). */
    static boolean packRequired(org.bukkit.configuration.Configuration c) {
        String url = c.getString("resource-pack.url", "");
        return url != null && !url.isBlank() && c.getBoolean("resource-pack.required", false);
    }

    /** The packs in the config (the public one from the GitHub release, the private Fallout 2 one if set), sent on joining. */
    void sendPacks(Player p) {
        sendPack(p, PACK_ID, getConfig().getString("resource-pack.url", ""), getConfig().getString("resource-pack.sha1", ""),
                getConfig().getString("resource-pack.prompt", ""), getConfig().getBoolean("resource-pack.required", false));
        sendPack(p, F2_PACK_ID, getConfig().getString("fallout2-pack.url", ""), getConfig().getString("fallout2-pack.sha1", ""), "", false);
    }

    private void sendPack(Player p, UUID id, String url, String sha1, String prompt, boolean required) {
        if (url == null || url.isBlank()) return;
        byte[] hash = sha1 == null || !sha1.matches("[0-9a-fA-F]{40}") ? null : java.util.HexFormat.of().parseHex(sha1);
        Battle.cosmetic(() -> p.addResourcePack(id, url, hash, prompt == null || prompt.isBlank() ? null : prompt, required));
    }

    /** TODO 22 (0.121.0): our items' durability is their condition, kept by the plugin: vanilla wear never touches it. */
    @EventHandler(ignoreCancelled = true)
    public void onItemWear(org.bukkit.event.player.PlayerItemDamageEvent e) {
        if (Items.id(e.getItem()) != null) e.setCancelled(true);
    }

    @EventHandler
    public void onPackStatus(org.bukkit.event.player.PlayerResourcePackStatusEvent e) {
        if (PACK_ID.equals(e.getID())) {   // the public pack: the Pip-Boy pictures in the sheet
            if (e.getStatus() == org.bukkit.event.player.PlayerResourcePackStatusEvent.Status.SUCCESSFULLY_LOADED) Icons.packLoaded.add(e.getPlayer().getUniqueId());
            else if (e.getStatus() != org.bukkit.event.player.PlayerResourcePackStatusEvent.Status.ACCEPTED
                    && e.getStatus() != org.bukkit.event.player.PlayerResourcePackStatusEvent.Status.DOWNLOADED) Icons.packLoaded.remove(e.getPlayer().getUniqueId());
            return;
        }
        if (!F2_PACK_ID.equals(e.getID())) return;
        if (e.getStatus() == org.bukkit.event.player.PlayerResourcePackStatusEvent.Status.SUCCESSFULLY_LOADED) Sfx.f2Loaded.add(e.getPlayer().getUniqueId());
        else if (e.getStatus() != org.bukkit.event.player.PlayerResourcePackStatusEvent.Status.ACCEPTED
                && e.getStatus() != org.bukkit.event.player.PlayerResourcePackStatusEvent.Status.DOWNLOADED) Sfx.f2Loaded.remove(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onWorld(org.bukkit.event.world.WorldLoadEvent e) { Drift.loaded(e.getWorld()); }

    @EventHandler
    public void onQuitSounds(org.bukkit.event.player.PlayerQuitEvent e) {
        GeneLooks.left(e.getPlayer().getUniqueId());
        Sfx.f2Loaded.remove(e.getPlayer().getUniqueId());
        Icons.packLoaded.remove(e.getPlayer().getUniqueId());
    }

    /** /pack on|off|auto: the Pip-Boy pictures for a player who has the Falloutak pack by hand (or does not want them). */
    String packCommand(Player p, String[] a) {
        Character c = character(p);
        String arg = a.length == 0 ? "" : a[0].toLowerCase(java.util.Locale.ROOT);
        switch (arg) {
            case "on" -> c.pictures = true;
            case "off" -> c.pictures = false;
            case "auto" -> c.pictures = null;
            default -> { }
        }
        return "The Falloutak pack (Pip-Boy pictures, free sounds): " + (Icons.hasPack(p, c) ? "ON" : "OFF")
                + (c.pictures == null ? " (automatic: the server's pack " + (Icons.packLoaded.contains(p.getUniqueId()) ? "is" : "is not") + " loaded)" : " (your choice)")
                + ". /pack on | off | auto";
    }

    /** The player's character: loaded from the store on first use, else the sample. */
    Character character(Player p) {
        return characters.computeIfAbsent(p.getUniqueId(), u -> {
            Character c = store.load(u);
            if (c != null) c.migrate();
            if (c != null) Achievements.sync(c);   // TODO 114: his fixed [A] picks as effects
            return c != null ? c : Character.sample(p.getName());
        });
    }

    void save(UUID u) {
        Character c = characters.get(u);
        if (c == null) return;
        String npc = roster != null ? roster.editing.get(u) : null;
        try {
            if (Locals.is(u)) { store.save(u, Locals.own(u)); return; }   // TODO 282: he plays one of the base's people: only his own character is his file
            if (npc != null) {   // a GM editing an NPC: the NPC to its file, his own character to his
                store.saveNpc(npc, c);
                Character mine = roster.own.get(u);
                if (mine != null) store.save(u, mine);
            } else store.save(u, c);
        } catch (java.io.IOException e) { getLogger().warning("could not save " + u + ": " + e); }
    }

    void saveAll() {
        for (UUID u : characters.keySet()) save(u);
        for (String n : npcs.keySet()) saveNpc(n);
    }

    /** An NPC's statblock (cached), or null. */
    Character npc(String name) {
        Character c = npcs.get(name);
        if (c == null) { c = store.loadNpc(name); if (c != null) { c.migrate(); npcs.put(name, c); } }
        return c;
    }

    void saveNpc(String name) {
        Character c = npcs.get(name);
        if (c == null) return;
        try { store.saveNpc(name, c); } catch (java.io.IOException e) { getLogger().warning("could not save NPC " + name + ": " + e); }
    }

    /**
     * A figurant for testing actions on NPCs (Marek 11-16: *"I will need some figurant to test this on"*): a villager that stands
     * still and cannot be hurt by Minecraft, carrying its statblock's name; its statblock (a character of the template) is kept as
     * /npc <name>. An existing statblock of that name is reused.
     */
    String spawnFigurant(org.bukkit.Location at, String name, String template) {
        Character c = npc(name);
        boolean fresh = c == null;
        if (fresh) { c = Character.blank(name, template); npcs.put(name, c); saveNpc(name); }
        at.getWorld().spawn(at, org.bukkit.entity.Villager.class, v -> {
            v.setAI(false);
            v.setInvulnerable(true);
            v.setSilent(true);
            Battle.cosmetic(() -> v.setPersistent(true));
            Battle.cosmetic(() -> v.setRemoveWhenFarAway(false));
            v.customName(Component.text(name, NamedTextColor.GOLD));
            v.setCustomNameVisible(true);
            v.getPersistentDataContainer().set(Items.NPC, org.bukkit.persistence.PersistentDataType.STRING, name);
        });
        return "Figurant " + name + " (" + c.template + (fresh ? ", a new statblock" : ", its statblock reused") + ") stands here: right-click it.";
    }

    @org.bukkit.event.EventHandler
    public void onQuit(org.bukkit.event.player.PlayerQuitEvent e) {
        if (battle.inBattle(e.getPlayer())) battle.stop(e.getPlayer());   // a battle map sends him back first
        if (Places.road.contains(e.getPlayer().getUniqueId())) MapView.land(e.getPlayer());   // TODO 74: back over the banner as he joins again
        else if (MapView.viewing(e.getPlayer())) MapView.back(e.getPlayer());
        Drift.back(e.getPlayer());   // the 284th
        Locals.back(this, e.getPlayer(), false);   // TODO 282: his own pack and character before they are saved
        roster.done(e.getPlayer().getUniqueId());
        save(e.getPlayer().getUniqueId());
        characters.remove(e.getPlayer().getUniqueId());
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) { Log.send(sender, "Players only."); return true; }
        Character c = character(p);
        String a = args.length > 0 ? args[0].toLowerCase(Locale.ROOT) : "";
        switch (a) {
            case "" -> SheetView.open(p, c, SheetView.Page.OVERVIEW);
            case "actions", "a" -> Menus.actions(p);
            case "create" -> Menus.startCreation(p, c);   // also the Actions menu's New character (TODO 33)
            case "spend" -> Forms.spend(p, this, c);
            case "hud" -> toggle(p, hud.showAll, "the sidebar shows all nine stats", "the sidebar shows only the stats past stage 0");
            case "demo" -> toggle(p, hud.demo, "demo clock ON: one second = one game hour (rads +25 an hour here)", "demo clock OFF");
            case "hit" -> Log.send(p, Component.text(Hud.hit(c, args.length > 1 ? Integer.parseInt(args[1]) : 10,
                    args.length > 2 ? args[2].toLowerCase(Locale.ROOT) : ""), NamedTextColor.RED));
            case "firstaid", "bandage" -> Log.send(p, Component.text(battle.firstAid(p, c), NamedTextColor.GREEN));
            case "repair" -> Log.send(p, Component.text(battle.repair(p, c), NamedTextColor.GREEN));
            case "fit" -> say(p, Accessories.command(p, c, args));   // 05d §5: the accessories
            case "trap" -> say(p, battle.setTrap(p, c, args));   // 05d §7c: set a trap in a fight
            case "pavise" -> say(p, battle.pavise(p, c));   // 05c §11: the standing shield set down, or taken up
            case "legs" -> {
                c.brokenLegs = Math.max(0, Math.min(2, args.length > 1 ? Integer.parseInt(args[1]) : 0));
                Log.send(p, Component.text("broken legs: " + c.brokenLegs + " (movement " + Txt.f(Rules.stepAp(0, c.brokenLegs, c.has("Brittle Bones")))
                        + " AP a block standing)", NamedTextColor.YELLOW));
            }
            case "battle" -> { if (battle.inBattle(p)) battle.stop(p); else battle.start(p, c); }
            case "rounds" -> say(p, battle.inBattle(p) ? battle.roundsOff(p, c) : battle.roundsOn(p, c));   // round 11: the player's own rounds
            case "implant", "implants" -> say(p, Part3.implant(c, args));
            case "surgery" -> say(p, Part3.surgery(c, args, rnd));
            case "transplant", "graft" -> say(p, Part3.transplant(c, args, rnd));
            case "disease", "diseases" -> say(p, Diseases.command(c, args, rnd));
            case "poison" -> say(p, Poison.command(c, args, rnd));   // 04d §1 (0.117.0)
            case "wound", "wounds" -> say(p, Wounds.command(c, args, rnd));   // 04c §2 (0.119.0)
            case "condition", "conditions" -> say(p, Conditions.command(c, args));
            case "revive" -> say(p, Part3.revive(c, args, rnd));
            case "dose", "chem", "chems" -> say(p, Part3.dose(c, args, rnd));
            case "mutate" -> say(p, Part3.mutate(c, args, rnd));
            case "limb" -> say(p, Part3.limb(c, args));
            case "wait" -> {   // the stages of a chem, to test: N game hours at once
                int h = args.length > 1 ? Math.max(1, Math.min(24 * 400, Integer.parseInt(args[1]))) : 1;
                for (int i = 0; i < h; i++) Hud.hour(c);
                say(p, h + " game hour(s) passed: " + Part3.timed(c));
            }
            case "reset" -> {
                battle.stop(p);
                hud.showAll.remove(p.getUniqueId());
                characters.put(p.getUniqueId(), Character.sample(p.getName()));
                hud.demo.remove(p.getUniqueId());
                Log.send(p, Component.text("The sample character is back.", NamedTextColor.GREEN));
            }
            default -> {
                for (SheetView.Page pg : SheetView.Page.values())
                    if (pg.name().toLowerCase(Locale.ROOT).startsWith(a)) { SheetView.open(p, c, pg); return true; }
                Log.send(p, Component.text("The Pip-Boy (right click) opens your actions; right-click someone to act on him; the GM: /gm. "
                        + "/sheet [overview|skills|weapons|traits|body|survival|combat|achievements] · actions · create · spend · hud · demo · hit <n> [crit|stab] · firstaid · repair · trap [name] · pavise · legs <0-2> · battle · reset"
                        + " · implant · surgery · revive · dose · wait <hours> · mutate <rads> · limb", NamedTextColor.GRAY));
            }
        }
        return true;
    }

    final Random rnd = new Random();

    private static void say(Player p, String text) {
        for (String line : text.split("\n")) Log.send(p, Component.text(line, line.startsWith("!") ? NamedTextColor.RED : NamedTextColor.YELLOW));
    }

    /**
     * Falls (03b §2d, RULED 11-16: *"your idea sounds better than MC, accepted"*): 1d6 per 3 blocks beyond the first 3, an Athletics
     * roll (d100 at most Athletics) halves it, the catfolk takes half; Minecraft's own fall damage is cancelled for a character.
     */
    @EventHandler(ignoreCancelled = true)
    public void onFall(org.bukkit.event.entity.EntityDamageEvent e) {
        if (e.getCause() != org.bukkit.event.entity.EntityDamageEvent.DamageCause.FALL || !(e.getEntity() instanceof Player p)) return;
        Character c = characters.get(p.getUniqueId());
        if (c == null) return;
        e.setCancelled(true);
        double blocks = p.getFallDistance() > 0 ? p.getFallDistance() : e.getDamage() + 3;
        String r = Part3.fall(c, blocks, rnd);
        if (r != null) Log.send(p, Component.text(r, NamedTextColor.RED));
    }

    /**
     * Drowning (03b §3c, RULED 11-18): Oxygen replaces Minecraft's own air for a character, as falls replaced its fall damage; under
     * water Oxygen falls 1 a round of GAME time (a fight's rounds, the GM's clock), never real time.
     */
    @EventHandler(ignoreCancelled = true)
    public void onDrown(org.bukkit.event.entity.EntityDamageEvent e) {
        if (e.getCause() != org.bukkit.event.entity.EntityDamageEvent.DamageCause.DROWNING || !(e.getEntity() instanceof Player p)) return;
        if (characters.containsKey(p.getUniqueId())) e.setCancelled(true);
    }

    /** TODO 77: a thorn bush scratches by our rule ({@link Overgrowth#tears}), never by Minecraft's. */
    @EventHandler(ignoreCancelled = true)
    public void onThorns(org.bukkit.event.entity.EntityDamageEvent e) {
        if (e.getCause() == org.bukkit.event.entity.EntityDamageEvent.DamageCause.CONTACT && e.getEntity() instanceof Player p && characters.containsKey(p.getUniqueId())) e.setCancelled(true);
    }

    private void toggle(Player p, Set<UUID> set, String on, String off) {
        if (!set.add(p.getUniqueId())) set.remove(p.getUniqueId());
        if (set.contains(p.getUniqueId())) {
            if (set == hud.demo) character(p).locationRads = 25;
            Log.send(p, Component.text(on, NamedTextColor.GREEN));
        } else {
            if (set == hud.demo) character(p).locationRads = 0;
            Log.send(p, Component.text(off, NamedTextColor.GRAY));
        }
    }

    // ------------------------------------------------------------------ the menus' ways in (Marek 11-16: no commands to remember)
    @EventHandler
    public void onJoin(org.bukkit.event.player.PlayerJoinEvent e) { Locals.recover(e.getPlayer()); Items.ensurePipBoy(e.getPlayer()); Items.redraw(e.getPlayer()); sendPacks(e.getPlayer()); unitsOf(e.getPlayer()); Asks.deliver(e.getPlayer()); }

    /** A9 (the 115th): a player's things made before a split into today's units (the pack and the ender chest; what overflows at his feet). */
    void unitsOf(org.bukkit.entity.Player p) {
        for (org.bukkit.inventory.ItemStack it : Units.convert(p.getInventory())) p.getWorld().dropItem(p.getLocation(), it);
        for (org.bukkit.inventory.ItemStack it : Units.convert(p.getEnderChest())) p.getWorld().dropItem(p.getLocation(), it);
    }

    /** A9 (the 115th): the saved state into today's finer units, ONCE (units.json beside it holds the split it was last saved in; none:
     *  before A9, every row at 1). */
    /** TODO 65: the workers' ids in use: in a building's crew (or leading its job), a crew out, a caravan. */
    java.util.Set<String> takenWorkers() {
        java.util.Set<String> s = new java.util.HashSet<>();
        if (production != null) for (Production.Building b : production.buildings) {
            s.addAll(b.crew);
            if (b.job != null && b.job.lead != null && !b.job.lead.isEmpty()) s.add(b.job.lead);
        }
        for (Crews.Crew c : Crews.crews) s.addAll(c.members);
        for (Caravans.Trip t : Caravans.trips) s.addAll(t.members);
        return s;
    }

    /** TODO 65: each group's heads in the buildings' crews (their work XP, `06` §2.1). */
    Map<String, Integer> producingHeads() {
        Map<String, Integer> m = new HashMap<>();
        if (production == null) return m;
        for (Production.Building b : production.buildings) for (String id : b.crew) if (Population.isHead(id)) {
            Population.Group g = roster.pop.group(Population.headGroup(id));
            if (g != null) m.merge(g.name, 1, Integer::sum);
        }
        return m;
    }

    /** TODO 120: a day of the shelter year; the players hear the "* " lines, the GM all of them. */
    List<String> shelterDay(long day) {
        List<String> l = new ArrayList<>(ShelterYear.day(shelterWorld(), day, rnd)), part;
        ShelterStory.write(this, ShelterStory.INSIDE, l);   // TODO 288: each into its chapter of the journal
        for (String s : l) { int i = s.indexOf(", unmet: "); if (s.startsWith("* ") && i > 0) ShelterPeople.unmet(this, s.substring(2, i)); }
        l.addAll(part = ShelterAi.day(production, day));   // TODO 119
        if (day > ShelterAi.YEAR) ShelterStory.write(this, ShelterStory.DOOR, part);   // its weekly warnings are no news
        l.addAll(part = ShelterPeople.day(this, day));     // TODO 118
        ShelterStory.write(this, ShelterStory.LEADS, part);
        l.addAll(part = Vitamins.news(this));              // TODO 2
        ShelterStory.write(this, ShelterStory.INSIDE, part);
        tellShelter(l);
        ShelterYear.save();
        ShelterAi.save();
        ShelterPeople.save();
        return l;
    }

    void tellShelter(List<String> lines) {
        for (String s : lines) if (s.startsWith("* ")) for (Player p : org.bukkit.Bukkit.getOnlinePlayers()) Log.send(p, net.kyori.adventure.text.Component.text(s.substring(2), net.kyori.adventure.text.format.NamedTextColor.GOLD));
    }

    ShelterYear.World shelterWorld() {
        return new ShelterYear.World() {
            @Override public Production production() { return production; }
            @Override public Population pop() { return roster.pop; }
            @Override public Base base() { return base; }
            @Override public Character statblock(String group) { return roster.statblock(group); }
            @Override public List<Character> here() { return Menus.everyone().stream().map(Menus.Who::c).filter(c -> !c.outside && !c.dead).toList(); }
            @Override public void die(String headId) { removeHead(headId); }
            @Override public boolean winter() { return Math.floorMod(Travel.season, 4) == 0; }
            @Override public boolean holiday() { return ShelterYear.HOLIDAYS.contains(Prologue.day(FalloutakPlugin.this)); }
            @Override public boolean digging() { return production != null && production.digging(); }   // the 188th (TODO 207)
            @Override public void secret(String s) { Menus.tellGm("shelter: " + s); }
        };
    }

    /** The 187th: a town with its people and its house as they are today, its law its power's; null off the map. */
    Venereal.Town townHouse(String town) {
        if (Travel.map == null || Travel.map.place(town) == null) return null;
        String power = Warehouses.lawAt(town);
        Diplomacy.FactionSystem sy = power == null ? null : Diplomacy.st.systems.getOrDefault("patrol:" + power, Diplomacy.st.systems.get(power));
        String law = Venereal.townLaw(sy);
        return Venereal.town(Venereal.towns, town, Barter.people(town), law, (long) Math.floor(roster.pop.worldHours / 24), Math.round(365 * Travel.years()), rnd);
    }

    /** The 187th: a caravan's evening in a town (its stop, and each day of a stall): what its people catch there, from whom, for the GM. */
    void townEvening(Caravans.Trip t, String town) {
        Map<Population.Group, Integer> there = new java.util.LinkedHashMap<>();
        for (String id : t.members) {
            Population.Person q = Population.isHead(id) ? null : roster.pop.person(id);
            Population.Group g = roster.pop.group(Population.isHead(id) ? Population.headGroup(id) : q == null ? "" : q.group);
            if (g != null) there.merge(g, 1, Integer::sum);
        }
        Venereal.Town house = there.isEmpty() ? null : townHouse(town);
        if (house == null) return;
        for (String s : Venereal.evening(town, house, roster.pop, there, t.carried, rnd)) Menus.tellGm(s);
        Venereal.save();
    }

    /** The 187th: people from outside join a group: ill as the town by us is, on day D as Czechia was; in the shelter they bring its colds too. */
    void arrivals(Population.Group g, int n) {
        if (n <= 0) return;
        boolean shelter = production != null && production.prologue;
        WorldMap.Place by = shelter ? null : Crews.home();
        Venereal.Town t = by == null ? null : townHouse(by.name());
        int[] ill = Venereal.join(g, n, t == null ? Venereal.PREWAR : Venereal.share(t), rnd);
        for (int k = 0; k < ill.length; k++) if (ill[k] > 0) Menus.tellGm(ill[k] + " of the " + n + " who joined " + g.name + " came with " + Venereal.say(Venereal.GERMS.get(k).name()));
        if (shelter) ShelterYear.contact();
    }

    /** The 188th: so many of a group died of an illness: off its count, mourned; its named people are the GM's to choose. */
    void diseaseDeaths(Population.Group g, int n) {
        List<String> ids = new ArrayList<>();
        for (int k = g.heads; k > g.heads - n && k >= 1; k--) ids.add(Population.headId(g.name, k));
        removeHeads(ids);
        if (ids.size() < n) Menus.tellGm("! " + g.name + ": " + (n - ids.size()) + " of its named people died of an illness: choose who");
        for (int k = 0; k < n; k++) Society.death(roster.pop, g.name, roster.pop.worldHours);
    }

    /** TODO 65: a worker's id moved (old, new) or dropped (new "") in every list that holds it: the crews, the job leads, the trips. */
    void renameWorker(String old, String neu) {
        java.util.function.UnaryOperator<List<String>> swap = l -> {
            for (int i = l.size() - 1; i >= 0; i--) if (l.get(i).equals(old)) { if (neu.isEmpty()) l.remove(i); else l.set(i, neu); }
            return l;
        };
        if (production != null) for (Production.Building b : production.buildings) {
            swap.apply(b.crew);
            swap.apply(b.crewWas);
            if (b.job != null && old.equals(b.job.lead)) b.job.lead = neu;
        }
        for (Crews.Crew c : Crews.crews) swap.apply(c.members);
        for (Caravans.Trip t : Caravans.trips) swap.apply(t.members);
    }

    /** TODO 65: a head leaves the count (dead, made a PC): the ids stay 1 … heads, the lists follow. */
    boolean removeHead(String id) {
        boolean ok = roster.pop.removeHead(id, this::renameWorker);
        if (ok) { buried(1); roster.save(); production.save(); Crews.save(); Caravans.save(); }
        return ok;
    }

    /** TODO 288: behind the shut door a head gone is a head dead: the shelter's journal counts them. */
    private void buried(int heads) { if (production != null && production.prologue) { ShelterStory.st.dead += heads; ShelterStory.save(); } }

    /** TODO 65: several heads leave at once (a fight's dead): the highest ids first, so each rename moves a living head. */
    void removeHeads(java.util.Collection<String> ids) {
        List<String> l = new ArrayList<>(ids);
        l.sort(java.util.Comparator.comparing(Population::headGroup).thenComparing(Population::headIndex, java.util.Comparator.reverseOrder()));
        int gone = 0;
        for (String id : l) if (roster.pop.removeHead(id, this::renameWorker)) gone++;   // saved once for all: a lost base loses hundreds (0.374.0)
        if (gone > 0) { buried(gone); roster.save(); production.save(); Crews.save(); Caravans.save(); }
    }

    /**
     * The society's stage 2 (`06b` §2-§3): the world's hours {@code before} to now passed: every group of the players' faction with
     * people gets the base's live thoughts and the others' spreading, then a step a day crossed and its weekly roll on a week crossed.
     */
    List<String> societyDays(double before) {
        List<String> out = new ArrayList<>();
        double now = roster.pop.worldHours;
        long days = (long) Math.floor(now / 24) - (long) Math.floor(before / 24);
        if (days > 0) Affairs.day();   // the 255th: a quest's step with a term
        if (days <= 0 || production == null || production.buildings.isEmpty()) return out;
        Society.State s = societyState();
        List<Population.Group> ours = new ArrayList<>();
        for (Population.Group g : roster.pop.groups) if (g.faction.isEmpty() && roster.pop.members(g.name) > 0) ours.add(g);
        for (long d = 1; d <= days; d++) {
            double at = (Math.floor(before / 24) + d) * 24;
            boolean week = Math.floorDiv((long) at, 168L) != Math.floorDiv((long) (at - 24), 168L);
            if (production.prologue) out.addAll(shelterDay(1 + (long) Math.floor(Math.max(0, at - production.prologueStart) / 24)));   // TODO 120
            Quests.shelter(this);   // the 283rd: the side quests that begin by themselves
            List<String> ai = BaseAi.day(production, base, roster.pop, at, rnd);   // TODO 295
            BaseAi.tell(ai);
            BaseAi.save();
            for (String x : ai) out.add(x.startsWith("* ") ? x.substring(2) : x);
            Vitamins.mood(production, ours);   // TODO 2
            List<String> wants = Wants.day(this, ours);   // the 197th
            if (production.prologue) { tellShelter(wants); ShelterStory.write(this, ShelterStory.LEADS, wants); }
            out.addAll(wants);
            List<String> young = Children.day(this, ours, Math.min(now, at));   // TODO 191
            if (production.prologue) { tellShelter(young); ShelterStory.write(this, ShelterStory.INSIDE, young); }
            out.addAll(young);
            politics(ours);   // stage 3: the leader, the government, the offices, the laws
            production.pour(base);   // the mood run: the pubs pour from the store, or the day is dry
            for (Population.Group g : ours) g.resistance = Venereal.resistance(roster.statblock(g.name));   // the 187th
            out.addAll(Venereal.day(production, roster.pop, ours, base, (long) Math.floor(at / 24), rnd));   // the 186th
            Shifts.Services sv = dayServices(s);
            for (Population.Group g : ours) {   // the day (the 182nd): its leisure's line, its nights, the sleep debt
                Character sb = roster.statblock(g.name);
                String m = Shifts.day(g, roster.pop.shift(g.name), sb == null ? 100 : sb.max(Rules.Stat.SLEEP), sv);
                if (m != null) out.add(m);
            }
            for (Population.Group g : ours) { Society.liveMood(g, s); Society.spread(g, ours); }
            for (Population.Group g : ours) out.addAll(Society.day(g, Math.min(now, at), week, rnd));
            for (Population.Group g : ours) out.addAll(Society.ladderDay(roster.pop, g, Math.min(now, at), rnd));   // stage 4: the ladder
            if (week) out.addAll(Society.ladder(roster.pop, ours, cloutNow(), this::interest, this::armed, Math.min(now, at), rnd));
            if (week) out.addAll(schemesWeek(Math.min(now, at)));   // stage 4b: the schemes (06b §8)
            if (week && !production.prologue) out.addAll(defectionWeek(ours, Math.min(now, at)));   // nobody leaves through a shut door; stage 5: a group leaning to another faction (06c §5)
            if (week) out.addAll(subjectsWeek());                            // stage 5: a subject of ours pays (06c §4, the 177th)
            out.addAll(Society.ultimatums(roster.pop, Math.min(now, at)));
            for (Society.Plot p : new ArrayList<>(roster.pop.plots))   // an ultimatum unanswered in 3 days is refused: the coup
                if (p.ultimatum >= 0 && Math.min(now, at) >= p.ultimatum && !p.coupPending) out.addAll(coupOrBattle(p));
        }
        out.addAll(Diplomacy.months(rnd));   // stage 5: the world's factions' month (06c)
        roster.save();
        return out;
    }

    /**
     * Stage 5 (`06c` §5; the 177th): a group whose standing with another faction is 50 over its loyalty leans to it for a week; then it
     * defects if that faction has room (its heads leave; its named people the GM's to move), plots with its backing if that faction is
     * hostile to us, or else lobbies for it and plots.
     */
    List<String> defectionWeek(List<Population.Group> ours, double now) {
        List<Diplomacy.Leaning> todo = new ArrayList<>();
        List<String> out = Diplomacy.defection(roster.pop, ours, now, todo);
        for (Diplomacy.Leaning l : todo) {
            Population.Group g = roster.pop.group(l.group());
            if (g == null) continue;
            if (l.end() == Diplomacy.End.PLOT) { out.addAll(Diplomacy.backPlot(roster.pop, g, l.faction(), Society.power(roster.pop, this::armed))); continue; }
            if (l.end() == Diplomacy.End.LOBBY) { out.addAll(Diplomacy.lobby(roster.pop, g, l.faction(), now)); continue; }
            List<String> ids = new ArrayList<>();
            for (int k = 1; k <= g.heads; k++) ids.add(Population.headId(g.name, k));
            removeHeads(ids);
            g.doing.clear();
            List<String> named = new ArrayList<>();
            for (Population.Person p : roster.pop.people) if (p.group.equals(g.name) && !p.captive && !p.slave && !p.machine) named.add(p.name);
            out.add("! " + g.name + " DEFECTS to " + Diplomacy.name(l.faction()) + ": its " + ids.size() + " heads leave"
                    + (named.isEmpty() ? "" : "; its named people (" + String.join(", ", named) + ") are the GM's to move"));
        }
        roster.save();
        return out;
    }

    /** Stage 5 (`06c` §4; the 177th: *"Subjects' payments - I think this was already covered?"*): a subject of ours pays each week as a
     *  protected town does (`Tribute`): its share of its produce in Food III, by its band. */
    List<String> subjectsWeek() {
        List<String> out = new ArrayList<>();
        for (var e : Diplomacy.payments().entrySet()) {
            if (e.getValue() < 0) { out.add(Diplomacy.name(e.getKey()) + " owes its share, its heads unknown (the GM's number)"); continue; }
            if (e.getValue() > 0 && base != null) base.addUnits("Food", 3, 1, e.getValue());
            out.add(Diplomacy.name(e.getKey()) + " paid " + e.getValue() + " Food III");
        }
        for (Realm.Member m : Realm.st().members) {   // TODO 267: the state's tax
            int t = Realm.tax(m);
            if (t <= 0) continue;
            if (base != null) base.addUnits("Food", 3, 1, t);
            out.add(Diplomacy.name(m.f) + " paid its tax: " + t + " Food III");
        }
        return out;
    }

    /** Stage 3 (`06b` §3-§6): every group's political lines today: its clout, its seat, its interest, the leader's Leadership. */
    void politics(List<Population.Group> ours) {
        Population pop = roster.pop;
        Map<String, Integer> seats = new HashMap<>();
        for (String holder : pop.offices.values()) { String g = groupOf(holder); if (!g.isEmpty()) seats.merge(g, 1, Integer::sum); }
        Map<String, Double> clout = Society.clout(pop, this::armed, seats);
        double lead = skillOf(pop.leader, "Leadership");
        boolean short_ = production != null && production.dayFoodShort > 0.1;
        double most = ShelterPeople.calm(this) ? 0.19 : 1;   // the 194th: with five players each group would be a powerful one from day D
        for (Population.Group g : ours)
        {
            Society.politics(pop, g, lead, Math.min(most, clout.getOrDefault(g.name, 0.0)), seats.containsKey(g.name), interests(g), short_);
            Society.live(g.loyaltyLines, "state", "the state's laws", Realm.ours(interests(g)));   // TODO 267
        }
    }

    /** Today's clout of the players' faction's groups (06b §4). */
    Map<String, Double> cloutNow() {
        Map<String, Integer> seats = new HashMap<>();
        for (String holder : roster.pop.offices.values()) { String g = groupOf(holder); if (!g.isEmpty()) seats.merge(g, 1, Integer::sum); }
        return Society.clout(roster.pop, this::armed, seats);
    }

    /** A plot's choice if it wins (06b §7) [mine]: its best named leader; the government a strongman when armed groups lead it, else an assembly. */
    String plotLeader(Society.Plot p) {
        String c = ShelterPeople.plotLeader(this);   // TODO 118: against the shelter's coach the players' candidate
        if (!c.isEmpty()) return c;
        String best = "";
        double top = -1;
        for (String n : p.groups) for (Population.Person m : roster.pop.membersOf(n)) { double s = skillOf(m.name, "Leadership"); if (s > top) { top = s; best = m.name; } }
        return best;
    }

    String plotGovernment(Society.Plot p) {
        for (String n : p.groups) { Population.Group g = roster.pop.group(n); if (g != null && armed(g)) return "strongman"; }
        return "assembly";
    }

    /** The 168th: players can be there when a player online plays one of the faction's people (his character in one of our groups). */
    boolean playersCanBeThere() {
        for (org.bukkit.entity.Player o : getServer().getOnlinePlayers()) {
            Character c = character(o);
            Population.Group g = c == null || c.group == null ? null : roster.pop.group(c.group);
            if (g != null && g.faction.isEmpty()) return true;
        }
        return false;
    }

    /** The refused ultimatum (168th: *"if players can be there, it should be battle. Otherwise ... a reasonable dice roll"*): with
     *  players there it waits for the battle the GM plays (its result set on the faction's page), else the roll. */
    List<String> coupOrBattle(Society.Plot p) {
        if (!playersCanBeThere()) return coup(p);
        p.coupPending = true;
        roster.save();
        return List.of("! COUP: " + String.join(", ", p.groups) + " rise for " + Society.goalText(p) + ": the players can be there, so it is a BATTLE: "
                + "play it, then set its result on the faction's page (or roll it there)");
    }

    /** The coup (06b §7): the roll, its dead off the counts (mourned), saved. */
    List<String> coup(Society.Plot p) { return coup(p, null); }

    /** The coup; {@code battle} the battle's result the GM set (168th), null = the roll. */
    List<String> coup(Society.Plot p, Boolean battle) {
        double now = roster.pop.worldHours;
        List<String> out = Society.coup(roster.pop, p, cloutNow(), plotLeader(p), plotGovernment(p), now, rnd, (group, n) -> {
            Population.Group g = roster.pop.group(group);
            if (g == null) return;
            List<String> ids = new ArrayList<>();
            for (int k = g.heads; k > g.heads - n && k >= 1; k--) ids.add(Population.headId(g.name, k));
            removeHeads(ids);
            for (int k = 0; k < ids.size(); k++) Society.death(roster.pop, group, now);
        }, battle);
        roster.save();
        return out;
    }

    // ------------------------------------------------------------------ stage 4b: schemes (06b §8)
    /** Our defence against schemes (06b §8): the best spycraft of our Spymaster and Guard Captain. */
    double ourDefence() {
        double best = 0;
        for (String o : List.of("Spymaster", "Guard Captain")) best = Math.max(best, skillOf(roster.pop.offices.get(o), "Spycraft"));
        return best;
    }

    /** The week's schemes: each one's discovery and success rolls, and what came of them. */
    List<String> schemesWeek(double now) {
        List<String> out = new ArrayList<>();
        double power = Society.power(roster.pop, this::armed);
        Society.named = this::characterNamed;   // the 212th: his luck
        List<Character> ours = new ArrayList<>();
        for (org.bukkit.entity.Player p : getServer().getOnlinePlayers()) ours.add(character(p));
        Society.insight = Genes.trueFaces(ours);   // TODO 269: eyes that read a face find a scheme against us
        for (Society.Roll r : Society.roll(roster.pop, rnd, n -> skillOf(n, "Spycraft"), ourDefence())) {
            if (r.found()) out.addAll(found(r.scheme()));
            if (r.done()) out.addAll(succeed(r.scheme(), power, now));
        }
        roster.save();
        return out;
    }

    /** A scheme found out (06b §8): the target knows the schemer, an arrest at hand; ours found in another faction: its standing −30. */
    List<String> found(Society.Scheme s) {
        List<String> out = new ArrayList<>();
        boolean minor = Society.severity(s).equals("minor");   // the 171st: its severity
        out.add("! SCHEME FOUND: " + Society.describe(s) + (s.against.isEmpty() ? (minor ? ": a rebuke at most (a minor one)" : ": an arrest at hand (The faction)") : ""));
        if (s.side.isEmpty() && !s.against.isEmpty()) out.add(Reputation.change(s.against, -(int) Society.loss(s), "our " + s.kind + " scheme found out", s.schemer));
        if (s.side.isEmpty() && !s.against.isEmpty()) {   // 257: who helped it from inside is held, an agent fewer
            List<String> held = Dears.schemeFound(characterNamed(s.schemer), s.against);
            if (!held.isEmpty()) s.agents = Math.max(0, s.agents - 1);
            out.addAll(held);
        }
        return out;
    }

    /** A scheme's success: on our own people and places here; in another faction the GM plays it out. */
    List<String> succeed(Society.Scheme s, double power, double now) {
        Population pop = roster.pop;
        if (s.kind.equals("steal") && s.target.startsWith(Society.TECH)) return stealTech(s);
        if (s.kind.equals("back") && s.level < 0) s.level = s.side.isEmpty() ? groupLevel(groupOf(s.schemer)) : Diplomacy.level(s.side);   // the 170th; another faction's: 06c
        if (Abroad.handles(s)) { pop.schemes.remove(s); List<String> r = Abroad.succeed(s); roster.save(); return r; }   // stage 6b: on its groups
        if (s.kind.equals("own") || !s.against.isEmpty() && !s.kind.equals("uncover")) {   // the 171st: a scheme of one's own, the GM's alert
            pop.schemes.remove(s);
            String m = "! A SCHEME SUCCEEDS" + (s.against.isEmpty() ? "" : " in " + s.against) + ": " + Society.describe(s) + " (" + Society.schemeText(s.kind) + "): the GM plays it out";
            if (s.kind.equals("own") || s.kind.equals("coup")) alertGm("A scheme succeeds: " + (s.kind.equals("own") ? s.goal : "a coup in " + s.against), m);
            roster.save();
            return List.of(m);
        }
        if (s.kind.equals("coup")) {   // the 171st: staged in our faction, its group rises now
            Society.Plot p = Society.stageCoup(pop, s);
            if (p == null) { roster.save(); return List.of("The coup's group " + s.target + " is gone"); }
            List<String> out = new ArrayList<>(List.of("! A STAGED COUP: " + Society.describe(s) + ": " + String.join(", ", p.groups) + " rise now"));
            out.addAll(coupOrBattle(p));
            return out;
        }
        return switch (s.kind) {
            case "murder" -> murder(s, now);
            case "sabotage" -> sabotage(s, now);
            case "steal" -> steal(s);
            default -> Society.succeed(pop, s, power, now);
        };
    }

    /** A murder (06b §8): a player's character an attempt the GM plays out (168th: the players there, a fight); a named row dies,
     *  mourned; the leader's death the succession (06b §5). */
    List<String> murder(Society.Scheme s, double now) {
        Population pop = roster.pop;
        pop.schemes.remove(s);
        if (characterNamed(s.target) != null) {   // the 170th: *"Give GM an alert, I will try to RP it."*
            String m = "! ALERT: an attempt on " + s.target + "'s life (" + Society.describe(s) + "): the GM plays it out";
            alertGm("An attempt on " + s.target + "'s life", m);
            return List.of(m);
        }
        Population.Person row = pop.person(s.target);
        if (row == null) return List.of("The murder's target " + s.target + " is not among us (the GM plays it out)");
        List<String> out = new ArrayList<>();
        boolean leader = s.target.equalsIgnoreCase(pop.leader);
        pop.people.remove(row);
        renameWorker(row.name, "");
        if (row.group != null && !row.group.isBlank()) Society.death(pop, row.group, now);
        out.add("! " + row.name + " is murdered (" + Society.who(s) + ")");
        if (s.discovered && !s.side.isEmpty()) out.addAll(Diplomacy.murder(s.side, Diplomacy.US, row.name));   // 06c §3: a murder known
        if (leader) out.addAll(Society.leaderDied(pop, Society.successor(pop, strongestMan()), now, autoSuccessor(row.group)));
        roster.save(); production.save(); Crews.save(); Caravans.save();
        return out;
    }

    /** The strongest group's best man by Leadership (a strongman's successor, 06b §5): its named rows and its players' characters. */
    String strongestMan() {
        String g = cloutNow().entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse("");
        String best = "";
        double top = -1;
        for (Population.Person m : roster.pop.membersOf(g)) { double s = skillOf(m.name, "Leadership"); if (s > top) { top = s; best = m.name; } }
        for (Character c : characters.values()) if (g.equalsIgnoreCase(c.group) && c.skill("Leadership") > top) { top = c.skill("Leadership"); best = c.name; }
        return best;
    }

    /** A sabotage (06b §8; the 170th: *"this should damage the building instead"*): wrecked, its condition 0, its crew repairs it. */
    List<String> sabotage(Society.Scheme s, double now) {
        roster.pop.schemes.remove(s);
        Production.Building b = null;
        if (production != null) for (Production.Building x : production.buildings) if (x.id.equals(s.target) || x.name.equalsIgnoreCase(s.target)) b = x;
        if (b == null) return List.of("The sabotage's building " + s.target + " is gone");
        b.condition = 0;
        production.save();
        return List.of("! " + (b.name.isBlank() ? b.kind : b.name) + " sabotaged (" + Society.who(s) + "): wrecked, it stands until its crew repairs it");
    }

    /** A stolen technology (the 170th): the card's records, a find of 30 % on our project, at most 50 % with the others (`08` §2). */
    List<String> stealTech(Society.Scheme s) {
        roster.pop.schemes.remove(s);
        Research.Card c = Research.CARDS.get(s.target.substring(Society.TECH.length()));
        if (c == null || production == null) return List.of("The stolen records are of nothing we know (" + s.target + ")");
        Research.Project p = Research.project(production, c);
        double before = p.find;
        p.find = Math.min(Society.FIND_MAX, p.find + Society.STOLEN_FIND);
        production.save();
        return List.of("! Our agents bring the records of " + c.name + " from " + s.against + ": a find of " + Math.round(p.find - before) + " % on its research");
    }

    /** A group's level (06 §7), 1 for none. */
    double groupLevel(String group) {
        Population.Group g = roster.pop.group(group);
        int n = g == null ? 0 : roster.pop.grown(g.name);
        return n <= 0 ? 1 : Population.level(g.xp, n);
    }

    /** The rule's successor for our faction (the 170th: a suggestion; the GM names ours, the rule runs the others'). */
    String autoSuccessor(String oldGroup) {
        List<String> people = new ArrayList<>();
        for (Population.Person m : roster.pop.people) if (!m.captive && !m.machine && m.group != null && !m.group.isBlank()) people.add(m.name);
        for (Character c : characters.values()) if (c.name != null && !c.name.isBlank() && !people.contains(c.name)) people.add(c.name);
        return Society.autoSuccessor(roster.pop, people, cloutNow(), oldGroup, (n, sk) -> skillOf(n, sk) * (List.of("council", "assembly", "chiefdom", "company").contains(roster.pop.government) ? Capers.votes(n) : 1), this::groupOf,
                g -> { Population.Group x = roster.pop.group(g); return x != null && armed(x); });
    }

    /** An alert to every GM online: his chat line and a title on his screen. */
    void alertGm(String title, String text) {
        Menus.tellGm(text);
        for (org.bukkit.entity.Player g : getServer().getOnlinePlayers())
            if (g.hasPermission("falloutak.gm")) g.showTitle(net.kyori.adventure.title.Title.title(
                    net.kyori.adventure.text.Component.text("ALERT", net.kyori.adventure.text.format.NamedTextColor.RED),
                    net.kyori.adventure.text.Component.text(title, net.kyori.adventure.text.format.NamedTextColor.GOLD)));
    }

    /** A theft (06b §8): the store row's units, 5 a hand (the schemer and each agent). */
    List<String> steal(Society.Scheme s) {
        roster.pop.schemes.remove(s);
        String[] k = s.target.split("\\|");
        if (k.length != 3 || base == null) return List.of("The theft's target " + s.target + " is not a store row");
        try {
            int tier = Integer.parseInt(k[1]), rar = Integer.parseInt(k[2]);
            int n = Math.min(base.count(k[0], tier, rar), Society.A_HAND * (s.agents + 1));
            if (n > 0) base.takeUnits(k[0], tier, rar, n);
            return List.of("! " + n + " units of " + Base.genericName(k[0], tier, rar) + " stolen from the store (" + Society.who(s) + ")");
        } catch (NumberFormatException e) { return List.of("The theft's target " + s.target + " is not a store row"); }
    }

    /** A store row's key for a theft: "Type|tier|rarity". */
    static String storeRow(String type, int tier, int rarity) { return type + "|" + tier + "|" + rarity; }

    /** The 168th: offline players' characters by name, read from the store and kept a minute (*"if he is not online, I would count it as him being in the base"*). */
    private final Map<String, Character> offline = new HashMap<>();
    private long offlineAt;

    /** A player's character by its name: online, else his saved one; null for nobody (a named row is not one). */
    Character characterNamed(String name) {
        if (name == null || name.isBlank()) return null;
        for (Character c : characters.values()) if (name.equalsIgnoreCase(c.name)) return c;
        if (store == null) return null;
        long t = System.currentTimeMillis();
        if (t - offlineAt > 60_000) { offline.clear(); offlineAt = t; }
        String key = name.toLowerCase(java.util.Locale.ROOT);
        if (!offline.containsKey(key)) offline.put(key, store.byName(name));
        return offline.get(key);
    }

    /** A holder's group: a character's own group, a named row's, "" else. */
    String groupOf(String name) {
        if (name == null || name.isBlank()) return "";
        Character ch = characterNamed(name);   // the 168th: online or not
        if (ch != null) return ch.group == null ? "" : ch.group;
        Population.Person p = roster.pop.person(name);
        return p == null || p.group == null ? "" : p.group;
    }

    /** A holder's skill: a character's own, a named row's group's statblock's; 0 for nobody. */
    double skillOf(String name, String skill) {
        if (name == null || name.isBlank()) return 0;
        Character c = characterNamed(name);   // the 168th: the leader's Leadership from his character, online or not
        if (c != null) return skill.equals("Spycraft") ? Rules.spycraft(c.skill("Sneak"), c.skill("Rhetorics")) : c.skill(skill);
        Population.Person p = roster.pop.person(name);
        if (p != null && p.skills.containsKey(skill)) return p.skills.get(skill);
        Character sb = p == null || p.group.isBlank() ? null : roster.statblock(p.group);
        return sb == null ? 0 : skill.equals("Spycraft") ? Rules.spycraft(sb.skill("Sneak"), sb.skill("Rhetorics")) : sb.skill(skill);
    }

    /** A group's arms (06b §4: clout × 2): its guards, its kit's guns ({@link Kit#armed}), or a row of it carrying a weapon. */
    boolean armed(Population.Group g) {
        if (Kit.armed(g)) return true;
        for (var e : g.doing.entrySet()) if (Population.guardActivity(e.getKey()) && e.getValue() > 0) return true;
        for (Population.Person p : roster.pop.membersOf(g.name)) if (p.weapon1 != null && !p.weapon1.isBlank() || p.weapon2 != null && !p.weapon2.isBlank()) return true;
        return false;
    }

    /** All that it wants (06b §3, {@link Wants}): what the laws are for or against. */
    String interests(Population.Group g) { return String.join(",", Wants.of(this, g)); }

    /** What it demands and is promised: its strongest want it does not have yet. */
    String interest(Population.Group g) { return Wants.first(this, g); }

    /** The base's state for the live thoughts: today's meals, the best beds, the floor a head, below ground, darkness, washing, the days in. */
    Society.State societyState() {
        int bedTier = 0, recreation = 0;
        for (Production.Building b : production.buildings) {
            Production.Kind k = b.kind();
            if (k != null && b.condition > 0 && k.area(b.tier) > 0) bedTier = Math.max(bedTier, b.tier);
        }
        for (Shifts.Room r : production.moodRooms()) { double[] v = Shifts.room(r, null, production.dayPoured); if (v != null) recreation = Math.max(recreation, (int) Math.round(v[1])); }
        int people = Math.max(1, roster.pop.total());
        double floorShare = production.bedArea() / people / (Production.heatingSeason() ? Production.CROWD_M2_HEATING : Production.CROWD_M2);
        double daysIn = production.prologueStart > 0 ? (roster.pop.worldHours - production.prologueStart) / 24 : -1;
        return new Society.State(production.dayFoodTier, production.dayFoodShort, bedTier, floorShare, !production.aboveGround,
                production.dayDark, production.unwashed, recreation, daysIn, production.buildings.size(), production.laundryServed(), production.villaShare());
    }

    /** The 182nd's day in our base: its kitchen, laundries and running water, its nurseries' share of the children, no way to work (they
     *  live in it), the floor a head, its mood rooms (Lore `07e` §1h) and whether the pubs poured today. */
    Shifts.Services dayServices(Society.State s) {
        List<Population.Group> ours = new ArrayList<>();
        for (Population.Group g : roster.pop.groups) if (g.faction.isEmpty() && roster.pop.members(g.name) > 0) ours.add(g);
        double m2 = production.bedArea() / Math.max(1, roster.pop.total());
        return new Shifts.Services(production.kitchenWorks(), production.laundryServed(), production.runningWater(),
                production.nurseryShare(Shifts.children(roster.pop, ours)), 0, m2, production.moodRooms(), production.dayPoured);
    }

    /** TODO 65's save, once: the plain rows folded into their groups' counts, the named kept (`06` §7.4). */
    void foldHeads() {
        if (roster.pop.version >= 1) return;
        int n = roster.pop.foldHeads(this::renameWorker);
        roster.save();
        if (n > 0) { production.save(); Crews.save(); Caravans.save(); }
        getLogger().info("TODO 65: " + n + " plain rows folded into their groups' heads");
    }

    void migrateUnits() {
        java.nio.file.Path dir = getDataFolder().toPath();
        java.util.Map<String, Integer> was = Units.readMarker(dir);
        if (!Units.differs(was) && was != null) return;
        if (Units.differs(was)) {
            base.migrateUnits(was);
            production.migrateUnits(was);
            Caravans.migrateUnits(was);
            Crews.migrateUnits(was);
            base.save();
            production.save();
            Caravans.save();
            Crews.save();
            getLogger().info("A9: the saved state moved into the finer units of " + Units.now().size() + " split rows");
        }
        Units.writeMarker(dir);
        for (org.bukkit.entity.Player p : getServer().getOnlinePlayers()) unitsOf(p);
    }

    /** The Pip-Boy: right click = your actions, sneak + right click = your sheet; a chem in hand: right click takes it. Not in battle. */
    @EventHandler(priority = org.bukkit.event.EventPriority.LOW)
    public void onUse(org.bukkit.event.player.PlayerInteractEvent e) {
        if (e.getHand() != org.bukkit.inventory.EquipmentSlot.HAND || (battle.inBattle(e.getPlayer()) && !battle.inEnv(e.getPlayer()))) return;
        var act = e.getAction();
        if (act != org.bukkit.event.block.Action.RIGHT_CLICK_AIR && act != org.bukkit.event.block.Action.RIGHT_CLICK_BLOCK) return;
        String id = Items.id(e.getItem());
        if (id == null) return;
        e.setCancelled(true);   // no bottle filling, no placing
        Player p = e.getPlayer();
        if (id.equals("pipboy")) { if (p.isSneaking()) SheetView.open(p, character(p), SheetView.Page.OVERVIEW); else Menus.actions(p); }
        else if (id.startsWith("chem:")) {
            Character c = character(p);
            if (c.dead || c.inArrest()) return;
            if (Items.take(p, id)) say(p, Part3.dose(c, new String[]{"dose", id.substring(5)}, rnd));
        } else if (Meds.name(id) != null && Meds.INJECTORS.contains(Meds.name(id))) {   // 04i §6a: the Super Stimpak, the Hypo
            Character c = character(p);
            if (!c.dead && !c.inArrest()) say(p, Menus.inject(p, c, "you", Meds.name(id)));
        } else if ("Trauma pack".equals(Meds.name(id))) {
            Character c = character(p);
            if (!c.dead && !c.inArrest()) say(p, Menus.trauma(p, c, c));
        } else if (Meds.name(id) != null && Meds.selfUse(p).containsKey(Meds.name(id))) {   // 04i: a medicine taken by oneself
            Character c = character(p);
            if (c.dead || c.inArrest()) return;
            String mn = Meds.name(id);
            if (Meds.take(p, mn, 1) == 1) say(p, Meds.useSelf(c, mn, rnd));
        } else if (id.equals("gear:Small gas mask")) {   // an active item (Marek 11-18): right click puts it on or takes it off
            Menus.smallMask(p, character(p));
        } else if (id.equals("gear:Stimpak")) {
            Character c = character(p);
            if (!c.dead && !c.inArrest() && c.hp < c.hpMax()) say(p, Menus.stimpak(p, c, "you"));
        } else if (PlayerDrones.drone(id) != null) {   // TODO 28: a cell from the pack into its flat battery
            say(p, PlayerDrones.recharge(p, p.getInventory().getHeldItemSlot()));
        } else say(p, Items.title(id) + ": " + Items.describe(id).replace("\n", "; "));
    }

    /** Right-clicking another player or an NPC figurant (empty hand or the Pip-Boy): the actions on him. */
    @EventHandler
    public void onPlayerClick(org.bukkit.event.player.PlayerInteractEntityEvent e) {
        if (e.getHand() != org.bukkit.inventory.EquipmentSlot.HAND || (battle.inBattle(e.getPlayer()) && !battle.inEnv(e.getPlayer()))) return;
        if (e.getPlayer().isSneaking() && Items.npcName(e.getRightClicked()) != null) return;   // TODO 111: crouching, his pockets (Chests)
        Menus.Who w = Menus.whoOf(e.getRightClicked());
        if (w == null) return;
        e.setCancelled(true);   // no trading with a figurant
        var held = e.getPlayer().getInventory().getItemInMainHand();
        if (!held.getType().isAir() && !"pipboy".equals(Items.id(held))) return;
        Menus.on(e.getPlayer(), w);
    }
}
