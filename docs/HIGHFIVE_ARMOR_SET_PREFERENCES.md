# High Five armor-set preference policy

Target: L2Hub 1.3.7 / L2J Mobius CT 2.6 High Five.

The bundled armor TSV and `highfive-jewelry-preferences.tsv` are migration/default sources. On first companion equipment evaluation, the server creates or migrates `.l2hub-web-console/armor-set-preferences.json` to version 2. That live JSON is the editable runtime source and is hot-reloaded; valid version-2 edits are preserved across server restarts. No web request or remote dependency is used in-game.

## Non-negotiable switching rule

- Armor is evaluated as a complete native High Five armor set, using the server's own `ArmorSetData` records and exact item IDs.
- The initial No-grade starter kit is a narrow exception: it is equipped as one template-defined bundle only when the companion has no armor worn. From D-grade onward, armor changes require a complete native High Five set.
- The set's required chest, legs, head, gloves and feet slots are discovered from the server's armor-set data. Full-body sets and sets without a separate legs piece are handled by the data rather than guessed from item names.
- Shields are not part of the mandatory armor-set check; their separate set bonus remains optional.
- A partial set in the bag never causes a paperdoll change. The companion keeps its current set until every required piece of a better set is in its inventory.
- Once complete, the whole set is equipped as one transaction. If any piece fails the native equip check, the previous paperdoll is restored.
- Old pieces are sold only when they carry the persistent template-issued marker for that exact companion. Acquired or transferred equipment stays in the inventory.
- Weapons keep their native upgrade path. Personal companion rings, earrings and necklaces use the shared JSON preference table; ordinary jewelry defaults to grade then native reference price, while every configured epic item outranks ordinary jewelry regardless of grade. Autonomous hunters retain the original behavior.

## Preference table

The TSV has six columns:

`classId | role | armorType | grade | priority | chest-name aliases`

Lower priority number means preferred. An exact class + role row overrides a role row; a role row overrides the generic row. Grades are compared before preference rank, so a complete higher-grade set is considered before a lower-grade one.

The first table version covers the 57 standard craftable High Five armor-set families listed by L2BOH across No-grade, D, C, B, A, S, S80 and S84. It does not treat sealed/masterwork/PvP copies as separate sets; the server's native set IDs determine whether a variant belongs to the same set.

| Grade | Heavy | Light | Robe |
|---|---|---|---|
| No-grade | — | Wooden | Devotion |
| D | Brigandine | Manticore | Mithril |
| C | Full Plate, Composite, Chain Mail | Drake, Theca, Plated Leather, Mithril | Karmian, Demon, Divine |
| B | Doom, Blue Wolf, Avadon, Zubei | Doom, Blue Wolf, Zubei, Avadon | Blue Wolf, Zubei, Avadon, Doom |
| A | Tallum, Majestic, Nightmare, Dark Crystal | Tallum, Majestic, Nightmare, Dark Crystal | Dark Crystal, Nightmare, Majestic, Tallum |
| S | Dynasty, Imperial Crusader | Draconic, Dynasty | Major Arcana, Dynasty |
| S80 | Moirai | Moirai | Moirai |
| S84 | Elegia, Vorpal, Vesper | Elegia, Vorpal, Vesper | Elegia, Vorpal, Vesper |

These are role preferences, not a claim that every set is universally best. The A-grade priorities intentionally differ:
- Physical DD: Tallum is favored for attack speed; Majestic is next for attack/accuracy and stun resistance.
- Titan: Majestic is ranked ahead of Tallum.
- Tank: Dark Crystal is favored for CON and defensive bonuses; Nightmare is next.
- Mage DD: Dark Crystal is ranked ahead of Nightmare for casting speed, movement and defensive value; Nightmare remains a valid complete-set alternative for its M.Atk bonus.
- Healer/buffer: Majestic is favored for MP pool/recovery and stun resistance; light-armor support professions use the Majestic Leather preference.

## Class armor archetypes

The evaluator prevents a complete set of the wrong armor family from being selected:
- Heavy: Duelist, Dreadnought, Phoenix Knight, Hell Knight, Eva's Templar, Shillien Templar, Titan, Maestro, Fortune Seeker.
- Light: Sagittarius, Adventurer, Sword Muse, Wind Rider, Moonlight Sentinel, Spectral Dancer, Grand Khavatari, Ghost Hunter, Ghost Sentinel and Kamael professions.
- Robe: mage DD, summoners, healers and robe-oriented buffers.

The table currently includes explicit A-grade overrides for the four existing physical companions and the mage/support profiles. Other professions use their role + armor-family defaults; the TSV is intentionally editable without Java changes.

## References used for the initial set catalogue

- [L2BOH — High Five armor sets by grade, type and required piece count](https://l2boh.net/en/hf/kraft-sets.html)
- [L2GG — High Five robe armor sets and bonuses](https://www.l2gamerguide.com/lineage2-highfive/robe-armor-sets)
- [L2GG — High Five heavy armor sets and bonuses](https://www.l2gamerguide.com/lineage2-highfive/heavy-armor-sets)
- [L2GG — High Five light armor sets and bonuses](https://www.l2gamerguide.com/lineage2-highfive/light-armor-sets)
- [L2DB — High Five set item IDs and set bonuses](https://l2db.info/high-five/armorsets?grade=a_grade)

The live server's `ArmorSetData` remains authoritative for which exact pieces form a set. The TSV controls preference only; it does not invent set membership.

## Runtime JSON version 2

The generated file contains three readable sections:

- `professions`: all 36 High Five third-profession IDs and their names.
- `preferences`: complete-set armor priorities expanded into explicit profession rows. Each row includes the profession name, armor family, grade, rank and chest-name aliases; lower rank wins within a grade.
- `jewelryPreferences`: each profession has its own ordered ring, earring and necklace epic list. The common ordinary-jewelry catalogue is also written as explicit item IDs and names, ordered by grade and native reference price. Epic names, per-profession priorities and the epic/non-epic marker come from the bundled jewelry TSV rather than Java arrays. The epic rows have higher priority than every ordinary item.

The same JSON rules are used when a companion equips its own loot and when surplus gear is evaluated for another companion. A recipient first equips its own best compatible jewelry; only an item that improves a compatible slot under that recipient's profession rules is eligible for transfer. The same epic ring or earring template cannot occupy both matching slots, while two identical ordinary rings/earrings remain legal.

Edit the JSON in the server's `.l2hub-web-console` directory. Changes are detected automatically (approximately once per second); invalid JSON keeps the last valid in-memory rules. The next server startup also migrates older version-1 files to version 2.
