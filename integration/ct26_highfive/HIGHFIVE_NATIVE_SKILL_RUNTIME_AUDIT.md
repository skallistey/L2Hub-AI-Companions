# High Five native skill runtime integration audit

Date: 2026-12-17  
Pinned L2Hub source: `ddadfcafcb86967faf83b7c487e2fc681543f81a`  
Target: `ct26_highfive`

## What the current overlay already does

The pinned source confirms these native runtime paths:

- `PhantomHunterOutfit.setupCombat(Player)` builds the companion's attack queue from `player.getAllSkills()`. The list is filtered to active, non-toggle attack skills and sorted using the server-side `PhantomCompat.skillPower(...)`.
- `PhantomClassCombos.order(...)` applies the existing class combo order. For ordinary combo entries it calls the native `Skill.checkCondition(player, player, false)`; charge-consuming attacks are retained for the native charge-aware AutoUse behavior.
- The resulting skill IDs are written into `player.getAutoUseSettings().getAutoSkills()`. This is configuration of the native AutoUse queue, not a per-cast callback.
- The existing tactical helper `PhantomTactics.usable(Player, int)` reads `Player.getKnownSkill(id)`, rejects disabled skills with `Player.isSkillDisabled(skill)`, and checks the native initial and normal MP consumption before returning the skill.
- Tactical casts are handed to the existing `PhantomCompat.useMagic(...)` path. The overlay does not replace the server's cast implementation.

## Selector integration now implemented for party-threat tactics

A narrow native adapter, `integration/ct26_highfive/native/HighFiveNativeSkillAdapter.java`, now connects `HighFiveSkillSelector` to the existing `PhantomTactics.taunt` path. The adapter reads the live player class, learned skill objects, disabled/reuse state, MP cost, HP, target and distance from L2Hub. It delegates conditions to native `Skill.checkCondition`, uses the server's `PhantomCompat.skillPower` for candidate ranking, and revalidates the exact chosen skill immediately before the existing `PhantomCompat.useMagic` call. The area-hate candidate set includes Provoke (286) and Aura of Hate (18); single-target hate candidates remain Aggression (28) and Provoke (286), with the native condition rejecting incompatible target modes.

The overlay build now compiles and packages the High Five brain classes and their class-skill-tree resource alongside the native companion classes. This makes the selector and its profession tree available at runtime without changing the public APIs of the existing L2Hub classes.

## Remaining native AutoUse boundary

The selector integration above is a real tactical cast path, but it is not a replacement for the native AutoUse attack loop. The internal AutoUse per-cast callback is still not located or patched. Ordinary attack queue behavior remains owned by L2Hub.

## Why a setup-time selector alone is insufficient

`HighFiveSkillSelector` is currently an engine-independent decision layer. Its `DetailedSkillState` deliberately requires live values for learned level, MP cost, range, HP gates, weapon compatibility, target susceptibility, native conditions, effect strength and exclusive groups.

The current overlay's source patch points configure the AutoUse skill queue and run separate tactical actions. They do not provide a verified callback immediately before every native AutoUse cast. Selecting a skill only while `setupCombat` is called would produce a stale decision: target, distance, HP/MP, cooldown, weapon, active effects and charges can all change before the next cast. It would therefore be incorrect to describe a setup-time selector call as live situational skill selection.

Some native checks are confirmed (`getKnownSkill`, `isSkillDisabled`, MP consumption and `Skill.checkCondition`); the complete `DetailedSkillState` contract is not yet mapped to the pinned runtime API. In particular, target resistance/immunity and active effect stacking must not be approximated with placeholder values.

## Safe integration boundary for the next implementation

The next code change should add one narrow pre-cast integration point to the native AutoUse skill-selection/execution path, while leaving the actual cast call, target validation and skill conditions owned by L2Hub. At that point the adapter can:

1. Read the companion's real class ID and actual learned skill object/level.
2. Read current target, weapon, HP/MP, distance, charges and reuse state.
3. Call the native skill condition/target checks rather than reimplementing them.
4. Ask `HighFiveSkillSelector` for the best candidate for the current tactical ability.
5. Revalidate that exact skill ID immediately before handing it back to the existing native cast path.
6. Fall back to the existing AutoUse order whenever the policy has no safe candidate.

The hook must be limited to personal `.buddy` companions. It must not change ordinary players, autonomous hunters, STAY/LEAD behavior, or the separate healer/buffer controller.

## Validation required before enabling it

- Compile the narrow hook against the pinned `libs/GameServer.jar`.
- Compare public binary APIs for every changed native class.
- Run JVM verification.
- Add tests proving stale target/cooldown/resource state rejects the selected ID and that fallback preserves the original queue.
- Run shadow-mode logging and live tests on a separate High Five server copy before production installation.

**Status:** selector integrated into the personal companion party-threat cast path; ordinary native AutoUse attack loop remains unchanged. The exact AutoUse per-cast callback and live server combat validation are still outstanding.
