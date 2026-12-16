# Changelog

All notable changes to **L2Hub AI Companions** are documented here.

## 0.1.0-alpha — 2026-12-16

### Added
- First installable High Five source-patch alpha.
- Reversible Python installer with compatibility checks against the actual L2Hub source tree.
- Validation through L2Hub's own byte-exact patch engine, including LF/CRLF handling.
- Focused support-danger correction using PhantomHunterOutfit.victimOf().
- Hash-protected install manifest and conservative uninstall.
- Automated tests for install, uninstall, source mismatch, conflicting files, and modified-patch protection.
- Alpha release notes and installation guide.

### Changed
- Removed the unverified shadow-observer hook from the installable patch. Its Java source remains an experimental, non-installed prototype.

### Limitations
- No prebuilt JAR and no claim of successful live-server runtime testing.
- Active personal-tank taunt behavior is not included.
- Build the High Five profile through the normal L2Hub builder after installing the source patch.

## 0.2.0-alpha — 2026-12-16

### Added
- Personal TANK companions now reuse the existing L2Hub Aggression/Aura of Hate routine to protect party members in ASSIST, FOLLOW and HUNT modes.
- A narrow integration hook in PhantomCompanionManager.think(); STAY, LEAD and autonomous hunters are explicitly excluded.
- Build-time compilation of PhantomSupport, PhantomTactics and PhantomCompanionManager against the uploaded High Five GameServer.jar.
- Public binary API checks for all three compiled classes and JVM -Xverify:all verification of the generated overlay classes.
- In-game test plan for tank protection and regression coverage for other companion roles.

### Changed
- Pinned the build to the inspected L2Hub source revision ddadfcafcb86967faf83b7c487e2fc681543f81a.
- The Windows installer package now identifies itself as Alpha 0.2.0.

### Limitations
- The previous Alpha 0.1.0 GameServer.jar started on the user's server. The new tank behavior still requires in-game combat validation on a separate server copy.
- No new UI, social LLM behavior, or replacement of the original companion brain is included.

## Unreleased

### Added
- Initial safe installer for prebuilt High Five JAR packages, with manifest and SHA-256 validation.
- Isolated High Five overlay compiler that uses the uploaded `libs/GameServer.jar` and dependencies; no second L2Hub checkout or full server rebuild is required.
- Experimental patched `GameServer.jar` and SHA-256-guarded ZIP package generation.
- Binary API comparison between the original and compiled `PhantomSupport` class, plus JVM `-Xverify:all` class-loading verification.
- Experimental High Five ZIP package with SHA-256 guard against the exact uploaded original `GameServer.jar`.
- Automatic backup and hash-guarded rollback for replaced or newly added JAR files.
- Standalone Windows installer executable, packaged together with the verified High Five server ZIP (no separate Python installation required).
- Guided Windows GUI for both installation and hash-guarded rollback.
- Correct deployment target: `servers/ct26_highfive/server/libs/GameServer.jar`, matching L2Hub's actual Mobius JAR layout.

### Limitations
- The focused Java overlay compiles against the uploaded High Five JAR and passes binary API comparison; the package is still experimental because live-server startup and in-game behavior have not yet been tested.
- The JAR installer requires the existing L2Hub data directory (HOME) and the `ct26_highfive` profile. The server must be stopped before installation.
- The experimental alpha still requires a separate-copy server startup and in-game smoke test before production use.

