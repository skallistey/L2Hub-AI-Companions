# High Five profession ability to skill ID mapping

## Source of truth

The repository-root `skillname-e_id.txt` is the source export used for this mapping. Its columns are `id`, `level`, `name`, `description`, `desc_add1`, and `desc_add2`.

The mapping catalog is implemented in:

`brains/highfive/src/main/java/org/l2jmobius/gameserver/ai/companions/brains/HighFiveSkillCatalog.java`

## Verification performed

- Every candidate pair in the Java catalog was checked against the skill export by both numeric ID and exact skill name.
- 200 candidate references were checked, covering 172 distinct skill IDs.
- No candidate ID/name pair was absent from the export.
- The Java smoke tests require every symbolic `Ability` to have an explicit classification.
- The CI compile uses Java 17, `-Xlint:all -Werror`, then runs the tactical smoke tests.

## Selected confirmed mappings

| Profession ability | High Five skill ID candidates |
|---|---|
| Single-target hate | 28 Aggression; 979 Aggression; 286 Provoke |
| Area hate | 18 Aura of Hate; 980 Hate Aura |
| Shield control | 92 Shield Stun; 352 Shield Bash; 353 Shield Slam |
| Polearm area attacks | 36 Whirlwind; 48 Thunder Storm; 347 Earthquake; 361 Shock Blast; 452 Shock Stomp |
| Dreadnought control | 116 Howl; 452 Shock Stomp; 286 Provoke |
| Titan defence | 139 Guts; 176 Frenzy; 420 Zealot |
| Grand Khavatari | 222 Fury Fists; 292 Bison Spirit Totem; 282 Puma Spirit Totem; 425 Hawk Spirit Totem |
| Duelist sonic attacks | 5 Double Sonic Slash; 6 Sonic Blaster; 7 Sonic Storm; 9 Sonic Buster; 261 Triple Sonic Slash; 345 Sonic Rage |
| Mage toggles | 337 Arcane Power; 338 Arcane Agility |
| Heals | 1011 Heal; 1217 Greater Heal; 1401 Major Heal; 1027 Group Heal; 1219 Greater Group Heal; 1402 Major Group Heal |
| Resurrection / cleanse | 1016 Resurrection; 1254 Mass Resurrection; 1018 Purify; 1409 Cleanse; 1510 Soul Cleanse |
| Servitor support | 1127 Servitor Heal; 1126 Servitor Recharge; 1139 Servitor Magic Shield; 1140 Servitor Physical Shield; 1141 Servitor Haste |
| Dwarf | 254 Spoil; 42 Sweeper; 444 Sweeper Festival |
| Songs / dances | IDs 264-270, 304-311, 349, 363-367 and 437 as listed in the catalog |

The complete candidate list, exact names, and notes are maintained in the Java catalog to avoid duplicating a second hand-edited source.

## Important runtime rules

A name/ID match only confirms that the skill exists in the supplied export. It does **not** prove that every class can learn it or that it is currently usable. The runtime adapter must:

1. Resolve the candidate against the companion's actual learned skill collection and class skill tree.
2. Check skill level, reuse, disabled state, abnormal effects and server-side conditions.
3. Check weapon type, target type, distance, line of sight and party safety.
4. Select only one mutually exclusive stance/totem/song/dance where applicable.
5. Keep native actions such as basic attack and servitor attack commands separate from castable skill IDs.
6. Leave class-specific abilities marked for review until their exact class-tree availability is verified.

This is a standalone mapping layer. It does not alter L2Hub classes, GameServer.jar, character data, or runtime behavior.
