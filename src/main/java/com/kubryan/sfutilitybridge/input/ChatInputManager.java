package com.kubryan.sfutilitybridge.input;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

public class ChatInputManager implements Listener {

    private static final int DEFAULT_TIMEOUT_SECONDS = 30;

    private final SFUtilityBridge plugin;
    private final ConcurrentHashMap<UUID, InputSession> sessions = new ConcurrentHashMap<>();

    public ChatInputManager(SFUtilityBridge plugin) {
        this.plugin = plugin;
    }

    public void requestInput(
            Player player,
            String promptPath,
            String defaultPrompt,
            Consumer<String> onInput,
            Runnable onCancelOrTimeout
    ) {
        int timeoutSeconds = Math.max(5, plugin.getConfig().getInt("input.timeout-seconds", DEFAULT_TIMEOUT_SECONDS));
        requestInput(player, promptPath, defaultPrompt, timeoutSeconds, onInput, onCancelOrTimeout);
    }

    public void requestInput(
            Player player,
            String promptPath,
            String defaultPrompt,
            int timeoutSeconds,
            Consumer<String> onInput,
            Runnable onCancelOrTimeout
    ) {
        if (player == null || !player.isOnline()) {
            return;
        }

        UUID uuid = player.getUniqueId();
        cancelSession(uuid, false);

        player.closeInventory();
        BaseMenu.sendConfigMessage(
                plugin,
                player,
                promptPath,
                defaultPrompt,
                text -> text.replace("%timeout%", String.valueOf(timeoutSeconds))
        );

        BukkitTask timeoutTask = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            InputSession expired = sessions.remove(uuid);
            if (expired != null) {
                Player online = Bukkit.getPlayer(uuid);
                if (online != null && online.isOnline()) {
                    BaseMenu.sendConfigMessage(
                            plugin,
                            online,
                            "messages.chat-input-timeout",
                            "&e輸入已逾時（%seconds% 秒），操作已自動取消。",
                            text -> text.replace("%seconds%", String.valueOf(timeoutSeconds))
                    );
                }
                if (expired.onCancelOrTimeout() != null) {
                    expired.onCancelOrTimeout().run();
                }
            }
        }, timeoutSeconds * 20L);

        sessions.put(uuid, new InputSession(onInput, onCancelOrTimeout, timeoutTask));
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onAsyncChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();

        InputSession session = sessions.remove(uuid);
        if (session == null) {
            return;
        }

        event.setCancelled(true);
        session.timeoutTask().cancel();

        String rawText = PlainTextComponentSerializer.plainText()
                .serialize(event.message())
                .trim();

        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) {
                return;
            }
            if (rawText.equalsIgnoreCase("cancel") || rawText.equals("取消")) {
                BaseMenu.sendConfigMessage(
                        plugin,
                        player,
                        "messages.chat-input-cancelled",
                        "&e已取消輸入。"
                );
                if (session.onCancelOrTimeout() != null) {
                    session.onCancelOrTimeout().run();
                }
                return;
            }
            session.onInput().accept(rawText);
        });
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        cancelSession(event.getPlayer().getUniqueId(), false);
    }

    public void cancelSession(UUID uuid, boolean invokeCallback) {
        InputSession removed = sessions.remove(uuid);
        if (removed != null) {
            removed.timeoutTask().cancel();
            if (invokeCallback && removed.onCancelOrTimeout() != null) {
                if (Bukkit.isPrimaryThread()) {
                    removed.onCancelOrTimeout().run();
                } else {
                    Bukkit.getScheduler().runTask(plugin, removed.onCancelOrTimeout());
                }
            }
        }
    }

    public void clearAll() {
        shutdown();
    }

    public void shutdown() {
        sessions.values().forEach(s -> s.timeoutTask().cancel());
        sessions.clear();
    }

    private record InputSession(
            Consumer<String> onInput,
            Runnable onCancelOrTimeout,
            BukkitTask timeoutTask
    ) {}
}