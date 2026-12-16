# Changelog

All notable changes to **L2Hub AI Companions** are documented here.

The project is in its initial setup phase. Version numbers will be assigned when the first functional add-on build is ready.

## Unreleased

### Added
- Added the first High Five shadow-mode tactical overlay source for personal TANK companions, with bounded threat scanning and rate-limited diagnostic logging only.
- Added a minimal H5 integration patch that wires the read-only observer before the existing target selector and corrects support danger detection to use the existing actual-victim helper.
- Added a shadow-mode runtime/build validation plan and documented staging, rollback, and the current build-pipeline limitation.
- Added a source-based High Five Java integration audit covering the existing companion combat loop, role logic, support controller, H5 compatibility adapter, and minimal overlay hook points.
- Updated the AI brain architecture document with verified Java findings and identified two concrete gaps: personal tank aggro transfer is not wired into the `.buddy` loop, and support danger detection reads a potentially stale monster target.
- Initialized the repository as an independent add-on for the public L2Hub project.
- Added the initial project README with goals, architecture, compatibility target, and development principles.
- Established High Five (`ct26_highfive`) as the first implementation target.
- Defined the planned separation between the Java tactical layer, optional external LLM brain, validated action executor, installer, and distributable server files.

### Notes
- No functional game-server code or installable package has been released yet.
- Original L2Hub files have not been modified by this repository initialization.
