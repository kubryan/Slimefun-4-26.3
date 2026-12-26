package com.kubryan.sfutilitybridge.tool;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.module.BridgeModule;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Container;
import org.bukkit.block.Sign;
import org.bukkit.block.data.Openable;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 工具右鍵改方塊保護系統：
 * <ul>
 *     <li>個人開關預設開啟（可在個人總控面板關閉）；開啟時手持斧／鏟／鋤（含 Slimefun 自訂工具）普通右鍵不會誤觸改變方塊，
 *     必須「蹲下 + 右鍵」才執行原版動作。</li>
 *     <li>保護範圍：斧頭去皮（原木／木材／菌柄／菌絲／竹塊）、斧頭刮銅氧化、斧頭去蠟、鏟子鏟土徑、鋤頭耕地。</li>
 *     <li>不擋箱子／門／活板門／告示牌等可互動方塊；蹲下右鍵直接放行給既有 {@code CopperOxidationManager} 與原版行為。</li>
 *     <li>優先級設為 {@code NORMAL}，早於 {@code DurabilityGuardManager}（{@code HIGH}），被攔截時不消耗耐久並以 ActionBar 節流提示。</li>
 * </ul>
 */
public final class ToolTransformGuardManager implements BridgeModule, Listener {

    public enum TransformAction {
        STRIP_WOOD("去皮"),
        DEWAX_COPPER("去蠟"),
        SCRAPE_COPPER("刮除氧化"),
        FLATTEN_PATH("鏟土徑"),
        TILL_FARMLAND("耕地");

        private final String label;

        TransformAction(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    private static final Set<String> SHOVEL_PATH_TARGETS = Set.of(
            "GRASS_BLOCK", "DIRT", "COARSE_DIRT", "PODZOL", "MYCELIUM", "ROOTED_DIRT"
    );

    private static final Set<String> HOE_TILL_TARGETS = Set.of(
            "GRASS_BLOCK", "DIRT", "DIRT_PATH", "COARSE_DIRT", "ROOTED_DIRT"
    );

    private static final long HINT_COOLDOWN_MS = 1800L;

    private final SFUtilityBridge plugin;
    private final NamespacedKey playerToggleKey;
    private final Map<UUID, Long> lastHintAtMs = new ConcurrentHashMap<>();
    private volatile boolean enabled = true;

    public ToolTransformGuardManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.playerToggleKey = new NamespacedKey(plugin, "sfu_tool_transform_guard");
        reload();
    }

    @Override
    public String id() {
        return "tool-transform-guard";
    }

    @Override
    public String displayName() {
        return "工具右鍵改方塊保護";
    }

    public boolean isFeatureEnabled() {
        return enabled;
    }

    @Override
    public void reload() {
        this.enabled = plugin.getConfig().getBoolean("tool-transform-guard.enabled", true);
    }

    public boolean isEnabledFor(@Nullable Player player) {
        if (!enabled || player == null) {
            return false;
        }
        Byte val = player.getPersistentDataContainer().get(playerToggleKey, PersistentDataType.BYTE);
        return val == null || val == (byte) 1;
    }

    public boolean toggle(@Nullable Player player) {
        if (player == null) {
            return false;
        }
        boolean next = !isEnabledFor(player);
        player.getPersistentDataContainer().set(playerToggleKey, PersistentDataType.BYTE, next ? (byte) 1 : (byte) 0);
        com.kubryan.sfutilitybridge.preferences.PlayerPreferencesManager.notifyIfReady(plugin, player);
        return next;
    }

    // ==================== 純邏輯判定（可離線單元測試） ====================

