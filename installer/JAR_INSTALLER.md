# High Five package — internal installer details

The supported user-facing entry point is the portable **L2Hub AI Companions Updater** described in [README.md](README.md). Do not distribute or ask users to run \`install_jars.py\` directly.

The updater downloads the current \`latest.json\` manifest from the GitHub \`latest\` release. The manifest contains independent app and component versions, HTTPS asset URLs, and SHA-256 hashes. The updater verifies every downloaded asset before use.

## Component install transaction

- \`install_jars.py\` validates the ZIP manifest, product, chronicle, file allowlist, sizes, and SHA-256 values.
- It resolves the existing L2Hub HOME through \`profiles/ct26_highfive.json\`; it never guesses a server folder.
- It validates the previous install state and the original rollback backup before an upgrade.
- If an installed component file has changed since the previous update, the native updater saves that exact current file under `.l2hub-ai-companions/backups/modified-before-update/` and then proceeds with the package replacement. It does not block the update solely because `libs/GameServer.jar` or another packaged file changed.
- The first-install clean L2Hub backup is preserved across every component upgrade, so the manual rollback button still restores the original files.
- A separate transaction snapshot protects the currently installed version if an upgrade fails part-way through.
- If the original rollback backup is missing or corrupt, it stops. It never overwrites a changed installed file until a separate pre-update copy has been saved successfully.
- The native updater uses a small non-recursive JSON reader for the package/state manifests; it no longer uses std::regex while processing installer manifests.
- Manual rollback remains a separate action in the updater UI.

The package manifest supports JAR files under \`libs/\`, \`game/GameServer.jar\`, \`game/data/L2HubPhantoms.xml\`, and additional resources under \`game/data/html/\` and \`game/data/scripts/\`. All files use the same per-file SHA-256 validation, backup and rollback transaction. Server configuration, databases, geodata, logs and arbitrary files outside the allowlisted roots remain protected. Additive upgrades may introduce new paths; their original file (or absence) is added to the first-install rollback baseline. Removing a previously packaged path is intentionally rejected until a dedicated deletion manifest is implemented.

## Update channel

The Windows workflow builds \`L2Hub-AI-Companions.exe\`, calculates SHA-256 for the updater and High Five package, creates \`latest.json\`, and publishes all assets to the GitHub release tagged \`latest\`. The updater uses the manifest as the source of truth; it does not scrape the Actions artifact page.

The app version is defined by \`APP_VERSION\` in \`installer/app.py\`. The server component version is defined by the root \`VERSION\` file. They can advance independently.

## Build and tests

The CI runs the Python regression suite, compiles the overlay against the repository's uploaded High Five server JAR, builds the verified component ZIP, packages the portable Windows EXE with PyInstaller, and publishes the update channel. The first live update and server-side install still need to be exercised on a separate test server before production use.
