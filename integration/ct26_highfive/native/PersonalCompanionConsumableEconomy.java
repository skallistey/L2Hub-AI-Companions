package org.l2jmobius.gameserver.managers.phantom;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.l2jmobius.gameserver.entity.actor.Player;
import org.l2jmobius.gameserver.entity.item.enums.ItemProcessType;

/**
 * Personal companions replenish shots and HP/MP potions with their own Adena.
 * Prices are read from the live GM Shop multisell catalog (NPC 50010), not item reference prices.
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

	/**
	 * @return true if at least one purchase completed
	 */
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
			(player.getInventory().getInventoryItemCount(PersonalCompanions.MP, -1) > 0) ? PersonalCompanions.MP : 0, 50);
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

		final long amount = target - have;
		if (amount <= 0)
		{
			return false;
		}

		// This is the direct Adena price from NPC 50010's active multisell lists.
		// No item reference-price fallback and no Coin of Luck conversion are allowed here.
		final long unitPrice = HunterShopPrices.personalConsumablePrice(itemId);
		if (unitPrice <= 0)
		{
			notifyOnce(player, itemId, now, "не могу купить " + label + ": этой позиции нет в GM Shop за адену.");
			return false;
		}

		final long total;
		try
		{
			total = Math.multiplyExact(unitPrice, amount);
		}
		catch (ArithmeticException e)
		{
			notifyOnce(player, itemId, now, "не могу рассчитать стоимость закупки " + label + ".");
			return false;
		}

		final long cash = player.getAdena();
		if (cash < total)
		{
			notifyOnce(player, itemId, now, "не хватает адены на " + label + ": нужно " + total + ", у меня " + cash + ".");
			return false;
		}

		if (!PhantomCompat.reduceAdena(player, ItemProcessType.BUY, total, player, false))
		{
			notifyOnce(player, itemId, now, "не хватает адены на " + label + ": нужно " + total + ".");
			return false;
		}

		if (PhantomCompat.addItem(player, ItemProcessType.BUY, itemId, amount, player) == null)
		{
			// A full inventory must never consume the companion's Adena.
			PhantomCompat.addAdena(player, ItemProcessType.COMPENSATE, total, player, false);
			notifyOnce(player, itemId, now, "не могу купить " + label + ": инвентарь переполнен, адена возвращена.");
			return false;
		}

		NEXT_NOTICE.remove(noticeKey(player, itemId));
		return true;
	}

	private static void notifyOnce(Player player, int itemId, long now, String message)
	{
		// The initial configure/refill can run before the buddy joins the owner's party.
		// Do not consume the notice cooldown until party chat can actually deliver the message.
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
