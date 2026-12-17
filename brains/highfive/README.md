# High Five profession brains (engine-independent)

This folder contains the first implementation stage requested for the companion project: **the profession brains only**. It is deliberately independent from L2Hub and the game server. No menu, NPC, character creation, database, or server JAR is modified by this module.

## Coverage

36 High Five third professions, class IDs 88–118 plus 131–134 and 136. Each has a role and a tactical style. The policy engine returns ordered intents; it does not cast skills.

## Safety contract

- The future L2Hub adapter supplies facts from live server state: learned skills, cooldown readiness, weapon, range, HP/MP/CP, party threat and active companion mode.
- `HighFiveSkillResolver.populateContext()` connects the profession tree and candidate catalog to each companion's live skill snapshot. A skill ability is exposed only when the exact companion has learned at least one candidate allowed by its profession; readiness is tracked separately, so learned skills on cooldown are not emitted as executable intents. `resolveReadySkillId()` resolves the concrete ID in catalog priority order, and `canExecute()` repeats profession-tree, catalog, learned-skill and readiness checks immediately before the native cast call. The L2Hub adapter must still run the server's final target, weapon, MP, range and `checkCondition` validations.
- STAY is absolute. ASSIST focus is retained except for explicit support/defensive actions.
- Healers and buffers do not enter the damage rotation while support work is pending.
- Only four shield-tank professions have the dedicated TANK role. Dreadnought is a party-control tank; Titan and Doombringer remain damage classes with conditional frontline tools.
- The engine is deterministic, local and has no LLM/network dependency.

## Compile and test

From repository root with JDK 17+:

```sh
mkdir -p build/brains
javac -encoding UTF-8 -d build/brains $(find brains/highfive/src -name '*.java')
java -cp build/brains org.l2jmobius.gameserver.ai.companions.brains.HighFiveProfessionBrainTest
```

