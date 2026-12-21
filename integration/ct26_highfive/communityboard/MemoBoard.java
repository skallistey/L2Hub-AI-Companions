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

/**
 * Personal companion control board. A command is always sent to the selected
 * owned party member; no group-wide order is issued from this page.
 */
public class MemoBoard implements IParseBoardHandler
{
	private static final String COMMAND = "_bbsmemo";
	private static final String NAVIGATION_PATH = "data/html/CommunityBoard/Custom/navigation.html";
	private static final String[] COMMANDS = { COMMAND };
	private static final int MAX_PANELS = 8;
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
					final String error = PhantomUi.handle(player, action, selected);
					if (error != null)
					{
						player.sendMessage(error);
					}
					// Native inventory action sends client inventory packets; do not overwrite them with Memo HTML.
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
		final StringBuilder html = new StringBuilder(3500);
		html.append("<table width=600 cellpadding=2 cellspacing=1 bgcolor=202020>");
		html.append("<tr><td align=center><font color=LEVEL>УПРАВЛЕНИЕ НАПАРНИКАМИ</font></td></tr>");
		if (selected == null)
		{
			html.append("<tr><td align=center>В группе пока нет личных напарников.</td></tr>");
			html.append("</table>");
			return html.toString();
		}

		final PhantomTemplate chosen = find(companions, selected);
		final Player phantom = chosen == null ? null : PhantomManager.getInstance().getPhantom(chosen);
		html.append("<tr><td align=center><font color=LEVEL>Выбран: ")
			.append(selected).append("</font></td></tr>");
		html.append("<tr><td><table width=600 cellpadding=1 cellspacing=1>");
		int commandColumn = 0;
		html.append("<tr>");
		if ((chosen != null) && (chosen.getRole() != PhantomTemplate.Role.HEALER) && (chosen.getRole() != PhantomTemplate.Role.BUFFER))
		{
			commandButton(html, "В бой", "assist", selected);
			commandColumn++;
		}
		commandButton(html, "Следуй за мной", "follow", selected);
		commandColumn++;
		commandButton(html, "Стой здесь", "stay", selected);
		commandColumn++;
		commandButton(html, "Сесть", "sit", selected);
		commandColumn++;
		if (commandColumn == 4)
		{
			html.append("</tr><tr>");
			commandColumn = 0;
		}
		commandButton(html, "Встать", "stand", selected);
		commandColumn++;
		if ((chosen != null) && (chosen.getRole() == PhantomTemplate.Role.HEALER))
		{
			commandButton(html, "Хильни", "heal", selected);
			commandColumn++;
			commandButton(html, "Воскрешение", "res", selected);
			commandColumn++;
		}
		if ((chosen != null) && (chosen.getRole() == PhantomTemplate.Role.BUFFER))
		{
			commandButton(html, "Баффни", "buff", selected);
			commandColumn++;
			commandButton(html, "Воскрешение", "res", selected);
			commandColumn++;
		}
		if ((chosen != null) && (phantom != null))
		{
			commandButton(html, "Баффы себе", "selfbuff", selected);
			commandColumn++;
			html.append("<td><button value=\"Инвентарь\" action=\"bypass ").append(COMMAND).append(" inventory\" width=88 height=22 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\"></td>");
			commandColumn++;
		}
		commandButton(html, "Отпустить", "dismiss", selected);
		commandColumn++;
		while (commandColumn++ < 4)
		{
			html.append("<td></td>");
		}
		html.append("</tr></table></td></tr>");
		html.append("</td></tr></table><br>");

		html.append("<table width=600 cellpadding=2 cellspacing=1 bgcolor=202020>");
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
			html.append("<td width=300 valign=top><table width=292 cellpadding=2 cellspacing=1 bgcolor=")
				.append(active ? "404020" : "181818").append("><tr><td align=center>");
			html.append("<button value=\"").append(active ? "▶ " : "").append(template.getName())
				.append("\" action=\"bypass ").append(COMMAND).append(" select ")
				.append(template.getName()).append("\" width=280 height=22 back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
			if (member != null)
			{
				html.append("<br1><font color=B09878>Ур. ").append(member.getLevel()).append(" — ")
					.append(member.getPlayerClass().name().replace('_', ' ')).append("</font>");
				html.append("<br1>HP ").append(percent(member.getCurrentHp(), member.getMaxHp()))
					.append("%  MP ").append(percent(member.getCurrentMp(), member.getMaxMp()))
					.append("%  CP ").append(percent(member.getCurrentCp(), member.getMaxCp())).append("%");
			}
			html.append("<br1><font color=808080>")
				.append(PhantomCompanionManager.getInstance().describe(player, template))
				.append("</font></td></tr></table></td>");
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

	private static void commandButton(StringBuilder html, String label, String action, String target)
	{
		html.append("<button value=\"").append(label).append("\" action=\"bypass ")
			.append(COMMAND).append(" ").append(action).append("\" width=105 height=24 ")
			.append("back=\"L2UI_CT1.Button_DF_Down\" fore=\"L2UI_CT1.Button_DF\">");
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
