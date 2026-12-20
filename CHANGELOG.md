# Changelog

## Unreleased
- Remove free REWARD grants of Soulshots/Spiritshots and HP/MP potions from personal companions; replenish them by spending the companion's own Adena at direct Adena prices parsed from the active GM Shop NPC 50010 multisell catalog.
- Personal companions buy shots up to 3,000 when stock reaches 300 or less, and buy HP/MP potions up to 100 when either stock reaches 10 or less; insufficient funds and unavailable shop listings are reported in party chat with a five-minute notice cooldown.
- Keep native shot registration/recharge and AutoUse HP/MP configuration, while skipping the old free partySupplies path for personal .buddy only; hunter and reaper supply behavior remains unchanged.
- Correct S/S80 armor-set preferences so Dynasty variants are ranked as S80 rather than S-grade.

## 0.5.7-alpha — 2026-12-20

### Changed
- Narrowed the personal ground-pickup hook to actual personal `.buddy` templates only; autonomous hunters keep their original pickup path, while reapers and other non-personal phantoms are not opted in accidentally. Added a defensive personal-template guard before the shared hunter weapon/jewelry drop evaluator.
- Bumped the companion component to 0.5.7-alpha and kept the High Five build pinned to the L2Hub 1.3.7 source revision `e33f9c344f148837b648244b137cbc610573bec2` and the refreshed repository GameServer.jar.
- Updated the current armor-set policy documentation to identify the 1.3.7 baseline.
- Made the ASM bytecode-patcher dependency download resilient to Maven Central HTTP 429 responses by trying the Google Maven Central mirror and alternate Maven Central endpoints, validating the downloaded JAR before use.
- Audited the upstream 1.2.26 → 1.3.7 phantom changes. The 1.3.7 hunter equipment, private-store, wallet, augment and town-errand additions remain upstream hunter systems; they are not copied into personal `.buddy` behavior.
- Kept personal companions on the managed gear path: complete native armor sets only, template-issued item provenance, and acquired/transferred equipment retained. The shared hunter drop evaluator is called with armor upgrades disabled for personal companions; autonomous hunters retain their native upgrade path.
- Confirmed the upstream `PhantomHunterOutfit` entry point used by our overlay still has the original `equipBetterDrops(Player)` method; our build-time adapter adds the personal-companion overload without replacing the upstream hunter behavior.

### Validation
- The previous 1.3.7 overlay run passed the installer regression tests, JAR integrity checks, inventory API audits, loot bytecode audit and source patch application. The tactical Java overlay compiled against the uploaded 1.3.7 GameServer.jar, and the compared upstream/overlay public APIs matched.
- That run stopped after Java compilation and JAR assembly, during the ASM 9.11.1 dependency download for the AutoUse bytecode hook, because Maven Central returned HTTP 429; it did not report a Java source/API incompatibility.
- A new overlay build is triggered by this version bump. 0.5.7-alpha is not install-ready until the new compile, bytecode verification, package creation and Windows package jobs complete successfully. Live in-game behavior still requires runtime testing.

## 0.5.6-alpha — 2026-12-20

### Changed
- Rebased the High Five companion overlay build on the L2Hub 1.3.7 source revision and the refreshed `libs/GameServer.jar`.
- Updated the installer’s upstream-baseline metadata to identify L2Hub 1.3.7; the existing verified backup and rollback model is retained.

### Validation
- The 1.3.7 compatibility build is being checked by GitHub Actions. This release is not considered live-game validated until the build and in-game companion scenarios pass.


## 0.5.4-alpha — 2026-12-20

### Added
- Added a High Five armor-set preference matrix covering the standard No-grade, D, C, B, A, S, S80 and S84 heavy, light and robe set families.
- Added class/role-aware A-grade preferences: Tallum vs Majestic for physical classes, Dark Crystal vs Nightmare for mage DD, and Majestic for healer/buffer roles. Titan, Duelist, Dreadnought and Grand Khavatari have explicit A-grade overrides.
- Added profession armor-family guards so heavy, light and robe companions do not select an incompatible armor family.
- Added A-grade light-set preferences for light-armor healer/buffer professions as well as robe support.

