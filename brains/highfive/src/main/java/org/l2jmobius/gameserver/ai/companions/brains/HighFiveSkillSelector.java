package org.l2jmobius.gameserver.ai.companions.brains;

import java.util.Objects;
import java.util.Optional;

/**
 * Resolves a symbolic tactical ability to the most effective concrete skill
 * that this companion can legally use in the current situation.
 *
 * <p>All server-dependent facts (MP cost, range, weapon requirements, target
 * immunity/resistance, effect stacking and skill conditions) are supplied by
 * the L2Hub adapter. Missing facts must not be guessed by this policy layer.</p>
 */
public final class HighFiveSkillSelector
{
    /**
     * Extended live snapshot required for concrete skill selection.
     * Implementations should delegate condition checks to the native skill
     * and target APIs rather than duplicating game-server rules.
     */
    public interface DetailedSkillState extends HighFiveSkillResolver.SkillState
    {
        int learnedLevel(int skillId);
        int mpCost(int skillId, int learnedLevel);
        int minRange(int skillId, int learnedLevel);
        int maxRange(int skillId, int learnedLevel);
        int minimumHpPercent(int skillId, int learnedLevel);
        int maximumHpPercent(int skillId, int learnedLevel);
        boolean weaponCompatible(int skillId, HighFiveProfessionBrain.Weapon weapon);
        boolean targetEligible(int skillId);
        boolean targetResistantOrImmune(int skillId);
        boolean conditionsSatisfied(int skillId);
        int effectivenessScore(int skillId, int learnedLevel);
        /** Returns the native stack/effect slot, or null when the skill has no persistent effect. */
        String effectGroup(int skillId);
        int activeEffectStrengthForGroup(String effectGroup);
        int effectStrength(int skillId);
        boolean exclusiveGroupOccupied(String group, int candidateSkillId);
    }

    public static final class Situation
    {
        public final int hpPercent;
        public final int currentMp;
        public final int reservedMp;
        public final int distance;
        public final HighFiveProfessionBrain.Weapon weapon;
        public final boolean hasTarget;

        public Situation(int hpPercent, int currentMp, int reservedMp, int distance,
            HighFiveProfessionBrain.Weapon weapon, boolean hasTarget)
        {
            this.hpPercent = clamp(hpPercent);
            this.currentMp = Math.max(0, currentMp);
            this.reservedMp = Math.max(0, reservedMp);
            this.distance = Math.max(0, distance);
            this.weapon = Objects.requireNonNull(weapon, "weapon");
            this.hasTarget = hasTarget;
        }

        private static int clamp(int value)
        {
            return Math.max(0, Math.min(100, value));
        }
    }

    public static final class Selection
    {
        public final int skillId;
        public final int learnedLevel;
        public final int mpCost;
        public final int effectiveness;
        public final String reason;

        private Selection(int skillId, int learnedLevel, int mpCost, int effectiveness, String reason)
        {
            this.skillId = skillId;
            this.learnedLevel = learnedLevel;
            this.mpCost = mpCost;
            this.effectiveness = effectiveness;
            this.reason = reason;
        }
    }

    private HighFiveSkillSelector()
    {
    }

    /**
     * Selects the highest-scoring eligible candidate. Ties prefer the higher
     * learned level, then the catalog's explicit candidate order.
     */
    public static Optional<Selection> select(int classId, HighFiveProfessionBrain.Ability ability,
        Situation situation, DetailedSkillState state)
    {
        Objects.requireNonNull(ability, "ability");
        Objects.requireNonNull(situation, "situation");
        Objects.requireNonNull(state, "state");

        if (HighFiveProfessionBrain.profile(classId) == null)
        {
            return Optional.empty();
        }

        final HighFiveSkillCatalog.Binding binding = HighFiveSkillCatalog.binding(ability);
        if (binding.kind != HighFiveSkillCatalog.BindingKind.SKILL_CANDIDATES)
        {
            return Optional.empty();
        }

        Selection best = null;
        int bestOrder = Integer.MAX_VALUE;
        for (int index = 0; index < binding.skills.size(); index++)
        {
            final HighFiveSkillCatalog.Skill candidate = binding.skills.get(index);
            final int id = candidate.id;
            final String exclusiveGroup = exclusiveGroup(ability, id);
            if (!HighFiveProfessionSkillProfile.hasClassSkill(classId, id)
                || !state.isLearned(id) || !state.isReady(id))
            {
                continue;
            }

            final int level = state.learnedLevel(id);
            if (level <= 0 || !state.weaponCompatible(id, situation.weapon))
            {
                continue;
            }
            if (situation.hpPercent < state.minimumHpPercent(id, level)
                || situation.hpPercent > state.maximumHpPercent(id, level))
            {
                continue;
            }
            if (situation.currentMp - state.mpCost(id, level) < situation.reservedMp)
            {
                continue;
            }
            if (situation.distance < state.minRange(id, level)
                || situation.distance > state.maxRange(id, level))
            {
                continue;
            }
            if (requiresTarget(ability) && situation.hasTarget && (!state.targetEligible(id) || state.targetResistantOrImmune(id)))
            {
                continue;
            }
            if (!situation.hasTarget && requiresTarget(ability))
            {
                continue;
            }
            if (!state.conditionsSatisfied(id))
            {
                continue;
            }
            final String effectGroup = state.effectGroup(id);
            if (effectGroup != null
                && state.activeEffectStrengthForGroup(effectGroup) >= state.effectStrength(id))
            {
                continue;
            }
            if (exclusiveGroup != null && state.exclusiveGroupOccupied(exclusiveGroup, id))
            {
                continue;
            }

            final int score = state.effectivenessScore(id, level);
            if (best == null || score > best.effectiveness
                || score == best.effectiveness && level > best.learnedLevel
                || score == best.effectiveness && level == best.learnedLevel && index < bestOrder)
            {
                best = new Selection(id, level, state.mpCost(id, level), score,
                    "Highest effective eligible learned skill; native conditions, target, weapon, range, MP reserve and effect conflicts passed.");
                bestOrder = index;
            }
        }
        return Optional.ofNullable(best);
    }

