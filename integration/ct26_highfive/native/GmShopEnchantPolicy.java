package org.l2jmobius.gameserver.managers;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import org.l2jmobius.commons.util.ConfigReader;
import org.l2jmobius.gameserver.config.custom.CommunityBoardConfig;
import org.l2jmobius.gameserver.data.xml.EnchantItemData;
import org.l2jmobius.gameserver.data.xml.ItemData;
import org.l2jmobius.gameserver.entity.actor.Npc;
import org.l2jmobius.gameserver.entity.actor.Player;
import org.l2jmobius.gameserver.entity.item.ItemTemplate;
import org.l2jmobius.gameserver.entity.item.enchant.EnchantScroll;
import org.l2jmobius.gameserver.entity.item.type.EtcItemType;
import org.l2jmobius.gameserver.mechanics.buylist.BuyListHolder;
import org.l2jmobius.gameserver.mechanics.buylist.Product;
import org.l2jmobius.gameserver.mechanics.multisell.Entry;
import org.l2jmobius.gameserver.mechanics.multisell.ListContainer;
import org.l2jmobius.gameserver.mechanics.multisell.PreparedListContainer;
import org.l2jmobius.gameserver.network.serverpackets.ActionFailed;

/**
 * L2Hub: виды свитков заточки в GM-шопе отдельными флагами ({@code config/Custom/GmShopEnchantScrolls.ini}).
 * Перенос патча 0508 сопровождающего Эпилога (selaquik): классификация по типу предмета и метаданным
 * {@link EnchantItemData}, одно правило для списка, страниц и повторной проверки покупки до оплаты.
 * Без его «прежних 20 запретов» магазинов (SalePolicy Эпилога): они не про виды свитков и на High Five не нужны.
 * Главный флаг на High Five по умолчанию выключен — GM-шоп продаёт всё, как раньше.
 */
public final class GmShopEnchantPolicy
{
	public enum Kind
	{
		NOT_SCROLL, NORMAL, BLESSED, CRYSTAL, ENHANCED, ANCIENT, DIVINE, SPECIAL
	}

	private static final Set<EtcItemType> SCROLL_TYPES = EnumSet.of(EtcItemType.SCRL_ENCHANT_AM, EtcItemType.SCRL_ENCHANT_WP, EtcItemType.BLESS_SCRL_ENCHANT_AM, EtcItemType.BLESS_SCRL_ENCHANT_WP, EtcItemType.ANCIENT_CRYSTAL_ENCHANT_AM, EtcItemType.ANCIENT_CRYSTAL_ENCHANT_WP);

	private GmShopEnchantPolicy()
	{
	}

	/** Настройки читаются при первом обращении, после перезапуска игрового сервера. */
	private static final class Settings
	{
		private static final ConfigReader CONFIG = new ConfigReader("./config/Custom/GmShopEnchantScrolls.ini");
		private static final boolean ENABLED = CONFIG.getBoolean("GmShopEnchantPolicyEnabled", false);
		private static final boolean CRYSTAL = CONFIG.getBoolean("GmShopAllowCrystalScrolls", false);
		private static final boolean ENHANCED = CONFIG.getBoolean("GmShopAllowEnhancedScrolls", false);
		private static final boolean ANCIENT = CONFIG.getBoolean("GmShopAllowAncientScrolls", false);
		private static final boolean DIVINE = CONFIG.getBoolean("GmShopAllowDivineScrolls", false);
		private static final boolean SPECIAL = CONFIG.getBoolean("GmShopAllowSpecialScrolls", false);
	}

	/** Вид свитка по шаблону предмета, без списка запрещённых ID. */
	public static Kind kind(int itemId)
	{
		if (itemId <= 0)
		{
			return Kind.NOT_SCROLL;
		}
		final ItemTemplate item = ItemData.getInstance().getTemplate(itemId);
		if (item == null)
		{
			// This policy restricts enchant scrolls only. Missing metadata is not proof of a scroll.
			return Kind.NOT_SCROLL;
		}
		if (!SCROLL_TYPES.contains(item.getItemType()))
		{
			return Kind.NOT_SCROLL;
		}
		return kind(item, EnchantItemData.getInstance().getEnchantScroll(itemId));
	}

