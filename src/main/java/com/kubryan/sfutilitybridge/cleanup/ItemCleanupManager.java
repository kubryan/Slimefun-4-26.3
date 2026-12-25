package com.kubryan.sfutilitybridge.cleanup;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.decor.GlassDisplayManager;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.module.BridgeModule;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.implementation.items.backpacks.SlimefunBackpack;
import io.github.thebusybiscuit.slimefun4.utils.SlimefunUtils;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.entity.Trident;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.ItemMergeEvent;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * 內建地面清理系統（取代外部 ClearLag 的定時掃地功能）：
 * <ul>
 *     <li>僅清理掉落物、已插在方塊內的箭矢（排除三叉戟）與經驗球，絕不殺怪或動物。</li>
 *     <li>預設只保護靈魂綁定、Slimefun 背包、界伏盒、玩家死亡掉落物（無痕移轉至實體 PDC）與剛落地物品。</li>
 *     <li>倒數期間預設僅透過 ActionBar 顯示 {@code 10…3…2…1}，清理完成時於聊天欄發送 1 行結果。</li>
 *     <li>直接提供精準倒數 API 供 {@code SidebarInfoManager} 記分板側邊欄顯示。</li>
 * </ul>
 */
public final class ItemCleanupManager implements BridgeModule, Listener {

    public record CleanupResult(
            int removedItems,
            int removedArrows,
            int removedOrbs,
            int protectedItems,
            long completedAtMs
    ) {
        public int totalRemoved() {
            return removedItems + removedArrows + removedOrbs;
        }
    }

    private final SFUtilityBridge plugin;
    private final CleanupConfig config;
    private final NamespacedKey deathDropTmpKey;
    private final NamespacedKey deathDropUntilKey;

    private BukkitTask timerTask;
    private volatile boolean paused = false;
    private volatile long remainingSeconds;
    private volatile CleanupResult lastResult;

