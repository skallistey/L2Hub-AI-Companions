package org.l2jmobius.gameserver.managers.phantom;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Locale;

import org.l2jmobius.gameserver.entity.actor.Player;
import org.l2jmobius.gameserver.entity.item.enums.BodyPart;
import org.l2jmobius.gameserver.entity.item.instance.Item;
import org.l2jmobius.gameserver.entity.itemcontainer.Inventory;

/**
 * High Five epic jewelry preferences for personal companions.
 * The server's normal loot evaluator remains the fallback for non-epic jewelry.
 */
public final class PersonalEpicJewelryManager
{
    private static final int[] RING_SLOTS = { Inventory.PAPERDOLL_LFINGER, Inventory.PAPERDOLL_RFINGER };
    private static final int[] EAR_SLOTS = { Inventory.PAPERDOLL_LEAR, Inventory.PAPERDOLL_REAR };

    private PersonalEpicJewelryManager()
    {
    }

    public static int equipPreferred(Player companion, PhantomTemplate template)
    {
        if ((companion == null) || (template == null) || !PersonalCompanions.personal(template) || !companion.isOnline())
        {
            return 0;
        }

        final int classId = template.getClassId(99);
        final List<Item> items = new ArrayList<>(companion.getInventory().getItems());
        int changed = 0;
        changed += equipGroup(companion, items, RING_SLOTS, classId, "RING");
        changed += equipGroup(companion, items, EAR_SLOTS, classId, "EARRING");
        changed += equipGroup(companion, items, new int[] { Inventory.PAPERDOLL_NECK }, classId, "NECKLACE");
        if (changed > 0)
        {
            PhantomCompat.refreshExpertisePenalty(companion);
            companion.broadcastUserInfo();
        }
        return changed;
    }

    /** True when this item belongs to one of the role-prioritized High Five epic jewelry groups. */
    public static boolean isPriorityJewelry(Item item)
    {
        if ((item == null) || (item.getTemplate().getBodyPart() == null))
        {
            return false;
        }
        final String slot = preferenceSlot(item.getTemplate().getBodyPart());
        return (slot != null) && JewelryRules.isEpic(slot, item.getId(), normalize(item.getTemplate().getName()));
    }

    /** Higher values mean a better profession-specific epic preference loaded from armor-set-preferences.json. */
    public static int preferenceRank(Item candidate, PhantomTemplate template)
    {
        if ((candidate == null) || (template == null))
        {
            return 0;
        }
        return preferenceRank(candidate, template.getClassId(99));
    }

    private static int preferenceRank(Item candidate, int classId)
    {
        final String slot = preferenceSlot(candidate.getTemplate().getBodyPart());
        if (slot == null)
        {
            return 0;
        }
        return JewelryRules.rank(classId, slot, candidate.getId(), normalize(candidate.getTemplate().getName()));
    }

    /** Uses the same JSON rules as self-equipping and party redistribution. */
    public static boolean isPreferredUpgrade(Item candidate, Player companion, PhantomTemplate template)
    {
        if ((candidate == null) || (companion == null) || (template == null) || !isConfiguredJewelry(candidate, template))
        {
            return false;
        }
        final int candidateRank = preferenceRank(candidate, template);
        if (candidateRank <= 0)
        {
            return false;
        }
        final int[] slots = slotsFor(candidate.getTemplate().getBodyPart());
        for (int slot : slots)
        {
            final Item worn = companion.getInventory().getPaperdollItem(slot);
            if ((worn == null) || (candidateRank > preferenceRank(worn, template.getClassId(99))))
            {
                return true;
            }
        }
        return false;
    }

    public static boolean isConfiguredJewelry(Item item, PhantomTemplate template)
    {
        return (item != null) && (template != null) && (preferenceRank(item, template) > 0);
    }

    private static int equipGroup(Player companion, List<Item> items, int[] slots, int classId, String category)
    {
        int changed = 0;

        // Prevent one epic item template from occupying both finger/ear slots.
        // Ordinary duplicate rings/earrings are deliberately unaffected.
        if (slots.length == 2)
        {
            final Item left = companion.getInventory().getPaperdollItem(slots[0]);
            final Item right = companion.getInventory().getPaperdollItem(slots[1]);
            if ((left != null) && (right != null) && isPriorityJewelry(left) && isPriorityJewelry(right) && (left.getId() == right.getId()))
            {
                companion.getInventory().unEquipItemInSlot(slots[1]);
                changed++;
            }
        }

        for (int slot : slots)
        {
            Item best = null;
            int bestRank = 0;
            for (Item candidate : items)
            {
                if (!candidate.isEquipable() || candidate.isEquipped() || (candidate.getTemplate().getBodyPart() == null) || !fits(candidate.getTemplate().getBodyPart(), slots))
                {
                    continue;
                }
                final int rank = preferenceRank(candidate, classId);
                if ((rank <= 0) || (isPriorityJewelry(candidate) && (slots.length == 2) && isSameItemWornInOtherSlot(companion, candidate.getId(), slot, slots)))
                {
                    continue;
                }
                if (rank > bestRank)
                {
                    best = candidate;
                    bestRank = rank;
                }
            }

            final Item worn = companion.getInventory().getPaperdollItem(slot);
            final int wornRank = (worn == null) ? 0 : preferenceRank(worn, classId);
            if ((best != null) && (bestRank > wornRank))
            {
                if (worn != null)
                {
                    companion.getInventory().unEquipItemInSlot(slot);
                }
                companion.getInventory().equipItem(best);
                if (best.isEquipped())
                {
                    changed++;
                }
                else if (worn != null)
                {
                    companion.getInventory().equipItem(worn);
                }
            }
        }
        return changed;
    }

