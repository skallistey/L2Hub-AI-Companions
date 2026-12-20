package handlers.bypass.communityboard;

import org.l2jmobius.gameserver.cache.HtmCache;
import org.l2jmobius.gameserver.config.custom.PhantomsConfig;
import org.l2jmobius.gameserver.entity.actor.Player;
import org.l2jmobius.gameserver.handler.CommunityBoardHandler;
import org.l2jmobius.gameserver.handler.IParseBoardHandler;
import org.l2jmobius.gameserver.managers.phantom.PhantomUi;

/**
 * L2Hub: переиспользует штатную вкладку Community Board Memo как отдельную панель личных напарников.
 * Стандартная доска L2Hub и команда .buddy не затрагиваются.
 */
public class MemoBoard implements IParseBoardHandler
{
	private static final String COMMAND = "_bbsmemo";
	private static final String NAVIGATION_PATH = "data/html/CommunityBoard/Custom/navigation.html";
	private static final String[] COMMANDS =
	{
		COMMAND
	};

	@Override
	public String[] getCommandList()
	{
		return COMMANDS;
	}

	@Override
	public boolean onCommand(String command, Player player)
	{
		final String[] args = command.strip().split("\\s+");
		final String content;
		if (!PhantomsConfig.PHANTOMS_ENABLED)
		{
			content = "Напарники выключены (EnablePhantoms в Phantoms.ini).";
		}
		else
		{
			if (args.length > 1)
			{
				final String error = PhantomUi.handle(player, args[1], args.length > 2 ? args[2] : null);
				if (error != null)
				{
					player.sendMessage(error);
				}
			}
			content = PhantomUi.render(player, "bypass " + COMMAND);
		}
		CommunityBoardHandler.separateAndSend(page(player, content), player);
		return false;
	}

	private static String page(Player player, String content)
	{
		final String navigation = HtmCache.getInstance().getHtm(player, NAVIGATION_PATH);
		return "<html><body><table width=700><tr><td height=10></td></tr></table><table width=20><tr><td valign=top>"
			+ (navigation != null ? navigation : "")
			+ "</td><td valign=top><center>"
			+ "<table border=0 cellpadding=0 cellspacing=0 width=555 background=\"L2UI_CT1.Windows_DF_TooltipBG\">"
			+ "<tr><td height=15></td></tr><tr><td align=center><font name=\"hs12\" color=\"CDB67F\">МОИ НАПАРНИКИ</font></td></tr>"
			+ "<tr><td><center><img src=\"L2UI.SquareGray\" width=200 height=1></center></td></tr><tr><td height=10></td></tr>"
			+ "<tr><td align=center>" + content + "</td></tr><tr><td height=15></td></tr></table>"
			+ "</center></td></tr></table></body></html>";
	}
}
