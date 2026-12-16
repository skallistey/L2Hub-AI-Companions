# Companion combat roles — High Five

Target source revision: `kraffty4/L2Hub@ddadfcafcb86967faf83b7c487e2fc681543f81a`
Target server: L2J Mobius CT 2.6 High Five.
Scope: personal `.buddy` companions only. Autonomous hunters, healer/BUFFER support behavior, and unrelated L2Hub systems are out of scope.

## Confirmed current implementation

The High Five `L2HubPhantoms.xml` entries currently assign `role="DAMAGE"` to all four physical damage companions:

| Companion | Class | Class ID | Intended role |
|---|---|---:|---|
| Bulat | Duelist | 88 | DD |
| Gromila | Titan | 113 | DD / conditional tank |
| Kulak | Grand Khavatari | 114 | DD |
| Vityaz | Dreadnought | 89 | DD / conditional tank |

The four personal magical DD profiles present in this pinned High Five data are:

| Companion | Class | Class ID | Intended role |
|---|---|---:|---|
| Plamya | Archmage | 94 | Mage DD |
| Kostey | Soultaker | 95 | Mage DD |
| Ineya | Mystic Muse | 103 | Mage DD |
| Vyuga | Storm Screamer | 110 | Mage DD |

The user's requested roster mentions five mage DD professions; only these four distinct mage DD profiles were found in the pinned XML/persona data during this audit. Do not invent a fifth class or profile. Resolve the roster discrepancy against the actual configured datapack before assigning class-specific behavior.

Support profiles are separate and must remain so:
- Healers: Cardinal, Eva's Saint, Shillien Saint.
- Buffers: Hierophant.

## Why the current behavior is poor

1. Personal companions are all configured as `DAMAGE`, including Titan and Dreadnought. The existing companion tank hook checks only `PhantomTemplate.Role.TANK`, so it does not identify either class from the shipped templates.
2. `PersonalCompanions.configureCombat()` clears automatic buffs before calling `setupCompanionCombat()`. That method configures attack skills and actions, but its optional focus buff is not a complete class-buff policy.
3. The companion attack loop chooses a monster and attacks it without a party-level damage/threat policy. A mage can continue casting while the monster is attacking that mage; the existing mage peel is narrow and only reacts to a close melee attacker when the mage can outrun it.
4. Existing `PhantomTactics` contains useful hunter behavior (tank taunt and mage kiting), but the personal companion loop does not apply a class-aware version to the actual four DD warrior classes.

## Intended combat doctrine

### Duelist — DD
- Primary job: sustained physical damage to the party's assigned target.
- Use learned, weapon-compatible class attacks and maintain required force/energy mechanics.
- Use temporary self-enhancements and defensive emergency skills only when their conditions are met.
- Do not take over tank duty or chase unrelated monsters.

### Titan — DD / conditional tank
- Primary job: heavy physical damage.
- Use the class's learned self-enhancements when their actual High Five conditions are satisfied (including HP/CP restrictions); do not spam them or assume a skill is usable merely because it is learned.
- When a party member is under attack, assist with threat relief only through skills the Titan actually possesses. Do not pretend Titan has Dreadnought's hate toolkit.
- Preserve emergency survivability skills for dangerous HP/CP states.

### Grand Khavatari — DD
- Primary job: close-range physical damage with fist weapons.
- Maintain the class's force/totem mechanics and use the appropriate learned totem for the current combat situation.
- Use weapon-compatible attacks and defensive tools; do not waste casts on skills whose weapon/force conditions are unmet.
- Does not become the party tank.

### Dreadnought — DD / conditional tank
- Primary job: polearm damage and area pressure.
- Secondary job: party protector. When a monster attacks a mage, healer, or another party member, prioritize learned and usable hate skills (Aggression / Aura of Hate) to redirect it to the Dreadnought.
- Prefer area hate when several valid threats are close; otherwise use single-target hate.
- Do not taunt monsters attacking outsiders or unrelated parties.

### Mage DD — all mage damage companions
- Stay at casting range and use class-appropriate magical attacks.
- Do not deliberately enter melee range or continue stationary casting while a monster is hitting them.
- When a Dreadnought is present and able to intercept, stop focusing damage on a monster currently attacking the mage, create distance, and allow the tank's hate action to take effect.
- If no capable tank is present, use defensive movement and self-preservation rather than behaving like a tank.
- Preserve MP for effective attacks; avoid repeatedly selecting skills that cannot currently be cast.

### Healers and buffers
- Keep their existing dedicated support loops. They are not damage roles and must not be converted into generic DD logic.
- Healing, resurrection, cleansing, and buff priority remain separate from this combat-role implementation.

## Implementation constraints

- Work on the pinned source revision matching the uploaded `libs/GameServer.jar`; do not silently move to current L2Hub main.
- Keep changes in the overlay patch and compile against the uploaded JAR. Do not edit generated `servers/` files.
- No LLM or network calls in combat ticks.
- Use actual learned skills, weapon/charge conditions, cooldown, MP, CP/HP, and active effects. Never cast a guessed skill ID or blindly replay a buff.
- Do not change autonomous hunters or support role behavior while implementing personal DD brains.
- Every behavior change must have a reproducible test scenario and a rollback path.

## Validation scenarios

1. Duelist and Grand Khavatari remain DD and do not taunt.
2. Titan deals damage and uses only verified class self-buffs under valid conditions.
3. Dreadnought redirects a monster attacking a party mage/healer/member; it does not taunt a monster fighting an outsider.
4. Mage DD holds range; when targeted, it stops feeding damage into that threat and gives the Dreadnought time to intercept.
5. Mage DD without a tank still survives by moving/peeling and resumes damage when safe.
6. Healers and buffers retain their existing behavior and do not start attacking ordinary monsters.
7. Existing `STAY`, `FOLLOW`, `ASSIST`, and `HUNT` command semantics remain intact.
8. Verify cooldown/MP/weapon/charge conditions and ensure no repeated casts or movement oscillation.
