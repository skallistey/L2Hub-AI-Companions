package org.l2jmobius.gameserver.managers.phantom;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;

import org.l2jmobius.gameserver.data.xml.ItemData;
import org.l2jmobius.gameserver.entity.actor.Player;
import org.l2jmobius.gameserver.entity.item.ItemTemplate;
import org.l2jmobius.gameserver.entity.item.enums.BodyPart;
import org.l2jmobius.gameserver.entity.item.enums.ItemProcessType;
import org.l2jmobius.gameserver.entity.item.instance.Item;
import org.l2jmobius.gameserver.entity.itemcontainer.Inventory;

/**
 * Safe progression of personal companion equipment.
 * Armor is changed only as a complete High Five armor set. Only exact template-issued
 * instances may be retired; acquired items remain in the bag.
 */
public final class PersonalGearLifecycle
{
    private static final long PARTY_GEAR_AUDIT_INTERVAL_MS = 5000;
    private static final Map<Integer, Long> NEXT_PARTY_AUDIT = new ConcurrentHashMap<>();
    private PersonalGearLifecycle()
    {
    }

    public static void applyTemplateGear(Player companion, PhantomTemplate template, PhantomTemplate.Gear gear)
    {
        if ((companion == null) || (template == null) || !PersonalCompanions.personal(template) || (gear == null))
        {
            return;
        }

        boolean changed = false;
        for (int itemId : gear.items())
        {
            if (itemId <= 0)
            {
                continue;
            }

            final ItemTemplate candidateTemplate = ItemData.getInstance().getTemplate(itemId);
            if (candidateTemplate == null)
            {
                continue;
            }

            // Stage every template armor piece in the native inventory first.
            // The set manager will equip them only after all server-required pieces exist.
            if (isArmorSetPiece(candidateTemplate))
            {
                ensureTemplateItem(companion, itemId);
                continue;
            }

            final SlotChoice choice = chooseSlot(companion, candidateTemplate);
            if ((choice == null) || ((choice.current() != null) && (choice.current().getId() == itemId)))
            {
                continue;
            }

            Item candidate = findUnEquipped(companion, itemId);
            final boolean created = candidate == null;
            if (created)
            {
                candidate = companion.getInventory().addItem(ItemProcessType.REWARD, itemId, 1, companion, null);
            }
            if ((candidate == null) || !candidate.isEquipable())
            {
                if (created && (candidate != null))
                {
                    companion.getInventory().destroyItem(ItemProcessType.DESTROY, candidate, companion, null);
                }
                continue;
            }

            if (created)
            {
                PersonalGearRegistry.markTemplateIssued(candidate, companion);
            }
            if (choice.current() != null)
            {
                companion.getInventory().unEquipItemInSlot(choice.slot());
            }
            companion.getInventory().equipItem(candidate);

            if (!candidate.isEquipped())
            {
                if (choice.current() != null)
                {
                    companion.getInventory().equipItem(choice.current());
                }
                if (created)
                {
                    PersonalGearRegistry.clearTemplateMarker(candidate);
                    companion.getInventory().destroyItem(ItemProcessType.DESTROY, candidate, companion, null);
                }
                continue;
            }

            changed = true;
            final Item old = choice.current();
            if ((old != null) && PersonalGearRegistry.isTemplateIssuedTo(old, companion))
            {
                PersonalGearRegistry.sellTemplateIssued(old, companion);
            }
            // Unmarked acquired/transferred items are deliberately retained in the inventory.
        }

        changed |= PhantomHunterOutfit.equipBetterDrops(companion, false) > 0;
        changed |= PersonalEpicJewelryManager.equipPreferred(companion, template) > 0;
        changed |= PersonalArmorSetManager.equipBestCompleteSet(companion, template) > 0;
        changed |= PersonalArmorSetManager.equipStarterKit(companion, gear) > 0;
        PersonalCompanionTrading.balanceParty(companion);
        if (changed)
        {
            PhantomCompat.refreshExpertisePenalty(companion);
            companion.broadcastUserInfo();
        }
    }

    /** Evaluate a party's equipment periodically, then redistribute only the true surplus. */
    public static void evaluateParty(Player member, long now)
    {
        if ((member == null) || !member.isOnline() || !member.isInParty() || (member.getParty() == null))
        {
            return;
        }
        final int partyKey = System.identityHashCode(member.getParty());
        final long next = NEXT_PARTY_AUDIT.getOrDefault(partyKey, 0L);
        if (now < next)
        {
            return;
        }
        NEXT_PARTY_AUDIT.put(partyKey, now + PARTY_GEAR_AUDIT_INTERVAL_MS);
        PersonalCompanionTrading.balanceParty(member);
    }

    /** Self-equip pass. Every companion runs this before any item is offered to another. */
    public static int evaluateOwnedInventory(Player companion)
    {
        if ((companion == null) || !companion.isOnline() || companion.isDead())
        {
            return 0;
        }
        final PhantomTemplate template = PhantomData.getInstance().getTemplate(companion.getName());
        if (!PersonalCompanions.personal(template))
        {
            return 0;
        }
        int changed = PhantomHunterOutfit.equipBetterDrops(companion, false);
        changed += PersonalEpicJewelryManager.equipPreferred(companion, template);
        changed += PersonalArmorSetManager.equipBestCompleteSet(companion, template);
        if (changed > 0)
        {
            PhantomCompat.refreshExpertisePenalty(companion);
            companion.broadcastUserInfo();
        }
        return changed;
    }

