package com.kubryan.sfutilitybridge.land;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 共用序列化／反序列化工具：將領地 2.0 擴充欄位（進出訊息、顯示頻道、傳送點、公開展示、黑名單）
 * 統一寫入 {@code ClaimDbRepository} 的 {@code flags_payload} 與 {@code ClaimRepository} 的 YAML，
 * 確保 SQLite／MySQL／YAML 三後端 100% 行為一致且免執行破壞性 ALTER TABLE。
 */
final class ClaimMetadataCodec {

    private ClaimMetadataCodec() {
    }

    static void writeTo(Claim claim, YamlConfiguration yaml, String prefix) {
        if (claim == null || yaml == null) {
            return;
        }
        String p = (prefix == null || prefix.isEmpty()) ? "" : prefix;

        yaml.set(p + "enter-message", claim.enterMessage());
        yaml.set(p + "leave-message", claim.leaveMessage());
        yaml.set(p + "message-channel", claim.messageChannel().name());

        if (claim.hasSpawn()) {
            yaml.set(p + "spawn.world", claim.spawnWorld());
            yaml.set(p + "spawn.x", claim.spawnX());
            yaml.set(p + "spawn.y", claim.spawnY());
            yaml.set(p + "spawn.z", claim.spawnZ());
            yaml.set(p + "spawn.yaw", (double) claim.spawnYaw());
            yaml.set(p + "spawn.pitch", (double) claim.spawnPitch());
        } else {
            yaml.set(p + "spawn", null);
        }

        yaml.set(p + "is-public", claim.isPublic() ? true : null);
        String desc = claim.description();
        yaml.set(p + "description", (desc != null && !desc.isEmpty()) ? desc : null);
        yaml.set(p + "icon", claim.iconMaterial());
        yaml.set(p + "music-track-id", claim.musicTrackId());

        if (!claim.getBannedUuidsView().isEmpty()) {
            List<String> list = new ArrayList<>(claim.getBannedUuidsView().size());
            for (UUID u : claim.getBannedUuidsView()) {
                list.add(u.toString());
            }
            yaml.set(p + "banned-uuids", list);
        } else {
            yaml.set(p + "banned-uuids", null);
        }

        yaml.set(p + "guestbook-enabled", claim.isGuestbookEnabled() ? null : false);
        List<Claim.GuestbookEntry> gb = claim.getGuestbookView();
        if (!gb.isEmpty()) {
            List<Map<String, Object>> encoded = new ArrayList<>(gb.size());
            for (Claim.GuestbookEntry e : gb) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("id", e.id().toString());
                row.put("author-uuid", e.authorUuid().toString());
                row.put("author-name", e.authorName());
                row.put("message", e.message());
                row.put("created-at", e.createdAt());
                encoded.add(row);
            }
            yaml.set(p + "guestbook", encoded);
        } else {
            yaml.set(p + "guestbook", null);
        }
    }

    static void readFrom(Claim claim, ConfigurationSection section) {
        if (claim == null || section == null) {
            return;
        }
        claim.loadMessagesRaw(
                section.getString("enter-message"),
                section.getString("leave-message"),
                Claim.MessageChannel.fromString(section.getString("message-channel"))
        );

        ConfigurationSection spawnSec = section.getConfigurationSection("spawn");
        if (spawnSec != null) {
            String sw = spawnSec.getString("world");
            if (sw != null && !sw.isBlank()) {
                claim.loadSpawnRaw(
                        sw,
                        spawnSec.getDouble("x"),
                        spawnSec.getDouble("y"),
                        spawnSec.getDouble("z"),
                        (float) spawnSec.getDouble("yaw", 0.0),
                        (float) spawnSec.getDouble("pitch", 0.0)
                );
            }
        }

        claim.loadPublicRaw(
                section.getBoolean("is-public", false),
                section.getString("description", "")
        );
        claim.loadIconRaw(section.getString("icon"));
        claim.loadMusicTrackRaw(section.getString("music-track-id"));

        for (String rawUuid : section.getStringList("banned-uuids")) {
            try {
                claim.loadBannedRaw(UUID.fromString(rawUuid.trim()));
            } catch (IllegalArgumentException ignored) {
            }
        }

        claim.loadGuestbookEnabledRaw(section.getBoolean("guestbook-enabled", true));
        List<Map<?, ?>> rawGb = section.getMapList("guestbook");
        if (!rawGb.isEmpty()) {
            List<Claim.GuestbookEntry> parsed = new ArrayList<>(rawGb.size());
            for (Map<?, ?> row : rawGb) {
                try {
                    Object idObj = row.get("id");
                    Object authorUuidObj = row.get("author-uuid");
                    Object authorNameObj = row.get("author-name");
                    Object msgObj = row.get("message");
                    Object timeObj = row.get("created-at");
                    if (idObj == null || authorUuidObj == null || msgObj == null) {
                        continue;
                    }
                    UUID id = UUID.fromString(String.valueOf(idObj).trim());
                    UUID authorUuid = UUID.fromString(String.valueOf(authorUuidObj).trim());
                    String authorName = (authorNameObj != null) ? String.valueOf(authorNameObj).trim() : "訪客";
                    String msg = Claim.sanitizeGuestbookMessage(String.valueOf(msgObj));
                    if (msg == null) {
                        continue;
                    }
                    long ts = (timeObj instanceof Number num) ? num.longValue() : System.currentTimeMillis();
                    parsed.add(new Claim.GuestbookEntry(id, authorUuid, authorName, msg, ts));
                } catch (IllegalArgumentException ignored) {
                }
            }
            claim.loadGuestbookRaw(parsed);
        }
    }
}
