package org.l2jmobius.gameserver.managers.phantom;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import org.l2jmobius.gameserver.entity.World;
import org.l2jmobius.gameserver.entity.actor.Player;
import org.l2jmobius.gameserver.entity.item.instance.Item;
import org.l2jmobius.gameserver.network.serverpackets.GMViewItemList;

/** Owner-only access to a companion inventory through the native High Five item-list window. */
public final class PersonalCompanionInventoryUi
{
    private static final ConcurrentMap<Integer, String> OPEN = new ConcurrentHashMap<>();

    private PersonalCompanionInventoryUi()
    {
    }

    public static boolean isNativeInventoryAction(String action)
    {
        return (action != null) && ("inventory".equalsIgnoreCase(action) || action.toLowerCase().startsWith("inv"));
    }

    public static String open(Player owner, String templateName)
    {
        final PhantomTemplate template = resolveTemplate(owner, templateName);
        if (template == null)
        {
            return "Не удалось открыть инвентарь: напарник не найден или доступ запрещён.";
        }
        if (!PhantomCompanionManager.getInstance().isPartiedWith(owner, template))
        {
            return "Напарник должен быть призван и находиться с тобой в пати.";
        }

        final Player companion = PhantomManager.getInstance().getPhantom(template);
        if (companion == null)
        {
            return "Напарник сейчас не загружен. Позови его и повтори.";
        }

        OPEN.put(owner.getObjectId(), template.getName());
        // Build the standard High Five view packet from the companion and deliver it to the owner.
        owner.sendPacket(new GMViewItemList(companion));
        return null;
    }

    /** Refreshes the native owner window after a server-side inventory change. */
    public static void refresh(Player companion)
    {
        if (companion == null)
        {
            return;
        }

        final PhantomCompanionManager manager = PhantomCompanionManager.getInstance();
        for (var entry : OPEN.entrySet())
        {
            if (!entry.getValue().equalsIgnoreCase(companion.getName()))
            {
                continue;
            }

            final Player owner = World.getPlayer(entry.getKey());
            final PhantomTemplate template = owner == null ? null : resolveTemplate(owner, entry.getValue());
            if ((owner == null) || !owner.isOnline() || (template == null) || !manager.isPartiedWith(owner, template))
            {
                OPEN.remove(entry.getKey(), entry.getValue());
                continue;
            }

            owner.sendPacket(new GMViewItemList(companion));
        }
    }

    /** Revalidates ownership and item identity before an optional server-side equip toggle. */
    public static String handle(Player owner, String action, String key)
    {
        if ("invback".equalsIgnoreCase(action))
        {
            OPEN.remove(owner.getObjectId());
            return null;
        }
        if (!"invtoggle".equalsIgnoreCase(action))
        {
            return "Неизвестное действие инвентаря.";
        }

        final Companion companion = resolve(owner);
        if (companion == null)
        {
            OPEN.remove(owner.getObjectId());
            return "Доступ к инвентарю потерян. Открой .buddy заново.";
        }

        final int objectId;
        try
        {
            objectId = Integer.parseInt(key);
        }
        catch (Exception e)
        {
            return "Предмет не найден.";
        }

        final Item item = companion.player().getInventory().getItemByObjectId(objectId);
        if ((item == null) || (item.getOwnerId() != companion.player().getId()))
        {
            return "Предмет уже перемещён или больше не принадлежит напарнику.";
        }
        if (!item.isEquipable() || !companion.player().getInventory().canManipulateWithItemId(item.getId()))
        {
            return "Этот предмет нельзя надеть или снять сейчас.";
        }
        if (!item.getTemplate().checkCondition(companion.player(), companion.player(), true))
        {
            return "Условия экипировки для этого предмета не выполнены.";
        }

        companion.player().useEquippableItem(item, false);
        owner.sendPacket(new GMViewItemList(companion.player()));
        return null;
    }

    /** No custom HTML inventory is generated; the client renders GMViewItemList natively. */
    public static String render(Player owner, String bypass)
    {
        return null;
    }

    private static Companion resolve(Player owner)
    {
        final String name = OPEN.get(owner.getObjectId());
        final PhantomTemplate template = resolveTemplate(owner, name);
        if ((template == null) || !PhantomCompanionManager.getInstance().isPartiedWith(owner, template))
        {
            return null;
        }
        final Player phantom = PhantomManager.getInstance().getPhantom(template);
        return phantom == null ? null : new Companion(template, phantom);
    }

    private static PhantomTemplate resolveTemplate(Player owner, String name)
    {
        if ((name == null) || name.isBlank())
        {
            return null;
        }
        final PhantomTemplate template = PhantomData.getInstance().getTemplate(name);
        if ((template == null) || !PersonalCompanions.personal(template) || !PhantomCompanionManager.getInstance().isOwner(owner, template))
        {
            return null;
        }
        return template;
    }

    private record Companion(PhantomTemplate template, Player player)
    {
    }
}
