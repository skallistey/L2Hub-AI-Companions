package org.l2jmobius.gameserver.managers.phantom;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.logging.Logger;

import org.l2jmobius.gameserver.config.ServerConfig;
import org.l2jmobius.gameserver.data.xml.ItemData;
import org.l2jmobius.gameserver.data.xml.MultisellData;
import org.l2jmobius.gameserver.config.GeneralConfig;
import org.l2jmobius.gameserver.entity.actor.Player;
import org.l2jmobius.gameserver.entity.item.ItemTemplate;
import org.l2jmobius.gameserver.entity.item.instance.Item;
import org.l2jmobius.gameserver.managers.GmShopEnchantPolicy;
import org.l2jmobius.gameserver.mechanics.multisell.PreparedListContainer;
import org.l2jmobius.gameserver.network.GameClient;
import org.l2jmobius.gameserver.network.clientpackets.MultiSellChoose;
import org.l2jmobius.gameserver.util.FloodProtectors;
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
    private static volatile long _offersLoadedAt;
    private static final long CATALOG_CACHE_TTL_MS = 300000;
    private static final ConcurrentMap<Long, Long> PURCHASE_COOLDOWNS = new ConcurrentHashMap<>();
    private static final long PURCHASE_COOLDOWN_MS = 750;

    record PurchaseResult(boolean success, int itemId, long quantity, double unitPrice, long totalPrice,
        long adenaBefore, long adenaAfter, String message)
    {
    }

    private PersonalCompanionLiveShop()
    {
    }

    static Offer find(int itemId)
    {
        return catalog().get(itemId);
    }

    /** Live GM Shop unit price; reference price is used only for companion-to-companion resale. */
    static long unitPrice(int itemId)
    {
        final Offer offer = find(itemId);
        if (offer != null)
        {
            try
            {
                return Math.max(1L, Math.floorDiv(Math.addExact(Math.multiplyExact(offer.adenaCount(), 1L), offer.productCount() - 1L), offer.productCount()));
            }
            catch (ArithmeticException e)
            {
                return 0;
            }
        }
        final ItemTemplate template = ItemData.getInstance().getTemplate(itemId);
        return template == null ? 0 : Math.max(0L, template.getReferencePrice());
    }

    static long maxPacks()
    {
        return GeneralConfig.MULTISELL_AMOUNT_LIMIT;
    }

    static Map<Integer, Offer> allOffers()
    {
        return catalog();
    }

    /**
     * Executes the exact Mobius MultiSellChoose packet handler against the companion's live Player.
     * A detached GameClient shim only supplies the native flood-protector context; it is never
     * attached to a real account or socket. All inventory and Adena changes happen inside runImpl().
     */
    // Both the web console and periodic companion restock use this audited purchase entry point.
    static PurchaseResult buy(Player player, int itemId, long packs)
    {
        final PurchaseResult result;
        if (player == null)
        {
            result = buyInternal(null, itemId, packs);
        }
        else
        {
            // Automatic restock and web-panel clicks can arrive on different threads.
            // Serialize purchases per live companion so two requests cannot both pass the cooldown check.
            synchronized (player)
            {
                result = buyInternal(player, itemId, packs);
            }
        }
        if (player != null)
        {
            try
            {
                CompanionWebApi.recordPurchase(player, itemId, result);
            }
            catch (Exception e)
            {
                LOGGER.warning("Could not write companion purchase audit for " + player.getName() + ": " + e);
            }
        }
        return result;
    }

    private static PurchaseResult buyInternal(Player player, int itemId, long packs)
    {
        final Offer offer = find(itemId);
        if ((player == null) || (offer == null) || (packs < 1) || (packs > GeneralConfig.MULTISELL_AMOUNT_LIMIT))
        {
            return new PurchaseResult(false, itemId, 0, 0, 0, 0, 0, "Invalid Multisell offer or pack count");
        }
        final long quantity;
        final long totalPrice;
        try
        {
            quantity = Math.multiplyExact(offer.productCount(), packs);
            totalPrice = Math.multiplyExact(offer.adenaCount(), packs);
        }
        catch (ArithmeticException e)
        {
            return new PurchaseResult(false, itemId, 0, 0, 0, player.getAdena(), player.getAdena(), "Purchase quantity overflow");
        }
        if ((quantity <= 0) || (totalPrice <= 0) || !canReceive(player, itemId, quantity))
        {
            return new PurchaseResult(false, itemId, quantity, 0, totalPrice, player.getAdena(), player.getAdena(), "Not enough inventory capacity or weight");
        }
        final long now = System.currentTimeMillis();
        final long cooldownKey = (((long) player.getObjectId()) << 32) ^ (itemId & 0xFFFFFFFFL);
        final Long previous = PURCHASE_COOLDOWNS.get(cooldownKey);
        if ((previous != null) && ((now - previous) < PURCHASE_COOLDOWN_MS))
        {
            return new PurchaseResult(false, itemId, quantity, 0, totalPrice, player.getAdena(), player.getAdena(), "Multisell purchase is rate limited");
        }

        final long adenaBefore = player.getAdena();
        final long itemsBefore = player.getInventory().getInventoryItemCount(itemId, -1);
        if (adenaBefore < totalPrice)
        {
            return new PurchaseResult(false, itemId, quantity, 0, totalPrice, adenaBefore, adenaBefore, "Недостаточно адены: требуется " + totalPrice + ", имеется " + adenaBefore);
        }

        try
        {
            final ListContainer list = MultisellData.getInstance().getList(offer.listId());
            if (list == null)
            {
                return new PurchaseResult(false, itemId, quantity, 0, totalPrice, adenaBefore, adenaBefore, "Live GM Shop Multisell list is unavailable");
            }
            final PreparedListContainer prepared = new PreparedListContainer(list, false, player, null);
            prepared.setFromBoard(true);
            // PreparedListContainer may normalize/re-index its copied entries. Never assume
            // the source catalog's entryId is still the prepared packet's entryId: resolve the
            // exact live offer by product ID/count and Adena cost instead.
            GmShopEnchantPolicy.filter(prepared, null);
            final Entry preparedOffer = resolvePreparedOffer(prepared, list, player, itemId, offer);
            if (preparedOffer == null)
            {
                final String reason = "The live GM Shop offer is unavailable after native policy (itemId=" + itemId
                    + ", listId=" + offer.listId() + ", sourceEntryId=" + offer.entryId()
                    + ", preparedEntries=" + prepared.getEntries().size()
                    + ", nativePolicyEnabled=" + GmShopEnchantPolicy.isEnabled() + ")";
                LOGGER.warning("Companion GM Shop offer resolution failed for " + player.getName() + ": " + reason);
                return new PurchaseResult(false, itemId, quantity, 0, totalPrice, adenaBefore, adenaBefore, reason);
            }
            player.setMultiSell(prepared);

            final GameClient dummyClient = createDetachedClient(player, itemId);
            final MultiSellChoose packet = new MultiSellChoose();
            setField(packet, "_listId", offer.listId());
            setField(packet, "_entryId", preparedOffer.getEntryId());
            setField(packet, "_amount", packs);
            attachPacketClient(packet, dummyClient);
            final Method runImpl = MultiSellChoose.class.getDeclaredMethod("runImpl");
            runImpl.setAccessible(true);
            runImpl.invoke(packet);

            final long adenaAfter = player.getAdena();
            final long itemsAfter = player.getInventory().getInventoryItemCount(itemId, -1);
            final long spent = adenaBefore - adenaAfter;
            final long received = itemsAfter - itemsBefore;
            if ((spent != totalPrice) || (received != quantity))
            {
                return new PurchaseResult(false, itemId, received, (double) offer.adenaCount() / Math.max(1, offer.productCount()), totalPrice, adenaBefore, adenaAfter,
                    "Native MultiSellChoose did not complete the exact offer. Expected " + quantity + " items for " + totalPrice + " Adena; received " + received + ", spent " + spent);
            }
            player.storeMe();
            PURCHASE_COOLDOWNS.put(cooldownKey, System.currentTimeMillis());
            return new PurchaseResult(true, itemId, received, (double) offer.adenaCount() / Math.max(1, offer.productCount()), spent,
                adenaBefore, adenaAfter, "Purchased through native GM Shop Multisell");
        }
        catch (Exception e)
        {
            LOGGER.warning("Native companion Multisell purchase failed for " + player.getName() + " item " + itemId + ": " + e);
            final long adenaAfter = player.getAdena();
            final long itemsAfter = player.getInventory().getInventoryItemCount(itemId, -1);
            final long spent = Math.max(0, adenaBefore - adenaAfter);
            final long received = Math.max(0, itemsAfter - itemsBefore);
            final double unitPrice = (double) offer.adenaCount() / Math.max(1, offer.productCount());
            if ((spent == totalPrice) && (received == quantity))
            {
                try
                {
                    player.storeMe();
                    PURCHASE_COOLDOWNS.put(cooldownKey, System.currentTimeMillis());
                    return new PurchaseResult(true, itemId, received, unitPrice, spent, adenaBefore, adenaAfter,
                        "Native Multisell completed; post-processing reported: " + e.getMessage());
                }
                catch (Exception saveError)
                {
                    LOGGER.warning("Native Multisell inventory save failed for " + player.getName() + ": " + saveError);
                }
            }
            return new PurchaseResult(false, itemId, received, unitPrice, spent, adenaBefore, adenaAfter,
                "Native Multisell execution failed: " + e.getMessage());
        }
        finally
        {
            player.setMultiSell(null);
        }
    }

    private static Entry resolvePreparedOffer(PreparedListContainer prepared, ListContainer source, Player player, int itemId, Offer offer)
    {
        Entry found = findOffer(prepared.getEntries(), itemId, offer);
        if (found != null)
        {
            return found;
        }

        // If the native prepared view omitted this non-scroll consumable for a
        // player-specific presentation reason, re-add only the exact source offer
        // after rechecking its item condition and the native GM-shop policy.
        final Entry sourceOffer = findOffer(source.getEntries(), itemId, offer);
        if ((sourceOffer == null) || !GmShopEnchantPolicy.canExchange(prepared, null, sourceOffer))
        {
            return null;
        }
        final Ingredient product = sourceOffer.getProducts().get(0);
        if ((product.getTemplate() == null) || !product.getTemplate().checkCondition(player, player, true))
        {
            return null;
        }

        final int nextEntryId = prepared.getEntries().stream().mapToInt(Entry::getEntryId).max().orElse(0) + 1;
        final Entry restored = new Entry(nextEntryId);
        sourceOffer.getProducts().forEach(restored::addProduct);
        sourceOffer.getIngredients().forEach(restored::addIngredient);
        prepared.getEntries().add(restored);
        LOGGER.info("Restored exact live companion shop offer after prepared-view filtering: itemId=" + itemId
            + ", listId=" + offer.listId() + ", sourceEntryId=" + offer.entryId() + ", preparedEntryId=" + nextEntryId);
        return restored;
    }

    private static Entry findOffer(List<Entry> entries, int itemId, Offer offer)
    {
        for (Entry entry : entries)
        {
            if ((entry.getProducts().size() != 1) || (entry.getIngredients().size() != 1))
            {
                continue;
            }
            final Ingredient product = entry.getProducts().get(0);
            final Ingredient cost = entry.getIngredients().get(0);
            if ((product.getItemId() == itemId) && (product.getItemCount() == offer.productCount())
                && (cost.getItemId() == ADENA) && (cost.getItemCount() == offer.adenaCount())
                && !cost.isTaxIngredient() && !cost.getMaintainIngredient() && (cost.getEnchantLevel() == 0)
                && (product.getEnchantLevel() == 0))
            {
                return entry;
            }
        }
        return null;
    }

    private static GameClient createDetachedClient(Player player, int itemId) throws ReflectiveOperationException
    {
        final Class<?> unsafeClass = Class.forName("sun.misc.Unsafe");
        final Field unsafeField = unsafeClass.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        final Object unsafe = unsafeField.get(null);
        final GameClient client = (GameClient) unsafeClass.getMethod("allocateInstance", Class.class).invoke(unsafe, GameClient.class);
        setField(client, "_ip", "127.0.0." + (1 + Math.floorMod(player.getObjectId() * 31 + itemId, 254)));
        setField(client, "_player", player);
        setField(client, "_floodProtectors", new FloodProtectors(client));
        return client;
    }

    private static void attachPacketClient(MultiSellChoose packet, GameClient client) throws ReflectiveOperationException
    {
        for (Class<?> type = packet.getClass(); type != null; type = type.getSuperclass())
        {
            for (Field field : type.getDeclaredFields())
            {
                if (!Modifier.isStatic(field.getModifiers()) && field.getName().toLowerCase().contains("client")
                    && field.getType().isAssignableFrom(GameClient.class))
                {
                    field.setAccessible(true);
                    field.set(packet, client);
                    return;
                }
            }
        }
        throw new NoSuchFieldException("Native ReadablePacket client field was not found");
    }

    private static void setField(Object target, String name, Object value) throws ReflectiveOperationException
    {
        for (Class<?> type = target.getClass(); type != null; type = type.getSuperclass())
        {
            try
            {
                final Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                field.set(target, value);
                return;
            }
            catch (NoSuchFieldException ignored)
            {
                // Continue through the native packet/client hierarchy.
            }
        }
        throw new NoSuchFieldException(name);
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
        final long slots = template.isStackable() ? ((existing != null) ? 0 : 1) : count;
        return player.getInventory().validateWeight(weight) && player.getInventory().validateCapacity(slots);
    }

    private static Map<Integer, Offer> catalog()
    {
        Map<Integer, Offer> offers = _offers;
        long now = System.currentTimeMillis();
        if ((offers != null) && ((now - _offersLoadedAt) < CATALOG_CACHE_TTL_MS))
        {
            return offers;
        }

        synchronized (PersonalCompanionLiveShop.class)
        {
            offers = _offers;
            now = System.currentTimeMillis();
            if ((offers == null) || ((now - _offersLoadedAt) >= CATALOG_CACHE_TTL_MS))
            {
                offers = loadLiveCatalog();
                _offers = Map.copyOf(offers);
                _offersLoadedAt = System.currentTimeMillis();
            }
        }
        return _offers;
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
                    if ((entry.getIngredients().size() != 1) || (entry.getProducts().size() != 1))
                    {
                        continue;
                    }

                    final Ingredient cost = entry.getIngredients().get(0);
                    final Ingredient product = entry.getProducts().get(0);
                    final int productId = product.getItemId();
                    if ((cost.getItemId() != ADENA) || cost.isTaxIngredient() || cost.getMaintainIngredient()
                        || (cost.getEnchantLevel() != 0) || (product.getEnchantLevel() != 0)
                        || (cost.getItemCount() <= 0) || (product.getItemCount() <= 0)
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
