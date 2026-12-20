package org.l2jmobius.gameserver.managers.phantom;

import org.l2jmobius.gameserver.entity.actor.Player;
import org.l2jmobius.gameserver.entity.item.enums.ItemProcessType;
import org.l2jmobius.gameserver.entity.item.instance.Item;

/**
 * Persistent provenance marker for gear issued by a personal companion template.
 *
 * The marker is stored against the item's objectId in the native item_variables
 * table. It deliberately does not delete or replace items; later stages can use
 * this provenance while applying stricter ownership and modification checks.
 */
public final class PersonalGearRegistry
{
    private static final String TEMPLATE_OWNER_KEY = "l2hubPersonalGearTemplateOwner";

    private PersonalGearRegistry()
    {
    }

    public static void markTemplateIssued(Item item, Player companion)
    {
        if ((item == null) || (companion == null))
        {
            return;
        }

        item.getVariables().set(TEMPLATE_OWNER_KEY, companion.getId());
        item.getVariables().storeMe();
    }

    public static boolean isTemplateIssuedTo(Item item, Player companion)
    {
        return (item != null) && (companion != null) &&
            (item.getVariables().getInt(TEMPLATE_OWNER_KEY, 0) == companion.getId());
    }

    public static void clearTemplateMarker(Item item)
    {
        if (item == null)
        {
            return;
        }

        item.getVariables().remove(TEMPLATE_OWNER_KEY);
        item.getVariables().storeMe();
    }

    /** Sells only an exact template-issued item owned by this companion, for the native NPC half-price. */
    public static long sellTemplateIssued(Item item, Player companion)
    {
        if ((item == null) || (companion == null) || !isTemplateIssuedTo(item, companion) || (item.getOwnerId() != companion.getId()))
        {
            return 0;
        }

        final long price = (item.getTemplate().getReferencePrice() / 2L) * item.getCount();
        if (item.isEquipped())
        {
            companion.getInventory().unEquipItemInSlot(item.getLocationSlot());
        }
        if (!companion.destroyItem(ItemProcessType.SELL, item, companion, false))
        {
            return 0;
        }
        if (price > 0)
        {
            PhantomCompat.addAdena(companion, ItemProcessType.SELL, price, companion, false);
        }
        return price;
    }
}
