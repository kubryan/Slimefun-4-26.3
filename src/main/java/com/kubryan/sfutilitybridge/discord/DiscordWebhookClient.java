package com.kubryan.sfutilitybridge.discord;

import com.kubryan.sfutilitybridge.SFUtilityBridge;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;

/**
 * 基於 Java 25 內建 {@link HttpClient} 的非同步 Discord Webhook 客戶端（免額外第三方依賴）。
 * 強制帶入 {@code allowed_mentions.parse = []} 防止玩家於遊戲內觸發 @everyone / @here / 身分組提及。
 */
public final class DiscordWebhookClient {

    private final SFUtilityBridge plugin;
    private final HttpClient httpClient;

    public DiscordWebhookClient(SFUtilityBridge plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
    }

    /**
     * 非同步發送 Webhook 訊息；回傳 {@code true} 表示 HTTP 2xx 成功，{@code false} 時呼叫端可降級改由 Bot 發送。
     */
    public CompletableFuture<Boolean> sendAsync(
            String webhookUrl,
            String username,
            String avatarUrl,
            String content
    ) {
        if (webhookUrl == null || webhookUrl.isBlank() || content == null || content.isBlank()) {
            return CompletableFuture.completedFuture(false);
        }

        String safeUsername = sanitizeUsername(username);
        String safeContent = content.length() > 1900 ? content.substring(0, 1900) : content;

        StringBuilder json = new StringBuilder(256);
        json.append('{');
        json.append("\"content\":\"").append(escapeJson(safeContent)).append("\",");
        json.append("\"username\":\"").append(escapeJson(safeUsername)).append("\",");
        if (avatarUrl != null && !avatarUrl.isBlank()) {
            json.append("\"avatar_url\":\"").append(escapeJson(avatarUrl)).append("\",");
        }
        json.append("\"allowed_mentions\":{\"parse\":[]}");
        json.append('}');

        HttpRequest request;
        try {
            request = HttpRequest.newBuilder()
                    .uri(URI.create(webhookUrl))
                    .timeout(Duration.ofSeconds(8))
                    .header("Content-Type", "application/json; charset=UTF-8")
                    .header("User-Agent", "SFUtilityBridge-DiscordBridge")
                    .POST(HttpRequest.BodyPublishers.ofString(json.toString(), StandardCharsets.UTF_8))
                    .build();
        } catch (IllegalArgumentException ex) {
            plugin.getLogger().warning("Discord Webhook URL 格式無效，將自動退回 Bot 訊息模式。");
            return CompletableFuture.completedFuture(false);
        }

        return httpClient.sendAsync(request, HttpResponse.BodyHandlers.discarding())
                .thenApply(response -> {
                    int status = response.statusCode();
                    if (status >= 200 && status < 300) {
                        return true;
                    }
                    plugin.getLogger().warning("Discord Webhook 發送失敗（HTTP " + status + "），將自動退回 Bot 訊息模式。");
                    return false;
                })
                .exceptionally(ex -> {
                    plugin.getLogger().log(Level.WARNING, "Discord Webhook 連線失敗，將自動退回 Bot 訊息模式: " + ex.getMessage());
                    return false;
                });
    }

    private static String sanitizeUsername(String raw) {
        String clean = (raw == null || raw.isBlank()) ? "Player" : raw.trim();
        clean = clean.replace("discord", "disc0rd").replace("Discord", "Disc0rd");
        if (clean.length() < 2) {
            clean = clean + "_";
        }
        if (clean.length() > 80) {
            clean = clean.substring(0, 80);
        }
        return clean;
    }

    private static String escapeJson(String input) {
        StringBuilder sb = new StringBuilder(input.length() + 16);
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.toString();
    }
}
