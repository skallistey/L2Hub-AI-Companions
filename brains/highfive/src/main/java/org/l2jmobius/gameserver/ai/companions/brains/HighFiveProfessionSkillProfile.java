package org.l2jmobius.gameserver.ai.companions.brains;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Verified High Five class skill acquisition data, flattened through the
 * starting, first, second and third profession parent chain.
 *
 * <p>The source is the High Five datapack's class skill trees. This catalog
 * describes what a class tree permits; it is not proof that an individual
 * companion has actually learned a skill or can cast it at this moment.</p>
 */
public final class HighFiveProfessionSkillProfile
{
    private static final String RESOURCE = "/highfive-class-skill-trees.tsv";
    private static final Map<Integer, ClassTree> CLASS_TREES = loadClassTrees();
    private static final Map<Integer, Map<Integer, SkillEntry>> PROFILES = buildProfessionProfiles();

    private HighFiveProfessionSkillProfile()
    {
    }

    /** Effective skill declaration available somewhere in a profession's inherited class tree. */
    public record SkillEntry(int professionClassId, int declaredByClassId, int skillId,
        int maxSkillLevel, int minimumLearnLevel, boolean learnedByNpc,
        boolean learnedByForgottenScroll, String skillName)
    {
        public boolean canBeLearnedFromTrainer()
        {
            return learnedByNpc;
        }

        public boolean canBeLearnedFromForgottenScroll()
        {
            return learnedByForgottenScroll;
        }

        public boolean requiresForgottenScrollOnly()
        {
            return learnedByForgottenScroll && !learnedByNpc;
        }

        public boolean isDeclaredByThirdProfession()
        {
            return declaredByClassId == professionClassId;
        }
    }

    private record RawSkill(int skillId, int maxSkillLevel, int minimumLearnLevel,
        boolean learnedByNpc, boolean learnedByForgottenScroll, String skillName)
    {
    }

    private static final class ClassTree
    {
        private final int classId;
        private final int parentClassId;
        private final Map<Integer, RawSkill> skills = new LinkedHashMap<>();

        private ClassTree(int classId, int parentClassId)
        {
            this.classId = classId;
            this.parentClassId = parentClassId;
        }
    }

    /** All skills inherited by the requested third profession, keyed by skill ID. */
    public static Map<Integer, SkillEntry> skillsForClass(int classId)
    {
        return PROFILES.getOrDefault(classId, Map.of());
    }

    public static Optional<SkillEntry> find(int classId, int skillId)
    {
        return Optional.ofNullable(skillsForClass(classId).get(skillId));
    }

    /** True when the skill is present in this profession's full inherited class tree. */
    public static boolean hasClassSkill(int classId, int skillId)
    {
        return skillsForClass(classId).containsKey(skillId);
    }

    /** Returns every supported third profession whose inherited class tree contains the skill. */
    public static Set<Integer> professionsWithSkill(int skillId)
    {
        final Set<Integer> result = new LinkedHashSet<>();
        PROFILES.forEach((classId, skills) ->
        {
            if (skills.containsKey(skillId))
            {
                result.add(classId);
            }
        });
        return Collections.unmodifiableSet(result);
    }

    /** True only when the skill is declared by this exact third-class XML, not inherited. */
    public static boolean isThirdClassSpecificSkill(int classId, int skillId)
    {
        return find(classId, skillId).map(SkillEntry::isDeclaredByThirdProfession).orElse(false);
    }

    public static int maximumSkillLevel(int classId, int skillId)
    {
        return find(classId, skillId).map(SkillEntry::maxSkillLevel).orElse(0);
    }

    public static int minimumLearnLevel(int classId, int skillId)
    {
        return find(classId, skillId).map(SkillEntry::minimumLearnLevel).orElse(-1);
    }

    public static boolean canLearnFromTrainer(int classId, int skillId)
    {
        return find(classId, skillId).map(SkillEntry::learnedByNpc).orElse(false);
    }

    public static boolean canLearnFromForgottenScroll(int classId, int skillId)
    {
        return find(classId, skillId).map(SkillEntry::learnedByForgottenScroll).orElse(false);
    }

    public static int professionCount()
    {
        return PROFILES.size();
    }

    /** The number of distinct class trees imported from the datapack. */
    public static int classTreeCount()
    {
        return CLASS_TREES.size();
    }

