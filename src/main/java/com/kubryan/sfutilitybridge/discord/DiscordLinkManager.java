package com.kubryan.sfutilitybridge.discord;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import com.kubryan.sfutilitybridge.database.DatabaseManager;
import com.kubryan.sfutilitybridge.gui.BaseMenu;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.security.SecureRandom;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * MC ↔ Discord 帳號綁定管理器：
 * 負責 6 位數限時配對碼產生、驗證綁定、快取查詢與安全解除，資料透過 {@link DiscordLinkRepository} 持久化。
 */
public final class DiscordLinkManager {

    public record PendingCode(UUID mcUuid, String mcName, String code, long expiresAtMillis) {
        public boolean isExpired(long now) {
            return now >= expiresAtMillis;
        }
    }

    public record LinkOutcome(boolean success, String message, DiscordLinkRepository.DiscordLinkRecord record) {
        public static LinkOutcome ok(String message, DiscordLinkRepository.DiscordLinkRecord record) {
            return new LinkOutcome(true, message, record);
        }

        public static LinkOutcome fail(String message) {
            return new LinkOutcome(false, message, null);
        }
    }

    private final SFUtilityBridge plugin;
    private final DiscordLinkRepository repository;
    private final SecureRandom random = new SecureRandom();

    // 記憶體快取（加速 DC -> MC 聊天即時解析已綁定 MC 名稱）
    private final Map<UUID, DiscordLinkRepository.DiscordLinkRecord> byMcUuid = new ConcurrentHashMap<>();
    private final Map<String, DiscordLinkRepository.DiscordLinkRecord> byDiscordId = new ConcurrentHashMap<>();

    // 待驗證 6 位數配對碼（code -> PendingCode）
    private final Map<String, PendingCode> pendingByCode = new ConcurrentHashMap<>();

    private volatile boolean enabled = true;
    private volatile int codeExpireSeconds = 180;

