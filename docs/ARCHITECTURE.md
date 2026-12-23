# Falloutak: the architecture (read this before searching the code)

A Paper 1.21.11 plugin (Java 21) for the tabletop game Fallouťák. One package, `cz.lollywood.falloutak`. Every rule is unit-tested
outside the game; the game itself is for the look and feel. The rules' text lives on the group's wiki, not here.

## The layers
1. **Rules, pure Java** (no server needed, the tests call them directly): `Rules`, `Combat`, `Data`, `Diseases`, `Conditions`,
   `Poison`, `Wounds`, `Meals`, `Spoil`, most of `Character`, `Production`, `Population`, `Research`, `WorldMap`, `Tick`.
2. **State** (saved as JSON in `plugins/Falloutak/`, all through `Store.write` / `Store.save` / `Store.read`, so a file is written
   whole and an unreadable one is kept aside as `<name>.bad-<time>.json`): `Character` (one file each), `Base`, `Production`,
   `Population`, `Zones`, `Travel`, `Crews`, `Tick`, `Saves`.
3. **The game's surface** (Paper API): `FalloutakPlugin` (commands, events, the server clock), `Hud` (each character's hour),
   `Menus` / `Forms` / `SheetView` / `Works` / `Labs` (the pages), `Ui` + `Txt` (pages as data, laid out in columns), `Battle` /
   `Raiders` / `Arena` / `Path` (the battle), `Travel` / `MapView` / `Maps` (the world map), `Items` / `Storage` (items and chests),
   `Sfx` / `Narrator` / `Icons` / `Creatures` / `BmModels` (sound, voice, pictures, models).

