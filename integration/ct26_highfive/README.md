# High Five overlay integration

Status: **shadow prototype source + minimal patch prepared; not yet compiled or installed**.

Target: public L2Hub High Five profile, ct26_highfive, phantom core.

## Contents

- java/org/l2jmobius/gameserver/managers/phantom/CompanionTacticalOverlay.java
  - read-only snapshot collector for personal TANK companions;
  - scans only visible monsters within 1200 units;
  - resolves the actual attacker victim through the existing PhantomHunterOutfit.victimOf();
  - records at most three party threats per snapshot;
  - logs at most once every 5 seconds per companion;
  - never changes target, AI intention, movement, skills, inventory, or combat state.
- patches/0001-shadow-observer-and-support-danger.patch
  - adds one call after existing tactical guards and before chooseEnemy();
  - fixes support danger detection to use the same actual-victim helper already used elsewhere in L2Hub.

## Apply order

1. Prepare a disposable High Five build workspace using the normal L2Hub build workflow; do not commit changes to the original L2Hub repository.
2. Stage the Java source alongside the phantom core sources in that workspace.
3. Apply the patch to the staged source tree only, after confirming both target files still match the expected context.
4. Ensure the overlay is applied before the Java compilation step, then run the normal High Five build. Do not install an uncompiled JAR on a live server.
5. Run the scenarios in ../../tests/SHADOW_MODE_TEST_PLAN.md.

The original tools/phantoms_glue.py generates L2Hub's own glue patch from a built server tree and rejects untracked changes to module source files. Therefore this add-on patch must be integrated into a disposable staged build workspace before compilation, not treated as a replacement for glue.patch and not committed to the original L2Hub repository. The exact insertion point in the builder pipeline still needs verification against a locally prepared H5 workspace; until then this overlay is source-ready but not a one-click installer.

## Rollback

- Remove CompanionTacticalOverlay.java from the copied source tree.
- Reverse the patch with git apply -R from the L2Hub repository root, after verifying no later edits overlap the same hunks.
- Rebuild the server normally.

## Important

This is intentionally shadow-only. A future active guard-taunt policy is a separate change and must not be enabled until logs and High Five tests confirm target selection, role/mode restrictions, skill availability, cooldown handling, and duplicate-taunt behavior.
