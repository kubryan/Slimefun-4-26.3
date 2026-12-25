package com.kubryan.sfutilitybridge.gourmet;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.bedrock.BedrockFormManager;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.module.BridgeModule;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.papermc.paper.chat.ChatRenderer;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 跨插件「美食料理圖鑑」核心管理器：
 * <ul>
 *     <li>延遲 25 ticks 掃描 Slimefun / ExoticGarden / Gastronomicon / 生態魚料理與 YAML 補錄清單。</li>
 *     <li>監聽 {@link PlayerItemConsumeEvent} 記錄首次品嚐與累積次數，並動態解鎖純外觀里程碑稱號。</li>
 *     <li>提供 Java GUI（{@link GourmetCodexMenu}）與 Bedrock 原生表單雙端入口。</li>
 * </ul>
 */
public final class GourmetCodexManager implements BridgeModule, Listener {

    private final SFUtilityBridge plugin;
    private final GourmetCodexRepository repository;
    private volatile GourmetCodexConfig config;
    /** entryKey -> GourmetEntry（保持穩定排序） */
    private volatile Map<String, GourmetEntry> catalog = Map.of();
    /** itemId (uppercase) -> GourmetEntry（供快速查找） */
    private volatile Map<String, GourmetEntry> byItemId = Map.of();
    private volatile List<GourmetSource> availableSources = List.of();

