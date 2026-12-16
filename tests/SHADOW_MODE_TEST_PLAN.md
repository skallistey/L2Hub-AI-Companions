# High Five Alpha 0.2.0 — in-game validation plan

The support-danger correction from Alpha 0.1.0 is retained. Alpha 0.2.0 adds active tank aggro protection; all tests below must be performed on a separate server copy.

## Personal TANK guard

- [ ] A personal `.buddy` with role TANK is in the owner's party and mode ASSIST.
- [ ] A monster attacks the owner; the buddy attempts Aggression or Aura of Hate and the monster switches attention to the buddy.
- [ ] A monster attacks a second party member within the guard radius; the buddy attempts to pull it off that member.
- [ ] A monster attacks a player outside the buddy's party; the buddy does not intervene.
- [ ] In FOLLOW mode, the buddy protects party members but does not start unrelated fights.
- [ ] In HUNT mode, the buddy protects party members before normal target selection.
- [ ] In STAY mode, the buddy does not taunt for remote party members and preserves the stay behavior.
- [ ] In LEAD mode, the buddy's native AutoPlay flow is not interrupted.
- [ ] If neither hate skill is learned, the buddy continues normal behavior without errors.
- [ ] If hate skills are disabled/on cooldown or MP is insufficient, no cast is attempted and the normal AI continues.
- [ ] A dead, teleporting, or currently casting buddy does not start a taunt.
- [ ] Two tank buddies do not cause a persistent cast loop; skill cooldowns and the one-cast-per-think return limit the behavior.

## Regression checks

- [ ] Personal HEALER/BUFFER still heal, buff, resurrect and avoid resting while the party is under attack.
- [ ] Personal MAGE/ARCHER retain existing peel/kiting and target selection.
- [ ] Personal DAMAGE companions retain their normal target selection and attacks.
- [ ] Autonomous hunters retain their existing PhantomTactics.tick() behavior.
- [ ] Owner/party membership and instance checks remain unchanged.
- [ ] Server starts without new warnings or exceptions.
- [ ] Server can shut down and restart cleanly after the test.

## Support danger regression from Alpha 0.1.0

- [ ] A monster in ATTACK intention with an AI attack target in the party is detected even if monster.getTarget() is stale.
- [ ] A monster attacking a non-party player does not make the support companion consider its party endangered.
- [ ] Dead monsters are ignored.

## Pass criteria

Every guard scenario must match the expected behavior. Any unexpected taunt, interference in STAY/LEAD, server exception, or change to non-tank roles blocks release.