	static Kind kind(ItemTemplate item, EnchantScroll scroll)
	{
		if ((item == null) || !SCROLL_TYPES.contains(item.getItemType()))
		{
			return Kind.NOT_SCROLL;
		}
		if ((scroll == null) || !scroll.getItems().isEmpty())
		{
			return Kind.SPECIAL;
		}
		if ((item.getItemType() == EtcItemType.ANCIENT_CRYSTAL_ENCHANT_AM) || (item.getItemType() == EtcItemType.ANCIENT_CRYSTAL_ENCHANT_WP))
		{
			return scroll.getBonusRate() >= 100 ? Kind.DIVINE : Kind.ANCIENT;
		}
		if (scroll.getBonusRate() >= 100)
		{
			return Kind.CRYSTAL;
		}
		if (scroll.getBonusRate() > 0)
		{
			return Kind.ENHANCED;
		}
		if (scroll.getBonusRate() < 0)
		{
			return Kind.SPECIAL;
		}
		return scroll.isBlessed() ? Kind.BLESSED : Kind.NORMAL;
	}

	public static boolean isEnabled()
	{
		return Settings.ENABLED;
	}

	public static boolean allows(int itemId)
	{
		if (!Settings.ENABLED)
		{
			return true;
		}
		return switch (kind(itemId))
		{
			case NOT_SCROLL, NORMAL, BLESSED -> true;
			case CRYSTAL -> Settings.CRYSTAL;
			case ENHANCED -> Settings.ENHANCED;
			case ANCIENT -> Settings.ANCIENT;
			case DIVINE -> Settings.DIVINE;
			case SPECIAL -> Settings.SPECIAL;
		};
	}

	private static boolean allows(Entry entry)
	{
		// Проверяются только выдаваемые предметы: свиток как ингредиент не запрещается.
		return entry.getProducts().stream().allMatch(product -> allows(product.getItemId()));
	}

	public static boolean applies(ListContainer list, Npc npc)
	{
		return (list != null) && (list.isNpcAllowed(CommunityBoardConfig.COMMUNITY_SHOP_NPC) || ((list instanceof PreparedListContainer prepared) && prepared.isFromBoard()) || ((npc != null) && (npc.getId() == CommunityBoardConfig.COMMUNITY_SHOP_NPC)));
	}

	public static void filter(ListContainer list, Npc npc)
	{
		if (Settings.ENABLED && applies(list, npc))
		{
			list.getEntries().removeIf(entry -> !allows(entry));
		}
	}

	/** Старый или подделанный запрос не выдаст скрытый товар: проверка до оплаты. */
	public static boolean canExchange(PreparedListContainer list, Npc npc, Entry entry)
	{
		return !Settings.ENABLED || !applies(list, npc) || allows(entry);
	}

	private static boolean applies(BuyListHolder list, Player buyer)
	{
		if ((list != null) && list.isNpcAllowed(CommunityBoardConfig.COMMUNITY_SHOP_NPC))
		{
			return true;
		}
		if (buyer == null)
		{
			return false;
		}
		if (buyer.getTarget() instanceof Npc target)
		{
			return target.getId() == CommunityBoardConfig.COMMUNITY_SHOP_NPC;
		}
		final Npc npc = buyer.getLastFolkNPC();
		return (npc != null) && (npc.getId() == CommunityBoardConfig.COMMUNITY_SHOP_NPC);
	}

	public static void filter(BuyListHolder list)
	{
		if (Settings.ENABLED && applies(list, null))
		{
			list.getProducts().removeIf(product -> !allows(product.getItemId()));
		}
	}

	public static Collection<Product> productsForViewer(BuyListHolder list, Player buyer)
	{
		if (!Settings.ENABLED || !applies(list, buyer))
		{
			return list.getProducts();
		}
		final List<Product> result = new ArrayList<>();
		for (Product product : list.getProducts())
		{
			if (allows(product.getItemId()))
			{
				result.add(product);
			}
		}
		return result;
	}

	public static boolean canBuy(BuyListHolder list, Player buyer, int itemId)
	{
		return !Settings.ENABLED || !applies(list, buyer) || allows(itemId);
	}

	public static void reject(Player player)
	{
		player.sendMessage("ru".equals(player.getLang()) ? "Этот вид свитков отключён в GM-шопе настройками сервера." : "This scroll type is disabled in the GM shop by the server settings.");
		player.sendPacket(ActionFailed.STATIC_PACKET);
	}
}
