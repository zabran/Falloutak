package cz.lollywood.falloutak;

import java.util.*;

/**
 * One character, saved as one JSON file ({@link Store}). Part 3 (`_notes/Fallout/03-BODY.md`, RULED 11-16): the template's
 * numbers reach every derived value, and everything else that changes a character is an {@link Effect} record (§9).
 */
public final class Character {
    /**
     * Something that changes a character (03b §9): an implant, a prosthesis, a mutation, a chem's stage, a hangover. {@code source}:
     * implant, prosthesis, mutation, chem, perk, trait, item (or "" for the old examples). {@code slot}: one slot holds one effect
     * (RULED: *"everything stacks but one slot"*), "" = none. {@code permanent}: level-up reads it (templates, implants, prostheses,
     * mutations, perks, traits, therapies: yes; a chem: never) and it has no clock. {@code other}: the rest of its numbers (dr, dt,
     * poison_res, rad_res, isolation, hp_max, ap, sequence, aimed, pain_felt, pain_gain, sleep_stages, rads_per_hour,
     * efficiency, senses, "skill:Guns", ...). {@code next}: the stage that follows (a chem's chain). {@code condition}: implants and
     * prostheses, 0-100 %, worn as a weapon (New Vegas: full at 75 % and over, half at the last points, broken at 0).
     */
    public record Effect(String name, String source, String slot, boolean permanent, int[] mods, Map<String, Double> other,
                         double hoursLeft, String next, double condition) {
        /** The old four-field form (the examples, saves before 0.8.0). */
        public Effect(String name, boolean permanent, int[] mods, double hoursLeft) { this(name, "", "", permanent, mods, Map.of(), hoursLeft, null, 100); }

        @Override public String source() { return source == null ? "" : source; }
        @Override public String slot() { return slot == null ? "" : slot; }
        @Override public Map<String, Double> other() { return other == null ? Map.of() : other; }
        @Override public int[] mods() { return mods == null ? new int[7] : mods; }

        public Effect withHours(double h) { return new Effect(name, source, slot, permanent, mods, other, h, next, condition); }
        public Effect withCondition(double c) { return new Effect(name, source, slot, permanent, mods, other, hoursLeft, next, Math.max(0, Math.min(100, c))); }

        /** Worn: an implant or a prosthesis (it has a condition). */
        public boolean worn() { return source().equals("implant") || source().equals("prosthesis"); }

        /** The share of its effect it gives now: by condition for the worn ones (Combat.conditionDamage), broken at 0. */
        public double strength() {
            if (!worn()) return 1;
            if (condition <= 0) return 0;
            return Combat.conditionDamage(condition / 100.0);
        }

        public int mod(int i) { return Rules.scaleInt(mods()[i], strength()); }

        public double other(String key) {
            double v = other().getOrDefault(key, 0.0);
            return INT_KEYS.contains(key) || key.startsWith("skill:") ? Rules.scaleInt(v, strength()) : v * strength();
        }
    }

    /** Values that stay whole when an implant's tier or condition scales them. */
    static final Set<String> INT_KEYS = Set.of("dt", "hp_max", "ap", "sequence", "aimed", "senses", "skill_points_level", "defib_shocks", "morale");

    /** A trait or perk as shown on the sheet (texts from `02c-TRAITS-PERKS.md`). */
    public record Feat(String name, String gate, String text) {}

    public String name = "Specimen", player = "", template = "Human";
    /** TODO 102: the achievements' holder he is ({@link Achievements}; "" none), linked by the GM. */
    public String person = "";
    /** TODO 114, The Market's First Hour: the markets (the traders' kinds) he has sold in. */
    public final List<String> marketsSold = new ArrayList<>();
    /** TODO 114, Charismatic: the kinds of people he has met (the first meeting's +10 is over). */
    public final List<String> metKinds = new ArrayList<>();
    public int templateHp = 15, templateSkillPoints = 5, templatePerkRate = 3;
    public final int[] base = {5, 6, 6, 5, 7, 7, 4};
    public final List<Effect> effects = new ArrayList<>();
    /** Part 4b: the diseases running in this body ({@link Diseases}), what keeps each off (pairs of until-hour and share, −1 = for
     *  life: the vaccines and the memory of the last bout), whether the start's vaccines were set, the HP the diseases drain by the hour. */
    public List<Diseases.Case> diseases = new ArrayList<>();
    public Map<String, double[]> immune = new LinkedHashMap<>();
    public boolean vaccinesSet = false;
    public double diseaseHp = 0;
    /** 04b §3b: every rad ever taken (RadAway clears the stage, never this); the last rads seen. The HUD's soap and neighbours (§5). */
    public double lifetimeRads = 0, radsSeen = 0;
    public transient boolean soap = false;
    /**
     * Washing with soap (Marek 11-24, verbatim: *""carrying soap cuts it to 70 %" - washing with soap should be a setting, having it in
     * your pocket does not save you more than "black stone"."*): his own switch (Actions); while it is on he uses a bar every
     * {@link Diseases#SOAP_DAYS} days from his pack, and only while a bar lasts does it cut the catching from people (04b §5).
     */
    public boolean washSoap = false;
    public double soapDays = 0;
    /**
     * 04b §3c's counters (Marek 11-24: *"Please, complete the illnesses"*): scurvy's days without fresh food (the shelter only), trench
     * foot's wet hours, scabies; tuberculosis's latent infection (the hour it began, −1 none: the GM's secret). {@link Conditions}.
     */
    public double scurvy, trench;
    public boolean scabies;
    public double tbLatent = -1;
    /** In the base and fed or watered by its daily lot (the GM's time passing sets them): his own bar does not fall then. */
    public transient boolean baseFood = false, baseWater = false;
    /** The base's store lacked his meals or his water on its last day (his bar falls then); the parts of a portion and a litre owed. */
    public boolean baseShortFood = false, baseShortWater = false;
    public double mealCarry = 0, drinkCarry = 0;
    public transient List<Character> nearby = new ArrayList<>();
    /** 07 §19: the parts of the carried food on their way to the next tier down, by item ({@link Spoil#carried}). */
    public Map<String, Double> spoilCarry = new LinkedHashMap<>();
    public final List<Feat> traits = new ArrayList<>();
    /** Hands-On Learner (round 6): the session its skills were counted in, and those skills (up to {@link #HANDS_ON_MAX}). */
    public String handsOnSession = "";
    public final List<String> handsOnSkills = new ArrayList<>();
    public final List<Feat> perks = new ArrayList<>();
    public final Set<String> tags = new LinkedHashSet<>();
    public double[] points = new double[Rules.SKILLS.size()];   // not final: a save from before a new skill is lengthened (migrate)
    public int level = 1, unspentSkillPoints = 0;
    public long xp = 0;
    public int hp;
    public final EnumMap<Rules.Stat, Double> survival = new EnumMap<>(Rules.Stat.class);
    public boolean sleeping = false;
    /** Downtime work in the base (06b §5.4.7: 1 XP an hour, RULED); the hours worked wait here until the GM's clock awards them. */
    public boolean working = false;
    public int workedHours = 0;
    /** 04 §3.4 (RULED 11-15, Van Dongen 2003): the sleep debt in hours (each day short of the night's need adds what was missing,
     *  sleep restores only to the maximum minus the debt, every hour beyond the need repays one) and today's hours asleep. */
    public double sleepDebt = 0;
    public int sleptToday = 0;
    /** The bars' rules the saved values follow: 2 = 04 DRAFT 2 (water × 1.5, food × 10), 3 = the 159th (water × 1.3); an older save is rescaled. */
    public int bars = 3;
    /** This hour's activity, set by whoever passes the time: walking on the world map (Travel), fighting (Battle). */
    public transient boolean walking = false, fighting = false;
    /** The march's speed in km/h while {@link #walking} (Travel sets it): its food by Pandolf (04 §3.3, 0.116.0). */
    public transient double walkKmh = 0;
    /** Which day of the world's weather his own clock stands in (TODO 23). */
    transient Weather.Since dated = new Weather.Since();
    /** 04 §3.10 (RULED 11-14: the maxima from the CURRENT attributes): the attributes and Survival read at this hour's start (so a
     *  stage cannot chase its own maximum within the hour); null before the first hour (the permanent ones then). */
    public int[] lagAttrs;
    public double lagSurvival = -1;
    /** This hour's body heat ({@link Rules#thermo}), computed once an hour by Hud.hour. */
    transient double[] thermoNow;
    /** 04j §7g (RULED 11-27, Marek: *"Sleep table - yes, this works great."*): the clock when his last fight ended (its first hour keeps
     *  him awake), the hours of the rest so far (the lighter causes cost its first), and whether THIS hour he lies awake in it. */
    public double fightEndedAt = -1e9;
    /** RULED 12-03 (2): the giant bees he carries to found a colony ({@link Bees}): a queen ("young" or "laying", "" none) and drones. */
    public String beeQueen = "";
    public int beeDrones = 0;
    /** RULED 12-04 (2): the Dream sweated on the frogs he carries ({@link Dream#sweat}), in doses, and the clock it was counted at. */
    public double frogSweat = 0, frogSweatAt = -1;
    /** What his own body gives once a week, by the gene's key: when he last took it ({@link BeastGifts#wait}). */
    public final Map<String, Double> weekly = new HashMap<>();
    public int restRun = 0;
    public transient boolean lyingAwake = false;
    /** While a dead PC's player creates his new character from his group (Marek 11-20): the group and the member; never saved. */
    public transient String fromGroup, fromMember;
    /** What he looks like, as his player made it (276); null: not yet looked at ({@link GeneSkins#begin}). */
    public Figure figure;
    /** TODO 104 (Marek 12-12): the creation's fashion look (a T1-T2 Look gene, null none), what it looks like, and whether he was born with
     *  it (for good) or got it as an adult's one-gene set (15 years); laid on at the end of the creation, never saved as such. */
    public transient String look, lookNote = "";
    public transient boolean lookBorn;
    /** The session count when his Death Spell was last switched on (Marek 12-13, 21st: the sessions by the days we play). */
    public int deathSpellAt;
    /** The older games' achievements ({@link Laurels}): a character of this holder has died before; what his next roll is; when he began to plan (real ms); the fate points spent; the session
     *  his XP is frozen until; the XP of each session (the Chronicler's). */
    public boolean diedOnce;
    public String nextRoll = "";
    public long planningSince;
    public int fateSpent, xpFrozenUntil;
    public Map<Integer, Long> sessionXp = new java.util.TreeMap<>();
    /** Alone on a long way west ({@link Laurels#marches}). */
    public boolean west;
    /** Bleeding = Blood lost a round (absolute, Marek 11-14); broken legs 0-2 (the stance table's 400 % / 800 %). */
    public double locationRads = 0, bleeding = 0;
    /**
     * Days since he last washed (round 9): in the base the base's average ({@link Production#unwashed}), outside the base his own
     * count, which a wash ends ({@code outside}: the player's own switch, Actions).
     */
    public double unwashedDays = 0;
    /** 186: the base's air is bad today (below ground, more people than its air units serve): P −1, I −1 while in the base. */
    public boolean baseBadAir;
    public boolean outside = false;
    /** What stands over him on a local map now ({@link Places#shelter}: the sky, a roof, the ground), read from the world every second. */
    transient int place;
    public int brokenLegs = 0;
    /**
     * `04i` §6a (RULED round 2, Marek 11-27: *"Stimpak, Hypo, Trauma pack - thank you, this works a lot better."*): HELD HP, the Super
     * Stimpak's and the Hypo's, gone when their hour ends; {@code heldReal} = the real HP under the hold: at the end HP = min(now, real),
     * so a hit while held came off the held first and he is never below what was real. {@code breathHelpUntil}: a medic breathes for him
     * (the breathing stage); {@code oxygenExtra}: the O-Shot's rounds of breath left (04j §7c).
     */
    public boolean holding = false;
    public int heldReal = 0;
    /** The rounds a round-hold has left (the medic's adrenaline, TODO 15; 0 = an hour's hold or none). */
    public int heldRounds = 0;
    /**
     * 0.108.0 (Marek 11-27, verbatim: *""The Trauma pack's splint is text only." - why? We do have broken legs and splinting, right?"*):
     * the game hour each splinted broken leg was splinted; a splinted leg knits in {@link #SPLINT_HOURS}. Cateye's flash: until when
     * (`flashUntil`). A smoker caught in a Critical cold (nicotine's cold hands): the frostbite comes one stage sooner (`smokerCold`).
     */
    public List<Double> splints = new ArrayList<>();
    public double flashUntil = -1;
    public boolean smokerCold = false;
    public double breathHelpUntil = -1;
    public int oxygenExtra = 0;
    /** Part 3: the group (part 6), the premium templates bought for this PC himself (03b §2b). */
    @com.google.gson.annotations.SerializedName(value = "group", alternate = {"faction"}) public String group = "";
    /** The 170th ({@link Disguise}): the faction he passes as ("" none), the worn pieces that are theirs, the part he plays, and the
     *  factions that caught him (their key → the day their suspicion ends). */
    /** The 170th: the part he plays in a disguise ("" one of them); the faction itself comes from his pieces (the 171st, {@link Disguise}). */
    public String disguiseRole = "";
    public Map<String, Integer> seenThrough = new LinkedHashMap<>();
    /** The player hears Fallout 2's sounds (his own private pack, `/sounds fallout2`); his body sounds are a woman's (`/sounds female`). */
    public boolean fallout2Sounds, female;
    /** /pack on|off: the Pip-Boy pictures in the sheet; null = whether the server's pack loaded in his client. */
    public Boolean pictures;
    /** /sounds narrator on|off: the narrator's comments on crits and fumbles (Narrator); null = on. */
    public Boolean narrator;
    public final List<String> unlocked = new ArrayList<>();
    /** TODO 97 (RULED 12-11): the CoS shop's options the GM granted ("id" or "id:attribute", {@link Cos}), those applied to this body,
     *  and whether the creation form was finished (null = a save from before 0.226.0, a finished one). */
    public final List<String> cos = new ArrayList<>(), cosApplied = new ArrayList<>();
    /** TODO 98: the grants whose weapon was handed over; a CoS weapon's uses a day (its re-rolls) and the day they count. */
    public final List<String> cosGiven = new ArrayList<>();
    /** TODO 52 ({@link Music}): the day he last played for his group, and in a settlement (-1 never). */
    public long musicHome = -1, musicTown = -1;
    /** TODO 52 ({@link Clones}): the clones he has made of his line, and the world hours at which those not yet lived are ready. */
    public int clonesMade;
    public final List<Double> clonesGrowing = new ArrayList<>();
    /** TODO 47 ({@link Risen}): the dead that walk for him; the world hour his culture of doses is ready (0 = none) and whether it lives. */
    public final List<Risen.One> risen = new ArrayList<>();
    /** TODO 230 ({@link Hack}): the kinds of machine he has once got into (Backdoor opens them again). */
    public final java.util.Set<String> hacked = new java.util.LinkedHashSet<>();
    /** The 212th ({@link Flesh}): when somebody last saw him eat or cut up a man (his clock's hours; -1 never). */
    public double fleshSeen = -1;
    public double risenReady;
    public boolean risenGood;
    /** Where he played last in a settlement and for whom; the day each faction last thought better of him for it. */
    public String musicAt = "", musicWith = "";
    public final Map<String, Long> musicLiked = new HashMap<>();
    /** TODO 52 ({@link Bribe}): what he slipped somebody and has not used (%), and whom. */
    public int slip;
    public String slipTo = "";
    public final Map<String, Integer> cosUses = new HashMap<>();
    public long cosDay = -1;
    /** TODO 98 (Marek 12-12, 16th: a CoS blade's *"rest-only wounds is about stimpacks and similar having no effect"*): the
     *  HP such a weapon took; a Stimpak, a Super Stimpak's real HP and a Trauma pack heal none of them (their held HP still hold), rest
     *  heals them first. */
    public int restOnly = 0;
    /** The tags each grant added (a skill he had tagged himself is never taken back with a grant). */
    public final Map<String, List<String>> cosTags = new LinkedHashMap<>();
    public Boolean created;
    /** The game hours this character has lived through (the demo clock, later the world's): the chems' 7-day dose count reads it. */
    public double clock = 0;
    /** A rage (the CoS shop's 12-12): the game hour it last began and the fight's round it began in (−1 = none now). */
    public double rageSince = -1e9;
    public int rageRound = -1;
    /** Each chem's doses by {@link #clock}, and the chems he is addicted to (03b §8). */
    public final Map<String, List<Double>> doses = new LinkedHashMap<>();
    public final Set<String> addictions = new LinkedHashSet<>();
    /**
     * Clinical death (03b §5): when the arrest began and when CPR started, in GAME hours by {@link #now()} (Marek 11-16: *"no part
     * of this game should be real time - game time should be strictly separated, so only DM changes it"*; -1 = none); {@code dead} =
     * final death. Rest: consecutive resting hours (every 8 without bleeding heal the healing rate, part 4).
     */
    public double arrestAt = -1, cprFrom = -1, lastReviveTry = -1e9;
    /** What was tried on him under its need and failed: what → the hour it may be tried again ({@link Try#again}). */
    final Map<String, Double> tries = new LinkedHashMap<>();
    /** TODO 77, the ravens ({@link Ravens}): the game hour he went down (−1 up), the game minute of their last peck (−1 none). */
    public double lyingSince = -1, lastPeck = -1;
    /** Read from the world each second ({@link Ravens#second}): out under the open sky, nobody up near; his note given. */
    public transient boolean ravensSky = false, alone = false, ravensTold = false;
    /** 04i: the last game hour a vitamin C tablet covers (a vitamin C day for the base's scurvy check, 04b §3c; TODO 7: a bottle covers
     *  {@link Meds#VITAMIN_C_DAYS} days, so this lies ahead while it lasts). */
    public double vitaminAt = -1e9;
    /** The minutes into the current game hour (the GM passes minutes; a fight's round is 6 s). */
    public double minuteAcc = 0;
    public boolean dead = false;
    /** The 236th ({@link Capers}): Damn Elevator's misfortune, Loaded Dice and The Right Crit switched on; the GM's word for the next roll, asked and not yet said; till when he tells something ridiculous. */
    public boolean jinx = false, loaded = false, rightCrit = false;
    transient boolean asked = false;
    transient String forced = "";
    transient long ridiculous = 0, sweet = 0;
    /** The 236th ({@link Hearts}): how much each people likes HIM and the day he last tried; his first love and of which people; gone to his happy ending. */
    public Map<String, Integer> charms = new HashMap<>(), charmDay = new HashMap<>();   // 0.346.0's: turned into somebody by Dears
    /** 257: those he knows, each a person of their own ({@link Dears}). */
    public List<Dears.Dear> dears = new ArrayList<>();
    public String love = "", loveOf = "";
    public boolean retired = false, widowed = false;
    public double restHours = 0, mendHours = 0, lastMutation = -1e9;
    /** The crisis was rolled for this stay at 1 000 rads or more (03b §7b); cleared when the rads fall below 1 000. */
    public boolean crisisRolled = false;

    /** TODO 269: the hours in bed in a row (asleep, a broken leg, clinical death): the blood genes' clot ({@link Genes#hour}). */
    public double bedHours = 0;
    /** The ghoul line this body went through (03b §7b): "leathered", "husk", "glowing" in order; a jump skips the stages between. */
    public List<String> ghoulPath = new ArrayList<>();
    /** The glowing one (03b §7b, round 9): the rads it shed in this 8-hour block (+1 healing a 4), and the hours of the block. */
    public double glowShed = 0;
    public int glowHours = 0;
    /** What the glowing ones near shed an hour onto this body (read from the world each second: players and figurants within 5 blocks). */
    public transient double nearRads = 0;
    /** The anomaly the body is in (09c, round 9: read from the world each second): its kind, its zone, near its heart; what the world
     *  should show for its last hit (a throw, a lightning); out under the Black Rain. */
    public transient String anomaly = "", anomalyZone = "", anomalyFx = "", anomalyPassed = "";
    /** TODO 84 ({@link Strange}): the rounds his explosives have cooked; everything electric switched off in a radio ghost; the day the spark coil last gave a cell back. */
    public transient int heatRounds;
    public transient boolean electronicsOff;
    public int coilDay = -1;
    public transient boolean anomalyCentre, rainExposed;
    /** Out in bright sun now (set each second by the HUD: the day by the game clock, nothing over the head, no storm). */
    public transient boolean inSun;
    /** Game hours in bright sun in a row (the sun's harm, 03b §2d: a template's or a gene's {@code sun}). */
    public double sunHours;
    /** Hours toward the next loss of a negative healing rate (Fatal Radiation Poisoning, 11-19). */
    public double sickHours = 0;

    // ------------------------------------------------------------------ 03b §3c: air, gases, ears, the heart (RULED 11-18, rounds 19-21)
    /** Why the heart stopped while HP held (03b §3c): "" = HP below −Endurance (§5), else the cause ("Blood 0", "the cold", ...). */
    public String arrestCause = "";
    /** The place's air: false = none (buried, sealed; under water is read from the world each second, {@link #submerged}). */
    public boolean air = true;
    /** The gas here (a {@link Rules#GASES} name, "" = none) and its strength 1-3 (× the row), set by the GM. */
    public String gas = "";

    /** TODO 269: the gas a keen nose has already smelt (its first round was spared); "" = out of it. */
    public String nosedGas = "";
    public int gasStrength = 1;
    /** A held breath (a choice: it spends Oxygen and keeps the gas out); what is worn (Gas mask, Air bottle, Earplugs, Electronic muffs). */
    public boolean holdingBreath = false;
    public final Set<String> wearing = new LinkedHashSet<>();
    /** The gas mask's filter: "gas" (every gas but bad air, CO too: one filter, Marek's 151st); the air bottle's game minutes left (an hour a bottle). */
    public final Set<String> maskFilters = new LinkedHashSet<>();
    public double bottleMinutes = 0;
    /** Rounds in bad air in a row (an hour = 600: P −1, I −1); the game hour Oxygen reached 0 (-1 = above 0). */
    public int badAirRounds = 0;
    public double oxygenZeroAt = -1;
    /** Riot gas acts until this game hour at this strength; CO: Poison cures at half speed until this hour; hours in mercury vapour. */
    public double riotUntil = -1, coUntil = -1, mercuryHours = 0;
    public int riotStrength = 0;
    /** The ears: ringing until this game hour; each eardrum burst until its game hour (-1 = whole); the lasting loss (P −1). */
    public double ringingUntil = -1;
    public final double[] eardrumHealsAt = {-1, -1};
    public boolean lastingEarLoss = false;
    /** Set each second by the HUD for an online player: his head is under water, so there is no air. */
    public transient boolean submerged = false;
    /** The gas zone his eyes are in ({@link Zones}, read each second and before time passes): it wins over the GM's {@link #gas}. */
    public transient String zoneGas = "";
    public transient int zoneStrength = 1;
    /** An effect that lasts until the GM removes it (a treatment), shown as "until treated". */
    public static final double UNTIL_TREATED = 1e9;

    // ------------------------------------------------------------------ 04d §1: poison (RULED rounds 1-8; 0.117.0, {@link Poison})
    /** The bitten limbs' venom (the DEPOTS: "left_leg" ..., "groin" under Wild Wasteland), what holds each (Poison.HOLDS), the
     *  tourniquets' ischemia hours, the limbs kept cold. */
    public final Map<String, Double> depots = new LinkedHashMap<>();
    /** TODO 24 (the perk *Mithridates*, {@link Poison#grain}): the resistance he has raised to the Radmie's venom, 0 to 0.5, and when he took the last grain. */
    public double venomProof, grainAt = -1e9;
    public final Map<String, String> holds = new LinkedHashMap<>();
    public final Map<String, Double> ischemia = new LinkedHashMap<>();
    public final Set<String> cooledLimbs = new LinkedHashSet<>();
    /** The Poison bar's venom share (the antivenoms' and varespladib's work); the game hour of the last bite (-1 none). */
    public double venom = 0, bittenAt = -1;
    /** Tended until (+0.25 to the hourly roll); antivenom into a muscle: its hours left, its guard until; varespladib's hours left;
     *  bottled oxygen until (CO's halved cure, 03b §3c). */
    public double poisonTendedUntil = -1, antivenomHours = 0, antivenomGuardUntil = -1, varesHours = 0, oxygenUntil = -1;
    public boolean plasmaExchange = false, poisonBreathing = false, ivFluids = false;
    /** 04c §2 (0.119.0): the wounds still open (their first hour: the infection roll waits for the care, {@link Wounds}). */
    public final List<Wounds.Wound> openWounds = new ArrayList<>();
    /** 04 §3 (0.119.0): the game hour of the last litre drunk (by mouth at most 1.25 l an hour). */
    public double lastDrinkAt = -99;
    /** This hour's roll cured: the Poisoning stage's drain halved ({@link #stageHour}). */
    public transient boolean poisonHalved = false;

    /** A trait picked, or a gene of the template whose effect the same rule carries (03c §8; internal, never shown). */
    public boolean has(String trait) {
        for (Feat t : traits) if (t.name().equals(trait)) return true;
        for (Data.Gene g : tpl().genes()) if (g.rule().equals(trait)) return true;
        return false;
    }

    /** A player's own template's genes (03c §7; {@link Data#CUSTOM}); the template is built from them, cached. */
    public final List<String> genes = new ArrayList<>();
    private transient Data.Template customTpl;

    public void setGenes(List<String> names) { genes.clear(); genes.addAll(names); customTpl = null; }

    /**
     * The genes a body that TURNED GHOUL keeps from the template it was born with (`09b` round 11, Marek 11-23, verbatim: *"The turned
     * ghoul's genes - yes, that is the issue. The genes should stay, just as implant."*): laid over the Ghoul template in their slots, as a
     * therapy's gene is (`Data.withTherapies`), so their numbers ADD to the ghoul's. Empty for a human, who has none.
     */
    public final List<String> keptGenes = new ArrayList<>();
    private transient Data.Template keptTpl;
    private transient int keptKey = -1;

    /**
     * A mutation that CHANGED a gene (03b §7a; 09b round 12, Marek 11-23, verbatim: *"the selected random mutation is applied to selected
     * random gene slot creating a new gene"*; the catalogue, rounds 13-14): its slot and its steps on the dials. In order; a slot may change
     * again.
     */
    public static final class Mutated {
        public String slot = "";
        public List<Data.Step> steps = new ArrayList<>();

        public Mutated() {}

        Mutated(String slot, List<Data.Step> steps) { this.slot = slot; this.steps = new ArrayList<>(steps); }

        public String text() {
            List<String> l = new ArrayList<>();
            for (Data.Step s : steps) l.add(s.text());
            return String.join(", ", l);
        }
    }

    /** The mutations that changed this body's genes (03b §7a), in order. */
    public final List<Mutated> mutated = new ArrayList<>();
    /**
     * The body turned GHOUL (03b §7; 09b round 12, Marek 11-23, verbatim: *"It is supposed to be a mutation."*): the Ghoul gene in the
     * Necrosis slot ({@link Data#NECROSIS}), the template and its genes kept. A ghoul born (the Ghoul template) has the gene already.
     */
    public boolean necrosis;

    /**
     * Out of the game (round 11: *"for the purpose of playing, it should be possible to save your current inventory + character (esp. in
     * MC, where you can do other things than just play)"*): `/game off` until `/game on`; the HUD and the world leave him alone.
     */
    public boolean away;

    /**
     * The time of day (Marek 11-16: *"game clock has no time of day yet - add it please"*): the hour of day at clock 0, so the time is
     * {@code dayStart + now()}; the GM sets it (Time of day), passing time moves it. Day 1 begins at clock 0 [08:00 mine].
     */
    public double dayStart = 8;

    public double timeAbs() { return dayStart + now(); }
    public double hourOfDay() { return ((timeAbs() % 24) + 24) % 24; }
    public int day() { return (int) Math.floor(timeAbs() / 24) + 1; }
    /** Night = 18:00-06:00 (Night Person's hours, 02c). */
    public boolean night() { double h = hourOfDay(); return h >= 18 || h < 6; }
    public String timeText() {
        int m = (int) Math.floor(hourOfDay() * 60 + 1e-6);
        return "Day " + day() + " · " + String.format("%02d:%02d", m / 60, m % 60);
    }
    /** Sets the time of day, keeping the day (a time earlier than now turns the clock back within the day). */
    public void setTimeOfDay(double hour) { dayStart += hour - hourOfDay(); }

    public boolean hasPerk(String perk) { for (Feat t : perks) if (t.name().equals(perk) || t.name().startsWith(perk + ": ")) return true; return false; }

