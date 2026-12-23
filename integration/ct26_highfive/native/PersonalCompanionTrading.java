package org.l2jmobius.gameserver.managers.phantom;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.l2jmobius.gameserver.entity.actor.Player;
import org.l2jmobius.gameserver.entity.groups.Party;
import org.l2jmobius.gameserver.entity.item.enums.BodyPart;
import org.l2jmobius.gameserver.entity.item.enums.ItemProcessType;
import org.l2jmobius.gameserver.entity.item.instance.Item;
import org.l2jmobius.gameserver.entity.itemcontainer.Inventory;

/**
 * Automatic item exchange between personal companions in the same party.
 * Only exact native inventory transfers are used; item instances keep enchant,
 * augmentation, attributes and their object identity.
 */
public final class PersonalCompanionTrading
{
    private static final Logger LOGGER = Logger.getLogger(PersonalCompanionTrading.class.getName());
    private static final long COOLDOWN_MS = 8000;
    private static final int MAX_TRANSFERS_PER_PASS = 8;
    private static final double MAX_DISTANCE = 5000;
    private static final Map<Integer, Long> NEXT_CHECK = new ConcurrentHashMap<>();

    private PersonalCompanionTrading()
    {
    }

    /** Rebalance every personal companion in the party, not only the companion that triggered the check. */
    public static int balanceParty(Player member)
    {
        if ((member == null) || !member.isOnline() || !member.isInParty())
        {
            return 0;
        }
        final Party party = member.getParty();
        if (party == null)
        {
            return 0;
        }
        final List<Player> personalMembers = new ArrayList<>();
        for (Player companion : party.getMembers())
        {
            final PhantomTemplate template = PhantomData.getInstance().getTemplate(companion.getName());
            if (PhantomManager.getInstance().isPhantom(companion) && PersonalCompanions.personal(template))
            {
                personalMembers.add(companion);
            }
        }

        // Phase 1: everyone equips their own best usable gear first.
        for (Player companion : personalMembers)
        {
            PersonalGearLifecycle.evaluateOwnedInventory(companion);
        }

        // Phase 2: assemble complete armor sets from every companion's shared inventory first.
        PersonalArmorSetManager.assemblePartySets(member, personalMembers);

        // Phase 3: only remaining unequipped surplus is considered for ordinary transfer.
        int transferred = 0;
        for (Player donor : personalMembers)
        {
            transferred += balance(donor);
        }
        return transferred;
    }

    /** Called after gear changes or loot pickup. */
    public static int balance(Player donor)
    {
        if ((donor == null) || !donor.isOnline() || donor.isDead() || donor.isInCombat() || !donor.isInParty())
        {
            return 0;
        }

        final PhantomTemplate donorTemplate = PhantomData.getInstance().getTemplate(donor.getName());
        if (!PersonalCompanions.personal(donorTemplate))
        {
            return 0;
        }

        final long now = System.currentTimeMillis();
        final long next = NEXT_CHECK.getOrDefault(donor.getObjectId(), 0L);
        if (now < next)
        {
            return 0;
        }
        NEXT_CHECK.put(donor.getObjectId(), now + COOLDOWN_MS);

        final Party party = donor.getParty();
        if (party == null)
        {
            return 0;
        }

        final List<Player> recipients = new ArrayList<>();
        for (Player member : party.getMembers())
        {
            if ((member == donor) || !member.isOnline() || member.isDead() || member.isInCombat()
                || (member.getInstanceId() != donor.getInstanceId()) || (donor.calculateDistance2D(member) > MAX_DISTANCE)
                || !PhantomManager.getInstance().isPhantom(member))
            {
                continue;
            }

            final PhantomTemplate template = PhantomData.getInstance().getTemplate(member.getName());
            if (PersonalCompanions.personal(template))
            {
                recipients.add(member);
            }
        }
        if (recipients.isEmpty())
        {
            return 0;
        }

        int transferred = 0;
        for (Player recipient : recipients)
        {
            final PhantomTemplate recipientTemplate = PhantomData.getInstance().getTemplate(recipient.getName());
            final List<Item> donorItems = new ArrayList<>(donor.getInventory().getItems());
            // Offer the recipient's highest-priority suitable epics first, independent of bag order.
            donorItems.sort((left, right) -> Integer.compare(
                PersonalEpicJewelryManager.preferenceRank(right, recipientTemplate),
                PersonalEpicJewelryManager.preferenceRank(left, recipientTemplate)));
            for (Item item : donorItems)
            {
                if (transferred >= MAX_TRANSFERS_PER_PASS)
                {
                    break;
                }
                if (!eligibleDonorItem(item, donor))
                {
                    continue;
                }

                final long count = usefulCount(item, donor, recipient);
                if (count <= 0)
                {
                    continue;
                }

                if (transferPaid(donor, recipient, item, count))
                {
                    transferred++;
                    // Chat is summarized once per donor pass below; do not spam one line per item.
                    if (isEquipment(item))
                    {
                        // Once transferred, the item is no longer template-issued to its former owner.
                        PersonalGearRegistry.clearTemplateMarker(item);
                    }
                    if (isEquipment(item))
                    {
                        PersonalArmorSetManager.equipNonSetDrops(recipient, recipientTemplate);
                    }
                }
            }
            if (transferred >= MAX_TRANSFERS_PER_PASS)
            {
                break;
            }
        }
        if (transferred > 0)
        {
            notifyParty(party, donor, transferred);
        }
        return transferred;
    }


