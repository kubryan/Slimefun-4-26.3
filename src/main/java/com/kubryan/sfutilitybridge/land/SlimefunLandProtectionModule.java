package com.kubryan.sfutilitybridge.land;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import io.github.thebusybiscuit.slimefun4.libraries.dough.protection.Interaction;
import io.github.thebusybiscuit.slimefun4.libraries.dough.protection.ProtectionModule;
import me.mrCookieSlime.Slimefun.api.BlockStorage;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.block.Block;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.plugin.Plugin;

import java.util.Objects;

/**
 * 將 SFUtilityBridge 內建領地系統註冊為 Slimefun4 原生 {@link ProtectionModule}，
 * 讓 Slimefun 機器、Cargo 貨運、Android、NetworksExpansion、連鎖砍樹／挖礦與自動整理都能統一遵守領地權限。
 */
public final class SlimefunLandProtectionModule implements ProtectionModule {

    private final SFUtilityBridge plugin;
    private final ClaimManager claimManager;

    public SlimefunLandProtectionModule(SFUtilityBridge plugin, ClaimManager claimManager) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.claimManager = Objects.requireNonNull(claimManager, "claimManager");
    }

    @Override
    public void load() {
        // 領地資料已由 ClaimManager 載入，無需額外初始化
    }

    @Override
    public Plugin getPlugin() {
        return plugin;
    }

    @Override
    public boolean hasPermission(OfflinePlayer p, Location l, Interaction action) {
        if (l == null || l.getWorld() == null || !claimManager.settings().isEnabled()) {
            return true;
        }
        Claim claim = claimManager.getClaimAt(l);
        if (claim == null) {
            return true;
        }
        FlagResolver resolver = claimManager.flagResolver();
        if (action == null) {
            return resolver.isAllowed(p, claim, LandFlag.USE);
        }

        Block block = l.getBlock();
        boolean isSfBlock = false;
        try {
            isSfBlock = BlockStorage.check(l) != null;
        } catch (Throwable ignored) {
        }

        return switch (action) {
            case BREAK_BLOCK -> isSfBlock
                    ? resolver.isAllowed(p, claim, LandFlag.SF_MACHINE_BREAK)
                    : resolver.isAllowed(p, claim, LandFlag.DESTROY);
            case PLACE_BLOCK -> resolver.isAllowed(p, claim, LandFlag.PLACE);
            case INTERACT_BLOCK -> {
                if (isSfBlock) {
                    yield resolver.isAllowed(p, claim, LandFlag.SF_MACHINE_USE);
                }
                if (block.getState() instanceof InventoryHolder) {
                    if (p == null) {
                        yield resolver.resolveEnvironmentFlag(claim, LandFlag.SF_CARGO);
                    }
                    yield resolver.isAllowed(p, claim, LandFlag.CONTAINER);
                }
                yield resolver.isAllowed(p, claim, LandFlag.USE);
            }
            case ATTACK_PLAYER -> resolver.isAllowed(p, claim, LandFlag.PVP);
            case ATTACK_ENTITY -> resolver.isAllowed(p, claim, LandFlag.ANIMAL_DAMAGE);
            case INTERACT_ENTITY -> resolver.isAllowed(p, claim, LandFlag.USE);
        };
    }
}
