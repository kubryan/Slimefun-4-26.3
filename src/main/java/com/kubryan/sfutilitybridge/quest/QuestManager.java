package com.kubryan.sfutilitybridge.quest;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.database.AbstractRepository;
import com.kubryan.sfutilitybridge.filter.TrashFilterManager;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.input.InputValidator;
import com.kubryan.sfutilitybridge.waypoint.WaypointManager;
import io.github.thebusybiscuit.slimefun4.api.events.MultiBlockInteractEvent;
import io.github.thebusybiscuit.slimefun4.api.events.ResearchUnlockEvent;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.api.player.PlayerProfile;
import io.github.thebusybiscuit.slimefun4.api.researches.Research;
import io.github.thebusybiscuit.slimefun4.core.guide.SlimefunGuide;
import io.github.thebusybiscuit.slimefun4.implementation.Slimefun;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitTask;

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

    private static final long TRACKER_INTERVAL_TICKS = 60L; // 每 3 秒巡檢一次探索與背包進度
    private static final int AUTO_SAVE_EVERY_TICKS = 20;    // 每 20 次巡檢（約 60 秒）若資料有變更則存檔

    private final SFUtilityBridge plugin;
    private final File questsFile;
    private final File progressFile;
    private final QuestProgressRepository repository;

    private final Map<String, QuestCategory> categories = new LinkedHashMap<>();
    private final Map<String, QuestDefinition> questsById = new LinkedHashMap<>();
    private final Map<String, List<QuestDefinition>> questsByCategory = new LinkedHashMap<>();
    private final Map<UUID, PlayerQuestProgress> progressByPlayer = new ConcurrentHashMap<>();

    private boolean featureEnabled;
    private volatile boolean dirty = false;
    private BukkitTask trackerTask;
    private int trackerCycles = 0;

    public QuestManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.questsFile = new File(plugin.getDataFolder(), "content/quests.yml");
        this.progressFile = new File(plugin.getDataFolder(), "quest-progress.yml");
        this.repository = (plugin.getDatabaseManager() != null)
                ? new QuestProgressRepository(plugin.getDatabaseManager())
                : null;
        if (this.repository != null) {
            this.repository.initialize();
        }
        reload();
    }

    public void start() {
        stopTracker();
        if (!featureEnabled) {
            return;
        }
        this.trackerTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!featureEnabled) {
                return;
            }
            for (Player player : Bukkit.getOnlinePlayers()) {
                recordPlayerExploration(player, player.getLocation());
                scanInventoryForSfItems(player);
                notifyNewlyReadyQuests(player);
            }
            trackerCycles++;
            if (dirty && trackerCycles >= AUTO_SAVE_EVERY_TICKS) {
                trackerCycles = 0;
                savePlayerProgress();
            }
        }, 40L, TRACKER_INTERVAL_TICKS);
    }

    public void reload() {
        // 重載前先將記憶體中尚未落盤的進度同步寫出，避免最多 60 秒內的探索／統計進度遺失
        if (!progressByPlayer.isEmpty() && dirty) {
            savePlayerProgressSync();
        }
        this.featureEnabled = plugin.getConfig().getBoolean("quests.enabled", true);
        ensureQuestsFileExists();
        loadQuestsDefinition();
        loadPlayerProgress();
        if (featureEnabled) {
            start();
        } else {
            stopTracker();
        }
    }

    public void shutdown() {
        stopTracker();
        savePlayerProgressSync();
    }

    private void stopTracker() {
        if (trackerTask != null) {
            trackerTask.cancel();
            trackerTask = null;
        }
    }

    public boolean isFeatureEnabled() {
        return featureEnabled;
    }

    public Map<UUID, Integer> getAllClaimedQuestCounts() {
        Map<UUID, Integer> out = new LinkedHashMap<>(progressByPlayer.size());
        for (Map.Entry<UUID, PlayerQuestProgress> entry : progressByPlayer.entrySet()) {
            int count = entry.getValue().claimedQuests.size();
            if (count > 0) {
                out.put(entry.getKey(), count);
            }
        }
        return out;
    }

    // =========================================================================
    // 任務觸發偵測監聽（多方塊、機器放置／互動、物品取得、研究與進出服）
    // =========================================================================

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
        recordMultiblockUsed(player, sfItem.getId());
    }

    /**
     * 補強多方塊與已放置 Slimefun 機器互動偵測：
     * 1) 即使發射器為空或 Slimefun 取消事件而未觸發 MultiBlockInteractEvent，右鍵增強型工作台／堆肥機也能正常計入。
     * 2) 右鍵世界中已放置的 Slimefun 機器（如太陽能發電機、電動磨粉機、Networks 控制器）也會記錄持有過該機器。
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (!featureEnabled || event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Block clicked = event.getClickedBlock();
        Player player = event.getPlayer();
        if (clicked == null || player == null) {
            return;
        }
        // 防止無權限訪客右鍵他人領地內的機器蹭過任務
        if (plugin.getClaimManager() != null && plugin.getClaimManager().settings().isEnabled()) {
            var claim = plugin.getClaimManager().getClaimAt(clicked.getLocation());
            if (claim != null && !plugin.getClaimManager().flagResolver().isAllowed(
                    player, claim, com.kubryan.sfutilitybridge.land.LandFlag.SF_MACHINE_USE)) {
                return;
            }
        }

        // 檢查增強型工作台（工作台在發射器上方，點其中任一格皆可辨識）
        Material type = clicked.getType();
        if (type == Material.CRAFTING_TABLE && clicked.getRelative(BlockFace.DOWN).getType() == Material.DISPENSER) {
            recordMultiblockUsed(player, "ENHANCED_CRAFTING_TABLE");
        } else if (type == Material.DISPENSER && clicked.getRelative(BlockFace.UP).getType() == Material.CRAFTING_TABLE) {
            recordMultiblockUsed(player, "ENHANCED_CRAFTING_TABLE");
        } else if ((type == Material.CAULDRON || type == Material.WATER_CAULDRON)
                && (Tag.SLABS.isTagged(clicked.getRelative(BlockFace.UP).getType())
                || Tag.TRAPDOORS.isTagged(clicked.getRelative(BlockFace.UP).getType()))) {
            recordMultiblockUsed(player, "COMPOSTER");
        }

        // 檢查是否右鍵已放置於世界的 Slimefun 機器方塊
        try {
            SlimefunItem placedSf = BlockStorage.check(clicked);
            if (placedSf != null) {
                recordSfItemObtained(player, placedSf.getId());
            }
        } catch (Throwable ignored) {
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        if (!featureEnabled) {
            return;
        }
        recordSfItemFromStack(event.getPlayer(), event.getItemInHand());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        if (!featureEnabled || !(event.getEntity() instanceof Player player)) {
            return;
        }
        recordSfItemFromStack(player, event.getItem().getItemStack());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCraft(CraftItemEvent event) {
        if (!featureEnabled || !(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        recordSfItemFromStack(player, event.getCurrentItem());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!featureEnabled || !(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        if (event.getView().getTopInventory().getHolder() instanceof BaseMenu) {
            return;
        }
        recordSfItemFromStack(player, event.getCurrentItem());
        recordSfItemFromStack(player, event.getCursor());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onResearchUnlock(ResearchUnlockEvent event) {
        if (!featureEnabled || event.getPlayer() == null) {
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (event.getPlayer().isOnline()) {
                notifyNewlyReadyQuests(event.getPlayer());
            }
        });
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(PlayerJoinEvent event) {
        if (!featureEnabled) {
            return;
        }
        Player player = event.getPlayer();
        // 預先載入 Slimefun PlayerProfile，避免研究型任務檢查時尚未載入快取
        PlayerProfile.request(player);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                scanInventoryForSfItems(player);
                recordPlayerExploration(player, player.getLocation());
            }
        }, 20L);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        if (dirty) {
            savePlayerProgress();
        }
    }

    private void recordMultiblockUsed(Player player, String rawId) {
        if (player == null || rawId == null || rawId.isBlank()) {
            return;
        }
        String id = rawId.trim().toUpperCase(Locale.ROOT);
        PlayerQuestProgress progress = getOrCreateProgress(player.getUniqueId());
        if (progress.usedMultiblocks.add(id)) {
            dirty = true;
            savePlayerProgress();
            notifyNewlyReadyQuests(player);
        }
    }

    private void recordSfItemFromStack(Player player, ItemStack stack) {
        if (player == null || stack == null || stack.getType().isAir() || !stack.hasItemMeta()) {
            return;
        }
        SlimefunItem sf = SlimefunItem.getByItem(stack);
        if (sf != null) {
            recordSfItemObtained(player, sf.getId());
        }
    }

    private void recordSfItemObtained(Player player, String rawId) {
        if (player == null || rawId == null || rawId.isBlank()) {
            return;
        }
        String id = rawId.trim().toUpperCase(Locale.ROOT);
        PlayerQuestProgress progress = getOrCreateProgress(player.getUniqueId());
        if (progress.obtainedSfItems.add(id)) {
            dirty = true;
            notifyNewlyReadyQuests(player);
        }
    }

    private void scanInventoryForSfItems(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        PlayerQuestProgress progress = getOrCreateProgress(player.getUniqueId());
        for (ItemStack stack : player.getInventory().getContents()) {
            if (stack == null || stack.getType().isAir() || !stack.hasItemMeta()) {
                continue;
            }
            SlimefunItem sf = SlimefunItem.getByItem(stack);
            if (sf != null && progress.obtainedSfItems.add(sf.getId().toUpperCase(Locale.ROOT))) {
                dirty = true;
            }
        }
    }

    /**
     * 檢查玩家是否有新達成（尚未提示過且可領取）的任務，立即給予聊天提示與音效回饋。
     */
    private void notifyNewlyReadyQuests(Player player) {
        if (!featureEnabled || player == null || !player.isOnline()) {
            return;
        }
        PlayerQuestProgress progress = getOrCreateProgress(player.getUniqueId());
        for (QuestDefinition quest : questsById.values()) {
            if (progress.claimedQuests.contains(quest.id()) || progress.notifiedReadyQuests.contains(quest.id())) {
                continue;
            }
            if (getQuestStatus(player, quest) == QuestStatus.READY_TO_CLAIM) {
                progress.notifiedReadyQuests.add(quest.id());
                player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.75f, 1.35f);
                player.sendMessage(ChatColor.translateAlternateColorCodes(
                        '&',
                        "&8[&6SFBridge&8] &a&l✦ 任務條件達成：&f" + quest.name() + " &7（開啟主選單「開荒任務書」即可領取獎勵！）"
                ));
            }
        }
    }

    private void ensureQuestsFileExists() {
        if (!questsFile.exists()) {
            if (plugin.getResource("content/quests.yml") != null) {
                plugin.saveResource("content/quests.yml", false);
            }
            return;
        }
        try (InputStream in = plugin.getResource("content/quests.yml")) {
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

    public int getReadyToClaimCount(Player player) {
        if (player == null || !isFeatureEnabled()) {
            return 0;
        }
        int count = 0;
        for (QuestDefinition quest : questsById.values()) {
            if (getQuestStatus(player, quest) == QuestStatus.READY_TO_CLAIM) {
                count++;
            }
        }
        return count;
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
        progress.notifiedReadyQuests.remove(quest.id());
        dirty = true;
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
        notifyNewlyReadyQuests(player);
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
        dirty = true;

        Player online = Bukkit.getPlayer(uuid);
        if (online != null && online.isOnline()) {
            notifyNewlyReadyQuests(online);
        }
    }

    public void recordPlayerExploration(Player player, Location loc) {
        if (!featureEnabled || player == null || loc == null || loc.getWorld() == null) {
            return;
        }
        PlayerQuestProgress progress = getOrCreateProgress(player.getUniqueId());
        String biomeKey = loc.getBlock().getBiome().getKey().getKey().toLowerCase(Locale.ROOT);
        if (progress.visitedBiomes.add(biomeKey)) {
            dirty = true;
        }

        if (biomeKey.contains("desert") || biomeKey.contains("ocean") || biomeKey.contains("badlands")) {
            if (progress.stats.putIfAbsent("high_oil_biome", 1) == null) {
                dirty = true;
            }
        }

        if (loc.getBlockY() < 0) {
            ItemStack mainHand = player.getInventory().getItemInMainHand();
            Material mat = mainHand.getType();
            if (mat == Material.IRON_PICKAXE || mat == Material.DIAMOND_PICKAXE || mat == Material.NETHERITE_PICKAXE) {
                if (progress.stats.putIfAbsent("deep_cave_miner", 1) == null) {
                    dirty = true;
                }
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
                case "waypoint_created" -> {
                    int recorded = progress.stats.getOrDefault(key, 0);
                    WaypointManager wm = plugin.getWaypointManager();
                    int existing = (wm != null) ? wm.getWaypoints(player.getUniqueId()).size() : 0;
                    yield Math.max(recorded, existing);
                }
                default -> progress.stats.getOrDefault(key, 0);
            };
            if (current >= target) {
                return true;
            }
        }

        // 3. 檢查歷史持有／放置紀錄或目前背包內的 Slimefun 物品
        if (!quest.sfItems().isEmpty()) {
            Set<String> targetIds = new HashSet<>();
            for (String raw : quest.sfItems()) {
                String normalized = raw.trim().toUpperCase(Locale.ROOT);
                if (progress.obtainedSfItems.contains(normalized)) {
                    return true;
                }
                targetIds.add(normalized);
            }
            for (ItemStack stack : player.getInventory().getContents()) {
                if (stack == null || stack.getType().isAir()) {
                    continue;
                }
                SlimefunItem sf = SlimefunItem.getByItem(stack);
                if (sf != null && targetIds.contains(sf.getId().toUpperCase(Locale.ROOT))) {
                    progress.obtainedSfItems.add(sf.getId().toUpperCase(Locale.ROOT));
                    dirty = true;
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
        if (repository != null && repository.isReady()) {
            Map<UUID, String> dbPayloads = repository.loadAllPayloadsSync();
            for (Map.Entry<UUID, String> entry : dbPayloads.entrySet()) {
                PlayerQuestProgress parsed = deserializeProgress(entry.getValue());
                if (parsed != null) {
                    progressByPlayer.put(entry.getKey(), parsed);
                }
            }
            if (progressByPlayer.isEmpty() && progressFile.exists()) {
                loadPlayerProgressFromYaml();
                if (!progressByPlayer.isEmpty()) {
                    repository.saveAllPayloadsSync(serializeAllProgress());
                }
                AbstractRepository.archiveMigratedFile(progressFile, plugin.getLogger());
            }
            dirty = false;
            return;
        }
        loadPlayerProgressFromYaml();
    }

    private void loadPlayerProgressFromYaml() {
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
                progressByPlayer.put(uuid, readProgressSection(sec));
            } catch (IllegalArgumentException ignored) {
            }
        }
        dirty = false;
    }

    private static PlayerQuestProgress readProgressSection(ConfigurationSection sec) {
        PlayerQuestProgress p = new PlayerQuestProgress();
        p.claimedQuests.addAll(sec.getStringList("claimed"));
        for (String biome : sec.getStringList("biomes")) {
            if (biome != null && !biome.isBlank()) {
                p.visitedBiomes.add(biome.trim().toLowerCase(Locale.ROOT));
            }
        }
        for (String mb : sec.getStringList("multiblocks")) {
            if (mb != null && !mb.isBlank()) {
                p.usedMultiblocks.add(mb.trim().toUpperCase(Locale.ROOT));
            }
        }
        for (String sf : sec.getStringList("sf-items")) {
            if (sf != null && !sf.isBlank()) {
                p.obtainedSfItems.add(sf.trim().toUpperCase(Locale.ROOT));
            }
        }
        ConfigurationSection statsSec = sec.getConfigurationSection("stats");
        if (statsSec != null) {
            for (String k : statsSec.getKeys(false)) {
                p.stats.put(k, statsSec.getInt(k, 0));
            }
        }
        return p;
    }

    private static PlayerQuestProgress deserializeProgress(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.loadFromString(raw);
        } catch (Exception ignored) {
            return null;
        }
        return readProgressSection(yaml);
    }

    private Map<UUID, String> serializeAllProgress() {
        Map<UUID, String> map = new LinkedHashMap<>();
        for (Map.Entry<UUID, PlayerQuestProgress> entry : progressByPlayer.entrySet()) {
            YamlConfiguration yaml = new YamlConfiguration();
            PlayerQuestProgress p = entry.getValue();
            yaml.set("claimed", new ArrayList<>(p.claimedQuests));
            yaml.set("biomes", new ArrayList<>(p.visitedBiomes));
            yaml.set("multiblocks", new ArrayList<>(p.usedMultiblocks));
            yaml.set("sf-items", new ArrayList<>(p.obtainedSfItems));
            for (Map.Entry<String, Integer> st : p.stats.entrySet()) {
                yaml.set("stats." + st.getKey(), st.getValue());
            }
            map.put(entry.getKey(), yaml.saveToString());
        }
        return map;
    }

    public void savePlayerProgress() {
        if (repository != null && repository.isReady()) {
            repository.saveAllPayloadsAsync(serializeAllProgress());
            dirty = false;
            return;
        }
        savePlayerProgressToYaml();
    }

    public void savePlayerProgressSync() {
        if (repository != null && repository.isReady()) {
            repository.saveAllPayloadsSync(serializeAllProgress());
            dirty = false;
            return;
        }
        savePlayerProgressToYaml();
    }

    private void savePlayerProgressToYaml() {
        YamlConfiguration cfg = new YamlConfiguration();
        for (Map.Entry<UUID, PlayerQuestProgress> entry : progressByPlayer.entrySet()) {
            String base = "players." + entry.getKey() + ".";
            PlayerQuestProgress p = entry.getValue();
            cfg.set(base + "claimed", new ArrayList<>(p.claimedQuests));
            cfg.set(base + "biomes", new ArrayList<>(p.visitedBiomes));
            cfg.set(base + "multiblocks", new ArrayList<>(p.usedMultiblocks));
            cfg.set(base + "sf-items", new ArrayList<>(p.obtainedSfItems));
            for (Map.Entry<String, Integer> st : p.stats.entrySet()) {
                cfg.set(base + "stats." + st.getKey(), st.getValue());
            }
        }
        try {
            if (!plugin.getDataFolder().exists()) {
                plugin.getDataFolder().mkdirs();
            }
            cfg.save(progressFile);
            dirty = false;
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
        final Set<String> obtainedSfItems = ConcurrentHashMap.newKeySet();
        final Set<String> notifiedReadyQuests = ConcurrentHashMap.newKeySet();
        final Map<String, Integer> stats = new ConcurrentHashMap<>();
    }
}