    /** TODO 59, *Fixer*: the item his man is to find: the next trader has it. */
    public String wanted = "";
    /** TODO 59 ({@link Feats}): what was used this session ("perk@session" -> times). */
    public final Map<String, Integer> featUses = new LinkedHashMap<>();

    /** A luck proc's roll: its chance in %, the d100, whether it came (part 2's procs; 04d §4). */
    public record Luck(int chance, int roll, boolean ok) {}

    /** The last {@link #doubleHealing} doubled (for its news). */
    public transient boolean doubled;

    /** Double Healing (04d §4, RULED round 9): any healing × 2 at the luck proc's chance (never the immunity). The HP to heal. */
    public int doubleHealing(int n, Random rnd) {
        doubled = false;
        if (n <= 0) return n;
        doubled = luck(rnd).ok();
        return doubled ? 2 * n : n;
    }

    /** A luck proc (02 §6, 04d §4, RULED round 9): 2 × Luck %, none at Luck 0; Lucky Streak × 1.5 (its perk text). */
    public Luck luck(Random rnd) {
        int l = attr(Rules.L, false);
        double ch = l <= 0 ? 0 : 2 * l * (hasPerk("Lucky Streak") ? 1.5 : 1);
        int d = 1 + rnd.nextInt(100);
        return new Luck((int) Math.round(ch), d, d <= ch);
    }

    /** A perk's own name (a bound perk is kept as "Nemesis: raiders"). */
    static String perkBase(String shown) { int i = shown.indexOf(": "); return i < 0 ? shown : shown.substring(0, i); }

    /** The level perks owned (02c §2: one each perk level), not the point shop's. */
    public int levelPerks() {
        int n = 0;
        for (Feat f : perks) if (Data.PERKS.containsKey(perkBase(f.name())) && !f.gate().startsWith("CoS") && !f.gate().startsWith(BOOK_GATE)) n++;   // a CoS perk, a book's: not the level's
        return n;
    }

    /** Perks to pick: one a perk level of the template's rate, less those taken. */
    public int perksDue() { return perkRate() <= 0 ? 0 : Math.max(0, level / perkRate() - levelPerks()); }

    /** A perk every so many levels: the template's, one more with the trait Skilled (TODO 59); 0 = none ever. */
    public int perkRate() { return templatePerkRate <= 0 ? 0 : templatePerkRate + (has("Skilled") ? 1 : 0); }

    /** A perk's gate: the skills', or, a family's (TODO 44), a body of that family. */
    boolean gate(double[] v, Data.Perk p) { return p.family().isEmpty() ? Rules.gateMet(v, p) : p.family().equals(tpl().family()); }

    /** The perks this character may pick now: the gate met (permanent values), not taken, not parked (parts 7-8). */
    public List<Data.Perk> perksOpen() {
        double[] v = skills(true);
        List<Data.Perk> l = new ArrayList<>();
        for (Data.Perk p : Data.PERKS.values()) if (!p.parked() && !hasPerk(p.name()) && gate(v, p) && !(p.name().equals("Comprehension") && has("Doomsday Prepper"))) l.add(p);
        return l;
    }

    /**
     * Takes a perk (02c §2): on the sheet, its numbers as a permanent effect; a bound one carries the thing named ("Nemesis:
     * raiders"); Tag! tags the skill named; Here and Now gives the XP to the next level. Returns what happened, "!" when refused.
     */
    public String takePerk(Data.Perk p, String bound) {
        if (perksDue() <= 0) return "! no perk to pick now (one every " + perkRate() + " levels)";
        if (p.parked()) return "! " + p.name() + " waits for part 8 (research)";
        if (hasPerk(p.name())) return "! " + p.name() + " is taken already";
        if (!gate(skills(true), p)) return "! the gate is not met: " + p.gate();
        String b = bound == null ? "" : bound.trim();
        if (p.bound() && b.isEmpty()) return "! name the thing " + p.name() + " is bound to";
        if (p.name().equals("Tag!")) {
            if (Rules.SKILLS.stream().noneMatch(s -> s.name().equals(b))) return "! Tag! needs one of the 15 skills";
            if (tags.contains(b)) return "! " + b + " is tagged already";
            tags.add(b);
        }
        perks.add(new Feat(b.isEmpty() ? p.name() : p.name() + ": " + b, p.gate(), p.effect()));
        if (p.hasNumbers())
            effects.add(new Effect(p.name(), "perk", "perk:" + p.name(), true, p.mods().clone(), new LinkedHashMap<>(p.other()), 0, null, 100));
        String more = "";
        if (p.name().equals("Here and Now")) more = " " + gainXp(Math.max(1, Rules.xpForLevel(level + 1) - xp));
        return (p.name() + (b.isEmpty() ? "" : ": " + b) + " taken." + more).trim();
    }

    /** TODO 68: a perk book's perk, taken as an extra (not a level's pick): the gate is checked by the reader ({@code Hauls.learnPerk}). */
    public static final String BOOK_GATE = "Book: ";

    public String takeBookPerk(Data.Perk p, String title) {
        perks.add(new Feat(p.name(), BOOK_GATE + title, p.effect()));
        if (p.hasNumbers())
            effects.add(new Effect(p.name(), "perk", "perk:" + p.name(), true, p.mods().clone(), new LinkedHashMap<>(p.other()), 0, null, 100));
        return p.name() + " learnt from the book (an extra perk)";
    }

    /** Takes the template's numbers (`data/species.json`, part 3). */
    public void applyTemplate(String name) {
        customTpl = null;
        Data.Template t = Data.CUSTOM.equals(name) ? Data.custom(genes) : Data.TEMPLATES.getOrDefault(name, Data.TEMPLATES.get("Human"));
        template = t.name();
        templateHp = t.hp();
        templateSkillPoints = t.skillPoints();
        templatePerkRate = t.perkRate();
        for (int i = 0; i < 7; i++) if (t.fixedAttr(i)) base[i] = 0;   // a fixed value takes no points (03b §1)
    }

    /** The template as it acts now: as born, with the gene therapies' genes in place of its own while they last (03d §1, §13). */
    public Data.Template tpl() {
        Data.Template base = baseTpl();
        if (therapies.isEmpty()) return base;
        // asked by the hundred thousand while a month passes round by round (the bots, 12-29: 14 s, a text built at every call): a number for a key
        long k = System.identityHashCode(base);
        for (Therapy t : therapies)
            if (t.active()) k = ((k * 1_000_003L + t.gene.hashCode()) * 1_000_003L + Double.hashCode(t.share())) * 1_000_003L + t.state.hashCode();
        if (k == therapyKey && therapyTpl != null) return therapyTpl;
        List<Data.Cover> cv = new ArrayList<>();
        for (Therapy t : therapies) if (t.active()) cv.add(new Data.Cover(t.g(), t.share(), t.state));
        therapyKey = k;
        return therapyTpl = Data.withTherapies(base, cv);
    }

    // ------------------------------------------------------------------ gene therapies (03d, RULED 11-17)
    /**
     * A gene therapy (`03d-THERAPIES.md`): one gene of the pool in its slot for a while; while it lasts its numbers replace those of
     * the template's gene in that slot (§1). {@code hours}: its time (§2: the tissue's years × the tier's, × 8 760), 0 = for good (a
     * partial template made in puberty, §8-§9); {@code elapsed} runs with game time unless the gene pump holds it (§10); the course
     * takes {@code courseLeft} hours before it acts. {@code state}: on · twisted (only its drawback, radiation, §5) · blend (only its
     * upside, the conflict roll's 6, §4).
     */
    public static final class Therapy {
        public String gene = "", state = "on", set = "";
        public double hours, elapsed, courseLeft;
        public boolean pumped;

        public Therapy() {}

        Therapy(String gene, double hours, double courseLeft, String state, String set) {
            this.gene = gene; this.hours = hours; this.courseLeft = courseLeft; this.state = state; this.set = set == null ? "" : set;
        }

        public Data.Gene g() { return Data.gene(gene); }
        public boolean active() { return g() != null && courseLeft <= 0 && (hours <= 0 || elapsed < hours); }
        /** Full for its time, half its numbers for its last quarter (§2). */
        public double share() { return hours > 0 && elapsed >= 0.75 * hours ? 0.5 : 1; }
        public double hoursLeft() { return hours <= 0 ? -1 : Math.max(0, hours - elapsed); }
    }

    /** The evolving organs ({@link Evolution}, `GMd-BODIES` §8): the points, the organ growing (its gene) and its hours left, the
     *  year's hours, a dying state not yet survived, the rads stage last seen; the genes grown for the base's bank. */
    public double evoPoints, evoLeft, evoYear;
    public String evoGrowing = "";
    public boolean evoDying;
    public int evoRadStage;
    public final transient List<String> evoGrown = new ArrayList<>();
    /** The organs at work (26th): the wrist sting's day and uses, no hunger stage this day (Vampire mitochondria), the Issti antibody's
     *  venomous kind, the pouch's items (ids: only a strip search finds them). */
    public int evoStingDay = -1, evoStings;
    /** {@link Bodies} (TODO 51): the discharge's day and uses; when he last drank blood, that it was his last meal; since when he stands rooted and when he is free (-1), his leaves in days. */
    public int zapDay = -1, zaps;
    public double bloodAt = -1e9, rootedAt = -1, rootsOut = -1, leafDays;
    public boolean bloodMeal;
    public boolean evoFed = true;
    public String evoVenom = "";
    public final List<String> pouch = new ArrayList<>();

    /** The gene therapies in force or in their course (03d). */
    public final List<Therapy> therapies = new ArrayList<>();
    /** When the gene pump was last refilled, on the game clock (03d §10: a refill a year); -1 = never. */
    public double pumpRefilled = -1;
    private transient Data.Template therapyTpl;
    private transient long therapyKey;
    /** What happened in the passing hours for the GM to hear (a therapy took, faded, wore off, radiation switched it off). */
    public final transient List<String> news = new ArrayList<>();
    /** Sounds the body makes (a shock, the heart stopping): the model has no player, the HUD plays them ({@link Sfx}). */
    public final transient List<String> cues = new ArrayList<>();

    /** The news since it was last read, or null. */
    public String takeNews() {
        if (news.isEmpty()) return null;
        String s = String.join("; ", news);
        news.clear();
        return s;
    }

    /**
     * The body as it is now, without the therapies: the template as born with the genes its mutations CHANGED (03b §7a) and the ghoul's
     * Necrosis gene (09b round 12) in their slots.
     */
    public Data.Template baseTpl() {
        Data.Template born = bornTpl();
        if (mutated.isEmpty() && !isGhoul()) return born;
        long now = bodySign();
        if (bodyNow != null && bodyBorn == born && bodySign == now) return bodyNow;   // unchanged: the genes are not made anew (12-29: a page of a mutated ghoul in pain stood the server still)
        bodyBorn = born;
        bodySign = now;
        return bodyNow = bodyMade(born);
    }

    private transient Data.Template bodyNow, bodyBorn;
    private transient long bodySign;

    /** What the body's genes are made of (the necrosis, the ghoul's path, each mutation's slot and steps), as one number. */
    private long bodySign() {
        long h = necrosis ? 7 : 3;
        if (ghoulPath != null) h = h * 1_000_003 + ghoulPath.hashCode();
        for (Mutated m : mutated) h = (h * 1_000_003 + (m.slot == null ? 0 : m.slot.hashCode())) * 1_000_003 + (m.steps == null ? 0 : m.steps.hashCode());
        return h;
    }

    private Data.Template bodyMade(Data.Template born) {
        List<Data.Gene> changed = bodyGenes(born);
        if (changed.isEmpty()) return born;
        List<Data.Cover> cv = new ArrayList<>();
        for (Data.Gene g : changed) cv.add(new Data.Cover(g, 1, "on"));
        return Data.withTherapies(born, cv);   // never told by the genes' names: another mutation in the slot of a healed one has the same (Muscle M1)
    }

    /** Is the body a ghoul: turned (the Necrosis gene), born one (the Ghoul template's gene), or a save before 0.68.0's turned one. */
    public boolean isGhoul() {
        if (necrosis) return true;
        Data.Template born = bornTpl();
        if (born.name().equals("Ghoul")) return true;
        for (Data.Gene g : born.genes()) if (g.slot().equals(Data.NECROSIS)) return true;
        return false;
    }

    /** The gene of how he looks (the Look slot, a therapy's too), "" nothing special. */
    String lookGene() { Data.Gene g = geneIn(tpl(), "Look"); return g == null ? "" : g.name(); }

    /** The born template's gene in a plain slot, or null. */
    private static Data.Gene geneIn(Data.Template t, String slot) {
        for (Data.Gene g : t.genes()) if (g.slot().equals(slot)) return g;
        return null;
    }

    /** The genes this body CHANGED, one a slot: each mutated slot's variant, and the Necrosis slot's (the Ghoul gene, or its stage). */
    List<Data.Gene> bodyGenes(Data.Template born) {
        List<Data.Gene> l = new ArrayList<>();
        for (Data.Recipe r : recipes(born)) { Data.Gene g = r.build(); if (g != null) l.add(g); }
        return l;
    }

    /** How each changed gene of this body is made (what a sample takes into the base's pool, 03b §7a). */
    public List<Data.Recipe> recipes() { return recipes(bornTpl()); }

    private List<Data.Recipe> recipes(Data.Template born) {
        Map<String, List<Mutated>> bySlot = new LinkedHashMap<>();
        for (Mutated m : mutated) if (m.steps != null && !m.steps.isEmpty()) bySlot.computeIfAbsent(m.slot, x -> new ArrayList<>()).add(m);
        boolean ghoul = isGhoul();
        List<String> path = ghoulPath == null ? List.of() : ghoulPath;
        boolean turned = ghoul && geneIn(born, Data.NECROSIS) == null;   // turned: the ghoul's own numbers are parts; born: its genes
        Set<String> slots = new LinkedHashSet<>(bySlot.keySet());
        if (ghoul) slots.addAll(Data.ghoulParts(path, turned).keySet());
        List<Data.Recipe> l = new ArrayList<>();
        for (String slot : slots) {
            if (slot.equals(Data.NECROSIS)) continue;
            List<Mutated> ms = bySlot.getOrDefault(slot, List.of());
            boolean part = ghoul && Data.ghoulParts(path, turned).containsKey(slot);
            Data.Gene b = geneIn(born, slot);
            List<Data.Step> steps = new ArrayList<>();
            for (Mutated m : ms) steps.addAll(m.steps);
            l.add(new Data.Recipe(b == null ? "" : b.name(), slot, ms.size(), steps, path, part, turned));
        }
        List<Mutated> nec = bySlot.getOrDefault(Data.NECROSIS, List.of());
        Data.Gene own = geneIn(born, Data.NECROSIS);
        if (ghoul && (own == null || !path.isEmpty() || !nec.isEmpty()) || !ghoul && !nec.isEmpty()) {
            List<Data.Step> steps = new ArrayList<>();
            for (Mutated m : nec) steps.addAll(m.steps);
            l.add(new Data.Recipe(own != null ? own.name() : ghoul ? "Ghoul" : "", Data.NECROSIS, nec.size(), steps, path, ghoul, turned));
        }
        return l;
    }

    /** The template as born (or as made in puberty), without the mutations' changes and the therapies. */
    public Data.Template bornTpl() {
        if (Data.CUSTOM.equals(template)) return customTpl != null ? customTpl : (customTpl = Data.custom(genes));
        Data.Template t = Data.TEMPLATES.getOrDefault(template, Data.TEMPLATES.get("Human"));
        if (keptGenes.isEmpty() || !t.name().equals("Ghoul")) return t;
        if (keptTpl == null || keptKey != keptGenes.hashCode()) {   // the genes kept, over the Ghoul template (round 11)
            List<Data.Cover> cv = new ArrayList<>();
            for (String n : keptGenes) { Data.Gene g = Data.GENES.get(n); if (g != null) cv.add(new Data.Cover(g, 1, "on")); }
            keptTpl = Data.withTherapies(t, cv);
            keptKey = keptGenes.hashCode();
        }
        return keptTpl;
    }

    /** The template's HP bonus, with the therapies' (Bone lattice's HP +5 over the template's gene in the Frame slot). */
    public int hpBonus() { return templateHp + tpl().hp() - bornTpl().hp(); }

    /** The therapy in a gene's place ({@link Data.Gene#key()}), or null. */
    public Therapy therapyIn(String key) {
        for (Therapy t : therapies) if (t.g() != null && t.g().key().equals(key)) return t;
        return null;
    }

    /** The template's own gene in a place, or null. */
    public Data.Gene templateGene(String key) {
        for (Data.Gene g : baseTpl().genes()) if (g.key().equals(key)) return g;
        return null;
    }

    /** The tissue's years (03d §2): fast-renewing 1, slow organs 2, muscle and bone 4, nerves (and the aptitudes) 6. */
    static int tissueYears(String slot) {
        return switch (slot) {
            case "Blood", "Immunity", "Skin", "Look" -> 1;
            case "Muscle", "Frame", "Sleep" -> 4;
            case "Pain", "Eyes", "Ears and nose", "Mind", "Temperament", "Aptitude" -> 6;
            default -> 2;
        };
    }

    static final double[] TIER_YEARS = {0, 1, 1.5, 2, 2.5};
    /** The course's length by tier (03d §2): a week, two weeks, a month, two months; a fashion course a day (§7). */
    static final double[] COURSE_HOURS = {0, 168, 336, 720, 1440};

    public static double therapyHours(Data.Gene g) { return tissueYears(g.slot()) * TIER_YEARS[g.tierNo()] * 8760; }

    static boolean fashion(Data.Gene g) { return g.name().startsWith("Fashion:"); }

    /** The ease of a change (03d §4): +2 another version of the same gene (a family), +1 a fast-renewing tissue, −1 nerves. */
    public static int ease(Data.Gene now, Data.Gene before) {
        int e = 0;
        if (before != null && !now.family().isEmpty() && now.family().equals(before.family())) e += 2;
        int y = tissueYears(now.slot());
        if (y == 1) e += 1;
        if (y == 6) e -= 1;
        return e;
    }

    /** The necroat's body, made to take changes (03d §11): the conflict roll +1, radiation never twists, no implant infections. */
    public boolean madeForChange() { return other("therapy_steady") > 0; }   // TODO 269: by its key, not by its name

    /** An Immunity therapy of T2 or more: a T I-II implant's infection roll halved (03d §10). */
    public boolean immunityTherapy() {
        for (Therapy t : therapies) if (t.active() && t.g().slot().equals("Immunity") && t.g().tierNo() >= 2) return true;
        return false;
    }

    /**
     * The course's chance (TODO 54, RULED 11-29: *"roll only done under the skill check level"*, as surgery): a critical check of the
     * therapist's Medicine × the place × the tier's (T1 1.2 · T2 1 · T3 0.8 · T4 0.6) × 1.1 a point of ease against 100: sure at 100.
     */
    public static double therapyChance(double medicine, double place, int tier, int ease) {
        double tf = switch (tier) { case 1 -> 1.2; case 2 -> 1.0; case 3 -> 0.8; default -> 0.6; };
        return Rules.criticalChance(Math.max(0, medicine * place * tf * Math.pow(1.1, ease)), 100);
    }

    /** TODO 55 (RULED 11-29): the therapist's high Medicine eases the conflict roll: +1 at 100, +2 at 150, no more. */
    public static int medicineEase(double medicine) { return medicine >= 150 ? 2 : medicine >= 100 ? 1 : 0; }

    /**
     * The course rolled (TODO 54): sure at 100 %, else a d100 at the chance; a failure's d100 [mine, EXAMPLE]: 1-70 wasted, 71-95 the
     * body fights the course (its sickness twice as long), 96-100 it lands astray (a mutation). Null when it takes, else the log's tail.
     */
    private String course(double ch, int tier, String what, boolean sick, Random rnd, StringBuilder sb) {
        if (Rules.sure(ch)) { sb.append(": the course sure (Medicine × the place × the tier ≥ 100)"); if (sick) courseSickness(tier, what, 1); return null; }
        int d = 1 + rnd.nextInt(100);
        sb.append(": the course ").append(Math.round(ch)).append(" %, rolled ").append(d);
        if (Feats.passes(this, d, ch)) { if (d > ch) sb.append(", LUCKY BREAK"); if (sick) courseSickness(tier, what, 1); return null; }
        int f = 1 + rnd.nextInt(100);
        if (f <= 70) { if (sick) courseSickness(tier, what, 1); return ": FAILED (" + f + "), the course wasted (its fever all the same)"; }
        if (f <= 95) { courseSickness(tier, what, 2); return ": FAILED (" + f + "), the body fights the course: wasted, its sickness twice as long"; }
        if (sick) courseSickness(tier, what, 1);
        return ": FAILED (" + f + "), it lands astray: a mutation (" + rollMutation(rnd) + ")";
    }

    /** Why this gene cannot go into this body as a therapy, or null (03d §1: no organ ever, no shape gene in a grown body). */
    public String therapyBar(Data.Gene g, boolean puberty) {
        if (synthetic()) return "a machine takes no gene therapy";
        if (g.slot().equals("ORGAN")) return g.name() + " is an organ: never a therapy, only a graft (03e)";
        if (!g.adult() && !puberty) return g.name() + " shapes a growing body: only in puberty (03d §1, §8)";
        return null;
    }

    /** The course's sickness (03d §2): T1 two days of mild fever, T2 four days of fever, T3-T4 a week of fever with S −1, E −1. */
    void courseSickness(int tier, String what) { courseSickness(tier, what, 1); }

    /** The same, {@code times} as long (TODO 54's fumble: the body fights the course). */
    void courseSickness(int tier, String what, int times) {
        int[] m = new int[7];
        if (tier >= 3) { m[Rules.S] = -1; m[Rules.E] = -1; }
        add(new Effect("Fever: the " + what + " course", "therapy", "", false, m, new LinkedHashMap<>(), (tier <= 1 ? 48 : tier == 2 ? 96 : 168) * times, null, 100));
    }

    /**
     * Gives one gene as a therapy (03d §1-§6, RULED 11-17; by Medicine, TODO 54): the course a critical check of the therapist's Medicine,
     * the place and the tier (×1.1 a point of ease, §6), and its sickness; over a therapy in the same place the conflict roll (§4: d6 +
     * the ease + his high Medicine's, TODO 55, the necroat +1); over the template's own gene it is simply laid on. The same gene again = a booster (§2: the clock reset).
     * {@code roll} false = no rolls (the GM's own); {@code puberty} = for good, the shape genes allowed (§8). Returns the log.
     */
    public String giveTherapy(Data.Gene g, double medicine, double place, boolean puberty, boolean roll, Random rnd) {
        String bar = therapyBar(g, puberty);
        if (bar != null) return "! " + bar;
        Therapy old = therapyIn(g.key());
        if (old != null && old.gene.equals(g.name()) && !puberty) {
            old.elapsed = 0;
            return "a booster of " + g.name() + ": its clock starts again (" + SheetView.hours(old.hours) + "), at half the course's price";
        }
        StringBuilder sb = new StringBuilder(g.name() + " (" + g.tier() + ", the " + g.slot() + " slot)");
        int ease = ease(g, old != null ? old.g() : templateGene(g.key()));
        if (roll) {
            sb.append(" (Medicine ").append(Math.round(medicine)).append(" × the place ").append(Txt.f(place)).append(" × the tier, ease ").append(ease).append(")");
            String failed = course(therapyChance(medicine, place, g.tierNo(), ease), g.tierNo(), g.name(), !fashion(g), rnd, sb);
            if (failed != null) return sb.append(failed).toString();
        } else if (!fashion(g)) courseSickness(g.tierNo(), g.name());
        sb.append(place(g, puberty ? 0 : therapyHours(g), fashion(g) ? 24 : COURSE_HOURS[g.tierNo()], "", medicine, ease, roll, rnd));
        return sb.toString();
    }

    /**
     * Gives a shop set (03d §9, DRAFT 2 11-18): one course and one roll at its highest tier, no conflicts inside it; an adult gets it
     * for 15 years without its shape and organ genes, in puberty it is for good (a partial template) without the organs.
     */
    public String giveSet(Data.GeneSet s, double medicine, double place, boolean puberty, boolean roll, Random rnd) {
        if (synthetic()) return "! a machine takes no gene therapy";
        List<Data.Gene> gs = new ArrayList<>();
        List<String> left = new ArrayList<>();
        for (String n : s.genes()) {
            Data.Gene g = Data.GENES.get(n);
            if (g == null) continue;
            if (therapyBar(g, puberty) != null) left.add(n + (g.slot().equals("ORGAN") ? " (an organ: a graft, 03e)" : " (puberty only)"));
            else gs.add(g);
        }
        if (gs.isEmpty()) return "! nothing of " + s.name() + " takes in this body";
        int top = 1;
        for (Data.Gene g : gs) top = Math.max(top, g.tierNo());
        StringBuilder sb = new StringBuilder("the " + s.name() + " set");
        if (roll) {
            sb.append(" (Medicine ").append(Math.round(medicine)).append(" × the place ").append(Txt.f(place)).append(" × tier ").append(Rules.roman(top)).append(")");
            String failed = course(therapyChance(medicine, place, top, 0), top, s.name(), true, rnd, sb);
            if (failed != null) return sb.append(failed).toString();
        } else courseSickness(top, s.name());
        for (Data.Gene g : gs) {
            Therapy old = therapyIn(g.key());
            sb.append("; ").append(g.name()).append(place(g, puberty ? 0 : 15 * 8760, COURSE_HOURS[top], s.name(), medicine,
                    ease(g, old != null ? old.g() : templateGene(g.key())), roll, rnd));
        }
        if (!left.isEmpty()) sb.append("; not given: ").append(String.join(", ", left));
        return sb.toString();
    }

    /** Puts a gene into its place: the conflict roll over a therapy already there (03d §4), else laid on. Returns its part of the log. */
    private String place(Data.Gene g, double hours, double course, String set, double medicine, int ease, boolean roll, Random rnd) {
        Therapy old = therapyIn(g.key());
        String when = course > 0 ? " (it takes in " + SheetView.hours(course) + ", then " + (hours <= 0 ? "for good" : "for " + SheetView.hours(hours)) + ")" : "";
        if (old == null) {
            therapies.add(new Therapy(g.name(), hours, course, "on", set));
            Data.Gene own = templateGene(g.key());
            return ": laid on" + (own == null ? " an empty slot" : " over the template's " + own.name()) + when;
        }
        if (!roll) {
            therapies.remove(old);
            therapies.add(new Therapy(g.name(), hours, course, "on", set));
            return ": replaces " + old.gene + when;
        }
        int d6 = 1 + rnd.nextInt(6);
        int high = medicineEase(medicine);
        int r = d6 + high + ease + (madeForChange() ? 1 : 0);
        String head = ": over " + old.gene + ", d6 " + d6 + " + Medicine " + high + " + ease " + ease
                + (madeForChange() ? " + 1 (made for change)" : "") + " = " + r;
        if (r <= 1) { therapies.remove(old); return head + ": a TWIST, both gone and a mutation instead (" + rollMutation(rnd) + ")"; }
        if (r == 2) { therapies.remove(old); return head + ": BOTH OFF, the slot empty until a new course (the old fades in days, the new never comes)"; }
        if (r == 3) return head + ": the OLD HOLDS, the new is wasted";
        therapies.remove(old);
        therapies.add(new Therapy(g.name(), hours, course, r >= 6 ? "blend" : "on", set));
        return head + (r >= 6 ? ": a BLEND, its upside without any drawback (\"better than they promised\")" : ": the new replaces the old") + when;
    }

    /** A gene of his own from now on, for good, with no course and no roll (*You Are What You Eat*): in its slot over what was there. */
    void born(Data.Gene g) {
        therapies.removeIf(t -> t.g() != null && t.g().key().equals(g.key()));
        therapies.add(new Therapy(g.name(), 0, 0, "on", ""));
        bodyNow = null;
    }

    /** How many therapies a fitted gene pump holds (03d §10: T III one, T IV two [the two mine]); 0 without one or broken. */
    public int pumpSlots() {
        for (Effect e : implants()) if (e.name().startsWith("Gene Pump")) return e.condition() <= 0 ? 0 : e.name().endsWith("Tier IV") ? 2 : 1;
        return 0;
    }

    /** The pump fed: refilled within the year (03d §10). */
    public boolean pumpFed() { return pumpSlots() > 0 && pumpRefilled >= 0 && now() - pumpRefilled < 8760; }