## The main flows
- **A game hour of a character** (`Hud.hour`): `Character.readAttributes` (the hour's maxima from the current attributes, `lagAttrs`; the bars and HP keep their share, 0.115.0) → the hour's body heat once (`Character.thermo` → `Rules.thermo`: the air of `Travel.air`, set by the GM, against the outfit's comfort interval moved down by `Character.activity`; 04 DRAFT 2, 0.114.0) → the survival bars move by `Character.hourly` (the sweat off the water, food by activity and the Starvation stage, sleep only to the maximum minus `sleepDebt`; `sleepDay` each morning) → `Poison.hour` (the antidotes at work, each bitten limb's depot into the bar by its hold, the tourniquets' ischemia, the hourly roll that only takes away, the sweat; 0.117.0) → the stages' HP (the Poisoning's × `Poison.drain`) → the sun → the radiation
  crisis and the glowing one → once a day the mutation episode and the carried food's spoiling (`Spoil.carried`) → healing
  (`Hud.heal`) → the radiation rolls, therapies, grafts → the lifetime rads → `Diseases.hour` (cancer's year, the sick nearby, every
  disease's race) → `Wounds.hour` (a wound past its first hour rolls its infection by its care, 0.119.0) → `Conditions.hour` (trench foot, scabies, latent tuberculosis, scurvy's HP) → gases, power armour, the heart's
  arrest → the timed effects count down.
- **The GM passes time** (the pass-time page in `Menus`): the groups work (`Roster.work`) → the crews outside (`Crews.advance`, TODO 95) → the caravans (`Caravans.advance`, TODO 113) → the base's people's factors by species
  and their group's Survival (`Meals.npcFactors`) → `Production.advance` runs the buildings hour by hour and, each new day, the water,
  the people's food, the soap and `dayHook` = `Meals.baseDay` for each character in the base (his own meals from the store,
  scurvy's day) → `Hud.pass` runs each character's hours.
- **A march on the world map** (`Travel.go`): `Travel.walk` steps by terrain and rolls the encounters every 4 hours, adds up the hot
  patches' rads walked through (`WorldMap.spotRads`, the 77th; a party with a Geiger counter goes round them, `Travel.geiger`) → `Hud.pass` for
  the party at those rads an hour (`Character.locationRads`, then the patch where it stands) → the weekly world tick (`Tick`) catches up (a FORAGE, `Forage.forage`, TODO 94: the party stands, `Travel.stay` rolls the
  same way, each forager checked hour by hour against the finds of the land round it (hunting, gathering or scavenging), `WorldMap.around` over river16, village16
  and the ruins; the catch dressed as raw food; a meeting goes to the same scene) → an encounter becomes a scene (talk, toll, go round, ambush) → a fight is
  played on a battle map (`Arena`) with `Battle` and `Raiders` → the field after it (`Loot`).
- **A battle turn:** the player spends AP in `Battle`; a shot or blow goes through `Combat` (to-hit, the d100, crits, damage after
  DT and DR); a hit on a player goes through `Battle.hitPlayer` (HP, Pain, bleeding, the wound opened by its class:
  `Wounds.open`, its roll an hour later after the care); the enemies' turn is `Raiders` (the giant tick's bite also `Diseases.tickBite`; a venomous creature's, the Radmie's, `Poison.bite` where the strike lands it; every melee strike on a player lands by `Rules.strikePart`, the body's area seen from the attacker's side with the free hands' reflex, `Battle.freeHands`, in the shield's eight directions, `Rules.octant`, only the parts below a smaller creature's height, `Rules.reach` and `Rules.BANDS`, a crouched or prone man by his stance's body, `Rules.BANDS_CROUCHED` and `Rules.exposure`; a blast strikes every part at once by its share, each through its own piece, `Character.blastHit`). A gun takes its calibre's rounds (a
  rounds category a calibre); each magazine holds one load, whose damage modifier, penetration and fouling hit (`Battle.reload`,
  `Battle.ammoMods`; old round items map to their calibre by `Production.RENAMED`).
  The round's order (05-BATTLE §1, 0.156.0): `Battle.order` (round 1 and a talk the sides; from round 2 every figure by Initiative,
  neighbours of one side one `TurnBlock`), `begin` at the fight's start, `nextBlock`, `partyPhase(f, block)` (`Fight.turn`: the
  players whose turn it is), `partyMaybeDone`/`partyDone` (the round's last party block: bleeding, batteries; the block's thinking
  drones after its players), `enemyPhase(f, who, label, then)` → `Raiders.run(f, who, theirs, done)`.
  A danger's gun at another (TODO 86, `Raiders.cross`) fires as at a player: `ready` (his gun seen to), `crossVolley` (the mode picked,
  a hot fusion gun or a rocket too near held), `fireAt` (the spray, the rocket's `Battle.explode` with no player, the missed shot, the
  jam, the critical failure, the heat).
  A player's own drone (TODO 28, `PlayerDrones`): a drone design on the belt is its controller (`Battle.useBelt` → `use`): `launch` (a
  figure of the party's side, `Target.owner`, its attacks by his Pilot via `Arena.target(..., skill)`, its gun loaded with his rounds),
  `take` (`State.flight`: his eyes the drone's, a Mannequin his body, the hotbar the drone's; `Battle.spent` charges `Flight.cost`, the
  drone's AP a block; `beyond` its link), `click` (the gun by `Raiders.fireAt(..., party)`, `dive`, `drop`), `back`/`land`; `roundOver`
  (the battery), `settle` (back into his gear, `Items.drone` and `Items.charge`). `Battle.stands` keeps a flying player off the lines.
  Baggage or the company (`company`): a drone in the pack weighs its statblock's mass (`Items.kg`); a ground robot or a fusion or
  thinking one goes with the company, only its controller carried, and `deploy` puts it up beside him at the fight's start (its item
  names its figure, `Items.up`). The high ground: `Combat.heightTerm` (`Shot.above`).
  The jammer and the enemies' operators (TODO 28, 91, `Jammer`): the jammer on the belt (`Battle.useBelt` → `toggle`, `Fight.jammers`);
  `sweep` (run by `Battle.checkOver`, at the enemies' turn and before each drone's, and by `PlayerDrones.use`) cuts a radio drone's link
  (`jammable`, `Target.linkLost`: the FPVs fall, the rest hover) within its reach or when its operator is down (then it lands,
  stopped), gives it back out of reach, takes a player flying it back to his body; `PlayerDrones.beyond` and `launch` refuse its reach.
  A raider group's or a community patrol's operator (`Arena.ops`: BAND, CAMP, ARMY by its kind; `operatorDrone`, `operate`: `Target.operator`, `flies`, `piloting`, the patrol's `peaceable` passed on) holds while his drone is up.
  The rest of a player's drones (TODO 28): a flat battery takes a cell (`recharge` outside a fight from `FalloutakPlugin.onUse`;
  `swap` in it, the cell by its id in `State.used`, `settleGear` taking the ids before the energy weapons' `Power`); the thinking one
  plays its own turn (`ownTurn`, `Raiders.run` → `cross`, a flyer flying to a shot, `fireAt(..., party)`); the spotters' glow (`spot`,
  `Fight.spotted`, run by `Jammer.sweep` and `follow`); the wheeled one carries (`carrier`, `load`, `Target.carried`, `away` at the edge).
  Spotting's bonus: `Combat.spotTerm` (`Shot.spotted`, set in `Battle.shot`, `Raiders.aim`, `aimAt(f, ...)`, `plainHit`); the tracked
  one's mortar: `loadBombs`, `mortar` (his 60 mm bombs, `PlayerDrones.BOMBS`, `Target.mortarKey`).
  The person behind the weapon (05d rounds 3-5): `Battle.handBonus` (Strength by GURPS, the skill; Unarmed twice), `piercing`
  (Unarmed 150: the DT a fifth), `guardAc` (AC against blows from the weapon's skill), `recoilBonus`, `reloadAp`, `unaware` (the crit
  chance x2); the shock `Battle.shock` (an NPC) and `Battle.shockPlayer` (a player: his armour's Isolation, AP lost next turn); the Chi Master perk `Battle.chiLevel`, `chiDamage`, `reach`, `chiName` (Occultism, the hidden 16th skill of
  `Rules.SKILLS`, shown as `Rules.hiddenWord`; its gate two conditions, `Data.Perk.also` + `Rules.gateMet`) and from Occultism 200
  its Kamehameha (`Battle.KAME`, `kamehameha`, the beam `onBeam` + `beam`); a melee weapon on a Power cell (`Weapon.cell`, `CELL_DRAW`:
  the Plasma saber, 05d round 7); black powder and the AP rules (05d round 7): `Weapon.reload`, `lock`, `powder`, `pierce`,
  `Battle.reloadAp` (the skill's scale, fouled +50 %), `misfire`, `fouled`, `turnAp` (unused AP carried), `partPay` + `reloadStep`,
  `cleanStep` (long actions in parts), the smoke (`State.smokeRound`, read by `Raiders`).
  The armour's renamed sets resolve by their old name (`Data.ARMOUR`'s `get` + `ARMOUR_WAS`, armour.json "was"); a piece's Strength for
  carrying only (`Armour.carryStr`, `Character.carryStrength`: the load exoskeleton, 05c §12).
  Shields (05c §11): `Data.SHIELDS` (`data/shields.json`), the off hand from his own kit (`State.shield`, `shieldHealth`, written back to
  the item after the fight), facing = his yaw as his turn ends (`State.faceYaw`), `Battle.frontal`, `shieldHit`, `shieldTake` (called by
  `Raiders` on a shot and a blow before his armour), `shieldObscures` (a holed shield: -10); the unused AP saved at the turn's end
  (`State.carry`).
  The throws, blows and darts (05d round 7): `Weapon.entangle` (bolas, net: `Target.entangled`, freed in `Raiders.plan` by `Battle.tearsFree`),
  `throwsName` (the spear-thrower's javelins), `noGuard` (the war flail), THE SLEEP DARTS (0.111.0, `04j` §7h: `Battle.dose` reads the load,
  `sleepRounds` by the body (`PERSON_HP`, `LARGE_HP`: only the Tier IV knockout takes the large), `dart` sets `Target.sedatedAt`, asleep at once or
  `drowsy` (AP −1 in `Raiders.plan`/`cross`); the double dose's `breathRisk` sets `Target.breathStopAt`, `Raiders.breathEnds` kills him;
  on the field `Loot.Body.breathless`, `Loot.settleBreath` (the field's clock), `Loot.naloxone` from the pack). THE TTR (0.112.0, Marek 11-28: one row's items are
  interchangeable in the base, so they must be worth about the same, or the type is only parts for an assembly): the darts are an
  assembly of Chems and Chemicals rows (no chem of their own); a design's part may carry its own rarity (`Production.Part.rarity(d)`,
  used by every `Base` assembly loop: the Opium darts take Chems II R2).
  The traps (05d §7c): `Data.TRAPS` (`data/traps.json`), the skills Traps, Mines, Alarms (`Rules.COMBOS`), `Battle.Trap` in `Fight.traps`,
  `setTrap` (`/sheet trap`), `trapAt`, `knownTraps` (blocked cells in `Raiders.taken`), `spots`, `inCone`, `spring`; `Raiders.trapCut` on the
  raider's and the beast's walk and on a hunted animal's flight; a pit's victim loses its next turn (`Target.inPit`).
  Dug before a fight (a pit, a deadfall): `Travel.dig` (`/travel dig`, the scene's Dig buttons, only before an ambush seen in time or a
  hunt; `Travel.Dug` in `Travel.dug`), laid by `Arena.layDug` (half-way to them, or past the hunted animals short of the edge; `standNear`,
  `toEdge`) into `Fight.traps` when the battle map starts.
  The pavise set down (05c §11): `Battle.pavise` (`/sheet pavise`, 4 AP down or up), `State.wall` (`Battle.Wall`, a display entity),
  `behindWall`, `wallCovering`, `wallTake` and `wallObscures` (called by `Raiders` on a shot, before a held shield), `wallCells` (in
  `Raiders.taken`), `removeWall` (taken up, or at `stop`).
  The dart's sleep: `Target.asleep` (out of the fight: `inFight`), on the field `Loot.Body.asleep` (taken alive: `Loot.takeAlive`), one
  that ran off darted a trail (`Loot.Body.trail`, `Loot.track`: Survival `TRAIL_NEED`, found = its kill XP, `Loot.team`).
