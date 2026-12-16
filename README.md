# L2Hub AI Companions

An independent add-on that extends the personal `.buddy` companions in [L2Hub](https://github.com/kraffty4/L2Hub) with role-aware tactical behavior and an optional LLM-driven social brain.

This repository contains **only the new add-on's source code, integration files, build/install tooling, documentation, and ready-to-install server files**. It is not a replacement for L2Hub and is not a fork of the original project.

## Project goals

- Keep the original L2Hub installation and its files intact wherever possible.
- Add a fast server-side Java tactical layer for combat decisions.
- Add an optional external LLM brain for dialogue, personality, memory, initiative, and complex social decisions.
- Support an OpenAI-compatible API, including routing through [!UNIVERSAL!-AI-Router](https://github.com/skallistey/Universal-AI-Router) where applicable, as well as compatible local model servers.
- Make companions cooperate as a party while respecting each companion's role.
- Provide a reversible installer and uninstaller, with backups and safeguards against overwriting user changes.

## Planned capabilities

### Tactical behavior
- Tanks protect party members and redirect enemy attention when appropriate.
- Mages maintain safe casting distance.
- Healers prioritize party survival and their own safety.
- Companions share the player's selected target and coordinate role-specific actions.
- Skill use considers range, cooldowns, HP, MP, threat, and combat state.
- Companions can retreat, regroup, and respond to player commands.

### Social behavior
- Natural in-game conversation and game-aware dialogue.
- Individual personalities, preferences, memory, relationships, routines, and goals.
- Optional initiative and longer-term plans.
- Party formation, invitations, role assignment, and coordination.
- Trade evaluation and negotiation, with all final transactions performed through safe, validated game-server mechanisms.

## Architecture

1. **Java tactical layer** — handles time-sensitive combat and party decisions without waiting for an LLM response.
2. **External LLM brain** — handles dialogue, personality, memory, and higher-level decisions. It is optional and provider-independent.
3. **Validated action executor** — checks and performs permitted in-game actions through server APIs. The LLM does not execute arbitrary code or directly control the server.

## Compatibility target

- Initial target: **L2Hub / L2J Mobius High Five** (`ct26_highfive`).
- Other chronicles are out of scope until the High Five implementation is stable.

Compatibility will be based on the actual public L2Hub source and build process. No server API or build requirement will be assumed without checking it.

## Repository layout

The layout will evolve as implementation progresses. The intended separation is:

- `server/` — Java server-side add-on and minimal integration hooks.
- `brain/` — external LLM service, dialogue, memory, and personality.
- `config/` — user-editable settings, role definitions, and personalities.
- `installer/` — install, update, validation, backup, and uninstall tools.
- `dist/` — ready-to-install add-on packages for the game server.
- `tests/` — automated and compatibility tests.
- `docs/` — architecture, installation, compatibility, and development notes.

## Alpha release 0.1.0

**Alpha release**

A source-patch alpha is available for L2Hub High Five. It adds one focused correction to personal support companions: threat detection uses the actual attack-victim helper instead of a potentially stale monster target.

A **prebuilt-JAR build and installation path** is now implemented:
- Installer and rollback: [installer/JAR_INSTALLER.md](installer/JAR_INSTALLER.md)
- Windows launcher: [installer/install_jars_windows.bat](installer/install_jars_windows.bat)
- Isolated build using the uploaded server libraries: [docs/BUILDING_WITH_UPLOADED_SERVER_JARS.md](docs/BUILDING_WITH_UPLOADED_SERVER_JARS.md)

The CI compiles only the changed `PhantomSupport.java` against the already uploaded `libs/GameServer.jar` and dependencies. It does not clone or rebuild a second L2Hub. It checks that the compiled class keeps the original binary API, then creates a hash-guarded package that replaces only `servers/ct26_highfive/server/libs/GameServer.jar`. A Windows job builds a standalone installer EXE (no separate Python installation required) and combines it with the server ZIP into one downloadable archive. Compilation and bytecode checks have passed; live-server startup and in-game behavior have not yet been tested, so this remains an experimental alpha for a separate test copy.

## Development principles

- Original L2Hub remains the base server distribution.
- Keep modifications to original files minimal and isolated to documented integration points.
- Never overwrite user data or unrelated server files.
- Back up every original file that the installer must change.
- Detect modified files and refuse unsafe rollback or replacement.
- Keep source code and ready-to-install output in this repository.
- Record every meaningful project change in [CHANGELOG.md](CHANGELOG.md).

## License

Licensing and redistribution terms will be documented after checking the licenses of the L2Hub components that the add-on integrates with. This project does not claim ownership of L2Hub.