    public DiscordLinkManager(SFUtilityBridge plugin, DatabaseManager databaseManager) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.repository = (databaseManager != null) ? new DiscordLinkRepository(databaseManager) : null;
        if (this.repository != null) {
            this.repository.initialize();
        }
    }

    public void reload(DiscordConfig config) {
        this.enabled = config.accountLinkEnabled();
        this.codeExpireSeconds = config.linkCodeExpireSeconds();
        pendingByCode.clear();
        refreshCache();
    }

    public void shutdown() {
        pendingByCode.clear();
        byMcUuid.clear();
        byDiscordId.clear();
    }

    public boolean isAvailable() {
        return enabled && repository != null && repository.isReady();
    }

    public int getCodeExpireSeconds() {
        return codeExpireSeconds;
    }

    public void refreshCache() {
        if (!isAvailable()) {
            byMcUuid.clear();
            byDiscordId.clear();
            return;
        }
        repository.findAll().whenComplete((rows, err) -> {
            if (err != null) {
                plugin.getLogger().log(Level.WARNING, "載入 Discord 帳號綁定快取失敗", err);
                return;
            }
            java.util.Set<UUID> loadedMc = new java.util.HashSet<>(rows.size());
            java.util.Set<String> loadedDc = new java.util.HashSet<>(rows.size());
            for (DiscordLinkRepository.DiscordLinkRecord row : rows) {
                loadedMc.add(row.mcUuid());
                loadedDc.add(row.discordId());
                byMcUuid.put(row.mcUuid(), row);
                byDiscordId.put(row.discordId(), row);
            }
            byMcUuid.keySet().removeIf(id -> !loadedMc.contains(id));
            byDiscordId.keySet().removeIf(id -> !loadedDc.contains(id));
        });
    }

    public Optional<DiscordLinkRepository.DiscordLinkRecord> getCachedByMcUuid(UUID mcUuid) {
        return Optional.ofNullable(byMcUuid.get(mcUuid));
    }

    public Optional<DiscordLinkRepository.DiscordLinkRecord> getCachedByDiscordId(String discordId) {
        return (discordId == null) ? Optional.empty() : Optional.ofNullable(byDiscordId.get(discordId));
    }

    /**
     * 為 Minecraft 玩家產生 6 位數配對碼。若已綁定或功能不可用，回傳空值並由呼叫端顯示原因。
     */
    public String generateCodeFor(Player player) {
        purgeExpiredCodes();
        UUID uuid = player.getUniqueId();
        pendingByCode.values().removeIf(pending -> pending.mcUuid().equals(uuid));

        String code;
        int attempts = 0;
        do {
            code = String.format("%06d", random.nextInt(1_000_000));
            attempts++;
        } while (pendingByCode.containsKey(code) && attempts < 20);

        long expiresAt = System.currentTimeMillis() + (codeExpireSeconds * 1000L);
        pendingByCode.put(code, new PendingCode(uuid, player.getName(), code, expiresAt));
        return code;
    }

    /**
     * 由 Discord 端 `/link <code>` 呼叫，驗證配對碼並寫入資料庫。
     */
    public CompletableFuture<LinkOutcome> completeLinkFromDiscord(String rawCode, String discordId, String discordName) {
        if (!isAvailable()) {
            return CompletableFuture.completedFuture(
                    LinkOutcome.fail("伺服器目前未啟用資料庫或帳號綁定功能，請聯繫管理員。")
            );
        }
        purgeExpiredCodes();
        String code = (rawCode == null) ? "" : rawCode.trim();
        if (!code.matches("^\\d{6}$")) {
            return CompletableFuture.completedFuture(LinkOutcome.fail("配對碼格式錯誤，請輸入 6 位數字。"));
        }

        if (byDiscordId.containsKey(discordId)) {
            DiscordLinkRepository.DiscordLinkRecord existing = byDiscordId.get(discordId);
            return CompletableFuture.completedFuture(
                    LinkOutcome.fail("你的 Discord 帳號已綁定 Minecraft 玩家 `" + existing.mcName() + "`，請先使用 `/unlink` 解除後再重新綁定。")
            );
        }

        PendingCode pending = pendingByCode.remove(code);
        if (pending == null || pending.isExpired(System.currentTimeMillis())) {
            return CompletableFuture.completedFuture(
                    LinkOutcome.fail("配對碼無效或已過期，請在遊戲內重新執行 `/sfbridge discord link` 取得新配對碼。")
            );
        }

        if (byMcUuid.containsKey(pending.mcUuid())) {
            return CompletableFuture.completedFuture(
                    LinkOutcome.fail("該 Minecraft 帳號 `" + pending.mcName() + "` 已綁定其他 Discord 帳號。")
            );
        }

        String safeDcName = (discordName == null || discordName.isBlank()) ? discordId : discordName.trim();
        if (safeDcName.length() > 64) {
            safeDcName = safeDcName.substring(0, 64);
        }

        DiscordLinkRepository.DiscordLinkRecord record = new DiscordLinkRepository.DiscordLinkRecord(
                pending.mcUuid(),
                pending.mcName(),
                discordId,
                safeDcName,
                System.currentTimeMillis()
        );

        return repository.upsertLink(record).handle((rows, err) -> {
            if (err != null) {
                plugin.getLogger().log(Level.WARNING, "寫入 Discord 帳號綁定失敗", err);
                return LinkOutcome.fail("寫入資料庫時發生錯誤（可能已綁定其他帳號），請稍後再試。");
            }
            byMcUuid.put(record.mcUuid(), record);
            byDiscordId.put(record.discordId(), record);

            Bukkit.getScheduler().runTask(plugin, () -> {
                Player online = Bukkit.getPlayer(record.mcUuid());
                if (online != null && online.isOnline()) {
                    BaseMenu.sendConfigMessage(
                            plugin,
                            online,
                            "messages.discord-link-success",
                            "&a已成功綁定 Discord 帳號：&b%discord%",
                            text -> text.replace("%discord%", record.discordName())
                    );
                }
            });

            return LinkOutcome.ok(
                    "已成功將你的 Discord 帳號與 Minecraft 玩家 **" + record.mcName() + "** 完成雙向綁定！",
                    record
            );
        });
    }

    public CompletableFuture<LinkOutcome> unlinkByMcUuid(UUID mcUuid) {
        if (!isAvailable()) {
            return CompletableFuture.completedFuture(LinkOutcome.fail("帳號綁定功能目前未啟用。"));
        }
        DiscordLinkRepository.DiscordLinkRecord existing = byMcUuid.get(mcUuid);
        if (existing == null) {
            return CompletableFuture.completedFuture(LinkOutcome.fail("你目前尚未綁定任何 Discord 帳號。"));
        }
        return repository.deleteByMcUuid(mcUuid).handle((rows, err) -> {
            if (err != null) {
                plugin.getLogger().log(Level.WARNING, "解除 Discord 帳號綁定失敗", err);
                return LinkOutcome.fail("解除綁定時發生資料庫錯誤，請聯繫管理員。");
            }
            byMcUuid.remove(mcUuid);
            byDiscordId.remove(existing.discordId());
            return LinkOutcome.ok("已解除與 Discord 帳號 " + existing.discordName() + " 的綁定。", existing);
        });
    }

    public CompletableFuture<LinkOutcome> unlinkByDiscordId(String discordId) {
        if (!isAvailable()) {
            return CompletableFuture.completedFuture(LinkOutcome.fail("帳號綁定功能目前未啟用。"));
        }
        DiscordLinkRepository.DiscordLinkRecord existing = byDiscordId.get(discordId);
        if (existing == null) {
            return CompletableFuture.completedFuture(LinkOutcome.fail("你的 Discord 帳號目前尚未綁定任何 Minecraft 帳號。"));
        }
        return repository.deleteByDiscordId(discordId).handle((rows, err) -> {
            if (err != null) {
                plugin.getLogger().log(Level.WARNING, "由 Discord 解除帳號綁定失敗", err);
                return LinkOutcome.fail("解除綁定時發生資料庫錯誤，請稍後再試。");
            }
            byDiscordId.remove(discordId);
            byMcUuid.remove(existing.mcUuid());
            return LinkOutcome.ok("已解除與 Minecraft 玩家 **" + existing.mcName() + "** 的綁定。", existing);
        });
    }

    /**
     * 玩家上線時若改過遊戲 ID，背景更新資料庫中的 mc_name。
     */
    public void syncPlayerNameOnJoin(Player player) {
        if (!isAvailable() || player == null) {
            return;
        }
        DiscordLinkRepository.DiscordLinkRecord existing = byMcUuid.get(player.getUniqueId());
        if (existing == null || existing.mcName().equals(player.getName())) {
            return;
        }
        DiscordLinkRepository.DiscordLinkRecord updated = new DiscordLinkRepository.DiscordLinkRecord(
                existing.mcUuid(),
                player.getName(),
                existing.discordId(),
                existing.discordName(),
                existing.linkedAt()
        );
        repository.upsertLink(updated).thenRun(() -> {
            // 僅當期間未被解除綁定且仍指向同一個 discordId 時才更新快取
            byMcUuid.computeIfPresent(updated.mcUuid(), (k, cur) ->
                    cur.discordId().equals(updated.discordId()) ? updated : cur);
            byDiscordId.computeIfPresent(updated.discordId(), (k, cur) ->
                    cur.mcUuid().equals(updated.mcUuid()) ? updated : cur);
        });
    }

    private void purgeExpiredCodes() {
        long now = System.currentTimeMillis();
        pendingByCode.entrySet().removeIf(entry -> entry.getValue().isExpired(now));
    }
}
