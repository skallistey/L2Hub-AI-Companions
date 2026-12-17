package org.l2jmobius.gameserver.managers.phantom;

import java.util.List;
import java.util.Optional;

import org.l2jmobius.gameserver.entity.WorldObject;
import org.l2jmobius.gameserver.entity.actor.Creature;
import org.l2jmobius.gameserver.entity.actor.Player;
import org.l2jmobius.gameserver.mechanics.skill.Skill;
import org.l2jmobius.gameserver.ai.companions.brains.HighFiveProfessionBrain;
import org.l2jmobius.gameserver.ai.companions.brains.HighFiveSkillCatalog;
import org.l2jmobius.gameserver.ai.companions.brains.HighFiveSkillSelector;

/**
 * Narrow adapter from the High Five profession selector to verified native
 * L2Hub APIs. This first live integration is deliberately limited to hate
 * skills used by the personal companion party-threat tactic.
 */
final class HighFiveNativeSkillAdapter
{
    private HighFiveNativeSkillAdapter()
    {
    }

    static Skill selectHate(Player player, HighFiveProfessionBrain.Ability ability, Creature target)
    {
        if ((player == null) || (target == null))
        {
            return null;
        }
        final HighFiveSkillSelector.Situation situation = situation(player, target);
        final HighFiveSkillSelector.DetailedSkillState state = state(player, target, ability);
        final Optional<HighFiveSkillSelector.Selection> selected =
            HighFiveSkillSelector.select(player.getPlayerClass().getId(), ability, situation, state);
        return selected.map(value -> player.getKnownSkill(value.skillId)).orElse(null);
    }

    static boolean revalidateHate(Player player, HighFiveProfessionBrain.Ability ability,
        Skill skill, Creature target)
    {
        if ((player == null) || (skill == null) || (target == null)
            || (player.getKnownSkill(skill.getId()) == null))
        {
            return false;
        }
        return HighFiveSkillSelector.revalidate(player.getPlayerClass().getId(), ability,
            skill.getId(), situation(player, target), state(player, target, ability));
    }

    /**
     * Live gate used by native AutoUse before its existing useMagic call.
     * It ranks only candidates already present in this companion's native AutoUse queue.
     * Unknown/unmapped candidates fall through unchanged to preserve L2Hub behavior.
     */
    static boolean preferAutoSkill(Player player, WorldObject target, Skill candidate)
    {
        if ((player == null) || (candidate == null) || !PhantomManager.getInstance().isPhantom(player))
        {
            return true;
        }
        final PhantomTemplate template = PhantomData.getInstance().getTemplate(player.getName());
        if ((template == null) || template.isHunter() || template.isReaper() || PhantomSupport.isSupport(template))
        {
            return true;
        }

        final int classId = player.getPlayerClass().getId();
        final HighFiveProfessionBrain.Profile profile = HighFiveProfessionBrain.profile(classId);
        if (profile == null)
        {
            return true;
        }
        final HighFiveProfessionBrain.Ability ability = autoAttackAbility(profile.style, classId);
        if (ability == null)
        {
            return true;
        }
        final HighFiveSkillCatalog.Binding binding = HighFiveSkillCatalog.binding(ability);
        if ((binding == null) || (binding.kind != HighFiveSkillCatalog.BindingKind.SKILL_CANDIDATES)
            || binding.skills.stream().noneMatch(skill -> skill.id == candidate.getId()))
        {
            return true;
        }

        final List<Integer> queue = player.getAutoUseSettings().getAutoSkills();
        final HighFiveSkillSelector.Situation situation = autoSituation(player, target);
        final HighFiveSkillSelector.DetailedSkillState state = autoState(player, target, ability, queue);
        final Optional<HighFiveSkillSelector.Selection> selected =
            HighFiveSkillSelector.select(classId, ability, situation, state);
        return selected.isEmpty() || (selected.get().skillId == candidate.getId());
    }