    /** One game hour of the therapies: the course runs, then the clock (not while the fed pump holds it), the fading, the end. */
    void therapyHour() {
        int held = 0;
        boolean fed = pumpFed();
        for (Iterator<Therapy> it = therapies.iterator(); it.hasNext(); ) {
            Therapy t = it.next();
            if (t.g() == null) { it.remove(); continue; }
            if (t.courseLeft > 0) {
                t.courseLeft -= 1;
                if (t.courseLeft <= 0) news.add("the " + t.gene + " therapy has taken");
                continue;
            }
            if (t.hours <= 0) continue;
            if (t.pumped && fed && held < pumpSlots()) { held++; continue; }
            double before = t.elapsed;
            t.elapsed += 1;
            if (before < 0.75 * t.hours && t.elapsed >= 0.75 * t.hours)
                news.add("the " + t.gene + " therapy fades: half its numbers for its last quarter (a booster resets it)");
            if (t.elapsed >= t.hours) { it.remove(); news.add("the " + t.gene + " therapy has worn off"); }
        }
    }

    static int radStage(double rads) { return rads >= 600 ? 4 : rads >= 450 ? 3 : rads >= 300 ? 2 : rads >= 150 ? 1 : 0; }

    /**
     * Radiation crossing a stage upward (150, 300, 450, 600: 03d §5, AGREED 11-17): every active therapy rolls d100 against 10 % × the
     * stage, halved at Rad resistance 50 % and more, halved for the others by an active Radiation-slot therapy; stages 1-2 switch it
     * off, 3-4 twist it (only its drawback for the rest of its time; on 01-05 a mutation instead); the necroat's are only switched off.
     * The template's genes and a partial template made in puberty never.
     */
    public void radiationRolls(double before, double after, Random rnd) {
        int s0 = radStage(before), s1 = radStage(after);
        if (s1 <= s0 || therapies.isEmpty()) return;
        boolean resist = resistances()[1] >= 50, made = madeForChange();
        for (int st = s0 + 1; st <= s1; st++) {
            boolean shield = false;
            for (Therapy t : therapies) if (t.active() && t.g().slot().equals("Radiation")) shield = true;
            for (Iterator<Therapy> it = therapies.iterator(); it.hasNext(); ) {
                Therapy t = it.next();
                if (!t.active() || t.hours <= 0) continue;
                double ch = 10 * st * (resist ? 0.5 : 1) * (shield && !t.g().slot().equals("Radiation") ? 0.5 : 1);
                int d = 1 + rnd.nextInt(100);
                if (d > ch || Feats.escapes(this)) continue;
                if (st <= 2 || made) { it.remove(); news.add("radiation (stage " + st + ", " + Math.round(ch) + " %, rolled " + d + ") switched the " + t.gene + " therapy off"); }
                else if (d <= 5) { it.remove(); news.add("radiation twisted the " + t.gene + " therapy into a mutation: " + rollMutation(rnd)); }
                else { t.state = "twisted"; news.add("radiation (stage " + st + ", rolled " + d + ") twisted the " + t.gene + " therapy: only its drawback for the rest of its time"); }
            }
        }
    }

    /** A roll on the mutation table (03b §7) with no rads spent: a therapy's twist (03d §4, §5). */
    String rollMutation(Random rnd) {
        int d = 1 + rnd.nextInt(100);
        int score = Rules.mutationScore(d, attr(Rules.L, true), 100);
        String cat = Rules.mutationCategory(score);
        return cat + ": " + applyMutation(cat, rnd);
    }

    /**
     * A mutation hits the body (03b §7a; 09b round 12, Marek 11-23, verbatim: *"I think there should be a system where the selected random
     * mutation is applied to selected random gene slot creating a new gene."*; the catalogue, rounds 13-14): the grade's steps on the dials
     * ({@link Data#rollMutation}) land in a random slot of the 21 ({@link Data#mutableSlots}): its gene (the template's, or the plain human's)
     * becomes a NEW gene; a body change (the tumour, a withered limb, a blind eye) is no gene. Returns what happened.
     */
    String applyMutation(String category, Random rnd) {
        Data.Rolled r = Data.rollMutation(category, rnd);
        if (r.bodyChange() != null) {
            Data.Mutation m = Data.mutation(r.bodyChange());
            add(new Effect("Mutation: " + r.bodyChange(), "mutation", "", true, m == null ? new int[7] : m.mods().clone(),
                    m == null ? new LinkedHashMap<>() : new LinkedHashMap<>(m.other()), 0, null, 100));
            return r.bodyChange() + (m != null && !m.notes().isEmpty() ? " (" + m.notes() + ")" : "") + ": a body change, no gene";
        }
        List<String> slots = Data.mutableSlots();
        return applySteps(slots.get(rnd.nextInt(slots.size())), r.steps());
    }

    /** The steps change the gene of a slot (03b §7a). Returns what happened. */
    String applySteps(String slot, List<Data.Step> steps) {
        Data.Gene before = geneIn(baseTpl(), slot);
        Mutated m = new Mutated(slot, steps);
        mutated.add(m);
        bodyNow = null;
        Data.Gene now = geneIn(baseTpl(), slot);
        return m.text() + " in the " + slot + " slot: " + (before == null ? "the plain " + slot : before.name()) + " → "
                + (now == null ? "?" : now.name() + " (load " + (now.load() >= 0 ? "+" : "") + now.load() + ")");
    }

    /** The GM undoes a mutation's change to a gene (03b §7a): the slot loses it. Returns what was undone. */
    public String undoMutation(int i) {
        if (i < 0 || i >= mutated.size()) return "no such mutation";
        Mutated m = mutated.remove(i);
        bodyNow = null;
        return "the mutation (" + m.text() + ") undone in the " + m.slot + " slot";
    }

    /** How many mutations the body took: the genes changed and the body changes (and a save's old ones, before 0.68.0). */
    public int mutationCount() {
        return mutated.size() + (int) effects.stream().filter(e -> "mutation".equals(e.source())).count();
    }


    // ------------------------------------------------------------------ attributes
    /**
     * An attribute: its points + the template's modifier (03b §1: the modifier moves both ends, min 1 + mod, max 10 + mod), or the
     * template's fixed value; then the effects. {@code permanentOnly} leaves out the temporary ones (level-up reads those). The
     * current survival stages add their effects to the "now" value only; no clamp, so Paralyzed by Pain's Agility −99 leaves no AP.
     */
    public int attr(int i, boolean permanentOnly) {
        return permanentOnly ? attr(i, true, false) : attr(i, false, ignoresPain());
    }

    private int attr(int i, boolean permanentOnly, boolean withoutPain) { return attr(i, permanentOnly, withoutPain, permanentOnly ? List.of() : stages()); }

    /** {@code sts}: his stages now, read once for all seven. */
    private int attr(int i, boolean permanentOnly, boolean withoutPain, List<String> sts) {
        Data.Template t = tpl();
        int v = t.fixedAttr(i) ? t.fixed()[i] : base[i] + t.mods()[i];
        boolean fixer = fixerOn();
        for (Effect e : effects) if ((e.permanent() || !permanentOnly) && !(fixer && withdrawal(e))) v += e.mod(i);
        if (!permanentOnly) v += armourMod(i);   // a whole power armour's Strength (05c): worn, never read by level-up
        // Night Person (02c; a trait or its gene): I and P +1 at night, -1 by day; a temporary value, so level-up never reads it
        if (!permanentOnly && (i == Rules.I || i == Rules.P) && has("Night Person")) v += night() ? 1 : -1;
        if (!permanentOnly && i == Rules.C && Evolution.bared(this)) v -= 1;   // keratin plates bared (GMd-BODIES §8)
        if (!permanentOnly) {
            // the limit gates (part 4 §3.5, RULED 11-15): Minor and Advanced stages never take an attribute below 1; the worse ones can
            int gated = 0;
            for (String st : sts) {
                if (withoutPain && isPainStage(st)) continue;
                Data.EffectRow r = Data.EFFECTS.get(st);
                if (r != null && Rules.gated(st)) gated += Genes.starved(this, st, i, r.mods()[i]);
            }
            v = gated < 0 ? Math.max(Math.min(v, 1), v + gated) : v + gated;
            for (String st : sts) {
                if (withoutPain && isPainStage(st)) continue;
                Data.EffectRow r = Data.EFFECTS.get(st);
                if (r != null && !Rules.gated(st)) v += Genes.starved(this, st, i, r.mods()[i]);
            }
            if (i == Rules.P) v += gasPenalty()[0] - hearingLoss();   // 03b §3c: the gas, the ears
            if (i == Rules.P && lightHurts()) v -= 2;   // Cateye (04i §6a): in the sun or after a flash
            if ((i == Rules.P || i == Rules.I) && (badAirRounds >= 600 || (baseBadAir && !outside))) v -= 1;   // an hour of bad air (03b §3c), the base's (186)
        }
        return v;
    }

    /** The lowest and highest an attribute may be at creation (03b §1): 1 + mod to 10 + mod, never below 1; a fixed value both. */
    public int[] attrRange(int i) {
        Data.Template t = tpl();
        if (t.fixedAttr(i)) return new int[]{t.fixed()[i], t.fixed()[i]};
        return new int[]{Math.max(1, 1 + t.mods()[i]), 10 + t.mods()[i]};
    }

    /** The sum of the points (the fixed attributes take none). */
    public int pointsSpent() {
        int s = 0;
        for (int i = 0; i < 7; i++) if (!tpl().fixedAttr(i)) s += base[i];
        return s;
    }

    /** Null if the points are legal for the template (03b §1), else why not. */
    public String checkPoints() {
        Data.Template t = tpl();
        for (int i = 0; i < 7; i++) {
            if (t.fixedAttr(i)) continue;
            if (base[i] < 1 || base[i] > 10) return Rules.SPECIAL[i] + " takes 1 to 10 points (has " + base[i] + ")";
            if (base[i] + t.mods()[i] < 1)
                return Rules.SPECIAL[i] + " would be " + (base[i] + t.mods()[i]) + ": never below 1, so at least " + (1 - t.mods()[i]) + " points";
        }
        if (pointsSpent() != attributePoints()) return "the points add up to " + pointsSpent() + "; a " + t.name() + " has " + attributePoints();
        return null;
    }

    /** The attribute points to place: the template's and the CoS shop's free points (TODO 97, never above 10 an attribute). */
    public int attributePoints() { return tpl().attributePoints() + Cos.attrPoints(this); }

    /** Occultism (03f §3) shows a word, never its number, unless the CoS shop opened it for him (TODO 100). */
    public boolean hidden(String skill) { return Rules.HIDDEN.contains(skill) && !unlocked.contains(skill); }

    /** The sum of an effect value over the effects ({@code permanentOnly}: level-up's view). */
    public double other(String key, boolean permanentOnly) {
        double s = tpl().other().getOrDefault(key, 0.0);   // the template's genes (03c: Thick-Skinned's −1 AP, Twitchy's +10 Initiative)
        boolean fixer = fixerOn();
        for (Effect e : effects) if ((e.permanent() || !permanentOnly) && !(fixer && withdrawal(e))) s += e.other(key);
        return s;
    }

    public double other(String key) { return other(key, false); }

    /** The gear his body has built in (an effect's {@code gear:<item>}, the CoS shop's 12-12: a detector and a Geiger counter): it counts as carried. */
    public List<String> builtInGear() {
        java.util.Set<String> keys = new java.util.LinkedHashSet<>();
        for (String k : tpl().other().keySet()) if (k.startsWith("gear:")) keys.add(k);
        for (Effect e : effects) for (String k : e.other().keySet()) if (k.startsWith("gear:")) keys.add(k);
        List<String> l = new ArrayList<>();
        for (String k : keys) if (other(k) > 0) l.add(k);
        return l;
    }

    /**
     * The strongest of an effect value, not their sum: the stimulants' sleep stages (`04j` §7a, RULED 11-27: *"yes, all is fine"*:
     * several stimulants do not add, the strongest counts).
     */
    public double maxOther(String key) {
        double m = 0;
        for (Effect e : effects) m = Math.max(m, e.other(key));
        return m;
    }

    /** A chem's withdrawal stage. */
    static boolean withdrawal(Effect e) { return e.source().equals("chem") && e.name().endsWith(STAGE_NAMES[2]); }

    /** Fixer runs (`04i` §6a, RULED 11-27): every withdrawal's penalties are off while it works; the dependence stays. */
    public boolean fixerOn() {
        for (Effect e : effects) if (e.other().getOrDefault("withdrawal_off", 0.0) > 0) return true;
        return false;
    }

    static boolean isPainStage(String stage) { return stage.endsWith(" Pain") || stage.equals("Paralyzed by Pain"); }

    /** The Pain a painkiller leaves felt (04c §4b: the stage is read from Pain − its strength; the bar itself stays). */
    public double painFelt() {
        Double pain = survival.get(Rules.Stat.PAIN);
        return pain == null ? 0 : Math.max(0, pain + other("pain_felt"));
    }

    /** The Pain a hit adds is multiplied by this: the Pain Editor ×½, a mutation's Twitch Muscles ×1.5. */
    public double painGain() { return Math.max(0, tpl().painGain() * (1 + other("pain_gain"))); }

    /** The Survival the Pain check reads: as it is now, leaving out the Pain stage's own effects (else the pain would fail itself). */
    public double painCheckSurvival() {
        int[] a = new int[7];
        List<String> sts = stages();
        for (int i = 0; i < 7; i++) a[i] = attr(i, false, true, sts);
        int s = Rules.skillIndex("Survival");
        return Rules.SKILLS.get(s).base().applyAsDouble(a) + points[s] + skillBonus("Survival", false);
    }

    /**
     * The workbook's note on Pain: *"Passing Survival check with pain value allows you to ignore pain effects."*, a check with no
     * roll (Marek 11-14: *"with Survival 75, you automatically pass the check on pain 0-75."*).
     */
    public boolean ignoresPain() {
        double pain = painFelt();
        return pain > 0 && Rules.check(painCheckSurvival() + Genes.painIgnored(this), pain);   // TODO 269: Warrior ignores 10 more
    }

    /**
     * A survival stage's own value beyond the attributes, summed: Paralyzed by Pain's AP −99 (Marek 11-19: *"I should have only meant
     * "can't act". ... just remove 99 AP instead."*). A Pain stage counts only while the pain is felt (the Survival check).
     */
    public double stageOther(String key) {
        double s = 0;
        boolean ignore = ignoresPain();
        for (String st : stages()) {
            if (ignore && isPainStage(st)) continue;
            Data.EffectRow r = Data.EFFECTS.get(st);
            if (r != null) s += r.other().getOrDefault(key, 0.0);
        }
        return s;
    }

    /** The current survival stages (their maxima read permanent values, so this never loops back into itself). */
    public List<String> stages() {
        List<String> l = new ArrayList<>();
        for (Rules.Stat st : Rules.Stat.values()) {
            Double v = survival.get(st);
            if (v == null) continue;
            String s = stageOf(st, st == Rules.Stat.PAIN ? painFelt() : v, max(st));
            if (st == Rules.Stat.SLEEP) s = Rules.better(s, (int) Math.round(maxOther("sleep_stages")));   // the stimulants: the debt stays (04j §7a)
            if (s != null) l.add(s);
        }
        return l;
    }

    /** A stat's current stage (Pain by the Pain felt), or null. */
    public String stageNow(Rules.Stat st) {
        Double v = survival.get(st);
        return v == null ? null : stageOf(st, st == Rules.Stat.PAIN ? painFelt() : v, max(st));
    }

    /** Critical or Deadly Hypothermia: the freezing man's drowsiness (04j §7g; the Swiss stage 2, 28-32 °C: shivering stops, the mind dims). */
    public boolean freezing() { return Rules.level(stageNow(Rules.Stat.HYPOTHERMIA)) >= 3; }

    /**
     * What keeps him awake in his rest (04j §7g, RULED 11-27; the research [real], the stages and hours [mine]): null = nothing;
     * "!causes" = no sleep at all while it lasts (Critical Pain or worse, Critical or worse Starvation, Dehydration or Hyperthermia,
     * Advanced Hypothermia, a strong stimulant working); "causes" = the first hour of each rest (the fight's first hour, the Advanced
     * stages, Minor Hypothermia's shivering, caffeine). Valerian or hops take the first kind off; a sedative (diazepam, an opioid,
     * alcohol) puts him to sleep through all of it; the freezing fall asleep at once.
     */
    public String keptAwake() {
        if (other("depressant") > 0 || other("sedation") > 0 || freezing()) return null;
        List<String> none = new ArrayList<>(), first = new ArrayList<>();
        for (Rules.Stat st : List.of(Rules.Stat.PAIN, Rules.Stat.FOOD, Rules.Stat.WATER, Rules.Stat.HYPERTHERMIA)) {
            String s = stageNow(st);
            int lv = Rules.level(s);
            if (lv >= 3) none.add(s); else if (lv == 2) first.add(s);
        }
        String cold = stageNow(Rules.Stat.HYPOTHERMIA);
        int lc = Rules.level(cold);
        if (lc == 2) none.add(cold); else if (lc == 1) first.add(cold + " (shivering)");
        double stim = maxOther("sleep_stages");
        if (stim >= 2) none.add("a stimulant still working"); else if (stim >= 1) first.add("caffeine");
        if (now() - fightEndedAt < 1) first.add("the fight just over");
        if (!none.isEmpty()) return "!" + String.join(", ", none);
        if (other("sleep_aid") > 0) return null;   // valerian, hops: the lighter causes' hour off (Marek: *"yes, it is good"*)
        return first.isEmpty() ? null : String.join(", ", first);
    }

    /** The hour's lying awake (04j §7g): sets {@link #lyingAwake} for this hour (no Sleep gained, still rest) and says why, or null. */
    public String lyingAwakeHour() {
        lyingAwake = false;
        if (!sleeping || dead || inArrest()) return null;
        String k = keptAwake();
        if (k == null) return null;
        boolean all = k.startsWith("!");
        if (!all && restRun > 0) return null;
        lyingAwake = true;
        return "Lying awake: " + (all ? k.substring(1) + " (no sleep while it lasts)" : k + " (the first hour of your rest)") + "; it still counts as rest";
    }

    /** Staying awake while freezing [mine, EXAMPLE]: Endurance × 10 % an hour (at most 95 %). */
    static double stayAwake(int endurance) { return Math.min(0.95, 0.1 * endurance); }

    /** Critical or Deadly Hypothermia, awake (04j §7g): each hour an Endurance check, failed = he falls asleep where he is. */
    public String freezingHour(Random r) {
        if (sleeping || dead || inArrest() || !freezing()) return null;
        if (r.nextDouble() < stayAwake(attr(Rules.E, false)) || Feats.breaks(this)) return null;
        sleeping = true;
        working = false;
        restRun = 0;
        return "The cold's drowsiness: you fall asleep where you are (" + stageNow(Rules.Stat.HYPOTHERMIA) + ", the Endurance check failed); asleep you make no heat";
    }

    /** A stat's stage for THIS body: a glowing ghoul's rads give its bonus, never radiation sickness (03b §7b, round 9). */
    public String stageOf(Rules.Stat st, double v, double max) {
        if (st == Rules.Stat.RADS && glowing()) return Rules.glowStage(v);
        if (st == Rules.Stat.FOOD && other("hunger_sooner") > 0) v = Math.max(0, v - 0.2 * max);   // Vampire mitochondria: hunger a stage sooner
        // TODO 269, 48: a gene that moves a heat or cold stage (sweat, fur, fat, tolerance, the husk's dry skin) moves the bar by a stage
        if (st == Rules.Stat.HYPERTHERMIA) v = Math.max(0, v - Genes.STAGE * Genes.heatShift(this) * max);
        if (st == Rules.Stat.HYPOTHERMIA) v = Math.max(0, v - Genes.STAGE * Genes.coldShift(this) * max);
        return Rules.stage(st, v, max);
    }

    public int[] attrs(boolean permanentOnly) {
        int[] a = new int[7];
        boolean painless = !permanentOnly && ignoresPain();
        List<String> sts = permanentOnly ? List.of() : stages();
        for (int i = 0; i < 7; i++) a[i] = attr(i, permanentOnly, painless, sts);
        return a;
    }

    // ------------------------------------------------------------------ skills
    /** The template's skill bonus (the Ent's Survival +50) + the effects' ("skill:Guns" of a memory chip). */
    public double skillBonus(String skill, boolean permanentOnly) {
        return tpl().skills().getOrDefault(skill, 0.0) + other("skill:" + skill, permanentOnly) + (permanentOnly ? 0 : armourSkill(skill) + Laurels.skill(this, skill));
    }

    /** TODO 57 ({@link Lead}): what his leader lends to every skill now, who he is, the DT his loyalty gives; counted anew every second. */
    public transient double led;
    public transient String ledBy = "";
    public transient int guard;

    /** The skills now: his own and what his leader lends (never to the hidden one). */
    public double[] skills() {
        double[] v = unled();
        if (led > 0) for (int i = 0; i < v.length; i++) if (!Rules.HIDDEN.contains(Rules.SKILLS.get(i).name())) v[i] = Math.max(v[i], Math.min(Rules.SKILL_MAX, v[i] + led));
        return v;
    }

    /** The skills now without a leader's part. */
    public double[] unled() { return skills(false); }

    public double[] skills(boolean permanentOnly) {
        int[] a = attrs(permanentOnly);
        double[] v = new double[Rules.SKILLS.size()];
        for (int i = 0; i < v.length; i++)
            v[i] = Rules.SKILLS.get(i).base().applyAsDouble(a) + (Rules.DERIVED.containsKey(Rules.SKILLS.get(i).name()) ? 0 : points[i])
                    + skillBonus(Rules.SKILLS.get(i).name(), permanentOnly);
        for (int i = 0; i < v.length; i++) v[i] = Math.min(Rules.SKILL_MAX, v[i]);
        for (java.util.Map.Entry<String, String> d : Rules.DERIVED.entrySet()) v[Rules.skillIndex(d.getKey())] += v[Rules.skillIndex(d.getValue())] / 2;   // 28th
        return v;
    }

    public double skill(String name) { return Rules.combined(name) ? Rules.skillValue(skills(), name) : skills()[Rules.skillIndex(name)]; }

    /** The hidden skill (03f §3): 2 I + 2 L, its points, the template's and the implants' (its number is the GM's). */
    public double occultism() { return skill("Occultism"); }

    // ------------------------------------------------------------------ derived
    /** Read from permanent values (a hangover does not cut the maximum), without the survival stages: the stages' maxima read this. */
    public int hpMaxBase() {
        int extra = 0;
        if (has("Medical Marvel")) extra += 5;
        return Rules.hpMax(lagAttrs != null ? lagAttrs : attrs(true), hpBonus()) + extra + (int) Math.round(other("hp_max", true));   // 04 §3.10
    }

    /**
     * The maximum with the survival stages' own HP Max (the workbook's column: poison −3/−5/−10, Deadly Anemia −8, the heat −5; radiation's
     * moved to the healing rate, 04 §3.8 RULED 11-15), at least 1 [the floor mine].
     */
    public int hpMax() { return Math.max(1, hpMaxBase() + (int) Math.round(stageOther("hp_max") + other(Laurels.PLEDGED))); }

    public int apMax() {
        int extra = 0;
        if (has("Brittle Bones")) extra += 2;
        int ap = Math.max(0, Rules.ap(attrs(false)) + extra + (int) Math.round(other("ap") + stageOther("ap")) + gasPenalty()[2]   // riot gas AP −2 (03b §3c)
                + CLASS_AP[armourClass()]);   // the armour's class (05c §3b)
        int tier = loadTier();
        return tier >= 3 ? 0 : tier == 2 ? ap / 2 : ap;   // round 11: over half again the load halves the AP, over double none
    }

    // ------------------------------------------------------------------ the load (02; `09b` round 11)
    /*
     * Marek 11-23, round 11, verbatim: *"Fallout 2's pounds - covert it to kg."* · *"overloading - I would say up to +50%, it just means
     * half speed of movement and getting tired faster (and using more food, water and oxygen). Then +50% to +100% means AP halved as well
     * and using even more. And more than that would mean no AP, like with paralyzed."* · *""the plugin doesn't add up what you carry." - it
     * should - please add that function. It should work with inventory."* The needs ×1.5 and ×2 [mine, EXAMPLE].
     */
    /** What he carries now, in kg: the inventory and the armour worn (set each second by the HUD; {@link Items#weight}). */
    public transient double carriedKg;
    /**
     * A pound in OUR kg (09b round 12, Marek 11-23, verbatim: *"If the numbers have needlessly long decimal expansion and it does not allow
     * players to bring in more items, please consider instead convert it to kg with cruder "×0.5"."*): ×0.5, not 0.4536 (round 11's).
     */
    static final double LB = 0.5;

    /**
     * The capacity in kg: Fallout 2's 25 + 25 × S + Athletics pounds (Small Frame 25 + 15 × S; Strong Back +50, Hoarder +25) × 0.5,
     * the Raccoon frame's ×½, + the artifacts' kg (the feather stone +15, the float −10). The Hoarder's own −1 does not lower it.
     */
    public double capacityKg() {
        int st = attr(Rules.S, false) - (int) Math.round(effectMod("hoarder", Rules.S));
        st = armStrength(st, true) + (int) Math.round(carryStrength());   // TODO 49: his arms' own; a load exoskeleton carries by itself
        double ath = skills()[Rules.skillIndex("Athletics")];
        double lb = 25 + (has("Small Frame") ? 15 : 25) * st + ath + (hasPerk("Strong Back") ? 50 : 0) + (has("Hoarder") ? 25 : 0);
        double kg = lb * LB;
        for (Data.Gene g : tpl().genes()) if (g.name().equals("Raccoon frame")) kg /= 2;
        return Math.max(0, kg + other("carry_kg"));
    }

    private double effectMod(String slot, int i) {
        for (Effect e : effects) if (e.slot().equals(slot)) return e.mod(i);
        return 0;
    }

    /** 0 = within the capacity; 1 = to +50 % over (Strong Back: from +25 %); 2 = +50 to +100 %; 3 = more. */
    public int loadTier() { return Rules.loadTier(carriedKg, capacityKg(), hasPerk("Strong Back")); }

    /** Each block moved costs this many times the AP (round 11: half speed up to +100 % over). */
    public double loadMoveFactor() { int t = loadTier(); return t == 1 || t == 2 ? 2 : 1; }

    /**
     * The load (round 11) as one effect in the slot "load": tiers 1 and 2 use food, water, sleep and oxygen ×1.5 and ×2 [mine]; tier 3
     * is the paralysed body's AP (none, {@link #apMax}). And the Hoarder's −1 to every attribute below half the capacity (`02c`).
     */
    public void setLoad(double kg) {
        carriedKg = kg;
        int t = loadTier();
        if (t == 0) effects.removeIf(e -> e.slot().equals("load"));
        else {
            double more = t == 1 ? 0.5 : 1.0;
            Map<String, Double> o = new LinkedHashMap<>();
            for (String k : List.of("food_need", "water_need", "sleep_need", "oxygen_need")) o.put(k, more);
            String what = t == 1 ? "half speed, food, water, sleep and breath ×1.5" : t == 2 ? "half speed, AP halved, food, water, sleep and breath ×2"
                    : "too heavy to move: no AP";
            add(new Effect("Overloaded " + Txt.f(Math.round(kg * 10) / 10.0) + " / " + Txt.f(Math.round(capacityKg() * 10) / 10.0) + " kg: " + what,
                    "load", "load", false, new int[7], o, 1e6, null, 100));
        }
        if (has("Hoarder") && kg < capacityKg() / 2) {
            if (effects.stream().noneMatch(e -> e.slot().equals("hoarder")))
                add(new Effect("Hoarder: carrying less than half (−1 to every attribute)", "trait", "hoarder", false, new int[]{-1, -1, -1, -1, -1, -1, -1}, Map.of(), 1e6, null, 100));
        } else effects.removeIf(e -> e.slot().equals("hoarder"));
    }