The test is a dependency-free suite. It verifies all 36 unique classes and representative healer, tank, mage, archer, spoiler, mode and fallback decisions, including low-HP Titan defence, mutually exclusive Grand Khavatari totems, weakened-target finishers, Dreadnought AoE gating and role-aware target ranking, owner/leash/formation handling, critical-health retreat and low-MP recovery. GitHub Actions compiled the module with Java 17 and all smoke tests passed: [run #1](https://github.com/skallistey/L2Hub-AI-Companions/actions/runs/49983863984).

## Target selection

`HighFiveTargetSelector` is a separate deterministic ranking layer. It filters ineligible candidates and ranks threats to the healer/owner/party for tank and frontline roles, while damage roles favor the owner's explicit mark and then tactical opportunities. Healers and buffers do not independently acquire damage targets. Distance is only a small tie-breaker; it cannot override a real party threat or the owner's mark. Candidate facts are supplied by the future adapter, and ranking never changes the owner's assigned focus.

## Current stage

Implemented policy paths cover shield tanks, Dreadnought's hybrid frontline control, melee DD, polearm/fist fighters, bow/crossbow ranged DD, dagger DD, mage DD, summoners, healers, buffers, songs, dances, dwarf spoiler/sweep and Kamael branches. Contextual gates now include nearby-enemy counts for AoE, target HP for finishers, conservative HP/MP thresholds for toggles, Titan low-health defence, and mutually exclusive Grand Khavatari totem selection. These remain symbolic intents: the future adapter must validate actual skill prerequisites, weapon requirements, transformations, charges, cooldowns and server-side conditions. The engine returns a priority-ordered list so the runtime adapter can choose the first currently executable action.

## Group survival and formation

`HighFiveCombatSituationPlanner` evaluates group-level safety before a profession rotation. It enforces STAY, prevents roaming while the owner is unavailable, applies a configurable leash, avoids pulling a tank/frontliner away from a threatened party, allows safe regrouping for damage roles, and adds critical-HP / exhausted-MP safeguards. The planner only emits intents from a supplied snapshot; movement, disengagement, recovery and threat facts must be validated by the future L2Hub adapter.

## Not yet integrated

This is the brain/policy layer only. A separate later task will connect it to the L2Hub runtime, class template chooser and persistence. Skill IDs and class eligibility have now been checked against the High Five datapack class trees. Before the adapter is written, the remaining work is to verify the exact runtime APIs against the pinned GameServer.jar and translate live learned-skill/cooldown/weapon/target state into these policy inputs.

 
## Party coordination

`HighFivePartyCoordinator` adds a deterministic group layer over individual profession brains. It assigns one primary dedicated tank, lets Dreadnought cover frontline interception only when no dedicated tank is available, reserves emergency support per ally to prevent duplicate heals, distributes DD focus using owner marks and current target pressure, suppresses AoE when the adapter reports allies inside the hit area, and prioritizes safe revive windows after a party member dies. The coordinator returns one assignment per companion and never executes an action.

The coordinator deliberately does not invent live state: target eligibility, threat flags, ally positions inside AoE, health/support needs and revive safety must all be supplied by the future server adapter. Assignments are deterministic and use object ID as a stable tie-breaker. Tests cover tank ownership, Dreadnought fallback, focus distribution, duplicate-heal prevention, AoE safety and death recovery.


## Adaptive tactical memory

`HighFiveTacticalMemory` keeps a bounded rolling window of factual encounter outcomes supplied by the future server adapter. It distinguishes ordinary, elite, raid-boss and player encounters and can isolate observations by opponent class. Repeated skill resistance recommends deprioritizing that skill; repeated interruption recommends changing timing; repeated escapes favor available control or gap-closing options; deaths and party wipes increase defensive caution; resource exhaustion recommends conserving MP; repeated successful control can be reused when valid.

The memory stores at most 128 observations, has no clock, network, database or game-server dependency, and never executes a skill or assumes an alternative is learned. Recommendations are hints only: the adapter must validate skill availability, immunity, cooldown, range and encounter state before acting. Tests cover adaptation thresholds, encounter isolation, interruption timing and the bounded history.


## Whole-encounter situational decisions

`HighFiveEncounterDecisionEngine` evaluates a complete encounter snapshot rather than reacting to one event. It combines reported party HP/MP, living/dead members, healer/tank availability, enemy count and nearby adds, estimated party/enemy strength, boss/elite status, environmental hazards, escape-route availability, expected reinforcements and tactical-memory caution. It returns a deterministic decision with a bounded 0–100 risk score and a human-readable explanation.

The decision order respects STAY and owner availability first. Depending on risk and escape safety it can engage, engage cautiously, wait for recovery/reinforcements, disengage and regroup, protect the party when escape is unsafe, or retreat to a safe point. The evaluator never invents world facts: every measurement must come from the future adapter. Risk thresholds are initial policy defaults and should be tuned using shadow-mode logs before live behavior is enabled.


## Environmental awareness and safe movement

`HighFiveEnvironmentAwareness` evaluates adapter-supplied observations of nearby aggressive mobs and candidate routes. It flags unengaged aggressive mobs inside their reported aggro radius, prioritizes defense when the owner or party is already under attack, and selects the lowest-risk traversable route using hazard level, hostile exposure, route length, party separation and active-combat-zone penalties. It rejects routes whose calculated risk is excessive and waits when no traversable route is supplied.

This layer does not scan the world, infer aggro radii, inspect geodata, calculate paths or move companions. The future adapter must supply fresh nearby-threat facts and route candidates validated against server geodata. The policy only ranks those candidates and returns an intent; actual movement and target acquisition remain outside this module. Tests cover safe route selection, accidental-pull avoidance, active party defense, unsafe routes, STAY, missing owner and mobs outside aggro radius.


## Out-of-combat party movement and formations

`HighFivePartyMovementPlanner` handles travel and regrouping separately from combat. It supports follow-column, LEAD defensive wedge, stationary support ring and compact travel formations; assigns unique candidate slots with tank/frontline/support role preference; returns members beyond leash; and can hold the group for a trailing member when the adapter confirms waiting is safe. STAY is absolute, unavailable owners never cause roaming, and combat or active party threats are handed back to the combat planners.

The adapter must supply candidate slots already validated for traversability and safety. The planner does not calculate coordinates, paths, geodata or movement commands. If no safe unique slot exists, a companion waits rather than taking an unsafe or occupied position. Tests cover role slots, duplicate prevention, unsafe slots, leash return, rear-guard waits, owner loss, STAY and combat handoff.


## High Five skill ID catalog

`HighFiveSkillCatalog` maps the symbolic profession abilities to candidate skill IDs cross-checked against the repository-root `skillname-e_id.txt` export. It covers the ability enum explicitly and distinguishes actual skill candidates from native AI commands and class-specific mappings that still require review.

Important examples: Aggression (28/979), Provoke (286), Aura of Hate (18), Hate Aura (980), Guts (139), Frenzy (176), Zealot (420), Fury Fists (222), Arcane Power (337), Arcane Agility (338), Provoke/party-control skills, heals, songs, dances, Spoil (254), Sweeper (42) and class summons.

The catalog intentionally stores candidate IDs, not a command to cast every listed skill. High Five has multiple skill levels under one skill ID, and some names are shared by NPC/item variants. The future adapter must select only a skill actually learned by that companion from its own class tree, then check readiness, weapon, range, target, MP/HP, mutually exclusive toggles and skill-specific conditions. Native basic attacks and servitor commands are not misrepresented as castable skills. Unverified class-specific actions remain explicitly marked for review rather than receiving guessed IDs.

Source export: `/skillname-e_id.txt` (skill ID, level, name and descriptions). The standalone brain module and game server remain unchanged at runtime; this is a data/mapping layer only.

## Verified profession skill acquisition data

`HighFiveProfessionSkillProfile` and `src/main/resources/highfive-third-class-skills.tsv` contain the skill declarations from the High Five third-class profession trees. The full inherited dataset covers 103 starting, first-, second- and third-class trees and resolves the parent chain for all 36 supported third professions. Each effective profession profile includes inherited class skills and records skill ID, maximum declared skill level, minimum learn level, and whether the datapack permits trainer learning or Forgotten Scroll acquisition.

The source used for this import is the High Five datapack skill tree set at L2NX/Mobius-compatible revision `5927cf5509faff0d9366f12787fd51e0b3863790`, under `chronicles/high-five/datapack/data/stats/players/skillTrees/3rdClass/`. This is an independent reference dataset; it does not require installing or downloading another game server.

**Scope limitation:** the inherited class profiles include starting/first/second/third class skill trees, but do not yet include common skills, fishing/collect/transform skills, clan skills, subclass/hero/noble skills or skills granted by custom server configuration. A missing entry means “not in this profession's inherited class tree”, not automatically “the character can never possess it”. The runtime must always validate the actual learned skill list and readiness before casting.

The resource is copied into the test classpath by GitHub Actions. For a local compile, copy `brains/highfive/src/main/resources/.` into `build/brains/` after compilation and before running the test class.


### Live skill bridge (new)
`HighFiveSkillResolver` is the boundary between symbolic tactics and concrete High Five skill IDs. The adapter supplies a snapshot of the individual companion's learned skills and reuse state through `SkillState`. The resolver intersects three sources: the profession's inherited class tree, the symbolic ability's candidate list, and the companion's actual learned/ready state. Native commands (basic attack and servitor command) are kept separate from cast skills; unresolved review bindings remain disabled.

The runtime builds context with `Context.builder().liveSkills(classId, snapshot)`, resolves the intent's concrete ID with `resolveReadySkillId`, and calls `canExecute(classId, ability, skillId, snapshot)` again immediately before casting. The native L2Hub skill-use path remains authoritative for all additional conditions and actual execution. The resolver does not cast skills itself.


## Situation-aware concrete skill selection

`HighFiveSkillSelector` resolves a brain's symbolic ability (for example `BOW_ATTACK` or `HEAL_SINGLE`) to one concrete catalogued skill ID. It filters the profession's inherited class tree and the companion's actual learned/ready snapshot, then applies adapter-supplied learned level, exact MP cost and reserve, HP thresholds, min/max range, weapon compatibility, target eligibility, immunity/resistance, native skill conditions and effect conflicts.

Candidates are ranked by the adapter's effectiveness score; ties prefer the higher learned level and then the catalog's explicit order. The adapter supplies the score from real skill power/level data, so the policy does not guess which unrelated skill ID is intrinsically stronger. The selected skill is revalidated immediately before casting.

Mutually exclusive policy groups currently include Grand Khavatari totems and tank stances. Persistent buffs are compared by the native effect/stack slot and strength: an equal or stronger active effect is not overwritten, while an actually stronger candidate may refresh it when the server permits. The adapter must map native effect slots and report active effects accurately.

The selector is deliberately server-independent. It does not calculate skill power, weapon rules, target resistance or native conditions itself. The L2Hub adapter must implement `DetailedSkillState` using live server data and the native `checkCondition`/target APIs. If a required fact is unavailable, the adapter should report the candidate as incompatible/not eligible rather than guessing. This stage provides the deterministic decision boundary and tests; it does not yet replace L2Hub's existing cast loop or activate a new cast path.
