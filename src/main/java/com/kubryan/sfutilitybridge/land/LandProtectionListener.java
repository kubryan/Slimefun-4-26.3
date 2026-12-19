package com.kubryan.sfutilitybridge.land;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import io.github.thebusybiscuit.slimefun4.api.events.AndroidMineEvent;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.PluginManager;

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