### Changed
- Personal companions no longer equip armor drops one piece at a time. The server's native High Five ArmorSetData is used to identify the exact required pieces of each set.
- A new set is staged in the native inventory and equipped only after every required piece is present. The whole set is switched in one guarded operation; if any piece cannot be equipped, the previous paperdoll is restored.
- The current complete set is retained until a complete set with a higher grade or a better class/role preference is available. A single Dark Crystal piece, for example, will not replace one Nightmare piece.
- Template level progression now stages all armor parts from the selected level gear profile and evaluates the complete set together. Existing per-level thresholds remain sourced from the companion templates rather than hardcoded to the No-grade/D-grade example.
- The initial No-grade starter kit is equipped atomically only when the companion has no armor worn; D-grade and later changes use native complete-set requirements.
- Weapon and jewelry drop upgrades retain their existing independent path. Autonomous hunters keep their original armor-upgrade behavior.
- Only replaced pieces carrying the exact companion's template-issued marker are sold for Adena. Looted/transferred items and incomplete future sets remain in the bag.

### Validation
- Added regression tests for the armor preference table schema, grade coverage and current companion class overrides.
- Compiled the new set evaluator against the uploaded L2Hub 1.2.26 High Five GameServer.jar and verified overlay class loading with JVM verification.
- Added package checks to ensure the preference TSV is embedded in both the overlay JAR and patched GameServer.jar.
- Live in-game set completion, class-specific choice, inventory persistence and rollback behavior still require runtime validation.

### Reference
- See [docs/HIGHFIVE_ARMOR_SET_PREFERENCES.md](docs/HIGHFIVE_ARMOR_SET_PREFERENCES.md) for the set catalogue, role priorities and data sources.


## 0.5.3-alpha — 2026-12-20

### Fixed
- Added the native Inventory action to compact companion rows, so every summoned personal companion in the owner's party can open its own inventory.
- Refreshed the native inventory window after a ground pickup or direct party auto-loot delivery.
- Personal companions now remain eligible for the leader's native Party loot distribution even when the legacy phantom loot-share option is disabled. XP/SP eligibility remains unchanged.
- Connected personal companions to the existing safe ground-pickup path in movement modes; STAY does not leave its position to chase loot.
- Added managed template gear progression: no-grade starter gear transitions to D-grade at level 20 without clearing the inventory. Only exact template-issued items may be sold for NPC half-reference price; acquired/transferred items are retained.
- Added automatic equipment upgrades after ground pickup and native Party auto-loot, using High Five item compatibility checks. Replaced template-issued gear is sold for Adena; replaced acquired gear remains in the bag.

### Validation
- Compiled the overlay against the pinned L2Hub 1.2.26 High Five GameServer.jar.
- Verified 34 overlay classes with JVM verification.
- Added bytecode audits for Attackable drop flow, Player.doAutoLoot and Party recipient selection.
- Live in-game loot distribution and persistence tests are still required; see docs/PERSONAL_COMPANION_INVENTORY_RUNTIME_TESTS.md.


## Updater 1.1.0.5 — About dialog polish

### Fixed
- Marked the Windows resource script as UTF-8 so Russian dialog captions compile with the correct code page.
- Removed the redundant initial hint from the About dialog while retaining its status line for update-check results.
- Centered and adjusted the About dialog layout and corrected the embedded ProductVersion metadata.
- Added exception handling to the About dialog update-check action so an unexpected error is logged and does not terminate the updater.

## Updater 1.1.0.3 — separate update controls

### Changed
- Separated updater self-updates from High Five server-component updates.
- Moved the program update check to Help → About; the main GUI check now inspects only L2Hub components.
- Split component workflow into check and download/install actions. The package is downloaded and SHA-256 verified first; if GameServer or LoginServer is running, installation is deferred until the user stops both and clicks the install action again.
- Renamed the rollback action to make clear it restores the original L2Hub files; rollback implementation and backup verification are unchanged.


All notable changes to **L2Hub AI Companions** are documented here.

## Updater 1.1.0.2 — automatic update flow

