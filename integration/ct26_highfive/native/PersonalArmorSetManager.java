package org.l2jmobius.gameserver.managers.phantom;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.l2jmobius.gameserver.data.xml.ItemData;
import org.l2jmobius.gameserver.entity.actor.Player;
import org.l2jmobius.gameserver.entity.item.ItemTemplate;
import org.l2jmobius.gameserver.entity.item.enums.BodyPart;
import org.l2jmobius.gameserver.entity.item.instance.Item;
import org.l2jmobius.gameserver.entity.itemcontainer.Inventory;

/**
 * Complete-set-only armor upgrades for personal companions.
 *
 * The server's own ArmorSetData is authoritative for required pieces. Preferences
 * are a small local TSV policy; no internet access is performed by the game server.
 */
public final class PersonalArmorSetManager
{
    private static final Logger LOGGER = Logger.getLogger(PersonalArmorSetManager.class.getName());
    private static final int[] ARMOR_SLOTS =
    {
        Inventory.PAPERDOLL_CHEST,
        Inventory.PAPERDOLL_LEGS,
        Inventory.PAPERDOLL_HEAD,
        Inventory.PAPERDOLL_GLOVES,
        Inventory.PAPERDOLL_FEET
    };
    private static final Map<Integer, SetDefinition> SETS = new ConcurrentHashMap<>();
    private static final Map<Integer, String> ARMOR_SET_TIERS = loadArmorSetTiers();
    private static final Set<Integer> NON_SET_CHESTS = ConcurrentHashMap.newKeySet();
    private static volatile List<Preference> PREFERENCES = loadPreferences();
    private static volatile long PREFERENCES_MODIFIED = Long.MIN_VALUE;
    private static volatile long PREFERENCES_CHECK_AT;
    private static volatile Object _armorSetData;
    private static volatile Method _getSet;
    private static volatile Method _containsItem;
    private static volatile Method _getSkills;
    private static volatile List<ItemTemplate> _allTemplates;

    private PersonalArmorSetManager()
    {
    }

    /** Equip the template's initial no-grade starter kit only when the companion has no worn armor yet. */
    public static int equipStarterKit(Player companion, PhantomTemplate.Gear gear)
    {
        if ((companion == null) || (gear == null) || !"NONE".equalsIgnoreCase(gear.grade))
        {
            return 0;
        }

        final Map<Integer, Item> pieces = new LinkedHashMap<>();
        for (int itemId : gear.items())
        {
            if (itemId <= 0)
            {
                continue;
            }
            final ItemTemplate template = ItemData.getInstance().getTemplate(itemId);
            if ((template == null) || !template.isArmor() || (template.getBodyPart() == null))
            {
                continue;
            }
            final int slot = BodyPart.getPaperdollIndex(template.getBodyPart());
            if (!isArmorSlot(slot))
            {
                continue;
            }

            Item found = null;
            for (Item item : companion.getInventory().getItems())
            {
                if (item.getId() == itemId)
                {
                    found = item;
                    break;
                }
            }
            if ((found == null) || (!found.isEquipped() && !found.isEquipable()))
            {
                return 0;
            }
            pieces.put(slot, found);
        }

        if (pieces.isEmpty())
        {
            return 0;
        }

        for (int slot : ARMOR_SLOTS)
        {
            final Item worn = companion.getInventory().getPaperdollItem(slot);
            if ((worn != null) && (worn != pieces.get(slot)))
            {
                return 0;
            }
        }
        if (isAlreadyWearing(companion, new SetCandidate(null, pieces, 0)))
        {
            return 0;
        }

        final Map<Integer, Item> previous = snapshotPaperdoll(companion);
        if (!wearWholeSet(companion, pieces))
        {
            restorePaperdoll(companion, previous);
            return 0;
        }
        PhantomCompat.refreshExpertisePenalty(companion);
        companion.broadcastUserInfo();
        return pieces.size();
    }

    private static boolean isArmorSlot(int slot)
    {
        for (int armorSlot : ARMOR_SLOTS)
        {
            if (armorSlot == slot)
            {
                return true;
            }
        }
        return false;
    }

    /** @return number of armor pieces changed; incomplete sets never change the paperdoll. */
    /**
     * Run the upstream drop evaluator for weapons and jewelry without allowing it to
     * break a complete armor set by equipping one armor piece at a time.
     * Armor is restored to its previous paperdoll state before complete-set selection.
     */
    public static int equipNonSetDrops(Player companion, PhantomTemplate template)
    {
        if ((companion == null) || (template == null) || !companion.isOnline())
        {
            return 0;
        }

        final Map<Integer, Item> previous = snapshotPaperdoll(companion);
        final int drops = PhantomHunterOutfit.equipBetterDrops(companion);
        boolean armorChanged = false;
        for (int slot : ARMOR_SLOTS)
        {
            if (companion.getInventory().getPaperdollItem(slot) != previous.get(slot))
            {
                armorChanged = true;
                break;
            }
        }
        if (armorChanged)
        {
            restorePaperdoll(companion, previous);
        }
        return drops + PersonalEpicJewelryManager.equipPreferred(companion, template) + equipBestCompleteSet(companion, template);
    }