- **A body's HP and its kill XP** (TODO 41, 0.139.0): `Arena.loadFoes` gives each statblock `Rules.bodyHp` from its `mass_kg` (the cube
  root of mass / 70 kg x `Rules.hpMax`, `template_hp` or a human's `BODY_TEMPLATE_HP`); `Arena.target` builds the figure and sets
  `Target.xp = Battle.killXp` (`Rules.killXp`: 9 x its HP / `yardstickHit` (the hunting rifle, `KILL_XP_GUN`, through its DT and DR; 0.140.0)
  x `perTurn`); every
  award pays `Battle.xpOf` (`Battle.settle`, `endTalk`, `allies`, `Loot.track`) through `Roster.killAward`; the GM names a statblock or a
  number (`Arena.xpOfKey`: `/xp kill`, the menu's Enemies beaten). The poison bar `Battle.poisonMax` by `Target.massKg`.
- **A figure's armour by part** (TODO 34, 0.158.0): a statblock's `wears` (outfits of `armour.json` sets, one drawn a figure by
  `Arena.OUTFITS`, each piece at 40-90 %) or `armour` (a creature's parts) -> `Arena.armour` -> `Target.partDt`/`partDr` (`dtAt`,
  `drAt`), `Target.worn` (a search takes them: `Loot.search`, `Loot.pieces`); `Target.dt`/`dr` = the parts' mean (morale, the
  anomalies); an unaimed hit lands by `Battle.lands` (a man's shape: `Rules.strikePart`; a creature: `Battle.CREATURE_SHARES`), the
  log by `Battle.armourSaid`; a blast or the cone trap strikes every part at once by `Battle.spread` (TODO 92, 0.159.0: a man's
  parts seen from the burst and his stance, as `Character.blastHit`; a creature by its areas; summed over `Combat.damageExact`);
  `Battle.killXp` goes through the armour the figure HAS (0.161.0, Marek 12-01): `Battle.yardstickHit(Target)` = the hunting
  rifle's hit where an unaimed hit lands, each part through its own; `Arena.xpOfKey` of a person's statblock = its own DT/DR (138).
- **The people's looks** (TODO 93, 0.160.0): a statblock with `wears` spawns as a `Mannequin` (`Arena.spawn`; a pillager where the
  server has none) and `Arena.dress` puts each drawn piece (`Items.piece`) in its slot with the kind's trim (`Items.trim`) and the
  kind's name as the Mannequin's description; a kind's look (`WorldMap.Look`: `trim`, its own `wears`) comes from the PRIVATE
  `worldmap.json` (`fallout_danger_sim.py` `LOOKS`, `--looks` writes them into an export) and reaches `Arena.target`; a dead man's
  equipment is cleared (`Battle.label`): his pieces are the search's. His skin (0.162.0): one of the look's `skins` (`Arena.skinFor`,
  `Target.skin`) as the Mannequin's profile skin patch `falloutak:entity/people/<name>`, painted by `tools/paint_skins.py` into
  `pack/assets/falloutak/textures/entity/people/` (`tools/build_pack.py` packs them); only while `FalloutakPlugin.packRequired`
  (a pack url set and `required: true`): a player without the pack would see the missing texture. Our drawings of the pieces
  (0.163.0): a set in `Items.DRAWN` gets the equipment asset `falloutak:<slug>` on its material's own equippable (`Items.draw`, in
  `Items.make`; a joining player's older pieces by `Items.redraw`), under the same condition (`Items.drawingsOn`); its two layers,
  its definition and a 16 x 16 picture of each piece painted by `tools/paint_armour.py` (with a 3D preview of the outfits), packed by
  `build_pack.py`. MockBukkit gives a piece no equippable of its material: the asset itself is checked in the game.
- **The Krtek's trembling** (TODO 77, 0.158.0): a statblock's `"senses": "tremor"` -> `Target.tremor`; `Battle.perceives` then
  asks `Senses.feels` (its hearing, and `Senses.tremor`: P x 4 x the posture x the tread, `treadOf` a figure's mass, a player's
  armour class; no sight); `Battle.figure` finds another figure's Target.
- **Fire on a figure, the Ropák's flare** (TODO 77, 0.169.0): `Target.fireDt`/`fireDr` by part (a person's pieces' Fire from
  `Arena.armour`, a creature's statblock `fire`; none = its Normal ones), read by `Target.dtAt(part, type)` in a shot and in
  `Battle.spread(..., type)`; `Battle.explode(..., type, bang)` (a rocket by its weapon's type, the fire bottle "Fire" with no bang)
  and `Character.blastHit(..., type)` on a player (`Battle.heat`: x3 into Hyperthermia). Whom fire reaches: `Battle.ignite` (the
  visual fire for `FLAME_TICKS`, no harm over time); a statblock's `flare` flares once onto whoever stands within `FLARE_REACH`,
  catching the others that flare. The fire bottle is the belt's own `firegren` (`Combat.FIRE_BOTTLE_*`, Fallout 2's Molotov).
- **A robot in the fight** (TODO 28, 0.139.0): `Target.machine` (`arena-foes.json` `machine`, `iso`, `fixed`, `attack_type`); an
  Electrical hit through its Isolation (`Emp.passes`, the DR may be negative) and no shock but `Emp.robotHit` -> `Emp.robotOff` by the
  part hit (sensors = `blind`, `gunOff`, `meleeOff`, `legsOff`, the CPU and power from `Emp.ROBOT_CORE` = `stopped`); the pulse grenade
  (`Battle.emp`) takes its HP and every part (`Emp.robotPulse`); `Battle.hurt` wrecks it at 0 (no blood, no knock-out); no doses
  (`dart`, `poisonDart`), no morale (`runAway` 0, an unseen shooter does not make it run, `Raiders.run`); its turn (`Raiders.plan`): the
  gun off or empty = its own melee (`gunWorks`, `armWorks`), legs off or fixed = it does not move; the pacifier's arm `attackType`
  Electrical through the player's Isolation and `shockPlayer` (`Raiders.bite`); on the field `Loot.Body.stopped` (no captive); what it
  leaves (0.140.0, `Machines`): `Loot.strip` (Salvage of its `salvage_tier` by its mass, twice whole, its gun and rounds) or `Loot.keep`
  (a stopped one whole: a `Population.Person.machine`, woken on `CaptiveMenus.machine` by power, Engineering and Computer Science into a
  group as a Basic Robot, or stripped there). Its lairs:
  kind `robot:<statblock>@<place>` (`WorldMap` lairs' `type`, `Arena.foe`), fixed like a boss (`Tick.load` adds a fixed lair a save lacks).
- **A medicine used** (04i round 1): every dose an item (`thing:Medicine|tier|rarity|name` or a chem); `Menus.treatDisease` asks
  `Meds.forAct` for the action's items (an oxygen cylinder for 10 hours, diazepam, honey, the antitoxin or the crude antiserum, the
  rabies series, an anaesthetic for the knife: chloroform can stop the heart) and runs an antibiotic course from the doses carried
  (`Meds.ABX`: family, strength, the pre-war stores' age; fewer than the course = `Diseases.Case.abxDays`, a short course);
  `Menus.firstAid`'s dressing takes `Meds.dressing`; `Meds.useSelf` (the Pip-Boy, a right click): vitamin C (`Character.vitaminAt`,
  read by `Meals`' scurvy day), a blood bag, antivenom, rehydration salts, iodide, the vaccines. A stack weighs its vessel and a
  hundredth of a kilo a further dose (`Meds.stackKg` in `Items.weight`). Chems: methadone's `Data.Chem.relieves`, ibuprofen's and
  aspirin's `bleeding` (in `Hud.bleedRound`), alcohol's `cold_gain` (in `Character.hourly`).
- **The chems round 2-3** (04i §6, 04j §7, 0.107.0): the injectors `Meds.inject` (the Stimpak stops every bleeding, the Super Stimpak
  and the Hypo HOLD HP: `Character.hold`, `healReal`, `releaseHeld` when the "held_hp" effect's hour ends in `Hud.hour`, HP back to
  min(now, `heldReal`)); `Meds.traumaPack` (Medicine 40), `atropine` (Medicine 50), `transfuse` (fresh whole blood), the Blood Pack
  and Virex (`useSelf`), Lysin (`ABX`), `keepStronger` (one slot, the stronger kept). The chems' survival keys read by
  `Character.hourly`: `water_need`, `food_need`, `sleep_need` (Mentats), `heat_per_hour` (at work), `cold_gain`/`heat_gain`,
  `rest_double` (Nightcap, also `Hud.heal`); `sleep_stages` read as the strongest (`maxOther`) by `stages` through `Rules.better`
  (`tolerant`: none in its own dependence, in `dose`); `Character.breathingStage` (an "opioid" with a second "depressant": unconscious,
  `breathRound` takes Oxygen, `breathHelpUntil` = a medic's breath, `Menus.BREATH_HELP_HOURS`); `dose` adds the slow onset in the
  cold or dry (`slowStage`, an "onset:" effect) and runs `applyNow` (the "now_*" keys: food, poison, the O-Shot's `oxygenExtra`,
  naloxone ending the opioids, an addict into withdrawal); Fixer's `withdrawal_off` (`fixerOn` in `other` and `attr`), Hydra's
  `mend_limb` (in `Hud.hour`), propranolol's `reboundHour`, Psycho's `no_knockdown` (in `Battle.hitPlayer`), Virex's
  `viral_immunity` (in `Diseases.hour`). Tests: `ChemsRoundTwoTest`.
- **0.108.0** (Marek 11-27 on 0.107.0's gaps): the splint (`Character.splints`, `splint`, `splintHour` in `Hud.hour`: a splinted broken
  leg knits in `SPLINT_HOURS`, an unsplinted one never by itself; `trimSplints` when a leg mends another way; `Meds.splint` at
  Medicine 20, the Trauma pack splints one leg; `Menus.splintWith`); Cateye's `light_sensitive` (`Character.lightHurts`: `inSun` or
  `flashUntil`, read in `attr`; `Battle.flash` at both blasts); nicotine's `cold_hands` (`smokerCold` in `stageHour`: the frostbite
  from a Critical cold); FALLING ASLEEP (0.110.0, `04j` §7g: `Character.keptAwake` says what keeps him awake in a rest, `lyingAwakeHour` makes that hour gain no Sleep while still counting as rest, `freezingHour` drops a Critical/Deadly cold body asleep on a failed Endurance check; `sleep_aid` (valerian, hops) takes the lighter causes off, a `depressant` all of them); THE FIGHT'S END (0.110.0: `Battle.Target.outOfIt` adds the knocked out and the netted to the dead, dying and asleep, so the fight ends and the living count as SURRENDERED: `Loot.Body.surrendered`, taken alive or finished on the field); THE BELT (`Battle.BELT_FIRST`-`BELT_LAST`: 0.109.0: what the player put on hotbar keys 3-6 BEFORE the fight is the belt
  (`beltKind`: Stimpaks and grenades counted, a chem, injector or self medicine kept as itself), the counted kinds he did not place take
  `BELT_HOME` or the first free slot; a free slot takes a real item dragged from the pack; `useBelt` (`beltUsable`) for `BELT_AP`,
  `settleGear` takes the "item:" uses). Tests: `BeltSplintTest`.

