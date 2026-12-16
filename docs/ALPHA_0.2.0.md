# Alpha 0.2.0 — personal tank protection

**Target:** L2Hub / L2J Mobius High Five (`ct26_highfive`).

## What's new

A personal `.buddy` companion with role `TANK` now uses L2Hub's existing tank threat-redirection routine. When a monster is attacking a party member, the tank can attempt:

- `Aggression` (skill 28) against one monster;
- `Aura of Hate` (skill 18) when the monster is close enough for the area skill.

The code reuses the original skill-known, cooldown, MP and cast checks. It does not introduce a new combat engine or make LLM requests from the combat tick.

The hook is limited to personal companions in `ASSIST`, `FOLLOW`, and `HUNT`. It does not run for `STAY`, `LEAD`, or autonomous hunters.

## Retained from Alpha 0.1.0

Support danger detection uses `PhantomHunterOutfit.victimOf(monster)` so the healer does not rely on a stale monster target.

## Build and installation

The package is built against the exact `libs/GameServer.jar` and dependencies already uploaded to this repository. Only `PhantomSupport`, `PhantomTactics`, and `PhantomCompanionManager` are recompiled and placed into the resulting server JAR. No second L2Hub installation is required.

The installer verifies the base JAR hash, creates a backup, and supports a guarded rollback.

## Validation status

- Java compilation against the uploaded High Five JAR: required CI check.
- Public binary API comparison: required CI check.
- JVM `-Xverify:all`: required CI check.
- Previous Alpha 0.1.0 server startup: confirmed by the user.
- Alpha 0.2.0 tank behavior in live combat: **not yet confirmed**.

Install this version only on a separate test copy until the scenarios in [the test plan](../tests/SHADOW_MODE_TEST_PLAN.md) pass.