    /**
     * Assemble complete armor sets from the shared inventories of all personal companions.
     * Each item instance is reserved for at most one recipient. One set is assigned per
     * companion per pass, so the first eligible companion cannot consume the whole pool.
     */
    public static int assemblePartySets(Player member, List<Player> companions)
    {
        if ((member == null) || (companions == null) || (companions.size() < 2) || !member.isInParty())
        {
            return 0;
        }

        try
        {
            final List<PartyPiece> pool = new ArrayList<>();
            for (Player owner : companions)
            {
                if ((owner == null) || !owner.isOnline() || owner.isDead())
                {
                    continue;
                }
                for (Item item : owner.getInventory().getItems())
                {
                    if ((item != null) && !item.isEquipped() && item.isArmor() && item.isEquipable()
                        && !item.isQuestItem() && (item.getTemplate().getBodyPart() != null)
                        && isArmorSlot(BodyPart.getPaperdollIndex(item.getTemplate().getBodyPart())))
                    {
                        pool.add(new PartyPiece(owner, item));
                    }
                }
            }

            int assembled = 0;
            final Set<Integer> reserved = new HashSet<>();
            // Round-robin: give every eligible companion a chance before anyone gets another set.
            for (Player recipient : companions)
            {
                if ((recipient == null) || !recipient.isOnline() || recipient.isDead())
                {
                    continue;
                }
                final PhantomTemplate template = PhantomData.getInstance().getTemplate(recipient.getName());
                if (!PersonalCompanions.personal(template))
                {
                    continue;
                }

                final SetCandidate best = bestPartyCandidate(recipient, template, pool, reserved);
                if (best == null)
                {
                    continue;
                }

                final List<PartyPiece> moved = new ArrayList<>();
                boolean complete = true;
                for (Map.Entry<Integer, Item> piece : best.pieces().entrySet())
                {
                    final Item item = piece.getValue();
                    final PartyPiece source = findPartyPiece(pool, item);
                    if ((source == null) || (source.owner() == recipient))
                    {
                        continue;
                    }
                    if (!PersonalCompanionTrading.transferSetPiece(source.owner(), recipient, item))
                    {
                        complete = false;
                        break;
                    }
                    moved.add(source);
                }

                if (!complete)
                {
                    rollbackPartyPieces(recipient, moved);
                    continue;
                }

                final int changed = equipBestCompleteSet(recipient, template);
                if (changed <= 0)
                {
                    rollbackPartyPieces(recipient, moved);
                    continue;
                }

                assembled++;
                for (Map.Entry<Integer, Item> piece : best.pieces().entrySet())
                {
                    reserved.add(piece.getValue().getObjectId());
                    pool.removeIf(source -> source.item().getObjectId() == piece.getValue().getObjectId());
                }
            }
            return assembled;
        }
        catch (Exception e)
        {
            LOGGER.log(Level.WARNING, "Could not assemble shared armor sets for personal companions.", e);
            return 0;
        }
    }

    private static SetCandidate bestPartyCandidate(Player recipient, PhantomTemplate template, List<PartyPiece> pool, Set<Integer> reserved) throws Exception
    {
        final int expertise = PhantomCompat.expertiseLevel(recipient);
        final int classId = template.getClassId(99);
        final String role = template.getRole().name();
        final Map<Integer, SetCandidate> candidates = new HashMap<>();
        for (PartyPiece chestPiece : pool)
        {
            final Item chest = chestPiece.item();
            if ((chest.getTemplate().getBodyPart() == null)
                || (BodyPart.getPaperdollIndex(chest.getTemplate().getBodyPart()) != Inventory.PAPERDOLL_CHEST)
                || (chest.getTemplate().getCrystalType().getLevel() > expertise)
                || !chest.getTemplate().checkCondition(recipient, recipient, true))
            {
                continue;
            }
            final SetDefinition definition = definition(chest.getId());
            if ((definition == null) || definition.requiredSlots().isEmpty())
            {
                continue;
            }
            final String armor = armorType(chest.getTemplate());
            final String grade = gradeFor(chest.getTemplate());
            if (!allowedArmorType(classId, armor, grade))
            {
                continue;
            }

            final Map<Integer, Item> pieces = new LinkedHashMap<>();
            boolean complete = true;
            for (int slot : definition.requiredSlots())
            {
                PartyPiece selected = null;
                for (PartyPiece available : pool)
                {
                    final Item item = available.item();
                    if (reserved.contains(item.getObjectId()) || (item.getTemplate().getCrystalType().getLevel() > expertise)
                        || !item.isEquipable() || !item.getTemplate().checkCondition(recipient, recipient, true)
                        || !definition.itemIdsBySlot().get(slot).contains(item.getId()))
                    {
                        continue;
                    }
                    if ((selected == null) || (item.getEnchantLevel() > selected.item().getEnchantLevel())
                        || ((item.getEnchantLevel() == selected.item().getEnchantLevel())
                            && (item.getTemplate().getReferencePrice() > selected.item().getTemplate().getReferencePrice())))
                    {
                        selected = available;
                    }
                }
                if (selected == null)
                {
                    complete = false;
                    break;
                }
                pieces.put(slot, selected.item());
            }
            if (!complete)
            {
                continue;
            }

            final Item wornChest = recipient.getInventory().getPaperdollItem(Inventory.PAPERDOLL_CHEST);
            if ((wornChest != null) && (chest.getTemplate().getCrystalType().getLevel() < wornChest.getTemplate().getCrystalType().getLevel()))
            {
                continue;
            }
            final int rank = preferenceRank(classId, role, armor, grade, chest.getTemplate().getName());
            final int score = (chest.getTemplate().getCrystalType().getLevel() * 100000) + ((1000 - rank) * 100) + enchantScore(pieces);
            final SetCandidate candidate = new SetCandidate(definition, pieces, score);
            final SetCandidate previous = candidates.get(definition.chestId());
            if ((previous == null) || (candidate.score() > previous.score()))
            {
                candidates.put(definition.chestId(), candidate);
            }
        }

        SetCandidate best = null;
        for (SetCandidate candidate : candidates.values())
        {
            if (isAlreadyWearing(recipient, candidate))
            {
                continue;
            }
            if ((best == null) || (candidate.score() > best.score()))
            {
                best = candidate;
            }
        }
        return best;
    }

    private static PartyPiece findPartyPiece(List<PartyPiece> pool, Item item)
    {
        for (PartyPiece piece : pool)
        {
            if (piece.item().getObjectId() == item.getObjectId())
            {
                return piece;
            }
        }
        return null;
    }

    private static void rollbackPartyPieces(Player recipient, List<PartyPiece> moved)
    {
        for (PartyPiece source : moved)
        {
            final Item item = recipient.getInventory().getItemByObjectId(source.item().getObjectId());
            if (item != null)
            {
                PersonalCompanionTrading.returnSetPiece(recipient, source.owner(), item);
            }
        }
    }

    private record PartyPiece(Player owner, Item item)
    {
    }

