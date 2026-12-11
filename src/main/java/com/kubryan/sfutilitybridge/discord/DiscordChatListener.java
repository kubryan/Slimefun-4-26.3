package com.kubryan.sfutilitybridge.discord;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * 負責 Minecraft ↔ Discord 雙向聊天訊息轉發與防注入清理。
 */
public final class DiscordChatListener implements Listener {

    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();
    private static final Pattern LEGACY_COLOR_PATTERN = Pattern.compile("[§&][0-9a-fk-orA-FK-OR]");

    private final SFUtilityBridge plugin;
    private final DiscordBridgeManager manager;

    public DiscordChatListener(SFUtilityBridge plugin, DiscordBridgeManager manager) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.manager = Objects.requireNonNull(manager, "manager");
    }

    /**
     * MC ➔ DC：使用 MONITOR + ignoreCancelled = true，
     * 確保 ChatInputManager（家園／地標／搜尋輸入）、研究同步配對碼或禁言插件攔截的訊息絕不外洩到 Discord。
     */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onAsyncChat(AsyncChatEvent event) {
        DiscordConfig cfg = manager.getConfig();
        if (!manager.isConnected() || !cfg.mcToDcEnabled() || !cfg.hasChatChannel()) {
            return;
        }

        Player player = event.getPlayer();
        String plainMsg = PLAIN.serialize(event.message());
        if (plainMsg == null || plainMsg.isBlank()) {
            return;
        }

        String cleaned = cfg.stripColorCodes()
                ? LEGACY_COLOR_PATTERN.matcher(plainMsg).replaceAll("")
                : plainMsg;
        cleaned = cleaned.replace("\r", "").trim();
        if (cleaned.isEmpty()) {
            return;
        }

        manager.sendMinecraftChatToDiscord(player.getUniqueId(), player.getName(), cleaned);
    }

    /**
     * DC ➔ MC：由 JDA 執行緒呼叫，驗證頻道與前綴後切回 Bukkit 主執行緒廣播給全服玩家。
     */
    void handleIncomingDiscordMessage(
            String channelId,
            String authorId,
            String authorDisplayName,
            String rawContent,
            int attachmentCount
    ) {
        DiscordConfig cfg = manager.getConfig();
        if (!cfg.enabled() || !cfg.dcToMcEnabled() || !cfg.hasChatChannel()) {
            return;
        }
        if (!cfg.chatChannelId().equals(channelId)) {
            return;
        }

        String content = (rawContent == null) ? "" : rawContent.replace("\r", "").replace("\n", " ").trim();
        if (!cfg.dcToMcIgnorePrefix().isEmpty() && content.startsWith(cfg.dcToMcIgnorePrefix())) {
            return;
        }

        // 移除玩家可能貼入的 § 色碼控制字元，避免在遊戲聊天欄偽造系統格式
        content = content.replace("§", "");

        if (content.length() > cfg.dcToMcMaxLength()) {
            content = content.substring(0, cfg.dcToMcMaxLength()) + "...";
        }

        if (attachmentCount > 0 && cfg.dcToMcShowAttachments()) {
            String suffix = attachmentCount == 1 ? "[圖片/附件]" : "[圖片/附件 x" + attachmentCount + "]";
            content = content.isEmpty() ? suffix : (content + " " + suffix);
        }

        if (content.isEmpty()) {
            return;
        }

        String safeUser = (authorDisplayName == null || authorDisplayName.isBlank())
                ? authorId
                : authorDisplayName.replace("§", "").trim();

        Optional<DiscordLinkRepository.DiscordLinkRecord> linked =
                manager.getLinkManager().getCachedByDiscordId(authorId);

        String template = linked.isPresent() ? cfg.dcToMcLinkedFormat() : cfg.dcToMcFormat();
        String formatted = template
                .replace("%user%", safeUser)
                .replace("%mc_name%", linked.map(DiscordLinkRepository.DiscordLinkRecord::mcName).orElse(safeUser))
                .replace("%message%", content);

        Component broadcastComponent = BaseMenu.colorizeItemText(formatted);
        if (!plugin.isEnabled()) {
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> Bukkit.broadcast(broadcastComponent));
    }
}
