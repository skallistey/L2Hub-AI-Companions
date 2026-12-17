# High Five integration

Status: **Alpha 0.3.0 build and live-test preparation.**

Target: public L2Hub High Five profile, `ct26_highfive`.

## Included in Alpha 0.3.0

1. Support danger detection uses `PhantomHunterOutfit.victimOf(monster)`, avoiding a stale `monster.getTarget()`.
2. Dreadnought is recognized by its actual class ID and uses High Five `Provoke (286)` for party threat control. It maintains Battle Roar/Fell Swoop/War Frenzy, prioritizes learned polearm AoE attacks, uses Shock Stomp (452) and Howl (116) against a close group already threatening the party, and reserves Revival/Braveheart for critical HP/CP.
3. Threat selection prioritizes mage/support members, and a Dreadnought approaches an out-of-range threat instead of repeatedly attempting a failed cast.
4. Mage DD companions yield a monster currently attacking them when a party Dreadnought has a usable interception skill. The handoff has a timeout and retry cooldown, so a failed Provoke does not freeze the mage indefinitely.
5. Duelist, Titan, Grand Khavatari and mage DD companions receive learned class self-buffs and safe combat-toggle management. Titan's conditional buffs remain governed by their native HP/CP conditions; learned Demolition Impact, Rush Impact and Armor Crush are prioritized for its two-handed weapon rotation.
6. Grand Khavatari selects one totem at a time, preferring Bison at its low-HP condition.
7. Personal Duelist and Grand Khavatari companions prepare charge skills independently of the hunter-only combat-fix setting.
8. Class combo ordering is enabled for personal DD companions through the existing L2Hub class-combo data.

## Integration points

- `PhantomTactics.guardCompanion(Player, PhantomTemplate, long)` reuses the original threat-control entry point.
- `PhantomTactics.yieldMageForTank(...)` prevents a mage DD from needlessly holding a monster when the party tank can intercept.
- `PhantomCompanionManager.think()` invokes role checks before ordinary target selection.
- `PhantomHunterOutfit.setupCompanionCombat()` configures charge preparation for personal fighters.
- The build uses the exact source revision pinned in `.github/workflows/compile-support-overlay.yml`.

## Role boundaries

- Duelist and Grand Khavatari are DD.
- Titan is DD / durable front-line fighter; it is not treated as a taunt tank unless it actually has a usable hate skill.
- Dreadnought is DD / Tank and uses Provoke for area threat control.
- Mage classes are DD unless their companion template is HEALER or BUFFER.
- Healers and buffers stay on the existing separate `PhantomSupport` controller.

## Safety boundaries

- No LLM or network request is made from the combat tick.
- No autonomous hunter strategy or player data is changed.
- STAY and LEAD are not changed by personal companion threat hooks.
- Skills are used only if learned and available through the normal server skill checks.

## Validation still required

Compilation, public binary API comparison and JVM verification must pass first. Then run the scenarios in [the Alpha 0.3.0 test plan](../../tests/SHADOW_MODE_TEST_PLAN.md) on a separate High Five server copy. Live combat is not yet confirmed.


## Native skill selector integration status

The new situational `HighFiveSkillSelector` is **not yet connected to the native per-cast AutoUse path**. The existing overlay configures the native AutoUse skill queue and uses L2Hub's learned-skill, cooldown, MP and cast checks for its tactical actions, but a setup-time queue decision would become stale before later casts. See [the native skill runtime audit](HIGHFIVE_NATIVE_SKILL_RUNTIME_AUDIT.md) for the verified API boundary and the narrow pre-cast hook required to complete this safely. No live selector integration is claimed yet.