## The data
`src/main/resources/data/*.json` are GENERATED, never edited by hand, by the tools in the LollyWood-Lore repository (`_tools/`):
`fallout_catalogue.py` (item types, recipes, research, buildings, cards, designs, hauls), `fallout_part3_json.py` (species,
implants, chems, mutations), `fallout_diseases_json.py` (diseases, from `fallout_disease_sim.py`), `fallout_armour_json.py`,
`fallout_perks_json.py`, `fallout_traits_json.py`, `fallout_workbook_to_json.py` (the old workbook's tables). `fallout_weapons_real.py` writes `weapons.json`
(the numbers of `05d`: the realism check, every type Tier I-IV, the models). Which tool writes a
file: its docstring, or `grep -l "<name>.json" _tools/fallout_*`. The world map's `worldmap.json` (the danger simulation's export)
holds hidden places: it lives only in the server's folder, never in the jar or this repository; the tests use the made-up
`src/test/resources/worldmap-test*.json`. The same for the hidden quests' `quests.json` (the GM's, written outside this repository):
the tests use the made-up `quests-test.json`; the state of what was found is `quest-state.json`.

## Tests and build
`./gradlew build` (JDK 21): about 420 tests in three JVMs, ~40 s. One test class per rule area (`DiseasesTest`, `ConditionsTest`,
`MealsTest`, `ProductionTest`, `BattleTest`, ...); MockBukkit for the menus. Coverage only when asked: `./gradlew test
jacocoTestReport`. While working, run only the touched classes: `./gradlew test --tests '*MealsTest'`.

## The classes
The descriptions are kept by hand; `python -I -X utf8 tools/arch_index.py` refreshes the line counts and adds a new class with its
javadoc's first sentence marked NEW (then describe it here).

