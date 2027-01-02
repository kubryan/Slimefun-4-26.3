package com.kubryan.sfutilitybridge.resourcepack;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.logging.Logger;

/**
 * 開服（{@code onLoad}）自動將隨 JAR 內建的基岩版 {@code .mcpack} 與 Geyser v2 映射
 * 同步覆蓋至 {@code plugins/Geyser-Spigot/}：
 * <ul>
 *     <li>執行於 {@code onLoad()} 階段，早於 {@code Geyser-Spigot#onEnable()} 載入 packs／custom_mappings，
 *         換完插件 JAR 第一次開服即可生效，免手動搬檔也免二次重啟。</li>
 *     <li>先比對 SHA-256 雜湊：內容完全一致時跳過寫入，降低 SSD 寫入放大。</li>
 *     <li>伺服器未安裝 {@code Geyser-Spigot}（無 {@code plugins/Geyser-Spigot} 資料夾）時自動靜默略過。</li>
 * </ul>
 */
public final class GeyserPackAutoSyncer {

    static final String BUNDLED_MCPACK_RESOURCE = "bundled-geyser/SFUtilityBridge-Pack-Bedrock.mcpack";
    static final String BUNDLED_MAPPINGS_RESOURCE = "bundled-geyser/sfutilitybridge_mappings.json";

    static final String TARGET_MCPACK_REL = "packs/SFUtilityBridge-Pack-Bedrock.mcpack";
    static final String TARGET_MAPPINGS_REL = "custom_mappings/sfutilitybridge_mappings.json";

    public record SyncReport(boolean mcpackUpdated, boolean mappingsUpdated) {
        public boolean anyUpdated() {
            return mcpackUpdated || mappingsUpdated;
        }
    }

    private GeyserPackAutoSyncer() {
    }

    /**
     * 由 {@code SFUtilityBridge#onLoad()} 呼叫：檢查 {@code resource-pack.auto-sync-geyser} 開關與 Geyser 資料夾後執行同步。
     */
    public static void syncFromPlugin(JavaPlugin plugin) {
        if (plugin == null) {
            return;
        }
        Logger logger = plugin.getLogger();
        File dataFolder = plugin.getDataFolder();
        File configFile = new File(dataFolder, "config.yml");
        if (configFile.isFile()) {
            try {
                YamlConfiguration cfg = YamlConfiguration.loadConfiguration(configFile);
                if (!cfg.getBoolean("resource-pack.enabled", true)
                        || !cfg.getBoolean("resource-pack.auto-sync-geyser", true)) {
                    return;
                }
            } catch (Throwable ignored) {
            }
        }

        File pluginsDir = dataFolder.getParentFile();
        if (pluginsDir == null || !pluginsDir.isDirectory()) {
            return;
        }
        File geyserDir = new File(pluginsDir, "Geyser-Spigot");
        if (!geyserDir.isDirectory()) {
            return;
        }

        byte[] mcpackBytes = readResourceBytes(plugin, BUNDLED_MCPACK_RESOURCE);
        byte[] mappingsBytes = readResourceBytes(plugin, BUNDLED_MAPPINGS_RESOURCE);
        if (mcpackBytes == null && mappingsBytes == null) {
            return;
        }

        try {
            SyncReport report = syncToGeyserDirectory(geyserDir.toPath(), mcpackBytes, mappingsBytes);
            if (report.anyUpdated()) {
                StringBuilder msg = new StringBuilder("已自動同步新版基岩資源至 plugins/Geyser-Spigot/：");
                if (report.mcpackUpdated()) {
                    msg.append("packs/SFUtilityBridge-Pack-Bedrock.mcpack");
                }
                if (report.mcpackUpdated() && report.mappingsUpdated()) {
                    msg.append("、");
                }
                if (report.mappingsUpdated()) {
                    msg.append("custom_mappings/sfutilitybridge_mappings.json");
                }
                msg.append("（於 onLoad 階段完成，本次開服 Geyser 啟用即直接生效）。");
                logger.info(msg.toString());
            }
        } catch (IOException ex) {
            logger.warning("自動同步基岩版材質包至 plugins/Geyser-Spigot/ 失敗: " + ex.getMessage());
        }
    }

    /**
     * 純檔案層級 SHA-256 比對與原子覆蓋邏輯（可供離線 JUnit 5 單元測試）。
     */
    static SyncReport syncToGeyserDirectory(Path geyserDir, byte[] mcpackBytes, byte[] mappingsBytes) throws IOException {
        if (geyserDir == null || !Files.isDirectory(geyserDir)) {
            return new SyncReport(false, false);
        }
        boolean mcpackUpdated = mcpackBytes != null
                && writeIfChanged(geyserDir.resolve(TARGET_MCPACK_REL), mcpackBytes);
        boolean mappingsUpdated = mappingsBytes != null
                && writeIfChanged(geyserDir.resolve(TARGET_MAPPINGS_REL), mappingsBytes);
        return new SyncReport(mcpackUpdated, mappingsUpdated);
    }

    static boolean writeIfChanged(Path target, byte[] expectedBytes) throws IOException {
        if (expectedBytes == null || expectedBytes.length == 0) {
            return false;
        }
        byte[] expectedHash = sha256(expectedBytes);
        if (Files.isRegularFile(target)) {
            try {
                byte[] existingBytes = Files.readAllBytes(target);
                if (existingBytes.length == expectedBytes.length
                        && Arrays.equals(sha256(existingBytes), expectedHash)) {
                    return false;
                }
            } catch (IOException ignored) {
                // 讀取舊檔失敗時嘗試重新覆蓋寫入
            }
        }

        Path parent = target.getParent();
        if (parent != null && !Files.exists(parent)) {
            Files.createDirectories(parent);
        }
        Path tmp = target.resolveSibling(target.getFileName().toString() + ".sfu-tmp");
        try {
            Files.write(tmp, expectedBytes);
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            return true;
        } finally {
            try {
                Files.deleteIfExists(tmp);
            } catch (IOException ignored) {
            }
        }
    }

    private static byte[] readResourceBytes(JavaPlugin plugin, String resourcePath) {
        try (InputStream in = plugin.getResource(resourcePath)) {
            if (in == null) {
                return null;
            }
            return in.readAllBytes();
        } catch (IOException ignored) {
            return null;
        }
    }

    private static byte[] sha256(byte[] data) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(data);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