    public static int equipBestCompleteSet(Player companion, PhantomTemplate template)
    {
        if ((companion == null) || (template == null) || !PersonalCompanions.personal(template) || !companion.isOnline())
        {
            return 0;
        }

        try
        {
            final int classId = template.getClassId(99);
            final String role = template.getRole().name();
            final int expertise = PhantomCompat.expertiseLevel(companion);
            final List<Item> inventoryItems = new ArrayList<>(companion.getInventory().getItems());
            final Map<Integer, SetCandidate> candidates = new HashMap<>();

            for (Item chest : inventoryItems)
            {
                if (!chest.isArmor() || (!chest.isEquipped() && !chest.isEquipable()) || (BodyPart.getPaperdollIndex(chest.getTemplate().getBodyPart()) != Inventory.PAPERDOLL_CHEST) || (chest.getTemplate().getCrystalType().getLevel() > expertise))
                {
                    continue;
                }

                final SetDefinition definition = definition(chest.getId());
                if ((definition == null) || (definition.requiredSlots().isEmpty()))
                {
                    continue;
                }

                final Map<Integer, Item> pieces = completePieces(companion, definition, inventoryItems, expertise);
                if (pieces == null)
                {
                    continue;
                }

                final String armorType = armorType(chest.getTemplate());
                final String grade = grade(chest.getTemplate().getCrystalType().getLevel());
                if (!allowedArmorType(classId, armorType, grade))
                {
                    continue;
                }
                final int rank = preferenceRank(classId, role, armorType, grade, chest.getTemplate().getName());
                final int score = (chest.getTemplate().getCrystalType().getLevel() * 100000) + ((1000 - rank) * 100) + enchantScore(pieces);
                final SetCandidate candidate = new SetCandidate(definition, pieces, score);
                final SetCandidate previous = candidates.get(definition.chestId());
                if ((previous == null) || (candidate.score() > previous.score()))
                {
                    candidates.put(definition.chestId(), candidate);
                }
            }

            final Item wornChest = companion.getInventory().getPaperdollItem(Inventory.PAPERDOLL_CHEST);
            final SetCandidate current = (wornChest == null) ? null : candidates.get(wornChest.getId());
            SetCandidate best = null;
            for (SetCandidate candidate : candidates.values())
            {
                if ((best == null) || (candidate.score() > best.score()))
                {
                    best = candidate;
                }
            }

            if ((best == null) || isAlreadyWearing(companion, best))
            {
                return 0;
            }
            final Item bestChest = best.pieces().get(Inventory.PAPERDOLL_CHEST);
            if ((wornChest != null) && (bestChest != null)
                && (bestChest.getTemplate().getCrystalType().getLevel() < wornChest.getTemplate().getCrystalType().getLevel()))
            {
                return 0;
            }
            final boolean completingWornSet = (wornChest != null) && (best.definition().chestId() == wornChest.getId());
            if ((current != null) && !completingWornSet && (best.score() <= current.score()))
            {
                return 0;
            }

            final Map<Integer, Item> previous = snapshotPaperdoll(companion);
            if (!wearWholeSet(companion, best.pieces()))
            {
                restorePaperdoll(companion, previous);
                return 0;
            }

            int changed = 0;
            for (int slot : ARMOR_SLOTS)
            {
                final Item old = previous.get(slot);
                final Item now = companion.getInventory().getPaperdollItem(slot);
                if (old != now)
                {
                    changed++;
                    if ((old != null) && !old.isEquipped() && PersonalGearRegistry.isTemplateIssuedTo(old, companion))
                    {
                        PersonalGearRegistry.sellTemplateIssued(old, companion);
                    }
                }
            }

            if (changed > 0)
            {
                PhantomCompat.refreshExpertisePenalty(companion);
                companion.broadcastUserInfo();
                LOGGER.info("Personal companion " + companion.getName() + " switched complete armor set to " + bestName(best));
            }
            return changed;
        }
        catch (Exception e)
        {
            LOGGER.log(Level.WARNING, "Could not evaluate complete armor sets for personal companion " + companion.getName(), e);
            return 0;
        }
    }

    private static String bestName(SetCandidate candidate)
    {
        final Item chest = candidate.pieces().get(Inventory.PAPERDOLL_CHEST);
        return chest == null ? "unknown" : chest.getName();
    }

    private static boolean isAlreadyWearing(Player companion, SetCandidate candidate)
    {
        final Item candidateChest = candidate.pieces().get(Inventory.PAPERDOLL_CHEST);
        if ((candidateChest != null) && (candidateChest.getTemplate().getBodyPart() == BodyPart.FULL_ARMOR)
            && (companion.getInventory().getPaperdollItem(Inventory.PAPERDOLL_LEGS) != null))
        {
            return false;
        }
        for (Map.Entry<Integer, Item> piece : candidate.pieces().entrySet())
        {
            if (companion.getInventory().getPaperdollItem(piece.getKey()) != piece.getValue())
            {
                return false;
            }
        }
        return true;
    }

    private static Map<Integer, Item> snapshotPaperdoll(Player companion)
    {
        final Map<Integer, Item> result = new LinkedHashMap<>();
        for (int slot : ARMOR_SLOTS)
        {
            result.put(slot, companion.getInventory().getPaperdollItem(slot));
        }
        return result;
    }

    private static boolean wearWholeSet(Player companion, Map<Integer, Item> pieces)
    {
        final Inventory inventory = companion.getInventory();
        final Item targetChest = pieces.get(Inventory.PAPERDOLL_CHEST);
        if ((targetChest != null) && (targetChest.getTemplate().getBodyPart() == BodyPart.FULL_ARMOR)
            && !pieces.containsKey(Inventory.PAPERDOLL_LEGS))
        {
            final Item currentLegs = inventory.getPaperdollItem(Inventory.PAPERDOLL_LEGS);
            if (currentLegs != null)
            {
                inventory.unEquipItemInSlot(Inventory.PAPERDOLL_LEGS);
            }
        }
        for (int slot : ARMOR_SLOTS)
        {
            final Item target = pieces.get(slot);
            if (target == null)
            {
                continue;
            }

            final Item current = inventory.getPaperdollItem(slot);
            if (current != target)
            {
                if (current != null)
                {
                    inventory.unEquipItemInSlot(slot);
                }
                if (!target.isEquipped())
                {
                    inventory.equipItem(target);
                }
            }
        }

        for (Map.Entry<Integer, Item> piece : pieces.entrySet())
        {
            if (inventory.getPaperdollItem(piece.getKey()) != piece.getValue())
            {
                return false;
            }
        }
        return true;
    }

    private static void restorePaperdoll(Player companion, Map<Integer, Item> previous)
    {
        final Inventory inventory = companion.getInventory();
        for (int slot : ARMOR_SLOTS)
        {
            if (inventory.getPaperdollItem(slot) != null)
            {
                inventory.unEquipItemInSlot(slot);
            }
        }
        final Set<Integer> restored = new HashSet<>();
        for (Item item : previous.values())
        {
            if ((item != null) && restored.add(item.getObjectId()) && !item.isEquipped())
            {
                inventory.equipItem(item);
            }
        }
    }