    /** Transfer one unequipped armor-set piece for transactional group set assembly. */
    public static boolean transferSetPiece(Player donor, Player recipient, Item item)
    {
        if ((donor == null) || (recipient == null) || (item == null) || item.isEquipped() || !item.isArmor())
        {
            return false;
        }
        final boolean moved = transferPaid(donor, recipient, item, 1);
        if (moved)
        {
            PersonalGearRegistry.clearTemplateMarker(item);
        }
        return moved;
    }

    /** Return a staged set piece to its original inventory when a set could not be completed. */
    public static boolean returnSetPiece(Player donor, Player recipient, Item item)
    {
        if ((donor == null) || (recipient == null) || (item == null))
        {
            return false;
        }
        if (!transfer(recipient, donor, item, 1))
        {
            return false;
        }
        final long price = tradePrice(item, 1);
        if ((price > 0) && (recipient.getInventory().getItemByItemId(57) != null))
        {
            final Item refund = recipient.getInventory().getItemByItemId(57);
            if (!transfer(recipient, donor, refund, price))
            {
                LOGGER.warning("Could not refund Adena after rolling back a companion armor-set transfer.");
                recipient.sendMessage("Не удалось вернуть адену после отмены обмена предметами.");
                donor.sendMessage("Не удалось вернуть адену после отмены обмена предметами.");
                return false;
            }
        }
        return true;
    }

    private static boolean eligibleDonorItem(Item item, Player donor)
    {
        if ((item == null) || item.isEquipped() || item.isQuestItem()
            || (!item.isEquipable() && !item.isStackable() && !isConsumable(item)))
        {
            return false;
        }
        // Internal companion transfer is not a player-to-player trade: ordinary trade/drop
        // flags must not block template-issued Dynasty pieces or other valid inventory gear.
        return true;
    }

    private static boolean isEquipment(Item item)
    {
        if ((item == null) || !item.isEquipable() || (item.getTemplate().getBodyPart() == null))
        {
            return false;
        }
        final int slot = BodyPart.getPaperdollIndex(item.getTemplate().getBodyPart());
        return (slot == Inventory.PAPERDOLL_RHAND) || (slot == Inventory.PAPERDOLL_LHAND)
            || (slot == Inventory.PAPERDOLL_NECK) || (slot == Inventory.PAPERDOLL_LEAR)
            || (slot == Inventory.PAPERDOLL_REAR) || (slot == Inventory.PAPERDOLL_LFINGER)
            || (slot == Inventory.PAPERDOLL_RFINGER) || (slot == Inventory.PAPERDOLL_CHEST)
            || (slot == Inventory.PAPERDOLL_LEGS) || (slot == Inventory.PAPERDOLL_HEAD)
            || (slot == Inventory.PAPERDOLL_GLOVES) || (slot == Inventory.PAPERDOLL_FEET);
    }

    private static boolean isConsumable(Item item)
    {
        if (item == null)
        {
            return false;
        }
        final int id = item.getId();
        if ((id == PersonalCompanions.HP) || (id == PersonalCompanions.MP))
        {
            return true;
        }
        final String name = item.getName().toLowerCase(java.util.Locale.ROOT);
        return name.contains("soulshot") || name.contains("spiritshot") || name.contains("соска") || name.contains("заряд духа")
            || name.contains("arrow") || name.contains("bolt") || name.contains("стрел") || name.contains("болт");
    }

