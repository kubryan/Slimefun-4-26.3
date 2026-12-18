package com.kubryan.sfutilitybridge.tool;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.debugstick.DebugStickManager;
import com.kubryan.sfutilitybridge.multiblock.MultiblockWrenchItem;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockDamageEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

/**
 * 自動切換效率最高工具系統（/bt）：
 * <ul>
 *     <li>左鍵挖掘方塊時，自動從玩家快捷欄（0..8）挑選對該方塊最合適且挖掘速度最快的工具（含效率附魔）。</li>
 *     <li>若目前手持工具與候選工具同階同速（例如同時攜帶絲綢鎬與時運鎬），優先保持目前手持工具不亂換。</li>
 *     <li>對瞬間破壞方塊（花草、火把等）不切換；自動避開剩餘 1 耐久快損毀的工具；不干擾調試棒、圈地工具、扳手與銅塊氧還。</li>
 * </ul>
 */
public final class AutoBestToolManager implements Listener {

    private final SFUtilityBridge plugin;
    private final NamespacedKey toggleKey;

    private boolean featureEnabled;
    private boolean defaultEnabled;
    private boolean skipAlmostBroken;

    public AutoBestToolManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.toggleKey = new NamespacedKey(plugin, "auto_best_tool_enabled");
        reload();
    }

    public void reload() {
        this.featureEnabled = plugin.getConfig().getBoolean("auto-best-tool.enabled", true);
        this.defaultEnabled = plugin.getConfig().getBoolean("auto-best-tool.default-enabled", false);
        this.skipAlmostBroken = plugin.getConfig().getBoolean("auto-best-tool.skip-almost-broken", true);
    }

    public boolean isFeatureEnabled() {
        return featureEnabled;
    }

    public boolean isEnabledFor(Player player) {
        if (!featureEnabled || player == null) {
            return false;
        }
        Byte stored = player.getPersistentDataContainer().get(toggleKey, PersistentDataType.BYTE);
        if (stored == null) {
            return defaultEnabled;
        }
        return stored == (byte) 1;
    }

    public boolean toggle(Player player) {
        boolean next = !isEnabledFor(player);
        player.getPersistentDataContainer().set(toggleKey, PersistentDataType.BYTE, next ? (byte) 1 : (byte) 0);
        return next;
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onBlockDamage(BlockDamageEvent event) {
        if (!featureEnabled) {
            return;
        }
        Player player = event.getPlayer();
        if (plugin.getAffixManager() != null
                && plugin.getAffixManager().getLockedSlots().hasActiveLock(player.getUniqueId())) {
            return;
        }
        if (player.getGameMode() == GameMode.CREATIVE || player.getGameMode() == GameMode.SPECTATOR) {
            return;
        }
        if (!isEnabledFor(player)) {
            return;
        }
        if (plugin.getSoulProjectionManager() != null && plugin.getSoulProjectionManager().isProjecting(player)) {
            return;
        }

        Block block = event.getBlock();
        Material blockType = block.getType();
        if (blockType.isAir() || blockType.getHardness() <= 0.0f) {
            // 瞬間破壞方塊（花、草、火把等）不切換工具，避免白扣耐久
            return;
        }

        PlayerInventory inv = player.getInventory();
        int currentSlot = inv.getHeldItemSlot();
        ItemStack currentHand = inv.getItem(currentSlot);

        // 若正手持特殊功能道具，不自動切走
        if (isProtectedHeldItem(currentHand, player, blockType)) {
            return;
        }

        boolean currentValid = isEligibleTool(currentHand);
        boolean currentPreferred = currentValid && block.isPreferredTool(currentHand);
        float currentSpeed = currentValid ? safeDestroySpeed(block, currentHand) : 1.0f;

        int bestSlot = currentSlot;
        boolean bestPreferred = currentPreferred;
        float bestSpeed = currentSpeed;

        for (int slot = 0; slot < 9; slot++) {
            if (slot == currentSlot) {
                continue;
            }
            ItemStack candidate = inv.getItem(slot);
            if (!isEligibleTool(candidate)) {
                continue;
            }
            boolean preferred = block.isPreferredTool(candidate);
            float speed = safeDestroySpeed(block, candidate);

            // 必須對該方塊確實有效（為指定工具，或挖掘速度嚴格大於空手）
            if (!preferred && speed <= 1.0f) {
                continue;
            }

            if (isStrictlyBetter(preferred, speed, bestPreferred, bestSpeed)) {
                bestSlot = slot;
                bestPreferred = preferred;
                bestSpeed = speed;
            }
        }

        if (bestSlot != currentSlot) {
            inv.setHeldItemSlot(bestSlot);
        }
    }

    private static boolean isStrictlyBetter(boolean candPreferred, float candSpeed, boolean bestPreferred, float bestSpeed) {
        if (candPreferred && !bestPreferred) {
            return true;
        }
        if (!candPreferred && bestPreferred) {
            return false;
        }
        // 同為偏好工具（或皆非偏好）時，必須嚴格更快才切換，避免絲綢／時運同速工具互切
        return candSpeed > bestSpeed + 0.01f;
    }

    private float safeDestroySpeed(Block block, ItemStack tool) {
        try {
            return block.getDestroySpeed(tool, true);
        } catch (Throwable ex) {
            return 1.0f;
        }
    }

    private boolean isEligibleTool(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return false;
        }
        Material type = item.getType();
        if (!isMineableToolMaterial(type)) {
            return false;
        }
        // 排除領地圈選工具、調試棒、扳手等非挖礦專用道具
        if (plugin.getSelectionManager() != null && plugin.getSelectionManager().isSelectionTool(item)) {
            return false;
        }
        try {
            SlimefunItem sf = SlimefunItem.getByItem(item);
            if (sf != null) {
                String id = sf.getId();
                if (DebugStickManager.DEBUG_STICK_ID.equals(id)
                        || MultiblockWrenchItem.SFU_WRENCH_ID.equals(id)
                        || MultiblockWrenchItem.SFU_DISMANTLE_WRENCH_ID.equals(id)) {
                    return false;
                }
            }
        } catch (Throwable ignored) {
        }
        // 避開剩餘 1 耐久的瀕危工具（配合耐久防爆保護）
        if (skipAlmostBroken && isAlmostBroken(item)) {
            return false;
        }
        return true;
    }

    private boolean isProtectedHeldItem(ItemStack item, Player player, Material targetBlockType) {
        if (item == null || item.getType().isAir()) {
            return false;
        }
        if (plugin.getSelectionManager() != null && plugin.getSelectionManager().isSelectionTool(item)) {
            return true;
        }
        // 蹲下拿斧頭點銅方塊時讓位給銅塊氧還
        if (player.isSneaking() && Tag.ITEMS_AXES.isTagged(item.getType())
                && targetBlockType.name().contains("COPPER")) {
            return true;
        }
        try {
            SlimefunItem sf = SlimefunItem.getByItem(item);
            if (sf != null) {
                String id = sf.getId();
                if (DebugStickManager.DEBUG_STICK_ID.equals(id)
                        || MultiblockWrenchItem.SFU_WRENCH_ID.equals(id)
                        || MultiblockWrenchItem.SFU_DISMANTLE_WRENCH_ID.equals(id)) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static boolean isMineableToolMaterial(Material mat) {
        return Tag.ITEMS_PICKAXES.isTagged(mat)
                || Tag.ITEMS_AXES.isTagged(mat)
                || Tag.ITEMS_SHOVELS.isTagged(mat)
                || Tag.ITEMS_HOES.isTagged(mat)
                || Tag.ITEMS_SWORDS.isTagged(mat)
                || mat == Material.SHEARS;
    }

    private static boolean isAlmostBroken(ItemStack item) {
        ItemMeta meta = item.getItemMeta();
        if (!(meta instanceof Damageable damageable) || meta.isUnbreakable()) {
            return false;
        }
        int maxDurability = item.getType().getMaxDurability();
        if (maxDurability <= 0) {
            return false;
        }
        return damageable.getDamage() >= maxDurability - 1;
    }
}
