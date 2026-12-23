package org.l2jmobius.gameserver.managers.phantom;

import java.util.ArrayList;
import java.util.List;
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

        int changed = 0;
        final int classId = template.getClassId(99);
        final boolean support = isSupport(classId);
        final boolean mage = isMage(classId);
        final boolean tank = isTank(classId);
        final List<Item> items = new ArrayList<>(companion.getInventory().getItems());
        changed += equipGroup(companion, items, RING_SLOTS, support ? new String[] { "ring of beleth", "ring of baium", "ring of queen ant", "ring of core" } : (mage || tank) ? new String[] { "ring of baium", "ring of beleth", "ring of queen ant", "ring of core" } : new String[] { "ring of baium", "ring of queen ant", "ring of beleth", "ring of core" });
        changed += equipGroup(companion, items, EAR_SLOTS, support ? new String[] { "zaken earring", "antharas earring", "orfen earring" } : new String[] { "antharas earring", "zaken earring", "orfen earring" });
        changed += equipGroup(companion, items, new int[] { Inventory.PAPERDOLL_NECK }, support ? new String[] { "blessed freya necklace", "valakas necklace", "freya necklace", "frintezza necklace" } : new String[] { "valakas necklace", "blessed freya necklace", "freya necklace", "frintezza necklace" });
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
        final String name = normalize(item.getTemplate().getName());
        return name.contains("ring of baium") || name.contains("ring of beleth") || name.contains("ring of queen ant")
            || name.contains("ring of core") || name.contains("zaken earring") || name.contains("antharas earring")
            || name.contains("orfen earring") || name.contains("valakas necklace") || name.contains("freya necklace")
            || name.contains("blessed freya necklace") || name.contains("frintezza necklace");
    }

    /** Higher values mean a better epic preference for this companion's profession. */
    public static int preferenceRank(Item candidate, PhantomTemplate template)
    {
        if ((candidate == null) || (template == null) || !isPriorityJewelry(candidate))
        {
            return 0;
        }
        final int classId = template.getClassId(99);
        final boolean support = isSupport(classId);
        final boolean mage = isMage(classId);
        final boolean tank = isTank(classId);
        final BodyPart part = candidate.getTemplate().getBodyPart();
        if ((part == BodyPart.R_FINGER) || (part == BodyPart.L_FINGER) || (part == BodyPart.LR_FINGER))
        {
            return priority(normalize(candidate.getTemplate().getName()), support
                ? new String[] { "ring of beleth", "ring of baium", "ring of queen ant", "ring of core" }
                : (mage || tank)
                    ? new String[] { "ring of baium", "ring of beleth", "ring of queen ant", "ring of core" }
                    : new String[] { "ring of baium", "ring of queen ant", "ring of beleth", "ring of core" });
        }
        if ((part == BodyPart.R_EAR) || (part == BodyPart.L_EAR) || (part == BodyPart.LR_EAR))
        {
            return priority(normalize(candidate.getTemplate().getName()), support
                ? new String[] { "zaken earring", "antharas earring", "orfen earring" }
                : new String[] { "antharas earring", "zaken earring", "orfen earring" });
        }
        if (part == BodyPart.NECK)
        {
            return priority(normalize(candidate.getTemplate().getName()), support
                ? new String[] { "blessed freya necklace", "valakas necklace", "freya necklace", "frintezza necklace" }
                : new String[] { "valakas necklace", "blessed freya necklace", "freya necklace", "frintezza necklace" });
        }
        return 0;
    }

    /** Uses the same profession priority table as the actual paperdoll evaluator. */
    public static boolean isPreferredUpgrade(Item candidate, Player companion, PhantomTemplate template)
    {
        if ((candidate == null) || (companion == null) || (template == null) || !isPriorityJewelry(candidate))
        {
            return false;
        }
        final int classId = template.getClassId(99);
        final boolean support = isSupport(classId);
        final boolean mage = isMage(classId);
        final boolean tank = isTank(classId);
        final BodyPart part = candidate.getTemplate().getBodyPart();
        final int[] slots;
        final String[] priorities;
        if ((part == BodyPart.R_FINGER) || (part == BodyPart.L_FINGER) || (part == BodyPart.LR_FINGER))
        {
            slots = RING_SLOTS;
            priorities = support ? new String[] { "ring of beleth", "ring of baium", "ring of queen ant", "ring of core" } : (mage || tank) ? new String[] { "ring of baium", "ring of beleth", "ring of queen ant", "ring of core" } : new String[] { "ring of baium", "ring of queen ant", "ring of beleth", "ring of core" };
        }
        else if ((part == BodyPart.R_EAR) || (part == BodyPart.L_EAR) || (part == BodyPart.LR_EAR))
        {
            slots = EAR_SLOTS;
            priorities = support ? new String[] { "zaken earring", "antharas earring", "orfen earring" } : new String[] { "antharas earring", "zaken earring", "orfen earring" };
        }
        else if (part == BodyPart.NECK)
        {
            slots = new int[] { Inventory.PAPERDOLL_NECK };
            priorities = support ? new String[] { "blessed freya necklace", "valakas necklace", "freya necklace", "frintezza necklace" } : new String[] { "valakas necklace", "blessed freya necklace", "freya necklace", "frintezza necklace" };
        }
        else
        {
            return false;
        }

        final int candidateRank = priority(normalize(candidate.getTemplate().getName()), priorities);
        if (candidateRank <= 0)
        {
            return false;
        }
        for (int slot : slots)
        {
            final Item worn = companion.getInventory().getPaperdollItem(slot);
            if ((worn == null) || (candidateRank > priority(normalize(worn.getTemplate().getName()), priorities)))
            {
                return true;
            }
        }
        return false;
    }

    private static int equipGroup(Player companion, List<Item> items, int[] slots, String[] priorities)
    {
        int changed = 0;

        // A duplicate copy of the same ring/earring may never occupy both paperdoll slots.
        if (slots.length == 2)
        {
            final Item left = companion.getInventory().getPaperdollItem(slots[0]);
            final Item right = companion.getInventory().getPaperdollItem(slots[1]);
            if ((left != null) && (right != null) && (left.getId() == right.getId()))
            {
                companion.getInventory().unEquipItemInSlot(slots[1]);
                changed++;
            }
        }

        for (int slot : slots)
        {
            Item best = null;
            int bestRank = Integer.MIN_VALUE;
            for (Item candidate : items)
            {
                if (!candidate.isEquipable() || candidate.isEquipped() || (candidate.getTemplate().getBodyPart() == null) || !fits(candidate.getTemplate().getBodyPart(), slots))
                {
                    continue;
                }
                final String name = normalize(candidate.getTemplate().getName());
                final int rank = priority(name, priorities);
                if (rank <= 0)
                {
                    continue;
                }
                if ((slots.length == 2) && isSameItemWornInOtherSlot(companion, candidate.getId(), slot, slots))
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
            final int wornRank = (worn == null) ? 0 : priority(normalize(worn.getTemplate().getName()), priorities);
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

    private static int priority(String name, String[] names)
    {
        for (int i = 0; i < names.length; i++)
        {
            if (name.contains(names[i]))
            {
                // Frintezza is intentionally only a last-resort epic necklace.
                return (names.length - i) * 100;
            }
        }
        return 0;
    }

    private static boolean isSupport(int classId)
    {
        return switch (classId)
        {
            case 97, 98, 100, 105, 107, 112, 115, 116 -> true;
            default -> false;
        };
    }

    private static boolean isTank(int classId)
    {
        return switch (classId)
        {
            case 90, 91, 99, 106 -> true;
            default -> false;
        };
    }

    private static boolean isMage(int classId)
    {
        return switch (classId)
        {
            case 94, 95, 96, 103, 104, 110, 111 -> true;
            default -> false;
        };
    }

    private static String normalize(String value)
    {
        return (value == null) ? "" : value.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim();
    }
}