    private static Map<Integer, Item> completePieces(Player companion, SetDefinition definition, List<Item> items, int expertise)
    {
        final Map<Integer, Item> result = new LinkedHashMap<>();
        for (int slot : definition.requiredSlots())
        {
            Item best = null;
            for (Item item : items)
            {
                if ((item.getTemplate().getCrystalType().getLevel() > expertise) || (!item.isEquipped() && !item.isEquipable()) || !definition.itemIdsBySlot().get(slot).contains(item.getId()))
                {
                    continue;
                }
                if (!item.getTemplate().checkCondition(companion, companion, true))
                {
                    continue;
                }
                if ((best == null) || (item.getEnchantLevel() > best.getEnchantLevel()) ||
                    ((item.getEnchantLevel() == best.getEnchantLevel()) && (item.getTemplate().getReferencePrice() > best.getTemplate().getReferencePrice())))
                {
                    best = item;
                }
            }
            if (best == null)
            {
                return null;
            }
            result.put(slot, best);
        }
        return result;
    }

    private static int enchantScore(Map<Integer, Item> pieces)
    {
        int score = 0;
        for (Item item : pieces.values())
        {
            score += Math.max(0, item.getEnchantLevel());
        }
        return score;
    }

    private static SetDefinition definition(int chestId) throws Exception
    {
        SetDefinition cached = SETS.get(chestId);
        if (cached != null)
        {
            return cached;
        }

        final Object set = armorSet(chestId);
        // ArmorSetData membership is authoritative. Some High Five sets expose their
        // bonuses through stat/set metadata rather than a non-empty skill list.
        if (set == null)
        {
            return null;
        }

        final Map<Integer, Set<Integer>> idsBySlot = new LinkedHashMap<>();
        final Collection<ItemTemplate> templates = allTemplates();
        for (int slot : ARMOR_SLOTS)
        {
            final Set<Integer> ids = new HashSet<>();
            for (ItemTemplate template : templates)
            {
                if (containsItem(set, slot, template.getId()))
                {
                    ids.add(template.getId());
                }
            }
            if (!ids.isEmpty())
            {
                idsBySlot.put(slot, Set.copyOf(ids));
            }
        }
        if (!idsBySlot.containsKey(Inventory.PAPERDOLL_CHEST))
        {
            return null;
        }

        final SetDefinition created = new SetDefinition(chestId, Map.copyOf(idsBySlot), List.copyOf(idsBySlot.keySet()));
        final SetDefinition raced = SETS.putIfAbsent(chestId, created);
        return raced == null ? created : raced;
    }

    private static Object armorSet(int chestId) throws Exception
    {
        if (_armorSetData == null)
        {
            synchronized (PersonalArmorSetManager.class)
            {
                if (_armorSetData == null)
                {
                    final Class<?> type = Class.forName("org.l2jmobius.gameserver.data.xml.ArmorSetData");
                    _armorSetData = type.getMethod("getInstance").invoke(null);
                    _getSet = type.getMethod("getSet", int.class);
                }
            }
        }
        return _getSet.invoke(_armorSetData, chestId);
    }

    private static boolean hasSetBonus(Object set) throws Exception
    {
        if (_getSkills == null)
        {
            _getSkills = set.getClass().getMethod("getSkills");
        }
        final Object skills = _getSkills.invoke(set);
        return (skills instanceof Collection<?> collection) && !collection.isEmpty();
    }

    private static boolean containsItem(Object set, int slot, int itemId) throws Exception
    {
        if (_containsItem == null)
        {
            _containsItem = set.getClass().getMethod("containItem", int.class, int.class);
        }
        return (boolean) _containsItem.invoke(set, slot, itemId);
    }

    private static Collection<ItemTemplate> allTemplates()
    {
        if (_allTemplates == null)
        {
            synchronized (PersonalArmorSetManager.class)
            {
                if (_allTemplates == null)
                {
                    final List<ItemTemplate> templates = new ArrayList<>();
                    for (ItemTemplate template : ItemData.getInstance().getAllItems())
                    {
                        if (template != null)
                        {
                            templates.add(template);
                        }
                    }
                    _allTemplates = List.copyOf(templates);
                }
            }
        }
        return _allTemplates;
    }

    private static boolean allowedArmorType(int classId, String armor, String grade)
    {
        return switch (classId)
        {
            // Duelist and Titan have a documented S-grade light alternative.
            case 88, 113 -> "HEAVY".equals(armor) || ("LIGHT".equals(armor) && "S".equals(grade));
            // Knight tanks, Shillien Templar and Maestro use heavy armor.
            case 89, 90, 91, 99, 106, 118 -> "HEAVY".equals(armor);
            // Sword Muse and Spectral Dancer can use heavy/light; the configured policy
            // ranks only the sets explicitly present for their class.
            case 100, 107 -> "HEAVY".equals(armor) || "LIGHT".equals(armor);
            // Daggers, archers, Grand Khavatari, Fortune Seeker and Kamael fighters.
            case 92, 93, 101, 102, 108, 109, 114, 131, 132, 133, 134, 136 -> "LIGHT".equals(armor);
            case 117 -> "HEAVY".equals(armor) || "LIGHT".equals(armor);
            // Wizards.
            case 94, 95, 103, 110 -> "ROBE".equals(armor);
            // Summoners and healers: light or robe. The JSON determines the preferred grade/set.
            case 96, 97, 104, 105, 111, 112 -> "LIGHT".equals(armor) || "ROBE".equals(armor);
            // Enchanters have robe preferences and a light A-grade alternative.
            case 98, 115, 116 -> "LIGHT".equals(armor) || "ROBE".equals(armor);
            default -> false;
        };
    }

    private static String armorType(ItemTemplate template)
    {
        final String type = template.getItemType().toString().toUpperCase(Locale.ROOT);
        if (type.contains("HEAVY"))
        {
            return "HEAVY";
        }
        if (type.contains("LIGHT"))
        {
            return "LIGHT";
        }
        return "ROBE";
    }

    private static String grade(int level)
    {
        return switch (level)
        {
            case 0 -> "NG";
            case 1 -> "D";
            case 2 -> "C";
            case 3 -> "B";
            case 4 -> "A";
            case 5 -> "S";
            case 6 -> "S80";
            case 7 -> "S84";
            default -> "UNKNOWN";
        };
    }