    private static HighFiveProfessionBrain.Ability autoAttackAbility(HighFiveProfessionBrain.Style style, int classId)
    {
        return switch (style)
        {
            case SHIELD_TANK -> HighFiveProfessionBrain.Ability.TANK_CONTROL;
            // AoE clustering, dagger positioning and fist/charge state are not yet
            // available through this narrow adapter; leave those classes to native AutoUse.
            case POLEARM, FIST, DAGGER -> null;
            case HEAVY_MELEE -> classId == 88
                ? HighFiveProfessionBrain.Ability.DUELIST_COMBO : HighFiveProfessionBrain.Ability.HEAVY_ATTACK;
            case BOW -> HighFiveProfessionBrain.Ability.BOW_ATTACK;
            case CROSSBOW, KAMAEL_RANGED -> HighFiveProfessionBrain.Ability.CROSSBOW_ATTACK;
            case MAGE -> HighFiveProfessionBrain.Ability.MAGIC_NUKE;
            case SUMMONER -> HighFiveProfessionBrain.Ability.SUMMONER_NUKE;
            case DWARF -> HighFiveProfessionBrain.Ability.HEAVY_ATTACK;
            case KAMAEL_MELEE, KAMAEL_HYBRID -> HighFiveProfessionBrain.Ability.KAMAEL_ATTACK;
            default -> null;
        };
    }

    private static HighFiveSkillSelector.Situation autoSituation(Player player, WorldObject target)
    {
        final int hp = (int) ((player.getCurrentHp() * 100) / Math.max(1, player.getMaxHp()));
        final int distance = (target == null) ? 0 : (int) Math.ceil(player.calculateDistance2D(target));
        return new HighFiveSkillSelector.Situation(hp, (int) player.getCurrentMp(), 0,
            distance, HighFiveProfessionBrain.Weapon.OTHER, target != null);
    }

    private static HighFiveSkillSelector.DetailedSkillState autoState(Player player, WorldObject target,
        HighFiveProfessionBrain.Ability ability, List<Integer> queue)
    {
        return new HighFiveSkillSelector.DetailedSkillState()
        {
            private Skill skill(int skillId)
            {
                return queue.contains(skillId) ? player.getKnownSkill(skillId) : null;
            }

            @Override
            public boolean isLearned(int skillId)
            {
                return skill(skillId) != null;
            }

            @Override
            public boolean isReady(int skillId)
            {
                final Skill value = skill(skillId);
                return (value != null) && !player.isSkillDisabled(value)
                    && (player.getCurrentMp() >= mpCost(skillId, learnedLevel(skillId)));
            }

            @Override
            public int learnedLevel(int skillId)
            {
                final Skill value = skill(skillId);
                return value == null ? 0 : value.getLevel();
            }

            @Override
            public int mpCost(int skillId, int learnedLevel)
            {
                final Skill value = skill(skillId);
                return value == null ? Integer.MAX_VALUE
                    : value.getMpInitialConsume() + value.getMpConsume();
            }

            @Override
            public int minRange(int skillId, int learnedLevel)
            {
                return 0;
            }

            @Override
            public int maxRange(int skillId, int learnedLevel)
            {
                final Skill value = skill(skillId);
                if (value == null)
                {
                    return 0;
                }
                final int castRange = value.getCastRange();
                final int range = castRange > 0 ? castRange : value.getAffectRange();
                return range > 0 ? range : Integer.MAX_VALUE;
            }

            @Override
            public int minimumHpPercent(int skillId, int learnedLevel)
            {
                return 0;
            }

            @Override
            public int maximumHpPercent(int skillId, int learnedLevel)
            {
                return 100;
            }

            @Override
            public boolean weaponCompatible(int skillId, HighFiveProfessionBrain.Weapon weapon)
            {
                // The native Skill.checkCondition below owns weapon restrictions.
                return true;
            }

            @Override
            public boolean targetEligible(int skillId)
            {
                return (target != null) && target.isCreature() && !target.asCreature().isAlikeDead();
            }

            @Override
            public boolean targetResistantOrImmune(int skillId)
            {
                // This gate ranks offensive candidates only; native checks remain authoritative.
                return false;
            }

            @Override
            public boolean conditionsSatisfied(int skillId)
            {
                final Skill value = skill(skillId);
                return (value != null) && value.checkCondition(player, target, false);
            }

            @Override
            public int effectivenessScore(int skillId, int learnedLevel)
            {
                final Skill value = skill(skillId);
                return value == null ? Integer.MIN_VALUE
                    : (int) Math.round(PhantomCompat.skillPower(value) * 100.0);
            }

            @Override
            public String effectGroup(int skillId)
            {
                return null;
            }

            @Override
            public int activeEffectStrengthForGroup(String effectGroup)
            {
                return 0;
            }

            @Override
            public int effectStrength(int skillId)
            {
                return 0;
            }

            @Override
            public boolean exclusiveGroupOccupied(String group, int candidateSkillId)
            {
                return false;
            }
        };
    }

