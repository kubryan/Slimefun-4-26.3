package com.kubryan.sfutilitybridge.discord;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * 負責 Minecraft ↔ Discord 雙向聊天訊息轉發與防注入清理。
 */
public final class DiscordChatListener implements Listener {

    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();
    private static final Pattern LEGACY_COLOR_PATTERN = Pattern.compile("[§&][0-9a-fk-orA-FK-OR]");
    private static final Pattern GIF_URL_PATTERN = Pattern.compile(
            "^https?://(?:(?:www\\.|media\\.|c\\.)?tenor\\.com/\\S+|(?:www\\.|media\\d*\\.)?giphy\\.com/\\S+|\\S+\\.gif(?:\\?\\S*)?)$",
            Pattern.CASE_INSENSITIVE
    );

    enum MediaKind {
        IMAGE,
        GIF,
        VIDEO,
        STICKER,
        FILE
    }

    record DiscordMediaItem(MediaKind kind, String detail, String url) {
    }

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
            List<DiscordMediaItem> mediaItems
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

        List<DiscordMediaItem> allMedia = new ArrayList<>();
        if (mediaItems != null) {
            allMedia.addAll(mediaItems);
        }

        // Discord 內建 GIF 表情包選擇器會送出單獨的 Tenor / Giphy 網址，轉為可點擊的 [GIF 動圖] 標籤
        if (!content.isEmpty() && GIF_URL_PATTERN.matcher(content).matches()) {
            allMedia.add(new DiscordMediaItem(MediaKind.GIF, "GIF 動圖", content));
            content = "";
        }

        if (content.length() > cfg.dcToMcMaxLength()) {
            content = content.substring(0, cfg.dcToMcMaxLength()) + "...";
        }

        boolean showMedia = cfg.dcToMcShowAttachments() && !allMedia.isEmpty();
        if (content.isEmpty() && !showMedia) {
            return;
        }

        String safeUser = (authorDisplayName == null || authorDisplayName.isBlank())
                ? authorId
                : authorDisplayName.replace("§", "").trim();

        Optional<DiscordLinkRepository.DiscordLinkRecord> linked =
                manager.getLinkManager().getCachedByDiscordId(authorId);

        String template = linked.isPresent() ? cfg.dcToMcLinkedFormat() : cfg.dcToMcFormat();
        String mcName = linked.map(DiscordLinkRepository.DiscordLinkRecord::mcName).orElse(safeUser);

        // 分離前綴樣式與使用者純文字內容，杜絕 Discord 成員輸入 &c&l 等色碼偽造遊戲內系統訊息
        Component broadcastComponent;
        int msgIdx = template.indexOf("%message%");
        if (msgIdx >= 0) {
            String beforeMsg = template.substring(0, msgIdx);
            String afterMsg = template.substring(msgIdx + "%message%".length());
            broadcastComponent = renderTemplateWithLiteralUsers(beforeMsg, safeUser, mcName)
                    .append(Component.text(content, net.kyori.adventure.text.format.NamedTextColor.WHITE))
                    .append(renderTemplateWithLiteralUsers(afterMsg, safeUser, mcName));
        } else {
            broadcastComponent = renderTemplateWithLiteralUsers(template, safeUser, mcName)
                    .append(Component.text(content, net.kyori.adventure.text.format.NamedTextColor.WHITE));
        }
        if (showMedia) {
            for (DiscordMediaItem item : allMedia) {
                broadcastComponent = broadcastComponent
                        .append(Component.text(" "))
                        .append(buildMediaBadge(item));
            }
        }

        Component finalBroadcast = broadcastComponent;
        if (!plugin.isEnabled()) {
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> Bukkit.broadcast(finalBroadcast));
    }

    private Component buildMediaBadge(DiscordMediaItem item) {
        String safeDetail = (item.detail() == null || item.detail().isBlank())
                ? ""
                : item.detail().replace("§", "").trim();

        String label;
        NamedTextColor color;
        String hoverTip;

        switch (item.kind()) {
            case IMAGE -> {
                label = "[圖片]";
                color = NamedTextColor.AQUA;
                hoverTip = safeDetail.isEmpty() ? "點擊在瀏覽器開啟圖片" : ("圖片：" + safeDetail + "\n點擊在瀏覽器開啟");
            }
            case GIF -> {
                label = "[GIF 動圖]";
                color = NamedTextColor.LIGHT_PURPLE;
                hoverTip = "點擊在瀏覽器開啟 GIF 動圖";
            }
            case VIDEO -> {
                label = "[影片]";
                color = NamedTextColor.LIGHT_PURPLE;
                hoverTip = safeDetail.isEmpty() ? "點擊在瀏覽器開啟影片" : ("影片：" + safeDetail + "\n點擊在瀏覽器開啟");
            }
            case STICKER -> {
                label = safeDetail.isEmpty() ? "[貼圖]" : ("[貼圖: " + safeDetail + "]");
                color = NamedTextColor.YELLOW;
                hoverTip = "Discord 貼圖（表情包）\n點擊在瀏覽器查看";
            }
            default -> {
                label = safeDetail.isEmpty() ? "[附件]" : ("[附件: " + safeDetail + "]");
                color = NamedTextColor.GOLD;
                hoverTip = "點擊在瀏覽器開啟附件";
            }
        }

        Component badge = Component.text(label, color)
                .hoverEvent(HoverEvent.showText(Component.text(hoverTip, NamedTextColor.GRAY)));

        String url = item.url();
        if (url != null && (url.startsWith("http://") || url.startsWith("https://"))) {
            badge = badge.clickEvent(ClickEvent.openUrl(url));
        }
        return badge;
    }

    private Component renderTemplateWithLiteralUsers(String segment, String safeUser, String mcName) {
        if (segment == null || segment.isEmpty()) {
            return Component.empty();
        }
        Component result = Component.empty();
        int idx = 0;
        while (idx < segment.length()) {
            int userPos = segment.indexOf("%user%", idx);
            int mcPos = segment.indexOf("%mc_name%", idx);
            int nextPos;
            boolean isUser;
            if (userPos >= 0 && (mcPos < 0 || userPos <= mcPos)) {
                nextPos = userPos;
                isUser = true;
            } else if (mcPos >= 0) {
                nextPos = mcPos;
                isUser = false;
            } else {
                result = result.append(BaseMenu.colorizeItemText(segment.substring(idx)));
                break;
            }
            if (nextPos > idx) {
                result = result.append(BaseMenu.colorizeItemText(segment.substring(idx, nextPos)));
            }
            result = result.append(Component.text(isUser ? safeUser : mcName, NamedTextColor.WHITE));
            idx = nextPos + (isUser ? "%user%".length() : "%mc_name%".length());
        }
        return result;
    }
}
