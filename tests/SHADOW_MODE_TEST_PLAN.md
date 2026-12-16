# Shadow-mode validation plan

No scenario in this phase is allowed to change gameplay behavior.

## Build and integration checks

- [ ] Apply the overlay to a clean, freshly prepared L2Hub High Five source tree.
- [ ] Compile the full High Five server with the original build process.
- [ ] Confirm the new class is packaged in the normal server output.
- [ ] Confirm support danger detection uses PhantomHunterOutfit.victimOf().
- [ ] Confirm the generated L2Hub glue check passes after the overlay is incorporated in the source build workflow.

## Runtime observation

- [ ] Personal TANK: a monster attacks the owner; a shadow log records monster, victim, mode, and distance.
- [ ] Personal TANK: a monster attacks another party member; a shadow log records that member.
- [ ] Monster attacks a non-party player; no threat is recorded.
- [ ] No nearby party threat; no shadow log is emitted.
- [ ] STAY mode is explicitly marked futureGuardCandidate=false.
- [ ] Companion is dead, casting, or teleporting; no snapshot is recorded.
- [ ] Owner is teleporting or no longer in the companion's party; no snapshot is recorded.
- [ ] Repeated threat observations are rate-limited to one log line per companion per five seconds.
- [ ] Existing mage/archer peel, target selection, attacks, support actions, and follow behavior remain unchanged.

## Support regression

- [ ] With a monster in ATTACK intention and a valid AI attack target in the party, support danger detection returns true even if monster.getTarget() is stale.
- [ ] A monster targeting a non-party player does not make the support companion consider its party endangered.
- [ ] Dead monsters are ignored.

## Exit criteria for active tank policy

Do not implement active taunt until all applicable checks pass on a real H5 build and shadow logs show correct party membership, mode, target, and distance. Active behavior must then be separately feature-gated and revalidate skill-known, disabled/cooldown, MP, range, cast state, and target immediately before use.
