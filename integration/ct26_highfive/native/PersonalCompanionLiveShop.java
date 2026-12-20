package org.l2jmobius.gameserver.managers.phantom;

import java.io.File;
import java.util.HashMap;
import java.util.Map;
import java.util.logging.Logger;

import org.l2jmobius.gameserver.config.ServerConfig;
import org.l2jmobius.gameserver.data.xml.ItemData;
import org.l2jmobius.gameserver.data.xml.MultisellData;
import org.l2jmobius.gameserver.entity.actor.Player;
import org.l2jmobius.gameserver.entity.item.ItemTemplate;
import org.l2jmobius.gameserver.entity.item.instance.Item;
import org.l2jmobius.gameserver.mechanics.multisell.Entry;
import org.l2jmobius.gameserver.mechanics.multisell.Ingredient;
import org.l2jmobius.gameserver.mechanics.multisell.ListContainer;

/**
 * Reads the GM Shop offers from MultisellData after the server has loaded its datapack.
 * This deliberately does not use item reference prices or the hunter-market price cache.
 */
final class PersonalCompanionLiveShop
{
    private static final Logger LOGGER = Logger.getLogger(PersonalCompanionLiveShop.class.getName());
    private static final int GM_SHOP_NPC = 50010;
    private static final int ADENA = 57;

    record Offer(int listId, int entryId, long adenaCount, long productCount)
    {
    }

    private static volatile Map<Integer, Offer> _offers;

    private PersonalCompanionLiveShop()
    {
    }

    static Offer find(int itemId)
    {
        return catalog().get(itemId);
    }

    static boolean canReceive(Player player, int itemId, long count)
    {
        final ItemTemplate template = ItemData.getInstance().getTemplate(itemId);
        if ((template == null) || (count <= 0))
        {
            return false;
        }

        final long weight;
        try
        {
            weight = Math.multiplyExact((long) template.getWeight(), count);
        }
        catch (ArithmeticException e)
        {
            return false;
        }

        final Item existing = player.getInventory().getItemByItemId(itemId);
        final long slots = template.isStackable() && (existing != null) ? 0 : 1;
        return player.getInventory().validateWeight(weight) && player.getInventory().validateCapacity(slots);
    }

    private static Map<Integer, Offer> catalog()
    {
        Map<Integer, Offer> offers = _offers;
        if (offers != null)
        {
            return offers;
        }

        synchronized (PersonalCompanionLiveShop.class)
        {
            offers = _offers;
            if (offers == null)
            {
                offers = loadLiveCatalog();
                _offers = Map.copyOf(offers);
            }
        }
        return offers;
    }

    private static Map<Integer, Offer> loadLiveCatalog()
    {
        final Map<Integer, Offer> offers = new HashMap<>();
        final MultisellData multisell = MultisellData.getInstance();
        for (String directory : new String[] { "data/multisell", "data/multisell/custom" })
        {
            final File folder = new File(ServerConfig.DATAPACK_ROOT, directory);
            final File[] files = folder.listFiles((dir, name) -> name.endsWith(".xml"));
            if (files == null)
            {
                continue;
            }

            for (File file : files)
            {
                final int listId;
                try
                {
                    listId = Integer.parseInt(file.getName().substring(0, file.getName().length() - 4));
                }
                catch (NumberFormatException e)
                {
                    continue;
                }

                final ListContainer list = multisell.getList(listId);
                if ((list == null) || !list.isNpcAllowed(GM_SHOP_NPC) || list.getApplyTaxes()
                    || (Double.compare(list.getUseRate(), 1.0) != 0))
                {
                    continue;
                }

                for (Entry entry : list.getEntries())
                {
                    if ((entry.getIngredients().size() != 1) || (entry.getProducts().size() != 1) || !entry.isStackable())
                    {
                        continue;
                    }

                    final Ingredient cost = entry.getIngredients().get(0);
                    final Ingredient product = entry.getProducts().get(0);
                    final int productId = product.getItemId();
                    if ((cost.getItemId() != ADENA) || cost.isTaxIngredient() || cost.getMaintainIngredient()
                        || (cost.getEnchantLevel() != 0) || (product.getEnchantLevel() != 0)
                        || !product.isStackable() || (cost.getItemCount() <= 0) || (product.getItemCount() <= 0)
                        || !PhantomCompat.gmShopSells(listId, productId)
                        || (product.getTemplate() == null))
                    {
                        continue;
                    }

                    final Offer candidate = new Offer(listId, entry.getEntryId(), cost.getItemCount(), product.getItemCount());
                    final Offer previous = offers.get(productId);
                    // When the GM Shop exposes the same consumable in multiple tabs, use the cheapest live Adena offer.
                    if ((previous == null) || (candidate.adenaCount() * previous.productCount()
                        < previous.adenaCount() * candidate.productCount()))
                    {
                        offers.put(productId, candidate);
                    }
                }
            }
        }
        LOGGER.info("Personal companion live GM Shop catalog: " + offers.size()
            + " direct-Adena offers loaded from NPC " + GM_SHOP_NPC + " multisells.");
        if (!offers.containsKey(PersonalCompanions.HP))
        {
            LOGGER.warning("Personal companion HP potion is not available for Adena in the live GM Shop.");
        }
        if (!offers.containsKey(PersonalCompanions.MP))
        {
            LOGGER.warning("Personal companion MP potion is not available for Adena in the live GM Shop.");
        }
        return offers;
    }
}