    private static String preferenceSlot(BodyPart part)
    {
        if ((part == BodyPart.R_FINGER) || (part == BodyPart.L_FINGER) || (part == BodyPart.LR_FINGER))
        {
            return "RING";
        }
        if ((part == BodyPart.R_EAR) || (part == BodyPart.L_EAR) || (part == BodyPart.LR_EAR))
        {
            return "EARRING";
        }
        return part == BodyPart.NECK ? "NECKLACE" : null;
    }

    private static int[] slotsFor(BodyPart part)
    {
        if ("RING".equals(preferenceSlot(part)))
        {
            return RING_SLOTS;
        }
        if ("EARRING".equals(preferenceSlot(part)))
        {
            return EAR_SLOTS;
        }
        return "NECKLACE".equals(preferenceSlot(part)) ? new int[] { Inventory.PAPERDOLL_NECK } : new int[0];
    }

    private static final class JewelryRules
    {
        private static volatile Map<String, Integer> RANKS = Map.of();
        private static volatile java.util.Set<String> EPIC_KEYS = java.util.Set.of();
        private static volatile long MODIFIED = Long.MIN_VALUE;
        private static volatile long CHECK_AT;

        private static int rank(int classId, String slot, int itemId, String normalizedName)
        {
            reload();
            final String itemKey = "id:" + itemId;
            final String nameKey = "name:" + normalizedName;
            return RANKS.getOrDefault(classId + "|" + slot + "|" + itemKey,
                RANKS.getOrDefault(classId + "|" + slot + "|" + nameKey,
                    RANKS.getOrDefault("0|" + slot + "|" + itemKey, RANKS.getOrDefault("0|" + slot + "|" + nameKey, 0))));
        }

        private static boolean isEpic(String slot, int itemId, String normalizedName)
        {
            reload();
            return EPIC_KEYS.contains("*|" + slot + "|id:" + itemId)
                || EPIC_KEYS.contains("*|" + slot + "|name:" + normalizedName);
        }

