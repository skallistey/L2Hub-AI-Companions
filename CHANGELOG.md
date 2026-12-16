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

## Unreleased

### Added
- Initial safe installer for prebuilt High Five JAR packages, with manifest and SHA-256 validation.
- JAR package builder that extracts only `libs/*.jar` from a completed L2Hub High Five build archive.
- Automatic backup and hash-guarded rollback for replaced or newly added JAR files.
- Windows double-click launcher for the JAR installer.

### Limitations
- The installer workflow is implemented, but a verified High Five JAR package has not yet been built or runtime-tested.
- The JAR installer requires the existing L2Hub data directory (HOME) and the `ct26_highfive` profile. The server must be stopped before installation.

