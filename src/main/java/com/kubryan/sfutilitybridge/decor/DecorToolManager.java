package com.kubryan.sfutilitybridge.decor;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.land.Claim;
import com.kubryan.sfutilitybridge.land.ClaimManager;
import com.kubryan.sfutilitybridge.land.LandFlag;
import com.kubryan.sfutilitybridge.module.BridgeModule;
import com.kubryan.sfutilitybridge.slimefun.SfuGuideCategoryRegistry;
import io.github.thebusybiscuit.slimefun4.api.items.ItemGroup;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun4.api.recipes.RecipeType;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.Sign;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 裝飾調整工具（SFU_DECOR_TOOL）批量工具模組：
 * <ul>
 *     <li>Slimefun 工具分類合成取得，僅認主手操作。</li>
 *     <li>右鍵空氣（含蹲下右鍵空氣，相容基岩版）切換模式（鎖定展示框／隱形展示框），模式存於物品 PDC 並即時更新 Lore。</li>
 *     <li>手持工具蹲下右鍵展示框（一般／發光皆支援）直接套用目前模式，沿用原版 {@code setFixed}／{@code setVisible} 與裝飾編輯器 GUI 完全同步。</li>
 *     <li>手持工具靠近空的隱形展示框時，於玩家視角定時播送微光粒子提示位置。</li>
 * </ul>
 */
public final class DecorToolManager implements Listener, BridgeModule {

    public static final String DECOR_TOOL_ID = "SFU_DECOR_TOOL";
    private static final long MODE_SWITCH_DEBOUNCE_MS = 180L;
    private static final long ENTITY_INTERACT_GUARD_MS = 200L;

    public enum ToolMode {
        LOCK("LOCK", "鎖定／塗蠟", "&c&l🔒 鎖定／塗蠟", "展示框鎖定、盔甲座鎖裝備、告示牌塗蠟防編輯"),
        INVISIBLE("INVISIBLE", "隱形切換", "&b&l👁 隱形切換", "切換展示框或盔甲座隱形（保留展示物品／裝備）"),
        ARMOR_STAND_ARMS("ARMOR_STAND_ARMS", "盔甲座雙手", "&e&l🦾 盔甲座雙手", "切換盔甲座是否顯示雙手（可持握物品）"),
        ARMOR_STAND_BASE("ARMOR_STAND_BASE", "盔甲座底板", "&6&l🧱 盔甲座底板", "切換盔甲座底部石板顯示與隱藏");

        private final String key;
        private final String plainLabel;
        private final String coloredLabel;
        private final String summary;

        ToolMode(String key, String plainLabel, String coloredLabel, String summary) {
            this.key = key;
            this.plainLabel = plainLabel;
            this.coloredLabel = coloredLabel;
            this.summary = summary;
        }

        public String key() {
            return key;
        }

        public String plainLabel() {
            return plainLabel;
        }

        public String coloredLabel() {
            return coloredLabel;
        }

        public String summary() {
            return summary;
        }

        public boolean supportsItemFrame() {
            return this == LOCK || this == INVISIBLE;
        }

        public boolean supportsArmorStand() {
            return true;
        }

        public boolean supportsSign() {
            return this == LOCK;
        }

        public ToolMode next() {
            ToolMode[] all = values();
            return all[(ordinal() + 1) % all.length];
        }

        public static ToolMode fromKey(String raw) {
            if (raw == null || raw.isBlank()) {
                return LOCK;
            }
            String upper = raw.trim().toUpperCase(Locale.ROOT);
            for (ToolMode mode : values()) {
                if (mode.key.equals(upper)) {
                    return mode;
                }
            }
            return LOCK;
        }
    }

    private final SFUtilityBridge plugin;
    private final NamespacedKey modePdcKey;
    private final Map<UUID, Long> lastModeSwitchMs = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastEntityInteractMs = new ConcurrentHashMap<>();

    private boolean enabled;
    private double hintRadius;
    private long hintIntervalTicks;
    private BukkitTask hintTask;