    /** Evaluate weapon/jewelry drops normally, but only change armor through a complete set. */
    public static int equipBetterLoot(Player companion)
    {
        if ((companion == null) || !companion.isOnline())
        {
            return 0;
        }

        final PhantomTemplate template = PhantomData.getInstance().getTemplate(companion.getName());
        if (!PersonalCompanions.personal(template))
        {
            return 0;
        }

        final Set<Integer> previouslyEquippedTemplateItems = new HashSet<>();
        for (Item item : companion.getInventory().getItems())
        {
            if (item.isEquipped() && PersonalGearRegistry.isTemplateIssuedTo(item, companion))
            {
                previouslyEquippedTemplateItems.add(item.getObjectId());
            }
        }

        int changed = PhantomHunterOutfit.equipBetterDrops(companion, false);
        changed += PersonalEpicJewelryManager.equipPreferred(companion, template);
        changed += PersonalArmorSetManager.equipBestCompleteSet(companion, template);
        PersonalCompanionTrading.balanceParty(companion);

        // Retire only template-issued pieces that were actually worn before this evaluation.
        // Incomplete future sets and other staged gear remain in the inventory.
        if (!previouslyEquippedTemplateItems.isEmpty())
        {
            for (Item item : new ArrayList<>(companion.getInventory().getItems()))
            {
                if (previouslyEquippedTemplateItems.contains(item.getObjectId()) && !item.isEquipped() && PersonalGearRegistry.isTemplateIssuedTo(item, companion))
                {
                    PersonalGearRegistry.sellTemplateIssued(item, companion);
                }
            }
        }

        // Do not push GMViewItemList after loot: the client can close the native window
        // without notifying the server, so a server-side refresh would reopen it later.
        return changed;
    }

    private static void ensureTemplateItem(Player companion, int itemId)
    {
        for (Item existing : companion.getInventory().getItems())
        {
            if (existing.getId() == itemId)
            {
                return;
            }
        }

        final Item created = companion.getInventory().addItem(ItemProcessType.REWARD, itemId, 1, companion, null);
        if ((created != null) && created.isEquipable())
        {
            PersonalGearRegistry.markTemplateIssued(created, companion);
        }
        else if (created != null)
        {
            companion.getInventory().destroyItem(ItemProcessType.DESTROY, created, companion, null);
        }
    }

    private static Item findUnEquipped(Player companion, int itemId)
    {
        for (Item existing : companion.getInventory().getItems())
        {
            if ((existing.getId() == itemId) && !existing.isEquipped())
            {
                return existing;
            }
        }
        return null;
    }

    private static boolean isArmorSetPiece(ItemTemplate template)
    {
        if (!template.isArmor() || (template.getBodyPart() == null))
        {
            return false;
        }
        final int slot = BodyPart.getPaperdollIndex(template.getBodyPart());
        return (slot == Inventory.PAPERDOLL_CHEST) || (slot == Inventory.PAPERDOLL_LEGS) ||
            (slot == Inventory.PAPERDOLL_HEAD) || (slot == Inventory.PAPERDOLL_GLOVES) ||
            (slot == Inventory.PAPERDOLL_FEET);
    }

    private static SlotChoice chooseSlot(Player companion, ItemTemplate candidate)
    {
        if (candidate.getBodyPart() == null)
        {
            return null;
        }

        final int[] slots = slotsFor(candidate.getBodyPart());
        if (slots.length == 0)
        {
            return null;
        }

        Item weakest = null;
        int weakestSlot = -1;
        for (int slot : slots)
        {
            final Item worn = companion.getInventory().getPaperdollItem(slot);
            if (worn == null)
            {
                return new SlotChoice(slot, null);
            }
            if ((weakest == null) || weaker(worn, weakest))
            {
                weakest = worn;
                weakestSlot = slot;
            }
        }

        return (weakest != null) && weaker(weakest, candidate) ? new SlotChoice(weakestSlot, weakest) : null;
    }

    private static int[] slotsFor(BodyPart part)
    {
        if (part == BodyPart.NECK)
        {
            return new int[] { Inventory.PAPERDOLL_NECK };
        }
        if ((part == BodyPart.R_EAR) || (part == BodyPart.L_EAR) || (part == BodyPart.LR_EAR))
        {
            return new int[] { Inventory.PAPERDOLL_LEAR, Inventory.PAPERDOLL_REAR };
        }
        if ((part == BodyPart.R_FINGER) || (part == BodyPart.L_FINGER) || (part == BodyPart.LR_FINGER))
        {
            return new int[] { Inventory.PAPERDOLL_LFINGER, Inventory.PAPERDOLL_RFINGER };
        }
        final int slot = BodyPart.getPaperdollIndex(part);
        return slot < 0 ? new int[0] : new int[] { slot };
    }

    private static boolean weaker(Item left, Item right)
    {
        final int leftGrade = left.getTemplate().getCrystalType().getLevel();
        final int rightGrade = right.getTemplate().getCrystalType().getLevel();
        return (leftGrade < rightGrade) || ((leftGrade == rightGrade) && (left.getTemplate().getReferencePrice() < right.getTemplate().getReferencePrice()));
    }

    private static boolean weaker(Item worn, ItemTemplate candidate)
    {
        final int wornGrade = worn.getTemplate().getCrystalType().getLevel();
        final int candidateGrade = candidate.getCrystalType().getLevel();
        return (wornGrade < candidateGrade) || ((wornGrade == candidateGrade) && (worn.getTemplate().getReferencePrice() < candidate.getReferencePrice()));
    }

    private record SlotChoice(int slot, Item current)
    {
    }
}