    /**
     * E / 3 + Medicine / 50 + Survival / 20 (at least 1) + the template's (the revenant +3) + the effects' + the survival stages'
     * (radiation −3/−5/−10/−10, 04 §3.8 RULED 11-15); at 0 rest heals nothing (RULED 11-19). Below 0 only in Fatal Radiation Poisoning
     * (Marek 11-19: *"I think we do need the negative healing here"*): then the body LOSES that many HP every 8 hours, resting or not
     * ({@link Hud#heal}); every other stage stops at 0. The vampire's +3 while fed (TODO 51, {@link Bodies#fed}).
     */
    public int healingRate() {
        if (glowing()) return Rules.glowRate(shedRate() * 8, other("healing_half") > 0);   // round 9: by the rads it sheds (shown: at this rate)
        double[] sk = skills();
        int raw = Rules.healingRate(attrs(false), sk[Rules.skillIndex("Medicine")], sk[Rules.skillIndex("Survival")]) + tpl().healingRate()
                + (Bodies.fed(this) ? Bodies.fedHealing(this) : 0) + (int) Math.round(other("healing_rate") + stageOther("healing_rate")) - Production.hygieneHealing(unwashedDays);
        if (raw > 0 && other("healing_more") > 0) raw = (int) Math.round(raw * (1 + other("healing_more")));   // Lone Wolf (`Lead`)
        if (raw > 0 && other("healing_half") > 0) raw /= 2;   // the husk's, carried by a glowing one that went through it (03b §7b)
        return raw < 0 && stages().contains(FATAL_RADIATION) ? raw : Math.max(0, raw);
    }

    static final String FATAL_RADIATION = "Fatal Radiation Poisoning";

    public int initiative() { return Rules.initiative(attrs(false)) + (int) Math.round(other("sequence")) + reflex(); }

    /** The 214th: a pilot's reflex: 1 Initiative for every 10 points of Pilot, in a cockpit or out of one. */
    public int reflex() { return (int) Math.floor(Math.max(0, skill("Pilot")) / 10); }

    /** The 214th: the share of its own weight a running power armour still hangs on him: half of it at no Pilot, none from {@value #SERVO}: the suit is driven, not worn. */
    static final double SERVO = 200;
    double servo() { return 0.5 * (1 - Math.min(1, Math.max(0, skills(true)[Rules.skillIndex("Pilot")]) / SERVO)); }   // the permanent skill: Sneak reads the armour's class

    /** 0 = none, 1 = the dark halved (the elf, low-light eyes), 2 = night vision (catfolk, vampire, Coldvein): the best one counts. */
    public int senses() {
        int s = Rules.senses(tpl().senses());
        return Math.max(Math.max(s, hasPerk("Night Vision") ? 1 : 0), (int) Math.round(Math.max(0, other("senses"))));   // TODO 59: the perk, the dark as at dusk
    }

    public static final String[] DAMAGE_TYPES = {"Normal", "Rad", "Poison/Disease", "Fire", "Heat", "Isolation"};

    /**
     * The resistances in % by {@link #DAMAGE_TYPES}: the sheet's own (Normal = Athletics / 10, Rad = 2 E + Survival / 10, Poison and
     * disease = 5 E + Survival / 4; the rest the armour, none yet) + the template's + the effects'. Isolation = the old Cold/Lightning
     * (renamed, Marek 11-16); poison and disease ONE value (RULED 11-16); Heat = Fallout's Laser and Plasma in one, also against the
     * weather's heat (05c §2, Marek 11-18: *"Heat DR/DT is laser/plasma defence"*).
     */
    public double[] resistances() {
        int[] a = attrs(false);
        double[] sk = skills();
        double surv = sk[Rules.skillIndex("Survival")];
        Data.Template t = tpl();
        double own = other("own_res_off") > 0 ? 0 : 1;   // TODO 269, Fast metabolism: *"the Endurance and Survival parts of rad and poison resistance are lost"*
        return new double[]{
                sk[Rules.skillIndex("Athletics")] / 10 + 100 * t.damageRes() + other("dr"),
                own * (2 * a[Rules.E] + surv / 10) + 100 * t.radRes() + other("rad_res") + armourRes(true),
                own * (5 * a[Rules.E] + surv / 4) + 100 * t.poisonRes() + other("poison_res") + armourRes(false),
                other("fire_res"), other("heat_res"),
                100 * t.isolation() + other("isolation")};
    }

    /** DR against normal damage as a fraction, capped at 90 % [the cap mine]. */
    public double dr() { return Math.max(-1, Math.min(0.9, resistances()[0] / 100)); }

    public int dt() { return tpl().damageThreshold() + (int) Math.round(other("dt")) + guard; }

    /** Survival by the permanent values alone (as {@link #skills(boolean)} has it, without the other skills). */
    private double ownSurvival() {
        int i = Rules.skillIndex("Survival");
        return Rules.DERIVED.containsKey("Survival") ? skills(true)[i] : Math.min(Rules.SKILL_MAX, Rules.SKILLS.get(i).base().applyAsDouble(attrs(true)) + points[i] + skillBonus("Survival", true));
    }

    public double max(Rules.Stat st) {
        if (st == Rules.Stat.OXYGEN) return breathRounds();
        int[] a = lagAttrs != null ? lagAttrs : attrs(true);
        double sv = lagAttrs != null && lagSurvival >= 0 ? lagSurvival : ownSurvival();
        double m = Rules.max(st, a, sv, points[Rules.skillIndex("Survival")], hpMaxBase(), hpBonus());
        return st == Rules.Stat.BLOOD ? m * (1 + other("blood_max", true)) : m;   // TODO 269: the blood genes' bigger store
    }

    /**
     * An hour of the survival stages' HP (the workbook's HP Current, 04 RULED 11-15: *"HP Current - it is incremental. Based on notes, it
     * seems to be hourly rate."*): poison's and the heat's every hour, radiation's ONCE when its stage begins (`hp_once`: *"in case of
     * radiation, it should be one off effect"*); HP above a lowered maximum fall to it. {@code before} = the stages at the hour's start.
     * Returns the news, or null.
     */
    public String stageHour(List<String> before) {
        if (dead || inArrest()) return null;
        String scar = before.contains(FATAL_RADIATION) && !stages().contains(FATAL_RADIATION) ? surviveFatal() : null;
        List<String> now = stages();
        if (before.contains(DEADLY_COLD) && !now.contains(DEADLY_COLD)) { scar = (scar == null ? "" : scar + " · ") + frostbite(); smokerCold = false; }
        // nicotine (04i §6b, Marek 11-27: "add it please"): cold hands in a Critical cold, the frostbite one stage sooner
        if (now.contains(CRITICAL_COLD) && other("cold_hands") > 0) smokerCold = true;
        if (smokerCold && !now.contains(CRITICAL_COLD) && !now.contains(DEADLY_COLD)) {
            if (before.contains(CRITICAL_COLD)) scar = (scar == null ? "" : scar + " · ") + frostbite() + " (a smoker's cold hands: one stage sooner)";
            smokerCold = false;
        }
        int loss = 0;
        List<String> why = new ArrayList<>();
        boolean ignore = ignoresPain();
        for (String st : stages()) {
            if (ignore && isPainStage(st)) continue;
            Data.EffectRow r = Data.EFFECTS.get(st);
            if (r == null) continue;
            double h = -r.other().getOrDefault("hp_current", 0.0);
            if (!before.contains(st)) h -= onceUpTo(st, before);
            if (st.endsWith(" Poisoning") && !st.contains("Radiation")) h *= Poison.drain(this);   // 04d §1: dry × 1.25-2, a cure's hour ½
            if (h > 0) { loss += (int) Math.round(h); why.add(st); }
        }
        int max = hpMax();
        if (hp > max) hp = max;
        if (loss <= 0) return scar;
        return (scar == null ? "" : scar + " · ") + String.join(", ", why) + ": HP −" + loss + drain(loss);
    }

    static final String FATAL_SCAR = "Survived Fatal Radiation";

    /**
     * Out of Fatal Radiation Poisoning alive (Marek 11-19: *"I think I would allow survival with extreme resource use, that would have
     * permanent penalities."*): the way out is RadAway (and the Stimpaks that outrun the drain); what it leaves is permanent:
     * Endurance −1 and HP Max −5 each time [mine, EXAMPLE numbers for his ruling].
     */
    String surviveFatal() {
        int[] m = new int[7];
        m[Rules.E] = -1;
        effects.add(new Effect(FATAL_SCAR, "scar", "", true, m, Map.of("hp_max", -5.0), 0, null, 100));
        if (hp > hpMax()) hp = hpMax();
        return FATAL_SCAR + ": Endurance −1 and HP Max −5 for good";
    }

    static final String DEADLY_COLD = "Deadly Hypothermia", CRITICAL_COLD = "Critical Hypothermia", FROSTBITE = "Frostbite";

    /** Cateye's eyes hurt (04i §6a; Marek 11-27: *"sunlight is trivial to get in MC, it is light level. Flash from explosion can be explosion effect."*). */
    public boolean lightHurts() { return other("light_sensitive") > 0 && (inSun || flashUntil > now()); }

    /** A splinted broken leg knits in 6 weeks [real, approx: a simple lower-leg fracture in plaster 6-8 weeks; the 6 mine]. */
    static final double SPLINT_HOURS = 6 * 7 * 24;

    /** Splints one unsplinted broken leg; the news, or "! ..." if none. */
    public String splint() {
        trimSplints();
        if (brokenLegs <= splints.size()) return brokenLegs == 0 ? "! no broken leg" : "! every broken leg is splinted already";
        splints.add(now());
        return "the broken leg splinted: it knits in 6 weeks (still broken till then)";
    }

    /** Splints beyond the broken legs go (a leg mended another way: Hydra, the GM). */
    void trimSplints() { while (splints.size() > brokenLegs) splints.remove(splints.size() - 1); }

    /** An hour of the splinted legs: one that has had its 6 weeks has knit. The news, or null. */
    public String splintHour() {
        trimSplints();
        for (Iterator<Double> it = splints.iterator(); it.hasNext(); ) {
            // Regeneration: crippled limbs faster; TODO 269 (Dark): a quarter slower under the nuclear autumn's grey
            if (now() - it.next() < SPLINT_HOURS * (1 + other("bones_slow")) / Evolution.crippledHeal(this) - 1e-9) continue;
            it.remove();
            brokenLegs = Math.max(0, brokenLegs - 1);
            return "a splinted leg has knit (" + brokenLegs + " broken)";
        }
        return null;
    }

    /**
     * Out of Deadly Hypothermia alive: the workbook's own Frostbite (its row: *"After Deadly Hypothermia"*, the stage's note
     * *"frostbite if cured"*), HP Max −3 for good, each time. In the plugin since 0.31.0, when Marek ruled the Fatal Radiation scar
     * the same kind of thing (11-19, verbatim: *""Whoever comes out of Fatal alive now keeps a scar" - agreed. Similar to
     * frostbite."*).
     */
    String frostbite() {
        Data.EffectRow r = Data.EFFECTS.get(FROSTBITE);
        if (r == null) throw new IllegalStateException("effects.json has no " + FROSTBITE);
        effects.add(new Effect(FROSTBITE, "scar", "", true, r.mods().clone(), Map.copyOf(r.other()), 0, null, 100));
        if (hp > hpMax()) hp = hpMax();
        double m = r.other().getOrDefault("hp_max", 0.0);
        return FROSTBITE + ": HP Max " + (m < 0 ? "−" : "+") + (int) Math.abs(m) + " for good";
    }

    static final List<String> RAD_LADDER = List.of("Minor Radiation Poisoning", "Advanced Radiation Poisoning", "Critical Radiation Poisoning",
            "Deadly Radiation Poisoning", "Fatal Radiation Poisoning");

    /**
     * A stage just begun: its one-off HP (negative), and on radiation's ladder every rung passed in the same hour too (a dose that jumps from
     * none to Deadly passes Critical) [mine].
     */
    static double onceUpTo(String stage, List<String> before) {
        int to = RAD_LADDER.indexOf(stage);
        if (to < 0) { Data.EffectRow r = Data.EFFECTS.get(stage); return r == null ? 0 : r.other().getOrDefault("hp_once", 0.0); }
        int from = -1;
        for (String b : before) from = Math.max(from, RAD_LADDER.indexOf(b));
        double s = 0;
        for (int i = from + 1; i <= to; i++) {
            Data.EffectRow r = Data.EFFECTS.get(RAD_LADDER.get(i));
            if (r != null) s += r.other().getOrDefault("hp_once", 0.0);
        }
        return s;
    }

    /** HP lost without a wound (a survival stage): no Pain, no bleeding; below −Endurance clinical death begins. Returns what it left. */
    String drain(int n) {
        hp -= n;
        int floor = Rules.deathFloor(attrs(false));
        if (hp < floor && arrestAt < 0) {
            arrestAt = now();
            return ", CLINICAL DEATH" + autoDefibrillate(java.util.concurrent.ThreadLocalRandom.current());
        }
        return hp > 0 ? ", HP " + hp : hp >= floor ? ", DYING (HP " + hp + ", dead below " + floor + ")" : "";
    }

    /**
     * The hourly change with parts 3 and 4 in it: the template's food and water (the orc ×1.25, Coldvein ×0.6; a synthetic body
     * drinks nothing, its food is its power and its sleep its memory, Marek 11-16), the place's rads × (1 − rad resistance) (part 4's table) + the effects'
     * (RadAway, the Blood Scrubber).
     */
    public double hourly(Rules.Stat st) {
        double h = Rules.hourly(st, survival.getOrDefault(Rules.Stat.HYPERTHERMIA, 0.0), st == Rules.Stat.SLEEP ? sleeping && !lyingAwake : sleeping, locationRads);   // 04j §7g: lying awake gains no Sleep
        Data.Template t = tpl();
        boolean power = "power".equals(t.needs());
        double[] th = thermoNow != null ? thermoNow : thermo();   // 04 §3.1: the hour's body heat
        String act = activity();
        return switch (st) {
            // 04 §3.1: the sweat costs as much water (the workbook's own 1:1)
            case WATER -> power || baseWater || Bodies.rooted(this) ? 0 : (h - th[2]) * t.waterFactor() * (1 + other("water_need")) * BeastGifts.hibernates(this);   // an artifact's price (the ember: x1.25)
            // 04 §3.3 (RULED 11-15): food by the activity and the shivering, slowed by the Starvation stage
            case FOOD -> baseFood && !power ? 0 : -Rules.FOOD_ADAPT[Rules.fallingLevel(fraction(Rules.Stat.FOOD))]
                    * (activityFood(act) + th[3] / Rules.SHIVER_MAX) * t.foodFactor() * (1 + other("food_need")) * (Bodies.rooted(this) ? Bodies.rootFood(this) : 1)
                    * (inSun ? Math.max(0.1, 1 - other("day_food")) : 1) * BeastGifts.hibernates(this);   // a synthetic body: its power; the green heart x1.25; TODO 51: rooted; TODO 269: the moss hair by day
            case SLEEP -> h < 0 ? h * t.sleepFactor() * (1 + other("sleep_need"))   // the need (DEC2: x0.75; Mentats x1.5, 04i §6a); a synthetic body: its memory
                    : Math.min(h * (other("rest_double") > 0 ? 2 : 1),   // Nightcap (04j §7c): 4 hours of sleep count as 8
                               Math.max(0, max(Rules.Stat.SLEEP) - sleepDebt - survival.getOrDefault(Rules.Stat.SLEEP, 0.0)));   // 04 §3.4: only to the maximum minus the debt
            case HYPOTHERMIA -> (th[1] > 0 ? th[1] * (1 + other("cold_gain")) : th[1]) + other("cold_per_hour");   // the frost pearl's price (09c §3); alcohol: colder in the cold (04g §5)
            // 04i §6b (RULED 11-27): the stimulants heat the body at work (amphetamine, pervitin, Buffout, Jet +1 an hour); Coolant's gain ½
            case HYPERTHERMIA -> (th[0] > 0 ? th[0] * (1 + other("heat_gain")) : th[0]) + (working && !sleeping ? Math.max(0, other("heat_per_hour")) : 0);
            case RADS -> (locationRads + nearRads) * (1 - Math.min(100, resistances()[1]) / 100) + other("rads_per_hour");   // + the glowing ones near (round 9)
            case BLOOD -> inArrest() ? 0 : h;   // no circulation, no new blood [mine]
            default -> h;
        };
    }

    /** A bar's share of its maximum (0 when the maximum is 0). */
    double fraction(Rules.Stat st) {
        double m = max(st);
        return m <= 0 ? 0 : survival.getOrDefault(st, m) / m;
    }

    /** This hour's activity (04 §3.1, §3.3): "work" fighting, "light" the base's work, "walk" marching on the world map, else "rest". */
    public String activity() {
        if (fighting) return "work";
        if (working && !sleeping) return "light";   // Marek 11-28: the base's work is no hard labour
        return walking ? "walk" : "rest";
    }

    /** An hour's food by the activity (04 §3.3): a march by Pandolf from what he carries and how fast the party goes. */
    public double activityFood(String act) {
        if (act.equals("walk") && walkKmh > 0) return Rules.walkFood(Rules.BODY_KG, carriedKg, walkKmh, Rules.TERRAIN);
        return Rules.ACT_FOOD.get(act);
    }

    /** The night this body needs (04 §3.4: 8 h) × its sleep factor (DEC2's short sleeper ×0.75) [the factor's reading mine]. */
    public double sleepNeed() {
        return Rules.SLEEP_NEED * Math.max(0, tpl().sleepFactor() * (1 + other("sleep_need")));
    }

    /** The air this body is in, °C: outside, the weather's where the party stands, or the GM's word ({@link Weather#air}); in the base the warmest bed's
     *  (the 138th, `07d` §5e: the shelter's below ground none, comfortable; a heated room 18 °C; a tent a few degrees over the outside). */
    public double airTemp() { return outside ? Weather.air(this) : Diseases.home == null ? Double.NaN : Diseases.home.bedAir; }

    /** The hour's body heat (04 §3.1): the air against the outfit's comfort interval moved down by the activity. */
    public double[] thermo() {
        int[] cf = comfort();
        int shift = Rules.ACT_SHIFT.get(activity());
        double[] o = outfit();
        return Rules.thermo(airTemp(), cf[0] - shift, cf[1] - shift, survival.getOrDefault(Rules.Stat.HYPERTHERMIA, 0.0),
                survival.getOrDefault(Rules.Stat.HYPOTHERMIA, 0.0), Math.min(1, o[1] / 100), Math.min(1, o[3] / 100),
                Rules.fallingLevel(fraction(Rules.Stat.WATER)), cooled());
    }

    /**
     * This hour's attributes read (04 §3.10, RULED 11-14: the maxima from the current attributes), and every bar whose maximum comes
     * from them (water, food, sleep, blood) and HP keep their share (Marek 11-28, verbatim: *"any attribute change should let the
     * derivated value (Survival, HP) percentage unchanged"*): a chem's Endurance fills the bigger bar as much as the old one was, and
     * takes it back when it ends, so nothing is won or lost by it.
     */
    public void readAttributes() {
        Rules.Stat[] keep = {Rules.Stat.WATER, Rules.Stat.FOOD, Rules.Stat.SLEEP, Rules.Stat.BLOOD};
        double[] m0 = new double[keep.length];
        for (int i = 0; i < keep.length; i++) m0[i] = max(keep[i]);
        int hp0 = hpMaxBase();
        lagAttrs = attrs(false);
        lagSurvival = skills()[Rules.skillIndex("Survival")];
        for (int i = 0; i < keep.length; i++) {
            double m1 = max(keep[i]);
            if (m0[i] > 0 && Math.abs(m1 - m0[i]) > 1e-9 && survival.containsKey(keep[i])) survival.put(keep[i], survival.get(keep[i]) * m1 / m0[i]);
        }
        int hp1 = hpMaxBase();
        if (hp1 != hp0 && hp0 > 0 && hp > 0) hp = Math.max(1, (int) Math.round(hp * (double) hp1 / hp0));
    }

    /** The morning's sleep debt (04 §3.4): the day's missing hours added, the hours beyond the need repaid. */
    public void sleepDay() {
        sleepDebt = Math.max(0, sleepDebt + sleepNeed() + other("nightmares") - sleptToday);   // TODO 84: the shell's
        sleptToday = 0;
    }

    // ------------------------------------------------------------------ effects: one slot, one effect
    /** Adds an effect; one in the same slot is replaced (RULED 11-16) and returned. */
    public Effect add(Effect e) {
        Effect old = null;
        if (!e.slot().isEmpty())
            for (Iterator<Effect> it = effects.iterator(); it.hasNext(); ) {
                Effect x = it.next();
                if (x.slot().equals(e.slot())) { old = x; it.remove(); }
            }
        effects.add(e);
        return old;
    }

    public Effect inSlot(String slot) {
        for (Effect e : effects) if (e.slot().equals(slot)) return e;
        return null;
    }

    // ------------------------------------------------------------------ implants (03b §3)
    public List<Effect> implants() {
        List<Effect> l = new ArrayList<>();
        for (Effect e : effects) if (e.source().equals("implant")) l.add(e);
        return l;
    }

    /** The slots this body has: the data's, + one brain slot with the synthetic family perk Upgrade Port. */
    public int slots(String slot) { return Data.SLOTS.getOrDefault(slot, 0) + (slot.equals("brain") && hasPerk("Upgrade Port") ? 1 : 0); }

    /**
     * Fits an implant at a tier (03b §3b, RULED 11-18: I-IV, each tier its own numbers; T II an infection roll a month, T I twice),
     * its condition 100. Returns null when fitted, else why not (no such tier, the slot full, the Neural Link missing, a robot).
     */
    public String fit(Data.Implant im, int tier, String chosenSkill) {
        Data.Implant.At at = im.at(tier);
        if (at == null) {
            StringBuilder ts = new StringBuilder();
            for (int k : im.tiers().keySet()) ts.append(ts.isEmpty() ? "" : ", ").append(Rules.roman(k));
            return im.name() + " has no Tier " + Rules.roman(tier) + " (it exists at " + ts + ")";
        }
        if (tpl().name().equals("Basic Robot") || tpl().family().equals("animal")) return "a " + template + " takes no implants";
        if (!im.needs().isEmpty() && implants().stream().noneMatch(e -> e.name().startsWith(im.needs())))
            return im.name() + " needs the " + im.needs() + " first";
        int n = slots(im.slot());
        String free = null;
        for (int k = 1; k <= n && free == null; k++) if (inSlot("implant:" + im.slot() + "#" + k) == null) free = "implant:" + im.slot() + "#" + k;
        if (free == null) return "the " + im.slot() + " slot is taken (" + n + " " + (n == 1 ? "implant" : "implants") + "): remove one first";
        if (Genes.nerves(this) && im.at(tier + 1) != null) at = im.at(tier + 1);   // TODO 46: the nerves grow into it, so it works a tier better
        Map<String, Double> other = new LinkedHashMap<>(at.other());
        if (im.skillChoice() != 0) {
            if (chosenSkill == null) return im.name() + ": name the skill (e.g. Guns)";
            try { Rules.skillIndex(chosenSkill); } catch (IllegalArgumentException x) { return "no skill " + chosenSkill; }
            other.put("skill:" + chosenSkill, (double) im.skillChoice());
        }
        if (!at.senses().isEmpty()) other.put("senses", (double) Rules.senses(at.senses()));
        int[] mods = at.mods().clone();
        String tierName = Rules.roman(tier);
        add(new Effect(im.name() + (chosenSkill != null && im.skillChoice() != 0 ? " (" + chosenSkill + ")" : "") + " · Tier " + tierName,
                "implant", free, true, mods, other, 0, null, 100));
        return null;
    }

    /** Takes out what fills a slot ("eyes", "brain#2") or an implant by its name's start; returns it, or null. */
    public Effect removeImplant(String what) {
        String w = what.toLowerCase(Locale.ROOT).replace('_', ' ');
        for (Iterator<Effect> it = effects.iterator(); it.hasNext(); ) {
            Effect e = it.next();
            if (!e.source().equals("implant")) continue;
            String s = e.slot().substring("implant:".length());
            if (s.equalsIgnoreCase(what) || s.replace("#1", "").equalsIgnoreCase(what) || e.name().toLowerCase(Locale.ROOT).startsWith(w)) {
                it.remove();
                return e;
            }
        }
        return null;
    }

    /** Where a slot sits: the eyes, ears and brain in the head, the organs in the torso, skin and skeleton everywhere, a limb. */
    static String place(String slot) {
        String s = slot.replaceAll("^(implant|limb):", "").replaceAll("#\\d+$", "");
        return switch (s) {
            case "brain", "eyes", "ears" -> "head";
            case "skin", "skeleton" -> "everywhere";
            case "left_arm", "right_arm", "left_leg", "right_leg" -> s;
            default -> "torso";
        };
    }

    /**
     * A hit on a part costs the implants and the prosthesis there condition = the damage in % (a crit × 2) (Marek 11-16: *"they will
     * be damaged by both fight (unavoidable, unless you hit different place) and the removal"*; the amount [mine]). Returns the log.
     */
    public String wearOnHit(Rules.Part part, int dmg, boolean crit) {
        if (dmg <= 0 || part == null) return "";
        String at = switch (part) {
            case EYES, HEAD -> "head";
            case TORSO, GROIN -> "torso";
            case LEFT_ARM -> "left_arm";
            case RIGHT_ARM -> "right_arm";
            case LEFT_LEG, LEFT_FOOT -> "left_leg";
            case RIGHT_LEG, RIGHT_FOOT -> "right_leg";
        };
        StringBuilder sb = new StringBuilder();
        for (ListIterator<Effect> it = effects.listIterator(); it.hasNext(); ) {
            Effect e = it.next();
            if (!e.worn()) continue;
            String pl = place(e.slot());
            if (!pl.equals(at) && !pl.equals("everywhere")) continue;
            Effect n = e.withCondition(e.condition() - dmg * (crit ? 2 : 1));
            it.set(n);
            sb.append(" ").append(e.name()).append(" ").append(Math.round(n.condition())).append(" %").append(n.condition() <= 0 ? " (BROKEN)" : "").append(";");
        }
        return sb.isEmpty() ? "" : " Implants hit:" + sb.substring(0, sb.length() - 1) + ".";
    }

    // ------------------------------------------------------------------ grafts from a donor (03e §4 T II, `09e` §6)
    /**
     * The transplant (Marek 11-24, verbatim: *"The transplant operation itself still isn't built. - please, look into that."*; the donor
     * organ a T II RULED `09d` round 5, the limb a T II with a worse rejection and the made drug Tier III RULED `09e` round 2): a donor's
     * organ in the place's implant slot (03e §3: one thing a place), the arm in its limb's place. While the anti-rejection drugs are taken
     * (Tacrolimus = the pre-war rate, Azathioprine = the made one) a monthly rejection roll; two weeks without them = rejected. The
     * corneas need no drugs and no match. The places, the operation's factor and the rates [03e §4, `09e` §6; the numbers mine, EXAMPLE].
     */
    public record Graft(String organ, String place, double op, double preWar, double made, boolean drugs) {}

    public static final List<Graft> GRAFTS = List.of(
            new Graft("kidney", "gut", 0.8, 2, 5, true),
            new Graft("liver", "gut", 0.8, 2, 5, true),
            new Graft("heart", "heart", 0.7, 2, 5, true),
            new Graft("lungs", "lungs", 0.8, 2, 5, true),
            new Graft("corneas", "eyes", 0.8, 0, 0, false),
            new Graft("arm", "limb", 0.6, 5, 10, true));
    /** A month of game hours; two weeks without the drugs; the arm's use from 20 % to 90 % over 270 days (nerves ~1 mm a day) [mine]. */
    static final double MONTH = 720, WITHOUT_DRUGS = 336, LIMB_START = 20, LIMB_FULL = 90, LIMB_DAYS = 270;

    public static Graft graftOf(String organ) {
        for (Graft g : GRAFTS) if (g.organ().equalsIgnoreCase(organ == null ? "" : organ.trim())) return g;
        return null;
    }

    /** The blood group (the transplant's match, `09e` §6), drawn by Central Europe's shares when first needed. */
    public String blood = "";

    public String bloodGroup(Random rnd) {
        if (blood == null || blood.isEmpty()) blood = Loot.bloodGroup(rnd);
        return blood;
    }

    /** ABO only [real: Rh does not bar a solid organ]: O gives to all, AB takes from all. */
    static boolean aboMatch(String donor, String patient) {
        String d = donor.replaceAll("[+\\-−]", "").toUpperCase(Locale.ROOT), p = patient.replaceAll("[+\\-−]", "").toUpperCase(Locale.ROOT);
        return d.equals("O") || d.equals(p) || p.equals("AB");
    }

    /** The strongest anti-rejection drug taken now: 2 the pre-war tablets, 1 the made drug, 0 none. */
    public double immuno() {
        double m = 0;
        for (Effect e : effects) m = Math.max(m, e.other("immuno"));
        return m;
    }