        private static synchronized void reload()
        {
            final long now = System.currentTimeMillis();
            if (now < CHECK_AT)
            {
                return;
            }
            CHECK_AT = now + 1000;
            try
            {
                final java.nio.file.Path file = PersonalArmorSetManager.preferencesFile();
                if (!java.nio.file.Files.isRegularFile(file))
                {
                    return;
                }
                final long modified = java.nio.file.Files.getLastModifiedTime(file).toMillis();
                if (modified == MODIFIED)
                {
                    return;
                }
                final String json = java.nio.file.Files.readString(file, java.nio.charset.StandardCharsets.UTF_8);
                final Map<String, Integer> parsed = new java.util.HashMap<>();
                final java.util.Set<String> epicKeys = new java.util.HashSet<>();
                if (java.util.regex.Pattern.compile("\"version\"\\s*:\\s*3").matcher(json).find())
                {
                    final String professions = PersonalArmorSetManager.jsonObjectValue(json, "professions");
                    if (professions != null)
                    {
                        for (Map.Entry<String, String> profession : PersonalArmorSetManager.jsonObjectEntries(professions).entrySet())
                        {
                            final int classId = integer(profession.getValue(), "classId");
                            final String grades = PersonalArmorSetManager.jsonObjectValue(profession.getValue(), "grades");
                            if ((classId <= 0) || (grades == null)) continue;
                            for (Map.Entry<String, String> grade : PersonalArmorSetManager.jsonObjectEntries(grades).entrySet())
                            {
                                final String jewels = PersonalArmorSetManager.jsonObjectValue(grade.getValue(), "Jewels");
                                if (jewels == null) continue;
                                for (String type : new String[] { "epic", "standard" })
                                {
                                    final String group = PersonalArmorSetManager.jsonObjectValue(jewels, type);
                                    if (group == null) continue;
                                    for (String slotName : new String[] { "rings", "earrings", "necklaces" })
                                    {
                                        final String slot = slotName.equals("rings") ? "RING" : slotName.equals("earrings") ? "EARRING" : "NECKLACE";
                                        int rank = type.equals("epic") ? 1 : 100;
                                        for (String configuredName : PersonalArmorSetManager.jsonStringArray(group, slotName))
                                        {
                                            final var template = PersonalArmorSetManager.findTemplateByName(configuredName);
                                            if (template == null)
                                            {
                                                java.util.logging.Logger.getLogger(PersonalEpicJewelryManager.class.getName()).warning("Unknown jewelry preference in " + profession.getKey() + "/" + grade.getKey() + "/" + type + "/" + slotName + ": " + configuredName);
                                                continue;
                                            }
                                            if (!slot.equals(preferenceSlot(template.getBodyPart())) || !grade.getKey().equals(PersonalArmorSetManager.gradeFor(template)))
                                            {
                                                java.util.logging.Logger.getLogger(PersonalEpicJewelryManager.class.getName()).warning("Jewelry preference does not match ItemData slot/grade: " + configuredName + " (itemId=" + template.getId() + ")");
                                                continue;
                                            }
                                            final int value = 10000 - rank++;
                                            final String keyPrefix = classId + "|" + slot + "|";
                                            parsed.put(keyPrefix + "id:" + template.getId(), value);
                                            parsed.put(keyPrefix + "name:" + normalize(template.getName()), value);
                                            if (type.equals("epic"))
                                            {
                                                epicKeys.add("*|" + slot + "|id:" + template.getId());
                                                epicKeys.add("*|" + slot + "|name:" + normalize(template.getName()));
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                else
                {
                    final java.util.regex.Matcher array = java.util.regex.Pattern.compile("\"jewelryPreferences\"\\s*:\\s*\\[(.*?)]", java.util.regex.Pattern.DOTALL).matcher(json);
                if (!java.util.regex.Pattern.compile("\"version\"\\s*:\\s*3").matcher(json).find())
                {
                    if (!array.find())
                    {
                        return;
                    }
                    final java.util.regex.Matcher objects = java.util.regex.Pattern.compile("\\{([^{}]*)\\}").matcher(array.group(1));
                while (objects.find())
                {
                    final String object = objects.group(1);
                    final int id = integer(object, "classId");
                    final int rank = integer(object, "rank");
                    final int itemId = integer(object, "itemId");
                    final String category = string(object, "slot");
                    final String name = string(object, "item");
                    final boolean epic = bool(object, "epic");
                    if ((id >= 0) && (rank > 0) && (category != null) && ((itemId > 0) || (name != null)))
                    {
                        final String slot = category.toUpperCase(Locale.ROOT);
                        final String keyPrefix = id + "|" + slot + "|";
                        final int value = Math.max(1, 10000 - rank);
                        if (itemId > 0)
                        {
                            parsed.put(keyPrefix + "id:" + itemId, value);
                            if (epic) epicKeys.add("*|" + slot + "|id:" + itemId);
                        }
                        if (name != null)
                        {
                            final String normalized = normalize(name);
                            parsed.put(keyPrefix + "name:" + normalized, value);
                            if (epic) epicKeys.add("*|" + slot + "|name:" + normalized);
                        }
                    }
                }
                RANKS = Map.copyOf(parsed);
                EPIC_KEYS = java.util.Set.copyOf(epicKeys);
                MODIFIED = modified;
            }
            catch (Exception e)
            {
                java.util.logging.Logger.getLogger(PersonalEpicJewelryManager.class.getName()).warning("Could not reload epic jewelry preferences: " + e);
            }
        }

        private static int integer(String object, String key)
        {
            final java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"" + key + "\"\\s*:\\s*(\\d+)").matcher(object);
            return m.find() ? Integer.parseInt(m.group(1)) : 0;
        }

        private static boolean bool(String object, String key)
        {
            final java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"" + key + "\"\\s*:\\s*(true|false)", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(object);
            return m.find() && Boolean.parseBoolean(m.group(1));
        }

        private static String string(String object, String key)
        {
            final java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"" + key + "\"\\s*:\\s*\"([^\"]*)\"").matcher(object);
            return m.find() ? m.group(1) : null;
        }
    }

    private static boolean fits(BodyPart part, int[] slots)
    {
        if (slots.length == 1)
        {
            return part == BodyPart.NECK;
        }
        if (slots[0] == Inventory.PAPERDOLL_LFINGER)
        {
            return (part == BodyPart.LR_FINGER) || (part == BodyPart.R_FINGER);
        }
        return (part == BodyPart.LR_EAR) || (part == BodyPart.R_EAR) || (part == BodyPart.L_EAR);
    }

    private static boolean isSameItemWornInOtherSlot(Player companion, int itemId, int slot, int[] slots)
    {
        for (int other : slots)
        {
            if (other != slot)
            {
                final Item worn = companion.getInventory().getPaperdollItem(other);
                if ((worn != null) && (worn.getId() == itemId))
                {
                    return true;
                }
            }
        }
        return false;
    }

    private static String normalize(String value)
    {
        return (value == null) ? "" : value.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim();
    }
}