    public ItemCleanupManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.config = new CleanupConfig();
        this.config.load(plugin.getConfig().getConfigurationSection("cleanup"));
        this.deathDropTmpKey = new NamespacedKey(plugin, "sfu_death_drop_tmp");
        this.deathDropUntilKey = new NamespacedKey(plugin, "sfu_death_drop_until");
        this.remainingSeconds = config.getIntervalSeconds();
    }

    @Override
    public String id() {
        return "cleanup";
    }

    @Override
    public String displayName() {
        return "地面掉落物清理系統";
    }

    public CleanupConfig getConfig() {
        return config;
    }

    public boolean isEnabled() {
        return config.isEnabled();
    }

    public boolean isPaused() {
        return paused;
    }

    public void setPaused(boolean paused) {
        this.paused = paused;
    }

    public long getRemainingSeconds() {
        return Math.max(0L, remainingSeconds);
    }

    public int getIntervalSeconds() {
        return config.getIntervalSeconds();
    }

    @Nullable
    public CleanupResult getLastResult() {
        return lastResult;
    }

    public void start() {
        stopTask();
        if (!config.isEnabled()) {
            return;
        }
        this.remainingSeconds = config.getIntervalSeconds();
        this.timerTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickOneSecond, 20L, 20L);
    }

    @Override
    public void reload() {
        config.load(plugin.getConfig().getConfigurationSection("cleanup"));
        this.remainingSeconds = Math.min(Math.max(1L, this.remainingSeconds), config.getIntervalSeconds());
        if (config.isEnabled()) {
            if (timerTask == null) {
                start();
            }
        } else {
            stopTask();
        }
    }

    public void shutdown() {
        stopTask();
    }

    private void stopTask() {
        if (timerTask != null) {
            timerTask.cancel();
            timerTask = null;
        }
    }

    private void tickOneSecond() {
        if (!config.isEnabled() || paused) {
            return;
        }
        long next = this.remainingSeconds - 1L;
        if (next <= 0L) {
            executeCleanup();
            return;
        }
        this.remainingSeconds = next;

        // 選配聊天倒數（預設關閉，避免洗版）
        if (config.isChatWarningsEnabled() && config.getChatWarningSeconds().contains((int) next)) {
            String msg = "&7[掃地] &e地面掉落物將於 &c" + next + " &e秒後清理。";
            for (Player p : Bukkit.getOnlinePlayers()) {
                p.sendMessage(BaseMenu.colorizeItemText(msg));
            }
        }

        // 預設 ActionBar 倒數 10...3...2...1 + 輕音效
        int threshold = config.getActionBarWarningThresholdSeconds();
        boolean playSound = config.isSoundEnabled() && ItemCleanupPolicy.shouldPlayCountdownSound(next);
        if (threshold > 0 && next <= threshold) {
            String color = (next <= 3L) ? "&c&l" : "&e&l";
            String bar = "&7[掃地] &f將於 " + color + next + " &f秒後清理掉落物";
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (ItemCleanupPolicy.shouldSendActionBar(next, threshold, isSuppressedByOtherHud(p))) {
                    p.sendActionBar(BaseMenu.colorizeItemText(bar));
                }
                if (playSound) {
                    float pitch = (next <= 3L) ? 1.25f : 0.95f;
                    p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 0.45f, pitch);
                }
            }
        }
    }

    public CleanupResult executeCleanup() {
        if (!Bukkit.isPrimaryThread()) {
            Bukkit.getScheduler().runTask(plugin, this::executeCleanup);
            return lastResult != null ? lastResult : new CleanupResult(0, 0, 0, 0, System.currentTimeMillis());
        }

        long nowMs = System.currentTimeMillis();
        int minItemAgeTicks = config.getMinItemAgeSeconds() * 20;
        int minArrowAgeTicks = config.getMinArrowAgeSeconds() * 20;
        int minOrbAgeTicks = config.getMinExpOrbAgeSeconds() * 20;
        boolean slimefunEnabled = Bukkit.getPluginManager().isPluginEnabled("Slimefun");

        int removedItems = 0;
        int removedArrows = 0;
        int removedOrbs = 0;
        int protectedItems = 0;

        for (World world : Bukkit.getWorlds()) {
            if (config.isWorldExcluded(world.getName())) {
                continue;
            }
            if (config.isClearItems()) {
                for (Item itemEntity : world.getEntitiesByClass(Item.class)) {
                    if (!itemEntity.isValid()
                            || itemEntity.getScoreboardTags().contains(GlassDisplayManager.BEDROCK_DISPLAY_TAG)) {
                        continue;
                    }
                    if (shouldProtectEntity(itemEntity, minItemAgeTicks, nowMs, slimefunEnabled)) {
                        protectedItems++;
                        continue;
                    }
                    itemEntity.remove();
                    removedItems++;
                }
            }
            if (config.isClearStuckArrows()) {
                for (AbstractArrow arrow : world.getEntitiesByClass(AbstractArrow.class)) {
                    if (!arrow.isValid()) {
                        continue;
                    }
                    boolean isTrident = arrow instanceof Trident;
                    if (ItemCleanupPolicy.shouldRemoveArrow(
                            arrow.isInBlock(), isTrident, arrow.getTicksLived(), minArrowAgeTicks)) {
                        arrow.remove();
                        removedArrows++;
                    }
                }
            }
            if (config.isClearExpOrbs()) {
                for (ExperienceOrb orb : world.getEntitiesByClass(ExperienceOrb.class)) {
                    if (!orb.isValid()) {
                        continue;
                    }
                    if (ItemCleanupPolicy.shouldRemoveExpOrb(orb.getTicksLived(), minOrbAgeTicks)) {
                        orb.remove();
                        removedOrbs++;
                    }
                }
            }
        }

        CleanupResult result = new CleanupResult(removedItems, removedArrows, removedOrbs, protectedItems, nowMs);
        this.lastResult = result;
        this.remainingSeconds = config.getIntervalSeconds();

        announceCleanupResult(result);
        return result;
    }

    private boolean shouldProtectEntity(
            Item itemEntity,
            int minItemAgeTicks,
            long nowMs,
            boolean slimefunEnabled
    ) {
        ItemStack stack = itemEntity.getItemStack();
        if (stack == null || stack.getType().isAir()) {
            return false;
        }
        Long protectedUntil = itemEntity.getPersistentDataContainer().get(deathDropUntilKey, PersistentDataType.LONG);
        long deathUntilMs = (protectedUntil != null) ? protectedUntil : 0L;

        String matName = stack.getType().name();
        boolean shulkerBox = ItemCleanupPolicy.isShulkerBoxMaterialName(matName);
        boolean bundle = ItemCleanupPolicy.isBundleMaterialName(matName);
        boolean hasCustomName = stack.hasItemMeta() && stack.getItemMeta().hasDisplayName();
        boolean hasEnchants = !stack.getEnchantments().isEmpty();

        boolean soulbound = false;
        boolean sfBackpack = false;
        if (slimefunEnabled && (config.isProtectSoulbound() || config.isProtectSlimefunBackpacks())) {
            try {
                if (config.isProtectSoulbound()) {
                    soulbound = SlimefunUtils.isSoulbound(stack);
                }
                if (config.isProtectSlimefunBackpacks()) {
                    SlimefunItem sfItem = SlimefunItem.getByItem(stack);
                    sfBackpack = sfItem instanceof SlimefunBackpack;
                }
            } catch (Throwable ignored) {
                // Slimefun API 查詢例外時採保守保護，避免誤刪
                return true;
            }
        }

        String affixRarityId = null;

        return ItemCleanupPolicy.shouldProtectItem(
                itemEntity.getTicksLived(),
                minItemAgeTicks,
                deathUntilMs,
                nowMs,
                soulbound,
                config.isProtectSoulbound(),
                sfBackpack,
                config.isProtectSlimefunBackpacks(),
                shulkerBox,
                config.isProtectShulkerBoxes(),
                bundle,
                config.isProtectBundles(),
                hasCustomName,
                config.isProtectNamedItems(),
                hasEnchants,
                config.isProtectEnchantedItems(),
                affixRarityId,
                config.getProtectAffixRarities()
        );
    }

    private void announceCleanupResult(CleanupResult result) {
        String chatLine = formatChatResultLine(result);
        String barLine = "&a✔ 清理完成！已清除 &e" + result.removedItems() + " &a件掉落物";

        for (Player p : Bukkit.getOnlinePlayers()) {
            if (config.isBroadcastCleanResultChat()) {
                p.sendMessage(BaseMenu.colorizeItemText(chatLine));
            }
            if (config.isActionBarCleanResult() && !isSuppressedByOtherHud(p)) {
                p.sendActionBar(BaseMenu.colorizeItemText(barLine));
            }
            if (config.isSoundEnabled()) {
                p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.45f, 1.35f);
            }
        }
    }

    public static String formatChatResultLine(CleanupResult result) {
        List<String> parts = new ArrayList<>();
        parts.add("&e" + result.removedItems() + " &a件掉落物");
        if (result.removedArrows() > 0) {
            parts.add("&e" + result.removedArrows() + " &a支箭矢");
        }
        if (result.removedOrbs() > 0) {
            parts.add("&e" + result.removedOrbs() + " &a顆經驗球");
        }
        String summary = "&7[掃地] &a清理完成！已清除 " + String.join("、", parts);
        if (result.protectedItems() > 0) {
            summary += " &8（&7已保護 &b" + result.protectedItems() + " &7件&8）";
        }
        return summary + "&a。";
    }

    private boolean isSuppressedByOtherHud(Player player) {
        return (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player))
                || (plugin.getHomeTeleportAnimationManager() != null && plugin.getHomeTeleportAnimationManager().isAnimating(player))
                || (plugin.getAutoRestartManager() != null && plugin.getAutoRestartManager().isScheduled()
                && plugin.getAutoRestartManager().getRemainingSeconds() <= 60L);
    }

    // =========================================================================
    // 玩家死亡掉落物無痕保護（ItemMeta 暫標 -> ItemSpawn 轉移至實體 PDC）
    // =========================================================================

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerDeath(PlayerDeathEvent event) {
        if (!config.isEnabled() || config.getDeathProtectSeconds() <= 0) {
            return;
        }
        for (ItemStack drop : event.getDrops()) {
            if (drop == null || drop.getType().isAir()) {
                continue;
            }
            ItemMeta meta = drop.getItemMeta();
            if (meta == null) {
                continue;
            }
            meta.getPersistentDataContainer().set(deathDropTmpKey, PersistentDataType.BYTE, (byte) 1);
            drop.setItemMeta(meta);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onItemSpawn(ItemSpawnEvent event) {
        Item itemEntity = event.getEntity();
        ItemStack stack = itemEntity.getItemStack();
        if (stack == null || stack.getType().isAir() || !stack.hasItemMeta()) {
            return;
        }
        ItemMeta meta = stack.getItemMeta();
        PersistentDataContainer metaPdc = meta.getPersistentDataContainer();
        if (!metaPdc.has(deathDropTmpKey, PersistentDataType.BYTE)) {
            return;
        }
        // 立刻清除 ItemMeta 暫存鍵以保持物品堆疊純淨，並把保護截止時間寫到實體 PDC
        metaPdc.remove(deathDropTmpKey);
        stack.setItemMeta(meta);
        itemEntity.setItemStack(stack);

        if (config.getDeathProtectSeconds() > 0) {
            long until = System.currentTimeMillis() + config.getDeathProtectSeconds() * 1000L;
            itemEntity.getPersistentDataContainer().set(deathDropUntilKey, PersistentDataType.LONG, until);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onItemMerge(ItemMergeEvent event) {
        PersistentDataContainer srcPdc = event.getEntity().getPersistentDataContainer();
        PersistentDataContainer dstPdc = event.getTarget().getPersistentDataContainer();
        Long srcUntil = srcPdc.get(deathDropUntilKey, PersistentDataType.LONG);
        Long dstUntil = dstPdc.get(deathDropUntilKey, PersistentDataType.LONG);
        if (srcUntil == null && dstUntil == null) {
            return;
        }
        long maxUntil = Math.max(srcUntil != null ? srcUntil : 0L, dstUntil != null ? dstUntil : 0L);
        if (maxUntil > 0L) {
            dstPdc.set(deathDropUntilKey, PersistentDataType.LONG, maxUntil);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onItemPickup(EntityPickupItemEvent event) {
        Item itemEntity = event.getItem();
        ItemStack stack = itemEntity.getItemStack();
        if (stack == null || stack.getType().isAir() || !stack.hasItemMeta()) {
            return;
        }
        ItemMeta meta = stack.getItemMeta();
        PersistentDataContainer metaPdc = meta.getPersistentDataContainer();
        if (metaPdc.has(deathDropTmpKey, PersistentDataType.BYTE)) {
            metaPdc.remove(deathDropTmpKey);
            stack.setItemMeta(meta);
            itemEntity.setItemStack(stack);
        }
    }

    public String formatSidebarCountdownLine() {
        if (!config.isEnabled()) {
            return null;
        }
        if (paused) {
            return "&7掃地：&e暫停中";
        }
        long remain = getRemainingSeconds();
        return "&7掃地：" + ItemCleanupPolicy.countdownColorCode(remain) + ItemCleanupPolicy.formatCountdown(remain);
    }
}