    /** Puts a donor's organ in (the operation has succeeded): null when done, else why not. {@code limb} = left_arm or right_arm for an arm. */
    public String graft(String organ, String donorBlood, String limb, Random rnd) {
        Graft g = graftOf(organ);
        if (g == null) return "a donor organ: kidney, liver, heart, lungs, corneas, arm";
        if (tpl().name().equals("Basic Robot") || tpl().family().equals("animal")) return "a " + template + " takes no donor organ";
        String donor = donorBlood == null ? "" : donorBlood.trim();
        if (g.drugs() && !aboMatch(donor, bloodGroup(rnd))) return "the donor's blood group " + donor + " does not match " + blood + " (O gives to all, AB takes from all)";
        String slot = null;
        if (g.place().equals("limb")) {
            if (limb == null || !List.of("left_arm", "right_arm").contains(limb)) return "which arm: left_arm or right_arm";
            Effect there = inSlot("limb:" + limb);
            if (there == null) return "the " + limb.replace('_', ' ') + " is whole";
            if (!there.source().equals("injury")) return "take off the " + there.name() + " first";
            effects.remove(there);
            slot = "limb:" + limb;
        } else {
            int n = slots(g.place());
            for (int k = 1; k <= n && slot == null; k++) if (inSlot("implant:" + g.place() + "#" + k) == null) slot = "implant:" + g.place() + "#" + k;
            if (slot == null) return "the " + g.place() + " slot is taken: take out what is there first (03e §3: one thing a place)";
        }
        Map<String, Double> o = new LinkedHashMap<>();
        o.put("graft_drugs", g.drugs() ? 1.0 : 0.0);
        o.put("graft_prewar", g.preWar());
        o.put("graft_made", g.made());
        o.put("graft_hours", 0.0);
        o.put("graft_without", 0.0);
        if (slot.startsWith("limb:")) o.put("efficiency", LIMB_START);
        add(new Effect("Donor " + organ.toLowerCase(Locale.ROOT) + (slot.startsWith("limb:") ? " (" + limb.replace('_', ' ') + ")" : "")
                + " · graft, Tier II" + (g.drugs() ? ", blood " + donor : ""), "graft", slot, true, new int[7], o, 0, null, 100));
        if (g.organ().equals("corneas")) effects.removeIf(e -> e.name().startsWith("One Eye Blind"));
        return null;
    }

    /** 12-13, 23rd: a grown graft's organ gene, for good (his own cells: no rejection, no drugs). Null when in, else why not. */
    public String graftGene(String gene) {
        Data.Gene g = Data.gene(gene);
        if (g == null || !g.slot().equals("ORGAN")) return gene + " is no organ gene";
        if (tpl().name().equals("Basic Robot") || tpl().family().equals("animal")) return "a " + template + " takes no graft";
        if (hasGene(g.name())) return "the " + g.name() + " is there already";
        therapies.add(new Therapy(g.name(), 0, 0, "on", "a grown graft"));
        return null;
    }

    /** The body carries this gene now (as born or by a therapy in force). */
    public boolean hasGene(String gene) {
        return tpl().genes().stream().anyMatch(x -> x.name().equals(gene));
    }

    public List<Effect> grafts() {
        List<Effect> l = new ArrayList<>();
        for (Effect e : effects) if (e.source().equals("graft")) l.add(e);
        return l;
    }

    /** A graft that needs the drugs came through its first month on the pre-war tablets this hour (TODO 21). */
    public boolean graftMonth() {
        return immuno() >= 2 && grafts().stream().anyMatch(e -> e.other().getOrDefault("graft_drugs", 0.0) > 0 && Math.abs(e.other().getOrDefault("graft_hours", 0.0) - MONTH) < 1e-9);
    }

    /** One game hour of the grafts: the arm's nerves regrow, two weeks without the drugs reject, the month's roll. Null when nothing happened. */
    public String graftHour(Random rnd) {
        double drug = immuno();
        StringJoiner out = new StringJoiner("; ");
        for (int i = 0; i < effects.size(); i++) {
            Effect e = effects.get(i);
            if (!e.source().equals("graft")) continue;
            Map<String, Double> o = new LinkedHashMap<>(e.other());
            double h = o.getOrDefault("graft_hours", 0.0) + 1;
            o.put("graft_hours", h);
            String why = null;
            if (o.getOrDefault("graft_drugs", 0.0) > 0) {
                double without = drug > 0 ? 0 : o.getOrDefault("graft_without", 0.0) + 1;
                o.put("graft_without", without);
                if (without >= WITHOUT_DRUGS) why = "two weeks without the anti-rejection drugs";
                else if (drug > 0 && Math.abs(h % MONTH) < 1e-9) {
                    double rate = drug >= 2 ? o.getOrDefault("graft_prewar", 0.0) : o.getOrDefault("graft_made", 0.0);
                    int d = 1 + rnd.nextInt(100);
                    if (d <= rate && !Feats.escapes(this)) why = "the month's rejection roll, " + d + " of " + Math.round(rate) + " % (" + (drug >= 2 ? "the pre-war drug" : "the made drug") + ")";
                }
            }
            if (e.slot().startsWith("limb:"))
                o.put("efficiency", Math.min(LIMB_FULL, LIMB_START + (LIMB_FULL - LIMB_START) * h / (LIMB_DAYS * 24 / (Genes.nerves(this) ? 2 : 1))));   // TODO 46: twice as fast
            if (why == null) {
                effects.set(i, new Effect(e.name(), e.source(), e.slot(), true, e.mods(), o, 0, e.next(), e.condition()));
                continue;
            }
            effects.remove(i--);
            String part = e.slot().startsWith("limb:") ? e.slot().substring(5) : null;
            if (part != null) add(new Effect("Missing " + part.replace('_', ' '), "injury", "limb:" + part, true, new int[7],
                    new LinkedHashMap<>(Map.of("efficiency", 0.0)), 0, null, 100));
            out.add(e.name() + " REJECTED (" + why + "): " + rejected(e));
        }
        return out.length() == 0 ? null : out.toString();
    }

    private static String rejected(Effect e) {
        String s = e.slot();
        if (s.startsWith("limb:")) return "the arm dies and is taken off: the limb is missing again";
        if (e.name().startsWith("Donor kidney")) return "the old failure is back: weeks to live without another kidney (the GM)";
        return "the old failure is back: part 4's death roll unless another graft comes in time (the GM)";
    }

    // ------------------------------------------------------------------ prostheses (03b §6)
    /** A limb's efficiency in %: a natural one 100, else the prosthesis's (hook 50, peg 60, mechanical 80, powered 100, bionic 120) × its condition. */
    public double efficiency(String limb) {
        Effect e = inSlot("limb:" + limb);
        if (e == null) return 100;
        double eff = e.other("efficiency");
        return Genes.nerves(this) && eff >= 100 ? eff + 10 : eff;   // TODO 46: nerves grow into a powered or bionic limb
    }

    /** The to-hit of an attack with the main hand (the right arm), and the other one too with a two-handed weapon. */
    public int armToHit(boolean twoHanded) {
        double eff = twoHanded ? Math.min(efficiency("right_arm"), efficiency("left_arm")) : efficiency("right_arm");
        int k = Rules.prostheticToHit(eff);
        return k < 0 && Genes.nerves(this) ? k / 2 : k;   // TODO 46: nerves grow around the damage, so a poorer hand loses half as much
    }

    /** The Strength of the arm that strikes, throws or lifts (03c §2; TODO 49): {@code s} × what that arm is worth, two hands together their mean [the mean mine]. The body's own S (HP, Athletics, a gun's minimum) is untouched. */
    public int armStrength(int s, boolean both) { return (int) Math.round(s * (both ? (efficiency("right_arm") + efficiency("left_arm")) / 2 : efficiency("right_arm")) / 100); }

    /** Both his legs bionic (120 %; a powered one is 100, 110 with the nerves' gene). */
    public boolean bionicLegs() { return efficiency("left_leg") > 110 && efficiency("right_leg") > 110; }

    /** Missing legs (no prosthesis): each moves as a broken leg does (the stance table's 400 %, both 800 %) [mine]. */
    public int missingLegs() {
        int n = 0;
        for (String l : List.of("left_leg", "right_leg")) { Effect e = inSlot("limb:" + l); if (e != null && e.source().equals("injury")) n++; }
        return n;
    }

    /** Movement's AP × this: 1, a prosthetic leg moves as a natural one (RULED 11-16: *"They are 100% efficient, so just the same as normal leg would."*). */
    public double legFactor() { return 1; }

    /** Fits (or with "none" takes off) a prosthesis; null when done, else why not. */
    public String fitLimb(String limb, String kind) {
        if (!List.of("left_arm", "right_arm", "left_leg", "right_leg").contains(limb)) return "a limb: left_arm, right_arm, left_leg, right_leg";
        if (kind.equals("none") || kind.equals("natural")) { effects.removeIf(e -> e.slot().equals("limb:" + limb)); return null; }
        boolean leg = limb.endsWith("leg");
        if (kind.equals("missing")) {   // Marek 11-16: "Prostesis has no option for missing limb."
            add(new Effect("Missing " + limb.replace('_', ' '), "injury", "limb:" + limb, true, new int[7],
                    new LinkedHashMap<>(Map.of("efficiency", 0.0)), 0, null, 100));
            return null;
        }
        Double eff = Rules.prosthesis(kind, leg);
        if (eff == null) return "a kind: " + (leg ? "peg" : "hook") + ", mechanical, powered, bionic, missing, none";
        if (kind.equals("bionic") && implants().stream().noneMatch(e -> e.name().startsWith("Neural Link")))
            return "a bionic limb needs the Neural Link (03b §3)";
        add(new Effect(Rules.prosthesisName(kind, leg) + " (" + limb.replace('_', ' ') + ")", "prosthesis", "limb:" + limb, true, new int[7],
                new LinkedHashMap<>(Map.of("efficiency", eff)), 0, null, 100));
        return null;
    }

    // ------------------------------------------------------------------ chems (03b §8)
    static final String[] STAGE_NAMES = {"", " (after-effect)", " (withdrawal)", " (dependence)"};

    /** The chem a stage belongs to, from its slot; null if not a chem's. */
    static Data.Chem chemOf(Effect e) {
        if (!e.source().equals("chem") || !e.slot().startsWith("chem:")) return null;
        return Data.CHEMS.get(e.slot().substring(5));
    }

    /** The stage's index (0 effect, 1 crash, 2 withdrawal, 3 dependence) from its name. */
    static int stageIndex(Data.Chem ch, Effect e) {
        for (int i = 3; i >= 0; i--) if (e.name().equals(ch.name() + STAGE_NAMES[i])) return i;
        return 0;
    }

    /** The stage after {@code from}: the crash, and withdrawal and dependence only if addicted; -1 = clean. */
    int nextStage(Data.Chem ch, int from) {
        for (int i = from + 1; i <= 3; i++) {
            if (ch.stage(i) == null) continue;
            if (i >= 2 && !addictions.contains(ch.name())) return -1;
            return i;
        }
        return -1;
    }

    Effect stageEffect(Data.Chem ch, int i) {
        Data.Stage s = ch.stage(i);
        Map<String, Double> other = new LinkedHashMap<>(s.other());
        if (other.containsKey("radaway")) {   // 04 (RULED 11-15): 50 + Medicine rads a dose, out over its hours; its value a share
            double k = other.remove("radaway");   // (09e round 2: Prussian blue, the lower RadAway, ½ of it over three days)
            other.put("rads_per_hour", -k * (50 + skill("Medicine")) / s.hours());
        }
        int n = nextStage(ch, i);
        // TODO 59: what he takes lasts twice as long; TODO 269: a big liver shortens it, a slow breakdown lengthens this chem's own
        double hours = s.hours() * (i == 0 && hasPerk("Pharmacist") ? 2 : 1) * Genes.chemHours(this, i, ch.name()) * Genes.hours(this, ch.name());
        int[] mods = s.mods().clone();
        double power = Genes.power(this, ch.name());   // TODO 269: this chem twice as strong, or nothing at all (the chem-response genes)
        if (power != 1) {
            for (int k = 0; k < mods.length; k++) mods[k] = (int) Math.round(mods[k] * power);
            other.replaceAll((k, v) -> OLD_FRIEND_SWITCHES.contains(k) ? (power > 0 ? v : 0) : v * power);
        }
        if (i == 0 && oldFriend(ch)) {   // Old Friend (02c): the effect x1.5 (a switch such as a sleep stage off stays one)
            for (int k = 0; k < mods.length; k++) mods[k] = (int) (Math.signum(mods[k]) * Math.round(Math.abs(mods[k]) * 1.5));
            other.replaceAll((k, v) -> OLD_FRIEND_SWITCHES.contains(k) ? v : v * 1.5);
        }
        return new Effect(ch.name() + STAGE_NAMES[i], "chem", "chem:" + ch.name(), false, mods, other, hours,
                n < 0 ? null : ch.name() + STAGE_NAMES[n], 100);
    }

    /** The chems' switches, which Old Friend does not multiply. */
    static final Set<String> OLD_FRIEND_SWITCHES = Set.of("sleep_stages", "tolerant", "opioid", "depressant", "rebound", "no_knockdown",
            "mend_limb", "withdrawal_off", "rest_double", "sleep_aid", "now_naloxone", "senses", "sedation", "nausea");

    /** Old Friend bound to this chem (02c). */
    boolean oldFriend(Data.Chem ch) { return hasPerk("Old Friend: " + ch.name()); }

    /** When a timed effect runs out: a chem's next stage (or clean: an addiction that has run its course ends), else nothing. */
    Effect afterStage(Effect e) {
        Data.Chem ch = chemOf(e);
        if (ch == null) return null;
        int at = stageIndex(ch, e);
        int n = nextStage(ch, at);
        if (n < 0) {
            if (at >= 2) addictions.remove(ch.name());   // withdrawal (with no dependence) or dependence done: clean
            return null;
        }
        return stageEffect(ch, n);
    }

    /**
     * A dose (03b §8, RULED): stage 1 in place of whatever stage of it runs (in withdrawal or dependence it also restarts the
     * addiction's clocks); the addiction roll: the chem's chance × 2 Chem Reliant, × ½ Chem Resistant, × (1 + ½ a dose of it in the
     * last 7 days); in dependence the next dose addicts at once. An antidote ends its chem's addiction.
     */
    /**
     * The chems taken by a needle (Marek 11-19: *"chem: bad - use MC, and stimpak mc for injection"*): these sound as the Stimpak,
     * the rest (pills, drinks, smoke, Jet's inhaler) as a drink [the list mine: Fallout 2's Psycho is a syringe, RadAway an IV bag].
     */
    static final Set<String> INJECTED = Set.of("Morphine", "Ketamine", "Psycho", "RadAway", "Jet Antidote");

    public String dose(Data.Chem ch, Random rnd) {
        cues.add(INJECTED.contains(ch.name()) ? "stimpak" : "chem");
        List<Double> past = doses.computeIfAbsent(ch.name(), k -> new ArrayList<>());
        past.removeIf(t -> t < clock - 24 * 30);
        int recent = (int) past.stream().filter(t -> t > clock - 168).count();
        boolean usedToday = past.stream().anyMatch(t -> t > clock - 24);
        past.add(clock);
        StringBuilder sb = new StringBuilder(ch.name() + ": ");
        Effect prior = inSlot("chem:" + ch.name());   // 04j §7a: a daily user's caffeine wakes nothing (in its own dependence)
        boolean tolerant = addictions.contains(ch.name()) || (prior != null && (prior.name().endsWith(STAGE_NAMES[2]) || prior.name().endsWith(STAGE_NAMES[3])));
        if (ch.cures() != null) {
            boolean was = addictions.remove(ch.cures());
            effects.removeIf(e -> e.slot().equals("chem:" + ch.cures()) && (e.name().endsWith("(withdrawal)") || e.name().endsWith("(dependence)")));
            sb.append(was ? "the " + ch.cures() + " addiction ends. " : "no " + ch.cures() + " addiction to end. ");
        }
        if (ch.relieves() != null) for (String r : ch.relieves()) {   // 04i: methadone turns an opioid's withdrawal into its dependence
            Effect w = inSlot("chem:" + r);
            Data.Chem rc = Data.CHEMS.get(r);
            if (w != null && rc != null && w.name().endsWith("(withdrawal)") && rc.dependence() != null) {
                add(stageEffect(rc, 3));
                sb.append(r).append("'s withdrawal eased: its dependence stays. ");
            }
        }
        if (addictions.contains(ch.name())) sb.append("addicted: the stages start again. ");
        else if (oldFriend(ch)) sb.append("Old Friend: x1.5, and it never addicts you. ");
        else {
            Effect cur = inSlot("chem:" + ch.name());
            if (cur != null && cur.name().endsWith("(dependence)")) { addictions.add(ch.name()); sb.append("in dependence: ADDICTED again at once. "); }
            else if (ch.chance() > 0 && !(ch.perDay() && usedToday)) {
                double p = Rules.addictionChance(ch.chance(), has("Chem Reliant"), has("Chem Resistant"), recent)
                        * Math.max(0, 1 + other("addiction")) * Genes.addiction(this, ch.name());   // the Mood Stimulator (03b §3b); TODO 269: this chem's own gene
                boolean got = rnd.nextDouble() < p && !Feats.escapes(this);
                if (got) addictions.add(ch.name());
                sb.append("addiction roll ").append(Math.round(p * 100)).append(" %").append(recent > 0 ? " (" + recent + " earlier dose(s) in 7 days)" : "")
                        .append(got ? ": ADDICTED. " : ": not addicted. ");
            }
        }
        sb.append(Genes.flush(this, ch));   // TODO 269: a liver gene's flush (an hour of C -1)
        if (ch.name().equals(Dream.CHEM)) sb.append(Dream.swallow(this));   // RULED 12-04 (2): the frog's sweat, its effect the Dream's own
        if (ch.effect() != null) {
            Effect e = stageEffect(ch, 0);
            if (tolerant && e.other().remove("tolerant") != null && e.other().remove("sleep_stages") != null) sb.append("a daily user: it wakes nothing. ");
            boolean breathing = breathingStage();
            add(e);
            sb.append(Txt.f(e.hoursLeft())).append(" h").append(e.next() != null ? ", then " + e.next() : "").append(".");
            String now = applyNow(e.other());
            if (now != null) sb.append(" ").append(now);
            double relief = e.other().getOrDefault("pain_felt", 0.0);
            if (e.other().getOrDefault("opioid", 0.0) > 0 && relief < 0 && slowStage() != null) {   // 04g §5 RULED: cold or dehydrated it works slowly
                add(new Effect(ch.name() + " (slow onset)", "onset", "onset:" + ch.name(), false, new int[7],
                        new LinkedHashMap<>(Map.of("pain_felt", -relief / 2)), 1, null, 100));
                sb.append(" ").append(slowStage()).append(": it works slowly (half the relief for the first hour).");
            }
            if (!breathing && breathingStage())
                sb.append(" BREATHING STOPS: an opioid with a second depressant: unconscious, Oxygen falls a round until naloxone or a medic breathes for him.");
        }
        return sb.toString().trim();
    }

    /** The stage that slows an opioid (04g §5, RULED: *"cold or dehydrated it works slowly"*): a Hypothermia or Dehydration stage, or null. */
    String slowStage() {
        if (other("chem_now") > 0) return null;   // Racing metabolism: at once in cold and thirst too
        for (String s : stages()) if (s.endsWith("Hypothermia") || s.endsWith("Dehydration")) return s;
        return null;
    }

    /**
     * What a chem does at once ("now_*" keys, taken out of its effect): Rad-X brings up the stomach (Food), the Antidote soaks up Poison,
     * the O-Shot fills the Oxygen bar and gives rounds of breath, naloxone ends the opioids (the breathing stage with them). Null if none.
     */
    String applyNow(Map<String, Double> o) {
        List<String> out = new ArrayList<>();
        Double v;
        if ((v = o.remove("now_food")) != null) {
            double max = max(Rules.Stat.FOOD), b = survival.getOrDefault(Rules.Stat.FOOD, max);
            survival.put(Rules.Stat.FOOD, Math.max(0, Math.min(max, b + v)));
            out.add("Food " + Math.round(b) + " → " + Math.round(survival.get(Rules.Stat.FOOD)) + (v < 0 ? " (it brings up the stomach)" : ""));
        }
        if ((v = o.remove("now_poison")) != null) {
            double b = survival.getOrDefault(Rules.Stat.POISON, 0.0);
            survival.put(Rules.Stat.POISON, Math.max(0, b + v));
            out.add("Poison " + Math.round(b) + " → " + Math.round(survival.get(Rules.Stat.POISON)));
        }
        if ((v = o.remove("now_oxygen")) != null) {
            survival.put(Rules.Stat.OXYGEN, max(Rules.Stat.OXYGEN));
            oxygenExtra = Math.max(oxygenExtra, (int) Math.round(v));
            out.add("Oxygen full and " + oxygenExtra + " more rounds of breath");
        }
        if (o.remove("now_naloxone") != null) {
            boolean was = breathingStage();
            for (Effect e : new ArrayList<>(effects)) {   // an addicted opioid goes straight into its withdrawal [real: precipitated]
                if (e.other().getOrDefault("opioid", 0.0) <= 0 && !e.source().equals("onset")) continue;
                effects.remove(e);
                Data.Chem c = chemOf(e);
                if (c != null && addictions.contains(c.name()) && c.stage(2) != null) { add(stageEffect(c, 2)); out.add(c.name() + "'s withdrawal at once"); }
            }
            breathHelpUntil = -1;
            out.add(was ? "the breathing comes back: the opioids are ended (their relief with them)" : "the opioids are ended (their relief with them)");
        }
        return out.isEmpty() ? null : String.join("; ", out) + ".";
    }

    /**
     * Held HP (`04i` §6a): {@code n} HP now, gone after an hour; the real HP under the hold kept. A second hold keeps the first's real
     * floor. Returns the gain.
     */
    public int hold(int n) {
        if (!holding) { holding = true; heldReal = hp; }
        hp += n;
        add(new Effect("Held HP", "treatment", "held_hp", false, new int[7], new LinkedHashMap<>(), 1, null, 100));
        return n;
    }

    /**
     * A hold of {@code rounds} fight rounds instead of an hour (TODO 15, the medic's adrenaline: a dying man held at 1 HP for 3 rounds):
     * released at the end of his last round ({@code Hud.round}). Returns the gain.
     */
    public int holdRounds(int n, int rounds) {
        int g = hold(n);
        heldRounds = rounds;
        return g;
    }

    /** Real HP while a hold runs (a Stimpak's): the floor rises too; never into the rest-only wounds ({@link #restOnly}). What it healed. */
    public int healReal(int n) {
        int real = holding ? heldReal : hp;
        int k = Math.max(0, Math.min(n, hpMax() - restOnly - real));
        hp += k;
        if (holding) heldReal += k;
        return k;
    }

    /** Rest heals (part 4's 8 hours, a revenant's mending): HP up to the maximum, the rest-only wounds first. What it healed. */
    public int healRest(int n) {
        int before = hp;
        hp = Math.min(hpMax(), hp + n);
        restOnly = Math.max(0, restOnly - Math.max(0, hp - before));
        return hp - before;
    }

    /** The hold's hour ends: HP back to what was real (a hit while held came off the held first). The news, or null. */
    public String releaseHeld() {
        if (!holding) return null;
        holding = false;
        heldRounds = 0;
        int before = hp;
        hp = Math.min(hp, heldReal);
        effects.removeIf(e -> e.slot().equals("held_hp"));
        if (hp == before) return "the held HP are gone (the hits took them)";
        String r = "the held HP are gone: HP " + before + " → " + hp;
        if (hp <= 0 && hp >= Rules.deathFloor(attrs(false))) r += ": DYING again";
        else if (hp < Rules.deathFloor(attrs(false)) && arrestAt < 0) { arrestAt = now(); r += ": CLINICAL DEATH"; }
        return r;
    }

    /**
     * Propranolol's rebound (`04i` §6a, RULED 11-27): a day after the last of a week of daily doses, AP −1 for a day. Called each hour.
     */
    public String reboundHour() {
        for (Data.Chem ch : Data.CHEMS.values()) {
            if (ch.effect() == null || ch.effect().other().getOrDefault("rebound", 0.0) <= 0) continue;
            List<Double> past = doses.get(ch.name());
            if (past == null || past.isEmpty()) continue;
            double last = past.get(past.size() - 1), since = clock - last;
            if (since < 24 - 1e-9 || since >= 25 - 1e-9) continue;
            long week = past.stream().filter(t -> t > last - 168 + 1e-9).count();
            if (week < 7) continue;
            int[] mods = new int[7];
            add(new Effect(ch.name() + " (rebound)", "rebound", "rebound:" + ch.name(), false, mods,
                    new LinkedHashMap<>(Map.of("ap", -1.0)), 24, null, 100));
            return ch.name() + " stopped after a week: the rebound, AP −1 for a day";
        }
        return null;
    }

    // ------------------------------------------------------------------ mutations (03b §7)
    /** The yearly roll: expels {@code rads} (100-500 in steps of 100), rolls and adds a mutation of the category. */
    public String mutate(int rads, Random rnd) {
        if (rads < 100 || rads > 500 || rads % 100 != 0) return "expel 100, 200, 300, 400 or 500 rads (RULED: the cap 500)";
        double held = survival.getOrDefault(Rules.Stat.RADS, 0.0);
        if (held < rads) return "you hold only " + Math.round(held) + " rads";
        int d = 1 + rnd.nextInt(100);
        int score = Rules.mutationScore(d, attr(Rules.L, true), rads);
        String cat = Rules.mutationCategory(score);
        survival.put(Rules.Stat.RADS, held - rads);
        String what = applyMutation(cat, rnd);
        return "d100 " + d + " + (Luck − 5) × 4 − 10 a 100 rads above the first = " + score + ": " + cat.toUpperCase(Locale.ROOT) + " → " + what
                + "; " + rads + " rads expelled" + ghoulLine(cat, score, rnd);
    }

    /**
     * What a mutation's result means for the ghoul line (03b §7, RULED 11-22: *"the third mutation, if it rolls bad or very bad, turns the
     * person into a ghoul." - seems fine.*; §7b, round 7: a ghoul's very bad result = the next stage). Since 0.64.0 the sheet turns the
     * body itself (`09b` round 9, Marek 11-23: *""a human turning into a ghoul (you set the template)" - what exactly is needed? Cannot we
     * just use the ghoul template that we already have?"*): {@link #turnGhoul}.
     */
    String ghoulLine(String cat, int score, Random rnd) {
        long n = mutationCount();
        boolean ghoul = isGhoul();
        if (!ghoul && n >= 3 && (cat.equals("bad") || cat.equals("very bad")))
            return " → mutation " + n + ", " + cat + ": " + turnGhoul();
        if (ghoul && cat.equals("very bad")) return ghoulAdvance(Rules.ghoulSteps(score), rnd);
        return "";
    }

    /**
     * The body turns GHOUL (03b §7; 09b round 12, Marek 11-23, verbatim: *"so ghoul is now not gene but implant? Why? It is supposed to be a
     * mutation."* · *"ghouls should be possible to reconstruct into genes as well - add a new slot if needed."*): the GHOUL GENE fills the
     * new Necrosis slot; the template, its genes and what the player built stay (his points, skills, traits, perks, mutations and
     * therapies). An attribute the gene would take below 1 is kept at 1 [mine]; a trait the Ghoul template bars stays until the GM removes
     * it [mine]; the perk rate stays the template's [mine]. A synthetic body never turns. Returns the news.
     */
    public String turnGhoul() {
        Data.Template born = bornTpl(), gt = Data.TEMPLATES.get("Ghoul");
        Data.Gene g = Data.GENES.get("Ghoul");
        if (g == null) return "the body turns GHOUL (no Ghoul gene in the data: the GM sets it)";
        if (born.family().equals("synthetic")) return "a synthetic body cannot turn ghoul";
        if (isGhoul()) return "already a ghoul";
        int[] body = baseTpl().mods(), gm = gt != null ? gt.mods() : g.mods();   // the ghoul's whole numbers (the Necrosis gene and its parts)
        List<String> kept = new ArrayList<>();
        for (int i = 0; i < 7; i++)
            if (base[i] + body[i] + gm[i] < 1) { base[i] = 1 - body[i] - gm[i]; kept.add(Rules.SPECIAL[i] + " kept at 1"); }
        necrosis = true;
        bodyNow = null;
        int rate0 = templatePerkRate;
        if (templatePerkRate > 0) templatePerkRate = Math.max(templatePerkRate, gt != null ? gt.perkRate() : Rules.GHOUL_PERK_RATE);   // round 13
        List<String> barred = new ArrayList<>();
        if (gt != null) for (Feat t : traits) if (gt.forbiddenTraits().contains(t.name())) barred.add(t.name());
        ghoulPath.clear();
        crisisRolled = false;
        if (hp > hpMax()) hp = hpMax();
        return "the body turns GHOUL: the Ghoul gene fills the Necrosis slot (03b §7b: rad res +40 %, L +3) and the ghoul's other numbers change "
                + "the genes of Muscle (S −2), Eyes (P +3), Mind (I +3), Frame (A −4, HP −5) and Immunity (poison +10 %); the template (" + born.name()
                + ") and its genes stay"
                + (templatePerkRate != rate0 ? "; a perk every " + templatePerkRate + " levels now (was " + rate0 + ")" : "")
                + (kept.isEmpty() ? "" : "; " + String.join(", ", kept))
                + (barred.isEmpty() ? "" : "; a ghoul's body bars " + String.join(", ", barred) + ": the GM decides");
    }

