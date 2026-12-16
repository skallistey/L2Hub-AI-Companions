# High Five integration

Status: **Alpha 0.2.0 build in progress.** This release extends the first runtime-tested correction with active protection behavior for personal tank companions.

Target: public L2Hub High Five profile, `ct26_highfive`.

## Included in Alpha 0.2.0

1. Support danger detection uses `PhantomHunterOutfit.victimOf(monster)`, avoiding a stale `monster.getTarget()`.
2. Personal `.buddy` characters with role `TANK` now call the existing L2Hub tank taunt routine from their own companion think cycle.
3. The guard is restricted to personal companions in `ASSIST`, `FOLLOW`, and `HUNT`. It does not run for `STAY`, `LEAD`, or autonomous hunters.
4. It reuses the original `Aggression (28)` / `Aura of Hate (18)` selection, skill availability, MP, cooldown and cast path. It does not create a parallel combat engine.

## Integration points

- `PhantomTactics.guardCompanion(Player, long)` exposes the existing taunt routine within the phantom package.
- `PhantomCompanionManager.think()` invokes it after movement/casting barriers and before normal target selection.
- The High Five build uses the exact source revision pinned in `.github/workflows/compile-support-overlay.yml`.

## Expected in-game behavior

When a monster is attacking the owner or another nearby party member, a personal TANK buddy should attempt to pull that monster's aggro using its learned and available hate skill. If the skill is unavailable, on cooldown, or lacks MP, the normal companion behavior continues without an attempted cast.

## Safety boundaries

- No LLM or network request is made from the combat tick.
- No changes to hunter strategy, AutoPlay, healer/BUFFER logic, target selection, or player data.
- `STAY` and `LEAD` retain their existing behavior.
- Only the existing party and visible-monster threat checks are reused.

## Validation still required

The Java build and bytecode verification must pass first. Then test on a separate High Five server copy:
- tank buddy protects owner;
- tank buddy protects a second party member;
- tank does not taunt for a non-party player;
- STAY and LEAD do not intervene;
- no taunt without a usable skill or with insufficient MP;
- existing healer, mage, archer, and non-tank companions behave as before.

Do not install this alpha over the only production server until these combat scenarios pass.
