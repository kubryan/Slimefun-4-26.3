package com.kubryan.sfutilitybridge.durability;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import io.github.thebusybiscuit.slimefun4.api.events.ExplosiveToolBreakBlocksEvent;
import io.github.thebusybiscuit.slimefun4.api.items.ItemHandler;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.core.attributes.DamageableItem;
import io.github.thebusybiscuit.slimefun4.core.attributes.Rechargeable;
import io.github.thebusybiscuit.slimefun4.core.handlers.ItemUseHandler;
import io.github.thebusybiscuit.slimefun4.implementation.items.tools.ExplosiveTool;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class DurabilityGuardManager implements Listener {

    private final SFUtilityBridge plugin;
    private final NamespacedKey guardToggleKey;

    private final Map<UUID, Long> warnCooldowns = new ConcurrentHashMap<>();
    private final Map<UUID, Long> blockNotifyCooldowns = new ConcurrentHashMap<>();

    private boolean featureEnabled;
    private boolean defaultEnabled;
    private int warnThresholdPercent;
    private long warnCooldownMillis;
    private long blockNotifyCooldownMillis;
    private boolean playSound;

    public DurabilityGuardManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.guardToggleKey = new NamespacedKey(plugin, "durability_guard_enabled");
        reload();
    }

    public void reload() {
        this.featureEnabled = plugin.getConfig().getBoolean("durability-guard.enabled", true);
        this.defaultEnabled = plugin.getConfig().getBoolean("durability-guard.default-enabled", true);
        this.warnThresholdPercent = Math.clamp(plugin.getConfig().getInt("durability-guard.warn-threshold-percent", 10), 1, 50);
        this.warnCooldownMillis = Math.max(0L, plugin.getConfig().getLong("durability-guard.warn-cooldown-ms", 2000L));
        this.blockNotifyCooldownMillis = Math.max(0L, plugin.getConfig().getLong("durability-guard.block-notify-cooldown-ms", 1200L));
        this.playSound = plugin.getConfig().getBoolean("durability-guard.play-sound", true);
        warnCooldowns.clear();
        blockNotifyCooldowns.clear();
    }

    public void shutdown() {
        warnCooldowns.clear();
        blockNotifyCooldowns.clear();
    }

    public boolean isFeatureEnabled() {
        return featureEnabled;
    }

    public int getWarnThresholdPercent() {
        return warnThresholdPercent;
    }

    public boolean isGuardEnabledFor(Player player) {
        if (!featureEnabled || player == null) {
            return false;
        }
        PersistentDataContainer pdc = player.getPersistentDataContainer();
        Byte stored = pdc.get(guardToggleKey, PersistentDataType.BYTE);
        if (stored == null) {
            return defaultEnabled;
        }
        return stored == 1;
    }

    public boolean toggleGuard(Player player) {
        boolean nextState = !isGuardEnabledFor(player);
        player.getPersistentDataContainer().set(
                guardToggleKey,
                PersistentDataType.BYTE,
                (byte) (nextState ? 1 : 0)
        );
        com.kubryan.sfutilitybridge.preferences.PlayerPreferencesManager.notifyIfReady(plugin, player);
        return nextState;
    }

    /**
     * 必須使用 {@link EventPriority#LOWEST} 搶在 Slimefun4、FluffyMachines、ExtraTools、SlimeTinker 等
     * 工具監聽器之前攔截，並套用多格爆發工具安全門檻（例如 3×3×3 爆炸鎬為 27 點），防止單次揮鎬把工具打爆。
     */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        if (shouldSkipProtection(player)) {
            return;
        }

        DurabilityInfo info = inspectItem(player.getInventory().getItemInMainHand());
        if (info != null && info.remaining() <= info.safeBlockThreshold()) {
            event.setCancelled(true);
            notifyBlocked(player, info, info.safeBlockThreshold());
        }
    }

    /**
     * Slimefun4 爆炸鎬／爆炸鏟專屬防爆二次防線：
     * 即使遇上超過 27 格的大半徑爆炸工具，只要剩餘耐久不足以承受本次實際炸開的格數，立即取消爆炸防爆裝。
     */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onExplosiveToolBreakBlocks(ExplosiveToolBreakBlocksEvent event) {
        Player player = event.getPlayer();
        if (shouldSkipProtection(player)) {
            return;
        }

        ItemStack tool = event.getItemInHand();
        if (tool == null || tool.getType().isAir()) {
            tool = player.getInventory().getItemInMainHand();
        }
        DurabilityInfo info = inspectItem(tool);
        if (info == null) {
            return;
        }

        int extraCount = event.getAdditionalBlocks() != null ? event.getAdditionalBlocks().size() : 0;
        if (DurabilityGuardPolicy.shouldBlockExplosion(info.remaining(), extraCount)) {
            event.setCancelled(true);
            notifyBlocked(player, info, 1 + extraCount);
        }
    }

    /**
     * 補齊 Slimefun {@link DamageableItem}（如爆炸鎬、伐木斧）因直接修改 Meta 不觸發 {@link PlayerItemDamageEvent}
     * 而遺漏低耐久警告的問題：方塊破壞後下一 tick 主動檢視剩餘耐久並推送低耐久警示。
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreakPostCheckSlimefunTool(BlockBreakEvent event) {
        Player player = event.getPlayer();
        if (shouldSkipProtection(player)) {
            return;
        }
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (hand.getType().isAir()) {
            return;
        }
        SlimefunItem sf = SlimefunItem.getByItem(hand);
        if (!(sf instanceof DamageableItem)) {
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline() || shouldSkipProtection(player)) {
                return;
            }
            DurabilityInfo after = inspectItem(player.getInventory().getItemInMainHand());
            if (after != null && DurabilityGuardPolicy.shouldWarnLowDurability(
                    after.remaining(), after.maxDurability(), warnThresholdPercent, after.safeBlockThreshold())) {
                notifyLowDurability(player, after, after.remaining());
            }
        });
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onEntityDamage(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player player) || shouldSkipProtection(player)) {
            return;
        }

        DurabilityInfo info = inspectItem(player.getInventory().getItemInMainHand());
        if (info != null && info.remaining() <= 1) {
            event.setCancelled(true);
            notifyBlocked(player, info, 1);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onShootBow(EntityShootBowEvent event) {
        if (!(event.getEntity() instanceof Player player) || shouldSkipProtection(player)) {
            return;
        }

        DurabilityInfo info = inspectItem(event.getBow());
        if (info != null && info.remaining() <= 1) {
            event.setCancelled(true);
            player.updateInventory();
            notifyBlocked(player, info, 1);
        }
    }

    /**
     * 補齊釣魚竿防爆保護（支援原版附魔釣竿與本服生態釣竿）。
     */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onPlayerFish(PlayerFishEvent event) {
        Player player = event.getPlayer();
        if (shouldSkipProtection(player)) {
            return;
        }
        ItemStack rod = player.getInventory().getItemInMainHand();
        if (rod.getType() != Material.FISHING_ROD) {
            rod = player.getInventory().getItemInOffHand();
        }
        if (rod.getType() != Material.FISHING_ROD) {
            return;
        }
        DurabilityInfo info = inspectItem(rod);
        if (info != null && info.remaining() <= 1) {
            event.setCancelled(true);
            notifyBlocked(player, info, 1);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onRightClickInteract(PlayerInteractEvent event) {
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_BLOCK && action != Action.RIGHT_CLICK_AIR) {
            return;
        }
        EquipmentSlot hand = event.getHand();
        if (hand != EquipmentSlot.HAND && hand != EquipmentSlot.OFF_HAND) {
            return;
        }

        Player player = event.getPlayer();
        if (shouldSkipProtection(player)) {
            return;
        }

        ItemStack item = event.getItem();
        DurabilityInfo info = inspectItem(item);
        if (info == null || info.remaining() > 1) {
            return;
        }

        // 三叉戟蓄力投擲防爆
        if (item.getType() == Material.TRIDENT) {
            event.setCancelled(true);
            notifyBlocked(player, info, 1);
            return;
        }

        Block clicked = event.getClickedBlock();
        if (action == Action.RIGHT_CLICK_BLOCK && clicked != null) {
            Material blockType = clicked.getType();
            // 未潛行點擊一般可互動方塊（箱子、門、工作台、機器等）時直接放行；
            // 但蜂箱與營火在未潛行時右鍵仍會消耗剪刀／鏟子耐久，需納入保護檢查
            boolean isToolTargetInteractable = blockType == Material.BEEHIVE
                    || blockType == Material.BEE_NEST
                    || blockType == Material.CAMPFIRE
                    || blockType == Material.SOUL_CAMPFIRE;
            if (blockType.isInteractable() && !isToolTargetInteractable && !player.isSneaking()) {
                return;
            }
            if (wouldConsumeDurabilityOnRightClick(item.getType(), clicked)) {
                event.setCancelled(true);
                notifyBlocked(player, info, 1);
                return;
            }
        }

        // 僅對實際註冊了 ItemUseHandler 的 Slimefun 右鍵消耗型 DamageableItem 工具攔截（如淘金盤、抓鉤、法杖等），
        // 避免拿著 1 耐久爆炸鎬右鍵吃副手食物時遭誤攔
        if (info.isSlimefunRightClickDamageable()) {
            event.setCancelled(true);
            notifyBlocked(player, info, 1);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onRightClickEntity(PlayerInteractEntityEvent event) {
        Player player = event.getPlayer();
        if (shouldSkipProtection(player)) {
            return;
        }

        ItemStack item = (event.getHand() == EquipmentSlot.OFF_HAND)
                ? player.getInventory().getItemInOffHand()
                : player.getInventory().getItemInMainHand();
        Material toolType = item.getType();
        if (toolType != Material.SHEARS && toolType != Material.BRUSH) {
            return;
        }

        DurabilityInfo info = inspectItem(item);
        if (info == null || info.remaining() > 1) {
            return;
        }

        Entity target = event.getRightClicked();
        boolean wouldConsume = (toolType == Material.SHEARS && isShearableEntity(target))
                || (toolType == Material.BRUSH && target.getType().name().equals("ARMADILLO"));
        if (wouldConsume) {
            event.setCancelled(true);
            notifyBlocked(player, info, 1);
        }
    }

    /**
     * 僅負責低耐久警告（含工具、護甲與鞘翅），絕不取消扣耐事件，避免無限耐久漏洞。
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onItemDamage(PlayerItemDamageEvent event) {
        Player player = event.getPlayer();
        if (shouldSkipProtection(player) || event.getDamage() <= 0) {
            return;
        }

        DurabilityInfo info = inspectItem(event.getItem());
        if (info == null) {
            return;
        }

        int remainingAfter = Math.max(0, info.remaining() - event.getDamage());
        if (DurabilityGuardPolicy.shouldWarnLowDurability(
                remainingAfter, info.maxDurability(), warnThresholdPercent, info.safeBlockThreshold())) {
            notifyLowDurability(player, info, remainingAfter);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        warnCooldowns.remove(uuid);
        blockNotifyCooldowns.remove(uuid);
    }

    private boolean shouldSkipProtection(Player player) {
        return player == null
                || player.getGameMode() == GameMode.CREATIVE
                || !isGuardEnabledFor(player);
    }

    @Nullable
    private DurabilityInfo inspectItem(@Nullable ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return null;
        }

        ItemMeta meta = item.getItemMeta();
        if (!(meta instanceof Damageable damageable) || meta.isUnbreakable()) {
            return null;
        }

        int maxDurability = damageable.hasMaxDamage()
                ? damageable.getMaxDamage()
                : item.getType().getMaxDurability();
        if (maxDurability <= 0) {
            return null;
        }

        // Slimefun 電動／可充電工具透過能量條運作，不走原版爆裝邏輯
        SlimefunItem sfItem = SlimefunItem.getByItem(item);
        if (sfItem instanceof Rechargeable) {
            return null;
        }

        boolean isSfDamageable = sfItem instanceof DamageableItem;
        boolean isExplosiveSubclass = sfItem instanceof ExplosiveTool;
        boolean isSfRightClickDamageable = isSfDamageable && hasSlimefunRightClickHandler(sfItem);
        int safeThreshold = DurabilityGuardPolicy.computeSafeBlockThreshold(
                sfItem != null ? sfItem.getId() : null,
                sfItem != null ? sfItem.getClass().getName() : null,
                isSfDamageable,
                isExplosiveSubclass
        );

        int remaining = Math.max(0, maxDurability - damageable.getDamage());
        return new DurabilityInfo(item, meta, maxDurability, remaining, safeThreshold, isSfRightClickDamageable);
    }

    private boolean hasSlimefunRightClickHandler(@Nullable SlimefunItem sfItem) {
        if (sfItem == null) {
            return false;
        }
        for (ItemHandler handler : sfItem.getHandlers()) {
            if (handler instanceof ItemUseHandler) {
                return true;
            }
        }
        return false;
    }

    private boolean wouldConsumeDurabilityOnRightClick(Material tool, Block clicked) {
        String toolName = tool.name();
        Material blockType = clicked.getType();

        if (toolName.endsWith("_AXE")) {
            if (Tag.LOGS.isTagged(blockType) || blockType == Material.BAMBOO_BLOCK) {
                return !blockType.name().startsWith("STRIPPED_");
            }
            String blockName = blockType.name();
            return blockName.contains("COPPER")
                    && blockType != Material.COPPER_ORE
                    && blockType != Material.DEEPSLATE_COPPER_ORE
                    && blockType != Material.RAW_COPPER_BLOCK
                    && (blockName.startsWith("WAXED_")
                    || blockName.startsWith("EXPOSED_")
                    || blockName.startsWith("WEATHERED_")
                    || blockName.startsWith("OXIDIZED_"));
        }

        if (toolName.endsWith("_SHOVEL")) {
            return blockType == Material.GRASS_BLOCK
                    || blockType == Material.DIRT
                    || blockType == Material.PODZOL
                    || blockType == Material.COARSE_DIRT
                    || blockType == Material.MYCELIUM
                    || blockType == Material.ROOTED_DIRT
                    || blockType == Material.CAMPFIRE
                    || blockType == Material.SOUL_CAMPFIRE;
        }

        if (toolName.endsWith("_HOE")) {
            return blockType == Material.GRASS_BLOCK
                    || blockType == Material.DIRT
                    || blockType == Material.DIRT_PATH
                    || blockType == Material.COARSE_DIRT
                    || blockType == Material.ROOTED_DIRT;
        }

        if (tool == Material.FLINT_AND_STEEL) {
            return true;
        }

        if (tool == Material.SHEARS) {
            return blockType == Material.PUMPKIN
                    || blockType == Material.BEEHIVE
                    || blockType == Material.BEE_NEST
                    || blockType == Material.KELP
                    || blockType == Material.WEEPING_VINES
                    || blockType == Material.TWISTING_VINES
                    || blockType == Material.CAVE_VINES;
        }

        if (tool == Material.BRUSH) {
            return blockType == Material.SUSPICIOUS_SAND
                    || blockType == Material.SUSPICIOUS_GRAVEL;
        }

        return false;
    }

    private boolean isShearableEntity(Entity entity) {
        String typeName = entity.getType().name();
        return typeName.equals("SHEEP")
                || typeName.equals("MOOSHROOM")
                || typeName.equals("SNOW_GOLEM")
                || typeName.equals("BOGGED");
    }

    private void notifyLowDurability(Player player, DurabilityInfo info, int remainingAfter) {
        long now = System.currentTimeMillis();
        UUID uuid = player.getUniqueId();
        boolean atOrBelowSafeLine = remainingAfter <= Math.max(1, info.safeBlockThreshold());
        // 剛降到安全防爆線（或最後 1 點耐久）時繞過冷卻立即提醒
        if (!atOrBelowSafeLine) {
            Long lastWarn = warnCooldowns.get(uuid);
            if (lastWarn != null && now - lastWarn < warnCooldownMillis) {
                return;
            }
        }
        warnCooldowns.put(uuid, now);

        int percent = Math.max(1, (int) Math.round((remainingAfter * 100.0) / info.maxDurability()));
        Component itemName = resolveItemName(info);

        Component actionBar;
        if (remainingAfter <= 1) {
            actionBar = Component.text("⚠ ", NamedTextColor.RED, TextDecoration.BOLD)
                    .append(itemName)
                    .append(Component.text(" 僅剩最後 1 點耐久！請立即修復", NamedTextColor.RED));
        } else if (atOrBelowSafeLine && info.safeBlockThreshold() > 1) {
            actionBar = Component.text("⚠ ", NamedTextColor.RED, TextDecoration.BOLD)
                    .append(itemName)
                    .append(Component.text(" 僅剩 " + remainingAfter + " 點耐久（已達安全防爆線 " + info.safeBlockThreshold() + " 點），請立即修復", NamedTextColor.RED));
        } else {
            actionBar = Component.text("⚠ 耐久偏低：", NamedTextColor.GOLD, TextDecoration.BOLD)
                    .append(itemName)
                    .append(Component.text(" (" + remainingAfter + "/" + info.maxDurability() + " · " + percent + "%)", NamedTextColor.YELLOW));
        }

        player.sendActionBar(actionBar);
        if (playSound) {
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, atOrBelowSafeLine ? 0.6f : 0.9f);
        }
    }

    private void notifyBlocked(Player player, DurabilityInfo info, int requiredSafeThreshold) {
        long now = System.currentTimeMillis();
        UUID uuid = player.getUniqueId();
        Long lastNotify = blockNotifyCooldowns.get(uuid);
        if (lastNotify != null && now - lastNotify < blockNotifyCooldownMillis) {
            return;
        }
        blockNotifyCooldowns.put(uuid, now);

        Component itemName = resolveItemName(info);
        Component tail = requiredSafeThreshold > 1
                ? Component.text(" 僅剩 " + info.remaining() + " 點耐久（低於多格工具安全防爆門檻 " + requiredSafeThreshold + " 點）！", NamedTextColor.YELLOW)
                : Component.text(" 僅剩最後 1 點耐久！", NamedTextColor.YELLOW);
        Component actionBar = Component.text("🛡 防爆保護已攔截：", NamedTextColor.RED, TextDecoration.BOLD)
                .append(itemName)
                .append(tail);

        player.sendActionBar(actionBar);
        if (playSound) {
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.75f, 1.2f);
        }
    }

    private Component resolveItemName(DurabilityInfo info) {
        Component displayName = info.meta().displayName();
        if (displayName != null) {
            return displayName;
        }
        return Component.translatable(info.item().getType().translationKey(), NamedTextColor.WHITE);
    }

    private record DurabilityInfo(
            ItemStack item,
            ItemMeta meta,
            int maxDurability,
            int remaining,
            int safeBlockThreshold,
            boolean isSlimefunRightClickDamageable
    ) {
    }
}