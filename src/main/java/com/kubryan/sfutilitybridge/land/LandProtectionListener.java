package com.kubryan.sfutilitybridge.land;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import io.github.thebusybiscuit.slimefun4.api.events.AndroidMineEvent;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.PluginManager;

import java.util.UUID;

/**
 * 領地保護監聽器薄門面（Facade）：
 * 內部依事件職責拆分為 3 支專職監聽器（方塊／互動與載具／實體與移動）與共用底座 {@link LandProtectionSupport}，
 * 透過 {@link #registerAll(PluginManager)} 一次完成統一註冊，避免漏掛或重複註冊。
 */
public final class LandProtectionListener implements Listener {

    private final LandProtectionSupport support;
    private final LandBlockProtectionListener blockListener;
    private final LandInteractProtectionListener interactListener;
    private final LandEntityProtectionListener entityListener;

    public LandProtectionListener(
            SFUtilityBridge plugin,
            ClaimManager claimManager,
            SelectionManager selectionManager
    ) {
        this.support = new LandProtectionSupport(plugin, claimManager, selectionManager);
        this.blockListener = new LandBlockProtectionListener(this.support);
        this.interactListener = new LandInteractProtectionListener(this.support);
        this.entityListener = new LandEntityProtectionListener(this.support);
    }

    /**
     * 統一向 Paper 註冊全部 3 支領地子監聽器。
     */
    public void registerAll(PluginManager pm) {
        pm.registerEvents(blockListener, support.plugin);
        pm.registerEvents(interactListener, support.plugin);
        pm.registerEvents(entityListener, support.plugin);
    }

    /**
     * 共用放方塊／破壞方塊權限判定：
     * 擁有者／管理員 bypass、若針對特定玩家或領地明確設定了細項 Flag（如 {@link LandFlag#PLACE}）優先以該細項為準，
     * 否則參考總開關 {@link LandFlag#BUILD} 或細項 Flag 任一允許。
     */
    public static boolean canBreakOrPlace(ClaimManager claimManager, Player player, Claim claim, LandFlag specificFlag) {
        FlagResolver resolver = claimManager.flagResolver();
        if (resolver.isAdminBypass(player) || claim.owner().equals(player.getUniqueId())) {
            return true;
        }
        UUID uuid = player.getUniqueId();
        boolean hasSpecificOverride = claim.getPlayerFlag(uuid, specificFlag) != FlagState.INHERIT
                || claim.getClaimFlag(specificFlag) != FlagState.INHERIT;
        if (hasSpecificOverride) {
            return resolver.isAllowed(player, claim, specificFlag);
        }
        return resolver.isAllowed(player, claim, LandFlag.BUILD)
                || resolver.isAllowed(player, claim, specificFlag);
    }

    /**
     * 判定指定位置是否位於已關閉「物品耐久消耗」（{@link LandFlag#ITEM_DURABILITY}）的領地內。
     * 供未經由 {@code PlayerItemDamageEvent} 之直接扣耐久模組（連鎖砍樹、連鎖挖礦、右鍵收割、銅塊氧還）共用。
     */
    public static boolean isItemDurabilityDisabledAt(ClaimManager claimManager, org.bukkit.Location location) {
        if (claimManager == null || location == null || !claimManager.settings().isEnabled()) {
            return false;
        }
        Claim claim = claimManager.getClaimAt(location);
        return claim != null && !claimManager.flagResolver().resolveEnvironmentFlag(claim, LandFlag.ITEM_DURABILITY);
    }

    /**
     * 供 Slimefun 存在時註冊 Android 採礦領地防護監聽器（實裝 SF_ANDROID 旗標）。
     */
    public Listener createSlimefunListener() {
        return new Listener() {
            @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
            public void onAndroidMine(AndroidMineEvent event) {
                if (!support.claimManager.settings().isEnabled()) {
                    return;
                }
                Claim claim = support.claimManager.getClaimAt(event.getBlock().getLocation());
                if (claim != null && !support.claimManager.flagResolver().resolveEnvironmentFlag(claim, LandFlag.SF_ANDROID)) {
                    event.setCancelled(true);
                }
            }
        };
    }
}
