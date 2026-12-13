package com.kubryan.sfutilitybridge.anvil;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.Repairable;
import org.bukkit.inventory.view.AnvilView;

/**
 * 鐵砧懲罰管理與「太貴了！」上限解除系統：
 * <ul>
 *     <li>提供手持物品鐵砧懲罰等級查詢（搭配 {@code /rct} 指令）。</li>
 *     <li>於 {@link PrepareAnvilEvent} 放寬鐵砧最大花費上限（預設 999 級），
 *     並可選設定 {@code cap-actual-cost}（如 39 級）避免客戶端出現「太貴了！」紅字。</li>
 *     <li>當真實花費 >= 40 級且未封頂時，透過 ActionBar 提示玩家實際所需等級。</li>
 * </ul>
 */
public final class AnvilPenaltyManager implements Listener {

    private final SFUtilityBridge plugin;

    private boolean enabled;
    private boolean removeTooExpensiveCap;
    private int maxRepairCost;
    private int capActualCost;

    public AnvilPenaltyManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        this.enabled = plugin.getConfig().getBoolean("anvil-penalty.enabled", true);
        this.removeTooExpensiveCap = plugin.getConfig().getBoolean("anvil-penalty.remove-too-expensive-cap", true);
        this.maxRepairCost = Math.max(40, plugin.getConfig().getInt("anvil-penalty.max-repair-cost", 999));
        this.capActualCost = Math.max(0, plugin.getConfig().getInt("anvil-penalty.cap-actual-cost", 0));
    }

    public boolean isFeatureEnabled() {
        return enabled;
    }

    public boolean isRemoveTooExpensiveCap() {
        return removeTooExpensiveCap;
    }

    public int getMaxRepairCost() {
        return maxRepairCost;
    }

    public int getCapActualCost() {
        return capActualCost;
    }

    /**
     * 讀取物品目前的鐵砧懲罰等級（RepairCost）。
     */
    public static int getItemRepairCost(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return 0;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta instanceof Repairable repairable) {
            return Math.max(0, repairable.getRepairCost());
        }
        return 0;
    }

    /**
     * 依原版鐵砧懲罰公式 {@code 2^n - 1} 反推已操作次數（若非標準值則取最接近次方）。
     */
    public static int estimateWorkCount(int repairCost) {
        if (repairCost <= 0) {
            return 0;
        }
        int count = 0;
        int threshold = 0;
        while (threshold < repairCost && count < 30) {
            threshold = threshold * 2 + 1;
            count++;
        }
        return count;
    }

    /**
     * 計算再操作一次後的鐵砧懲罰等級（原版公式 {@code cost * 2 + 1}）。
     */
    public static int nextRepairCost(int currentCost) {
        if (currentCost < 0) {
            return 1;
        }
        long next = (long) currentCost * 2L + 1L;
        return (int) Math.min(Integer.MAX_VALUE, next);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPrepareAnvil(PrepareAnvilEvent event) {
        if (!enabled || !removeTooExpensiveCap) {
            return;
        }
        AnvilView view = event.getView();
        view.setMaximumRepairCost(maxRepairCost);

        ItemStack result = event.getResult();
        if (result == null || result.getType().isAir()) {
            return;
        }

        int cost = view.getRepairCost();
        if (capActualCost > 0 && cost > capActualCost) {
            view.setRepairCost(capActualCost);
            cost = capActualCost;
        }

        if (cost >= 40 && view.getPlayer() instanceof Player player) {
            player.sendActionBar(BaseMenu.colorizeItemText(
                    "&e鐵砧實際花費：&6&l" + cost + " 級 &7（已解除 40 級上限，直接點擊產物即可合成）"
            ));
        }
    }
}
