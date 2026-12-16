/*
 * L2Hub AI Companions overlay.
 * Shadow-only observer: records candidate tank-protection situations and NEVER
 * changes AI intention, target, movement, skills, inventory, or combat state.
 */
package org.l2jmobius.gameserver.managers.phantom;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.logging.Logger;

import org.l2jmobius.gameserver.entity.World;
import org.l2jmobius.gameserver.entity.WorldObject;
import org.l2jmobius.gameserver.entity.actor.Player;
import org.l2jmobius.gameserver.entity.actor.instance.Monster;

/** Read-only shadow collector for future personal-tank guard decisions. */
public final class CompanionTacticalOverlay
{
	private static final Logger LOGGER = Logger.getLogger(CompanionTacticalOverlay.class.getName());
	private static final int THREAT_SCAN_RANGE = 1200;
	private static final int MAX_RECORDED_THREATS = 3;
	private static final long LOG_INTERVAL = 5000L;
	private static final ConcurrentMap<Integer, Long> LAST_LOG = new ConcurrentHashMap<>();

	private CompanionTacticalOverlay()
	{
	}

	/**
	 * Observe the current party threat picture. No gameplay action is performed.
	 * @param phantom companion being observed
	 * @param owner companion owner
	 * @param template companion template
	 * @param mode current companion mode name
	 * @param now caller's tick timestamp
	 */
	public static void observe(Player phantom, Player owner, PhantomTemplate template, String mode, long now)
	{
		if ((phantom == null) || (owner == null) || (template == null)
			|| (template.getRole() != PhantomTemplate.Role.TANK)
			|| phantom.isDead() || phantom.isTeleporting() || owner.isTeleporting()
			|| phantom.isCastingNow() || !phantom.isInParty()
			|| !phantom.getParty().containsPlayer(owner))
		{
			return;
		}

		final StringBuilder threats = new StringBuilder();
		int count = 0;
		for (Monster monster : World.getVisibleObjectsInRange(phantom, Monster.class, THREAT_SCAN_RANGE))
		{
			if (monster.isAlikeDead() || !monster.isInCombat())
			{
				continue;
			}

			// getTarget() may be stale while AttackableAI is fighting.
			final WorldObject victim = PhantomHunterOutfit.victimOf(monster);
			if (!(victim instanceof Player) || !phantom.getParty().containsPlayer((Player) victim))
			{
				continue;
			}

			if (count > 0)
			{
				threats.append("; ");
			}
			threats.append(monster.getName()).append("->")
				.append(((Player) victim).getName()).append("@")
				.append((int) phantom.calculateDistance2D(monster));
			count++;
			if (count >= MAX_RECORDED_THREATS)
			{
				break;
			}
		}

		if (count == 0)
		{
			return;
		}

		final int objectId = phantom.getObjectId();
		final Long previous = LAST_LOG.get(objectId);
		if ((previous != null) && ((now - previous.longValue()) < LOG_INTERVAL))
		{
			return;
		}
		LAST_LOG.put(objectId, now);

		final boolean modeAllowsFutureGuard = !"STAY".equals(mode);
		LOGGER.info("Shadow companion threat: buddy=" + phantom.getName()
			+ ", owner=" + owner.getName()
			+ ", role=TANK, mode=" + mode
			+ ", futureGuardCandidate=" + modeAllowsFutureGuard
			+ ", threats=" + threats);
	}
}