    private static int preferenceRank(int classId, String role, String armor, String grade, String chestName)
    {
        final String name = normalize(chestName);
        int bestRank = 500;
        int bestSpecificity = -1;
        for (Preference preference : currentPreferences())
        {
            if (!preference.armor().equals(armor) || !preference.grade().equals(grade))
            {
                continue;
            }
            if (!preference.role().equals("*") && !preference.role().equals(role))
            {
                continue;
            }
            if ((preference.classId() != 0) && (preference.classId() != classId))
            {
                continue;
            }
            if (preference.aliases().stream().noneMatch(name::contains))
            {
                continue;
            }

            final int specificity = ((preference.classId() == 0) ? 0 : 2) + (preference.role().equals("*") ? 0 : 1);
            if (specificity > bestSpecificity)
            {
                bestSpecificity = specificity;
                bestRank = preference.rank();
            }
        }
        return bestRank;
    }

    private static List<Preference> currentPreferences()
    {
        final long now = System.currentTimeMillis();
        if (now < PREFERENCES_CHECK_AT) return PREFERENCES;
        PREFERENCES_CHECK_AT = now + 1000;
        try
        {
            final Path file = preferencesFile();
            if (!Files.isRegularFile(file)) return PREFERENCES;
            final long modified = Files.getLastModifiedTime(file).toMillis();
            if (modified != PREFERENCES_MODIFIED)
            {
                final List<Preference> loaded = parsePreferencesJson(Files.readString(file, StandardCharsets.UTF_8));
                if (!loaded.isEmpty()) { PREFERENCES = loaded; PREFERENCES_MODIFIED = modified; }
                else LOGGER.warning("Armor set preferences JSON is empty or invalid; keeping the last valid rules.");
            }
        }
        catch (Exception e) { LOGGER.log(Level.WARNING, "Could not hot-reload armor set preferences.", e); }
        return PREFERENCES;
    }

    private static List<Preference> loadPreferences()
    {
        final Path file = preferencesFile();
        try
        {
            if (Files.isRegularFile(file))
            {
                final String existingJson = Files.readString(file, StandardCharsets.UTF_8);
                final List<Preference> loaded = parsePreferencesJson(existingJson);
                if (!loaded.isEmpty())
                {
                    // Version 2 is the user's live policy. Never regenerate it on startup:
                    // doing so would overwrite manually edited profession/jewelry priorities.
                    final boolean version3 = Pattern.compile("\"version\"\\s*:\\s*3").matcher(existingJson).find()
                        && Pattern.compile("\"professions\"\\s*:\\s*\\{").matcher(existingJson).find();
                    final boolean version2 = Pattern.compile("\"version\"\\s*:\\s*2").matcher(existingJson).find()
                        && Pattern.compile("\"professions\"\\s*:\\s*\\[").matcher(existingJson).find()
                        && Pattern.compile("\"jewelryPreferences\"\\s*:\\s*\\[").matcher(existingJson).find();
                    if (version2)
                    {
                        // Keep the previous editable file intact as a side-by-side backup during the v2 -> v3 transition.
                        final Path backup = file.resolveSibling(file.getFileName().toString() + ".v2.bak");
                        if (!Files.exists(backup)) Files.copy(file, backup);
                        final String bundledV3 = bundledV3Json();
                        if (bundledV3 != null)
                        {
                            final List<Preference> migrated = parsePreferencesJson(bundledV3);
                            if (!migrated.isEmpty())
                            {
                                Files.writeString(file, bundledV3, StandardCharsets.UTF_8, StandardOpenOption.TRUNCATE_EXISTING);
                                PREFERENCES_MODIFIED = Files.getLastModifiedTime(file).toMillis();
                                return migrated;
                            }
                        }
                    }
                    else if (!version3)
                    {
                        Files.writeString(file, preferencesJson(loaded), StandardCharsets.UTF_8, StandardOpenOption.TRUNCATE_EXISTING);
                    }
                    PREFERENCES_MODIFIED = Files.getLastModifiedTime(file).toMillis();
                    return loaded;
                }
            }
            final String bundledV3 = bundledV3Json();
            if (bundledV3 != null)
            {
                final List<Preference> configured = parsePreferencesJson(bundledV3);
                if (!configured.isEmpty())
                {
                    Files.createDirectories(file.getParent());
                    Files.writeString(file, bundledV3, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
                    PREFERENCES_MODIFIED = Files.getLastModifiedTime(file).toMillis();
                    return configured;
                }
            }
            final List<Preference> legacy = loadLegacyPreferences();
            Files.createDirectories(file.getParent());
            Files.writeString(file, preferencesJson(legacy), StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
            PREFERENCES_MODIFIED = Files.getLastModifiedTime(file).toMillis();
            return legacy;
        }
        catch (Exception e) { LOGGER.log(Level.WARNING, "Could not load High Five armor set preferences.", e); return loadLegacyPreferences(); }
    }

    private static String bundledV3Json()
    {
        try (InputStream stream = PersonalArmorSetManager.class.getResourceAsStream("/highfive-armor-set-preferences-v3.json"))
        {
            return (stream == null) ? null : new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        catch (Exception e)
        {
            LOGGER.log(Level.WARNING, "Could not read bundled High Five v3 equipment preferences.", e);
            return null;
        }
    }

    private static List<Preference> loadLegacyPreferences()
    {
        final List<Preference> result = new ArrayList<>();
        try (InputStream stream = PersonalArmorSetManager.class.getResourceAsStream("/highfive-armor-set-preferences.tsv"))
        {
            if (stream == null) { LOGGER.warning("Armor set preference table is missing; complete sets will use conservative fallback ranking."); return List.of(); }
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8)))
            {
                String line;
                while ((line = reader.readLine()) != null)
                {
                    if (line.isBlank() || line.startsWith("#")) continue;
                    final String[] fields = line.split("\\|", 6);
                    if (fields.length != 6) throw new IllegalArgumentException("Invalid armor preference row: " + line);
                    final int classId = fields[0].equals("*") ? 0 : Integer.parseInt(fields[0]);
                    final String role = fields[1].toUpperCase(Locale.ROOT);
                    final String armor = fields[2].toUpperCase(Locale.ROOT);
                    final String grade = fields[3].toUpperCase(Locale.ROOT);
                    final int rank = Integer.parseInt(fields[4]);
                    final List<String> aliases = java.util.Arrays.stream(fields[5].split(";")).map(PersonalArmorSetManager::normalize).filter(value -> !value.isEmpty()).toList();
                    result.add(new Preference(classId, role, armor, grade, rank, aliases));
                }
            }
        }
        catch (Exception e) { LOGGER.log(Level.WARNING, "Could not load bundled armor set preferences.", e); return List.of(); }
        return List.copyOf(result);
    }

