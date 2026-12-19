# High Five Alpha 0.3.0 — in-game validation plan

All tests must be performed on a separate High Five server copy. Do not test the new combat overlay on the only production server.

## Dreadnought — DD / Tank

- [ ] Personal Dreadnought is in the owner's party and in ASSIST mode.
- [ ] A monster attacks the owner; Dreadnought uses Provoke (286) when the monster is within Provoke range.
- [ ] A monster attacks a mage DD; Dreadnought prioritizes the mage threat and attempts Provoke.
- [ ] Several monsters are attacking party members; Dreadnought uses Provoke (286) rather than repeatedly choosing an ordinary damage target.
- [ ] Once two or more party-threatening monsters are close to Dreadnought, Shock Stomp (452) is used for crowd control and Howl (116) reduces their physical attack.
- [ ] Battle Roar (121) and Fell Swoop (421) are maintained when learned; learned polearm AoE skills are prioritized in the Dreadnought attack queue.
- [ ] War Frenzy (424) is MP-gated (70% on / 25% off); Focus Attack (317) is not enabled in group-farming mode.
- [ ] Revival (181) is used only at 10% HP or lower; Braveheart (440) is used at 30% CP or lower.
- [ ] When Provoke is used, observe nearby neutral monsters: the skill is area-based, so it must not create an unsafe chain-pull at a crowded spot.
- [ ] If Provoke is unavailable or on cooldown, any learned Aggression/Aura of Hate skill is used only when valid.
- [ ] If the threat is outside skill range, Dreadnought approaches instead of standing still and repeatedly failing the cast.
- [ ] Dreadnought returns to its normal damage rotation after party threats are gone.
- [ ] Dreadnought does not pull monsters attacking players outside its party.
- [ ] STAY and LEAD retain their original behavior.

## Mage DD

- [ ] Mage attacks the owner's selected target while no party member is under a special threat.
- [ ] When a monster targets the mage and a ready Dreadnought can intercept, the mage stops repeating attacks against that monster and yields the threat.
- [ ] Mage keeps distance while yielding and resumes its damage rotation after the monster changes target.
- [ ] If Dreadnought fails to take aggro within the handoff window, the mage resumes its own defense instead of freezing indefinitely; retries are rate-limited.
- [ ] Mage does not yield to a Titan that has no usable hate skill.
- [ ] Mage does not yield to a Dreadnought companion in STAY or LEAD, because those modes do not run the party guard.
- [ ] Mage without a ready party tank retains its normal survival/peel behavior and does not freeze indefinitely.
- [ ] All mage DD class families, including an additional mage template not in the current public persona list, receive the mage self-enhancement setup when the skill is learned.
- [ ] Arcane Power (337) activates for the five main mage DD classes at 85% HP or higher and switches off at 65% or lower; Arcane Agility (338) is handled only on mage branches that learn it.
- [ ] Summoner mage companions retain their existing servitor summon, support and buff lifecycle.

## Warrior DD and DD / Tank

### Duelist
- [ ] Duelist uses its class attack combo in the configured order.
- [ ] Personal DD class combos remain enabled even if the hunter-only HunterClassCombos setting is disabled; autonomous hunters keep their own setting.
- [ ] Sonic Focus / charge preparation is enabled for the personal companion even when HunterCombatFixes is false.
- [ ] Learned Duelist Spirit and Eye of Slayer self-buffs are registered and used when valid.
- [ ] Vicious Stance (312) is enabled only during combat at 60% MP or higher and disabled at 25% or lower.

### Titan
- [ ] Titan prioritizes learned Demolition Impact, Rush Impact and Armor Crush with a two-handed sword/blunt; polearm AoE skills are used only if valid for its equipped weapon.
- [ ] Titan uses its class attack skills and does not attempt Dreadnought Provoke if it has not learned it.
- [ ] Battle Roar, Over the Body, Guts, Frenzy and Zealot are registered only when learned; native HP/CP conditions decide when they can activate.
- [ ] Vicious Stance (312) and Fortitude (335) use 60–70% MP activation and switch off at 25%.
- [ ] Titan remains a durable damage dealer and does not replace Dreadnought's actual hate role.
- [ ] Vicious Stance (312) and Fortitude (335) use 60–70% MP activation and switch off at 25%.