    /**
     * 根據手持工具材質、目標方塊材質、點擊面與上方是否為空氣，判定普通右鍵是否會觸發工具改方塊動作。
     * 同時涵蓋原版與 Slimefun 自訂斧／鏟／鋤（皆以原版工具材質為基底）。
     */
    public static @Nullable TransformAction detectTransformAction(
            @Nullable String toolMaterialName,
            @Nullable String targetBlockName,
            boolean targetIsInteractive,
            boolean clickedBottomFace,
            boolean blockAboveIsAir
    ) {
        if (toolMaterialName == null || targetBlockName == null || targetIsInteractive) {
            return null;
        }
        String tool = toolMaterialName.trim().toUpperCase(Locale.ROOT);
        String target = targetBlockName.trim().toUpperCase(Locale.ROOT);

        if (tool.endsWith("_AXE")) {
            if (isStrippableWoodName(target)) {
                return TransformAction.STRIP_WOOD;
            }
            if (target.startsWith("WAXED_")) {
                return TransformAction.DEWAX_COPPER;
            }
            if (target.startsWith("EXPOSED_") || target.startsWith("WEATHERED_") || target.startsWith("OXIDIZED_")) {
                return TransformAction.SCRAPE_COPPER;
            }
            return null;
        }

        if (tool.endsWith("_SHOVEL")) {
            if (!clickedBottomFace && blockAboveIsAir && SHOVEL_PATH_TARGETS.contains(target)) {
                return TransformAction.FLATTEN_PATH;
            }
            return null;
        }

        if (tool.endsWith("_HOE")) {
            if ("ROOTED_DIRT".equals(target)) {
                return TransformAction.TILL_FARMLAND;
            }
            if (!clickedBottomFace && blockAboveIsAir && HOE_TILL_TARGETS.contains(target)) {
                return TransformAction.TILL_FARMLAND;
            }
            return null;
        }

        return null;
    }

    public static boolean isStrippableWoodName(@Nullable String target) {
        if (target == null || target.isEmpty() || target.startsWith("STRIPPED_")) {
            return false;
        }
        return target.endsWith("_LOG")
                || target.endsWith("_WOOD")
                || target.endsWith("_STEM")
                || target.endsWith("_HYPHAE")
                || target.equals("BAMBOO_BLOCK");
    }

    // ==================== 事件監聽 ====================

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (!enabled || event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Player player = event.getPlayer();
        if (player.isSneaking()
                || player.getGameMode() == GameMode.ADVENTURE
                || player.getGameMode() == GameMode.SPECTATOR) {
            return;
        }
        if (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player)) {
            return;
        }
        if (!isEnabledFor(player)) {
            return;
        }

        ItemStack item = event.getItem();
        Block clicked = event.getClickedBlock();
        if (item == null || item.getType().isAir() || clicked == null) {
            return;
        }

        boolean interactive = isInteractiveBlock(clicked);
        boolean clickedBottom = event.getBlockFace() == BlockFace.DOWN;
        boolean aboveAir = clicked.getRelative(BlockFace.UP).getType().isAir();

        TransformAction action = detectTransformAction(
                item.getType().name(),
                clicked.getType().name(),
                interactive,
                clickedBottom,
                aboveAir
        );
        if (action == null) {
            return;
        }

        event.setCancelled(true);
        sendThrottledHint(player, action);
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        lastHintAtMs.remove(event.getPlayer().getUniqueId());
    }

    private static boolean isInteractiveBlock(Block block) {
        if (block.getBlockData() instanceof Openable) {
            return true;
        }
        var state = block.getState(false);
        if (state instanceof Container || state instanceof Sign) {
            return true;
        }
        // 豁免所有 Slimefun 方塊（含風車／水車／通量節點／灑水器等銅系機器），交由 Slimefun 與 CopperOxidationManager 處理
        try {
            if (org.bukkit.Bukkit.getPluginManager().isPluginEnabled("Slimefun")
                    && me.mrCookieSlime.Slimefun.api.BlockStorage.hasBlockInfo(block)) {
                return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private void sendThrottledHint(Player player, TransformAction action) {
        long now = System.currentTimeMillis();
        UUID uuid = player.getUniqueId();
        Long prev = lastHintAtMs.get(uuid);
        if (prev != null && (now - prev) < HINT_COOLDOWN_MS) {
            return;
        }
        lastHintAtMs.put(uuid, now);
        player.sendActionBar(BaseMenu.colorizeItemText(
                "&e[工具保護] &7保護中，&f蹲下 + 右鍵 &7才會&e" + action.label() + "&7（可於個人總控關閉）"
        ));
    }
}