    static Path preferencesFile()
    {
        Path probe = Path.of("").toAbsolutePath().normalize();
        for (int depth = 0; (probe != null) && (depth < 8); depth++, probe = probe.getParent())
            if (Files.isDirectory(probe.resolve("game")) && Files.isDirectory(probe.resolve("login"))) return probe.resolve(".l2hub-web-console").resolve("armor-set-preferences.json");
        return Path.of(".l2hub-web-console").toAbsolutePath().normalize().resolve("armor-set-preferences.json");
    }

    private static String preferencesJson(List<Preference> preferences)
    {
        final List<JewelryPreference> jewelryDefaults = loadJewelryPreferences();
        final Map<Integer, String> professionNames = new LinkedHashMap<>();
        final Set<String> epicNames = new HashSet<>();
        for (JewelryPreference jewelry : jewelryDefaults)
        {
            professionNames.putIfAbsent(jewelry.classId(), jewelry.profession());
            epicNames.add(normalize(jewelry.item()));
        }

        // Expand wildcard/role defaults into explicit profession rows. Profession-specific
        // overrides remain more specific and continue to win in preferenceRank().
        final List<Preference> expanded = new ArrayList<>();
        for (Preference preference : preferences)
        {
            if (preference.classId() != 0)
            {
                expanded.add(preference);
                continue;
            }
            for (Map.Entry<Integer, String> profession : professionNames.entrySet())
            {
                final String role = professionRole(profession.getKey());
                if (preference.role().equals("*") || preference.role().equals(role))
                {
                    expanded.add(new Preference(profession.getKey(), preference.role(), preference.armor(), preference.grade(), preference.rank(), preference.aliases()));
                }
            }
        }

        final StringBuilder out = new StringBuilder();
        out.append("{\n  \"version\": 2,\n  \"preferences\": [\n");
        for (int i = 0; i < expanded.size(); i++)
        {
            final Preference preference = expanded.get(i);
            out.append("    {\n")
                .append("      \"classId\": ").append(preference.classId()).append(",\n")
                .append("      \"profession\": ").append(jsonString(professionNames.getOrDefault(preference.classId(), "All professions"))).append(",\n")
                .append("      \"role\": ").append(jsonString(preference.role())).append(",\n")
                .append("      \"armor\": ").append(jsonString(preference.armor())).append(",\n")
                .append("      \"grade\": ").append(jsonString(preference.grade())).append(",\n")
                .append("      \"rank\": ").append(preference.rank()).append(",\n")
                .append("      \"aliases\": [");
            if (!preference.aliases().isEmpty())
            {
                out.append("\n");
                for (int j = 0; j < preference.aliases().size(); j++)
                {
                    out.append("        ").append(jsonString(preference.aliases().get(j)));
                    if (j + 1 < preference.aliases().size()) out.append(',');
                    out.append("\n");
                }
                out.append("      ");
            }
            out.append("]\n    }");
            if (i + 1 < expanded.size()) out.append(',');
            out.append("\n");
        }

        out.append("  ],\n  \"professions\": [\n");
        int emitted = 0;
        for (Map.Entry<Integer, String> profession : professionNames.entrySet())
        {
            out.append("    { \"classId\": ").append(profession.getKey())
                .append(", \"name\": ").append(jsonString(profession.getValue())).append(" },\n");
            emitted++;
        }
        if (emitted > 0)
        {
            final int last = out.lastIndexOf(",\n");
            out.delete(last, last + 1);
        }

        out.append("  ],\n  \"jewelryPreferences\": [\n");
        emitted = 0;
        for (JewelryPreference jewelry : jewelryDefaults)
        {
            out.append("    { \"classId\": ").append(jewelry.classId())
                .append(", \"profession\": ").append(jsonString(jewelry.profession()))
                .append(", \"slot\": ").append(jsonString(jewelry.slot()))
                .append(", \"rank\": ").append(jewelry.rank())
                .append(", \"item\": ").append(jsonString(jewelry.item()))
                .append(", \"epic\": true },\n");
            emitted++;
        }

        // Common ordinary jewelry is written as explicit item IDs and names. Grade and
        // native reference price provide its default order; every epic row above outranks it.
        final List<ItemTemplate> ordinaryJewelry = new ArrayList<>();
        for (ItemTemplate item : ItemData.getInstance().getAllItems())
        {
            if ((item != null) && (jewelryCategory(item) != null)
                && !epicNames.contains(normalize(item.getName())) && !isExcludedJewelry(item.getName()))
            {
                ordinaryJewelry.add(item);
            }
        }
        ordinaryJewelry.sort(Comparator
            .comparing((ItemTemplate item) -> jewelryCategory(item))
            .thenComparing(Comparator.comparingInt((ItemTemplate item) -> item.getCrystalType().getLevel()).reversed())
            .thenComparing(Comparator.comparingLong((ItemTemplate item) -> item.getReferencePrice()).reversed())
            .thenComparing(ItemTemplate::getName, String.CASE_INSENSITIVE_ORDER));
        for (String slot : new String[] { "RING", "EARRING", "NECKLACE" })
        {
            int rank = 100;
            for (ItemTemplate item : ordinaryJewelry)
            {
                if (!slot.equals(jewelryCategory(item)))
                {
                    continue;
                }
                out.append("    { \"classId\": 0, \"profession\": \"All professions\", \"slot\": ")
                    .append(jsonString(slot)).append(", \"rank\": ").append(rank++)
                    .append(", \"itemId\": ").append(item.getId())
                    .append(", \"item\": ").append(jsonString(item.getName()))
                    .append(", \"epic\": false },\n");
                emitted++;
            }
        }
        if (emitted > 0)
        {
            final int last = out.lastIndexOf(",\n");
            out.delete(last, last + 1);
        }
        return out.append("  ]\n}\n").toString();
    }

