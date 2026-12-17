# L2Hub AI Companions

An independent add-on that improves the existing personal `.buddy` companions in [L2Hub](https://github.com/kraffty4/L2Hub). It adds deterministic, server-side role tactics while keeping the original L2Hub systems as the foundation.

This is not a replacement for L2Hub and not a fork. It does not require a second L2Hub installation.

## Current focus: make existing professions play their roles correctly

The current High Five companion group is divided into:

| Role | Professions | Combat responsibility |
|---|---|---|
| DD | Duelist, Grand Khavatari, all mage damage classes | Deal damage, use their class attack skills and self-enhancements; do not deliberately take the tank role |
| DD / Tank | Titan | Deal damage and use conditional survival/offensive skills; act as a durable front-line fighter, but do not pretend to have a hate skill it has not learned |
| DD / Tank | Dreadnought | Deal damage with polearm skills and use Provoke to pull attacking monsters away from party members |
| Healer | Cardinal, Eva's Saint, Shillien Saint | Heal, resurrect, recharge and keep a safe distance |
| Buffer | Hierophant | Maintain party buffs and support; do not join ordinary damage rotation |

The role logic is local Java code. No LLM request is made during combat.

## Alpha 0.3.0

Alpha 0.3.0 focuses on the actual class behaviors:

- Dreadnought protection now recognizes High Five **Provoke (286)** and **Shock Stomp (452)**, maintains Fell Swoop and prioritizes learned polearm AoE attacks. Provoke is used for nearby party threats; a single-target hate skill is preferred when available for one isolated attacker.
- Dreadnought checks party threats before selecting its normal damage target and moves toward a threat when it is outside the usable skill range.
- Mage DD companions stop continuing their attack against a monster currently attacking them when a ready Dreadnought can intercept it.
- Threat selection prioritizes party mages/support members before other fighters.
- Duelist and Grand Khavatari companions prepare their force-charge buff and charge-consuming attack skills even when the hunter-only combat-fixes setting is disabled.
- Class self-buffs are added only when the companion has learned the skill. Warrior and mage toggles use combat, weapon, HP and MP safety conditions. Titan's conditional buffs are left to their native HP/CP conditions. Grand Khavatari selects one totem at a time and prefers Bison when its low-HP condition is met.
- Mage self-enhancement setup is class-family based rather than hard-coded to only four mage class IDs, so additional mage DD professions are not silently excluded.
- Existing healer and buffer controllers remain separate from damage rotations.

The High Five build is compiled against the already uploaded `libs/GameServer.jar` and the exact L2Hub source revision recorded in the build report. It does not download or install another L2Hub server.

## Safety and validation

- Original L2Hub remains responsible for party lifecycle, AutoPlay, skill execution, support controllers and server rules.
- Combat decisions are deterministic and do not call the external AI service.
- The installer changes only the High Five `GameServer.jar`, with SHA-256 validation and backup/rollback.
- The alpha is not considered production-ready until the Dreadnought, mage, warrior, healer and buffer scenarios pass on a separate server copy.

See [the class tactics audit](docs/HIGHFIVE_CLASS_TACTICS.md), [Alpha 0.3.0 notes](docs/ALPHA_0.3.0.md), [in-game test plan](tests/SHADOW_MODE_TEST_PLAN.md), and [JAR installer guide](installer/JAR_INSTALLER.md).
## Full High Five profession coverage

The complete design matrix for all 36 High Five third professions, including role assignments, class tactics, dynamic profile requirements and validation scenarios, is documented in [HIGHFIVE_ALL_PROFESSIONS_TACTICS.md](docs/HIGHFIVE_ALL_PROFESSIONS_TACTICS.md). This is the implementation specification; it does not claim that the full profession chooser is already shipped.
