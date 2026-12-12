package com.kubryan.sfutilitybridge.provider.luckperms;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.service.PlayerInfoService;
import com.kubryan.sfutilitybridge.service.ServiceResult;
import net.luckperms.api.LuckPerms;
import net.luckperms.api.cacheddata.CachedMetaData;
import net.luckperms.api.model.group.Group;
import net.luckperms.api.model.user.User;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;
import net.luckperms.api.platform.PlayerAdapter;

import java.util.Map;
import java.util.concurrent.CompletableFuture;

public class LuckPermsPlayerInfoService implements PlayerInfoService {

    private final LuckPerms luckPerms;

    public LuckPermsPlayerInfoService(SFUtilityBridge plugin) {
        RegisteredServiceProvider<LuckPerms> registration =
                Bukkit.getServicesManager().getRegistration(LuckPerms.class);
        if (registration == null) {
            throw new IllegalStateException("找不到 LuckPerms ServicesManager 註冊服務。");
        }
        this.luckPerms = registration.getProvider();
    }

    @Override
    public boolean isEnabled() {
        return true;
    }

    @Override
    public CompletableFuture<ServiceResult> showPlayerInfo(Player player) {
        if (player == null || !player.isOnline()) {
            return CompletableFuture.completedFuture(
                    ServiceResult.fail("messages.internal-error", "&c玩家已離線，無法讀取資訊。")
            );
        }

        PlayerAdapter<Player> adapter = luckPerms.getPlayerAdapter(Player.class);
        User user = adapter.getUser(player);
        CachedMetaData meta = adapter.getMetaData(player);

        String primaryGroup = user.getPrimaryGroup();
        Group group = luckPerms.getGroupManager().getGroup(primaryGroup);
        String groupDisplay = (group != null && group.getDisplayName() != null && !group.getDisplayName().isBlank())
                ? group.getDisplayName()
                : primaryGroup;

        String prefix = (meta.getPrefix() != null && !meta.getPrefix().isBlank()) ? meta.getPrefix() : "&7無";
        String suffix = (meta.getSuffix() != null && !meta.getSuffix().isBlank()) ? meta.getSuffix() : "&7無";
        String worldName = player.getWorld().getName();
        String ping = String.valueOf(com.kubryan.sfutilitybridge.bedrock.PlayerPingResolver.getPing(player));

        return CompletableFuture.completedFuture(
                ServiceResult.ok(
                        "messages.player-info-display",
                        "&6&l玩家資訊 &7| &f%player%\n&7▪ 權限組：&e%group%\n&7▪ 前綴：&r%prefix%\n&7▪ 後綴：&r%suffix%\n&7▪ 世界：&b%world% &8| &7延遲：&a%ping%ms",
                        Map.of(
                                "%player%", player.getName(),
                                "%group%", groupDisplay,
                                "%prefix%", prefix,
                                "%suffix%", suffix,
                                "%world%", worldName,
                                "%ping%", ping
                        )
                )
        );
    }
}