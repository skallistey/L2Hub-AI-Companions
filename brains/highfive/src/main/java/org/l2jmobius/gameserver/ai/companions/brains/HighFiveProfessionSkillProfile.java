package org.l2jmobius.gameserver.ai.companions.brains;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Verified third-profession skill acquisition data for Lineage 2 High Five.
 *
 * <p>This catalog contains the skills declared by each third-class XML tree.
 * It intentionally does not pretend to contain inherited first/second-class
 * skills or common/hero/subclass skills. The runtime must still check the
 * companion's actual learned skill list, level, cooldown, weapon and target.</p>
 */
public final class HighFiveProfessionSkillProfile
{
    private static final String RESOURCE = "/highfive-third-class-skills.tsv";
    private static final Map<Integer, Map<Integer, SkillEntry>> PROFILES = load();

    private HighFiveProfessionSkillProfile()
    {
    }

    /** One skill declaration from the profession's third-class tree. */
    public record SkillEntry(int classId, int parentClassId, int skillId, int maxSkillLevel,
        int minimumLearnLevel, boolean learnedByNpc, boolean learnedByForgottenScroll, String skillName)
    {
        public boolean canBeLearnedFromTrainer()
        {
            return learnedByNpc;
        }

        public boolean requiresForgottenScrollOnly()
        {
            return learnedByForgottenScroll && !learnedByNpc;
        }
    }

    /** Returns all third-class declarations for the requested High Five class ID. */
    public static Map<Integer, SkillEntry> skillsForClass(int classId)
    {
        return PROFILES.getOrDefault(classId, Map.of());
    }

    /** Finds a skill declared by this profession's own third-class tree. */
    public static Optional<SkillEntry> find(int classId, int skillId)
    {
        return Optional.ofNullable(skillsForClass(classId).get(skillId));
    }

    public static boolean declaresSkill(int classId, int skillId)
    {
        return skillsForClass(classId).containsKey(skillId);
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

    private static Map<Integer, Map<Integer, SkillEntry>> load()
    {
        final Map<Integer, Map<Integer, SkillEntry>> result = new LinkedHashMap<>();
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
                    final SkillEntry entry = new SkillEntry(classId, parentClassId, skillId, maxLevel,
                        learnLevel, learnedByNpc, learnedByFs, fields[7]);
                    final Map<Integer, SkillEntry> classSkills = result.computeIfAbsent(classId,
                        ignored -> new LinkedHashMap<>());
                    if (classSkills.putIfAbsent(skillId, entry) != null)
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

        final Map<Integer, Map<Integer, SkillEntry>> immutable = new LinkedHashMap<>();
        result.forEach((classId, skills) -> immutable.put(classId, Collections.unmodifiableMap(skills)));
        return Collections.unmodifiableMap(immutable);
    }
}