    public String ghoulStage() { return ghoulPath == null || ghoulPath.isEmpty() ? "" : ghoulPath.get(ghoulPath.size() - 1); }

    public boolean glowing() { return "glowing".equals(ghoulStage()); }

    /**
     * Moves a ghoul {@code steps} stages along the line (03b §7b, round 8) and puts the line's ONE effect in its slot: each stage's
     * numbers are its totals against the base ghoul (Marek's, round 7), a later stage's numbers replace an earlier one's, and what a stage
     * passed through gave and no later one gives anew carries on (the leathered hide's DT +3; *"when evolving slowly through leathered
     * ghoul, you get the +3 DT"*); a jump skips the stages between. Reaching glowing gives a mental illness; a glowing one's further very
     * bad result gives one more. Returns the news.
     */
    public String ghoulAdvance(int steps, Random rnd) {
        if (ghoulPath == null) ghoulPath = new ArrayList<>();
        if (steps <= 0 || !isGhoul()) return "";
        int at = ghoulPath.isEmpty() ? 0 : java.util.Arrays.asList(Rules.GHOUL_STAGES).indexOf(ghoulStage()) + 1;
        if (at >= 3) return " → already glowing: " + madness(rnd);
        int to = Math.min(3, at + steps);
        String from = at == 0 ? "ghoul" : ghoulStage();
        ghoulPath.add(Rules.GHOUL_STAGES[to - 1]);
        bodyNow = null;   // 09b round 12: the stage is the Necrosis gene's variant (Data.ghoulVariant), no effect
        int rate0 = templatePerkRate;   // round 13: the further from human, the slower the perks
        if (templatePerkRate > 0) templatePerkRate = Math.max(templatePerkRate, Rules.GHOUL_STAGE_PERK_RATE[to - 1]);
        if (glowing()) {   // round 9: it keeps its rads, up to the cap; no crisis any more
            survival.put(Rules.Stat.RADS, Math.min(Rules.GLOW_CAP, survival.getOrDefault(Rules.Stat.RADS, 0.0)));
            crisisRolled = false;
        }
        String s = " → THE GHOUL LINE: " + from + " → " + ghoulStage() + (to - at > 1 ? " (a jump of " + (to - at) + " stages)" : "") + " (03b §7b)"
                + (templatePerkRate != rate0 ? "; a perk every " + templatePerkRate + " levels now" : "");
        return to == 3 ? s + "; " + madness(rnd) : s;
    }

    /** The Necrosis slot's gene now: the Ghoul gene or its stage (03b §7b), or null for a body that is no ghoul. */
    public Data.Gene necrosisGene() { return geneIn(baseTpl(), Data.NECROSIS); }

    static final String[][] ILLNESSES = {
            {"paranoia", "trusts nobody: Charisma checks with strangers −20"},
            {"the voices", "Perception −10 in quiet; the GM may give it one false order a session"},
            {"the fixed idea", "one thing it must gather, guard or reach"},
            {"the old life", "it lives on day D's eve: talks to the dead, keeps its pre-war habits"},
            {"the swings", "a week high, a week low: Agility and Intelligence ±1 by the week (the GM)"},
            {"a fear", "of the dark, of clean ground or of being touched: a Pain check to face it"}};

    /** One more mental illness for a glowing one (03b §7b, d6; one not held yet) [the list mine, EXAMPLE]. */
    String madness(Random rnd) {
        List<String[]> free = new ArrayList<>();
        for (String[] il : ILLNESSES)
            if (effects.stream().noneMatch(e -> e.name().startsWith("Glowing mind: " + il[0]))) free.add(il);
        if (free.isEmpty()) return "every illness of the list already";
        String[] il = free.get(rnd.nextInt(free.size()));
        add(new Effect("Glowing mind: " + il[0] + " (" + il[1] + ")", "glowing mind", "", true, new int[7], new LinkedHashMap<>(), 0, null, 100));
        return "a mental illness: " + il[0] + " (" + il[1] + ")";
    }

    static final String[] EPISODES = {"freezes (AP 0)", "flees", "attacks the nearest, friend or foe", "shouts and babbles (it gives the party away)",
            "walks to the hottest place near", "is taken by a vision (unconscious)"};

    /**
     * The glowing one's episode of insanity (03b §7b, round 8: *"Episodes of insanity - agreed."*): each game day and at the start of each
     * fight, d100 ≤ 20 − Luck; d6 rounds in a fight, d6 × 10 minutes out of one; d6 what it does. Returns the news, or null.
     */
    public String episode(Random rnd, boolean fight) {
        if (!glowing() || dead) return null;
        int d = 1 + rnd.nextInt(100), luck = attr(Rules.L, true);
        if (!Rules.episode(d, luck)) return null;
        int k = rnd.nextInt(6), len = 1 + rnd.nextInt(6);
        return "AN EPISODE OF INSANITY (d100 " + d + " ≤ 20 − Luck " + luck + "): " + name + " " + EPISODES[k] + " for "
                + (fight ? len + " round" + (len > 1 ? "s" : "") : len * 10 + " minutes");
    }

    /**
     * Damage of a type ({@link #DAMAGE_TYPES} index) after the body's protection: Normal through DT, then DR; the others through their
     * resistance % (the anomalies, 09c §2). Never below 0.
     */
    public int harm(int raw, int type) {
        if (type == 0) return (int) Math.round(Math.max(0, raw - dt()) * (1 - dr()));
        double r = Math.max(-1, Math.min(0.9, resistances()[type] / 100));
        return (int) Math.max(0, Math.round(raw * (1 - r)));
    }

    /**
     * The artifacts on the belt (09c §3, round 9): each in the hotbar is an effect in its own slot while it is there; the black glass's
     * Sneak +60 only while he stands still (Marek 11-23: *"the black glass - make it +60 while standing still."*).
     */
    public void belt(Set<String> names, boolean still) {
        effects.removeIf(e -> e.slot().startsWith("artifact:") && !names.contains(e.slot().substring(9).replace(" (still)", ""))
                || e.slot().equals("artifact:Black glass (still)") && !still);
        for (String n : names) {
            Anomalies.Artifact a = Anomalies.ARTIFACTS.get(n);
            if (a == null || inSlot("artifact:" + n) != null) continue;
            effects.add(new Effect("Artifact: " + n + " (" + a.text() + ")", "artifact", "artifact:" + n, false, a.mods().clone(),
                    new LinkedHashMap<>(a.other()), 1e6, null, 100));
        }
        if (still && names.contains("Black glass") && inSlot("artifact:Black glass (still)") == null)
            effects.add(new Effect("Artifact: the black glass, standing still: Sneak +60", "artifact", "artifact:Black glass (still)", false, new int[7],
                    new LinkedHashMap<>(Map.of("skill:Sneak", 60.0)), 1e6, null, 100));
    }

    /** What a glowing one sheds an hour now (03b §7b, round 9): {@link Rules#GLOW_SHED} of the rads it holds; 0 for anyone else. */
    public double shedRate() { return glowing() && !dead ? survival.getOrDefault(Rules.Stat.RADS, 0.0) * Rules.GLOW_SHED : 0; }

    /**
     * The glowing one's hour (03b §7b, round 9): it sheds {@link #shedRate()} (a radiation source: the rads leave it, onto everyone within
     * 5 blocks), and what it sheds counts toward its healing ({@link Hud#heal}: +1 a 4 rads in the 8 hours). Returns the rads shed.
     */
    public double glowHour() {
        double s = shedRate();
        if (s <= 0) return 0;
        survival.put(Rules.Stat.RADS, Math.max(0, survival.getOrDefault(Rules.Stat.RADS, 0.0) - s));
        glowShed += s;
        return s;
    }

    /**
     * THE CRISIS (03b §7b, round 7): the first hour at 1 000 rads or more, the body's last resort: d100 + (Luck − 5) × 4; above 50 it
     * answers with a FORCED mutation roll expelling 500 rads (outside the yearly roll: {@link #lastMutation} untouched), which takes it out
     * of Fatal Radiation; 50 or less, nothing: Fatal Radiation runs as ruled (RadAway and Stimpaks, the scar, 04 §3.8). Once a stay;
     * below 1 000 the next stay rolls again. Returns the news, or null.
     */
    public String crisis(Random rnd) {
        if (glowing()) { crisisRolled = false; return null; }   // round 9: its rads are its life, held at 1 000 at most
        double held = survival.getOrDefault(Rules.Stat.RADS, 0.0);
        if (held < Rules.CRISIS_RADS) { crisisRolled = false; return null; }
        if (crisisRolled || dead) return null;
        crisisRolled = true;
        int d = 1 + rnd.nextInt(100);
        int score = Rules.crisisScore(d, attr(Rules.L, true));
        String head = "THE CRISIS at " + Rules.CRISIS_RADS + " rads: d100 " + d + " + (Luck − 5) × 4 = " + score;
        if (!Rules.crisisLives(score)) return head + " (50 or less): the body does not answer; Fatal Radiation runs (RadAway, Stimpaks)";
        return head + " (above 50): the body answers with a forced mutation (" + mutate(Rules.CRISIS_EXPEL, rnd) + ")";
    }

    // ------------------------------------------------------------------ clinical death (03b §5)
    /** The clinical death window × (the template's: Coldvein 4, dhampir 2; the undead perk Cold Blood × 2 more). */
    public double deathWindow() {
        return tpl().deathWindow() * (hasPerk("Cold Blood") ? 2 : 1) * (1 + other("death_window")) * (coldBody() ? 2 : 1);
    }

    /** A cold body (03b §5: the cold doubles the window; §3c: so does the cold's arrest): Deadly Hypothermia, 80 % and over [mine]. */
    public boolean coldBody() {
        Double v = survival.get(Rules.Stat.HYPOTHERMIA);
        return v != null && v >= 0.8 * max(Rules.Stat.HYPOTHERMIA) - 1e-9;
    }

    /**
     * An implanted defibrillator (03b §3b, RULED 11-18: T II one automatic shock, T III two, T IV three and the window ×1.5): when
     * clinical death begins it shocks by itself, each shock a revival roll as a defibrillator's with the Medicine of a trained hand
     * (100) in the first minute [the Medicine mine]. Returns the log, or "" without one.
     */
    public String autoDefibrillate(Random rnd) {
        int shocks = (int) Math.round(other("defib_shocks"));
        if (shocks <= 0 || !inArrest()) return "";
        StringBuilder sb = new StringBuilder(" The implanted defibrillator shocks:");
        cues.add("defib");
        for (int i = 1; i <= shocks; i++) {
            double ch = revivalChance(100, Rules.EQUIPMENT.get("defibrillator"));   // TODO 36: a machine below the need rolls, no fumble
            boolean sure = Rules.sure(ch);
            int d = sure ? 0 : 1 + rnd.nextInt(100);
            sb.append(" ").append(i).append(". ").append(sure ? "sure" : Math.round(ch) + " %, rolled " + d);
            if (sure || Feats.passes(this, d, ch)) { revived(); cues.add("revived"); return sb.append(": the heart beats again (HP ").append(hp).append(").").toString(); }
        }
        return sb.append(": no rhythm.").toString();
    }

    /** Skill points a level: 2 × I + the template's, + the Neural Link's memory (T II +1, III +2, IV +3; 03b §3b). */
    public int skillRate() {
        return Rules.skillPointsPerLevel(attrs(true), templateSkillPoints) + (int) Math.round(other("skill_points_level", true)) + (has("Delayed Gratification") ? level >= 11 ? 4 : -2 : 0);   // TODO 59
    }

    /**
     * XP earned (part 6, `06b`): added, and at each threshold of the table ({@link Rules#xpForLevel}) the level rises and that
     * level's skill points ({@link #skillRate}, read from the permanent values) are added to spend; a perk level is named (the
     * template's rate). Returns what happened ("" if nothing).
     */
    /** Hands-On Learner's skills a session (round 6, Marek 11-20: *"I would make it up to 3 (meaning it can be less)"*). */
    public static final int HANDS_ON_MAX = 3;

    /**
     * Hands-On Learner (02c; round 6, Marek 11-20, verbatim: *"but dying should remove it, so it shuld be a bit lower on average, for
     * PCs. It would be really OP for members. Also, I would make it up to 3 (meaning it can be less)."*): a skill used successfully when
     * it mattered gains +1 skill point, priced as any point (1 a % to 100, 2 to 200, 4 above; a tagged skill twice), at most
     * {@value #HANDS_ON_MAX} skills a session, each once. A PC's own trait: the gains are his and die with him (a new character from his
     * group starts without them); a group cannot take it. {@code session} names the session (the plugin's: the evening's date).
     * Returns what happened ("" without the trait).
     */
    public String handsOn(String skill, String session) {
        if (traits.stream().noneMatch(f -> f.name().equals("Hands-On Learner"))) return "";
        if (Rules.DERIVED.containsKey(skill)) return "";   // a derived skill grows with its sources (28th)
        int i = Rules.skillIndex(skill);
        if (i < 0) return "";
        if (!session.equals(handsOnSession)) { handsOnSession = session; handsOnSkills.clear(); }
        if (handsOnSkills.contains(skill)) return "Hands-On Learner: " + skill + " already grew this session";
        if (handsOnSkills.size() >= HANDS_ON_MAX) return "Hands-On Learner: " + HANDS_ON_MAX + " skills already grew this session";
        if (skills(true)[i] >= Rules.SKILL_MAX) return "Hands-On Learner: " + skill + " is at its highest";
        double gain = Math.min(Rules.SKILL_MAX - skills(true)[i], (tags.contains(skill) ? 2.0 : 1.0) / Rules.pricePerPercent(skills(true)[i]));
        points[i] += gain;
        handsOnSkills.add(skill);
        return "Hands-On Learner: " + skill + " +" + Txt.f(Math.round(gain * 100) / 100.0) + " % (" + handsOnSkills.size() + " of " + HANDS_ON_MAX
                + " this session)";
    }

    public String gainXp(long n) {
        if (n <= 0 || dead) return "";
        double bonus = other("xp");   // the evolving organ Evolution boost: XP +5 % a tier (`GMd-BODIES` §8)
        if (bonus != 0) n = Math.max(1, Math.round(n * (1 + bonus)));
        n = Laurels.xp(this, n);
        if (n <= 0) return "Your XP is frozen (Power Creep).";
        xp += n;
        StringBuilder sb = new StringBuilder();
        while (xp >= Rules.xpForLevel(level + 1)) {
            level++;
            int pts = skillRate() + Achievements.levelPoints(this, level);   // TODO 114: Genius Child
            unspentSkillPoints += pts;
            sb.append(" Level ").append(level).append(": +").append(pts).append(" skill points");
            if (perkRate() > 0 && level % perkRate() == 0) sb.append(" and a perk");
            sb.append('.');
        }
        return sb.toString().trim();
    }

    /** The game time of this character in hours (his clock + the minutes into the hour). */
    public double now() { return clock + minuteAcc / 60; }

    /** Clinical death: HP below −Endurance (§5), or the heart stopped by a cause of 03b §3c with HP kept. */
    public boolean inArrest() {
        return arrestAt >= 0 && !dead && (!arrestCause.isEmpty() || hp < Rules.deathFloor(attrs(false)));
    }

    /**
     * Repairs a save of an older version (Marek 11-16: *"why am I in clinical death with full HP?"*: 0.9.0 saved "no arrest" as 0,
     * which 0.10.0 read as an arrest at game hour 0), and turns the old example implant into a real one in its slot (*"Eagle Eye
     * example is now outside implant category"*).
     */
    public void migrate() {
        if (points.length < Rules.SKILLS.size()) points = java.util.Arrays.copyOf(points, Rules.SKILLS.size());   // 0.98.0: Occultism
        for (String d : Rules.DERIVED.keySet()) {   // 0.257.0: Gambling is derived (28th): its points come back to spend, its tag goes
            int gi = Rules.skillIndex(d);
            if (points[gi] > 0) unspentSkillPoints += (int) Math.ceil(points[gi]);
            points[gi] = 0;
            tags.remove(d);
        }
        if (arrestCause == null) arrestCause = "";
        if (gas == null) gas = "";
        if (!survival.containsKey(Rules.Stat.OXYGEN)) survival.put(Rules.Stat.OXYGEN, max(Rules.Stat.OXYGEN));   // saves before 0.19.0
        if (bars < 2) {   // saves before 0.114.0: the bars of 04 DRAFT 2 (water × 1.5, food × 10) keep their share
            for (Rules.Stat st : new Rules.Stat[]{Rules.Stat.WATER, Rules.Stat.FOOD})
                if (survival.containsKey(st))
                    survival.put(st, Math.min(max(st), survival.get(st) * (st == Rules.Stat.WATER ? Rules.WATER_SCALE_V2 : Rules.FOOD_SCALE)));
            bars = 2;
        }
        if (bars < 3) {   // the 159th: the water bar x 1.3 (its need a day the same), the share kept
            if (survival.containsKey(Rules.Stat.WATER)) survival.put(Rules.Stat.WATER, Math.min(max(Rules.Stat.WATER), survival.get(Rules.Stat.WATER) * Rules.WATER_NEED));
            bars = 3;
        }
        if (arrestAt >= 0 && !dead && arrestCause.isEmpty() && hp >= Rules.deathFloor(attrs(false))) arrestAt = -1;
        if (arrestAt < 0) cprFrom = -1;
        refitImplants();
        effects.removeIf(e -> "ghoul line".equals(e.source()));   // 0.63.0-0.67.0: the stage's numbers are the Necrosis gene's now (09b round 12)
        mutated.removeIf(m -> m == null || m.steps == null || m.steps.isEmpty());   // 0.68.0-0.69.0's named mutations: the catalogue replaced them
        // part 8 round 7 (Marek 11-21: *"Shall I rename it, for example to Flash of Insight? - yes."*): the perk Eureka's new name
        for (ListIterator<Feat> it = perks.listIterator(); it.hasNext(); ) {
            Feat f = it.next();
            if (f.name().equals("Eureka")) it.set(new Feat("Flash of Insight", f.gate(), f.text()));
        }
        for (ListIterator<Effect> it = effects.listIterator(); it.hasNext(); ) {
            Effect e = it.next();
            if (!e.source().isEmpty() || !e.permanent() || !e.name().toLowerCase(Locale.ROOT).contains("implant")) continue;
            String slot = inSlot("implant:eyes#1") == null ? "implant:eyes#1" : inSlot("implant:ears#1") == null ? "implant:ears#1" : null;
            if (slot == null) continue;
            it.set(new Effect(e.name().replace(" implant", "") + " · Tier IV", "implant", slot, true, e.mods(), new LinkedHashMap<>(), 0, null, 100));
        }
    }

    /**
     * The implants of a save before 0.17.0 refitted to their tier's own numbers (03b §3b, RULED 11-18), condition and slot kept; the
     * Memory Chip is gone into the Neural Link (its skill points a level), so a fitted one is taken out; a tier that no longer exists
     * (a Tier II Reflex Chip) moves to the nearest one that does.
     */
    void refitImplants() {
        for (ListIterator<Effect> it = effects.listIterator(); it.hasNext(); ) {
            Effect e = it.next();
            if (!e.source().equals("implant")) continue;
            String base = e.name().replaceAll(" · Tier.*", "").replaceAll(" \\(.*", "");
            if (base.equals("Memory Chip")) { it.remove(); continue; }
            Data.Implant im = Data.IMPLANTS.get(base);
            if (im == null) continue;
            int tier = Math.max(im.minTier(), Math.min(im.maxTier(), Rules.tierOf(e.name())));
            Data.Implant.At at = im.at(tier);
            if (at == null) tier = im.at(im.tiers().ceilingKey(tier)) != null ? im.tiers().ceilingKey(tier) : im.maxTier();
            at = im.at(tier);
            Map<String, Double> other = new LinkedHashMap<>(at.other());
            if (!at.senses().isEmpty()) other.put("senses", (double) Rules.senses(at.senses()));
            it.set(new Effect(im.name() + " · Tier " + Rules.roman(tier), "implant", e.slot(), true, at.mods().clone(), other, 0, null, e.condition()));
        }
    }

    /** The game minutes of the arrest without CPR and with it. */
    public double[] arrestMinutes() {
        if (arrestAt < 0) return new double[]{0, 0};
        double all = Math.max(0, now() - arrestAt) * 60;
        double cpr = cprFrom >= 0 ? Math.max(0, now() - cprFrom) * 60 : 0;
        return new double[]{all - cpr, cpr};
    }

    /** A revival's chance in % now (100 = sure, no roll), with the medic's Medicine and this equipment (a vampire's torpor has no time penalty). */
    public double revivalChance(double medicine, double equipment) {
        double[] m = arrestMinutes();
        if (tpl().atDeath().equals("torpor")) return Rules.criticalChance(medicine / 2 * equipment, 100);
        return Rules.revivalChance(medicine, equipment, m[0], m[1], deathWindow());
    }

    /** The revival's need now (100 rising 7 % a minute, 3 % with CPR, ÷ the window; infinite past it; torpor 100). */
    public double revivalNeed() {
        if (tpl().atDeath().equals("torpor")) return 100;
        double[] m = arrestMinutes();
        return Rules.revivalNeed(m[0], m[1], deathWindow());
    }

    /**
     * A revival failed below its need (TODO 36, {@link Rules#revivalFailure}): the minute lost; a fumble breaks his ribs or burns him
     * (Pain +30) and loses the next minute too; a ridiculous one is the GM's. The news.
     */
    public String reviveFailed(String kind) {
        return switch (kind) {
            case "minor" -> "failed, the minute lost (one try a game minute)";
            case "fumble" -> {
                survival.put(Rules.Stat.PAIN, Math.min(100, survival.getOrDefault(Rules.Stat.PAIN, 0.0) + 30));
                lastReviveTry = now() + 1.0 / 60;
                yield "failed and FUMBLED: his ribs broken by the compressions or a paddle's burn (Pain +30), the next try a minute later";
            }
            default -> {
                lastReviveTry = now() + 1.0 / 60;
                yield "failed, RIDICULOUS: the GM's absurd mistake (the paddles on the medic himself, the adrenaline into his own thumb), the next try a minute later";
            }
        };
    }

    /** Back from the arrest with the brain's price for the minutes (Intelligence −1 for every 3 beyond 5 × the window; none in torpor): the news. */
    public String reviveWithPrice() {
        double[] m = arrestMinutes();
        int price = tpl().atDeath().equals("torpor") ? 0 : Rules.brainPrice(m[0] + m[1] / 2, deathWindow());
        revived();
        if (price <= 0) return "";
        int[] mods = new int[7];
        mods[Rules.I] = -price;
        add(new Effect("Brain damage (clinical death)", "trait", "", true, mods, new LinkedHashMap<>(), 0, null, 100));
        return "; the brain's price: Intelligence −" + price;
    }

    /** True when the window has run out (the time term at 0) for a body that does not keep (torpor, self-mending). */
    public boolean windowGone() {
        if (!inArrest() || !tpl().atDeath().isEmpty()) return false;
        double[] m = arrestMinutes();
        return 1 - (0.07 * m[0] + 0.03 * m[1]) / Math.max(1e-9, deathWindow()) <= 0;
    }

    /** Back from the arrest: the heart beats, HP at −Endurance (still dying: a doctor, or 8 hours of rest if nothing worsens). */
    public void revived() {
        arrestAt = -1;
        cprFrom = -1;
        arrestCause = "";
        oxygenZeroAt = -1;
        hp = Math.max(hp, Rules.deathFloor(attrs(false)));
    }

    // ------------------------------------------------------------------ 03b §3c: Oxygen and the air (RULED 11-18, rounds 20-21)
    /**
     * The held breath in rounds = Oxygen's maximum (03b §3c): a human 10 (a minute); the best of the genes' (Diver 20, Bajau 30, Diving
     * reflex and Oxygen reserve 50, Anoxia 100) and the implants' (the Lung Filter 30 / 50, by its condition); then trained lungs
     * (Marek 11-18, round 24: *"Athletics should add small boost to oxygen max (swimmers) and maybe endurance as well"*):
     * {@link Rules#breathBonus}, from the permanent values like every other maximum.
     */
    public double breathRounds() {
        double b = Rules.HUMAN_BREATH;
        for (Data.Gene g : tpl().genes()) b = Math.max(b, g.other().getOrDefault("breath", 0.0));
        for (Effect e : effects) {
            Double v = e.other().get("breath");
            if (v != null) b = Math.max(b, Rules.HUMAN_BREATH + (v - Rules.HUMAN_BREATH) * e.strength());
        }
        return Math.max(Rules.MIN_BREATH, b + Rules.breathBonus(skills(true)[Rules.skillIndex("Athletics")], attrs(true)[Rules.E]));
    }

    /**
     * The gas he breathes: the zone his eyes are in (Marek 11-18: effects *"localized to specific areas"*), else the GM's own setting
     * for him (a statblock with no body in the world, a quick test); null = none.
     */
    public Rules.Gas gasHere() {
        if (zoneGas != null && !zoneGas.isEmpty()) return Rules.GASES.get(zoneGas);
        return gas == null || gas.isEmpty() ? null : Rules.GASES.get(gas);
    }

    /** Allergies (Marek 11-19): the immunity genes that carry them (03c: Broad HLA, Strong immunity) set {@code allergy}. */
    public boolean allergic() { return other("allergy") > 0; }

    /** That gas's strength 1-3. */
    public int gasPower() { return zoneGas != null && !zoneGas.isEmpty() ? zoneStrength : gasStrength; }

    /** In a zone, not the GM's per-character gas. */
    public boolean inZone() { return zoneGas != null && !zoneGas.isEmpty(); }

    /** No air to breathe here: a sealed place, or the head under water. */
    public boolean noAir() { return !air || submerged && other("gills") <= 0; }

    /**
     * The genes' and implants' factor on a gas (03b §3c): the Blood genes (Highlander ×0.75, Oxygen tuned ×0.5) on CO and sewer gas
     * only; Anoxia ×0.2 on every gas; the Lung Filter T III ×0.5 (not CO), T IV harmless (CO too), by its condition. Never bad air.
     */
    public double gasFactor(Rules.Gas g) {
        if (g == null || g.bad()) return 1;
        double blood = 1, lungs = 1;
        for (Data.Gene x : tpl().genes()) {
            blood = Math.min(blood, x.other().getOrDefault("gas_blood", 1.0));
            lungs = Math.min(lungs, x.other().getOrDefault("gas_lungs", 1.0));
        }
        double f = (g.blood() ? blood : 1) * lungs;
        for (Effect e : effects) {   // the 151st: one filter for every gas, CO too (the Lung Filter's Tier III halves CO as well)
            Double v = e.other().get("gas_filter");
            if (v == null) continue;
            f *= 1 - (1 - v) * e.strength();
        }
        return f;
    }

    /**
     * The breath kept from a gas (03b §3c): a held breath, an air bottle with air left (everything), a gas mask with a filter
     * (every gas but bad air, CO too: one filter, the 151st). Acid fog's burns are on the skin: no mask stops them, a hazard suit
     * does (Marek 11-18).
     */
    public boolean shielded(Rules.Gas g) {
        if (holdingBreath || (wearing.contains("Air bottle") && bottleMinutes > 0)) return true;
        if (g == null || g.bad() || !(wearing.contains("Gas mask") || wearing.contains("Small gas mask"))) return false;
        return filtered(g);
    }

    private boolean filtered(Rules.Gas g) { return maskFilters.contains("gas"); }   // the 151st: *"merge the filters into single all gas filter"*