    private static long usefulCount(Item item, Player donor, Player recipient)
    {
        // Armor is never distributed as an independent upgrade. PersonalArmorSetManager
        // owns all armor decisions and transfers only pieces selected for a complete,
        // class-compatible set. Allowing armor through canUseAsUpgrade() here bypasses
        // the set policy and can give (for example) robe pieces to a physical DD.
        if (item.isArmor())
        {
            return 0;
        }
        if (isEquipment(item))
        {
            return canUseAsUpgrade(item, recipient) ? 1 : 0;
        }

        final int id = item.getId();
        final PhantomTemplate recipientTemplate = PhantomData.getInstance().getTemplate(recipient.getName());
        final PhantomTemplate.Gear recipientGear = recipientTemplate == null ? null : recipientTemplate.getGear(recipient.getLevel());
        final int configuredShot = recipientGear == null ? 0 : recipientGear.shots;
        final int ammo = PhantomHunterOutfit.ammoId(recipient);
        final int soulshot = PhantomHunterOutfit.shotId(recipient, false);
        final int spiritshot = PhantomHunterOutfit.shotId(recipient, true);
        final Map<Integer, Long> skillStock = PersonalCompanions.stockFor(recipient.getAllSkills(),
            recipient.getAutoUseSettings().getAutoSkills(), PhantomSummoner.summonSkill(recipient), configuredShot, 0);
        final boolean skillSupply = skillStock.containsKey(id);
        final boolean ammunition = (id == configuredShot) || (id == ammo) || (id == soulshot) || (id == spiritshot);
        if (!isConsumable(item) && !skillSupply)
        {
            return 0;
        }
        if ((id != PersonalCompanions.HP) && (id != PersonalCompanions.MP) && !ammunition && !skillSupply)
        {
            return 0;
        }
        final long current = countItem(recipient, id);
        final long target = (id == PersonalCompanions.HP || id == PersonalCompanions.MP) ? 100
            : (ammunition ? 3000 : skillStock.getOrDefault(id, 0L));
        final long donorCurrent = countItem(donor, id);
        final long donorReserve = target;
        final long deficit = target - current;
        final long surplus = donorCurrent - donorReserve;
        return Math.max(0, Math.min(Math.min(item.getCount(), deficit), surplus));
    }

    private static long countItem(Player player, int itemId)
    {
        long total = 0;
        for (Item item : player.getInventory().getItems())
        {
            if (item.getId() == itemId)
            {
                total += item.getCount();
            }
        }
        return total;
    }

    private static boolean canUseAsUpgrade(Item candidate, Player recipient)
    {
        if (!candidate.getTemplate().checkCondition(recipient, recipient, true))
        {
            return false;
        }
        for (Item owned : recipient.getInventory().getItems())
        {
            if (owned.getId() == candidate.getId())
            {
                return false;
            }
        }
        final PhantomTemplate recipientTemplate = PhantomData.getInstance().getTemplate(recipient.getName());
        if (PersonalEpicJewelryManager.isConfiguredJewelry(candidate, recipientTemplate))
        {
            return PersonalEpicJewelryManager.isPreferredUpgrade(candidate, recipient, recipientTemplate);
        }
        final int slot = BodyPart.getPaperdollIndex(candidate.getTemplate().getBodyPart());
        final int[] slots = slots(candidate.getTemplate().getBodyPart(), slot);
        if (slots.length == 0)
        {
            return false;
        }

        Item weakest = null;
        int weakestSlot = -1;
        for (int paperdollSlot : slots)
        {
            final Item worn = recipient.getInventory().getPaperdollItem(paperdollSlot);
            if (worn == null)
            {
                return true;
            }
            if ((weakest == null) || weaker(worn, weakest))
            {
                weakest = worn;
                weakestSlot = paperdollSlot;
            }
        }
        if ((weakest == null) || !weaker(weakest, candidate))
        {
            return false;
        }

        // A two-handed weapon occupies both hands; the normal equip path decides the final slot.
        return weakestSlot >= 0;
    }

    private static int[] slots(BodyPart part, int slot)
    {
        if ((part == BodyPart.R_EAR) || (part == BodyPart.L_EAR) || (part == BodyPart.LR_EAR))
        {
            return new int[] { Inventory.PAPERDOLL_LEAR, Inventory.PAPERDOLL_REAR };
        }
        if ((part == BodyPart.R_FINGER) || (part == BodyPart.L_FINGER) || (part == BodyPart.LR_FINGER))
        {
            return new int[] { Inventory.PAPERDOLL_LFINGER, Inventory.PAPERDOLL_RFINGER };
        }
        if (slot == Inventory.PAPERDOLL_RHAND)
        {
            return new int[] { Inventory.PAPERDOLL_RHAND };
        }
        if (slot == Inventory.PAPERDOLL_LHAND)
        {
            return new int[] { Inventory.PAPERDOLL_LHAND };
        }
        if ((slot == Inventory.PAPERDOLL_NECK) || (slot == Inventory.PAPERDOLL_CHEST)
            || (slot == Inventory.PAPERDOLL_LEGS) || (slot == Inventory.PAPERDOLL_HEAD)
            || (slot == Inventory.PAPERDOLL_GLOVES) || (slot == Inventory.PAPERDOLL_FEET))
        {
            return new int[] { slot };
        }
        return new int[0];
    }

