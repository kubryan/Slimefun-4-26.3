package com.kubryan.sfutilitybridge.quest;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.filter.TrashFilterManager;
import com.kubryan.sfutilitybridge.input.InputValidator;
import io.github.thebusybiscuit.slimefun4.api.events.MultiBlockInteractEvent;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.api.player.PlayerProfile;
import io.github.thebusybiscuit.slimefun4.api.researches.Research;
import io.github.thebusybiscuit.slimefun4.core.guide.SlimefunGuide;
import io.github.thebusybiscuit.slimefun4.implementation.Slimefun;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class QuestManager implements Listener {

    private final SFUtilityBridge plugin;
    private final File questsFile;
    private final File progressFile;

    private final Map<String, QuestCategory> categories = new LinkedHashMap<>();
    private final Map<String, QuestDefinition> questsById = new LinkedHashMap<>();
    private final Map<String, List<QuestDefinition>> questsByCategory = new LinkedHashMap<>();
    private final Map<UUID, PlayerQuestProgress> progressByPlayer = new ConcurrentHashMap<>();

    private boolean featureEnabled;

    public QuestManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.questsFile = new File(plugin.getDataFolder(), "quests.yml");
        this.progressFile = new File(plugin.getDataFolder(), "quest-progress.yml");
        reload();
    }

    public void reload() {
        this.featureEnabled = plugin.getConfig().getBoolean("quests.enabled", true);
        ensureQuestsFileExists();
        loadQuestsDefinition();
        loadPlayerProgress();
    }

    public void shutdown() {
        savePlayerProgress();
    }

    public boolean isFeatureEnabled() {
        return featureEnabled;
    }

    /**
     * 監聽玩家在世界中實際使用黏液科技多方塊機器（例如增強型工作台、堆肥機等）。
     * 不設 ignoreCancelled = true，確保即使觸發了潛行批次合成也能正常紀錄進度。
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onMultiBlockInteract(MultiBlockInteractEvent event) {
        if (!featureEnabled) {
            return;
        }
        Player player = event.getPlayer();
        SlimefunItem sfItem = event.getMultiBlock().getSlimefunItem();
        if (player == null || sfItem == null) {
            return;
        }

        String id = sfItem.getId().toUpperCase(Locale.ROOT);
        PlayerQuestProgress progress = getOrCreateProgress(player.getUniqueId());
        if (progress.usedMultiblocks.add(id)) {
            savePlayerProgress();
        }
    }

    private void ensureQuestsFileExists() {
        if (!questsFile.exists()) {
            if (plugin.getResource("quests.yml") != null) {
                plugin.saveResource("quests.yml", false);
            }
            return;
        }
        try (InputStream in = plugin.getResource("quests.yml")) {
            if (in == null) {
                return;
            }
            YamlConfiguration bundled = YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8));
            YamlConfiguration current = YamlConfiguration.loadConfiguration(questsFile);
            boolean changed = false;

            ConfigurationSection bundledCats = bundled.getConfigurationSection("categories");
            if (bundledCats != null) {
                for (String catKey : bundledCats.getKeys(false)) {
                    if (!current.contains("categories." + catKey)) {
                        current.set("categories." + catKey, bundledCats.getConfigurationSection(catKey));
                        changed = true;
                    }
                }
            }

            ConfigurationSection bundledQuests = bundled.getConfigurationSection("quests");
            if (bundledQuests != null) {
                for (String qKey : bundledQuests.getKeys(false)) {
                    if (!current.contains("quests." + qKey)) {
                        current.set("quests." + qKey, bundledQuests.getConfigurationSection(qKey));
                        changed = true;
                    }
                }
            }

            // 自動遷移舊版多方塊任務條件，避免管理員未手動覆蓋 quests.yml 導致無法完成
            if (current.contains("quests.main_1_workbench")
                    && !current.contains("quests.main_1_workbench.conditions.multiblocks")) {
                current.set("quests.main_1_workbench.conditions.multiblocks", List.of("ENHANCED_CRAFTING_TABLE"));
                current.set("quests.main_1_workbench.conditions.vanilla-items", null);
                changed = true;
            }
            if (current.contains("quests.starter_3_composter")
                    && !current.contains("quests.starter_3_composter.conditions.multiblocks")) {
                current.set("quests.starter_3_composter.conditions.multiblocks", List.of("COMPOSTER"));
                changed = true;
            }

            if (changed) {
                current.save(questsFile);
            }
        } catch (IOException e) {
            plugin.getLogger().warning("合併新版 quests.yml 時發生錯誤: " + e.getMessage());
        }
    }

    private void loadQuestsDefinition() {
        categories.clear();
        questsById.clear();
        questsByCategory.clear();

        if (!questsFile.exists()) {
            return;
        }
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(questsFile);

        ConfigurationSection catSec = cfg.getConfigurationSection("categories");
        if (catSec != null) {
            for (String id : catSec.getKeys(false)) {
                ConfigurationSection sec = catSec.getConfigurationSection(id);
                if (sec == null) {
                    continue;
                }
                String name = sec.getString("name", id);
                Material icon = parseMaterial(sec.getString("icon"), Material.BOOK);
                boolean sequential = sec.getBoolean("sequential", false);
                String unlockAfter = sec.getString("unlock-after", "");
                List<String> desc = sec.getStringList("description");
                categories.put(id, new QuestCategory(id, name, icon, sequential, unlockAfter, desc));
                questsByCategory.put(id, new ArrayList<>());
            }
        }

        ConfigurationSection qSec = cfg.getConfigurationSection("quests");
        if (qSec != null) {
            for (String id : qSec.getKeys(false)) {
                ConfigurationSection sec = qSec.getConfigurationSection(id);
                if (sec == null) {
                    continue;
                }
                String catId = sec.getString("category", "main");
                if (!categories.containsKey(catId)) {
                    categories.put(catId, new QuestCategory(catId, catId, Material.BOOK, false, "", List.of()));
                    questsByCategory.put(catId, new ArrayList<>());
                }

                int order = sec.getInt("order", 999);
                String name = sec.getString("name", id);
                Material icon = parseMaterial(sec.getString("icon"), Material.PAPER);
                String guideItem = sec.getString("guide-item", "");
                List<String> lore = sec.getStringList("lore");
                int xp = Math.max(0, sec.getInt("xp", 50));

                ConfigurationSection cond = sec.getConfigurationSection("conditions");
                List<String> multiblocks = cond != null ? cond.getStringList("multiblocks") : List.of();
                List<String> sfItems = cond != null ? cond.getStringList("sf-items") : List.of();
                List<String> vanillaItems = cond != null ? cond.getStringList("vanilla-items") : List.of();
                List<String> researches = cond != null ? cond.getStringList("researches") : List.of();
                String statCond = cond != null ? cond.getString("stat", "") : "";

                List<String> rewards = sec.getStringList("rewards");

                QuestDefinition def = new QuestDefinition(
                        id, catId, order, name, icon, guideItem, lore,
                        multiblocks, sfItems, vanillaItems, researches, statCond, xp, rewards
                );
                questsById.put(id, def);
                questsByCategory.get(catId).add(def);
            }
        }

        for (List<QuestDefinition> list : questsByCategory.values()) {
            list.sort(Comparator.comparingInt(QuestDefinition::order));
        }
    }

    public List<QuestCategory> getCategories() {
        return new ArrayList<>(categories.values());
    }

    public List<QuestCategory> getVisibleCategories(Player player) {
        List<QuestCategory> visible = new ArrayList<>();
        for (QuestCategory cat : categories.values()) {
            if (isCategoryUnlocked(player, cat)) {
                visible.add(cat);
            }
        }
        return visible;
    }

    public boolean isCategoryUnlocked(Player player, QuestCategory category) {
        if (category == null) {
            return false;
        }
        String prereq = category.unlockAfter();
        if (prereq == null || prereq.isBlank()) {
            return true;
        }
        PlayerQuestProgress progress = getOrCreateProgress(player.getUniqueId());
        return progress.claimedQuests.contains(prereq.trim());
    }

    public QuestCategory getCategory(String id) {
        return categories.get(id);
    }

    public List<QuestDefinition> getQuestsInCategory(String categoryId) {
        return questsByCategory.getOrDefault(categoryId, Collections.emptyList());
    }

    public List<QuestDefinition> getVisibleQuestsInCategory(Player player, String categoryId) {
        List<QuestDefinition> all = getQuestsInCategory(categoryId);
        List<QuestDefinition> visible = new ArrayList<>(all.size());
        for (QuestDefinition quest : all) {
            if (getQuestStatus(player, quest) != QuestStatus.LOCKED) {
                visible.add(quest);
            }
        }
        return visible;
    }

    public int getTotalQuestCount() {
        return questsById.size();
    }

    public int getClaimedCount(UUID uuid) {
        PlayerQuestProgress progress = progressByPlayer.get(uuid);
        return progress == null ? 0 : progress.claimedQuests.size();
    }

    public SlimefunItem resolveGuideTarget(QuestDefinition quest) {
        if (quest == null || !Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
            return null;
        }

        if (quest.guideItemId() != null && !quest.guideItemId().isBlank()) {
            SlimefunItem custom = SlimefunItem.getById(quest.guideItemId().trim().toUpperCase(Locale.ROOT));
            if (custom != null) {
                return custom;
            }
        }

        for (String mbId : quest.multiblocks()) {
            if (mbId == null || mbId.isBlank()) {
                continue;
            }
            SlimefunItem mbItem = SlimefunItem.getById(mbId.trim().toUpperCase(Locale.ROOT));
            if (mbItem != null) {
                return mbItem;
            }
        }

        for (String sfId : quest.sfItems()) {
            if (sfId == null || sfId.isBlank()) {
                continue;
            }
            SlimefunItem item = SlimefunItem.getById(sfId.trim().toUpperCase(Locale.ROOT));
            if (item != null) {
                return item;
            }
        }

        for (String resKey : quest.researches()) {
            if (resKey == null || resKey.isBlank()) {
                continue;
            }
            String normalized = resKey.trim().toLowerCase(Locale.ROOT);
            for (Research r : Slimefun.getRegistry().getResearches()) {
                if (r.getKey().getKey().toLowerCase(Locale.ROOT).equals(normalized) && !r.getAffectedItems().isEmpty()) {
                    return r.getAffectedItems().getFirst();
                }
            }
        }

        return null;
    }

    public boolean openQuestGuidePage(Player player, String questId) {
        if (player == null || !player.isOnline()) {
            return false;
        }
        QuestDefinition quest = questsById.get(questId);
        SlimefunItem target = resolveGuideTarget(quest);
        if (target == null) {
            return false;
        }

        player.playSound(player.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 1.0f, 1.1f);
        player.closeInventory();

        long delay = InputValidator.isBedrockPlayer(player) ? 2L : 1L;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            PlayerProfile.get(player, profile -> {
                Runnable openTask = () -> {
                    if (player.isOnline()) {
                        SlimefunGuide.displayItem(profile, target, true);
                    }
                };
                if (Bukkit.isPrimaryThread()) {
                    openTask.run();
                } else {
                    Bukkit.getScheduler().runTask(plugin, openTask);
                }
            });
        }, delay);

        return true;
    }

    public QuestStatus getQuestStatus(Player player, QuestDefinition quest) {
        PlayerQuestProgress progress = getOrCreateProgress(player.getUniqueId());
        if (progress.claimedQuests.contains(quest.id())) {
            return QuestStatus.CLAIMED;
        }

        QuestCategory cat = categories.get(quest.categoryId());
        if (cat != null && !isCategoryUnlocked(player, cat)) {
            return QuestStatus.LOCKED;
        }

        if (cat != null && cat.sequential()) {
            List<QuestDefinition> chain = getQuestsInCategory(cat.id());
            for (QuestDefinition step : chain) {
                if (step.id().equals(quest.id())) {
                    break;
                }
                if (!progress.claimedQuests.contains(step.id())) {
                    return QuestStatus.LOCKED;
                }
            }
        }

        return meetsConditions(player, progress, quest) ? QuestStatus.READY_TO_CLAIM : QuestStatus.IN_PROGRESS;
    }

    public boolean claimQuest(Player player, String questId) {
        QuestDefinition quest = questsById.get(questId);
        if (quest == null || player == null || !player.isOnline()) {
            return false;
        }
        QuestStatus status = getQuestStatus(player, quest);
        if (status != QuestStatus.READY_TO_CLAIM) {
            return false;
        }

        PlayerQuestProgress progress = getOrCreateProgress(player.getUniqueId());
        progress.claimedQuests.add(quest.id());
        savePlayerProgress();

        if (quest.xp() > 0) {
            player.giveExp(quest.xp());
        }

        List<ItemStack> rewardStacks = parseItemList(quest.rewards());
        for (ItemStack reward : rewardStacks) {
            Map<Integer, ItemStack> overflow = player.getInventory().addItem(reward);
            for (ItemStack drop : overflow.values()) {
                player.getWorld().dropItemNaturally(player.getLocation(), drop);
            }
        }

        player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.85f, 1.15f);
        player.sendMessage(ChatColor.translateAlternateColorCodes(
                '&',
                "&a&l✔ 完成開荒任務：&f" + quest.name() + " &7（獲得 &e+" + quest.xp() + " XP &7與開荒補給！）"
        ));

        QuestDefinition nextChapter = findNextUnlockedChapter(player, quest);
        if (nextChapter != null) {
            player.sendMessage(ChatColor.translateAlternateColorCodes(
                    '&',
                    "&6&l✦ 解鎖新章節：&f" + nextChapter.name()
            ));
        }
        return true;
    }

    private QuestDefinition findNextUnlockedChapter(Player player, QuestDefinition justClaimed) {
        QuestCategory cat = categories.get(justClaimed.categoryId());
        if (cat == null || !cat.sequential()) {
            return null;
        }
        List<QuestDefinition> chain = getQuestsInCategory(cat.id());
        for (int i = 0; i < chain.size(); i++) {
            if (chain.get(i).id().equals(justClaimed.id()) && i + 1 < chain.size()) {
                QuestDefinition candidate = chain.get(i + 1);
                if (getQuestStatus(player, candidate) != QuestStatus.LOCKED) {
                    return candidate;
                }
            }
        }
        return null;
    }

    public void recordStatIncrement(UUID uuid, String statKey, int delta) {
        if (!featureEnabled || uuid == null || statKey == null || delta <= 0) {
            return;
        }
        PlayerQuestProgress progress = getOrCreateProgress(uuid);
        progress.stats.merge(statKey, delta, Integer::sum);
    }

    public void recordPlayerExploration(Player player, Location loc) {
        if (!featureEnabled || player == null || loc == null || loc.getWorld() == null) {
            return;
        }
        PlayerQuestProgress progress = getOrCreateProgress(player.getUniqueId());
        String biomeKey = loc.getBlock().getBiome().getKey().getKey().toLowerCase(Locale.ROOT);
        progress.visitedBiomes.add(biomeKey);

        if (biomeKey.contains("desert") || biomeKey.contains("ocean") || biomeKey.contains("badlands")) {
            progress.stats.put("high_oil_biome", 1);
        }

        if (loc.getBlockY() < 0) {
            ItemStack mainHand = player.getInventory().getItemInMainHand();
            Material mat = mainHand.getType();
            if (mat == Material.IRON_PICKAXE || mat == Material.DIAMOND_PICKAXE || mat == Material.NETHERITE_PICKAXE) {
                progress.stats.put("deep_cave_miner", 1);
            }
        }
    }

    private boolean meetsConditions(Player player, PlayerQuestProgress progress, QuestDefinition quest) {
        // 1. 檢查是否已在世界中搭建並互動過指定多方塊機器
        if (!quest.multiblocks().isEmpty()) {
            for (String mbId : quest.multiblocks()) {
                if (mbId != null && progress.usedMultiblocks.contains(mbId.trim().toUpperCase(Locale.ROOT))) {
                    return true;
                }
            }
        }

        // 2. 檢查統計條件
        if (quest.statCondition() != null && !quest.statCondition().isBlank()) {
            String[] parts = quest.statCondition().split(":");
            String key = parts[0].trim();
            int target = parts.length >= 2 ? parseIntSafe(parts[1].trim(), 1) : 1;

            int current = switch (key) {
                case "biomes_visited" -> progress.visitedBiomes.size();
                case "trash_rules" -> {
                    TrashFilterManager tfm = plugin.getTrashFilterManager();
                    yield tfm != null ? tfm.getEntries(player).size() : 0;
                }
                default -> progress.stats.getOrDefault(key, 0);
            };
            if (current >= target) {
                return true;
            }
        }

        // 3. 檢查背包持有 Slimefun 物品
        if (!quest.sfItems().isEmpty()) {
            Set<String> targetIds = new HashSet<>();
            for (String raw : quest.sfItems()) {
                targetIds.add(raw.trim().toUpperCase(Locale.ROOT));
            }
            for (ItemStack stack : player.getInventory().getContents()) {
                if (stack == null || stack.getType().isAir()) {
                    continue;
                }
                SlimefunItem sf = SlimefunItem.getByItem(stack);
                if (sf != null && targetIds.contains(sf.getId().toUpperCase(Locale.ROOT))) {
                    return true;
                }
            }
        }

        // 4. 檢查背包持有原版物品
        if (!quest.vanillaItems().isEmpty()) {
            for (String spec : quest.vanillaItems()) {
                String[] parts = spec.split(":");
                Material mat = parseMaterial(parts[0], null);
                int requiredAmount = parts.length >= 2 ? parseIntSafe(parts[1].trim(), 1) : 1;
                if (mat != null && countMaterial(player, mat) >= requiredAmount) {
                    return true;
                }
            }
        }

        // 5. 檢查已解鎖 Slimefun 研究
        if (!quest.researches().isEmpty()) {
            Optional<PlayerProfile> profileOpt = PlayerProfile.find(player);
            if (profileOpt.isPresent()) {
                PlayerProfile profile = profileOpt.get();
                Set<String> targetKeys = new HashSet<>();
                for (String k : quest.researches()) {
                    targetKeys.add(k.trim().toLowerCase(Locale.ROOT));
                }
                for (Research r : Slimefun.getRegistry().getResearches()) {
                    if (targetKeys.contains(r.getKey().getKey().toLowerCase(Locale.ROOT)) && profile.hasUnlocked(r)) {
                        return true;
                    }
                }
            }
        }

        return false;
    }

    private int countMaterial(Player player, Material mat) {
        int total = 0;
        for (ItemStack item : player.getInventory().getStorageContents()) {
            if (item != null && item.getType() == mat) {
                total += item.getAmount();
            }
        }
        return total;
    }

    private List<ItemStack> parseItemList(List<String> specs) {
        List<ItemStack> result = new ArrayList<>();
        for (String spec : specs) {
            if (spec == null || spec.isBlank()) {
                continue;
            }
            String[] parts = spec.split(":");
            Material mat = parseMaterial(parts[0], null);
            int amount = parts.length >= 2 ? Math.max(1, parseIntSafe(parts[1].trim(), 1)) : 1;
            if (mat != null && mat.isItem() && !mat.isAir()) {
                result.add(new ItemStack(mat, amount));
            }
        }
        return result;
    }

    private PlayerQuestProgress getOrCreateProgress(UUID uuid) {
        return progressByPlayer.computeIfAbsent(uuid, k -> new PlayerQuestProgress());
    }

    private void loadPlayerProgress() {
        progressByPlayer.clear();
        if (!progressFile.exists()) {
            return;
        }
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(progressFile);
        ConfigurationSection playersSec = cfg.getConfigurationSection("players");
        if (playersSec == null) {
            return;
        }
        for (String uuidStr : playersSec.getKeys(false)) {
            try {
                UUID uuid = UUID.fromString(uuidStr);
                ConfigurationSection sec = playersSec.getConfigurationSection(uuidStr);
                if (sec == null) {
                    continue;
                }
                PlayerQuestProgress p = new PlayerQuestProgress();
                p.claimedQuests.addAll(sec.getStringList("claimed"));
                p.visitedBiomes.addAll(sec.getStringList("biomes"));
                p.usedMultiblocks.addAll(sec.getStringList("multiblocks"));
                ConfigurationSection statsSec = sec.getConfigurationSection("stats");
                if (statsSec != null) {
                    for (String k : statsSec.getKeys(false)) {
                        p.stats.put(k, statsSec.getInt(k, 0));
                    }
                }
                progressByPlayer.put(uuid, p);
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    public void savePlayerProgress() {
        YamlConfiguration cfg = new YamlConfiguration();
        for (Map.Entry<UUID, PlayerQuestProgress> entry : progressByPlayer.entrySet()) {
            String base = "players." + entry.getKey() + ".";
            PlayerQuestProgress p = entry.getValue();
            cfg.set(base + "claimed", new ArrayList<>(p.claimedQuests));
            cfg.set(base + "biomes", new ArrayList<>(p.visitedBiomes));
            cfg.set(base + "multiblocks", new ArrayList<>(p.usedMultiblocks));
            for (Map.Entry<String, Integer> st : p.stats.entrySet()) {
                cfg.set(base + "stats." + st.getKey(), st.getValue());
            }
        }
        try {
            if (!plugin.getDataFolder().exists()) {
                plugin.getDataFolder().mkdirs();
            }
            cfg.save(progressFile);
        } catch (IOException e) {
            plugin.getLogger().warning("儲存 quest-progress.yml 失敗: " + e.getMessage());
        }
    }

    private static Material parseMaterial(String raw, Material fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        Material m = Material.matchMaterial(raw.trim().toUpperCase(Locale.ROOT));
        return (m != null && m.isItem() && !m.isAir()) ? m : fallback;
    }

    private static int parseIntSafe(String raw, int fallback) {
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public enum QuestStatus {
        LOCKED,
        IN_PROGRESS,
        READY_TO_CLAIM,
        CLAIMED
    }

    public record QuestCategory(
            String id,
            String name,
            Material icon,
            boolean sequential,
            String unlockAfter,
            List<String> description
    ) {}

    public record QuestDefinition(
            String id,
            String categoryId,
            int order,
            String name,
            Material icon,
            String guideItemId,
            List<String> lore,
            List<String> multiblocks,
            List<String> sfItems,
            List<String> vanillaItems,
            List<String> researches,
            String statCondition,
            int xp,
            List<String> rewards
    ) {}

    private static final class PlayerQuestProgress {
        final Set<String> claimedQuests = ConcurrentHashMap.newKeySet();
        final Set<String> visitedBiomes = ConcurrentHashMap.newKeySet();
        final Set<String> usedMultiblocks = ConcurrentHashMap.newKeySet();
        final Map<String, Integer> stats = new ConcurrentHashMap<>();
    }
}