    private static Map<Integer, ClassTree> loadClassTrees()
    {
        final Map<Integer, ClassTree> result = new LinkedHashMap<>();
        try (InputStream stream = HighFiveProfessionSkillProfile.class.getResourceAsStream(RESOURCE))
        {
            if (stream == null)
            {
                throw new IllegalStateException("Missing class skill data resource: " + RESOURCE);
            }
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8)))
            {
                String line;
                int lineNumber = 0;
                while ((line = reader.readLine()) != null)
                {
                    lineNumber++;
                    if (line.isBlank() || line.startsWith("#"))
                    {
                        continue;
                    }
                    final String[] fields = line.split("\\t", -1);
                    if (fields.length != 8)
                    {
                        throw new IllegalStateException("Invalid skill data at " + RESOURCE + ":" + lineNumber);
                    }
                    final int classId = Integer.parseInt(fields[0]);
                    final int parentClassId = Integer.parseInt(fields[1]);
                    final int skillId = Integer.parseInt(fields[2]);
                    final int maxLevel = Integer.parseInt(fields[3]);
                    final int learnLevel = Integer.parseInt(fields[4]);
                    final boolean learnedByNpc = Boolean.parseBoolean(fields[5]);
                    final boolean learnedByFs = Boolean.parseBoolean(fields[6]);
                    final ClassTree tree = result.computeIfAbsent(classId,
                        ignored -> new ClassTree(classId, parentClassId));
                    if (tree.parentClassId != parentClassId)
                    {
                        throw new IllegalStateException("Conflicting parent class for " + classId);
                    }
                    final RawSkill skill = new RawSkill(skillId, maxLevel, learnLevel,
                        learnedByNpc, learnedByFs, fields[7]);
                    if (tree.skills.putIfAbsent(skillId, skill) != null)
                    {
                        throw new IllegalStateException("Duplicate class/skill entry: " + classId + "/" + skillId);
                    }
                }
            }
        }
        catch (IOException | NumberFormatException exception)
        {
            throw new ExceptionInInitializerError(exception);
        }
        return Collections.unmodifiableMap(result);
    }

    private static Map<Integer, Map<Integer, SkillEntry>> buildProfessionProfiles()
    {
        final Map<Integer, Map<Integer, SkillEntry>> profiles = new LinkedHashMap<>();
        for (HighFiveProfessionBrain.Profile profession : HighFiveProfessionBrain.profiles())
        {
            final List<ClassTree> chain = inheritedChain(profession.classId);
            final Map<Integer, SkillEntry> effective = new LinkedHashMap<>();
            for (ClassTree tree : chain)
            {
                for (RawSkill raw : tree.skills.values())
                {
                    final SkillEntry previous = effective.get(raw.skillId());
                    if (previous == null)
                    {
                        effective.put(raw.skillId(), new SkillEntry(profession.classId, tree.classId,
                            raw.skillId(), raw.maxSkillLevel(), raw.minimumLearnLevel(),
                            raw.learnedByNpc(), raw.learnedByForgottenScroll(), raw.skillName()));
                    }
                    else
                    {
                        effective.put(raw.skillId(), new SkillEntry(profession.classId, tree.classId,
                            raw.skillId(), Math.max(previous.maxSkillLevel(), raw.maxSkillLevel()),
                            Math.min(previous.minimumLearnLevel(), raw.minimumLearnLevel()),
                            previous.learnedByNpc() || raw.learnedByNpc(),
                            previous.learnedByForgottenScroll() || raw.learnedByForgottenScroll(),
                            raw.skillName()));
                    }
                }
            }
            profiles.put(profession.classId, Collections.unmodifiableMap(effective));
        }
        return Collections.unmodifiableMap(profiles);
    }

    /** Builds the same root-to-leaf inheritance order used by the Mobius skill tree loader. */
    private static List<ClassTree> inheritedChain(int classId)
    {
        final List<ClassTree> reverse = new ArrayList<>();
        final Set<Integer> visited = new LinkedHashSet<>();
        int currentId = classId;
        while (currentId >= 0)
        {
            if (!visited.add(currentId))
            {
                throw new IllegalStateException("Cycle in High Five class parent chain at " + currentId);
            }
            final ClassTree tree = CLASS_TREES.get(currentId);
            if (tree == null)
            {
                throw new IllegalStateException("Missing High Five parent class tree " + currentId
                    + " for profession " + classId);
            }
            reverse.add(tree);
            currentId = tree.parentClassId;
        }
        Collections.reverse(reverse);
        return reverse;
    }
}
