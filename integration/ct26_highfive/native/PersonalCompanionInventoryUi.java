package org.l2jmobius.gameserver.managers.phantom;

import java.util.Collection;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import org.l2jmobius.gameserver.entity.actor.Player;
import org.l2jmobius.gameserver.entity.item.instance.Item;

/**
 * Owner-only inventory screen for an active personal companion.
 * Initial rollout is deliberately non-destructive: inspect items and equip/unequip only; no item destruction or transfer.
 */
public final class PersonalCompanionInventoryUi
{
    private static final ConcurrentMap<Integer, String> OPEN = new ConcurrentHashMap<>();
    private static final int MAX_ITEMS = 24;
    private static final String BUTTON = "<button value=\"%s\" action=\"%s %s %s\" width=90 height=21 back=\"" + PhantomCompat.BUTTON_BACK + "\" fore=\"" + PhantomCompat.BUTTON_FORE + "\">";

    private PersonalCompanionInventoryUi()
    {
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
        if (PhantomManager.getInstance().getPhantom(template) == null)
        {
            return "Напарник сейчас не загружен. Позови его и повтори.";
        }
        OPEN.put(owner.getObjectId(), template.getName());
        return null;
    }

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

        // Use the same Player equip toggle used by the native UseItem packet.
        companion.player().useEquippableItem(item, false);
        return null;
    }

    public static String render(Player owner, String bypass)
    {
        final Companion companion = resolve(owner);
        if (companion == null)
        {
            OPEN.remove(owner.getObjectId());
            return null;
        }

        final Player phantom = companion.player();
        final StringBuilder html = new StringBuilder(4096);
        html.append("<table width=280><tr><td width=280><font color=LEVEL>")
            .append(escape(phantom.getName())).append("</font> — ")
            .append(PhantomUi.className(phantom)).append("</td></tr></table><br>");
        html.append("<table width=280><tr><td><font color=B09878>Экипировка</font></td></tr>");
        int equipped = 0;
        for (Item item : phantom.getInventory().getItems())
        {
            if (item.isEquipped())
            {
                equipped++;
                appendItem(html, item, bypass, true);
            }
        }
        if (equipped == 0)
        {
            html.append("<tr><td><font color=808080>Экипировка пуста</font></td></tr>");
        }
        html.append("</table><br><table width=280><tr><td><font color=B09878>Сумка</font></td></tr>");

        int shown = 0;
        int total = 0;
        final Collection<Item> items = phantom.getInventory().getItems();
        for (Item item : items)
        {
            if (!item.isEquipped())
            {
                total++;
                if (shown < MAX_ITEMS)
                {
                    appendItem(html, item, bypass, false);
                    shown++;
                }
            }
        }
        if (total == 0)
        {
            html.append("<tr><td><font color=808080>Сумка пуста</font></td></tr>");
        }
        if (total > shown)
        {
            html.append("<tr><td><font color=808080>Показано ").append(shown).append(" из ").append(total).append(" предметов.</font></td></tr>");
        }
        html.append("</table><br><table width=280><tr><td>")
            .append(String.format(BUTTON, "Назад", bypass, "invback", "0"))
            .append("</td></tr></table>");
        return html.toString();
    }

    private static void appendItem(StringBuilder html, Item item, String bypass, boolean equipped)
    {
        html.append("<tr><td width=190>")
            .append(item.getEnchantLevel() > 0 ? "+" + item.getEnchantLevel() + " " : "")
            .append(escape(item.getItemName()));
        if (item.getCount() > 1)
        {
            html.append(" x").append(item.getCount());
        }
        html.append("</td><td>");
        if (item.isEquipable())
        {
            html.append(String.format(BUTTON, equipped ? "Снять" : "Надеть", bypass, "invtoggle", Integer.toString(item.getObjectId())));
        }
        html.append("</td></tr>");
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

    private static String escape(String value)
    {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    private record Companion(PhantomTemplate template, Player player)
    {
    }
}
