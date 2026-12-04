package com.kubryan.sfutilitybridge.listener;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import com.kubryan.sfutilitybridge.gui.TeleportMenu;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class GUIListener implements Listener {

    private final SFUtilityBridge plugin;
    private final Set<UUID> awaitingPlayerNameInput = ConcurrentHashMap.newKeySet();
    private final Map<UUID, String> selectedTargets = new ConcurrentHashMap<>();

    public GUIListener(SFUtilityBridge plugin) {
        this.plugin = plugin;
    }

    public void beginTargetInput(Player player) {
        awaitingPlayerNameInput.add(player.getUniqueId());
        player.closeInventory();
        BaseMenu.sendConfigMessage(
                plugin,
                player,
                "messages.chat-input-prompt",
                "&e請直接在聊天室輸入目標玩家名稱（輸入 &fcancel &e或 &f取消 &e以中止）："
        );
    }

    public String getSelectedTarget(UUID playerId) {
        return selectedTargets.get(playerId);
    }

    public void clearAllSessions() {
        awaitingPlayerNameInput.clear();
        selectedTargets.clear();
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof BaseMenu menu)) {
            return;
        }

        // 禁止任何形式拿走、Shift 移動、數字鍵交換或雙擊收集選單物品
        event.setCancelled(true);

        if (event.getClickedInventory() == null || !event.getClickedInventory().equals(event.getInventory())) {
            return;
        }

        if (!(event.getWhoClicked() instanceof Player)) {
            return;
        }

        menu.handleClick(event);
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof BaseMenu) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        if (event.getInventory().getHolder() instanceof BaseMenu menu) {
            menu.handleClose(event);
        }
    }

    @EventHandler
    public void onAsyncChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        if (!awaitingPlayerNameInput.remove(player.getUniqueId())) {
            return;
        }

        event.setCancelled(true);
        String input = PlainTextComponentSerializer.plainText().serialize(event.message()).trim();

        plugin.getServer().getScheduler().runTask(plugin, () -> handleTargetInputSync(player, input));
    }

    private void handleTargetInputSync(Player player, String input) {
        if (!player.isOnline()) {
            return;
        }

        if (input.equalsIgnoreCase("cancel") || input.equals("取消")) {
            BaseMenu.sendConfigMessage(
                    plugin,
                    player,
                    "messages.chat-input-cancelled",
                    "&7已取消輸入目標玩家名稱。"
            );
            new TeleportMenu(plugin, player).open();
            return;
        }

        if (input.isEmpty() || input.contains(" ")) {
            BaseMenu.sendConfigMessage(
                    plugin,
                    player,
                    "messages.chat-input-invalid",
                    "&c玩家名稱格式無效，不可為空白或包含空格。"
            );
            new TeleportMenu(plugin, player).open();
            return;
        }

        selectedTargets.put(player.getUniqueId(), input);
        BaseMenu.sendConfigMessage(
                plugin,
                player,
                "messages.chat-input-recorded",
                "&a已暫存目標玩家名稱：&f%target% &7（TPA 傳送功能尚未啟用，將於後續階段實作）",
                text -> text.replace("%target%", input)
        );
        new TeleportMenu(plugin, player).open();
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID playerId = event.getPlayer().getUniqueId();
        awaitingPlayerNameInput.remove(playerId);
        selectedTargets.remove(playerId);
    }
}