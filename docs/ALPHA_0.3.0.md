# Alpha 0.3.0 — role-aware High Five companion combat (superseded)

**Target:** L2Hub / L2J Mobius High Five (`ct26_highfive`).

## Purpose

This alpha improves the existing `.buddy` professions rather than adding new professions or replacing L2Hub's combat system. All tactical decisions remain local Java logic; the LLM is not called from the combat tick.

## Role model

- **Duelist — DD:** class attack combo, force-charge preparation and learned self-enhancements.
- **Titan — DD / durable front-line fighter:** class damage rotation and native conditional offensive/defensive buffs. Titan is not assumed to have Dreadnought's Provoke.
- **Grand Khavatari — DD:** force-charge preparation and one mutually exclusive totem at a time; Bison is preferred when its HP condition is met.
- **Dreadnought — DD / Tank:** normal damage rotation plus party threat control through Provoke (286). Existing Aggression/Aura of Hate paths are retained only for classes that actually learn them.
- **Mage DD:** mage-family self-enhancements and class attack combo; yields a monster targeting the mage when a ready party tank can intercept.
- **Healer and Buffer:** remain on the separate original PhantomSupport controller; they do not enter DD attack rotations.

## Key changes

1. Provoke (286) is added to Dreadnought threat handling. Dreadnought is a Warlord branch and Provoke is its actual High Five area threat skill; Aggression/Aura of Hate alone are not sufficient.
2. Threat selection favors mage/support party members. If the threat is out of range, the Dreadnought moves toward it instead of standing still.
3. Mage DD companions yield their current attacker when a party Dreadnought has a usable interception skill. The handoff is bounded: if aggro is not transferred within the wait window, the mage resumes its own defense and rate-limits another handoff attempt.
4. Personal DD class-combo ordering is enabled independently of hunter-only settings. Duelist and Grand Khavatari companions also always prepare the relevant force-charge buff/skills.
5. Class buffs are added only when the companion knows the skill. Warrior and mage toggles are managed separately with weapon, combat, HP and MP safety checks. Mage detection is based on the class family, not a fixed four-ID list. Grand Khavatari chooses Bison at low HP or one learned damage totem otherwise.

## Build and installation

The build uses the exact pinned L2Hub source revision and the already uploaded `libs/GameServer.jar`. It does not require another L2Hub installation or modify the user's installed server. The Alpha 0.3.0 package replaced only the High Five `GameServer.jar`. It is superseded by [Alpha 0.4.0](ALPHA_0.4.0.md), which also expands `L2HubPhantoms.xml` and makes all 36 High Five third professions selectable.

## Validation status

CI compilation, binary API comparison and JVM verification must pass. These checks do not replace in-game testing. Dreadnought Provoke, mage threat handoff, class buffs and rotations still require a separate-copy High Five combat test.
