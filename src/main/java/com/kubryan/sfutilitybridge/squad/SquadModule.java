package com.kubryan.sfutilitybridge.squad;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.database.DatabaseManager;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.module.BridgeModule;
import com.kubryan.sfutilitybridge.squad.SquadModels.Squad;
import com.kubryan.sfutilitybridge.squad.SquadModels.SquadMember;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.PluginManager;

import java.util.UUID;

/**
 * 統一小隊模組生命週期、資料庫註冊、熱重載與隊頻聊天監聽器。
 */
public final class SquadModule implements BridgeModule, Listener {

    private final SFUtilityBridge plugin;
    private final SquadConfig config;
    private final SquadManager manager;
    private SquadRepository repository;

    public SquadModule(SFUtilityBridge plugin) {
        this.plugin = plugin;
        this.config = new SquadConfig();
        this.config.load(plugin.getConfig().getConfigurationSection("squad"));
        this.manager = new SquadManager(this.config, null, System::currentTimeMillis, () -> {});
    }

    @Override
    public String id() {
        return "squad";
    }

    @Override
    public String displayName() {
        return "統一小隊／共居群組";
    }

    public SquadConfig getConfig() {
        return config;
    }

    public SquadManager getManager() {
        return manager;
    }

    public void initializeDatabase() {
        DatabaseManager db = plugin.getDatabaseManager();
        if (db == null || !db.isAvailable()) {
            manager.attachRepository(null, false);
            if (config.isEnabled()) {
                plugin.getLogger().warning("[Squad] 資料庫不可用，統一小隊系統已自動停用。");
            }
            return;
        }
        try {
            this.repository = new SquadRepository(db);
            this.repository.initialize();
            manager.attachRepository(this.repository, true);
            manager.loadFromRepository();
            if (config.isEnabled()) {
                plugin.getLogger().info("[Squad] 統一小隊系統已載入完成。");
            }
        } catch (Exception ex) {
            manager.attachRepository(null, false);
            plugin.getLogger().warning("[Squad] 初始化小隊資料表失敗，系統暫時停用：" + ex.getMessage());
        }
    }

    public void registerEvents(PluginManager pm) {
        pm.registerEvents(this, plugin);
    }

    @Override
    public void reload() {
        config.load(plugin.getConfig().getConfigurationSection("squad"));
        if (repository != null && plugin.getDatabaseManager() != null && plugin.getDatabaseManager().isAvailable()) {
            try {
                manager.attachRepository(repository, true);
                manager.loadFromRepository();
            } catch (Exception ex) {
                manager.attachRepository(null, false);
                plugin.getLogger().warning("[Squad] 重載小隊資料失敗：" + ex.getMessage());
            }
        }
    }

    public void shutdown() {
        manager.clearCaches();
    }

    public String resolvePlayerName(UUID uuid) {
        if (uuid == null) {
            return "未知玩家";
        }
        Player online = Bukkit.getPlayer(uuid);
        if (online != null) {
            return online.getName();
        }
        OfflinePlayer offline = Bukkit.getOfflinePlayer(uuid);
        String name = offline.getName();
        return (name != null && !name.isBlank()) ? name : uuid.toString().substring(0, 8);
    }

    public void broadcastToSquad(UUID squadId, String message, boolean respectNotifyToggle) {
        if (squadId == null || message == null || message.isBlank()) {
            return;
        }
        String formatted = message;
        for (SquadMember member : manager.getMembers(squadId)) {
            if (respectNotifyToggle && !member.notifyEnabled()) {
                continue;
            }
            Player online = Bukkit.getPlayer(member.playerUuid());
            if (online != null && online.isOnline()) {
                online.sendMessage(BaseMenu.colorizeItemText(formatted));
            }
        }
    }

    public boolean sendSquadChat(Player sender, String rawMessage) {
        if (!manager.isEnabled()) {
            sender.sendMessage(BaseMenu.colorizeItemText("&e統一小隊系統目前尚未啟用。"));
            return false;
        }
        Squad squad = manager.getPlayerSquad(sender.getUniqueId()).orElse(null);
        if (squad == null) {
            manager.setSquadChatMode(sender.getUniqueId(), false);
            sender.sendMessage(BaseMenu.colorizeItemText("&e你目前尚未加入任何小隊。"));
            return false;
        }
        String msg = (rawMessage == null) ? "" : rawMessage.trim();
        if (msg.isEmpty()) {
            sender.sendMessage(BaseMenu.colorizeItemText("&e請輸入要發送至小隊頻道的訊息。"));
            return false;
        }
        long waitMs = manager.checkChatCooldownRemainingMs(sender.getUniqueId());
        if (waitMs > 0L) {
            sender.sendMessage(BaseMenu.colorizeItemText("&e發言過快，請稍候再試。"));
            return false;
        }
        SquadMember member = manager.getMember(squad.squadId(), sender.getUniqueId()).orElse(null);
        String rolePrefix = member != null ? member.role().coloredDisplayName() + " &f" : "&f";
        String line = "&8[&b隊頻&8] " + squad.displayTagPrefix() + rolePrefix + sender.getName() + "&7: &f" + msg;
        broadcastToSquad(squad.squadId(), line, false);
        return true;
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onAsyncChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        if (!manager.isInSquadChatMode(player.getUniqueId())) {
            return;
        }
        Squad squad = manager.getPlayerSquad(player.getUniqueId()).orElse(null);
        if (squad == null) {
            manager.setSquadChatMode(player.getUniqueId(), false);
            return;
        }
        event.setCancelled(true);
        String plain = PlainTextComponentSerializer.plainText().serialize(event.message());
        Bukkit.getScheduler().runTask(plugin, () -> sendSquadChat(player, plain));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        manager.clearPlayerVolatileState(event.getPlayer().getUniqueId());
    }
}