### Changed
- The “Check for updates” action now checks the manifest and automatically downloads verified newer updater builds without an install confirmation.
- The new executable is staged in `L2-AI-Companions-updates`, then the running process is closed, replaced with rollback protection, and relaunched.
- New companion component packages are also downloaded and installed automatically when the L2Hub server processes are stopped; if either server process is running, installation is safely deferred.
- Removed the confirmation prompt from automatic component installation and retained explicit server-process safety checks.


## Updater 1.1.0.1 — Lineage II icon

### Changed
- Embedded the original Lineage II Windows shortcut icon sourced from the game's Steam app metadata into the updater executable and window.
- Added Windows version-resource metadata for updater version 1.1.0.1.
- The build downloads and validates the ICO from Steam's official static CDN before compiling; the companion component version is unchanged.


## Updater 1.1.0 — native C++ rewrite

### Added
- Added a native Windows GUI updater built with C++17, Win32, WinHTTP and Windows CNG SHA-256.
- Removed Python, Tkinter and PyInstaller from the updater build and runtime path.
- Added native manifest validation, HTTPS downloads, component archive verification, backup, installation and manual rollback.
- Preserved the selected L2Hub HOME in `settings.json` and independent updater/component version checks.
- Added a CMake/MSVC GitHub Actions build that publishes the native EXE to the existing `latest` release channel.

### Notes
- The companion server component version remains `0.5.1-alpha`; updater versioning is independent.
- ZIP extraction uses the Windows-provided `tar.exe` utility on Windows 10/11.
- The previous Python implementation remains in the repository as legacy source for comparison; it is no longer used to build or run the new updater.

## 0.5.2-alpha — 2026-12-20

### Fixed
- Personal companions now participate in party loot distribution instead of having their share redirected to the living owner.
- Ground pickup and mob-drop distribution now respect the party leader's native High Five distribution mode: Finder's Keepers, random, by turn, and spoil distribution.
- Adena shares also include personal companions when they are in party range.
- XP/SP sharing rules are unchanged; the legacy PhantomPartyLootShare exclusion no longer blocks personal companion loot.

### Validation
- Compiled the patched PhantomPartyRules.java against the uploaded L2Hub 1.2.26 GameServer.jar.
- Runtime behavior still requires an in-game pickup test.

## 0.5.1-alpha — 2026-12-18

### Fixed
- Added a safe migration path when L2Hub itself has replaced a previously patched GameServer.jar and companion XML. The updater adopts the new base only when every target exactly matches the new package's expected pristine SHA-256.
- Archives the superseded installation record under `.l2hub-ai-companions/superseded/` and retains all previous backups. A fresh rollback baseline is then created for the new L2Hub 1.2.26 files.
- If any current server file differs from the exact expected L2Hub 1.2.26 base, installation remains blocked without modifying the server.
- Added regression tests for successful exact-base adoption and refusal of modified or unrecognized server files.

### Compatibility
- Target baseline remains L2Hub 1.2.26 / L2J Mobius CT 2.6 High Five.
- This update is intended for servers whose libraries and companion XML match the uploaded repository build.

## 1.0.0-alpha — portable updater