    private static boolean weaker(Item left, Item right)
    {
        final int leftGrade = left.getTemplate().getCrystalType().getLevel();
        final int rightGrade = right.getTemplate().getCrystalType().getLevel();
        return (leftGrade < rightGrade) || ((leftGrade == rightGrade)
            && (left.getTemplate().getReferencePrice() < right.getTemplate().getReferencePrice()));
    }

    private static boolean transferPaid(Player donor, Player recipient, Item item, long count)
    {
        if ((donor == null) || (recipient == null) || (item == null) || (count <= 0))
        {
            return false;
        }
        if (donor == recipient)
        {
            return transfer(donor, recipient, item, count);
        }
        final long price = tradePrice(item, count);
        if (price <= 0)
        {
            donor.sendMessage("Обмен отменён: для предмета " + item.getName() + " не удалось определить цену.");
            recipient.sendMessage("Обмен отменён: для предмета " + item.getName() + " не удалось определить цену.");
            return false;
        }
        // The recipient is the buyer; Adena must flow from buyer to the item owner.
        final long buyerAdenaBefore = recipient.getAdena();
        final long sellerAdenaBefore = donor.getAdena();
        final Item adena = recipient.getInventory().getItemByItemId(57);
        if ((adena == null) || (adena.getCount() < price))
        {
            recipient.sendMessage("Недостаточно адены для покупки " + item.getName() + ": требуется " + price + ".");
            donor.sendMessage(recipient.getName() + " не может купить " + item.getName() + ": недостаточно адены.");
            return false;
        }
        if (!transfer(recipient, donor, adena, price))
        {
            return false;
        }
        if (transfer(donor, recipient, item, count))
        {
            try
            {
                CompanionWebApi.recordCompanionTrade(donor, recipient, item, count, price,
                    buyerAdenaBefore, recipient.getAdena(), sellerAdenaBefore, donor.getAdena());
            }
            catch (Exception e)
            {
                LOGGER.log(Level.WARNING, "Could not record companion-to-companion trade.", e);
            }
            final String message = recipient.getName() + " купил у " + donor.getName() + " предмет " + item.getName() + " за " + price + " адены.";
            donor.sendMessage(message);
            recipient.sendMessage(message);
            return true;
        }

        // Roll back the currency leg if the native item transfer did not complete.
        final Item refund = donor.getInventory().getItemByItemId(57);
        if ((refund == null) || !transfer(donor, recipient, refund, price))
        {
            LOGGER.warning("Companion trade item transfer failed and Adena rollback also failed.");
            donor.sendMessage("Ошибка обмена: предмет не передан, возврат адены не подтверждён.");
            recipient.sendMessage("Ошибка обмена: предмет не передан, возврат адены не подтверждён.");
        }
        return false;
    }

    private static long tradePrice(Item item, long count)
    {
        if ((item == null) || (count <= 0))
        {
            return 0;
        }
        try
        {
            return Math.multiplyExact(PersonalCompanionLiveShop.unitPrice(item.getId()), count);
        }
        catch (ArithmeticException e)
        {
            return 0;
        }
    }

    private static boolean transfer(Player donor, Player recipient, Item item, long count)
    {
        try
        {
            final Object source = donor.getInventory();
            final Object target = recipient.getInventory();
            for (Method method : source.getClass().getMethods())
            {
                final Class<?>[] p = method.getParameterTypes();
                if (!method.getName().equals("transferItem") || (p.length != 6) || (p[0] != ItemProcessType.class)
                    || ((p[1] != int.class) && (p[1] != Integer.class))
                    || ((p[2] != long.class) && (p[2] != Long.class))
                    || !p[3].isAssignableFrom(target.getClass()) || !p[4].isAssignableFrom(donor.getClass()))
                {
                    continue;
                }

                final long before = item.getCount();
                final Object result = method.invoke(source, ItemProcessType.TRANSFER, item.getObjectId(), count, target, donor, null);
                final Item remaining = donor.getInventory().getItemByObjectId(item.getObjectId());
                return (result != null) && ((remaining == null) || (remaining.getCount() <= (before - count)));
            }
        }
        catch (Exception e)
        {
            LOGGER.log(Level.FINE, "Native companion item transfer failed.", e);
        }
        return false;
    }

    private static void notifyParty(Party party, Player donor, int transferred)
    {
        final String message = "Автораспределение предметов: " + donor.getName() + " передал напарникам " + transferred + " предмет(ов).";
        for (Player member : party.getMembers())
        {
            member.sendMessage(message);
        }
    }
}
