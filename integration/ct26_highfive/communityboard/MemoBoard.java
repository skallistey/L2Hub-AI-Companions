package handlers.bypass.communityboard;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import org.l2jmobius.gameserver.cache.HtmCache;
import org.l2jmobius.gameserver.config.custom.PhantomsConfig;
import org.l2jmobius.gameserver.entity.actor.Player;
import org.l2jmobius.gameserver.handler.CommunityBoardHandler;
import org.l2jmobius.gameserver.handler.IParseBoardHandler;
import org.l2jmobius.gameserver.managers.phantom.PhantomCompanionManager;
import org.l2jmobius.gameserver.managers.phantom.PhantomData;
import org.l2jmobius.gameserver.managers.phantom.PhantomManager;
import org.l2jmobius.gameserver.managers.phantom.PhantomTemplate;
import org.l2jmobius.gameserver.managers.phantom.PhantomUi;

/** Compact Memo page. Every command is directed to the selected owned party member. */
public class MemoBoard implements IParseBoardHandler
{
	private static final String COMMAND = "_bbsmemo";
	private static final String NAVIGATION_PATH = "data/html/CommunityBoard/Custom/navigation.html";
	private static final String[] COMMANDS = { COMMAND };
	private static final int MAX_PANELS = 8;
	private static final int CONTENT_WIDTH = 480;
	private static final int BUTTONS_PER_ROW = 4;
	private static final ConcurrentMap<Integer, String> SELECTED = new ConcurrentHashMap<>();

	@Override
	public String[] getCommandList()
	{
		return COMMANDS;
	}

	@Override
	public boolean onCommand(String command, Player player)
	{
		final String[] args = command.strip().split("\\s+");
		if (args.length > 1)
		{
			final String action = args[1];
			if ("select".equalsIgnoreCase(action))
			{
				if ((args.length > 2) && isCurrentPartyCompanion(player, args[2]))
				{
					SELECTED.put(player.getObjectId(), args[2]);
				}
			}
			else
			{
				final String selected = selectedCompanion(player);
				if (selected != null)
				{
					final String error = "selljunk".equalsIgnoreCase(action)
						? org.l2jmobius.gameserver.managers.phantom.PersonalCompanionJunkSale.sell(player, selected)
						: PhantomUi.handle(player, action, selected);
					if (error != null)
					{
						player.sendMessage(error);
					}
					if ("inventory".equalsIgnoreCase(action))
					{
						return false;
					}
					if ("dismiss".equalsIgnoreCase(action))
					{
						SELECTED.remove(player.getObjectId(), selected);
					}
				}
				else
				{
					player.sendMessage("Сначала выбери напарника в нижней панели.");
				}
			}
		}

		final String content = PhantomsConfig.PHANTOMS_ENABLED
			? renderControls(player)
			: "Напарники выключены (EnablePhantoms в Phantoms.ini).";
		CommunityBoardHandler.separateAndSend(page(player, content), player);
		return false;
	}

	private static List<PhantomTemplate> partyCompanions(Player player)
	{
		final List<PhantomTemplate> result = new ArrayList<>();
		final PhantomCompanionManager manager = PhantomCompanionManager.getInstance();
		for (PhantomTemplate template : PhantomData.getInstance().getCompanions())
		{
			if (manager.isOwner(player, template) && manager.isPartiedWith(player, template)
				&& (PhantomManager.getInstance().getPhantom(template) != null))
			{
				result.add(template);
				if (result.size() >= MAX_PANELS)
				{
					break;
				}
			}
		}
		return result;
	}

	private static boolean isCurrentPartyCompanion(Player player, String name)
	{
		for (PhantomTemplate template : partyCompanions(player))
		{
			if (template.getName().equalsIgnoreCase(name))
			{
				return true;
			}
		}
		return false;
	}

	private static String selectedCompanion(Player player)
	{
		final List<PhantomTemplate> current = partyCompanions(player);
		final String saved = SELECTED.get(player.getObjectId());
		for (PhantomTemplate template : current)
		{
			if ((saved != null) && template.getName().equalsIgnoreCase(saved))
			{
				return template.getName();
			}
		}
		if (current.isEmpty())
		{
			SELECTED.remove(player.getObjectId());
			return null;
		}
		final String first = current.get(0).getName();
		SELECTED.put(player.getObjectId(), first);
		return first;
	}