    /**
     * The EYES kept from a gas (its P, to hit and AP): the big gas mask (a helmet-like piece, Marek 11-18) with the right filter, or
     * the air bottle's face piece; not the small gas mask (mouth and nose) and not a held breath [both mine].
     */
    public boolean eyesShielded(Rules.Gas g) {
        if (wearing.contains("Air bottle") && bottleMinutes > 0) return true;
        return g != null && !g.bad() && wearing.contains("Gas mask") && filtered(g);
    }

    /**
     * The environment hurts him now, so the rounds run (Marek 11-18: *"battle rounds should also be active during taking damage from
     * environment"*): no air or a held breath, or a gas that acts each round and is not kept out. Bad air and mercury act over hours.
     */
    public boolean envHarm() {
        if (dead || inArrest()) return false;
        if (noAir() || holdingBreath) return true;
        if (rainExposed && !wearing.contains("Hazard suit")) return true;   // the Black Rain (round 9)
        if (!anomaly.isEmpty()) {                                            // an anomaly that acts each round (09c §2)
            Anomalies.Kind k = Anomalies.KINDS.get(anomaly);
            if (k != null && (k.hurts() || k.recharge() > 0) && !(anomaly.equals("echo") && deaf())) return true;
        }
        Rules.Gas g = gasHere();
        if (g == null || g.bad() || g.hourlyPoison() > 0) return riotUntil > now() + 1e-9;
        if (g.burnDice() > 0 && !wearing.contains("Hazard suit")) return true;
        boolean lungs = !shielded(g) && (g.oxygen() > 0 || g.poison() > 0 || g.pain() > 0);
        boolean eyes = !eyesShielded(g) && (g.p() != 0 || g.toHit() != 0 || g.ap() != 0);
        boolean co = g.withCo() && !shielded(Rules.GASES.get("carbon monoxide"));
        return lungs || eyes || co;
    }

    /** The gas's P, to-hit and AP now (03b §3c): inside unprotected, × its strength and the factors; riot gas 10 minutes after. */
    public int[] gasPenalty() {
        int[] r = new int[3];
        Rules.Gas g = gasHere();
        boolean riotIn = false;
        if (g != null && !g.bad() && !eyesShielded(g)) {
            double f = gasPower() * gasFactor(g);
            r[0] += Rules.scaleInt(g.p(), f);
            r[1] += Rules.scaleInt(g.toHit(), f);
            r[2] += Rules.scaleInt(g.ap(), f);
            riotIn = g.name().equals("riot gas");
        }
        if (!riotIn && riotUntil > now() + 1e-9 && riotStrength > 0) {
            Rules.Gas riot = Rules.GASES.get("riot gas");
            double f = riotStrength * gasFactor(riot);
            r[0] += Rules.scaleInt(riot.p(), f);
            r[1] += Rules.scaleInt(riot.toHit(), f);
            r[2] += Rules.scaleInt(riot.ap(), f);
        }
        return r;
    }

    /** Poison from a gas: × (1 − the poison resistance), up to the maximum (03b §3c: part 4's Poison value). */
    void addPoison(double v) {
        if (v <= 0) return;
        double res = Math.max(0, Math.min(100, resistances()[2])) / 100;
        double p = survival.getOrDefault(Rules.Stat.POISON, 0.0) + v * (1 - res);
        survival.put(Rules.Stat.POISON, Math.min(max(Rules.Stat.POISON), p));
    }

    /**
     * An hour of the SUN on a body that cannot bear it (03b §2d, RULED for the dhampir, the coldvein and the vampire; a mutation's sun dial,
     * 03b §7a; wired round 15, Marek: *"the sun and melee damage - what is the issue here?"*): {@code pain} (the sun hurts) = Pain 10 for each
     * hour in bright sun [each hour mine]; {@code hp} (the sun burns, protoporphyria) = Pain 5 an hour, and after 2 hours 1 HP an hour.
     * Out of the sun the count starts again. Returns the news, or null.
     */
    public String sunHour() {
        String kind = tpl().sun();
        // TODO 269: fair skin burns in bright sun (Pain 5 an hour from the second), dark skin takes no sun harm at all
        if (kind.isEmpty() && other("sunburn") > 0 && other("sun_proof") <= 0 && inSun && !dead) {
            sunHours += 1;
            if (sunHours < 2) return null;
            addPain(5);
            return "sunburn: Pain 5 (" + Math.round(sunHours) + " hours in bright sun)";
        }
        if (other("sun_proof") > 0 && kind.isEmpty()) { sunHours = 0; return null; }
        if (kind.isEmpty() || !inSun || dead) { sunHours = 0; return null; }
        sunHours += 1;
        if (kind.equals("pain")) { addPain(10); return "the sun hurts: Pain 10 (an hour in bright sun)"; }
        addPain(5);
        if (sunHours > 2) { hp -= 1; return "the sun burns: Pain 5 and 1 HP (" + Math.round(sunHours) + " hours in bright sun)"; }
        return "the sun burns: Pain 5 (" + Math.round(sunHours) + " hours in bright sun; from the third, 1 HP an hour too)";
    }

    void addPain(double v) {
        if (v <= 0) return;
        survival.put(Rules.Stat.PAIN, Math.min(100, survival.getOrDefault(Rules.Stat.PAIN, 0.0) + v * painGain()));
    }

    /**
     * One round (6 s) of breathing (03b §3c): Oxygen −1 without air or with a held breath, +5 in clean air, only to half in bad air,
     * the smoke's −1 in smoke; the gas's Poison, Pain and the acid's burns; the air bottle runs down; then the arrest's causes.
     * Returns the news or null.
     */
    public String breathRound(Random rnd) {
        if (dead) return null;
        List<String> out = new ArrayList<>();
        double max = max(Rules.Stat.OXYGEN), o = survival.getOrDefault(Rules.Stat.OXYGEN, max);
        Rules.Gas g = gasHere();
        boolean bottle = wearing.contains("Air bottle") && bottleMinutes > 0;
        if (bottle) {
            bottleMinutes = Math.max(0, bottleMinutes - 0.1);
            if (bottleMinutes <= 1e-9) { wearing.remove("Air bottle"); bottleMinutes = 0; out.add("the air bottle is empty"); }
        }
        boolean arrest = inArrest();
        if (!arrest) {   // in clinical death nobody breathes: Oxygen stays where it is
            boolean stopped = breathingStage() && breathHelpUntil <= now();   // 04i §6b: an opioid and a second depressant
            if (bottle) o = Math.min(max, o + Rules.OXYGEN_REFILL);
            else if (holdingBreath || noAir() || stopped) {
                if (oxygenExtra > 0) oxygenExtra--;   // the O-Shot's breath (04j §7c)
                else o -= 1 + other("oxygen_need");   // overloaded: more (round 11)
            }
            else if (g != null && g.bad()) { badAirRounds++; if (o < max / 2) o = Math.min(max / 2, o + Rules.OXYGEN_REFILL); }
            else if (g != null && g.oxygen() > 0 && !shielded(g)) o -= g.oxygen() * gasPower() * gasFactor(g);
            else o = Math.min(max, o + Rules.OXYGEN_REFILL);
            if (g == null || !g.bad() || bottle) badAirRounds = 0;
            o = Math.max(0, o);
            survival.put(Rules.Stat.OXYGEN, o);
            if (o <= 0 && holdingBreath) { holdingBreath = false; out.add("the held breath ends: you gasp"); }   // nobody holds it to the end [mine]
            if (o <= 0) {
                if (oxygenZeroAt < 0) {
                    oxygenZeroAt = now();
                    out.add("UNCONSCIOUS: Oxygen 0 (the heart stops after " + Math.max(1, attrs(false)[Rules.E]) + " minutes without air)");
                }
            } else oxygenZeroAt = -1;
            // TODO 269: a nose that knows the smell (not the one with none) gives a round's warning: that round's harm is spared
            boolean warned = g != null && !g.bad() && other("nose") > 0 && !g.name().equals("carbon monoxide") && !nosedGas.equals(g.name());
            if (warned) { nosedGas = g.name(); out.add("you smell it a breath before it bites (" + g.name() + "): this round does you nothing"); }
            if (g == null || g.bad()) nosedGas = "";
            if (g != null && !g.bad() && !warned) {   // the lungs: Poison and Pain
                double f = gasPower() * gasFactor(g);
                if (!shielded(g)) {
                    addPoison(g.poison() * f);
                    addPain(g.pain() * f);
                    if (g.name().equals("carbon monoxide")) coUntil = now() + 24;
                }
                // riot gas works on the eyes: they stay sore 10 minutes after
                if (g.name().equals("riot gas") && !eyesShielded(g)) { riotUntil = now() + Rules.RIOT_LINGER_HOURS; riotStrength = gasPower(); }
                Rules.Gas co = Rules.GASES.get("carbon monoxide");
                if (g.withCo() && !shielded(co)) { addPoison(co.poison() * gasPower() * gasFactor(co)); coUntil = now() + 24; }
            }
        }
        // acid fog: 1d6 a round on bare skin, × the strength; no mask stops it, a hazard suit does (Marek 11-18: "hazard suit should")
        if (g != null && g.burnDice() > 0 && !wearing.contains("Hazard suit")) {
            int n = 0;
            for (int k = 0; k < g.burnDice() * gasPower(); k++) n += 1 + rnd.nextInt(6);
            out.add("the acid burns: " + Hud.hit(this, n, "normal"));
        }
        String a = checkArrest(rnd);
        if (a != null) out.add(a);
        return out.isEmpty() ? null : String.join("; ", out);
    }

    /** An hour in a slow gas (mercury vapour, 03b §3c): Poison +1 × the strength; a week of it gives the tremor until treated. */
    public void gasHour() {
        Rules.Gas g = gasHere();
        if (g == null || g.hourlyPoison() <= 0 || dead || inArrest() || shielded(g)) return;
        addPoison(g.hourlyPoison() * gasPower() * gasFactor(g));
        mercuryHours += 1;
        if (mercuryHours >= Rules.MERCURY_HOURS && inSlot("disease:mercury") == null) {
            int[] mods = new int[7];
            mods[Rules.I] = -1;
            add(new Effect("Mercury poisoning (tremor)", "disease", "disease:mercury", false, mods,
                    new LinkedHashMap<>(Map.of("skill:Crafting", -10.0)), UNTIL_TREATED, null, 100));
            news.add("a week in mercury vapour: I −1 and a tremor (Crafting −10 %) until treated");
        }
    }

    /** Whether rounds change anything now (else time can jump to the next hour): bleeding, the air, a gas, Oxygen not full, the ears' clocks do not need rounds. */
    public boolean roundsMatter() {
        if (dead) return false;
        Double o = survival.get(Rules.Stat.OXYGEN);
        return bleeding > 0 || noAir() || holdingBreath || gasHere() != null || (wearing.contains("Air bottle") && bottleMinutes > 0)
                || (o != null && o < max(Rules.Stat.OXYGEN) - 1e-9) || riotUntil > now() || breathingStage();
    }

    /**
     * THE BREATHING STAGE (`04i` §6b, RULED round 2, Marek 11-27, verbatim: *"When two sedating drugs are taken together - great idea.
     * Yes, lets do that."*): an opioid (morphine, codeine, opium, tramadol, methadone) working with a second depressant (diazepam,
     * alcohol, another opioid) at once: unconscious, Oxygen −1 a round until naloxone or a medic breathes for him; one opioid alone, or
     * ketamine, keeps the breathing [the drug classes real; the stage's form mine, asked and RULED].
     */
    public boolean breathingStage() {
        if (dead || inArrest()) return false;
        int opioid = 0, depressant = 0;
        for (Effect e : effects) {
            if (e.other().getOrDefault("opioid", 0.0) > 0) opioid++;
            if (e.other().getOrDefault("depressant", 0.0) > 0) depressant++;
        }
        return opioid > 0 && depressant >= 2;
    }

    /** Unconscious, not in clinical death: Oxygen 0, or a pump keeping the body alive at Endurance 0 or the cold's end (03b §3c). */
    public boolean unconscious() {
        if (dead || inArrest()) return false;
        if (breathingStage()) return true;   // 04i §6b: the breathing stage
        if (synthetic() && survival.getOrDefault(Rules.Stat.FOOD, 1.0) <= 0) return true;   // the 217th: a machine without power is switched off, not dead
        Double o = survival.get(Rules.Stat.OXYGEN);
        if (o != null && o <= 0) return true;
        return hasPump() && (attrs(false)[Rules.E] <= 0 || atEnd(Rules.Stat.HYPOTHERMIA));
    }

    private boolean atEnd(Rules.Stat st) {
        Double v = survival.get(st);
        return v != null && v >= max(st) - 1e-9;
    }

    // ------------------------------------------------------------------ 03b §3c: the heart
    /** A pump in the chest (the Artificial Heart, any tier that works): no rhythm to lose (Marek, round 20: *"I agree"*). */
    public boolean hasPump() {
        for (Effect e : effects) if (e.other().getOrDefault("pump", 0.0) > 0 && e.strength() > 0) return true;
        return false;
    }

    /**
     * The heart stops while HP holds (03b §3c, RULED): clinical death at once (§5), HP kept. {@code rhythm}: a cause a pump ignores
     * (electricity, a chest blow, Endurance 0, the cold). An implanted defibrillator shocks only when the cause no longer lasts.
     */
    public String stopHeart(String cause, boolean rhythm, Random rnd) {
        if (dead || inArrest()) return "";
        if (rhythm && hasPump()) return "the Artificial Heart pumps on through " + cause + " (a pump has no rhythm to lose)";
        arrestAt = now();
        arrestCause = cause;
        cues.add("heart.stop");
        cprFrom = -1;
        String block = arrestBlock();
        String d = block == null ? autoDefibrillate(rnd) : other("defib_shocks") > 0 ? " The implanted defibrillator cannot help while it lasts (" + block + ")." : "";
        return "CARDIAC ARREST (" + cause + "): clinical death with HP kept" + d;
    }

    /** What still stops the heart, so a revival cannot hold yet (03b §3c: *"the cause dealt with first where it lasts"*); null = none. */
    public String arrestBlock() {
        Effect pump = Emp.pumpOff(this);   // TODO 39: an EMP stopped the Artificial Heart
        if (pump != null) return "the " + Emp.base(pump.name()) + " is switched off (an EMP): restart it first (Engineering " + Emp.need(Emp.tier(pump.name())) + ")";
        if (noAir()) return "no air: out of the water or the sealed place first";
        if (survival.getOrDefault(Rules.Stat.BLOOD, 1.0) <= 0) return "Blood 0: a transfusion first";
        if (atEnd(Rules.Stat.HYPOTHERMIA)) return "the cold at its end: warm him first";
        if (atEnd(Rules.Stat.HYPERTHERMIA)) return "the heat at its end: cool him first";
        if (attrs(false)[Rules.E] <= 0 && !hasPump()) return "Endurance 0: raise it first";
        return null;
    }

    /**
     * The causes a value reaching its end sets off (03b §3c, RULED): Oxygen 0 for E minutes, Blood 0, Endurance 0, the cold's or the
     * heat's end. A pump ignores the rhythm causes (the body stays unconscious instead). Returns the news or null.
     */
    public String checkArrest(Random rnd) {
        if (dead || inArrest()) return null;
        int e = attrs(false)[Rules.E];
        Double o = survival.get(Rules.Stat.OXYGEN);
        if (o != null && o <= 0 && oxygenZeroAt >= 0 && now() - oxygenZeroAt >= Math.max(1, e) / 60.0 - 1e-9)
            return stopHeart("Oxygen 0 for " + Math.max(1, e) + " minutes", false, rnd);
        if (survival.getOrDefault(Rules.Stat.BLOOD, 1.0) <= 0) return stopHeart("Blood 0", false, rnd);
        if (!synthetic()) {   // 04 §1 (RULED 11-15): death at 0; found missing at the 217th
            if (survival.getOrDefault(Rules.Stat.WATER, 1.0) <= 0) return stopHeart("thirst", false, rnd);
            if (survival.getOrDefault(Rules.Stat.FOOD, 1.0) <= 0) return stopHeart("hunger", false, rnd);
        }
        if (atEnd(Rules.Stat.HYPERTHERMIA)) return stopHeart("the heat", false, rnd);
        if (atEnd(Rules.Stat.POISON)) return stopHeart("the poison", false, rnd);   // 04d §1: 100 % = death
        if (hasPump()) return null;
        if (atEnd(Rules.Stat.HYPOTHERMIA)) return stopHeart("the cold", true, rnd);
        if (e <= 0) return stopHeart("Endurance 0", true, rnd);
        return null;
    }

    /**
     * An electric hazard (a live cable, a lightning strike, the lightning anomaly; 03b §3c): its damage, and when the hit reaches 10 an
     * Endurance roll (d10 at most E) or the heart stops. A hazard rolls no crits.
     */
    public String electricHazard(int dmg, Random rnd) {
        cues.add("electric");
        String r = Hud.hit(this, dmg, "normal");
        String metal = Flaws.current(this, dmg);
        if (!metal.isEmpty()) r += "; " + metal;
        String emp = Emp.surge(this, dmg, rnd);   // TODO 40 (RULED 11-29): the current acts as an EMP too
        if (!emp.isEmpty()) r += "; the current as an EMP (" + dmg + ")" + emp;
        if (dmg < Rules.ELECTRIC_HAZARD || dead || inArrest()) return r;
        int d = 1 + rnd.nextInt(10), en = attrs(false)[Rules.E];
        if (Rules.attributeRoll(en, d)) return r + "; the Endurance roll " + d + " ≤ " + en + ": the heart holds";
        return r + "; the Endurance roll " + d + " > " + en + ": " + stopHeart("electricity", true, rnd);
    }

    // ------------------------------------------------------------------ 03b §3c: the ears (RULED round 21)
    /** Never deafened: an Audio Implant of Tier III-IV that works (it sends sound past the eardrum). */
    public boolean deafProof() {
        for (Effect e : effects) if (e.other().getOrDefault("deaf_proof", 0.0) > 0 && e.strength() > 0) return true;
        return false;
    }

    private boolean audioImplant() {
        for (Effect e : implants()) if (e.name().startsWith("Audio Implant")) return true;
        return false;
    }

    /** 0 none, 1 earplugs or muffs (P −1 while worn), 2 electronic muffs (Tier IV: no −1). */
    public int earProtection() { return wearing.contains("Electronic muffs") ? 2 : wearing.contains("Earplugs") ? 1 : 0; }

    public int burstEars() {
        int n = 0;
        for (double h : eardrumHealsAt) if (h > now() + 1e-9) n++;
        return n;
    }

    public boolean ringing() { return ringingUntil > now() + 1e-9; }

    public boolean deaf() { return burstEars() >= 2 && !deafProof(); }

    /**
     * Perception the ears cost (03b §3c, RULED round 21, as Perception, not by ear): ringing −1, one burst eardrum −1, both (deaf)
     * −2, the lasting loss −1 until an Audio Implant, earplugs or muffs −1 while worn; the worst of them counts [mine: one organ].
     */
    public int hearingLoss() {
        if (deafProof()) return 0;
        int l = Math.max(ringing() ? 1 : 0, burstEars());
        if (lastingEarLoss && !audioImplant()) l = Math.max(l, 1);
        if (earProtection() == 1) l = Math.max(l, 1);
        return l;
    }

    /** Tough eardrums (03c: "burst at twice the blast, the ringing halved"): the eardrum roll and the ringing × 0.5. */
    double earFactor() {
        double f = 1;
        for (Data.Gene g : tpl().genes()) f = Math.min(f, g.other().getOrDefault("ears_tough", 1.0));
        return f;
    }

    /** Ringing for these hours (P −1), unless the ears are protected or never deafened; returns the news or "". */
    public String ring(double hours) {
        if (deafProof() || earProtection() > 0 || hours <= 0) return "";
        double h = hours * earFactor();
        ringingUntil = Math.max(ringingUntil, now() + h);
        return "ringing ears for " + SheetView.hours(h) + " (P −1)";
    }

    /**
     * An eardrum roll for each whole ear at {@code chance} % (halved by earplugs or muffs, and by Tough eardrums): a burst eardrum =
     * P −1, Pain 10, no direction to a sound, healed in 1d4 + 2 weeks, 30 % keep a lasting P −1; both = deaf (P −2). Returns news or "".
     */
    public String eardrumRoll(int chance, Random rnd) {
        if (deafProof() || chance <= 0) return "";
        double ch = chance * (earProtection() > 0 ? 0.5 : 1) * earFactor();
        List<String> out = new ArrayList<>();
        for (int k = 0; k < 2; k++) { String s = burst(k, ch, rnd); if (s != null) out.add(s); }
        return earNews(out);
    }

    /** One ear only (a dive below 3 m without a Breath gene, 10 %; 03b §3c): a whole ear, rolled once. */
    public String oneEarRoll(int chance, Random rnd) {
        if (deafProof() || chance <= 0) return "";
        List<Integer> whole = new ArrayList<>();
        for (int k = 0; k < 2; k++) if (eardrumHealsAt[k] <= now()) whole.add(k);
        if (whole.isEmpty()) return "";
        String s = burst(whole.get(rnd.nextInt(whole.size())), chance * earFactor(), rnd);
        return s == null ? "" : earNews(List.of(s));
    }

    private String burst(int k, double ch, Random rnd) {
        if (eardrumHealsAt[k] > now()) return null;
        int d = 1 + rnd.nextInt(100);
        if (d > ch || Feats.escapes(this)) return null;
        eardrumHealsAt[k] = now() + Rules.eardrumHealHours(1 + rnd.nextInt(4));
        addPain(10);
        boolean lasting = 1 + rnd.nextInt(100) <= Rules.LASTING_EAR_LOSS;
        if (lasting) lastingEarLoss = true;
        return (k == 0 ? "the left" : "the right") + " eardrum bursts (" + Math.round(ch) + " %, rolled " + d + "; heals in "
                + SheetView.hours(eardrumHealsAt[k] - now()) + (lasting ? ", a lasting P −1 after" : "") + ")";
    }

    private String earNews(List<String> out) {
        if (out.isEmpty()) return "";
        return String.join(", ", out) + (deaf() ? ": DEAF (P −2, no radio, no spoken orders, lip-reading)" : ": P −1, no direction to a sound, Pain +10");
    }

    /** A Breath gene (Diver, Bajau, Diving reflex, Anoxia, Cold blood): a dive does not hurt the ears (03b §3c). */
    public boolean breathGene() {
        for (Data.Gene g : tpl().genes()) if (g.slot().equals("Breath")) return true;
        return false;
    }

    /** A lasting loss at {@code chance} % (meningitis or a streptomycin-type course: 5 %, 03b §3c). */
    public String lastingRoll(int chance, Random rnd) {
        if (deafProof()) return "never deafened (the Audio Implant)";
        int d = 1 + rnd.nextInt(100);
        if (d > chance || Feats.escapes(this)) return "the hearing holds (" + chance + " %, rolled " + d + ")";
        lastingEarLoss = true;
        return "one ear's hearing is lost for good (" + chance + " %, rolled " + d + "): P −1 until an Audio Implant";
    }

    /** The ears healed (the GM's): no ringing, both eardrums whole, no lasting loss. */
    public void healEars() { ringingUntil = -1; eardrumHealsAt[0] = eardrumHealsAt[1] = -1; lastingEarLoss = false; }

    /** A blast at {@code dist} from a burst of {@code radius} (03b §3c): the eardrum roll and the ringing (1d6 hours). */
    public String blast(double dist, double radius, Random rnd) {
        int[] e = Rules.blastEars(dist, radius);
        return ears(e, 1 + rnd.nextInt(6), rnd);
    }

    /** A flashbang at {@code dist} hexes (03b §3c): ringing (1d6 hours) within 5, an eardrum roll at 15 % within 2. */
    public String flashbang(double dist, Random rnd) { return ears(Rules.flashbangEars(dist), 1 + rnd.nextInt(6), rnd); }

    private String ears(int[] e, int ringHours, Random rnd) {
        List<String> out = new ArrayList<>();
        String b = eardrumRoll(e[0], rnd);
        if (!b.isEmpty()) out.add(b);
        if (e[1] > 0) { String r = ring(ringHours); if (!r.isEmpty()) out.add(r); }
        return String.join("; ", out);
    }

    // ------------------------------------------------------------------ armour (05c-ARMOUR.md; 05 §6b RULED 11-18)
    /** A piece worn: its set (`data/armour.json`), its slot (Head, Chest, Legs, Feet) and its condition 0-100 %. */
    /** A worn piece: its set, slot, condition and the body it is made for (05c §9.5; null in old saves = standard). */
    /** A piece worn: its set, slot, condition, the body it is made for, and its upgrades (05b §3, {@link Upgrades}: "slot=name;..."). */
    /** RULED 12-04 (4): and its quality, ×1 or more: assembled from better parts its DT and DR a little more ({@link Production#stepUp}). */
    /** The 171st: and its MARK, a faction's armour trim ("pattern:material", {@link WorldMap.Look}; "" none): what a disguise reads. */
    public record Worn(String set, String slot, double condition, String fit, String upgrades, double quality, String mark) {
        public Worn(String set, String slot, double condition) { this(set, slot, condition, STANDARD, "", 1, ""); }
        public Worn(String set, String slot, double condition, String fit) { this(set, slot, condition, fit, "", 1, ""); }
        public Worn(String set, String slot, double condition, String fit, String upgrades) { this(set, slot, condition, fit, upgrades, 1, ""); }
        public Worn(String set, String slot, double condition, String fit, String upgrades, double quality) { this(set, slot, condition, fit, upgrades, quality, ""); }
        public Worn { upgrades = upgrades == null ? "" : upgrades; quality = quality < 1 ? 1 : quality; mark = mark == null ? "" : mark; }   // old saves: none = 1, unmarked
        public String fitName() { return fit == null ? STANDARD : fit; }
        public Worn at(double newCondition) { return new Worn(set, slot, newCondition, fit, upgrades, quality, mark); }
        /** The same piece made for another body (its quality and mark kept). */
        public Worn fitFor(String newFit) { return new Worn(set, slot, condition, newFit, upgrades, quality, mark); }
        /** The same piece bearing a faction's mark. */
        public Worn marked(String newMark) { return new Worn(set, slot, condition, fit, upgrades, quality, newMark); }
    }

    // ------------------------------------------------------------------ body fits (05c §9.5, RULED in principle 11-18; the table mine)
    public static final String STANDARD = "standard";
    /** The templates whose body is not the human shape; the Laron gene makes any body small. */
    public static final Map<String, String> TEMPLATE_FIT = Map.of("Orc", "large", "Catfolk", "tailed", "Pikachu", "tailed", "Ent", "huge",
            "Fallen Angel", "winged");
    /** The slots where a body differs from the human shape (a piece of another fit is shared only in the other slots). */
    public static final Map<String, Set<String>> FIT_SLOTS = Map.of(STANDARD, Set.of(), "large", Set.of("Chest", "Legs"),
            "small", Set.of("Head", "Chest", "Legs", "Feet"), "tailed", Set.of("Head", "Legs"), "winged", Set.of("Chest"),
            "huge", Set.of("Head", "Chest", "Legs", "Feet"));

    /** 05b §5 (TODO 18, Marek 11-28): a large or huge body's piece takes twice the material where its shape differs; others once. */
    public static int fitMaterial(String fit, String slot) {
        return ("large".equals(fit) || "huge".equals(fit)) && FIT_SLOTS.getOrDefault(fit, Set.of()).contains(slot) ? 2 : 1;
    }

    /** The work a refit for this body takes, × the piece's kg in hours: large twice, the trivial changes (tailed, winged, small) a
     *  quarter more [EXAMPLE: Marek's "only bit more work"], a standard slot once. */
    public static double fitWork(String fit, String slot) {
        if (!FIT_SLOTS.getOrDefault(fit, Set.of()).contains(slot)) return 1;
        return "large".equals(fit) || "huge".equals(fit) ? 2 : 1.25;
    }

    public String fit() {
        boolean tail = false;
        for (Data.Gene g : tpl().genes()) {
            if (g.name().equals("Laron")) return "small";
            if (g.name().equals(TAIL_LOOK)) tail = true;
        }
        String f = TEMPLATE_FIT.getOrDefault(template, STANDARD);
        if (f.equals(STANDARD) && other("fit_wing") > 0) return "winged";
        return (tail || other("fit_tail") > 0) && f.equals(STANDARD) ? "tailed" : f;   // TODO 104: a fashion tail takes the tailed fit (12-12)
    }

