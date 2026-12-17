package org.l2jmobius.gameserver.managers.phantom;

import org.l2jmobius.gameserver.entity.WorldObject;
import org.l2jmobius.gameserver.entity.actor.Playable;
import org.l2jmobius.gameserver.entity.actor.Player;
import org.l2jmobius.gameserver.mechanics.skill.Skill;

/**
 * Stable public entry point injected into the native AutoUse pre-cast gate.
 * Non-player actors and all non-personal-companion players retain native behavior.
 */
public final class HighFiveAutoUseHook
{
    private HighFiveAutoUseHook()
    {
    }

    public static boolean allow(Playable playable, WorldObject target, Skill skill)
    {
        if ((playable == null) || !playable.isPlayer())
        {
            return true;
        }
        final Player player = playable.asPlayer();
        return HighFiveNativeSkillAdapter.preferAutoSkill(player, target, skill);
    }
}