    public DecorToolManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.modePdcKey = new NamespacedKey(plugin, "decor_tool_mode");
        reload();
    }

    @Override
    public String id() {
        return "decor-tool";
    }

    @Override
    public String displayName() {
        return "裝飾調整工具";
    }

    @Override
    public void reload() {
        this.enabled = plugin.getConfig().getBoolean("decor-tool.enabled", true);
        this.hintRadius = clampHintRadius(plugin.getConfig().getDouble("decor-tool.hint-radius", 8.0D));
        this.hintIntervalTicks = clampHintIntervalTicks(plugin.getConfig().getLong("decor-tool.hint-interval-ticks", 20L));
        restartHintTask();
    }

    @Override
    public void disable() {
        shutdown();
    }

    public void shutdown() {
        stopHintTask();
        lastModeSwitchMs.clear();
        lastEntityInteractMs.clear();
    }

    public boolean isFeatureEnabled() {
        return enabled;
    }

    public void registerSlimefunItems() {
        ItemGroup group = SfuGuideCategoryRegistry.getSubGroup(plugin, SfuGuideCategoryRegistry.SfuSubCategory.TOOLS);

        SlimefunItemStack toolItem = new SlimefunItemStack(
                DECOR_TOOL_ID,
                Material.FEATHER,
                "&6&l裝飾調整工具",
                buildLoreLines(ToolMode.LOCK).toArray(new String[0])
        );
        ItemMeta meta = toolItem.getItemMeta();
        if (meta != null) {
            meta.getPersistentDataContainer().set(modePdcKey, PersistentDataType.STRING, ToolMode.LOCK.key());
            meta.setEnchantmentGlintOverride(true);
            meta.addItemFlags(ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_ATTRIBUTES);
            toolItem.setItemMeta(meta);
        }

        ItemStack[] recipe = {
                null, new ItemStack(Material.GLOW_ITEM_FRAME), null,
                new ItemStack(Material.IRON_INGOT), new ItemStack(Material.FEATHER), new ItemStack(Material.IRON_INGOT),
                null, new ItemStack(Material.AMETHYST_SHARD), null
        };

        new SlimefunItem(group, toolItem, RecipeType.ENHANCED_CRAFTING_TABLE, recipe).register(plugin);
    }

    public static boolean isDecorTool(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return false;
        }
        try {
            SlimefunItem sf = SlimefunItem.getByItem(item);
            return sf != null && DECOR_TOOL_ID.equalsIgnoreCase(sf.getId());
        } catch (Throwable ignored) {
            return false;
        }
    }

    public ToolMode readMode(ItemStack item) {
        if (item == null || !item.hasItemMeta()) {
            return ToolMode.LOCK;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return ToolMode.LOCK;
        }
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        return ToolMode.fromKey(pdc.get(modePdcKey, PersistentDataType.STRING));
    }

    public void writeModeAndRefreshLore(ItemStack item, ToolMode mode) {
        if (item == null || mode == null) {
            return;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return;
        }
        meta.getPersistentDataContainer().set(modePdcKey, PersistentDataType.STRING, mode.key());
        List<String> rawLines = buildLoreLines(mode);
        List<Component> lore = new ArrayList<>(rawLines.size());
        for (String line : rawLines) {
            lore.add(BaseMenu.colorizeItemText(line));
        }
        meta.lore(lore);
        meta.setEnchantmentGlintOverride(true);
        meta.addItemFlags(ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_ATTRIBUTES);
        item.setItemMeta(meta);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = false)
    public void onRightClickAirOrSign(PlayerInteractEvent event) {
        if (!enabled || event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Action action = event.getAction();
        Player player = event.getPlayer();
        ItemStack held = player.getInventory().getItemInMainHand();
        if (!isDecorTool(held)) {
            return;
        }

        // 1. 蹲下右鍵告示牌／懸掛告示牌：在 LOCK 模式下切換塗蠟鎖定
        if (action == Action.RIGHT_CLICK_BLOCK && player.isSneaking()) {
            Block clicked = event.getClickedBlock();
            if (clicked != null && clicked.getState() instanceof Sign sign) {
                lastEntityInteractMs.put(player.getUniqueId(), System.currentTimeMillis());
                if (!canEditBlock(player, clicked)) {
                    event.setCancelled(true);
                    return;
                }
                event.setCancelled(true);
                ToolMode mode = readMode(held);
                if (!mode.supportsSign()) {
                    player.playSound(clicked.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 0.8f);
                    player.sendActionBar(BaseMenu.colorizeItemText(
                            "&7告示牌僅支援「&c🔒 鎖定／塗蠟&7」模式，右鍵空氣可切換。"
                    ));
                    return;
                }
                boolean nextWaxed = !sign.isWaxed();
                sign.setWaxed(nextWaxed);
                sign.update(true, false);
                player.playSound(
                        clicked.getLocation(),
                        nextWaxed ? Sound.ITEM_HONEYCOMB_WAX_ON : Sound.ITEM_AXE_WAX_OFF,
                        0.8f,
                        1.15f
                );
                player.sendActionBar(BaseMenu.colorizeItemText(
                        nextWaxed
                                ? "&c🍯 告示牌已塗蠟鎖定 &7（防誤改文字）"
                                : "&a🔓 告示牌已解除塗蠟鎖定"
                ));
                return;
            }
            return;
        }

        if (action != Action.RIGHT_CLICK_AIR) {
            return;
        }
        if (!canUseTool(player)) {
            return;
        }

        long now = System.currentTimeMillis();
        Long lastEntity = lastEntityInteractMs.get(player.getUniqueId());
        if (lastEntity != null && (now - lastEntity) < ENTITY_INTERACT_GUARD_MS) {
            return;
        }
        Long lastSwitch = lastModeSwitchMs.get(player.getUniqueId());
        if (lastSwitch != null && (now - lastSwitch) < MODE_SWITCH_DEBOUNCE_MS) {
            return;
        }
        lastModeSwitchMs.put(player.getUniqueId(), now);

        event.setCancelled(true);

        ToolMode nextMode = readMode(held).next();
        writeModeAndRefreshLore(held, nextMode);

        float pitch = 0.95f + (nextMode.ordinal() * 0.14f);
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, pitch);
        player.sendActionBar(BaseMenu.colorizeItemText(
                "&6[裝飾調整工具] &7已切換模式：" + nextMode.coloredLabel()
        ));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSneakRightClickItemFrame(PlayerInteractEntityEvent event) {
        if (!enabled || event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        if (!(event.getRightClicked() instanceof ItemFrame frame)) {
            return;
        }
        Player player = event.getPlayer();
        ItemStack held = player.getInventory().getItemInMainHand();
        if (!isDecorTool(held)) {
            return;
        }
        if (!player.isSneaking()) {
            event.setCancelled(true);
            lastEntityInteractMs.put(player.getUniqueId(), System.currentTimeMillis());
            player.sendActionBar(BaseMenu.colorizeItemText(
                    "&e[裝飾調整工具] &7請「蹲下＋右鍵」套用模式（已防止工具誤放入展示框）"
            ));
            return;
        }

        lastEntityInteractMs.put(player.getUniqueId(), System.currentTimeMillis());

        DecorEditorManager decor = plugin.getDecorEditorManager();
        if (decor != null) {
            if (!decor.canEditEntity(player, frame)) {
                event.setCancelled(true);
                return;
            }
        } else if (!canUseTool(player)) {
            event.setCancelled(true);
            return;
        }

        event.setCancelled(true);

        ToolMode mode = readMode(held);
        if (!mode.supportsItemFrame()) {
            player.playSound(frame.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 0.8f);
            player.sendActionBar(BaseMenu.colorizeItemText(
                    "&7目前模式「" + mode.plainLabel() + "」僅適用於盔甲座，右鍵空氣可切換。"
            ));
            return;
        }

        if (mode == ToolMode.LOCK) {
            boolean nextFixed = !frame.isFixed();
            frame.setFixed(nextFixed);
            player.playSound(frame.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.6f, nextFixed ? 1.45f : 0.9f);
            player.sendActionBar(BaseMenu.colorizeItemText(
                    nextFixed
                            ? "&c🔒 展示框已鎖定 &7（防旋轉／取放／破壞）"
                            : "&a🔓 展示框已解鎖"
            ));
        } else {
            boolean nextVisible = !frame.isVisible();
            frame.setVisible(nextVisible);
            player.playSound(frame.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.7f, nextVisible ? 0.95f : 1.35f);
            player.sendActionBar(BaseMenu.colorizeItemText(
                    nextVisible
                            ? "&a👁 展示框已恢復顯示"
                            : "&b✨ 展示框已設為隱形"
            ));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSneakRightClickArmorStand(PlayerInteractAtEntityEvent event) {
        if (!enabled || event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        if (!(event.getRightClicked() instanceof ArmorStand stand)) {
            return;
        }
        // 排除座位／全息標記型與 NPC 盔甲座
        if (stand.isMarker() || stand.hasMetadata("NPC") || stand.isInvulnerable()) {
            return;
        }
        Player player = event.getPlayer();
        ItemStack held = player.getInventory().getItemInMainHand();
        if (!isDecorTool(held)) {
            return;
        }
        if (!player.isSneaking()) {
            event.setCancelled(true);
            lastEntityInteractMs.put(player.getUniqueId(), System.currentTimeMillis());
            player.sendActionBar(BaseMenu.colorizeItemText(
                    "&e[裝飾調整工具] &7請「蹲下＋右鍵」套用模式（已防止工具誤裝到盔甲座）"
            ));
            return;
        }

        lastEntityInteractMs.put(player.getUniqueId(), System.currentTimeMillis());

        DecorEditorManager decor = plugin.getDecorEditorManager();
        if (decor != null) {
            if (!decor.canEditEntity(player, stand)) {
                event.setCancelled(true);
                return;
            }
        } else if (!canUseTool(player)) {
            event.setCancelled(true);
            return;
        }

        event.setCancelled(true);

        ToolMode mode = readMode(held);
        switch (mode) {
            case LOCK -> {
                boolean nextLocked = !DecorEditorManager.isArmorStandLocked(stand);
                DecorEditorManager.setArmorStandLocked(stand, nextLocked);
                player.playSound(stand.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.6f, nextLocked ? 1.45f : 0.9f);
                player.sendActionBar(BaseMenu.colorizeItemText(
                        nextLocked
                                ? "&c🔒 盔甲座裝備已鎖定"
                                : "&a🔓 盔甲座裝備已解鎖"
                ));
            }
            case INVISIBLE -> {
                boolean nextVisible = !stand.isVisible();
                stand.setVisible(nextVisible);
                player.playSound(stand.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.7f, nextVisible ? 0.95f : 1.35f);
                player.sendActionBar(BaseMenu.colorizeItemText(
                        nextVisible
                                ? "&a👁 盔甲座已恢復顯示"
                                : "&b✨ 盔甲座已設為隱形"
                ));
            }
            case ARMOR_STAND_ARMS -> {
                boolean nextArms = !stand.hasArms();
                stand.setArms(nextArms);
                player.playSound(stand.getLocation(), Sound.ENTITY_ARMOR_STAND_PLACE, 0.7f, nextArms ? 1.25f : 0.9f);
                player.sendActionBar(BaseMenu.colorizeItemText(
                        nextArms
                                ? "&e🦾 盔甲座已開啟雙手"
                                : "&7🦾 盔甲座已隱藏雙手"
                ));
            }
            case ARMOR_STAND_BASE -> {
                boolean nextBase = !stand.hasBasePlate();
                stand.setBasePlate(nextBase);
                player.playSound(stand.getLocation(), Sound.BLOCK_STONE_PLACE, 0.7f, nextBase ? 1.15f : 0.85f);
                player.sendActionBar(BaseMenu.colorizeItemText(
                        nextBase
                                ? "&6🧱 盔甲座已顯示底板"
                                : "&7🧱 盔甲座已隱藏底板"
                ));
            }
        }
    }

    private boolean canEditBlock(Player player, Block block) {
        if (!canUseTool(player) || block == null) {
            return false;
        }
        ClaimManager cm = plugin.getClaimManager();
        if (cm != null && cm.settings().isEnabled()) {
            Claim claim = cm.getClaimAt(block.getLocation());
            if (claim != null && !cm.flagResolver().isAllowed(player, claim, LandFlag.BUILD)) {
                BaseMenu.sendConfigMessage(plugin, player, "messages.decor-no-land-permission",
                        "&c你在此領地沒有建築權限，無法編輯裝飾或告示牌。");
                return false;
            }
        }
        return true;
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        lastModeSwitchMs.remove(uuid);
        lastEntityInteractMs.remove(uuid);
    }

    private boolean canUseTool(Player player) {
        GameMode mode = player.getGameMode();
        if (mode == GameMode.ADVENTURE || mode == GameMode.SPECTATOR) {
            return false;
        }
        return plugin.getSoulProjectionManager() == null || !plugin.getSoulProjectionManager().isProjecting(player);
    }

    private void restartHintTask() {
        stopHintTask();
        if (!enabled) {
            return;
        }
        this.hintTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickEmptyInvisibleFrameHints, hintIntervalTicks, hintIntervalTicks);
    }

    private void stopHintTask() {
        if (this.hintTask != null) {
            this.hintTask.cancel();
            this.hintTask = null;
        }
    }

    private void tickEmptyInvisibleFrameHints() {
        if (!enabled) {
            return;
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!player.isOnline() || !canUseTool(player)) {
                continue;
            }
            ItemStack mainHand = player.getInventory().getItemInMainHand();
            if (!isDecorTool(mainHand)) {
                continue;
            }
            List<Entity> nearby = player.getNearbyEntities(hintRadius, hintRadius, hintRadius);
            for (Entity entity : nearby) {
                if (!(entity instanceof ItemFrame frame) || !frame.isValid()) {
                    continue;
                }
                ItemStack content = frame.getItem();
                boolean empty = (content == null || content.getType().isAir());
                if (shouldShowEmptyInvisibleHint(frame.isVisible(), empty)) {
                    player.spawnParticle(
                            Particle.END_ROD,
                            frame.getLocation(),
                            2,
                            0.08D,
                            0.08D,
                            0.08D,
                            0.0D
                    );
                }
            }
        }
    }

    // =========================================================================
    // 純邏輯靜態方法（供離線單元測試驗證）
    // =========================================================================

    public static List<String> buildLoreLines(ToolMode mode) {
        ToolMode effective = (mode != null) ? mode : ToolMode.LOCK;
        return List.of(
                "&7批量調整展示框、盔甲座與告示牌的專屬工具",
                "&7目前模式：" + effective.coloredLabel(),
                "&8" + effective.summary(),
                "",
                "&e▸ 右鍵空氣（或蹲下右鍵空氣）：&f循環切換 4 種模式",
                "&e▸ 蹲下右鍵展示框／盔甲座／告示牌：&f直接套用",
                "&8※ 僅主手有效；與裝飾編輯 GUI 狀態完全同步",
                "&8※ 手持靠近空的隱形展示框將顯示粒子提示"
        );
    }

    public static boolean shouldShowEmptyInvisibleHint(boolean frameVisible, boolean itemEmpty) {
        return !frameVisible && itemEmpty;
    }

    public static double clampHintRadius(double raw) {
        if (Double.isNaN(raw) || Double.isInfinite(raw)) {
            return 8.0D;
        }
        return Math.max(2.0D, Math.min(24.0D, raw));
    }

    public static long clampHintIntervalTicks(long raw) {
        return Math.max(10L, Math.min(200L, raw));
    }
}