<!-- CLASSES -->
| class | lines | what it is |
|---|---|---|
| `Accessories` | 284 | the weapons' accessories (05d §5): their effects, what fits what, `/sheet fit`, kept on the weapon's item |
| `Anomalies` | 907 | the anomalies, their artifacts and effects, the Black Rain storm; 12-05 (2): a map's own fields from the private `underground.json` (`loadFields`: made once, remembered in `fields-state.json`, never moved by the rain) and their glow (`glow`, `wallFaces`: more in a surge) |
| `Appraisal` | 176 | 0.261.0 (trade): traders who pass a ware off as a better one (by reputation, business, a town or a hub), the player's look by the item's skill or Economy, the real item in the better one's look |
| `Arena` | 1304 | the battle maps of world-map encounters (terrain, size, placing the sides); the statblocks (HP from mass, robots; one row: `parseFoe`; a swarm's radius) and `target`; TODO 77: a pack's `variants` (the templated dogs, one of each in turn, as a mixed robots' lair); the two-headed deer `watchful` (a hunt or ambush with it starts with their turn); TODO 77: `fightHere` and `here` (a fight where the party stands, underground: no survey, nobody taken back; `fight` and it share `run`); `09j` I3: a big faction's kinds (`faction`: their figures drawn from the map's kit in `mix`/`kitFor`, Russia's operator flies FPV, bomber and recon, the Union's patrols and garrisons `peaceable`) |
| `Barter` | 1432 | the barter screen (TODO 112) and the trade part (TODO 113): the deal's difference, the towns' markets priced unit by unit, each kind's market by the town's people (`size`, `PER_HEAD`), a market eaten and restocked by its people's need, the towns stocking up until the next merchant they expect (`horizon`, `room`, `settle`, `devWith`, 35th-36th), the land a market draws on ranked among the towns (`catchment`, `rankOf`), the land's plenty with its sources (`landAt`: salt by its works, salt's row its own kind `kindOf`, the communities' `SOURCES`, the food-poor hot ground `clean`), the 9 mm currency and every cartridge at its Ammo ratio, market research by tiers, the seasons, the producers, the towns' events and news, the haggle, the trader-gamblers' games |
| `Base` | 670 | the base's store of generic items (type, tier, rarity, condition), unlocks (research's designs, the one-name rule), the LOCKS (12-07 (3): a name, design, set or row closed again), the gene pool |
| `Bats` | 242 | TODO 77, the bats underground (RULED 12-02): the roosts of `underground.json` (written by the Lore tool `_tools/mc_underground.py`; never in this repo); a roost walked into by day from spring to autumn wakes the colony where they stand (`Arena.fightHere`), out at night, hibernating in winter, once a day (`state`, `near`, `decide`, `second`); 12-04: guano scraped (`collectGuano`, Bat guano, Chemicals I), the sleeping bats picked in winter (`gatherBats`, Raw meat), each roost's colony and guano saved (`bats-state.json`), the fallen gone from it (`fallen`) |
| `Battle` | 4585 | the turn-based battle: state, the player's actions and AP, hits on players, a medic's doses on another (by hand, by dart), the battle's end; a swarm nothing hits, driven off by smoke or a flame (`driveOff`), the smoke pot on the belt; TODO 77: `unaimable` (a swarm's cloud, a ghost dog unseen) |
| `Bees` | 219 | RULED 12-03 (2), `OPEN.md` 61: the giant bees at the base: at a wild colony met on the world map, tame drones (Biology by their strength, trivial), steal a young queen (Sneak, a check; failed, the hive's fight), or enter the hive (the whole colony on the battle map; won, the queen tamed by Biology); a young queen bought from the traders; a queen and drones found a Giant bee colony (Livestock IV R2) in the base, the apiary's Take honey or Take honey for mead (`recipes.json`): its season by the colony's budget (RULED 12-03 (3): the bees eat 82 % of the flow first, `Production.surplus`) |
| `BmModels` | 41 | the only class touching BetterModel's API (creature models) |
| `CaptiveMenus` | 201 | the captives' pages (Actions → Captives): the watch, each captive (talk him round, a slave, his blood, ransom, free, organs), guards set and relieved; the stopped machines (wake, strip) |
| `Captives` | 176 | captives (TODO 14): taken alive into the base's people, the guards' watch (1 + Survival / 25 each), the weekly escapes, joining by Rhetorics, a slave's share of his skill, blood a week |
| `Caravans` | 1383 | TODO 113, the trade routes (the hot patches on a leg gone round at the cost of time, `hot`, 77th): a power's pass for a route (`pass`, 33rd), a route's towns and orders, its caravan of a group's people, hired hands, a power's escort or a leader's people on the road (the crews' danger and fight), the keep bought on the way, clean food for the living and hot for ghouls (`keepDay`, `need`, 35th-37th), a river's legs by barge (`RIVERS`, 35th), a route set out from a warehouse (`base`, 37th), trading on each town's market (an order's sum rounded once), stalls, the patrols' tolls, customs, raiders who weigh the caravan, the towns' tax and the leader's deal with its prepared prices, scouting, the ledger |
| `Warehouses` | 412 | the 36th-37th's warehouses: rented on the leader's deal or the land bought where a power's law holds, the rent, store and take orders, restocking clean food, a route's base, the shop selling at +50; 91's own rafts and barges built there on history's numbers, boarded going downstream, a raft's timber sold where it lands, a barge towed up by the animals or left or broken up |
| `Casino` | 183 | 0.259.0: the casinos in the hubs: the wheel, blackjack, craps, the slot machines for 9 mm rounds; the weekly door |
| `Character` | 3314 | one character's sheet and body: attributes, skills, survival bars, effects, armour, chems, mutations, grafts |
| `Combat` | 562 | to-hit, the d100, critical hits and their effects, damage after DT and DR (pure) |
| `Conditions` | 256 | the conditions with their own clocks: scurvy, trench foot, scabies, latent tuberculosis |
| `Creatures` | 171 | the game's creatures in the world (spawning, their sounds and motion); our own models (`tools/models/*.py` → `models/*.bbmodel`): the Radmie, the Trhač, the eagle-owl |
| `Crews` | 442 | TODO 95: the crews sent out from the base to forage and scavenge at a place for days (the GM's Pass time walks, works and endangers them: a fight by both sides' strength, `harm`, `casualties`; the haul into the store); `crews.json` |
| `Data` | 991 | the rule tables loaded from `data/*.json` (species, effects, items, chems, genes, weapons ...) |
| `Diseases` | 622 | the diseases' race, catching, vaccines, the treatments and the tending check |
| `Dream` | 234 | TODO 77, the dream frog (RULED 12-04 (1)): its fumes (a statblock's `fumes` round a live one in a fight, a carried `live:Dream frog`) unless shielded; the Dream (the echo's fear, nausea, its sounds, left and right swapped: `mirror`, `onMove`); catching one on the world map (Survival in the fumes, one a meeting); its sweat as Dream (RULED 12-04 (2): `sweat` on game time, a dose a frog a week, the Actions menu's page; `swallow` for a dose taken; `dart`: a Dream dart makes a figure flee) |
| `Drones` | 71 | the drones' pure parts (TODO 28, `05d-MACHINES` §2): the statblock's drone part, the hover height, the straight flight; their turn is `Raiders`; a creature's statblock with a flying drone part flies the same way (TODO 77, the giant hornet) |
| `Emp` | 201 | EMP (TODO 27, 39, 40): the pulse grenade's EMP through the chest's Isolation, and an Electrical hit's or hazard's current (`surge`): powered sets and implants off from 10, the hardened heart and defibrillator from 125 (the pump stops: `restart`), mending by Engineering (a check); a robot's systems by the part hit (`robotOff`, TODO 28) |
| `FalloutakPlugin` | 493 | the plugin's entry: enable/disable, `/sheet` and the other commands, the events, the server clock |
| `Forage` | 406 | TODO 94: the forage action where the party stands: hunt and fish, gather plants, scavenge (a sector's stock); the checks hour by hour, the hour shared among the finds, the mishaps lowered by Survival; `haul` = one forager's hours, whoever he is; a player's catch may hold a hidden quest's creature (`Quests.onCatch`) |
| `Forms` | 425 | the dialog forms: create a character, spend points, the level-up |
| `Gang` | 332 | 12-04, the cellar gang under Jihlava (`underground.json`'s gates and people, the ruin only; 12-04 (12): *"Dialogs should not be scripted"*): at a gate by the gang's reputation (`second`, `meet`): an enemy attacked at sight, friendly or let in for the day passes, else stopped: a guard shouts the generic line once (`speak`), the page talk (the GM is told: he plays them), turn back or force your way (`fight`: `Arena.fightHere`, a feud); 12-05: a monthly visit on its day, never the first (`met`, `visit`, `gang-state.json`), its quest given by the game; the GM's page (`gmPage`: let in for the day, the feud, their ledger); their figures where a player is near (`draw`, never saved; a held one left to its GM) |
| `Geese` | 105 | TODO 77, the guard geese (RULED 12-04 (1)-(2)): catching one a meeting on the world map (Survival), carried alive (`live:Guard goose`), put into the base's pens (Livestock IV R3 Guard geese, the Actions menu's page); `guard`: a flock of 10 keeps the copper foxes and lock raccoons off (`Production.newDay`); their beak `Raiders.beakDt`, their spring `WorldMap.hostile` |
| `Hauls` | 266 | the prologue's last-minute hauls |
| `Hud` | 517 | each character's game hour and passing time (`pass` cut at the ravens' pecks), healing, the action bar |
| `Icons` | 131 | pictures in hover texts |
| `Items` | 739 | items in the pack: ids (`live:` a creature carried alive), giving and taking, armour as items, item stacks for the menus |
| `Jammer` | 175 | the drone jammer and the operators' link (TODO 28, 91, `05d-MACHINES` §2): on or off from the belt, the links swept (a jammer's reach, an operator down) |
| `Labs` | 219 | the research pages |
| `Loot` | 528 | the field after a fight: bodies, gear, what can be taken; `meatId`: a statblock's own meat row (the two-headed venison, Food I R2) |
| `Machines` | 114 | what a robot leaves (OPEN 22): its Salvage by tier and mass (twice whole), a stopped one kept in the base and woken as a Basic Robot (power, Engineering, Computer Science) |
| `MapView` | 184 | the world map drawn in Minecraft |
| `Maps` | 164 | the map worlds and their commands |
| `Meals` | 340 | eating and drinking: the pack's portions, a food's boost (`BOOSTS`: cooked meat, the venison), the base's day per person, the base's people's factors |
| `MedDarts` | 117 | the medic's doses in a fight (TODO 15): what each dose does by hand or by dart (the injectors, naloxone, the antidote, antivenom, atropine, adrenaline's 3-round hold), where a dart lands and whether it gets through what is worn |
| `Meds` | 372 | the medicines as items (04i): what each disease action, first aid and the Pip-Boy use up; antibiotic courses by dose; a dose's weight; the injectors and held HP, the Trauma pack, atropine, fresh blood (04i §6, 04j §7) |
| `Menus` | 2462 | every menu: actions, the patient's menu, pass time, the GM's buttons |
| `Morale` | 118 | the surrender of sapients (05 §5, 0.125.0): a side's power = its able fighters' firepower against the other side's armour; at the enemies' turn (`Raiders.weigh`) a group under a third of the party's gives up, one weaker and unstruck backs off (`Fight.forced` = the GM's attack) |
| `Narrator` | 165 | the narrator's lines on critical hits and failures |
| `Npcs` | 204 | the GM's NPC tools: a figurant's side (hostile, neutral, the party's), following a player, joining his faction, the fight where they stand |
| `Part3` | 320 | the species and modification commands (templates, genes, implants) |
| `Path` | 71 | how an enemy walks on the battle map |
| `PlayerDrones` | 812 | the players' own drones in a fight (TODO 28): launched from the belt, flown as the drone on its own AP, its attacks by his Pilot, its battery and the cell swap, the hunter's own turn, the spotters' glow, the wheeled one carrying, back into his gear |
| `Poison` | 542 | the poison (04d §1): the venomous bite's roll, the bitten limbs' depots and what holds them, the tourniquets' clock, the hourly roll that only takes away, the antidotes on venom only, excision, `/sheet poison` |
| `Population` | 344 | the base's people and their groups (the workbook's Population and Factions); **TODO 65: a group's unnamed heads** (`Group.heads`, `doing` by activity, `faction`), each a worker `head:<group>:<k>` to the buildings' crews, the crews out and the caravans (`FalloutakPlugin.takenWorkers`, `renameWorker`, `removeHead(s)`: the ids stay 1 … heads), the old rows folded once (`foldHeads`, `version` 1) |
| `Society` | 962 | the society (Lore `06b-SOCIETY`): every group's **mood** and **loyalty** as sums of dated lines (`Line`: live or until an hour), the bar's +12/−8 a day, the bands, the work's pace (`output` × `dues`, 0 in a break: `Production.Workforce.pace`), the base's live thoughts (`State`, `liveMood` from `FalloutakPlugin.societyState`), spreading, a death, the weekly breaks and inspiration (`day`, from `FalloutakPlugin.societyDays` at the pass of time); **stage 3**: the governments, offices, laws, shifts (`Population.government`, `leader`, `offices`, `laws`, `shifts`), `clout` (heads × √level, × 2 armed, + 5 % a seat), `politics` (the day's loyalty and mood lines, the laws' pace), `rations`; the shift in `Production` (`Workforce.hours`, `presence`: three 8-hour heads a slot, `dayWork`: Pencavel's curve); the faction's page `Menus.faction`; **stage 4, the ladder**: `ladder` (the week: a demand, a strike, a plot, the jump at −30, a plot's goal by its strongest group, its countdown at a third of the clout), `ladderDay`, `ultimatums`, the answers (`grant`, `promise`, `keep`, `refuse`, `talkDown`, `concede`, `breakStrike`, `force`, `arrest`, `accept`), `coup` (`FalloutakPlugin.coup`: its dead off the counts; `coupOrBattle`: a battle the GM plays while players can be there, 168th); **stage 4b, schemes** (`Scheme`, `Population.schemes`): `success`, `discovery`, `willing`, `start`, the week's `roll` (`FalloutakPlugin.schemesWeek`), `succeed` (incite, sway, `Group.toward`, back a plot: `Plot.backing`, uncover), `arrestSchemer`, `successor`, `leaderDied`; the world's parts in `FalloutakPlugin` (`murder` (a PC's an `alertGm`), `sabotage` (condition 0), `steal`, `stealTech`: a find); `autoSuccessor` (every government; ours a suggestion, 170th); a backer's `level`, `Menus.schemeKind` … `schemeForm`; a leader offline read from `Store.byName` (`FalloutakPlugin.characterNamed`); the crews out paced (`Crews.pace`, `Crew.effort`); the 171st: `coup` (a staged coup: `stageCoup` raises its group's plot at once, the plugin's `coupOrBattle`) and `own` (a scheme of one's own: its `goal` in words, its difficulty `DIFFICULTIES` as the defence, its `severity`/`loss` minor −10, serious −30, grave −60; the GM's alert), `FOREIGN_DEFENCE` 55 |
| `Disguise` | 104 | the 170th-171st: passing as another faction in ITS PIECES, nothing set up: a piece is a faction's by its mark (`Character.Worn.mark`, the kind's trim `WorldMap.Look.mark`, kept in the item by `Items.MARK` and put on every piece a figure wears by `Arena.dress`, so a search's too) or as one of its own sets (`Look.own`); `faction` (the chest piece's), `outfit` (its share of the 4 slots), `spycraft` (`Rules.SPYCRAFT` + Spoke's *Lieutenant's Coat* and *Passes for a Priest*, the part in `Character.disguiseRole`), THE CHECK `score` (spycraft + 50 × outfit) against a watcher's `need` (20 × Perception, + 60 known, + 20 species, + 50 suspicious), `holds` (sure at the need, a roll below: `Rules.criticalChance`), suspicion a week (`seenThrough`); `Travel.disguised` (a party in their pieces on the road: `Met.asOwn`, no toll in `Talks.talkMenu`), `Menus.disguise`; a disguised schemer is the agent placed inside |
| `Diplomacy` | 956 | the society's stage 5 (Lore `06c-DIPLOMACY`; the 170th, the 177th): one REPUTATION for every pair (the world's in `Reputation.pairs`, `raw`/`view`/`relate`), the treaties' `TERMS` (no cap; a trade pact's `tolls` share), `propose` by the `acceptance` sum, `breakTreaty`, `refuseCall`, `truce`; `hearers` (two days' march, partners, `agentsIn`, a `radio` relay); danger (`deed`, `attack`, `taken`, `murder`) through the `eyes`, `seen`, `afraid`, `bold`; the `Coalition` (`enemyOf`: its members hold the target an enemy, no fear bonus, all join; leaves on liking or `eliminated`, ends at one); `subjects`, `loyalty`, `payments` (a subject of ours pays weekly as protection: the plugin's `subjectsWeek`); `defection` ending in DEFECT (with `room`), PLOT (`backPlot`) or LOBBY (`lobby`); `month`; strength = fighters (the bases' `Src.key`) × 2 × √level or the GM's; the private start `diplomacy-start.json` (`seed`, once); **stage 6** (`06d` §4): each world faction's `FactionSystem` (government, offices, laws, its people's jobs from `tables/jobs.md`), its `groups` (a `WorldGroup` a job: heads by share, the fighters the map's live count, the level of the hours worked since day D, `workedXp`), `heads` from its fighters' share, `strength` by the clout formula, `level` its fighters'; a trade pact's `tax` (`charge`); `diplomacy.json`; `seedLoyal` (06d's starting states from the start file's "loyal" rows), `held` groups (no plot, no clout or strength), a `sanctuary` law (an attack: +25 danger in every eye) |
| `DiplomacyMenus` | 268 | the players' Diplomacy page (the faction's page: the numbers, the danger, the offers, a proposal with its sum, end, break, a call refused; the leader or the GM acts) and the GM's world (each faction's numbers, deeds, proposals, a truce, a breach, a subject, its level, strength, seat and kin; the month run by hand) |
| `Venereal` | 564 | the 186th's venereal diseases (Lore `04b` §7): the germs' chances and lengths, a day of the brothel and the groups (`day`: visits, the course, the doctor, the weekly check), who it comes from (the 187th: `town` and `evening`, a stop's own ill; `join`, newcomers; `venereal.json`), the resistance on each contact (`takes`), a character's check at the infirmary (`checkUp`: IV removes), the house's rules (`Building.condoms`, `checks`), the laws "brothel" and "disease" (`Society.LAWS`), the ill's mood and work (`work`), a character's evening (`visit`); HIV (the 188th: `hiv` a group's day, `deaths` its dead, `blood` a transfusion; a character's in `Diseases.hold`, `defence`, `hidden`); a worker's cases move with him (`moves`); the counts {unknowing, felt, off duty, immune} on `Group.ill` and `Building.ill` |
| `ShelterYear` | 519 | TODO 120, the prologue's year of events (Lore `12-PROLOGUE` §5): the deck `data/events.json`, `day` (one chance in 30, the grace, `weight` by condition and prevention, the feast days), `start`, the check a player meets (`meet`) or the crew the day after, the worse end by its rounds, the ops (`apply`), the heads off work, a dark room (`light`) and a repair that holds (`wear`) read by `Production`; its state in `shelter-year.json`; tests through its `World` |
| `Shifts` | 221 | TODO 73's rest and the day (Lore `06f-THE-DAY`): the 182nd's day model: `Services` (a kitchen, the laundries' share, running water, the nurseries' share, the way, the mood `Room`s with their tiers and shares, the pubs pouring), `children` (the GM's count or 15.5 % × kids), `upkeep` (the time-use survey's chores less the services), `free`, `night` and `leisure` (only they give way: 12 minutes of sleep an hour short of 8 + 3.5, the leisure down to 0.5 h), `recreationLine` (the leisure's mood by the building's worth); the 183rd's `LEANINGS` (faith, social, kids, gambling, drink, drugs, the 185th's brothel on `Population.Group.leanings`): the leisure `want`, the children's care, `room`/`recreation` (each mood room's worth and value for a group at its tier, for the share it serves, variety +2 a share; Lore `07e` §1h), the group's `sleepDebt` and its stages (`day`: a mood line, from Critical its work × 0.75 / 0.5 in `Society.pace`), the food beyond the 8-hour day (`points`, `portions`, `rate`: light work 1.2 an hour, hard labour 2.8: fields, pens, the mill, the well, the kiln, a site) that `Production.shiftFood` adds to the base's meals |
| `Abroad` | 328 | the society's stage 6b (Lore `06d` §4; the 170th): the world's factions inside, on their `Diplomacy.groups`: each group's `loyalty` and `standing` as lines (`State.wloyal`, `wtoward`), a `WorldPlot` at −30 and its `coup` at a third of the clout (as ours; `backed` since our key is ""), our schemes abroad (`handles`, `targets`, `succeed`: murder its leader (`leaderDies`, also the GM's button) with the turmoil and a strongman's realm turning, incite, sway, back, stage a coup), 221's `politics` (each month the world's government and laws on its groups' loyalty by `Society.governmentLine` and `lawsFavour`, `interests`: a theocracy's or one faith's groups hold the faith too), a leader gone (`leaderGone`, the 180th: a strongman's or a prince's, any coup won, ours too: the passing lines his rule left and the danger seen in the faction keep `SOFTEN` 75 %), a group leaning to us (`Lean`, `need`, `winOver`: Rhetorics against 50 + its loyalty ÷ 5, it joins as a group of ours with its work's XP), `classDeed` (a job's groups that hear, a line at half; ours by `JOB_INTEREST`); the month from `Diplomacy.month` |
| `Possess` | 144 | 12-04 (12), the GM in an NPC's body: he takes over the figure he looks at (`take`, `lookedAt`), the others do not see him; it stands and looks where he does, crouches and swings with him (`tick`, `onSwing`); his chat is its (`onChat`); he leaves it and is back where he stood (`leave`) |
| `PowerLines` | 56 | TODO 77, the pests round the base, once it stands above ground (`Production.aboveGround`, the GM's switch): the animals of a kind denned within 3 km cut the day's power by the statblock's `chews` (the copper fox, at most half: `Production.chewed`) and take the store's food by its `steals` (the lock raccoon, the cheapest first: `Production.steal`); clearing the area drives them off |
| `Prologue` | 127 | TODO 105, the prologue's start (`12-PROLOGUE` §2): the GM's switch (the shelter's rooms and days, the rubble in the way in; scurvy only then), the players' shelter page |
| `ShelterAi` | 486 | TODO 119 (`12-PROLOGUE` §4): the shelter's AI: four `FLOORS` (register, stores, commander, door) at Computer Science 25-100, the word guess (`enter`, `guess`, `TABLE`: a careful guesser wins as often as skill ÷ need), the locks (`refuses` a job's material, `shut` the chests), the year running out and the weekly warning (`day`), the door the players open (`bars`, `agree`); its state `shelter-ai.json` |
| `Production` | 3437 | the space (the 188th, Lore `07d` §6: `Space`, `Kind.floor`, `taken` with the running builds' booked floor, `spaceRefusal`, `house` a building nobody picked a room for, `shelterSpaces` from `buildings.json` "spaces", `ground`, `upgradeSpaces` older saves, `dug`, `caveIn`); buildings, jobs, recipes (an output's rarity: `landing`), power and water (`chewed`: `PowerLines`), the base's day (food, water, soap), the animals' care and the gene pens' week (`careWeek`, `geneWeek`); the mood run (`moodRooms`, `pour` the pubs' Chems I, `nurseryShare`, `villaShare`) |
| `Quests` | 830 | TODO 94 and 12-04 (12): the quests' engine (their data only in the server's private `quests.json`): a creature found in a player's catch, kept or let go, its care day by day (`catchUp`); ERRANDS given by the GM to a player (`take`; an event's own first line, `starts`), in his party's JOURNAL (`errandPage`: what has happened, `log`; what you can do now); the ways: a check, taming, care, a delivery in person counted part by part (`give`, `withGiver`, `delivered`), a fight with its foe won (`onFight`, from `Arena`), a place reached (`second`), the rest the GM's call (`resolves`); 12-05: XP on every stage and the quest's end (`awardParty`; 12-05 (2) by how hard and how complex: `xpOf`, a level and a size, `Rules.questXp`), a generic skill check at any time (`genericCheck`, `checkForm`, the player's `tryForm`); the GM's stage done, a stage back, his lines (`note`); done, its reputation (`reward`) |
| `Raiders` | 1991 | the enemies' turn: choosing, moving, shooting, melee and bites; a robot's (its melee when the gun is off, the electric arm); a flying creature's (`flyer`: to a block off him at his chest, then its strikes from above); the hornet swarm's (`swarm`, `stings`: onto him, everyone inside stung); the bats' (`smokeDrives` no: echo; `gone` after its `leaves` rounds; `rabiesPct`, one roll for a round's bites); TODO 77: the howler's howl (a flashbang: the ears, AP lost unless covered), a Fire breath, the ghost dog shown as it bites; the eagle-owl's stoop at the head (`stoop`: a bare head blinded, headgear knocked down) and its snatch from the pack (`snatch`, recorded in the gear's `used`; back at the fight's end by `Battle.giveBack`); a breaking flyer flies off (`flyOff`) |
| `Ravens` | 407 | TODO 77, the raven flocks (RULED 12-02, 12-04 (9)): a flock circles over one lying dying, in clinical death or dead out under the open sky by day (from 15 game minutes; `second` reads the sky and who is near each second), pecks only the lone and defenceless, never the undead (`nextPeck`, `peck`: 1 HP every 10 game minutes from the 30th, never at night); `places`: over every fight from its 2nd round or anyone down, then its field while `Loot.bodies` lie there, over the gravity and time anomalies, the GM's places (`gmToggle`); all only where they nest (`here`: not within 2 km of nests the party took down, `Travel.takeDownNests`); `draw` every 2 ticks: within 48 blocks the flock's birds (`bird`: a bat, no AI, wearing the `raven` model; `move` at most 1.2 blocks a frame; two `ground` beside the one they peck), beyond it forced dust specks to 160 blocks; `clear` at the plugin's stop |
| `Reputation` | 248 | TODO 53 (`06` §6): one number a faction toward the players (`values`), the bands as ruled (`band`), each deed a ledger line with its reason (`change`, `ledger`); every faction: the world map's people and the communities with no kind (`factions`); an enemy shot on sight (`feud`, `syncFeud`: `Travel.feuds`), hostile no barter, the prices by band (`Talks`); the GM's pages (`gmPage`, `factionPage`, `deedForm`); `of` = the deeds (`raw`) less the danger the faction sees in us (`06c` §3), an enemy's in a coalition against us; the world's pairs (`pairs`, `pair`, `changePair`; the 177th); `reputation.json` |
| `Research` | 670 | research: inspiration, experiments, prototypes, the cards; the DESIGN CARDS (OPEN 78: their designs, a test piece's way) |
| `Roster` | 531 | `/npc`, `/pop`, `/group`: statblocks, the groups' XP and levels, lessons, work |
| `Rules` | 1095 | the sheet's formulas: attributes, skills, checks (a comparison, never a roll; a critical action rolls only below its need: `criticalChance`, surgery, the revival), survival stages |
| `Saves` | 134 | saved games (the whole state copied and restored) |
| `Senses` | 105 | seeing and hearing in a fight (TODO 26): Fallout 2's ranges (Perception x 5 in front, x 2 heard), the sneak check without a roll against how deep inside the range he is, the ranges shrunk by JA2's facing and light and the army's seen area |
| `Sfx` | 149 | every action's sound |
| `SheetView` | 482 | the character sheet as a text screen, its pages |
| `Spoil` | 116 | food spoiling by tier, rarity and place |
| `Storage` | 336 | the base's store as Minecraft chests |
| `Store` | 127 | character files and THE SAVING HELPER for every saved file |
| `Talks` | 509 | an encounter's talk: tolls, threats, allies; the creatures that talk (TODO 77): the wolf alpha's parley (`dens`), a lucid Jóžin's bargain (`find`); a kind of the dens met in peace as people (the Mývalové: their trade) talks as people (`talks`) |
| `Taming` | 371 | the wild animals tamed (RULED 12-08 (7)-(8)): caught alive at a meeting (Survival, or Throwing with a lasso, net or bolas) or taken on the field, bound at the base (`Production.bound`), tamed by Biology by its strength into its Livestock row (`INTO`); tamed in a fight (`Battle.tameInFight`); the war beasts trained and led into fights (`Battle.deployBeasts`); the guard of the geese, dogs and wolves |
| `Tick` | 529 | the weekly world tick (bases, lairs, the raiders' strength); TODO 140 (77th, 78th): no lair founded within its home range of what a power's own patrols watch (`TickData.watchedAt`); `09j` I1: a region community's living, its patrol and the coarse patrols on its own course (`course`, `people`, `scaleCoarse`); `09j` H: two food economies, the district's box and the region round it (a base's `eco`, set where it stood at the start, a split camp's its parent's): each its own need (the raiders' food over their fighters at the start, `needOf`) and its own run of record (`raiders0`, `raiders0Region`, what clearing took off each); a save keeps the map's fixed lairs and takes a newer map's new kinds; the kinds the living hunt and each creature's ground fit from the export (TODO 77: the food animals, the deer never on hot ground); `09j`: the places' claims once a week (`others`), a save keeps its box and one made on another (`LEGACY_BOX`) is moved onto a bigger map, the map's own bases and lairs outside it added; `09j` G: the coarse layer's raiders follow the record (`scaleCoarse`), no new lair outside the full detail (`TickData.detail`; the export takes the camps' and bands' ground there) |
| `Travel` | 1304 | world-map travel: steps by terrain, the hot patches walked through or gone round with a Geiger counter (`geiger`, `hereRads`, 77th), the encounter roll, weather and season, the scene (`meet`, shared with the forage); `stay`: the roll while the party stands (TODO 94); the land foraged renewing (`foraged`, `renew`), the scavenged for good (`searched`); clearing the area (`clearArea`, a won fight empties the lairs: `afterFight`, `beaten`) and the safe areas (`safe`, `safeAt`, held ground too); `09j`: the journey keeps its map's box, one saved on another (an older one: the district's) moved onto the map in `load`; `09j` I2: the walk ends at the coast (the sea not walked, no boats yet) |
| `Tribute` | 320 | the 34th's tribute and threat: the strength ratio with the Rhetorics bluff (×1.5 at 100, ×3.5 at 300), tribute on the road by its tiers (a toll, a quarter, all), its reputation cost (none for a toll on held ground), a threat in trade as Economy for the meeting, a town's protection for an adjustable tax (its Food each week, its reputation, a raid's answer window), `tribute.json` |
| `Txt` | 276 | text in columns inside a dialog (pixel widths), the sheet's number format `Txt.f` |
| `Ui` | 181 | pages as plain data (lines, inputs, buttons), shown as Paper dialogs or clicked in tests |
| `Units` | 174 | A9, the parts' minimum (115th: *"The parts minimum - 6."*): the split rows' finer units (`itemtypes.json` "split", the Lore's `_tools/fallout_units.py`), `k`; the saved state moved into them ONCE by the marker `units.json` (`FalloutakPlugin.migrateUnits`: `Base`, `Production`, `Caravans` and the warehouses, `Crews`); a carried thing by its tag `fo_units` (`convert` on joining and on a loaded game, `unitsOf` into the Mess Chest) |
| `Upgrades` | 77 | the armour upgrades (05b §3, 0.126.0): accessories' designs in a piece's two slots (the shell, the inside), kept on its item, fitted by `/sheet fit` with the piece in hand (`Accessories.armour`); their DT, DR, weight and rads read by `Character.pieceDt`/`pieceDr`/`wornKg`/`outfit`/`armourRes` |
| `Works` | 714 | the production pages (the base's space `spaces`, where to build or dig `spacePick`; the GM's: the harvest, the fields' ground, the base above ground) |
| `WorldMap` | 593 | TODO 140: no coarse creature or raider on watched ground (`density`, `peaceful`); the area's danger map (`worldmap.json`): sectors, hazards, the radiation places (`spotRads`: hot 2 x 2 patches by the ground's class and the seed, fading 15-40 years, 77th), bases, lairs, the places and the people each town's market serves; the water, villages, ruins and the tick's habitats round a sector (`around`, `hab`, TODO 94); `09j` G: the coarse layer outside the full detail (a density per kind on cells, `coarse`, its raiders and bands by `coarseRaiders`) and the traders kept to the district's roads (`traderBox`); `09j` I1: the coarse patrols' density at 15 years (`coarse15`, `coarseCourse`); I2: the sea a terrain (`TERRAIN`); I3: each faction kind's figures (`KITS`, the map's "kit") |
| `Wounds` | 195 | the wound care (04c §2): a wound open for its first hour, irrigation, the antiseptic by its strength, the stitches, then its infection roll; `/sheet wound` |
| `Zones` | 305 | gas and anomaly zones in the world; a gas cloud near a point (`gasNear`: smoke round a swarm); a map's own anomaly (`place`, `anomalyAt`) |
| **75 classes** | **39640** | |
<!-- /CLASSES -->
