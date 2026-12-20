# Personal companion inventory — implementation contract

Target: L2Hub 1.2.26 / L2J Mobius CT 2.6 High Five.

This document separates existing server behavior from the next implementation stages. The native Mobius Player inventory remains the single source of truth; no parallel item database is introduced.

## User requirements

1. Every summoned personal companion in its owner's party must have an Inventory action in `.buddy`, including compact rows after the first two full UI blocks.
2. Normal item drops and Adena must follow the party leader's native High Five loot distribution mode. Ground pickup is a separate path and must not be mistaken for party drop assignment.
3. Personal companions may use the existing safe ground-pickup routine when their mode allows movement. STAY must not leave its hold position to loot.
4. Template gear progression is retained: the starter no-grade set is the level 1–19 baseline; the level-20 transition may replace it with the D-grade template set. This is a managed equipment transition, not an inventory wipe.
5. When a better eligible item is acquired, the companion may equip it only after a class/role/slot suitability comparison. Replaced template-issued equipment is sold to an NPC-equivalent flow and converted to Adena; it is never silently destroyed. Looted, traded, crafted, modified, or otherwise player-owned items are not eligible for automatic sale.
6. The native character inventory and item rows must survive pickup, despawn/re-summon, and server restart.
7. Dynamic inventory policy is an extensible rules layer. Its exact allow/keep/use/sell/trade rules remain intentionally unset until the owner specifies them.

## Provenance and gear lifecycle

PersonalGearRegistry stores a persistent marker on each exact item instance using item_variables, keyed by item objectId and companion character id. The marker is provenance only; it does not authorize deletion by itemId.

A gear transition must:
- inspect the desired template gear for the companion's current level and class;
- inspect the currently equipped item in the corresponding paperdoll slot;
- compare suitability and quality using an explicit policy (class/weapon/armor type, slot compatibility, crystal grade, grade tier, and relevant item stats; reference price is only a tie-breaker);
- keep the current item when the candidate is not demonstrably better;
- equip a better candidate only after normal Mobius equip/condition checks;
- retire only an item marked as template-issued to this exact companion;
- settle retired template gear through NPC sale semantics (ItemProcessType.SELL, half reference price, Adena credit);
- never sell or destroy an unmarked item as part of automatic gear progression.

The 1–19 no-grade to level-20 D-grade transition remains the baseline progression. A new progression step must not reset the rest of the bag, consumables, loot, or user-transferred items.

## Loot paths that must remain distinct

### Mob drop distribution
The native Party distribution chooses the recipient for ordinary drops. The party leader's setting (Finder's Keepers, Random, By Turn, Spoil) must remain authoritative. Adena is a separate native distribution path. The current 0.5.2 patch changes PhantomPartyRules.takesLoot; that alone is not proof that every ordinary item-drop call site uses the rule. The High Five GameServer.jar bytecode audit (audit_party_loot_bytecode.py) records every class/method that references PhantomPartyRules before changing the hook again.

### Ground pickup
PhantomCompanionManager.pickUp() is the existing ground-item routine. It must retain DropProtection, ignored item ids, instance and GeoEngine checks, the inventory capacity guard, and native doPickupItem(). It should be called for personal companions only in FOLLOW/ASSIST/HUNT/LEAD-like movement modes, never as a second independent world scan. In combat, attack/cast priority is preserved.

### Server auto-pickup setting
The server's auto-pickup configuration may change whether a drop is placed on the ground or inserted directly into an inventory. The companion overlay must not emulate or bypass that global setting. Tests must cover both server auto-pickup enabled and disabled.

## Persistence contract

The persistent identity is the companion's character id/objectId, not its display name. Use the native Player load/store/despawn lifecycle and item persistence.

Required runtime checks:
1. Pick up a stackable item and a non-stackable item; verify owner id, object id, count, enchant and augment remain correct.
2. Repeat after despawn and re-summon.
3. Repeat after a full GameServer restart and automatic phantom restore.
4. Repeat after a level transition and class progression.
5. Verify two companions retain separate inventories.
6. Verify a full inventory blocks pickup without deleting or redirecting existing items.

## Current automatic equipment behavior

The first automatic gear-upgrade path reuses the High Five hunter's established better-drop checks for personal companions: expertise grade, matching paperdoll slot/body part, compatible weapon/armor type, magic-weapon parity, and reference-price comparison. It runs after a ground pickup and after native Party auto-loot has delivered an item.

When a better item replaces template-issued gear, only that exact marked template item is sold for NPC half-reference price and Adena is credited to the companion. If the replaced item was acquired or transferred and has no template-issued marker, it remains in the companion's inventory. The native inventory window is refreshed after the change.

This is a conservative baseline, not the final gear policy. Set bonuses, detailed class/role preferences, item priorities and any sale/keep exceptions remain open for the owner's later rules.

## Dynamic inventory policy boundary

The policy engine will be event-driven and separate from the combat tick. It receives a snapshot of the native inventory and emits explicit decisions such as KEEP, USE, EQUIP, SELL_TEMPLATE_GEAR, OFFER_TO_OWNER, or IGNORE. Every action revalidates exact item objectId, current owner, count, lock/trade state, and current equipment before execution.

No automatic use, sale, transfer, crafting, enchantment, or destruction of acquired items is enabled by this design document. Those rules are to be supplied and approved separately before implementation.