### Added
- Replaced the one-shot installer UI with a persistent Windows updater application.
- Checks the updater executable and High Five component package independently at startup.
- Downloads new assets over HTTPS and verifies SHA-256 before replacing the application or installing components.
- Self-update stages the replacement executable, waits for the running process to exit, preserves the previous EXE, replaces the program and relaunches it.
- Saves the selected L2Hub HOME in \`settings.json\` beside the EXE, so the user selects the server folder only on first setup.
- Adds separate GUI actions to check updates, install/update components and manually roll back components.
- Publishes a stable GitHub \`latest\` release channel with \`latest.json\` containing independent app/component versions and asset hashes.

### Safety
- Component updates continue to use the existing ZIP allowlist, original-file compatibility checks, verified backups and automatic previous-version rollback.
- Manual rollback remains available.
- The updater asks the user to stop LoginServer and GameServer before changing server files.
- If the update service is unavailable, the installed updater remains usable and can retry later.

## 0.4.1-alpha — 2026-12-17

### Fixed
- Corrected the High Five class progression chains for the seven generated companion templates. Sword Muse now follows Swordsinger, Spectral Dancer follows Bladedancer, both Soul Hounds follow their correct gender-specific Soul Breaker branches, and Judicator follows the female Kamael Inspector branch.
- Added automated tests for all 36 distinct High Five third-profession class IDs, the seven generated parent chains, and the emitted XML class progression.

### Validation
- 17 automated tests pass, including a generated-XML progression test.
- Corrected build package is rebuilt from the same pinned L2Hub High Five source and uploaded GameServer.jar.

## 0.4.0-alpha — 2026-12-17

### Added
- Expanded the personal companion hire catalog from 13 selectable profiles to all 36 High Five third-profession classes already represented by the profession brain.
- Added dedicated hire profiles for Phoenix Knight, Hell Knight, Sagittarius, Adventurer, Arcana Lord, Eva's Templar, Wind Rider, Moonlight Sentinel, Elemental Master, Shillien Templar, Ghost Hunter, Ghost Sentinel, Spectral Master, Maestro, Fortune Seeker, Doombringer, Trickster and the remaining third professions.
- Added seven missing High Five class blueprints to `L2HubPhantoms.xml`: Sword Muse, Spectral Dancer, Dominator, Doomcryer, male/female Soul Hound and Judicator. Their class progression IDs are explicit; starter gear is cloned from a nearby archetype and needs a separate class-specific equipment pass.
- The hire window now groups all physical classes separately from mage/support professions. Existing personal-companion naming and persistent character identity mechanisms are preserved.
- Installer package now contains both the patched GameServer.jar and the expanded High Five companion data XML, with original SHA-256 verification, per-file backups and rollback for both files.

### Validation
- Build-time roster generator verified 36 unique professions plus the two existing Hierophant name variants.
- High Five overlay compiled against the uploaded GameServer.jar; 25 overlay classes passed JVM `-Xverify:all`.
- Package creation verified both original and patched file hashes. Live server hire tests and class-specific gear review are still required.

### Limitations
- The seven newly created class blueprints reuse gear from similar archetypes; this makes the professions selectable but does not claim their equipment is fully optimized.
- No live in-game hiring or combat test has yet been performed. Install on a separate server copy first.

## 0.3.0-alpha — 2026-12-17

### Added
- Integrated the High Five situational selector into the native AutoUse per-cast gate for supported companion class styles. A build-time ASM patch injects a narrow policy check into `AutoUseTaskManager$AutoUse.canUseMagic`; lower-ranked queued candidates are skipped and the original native AutoUse loop continues to the next candidate.
- The hook is limited to personal combat `.buddy` companions and leaves ordinary players, hunters, reapers, support companions and unsupported class styles on the original native path. The cast implementation, native range checks, cooldown checks and skill conditions remain unchanged.
- The companion party-threat tactic also uses the selector for learned single-target and area-hate candidates, with exact-ID revalidation immediately before its existing cast call.
- Connected the High Five situational skill selector to the personal companion party-threat cast path through a native adapter. Area-hate resolves learned Aura of Hate / Provoke candidates; single-target hate resolves Aggression / Provoke candidates. The exact selected ID is revalidated against live learned-skill, cooldown, MP, range, target and native condition state immediately before the existing cast call.
- Packaged the High Five brain classes and class-skill-tree resource into the experimental overlay. The ordinary native AutoUse attack loop remains unchanged; live combat testing is still required.
- Dreadnought threat handling for High Five Warlord skills **Provoke (286)**, **Shock Stomp (452)** and **Howl (116)**, plus polearm AoE priority, Battle Roar (121), Fell Swoop (421), War Frenzy (424), and emergency Revival/Braveheart use. Out-of-range party threats cause the Dreadnought to approach instead of repeatedly failing casts.
- Threat prioritization for mage/support party members.
- Mage threat handoff: a mage DD yields a monster attacking it when a ready party Dreadnought can intercept.
- Class-aware self-buff setup for Duelist, Dreadnought, Titan, Grand Khavatari and mage DD companions.
- Grand Khavatari totem selection: Bison at its low-HP threshold, otherwise one learned damage totem.
- Personal Duelist/Grand Khavatari charge preparation independent of hunter-only combat-fix configuration.
- Expanded live-test checklist for all companion roles.

### Changed
- Mage self-buff setup now uses the mage class family rather than a fixed list of four class IDs.
- Dreadnought uses Provoke for its class-specific area threat control; Aggression/Aura of Hate remain fallback paths where those skills are actually learned.
- The High Five overlay compiler now includes PhantomHunterOutfit and verifies its public binary API.

### Limitations
- Compilation and JVM verification do not prove live combat behavior. Dreadnought Provoke, charge rotations, conditional class buffs and mage handoff still require in-game validation on a separate server copy.
- The initial Alpha 0.3.0 hire catalog still exposed only a subset of professions. Alpha 0.4.0 expands the catalog and companion data to all 36 High Five third professions.

## 0.2.0-alpha — 2026-12-16

### Added
- Personal TANK companions reuse the existing L2Hub Aggression/Aura of Hate routine to protect party members in ASSIST, FOLLOW and HUNT modes.
- A narrow integration hook in PhantomCompanionManager.think(); STAY, LEAD and autonomous hunters are explicitly excluded.
- Build-time compilation against the uploaded High Five GameServer.jar, public binary API checks and JVM -Xverify:all verification.

### Changed
- Pinned the build to the inspected L2Hub source revision ddadfcafcb86967faf83b7c487e2fc681543f81a.

### Limitations
- Tank behavior required live combat validation on a separate server copy.

## 0.1.0-alpha — 2026-12-16

### Added
- First installable High Five source-patch alpha.
- Reversible installer with compatibility checks, backup and conservative rollback.
- Focused support-danger correction using PhantomHunterOutfit.victimOf().

### Limitations
- No visible UI or active new combat behavior.

## Unreleased

### Added
- `HighFiveSkillSelector` resolves profession brain abilities to concrete learned skill IDs using live skill levels and adapter-supplied effectiveness scores.
- Candidate filtering now covers MP cost/reserve, HP thresholds, weapon compatibility, minimum/maximum range, target eligibility, resistance/immunity, native skill conditions, cooldown and effect stacking strength.
- Exclusive-group checks prevent conflicting Grand Khavatari totems and tank stances; stronger active buff effects are preserved.
- Tests cover best-candidate ranking, pre-cast revalidation, resource thresholds, range, weapon, resistance, buff strength and exclusive totem groups.

### Added
- `HighFiveSkillResolver` bridges symbolic profession tactics to concrete High Five skill IDs using the inherited class-skill tree and each companion's actual learned-skill/reuse snapshot.
- Cast-time revalidation rejects skills that are not part of the profession tree, are not catalogued, are not actually learned, or have entered cooldown since tactical planning.
- Dependency-free tests cover class mismatch, learned-but-cooling-down skills, ready skill ID resolution and stale readiness rejection.
- Further class-specific target selection and situational AoE rotations.
- Expanded support-role behavior only where the original healer/buffer controllers have verified gaps.


## 0.4.2-alpha — исправление загрузки пешек и безопасное обновление

- Исправлен генератор каталога: шаблоны охотников и reaper больше не выбираются для персональных профилей.
- Для профессий, у которых в исходном XML были только охотники, созданы отдельные персональные шаблоны; шаблоны охотников и reaper больше не используются для найма. Для Fortune Seeker исправлена цепочка классов на `53,54,55,118`, для Maestro — `53,56,57,117`.
- Сохранены прежние ключи `healer`, `destroyer`, `tyrant`, `sorcerer`, `necromancer`, `spellsinger` и `spellhowler`, чтобы не ломать сохранённые идентификаторы личных напарников.
- Добавлена проверка, запрещающая выпуск XML с персональным профилем на шаблоне hunter/reaper.
- Установщик автоматически откатывает предыдущую версию перед установкой новой после проверки всех резервных копий и контрольных сумм.
- Ручной откат сохранён.
- Добавлены регрессионные тесты для конфликта Fortune Seeker и обновления с v1 на v2.
