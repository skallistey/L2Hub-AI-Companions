package org.l2jmobius.gameserver.managers.phantom;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.l2jmobius.gameserver.entity.actor.Player;
import org.l2jmobius.gameserver.entity.item.enums.ItemProcessType;
import org.l2jmobius.gameserver.entity.item.instance.Item;

/** Strict, owner-only sale policy for personal companion junk. */
public final class PersonalCompanionJunkSale
{
    private static final String DEFAULT_CONFIG = "{\n" +
        "  \"version\": 1,\n" +
        "  \"allowItemIds\": [],\n" +
        "  \"allowNameContains\": [\"arrow\", \"bolt\", \"стрел\", \"болт\", \"scroll of escape\", \"scroll of teleport\", \"свиток телепорта\", \"свиток возвращения\"],\n" +
        "  \"allowNameEndsWith\": [\"part\", \"piece\", \"часть\", \"кусок\"],\n" +
        "  \"excludeIfArcherNameContains\": [\"arrow\", \"bolt\", \"стрел\", \"болт\"],\n" +
        "  \"denyNameContains\": [\"recipe\", \"рецепт\", \"crystal\", \"кристалл\", \"ore\", \"руда\", \"leather\", \"кожа\", \"bone\", \"кость\", \"thread\", \"нить\", \"coal\", \"уголь\", \"charcoal\", \"fiber\", \"волокно\", \"ingot\", \"слиток\", \"gemstone\", \"камень\"]\n" +
        "}";
    private static volatile SaleRules cachedRules;
    private static volatile long cachedModified = Long.MIN_VALUE;
    private record SaleRules(Set<Integer> allowIds, List<String> allowContains, List<String> allowEndsWith, List<String> archerExclusions, List<String> denyContains) {}

    private PersonalCompanionJunkSale()
    {
    }

    /** Sells only approved junk to the NPC-equivalent half reference price. */
    public static String sell(Player owner, String templateName)
    {
        final PhantomTemplate template = PhantomData.getInstance().getTemplate(templateName);
        if ((template == null) || !PersonalCompanions.personal(template)
            || !PhantomCompanionManager.getInstance().isOwner(owner, template)
            || !PhantomCompanionManager.getInstance().isPartiedWith(owner, template))
        {
            return "Продажа отменена: напарник не найден или доступ запрещён.";
        }

        final Player companion = PhantomManager.getInstance().getPhantom(template);
        if (companion == null)
        {
            return "Напарник не загружен.";
        }

        final boolean archer = isArcher(companion.getPlayerClass().getId());
        long earned = 0;
        int sold = 0;
        for (Item item : new ArrayList<>(companion.getInventory().getItems()))
        {
            if (!isApproved(item, archer))
            {
                continue;
            }

            final long unitPrice = item.getTemplate().getReferencePrice() / 2L;
            final long value;
            try
            {
                value = Math.multiplyExact(unitPrice, item.getCount());
            }
            catch (ArithmeticException e)
            {
                continue;
            }
            if ((value <= 0) || !item.getTemplate().isSellable())
            {
                continue;
            }

            if (item.isEquipped())
            {
                companion.getInventory().unEquipItemInSlot(item.getLocationSlot());
            }
            if (companion.destroyItem(ItemProcessType.SELL, item, companion, false))
            {
                PhantomCompat.addAdena(companion, ItemProcessType.SELL, value, companion, false);
                earned += value;
                sold++;
            }
        }

        return sold == 0 ? "Мусора для продажи нет." :
            "Продано предметов: " + sold + ". Выручка: " + earned + " адены.";
    }

    private static boolean isApproved(Item item, boolean archer)
    {
        if ((item == null) || item.isEquipped() || item.isQuestItem() || !item.getTemplate().isSellable() || (item.getTemplate().getReferencePrice() <= 0) || (item.getId() == 57)) return false;
        final String name = item.getName().toLowerCase(Locale.ROOT);
        final SaleRules rules = rules();
        if (rules.denyContains().stream().anyMatch(name::contains)) return false;
        if (archer && rules.archerExclusions().stream().anyMatch(name::contains)) return false;
        return rules.allowIds().contains(item.getId()) || rules.allowContains().stream().anyMatch(name::contains) || rules.allowEndsWith().stream().anyMatch(name::endsWith);
    }

    /** Reload the editable whitelist when its file timestamp changes. */
    private static SaleRules rules()
    {
        try
        {
            final Path file = configFile();
            if (!Files.isRegularFile(file)) { Files.createDirectories(file.getParent()); Files.writeString(file, DEFAULT_CONFIG + System.lineSeparator(), StandardCharsets.UTF_8, StandardOpenOption.CREATE); }
            final long modified = Files.getLastModifiedTime(file).toMillis();
            if ((cachedRules != null) && (modified == cachedModified)) return cachedRules;
            synchronized (PersonalCompanionJunkSale.class)
            {
                if ((cachedRules == null) || (modified != cachedModified)) {
                    final String json = Files.readString(file, StandardCharsets.UTF_8);
                    cachedRules = new SaleRules(readIds(json, "allowItemIds"), readStrings(json, "allowNameContains"), readStrings(json, "allowNameEndsWith"), readStrings(json, "excludeIfArcherNameContains"), readStrings(json, "denyNameContains"));
                    cachedModified = modified;
                }
                return cachedRules;
            }
        }
        catch (Exception e) { return new SaleRules(Set.of(), List.of(), List.of(), List.of(), List.of(" ")); }
    }

    private static Path configFile()
    {
        Path probe = Path.of("").toAbsolutePath().normalize();
        for (int depth = 0; (probe != null) && (depth < 8); depth++, probe = probe.getParent())
            if (Files.isDirectory(probe.resolve("game")) && Files.isDirectory(probe.resolve("login"))) return probe.resolve(".l2hub-web-console").resolve("junk-whitelist.json");
        return Path.of(".l2hub-web-console").toAbsolutePath().normalize().resolve("junk-whitelist.json");
    }

    private static Set<Integer> readIds(String json, String key)
    {
        final Set<Integer> result = new HashSet<>();
        final Matcher array = Pattern.compile("\\\"" + Pattern.quote(key) + "\\\"\\s*:\\s*\\[(.*?)\\]", Pattern.DOTALL).matcher(json);
        if (array.find()) { final Matcher number = Pattern.compile("\\d+").matcher(array.group(1)); while (number.find()) try { result.add(Integer.parseInt(number.group())); } catch (NumberFormatException ignored) {} }
        return Set.copyOf(result);
    }

    private static List<String> readStrings(String json, String key)
    {
        final List<String> result = new ArrayList<>();
        final Matcher array = Pattern.compile("\\\"" + Pattern.quote(key) + "\\\"\\s*:\\s*\\[(.*?)\\]", Pattern.DOTALL).matcher(json);
        if (array.find()) { final Matcher value = Pattern.compile("\\\"([^\\\"]*)\\\"").matcher(array.group(1)); while (value.find()) result.add(value.group(1).toLowerCase(Locale.ROOT)); }
        return List.copyOf(result);
    }
    private static boolean isArcher(int classId)
    {
        return switch (classId)
        {
            case 9, 24, 37, 92, 102, 109 -> true;
            default -> false;
        };
    }
}
