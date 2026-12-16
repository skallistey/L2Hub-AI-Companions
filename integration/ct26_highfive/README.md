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

1. Prepare the normal L2Hub High Five source tree using the original L2Hub workflow.
2. Copy the Java source into the matching phantom core Java package.
3. Apply the patch from the L2Hub repository root, after confirming the target files still match the expected context.
4. Compile the normal High Five build. Do not install an uncompiled JAR on a live server.
5. Run the scenarios in tests/SHADOW_MODE_TEST_PLAN.md.

The original tools/phantoms_glue.py generates L2Hub's own glue patch from a built server tree. This add-on patch is a separate overlay input; it must be applied to the source tree before the normal build. This repository does not modify the original L2Hub repository.

## Rollback

- Remove CompanionTacticalOverlay.java from the copied source tree.
- Reverse the patch with git apply -R from the L2Hub repository root, after verifying no later edits overlap the same hunks.
- Rebuild the server normally.

## Important

This is intentionally shadow-only. A future active guard-taunt policy is a separate change and must not be enabled until logs and High Five tests confirm target selection, role/mode restrictions, skill availability, cooldown handling, and duplicate-taunt behavior.
