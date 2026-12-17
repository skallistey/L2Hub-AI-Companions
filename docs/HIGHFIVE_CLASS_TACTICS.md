# High Five class tactics audit

Scope: the existing personal `.buddy` companions in the pinned L2Hub High Five source. This document describes role behavior, not a new profession system.

## Combat decision order

1. Respect death, teleport, cast, rest and mode barriers. STAY and LEAD must retain their existing semantics.
2. HEALER and BUFFER stay inside the original `PhantomSupport` controller. They do not enter the DD attack queue.
3. Dreadnought checks for monsters attacking party members before normal target selection and attempts to intercept them.
4. A mage DD yields its current attacker when a ready party tank can intercept; it must not keep casting into melee pressure while a tank is responding.
5. DD companions use the existing L2Hub class combo order and their learned class enhancements.
6. When no role-specific emergency action is required, the companion returns to its normal ASSIST/FOLLOW/HUNT behavior.

## Warrior professions

### Duelist — DD (class ID 88)

- Main job: damage the party's selected target with the Duelist skill sequence.
- Keep the class's force-charge resource available and do not discard charge-consuming attacks because a hunter-only setting is disabled.
- Register learned Duelist Spirit, Eye of Slayer and inherited War Cry in the normal AutoUse buff queue. Maintain Vicious Stance (312) as a combat toggle: activate at 60% MP or higher, deactivate at 25% or lower.
- Do not intercept party threats or change to a tank role.

### Titan — DD / Tank (class ID 113)

- Main job: damage with the Destroyer/Titan physical skill set while using its high HP and conditional survival skills.
- Register learned Battle Roar, Over the Body, Guts, Frenzy and Zealot; the game's own skill conditions decide when the HP/CP-gated effects can activate. Maintain Vicious Stance (312) and Fortitude (335) only while MP remains above the safety reserve (60–70% activation, 25% deactivation).
- It is a durable front-line fighter, not a substitute for a hate tank unless the actual character has a usable hate skill. The companion code must not invent Aggression or Provoke for Titan.
- Continue normal DD target selection when no defensive condition is active.

### Grand Khavatari — DD (class ID 114)

- Maintain force charges and include charge-consuming attacks in the personal companion's attack queue.
- Use one mutually exclusive totem at a time. Prefer Bison when its low-HP condition is met; otherwise select one learned damage-oriented totem. Enable Fury Fists (222) only with fists equipped and at least 80% HP; disable it at 55% HP. Fortitude (335) is also MP-gated.
- Keep using the class combo order even if hunter-only class-combo settings are disabled; do not register every totem at once.
- Do not take the tank role.

### Dreadnought — DD / Tank (class ID 89)

- Main job: polearm damage, with group control and party protection as a second responsibility.
- Use Provoke (286), the Warlord/Dreadnought area threat skill, when a party member is under attack. This is the class-specific skill missing from the earlier Aggression/Aura-only implementation.
- Prioritize a mage/support party member when selecting which threat to answer.
- If the threat is outside Provoke range, approach it rather than standing still and repeatedly failing the cast.
- Keep Battle Roar (121) active for its max-HP increase and self-recovery, and Fell Swoop (421) active to increase the number of enemies reached by polearm attacks. Maintain Vicious Stance (312), Polearm Accuracy (422) with a polearm equipped, and Fortitude (335) as MP-safe combat toggles (60–70% MP activation, 25% deactivation).
- Prefer learned polearm area attacks (Whirlwind, Thunder Storm, Shock Blast, Earthquake/Rush Impact where available) over the default single-target queue.
- When two or more monsters already threaten the party and are close, use Shock Stomp (452) for crowd control and Howl (116) to reduce their physical attack; do not waste either on a lone distant mob.
- After the threat is redirected or disappears, return to the Dreadnought damage rotation.

## Mage DD professions

- All mage DD professions use the damage role. Their high damage does not make them tanks. Arcane Power (337) is the damage toggle for Archmage, Soultaker, Mystic Muse, Storm Screamer and Dominator. Arcane Agility (338) is enabled only for mage branches that actually learn it (summoners). Both use the same safety thresholds: activate at 85% HP or higher and deactivate at 65% or lower.
- Maintain the existing class attack-combo ordering and learned mage self-enhancements.
- If a monster switches to the mage and a ready Dreadnought can intercept, stop repeating attacks against that monster and yield the threat while keeping distance.
- If no tank can intercept, do not freeze indefinitely: the mage retains its normal self-defense/peel behavior.
- The code identifies mage DD by the server's mage-class property, not by a hard-coded list of four class IDs. This also covers an additional mage DD template without requiring a code change.
- High Five's five main mage DD classes are Archmage, Soultaker, Mystic Muse, Storm Screamer and Dominator. The pinned public L2Hub persona file currently lists four personal mage DD templates (Archmage, Soultaker, Mystic Muse, Storm Screamer); Dominator is not named there yet. The implementation uses the server's mage-class property, so a Dominator personal DD receives the same class-family handling and its learned Arcane toggles.
- Summoner classes keep the existing `PhantomSummoner` lifecycle for their servitors; they are not converted into ordinary nukers.

## Healer and Buffer

### Healer — Cardinal / Eva's Saint / Shillien Saint

- Stay in the original support controller.
- Prioritize critical single-target heals, group heals when useful, resurrection and the available support actions.
- Preserve MP, casting and resurrection coordination; keep distance from melee attackers.
- Never enter the ordinary DD attack rotation.

### Buffer — Hierophant

- Stay in the original support controller.
- Maintain fighter/mage buff sets and refresh missing buffs based on the party's actual class mix.
- Do not switch into the ordinary DD attack rotation while supporting.

## Implementation status

- Implemented in Alpha 0.3.0: Dreadnought Provoke threat handling, mage-to-tank handoff, class-family mage self-buff registration, learned warrior self-buffs, Grand Khavatari totem selection, personal Duelist/Grand Khavatari charge setup, and three attack slots for personal melee DD companions.
- Existing support logic is retained separately.
- Still requires live High Five testing: Provoke aggro transfer, mage handoff timeout/recovery, charge generation and consumption, conditional buff activation, totem switching, and the normal target/mode regressions.

## Explicit limitations

- The current target/hate model observes the monster's current victim; it does not calculate a complete server hate table or predict aggro from future damage.
- Titan's DD/Tank label is implemented as a durable front-line role, not a guaranteed taunt role.
- No LLM call is made in combat. Social personality and dialogue remain separate from tactical decisions.