    private static List<JewelryPreference> loadJewelryPreferences()
    {
        final List<JewelryPreference> result = new ArrayList<>();
        try (InputStream stream = PersonalArmorSetManager.class.getResourceAsStream("/highfive-jewelry-preferences.tsv"))
        {
            if (stream == null)
            {
                LOGGER.warning("High Five jewelry preference resource is missing.");
                return List.of();
            }
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8)))
            {
                String line;
                while ((line = reader.readLine()) != null)
                {
                    if (line.isBlank() || line.startsWith("#")) continue;
                    final String[] fields = line.split("\\|", 5);
                    if (fields.length != 5) throw new IllegalArgumentException("Invalid jewelry preference row: " + line);
                    result.add(new JewelryPreference(Integer.parseInt(fields[0]), fields[1], fields[2].toUpperCase(Locale.ROOT), Integer.parseInt(fields[3]), fields[4]));
                }
            }
        }
        catch (Exception e)
        {
            LOGGER.log(Level.WARNING, "Could not load bundled High Five jewelry preferences.", e);
            return List.of();
        }
        return List.copyOf(result);
    }

    private static String jewelryCategory(ItemTemplate item)
    {
        final BodyPart part = item.getBodyPart();
        if ((part == BodyPart.R_FINGER) || (part == BodyPart.L_FINGER) || (part == BodyPart.LR_FINGER)) return "RING";
        if ((part == BodyPart.R_EAR) || (part == BodyPart.L_EAR) || (part == BodyPart.LR_EAR)) return "EARRING";
        return part == BodyPart.NECK ? "NECKLACE" : null;
    }

    private static boolean isExcludedJewelry(String value)
    {
        final String name = normalize(value);
        return name.contains("commendation") || name.contains("event") || name.contains("shadow")
            || name.contains("common") || name.contains("limited") || name.contains("sealed")
            || name.contains("olympiad") || name.contains("hero") || name.contains("lord")
            || name.contains("test") || name.contains("monster") || name.contains("pvp")
            || name.contains("retail") || name.contains("baguette");
    }

    private static String professionRole(int classId)
    {
        return switch (classId)
        {
            case 97, 105, 112 -> "HEALER";
            case 98, 100, 107, 115, 116, 136 -> "BUFFER";
            case 90, 91, 99, 106 -> "TANK";
            default -> "DAMAGE";
        };
    }

    private static String jsonString(String value)
    {
        final StringBuilder out = new StringBuilder(value.length() + 2).append('"');
        for (int index = 0; index < value.length(); index++)
        {
            final char character = value.charAt(index);
            switch (character)
            {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\b' -> out.append("\\b");
                case '\f' -> out.append("\\f");
                case '\n' -> out.append("\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default ->
                {
                    if (character < 0x20)
                    {
                        out.append(String.format("\\u%04x", (int) character));
                    }
                    else
                    {
                        out.append(character);
                    }
                }
            }
        }
        return out.append('"').toString();
    }

    private static List<Preference> parsePreferencesJson(String json)
    {
        if (Pattern.compile("\"version\"\\s*:\\s*3").matcher(json).find())
        {
            return parseV3PreferencesJson(json);
        }
        final List<Preference> result = new ArrayList<>();
        final Matcher objects = Pattern.compile("\\{([^{}]*)\\}").matcher(json);
        while (objects.find())
        {
            final String object = objects.group(1);
            final String classText = jsonValue(object, "classId");
            final int classId = (classText == null || classText.equals("*")) ? 0 : Integer.parseInt(classText);
            final String role = jsonValue(object, "role");
            final String armor = jsonValue(object, "armor");
            final String grade = jsonValue(object, "grade");
            final String rankText = jsonValue(object, "rank");
            if ((role == null) || (armor == null) || (grade == null) || (rankText == null)) continue;
            final Matcher aliasesMatch = Pattern.compile("\\\"aliases\\\"\\s*:\\s*\\[(.*?)\\]", Pattern.DOTALL).matcher(object);
            final List<String> aliases = new ArrayList<>();
            if (aliasesMatch.find()) { final Matcher values = Pattern.compile("\\\"([^\\\"]*)\\\"").matcher(aliasesMatch.group(1)); while (values.find()) aliases.add(normalize(values.group(1))); }
            result.add(new Preference(classId, role.toUpperCase(Locale.ROOT), armor.toUpperCase(Locale.ROOT), grade.toUpperCase(Locale.ROOT), Integer.parseInt(rankText), List.copyOf(aliases)));
        }
        return List.copyOf(result);
    }

    private static List<Preference> parseV3PreferencesJson(String json)
    {
        final List<Preference> result = new ArrayList<>();
        final String professions = jsonObjectValue(json, "professions");
        if (professions == null) return List.of();
        final Map<String, List<ItemTemplate>> templates = new HashMap<>();
        for (ItemTemplate item : ItemData.getInstance().getAllItems())
        {
            if (item != null) templates.computeIfAbsent(normalize(item.getName()), key -> new ArrayList<>()).add(item);
        }
        for (Map.Entry<String, String> entry : jsonObjectEntries(professions).entrySet())
        {
            final String profession = entry.getValue();
            final String classText = jsonValue(profession, "classId");
            final String roleText = jsonValue(profession, "role");
            if ((classText == null) || (roleText == null)) continue;
            final int classId = Integer.parseInt(classText);
            final String role = roleText.toUpperCase(Locale.ROOT);
            final String grades = jsonObjectValue(profession, "grades");
            if (grades == null) continue;
            for (String gradeName : new String[] { "NG", "D", "C", "B", "A", "S", "S80", "S84" })
            {
                final String gradeObject = jsonObjectValue(grades, gradeName);
                final String armorSets = (gradeObject == null) ? null : jsonObjectValue(gradeObject, "ArmorSets");
                if (armorSets == null) continue;
                int categoryRank = 0;
                for (String listName : new String[] { "preferred", "alternative", "fallback" })
                {
                    categoryRank++;
                    int itemRank = 0;
                    for (String configuredName : jsonStringArray(armorSets, listName))
                    {
                        final String normalized = normalize(configuredName);
                        final ItemTemplate item = templates.getOrDefault(normalized, List.of()).stream()
                            .filter(candidate -> candidate.isArmor()
                                && (BodyPart.getPaperdollIndex(candidate.getBodyPart()) == Inventory.PAPERDOLL_CHEST)
                                && gradeFor(candidate).equals(gradeName))
                            .filter(candidate -> allowedArmorType(classId, armorType(candidate), gradeName))
                            .findFirst().orElse(null);
                        if (item == null)
                        {
                            LOGGER.warning("Unknown armor preference in " + entry.getKey() + "/" + gradeName + "/" + listName + ": " + configuredName);
                            continue;
                        }
                        if (!item.isArmor() || (BodyPart.getPaperdollIndex(item.getBodyPart()) != Inventory.PAPERDOLL_CHEST)
                            || !gradeFor(item).equals(gradeName))
                        {
                            LOGGER.warning("Armor preference is not an exact chest item/grade match: " + configuredName + " (itemId=" + item.getId() + ")");
                            continue;
                        }
                        final String armor = armorType(item);
                        if (!allowedArmorType(classId, armor, gradeName))
                        {
                            LOGGER.warning("Disallowed " + armor + " armor for " + entry.getKey() + ": " + configuredName);
                            continue;
                        }
                        result.add(new Preference(classId, role, armor, gradeName, (categoryRank * 100) + (++itemRank), List.of(normalized)));
                    }
                }
            }
        }
        return List.copyOf(result);
    }

    static String jsonObjectValue(String source, String key)
    {
        final Matcher matcher = Pattern.compile("\"" + Pattern.quote(key) + "\"\\s*:\\s*\\{").matcher(source);
        return matcher.find() ? jsonObjectAt(source, matcher.end() - 1) : null;
    }

    static Map<String, String> jsonObjectEntries(String object)
    {
        final Map<String, String> entries = new LinkedHashMap<>();
        int position = object.indexOf('{') + 1;
        while ((position > 0) && (position < object.length()))
        {
            while ((position < object.length()) && (Character.isWhitespace(object.charAt(position)) || (object.charAt(position) == ','))) position++;
            if ((position >= object.length()) || (object.charAt(position) != '"')) break;
            final int keyStart = ++position;
            boolean escaped = false;
            while (position < object.length())
            {
                final char c = object.charAt(position++);
                if (escaped) escaped = false;
                else if (c == '\\') escaped = true;
                else if (c == '"') break;
            }
            final String key = object.substring(keyStart, position - 1);
            while ((position < object.length()) && Character.isWhitespace(object.charAt(position))) position++;
            if ((position >= object.length()) || (object.charAt(position++) != ':')) break;
            while ((position < object.length()) && Character.isWhitespace(object.charAt(position))) position++;
            if ((position >= object.length()) || (object.charAt(position) != '{')) break;
            final String value = jsonObjectAt(object, position);
            if (value == null) break;
            entries.put(key, value);
            position += value.length();
        }
        return entries;
    }

    private static String jsonObjectAt(String source, int start)
    {
        int depth = 0;
        boolean quoted = false;
        boolean escaped = false;
        for (int i = start; i < source.length(); i++)
        {
            final char c = source.charAt(i);
            if (quoted)
            {
                if (escaped) escaped = false;
                else if (c == '\\') escaped = true;
                else if (c == '"') quoted = false;
                continue;
            }
            if (c == '"') quoted = true;
            else if (c == '{') depth++;
            else if ((c == '}') && (--depth == 0)) return source.substring(start, i + 1);
        }
        return null;
    }

    static List<String> jsonStringArray(String source, String key)
    {
        final Matcher array = Pattern.compile("\"" + Pattern.quote(key) + "\"\\s*:\\s*\\[(.*?)\\]", Pattern.DOTALL).matcher(source);
        if (!array.find()) return List.of();
        final List<String> values = new ArrayList<>();
        final Matcher strings = Pattern.compile("\"((?:\\\\.|[^\"])*)\"").matcher(array.group(1));
        while (strings.find()) values.add(strings.group(1).replace("\\\"", "\"").replace("\\\\", "\\"));
        return List.copyOf(values);
    }

    static ItemTemplate findTemplateByName(String name)
    {
        return findTemplateByName(name, null);
    }

    static ItemTemplate findTemplateByName(String name, String expectedGrade)
    {
        final String normalized = normalize(name);
        for (ItemTemplate item : ItemData.getInstance().getAllItems())
        {
            if ((item != null) && normalize(item.getName()).equals(normalized)
                && ((expectedGrade == null) || gradeFor(item).equals(expectedGrade)))
            {
                return item;
            }
        }
        return null;
    }

    static String gradeFor(ItemTemplate item)
    {
        if (item == null) return "UNKNOWN";
        return ARMOR_SET_TIERS.getOrDefault(item.getId(), grade(item.getCrystalType().getLevel()));
    }

    private static Map<Integer, String> loadArmorSetTiers()
    {
        final Map<Integer, String> tiers = new HashMap<>();
        try (InputStream stream = PersonalArmorSetManager.class.getResourceAsStream("/highfive-armor-set-tiers.tsv"))
        {
            if (stream == null)
            {
                LOGGER.warning("Mobius armor set tier map is missing; using crystal grades for equipment preferences.");
                return Map.of();
            }
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8)))
            {
                String line;
                while ((line = reader.readLine()) != null)
                {
                    if (line.isBlank() || line.startsWith("#")) continue;
                    final String[] fields = line.split("\\\\|", 4);
                    if (fields.length >= 2) tiers.put(Integer.parseInt(fields[0]), fields[1].toUpperCase(Locale.ROOT));
                }
            }
        }
        catch (Exception e)
        {
            LOGGER.log(Level.WARNING, "Could not load Mobius armor set tier map.", e);
            return Map.of();
        }
        return Map.copyOf(tiers);
    }

    private static String jsonValue(String object, String key)
    {
        final Matcher matcher = Pattern.compile("\\\"" + Pattern.quote(key) + "\\\"\\s*:\\s*(?:\\\"([^\\\"]*)\\\"|(\\d+))").matcher(object);
        return matcher.find() ? (matcher.group(1) != null ? matcher.group(1) : matcher.group(2)) : null;
    }
    private static String normalize(String value)
    {
        return (value == null) ? "" : value.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim();
    }

    private record JewelryPreference(int classId, String profession, String slot, int rank, String item)
    {
    }

    private record Preference(int classId, String role, String armor, String grade, int rank, List<String> aliases)
    {
    }

    private record SetDefinition(int chestId, Map<Integer, Set<Integer>> itemIdsBySlot, List<Integer> requiredSlots)
    {
    }

    private record SetCandidate(SetDefinition definition, Map<Integer, Item> pieces, int score)
    {
    }
}
