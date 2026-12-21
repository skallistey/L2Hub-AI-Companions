# Personal companion inventory runtime verification

Target: L2Hub 1.2.26 / CT 2.6 High Five, installed overlay package.

These checks must be performed in the running game server. CI compilation and JVM verification cannot prove database persistence or live party behavior.

## Inventory UI

1. Summon at least three personal companions so the third and later companions appear in compact `.buddy` rows.
2. Confirm each summoned companion in the owner's party has an Inventory button.
3. Open each window and verify it shows that companion's own items, not the owner's or another companion's inventory.
4. Open the native inventory, close it on the client, then let the companion pick up a ground item; verify the window stays closed. Reopen it manually and verify the latest inventory is shown. The server cannot reliably detect the client's local close action, so inventory changes must not push a new GMViewItemList packet.

## Ground pickup

Run once with server auto-pickup enabled and once disabled:

1. Put a normal item and Adena on the ground near the owner.
2. Use FOLLOW, ASSIST and HUNT modes; confirm a personal companion can pick up nearby loot when not casting/attacking.
3. Use STAY; confirm the companion does not leave its hold point to chase loot.
4. Confirm DropProtection, instance boundaries, GeoEngine and inventory-capacity checks still apply.
5. Confirm pickup does not interrupt an active attack or cast.

## Party item distribution

Use Random selected by the party leader and test a sufficiently large sample (at least 20 ordinary item drops, not just one or two):

1. Kill mobs with the owner and with a personal companion in turn.
2. Record each item's recipient and compare with party members eligible by range and inventory capacity.
3. Separately record Adena recipients.
4. Repeat with one companion, then two companions.
5. Repeat with the server auto-pickup setting enabled and disabled.
6. Confirm Finder's Keepers and By Turn separately after Random is verified.

The JAR audit confirms the native Party Random/By-Turn recipient selection calls `PhantomPartyRules.takesLoot`, and its actual-looter path calls `PhantomPartyRules.looter`. The live test is still necessary to verify that the installed patched class is loaded and that the server's auto-pickup configuration uses this Party path for ordinary items.

## Gear progression and preservation

1. On a fresh companion, verify the no-grade template set is equipped below level 20.
2. Raise the companion to level 20; verify D-grade template gear replaces weaker template-issued gear.
3. Verify the retired template items are converted to Adena at the NPC half-reference-price rate.
4. Put an acquired item and a transferred item into the companion's inventory; repeat the level transition and verify neither is sold or destroyed.
5. Verify a same-grade higher-priced template item replaces a weaker template item, while an unmarked acquired item is retained in the bag if replaced.
6. Put a class-compatible better item (for example, top A-grade mage robe against low A-grade mage robe) into the companion's inventory through loot. Verify it equips automatically; replaced template-issued gear is sold for half reference price, while replaced acquired gear remains in the bag.

## Persistence

1. Pick up both a stackable and a non-stackable item.
2. Dismiss and re-summon the companion; verify item id, object identity, count, enchant and augment.
3. Restart GameServer and allow the companion to restore; verify the same data.
4. Repeat after a level/class transition.
5. Repeat with two companions and confirm their inventories never mix.

Do not treat a successful build as a pass for these live checks. Record any failure with the companion name, mode, item id, server auto-pickup setting and relevant GameServer log lines.
