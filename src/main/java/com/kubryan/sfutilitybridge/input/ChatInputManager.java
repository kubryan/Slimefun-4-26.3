package com.kubryan.sfutilitybridge.input;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

public class ChatInputManager implements Listener {

    private final SFUtilityBridge plugin;
    private final Map<UUID, InputSession> activeSessions = new ConcurrentHashMap<>();

    public ChatInputManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
    }

    public void requestInput(
            Player player,
            String promptPath,
            String defaultPrompt,
            Consumer<String> onInput,
            Runnable onCancel
    ) {
        UUID playerId = player.getUniqueId();
        cancelSession(playerId);

        int timeoutSeconds = Math.max(5, plugin.getConfig().getInt("input.timeout-seconds", 30));
        InputSession session = new InputSession(onInput, onCancel);

        BukkitTask timeoutTask = plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (!activeSessions.remove(playerId, session)) {
                return;
            }
            if (player.isOnline()) {
                BaseMenu.sendConfigMessage(
                        plugin,
                        player,
                        "messages.chat-input-timeout",
                        "&e輸入已逾時（%seconds% 秒），操作已自動取消。",
                        text -> text.replace("%seconds%", String.valueOf(timeoutSeconds))
                );
                if (session.onCancel != null) {
                    session.onCancel.run();
                }
            }
        }, timeoutSeconds * 20L);

        session.setTimeoutTask(timeoutTask);
        activeSessions.put(playerId, session);

        player.closeInventory();
        BaseMenu.sendConfigMessage(plugin, player, promptPath, defaultPrompt);
    }

    public void cancelSession(UUID playerId) {
        InputSession removed = activeSessions.remove(playerId);
        if (removed != null) {
            removed.cancelTimeout();
        }
    }

    public void clearAll() {
        for (InputSession session : activeSessions.values()) {
            session.cancelTimeout();
        }
        activeSessions.clear();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onAsyncChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        InputSession session = activeSessions.remove(player.getUniqueId());
        if (session == null) {
            return;
        }

        event.setCancelled(true);
        String rawInput = PlainTextComponentSerializer.plainText().serialize(event.message()).trim();

        plugin.getServer().getScheduler().runTask(plugin, () -> {
            session.cancelTimeout();
            if (!player.isOnline()) {
                return;
            }

            if (rawInput.equalsIgnoreCase("cancel") || rawInput.equals("取消")) {
                BaseMenu.sendConfigMessage(
                        plugin,
                        player,
                        "messages.chat-input-cancelled",
                        "&7已取消本次輸入。"
                );
                if (session.onCancel != null) {
                    session.onCancel.run();
                }
                return;
            }

            session.onInput.accept(rawInput);
        });
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        cancelSession(event.getPlayer().getUniqueId());
    }

    private static final class InputSession {
        private final Consumer<String> onInput;
        private final Runnable onCancel;
        private volatile BukkitTask timeoutTask;

        private InputSession(Consumer<String> onInput, Runnable onCancel) {
            this.onInput = onInput;
            this.onCancel = onCancel;
        }

        private void setTimeoutTask(BukkitTask timeoutTask) {
            this.timeoutTask = timeoutTask;
        }

        private void cancelTimeout() {
            BukkitTask task = this.timeoutTask;
            if (task != null && !task.isCancelled()) {
                task.cancel();
            }
        }
    }
}