    /** Rechecks the exact chosen candidate immediately before the native cast. */
    public static boolean revalidate(int classId, HighFiveProfessionBrain.Ability ability,
        int skillId, Situation situation, DetailedSkillState state)
    {
        Objects.requireNonNull(ability, "ability");
        Objects.requireNonNull(situation, "situation");
        Objects.requireNonNull(state, "state");
        if (HighFiveProfessionBrain.profile(classId) == null
            || !HighFiveProfessionSkillProfile.hasClassSkill(classId, skillId))
        {
            return false;
        }

        final HighFiveSkillCatalog.Binding binding = HighFiveSkillCatalog.binding(ability);
        if (binding.kind != HighFiveSkillCatalog.BindingKind.SKILL_CANDIDATES
            || binding.skills.stream().noneMatch(candidate -> candidate.id == skillId)
            || !state.isLearned(skillId) || !state.isReady(skillId))
        {
            return false;
        }

        final int level = state.learnedLevel(skillId);
        final String exclusiveGroup = exclusiveGroup(ability, skillId);
        final String effectGroup = state.effectGroup(skillId);
        return level > 0
            && state.weaponCompatible(skillId, situation.weapon)
            && situation.hpPercent >= state.minimumHpPercent(skillId, level)
            && situation.hpPercent <= state.maximumHpPercent(skillId, level)
            && situation.currentMp - state.mpCost(skillId, level) >= situation.reservedMp
            && situation.distance >= state.minRange(skillId, level)
            && situation.distance <= state.maxRange(skillId, level)
            && (!requiresTarget(ability) || situation.hasTarget)
            && (!requiresTarget(ability) || !situation.hasTarget
                || state.targetEligible(skillId) && !state.targetResistantOrImmune(skillId))
            && state.conditionsSatisfied(skillId)
            && (effectGroup == null
                || state.activeEffectStrengthForGroup(effectGroup) < state.effectStrength(skillId))
            && (exclusiveGroup == null || !state.exclusiveGroupOccupied(exclusiveGroup, skillId));
    }

    private static boolean requiresTarget(HighFiveProfessionBrain.Ability ability)
    {
        return switch (ability)
        {
            case BASIC_ATTACK, SUMMON_ATTACK, SUMMON_CREATE, BUFF_PHYSICAL, BUFF_MAGICAL,
                BUFF_GROUP, SONG, DANCE, ARCANE_POWER, ARCANE_AGILITY, TANK_STANCE,
                SHIELD_DEFENCE, FIST_TOTEM_DEFENCE, FIST_TOTEM_DAMAGE, FIST_FURY,
                TITAN_FRENZY, TITAN_GUTS, SELF_DEFENCE, KAMAEL_BUFF, KAMAEL_TRANSFORM -> false;
            default -> true;
        };
    }

    private static String exclusiveGroup(HighFiveProfessionBrain.Ability ability, int skillId)
    {
        if (ability == HighFiveProfessionBrain.Ability.FIST_TOTEM_DEFENCE
            || ability == HighFiveProfessionBrain.Ability.FIST_TOTEM_DAMAGE)
        {
            return "FIST_TOTEM";
        }
        // These skills also appear in SHIELD_DEFENCE; classify by ID as well.
        if (ability == HighFiveProfessionBrain.Ability.TANK_STANCE
            || skillId == 288 || skillId == 318 || skillId == 339 || skillId == 340 || skillId == 322)
        {
            return "TANK_STANCE";
        }
        return null;
    }
}