### Grand Khavatari
- [ ] Grand Khavatari prepares its force charges and uses charge-consuming attack skills.
- [ ] Only one mutually exclusive totem is queued at a time.
- [ ] Bison Spirit Totem is selected below its HP threshold when learned.
- [ ] Fury Fists (222) is active only with fist weapons and at least 80% HP; it turns off at 55%.
- [ ] Fortitude (335) turns off before MP becomes unsafe.
- [ ] At higher HP, the best available learned damage totem is selected.

## Healer and Buffer

- [ ] Cardinal, Eva's Saint and Shillien Saint do not join the ordinary DD attack rotation.
- [ ] Healers prioritize critical party HP, use group heals when appropriate, resurrect and recharge where available.
- [ ] Hierophant maintains fighter/mage buff sets and refreshes missing buffs without attacking ordinary targets.
- [ ] Support companions keep safe distance from melee attackers and do not cancel their own healing cast unnecessarily.
- [ ] Existing self-buff, rest and MP reserve behavior remains intact.

## Regression and safety

- [ ] No combat tick makes an LLM or network request.
- [ ] No change to autonomous hunter behavior.
- [ ] Owner/party membership and instance boundaries remain respected.
- [ ] A dead, teleporting, sitting or currently casting companion does not start an invalid threat action.
- [ ] No persistent movement/cast loop when a skill is unavailable, out of range or short of MP.
- [ ] Server starts, runs a combat session, shuts down and restarts without new exceptions.
- [ ] Existing .buddy modes ASSIST, FOLLOW, HUNT, STAY and LEAD preserve their intended meanings.

## Support danger regression

- [ ] A monster in ATTACK intention with an AI attack target in the party is detected even if monster.getTarget() is stale.
- [ ] A monster attacking a non-party player does not make the support companion consider its party endangered.
- [ ] Dead monsters are ignored.

## Pass criteria

Every scenario must match the expected role behavior. Any unexpected Provoke, mage freeze, support attack, interference in STAY/LEAD, server exception or change to non-party targets blocks release.


## Personal companion inventory and ground loot (new overlay behavior)

- [ ] Give a personal .buddy an ordinary item and adena; dismiss and summon again; both remain.
- [ ] Repeat after a full game-server restart.
- [ ] Relevel the companion; no personal item or adena is destroyed.
- [ ] Summon an existing companion repeatedly; inventory does not duplicate or disappear.
- [ ] If the right-hand slot is already occupied, rebuild does not issue/equip a replacement starter set.
- [ ] If the right-hand slot is empty, starter gear is issued once and the existing inventory is retained.
- [ ] A personal companion in FOLLOW/ASSIST/HUNT picks up nearby eligible ground items and adena.
- [ ] A personal companion in STAY does not initiate ground-loot pickup and does not move away from its hold position.
- [ ] During attack or casting, pickup does not interrupt combat/casting.
- [ ] At/above the existing inventory-capacity threshold, pickup stops.
- [ ] Protected loot belonging to another player/party remains untouched.
- [ ] Ignored item IDs and items in another instance remain untouched.
- [ ] Unreachable items behind invalid GeoEngine paths are not collected.
- [ ] Autonomous hunters retain their existing pickup behavior.
- [ ] A normal player’s pickup behavior is unchanged.
- [ ] No extra world scan is added to the 200 ms cast pacing loop.

**Important:** these are required live-server checks, not claims that the runtime scenarios have already passed. The first patch intentionally preserves existing equipment instead of trying to identify and replace legacy template-issued item instances.


## Persistent provenance for template-issued companion gear

- [ ] Newly issued template weapon/armor receives a marker stored by item objectId.
- [ ] Marker resolves to the issuing companion character ID, not the player's runtime objectId.
- [ ] Two copies of the same itemId retain independent markers and objectIds.
- [ ] Marker survives companion despawn/spawn and server restart.
- [ ] Existing loot and manually transferred gear receive no template marker.
- [ ] Enchant, augmentation, elemental attributes, count, and ownership remain unchanged.
- [ ] No automatic item deletion/replacement occurs in this implementation step.