    public GourmetCodexManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.repository = new GourmetCodexRepository(plugin);
        this.config = GourmetCodexConfig.from(plugin.getConfig());
    }

    @Override
    public String id() {
        return "gourmet-codex";
    }

    @Override
    public String displayName() {
        return "跨插件美食料理圖鑑";
    }

    public GourmetCodexConfig config() {
        return config;
    }

    public GourmetCodexRepository getRepository() {
        return repository;
    }

    public boolean isEnabled() {
        return config.enabled();
    }

    public Map<String, GourmetEntry> getCatalog() {
        return catalog;
    }

    public List<GourmetSource> getAvailableSources() {
        return availableSources;
    }

    public int getTotalCount() {
        return catalog.size();
    }

    public int getUnlockedCount(UUID playerUuid) {
        return repository.countUnlockedInCatalog(playerUuid, catalog);
    }

    public List<GourmetEntry> getEntriesForSource(@Nullable GourmetSource filter) {
        List<GourmetEntry> list = new ArrayList<>();
        for (GourmetEntry e : catalog.values()) {
            if (filter == null || e.source() == filter) {
                list.add(e);
            }
        }
        return list;
    }

    public void initializeDatabase() {
        repository.initialize();
    }

    public void start() {
        if (!config.enabled()) {
            return;
        }
        // 延後 25 ticks 掃描，確保所有 Slimefun 擴充完成註冊
        Bukkit.getScheduler().runTaskLater(plugin, this::refreshCatalog, 25L);
    }

    @Override
    public void reload() {
        this.config = GourmetCodexConfig.from(plugin.getConfig());
        if (!config.enabled()) {
            this.catalog = Map.of();
            this.byItemId = Map.of();
            this.availableSources = List.of();
            return;
        }
        refreshCatalog();
    }

    public void shutdown() {
        repository.shutdown();
    }

    public void refreshCatalog() {
        if (!config.enabled()) {
            return;
        }
        Map<String, GourmetEntry> scanned = GourmetExternalBridge.scanCatalog(config);
        List<GourmetEntry> ordered = new ArrayList<>(scanned.values());
        ordered.sort(Comparator.comparingInt((GourmetEntry e) -> e.source().priority()).reversed()
                .thenComparing(GourmetEntry::displayName));

        Map<String, GourmetEntry> orderedMap = new LinkedHashMap<>();
        Map<String, GourmetEntry> itemIndex = new LinkedHashMap<>();
        java.util.EnumSet<GourmetSource> presentSources = java.util.EnumSet.noneOf(GourmetSource.class);
        for (GourmetEntry e : ordered) {
            orderedMap.put(e.entryKey(), e);
            itemIndex.putIfAbsent(e.itemId().toUpperCase(Locale.ROOT), e);
            presentSources.add(e.source());
        }
        List<GourmetSource> srcList = new ArrayList<>(presentSources);
        srcList.sort(Comparator.comparingInt(GourmetSource::priority).reversed());

        this.catalog = Collections.unmodifiableMap(orderedMap);
        this.byItemId = Collections.unmodifiableMap(itemIndex);
        this.availableSources = List.copyOf(srcList);

        plugin.getLogger().info("已載入 " + orderedMap.size() + " 道跨插件美食料理圖鑑條目（來源數："
                + srcList.size() + "）。");
    }

    public void openCodex(Player player) {
        if (!config.enabled()) {
            player.sendMessage(BaseMenu.colorizeItemText("&e美食料理圖鑑目前未啟用。"));
            return;
        }
        BedrockFormManager bfm = plugin.getBedrockFormManager();
        if (bfm != null && bfm.isAvailableFor(player) && bfm.openGourmetCodexForm(player)) {
            return;
        }
        new GourmetCodexMenu(plugin, player, this).open();
    }

    public @Nullable GourmetCodexConfig.MilestoneTitle getEquippedTitle(UUID playerUuid) {
        String id = repository.getEquippedTitleId(playerUuid);
        if (id == null || id.isBlank()) {
            return null;
        }
        return config.findTitleById(id);
    }

    public boolean equipTitle(Player player, @Nullable String titleId) {
        UUID uuid = player.getUniqueId();
        if (titleId == null || titleId.isBlank()) {
            repository.setEquippedTitleId(uuid, "");
            return true;
        }
        if (!repository.getUnlockedTitles(uuid).contains(titleId)) {
            return false;
        }
        repository.setEquippedTitleId(uuid, titleId);
        return true;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerItemConsume(PlayerItemConsumeEvent event) {
        if (!config.enabled() || catalog.isEmpty()) {
            return;
        }
        GourmetEntry entry = resolveEntry(event.getItem());
        if (entry == null) {
            return;
        }
        Player player = event.getPlayer();
        recordConsumption(player, entry);
    }

    /**
     * 聊天前綴（EventPriority.NORMAL，確保位於 AFK 的 HIGH 之後，最終呈現順序：[AFK] [美食稱號] 玩家名）。
     */
    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onAsyncChat(AsyncChatEvent event) {
        if (!config.enabled() || !config.showTitleInChat()) {
            return;
        }
        GourmetCodexConfig.MilestoneTitle title = getEquippedTitle(event.getPlayer().getUniqueId());
        if (title == null) {
            return;
        }
        Component badge = BaseMenu.colorizeItemText(title.formattedBadge() + " &r");
        ChatRenderer prev = event.renderer();
        event.renderer((source, sourceDisplayName, message, viewer) ->
                prev.render(source, badge.append(sourceDisplayName), message, viewer));
    }

    private @Nullable GourmetEntry resolveEntry(@Nullable ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return null;
        }
        // 1. 優先透過 Slimefun 公開 API 識別
        if (Bukkit.getPluginManager().isPluginEnabled("Slimefun")) {
            try {
                SlimefunItem sf = SlimefunItem.getByItem(item);
                if (sf != null) {
                    return byItemId.get(sf.getId().toUpperCase(Locale.ROOT));
                }
            } catch (Throwable ignored) {
            }
        }
        // 2. 嘗試 BreweryMenu 安全 PDC / 名稱比對（不碰 GPL 原始碼）
        String brewToken = GourmetExternalBridge.tryExtractBreweryId(item);
        if (brewToken != null) {
            GourmetEntry byBrewKey = catalog.get(GourmetEntry.buildKey(GourmetSource.BREWERY_MENU, brewToken));
            if (byBrewKey != null) {
                return byBrewKey;
            }
            return byItemId.get(brewToken);
        }
        return null;
    }

    private void recordConsumption(Player player, GourmetEntry entry) {
        UUID uuid = player.getUniqueId();
        GourmetCodexRepository.EatResult res = repository.recordEat(uuid, entry);
        if (!res.firstDiscovery()) {
            return;
        }
        int unlocked = getUnlockedCount(uuid);
        int total = getTotalCount();
        if (config.notifyOnNewDish()) {
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&6[美食圖鑑] &a收錄新料理：&f" + entry.displayName()
                            + " &7（" + entry.source().displayName() + "）"
                            + " &8| &e進度 " + unlocked + "/" + total
            ));
            if (config.soundEnabled()) {
                player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.6f, 1.25f);
            }
        }

        // 檢查並永久解鎖里程碑純外觀稱號
        Set<String> already = repository.getUnlockedTitles(uuid);
        List<GourmetCodexConfig.MilestoneTitle> newly = GourmetExternalBridge.computeNewlyUnlockedTitles(
                already, unlocked, total, config.milestones());
        for (GourmetCodexConfig.MilestoneTitle m : newly) {
            repository.addUnlockedTitle(uuid, m.id());
            player.sendMessage(BaseMenu.colorizeItemText(
                    "&6[美食圖鑑] &e恭喜達成 &f" + m.percent() + "% &e收集里程碑！解鎖稱號："
                            + m.formattedBadge() + " &7（純外觀，可於圖鑑切換配戴）"
            ));
            if (config.soundEnabled()) {
                player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.65f, 1.0f);
            }
            if (config.announceOn100Percent() && m.percent() >= 100) {
                Bukkit.broadcast(BaseMenu.colorizeItemText(
                        "&6&l[美食圖鑑] &e玩家 &f" + player.getName()
                                + " &e已品嚐全數 &f" + total + " &e道料理，榮獲稱號 " + m.formattedBadge() + "&e！"
                ));
            }
        }
    }
}