	private static String renderControls(Player player)
	{
		final List<PhantomTemplate> companions = partyCompanions(player);
		final String selected = selectedCompanion(player);
		final StringBuilder html = new StringBuilder(2200);
		html.append("<table width=").append(CONTENT_WIDTH).append(" cellpadding=2 cellspacing=1 bgcolor=202020>");
		html.append("<tr><td align=center><font color=LEVEL>УПРАВЛЕНИЕ НАПАРНИКАМИ</font></td></tr>");
		if (selected == null)
		{
			html.append("<tr><td align=center>В группе пока нет личных напарников.</td></tr></table>");
			return html.toString();
		}

		final PhantomTemplate chosen = find(companions, selected);
		final Player phantom = chosen == null ? null : PhantomManager.getInstance().getPhantom(chosen);
		html.append("<tr><td align=center><font color=LEVEL>Выбран: ")
			.append(escape(selected)).append("</font></td></tr>");
		html.append("<tr><td><table width=").append(CONTENT_WIDTH).append(" cellpadding=1 cellspacing=1><tr>");
		int column = 0;
		if ((chosen != null) && (chosen.getRole() != PhantomTemplate.Role.HEALER) && (chosen.getRole() != PhantomTemplate.Role.BUFFER))
		{
			column = commandButton(html, column, "В бой", "assist", selected);
		}
		column = commandButton(html, column, "Следуй за мной", "follow", selected);
		column = commandButton(html, column, "Стой здесь", "stay", selected);
		column = commandButton(html, column, "Сесть", "sit", selected);
		column = commandButton(html, column, "Встать", "stand", selected);
		if ((chosen != null) && (chosen.getRole() == PhantomTemplate.Role.HEALER))
		{
			column = commandButton(html, column, "Хильни", "heal", selected);
			column = commandButton(html, column, "Воскрешение", "res", selected);
		}
		if ((chosen != null) && (chosen.getRole() == PhantomTemplate.Role.BUFFER))
		{
			column = commandButton(html, column, "Баффни", "buff", selected);
			column = commandButton(html, column, "Воскрешение", "res", selected);
		}
		if ((chosen != null) && (phantom != null))
		{
			column = commandButton(html, column, "Баффы себе", "selfbuff", selected);
			column = commandButton(html, column, "Инвентарь", "inventory", selected);
			column = commandButton(html, column, "Продай мусор", "selljunk", selected);
		}
		column = commandButton(html, column, "Отпустить", "dismiss", selected);
		while (column > 0 && column < BUTTONS_PER_ROW)
		{
			html.append("<td></td>");
			column++;
		}
		html.append("</tr></table></td></tr></table><br>");

		html.append("<table width=").append(CONTENT_WIDTH).append(" cellpadding=2 cellspacing=1 bgcolor=202020>");
		html.append("<tr><td align=center colspan=2><font color=LEVEL>НАПАРНИКИ В ГРУППЕ (")
			.append(companions.size()).append("/").append(MAX_PANELS).append(")</font></td></tr>");
		for (int i = 0; i < companions.size(); i++)
		{
			if ((i % 2) == 0)
			{
				html.append("<tr>");
			}
			final PhantomTemplate template = companions.get(i);
			final Player member = PhantomManager.getInstance().getPhantom(template);
			final boolean active = template.getName().equalsIgnoreCase(selected);
			html.append("<td width=240 valign=top bgcolor=").append(active ? "404020" : "181818").append(">");
			html.append("<button value=\"").append(active ? "▶ " : "").append(escape(template.getName()))
				.append("\" action=\"bypass ").append(COMMAND).append(" select ")
				.append(escape(template.getName())).append("\" width=230 height=22 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
			if (member != null)
			{
				html.append("<br1><font color=B09878>Ур. ").append(member.getLevel()).append(" — ")
					.append(escape(member.getPlayerClass().name().replace('_', ' '))).append("</font>");
				html.append("<br1>HP ").append(percent(member.getCurrentHp(), member.getMaxHp()))
					.append("%  MP ").append(percent(member.getCurrentMp(), member.getMaxMp()))
					.append("%  CP ").append(percent(member.getCurrentCp(), member.getMaxCp())).append("%");
			}
			html.append("</td>");
			if ((i % 2) == 1)
			{
				html.append("</tr>");
			}
		}
		if ((companions.size() % 2) != 0)
		{
			html.append("<td></td></tr>");
		}
		html.append("</table>");
		return html.toString();
	}

	private static int commandButton(StringBuilder html, int column, String label, String action, String target)
	{
		if (column == BUTTONS_PER_ROW)
		{
			html.append("</tr><tr>");
			column = 0;
		}
		html.append("<td align=center><button value=\"").append(escape(label)).append("\" action=\"bypass ")
			.append(COMMAND).append(" ").append(action).append("\" width=88 height=22 ")
			.append("back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></td>");
		return column + 1;
	}

	private static String escape(String value)
	{
		return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
			.replace("\"", "&quot;").replace("'", "&#39;");
	}

	private static PhantomTemplate find(List<PhantomTemplate> templates, String name)
	{
		for (PhantomTemplate template : templates)
		{
			if (template.getName().equalsIgnoreCase(name))
			{
				return template;
			}
		}
		return null;
	}

	private static int percent(double current, double maximum)
	{
		return maximum <= 0 ? 0 : (int) Math.max(0, Math.min(100, Math.round(current * 100.0 / maximum)));
	}

	private static String page(Player player, String content)
	{
		final String navigation = HtmCache.getInstance().getHtm(player, NAVIGATION_PATH);
		return "<html><body><table width=620><tr><td height=6></td></tr></table><table width=620 cellpadding=0 cellspacing=0><tr><td width=110 valign=top>"
			+ (navigation != null ? navigation : "")
			+ "</td><td width=510 valign=top><center>"
			+ "<table border=0 cellpadding=0 cellspacing=0 width=500 background=\"L2UI_CT1.Windows_DF_TooltipBG\">"
			+ "<tr><td height=15></td></tr><tr><td align=center><font name=\"hs12\" color=\"CDB67F\">МОИ НАПАРНИКИ</font></td></tr>"
			+ "<tr><td><center><img src=\"L2UI.SquareGray\" width=200 height=1></center></td></tr><tr><td height=10></td></tr>"
			+ "<tr><td align=center>" + content + "</td></tr><tr><td height=15></td></tr></table>"
			+ "</center></td></tr></table></body></html>";
	}
}
