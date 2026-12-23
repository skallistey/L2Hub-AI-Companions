package org.l2jmobius.gameserver.managers.phantom;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import org.l2jmobius.gameserver.entity.actor.Player;

/**
 * Replenishes personal companion consumables only through the live GM Shop Multisell.
 * No direct item grants or synthetic Adena deductions are permitted here.
 */
final class PersonalCompanionConsumableEconomy
{
    private static final long SHOT_LOW = 300;
    private static final long SHOT_TARGET = 3000;
    private static final long POTION_LOW = 10;
    private static final long POTION_TARGET = 100;
    private static final ConcurrentMap<String, Boolean> PENDING_RESTOCKS = new ConcurrentHashMap<>();

    private PersonalCompanionConsumableEconomy()
    {
    }

    static boolean replenish(Player player, int shotItemId, long now)
    {
        if (player == null)
        {
            return false;
        }

        if (shotItemId > 0)
        {
            topUp(player, shotItemId, SHOT_LOW, SHOT_TARGET);
        }
        topUp(player, PersonalCompanions.HP, POTION_LOW, POTION_TARGET);
        topUp(player, PersonalCompanions.MP, POTION_LOW, POTION_TARGET);
        return (shotItemId > 0) && (count(player, shotItemId) > 0);
    }

    private static void topUp(Player player, int itemId, long low, long target)
    {
        if (itemId <= 0)
        {
            return;
        }
        final String key = player.getObjectId() + ":" + itemId;
        final long current = count(player, itemId);
        if (current <= low)
        {
            PENDING_RESTOCKS.put(key, Boolean.TRUE);
        }
        if (!PENDING_RESTOCKS.containsKey(key))
        {
            return;
        }
        if (current >= target)
        {
            PENDING_RESTOCKS.remove(key);
            return;
        }

        final PersonalCompanionLiveShop.Offer offer = PersonalCompanionLiveShop.find(itemId);
        if (offer == null)
        {
            PENDING_RESTOCKS.remove(key);
            notifyParty(player, "В GM Shop нет предложения для предмета ID " + itemId + "; напарник не получил бесплатные предметы.");
            return;
        }

        final long missing = Math.max(0, target - current);
        final long requiredPacks = (missing + offer.productCount() - 1) / offer.productCount();
        final long packs = Math.min(requiredPacks, PersonalCompanionLiveShop.maxPacks());
        if (packs <= 0)
        {
            return;
        }

        final PersonalCompanionLiveShop.PurchaseResult result = PersonalCompanionLiveShop.buy(player, itemId, packs);
        if (!result.success())
        {
            notifyParty(player, "Не удалось купить расходники для " + player.getName() + ": " + result.message());
            return;
        }
        if (count(player, itemId) >= target)
        {
            PENDING_RESTOCKS.remove(key);
        }
    }

    private static long count(Player player, int itemId)
    {
        return player.getInventory().getInventoryItemCount(itemId, -1);
    }

    private static void notifyParty(Player player, String message)
    {
        if ((player.getParty() != null) && (player.getParty().getMembers() != null))
        {
            for (Player member : player.getParty().getMembers())
            {
                if ((member != null) && (member != player))
                {
                    member.sendMessage(message);
                }
            }
        }
        else
        {
            player.sendMessage(message);
        }
    }
}
