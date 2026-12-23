package org.l2jmobius.gameserver.managers.phantom;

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
        final long current = count(player, itemId);
        if (current > low)
        {
            return;
        }

        final PersonalCompanionLiveShop.Offer offer = PersonalCompanionLiveShop.find(itemId);
        if (offer == null)
        {
            notifyParty(player, "В GM Shop нет предложения для предмета ID " + itemId + "; напарник не получил бесплатные предметы.");
            return;
        }

        final long missing = Math.max(0, target - current);
        final long packs = (missing + offer.productCount() - 1) / offer.productCount();
        if (packs <= 0)
        {
            return;
        }

        final PersonalCompanionLiveShop.PurchaseResult result = PersonalCompanionLiveShop.buy(player, itemId, packs);
        if (!result.success())
        {
            notifyParty(player, "Не удалось купить расходники для " + player.getName() + ": " + result.message());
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
