package org.l2jmobius.gameserver.ai.companions.brains;

import java.util.EnumSet;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.Set;

/**
 * Bridges profession skill policy to a live companion skill snapshot.
 *
 * <p>The class tree is only an eligibility filter. A skill is exposed to the
 * brain only when the individual companion has actually learned it. Readiness
 * is sampled separately, and the selected ID is resolved again immediately
 * before execution to avoid stale cooldown decisions.</p>
 */
public final class HighFiveSkillResolver
{
    /** Minimal runtime view; the L2Hub adapter must read the companion's own skill list and reuse time. */
    public interface SkillState
    {
        boolean isLearned(int skillId);
        boolean isReady(int skillId);
    }

    private HighFiveSkillResolver()
    {
    }

    /**
     * Populates symbolic brain abilities from actual learned/ready skills.
     * Native commands are marked available without pretending they are cast skills.
     * CLASS_SPECIFIC_REVIEW bindings stay unavailable until explicitly mapped.
     */
    public static void populateContext(int classId, SkillState state,
        HighFiveProfessionBrain.Context.Builder builder)
    {
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(builder, "builder");
        if (HighFiveProfessionBrain.profile(classId) == null)
        {
            return;
        }

        for (var entry : HighFiveSkillCatalog.all().entrySet())
        {
            final HighFiveProfessionBrain.Ability ability = entry.getKey();
            final HighFiveSkillCatalog.Binding binding = entry.getValue();
            switch (binding.kind)
            {
                case NATIVE_COMMAND ->
                {
                    builder.knows(ability);
                    builder.ready(ability);
                }
                case CLASS_SPECIFIC_REVIEW ->
                {
                    // Intentionally unavailable: a review marker is not a usable skill.
                }
                case SKILL_CANDIDATES ->
                {
                    boolean learned = false;
                    boolean ready = false;
                    for (HighFiveSkillCatalog.Skill candidate : binding.skills)
                    {
                        if (!HighFiveProfessionSkillProfile.hasClassSkill(classId, candidate.id)
                            || !state.isLearned(candidate.id))
                        {
                            continue;
                        }
                        learned = true;
                        if (state.isReady(candidate.id))
                        {
                            ready = true;
                            break;
                        }
                    }
                    if (learned)
                    {
                        builder.knows(ability);
                    }
                    if (ready)
                    {
                        builder.ready(ability);
                    }
                }
            }
        }
    }

    /** First eligible skill in catalog priority order that this companion has learned and can use now. */
    public static OptionalInt resolveReadySkillId(int classId,
        HighFiveProfessionBrain.Ability ability, SkillState state)
    {
        Objects.requireNonNull(ability, "ability");
        Objects.requireNonNull(state, "state");
        if (HighFiveProfessionBrain.profile(classId) == null)
        {
            return OptionalInt.empty();
        }
        final HighFiveSkillCatalog.Binding binding = HighFiveSkillCatalog.binding(ability);
        if (binding.kind != HighFiveSkillCatalog.BindingKind.SKILL_CANDIDATES)
        {
            return OptionalInt.empty();
        }
        for (HighFiveSkillCatalog.Skill candidate : binding.skills)
        {
            if (HighFiveProfessionSkillProfile.hasClassSkill(classId, candidate.id)
                && state.isLearned(candidate.id)
                && state.isReady(candidate.id))
            {
                return OptionalInt.of(candidate.id);
            }
        }
        return OptionalInt.empty();
    }

    /** Revalidate the exact selected skill immediately before the native cast call. */
    public static boolean canExecute(int classId, int skillId, SkillState state)
    {
        Objects.requireNonNull(state, "state");
        return HighFiveProfessionBrain.profile(classId) != null
            && HighFiveProfessionSkillProfile.hasClassSkill(classId, skillId)
            && isCatalogCandidate(skillId)
            && state.isLearned(skillId)
            && state.isReady(skillId);
    }

    private static boolean isCatalogCandidate(int skillId)
    {
        return HighFiveSkillCatalog.all().values().stream()
            .filter(binding -> binding.kind == HighFiveSkillCatalog.BindingKind.SKILL_CANDIDATES)
            .anyMatch(binding -> binding.skills.stream().anyMatch(skill -> skill.id == skillId));
    }
}
