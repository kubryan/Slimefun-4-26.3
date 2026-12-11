package com.kubryan.sfutilitybridge.config;

import com.kubryan.sfutilitybridge.SFUtilityBridge;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Objects;
import java.util.logging.Level;

/**
 * 集中管理獨立的 messages.yml 與 gui.yml 設定檔：
 * 1. 初次啟用時自動從舊 config.yml 遷移已修改的 messages / gui 設定並備份原檔。
 * 2. 開服與 reload 時自動補齊新版本新增的預設鍵值。
 * 3. 相容舊路徑前綴（如 "messages.xxx" 與 "gui.xxx"），無需逐一改寫既有呼叫端。
 */
public final class ConfigManager {

    private final SFUtilityBridge plugin;
    private final File messagesFile;
    private final File guiFile;

    private YamlConfiguration messagesConfig;
    private YamlConfiguration guiConfig;

    public ConfigManager(SFUtilityBridge plugin) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.messagesFile = new File(plugin.getDataFolder(), "messages.yml");
        this.guiFile = new File(plugin.getDataFolder(), "gui.yml");
        reload();
    }

    public void reload() {
        if (!plugin.getDataFolder().exists()) {
            plugin.getDataFolder().mkdirs();
        }

        boolean messagesJustCreated = ensureDefaultResource(messagesFile, "messages.yml");
        boolean guiJustCreated = ensureDefaultResource(guiFile, "gui.yml");

        this.messagesConfig = YamlConfiguration.loadConfiguration(messagesFile);
        this.guiConfig = YamlConfiguration.loadConfiguration(guiFile);

        migrateLegacySectionsIfNeeded(messagesJustCreated, guiJustCreated);

        mergeDefaults(messagesFile, messagesConfig, "messages.yml");
        mergeDefaults(guiFile, guiConfig, "gui.yml");
    }

    private boolean ensureDefaultResource(File targetFile, String resourceName) {
        if (targetFile.exists()) {
            return false;
        }
        if (plugin.getResource(resourceName) != null) {
            plugin.saveResource(resourceName, false);
            return true;
        }
        try {
            targetFile.createNewFile();
            return true;
        } catch (IOException e) {
            plugin.getLogger().log(Level.WARNING, "建立預設設定檔 " + resourceName + " 失敗", e);
            return false;
        }
    }

    private void migrateLegacySectionsIfNeeded(boolean messagesJustCreated, boolean guiJustCreated) {
        FileConfiguration mainConfig = plugin.getConfig();
        boolean migratedAny = false;

        if (messagesJustCreated && mainConfig.isConfigurationSection("messages")) {
            ConfigurationSection legacyMessages = mainConfig.getConfigurationSection("messages");
            if (legacyMessages != null) {
                for (String key : legacyMessages.getKeys(true)) {
                    if (!legacyMessages.isConfigurationSection(key)) {
                        messagesConfig.set(key, legacyMessages.get(key));
                    }
                }
                saveYaml(messagesConfig, messagesFile, "messages.yml");
            }
            mainConfig.set("messages", null);
            migratedAny = true;
        }

        if (guiJustCreated && mainConfig.isConfigurationSection("gui")) {
            ConfigurationSection legacyGui = mainConfig.getConfigurationSection("gui");
            if (legacyGui != null) {
                for (String key : legacyGui.getKeys(true)) {
                    if (!legacyGui.isConfigurationSection(key)) {
                        guiConfig.set(key, legacyGui.get(key));
                    }
                }
                saveYaml(guiConfig, guiFile, "gui.yml");
            }
            mainConfig.set("gui", null);
            migratedAny = true;
        }

        if (migratedAny) {
            File mainFile = new File(plugin.getDataFolder(), "config.yml");
            if (mainFile.exists()) {
                try {
                    File backupFile = new File(plugin.getDataFolder(), "config.yml.bak");
                    Files.copy(mainFile.toPath(), backupFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException e) {
                    plugin.getLogger().warning("備份 config.yml 失敗: " + e.getMessage());
                }
            }
            plugin.saveConfig();
            plugin.getLogger().info("已自動將 config.yml 內的訊息與選單設定遷移至獨立的 messages.yml 與 gui.yml（原檔已備份為 config.yml.bak）。");
        }
    }

    private void mergeDefaults(File targetFile, YamlConfiguration currentConfig, String resourceName) {
        try (InputStream defaultStream = plugin.getResource(resourceName)) {
            if (defaultStream == null) {
                return;
            }
            YamlConfiguration defaultConfig = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(defaultStream, StandardCharsets.UTF_8)
            );
            int addedCount = 0;

            for (String key : defaultConfig.getKeys(true)) {
                if (defaultConfig.isConfigurationSection(key)) {
                    continue;
                }
                if (!currentConfig.contains(key)) {
                    currentConfig.set(key, defaultConfig.get(key));
                    addedCount++;
                }
            }

            if (addedCount > 0) {
                saveYaml(currentConfig, targetFile, resourceName);
                plugin.getLogger().info("已自動補齊 " + addedCount + " 項新版本預設項目至 " + resourceName + "。");
            }
        } catch (IOException e) {
            plugin.getLogger().warning("自動合併新版 " + resourceName + " 設定時發生錯誤: " + e.getMessage());
        }
    }

    private void saveYaml(YamlConfiguration config, File file, String name) {
        try {
            config.save(file);
        } catch (IOException e) {
            plugin.getLogger().log(Level.WARNING, "儲存 " + name + " 失敗", e);
        }
    }

    public String getMessage(String path, String defaultValue) {
        if (path == null || path.isEmpty()) {
            return defaultValue;
        }
        String normalized = path.startsWith("messages.") ? path.substring("messages.".length()) : path;
        if (messagesConfig != null && messagesConfig.contains(normalized)) {
            return messagesConfig.getString(normalized, defaultValue);
        }
        return plugin.getConfig().getString(path, defaultValue);
    }

    public @Nullable ConfigurationSection getGuiSection(String path) {
        if (path == null || path.isEmpty()) {
            return null;
        }
        String normalized = path.startsWith("gui.") ? path.substring("gui.".length()) : path;
        if (guiConfig != null) {
            ConfigurationSection section = guiConfig.getConfigurationSection(normalized);
            if (section != null) {
                return section;
            }
        }
        return plugin.getConfig().getConfigurationSection(path);
    }

    public boolean getGuiBoolean(String path, boolean defaultValue) {
        if (path == null || path.isEmpty()) {
            return defaultValue;
        }
        String normalized = path.startsWith("gui.") ? path.substring("gui.".length()) : path;
        if (guiConfig != null && guiConfig.contains(normalized)) {
            return guiConfig.getBoolean(normalized, defaultValue);
        }
        return plugin.getConfig().getBoolean(path, defaultValue);
    }

    public YamlConfiguration getMessagesConfig() {
        return messagesConfig;
    }

    public YamlConfiguration getGuiConfig() {
        return guiConfig;
    }
}