    private static HighFiveSkillSelector.Situation situation(Player player, Creature target)
    {
        final int hp = (int) ((player.getCurrentHp() * 100) / Math.max(1, player.getMaxHp()));
        final int distance = (int) Math.ceil(player.calculateDistance2D(target));
        return new HighFiveSkillSelector.Situation(hp, (int) player.getCurrentMp(), 0,
            distance, HighFiveProfessionBrain.Weapon.OTHER, true);
    }

    private static HighFiveSkillSelector.DetailedSkillState state(Player player, Creature target,
        HighFiveProfessionBrain.Ability ability)
    {
        return new HighFiveSkillSelector.DetailedSkillState()
        {
            private Skill skill(int skillId)
            {
                return player.getKnownSkill(skillId);
            }

            @Override
            public boolean isLearned(int skillId)
            {
                return skill(skillId) != null;
            }

            @Override
            public boolean isReady(int skillId)
            {
                final Skill value = skill(skillId);
                return (value != null) && !player.isSkillDisabled(value)
                    && (player.getCurrentMp() >= mpCost(skillId, learnedLevel(skillId)));
            }

            @Override
            public int learnedLevel(int skillId)
            {
                final Skill value = skill(skillId);
                return value == null ? 0 : value.getLevel();
            }

            @Override
            public int mpCost(int skillId, int learnedLevel)
            {
                final Skill value = skill(skillId);
                return value == null ? Integer.MAX_VALUE : (int) Math.ceil(
                    player.getStat().getMpConsume(value) + player.getStat().getMpInitialConsume(value));
            }

            @Override
            public int minRange(int skillId, int learnedLevel)
            {
                return 0;
            }

            @Override
            public int maxRange(int skillId, int learnedLevel)
            {
                final Skill value = skill(skillId);
                if (value == null)
                {
                    return 0;
                }
                final int range = (ability == HighFiveProfessionBrain.Ability.HATE_AREA)
                    ? value.getAffectRange() : value.getCastRange();
                return range > 0 ? range : Integer.MAX_VALUE;
            }

            @Override
            public int minimumHpPercent(int skillId, int learnedLevel)
            {
                return 0;
            }

            @Override
            public int maximumHpPercent(int skillId, int learnedLevel)
            {
                return 100;
            }

            @Override
            public boolean weaponCompatible(int skillId, HighFiveProfessionBrain.Weapon weapon)
            {
                // Native Skill.checkCondition below remains authoritative for weapon restrictions.
                return true;
            }

            @Override
            public boolean targetEligible(int skillId)
            {
                return !target.isAlikeDead();
            }

            @Override
            public boolean targetResistantOrImmune(int skillId)
            {
                // Hate skills have no debuff/effect stacking policy; native conditions are checked below.
                return false;
            }

            @Override
            public boolean conditionsSatisfied(int skillId)
            {
                final Skill value = skill(skillId);
                return (value != null) && value.checkCondition(player, target, false);
            }

            @Override
            public int effectivenessScore(int skillId, int learnedLevel)
            {
                final Skill value = skill(skillId);
                return value == null ? Integer.MIN_VALUE
                    : (int) Math.round(PhantomCompat.skillPower(value) * 100.0);
            }

            @Override
            public String effectGroup(int skillId)
            {
                return null;
            }

            @Override
            public int activeEffectStrengthForGroup(String effectGroup)
            {
                return 0;
            }

            @Override
            public int effectStrength(int skillId)
            {
                return 0;
            }

            @Override
            public boolean exclusiveGroupOccupied(String group, int candidateSkillId)
            {
                return false;
            }
        };
    }
}
