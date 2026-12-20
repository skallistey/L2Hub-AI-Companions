package org.l2jmobius.gameserver.managers.phantom;

import java.util.ArrayList;

import org.l2jmobius.gameserver.data.xml.ItemData;
import org.l2jmobius.gameserver.entity.actor.Player;
import org.l2jmobius.gameserver.entity.item.ItemTemplate;
import org.l2jmobius.gameserver.entity.item.enums.BodyPart;
import org.l2jmobius.gameserver.entity.item.enums.ItemProcessType;
import org.l2jmobius.gameserver.entity.item.instance.Item;
import org.l2jmobius.gameserver.entity.itemcontainer.Inventory;

/**
 * Safe progression of personal companion template equipment.
 * Only exact template-issued instances may be retired; acquired items remain in the bag.
 */
public final class PersonalGearLifecycle
{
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

            final SlotChoice choice = chooseSlot(companion, candidateTemplate);
            if ((choice == null) || ((choice.current() != null) && (choice.current().getId() == itemId)))
            {
                continue;
            }

            Item candidate = null;
            for (Item existing : companion.getInventory().getItems())
            {
                if ((existing.getId() == itemId) && !existing.isEquipped())
                {
                    candidate = existing;
                    break;
                }
            }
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

        if (changed)
        {
            PhantomCompat.refreshExpertisePenalty(companion);
            companion.broadcastUserInfo();
            PersonalCompanionInventoryUi.refresh(companion);
        }
    }

    /** Equips a better compatible loot item and sells only the replaced template-issued gear. */
    public static int equipBetterLoot(Player companion)
    {
        if ((companion == null) || !companion.isOnline())
        {
            return 0;
        }

        final int changed = PhantomHunterOutfit.equipBetterDrops(companion);
        if (changed > 0)
        {
            for (Item item : new ArrayList<>(companion.getInventory().getItems()))
            {
                if (!item.isEquipped() && PersonalGearRegistry.isTemplateIssuedTo(item, companion))
                {
                    PersonalGearRegistry.sellTemplateIssued(item, companion);
                }
            }
        }
        PersonalCompanionInventoryUi.refresh(companion);
        return changed;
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
