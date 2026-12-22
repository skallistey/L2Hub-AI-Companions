package org.l2jmobius.gameserver.managers.phantom;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.l2jmobius.gameserver.entity.actor.Player;
import org.l2jmobius.gameserver.entity.item.enums.ItemProcessType;
import org.l2jmobius.gameserver.entity.item.instance.Item;

/** Strict, owner-only sale policy for personal companion junk. */
public final class PersonalCompanionJunkSale
{
    private PersonalCompanionJunkSale()
    {
    }

    /** Sells only approved junk to the NPC-equivalent half reference price. */
    public static String sell(Player owner, String templateName)
    {
        final PhantomTemplate template = PhantomData.getInstance().getTemplate(templateName);
        if ((template == null) || !PersonalCompanions.personal(template)
            || !PhantomCompanionManager.getInstance().isOwner(owner, template)
            || !PhantomCompanionManager.getInstance().isPartiedWith(owner, template))
        {
            return "Продажа отменена: напарник не найден или доступ запрещён.";
        }

        final Player companion = PhantomManager.getInstance().getPhantom(template);
        if (companion == null)
        {
            return "Напарник не загружен.";
        }

        final boolean archer = isArcher(companion.getPlayerClass().getId());
        long earned = 0;
        int sold = 0;
        for (Item item : new ArrayList<>(companion.getInventory().getItems()))
        {
            if (!isApproved(item, archer))
            {
                continue;
            }

            final long unitPrice = item.getTemplate().getReferencePrice() / 2L;
            final long value;
            try
            {
                value = Math.multiplyExact(unitPrice, item.getCount());
            }
            catch (ArithmeticException e)
            {
                continue;
            }
            if ((value <= 0) || !item.getTemplate().isSellable())
            {
                continue;
            }

            if (item.isEquipped())
            {
                companion.getInventory().unEquipItemInSlot(item.getLocationSlot());
            }
            if (companion.destroyItem(ItemProcessType.SELL, item, companion, false))
            {
                PhantomCompat.addAdena(companion, ItemProcessType.SELL, value, companion, false);
                earned += value;
                sold++;
            }
        }

        return sold == 0 ? "Мусора для продажи нет." :
            "Продано предметов: " + sold + ". Выручка: " + earned + " адены.";
    }

    private static boolean isApproved(Item item, boolean archer)
    {
        if ((item == null) || item.isEquipped() || item.isQuestItem() || !item.getTemplate().isSellable()
            || (item.getTemplate().getReferencePrice() <= 0) || (item.getId() == 57))
        {
            return false;
        }

        final String name = item.getName().toLowerCase(Locale.ROOT);
        if (name.contains("recipe") || name.contains("кристалл") || name.contains("crystal")
            || name.contains("ore") || name.contains("руда") || name.contains("leather")
            || name.contains("кожа") || name.contains("bone") || name.contains("кость")
            || name.contains("thread") || name.contains("нить") || name.contains("coal")
            || name.contains("уголь") || name.contains("charcoal") || name.contains("жаргон")
            || name.contains("fiber") || name.contains("волокно") || name.contains("ingot")
            || name.contains("слиток") || name.contains("gemstone") || name.contains("камень"))
        {
            return false;
        }

        if (name.contains("arrow") || name.contains("bolt") || name.contains("стрел") || name.contains("болт"))
        {
            return !archer;
        }
        if (name.contains("scroll of escape") || name.contains("scroll of teleport")
            || name.contains("свиток телепорта") || name.contains("свиток возвращения"))
        {
            return true;
        }

        // Parts are the only crafting-family items approved for sale. Other resources remain untouched.
        return (name.contains(" part") || name.endsWith("part") || name.contains(" piece") || name.endsWith("piece")
            || name.contains("часть") || name.contains("кусок")) && !name.contains("recipe");
    }

    private static boolean isArcher(int classId)
    {
        return switch (classId)
        {
            case 9, 24, 37, 92, 102, 109 -> true;
            default -> false;
        };
    }
}
