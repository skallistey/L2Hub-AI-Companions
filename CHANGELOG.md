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

### Notes
- Original L2Hub remains an external dependency and is not forked or replaced.
