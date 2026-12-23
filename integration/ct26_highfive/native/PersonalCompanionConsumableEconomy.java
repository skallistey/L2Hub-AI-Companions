package org.l2jmobius.gameserver.managers.phantom;

import org.l2jmobius.gameserver.entity.actor.Player;

/**
 * Automatic companion consumable purchases are paused until they can use the
 * native High Five multisell transaction. Never debit Adena and grant products
 * directly from this class.
 */
final class PersonalCompanionConsumableEconomy
{
    private PersonalCompanionConsumableEconomy()
    {
    }

    static boolean replenish(Player player, int shotItemId, long now)
    {
        return false;
    }
}
