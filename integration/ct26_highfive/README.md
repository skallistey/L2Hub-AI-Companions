# High Five integration

Status: **Alpha 0.1.0 source patch available; shadow observer remains experimental.**

Target: public L2Hub High Five profile, ct26_highfive.

L2Hub copies files from phantoms/core/java/ into the build tree under java/. Therefore the patch target is java/org/l2jmobius/gameserver/managers/phantom/PhantomSupport.java, not the add-on module path.

## Installable alpha

The release installer adds one patch to the normal L2Hub source directory:

- Target: patches/ct26_highfive/AICompanions-0001-support-danger.patch
- Build-tree target: java/org/l2jmobius/gameserver/managers/phantom/PhantomSupport.java
- Source changed at build time: phantoms/core/java/org/l2jmobius/gameserver/managers/phantom/PhantomSupport.java
- Change: use PhantomHunterOutfit.victimOf(monster) rather than Monster.getTarget() when deciding whether a support companion is in danger.

The patch uses a helper already present in the same Java package. It does not add a new Java class or introduce new server API dependencies.

Use the instructions in ../../installer/README.md. The installer validates the patch with the exact patch engine shipped by the selected L2Hub checkout, then adds the patch to the normal chronicle patch stack. The normal L2Hub builder applies it after copying the phantom module sources.

## Experimental shadow observer — not installed

CompanionTacticalOverlay.java is retained as research material only. Its Java API calls have not been verified by a High Five compilation and it is intentionally excluded from Alpha 0.1.0. Do not copy it into the L2Hub module or apply the earlier observer hook.

## Validation still required

After installation, rebuild ct26_highfive through L2Hub and run the scenarios in ../../tests/SHADOW_MODE_TEST_PLAN.md. A successful installer check confirms source compatibility and patch-engine acceptance; it does not prove Java compilation or live-server behavior.
