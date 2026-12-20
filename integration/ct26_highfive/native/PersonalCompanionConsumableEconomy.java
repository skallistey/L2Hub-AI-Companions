package org.l2jmobius.gameserver.managers.phantom;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.l2jmobius.gameserver.entity.actor.Player;

/**
 * Personal companions replenish their own consumables from the live High Five GM Shop.
 * Hunters and Reapers are intentionally excluded.
 */
final class PersonalCompanionConsumableEconomy
{
    private static final int SHOT_LOW_WATER = 300;
    private static final int SHOT_TARGET = 3000;
    private static final int POTION_LOW_WATER = 10;
    private static final int POTION_TARGET = 100;
    private static final long CHECK_INTERVAL_MS = 15000;
    private static final long NOTICE_INTERVAL_MS = 300000;

    private static final Map<Integer, Long> NEXT_CHECK = new ConcurrentHashMap<>();
    private static final Map<Long, Long> NEXT_NOTICE = new ConcurrentHashMap<>();

    private PersonalCompanionConsumableEconomy()
    {
    }

    static boolean replenish(Player player, int shotItemId, long now)
    {
        if ((player == null) || !PersonalCompanions.owned(player) || player.isDead() || player.isTeleporting())
        {
            return false;
        }

        final int objectId = player.getObjectId();
        if (now < NEXT_CHECK.getOrDefault(objectId, 0L))
        {
            return false;
        }
        NEXT_CHECK.put(objectId, now + CHECK_INTERVAL_MS);

        boolean purchased = false;
        if (shotItemId > 0)
        {
            purchased |= buyToTarget(player, shotItemId, SHOT_LOW_WATER, SHOT_TARGET, "соски", now);
        }
        purchased |= buyToTarget(player, PersonalCompanions.HP, POTION_LOW_WATER, POTION_TARGET, "HP-банки", now);
        purchased |= buyToTarget(player, PersonalCompanions.MP, POTION_LOW_WATER, POTION_TARGET, "MP-банки", now);
        PhantomCompat.setAutoMana(player,
            player.getInventory().getInventoryItemCount(PersonalCompanions.MP, -1) > 0 ? PersonalCompanions.MP : 0, 50);
        return purchased;
    }

    private static boolean buyToTarget(Player player, int itemId, int lowWater, int target, String label, long now)
    {
        if (itemId <= 0)
        {
            return false;
        }

        final long have = player.getInventory().getInventoryItemCount(itemId, -1);
        if (have > lowWater)
        {
            return false;
        }

        final long requested = target - have;
        if (requested <= 0)
        {
            return false;
        }

        final PersonalCompanionLiveShop.Offer offer = PersonalCompanionLiveShop.find(itemId);
        if (offer == null)
        {
            notifyOnce(player, itemId, now, "не могу купить " + label + ": этой позиции нет в действующем GM Shop за адену.");
            return false;
        }

        final long exchanges = (requested + offer.productCount() - 1) / offer.productCount();
        final long outputCount;
        final long totalAdena;
        try
        {
            outputCount = Math.multiplyExact(exchanges, offer.productCount());
            totalAdena = Math.multiplyExact(exchanges, offer.adenaCount());
        }
        catch (ArithmeticException e)
        {
            notifyOnce(player, itemId, now, "не могу рассчитать стоимость закупки " + label + ".");
            return false;
        }

        final long cash = player.getAdena();
        if (cash < totalAdena)
        {
            notifyOnce(player, itemId, now, "не хватает адены на " + label + ": нужно " + totalAdena + ", у меня " + cash + ".");
            return false;
        }

        if (!PersonalCompanionLiveShop.canReceive(player, itemId, outputCount))
        {
            notifyOnce(player, itemId, now, "не могу купить " + label + ": инвентарь переполнен или превышен лимит веса.");
            return false;
        }

        if (!PhantomCompat.reduceAdena(player, org.l2jmobius.gameserver.entity.item.enums.ItemProcessType.BUY,
            totalAdena, player, false))
        {
            notifyOnce(player, itemId, now, "не хватает адены на " + label + ": нужно " + totalAdena + ".");
            return false;
        }

        if (PhantomCompat.addItem(player, org.l2jmobius.gameserver.entity.item.enums.ItemProcessType.BUY,
            itemId, outputCount, player) == null)
        {
            PhantomCompat.addAdena(player, org.l2jmobius.gameserver.entity.item.enums.ItemProcessType.COMPENSATE,
                totalAdena, player, false);
            notifyOnce(player, itemId, now, "не могу купить " + label + ": сервер не добавил предмет, адена возвращена.");
            return false;
        }

        NEXT_NOTICE.remove(noticeKey(player, itemId));
        return true;
    }

    private static void notifyOnce(Player player, int itemId, long now, String message)
    {
        if (!player.isInParty())
        {
            return;
        }
        final long key = noticeKey(player, itemId);
        final long next = NEXT_NOTICE.getOrDefault(key, 0L);
        if (now >= next)
        {
            NEXT_NOTICE.put(key, now + NOTICE_INTERVAL_MS);
            PhantomCompanionManager.partySay(player, message);
        }
    }

    private static long noticeKey(Player player, int itemId)
    {
        return (((long) player.getObjectId()) << 32) | (itemId & 0xffffffffL);
    }
}
