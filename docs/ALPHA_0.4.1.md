# Alpha 0.4.1 — all High Five companion professions

**Target:** L2Hub / L2J Mobius High Five (`ct26_highfive`).

## What changed

The personal companion hire catalog is expanded to all 36 third-profession classes in the High Five profession brain. The old catalog contained only 13 selectable entries. The hire window now offers physical classes and mage/support professions as two groups. Existing naming, persistent personal character IDs, party-size checks and summon flow remain in use.

The seven professions that did not have a matching class blueprint in the High Five companion XML now have dedicated entries:

- Sword Muse — class 100
- Spectral Dancer — class 107
- Dominator — class 115
- Doomcryer — class 116
- Soul Hound (male) — class 132
- Soul Hound (female) — class 133
- Judicator — class 136

Their class progression IDs are written explicitly. Their initial gear is cloned from nearby archetypes so the profiles can be created; this is not a claim that the weapon/armor selection is fully class-optimized. These seven gear sets need a separate review.

## Installer changes

The package updates exactly two files in the existing High Five server:

- `libs/GameServer.jar`
- `game/data/L2HubPhantoms.xml`

Both original SHA-256 hashes are checked before writing. Both files are backed up and restored by the rollback function. Databases, configuration, geodata, client files and player data are not modified.

No second L2Hub installation or server source checkout is required on the user's PC.

## Validation

- Roster generator checks all 36 distinct profession class IDs, every target class template, and all seven generated parent-class chains. Automated tests verify the emitted XML progression.
- CI compiles the companion overlay against the uploaded GameServer.jar.
- 25 overlay classes pass JVM `-Xverify:all`.
- Package creation validates the hashes of both original and patched files.
- Installer tests cover two-file installation and rollback.

These checks do not replace live testing. The first installation should be made on a separate server copy. Verify hiring, party joining, class progression, weapon/armor equip and skill availability for every profession. The seven generated equipment templates should be tuned after that check.
