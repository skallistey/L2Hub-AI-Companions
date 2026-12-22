# L2Hub AI Companions

An independent add-on that improves the existing personal `.buddy` companions in [L2Hub](https://github.com/kraffty4/L2Hub). It adds deterministic, server-side role tactics while keeping the original L2Hub systems as the foundation.

This is not a replacement for L2Hub and not a fork. It does not require a second L2Hub installation.

## Current focus: all High Five professions are now hireable

The personal companion hire catalog now includes all 36 High Five third professions. The two hire groups are physical classes and mage/support classes. Their tactical depth is being expanded class by class; hire availability does not mean every class rotation is already fully automated.

| Role | Professions | Combat responsibility |
|---|---|---|
| DD | Duelist, Grand Khavatari, all mage damage classes | Deal damage, use their class attack skills and self-enhancements; do not deliberately take the tank role |
| DD / Tank | Titan | Deal damage and use conditional survival/offensive skills; act as a durable front-line fighter, but do not pretend to have a hate skill it has not learned |
| DD / Tank | Dreadnought | Deal damage with polearm skills and use Provoke to pull attacking monsters away from party members |
| Healer | Cardinal, Eva's Saint, Shillien Saint | Heal, resurrect, recharge and keep a safe distance |
| Buffer | Hierophant | Maintain party buffs and support; do not join ordinary damage rotation |

The role logic is local Java code. No LLM request is made during combat.

## Alpha 0.4.1

Alpha 0.4.1 keeps the full hire roster and corrects the generated class progression chains.

- Dreadnought protection now recognizes High Five **Provoke (286)** and **Shock Stomp (452)**, maintains Fell Swoop and prioritizes learned polearm AoE attacks. Provoke is used for nearby party threats; a single-target hate skill is preferred when available for one isolated attacker.
- Dreadnought checks party threats before selecting its normal damage target and moves toward a threat when it is outside the usable skill range.
- Mage DD companions stop continuing their attack against a monster currently attacking them when a ready Dreadnought can intercept it.
- Threat selection prioritizes party mages/support members before other fighters.
- Duelist and Grand Khavatari companions prepare their force-charge buff and charge-consuming attack skills even when the hunter-only combat-fixes setting is disabled.
- Class self-buffs are added only when the companion has learned the skill. Warrior and mage toggles use combat, weapon, HP and MP safety conditions. Titan's conditional buffs are left to their native HP/CP conditions. Grand Khavatari selects one totem at a time and prefers Bison when its low-HP condition is met.
- Mage self-enhancement setup is class-family based rather than hard-coded to only four mage class IDs, so additional mage DD professions are not silently excluded.
- Existing healer and buffer controllers remain separate from damage rotations.

The hire catalog now exposes all 36 third professions. The seven generated templates use the verified High Five parent-class chains. Seven missing blueprints—Sword Muse, Spectral Dancer, Dominator, Doomcryer, male/female Soul Hound and Judicator—are added with explicit class progression IDs. Their starter gear is copied from nearby archetypes and still needs in-game equipment review. The build is compiled against the uploaded `libs/GameServer.jar` and pinned L2Hub source; no second L2Hub installation is required.

## Local companion web control

A loopback-only browser interface is being added for managing personal companion inventories through the live High Five GameServer: [COMPANION_WEB_CONTROL.md](docs/COMPANION_WEB_CONTROL.md). It uses native Mobius character persistence rather than a separate item database. The first integrated version supports live companion roster/inventory viewing, equip/unequip, item deletion with confirmation, and transfers between summoned personal companions. Offline inventory editing and live-server validation remain pending.

## Safety and validation

- Original L2Hub remains responsible for party lifecycle, AutoPlay, skill execution, support controllers and server rules.
- Combat decisions are deterministic and do not call the external AI service.
- The installer updates only the High Five `GameServer.jar` and `game/data/L2HubPhantoms.xml`, with SHA-256 validation and per-file backup/rollback.
- The alpha is not considered production-ready until the Dreadnought, mage, warrior, healer and buffer scenarios pass on a separate server copy.

See [the class tactics audit](docs/HIGHFIVE_CLASS_TACTICS.md), [Alpha 0.4.1 notes](docs/ALPHA_0.4.1.md), [in-game test plan](tests/SHADOW_MODE_TEST_PLAN.md), and [JAR installer guide](installer/JAR_INSTALLER.md).
## Community Board companions panel — 0.5.5-alpha

The existing L2Hub Alt+B companion route (`_bbshubbuddy`) now receives a dedicated wide presentation (700 px) with larger action buttons. The compact `.buddy` NPC window is intentionally unchanged. The page reuses the existing companion list, ownership checks, commands, inventory action and tactical handlers; this is a presentation-only change.

The native updater now accepts verified resource files under `game/data/html/` and `game/data/scripts/` in addition to the existing JAR and companion XML targets. Additive package upgrades can introduce new files while preserving the original rollback baseline. Server configuration, databases, geodata and logs remain outside the allowlist.

## Full High Five profession coverage

The complete design matrix for all 36 High Five third professions, including role assignments, class tactics, dynamic profile requirements and validation scenarios, is documented in [HIGHFIVE_ALL_PROFESSIONS_TACTICS.md](docs/HIGHFIVE_ALL_PROFESSIONS_TACTICS.md). The 36-profession chooser is shipped in Alpha 0.4.1. The matrix remains the tactical design reference; some advanced class-specific rotations and all seven generated gear sets still need in-game validation.