    /** Short sight (the Myopic gene; Bright's, *"myopic: long range -10 without glasses"*): −10 to hit beyond this many blocks without
     *  glasses on (Marek 12-13, 22nd: glasses an item) [the range mine]. */
    public static final int MYOPIA_RANGE = 10;

    public boolean myopic() { return other("short_sight") > 0; }   // TODO 269: by its key, not by its name

    /** Short-sighted with no glasses on. */
    public boolean nearSightedNow() { return myopic() && !wearing.contains("Glasses"); }

    /** The fashion look with a hanging tail (TODO 104): its armour takes the tailed fit, as the Catfolk's. */
    public static final String TAIL_LOOK = "Fashion: animal ears and a tail";

    /** A piece made for one body fits another when they are the same, or the slot is the human shape's in both. */
    public static boolean fits(String pieceFit, String bodyFit, String slot) {
        String p = pieceFit == null ? STANDARD : pieceFit, b = bodyFit == null ? STANDARD : bodyFit;
        return p.equals(b) || (!FIT_SLOTS.getOrDefault(p, Set.of()).contains(slot) && !FIT_SLOTS.getOrDefault(b, Set.of()).contains(slot));
    }

    public boolean fits(Worn w) { return w != null && fits(w.fit(), fit(), w.slot()); }

    /** Crafting needed to make or refit a piece: 25 a tier [EXAMPLE]. */
    public static int craftingFor(int tier) { return 25 * Math.max(1, tier); }

    /**
     * Refitting a worn piece for this body (05c §9.5): a Crafting job at the piece's tier (25 a tier), an hour a kg of the piece
     * [EXAMPLE]; a huge body's piece cannot be refitted (a new one is made). Returns what happened.
     */
    public String refit(String slot) {
        Worn w = armour.get(slot);
        Data.Armour a = w == null ? null : Data.ARMOUR.get(w.set());
        if (a == null) return "nothing worn on the " + slot.toLowerCase(Locale.ROOT);
        if (fits(w)) return "the " + w.set() + " fits you already";
        if (w.fitName().equals("huge") || fit().equals("huge")) return "a huge body's piece cannot be refitted: a new one must be made";
        int need = craftingFor(a.tier());
        if (skill("Crafting") < need) return "refitting the " + w.set() + " needs Crafting " + need;
        armour.put(slot, w.fitFor(fit()));   // its quality and mark kept (the quality was lost here before the 171st)
        double k = fitWork(fit(), slot);   // TODO 18: a large body twice, the trivial changes a quarter more
        return "the " + w.set() + " (" + slot.toLowerCase(Locale.ROOT) + ") refitted for your body: " + (int) Math.ceil(a.pieceWeight(slot) * k - 1e-9)
                + " h of work (the GM passes them)" + (k >= 2 ? "; a large body: twice the work" : k > 1 ? "; a little more work for the change" : "");
    }


    /** What each slot wears (a player's: read from his equipment each second; the items keep the condition). */
    public final Map<String, Worn> armour = new LinkedHashMap<>();

    /** Power Armour Training (05c §3c, RULED 11-18): the hours worn whole with Engineering over 50 (100 teach it), or taught (10 = 100). */
    public double paHours = 0;
    public boolean paTrained = false;

    /** Unlocked from the start, the base can make it: Tier I and II at rarity 1 (RULED 11-18: "at least all T2 with R1"); the rest: {@link Base}. */
    public static boolean knownAtStart(Data.Armour a) { return a.tier() <= 2 && a.rarity() == 1; }

    public static final List<String> ARMOUR_SLOTS = List.of("Head", "Chest", "Legs", "Feet");

    /** The slot over a body part (05 §6b, RULED 11-18: the chest covers the arms and the hands). */
    public static String slotOf(Rules.Part part) {
        return switch (part) {
            case HEAD, EYES -> "Head";
            case TORSO, LEFT_ARM, RIGHT_ARM -> "Chest";
            case GROIN, LEFT_LEG, RIGHT_LEG -> "Legs";
            case LEFT_FOOT, RIGHT_FOOT -> "Feet";
        };
    }

    /**
     * New Vegas's armour by condition (the Fallout Wiki, *Equipment condition*): full protection at 50 % and above, two thirds at 0:
     * × (0.66 + min(0.34 × condition / 0.5, 0.34)).
     */
    public static double conditionShare(double conditionPct) { return 0.66 + Math.min(0.34 * (conditionPct / 100) / 0.5, 0.34); }

    /** Strength for carrying only, from a worn piece (05c §12: the load exoskeleton, +2; 05d round 8). */
    public double carryStrength() {
        double s = 0;
        for (Worn w : armour.values()) { Data.Armour a = setOf(w); if (a != null) s += a.carryStr(); }
        return s;
    }

    /** The piece's set, or null when nothing is worn or it does not fit this body (a misfit gives nothing but its weight, 05c §9.5). */
    private Data.Armour setOf(Worn w) { return w == null || !fits(w) ? null : Data.ARMOUR.get(w.set()); }

    /** The piece over a body part, or null. */
    public Worn armourAt(Rules.Part part) { return armour.get(slotOf(part)); }

    /** Every piece of the set worn: its own effects count (the power armours' Strength, a sealed suit). */
    public boolean complete(String set) {
        Data.Armour a = Data.ARMOUR.get(set);
        if (a == null) return false;
        for (String s : a.pieces()) { Worn w = armour.get(s); if (w == null || !w.set().equals(set) || !fits(w)) return false; }
        return true;
    }

    List<Data.Armour> completeSets() {
        List<Data.Armour> l = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Worn w : armour.values()) if (seen.add(w.set()) && complete(w.set())) l.add(Data.ARMOUR.get(w.set()));
        return l;
    }

    /** The armour's AC: each piece's share of its set's (Fallout's AC adds to the wearer's; condition does not touch it [mine]). */
    public int armourAc() {
        int s = (int) Math.round(other("ac") + (armour.isEmpty() ? other("ac_bare") : 0));   // TODO 52: a gift of his; or while he wears no armour
        for (Worn w : armour.values()) { Data.Armour a = setOf(w); if (a != null) s += a.pieceAc(w.slot()); }
        return s;
    }

    /** DT against a hit on this part of this type: the body's (Normal only: the template and the effects) + the piece's by its condition. */
    public int dtAt(Rules.Part part, String type) {
        Worn w = armourAt(part);
        Data.Armour a = setOf(w);
        return (type.equals("Normal") ? dt() + Evolution.plateDt(this, part) : 0)   // keratin plates (GMd-BODIES §8)
                + (a == null ? 0 : (int) Math.round(pieceDt(a, w, type) * conditionShare(w.condition()) * w.quality()));
    }

    /** DR (a fraction) against a hit on this part of this type: the body's resistance + the piece's by its condition, at most 90 %. */
    public double drAt(Rules.Part part, String type) {
        int i = Arrays.asList(DAMAGE_TYPES).indexOf(type);
        double body = i < 0 ? 0 : resistances()[i];
        Worn w = armourAt(part);
        Data.Armour a = setOf(w);
        double piece = a == null ? 0 : pieceDr(a, w, type) * conditionShare(w.condition()) * w.quality();
        return Math.max(-1, Math.min(0.9, (body + piece) / 100));
    }

    /** The piece's own DT of a type with its upgrades (05b §3; never under 0). */
    static double pieceDt(Data.Armour a, Worn w, String type) { return Math.max(0, a.dt(type) + Upgrades.dt(w, type)); }

    /** The piece's own DR (in %) of a type with its upgrades (05b §3: a lining's Fire DR may go under 0: it burns). */
    static double pieceDr(Data.Armour a, Worn w, String type) { return a.dr(type) + Upgrades.dr(w, type); }

    /** A whole set's attribute changes (the power armours' Strength): temporary, never read by level-up. */
    int armourMod(int i) {
        int s = 0;
        for (Data.Armour a : completeSets()) if (runs(a)) s += a.mods()[i];   // untrained, a power armour is dead weight (05c §3c)
        return s;
    }

    double armourRes(boolean rad) {
        double s = 0;
        for (Data.Armour a : completeSets()) s += rad ? a.radRes() : a.poisonRes();
        if (rad) for (Worn w : armour.values()) if (setOf(w) != null) s += Upgrades.rad(w);   // 05b §3: a hide backing
        return s;
    }

    double armourSkill(String skill) {
        double s = 0;
        for (Data.Armour a : completeSets()) s += a.skills().getOrDefault(skill, 0.0);
        if (skill.equals("Sneak")) s += CLASS_SNEAK[armourClass()];   // the class (05c §3b)
        return s;
    }

    // ------------------------------------------------------------------ the class, the training, the outfit (05c §3b, §3c, §6)
    public static final String[] CLASS_NAMES = {"light", "medium", "heavy", "super-heavy"};
    /** New Vegas's three classes and a fourth, as penalties (Marek 11-18: *"just make the effect a panality"*) [EXAMPLE, mine]. */
    public static final double[] CLASS_KG = {6, 13, 25};
    public static final int[] CLASS_SNEAK = {0, -10, -25, -40}, CLASS_AP = {0, 0, -1, -2};
    public static final double PA_SELF_HOURS = 100, PA_TAUGHT_HOURS = 10, PA_ENGINEERING = 50;

    /** A set's power runs: anything but power armour, or power armour with the training (untrained it is dead weight). */
    public boolean runs(Data.Armour a) { return !armourOff.contains(a.name()) && (!a.powerArmour() || paTrained); }   // TODO 27: an EMP stops it too

    /** TODO 27 ({@link Emp}): the powered sets an EMP switched off, and the powered implants it switched off (out of his effects until mended). */
    public final Set<String> armourOff = new LinkedHashSet<>();
    public final List<Effect> implantsOff = new ArrayList<>();
    /** TODO 52 ({@link Flaws}): those of them dark for want of power; the hour their last unit of Power runs out (-1 = not begun). */
    public final List<String> implantsStarved = new ArrayList<>();
    public double implantsFed = -1;

    /** The powered sets he wears whole that still run (a power armour, a cooled suit). */
    public List<Data.Armour> poweredSets() {
        List<Data.Armour> l = new ArrayList<>();
        for (Data.Armour a : completeSets()) if ((a.powerArmour() || a.cooled()) && !armourOff.contains(a.name())) l.add(a);
        return l;
    }

    /** The armour's worn weight in kg; a power armour that runs counts {@link #servo} of it (its servos carry the rest). */
    public double wornKg() {
        double kg = 0;
        for (Worn w : armour.values()) {
            Data.Armour a = Data.ARMOUR.get(w.set());   // a misfit piece still weighs
            if (a != null) kg += a.weightKg() * a.shares().getOrDefault(w.slot(), 0.0) * (a.powerArmour() && runs(a) && fits(w) ? servo() : 1)
                    * Upgrades.weight(w);   // 05b §3: reinforced x 1.2, lightweight x 0.7
        }
        return kg;
    }

    /** 0 light (to 6 kg), 1 medium (to 13), 2 heavy (to 25), 3 super-heavy. */
    /** TODO 269 (Reckless): the AC his Agility gives, none to a body that never guards itself. */
    public int agilityAc() { return other("no_agility_ac") > 0 ? 0 : Rules.ac(attrs(false)); }

    public int armourClass() {
        double kg = wornKg();
        int k = 0;
        while (k < CLASS_KG.length && kg > CLASS_KG[k] + 1e-9) k++;
        return k;
    }

    /** A whole power armour worn an hour with Engineering or (the 214th) Pilot over 50 (100 such hours teach it). Returns the news, or null. */
    public String paHour() {
        if (paTrained || completeSets().stream().noneMatch(Data.Armour::powerArmour) || Math.max(skill("Engineering"), skill("Pilot")) <= PA_ENGINEERING) return null;
        paHours += 1;
        if (paHours < PA_SELF_HOURS) return null;
        paTrained = true;
        return "Power Armour Training learned (" + Math.round(paHours) + " hours in the suit)";
    }

    /** Taught by anyone trained: 10 hours teach it [EXAMPLE], so an hour taught counts as 10 worn. */
    public String paTaught(double hours) {
        if (paTrained) return "already trained";
        paHours += hours * PA_SELF_HOURS / PA_TAUGHT_HOURS;
        if (paHours >= PA_SELF_HOURS) { paTrained = true; return "Power Armour Training learned"; }
        return "Power Armour Training " + Math.round(paHours) + " of " + Math.round(PA_SELF_HOURS) + " hours";
    }

    public String paText() {
        return paTrained ? "trained" : Math.round(paHours) + " of " + Math.round(PA_SELF_HOURS) + " h (a whole suit worn with Engineering or Pilot over 50, or taught: 10 h)";
    }

    public static final Map<String, Double> SLOT_SHARE = Map.of("Head", 0.15, "Chest", 0.5, "Legs", 0.25, "Feet", 0.10);
    public static final double CLOTHES_ISOLATION_DT = 6, SHOES_ISOLATION_DR = 25;

    /**
     * The outfit (05c §6): each slot's Isolation and Heat at its condition, or ordinary clothes (Isolation DT 6; shoes on the feet
     * Isolation DR 25), weighted Head 15 %, Chest 50, Legs 25, Feet 10. Returns {Isolation DT, Isolation DR %, Heat DT, Heat DR %}.
     */
    public double[] outfit() {
        double[] o = new double[4];
        for (String slot : ARMOUR_SLOTS) {
            double sh = SLOT_SHARE.get(slot);
            Worn w = armour.get(slot);
            Data.Armour a = setOf(w);
            if (a == null) { o[0] += sh * CLOTHES_ISOLATION_DT; if (slot.equals("Feet")) o[1] += sh * SHOES_ISOLATION_DR; continue; }
            double c = conditionShare(w.condition()) * w.quality();   // RULED 12-04 (4): a piece of better parts a little better
            o[0] += sh * pieceDt(a, w, "Isolation") * c;   // 05b §3: a lining warms
            o[1] += sh * pieceDr(a, w, "Isolation") * c;
            o[2] += sh * pieceDt(a, w, "Heat") * c;
            o[3] += sh * pieceDr(a, w, "Heat") * c;
        }
        return o;
    }

    /** A cooled set worn whole whose power runs (the power armours, the EOD suit's fan): isolation does not stop it venting. */
    public boolean cooled() { return completeSets().stream().anyMatch(a -> a.cooled() && runs(a)); }

    /** The comfort interval in °C (05c §6; part 4's naked human 16-31): 16 − Isolation DT to 31 − Isolation DT + Heat DT (cooled: 31 + Heat DT). */
    public int[] comfort() {
        double[] o = outfit();
        return new int[]{(int) Math.round(16 - o[0]), (int) Math.round(31 + o[2] - (cooled() ? 0 : o[0]))};
    }

    /** What stops a nail or glass under his feet, by the piece's Normal DT: a light shoe, a rubber boot, a work boot, a steel sole, more. */
    public static final double SHOE_SOLE = 0.3;
    static final double[] SOLES = {0.5, 0.8, 0.95, 1};

    /**
     * TODO 123 (Marek 12-16: the boots *"should also protect against environmental damage from ground (glass, traps, sharp stones,
     * burning/hot ground etc."*): the share of what lies on the ground that does not get through to his foot: the Feet piece by its
     * Normal DT and its condition; no piece = light shoes [the steps mine, EXAMPLE; a safety boot's steel sole stops a nail at 1100 N,
     * EN ISO 20345].
     */
    public double soles() {
        Worn w = armour.get("Feet");
        Data.Armour a = setOf(w);
        if (a == null) return SHOE_SOLE;
        return SOLES[(int) Math.max(0, Math.min(SOLES.length - 1, Math.round(pieceDt(a, w, "Normal"))))] * conditionShare(w.condition());
    }

    /** Trench foot's water resistance (04b §3c, RULED: the boots' Isolation): the Feet piece's Isolation DR; a sealed suit 1; shoes 0.25. */
    public double bootsWater() {
        Worn w = armour.get("Feet");
        Data.Armour a = setOf(w);
        if (a == null) return SHOES_ISOLATION_DR / 100;
        if (a.sealed() && complete(a.name())) return 1;
        return Math.max(0, Math.min(1, pieceDr(a, w, "Isolation") / 100));
    }

    /**
     * A hit's wear on the piece over the part (New Vegas: armour wears only when a hit's power exceeds its DT; how much is not
     * published): what the piece's DR stopped beyond its DT, (raw − DT) × DR, in item health (Marek 11-18: *"make it work with DR as well"*), the set's item health shared by its pieces [EXAMPLE, mine].
     * Returns the note, or "".
     */
    public String wearArmour(Rules.Part part, double raw) { return wearArmour(part, raw, "Normal"); }

    public String wearArmour(Rules.Part part, double raw, String type) { return wearArmour(part, raw, type, 1); }

    /** The same for a part's share of a hit spread over the body (a blast: {@link #blastHit}): the wear × the share. */
    public String wearArmour(Rules.Part part, double raw, String type, double ofHit) {
        Worn w = armourAt(part);
        Data.Armour a = setOf(w);
        if (a == null || ofHit <= 0) return "";
        double share = conditionShare(w.condition()), dt = pieceDt(a, w, type) * share, dr = Math.max(0, pieceDr(a, w, type)) / 100 * share;
        if (raw <= dt || dr <= 0) return "";
        double loss = (raw - dt) * dr / a.pieceHealth(w.slot()) * 100 * ofHit * (1 + other("armour_wear"));   // TODO 84: the glass slug
        double c = Math.max(0, w.condition() - loss);
        armour.put(w.slot(), w.at(c));
        return " Your " + w.set() + " (" + w.slot().toLowerCase(Locale.ROOT) + "): " + Math.round(w.condition()) + " → " + Math.round(c) + " %.";
    }

    /** A blast's hit on him: the HP it takes, what each part took, the wear's note (the pieces, the implants). */
    public record BlastHit(int dmg, EnumMap<Rules.Part, Double> parts, String log) {}

    /**
     * A blast strikes every part at once (Marek 11-28 evening: *"I think it should hit all parts with the direction-ration"*): each
     * part takes its share of the body seen from the burst ({@link Rules#strikeShares}, the eight directions, no reflex) of the
     * whole blast through its own piece, share × max(0, raw − its DT) × (1 − its DR), Normal damage; the HP = the sum. Even armour
     * gives what the chest piece alone gave before; a helmet alone stops more of a blast from the side (the head 14 %) than from the
     * front (7 %). Each piece wears by its parts' shares, the implants in each part by that part's damage. {@code phi} = the
     * burst's direction from where he faces ({@link Rules#bearing}).
     */
    public BlastHit blastHit(double phi, double raw) { return blastHit(phi, raw, 0); }

    /** The same in a stance (Marek 11-28 night: *"smaller overall profil should help from getting hit"*): the parts' shares as he
     *  is seen, the whole × his presented area against a standing man's from the burst ({@link Rules#exposure}). */
    public BlastHit blastHit(double phi, double raw, int stance) { return blastHit(phi, raw, stance, "Normal"); }

    /** The same of a damage type (TODO 77: a fire bottle's flames, a burning Ropák's flare: each part through its own piece's Fire). */
    public BlastHit blastHit(double phi, double raw, int stance, String type) {
        EnumMap<Rules.Part, Double> shares = Rules.strikeShares(phi, false, false, 1, stance), got = new EnumMap<>(Rules.Part.class);
        double ex = Rules.exposure(stance, phi);
        for (Rules.Part p : shares.keySet()) shares.put(p, shares.get(p) * ex);
        double sum = 0;
        for (Map.Entry<Rules.Part, Double> e : shares.entrySet()) {
            if (e.getValue() <= 0) continue;
            double dr = Math.max(0, Math.min(1, drAt(e.getKey(), type)));
            double d = e.getValue() * Math.max(0, raw - dtAt(e.getKey(), type)) * (1 - dr);
            got.put(e.getKey(), d);
            sum += d;
        }
        Map<String, Double> before = new LinkedHashMap<>();
        for (Map.Entry<Rules.Part, Double> e : shares.entrySet()) {
            Worn w = armourAt(e.getKey());
            if (w == null || e.getValue() <= 0) continue;
            before.putIfAbsent(w.slot(), w.condition());
            wearArmour(e.getKey(), raw, type, e.getValue());
        }
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Double> e : before.entrySet()) {
            Worn w = armour.get(e.getKey());
            if (w != null && Math.round(w.condition()) < Math.round(e.getValue()))
                sb.append(" Your ").append(w.set()).append(" (").append(w.slot().toLowerCase(Locale.ROOT)).append("): ")
                        .append(Math.round(e.getValue())).append(" → ").append(Math.round(w.condition())).append(" %.");
        }
        for (Map.Entry<Rules.Part, Double> e : got.entrySet()) sb.append(wearOnHit(e.getKey(), (int) Math.round(e.getValue()), false));
        return new BlastHit((int) Math.round(sum), got, sb.toString());
    }

    /**
     * What is worn, read from the equipment (a player each second): the slots, then the gear the gas rules read: the big gas mask
     * on the head (with the filters carried), a sealed suit (the hazard suit; Tactics' environmental armour with its own gas filter
     * [mine]) keeping the acid off.
     */
    public void setArmour(Map<String, Worn> worn, boolean gasFilter, boolean oldCoFilter) {
        gasFilter |= oldCoFilter;   // the 151st: one filter; a CO filter carried from before counts as it
        armour.clear();
        armour.putAll(worn);
        if (has("Death Wish")) armour.values().removeIf(w -> { Data.Armour a = setOf(w); return a != null && a.dt("Normal") > 0; });   // TODO 59: clothes only, a plate on him protects nothing
        boolean small = wearing.contains("Small gas mask");
        wearing.remove("Gas mask");
        wearing.remove("Hazard suit");
        Worn head = armour.get("Head");
        boolean mask = head != null && head.set().equals("Gas mask");
        for (Data.Armour a : completeSets()) {
            if (a.sealed()) wearing.add("Hazard suit");
            if (a.sealed() && a.gasDr() > 0) { mask = true; gasFilter = true; }   // 199 (the 150th): a filter only in a sealed suit; a Gas DR elsewhere is Tactics' copy (the bandings)
        }
        if (mask) {
            wearing.add("Gas mask");
            if (!small) {
                maskFilters.clear();
                if (gasFilter) maskFilters.add("gas");
            }
        }
    }

    // ------------------------------------------------------------------ the synthetic body (Marek 11-16)
    /**
     * Robots and androids (Marek 11-16: *"they still need energy in form of electricity. And they should still clean their memory
     * from time to time."*): food is their POWER (recharged at a charging point), sleep is their MEMORY (cleaned like sleep), no water.
     */
    public boolean synthetic() { return "power".equals(tpl().needs()); }

    public String statName(Rules.Stat st) {
        if (synthetic()) {
            if (st == Rules.Stat.FOOD) return "Power";
            if (st == Rules.Stat.SLEEP) return "Memory";
        }
        return SheetView.name(st);
    }

    /** A stage as this body names it (the effects stay the stage's own). */
    public String label(String stage) {
        if (stage == null || !synthetic()) return stage;
        return stage.replace("Starvation", "Power Loss").replace("Sleep Deprivation", "Memory Clutter");
    }

    /** A plain character of a template, its points spread legally (03b §1), fed and rested: an NPC figurant's start. */
    public static Character blank(String name, String template) {
        Character c = new Character();
        c.name = name;
        c.applyTemplate(template);
        Data.Template t = c.tpl();
        int left = t.attributePoints();
        for (int i = 0; i < 7; i++) { c.base[i] = t.fixedAttr(i) ? 0 : Math.max(1, 1 - t.mods()[i]); left -= c.base[i]; }
        for (int guard = 0; left > 0 && guard < 200; guard++) {
            int i = guard % 7;
            if (!t.fixedAttr(i) && c.base[i] < 10) { c.base[i]++; left--; }
        }
        c.hp = c.hpMax();
        for (Rules.Stat st : Rules.Stat.values())
            c.survival.put(st, switch (st) { case POISON, RADS, HYPOTHERMIA, HYPERTHERMIA, PAIN -> 0.0; default -> c.max(st); });
        return c;
    }

    // ------------------------------------------------------------------ the example
    /** The EXAMPLE character: a human with two traits, three tags, an implant and a hangover, survival as the workbook's sample. */
    public static Character sample(String player) {
        Character c = new Character();
        c.player = player;
        c.created = false;   // the sample waits for the creation form (a CoS grant waits with it)
        c.applyTemplate("Human");
        c.fit(Data.IMPLANTS.get("Audio Implant"), 4, null);
        c.effects.add(new Effect("Hangover (example)", false, new int[]{0, -1, 0, -1, 0, 0, 0}, 3));
        c.traits.add(new Feat("Brittle Bones", "trait (Wasteland 2)", "+2 AP; movement costs double the AP (Marek)"));
        c.traits.add(new Feat("Medical Marvel", "trait (Wasteland 3)", "+5 HP; nobody can stabilise you (no Field Surgeon, no first aid when dying)"));
        c.tags.addAll(List.of("Guns", "Medicine", "Sneak"));
        c.points[Rules.skillIndex("Guns")] = 30;
        c.points[Rules.skillIndex("Medicine")] = 25;
        c.points[Rules.skillIndex("Sneak")] = 12;
        c.unspentSkillPoints = 19;
        c.xp = 120;   // level 1 on the PCs' table (level 2 at 250)
        c.hp = c.hpMax();
        c.survival.put(Rules.Stat.WATER, 0.85 * c.max(Rules.Stat.WATER));
        c.survival.put(Rules.Stat.FOOD, c.max(Rules.Stat.FOOD));
        c.survival.put(Rules.Stat.SLEEP, c.max(Rules.Stat.SLEEP));
        c.survival.put(Rules.Stat.POISON, 0.0);
        c.survival.put(Rules.Stat.RADS, 50.0);
        c.survival.put(Rules.Stat.HYPOTHERMIA, 0.0);
        c.survival.put(Rules.Stat.HYPERTHERMIA, 4.0);
        c.survival.put(Rules.Stat.BLOOD, c.max(Rules.Stat.BLOOD));
        c.survival.put(Rules.Stat.PAIN, 0.0);
        c.survival.put(Rules.Stat.OXYGEN, c.max(Rules.Stat.OXYGEN));
        return c;
    }

    /** Perks shown on the sample's perk page (a few of `02c` §2, with their gates). */
    public static final List<Feat> SAMPLE_PERKS = List.of(
            new Feat("Swift Learner", "any skill 50", "+15 % XP"),
            new Feat("Awareness", "Survival or Guns 50", "you see the HP, armour, weapon and ammo of anyone you see"),
            new Feat("Toughness", "Athletics or Survival 75", "+10 % DR and +2 DT against normal damage"),
            new Feat("Tag!", "any skill 100", "a fourth tagged skill"),
            new Feat("Educated", "any skill 100", "+4 skill points a level"),
            new Feat("Medic!", "Medicine 50", "healing an ally takes half the AP and heals x1.5"),
            new Feat("Living Anatomy", "Medicine 100", "+5 damage a hit against the living, +15 to aimed shots at body parts"),
            new Feat("Field Surgeon", "Medicine 150", "brings a dying ally (not dead) back to 1 HP for 4 AP, once per ally a battle"),
            new Feat("Quick Draw", "Guns 50", "reloading and switching weapons cost half the AP"),
            new Feat("Sniper", "Guns 100", "aimed shots +25 to hit, no range penalty within the weapon's range"),
            new Feat("Bonus Move", "Athletics 50", "+3 AP of movement only, each turn"),
            new Feat("Cautious Nature", "Survival 50", "never surprised: you always act in the first round"),
            new Feat("Quick Pockets", "Athletics 50", "taking an item from your pack costs 1 AP less"),
            new Feat("Run 'n Gun", "Guns 75", "no penalty for shooting after moving"),
            new Feat("Tunnel Rat", "Sneak 75", "crawling costs no more AP than walking"));

    /** Whether a perk's gate is met: reads "Skill N" or "A or B N" or "any skill N" (permanent values). */
    public boolean meets(Feat f) {
        String g = f.gate();
        String[] parts = g.split(" ");
        double need;
        try { need = Double.parseDouble(parts[parts.length - 1]); } catch (NumberFormatException e) { return false; }
        double[] v = skills(true);   // gates read permanent values (Marek 11-14)
        if (g.startsWith("any skill")) { for (double x : v) if (x >= need) return true; return false; }
        for (String s : g.substring(0, g.lastIndexOf(' ')).split(" or "))
            try { if (v[Rules.skillIndex(s.trim())] >= need) return true; } catch (IllegalArgumentException ignored) {}
        return false;
    }
}
