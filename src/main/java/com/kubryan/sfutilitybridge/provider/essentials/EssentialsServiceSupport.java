package com.kubryan.sfutilitybridge.provider.essentials;

import com.earth2me.essentials.IEssentials;
import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import java.util.regex.Pattern;

abstract class EssentialsServiceSupport {

    // 家園 / 地標名稱白名單：1~16 字，允許中英文、數字、底線、連字號（杜絕空白與指令注入）
    private static final Pattern SAFE_NAME_PATTERN =
            Pattern.compile("^[a-zA-Z0-9_\\-\\u4e00-\\u9fa5]{1,16}$");

    // 玩家名稱白名單：支援 Java 版與 Floodgate 基岩版常見前綴（. 或 *）
    private static final Pattern SAFE_PLAYER_PATTERN =
            Pattern.compile("^[.*]?[a-zA-Z0-9_]{3,16}$");

    protected final SFUtilityBridge plugin;
    protected final IEssentials ess;

    protected EssentialsServiceSupport(SFUtilityBridge plugin, Plugin essPlugin) {
        if (!(essPlugin instanceof IEssentials essentials)) {
            throw new IllegalArgumentException("目標插件不是有效的 IEssentials 實例。");
        }
        this.plugin = plugin;
        this.ess = essentials;
    }

    protected boolean isValidName(String raw) {
        return raw != null && SAFE_NAME_PATTERN.matcher(raw.trim()).matches();
    }

    protected boolean isValidPlayerName(String raw) {
        return raw != null && SAFE_PLAYER_PATTERN.matcher(raw.trim()).matches();
    }

    /**
     * 確保在 Bukkit 主執行緒執行操作並以 CompletableFuture 回傳結果，
     * 防止在非同步聊天執行緒中直接操作 Bukkit/Essentials API。
     */
    protected <T> CompletableFuture<T> supplyOnMainThread(Supplier<T> action) {
        if (Bukkit.isPrimaryThread()) {
            try {
                return CompletableFuture.completedFuture(action.get());
            } catch (Throwable t) {
                return CompletableFuture.failedFuture(t);
            }
        }
        CompletableFuture<T> future = new CompletableFuture<>();
        Bukkit.getScheduler().runTask(plugin, () -> {
            try {
                future.complete(action.get());
            } catch (Throwable t) {
                future.completeExceptionally(t);
            }
        });
        return future;
    }

    protected ServiceResult executePlayerCommand(Player player, String command, ServiceResult successResult) {
        if (!player.isOnline()) {
            return ServiceResult.fail("messages.internal-error", "&c玩家已離線，操作中止。");
        }
        if (!player.performCommand(command)) {
            return ServiceResult.fail("messages.command-failed", "&c指令執行失敗，請確認目標功能是否已啟用。");
        }
        return successResult;
    }
}